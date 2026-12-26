package de.mts.beyondstorage.core.network;

import de.mts.beyondstorage.core.CoreConstants;

/**
 * Network-wide per-tick bandwidth budget tracked in {@code long} sub-units
 * ({@code 1 BW/t = 250 sub-units}).
 */
public final class BandwidthPool {
    public static final byte DIR_INTERNAL = 0;
    public static final byte DIR_INGRESS = 1;
    public static final byte DIR_EGRESS = 2;

    private static final int ROLLING_WINDOW_TICKS = 20;

    private long capacitySubUnits;
    private long usedSubUnits;
    private long ingressUsedSubUnits;
    private long egressUsedSubUnits;

    private long lastTickUsedSubUnits;
    private long lastTickIngressSubUnits;
    private long lastTickEgressSubUnits;

    private final long[] rolling20Total = new long[ROLLING_WINDOW_TICKS];
    private final long[] rolling20Ingress = new long[ROLLING_WINDOW_TICKS];
    private final long[] rolling20Egress = new long[ROLLING_WINDOW_TICKS];
    private long rolling20TotalSum;
    private long rolling20IngressSum;
    private long rolling20EgressSum;
    private int rollingCursor;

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
        if (this.ingressUsedSubUnits > this.usedSubUnits) {
            this.ingressUsedSubUnits = this.usedSubUnits;
        }
        if (this.egressUsedSubUnits > this.usedSubUnits) {
            this.egressUsedSubUnits = this.usedSubUnits;
        }
    }

    public void resetTick() {
        long finishedTotal = this.usedSubUnits;
        long finishedIngress = this.ingressUsedSubUnits;
        long finishedEgress = this.egressUsedSubUnits;

        this.lastTickUsedSubUnits = finishedTotal;
        this.lastTickIngressSubUnits = finishedIngress;
        this.lastTickEgressSubUnits = finishedEgress;

        int cur = this.rollingCursor;
        this.rolling20TotalSum += finishedTotal - this.rolling20Total[cur];
        this.rolling20Total[cur] = finishedTotal;

        this.rolling20IngressSum += finishedIngress - this.rolling20Ingress[cur];
        this.rolling20Ingress[cur] = finishedIngress;

        this.rolling20EgressSum += finishedEgress - this.rolling20Egress[cur];
        this.rolling20Egress[cur] = finishedEgress;

        int next = cur + 1;
        this.rollingCursor = (next >= ROLLING_WINDOW_TICKS) ? 0 : next;

        this.usedSubUnits = 0L;
        this.ingressUsedSubUnits = 0L;
        this.egressUsedSubUnits = 0L;
    }

    public long consumeUpTo(long requestedSubUnits) {
        return consumeUpTo(requestedSubUnits, DIR_INTERNAL);
    }

    public long consumeUpTo(long requestedSubUnits, byte direction) {
        if (requestedSubUnits <= 0L) {
            return 0L;
        }
        long remaining = this.capacitySubUnits - this.usedSubUnits;
        if (remaining <= 0L) {
            return 0L;
        }
        long taken = Math.min(requestedSubUnits, remaining);
        this.usedSubUnits += taken;
        if (direction == DIR_INGRESS) {
            this.ingressUsedSubUnits += taken;
        } else if (direction == DIR_EGRESS) {
            this.egressUsedSubUnits += taken;
        }
        return taken;
    }

    public boolean tryConsumeExact(long requiredSubUnits) {
        return tryConsumeExact(requiredSubUnits, DIR_INTERNAL);
    }

    public boolean tryConsumeExact(long requiredSubUnits, byte direction) {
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
        if (direction == DIR_INGRESS) {
            this.ingressUsedSubUnits += requiredSubUnits;
        } else if (direction == DIR_EGRESS) {
            this.egressUsedSubUnits += requiredSubUnits;
        }
        return true;
    }

    void refund(long subUnits) {
        refund(subUnits, DIR_INTERNAL);
    }

    void refund(long subUnits, byte direction) {
        if (subUnits > 0L) {
            long actual = Math.min(subUnits, this.usedSubUnits);
            this.usedSubUnits -= actual;
            if (direction == DIR_INGRESS) {
                this.ingressUsedSubUnits = Math.max(0L, this.ingressUsedSubUnits - actual);
            } else if (direction == DIR_EGRESS) {
                this.egressUsedSubUnits = Math.max(0L, this.egressUsedSubUnits - actual);
            } else {
                if (this.ingressUsedSubUnits > this.usedSubUnits) {
                    this.ingressUsedSubUnits = this.usedSubUnits;
                }
                if (this.egressUsedSubUnits > this.usedSubUnits) {
                    this.egressUsedSubUnits = this.usedSubUnits;
                }
            }
        }
    }

    public long getCapacitySubUnits() {
        return this.capacitySubUnits;
    }

    public long getUsedSubUnits() {
        return this.usedSubUnits;
    }

    public long getIngressUsedSubUnits() {
        return this.ingressUsedSubUnits;
    }

    public long getEgressUsedSubUnits() {
        return this.egressUsedSubUnits;
    }

    public long getRemainingSubUnits() {
        return this.capacitySubUnits - this.usedSubUnits;
    }

    public long getLastTickUsedSubUnits() {
        return this.lastTickUsedSubUnits;
    }

    public long getLastTickIngressSubUnits() {
        return this.lastTickIngressSubUnits;
    }

    public long getLastTickEgressSubUnits() {
        return this.lastTickEgressSubUnits;
    }

    public long getRolling20AvgTotalSubUnitsPerTick() {
        return this.rolling20TotalSum / ROLLING_WINDOW_TICKS;
    }

    public long getRolling20AvgIngressSubUnitsPerTick() {
        return this.rolling20IngressSum / ROLLING_WINDOW_TICKS;
    }

    public long getRolling20AvgEgressSubUnitsPerTick() {
        return this.rolling20EgressSum / ROLLING_WINDOW_TICKS;
    }

    public long getEffectiveDisplayedSubUnits() {
        return Math.max(this.usedSubUnits, Math.max(this.lastTickUsedSubUnits, getRolling20AvgTotalSubUnitsPerTick()));
    }

    public long getEffectiveDisplayedIngressSubUnits() {
        return Math.max(
                this.ingressUsedSubUnits,
                Math.max(this.lastTickIngressSubUnits, getRolling20AvgIngressSubUnitsPerTick())
        );
    }

    public long getEffectiveDisplayedEgressSubUnits() {
        return Math.max(
                this.egressUsedSubUnits,
                Math.max(this.lastTickEgressSubUnits, getRolling20AvgEgressSubUnitsPerTick())
        );
    }
}
