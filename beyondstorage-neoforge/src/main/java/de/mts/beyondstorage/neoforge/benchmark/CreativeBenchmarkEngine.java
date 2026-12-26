package de.mts.beyondstorage.neoforge.benchmark;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.network.BandwidthPool;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePool;

/**
 * Allocation-free direct-cable transfer engine for {@code creative_item_pool} (Ingress) and
 * {@code creative_item_drain} (Egress).
 *
 * <p>Intended to be invoked while holding {@code BeyondStorageRuntimeManager}'s simulation lock
 * exclusively so {@link StoragePool} and {@link BandwidthPool} mutations are strictly serialized
 * with network ticks. Never calls package-private {@code BandwidthPool.refund(...)}; instead
 * commits the storage transfer first (clamped to {@code switchLimit}) and then consumes the exact
 * committed {@code transferred * 250L} sub-units from {@link BandwidthPool}.
 */
public final class CreativeBenchmarkEngine {
    public static final long INFINITE_VIRTUAL_STOCK = Integer.MAX_VALUE / 4;
    private static final int SCRATCH_CAPACITY = 32;

    private final long[] scratchKeys = new long[SCRATCH_CAPACITY];
    private int scratchCount;

    private long lastTransferred;
    private byte lastBottleneck = BenchmarkBottleneck.IDLE;

    public long getLastTransferred() {
        return this.lastTransferred;
    }

    public byte getLastBottleneck() {
        return this.lastBottleneck;
    }

    /**
     * Pushes virtual items from a Creative Pool directly into the network {@link StoragePool}.
     */
    public long executeDirectPoolPush(NetworkState network, long itemKey, int maxItemsPerTick) {
        this.lastTransferred = 0L;
        if (network == null) {
            this.lastBottleneck = BenchmarkBottleneck.IDLE;
            return 0L;
        }
        if (!network.getPowerGrid().isPowered()) {
            this.lastBottleneck = BenchmarkBottleneck.NO_POWER;
            return 0L;
        }
        if (network.hasPortDeficit()) {
            this.lastBottleneck = BenchmarkBottleneck.PORT_DEFICIT;
            return 0L;
        }
        if (itemKey == ResourceKey.EMPTY || ResourceKey.kindOf(itemKey) != ResourceKind.ITEM) {
            this.lastBottleneck = BenchmarkBottleneck.IDLE;
            return 0L;
        }

        StoragePool storage = network.getStoragePool();
        BandwidthPool bwPool = network.getBandwidthPool();
        long requested = maxItemsPerTick > 0 ? maxItemsPerTick : INFINITE_VIRTUAL_STOCK;

        // O(1) early-exit check on first partition with free space instead of simulating 536M items across all partitions.
        if (storage.insert(itemKey, 1L, true) <= 0L) {
            this.lastBottleneck = BenchmarkBottleneck.STORAGE_FULL;
            return 0L;
        }

        long switchLimit = bwPool.getRemainingSubUnits() / CoreConstants.ITEM_BANDWIDTH_UNITS;
        if (switchLimit <= 0L) {
            this.lastBottleneck = BenchmarkBottleneck.SWITCH_BW_LIMITED;
            return 0L;
        }

        long attempt = Math.min(requested, switchLimit);
        storage.getHsmEngine().consumeRecentBypassFlag();
        long inserted = storage.insertThrottled(itemKey, attempt, false);
        boolean cacheBypassed = storage.hasHsmAssignedPartitions()
                && storage.getHsmEngine().didLastWriteBypassSaturatedTier0();
        if (inserted > 0L) {
            bwPool.consumeUpTo(inserted * CoreConstants.ITEM_BANDWIDTH_UNITS, BandwidthPool.DIR_INGRESS);
        }
        this.lastTransferred = inserted;

        if (inserted == 0L) {
            this.lastBottleneck = BenchmarkBottleneck.DRIVE_BW_LIMITED;
        } else if (cacheBypassed) {
            this.lastBottleneck = BenchmarkBottleneck.CACHE_SATURATED_BYPASS;
        } else if (maxItemsPerTick > 0 && inserted >= maxItemsPerTick) {
            this.lastBottleneck = BenchmarkBottleneck.RATE_CAPPED;
        } else if (inserted < attempt) {
            this.lastBottleneck = (storage.insert(itemKey, 1L, true) > 0L)
                    ? BenchmarkBottleneck.DRIVE_BW_LIMITED
                    : BenchmarkBottleneck.NOMINAL;
        } else if (switchLimit < requested && storage.insert(itemKey, 1L, true) > 0L) {
            this.lastBottleneck = BenchmarkBottleneck.SWITCH_BW_LIMITED;
        } else {
            this.lastBottleneck = BenchmarkBottleneck.NOMINAL;
        }
        return inserted;
    }

