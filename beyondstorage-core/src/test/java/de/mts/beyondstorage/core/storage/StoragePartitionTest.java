package de.mts.beyondstorage.core.storage;

import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StoragePartitionTest {
    @Test
    void validatesConstructorParameters() {
        assertThrows(IllegalArgumentException.class, () -> new StoragePartition(1L, (byte) 0, 100L, 10, 50));
        assertThrows(IllegalArgumentException.class, () -> new StoragePartition(1L, ResourceKind.ITEM, -1L, 10, 50));
        assertThrows(IllegalArgumentException.class, () -> new StoragePartition(1L, ResourceKind.ITEM, 100L, -1, 50));
        assertThrows(IllegalArgumentException.class, () -> new StoragePartition(1L, ResourceKind.ITEM, 100L, 50, 49));
        assertThrows(IllegalArgumentException.class, () -> new StoragePartition(1L, ResourceKind.ITEM, 100L, 10, 50, 0));
    }

    @Test
    void insertExtractSimulateAndGuardRails() {
        StoragePartition p = new StoragePartition(1L, ResourceKind.ITEM, 100L, 10, 110);
        long iron = ResourceKey.pack(ResourceKind.ITEM, 1L);
        long gold = ResourceKey.pack(ResourceKind.ITEM, 2L);
        long water = ResourceKey.pack(ResourceKind.FLUID, 1L);

        // Reject invalid inputs
        assertEquals(0L, p.insert(ResourceKey.EMPTY, 10L, false));
        assertEquals(0L, p.insert(iron, 0L, false));
        assertEquals(0L, p.insert(iron, -10L, false));
        assertEquals(0L, p.insert(water, 10L, false));
        assertEquals(0L, p.extract(ResourceKey.EMPTY, 10L, false));
        assertEquals(0L, p.extract(iron, 0L, false));
        assertEquals(0L, p.extract(water, 10L, false));
        assertEquals(0L, p.extract(iron, 10L, false));
        assertEquals(0L, p.getAmount(water));
        assertEquals(0L, p.getAmount(ResourceKey.EMPTY));

        // Simulate insert does not mutate state
        assertEquals(60L, p.insert(iron, 60L, true));
        assertEquals(0L, p.getUsedAmount());
        assertEquals(0, p.getEntryCount());
        assertEquals(0L, p.getAmount(iron));

        // Real insert + partial fit at capacity boundary
        assertEquals(60L, p.insert(iron, 60L, false));
        assertEquals(40L, p.insert(gold, 80L, true));
        assertEquals(60L, p.getUsedAmount());
        assertEquals(40L, p.insert(gold, 80L, false));
        assertEquals(100L, p.getUsedAmount());
        assertEquals(0L, p.getRemainingCapacity());
        assertEquals(0L, p.insert(iron, 1L, false));

        // Simulate extract does not mutate state
        assertEquals(25L, p.extract(iron, 25L, true));
        assertEquals(60L, p.getAmount(iron));
        assertEquals(100L, p.getUsedAmount());

        // Real partial extract, then full extract removing key
        assertEquals(25L, p.extract(iron, 25L, false));
        assertEquals(35L, p.getAmount(iron));
        assertEquals(2, p.getEntryCount());
        assertEquals(35L, p.extract(iron, 100L, false));
        assertEquals(0L, p.getAmount(iron));
        assertFalse(p.containsKey(iron));
        assertEquals(1, p.getEntryCount());
        assertTrue(p.containsKey(gold));
        assertEquals(40L, p.getUsedAmount());

        p.clear();
        assertEquals(0L, p.getUsedAmount());
        assertEquals(0, p.getEntryCount());
        assertEquals(0L, p.getAmount(gold));
    }

    @Test
    void handlesLongMaxValueCapacityWithoutOverflow() {
        StoragePartition p = new StoragePartition(2L, ResourceKind.FLUID, Long.MAX_VALUE, 10, 210);
        long water = ResourceKey.pack(ResourceKind.FLUID, 1L);

        assertEquals(Long.MAX_VALUE - 10L, p.insert(water, Long.MAX_VALUE - 10L, false));
        assertEquals(10L, p.insert(water, Long.MAX_VALUE, true));
        assertEquals(10L, p.insert(water, Long.MAX_VALUE, false));
        assertEquals(Long.MAX_VALUE, p.getUsedAmount());
        assertEquals(0L, p.getRemainingCapacity());
        assertEquals(210, p.getCurrentHeatHu());
        assertEquals(Long.MAX_VALUE, p.extract(water, Long.MAX_VALUE, true));
    }

    @Test
    void backwardShiftDeletionPreservesProbeChainsAcrossCollisions() {
        StoragePartition p = new StoragePartition(3L, ResourceKind.ITEM, 10_000_000L, 0, 100, 16);
        Map<Long, Long> ref = new HashMap<>();
        SplittableRandom rng = new SplittableRandom(0x5EED_BEEFL);

        int keyPool = 10; // Stays at tableSize = 16 (maxFill = 10) to maximize cluster collisions & wrap-around.
        long[] keys = new long[keyPool];
        for (int i = 0; i < keyPool; i++) {
            keys[i] = ResourceKey.pack(ResourceKind.ITEM, i + 1L);
        }

        for (int step = 0; step < 10_000; step++) {
            long key = keys[rng.nextInt(keyPool)];
            boolean doInsert = rng.nextBoolean();
            long amt = 1L + rng.nextInt(50);

            if (doInsert) {
                long actual = p.insert(key, amt, false);
                assertEquals(amt, actual);
                ref.merge(key, amt, Long::sum);
            } else {
                long current = ref.getOrDefault(key, 0L);
                long requested = (rng.nextInt(3) == 0) ? current : amt; // Frequently force full deletion.
                long expected = Math.min(current, requested);
                long actual = p.extract(key, requested, false);
                assertEquals(expected, actual);
                long left = current - expected;
                if (left == 0L) {
                    ref.remove(key);
                } else {
                    ref.put(key, left);
                }
            }

            if (step % 50 == 0) {
                assertEquals(ref.size(), p.getEntryCount());
                long refSum = 0L;
                for (long k : keys) {
                    long expectedAmt = ref.getOrDefault(k, 0L);
                    assertEquals(expectedAmt, p.getAmount(k));
                    refSum += expectedAmt;
                }
                assertEquals(refSum, p.getUsedAmount());
            }
        }

        assertEquals(16, p.getTableLength());

        // Verify forEach visits the exact reference set.
        Map<Long, Long> visited = new HashMap<>();
        p.forEach(visited::put);
        assertEquals(ref, visited);

        // Drain everything and confirm empty state.
        for (long k : keys) {
            long expected = ref.getOrDefault(k, 0L);
            assertEquals(expected, p.extract(k, Long.MAX_VALUE, false));
            assertEquals(0L, p.getAmount(k));
        }
        assertEquals(0, p.getEntryCount());
        assertEquals(0L, p.getUsedAmount());
    }

    @Test
    void interpolatesHeatLinearlyAndClampsStrictly() {
        StoragePartition p = new StoragePartition(4L, ResourceKind.ITEM, 1_000L, 100, 500);
        long k = ResourceKey.pack(ResourceKind.ITEM, 1L);

        assertEquals(100, p.getCurrentHeatHu());
        p.insert(k, 250L, false);
        assertEquals(200, p.getCurrentHeatHu());
        p.insert(k, 250L, false);
        assertEquals(300, p.getCurrentHeatHu());
        p.insert(k, 500L, false);
        assertEquals(500, p.getCurrentHeatHu());

        // Zero-capacity guard
        StoragePartition zeroCap = new StoragePartition(5L, ResourceKind.ITEM, 0L, 42, 120);
        assertEquals(42, zeroCap.getCurrentHeatHu());

        // Flat thermal curve (idle == max)
        StoragePartition flat = new StoragePartition(6L, ResourceKind.ITEM, 100L, 75, 75);
        flat.insert(k, 50L, false);
        assertEquals(75, flat.getCurrentHeatHu());

        // Huge capacity triggers 128-bit overflow-safe multiplication without precision loss or wrap
        StoragePartition huge = new StoragePartition(7L, ResourceKind.FLUID, Long.MAX_VALUE, 100, 1_100);
        long fluidKey = ResourceKey.pack(ResourceKind.FLUID, 1L);
        huge.insert(fluidKey, Long.MAX_VALUE / 2L, false);
        int midHeat = huge.getCurrentHeatHu();
        assertTrue(midHeat >= 599 && midHeat <= 600, "Expected midpoint near 600, got " + midHeat);
        assertTrue(midHeat >= 100 && midHeat <= 1_100);
    }

    @Test
    void growsAndRehashesAcrossManyThousandKeys() {
        int keyCount = 10_000;
        StoragePartition p = new StoragePartition(8L, ResourceKind.ITEM, 100_000_000L, 50, 450);

        for (int i = 1; i <= keyCount; i++) {
            long key = ResourceKey.pack(ResourceKind.ITEM, i);
            assertEquals(i, p.insert(key, i, false));
        }

        assertEquals(keyCount, p.getEntryCount());
        long expectedTotal = (long) keyCount * (keyCount + 1L) / 2L;
        assertEquals(expectedTotal, p.getUsedAmount());
        assertTrue(p.getTableLength() > keyCount);

        long[] visitedSum = {0L};
        int[] visitedCount = {0};
        p.forEach((key, amount) -> {
            assertEquals(ResourceKey.localIdOf(key), amount);
            visitedSum[0] += amount;
            visitedCount[0]++;
        });
        assertEquals(keyCount, visitedCount[0]);
        assertEquals(expectedTotal, visitedSum[0]);

        // Delete half the keys and verify the remaining half is intact.
        for (int i = 1; i <= keyCount; i += 2) {
            long key = ResourceKey.pack(ResourceKind.ITEM, i);
            assertEquals(i, p.extract(key, i, false));
            assertEquals(0L, p.getAmount(key));
        }
        assertEquals(keyCount / 2, p.getEntryCount());
        for (int i = 2; i <= keyCount; i += 2) {
            long key = ResourceKey.pack(ResourceKind.ITEM, i);
            assertEquals(i, p.getAmount(key));
        }
    }
}
