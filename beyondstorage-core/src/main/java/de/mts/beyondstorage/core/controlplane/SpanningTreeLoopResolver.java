package de.mts.beyondstorage.core.controlplane;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Pure event-driven IEEE 802.1D/RSTP root-bridge election and loop prevention resolver.
 *
 * <p>For each connected component of {@link DeviceRole#SWITCH} nodes, the lowest
 * {@code deviceNodeId} is elected root bridge. Compatible non-zero LAG bundles between the same
 * switch pair are treated as a single logical link so member strands are never split by STP.
 * Redundant non-LAG switch-to-switch links are marked for {@link PortOperationalStatus#STP_ALTERNATE_BLOCKING}
 * and automatically promoted back to forwarding when an active tree link breaks or is admin-down.</p>
 */
public final class SpanningTreeLoopResolver {
    private static final long COST_NUMERATOR = 1_000_000_000L;

    private SpanningTreeLoopResolver() {
    }

    /**
     * Immutable STP resolution result.
     */
    public record Resolution(
            Map<Long, Long> rootBridgeBySwitchId,
            Set<Long> forwardingLinkIds,
            Set<Long> blockedLinkIds
    ) {
        public Resolution {
            rootBridgeBySwitchId = (rootBridgeBySwitchId == null || rootBridgeBySwitchId.isEmpty())
                    ? Map.of()
                    : Collections.unmodifiableMap(new LinkedHashMap<>(rootBridgeBySwitchId));
            forwardingLinkIds = (forwardingLinkIds == null || forwardingLinkIds.isEmpty())
                    ? Set.of()
                    : Collections.unmodifiableSet(new LinkedHashSet<>(forwardingLinkIds));
            blockedLinkIds = (blockedLinkIds == null || blockedLinkIds.isEmpty())
                    ? Set.of()
                    : Collections.unmodifiableSet(new LinkedHashSet<>(blockedLinkIds));
        }
    }

    private static final class LogicalEdge {
        final long switchA;
        final long switchB;
        final int lagKeyA;
        final int lagKeyB;
        final long minLinkId;
        final long totalMbps;
        final List<Long> linkIds = new ArrayList<>();

        LogicalEdge(long switchA, long switchB, int lagKeyA, int lagKeyB, long firstLinkId, long firstMbps) {
            this.switchA = switchA;
            this.switchB = switchB;
            this.lagKeyA = lagKeyA;
            this.lagKeyB = lagKeyB;
            this.minLinkId = firstLinkId;
            this.totalMbps = firstMbps;
            this.linkIds.add(firstLinkId);
        }

        LogicalEdge withMember(long linkId, long mbps) {
            long newTotal = this.totalMbps + mbps;
            long clampedTotal = newTotal < this.totalMbps ? Long.MAX_VALUE : newTotal;
            LogicalEdge copy = new LogicalEdge(
                    this.switchA,
                    this.switchB,
                    this.lagKeyA,
                    this.lagKeyB,
                    Math.min(this.minLinkId, linkId),
                    clampedTotal
            );
            copy.linkIds.clear();
            copy.linkIds.addAll(this.linkIds);
            copy.linkIds.add(linkId);
            return copy;
        }

        long other(long nodeId) {
            return nodeId == this.switchA ? this.switchB : this.switchA;
        }

        long pathCost() {
            return Math.max(1L, COST_NUMERATOR / Math.max(1L, this.totalMbps));
        }
    }

    private record BundleKey(long switchA, long switchB, int lagA, int lagB) {
    }

    private record QueueState(
            long nodeId,
            long rootCost,
            int hops,
            long parentNodeId,
            LogicalEdge incomingEdge
    ) implements Comparable<QueueState> {
        @Override
        public int compareTo(QueueState other) {
            int cmp = Long.compare(this.rootCost, other.rootCost);
            if (cmp != 0) {
                return cmp;
            }
            cmp = Integer.compare(this.hops, other.hops);
            if (cmp != 0) {
                return cmp;
            }
            cmp = Long.compare(this.parentNodeId, other.parentNodeId);
            if (cmp != 0) {
                return cmp;
            }
            long thisEdgeId = this.incomingEdge == null ? Long.MIN_VALUE : this.incomingEdge.minLinkId;
            long otherEdgeId = other.incomingEdge == null ? Long.MIN_VALUE : other.incomingEdge.minLinkId;
            return Long.compare(thisEdgeId, otherEdgeId);
        }
    }

    /**
     * Convenience helper returning only the set of blocked redundant switch-to-switch link IDs.
     */
    public static Set<Long> findBlockedLinks(
            List<ControlPlaneDevice> devices,
            List<PhysicalPortLink> candidateLinks,
            Map<PortEndpoint, SwitchPortConfig> portConfigs
    ) {
        return resolve(devices, candidateLinks, portConfigs).blockedLinkIds();
    }

    /**
     * Resolves IEEE 802.1D/RSTP spanning trees for all connected components of {@link DeviceRole#SWITCH}
     * devices connected by {@code candidateLinks}.
     */
    public static Resolution resolve(
            List<ControlPlaneDevice> devices,
            List<PhysicalPortLink> candidateLinks,
            Map<PortEndpoint, SwitchPortConfig> portConfigs
    ) {
        if (devices == null || devices.isEmpty()) {
            return new Resolution(Map.of(), Set.of(), Set.of());
        }

        Map<Long, ControlPlaneDevice> switches = new LinkedHashMap<>();
        for (ControlPlaneDevice device : devices) {
            if (device != null && device.role() == DeviceRole.SWITCH) {
                switches.put(device.deviceNodeId(), device);
            }
        }
        if (switches.isEmpty()) {
            return new Resolution(Map.of(), Set.of(), Set.of());
        }

        Map<PortEndpoint, SwitchPortConfig> configs = (portConfigs == null) ? Map.of() : portConfigs;

        // Group switch-to-switch links into logical edges (compatible LAG bundles stay united).
        List<LogicalEdge> logicalEdges = new ArrayList<>();
        Map<BundleKey, Integer> lagEdgeIndex = new HashMap<>();

        List<PhysicalPortLink> sortedLinks = new ArrayList<>();
        if (candidateLinks != null) {
            for (PhysicalPortLink link : candidateLinks) {
                if (link == null || !link.physicalMediaIntact()) {
                    continue;
                }
                long devA = link.endpointA().deviceNodeId();
                long devB = link.endpointB().deviceNodeId();
                if (devA == devB || !switches.containsKey(devA) || !switches.containsKey(devB)) {
                    continue;
                }
                SwitchPortConfig cfgA = configs.get(link.endpointA());
                SwitchPortConfig cfgB = configs.get(link.endpointB());
                if ((cfgA != null && !cfgA.adminEnabled()) || (cfgB != null && !cfgB.adminEnabled())) {
                    continue;
                }
                sortedLinks.add(link);
            }
        }
        sortedLinks.sort(Comparator.comparingLong(PhysicalPortLink::linkId));

        for (PhysicalPortLink link : sortedLinks) {
            PortEndpoint epA = link.endpointA();
            PortEndpoint epB = link.endpointB();
            long swA;
            long swB;
            int lagA;
            int lagB;
            SwitchPortConfig cfgA = configs.get(epA);
            SwitchPortConfig cfgB = configs.get(epB);
            if (epA.deviceNodeId() < epB.deviceNodeId()) {
                swA = epA.deviceNodeId();
                swB = epB.deviceNodeId();
                lagA = cfgA == null ? 0 : cfgA.lagGroupId();
                lagB = cfgB == null ? 0 : cfgB.lagGroupId();
            } else {
                swA = epB.deviceNodeId();
                swB = epA.deviceNodeId();
                lagA = cfgB == null ? 0 : cfgB.lagGroupId();
                lagB = cfgA == null ? 0 : cfgA.lagGroupId();
            }

            long linkMbps = Math.max(1L, link.negotiatedMbps());
            if (lagA > 0 && lagB > 0) {
                BundleKey bundleKey = new BundleKey(swA, swB, lagA, lagB);
                Integer existingIdx = lagEdgeIndex.get(bundleKey);
                if (existingIdx != null) {
                    LogicalEdge updated = logicalEdges.get(existingIdx).withMember(link.linkId(), linkMbps);
                    logicalEdges.set(existingIdx, updated);
                    continue;
                }
                lagEdgeIndex.put(bundleKey, logicalEdges.size());
            }
            logicalEdges.add(new LogicalEdge(swA, swB, lagA, lagB, link.linkId(), linkMbps));
        }

        Map<Long, List<LogicalEdge>> adjacency = new LinkedHashMap<>();
        for (Long switchId : switches.keySet()) {
            adjacency.put(switchId, new ArrayList<>());
        }
        for (LogicalEdge edge : logicalEdges) {
            adjacency.get(edge.switchA).add(edge);
            adjacency.get(edge.switchB).add(edge);
        }

        Map<Long, Long> rootBridgeBySwitch = new LinkedHashMap<>();
        Set<LogicalEdge> treeEdges = new HashSet<>();
        Set<Long> visitedComponents = new HashSet<>();

        List<Long> sortedSwitchIds = new ArrayList<>(switches.keySet());
        Collections.sort(sortedSwitchIds);

        for (Long seedId : sortedSwitchIds) {
            if (!visitedComponents.add(seedId)) {
                continue;
            }
            // Discover connected component and elect lowest deviceNodeId as root bridge.
            List<Long> component = new ArrayList<>();
            Deque<Long> stack = new ArrayDeque<>();
            stack.push(seedId);
            long rootBridgeId = seedId;
            while (!stack.isEmpty()) {
                long current = stack.pop();
                component.add(current);
                if (current < rootBridgeId) {
                    rootBridgeId = current;
                }
                for (LogicalEdge edge : adjacency.get(current)) {
                    long next = edge.other(current);
                    if (visitedComponents.add(next)) {
                        stack.push(next);
                    }
                }
            }

            for (Long swId : component) {
                rootBridgeBySwitch.put(swId, rootBridgeId);
            }

            if (component.size() <= 1) {
                continue;
            }

            // Build shortest-path spanning tree rooted at rootBridgeId.
            PriorityQueue<QueueState> pq = new PriorityQueue<>();
            Set<Long> settled = new HashSet<>();
            pq.add(new QueueState(rootBridgeId, 0L, 0, Long.MIN_VALUE, null));

            while (!pq.isEmpty()) {
                QueueState state = pq.poll();
                if (!settled.add(state.nodeId)) {
                    continue;
                }
                if (state.incomingEdge != null) {
                    treeEdges.add(state.incomingEdge);
                }
                for (LogicalEdge edge : adjacency.get(state.nodeId)) {
                    long next = edge.other(state.nodeId);
                    if (settled.contains(next)) {
                        continue;
                    }
                    long edgeCost = edge.pathCost();
                    long nextCost = state.rootCost + edgeCost;
                    if (nextCost < state.rootCost) {
                        nextCost = Long.MAX_VALUE;
                    }
                    pq.add(new QueueState(next, nextCost, state.hops + 1, state.nodeId, edge));
                }
            }
        }

        Set<Long> forwardingLinkIds = new LinkedHashSet<>();
        Set<Long> blockedLinkIds = new LinkedHashSet<>();
        for (LogicalEdge edge : logicalEdges) {
            if (treeEdges.contains(edge)) {
                forwardingLinkIds.addAll(edge.linkIds);
            } else {
                blockedLinkIds.addAll(edge.linkIds);
            }
        }

        return new Resolution(rootBridgeBySwitch, forwardingLinkIds, blockedLinkIds);
    }
}
