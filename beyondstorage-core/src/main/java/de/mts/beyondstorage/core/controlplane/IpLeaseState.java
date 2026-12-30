package de.mts.beyondstorage.core.controlplane;

/**
 * Assignment state of an IPv4 lease resolved by the control plane.
 */
public enum IpLeaseState {
    UNASSIGNED,
    DHCP_ACTIVE,
    STATIC_ACTIVE,
    IP_CONFLICT,
    NO_DHCP_POOL
}
