package de.mts.beyondstorage.core.resource;

import de.mts.beyondstorage.core.CoreConstants;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResourceKeyTest {
    @Test
    void coreConstantsMatchSpecification() {
        assertEquals(250, CoreConstants.SUB_UNITS_PER_BW);
        assertEquals(250, CoreConstants.ITEM_BANDWIDTH_UNITS);
        assertEquals(1, CoreConstants.FLUID_MB_BANDWIDTH_UNITS);
        assertEquals(16, CoreConstants.RACK_UNITS);
        assertEquals(0xFFFF, CoreConstants.RACK_FULL_MASK);
        assertEquals(20, CoreConstants.TICKS_PER_SECOND);
        assertEquals(0.10, CoreConstants.MIN_THERMAL_EFFICIENCY);
        assertEquals(600, CoreConstants.COOLING_TOWER_AIR_HU);
        assertEquals(1200, CoreConstants.COOLING_TOWER_COOLANT_HU);
        assertEquals(200, CoreConstants.COOLING_TOWER_COOLANT_BATCH_MB);
        assertEquals(160, CoreConstants.COOLING_TOWER_FE_PER_TICK);
    }

    @Test
    void bandwidthUnitsForHandlesKindsAndSaturatesOnOverflow() {
        assertEquals(0L, ResourceKind.bandwidthUnitsFor(ResourceKind.ITEM, 0L));
        assertEquals(0L, ResourceKind.bandwidthUnitsFor(ResourceKind.ITEM, -5L));
        assertEquals(250L, ResourceKind.bandwidthUnitsFor(ResourceKind.ITEM, 1L));
        assertEquals(16_000L, ResourceKind.bandwidthUnitsFor(ResourceKind.ITEM, 64L));

        long maxSafe = Long.MAX_VALUE / CoreConstants.ITEM_BANDWIDTH_UNITS;
        assertEquals(maxSafe * 250L, ResourceKind.bandwidthUnitsFor(ResourceKind.ITEM, maxSafe));
        assertEquals(Long.MAX_VALUE, ResourceKind.bandwidthUnitsFor(ResourceKind.ITEM, maxSafe + 1L));
        assertEquals(Long.MAX_VALUE, ResourceKind.bandwidthUnitsFor(ResourceKind.ITEM, Long.MAX_VALUE));

        assertEquals(0L, ResourceKind.bandwidthUnitsFor(ResourceKind.FLUID, 0L));
        assertEquals(1_000L, ResourceKind.bandwidthUnitsFor(ResourceKind.FLUID, 1_000L));
        assertEquals(Long.MAX_VALUE, ResourceKind.bandwidthUnitsFor(ResourceKind.FLUID, Long.MAX_VALUE));
        assertEquals(42L, ResourceKind.bandwidthUnitsFor(ResourceKind.CHEMICAL, 42L));
        assertEquals(99L, ResourceKind.bandwidthUnitsFor(ResourceKind.CUSTOM_START, 99L));
        assertEquals(123L, ResourceKind.bandwidthUnitsFor((byte) 255, 123L));
    }

    @Test
    void packAndUnpackAcrossKindsAndBoundaryLocalIds() {
        byte[] kinds = {
                ResourceKind.ITEM,
                ResourceKind.FLUID,
                ResourceKind.CHEMICAL,
                ResourceKind.CUSTOM_START,
                (byte) 128,
                (byte) 255
        };
        long[] localIds = {1L, 42L, 1_000_000L, ResourceKey.MAX_LOCAL_ID - 1L, ResourceKey.MAX_LOCAL_ID};

        for (byte kind : kinds) {
            for (long localId : localIds) {
                long packed = ResourceKey.pack(kind, localId);
                assertFalse(ResourceKey.isEmpty(packed));
                assertTrue(ResourceKey.isValid(packed));
                assertEquals(kind, ResourceKey.kindOf(packed));
                assertEquals(localId, ResourceKey.localIdOf(packed));
            }
        }

        assertTrue(ResourceKey.isEmpty(ResourceKey.EMPTY));
        assertFalse(ResourceKey.isValid(ResourceKey.EMPTY));
        assertEquals(0, ResourceKey.kindOf(ResourceKey.EMPTY));
        assertEquals(0L, ResourceKey.localIdOf(ResourceKey.EMPTY));
    }

    @Test
    void packRejectsInvalidKindOrLocalId() {
        assertThrows(IllegalArgumentException.class, () -> ResourceKey.pack((byte) 0, 1L));
        assertThrows(IllegalArgumentException.class, () -> ResourceKey.pack(ResourceKind.ITEM, 0L));
        assertThrows(IllegalArgumentException.class, () -> ResourceKey.pack(ResourceKind.ITEM, -1L));
        assertThrows(IllegalArgumentException.class, () -> ResourceKey.pack(ResourceKind.ITEM, ResourceKey.MAX_LOCAL_ID + 1L));
    }

    @Test
    void internerIsDeterministicAndSeparatesKinds() {
        ResourceKeyInterner interner = new ResourceKeyInterner();

        long iron1 = interner.intern(ResourceKind.ITEM, "minecraft:iron_ingot");
        long iron2 = interner.intern(ResourceKind.ITEM, "minecraft:iron_ingot");
        long ironFluid = interner.intern(ResourceKind.FLUID, "minecraft:iron_ingot");
        long swordHash = interner.intern(ResourceKind.ITEM, "minecraft:iron_sword#abc123");
        long chem = interner.intern(ResourceKind.CHEMICAL, "mekanism:hydrogen");
        long custom = interner.intern((byte) 200, "custom:widget");

        assertEquals(iron1, iron2);
        assertNotEquals(iron1, ironFluid);
        assertNotEquals(iron1, swordHash);
        assertEquals(ResourceKind.ITEM, ResourceKey.kindOf(iron1));
        assertEquals(ResourceKind.FLUID, ResourceKey.kindOf(ironFluid));
        assertEquals(ResourceKind.CHEMICAL, ResourceKey.kindOf(chem));
        assertEquals((byte) 200, ResourceKey.kindOf(custom));

        assertEquals(iron1, interner.getKey(ResourceKind.ITEM, "minecraft:iron_ingot"));
        assertEquals(ResourceKey.EMPTY, interner.getKey(ResourceKind.ITEM, "minecraft:nonexistent"));
        assertEquals("minecraft:iron_ingot", interner.getCanonicalId(iron1));
        assertEquals("minecraft:iron_ingot", interner.getCanonicalId(ironFluid));
        assertEquals("minecraft:iron_sword#abc123", interner.getCanonicalId(swordHash));
        assertNull(interner.getCanonicalId(ResourceKey.EMPTY));
        assertNull(interner.getCanonicalId(ResourceKey.pack(ResourceKind.ITEM, 999L)));
        assertEquals(5, interner.size());

        assertThrows(IllegalArgumentException.class, () -> interner.intern((byte) 0, "bad:kind"));
        assertThrows(IllegalArgumentException.class, () -> interner.intern(ResourceKind.ITEM, ""));
        assertThrows(IllegalArgumentException.class, () -> interner.intern(ResourceKind.ITEM, null));
    }

    @Test
    void internerRestoreReconstructsExactMappingAndAvoidsCollisions() {
        ResourceKeyInterner source = new ResourceKeyInterner();
        long itemA = source.intern(ResourceKind.ITEM, "minecraft:stone");
        long itemB = source.intern(ResourceKind.ITEM, "minecraft:iron_ingot");
        long fluidWater = source.intern(ResourceKind.FLUID, "minecraft:water");
        long sparseKey = ResourceKey.pack(ResourceKind.ITEM, ResourceKey.MAX_LOCAL_ID - 5L);
        source.restore(sparseKey, "mod:rare_sparse_item");

        Map<Long, String> snapshot = source.snapshot();
        assertEquals(4, snapshot.size());

        // Verify deterministic ordering: ascending unsigned kind, then ascending localId.
        List<Long> exportedKeys = new ArrayList<>(snapshot.keySet());
        assertEquals(List.of(itemA, itemB, sparseKey, fluidWater), exportedKeys);

        ResourceKeyInterner restored = new ResourceKeyInterner();
        snapshot.forEach(restored::restore);

        // Idempotent restore must succeed without changing size or throwing.
        restored.restore(itemA, "minecraft:stone");
        assertEquals(4, restored.size());

        assertEquals(itemA, restored.intern(ResourceKind.ITEM, "minecraft:stone"));
        assertEquals(itemB, restored.intern(ResourceKind.ITEM, "minecraft:iron_ingot"));
        assertEquals(fluidWater, restored.intern(ResourceKind.FLUID, "minecraft:water"));
        assertEquals(sparseKey, restored.getKey(ResourceKind.ITEM, "mod:rare_sparse_item"));
        assertEquals("mod:rare_sparse_item", restored.getCanonicalId(sparseKey));

        // Conflicting restores must throw.
        assertThrows(IllegalArgumentException.class, () -> restored.restore(itemA, "minecraft:dirt"));
        assertThrows(IllegalArgumentException.class, () -> restored.restore(
                ResourceKey.pack(ResourceKind.ITEM, 999L), "minecraft:stone"));
        assertThrows(IllegalArgumentException.class, () -> restored.restore(ResourceKey.EMPTY, "minecraft:air"));

        // Fresh interned keys after restore must not collide with restored keys.
        long newItem = restored.intern(ResourceKind.ITEM, "minecraft:diamond");
        assertFalse(snapshot.containsKey(newItem));
        assertEquals(5, restored.size());

        // Restoring near-contiguous localId triggers gap skipping during intern().
        ResourceKeyInterner gapped = new ResourceKeyInterner();
        long key2 = ResourceKey.pack(ResourceKind.ITEM, 2L);
        gapped.restore(key2, "mod:two");
        long keyNext = gapped.intern(ResourceKind.ITEM, "mod:next");
        assertNotEquals(key2, keyNext);
        assertEquals(2, gapped.size());
    }

    @Test
    void internerIsThreadSafe() throws Exception {
        ResourceKeyInterner interner = new ResourceKeyInterner();
        int threads = 8;
        int keysPerThread = 200;
        ConcurrentHashMap<String, Long> observed = new ConcurrentHashMap<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            List<Callable<Void>> tasks = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                tasks.add(() -> {
                    for (int i = 0; i < keysPerThread; i++) {
                        String id = "minecraft:item_" + i;
                        long key = interner.intern(ResourceKind.ITEM, id);
                        Long prev = observed.putIfAbsent(id, key);
                        if (prev != null) {
                            assertEquals(prev.longValue(), key);
                        }
                        assertEquals(id, interner.getCanonicalId(key));
                    }
                    return null;
                });
            }
            List<Future<Void>> futures = executor.invokeAll(tasks);
            for (Future<Void> future : futures) {
                future.get();
            }
        }

        assertEquals(keysPerThread, interner.size());
        Set<Long> uniqueKeys = Set.copyOf(observed.values());
        assertEquals(keysPerThread, uniqueKeys.size());
    }
}
