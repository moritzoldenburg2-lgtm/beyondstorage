package de.mts.beyondstorage.core.fabric;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Event-driven Equal-Cost Multi-Path (ECMP) fabric solver with progressive water-filling
 * (max-min proportional fairness) across physical LAG edges and L3 router throughput caps.
 *
 * <p>Allocations occur only when rebuilding a {@link FabricSnapshot}; runtime snapshot
 * lookups perform zero heap allocations.</p>
 */
public final class EcmpFabricSolver {
    private static final int INF = Integer.MAX_VALUE / 4;
    private static final double EPS = 1e-12;

    private EcmpFabricSolver() {
    }

    private record AdjEdge(int edgeIndex, int neighborNodeIdx) {
    }

    private record StateTransition(int fromState, int toState, int edgeIndex, int l3NodeIdx) {
    }

    private static final class FlowConstraintWeights {
        final int[] constraintIndices;
        final double[] weights;

        FlowConstraintWeights(int[] constraintIndices, double[] weights) {
            this.constraintIndices = constraintIndices;
            this.weights = weights;
        }

        static final FlowConstraintWeights NONE = new FlowConstraintWeights(new int[0], new double[0]);
    }

    public static FabricSnapshot solve(
            List<FabricNode> nodes,
            List<AggregatedLinkEdge> edges,
            List<FabricFlowDemand> demands
    ) {
        int nodeCount = nodes != null ? nodes.size() : 0;
        int edgeCount = edges != null ? edges.size() : 0;
        int flowCount = demands != null ? demands.size() : 0;

        if (nodeCount == 0 && flowCount == 0) {
            return FabricSnapshot.EMPTY;
        }

        // Index nodes and compute intra-column ToR backplane capacities.
        Map<Integer, Integer> nodeIdToIdx = new HashMap<>(Math.max(16, nodeCount * 2));
        int maxColIdx = -1;
        for (int i = 0; i < nodeCount; i++) {
            FabricNode node = nodes.get(i);
            if (nodeIdToIdx.putIfAbsent(node.nodeId(), i) != null) {
                throw new IllegalArgumentException("Duplicate FabricNode id: " + node.nodeId());
            }
            if (node.rackColumnIndex() > maxColIdx) {
                maxColIdx = node.rackColumnIndex();
            }
        }
        for (int i = 0; i < flowCount; i++) {
            FabricFlowDemand d = demands.get(i);
            if (d.srcColIdx() > maxColIdx) {
                maxColIdx = d.srcColIdx();
            }
            if (d.dstColIdx() > maxColIdx) {
                maxColIdx = d.dstColIdx();
            }
        }

        long[] intraColumnBackplaneMbps = maxColIdx >= 0 ? new long[maxColIdx + 1] : new long[0];
        for (int i = 0; i < nodeCount; i++) {
            FabricNode node = nodes.get(i);
            int col = node.rackColumnIndex();
            if (col >= 0) {
                intraColumnBackplaneMbps[col] = satAdd(intraColumnBackplaneMbps[col], node.backplaneMbps());
            }
        }

        // Build adjacency list and initial constraint capacities:
        // [0 .. edgeCount-1] = LAG edges, [edgeCount .. edgeCount+nodeCount-1] = L3 routers,
        // [edgeCount+nodeCount ..] = per-(routerIdx, srcVlan, dstVlan) ACL route bandwidth caps.
        List<List<AdjEdge>> adj = new ArrayList<>(nodeCount);
        for (int i = 0; i < nodeCount; i++) {
            adj.add(new ArrayList<>());
        }

        long[] edgeCapacityMbps = new long[edgeCount];
        int baseConstraintCount = edgeCount + nodeCount;
        List<Double> routeCapList = new ArrayList<>();
        Map<String, Integer> routeCapIndex = new HashMap<>();

        double[] baseRemainingCap = new double[baseConstraintCount];

        for (int e = 0; e < edgeCount; e++) {
            AggregatedLinkEdge edge = edges.get(e);
            long cap = edge.effectiveMbps();
            edgeCapacityMbps[e] = cap;
            baseRemainingCap[e] = (double) cap;
            if (cap <= 0L) {
                continue;
            }
            Integer aIdx = nodeIdToIdx.get(edge.nodeA());
            Integer bIdx = nodeIdToIdx.get(edge.nodeB());
            if (aIdx == null || bIdx == null) {
                continue;
            }
            adj.get(aIdx).add(new AdjEdge(e, bIdx));
            adj.get(bIdx).add(new AdjEdge(e, aIdx));
        }

        for (int n = 0; n < nodeCount; n++) {
            FabricNode node = nodes.get(n);
            baseRemainingCap[edgeCount + n] = node.isL3Router() ? (double) node.l3ThroughputMbps() : 0.0;
        }

        // Compute ECMP-DAG load fractions w_{f,c} for each flow.
        long[] demandMbps = new long[flowCount];
        long[] allocatedMbps = new long[flowCount];
        boolean[] frozen = new boolean[flowCount];
        FlowConstraintWeights[] flowWeights = new FlowConstraintWeights[flowCount];
        PrimitiveLong2LongMap.Builder aclDeniedBuilder = PrimitiveLong2LongMap.builder(Math.max(4, flowCount));

        for (int f = 0; f < flowCount; f++) {
            FabricFlowDemand d = demands.get(f);
            demandMbps[f] = d.demandMbps();

            if (d.demandMbps() == 0L) {
                frozen[f] = true;
                allocatedMbps[f] = 0L;
                flowWeights[f] = FlowConstraintWeights.NONE;
                continue;
            }

            // Same-column East-West same-VLAN traffic uses ToR backplane directly with 0 uplink load.
            if (d.isIntraVlan() && d.isIntraColumn()) {
                long backplane = d.srcColIdx() < intraColumnBackplaneMbps.length
                        ? intraColumnBackplaneMbps[d.srcColIdx()]
                        : 0L;
                frozen[f] = true;
                allocatedMbps[f] = Math.min(d.demandMbps(), backplane);
                flowWeights[f] = FlowConstraintWeights.NONE;
                continue;
            }

            Integer srcIdxObj = nodeIdToIdx.get(d.srcNodeId());
            Integer dstIdxObj = nodeIdToIdx.get(d.dstNodeId());
            if (srcIdxObj == null || dstIdxObj == null) {
                frozen[f] = true;
                allocatedMbps[f] = 0L;
                flowWeights[f] = FlowConstraintWeights.NONE;
                continue;
            }
            int srcIdx = srcIdxObj;
            int dstIdx = dstIdxObj;

            if (d.isIntraVlan()) {
                if (srcIdx == dstIdx) {
                    int col = nodes.get(srcIdx).rackColumnIndex();
                    long backplane = (col >= 0 && col < intraColumnBackplaneMbps.length)
                            ? intraColumnBackplaneMbps[col]
                            : nodes.get(srcIdx).backplaneMbps();
                    frozen[f] = true;
                    allocatedMbps[f] = Math.min(d.demandMbps(), backplane);
                    flowWeights[f] = FlowConstraintWeights.NONE;
                } else {
                    FlowConstraintWeights w = computeIntraVlanEcmpWeights(nodeCount, adj, srcIdx, dstIdx);
                    if (w == null) {
                        frozen[f] = true;
                        allocatedMbps[f] = 0L;
                        flowWeights[f] = FlowConstraintWeights.NONE;
                    } else {
                        flowWeights[f] = w;
                    }
                }
            } else {
                FlowConstraintWeights w = computeInterVlanEcmpWeights(
                        nodes, adj, edgeCount, srcIdx, dstIdx, d.srcVlan(), d.dstVlan(), false
                );
                if (w == null) {
                    frozen[f] = true;
                    allocatedMbps[f] = 0L;
                    flowWeights[f] = FlowConstraintWeights.NONE;
                    // Check whether a physical path over any L3 router exists ignoring ACLs.
                    if (computeInterVlanEcmpWeights(nodes, adj, edgeCount, srcIdx, dstIdx, d.srcVlan(), d.dstVlan(), true) != null) {
                        aclDeniedBuilder.put(
                                FabricSnapshot.packInterVlanKey(d.srcColIdx(), d.dstColIdx(), d.srcVlan(), d.dstVlan()),
                                1L
                        );
                    }
                } else {
                    flowWeights[f] = appendPerRouteCapConstraints(
                            w, nodes, edgeCount, baseConstraintCount, d.srcVlan(), d.dstVlan(),
                            routeCapIndex, routeCapList
                    );
                }
            }
        }

        int routeCapCount = routeCapList.size();
        int constraintCount = baseConstraintCount + routeCapCount;
        double[] remainingCap = new double[constraintCount];
        System.arraycopy(baseRemainingCap, 0, remainingCap, 0, baseConstraintCount);
        for (int i = 0; i < routeCapCount; i++) {
            remainingCap[baseConstraintCount + i] = routeCapList.get(i);
        }

        // Progressive water-filling (max-min proportional fairness).
        double[] offeredLoad = new double[constraintCount];
        while (true) {
            int unfrozenCount = 0;
            Arrays.fill(offeredLoad, 0.0);

            for (int f = 0; f < flowCount; f++) {
                if (frozen[f]) {
                    continue;
                }
                FlowConstraintWeights fw = flowWeights[f];
                if (fw.constraintIndices.length == 0) {
                    frozen[f] = true;
                    allocatedMbps[f] = demandMbps[f];
                    continue;
                }
                unfrozenCount++;
                double dem = (double) demandMbps[f];
                for (int i = 0; i < fw.constraintIndices.length; i++) {
                    offeredLoad[fw.constraintIndices[i]] += dem * fw.weights[i];
                }
            }

            if (unfrozenCount == 0) {
                break;
            }

            // Immediately freeze flows touching any exhausted constraint (remainingCap <= 0).
            boolean frozeZeroCap = false;
            for (int c = 0; c < constraintCount; c++) {
                if (offeredLoad[c] > EPS && remainingCap[c] <= 0.0) {
                    for (int f = 0; f < flowCount; f++) {
                        if (!frozen[f] && weightOnConstraint(flowWeights[f], c) > 0.0) {
                            frozen[f] = true;
                            allocatedMbps[f] = 0L;
                        }
                    }
                    frozeZeroCap = true;
                }
            }
            if (frozeZeroCap) {
                continue;
            }

            // Find the most congested bottleneck constraint c* = argmax R_c.
            int bottleneck = -1;
            double maxRatio = 0.0;
            for (int c = 0; c < constraintCount; c++) {
                if (offeredLoad[c] > EPS) {
                    double ratio = offeredLoad[c] / remainingCap[c];
                    if (ratio > maxRatio) {
                        maxRatio = ratio;
                        bottleneck = c;
                    }
                }
            }

            if (bottleneck < 0 || maxRatio <= 1.0 + EPS) {
                for (int f = 0; f < flowCount; f++) {
                    if (!frozen[f]) {
                        frozen[f] = true;
                        allocatedMbps[f] = demandMbps[f];
                    }
                }
                break;
            }

            double bnCap = remainingCap[bottleneck];
            double bnOffered = offeredLoad[bottleneck];

            for (int f = 0; f < flowCount; f++) {
                if (frozen[f]) {
                    continue;
                }
                FlowConstraintWeights fw = flowWeights[f];
                if (weightOnConstraint(fw, bottleneck) <= 0.0) {
                    continue;
                }
                double scaled = ((double) demandMbps[f] / bnOffered) * bnCap;
                long alloc = (long) Math.floor(scaled + EPS);
                if (alloc < 0L) {
                    alloc = 0L;
                } else if (alloc > demandMbps[f]) {
                    alloc = demandMbps[f];
                }
                frozen[f] = true;
                allocatedMbps[f] = alloc;

                double allocD = (double) alloc;
                for (int i = 0; i < fw.constraintIndices.length; i++) {
                    int c = fw.constraintIndices[i];
                    double rem = remainingCap[c] - allocD * fw.weights[i];
                    remainingCap[c] = rem > 0.0 ? rem : 0.0;
                }
            }
        }

        // Aggregate edge utilization telemetry, L3 router load, and snapshot lookup maps.
        double[] edgeLoad = new double[edgeCount];
        double[] routerL3Load = new double[nodeCount];
        long totalAllocatedMbps = 0L;
        PrimitiveLong2LongMap.Builder intraBuilder = PrimitiveLong2LongMap.builder(Math.max(4, flowCount));
        PrimitiveLong2LongMap.Builder interBuilder = PrimitiveLong2LongMap.builder(Math.max(4, flowCount));
        PrimitiveLong2LongMap.Builder routerLoadBuilder = PrimitiveLong2LongMap.builder(Math.max(4, nodeCount));

        for (int f = 0; f < flowCount; f++) {
            long alloc = allocatedMbps[f];
            totalAllocatedMbps = satAdd(totalAllocatedMbps, alloc);

            FlowConstraintWeights fw = flowWeights[f];
            if (alloc > 0L) {
                double allocD = (double) alloc;
                for (int i = 0; i < fw.constraintIndices.length; i++) {
                    int c = fw.constraintIndices[i];
                    if (c < edgeCount) {
                        edgeLoad[c] += allocD * fw.weights[i];
                    } else if (c < baseConstraintCount) {
                        routerL3Load[c - edgeCount] += allocD * fw.weights[i];
                    }
                }
            }

            FabricFlowDemand d = demands.get(f);
            if (d.isIntraVlan()) {
                if (!d.isIntraColumn()) {
                    intraBuilder.addTo(
                            FabricSnapshot.packKey(d.srcColIdx(), d.dstColIdx(), d.srcVlan()),
                            alloc
                    );
                }
            } else {
                interBuilder.addTo(
                        FabricSnapshot.packInterVlanKey(d.srcColIdx(), d.dstColIdx(), d.srcVlan(), d.dstVlan()),
                        alloc
                );
            }
        }

        long[] edgeUtilizationMbps = new long[edgeCount];
        for (int e = 0; e < edgeCount; e++) {
            long used = Math.round(edgeLoad[e]);
            if (used > edgeCapacityMbps[e]) {
                used = edgeCapacityMbps[e];
            }
            edgeUtilizationMbps[e] = used;
        }

        for (int n = 0; n < nodeCount; n++) {
            FabricNode node = nodes.get(n);
            if (node.isL3Router() && routerL3Load[n] > 0.0) {
                long used = Math.round(routerL3Load[n]);
                if (used > node.l3ThroughputMbps()) {
                    used = node.l3ThroughputMbps();
                }
                routerLoadBuilder.put(node.nodeId(), used);
            }
        }

        return new FabricSnapshot(
                intraBuilder.build(),
                interBuilder.build(),
                intraColumnBackplaneMbps,
                edgeUtilizationMbps,
                edgeCapacityMbps,
                totalAllocatedMbps,
                flowCount,
                aclDeniedBuilder.build(),
                routerLoadBuilder.build()
        );
    }

