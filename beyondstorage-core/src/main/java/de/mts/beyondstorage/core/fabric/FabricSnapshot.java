package de.mts.beyondstorage.core.fabric;

/**
 * Immutable zero-allocation lookup snapshot emitted by {@link EcmpFabricSolver}.
 *
 * <p>All lookup methods execute in O(1) time with 0 heap allocations so tick loops can
 * enforce fabric bandwidth limits without triggering GC pressure.</p>
 */
public final class FabricSnapshot {
    private static final long[] EMPTY_LONGS = new long[0];

    public static final FabricSnapshot EMPTY = new FabricSnapshot(
            PrimitiveLong2LongMap.EMPTY,
            PrimitiveLong2LongMap.EMPTY,
            EMPTY_LONGS,
            EMPTY_LONGS,
            EMPTY_LONGS,
            0L,
            0,
            PrimitiveLong2LongMap.EMPTY,
            PrimitiveLong2LongMap.EMPTY
    );

    private final PrimitiveLong2LongMap intraVlanMbps;
    private final PrimitiveLong2LongMap interVlanMbps;
    private final long[] intraColumnBackplaneMbps;
    private final long[] edgeUtilizationMbps;
    private final long[] edgeCapacityMbps;
    private final long totalAllocatedMbps;
    private final int flowCount;
    private final double maxEdgeUtilization;
    private final PrimitiveLong2LongMap aclDeniedFlows;
    private final PrimitiveLong2LongMap routerAllocatedL3Mbps;

    public FabricSnapshot(
            PrimitiveLong2LongMap intraVlanMbps,
            PrimitiveLong2LongMap interVlanMbps,
            long[] intraColumnBackplaneMbps,
            long[] edgeUtilizationMbps,
            long[] edgeCapacityMbps,
            long totalAllocatedMbps,
            int flowCount
    ) {
        this(
                intraVlanMbps,
                interVlanMbps,
                intraColumnBackplaneMbps,
                edgeUtilizationMbps,
                edgeCapacityMbps,
                totalAllocatedMbps,
                flowCount,
                PrimitiveLong2LongMap.EMPTY,
                PrimitiveLong2LongMap.EMPTY
        );
    }

    public FabricSnapshot(
            PrimitiveLong2LongMap intraVlanMbps,
            PrimitiveLong2LongMap interVlanMbps,
            long[] intraColumnBackplaneMbps,
            long[] edgeUtilizationMbps,
            long[] edgeCapacityMbps,
            long totalAllocatedMbps,
            int flowCount,
            PrimitiveLong2LongMap aclDeniedFlows,
            PrimitiveLong2LongMap routerAllocatedL3Mbps
    ) {
        this.intraVlanMbps = intraVlanMbps != null ? intraVlanMbps : PrimitiveLong2LongMap.EMPTY;
        this.interVlanMbps = interVlanMbps != null ? interVlanMbps : PrimitiveLong2LongMap.EMPTY;
        this.intraColumnBackplaneMbps = intraColumnBackplaneMbps != null && intraColumnBackplaneMbps.length > 0
                ? intraColumnBackplaneMbps.clone()
                : EMPTY_LONGS;
        this.edgeUtilizationMbps = edgeUtilizationMbps != null && edgeUtilizationMbps.length > 0
                ? edgeUtilizationMbps.clone()
                : EMPTY_LONGS;
        this.edgeCapacityMbps = edgeCapacityMbps != null && edgeCapacityMbps.length > 0
                ? edgeCapacityMbps.clone()
                : EMPTY_LONGS;
        this.totalAllocatedMbps = totalAllocatedMbps;
        this.flowCount = flowCount;
        this.maxEdgeUtilization = computeMaxEdgeUtilization(this.edgeUtilizationMbps, this.edgeCapacityMbps);
        this.aclDeniedFlows = aclDeniedFlows != null ? aclDeniedFlows : PrimitiveLong2LongMap.EMPTY;
        this.routerAllocatedL3Mbps = routerAllocatedL3Mbps != null ? routerAllocatedL3Mbps : PrimitiveLong2LongMap.EMPTY;
    }

    private static double computeMaxEdgeUtilization(long[] utilization, long[] capacity) {
        int len = Math.min(utilization.length, capacity.length);
        double max = 0.0;
        for (int i = 0; i < len; i++) {
            long cap = capacity[i];
            if (cap > 0L) {
                double ratio = (double) utilization[i] / (double) cap;
                if (ratio > max) {
                    max = ratio;
                }
            }
        }
        return max;
    }

