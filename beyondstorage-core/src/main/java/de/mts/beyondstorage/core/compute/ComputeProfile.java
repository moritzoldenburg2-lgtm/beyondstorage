package de.mts.beyondstorage.core.compute;

/**
 * Immutable primitive-only compute, RAM, and GPU profile attached to a server module (no tier enums).
 */
public final class ComputeProfile {
    public static final ComputeProfile NONE = new ComputeProfile(0, 0, 0, 0, 0L, 0, 0L, 0L, 0);

    private final int highClockCores;
    private final int highClockStepTicks;
    private final int manyCoreCores;
    private final int manyCoreStepTicks;
    private final long ramMb;
    private final int gpuBatchFactor;
    private final long gpuGcuPerSec;
    private final long gpuMaxGraphNodes;
    private final int researchSpeedBonusBps;

    public ComputeProfile(
            int highClockCores,
            int highClockStepTicks,
            int manyCoreCores,
            int manyCoreStepTicks,
            long ramMb,
            int gpuBatchFactor,
            long gpuGcuPerSec,
            long gpuMaxGraphNodes,
            int researchSpeedBonusBps
    ) {
        if (highClockCores < 0 || manyCoreCores < 0) {
            throw new IllegalArgumentException("core counts must be >= 0");
        }
        if (highClockCores > 0 && highClockStepTicks < 1) {
            throw new IllegalArgumentException("highClockStepTicks must be >= 1 when highClockCores > 0");
        }
        if (manyCoreCores > 0 && manyCoreStepTicks < 1) {
            throw new IllegalArgumentException("manyCoreStepTicks must be >= 1 when manyCoreCores > 0");
        }
        if (highClockStepTicks < 0 || manyCoreStepTicks < 0) {
            throw new IllegalArgumentException("step ticks must be >= 0");
        }
        if (ramMb < 0L) {
            throw new IllegalArgumentException("ramMb must be >= 0: " + ramMb);
        }
        if (gpuBatchFactor < 0) {
            throw new IllegalArgumentException("gpuBatchFactor must be >= 0: " + gpuBatchFactor);
        }
        if (gpuGcuPerSec < 0L || gpuMaxGraphNodes < 0L) {
            throw new IllegalArgumentException("GPU metrics must be >= 0");
        }
        if (researchSpeedBonusBps < 0) {
            throw new IllegalArgumentException("researchSpeedBonusBps must be >= 0: " + researchSpeedBonusBps);
        }

        this.highClockCores = highClockCores;
        this.highClockStepTicks = (highClockCores > 0) ? highClockStepTicks : 0;
        this.manyCoreCores = manyCoreCores;
        this.manyCoreStepTicks = (manyCoreCores > 0) ? manyCoreStepTicks : 0;
        this.ramMb = ramMb;
        this.gpuBatchFactor = gpuBatchFactor;
        this.gpuGcuPerSec = gpuGcuPerSec;
        this.gpuMaxGraphNodes = gpuMaxGraphNodes;
        this.researchSpeedBonusBps = researchSpeedBonusBps;
    }

    public static ComputeProfile cpuRam(
            int highClockCores,
            int highClockStepTicks,
            int manyCoreCores,
            int manyCoreStepTicks,
            long ramMb
    ) {
        return new ComputeProfile(highClockCores, highClockStepTicks, manyCoreCores, manyCoreStepTicks, ramMb, 0, 0L, 0L, 0);
    }

    public static ComputeProfile vidiaGpu(
            int gpuBatchFactor,
            long gpuGcuPerSec,
            long gpuMaxGraphNodes,
            long ramMb,
            int researchSpeedBonusBps
    ) {
        return new ComputeProfile(0, 0, 0, 0, ramMb, gpuBatchFactor, gpuGcuPerSec, gpuMaxGraphNodes, researchSpeedBonusBps);
    }

    public static ComputeProfile mbcGpu(
            long gpuGcuPerSec,
            long gpuMaxGraphNodes,
            int gpuBatchFactor,
            long ramMb,
            int researchSpeedBonusBps
    ) {
        return new ComputeProfile(0, 0, 0, 0, ramMb, gpuBatchFactor, gpuGcuPerSec, gpuMaxGraphNodes, researchSpeedBonusBps);
    }

    public boolean hasComputeOrGpu() {
        return this.highClockCores > 0
                || this.manyCoreCores > 0
                || this.gpuBatchFactor > 0
                || this.gpuGcuPerSec > 0L
                || this.gpuMaxGraphNodes > 0L;
    }

    public int getHighClockCores() {
        return this.highClockCores;
    }

    public int getHighClockStepTicks() {
        return this.highClockStepTicks;
    }

    public int getManyCoreCores() {
        return this.manyCoreCores;
    }

    public int getManyCoreStepTicks() {
        return this.manyCoreStepTicks;
    }

    public long getRamMb() {
        return this.ramMb;
    }

    public int getGpuBatchFactor() {
        return this.gpuBatchFactor;
    }

    public long getGpuGcuPerSec() {
        return this.gpuGcuPerSec;
    }

    public long getGpuMaxGraphNodes() {
        return this.gpuMaxGraphNodes;
    }

    public int getResearchSpeedBonusBps() {
        return this.researchSpeedBonusBps;
    }
}
