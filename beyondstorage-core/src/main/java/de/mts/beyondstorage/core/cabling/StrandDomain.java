package de.mts.beyondstorage.core.cabling;

/**
 * Physical transmission and power domain of a cable strand inside a cable tray.
 *
 * <p>Only {@link #POWER_230V} acts as an EMI aggressor and only {@link #DATA_COPPER}
 * is EMI-sensitive. Fiber optic domains ({@link #DATA_FIBER_MM}, {@link #DATA_FIBER_SM},
 * {@link #DATA_FIBER_MPO}), direct-attach copper ({@link #DATA_DAC}), and low-voltage
 * {@link #POWER_48V_DC} are immune to cross-layer column EMI hazards.
 */
public enum StrandDomain {
    POWER_230V,
    POWER_48V_DC,
    DATA_COPPER,
    DATA_DAC,
    DATA_FIBER_MM,
    DATA_FIBER_SM,
    DATA_FIBER_MPO;

    public boolean isPower() {
        return this == POWER_230V || this == POWER_48V_DC;
    }

    public boolean isData() {
        return !isPower();
    }

    public boolean isFiber() {
        return this == DATA_FIBER_MM || this == DATA_FIBER_SM || this == DATA_FIBER_MPO;
    }

    public boolean isEmiSensitive() {
        return this == DATA_COPPER;
    }

    public boolean isEmiSource() {
        return this == POWER_230V;
    }
}
