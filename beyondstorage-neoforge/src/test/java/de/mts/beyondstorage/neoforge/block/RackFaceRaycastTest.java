package de.mts.beyondstorage.neoforge.block;

import de.mts.beyondstorage.core.rack.RackState;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link RackFaceRaycast} verifying all 4 horizontal rack facings, rail detection,
 * non-front rejection, and nearest-fit placement clamping.
 */
class RackFaceRaycastTest {

    @Test
    void resolvesFrontXOnRailAndTargetUAcrossAllFourFacings() {
        // NORTH (front Z = 0, viewer looks SOUTH: left = localX near 1, right = localX near 0)
        RackFaceRaycast.FrontHit nLeft = RackFaceRaycast.resolve(Direction.NORTH, Direction.NORTH, 0.99, 0.02, 0.0);
        assertTrue(nLeft.isFront());
        assertEquals(0, nLeft.frontX());
        assertTrue(nLeft.onRail());
        assertEquals(0, nLeft.targetU());

        RackFaceRaycast.FrontHit nMid = RackFaceRaycast.resolve(Direction.NORTH, Direction.NORTH, 0.5, 0.5, 0.0);
        assertTrue(nMid.isFront());
        assertEquals(8, nMid.frontX());
        assertFalse(nMid.onRail());
        assertEquals(8, nMid.targetU());

        RackFaceRaycast.FrontHit nRight = RackFaceRaycast.resolve(Direction.NORTH, Direction.NORTH, 0.01, 0.99, 0.0);
        assertEquals(15, nRight.frontX());
        assertTrue(nRight.onRail());
        assertEquals(15, nRight.targetU());

        // SOUTH (front Z = 1, viewer looks NORTH: left = localX near 0, right = localX near 1)
        RackFaceRaycast.FrontHit sLeft = RackFaceRaycast.resolve(Direction.SOUTH, Direction.SOUTH, 0.01, 0.25, 1.0);
        assertEquals(0, sLeft.frontX());
        assertTrue(sLeft.onRail());
        assertEquals(4, sLeft.targetU());

        RackFaceRaycast.FrontHit sRight = RackFaceRaycast.resolve(Direction.SOUTH, Direction.SOUTH, 0.99, 0.75, 1.0);
        assertEquals(15, sRight.frontX());
        assertTrue(sRight.onRail());
        assertEquals(12, sRight.targetU());

        // WEST (front X = 0, viewer looks EAST: left = localZ near 0, right = localZ near 1)
        RackFaceRaycast.FrontHit wLeft = RackFaceRaycast.resolve(Direction.WEST, Direction.WEST, 0.0, 0.125, 0.01);
        assertEquals(0, wLeft.frontX());
        assertTrue(wLeft.onRail());
        assertEquals(2, wLeft.targetU());

        RackFaceRaycast.FrontHit wRight = RackFaceRaycast.resolve(Direction.WEST, Direction.WEST, 0.0, 0.875, 0.99);
        assertEquals(15, wRight.frontX());
        assertTrue(wRight.onRail());
        assertEquals(14, wRight.targetU());

        // EAST (front X = 1, viewer looks WEST: left = localZ near 1, right = localZ near 0)
        RackFaceRaycast.FrontHit eLeft = RackFaceRaycast.resolve(Direction.EAST, Direction.EAST, 1.0, 0.375, 0.99);
        assertEquals(0, eLeft.frontX());
        assertTrue(eLeft.onRail());
        assertEquals(6, eLeft.targetU());

        RackFaceRaycast.FrontHit eRight = RackFaceRaycast.resolve(Direction.EAST, Direction.EAST, 1.0, 0.625, 0.01);
        assertEquals(15, eRight.frontX());
        assertTrue(eRight.onRail());
        assertEquals(10, eRight.targetU());

        // Non-front faces always return MISS
        assertEquals(RackFaceRaycast.FrontHit.MISS,
                RackFaceRaycast.resolve(Direction.NORTH, Direction.SOUTH, 0.5, 0.5, 1.0));
        assertEquals(RackFaceRaycast.FrontHit.MISS,
                RackFaceRaycast.resolve(Direction.NORTH, Direction.UP, 0.5, 1.0, 0.5));
        assertEquals(RackFaceRaycast.FrontHit.MISS,
                RackFaceRaycast.resolve(Direction.EAST, Direction.WEST, 0.0, 0.5, 0.5));
    }

    @Test
    void resolvePlacementBaseUClampsTopEdgeAvoidsCollisionsAndRejectsFullRack() {
        // Empty rack: exact placement
        assertEquals(5, RackFaceRaycast.resolvePlacementBaseU(0, 5, 2));
        // Top-edge clamping: target U14 with 4U module -> U12 (occupies U12..U15)
        assertEquals(12, RackFaceRaycast.resolvePlacementBaseU(0, 14, 4));
        assertEquals(15, RackFaceRaycast.resolvePlacementBaseU(0, 15, 1));

        // Collision avoidance: U4..U7 occupied, aiming U5 with 2U -> nearest free below is U2
        int occupied = RackState.spanMask(4, 4);
        assertEquals(2, RackFaceRaycast.resolvePlacementBaseU(occupied, 5, 2));
        // Aiming U7 with 2U -> U8 is distance 1 above, U2 is distance 5 below -> U8
        assertEquals(8, RackFaceRaycast.resolvePlacementBaseU(occupied, 7, 2));

        // Checkerboard full fragmentation: every even U occupied -> 2U cannot fit anywhere
        int checkerboard = 0b0101_0101_0101_0101;
        assertEquals(-1, RackFaceRaycast.resolvePlacementBaseU(checkerboard, 4, 2));
        assertEquals(1, RackFaceRaycast.resolvePlacementBaseU(checkerboard, 1, 1));

        // Completely full rack -> -1
        assertEquals(-1, RackFaceRaycast.resolvePlacementBaseU(0xFFFF, 0, 1));
    }
}
