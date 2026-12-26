package de.mts.beyondstorage.core.storage.hsm;

import com.sun.management.ThreadMXBean;
import de.mts.beyondstorage.core.fabric.AggregatedLinkEdge;
import de.mts.beyondstorage.core.fabric.EcmpFabricSolver;
import de.mts.beyondstorage.core.fabric.FabricFlowDemand;
import de.mts.beyondstorage.core.fabric.FabricNode;
import de.mts.beyondstorage.core.fabric.FabricSnapshot;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 6th hard Zero-Allocation gate: verifies 0 bytes allocated in steady-state HSM heat tracking,
 * tiered read/write routing, watermark destaging/promotion ticks, FabricSnapshot throttling,
 * and telemetry reads.
 */
class ZeroAllocationHsmTieringTest {
    private static final int WARMUP_ROUNDS = 20;
    private static final int WARMUP_ITERATIONS = 5_000;
    private static final int MEASURED_ITERATIONS = 50_000;

    private static final long KEY_A = ResourceKey.pack(ResourceKind.ITEM, 1L);
    private static final long KEY_B = ResourceKey.pack(ResourceKind.ITEM, 2L);
    private static final long KEY_C = ResourceKey.pack(ResourceKind.ITEM, 3L);

    @Test
    void steadyStateHsmHeatTrackingTieringTickAndTelemetryAllocateZeroBytes() {
        java.lang.management.ThreadMXBean baseBean = ManagementFactory.getThreadMXBean();
        assertTrue(baseBean instanceof ThreadMXBean, "Expected com.sun.management.ThreadMXBean");
        ThreadMXBean threadBean = (ThreadMXBean) baseBean;
        assertTrue(threadBean.isThreadAllocatedMemorySupported(), "Thread allocated memory tracking must be supported");
        threadBean.setThreadAllocatedMemoryEnabled(true);

        StoragePool pool = new StoragePool();
        StoragePartition t0 = new StoragePartition(1, ResourceKind.ITEM, 10_000, 5, 14, 100, 0);
        t0.setVolumeId(0);
        t0.setLayerRole(StorageLayerRole.HOT_CACHE, false);
        t0.setRackColumnIndex(0);
        t0.setVlanId(1);

        StoragePartition t1 = new StoragePartition(2, ResourceKind.ITEM, 10_000, 3, 8, 200, 0);
        t1.setVolumeId(0);
        t1.setLayerRole(StorageLayerRole.WARM_ACTIVE, false);
        t1.setRackColumnIndex(1);
        t1.setVlanId(1);

        StoragePartition t2 = new StoragePartition(3, ResourceKind.ITEM, 50_000, 1, 10, 300, 0);
        t2.setVolumeId(0);
        t2.setLayerRole(StorageLayerRole.COLD_BULK, false);
        t2.setRackColumnIndex(1);
        t2.setVlanId(1);

        pool.mount(t0);
        pool.mount(t1);
        pool.mount(t2);
        pool.configureServerBandwidth(100, 1_000_000L);
        pool.configureServerBandwidth(200, 1_000_000L);
        pool.configureServerBandwidth(300, 1_000_000L);

        HsmTieringEngine hsm = pool.getHsmEngine();
        hsm.setMigrationBudgetPerTick(16);
        hsm.setKeyPolicy(0, KEY_C, TieringPolicy.WRITE_AROUND_COLD);

        // Pre-populate keys in open-addressing tables so steady state never resizes.
        t0.insert(KEY_A, 8_500, false);
        t1.insert(KEY_B, 500, false);
        t2.insert(KEY_C, 1_000, false);
        PrimitiveHeatTracker heat = hsm.getHeatTracker();
        heat.recordReadKey(KEY_A, 128);
        heat.recordWriteKey(KEY_B, 256);
        heat.recordReadKey(KEY_C, 64);

        FabricNode col0 = new FabricNode(1, 0, false, 1_000_000L, 0L);
        FabricNode col1 = new FabricNode(2, 1, false, 1_000_000L, 0L);
        FabricSnapshot snapshot = EcmpFabricSolver.solve(
                List.of(col0, col1),
                List.of(AggregatedLinkEdge.ofSingle(1, 2, 1_000L)),
                List.of(new FabricFlowDemand(0, 1, 1, 2, 1, 1, 1_000L))
        );

        long sink = 0L;
        long tick = 0L;
        for (int r = 0; r < WARMUP_ROUNDS; r++) {
            sink ^= runWorkload(pool, hsm, heat, snapshot, tick, WARMUP_ITERATIONS);
            tick += WARMUP_ITERATIONS;
        }
        // Prime ThreadMXBean and run one full measured-length pass so one-time C2/runtime
        // housekeeping settles strictly outside the measured steady-state window.
        sink ^= threadBean.getCurrentThreadAllocatedBytes();
        sink ^= runWorkload(pool, hsm, heat, snapshot, tick, MEASURED_ITERATIONS);
        tick += MEASURED_ITERATIONS;

        long before = threadBean.getCurrentThreadAllocatedBytes();
        sink ^= runWorkload(pool, hsm, heat, snapshot, tick, MEASURED_ITERATIONS);
        long after = threadBean.getCurrentThreadAllocatedBytes();

        long allocatedBytes = after - before;
        assertEquals(0L, allocatedBytes,
                "Expected 0 bytes allocated in steady-state HSM hot path (sink=" + sink
                        + "), got " + allocatedBytes);
    }

    private static long runWorkload(
            StoragePool pool,
            HsmTieringEngine hsm,
            PrimitiveHeatTracker heat,
            FabricSnapshot snapshot,
            long startTick,
            int iterations
    ) {
        long sink = 0L;
        for (int i = 0; i < iterations; i++) {
            long tick = startTick + i;
            if ((i & 15) == 0) {
                pool.resetServerBandwidthTick();
            }
            long w1 = hsm.write(0, KEY_A, 1, true, false, tick);
            long r1 = hsm.read(0, KEY_A, 1, true, false, tick);
            long w2 = hsm.write(0, KEY_C, 1, true, false, tick);
            long r2 = hsm.read(0, KEY_C, 1, true, false, tick);
            heat.recordReadKey(KEY_B, 16);
            heat.recordWriteKey(KEY_B, 8);
            if ((i & 31) == 0) {
                heat.stepDecaySlice(8);
            }
            hsm.tick(tick, snapshot);
            sink += w1 + r1 + w2 + r2 + heat.getHeatForKey(KEY_B)
                    + hsm.getCacheHitRatePct(0)
                    + hsm.getTier0FillPct(0)
                    + hsm.getTier1FillPct(0)
                    + hsm.getTier2FillPct(0)
                    + hsm.getDestagingItemsPerSec(0)
                    + hsm.getPromotionsPerSec(0)
                    + hsm.getBypassItemsPerSec(0)
                    + hsm.getHysteresisStatus(0);
        }
        return sink;
    }
}
