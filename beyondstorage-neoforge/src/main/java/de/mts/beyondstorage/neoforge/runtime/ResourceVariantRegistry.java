package de.mts.beyondstorage.neoforge.runtime;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKeyInterner;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe bridge mapping core {@code long} {@link ResourceKey}s 1:1 to lossless NeoForge
 * {@code 26.1.2} {@link ItemResource} / {@link FluidResource} variants (including full
 * {@link DataComponentPatch}es such as enchantments, custom names, durability, and mod components).
 *
 * <p>Canonical signatures:
 * <ul>
 *     <li>Unpatched resource: {@code namespace:path}</li>
 *     <li>Patched resource: {@code namespace:path|<canonical-sorted-json>}</li>
 * </ul>
 */
public final class ResourceVariantRegistry {
    private static final Gson COMPACT_GSON = new GsonBuilder().disableHtmlEscaping().create();

    private final ResourceKeyInterner interner;
    private final ConcurrentHashMap<Long, ItemResource> keyToItem = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<ItemResource, Long> itemToKey = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, FluidResource> keyToFluid = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<FluidResource, Long> fluidToKey = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Identifier> keyToRegistryId = new ConcurrentHashMap<>();

    public ResourceVariantRegistry(ResourceKeyInterner interner) {
        this.interner = interner;
    }

    public ResourceKeyInterner getInterner() {
        return this.interner;
    }

    /**
     * Produces a deterministic, compact JSON string with every {@link JsonObject}'s keys sorted
     * lexicographically while preserving {@link JsonArray} element ordering.
     */
    public static String canonicalizeJson(JsonElement element) {
        return COMPACT_GSON.toJson(sortJsonElement(element));
    }

    private static JsonElement sortJsonElement(JsonElement element) {
        if (element.isJsonObject()) {
            JsonObject src = element.getAsJsonObject();
            TreeMap<String, JsonElement> sorted = new TreeMap<>();
            for (Map.Entry<String, JsonElement> entry : src.entrySet()) {
                sorted.put(entry.getKey(), sortJsonElement(entry.getValue()));
            }
            JsonObject out = new JsonObject();
            for (Map.Entry<String, JsonElement> entry : sorted.entrySet()) {
                out.add(entry.getKey(), entry.getValue());
            }
            return out;
        }
        if (element.isJsonArray()) {
            JsonArray src = element.getAsJsonArray();
            JsonArray out = new JsonArray(src.size());
            for (JsonElement child : src) {
                out.add(sortJsonElement(child));
            }
            return out;
        }
        return element;
    }

    public long internItemStack(ItemStack stack, HolderLookup.Provider registries) {
        if (stack.isEmpty()) {
            return ResourceKey.EMPTY;
        }
        return internItemResource(ItemResource.of(stack), registries);
    }

    public long internItemResource(ItemResource res, HolderLookup.Provider registries) {
        if (res.isEmpty()) {
            return ResourceKey.EMPTY;
        }
        Long cached = this.itemToKey.get(res);
        if (cached != null) {
            return cached;
        }
        Identifier itemId = BuiltInRegistries.ITEM.getKey(res.getItem());
        String canonicalId = buildCanonicalId(itemId, res.getComponentsPatch(), registries);
        long key = this.interner.intern(ResourceKind.ITEM, canonicalId);
        this.keyToItem.put(key, res);
        this.itemToKey.put(res, key);
        this.keyToRegistryId.put(key, itemId);
        return key;
    }

    public long internPlainItem(Identifier itemId) {
        long key = this.interner.intern(ResourceKind.ITEM, itemId.toString());
        this.keyToRegistryId.put(key, itemId);
        try {
            if (BuiltInRegistries.ITEM.containsKey(itemId)) {
                Item item = BuiltInRegistries.ITEM.getValue(itemId);
                if (item != Items.AIR) {
                    ItemResource res = ItemResource.of(item);
                    this.keyToItem.putIfAbsent(key, res);
                    this.itemToKey.putIfAbsent(res, key);
                }
            }
        } catch (Throwable ignored) {
            // Safe in headless unit tests where BuiltInRegistries may not be initialized.
        }
        return key;
    }

