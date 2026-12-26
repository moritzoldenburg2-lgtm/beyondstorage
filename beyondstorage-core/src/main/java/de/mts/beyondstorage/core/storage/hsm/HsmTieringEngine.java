package de.mts.beyondstorage.core.storage.hsm;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.fabric.FabricSnapshot;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.routing.CompiledAclSnapshot;
import de.mts.beyondstorage.core.routing.RoutePermissions;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;

import java.util.Arrays;
import java.util.Objects;

/**
 * Zero-allocation 3-Layer Hierarchical Storage Management (HSM) engine managing
 * {@link StorageLayerRole#HOT_CACHE} (Tier 0), {@link StorageLayerRole#WARM_ACTIVE} (Tier 1),
 * and {@link StorageLayerRole#COLD_BULK} (Tier 2) across logical volumes.
 *
 * <p>Steady-state {@link #write}, {@link #read}, {@link #tick}, and telemetry getters allocate
 * zero heap bytes.
 */
public final class HsmTieringEngine {
    public static final byte STATUS_IDLE = 0;
    public static final byte STATUS_DESTAGING_ACTIVE = 1;
    public static final byte STATUS_BYPASS_SATURATED = 2;

    public static final int DEFAULT_READ_HEAT_WEIGHT = 256;
    public static final int DEFAULT_WRITE_HEAT_WEIGHT = 128;
    public static final int DEFAULT_DECAY_SLICE_BUDGET = 64;
    public static final long DEFAULT_UNTHROTTLED_MIGRATION_BUDGET_PER_TICK = 4_096L;

    private static final int HISTORY_WINDOW = CoreConstants.TICKS_PER_SECOND;
    private static final int INITIAL_VOLUME_CAP = 8;
    private static final int INITIAL_POLICY_CAP = 64;
    private static final int INITIAL_TAG_KEY_CAP = 128;
    private static final int FABRIC_PAIR_SCRATCH_CAP = 32;
    private static final int MAX_TAG_GROUPS = 64;

    private final StoragePool pool;
    private final PrimitiveHeatTracker heatTracker;

    private boolean thermalReliefEnabled = true;
    private CompiledAclSnapshot aclSnapshot = CompiledAclSnapshot.DEFAULT_DENY;
    private long lastTickSeen = -1L;
    private long migrationBudgetPerTick = DEFAULT_UNTHROTTLED_MIGRATION_BUDGET_PER_TICK;
    private int decaySliceBudget = DEFAULT_DECAY_SLICE_BUDGET;
    private boolean lastWriteBypassedSaturatedTier0;

    // Volume state arrays
    private int[] volumeIds;
    private StorageVolumeConfig[] configs;
    private boolean[] tier0DestagingActive;
    private boolean[] tier1DestagingActive;
    private boolean[] volumeBypassedThisTick;
    private long[] tier0ReadHits;
    private long[] tier12ReadMisses;

    private long[] tickDestaged;
    private long[] tickPromoted;
    private long[] tickBypass;
    private long[] rollingDestagedSum;
    private long[] rollingPromotedSum;
    private long[] rollingBypassSum;
    private long[] destagedHistory;
    private long[] promotedHistory;
    private long[] bypassHistory;
    private int historyCursor;
    private int volumeCount;

    // Exact key policy table: open-addressing (volumeId, resourceKey) -> TieringPolicy.code + 1 (0 = empty)
    private int[] polVolIds;
    private long[] polKeys;
    private byte[] polCodesPlusOne;
    private int polMask;
    private int polCount;

    // Tag-group policies: per volume, up to 64 tag groups mapped via 64-bit bitmask on each key
    private int[] tagPolVolIds;
    private int[] tagPolGroupIds;
    private byte[] tagPolCodes;
    private int tagPolCount;
    private long[] tagKeyTable;
    private long[] tagBitmasks;
    private int tagKeyMask;
    private int tagKeyCount;

    // Pre-allocated cross-column FabricSnapshot per-tick remaining budgets (zero allocations)
    private final long[] fabricPairKeys = new long[FABRIC_PAIR_SCRATCH_CAP];
    private final long[] fabricPairRemaining = new long[FABRIC_PAIR_SCRATCH_CAP];
    private int fabricPairCount;

    // Pre-allocated candidate scratch for cold eviction / destaging
    private long scratchColdKey;
    private int scratchColdHeat;
    private long scratchColdAmount;
    private StoragePartition scratchColdPartition;

    public HsmTieringEngine(StoragePool pool) {
        this(pool, new PrimitiveHeatTracker());
    }

    public HsmTieringEngine(StoragePool pool, PrimitiveHeatTracker heatTracker) {
        this.pool = Objects.requireNonNull(pool, "pool");
        this.heatTracker = Objects.requireNonNull(heatTracker, "heatTracker");

        this.volumeIds = new int[INITIAL_VOLUME_CAP];
        this.configs = new StorageVolumeConfig[INITIAL_VOLUME_CAP];
        this.tier0DestagingActive = new boolean[INITIAL_VOLUME_CAP];
        this.tier1DestagingActive = new boolean[INITIAL_VOLUME_CAP];
        this.volumeBypassedThisTick = new boolean[INITIAL_VOLUME_CAP];
        this.tier0ReadHits = new long[INITIAL_VOLUME_CAP];
        this.tier12ReadMisses = new long[INITIAL_VOLUME_CAP];

        this.tickDestaged = new long[INITIAL_VOLUME_CAP];
        this.tickPromoted = new long[INITIAL_VOLUME_CAP];
        this.tickBypass = new long[INITIAL_VOLUME_CAP];
        this.rollingDestagedSum = new long[INITIAL_VOLUME_CAP];
        this.rollingPromotedSum = new long[INITIAL_VOLUME_CAP];
        this.rollingBypassSum = new long[INITIAL_VOLUME_CAP];
        this.destagedHistory = new long[INITIAL_VOLUME_CAP * HISTORY_WINDOW];
        this.promotedHistory = new long[INITIAL_VOLUME_CAP * HISTORY_WINDOW];
        this.bypassHistory = new long[INITIAL_VOLUME_CAP * HISTORY_WINDOW];

        // Default Volume 0 always present
        this.volumeIds[0] = StorageVolumeConfig.DEFAULT_VOLUME_ID;
        this.configs[0] = StorageVolumeConfig.defaultVolume();
        this.volumeCount = 1;

        this.polVolIds = new int[INITIAL_POLICY_CAP];
        this.polKeys = new long[INITIAL_POLICY_CAP];
        this.polCodesPlusOne = new byte[INITIAL_POLICY_CAP];
        this.polMask = INITIAL_POLICY_CAP - 1;

        this.tagPolVolIds = new int[MAX_TAG_GROUPS];
        this.tagPolGroupIds = new int[MAX_TAG_GROUPS];
        this.tagPolCodes = new byte[MAX_TAG_GROUPS];
        this.tagKeyTable = new long[INITIAL_TAG_KEY_CAP];
        this.tagBitmasks = new long[INITIAL_TAG_KEY_CAP];
        this.tagKeyMask = INITIAL_TAG_KEY_CAP - 1;
    }

    public PrimitiveHeatTracker getHeatTracker() {
        return this.heatTracker;
    }

    public boolean isThermalReliefEnabled() {
        return this.thermalReliefEnabled;
    }

    public void setThermalReliefEnabled(boolean enabled) {
        this.thermalReliefEnabled = enabled;
    }

    public long getMigrationBudgetPerTick() {
        return this.migrationBudgetPerTick;
    }

    public void setMigrationBudgetPerTick(long budget) {
        this.migrationBudgetPerTick = Math.max(1L, budget);
    }

    public int getDecaySliceBudget() {
        return this.decaySliceBudget;
    }

    public void setDecaySliceBudget(int budget) {
        this.decaySliceBudget = Math.max(1, budget);
    }

