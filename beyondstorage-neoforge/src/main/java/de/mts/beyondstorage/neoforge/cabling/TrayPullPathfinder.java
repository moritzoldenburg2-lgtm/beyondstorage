package de.mts.beyondstorage.neoforge.cabling;

import de.mts.beyondstorage.core.cabling.CableBundleNode;
import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.core.cabling.StrandDomain;
import de.mts.beyondstorage.core.cabling.TrayStrand;
import de.mts.beyondstorage.core.rack.column.RackColumnId;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

/**
 * FML-free BFS pull-pathfinder, parallel bulk-pull committer, high-density face binder,
 * LAG-capable loop guard, and clean strand unlinker operating purely on packed 64-bit block
 * coordinates ({@link RackColumnId#packBlockPos(int, int, int)}).
 */
public final class TrayPullPathfinder {
    public static final int DEFAULT_MAX_BFS_NODES = 256;
    public static final int DEFAULT_BULK_PULL_COUNT = 4;

    private static final int[] DX = {0, 0, 0, 0, -1, 1};
    private static final int[] DY = {-1, 1, 0, 0, 0, 0};
    private static final int[] DZ = {0, 0, -1, 1, 0, 0};
    private static final int[] OPPOSITE = {
            TrayStrand.DIR_UP,
            TrayStrand.DIR_DOWN,
            TrayStrand.DIR_SOUTH,
            TrayStrand.DIR_NORTH,
            TrayStrand.DIR_EAST,
            TrayStrand.DIR_WEST
    };

    private TrayPullPathfinder() {
    }

    /**
     * World-agnostic grid abstraction allowing headless unit testing in JUnit 5 and thin
     * {@code Level} wrapping inside {@link CableTrayBlockEntity}.
     */
    public interface TrayGridAccess {
        CableBundleNode getBundleAt(long packedPos);

        default boolean isSideDisconnected(long packedPos, int dir) {
            return false;
        }

        default boolean isLoaded(long packedPos) {
            return getBundleAt(packedPos) != null;
        }

        /**
         * Returns the maximum number of distinct external exits permitted on {@code faceFromEndpoint}
         * of the block at {@code endpointPos} for {@code domain}. Standard blocks allow {@code 1};
         * {@link IHighDensityCableEndpoint} blocks may allow up to {@value CableBundleNode#MAX_SLOTS}.
         */
        default int getMaxExternalExits(long endpointPos, int faceFromEndpoint, StrandDomain domain) {
            return 1;
        }

        /**
         * Optional override for counting existing parallel links between two external endpoints.
         * Returning a negative value delegates counting to {@link #countParallelLinks(long, long, TrayGridAccess, int)}.
         */
        default int countParallelLinksBetween(long endpointA, long endpointB) {
            return -1;
        }

        /** Hook invoked whenever a tray bundle at {@code packedPos} is mutated. */
        default void onTrayMutated(long packedPos) {
        }
    }

    /**
     * Outcome of a single ({@code bulkCount = 1}) or parallel bulk ({@code bulkCount = 4}) cable pull.
     */
    public record PullResult(
            int pulledCount,
            int consumedItems,
            int[] startLanes,
            int[] endLanes,
            long[] path
    ) {
        public static final PullResult EMPTY = new PullResult(0, 0, new int[0], new int[0], new long[0]);

        public boolean isSuccess() {
            return this.pulledCount > 0;
        }

        public int primaryStartLane() {
            return this.startLanes.length > 0 ? this.startLanes[0] : -1;
        }

        public int primaryEndLane() {
            return this.endLanes.length > 0 ? this.endLanes[0] : -1;
        }
    }

    /**
     * Outcome of unlinking a strand or clearing all strands from a tray node.
     */
    public record UnlinkResult(short[] removedPaletteIds, int totalRemoved) {
        public static final UnlinkResult EMPTY = new UnlinkResult(new short[0], 0);
    }

    public static long stepPos(long packedPos, int dir) {
        int x = RackColumnId.unpackX(packedPos) + DX[dir];
        int y = RackColumnId.unpackY(packedPos) + DY[dir];
        int z = RackColumnId.unpackZ(packedPos) + DZ[dir];
        return RackColumnId.packBlockPos(x, y, z);
    }

    public static int oppositeDir(int dir) {
        return OPPOSITE[dir];
    }

