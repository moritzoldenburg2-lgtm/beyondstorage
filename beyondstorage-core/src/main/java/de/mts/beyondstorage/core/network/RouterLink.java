package de.mts.beyondstorage.core.network;

/**
 * Directional link connecting a main network and a subnetwork through a subnet router.
 */
public final class RouterLink {
    private final long routerId;
    private long mainNetworkId;
    private long subNetworkId;
    private boolean feBridgeEnabled;
    private long maxFeBridgePerTick;
    private final RouterRuleSet inboundRules = new RouterRuleSet();
    private final RouterRuleSet outboundRules = new RouterRuleSet();
    private long lastTransferredSubUnits;

    public RouterLink(long routerId, long mainNetworkId, long subNetworkId) {
        this.routerId = routerId;
        this.mainNetworkId = mainNetworkId;
        this.subNetworkId = subNetworkId;
    }

    public void updateEndpoints(long mainNetworkId, long subNetworkId) {
        this.mainNetworkId = mainNetworkId;
        this.subNetworkId = subNetworkId;
    }

    public long computeEffectiveBandwidthSubUnits(long mainBwSubUnits, long subBwSubUnits) {
        if (mainBwSubUnits <= 0L || subBwSubUnits <= 0L) {
            return 0L;
        }
        return Math.min(mainBwSubUnits, subBwSubUnits);
    }

    public long computeAllowedFeTransfer(long requestedFe) {
        if (!this.feBridgeEnabled || requestedFe <= 0L) {
            return 0L;
        }
        return (this.maxFeBridgePerTick == 0L) ? requestedFe : Math.min(requestedFe, this.maxFeBridgePerTick);
    }

    public long getRouterId() {
        return this.routerId;
    }

    public long getMainNetworkId() {
        return this.mainNetworkId;
    }

    public long getSubNetworkId() {
        return this.subNetworkId;
    }

    public boolean isFeBridgeEnabled() {
        return this.feBridgeEnabled;
    }

    public void setFeBridgeEnabled(boolean feBridgeEnabled) {
        this.feBridgeEnabled = feBridgeEnabled;
    }

    public long getMaxFeBridgePerTick() {
        return this.maxFeBridgePerTick;
    }

    public void setMaxFeBridgePerTick(long maxFeBridgePerTick) {
        if (maxFeBridgePerTick < 0L) {
            throw new IllegalArgumentException("maxFeBridgePerTick must be >= 0: " + maxFeBridgePerTick);
        }
        this.maxFeBridgePerTick = maxFeBridgePerTick;
    }

    public RouterRuleSet getInboundRules() {
        return this.inboundRules;
    }

    public RouterRuleSet getOutboundRules() {
        return this.outboundRules;
    }

    public long getLastTransferredSubUnits() {
        return this.lastTransferredSubUnits;
    }

    public void setLastTransferredSubUnits(long lastTransferredSubUnits) {
        this.lastTransferredSubUnits = Math.max(0L, lastTransferredSubUnits);
    }
}
