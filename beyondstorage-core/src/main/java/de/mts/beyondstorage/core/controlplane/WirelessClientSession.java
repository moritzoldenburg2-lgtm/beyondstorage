package de.mts.beyondstorage.core.controlplane;

/**
 * Active wireless client association attached to an Access Point SSID.
 */
public record WirelessClientSession(
        long clientSessionId,
        String clientName,
        long apDeviceNodeId,
        int ssidId,
        int vlanId,
        int assignedIpv4,
        int rssiDbm,
        int signalBars,
        boolean interDimensional
) {
    public WirelessClientSession {
        clientName = (clientName == null) ? "" : clientName.trim();
        if (vlanId < 0 || vlanId > SubnetDefinition.MAX_VLAN_ID) {
            throw new IllegalArgumentException("vlanId must be in 0..4094, got " + vlanId);
        }
        if (signalBars < 0) {
            throw new IllegalArgumentException("signalBars must be >= 0, got " + signalBars);
        }
    }
}
