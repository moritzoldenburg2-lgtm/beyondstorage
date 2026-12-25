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

    public record GateNodeMeta(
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
            this(gateId, pos, mode, priority, filterIds, feBridgeEnabled, maxFeBridgePerTick, facing, (byte) 0);
        }

        public GateNodeMeta {
            filterIds = List.copyOf(filterIds);
            priority = GateFilterMatcher.clampPriority(priority);
            mode = GateMode.clamp(mode);
            maxFeBridgePerTick = Math.max(0L, maxFeBridgePerTick);
            facing = (facing == null) ? Direction.NORTH : facing;
            filterMode = GateFilterMatcher.clampFilterMode(filterMode);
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
    private final RouterCycleGuard routerCycleGuard = new RouterCycleGuard();

    private long nextNetworkId = 1L;
    private long nextRackId = 1L;
    private long nextPartitionId = 1L;
    private long nextModuleId = 1L;
    private long nextGateId = 1L;
    private long nextExtractorId = 1L;
    private long dielectricCoolantKey = ResourceKey.EMPTY;

    @Nullable
    private RackBindingCallback bindingCallback;

    public void setRackBindingCallback(@Nullable RackBindingCallback callback) {
        this.bindingCallback = callback;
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
        ManagedNetwork net = getNetworkAt(rackPos);
        Long rackId = this.rackPosToRackId.get(rackPos);
        if (net == null || rackId == null) {
            return;
        }
        RackState rack = net.getState().getRack(rackId);
        if (rack == null) {
            return;
        }
        rack.setHasCoolingTower(attached);
        rack.setCoolantModeRequested(attached);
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
        for (int u = 0; u < CoreConstants.RACK_UNITS; u++) {
            RackModuleSpec spec = rack.getModuleAtBaseU(u);
            if (spec == null) {
                continue;
            }
            for (long partId : spec.getPartitionIds()) {
                StoragePartition partition = this.globalPartitions.get(partId);
                if (partition != null) {
                    pool.mount(partition);
                }
            }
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

    public void recomputeLinkPortsAndNotify(ManagedNetwork net) {
        NetworkState state = net.getState();
        long netId = net.getNetworkId();

        // Sync extractors, gates, and access points strictly from memberNodes.
        int gateCount = 0;
        int apCount = 0;
        int apFeTotal = 0;
        int terminalCount = 0;

        for (NodePos nodePos : net.getMemberNodes()) {
            if (this.terminalsByPos.contains(nodePos)) {
                terminalCount++;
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
            if (ext != null && state.getExtractor(ext.getNodeId()) == null) {
                state.addExtractor(ext);
            }
            AccessPointRegistry.AccessPointEntry ap = this.accessPointRegistry.getAt(nodePos);
            if (ap != null) {
                this.accessPointRegistry.updateNetworkId(nodePos, netId);
                apCount++;
                long sum = (long) apFeTotal + (long) ap.fePerTick();
                apFeTotal = (sum > Integer.MAX_VALUE) ? Integer.MAX_VALUE : (int) sum;
            }
        }

        state.setRackLinkPorts(Math.max(0, state.getRackCount() - 1));
        state.setGateCount(gateCount);
        state.setTerminalCount(terminalCount);
        state.setAccessPointCount(apCount);
        state.setExternalAccessPointFePerTick(apFeTotal);
        state.forceRefreshTopology();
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
            mainNet.getState().removeRouterLink(gate.gateId());
            return null;
        }
        NodePos targetPos = gate.pos().relative(gate.facing());
        ManagedNetwork subNet = getNetworkAt(targetPos);
        if (subNet == null
                || subNet.getNetworkId() == mainNet.getNetworkId()
                || !networkHasRouter(subNet)) {
            mainNet.getState().removeRouterLink(gate.gateId());
            return null;
        }
        if (wouldCreateRouterCycle(mainNet.getNetworkId(), subNet.getNetworkId())) {
            mainNet.getState().removeRouterLink(gate.gateId());
            return null;
        }
        RouterLink existing = mainNet.getState().getRouterLink(gate.gateId());
        if (existing == null || existing.getSubNetworkId() != subNet.getNetworkId()) {
            mainNet.getState().removeRouterLink(gate.gateId());
            existing = new RouterLink(gate.gateId(), mainNet.getNetworkId(), subNet.getNetworkId());
            mainNet.getState().addRouterLink(existing);
        }
        existing.setFeBridgeEnabled(gate.feBridgeEnabled());
        existing.setMaxFeBridgePerTick(gate.maxFeBridgePerTick());
        return existing;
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
