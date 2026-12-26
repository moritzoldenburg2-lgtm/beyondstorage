package de.mts.beyondstorage.core.fabric;

import java.util.Arrays;

/**
 * Immutable pure-Java power-of-two open-addressing {@code long -> long} hash map.
 *
 * <p>Uses Fibonacci hashing and handles every 64-bit key including {@code 0L} and
 * {@link Long#MIN_VALUE}. Steady-state {@link #getOrDefault(long, long)} and
 * {@link #containsKey(long)} perform zero heap allocations.</p>
 */
public final class PrimitiveLong2LongMap {
    private static final long EMPTY_KEY = Long.MIN_VALUE;
    private static final long FIBONACCI_MIX = 0x9E3779B97F4A7C15L;

    public static final PrimitiveLong2LongMap EMPTY = new PrimitiveLong2LongMap(
            new long[]{EMPTY_KEY},
            new long[1],
            0,
            0,
            false,
            0L
    );

    @FunctionalInterface
    public interface LongLongConsumer {
        void accept(long key, long value);
    }

    private final long[] keys;
    private final long[] values;
    private final int mask;
    private final int size;
    private final boolean hasEmptyKey;
    private final long emptyValue;

    private PrimitiveLong2LongMap(
            long[] keys,
            long[] values,
            int mask,
            int size,
            boolean hasEmptyKey,
            long emptyValue
    ) {
        this.keys = keys;
        this.values = values;
        this.mask = mask;
        this.size = size;
        this.hasEmptyKey = hasEmptyKey;
        this.emptyValue = emptyValue;
    }

    private static int mix(long key) {
        long h = key * FIBONACCI_MIX;
        return (int) (h ^ (h >>> 32));
    }

    public long getOrDefault(long key, long defaultValue) {
        if (key == EMPTY_KEY) {
            return this.hasEmptyKey ? this.emptyValue : defaultValue;
        }
        final long[] k = this.keys;
        final int mask = this.mask;
        int idx = mix(key) & mask;
        while (true) {
            long existing = k[idx];
            if (existing == key) {
                return this.values[idx];
            }
            if (existing == EMPTY_KEY) {
                return defaultValue;
            }
            idx = (idx + 1) & mask;
        }
    }

    public boolean containsKey(long key) {
        if (key == EMPTY_KEY) {
            return this.hasEmptyKey;
        }
        final long[] k = this.keys;
        final int mask = this.mask;
        int idx = mix(key) & mask;
        while (true) {
            long existing = k[idx];
            if (existing == key) {
                return true;
            }
            if (existing == EMPTY_KEY) {
                return false;
            }
            idx = (idx + 1) & mask;
        }
    }

    public int size() {
        return this.size;
    }

    public boolean isEmpty() {
        return this.size == 0;
    }

    public void forEach(LongLongConsumer consumer) {
        if (this.hasEmptyKey) {
            consumer.accept(EMPTY_KEY, this.emptyValue);
        }
        final long[] k = this.keys;
        final long[] v = this.values;
        for (int i = 0; i < k.length; i++) {
            long key = k[i];
            if (key != EMPTY_KEY) {
                consumer.accept(key, v[i]);
            }
        }
    }

    public static Builder builder() {
        return new Builder();
    }

    public static Builder builder(int expectedEntries) {
        return new Builder(expectedEntries);
    }

    /**
     * Mutable builder producing an immutable {@link PrimitiveLong2LongMap} snapshot.
     */
    public static final class Builder {
        private static final int MIN_CAPACITY = 4;

        private long[] keys;
        private long[] values;
        private int mask;
        private int tableSize;
        private int threshold;
        private boolean hasEmptyKey;
        private long emptyValue;

        public Builder() {
            this(16);
        }

        public Builder(int expectedEntries) {
            if (expectedEntries < 0) {
                throw new IllegalArgumentException("expectedEntries must be >= 0");
            }
            int capacity = computeCapacity(expectedEntries);
            this.keys = new long[capacity];
            Arrays.fill(this.keys, EMPTY_KEY);
            this.values = new long[capacity];
            this.mask = capacity - 1;
            this.threshold = computeThreshold(capacity);
        }

