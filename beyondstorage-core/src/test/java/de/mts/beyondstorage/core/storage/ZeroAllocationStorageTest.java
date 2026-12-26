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
        StoragePartition itemPartition = new StoragePartition(1L, ResourceKind.ITEM, 4_096_000L, 40, 400, 256, 101L, 80);
        StoragePartition itemSecondary = new StoragePartition(3L, ResourceKind.ITEM, 4_096_000L, 40, 400, 256, 102L, 20);
        StoragePartition fluidPartition = new StoragePartition(2L, ResourceKind.FLUID, 4_096_000L, 40, 400, 256, 101L, 80);
        assertTrue(pool.mount(itemPartition));
        assertTrue(pool.mount(itemSecondary));
        assertTrue(pool.mount(fluidPartition));
        pool.configureServerBandwidth(101L, 100_000L);
        pool.configureServerBandwidth(102L, 100_000L);

        long[] itemKeys = new long[KEY_COUNT];
        long[] fluidKeys = new long[KEY_COUNT];
        for (int i = 0; i < KEY_COUNT; i++) {
            itemKeys[i] = ResourceKey.pack(ResourceKind.ITEM, i + 1L);
            fluidKeys[i] = ResourceKey.pack(ResourceKind.FLUID, i + 1L);
            pool.insert(itemKeys[i], 1_000L, false);
            pool.insert(fluidKeys[i], 1_000L, false);
        }

        Accumulator visitor = new Accumulator();
        long[] distinctScratch = new long[16];
        long[] srvUsedScratch = new long[4];
        long[] srvCapScratch = new long[4];

        // Warm up JIT and class initialization so steady-state execution performs no lazy allocations.
        long sink = runWorkload(
                pool, itemPartition, fluidPartition, itemKeys, fluidKeys, visitor,
                distinctScratch, srvUsedScratch, srvCapScratch, WARMUP_ITERATIONS
        );

        long before = threadBean.getCurrentThreadAllocatedBytes();
        sink ^= runWorkload(
                pool, itemPartition, fluidPartition, itemKeys, fluidKeys, visitor,
                distinctScratch, srvUsedScratch, srvCapScratch, MEASURED_ITERATIONS
        );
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
            long[] distinctScratch,
            long[] srvUsedScratch,
            long[] srvCapScratch,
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

            pool.resetServerBandwidthTick();
            sink += pool.insertThrottled(itemKey, 10L, true);
            sink += pool.insertThrottled(itemKey, 10L, false);
            sink += pool.extractThrottled(itemKey, 10L, true);
            sink += pool.extractThrottled(itemKey, 10L, false);
            sink += pool.insertThrottled(fluidKey, 50L, true);
            sink += pool.insertThrottled(fluidKey, 50L, false);
            sink += pool.extractThrottled(fluidKey, 50L, true);
            sink += pool.extractThrottled(fluidKey, 50L, false);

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
            sink += pool.getPartition(1L).getUsedAmount();
            sink += pool.getServerIndex(101L);

            // Run O(1)/O(P) utilities, forEach, and refreshPriorityOrder periodically inside the measured loop.
            if ((i & 63) == 0) {
                pool.refreshPriorityOrder();
                pool.aggregateAllServerStorage(srvUsedScratch, srvCapScratch);
                sink += srvUsedScratch[0] + srvCapScratch[0];
                sink += pool.collectDistinctKeys(ResourceKind.ITEM, distinctScratch);
                visitor.reset();
                itemPartition.forEach(visitor);
                fluidPartition.forEach(visitor);
                sink ^= visitor.keyChecksum + visitor.totalAmount;
            }
        }
        return sink;
    }
}
