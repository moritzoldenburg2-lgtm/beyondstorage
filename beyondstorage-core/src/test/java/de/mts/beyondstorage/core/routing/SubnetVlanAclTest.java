package de.mts.beyondstorage.core.routing;

import de.mts.beyondstorage.core.fabric.AggregatedLinkEdge;
import de.mts.beyondstorage.core.fabric.EcmpFabricSolver;
import de.mts.beyondstorage.core.fabric.FabricFlowDemand;
import de.mts.beyondstorage.core.fabric.FabricNode;
import de.mts.beyondstorage.core.fabric.FabricSnapshot;
import de.mts.beyondstorage.core.network.PowerGridState;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import de.mts.beyondstorage.core.storage.hsm.HsmTieringEngine;
import de.mts.beyondstorage.core.storage.hsm.StorageLayerRole;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Comprehensive verification of the 6 core L3-ACL, VLAN isolation, bandwidth clamping,
 * crafting barrier, HSM boundary, and energy passthrough scenarios.
 */
class SubnetVlanAclTest {
    private static final int IDX_NETHER_STAR = 1;
    private static final int IDX_DIAMOND = 2;
    private static final int IDX_IRON_INGOT = 3;
    private static final int IDX_DIRT = 4;
    private static final int IDX_BS_WAFER = 5;

    private static List<RouterAclCompiler.IndexedKeyEntry> sampleKeys() {
        return List.of(
                new RouterAclCompiler.IndexedKeyEntry(IDX_NETHER_STAR, "minecraft:nether_star", Set.of("c:rare_materials")),
                new RouterAclCompiler.IndexedKeyEntry(IDX_DIAMOND, "minecraft:diamond", Set.of("c:rare_materials", "c:gems")),
                new RouterAclCompiler.IndexedKeyEntry(IDX_IRON_INGOT, "minecraft:iron_ingot", Set.of("c:ingots")),
                new RouterAclCompiler.IndexedKeyEntry(IDX_DIRT, "minecraft:dirt", Set.of()),
                new RouterAclCompiler.IndexedKeyEntry(IDX_BS_WAFER, "beyondstorage:silicon_wafer", Set.of("beyondstorage:wafers"))
        );
    }

    @Test
    void scenario1DefaultDenyIsolationAndHsmBoundary() {
        CompiledAclSnapshot emptyCompiled = RouterAclCompiler.compile(
                List.of(), 800_000L, List.of(10, 20), sampleKeys()
        );
        assertEquals(0, emptyCompiled.getRouteCount());

        // Cross-VLAN strictly denied
        for (int perm : new int[]{
                RoutePermissions.VIEW_STOCK,
                RoutePermissions.ITEM_PULL,
                RoutePermissions.ITEM_PUSH,
                RoutePermissions.CRAFT_REQUEST,
                RoutePermissions.CRAFT_PROVIDE
        }) {
            assertFalse(emptyCompiled.hasPermission(10, 20, IDX_IRON_INGOT, perm));
            assertFalse(emptyCompiled.hasPermission(20, 10, IDX_IRON_INGOT, perm));
            assertTrue(emptyCompiled.hasPermission(10, 10, IDX_IRON_INGOT, perm));
        }
        assertEquals(0L, emptyCompiled.getRouteBandwidthCapMbps(10, 20));
        assertEquals(Long.MAX_VALUE, emptyCompiled.getRouteBandwidthCapMbps(10, 10));

        // HSM destaging must NOT cross VLAN 10 -> VLAN 20 without explicit ITEM_PUSH
        StoragePool pool = new StoragePool();
        StoragePartition hotVlan10 = new StoragePartition(1, ResourceKind.ITEM, 1000, 5, 14, 100, 0);
        hotVlan10.setVolumeId(0);
        hotVlan10.setLayerRole(StorageLayerRole.HOT_CACHE, false);
        hotVlan10.setRackColumnIndex(0);
        hotVlan10.setVlanId(10);

        StoragePartition coldVlan20 = new StoragePartition(2, ResourceKind.ITEM, 5000, 1, 10, 200, 0);
        coldVlan20.setVolumeId(0);
        coldVlan20.setLayerRole(StorageLayerRole.COLD_BULK, false);
        coldVlan20.setRackColumnIndex(1);
        coldVlan20.setVlanId(20);

        pool.mount(hotVlan10);
        pool.mount(coldVlan20);
        pool.configureServerBandwidth(100, 1_000_000L);
        pool.configureServerBandwidth(200, 1_000_000L);

        long ironKey = ResourceKey.pack(ResourceKind.ITEM, IDX_IRON_INGOT);
        hotVlan10.insert(ironKey, 900L, false);

        HsmTieringEngine hsm = pool.getHsmEngine();
        hsm.setAclSnapshot(emptyCompiled);
        hsm.tick(1L, FabricSnapshot.EMPTY);

        assertEquals(900L, hotVlan10.getAmount(ironKey), "HSM must not destage across VLANs under Default-Deny");
        assertEquals(0L, coldVlan20.getAmount(ironKey), "VLAN 20 cold partition must stay empty");

        // Granting explicit ITEM_PUSH on 10 -> 20 unlocks HSM destaging across the boundary
        CompiledAclSnapshot allowPush = RouterAclCompiler.compile(
                List.of(new RouterAclRule(1, 10, true, 10, 20, RoutePermissions.ITEM_PUSH,
                        AclFilterMode.ALLOW_ALL, List.of(), 0L)),
                800_000L,
                List.of(10, 20),
                sampleKeys()
        );
        hsm.setAclSnapshot(allowPush);
        hsm.tick(2L, FabricSnapshot.EMPTY);

        assertTrue(coldVlan20.getAmount(ironKey) > 0L, "HSM should destage once ITEM_PUSH is explicitly allowed");
    }

