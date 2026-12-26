package de.mts.beyondstorage.core.rack.column;

import java.util.Objects;

/**
 * Network interface endpoint descriptor for a server or compute module mounted inside a rack
 * column, used by NIC-aware virtual patch assignment.
 */
public record ServerNicEndpoint(
        RackSlotAddress slot,
        int portCount,
        long perPortMbps,
        int vlanId
) {
    public ServerNicEndpoint {
        Objects.requireNonNull(slot, "slot");
        if (portCount < 0) {
            throw new IllegalArgumentException("portCount must be >= 0: " + portCount);
        }
        if (perPortMbps < 0L) {
            throw new IllegalArgumentException("perPortMbps must be >= 0: " + perPortMbps);
        }
        if (vlanId < VirtualPatchEntry.MIN_VLAN_ID || vlanId > VirtualPatchEntry.MAX_VLAN_ID) {
            throw new IllegalArgumentException(
                    "vlanId must be in " + VirtualPatchEntry.MIN_VLAN_ID
                            + ".." + VirtualPatchEntry.MAX_VLAN_ID + ": " + vlanId);
        }
    }

    public ServerNicEndpoint(RackSlotAddress slot, int portCount, long perPortMbps) {
        this(slot, portCount, perPortMbps, VirtualPatchEntry.DEFAULT_VLAN_ID);
    }
}
