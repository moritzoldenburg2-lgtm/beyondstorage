package de.mts.beyondstorage.neoforge.fabric;

import de.mts.beyondstorage.core.fabric.AggregatedLinkEdge;
import de.mts.beyondstorage.core.fabric.FabricFlowDemand;
import de.mts.beyondstorage.core.fabric.FabricNode;
import de.mts.beyondstorage.core.fabric.FabricSnapshot;
import de.mts.beyondstorage.core.fabric.LinkStandard;
import de.mts.beyondstorage.core.rack.column.RackColumnId;
import de.mts.beyondstorage.core.rack.column.RackColumnTopology;
import de.mts.beyondstorage.core.rack.column.SwitchMountRole;
import de.mts.beyondstorage.core.rack.column.VirtualPatchEntry;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Strictly FML-free headless JUnit 5 verification for {@link SwitchLinkCatalog},
 * {@link RackColumnScannerLogic}, and {@link FabricTopologyManager}.
 */
class RackColumnAndFabricIntegrationTest {

    @Test
    void switchLinkCatalogMatchesDatapackPortsAndLinkStandards() {
        int[] expectedMbps = {1_000, 10_000, 25_000, 100_000, 400_000, 800_000};
        int[] expectedAPorts = {12, 24, 36, 48, 64, 96};
        int[] expectedBPorts = {4, 6, 8, 12, 16, 24};

        for (int i = 0; i < 6; i++) {
            int tier = i + 1;
            String pathA = "switch_a_t" + tier;
            String pathB = "switch_b_t" + tier;

            SwitchLinkCatalog.SwitchLinkSpec specA = SwitchLinkCatalog.lookup(pathA);
            SwitchLinkCatalog.SwitchLinkSpec specANs = SwitchLinkCatalog.lookup("beyondstorage:" + pathA);
            SwitchLinkCatalog.SwitchLinkSpec specB = SwitchLinkCatalog.lookup(pathB);

            assertNotNull(specA);
            assertEquals(specA, specANs);
            assertNotNull(specB);

            assertFalse(specA.classB());
            assertFalse(specA.isL3Router());
            assertTrue(specB.classB());
            assertFalse(specB.isL3Router());

            assertEquals(expectedMbps[i], specA.linkClassMbps());
            assertEquals(expectedMbps[i], specB.linkClassMbps());
            assertEquals(expectedMbps[i], SwitchLinkCatalog.linkClassMbpsForTier(tier));

            assertEquals(expectedAPorts[i], specA.totalPorts());
            assertEquals(expectedBPorts[i], specB.totalPorts());
            assertTrue(specA.downlinkPorts() > specB.downlinkPorts(), "Class A should have higher downlink density");
            assertTrue(specB.uplinkPorts() > specA.uplinkPorts(), "Class B should have more uplink ports");
            assertTrue(specB.backplaneMbps() > specA.backplaneMbps(), "Class B should have higher backplane");
        }

        SwitchLinkCatalog.SwitchLinkSpec router = SwitchLinkCatalog.lookup("beyondstorage:router_module");
        assertNotNull(router);
        assertTrue(router.isL3Router());
        assertTrue(SwitchLinkCatalog.isRouter("router_module"));
        assertFalse(SwitchLinkCatalog.isSwitch("router_module"));
        assertTrue(SwitchLinkCatalog.isSwitchOrRouter("switch_a_t1"));
        assertEquals(LinkStandard.LINK_100G.mbps(), router.l3ThroughputMbps());

        SwitchLinkCatalog.SwitchLinkSpec scaledRouter = SwitchLinkCatalog.routerSpecForThroughput(400_000);
        assertTrue(scaledRouter.isL3Router());
        assertEquals(400_000L, scaledRouter.l3ThroughputMbps());

        assertNull(SwitchLinkCatalog.lookup(null));
        assertNull(SwitchLinkCatalog.lookup(""));
        assertNull(SwitchLinkCatalog.lookup("minecraft:stone"));
        assertNull(SwitchLinkCatalog.lookup("other:switch_a_t1"));
        assertNull(SwitchLinkCatalog.lookup("beyondstorage:unknown_module"));
        assertTrue(SwitchLinkCatalog.allSpecs().size() >= 13,
                "SwitchLinkCatalog must retain at least the 13 built-in legacy specs");
        for (int t = 1; t <= 6; t++) {
            assertNotNull(SwitchLinkCatalog.lookup("switch_a_t" + t));
            assertNotNull(SwitchLinkCatalog.lookup("switch_b_t" + t));
        }
        assertNotNull(SwitchLinkCatalog.lookup("router_module"));
    }