        private static int computeCapacity(int expectedEntries) {
            long needed = Math.max(MIN_CAPACITY, ((long) expectedEntries * 10L + 6L) / 7L);
            if (needed > (1L << 30)) {
                return 1 << 30;
            }
            int cap = MIN_CAPACITY;
            while (cap < needed) {
                cap <<= 1;
            }
            return cap;
        }

        private static int computeThreshold(int capacity) {
            return (int) (((long) capacity * 7L) / 10L);
        }

        public void put(long key, long value) {
            if (key == EMPTY_KEY) {
                this.hasEmptyKey = true;
                this.emptyValue = value;
                return;
            }
            if (this.tableSize >= this.threshold) {
                rehash(this.keys.length << 1);
            }
            final long[] k = this.keys;
            final long[] v = this.values;
            final int mask = this.mask;
            int idx = mix(key) & mask;
            while (true) {
                long existing = k[idx];
                if (existing == key) {
                    v[idx] = value;
                    return;
                }
                if (existing == EMPTY_KEY) {
                    k[idx] = key;
                    v[idx] = value;
                    this.tableSize++;
                    return;
                }
                idx = (idx + 1) & mask;
            }
        }

        public long addTo(long key, long delta) {
            if (key == EMPTY_KEY) {
                this.hasEmptyKey = true;
                this.emptyValue += delta;
                return this.emptyValue;
            }
            if (this.tableSize >= this.threshold) {
                rehash(this.keys.length << 1);
            }
            final long[] k = this.keys;
            final long[] v = this.values;
            final int mask = this.mask;
            int idx = mix(key) & mask;
            while (true) {
                long existing = k[idx];
                if (existing == key) {
                    long updated = v[idx] + delta;
                    v[idx] = updated;
                    return updated;
                }
                if (existing == EMPTY_KEY) {
                    k[idx] = key;
                    v[idx] = delta;
                    this.tableSize++;
                    return delta;
                }
                idx = (idx + 1) & mask;
            }
        }

        public long getOrDefault(long key, long defaultValue) {
            if (key == EMPTY_KEY) {
                return this.hasEmptyKey ? this.emptyValue : defaultValue;
            }
            final long[] k = this.keys;
            final int mask = this.mask;
            int idx = mix(key) & mask;
            while (true) {
                long existing = k[idx];
                if (existing == key) {
                    return this.values[idx];
                }
                if (existing == EMPTY_KEY) {
                    return defaultValue;
                }
                idx = (idx + 1) & mask;
            }
        }

        public int size() {
            return this.tableSize + (this.hasEmptyKey ? 1 : 0);
        }

        public boolean isEmpty() {
            return size() == 0;
        }

        public PrimitiveLong2LongMap build() {
            int totalSize = size();
            if (totalSize == 0) {
                return EMPTY;
            }
            if (this.tableSize == 0) {
                return new PrimitiveLong2LongMap(
                        new long[]{EMPTY_KEY},
                        new long[1],
                        0,
                        1,
                        true,
                        this.emptyValue
                );
            }
            return new PrimitiveLong2LongMap(
                    this.keys.clone(),
                    this.values.clone(),
                    this.mask,
                    totalSize,
                    this.hasEmptyKey,
                    this.emptyValue
            );
        }

        private void rehash(int newCapacity) {
            long[] oldKeys = this.keys;
            long[] oldValues = this.values;
            long[] newKeys = new long[newCapacity];
            Arrays.fill(newKeys, EMPTY_KEY);
            long[] newValues = new long[newCapacity];
            int newMask = newCapacity - 1;

            for (int i = 0; i < oldKeys.length; i++) {
                long key = oldKeys[i];
                if (key == EMPTY_KEY) {
                    continue;
                }
                int idx = mix(key) & newMask;
                while (newKeys[idx] != EMPTY_KEY) {
                    idx = (idx + 1) & newMask;
                }
                newKeys[idx] = key;
                newValues[idx] = oldValues[i];
            }

            this.keys = newKeys;
            this.values = newValues;
            this.mask = newMask;
            this.threshold = computeThreshold(newCapacity);
        }
    }
}
