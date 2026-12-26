package de.mts.beyondstorage.neoforge.routing;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import de.mts.beyondstorage.core.fabric.AggregatedLinkEdge;
import de.mts.beyondstorage.core.fabric.FabricFlowDemand;
import de.mts.beyondstorage.core.fabric.FabricNode;
import de.mts.beyondstorage.core.fabric.FabricSnapshot;
import de.mts.beyondstorage.core.resource.ResourceKeyInterner;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.routing.AclFilterMode;
import de.mts.beyondstorage.core.routing.CompiledAclSnapshot;
import de.mts.beyondstorage.core.routing.RoutePermissions;
import de.mts.beyondstorage.core.routing.RouterAclCompiler.IndexedKeyEntry;
import de.mts.beyondstorage.core.routing.RouterAclRule;
import de.mts.beyondstorage.core.routing.SubnetPowerBridgeConfig;
import de.mts.beyondstorage.neoforge.benchmark.BenchmarkBottleneck;
import de.mts.beyondstorage.neoforge.fabric.FabricTopologyManager;
import de.mts.beyondstorage.neoforge.fabric.SwitchLinkCatalog;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Strictly FML-free headless JUnit 5 integration test for L3-ACL persistence, packet sync,
 * rule mutations, and the 2-column 48U {@code router_core_8p_100g} end-to-end scenario.
 */
class RouterOverlayAndSubnetIntegrationTest {
    @Test
    void codecRoundTripsAclRulesFiltersAndPowerBridgeViaJsonAndNbt() {
        RouterSlotConfig original = new RouterSlotConfig(
                List.of(
                        new RouterAclRule(1, 10, true, 10, 20,
                                RoutePermissions.NONE,
                                AclFilterMode.BLACKLIST,
                                List.of("minecraft:nether_star"),
                                0L),
                        new RouterAclRule(2, 20, true, 10, 20,
                                RoutePermissions.VIEW_STOCK | RoutePermissions.ITEM_PUSH | RoutePermissions.CRAFT_REQUEST,
                                AclFilterMode.WHITELIST,
                                List.of("minecraft:iron_ingot", "#c:ingots", "beyondstorage:*"),
                                100_000L),
                        new RouterAclRule(3, 30, false, 0, 1,
                                RoutePermissions.VIEW_STOCK,
                                AclFilterMode.ALLOW_ALL,
                                List.of(),
                                50_000L)
                ),
                new SubnetPowerBridgeConfig(true, 1, 20, 25_000L)
        );

        JsonElement json = RouterSlotConfig.CODEC.encodeStart(JsonOps.INSTANCE, original)
                .getOrThrow(IllegalStateException::new);
        RouterSlotConfig decodedJson = RouterSlotConfig.CODEC.parse(JsonOps.INSTANCE, json)
                .getOrThrow(IllegalStateException::new);
        assertEquals(original, decodedJson);

        Tag nbt = RouterSlotConfig.CODEC.encodeStart(NbtOps.INSTANCE, original)
                .getOrThrow(IllegalStateException::new);
        RouterSlotConfig decodedNbt = RouterSlotConfig.CODEC.parse(NbtOps.INSTANCE, nbt)
                .getOrThrow(IllegalStateException::new);
        assertEquals(original, decodedNbt);
    }

