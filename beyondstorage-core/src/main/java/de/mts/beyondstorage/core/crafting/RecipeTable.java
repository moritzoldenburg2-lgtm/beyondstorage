package de.mts.beyondstorage.core.crafting;

import de.mts.beyondstorage.core.research.ResearchManager;
import de.mts.beyondstorage.core.resource.ResourceKey;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Flat primitive-indexed recipe table with monotonic invalidation {@link #getVersion()} and
 * exact rational positive-resource-cycle auditing.
 */
public final class RecipeTable {
    private static final int INITIAL_CAPACITY = 32;
    private static final double LOAD_FACTOR = 0.65;
    private static final int[] EMPTY_INT_ARRAY = new int[0];

    private long version = 1L;

    // Open-addressing recipeId -> RecipeEntry (0 = empty sentinel).
    private int[] idSlots;
    private RecipeEntry[] entrySlots;
    private int idMask;
    private int idMaxFill;
    private int recipeCount;

    // Open-addressing outputKey -> int[] recipeIds (ResourceKey.EMPTY = empty sentinel).
    private long[] outKeys;
    private int[][] outRecipeIds;
    private int outMask;
    private int outMaxFill;
    private int outCount;

    // Cached result for no-arg hasPositiveResourceCycle().
    private long auditedVersion = -1L;
    private boolean cachedHasPositiveCycle;

    public RecipeTable() {
        this(INITIAL_CAPACITY);
    }

    public RecipeTable(int initialCapacity) {
        if (initialCapacity <= 0) {
            throw new IllegalArgumentException("initialCapacity must be > 0: " + initialCapacity);
        }
        int tableSize = tableSizeFor(Math.max(16, initialCapacity));
        this.idSlots = new int[tableSize];
        this.entrySlots = new RecipeEntry[tableSize];
        this.idMask = tableSize - 1;
        this.idMaxFill = calcMaxFill(tableSize);

        this.outKeys = new long[tableSize];
        this.outRecipeIds = new int[tableSize][];
        this.outMask = tableSize - 1;
        this.outMaxFill = calcMaxFill(tableSize);
    }

    public void register(RecipeEntry entry) {
        Objects.requireNonNull(entry, "entry");
        int recipeId = entry.getRecipeId();
        int existingSlot = findIdSlot(recipeId);
        RecipeEntry previous = null;
        if (existingSlot >= 0) {
            previous = this.entrySlots[existingSlot];
            if (previous.getOutputKey() != entry.getOutputKey()) {
                removeFromOutputIndex(previous.getOutputKey(), recipeId);
                addToOutputIndex(entry.getOutputKey(), recipeId);
            }
            this.entrySlots[existingSlot] = entry;
        } else {
            putIdEntry(recipeId, entry);
            addToOutputIndex(entry.getOutputKey(), recipeId);
        }
        reorderOutputRecipesForKey(entry.getOutputKey());
        if (isPureCompression(entry)) {
            reorderOutputRecipesForKey(entry.getInputKeyAt(0));
        }
        if (previous != null) {
            if (previous.getOutputKey() != entry.getOutputKey()) {
                reorderOutputRecipesForKey(previous.getOutputKey());
            }
            if (isPureCompression(previous)) {
                reorderOutputRecipesForKey(previous.getInputKeyAt(0));
            }
        }
        this.version++;
    }

    public boolean remove(int recipeId) {
        if (recipeId <= 0 || this.recipeCount == 0) {
            return false;
        }
        int slot = findIdSlot(recipeId);
        if (slot < 0) {
            return false;
        }
        RecipeEntry removed = this.entrySlots[slot];
        this.recipeCount--;
        removeIdAt(slot);
        removeFromOutputIndex(removed.getOutputKey(), recipeId);
        if (isPureCompression(removed)) {
            reorderOutputRecipesForKey(removed.getInputKeyAt(0));
        }
        this.version++;
        return true;
    }

    public void clear() {
        if (this.recipeCount == 0) {
            return;
        }
        Arrays.fill(this.idSlots, 0);
        Arrays.fill(this.entrySlots, null);
        this.recipeCount = 0;

        Arrays.fill(this.outKeys, ResourceKey.EMPTY);
        Arrays.fill(this.outRecipeIds, null);
        this.outCount = 0;

        this.version++;
    }

    public RecipeEntry getRecipeById(int recipeId) {
        if (recipeId <= 0 || this.recipeCount == 0) {
            return null;
        }
        int slot = findIdSlot(recipeId);
        return slot < 0 ? null : this.entrySlots[slot];
    }

    public RecipeEntry getPrimaryRecipeForOutput(long outputKey) {
        if (!ResourceKey.isValid(outputKey) || this.outCount == 0) {
            return null;
        }
        int slot = findOutSlot(outputKey);
        if (slot < 0) {
            return null;
        }
        int[] ids = this.outRecipeIds[slot];
        return (ids == null || ids.length == 0) ? null : getRecipeById(ids[0]);
    }

    public int[] getRecipesForOutput(long outputKey) {
        if (!ResourceKey.isValid(outputKey) || this.outCount == 0) {
            return EMPTY_INT_ARRAY;
        }
        int slot = findOutSlot(outputKey);
        if (slot < 0) {
            return EMPTY_INT_ARRAY;
        }
        int[] ids = this.outRecipeIds[slot];
        return (ids == null || ids.length == 0) ? EMPTY_INT_ARRAY : ids.clone();
    }

    public int getRecipeCountForOutput(long outputKey) {
        if (!ResourceKey.isValid(outputKey) || this.outCount == 0) {
            return 0;
        }
        int slot = findOutSlot(outputKey);
        if (slot < 0) {
            return 0;
        }
        int[] ids = this.outRecipeIds[slot];
        return ids == null ? 0 : ids.length;
    }

    public int getRecipeIdForOutputAt(long outputKey, int index) {
        if (!ResourceKey.isValid(outputKey) || this.outCount == 0) {
            throw new IndexOutOfBoundsException("No recipes for outputKey " + outputKey);
        }
        int slot = findOutSlot(outputKey);
        if (slot < 0) {
            throw new IndexOutOfBoundsException("No recipes for outputKey " + outputKey);
        }
        return this.outRecipeIds[slot][index];
    }

    @FunctionalInterface
    public interface RecipeVisitor {
        void visit(RecipeEntry entry);
    }

    public int size() {
        return this.recipeCount;
    }

    public int getRegisteredCount() {
        return this.recipeCount;
    }

    public void forEachRecipe(RecipeVisitor visitor) {
        Objects.requireNonNull(visitor, "visitor");
        if (this.recipeCount == 0) {
            return;
        }
        final RecipeEntry[] entries = this.entrySlots;
        for (int i = 0; i < entries.length; i++) {
            RecipeEntry entry = entries[i];
            if (entry != null) {
                visitor.visit(entry);
            }
        }
    }

    public int copyRecipeIds(int[] out) {
        if (out == null || out.length == 0 || this.recipeCount == 0) {
            return 0;
        }
        int written = 0;
        final int[] ids = this.idSlots;
        final int max = out.length;
        for (int i = 0; i < ids.length && written < max; i++) {
            int id = ids[i];
            if (id != 0) {
                out[written++] = id;
            }
        }
        return written;
    }

    public long getVersion() {
        return this.version;
    }

    /**
     * Exact audit checking whether pure virtual recipes form a closed cycle yielding a strictly
     * positive net amount of any {@link ResourceKey} without foreign inputs.
     *
     * <p>Reversible cycles such as {@code 9 Ingot <-> 1 Block} have exact ratio {@code 1/1} and
     * do <b>not</b> trigger a positive-cycle failure.
     */
    public boolean hasPositiveResourceCycle() {
        if (this.auditedVersion == this.version) {
            return this.cachedHasPositiveCycle;
        }
        boolean result = detectPositiveCycle(null);
        this.cachedHasPositiveCycle = result;
        this.auditedVersion = this.version;
        return result;
    }

    public boolean hasPositiveResourceCycle(ResearchManager research) {
        if (research == null) {
            return hasPositiveResourceCycle();
        }
        return detectPositiveCycle(research);
    }

    private boolean detectPositiveCycle(ResearchManager research) {
        if (this.recipeCount == 0) {
            return false;
        }

        List<ConsolidatedRecipe> candidates = new ArrayList<>(this.recipeCount);
        for (RecipeEntry entry : this.entrySlots) {
            if (entry == null) {
                continue;
            }
            boolean isVirtualCandidate = (research == null)
                    ? (entry.getKernelId() == 0 && entry.getExternalGateId() == 0L)
                    : ((entry.getKernelId() == 0 && entry.getExternalGateId() == 0L)
                            || (entry.getKernelId() > 0
                                    && research.isRecipeVirtualizableNow(entry.getKernelId(), entry.getRecipeId())));
            if (isVirtualCandidate) {
                candidates.add(ConsolidatedRecipe.from(entry));
            }
        }
        if (candidates.isEmpty()) {
            return false;
        }

        // Step 1: Iteratively prune recipes requiring any input that cannot be produced inside the core.
        boolean pruned;
        do {
            pruned = false;
            Set<Long> producible = new HashSet<>(candidates.size() * 2);
            for (ConsolidatedRecipe r : candidates) {
                producible.add(r.outputKey);
            }
            List<ConsolidatedRecipe> kept = new ArrayList<>(candidates.size());
            for (ConsolidatedRecipe r : candidates) {
                boolean allProducible = true;
                for (long inKey : r.inputKeys) {
                    if (!producible.contains(inKey)) {
                        allProducible = false;
                        break;
                    }
                }
                if (allProducible) {
                    kept.add(r);
                } else {
                    pruned = true;
                }
            }
            candidates = kept;
        } while (pruned && !candidates.isEmpty());

        if (candidates.isEmpty()) {
            return false;
        }

        // Immediate check: direct self-multiplying recipe (e.g., 1 A -> 2 A).
        for (ConsolidatedRecipe r : candidates) {
            if (r.inputKeys.length == 1
                    && r.inputKeys[0] == r.outputKey
                    && r.outputAmount.compareTo(r.inputAmounts[0]) > 0) {
                return true;
            }
        }

        // Step 2: Exact rational Bellman-Ford embodied-cost relaxation from every seed S in U.
        Set<Long> universe = new HashSet<>(candidates.size() * 2);
        for (ConsolidatedRecipe r : candidates) {
            universe.add(r.outputKey);
        }
        int numVertices = universe.size();

        Map<Long, Fraction> minCost = new HashMap<>(numVertices * 2);
        for (Long seed : universe) {
            minCost.clear();
            minCost.put(seed, Fraction.ONE);

            for (int pass = 0; pass < numVertices; pass++) {
                boolean updated = false;
                for (ConsolidatedRecipe r : candidates) {
                    Fraction totalInCost = Fraction.ZERO;
                    boolean reachable = true;
                    for (int i = 0; i < r.inputKeys.length; i++) {
                        Fraction unitInCost = minCost.get(r.inputKeys[i]);
                        if (unitInCost == null) {
                            reachable = false;
                            break;
                        }
                        totalInCost = totalInCost.add(unitInCost.multiply(r.inputAmounts[i]));
                    }
                    if (!reachable) {
                        continue;
                    }

                    Fraction unitOutCost = totalInCost.divide(r.outputAmount);
                    if (r.outputKey == seed && unitOutCost.compareTo(Fraction.ONE) < 0) {
                        return true;
                    }
                    Fraction existing = minCost.get(r.outputKey);
                    if (existing == null || unitOutCost.compareTo(existing) < 0) {
                        minCost.put(r.outputKey, unitOutCost);
                        updated = true;
                    }
                }
                if (!updated) {
                    break;
                }
                if (pass == numVertices - 1 && updated) {
                    return true;
                }
            }
        }
        return false;
    }

    private void putIdEntry(int recipeId, RecipeEntry entry) {
        if (this.recipeCount + 1 > this.idMaxFill) {
            rehashIds(this.idSlots.length << 1);
        }
        int slot = mixInt(recipeId) & this.idMask;
        while (this.idSlots[slot] != 0) {
            slot = (slot + 1) & this.idMask;
        }
        this.idSlots[slot] = recipeId;
        this.entrySlots[slot] = entry;
        this.recipeCount++;
    }

    private int findIdSlot(int recipeId) {
        final int[] slots = this.idSlots;
        final int m = this.idMask;
        int slot = mixInt(recipeId) & m;
        while (true) {
            int existing = slots[slot];
            if (existing == recipeId) {
                return slot;
            }
            if (existing == 0) {
                return -1;
            }
            slot = (slot + 1) & m;
        }
    }

    private void removeIdAt(int hole) {
        final int[] slots = this.idSlots;
        final RecipeEntry[] entries = this.entrySlots;
        final int m = this.idMask;
        int curr = (hole + 1) & m;
        while (true) {
            int cand = slots[curr];
            if (cand == 0) {
                slots[hole] = 0;
                entries[hole] = null;
                return;
            }
            int ideal = mixInt(cand) & m;
            if (((curr - ideal) & m) >= ((curr - hole) & m)) {
                slots[hole] = cand;
                entries[hole] = entries[curr];
                hole = curr;
            }
            curr = (curr + 1) & m;
        }
    }

    private void rehashIds(int newSize) {
        int[] oldIds = this.idSlots;
        RecipeEntry[] oldEntries = this.entrySlots;
        int[] newIds = new int[newSize];
        RecipeEntry[] newEntries = new RecipeEntry[newSize];
        int newMask = newSize - 1;
        for (int i = 0; i < oldIds.length; i++) {
            int id = oldIds[i];
            if (id != 0) {
                int slot = mixInt(id) & newMask;
                while (newIds[slot] != 0) {
                    slot = (slot + 1) & newMask;
                }
                newIds[slot] = id;
                newEntries[slot] = oldEntries[i];
            }
        }
        this.idSlots = newIds;
        this.entrySlots = newEntries;
        this.idMask = newMask;
        this.idMaxFill = calcMaxFill(newSize);
    }

    private void addToOutputIndex(long outputKey, int recipeId) {
        int slot = findOutSlot(outputKey);
        if (slot >= 0) {
            int[] old = this.outRecipeIds[slot];
            for (int id : old) {
                if (id == recipeId) {
                    return;
                }
            }
            int[] expanded = Arrays.copyOf(old, old.length + 1);
            expanded[old.length] = recipeId;
            this.outRecipeIds[slot] = expanded;
            return;
        }

        if (this.outCount + 1 > this.outMaxFill) {
            rehashOut(this.outKeys.length << 1);
        }
        slot = mixLong(outputKey) & this.outMask;
        while (this.outKeys[slot] != ResourceKey.EMPTY) {
            slot = (slot + 1) & this.outMask;
        }
        this.outKeys[slot] = outputKey;
        this.outRecipeIds[slot] = new int[]{recipeId};
        this.outCount++;
    }

    private void removeFromOutputIndex(long outputKey, int recipeId) {
        int slot = findOutSlot(outputKey);
        if (slot < 0) {
            return;
        }
        int[] ids = this.outRecipeIds[slot];
        int removeIdx = -1;
        for (int i = 0; i < ids.length; i++) {
            if (ids[i] == recipeId) {
                removeIdx = i;
                break;
            }
        }
        if (removeIdx < 0) {
            return;
        }
        if (ids.length == 1) {
            this.outCount--;
            removeOutAt(slot);
        } else {
            int[] shrunk = new int[ids.length - 1];
            System.arraycopy(ids, 0, shrunk, 0, removeIdx);
            System.arraycopy(ids, removeIdx + 1, shrunk, removeIdx, ids.length - removeIdx - 1);
            this.outRecipeIds[slot] = shrunk;
        }
    }

    private int findOutSlot(long outputKey) {
        final long[] keys = this.outKeys;
        final int m = this.outMask;
        int slot = mixLong(outputKey) & m;
        while (true) {
            long existing = keys[slot];
            if (existing == outputKey) {
                return slot;
            }
            if (existing == ResourceKey.EMPTY) {
                return -1;
            }
            slot = (slot + 1) & m;
        }
    }

    private void removeOutAt(int hole) {
        final long[] keys = this.outKeys;
        final int[][] values = this.outRecipeIds;
        final int m = this.outMask;
        int curr = (hole + 1) & m;
        while (true) {
            long cand = keys[curr];
            if (cand == ResourceKey.EMPTY) {
                keys[hole] = ResourceKey.EMPTY;
                values[hole] = EMPTY_INT_ARRAY;
                return;
            }
            int ideal = mixLong(cand) & m;
            if (((curr - ideal) & m) >= ((curr - hole) & m)) {
                keys[hole] = cand;
                values[hole] = values[curr];
                hole = curr;
            }
            curr = (curr + 1) & m;
        }
    }

    private void rehashOut(int newSize) {
        long[] oldKeys = this.outKeys;
        int[][] oldVals = this.outRecipeIds;
        long[] newKeys = new long[newSize];
        int[][] newVals = new int[newSize][];
        int newMask = newSize - 1;
        for (int i = 0; i < oldKeys.length; i++) {
            long key = oldKeys[i];
            if (key != ResourceKey.EMPTY) {
                int slot = mixLong(key) & newMask;
                while (newKeys[slot] != ResourceKey.EMPTY) {
                    slot = (slot + 1) & newMask;
                }
                newKeys[slot] = key;
                newVals[slot] = oldVals[i];
            }
        }
        this.outKeys = newKeys;
        this.outRecipeIds = newVals;
        this.outMask = newMask;
        this.outMaxFill = calcMaxFill(newSize);
    }

    private static int mixInt(int x) {
        int h = x * 0x9E3779B9;
        return h ^ (h >>> 16);
    }

    private static int mixLong(long key) {
        long h = key * 0x9E3779B97F4A7C15L;
        h ^= (h >>> 32);
        h ^= (h >>> 16);
        return (int) h;
    }

    private static int tableSizeFor(int requested) {
        int highest = Integer.highestOneBit(requested - 1);
        return Math.max(16, (highest == 0) ? 1 : (highest << 1));
    }

    private void reorderOutputRecipesForKey(long outputKey) {
        if (!ResourceKey.isValid(outputKey) || this.outCount == 0) {
            return;
        }
        int slot = findOutSlot(outputKey);
        if (slot >= 0) {
            reorderOutputRecipes(slot);
        }
    }

    private void reorderOutputRecipes(int outSlot) {
        int[] ids = this.outRecipeIds[outSlot];
        if (ids == null || ids.length <= 1) {
            return;
        }
        boolean seenDecomp = false;
        boolean needsReorder = false;
        for (int i = 0; i < ids.length; i++) {
            boolean decomp = isDecompressionWithInverse(getRecipeById(ids[i]));
            if (decomp) {
                seenDecomp = true;
            } else if (seenDecomp) {
                needsReorder = true;
                break;
            }
        }
        if (!needsReorder) {
            return;
        }
        int[] reordered = new int[ids.length];
        int front = 0;
        for (int i = 0; i < ids.length; i++) {
            if (!isDecompressionWithInverse(getRecipeById(ids[i]))) {
                reordered[front++] = ids[i];
            }
        }
        for (int i = 0; i < ids.length; i++) {
            if (isDecompressionWithInverse(getRecipeById(ids[i]))) {
                reordered[front++] = ids[i];
            }
        }
        this.outRecipeIds[outSlot] = reordered;
    }

    private boolean isDecompressionWithInverse(RecipeEntry entry) {
        return isPureDecompression(entry) && hasInverseCompressionRecipe(entry);
    }

    private static boolean isPureDecompression(RecipeEntry entry) {
        return entry != null
                && entry.getInputCount() == 1
                && entry.getInputAmountAt(0) == 1L
                && entry.getOutputAmount() > 1L;
    }

    private static boolean isPureCompression(RecipeEntry entry) {
        return entry != null
                && entry.getInputCount() == 1
                && entry.getInputAmountAt(0) > 1L
                && entry.getOutputAmount() == 1L;
    }

    private boolean hasInverseCompressionRecipe(RecipeEntry entry) {
        long compressedKey = entry.getInputKeyAt(0);
        long decompOutKey = entry.getOutputKey();
        long decompOutAmount = entry.getOutputAmount();
        int inverseSlot = findOutSlot(compressedKey);
        if (inverseSlot < 0) {
            return false;
        }
        int[] invIds = this.outRecipeIds[inverseSlot];
        if (invIds == null) {
            return false;
        }
        for (int i = 0; i < invIds.length; i++) {
            RecipeEntry inv = getRecipeById(invIds[i]);
            if (inv != null
                    && inv.getInputCount() == 1
                    && inv.getInputKeyAt(0) == decompOutKey
                    && inv.getInputAmountAt(0) == decompOutAmount
                    && inv.getOutputKey() == compressedKey
                    && inv.getOutputAmount() == 1L) {
                return true;
            }
        }
        return false;
    }

    private static int calcMaxFill(int tableSize) {
        return Math.max(1, (int) (tableSize * LOAD_FACTOR));
    }

    private static final class ConsolidatedRecipe {
        final long[] inputKeys;
        final BigInteger[] inputAmounts;
        final long outputKey;
        final BigInteger outputAmount;

        private ConsolidatedRecipe(long[] inputKeys, BigInteger[] inputAmounts, long outputKey, BigInteger outputAmount) {
            this.inputKeys = inputKeys;
            this.inputAmounts = inputAmounts;
            this.outputKey = outputKey;
            this.outputAmount = outputAmount;
        }

        static ConsolidatedRecipe from(RecipeEntry entry) {
            Map<Long, BigInteger> merged = new LinkedHashMap<>();
            long[] rawKeys = entry.rawInputKeys();
            long[] rawAmounts = entry.rawInputAmounts();
            for (int i = 0; i < rawKeys.length; i++) {
                long k = rawKeys[i];
                BigInteger amt = BigInteger.valueOf(rawAmounts[i]);
                merged.merge(k, amt, BigInteger::add);
            }
            long[] keys = new long[merged.size()];
            BigInteger[] amts = new BigInteger[merged.size()];
            int idx = 0;
            for (Map.Entry<Long, BigInteger> e : merged.entrySet()) {
                keys[idx] = e.getKey();
                amts[idx] = e.getValue();
                idx++;
            }
            return new ConsolidatedRecipe(keys, amts, entry.getOutputKey(), BigInteger.valueOf(entry.getOutputAmount()));
        }
    }

    private static final class Fraction implements Comparable<Fraction> {
        static final Fraction ZERO = new Fraction(BigInteger.ZERO, BigInteger.ONE);
        static final Fraction ONE = new Fraction(BigInteger.ONE, BigInteger.ONE);

        final BigInteger num;
        final BigInteger den;

        private Fraction(BigInteger num, BigInteger den) {
            if (num.signum() == 0) {
                this.num = BigInteger.ZERO;
                this.den = BigInteger.ONE;
            } else {
                BigInteger gcd = num.gcd(den);
                this.num = num.divide(gcd);
                this.den = den.divide(gcd);
            }
        }

        Fraction add(Fraction other) {
            if (this.num.signum() == 0) {
                return other;
            }
            if (other.num.signum() == 0) {
                return this;
            }
            BigInteger n = this.num.multiply(other.den).add(other.num.multiply(this.den));
            BigInteger d = this.den.multiply(other.den);
            return new Fraction(n, d);
        }

        Fraction multiply(BigInteger factor) {
            if (this.num.signum() == 0 || factor.signum() == 0) {
                return ZERO;
            }
            return new Fraction(this.num.multiply(factor), this.den);
        }

        Fraction divide(BigInteger divisor) {
            if (this.num.signum() == 0) {
                return ZERO;
            }
            return new Fraction(this.num, this.den.multiply(divisor));
        }

        @Override
        public int compareTo(Fraction other) {
            return this.num.multiply(other.den).compareTo(other.num.multiply(this.den));
        }
    }
}