    /** Returns the cardinal direction index ({@code 0..5}) from {@code fromPos} to adjacent {@code toPos}, or {@code -1}. */
    public static int directionBetween(long fromPos, long toPos) {
        int dx = RackColumnId.unpackX(toPos) - RackColumnId.unpackX(fromPos);
        int dy = RackColumnId.unpackY(toPos) - RackColumnId.unpackY(fromPos);
        int dz = RackColumnId.unpackZ(toPos) - RackColumnId.unpackZ(fromPos);
        for (int dir = 0; dir < TrayStrand.DIRECTION_COUNT; dir++) {
            if (DX[dir] == dx && DY[dir] == dy && DZ[dir] == dz) {
                return dir;
            }
        }
        return -1;
    }

    /**
     * Finds the shortest path of connected cable trays between {@code startPos} and {@code endPos}
     * where every tray on the path has at least one free lane.
     */
    public static long[] findShortestTrayPullPath(
            long startPos,
            long endPos,
            TrayGridAccess grid,
            int maxNodes
    ) {
        if (grid == null || maxNodes <= 0) {
            return new long[0];
        }
        CableBundleNode startBundle = grid.getBundleAt(startPos);
        CableBundleNode endBundle = grid.getBundleAt(endPos);
        if (startBundle == null || endBundle == null) {
            return new long[0];
        }
        if (startBundle.findFirstFreeSlot() < 0 || endBundle.findFirstFreeSlot() < 0) {
            return new long[0];
        }
        if (startPos == endPos) {
            return new long[]{startPos};
        }

        Queue<Long> queue = new ArrayDeque<>();
        Map<Long, Long> parent = new HashMap<>();
        queue.add(startPos);
        parent.put(startPos, startPos);

        while (!queue.isEmpty() && parent.size() < maxNodes) {
            long cur = queue.poll();
            for (int dir = 0; dir < TrayStrand.DIRECTION_COUNT; dir++) {
                if (grid.isSideDisconnected(cur, dir)) {
                    continue;
                }
                long next = stepPos(cur, dir);
                if (parent.containsKey(next) || !grid.isLoaded(next)) {
                    continue;
                }
                if (grid.isSideDisconnected(next, oppositeDir(dir))) {
                    continue;
                }
                CableBundleNode nextBundle = grid.getBundleAt(next);
                if (nextBundle == null || nextBundle.findFirstFreeSlot() < 0) {
                    continue;
                }
                parent.put(next, cur);
                if (next == endPos) {
                    return reconstructPath(startPos, endPos, parent);
                }
                queue.add(next);
            }
        }
        return new long[0];
    }

    private static long[] reconstructPath(long startPos, long endPos, Map<Long, Long> parent) {
        int len = 1;
        long cursor = endPos;
        while (cursor != startPos) {
            cursor = parent.get(cursor);
            len++;
        }
        long[] path = new long[len];
        cursor = endPos;
        for (int i = len - 1; i >= 0; i--) {
            path[i] = cursor;
            if (i > 0) {
                cursor = parent.get(cursor);
            }
        }
        return path;
    }