    public long getLastTickSeen() {
        return this.lastTickSeen;
    }

    public CompiledAclSnapshot getAclSnapshot() {
        return this.aclSnapshot;
    }

    public void setAclSnapshot(CompiledAclSnapshot snapshot) {
        this.aclSnapshot = (snapshot == null) ? CompiledAclSnapshot.DEFAULT_DENY : snapshot;
    }

    // -------------------------------------------------------------------------
    // Volume management (slow path)
    // -------------------------------------------------------------------------

    public void putVolume(StorageVolumeConfig config) {
        Objects.requireNonNull(config, "config");
        int idx = findVolumeIndex(config.volumeId());
        if (idx >= 0) {
            this.configs[idx] = config;
            return;
        }
        if (this.volumeCount == this.volumeIds.length) {
            growVolumes();
        }
        int next = this.volumeCount++;
        this.volumeIds[next] = config.volumeId();
        this.configs[next] = config;
        this.tier0DestagingActive[next] = false;
        this.tier1DestagingActive[next] = false;
        this.volumeBypassedThisTick[next] = false;
        this.tier0ReadHits[next] = 0L;
        this.tier12ReadMisses[next] = 0L;
        this.tickDestaged[next] = 0L;
        this.tickPromoted[next] = 0L;
        this.tickBypass[next] = 0L;
        this.rollingDestagedSum[next] = 0L;
        this.rollingPromotedSum[next] = 0L;
        this.rollingBypassSum[next] = 0L;
        int base = next * HISTORY_WINDOW;
        Arrays.fill(this.destagedHistory, base, base + HISTORY_WINDOW, 0L);
        Arrays.fill(this.promotedHistory, base, base + HISTORY_WINDOW, 0L);
        Arrays.fill(this.bypassHistory, base, base + HISTORY_WINDOW, 0L);
    }

    public boolean removeVolume(int volumeId) {
        if (volumeId == StorageVolumeConfig.DEFAULT_VOLUME_ID) {
            return false;
        }
        int idx = findVolumeIndex(volumeId);
        if (idx < 0) {
            return false;
        }
        int last = --this.volumeCount;
        if (idx != last) {
            this.volumeIds[idx] = this.volumeIds[last];
            this.configs[idx] = this.configs[last];
            this.tier0DestagingActive[idx] = this.tier0DestagingActive[last];
            this.tier1DestagingActive[idx] = this.tier1DestagingActive[last];
            this.volumeBypassedThisTick[idx] = this.volumeBypassedThisTick[last];
            this.tier0ReadHits[idx] = this.tier0ReadHits[last];
            this.tier12ReadMisses[idx] = this.tier12ReadMisses[last];
            this.tickDestaged[idx] = this.tickDestaged[last];
            this.tickPromoted[idx] = this.tickPromoted[last];
            this.tickBypass[idx] = this.tickBypass[last];
            this.rollingDestagedSum[idx] = this.rollingDestagedSum[last];
            this.rollingPromotedSum[idx] = this.rollingPromotedSum[last];
            this.rollingBypassSum[idx] = this.rollingBypassSum[last];
            System.arraycopy(this.destagedHistory, last * HISTORY_WINDOW, this.destagedHistory, idx * HISTORY_WINDOW, HISTORY_WINDOW);
            System.arraycopy(this.promotedHistory, last * HISTORY_WINDOW, this.promotedHistory, idx * HISTORY_WINDOW, HISTORY_WINDOW);
            System.arraycopy(this.bypassHistory, last * HISTORY_WINDOW, this.bypassHistory, idx * HISTORY_WINDOW, HISTORY_WINDOW);
        }
        this.configs[last] = null;
        return true;
    }

    public StorageVolumeConfig getVolumeConfig(int volumeId) {
        int idx = findVolumeIndex(volumeId);
        return idx >= 0 ? this.configs[idx] : null;
    }

    public int getVolumeCount() {
        return this.volumeCount;
    }

    public int getVolumeIdAt(int index) {
        return this.volumeIds[index];
    }

    // -------------------------------------------------------------------------
    // Item & Tag policy tables
    // -------------------------------------------------------------------------

    public void setKeyPolicy(int volumeId, long resourceKey, TieringPolicy policy) {
        if (resourceKey == ResourceKey.EMPTY) {
            return;
        }
        if (policy == null || policy == TieringPolicy.AUTO_TIER) {
            removeKeyPolicy(volumeId, resourceKey);
            return;
        }
        if ((this.polCount + 1) * 4 >= this.polKeys.length * 3) {
            growPolicyTable();
        }
        putKeyPolicyRaw(volumeId, resourceKey, (byte) (policy.code() + 1));
    }

    public void removeKeyPolicy(int volumeId, long resourceKey) {
        if (this.polCount == 0 || resourceKey == ResourceKey.EMPTY) {
            return;
        }
        final int[] vols = this.polVolIds;
        final long[] keys = this.polKeys;
        final byte[] codes = this.polCodesPlusOne;
        final int mask = this.polMask;
        int slot = mixPolicy(volumeId, resourceKey, mask);
        while (true) {
            byte c = codes[slot];
            if (c == 0) {
                return;
            }
            if (vols[slot] == volumeId && keys[slot] == resourceKey) {
                this.polCount--;
                removePolicySlot(slot);
                return;
            }
            slot = (slot + 1) & mask;
        }
    }

    public void clearPoliciesForVolume(int volumeId) {
        // Rebuild exact-key policy table without volumeId
        if (this.polCount > 0) {
            int[] oldVols = this.polVolIds;
            long[] oldKeys = this.polKeys;
            byte[] oldCodes = this.polCodesPlusOne;
            this.polVolIds = new int[oldVols.length];
            this.polKeys = new long[oldKeys.length];
            this.polCodesPlusOne = new byte[oldCodes.length];
            this.polCount = 0;
            for (int i = 0; i < oldCodes.length; i++) {
                if (oldCodes[i] != 0 && oldVols[i] != volumeId) {
                    putKeyPolicyRaw(oldVols[i], oldKeys[i], oldCodes[i]);
                }
            }
        }
        int write = 0;
        for (int i = 0; i < this.tagPolCount; i++) {
            if (this.tagPolVolIds[i] != volumeId) {
                this.tagPolVolIds[write] = this.tagPolVolIds[i];
                this.tagPolGroupIds[write] = this.tagPolGroupIds[i];
                this.tagPolCodes[write] = this.tagPolCodes[i];
                write++;
            }
        }
        this.tagPolCount = write;
    }

    public void setTagPolicy(int volumeId, int tagGroupId, TieringPolicy policy) {
        if (tagGroupId < 0 || tagGroupId >= MAX_TAG_GROUPS) {
            return;
        }
        if (policy == null || policy == TieringPolicy.AUTO_TIER) {
            for (int i = 0; i < this.tagPolCount; i++) {
                if (this.tagPolVolIds[i] == volumeId && this.tagPolGroupIds[i] == tagGroupId) {
                    int last = --this.tagPolCount;
                    this.tagPolVolIds[i] = this.tagPolVolIds[last];
                    this.tagPolGroupIds[i] = this.tagPolGroupIds[last];
                    this.tagPolCodes[i] = this.tagPolCodes[last];
                    return;
                }
            }
            return;
        }
        for (int i = 0; i < this.tagPolCount; i++) {
            if (this.tagPolVolIds[i] == volumeId && this.tagPolGroupIds[i] == tagGroupId) {
                this.tagPolCodes[i] = policy.code();
                return;
            }
        }
        if (this.tagPolCount < MAX_TAG_GROUPS) {
            int next = this.tagPolCount++;
            this.tagPolVolIds[next] = volumeId;
            this.tagPolGroupIds[next] = tagGroupId;
            this.tagPolCodes[next] = policy.code();
        }
    }

