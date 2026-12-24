package de.mts.beyondstorage.core.compute;

import de.mts.beyondstorage.core.CoreConstants;

/**
 * Zero-allocation network-wide aggregator for CPU cores, 3-way segmented RAM, GPU capacity,
 * research speed multiplier, and thermal efficiency scaling.
 */
public final class ComputePoolState {
    public static final int BASE_RESEARCH_MULTIPLIER_BPS = 10_000;
    public static final long ALLOCATION_FAILED = -1L;

    private int totalHighClockCores;
    private int bestHighClockStepTicks;
    private int totalManyCoreCores;
    private int bestManyCoreStepTicks;
    private int allocatedHighClockCores;
    private int allocatedManyCoreCores;

    private long totalRamMb;
    private long activePlanRamMb;
    private long pinnedPlanRamMb;
    private long loadedKernelRamMb;

    private int totalGpuBatchFactor;
    private long totalGpuGcuPerSec;
    private long totalGpuMaxGraphNodes;
    private int totalResearchMultiplierBps = BASE_RESEARCH_MULTIPLIER_BPS;

    private double effectiveComputeScale = 1.0;
    private long revision;

    public boolean reconfigureTotals(
            int totalHighClockCores,
            int bestHighClockStepTicks,
            int totalManyCoreCores,
            int bestManyCoreStepTicks,
            long totalRamMb,
            int totalGpuBatchFactor,
            long totalGpuGcuPerSec,
            long totalGpuMaxGraphNodes,
            int researchBonusBps
    ) {
        int clampedHigh = Math.max(0, totalHighClockCores);
        int clampedHighStep = (clampedHigh > 0) ? Math.max(0, bestHighClockStepTicks) : 0;
        int clampedMany = Math.max(0, totalManyCoreCores);
        int clampedManyStep = (clampedMany > 0) ? Math.max(0, bestManyCoreStepTicks) : 0;
        long clampedRam = Math.max(0L, totalRamMb);
        int clampedBatch = Math.max(0, totalGpuBatchFactor);
        long clampedGcu = Math.max(0L, totalGpuGcuPerSec);
        long clampedNodes = Math.max(0L, totalGpuMaxGraphNodes);
        int newResearchMult = saturatingAddInt(BASE_RESEARCH_MULTIPLIER_BPS, Math.max(0, researchBonusBps));

        boolean changed = (this.totalHighClockCores != clampedHigh)
                || (this.bestHighClockStepTicks != clampedHighStep)
                || (this.totalManyCoreCores != clampedMany)
                || (this.bestManyCoreStepTicks != clampedManyStep)
                || (this.totalRamMb != clampedRam)
                || (this.totalGpuBatchFactor != clampedBatch)
                || (this.totalGpuGcuPerSec != clampedGcu)
                || (this.totalGpuMaxGraphNodes != clampedNodes)
                || (this.totalResearchMultiplierBps != newResearchMult);

        if (changed) {
            this.totalHighClockCores = clampedHigh;
            this.bestHighClockStepTicks = clampedHighStep;
            this.totalManyCoreCores = clampedMany;
            this.bestManyCoreStepTicks = clampedManyStep;
            this.totalRamMb = clampedRam;
            this.totalGpuBatchFactor = clampedBatch;
            this.totalGpuGcuPerSec = clampedGcu;
            this.totalGpuMaxGraphNodes = clampedNodes;
            this.totalResearchMultiplierBps = newResearchMult;
            this.revision++;
        }
        return changed;
    }

    public boolean setEffectiveComputeScale(double scale) {
        double clamped;
        if (scale <= 0.0 || Double.isNaN(scale)) {
            clamped = 0.0;
        } else if (scale >= 1.0) {
            clamped = 1.0;
        } else {
            clamped = Math.max(CoreConstants.MIN_THERMAL_EFFICIENCY, scale);
        }
        if (Double.compare(this.effectiveComputeScale, clamped) == 0) {
            return false;
        }
        this.effectiveComputeScale = clamped;
        this.revision++;
        return true;
    }

