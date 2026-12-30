package de.mts.beyondstorage.core.controlplane;

/**
 * Immutable IPv4 subnet definition bound to an IEEE 802.1Q VLAN with optional DHCP pool bounds.
 */
public record SubnetDefinition(
        int subnetId,
        String name,
        int vlanId,
        int networkIpv4,
        int prefixLength,
        int gatewayIpv4,
        boolean dhcpEnabled,
        int dhcpRangeStart,
        int dhcpRangeEnd
) {
    public static final int MIN_VLAN_ID = 1;
    public static final int MAX_VLAN_ID = 4094;
    public static final int MIN_PREFIX_LENGTH = 1;
    public static final int MAX_PREFIX_LENGTH = 30;

    private static final SubnetDefinition DEFAULT_LAN = new SubnetDefinition(
            1,
            "Default-LAN",
            1,
            Ipv4Cidr.parse("10.0.1.0"),
            24,
            Ipv4Cidr.parse("10.0.1.1"),
            true,
            Ipv4Cidr.parse("10.0.1.100"),
            Ipv4Cidr.parse("10.0.1.250")
    );

    public SubnetDefinition {
        if (subnetId < 0) {
            throw new IllegalArgumentException("subnetId must be >= 0, got " + subnetId);
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name must not be null or blank");
        }
        name = name.trim();
        if (vlanId < MIN_VLAN_ID || vlanId > MAX_VLAN_ID) {
            throw new IllegalArgumentException("vlanId must be in 1..4094, got " + vlanId);
        }
        if (prefixLength < MIN_PREFIX_LENGTH || prefixLength > MAX_PREFIX_LENGTH) {
            throw new IllegalArgumentException("prefixLength must be in 1..30, got " + prefixLength);
        }
        networkIpv4 = Ipv4Cidr.networkOf(networkIpv4, prefixLength);
        if (!Ipv4Cidr.isValidHost(networkIpv4, prefixLength, gatewayIpv4)) {
            throw new IllegalArgumentException(
                    "gatewayIpv4 " + Ipv4Cidr.format(gatewayIpv4)
                            + " must be a valid host inside " + Ipv4Cidr.formatCidr(networkIpv4, prefixLength)
            );
        }
        if (dhcpEnabled) {
            if (!Ipv4Cidr.isValidHost(networkIpv4, prefixLength, dhcpRangeStart)) {
                throw new IllegalArgumentException(
                        "dhcpRangeStart " + Ipv4Cidr.format(dhcpRangeStart)
                                + " must be a valid host inside " + Ipv4Cidr.formatCidr(networkIpv4, prefixLength)
                );
            }
            if (!Ipv4Cidr.isValidHost(networkIpv4, prefixLength, dhcpRangeEnd)) {
                throw new IllegalArgumentException(
                        "dhcpRangeEnd " + Ipv4Cidr.format(dhcpRangeEnd)
                                + " must be a valid host inside " + Ipv4Cidr.formatCidr(networkIpv4, prefixLength)
                );
            }
            if (Integer.compareUnsigned(dhcpRangeStart, dhcpRangeEnd) > 0) {
                throw new IllegalArgumentException(
                        "dhcpRangeStart " + Ipv4Cidr.format(dhcpRangeStart)
                                + " must be <= dhcpRangeEnd " + Ipv4Cidr.format(dhcpRangeEnd)
                );
            }
        }
    }

    /**
     * Returns the default LAN subnet: {@code subnetId=1, name="Default-LAN", vlanId=1, 10.0.1.0/24,
     * gateway=10.0.1.1, DHCP 10.0.1.100..10.0.1.250}.
     */
    public static SubnetDefinition defaultLan() {
        return DEFAULT_LAN;
    }

    /**
     * Returns {@code true} if {@code ipv4} lies inside this subnet's CIDR prefix. Zero allocations.
     */
    public boolean containsIpv4(int ipv4) {
        return Ipv4Cidr.contains(this.networkIpv4, this.prefixLength, ipv4);
    }
}