    public void bindKeyToTagGroup(long resourceKey, int tagGroupId) {
        if (resourceKey == ResourceKey.EMPTY || tagGroupId < 0 || tagGroupId >= MAX_TAG_GROUPS) {
            return;
        }
        if ((this.tagKeyCount + 1) * 4 >= this.tagKeyTable.length * 3) {
            growTagKeyTable();
        }
        long bit = 1L << tagGroupId;
        final long[] table = this.tagKeyTable;
        final long[] masks = this.tagBitmasks;
        final int mask = this.tagKeyMask;
        int slot = mixKey(resourceKey, mask);
        while (true) {
            long existing = table[slot];
            if (existing == resourceKey) {
                masks[slot] |= bit;
                return;
            }
            if (existing == ResourceKey.EMPTY) {
                table[slot] = resourceKey;
                masks[slot] = bit;
                this.tagKeyCount++;
                return;
            }
            slot = (slot + 1) & mask;
        }
    }

    public TieringPolicy resolvePolicy(int volumeId, long resourceKey) {
        if (resourceKey == ResourceKey.EMPTY) {
            return TieringPolicy.AUTO_TIER;
        }
        if (this.polCount > 0) {
            final int[] vols = this.polVolIds;
            final long[] keys = this.polKeys;
            final byte[] codes = this.polCodesPlusOne;
            final int mask = this.polMask;
            int slot = mixPolicy(volumeId, resourceKey, mask);
            while (true) {
                byte c = codes[slot];
                if (c == 0) {
                    break;
                }
                if (vols[slot] == volumeId && keys[slot] == resourceKey) {
                    return TieringPolicy.fromCode((byte) (c - 1));
                }
                slot = (slot + 1) & mask;
            }
        }
        if (this.tagPolCount > 0 && this.tagKeyCount > 0) {
            long keyMask = lookupTagBitmask(resourceKey);
            if (keyMask != 0L) {
                for (int i = 0; i < this.tagPolCount; i++) {
                    if (this.tagPolVolIds[i] == volumeId && (keyMask & (1L << this.tagPolGroupIds[i])) != 0L) {
                        return TieringPolicy.fromCode(this.tagPolCodes[i]);
                    }
                }
            }
        }
        return TieringPolicy.AUTO_TIER;
    }

    // -------------------------------------------------------------------------
    // Bypass flag for CreativeBenchmarkEngine
    // -------------------------------------------------------------------------

    public boolean didLastWriteBypassSaturatedTier0() {
        return this.lastWriteBypassedSaturatedTier0;
    }

    public boolean consumeRecentBypassFlag() {
        boolean prev = this.lastWriteBypassedSaturatedTier0;
        this.lastWriteBypassedSaturatedTier0 = false;
        return prev;
    }

    // -------------------------------------------------------------------------
    // Write / Read hot path (zero allocations!)
    // -------------------------------------------------------------------------

    /**
     * Routes an incoming write across Volume 0 first, then any other volume with HSM partitions,
     * falling back to unassigned legacy partitions only if space remains. Zero allocations.
     */
    public long writeAcrossNetwork(long key, long amount, boolean throttled, boolean simulate) {
        if (!simulate) {
            this.lastWriteBypassedSaturatedTier0 = false;
        }
        boolean bypassedAny = false;
        long remaining = amount;
        long inserted = writeInternal(StorageVolumeConfig.DEFAULT_VOLUME_ID, key, remaining, throttled, simulate, this.lastTickSeen, false);
        bypassedAny |= this.lastWriteBypassedSaturatedTier0;
        remaining -= inserted;
        if (remaining > 0L && this.volumeCount > 1) {
            for (int v = 0; v < this.volumeCount && remaining > 0L; v++) {
                int vid = this.volumeIds[v];
                if (vid == StorageVolumeConfig.DEFAULT_VOLUME_ID) {
                    continue;
                }
                remaining -= writeInternal(vid, key, remaining, throttled, simulate, this.lastTickSeen, false);
                bypassedAny |= this.lastWriteBypassedSaturatedTier0;
            }
        }
        if (remaining > 0L) {
            byte kind = ResourceKey.kindOf(key);
            remaining -= insertIntoRole(StorageVolumeConfig.DEFAULT_VOLUME_ID, StorageLayerRole.UNASSIGNED_CODE,
                    key, kind, remaining, throttled, simulate, this.lastTickSeen, true);
        }
        if (!simulate) {
            this.lastWriteBypassedSaturatedTier0 = bypassedAny;
        }
        return amount - remaining;
    }

    /**
     * Routes a read across Tier 0 -> Tier 1 -> Tier 2 across all volumes (and unassigned legacy
     * partitions if needed). Zero allocations.
     */
    public long readAcrossNetwork(long key, long amount, boolean throttled, boolean simulate) {
        return read(-1, key, amount, throttled, simulate, this.lastTickSeen);
    }

    /**
     * Writes into a specific logical HSM volume respecting {@link TieringPolicy}, inline cold
     * eviction, and Tier-0 saturation Write-Through-Bypass. Zero allocations.
     */
    public long write(
            int volumeId,
            long key,
            long amount,
            boolean throttled,
            boolean simulate,
            long currentTick
    ) {
        return writeInternal(volumeId, key, amount, throttled, simulate, currentTick, true);
    }

    private long writeInternal(
            int volumeId,
            long key,
            long amount,
            boolean throttled,
            boolean simulate,
            long currentTick,
            boolean clearBypassFlag
    ) {
        if (key == ResourceKey.EMPTY || amount <= 0L) {
            return 0L;
        }
        byte kind = ResourceKey.kindOf(key);
        if (kind == 0) {
            return 0L;
        }
        int volIdx = findVolumeIndex(volumeId);
        if (volIdx < 0) {
            putVolume(StorageVolumeConfig.defaultForId(volumeId, "Volume-" + volumeId));
            volIdx = findVolumeIndex(volumeId);
        }

        if (!simulate) {
            if (clearBypassFlag) {
                this.lastWriteBypassedSaturatedTier0 = false;
            }
            this.heatTracker.recordWriteKey(key, DEFAULT_WRITE_HEAT_WEIGHT);
        }

        TieringPolicy policy = resolvePolicy(volumeId, key);
        long remaining = amount;

        if (policy == TieringPolicy.WRITE_AROUND_COLD) {
            // Bypass Tier 0 completely: write directly to Tier 2 (spillover to Tier 1 only if Tier 2 full/absent).
            remaining -= insertIntoRole(volumeId, StorageLayerRole.COLD_BULK.code(), key, kind, remaining, throttled, simulate, currentTick, false);
            if (remaining > 0L) {
                remaining -= insertIntoRole(volumeId, StorageLayerRole.WARM_ACTIVE.code(), key, kind, remaining, throttled, simulate, currentTick, false);
            }
            return amount - remaining;
        }

        // AUTO_TIER or PIN_TO_HOT: primary target is Tier 0 (HOT_CACHE)
        boolean hasTier0 = hasMountedCapacity(volumeId, StorageLayerRole.HOT_CACHE.code(), kind);
        if (hasTier0) {
            remaining -= insertIntoRole(volumeId, StorageLayerRole.HOT_CACHE.code(), key, kind, remaining, throttled, simulate, currentTick, false);
            if (remaining == 0L) {
                return amount;
            }

            // If Tier 0 is saturated and incoming write is PIN_TO_HOT (or hotter than coldest unpinned), try inline eviction.
            if (!simulate && remaining > 0L && isTierFull(volumeId, StorageLayerRole.HOT_CACHE.code(), kind)) {
                int incomingHeat = this.heatTracker.getHeatForKey(key);
                long evicted = tryInlineEvictColdestFromTier0(volumeId, kind, incomingHeat, policy == TieringPolicy.PIN_TO_HOT, remaining, currentTick);
                if (evicted > 0L) {
                    remaining -= insertIntoRole(volumeId, StorageLayerRole.HOT_CACHE.code(), key, kind, remaining, throttled, false, currentTick, false);
                }
            }
        }

        // Write-Through-Bypass to Tier 1 -> Tier 2 (never blocks!)
        long beforeBypass = remaining;
        if (remaining > 0L) {
            remaining -= insertIntoRole(volumeId, StorageLayerRole.WARM_ACTIVE.code(), key, kind, remaining, throttled, simulate, currentTick, false);
        }
        if (remaining > 0L) {
            remaining -= insertIntoRole(volumeId, StorageLayerRole.COLD_BULK.code(), key, kind, remaining, throttled, simulate, currentTick, false);
        }
        long bypassed = beforeBypass - remaining;
        if (hasTier0 && !simulate && (bypassed > 0L || (remaining > 0L && isTierFull(volumeId, StorageLayerRole.HOT_CACHE.code(), kind)))) {
            if (bypassed > 0L) {
                this.tickBypass[volIdx] = saturatingAdd(this.tickBypass[volIdx], bypassed);
                this.volumeBypassedThisTick[volIdx] = true;
                this.lastWriteBypassedSaturatedTier0 = true;
            }
        }

        return amount - remaining;
    }

