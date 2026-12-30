package de.mts.beyondstorage.neoforge.hsm;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.rack.RackModuleKind;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKeyInterner;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import de.mts.beyondstorage.core.storage.hsm.HsmTieringEngine;
import de.mts.beyondstorage.core.storage.hsm.StorageLayerRole;
import de.mts.beyondstorage.core.storage.hsm.StorageVolumeConfig;
import de.mts.beyondstorage.core.storage.hsm.TieringPolicy;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure FML-free controller managing per-network HSM volumes, manual server/partition role
 * overrides, item/tag tiering policies, serialization records, and UI action dispatch.
 *
 * <p>Safe to exercise directly in headless JUnit 5 tests without Minecraft bootstrap.
 */
public final class HsmNetworkController {
    public static final int MAX_VOLUMES = 16;
    public static final int MAX_POLICIES = 128;

    public static final byte ACTION_SET_SERVER_ROLE = 0;
    public static final byte ACTION_SET_SERVER_VOLUME = 1;
    public static final byte ACTION_UPDATE_VOLUME_CONFIG = 2;
    public static final byte ACTION_CREATE_VOLUME = 3;
    public static final byte ACTION_DELETE_VOLUME = 4;
    public static final byte ACTION_UPSERT_POLICY = 5;
    public static final byte ACTION_REMOVE_POLICY = 6;

    public static final byte REACH_LOCAL = de.mts.beyondstorage.core.controlplane.CompiledControlPlaneSnapshot.REACH_LOCAL;
    public static final byte REACH_ROUTED = de.mts.beyondstorage.core.controlplane.CompiledControlPlaneSnapshot.REACH_ROUTED;
    public static final byte REACH_UNREACHABLE = de.mts.beyondstorage.core.controlplane.CompiledControlPlaneSnapshot.REACH_UNREACHABLE;

    public static boolean isReachableCode(byte reachabilityCode) {
        return reachabilityCode == REACH_LOCAL || reachabilityCode == REACH_ROUTED;
    }

