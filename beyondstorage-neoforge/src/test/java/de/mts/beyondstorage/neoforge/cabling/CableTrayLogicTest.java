package de.mts.beyondstorage.neoforge.cabling;

import de.mts.beyondstorage.core.cabling.CableBundleNode;
import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.core.cabling.StrandDomain;
import de.mts.beyondstorage.core.cabling.TrayStrand;
import de.mts.beyondstorage.core.rack.column.RackColumnId;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Strictly FML-free headless JUnit 5 verification suite for cable palette mapping, BFS pull
 * pathfinding, 4-strand parallel bulk-pull, 8-strand LAG cap, self-loop protection,
 * high-density 8-exit face binding, clean unlinking, compact sync roundtrip, and EMI detection.
 */
class CableTrayLogicTest {

    private static final class InMemoryTrayGrid implements TrayPullPathfinder.TrayGridAccess {
        private final Map<Long, CableBundleNode> trays = new HashMap<>();
        private final Map<Long, Integer> highDensityEndpoints = new HashMap<>();
        private final Set<Long> mutated = new HashSet<>();

        CableBundleNode addTray(int x, int y, int z) {
            long pos = RackColumnId.packBlockPos(x, y, z);
            CableBundleNode node = new CableBundleNode();
            this.trays.put(pos, node);
            return node;
        }

        long addEndpoint(int x, int y, int z, int maxExits) {
            long pos = RackColumnId.packBlockPos(x, y, z);
            this.highDensityEndpoints.put(pos, maxExits);
            return pos;
        }

        @Override
        public CableBundleNode getBundleAt(long packedPos) {
            return this.trays.get(packedPos);
        }

        @Override
        public int getMaxExternalExits(long endpointPos, int faceFromEndpoint, StrandDomain domain) {
            return this.highDensityEndpoints.getOrDefault(endpointPos, 1);
        }

        @Override
        public void onTrayMutated(long packedPos) {
            this.mutated.add(packedPos);
        }
    }

    @Test
    void cableTypeRegistryMapsAllNineSpecs() {
        assertEquals(9, CableTypeRegistry.allSpecs().size());
        for (CableSpec spec : CablePalette.allSpecs()) {
            assertEquals(spec.paletteId(), CableTypeRegistry.getPaletteId(spec.id()));
            assertEquals(spec.paletteId(), CableTypeRegistry.getPaletteId("beyondstorage:" + spec.id()));
            assertEquals(spec.id(), CableTypeRegistry.getItemPath(spec.paletteId()));
            assertEquals(spec.capacityMbps(), CableTypeRegistry.getCapacityMbps(spec.paletteId()));
            assertEquals(spec.domain(), CableTypeRegistry.getDomain(spec.paletteId()));

            CableVisualProfile visual = CableTypeRegistry.getVisualProfile(spec.paletteId());
            assertNotNull(visual);
            assertEquals(spec.jacketRgb(), visual.jacketRgb());
            assertEquals(spec.radiusPx(), visual.radiusPx());
            assertEquals(spec.brushedSheath(), visual.brushedSheath());
        }
        assertEquals(CablePalette.EMPTY_PALETTE_ID, CableTypeRegistry.getPaletteId("unknown_cable"));
    }

    @Test
    void bfsFindsShortestConnectedTrayPath() {
        InMemoryTrayGrid grid = new InMemoryTrayGrid();
        // Direct straight line: (0,0,0) -> (1,0,0) -> (2,0,0) -> (3,0,0)
        grid.addTray(0, 0, 0);
        grid.addTray(1, 0, 0);
        grid.addTray(2, 0, 0);
        grid.addTray(3, 0, 0);
        // Longer detour along Z = 1
        grid.addTray(0, 0, 1);
        grid.addTray(1, 0, 1);
        grid.addTray(2, 0, 1);
        grid.addTray(3, 0, 1);
        grid.addTray(0, 0, 2);
        grid.addTray(1, 0, 2);
        grid.addTray(2, 0, 2);
        grid.addTray(3, 0, 2);

        long start = RackColumnId.packBlockPos(0, 0, 0);
        long end = RackColumnId.packBlockPos(3, 0, 0);
        long[] path = TrayPullPathfinder.findShortestTrayPullPath(start, end, grid, 64);

        assertEquals(4, path.length);
        assertEquals(start, path[0]);
        assertEquals(RackColumnId.packBlockPos(1, 0, 0), path[1]);
        assertEquals(RackColumnId.packBlockPos(2, 0, 0), path[2]);
        assertEquals(end, path[3]);
    }

