package de.mts.beyondstorage.core.storage;

import com.sun.management.ThreadMXBean;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Hard QA gate verifying zero heap allocations in the steady-state storage hot path.
 */
class ZeroAllocationStorageTest {
    private static final int KEY_COUNT = 64;
    private static final int WARMUP_ITERATIONS = 20_000;
    private static final int MEASURED_ITERATIONS = 50_000;

    private static final class Accumulator implements EntryVisitor {
        long keyChecksum;
        long totalAmount;

        @Override
        public void accept(long key, long amount) {
            this.keyChecksum ^= key;
            this.totalAmount += amount;
        }

        void reset() {
            this.keyChecksum = 0L;
            this.totalAmount = 0L;
        }
    }

    @Test
    void steadyStateHotPathAllocatesZeroBytes() {
        java.lang.management.ThreadMXBean baseBean = ManagementFactory.getThreadMXBean();
        assertTrue(baseBean instanceof ThreadMXBean, "Expected com.sun.management.ThreadMXBean");
        ThreadMXBean threadBean = (ThreadMXBean) baseBean;
        assertTrue(threadBean.isThreadAllocatedMemorySupported(), "Thread allocated memory tracking must be supported");
        threadBean.setThreadAllocatedMemoryEnabled(true);

        StoragePool pool = new StoragePool(8);
        StoragePartition itemPartition = new StoragePartition(1L, ResourceKind.ITEM, 4_096_000L, 40, 400, 256);
        StoragePartition fluidPartition = new StoragePartition(2L, ResourceKind.FLUID, 4_096_000L, 40, 400, 256);
        assertTrue(pool.mount(itemPartition));
        assertTrue(pool.mount(fluidPartition));

        long[] itemKeys = new long[KEY_COUNT];
        long[] fluidKeys = new long[KEY_COUNT];
        for (int i = 0; i < KEY_COUNT; i++) {
            itemKeys[i] = ResourceKey.pack(ResourceKind.ITEM, i + 1L);
            fluidKeys[i] = ResourceKey.pack(ResourceKind.FLUID, i + 1L);
            pool.insert(itemKeys[i], 1_000L, false);
            pool.insert(fluidKeys[i], 1_000L, false);
        }

        Accumulator visitor = new Accumulator();

        // Warm up JIT and class initialization so steady-state execution performs no lazy allocations.
        long sink = runWorkload(pool, itemPartition, fluidPartition, itemKeys, fluidKeys, visitor, WARMUP_ITERATIONS);

        long before = threadBean.getCurrentThreadAllocatedBytes();
        sink ^= runWorkload(pool, itemPartition, fluidPartition, itemKeys, fluidKeys, visitor, MEASURED_ITERATIONS);
        long after = threadBean.getCurrentThreadAllocatedBytes();

        long allocatedBytes = after - before;
        assertEquals(0L, allocatedBytes,
                "Expected 0 bytes allocated in steady-state hot path (sink=" + sink + "), got " + allocatedBytes);
    }

    private static long runWorkload(
            StoragePool pool,
            StoragePartition itemPartition,
            StoragePartition fluidPartition,
            long[] itemKeys,
            long[] fluidKeys,
            Accumulator visitor,
            int iterations
    ) {
        long sink = 0L;
        for (int i = 0; i < iterations; i++) {
            int idx = i & (KEY_COUNT - 1);
            long itemKey = itemKeys[idx];
            long fluidKey = fluidKeys[idx];

            sink += pool.insert(itemKey, 10L, true);
            sink += pool.insert(itemKey, 10L, false);
            sink += pool.extract(itemKey, 10L, true);
            sink += pool.extract(itemKey, 10L, false);

            // Force full removal (backward-shift deletion) and immediate re-insert every 16th iteration.
            if ((i & 15) == 0) {
                long current = pool.getAmount(fluidKey);
                sink += pool.extract(fluidKey, current, false);
                sink += pool.insert(fluidKey, current, false);
            } else {
                sink += pool.insert(fluidKey, 50L, false);
                sink += pool.extract(fluidKey, 50L, false);
            }

            sink += pool.getAmount(itemKey);
            sink += pool.getTotalUsed(ResourceKind.ITEM);
            sink += pool.getTotalUsed(ResourceKind.FLUID);
            sink += itemPartition.getCurrentHeatHu();
            sink += fluidPartition.getCurrentHeatHu();

            // Run forEach periodically inside the measured loop to verify zero allocations without O(N^2) runtime.
            if ((i & 63) == 0) {
                visitor.reset();
                itemPartition.forEach(visitor);
                fluidPartition.forEach(visitor);
                sink ^= visitor.keyChecksum + visitor.totalAmount;
            }
        }
        return sink;
    }
}