    /**
     * Packs an intra-VLAN flow lookup key: {@code [srcColIdx:32][dstColIdx:16][vlanId:16]}.
     */
    public static long packKey(int srcColIdx, int dstColIdx, int vlanId) {
        return (((long) srcColIdx & 0xFFFF_FFFFL) << 32)
                | (((long) dstColIdx & 0xFFFFL) << 16)
                | (vlanId & 0xFFFFL);
    }

    /**
     * Packs an inter-VLAN flow lookup key: {@code [srcColIdx:16][dstColIdx:16][srcVlan:16][dstVlan:16]}.
     */
    public static long packInterVlanKey(int srcColIdx, int dstColIdx, int srcVlan, int dstVlan) {
        return (((long) srcColIdx & 0xFFFFL) << 48)
                | (((long) dstColIdx & 0xFFFFL) << 32)
                | (((long) srcVlan & 0xFFFFL) << 16)
                | (dstVlan & 0xFFFFL);
    }

    /**
     * Returns allowed Mbps for an intra-VLAN flow. Same-column lookups return the
     * ToR backplane rate directly without consuming fabric uplinks.
     */
    public long getAllowedMbps(int srcColIdx, int dstColIdx, int vlanId) {
        if (srcColIdx == dstColIdx && srcColIdx >= 0 && srcColIdx < this.intraColumnBackplaneMbps.length) {
            return this.intraColumnBackplaneMbps[srcColIdx];
        }
        return this.intraVlanMbps.getOrDefault(packKey(srcColIdx, dstColIdx, vlanId), 0L);
    }

    /**
     * Returns allowed Mbps for a flow that may cross VLANs through an L3 router.
     */
    public long getAllowedMbps(int srcColIdx, int dstColIdx, int srcVlan, int dstVlan) {
        if (srcVlan == dstVlan) {
            return getAllowedMbps(srcColIdx, dstColIdx, srcVlan);
        }
        return this.interVlanMbps.getOrDefault(packInterVlanKey(srcColIdx, dstColIdx, srcVlan, dstVlan), 0L);
    }

    /**
     * Returns {@code true} if an inter-VLAN flow had a physical path over an L3 router but was
     * blocked by ACL rules ({@code ACL_DENIED}). Zero allocations.
     */
    public boolean isAclDenied(int srcColIdx, int dstColIdx, int srcVlan, int dstVlan) {
        if (srcVlan == dstVlan) {
            return false;
        }
        return this.aclDeniedFlows.getOrDefault(packInterVlanKey(srcColIdx, dstColIdx, srcVlan, dstVlan), 0L) != 0L;
    }

    /**
     * Returns the allocated L3 routing load in Mbps for the specified router node ID.
     * Zero allocations.
     */
    public long getRouterAllocatedL3Mbps(int routerNodeId) {
        return this.routerAllocatedL3Mbps.getOrDefault(routerNodeId, 0L);
    }

    /**
     * Returns allowed items/tick ({@code mbps >>> 1}) for an intra-VLAN flow.
     */
    public long getAllowedItemsPerTick(int srcColIdx, int dstColIdx, int vlanId) {
        return LinkStandard.toItemsPerTick(getAllowedMbps(srcColIdx, dstColIdx, vlanId));
    }

    /**
     * Returns allowed items/tick ({@code mbps >>> 1}) for a flow that may cross VLANs.
     */
    public long getAllowedItemsPerTick(int srcColIdx, int dstColIdx, int srcVlan, int dstVlan) {
        return LinkStandard.toItemsPerTick(getAllowedMbps(srcColIdx, dstColIdx, srcVlan, dstVlan));
    }

    public long getIntraColumnBackplaneMbps(int colIdx) {
        if (colIdx < 0 || colIdx >= this.intraColumnBackplaneMbps.length) {
            return 0L;
        }
        return this.intraColumnBackplaneMbps[colIdx];
    }

    public int getEdgeCount() {
        return this.edgeUtilizationMbps.length;
    }

    public long getEdgeUtilizationMbps(int edgeIndex) {
        return this.edgeUtilizationMbps[edgeIndex];
    }

    public long[] getEdgeUtilizationMbps() {
        return this.edgeUtilizationMbps.length == 0 ? EMPTY_LONGS : this.edgeUtilizationMbps.clone();
    }

    public long getEdgeCapacityMbps(int edgeIndex) {
        return this.edgeCapacityMbps[edgeIndex];
    }

    public long[] getEdgeCapacityMbps() {
        return this.edgeCapacityMbps.length == 0 ? EMPTY_LONGS : this.edgeCapacityMbps.clone();
    }

    public double maxEdgeUtilization() {
        return this.maxEdgeUtilization;
    }

    public long getTotalAllocatedMbps() {
        return this.totalAllocatedMbps;
    }

    public int getFlowCount() {
        return this.flowCount;
    }

    public int getAclDeniedFlowCount() {
        return this.aclDeniedFlows.size();
    }
}
