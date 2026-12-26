package de.mts.beyondstorage.core.storage.hsm;

import de.mts.beyondstorage.core.resource.ResourceKey;

import java.util.Arrays;

/**
 * Zero-allocation unsigned 16-bit ({@code 0..65535}) heat tracker backed by a primitive
 * {@code short[]} array synchronized with an open-addressing {@code long -> int} key index table.
 *
 * <p>Reads, writes, and budgeted exponential bit-shift decay slices perform zero heap allocations
 * in steady state.
 */
public final class PrimitiveHeatTracker {
    public static final int MAX_HEAT = 0xFFFF;
    public static final int DEFAULT_INITIAL_CAPACITY = 256;
    private static final int MIN_CAPACITY = 16;
    private static final int MAX_CAPACITY = 1 << 20;

    private short[] heatByKeyIndex;
    private long[] trackedKeys;
    private int[] hashSlotToIndexPlusOne;
    private long[] hashSlotKeys;
    private int hashMask;
    private int maxFill;
    private int activeKeyCount;
    private int decayCursor;

    public PrimitiveHeatTracker() {
        this(DEFAULT_INITIAL_CAPACITY);
    }

    public PrimitiveHeatTracker(int initialCapacity) {
        if (initialCapacity <= 0) {
            throw new IllegalArgumentException("initialCapacity must be > 0: " + initialCapacity);
        }
        int cap = tableSizeFor(Math.max(MIN_CAPACITY, initialCapacity));
        this.heatByKeyIndex = new short[cap];
        this.trackedKeys = new long[cap];
        int hashCap = cap << 1;
        this.hashSlotKeys = new long[hashCap];
        this.hashSlotToIndexPlusOne = new int[hashCap];
        this.hashMask = hashCap - 1;
        this.maxFill = cap;
    }

    /**
     * Saturating unsigned read heat update directly by dense key index. Zero allocations.
     */
    public void recordRead(int keyIdx, int weight) {
        if (keyIdx < 0 || keyIdx >= this.heatByKeyIndex.length || weight <= 0) {
            return;
        }
        int current = this.heatByKeyIndex[keyIdx] & MAX_HEAT;
        int next = current + weight;
        this.heatByKeyIndex[keyIdx] = (short) ((next > MAX_HEAT || next < 0) ? MAX_HEAT : next);
    }

    /**
     * Saturating unsigned write heat update directly by dense key index. Zero allocations.
     */
    public void recordWrite(int keyIdx, int weight) {
        if (keyIdx < 0 || keyIdx >= this.heatByKeyIndex.length || weight <= 0) {
            return;
        }
        int current = this.heatByKeyIndex[keyIdx] & MAX_HEAT;
        int next = current + weight;
        this.heatByKeyIndex[keyIdx] = (short) ((next > MAX_HEAT || next < 0) ? MAX_HEAT : next);
    }

    /**
     * Returns unsigned heat score {@code [0, 65535]} for {@code keyIdx}. Zero allocations.
     */
    public int getHeat(int keyIdx) {
        if (keyIdx < 0 || keyIdx >= this.heatByKeyIndex.length) {
            return 0;
        }
        return this.heatByKeyIndex[keyIdx] & MAX_HEAT;
    }

    /**
     * Looks up the dense key index for a packed {@link ResourceKey}, or {@code -1} if untracked.
     * Zero allocations.
     */
    public int findKeyIndex(long resourceKey) {
        if (resourceKey == ResourceKey.EMPTY || this.activeKeyCount == 0) {
            return -1;
        }
        final long[] slots = this.hashSlotKeys;
        final int[] idxPlusOne = this.hashSlotToIndexPlusOne;
        final int mask = this.hashMask;
        int slot = mixSlot(resourceKey, mask);
        while (true) {
            int entry = idxPlusOne[slot];
            if (entry == 0) {
                return -1;
            }
            if (slots[slot] == resourceKey) {
                return entry - 1;
            }
            slot = (slot + 1) & mask;
        }
    }

    /**
     * Resolves an existing dense key index or allocates the next slot without heap allocation
     * in steady state.
     */
    public int resolveOrRegisterKeyIndex(long resourceKey) {
        if (resourceKey == ResourceKey.EMPTY) {
            return -1;
        }
        int existing = findKeyIndex(resourceKey);
        if (existing >= 0) {
            return existing;
        }
        if (this.activeKeyCount >= this.maxFill) {
            if (this.heatByKeyIndex.length >= MAX_CAPACITY) {
                // Bounded eviction reuse: overwrite coldest slot instead of unbounded growth.
                int victim = findColdestIndex();
                replaceKeyAtIndex(victim, resourceKey);
                this.heatByKeyIndex[victim] = 0;
                return victim;
            }
            grow();
        }
        int idx = this.activeKeyCount++;
        this.trackedKeys[idx] = resourceKey;
        this.heatByKeyIndex[idx] = 0;
        putHash(resourceKey, idx);
        return idx;
    }

    public void recordReadKey(long resourceKey, int weight) {
        int idx = resolveOrRegisterKeyIndex(resourceKey);
        if (idx >= 0) {
            recordRead(idx, weight);
        }
    }