    public int getEffectiveBatchMultiplier() {
        if (this.totalGpuBatchFactor <= 0) {
            return 1;
        }
        return Math.max(1, (int) Math.floor(this.totalGpuBatchFactor * this.effectiveComputeScale));
    }

    public long getEffectiveGcuPerSec() {
        if (this.effectiveComputeScale <= 0.0 || this.totalGpuGcuPerSec <= 0L) {
            return 0L;
        }
        return Math.max(1L, (long) Math.floor(this.totalGpuGcuPerSec * this.effectiveComputeScale));
    }

    // ---- 3-way segmented RAM ----

    public long getUsedRamMb() {
        return saturatingAdd(saturatingAdd(this.activePlanRamMb, this.pinnedPlanRamMb), this.loadedKernelRamMb);
    }

    public long getFreeRamMb() {
        long used = getUsedRamMb();
        return (used >= this.totalRamMb) ? 0L : (this.totalRamMb - used);
    }

    public boolean isRamOvercommitted() {
        return getUsedRamMb() > this.totalRamMb;
    }

    public boolean tryReserveActivePlanRam(long mb) {
        if (mb < 0L) {
            return false;
        }
        if (mb == 0L) {
            return true;
        }
        if (getFreeRamMb() < mb) {
            return false;
        }
        this.activePlanRamMb += mb;
        this.revision++;
        return true;
    }

    public void releaseActivePlanRam(long mb) {
        if (mb <= 0L || this.activePlanRamMb == 0L) {
            return;
        }
        this.activePlanRamMb = Math.max(0L, this.activePlanRamMb - mb);
        this.revision++;
    }

    public boolean tryReservePinnedPlanRam(long mb) {
        if (mb < 0L) {
            return false;
        }
        if (mb == 0L) {
            return true;
        }
        if (getFreeRamMb() < mb) {
            return false;
        }
        this.pinnedPlanRamMb += mb;
        this.revision++;
        return true;
    }

    public void releasePinnedPlanRam(long mb) {
        if (mb <= 0L || this.pinnedPlanRamMb == 0L) {
            return;
        }
        this.pinnedPlanRamMb = Math.max(0L, this.pinnedPlanRamMb - mb);
        this.revision++;
    }

    public boolean tryReserveKernelRam(long mb) {
        if (mb < 0L) {
            return false;
        }
        if (mb == 0L) {
            return true;
        }
        if (getFreeRamMb() < mb) {
            return false;
        }
        this.loadedKernelRamMb += mb;
        this.revision++;
        return true;
    }

    public void releaseKernelRam(long mb) {
        if (mb <= 0L || this.loadedKernelRamMb == 0L) {
            return;
        }
        this.loadedKernelRamMb = Math.max(0L, this.loadedKernelRamMb - mb);
        this.revision++;
    }

    // ---- CPU core allocation (zero-allocation packed long) ----

    public long allocateCoresPacked(int requestedCores, boolean preferHighClock) {
        if (requestedCores < 0) {
            return ALLOCATION_FAILED;
        }
        if (requestedCores == 0) {
            return 0L;
        }
        int freeHigh = getFreeHighClockCores();
        int freeMany = getFreeManyCoreCores();
        if ((long) freeHigh + (long) freeMany < requestedCores) {
            return ALLOCATION_FAILED;
        }

        int highAlloc;
        int manyAlloc;
        if (preferHighClock) {
            highAlloc = Math.min(requestedCores, freeHigh);
            manyAlloc = requestedCores - highAlloc;
        } else {
            manyAlloc = Math.min(requestedCores, freeMany);
            highAlloc = requestedCores - manyAlloc;
        }

        this.allocatedHighClockCores += highAlloc;
        this.allocatedManyCoreCores += manyAlloc;
        this.revision++;
        return packCoreAllocation(highAlloc, manyAlloc);
    }

