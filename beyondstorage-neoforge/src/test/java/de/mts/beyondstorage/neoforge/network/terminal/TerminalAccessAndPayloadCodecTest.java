package de.mts.beyondstorage.neoforge.network.terminal;

import de.mts.beyondstorage.core.crafting.CompileStatus;
import de.mts.beyondstorage.core.crafting.NodeExecutionKind;
import de.mts.beyondstorage.core.crafting.PlanValidity;
import de.mts.beyondstorage.core.rack.CoolingMode;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.neoforge.menu.TerminalAccessSource;
import de.mts.beyondstorage.neoforge.runtime.AccessPointRegistry;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless JUnit 5 verification for {@link TerminalAccessSource}, all Phase 3.0B terminal
 * {@code StreamCodec} roundtrips, urgency sorting, and wireless AP roaming rules.
 */
class TerminalAccessAndPayloadCodecTest {
    private static final Identifier OVERWORLD = Identifier.withDefaultNamespace("overworld");
    private static final Identifier NETHER = Identifier.withDefaultNamespace("the_nether");

    private static RegistryFriendlyByteBuf newRegBuf() {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
    }

    @Test
    void terminalAccessSourceRoundTripsAllThreeKinds() {
        List<TerminalAccessSource> sources = List.of(
                TerminalAccessSource.blockTerminal(new BlockPos(10, 64, -20)),
                TerminalAccessSource.rackKvm(new BlockPos(-5, 70, 12), 14),
                TerminalAccessSource.wirelessTablet(99L, OVERWORLD, 4, InteractionHand.OFF_HAND)
        );
        for (TerminalAccessSource src : sources) {
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            TerminalAccessSource.STREAM_CODEC.encode(buf, src);
            TerminalAccessSource decoded = TerminalAccessSource.STREAM_CODEC.decode(buf);
            assertEquals(src, decoded);
            assertEquals(0, buf.readableBytes());
        }
    }

    @Test
    void terminalStorageDeltaPayloadRoundTripsEmptyAndPopulated() {
        TerminalHeaderSnapshot header = new TerminalHeaderSnapshot(7L, true, false, false, true, true, 2, 8, 42L);
        TerminalStorageDeltaPayload empty = new TerminalStorageDeltaPayload(
                header, List.of(), 0L, 1000L, 0L, 5000L, 0L, 128000L, List.of()
        );
        RegistryFriendlyByteBuf emptyBuf = newRegBuf();
        TerminalStorageDeltaPayload.STREAM_CODEC.encode(emptyBuf, empty);
        assertEquals(empty, TerminalStorageDeltaPayload.STREAM_CODEC.decode(emptyBuf));
        assertEquals(0, emptyBuf.readableBytes());

        TerminalStorageDeltaPayload populated = new TerminalStorageDeltaPayload(
                header,
                List.of(
                        new TerminalStorageDeltaPayload.StorageEntryView(
                                101L, ResourceKind.ITEM, Identifier.withDefaultNamespace("iron_ingot"),
                                Optional.empty(), 2048L, true, false
                        ),
                        new TerminalStorageDeltaPayload.StorageEntryView(
                                202L, ResourceKind.FLUID, Identifier.fromNamespaceAndPath("beyondstorage", "liquid_monosilicon"),
                                Optional.empty(), 16000L, false, true
                        )
                ),
                2048L, 16384L, 16000L, 64000L, 4200L, 128000L,
                List.of(
                        new TerminalStorageDeltaPayload.RecentJobSummary(
                                55L, Identifier.fromNamespaceAndPath("beyondstorage", "silicon_wafer"),
                                ResourceKind.ITEM, (byte) 1, 75
                        )
                ),
                List.of(
                        new TerminalStorageDeltaPayload.MiniJobEntry(55L, "silicon wafer", 32L, 75)
                ),
                1200L, 3000L, 4200L, 128000L, 2500L, 64000L
        );
        RegistryFriendlyByteBuf buf = newRegBuf();
        TerminalStorageDeltaPayload.STREAM_CODEC.encode(buf, populated);
        TerminalStorageDeltaPayload decoded = TerminalStorageDeltaPayload.STREAM_CODEC.decode(buf);
        assertEquals(populated, decoded);
        assertEquals(0, buf.readableBytes());
    }

