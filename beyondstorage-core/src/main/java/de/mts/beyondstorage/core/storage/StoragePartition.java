package de.mts.beyondstorage.core.storage;

import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.hsm.StorageLayerRole;
import de.mts.beyondstorage.core.storage.hsm.StorageVolumeConfig;

import java.util.Arrays;
import java.util.Objects;

/**
 * Zero-allocation open-addressing storage partition representing a single drive.
 *
 * <p>Parameterized strictly by primitive numeric fields (no rigid tier enums). Uses parallel
 * primitive arrays ({@code long[] keys}, {@code long[] amounts}) with power-of-two sizing,
 * 64-bit Fibonacci hashing, and backward-shift deletion (no tombstones).
 */
public final class StoragePartition {
    private static final int DEFAULT_INITIAL_TABLE_SIZE = 64;
    private static final int MIN_TABLE_SIZE = 16;
    private static final int MAX_TABLE_SIZE = 1 << 30;
    private static final double LOAD_FACTOR = 0.65;

    public static final int MIN_PRIORITY = -100;
    public static final int MAX_PRIORITY = 100;

    private final long partitionId;
    private final byte resourceKind;
    private final long capacity;
    private final int idleHeatHu;
    private final int maxHeatHu;

    private long serverModuleId;
    private int priority;

    // HSM 3-layer metadata (unassigned by default for 100% legacy compatibility)
    private int volumeId = StorageVolumeConfig.DEFAULT_VOLUME_ID;
    private byte layerRoleCode = StorageLayerRole.UNASSIGNED_CODE;
    private boolean manualLayerRoleOverride;
    private int rackColumnIndex = -1;
    private int vlanId = 1;
    private long lastIoTick = Long.MIN_VALUE;

    private long[] keys;
    private long[] amounts;
    private int mask;
    private int maxFill;
    private long usedAmount;
    private int entryCount;

    public StoragePartition(
            long partitionId,
            byte resourceKind,
            long capacity,
            int idleHeatHu,
            int maxHeatHu
    ) {
        this(partitionId, resourceKind, capacity, idleHeatHu, maxHeatHu, DEFAULT_INITIAL_TABLE_SIZE, 0L, 0);
    }

    public StoragePartition(
            long partitionId,
            byte resourceKind,
            long capacity,
            int idleHeatHu,
            int maxHeatHu,
            int initialTableCapacity
    ) {
        this(partitionId, resourceKind, capacity, idleHeatHu, maxHeatHu, initialTableCapacity, 0L, 0);
    }

    public StoragePartition(
            long partitionId,
            byte resourceKind,
            long capacity,
            int idleHeatHu,
            int maxHeatHu,
            long serverModuleId,
            int priority
    ) {
        this(partitionId, resourceKind, capacity, idleHeatHu, maxHeatHu, DEFAULT_INITIAL_TABLE_SIZE, serverModuleId, priority);
    }

    public StoragePartition(
            long partitionId,
            byte resourceKind,
            long capacity,
            int idleHeatHu,
            int maxHeatHu,
            int initialTableCapacity,
            long serverModuleId,
            int priority
    ) {
        if (!ResourceKind.isValid(resourceKind)) {
            throw new IllegalArgumentException("resourceKind must not be 0");
        }
        if (capacity < 0L) {
            throw new IllegalArgumentException("capacity must be >= 0: " + capacity);
        }
        if (idleHeatHu < 0) {
            throw new IllegalArgumentException("idleHeatHu must be >= 0: " + idleHeatHu);
        }
        if (maxHeatHu < idleHeatHu) {
            throw new IllegalArgumentException("maxHeatHu (" + maxHeatHu + ") must be >= idleHeatHu (" + idleHeatHu + ")");
        }
        if (initialTableCapacity <= 0) {
            throw new IllegalArgumentException("initialTableCapacity must be > 0: " + initialTableCapacity);
        }

        this.partitionId = partitionId;
        this.resourceKind = resourceKind;
        this.capacity = capacity;
        this.idleHeatHu = idleHeatHu;
        this.maxHeatHu = maxHeatHu;
        this.serverModuleId = serverModuleId;
        this.priority = Math.clamp(priority, MIN_PRIORITY, MAX_PRIORITY);

        int tableSize = tableSizeFor(Math.max(MIN_TABLE_SIZE, initialTableCapacity));
        this.keys = new long[tableSize];
        this.amounts = new long[tableSize];
        this.mask = tableSize - 1;
        this.maxFill = calcMaxFill(tableSize);
    }

