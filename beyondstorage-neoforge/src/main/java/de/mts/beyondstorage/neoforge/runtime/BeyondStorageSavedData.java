package de.mts.beyondstorage.neoforge.runtime;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.compute.ComputeProfile;
import de.mts.beyondstorage.core.crafting.CompileStatus;
import de.mts.beyondstorage.core.crafting.CompiledCraftingPlan;
import de.mts.beyondstorage.core.crafting.PinnedPlanCache;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.resource.ResourceKeyInterner;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.component.GateConfigComponent;
import de.mts.beyondstorage.neoforge.component.ManualProcessingPattern;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Overworld-attached, chunk-independent {@link SavedData} storing all Beyond Storage networks,
 * stable {@link ResourceKeyInterner} bindings, offloaded {@link StoragePartition} inventories,
 * monotonic ID generators, UPS charge, topology membership, and GPU research progress.
 *
 * <p>Uses NeoForge/Minecraft {@code 26.1.2} codec-based {@link SavedDataType} with an
 * {@link Identifier} key ({@code beyondstorage:beyondstorage_networks}).
 */
public final class BeyondStorageSavedData extends SavedData {
    public static final Identifier DATA_ID =
            Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "beyondstorage_networks");

    public static final Codec<BeyondStorageSavedData> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.optionalFieldOf("next_network_id", 1L).forGetter(BeyondStorageSavedData::getNextNetworkId),
            Codec.LONG.optionalFieldOf("next_rack_id", 1L).forGetter(BeyondStorageSavedData::getNextRackId),
            Codec.LONG.optionalFieldOf("next_partition_id", 1L).forGetter(BeyondStorageSavedData::getNextPartitionId),
            Codec.LONG.optionalFieldOf("next_module_id", 1L).forGetter(BeyondStorageSavedData::getNextModuleId),
            Codec.LONG.optionalFieldOf("next_gate_id", 1L).forGetter(BeyondStorageSavedData::getNextGateId),
            Codec.LONG.optionalFieldOf("next_extractor_id", 1L).forGetter(BeyondStorageSavedData::getNextExtractorId),
            InternedKeyRecord.CODEC.listOf().optionalFieldOf("interned_keys", List.of())
                    .forGetter(BeyondStorageSavedData::getInternedKeys),
            PartitionRecord.CODEC.listOf().optionalFieldOf("partitions", List.of())
                    .forGetter(BeyondStorageSavedData::getPartitions),
            NetworkRecord.CODEC.listOf().optionalFieldOf("networks", List.of())
                    .forGetter(BeyondStorageSavedData::getNetworks),
            PersistedGateRecord.CODEC.listOf().optionalFieldOf("gates", List.of())
                    .forGetter(BeyondStorageSavedData::getGates),
            PersistedExtractorRecord.CODEC.listOf().optionalFieldOf("extractors", List.of())
                    .forGetter(BeyondStorageSavedData::getExtractors),
            PersistedAccessPointRecord.CODEC.listOf().optionalFieldOf("access_points", List.of())
                    .forGetter(BeyondStorageSavedData::getAccessPoints),
            NodePos.CODEC.listOf().optionalFieldOf("terminals", List.of())
                    .forGetter(BeyondStorageSavedData::getTerminals),
            ResearchAndRouterSavedRecord.CODEC.optionalFieldOf("research_and_routing", ResearchAndRouterSavedRecord.EMPTY)
                    .forGetter(BeyondStorageSavedData::getResearchAndRouting),
            de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint.CODEC.listOf()
                    .optionalFieldOf("server_blueprints", List.of())
                    .forGetter(BeyondStorageSavedData::getServerBlueprints),
            de.mts.beyondstorage.neoforge.controlplane.ControlPlaneSavedRecord.CODEC
                    .optionalFieldOf("control_plane", de.mts.beyondstorage.neoforge.controlplane.ControlPlaneSavedRecord.EMPTY)
                    .forGetter(BeyondStorageSavedData::getControlPlane)
    ).apply(instance, BeyondStorageSavedData::new));

    public static final SavedDataType<BeyondStorageSavedData> TYPE = new SavedDataType<>(
            DATA_ID,
            BeyondStorageSavedData::new,
            CODEC
    );

    private long nextNetworkId = 1L;
    private long nextRackId = 1L;
    private long nextPartitionId = 1L;
    private long nextModuleId = 1L;
    private long nextGateId = 1L;
    private long nextExtractorId = 1L;
    private List<InternedKeyRecord> internedKeys = List.of();
    private List<PartitionRecord> partitions = List.of();
    private List<NetworkRecord> networks = List.of();
    private List<PersistedGateRecord> gates = List.of();
    private List<PersistedExtractorRecord> extractors = List.of();
    private List<PersistedAccessPointRecord> accessPoints = List.of();
    private List<NodePos> terminals = List.of();
    private ResearchAndRouterSavedRecord researchAndRouting = ResearchAndRouterSavedRecord.EMPTY;
    private List<de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint> serverBlueprints = List.of();
    private de.mts.beyondstorage.neoforge.controlplane.ControlPlaneSavedRecord controlPlane =
            de.mts.beyondstorage.neoforge.controlplane.ControlPlaneSavedRecord.EMPTY;

    public BeyondStorageSavedData() {
    }

    public BeyondStorageSavedData(
            long nextNetworkId,
            long nextRackId,
            long nextPartitionId,
            long nextModuleId,
            List<InternedKeyRecord> internedKeys,
            List<PartitionRecord> partitions,
            List<NetworkRecord> networks
    ) {
        this(nextNetworkId, nextRackId, nextPartitionId, nextModuleId, 1L, 1L,
                internedKeys, partitions, networks, List.of(), List.of(), List.of(), List.of());
    }

    public BeyondStorageSavedData(
            long nextNetworkId,
            long nextRackId,
            long nextPartitionId,
            long nextModuleId,
            long nextGateId,
            long nextExtractorId,
            List<InternedKeyRecord> internedKeys,
            List<PartitionRecord> partitions,
            List<NetworkRecord> networks,
            List<PersistedGateRecord> gates,
            List<PersistedExtractorRecord> extractors,
            List<PersistedAccessPointRecord> accessPoints
    ) {
        this(nextNetworkId, nextRackId, nextPartitionId, nextModuleId, nextGateId, nextExtractorId,
                internedKeys, partitions, networks, gates, extractors, accessPoints, List.of());
    }

    public BeyondStorageSavedData(
            long nextNetworkId,
            long nextRackId,
            long nextPartitionId,
            long nextModuleId,
            long nextGateId,
            long nextExtractorId,
            List<InternedKeyRecord> internedKeys,
            List<PartitionRecord> partitions,
            List<NetworkRecord> networks,
            List<PersistedGateRecord> gates,
            List<PersistedExtractorRecord> extractors,
            List<PersistedAccessPointRecord> accessPoints,
            List<NodePos> terminals
    ) {
        this(nextNetworkId, nextRackId, nextPartitionId, nextModuleId, nextGateId, nextExtractorId,
                internedKeys, partitions, networks, gates, extractors, accessPoints, terminals,
                ResearchAndRouterSavedRecord.EMPTY);
    }

    public BeyondStorageSavedData(
            long nextNetworkId,
            long nextRackId,
            long nextPartitionId,
            long nextModuleId,
            long nextGateId,
            long nextExtractorId,
            List<InternedKeyRecord> internedKeys,
            List<PartitionRecord> partitions,
            List<NetworkRecord> networks,
            List<PersistedGateRecord> gates,
            List<PersistedExtractorRecord> extractors,
            List<PersistedAccessPointRecord> accessPoints,
            List<NodePos> terminals,
            ResearchAndRouterSavedRecord researchAndRouting
    ) {
        this(nextNetworkId, nextRackId, nextPartitionId, nextModuleId, nextGateId, nextExtractorId,
                internedKeys, partitions, networks, gates, extractors, accessPoints, terminals,
                researchAndRouting, List.of());
    }

    public BeyondStorageSavedData(
            long nextNetworkId,
            long nextRackId,
            long nextPartitionId,
            long nextModuleId,
            long nextGateId,
            long nextExtractorId,
            List<InternedKeyRecord> internedKeys,
            List<PartitionRecord> partitions,
            List<NetworkRecord> networks,
            List<PersistedGateRecord> gates,
            List<PersistedExtractorRecord> extractors,
            List<PersistedAccessPointRecord> accessPoints,
            List<NodePos> terminals,
            ResearchAndRouterSavedRecord researchAndRouting,
            List<de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint> serverBlueprints
    ) {
        this(nextNetworkId, nextRackId, nextPartitionId, nextModuleId, nextGateId, nextExtractorId,
                internedKeys, partitions, networks, gates, extractors, accessPoints, terminals,
                researchAndRouting, serverBlueprints,
                de.mts.beyondstorage.neoforge.controlplane.ControlPlaneSavedRecord.EMPTY);
    }

    public BeyondStorageSavedData(
            long nextNetworkId,
            long nextRackId,
            long nextPartitionId,
            long nextModuleId,
            long nextGateId,
            long nextExtractorId,
            List<InternedKeyRecord> internedKeys,
            List<PartitionRecord> partitions,
            List<NetworkRecord> networks,
            List<PersistedGateRecord> gates,
            List<PersistedExtractorRecord> extractors,
            List<PersistedAccessPointRecord> accessPoints,
            List<NodePos> terminals,
            ResearchAndRouterSavedRecord researchAndRouting,
            List<de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint> serverBlueprints,
            de.mts.beyondstorage.neoforge.controlplane.ControlPlaneSavedRecord controlPlane
    ) {
        this.nextNetworkId = Math.max(1L, nextNetworkId);
        this.nextRackId = Math.max(1L, nextRackId);
        this.nextPartitionId = Math.max(1L, nextPartitionId);
        this.nextModuleId = Math.max(1L, nextModuleId);
        this.nextGateId = Math.max(1L, nextGateId);
        this.nextExtractorId = Math.max(1L, nextExtractorId);
        this.internedKeys = List.copyOf(internedKeys);
        this.partitions = List.copyOf(partitions);
        this.networks = List.copyOf(networks);
        this.gates = List.copyOf(gates);
        this.extractors = List.copyOf(extractors);
        this.accessPoints = List.copyOf(accessPoints);
        this.terminals = List.copyOf(terminals);
        this.researchAndRouting = (researchAndRouting == null) ? ResearchAndRouterSavedRecord.EMPTY : researchAndRouting;
        this.serverBlueprints = clampBlueprints(serverBlueprints);
        this.controlPlane = (controlPlane == null)
                ? de.mts.beyondstorage.neoforge.controlplane.ControlPlaneSavedRecord.EMPTY
                : controlPlane;
    }

    private static List<de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint> clampBlueprints(
            List<de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint> list
    ) {
        if (list == null || list.isEmpty()) {
            return List.of();
        }
        int max = de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint.MAX_BLUEPRINTS;
        return (list.size() > max) ? List.copyOf(list.subList(0, max)) : List.copyOf(list);
    }

    public void replaceSnapshot(
            long nextNetworkId,
            long nextRackId,
            long nextPartitionId,
            long nextModuleId,
            long nextGateId,
            long nextExtractorId,
            List<InternedKeyRecord> internedKeys,
            List<PartitionRecord> partitions,
            List<NetworkRecord> networks,
            List<PersistedGateRecord> gates,
            List<PersistedExtractorRecord> extractors,
            List<PersistedAccessPointRecord> accessPoints
    ) {
        replaceSnapshot(nextNetworkId, nextRackId, nextPartitionId, nextModuleId, nextGateId, nextExtractorId,
                internedKeys, partitions, networks, gates, extractors, accessPoints, List.of(),
                ResearchAndRouterSavedRecord.EMPTY, List.of());
    }

    public void replaceSnapshot(
            long nextNetworkId,
            long nextRackId,
            long nextPartitionId,
            long nextModuleId,
            long nextGateId,
            long nextExtractorId,
            List<InternedKeyRecord> internedKeys,
            List<PartitionRecord> partitions,
            List<NetworkRecord> networks,
            List<PersistedGateRecord> gates,
            List<PersistedExtractorRecord> extractors,
            List<PersistedAccessPointRecord> accessPoints,
            List<NodePos> terminals
    ) {
        replaceSnapshot(nextNetworkId, nextRackId, nextPartitionId, nextModuleId, nextGateId, nextExtractorId,
                internedKeys, partitions, networks, gates, extractors, accessPoints, terminals,
                ResearchAndRouterSavedRecord.EMPTY, List.of());
    }

    public void replaceSnapshot(
            long nextNetworkId,
            long nextRackId,
            long nextPartitionId,
            long nextModuleId,
            long nextGateId,
            long nextExtractorId,
            List<InternedKeyRecord> internedKeys,
            List<PartitionRecord> partitions,
            List<NetworkRecord> networks,
            List<PersistedGateRecord> gates,
            List<PersistedExtractorRecord> extractors,
            List<PersistedAccessPointRecord> accessPoints,
            List<NodePos> terminals,
            ResearchAndRouterSavedRecord researchAndRouting
    ) {
        replaceSnapshot(nextNetworkId, nextRackId, nextPartitionId, nextModuleId, nextGateId, nextExtractorId,
                internedKeys, partitions, networks, gates, extractors, accessPoints, terminals,
                researchAndRouting, List.of());
    }

    public void replaceSnapshot(
            long nextNetworkId,
            long nextRackId,
            long nextPartitionId,
            long nextModuleId,
            long nextGateId,
            long nextExtractorId,
            List<InternedKeyRecord> internedKeys,
            List<PartitionRecord> partitions,
            List<NetworkRecord> networks,
            List<PersistedGateRecord> gates,
            List<PersistedExtractorRecord> extractors,
            List<PersistedAccessPointRecord> accessPoints,
            List<NodePos> terminals,
            ResearchAndRouterSavedRecord researchAndRouting,
            List<de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint> serverBlueprints
    ) {
        replaceSnapshot(nextNetworkId, nextRackId, nextPartitionId, nextModuleId, nextGateId, nextExtractorId,
                internedKeys, partitions, networks, gates, extractors, accessPoints, terminals,
                researchAndRouting, serverBlueprints,
                de.mts.beyondstorage.neoforge.controlplane.ControlPlaneSavedRecord.EMPTY);
    }

    public void replaceSnapshot(
            long nextNetworkId,
            long nextRackId,
            long nextPartitionId,
            long nextModuleId,
            long nextGateId,
            long nextExtractorId,
            List<InternedKeyRecord> internedKeys,
            List<PartitionRecord> partitions,
            List<NetworkRecord> networks,
            List<PersistedGateRecord> gates,
            List<PersistedExtractorRecord> extractors,
            List<PersistedAccessPointRecord> accessPoints,
            List<NodePos> terminals,
            ResearchAndRouterSavedRecord researchAndRouting,
            List<de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint> serverBlueprints,
            de.mts.beyondstorage.neoforge.controlplane.ControlPlaneSavedRecord controlPlane
    ) {
        this.nextNetworkId = Math.max(1L, nextNetworkId);
        this.nextRackId = Math.max(1L, nextRackId);
        this.nextPartitionId = Math.max(1L, nextPartitionId);
        this.nextModuleId = Math.max(1L, nextModuleId);
        this.nextGateId = Math.max(1L, nextGateId);
        this.nextExtractorId = Math.max(1L, nextExtractorId);
        this.internedKeys = List.copyOf(internedKeys);
        this.partitions = List.copyOf(partitions);
        this.networks = List.copyOf(networks);
        this.gates = List.copyOf(gates);
        this.extractors = List.copyOf(extractors);
        this.accessPoints = List.copyOf(accessPoints);
        this.terminals = List.copyOf(terminals);
        this.researchAndRouting = (researchAndRouting == null) ? ResearchAndRouterSavedRecord.EMPTY : researchAndRouting;
        this.serverBlueprints = clampBlueprints(serverBlueprints);
        this.controlPlane = (controlPlane == null)
                ? de.mts.beyondstorage.neoforge.controlplane.ControlPlaneSavedRecord.EMPTY
                : controlPlane;
        setDirty();
    }

    public void restoreInterner(ResourceKeyInterner interner) {
        interner.clear();
        for (InternedKeyRecord entry : this.internedKeys) {
            interner.restore(entry.key(), entry.canonicalId());
        }
    }

    public void restoreInternerAndVariants(
            ResourceKeyInterner interner,
            ResourceVariantRegistry variants,
            net.minecraft.core.HolderLookup.@org.jspecify.annotations.Nullable Provider registries
    ) {
        restoreInterner(interner);
        variants.restoreFromInterner(registries);
    }

    public Map<Long, StoragePartition> restorePartitions() {
        Map<Long, StoragePartition> map = new LinkedHashMap<>();
        for (PartitionRecord rec : this.partitions) {
            int initialTable = Math.max(64, rec.entries().size() * 2);
            StoragePartition partition = new StoragePartition(
                    rec.partitionId(),
                    rec.resourceKind(),
                    rec.capacity(),
                    rec.idleHeatHu(),
                    rec.maxHeatHu(),
                    initialTable
            );
            for (PartitionEntryRecord entry : rec.entries()) {
                partition.restoreEntry(entry.key(), entry.amount());
            }
            map.put(rec.partitionId(), partition);
        }
        return map;
    }

    public static List<InternedKeyRecord> exportInterner(ResourceKeyInterner interner) {
        List<InternedKeyRecord> out = new ArrayList<>(Math.max(8, interner.size()));
        interner.exportAll((key, canonicalId) -> out.add(new InternedKeyRecord(key, canonicalId)));
        return out;
    }

    public static List<PartitionRecord> exportPartitions(Map<Long, StoragePartition> partitions) {
        List<StoragePartition> sorted = new ArrayList<>(partitions.values());
        sorted.sort(Comparator.comparingLong(StoragePartition::getPartitionId));
        List<PartitionRecord> out = new ArrayList<>(sorted.size());
        for (StoragePartition p : sorted) {
            List<PartitionEntryRecord> entries = new ArrayList<>(Math.max(0, p.getEntryCount()));
            p.forEach((key, amount) -> entries.add(new PartitionEntryRecord(key, amount)));
            entries.sort(Comparator.comparingLong(PartitionEntryRecord::key));
            out.add(new PartitionRecord(
                    p.getPartitionId(),
                    p.getResourceKind(),
                    p.getCapacity(),
                    p.getIdleHeatHu(),
                    p.getMaxHeatHu(),
                    entries
            ));
        }
        return out;
    }

    public static PersistedRackRecord exportRack(RackState rack, NodePos pos) {
        List<PersistedModuleSpecRecord> modules = new ArrayList<>();
        for (int u = 0; u < CoreConstants.RACK_UNITS; u++) {
            RackModuleSpec spec = rack.getModuleAtBaseU(u);
            if (spec != null) {
                modules.add(PersistedModuleSpecRecord.fromSpec(u, spec));
            }
        }
        return new PersistedRackRecord(
                rack.getRackId(),
                pos,
                rack.hasCoolingTower(),
                rack.isCoolantModeRequested(),
                modules,
                rack.getExternalAirCoolingHu(),
                rack.getExternalFluidCoolingHu(),
                rack.getExternalCoolantBatchMb(),
                rack.getExternalTowerFePerTick()
        );
    }

    public static List<PinnedPlanRecord> exportPinnedPlans(NetworkState state) {
        PinnedPlanCache cache = state.getPinnedPlanCache();
        int count = cache.getPinnedCount();
        if (count <= 0) {
            return List.of();
        }
        List<PinnedPlanRecord> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            CompiledCraftingPlan plan = cache.getPinnedAt(i);
            if (plan == null || plan.getCompileStatus() != CompileStatus.OK) {
                continue;
            }
            int nodeCount = plan.getNodeCount();
            List<Integer> recipeIds = new ArrayList<>(nodeCount);
            List<Long> externalGateIds = new ArrayList<>(nodeCount);
            for (int n = 0; n < nodeCount; n++) {
                recipeIds.add(plan.getNodeRecipeId(n));
                externalGateIds.add(plan.getNodeExternalGateId(n));
            }
            out.add(new PinnedPlanRecord(
                    plan.getPlanId(),
                    plan.getTargetKey(),
                    plan.getTargetAmount(),
                    recipeIds,
                    plan.usesEmulationKernels(),
                    plan.getTotalRamMb(),
                    externalGateIds
            ));
        }
        return out;
    }

    public long getNextNetworkId() {
        return this.nextNetworkId;
    }

    public long getNextRackId() {
        return this.nextRackId;
    }

    public long getNextPartitionId() {
        return this.nextPartitionId;
    }

    public long getNextModuleId() {
        return this.nextModuleId;
    }

    public long getNextGateId() {
        return this.nextGateId;
    }

    public long getNextExtractorId() {
        return this.nextExtractorId;
    }

    public List<InternedKeyRecord> getInternedKeys() {
        return this.internedKeys;
    }

    public List<PartitionRecord> getPartitions() {
        return this.partitions;
    }

    public List<NetworkRecord> getNetworks() {
        return this.networks;
    }

    public List<PersistedGateRecord> getGates() {
        return this.gates;
    }

    public List<PersistedExtractorRecord> getExtractors() {
        return this.extractors;
    }

    public List<PersistedAccessPointRecord> getAccessPoints() {
        return this.accessPoints;
    }

    public List<NodePos> getTerminals() {
        return this.terminals;
    }

    public ResearchAndRouterSavedRecord getResearchAndRouting() {
        return this.researchAndRouting;
    }

    public List<de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint> getServerBlueprints() {
        return this.serverBlueprints;
    }

    public de.mts.beyondstorage.neoforge.controlplane.ControlPlaneSavedRecord getControlPlane() {
        return this.controlPlane;
    }

    public record InternedKeyRecord(long key, String canonicalId) {
        public static final Codec<InternedKeyRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.LONG.fieldOf("key").forGetter(InternedKeyRecord::key),
                Codec.STRING.fieldOf("id").forGetter(InternedKeyRecord::canonicalId)
        ).apply(instance, InternedKeyRecord::new));
    }

    public record PartitionEntryRecord(long key, long amount) {
        public static final Codec<PartitionEntryRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.LONG.fieldOf("key").forGetter(PartitionEntryRecord::key),
                Codec.LONG.fieldOf("amount").forGetter(PartitionEntryRecord::amount)
        ).apply(instance, PartitionEntryRecord::new));
    }

    public record PartitionRecord(
            long partitionId,
            byte resourceKind,
            long capacity,
            int idleHeatHu,
            int maxHeatHu,
            List<PartitionEntryRecord> entries
    ) {
        public static final Codec<PartitionRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.LONG.fieldOf("partition_id").forGetter(PartitionRecord::partitionId),
                Codec.BYTE.fieldOf("resource_kind").forGetter(PartitionRecord::resourceKind),
                Codec.LONG.fieldOf("capacity").forGetter(PartitionRecord::capacity),
                Codec.INT.fieldOf("idle_heat_hu").forGetter(PartitionRecord::idleHeatHu),
                Codec.INT.fieldOf("max_heat_hu").forGetter(PartitionRecord::maxHeatHu),
                PartitionEntryRecord.CODEC.listOf().optionalFieldOf("entries", List.of())
                        .forGetter(PartitionRecord::entries)
        ).apply(instance, PartitionRecord::new));

        public PartitionRecord {
            entries = List.copyOf(entries);
        }
    }

    public record PersistedComputeProfileRecord(
            int highClockCores,
            int highClockStepTicks,
            int manyCoreCores,
            int manyCoreStepTicks,
            long ramMb,
            int gpuBatchFactor,
            long gpuGcuPerSec,
            long gpuMaxGraphNodes,
            int researchSpeedBonusBps
    ) {
        public static final PersistedComputeProfileRecord NONE =
                new PersistedComputeProfileRecord(0, 0, 0, 0, 0L, 0, 0L, 0L, 0);

        public static final Codec<PersistedComputeProfileRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.optionalFieldOf("hc_cores", 0).forGetter(PersistedComputeProfileRecord::highClockCores),
                Codec.INT.optionalFieldOf("hc_step_ticks", 0).forGetter(PersistedComputeProfileRecord::highClockStepTicks),
                Codec.INT.optionalFieldOf("mc_cores", 0).forGetter(PersistedComputeProfileRecord::manyCoreCores),
                Codec.INT.optionalFieldOf("mc_step_ticks", 0).forGetter(PersistedComputeProfileRecord::manyCoreStepTicks),
                Codec.LONG.optionalFieldOf("ram_mb", 0L).forGetter(PersistedComputeProfileRecord::ramMb),
                Codec.INT.optionalFieldOf("gpu_batch", 0).forGetter(PersistedComputeProfileRecord::gpuBatchFactor),
                Codec.LONG.optionalFieldOf("gpu_gcu", 0L).forGetter(PersistedComputeProfileRecord::gpuGcuPerSec),
                Codec.LONG.optionalFieldOf("gpu_nodes", 0L).forGetter(PersistedComputeProfileRecord::gpuMaxGraphNodes),
                Codec.INT.optionalFieldOf("research_bps", 0).forGetter(PersistedComputeProfileRecord::researchSpeedBonusBps)
        ).apply(instance, PersistedComputeProfileRecord::new));

        public static PersistedComputeProfileRecord fromCore(ComputeProfile p) {
            if (p == null || p == ComputeProfile.NONE) {
                return NONE;
            }
            return new PersistedComputeProfileRecord(
                    p.getHighClockCores(),
                    p.getHighClockStepTicks(),
                    p.getManyCoreCores(),
                    p.getManyCoreStepTicks(),
                    p.getRamMb(),
                    p.getGpuBatchFactor(),
                    p.getGpuGcuPerSec(),
                    p.getGpuMaxGraphNodes(),
                    p.getResearchSpeedBonusBps()
            );
        }

        public ComputeProfile toCore() {
            if (this.highClockCores == 0 && this.manyCoreCores == 0 && this.ramMb == 0L
                    && this.gpuBatchFactor == 0 && this.gpuGcuPerSec == 0L
                    && this.gpuMaxGraphNodes == 0L && this.researchSpeedBonusBps == 0) {
                return ComputeProfile.NONE;
            }
            return new ComputeProfile(
                    this.highClockCores,
                    this.highClockStepTicks,
                    this.manyCoreCores,
                    this.manyCoreStepTicks,
                    this.ramMb,
                    this.gpuBatchFactor,
                    this.gpuGcuPerSec,
                    this.gpuMaxGraphNodes,
                    this.researchSpeedBonusBps
            );
        }
    }

    public record PersistedModuleSpecRecord(
            int baseU,
            long moduleId,
            byte kind,
            byte frontVariant,
            int heightU,
            int portsProvided,
            int portsConsumed,
            int bandwidthPerTick,
            int idleHeatHu,
            int maxHeatHu,
            int coolingCapacityHu,
            int fePerTick,
            long energyCapacityFe,
            long energyIoPerTick,
            List<Long> partitionIds,
            PersistedComputeProfileRecord computeProfile,
            int chassisBaseHeatHu,
            int internalFanCoolingHu,
            int storagePriority,
            long maxStorageBwUnitsPerTick,
            boolean pulloutCapable
    ) {
        private record PartA(
                int baseU,
                long moduleId,
                byte kind,
                byte frontVariant,
                int heightU,
                int portsProvided,
                int portsConsumed,
                int bandwidthPerTick,
                int idleHeatHu,
                int maxHeatHu,
                int coolingCapacityHu,
                int fePerTick
        ) {
            static final MapCodec<PartA> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                    Codec.INT.fieldOf("base_u").forGetter(PartA::baseU),
                    Codec.LONG.fieldOf("module_id").forGetter(PartA::moduleId),
                    Codec.BYTE.fieldOf("kind").forGetter(PartA::kind),
                    Codec.BYTE.optionalFieldOf("front_variant", (byte) 0).forGetter(PartA::frontVariant),
                    Codec.INT.fieldOf("height_u").forGetter(PartA::heightU),
                    Codec.INT.optionalFieldOf("ports_provided", 0).forGetter(PartA::portsProvided),
                    Codec.INT.optionalFieldOf("ports_consumed", 0).forGetter(PartA::portsConsumed),
                    Codec.INT.optionalFieldOf("bw_per_tick", 0).forGetter(PartA::bandwidthPerTick),
                    Codec.INT.optionalFieldOf("idle_heat_hu", 0).forGetter(PartA::idleHeatHu),
                    Codec.INT.optionalFieldOf("max_heat_hu", 0).forGetter(PartA::maxHeatHu),
                    Codec.INT.optionalFieldOf("cooling_hu", 0).forGetter(PartA::coolingCapacityHu),
                    Codec.INT.optionalFieldOf("fe_per_tick", 0).forGetter(PartA::fePerTick)
            ).apply(instance, PartA::new));
        }

        private record PartB(
                long energyCapacityFe,
                long energyIoPerTick,
                List<Long> partitionIds,
                PersistedComputeProfileRecord computeProfile,
                int chassisBaseHeatHu,
                int internalFanCoolingHu,
                int storagePriority,
                long maxStorageBwUnitsPerTick,
                boolean pulloutCapable
        ) {
            static final MapCodec<PartB> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                    Codec.LONG.optionalFieldOf("energy_cap", 0L).forGetter(PartB::energyCapacityFe),
                    Codec.LONG.optionalFieldOf("energy_io", 0L).forGetter(PartB::energyIoPerTick),
                    Codec.LONG.listOf().optionalFieldOf("partition_ids", List.of()).forGetter(PartB::partitionIds),
                    PersistedComputeProfileRecord.CODEC.optionalFieldOf("compute", PersistedComputeProfileRecord.NONE)
                            .forGetter(PartB::computeProfile),
                    Codec.INT.optionalFieldOf("chassis_base_heat_hu", 0).forGetter(PartB::chassisBaseHeatHu),
                    Codec.INT.optionalFieldOf("fan_cooling_hu", 0).forGetter(PartB::internalFanCoolingHu),
                    Codec.INT.optionalFieldOf("storage_priority", 0).forGetter(PartB::storagePriority),
                    Codec.LONG.optionalFieldOf("max_storage_bw_units", 0L).forGetter(PartB::maxStorageBwUnitsPerTick),
                    Codec.BOOL.optionalFieldOf("pullout_capable", false).forGetter(PartB::pulloutCapable)
            ).apply(instance, PartB::new));
        }

        public static final Codec<PersistedModuleSpecRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                PartA.MAP_CODEC.forGetter(r -> new PartA(
                        r.baseU, r.moduleId, r.kind, r.frontVariant, r.heightU,
                        r.portsProvided, r.portsConsumed, r.bandwidthPerTick,
                        r.idleHeatHu, r.maxHeatHu, r.coolingCapacityHu, r.fePerTick
                )),
                PartB.MAP_CODEC.forGetter(r -> new PartB(
                        r.energyCapacityFe, r.energyIoPerTick, r.partitionIds, r.computeProfile,
                        r.chassisBaseHeatHu, r.internalFanCoolingHu, r.storagePriority,
                        r.maxStorageBwUnitsPerTick, r.pulloutCapable
                ))
        ).apply(instance, (a, b) -> new PersistedModuleSpecRecord(
                a.baseU, a.moduleId, a.kind, a.frontVariant, a.heightU,
                a.portsProvided, a.portsConsumed, a.bandwidthPerTick,
                a.idleHeatHu, a.maxHeatHu, a.coolingCapacityHu, a.fePerTick,
                b.energyCapacityFe, b.energyIoPerTick, b.partitionIds, b.computeProfile,
                b.chassisBaseHeatHu, b.internalFanCoolingHu, b.storagePriority,
                b.maxStorageBwUnitsPerTick, b.pulloutCapable
        )));

        public PersistedModuleSpecRecord(
                int baseU,
                long moduleId,
                byte kind,
                byte frontVariant,
                int heightU,
                int portsProvided,
                int portsConsumed,
                int bandwidthPerTick,
                int idleHeatHu,
                int maxHeatHu,
                int coolingCapacityHu,
                int fePerTick,
                long energyCapacityFe,
                long energyIoPerTick,
                List<Long> partitionIds,
                PersistedComputeProfileRecord computeProfile
        ) {
            this(
                    baseU, moduleId, kind, frontVariant, heightU,
                    portsProvided, portsConsumed, bandwidthPerTick,
                    idleHeatHu, maxHeatHu, coolingCapacityHu, fePerTick,
                    energyCapacityFe, energyIoPerTick, partitionIds, computeProfile,
                    0, 0, 0, 0L, false
            );
        }

        public PersistedModuleSpecRecord {
            partitionIds = List.copyOf(partitionIds);
            computeProfile = (computeProfile == null) ? PersistedComputeProfileRecord.NONE : computeProfile;
            chassisBaseHeatHu = Math.max(0, chassisBaseHeatHu);
            internalFanCoolingHu = Math.max(0, internalFanCoolingHu);
            storagePriority = Math.clamp(storagePriority, StoragePartition.MIN_PRIORITY, StoragePartition.MAX_PRIORITY);
            maxStorageBwUnitsPerTick = Math.max(0L, maxStorageBwUnitsPerTick);
        }

        public static PersistedModuleSpecRecord fromSpec(int baseU, RackModuleSpec spec) {
            long[] rawIds = spec.getPartitionIds();
            List<Long> partList = new ArrayList<>(rawIds.length);
            for (long id : rawIds) {
                partList.add(id);
            }
            return new PersistedModuleSpecRecord(
                    baseU,
                    spec.getModuleId(),
                    spec.getKind(),
                    spec.getFrontVariant(),
                    spec.getHeightU(),
                    spec.getPortsProvided(),
                    spec.getPortsConsumed(),
                    spec.getBandwidthPerTick(),
                    spec.getIdleHeatHu(),
                    spec.getMaxHeatHu(),
                    spec.getCoolingCapacityHu(),
                    spec.getFePerTick(),
                    spec.getEnergyCapacityFe(),
                    spec.getEnergyIoPerTick(),
                    partList,
                    PersistedComputeProfileRecord.fromCore(spec.getComputeProfile()),
                    spec.getChassisBaseHeatHu(),
                    spec.getInternalFanCoolingHu(),
                    spec.getStoragePriority(),
                    spec.getMaxStorageBwUnitsPerTick(),
                    spec.isPulloutCapable()
            );
        }

        public RackModuleSpec toCoreSpec() {
            long[] partIds = new long[this.partitionIds.size()];
            for (int i = 0; i < this.partitionIds.size(); i++) {
                partIds[i] = this.partitionIds.get(i);
            }
            return new RackModuleSpec(
                    this.moduleId,
                    this.kind,
                    this.frontVariant,
                    this.heightU,
                    this.portsProvided,
                    this.portsConsumed,
                    this.bandwidthPerTick,
                    this.idleHeatHu,
                    this.maxHeatHu,
                    this.coolingCapacityHu,
                    this.fePerTick,
                    this.energyCapacityFe,
                    this.energyIoPerTick,
                    partIds,
                    this.computeProfile.toCore(),
                    this.chassisBaseHeatHu,
                    this.internalFanCoolingHu,
                    this.storagePriority,
                    this.maxStorageBwUnitsPerTick,
                    this.pulloutCapable
            );
        }
    }

    public record PersistedRackRecord(
            long rackId,
            NodePos pos,
            boolean hasCoolingTower,
            boolean coolantModeRequested,
            List<PersistedModuleSpecRecord> modules,
            int towerAirHu,
            int towerFluidHu,
            int towerBatchMb,
            int towerFePerTick
    ) {
        public static final Codec<PersistedRackRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.LONG.fieldOf("rack_id").forGetter(PersistedRackRecord::rackId),
                NodePos.CODEC.fieldOf("pos").forGetter(PersistedRackRecord::pos),
                Codec.BOOL.optionalFieldOf("has_cooling_tower", false).forGetter(PersistedRackRecord::hasCoolingTower),
                Codec.BOOL.optionalFieldOf("coolant_mode_requested", false).forGetter(PersistedRackRecord::coolantModeRequested),
                PersistedModuleSpecRecord.CODEC.listOf().optionalFieldOf("modules", List.of())
                        .forGetter(PersistedRackRecord::modules),
                Codec.INT.optionalFieldOf("tower_air_hu", CoreConstants.COOLING_TOWER_AIR_HU)
                        .forGetter(PersistedRackRecord::towerAirHu),
                Codec.INT.optionalFieldOf("tower_fluid_hu", CoreConstants.COOLING_TOWER_COOLANT_HU)
                        .forGetter(PersistedRackRecord::towerFluidHu),
                Codec.INT.optionalFieldOf("tower_batch_mb", CoreConstants.COOLING_TOWER_COOLANT_BATCH_MB)
                        .forGetter(PersistedRackRecord::towerBatchMb),
                Codec.INT.optionalFieldOf("tower_fe_t", CoreConstants.COOLING_TOWER_FE_PER_TICK)
                        .forGetter(PersistedRackRecord::towerFePerTick)
        ).apply(instance, PersistedRackRecord::new));

        public PersistedRackRecord(
                long rackId,
                NodePos pos,
                boolean hasCoolingTower,
                boolean coolantModeRequested,
                List<PersistedModuleSpecRecord> modules
        ) {
            this(
                    rackId,
                    pos,
                    hasCoolingTower,
                    coolantModeRequested,
                    modules,
                    CoreConstants.COOLING_TOWER_AIR_HU,
                    CoreConstants.COOLING_TOWER_COOLANT_HU,
                    CoreConstants.COOLING_TOWER_COOLANT_BATCH_MB,
                    CoreConstants.COOLING_TOWER_FE_PER_TICK
            );
        }

        public PersistedRackRecord {
            modules = List.copyOf(modules);
        }

        public RackState toCoreRackState() {
            RackState rack = new RackState(this.rackId);
            rack.setCoolingTowerProfile(
                    this.hasCoolingTower,
                    this.coolantModeRequested,
                    this.towerAirHu,
                    this.towerFluidHu,
                    this.towerBatchMb,
                    this.towerFePerTick
            );
            for (PersistedModuleSpecRecord mod : this.modules) {
                rack.place(mod.baseU(), mod.toCoreSpec());
            }
            return rack;
        }
    }

    public record KernelProgressRecord(
            short kernelId,
            boolean researched,
            byte status,
            List<Integer> unlockedRecipeIds
    ) {
        public static final Codec<KernelProgressRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.SHORT.fieldOf("kernel_id").forGetter(KernelProgressRecord::kernelId),
                Codec.BOOL.fieldOf("researched").forGetter(KernelProgressRecord::researched),
                Codec.BYTE.fieldOf("status").forGetter(KernelProgressRecord::status),
                Codec.INT.listOf().optionalFieldOf("unlocked_recipes", List.of())
                        .forGetter(KernelProgressRecord::unlockedRecipeIds)
        ).apply(instance, KernelProgressRecord::new));

        public KernelProgressRecord {
            unlockedRecipeIds = List.copyOf(unlockedRecipeIds);
        }

        public int[] unlockedRecipeArray() {
            int[] arr = new int[this.unlockedRecipeIds.size()];
            for (int i = 0; i < this.unlockedRecipeIds.size(); i++) {
                arr[i] = this.unlockedRecipeIds.get(i);
            }
            return arr;
        }
    }

    public record PinnedPlanRecord(
            long planId,
            long targetKey,
            long targetAmount,
            List<Integer> recipeIds,
            boolean usesEmulationKernels,
            long totalRamMb,
            List<Long> externalGateIds
    ) {
        public static final Codec<PinnedPlanRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.LONG.fieldOf("plan_id").forGetter(PinnedPlanRecord::planId),
                Codec.LONG.fieldOf("target_key").forGetter(PinnedPlanRecord::targetKey),
                Codec.LONG.fieldOf("target_amount").forGetter(PinnedPlanRecord::targetAmount),
                Codec.INT.listOf().optionalFieldOf("recipe_ids", List.of()).forGetter(PinnedPlanRecord::recipeIds),
                Codec.BOOL.optionalFieldOf("uses_emulation_kernels", false).forGetter(PinnedPlanRecord::usesEmulationKernels),
                Codec.LONG.optionalFieldOf("total_ram_mb", 0L).forGetter(PinnedPlanRecord::totalRamMb),
                Codec.LONG.listOf().optionalFieldOf("external_gate_ids", List.of()).forGetter(PinnedPlanRecord::externalGateIds)
        ).apply(instance, PinnedPlanRecord::new));

        public PinnedPlanRecord {
            recipeIds = (recipeIds == null) ? List.of() : List.copyOf(recipeIds);
            externalGateIds = (externalGateIds == null) ? List.of() : List.copyOf(externalGateIds);
            targetAmount = Math.max(0L, targetAmount);
            totalRamMb = Math.max(0L, totalRamMb);
        }
    }

    public record NetworkRecord(
            long networkId,
            long anchorRackId,
            long storedFe,
            Set<NodePos> memberRacks,
            Set<NodePos> memberNodes,
            List<PersistedRackRecord> rackStates,
            List<KernelProgressRecord> research,
            List<PinnedPlanRecord> pinnedPlans,
            de.mts.beyondstorage.neoforge.hsm.HsmNetworkController.NetworkHsmSavedRecord hsmConfig
    ) {
        public static final Codec<NetworkRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.LONG.fieldOf("network_id").forGetter(NetworkRecord::networkId),
                Codec.LONG.optionalFieldOf("anchor_rack_id", 0L).forGetter(NetworkRecord::anchorRackId),
                Codec.LONG.optionalFieldOf("stored_fe", 0L).forGetter(NetworkRecord::storedFe),
                NodePos.CODEC.listOf().optionalFieldOf("member_racks", List.of())
                        .xmap(list -> (Set<NodePos>) new LinkedHashSet<>(list), ArrayList::new)
                        .forGetter(NetworkRecord::memberRacks),
                NodePos.CODEC.listOf().optionalFieldOf("member_nodes", List.of())
                        .xmap(list -> (Set<NodePos>) new LinkedHashSet<>(list), ArrayList::new)
                        .forGetter(NetworkRecord::memberNodes),
                PersistedRackRecord.CODEC.listOf().optionalFieldOf("rack_states", List.of())
                        .forGetter(NetworkRecord::rackStates),
                KernelProgressRecord.CODEC.listOf().optionalFieldOf("research", List.of())
                        .forGetter(NetworkRecord::research),
                PinnedPlanRecord.CODEC.listOf().optionalFieldOf("pinned_plans", List.of())
                        .forGetter(NetworkRecord::pinnedPlans),
                de.mts.beyondstorage.neoforge.hsm.HsmNetworkController.NetworkHsmSavedRecord.CODEC
                        .optionalFieldOf("hsm_config", de.mts.beyondstorage.neoforge.hsm.HsmNetworkController.NetworkHsmSavedRecord.EMPTY)
                        .forGetter(NetworkRecord::hsmConfig)
        ).apply(instance, NetworkRecord::new));

        public NetworkRecord(
                long networkId,
                long anchorRackId,
                long storedFe,
                Set<NodePos> memberRacks,
                Set<NodePos> memberNodes,
                List<PersistedRackRecord> rackStates,
                List<KernelProgressRecord> research
        ) {
            this(networkId, anchorRackId, storedFe, memberRacks, memberNodes, rackStates, research,
                    List.of(), de.mts.beyondstorage.neoforge.hsm.HsmNetworkController.NetworkHsmSavedRecord.EMPTY);
        }

        public NetworkRecord(
                long networkId,
                long anchorRackId,
                long storedFe,
                Set<NodePos> memberRacks,
                Set<NodePos> memberNodes,
                List<PersistedRackRecord> rackStates,
                List<KernelProgressRecord> research,
                List<PinnedPlanRecord> pinnedPlans
        ) {
            this(networkId, anchorRackId, storedFe, memberRacks, memberNodes, rackStates, research,
                    pinnedPlans, de.mts.beyondstorage.neoforge.hsm.HsmNetworkController.NetworkHsmSavedRecord.EMPTY);
        }

        public NetworkRecord {
            memberRacks = Set.copyOf(memberRacks);
            memberNodes = Set.copyOf(memberNodes);
            rackStates = List.copyOf(rackStates);
            research = List.copyOf(research);
            pinnedPlans = (pinnedPlans == null) ? List.of() : List.copyOf(pinnedPlans);
            hsmConfig = (hsmConfig == null)
                    ? de.mts.beyondstorage.neoforge.hsm.HsmNetworkController.NetworkHsmSavedRecord.EMPTY
                    : hsmConfig;
        }
    }

    public record PersistedGateRecord(
            long gateId,
            NodePos pos,
            byte mode,
            int priority,
            List<String> filterIds,
            boolean feBridgeEnabled,
            long maxFeBridgePerTick,
            String facingName,
            byte filterMode,
            List<ManualProcessingPattern> processingPatterns
    ) {
        public static final Codec<PersistedGateRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.LONG.fieldOf("gate_id").forGetter(PersistedGateRecord::gateId),
                NodePos.CODEC.fieldOf("pos").forGetter(PersistedGateRecord::pos),
                Codec.BYTE.optionalFieldOf("mode", (byte) 0).forGetter(PersistedGateRecord::mode),
                Codec.INT.optionalFieldOf("priority", 0).forGetter(PersistedGateRecord::priority),
                Codec.STRING.listOf().optionalFieldOf("filter_ids", List.of()).forGetter(PersistedGateRecord::filterIds),
                Codec.BOOL.optionalFieldOf("fe_bridge", false).forGetter(PersistedGateRecord::feBridgeEnabled),
                Codec.LONG.optionalFieldOf("max_fe_bridge", 0L).forGetter(PersistedGateRecord::maxFeBridgePerTick),
                Codec.STRING.optionalFieldOf("facing", "north").forGetter(PersistedGateRecord::facingName),
                Codec.BYTE.optionalFieldOf("filter_mode", (byte) 0).forGetter(PersistedGateRecord::filterMode),
                ManualProcessingPattern.CODEC.listOf(0, GateConfigComponent.MAX_PROCESSING_PATTERNS)
                        .optionalFieldOf("processing_patterns", List.of())
                        .forGetter(PersistedGateRecord::processingPatterns)
        ).apply(instance, PersistedGateRecord::new));

        public PersistedGateRecord(
                long gateId,
                NodePos pos,
                byte mode,
                int priority,
                List<String> filterIds,
                boolean feBridgeEnabled,
                long maxFeBridgePerTick,
                String facingName
        ) {
            this(gateId, pos, mode, priority, filterIds, feBridgeEnabled, maxFeBridgePerTick, facingName, (byte) 0, List.of());
        }

        public PersistedGateRecord(
                long gateId,
                NodePos pos,
                byte mode,
                int priority,
                List<String> filterIds,
                boolean feBridgeEnabled,
                long maxFeBridgePerTick,
                String facingName,
                byte filterMode
        ) {
            this(gateId, pos, mode, priority, filterIds, feBridgeEnabled, maxFeBridgePerTick, facingName, filterMode, List.of());
        }

        public PersistedGateRecord {
            filterIds = List.copyOf(filterIds);
            facingName = (facingName == null || facingName.isBlank()) ? "north" : facingName;
            filterMode = GateFilterMatcher.clampFilterMode(filterMode);
            if (processingPatterns == null || processingPatterns.isEmpty()) {
                processingPatterns = List.of();
            } else if (processingPatterns.size() > GateConfigComponent.MAX_PROCESSING_PATTERNS) {
                processingPatterns = List.copyOf(processingPatterns.subList(0, GateConfigComponent.MAX_PROCESSING_PATTERNS));
            } else {
                processingPatterns = List.copyOf(processingPatterns);
            }
        }
    }

    public record PersistedExtractorSlotRecord(
            int slot,
            long outputKey,
            long outputMbPerBatch,
            long unitOutputMb,
            long pendingOutputMb,
            long in0Key,
            long in0Amt,
            long in1Key,
            long in1Amt,
            long in2Key,
            long in2Amt,
            int fePerTick
    ) {
        public static final Codec<PersistedExtractorSlotRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.fieldOf("slot").forGetter(PersistedExtractorSlotRecord::slot),
                Codec.LONG.fieldOf("out_key").forGetter(PersistedExtractorSlotRecord::outputKey),
                Codec.LONG.fieldOf("out_mb").forGetter(PersistedExtractorSlotRecord::outputMbPerBatch),
                Codec.LONG.optionalFieldOf("unit_out_mb", 0L).forGetter(PersistedExtractorSlotRecord::unitOutputMb),
                Codec.LONG.optionalFieldOf("pending_mb", 0L).forGetter(PersistedExtractorSlotRecord::pendingOutputMb),
                Codec.LONG.optionalFieldOf("in0_key", 0L).forGetter(PersistedExtractorSlotRecord::in0Key),
                Codec.LONG.optionalFieldOf("in0_amt", 0L).forGetter(PersistedExtractorSlotRecord::in0Amt),
                Codec.LONG.optionalFieldOf("in1_key", 0L).forGetter(PersistedExtractorSlotRecord::in1Key),
                Codec.LONG.optionalFieldOf("in1_amt", 0L).forGetter(PersistedExtractorSlotRecord::in1Amt),
                Codec.LONG.optionalFieldOf("in2_key", 0L).forGetter(PersistedExtractorSlotRecord::in2Key),
                Codec.LONG.optionalFieldOf("in2_amt", 0L).forGetter(PersistedExtractorSlotRecord::in2Amt),
                Codec.INT.optionalFieldOf("fe_per_tick", 0).forGetter(PersistedExtractorSlotRecord::fePerTick)
        ).apply(instance, PersistedExtractorSlotRecord::new));
    }

    public record PersistedExtractorRecord(
            long nodeId,
            NodePos pos,
            List<PersistedExtractorSlotRecord> slots
    ) {
        public static final Codec<PersistedExtractorRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.LONG.fieldOf("node_id").forGetter(PersistedExtractorRecord::nodeId),
                NodePos.CODEC.fieldOf("pos").forGetter(PersistedExtractorRecord::pos),
                PersistedExtractorSlotRecord.CODEC.listOf().optionalFieldOf("slots", List.of())
                        .forGetter(PersistedExtractorRecord::slots)
        ).apply(instance, PersistedExtractorRecord::new));

        public PersistedExtractorRecord {
            slots = List.copyOf(slots);
        }
    }

    public record PersistedAccessPointRecord(
            NodePos pos,
            int rangeChunks,
            int fePerTick
    ) {
        public static final Codec<PersistedAccessPointRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                NodePos.CODEC.fieldOf("pos").forGetter(PersistedAccessPointRecord::pos),
                Codec.INT.optionalFieldOf("range_chunks", AccessPointRegistry.DEFAULT_RANGE_CHUNKS)
                        .forGetter(PersistedAccessPointRecord::rangeChunks),
                Codec.INT.optionalFieldOf("fe_per_tick", AccessPointRegistry.DEFAULT_FE_PER_TICK)
                        .forGetter(PersistedAccessPointRecord::fePerTick)
        ).apply(instance, PersistedAccessPointRecord::new));
    }

    public record KernelBindingRecord(short kernelId, String stationId) {
        public static final Codec<KernelBindingRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.SHORT.fieldOf("kernel_id").forGetter(KernelBindingRecord::kernelId),
                Codec.STRING.fieldOf("station_id").forGetter(KernelBindingRecord::stationId)
        ).apply(instance, KernelBindingRecord::new));
    }

    public record RecipeBindingRecord(int recipeId, short kernelId, String recipeKey) {
        public static final Codec<RecipeBindingRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.fieldOf("recipe_id").forGetter(RecipeBindingRecord::recipeId),
                Codec.SHORT.fieldOf("kernel_id").forGetter(RecipeBindingRecord::kernelId),
                Codec.STRING.fieldOf("recipe_key").forGetter(RecipeBindingRecord::recipeKey)
        ).apply(instance, RecipeBindingRecord::new));
    }

    public record PersistedRouterRuleRecord(String canonicalId, byte resourceKind, byte permissions) {
        public static final Codec<PersistedRouterRuleRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("id").forGetter(PersistedRouterRuleRecord::canonicalId),
                Codec.BYTE.fieldOf("kind").forGetter(PersistedRouterRuleRecord::resourceKind),
                Codec.BYTE.fieldOf("perms").forGetter(PersistedRouterRuleRecord::permissions)
        ).apply(instance, PersistedRouterRuleRecord::new));
    }

    public record PersistedRouterLinkRecord(
            long routerId,
            long mainNetworkId,
            long subNetworkId,
            boolean feBridgeEnabled,
            long maxFeBridgePerTick,
            byte inboundMode,
            byte outboundMode,
            List<PersistedRouterRuleRecord> inboundRules,
            List<PersistedRouterRuleRecord> outboundRules
    ) {
        public static final Codec<PersistedRouterLinkRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.LONG.fieldOf("router_id").forGetter(PersistedRouterLinkRecord::routerId),
                Codec.LONG.optionalFieldOf("main_net_id", 0L).forGetter(PersistedRouterLinkRecord::mainNetworkId),
                Codec.LONG.optionalFieldOf("sub_net_id", 0L).forGetter(PersistedRouterLinkRecord::subNetworkId),
                Codec.BOOL.optionalFieldOf("fe_bridge", false).forGetter(PersistedRouterLinkRecord::feBridgeEnabled),
                Codec.LONG.optionalFieldOf("max_fe_bridge", 0L).forGetter(PersistedRouterLinkRecord::maxFeBridgePerTick),
                Codec.BYTE.optionalFieldOf("in_mode", (byte) 0).forGetter(PersistedRouterLinkRecord::inboundMode),
                Codec.BYTE.optionalFieldOf("out_mode", (byte) 0).forGetter(PersistedRouterLinkRecord::outboundMode),
                PersistedRouterRuleRecord.CODEC.listOf().optionalFieldOf("in_rules", List.of())
                        .forGetter(PersistedRouterLinkRecord::inboundRules),
                PersistedRouterRuleRecord.CODEC.listOf().optionalFieldOf("out_rules", List.of())
                        .forGetter(PersistedRouterLinkRecord::outboundRules)
        ).apply(instance, PersistedRouterLinkRecord::new));

        public PersistedRouterLinkRecord {
            inboundRules = List.copyOf(inboundRules);
            outboundRules = List.copyOf(outboundRules);
        }
    }

    public record ResearchAndRouterSavedRecord(
            int nextKernelId,
            int nextRecipeId,
            List<NodePos> researchBays,
            List<KernelBindingRecord> kernelBindings,
            List<RecipeBindingRecord> recipeBindings,
            List<PersistedRouterLinkRecord> routerLinks,
            List<NodePos> serverBenches
    ) {
        public static final ResearchAndRouterSavedRecord EMPTY =
                new ResearchAndRouterSavedRecord(1, 1, List.of(), List.of(), List.of(), List.of(), List.of());

        public static final Codec<ResearchAndRouterSavedRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.optionalFieldOf("next_kernel_id", 1).forGetter(ResearchAndRouterSavedRecord::nextKernelId),
                Codec.INT.optionalFieldOf("next_recipe_id", 1).forGetter(ResearchAndRouterSavedRecord::nextRecipeId),
                NodePos.CODEC.listOf().optionalFieldOf("research_bays", List.of())
                        .forGetter(ResearchAndRouterSavedRecord::researchBays),
                KernelBindingRecord.CODEC.listOf().optionalFieldOf("kernel_bindings", List.of())
                        .forGetter(ResearchAndRouterSavedRecord::kernelBindings),
                RecipeBindingRecord.CODEC.listOf().optionalFieldOf("recipe_bindings", List.of())
                        .forGetter(ResearchAndRouterSavedRecord::recipeBindings),
                PersistedRouterLinkRecord.CODEC.listOf().optionalFieldOf("router_links", List.of())
                        .forGetter(ResearchAndRouterSavedRecord::routerLinks),
                NodePos.CODEC.listOf().optionalFieldOf("server_benches", List.of())
                        .forGetter(ResearchAndRouterSavedRecord::serverBenches)
        ).apply(instance, ResearchAndRouterSavedRecord::new));

        public ResearchAndRouterSavedRecord(
                int nextKernelId,
                int nextRecipeId,
                List<NodePos> researchBays,
                List<KernelBindingRecord> kernelBindings,
                List<RecipeBindingRecord> recipeBindings,
                List<PersistedRouterLinkRecord> routerLinks
        ) {
            this(nextKernelId, nextRecipeId, researchBays, kernelBindings, recipeBindings, routerLinks, List.of());
        }

        public ResearchAndRouterSavedRecord {
            nextKernelId = Math.max(1, nextKernelId);
            nextRecipeId = Math.max(1, nextRecipeId);
            researchBays = List.copyOf(researchBays);
            kernelBindings = List.copyOf(kernelBindings);
            recipeBindings = List.copyOf(recipeBindings);
            routerLinks = List.copyOf(routerLinks);
            serverBenches = (serverBenches == null) ? List.of() : List.copyOf(serverBenches);
        }
    }
}
