package de.mts.beyondstorage.core.rack.column;

import de.mts.beyondstorage.core.fabric.AggregatedLinkEdge;
import de.mts.beyondstorage.core.fabric.EcmpFabricSolver;
import de.mts.beyondstorage.core.fabric.FabricFlowDemand;
import de.mts.beyondstorage.core.fabric.FabricNode;
import de.mts.beyondstorage.core.fabric.FabricSnapshot;
import de.mts.beyondstorage.core.fabric.LinkStandard;
import de.mts.beyondstorage.core.rack.column.RackColumnTopology.SegmentInput;
import de.mts.beyondstorage.core.rack.column.RackColumnTopology.SwitchCandidate;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RackColumnNicMlagTest {

    @Test
    void serverNicEndpointValidatesInputsAndDefaultsVlan() {
        RackSlotAddress slot = new RackSlotAddress(0, 2);
        ServerNicEndpoint defaultVlan = new ServerNicEndpoint(slot, 2, 100_000L);
        assertEquals(VirtualPatchEntry.DEFAULT_VLAN_ID, defaultVlan.vlanId());
        assertEquals(2, defaultVlan.portCount());
        assertEquals(100_000L, defaultVlan.perPortMbps());

        ServerNicEndpoint customVlan = new ServerNicEndpoint(slot, 1, 25_000L, 42);
        assertEquals(42, customVlan.vlanId());

        ServerNicEndpoint zeroNic = new ServerNicEndpoint(slot, 0, 0L);
        assertEquals(0, zeroNic.portCount());
        assertEquals(0L, zeroNic.perPortMbps());

        assertThrows(NullPointerException.class, () -> new ServerNicEndpoint(null, 1, 10_000L));
        assertThrows(IllegalArgumentException.class, () -> new ServerNicEndpoint(slot, -1, 10_000L));
        assertThrows(IllegalArgumentException.class, () -> new ServerNicEndpoint(slot, 1, -1L));
        assertThrows(IllegalArgumentException.class, () -> new ServerNicEndpoint(slot, 1, 10_000L, 0));
        assertThrows(IllegalArgumentException.class, () -> new ServerNicEndpoint(slot, 1, 10_000L, 4095));
    }

    @Test
    void singlePort100GNicOnMlagPairCreatesSinglePatchWithoutDualHoming() {
        RackColumnSwitchInfo primary = new RackColumnSwitchInfo(
                0, new RackSlotAddress(0, 14), 100_000, 8, 2, false, SwitchMountRole.TOR_PRIMARY);
        RackColumnSwitchInfo peer = new RackColumnSwitchInfo(
                1, new RackSlotAddress(0, 15), 100_000, 8, 2, true, SwitchMountRole.TOR_MLAG_PEER);
        RackSlotAddress server = new RackSlotAddress(0, 0);

        List<VirtualPatchEntry> patches = RackColumnTopology.buildNicAwareVirtualPatches(
                List.of(primary, peer),
                List.of(new ServerNicEndpoint(server, 1, 100_000L))
        );

        assertEquals(1, patches.size());
        VirtualPatchEntry entry = patches.getFirst();
        assertEquals(server, entry.sourceSlot());
        assertEquals(0, entry.switchInstanceIndex());
        assertEquals(0, entry.downlinkPortIndex());
        assertEquals(100_000L, entry.negotiatedMbps());
        assertEquals(VirtualPatchEntry.DEFAULT_VLAN_ID, entry.vlanId());

        assertEquals(100_000L, RackColumnTopology.computeAggregateServerNicMbps(patches, server));
        assertFalse(RackColumnTopology.isServerMlagDualHomed(patches, server));
    }

    @Test
    void dualPort100GNicOnMlagPairDistributesAcrossPrimaryAndPeer() {
        RackColumnSwitchInfo primary = new RackColumnSwitchInfo(
                0, new RackSlotAddress(0, 14), 100_000, 8, 2, false, SwitchMountRole.TOR_PRIMARY);
        RackColumnSwitchInfo peer = new RackColumnSwitchInfo(
                1, new RackSlotAddress(0, 15), 100_000, 8, 2, true, SwitchMountRole.TOR_MLAG_PEER);
        RackSlotAddress server = new RackSlotAddress(0, 4);

        // Intentionally pass peer before primary to verify TOR_PRIMARY is ordered first.
        List<VirtualPatchEntry> patches = RackColumnTopology.buildNicAwareVirtualPatches(
                List.of(peer, primary),
                List.of(new ServerNicEndpoint(server, 2, 100_000L, 10))
        );

        assertEquals(2, patches.size());
        assertEquals(0, patches.get(0).switchInstanceIndex());
        assertEquals(0, patches.get(0).downlinkPortIndex());
        assertEquals(100_000L, patches.get(0).negotiatedMbps());
        assertEquals(10, patches.get(0).vlanId());

        assertEquals(1, patches.get(1).switchInstanceIndex());
        assertEquals(0, patches.get(1).downlinkPortIndex());
        assertEquals(100_000L, patches.get(1).negotiatedMbps());
        assertEquals(10, patches.get(1).vlanId());

        assertEquals(200_000L, RackColumnTopology.computeAggregateServerNicMbps(patches, server));
        assertTrue(RackColumnTopology.isServerMlagDualHomed(patches, server));
    }

    @Test
    void twoSinglePortNicsOnSameServerAchieveDualHomingEvenWhenInterleaved() {
        RackColumnSwitchInfo primary = new RackColumnSwitchInfo(
                0, new RackSlotAddress(0, 14), 100_000, 8, 2, false, SwitchMountRole.TOR_PRIMARY);
        RackColumnSwitchInfo peer = new RackColumnSwitchInfo(
                1, new RackSlotAddress(0, 15), 100_000, 8, 2, false, SwitchMountRole.TOR_MLAG_PEER);
        RackSlotAddress serverA = new RackSlotAddress(0, 0);
        RackSlotAddress serverB = new RackSlotAddress(0, 2);

        List<VirtualPatchEntry> patches = RackColumnTopology.buildNicAwareVirtualPatches(
                List.of(primary, peer),
                List.of(
                        new ServerNicEndpoint(serverA, 1, 100_000L),
                        new ServerNicEndpoint(serverB, 1, 100_000L),
                        new ServerNicEndpoint(serverA, 1, 100_000L)
                )
        );

        assertEquals(3, patches.size());
        assertTrue(RackColumnTopology.isServerMlagDualHomed(patches, serverA));
        assertEquals(200_000L, RackColumnTopology.computeAggregateServerNicMbps(patches, serverA));
        assertFalse(RackColumnTopology.isServerMlagDualHomed(patches, serverB));
        assertEquals(100_000L, RackColumnTopology.computeAggregateServerNicMbps(patches, serverB));
    }

    @Test
    void dualPort400GNicOn100GTorPairCapsNegotiatedSpeedToSwitchLinkClass() {
        RackColumnSwitchInfo primary = new RackColumnSwitchInfo(
                0, new RackSlotAddress(0, 14), 100_000, 4, 2, false, SwitchMountRole.TOR_PRIMARY);
        RackColumnSwitchInfo peer = new RackColumnSwitchInfo(
                1, new RackSlotAddress(0, 15), 100_000, 4, 2, false, SwitchMountRole.TOR_MLAG_PEER);
        RackSlotAddress server = new RackSlotAddress(1, 0);

        List<VirtualPatchEntry> patches = RackColumnTopology.buildNicAwareVirtualPatches(
                List.of(primary, peer),
                List.of(new ServerNicEndpoint(server, 2, 400_000L, 20))
        );

        assertEquals(2, patches.size());
        assertEquals(100_000L, patches.get(0).negotiatedMbps());
        assertEquals(100_000L, patches.get(1).negotiatedMbps());
        assertEquals(200_000L, RackColumnTopology.computeAggregateServerNicMbps(patches, server));
        assertTrue(RackColumnTopology.isServerMlagDualHomed(patches, server));
    }

    @Test
    void conflictStandbyAndNonActiveSwitchesAreStrictlyExcluded() {
        RackColumnSwitchInfo primary = new RackColumnSwitchInfo(
                0, new RackSlotAddress(0, 14), 100_000, 1, 2, false, SwitchMountRole.TOR_PRIMARY);
        RackColumnSwitchInfo peer = new RackColumnSwitchInfo(
                1, new RackSlotAddress(0, 15), 100_000, 1, 2, false, SwitchMountRole.TOR_MLAG_PEER);
        RackColumnSwitchInfo standby = new RackColumnSwitchInfo(
                2, new RackSlotAddress(1, 15), 400_000, 16, 4, true, SwitchMountRole.CONFLICT_STANDBY);
        RackColumnSwitchInfo standalone = new RackColumnSwitchInfo(
                3, new RackSlotAddress(2, 15), 400_000, 16, 4, false, SwitchMountRole.STANDALONE);

        RackSlotAddress server = new RackSlotAddress(0, 0);
        List<VirtualPatchEntry> patches = RackColumnTopology.buildNicAwareVirtualPatches(
                List.of(primary, peer, standby, standalone),
                List.of(new ServerNicEndpoint(server, 4, 100_000L))
        );

        // Only 2 total downlink ports exist across active ToR switches (1 + 1); standby/standalone must stay unused.
        assertEquals(2, patches.size());
        assertTrue(patches.stream().noneMatch(p -> p.switchInstanceIndex() == 2));
        assertTrue(patches.stream().noneMatch(p -> p.switchInstanceIndex() == 3));
        assertEquals(200_000L, RackColumnTopology.computeAggregateServerNicMbps(patches, server));
        assertTrue(RackColumnTopology.isServerMlagDualHomed(patches, server));
    }

    @Test
    void singleActiveTorBindsBothPortsToPrimaryWithoutDualHoming() {
        RackColumnSwitchInfo primary = new RackColumnSwitchInfo(
                0, new RackSlotAddress(0, 15), 100_000, 4, 2, false, SwitchMountRole.TOR_PRIMARY);
        RackSlotAddress server = new RackSlotAddress(0, 0);

        List<VirtualPatchEntry> patches = RackColumnTopology.buildNicAwareVirtualPatches(
                List.of(primary),
                List.of(new ServerNicEndpoint(server, 2, 100_000L))
        );

        assertEquals(2, patches.size());
        assertEquals(0, patches.get(0).switchInstanceIndex());
        assertEquals(0, patches.get(0).downlinkPortIndex());
        assertEquals(0, patches.get(1).switchInstanceIndex());
        assertEquals(1, patches.get(1).downlinkPortIndex());
        assertEquals(200_000L, RackColumnTopology.computeAggregateServerNicMbps(patches, server));
        assertFalse(RackColumnTopology.isServerMlagDualHomed(patches, server));
    }

    @Test
    void ignoresZeroPortOrZeroSpeedEndpointsAndHandlesSaturationAndInstanceHelpers() {
        RackColumnSwitchInfo primary = new RackColumnSwitchInfo(
                0, new RackSlotAddress(0, 15), 100_000, 4, 2, false, SwitchMountRole.TOR_PRIMARY);
        RackSlotAddress zeroSlot = new RackSlotAddress(0, 0);
        RackSlotAddress slowSlot = new RackSlotAddress(0, 1);

        List<VirtualPatchEntry> empty = RackColumnTopology.buildNicAwareVirtualPatches(
                List.of(primary),
                List.of(
                        new ServerNicEndpoint(zeroSlot, 0, 100_000L),
                        new ServerNicEndpoint(slowSlot, 2, 0L)
                )
        );
        assertTrue(empty.isEmpty());
        assertEquals(0L, RackColumnTopology.computeAggregateServerNicMbps(empty, zeroSlot));
        assertFalse(RackColumnTopology.isServerMlagDualHomed(empty, zeroSlot));

        // Overflow saturation check.
        List<VirtualPatchEntry> huge = List.of(
                new VirtualPatchEntry(zeroSlot, 0, 0, Long.MAX_VALUE - 5L),
                new VirtualPatchEntry(zeroSlot, 1, 0, 100L)
        );
        assertEquals(Long.MAX_VALUE, RackColumnTopology.computeAggregateServerNicMbps(huge, zeroSlot));
        assertTrue(RackColumnTopology.isServerMlagDualHomed(huge, zeroSlot));

        // Instance convenience methods delegate to column patches.
        long p0 = RackColumnId.packBlockPos(0, 64, 0);
        RackColumnTopology col = RackColumnTopology.build(List.of(
                new SegmentInput(p0, 2, List.of(
                        new SwitchCandidate(14, 10_000, 8, 2, false),
                        new SwitchCandidate(15, 10_000, 8, 2, false)
                ), List.of(0, 4))
        ));
        assertEquals(10_000L, col.computeAggregateServerNicMbps(new RackSlotAddress(0, 0)));
        assertFalse(col.isServerMlagDualHomed(new RackSlotAddress(0, 0)));
        assertEquals(0L, col.computeAggregateServerNicMbps(new RackSlotAddress(0, 8)));
        assertFalse(col.isServerMlagDualHomed(new RackSlotAddress(0, 8)));
    }

    @Test
    void dualHomedAggregateDemandFeedsIntoEcmpFabricSolver() {
        RackColumnSwitchInfo primary = new RackColumnSwitchInfo(
                0, new RackSlotAddress(0, 14), 100_000, 8, 2, false, SwitchMountRole.TOR_PRIMARY);
        RackColumnSwitchInfo peer = new RackColumnSwitchInfo(
                1, new RackSlotAddress(0, 15), 100_000, 8, 2, false, SwitchMountRole.TOR_MLAG_PEER);
        RackSlotAddress server = new RackSlotAddress(0, 0);

        List<VirtualPatchEntry> patches = RackColumnTopology.buildNicAwareVirtualPatches(
                List.of(primary, peer),
                List.of(new ServerNicEndpoint(server, 2, 100_000L))
        );
        assertTrue(RackColumnTopology.isServerMlagDualHomed(patches, server));
        long aggregateDemandMbps = RackColumnTopology.computeAggregateServerNicMbps(patches, server);
        assertEquals(200_000L, aggregateDemandMbps);

        FabricNode colA = new FabricNode(1, 0, false, 1_600_000L, 0L);
        FabricNode colB = new FabricNode(2, 1, false, 1_600_000L, 0L);
        FabricNode spine1 = new FabricNode(10, -1, false, 1_000_000L, 0L);
        FabricNode spine2 = new FabricNode(11, -1, false, 1_000_000L, 0L);

        List<AggregatedLinkEdge> edges = List.of(
                AggregatedLinkEdge.ofSingle(1, 10, LinkStandard.LINK_100G.mbps()),
                AggregatedLinkEdge.ofSingle(10, 2, LinkStandard.LINK_100G.mbps()),
                AggregatedLinkEdge.ofSingle(1, 11, LinkStandard.LINK_100G.mbps()),
                AggregatedLinkEdge.ofSingle(11, 2, LinkStandard.LINK_100G.mbps())
        );

        FabricFlowDemand demand = new FabricFlowDemand(0, 1, 1, 2, 1, 1, aggregateDemandMbps);
        FabricSnapshot snapshot = EcmpFabricSolver.solve(
                List.of(colA, colB, spine1, spine2),
                edges,
                List.of(demand)
        );

        assertEquals(200_000L, snapshot.getAllowedMbps(0, 1, 1));
        assertEquals(100_000L, snapshot.getAllowedItemsPerTick(0, 1, 1));
        for (int e = 0; e < edges.size(); e++) {
            assertEquals(100_000L, snapshot.getEdgeUtilizationMbps(e));
        }
        assertEquals(1.0, snapshot.maxEdgeUtilization(), 1e-9);
    }
}
