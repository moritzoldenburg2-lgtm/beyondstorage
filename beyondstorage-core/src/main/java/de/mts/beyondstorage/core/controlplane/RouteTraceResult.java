package de.mts.beyondstorage.core.controlplane;

import java.util.List;
import java.util.Objects;

/**
 * Result of a hop-by-hop control-plane route trace between two endpoints.
 */
public record RouteTraceResult(
        boolean reachable,
        RouteDiagnosticCode finalCode,
        long bottleneckMbps,
        int simulatedRttUs,
        int matchedAclRuleId,
        int grantedPermissions,
        List<RouteTraceHop> hops
) {
    public RouteTraceResult {
        Objects.requireNonNull(finalCode, "finalCode");
        if (bottleneckMbps < 0L) {
            throw new IllegalArgumentException("bottleneckMbps must be >= 0, got " + bottleneckMbps);
        }
        if (simulatedRttUs < 0) {
            throw new IllegalArgumentException("simulatedRttUs must be >= 0, got " + simulatedRttUs);
        }
        hops = (hops == null || hops.isEmpty()) ? List.of() : List.copyOf(hops);
    }
}
