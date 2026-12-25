package de.mts.beyondstorage.neoforge.hardware;

import de.mts.beyondstorage.neoforge.config.BeyondStorageConfig;

/**
 * Immutable snapshot of the server config scaling parameters used by hardware validation,
 * rack module building, and research kernel resolution.
 */
public record ScalingSnapshot(
        double driveCapacityMultiplier,
        double bandwidthMultiplier,
        double feConsumptionMultiplier,
        double heatGenerationMultiplier,
        double gcuCostMultiplier,
        double virtualizationFeMultiplier,
        boolean allowUnprofiledClassC
) {
    public static final ScalingSnapshot DEFAULT = new ScalingSnapshot(
            1.0,
            1.0,
            1.0,
            1.0,
            1.0,
            1.0,
            false
    );

    public ScalingSnapshot {
        if (driveCapacityMultiplier < 0.0 || !Double.isFinite(driveCapacityMultiplier)) {
            throw new IllegalArgumentException("driveCapacityMultiplier must be finite and >= 0");
        }
        if (bandwidthMultiplier < 0.0 || !Double.isFinite(bandwidthMultiplier)) {
            throw new IllegalArgumentException("bandwidthMultiplier must be finite and >= 0");
        }
        if (feConsumptionMultiplier < 0.0 || !Double.isFinite(feConsumptionMultiplier)) {
            throw new IllegalArgumentException("feConsumptionMultiplier must be finite and >= 0");
        }
        if (heatGenerationMultiplier < 0.0 || !Double.isFinite(heatGenerationMultiplier)) {
            throw new IllegalArgumentException("heatGenerationMultiplier must be finite and >= 0");
        }
        if (gcuCostMultiplier < 0.0 || !Double.isFinite(gcuCostMultiplier)) {
            throw new IllegalArgumentException("gcuCostMultiplier must be finite and >= 0");
        }
        if (virtualizationFeMultiplier < 0.0 || !Double.isFinite(virtualizationFeMultiplier)) {
            throw new IllegalArgumentException("virtualizationFeMultiplier must be finite and >= 0");
        }
    }

    /**
     * Reads the active server config when loaded; falls back cleanly to {@link #DEFAULT}
     * in headless unit tests or before world config load.
     */
    public static ScalingSnapshot fromServerConfig() {
        if (!BeyondStorageConfig.SPEC.isLoaded()) {
            return DEFAULT;
        }
        return new ScalingSnapshot(
                BeyondStorageConfig.DRIVE_CAPACITY_MULTIPLIER.get(),
                BeyondStorageConfig.BANDWIDTH_MULTIPLIER.get(),
                BeyondStorageConfig.FE_CONSUMPTION_MULTIPLIER.get(),
                BeyondStorageConfig.HEAT_GENERATION_MULTIPLIER.get(),
                BeyondStorageConfig.GCU_COST_MULTIPLIER.get(),
                BeyondStorageConfig.VIRTUALIZATION_FE_MULTIPLIER.get(),
                BeyondStorageConfig.ALLOW_UNPROFILED_CLASS_C.get()
        );
    }

    public int scaleFePerTick(int baseFe) {
        if (baseFe <= 0) {
            return 0;
        }
        return (int) Math.clamp(Math.round(baseFe * this.feConsumptionMultiplier), 0L, (long) Integer.MAX_VALUE);
    }
}