    @Test
    void scenario2WhitelistVsBlacklistAndPriorityFirstMatchWins() {
        List<RouterAclRule> rules = List.of(
                // Lower priority rule listed first to verify compiler sorts by priority
                new RouterAclRule(2, 20, true, 10, 20,
                        RoutePermissions.VIEW_STOCK | RoutePermissions.ITEM_PULL,
                        AclFilterMode.WHITELIST,
                        List.of("#c:rare_materials", "beyondstorage:*"),
                        0L),
                // Higher priority blacklist explicitly blocks minecraft:nether_star
                new RouterAclRule(1, 10, true, 10, 20,
                        RoutePermissions.NONE,
                        AclFilterMode.BLACKLIST,
                        List.of("minecraft:nether_star"),
                        0L)
        );
        CompiledAclSnapshot snap = RouterAclCompiler.compile(rules, 800_000L, List.of(10, 20), sampleKeys());

        // Explicitly blacklisted item is denied despite matching #c:rare_materials in rule 2
        assertEquals(RoutePermissions.NONE, snap.getPermissions(10, 20, IDX_NETHER_STAR));
        assertFalse(snap.hasPermission(10, 20, IDX_NETHER_STAR, RoutePermissions.ITEM_PULL));

        // Tag-matched and mod-wildcard-matched items are allowed by lower-priority rule 2
        assertTrue(snap.hasPermission(10, 20, IDX_DIAMOND, RoutePermissions.VIEW_STOCK));
        assertTrue(snap.hasPermission(10, 20, IDX_DIAMOND, RoutePermissions.ITEM_PULL));
        assertFalse(snap.hasPermission(10, 20, IDX_DIAMOND, RoutePermissions.ITEM_PUSH));

        assertTrue(snap.hasPermission(10, 20, IDX_BS_WAFER, RoutePermissions.ITEM_PULL));

        // Unlisted item falls through to Default-Deny
        assertEquals(RoutePermissions.NONE, snap.getPermissions(10, 20, IDX_DIRT));
        assertEquals(RoutePermissions.NONE, snap.getPermissions(10, 20, IDX_IRON_INGOT));

        // Reverse direction has no rule -> Default-Deny
        assertEquals(RoutePermissions.NONE, snap.getPermissions(20, 10, IDX_DIAMOND));
    }

