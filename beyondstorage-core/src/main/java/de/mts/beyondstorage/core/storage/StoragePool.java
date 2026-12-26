package de.mts.beyondstorage.core.storage;

import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.hsm.HsmTieringEngine;
import de.mts.beyondstorage.core.storage.hsm.StorageLayerRole;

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
    private static final int MIN_HASH_CAPACITY = 16;
    private static final int BW_HISTORY_WINDOW = 20;

    private final HsmTieringEngine hsmEngine = new HsmTieringEngine(this);
    private boolean hasHsmAssignedPartitions;

    private StoragePartition[] partitions;
    private int[] partitionServerIdx;
    private int count;

    // Primitive open-addressing hash table: partitionId -> (index in partitions) + 1 (0 = empty slot).
    private long[] partIdKeys;
    private int[] partSlotPlusOne;
    private int partHashMask;

    private long[] serverIds;
    private long[] serverBwCapacitySubUnits;
    private long[] serverBwUsedSubUnits;
    private long[] simServerBwUsedSubUnits;
    private long[] serverBwLastTickUsedSubUnits;
    private long[] serverBwRollingSum20;
    private long[] serverBwHistory20;
    private int bwHistoryCursor;
    private int serverCount;

    // Primitive open-addressing hash table: serverModuleId -> (index in serverIds) + 1 (0 = empty slot).
    private long[] srvIdKeys;
    private int[] srvSlotPlusOne;
    private int srvHashMask;

    public StoragePool() {
        this(DEFAULT_INITIAL_CAPACITY);
    }

    public StoragePool(int initialCapacity) {
        if (initialCapacity <= 0) {
            throw new IllegalArgumentException("initialCapacity must be > 0: " + initialCapacity);
        }
        this.partitions = new StoragePartition[initialCapacity];
        this.partitionServerIdx = new int[initialCapacity];
        Arrays.fill(this.partitionServerIdx, -1);

        int partHashCap = hashTableCapacityFor(initialCapacity);
        this.partIdKeys = new long[partHashCap];
        this.partSlotPlusOne = new int[partHashCap];
        this.partHashMask = partHashCap - 1;

        int serverCap = Math.max(DEFAULT_SERVER_CAPACITY, initialCapacity);
        this.serverIds = new long[serverCap];
        this.serverBwCapacitySubUnits = new long[serverCap];
        this.serverBwUsedSubUnits = new long[serverCap];
        this.simServerBwUsedSubUnits = new long[serverCap];
        this.serverBwLastTickUsedSubUnits = new long[serverCap];
        this.serverBwRollingSum20 = new long[serverCap];
        this.serverBwHistory20 = new long[serverCap * BW_HISTORY_WINDOW];

        int srvHashCap = hashTableCapacityFor(serverCap);
        this.srvIdKeys = new long[srvHashCap];
        this.srvSlotPlusOne = new int[srvHashCap];
        this.srvHashMask = srvHashCap - 1;
    }

    public HsmTieringEngine getHsmEngine() {
        return this.hsmEngine;
    }

    public boolean hasHsmAssignedPartitions() {
        return this.hasHsmAssignedPartitions;
    }

    /**
     * Recomputes whether any currently mounted partition carries an explicit HSM layer role.
     * Call after changing {@link StoragePartition#setLayerRole(StorageLayerRole, boolean)} directly.
     */
    public void refreshHsmAssignedFlag() {
        boolean any = false;
        final StoragePartition[] parts = this.partitions;
        for (int i = 0, n = this.count; i < n; i++) {
            if (parts[i].getLayerRoleCode() != StorageLayerRole.UNASSIGNED_CODE) {
                any = true;
                break;
            }
        }
        this.hasHsmAssignedPartitions = any;
    }

    /**
     * Mounts a partition if its {@code partitionId} is not already mounted, keeping partitions
     * sorted in stable descending {@code priority} order.
     *
     * @return {@code true} if mounted, {@code false} if a partition with the same ID already exists.
     */
    public boolean mount(StoragePartition partition) {
        Objects.requireNonNull(partition, "partition");
        long partitionId = partition.getPartitionId();
        if (findPartitionIndex(partitionId) >= 0) {
            return false;
        }
        if (this.count == this.partitions.length) {
            int newCap = this.partitions.length << 1;
            this.partitions = Arrays.copyOf(this.partitions, newCap);
            this.partitionServerIdx = Arrays.copyOf(this.partitionServerIdx, newCap);
            ensurePartitionHashCapacity(newCap);
        }
        int prio = partition.getPriority();
        int idx = this.count;
        for (int i = 0; i < this.count; i++) {
            if (this.partitions[i].getPriority() < prio) {
                idx = i;
                break;
            }
        }
        int srvIdx = findServerIndex(partition.getServerModuleId());
        if (idx < this.count) {
            int moved = this.count - idx;
            System.arraycopy(this.partitions, idx, this.partitions, idx + 1, moved);
            System.arraycopy(this.partitionServerIdx, idx, this.partitionServerIdx, idx + 1, moved);
            this.partitions[idx] = partition;
            this.partitionServerIdx[idx] = srvIdx;
            this.count++;
            rebuildPartitionIndex();
        } else {
            this.partitions[idx] = partition;
            this.partitionServerIdx[idx] = srvIdx;
            this.count++;
            putPartitionIndex(partitionId, idx);
        }
        if (partition.getLayerRoleCode() != StorageLayerRole.UNASSIGNED_CODE) {
            this.hasHsmAssignedPartitions = true;
        }
        return true;
    }

    /**
     * Re-sorts mounted partitions in place in stable descending {@code priority} order with zero allocations.
     */
    public void refreshPriorityOrder() {
        final StoragePartition[] parts = this.partitions;
        final int[] srvIndices = this.partitionServerIdx;
        final int n = this.count;
        boolean movedAny = false;
        for (int i = 1; i < n; i++) {
            StoragePartition current = parts[i];
            int currentPrio = current.getPriority();
            int j = i - 1;
            if (parts[j].getPriority() < currentPrio) {
                movedAny = true;
                while (j >= 0 && parts[j].getPriority() < currentPrio) {
                    parts[j + 1] = parts[j];
                    srvIndices[j + 1] = srvIndices[j];
                    j--;
                }
                parts[j + 1] = current;
            }
            srvIndices[j + 1] = findServerIndex(current.getServerModuleId());
        }
        if (n > 0) {
            srvIndices[0] = findServerIndex(parts[0].getServerModuleId());
        }
        if (movedAny) {
            rebuildPartitionIndex();
        }
    }

    /**
     * Unmounts and returns the partition with the given {@code partitionId}, or {@code null} if absent.
     * The partition's internal data remains completely intact for later re-mounting.
     */
    public StoragePartition unmount(long partitionId) {
        int i = findPartitionIndex(partitionId);
        if (i < 0) {
            return null;
        }
        final StoragePartition[] parts = this.partitions;
        final int[] srvIndices = this.partitionServerIdx;
        final int n = this.count;
        StoragePartition removed = parts[i];
        int moved = n - i - 1;
        if (moved > 0) {
            System.arraycopy(parts, i + 1, parts, i, moved);
            System.arraycopy(srvIndices, i + 1, srvIndices, i, moved);
        }
        int last = --this.count;
        parts[last] = null;
        srvIndices[last] = -1;
        rebuildPartitionIndex();
        if (this.hasHsmAssignedPartitions && removed.getLayerRoleCode() != StorageLayerRole.UNASSIGNED_CODE) {
            refreshHsmAssignedFlag();
        }
        return removed;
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
            this.serverBwLastTickUsedSubUnits = Arrays.copyOf(this.serverBwLastTickUsedSubUnits, newSize);
            this.serverBwRollingSum20 = Arrays.copyOf(this.serverBwRollingSum20, newSize);
            this.serverBwHistory20 = Arrays.copyOf(this.serverBwHistory20, newSize * BW_HISTORY_WINDOW);
            ensureServerHashCapacity(newSize);
        }
        int next = this.serverCount++;
        this.serverIds[next] = serverModuleId;
        this.serverBwCapacitySubUnits[next] = cap;
        this.serverBwUsedSubUnits[next] = 0L;
        this.simServerBwUsedSubUnits[next] = 0L;
        this.serverBwLastTickUsedSubUnits[next] = 0L;
        this.serverBwRollingSum20[next] = 0L;
        int histBase = next * BW_HISTORY_WINDOW;
        Arrays.fill(this.serverBwHistory20, histBase, histBase + BW_HISTORY_WINDOW, 0L);
        putServerIndex(serverModuleId, next);

        // Bind any already-mounted partitions belonging to this newly registered server.
        final StoragePartition[] parts = this.partitions;
        final int[] pSrv = this.partitionServerIdx;
        for (int i = 0, n = this.count; i < n; i++) {
            if (parts[i].getServerModuleId() == serverModuleId) {
                pSrv[i] = next;
            }
        }
    }

    /**
     * Latches finished-tick per-server drive bandwidth usage into 20-tick rolling history before
     * resetting consumed per-server bandwidth counters for the start of a new tick.
     */
    public void resetServerBandwidthTick() {
        final int n = this.serverCount;
        final int cur = this.bwHistoryCursor;
        if (n > 0) {
            final long[] usedArr = this.serverBwUsedSubUnits;
            final long[] lastArr = this.serverBwLastTickUsedSubUnits;
            final long[] sumArr = this.serverBwRollingSum20;
            final long[] histArr = this.serverBwHistory20;
            for (int i = 0; i < n; i++) {
                long used = usedArr[i];
                lastArr[i] = used;
                int slot = i * BW_HISTORY_WINDOW + cur;
                long evicted = histArr[slot];
                histArr[slot] = used;
                sumArr[i] += used - evicted;
                usedArr[i] = 0L;
            }
        }
        int nextCur = cur + 1;
        this.bwHistoryCursor = (nextCur >= BW_HISTORY_WINDOW) ? 0 : nextCur;
    }

    /**
     * Clears all registered per-server bandwidth entries without shrinking backing arrays.
     */
    public void clearServerBandwidths() {
        if (this.serverCount > 0) {
            int active = this.serverCount;
            Arrays.fill(this.serverBwUsedSubUnits, 0, active, 0L);
            Arrays.fill(this.simServerBwUsedSubUnits, 0, active, 0L);
            Arrays.fill(this.serverBwLastTickUsedSubUnits, 0, active, 0L);
            Arrays.fill(this.serverBwRollingSum20, 0, active, 0L);
            Arrays.fill(this.serverBwHistory20, 0, active * BW_HISTORY_WINDOW, 0L);
            Arrays.fill(this.srvSlotPlusOne, 0);
            if (this.count > 0) {
                Arrays.fill(this.partitionServerIdx, 0, this.count, -1);
            }
        }
        this.bwHistoryCursor = 0;
        this.serverCount = 0;
    }

    public int getServerCount() {
        return this.serverCount;
    }

    /**
     * O(1) lookup returning the dense server slot index {@code [0, serverCount)} for a registered
     * {@code serverModuleId}, or {@code -1} if unregistered.
     */
    public int getServerIndex(long serverModuleId) {
        return findServerIndex(serverModuleId);
    }

    public long getServerBandwidthCapacitySubUnits(long serverModuleId) {
        int idx = findServerIndex(serverModuleId);
        return idx < 0 ? Long.MAX_VALUE : this.serverBwCapacitySubUnits[idx];
    }

    public long getServerBandwidthUsedSubUnits(long serverModuleId) {
        int idx = findServerIndex(serverModuleId);
        return idx < 0 ? 0L : this.serverBwUsedSubUnits[idx];
    }

    public long getServerDriveBwCapacitySubUnits(long serverModuleId) {
        int idx = findServerIndex(serverModuleId);
        if (idx < 0) {
            return 0L;
        }
        long cap = this.serverBwCapacitySubUnits[idx];
        return (cap == Long.MAX_VALUE) ? 0L : cap;
    }

    public long getServerDriveBwLastTickUsedSubUnits(long serverModuleId) {
        int idx = findServerIndex(serverModuleId);
        return idx < 0 ? 0L : this.serverBwLastTickUsedSubUnits[idx];
    }

    public long getServerDriveBwRollingAvgSubUnitsPerTick(long serverModuleId) {
        int idx = findServerIndex(serverModuleId);
        return idx < 0 ? 0L : (this.serverBwRollingSum20[idx] / BW_HISTORY_WINDOW);
    }

    public long getServerDriveBwEffectiveSubUnitsPerTick(long serverModuleId) {
        int idx = findServerIndex(serverModuleId);
        if (idx < 0) {
            return 0L;
        }
        long used = this.serverBwUsedSubUnits[idx];
        long last = this.serverBwLastTickUsedSubUnits[idx];
        long avg = this.serverBwRollingSum20[idx] / BW_HISTORY_WINDOW;
        return Math.max(used, Math.max(last, avg));
    }

    public long getTotalDriveBwCapacitySubUnits() {
        long total = 0L;
        final long[] caps = this.serverBwCapacitySubUnits;
        final int n = this.serverCount;
        for (int i = 0; i < n; i++) {
            long cap = caps[i];
            if (cap > 0L && cap != Long.MAX_VALUE) {
                total = saturatingAdd(total, cap);
            }
        }
        return total;
    }

    public long getTotalDriveBwLastTickUsedSubUnits() {
        long total = 0L;
        final long[] lastArr = this.serverBwLastTickUsedSubUnits;
        final int n = this.serverCount;
        for (int i = 0; i < n; i++) {
            total = saturatingAdd(total, lastArr[i]);
        }
        return total;
    }

    public long getTotalDriveBwRollingAvgSubUnitsPerTick() {
        long total = 0L;
        final long[] sums = this.serverBwRollingSum20;
        final int n = this.serverCount;
        for (int i = 0; i < n; i++) {
            total = saturatingAdd(total, sums[i] / BW_HISTORY_WINDOW);
        }
        return total;
    }

    public long getTotalDriveBwEffectiveSubUnitsPerTick() {
        long total = 0L;
        final long[] usedArr = this.serverBwUsedSubUnits;
        final long[] lastArr = this.serverBwLastTickUsedSubUnits;
        final long[] sums = this.serverBwRollingSum20;
        final int n = this.serverCount;
        for (int i = 0; i < n; i++) {
            long eff = Math.max(usedArr[i], Math.max(lastArr[i], sums[i] / BW_HISTORY_WINDOW));
            total = saturatingAdd(total, eff);
        }
        return total;
    }

    public long getRemainingServerBandwidthUnits(long serverModuleId, long unitCost) {
        if (serverModuleId == 0L || unitCost <= 0L) {
            return Long.MAX_VALUE;
        }
        int idx = findServerIndex(serverModuleId);
        if (idx < 0) {
            return Long.MAX_VALUE;
        }
        long cap = this.serverBwCapacitySubUnits[idx];
        if (cap == Long.MAX_VALUE) {
            return Long.MAX_VALUE;
        }
        return Math.max(0L, cap - this.serverBwUsedSubUnits[idx]) / unitCost;
    }

    public void consumeServerBandwidthSubUnits(long serverModuleId, long subUnits) {
        if (subUnits <= 0L || serverModuleId == 0L) {
            return;
        }
        int idx = findServerIndex(serverModuleId);
        if (idx < 0 || this.serverBwCapacitySubUnits[idx] == Long.MAX_VALUE) {
            return;
        }
        this.serverBwUsedSubUnits[idx] = saturatingAdd(this.serverBwUsedSubUnits[idx], subUnits);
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
        if (this.hasHsmAssignedPartitions) {
            return this.hsmEngine.writeAcrossNetwork(key, amount, false, simulate);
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
                if (p.getResourceKind() == kind && p.getRemainingCapacity() > 0L && p.getAmount(key) > 0L) {
                    long inserted = p.insert(key, remaining, simulate);
                    remaining -= inserted;
                    if (remaining == 0L) {
                        return amount;
                    }
                }
            }

            for (int i = runStart; i < runEnd; i++) {
                StoragePartition p = parts[i];
                if (p.getResourceKind() == kind && p.getRemainingCapacity() > 0L && p.getAmount(key) == 0L) {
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
        if (this.hasHsmAssignedPartitions) {
            return this.hsmEngine.writeAcrossNetwork(key, amount, true, simulate);
        }

        long unitCost = ResourceKind.bandwidthUnitsFor(kind, 1L);
        if (simulate && this.serverCount > 0) {
            System.arraycopy(this.serverBwUsedSubUnits, 0, this.simServerBwUsedSubUnits, 0, this.serverCount);
        }
        final long[] activeUsed = simulate ? this.simServerBwUsedSubUnits : this.serverBwUsedSubUnits;
        final long[] caps = this.serverBwCapacitySubUnits;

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
                if (p.getResourceKind() != kind || p.getRemainingCapacity() <= 0L) {
                    continue;
                }
                int srvIdx = resolvePartitionServerIndex(i, p);
                long attempt = remaining;
                boolean throttled = false;
                if (srvIdx >= 0) {
                    long capSub = caps[srvIdx];
                    if (capSub != Long.MAX_VALUE) {
                        long availUnits = Math.max(0L, capSub - activeUsed[srvIdx]) / unitCost;
                        if (availUnits == 0L) {
                            continue;
                        }
                        if (availUnits < attempt) {
                            attempt = availUnits;
                        }
                        throttled = true;
                    }
                }
                if (p.getAmount(key) > 0L) {
                    long inserted = p.insert(key, attempt, simulate);
                    if (inserted > 0L) {
                        if (throttled) {
                            activeUsed[srvIdx] += inserted * unitCost;
                        }
                        remaining -= inserted;
                        if (remaining == 0L) {
                            return amount;
                        }
                    }
                }
            }

            for (int i = runStart; i < runEnd; i++) {
                StoragePartition p = parts[i];
                if (p.getResourceKind() != kind || p.getRemainingCapacity() <= 0L) {
                    continue;
                }
                int srvIdx = resolvePartitionServerIndex(i, p);
                long attempt = remaining;
                boolean throttled = false;
                if (srvIdx >= 0) {
                    long capSub = caps[srvIdx];
                    if (capSub != Long.MAX_VALUE) {
                        long availUnits = Math.max(0L, capSub - activeUsed[srvIdx]) / unitCost;
                        if (availUnits == 0L) {
                            continue;
                        }
                        if (availUnits < attempt) {
                            attempt = availUnits;
                        }
                        throttled = true;
                    }
                }
                if (p.getAmount(key) == 0L) {
                    long inserted = p.insert(key, attempt, simulate);
                    if (inserted > 0L) {
                        if (throttled) {
                            activeUsed[srvIdx] += inserted * unitCost;
                        }
                        remaining -= inserted;
                        if (remaining == 0L) {
                            return amount;
                        }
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
        if (this.hasHsmAssignedPartitions) {
            return this.hsmEngine.readAcrossNetwork(key, amount, false, simulate);
        }

        long remaining = amount;
        final StoragePartition[] parts = this.partitions;
        final int n = this.count;
        for (int i = 0; i < n; i++) {
            StoragePartition p = parts[i];
            if (p.getResourceKind() == kind && p.getUsedAmount() > 0L) {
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
        if (this.hasHsmAssignedPartitions) {
            return this.hsmEngine.readAcrossNetwork(key, amount, true, simulate);
        }

        long unitCost = ResourceKind.bandwidthUnitsFor(kind, 1L);
        if (simulate && this.serverCount > 0) {
            System.arraycopy(this.serverBwUsedSubUnits, 0, this.simServerBwUsedSubUnits, 0, this.serverCount);
        }
        final long[] activeUsed = simulate ? this.simServerBwUsedSubUnits : this.serverBwUsedSubUnits;
        final long[] caps = this.serverBwCapacitySubUnits;

        long remaining = amount;
        final StoragePartition[] parts = this.partitions;
        final int n = this.count;
        for (int i = 0; i < n; i++) {
            StoragePartition p = parts[i];
            if (p.getResourceKind() == kind && p.getUsedAmount() > 0L) {
                int srvIdx = resolvePartitionServerIndex(i, p);
                long attempt = remaining;
                boolean throttled = false;
                if (srvIdx >= 0) {
                    long capSub = caps[srvIdx];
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

    private int resolvePartitionServerIndex(int partIdx, StoragePartition p) {
        long serverId = p.getServerModuleId();
        if (serverId == 0L || this.serverCount == 0) {
            return -1;
        }
        int cached = this.partitionServerIdx[partIdx];
        if (cached >= 0 && cached < this.serverCount && this.serverIds[cached] == serverId) {
            return cached;
        }
        int resolved = findServerIndex(serverId);
        this.partitionServerIdx[partIdx] = resolved;
        return resolved;
    }

    private int findPartitionIndex(long partitionId) {
        if (this.count == 0) {
            return -1;
        }
        final long[] keys = this.partIdKeys;
        final int[] slots = this.partSlotPlusOne;
        final int mask = this.partHashMask;
        int slot = mixSlot(partitionId, mask);
        while (true) {
            int sPlusOne = slots[slot];
            if (sPlusOne == 0) {
                return -1;
            }
            if (keys[slot] == partitionId) {
                return sPlusOne - 1;
            }
            slot = (slot + 1) & mask;
        }
    }

    private void putPartitionIndex(long partitionId, int partitionIdx) {
        final long[] keys = this.partIdKeys;
        final int[] slots = this.partSlotPlusOne;
        final int mask = this.partHashMask;
        int slot = mixSlot(partitionId, mask);
        while (slots[slot] != 0) {
            if (keys[slot] == partitionId) {
                slots[slot] = partitionIdx + 1;
                return;
            }
            slot = (slot + 1) & mask;
        }
        keys[slot] = partitionId;
        slots[slot] = partitionIdx + 1;
    }

    private void rebuildPartitionIndex() {
        Arrays.fill(this.partSlotPlusOne, 0);
        final StoragePartition[] parts = this.partitions;
        for (int i = 0, n = this.count; i < n; i++) {
            putPartitionIndex(parts[i].getPartitionId(), i);
        }
    }

    private void ensurePartitionHashCapacity(int partitionArrayCap) {
        int needed = hashTableCapacityFor(partitionArrayCap);
        if (needed > this.partIdKeys.length) {
            this.partIdKeys = new long[needed];
            this.partSlotPlusOne = new int[needed];
            this.partHashMask = needed - 1;
            rebuildPartitionIndex();
        }
    }

    private int findServerIndex(long serverModuleId) {
        if (serverModuleId == 0L || this.serverCount == 0) {
            return -1;
        }
        final long[] keys = this.srvIdKeys;
        final int[] slots = this.srvSlotPlusOne;
        final int mask = this.srvHashMask;
        int slot = mixSlot(serverModuleId, mask);
        while (true) {
            int sPlusOne = slots[slot];
            if (sPlusOne == 0) {
                return -1;
            }
            if (keys[slot] == serverModuleId) {
                return sPlusOne - 1;
            }
            slot = (slot + 1) & mask;
        }
    }

    private void putServerIndex(long serverModuleId, int serverIdx) {
        final long[] keys = this.srvIdKeys;
        final int[] slots = this.srvSlotPlusOne;
        final int mask = this.srvHashMask;
        int slot = mixSlot(serverModuleId, mask);
        while (slots[slot] != 0) {
            if (keys[slot] == serverModuleId) {
                slots[slot] = serverIdx + 1;
                return;
            }
            slot = (slot + 1) & mask;
        }
        keys[slot] = serverModuleId;
        slots[slot] = serverIdx + 1;
    }

    private void ensureServerHashCapacity(int serverArrayCap) {
        int needed = hashTableCapacityFor(serverArrayCap);
        if (needed > this.srvIdKeys.length) {
            this.srvIdKeys = new long[needed];
            this.srvSlotPlusOne = new int[needed];
            this.srvHashMask = needed - 1;
            final long[] ids = this.serverIds;
            for (int i = 0, n = this.serverCount; i < n; i++) {
                putServerIndex(ids[i], i);
            }
        }
    }

    private static int hashTableCapacityFor(int maxElements) {
        int target = Math.max(MIN_HASH_CAPACITY, maxElements << 1);
        int highest = Integer.highestOneBit(target - 1);
        int pow2 = (highest <= 0) ? MIN_HASH_CAPACITY : (highest << 1);
        return Math.max(MIN_HASH_CAPACITY, pow2);
    }

    private static int mixSlot(long id, int mask) {
        long h = id * 0x9E3779B97F4A7C15L;
        h ^= (h >>> 32);
        h ^= (h >>> 16);
        return ((int) h) & mask;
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
            if (p.getResourceKind() == kind && p.getUsedAmount() > 0L) {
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

    public long getServerStorageUsed(long serverModuleId) {
        if (serverModuleId == 0L || this.count == 0) {
            return 0L;
        }
        long total = 0L;
        final StoragePartition[] parts = this.partitions;
        final int n = this.count;
        for (int i = 0; i < n; i++) {
            StoragePartition p = parts[i];
            if (p.getServerModuleId() == serverModuleId) {
                total = saturatingAdd(total, p.getUsedAmount());
            }
        }
        return total;
    }

    public long getServerStorageCapacity(long serverModuleId) {
        if (serverModuleId == 0L || this.count == 0) {
            return 0L;
        }
        long total = 0L;
        final StoragePartition[] parts = this.partitions;
        final int n = this.count;
        for (int i = 0; i < n; i++) {
            StoragePartition p = parts[i];
            if (p.getServerModuleId() == serverModuleId) {
                total = saturatingAdd(total, p.getCapacity());
            }
        }
        return total;
    }

    /**
     * Aggregates used and total storage capacity across all mounted partitions in a single
     * {@code O(P)} pass, indexed by {@link #getServerIndex(long)} {@code [0, serverCount)}.
     *
     * <p>Zero heap allocations when caller supplies pre-sized {@code long[]} buffers.
     */
    public void aggregateAllServerStorage(long[] outUsedByServerIdx, long[] outCapacityByServerIdx) {
        Objects.requireNonNull(outUsedByServerIdx, "outUsedByServerIdx");
        Objects.requireNonNull(outCapacityByServerIdx, "outCapacityByServerIdx");
        int limit = Math.min(this.serverCount, Math.min(outUsedByServerIdx.length, outCapacityByServerIdx.length));
        if (limit <= 0) {
            return;
        }
        Arrays.fill(outUsedByServerIdx, 0, limit, 0L);
        Arrays.fill(outCapacityByServerIdx, 0, limit, 0L);
        final StoragePartition[] parts = this.partitions;
        final int n = this.count;
        for (int i = 0; i < n; i++) {
            StoragePartition p = parts[i];
            int srvIdx = resolvePartitionServerIndex(i, p);
            if (srvIdx >= 0 && srvIdx < limit) {
                outUsedByServerIdx[srvIdx] = saturatingAdd(outUsedByServerIdx[srvIdx], p.getUsedAmount());
                outCapacityByServerIdx[srvIdx] = saturatingAdd(outCapacityByServerIdx[srvIdx], p.getCapacity());
            }
        }
    }

    /**
     * Collects up to {@code outKeys.length} distinct non-empty resource keys matching {@code kind}
     * (or all kinds when {@code kind == 0}) in priority order, returning immediately once
     * {@code outKeys} is full. Performs zero heap allocations.
     *
     * @return number of distinct keys written into {@code outKeys[0..returned)}
     */
    public int collectDistinctKeys(byte kind, long[] outKeys) {
        Objects.requireNonNull(outKeys, "outKeys");
        int limit = outKeys.length;
        if (limit == 0 || this.count == 0) {
            return 0;
        }
        int found = 0;
        final StoragePartition[] parts = this.partitions;
        final int n = this.count;
        for (int i = 0; i < n; i++) {
            StoragePartition p = parts[i];
            if (p.getUsedAmount() <= 0L) {
                continue;
            }
            if (kind != 0 && p.getResourceKind() != kind) {
                continue;
            }
            found = p.collectDistinctNonEmptyKeys(outKeys, found);
            if (found >= limit) {
                return found;
            }
        }
        return found;
    }

    public int getPartitionCount() {
        return this.count;
    }

    public StoragePartition getPartition(long partitionId) {
        int idx = findPartitionIndex(partitionId);
        return (idx >= 0) ? this.partitions[idx] : null;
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
