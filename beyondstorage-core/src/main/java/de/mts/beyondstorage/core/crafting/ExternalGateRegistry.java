package de.mts.beyondstorage.core.crafting;

/**
 * Zero-allocation open-addressing tracker indicating whether external {@code machine_gate}
 * chunks are currently loaded.
 *
 * <p>Unknown gate IDs safely default to {@code false} (unloaded) so crafting jobs pause cleanly
 * instead of stalling or losing items.
 */
public final class ExternalGateRegistry {
    private static final int DEFAULT_INITIAL_CAPACITY = 32;
    private static final double LOAD_FACTOR = 0.65;

    private long[] gateIds;
    private boolean[] chunkLoaded;
    private int mask;
    private int maxFill;
    private int size;

    public ExternalGateRegistry() {
        this(DEFAULT_INITIAL_CAPACITY);
    }

    public ExternalGateRegistry(int initialCapacity) {
        if (initialCapacity <= 0) {
            throw new IllegalArgumentException("initialCapacity must be > 0: " + initialCapacity);
        }
        int tableSize = tableSizeFor(Math.max(16, initialCapacity));
        this.gateIds = new long[tableSize];
        this.chunkLoaded = new boolean[tableSize];
        this.mask = tableSize - 1;
        this.maxFill = Math.max(1, (int) (tableSize * LOAD_FACTOR));
    }

    public void setGateChunkLoaded(long gateId, boolean loaded) {
        if (gateId <= 0L) {
            throw new IllegalArgumentException("gateId must be > 0: " + gateId);
        }
        long[] ids = this.gateIds;
        boolean[] flags = this.chunkLoaded;
        int m = this.mask;
        int slot = mixSlot(gateId, m);

        while (true) {
            long existing = ids[slot];
            if (existing == gateId) {
                flags[slot] = loaded;
                return;
            }
            if (existing == 0L) {
                if (this.size + 1 > this.maxFill) {
                    rehash(ids.length << 1);
                    ids = this.gateIds;
                    flags = this.chunkLoaded;
                    m = this.mask;
                    slot = mixSlot(gateId, m);
                    while (ids[slot] != 0L) {
                        slot = (slot + 1) & m;
                    }
                }
                ids[slot] = gateId;
                flags[slot] = loaded;
                this.size++;
                return;
            }
            slot = (slot + 1) & m;
        }
    }

    public boolean isGateChunkLoaded(long gateId) {
        if (gateId <= 0L || this.size == 0) {
            return false;
        }
        final long[] ids = this.gateIds;
        final int m = this.mask;
        int slot = mixSlot(gateId, m);
        while (true) {
            long existing = ids[slot];
            if (existing == gateId) {
                return this.chunkLoaded[slot];
            }
            if (existing == 0L) {
                return false;
            }
            slot = (slot + 1) & m;
        }
    }

    public int size() {
        return this.size;
    }

    private void rehash(int newSize) {
        long[] oldIds = this.gateIds;
        boolean[] oldFlags = this.chunkLoaded;
        long[] newIds = new long[newSize];
        boolean[] newFlags = new boolean[newSize];
        int newMask = newSize - 1;
        for (int i = 0; i < oldIds.length; i++) {
            long id = oldIds[i];
            if (id != 0L) {
                int slot = mixSlot(id, newMask);
                while (newIds[slot] != 0L) {
                    slot = (slot + 1) & newMask;
                }
                newIds[slot] = id;
                newFlags[slot] = oldFlags[i];
            }
        }
        this.gateIds = newIds;
        this.chunkLoaded = newFlags;
        this.mask = newMask;
        this.maxFill = Math.max(1, (int) (newSize * LOAD_FACTOR));
    }

    private static int mixSlot(long key, int mask) {
        long h = key * 0x9E3779B97F4A7C15L;
        h ^= (h >>> 32);
        h ^= (h >>> 16);
        return ((int) h) & mask;
    }

    private static int tableSizeFor(int requested) {
        int highest = Integer.highestOneBit(requested - 1);
        return Math.max(16, (highest == 0) ? 1 : (highest << 1));
    }
}
