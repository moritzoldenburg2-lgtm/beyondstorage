package de.mts.beyondstorage.neoforge.controlplane;

import de.mts.beyondstorage.core.cabling.CableBundleNode;
import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.core.cabling.TrayStrand;
import de.mts.beyondstorage.core.controlplane.PortNegotiator;
import de.mts.beyondstorage.neoforge.cabling.CableConductorGraphAccess;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import de.mts.beyondstorage.neoforge.runtime.TopologyGraphAccess;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.function.Predicate;

/**
 * Event-driven, FML-free Layer 1 physical path tracer verifying DATA cable continuity between
 * two {@link NodePos} endpoints across:
 * <ul>
 *     <li>Same rack column (intra-rack copper patch lead {@code rack_patch_copper}, 25 Gbps, hash {@code 0L})</li>
 *     <li>Lane-isolated {@code cable_tray} DATA strands (power strands NEVER bridge data)</li>
 *     <li>Freestanding DATA {@code standalone_cable} runs</li>
 *     <li>Legacy {@code network_cable} runs (and direct adjacent {@code canConnect} links)</li>
 * </ul>
 *
 * <p>Uses a widest-path (highest bottleneck Mbps, then fewest hops) search bounded by
 * {@link #MAX_VISITED_STATES} so parallel redundant runs select the highest-bandwidth valid path.</p>
 */
public final class L1PhysicalPathTracer {
    public static final String CABLE_RACK_PATCH_COPPER = PortNegotiator.CABLE_RACK_PATCH_COPPER;
    public static final long RACK_PATCH_COPPER_MAX_MBPS = PortNegotiator.RACK_PATCH_COPPER_MAX_MBPS;
    public static final String CABLE_NETWORK_CABLE = "network_cable";
    public static final long NETWORK_CABLE_MAX_MBPS = CablePalette.CAT_6A_10G.capacityMbps();

    private static final int MAX_VISITED_STATES = 4096;
    private static final int SLOT_STANDALONE = -1;
    private static final int SLOT_NETWORK_CABLE = -2;
    private static final int SLOT_ENDPOINT = -3;
    private static final Direction[] DIRS = Direction.values();

