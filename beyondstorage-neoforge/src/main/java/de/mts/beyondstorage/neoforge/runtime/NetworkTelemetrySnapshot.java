package de.mts.beyondstorage.neoforge.runtime;

import java.util.List;

/**
 * Immutable thread-safe telemetry snapshot for a logical Beyond Storage network.
 */
public record NetworkTelemetrySnapshot(
        long networkId,
        long anchorRackId,
        int rackCount,
        int nodeCount,
        int portsUsed,
        int portsProvided,
        long bandwidthPerTick,
        long feDemand,
        long storedFe,
        long upsCapacity,
        boolean powered,
        long totalItemUsed,
        long totalItemCap,
        long totalFluidUsed,
        long totalFluidCap,
        List<RackTelemetrySnapshot> racks
) {
    public NetworkTelemetrySnapshot {
        racks = List.copyOf(racks);
    }
}