    /**
     * Pulls {@code 1..requestedCount} parallel strands of {@code paletteId} along {@code path}.
     * Supports partial availability (e.g. requesting 4 strands when only 2 lanes are free pulls
     * exactly 2 strands and reports {@code consumedItems = 2 * path.length}).
     *
     * <p>When {@code startExternalDir >= 0} and/or {@code endExternalDir >= 0}, each pulled strand
     * attempts to bind an external exit on the corresponding face subject to
     * {@link TrayGridAccess#getMaxExternalExits(long, int, StrandDomain)} and the LAG-capable loop guard.
     */
    public static PullResult commitPulledStrandPath(
            long[] path,
            short paletteId,
            int requestedCount,
            int startExternalDir,
            int endExternalDir,
            TrayGridAccess grid
    ) {
        if (grid == null || path == null || path.length == 0 || requestedCount <= 0) {
            return PullResult.EMPTY;
        }
        CableSpec spec = CablePalette.byPaletteId(paletteId);
        if (spec == null) {
            return PullResult.EMPTY;
        }
        int clampedRequest = Math.min(requestedCount, CableBundleNode.MAX_SLOTS);
        CableBundleNode[] bundles = new CableBundleNode[path.length];
        for (int i = 0; i < path.length; i++) {
            CableBundleNode bundle = grid.getBundleAt(path[i]);
            if (bundle == null) {
                return PullResult.EMPTY;
            }
            bundles[i] = bundle;
            if (i + 1 < path.length) {
                int dir = directionBetween(path[i], path[i + 1]);
                if (dir < 0 || grid.isSideDisconnected(path[i], dir)
                        || grid.isSideDisconnected(path[i + 1], oppositeDir(dir))) {
                    return PullResult.EMPTY;
                }
            }
        }

        // Compute how many free slots exist across every tray along the path.
        int minFreeAlongPath = CableBundleNode.MAX_SLOTS;
        for (CableBundleNode bundle : bundles) {
            int free = CableBundleNode.MAX_SLOTS - bundle.occupiedCount();
            if (free < minFreeAlongPath) {
                minFreeAlongPath = free;
            }
        }
        int maxPullable = Math.min(clampedRequest, minFreeAlongPath);
        if (maxPullable <= 0) {
            return PullResult.EMPTY;
        }

        // External endpoint LAG cap & self-loop check when both ends target external faces.
        boolean bindStart = isValidDir(startExternalDir) && !grid.isSideDisconnected(path[0], startExternalDir);
        boolean bindEnd = isValidDir(endExternalDir)
                && !grid.isSideDisconnected(path[path.length - 1], endExternalDir);
        long startEndpoint = bindStart ? stepPos(path[0], startExternalDir) : 0L;
        long endEndpoint = bindEnd ? stepPos(path[path.length - 1], endExternalDir) : 0L;
        int startFaceMaxExits = bindStart
                ? clampExits(grid.getMaxExternalExits(startEndpoint, oppositeDir(startExternalDir), spec.domain()))
                : 0;
        int endFaceMaxExits = bindEnd
                ? clampExits(grid.getMaxExternalExits(endEndpoint, oppositeDir(endExternalDir), spec.domain()))
                : 0;

        if (bindStart && bindEnd) {
            if (startEndpoint == endEndpoint) {
                // True self-loop onto the exact same external node.
                return PullResult.EMPTY;
            }
            if (!canAddParallelLink(startEndpoint, endEndpoint, grid)) {
                return PullResult.EMPTY;
            }
            int existingLinks = countParallelLinks(startEndpoint, endEndpoint, grid, DEFAULT_MAX_BFS_NODES);
            int remainingLagBudget = Math.max(0, CableBundleNode.MAX_LAG_MEMBERS - existingLinks);
            maxPullable = Math.min(maxPullable, remainingLagBudget);
            if (maxPullable <= 0) {
                return PullResult.EMPTY;
            }
        }

        int[] startLanes = new int[maxPullable];
        int[] endLanes = new int[maxPullable];
        int pulled = 0;

        for (int k = 0; k < maxPullable; k++) {
            int preferredLane = pickBestFreeLane(bundles);
            if (preferredLane < 0) {
                break;
            }
            int[] allocated = new int[bundles.length];
            boolean ok = true;
            for (int i = 0; i < bundles.length; i++) {
                int slot = pickFreeSlotPreferring(bundles[i], preferredLane);
                if (slot < 0) {
                    ok = false;
                    break;
                }
                allocated[i] = slot;
            }
            if (!ok) {
                break;
            }

            // Place strand specs across the path and wire bidirectional tray-to-tray links.
            for (int i = 0; i < bundles.length; i++) {
                bundles[i].placeStrand(allocated[i], spec);
            }
            for (int i = 0; i + 1 < bundles.length; i++) {
                int dir = directionBetween(path[i], path[i + 1]);
                int opp = oppositeDir(dir);
                bundles[i].getStrand(allocated[i]).setLink(dir, (byte) allocated[i + 1]);
                bundles[i + 1].getStrand(allocated[i + 1]).setLink(opp, (byte) allocated[i]);
            }

            if (bindStart) {
                bindStrandToExternalExit(bundles[0], allocated[0], startExternalDir, startFaceMaxExits);
            }
            if (bindEnd && (path.length > 1 || endExternalDir != startExternalDir)) {
                bindStrandToExternalExit(
                        bundles[bundles.length - 1],
                        allocated[allocated.length - 1],
                        endExternalDir,
                        endFaceMaxExits
                );
            }

            startLanes[pulled] = allocated[0];
            endLanes[pulled] = allocated[allocated.length - 1];
            pulled++;
        }

        if (pulled == 0) {
            return PullResult.EMPTY;
        }
        for (long pos : path) {
            grid.onTrayMutated(pos);
        }
        return new PullResult(
                pulled,
                pulled * path.length,
                Arrays.copyOf(startLanes, pulled),
                Arrays.copyOf(endLanes, pulled),
                path.clone()
        );
    }

