package de.mts.beyondstorage.core.controlplane;

/**
 * Detailed diagnostic outcome code produced by control-plane path tracing.
 */
public enum RouteDiagnosticCode {
    OK_L2_LOCAL,
    OK_L3_ROUTED,
    OK_WIRELESS_L2,
    OK_WIRELESS_ROUTED,
    PORT_UNPATCHED,
    L1_CABLE_BROKEN,
    DEVICE_UNPOWERED,
    POE_BUDGET_EXCEEDED,
    ADMIN_DOWN,
    STP_BLOCKED,
    LACP_SUSPENDED,
    NATIVE_VLAN_MISMATCH,
    VLAN_NOT_ON_TRUNK,
    NO_L2_PATH,
    IP_CONFLICT,
    NO_SUBNET_FOR_VLAN,
    NO_L3_GATEWAY,
    NO_ROUTE_TO_DEST,
    TTL_EXCEEDED,
    ACL_DENIED,
    SSID_DISABLED,
    UNKNOWN_ENDPOINT
}