    @Test
    void scenario3AsymmetricFactorySubnetOneWayPush() {
        List<RouterAclRule> rules = List.of(
                new RouterAclRule(1, 10, true, 20, 1,
                        RoutePermissions.ITEM_PUSH | RoutePermissions.VIEW_STOCK,
                        AclFilterMode.ALLOW_ALL,
                        List.of(),
                        0L)
        );
        CompiledAclSnapshot snap = RouterAclCompiler.compile(rules, 800_000L, List.of(1, 20), sampleKeys());

        assertTrue(snap.hasPermission(20, 1, IDX_IRON_INGOT, RoutePermissions.ITEM_PUSH));
        assertTrue(snap.hasPermission(20, 1, IDX_IRON_INGOT, RoutePermissions.VIEW_STOCK));
        assertFalse(snap.hasPermission(20, 1, IDX_IRON_INGOT, RoutePermissions.ITEM_PULL));
        assertFalse(snap.hasPermission(20, 1, IDX_IRON_INGOT, RoutePermissions.CRAFT_REQUEST));

        // Main net (VLAN 1) cannot pull from or push into isolated factory cell (VLAN 20)
        assertFalse(snap.hasPermission(1, 20, IDX_IRON_INGOT, RoutePermissions.ITEM_PULL));
        assertFalse(snap.hasPermission(1, 20, IDX_IRON_INGOT, RoutePermissions.ITEM_PUSH));
        assertFalse(snap.hasPermission(1, 20, IDX_IRON_INGOT, RoutePermissions.VIEW_STOCK));
    }

    @Test
    void scenario4CraftingBarrierRequiresExplicitCraftRequestAndProvide() {
        List<RouterAclRule> rules = List.of(
                new RouterAclRule(1, 10, true, 1, 20,
                        RoutePermissions.CRAFT_REQUEST,
                        AclFilterMode.WHITELIST,
                        List.of("beyondstorage:silicon_wafer"),
                        0L),
                new RouterAclRule(2, 10, true, 20, 1,
                        RoutePermissions.CRAFT_PROVIDE,
                        AclFilterMode.WHITELIST,
                        List.of("beyondstorage:silicon_wafer"),
                        0L)
        );
        CompiledAclSnapshot snap = RouterAclCompiler.compile(rules, 800_000L, List.of(1, 20), sampleKeys());

        assertTrue(snap.hasPermission(1, 20, IDX_BS_WAFER, RoutePermissions.CRAFT_REQUEST));
        assertFalse(snap.hasPermission(1, 20, IDX_BS_WAFER, RoutePermissions.ITEM_PULL));
        assertTrue(snap.hasPermission(20, 1, IDX_BS_WAFER, RoutePermissions.CRAFT_PROVIDE));
        assertFalse(snap.hasPermission(1, 20, IDX_IRON_INGOT, RoutePermissions.CRAFT_REQUEST));
        assertFalse(snap.hasPermission(20, 1, IDX_IRON_INGOT, RoutePermissions.CRAFT_PROVIDE));
    }