    @Test
    void terminalComputeTopologyRecipesAndPlanPreviewRoundTrip() {
        TerminalHeaderSnapshot header = new TerminalHeaderSnapshot(3L, true, false, true, false, false, -1, 0, 11L);

        TerminalComputeDeltaPayload compute = new TerminalComputeDeltaPayload(
                header, 4, 16, 2, 8, 32, 4,
                65536L, 16384L, 32768L, 24576L, true,
                2, 4, 1200L, 2400L, 512L,
                List.of(new TerminalComputeDeltaPayload.ActiveJobView(
                        9L, Identifier.fromNamespaceAndPath("beyondstorage", "logic_die"),
                        ResourceKind.ITEM, 64L, (byte) 1, 0.5f, 120L, 3, 1
                )),
                List.of(new TerminalComputeDeltaPayload.PinnedPlanView(
                        12L, Identifier.withDefaultNamespace("iron_block"),
                        ResourceKind.ITEM, 16L, 2048L, PlanValidity.STALE_RECIPE_CHANGED
                )),
                List.of(new TerminalComputeDeltaPayload.RecentJobView(
                        15L, Identifier.withDefaultNamespace("wooden_pickaxe"),
                        ResourceKind.ITEM, 1L, (byte) 4, 1L
                ))
        );
        RegistryFriendlyByteBuf cBuf = newRegBuf();
        TerminalComputeDeltaPayload.STREAM_CODEC.encode(cBuf, compute);
        assertEquals(compute, TerminalComputeDeltaPayload.STREAM_CODEC.decode(cBuf));
        assertEquals(0, cBuf.readableBytes());

        TerminalTopologyDeltaPayload topology = new TerminalTopologyDeltaPayload(
                header, 13, 24, 2, 4, 3, 1, 1, 1, 0, 1,
                16000L, 256000L, 1240L, 5_000_000L, 16_000_000L, true, 4032L,
                List.of(new TerminalTopologyDeltaPayload.RackHealthView(
                        1L, new BlockPos(0, 64, 0), true, 12, 800, 200, 1200, 1000,
                        1.0, CoolingMode.FLUID, true, true
                )),
                List.of(new TerminalTopologyDeltaPayload.SubnetView(
                        7L, 3L, 8L, false, 1, true, 500L, 1200L, 2, 4
                )),
                false,
                6000L, 10000L, 16000L, 256000L, 8000L, 64000L,
                List.of(new TerminalTopologyDeltaPayload.ServerUtilizationView(
                        101L, 1L, new BlockPos(0, 64, 0), net.minecraft.core.Direction.SOUTH,
                        (byte) 0, (byte) 4, "4U Storage Cluster", (byte) 1,
                        8000L, 64000L, 12000L, 100000L, 180, 360
                ))
        );
        assertEquals(topology.portsUsed(), topology.sumPortBreakdown());
        RegistryFriendlyByteBuf tBuf = newRegBuf();
        TerminalTopologyDeltaPayload.STREAM_CODEC.encode(tBuf, topology);
        assertEquals(topology, TerminalTopologyDeltaPayload.STREAM_CODEC.decode(tBuf));
        assertEquals(0, tBuf.readableBytes());

        TerminalTopologyDeltaPayload creativeTopology = new TerminalTopologyDeltaPayload(
                header, 4, 16, 2, 1, 1, 0, 0, 0, 0,
                0L, 64_000L, 50_000L, 0L, 0L, false, Long.MAX_VALUE,
                topology.racks(), topology.subnets(), true
        );
        RegistryFriendlyByteBuf ctBuf = newRegBuf();
        TerminalTopologyDeltaPayload.STREAM_CODEC.encode(ctBuf, creativeTopology);
        TerminalTopologyDeltaPayload decodedCreative = TerminalTopologyDeltaPayload.STREAM_CODEC.decode(ctBuf);
        assertEquals(creativeTopology, decodedCreative);
        assertTrue(decodedCreative.creativePowered());
        assertEquals(0, ctBuf.readableBytes());

        TerminalRecipesDeltaPayload recipes = new TerminalRecipesDeltaPayload(
                header,
                List.of(new TerminalRecipesDeltaPayload.RecipeView(
                        17, 501L, Identifier.fromNamespaceAndPath("beyondstorage", "silicon_wafer"),
                        ResourceKind.ITEM, 4L, NodeExecutionKind.VIRTUAL_EMULATED,
                        2, 6, 2, 3200L, "Wafer Press"
                ))
        );
        RegistryFriendlyByteBuf rBuf = newRegBuf();
        TerminalRecipesDeltaPayload.STREAM_CODEC.encode(rBuf, recipes);
        assertEquals(recipes, TerminalRecipesDeltaPayload.STREAM_CODEC.decode(rBuf));
        assertEquals(0, rBuf.readableBytes());

        TerminalPlanPreviewPayload preview = new TerminalPlanPreviewPayload(
                88L, TerminalPlanPreviewPayload.STATE_READY, 12, 12, true,
                CompileStatus.OK, PlanValidity.VALID,
                501L, Identifier.fromNamespaceAndPath("beyondstorage", "silicon_wafer"),
                ResourceKind.ITEM, 16L, 4096L, 32768L, true, 4, 8000L, 240L, 4, 1,
                List.of(new TerminalPlanPreviewPayload.PlanMaterialLine(
                        Identifier.fromNamespaceAndPath("beyondstorage", "raw_silicate"),
                        ResourceKind.ITEM, 32L, 10L, 22L
                ))
        );
        RegistryFriendlyByteBuf pBuf = newRegBuf();
        TerminalPlanPreviewPayload.STREAM_CODEC.encode(pBuf, preview);
        assertEquals(preview, TerminalPlanPreviewPayload.STREAM_CODEC.decode(pBuf));
        assertEquals(0, pBuf.readableBytes());
    }

