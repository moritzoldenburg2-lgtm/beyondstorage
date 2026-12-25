package de.mts.beyondstorage.neoforge.runtime;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccessPointRangeTest {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";

    @Test
    void enforcesExactChebyshevChunkBoundariesIncludingDiagonals() {
        AccessPointRegistry registry = new AccessPointRegistry();
        // AP inside chunk (0, 0) with radius 4 chunks
        registry.upsert(NodePos.of(OVERWORLD, 8, 64, 8), 1L, 4, 40);

        // Exact axis boundary (4, 0) -> CONNECTED
        AccessPointRegistry.WirelessQueryResult axisIn = registry.querySignal(1L, OVERWORLD, 4, 0);
        assertTrue(axisIn.isConnected());
        assertEquals(4, axisIn.chebyshevDistance());
        assertEquals(4, axisIn.nearestRangeChunks());

        // Exact diagonal corner (4, 4) -> CONNECTED (Chebyshev = max(4, 4) = 4)
        AccessPointRegistry.WirelessQueryResult diagIn = registry.querySignal(1L, OVERWORLD, 4, 4);
        assertTrue(diagIn.isConnected());
        assertEquals(4, diagIn.chebyshevDistance());

        // Just outside (-5, 0) -> OUT_OF_RANGE
        AccessPointRegistry.WirelessQueryResult out = registry.querySignal(1L, OVERWORLD, -5, 0);
        assertFalse(out.isConnected());
        assertEquals(AccessPointRegistry.WirelessStatus.OUT_OF_RANGE, out.status());
        assertEquals(5, out.chebyshevDistance());
        assertEquals(4, out.nearestRangeChunks());
    }

    @Test
    void distinguishesUnboundNoApAndWrongDimension() {
        AccessPointRegistry registry = new AccessPointRegistry();

        assertEquals(AccessPointRegistry.WirelessStatus.UNBOUND,
                registry.querySignal(0L, OVERWORLD, 0, 0).status());
        assertEquals(AccessPointRegistry.WirelessStatus.NO_ACCESS_POINT,
                registry.querySignal(7L, OVERWORLD, 0, 0).status());

        registry.upsert(NodePos.of(OVERWORLD, 0, 64, 0), 7L, 8, 120);
        assertEquals(AccessPointRegistry.WirelessStatus.WRONG_DIMENSION,
                registry.querySignal(7L, NETHER, 0, 0).status());
    }

    @Test
    void roamingSelectsStrongestNormalizedSignalAcrossMultipleAps() {
        AccessPointRegistry registry = new AccessPointRegistry();
        // AP A at chunk (0, 0), range 4 -> at chunk (3, 0), ratio = 3/4 = 0.75
        NodePos apAPos = NodePos.of(OVERWORLD, 0, 64, 0);
        // AP B at chunk (10, 0), range 16 -> at chunk (3, 0), ratio = 7/16 = 0.4375 (stronger!)
        NodePos apBPos = NodePos.of(OVERWORLD, 160, 64, 0);
        registry.upsert(apAPos, 3L, 4, 40);
        registry.upsert(apBPos, 3L, 16, 360);

        AccessPointRegistry.WirelessQueryResult res = registry.querySignal(3L, OVERWORLD, 3, 0);
        assertTrue(res.isConnected());
        assertNotNull(res.bestAp());
        assertEquals(apBPos, res.bestAp().pos());
        assertEquals(7, res.chebyshevDistance());
        assertEquals(16, res.nearestRangeChunks());
    }
}
