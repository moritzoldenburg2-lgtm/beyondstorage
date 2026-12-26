package de.mts.beyondstorage.neoforge.runtime;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.network.ExtractorNode;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.network.RouterCycleGuard;
import de.mts.beyondstorage.core.network.RouterLink;
import de.mts.beyondstorage.core.rack.RackModuleKind;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import de.mts.beyondstorage.neoforge.block.GateMode;
import de.mts.beyondstorage.neoforge.component.GateConfigComponent;
import de.mts.beyondstorage.neoforge.component.ManualProcessingPattern;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Manages logical network graph membership, deterministic multi-network merging, BFS splitting
 * on node removal, automatic purging of rackless cable-only islands, symmetric
 * {@code cooling_tower} back-face blockade, {@code machine_gate} front clamp isolation,
 * peripheral tracking ({@code machine_gate}, {@code condensate_extractor}, {@code access_point}),
 * and atomic anchor failover.
 *
 * <p>Invariant: {@link #getAllNetworks()} never contains a network with {@code rackCount == 0}.
 */
public final class NetworkTopologyService {
    @FunctionalInterface
    public interface RackBindingCallback {
        void onRackBindingChanged(NodePos pos, long rackId, long networkId, boolean anchorHost);
    }

    @FunctionalInterface
    public interface GateRemovedCallback {
        void onGateRemoved(long networkId, long gateId, ManagedNetwork network);
    }

    public record GateNodeMeta(
            long gateId,
            NodePos pos,
            byte mode,
            int priority,
            List<String> filterIds,
            boolean feBridgeEnabled,
            long maxFeBridgePerTick,
            Direction facing,
            byte filterMode,
            List<ManualProcessingPattern> processingPatterns
    ) {
        public GateNodeMeta(
                long gateId,
                NodePos pos,
                byte mode,
                int priority,
                List<String> filterIds,
                boolean feBridgeEnabled,
                long maxFeBridgePerTick,
                Direction facing
        ) {
            this(gateId, pos, mode, priority, filterIds, feBridgeEnabled, maxFeBridgePerTick, facing, (byte) 0, List.of());
        }

        public GateNodeMeta(
                long gateId,
                NodePos pos,
                byte mode,
                int priority,
                List<String> filterIds,
                boolean feBridgeEnabled,
                long maxFeBridgePerTick,
                Direction facing,
                byte filterMode
        ) {
            this(gateId, pos, mode, priority, filterIds, feBridgeEnabled, maxFeBridgePerTick, facing, filterMode, List.of());
        }

        public GateNodeMeta {
            filterIds = List.copyOf(filterIds);
            priority = GateFilterMatcher.clampPriority(priority);
            mode = GateMode.clamp(mode);
            maxFeBridgePerTick = Math.max(0L, maxFeBridgePerTick);
            facing = (facing == null) ? Direction.NORTH : facing;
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

    private final Map<Long, ManagedNetwork> networksById = new LinkedHashMap<>();
    private final Map<NodePos, Long> posToNetworkId = new LinkedHashMap<>();
    private final Map<NodePos, Long> rackPosToRackId = new LinkedHashMap<>();
    private final Map<Long, NodePos> rackIdToPos = new LinkedHashMap<>();
    private final Map<Long, StoragePartition> globalPartitions = new LinkedHashMap<>();

    // Chunk-independent peripheral registries (survive even when detached from any rack).
    private final Map<NodePos, EnumMap<Direction, GateNodeMeta>> gatesByPosAndSide = new LinkedHashMap<>();
    private final Map<Long, GateNodeMeta> gatesById = new LinkedHashMap<>();
    private final Set<Long> loadedGateIds = new HashSet<>();
    private final Map<NodePos, ExtractorNode> extractorsByPos = new LinkedHashMap<>();
    private final AccessPointRegistry accessPointRegistry = new AccessPointRegistry();
    private final Set<NodePos> terminalsByPos = new LinkedHashSet<>();
    private final Set<NodePos> researchBaysByPos = new LinkedHashSet<>();
    private final Set<NodePos> serverBenchesByPos = new LinkedHashSet<>();
    private final Map<net.minecraft.resources.Identifier, Short> kernelIdByStation = new LinkedHashMap<>();
    private final Map<Short, net.minecraft.resources.Identifier> stationByKernelId = new LinkedHashMap<>();
    private final Map<String, Integer> recipeIdByCanonicalKey = new LinkedHashMap<>();
    private final Map<Integer, String> recipeKeyById = new LinkedHashMap<>();
    private final Map<Integer, Short> kernelIdByRecipeId = new LinkedHashMap<>();
    private final Map<Long, RouterLink> routerLinksById = new LinkedHashMap<>();
    private final RouterCycleGuard routerCycleGuard = new RouterCycleGuard();

    private long nextNetworkId = 1L;
    private long nextRackId = 1L;
    private long nextPartitionId = 1L;
    private long nextModuleId = 1L;
    private long nextGateId = 1L;
    private long nextExtractorId = 1L;
    private int nextKernelId = 1;
    private int nextRecipeId = 1;
    private long dielectricCoolantKey = ResourceKey.EMPTY;

    @Nullable
    private RackBindingCallback bindingCallback;
    @Nullable
    private GateRemovedCallback gateRemovedCallback;
    private de.mts.beyondstorage.core.resource.@Nullable ResourceKeyInterner interner;

    public void setInterner(de.mts.beyondstorage.core.resource.@Nullable ResourceKeyInterner interner) {
        this.interner = interner;
    }

    public void setRackBindingCallback(@Nullable RackBindingCallback callback) {
        this.bindingCallback = callback;
    }

    public void setGateRemovedCallback(@Nullable GateRemovedCallback callback) {
        this.gateRemovedCallback = callback;
    }

    public void setDielectricCoolantKey(long dielectricCoolantKey) {
        this.dielectricCoolantKey = dielectricCoolantKey;
        for (ManagedNetwork net : this.networksById.values()) {
            net.getState().setDielectricCoolantKey(dielectricCoolantKey);
        }
    }

    public long getDielectricCoolantKey() {
        return this.dielectricCoolantKey;
    }

    public void restoreIdGenerators(
            long nextNetworkId,
            long nextRackId,
            long nextPartitionId,
            long nextModuleId
    ) {
        restoreIdGenerators(nextNetworkId, nextRackId, nextPartitionId, nextModuleId, this.nextGateId, this.nextExtractorId);
    }

    public void restoreIdGenerators(
            long nextNetworkId,
            long nextRackId,
            long nextPartitionId,
            long nextModuleId,
            long nextGateId,
            long nextExtractorId
    ) {
        this.nextNetworkId = Math.max(1L, nextNetworkId);
        this.nextRackId = Math.max(1L, nextRackId);
        this.nextPartitionId = Math.max(1L, nextPartitionId);
        this.nextModuleId = Math.max(1L, nextModuleId);
        this.nextGateId = Math.max(1L, nextGateId);
        this.nextExtractorId = Math.max(1L, nextExtractorId);
    }

    public long allocateRackId() {
        return this.nextRackId++;
    }

    public long allocatePartitionId() {
        return this.nextPartitionId++;
    }

    public long allocateModuleId() {
        return this.nextModuleId++;
    }

    public long allocateGateId() {
        return this.nextGateId++;
    }

    public long allocateExtractorId() {
        return this.nextExtractorId++;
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

    public void clear() {
        this.networksById.clear();
        this.posToNetworkId.clear();
        this.rackPosToRackId.clear();
        this.rackIdToPos.clear();
        this.globalPartitions.clear();
        this.gatesByPosAndSide.clear();
        this.gatesById.clear();
        this.loadedGateIds.clear();
        this.extractorsByPos.clear();
        this.accessPointRegistry.clear();
        this.terminalsByPos.clear();
        this.researchBaysByPos.clear();
        this.serverBenchesByPos.clear();
        this.routerLinksById.clear();
        this.nextNetworkId = 1L;
        this.nextRackId = 1L;
        this.nextPartitionId = 1L;
        this.nextModuleId = 1L;
        this.nextGateId = 1L;
        this.nextExtractorId = 1L;
    }

    public Set<NodePos> getTerminals() {
        return Collections.unmodifiableSet(this.terminalsByPos);
    }

    public void upsertTerminal(NodePos pos) {
        if (this.terminalsByPos.add(pos)) {
            ManagedNetwork net = getNetworkAt(pos);
            if (net != null) {
                recomputeLinkPortsAndNotify(net);
            }
        }
    }

    public void removeTerminal(NodePos pos) {
        if (this.terminalsByPos.remove(pos)) {
            ManagedNetwork net = getNetworkAt(pos);
            if (net != null) {
                recomputeLinkPortsAndNotify(net);
            }
        }
    }

    public void registerPartition(StoragePartition partition) {
        this.globalPartitions.put(partition.getPartitionId(), partition);
    }

    @Nullable
    public StoragePartition getPartition(long partitionId) {
        return this.globalPartitions.get(partitionId);
    }

    public Map<Long, StoragePartition> getGlobalPartitions() {
        return Collections.unmodifiableMap(this.globalPartitions);
    }

    public Collection<ManagedNetwork> getAllNetworks() {
        return Collections.unmodifiableCollection(this.networksById.values());
    }

    @Nullable
    public ManagedNetwork getNetwork(long networkId) {
        return this.networksById.get(networkId);
    }

    @Nullable
    public ManagedNetwork getNetworkAt(NodePos pos) {
        Long id = this.posToNetworkId.get(pos);
        return (id == null) ? null : this.networksById.get(id);
    }

    @Nullable
    public Long getRackIdAt(NodePos pos) {
        return this.rackPosToRackId.get(pos);
    }

    @Nullable
    public NodePos getRackPos(long rackId) {
        return this.rackIdToPos.get(rackId);
    }

    // -------------------------------------------------------------------------
    // Peripheral Registration (Gate / Extractor / AccessPoint)
    // -------------------------------------------------------------------------

    public AccessPointRegistry getAccessPointRegistry() {
        return this.accessPointRegistry;
    }

    /**
     * Compatibility snapshot mapping each node position to its first registered gate.
     * Prefer {@link #getAllGates()} or {@link #getGatesAt(NodePos)} for multi-bus cables.
     */
    public Map<NodePos, GateNodeMeta> getGatesByPos() {
        Map<NodePos, GateNodeMeta> snapshot = new LinkedHashMap<>();
        for (Map.Entry<NodePos, EnumMap<Direction, GateNodeMeta>> entry : this.gatesByPosAndSide.entrySet()) {
            EnumMap<Direction, GateNodeMeta> bySide = entry.getValue();
            if (!bySide.isEmpty()) {
                snapshot.put(entry.getKey(), bySide.values().iterator().next());
            }
        }
        return Collections.unmodifiableMap(snapshot);
    }

    public Collection<GateNodeMeta> getAllGates() {
        return Collections.unmodifiableCollection(this.gatesById.values());
    }

    public Collection<GateNodeMeta> getGatesAt(NodePos pos) {
        EnumMap<Direction, GateNodeMeta> bySide = this.gatesByPosAndSide.get(pos);
        return (bySide == null || bySide.isEmpty())
                ? List.of()
                : Collections.unmodifiableCollection(bySide.values());
    }

    public @Nullable GateNodeMeta getGateMetaAt(NodePos pos) {
        EnumMap<Direction, GateNodeMeta> bySide = this.gatesByPosAndSide.get(pos);
        return (bySide == null || bySide.isEmpty()) ? null : bySide.values().iterator().next();
    }

    public @Nullable GateNodeMeta getGateMetaAt(NodePos pos, Direction side) {
        EnumMap<Direction, GateNodeMeta> bySide = this.gatesByPosAndSide.get(pos);
        return (bySide == null) ? null : bySide.get(side);
    }

    public @Nullable GateNodeMeta getGateMetaById(long gateId) {
        return this.gatesById.get(gateId);
    }

    public @Nullable NodePos getGatePos(long gateId) {
        GateNodeMeta meta = this.gatesById.get(gateId);
        return (meta == null) ? null : meta.pos();
    }

    private void putGateInternal(GateNodeMeta meta) {
        GateNodeMeta prevById = this.gatesById.remove(meta.gateId());
        if (prevById != null && (!prevById.pos().equals(meta.pos()) || prevById.facing() != meta.facing())) {
            EnumMap<Direction, GateNodeMeta> oldMap = this.gatesByPosAndSide.get(prevById.pos());
            if (oldMap != null) {
                GateNodeMeta current = oldMap.get(prevById.facing());
                if (current != null && current.gateId() == prevById.gateId()) {
                    oldMap.remove(prevById.facing());
                }
                if (oldMap.isEmpty()) {
                    this.gatesByPosAndSide.remove(prevById.pos());
                }
            }
        }
        EnumMap<Direction, GateNodeMeta> bySide =
                this.gatesByPosAndSide.computeIfAbsent(meta.pos(), k -> new EnumMap<>(Direction.class));
        GateNodeMeta prevAtSide = bySide.put(meta.facing(), meta);
        if (prevAtSide != null && prevAtSide.gateId() != meta.gateId()) {
            this.gatesById.remove(prevAtSide.gateId());
            this.loadedGateIds.remove(prevAtSide.gateId());
        }
        this.gatesById.put(meta.gateId(), meta);
        if (meta.gateId() >= this.nextGateId) {
            this.nextGateId = meta.gateId() + 1L;
        }
    }

    public void upsertGate(GateNodeMeta meta) {
        putGateInternal(meta);
        ManagedNetwork net = getNetworkAt(meta.pos());
        if (net != null) {
            recomputeLinkPortsAndNotify(net);
        }
    }

    public @Nullable GateNodeMeta removeGate(NodePos pos, Direction side) {
        EnumMap<Direction, GateNodeMeta> bySide = this.gatesByPosAndSide.get(pos);
        if (bySide == null) {
            return null;
        }
        GateNodeMeta removed = bySide.remove(side);
        if (bySide.isEmpty()) {
            this.gatesByPosAndSide.remove(pos);
        }
        if (removed != null) {
            this.gatesById.remove(removed.gateId());
            this.loadedGateIds.remove(removed.gateId());
            ManagedNetwork net = getNetworkAt(pos);
            if (net != null) {
                net.getState().getExternalGateRegistry().setGateChunkLoaded(removed.gateId(), false);
                net.getState().removeRouterLink(removed.gateId());
                if (this.gateRemovedCallback != null) {
                    this.gateRemovedCallback.onGateRemoved(net.getNetworkId(), removed.gateId(), net);
                }
            }
        }
        return removed;
    }

    /**
     * Registers a newly attached gate bus on {@code meta.pos()} facing {@code meta.facing()}.
     * Enforces clamp-face isolation by checking for network splits if the host node is connected.
     */
    public void onGateAttached(GateNodeMeta meta, TopologyGraphAccess world) {
        putGateInternal(meta);
        ManagedNetwork net = getNetworkAt(meta.pos());
        if (net != null) {
            splitIfDisconnected(net, world);
        }
    }

    /**
     * Removes the gate bus on {@code side} of {@code pos}, cleans up its port/router/external state,
     * and checks whether removing the clamp plate allows merging with the adjacent node along {@code side}.
     */
    public void onGateDetached(NodePos pos, Direction side, TopologyGraphAccess world) {
        removeGate(pos, side);
        NodePos neighborPos = pos.relative(side);
        ManagedNetwork net = getNetworkAt(pos);
        if (net == null) {
            if (world.canConnect(pos, side, neighborPos)) {
                ManagedNetwork neighborNet = getNetworkAt(neighborPos);
                if (neighborNet != null) {
                    absorbUnassignedFrom(neighborNet, pos, world);
                    recomputeLinkPortsAndNotify(neighborNet);
                }
            }
            return;
        }
        if (world.canConnect(pos, side, neighborPos)) {
            Long otherNetId = this.posToNetworkId.get(neighborPos);
            if (otherNetId != null && otherNetId != net.getNetworkId()) {
                ManagedNetwork other = this.networksById.get(otherNetId);
                if (other != null) {
                    long keepId = Math.min(net.getNetworkId(), otherNetId);
                    ManagedNetwork target = (keepId == net.getNetworkId()) ? net : other;
                    ManagedNetwork absorbed = (keepId == net.getNetworkId()) ? other : net;
                    this.networksById.remove(absorbed.getNetworkId());
                    mergeInto(target, absorbed);
                    recomputeLinkPortsAndNotify(target);
                    return;
                }
            } else if (otherNetId == null) {
                absorbUnassignedFrom(net, neighborPos, world);
            }
        }
        recomputeLinkPortsAndNotify(net);
    }

    public void setGateChunkLoaded(long gateId, boolean loaded) {
        if (gateId <= 0L) {
            return;
        }
        if (loaded) {
            this.loadedGateIds.add(gateId);
        } else {
            this.loadedGateIds.remove(gateId);
        }
        GateNodeMeta meta = this.gatesById.get(gateId);
        if (meta != null) {
            ManagedNetwork net = getNetworkAt(meta.pos());
            if (net != null) {
                net.getState().getExternalGateRegistry().setGateChunkLoaded(
                        gateId, loaded && meta.mode() == GateMode.CRAFTING_PROVIDER
                );
            }
        }
    }

    public boolean isGateChunkLoaded(long gateId) {
        return this.loadedGateIds.contains(gateId);
    }

    public Map<NodePos, ExtractorNode> getExtractorsByPos() {
        return Collections.unmodifiableMap(this.extractorsByPos);
    }

    public @Nullable ExtractorNode getExtractorAt(NodePos pos) {
        return this.extractorsByPos.get(pos);
    }

    public ExtractorNode getOrCreateExtractor(NodePos pos, long preferredNodeId) {
        ExtractorNode existing = this.extractorsByPos.get(pos);
        if (existing != null) {
            return existing;
        }
        long id = (preferredNodeId > 0L) ? preferredNodeId : allocateExtractorId();
        if (id >= this.nextExtractorId) {
            this.nextExtractorId = id + 1L;
        }
        ExtractorNode created = new ExtractorNode(id);
        this.extractorsByPos.put(pos, created);
        ManagedNetwork net = getNetworkAt(pos);
        if (net != null) {
            recomputeLinkPortsAndNotify(net);
        }
        return created;
    }

    public void registerRestoredExtractor(NodePos pos, ExtractorNode node) {
        this.extractorsByPos.put(pos, node);
        if (node.getNodeId() >= this.nextExtractorId) {
            this.nextExtractorId = node.getNodeId() + 1L;
        }
    }

    public void upsertAccessPoint(NodePos pos, int rangeChunks, int fePerTick) {
        ManagedNetwork net = getNetworkAt(pos);
        long netId = (net != null) ? net.getNetworkId() : 0L;
        this.accessPointRegistry.upsert(pos, netId, rangeChunks, fePerTick);
        if (net != null) {
            recomputeLinkPortsAndNotify(net);
        }
    }

    public void upsertResearchBay(NodePos pos) {
        if (this.researchBaysByPos.add(pos)) {
            ManagedNetwork net = getNetworkAt(pos);
            if (net != null) {
                recomputeLinkPortsAndNotify(net);
            }
        }
    }

    public void removeResearchBay(NodePos pos) {
        if (this.researchBaysByPos.remove(pos)) {
            ManagedNetwork net = getNetworkAt(pos);
            if (net != null) {
                recomputeLinkPortsAndNotify(net);
            }
        }
    }

    public Set<NodePos> getResearchBays() {
        return Collections.unmodifiableSet(this.researchBaysByPos);
    }

    public void upsertServerBench(NodePos pos) {
        if (this.serverBenchesByPos.add(pos)) {
            ManagedNetwork net = getNetworkAt(pos);
            if (net != null) {
                recomputeLinkPortsAndNotify(net);
            }
        }
    }

    public void removeServerBench(NodePos pos) {
        if (this.serverBenchesByPos.remove(pos)) {
            ManagedNetwork net = getNetworkAt(pos);
            if (net != null) {
                recomputeLinkPortsAndNotify(net);
            }
        }
    }

    public Set<NodePos> getServerBenches() {
        return Collections.unmodifiableSet(this.serverBenchesByPos);
    }

    public short getOrAllocateKernelId(net.minecraft.resources.Identifier stationId) {
        Short existing = this.kernelIdByStation.get(stationId);
        if (existing != null) {
            return existing;
        }
        int id = Math.max(1, this.nextKernelId);
        while (this.stationByKernelId.containsKey((short) id) && id < Short.MAX_VALUE) {
            id++;
        }
        short assigned = (short) Math.min(Short.MAX_VALUE, id);
        this.nextKernelId = Math.max(this.nextKernelId, assigned + 1);
        this.kernelIdByStation.put(stationId, assigned);
        this.stationByKernelId.put(assigned, stationId);
        return assigned;
    }

    public net.minecraft.resources.@Nullable Identifier getStationIdForKernel(short kernelId) {
        return this.stationByKernelId.get(kernelId);
    }

    public Map<net.minecraft.resources.Identifier, Short> getKernelIdByStation() {
        return Collections.unmodifiableMap(this.kernelIdByStation);
    }

    public int getOrAllocateRecipeId(short kernelId, String recipeKey) {
        String canonical = kernelId + "|" + recipeKey;
        Integer existing = this.recipeIdByCanonicalKey.get(canonical);
        if (existing != null) {
            return existing;
        }
        int id = Math.max(1, this.nextRecipeId);
        while (this.recipeKeyById.containsKey(id) && id < Integer.MAX_VALUE) {
            id++;
        }
        this.nextRecipeId = (id < Integer.MAX_VALUE) ? (id + 1) : Integer.MAX_VALUE;
        this.recipeIdByCanonicalKey.put(canonical, id);
        this.recipeKeyById.put(id, recipeKey);
        this.kernelIdByRecipeId.put(id, kernelId);
        return id;
    }

    public @Nullable String getRecipeKeyForId(int recipeId) {
        return this.recipeKeyById.get(recipeId);
    }

    public int getNextKernelId() {
        return this.nextKernelId;
    }

    public int getNextRecipeId() {
        return this.nextRecipeId;
    }

    public Map<String, Integer> getRecipeIdByCanonicalKey() {
        return Collections.unmodifiableMap(this.recipeIdByCanonicalKey);
    }

    public RouterCycleGuard getRouterCycleGuard() {
        return this.routerCycleGuard;
    }

    public Map<Integer, String> getRecipeKeyById() {
        return Collections.unmodifiableMap(this.recipeKeyById);
    }

    public Map<Integer, Short> getKernelIdByRecipeId() {
        return Collections.unmodifiableMap(this.kernelIdByRecipeId);
    }

    public void restoreResearchAndRoutingMetadata(
            BeyondStorageSavedData.ResearchAndRouterSavedRecord saved,
            de.mts.beyondstorage.core.resource.ResourceKeyInterner interner
    ) {
        this.interner = interner;
        this.nextKernelId = Math.max(1, saved.nextKernelId());
        this.nextRecipeId = Math.max(1, saved.nextRecipeId());
        this.researchBaysByPos.clear();
        this.researchBaysByPos.addAll(saved.researchBays());
        this.serverBenchesByPos.clear();
        this.serverBenchesByPos.addAll(saved.serverBenches());

        this.kernelIdByStation.clear();
        this.stationByKernelId.clear();
        for (BeyondStorageSavedData.KernelBindingRecord kb : saved.kernelBindings()) {
            net.minecraft.resources.Identifier id = net.minecraft.resources.Identifier.tryParse(kb.stationId());
            if (id != null && kb.kernelId() > 0) {
                this.kernelIdByStation.put(id, kb.kernelId());
                this.stationByKernelId.put(kb.kernelId(), id);
                if (kb.kernelId() >= this.nextKernelId) {
                    this.nextKernelId = kb.kernelId() + 1;
                }
            }
        }

        this.recipeIdByCanonicalKey.clear();
        this.recipeKeyById.clear();
        this.kernelIdByRecipeId.clear();
        for (BeyondStorageSavedData.RecipeBindingRecord rb : saved.recipeBindings()) {
            if (rb.recipeId() > 0 && rb.kernelId() >= 0 && rb.recipeKey() != null && !rb.recipeKey().isEmpty()) {
                String canonical = rb.kernelId() + "|" + rb.recipeKey();
                this.recipeIdByCanonicalKey.put(canonical, rb.recipeId());
                this.recipeKeyById.put(rb.recipeId(), rb.recipeKey());
                this.kernelIdByRecipeId.put(rb.recipeId(), rb.kernelId());
                if (rb.recipeId() >= this.nextRecipeId) {
                    this.nextRecipeId = rb.recipeId() + 1;
                }
            }
        }

        this.routerLinksById.clear();
        for (BeyondStorageSavedData.PersistedRouterLinkRecord rr : saved.routerLinks()) {
            RouterLink link = new RouterLink(rr.routerId(), rr.mainNetworkId(), rr.subNetworkId());
            link.setFeBridgeEnabled(rr.feBridgeEnabled());
            link.setMaxFeBridgePerTick(rr.maxFeBridgePerTick());
            link.getInboundRules().setMode(rr.inboundMode());
            link.getOutboundRules().setMode(rr.outboundMode());
            for (BeyondStorageSavedData.PersistedRouterRuleRecord rule : rr.inboundRules()) {
                long key = interner.intern(rule.resourceKind(), rule.canonicalId());
                link.getInboundRules().setRule(key, rule.permissions());
            }
            for (BeyondStorageSavedData.PersistedRouterRuleRecord rule : rr.outboundRules()) {
                long key = interner.intern(rule.resourceKind(), rule.canonicalId());
                link.getOutboundRules().setRule(key, rule.permissions());
            }
            this.routerLinksById.put(rr.routerId(), link);
        }
    }

    public BeyondStorageSavedData.ResearchAndRouterSavedRecord exportResearchAndRoutingMetadata(
            de.mts.beyondstorage.core.resource.ResourceKeyInterner interner
    ) {
        List<BeyondStorageSavedData.KernelBindingRecord> kernelList = new ArrayList<>(this.stationByKernelId.size());
        for (Map.Entry<Short, net.minecraft.resources.Identifier> e : this.stationByKernelId.entrySet()) {
            kernelList.add(new BeyondStorageSavedData.KernelBindingRecord(e.getKey(), e.getValue().toString()));
        }
        List<BeyondStorageSavedData.RecipeBindingRecord> recipeList = new ArrayList<>(this.recipeKeyById.size());
        for (Map.Entry<Integer, String> e : this.recipeKeyById.entrySet()) {
            short kId = this.kernelIdByRecipeId.getOrDefault(e.getKey(), (short) 0);
            recipeList.add(new BeyondStorageSavedData.RecipeBindingRecord(e.getKey(), kId, e.getValue()));
        }
        List<BeyondStorageSavedData.PersistedRouterLinkRecord> routerList = new ArrayList<>(this.routerLinksById.size());
        for (RouterLink link : this.routerLinksById.values()) {
            routerList.add(exportRouterLinkRecord(link, interner));
        }
        return new BeyondStorageSavedData.ResearchAndRouterSavedRecord(
                this.nextKernelId,
                this.nextRecipeId,
                new ArrayList<>(this.researchBaysByPos),
                kernelList,
                recipeList,
                routerList,
                new ArrayList<>(this.serverBenchesByPos)
        );
    }

    private static BeyondStorageSavedData.PersistedRouterLinkRecord exportRouterLinkRecord(
            RouterLink link,
            de.mts.beyondstorage.core.resource.ResourceKeyInterner interner
    ) {
        List<BeyondStorageSavedData.PersistedRouterRuleRecord> inRules =
                exportRuleSet(link.getInboundRules(), interner);
        List<BeyondStorageSavedData.PersistedRouterRuleRecord> outRules =
                exportRuleSet(link.getOutboundRules(), interner);
        return new BeyondStorageSavedData.PersistedRouterLinkRecord(
                link.getRouterId(),
                link.getMainNetworkId(),
                link.getSubNetworkId(),
                link.isFeBridgeEnabled(),
                link.getMaxFeBridgePerTick(),
                link.getInboundRules().getMode(),
                link.getOutboundRules().getMode(),
                inRules,
                outRules
        );
    }

    private static List<BeyondStorageSavedData.PersistedRouterRuleRecord> exportRuleSet(
            de.mts.beyondstorage.core.network.RouterRuleSet ruleSet,
            de.mts.beyondstorage.core.resource.ResourceKeyInterner interner
    ) {
        int count = ruleSet.getRuleCount();
        List<BeyondStorageSavedData.PersistedRouterRuleRecord> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            long key = ruleSet.getRuleKeyAt(i);
            byte perms = ruleSet.getRulePermissionsAt(i);
            String canonical = interner.getCanonicalId(key);
            if (canonical != null && !canonical.isEmpty()) {
                out.add(new BeyondStorageSavedData.PersistedRouterRuleRecord(
                        canonical,
                        ResourceKey.kindOf(key),
                        perms
                ));
            }
        }
        return out;
    }

    public RouterLink getOrCreateRouterLink(long routerId, long mainNetId, long subNetId) {
        RouterLink existing = this.routerLinksById.get(routerId);
        if (existing != null) {
            return existing;
        }
        RouterLink created = new RouterLink(routerId, mainNetId, subNetId);
        this.routerLinksById.put(routerId, created);
        return created;
    }

    public @Nullable RouterLink getPersistedRouterLink(long routerId) {
        return this.routerLinksById.get(routerId);
    }

    public Collection<RouterLink> getAllRouterLinks() {
        return Collections.unmodifiableCollection(this.routerLinksById.values());
    }

    public long findPrimaryRouterModuleId(ManagedNetwork subNet) {
        NetworkState state = subNet.getState();
        for (int i = 0; i < state.getRackCount(); i++) {
            RackState rack = state.getRackAt(i);
            for (int u = 0; u < CoreConstants.RACK_UNITS; u++) {
                RackModuleSpec spec = rack.getModuleAtBaseU(u);
                if (spec != null && spec.getKind() == RackModuleKind.ROUTER) {
                    return spec.getModuleId();
                }
            }
        }
        return 0L;
    }

    public record RouterUplinkStatus(
            RouterLink link,
            long mainNetworkId,
            long subNetworkId,
            boolean uplinkConnected,
            boolean cycleBlocked,
            int hopDepth,
            long effectiveBwPerTick
    ) {
    }

    public RouterUplinkStatus inspectRouterStatus(long routerModuleId, long hostNetworkId) {
        RouterLink link = getOrCreateRouterLink(routerModuleId, 0L, hostNetworkId);
        long mainNetId = link.getMainNetworkId();
        long subNetId = link.getSubNetworkId();
        ManagedNetwork mainNet = (mainNetId > 0L) ? this.networksById.get(mainNetId) : null;
        ManagedNetwork subNet = (subNetId > 0L) ? this.networksById.get(subNetId) : null;
        boolean connected = (mainNet != null && subNet != null && mainNetId != subNetId
                && mainNet.getState().getRouterLink(routerModuleId) != null);
        boolean cycleBlocked = false;
        int hopDepth = 0;
        long effBw = 0L;
        if (connected) {
            cycleBlocked = wouldCreateRouterCycle(mainNetId, subNetId);
            hopDepth = computeHopDepth(mainNetId, subNetId);
            effBw = Math.min(mainNet.getState().getTotalBwPerTick(), subNet.getState().getTotalBwPerTick());
        } else {
            // Check if any active gate link references this host network as main or sub
            for (ManagedNetwork candidate : this.networksById.values()) {
                RouterLink active = candidate.getState().getRouterLink(routerModuleId);
                if (active != null) {
                    mainNet = this.networksById.get(active.getMainNetworkId());
                    subNet = this.networksById.get(active.getSubNetworkId());
                    if (mainNet != null && subNet != null) {
                        link = active;
                        mainNetId = active.getMainNetworkId();
                        subNetId = active.getSubNetworkId();
                        connected = true;
                        hopDepth = computeHopDepth(mainNetId, subNetId);
                        effBw = Math.min(mainNet.getState().getTotalBwPerTick(), subNet.getState().getTotalBwPerTick());
                    }
                    break;
                }
            }
        }
        return new RouterUplinkStatus(link, mainNetId, subNetId, connected, cycleBlocked, hopDepth, effBw);
    }

    private int computeHopDepth(long mainNetId, long subNetId) {
        int depth = 1;
        long curr = mainNetId;
        Set<Long> seen = new HashSet<>();
        seen.add(subNetId);
        while (curr > 0L && seen.add(curr) && depth < RouterCycleGuard.DEFAULT_MAX_HOPS) {
            boolean foundParent = false;
            for (ManagedNetwork candidate : this.networksById.values()) {
                NetworkState st = candidate.getState();
                for (int i = 0; i < st.getRouterLinkCount(); i++) {
                    if (st.getRouterLinkAt(i).getSubNetworkId() == curr) {
                        curr = candidate.getNetworkId();
                        depth++;
                        foundParent = true;
                        break;
                    }
                }
                if (foundParent) {
                    break;
                }
            }
            if (!foundParent) {
                break;
            }
        }
        return depth;
    }

    // -------------------------------------------------------------------------
    // SavedData Restore & Cleanup
    // -------------------------------------------------------------------------

    @Nullable
    public ManagedNetwork restoreNetwork(BeyondStorageSavedData.NetworkRecord rec) {
        if (rec.rackStates().isEmpty()) {
            // Automatically drop orphaned rackless cable-only islands from legacy SavedData.
            return null;
        }

        NetworkState state = new NetworkState(rec.networkId(), new StoragePool());
        state.setDielectricCoolantKey(this.dielectricCoolantKey);
        ManagedNetwork managed = new ManagedNetwork(state);
        managed.getMemberNodes().addAll(rec.memberNodes());
        managed.getMemberRacks().addAll(rec.memberRacks());

        this.networksById.put(rec.networkId(), managed);
        if (rec.networkId() >= this.nextNetworkId) {
            this.nextNetworkId = rec.networkId() + 1L;
        }
        for (NodePos nodePos : rec.memberNodes()) {
            this.posToNetworkId.put(nodePos, rec.networkId());
        }
        for (BeyondStorageSavedData.PersistedRackRecord rackRec : rec.rackStates()) {
            RackState rack = rackRec.toCoreRackState();
            state.addRack(rack);
            mountRackPartitions(rack, state.getStoragePool());
            managed.getMemberRacks().add(rackRec.pos());
            managed.getMemberNodes().add(rackRec.pos());
            this.posToNetworkId.put(rackRec.pos(), rec.networkId());
            this.rackPosToRackId.put(rackRec.pos(), rack.getRackId());
            this.rackIdToPos.put(rack.getRackId(), rackRec.pos());
            if (rack.getRackId() >= this.nextRackId) {
                this.nextRackId = rack.getRackId() + 1L;
            }
            for (BeyondStorageSavedData.PersistedModuleSpecRecord mod : rackRec.modules()) {
                if (mod.moduleId() >= this.nextModuleId) {
                    this.nextModuleId = mod.moduleId() + 1L;
                }
            }
        }
        if (rec.anchorRackId() != 0L) {
            state.setAnchorRackId(rec.anchorRackId());
        }
        managed.getHsmController().restoreFromSavedRecord(rec.hsmConfig());
        recomputeLinkPortsAndNotify(managed);
        state.getPowerGrid().setStoredFe(rec.storedFe());

        for (BeyondStorageSavedData.KernelProgressRecord kp : rec.research()) {
            state.getResearchManager().restoreKernelState(
                    kp.kernelId(),
                    kp.researched(),
                    kp.status(),
                    kp.unlockedRecipeArray(),
                    state.getComputePool()
            );
        }
        managed.refreshCachedPowerHints();
        return managed;
    }

    /**
     * Refreshes peripheral bindings across all restored networks after gates, extractors, and
     * access points have been loaded from {@link BeyondStorageSavedData}.
     */
    public void finalizeRestoredPeripherals() {
        List<ManagedNetwork> all = new ArrayList<>(this.networksById.values());
        for (ManagedNetwork net : all) {
            recomputeLinkPortsAndNotify(net);
        }
    }

    // -------------------------------------------------------------------------
    // Node Placement, Removal, Merge & Split
    // -------------------------------------------------------------------------

    /**
     * Handles placing a {@code server_rack}, {@code network_cable}, or peripheral node at {@code pos}.
     * Rackless cable/peripheral islands remain unassigned (no empty {@link ManagedNetwork} is created)
     * until a rack connects via BFS.
     */
    @Nullable
    public ManagedNetwork onNodePlaced(
            NodePos pos,
            boolean isRack,
            @Nullable RackState initialRackState,
            TopologyGraphAccess world
    ) {
        ManagedNetwork existing = getNetworkAt(pos);
        if (existing != null) {
            if (isRack && initialRackState != null && !this.rackPosToRackId.containsKey(pos)) {
                attachRackToNetwork(existing, pos, initialRackState);
            }
            recomputeLinkPortsAndNotify(existing);
            return existing;
        }

        // BFS across reachable network nodes starting at pos: gather existing networks + unassigned islands.
        TreeSet<Long> neighborNetIds = new TreeSet<>();
        Set<NodePos> unassigned = new LinkedHashSet<>();
        ArrayDeque<NodePos> queue = new ArrayDeque<>();
        Set<NodePos> visited = new HashSet<>();
        queue.add(pos);
        visited.add(pos);

        while (!queue.isEmpty()) {
            NodePos curr = queue.poll();
            Long currNetId = this.posToNetworkId.get(curr);
            if (currNetId != null && this.networksById.containsKey(currNetId)) {
                neighborNetIds.add(currNetId);
                // Do not expand past nodes already belonging to an active network.
                continue;
            }
            unassigned.add(curr);
            for (Direction dir : Direction.values()) {
                NodePos next = curr.relative(dir);
                if (visited.contains(next)) {
                    continue;
                }
                if (world.canConnect(curr, dir, next)) {
                    visited.add(next);
                    queue.add(next);
                }
            }
            world.forEachBridgedNetworkNeighbor(curr, bridgedNext -> {
                if (visited.add(bridgedNext)) {
                    queue.add(bridgedNext);
                }
            });
        }

        if (neighborNetIds.isEmpty() && !isRack) {
            // Rackless cable/peripheral island: keep nodes unassigned until a rack joins.
            return null;
        }

        ManagedNetwork target;
        if (neighborNetIds.isEmpty()) {
            long id = this.nextNetworkId++;
            NetworkState state = new NetworkState(id, new StoragePool());
            state.setDielectricCoolantKey(this.dielectricCoolantKey);
            target = new ManagedNetwork(state);
            this.networksById.put(id, target);
        } else {
            long primaryId = neighborNetIds.first();
            target = this.networksById.get(primaryId);
            for (Long otherId : neighborNetIds) {
                if (otherId == primaryId) {
                    continue;
                }
                ManagedNetwork other = this.networksById.remove(otherId);
                if (other != null) {
                    mergeInto(target, other);
                }
            }
        }

        for (NodePos uPos : unassigned) {
            target.getMemberNodes().add(uPos);
            this.posToNetworkId.put(uPos, target.getNetworkId());
        }

        if (isRack) {
            RackState rack = (initialRackState != null) ? initialRackState : new RackState(allocateRackId());
            attachRackToNetwork(target, pos, rack);
        }

        recomputeLinkPortsAndNotify(target);
        return target;
    }

    /**
     * Explicit idempotent rack removal entry point.
     */
    public void onRackRemoved(NodePos pos, TopologyGraphAccess world) {
        onNodeRemoved(pos, world);
    }

    public boolean isPartitionAssignedToAnyRack(long partitionId) {
        if (partitionId <= 0L) {
            return false;
        }
        for (ManagedNetwork net : this.networksById.values()) {
            NetworkState state = net.getState();
            int rCount = state.getRackCount();
            for (int i = 0; i < rCount; i++) {
                RackState rack = state.getRackAt(i);
                for (int u = 0; u < CoreConstants.RACK_UNITS; u++) {
                    RackModuleSpec spec = rack.getModuleAtBaseU(u);
                    if (spec == null) {
                        continue;
                    }
                    for (long pid : spec.getPartitionIds()) {
                        if (pid == partitionId) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    /**
     * Handles removing a network node at {@code pos}. Performs peripheral cleanup, partition
     * unmount without deleting offloaded {@link StoragePartition} data, atomic anchor failover,
     * BFS split detection, and automatic purging of any rackless cable-only islands.
     */
    public void onNodeRemoved(NodePos pos, TopologyGraphAccess world) {
        // Always clean up any peripheral metadata anchored directly at the removed block.
        EnumMap<Direction, GateNodeMeta> removedGates = this.gatesByPosAndSide.remove(pos);
        if (removedGates != null) {
            for (GateNodeMeta removedGate : removedGates.values()) {
                this.gatesById.remove(removedGate.gateId());
                this.loadedGateIds.remove(removedGate.gateId());
            }
        }
        ExtractorNode removedExtractor = this.extractorsByPos.remove(pos);
        this.accessPointRegistry.remove(pos);
        this.terminalsByPos.remove(pos);
        this.researchBaysByPos.remove(pos);
        this.serverBenchesByPos.remove(pos);

        Long netId = this.posToNetworkId.remove(pos);
        if (netId == null) {
            return;
        }
        ManagedNetwork net = this.networksById.get(netId);
        if (net == null) {
            return;
        }

        if (removedExtractor != null) {
            net.getState().removeExtractor(removedExtractor.getNodeId());
        }
        if (removedGates != null) {
            for (GateNodeMeta removedGate : removedGates.values()) {
                net.getState().getExternalGateRegistry().setGateChunkLoaded(removedGate.gateId(), false);
                net.getState().removeRouterLink(removedGate.gateId());
                if (this.gateRemovedCallback != null) {
                    this.gateRemovedCallback.onGateRemoved(net.getNetworkId(), removedGate.gateId(), net);
                }
            }
        }

        net.getMemberNodes().remove(pos);
        Long removedRackId = this.rackPosToRackId.remove(pos);
        if (removedRackId != null) {
            this.rackIdToPos.remove(removedRackId);
            net.getMemberRacks().remove(pos);
            RackState rack = net.getState().getRack(removedRackId);
            if (rack != null) {
                unmountRackPartitions(rack, net.getState().getStoragePool());
                net.getState().removeRack(removedRackId);
            }
            if (this.bindingCallback != null) {
                this.bindingCallback.onRackBindingChanged(pos, 0L, 0L, false);
            }
        }

        if (net.getMemberRacks().isEmpty() || net.getState().getRackCount() == 0) {
            purgeRacklessNetwork(net);
            return;
        }

        splitIfDisconnected(net, world);
    }

    /**
     * Attaches or detaches a {@code cooling_tower} at the back face of {@code rackPos}.
     * Attaching triggers a split check; detaching checks for a merge with the back neighbor
     * (including any previously detached rackless cable island).
     */
    public void onCoolingTowerChanged(NodePos rackPos, boolean attached, TopologyGraphAccess world) {
        onCoolingTowerChanged(
                rackPos,
                attached,
                de.mts.beyondstorage.core.CoreConstants.COOLING_TOWER_AIR_HU,
                de.mts.beyondstorage.core.CoreConstants.COOLING_TOWER_COOLANT_HU,
                de.mts.beyondstorage.core.CoreConstants.COOLING_TOWER_COOLANT_BATCH_MB,
                de.mts.beyondstorage.core.CoreConstants.COOLING_TOWER_FE_PER_TICK,
                world
        );
    }

    public void onCoolingTowerChanged(
            NodePos rackPos,
            boolean attached,
            int airHu,
            int fluidHu,
            int coolantBatchMb,
            int fePerTick,
            TopologyGraphAccess world
    ) {
        ManagedNetwork net = getNetworkAt(rackPos);
        Long rackId = this.rackPosToRackId.get(rackPos);
        if (net == null || rackId == null) {
            return;
        }
        RackState rack = net.getState().getRack(rackId);
        if (rack == null) {
            return;
        }
        rack.setCoolingTowerProfile(attached, attached, airHu, fluidHu, coolantBatchMb, fePerTick);
        net.getState().markTopologyDirty();

        if (attached) {
            splitIfDisconnected(net, world);
        } else {
            Direction facing = world.getRackFacing(rackPos);
            if (facing != null) {
                Direction backDir = facing.getOpposite();
                NodePos backPos = rackPos.relative(backDir);
                if (world.canConnect(rackPos, backDir, backPos)) {
                    Long otherNetId = this.posToNetworkId.get(backPos);
                    if (otherNetId != null && otherNetId != net.getNetworkId()) {
                        ManagedNetwork other = this.networksById.get(otherNetId);
                        if (other != null) {
                            long keepId = Math.min(net.getNetworkId(), otherNetId);
                            ManagedNetwork target = (keepId == net.getNetworkId()) ? net : other;
                            ManagedNetwork absorbed = (keepId == net.getNetworkId()) ? other : net;
                            this.networksById.remove(absorbed.getNetworkId());
                            mergeInto(target, absorbed);
                            recomputeLinkPortsAndNotify(target);
                            return;
                        }
                    } else if (otherNetId == null) {
                        // Absorb any unassigned cable/peripheral island that was detached behind this tower.
                        absorbUnassignedFrom(net, backPos, world);
                    }
                }
            }
            recomputeLinkPortsAndNotify(net);
        }
    }

    public void mountRackPartitions(RackState rack, StoragePool pool) {
        boolean refreshNeeded = false;
        for (int u = 0; u < CoreConstants.RACK_UNITS; u++) {
            RackModuleSpec spec = rack.getModuleAtBaseU(u);
            if (spec == null) {
                continue;
            }
            for (long partId : spec.getPartitionIds()) {
                StoragePartition partition = this.globalPartitions.get(partId);
                if (partition != null) {
                    partition.setRoutingMetadata(spec.getModuleId(), spec.getStoragePriority());
                    if (pool.getPartition(partId) != null) {
                        refreshNeeded = true;
                    } else {
                        pool.mount(partition);
                    }
                }
            }
        }
        if (refreshNeeded) {
            pool.refreshPriorityOrder();
        }
    }

    public void unmountRackPartitions(RackState rack, StoragePool pool) {
        for (int u = 0; u < CoreConstants.RACK_UNITS; u++) {
            RackModuleSpec spec = rack.getModuleAtBaseU(u);
            if (spec == null) {
                continue;
            }
            for (long partId : spec.getPartitionIds()) {
                pool.unmount(partId);
            }
        }
    }

    private void absorbUnassignedFrom(ManagedNetwork target, NodePos startPos, TopologyGraphAccess world) {
        ArrayDeque<NodePos> queue = new ArrayDeque<>();
        Set<NodePos> visited = new HashSet<>();
        queue.add(startPos);
        visited.add(startPos);
        while (!queue.isEmpty()) {
            NodePos curr = queue.poll();
            if (this.posToNetworkId.containsKey(curr)) {
                continue;
            }
            target.getMemberNodes().add(curr);
            this.posToNetworkId.put(curr, target.getNetworkId());
            for (Direction dir : Direction.values()) {
                NodePos next = curr.relative(dir);
                if (visited.contains(next)) {
                    continue;
                }
                if (world.canConnect(curr, dir, next)) {
                    visited.add(next);
                    queue.add(next);
                }
            }
            world.forEachBridgedNetworkNeighbor(curr, bridgedNext -> {
                if (visited.add(bridgedNext)) {
                    queue.add(bridgedNext);
                }
            });
        }
    }

    /**
     * Event-driven merge/split evaluation invoked when a DATA strand in a {@code cable_tray} or
     * a freestanding data {@code standalone_cable} is added, mutated, or removed.
     */
    public void onConductorBridgeChanged(Collection<NodePos> candidateEndpoints, TopologyGraphAccess world) {
        if (candidateEndpoints == null || candidateEndpoints.isEmpty()) {
            return;
        }
        // 1. Merge any distinct networks (and absorb unassigned nodes) now reachable across data conductors.
        for (NodePos ep : candidateEndpoints) {
            if (!world.isNetworkNode(ep)) {
                continue;
            }
            TreeSet<Long> reachableNetIds = new TreeSet<>();
            Set<NodePos> unassigned = new LinkedHashSet<>();
            ArrayDeque<NodePos> queue = new ArrayDeque<>();
            Set<NodePos> visited = new HashSet<>();
            queue.add(ep);
            visited.add(ep);

            while (!queue.isEmpty()) {
                NodePos curr = queue.poll();
                Long currNetId = this.posToNetworkId.get(curr);
                if (currNetId != null && this.networksById.containsKey(currNetId)) {
                    reachableNetIds.add(currNetId);
                } else {
                    unassigned.add(curr);
                }
                for (Direction dir : Direction.values()) {
                    NodePos next = curr.relative(dir);
                    if (!visited.contains(next) && world.canConnect(curr, dir, next)) {
                        visited.add(next);
                        queue.add(next);
                    }
                }
                world.forEachBridgedNetworkNeighbor(curr, bridgedNext -> {
                    if (visited.add(bridgedNext)) {
                        queue.add(bridgedNext);
                    }
                });
            }

            if (reachableNetIds.isEmpty()) {
                continue;
            }
            long primaryId = reachableNetIds.first();
            ManagedNetwork target = this.networksById.get(primaryId);
            if (target == null) {
                continue;
            }
            boolean mergedAny = false;
            for (Long otherId : reachableNetIds) {
                if (otherId == primaryId) {
                    continue;
                }
                ManagedNetwork other = this.networksById.remove(otherId);
                if (other != null) {
                    mergeInto(target, other);
                    mergedAny = true;
                }
            }
            boolean absorbedAny = false;
            for (NodePos uPos : unassigned) {
                if (!this.posToNetworkId.containsKey(uPos)) {
                    target.getMemberNodes().add(uPos);
                    this.posToNetworkId.put(uPos, target.getNetworkId());
                    absorbedAny = true;
                }
            }
            if (mergedAny || absorbedAny) {
                recomputeLinkPortsAndNotify(target);
            }
        }

        // 2. Re-evaluate splits on every network touching any candidate endpoint.
        Set<Long> affectedIds = new LinkedHashSet<>();
        for (NodePos ep : candidateEndpoints) {
            Long netId = this.posToNetworkId.get(ep);
            if (netId != null && this.networksById.containsKey(netId)) {
                affectedIds.add(netId);
            }
        }
        for (Long netId : affectedIds) {
            ManagedNetwork net = this.networksById.get(netId);
            if (net != null) {
                splitIfDisconnected(net, world);
            }
        }
    }

    private void purgeRacklessNetwork(ManagedNetwork net) {
        this.networksById.remove(net.getNetworkId());
        for (NodePos nodePos : net.getMemberNodes()) {
            Long mapped = this.posToNetworkId.get(nodePos);
            if (mapped != null && mapped == net.getNetworkId()) {
                this.posToNetworkId.remove(nodePos);
            }
            this.accessPointRegistry.updateNetworkId(nodePos, 0L);
            ExtractorNode ext = this.extractorsByPos.get(nodePos);
            if (ext != null) {
                net.getState().removeExtractor(ext.getNodeId());
            }
            EnumMap<Direction, GateNodeMeta> gates = this.gatesByPosAndSide.get(nodePos);
            if (gates != null) {
                for (GateNodeMeta gate : gates.values()) {
                    net.getState().getExternalGateRegistry().setGateChunkLoaded(gate.gateId(), false);
                    net.getState().removeRouterLink(gate.gateId());
                }
            }
        }
        net.getMemberNodes().clear();
        net.getMemberRacks().clear();
    }

    private void attachRackToNetwork(ManagedNetwork net, NodePos pos, RackState rack) {
        long rackId = rack.getRackId();
        if (rackId >= this.nextRackId) {
            this.nextRackId = rackId + 1L;
        }
        net.getState().addRack(rack);
        mountRackPartitions(rack, net.getState().getStoragePool());
        net.getMemberRacks().add(pos);
        this.rackPosToRackId.put(pos, rackId);
        this.rackIdToPos.put(rackId, pos);
    }

    private void mergeInto(ManagedNetwork target, ManagedNetwork absorbed) {
        long targetPrevStored = target.getState().getPowerGrid().getStoredFe();
        long absorbedStored = absorbed.getState().getPowerGrid().getStoredFe();
        long absorbedPending = absorbed.harvestPendingExternalFe();

        List<NodePos> absorbedRacks = new ArrayList<>(absorbed.getMemberRacks());
        for (NodePos rPos : absorbedRacks) {
            Long rId = this.rackPosToRackId.get(rPos);
            if (rId != null) {
                RackState rack = absorbed.getState().getRack(rId);
                if (rack != null) {
                    unmountRackPartitions(rack, absorbed.getState().getStoragePool());
                    absorbed.getState().removeRack(rId);
                    target.getState().addRack(rack);
                    mountRackPartitions(rack, target.getState().getStoragePool());
                }
            }
            target.getMemberRacks().add(rPos);
        }

        for (NodePos nodePos : absorbed.getMemberNodes()) {
            target.getMemberNodes().add(nodePos);
            this.posToNetworkId.put(nodePos, target.getNetworkId());
            ExtractorNode ext = this.extractorsByPos.get(nodePos);
            if (ext != null) {
                absorbed.getState().removeExtractor(ext.getNodeId());
                target.getState().addExtractor(ext);
            }
        }

        absorbed.getState().getResearchManager().exportKernelStates((kernelId, researched, status, unlockedRecipes) -> {
            if (!target.getState().getResearchManager().isKernelResearched(kernelId) && researched) {
                target.getState().getResearchManager().restoreKernelState(
                        kernelId, true, status, unlockedRecipes, target.getState().getComputePool()
                );
            } else if (unlockedRecipes.length > 0) {
                byte currentStatus = target.getState().getResearchManager().getKernelStatus(kernelId);
                boolean currentResearched = target.getState().getResearchManager().isKernelResearched(kernelId);
                target.getState().getResearchManager().restoreKernelState(
                        kernelId, currentResearched, currentStatus, unlockedRecipes, target.getState().getComputePool()
                );
            }
        });

        target.getState().forceRefreshTopology();
        long combined = saturatingAdd(targetPrevStored, absorbedStored);
        target.getState().getPowerGrid().setStoredFe(combined);
        target.addPendingExternalFe(absorbedPending);
    }

    private void splitIfDisconnected(ManagedNetwork net, TopologyGraphAccess world) {
        Set<NodePos> remaining = new LinkedHashSet<>(net.getMemberNodes());
        List<Set<NodePos>> components = new ArrayList<>();
        Set<NodePos> visited = new LinkedHashSet<>();

        for (NodePos start : remaining) {
            if (visited.contains(start)) {
                continue;
            }
            Set<NodePos> comp = new LinkedHashSet<>();
            ArrayDeque<NodePos> queue = new ArrayDeque<>();
            queue.add(start);
            visited.add(start);
            while (!queue.isEmpty()) {
                NodePos curr = queue.poll();
                comp.add(curr);
                for (Direction dir : Direction.values()) {
                    NodePos next = curr.relative(dir);
                    if (!remaining.contains(next) || visited.contains(next)) {
                        continue;
                    }
                    if (world.canConnect(curr, dir, next)) {
                        visited.add(next);
                        queue.add(next);
                    }
                }
                world.forEachBridgedNetworkNeighbor(curr, bridgedNext -> {
                    if (remaining.contains(bridgedNext) && visited.add(bridgedNext)) {
                        queue.add(bridgedNext);
                    }
                });
            }
            components.add(comp);
        }

        if (components.size() <= 1) {
            recomputeLinkPortsAndNotify(net);
            return;
        }

        // Only components containing at least one rack survive as networks.
        long anchorId = net.getState().getAnchorRackId();
        NodePos anchorPos = (anchorId != 0L) ? this.rackIdToPos.get(anchorId) : null;
        int keeperIndex = -1;
        if (anchorPos != null) {
            for (int i = 0; i < components.size(); i++) {
                if (components.get(i).contains(anchorPos)) {
                    keeperIndex = i;
                    break;
                }
            }
        }
        if (keeperIndex < 0) {
            for (int i = 0; i < components.size(); i++) {
                if (componentHasRack(components.get(i))) {
                    keeperIndex = i;
                    break;
                }
            }
        }
        if (keeperIndex < 0) {
            purgeRacklessNetwork(net);
            return;
        }

        long preSplitStoredFe = net.getState().getPowerGrid().getStoredFe();
        net.getState().forceRefreshTopology();
        long preSplitUpsCap = net.getState().getTotalUpsCapacityFe();
        long remainingStoredFe = preSplitStoredFe;

        List<ManagedNetwork> affected = new ArrayList<>(components.size());
        affected.add(net);

        for (int i = 0; i < components.size(); i++) {
            if (i == keeperIndex) {
                continue;
            }
            Set<NodePos> comp = components.get(i);
            if (!componentHasRack(comp)) {
                // Rackless cable/peripheral island: detach cleanly instead of creating an empty network.
                for (NodePos nodePos : comp) {
                    net.getMemberNodes().remove(nodePos);
                    this.posToNetworkId.remove(nodePos);
                    this.accessPointRegistry.updateNetworkId(nodePos, 0L);
                    ExtractorNode ext = this.extractorsByPos.get(nodePos);
                    if (ext != null) {
                        net.getState().removeExtractor(ext.getNodeId());
                    }
                    EnumMap<Direction, GateNodeMeta> gates = this.gatesByPosAndSide.get(nodePos);
                    if (gates != null) {
                        for (GateNodeMeta gate : gates.values()) {
                            net.getState().getExternalGateRegistry().setGateChunkLoaded(gate.gateId(), false);
                            net.getState().removeRouterLink(gate.gateId());
                        }
                    }
                }
                continue;
            }

            long newNetId = this.nextNetworkId++;
            NetworkState newState = new NetworkState(newNetId, new StoragePool());
            newState.setDielectricCoolantKey(this.dielectricCoolantKey);
            ManagedNetwork splitNet = new ManagedNetwork(newState);

            for (NodePos nodePos : comp) {
                net.getMemberNodes().remove(nodePos);
                splitNet.getMemberNodes().add(nodePos);
                this.posToNetworkId.put(nodePos, newNetId);

                ExtractorNode ext = this.extractorsByPos.get(nodePos);
                if (ext != null) {
                    net.getState().removeExtractor(ext.getNodeId());
                    newState.addExtractor(ext);
                }

                if (net.getMemberRacks().remove(nodePos)) {
                    splitNet.getMemberRacks().add(nodePos);
                    Long rId = this.rackPosToRackId.get(nodePos);
                    if (rId != null) {
                        RackState rack = net.getState().getRack(rId);
                        if (rack != null) {
                            unmountRackPartitions(rack, net.getState().getStoragePool());
                            net.getState().removeRack(rId);
                            newState.addRack(rack);
                            mountRackPartitions(rack, newState.getStoragePool());
                        }
                    }
                }
            }

            newState.forceRefreshTopology();
            long share = 0L;
            if (preSplitUpsCap > 0L && newState.getTotalUpsCapacityFe() > 0L && remainingStoredFe > 0L) {
                share = (long) Math.min(remainingStoredFe,
                        Math.round((double) preSplitStoredFe * ((double) newState.getTotalUpsCapacityFe() / (double) preSplitUpsCap)));
                remainingStoredFe -= share;
            }
            newState.getPowerGrid().setStoredFe(share);

            this.networksById.put(newNetId, splitNet);
            affected.add(splitNet);
        }

        net.getState().forceRefreshTopology();
        net.getState().getPowerGrid().setStoredFe(remainingStoredFe);

        for (ManagedNetwork m : affected) {
            recomputeLinkPortsAndNotify(m);
        }
    }

    private boolean componentHasRack(Set<NodePos> component) {
        for (NodePos p : component) {
            if (this.rackPosToRackId.containsKey(p)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Exact per-network Switch-Port accounting breakdown guaranteed to satisfy:
     * {@code rackLinkPorts + serverPorts + gateCount + terminalCount + accessPointCount + extractorCount + researchBayCount + serverBenchCount == portsUsed}.
     */
    public record PortBreakdown(
            int portsUsed,
            int portsProvided,
            int rackLinkPorts,
            int serverPorts,
            int gateCount,
            int terminalCount,
            int accessPointCount,
            int extractorCount,
            int researchBayCount,
            int serverBenchCount
    ) {
        public int sumComponents() {
            return this.rackLinkPorts
                    + this.serverPorts
                    + this.gateCount
                    + this.terminalCount
                    + this.accessPointCount
                    + this.extractorCount
                    + this.researchBayCount
                    + this.serverBenchCount;
        }
    }

    /**
     * Pure, FML-free Switch-Port breakdown computation for {@code net}, strictly bounded to
     * {@code net.getMemberNodes()} and {@code net.getState()}'s installed rack modules.
     */
    public PortBreakdown computePortBreakdown(ManagedNetwork net) {
        recomputeLinkPortsAndNotify(net);
        NetworkState state = net.getState();

        int gateCount = 0;
        int terminalOnlyCount = 0;
        int serverBenchCount = 0;
        int apCount = 0;
        int extractorCount = 0;
        int researchBayCount = 0;

        for (NodePos nodePos : net.getMemberNodes()) {
            Long mappedId = this.posToNetworkId.get(nodePos);
            if (mappedId != null && mappedId != net.getNetworkId()) {
                continue;
            }
            if (this.terminalsByPos.contains(nodePos)) {
                terminalOnlyCount++;
            }
            if (this.serverBenchesByPos.contains(nodePos)) {
                serverBenchCount++;
            }
            if (this.researchBaysByPos.contains(nodePos)) {
                researchBayCount++;
            }
            EnumMap<Direction, GateNodeMeta> gates = this.gatesByPosAndSide.get(nodePos);
            if (gates != null) {
                gateCount += gates.size();
            }
            if (this.extractorsByPos.containsKey(nodePos)) {
                extractorCount++;
            }
            if (this.accessPointRegistry.getAt(nodePos) != null) {
                apCount++;
            }
        }

        int rackLinkPorts = state.getRackLinkPorts();
        int rackModulePorts = 0;
        for (int i = 0; i < state.getRackCount(); i++) {
            RackState rack = state.getRackAt(i);
            for (int u = 0; u < CoreConstants.RACK_UNITS; u++) {
                RackModuleSpec mod = rack.getModuleAtBaseU(u);
                if (mod != null) {
                    rackModulePorts = saturatingAddInt(rackModulePorts, mod.getPortsConsumed());
                }
            }
        }

        int portsUsed = state.getTotalPortsUsed();
        int portsProvided = state.getTotalPortsProvided();
        int nonModulePorts = rackLinkPorts + gateCount + terminalOnlyCount + apCount
                + extractorCount + researchBayCount + serverBenchCount;
        int serverPorts = (nonModulePorts + rackModulePorts == portsUsed)
                ? rackModulePorts
                : Math.max(0, portsUsed - nonModulePorts);

        return new PortBreakdown(
                portsUsed,
                portsProvided,
                rackLinkPorts,
                serverPorts,
                gateCount,
                terminalOnlyCount,
                apCount,
                extractorCount,
                researchBayCount,
                serverBenchCount
        );
    }

    public void recomputeLinkPortsAndNotify(ManagedNetwork net) {
        NetworkState state = net.getState();
        long netId = net.getNetworkId();

        // Sync extractors, gates, and access points strictly from memberNodes owned by netId.
        int gateCount = 0;
        int apCount = 0;
        int apFeTotal = 0;
        int terminalCount = 0;
        int serverBenchCount = 0;
        int researchBayCount = 0;
        Set<Long> memberExtractorIds = new HashSet<>();

        for (NodePos nodePos : net.getMemberNodes()) {
            Long mappedId = this.posToNetworkId.get(nodePos);
            if (mappedId != null && mappedId != netId) {
                continue;
            }
            if (this.terminalsByPos.contains(nodePos)) {
                terminalCount++;
            }
            if (this.serverBenchesByPos.contains(nodePos)) {
                serverBenchCount++;
            }
            if (this.researchBaysByPos.contains(nodePos)) {
                researchBayCount++;
            }
            EnumMap<Direction, GateNodeMeta> gates = this.gatesByPosAndSide.get(nodePos);
            if (gates != null) {
                for (GateNodeMeta gate : gates.values()) {
                    gateCount++;
                    boolean activeCraftGate = this.loadedGateIds.contains(gate.gateId())
                            && gate.mode() == GateMode.CRAFTING_PROVIDER;
                    state.getExternalGateRegistry().setGateChunkLoaded(gate.gateId(), activeCraftGate);
                }
            }
            ExtractorNode ext = this.extractorsByPos.get(nodePos);
            if (ext != null) {
                memberExtractorIds.add(ext.getNodeId());
                if (state.getExtractor(ext.getNodeId()) == null) {
                    state.addExtractor(ext);
                }
            }
            AccessPointRegistry.AccessPointEntry ap = this.accessPointRegistry.getAt(nodePos);
            if (ap != null) {
                this.accessPointRegistry.updateNetworkId(nodePos, netId);
                apCount++;
                long sum = (long) apFeTotal + (long) ap.fePerTick();
                apFeTotal = (sum > Integer.MAX_VALUE) ? Integer.MAX_VALUE : (int) sum;
            }
        }

        // Remove any stale extractors in NetworkState that are no longer in memberNodes.
        if (state.getExtractorCount() != memberExtractorIds.size()) {
            List<Long> staleExtIds = new ArrayList<>();
            for (Map.Entry<NodePos, ExtractorNode> entry : this.extractorsByPos.entrySet()) {
                long extId = entry.getValue().getNodeId();
                if (!memberExtractorIds.contains(extId) && state.getExtractor(extId) != null) {
                    staleExtIds.add(extId);
                }
            }
            for (long staleId : staleExtIds) {
                state.removeExtractor(staleId);
            }
        }

        state.setRackLinkPorts(Math.max(0, state.getRackCount() - 1));
        state.setGateCount(gateCount);
        state.setTerminalCount(terminalCount + serverBenchCount);
        state.setAccessPointCount(apCount);
        state.setResearchBayCount(researchBayCount);
        state.setExternalAccessPointFePerTick(apFeTotal);
        state.forceRefreshTopology();
        net.getHsmController().syncToNetwork(state, this.interner);
        net.refreshCachedPowerHints();

        if (this.bindingCallback != null) {
            long anchorId = state.getAnchorRackId();
            for (NodePos rPos : net.getMemberRacks()) {
                Long rId = this.rackPosToRackId.get(rPos);
                if (rId != null) {
                    this.bindingCallback.onRackBindingChanged(rPos, rId, netId, rId == anchorId);
                }
            }
        }
    }

    private static int saturatingAddInt(int a, int b) {
        long sum = (long) a + (long) b;
        return (sum > Integer.MAX_VALUE) ? Integer.MAX_VALUE : (int) sum;
    }

    /**
     * Checks whether a network has at least one installed {@link RackModuleKind#ROUTER} module.
     */
    public boolean networkHasRouter(ManagedNetwork net) {
        NetworkState state = net.getState();
        for (int i = 0; i < state.getRackCount(); i++) {
            RackState rack = state.getRackAt(i);
            for (int u = 0; u < CoreConstants.RACK_UNITS; u++) {
                RackModuleSpec spec = rack.getModuleAtBaseU(u);
                if (spec != null && spec.getKind() == RackModuleKind.ROUTER) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Validates and registers a {@link RouterLink} from {@code mainNet} to {@code subNet} for a
     * {@code SUBNET_UPLINK} gate while preventing router cycles via {@link RouterCycleGuard}.
     */
    @Nullable
    public RouterLink syncSubnetUplink(GateNodeMeta gate, ManagedNetwork mainNet) {
        if (gate.mode() != GateMode.SUBNET_UPLINK) {
            disconnectGateRouterLink(gate, mainNet);
            return null;
        }
        NodePos targetPos = gate.pos().relative(gate.facing());
        ManagedNetwork subNet = getNetworkAt(targetPos);
        if (subNet == null
                || subNet.getNetworkId() == mainNet.getNetworkId()
                || !networkHasRouter(subNet)) {
            disconnectGateRouterLink(gate, mainNet);
            return null;
        }
        if (wouldCreateRouterCycle(mainNet.getNetworkId(), subNet.getNetworkId())) {
            disconnectGateRouterLink(gate, mainNet);
            return null;
        }
        long routerId = findPrimaryRouterModuleId(subNet);
        if (routerId <= 0L) {
            routerId = gate.gateId();
        }
        boolean newlyCreated = !this.routerLinksById.containsKey(routerId);
        RouterLink link = getOrCreateRouterLink(routerId, mainNet.getNetworkId(), subNet.getNetworkId());
        link.updateEndpoints(mainNet.getNetworkId(), subNet.getNetworkId());
        if (newlyCreated) {
            link.setFeBridgeEnabled(gate.feBridgeEnabled());
            link.setMaxFeBridgePerTick(gate.maxFeBridgePerTick());
        }
        if (mainNet.getState().getRouterLink(routerId) != link) {
            mainNet.getState().removeRouterLink(routerId);
            mainNet.getState().addRouterLink(link);
        }
        return link;
    }

    private void disconnectGateRouterLink(GateNodeMeta gate, ManagedNetwork mainNet) {
        mainNet.getState().removeRouterLink(gate.gateId());
        ManagedNetwork subNet = getNetworkAt(gate.pos().relative(gate.facing()));
        if (subNet != null && subNet.getNetworkId() != mainNet.getNetworkId()) {
            long routerId = findPrimaryRouterModuleId(subNet);
            if (routerId > 0L && !hasOtherSubnetUplinkTo(mainNet, subNet.getNetworkId(), gate.gateId())) {
                mainNet.getState().removeRouterLink(routerId);
            }
        }
    }

    private boolean hasOtherSubnetUplinkTo(ManagedNetwork mainNet, long subNetId, long excludedGateId) {
        for (NodePos nodePos : mainNet.getMemberNodes()) {
            EnumMap<Direction, GateNodeMeta> gates = this.gatesByPosAndSide.get(nodePos);
            if (gates == null) {
                continue;
            }
            for (GateNodeMeta other : gates.values()) {
                if (other.gateId() == excludedGateId || other.mode() != GateMode.SUBNET_UPLINK) {
                    continue;
                }
                ManagedNetwork otherTarget = getNetworkAt(other.pos().relative(other.facing()));
                if (otherTarget != null && otherTarget.getNetworkId() == subNetId) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean wouldCreateRouterCycle(long mainNetId, long targetSubNetId) {
        this.routerCycleGuard.reset();
        if (!this.routerCycleGuard.tryEnter(mainNetId)) {
            return true;
        }
        return dfsCycleCheck(targetSubNetId);
    }

    private boolean dfsCycleCheck(long currentNetId) {
        if (!this.routerCycleGuard.tryEnter(currentNetId)) {
            return true;
        }
        ManagedNetwork current = this.networksById.get(currentNetId);
        if (current != null) {
            NetworkState st = current.getState();
            for (int i = 0; i < st.getRouterLinkCount(); i++) {
                RouterLink link = st.getRouterLinkAt(i);
                if (dfsCycleCheck(link.getSubNetworkId())) {
                    this.routerCycleGuard.leave();
                    return true;
                }
            }
        }
        this.routerCycleGuard.leave();
        return false;
    }

    private static long saturatingAdd(long a, long b) {
        long sum = a + b;
        return (sum < 0L) ? Long.MAX_VALUE : sum;
    }
}