    /**
     * Pulls items from the network {@link StoragePool} into a Creative Drain void.
     * When {@code filterKey == ResourceKey.EMPTY}, operates in Wildcard mode across stored items.
     */
    public long executeDirectDrainPull(NetworkState network, long filterKey, int maxItemsPerTick) {
        this.lastTransferred = 0L;
        if (network == null) {
            this.lastBottleneck = BenchmarkBottleneck.IDLE;
            return 0L;
        }
        if (!network.getPowerGrid().isPowered()) {
            this.lastBottleneck = BenchmarkBottleneck.NO_POWER;
            return 0L;
        }
        if (network.hasPortDeficit()) {
            this.lastBottleneck = BenchmarkBottleneck.PORT_DEFICIT;
            return 0L;
        }

        StoragePool storage = network.getStoragePool();
        BandwidthPool bwPool = network.getBandwidthPool();
        long requested = maxItemsPerTick > 0 ? maxItemsPerTick : INFINITE_VIRTUAL_STOCK;

        if (filterKey != ResourceKey.EMPTY) {
            if (ResourceKey.kindOf(filterKey) != ResourceKind.ITEM) {
                this.lastBottleneck = BenchmarkBottleneck.IDLE;
                return 0L;
            }
            return pullSingleKey(storage, bwPool, filterKey, requested, maxItemsPerTick);
        }

        // Wildcard mode: early-exit deduplicated distinct key collection (stops as soon as 32 keys are found).
        this.scratchCount = storage.collectDistinctKeys(ResourceKind.ITEM, this.scratchKeys);
        if (this.scratchCount == 0) {
            this.lastBottleneck = BenchmarkBottleneck.STORAGE_EMPTY;
            return 0L;
        }

        long initialSwitchLimit = bwPool.getRemainingSubUnits() / CoreConstants.ITEM_BANDWIDTH_UNITS;
        if (initialSwitchLimit <= 0L) {
            this.lastBottleneck = BenchmarkBottleneck.SWITCH_BW_LIMITED;
            return 0L;
        }

        long remaining = requested;
        long totalExtracted = 0L;
        boolean sawDriveLimit = false;
        boolean sawSwitchLimit = false;

        for (int i = 0; i < this.scratchCount && remaining > 0L; i++) {
            long key = this.scratchKeys[i];
            long switchLimit = bwPool.getRemainingSubUnits() / CoreConstants.ITEM_BANDWIDTH_UNITS;
            if (switchLimit <= 0L) {
                sawSwitchLimit = true;
                break;
            }
            long attempt = Math.min(remaining, switchLimit);
            long extracted = storage.extractThrottled(key, attempt, false);
            if (extracted > 0L) {
                bwPool.consumeUpTo(extracted * CoreConstants.ITEM_BANDWIDTH_UNITS, BandwidthPool.DIR_EGRESS);
                totalExtracted += extracted;
                remaining -= extracted;
            }
            if (extracted < attempt) {
                if (storage.extract(key, 1L, true) > 0L) {
                    sawDriveLimit = true;
                }
            } else if (switchLimit < (remaining + extracted) && storage.extract(key, 1L, true) > 0L) {
                sawSwitchLimit = true;
            }
        }

        this.lastTransferred = totalExtracted;
        if (totalExtracted == 0L) {
            this.lastBottleneck = sawDriveLimit
                    ? BenchmarkBottleneck.DRIVE_BW_LIMITED
                    : (sawSwitchLimit ? BenchmarkBottleneck.SWITCH_BW_LIMITED : BenchmarkBottleneck.STORAGE_EMPTY);
        } else if (maxItemsPerTick > 0 && totalExtracted >= maxItemsPerTick) {
            this.lastBottleneck = BenchmarkBottleneck.RATE_CAPPED;
        } else if (sawDriveLimit) {
            this.lastBottleneck = BenchmarkBottleneck.DRIVE_BW_LIMITED;
        } else if (sawSwitchLimit) {
            this.lastBottleneck = BenchmarkBottleneck.SWITCH_BW_LIMITED;
        } else {
            this.lastBottleneck = BenchmarkBottleneck.NOMINAL;
        }
        return totalExtracted;
    }

    private long pullSingleKey(
            StoragePool storage,
            BandwidthPool bwPool,
            long itemKey,
            long requested,
            int maxItemsPerTick
    ) {
        if (storage.extract(itemKey, 1L, true) <= 0L) {
            this.lastBottleneck = BenchmarkBottleneck.STORAGE_EMPTY;
            return 0L;
        }

        long switchLimit = bwPool.getRemainingSubUnits() / CoreConstants.ITEM_BANDWIDTH_UNITS;
        if (switchLimit <= 0L) {
            this.lastBottleneck = BenchmarkBottleneck.SWITCH_BW_LIMITED;
            return 0L;
        }

        long attempt = Math.min(requested, switchLimit);
        long extracted = storage.extractThrottled(itemKey, attempt, false);
        if (extracted > 0L) {
            bwPool.consumeUpTo(extracted * CoreConstants.ITEM_BANDWIDTH_UNITS, BandwidthPool.DIR_EGRESS);
        }
        this.lastTransferred = extracted;

        if (extracted == 0L) {
            this.lastBottleneck = BenchmarkBottleneck.DRIVE_BW_LIMITED;
        } else if (maxItemsPerTick > 0 && extracted >= maxItemsPerTick) {
            this.lastBottleneck = BenchmarkBottleneck.RATE_CAPPED;
        } else if (extracted < attempt) {
            this.lastBottleneck = (storage.extract(itemKey, 1L, true) > 0L)
                    ? BenchmarkBottleneck.DRIVE_BW_LIMITED
                    : BenchmarkBottleneck.NOMINAL;
        } else if (switchLimit < requested && storage.extract(itemKey, 1L, true) > 0L) {
            this.lastBottleneck = BenchmarkBottleneck.SWITCH_BW_LIMITED;
        } else {
            this.lastBottleneck = BenchmarkBottleneck.NOMINAL;
        }
        return extracted;
    }
}