    @Test
    void streamCodecAndRuleMutationsValidateAndRecompileImmediately() {
        RouterAclService service = new RouterAclService();
        List<IndexedKeyEntry> keys = List.of(
                new IndexedKeyEntry(1, "minecraft:iron_ingot", Set.of("c:ingots")),
                new IndexedKeyEntry(2, "minecraft:diamond", Set.of("c:gems"))
        );

        RouterSlotConfig cfg = RouterSlotConfig.EMPTY
                .withAddedOrUpdatedRule(new RouterAclRule(
                        0, 0, true, 10, 20,
                        RoutePermissions.VIEW_STOCK | RoutePermissions.ITEM_PUSH,
                        AclFilterMode.WHITELIST,
                        List.of("minecraft:iron_ingot"),
                        100_000L
                ))
                .withAddedOrUpdatedRule(new RouterAclRule(
                        0, 0, true, 10, 20,
                        RoutePermissions.NONE,
                        AclFilterMode.BLACKLIST,
                        List.of("minecraft:iron_ingot"),
                        0L
                ))
                .withPowerBridge(new SubnetPowerBridgeConfig(true, 1, 20, 16_000L));

        assertEquals(2, cfg.rules().size());
        assertEquals(1, cfg.rules().get(0).ruleId());
        assertEquals(2, cfg.rules().get(1).ruleId());

        // StreamCodec round-trip
        ByteBuf buf = Unpooled.buffer();
        try {
            RouterSlotConfig.STREAM_CODEC.encode(buf, cfg);
            RouterSlotConfig decoded = RouterSlotConfig.STREAM_CODEC.decode(buf);
            assertEquals(cfg, decoded);
            cfg = decoded;
        } finally {
            buf.release();
        }

        // Initially rule 1 (ALLOW iron) beats rule 2 (BLACKLIST iron)
        CompiledAclSnapshot snap1 = service.updateRouterConfig(42L, cfg, 800_000L, List.of(10, 20), keys);
        assertTrue(snap1.hasPermission(10, 20, 1, RoutePermissions.ITEM_PUSH));

        // Move blacklist rule 2 UP above rule 1 -> iron immediately blocked
        cfg = cfg.withMovedRuleOrder(2, true);
        CompiledAclSnapshot snap2 = service.updateRouterConfig(42L, cfg, 800_000L, List.of(10, 20), keys);
        assertFalse(snap2.hasPermission(10, 20, 1, RoutePermissions.ITEM_PUSH));

        // Toggle blacklist rule 2 OFF -> iron immediately allowed again
        cfg = cfg.withToggledRule(2);
        CompiledAclSnapshot snap3 = service.updateRouterConfig(42L, cfg, 800_000L, List.of(10, 20), keys);
        assertTrue(snap3.hasPermission(10, 20, 1, RoutePermissions.ITEM_PUSH));
        assertFalse(snap3.hasPermission(10, 20, 2, RoutePermissions.ITEM_PUSH));

        // Validation clamps invalid VLAN IDs and negative caps cleanly
        assertEquals(4094, RouterSlotConfig.clampVlan(9999));
        assertEquals(0, RouterSlotConfig.clampVlan(-5));
        assertEquals(11, BenchmarkBottleneck.ACL_DENIED);
    }

