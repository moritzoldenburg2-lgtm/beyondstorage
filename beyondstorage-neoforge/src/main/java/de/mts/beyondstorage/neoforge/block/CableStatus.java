package de.mts.beyondstorage.neoforge.block;

import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import org.jspecify.annotations.Nullable;

/**
 * Compact 5-state optical status indicator for {@code network_cable} conduits driven by
 * network connectivity, power state, UPS discharge, and switch port utilization.
 */
public final class CableStatus {
    public static final byte OFFLINE = 0;
    public static final byte LOW_LOAD = 1;
    public static final byte NOMINAL = 2;
    public static final byte HIGH_LOAD = 3;
    public static final byte OVERLOADED = 4;

    private CableStatus() {
    }

    public static byte compute(
            boolean connected,
            boolean powered,
            int usedPorts,
            int providedPorts,
            boolean upsDischarging
    ) {
        if (!connected || !powered) {
            return OFFLINE;
        }
        if (usedPorts > providedPorts) {
            return OVERLOADED;
        }
        if (upsDischarging) {
            return HIGH_LOAD;
        }
        if (providedPorts <= 0) {
            return LOW_LOAD;
        }
        long pct = ((long) usedPorts * 100L) / (long) providedPorts;
        if (pct >= 80L) {
            return HIGH_LOAD;
        }
        if (pct >= 50L) {
            return NOMINAL;
        }
        return LOW_LOAD;
    }

    public static byte fromNetworkState(@Nullable NetworkState state) {
        if (state == null) {
            return OFFLINE;
        }
        return compute(
                true,
                state.getPowerGrid().isPowered(),
                state.getTotalPortsUsed(),
                state.getTotalPortsProvided(),
                state.getPowerGrid().isDischargingUps()
        );
    }

    public static int colorArgb(byte status) {
        return switch (status) {
            case LOW_LOAD -> UiTokens.STATUS_EMERALD;
            case NOMINAL -> UiTokens.ACCENT_CYAN;
            case HIGH_LOAD -> UiTokens.STATUS_AMBER;
            case OVERLOADED -> UiTokens.STATUS_CRIMSON;
            default -> UiTokens.LED_OFF;
        };
    }

    public static boolean isEmissive(byte status) {
        return status != OFFLINE;
    }
}