    @Test
    void terminalActionPayloadRoundTripsAllNineActions() {
        List<TerminalActionPayload> actions = List.of(
                TerminalActionPayload.switchTab(2),
                TerminalActionPayload.storageExtract(123L, TerminalActionPayload.EXTRACT_HALF_STACK),
                TerminalActionPayload.storageInsertCarried(true),
                TerminalActionPayload.requestCraftPlan(456L, 64L),
                TerminalActionPayload.confirmCraftPlan(789L, true),
                TerminalActionPayload.cancelCraftPlanRequest(789L),
                TerminalActionPayload.startPinnedPlan(111L),
                TerminalActionPayload.unpinPlan(111L),
                TerminalActionPayload.cancelJob(222L)
        );
        for (TerminalActionPayload action : actions) {
            RegistryFriendlyByteBuf buf = newRegBuf();
            TerminalActionPayload.STREAM_CODEC.encode(buf, action);
            assertEquals(action, TerminalActionPayload.STREAM_CODEC.decode(buf));
            assertEquals(0, buf.readableBytes());
        }
    }

    @Test
    void rackHealthUrgencySortsCriticalBeforeWarningBeforeNominalWithDistinctTowerCapacities() {
        RackState passiveTowerRack = new RackState(1L);
        passiveTowerRack.setCoolingTower(true, false);
        passiveTowerRack.updateExternalCoolingState(CoolingMode.AIR, 600);
        RackState activeTowerRack = new RackState(2L);
        activeTowerRack.setCoolingTowerProfile(true, true, 1_000, 2_000, 300, 320);
        activeTowerRack.updateExternalCoolingState(CoolingMode.FLUID, 2_000);
        assertTrue(activeTowerRack.getActiveExternalCoolingHu() > passiveTowerRack.getActiveExternalCoolingHu());

        TerminalTopologyDeltaPayload.RackHealthView nominal = new TerminalTopologyDeltaPayload.RackHealthView(
                10L, BlockPos.ZERO, true, 8, 400, 200, 2200,
                activeTowerRack.getTotalCoolingCapacityHu(true), 1.0, CoolingMode.FLUID, true, true
        );
        TerminalTopologyDeltaPayload.RackHealthView warning = new TerminalTopologyDeltaPayload.RackHealthView(
                20L, BlockPos.ZERO, false, 10, 540, 200, 1200,
                passiveTowerRack.getTotalCoolingCapacityHu(true), 1.0, CoolingMode.AIR, true, false
        ); // 540 / 600 = 90% > 85%
        TerminalTopologyDeltaPayload.RackHealthView throttled = new TerminalTopologyDeltaPayload.RackHealthView(
                30L, BlockPos.ZERO, false, 14, 900, 200, 1200,
                passiveTowerRack.getTotalCoolingCapacityHu(true), 0.55, CoolingMode.AIR, true, false
        );

        List<TerminalTopologyDeltaPayload.RackHealthView> sortedPowered =
                TerminalTopologyDeltaPayload.sortByUrgency(List.of(nominal, warning, throttled), true);
        assertEquals(List.of(30L, 20L, 10L), sortedPowered.stream().map(TerminalTopologyDeltaPayload.RackHealthView::rackId).toList());
        assertEquals(TerminalTopologyDeltaPayload.RackHealthView.URGENCY_CRITICAL, throttled.urgencyTier(true));
        assertEquals(TerminalTopologyDeltaPayload.RackHealthView.URGENCY_WARNING, warning.urgencyTier(true));
        assertEquals(TerminalTopologyDeltaPayload.RackHealthView.URGENCY_NOMINAL, nominal.urgencyTier(true));

        // Unpowered network promotes every rack to critical urgency
        assertEquals(TerminalTopologyDeltaPayload.RackHealthView.URGENCY_CRITICAL, nominal.urgencyTier(false));
        assertFalse(nominal.heatUtilizationRatio() > warning.heatUtilizationRatio());
    }