    @Test
    void fourBlockColumnMergesAndFiveBlockStackSplitsDeterministically() {
        Map<Long, RackColumnTopology.SegmentInput> world = new HashMap<>();
        SwitchLinkCatalog.SwitchLinkSpec sw = SwitchLinkCatalog.lookup("switch_a_t2");
        assertNotNull(sw);

        for (int y = 0; y < 4; y++) {
            long p = RackColumnId.packBlockPos(10, y, -5);
            List<RackColumnTopology.SwitchCandidate> switches = (y == 3)
                    ? List.of(sw.toCandidate(15))
                    : List.of();
            world.put(p, new RackColumnTopology.SegmentInput(p, 0, switches, List.of(0, 4)));
        }

        RackColumnScannerLogic.SegmentProbe probe = (x, y, z) -> world.get(RackColumnId.packBlockPos(x, y, z));

        RackColumnScannerLogic.ScanResult fourBlock = RackColumnScannerLogic.scanAndReconcileAt(10, 2, -5, probe, Map.of());
        assertEquals(1, fourBlock.columns().size());
        assertEquals(4, fourBlock.columns().getFirst().segmentCount());
        assertEquals(64, fourBlock.columns().getFirst().totalUnits());
        assertEquals(SwitchMountRole.TOR_PRIMARY, fourBlock.switchRole(RackColumnId.packBlockPos(10, 3, -5), 15));

        // Add a 5th contiguous block on top and verify probing bottom, middle, or top always yields 4 + 1.
        long fifthPos = RackColumnId.packBlockPos(10, 4, -5);
        world.put(fifthPos, new RackColumnTopology.SegmentInput(fifthPos, 0, List.of(), List.of(2)));

        for (int probeY : new int[]{0, 2, 4}) {
            RackColumnScannerLogic.ScanResult split = RackColumnScannerLogic.scanAndReconcileAt(10, probeY, -5, probe, Map.of());
            assertEquals(2, split.columns().size(), "5-block stack must split into 2 columns from y=" + probeY);
            assertEquals(4, split.columns().get(0).segmentCount());
            assertEquals(1, split.columns().get(1).segmentCount());
            assertEquals(RackColumnId.of(10, 0, -5), split.columns().get(0).columnId());
            assertEquals(RackColumnId.of(10, 4, -5), split.columns().get(1).columnId());
        }
    }

    @Test
    void middleBlockRemovalSplitsColumnAndPreservesRelativeUnitAndVlanBindings() {
        Map<Long, RackColumnTopology.SegmentInput> world = new HashMap<>();
        SwitchLinkCatalog.SwitchLinkSpec sw = SwitchLinkCatalog.lookup("switch_a_t3");
        assertNotNull(sw);

        long p0 = RackColumnId.packBlockPos(0, 10, 0);
        long p1 = RackColumnId.packBlockPos(0, 11, 0);
        long p2 = RackColumnId.packBlockPos(0, 12, 0);
        long p3 = RackColumnId.packBlockPos(0, 13, 0);

        world.put(p0, new RackColumnTopology.SegmentInput(p0, 2, List.of(sw.toCandidate(15)), List.of(2), Map.of(2, 100)));
        world.put(p1, new RackColumnTopology.SegmentInput(p1, 2, List.of(), List.of(1), Map.of(1, 200)));
        world.put(p2, new RackColumnTopology.SegmentInput(p2, 2, List.of(), List.of(6), Map.of(6, 300)));
        world.put(p3, new RackColumnTopology.SegmentInput(p3, 2, List.of(sw.toCandidate(14)), List.of(8), Map.of(8, 400)));

        RackColumnScannerLogic.SegmentProbe probe = (x, y, z) -> world.get(RackColumnId.packBlockPos(x, y, z));

        RackColumnScannerLogic.ScanResult initial = RackColumnScannerLogic.scanAndReconcileAt(0, 10, 0, probe, Map.of());
        assertEquals(1, initial.columns().size());
        assertTrue(initial.columns().getFirst().hasMlagPair());
        assertFalse(initial.hasConflictStandbySwitch(p0));
        assertFalse(initial.hasConflictStandbySwitch(p3));

        // Verify VLANs were preserved in initial reconciled relative bindings.
        Map<Long, List<VirtualPatchEntry>> existing = initial.allRelativePatchesByPos();
        assertEquals(100, findPatch(existing.get(p0), 2).vlanId());
        assertEquals(300, findPatch(existing.get(p2), 6).vlanId());
        assertEquals(400, findPatch(existing.get(p3), 8).vlanId());

        // Remove middle block p1.
        world.remove(p1);
        RackColumnScannerLogic.ScanResult afterRemove = RackColumnScannerLogic.scanAndReconcileAt(0, 11, 0, probe, existing);

        assertEquals(2, afterRemove.columns().size());
        RackColumnTopology bottomCol = afterRemove.columnForPos(p0);
        RackColumnTopology topCol = afterRemove.columnForPos(p2);
        assertNotNull(bottomCol);
        assertNotNull(topCol);
        assertEquals(1, bottomCol.segmentCount());
        assertEquals(2, topCol.segmentCount());
        assertEquals(0, topCol.segmentIndexForPos(p2));
        assertEquals(1, topCol.segmentIndexForPos(p3));
        assertNull(afterRemove.columnForPos(p1));

        // Relative unitIndex and VLAN IDs must remain attached to each segment.
        VirtualPatchEntry bottomPatch = findPatch(afterRemove.relativePatchesForPos(p0), 2);
        assertEquals(0, bottomPatch.sourceSlot().segmentIndex());
        assertEquals(2, bottomPatch.sourceSlot().unitIndex());
        assertEquals(100, bottomPatch.vlanId());

        VirtualPatchEntry topP2Patch = findPatch(afterRemove.relativePatchesForPos(p2), 6);
        assertEquals(0, topP2Patch.sourceSlot().segmentIndex());
        assertEquals(6, topP2Patch.sourceSlot().unitIndex());
        assertEquals(300, topP2Patch.vlanId());

        VirtualPatchEntry topP3Patch = findPatch(afterRemove.relativePatchesForPos(p3), 8);
        assertEquals(0, topP3Patch.sourceSlot().segmentIndex());
        assertEquals(8, topP3Patch.sourceSlot().unitIndex());
        assertEquals(400, topP3Patch.vlanId());
    }

