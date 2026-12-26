package de.mts.beyondstorage.core.fabric;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EcmpFabricSolverTest {

    @Test
    void linkStandardFixedPointTableAndRateCarryAreExact() {
        assertEquals(1_000L, LinkStandard.LINK_1G.mbps());
        assertEquals(500L, LinkStandard.LINK_1G.itemsPerTick());
        assertEquals(10_000L, LinkStandard.LINK_10G.mbps());
        assertEquals(5_000L, LinkStandard.LINK_10G.itemsPerTick());
        assertEquals(25_000L, LinkStandard.LINK_25G.mbps());
        assertEquals(12_500L, LinkStandard.LINK_25G.itemsPerTick());
        assertEquals(100_000L, LinkStandard.LINK_100G.mbps());
        assertEquals(50_000L, LinkStandard.LINK_100G.itemsPerTick());
        assertEquals(400_000L, LinkStandard.LINK_400G.mbps());
        assertEquals(200_000L, LinkStandard.LINK_400G.itemsPerTick());
        assertEquals(800_000L, LinkStandard.LINK_800G.mbps());
        assertEquals(400_000L, LinkStandard.LINK_800G.itemsPerTick());

        assertEquals(500_000L, LinkStandard.fromItemsPerSecond(5_000_000L));
        assertEquals(5_000_000L, LinkStandard.toItemsPerSecond(500_000L));
        assertEquals(250_000L, LinkStandard.toItemsPerTick(500_000L));
        assertEquals(0L, LinkStandard.toItemsPerTick(0L));
        assertEquals(0L, LinkStandard.toItemsPerTick(-100L));
        assertEquals(LinkStandard.LINK_400G, LinkStandard.fromMbps(400_000L));

        EndpointRateCarry carry = new EndpointRateCarry();
        assertEquals(0L, carry.nextItemsThisTick(1L));
        assertEquals(1L, carry.getCarry());
        assertEquals(1L, carry.nextItemsThisTick(1L));
        assertEquals(0L, carry.getCarry());
        assertEquals(0L, carry.nextItemsThisTick(1L));
        assertEquals(1L, carry.nextItemsThisTick(1L));
        assertEquals(0L, carry.getCarry());

        // Zero Mbps must not flush or corrupt fractional carry.
        carry.reset();
        assertEquals(0L, carry.nextItemsThisTick(1L));
        assertEquals(1L, carry.getCarry());
        assertEquals(0L, carry.nextItemsThisTick(0L));
        assertEquals(1L, carry.getCarry());
        assertEquals(2L, carry.nextItemsThisTick(3L)); // (1 + 3) >>> 1 = 2, carry 0
        assertEquals(0L, carry.getCarry());
    }

    @Test
    void primitiveLong2LongMapHandlesEdgeKeysNegativesAndResizing() {
        PrimitiveLong2LongMap empty = PrimitiveLong2LongMap.builder().build();
        assertTrue(empty.isEmpty());
        assertEquals(0, empty.size());
        assertEquals(-99L, empty.getOrDefault(0L, -99L));
        assertEquals(-99L, empty.getOrDefault(Long.MIN_VALUE, -99L));

        PrimitiveLong2LongMap.Builder builder = PrimitiveLong2LongMap.builder(4);
        builder.put(0L, 111L);
        builder.put(Long.MIN_VALUE, 222L);
        builder.put(Long.MAX_VALUE, 333L);
        builder.put(-1L, 444L);
        builder.put(-42L, 555L);
        builder.addTo(Long.MIN_VALUE, 78L);

        // Insert enough entries to trigger multiple rehashes.
        for (int i = 1; i <= 200; i++) {
            long key = (i % 2 == 0) ? i * 1_000_003L : -i * 999_983L;
            builder.put(key, i * 10L);
        }

        PrimitiveLong2LongMap map = builder.build();
        assertEquals(205, map.size());
        assertFalse(map.isEmpty());
        assertEquals(111L, map.getOrDefault(0L, -1L));
        assertEquals(300L, map.getOrDefault(Long.MIN_VALUE, -1L));
        assertEquals(333L, map.getOrDefault(Long.MAX_VALUE, -1L));
        assertEquals(444L, map.getOrDefault(-1L, -1L));
        assertEquals(555L, map.getOrDefault(-42L, -1L));
        assertTrue(map.containsKey(Long.MIN_VALUE));
        assertTrue(map.containsKey(0L));
        assertFalse(map.containsKey(123_456_789L));

        for (int i = 1; i <= 200; i++) {
            long key = (i % 2 == 0) ? i * 1_000_003L : -i * 999_983L;
            assertEquals(i * 10L, map.getOrDefault(key, -1L));
        }

        // Mutating builder after build() must not affect the immutable snapshot.
        builder.put(0L, 9_999L);
        builder.put(Long.MIN_VALUE, 8_888L);
        assertEquals(111L, map.getOrDefault(0L, -1L));
        assertEquals(300L, map.getOrDefault(Long.MIN_VALUE, -1L));
    }

    @Test
    void masterSpecBenchmark4x100GThrottlesAnd2x400GPassesFull500Gbps() {
        long demand5MItemsPerSec = LinkStandard.fromItemsPerSecond(5_000_000L);
        assertEquals(500_000L, demand5MItemsPerSec);

        // Topology 1: 4x 100G LAG trunk (400_000 Mbps)
        FabricNode leafA = new FabricNode(1, 0, false, 1_600_000L, 0L);
        FabricNode leafB = new FabricNode(2, 1, false, 1_600_000L, 0L);
        AggregatedLinkEdge lag4x100 = new AggregatedLinkEdge(1, 2);
        for (int i = 0; i < 4; i++) {
            assertTrue(lag4x100.addMember(LinkStandard.LINK_100G.mbps()));
        }
        assertEquals(400_000L, lag4x100.effectiveMbps());

        FabricFlowDemand demand = new FabricFlowDemand(0, 1, 1, 2, 1, 1, demand5MItemsPerSec);
        FabricSnapshot throttledLag = EcmpFabricSolver.solve(List.of(leafA, leafB), List.of(lag4x100), List.of(demand));
        assertEquals(400_000L, throttledLag.getAllowedMbps(0, 1, 1));
        assertEquals(200_000L, throttledLag.getAllowedItemsPerTick(0, 1, 1));
        assertEquals(4_000_000L, LinkStandard.toItemsPerSecond(throttledLag.getAllowedMbps(0, 1, 1)));
        assertEquals(400_000L, throttledLag.getEdgeUtilizationMbps(0));
        assertEquals(1.0, throttledLag.maxEdgeUtilization(), 1e-9);

        // Topology 1b: 4 equal-cost 100G spine paths (400_000 Mbps aggregate)
        FabricNode spine1 = new FabricNode(10, -1, false, 1_000_000L, 0L);
        FabricNode spine2 = new FabricNode(11, -1, false, 1_000_000L, 0L);
        FabricNode spine3 = new FabricNode(12, -1, false, 1_000_000L, 0L);
        FabricNode spine4 = new FabricNode(13, -1, false, 1_000_000L, 0L);
        List<AggregatedLinkEdge> fourSpines = List.of(
                AggregatedLinkEdge.ofSingle(1, 10, LinkStandard.LINK_100G.mbps()),
                AggregatedLinkEdge.ofSingle(10, 2, LinkStandard.LINK_100G.mbps()),
                AggregatedLinkEdge.ofSingle(1, 11, LinkStandard.LINK_100G.mbps()),
                AggregatedLinkEdge.ofSingle(11, 2, LinkStandard.LINK_100G.mbps()),
                AggregatedLinkEdge.ofSingle(1, 12, LinkStandard.LINK_100G.mbps()),
                AggregatedLinkEdge.ofSingle(12, 2, LinkStandard.LINK_100G.mbps()),
                AggregatedLinkEdge.ofSingle(1, 13, LinkStandard.LINK_100G.mbps()),
                AggregatedLinkEdge.ofSingle(13, 2, LinkStandard.LINK_100G.mbps())
        );
        FabricSnapshot throttledEcmp = EcmpFabricSolver.solve(
                List.of(leafA, leafB, spine1, spine2, spine3, spine4),
                fourSpines,
                List.of(demand)
        );
        assertEquals(400_000L, throttledEcmp.getAllowedMbps(0, 1, 1));
        assertEquals(200_000L, throttledEcmp.getAllowedItemsPerTick(0, 1, 1));
        for (int e = 0; e < fourSpines.size(); e++) {
            assertEquals(100_000L, throttledEcmp.getEdgeUtilizationMbps(e));
        }

        // Topology 2: 2x 400G trunk (800_000 Mbps) -> full 500_000 Mbps = 250_000 items/tick
        AggregatedLinkEdge lag2x400 = new AggregatedLinkEdge(1, 2);
        assertTrue(lag2x400.addMember(LinkStandard.LINK_400G.mbps()));
        assertTrue(lag2x400.addMember(LinkStandard.LINK_400G.mbps()));
        assertEquals(800_000L, lag2x400.effectiveMbps());

        FabricSnapshot fullSnapshot = EcmpFabricSolver.solve(List.of(leafA, leafB), List.of(lag2x400), List.of(demand));
        assertEquals(500_000L, fullSnapshot.getAllowedMbps(0, 1, 1));
        assertEquals(250_000L, fullSnapshot.getAllowedItemsPerTick(0, 1, 1));
        assertEquals(5_000_000L, LinkStandard.toItemsPerSecond(fullSnapshot.getAllowedMbps(0, 1, 1)));
        assertEquals(0.625, fullSnapshot.maxEdgeUtilization(), 1e-9);
    }

    @Test
    void lagEdgeCapsAtEightParallelMembersAndTakesMinOfPortCablePort() {
        AggregatedLinkEdge edge = new AggregatedLinkEdge(20, 5);
        assertEquals(5, edge.nodeA());
        assertEquals(20, edge.nodeB());

        for (int i = 0; i < AggregatedLinkEdge.MAX_LAG_MEMBERS; i++) {
            // Port A 100G, cable 25G, port B 400G -> effective strand 25G
            assertTrue(edge.addMember(100_000L, 25_000L, 400_000L));
        }
        assertTrue(edge.isFull());
        assertEquals(8, edge.memberCount());
        assertEquals(200_000L, edge.effectiveMbps());

        // 9th strand must be rejected cleanly.
        assertFalse(edge.addMember(100_000L, 100_000L, 100_000L));
        assertEquals(8, edge.memberCount());
        assertEquals(200_000L, edge.effectiveMbps());
        assertThrows(IllegalArgumentException.class, () -> new AggregatedLinkEdge(7, 7));
    }

    @Test
    void progressiveWaterFillingSharesBottleneckFairlyAcrossCompetingFlows() {
        // Flow 1: col 0 -> col 2 via shared edge (A-B) 200G and dedicated edge (B-C) 400G
        // Flow 2: col 0 -> col 3 via shared edge (A-B) 200G and bottleneck edge (B-D) 100G
        FabricNode nA = new FabricNode(1, 0, false, 800_000L, 0L);
        FabricNode nB = new FabricNode(2, 1, false, 800_000L, 0L);
        FabricNode nC = new FabricNode(3, 2, false, 800_000L, 0L);
        FabricNode nD = new FabricNode(4, 3, false, 800_000L, 0L);

        List<AggregatedLinkEdge> edges = List.of(
                AggregatedLinkEdge.ofSingle(1, 2, 200_000L), // e0: shared
                AggregatedLinkEdge.ofSingle(2, 3, 400_000L), // e1: wide
                AggregatedLinkEdge.ofSingle(2, 4, 100_000L)  // e2: tight
        );

        // Two competing flows sharing e0 (200G):
        // Flow 1 demands 100G (goes to C), Flow 2 demands 300G (goes to D, limited by e2 = 100G).
        // Bottleneck e2 has R = 300/100 = 3.0 -> Flow 2 freezes at 100G.
        // Remaining on e0 is 100G -> Flow 1 gets its FULL 100G!
        List<FabricFlowDemand> cascading = List.of(
                new FabricFlowDemand(0, 2, 1, 3, 1, 1, 100_000L),
                new FabricFlowDemand(0, 3, 1, 4, 1, 1, 300_000L)
        );
        FabricSnapshot snap1 = EcmpFabricSolver.solve(List.of(nA, nB, nC, nD), edges, cascading);
        assertEquals(100_000L, snap1.getAllowedMbps(0, 2, 1));
        assertEquals(100_000L, snap1.getAllowedMbps(0, 3, 1));
        assertEquals(200_000L, snap1.getEdgeUtilizationMbps(0));
        assertEquals(100_000L, snap1.getEdgeUtilizationMbps(2));

        // Direct oversubscription on shared edge e0 (200G):
        // Flow A demands 100G, Flow B demands 300G -> offered 400G, R = 2.0
        // Proportional share: A gets 50G, B gets 150G.
        List<FabricFlowDemand> oversub = List.of(
                new FabricFlowDemand(0, 2, 1, 3, 1, 1, 100_000L),
                new FabricFlowDemand(0, 2, 1, 3, 2, 2, 300_000L)
        );
        FabricSnapshot snap2 = EcmpFabricSolver.solve(
                List.of(nA, nB, nC),
                List.of(
                        AggregatedLinkEdge.ofSingle(1, 2, 200_000L),
                        AggregatedLinkEdge.ofSingle(2, 3, 400_000L)
                ),
                oversub
        );
        assertEquals(50_000L, snap2.getAllowedMbps(0, 2, 1));
        assertEquals(150_000L, snap2.getAllowedMbps(0, 2, 2));
        assertEquals(200_000L, snap2.getTotalAllocatedMbps());
    }

    @Test
    void interVlanRoutingEnforcesL3RouterAclAndThroughputCap() {
        FabricNode leafA = new FabricNode(1, 0, false, 800_000L, 0L);
        FabricNode leafB = new FabricNode(2, 1, false, 800_000L, 0L);
        FabricFlowDemand interVlan = new FabricFlowDemand(0, 1, 1, 2, 10, 20, 200_000L);

        // 1. No L3 router -> blocked with 0.
        FabricNode l2Spine = new FabricNode(3, -1, false, 800_000L, 0L);
        List<AggregatedLinkEdge> edges = List.of(
                AggregatedLinkEdge.ofSingle(1, 3, 400_000L),
                AggregatedLinkEdge.ofSingle(3, 2, 400_000L)
        );
        FabricSnapshot noL3 = EcmpFabricSolver.solve(List.of(leafA, leafB, l2Spine), edges, List.of(interVlan));
        assertEquals(0L, noL3.getAllowedMbps(0, 1, 10, 20));
        assertEquals(0L, noL3.getAllowedItemsPerTick(0, 1, 10, 20));

        // 2. L3 router with ACL denying (10 -> 20) -> blocked with 0.
        FabricNode aclSpine = new FabricNode(3, -1, true, 800_000L, 400_000L)
                .withDeniedVlanPair(10, 20);
        assertFalse(aclSpine.allowsInterVlan(10, 20));
        assertTrue(aclSpine.allowsInterVlan(20, 10));
        FabricSnapshot denied = EcmpFabricSolver.solve(List.of(leafA, leafB, aclSpine), edges, List.of(interVlan));
        assertEquals(0L, denied.getAllowedMbps(0, 1, 10, 20));

        // 3. L3 router permitting (10 -> 20) with 100G L3 throughput cap -> throttled to 100_000 Mbps.
        FabricNode l3Spine = new FabricNode(3, -1, true, 800_000L, 100_000L)
                .withAllowedVlanPairs(FabricNode.packVlanPair(10, 20));
        FabricSnapshot routed = EcmpFabricSolver.solve(List.of(leafA, leafB, l3Spine), edges, List.of(interVlan));
        assertEquals(100_000L, routed.getAllowedMbps(0, 1, 10, 20));
        assertEquals(50_000L, routed.getAllowedItemsPerTick(0, 1, 10, 20));
        assertEquals(100_000L, routed.getEdgeUtilizationMbps(0));
        assertEquals(100_000L, routed.getEdgeUtilizationMbps(1));
    }

    @Test
    void intraColumnEastWestSameVlanUsesBackplaneWithZeroUplinkLoad() {
        FabricNode torA = new FabricNode(1, 0, false, 1_200_000L, 0L);
        FabricNode torB = new FabricNode(2, 1, false, 800_000L, 0L);
        AggregatedLinkEdge uplink = AggregatedLinkEdge.ofSingle(1, 2, 10_000L);
        FabricFlowDemand eastWest = new FabricFlowDemand(0, 0, 1, 1, 1, 1, 500_000L);

        FabricSnapshot snap = EcmpFabricSolver.solve(List.of(torA, torB), List.of(uplink), List.of(eastWest));
        assertEquals(1_200_000L, snap.getAllowedMbps(0, 0, 1));
        assertEquals(600_000L, snap.getAllowedItemsPerTick(0, 0, 1));
        assertEquals(500_000L, snap.getTotalAllocatedMbps());
        assertEquals(0L, snap.getEdgeUtilizationMbps(0));
        assertEquals(0.0, snap.maxEdgeUtilization(), 1e-12);
    }
}