    @Test
    void wirelessRoamingSupportsApHandoffAndAllDisconnectReasons() {
        AccessPointRegistry registry = new AccessPointRegistry();
        registry.upsert(new NodePos(OVERWORLD.toString(), 0, 64, 0), 5L, 4, 40);
        registry.upsert(new NodePos(OVERWORLD.toString(), 128, 64, 0), 5L, 4, 40); // chunkX = 8

        // In range of AP #1
        AccessPointRegistry.WirelessQueryResult ap1 = TerminalAccessSource.evaluateWirelessRoaming(
                registry, 5L, OVERWORLD, true, true, true, false, OVERWORLD.toString(), 2, 0
        );
        assertEquals(AccessPointRegistry.WirelessStatus.CONNECTED, ap1.status());
        assertEquals(2, ap1.chebyshevDistance());

        // Seamlessly hand off into AP #2 while outside AP #1's radius
        AccessPointRegistry.WirelessQueryResult ap2 = TerminalAccessSource.evaluateWirelessRoaming(
                registry, 5L, OVERWORLD, true, true, true, false, OVERWORLD.toString(), 9, 0
        );
        assertEquals(AccessPointRegistry.WirelessStatus.CONNECTED, ap2.status());
        assertEquals(1, ap2.chebyshevDistance());

        // Outside all APs
        AccessPointRegistry.WirelessQueryResult outOfRange = TerminalAccessSource.evaluateWirelessRoaming(
                registry, 5L, OVERWORLD, true, true, true, false, OVERWORLD.toString(), 20, 0
        );
        assertEquals(AccessPointRegistry.WirelessStatus.OUT_OF_RANGE, outOfRange.status());

        // Wrong dimension
        AccessPointRegistry.WirelessQueryResult wrongDim = TerminalAccessSource.evaluateWirelessRoaming(
                registry, 5L, OVERWORLD, true, true, true, false, NETHER.toString(), 0, 0
        );
        assertEquals(AccessPointRegistry.WirelessStatus.WRONG_DIMENSION, wrongDim.status());

        // Unpowered
        AccessPointRegistry.WirelessQueryResult unpowered = TerminalAccessSource.evaluateWirelessRoaming(
                registry, 5L, OVERWORLD, true, true, false, false, OVERWORLD.toString(), 0, 0
        );
        assertEquals(AccessPointRegistry.WirelessStatus.UNPOWERED, unpowered.status());

        // Missing tablet
        AccessPointRegistry.WirelessQueryResult missing = TerminalAccessSource.evaluateWirelessRoaming(
                registry, 5L, OVERWORLD, false, true, true, false, OVERWORLD.toString(), 0, 0
        );
        assertEquals(AccessPointRegistry.WirelessStatus.UNBOUND, missing.status());

        // Port deficit
        AccessPointRegistry.WirelessQueryResult portDeficit = TerminalAccessSource.evaluateWirelessRoaming(
                registry, 5L, OVERWORLD, true, true, true, true, OVERWORLD.toString(), 0, 0
        );
        assertEquals(AccessPointRegistry.WirelessStatus.PORT_DEFICIT, portDeficit.status());
    }
}