    @Test
    void mlagPairMatchesWhileMismatchedOrThirdSwitchEntersConflictStandby() {
        Map<Long, RackColumnTopology.SegmentInput> world = new HashMap<>();
        SwitchLinkCatalog.SwitchLinkSpec sw10gA = SwitchLinkCatalog.lookup("switch_a_t2");
        SwitchLinkCatalog.SwitchLinkSpec sw10gB = SwitchLinkCatalog.lookup("switch_b_t2");
        SwitchLinkCatalog.SwitchLinkSpec sw100gA = SwitchLinkCatalog.lookup("switch_a_t4");
        assertNotNull(sw10gA);
        assertNotNull(sw10gB);
        assertNotNull(sw100gA);

        long p0 = RackColumnId.packBlockPos(2, 20, 2);
        long p1 = RackColumnId.packBlockPos(2, 21, 2);
        RackColumnScannerLogic.SegmentProbe probe = (x, y, z) -> world.get(RackColumnId.packBlockPos(x, y, z));

        // Matching 10G Class A + Class B => MLAG pair, no conflict standby.
        world.put(p0, new RackColumnTopology.SegmentInput(p0, 0, List.of(sw10gA.toCandidate(15)), List.of(0)));
        world.put(p1, new RackColumnTopology.SegmentInput(p1, 0, List.of(sw10gB.toCandidate(15)), List.of(0)));
        RackColumnScannerLogic.ScanResult mlag = RackColumnScannerLogic.scanAndReconcileAt(2, 20, 2, probe, Map.of());
        assertTrue(mlag.columns().getFirst().hasMlagPair());
        assertEquals(SwitchMountRole.TOR_PRIMARY, mlag.switchRole(p0, 15));
        assertEquals(SwitchMountRole.TOR_MLAG_PEER, mlag.switchRole(p1, 15));
        assertFalse(mlag.hasConflictStandbySwitch(p0));
        assertFalse(mlag.hasConflictStandbySwitch(p1));

        // Replace upper switch with mismatched 100G => CONFLICT_STANDBY.
        world.put(p1, new RackColumnTopology.SegmentInput(p1, 0, List.of(sw100gA.toCandidate(15)), List.of(0)));
        RackColumnScannerLogic.ScanResult mismatch = RackColumnScannerLogic.scanAndReconcileAt(2, 21, 2, probe, Map.of());
        assertFalse(mismatch.columns().getFirst().hasMlagPair());
        assertEquals(SwitchMountRole.TOR_PRIMARY, mismatch.switchRole(p0, 15));
        assertEquals(SwitchMountRole.CONFLICT_STANDBY, mismatch.switchRole(p1, 15));
        assertFalse(mismatch.hasConflictStandbySwitch(p0));
        assertTrue(mismatch.hasConflictStandbySwitch(p1));
        assertTrue(mismatch.isUnitConflictStandby(p1, 15));
        assertFalse(mismatch.isUnitConflictStandby(p1, 14));

        // Facing rotation splits stack cleanly into two independent columns.
        world.put(p1, new RackColumnTopology.SegmentInput(p1, 1, List.of(sw100gA.toCandidate(15)), List.of(0)));
        RackColumnScannerLogic.ScanResult rotated = RackColumnScannerLogic.scanAndReconcileAt(2, 21, 2, probe, Map.of());
        assertEquals(2, rotated.columns().size());
        assertFalse(rotated.hasConflictStandbySwitch(p0));
        assertFalse(rotated.hasConflictStandbySwitch(p1));
        assertEquals(SwitchMountRole.TOR_PRIMARY, rotated.switchRole(p1, 15));
    }

