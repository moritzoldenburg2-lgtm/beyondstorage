package de.mts.beyondstorage.core.controlplane;

/**
 * Physical media class exposed by a device network port.
 */
public enum PortMediaKind {
    RJ45_COPPER,
    SFP_OPTICAL_OR_DAC,
    QSFP_HIGH_SPEED,
    VIRTUAL_BACKPLANE;

    /**
     * Returns {@code true} only for copper twisted-pair media capable of carrying Power over Ethernet.
     */
    public boolean isCopperPoeCapable() {
        return this == RJ45_COPPER;
    }
}
