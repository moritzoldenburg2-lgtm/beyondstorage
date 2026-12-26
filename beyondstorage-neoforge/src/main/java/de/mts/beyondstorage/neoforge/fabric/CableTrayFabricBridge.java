package de.mts.beyondstorage.neoforge.fabric;

import de.mts.beyondstorage.core.cabling.CableBundleNode;
import de.mts.beyondstorage.core.cabling.TrayStrand;
import de.mts.beyondstorage.core.fabric.AggregatedLinkEdge;
import de.mts.beyondstorage.neoforge.cabling.CableTrayBlockEntity;
import de.mts.beyondstorage.neoforge.cabling.CableTypeRegistry;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Strictly event-driven bridge pushing physical cable-tray strand LAG edges into
 * {@link FabricTopologyManager}. Performs zero per-tick world scans.
 *
 * <p>Maintains a lightweight reverse index mapping every tray traversed by a canonical run back
 * to the owning canonical {@link SourceKey} so breaking or mutating a middle/far tray in a
 * multi-block run immediately unregisters and refreshes the owning LAG edge with zero leaks.</p>
 */
public final class CableTrayFabricBridge {
    private static final int MAX_TRACE_HOPS = 256;
    private static final int DIRECTION_COUNT = TrayStrand.DIRECTION_COUNT;

    public record SourceKey(String dimension, long packedTrayPos) {
    }

    private record EndpointPair(int nodeA, int nodeB) {
    }

    private static final Map<SourceKey, Set<SourceKey>> OWNER_TO_TRAYS = new HashMap<>();
    private static final Map<SourceKey, Set<SourceKey>> TRAY_TO_OWNERS = new HashMap<>();
    private static final Map<SourceKey, Integer> NON_RACK_ENDPOINT_NODE_IDS = new HashMap<>();
    private static int nextNonRackEndpointNodeId = 1_000_000;

    private CableTrayFabricBridge() {
    }

    /**
     * Event handler registered on {@link CableTrayBlockEntity#setOnTopologyChangedListener}.
     * Refreshes compressed {@link AggregatedLinkEdge} entries owned by the tray at {@code pos}
     * and any canonical owner trays whose runs traverse {@code pos}, then marks the runtime
     * {@link FabricTopologyManager} dirty.
     */
    public static void onTrayTopologyChanged(Level level, BlockPos pos) {
        if (level.isClientSide()) {
            return;
        }
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return;
        }
        String dimKey = level.dimension().identifier().toString();
        long packedOrigin = CableTrayBlockEntity.packPos(pos);
        SourceKey changedKey = new SourceKey(dimKey, packedOrigin);
        FabricTopologyManager fabric = runtime.getFabricTopologyManager();
        RackColumnManager rackColumns = runtime.getRackColumnManager();

        // Collect every canonical owner run that previously traversed this tray so middle/far
        // removals immediately clean up or refresh their owning SourceKey.
        Set<SourceKey> ownersToRefresh;
        synchronized (CableTrayFabricBridge.class) {
            Set<SourceKey> affected = TRAY_TO_OWNERS.get(changedKey);
            ownersToRefresh = new HashSet<>((affected != null ? affected.size() : 0) + 1);
            ownersToRefresh.add(changedKey);
            if (affected != null) {
                ownersToRefresh.addAll(affected);
            }
        }