    public long insert(long key, long amount, boolean simulate) {
        if (key == ResourceKey.EMPTY || amount <= 0L || ResourceKey.kindOf(key) != this.resourceKind) {
            return 0L;
        }
        long remaining = this.capacity - this.usedAmount;
        if (remaining <= 0L) {
            return 0L;
        }
        long toInsert = Math.min(amount, remaining);
        if (simulate) {
            return toInsert;
        }

        long[] k = this.keys;
        long[] a = this.amounts;
        int m = this.mask;
        int slot = mixSlot(key, m);

        while (true) {
            long existing = k[slot];
            if (existing == key) {
                a[slot] += toInsert;
                this.usedAmount += toInsert;
                return toInsert;
            }
            if (existing == ResourceKey.EMPTY) {
                if (this.entryCount + 1 > this.maxFill) {
                    rehash(growTableSize(k.length));
                    k = this.keys;
                    a = this.amounts;
                    m = this.mask;
                    slot = mixSlot(key, m);
                    while (k[slot] != ResourceKey.EMPTY) {
                        slot = (slot + 1) & m;
                    }
                }
                k[slot] = key;
                a[slot] = toInsert;
                this.entryCount++;
                this.usedAmount += toInsert;
                return toInsert;
            }
            slot = (slot + 1) & m;
        }
    }

    public long extract(long key, long amount, boolean simulate) {
        if (key == ResourceKey.EMPTY || amount <= 0L || ResourceKey.kindOf(key) != this.resourceKind) {
            return 0L;
        }
        int slot = findSlot(key);
        if (slot < 0) {
            return 0L;
        }
        long available = this.amounts[slot];
        long toExtract = Math.min(amount, available);
        if (!simulate) {
            long left = available - toExtract;
            this.usedAmount -= toExtract;
            if (left == 0L) {
                this.entryCount--;
                removeAt(slot);
            } else {
                this.amounts[slot] = left;
            }
        }
        return toExtract;
    }

    public long getAmount(long key) {
        if (key == ResourceKey.EMPTY || ResourceKey.kindOf(key) != this.resourceKind) {
            return 0L;
        }
        int slot = findSlot(key);
        return slot < 0 ? 0L : this.amounts[slot];
    }

    public boolean containsKey(long key) {
        return getAmount(key) > 0L;
    }

    /**
     * Linearly interpolates heat in HU between {@link #getIdleHeatHu()} and {@link #getMaxHeatHu()}
     * based on fill ratio {@code usedAmount / capacity}, strictly clamped to {@code [idleHeatHu, maxHeatHu]}.
     */
    public int getCurrentHeatHu() {
        if (this.capacity <= 0L || this.usedAmount <= 0L || this.maxHeatHu <= this.idleHeatHu) {
            return this.idleHeatHu;
        }
        if (this.usedAmount >= this.capacity) {
            return this.maxHeatHu;
        }
        long delta = (long) this.maxHeatHu - (long) this.idleHeatHu;
        long scaled = (this.usedAmount <= Long.MAX_VALUE / delta)
                ? (this.usedAmount * delta) / this.capacity
                : mulDivUnsigned(this.usedAmount, delta, this.capacity);
        return Math.clamp((long) this.idleHeatHu + scaled, this.idleHeatHu, this.maxHeatHu);
    }

    public void forEach(EntryVisitor visitor) {
        Objects.requireNonNull(visitor, "visitor");
        if (this.entryCount == 0) {
            return;
        }
        final long[] k = this.keys;
        final long[] a = this.amounts;
        for (int i = 0, len = k.length; i < len; i++) {
            long key = k[i];
            if (key != ResourceKey.EMPTY) {
                visitor.accept(key, a[i]);
            }
        }
    }

    public void clear() {
        Arrays.fill(this.keys, ResourceKey.EMPTY);
        Arrays.fill(this.amounts, 0L);
        this.usedAmount = 0L;
        this.entryCount = 0;
    }

