package de.mts.beyondstorage.core.controlplane;

/**
 * Learned MAC forwarding database (FDB) entry on a switch port within a VLAN.
 */
public record MacFdbEntry(
        long switchNodeId,
        long macAddress,
        int vlanId,
        int portIndex,
        long learnedFromDeviceId
) {
    public MacFdbEntry {
        if (vlanId < SubnetDefinition.MIN_VLAN_ID || vlanId > SubnetDefinition.MAX_VLAN_ID) {
            throw new IllegalArgumentException("vlanId must be in 1..4094, got " + vlanId);
        }
        if (portIndex < 0) {
            throw new IllegalArgumentException("portIndex must be >= 0, got " + portIndex);
        }
    }
}