        for (SourceKey ownerKey : ownersToRefresh) {
            BlockPos ownerPos = CableTrayBlockEntity.unpackPos(ownerKey.packedTrayPos());
            refreshOwner(level, dimKey, ownerKey, ownerPos, fabric, rackColumns);
        }
        runtime.markFabricDirty();
    }

    private static void refreshOwner(
            Level level,
            String dimKey,
            SourceKey ownerKey,
            BlockPos ownerPos,
            FabricTopologyManager fabric,
            RackColumnManager rackColumns
    ) {
        if (!level.isLoaded(ownerPos) || !(level.getBlockEntity(ownerPos) instanceof CableTrayBlockEntity ownerTray)) {
            removeOwnerIndex(ownerKey);
            fabric.unregisterPhysicalLagEdges(ownerKey);
            return;
        }
        CanonicalCollection collected = collectCanonicalEdgesFromTray(level, dimKey, ownerPos, ownerKey.packedTrayPos(), ownerTray, rackColumns);
        replaceOwnerIndex(ownerKey, collected.traversedTrays());
        fabric.registerPhysicalLagEdges(ownerKey, collected.edges());
    }

    private static synchronized void replaceOwnerIndex(SourceKey ownerKey, Set<SourceKey> traversedTrays) {
        removeOwnerIndexLocked(ownerKey);
        if (traversedTrays.isEmpty()) {
            return;
        }
        Set<SourceKey> copy = new HashSet<>(traversedTrays);
        OWNER_TO_TRAYS.put(ownerKey, copy);
        for (SourceKey trayKey : copy) {
            TRAY_TO_OWNERS.computeIfAbsent(trayKey, ignored -> new HashSet<>()).add(ownerKey);
        }
    }

    private static synchronized void removeOwnerIndex(SourceKey ownerKey) {
        removeOwnerIndexLocked(ownerKey);
    }

    private static void removeOwnerIndexLocked(SourceKey ownerKey) {
        Set<SourceKey> oldTrays = OWNER_TO_TRAYS.remove(ownerKey);
        if (oldTrays == null) {
            return;
        }
        for (SourceKey trayKey : oldTrays) {
            Set<SourceKey> owners = TRAY_TO_OWNERS.get(trayKey);
            if (owners != null) {
                owners.remove(ownerKey);
                if (owners.isEmpty()) {
                    TRAY_TO_OWNERS.remove(trayKey);
                }
            }
        }
    }

    /**
     * Clears reverse indices and deterministic endpoint node-ID mappings on server shutdown.
     */
    public static synchronized void reset() {
        OWNER_TO_TRAYS.clear();
        TRAY_TO_OWNERS.clear();
        NON_RACK_ENDPOINT_NODE_IDS.clear();
        nextNonRackEndpointNodeId = 1_000_000;
    }

    private record CanonicalCollection(List<AggregatedLinkEdge> edges, Set<SourceKey> traversedTrays) {
    }

    public static void onStandaloneCableChanged(Level level, BlockPos pos) {
        if (level.isClientSide()) {
            return;
        }
        // Refresh any adjacent cable trays whose runs may dock into this standalone cable.
        for (Direction dir : Direction.values()) {
            BlockPos nbPos = pos.relative(dir);
            if (level.isLoaded(nbPos) && level.getBlockEntity(nbPos) instanceof CableTrayBlockEntity) {
                onTrayTopologyChanged(level, nbPos);
            }
        }
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime != null) {
            runtime.markFabricDirty();
        }
    }

    private record EndpointResolution(BlockPos pos, long effectiveCapacityMbps) {
    }

    private static @Nullable EndpointResolution resolveEndpointThroughStandalone(
            Level level,
            BlockPos firstStepPos,
            Direction cameFromDir,
            long initialCapacityMbps
    ) {
        if (!level.isLoaded(firstStepPos)) {
            return new EndpointResolution(firstStepPos, initialCapacityMbps);
        }
        if (!(level.getBlockEntity(firstStepPos) instanceof de.mts.beyondstorage.neoforge.cabling.StandaloneCableBlockEntity)) {
            return new EndpointResolution(firstStepPos, initialCapacityMbps);
        }
        BlockPos curPos = firstStepPos;
        Direction prevDir = cameFromDir;
        long minMbps = initialCapacityMbps;
        Set<BlockPos> seen = new HashSet<>();
        for (int hop = 0; hop < MAX_TRACE_HOPS; hop++) {
            if (!seen.add(curPos) || !level.isLoaded(curPos)) {
                return null;
            }
            if (!(level.getBlockEntity(curPos) instanceof de.mts.beyondstorage.neoforge.cabling.StandaloneCableBlockEntity sc)) {
                return new EndpointResolution(curPos, minMbps);
            }
            de.mts.beyondstorage.core.cabling.CableSpec spec = sc.getSpec();
            if (spec == null || !spec.domain().isData()) {
                return null;
            }
            minMbps = Math.min(minMbps, spec.capacityMbps());
            BlockPos nextPos = null;
            Direction nextPrev = null;
            for (Direction dir : Direction.values()) {
                if (dir == prevDir || sc.isSideDisconnected(dir)) {
                    continue;
                }
                BlockPos cand = curPos.relative(dir);
                if (!level.isLoaded(cand)) {
                    continue;
                }
                if (level.getBlockEntity(cand) instanceof de.mts.beyondstorage.neoforge.cabling.StandaloneCableBlockEntity other
                        && other.isDataCable() && !other.isSideDisconnected(dir.getOpposite())) {
                    nextPos = cand;
                    nextPrev = dir.getOpposite();
                    break;
                }
                if (level.getBlockState(cand).getBlock() instanceof de.mts.beyondstorage.neoforge.block.ServerRackBlock
                        || level.getBlockState(cand).is(de.mts.beyondstorage.neoforge.registry.ModTags.Blocks.NETWORK_NODES)) {
                    return new EndpointResolution(cand, minMbps);
                }
            }
            if (nextPos == null) {
                return null;
            }
            curPos = nextPos;
            prevDir = nextPrev;
        }
        return null;
    }

    private static CanonicalCollection collectCanonicalEdgesFromTray(
            Level level,
            String dimKey,
            BlockPos originPos,
            long packedOrigin,
            CableTrayBlockEntity originTray,
            RackColumnManager rackColumns
    ) {
        CableBundleNode originBundle = originTray.getBundleNode();
        Map<EndpointPair, AggregatedLinkEdge> lagByPair = null;
        Set<SourceKey> traversed = null;

        for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
            TrayStrand strand = originBundle.getStrand(slot);
            if (strand.isEmpty()) {
                continue;
            }
            long capacityMbps = CableTypeRegistry.getCapacityMbps(strand.getCablePaletteId());
            if (capacityMbps <= 0L) {
                continue;
            }
            for (int dir = 0; dir < DIRECTION_COUNT; dir++) {
                if (!strand.isExternalExit(dir)) {
                    continue;
                }
                List<SourceKey> runTrays = new ArrayList<>();
                TraceEnd farEnd = traceToOppositeExternalExit(level, dimKey, originPos, packedOrigin, slot, dir, runTrays);
                if (farEnd == null) {
                    continue;
                }
                // Emit each physical run once from its canonically smaller tray coordinate.
                if (farEnd.packedTrayPos < packedOrigin
                        || (farEnd.packedTrayPos == packedOrigin && farEnd.slot < slot)) {
                    continue;
                }
                if (traversed == null) {
                    traversed = new HashSet<>();
                }
                traversed.addAll(runTrays);

                Direction startDir = Direction.from3DDataValue(dir);
                Direction endDir = Direction.from3DDataValue(farEnd.externalDir);
                EndpointResolution startRes = resolveEndpointThroughStandalone(
                        level, originPos.relative(startDir), startDir.getOpposite(), capacityMbps);
                EndpointResolution endRes = resolveEndpointThroughStandalone(
                        level, farEnd.trayPos.relative(endDir), endDir.getOpposite(), capacityMbps);
                if (startRes == null || endRes == null) {
                    continue;
                }
                long packedStart = CableTrayBlockEntity.packPos(startRes.pos());
                long packedEnd = CableTrayBlockEntity.packPos(endRes.pos());
                if (packedStart == packedEnd) {
                    continue;
                }
                int nodeA = resolveEndpointNodeId(dimKey, packedStart, rackColumns);
                int nodeB = resolveEndpointNodeId(dimKey, packedEnd, rackColumns);
                if (nodeA == nodeB) {
                    continue;
                }
                long effectiveMbps = Math.min(startRes.effectiveCapacityMbps(), endRes.effectiveCapacityMbps());
                EndpointPair pair = nodeA < nodeB ? new EndpointPair(nodeA, nodeB) : new EndpointPair(nodeB, nodeA);
                if (lagByPair == null) {
                    lagByPair = new LinkedHashMap<>();
                }
                AggregatedLinkEdge edge = lagByPair.computeIfAbsent(
                        pair,
                        p -> new AggregatedLinkEdge(p.nodeA(), p.nodeB())
                );
                // Enforces AggregatedLinkEdge.MAX_LAG_MEMBERS (8) automatically.
                edge.addMember(effectiveMbps);
            }
        }

        List<AggregatedLinkEdge> edges = (lagByPair == null || lagByPair.isEmpty())
                ? List.of()
                : new ArrayList<>(lagByPair.values());
        Set<SourceKey> trays = (traversed == null) ? Set.of() : traversed;
        return new CanonicalCollection(edges, trays);
    }

    private record TraceEnd(BlockPos trayPos, long packedTrayPos, int slot, int externalDir) {
    }

    private static @Nullable TraceEnd traceToOppositeExternalExit(
            Level level,
            String dimKey,
            BlockPos startPos,
            long startPacked,
            int startSlot,
            int startExternalDir,
            List<SourceKey> outRunTrays
    ) {
        BlockPos curPos = startPos;
        long curPacked = startPacked;
        int curSlot = startSlot;
        int cameFromDir = startExternalDir;

        for (int hop = 0; hop < MAX_TRACE_HOPS; hop++) {
            if (!level.isLoaded(curPos) || !(level.getBlockEntity(curPos) instanceof CableTrayBlockEntity curTray)) {
                return null;
            }
            outRunTrays.add(new SourceKey(dimKey, curPacked));
            TrayStrand strand = curTray.getStrand(curSlot);
            if (strand.isEmpty()) {
                return null;
            }
            int nextDir = -1;
            byte nextSlot = TrayStrand.NO_LINK;
            for (int d = 0; d < DIRECTION_COUNT; d++) {
                if (d == cameFromDir || !strand.isLinked(d)) {
                    continue;
                }
                nextDir = d;
                nextSlot = strand.getNeighborSlot(d);
                break;
            }
            if (nextDir < 0) {
                return null;
            }
            if (nextSlot == TrayStrand.EXTERNAL_EXIT) {
                return new TraceEnd(curPos, curPacked, curSlot, nextDir);
            }
            Direction step = Direction.from3DDataValue(nextDir);
            curPos = curPos.relative(step);
            curPacked = CableTrayBlockEntity.packPos(curPos);
            curSlot = nextSlot;
            cameFromDir = step.getOpposite().get3DDataValue();
        }
        return null;
    }

    private static int resolveEndpointNodeId(String dimKey, long packedEndpointPos, RackColumnManager rackColumns) {
        int rackNodeId = rackColumns.resolvePrimaryNodeIdForRack(dimKey, packedEndpointPos);
        if (rackNodeId > 0) {
            return rackNodeId;
        }
        SourceKey endpointKey = new SourceKey(dimKey, packedEndpointPos);
        synchronized (CableTrayFabricBridge.class) {
            Integer existing = NON_RACK_ENDPOINT_NODE_IDS.get(endpointKey);
            if (existing != null) {
                return existing;
            }
            int id = nextNonRackEndpointNodeId++;
            NON_RACK_ENDPOINT_NODE_IDS.put(endpointKey, id);
            return id;
        }
    }
}