    @Test
    void singlePullAndFourStrandBulkPullWithPartialAvailability() {
        InMemoryTrayGrid grid = new InMemoryTrayGrid();
        CableBundleNode t0 = grid.addTray(0, 64, 0);
        CableBundleNode t1 = grid.addTray(1, 64, 0);
        CableBundleNode t2 = grid.addTray(2, 64, 0);

        long[] path = TrayPullPathfinder.findShortestTrayPullPath(
                RackColumnId.packBlockPos(0, 64, 0),
                RackColumnId.packBlockPos(2, 64, 0),
                grid,
                64
        );

        // Single pull (1 strand x 3 trays = 3 items).
        TrayPullPathfinder.PullResult single = TrayPullPathfinder.commitPulledStrandPath(
                path, CablePalette.CAT_6A_10G.paletteId(), 1, -1, -1, grid
        );
        assertTrue(single.isSuccess());
        assertEquals(1, single.pulledCount());
        assertEquals(3, single.consumedItems());
        assertEquals(1, t0.occupiedCount());
        assertEquals(1, t1.occupiedCount());
        assertEquals(1, t2.occupiedCount());

        // 4x parallel bulk-pull (4 strands x 3 trays = 12 items).
        TrayPullPathfinder.PullResult bulk = TrayPullPathfinder.commitPulledStrandPath(
                path,
                CablePalette.FIBER_OM4_100G.paletteId(),
                TrayPullPathfinder.DEFAULT_BULK_PULL_COUNT,
                -1,
                -1,
                grid
        );
        assertEquals(4, bulk.pulledCount());
        assertEquals(12, bulk.consumedItems());
        assertEquals(5, t0.occupiedCount());

        // Fill 1 extra lane on middle tray so only 2 lanes remain across the path.
        t1.placeStrand(t1.findFirstFreeSlot(), CablePalette.CAT_7_25G);
        assertEquals(6, t1.occupiedCount());

        // Request 4 strands when only 2 lanes are free -> pulls exact 2, consumes 2 * 3 = 6 items.
        TrayPullPathfinder.PullResult partial = TrayPullPathfinder.commitPulledStrandPath(
                path,
                CablePalette.DAC_100G.paletteId(),
                TrayPullPathfinder.DEFAULT_BULK_PULL_COUNT,
                -1,
                -1,
                grid
        );
        assertEquals(2, partial.pulledCount());
        assertEquals(6, partial.consumedItems());
        assertEquals(8, t1.occupiedCount());
    }

    @Test
    void lagCapAllowsEightParallelStrandsAndBlocksNinthAndSelfLoops() {
        InMemoryTrayGrid grid = new InMemoryTrayGrid();
        long rackA = grid.addEndpoint(-1, 64, 0, 8);
        long rackB = grid.addEndpoint(2, 64, 0, 8);
        grid.addTray(0, 64, 0);
        grid.addTray(1, 64, 0);

        long[] path = {
                RackColumnId.packBlockPos(0, 64, 0),
                RackColumnId.packBlockPos(1, 64, 0)
        };

        // True self-loop must always be blocked.
        assertTrue(TrayPullPathfinder.areTwoNodesAlreadyConnected(rackA, rackA, grid));
        assertFalse(TrayPullPathfinder.canAddParallelLink(rackA, rackA, grid));
        assertTrue(TrayPullPathfinder.isSameNodeSelfLoop(rackA, 0, rackA, 0));

        // First 4 strands allowed.
        TrayPullPathfinder.PullResult firstFour = TrayPullPathfinder.commitPulledStrandPath(
                path, CablePalette.OSFP_800G.paletteId(), 4, TrayStrand.DIR_WEST, TrayStrand.DIR_EAST, grid
        );
        assertEquals(4, firstFour.pulledCount());
        assertTrue(TrayPullPathfinder.canAddParallelLink(rackA, rackB, grid));

        // Next 4 strands reach the exact LAG cap of 8.
        TrayPullPathfinder.PullResult nextFour = TrayPullPathfinder.commitPulledStrandPath(
                path, CablePalette.OSFP_800G.paletteId(), 4, TrayStrand.DIR_WEST, TrayStrand.DIR_EAST, grid
        );
        assertEquals(4, nextFour.pulledCount());
        assertEquals(8, TrayPullPathfinder.countParallelLinks(rackA, rackB, grid, 64));

        // 9th strand between the same node pair must be blocked!
        assertTrue(TrayPullPathfinder.areTwoNodesAlreadyConnected(rackA, rackB, grid));
        assertFalse(TrayPullPathfinder.canAddParallelLink(rackA, rackB, grid));

        // Attempting a pull via a second parallel tray path between rackA and rackB must also be blocked.
        grid.addTray(-1, 65, 0);
        grid.addTray(0, 65, 0);
        grid.addTray(1, 65, 0);
        grid.addTray(2, 65, 0);
        long[] upperPath = {
                RackColumnId.packBlockPos(-1, 65, 0),
                RackColumnId.packBlockPos(0, 65, 0),
                RackColumnId.packBlockPos(1, 65, 0),
                RackColumnId.packBlockPos(2, 65, 0)
        };
        TrayPullPathfinder.PullResult ninth = TrayPullPathfinder.commitPulledStrandPath(
                upperPath, CablePalette.OSFP_800G.paletteId(), 1, TrayStrand.DIR_DOWN, TrayStrand.DIR_DOWN, grid
        );
        assertEquals(0, ninth.pulledCount());
    }

