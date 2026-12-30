package de.mts.beyondstorage.core.controlplane;

import java.util.Objects;

/**
 * Compiled IPv4 lease assigned to a device port within a VLAN/subnet.
 */
public record CompiledIpLease(
        long deviceNodeId,
        int portIndex,
        int vlanId,
        int subnetId,
        int ipv4,
        int prefixLength,
        int gatewayIpv4,
        IpLeaseState state,
        long macAddress
) {
    public CompiledIpLease {
        if (portIndex < 0) {
            throw new IllegalArgumentException("portIndex must be >= 0, got " + portIndex);
        }
        if (vlanId < 0 || vlanId > SubnetDefinition.MAX_VLAN_ID) {
            throw new IllegalArgumentException("vlanId must be in 0..4094, got " + vlanId);
        }
        if (subnetId < 0) {
            throw new IllegalArgumentException("subnetId must be >= 0, got " + subnetId);
        }
        if (prefixLength < 0 || prefixLength > 32) {
            throw new IllegalArgumentException("prefixLength must be in 0..32, got " + prefixLength);
        }
        Objects.requireNonNull(state, "state must not be null");
    }
}
