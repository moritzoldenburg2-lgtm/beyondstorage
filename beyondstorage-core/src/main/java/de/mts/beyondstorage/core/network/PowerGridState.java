package de.mts.beyondstorage.core.network;

/**
 * Aggregated network power and UPS battery state.
 */
public final class PowerGridState {
    private long totalCapacityFe;
    private long totalIoPerTick;
    private long storedFe;
    private long lastNetDeltaFe;
    private boolean dischargingUps;
    private boolean powered = true;
    private boolean creativePowered;

    public void configureUps(long totalCapacityFe, long totalIoPerTick) {
        this.totalCapacityFe = Math.max(0L, totalCapacityFe);
        this.totalIoPerTick = Math.max(0L, totalIoPerTick);
        if (this.storedFe > this.totalCapacityFe) {
            this.storedFe = this.totalCapacityFe;
        }
    }

    public void setStoredFe(long storedFe) {
        if (storedFe <= 0L) {
            this.storedFe = 0L;
        } else if (storedFe >= this.totalCapacityFe) {
            this.storedFe = this.totalCapacityFe;
        } else {
            this.storedFe = storedFe;
        }
    }

    /**
     * Advances power balance by one tick without creative power.
     *
     * @return {@code true} if the full {@code totalDemandFe} was met (or demand is zero).
     */
    public boolean stepTick(long externalInputFe, long totalDemandFe) {
        return stepTick(externalInputFe, totalDemandFe, false);
    }

    /**
     * Advances power balance by one tick, optionally driven by an infinite creative power module.
     *
     * @return {@code true} if the full {@code totalDemandFe} was met (or demand is zero / creative power active).
     */
    public boolean stepTick(long externalInputFe, long totalDemandFe, boolean creativePower) {
        if (creativePower) {
            this.creativePowered = true;
            this.powered = true;
            this.dischargingUps = false;
            this.lastNetDeltaFe = 0L;
            this.storedFe = this.totalCapacityFe;
            return true;
        }

        this.creativePowered = false;
        long input = Math.max(0L, externalInputFe);
        long demand = Math.max(0L, totalDemandFe);

        if (input >= demand) {
            long surplus = input - demand;
            long room = this.totalCapacityFe - this.storedFe;
            long charge = Math.min(surplus, Math.min(this.totalIoPerTick, room));
            this.storedFe += charge;
            this.lastNetDeltaFe = charge;
            this.dischargingUps = false;
            this.powered = true;
            return true;
        }

        long deficit = demand - input;
        long maxDischarge = Math.min(this.totalIoPerTick, this.storedFe);
        if (maxDischarge >= deficit) {
            this.storedFe -= deficit;
            this.lastNetDeltaFe = -deficit;
            this.dischargingUps = (deficit > 0L);
            this.powered = true;
            return true;
        }

        this.storedFe -= maxDischarge;
        this.lastNetDeltaFe = -maxDischarge;
        this.dischargingUps = (maxDischarge > 0L);
        this.powered = false;
        return false;
    }

    public long getAutonomyTicks(long currentDemandFe) {
        if (this.creativePowered || currentDemandFe <= 0L) {
            return Long.MAX_VALUE;
        }
        return this.storedFe / currentDemandFe;
    }

    public long getTotalCapacityFe() {
        return this.totalCapacityFe;
    }

    public long getTotalIoPerTick() {
        return this.totalIoPerTick;
    }

    public long getStoredFe() {
        return this.storedFe;
    }

    public long getLastNetDeltaFe() {
        return this.lastNetDeltaFe;
    }

    public boolean isDischargingUps() {
        return this.dischargingUps;
    }

    public boolean isPowered() {
        return this.powered;
    }

    public boolean isCreativePowered() {
        return this.creativePowered;
    }
}
