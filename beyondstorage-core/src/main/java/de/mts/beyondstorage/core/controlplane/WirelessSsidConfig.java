package de.mts.beyondstorage.core.controlplane;

/**
 * Immutable SSID broadcast configuration hosted on a wireless Access Point.
 */
public record WirelessSsidConfig(
        int ssidId,
        long apDeviceNodeId,
        String ssidName,
        int vlanId,
        long maxBandwidthMbps,
        String passcodeOptional,
        boolean enabled
) {
    public WirelessSsidConfig {
        if (ssidName == null || ssidName.isBlank()) {
            throw new IllegalArgumentException("ssidName must not be null or blank");
        }
        ssidName = ssidName.trim();
        if (vlanId < SubnetDefinition.MIN_VLAN_ID || vlanId > SubnetDefinition.MAX_VLAN_ID) {
            throw new IllegalArgumentException("vlanId must be in 1..4094, got " + vlanId);
        }
        if (maxBandwidthMbps < 0L) {
            throw new IllegalArgumentException("maxBandwidthMbps must be >= 0, got " + maxBandwidthMbps);
        }
        passcodeOptional = (passcodeOptional == null) ? "" : passcodeOptional;
    }
}
