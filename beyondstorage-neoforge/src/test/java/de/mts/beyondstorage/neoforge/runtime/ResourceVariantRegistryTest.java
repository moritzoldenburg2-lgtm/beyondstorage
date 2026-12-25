package de.mts.beyondstorage.neoforge.runtime;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKeyInterner;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ResourceVariantRegistryTest {
    private static final Identifier DIAMOND_SWORD = Identifier.withDefaultNamespace("diamond_sword");

    @Test
    void canonicalSortedComponentJsonDeduplicatesReorderedKeysAndRoundTripsSavedData() {
        ResourceKeyInterner interner = new ResourceKeyInterner();
        ResourceVariantRegistry variants = new ResourceVariantRegistry(interner);

        JsonElement emptyPatch = JsonParser.parseString("{}");
        JsonElement patchA = JsonParser.parseString(
                "{\"minecraft:custom_name\":\"Excalibur\",\"minecraft:damage\":42,"
                        + "\"minecraft:enchantments\":{\"minecraft:sharpness\":5,\"minecraft:unbreaking\":3}}"
        );
        JsonElement patchB = JsonParser.parseString(
                "{\"minecraft:enchantments\":{\"minecraft:unbreaking\":3,\"minecraft:sharpness\":5},"
                        + "\"minecraft:damage\":42,\"minecraft:custom_name\":\"Excalibur\"}"
        );
        JsonElement patchDifferentDamage = JsonParser.parseString(
                "{\"minecraft:custom_name\":\"Excalibur\",\"minecraft:damage\":43,"
                        + "\"minecraft:enchantments\":{\"minecraft:sharpness\":5,\"minecraft:unbreaking\":3}}"
        );

        long plainKey = variants.internPlainItem(DIAMOND_SWORD);
        long emptyPatchKey = variants.internCanonical(ResourceKind.ITEM, DIAMOND_SWORD, emptyPatch);
        long excaliburKeyA = variants.internCanonical(ResourceKind.ITEM, DIAMOND_SWORD, patchA);
        long excaliburKeyB = variants.internCanonical(ResourceKind.ITEM, DIAMOND_SWORD, patchB);
        long differentDamageKey = variants.internCanonical(ResourceKind.ITEM, DIAMOND_SWORD, patchDifferentDamage);

        assertNotEquals(ResourceKey.EMPTY, plainKey);
        assertEquals(plainKey, emptyPatchKey, "Empty component patch must normalize to plain item key");
        assertNotEquals(plainKey, excaliburKeyA, "Plain and patched sword must have distinct ResourceKeys");
        assertEquals(excaliburKeyA, excaliburKeyB, "Identical patches with reordered keys must share one canonical key");
        assertNotEquals(excaliburKeyA, differentDamageKey, "Different durability damage must produce a distinct key");

        assertEquals(DIAMOND_SWORD, variants.getRegistryId(plainKey));
        assertEquals(DIAMOND_SWORD, variants.getRegistryId(excaliburKeyA));

        StoragePartition part = new StoragePartition(1L, ResourceKind.ITEM, 64_000L, 1, 2);
        StoragePool pool = new StoragePool();
        pool.mount(part);
        assertEquals(1L, pool.insert(excaliburKeyA, 1L, false));
        assertEquals(3L, pool.insert(plainKey, 3L, false));

        BeyondStorageSavedData saved = new BeyondStorageSavedData(
                2L, 2L, 2L, 2L, 1L, 1L,
                BeyondStorageSavedData.exportInterner(interner),
                BeyondStorageSavedData.exportPartitions(Map.of(1L, part)),
                List.of(), List.of(), List.of(), List.of(), List.of()
        );

        // JsonOps round-trip
        JsonElement jsonEncoded = BeyondStorageSavedData.CODEC.encodeStart(JsonOps.INSTANCE, saved).getOrThrow();
        BeyondStorageSavedData fromJson = BeyondStorageSavedData.CODEC.parse(JsonOps.INSTANCE, jsonEncoded).getOrThrow();
        assertRestoredMatches(fromJson, interner, excaliburKeyA, plainKey);

        // NbtOps round-trip
        Tag nbtEncoded = BeyondStorageSavedData.CODEC.encodeStart(NbtOps.INSTANCE, saved).getOrThrow();
        BeyondStorageSavedData fromNbt = BeyondStorageSavedData.CODEC.parse(NbtOps.INSTANCE, nbtEncoded).getOrThrow();
        assertRestoredMatches(fromNbt, interner, excaliburKeyA, plainKey);
    }

    private static void assertRestoredMatches(
            BeyondStorageSavedData decoded,
            ResourceKeyInterner originalInterner,
            long excaliburKey,
            long plainKey
    ) {
        ResourceKeyInterner restoredInterner = new ResourceKeyInterner();
        ResourceVariantRegistry restoredVariants = new ResourceVariantRegistry(restoredInterner);
        decoded.restoreInternerAndVariants(restoredInterner, restoredVariants, null);
        StoragePartition restoredPart = decoded.restorePartitions().get(1L);

        assertEquals(originalInterner.getCanonicalId(excaliburKey), restoredInterner.getCanonicalId(excaliburKey));
        assertEquals(DIAMOND_SWORD, restoredVariants.getRegistryId(excaliburKey));
        assertEquals(DIAMOND_SWORD, restoredVariants.getRegistryId(plainKey));
        assertEquals(1L, restoredPart.getAmount(excaliburKey));
        assertEquals(3L, restoredPart.getAmount(plainKey));
    }

    @Test
    void unknownModAndMalformedCanonicalIdsDoNotCrashRestore() {
        ResourceKeyInterner interner = new ResourceKeyInterner();
        long missingKey = interner.intern(ResourceKind.ITEM, "removedmod:missing_blade|{\"minecraft:damage\":5}");
        long malformedKey = interner.intern(ResourceKind.ITEM, "removedmod:broken|{bad_json");
        ResourceVariantRegistry variants = new ResourceVariantRegistry(interner);

        assertDoesNotThrow(() -> variants.restoreFromInterner(null));
        assertNull(variants.getItemResource(missingKey));
        assertNull(variants.getItemResource(malformedKey));
        assertEquals(Identifier.fromNamespaceAndPath("removedmod", "missing_blade"), variants.getRegistryId(missingKey));
        assertEquals(Identifier.fromNamespaceAndPath("removedmod", "broken"), variants.getRegistryId(malformedKey));
    }
}