    public record VolumeSavedRecord(
            int volumeId,
            String name,
            float tier0High,
            float tier0Low,
            float tier1High,
            float tier1Low,
            int promoHeat,
            int decayIntervalTicks
    ) {
        public static final Codec<VolumeSavedRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.fieldOf("id").forGetter(VolumeSavedRecord::volumeId),
                Codec.STRING.optionalFieldOf("name", "Volume").forGetter(VolumeSavedRecord::name),
                Codec.FLOAT.optionalFieldOf("t0_high", StorageVolumeConfig.DEFAULT_T0_HIGH).forGetter(VolumeSavedRecord::tier0High),
                Codec.FLOAT.optionalFieldOf("t0_low", StorageVolumeConfig.DEFAULT_T0_LOW).forGetter(VolumeSavedRecord::tier0Low),
                Codec.FLOAT.optionalFieldOf("t1_high", StorageVolumeConfig.DEFAULT_T1_HIGH).forGetter(VolumeSavedRecord::tier1High),
                Codec.FLOAT.optionalFieldOf("t1_low", StorageVolumeConfig.DEFAULT_T1_LOW).forGetter(VolumeSavedRecord::tier1Low),
                Codec.INT.optionalFieldOf("promo_heat", StorageVolumeConfig.DEFAULT_PROMOTION_HEAT).forGetter(VolumeSavedRecord::promoHeat),
                Codec.INT.optionalFieldOf("decay_ticks", StorageVolumeConfig.DEFAULT_DECAY_INTERVAL_TICKS).forGetter(VolumeSavedRecord::decayIntervalTicks)
        ).apply(instance, VolumeSavedRecord::new));

        public StorageVolumeConfig toCore() {
            return new StorageVolumeConfig(
                    this.volumeId, this.name, this.tier0High, this.tier0Low,
                    this.tier1High, this.tier1Low, this.promoHeat, this.decayIntervalTicks
            );
        }

        public static VolumeSavedRecord fromCore(StorageVolumeConfig cfg) {
            return new VolumeSavedRecord(
                    cfg.volumeId(), cfg.name(), cfg.tier0HighWatermark(), cfg.tier0LowWatermark(),
                    cfg.tier1HighWatermark(), cfg.tier1LowWatermark(),
                    cfg.promotionHeatThreshold(), cfg.decayIntervalTicks()
            );
        }
    }

    public record ServerAssignmentRecord(long serverModuleId, int volumeId, byte manualRoleCode) {
        public static final Codec<ServerAssignmentRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.LONG.fieldOf("server_id").forGetter(ServerAssignmentRecord::serverModuleId),
                Codec.INT.optionalFieldOf("volume_id", 0).forGetter(ServerAssignmentRecord::volumeId),
                Codec.BYTE.optionalFieldOf("role", StorageLayerRole.UNASSIGNED_CODE).forGetter(ServerAssignmentRecord::manualRoleCode)
        ).apply(instance, ServerAssignmentRecord::new));
    }

    public record PartitionAssignmentRecord(long partitionId, int volumeId, byte roleCode, boolean manualOverride) {
        public static final Codec<PartitionAssignmentRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.LONG.fieldOf("partition_id").forGetter(PartitionAssignmentRecord::partitionId),
                Codec.INT.optionalFieldOf("volume_id", 0).forGetter(PartitionAssignmentRecord::volumeId),
                Codec.BYTE.optionalFieldOf("role", StorageLayerRole.UNASSIGNED_CODE).forGetter(PartitionAssignmentRecord::roleCode),
                Codec.BOOL.optionalFieldOf("manual", false).forGetter(PartitionAssignmentRecord::manualOverride)
        ).apply(instance, PartitionAssignmentRecord::new));
    }

    public record PolicyRuleRecord(int volumeId, boolean isTag, String targetId, byte policyCode) {
        public static final Codec<PolicyRuleRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.optionalFieldOf("volume_id", 0).forGetter(PolicyRuleRecord::volumeId),
                Codec.BOOL.optionalFieldOf("is_tag", false).forGetter(PolicyRuleRecord::isTag),
                Codec.STRING.fieldOf("target").forGetter(PolicyRuleRecord::targetId),
                Codec.BYTE.optionalFieldOf("policy", TieringPolicy.AUTO_TIER.code()).forGetter(PolicyRuleRecord::policyCode)
        ).apply(instance, PolicyRuleRecord::new));

        public PolicyRuleRecord {
            targetId = (targetId == null) ? "" : targetId.trim().toLowerCase(Locale.ROOT);
            volumeId = Math.max(0, volumeId);
        }
    }

    public record NetworkHsmSavedRecord(
            List<VolumeSavedRecord> volumes,
            List<ServerAssignmentRecord> serverAssignments,
            List<PartitionAssignmentRecord> partitionAssignments,
            List<PolicyRuleRecord> policies,
            int nextVolumeId
    ) {
        public static final NetworkHsmSavedRecord EMPTY =
                new NetworkHsmSavedRecord(List.of(), List.of(), List.of(), List.of(), 1);

        public static final Codec<NetworkHsmSavedRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                VolumeSavedRecord.CODEC.listOf().optionalFieldOf("volumes", List.of()).forGetter(NetworkHsmSavedRecord::volumes),
                ServerAssignmentRecord.CODEC.listOf().optionalFieldOf("servers", List.of()).forGetter(NetworkHsmSavedRecord::serverAssignments),
                PartitionAssignmentRecord.CODEC.listOf().optionalFieldOf("partitions", List.of()).forGetter(NetworkHsmSavedRecord::partitionAssignments),
                PolicyRuleRecord.CODEC.listOf().optionalFieldOf("policies", List.of()).forGetter(NetworkHsmSavedRecord::policies),
                Codec.INT.optionalFieldOf("next_volume_id", 1).forGetter(NetworkHsmSavedRecord::nextVolumeId)
        ).apply(instance, NetworkHsmSavedRecord::new));

        public NetworkHsmSavedRecord {
            volumes = (volumes == null) ? List.of() : List.copyOf(volumes);
            serverAssignments = (serverAssignments == null) ? List.of() : List.copyOf(serverAssignments);
            partitionAssignments = (partitionAssignments == null) ? List.of() : List.copyOf(partitionAssignments);
            policies = (policies == null) ? List.of() : List.copyOf(policies);
            nextVolumeId = Math.max(1, nextVolumeId);
        }
    }

    public record ServerHardwareMeta(
            String customName,
            byte mediaCode,
            String mediaSummary,
            String mediaDetail
    ) {
        public ServerHardwareMeta {
            customName = de.mts.beyondstorage.core.rack.ServerIdentity.sanitizeCustomName(customName);
            mediaSummary = (mediaSummary == null) ? "" : mediaSummary;
            mediaDetail = (mediaDetail == null) ? "" : mediaDetail;
        }
    }

    public record HsmServerNode(
            long serverModuleId,
            long rackId,
            int baseU,
            int heightU,
            int volumeId,
            byte roleCode,
            boolean manualOverride,
            long used,
            long capacity,
            int partitionCount,
            String customName,
            String shortId,
            byte mediaCode,
            String mediaSummary,
            String mediaDetail,
            long storageBwPerTick,
            int currentHeatHu,
            int maxHeatHu
    ) {
        public HsmServerNode(
                long serverModuleId,
                long rackId,
                int baseU,
                int volumeId,
                byte roleCode,
                boolean manualOverride,
                long used,
                long capacity,
                int partitionCount
        ) {
            this(
                    serverModuleId, rackId, baseU, 1, volumeId, roleCode, manualOverride, used, capacity,
                    partitionCount, "",
                    de.mts.beyondstorage.core.rack.ServerIdentity.formatShortServerId(rackId, baseU, serverModuleId),
                    de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.MEDIA_NONE,
                    partitionCount + "x DRV",
                    partitionCount + "x DRV",
                    0L, 0, 0
            );
        }
    }

    public record HsmVolumeSnapshot(
            int volumeId,
            String name,
            byte status,
            int cacheHitRatePct,
            int tier0FillPct,
            int tier1FillPct,
            int tier2FillPct,
            long tier0Used,
            long tier0Cap,
            long tier1Used,
            long tier1Cap,
            long tier2Used,
            long tier2Cap,
            long destagingItemsPerSec,
            long promotionsPerSec,
            long bypassItemsPerSec,
            int tier0HighPct,
            int tier0LowPct,
            int tier1HighPct,
            int tier1LowPct,
            int promotionHeatThreshold,
            int decayIntervalTicks,
            List<HsmServerNode> servers
    ) {
    }

    private final Map<Integer, StorageVolumeConfig> volumes = new LinkedHashMap<>();
    private final Map<Long, ServerAssignmentRecord> serverAssignments = new LinkedHashMap<>();
    private final Map<Long, PartitionAssignmentRecord> partitionAssignments = new LinkedHashMap<>();
    private final List<PolicyRuleRecord> policyRules = new ArrayList<>();
    private final Map<String, Integer> tagGroupIds = new LinkedHashMap<>();
    private int nextVolumeId = 1;
    private int nextTagGroupId;

    public HsmNetworkController() {
        this.volumes.put(StorageVolumeConfig.DEFAULT_VOLUME_ID, StorageVolumeConfig.defaultVolume());
    }

    public synchronized StorageVolumeConfig getVolume(int volumeId) {
        return this.volumes.get(volumeId);
    }

    public synchronized List<StorageVolumeConfig> listVolumes() {
        List<StorageVolumeConfig> list = new ArrayList<>(this.volumes.values());
        list.sort(Comparator.comparingInt(StorageVolumeConfig::volumeId));
        return list;
    }

    public synchronized List<PolicyRuleRecord> listPolicies() {
        return List.copyOf(this.policyRules);
    }

    public synchronized int getTagGroupId(String tagName) {
        String norm = normalizeTag(tagName);
        if (norm.isEmpty()) {
            return -1;
        }
        return this.tagGroupIds.getOrDefault(norm, -1);
    }

    public synchronized int ensureTagGroupId(String tagName) {
        String norm = normalizeTag(tagName);
        if (norm.isEmpty()) {
            return -1;
        }
        Integer existing = this.tagGroupIds.get(norm);
        if (existing != null) {
            return existing;
        }
        if (this.nextTagGroupId >= 64) {
            return -1;
        }
        int id = this.nextTagGroupId++;
        this.tagGroupIds.put(norm, id);
        return id;
    }

    @FunctionalInterface
    public interface TagMembershipResolver {
        boolean matchesTag(String canonicalItemId, String normalizedTag);
    }

    /**
     * Derives the default HSM layer role for a server module or partition from its drive/bandwidth profile.
     */
    public static StorageLayerRole inferDefaultRole(@Nullable String mediaHint, long maxStorageBwUnitsPerTick) {
        if (mediaHint != null && !mediaHint.isBlank()) {
            StorageLayerRole byMedia = StorageLayerRole.defaultForMediaType(mediaHint);
            if (byMedia != StorageLayerRole.COLD_BULK || mediaHint.toLowerCase(Locale.ROOT).contains("hdd")) {
                return byMedia;
            }
        }
        return StorageLayerRole.defaultForDriveBandwidth(maxStorageBwUnitsPerTick);
    }

    /**
     * Ensures every partition in {@code pool} belonging to mounted servers has a valid HSM volume
     * and layer role, applying manual overrides first and falling back to bandwidth-based defaults.
     */
    public synchronized void syncToNetwork(NetworkState network, @Nullable ResourceKeyInterner interner) {
        syncToNetwork(network, interner, null);
    }

    public synchronized void syncToNetwork(
            NetworkState network,
            @Nullable ResourceKeyInterner interner,
            @Nullable TagMembershipResolver tagResolver
    ) {
        if (network == null) {
            return;
        }
        StoragePool pool = network.getStoragePool();
        HsmTieringEngine hsm = pool.getHsmEngine();

        for (StorageVolumeConfig cfg : this.volumes.values()) {
            hsm.putVolume(cfg);
        }

        // Apply per-rack server & partition assignments
        for (int r = 0; r < network.getRackCount(); r++) {
            RackState rack = network.getRackAt(r);
            for (int u = 0; u < CoreConstants.RACK_UNITS; u++) {
                RackModuleSpec mod = rack.getModuleAtBaseU(u);
                if (mod == null || mod.getKind() != RackModuleKind.SERVER) {
                    continue;
                }
                long srvId = mod.getModuleId();
                ServerAssignmentRecord srvAssign = this.serverAssignments.get(srvId);
                int targetVol = (srvAssign != null && this.volumes.containsKey(srvAssign.volumeId()))
                        ? srvAssign.volumeId()
                        : StorageVolumeConfig.DEFAULT_VOLUME_ID;
                StorageLayerRole srvManual = (srvAssign != null)
                        ? StorageLayerRole.fromCode(srvAssign.manualRoleCode())
                        : null;
                StorageLayerRole inferredSrvRole = StorageLayerRole.defaultForDriveBandwidth(mod.getMaxStorageBwUnitsPerTick());

                long[] partIds = mod.getPartitionIds();
                for (long partId : partIds) {
                    StoragePartition part = pool.getPartition(partId);
                    if (part == null) {
                        continue;
                    }
                    PartitionAssignmentRecord pAssign = this.partitionAssignments.get(partId);
                    if (pAssign != null && pAssign.manualOverride()) {
                        int pVol = this.volumes.containsKey(pAssign.volumeId()) ? pAssign.volumeId() : targetVol;
                        StorageLayerRole pRole = StorageLayerRole.fromCode(pAssign.roleCode());
                        part.setVolumeId(pVol);
                        part.setLayerRole(pRole != null ? pRole : inferredSrvRole, true);
                    } else if (srvManual != null) {
                        part.setVolumeId(targetVol);
                        part.setLayerRole(srvManual, true);
                    } else {
                        part.setVolumeId(targetVol);
                        if (!part.isManualLayerRoleOverride() || part.getLayerRoleCode() == StorageLayerRole.UNASSIGNED_CODE) {
                            part.setLayerRole(inferredSrvRole, false);
                        }
                    }
                }
            }
        }
        pool.refreshHsmAssignedFlag();
        applyPoliciesToEngine(hsm, interner, tagResolver);
    }

    public synchronized void applyPoliciesToEngine(HsmTieringEngine hsm, @Nullable ResourceKeyInterner interner) {
        applyPoliciesToEngine(hsm, interner, null);
    }

    public synchronized void applyPoliciesToEngine(
            HsmTieringEngine hsm,
            @Nullable ResourceKeyInterner interner,
            @Nullable TagMembershipResolver tagResolver
    ) {
        if (hsm == null) {
            return;
        }
        for (int volId : this.volumes.keySet()) {
            hsm.clearPoliciesForVolume(volId);
        }
        List<int[]> activeTagGroups = null;
        List<String> activeTagNames = null;
        for (PolicyRuleRecord rule : this.policyRules) {
            TieringPolicy policy = TieringPolicy.fromCode(rule.policyCode());
            if (policy == TieringPolicy.AUTO_TIER || rule.targetId().isEmpty()) {
                continue;
            }
            if (rule.isTag()) {
                int groupId = ensureTagGroupId(rule.targetId());
                if (groupId >= 0) {
                    hsm.setTagPolicy(rule.volumeId(), groupId, policy);
                    if (tagResolver != null && interner != null) {
                        if (activeTagGroups == null) {
                            activeTagGroups = new ArrayList<>();
                            activeTagNames = new ArrayList<>();
                        }
                        String norm = normalizeTag(rule.targetId());
                        if (!activeTagNames.contains(norm)) {
                            activeTagNames.add(norm);
                            activeTagGroups.add(new int[]{groupId});
                        }
                    }
                }
            } else if (interner != null) {
                long key = interner.intern(ResourceKind.ITEM, rule.targetId());
                hsm.setKeyPolicy(rule.volumeId(), key, policy);
            }
        }
        if (tagResolver != null && interner != null && activeTagNames != null && !activeTagNames.isEmpty()) {
            final List<String> tagNames = activeTagNames;
            final List<int[]> tagGroups = activeTagGroups;
            interner.exportAll((key, canonicalId) -> {
                if (ResourceKey.kindOf(key) != ResourceKind.ITEM) {
                    return;
                }
                for (int i = 0; i < tagNames.size(); i++) {
                    if (tagResolver.matchesTag(canonicalId, tagNames.get(i))) {
                        hsm.bindKeyToTagGroup(key, tagGroups.get(i)[0]);
                    }
                }
            });
        }
    }

    /**
     * Binds a newly interned item key to any active tag-policy groups so live tag rules take
     * effect immediately on first insert without re-scanning the entire interner.
     */
    public synchronized void bindKeyToActiveTagPolicies(
            long resourceKey,
            @Nullable String canonicalId,
            HsmTieringEngine hsm,
            @Nullable TagMembershipResolver tagResolver
    ) {
        if (this.policyRules.isEmpty() || tagResolver == null || canonicalId == null
                || resourceKey == ResourceKey.EMPTY || ResourceKey.kindOf(resourceKey) != ResourceKind.ITEM) {
            return;
        }
        for (PolicyRuleRecord rule : this.policyRules) {
            if (!rule.isTag()) {
                continue;
            }
            TieringPolicy policy = TieringPolicy.fromCode(rule.policyCode());
            if (policy == TieringPolicy.AUTO_TIER) {
                continue;
            }
            int groupId = ensureTagGroupId(rule.targetId());
            if (groupId >= 0 && tagResolver.matchesTag(canonicalId, normalizeTag(rule.targetId()))) {
                hsm.bindKeyToTagGroup(resourceKey, groupId);
            }
        }
    }

    public synchronized boolean handleAction(
            byte action,
            int volumeId,
            long serverModuleId,
            byte roleCode,
            int paramA,
            int paramB,
            String text,
            NetworkState network,
            @Nullable ResourceKeyInterner interner
    ) {
        return handleAction(action, volumeId, serverModuleId, roleCode, paramA, paramB, text, network, interner, null);
    }

    public synchronized boolean handleAction(
            byte action,
            int volumeId,
            long serverModuleId,
            byte roleCode,
            int paramA,
            int paramB,
            String text,
            NetworkState network,
            @Nullable ResourceKeyInterner interner,
            @Nullable TagMembershipResolver tagResolver
    ) {
        boolean changed = switch (action) {
            case ACTION_SET_SERVER_ROLE -> setServerRole(serverModuleId, roleCode);
            case ACTION_SET_SERVER_VOLUME -> setServerVolume(serverModuleId, paramA);
            case ACTION_UPDATE_VOLUME_CONFIG -> updateVolumeConfig(volumeId, roleCode, paramA, paramB, text);
            case ACTION_CREATE_VOLUME -> createVolume(text) >= 0;
            case ACTION_DELETE_VOLUME -> deleteVolume(volumeId);
            case ACTION_UPSERT_POLICY -> upsertPolicy(volumeId, paramA != 0, text, TieringPolicy.fromCode(roleCode));
            case ACTION_REMOVE_POLICY -> removePolicy(volumeId, paramA != 0, text);
            default -> false;
        };
        if (changed && network != null) {
            syncToNetwork(network, interner, tagResolver);
        }
        return changed;
    }

    public synchronized boolean setServerRole(long serverModuleId, byte roleCode) {
        if (serverModuleId == 0L) {
            return false;
        }
        ServerAssignmentRecord existing = this.serverAssignments.get(serverModuleId);
        int volId = (existing != null) ? existing.volumeId() : StorageVolumeConfig.DEFAULT_VOLUME_ID;
        byte normalized = (StorageLayerRole.fromCode(roleCode) != null) ? roleCode : StorageLayerRole.UNASSIGNED_CODE;
        ServerAssignmentRecord updated = new ServerAssignmentRecord(serverModuleId, volId, normalized);
        if (updated.equals(existing)) {
            return false;
        }
        this.serverAssignments.put(serverModuleId, updated);
        return true;
    }

    public synchronized boolean setServerVolume(long serverModuleId, int targetVolumeId) {
        if (serverModuleId == 0L || !this.volumes.containsKey(targetVolumeId)) {
            return false;
        }
        ServerAssignmentRecord existing = this.serverAssignments.get(serverModuleId);
        byte role = (existing != null) ? existing.manualRoleCode() : StorageLayerRole.UNASSIGNED_CODE;
        ServerAssignmentRecord updated = new ServerAssignmentRecord(serverModuleId, targetVolumeId, role);
        if (updated.equals(existing)) {
            return false;
        }
        this.serverAssignments.put(serverModuleId, updated);
        return true;
    }

    /**
     * Atomically updates tier roles and/or volumes for a batch of server module IDs and executes
     * exactly one {@link #syncToNetwork} pass at the end (zero tick-loop allocation spike).
     *
     * @return number of distinct servers whose assignment changed.
     */
    public synchronized int bulkAssignServers(
            long[] serverModuleIds,
            boolean applyRole,
            byte roleCode,
            boolean applyVolume,
            int targetVolumeId,
            @Nullable NetworkState network,
            @Nullable ResourceKeyInterner interner,
            @Nullable TagMembershipResolver tagResolver
    ) {
        if (serverModuleIds == null || serverModuleIds.length == 0 || (!applyRole && !applyVolume)) {
            return 0;
        }
        if (applyVolume && !this.volumes.containsKey(targetVolumeId)) {
            return 0;
        }
        byte normalizedRole = (StorageLayerRole.fromCode(roleCode) != null)
                ? roleCode
                : StorageLayerRole.UNASSIGNED_CODE;
        int changedCount = 0;
        for (long serverModuleId : serverModuleIds) {
            if (serverModuleId == 0L) {
                continue;
            }
            ServerAssignmentRecord existing = this.serverAssignments.get(serverModuleId);
            int nextVol = applyVolume
                    ? targetVolumeId
                    : (existing != null ? existing.volumeId() : StorageVolumeConfig.DEFAULT_VOLUME_ID);
            byte nextRole = applyRole
                    ? normalizedRole
                    : (existing != null ? existing.manualRoleCode() : StorageLayerRole.UNASSIGNED_CODE);
            ServerAssignmentRecord updated = new ServerAssignmentRecord(serverModuleId, nextVol, nextRole);
            if (!updated.equals(existing)) {
                this.serverAssignments.put(serverModuleId, updated);
                changedCount++;
            }
        }
        if (changedCount > 0 && network != null) {
            // Clear conflicting manual partition overrides for the bulk-reassigned servers.
            for (int r = 0; r < network.getRackCount(); r++) {
                RackState rack = network.getRackAt(r);
                for (int u = 0; u < CoreConstants.RACK_UNITS; u++) {
                    RackModuleSpec mod = rack.getModuleAtBaseU(u);
                    if (mod == null || mod.getKind() != RackModuleKind.SERVER) {
                        continue;
                    }
                    long srvId = mod.getModuleId();
                    if (!containsLong(serverModuleIds, srvId)) {
                        continue;
                    }
                    for (long pid : mod.getPartitionIds()) {
                        this.partitionAssignments.remove(pid);
                    }
                }
            }
            syncToNetwork(network, interner, tagResolver);
        }
        return changedCount;
    }

    private static boolean containsLong(long[] arr, long target) {
        for (long v : arr) {
            if (v == target) {
                return true;
            }
        }
        return false;
    }

    public synchronized int createVolume(String rawName) {
        if (this.volumes.size() >= MAX_VOLUMES) {
            return -1;
        }
        int id = this.nextVolumeId++;
        String clean = (rawName == null || rawName.isBlank()) ? ("Volume-" + id) : rawName.trim();
        if (clean.length() > 24) {
            clean = clean.substring(0, 24);
        }
        this.volumes.put(id, StorageVolumeConfig.defaultForId(id, clean));
        return id;
    }

    public synchronized boolean deleteVolume(int volumeId) {
        if (volumeId == StorageVolumeConfig.DEFAULT_VOLUME_ID || !this.volumes.containsKey(volumeId)) {
            return false;
        }
        this.volumes.remove(volumeId);
        // Move any assigned servers back to Volume 0 cleanly.
        List<Long> keys = new ArrayList<>(this.serverAssignments.keySet());
        for (Long srvId : keys) {
            ServerAssignmentRecord rec = this.serverAssignments.get(srvId);
            if (rec.volumeId() == volumeId) {
                this.serverAssignments.put(srvId, new ServerAssignmentRecord(srvId, StorageVolumeConfig.DEFAULT_VOLUME_ID, rec.manualRoleCode()));
            }
        }
        this.policyRules.removeIf(r -> r.volumeId() == volumeId);
        return true;
    }

    /**
     * Adjusts a volume's watermark, promotion heat, or decay interval.
     * {@code fieldCode}: 0=t0HighPct, 1=t0LowPct, 2=t1HighPct, 3=t1LowPct, 4=promoHeat, 5=decayTicks, 6=name.
     */
    public synchronized boolean updateVolumeConfig(int volumeId, byte fieldCode, int value, int unused, @Nullable String name) {
        StorageVolumeConfig cur = this.volumes.get(volumeId);
        if (cur == null) {
            return false;
        }
        float t0h = cur.tier0HighWatermark();
        float t0l = cur.tier0LowWatermark();
        float t1h = cur.tier1HighWatermark();
        float t1l = cur.tier1LowWatermark();
        int promo = cur.promotionHeatThreshold();
        int decay = cur.decayIntervalTicks();
        String newName = cur.name();

        switch (fieldCode) {
            case 0 -> t0h = Math.clamp(value / 100.0f, 0.10f, 1.00f);
            case 1 -> t0l = Math.clamp(value / 100.0f, 0.05f, t0h);
            case 2 -> t1h = Math.clamp(value / 100.0f, 0.10f, 1.00f);
            case 3 -> t1l = Math.clamp(value / 100.0f, 0.05f, t1h);
            case 4 -> promo = Math.clamp(value, 1, 65_535);
            case 5 -> decay = Math.clamp(value, 1, 1200);
            case 6 -> {
                if (name != null && !name.isBlank()) {
                    newName = name.trim();
                }
            }
            default -> {
                return false;
            }
        }
        StorageVolumeConfig next = new StorageVolumeConfig(volumeId, newName, t0h, t0l, t1h, t1l, promo, decay);
        if (next.equals(cur)) {
            return false;
        }
        this.volumes.put(volumeId, next);
        return true;
    }

    public synchronized boolean upsertPolicy(int volumeId, boolean isTag, String rawTarget, TieringPolicy policy) {
        if (!this.volumes.containsKey(volumeId) || rawTarget == null) {
            return false;
        }
        String target = isTag ? normalizeTag(rawTarget) : rawTarget.trim().toLowerCase(Locale.ROOT);
        if (target.isEmpty() || policy == null || policy == TieringPolicy.AUTO_TIER) {
            return removePolicy(volumeId, isTag, rawTarget);
        }
        for (int i = 0; i < this.policyRules.size(); i++) {
            PolicyRuleRecord r = this.policyRules.get(i);
            if (r.volumeId() == volumeId && r.isTag() == isTag && r.targetId().equals(target)) {
                if (r.policyCode() == policy.code()) {
                    return false;
                }
                this.policyRules.set(i, new PolicyRuleRecord(volumeId, isTag, target, policy.code()));
                return true;
            }
        }
        if (this.policyRules.size() >= MAX_POLICIES) {
            return false;
        }
        this.policyRules.add(new PolicyRuleRecord(volumeId, isTag, target, policy.code()));
        return true;
    }

    public synchronized boolean removePolicy(int volumeId, boolean isTag, String rawTarget) {
        if (rawTarget == null) {
            return false;
        }
        String target = isTag ? normalizeTag(rawTarget) : rawTarget.trim().toLowerCase(Locale.ROOT);
        return this.policyRules.removeIf(r -> r.volumeId() == volumeId && r.isTag() == isTag && r.targetId().equals(target));
    }

    public synchronized NetworkHsmSavedRecord exportSavedRecord() {
        List<VolumeSavedRecord> vols = new ArrayList<>(this.volumes.size());
        for (StorageVolumeConfig cfg : this.volumes.values()) {
            vols.add(VolumeSavedRecord.fromCore(cfg));
        }
        return new NetworkHsmSavedRecord(
                vols,
                List.copyOf(this.serverAssignments.values()),
                List.copyOf(this.partitionAssignments.values()),
                List.copyOf(this.policyRules),
                this.nextVolumeId
        );
    }

    public synchronized void restoreFromSavedRecord(@Nullable NetworkHsmSavedRecord record) {
        this.volumes.clear();
        this.serverAssignments.clear();
        this.partitionAssignments.clear();
        this.policyRules.clear();
        this.volumes.put(StorageVolumeConfig.DEFAULT_VOLUME_ID, StorageVolumeConfig.defaultVolume());
        this.nextVolumeId = 1;

        if (record == null) {
            return;
        }
        int maxId = 0;
        for (VolumeSavedRecord v : record.volumes()) {
            StorageVolumeConfig cfg = v.toCore();
            this.volumes.put(cfg.volumeId(), cfg);
            if (cfg.volumeId() > maxId) {
                maxId = cfg.volumeId();
            }
        }
        this.nextVolumeId = Math.max(record.nextVolumeId(), maxId + 1);
        for (ServerAssignmentRecord s : record.serverAssignments()) {
            this.serverAssignments.put(s.serverModuleId(), s);
        }
        for (PartitionAssignmentRecord p : record.partitionAssignments()) {
            this.partitionAssignments.put(p.partitionId(), p);
        }
        this.policyRules.addAll(record.policies());
    }

    public synchronized List<HsmVolumeSnapshot> buildVolumeSnapshots(NetworkState network) {
        if (network == null) {
            return List.of();
        }
        StoragePool pool = network.getStoragePool();
        HsmTieringEngine hsm = pool.getHsmEngine();
        Map<Integer, List<HsmServerNode>> serversByVol = new LinkedHashMap<>();
        for (int volId : this.volumes.keySet()) {
            serversByVol.put(volId, new ArrayList<>());
        }

        for (int r = 0; r < network.getRackCount(); r++) {
            RackState rack = network.getRackAt(r);
            for (int u = 0; u < CoreConstants.RACK_UNITS; u++) {
                RackModuleSpec mod = rack.getModuleAtBaseU(u);
                if (mod == null || mod.getKind() != RackModuleKind.SERVER) {
                    continue;
                }
                long[] partIds = mod.getPartitionIds();
                if (partIds.length == 0) {
                    continue;
                }
                long used = 0L;
                long cap = 0L;
                int curHeat = mod.getIdleHeatHu();
                int maxHeat = mod.getMaxHeatHu();
                int volId = StorageVolumeConfig.DEFAULT_VOLUME_ID;
                byte roleCode = StorageLayerRole.COLD_BULK.code();
                boolean manual = false;
                boolean foundAny = false;
                for (long partId : partIds) {
                    StoragePartition p = pool.getPartition(partId);
                    if (p == null) {
                        continue;
                    }
                    if (!foundAny) {
                        volId = p.getVolumeId();
                        roleCode = p.getLayerRoleCode() == StorageLayerRole.UNASSIGNED_CODE
                                ? StorageLayerRole.defaultForDriveBandwidth(mod.getMaxStorageBwUnitsPerTick()).code()
                                : p.getLayerRoleCode();
                        manual = p.isManualLayerRoleOverride();
                        foundAny = true;
                    }
                    used += p.getUsedAmount();
                    cap += p.getCapacity();
                    curHeat += p.getCurrentHeatHu();
                    maxHeat += p.getMaxHeatHu();
                }
                if (!foundAny) {
                    continue;
                }
                long bwPerTick = mod.getMaxStorageBwUnitsPerTick() / (long) CoreConstants.SUB_UNITS_PER_BW;
                long avgBw = partIds.length > 0 ? bwPerTick / partIds.length : 0L;
                byte inferredMedia = (avgBw >= 1_000L) ? de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.MEDIA_NVME
                        : (avgBw >= 300L ? de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.MEDIA_SAS
                        : (avgBw >= 80L ? de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.MEDIA_SATA
                        : de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.MEDIA_HDD));
                String mediaTxt = partIds.length + "x " + switch (inferredMedia) {
                    case de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.MEDIA_NVME -> "NVMe";
                    case de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.MEDIA_SAS -> "SAS";
                    case de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.MEDIA_SATA -> "SATA";
                    default -> "HDD";
                };
                String shortId = de.mts.beyondstorage.core.rack.ServerIdentity.formatShortServerId(
                        rack.getRackId(), u, mod.getModuleId());
                serversByVol.computeIfAbsent(volId, k -> new ArrayList<>())
                        .add(new HsmServerNode(
                                mod.getModuleId(), rack.getRackId(), u, mod.getHeightU(),
                                volId, roleCode, manual, used, cap, partIds.length,
                                mod.getCustomName(), shortId, inferredMedia, mediaTxt, mediaTxt,
                                bwPerTick, curHeat, maxHeat
                        ));
            }
        }

        List<StorageVolumeConfig> ordered = listVolumes();
        List<HsmVolumeSnapshot> out = new ArrayList<>(ordered.size());
        for (StorageVolumeConfig cfg : ordered) {
            int vid = cfg.volumeId();
            List<HsmServerNode> srvs = serversByVol.getOrDefault(vid, List.of());
            srvs.sort(Comparator.comparingInt(HsmServerNode::roleCode).thenComparingLong(HsmServerNode::serverModuleId));
            out.add(new HsmVolumeSnapshot(
                    vid,
                    cfg.name(),
                    hsm.getHysteresisStatus(vid),
                    hsm.getCacheHitRatePct(vid),
                    hsm.getTier0FillPct(vid),
                    hsm.getTier1FillPct(vid),
                    hsm.getTier2FillPct(vid),
                    hsm.getTierUsed(vid, StorageLayerRole.HOT_CACHE.code()),
                    hsm.getTierCapacity(vid, StorageLayerRole.HOT_CACHE.code()),
                    hsm.getTierUsed(vid, StorageLayerRole.WARM_ACTIVE.code()),
                    hsm.getTierCapacity(vid, StorageLayerRole.WARM_ACTIVE.code()),
                    hsm.getTierUsed(vid, StorageLayerRole.COLD_BULK.code()),
                    hsm.getTierCapacity(vid, StorageLayerRole.COLD_BULK.code()),
                    hsm.getDestagingItemsPerSec(vid),
                    hsm.getPromotionsPerSec(vid),
                    hsm.getBypassItemsPerSec(vid),
                    cfg.tier0HighPct(),
                    cfg.tier0LowPct(),
                    cfg.tier1HighPct(),
                    cfg.tier1LowPct(),
                    cfg.promotionHeatThreshold(),
                    cfg.decayIntervalTicks(),
                    List.copyOf(srvs)
            ));
        }
        return List.copyOf(out);
    }

    private static String normalizeTag(String raw) {
        if (raw == null) {
            return "";
        }
        String t = raw.trim().toLowerCase(Locale.ROOT);
        if (t.startsWith("#")) {
            t = t.substring(1);
        }
        return t;
    }
}