    public boolean tryAllocateCores(int requestedCores, boolean preferHighClock) {
        return allocateCoresPacked(requestedCores, preferHighClock) != ALLOCATION_FAILED;
    }

    public void releaseCores(int highClockReleased, int manyCoreReleased) {
        boolean changed = false;
        if (highClockReleased > 0 && this.allocatedHighClockCores > 0) {
            this.allocatedHighClockCores = Math.max(0, this.allocatedHighClockCores - highClockReleased);
            changed = true;
        }
        if (manyCoreReleased > 0 && this.allocatedManyCoreCores > 0) {
            this.allocatedManyCoreCores = Math.max(0, this.allocatedManyCoreCores - manyCoreReleased);
            changed = true;
        }
        if (changed) {
            this.revision++;
        }
    }

    public void releaseCoresPacked(long packedAllocation) {
        if (packedAllocation <= 0L) {
            return;
        }
        releaseCores(unpackHighClockCores(packedAllocation), unpackManyCoreCores(packedAllocation));
    }

    public static long packCoreAllocation(int highClockCores, int manyCoreCores) {
        return ((long) highClockCores << 32) | (manyCoreCores & 0xFFFFFFFFL);
    }

    public static int unpackHighClockCores(long packedAllocation) {
        return (int) (packedAllocation >>> 32);
    }

    public static int unpackManyCoreCores(long packedAllocation) {
        return (int) (packedAllocation & 0xFFFFFFFFL);
    }

    // ---- Getters ----

    public int getTotalHighClockCores() {
        return this.totalHighClockCores;
    }

    public int getBestHighClockStepTicks() {
        return this.bestHighClockStepTicks;
    }

    public int getTotalManyCoreCores() {
        return this.totalManyCoreCores;
    }

    public int getBestManyCoreStepTicks() {
        return this.bestManyCoreStepTicks;
    }

    public int getAllocatedHighClockCores() {
        return this.allocatedHighClockCores;
    }

    public int getAllocatedManyCoreCores() {
        return this.allocatedManyCoreCores;
    }

    public int getFreeHighClockCores() {
        return Math.max(0, this.totalHighClockCores - this.allocatedHighClockCores);
    }

    public int getFreeManyCoreCores() {
        return Math.max(0, this.totalManyCoreCores - this.allocatedManyCoreCores);
    }

    public boolean isCoresOvercommitted() {
        return this.allocatedHighClockCores > this.totalHighClockCores
                || this.allocatedManyCoreCores > this.totalManyCoreCores;
    }

    public long getTotalRamMb() {
        return this.totalRamMb;
    }

    public long getActivePlanRamMb() {
        return this.activePlanRamMb;
    }

    public long getPinnedPlanRamMb() {
        return this.pinnedPlanRamMb;
    }

    public long getLoadedKernelRamMb() {
        return this.loadedKernelRamMb;
    }

    public int getTotalGpuBatchFactor() {
        return this.totalGpuBatchFactor;
    }

    public long getTotalGpuGcuPerSec() {
        return this.totalGpuGcuPerSec;
    }

    public long getTotalGpuMaxGraphNodes() {
        return this.totalGpuMaxGraphNodes;
    }

    public int getTotalResearchMultiplierBps() {
        return this.totalResearchMultiplierBps;
    }

    public double getEffectiveComputeScale() {
        return this.effectiveComputeScale;
    }

    public long getRevision() {
        return this.revision;
    }

    private static long saturatingAdd(long a, long b) {
        long sum = a + b;
        return (sum < 0L) ? Long.MAX_VALUE : sum;
    }

    private static int saturatingAddInt(int a, int b) {
        long sum = (long) a + (long) b;
        return (sum > Integer.MAX_VALUE) ? Integer.MAX_VALUE : (int) sum;
    }
}