    /**
     * Finds a strand slot inside {@code node} that can bind a new external exit on {@code dir},
     * allowing up to {@code maxExitsOnFace} (clamped to {@value CableBundleNode#MAX_SLOTS}) distinct
     * exits on the same face.
     *
     * <p>Preference order:
     * <ol>
     *     <li>Occupied strand matching {@code domain} with {@code linkCount() <= 1} not yet exiting on {@code dir}.</li>
     *     <li>Any occupied strand matching {@code domain} not yet linked on {@code dir}.</li>
     * </ol>
     */
    public static int findBindableStrandForExternalCable(
            CableBundleNode node,
            int dir,
            StrandDomain domain,
            int maxExitsOnFace
    ) {
        if (node == null || domain == null || !isValidDir(dir)) {
            return -1;
        }
        int cappedMax = clampExits(maxExitsOnFace);
        if (countExternalExitsOnFace(node, dir) >= cappedMax) {
            return -1;
        }
        int fallback = -1;
        for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
            TrayStrand strand = node.getStrand(slot);
            if (strand.isEmpty() || strand.getDomain() != domain || strand.isLinked(dir)) {
                continue;
            }
            if (strand.linkCount() <= 1) {
                return slot;
            }
            if (fallback < 0) {
                fallback = slot;
            }
        }
        return fallback;
    }

    /**
     * Counts how many lanes in {@code node} currently exit externally on {@code dir}.
     */
    public static int countExternalExitsOnFace(CableBundleNode node, int dir) {
        if (node == null || !isValidDir(dir)) {
            return 0;
        }
        int count = 0;
        for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
            if (!node.getStrand(slot).isEmpty() && node.getStrand(slot).isExternalExit(dir)) {
                count++;
            }
        }
        return count;
    }

    /**
     * Allocates the lowest unused {@code externalPortHint} in {@code 0 .. maxExitsOnFace - 1}
     * among strands exiting externally on {@code dir}, or {@code -1} if the face is full.
     */
    public static int allocateNextExternalPortHint(CableBundleNode node, int dir, int maxExitsOnFace) {
        if (node == null || !isValidDir(dir)) {
            return -1;
        }
        int cappedMax = clampExits(maxExitsOnFace);
        int usedMask = 0;
        int exitCount = 0;
        for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
            TrayStrand strand = node.getStrand(slot);
            if (!strand.isEmpty() && strand.isExternalExit(dir)) {
                exitCount++;
                byte hint = strand.getExternalPortHint();
                if (hint >= 0 && hint < CableBundleNode.MAX_SLOTS) {
                    usedMask |= (1 << hint);
                }
            }
        }
        if (exitCount >= cappedMax) {
            return -1;
        }
        for (int hint = 0; hint < cappedMax; hint++) {
            if ((usedMask & (1 << hint)) == 0) {
                return hint;
            }
        }
        return -1;
    }

    /**
     * Marks {@code slot} as exiting externally on {@code dir} ({@code neighborSlots[dir] = -1})
     * and assigns a distinct {@code externalPortHint} in {@code 0 .. maxExitsOnFace - 1}.
     *
     * @return the assigned port hint, or {@code -1} if binding failed
     */
    public static int bindStrandToExternalExit(
            CableBundleNode node,
            int slot,
            int dir,
            int maxExitsOnFace
    ) {
        if (node == null || !isValidDir(dir) || slot < 0 || slot >= CableBundleNode.MAX_SLOTS) {
            return -1;
        }
        TrayStrand strand = node.getStrand(slot);
        if (strand.isEmpty()) {
            return -1;
        }
        if (strand.isExternalExit(dir) && strand.getExternalPortHint() >= 0) {
            return strand.getExternalPortHint();
        }
        int hint = allocateNextExternalPortHint(node, dir, maxExitsOnFace);
        if (hint < 0) {
            return -1;
        }
        strand.setLink(dir, TrayStrand.EXTERNAL_EXIT);
        strand.setExternalPortHint((byte) hint);
        return hint;
    }

    /**
     * LAG-capable loop guard: returns {@code true} (BLOCKED) ONLY when:
     * <ul>
     *     <li>{@code nodeA == nodeB} (true self-loop), or</li>
     *     <li>{@code nodeA} and {@code nodeB} already share {@code >=} {@value CableBundleNode#MAX_LAG_MEMBERS} parallel links.</li>
     * </ul>
     * Allows parallel strands {@code 1..8}!
     */
    public static boolean areTwoNodesAlreadyConnected(long nodeA, long nodeB, TrayGridAccess grid) {
        if (nodeA == nodeB) {
            return true;
        }
        if (grid == null) {
            return false;
        }
        int parallel = countParallelLinks(nodeA, nodeB, grid, DEFAULT_MAX_BFS_NODES);
        return !CableBundleNode.canAddParallelLagMember(parallel);
    }

    /**
     * Returns {@code true} iff adding another parallel strand between {@code nodeA} and {@code nodeB}
     * is permitted (not a self-loop and fewer than {@value CableBundleNode#MAX_LAG_MEMBERS} links exist).
     */
    public static boolean canAddParallelLink(long nodeA, long nodeB, TrayGridAccess grid) {
        return !areTwoNodesAlreadyConnected(nodeA, nodeB, grid);
    }

    /** Checks whether two endpoints refer to the exact same node and lane/port (true self-loop). */
    public static boolean isSameNodeSelfLoop(long nodeA, int laneA, long nodeB, int laneB) {
        return nodeA == nodeB && laneA == laneB;
    }

    /**
     * Counts distinct parallel strand chains connecting external endpoint {@code nodeA} to {@code nodeB}.
     */
    public static int countParallelLinks(long nodeA, long nodeB, TrayGridAccess grid, int maxVisitedPerChain) {
        if (grid == null || nodeA == nodeB) {
            return 0;
        }
        int overridden = grid.countParallelLinksBetween(nodeA, nodeB);
        if (overridden >= 0) {
            return overridden;
        }

        int parallelCount = 0;
        for (int dir = 0; dir < TrayStrand.DIRECTION_COUNT; dir++) {
            long firstTrayPos = stepPos(nodeA, dir);
            CableBundleNode firstBundle = grid.getBundleAt(firstTrayPos);
            if (firstBundle == null) {
                continue;
            }
            int faceTowardA = oppositeDir(dir);
            for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
                TrayStrand strand = firstBundle.getStrand(slot);
                if (strand.isEmpty() || !strand.isExternalExit(faceTowardA)) {
                    continue;
                }
                if (strandChainReachesEndpoint(firstTrayPos, slot, nodeA, nodeB, grid, maxVisitedPerChain)) {
                    parallelCount++;
                }
            }
        }
        return parallelCount;
    }

    private static boolean strandChainReachesEndpoint(
            long startTrayPos,
            int startSlot,
            long originEndpoint,
            long targetEndpoint,
            TrayGridAccess grid,
            int maxVisited
    ) {
        record NodeLane(long pos, int slot) {
        }
        Queue<NodeLane> queue = new ArrayDeque<>();
        Set<NodeLane> visited = new HashSet<>();
        NodeLane root = new NodeLane(startTrayPos, startSlot);
        queue.add(root);
        visited.add(root);

        while (!queue.isEmpty() && visited.size() <= maxVisited) {
            NodeLane cur = queue.poll();
            CableBundleNode bundle = grid.getBundleAt(cur.pos());
            if (bundle == null) {
                continue;
            }
            TrayStrand strand = bundle.getStrand(cur.slot());
            if (strand.isEmpty()) {
                continue;
            }
            for (int dir = 0; dir < TrayStrand.DIRECTION_COUNT; dir++) {
                if (!strand.isLinked(dir)) {
                    continue;
                }
                byte nbSlot = strand.getNeighborSlot(dir);
                long nbPos = stepPos(cur.pos(), dir);
                if (nbSlot == TrayStrand.EXTERNAL_EXIT) {
                    if (nbPos == targetEndpoint && nbPos != originEndpoint) {
                        return true;
                    }
                    continue;
                }
                if (nbSlot >= 0 && nbSlot < CableBundleNode.MAX_SLOTS) {
                    NodeLane next = new NodeLane(nbPos, nbSlot);
                    if (visited.add(next)) {
                        queue.add(next);
                    }
                }
            }
        }
        return false;
    }

    /**
     * Unlinks a single strand at {@code (trayPos, slot)} from all connected neighbor trays,
     * clears the slot, and notifies mutated trays.
     */
    public static UnlinkResult unlinkStrandFromAllNeighbors(long trayPos, int slot, TrayGridAccess grid) {
        if (grid == null || slot < 0 || slot >= CableBundleNode.MAX_SLOTS) {
            return UnlinkResult.EMPTY;
        }
        CableBundleNode bundle = grid.getBundleAt(trayPos);
        if (bundle == null) {
            return UnlinkResult.EMPTY;
        }
        TrayStrand strand = bundle.getStrand(slot);
        if (strand.isEmpty()) {
            return UnlinkResult.EMPTY;
        }
        short removedPalette = strand.getCablePaletteId();
        for (int dir = 0; dir < TrayStrand.DIRECTION_COUNT; dir++) {
            if (!strand.isLinked(dir)) {
                continue;
            }
            byte nbSlot = strand.getNeighborSlot(dir);
            if (nbSlot >= 0 && nbSlot < CableBundleNode.MAX_SLOTS) {
                long nbPos = stepPos(trayPos, dir);
                CableBundleNode nbBundle = grid.getBundleAt(nbPos);
                if (nbBundle != null) {
                    int opp = oppositeDir(dir);
                    TrayStrand nbStrand = nbBundle.getStrand(nbSlot);
                    if (nbStrand.isLinked(opp) && nbStrand.getNeighborSlot(opp) == slot) {
                        nbStrand.clearLink(opp);
                        grid.onTrayMutated(nbPos);
                    }
                }
            }
        }
        strand.clear();
        grid.onTrayMutated(trayPos);
        return new UnlinkResult(new short[]{removedPalette}, 1);
    }

    /**
     * Cleanly unlinks and removes all occupied strands inside the tray at {@code trayPos},
     * returning the removed palette IDs for item refund or dropping.
     */
    public static UnlinkResult unlinkAllStrands(long trayPos, TrayGridAccess grid) {
        if (grid == null) {
            return UnlinkResult.EMPTY;
        }
        CableBundleNode bundle = grid.getBundleAt(trayPos);
        if (bundle == null) {
            return UnlinkResult.EMPTY;
        }
        short[] removed = new short[CableBundleNode.MAX_SLOTS];
        int count = 0;
        for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
            UnlinkResult single = unlinkStrandFromAllNeighbors(trayPos, slot, grid);
            if (single.totalRemoved() > 0) {
                removed[count++] = single.removedPaletteIds()[0];
            }
        }
        if (count == 0) {
            return UnlinkResult.EMPTY;
        }
        return new UnlinkResult(Arrays.copyOf(removed, count), count);
    }

    /** Counts vertical column EMI hazards (230V over copper) inside {@code node}. */
    public static int countEmiHazards(CableBundleNode node) {
        return node == null ? 0 : node.countEmiHazards();
    }

    private static int pickBestFreeLane(CableBundleNode[] bundles) {
        int bestLane = -1;
        int bestScore = -1;
        for (int lane = 0; lane < CableBundleNode.MAX_SLOTS; lane++) {
            int score = 0;
            for (CableBundleNode bundle : bundles) {
                if (bundle.getStrand(lane).isEmpty()) {
                    score++;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                bestLane = lane;
            }
        }
        return bestScore > 0 ? bestLane : -1;
    }

    private static int pickFreeSlotPreferring(CableBundleNode bundle, int preferredLane) {
        if (preferredLane >= 0 && preferredLane < CableBundleNode.MAX_SLOTS
                && bundle.getStrand(preferredLane).isEmpty()) {
            return preferredLane;
        }
        return bundle.findFirstFreeSlot();
    }

    private static boolean isValidDir(int dir) {
        return dir >= 0 && dir < TrayStrand.DIRECTION_COUNT;
    }

    private static int clampExits(int maxExits) {
        return Math.clamp(maxExits, 1, CableBundleNode.MAX_SLOTS);
    }
}