    private static FlowConstraintWeights appendPerRouteCapConstraints(
            FlowConstraintWeights base,
            List<FabricNode> nodes,
            int edgeCount,
            int baseConstraintCount,
            int srcVlan,
            int dstVlan,
            Map<String, Integer> routeCapIndex,
            List<Double> routeCapList
    ) {
        int[] baseIdx = base.constraintIndices;
        double[] baseWeights = base.weights;
        int extraCount = 0;
        for (int i = 0; i < baseIdx.length; i++) {
            int c = baseIdx[i];
            if (c >= edgeCount && c < baseConstraintCount) {
                int nodeIdx = c - edgeCount;
                FabricNode node = nodes.get(nodeIdx);
                long routeCap = node.resolveInterVlanRouteCapMbps(srcVlan, dstVlan);
                if (routeCap > 0L && routeCap < node.l3ThroughputMbps()) {
                    extraCount++;
                }
            }
        }
        if (extraCount == 0) {
            return base;
        }
        int[] nextIdx = Arrays.copyOf(baseIdx, baseIdx.length + extraCount);
        double[] nextWeights = Arrays.copyOf(baseWeights, baseWeights.length + extraCount);
        int write = baseIdx.length;
        for (int i = 0; i < baseIdx.length; i++) {
            int c = baseIdx[i];
            if (c >= edgeCount && c < baseConstraintCount) {
                int nodeIdx = c - edgeCount;
                FabricNode node = nodes.get(nodeIdx);
                long routeCap = node.resolveInterVlanRouteCapMbps(srcVlan, dstVlan);
                if (routeCap > 0L && routeCap < node.l3ThroughputMbps()) {
                    String key = nodeIdx + ":" + srcVlan + ":" + dstVlan;
                    Integer existing = routeCapIndex.get(key);
                    int constraintIdx;
                    if (existing != null) {
                        constraintIdx = existing;
                    } else {
                        constraintIdx = baseConstraintCount + routeCapList.size();
                        routeCapList.add((double) routeCap);
                        routeCapIndex.put(key, constraintIdx);
                    }
                    nextIdx[write] = constraintIdx;
                    nextWeights[write] = baseWeights[i];
                    write++;
                }
            }
        }
        return new FlowConstraintWeights(nextIdx, nextWeights);
    }

