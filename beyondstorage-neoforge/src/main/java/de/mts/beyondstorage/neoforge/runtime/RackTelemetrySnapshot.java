package de.mts.beyondstorage.neoforge.runtime;

/**
 * Immutable thread-safe telemetry snapshot for a single 16U {@code server_rack}.
 */
public record RackTelemetrySnapshot(
        long rackId,
        NodePos pos,
        boolean anchorHost,
        int occupiedMask,
        int usedUnits,
        int moduleCount,
        int idleHeatHu,
        int currentHeatHu,
        int maxHeatHu,
        int coolingCapacityHu,
        double efficiency,
        byte coolingMode,
        boolean hasCoolingTower
) {
}
