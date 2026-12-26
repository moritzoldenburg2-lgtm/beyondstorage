package de.mts.beyondstorage.core.rack.column;

import java.util.Objects;

/**
 * Virtual patch-panel binding linking a rack column slot to an active ToR/MLAG switch downlink port.
 */
public record VirtualPatchEntry(
        RackSlotAddress sourceSlot,
        int switchInstanceIndex,
        int downlinkPortIndex,
        long negotiatedMbps,
        int vlanId
) {
    public static final int DEFAULT_VLAN_ID = 1;
    public static final int MIN_VLAN_ID = 1;
    public static final int MAX_VLAN_ID = 4094;

    public VirtualPatchEntry {
        Objects.requireNonNull(sourceSlot, "sourceSlot");
        if (switchInstanceIndex < 0) {
            throw new IllegalArgumentException("switchInstanceIndex must be >= 0: " + switchInstanceIndex);
        }
        if (downlinkPortIndex < 0) {
            throw new IllegalArgumentException("downlinkPortIndex must be >= 0: " + downlinkPortIndex);
        }
        if (negotiatedMbps < 0L) {
            throw new IllegalArgumentException("negotiatedMbps must be >= 0: " + negotiatedMbps);
        }
        if (vlanId < MIN_VLAN_ID || vlanId > MAX_VLAN_ID) {
            throw new IllegalArgumentException(
                    "vlanId must be in " + MIN_VLAN_ID + ".." + MAX_VLAN_ID + ": " + vlanId);
        }
    }

    public VirtualPatchEntry(
            RackSlotAddress sourceSlot,
            int switchInstanceIndex,
            int downlinkPortIndex,
            long negotiatedMbps
    ) {
        this(sourceSlot, switchInstanceIndex, downlinkPortIndex, negotiatedMbps, DEFAULT_VLAN_ID);
    }
}