    @Test
    void scenario5RouteBandwidthClampWithoutThrottlingOtherVlansAndAclDeniedTelemetry() {
        List<RouterAclRule> rules = List.of(
                // Clamp VLAN 10 -> 20 to 50_000 Mbps (25_000 Items/Tick)
                new RouterAclRule(1, 10, true, 10, 20,
                        RoutePermissions.ITEM_PUSH | RoutePermissions.VIEW_STOCK,
                        AclFilterMode.ALLOW_ALL,
                        List.of(),
                        50_000L),
                // Unlimited VLAN 30 -> 40 on the SAME 800G router
                new RouterAclRule(2, 10, true, 30, 40,
                        RoutePermissions.ITEM_PUSH,
                        AclFilterMode.ALLOW_ALL,
                        List.of(),
                        0L)
        );
        CompiledAclSnapshot routerAcl = RouterAclCompiler.compile(
                rules, 800_000L, List.of(10, 20, 30, 40), sampleKeys()
        );
        assertEquals(50_000L, routerAcl.getRouteBandwidthCapMbps(10, 20));
        assertEquals(800_000L, routerAcl.getRouteBandwidthCapMbps(30, 40));

        FabricNode col0 = new FabricNode(1, 0, false, 400_000L, 0L);
        FabricNode col1 = new FabricNode(2, 1, false, 400_000L, 0L);
        FabricNode col2 = new FabricNode(3, 2, false, 400_000L, 0L);
        FabricNode col3 = new FabricNode(4, 3, false, 400_000L, 0L);
        FabricNode router800g = new FabricNode(100, -1, true, 800_000L, 800_000L)
                .withCompiledAcl(routerAcl);

        FabricSnapshot snapshot = EcmpFabricSolver.solve(
                List.of(col0, col1, col2, col3, router800g),
                List.of(
                        AggregatedLinkEdge.ofSingle(1, 100, 400_000L),
                        AggregatedLinkEdge.ofSingle(2, 100, 400_000L),
                        AggregatedLinkEdge.ofSingle(3, 100, 400_000L),
                        AggregatedLinkEdge.ofSingle(4, 100, 400_000L)
                ),
                List.of(
                        new FabricFlowDemand(0, 1, 1, 2, 10, 20, 400_000L),
                        new FabricFlowDemand(2, 3, 3, 4, 30, 40, 400_000L),
                        new FabricFlowDemand(0, 2, 1, 3, 10, 30, 100_000L)
                )
        );

        assertEquals(50_000L, snapshot.getAllowedMbps(0, 1, 10, 20));
        assertEquals(25_000L, snapshot.getAllowedItemsPerTick(0, 1, 10, 20));
        assertEquals(400_000L, snapshot.getAllowedMbps(2, 3, 30, 40),
                "Other VLAN routes on the same 800G router must not be throttled by VLAN 10->20's cap");
        assertEquals(0L, snapshot.getAllowedMbps(0, 2, 10, 30));
        assertTrue(snapshot.isAclDenied(0, 2, 10, 30));
        assertFalse(snapshot.isAclDenied(0, 1, 10, 20));
        assertEquals(450_000L, snapshot.getRouterAllocatedL3Mbps(100));
    }

    @Test
    void scenario6EnergyPassthroughChargesTargetUpsWithoutOpeningAclPermissions() {
        PowerGridState mainGrid = new PowerGridState();
        mainGrid.configureUps(1_000_000L, 100_000L);
        mainGrid.setStoredFe(500_000L);
        mainGrid.stepTick(100_000L, 10_000L, false);

        PowerGridState subGrid = new PowerGridState();
        subGrid.configureUps(200_000L, 15_000L);
        subGrid.setStoredFe(0L);

        SubnetPowerBridgeConfig bridge = new SubnetPowerBridgeConfig(true, 1, 20, 25_000L);
        long transferred = SubnetPowerBridge.stepBridgedTargetTick(mainGrid, subGrid, 0L, 10_000L, false, bridge);

        assertEquals(25_000L, transferred);
        assertTrue(subGrid.isPowered());
        assertEquals(15_000L, subGrid.getStoredFe(), "Target UPS should charge with surplus up to IO limit");
        assertFalse(subGrid.isDischargingUps());

        // Main grid outage: target subnet UPS seamlessly takes over
        mainGrid.setStoredFe(0L);
        mainGrid.stepTick(0L, 10_000L, false);
        assertFalse(mainGrid.isPowered());

        long outageTransfer = SubnetPowerBridge.stepBridgedTargetTick(mainGrid, subGrid, 0L, 10_000L, false, bridge);
        assertEquals(0L, outageTransfer);
        assertTrue(subGrid.isPowered(), "Target subnet UPS must keep subnet powered during main outage");
        assertTrue(subGrid.isDischargingUps());
        assertEquals(5_000L, subGrid.getStoredFe());

        // ACL remains Default-Deny even while power bridge is active
        assertFalse(CompiledAclSnapshot.DEFAULT_DENY.hasPermission(1, 20, IDX_IRON_INGOT, RoutePermissions.VIEW_STOCK));
        assertFalse(CompiledAclSnapshot.DEFAULT_DENY.hasPermission(1, 20, IDX_IRON_INGOT, RoutePermissions.ITEM_PULL));
    }
}
