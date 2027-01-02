package de.mts.beyondstorage.neoforge.controlplane;

import de.mts.beyondstorage.core.cabling.CableBundleNode;
import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.core.cabling.TrayStrand;
import de.mts.beyondstorage.core.controlplane.ControlPlaneDevice;
import de.mts.beyondstorage.core.controlplane.DeviceRole;
import de.mts.beyondstorage.core.controlplane.PortMediaKind;
import de.mts.beyondstorage.core.controlplane.PortNegotiator;
import de.mts.beyondstorage.neoforge.cabling.CableConductorGraphAccess;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import de.mts.beyondstorage.neoforge.runtime.TopologyGraphAccess;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Event-driven, FML-free Layer 1 physical path tracer verifying DATA cable continuity between
 * two {@link NodePos} endpoints across:
 * <ul>
 *     <li>Same rack column (intra-rack patch lead {@code rack_patch_copper} or {@code rack_patch_optical}, hash {@code 0L})</li>
 *     <li>Lane-isolated {@code cable_tray} DATA strands (power strands NEVER bridge data)</li>
 *     <li>Freestanding DATA {@code standalone_cable} runs</li>
 *     <li>Legacy {@code network_cable} runs (and direct adjacent {@code canConnect} links when not rack-to-rack)</li>
 * </ul>
 *
 * <p>Uses a widest-path (highest bottleneck Mbps, then fewest hops) search bounded by
 * {@link #MAX_VISITED_STATES} so parallel redundant runs select the highest-bandwidth valid path.</p>
 */
public final class L1PhysicalPathTracer {
    public static final String CABLE_RACK_PATCH_COPPER = PortNegotiator.CABLE_RACK_PATCH_COPPER;
    public static final long RACK_PATCH_COPPER_MAX_MBPS = PortNegotiator.RACK_PATCH_COPPER_MAX_MBPS;
    public static final String CABLE_RACK_PATCH_OPTICAL = PortNegotiator.CABLE_RACK_PATCH_OPTICAL;
    public static final long RACK_PATCH_OPTICAL_MAX_MBPS = PortNegotiator.RACK_PATCH_OPTICAL_MAX_MBPS;
    public static final String CABLE_NETWORK_CABLE = "network_cable";
    public static final long NETWORK_CABLE_MAX_MBPS = CablePalette.CAT_6A_10G.capacityMbps();

    public static final int SLOT_STANDALONE = -1;
    public static final int SLOT_NETWORK_CABLE = -2;
    private static final int SLOT_ENDPOINT = -3;
    private static final int MAX_VISITED_STATES = 4096;
    private static final Direction[] DIRS = Direction.values();

    /**
     * Identifies one physical conductor segment traversed by a Layer 1 link:
     * a {@code cable_tray} lane ({@code 0..7} with {@code spanDir = -1}), a canonical undirected
     * conductor-to-conductor span for {@link #SLOT_STANDALONE} or {@link #SLOT_NETWORK_CABLE}
     * ({@code spanDir = dirFromMinToMax.get3DDataValue()}), or a single-block conductor
     * ({@code spanDir = -1}).
     */
    public record ConductorSegment(NodePos pos, int slot, int spanDir) {
        public ConductorSegment(NodePos pos, int slot) {
            this(pos, slot, -1);
        }
    }

    /**
     * Result of tracing a physical Layer 1 DATA path between two endpoints.
     */
    public record PathResult(
            boolean connected,
            String cableSpecId,
            long maxMbps,
            long physicalPathHash,
            List<NodePos> hops,
            List<ConductorSegment> segments
    ) {
        public static final PathResult DISCONNECTED = new PathResult(false, "", 0L, 0L, List.of(), List.of());

        public PathResult(
                boolean connected,
                String cableSpecId,
                long maxMbps,
                long physicalPathHash,
                List<NodePos> hops
        ) {
            this(connected, cableSpecId, maxMbps, physicalPathHash, hops, List.of());
        }

        public PathResult {
            cableSpecId = (cableSpecId == null) ? "" : cableSpecId;
            if (maxMbps < 0L) {
                throw new IllegalArgumentException("maxMbps must be >= 0: " + maxMbps);
            }
            hops = (hops == null || hops.isEmpty()) ? List.of() : List.copyOf(hops);
            segments = (segments == null || segments.isEmpty()) ? List.of() : List.copyOf(segments);
        }
    }

    private record StateKey(NodePos pos, int slot) {
    }

    private record QueueEntry(
            StateKey key,
            long bottleneckMbps,
            String bottleneckSpecId,
            int hopCount,
            @Nullable QueueEntry parent
    ) {
    }

    private static final Comparator<QueueEntry> WIDEST_SHORTEST_ORDER = (a, b) -> {
        int bwCmp = Long.compare(b.bottleneckMbps, a.bottleneckMbps);
        if (bwCmp != 0) {
            return bwCmp;
        }
        return Integer.compare(a.hopCount, b.hopCount);
    };

    private L1PhysicalPathTracer() {
    }

    /**
     * Returns the canonical synthetic Layer 1 copper patch path for two devices inside the same rack column.
     */
    public static PathResult sameRackColumnPath(NodePos start, NodePos end) {
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(end, "end");
        List<NodePos> hops = start.equals(end) ? List.of(start) : List.of(start, end);
        return new PathResult(true, CABLE_RACK_PATCH_COPPER, RACK_PATCH_COPPER_MAX_MBPS, 0L, hops, List.of());
    }

    /**
     * Returns the canonical synthetic Layer 1 intra-rack patch path matching the port media kind.
     */
    public static PathResult sameRackLocationPath(
            @Nullable NodePos start,
            @Nullable NodePos end,
            PortMediaKind media
    ) {
        List<NodePos> hops;
        if (start == null || end == null) {
            hops = List.of();
        } else {
            hops = start.equals(end) ? List.of(start) : List.of(start, end);
        }
        boolean optical = media == PortMediaKind.SFP_OPTICAL_OR_DAC || media == PortMediaKind.QSFP_HIGH_SPEED;
        String specId = optical ? CABLE_RACK_PATCH_OPTICAL : CABLE_RACK_PATCH_COPPER;
        long maxMbps = optical ? RACK_PATCH_OPTICAL_MAX_MBPS : RACK_PATCH_COPPER_MAX_MBPS;
        return new PathResult(true, specId, maxMbps, 0L, hops, List.of());
    }

    /**
     * Returns {@code true} only when two devices reside in the same rack or rack column.
     * Two separate racks at different {@code (X, Z)} coordinates are never considered the same rack location.
     */
    public static boolean areSameRackOrColumn(
            @Nullable ControlPlaneDevice a,
            @Nullable NodePos posA,
            @Nullable ControlPlaneDevice b,
            @Nullable NodePos posB
    ) {
        if (a == null || b == null) {
            return false;
        }
        if (a.rackColumnIndex() >= 0 && a.rackColumnIndex() == b.rackColumnIndex()) {
            return true;
        }
        if (a.rackId() > 0L && a.rackId() == b.rackId()) {
            return true;
        }
        return posA != null && posB != null
                && posA.dimension().equals(posB.dimension())
                && posA.x() == posB.x()
                && posA.z() == posB.z()
                && a.role() != DeviceRole.ACCESS_POINT
                && b.role() != DeviceRole.ACCESS_POINT
                && a.role() != DeviceRole.TERMINAL
                && b.role() != DeviceRole.TERMINAL
                && Math.abs(posA.y() - posB.y()) <= 3;
    }

    /**
     * Traces a physical DATA path between {@code start} and {@code end}. When
     * {@code isNetworkCable} is {@code null}, non-rack {@code #beyondstorage:network_nodes} blocks
     * are allowed to act as {@code network_cable} transit hops.
     */
    public static PathResult traceDataPath(
            NodePos start,
            NodePos end,
            boolean sameRackColumn,
            TopologyGraphAccess topo,
            CableConductorGraphAccess conductors
    ) {
        return traceDataPath(start, end, sameRackColumn, topo, conductors, null);
    }

    /**
     * Convenience overload deriving {@code sameRackColumn} from non-negative matching column indices.
     */
    public static PathResult traceDataPath(
            NodePos start,
            NodePos end,
            int startRackColumnIndex,
            int endRackColumnIndex,
            TopologyGraphAccess topo,
            CableConductorGraphAccess conductors,
            @Nullable Predicate<NodePos> isNetworkCable
    ) {
        boolean sameColumn = startRackColumnIndex >= 0 && startRackColumnIndex == endRackColumnIndex;
        return traceDataPath(start, end, sameColumn, topo, conductors, isNetworkCable);
    }

    /**
     * Traces a physical DATA path between {@code start} and {@code end} across same-rack patch,
     * lane-isolated {@code cable_tray} data strands, freestanding data {@code standalone_cable}
     * runs, and {@code network_cable} runs.
     */
    public static PathResult traceDataPath(
            NodePos start,
            NodePos end,
            boolean sameRackColumn,
            TopologyGraphAccess topo,
            CableConductorGraphAccess conductors,
            @Nullable Predicate<NodePos> isNetworkCable
    ) {
        return traceAvailableDataPath(start, end, sameRackColumn, null, Set.of(), topo, conductors, isNetworkCable);
    }

    /**
     * Collects the contiguous vertical rack column segment positions (up to 4 blocks / 64U,
     * ordered bottom-to-top) containing {@code endpoint}. Returns {@code Set.of()} when
     * {@code endpoint == null}, or {@code Set.of(endpoint)} when {@code topo == null} or the
     * endpoint is not a {@code server_rack}.
     */
    public static Set<NodePos> collectRackColumnSegments(
            @Nullable NodePos endpoint,
            @Nullable TopologyGraphAccess topo
    ) {
        if (endpoint == null) {
            return Set.of();
        }
        if (topo == null || !topo.isServerRack(endpoint)) {
            return Set.of(endpoint);
        }
        Direction expectedFacing = topo.getRackFacing(endpoint);
        NodePos bottom = endpoint;
        int downSteps = 0;
        while (downSteps < 3) {
            NodePos probe = bottom.relative(Direction.DOWN);
            if (!isSameColumnRackSegment(probe, expectedFacing, topo)) {
                break;
            }
            bottom = probe;
            downSteps++;
        }

        LinkedHashSet<NodePos> segments = new LinkedHashSet<>();
        NodePos cursor = bottom;
        while (segments.size() < 4 && isSameColumnRackSegment(cursor, expectedFacing, topo)) {
            segments.add(cursor);
            cursor = cursor.relative(Direction.UP);
        }
        return segments;
    }

    private static boolean isSameColumnRackSegment(
            NodePos probe,
            @Nullable Direction expectedFacing,
            TopologyGraphAccess topo
    ) {
        if (!topo.isServerRack(probe)) {
            return false;
        }
        Direction probeFacing = topo.getRackFacing(probe);
        return expectedFacing == null || probeFacing == null || expectedFacing == probeFacing;
    }

    /**
     * Returns a canonical undirected conductor-to-conductor span segment ordered lexicographically
     * by {@code (dimension, x, y, z)} with {@code spanDir = dirFromMinToMax.get3DDataValue()}.
     * Falls back to {@code spanDir = -1} if {@code a} and {@code b} are not cardinal-adjacent.
     */
    public static ConductorSegment canonicalConductorSpan(NodePos a, NodePos b, int slot) {
        int cmp = compareNodePos(a, b);
        NodePos min = (cmp <= 0) ? a : b;
        NodePos max = (cmp <= 0) ? b : a;
        if (!min.equals(max)) {
            for (Direction dir : DIRS) {
                if (min.relative(dir).equals(max)) {
                    return new ConductorSegment(min, slot, dir.get3DDataValue());
                }
            }
        }
        return new ConductorSegment(min, slot, -1);
    }

    private static int compareNodePos(NodePos a, NodePos b) {
        int dimCmp = a.dimension().compareTo(b.dimension());
        if (dimCmp != 0) {
            return dimCmp;
        }
        int xCmp = Integer.compare(a.x(), b.x());
        if (xCmp != 0) {
            return xCmp;
        }
        int yCmp = Integer.compare(a.y(), b.y());
        if (yCmp != 0) {
            return yCmp;
        }
        return Integer.compare(a.z(), b.z());
    }

    /**
     * Traces an available physical DATA path honoring optional media compatibility filtering
     * and skipping any {@link ConductorSegment} already reserved by another cross-rack link.
     * Direct face-to-face adjacency between two {@code server_rack} blocks is forbidden when
     * {@code !sameRackLocation}. Stacked {@code server_rack} blocks in the same column share
     * their vertical column segments as valid entry/exit endpoints.
     */
    public static PathResult traceAvailableDataPath(
            NodePos start,
            NodePos end,
            boolean sameRackLocation,
            @Nullable PortMediaKind requiredMedia,
            @Nullable Set<ConductorSegment> reservedSegments,
            TopologyGraphAccess topo,
            CableConductorGraphAccess conductors,
            @Nullable Predicate<NodePos> isNetworkCable
    ) {
        if (start == null || end == null) {
            return PathResult.DISCONNECTED;
        }
        if (sameRackLocation) {
            return (requiredMedia != null)
                    ? sameRackLocationPath(start, end, requiredMedia)
                    : sameRackColumnPath(start, end);
        }
        if (!start.dimension().equals(end.dimension()) || start.equals(end)) {
            return PathResult.DISCONNECTED;
        }
        if (topo == null || conductors == null) {
            return PathResult.DISCONNECTED;
        }

        Set<NodePos> startEndpoints = collectRackColumnSegments(start, topo);
        Set<NodePos> endEndpoints = collectRackColumnSegments(end, topo);
        if (!Collections.disjoint(startEndpoints, endEndpoints)) {
            return (requiredMedia != null)
                    ? sameRackLocationPath(start, end, requiredMedia)
                    : sameRackColumnPath(start, end);
        }

        Set<ConductorSegment> reserved = (reservedSegments == null) ? Set.of() : reservedSegments;

        PriorityQueue<QueueEntry> queue = new PriorityQueue<>(WIDEST_SHORTEST_ORDER);
        Map<StateKey, Long> bestBandwidth = new HashMap<>();

        // Seed adjacent conductors and network_cable transit nodes from every segment in startEndpoints.
        for (NodePos sPos : startEndpoints) {
            QueueEntry startEntry = new QueueEntry(
                    new StateKey(sPos, SLOT_ENDPOINT),
                    Long.MAX_VALUE,
                    "",
                    0,
                    null
            );
            for (Direction dir : DIRS) {
                if (!isNodeFaceOpen(topo, sPos, dir)) {
                    continue;
                }
                NodePos next = sPos.relative(dir);
                Direction backDir = dir.getOpposite();
                int backIdx = backDir.get3DDataValue();

                // A: freestanding standalone data cable (from endpoint: only block single-block reserved)
                enqueueStandaloneIfData(sPos, false, next, backIdx, Long.MAX_VALUE, "", 1, startEntry,
                        requiredMedia, reserved, conductors, queue, bestBandwidth);

                // B: cable tray data strand with external exit facing sPos
                enqueueTrayExternalEntries(next, backIdx, Long.MAX_VALUE, "", 1, startEntry,
                        requiredMedia, reserved, conductors, queue, bestBandwidth);

                // C: legacy network_cable run (from endpoint: only block single-block reserved)
                if (!endEndpoints.contains(next)
                        && isCableAllowed(CABLE_NETWORK_CABLE, requiredMedia)
                        && !isReserved(reserved, next, SLOT_NETWORK_CABLE)
                        && isTransitNetworkCable(next, topo, isNetworkCable)
                        && isNodeFaceOpen(topo, next, backDir)) {
                    enqueueIfBetter(
                            new StateKey(next, SLOT_NETWORK_CABLE),
                            NETWORK_CABLE_MAX_MBPS,
                            CABLE_NETWORK_CABLE,
                            1,
                            startEntry,
                            queue,
                            bestBandwidth
                    );
                }
            }
        }

        int expanded = 0;
        while (!queue.isEmpty() && expanded < MAX_VISITED_STATES) {
            QueueEntry curr = queue.poll();
            Long best = bestBandwidth.get(curr.key);
            if (best != null && curr.bottleneckMbps < best) {
                continue;
            }
            expanded++;

            int slot = curr.key.slot;
            NodePos pos = curr.key.pos;

            if (slot == SLOT_ENDPOINT && endEndpoints.contains(pos)) {
                List<NodePos> hops = reconstructHops(curr);
                List<ConductorSegment> segments = reconstructSegments(curr);
                String specId = curr.bottleneckSpecId.isEmpty() ? CABLE_NETWORK_CABLE : curr.bottleneckSpecId;
                long mbps = (curr.bottleneckMbps == Long.MAX_VALUE) ? NETWORK_CABLE_MAX_MBPS : curr.bottleneckMbps;
                long hash = computePathHash(hops, specId);
                return new PathResult(true, specId, mbps, hash, hops, segments);
            }

            if (slot == SLOT_STANDALONE) {
                expandStandalone(curr, endEndpoints, requiredMedia, reserved, topo, conductors, isNetworkCable, queue, bestBandwidth);
            } else if (slot == SLOT_NETWORK_CABLE) {
                expandNetworkCable(curr, endEndpoints, requiredMedia, reserved, topo, conductors, isNetworkCable, queue, bestBandwidth);
            } else if (slot >= 0) {
                expandTrayLane(curr, slot, endEndpoints, requiredMedia, reserved, topo, conductors, isNetworkCable, queue, bestBandwidth);
            }
        }

        // Direct face-to-face adjacency is strictly a fallback when no real conductor path is found,
        // and only allowed when at least one endpoint is NOT a server_rack (e.g. Terminal, AP, or Gate).
        if (isCableAllowed(CABLE_NETWORK_CABLE, requiredMedia)) {
            for (NodePos sPos : startEndpoints) {
                for (NodePos ePos : endEndpoints) {
                    if (topo.isServerRack(sPos) && topo.isServerRack(ePos)) {
                        continue;
                    }
                    for (Direction dir : DIRS) {
                        if (sPos.relative(dir).equals(ePos) && topo.canConnect(sPos, dir, ePos)) {
                            List<NodePos> hops = List.of(sPos, ePos);
                            long hash = computePathHash(hops, CABLE_NETWORK_CABLE);
                            return new PathResult(true, CABLE_NETWORK_CABLE, NETWORK_CABLE_MAX_MBPS, hash, hops, List.of());
                        }
                    }
                }
            }
        }

        return PathResult.DISCONNECTED;
    }

    private static void expandStandalone(
            QueueEntry curr,
            Set<NodePos> endEndpoints,
            @Nullable PortMediaKind requiredMedia,
            Set<ConductorSegment> reserved,
            TopologyGraphAccess topo,
            CableConductorGraphAccess conductors,
            @Nullable Predicate<NodePos> isNetworkCable,
            PriorityQueue<QueueEntry> queue,
            Map<StateKey, Long> bestBandwidth
    ) {
        NodePos pos = curr.key.pos;
        for (Direction dir : DIRS) {
            int di = dir.get3DDataValue();
            if (conductors.isStandaloneSideDisconnected(pos, di)) {
                continue;
            }
            NodePos next = pos.relative(dir);
            Direction backDir = dir.getOpposite();
            int backIdx = backDir.get3DDataValue();

            if (endEndpoints.contains(next) && isNodeFaceOpen(topo, next, backDir)) {
                enqueueIfBetter(
                        new StateKey(next, SLOT_ENDPOINT),
                        curr.bottleneckMbps,
                        curr.bottleneckSpecId,
                        curr.hopCount + 1,
                        curr,
                        queue,
                        bestBandwidth
                );
                continue;
            }

            enqueueStandaloneIfData(pos, true, next, backIdx, curr.bottleneckMbps, curr.bottleneckSpecId,
                    curr.hopCount + 1, curr, requiredMedia, reserved, conductors, queue, bestBandwidth);
            enqueueTrayExternalEntries(next, backIdx, curr.bottleneckMbps, curr.bottleneckSpecId,
                    curr.hopCount + 1, curr, requiredMedia, reserved, conductors, queue, bestBandwidth);

            if (isCableAllowed(CABLE_NETWORK_CABLE, requiredMedia)
                    && !isSpanReserved(reserved, pos, next, SLOT_NETWORK_CABLE)
                    && isTransitNetworkCable(next, topo, isNetworkCable)
                    && isNodeFaceOpen(topo, next, backDir)) {
                long nextBw = Math.min(curr.bottleneckMbps, NETWORK_CABLE_MAX_MBPS);
                String nextSpec = (NETWORK_CABLE_MAX_MBPS < curr.bottleneckMbps || curr.bottleneckSpecId.isEmpty())
                        ? CABLE_NETWORK_CABLE : curr.bottleneckSpecId;
                enqueueIfBetter(
                        new StateKey(next, SLOT_NETWORK_CABLE),
                        nextBw,
                        nextSpec,
                        curr.hopCount + 1,
                        curr,
                        queue,
                        bestBandwidth
                );
            }
        }
    }

    private static void expandNetworkCable(
            QueueEntry curr,
            Set<NodePos> endEndpoints,
            @Nullable PortMediaKind requiredMedia,
            Set<ConductorSegment> reserved,
            TopologyGraphAccess topo,
            CableConductorGraphAccess conductors,
            @Nullable Predicate<NodePos> isNetworkCable,
            PriorityQueue<QueueEntry> queue,
            Map<StateKey, Long> bestBandwidth
    ) {
        NodePos pos = curr.key.pos;
        for (Direction dir : DIRS) {
            if (!isNodeFaceOpen(topo, pos, dir)) {
                continue;
            }
            NodePos next = pos.relative(dir);
            Direction backDir = dir.getOpposite();
            int backIdx = backDir.get3DDataValue();

            if (endEndpoints.contains(next) && isNodeFaceOpen(topo, next, backDir)) {
                enqueueIfBetter(
                        new StateKey(next, SLOT_ENDPOINT),
                        curr.bottleneckMbps,
                        curr.bottleneckSpecId,
                        curr.hopCount + 1,
                        curr,
                        queue,
                        bestBandwidth
                );
                continue;
            }

            if (isCableAllowed(CABLE_NETWORK_CABLE, requiredMedia)
                    && !isSpanReserved(reserved, pos, next, SLOT_NETWORK_CABLE)
                    && isTransitNetworkCable(next, topo, isNetworkCable)
                    && isNodeFaceOpen(topo, next, backDir)) {
                long nextBw = Math.min(curr.bottleneckMbps, NETWORK_CABLE_MAX_MBPS);
                String nextSpec = (NETWORK_CABLE_MAX_MBPS < curr.bottleneckMbps || curr.bottleneckSpecId.isEmpty())
                        ? CABLE_NETWORK_CABLE : curr.bottleneckSpecId;
                enqueueIfBetter(
                        new StateKey(next, SLOT_NETWORK_CABLE),
                        nextBw,
                        nextSpec,
                        curr.hopCount + 1,
                        curr,
                        queue,
                        bestBandwidth
                );
            }

            enqueueStandaloneIfData(pos, true, next, backIdx, curr.bottleneckMbps, curr.bottleneckSpecId,
                    curr.hopCount + 1, curr, requiredMedia, reserved, conductors, queue, bestBandwidth);
            enqueueTrayExternalEntries(next, backIdx, curr.bottleneckMbps, curr.bottleneckSpecId,
                    curr.hopCount + 1, curr, requiredMedia, reserved, conductors, queue, bestBandwidth);
        }
    }

    private static void expandTrayLane(
            QueueEntry curr,
            int slot,
            Set<NodePos> endEndpoints,
            @Nullable PortMediaKind requiredMedia,
            Set<ConductorSegment> reserved,
            TopologyGraphAccess topo,
            CableConductorGraphAccess conductors,
            @Nullable Predicate<NodePos> isNetworkCable,
            PriorityQueue<QueueEntry> queue,
            Map<StateKey, Long> bestBandwidth
    ) {
        NodePos pos = curr.key.pos;
        CableBundleNode bundle = conductors.getTrayBundleAt(pos);
        if (bundle == null) {
            return;
        }
        TrayStrand strand = bundle.getStrand(slot);
        if (strand.isEmpty() || !strand.getDomain().isData()) {
            return;
        }

        for (Direction dir : DIRS) {
            int di = dir.get3DDataValue();
            if (conductors.isTraySideDisconnected(pos, di) || !strand.isLinked(di)) {
                continue;
            }
            NodePos next = pos.relative(dir);
            Direction backDir = dir.getOpposite();
            int backIdx = backDir.get3DDataValue();

            if (strand.isExternalExit(di)) {
                if (endEndpoints.contains(next) && isNodeFaceOpen(topo, next, backDir)) {
                    enqueueIfBetter(
                            new StateKey(next, SLOT_ENDPOINT),
                            curr.bottleneckMbps,
                            curr.bottleneckSpecId,
                            curr.hopCount + 1,
                            curr,
                            queue,
                            bestBandwidth
                    );
                    continue;
                }
                enqueueStandaloneIfData(pos, true, next, backIdx, curr.bottleneckMbps, curr.bottleneckSpecId,
                        curr.hopCount + 1, curr, requiredMedia, reserved, conductors, queue, bestBandwidth);
                if (isCableAllowed(CABLE_NETWORK_CABLE, requiredMedia)
                        && !isSpanReserved(reserved, pos, next, SLOT_NETWORK_CABLE)
                        && isTransitNetworkCable(next, topo, isNetworkCable)
                        && isNodeFaceOpen(topo, next, backDir)) {
                    long nextBw = Math.min(curr.bottleneckMbps, NETWORK_CABLE_MAX_MBPS);
                    String nextSpec = (NETWORK_CABLE_MAX_MBPS < curr.bottleneckMbps || curr.bottleneckSpecId.isEmpty())
                            ? CABLE_NETWORK_CABLE : curr.bottleneckSpecId;
                    enqueueIfBetter(
                            new StateKey(next, SLOT_NETWORK_CABLE),
                            nextBw,
                            nextSpec,
                            curr.hopCount + 1,
                            curr,
                            queue,
                            bestBandwidth
                    );
                }
            } else {
                // Strictly lane-isolated continuation into neighbor tray slot.
                int nbSlot = strand.getNeighborSlot(di);
                if (nbSlot < 0 || nbSlot >= CableBundleNode.MAX_SLOTS || conductors.isTraySideDisconnected(next, backIdx)) {
                    continue;
                }
                if (isReserved(reserved, next, nbSlot)) {
                    continue;
                }
                CableBundleNode nbBundle = conductors.getTrayBundleAt(next);
                if (nbBundle == null) {
                    continue;
                }
                TrayStrand nbStrand = nbBundle.getStrand(nbSlot);
                if (nbStrand.isEmpty() || !nbStrand.getDomain().isData()) {
                    continue;
                }
                CableSpec spec = CablePalette.byPaletteId(nbStrand.getCablePaletteId());
                if (spec == null || !spec.domain().isData() || spec.capacityMbps() <= 0L) {
                    continue;
                }
                if (!isCableAllowed(spec.id(), requiredMedia)) {
                    continue;
                }
                long nextBw = Math.min(curr.bottleneckMbps, spec.capacityMbps());
                String nextSpec = (spec.capacityMbps() < curr.bottleneckMbps || curr.bottleneckSpecId.isEmpty())
                        ? spec.id() : curr.bottleneckSpecId;
                enqueueIfBetter(
                        new StateKey(next, nbSlot),
                        nextBw,
                        nextSpec,
                        curr.hopCount + 1,
                        curr,
                        queue,
                        bestBandwidth
                );
            }
        }
    }

    private static void enqueueStandaloneIfData(
            NodePos fromPos,
            boolean fromIsConductor,
            NodePos next,
            int backIdx,
            long currBw,
            String currSpec,
            int nextHops,
            QueueEntry parent,
            @Nullable PortMediaKind requiredMedia,
            Set<ConductorSegment> reserved,
            CableConductorGraphAccess conductors,
            PriorityQueue<QueueEntry> queue,
            Map<StateKey, Long> bestBandwidth
    ) {
        if (fromIsConductor) {
            if (isSpanReserved(reserved, fromPos, next, SLOT_STANDALONE)) {
                return;
            }
        } else if (isReserved(reserved, next, SLOT_STANDALONE)) {
            return;
        }
        short pid = conductors.getStandaloneCablePaletteAt(next);
        CableSpec spec = CablePalette.byPaletteId(pid);
        if (spec == null || !spec.domain().isData() || spec.capacityMbps() <= 0L) {
            return;
        }
        if (!isCableAllowed(spec.id(), requiredMedia)) {
            return;
        }
        if (conductors.isStandaloneSideDisconnected(next, backIdx)) {
            return;
        }
        long nextBw = Math.min(currBw, spec.capacityMbps());
        String nextSpec = (spec.capacityMbps() < currBw || currSpec.isEmpty()) ? spec.id() : currSpec;
        enqueueIfBetter(new StateKey(next, SLOT_STANDALONE), nextBw, nextSpec, nextHops, parent, queue, bestBandwidth);
    }

    private static void enqueueTrayExternalEntries(
            NodePos next,
            int backIdx,
            long currBw,
            String currSpec,
            int nextHops,
            QueueEntry parent,
            @Nullable PortMediaKind requiredMedia,
            Set<ConductorSegment> reserved,
            CableConductorGraphAccess conductors,
            PriorityQueue<QueueEntry> queue,
            Map<StateKey, Long> bestBandwidth
    ) {
        CableBundleNode bundle = conductors.getTrayBundleAt(next);
        if (bundle == null || conductors.isTraySideDisconnected(next, backIdx)) {
            return;
        }
        for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
            if (isReserved(reserved, next, slot)) {
                continue;
            }
            TrayStrand strand = bundle.getStrand(slot);
            if (strand.isEmpty() || !strand.getDomain().isData() || !strand.isExternalExit(backIdx)) {
                continue;
            }
            CableSpec spec = CablePalette.byPaletteId(strand.getCablePaletteId());
            if (spec == null || !spec.domain().isData() || spec.capacityMbps() <= 0L) {
                continue;
            }
            if (!isCableAllowed(spec.id(), requiredMedia)) {
                continue;
            }
            long nextBw = Math.min(currBw, spec.capacityMbps());
            String nextSpec = (spec.capacityMbps() < currBw || currSpec.isEmpty()) ? spec.id() : currSpec;
            enqueueIfBetter(new StateKey(next, slot), nextBw, nextSpec, nextHops, parent, queue, bestBandwidth);
        }
    }

    private static boolean isCableAllowed(String cableSpecId, @Nullable PortMediaKind requiredMedia) {
        return requiredMedia == null || PortNegotiator.isCableCompatibleWithPortMedia(cableSpecId, requiredMedia);
    }

    private static boolean isReserved(Set<ConductorSegment> reserved, NodePos pos, int slot) {
        return !reserved.isEmpty() && reserved.contains(new ConductorSegment(pos, slot, -1));
    }

    private static boolean isSpanReserved(
            Set<ConductorSegment> reserved,
            NodePos from,
            NodePos to,
            int slot
    ) {
        if (reserved.isEmpty()) {
            return false;
        }
        return reserved.contains(canonicalConductorSpan(from, to, slot))
                || reserved.contains(new ConductorSegment(to, slot, -1));
    }

    private static void enqueueIfBetter(
            StateKey key,
            long bw,
            String specId,
            int hopCount,
            QueueEntry parent,
            PriorityQueue<QueueEntry> queue,
            Map<StateKey, Long> bestBandwidth
    ) {
        Long prev = bestBandwidth.get(key);
        if (prev != null && bw <= prev) {
            return;
        }
        if (bestBandwidth.size() >= MAX_VISITED_STATES && prev == null) {
            return;
        }
        bestBandwidth.put(key, bw);
        queue.add(new QueueEntry(key, bw, specId, hopCount, parent));
    }

    private static boolean isTransitNetworkCable(
            NodePos pos,
            TopologyGraphAccess topo,
            @Nullable Predicate<NodePos> isNetworkCable
    ) {
        if (isNetworkCable != null) {
            return isNetworkCable.test(pos);
        }
        return topo.isNetworkNode(pos) && !topo.isServerRack(pos);
    }

    private static boolean isNodeFaceOpen(TopologyGraphAccess topo, NodePos node, Direction dir) {
        if (topo.hasGateOnSide(node, dir)) {
            return false;
        }
        if (topo.isServerRack(node) && topo.rackHasCoolingTower(node)) {
            Direction facing = topo.getRackFacing(node);
            if (facing != null && dir == facing.getOpposite()) {
                return false;
            }
        }
        return true;
    }

    private static List<NodePos> reconstructHops(QueueEntry endEntry) {
        int count = endEntry.hopCount + 1;
        NodePos[] arr = new NodePos[count];
        QueueEntry cursor = endEntry;
        for (int i = count - 1; i >= 0 && cursor != null; i--) {
            arr[i] = cursor.key.pos;
            cursor = cursor.parent;
        }
        return List.of(arr);
    }

    private static List<ConductorSegment> reconstructSegments(QueueEntry endEntry) {
        int count = endEntry.hopCount + 1;
        QueueEntry[] chain = new QueueEntry[count];
        QueueEntry cursor = endEntry;
        for (int i = count - 1; i >= 0 && cursor != null; i--) {
            chain[i] = cursor;
            cursor = cursor.parent;
        }

        List<ConductorSegment> segments = new ArrayList<>();
        boolean hasTrayLane = false;
        boolean hasConductorSpan = false;

        for (int i = 0; i < count; i++) {
            QueueEntry cur = chain[i];
            if (cur == null) {
                continue;
            }
            if (cur.key.slot >= 0) {
                hasTrayLane = true;
                segments.add(new ConductorSegment(cur.key.pos, cur.key.slot, -1));
            } else if (cur.key.slot != SLOT_ENDPOINT && i > 0 && chain[i - 1] != null) {
                QueueEntry prev = chain[i - 1];
                if (prev.key.slot == cur.key.slot) {
                    hasConductorSpan = true;
                    segments.add(canonicalConductorSpan(prev.key.pos, cur.key.pos, cur.key.slot));
                }
            }
        }

        if (!hasTrayLane && !hasConductorSpan) {
            for (int i = 0; i < count; i++) {
                QueueEntry cur = chain[i];
                if (cur != null && cur.key.slot != SLOT_ENDPOINT && cur.key.slot < 0) {
                    segments.add(new ConductorSegment(cur.key.pos, cur.key.slot, -1));
                }
            }
        }

        return segments.isEmpty() ? List.of() : List.copyOf(segments);
    }

    /**
     * Computes a deterministic 64-bit hash over the ordered path hops and bottleneck cable spec ID.
     */
    public static long computePathHash(List<NodePos> hops, String cableSpecId) {
        long h = 0x9E3779B97F4A7C15L;
        if (cableSpecId != null) {
            h = mix64(h ^ cableSpecId.hashCode());
        }
        for (int i = 0, n = hops.size(); i < n; i++) {
            NodePos p = hops.get(i);
            h = mix64(h ^ p.dimension().hashCode());
            h = mix64(h ^ (p.x() * 0xBF58476D1CE4E5B9L));
            h = mix64(h ^ (p.y() * 0x94D049BB133111EBL));
            h = mix64(h ^ p.z());
        }
        return (h == 0L) ? 1L : h;
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
