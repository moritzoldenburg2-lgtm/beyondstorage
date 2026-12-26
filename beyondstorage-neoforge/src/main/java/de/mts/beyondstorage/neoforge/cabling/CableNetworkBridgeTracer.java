package de.mts.beyondstorage.neoforge.cabling;

import de.mts.beyondstorage.core.cabling.CableBundleNode;
import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.core.cabling.TrayStrand;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import de.mts.beyondstorage.neoforge.runtime.TopologyGraphAccess;
import net.minecraft.core.Direction;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Strictly event-driven, FML-free tracer for logical DATA bridging across lane-isolated
 * {@code cable_tray} strands and freestanding data {@code standalone_cable} runs.
 *
 * <p>Guarantees:
 * <ul>
 *     <li>Power strands/cables ({@code domain.isPower() == true}) NEVER bridge logical networks.</li>
 *     <li>Distinct lanes inside the same {@code cable_tray} NEVER cross-connect.</li>
 *     <li>Cooling-tower back-face and {@code machine_gate} clamp blockades are enforced symmetrically.</li>
 * </ul>
 */
public final class CableNetworkBridgeTracer {
    private static final int MAX_VISITED_STATES = 4096;
    private static final Direction[] DIRS = Direction.values();

    private record VisitKey(NodePos pos, int slot) {
        static final int SLOT_STANDALONE = -1;
    }

    private CableNetworkBridgeTracer() {
    }

    /**
     * Traces all {@code #beyondstorage:network_nodes} endpoints reachable from {@code startNode}
     * via pure data conductors (trays &amp; standalone data cables).
     */
    public static void traceBridgedNetworkNeighbors(
            NodePos startNode,
            TopologyGraphAccess topo,
            CableConductorGraphAccess conductors,
            Consumer<NodePos> out
    ) {
        if (!topo.isNetworkNode(startNode)) {
            return;
        }
        ArrayDeque<VisitKey> queue = new ArrayDeque<>();
        Set<VisitKey> visited = new HashSet<>();
        Set<NodePos> emitted = new HashSet<>();

        for (Direction dir : DIRS) {
            if (!isNodeFaceOpen(topo, startNode, dir)) {
                continue;
            }
            NodePos adj = startNode.relative(dir);
            Direction backDir = dir.getOpposite();
            int backIdx = backDir.get3DDataValue();

            // Case A: adjacent standalone data cable
            short pid = conductors.getStandaloneCablePaletteAt(adj);
            if (isDataPalette(pid) && !conductors.isStandaloneSideDisconnected(adj, backIdx)) {
                VisitKey key = new VisitKey(adj, VisitKey.SLOT_STANDALONE);
                if (visited.add(key)) {
                    queue.add(key);
                }
            }

            // Case B: adjacent cable tray with a data strand having EXTERNAL_EXIT facing startNode
            CableBundleNode bundle = conductors.getTrayBundleAt(adj);
            if (bundle != null && !conductors.isTraySideDisconnected(adj, backIdx)) {
                for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
                    TrayStrand strand = bundle.getStrand(slot);
                    if (!strand.isEmpty() && strand.getDomain().isData() && strand.isExternalExit(backIdx)) {
                        VisitKey key = new VisitKey(adj, slot);
                        if (visited.add(key)) {
                            queue.add(key);
                        }
                    }
                }
            }
        }