    private static FlowConstraintWeights computeIntraVlanEcmpWeights(
            int nodeCount,
            List<List<AdjEdge>> adj,
            int srcIdx,
            int dstIdx
    ) {
        int[] dist = new int[nodeCount];
        Arrays.fill(dist, INF);
        dist[srcIdx] = 0;

        ArrayDeque<Integer> queue = new ArrayDeque<>();
        queue.add(srcIdx);

        while (!queue.isEmpty()) {
            int u = queue.poll();
            int nextDist = dist[u] + 1;
            if (dist[dstIdx] != INF && nextDist > dist[dstIdx]) {
                continue;
            }
            List<AdjEdge> neighbors = adj.get(u);
            for (int i = 0; i < neighbors.size(); i++) {
                int v = neighbors.get(i).neighborNodeIdx();
                if (dist[v] == INF) {
                    dist[v] = nextDist;
                    queue.add(v);
                }
            }
        }

        int targetDist = dist[dstIdx];
        if (targetDist == INF) {
            return null;
        }

        // Backward walk to identify nodes that lie on at least one shortest path to dstIdx.
        boolean[] canReachDst = new boolean[nodeCount];
        canReachDst[dstIdx] = true;
        queue.clear();
        queue.add(dstIdx);
        while (!queue.isEmpty()) {
            int v = queue.poll();
            int prevDist = dist[v] - 1;
            if (prevDist < 0) {
                continue;
            }
            List<AdjEdge> neighbors = adj.get(v);
            for (int i = 0; i < neighbors.size(); i++) {
                int u = neighbors.get(i).neighborNodeIdx();
                if (!canReachDst[u] && dist[u] == prevDist) {
                    canReachDst[u] = true;
                    queue.add(u);
                }
            }
        }

        // Bucket nodes by distance for deterministic forward unit-flow splitting.
        List<List<Integer>> layers = new ArrayList<>(targetDist);
        for (int d = 0; d < targetDist; d++) {
            layers.add(new ArrayList<>());
        }
        for (int u = 0; u < nodeCount; u++) {
            if (canReachDst[u] && dist[u] < targetDist) {
                layers.get(dist[u]).add(u);
            }
        }

        double[] nodeFlow = new double[nodeCount];
        nodeFlow[srcIdx] = 1.0;
        Map<Integer, Double> weightAccum = new HashMap<>();

        for (int d = 0; d < targetDist; d++) {
            List<Integer> layer = layers.get(d);
            for (int i = 0; i < layer.size(); i++) {
                int u = layer.get(i);
                double flow = nodeFlow[u];
                if (flow <= 0.0) {
                    continue;
                }
                List<AdjEdge> neighbors = adj.get(u);
                int outDeg = 0;
                for (int j = 0; j < neighbors.size(); j++) {
                    int v = neighbors.get(j).neighborNodeIdx();
                    if (canReachDst[v] && dist[v] == d + 1) {
                        outDeg++;
                    }
                }
                if (outDeg == 0) {
                    continue;
                }
                double share = flow / (double) outDeg;
                for (int j = 0; j < neighbors.size(); j++) {
                    AdjEdge ae = neighbors.get(j);
                    int v = ae.neighborNodeIdx();
                    if (canReachDst[v] && dist[v] == d + 1) {
                        nodeFlow[v] += share;
                        weightAccum.merge(ae.edgeIndex(), share, Double::sum);
                    }
                }
            }
        }

        return toConstraintWeights(weightAccum);
    }

