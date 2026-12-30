package de.mts.beyondstorage.core.controlplane;

import java.util.Objects;

/**
 * Single hop recorded during a hop-by-hop control-plane route trace.
 */
public record RouteTraceHop(
        int hopIndex,
        long deviceNodeId,
        String deviceName,
        int portIndex,
        int vlanId,
        String action,
        long bottleneckMbps,
        RouteDiagnosticCode code
) {
    public RouteTraceHop {
        if (hopIndex < 0) {
            throw new IllegalArgumentException("hopIndex must be >= 0, got " + hopIndex);
        }
        deviceName = (deviceName == null) ? "" : deviceName;
        action = (action == null) ? "" : action;
        if (bottleneckMbps < 0L) {
            throw new IllegalArgumentException("bottleneckMbps must be >= 0, got " + bottleneckMbps);
        }
        Objects.requireNonNull(code, "code");
    }
}
