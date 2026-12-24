package de.mts.beyondstorage.core;

/**
 * Domain constants for Beyond Storage core mechanics.
 */
public final class CoreConstants {
    public static final int SUB_UNITS_PER_BW = 250;
    public static final int ITEM_BANDWIDTH_UNITS = 250;
    public static final int FLUID_MB_BANDWIDTH_UNITS = 1;
    public static final int RACK_UNITS = 16;
    public static final int RACK_FULL_MASK = 0xFFFF;
    public static final int TICKS_PER_SECOND = 20;
    public static final double MIN_THERMAL_EFFICIENCY = 0.10;
    public static final int COOLING_TOWER_AIR_HU = 600;
    public static final int COOLING_TOWER_COOLANT_HU = 1200;
    public static final int COOLING_TOWER_COOLANT_BATCH_MB = 200;
    public static final int COOLING_TOWER_FE_PER_TICK = 160;
    public static final int STEP_COST_MHZ_TICKS = 20_000;

    private CoreConstants() {
    }

    /**
     * Computes step duration in ticks for a given CPU clock speed in MHz.
     * Non-positive clock speeds clamp to at least {@code 1} tick.
     */
    public static int stepTicksForClockMhz(int clockMhz) {
        if (clockMhz <= 0) {
            return 1;
        }
        return Math.max(1, (int) Math.round((double) STEP_COST_MHZ_TICKS / (double) clockMhz));
    }
}
