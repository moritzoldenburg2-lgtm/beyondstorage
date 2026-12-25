package de.mts.beyondstorage.core.storage;

import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StoragePoolTest {
    @Test
    void defragmentsIntoExistingPartitionBeforeFreeSpace() {
        StoragePool pool = new StoragePool();
        StoragePartition p1 = new StoragePartition(1L, ResourceKind.ITEM, 1_000L, 10, 100);
        StoragePartition p2 = new StoragePartition(2L, ResourceKind.ITEM, 1_000L, 10, 100);

        long iron = ResourceKey.pack(ResourceKind.ITEM, 1L);
        p2.insert(iron, 600L, false);

        assertTrue(pool.mount(p1));
        assertTrue(pool.mount(p2));

        // 700 items: 400 should go into p2 (which already holds iron), 300 into p1.
        assertEquals(700L, pool.insert(iron, 700L, false));
        assertEquals(1_000L, p2.getAmount(iron));
        assertEquals(300L, p1.getAmount(iron));
        assertEquals(1_300L, pool.getAmount(iron));
        assertEquals(1_300L, pool.getTotalUsed(ResourceKind.ITEM));
        assertEquals(2_000L, pool.getTotalCapacity(ResourceKind.ITEM));
    }

    @Test
    void simulateInsertDoesNotDoubleCountAndDoesNotMutate() {
        StoragePool singlePool = new StoragePool();
        StoragePartition p1 = new StoragePartition(1L, ResourceKind.ITEM, 1_000L, 10, 100);
        long iron = ResourceKey.pack(ResourceKind.ITEM, 1L);
        p1.insert(iron, 600L, false);
        singlePool.mount(p1);

        // Only 400 free in p1 — Pass 2 must NOT double-count p1!
        assertEquals(400L, singlePool.insert(iron, 700L, true));
        assertEquals(600L, p1.getAmount(iron));
        assertEquals(600L, p1.getUsedAmount());

        // With a second empty partition of 1000 capacity, full 700 fits in simulation without mutating either.
        StoragePartition p2 = new StoragePartition(2L, ResourceKind.ITEM, 1_000L, 10, 100);
        singlePool.mount(p2);
        assertEquals(700L, singlePool.insert(iron, 700L, true));
        assertEquals(1_400L, singlePool.insert(iron, 2_000L, true));
        assertEquals(600L, p1.getAmount(iron));
        assertEquals(0L, p2.getAmount(iron));
    }

    @Test
    void multiPartitionExtractAndSimulate() {
        StoragePool pool = new StoragePool();
        StoragePartition p1 = new StoragePartition(1L, ResourceKind.ITEM, 500L, 10, 100);
        StoragePartition p2 = new StoragePartition(2L, ResourceKind.ITEM, 500L, 10, 100);
        long cobble = ResourceKey.pack(ResourceKind.ITEM, 1L);

        pool.mount(p1);
        pool.mount(p2);

        assertEquals(800L, pool.insert(cobble, 800L, false));
        assertEquals(500L, p1.getAmount(cobble));
        assertEquals(300L, p2.getAmount(cobble));

        assertEquals(650L, pool.extract(cobble, 650L, true));
        assertEquals(800L, pool.getAmount(cobble));

        assertEquals(650L, pool.extract(cobble, 650L, false));
        assertEquals(0L, p1.getAmount(cobble));
        assertEquals(150L, p2.getAmount(cobble));
        assertEquals(150L, pool.getAmount(cobble));

        assertEquals(150L, pool.extract(cobble, 1_000L, false));
        assertEquals(0L, pool.getAmount(cobble));
    }

    @Test
    void mountUnmountRejectsDuplicatesAndPreservesPartitionData() {
        StoragePool pool = new StoragePool(1);
        StoragePartition p1 = new StoragePartition(100L, ResourceKind.ITEM, 4_000L, 10, 80);
        StoragePartition p1Duplicate = new StoragePartition(100L, ResourceKind.ITEM, 8_000L, 10, 80);
        StoragePartition p2 = new StoragePartition(200L, ResourceKind.ITEM, 4_000L, 10, 80);
        long diamond = ResourceKey.pack(ResourceKind.ITEM, 7L);

        assertTrue(pool.mount(p1));
        assertFalse(pool.mount(p1Duplicate));
        assertTrue(pool.mount(p2)); // Exercises backing-array growth from 1 -> 2.
        assertEquals(2, pool.getPartitionCount());
        assertSame(p1, pool.getPartition(100L));
        assertSame(p2, pool.getPartitionAt(1));
        assertThrows(IndexOutOfBoundsException.class, () -> pool.getPartitionAt(2));

        assertEquals(128L, pool.insert(diamond, 128L, false));
        assertEquals(128L, pool.getAmount(diamond));

        StoragePartition unmounted = pool.unmount(100L);
        assertSame(p1, unmounted);
        assertNull(pool.unmount(100L));
        assertEquals(1, pool.getPartitionCount());
        assertEquals(0L, pool.getAmount(diamond));
        assertEquals(4_000L, pool.getTotalCapacity(ResourceKind.ITEM));
        assertEquals(128L, p1.getAmount(diamond)); // Data preserved inside partition!

        assertTrue(pool.mount(unmounted));
        assertNotNull(pool.getPartition(100L));
        assertEquals(128L, pool.getAmount(diamond));
        assertEquals(8_000L, pool.getTotalCapacity(ResourceKind.ITEM));
    }

    @Test
    void separatesItemAndFluidPartitionsWithExactCapacities() {
        StoragePool pool = new StoragePool();
        StoragePartition itemDrive = new StoragePartition(1L, ResourceKind.ITEM, 4_000L, 10, 60);
        StoragePartition smallFluidDrive = new StoragePartition(2L, ResourceKind.FLUID, 4_000L, 10, 60);
        StoragePartition hugeFluidDrive = new StoragePartition(3L, ResourceKind.FLUID, 4_096_000L, 40, 400);

        pool.mount(itemDrive);
        pool.mount(smallFluidDrive);
        pool.mount(hugeFluidDrive);

        long itemKey = ResourceKey.pack(ResourceKind.ITEM, 1L);
        long waterKey = ResourceKey.pack(ResourceKind.FLUID, 1L);

        assertEquals(4_000L, pool.getTotalCapacity(ResourceKind.ITEM));
        assertEquals(4_100_000L, pool.getTotalCapacity(ResourceKind.FLUID));

        assertEquals(1_000L, pool.insert(itemKey, 1_000L, false));
        assertEquals(4_100_000L, pool.insert(waterKey, 5_000_000L, false));

        assertEquals(1_000L, pool.getTotalUsed(ResourceKind.ITEM));
        assertEquals(4_100_000L, pool.getTotalUsed(ResourceKind.FLUID));
        assertEquals(4_000L, smallFluidDrive.getAmount(waterKey));
        assertEquals(4_096_000L, hugeFluidDrive.getAmount(waterKey));
        assertEquals(0L, itemDrive.getAmount(waterKey));
        assertEquals(0L, hugeFluidDrive.getAmount(itemKey));

        // Verify filtered forEach visits only the requested kind.
        long[] fluidSum = {0L};
        pool.forEach(ResourceKind.FLUID, (k, amt) -> {
            assertEquals(ResourceKind.FLUID, ResourceKey.kindOf(k));
            fluidSum[0] += amt;
        });
        assertEquals(4_100_000L, fluidSum[0]);

        // Verify forEachEntry for ITEM, FLUID, and 0 (all kinds).
        long[] itemSum = {0L};
        pool.forEachEntry(ResourceKind.ITEM, (k, amt) -> {
            assertEquals(ResourceKind.ITEM, ResourceKey.kindOf(k));
            itemSum[0] += amt;
        });
        assertEquals(1_000L, itemSum[0]);

        long[] fluidEntrySum = {0L};
        pool.forEachEntry(ResourceKind.FLUID, (k, amt) -> {
            assertEquals(ResourceKind.FLUID, ResourceKey.kindOf(k));
            fluidEntrySum[0] += amt;
        });
        assertEquals(4_100_000L, fluidEntrySum[0]);

        long[] allSum = {0L};
        pool.forEachEntry((byte) 0, (k, amt) -> allSum[0] += amt);
        assertEquals(4_101_000L, allSum[0]);
    }
}
