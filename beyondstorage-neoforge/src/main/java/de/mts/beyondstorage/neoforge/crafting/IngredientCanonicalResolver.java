package de.mts.beyondstorage.neoforge.crafting;

import de.mts.beyondstorage.core.resource.ResourceKey;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Deterministic canonical resolver for Minecraft {@code 26.1.2} {@link Ingredient}s and
 * duplicate-key input array merging.
 *
 * <p>Preference order: {@code minecraft:*} &rarr; {@code beyondstorage:*} &rarr; lexicographically
 * smallest {@link Identifier#toString()}.
 */
public final class IngredientCanonicalResolver {
    public static final int MAX_ALTERNATIVES_PER_INPUT = 32;
    private static final long[] EMPTY_LONGS = new long[0];

    public static final Comparator<Identifier> CANONICAL_ORDER = Comparator
            .comparingInt(IngredientCanonicalResolver::namespaceRank)
            .thenComparing(Identifier::toString);

    /**
     * Deduplicated, merged parallel primitive arrays ready for {@code RecipeEntry}.
     */
    public record MergedInputs(long[] keys, long[] amounts) {
        public static final MergedInputs EMPTY = new MergedInputs(EMPTY_LONGS, EMPTY_LONGS);

        public boolean isEmpty() {
            return this.keys.length == 0;
        }

        public int size() {
            return this.keys.length;
        }
    }

    /**
     * Merged primary input arrays together with optional flat tag-alternative arrays
     * ({@code altOffsets == null && altKeys == null} when every input has only 1 option).
     */
    public record MergedInputsWithAlternatives(
            long[] keys,
            long[] amounts,
            int @Nullable [] altOffsets,
            long @Nullable [] altKeys
    ) {
        public static final MergedInputsWithAlternatives EMPTY =
                new MergedInputsWithAlternatives(EMPTY_LONGS, EMPTY_LONGS, null, null);

        public boolean isEmpty() {
            return this.keys.length == 0;
        }

        public int size() {
            return this.keys.length;
        }

        public boolean hasAlternatives() {
            return this.altOffsets != null && this.altKeys != null;
        }
    }

    private IngredientCanonicalResolver() {
    }

    public static int namespaceRank(Identifier id) {
        String ns = id.getNamespace();
        if ("minecraft".equals(ns)) {
            return 0;
        }
        if ("beyondstorage".equals(ns)) {
            return 1;
        }
        return 2;
    }

    /**
     * Pure FML-free canonical selection over candidate {@link Identifier}s.
     */
    public static Optional<Identifier> resolveCanonicalId(Collection<Identifier> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return Optional.empty();
        }
        Identifier best = null;
        for (Identifier candidate : candidates) {
            if (candidate == null) {
                continue;
            }
            if (best == null || CANONICAL_ORDER.compare(candidate, best) < 0) {
                best = candidate;
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * Pure FML-free deduplication, canonical sorting ({@code minecraft:*} &rarr; {@code beyondstorage:*}
     * &rarr; alphabetical {@code namespace:path}), and {@value #MAX_ALTERNATIVES_PER_INPUT}-cap over
     * candidate {@link Identifier}s.
     */
    public static List<Identifier> resolveAlternativeIds(Collection<Identifier> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        Set<Identifier> unique = new LinkedHashSet<>(candidates.size() * 2);
        for (Identifier id : candidates) {
            if (id != null) {
                unique.add(id);
            }
        }
        if (unique.isEmpty()) {
            return List.of();
        }
        List<Identifier> sorted = new ArrayList<>(unique);
        sorted.sort(CANONICAL_ORDER);
        if (sorted.size() > MAX_ALTERNATIVES_PER_INPUT) {
            return List.copyOf(sorted.subList(0, MAX_ALTERNATIVES_PER_INPUT));
        }
        return List.copyOf(sorted);
    }

    /**
     * Resolves all valid matching non-air {@link Item}s from a live MC {@code 26.1.2}
     * {@link Ingredient}, deduplicated, sorted in {@link #CANONICAL_ORDER}, and capped at
     * {@value #MAX_ALTERNATIVES_PER_INPUT}.
     */
    public static List<Item> resolveAlternativeItems(Ingredient ingredient) {
        if (ingredient == null || ingredient.isEmpty()) {
            return List.of();
        }
        Map<Identifier, Item> byId = new LinkedHashMap<>();
        try (java.util.stream.Stream<Holder<Item>> stream = ingredient.items()) {
            java.util.Iterator<Holder<Item>> it = stream.iterator();
            while (it.hasNext()) {
                Holder<Item> holder = it.next();
                if (holder == null) {
                    continue;
                }
                Item item = holder.value();
                if (item == null || item == Items.AIR) {
                    continue;
                }
                Identifier itemId = BuiltInRegistries.ITEM.getKey(item);
                if (itemId != null) {
                    byId.putIfAbsent(itemId, item);
                }
            }
        }
        if (byId.isEmpty()) {
            return List.of();
        }
        List<Identifier> sortedIds = resolveAlternativeIds(byId.keySet());
        List<Item> items = new ArrayList<>(sortedIds.size());
        for (Identifier id : sortedIds) {
            Item item = byId.get(id);
            if (item != null) {
                items.add(item);
            }
        }
        return List.copyOf(items);
    }

    /**
     * Resolves all valid matching registry {@link Identifier}s for an {@link Ingredient},
     * deduplicated, sorted in {@link #CANONICAL_ORDER}, and capped at {@value #MAX_ALTERNATIVES_PER_INPUT}.
     */
    public static List<Identifier> resolveAlternativeIdentifiers(Ingredient ingredient) {
        if (ingredient == null || ingredient.isEmpty()) {
            return List.of();
        }
        List<Identifier> candidates = new ArrayList<>();
        try (java.util.stream.Stream<Holder<Item>> stream = ingredient.items()) {
            java.util.Iterator<Holder<Item>> it = stream.iterator();
            while (it.hasNext()) {
                Holder<Item> holder = it.next();
                if (holder == null) {
                    continue;
                }
                Item item = holder.value();
                if (item == null || item == Items.AIR) {
                    continue;
                }
                Identifier itemId = BuiltInRegistries.ITEM.getKey(item);
                if (itemId != null) {
                    candidates.add(itemId);
                }
            }
        }
        return resolveAlternativeIds(candidates);
    }

    /**
     * Resolves the canonical non-air {@link Item} from a live MC {@code 26.1.2} {@link Ingredient}.
     */
    public static Optional<Item> resolveCanonicalItem(Ingredient ingredient) {
        if (ingredient == null || ingredient.isEmpty()) {
            return Optional.empty();
        }
        Item bestItem = null;
        Identifier bestId = null;
        try (java.util.stream.Stream<Holder<Item>> stream = ingredient.items()) {
            java.util.Iterator<Holder<Item>> it = stream.iterator();
            while (it.hasNext()) {
                Holder<Item> holder = it.next();
                if (holder == null) {
                    continue;
                }
                Item item = holder.value();
                if (item == null || item == Items.AIR) {
                    continue;
                }
                Identifier itemId = BuiltInRegistries.ITEM.getKey(item);
                if (itemId == null) {
                    continue;
                }
                if (bestId == null || CANONICAL_ORDER.compare(itemId, bestId) < 0) {
                    bestId = itemId;
                    bestItem = item;
                }
            }
        }
        return Optional.ofNullable(bestItem);
    }

    /**
     * Resolves the canonical registry {@link Identifier} for an {@link Ingredient}.
     */
    public static Optional<Identifier> resolveCanonicalIdentifier(Ingredient ingredient) {
        return resolveCanonicalItem(ingredient).map(BuiltInRegistries.ITEM::getKey);
    }

    /**
     * Resolves a canonical {@link ItemStack} of count {@code 1}.
     */
    public static Optional<ItemStack> resolveCanonicalStack(Ingredient ingredient) {
        return resolveCanonicalStack(ingredient, 1);
    }

    /**
     * Resolves a canonical {@link ItemStack} with the requested count.
     */
    public static Optional<ItemStack> resolveCanonicalStack(Ingredient ingredient, int count) {
        if (count <= 0) {
            return Optional.empty();
        }
        return resolveCanonicalItem(ingredient)
                .map(item -> new ItemStack(item, count))
                .filter(stack -> !stack.isEmpty());
    }

    /**
     * Adds {@code amount} of {@code resourceKey} into {@code target} using saturating addition.
     */
    public static void addMergedInput(Map<Long, Long> target, long resourceKey, long amount) {
        if (!ResourceKey.isValid(resourceKey) || amount <= 0L) {
            return;
        }
        target.merge(resourceKey, amount, IngredientCanonicalResolver::saturatingAdd);
    }

    /**
     * Adds {@code amount} of {@code primaryKey} (plus any valid alternative keys, capped at
     * {@value #MAX_ALTERNATIVES_PER_INPUT}) into {@code targetAmounts} and {@code targetAlts}.
     */
    public static void addMergedInputWithAlternatives(
            Map<Long, Long> targetAmounts,
            Map<Long, List<Long>> targetAlts,
            long[] orderedAltKeys,
            long amount
    ) {
        if (orderedAltKeys == null || orderedAltKeys.length == 0 || amount <= 0L) {
            return;
        }
        List<Long> validAlts = new ArrayList<>(Math.min(MAX_ALTERNATIVES_PER_INPUT, orderedAltKeys.length));
        Set<Long> seen = new LinkedHashSet<>(orderedAltKeys.length * 2);
        for (long key : orderedAltKeys) {
            if (ResourceKey.isValid(key) && seen.add(key)) {
                validAlts.add(key);
                if (validAlts.size() >= MAX_ALTERNATIVES_PER_INPUT) {
                    break;
                }
            }
        }
        if (validAlts.isEmpty()) {
            return;
        }
        long primaryKey = validAlts.getFirst();
        targetAmounts.merge(primaryKey, amount, IngredientCanonicalResolver::saturatingAdd);
        List<Long> existing = targetAlts.get(primaryKey);
        if (existing == null) {
            targetAlts.put(primaryKey, validAlts);
        } else if (validAlts.size() > 1) {
            // Intersect or preserve narrower constraint when two slots share the same primary key:
            // keep only alternatives accepted by BOTH merged slots so we never allow an invalid item!
            List<Long> intersected = new ArrayList<>(Math.min(existing.size(), validAlts.size()));
            Set<Long> rhs = new LinkedHashSet<>(validAlts);
            for (long k : existing) {
                if (rhs.contains(k)) {
                    intersected.add(k);
                }
            }
            if (intersected.isEmpty()) {
                intersected.add(primaryKey);
            }
            targetAlts.put(primaryKey, intersected);
        }
    }

    /**
     * Converts merged {@code primaryKey -> amount} and {@code primaryKey -> altKeys} maps into
     * compact primitive arrays, leaving {@code altOffsets} and {@code altKeys} {@code null} when
     * no input has more than 1 alternative.
     */
    public static MergedInputsWithAlternatives toMergedInputsWithAlternatives(
            Map<Long, Long> mergedAmounts,
            @Nullable Map<Long, List<Long>> mergedAlts
    ) {
        MergedInputs base = toMergedInputs(mergedAmounts);
        if (base.isEmpty()) {
            return MergedInputsWithAlternatives.EMPTY;
        }
        long[] keys = base.keys();
        long[] amounts = base.amounts();
        if (mergedAlts == null || mergedAlts.isEmpty()) {
            return new MergedInputsWithAlternatives(keys, amounts, null, null);
        }

        boolean anyMultiAlt = false;
        int totalAltLen = 0;
        List<List<Long>> perSlotAlts = new ArrayList<>(keys.length);
        for (long primaryKey : keys) {
            List<Long> alts = mergedAlts.get(primaryKey);
            List<Long> clean = new ArrayList<>();
            clean.add(primaryKey);
            if (alts != null) {
                for (Long alt : alts) {
                    if (alt != null && alt != primaryKey && ResourceKey.isValid(alt) && !clean.contains(alt)) {
                        clean.add(alt);
                        if (clean.size() >= MAX_ALTERNATIVES_PER_INPUT) {
                            break;
                        }
                    }
                }
            }
            if (clean.size() > 1) {
                anyMultiAlt = true;
            }
            totalAltLen += clean.size();
            perSlotAlts.add(clean);
        }

        if (!anyMultiAlt) {
            return new MergedInputsWithAlternatives(keys, amounts, null, null);
        }

        int[] offsets = new int[keys.length + 1];
        long[] flatAltKeys = new long[totalAltLen];
        int cursor = 0;
        for (int i = 0; i < keys.length; i++) {
            offsets[i] = cursor;
            for (long altKey : perSlotAlts.get(i)) {
                flatAltKeys[cursor++] = altKey;
            }
        }
        offsets[keys.length] = cursor;
        return new MergedInputsWithAlternatives(keys, amounts, offsets, flatAltKeys);
    }

    /**
     * Merges duplicate resource keys from parallel primitive arrays into compact arrays.
     */
    public static MergedInputs mergeInputs(long[] rawKeys, long[] rawAmounts) {
        if (rawKeys == null || rawAmounts == null || rawKeys.length == 0) {
            return MergedInputs.EMPTY;
        }
        int len = Math.min(rawKeys.length, rawAmounts.length);
        Map<Long, Long> merged = new LinkedHashMap<>(len * 2);
        for (int i = 0; i < len; i++) {
            addMergedInput(merged, rawKeys[i], rawAmounts[i]);
        }
        return toMergedInputs(merged);
    }

    /**
     * Merges duplicate resource keys from parallel boxed lists into compact arrays.
     */
    public static MergedInputs mergeInputs(List<Long> rawKeys, List<Long> rawAmounts) {
        if (rawKeys == null || rawAmounts == null || rawKeys.isEmpty()) {
            return MergedInputs.EMPTY;
        }
        int len = Math.min(rawKeys.size(), rawAmounts.size());
        Map<Long, Long> merged = new LinkedHashMap<>(len * 2);
        for (int i = 0; i < len; i++) {
            Long key = rawKeys.get(i);
            Long amt = rawAmounts.get(i);
            if (key != null && amt != null) {
                addMergedInput(merged, key, amt);
            }
        }
        return toMergedInputs(merged);
    }

    /**
     * Converts a merged {@code resourceKey -> amount} map into parallel primitive arrays.
     */
    public static MergedInputs toMergedInputs(Map<Long, Long> merged) {
        if (merged == null || merged.isEmpty()) {
            return MergedInputs.EMPTY;
        }
        List<Long> validKeys = new ArrayList<>(merged.size());
        List<Long> validAmounts = new ArrayList<>(merged.size());
        for (Map.Entry<Long, Long> entry : merged.entrySet()) {
            Long k = entry.getKey();
            Long v = entry.getValue();
            if (k != null && v != null && ResourceKey.isValid(k) && v > 0L) {
                validKeys.add(k);
                validAmounts.add(v);
            }
        }
        if (validKeys.isEmpty()) {
            return MergedInputs.EMPTY;
        }
        long[] keys = new long[validKeys.size()];
        long[] amounts = new long[validAmounts.size()];
        for (int i = 0; i < validKeys.size(); i++) {
            keys[i] = validKeys.get(i);
            amounts[i] = validAmounts.get(i);
        }
        return new MergedInputs(keys, amounts);
    }

    /**
     * Deduplicates valid catalyst {@link ResourceKey}s preserving encounter order.
     */
    public static long[] uniqueValidKeys(Collection<Long> keys) {
        if (keys == null || keys.isEmpty()) {
            return EMPTY_LONGS;
        }
        Set<Long> unique = new LinkedHashSet<>(keys.size() * 2);
        for (Long key : keys) {
            if (key != null && ResourceKey.isValid(key)) {
                unique.add(key);
            }
        }
        if (unique.isEmpty()) {
            return EMPTY_LONGS;
        }
        long[] out = new long[unique.size()];
        int i = 0;
        for (Long key : unique) {
            out[i++] = key;
        }
        return out;
    }

    public static long saturatingAdd(long a, long b) {
        long sum = a + b;
        return (sum < 0L) ? Long.MAX_VALUE : sum;
    }
}
