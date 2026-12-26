package de.mts.beyondstorage.core.storage;

import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;

import java.util.Arrays;
import java.util.Objects;

/**
 * Array-backed aggregator over all currently mounted {@link StoragePartition}s in a network.
 *
 * <p>Avoids {@code ArrayList} iterators and streams in the hot path so steady-state operations
 * perform zero heap allocations. Partitions are maintained in stable descending {@code priority}
 * order.
 */
public final class StoragePool {
    private static final int DEFAULT_INITIAL_CAPACITY = 16;
    private static final int DEFAULT_SERVER_CAPACITY = 8;

    private StoragePartition[] partitions;
    private int count;

    private long[] serverIds;
    private long[] serverBwCapacitySubUnits;
    private long[] serverBwUsedSubUnits;
    private long[] simServerBwUsedSubUnits;
    private int serverCount;

    public StoragePool() {
        this(DEFAULT_INITIAL_CAPACITY);
    }

    public StoragePool(int initialCapacity) {
        if (initialCapacity <= 0) {
            throw new IllegalArgumentException("initialCapacity must be > 0: " + initialCapacity);
        }
        this.partitions = new StoragePartition[initialCapacity];
        int serverCap = Math.max(DEFAULT_SERVER_CAPACITY, initialCapacity);
        this.serverIds = new long[serverCap];
        this.serverBwCapacitySubUnits = new long[serverCap];
        this.serverBwUsedSubUnits = new long[serverCap];
        this.simServerBwUsedSubUnits = new long[serverCap];
    }

    /**
     * Mounts a partition if its {@code partitionId} is not already mounted, keeping partitions
     * sorted in stable descending {@code priority} order.
     *
     * @return {@code true} if mounted, {@code false} if a partition with the same ID already exists.
     */
    public boolean mount(StoragePartition partition) {
        Objects.requireNonNull(partition, "partition");
        if (getPartition(partition.getPartitionId()) != null) {
            return false;
        }
        if (this.count == this.partitions.length) {
            this.partitions = Arrays.copyOf(this.partitions, this.partitions.length << 1);
        }
        int prio = partition.getPriority();
        int idx = this.count;
        for (int i = 0; i < this.count; i++) {
            if (this.partitions[i].getPriority() < prio) {
                idx = i;
                break;
            }
        }
        if (idx < this.count) {
            System.arraycopy(this.partitions, idx, this.partitions, idx + 1, this.count - idx);
        }
        this.partitions[idx] = partition;
        this.count++;
        return true;
    }

    /**
     * Re-sorts mounted partitions in place in stable descending {@code priority} order with zero allocations.
     */
    public void refreshPriorityOrder() {
        final StoragePartition[] parts = this.partitions;
        final int n = this.count;
        for (int i = 1; i < n; i++) {
            StoragePartition current = parts[i];
            int currentPrio = current.getPriority();
            int j = i - 1;
            while (j >= 0 && parts[j].getPriority() < currentPrio) {
                parts[j + 1] = parts[j];
                j--;
            }
            parts[j + 1] = current;
        }
    }

    /**
     * Unmounts and returns the partition with the given {@code partitionId}, or {@code null} if absent.
     * The partition's internal data remains completely intact for later re-mounting.
     */
    public StoragePartition unmount(long partitionId) {
        final StoragePartition[] parts = this.partitions;
        final int n = this.count;
        for (int i = 0; i < n; i++) {
            StoragePartition p = parts[i];
            if (p.getPartitionId() == partitionId) {
                int moved = n - i - 1;
                if (moved > 0) {
                    System.arraycopy(parts, i + 1, parts, i, moved);
                }
                parts[--this.count] = null;
                return p;
            }
        }
        return null;
    }

    /**
     * Registers or updates the effective per-tick storage bandwidth budget (in sub-units) for a
     * server module. Ignores {@code serverModuleId == 0L}.
     */
    public void configureServerBandwidth(long serverModuleId, long effectiveBwSubUnitsPerTick) {
        if (serverModuleId == 0L) {
            return;
        }
        long cap = Math.max(0L, effectiveBwSubUnitsPerTick);
        int idx = findServerIndex(serverModuleId);
        if (idx >= 0) {
            this.serverBwCapacitySubUnits[idx] = cap;
            return;
        }
        if (this.serverCount == this.serverIds.length) {
            int newSize = this.serverIds.length << 1;
            this.serverIds = Arrays.copyOf(this.serverIds, newSize);
            this.serverBwCapacitySubUnits = Arrays.copyOf(this.serverBwCapacitySubUnits, newSize);
            this.serverBwUsedSubUnits = Arrays.copyOf(this.serverBwUsedSubUnits, newSize);
            this.simServerBwUsedSubUnits = Arrays.copyOf(this.simServerBwUsedSubUnits, newSize);
        }
        int next = this.serverCount++;
        this.serverIds[next] = serverModuleId;
        this.serverBwCapacitySubUnits[next] = cap;
        this.serverBwUsedSubUnits[next] = 0L;
        this.simServerBwUsedSubUnits[next] = 0L;
    }

