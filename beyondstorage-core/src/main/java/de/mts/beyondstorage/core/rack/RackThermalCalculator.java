package de.mts.beyondstorage.core.rack;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.hsm.StorageLayerRole;

/**
 * Pure reference calculator for rack tower cooling capacity and thermal soft-throttling efficiency.
 */
public final class RackThermalCalculator {
    public static final int DEFAULT_TOWER_AIR_COOLING_HU = CoreConstants.COOLING_TOWER_AIR_HU;
    public static final int DEFAULT_TOWER_FLUID_COOLING_HU = CoreConstants.COOLING_TOWER_COOLANT_HU;
    public static final double DEFAULT_MIN_EFFICIENCY = CoreConstants.MIN_THERMAL_EFFICIENCY;
    public static final int DEFAULT_COLD_IDLE_SPINDOWN_TICKS = 100;

    private RackThermalCalculator() {
    }

    /**
     * Computes thermal efficiency in {@code [minEfficiency, 1.0]}.
     *
     * <p>Returns {@code 1.0} when {@code heatLoadHu <= coolingCapacityHu}; otherwise returns
     * {@code Math.max(minEfficiency, (double) coolingCapacityHu / heatLoadHu)} (soft-throttling).
     */
    public static double computeEfficiency(int heatLoadHu, int coolingCapacityHu, double minEfficiency) {
        if (Double.isNaN(minEfficiency) || minEfficiency < 0.0 || minEfficiency > 1.0) {
            throw new IllegalArgumentException("minEfficiency must be in [0.0, 1.0]: " + minEfficiency);
        }
        if (heatLoadHu <= 0 || heatLoadHu <= coolingCapacityHu) {
            return 1.0;
        }
        if (coolingCapacityHu <= 0) {
            return minEfficiency;
        }
        double ratio = (double) coolingCapacityHu / (double) heatLoadHu;
        return Math.min(1.0, Math.max(minEfficiency, ratio));
    }

    /**
     * Computes thermal efficiency using {@link #DEFAULT_MIN_EFFICIENCY}.
     */
    public static double computeEfficiency(int heatLoadHu, int coolingCapacityHu) {
        return computeEfficiency(heatLoadHu, coolingCapacityHu, DEFAULT_MIN_EFFICIENCY);
    }

    /**
     * Returns effective cooling tower output in HU for the selected operating mode.
     */
    public static int computeTowerCoolingHu(boolean fluidMode, int airCoolingHu, int fluidCoolingHu) {
        int clampedAir = Math.max(0, airCoolingHu);
        int clampedFluid = Math.max(0, fluidCoolingHu);
        return fluidMode ? clampedFluid : clampedAir;
    }

    /**
     * Returns effective cooling tower output in HU using the default air/fluid capacities.
     */
    public static int computeTowerCoolingHu(boolean fluidMode) {
        return computeTowerCoolingHu(fluidMode, DEFAULT_TOWER_AIR_COOLING_HU, DEFAULT_TOWER_FLUID_COOLING_HU);
    }

    /**
     * Computes partition heat load in HU accounting for HSM cold-tier spin-down relief.
     *
     * <p>When a {@link StorageLayerRole#COLD_BULK} partition has seen no I/O for at least
     * {@code idleSpinDownTicks} (e.g. because Tier-0 NVMe cache absorbed reads/writes), it stays
     * at {@link StoragePartition#getIdleHeatHu()}. All other partitions report standard heat.
     */
    public static int computeHsmAdjustedPartitionHeatHu(
            StoragePartition partition,
            long currentTick,
            int idleSpinDownTicks
    ) {
        if (partition == null) {
            return 0;
        }
        if (partition.getLayerRoleCode() == StorageLayerRole.COLD_BULK.code() && idleSpinDownTicks >= 0) {
            long lastIo = partition.getLastIoTick();
            if (lastIo == Long.MIN_VALUE || currentTick - lastIo >= idleSpinDownTicks) {
                return partition.getIdleHeatHu();
            }
        }
        return partition.getCurrentHeatHu();
    }

    /**
     * Computes how many HU are saved on a {@link StorageLayerRole#COLD_BULK} partition given the
     * active Tier-0 cache hit rate percentage ({@code 0..100}).
     */
    public static int computeHsmRackDriveHeatReliefHu(StoragePartition partition, int tier0CacheHitRatePct) {
        if (partition == null || partition.getLayerRoleCode() != StorageLayerRole.COLD_BULK.code()) {
            return 0;
        }
        int hitPct = Math.clamp(tier0CacheHitRatePct, 0, 100);
        int current = partition.getCurrentHeatHu();
        int dynamicRange = Math.max(0, current - partition.getIdleHeatHu());
        return (int) (((long) dynamicRange * hitPct) / 100L);
    }
}
