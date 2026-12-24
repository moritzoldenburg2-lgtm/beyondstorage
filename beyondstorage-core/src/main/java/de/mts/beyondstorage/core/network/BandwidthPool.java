package de.mts.beyondstorage.core.network;

import de.mts.beyondstorage.core.CoreConstants;

/**
 * Network-wide per-tick bandwidth budget tracked in {@code long} sub-units
 * ({@code 1 BW/t = 250 sub-units}).
 */
public final class BandwidthPool {
    private long capacitySubUnits;
    private long usedSubUnits;

    public void configureTotalBwPerTick(long totalBwPerTick) {
        if (totalBwPerTick <= 0L) {
            this.capacitySubUnits = 0L;
        } else if (totalBwPerTick > Long.MAX_VALUE / CoreConstants.SUB_UNITS_PER_BW) {
            this.capacitySubUnits = Long.MAX_VALUE;
        } else {
            this.capacitySubUnits = totalBwPerTick * CoreConstants.SUB_UNITS_PER_BW;
        }
        if (this.usedSubUnits > this.capacitySubUnits) {
            this.usedSubUnits = this.capacitySubUnits;
        }
    }

    public void resetTick() {
        this.usedSubUnits = 0L;
    }

    public long consumeUpTo(long requestedSubUnits) {
        if (requestedSubUnits <= 0L) {
            return 0L;
        }
        long remaining = this.capacitySubUnits - this.usedSubUnits;
        if (remaining <= 0L) {
            return 0L;
        }
        long taken = Math.min(requestedSubUnits, remaining);
        this.usedSubUnits += taken;
        return taken;
    }

    public boolean tryConsumeExact(long requiredSubUnits) {
        if (requiredSubUnits < 0L) {
            return false;
        }
        if (requiredSubUnits == 0L) {
            return true;
        }
        if (this.capacitySubUnits - this.usedSubUnits < requiredSubUnits) {
            return false;
        }
        this.usedSubUnits += requiredSubUnits;
        return true;
    }

    void refund(long subUnits) {
        if (subUnits > 0L) {
            this.usedSubUnits = Math.max(0L, this.usedSubUnits - subUnits);
        }
    }

    public long getCapacitySubUnits() {
        return this.capacitySubUnits;
    }

    public long getUsedSubUnits() {
        return this.usedSubUnits;
    }

    public long getRemainingSubUnits() {
        return this.capacitySubUnits - this.usedSubUnits;
    }
}