    public @Nullable ItemResource getItemResource(long resourceKey) {
        if (resourceKey == ResourceKey.EMPTY || ResourceKey.kindOf(resourceKey) != ResourceKind.ITEM) {
            return null;
        }
        ItemResource cached = this.keyToItem.get(resourceKey);
        if (cached != null) {
            return cached;
        }
        String canonical = this.interner.getCanonicalId(resourceKey);
        if (canonical == null || canonical.indexOf('|') >= 0) {
            return null;
        }
        Identifier itemId = Identifier.tryParse(canonical);
        if (itemId == null) {
            return null;
        }
        try {
            if (BuiltInRegistries.ITEM.containsKey(itemId)) {
                Item item = BuiltInRegistries.ITEM.getValue(itemId);
                if (item != Items.AIR) {
                    ItemResource res = ItemResource.of(item);
                    this.keyToItem.put(resourceKey, res);
                    this.itemToKey.put(res, resourceKey);
                    this.keyToRegistryId.putIfAbsent(resourceKey, itemId);
                    return res;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public ItemStack createItemStack(long resourceKey, int count) {
        if (count <= 0 || resourceKey == ResourceKey.EMPTY || ResourceKey.kindOf(resourceKey) != ResourceKind.ITEM) {
            return ItemStack.EMPTY;
        }
        ItemResource res = getItemResource(resourceKey);
        return (res == null || res.isEmpty()) ? ItemStack.EMPTY : res.toStack(count);
    }

    public long internFluidStack(FluidStack stack, HolderLookup.Provider registries) {
        if (stack.isEmpty()) {
            return ResourceKey.EMPTY;
        }
        return internFluidResource(FluidResource.of(stack), registries);
    }

    public long internFluidResource(FluidResource res, HolderLookup.Provider registries) {
        if (res.isEmpty()) {
            return ResourceKey.EMPTY;
        }
        Long cached = this.fluidToKey.get(res);
        if (cached != null) {
            return cached;
        }
        Identifier fluidId = BuiltInRegistries.FLUID.getKey(res.getFluid());
        String canonicalId = buildCanonicalId(fluidId, res.getComponentsPatch(), registries);
        long key = this.interner.intern(ResourceKind.FLUID, canonicalId);
        this.keyToFluid.put(key, res);
        this.fluidToKey.put(res, key);
        this.keyToRegistryId.put(key, fluidId);
        return key;
    }

    public long internPlainFluid(Identifier fluidId) {
        long key = this.interner.intern(ResourceKind.FLUID, fluidId.toString());
        this.keyToRegistryId.put(key, fluidId);
        try {
            if (BuiltInRegistries.FLUID.containsKey(fluidId)) {
                Fluid fluid = BuiltInRegistries.FLUID.getValue(fluidId);
                if (fluid != Fluids.EMPTY) {
                    FluidResource res = FluidResource.of(fluid);
                    this.keyToFluid.putIfAbsent(key, res);
                    this.fluidToKey.putIfAbsent(res, key);
                }
            }
        } catch (Throwable ignored) {
        }
        return key;
    }

    public @Nullable FluidResource getFluidResource(long resourceKey) {
        if (resourceKey == ResourceKey.EMPTY || ResourceKey.kindOf(resourceKey) != ResourceKind.FLUID) {
            return null;
        }
        FluidResource cached = this.keyToFluid.get(resourceKey);
        if (cached != null) {
            return cached;
        }
        String canonical = this.interner.getCanonicalId(resourceKey);
        if (canonical == null || canonical.indexOf('|') >= 0) {
            return null;
        }
        Identifier fluidId = Identifier.tryParse(canonical);
        if (fluidId == null) {
            return null;
        }
        try {
            if (BuiltInRegistries.FLUID.containsKey(fluidId)) {
                Fluid fluid = BuiltInRegistries.FLUID.getValue(fluidId);
                if (fluid != Fluids.EMPTY) {
                    FluidResource res = FluidResource.of(fluid);
                    this.keyToFluid.put(resourceKey, res);
                    this.fluidToKey.put(res, resourceKey);
                    this.keyToRegistryId.putIfAbsent(resourceKey, fluidId);
                    return res;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public FluidStack createFluidStack(long resourceKey, int amountMb) {
        if (amountMb <= 0 || resourceKey == ResourceKey.EMPTY || ResourceKey.kindOf(resourceKey) != ResourceKind.FLUID) {
            return FluidStack.EMPTY;
        }
        FluidResource res = getFluidResource(resourceKey);
        return (res == null || res.isEmpty()) ? FluidStack.EMPTY : res.toStack(amountMb);
    }

    /**
     * Returns the base registry {@link Identifier} (without any component JSON suffix) for the
     * given core {@code resourceKey}, or {@code null} if unknown.
     */
    public @Nullable Identifier getRegistryId(long resourceKey) {
        if (resourceKey == ResourceKey.EMPTY) {
            return null;
        }
        Identifier cached = this.keyToRegistryId.get(resourceKey);
        if (cached != null) {
            return cached;
        }
        String canonical = this.interner.getCanonicalId(resourceKey);
        if (canonical == null || canonical.isEmpty()) {
            return null;
        }
        int sep = canonical.indexOf('|');
        String idPart = (sep >= 0) ? canonical.substring(0, sep) : canonical;
        Identifier parsed = Identifier.tryParse(idPart);
        if (parsed != null) {
            this.keyToRegistryId.put(resourceKey, parsed);
        }
        return parsed;
    }

    public void clear() {
        this.keyToItem.clear();
        this.itemToKey.clear();
        this.keyToFluid.clear();
        this.fluidToKey.clear();
        this.keyToRegistryId.clear();
    }

    /**
     * Reconstructs all variant caches deterministically from the restored {@link ResourceKeyInterner}.
     * Unknown items/fluids or invalid patches from removed mods are safely skipped without crashing.
     */
    public void restoreFromInterner(HolderLookup.@Nullable Provider registries) {
        clear();
        DynamicOps<JsonElement> ops = (registries != null)
                ? registries.createSerializationContext(JsonOps.INSTANCE)
                : JsonOps.INSTANCE;

        this.interner.exportAll((key, canonicalId) -> {
            if (canonicalId == null || canonicalId.isEmpty()) {
                return;
            }
            int sep = canonicalId.indexOf('|');
            String idPart = (sep >= 0) ? canonicalId.substring(0, sep) : canonicalId;
            String jsonPart = (sep >= 0) ? canonicalId.substring(sep + 1) : null;

            Identifier regId = Identifier.tryParse(idPart);
            if (regId == null) {
                return;
            }
            this.keyToRegistryId.put(key, regId);

            try {
                DataComponentPatch patch = DataComponentPatch.EMPTY;
                if (jsonPart != null && !jsonPart.isEmpty()) {
                    JsonElement jsonEl = JsonParser.parseString(jsonPart);
                    patch = DataComponentPatch.CODEC.parse(ops, jsonEl)
                            .resultOrPartial(err -> BeyondStorageMod.LOGGER.warn(
                                    "Partial decode for component patch on {}: {}", canonicalId, err))
                            .orElse(DataComponentPatch.EMPTY);
                }

                byte kind = ResourceKey.kindOf(key);
                if (kind == ResourceKind.ITEM && BuiltInRegistries.ITEM.containsKey(regId)) {
                    Item item = BuiltInRegistries.ITEM.getValue(regId);
                    if (item != Items.AIR) {
                        ItemResource res = ItemResource.of(item, patch);
                        this.keyToItem.put(key, res);
                        this.itemToKey.putIfAbsent(res, key);
                    }
                } else if (kind == ResourceKind.FLUID && BuiltInRegistries.FLUID.containsKey(regId)) {
                    Fluid fluid = BuiltInRegistries.FLUID.getValue(regId);
                    if (fluid != Fluids.EMPTY) {
                        FluidResource res = FluidResource.of(fluid, patch);
                        this.keyToFluid.put(key, res);
                        this.fluidToKey.putIfAbsent(res, key);
                    }
                }
            } catch (Throwable t) {
                BeyondStorageMod.LOGGER.warn(
                        "Failed to restore resource variant '{}' (key {}): {}",
                        canonicalId, key, t.getMessage()
                );
            }
        });
    }

    /**
     * Formats a canonical variant signature from a base registry {@link Identifier} and an optional
     * encoded {@link DataComponentPatch} JSON element.
     */
    public static String formatCanonicalId(Identifier baseId, @Nullable JsonElement encodedPatch) {
        if (encodedPatch == null) {
            return baseId.toString();
        }
        String sortedJson = canonicalizeJson(encodedPatch);
        if (sortedJson.isEmpty() || "{}".equals(sortedJson)) {
            return baseId.toString();
        }
        return baseId + "|" + sortedJson;
    }

    /**
     * Interns a resource variant directly from its base registry {@link Identifier} and optional
     * encoded component patch JSON (useful for deterministic headless tests and tooling).
     */
    public long internCanonical(byte kind, Identifier baseId, @Nullable JsonElement encodedPatch) {
        String canonicalId = formatCanonicalId(baseId, encodedPatch);
        long key = this.interner.intern(kind, canonicalId);
        this.keyToRegistryId.put(key, baseId);
        return key;
    }

    private static String buildCanonicalId(
            Identifier baseId,
            DataComponentPatch patch,
            HolderLookup.Provider registries
    ) {
        if (patch == null || patch.isEmpty()) {
            return baseId.toString();
        }
        DynamicOps<JsonElement> ops = registries.createSerializationContext(JsonOps.INSTANCE);
        JsonElement encoded = DataComponentPatch.CODEC.encodeStart(ops, patch)
                .resultOrPartial(err -> BeyondStorageMod.LOGGER.warn(
                        "Partial encode for component patch on {}: {}", baseId, err))
                .orElse(null);
        return formatCanonicalId(baseId, encoded);
    }
}