    /**
     * Resets consumed per-server bandwidth counters for the start of a new tick.
     */
    public void resetServerBandwidthTick() {
        Arrays.fill(this.serverBwUsedSubUnits, 0, this.serverCount, 0L);
    }

    /**
     * Clears all registered per-server bandwidth entries without shrinking backing arrays.
     */
    public void clearServerBandwidths() {
        this.serverCount = 0;
    }

    public int getServerCount() {
        return this.serverCount;
    }

    public long getServerBandwidthCapacitySubUnits(long serverModuleId) {
        int idx = findServerIndex(serverModuleId);
        return idx < 0 ? Long.MAX_VALUE : this.serverBwCapacitySubUnits[idx];
    }

    public long getServerBandwidthUsedSubUnits(long serverModuleId) {
        int idx = findServerIndex(serverModuleId);
        return idx < 0 ? 0L : this.serverBwUsedSubUnits[idx];
    }

    /**
     * Inserts unthrottled, priority-group by priority-group (descending):
     * <ol>
     *   <li><b>Defragmentation pass:</b> fill matching-kind partitions in the group that already hold {@code key}.</li>
     *   <li><b>Free-space pass:</b> distribute the remainder to matching-kind partitions in the group that do not hold {@code key}.</li>
     * </ol>
     * Because the two passes within each priority group operate on strictly disjoint partition sets,
     * {@code simulate == true} computes the exact total storable amount without double-counting any partition.
     */
    public long insert(long key, long amount, boolean simulate) {
        if (key == ResourceKey.EMPTY || amount <= 0L) {
            return 0L;
        }
        byte kind = ResourceKey.kindOf(key);
        if (kind == 0 || this.count == 0) {
            return 0L;
        }

        long remaining = amount;
        final StoragePartition[] parts = this.partitions;
        final int n = this.count;

        int runStart = 0;
        while (runStart < n) {
            int runPrio = parts[runStart].getPriority();
            int runEnd = runStart + 1;
            while (runEnd < n && parts[runEnd].getPriority() == runPrio) {
                runEnd++;
            }

            for (int i = runStart; i < runEnd; i++) {
                StoragePartition p = parts[i];
                if (p.getResourceKind() == kind && p.getAmount(key) > 0L) {
                    long inserted = p.insert(key, remaining, simulate);
                    remaining -= inserted;
                    if (remaining == 0L) {
                        return amount;
                    }
                }
            }

            for (int i = runStart; i < runEnd; i++) {
                StoragePartition p = parts[i];
                if (p.getResourceKind() == kind && p.getAmount(key) == 0L) {
                    long inserted = p.insert(key, remaining, simulate);
                    remaining -= inserted;
                    if (remaining == 0L) {
                        return amount;
                    }
                }
            }

            runStart = runEnd;
        }

        return amount - remaining;
    }

