package de.mts.beyondstorage.core.network;

import de.mts.beyondstorage.core.resource.ResourceKey;

import java.util.Arrays;

/**
 * Zero-allocation directional permission rule table for a subnet router link.
 *
 * <p>Uses parallel primitive arrays ({@code long[] keys}, {@code byte[] permissions}) with
 * open addressing and backward-shift deletion.
 */
public final class RouterRuleSet {
    private static final int DEFAULT_INITIAL_CAPACITY = 16;
    private static final int MIN_CAPACITY = 16;
    private static final double LOAD_FACTOR = 0.65;

    private byte mode = RouterPermission.MODE_WHITELIST;
    private long[] keys;
    private byte[] permissions;
    private int mask;
    private int maxFill;
    private int size;

    public RouterRuleSet() {
        this(DEFAULT_INITIAL_CAPACITY);
    }

    public RouterRuleSet(int initialCapacity) {
        if (initialCapacity <= 0) {
            throw new IllegalArgumentException("initialCapacity must be > 0: " + initialCapacity);
        }
        int tableSize = tableSizeFor(Math.max(MIN_CAPACITY, initialCapacity));
        this.keys = new long[tableSize];
        this.permissions = new byte[tableSize];
        this.mask = tableSize - 1;
        this.maxFill = Math.max(1, (int) (tableSize * LOAD_FACTOR));
    }

    public byte getMode() {
        return this.mode;
    }

    public void setMode(byte mode) {
        if (mode != RouterPermission.MODE_WHITELIST && mode != RouterPermission.MODE_BLACKLIST) {
            throw new IllegalArgumentException("Invalid RouterRuleSet mode: " + mode);
        }
        this.mode = mode;
    }

    public void setRule(long resourceKey, byte permissions) {
        if (!ResourceKey.isValid(resourceKey)) {
            throw new IllegalArgumentException("Invalid resourceKey: " + resourceKey);
        }
        byte masked = (byte) (permissions & RouterPermission.ALL);

        long[] k = this.keys;
        byte[] p = this.permissions;
        int m = this.mask;
        int slot = mixSlot(resourceKey, m);

        while (true) {
            long existing = k[slot];
            if (existing == resourceKey) {
                p[slot] = masked;
                return;
            }
            if (existing == ResourceKey.EMPTY) {
                if (this.size + 1 > this.maxFill) {
                    rehash(k.length << 1);
                    k = this.keys;
                    p = this.permissions;
                    m = this.mask;
                    slot = mixSlot(resourceKey, m);
                    while (k[slot] != ResourceKey.EMPTY) {
                        slot = (slot + 1) & m;
                    }
                }
                k[slot] = resourceKey;
                p[slot] = masked;
                this.size++;
                return;
            }
            slot = (slot + 1) & m;
        }
    }

    public boolean removeRule(long resourceKey) {
        if (resourceKey == ResourceKey.EMPTY || this.size == 0) {
            return false;
        }
        int slot = findSlot(resourceKey);
        if (slot < 0) {
            return false;
        }
        this.size--;
        removeAt(slot);
        return true;
    }

    public void clear() {
        Arrays.fill(this.keys, ResourceKey.EMPTY);
        Arrays.fill(this.permissions, RouterPermission.NONE);
        this.size = 0;
    }

    public byte evaluatePermissions(long resourceKey) {
        if (!ResourceKey.isValid(resourceKey)) {
            return RouterPermission.NONE;
        }
        int slot = findSlot(resourceKey);
        if (this.mode == RouterPermission.MODE_WHITELIST) {
            return slot < 0 ? RouterPermission.NONE : this.permissions[slot];
        }
        // MODE_BLACKLIST: configured bits are blocked; unlisted resources receive ALL.
        return slot < 0 ? RouterPermission.ALL : (byte) (RouterPermission.ALL & ~this.permissions[slot]);
    }

    public boolean isVisible(long resourceKey) {
        return (evaluatePermissions(resourceKey) & RouterPermission.VISIBLE) != 0;
    }

    public boolean isTransferAllowed(long resourceKey) {
        return (evaluatePermissions(resourceKey) & RouterPermission.TRANSFER) != 0;
    }

    public boolean isCraftingAllowed(long resourceKey) {
        return (evaluatePermissions(resourceKey) & RouterPermission.CRAFTING) != 0;
    }

    public int size() {
        return this.size;
    }

    public int getRuleCount() {
        return this.size;
    }

    public long getRuleKeyAt(int index) {
        return this.keys[findOccupiedSlotAt(index)];
    }

    public byte getRulePermissionsAt(int index) {
        return this.permissions[findOccupiedSlotAt(index)];
    }

    private int findOccupiedSlotAt(int index) {
        if (index < 0 || index >= this.size) {
            throw new IndexOutOfBoundsException("Index " + index + " out of bounds for rule count " + this.size);
        }
        int seen = 0;
        final long[] k = this.keys;
        for (int i = 0; i < k.length; i++) {
            if (k[i] != ResourceKey.EMPTY) {
                if (seen == index) {
                    return i;
                }
                seen++;
            }
        }
        throw new IndexOutOfBoundsException("Rule table inconsistent for index " + index);
    }

    private int findSlot(long key) {
        final long[] k = this.keys;
        final int m = this.mask;
        int slot = mixSlot(key, m);
        while (true) {
            long existing = k[slot];
            if (existing == key) {
                return slot;
            }
            if (existing == ResourceKey.EMPTY) {
                return -1;
            }
            slot = (slot + 1) & m;
        }
    }

    private void removeAt(int hole) {
        final long[] k = this.keys;
        final byte[] p = this.permissions;
        final int m = this.mask;
        int curr = (hole + 1) & m;
        while (true) {
            long candidateKey = k[curr];
            if (candidateKey == ResourceKey.EMPTY) {
                k[hole] = ResourceKey.EMPTY;
                p[hole] = RouterPermission.NONE;
                return;
            }
            int ideal = mixSlot(candidateKey, m);
            if (((curr - ideal) & m) >= ((curr - hole) & m)) {
                k[hole] = candidateKey;
                p[hole] = p[curr];
                hole = curr;
            }
            curr = (curr + 1) & m;
        }
    }

    private void rehash(int newSize) {
        final long[] oldKeys = this.keys;
        final byte[] oldPerms = this.permissions;
        final long[] newKeys = new long[newSize];
        final byte[] newPerms = new byte[newSize];
        final int newMask = newSize - 1;

        for (int i = 0; i < oldKeys.length; i++) {
            long key = oldKeys[i];
            if (key != ResourceKey.EMPTY) {
                int slot = mixSlot(key, newMask);
                while (newKeys[slot] != ResourceKey.EMPTY) {
                    slot = (slot + 1) & newMask;
                }
                newKeys[slot] = key;
                newPerms[slot] = oldPerms[i];
            }
        }

        this.keys = newKeys;
        this.permissions = newPerms;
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
        int size = (highest == 0) ? 1 : (highest << 1);
        return Math.max(MIN_CAPACITY, size);
    }
}