    int collectDistinctNonEmptyKeys(long[] outKeys, int found) {
        final int limit = outKeys.length;
        if (found >= limit || this.entryCount == 0 || this.usedAmount <= 0L) {
            return found;
        }
        final long[] k = this.keys;
        final long[] a = this.amounts;
        final int targetEntries = this.entryCount;
        int visitedEntries = 0;
        for (int i = 0, len = k.length; i < len; i++) {
            long key = k[i];
            if (key != ResourceKey.EMPTY) {
                visitedEntries++;
                if (a[i] > 0L && !containsKey(outKeys, found, key)) {
                    outKeys[found++] = key;
                    if (found >= limit) {
                        return found;
                    }
                }
                if (visitedEntries >= targetEntries) {
                    break;
                }
            }
        }
        return found;
    }

    private static boolean containsKey(long[] arr, int len, long key) {
        for (int i = 0; i < len; i++) {
            if (arr[i] == key) {
                return true;
            }
        }
        return false;
    }

    /**
     * Restores a persisted {@code (key, amount)} entry without clamping against {@link #getCapacity()},
     * preventing data loss if server config multipliers were reduced between restarts.
     */
    public void restoreEntry(long key, long amount) {
        if (key == ResourceKey.EMPTY || amount <= 0L || ResourceKey.kindOf(key) != this.resourceKind) {
            throw new IllegalArgumentException("Invalid entry restore: key=" + key
                    + ", amount=" + amount + ", expectedKind=" + this.resourceKind);
        }
        long[] k = this.keys;
        long[] a = this.amounts;
        int m = this.mask;
        int slot = mixSlot(key, m);

        while (true) {
            long existing = k[slot];
            if (existing == key) {
                long sum = a[slot] + amount;
                a[slot] = (sum < 0L) ? Long.MAX_VALUE : sum;
                long total = this.usedAmount + amount;
                this.usedAmount = (total < 0L) ? Long.MAX_VALUE : total;
                return;
            }
            if (existing == ResourceKey.EMPTY) {
                if (this.entryCount + 1 > this.maxFill) {
                    rehash(growTableSize(k.length));
                    k = this.keys;
                    a = this.amounts;
                    m = this.mask;
                    slot = mixSlot(key, m);
                    while (k[slot] != ResourceKey.EMPTY) {
                        slot = (slot + 1) & m;
                    }
                }
                k[slot] = key;
                a[slot] = amount;
                this.entryCount++;
                long total = this.usedAmount + amount;
                this.usedAmount = (total < 0L) ? Long.MAX_VALUE : total;
                return;
            }
            slot = (slot + 1) & m;
        }
    }

    public long getPartitionId() {
        return this.partitionId;
    }

    public byte getResourceKind() {
        return this.resourceKind;
    }

    public long getCapacity() {
        return this.capacity;
    }

    public int getIdleHeatHu() {
        return this.idleHeatHu;
    }

    public int getMaxHeatHu() {
        return this.maxHeatHu;
    }

    public void setRoutingMetadata(long serverModuleId, int priority) {
        this.serverModuleId = serverModuleId;
        this.priority = Math.clamp(priority, MIN_PRIORITY, MAX_PRIORITY);
    }

    public long getServerModuleId() {
        return this.serverModuleId;
    }

    public int getPriority() {
        return this.priority;
    }

    public int getVolumeId() {
        return this.volumeId;
    }

    public void setVolumeId(int volumeId) {
        this.volumeId = Math.max(0, volumeId);
    }

    public byte getLayerRoleCode() {
        return this.layerRoleCode;
    }

    public StorageLayerRole getLayerRole() {
        return StorageLayerRole.fromCode(this.layerRoleCode);
    }

    public void setLayerRole(StorageLayerRole role, boolean manualOverride) {
        if (role == null) {
            clearLayerRole();
            return;
        }
        this.layerRoleCode = role.code();
        this.manualLayerRoleOverride = manualOverride;
    }

    public void clearLayerRole() {
        this.layerRoleCode = StorageLayerRole.UNASSIGNED_CODE;
        this.manualLayerRoleOverride = false;
    }

    public boolean isManualLayerRoleOverride() {
        return this.manualLayerRoleOverride;
    }

    public int getRackColumnIndex() {
        return this.rackColumnIndex;
    }

    public void setRackColumnIndex(int rackColumnIndex) {
        this.rackColumnIndex = rackColumnIndex;
    }