    /**
     * Inserts using priority-grouped defrag-then-free order while enforcing per-server bandwidth
     * budgets configured via {@link #configureServerBandwidth(long, long)}. Unregistered servers,
     * {@code serverModuleId == 0L}, and capacity {@link Long#MAX_VALUE} are unthrottled.
     */
    public long insertThrottled(long key, long amount, boolean simulate) {
        if (key == ResourceKey.EMPTY || amount <= 0L) {
            return 0L;
        }
        byte kind = ResourceKey.kindOf(key);
        if (kind == 0 || this.count == 0) {
            return 0L;
        }

        long unitCost = ResourceKind.bandwidthUnitsFor(kind, 1L);
        if (simulate && this.serverCount > 0) {
            System.arraycopy(this.serverBwUsedSubUnits, 0, this.simServerBwUsedSubUnits, 0, this.serverCount);
        }
        final long[] activeUsed = simulate ? this.simServerBwUsedSubUnits : this.serverBwUsedSubUnits;

        long remaining = amount;
        final StoragePartition[] parts = this.partitions;
        final int n = this.count;

        int runStart = 0;
        while (runStart < n) {
            int runPrio = parts[runStart].getPriority();
            int runEnd = runStart + 1;
            while (runEnd < n && parts[runEnd].getPriority() == runPrio) {
                runEnd++;
            }

            for (int i = runStart; i < runEnd; i++) {
                StoragePartition p = parts[i];
                if (p.getResourceKind() == kind && p.getAmount(key) > 0L) {
                    remaining -= insertIntoPartitionThrottled(p, key, remaining, unitCost, activeUsed, simulate);
                    if (remaining == 0L) {
                        return amount;
                    }
                }
            }

            for (int i = runStart; i < runEnd; i++) {
                StoragePartition p = parts[i];
                if (p.getResourceKind() == kind && p.getAmount(key) == 0L) {
                    remaining -= insertIntoPartitionThrottled(p, key, remaining, unitCost, activeUsed, simulate);
                    if (remaining == 0L) {
                        return amount;
                    }
                }
            }

            runStart = runEnd;
        }

        return amount - remaining;
    }

    public long extract(long key, long amount, boolean simulate) {
        if (key == ResourceKey.EMPTY || amount <= 0L) {
            return 0L;
        }
        byte kind = ResourceKey.kindOf(key);
        if (kind == 0 || this.count == 0) {
            return 0L;
        }

        long remaining = amount;
        final StoragePartition[] parts = this.partitions;
        final int n = this.count;
        for (int i = 0; i < n; i++) {
            StoragePartition p = parts[i];
            if (p.getResourceKind() == kind) {
                long extracted = p.extract(key, remaining, simulate);
                remaining -= extracted;
                if (remaining == 0L) {
                    return amount;
                }
            }
        }
        return amount - remaining;
    }

    /**
     * Extracts in descending priority order while enforcing per-server bandwidth budgets configured
     * via {@link #configureServerBandwidth(long, long)}. Unregistered servers,
     * {@code serverModuleId == 0L}, and capacity {@link Long#MAX_VALUE} are unthrottled.
     */
    public long extractThrottled(long key, long amount, boolean simulate) {
        if (key == ResourceKey.EMPTY || amount <= 0L) {
            return 0L;
        }
        byte kind = ResourceKey.kindOf(key);
        if (kind == 0 || this.count == 0) {
            return 0L;
        }

        long unitCost = ResourceKind.bandwidthUnitsFor(kind, 1L);
        if (simulate && this.serverCount > 0) {
            System.arraycopy(this.serverBwUsedSubUnits, 0, this.simServerBwUsedSubUnits, 0, this.serverCount);
        }
        final long[] activeUsed = simulate ? this.simServerBwUsedSubUnits : this.serverBwUsedSubUnits;

        long remaining = amount;
        final StoragePartition[] parts = this.partitions;
        final int n = this.count;
        for (int i = 0; i < n; i++) {
            StoragePartition p = parts[i];
            if (p.getResourceKind() == kind) {
                long serverId = p.getServerModuleId();
                int srvIdx = (serverId == 0L || this.serverCount == 0) ? -1 : findServerIndex(serverId);
                long attempt = remaining;
                boolean throttled = false;
                if (srvIdx >= 0) {
                    long capSub = this.serverBwCapacitySubUnits[srvIdx];
                    if (capSub != Long.MAX_VALUE) {
                        long availSub = Math.max(0L, capSub - activeUsed[srvIdx]);
                        long availUnits = availSub / unitCost;
                        if (availUnits == 0L) {
                            continue;
                        }
                        if (availUnits < attempt) {
                            attempt = availUnits;
                        }
                        throttled = true;
                    }
                }
                long extracted = p.extract(key, attempt, simulate);
                if (extracted > 0L) {
                    if (throttled) {
                        activeUsed[srvIdx] += extracted * unitCost;
                    }
                    remaining -= extracted;
                    if (remaining == 0L) {
                        return amount;
                    }
                }
            }
        }
        return amount - remaining;
    }

