package de.mts.beyondstorage.core.rack.column;

import java.util.Objects;

/**
 * Discovered switch metadata and assigned operational role inside a rack column.
 */
public record RackColumnSwitchInfo(
        int switchInstanceIndex,
        RackSlotAddress slot,
        int linkClassMbps,
        int downlinkPorts,
        int uplinkPorts,
        boolean isL3Router,
        SwitchMountRole role
) {
    public RackColumnSwitchInfo {
        if (switchInstanceIndex < 0) {
            throw new IllegalArgumentException("switchInstanceIndex must be >= 0: " + switchInstanceIndex);
        }
        Objects.requireNonNull(slot, "slot");
        if (linkClassMbps < 0) {
            throw new IllegalArgumentException("linkClassMbps must be >= 0: " + linkClassMbps);
        }
        if (downlinkPorts < 0) {
            throw new IllegalArgumentException("downlinkPorts must be >= 0: " + downlinkPorts);
        }
        if (uplinkPorts < 0) {
            throw new IllegalArgumentException("uplinkPorts must be >= 0: " + uplinkPorts);
        }
        Objects.requireNonNull(role, "role");
    }

    public boolean isActiveTor() {
        return role.isActiveTor();
    }

    public long downlinkBackplaneMbps() {
        return (long) downlinkPorts * (long) linkClassMbps;
    }

    public long uplinkCapacityMbps() {
        return (long) uplinkPorts * (long) linkClassMbps;
    }
}