    /**
     * Reads in strict tier order Tier 0 -> Tier 1 -> Tier 2. Pass {@code volumeId < 0} to read
     * across all volumes. Zero allocations.
     */
    public long read(
            int volumeId,
            long key,
            long amount,
            boolean throttled,
            boolean simulate,
            long currentTick
    ) {
        if (key == ResourceKey.EMPTY || amount <= 0L) {
            return 0L;
        }
        byte kind = ResourceKey.kindOf(key);
        if (kind == 0) {
            return 0L;
        }

        long remaining = amount;
        long t0Extracted = 0L;
        long t12Extracted = 0L;
        int hitVolIdx = (volumeId >= 0) ? findVolumeIndex(volumeId) : 0;

        t0Extracted = extractFromRole(volumeId, StorageLayerRole.HOT_CACHE.code(), key, kind, remaining, throttled, simulate, currentTick, false);
        remaining -= t0Extracted;
        if (remaining > 0L) {
            long ext1 = extractFromRole(volumeId, StorageLayerRole.WARM_ACTIVE.code(), key, kind, remaining, throttled, simulate, currentTick, false);
            t12Extracted += ext1;
            remaining -= ext1;
        }
        if (remaining > 0L) {
            long ext2 = extractFromRole(volumeId, StorageLayerRole.COLD_BULK.code(), key, kind, remaining, throttled, simulate, currentTick, false);
            t12Extracted += ext2;
            remaining -= ext2;
        }
        if (remaining > 0L && volumeId < 0) {
            long extLegacy = extractFromRole(-1, StorageLayerRole.UNASSIGNED_CODE, key, kind, remaining, throttled, simulate, currentTick, true);
            remaining -= extLegacy;
        }

        long totalExtracted = amount - remaining;
        if (!simulate && totalExtracted > 0L) {
            this.heatTracker.recordReadKey(key, DEFAULT_READ_HEAT_WEIGHT);
            if (hitVolIdx >= 0 && hitVolIdx < this.volumeCount) {
                this.tier0ReadHits[hitVolIdx] = saturatingAdd(this.tier0ReadHits[hitVolIdx], t0Extracted);
                this.tier12ReadMisses[hitVolIdx] = saturatingAdd(this.tier12ReadMisses[hitVolIdx], t12Extracted);
            }
        }
        return totalExtracted;
    }

    // -------------------------------------------------------------------------
    // Background HSM tick: Decay, Watermark Destaging & Auto-Promotion (zero alloc!)
    // -------------------------------------------------------------------------

