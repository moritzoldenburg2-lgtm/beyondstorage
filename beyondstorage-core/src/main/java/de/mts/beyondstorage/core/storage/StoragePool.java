package de.mts.beyondstorage.core.storage;

import de.mts.beyondstorage.core.resource.ResourceKey;

import java.util.Arrays;
import java.util.Objects;

/**
 * Array-backed aggregator over all currently mounted {@link StoragePartition}s in a network.
 *
 * <p>Avoids {@code ArrayList} iterators and streams in the hot path so steady-state operations
 * perform zero heap allocations.
 */
public final class StoragePool {
    private static final int DEFAULT_INITIAL_CAPACITY = 16;

    private StoragePartition[] partitions;
    private int count;

    public StoragePool() {
        this(DEFAULT_INITIAL_CAPACITY);
    }

    public StoragePool(int initialCapacity) {
        if (initialCapacity <= 0) {
            throw new IllegalArgumentException("initialCapacity must be > 0: " + initialCapacity);
        }
        this.partitions = new StoragePartition[initialCapacity];
    }

    /**
     * Mounts a partition if its {@code partitionId} is not already mounted.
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
        this.partitions[this.count++] = partition;
        return true;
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
     * Inserts using a two-pass strategy:
     * <ol>
     *   <li><b>Defragmentation pass:</b> fill matching-kind partitions that already hold {@code key}.</li>
     *   <li><b>Free-space pass:</b> distribute the remainder to matching-kind partitions that do not hold {@code key}.</li>
     * </ol>
     * Because the two passes operate on strictly disjoint partition sets, {@code simulate == true}
     * computes the exact total storable amount without double-counting any partition.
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

        for (int i = 0; i < n; i++) {
            StoragePartition p = parts[i];
            if (p.getResourceKind() == kind && p.getAmount(key) > 0L) {
                long inserted = p.insert(key, remaining, simulate);
                remaining -= inserted;
                if (remaining == 0L) {
                    return amount;
                }
            }
        }

        for (int i = 0; i < n; i++) {
            StoragePartition p = parts[i];
            if (p.getResourceKind() == kind && p.getAmount(key) == 0L) {
                long inserted = p.insert(key, remaining, simulate);
                remaining -= inserted;
                if (remaining == 0L) {
                    return amount;
                }
            }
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
