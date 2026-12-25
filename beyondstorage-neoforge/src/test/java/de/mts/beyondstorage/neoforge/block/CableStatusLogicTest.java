package de.mts.beyondstorage.neoforge.block;

import de.mts.beyondstorage.core.network.NetworkState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * FML-free unit tests for {@link CableStatus} covering load thresholds, UPS discharge override,
 * port overload conditions, colors, emissive flags, and {@link NetworkState} integration.
 */
class CableStatusLogicTest {

    @Test
    void computesAllFiveStatusThresholdsAndOverrides() {
        // OFFLINE when disconnected or unpowered
        assertEquals(CableStatus.OFFLINE, CableStatus.compute(false, true, 0, 10, false));
        assertEquals(CableStatus.OFFLINE, CableStatus.compute(true, false, 0, 10, false));
        assertEquals(CableStatus.OFFLINE, CableStatus.compute(true, false, 15, 10, true));

        // LOW_LOAD: 0%, 49%, and 0/0 ports
        assertEquals(CableStatus.LOW_LOAD, CableStatus.compute(true, true, 0, 100, false));
        assertEquals(CableStatus.LOW_LOAD, CableStatus.compute(true, true, 49, 100, false));
        assertEquals(CableStatus.LOW_LOAD, CableStatus.compute(true, true, 0, 0, false));

        // NOMINAL: 50%..79%
        assertEquals(CableStatus.NOMINAL, CableStatus.compute(true, true, 50, 100, false));
        assertEquals(CableStatus.NOMINAL, CableStatus.compute(true, true, 79, 100, false));

        // HIGH_LOAD: 80%..100% without deficit, or UPS discharging override
        assertEquals(CableStatus.HIGH_LOAD, CableStatus.compute(true, true, 80, 100, false));
        assertEquals(CableStatus.HIGH_LOAD, CableStatus.compute(true, true, 99, 100, false));
        assertEquals(CableStatus.HIGH_LOAD, CableStatus.compute(true, true, 100, 100, false));
        assertEquals(CableStatus.HIGH_LOAD, CableStatus.compute(true, true, 0, 100, true));
        assertEquals(CableStatus.HIGH_LOAD, CableStatus.compute(true, true, 20, 100, true));
        assertEquals(CableStatus.HIGH_LOAD, CableStatus.compute(true, true, 60, 100, true));
        assertEquals(CableStatus.HIGH_LOAD, CableStatus.compute(true, true, 0, 0, true));

        // OVERLOADED: used > provided (including 0 provided with used > 0), takes priority over UPS discharging
        assertEquals(CableStatus.OVERLOADED, CableStatus.compute(true, true, 11, 10, false));
        assertEquals(CableStatus.OVERLOADED, CableStatus.compute(true, true, 1, 0, false));
        assertEquals(CableStatus.OVERLOADED, CableStatus.compute(true, true, 15, 10, true));
    }

    @Test
    void mapsColorsAndEmissiveFlags() {
        assertEquals(0xFF1A1E26, CableStatus.colorArgb(CableStatus.OFFLINE));
        assertEquals(0xFF10B981, CableStatus.colorArgb(CableStatus.LOW_LOAD));
        assertEquals(0xFF22D3EE, CableStatus.colorArgb(CableStatus.NOMINAL));
        assertEquals(0xFFF59E0B, CableStatus.colorArgb(CableStatus.HIGH_LOAD));
        assertEquals(0xFFEF4444, CableStatus.colorArgb(CableStatus.OVERLOADED));

        assertFalse(CableStatus.isEmissive(CableStatus.OFFLINE));
        assertTrue(CableStatus.isEmissive(CableStatus.LOW_LOAD));
        assertTrue(CableStatus.isEmissive(CableStatus.NOMINAL));
        assertTrue(CableStatus.isEmissive(CableStatus.HIGH_LOAD));
        assertTrue(CableStatus.isEmissive(CableStatus.OVERLOADED));
    }

    @Test
    void fromNetworkStateHandlesNullUnpoweredAndDischarging() {
        assertEquals(CableStatus.OFFLINE, CableStatus.fromNetworkState(null));

        NetworkState state = new NetworkState(1L);
        assertEquals(CableStatus.LOW_LOAD, CableStatus.fromNetworkState(state));

        state.getPowerGrid().configureUps(10_000L, 1_000L);
        state.getPowerGrid().setStoredFe(5_000L);
        state.getPowerGrid().stepTick(0L, 100L);
        assertEquals(CableStatus.HIGH_LOAD, CableStatus.fromNetworkState(state));

        state.getPowerGrid().stepTick(0L, 50_000L);
        assertEquals(CableStatus.OFFLINE, CableStatus.fromNetworkState(state));
    }
}