    private static FlowConstraintWeights computeInterVlanEcmpWeights(
            List<FabricNode> nodes,
            List<List<AdjEdge>> adj,
            int edgeCount,
            int srcIdx,
            int dstIdx,
            int srcVlan,
            int dstVlan,
            boolean ignoreAcl
    ) {
        int nodeCount = nodes.size();
        int stateCount = nodeCount * 2;
        boolean[] canRoute = new boolean[nodeCount];
        for (int i = 0; i < nodeCount; i++) {
            FabricNode n = nodes.get(i);
            canRoute[i] = n.isL3Router()
                    && n.l3ThroughputMbps() > 0L
                    && (ignoreAcl || n.allowsInterVlan(srcVlan, dstVlan));
        }

        int startState = canRoute[srcIdx] ? (srcIdx * 2 + 1) : (srcIdx * 2);
        int targetState = dstIdx * 2 + 1;

        if (startState == targetState) {
            return new FlowConstraintWeights(new int[]{edgeCount + srcIdx}, new double[]{1.0});
        }

        int[] dist = new int[stateCount];
        Arrays.fill(dist, INF);
        dist[startState] = 0;

        List<List<StateTransition>> preds = new ArrayList<>(stateCount);
        for (int s = 0; s < stateCount; s++) {
            preds.add(new ArrayList<>());
        }

        ArrayDeque<Integer> queue = new ArrayDeque<>();
        queue.add(startState);

        while (!queue.isEmpty()) {
            int curr = queue.poll();
            int currDist = dist[curr];
            int nextDist = currDist + 1;
            if (dist[targetState] != INF && nextDist > dist[targetState]) {
                continue;
            }
            int u = curr >>> 1;
            int crossed = curr & 1;

            List<AdjEdge> neighbors = adj.get(u);
            for (int i = 0; i < neighbors.size(); i++) {
                AdjEdge ae = neighbors.get(i);
                int v = ae.neighborNodeIdx();
                int nextCrossed;
                int l3NodeIdx;
                if (crossed == 1) {
                    nextCrossed = 1;
                    l3NodeIdx = -1;
                } else if (canRoute[v]) {
                    nextCrossed = 1;
                    l3NodeIdx = v;
                } else {
                    nextCrossed = 0;
                    l3NodeIdx = -1;
                }
                int nextState = v * 2 + nextCrossed;
                if (dist[nextState] == INF) {
                    dist[nextState] = nextDist;
                    queue.add(nextState);
                    preds.get(nextState).add(new StateTransition(curr, nextState, ae.edgeIndex(), l3NodeIdx));
                } else if (dist[nextState] == nextDist) {
                    preds.get(nextState).add(new StateTransition(curr, nextState, ae.edgeIndex(), l3NodeIdx));
                }
            }
        }

        int targetDist = dist[targetState];
        if (targetDist == INF) {
            return null;
        }

        // Backward walk over equal-cost transitions to keep only shortest-path DAG edges.
        boolean[] canReachTarget = new boolean[stateCount];
        canReachTarget[targetState] = true;
        List<List<StateTransition>> dagOut = new ArrayList<>(stateCount);
        for (int s = 0; s < stateCount; s++) {
            dagOut.add(new ArrayList<>());
        }

        queue.clear();
        queue.add(targetState);
        while (!queue.isEmpty()) {
            int s = queue.poll();
            List<StateTransition> incoming = preds.get(s);
            for (int i = 0; i < incoming.size(); i++) {
                StateTransition t = incoming.get(i);
                dagOut.get(t.fromState()).add(t);
                if (!canReachTarget[t.fromState()]) {
                    canReachTarget[t.fromState()] = true;
                    queue.add(t.fromState());
                }
            }
        }

        List<List<Integer>> layers = new ArrayList<>(targetDist);
        for (int d = 0; d < targetDist; d++) {
            layers.add(new ArrayList<>());
        }
        for (int s = 0; s < stateCount; s++) {
            if (canReachTarget[s] && dist[s] < targetDist) {
                layers.get(dist[s]).add(s);
            }
        }

        double[] stateFlow = new double[stateCount];
        stateFlow[startState] = 1.0;
        Map<Integer, Double> weightAccum = new HashMap<>();

        // If the source node itself performed the L3 routing step, charge its L3 engine.
        if (canRoute[srcIdx]) {
            weightAccum.merge(edgeCount + srcIdx, 1.0, Double::sum);
        }

        for (int d = 0; d < targetDist; d++) {
            List<Integer> layer = layers.get(d);
            for (int i = 0; i < layer.size(); i++) {
                int s = layer.get(i);
                double flow = stateFlow[s];
                if (flow <= 0.0) {
                    continue;
                }
                List<StateTransition> out = dagOut.get(s);
                if (out.isEmpty()) {
                    continue;
                }
                double share = flow / (double) out.size();
                for (int j = 0; j < out.size(); j++) {
                    StateTransition t = out.get(j);
                    stateFlow[t.toState()] += share;
                    weightAccum.merge(t.edgeIndex(), share, Double::sum);
                    if (t.l3NodeIdx() >= 0) {
                        weightAccum.merge(edgeCount + t.l3NodeIdx(), share, Double::sum);
                    }
                }
            }
        }

        return toConstraintWeights(weightAccum);
    }

    private static FlowConstraintWeights toConstraintWeights(Map<Integer, Double> weightAccum) {
        int size = weightAccum.size();
        if (size == 0) {
            return FlowConstraintWeights.NONE;
        }
        int[] indices = new int[size];
        double[] weights = new double[size];
        int pos = 0;
        for (Map.Entry<Integer, Double> entry : weightAccum.entrySet()) {
            indices[pos] = entry.getKey();
            weights[pos] = entry.getValue();
            pos++;
        }
        return new FlowConstraintWeights(indices, weights);
    }

    private static double weightOnConstraint(FlowConstraintWeights fw, int constraintIdx) {
        int[] indices = fw.constraintIndices;
        for (int i = 0; i < indices.length; i++) {
            if (indices[i] == constraintIdx) {
                return fw.weights[i];
            }
        }
        return 0.0;
    }

    private static long satAdd(long a, long b) {
        long r = a + b;
        if (((a ^ r) & (b ^ r)) < 0L) {
            return Long.MAX_VALUE;
        }
        return r;
    }
}
