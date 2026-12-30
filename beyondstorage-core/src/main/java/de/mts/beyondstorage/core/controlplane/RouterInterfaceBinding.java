package de.mts.beyondstorage.core.controlplane;

/**
 * Binding of a router port (or switched virtual interface / sub-interface) to a VLAN and subnet.
 */
public record RouterInterfaceBinding(
        long routerNodeId,
        int portIndex,
        int vlanId,
        int subnetId,
        boolean subInterfaceSvi
) {
    public RouterInterfaceBinding {
        if (portIndex < 0) {
            throw new IllegalArgumentException("portIndex must be >= 0, got " + portIndex);
        }
        if (vlanId < SubnetDefinition.MIN_VLAN_ID || vlanId > SubnetDefinition.MAX_VLAN_ID) {
            throw new IllegalArgumentException("vlanId must be in 1..4094, got " + vlanId);
        }
        if (subnetId < 0) {
            throw new IllegalArgumentException("subnetId must be >= 0, got " + subnetId);
        }
    }
}