    @Test
    void fabricTopologyManagerDebouncesAndSolvesWithEcmpSolver() {
        FabricTopologyManager manager = new FabricTopologyManager();
        AtomicInteger supplierCalls = new AtomicInteger();

        FabricNode n1 = new FabricNode(1, 0, false, 100_000L, 0L);
        FabricNode n2 = new FabricNode(2, 1, false, 100_000L, 0L);
        FabricFlowDemand demand = new FabricFlowDemand(0, 1, 1, 2, 1, 1, 50_000L);

        // Clean state: 100 ticks perform zero rebuilds and never invoke the supplier.
        for (int t = 0; t < 100; t++) {
            assertFalse(manager.tickDebounced(() -> {
                supplierCalls.incrementAndGet();
                return new FabricTopologyManager.FabricGraphInput(
                        List.of(n1, n2),
                        List.of(AggregatedLinkEdge.ofSingle(1, 2, 100_000L)),
                        List.of(demand)
                );
            }));
        }
        assertEquals(0, supplierCalls.get());
        assertEquals(0, manager.getRebuildCount());
        assertSame(FabricSnapshot.EMPTY, manager.getActiveSnapshot());

        // Mark dirty: ticks 1..19 do not rebuild; tick 20 rebuilds once.
        manager.markDirty();
        for (int t = 1; t < FabricTopologyManager.DEBOUNCE_TICKS; t++) {
            assertFalse(manager.tickDebounced(() -> {
                supplierCalls.incrementAndGet();
                return new FabricTopologyManager.FabricGraphInput(
                        List.of(n1, n2),
                        List.of(AggregatedLinkEdge.ofSingle(1, 2, 25_000L)),
                        List.of(demand)
                );
            }));
        }
        assertEquals(0, supplierCalls.get());
        assertEquals(0, manager.getRebuildCount());

        assertTrue(manager.tickDebounced(() -> {
            supplierCalls.incrementAndGet();
            return new FabricTopologyManager.FabricGraphInput(
                    List.of(n1, n2),
                    List.of(AggregatedLinkEdge.ofSingle(1, 2, 25_000L)),
                    List.of(demand)
            );
        }));
        assertEquals(1, supplierCalls.get());
        assertEquals(1, manager.getRebuildCount());
        assertFalse(manager.isDirty());
        assertEquals(0, manager.getTicksSinceLastRebuild());
        assertEquals(25_000L, manager.getActiveSnapshot().getAllowedMbps(0, 1, 1));
        assertEquals(25_000L, manager.getActiveSnapshot().getEdgeUtilizationMbps(0));

        // Spam markDirty every tick over 40 ticks using registered providers + external edge hook.
        manager.setNodeProvider(() -> List.of(n1, n2));
        manager.setDemandProvider(() -> List.of(demand));
        manager.addExternalEdgeProvider(out -> out.add(AggregatedLinkEdge.ofSingle(1, 2, 10_000L)));
        manager.registerPhysicalLagEdges("tray-1", List.of(AggregatedLinkEdge.ofSingle(1, 2, 15_000L)));

        int rebuildsIn40Ticks = 0;
        for (long t = 1; t <= 40; t++) {
            manager.markDirty();
            if (manager.tick(100L + t)) {
                rebuildsIn40Ticks++;
            }
        }
        assertEquals(2, rebuildsIn40Ticks, "Must rebuild at most once per 20 ticks when continuously dirty");
        assertEquals(2, manager.getActiveSnapshot().getEdgeCount());
        // ECMP splits 50/50 across the 15G and 10G parallel edges, so the 10G edge caps total flow at 20G.
        assertEquals(20_000L, manager.getActiveSnapshot().getAllowedMbps(0, 1, 1));
        assertEquals(10_000L, manager.getActiveSnapshot().getEdgeUtilizationMbps(0));
        assertEquals(10_000L, manager.getActiveSnapshot().getEdgeUtilizationMbps(1));
        assertEquals(140L, manager.getLastRebuildGameTime());

        // Reset clears everything cleanly.
        manager.reset();
        assertFalse(manager.isDirty());
        assertEquals(0, manager.getRebuildCount());
        assertEquals(0, manager.getTicksSinceLastRebuild());
        assertSame(FabricSnapshot.EMPTY, manager.getActiveSnapshot());
    }

    private static VirtualPatchEntry findPatch(List<VirtualPatchEntry> list, int unitIndex) {
        assertNotNull(list);
        for (VirtualPatchEntry entry : list) {
            if (entry.sourceSlot().unitIndex() == unitIndex) {
                return entry;
            }
        }
        throw new AssertionError("Missing VirtualPatchEntry for unitIndex=" + unitIndex + " in " + list);
    }
}
