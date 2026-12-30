package de.mts.beyondstorage.core.controlplane;

import java.util.List;
import java.util.Objects;

/**
 * Immutable snapshot of a managed device in the control-plane topology graph.
 */
public record ControlPlaneDevice(
        long deviceNodeId,
        DeviceRole role,
        String hostname,
        String modelId,
        int rackColumnIndex,
        long rackId,
        int baseU,
        boolean devicePowered,
        long poeBudgetFePerTick,
        long poeDrawFePerTick,
        long backplaneMbps,
        long l3ThroughputMbps,
        List<DevicePortDescriptor> ports,
        int staticIpv4,
        int staticPrefixLen,
        int staticGatewayIpv4
) {
    public ControlPlaneDevice {
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(hostname, "hostname");
        if (hostname.isBlank()) {
            throw new IllegalArgumentException("hostname must not be blank");
        }
        Objects.requireNonNull(modelId, "modelId");
        if (modelId.isBlank()) {
            throw new IllegalArgumentException("modelId must not be blank");
        }
        if (rackColumnIndex < -1) {
            throw new IllegalArgumentException("rackColumnIndex must be >= -1: " + rackColumnIndex);
        }
        if (baseU < -1) {
            throw new IllegalArgumentException("baseU must be >= -1: " + baseU);
        }
        if (poeBudgetFePerTick < 0L) {
            throw new IllegalArgumentException("poeBudgetFePerTick must be >= 0: " + poeBudgetFePerTick);
        }
        if (poeDrawFePerTick < 0L) {
            throw new IllegalArgumentException("poeDrawFePerTick must be >= 0: " + poeDrawFePerTick);
        }
        if (backplaneMbps < 0L) {
            throw new IllegalArgumentException("backplaneMbps must be >= 0: " + backplaneMbps);
        }
        if (l3ThroughputMbps < 0L) {
            throw new IllegalArgumentException("l3ThroughputMbps must be >= 0: " + l3ThroughputMbps);
        }
        if (staticPrefixLen < 0 || staticPrefixLen > 32) {
            throw new IllegalArgumentException("staticPrefixLen must be in 0..32: " + staticPrefixLen);
        }
        ports = List.copyOf(Objects.requireNonNull(ports, "ports"));
        int count = ports.size();
        for (int i = 0; i < count; i++) {
            int portIndex = ports.get(i).portIndex();
            for (int j = i + 1; j < count; j++) {
                if (ports.get(j).portIndex() == portIndex) {
                    throw new IllegalArgumentException("Duplicate portIndex " + portIndex + " on device " + deviceNodeId);
                }
            }
        }
    }

    /**
     * Returns the port descriptor with the given {@code portIndex}, or {@code null} if absent.
     * Performs zero heap allocations.
     */
    public DevicePortDescriptor port(int index) {
        if (index >= 0 && index < ports.size()) {
            DevicePortDescriptor candidate = ports.get(index);
            if (candidate.portIndex() == index) {
                return candidate;
            }
        }
        for (int i = 0, n = ports.size(); i < n; i++) {
            DevicePortDescriptor candidate = ports.get(i);
            if (candidate.portIndex() == index) {
                return candidate;
            }
        }
        return null;
    }
}
