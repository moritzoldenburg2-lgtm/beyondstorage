package de.mts.beyondstorage.neoforge.catalog;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * FML-free crafting recipe specification for a catalog SKU.
 * Every recipe must fit within a 3x3 crafting grid ({@code totalSlots() <= 9}).
 */
public record CatalogRecipeSpec(
        String outputItemId,
        int outputCount,
        List<IngredientEntry> ingredients
) {
    public CatalogRecipeSpec {
        Objects.requireNonNull(outputItemId, "outputItemId");
        if (outputItemId.isBlank()) {
            throw new IllegalArgumentException("outputItemId must not be blank");
        }
        if (outputCount < 1) {
            throw new IllegalArgumentException("outputCount must be >= 1 for " + outputItemId + ", got " + outputCount);
        }
        ingredients = List.copyOf(Objects.requireNonNull(ingredients, "ingredients"));
        int slots = 0;
        for (IngredientEntry entry : ingredients) {
            Objects.requireNonNull(entry, "ingredient entry");
            slots += entry.count();
        }
        if (slots > 9) {
            throw new IllegalArgumentException(
                    "Recipe for " + outputItemId + " requires " + slots + " slots (max 9 for a 3x3 grid)");
        }
    }

    public static CatalogRecipeSpec of(String outputItemId, int outputCount, IngredientEntry... entries) {
        Objects.requireNonNull(entries, "entries");
        return new CatalogRecipeSpec(outputItemId, outputCount, List.of(entries));
    }

    public int totalSlots() {
        int slots = 0;
        for (IngredientEntry entry : this.ingredients) {
            slots += entry.count();
        }
        return slots;
    }

    /**
     * Returns a deterministic sorted multiset key matching {@code DataGenAuditTest.normalizeIngredients}
     * semantics (for example {@code "beyondstorage:foo=2,tag:beyondstorage:cpus/tier_1=1"}).
     */
    public String canonicalMultisetKey() {
        Map<String, Integer> multiset = new TreeMap<>();
        for (IngredientEntry entry : this.ingredients) {
            String key = entry.canonicalKey();
            multiset.merge(key, entry.count(), Integer::sum);
        }
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (Map.Entry<String, Integer> e : multiset.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            sb.append(e.getKey()).append('=').append(e.getValue());
            first = false;
        }
        return sb.toString();
    }

    public record IngredientEntry(boolean isTag, String id, int count) {
        public IngredientEntry {
            Objects.requireNonNull(id, "id");
            if (id.isBlank()) {
                throw new IllegalArgumentException("ingredient id must not be blank");
            }
            if (count < 1) {
                throw new IllegalArgumentException("ingredient count must be >= 1 for " + id + ", got " + count);
            }
        }

        public static IngredientEntry item(String id, int count) {
            return new IngredientEntry(false, id, count);
        }

        public static IngredientEntry tag(String id, int count) {
            return new IngredientEntry(true, id, count);
        }

        public String canonicalKey() {
            return this.isTag ? ("tag:" + this.id) : this.id;
        }
    }
}