    public void recordWriteKey(long resourceKey, int weight) {
        int idx = resolveOrRegisterKeyIndex(resourceKey);
        if (idx >= 0) {
            recordWrite(idx, weight);
        }
    }

    public int getHeatForKey(long resourceKey) {
        int idx = findKeyIndex(resourceKey);
        return idx < 0 ? 0 : (this.heatByKeyIndex[idx] & MAX_HEAT);
    }

    public void setHeatForKey(long resourceKey, int heat) {
        int idx = resolveOrRegisterKeyIndex(resourceKey);
        if (idx >= 0) {
            this.heatByKeyIndex[idx] = (short) Math.clamp(heat, 0, MAX_HEAT);
        }
    }

    /**
     * Performs a budgeted exponential bit-shift decay sweep ({@code >>> 1}) over at most
     * {@code keyBudget} entries starting at {@link #getDecayCursor()}. Zero allocations.
     *
     * @return number of key slots decayed in this slice
     */
    public int stepDecaySlice(int keyBudget) {
        int limit = this.activeKeyCount > 0 ? this.activeKeyCount : this.heatByKeyIndex.length;
        return stepDecaySlice(keyBudget, limit);
    }

    /**
     * Decays up to {@code keyBudget} slots across {@code [0, Math.min(activeLength, capacity))}.
     * Zero allocations.
     */
    public int stepDecaySlice(int keyBudget, int activeLength) {
        if (keyBudget <= 0 || activeLength <= 0) {
            return 0;
        }
        final short[] heat = this.heatByKeyIndex;
        int bound = Math.min(activeLength, heat.length);
        int count = Math.min(keyBudget, bound);
        int cursor = this.decayCursor;
        if (cursor < 0 || cursor >= bound) {
            cursor = 0;
        }
        for (int s = 0; s < count; s++) {
            heat[cursor] = (short) ((heat[cursor] & MAX_HEAT) >>> 1);
            cursor++;
            if (cursor >= bound) {
                cursor = 0;
            }
        }
        this.decayCursor = cursor;
        return count;
    }

    public int getDecayCursor() {
        return this.decayCursor;
    }

    public int getActiveKeyCount() {
        return this.activeKeyCount;
    }

    public int getCapacity() {
        return this.heatByKeyIndex.length;
    }

    public void clear() {
        Arrays.fill(this.heatByKeyIndex, (short) 0);
        Arrays.fill(this.trackedKeys, ResourceKey.EMPTY);
        Arrays.fill(this.hashSlotKeys, ResourceKey.EMPTY);
        Arrays.fill(this.hashSlotToIndexPlusOne, 0);
        this.activeKeyCount = 0;
        this.decayCursor = 0;
    }

    private int findColdestIndex() {
        final short[] heat = this.heatByKeyIndex;
        int bestIdx = 0;
        int bestVal = heat[0] & MAX_HEAT;
        for (int i = 1, n = this.activeKeyCount; i < n; i++) {
            int val = heat[i] & MAX_HEAT;
            if (val < bestVal) {
                bestVal = val;
                bestIdx = i;
                if (bestVal == 0) {
                    return bestIdx;
                }
            }
        }
        return bestIdx;
    }

    private void replaceKeyAtIndex(int idx, long newKey) {
        this.trackedKeys[idx] = newKey;
        Arrays.fill(this.hashSlotToIndexPlusOne, 0);
        for (int i = 0, n = this.activeKeyCount; i < n; i++) {
            putHash(this.trackedKeys[i], i);
        }
    }

    private void putHash(long key, int idx) {
        final long[] slots = this.hashSlotKeys;
        final int[] idxPlusOne = this.hashSlotToIndexPlusOne;
        final int mask = this.hashMask;
        int slot = mixSlot(key, mask);
        while (idxPlusOne[slot] != 0) {
            if (slots[slot] == key) {
                idxPlusOne[slot] = idx + 1;
                return;
            }
            slot = (slot + 1) & mask;
        }
        slots[slot] = key;
        idxPlusOne[slot] = idx + 1;
    }

    private void grow() {
        int newCap = Math.min(MAX_CAPACITY, this.heatByKeyIndex.length << 1);
        this.heatByKeyIndex = Arrays.copyOf(this.heatByKeyIndex, newCap);
        this.trackedKeys = Arrays.copyOf(this.trackedKeys, newCap);
        int newHashCap = newCap << 1;
        this.hashSlotKeys = new long[newHashCap];
        this.hashSlotToIndexPlusOne = new int[newHashCap];
        this.hashMask = newHashCap - 1;
        this.maxFill = newCap;
        for (int i = 0, n = this.activeKeyCount; i < n; i++) {
            putHash(this.trackedKeys[i], i);
        }
    }

    private static int tableSizeFor(int requested) {
        if (requested >= MAX_CAPACITY) {
            return MAX_CAPACITY;
        }
        int highest = Integer.highestOneBit(requested - 1);
        int size = (highest == 0) ? 1 : (highest << 1);
        return Math.max(MIN_CAPACITY, size);
    }

    private static int mixSlot(long key, int mask) {
        long h = key * 0x9E3779B97F4A7C15L;
        h ^= (h >>> 32);
        h ^= (h >>> 16);
        return ((int) h) & mask;
    }
}
