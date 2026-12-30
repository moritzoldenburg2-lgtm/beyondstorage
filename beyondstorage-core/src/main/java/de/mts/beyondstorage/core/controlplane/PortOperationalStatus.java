package de.mts.beyondstorage.core.controlplane;

/**
 * Derived operational status of a device port after L1, L2 (STP/LACP), and PoE evaluation.
 */
public enum PortOperationalStatus {
    UP,
    ADMIN_DOWN,
    UNPATCHED,
    L1_CABLE_BROKEN,
    STP_ALTERNATE_BLOCKING,
    LACP_SUSPENDED,
    POE_BUDGET_EXCEEDED,
    DEVICE_UNPOWERED
}