    @Test
    void highDensityEndpointAllowsEightDistinctExitsOnSingleFace() {
        CableBundleNode node = new CableBundleNode();
        for (int i = 0; i < 8; i++) {
            node.placeStrand(i, CablePalette.MPO_400G);
            int slot = TrayPullPathfinder.findBindableStrandForExternalCable(
                    node, TrayStrand.DIR_NORTH, StrandDomain.DATA_FIBER_MPO, 8
            );
            assertEquals(i, slot);
            int hint = TrayPullPathfinder.bindStrandToExternalExit(node, slot, TrayStrand.DIR_NORTH, 8);
            assertEquals(i, hint);
            assertEquals(TrayStrand.EXTERNAL_EXIT, node.getStrand(slot).getNeighborSlot(TrayStrand.DIR_NORTH));
            assertEquals(i, node.getStrand(slot).getExternalPortHint());
        }
        assertEquals(8, TrayPullPathfinder.countExternalExitsOnFace(node, TrayStrand.DIR_NORTH));
        assertEquals(-1, TrayPullPathfinder.findBindableStrandForExternalCable(
                node, TrayStrand.DIR_NORTH, StrandDomain.DATA_FIBER_MPO, 8
        ));
    }

    @Test
    void unlinkStrandFromAllNeighborsCleansBothEnds() {
        InMemoryTrayGrid grid = new InMemoryTrayGrid();
        CableBundleNode t0 = grid.addTray(0, 64, 0);
        CableBundleNode t1 = grid.addTray(1, 64, 0);
        CableBundleNode t2 = grid.addTray(2, 64, 0);
        long p0 = RackColumnId.packBlockPos(0, 64, 0);
        long p1 = RackColumnId.packBlockPos(1, 64, 0);
        long p2 = RackColumnId.packBlockPos(2, 64, 0);

        TrayPullPathfinder.commitPulledStrandPath(
                new long[]{p0, p1, p2}, CablePalette.CAT_7_25G.paletteId(), 1, -1, -1, grid
        );
        assertTrue(t0.getStrand(0).isLinked(TrayStrand.DIR_EAST));
        assertTrue(t2.getStrand(0).isLinked(TrayStrand.DIR_WEST));

        TrayPullPathfinder.UnlinkResult unlinked = TrayPullPathfinder.unlinkAllStrands(p1, grid);
        assertEquals(1, unlinked.totalRemoved());
        assertEquals(CablePalette.CAT_7_25G.paletteId(), unlinked.removedPaletteIds()[0]);
        assertTrue(t1.getStrand(0).isEmpty());
        assertFalse(t0.getStrand(0).isLinked(TrayStrand.DIR_EAST));
        assertFalse(t2.getStrand(0).isLinked(TrayStrand.DIR_WEST));
    }

    @Test
    void compactSyncRoundtripMatchesExactPaletteAndTopology() {
        CableBundleNode source = new CableBundleNode();
        source.placeStrand(0, CablePalette.POWER_CABLE_230V);
        source.placeStrand(4, CablePalette.CAT_6A_10G);
        source.placeStrand(2, CablePalette.FIBER_OS2_100G);
        source.getStrand(0).setLink(TrayStrand.DIR_EAST, (byte) 3);
        source.getStrand(4).setLink(TrayStrand.DIR_NORTH, TrayStrand.EXTERNAL_EXIT);
        source.getStrand(4).setExternalPortHint((byte) 5);

        int[] packedPalettes = CableTypeRegistry.packPaletteIds(source.encodePaletteIds());
        int[] packedTopology = CableTypeRegistry.packTopologyBytes(source.encodeTopologyBytes());
        assertEquals(4, packedPalettes.length);
        assertEquals(16, packedTopology.length);

        short[] unpackedPalettes = CableTypeRegistry.unpackPaletteIds(packedPalettes);
        byte[] unpackedTopology = CableTypeRegistry.unpackTopologyBytes(packedTopology);
        assertArrayEquals(source.encodePaletteIds(), unpackedPalettes);
        assertArrayEquals(source.encodeTopologyBytes(), unpackedTopology);

        CableBundleNode target = new CableBundleNode();
        target.applyCompactSync(unpackedPalettes, unpackedTopology);
        assertEquals(source, target);
    }

    @Test
    void emiColumnCheckDetectsOnly230VOverCopper() {
        CableBundleNode node = new CableBundleNode();
        node.placeStrand(0, CablePalette.POWER_CABLE_230V);
        node.placeStrand(4, CablePalette.CAT_6A_10G);
        node.placeStrand(1, CablePalette.POWER_CABLE_230V);
        node.placeStrand(5, CablePalette.FIBER_OM4_100G);
        node.placeStrand(2, CablePalette.POWER_CABLE_48V_DC);
        node.placeStrand(6, CablePalette.CAT_7_25G);

        assertEquals(1, TrayPullPathfinder.countEmiHazards(node));
    }
}
