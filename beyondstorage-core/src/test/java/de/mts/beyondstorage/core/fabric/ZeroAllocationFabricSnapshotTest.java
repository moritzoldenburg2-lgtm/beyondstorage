package de.mts.beyondstorage.core.fabric;

import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Hard QA gate verifying zero heap allocations in steady-state fabric snapshot lookups
 * and odd-Mbps fractional carry updates.
 */
class ZeroAllocationFabricSnapshotTest {
    private static final int WARMUP_ROUNDS = 20;
    private static final int WARMUP_ITERATIONS_PER_ROUND = 10_000;
    private static final int MEASURED_ITERATIONS = 100_000;

    @Test
    void steadyStateSnapshotLookupsAndRateCarryAllocateZeroBytes() {
        java.lang.management.ThreadMXBean baseBean = ManagementFactory.getThreadMXBean();
        assertTrue(baseBean instanceof ThreadMXBean, "Expected com.sun.management.ThreadMXBean");
        ThreadMXBean threadBean = (ThreadMXBean) baseBean;
        assertTrue(threadBean.isThreadAllocatedMemorySupported(), "Thread allocated memory tracking must be supported");
        threadBean.setThreadAllocatedMemoryEnabled(true);

        FabricNode leafA = new FabricNode(1, 0, false, 1_600_000L, 0L);
        FabricNode leafB = new FabricNode(2, 1, false, 1_600_000L, 0L);
        FabricNode spineL3 = new FabricNode(3, -1, true, 1_600_000L, 400_000L);
        List<AggregatedLinkEdge> edges = List.of(
                AggregatedLinkEdge.ofSingle(1, 3, 400_000L),
                AggregatedLinkEdge.ofSingle(3, 2, 400_000L)
        );
        List<FabricFlowDemand> demands = List.of(
                new FabricFlowDemand(0, 0, 1, 1, 1, 1, 250_000L),
                new FabricFlowDemand(0, 1, 1, 2, 1, 1, 150_000L),
                new FabricFlowDemand(0, 1, 1, 2, 10, 20, 100_001L)
        );
        FabricSnapshot snapshot = EcmpFabricSolver.solve(List.of(leafA, leafB, spineL3), edges, demands);
        EndpointRateCarry carry = new EndpointRateCarry();

        // Warm up JIT (tiered compilation + OSR) and ThreadMXBean before measuring so one-time
        // runtime housekeeping (e.g. Tier-4 transition allocations) settles outside the window.
        long sink = 0L;
        for (int r = 0; r < WARMUP_ROUNDS; r++) {
            sink ^= runWorkload(snapshot, carry, WARMUP_ITERATIONS_PER_ROUND);
        }

        long dummy = threadBean.getCurrentThreadAllocatedBytes();
        long before = threadBean.getCurrentThreadAllocatedBytes();
        sink ^= runWorkload(snapshot, carry, MEASURED_ITERATIONS);
        long after = threadBean.getCurrentThreadAllocatedBytes();

        long allocatedBytes = after - before;
        assertEquals(0L, allocatedBytes,
                "Expected 0 bytes allocated in steady-state fabric snapshot hot path (sink=" + sink
                        + ", dummy=" + dummy + "), got " + allocatedBytes);
    }

    private static long runWorkload(FabricSnapshot snapshot, EndpointRateCarry carry, int iterations) {
        long sink = 0L;
        for (int i = 0; i < iterations; i++) {
            // Intra-VLAN cross-column lookup
            long intraRate = snapshot.getAllowedItemsPerTick(0, 1, 1);
            // Inter-VLAN L3-routed lookup
            long interRate = snapshot.getAllowedItemsPerTick(0, 1, 10, 20);
            // Intra-column East-West backplane lookup
            long backplaneRate = snapshot.getAllowedItemsPerTick(0, 0, 1);
            // Missing key lookup
            long missRate = snapshot.getAllowedItemsPerTick(3, 7, 99);
            // Odd-Mbps 1-bit carry accumulator
            long carried = carry.nextItemsThisTick(100_001L);

            sink += intraRate + interRate + backplaneRate + missRate + carried;
        }
        return sink;
    }
}
