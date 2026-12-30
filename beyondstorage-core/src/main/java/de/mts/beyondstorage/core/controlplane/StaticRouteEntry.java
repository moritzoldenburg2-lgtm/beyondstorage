package de.mts.beyondstorage.core.controlplane;

/**
 * Immutable IPv4 static route entry installed on an L3 router.
 */
public record StaticRouteEntry(
        int routeId,
        long routerNodeId,
        int destinationNetworkIpv4,
        int prefixLength,
        int nextHopIpv4,
        int metric,
        boolean enabled
) {
    public StaticRouteEntry {
        if (prefixLength < 0 || prefixLength > 32) {
            throw new IllegalArgumentException("prefixLength must be in 0..32, got " + prefixLength);
        }
        if (metric < 0) {
            throw new IllegalArgumentException("metric must be >= 0, got " + metric);
        }
        destinationNetworkIpv4 = Ipv4Cidr.networkOf(destinationNetworkIpv4, prefixLength);
    }

    /**
     * Returns {@code true} if this route is enabled and matches {@code dstIpv4}.
     * Zero allocations.
     */
    public boolean matches(int dstIpv4) {
        return this.enabled && Ipv4Cidr.contains(this.destinationNetworkIpv4, this.prefixLength, dstIpv4);
    }
}