        while (!queue.isEmpty() && visited.size() <= MAX_VISITED_STATES) {
            VisitKey curr = queue.poll();
            if (curr.slot() == VisitKey.SLOT_STANDALONE) {
                expandStandaloneDataNode(curr.pos(), startNode, topo, conductors, queue, visited, emitted, out);
            } else {
                expandTrayDataLane(curr.pos(), curr.slot(), startNode, topo, conductors, queue, visited, emitted, out);
            }
        }
    }

    /**
     * Collects every {@code #beyondstorage:network_nodes} endpoint reachable from a mutated
     * conductor position ({@code cable_tray} or {@code standalone_cable}), including adjacent
     * nodes that may have just been connected or disconnected.
     */
    public static void collectNearbyNetworkEndpoints(
            NodePos conductorPos,
            TopologyGraphAccess topo,
            CableConductorGraphAccess conductors,
            Collection<NodePos> out
    ) {
        for (Direction dir : DIRS) {
            NodePos adj = conductorPos.relative(dir);
            if (topo.isNetworkNode(adj)) {
                out.add(adj);
                traceBridgedNetworkNeighbors(adj, topo, conductors, out::add);
            }
        }
        // Also expand through any connected standalone/tray data neighborhood to catch far ends.
        ArrayDeque<VisitKey> queue = new ArrayDeque<>();
        Set<VisitKey> visited = new HashSet<>();
        short pid = conductors.getStandaloneCablePaletteAt(conductorPos);
        if (isDataPalette(pid)) {
            VisitKey k = new VisitKey(conductorPos, VisitKey.SLOT_STANDALONE);
            visited.add(k);
            queue.add(k);
        }
        CableBundleNode bundle = conductors.getTrayBundleAt(conductorPos);
        if (bundle != null) {
            for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
                TrayStrand s = bundle.getStrand(slot);
                if (!s.isEmpty() && s.getDomain().isData()) {
                    VisitKey k = new VisitKey(conductorPos, slot);
                    visited.add(k);
                    queue.add(k);
                }
            }
        }
        Set<NodePos> emitted = new HashSet<>();
        while (!queue.isEmpty() && visited.size() <= MAX_VISITED_STATES) {
            VisitKey curr = queue.poll();
            if (curr.slot() == VisitKey.SLOT_STANDALONE) {
                expandStandaloneDataNode(curr.pos(), null, topo, conductors, queue, visited, emitted, out::add);
            } else {
                expandTrayDataLane(curr.pos(), curr.slot(), null, topo, conductors, queue, visited, emitted, out::add);
            }
        }
    }

    private static void expandStandaloneDataNode(
            NodePos pos,
            NodePos startNode,
            TopologyGraphAccess topo,
            CableConductorGraphAccess conductors,
            ArrayDeque<VisitKey> queue,
            Set<VisitKey> visited,
            Set<NodePos> emitted,
            Consumer<NodePos> out
    ) {
        for (Direction dir : DIRS) {
            int di = dir.get3DDataValue();
            if (conductors.isStandaloneSideDisconnected(pos, di)) {
                continue;
            }
            NodePos next = pos.relative(dir);
            Direction backDir = dir.getOpposite();
            int backIdx = backDir.get3DDataValue();

            // 1. Network node endpoint
            if (topo.isNetworkNode(next) && !next.equals(startNode) && isNodeFaceOpen(topo, next, backDir)) {
                if (emitted.add(next)) {
                    out.accept(next);
                }
            }

            // 2. Adjacent standalone data cable
            short nextPid = conductors.getStandaloneCablePaletteAt(next);
            if (isDataPalette(nextPid) && !conductors.isStandaloneSideDisconnected(next, backIdx)) {
                VisitKey k = new VisitKey(next, VisitKey.SLOT_STANDALONE);
                if (visited.add(k)) {
                    queue.add(k);
                }
            }

            // 3. Adjacent cable tray data strand with EXTERNAL_EXIT facing this standalone cable
            CableBundleNode nextBundle = conductors.getTrayBundleAt(next);
            if (nextBundle != null && !conductors.isTraySideDisconnected(next, backIdx)) {
                for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
                    TrayStrand strand = nextBundle.getStrand(slot);
                    if (!strand.isEmpty() && strand.getDomain().isData() && strand.isExternalExit(backIdx)) {
                        VisitKey k = new VisitKey(next, slot);
                        if (visited.add(k)) {
                            queue.add(k);
                        }
                    }
                }
            }
        }
    }

    private static void expandTrayDataLane(
            NodePos pos,
            int slot,
            NodePos startNode,
            TopologyGraphAccess topo,
            CableConductorGraphAccess conductors,
            ArrayDeque<VisitKey> queue,
            Set<VisitKey> visited,
            Set<NodePos> emitted,
            Consumer<NodePos> out
    ) {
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
                // Direct network node docked on tray face
                if (topo.isNetworkNode(next) && !next.equals(startNode) && isNodeFaceOpen(topo, next, backDir)) {
                    if (emitted.add(next)) {
                        out.accept(next);
                    }
                }
                // Standalone data cable docked on tray face
                short nextPid = conductors.getStandaloneCablePaletteAt(next);
                if (isDataPalette(nextPid) && !conductors.isStandaloneSideDisconnected(next, backIdx)) {
                    VisitKey k = new VisitKey(next, VisitKey.SLOT_STANDALONE);
                    if (visited.add(k)) {
                        queue.add(k);
                    }
                }
            } else {
                // Lane-isolated continuation into neighbor tray
                int nbSlot = strand.getNeighborSlot(di);
                if (nbSlot >= 0 && nbSlot < CableBundleNode.MAX_SLOTS && !conductors.isTraySideDisconnected(next, backIdx)) {
                    CableBundleNode nbBundle = conductors.getTrayBundleAt(next);
                    if (nbBundle != null) {
                        TrayStrand nbStrand = nbBundle.getStrand(nbSlot);
                        if (!nbStrand.isEmpty() && nbStrand.getDomain().isData()) {
                            VisitKey k = new VisitKey(next, nbSlot);
                            if (visited.add(k)) {
                                queue.add(k);
                            }
                        }
                    }
                }
            }
        }
    }

    private static boolean isDataPalette(short paletteId) {
        CableSpec spec = CablePalette.byPaletteId(paletteId);
        return spec != null && spec.domain().isData();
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
}