    @Test
    void endToEndTwoColumn48UWithRouterCore8p100gEnforcesDefaultDenyAnd100GbpsCap() {
        SwitchLinkCatalog.SwitchLinkSpec routerSpec = SwitchLinkCatalog.lookup("router_core_8p_100g");
        assertNotNull(routerSpec);
        assertTrue(routerSpec.isL3Router());
        assertEquals(8, routerSpec.uplinkPorts());
        assertEquals(800_000L, routerSpec.l3ThroughputMbps());

        ResourceKeyInterner interner = new ResourceKeyInterner();
        long ironKey = interner.intern(ResourceKind.ITEM, "minecraft:iron_ingot");
        long diamondKey = interner.intern(ResourceKind.ITEM, "minecraft:diamond");
        int ironIdx = CompiledAclSnapshot.keyIndexOf(ironKey);
        int diamondIdx = CompiledAclSnapshot.keyIndexOf(diamondKey);
        List<IndexedKeyEntry> keys = RouterAclService.buildKeyEntries(interner, null, Set.of());

        long routerModuleId = 777L;
        RouterAclService aclService = new RouterAclService();
        FabricTopologyManager fabric = new FabricTopologyManager();

        // Phase A: Default-Deny (no ACL rules) -> 0 Items/Tick and ACL_DENIED
        CompiledAclSnapshot emptyAcl = aclService.updateRouterConfig(
                routerModuleId, RouterSlotConfig.EMPTY, routerSpec.l3ThroughputMbps(), List.of(10, 20), keys
        );
        FabricSnapshot deniedSnap = fabric.rebuildNow(new FabricTopologyManager.FabricGraphInput(
                List.of(
                        new FabricNode(1, 0, false, 400_000L, 0L),
                        new FabricNode(2, 1, false, 400_000L, 0L),
                        new FabricNode(100, -1, true, routerSpec.backplaneMbps(), routerSpec.l3ThroughputMbps())
                                .withCompiledAcl(emptyAcl)
                ),
                List.of(
                        AggregatedLinkEdge.ofSingle(1, 100, 100_000L),
                        AggregatedLinkEdge.ofSingle(2, 100, 100_000L)
                ),
                List.of(new FabricFlowDemand(0, 1, 1, 2, 10, 20, 100_000L))
        ));

        assertTrue(deniedSnap.isAclDenied(0, 1, 10, 20));
        RouterAclService.TransferDecision d1 = aclService.evaluateTransfer(
                routerModuleId, 0, 1, 10, 20, ironIdx, RoutePermissions.ITEM_PUSH, deniedSnap
        );
        assertFalse(d1.allowed());
        assertTrue(d1.aclDenied());
        assertEquals(0L, d1.allowedItemsPerTick());
        assertEquals(1L, aclService.getTelemetry(routerModuleId).getAclDeniedCount());

        // Phase B: Add Whitelist rule (10 -> 20, minecraft:iron_ingot, 100_000 Mbps = 50_000 Items/Tick)
        RouterSlotConfig allowedCfg = RouterSlotConfig.EMPTY.withAddedOrUpdatedRule(new RouterAclRule(
                0, 10, true, 10, 20,
                RoutePermissions.VIEW_STOCK | RoutePermissions.ITEM_PUSH,
                AclFilterMode.WHITELIST,
                List.of("minecraft:iron_ingot"),
                100_000L
        ));
        CompiledAclSnapshot allowedAcl = aclService.updateRouterConfig(
                routerModuleId, allowedCfg, routerSpec.l3ThroughputMbps(), List.of(10, 20), keys
        );
        FabricSnapshot allowedSnap = fabric.rebuildNow(new FabricTopologyManager.FabricGraphInput(
                List.of(
                        new FabricNode(1, 0, false, 400_000L, 0L),
                        new FabricNode(2, 1, false, 400_000L, 0L),
                        new FabricNode(100, -1, true, routerSpec.backplaneMbps(), routerSpec.l3ThroughputMbps())
                                .withCompiledAcl(allowedAcl)
                ),
                List.of(
                        AggregatedLinkEdge.ofSingle(1, 100, 100_000L),
                        AggregatedLinkEdge.ofSingle(2, 100, 100_000L)
                ),
                List.of(new FabricFlowDemand(0, 1, 1, 2, 10, 20, 100_000L))
        ));

        assertFalse(allowedSnap.isAclDenied(0, 1, 10, 20));
        assertEquals(100_000L, allowedSnap.getRouterAllocatedL3Mbps(100));

        // Permitted item: exact 50_000 Items/Tick
        RouterAclService.TransferDecision dIron = aclService.evaluateTransfer(
                routerModuleId, 0, 1, 10, 20, ironIdx, RoutePermissions.ITEM_PUSH, allowedSnap
        );
        assertTrue(dIron.allowed());
        assertFalse(dIron.aclDenied());
        assertEquals(100_000L, dIron.allowedMbps());
        assertEquals(50_000L, dIron.allowedItemsPerTick());
        assertEquals(1L, aclService.getTelemetry(routerModuleId).getRoutedOkCount());

        // Unfiltered item (minecraft:diamond): still blocked as ACL_DENIED
        RouterAclService.TransferDecision dDiamond = aclService.evaluateTransfer(
                routerModuleId, 0, 1, 10, 20, diamondIdx, RoutePermissions.ITEM_PUSH, allowedSnap
        );
        assertFalse(dDiamond.allowed());
        assertTrue(dDiamond.aclDenied());
        assertEquals(0L, dDiamond.allowedItemsPerTick());
        assertEquals(2L, aclService.getTelemetry(routerModuleId).getAclDeniedCount());
    }
}
