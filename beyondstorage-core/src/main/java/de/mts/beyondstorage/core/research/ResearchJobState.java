package de.mts.beyondstorage.core.research;

import de.mts.beyondstorage.core.CoreConstants;

/**
 * Reusable mutable state container for an active GPU research job (zero allocations per job/tick).
 */
public final class ResearchJobState {
    private boolean active;
    private boolean isRecipeAnalysis;
    private short targetKernelId;
    private int targetRecipeId;
    private long requiredGcu;
    private long completedGcu;
    private long fractionalGcuRemainder;
    private int fePerTick;

    void start(boolean recipeAnalysis, short kernelId, int recipeId, long requiredGcu, int fePerTick) {
        this.active = true;
        this.isRecipeAnalysis = recipeAnalysis;
        this.targetKernelId = kernelId;
        this.targetRecipeId = recipeId;
        this.requiredGcu = requiredGcu;
        this.completedGcu = 0L;
        this.fractionalGcuRemainder = 0L;
        this.fePerTick = fePerTick;
    }

    void advance(long gcuDelta, long newRemainder) {
        long next = this.completedGcu + gcuDelta;
        if (next < 0L || next > this.requiredGcu) {
            this.completedGcu = this.requiredGcu;
        } else {
            this.completedGcu = next;
        }
        this.fractionalGcuRemainder = newRemainder;
    }

    void clear() {
        this.active = false;
        this.isRecipeAnalysis = false;
        this.targetKernelId = 0;
        this.targetRecipeId = 0;
        this.requiredGcu = 0L;
        this.completedGcu = 0L;
        this.fractionalGcuRemainder = 0L;
        this.fePerTick = 0;
    }

    public double getProgressRatio() {
        if (!this.active || this.requiredGcu <= 0L) {
            return 0.0;
        }
        return Math.min(1.0, (double) this.completedGcu / (double) this.requiredGcu);
    }

    public long getEstimatedRemainingTicks(long effectiveGcuPerSec, int researchMultiplierBps) {
        if (!this.active) {
            return 0L;
        }
        long remainingGcu = Math.max(0L, this.requiredGcu - this.completedGcu);
        if (remainingGcu == 0L) {
            return 0L;
        }
        if (effectiveGcuPerSec <= 0L || researchMultiplierBps <= 0) {
            return Long.MAX_VALUE;
        }
        long denom = (long) CoreConstants.TICKS_PER_SECOND * 10_000L;
        long ratePerTickNumerator = (effectiveGcuPerSec > Long.MAX_VALUE / researchMultiplierBps)
                ? Long.MAX_VALUE
                : effectiveGcuPerSec * (long) researchMultiplierBps;
        if (ratePerTickNumerator == 0L) {
            return Long.MAX_VALUE;
        }
        if (remainingGcu <= (Long.MAX_VALUE - (ratePerTickNumerator - 1L)) / denom) {
            long totalSub = remainingGcu * denom - Math.min(this.fractionalGcuRemainder, remainingGcu * denom);
            return (totalSub + ratePerTickNumerator - 1L) / ratePerTickNumerator;
        }
        double ticks = ((double) remainingGcu * denom - this.fractionalGcuRemainder) / ratePerTickNumerator;
        return ticks >= Long.MAX_VALUE ? Long.MAX_VALUE : Math.max(1L, (long) Math.ceil(ticks));
    }

    public boolean isActive() {
        return this.active;
    }

    public boolean isRecipeAnalysis() {
        return this.isRecipeAnalysis;
    }

    public short getTargetKernelId() {
        return this.targetKernelId;
    }

    public int getTargetRecipeId() {
        return this.targetRecipeId;
    }

    public long getRequiredGcu() {
        return this.requiredGcu;
    }

    public long getCompletedGcu() {
        return this.completedGcu;
    }

    public long getFractionalGcuRemainder() {
        return this.fractionalGcuRemainder;
    }

    public int getFePerTick() {
        return this.fePerTick;
    }
}
