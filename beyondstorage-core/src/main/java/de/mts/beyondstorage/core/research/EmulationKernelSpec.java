package de.mts.beyondstorage.core.research;

/**
 * Immutable datapack/bridge profile describing an emulation kernel for a crafting station.
 */
public final class EmulationKernelSpec {
    public static final int DEFAULT_CPU_CORE_EXPONENT_BPS = 20_000;

    private final short kernelId;
    private final byte energyClass;
    private final byte researchTier;
    private final boolean virtualizable;
    private final boolean exoticAdapterAvailable;
    private final long hardwareResearchGcu;
    private final long residentRamMb;
    private final int feMultiplierBps;
    private final int analysisFePerTick;
    private final int abstractComplexityLevel;
    private final int cpuCoreExponentBps;

    public EmulationKernelSpec(
            short kernelId,
            byte energyClass,
            byte researchTier,
            boolean virtualizable,
            boolean exoticAdapterAvailable,
            long hardwareResearchGcu,
            long residentRamMb,
            int feMultiplierBps,
            int analysisFePerTick,
            int abstractComplexityLevel
    ) {
        this(
                kernelId,
                energyClass,
                researchTier,
                virtualizable,
                exoticAdapterAvailable,
                hardwareResearchGcu,
                residentRamMb,
                feMultiplierBps,
                analysisFePerTick,
                abstractComplexityLevel,
                DEFAULT_CPU_CORE_EXPONENT_BPS
        );
    }

    public EmulationKernelSpec(
            short kernelId,
            byte energyClass,
            byte researchTier,
            boolean virtualizable,
            boolean exoticAdapterAvailable,
            long hardwareResearchGcu,
            long residentRamMb,
            int feMultiplierBps,
            int analysisFePerTick,
            int abstractComplexityLevel,
            int cpuCoreExponentBps
    ) {
        if (kernelId <= 0) {
            throw new IllegalArgumentException("kernelId must be > 0: " + kernelId);
        }
        if (!EnergyClass.isValid(energyClass)) {
            throw new IllegalArgumentException("Invalid EnergyClass: " + energyClass);
        }
        if (!ResearchTier.isValid(researchTier)) {
            throw new IllegalArgumentException("Invalid ResearchTier: " + researchTier);
        }
        if (hardwareResearchGcu < 1L) {
            throw new IllegalArgumentException("hardwareResearchGcu must be >= 1: " + hardwareResearchGcu);
        }
        if (residentRamMb < 0L) {
            throw new IllegalArgumentException("residentRamMb must be >= 0: " + residentRamMb);
        }
        if (feMultiplierBps < 0) {
            throw new IllegalArgumentException("feMultiplierBps must be >= 0: " + feMultiplierBps);
        }
        if (analysisFePerTick < 0) {
            throw new IllegalArgumentException("analysisFePerTick must be >= 0: " + analysisFePerTick);
        }
        if (abstractComplexityLevel < 1) {
            throw new IllegalArgumentException("abstractComplexityLevel must be >= 1: " + abstractComplexityLevel);
        }
        if (cpuCoreExponentBps < 0) {
            throw new IllegalArgumentException("cpuCoreExponentBps must be >= 0: " + cpuCoreExponentBps);
        }

        this.kernelId = kernelId;
        this.energyClass = energyClass;
        this.researchTier = researchTier;
        this.virtualizable = virtualizable;
        this.exoticAdapterAvailable = exoticAdapterAvailable;
        this.hardwareResearchGcu = hardwareResearchGcu;
        this.residentRamMb = residentRamMb;
        this.feMultiplierBps = feMultiplierBps;
        this.analysisFePerTick = analysisFePerTick;
        this.abstractComplexityLevel = abstractComplexityLevel;
        this.cpuCoreExponentBps = cpuCoreExponentBps;
    }

    public boolean isExoticBlocked() {
        return this.energyClass == EnergyClass.CLASS_C_EXOTIC && !this.exoticAdapterAvailable;
    }

    public boolean isAllowedToVirtualize() {
        return this.virtualizable && !isExoticBlocked();
    }

    public short getKernelId() {
        return this.kernelId;
    }

    public byte getEnergyClass() {
        return this.energyClass;
    }

    public byte getResearchTier() {
        return this.researchTier;
    }

    public boolean isVirtualizable() {
        return this.virtualizable;
    }

    public boolean isExoticAdapterAvailable() {
        return this.exoticAdapterAvailable;
    }

    public long getHardwareResearchGcu() {
        return this.hardwareResearchGcu;
    }

    public long getResidentRamMb() {
        return this.residentRamMb;
    }

    public int getFeMultiplierBps() {
        return this.feMultiplierBps;
    }

    public int getAnalysisFePerTick() {
        return this.analysisFePerTick;
    }

    public int getAbstractComplexityLevel() {
        return this.abstractComplexityLevel;
    }

    public int getCpuCoreExponentBps() {
        return this.cpuCoreExponentBps;
    }

    public int cpuCoreExponentBps() {
        return this.cpuCoreExponentBps;
    }
}
