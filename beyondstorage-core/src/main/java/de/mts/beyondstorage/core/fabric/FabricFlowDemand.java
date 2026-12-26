package de.mts.beyondstorage.core.fabric;

/**
 * Flow demand submitted to {@link EcmpFabricSolver}.
 */
public record FabricFlowDemand(
        int srcColIdx,
        int dstColIdx,
        int srcNodeId,
        int dstNodeId,
        int srcVlan,
        int dstVlan,
        long demandMbps
) {
    public FabricFlowDemand {
        if (demandMbps < 0L) {
            throw new IllegalArgumentException("demandMbps must be >= 0, got " + demandMbps);
        }
    }

    public boolean isIntraVlan() {
        return this.srcVlan == this.dstVlan;
    }

    public boolean isInterVlan() {
        return this.srcVlan != this.dstVlan;
    }

    public boolean isIntraColumn() {
        return this.srcColIdx >= 0 && this.srcColIdx == this.dstColIdx;
    }
}
