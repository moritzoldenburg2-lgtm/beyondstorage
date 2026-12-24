package de.mts.beyondstorage.neoforge.block;

import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RackRaycastHelperTest {

    @Test
    void computesFrontFacePixelXAndTargetUAcrossAllHorizontalFacings() {
        // Looking directly at NORTH face (z=0): player's left is localX=1.0, right is localX=0.0
        RackRaycastHelper.RaycastHit northLeft = RackRaycastHelper.compute(Direction.NORTH, Direction.NORTH, 0.99, 0.01, 0.0);
        assertTrue(northLeft.frontFace());
        assertEquals(0, northLeft.pixelX());
        assertTrue(northLeft.isRail());
        assertEquals(0, northLeft.targetU());

        RackRaycastHelper.RaycastHit northRightTop = RackRaycastHelper.compute(Direction.NORTH, Direction.NORTH, 0.01, 0.99, 0.0);
        assertTrue(northRightTop.frontFace());
        assertEquals(15, northRightTop.pixelX());
        assertTrue(northRightTop.isRail());
        assertEquals(15, northRightTop.targetU());

        RackRaycastHelper.RaycastHit northMid = RackRaycastHelper.compute(Direction.NORTH, Direction.NORTH, 0.5, 0.5, 0.0);
        assertEquals(8, northMid.pixelX());
        assertFalse(northMid.isRail());
        assertEquals(8, northMid.targetU());

        // Looking directly at SOUTH face (z=1): left is localX=0.0, right is localX=1.0
        RackRaycastHelper.RaycastHit southLeft = RackRaycastHelper.compute(Direction.SOUTH, Direction.SOUTH, 0.01, 0.25, 1.0);
        assertTrue(southLeft.frontFace());
        assertEquals(0, southLeft.pixelX());
        assertTrue(southLeft.isRail());
        assertEquals(4, southLeft.targetU());

        RackRaycastHelper.RaycastHit southRight = RackRaycastHelper.compute(Direction.SOUTH, Direction.SOUTH, 0.99, 0.75, 1.0);
        assertEquals(15, southRight.pixelX());
        assertTrue(southRight.isRail());
        assertEquals(12, southRight.targetU());

        // Looking directly at WEST face (x=0): left is localZ=0.0, right is localZ=1.0
        RackRaycastHelper.RaycastHit westLeft = RackRaycastHelper.compute(Direction.WEST, Direction.WEST, 0.0, 0.125, 0.02);
        assertTrue(westLeft.frontFace());
        assertEquals(0, westLeft.pixelX());
        assertTrue(westLeft.isRail());
        assertEquals(2, westLeft.targetU());

        RackRaycastHelper.RaycastHit westInner = RackRaycastHelper.compute(Direction.WEST, Direction.WEST, 0.0, 0.625, 0.20);
        assertEquals(3, westInner.pixelX());
        assertFalse(westInner.isRail());
        assertEquals(10, westInner.targetU());

        // Looking directly at EAST face (x=1): left is localZ=1.0, right is localZ=0.0
        RackRaycastHelper.RaycastHit eastLeft = RackRaycastHelper.compute(Direction.EAST, Direction.EAST, 1.0, 0.0, 0.99);
        assertTrue(eastLeft.frontFace());
        assertEquals(0, eastLeft.pixelX());
        assertTrue(eastLeft.isRail());
        assertEquals(0, eastLeft.targetU());

        RackRaycastHelper.RaycastHit eastRight = RackRaycastHelper.compute(Direction.EAST, Direction.EAST, 1.0, 0.9375, 0.01);
        assertEquals(15, eastRight.pixelX());
        assertTrue(eastRight.isRail());
        assertEquals(15, eastRight.targetU());
    }

    @Test
    void clampsBoundaryCoordinatesAndFlagsNonFrontFaces() {
        RackRaycastHelper.RaycastHit zeroEdge = RackRaycastHelper.compute(Direction.SOUTH, Direction.SOUTH, 0.0, 0.0, 1.0);
        assertEquals(0, zeroEdge.pixelX());
        assertEquals(0, zeroEdge.targetU());
        assertTrue(zeroEdge.isRail());

        RackRaycastHelper.RaycastHit oneEdge = RackRaycastHelper.compute(Direction.SOUTH, Direction.SOUTH, 1.0, 1.0, 1.0);
        assertEquals(15, oneEdge.pixelX());
        assertEquals(15, oneEdge.targetU());
        assertTrue(oneEdge.isRail());

        RackRaycastHelper.RaycastHit backFace = RackRaycastHelper.compute(Direction.NORTH, Direction.SOUTH, 0.5, 0.5, 1.0);
        assertFalse(backFace.frontFace());

        RackRaycastHelper.RaycastHit topFace = RackRaycastHelper.compute(Direction.EAST, Direction.UP, 0.5, 1.0, 0.5);
        assertFalse(topFace.frontFace());
    }
}