    public void tick(long currentTick, FabricSnapshot fabricSnapshot) {
        this.lastTickSeen = currentTick;
        this.fabricPairCount = 0;
        FabricSnapshot snapshot = (fabricSnapshot == null) ? FabricSnapshot.EMPTY : fabricSnapshot;

        // 1. Advance 20-tick rolling rate ring buffers before clearing current-tick counters
        int cur = this.historyCursor;
        for (int v = 0; v < this.volumeCount; v++) {
            int slot = v * HISTORY_WINDOW + cur;

            long d = this.tickDestaged[v];
            long oldD = this.destagedHistory[slot];
            this.destagedHistory[slot] = d;
            this.rollingDestagedSum[v] += d - oldD;
            this.tickDestaged[v] = 0L;

            long p = this.tickPromoted[v];
            long oldP = this.promotedHistory[slot];
            this.promotedHistory[slot] = p;
            this.rollingPromotedSum[v] += p - oldP;
            this.tickPromoted[v] = 0L;

            long b = this.tickBypass[v];
            long oldB = this.bypassHistory[slot];
            this.bypassHistory[slot] = b;
            this.rollingBypassSum[v] += b - oldB;
            this.tickBypass[v] = 0L;

            this.volumeBypassedThisTick[v] = false;
        }
        int nextCur = cur + 1;
        this.historyCursor = (nextCur >= HISTORY_WINDOW) ? 0 : nextCur;

        // 2. Budgeted exponential bit-shift decay sweep (checked per volume interval, runs at most once per tick)
        int minDecayInterval = Integer.MAX_VALUE;
        for (int v = 0; v < this.volumeCount; v++) {
            int iv = this.configs[v].decayIntervalTicks();
            if (iv < minDecayInterval) {
                minDecayInterval = iv;
            }
        }
        if (minDecayInterval > 0 && currentTick >= 0L && (currentTick % minDecayInterval == 0L)) {
            this.heatTracker.stepDecaySlice(this.decaySliceBudget);
        }

        // 3. Per-volume Watermark Destaging & Auto-Promotion
        for (int v = 0; v < this.volumeCount; v++) {
            StorageVolumeConfig cfg = this.configs[v];
            int volId = this.volumeIds[v];

            // --- Tier 0 -> Tier 1 (or Tier 2 if Tier 1 absent) ---
            long t0Used = getTierUsed(volId, StorageLayerRole.HOT_CACHE.code());
            long t0Cap = getTierCapacity(volId, StorageLayerRole.HOT_CACHE.code());
            if (t0Cap > 0L) {
                double t0Ratio = (double) t0Used / (double) t0Cap;
                if (t0Ratio > cfg.tier0HighWatermark()) {
                    this.tier0DestagingActive[v] = true;
                }
                if (this.tier0DestagingActive[v]) {
                    long lowTarget = (long) Math.floor((double) cfg.tier0LowWatermark() * (double) t0Cap);
                    long needed = t0Used - lowTarget;
                    if (needed <= 0L) {
                        this.tier0DestagingActive[v] = false;
                    } else {
                        byte dstRole = hasAnyTierCapacity(volId, StorageLayerRole.WARM_ACTIVE.code())
                                ? StorageLayerRole.WARM_ACTIVE.code()
                                : StorageLayerRole.COLD_BULK.code();
                        long moved = destageFromTier(volId, StorageLayerRole.HOT_CACHE.code(), dstRole,
                                Math.min(needed, this.migrationBudgetPerTick), snapshot, currentTick);
                        if (moved > 0L) {
                            this.tickDestaged[v] = saturatingAdd(this.tickDestaged[v], moved);
                        }
                        if (t0Used - moved <= lowTarget) {
                            this.tier0DestagingActive[v] = false;
                        }
                    }
                }
            } else {
                this.tier0DestagingActive[v] = false;
            }

            // --- Tier 1 -> Tier 2 ---
            long t1Used = getTierUsed(volId, StorageLayerRole.WARM_ACTIVE.code());
            long t1Cap = getTierCapacity(volId, StorageLayerRole.WARM_ACTIVE.code());
            if (t1Cap > 0L && hasAnyTierCapacity(volId, StorageLayerRole.COLD_BULK.code())) {
                double t1Ratio = (double) t1Used / (double) t1Cap;
                if (t1Ratio > cfg.tier1HighWatermark()) {
                    this.tier1DestagingActive[v] = true;
                }
                if (this.tier1DestagingActive[v]) {
                    long lowTarget = (long) Math.floor((double) cfg.tier1LowWatermark() * (double) t1Cap);
                    long needed = t1Used - lowTarget;
                    if (needed <= 0L) {
                        this.tier1DestagingActive[v] = false;
                    } else {
                        long moved = destageFromTier(volId, StorageLayerRole.WARM_ACTIVE.code(), StorageLayerRole.COLD_BULK.code(),
                                Math.min(needed, this.migrationBudgetPerTick), snapshot, currentTick);
                        if (moved > 0L) {
                            this.tickDestaged[v] = saturatingAdd(this.tickDestaged[v], moved);
                        }
                        if (t1Used - moved <= lowTarget) {
                            this.tier1DestagingActive[v] = false;
                        }
                    }
                }
            } else {
                this.tier1DestagingActive[v] = false;
            }

            // --- Auto-Promotion: Tier 1 -> Tier 0 ---
            if (t0Cap > 0L && t1Cap > 0L) {
                long t0CurUsed = getTierUsed(volId, StorageLayerRole.HOT_CACHE.code());
                long t0HighCap = (long) Math.floor((double) cfg.tier0HighWatermark() * (double) t0Cap);
                if (t0CurUsed < t0HighCap) {
                    long promoMoved = promoteToHigherTier(volId, StorageLayerRole.WARM_ACTIVE.code(),
                            StorageLayerRole.HOT_CACHE.code(), cfg.promotionHeatThreshold(),
                            Math.min(t0HighCap - t0CurUsed, this.migrationBudgetPerTick), snapshot, currentTick);
                    if (promoMoved > 0L) {
                        this.tickPromoted[v] = saturatingAdd(this.tickPromoted[v], promoMoved);
                    }
                }
            }

            // --- Auto-Promotion: Tier 2 -> Tier 1 (or Tier 0 if Tier 1 absent) ---
            if (hasAnyTierCapacity(volId, StorageLayerRole.COLD_BULK.code())) {
                byte dstRole = (t1Cap > 0L)
                        ? StorageLayerRole.WARM_ACTIVE.code()
                        : (t0Cap > 0L ? StorageLayerRole.HOT_CACHE.code() : StorageLayerRole.UNASSIGNED_CODE);
                if (dstRole != StorageLayerRole.UNASSIGNED_CODE) {
                    long dstUsed = getTierUsed(volId, dstRole);
                    long dstCap = getTierCapacity(volId, dstRole);
                    float dstHighWm = (dstRole == StorageLayerRole.HOT_CACHE.code())
                            ? cfg.tier0HighWatermark() : cfg.tier1HighWatermark();
                    long dstHighCap = (long) Math.floor((double) dstHighWm * (double) dstCap);
                    if (dstUsed < dstHighCap) {
                        long promoMoved = promoteToHigherTier(volId, StorageLayerRole.COLD_BULK.code(),
                                dstRole, cfg.promotionHeatThreshold(),
                                Math.min(dstHighCap - dstUsed, this.migrationBudgetPerTick), snapshot, currentTick);
                        if (promoMoved > 0L) {
                            this.tickPromoted[v] = saturatingAdd(this.tickPromoted[v], promoMoved);
                        }
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Zero-Allocation Telemetry Getters
    // -------------------------------------------------------------------------

    public int getCacheHitRatePct(int volumeId) {
        int idx = findVolumeIndex(volumeId);
        if (idx < 0) {
            return 0;
        }
        long hits = this.tier0ReadHits[idx];
        long misses = this.tier12ReadMisses[idx];
        long total = hits + misses;
        if (total <= 0L) {
            return 0;
        }
        return (int) Math.min(100L, (hits * 100L) / total);
    }

    public int getTierFillPct(int volumeId, StorageLayerRole role) {
        if (role == null) {
            return 0;
        }
        long cap = getTierCapacity(volumeId, role.code());
        if (cap <= 0L) {
            return 0;
        }
        long used = getTierUsed(volumeId, role.code());
        return (int) Math.min(100L, (used * 100L) / cap);
    }

    public int getTier0FillPct(int volumeId) {
        return getTierFillPct(volumeId, StorageLayerRole.HOT_CACHE);
    }

    public int getTier1FillPct(int volumeId) {
        return getTierFillPct(volumeId, StorageLayerRole.WARM_ACTIVE);
    }

    public int getTier2FillPct(int volumeId) {
        return getTierFillPct(volumeId, StorageLayerRole.COLD_BULK);
    }

    public long getTierUsed(int volumeId, byte roleCode) {
        long total = 0L;
        for (int i = 0, n = this.pool.getPartitionCount(); i < n; i++) {
            StoragePartition p = this.pool.getPartitionAt(i);
            if (p.getVolumeId() == volumeId && p.getLayerRoleCode() == roleCode) {
                total = saturatingAdd(total, p.getUsedAmount());
            }
        }
        return total;
    }

    public long getTierCapacity(int volumeId, byte roleCode) {
        long total = 0L;
        for (int i = 0, n = this.pool.getPartitionCount(); i < n; i++) {
            StoragePartition p = this.pool.getPartitionAt(i);
            if (p.getVolumeId() == volumeId && p.getLayerRoleCode() == roleCode) {
                total = saturatingAdd(total, p.getCapacity());
            }
        }
        return total;
    }

    public long getDestagingItemsPerSec(int volumeId) {
        int idx = findVolumeIndex(volumeId);
        return idx < 0 ? 0L : Math.max(this.rollingDestagedSum[idx], this.tickDestaged[idx]);
    }

    public long getPromotionsPerSec(int volumeId) {
        int idx = findVolumeIndex(volumeId);
        return idx < 0 ? 0L : Math.max(this.rollingPromotedSum[idx], this.tickPromoted[idx]);
    }

    public long getBypassItemsPerSec(int volumeId) {
        int idx = findVolumeIndex(volumeId);
        return idx < 0 ? 0L : Math.max(this.rollingBypassSum[idx], this.tickBypass[idx]);
    }

    public boolean isDestagingActive(int volumeId) {
        int idx = findVolumeIndex(volumeId);
        return idx >= 0 && (this.tier0DestagingActive[idx] || this.tier1DestagingActive[idx]);
    }

    public boolean isTier0DestagingActive(int volumeId) {
        int idx = findVolumeIndex(volumeId);
        return idx >= 0 && this.tier0DestagingActive[idx];
    }

    public boolean isTier1DestagingActive(int volumeId) {
        int idx = findVolumeIndex(volumeId);
        return idx >= 0 && this.tier1DestagingActive[idx];
    }

    public byte getHysteresisStatus(int volumeId) {
        int idx = findVolumeIndex(volumeId);
        if (idx < 0) {
            return STATUS_IDLE;
        }
        if (this.volumeBypassedThisTick[idx] || this.rollingBypassSum[idx] > 0L) {
            return STATUS_BYPASS_SATURATED;
        }
        if (this.tier0DestagingActive[idx] || this.tier1DestagingActive[idx]) {
            return STATUS_DESTAGING_ACTIVE;
        }
        return STATUS_IDLE;
    }

    public void resetTelemetry() {
        for (int v = 0; v < this.volumeCount; v++) {
            this.tier0ReadHits[v] = 0L;
            this.tier12ReadMisses[v] = 0L;
            this.tickDestaged[v] = 0L;
            this.tickPromoted[v] = 0L;
            this.tickBypass[v] = 0L;
            this.rollingDestagedSum[v] = 0L;
            this.rollingPromotedSum[v] = 0L;
            this.rollingBypassSum[v] = 0L;
            this.volumeBypassedThisTick[v] = false;
        }
        Arrays.fill(this.destagedHistory, 0L);
        Arrays.fill(this.promotedHistory, 0L);
        Arrays.fill(this.bypassHistory, 0L);
        this.lastWriteBypassedSaturatedTier0 = false;
        this.historyCursor = 0;
    }

    // -------------------------------------------------------------------------
    // Internal zero-allocation helpers
    // -------------------------------------------------------------------------

    private long tryInlineEvictColdestFromTier0(
            int volumeId,
            byte kind,
            int incomingHeat,
            boolean forceEvictForPin,
            long desiredSpace,
            long currentTick
    ) {
        if (!findColdestUnpinnedEntry(volumeId, StorageLayerRole.HOT_CACHE.code(), kind)) {
            return 0L;
        }
        if (!forceEvictForPin && incomingHeat <= this.scratchColdHeat) {
            return 0L;
        }
        long victimKey = this.scratchColdKey;
        long toMove = Math.min(desiredSpace, this.scratchColdAmount);
        StoragePartition src = this.scratchColdPartition;
        if (src == null || toMove <= 0L) {
            return 0L;
        }
        int srcVlan = src.getVlanId();
        long inserted = insertIntoRoleWithVlanGuard(volumeId, StorageLayerRole.WARM_ACTIVE.code(), victimKey, kind, toMove, true, false, currentTick, false, srcVlan);
        if (inserted < toMove) {
            inserted += insertIntoRoleWithVlanGuard(volumeId, StorageLayerRole.COLD_BULK.code(), victimKey, kind, toMove - inserted, true, false, currentTick, false, srcVlan);
        }
        if (inserted > 0L) {
            src.extract(victimKey, inserted, false);
            src.markIoActivity(currentTick);
        }
        return inserted;
    }

    private long destageFromTier(
            int volumeId,
            byte srcRole,
            byte dstRole,
            long budget,
            FabricSnapshot fabricSnapshot,
            long currentTick
    ) {
        long movedTotal = 0L;
        long remaining = budget;
        while (remaining > 0L) {
            if (!findColdestUnpinnedEntry(volumeId, srcRole, (byte) 0)) {
                break;
            }
            StoragePartition src = this.scratchColdPartition;
            long key = this.scratchColdKey;
            byte kind = ResourceKey.kindOf(key);
            long available = this.scratchColdAmount;
            long unitMoved = moveEntryBetweenTiers(volumeId, src, dstRole, key, kind,
                    Math.min(remaining, available), fabricSnapshot, currentTick);
            if (unitMoved <= 0L) {
                break;
            }
            movedTotal += unitMoved;
            remaining -= unitMoved;
        }
        return movedTotal;
    }

    private long promoteToHigherTier(
            int volumeId,
            byte srcRole,
            byte dstRole,
            int heatThreshold,
            long budget,
            FabricSnapshot fabricSnapshot,
            long currentTick
    ) {
        long movedTotal = 0L;
        long remaining = budget;
        int n = this.pool.getPartitionCount();
        for (int i = 0; i < n && remaining > 0L; i++) {
            StoragePartition src = this.pool.getPartitionAt(i);
            if (src.getVolumeId() != volumeId || src.getLayerRoleCode() != srcRole || src.getUsedAmount() <= 0L) {
                continue;
            }
            byte kind = src.getResourceKind();
            int len = src.rawTableLength();
            for (int s = 0; s < len && remaining > 0L; s++) {
                long key = src.rawKeyAt(s);
                if (key == ResourceKey.EMPTY) {
                    continue;
                }
                long amt = src.rawAmountAt(s);
                if (amt <= 0L) {
                    continue;
                }
                if (this.heatTracker.getHeatForKey(key) < heatThreshold) {
                    continue;
                }
                if (resolvePolicy(volumeId, key) == TieringPolicy.WRITE_AROUND_COLD) {
                    continue;
                }
                long moved = moveEntryBetweenTiers(volumeId, src, dstRole, key, kind,
                        Math.min(remaining, amt), fabricSnapshot, currentTick);
                if (moved > 0L) {
                    movedTotal += moved;
                    remaining -= moved;
                }
            }
        }
        return movedTotal;
    }

    private long moveEntryBetweenTiers(
            int volumeId,
            StoragePartition src,
            byte dstRole,
            long key,
            byte kind,
            long maxAmount,
            FabricSnapshot fabricSnapshot,
            long currentTick
    ) {
        if (maxAmount <= 0L || src == null) {
            return 0L;
        }
        long unitCost = ResourceKind.bandwidthUnitsFor(kind, 1L);
        long srcAvail = this.pool.getRemainingServerBandwidthUnits(src.getServerModuleId(), unitCost);
        long attempt = Math.min(maxAmount, srcAvail);
        if (attempt <= 0L) {
            return 0L;
        }
        int srcVlan = src.getVlanId();
        int keyIdx = CompiledAclSnapshot.keyIndexOf(key);

        int n = this.pool.getPartitionCount();
        for (int i = 0; i < n; i++) {
            StoragePartition dst = this.pool.getPartitionAt(i);
            if (dst == src || dst.getVolumeId() != volumeId || dst.getLayerRoleCode() != dstRole) {
                continue;
            }
            if (dst.getResourceKind() != kind || dst.getRemainingCapacity() <= 0L) {
                continue;
            }
            int dstVlan = dst.getVlanId();
            if (srcVlan != dstVlan
                    && !this.aclSnapshot.hasPermission(srcVlan, dstVlan, keyIdx, RoutePermissions.ITEM_PUSH)) {
                continue;
            }
            long dstAvail = this.pool.getRemainingServerBandwidthUnits(dst.getServerModuleId(), unitCost);
            if (dstAvail <= 0L) {
                continue;
            }
            long fabricAvail = remainingCrossColumnBudget(src, dst, fabricSnapshot);
            if (fabricAvail <= 0L) {
                continue;
            }
            long qty = Math.min(attempt, Math.min(dstAvail, Math.min(fabricAvail, dst.getRemainingCapacity())));
            if (qty <= 0L) {
                continue;
            }
            long inserted = dst.insert(key, qty, false);
            if (inserted > 0L) {
                src.extract(key, inserted, false);
                src.markIoActivity(currentTick);
                dst.markIoActivity(currentTick);
                long bwSub = inserted * unitCost;
                this.pool.consumeServerBandwidthSubUnits(src.getServerModuleId(), bwSub);
                this.pool.consumeServerBandwidthSubUnits(dst.getServerModuleId(), bwSub);
                consumeCrossColumnBudget(src, dst, inserted);
                return inserted;
            }
        }
        return 0L;
    }

    private boolean findColdestUnpinnedEntry(int volumeId, byte roleCode, byte kindFilter) {
        this.scratchColdPartition = null;
        this.scratchColdKey = ResourceKey.EMPTY;
        this.scratchColdHeat = Integer.MAX_VALUE;
        this.scratchColdAmount = 0L;

        int n = this.pool.getPartitionCount();
        for (int i = 0; i < n; i++) {
            StoragePartition p = this.pool.getPartitionAt(i);
            if (p.getVolumeId() != volumeId || p.getLayerRoleCode() != roleCode || p.getUsedAmount() <= 0L) {
                continue;
            }
            if (kindFilter != 0 && p.getResourceKind() != kindFilter) {
                continue;
            }
            int len = p.rawTableLength();
            for (int s = 0; s < len; s++) {
                long key = p.rawKeyAt(s);
                if (key == ResourceKey.EMPTY) {
                    continue;
                }
                long amt = p.rawAmountAt(s);
                if (amt <= 0L) {
                    continue;
                }
                if (resolvePolicy(volumeId, key) == TieringPolicy.PIN_TO_HOT) {
                    continue;
                }
                int heat = this.heatTracker.getHeatForKey(key);
                if (heat < this.scratchColdHeat) {
                    this.scratchColdHeat = heat;
                    this.scratchColdKey = key;
                    this.scratchColdAmount = amt;
                    this.scratchColdPartition = p;
                    if (heat == 0) {
                        return true;
                    }
                }
            }
        }
        return this.scratchColdPartition != null;
    }

    private long remainingCrossColumnBudget(StoragePartition src, StoragePartition dst, FabricSnapshot snapshot) {
        int srcCol = src.getRackColumnIndex();
        int dstCol = dst.getRackColumnIndex();
        int srcVlan = src.getVlanId();
        int dstVlan = dst.getVlanId();
        if (srcCol < 0 || dstCol < 0 || (srcCol == dstCol && srcVlan == dstVlan)
                || snapshot == null || snapshot == FabricSnapshot.EMPTY) {
            // Same column & VLAN (ToR backplane) or unconfigured fabric -> unthrottled by inter-column fabric
            return Long.MAX_VALUE;
        }
        long pairKey = (srcVlan == dstVlan)
                ? FabricSnapshot.packKey(srcCol, dstCol, srcVlan)
                : FabricSnapshot.packInterVlanKey(srcCol, dstCol, srcVlan, dstVlan);
        for (int i = 0; i < this.fabricPairCount; i++) {
            if (this.fabricPairKeys[i] == pairKey) {
                return this.fabricPairRemaining[i];
            }
        }
        long allowed = (srcVlan == dstVlan)
                ? snapshot.getAllowedItemsPerTick(srcCol, dstCol, srcVlan)
                : snapshot.getAllowedItemsPerTick(srcCol, dstCol, srcVlan, dstVlan);
        if (this.fabricPairCount < FABRIC_PAIR_SCRATCH_CAP) {
            this.fabricPairKeys[this.fabricPairCount] = pairKey;
            this.fabricPairRemaining[this.fabricPairCount] = allowed;
            this.fabricPairCount++;
        }
        return allowed;
    }

    private void consumeCrossColumnBudget(StoragePartition src, StoragePartition dst, long items) {
        int srcCol = src.getRackColumnIndex();
        int dstCol = dst.getRackColumnIndex();
        int srcVlan = src.getVlanId();
        int dstVlan = dst.getVlanId();
        if (srcCol < 0 || dstCol < 0 || (srcCol == dstCol && srcVlan == dstVlan) || items <= 0L) {
            return;
        }
        long pairKey = (srcVlan == dstVlan)
                ? FabricSnapshot.packKey(srcCol, dstCol, srcVlan)
                : FabricSnapshot.packInterVlanKey(srcCol, dstCol, srcVlan, dstVlan);
        for (int i = 0; i < this.fabricPairCount; i++) {
            if (this.fabricPairKeys[i] == pairKey) {
                long next = this.fabricPairRemaining[i] - items;
                this.fabricPairRemaining[i] = Math.max(0L, next);
                return;
            }
        }
    }

    private long insertIntoRole(
            int volumeId,
            byte roleCode,
            long key,
            byte kind,
            long amount,
            boolean throttled,
            boolean simulate,
            long currentTick,
            boolean anyVolume
    ) {
        return insertIntoRoleWithVlanGuard(volumeId, roleCode, key, kind, amount, throttled, simulate, currentTick, anyVolume, 0);
    }

    private long insertIntoRoleWithVlanGuard(
            int volumeId,
            byte roleCode,
            long key,
            byte kind,
            long amount,
            boolean throttled,
            boolean simulate,
            long currentTick,
            boolean anyVolume,
            int requiredSrcVlan
    ) {
        if (amount <= 0L) {
            return 0L;
        }
        long remaining = amount;
        long unitCost = ResourceKind.bandwidthUnitsFor(kind, 1L);
        int keyIdx = (requiredSrcVlan > 0) ? CompiledAclSnapshot.keyIndexOf(key) : 0;
        int n = this.pool.getPartitionCount();

        // Pass 1: defragmentation (partitions already containing key)
        for (int i = 0; i < n && remaining > 0L; i++) {
            StoragePartition p = this.pool.getPartitionAt(i);
            if ((!anyVolume && p.getVolumeId() != volumeId)
                    || p.getLayerRoleCode() != roleCode
                    || p.getResourceKind() != kind
                    || p.getRemainingCapacity() <= 0L
                    || p.getAmount(key) <= 0L) {
                continue;
            }
            if (requiredSrcVlan > 0
                    && p.getVlanId() != requiredSrcVlan
                    && !this.aclSnapshot.hasPermission(requiredSrcVlan, p.getVlanId(), keyIdx, RoutePermissions.ITEM_PUSH)) {
                continue;
            }
            long attempt = remaining;
            if (throttled) {
                long bwAvail = this.pool.getRemainingServerBandwidthUnits(p.getServerModuleId(), unitCost);
                if (bwAvail <= 0L) {
                    continue;
                }
                if (bwAvail < attempt) {
                    attempt = bwAvail;
                }
            }
            long ins = p.insert(key, attempt, simulate);
            if (ins > 0L) {
                if (!simulate) {
                    p.markIoActivity(currentTick);
                    if (throttled) {
                        this.pool.consumeServerBandwidthSubUnits(p.getServerModuleId(), ins * unitCost);
                    }
                }
                remaining -= ins;
            }
        }

        // Pass 2: free space
        for (int i = 0; i < n && remaining > 0L; i++) {
            StoragePartition p = this.pool.getPartitionAt(i);
            if ((!anyVolume && p.getVolumeId() != volumeId)
                    || p.getLayerRoleCode() != roleCode
                    || p.getResourceKind() != kind
                    || p.getRemainingCapacity() <= 0L
                    || p.getAmount(key) > 0L) {
                continue;
            }
            if (requiredSrcVlan > 0
                    && p.getVlanId() != requiredSrcVlan
                    && !this.aclSnapshot.hasPermission(requiredSrcVlan, p.getVlanId(), keyIdx, RoutePermissions.ITEM_PUSH)) {
                continue;
            }
            long attempt = remaining;
            if (throttled) {
                long bwAvail = this.pool.getRemainingServerBandwidthUnits(p.getServerModuleId(), unitCost);
                if (bwAvail <= 0L) {
                    continue;
                }
                if (bwAvail < attempt) {
                    attempt = bwAvail;
                }
            }
            long ins = p.insert(key, attempt, simulate);
            if (ins > 0L) {
                if (!simulate) {
                    p.markIoActivity(currentTick);
                    if (throttled) {
                        this.pool.consumeServerBandwidthSubUnits(p.getServerModuleId(), ins * unitCost);
                    }
                }
                remaining -= ins;
            }
        }
        return amount - remaining;
    }

    private long extractFromRole(
            int volumeId,
            byte roleCode,
            long key,
            byte kind,
            long amount,
            boolean throttled,
            boolean simulate,
            long currentTick,
            boolean anyVolume
    ) {
        if (amount <= 0L) {
            return 0L;
        }
        long remaining = amount;
        long unitCost = ResourceKind.bandwidthUnitsFor(kind, 1L);
        int n = this.pool.getPartitionCount();
        for (int i = 0; i < n && remaining > 0L; i++) {
            StoragePartition p = this.pool.getPartitionAt(i);
            if ((!anyVolume && volumeId >= 0 && p.getVolumeId() != volumeId)
                    || p.getLayerRoleCode() != roleCode
                    || p.getResourceKind() != kind
                    || p.getUsedAmount() <= 0L) {
                continue;
            }
            long attempt = remaining;
            if (throttled) {
                long bwAvail = this.pool.getRemainingServerBandwidthUnits(p.getServerModuleId(), unitCost);
                if (bwAvail <= 0L) {
                    continue;
                }
                if (bwAvail < attempt) {
                    attempt = bwAvail;
                }
            }
            long ext = p.extract(key, attempt, simulate);
            if (ext > 0L) {
                if (!simulate) {
                    p.markIoActivity(currentTick);
                    if (throttled) {
                        this.pool.consumeServerBandwidthSubUnits(p.getServerModuleId(), ext * unitCost);
                    }
                }
                remaining -= ext;
            }
        }
        return amount - remaining;
    }

    private boolean hasMountedCapacity(int volumeId, byte roleCode, byte kind) {
        for (int i = 0, n = this.pool.getPartitionCount(); i < n; i++) {
            StoragePartition p = this.pool.getPartitionAt(i);
            if (p.getVolumeId() == volumeId && p.getLayerRoleCode() == roleCode
                    && p.getResourceKind() == kind && p.getCapacity() > 0L) {
                return true;
            }
        }
        return false;
    }

    private boolean hasAnyTierCapacity(int volumeId, byte roleCode) {
        for (int i = 0, n = this.pool.getPartitionCount(); i < n; i++) {
            StoragePartition p = this.pool.getPartitionAt(i);
            if (p.getVolumeId() == volumeId && p.getLayerRoleCode() == roleCode && p.getCapacity() > 0L) {
                return true;
            }
        }
        return false;
    }

    private boolean isTierFull(int volumeId, byte roleCode, byte kind) {
        for (int i = 0, n = this.pool.getPartitionCount(); i < n; i++) {
            StoragePartition p = this.pool.getPartitionAt(i);
            if (p.getVolumeId() == volumeId && p.getLayerRoleCode() == roleCode
                    && p.getResourceKind() == kind && p.getRemainingCapacity() > 0L) {
                return false;
            }
        }
        return true;
    }

    private int findVolumeIndex(int volumeId) {
        final int[] ids = this.volumeIds;
        for (int i = 0, n = this.volumeCount; i < n; i++) {
            if (ids[i] == volumeId) {
                return i;
            }
        }
        return -1;
    }

    private void growVolumes() {
        int newCap = this.volumeIds.length << 1;
        this.volumeIds = Arrays.copyOf(this.volumeIds, newCap);
        this.configs = Arrays.copyOf(this.configs, newCap);
        this.tier0DestagingActive = Arrays.copyOf(this.tier0DestagingActive, newCap);
        this.tier1DestagingActive = Arrays.copyOf(this.tier1DestagingActive, newCap);
        this.volumeBypassedThisTick = Arrays.copyOf(this.volumeBypassedThisTick, newCap);
        this.tier0ReadHits = Arrays.copyOf(this.tier0ReadHits, newCap);
        this.tier12ReadMisses = Arrays.copyOf(this.tier12ReadMisses, newCap);
        this.tickDestaged = Arrays.copyOf(this.tickDestaged, newCap);
        this.tickPromoted = Arrays.copyOf(this.tickPromoted, newCap);
        this.tickBypass = Arrays.copyOf(this.tickBypass, newCap);
        this.rollingDestagedSum = Arrays.copyOf(this.rollingDestagedSum, newCap);
        this.rollingPromotedSum = Arrays.copyOf(this.rollingPromotedSum, newCap);
        this.rollingBypassSum = Arrays.copyOf(this.rollingBypassSum, newCap);
        this.destagedHistory = Arrays.copyOf(this.destagedHistory, newCap * HISTORY_WINDOW);
        this.promotedHistory = Arrays.copyOf(this.promotedHistory, newCap * HISTORY_WINDOW);
        this.bypassHistory = Arrays.copyOf(this.bypassHistory, newCap * HISTORY_WINDOW);
    }

    private void putKeyPolicyRaw(int volumeId, long resourceKey, byte codePlusOne) {
        final int[] vols = this.polVolIds;
        final long[] keys = this.polKeys;
        final byte[] codes = this.polCodesPlusOne;
        final int mask = this.polMask;
        int slot = mixPolicy(volumeId, resourceKey, mask);
        while (true) {
            byte c = codes[slot];
            if (c == 0) {
                vols[slot] = volumeId;
                keys[slot] = resourceKey;
                codes[slot] = codePlusOne;
                this.polCount++;
                return;
            }
            if (vols[slot] == volumeId && keys[slot] == resourceKey) {
                codes[slot] = codePlusOne;
                return;
            }
            slot = (slot + 1) & mask;
        }
    }

    private void removePolicySlot(int hole) {
        final int[] vols = this.polVolIds;
        final long[] keys = this.polKeys;
        final byte[] codes = this.polCodesPlusOne;
        final int mask = this.polMask;
        int curr = (hole + 1) & mask;
        while (true) {
            byte c = codes[curr];
            if (c == 0) {
                codes[hole] = 0;
                keys[hole] = ResourceKey.EMPTY;
                vols[hole] = 0;
                return;
            }
            int ideal = mixPolicy(vols[curr], keys[curr], mask);
            if (((curr - ideal) & mask) >= ((curr - hole) & mask)) {
                vols[hole] = vols[curr];
                keys[hole] = keys[curr];
                codes[hole] = c;
                hole = curr;
            }
            curr = (curr + 1) & mask;
        }
    }

    private void growPolicyTable() {
        int newSize = this.polKeys.length << 1;
        int[] oldVols = this.polVolIds;
        long[] oldKeys = this.polKeys;
        byte[] oldCodes = this.polCodesPlusOne;
        this.polVolIds = new int[newSize];
        this.polKeys = new long[newSize];
        this.polCodesPlusOne = new byte[newSize];
        this.polMask = newSize - 1;
        this.polCount = 0;
        for (int i = 0; i < oldCodes.length; i++) {
            if (oldCodes[i] != 0) {
                putKeyPolicyRaw(oldVols[i], oldKeys[i], oldCodes[i]);
            }
        }
    }

    private long lookupTagBitmask(long resourceKey) {
        final long[] table = this.tagKeyTable;
        final long[] masks = this.tagBitmasks;
        final int mask = this.tagKeyMask;
        int slot = mixKey(resourceKey, mask);
        while (true) {
            long existing = table[slot];
            if (existing == resourceKey) {
                return masks[slot];
            }
            if (existing == ResourceKey.EMPTY) {
                return 0L;
            }
            slot = (slot + 1) & mask;
        }
    }

    private void growTagKeyTable() {
        int newSize = this.tagKeyTable.length << 1;
        long[] oldTable = this.tagKeyTable;
        long[] oldMasks = this.tagBitmasks;
        this.tagKeyTable = new long[newSize];
        this.tagBitmasks = new long[newSize];
        this.tagKeyMask = newSize - 1;
        for (int i = 0; i < oldTable.length; i++) {
            long key = oldTable[i];
            if (key != ResourceKey.EMPTY) {
                int slot = mixKey(key, this.tagKeyMask);
                while (this.tagKeyTable[slot] != ResourceKey.EMPTY) {
                    slot = (slot + 1) & this.tagKeyMask;
                }
                this.tagKeyTable[slot] = key;
                this.tagBitmasks[slot] = oldMasks[i];
            }
        }
    }

    private static int mixPolicy(int volumeId, long key, int mask) {
        long h = (key ^ (volumeId * 0x9E3779B97F4A7C15L)) * 0xBF58476D1CE4E5B9L;
        h ^= (h >>> 32);
        return ((int) h) & mask;
    }

    private static int mixKey(long key, int mask) {
        long h = key * 0x9E3779B97F4A7C15L;
        h ^= (h >>> 32);
        h ^= (h >>> 16);
        return ((int) h) & mask;
    }

    private static long saturatingAdd(long a, long b) {
        long sum = a + b;
        return (sum < 0L) ? Long.MAX_VALUE : sum;
    }
}