    private long insertIntoPartitionThrottled(
            StoragePartition p,
            long key,
            long remaining,
            long unitCost,
            long[] activeUsed,
            boolean simulate
    ) {
        long serverId = p.getServerModuleId();
        int srvIdx = (serverId == 0L || this.serverCount == 0) ? -1 : findServerIndex(serverId);
        long attempt = remaining;
        boolean throttled = false;
        if (srvIdx >= 0) {
            long capSub = this.serverBwCapacitySubUnits[srvIdx];
            if (capSub != Long.MAX_VALUE) {
                long availSub = Math.max(0L, capSub - activeUsed[srvIdx]);
                long availUnits = availSub / unitCost;
                if (availUnits == 0L) {
                    return 0L;
                }
                if (availUnits < attempt) {
                    attempt = availUnits;
                }
                throttled = true;
            }
        }
        long inserted = p.insert(key, attempt, simulate);
        if (inserted > 0L && throttled) {
            activeUsed[srvIdx] += inserted * unitCost;
        }
        return inserted;
    }

    private int findServerIndex(long serverModuleId) {
        if (serverModuleId == 0L) {
            return -1;
        }
        final long[] ids = this.serverIds;
        final int n = this.serverCount;
        for (int i = 0; i < n; i++) {
            if (ids[i] == serverModuleId) {
                return i;
            }
        }
        return -1;
    }

    public long getAmount(long key) {
        if (key == ResourceKey.EMPTY) {
            return 0L;
        }
        byte kind = ResourceKey.kindOf(key);
        if (kind == 0 || this.count == 0) {
            return 0L;
        }

        long total = 0L;
        final StoragePartition[] parts = this.partitions;
        final int n = this.count;
        for (int i = 0; i < n; i++) {
            StoragePartition p = parts[i];
            if (p.getResourceKind() == kind) {
                total = saturatingAdd(total, p.getAmount(key));
            }
        }
        return total;
    }

    public long getTotalCapacity(byte kind) {
        if (kind == 0 || this.count == 0) {
            return 0L;
        }
        long total = 0L;
        final StoragePartition[] parts = this.partitions;
        final int n = this.count;
        for (int i = 0; i < n; i++) {
            StoragePartition p = parts[i];
            if (p.getResourceKind() == kind) {
                total = saturatingAdd(total, p.getCapacity());
            }
        }
        return total;
    }

    public long getTotalUsed(byte kind) {
        if (kind == 0 || this.count == 0) {
            return 0L;
        }
        long total = 0L;
        final StoragePartition[] parts = this.partitions;
        final int n = this.count;
        for (int i = 0; i < n; i++) {
            StoragePartition p = parts[i];
            if (p.getResourceKind() == kind) {
                total = saturatingAdd(total, p.getUsedAmount());
            }
        }
        return total;
    }

    public int getPartitionCount() {
        return this.count;
    }

    public StoragePartition getPartition(long partitionId) {
        final StoragePartition[] parts = this.partitions;
        final int n = this.count;
        for (int i = 0; i < n; i++) {
            StoragePartition p = parts[i];
            if (p.getPartitionId() == partitionId) {
                return p;
            }
        }
        return null;
    }

    public StoragePartition getPartitionAt(int index) {
        if (index < 0 || index >= this.count) {
            throw new IndexOutOfBoundsException("Index " + index + " out of bounds for length " + this.count);
        }
        return this.partitions[index];
    }

    public void forEach(EntryVisitor visitor) {
        Objects.requireNonNull(visitor, "visitor");
        final StoragePartition[] parts = this.partitions;
        final int n = this.count;
        for (int i = 0; i < n; i++) {
            parts[i].forEach(visitor);
        }
    }

    public void forEach(byte kind, EntryVisitor visitor) {
        Objects.requireNonNull(visitor, "visitor");
        if (kind == 0) {
            return;
        }
        final StoragePartition[] parts = this.partitions;
        final int n = this.count;
        for (int i = 0; i < n; i++) {
            StoragePartition p = parts[i];
            if (p.getResourceKind() == kind) {
                p.forEach(visitor);
            }
        }
    }

    /**
     * Iterates allocation-free over all entries across mounted partitions matching {@code kind},
     * or across all partitions when {@code kind == 0}.
     */
    public void forEachEntry(byte kind, EntryVisitor visitor) {
        Objects.requireNonNull(visitor, "visitor");
        final StoragePartition[] parts = this.partitions;
        final int n = this.count;
        if (kind == 0) {
            for (int i = 0; i < n; i++) {
                parts[i].forEach(visitor);
            }
            return;
        }
        for (int i = 0; i < n; i++) {
            StoragePartition p = parts[i];
            if (p.getResourceKind() == kind) {
                p.forEach(visitor);
            }
        }
    }

    private static long saturatingAdd(long a, long b) {
        long sum = a + b;
        return (sum < 0L) ? Long.MAX_VALUE : sum;
    }
}
