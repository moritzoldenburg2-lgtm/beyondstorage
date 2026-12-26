package de.mts.beyondstorage.core.rack;

import de.mts.beyondstorage.core.CoreConstants;

/**
 * Pure reference calculator for rack tower cooling capacity and thermal soft-throttling efficiency.
 */
public final class RackThermalCalculator {
    public static final int DEFAULT_TOWER_AIR_COOLING_HU = CoreConstants.COOLING_TOWER_AIR_HU;
    public static final int DEFAULT_TOWER_FLUID_COOLING_HU = CoreConstants.COOLING_TOWER_COOLANT_HU;
    public static final double DEFAULT_MIN_EFFICIENCY = CoreConstants.MIN_THERMAL_EFFICIENCY;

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
}
