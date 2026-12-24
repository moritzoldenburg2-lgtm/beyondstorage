package de.mts.beyondstorage.neoforge.runtime;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Manages logical network graph membership, deterministic multi-network merging, BFS splitting
 * on node removal, symmetric {@code cooling_tower} back-face blockade, and atomic anchor failover.
 *
 * <p>All methods are intentionally non-synchronized on the assumption that callers hold the
 * runtime's exclusive barrier (or execute in single-threaded unit tests).
 */
public final class NetworkTopologyService {
    @FunctionalInterface
    public interface RackBindingCallback {
        void onRackBindingChanged(NodePos pos, long rackId, long networkId, boolean anchorHost);
    }

    private final Map<Long, ManagedNetwork> networksById = new LinkedHashMap<>();
    private final Map<NodePos, Long> posToNetworkId = new LinkedHashMap<>();
    private final Map<NodePos, Long> rackPosToRackId = new LinkedHashMap<>();
    private final Map<Long, NodePos> rackIdToPos = new LinkedHashMap<>();
    private final Map<Long, StoragePartition> globalPartitions = new LinkedHashMap<>();

    private long nextNetworkId = 1L;
    private long nextRackId = 1L;
    private long nextPartitionId = 1L;
    private long nextModuleId = 1L;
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

    public void restoreIdGenerators(long nextNetworkId, long nextRackId, long nextPartitionId, long nextModuleId) {
        this.nextNetworkId = Math.max(1L, nextNetworkId);
        this.nextRackId = Math.max(1L, nextRackId);
        this.nextPartitionId = Math.max(1L, nextPartitionId);
        this.nextModuleId = Math.max(1L, nextModuleId);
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

    public void clear() {
        this.networksById.clear();
        this.posToNetworkId.clear();
        this.rackPosToRackId.clear();
        this.rackIdToPos.clear();
        this.globalPartitions.clear();
        this.nextNetworkId = 1L;
        this.nextRackId = 1L;
        this.nextPartitionId = 1L;
        this.nextModuleId = 1L;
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

    public ManagedNetwork restoreNetwork(BeyondStorageSavedData.NetworkRecord rec) {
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
        state.setRackLinkPorts(Math.max(0, state.getRackCount() - 1));
        state.forceRefreshTopology();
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
     * Handles placing a {@code server_rack} or {@code network_cable} (or future network node) at {@code pos}.
     * Merges deterministically into the smallest {@code networkId} when bridging 2+ networks.
     */
    public ManagedNetwork onNodePlaced(
            NodePos pos,
            boolean isRack,
            @Nullable RackState initialRackState,
            TopologyGraphAccess world
    ) {
        // Avoid duplicating an already registered node at this position.
        ManagedNetwork existing = getNetworkAt(pos);
        if (existing != null) {
            if (isRack && initialRackState != null && !this.rackPosToRackId.containsKey(pos)) {
                attachRackToNetwork(existing, pos, initialRackState);
                recomputeLinkPortsAndNotify(existing);
            }
            return existing;
        }

        // Discover adjacent distinct network IDs honoring cooling_tower blockade.
        TreeSet<Long> neighborNetIds = new TreeSet<>();
        for (Direction dir : Direction.values()) {
            NodePos neighbor = pos.relative(dir);
            if (world.canConnect(pos, dir, neighbor)) {
                Long nId = this.posToNetworkId.get(neighbor);
                if (nId != null && this.networksById.containsKey(nId)) {
                    neighborNetIds.add(nId);
                }
            }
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

        target.getMemberNodes().add(pos);
        this.posToNetworkId.put(pos, target.getNetworkId());

        if (isRack) {
            RackState rack = (initialRackState != null) ? initialRackState : new RackState(allocateRackId());
            attachRackToNetwork(target, pos, rack);
        }

        recomputeLinkPortsAndNotify(target);
        return target;
    }

    /**
     * Explicit idempotent rack removal entry point (safe to invoke from both
     * {@code BlockEntity#preRemoveSideEffects} and {@code BlockBehaviour#affectNeighborsAfterRemoval}).
     */
    public void onRackRemoved(NodePos pos, TopologyGraphAccess world) {
        onNodeRemoved(pos, world);
    }

    /**
     * Checks whether the given {@code partitionId} is currently referenced by any module in any
     * active rack across all networks (used to prevent Creative hotbar duplication from sharing
     * the same live partition ID).
     */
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
     * Handles removing a network node at {@code pos}. Performs partition unmount without deleting
     * offloaded {@link StoragePartition} data, atomic anchor failover, and BFS split detection.
     */
    public void onNodeRemoved(NodePos pos, TopologyGraphAccess world) {
        Long netId = this.posToNetworkId.remove(pos);
        if (netId == null) {
            return;
        }
        ManagedNetwork net = this.networksById.get(netId);
        if (net == null) {
            return;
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

        if (net.getMemberNodes().isEmpty()) {
            this.networksById.remove(netId);
            return;
        }

        splitIfDisconnected(net, world);
    }

    /**
     * Attaches or detaches a {@code cooling_tower} at the back face of {@code rackPos}.
     * Attaching triggers a split check; detaching checks for a merge with the back neighbor.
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

        // Transfer racks and mounted partitions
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

        // Transfer all nodes
        for (NodePos nodePos : absorbed.getMemberNodes()) {
            target.getMemberNodes().add(nodePos);
            this.posToNetworkId.put(nodePos, target.getNetworkId());
        }

        // Merge research progress conservatively (union of unlocked kernels and Tier-2 recipes)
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

        // Determine which component retains the original networkId: anchor rack's component, or lexicographically smallest.
        long anchorId = net.getState().getAnchorRackId();
        NodePos anchorPos = (anchorId != 0L) ? this.rackIdToPos.get(anchorId) : null;
        int keeperIndex = 0;
        if (anchorPos != null) {
            for (int i = 0; i < components.size(); i++) {
                if (components.get(i).contains(anchorPos)) {
                    keeperIndex = i;
                    break;
                }
            }
        } else {
            NodePos bestMin = null;
            for (int i = 0; i < components.size(); i++) {
                NodePos min = Collections.min(components.get(i));
                if (bestMin == null || min.compareTo(bestMin) < 0) {
                    bestMin = min;
                    keeperIndex = i;
                }
            }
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
            long newNetId = this.nextNetworkId++;
            NetworkState newState = new NetworkState(newNetId, new StoragePool());
            newState.setDielectricCoolantKey(this.dielectricCoolantKey);
            ManagedNetwork splitNet = new ManagedNetwork(newState);

            for (NodePos nodePos : comp) {
                net.getMemberNodes().remove(nodePos);
                splitNet.getMemberNodes().add(nodePos);
                this.posToNetworkId.put(nodePos, newNetId);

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

    public void recomputeLinkPortsAndNotify(ManagedNetwork net) {
        NetworkState state = net.getState();
        state.setRackLinkPorts(Math.max(0, state.getRackCount() - 1));
        state.forceRefreshTopology();
        net.refreshCachedPowerHints();

        if (this.bindingCallback != null) {
            long anchorId = state.getAnchorRackId();
            long netId = net.getNetworkId();
            for (NodePos rPos : net.getMemberRacks()) {
                Long rId = this.rackPosToRackId.get(rPos);
                if (rId != null) {
                    this.bindingCallback.onRackBindingChanged(rPos, rId, netId, rId == anchorId);
                }
            }
        }
    }

    private static long saturatingAdd(long a, long b) {
        long sum = a + b;
        return (sum < 0L) ? Long.MAX_VALUE : sum;
    }
}