    /**
     * Result of tracing a physical Layer 1 DATA path between two endpoints.
     */
    public record PathResult(
            boolean connected,
            String cableSpecId,
            long maxMbps,
            long physicalPathHash,
            List<NodePos> hops
    ) {
        public static final PathResult DISCONNECTED = new PathResult(false, "", 0L, 0L, List.of());

        public PathResult {
            cableSpecId = (cableSpecId == null) ? "" : cableSpecId;
            if (maxMbps < 0L) {
                throw new IllegalArgumentException("maxMbps must be >= 0: " + maxMbps);
            }
            hops = (hops == null || hops.isEmpty()) ? List.of() : List.copyOf(hops);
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
     * Returns the canonical synthetic Layer 1 patch path for two devices inside the same rack column.
     */
    public static PathResult sameRackColumnPath(NodePos start, NodePos end) {
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(end, "end");
        List<NodePos> hops = start.equals(end) ? List.of(start) : List.of(start, end);
        return new PathResult(true, CABLE_RACK_PATCH_COPPER, RACK_PATCH_COPPER_MAX_MBPS, 0L, hops);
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
        if (start == null || end == null) {
            return PathResult.DISCONNECTED;
        }
        if (sameRackColumn) {
            return sameRackColumnPath(start, end);
        }
        if (!start.dimension().equals(end.dimension()) || start.equals(end)) {
            return PathResult.DISCONNECTED;
        }
        if (topo == null || conductors == null) {
            return PathResult.DISCONNECTED;
        }

        // Fast path: direct adjacent network nodes connected via open faces.
        for (Direction dir : DIRS) {
            if (start.relative(dir).equals(end) && topo.canConnect(start, dir, end)) {
                List<NodePos> hops = List.of(start, end);
                long hash = computePathHash(hops, CABLE_NETWORK_CABLE);
                return new PathResult(true, CABLE_NETWORK_CABLE, NETWORK_CABLE_MAX_MBPS, hash, hops);
            }
        }

        PriorityQueue<QueueEntry> queue = new PriorityQueue<>(WIDEST_SHORTEST_ORDER);
        Map<StateKey, Long> bestBandwidth = new HashMap<>();
        QueueEntry startEntry = new QueueEntry(
                new StateKey(start, SLOT_ENDPOINT),
                Long.MAX_VALUE,
                "",
                0,
                null
        );

        // Seed adjacent conductors and network_cable transit nodes from start.
        for (Direction dir : DIRS) {
            if (!isNodeFaceOpen(topo, start, dir)) {
                continue;
            }
            NodePos next = start.relative(dir);
            Direction backDir = dir.getOpposite();
            int backIdx = backDir.get3DDataValue();

            // A: freestanding standalone data cable
            enqueueStandaloneIfData(next, backIdx, Long.MAX_VALUE, "", 1, startEntry, conductors, queue, bestBandwidth);

            // B: cable tray data strand with external exit facing start
            enqueueTrayExternalEntries(next, backIdx, Long.MAX_VALUE, "", 1, startEntry, conductors, queue, bestBandwidth);

            // C: legacy network_cable run
            if (!next.equals(end) && isTransitNetworkCable(next, topo, isNetworkCable) && isNodeFaceOpen(topo, next, backDir)) {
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

            if (slot == SLOT_ENDPOINT && pos.equals(end)) {
                List<NodePos> hops = reconstructHops(curr);
                String specId = curr.bottleneckSpecId.isEmpty() ? CABLE_NETWORK_CABLE : curr.bottleneckSpecId;
                long mbps = (curr.bottleneckMbps == Long.MAX_VALUE) ? NETWORK_CABLE_MAX_MBPS : curr.bottleneckMbps;
                long hash = computePathHash(hops, specId);
                return new PathResult(true, specId, mbps, hash, hops);
            }

            if (slot == SLOT_STANDALONE) {
                expandStandalone(curr, end, topo, conductors, isNetworkCable, queue, bestBandwidth);
            } else if (slot == SLOT_NETWORK_CABLE) {
                expandNetworkCable(curr, end, topo, conductors, isNetworkCable, queue, bestBandwidth);
            } else if (slot >= 0) {
                expandTrayLane(curr, slot, end, topo, conductors, isNetworkCable, queue, bestBandwidth);
            }
        }

        return PathResult.DISCONNECTED;
    }

    private static void expandStandalone(
            QueueEntry curr,
            NodePos end,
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

            if (next.equals(end) && isNodeFaceOpen(topo, end, backDir)) {
                enqueueIfBetter(
                        new StateKey(end, SLOT_ENDPOINT),
                        curr.bottleneckMbps,
                        curr.bottleneckSpecId,
                        curr.hopCount + 1,
                        curr,
                        queue,
                        bestBandwidth
                );
                continue;
            }

            enqueueStandaloneIfData(next, backIdx, curr.bottleneckMbps, curr.bottleneckSpecId,
                    curr.hopCount + 1, curr, conductors, queue, bestBandwidth);
            enqueueTrayExternalEntries(next, backIdx, curr.bottleneckMbps, curr.bottleneckSpecId,
                    curr.hopCount + 1, curr, conductors, queue, bestBandwidth);

            if (isTransitNetworkCable(next, topo, isNetworkCable) && isNodeFaceOpen(topo, next, backDir)) {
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
            NodePos end,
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

            if (next.equals(end) && isNodeFaceOpen(topo, end, backDir)) {
                enqueueIfBetter(
                        new StateKey(end, SLOT_ENDPOINT),
                        curr.bottleneckMbps,
                        curr.bottleneckSpecId,
                        curr.hopCount + 1,
                        curr,
                        queue,
                        bestBandwidth
                );
                continue;
            }

            if (isTransitNetworkCable(next, topo, isNetworkCable) && isNodeFaceOpen(topo, next, backDir)) {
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

            enqueueStandaloneIfData(next, backIdx, curr.bottleneckMbps, curr.bottleneckSpecId,
                    curr.hopCount + 1, curr, conductors, queue, bestBandwidth);
            enqueueTrayExternalEntries(next, backIdx, curr.bottleneckMbps, curr.bottleneckSpecId,
                    curr.hopCount + 1, curr, conductors, queue, bestBandwidth);
        }
    }

    private static void expandTrayLane(
            QueueEntry curr,
            int slot,
            NodePos end,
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
                if (next.equals(end) && isNodeFaceOpen(topo, end, backDir)) {
                    enqueueIfBetter(
                            new StateKey(end, SLOT_ENDPOINT),
                            curr.bottleneckMbps,
                            curr.bottleneckSpecId,
                            curr.hopCount + 1,
                            curr,
                            queue,
                            bestBandwidth
                    );
                    continue;
                }
                enqueueStandaloneIfData(next, backIdx, curr.bottleneckMbps, curr.bottleneckSpecId,
                        curr.hopCount + 1, curr, conductors, queue, bestBandwidth);
                if (isTransitNetworkCable(next, topo, isNetworkCable) && isNodeFaceOpen(topo, next, backDir)) {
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
            NodePos next,
            int backIdx,
            long currBw,
            String currSpec,
            int nextHops,
            QueueEntry parent,
            CableConductorGraphAccess conductors,
            PriorityQueue<QueueEntry> queue,
            Map<StateKey, Long> bestBandwidth
    ) {
        short pid = conductors.getStandaloneCablePaletteAt(next);
        CableSpec spec = CablePalette.byPaletteId(pid);
        if (spec == null || !spec.domain().isData() || spec.capacityMbps() <= 0L) {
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
            CableConductorGraphAccess conductors,
            PriorityQueue<QueueEntry> queue,
            Map<StateKey, Long> bestBandwidth
    ) {
        CableBundleNode bundle = conductors.getTrayBundleAt(next);
        if (bundle == null || conductors.isTraySideDisconnected(next, backIdx)) {
            return;
        }
        for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
            TrayStrand strand = bundle.getStrand(slot);
            if (strand.isEmpty() || !strand.getDomain().isData() || !strand.isExternalExit(backIdx)) {
                continue;
            }
            CableSpec spec = CablePalette.byPaletteId(strand.getCablePaletteId());
            if (spec == null || !spec.domain().isData() || spec.capacityMbps() <= 0L) {
                continue;
            }
            long nextBw = Math.min(currBw, spec.capacityMbps());
            String nextSpec = (spec.capacityMbps() < currBw || currSpec.isEmpty()) ? spec.id() : currSpec;
            enqueueIfBetter(new StateKey(next, slot), nextBw, nextSpec, nextHops, parent, queue, bestBandwidth);
        }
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