    public int getVlanId() {
        return this.vlanId;
    }

    public void setVlanId(int vlanId) {
        this.vlanId = Math.clamp(vlanId, 1, 4094);
    }

    public void markIoActivity(long currentTick) {
        this.lastIoTick = currentTick;
    }

    public long getLastIoTick() {
        return this.lastIoTick;
    }

    public int rawTableLength() {
        return this.keys.length;
    }

    public long rawKeyAt(int slot) {
        return this.keys[slot];
    }

    public long rawAmountAt(int slot) {
        return this.amounts[slot];
    }

    public long getUsedAmount() {
        return this.usedAmount;
    }

    public long getRemainingCapacity() {
        return this.capacity - this.usedAmount;
    }

    public int getEntryCount() {
        return this.entryCount;
    }

    public int getTableLength() {
        return this.keys.length;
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

    /**
     * Backward-shift deletion avoids tombstones so probe-chain length never degrades over time.
     */
    private void removeAt(int hole) {
        final long[] k = this.keys;
        final long[] a = this.amounts;
        final int m = this.mask;
        int curr = (hole + 1) & m;
        while (true) {
            long candidateKey = k[curr];
            if (candidateKey == ResourceKey.EMPTY) {
                k[hole] = ResourceKey.EMPTY;
                a[hole] = 0L;
                return;
            }
            int ideal = mixSlot(candidateKey, m);
            if (((curr - ideal) & m) >= ((curr - hole) & m)) {
                k[hole] = candidateKey;
                a[hole] = a[curr];
                hole = curr;
            }
            curr = (curr + 1) & m;
        }
    }

    private void rehash(int newSize) {
        final long[] oldKeys = this.keys;
        final long[] oldAmounts = this.amounts;
        final long[] newKeys = new long[newSize];
        final long[] newAmounts = new long[newSize];
        final int newMask = newSize - 1;

        for (int i = 0, len = oldKeys.length; i < len; i++) {
            long key = oldKeys[i];
            if (key != ResourceKey.EMPTY) {
                int slot = mixSlot(key, newMask);
                while (newKeys[slot] != ResourceKey.EMPTY) {
                    slot = (slot + 1) & newMask;
                }
                newKeys[slot] = key;
                newAmounts[slot] = oldAmounts[i];
            }
        }

        this.keys = newKeys;
        this.amounts = newAmounts;
        this.mask = newMask;
        this.maxFill = calcMaxFill(newSize);
    }

    private static int mixSlot(long key, int mask) {
        long h = key * 0x9E3779B97F4A7C15L;
        h ^= (h >>> 32);
        h ^= (h >>> 16);
        return ((int) h) & mask;
    }

    private static int growTableSize(int currentSize) {
        if (currentSize >= MAX_TABLE_SIZE) {
            throw new IllegalStateException("StoragePartition hash table reached maximum size " + MAX_TABLE_SIZE);
        }
        return currentSize << 1;
    }

    private static int tableSizeFor(int requested) {
        if (requested >= MAX_TABLE_SIZE) {
            return MAX_TABLE_SIZE;
        }
        int highest = Integer.highestOneBit(requested - 1);
        int size = (highest == 0) ? 1 : (highest << 1);
        return Math.max(MIN_TABLE_SIZE, size);
    }

    private static int calcMaxFill(int tableSize) {
        return Math.max(1, (int) (tableSize * LOAD_FACTOR));
    }

    /**
     * Exact allocation-free floor((a * b) / divisor) assuming {@code 0 <= a < divisor},
     * {@code 0 <= b <= 0xFFFFFFFFL}, and {@code divisor > 0}.
     */
    private static long mulDivUnsigned(long a, long b, long divisor) {
        long hi = Math.unsignedMultiplyHigh(a, b);
        long lo = a * b;
        if (hi == 0L) {
            return Long.divideUnsigned(lo, divisor);
        }
        long rem = hi;
        long quot = 0L;
        for (int i = 0; i < 64; i++) {
            boolean remTopBit = (rem < 0L);
            rem = (rem << 1) | ((lo >>> (63 - i)) & 1L);
            quot <<= 1;
            if (remTopBit || Long.compareUnsigned(rem, divisor) >= 0) {
                rem -= divisor;
                quot |= 1L;
            }
        }
        return quot;
    }
}
