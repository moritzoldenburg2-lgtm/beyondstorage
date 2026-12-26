package de.mts.beyondstorage.neoforge.block;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link TopLoaderGeometry} verifying cached shapes, front-plate detection,
 * out-of-bounds rejection, and bay-box-to-raycast roundtrip across all 4 horizontal facings.
 */
class TopLoaderGeometryTest {
    private static final Direction[] HORIZONTAL = {
            Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST
    };
    private static final int[] SAMPLE_BASE_U = {0, 4, 8, 12};

    @Test
    void raycastsEveryBayCenterBackToExactSlotIndexAcrossAllFacingsAndHeights() {
        for (Direction facing : HORIZONTAL) {
            for (int baseU : SAMPLE_BASE_U) {
                for (int slot = 0; slot < TopLoaderGeometry.BAY_COUNT; slot++) {
                    AABB bay = TopLoaderGeometry.bayBoxWorldLocal(facing, baseU, slot);
                    double cx = (bay.minX + bay.maxX) * 0.5;
                    double cz = (bay.minZ + bay.maxZ) * 0.5;
                    assertEquals(
                            (baseU + TopLoaderGeometry.DRAWER_HEIGHT_U) / 16.0,
                            bay.maxY,
                            1.0e-9
                    );
                    int expectedSlot = slot;
                    assertEquals(
                            expectedSlot,
                            TopLoaderGeometry.raycastBay(facing, baseU, cx, bay.maxY, cz, Direction.UP),
                            () -> "facing=" + facing + " baseU=" + baseU + " slot=" + expectedSlot
                    );
                }
            }
        }
    }

    @Test
    void raycastsCornersAndCenterInNorthLocalSpace() {
        double topY = (4 + TopLoaderGeometry.DRAWER_HEIGHT_U) / 16.0;
        // Corner bays: 0 (row 0, col 0), 11 (row 0, col 11), 48 (row 4, col 0), 59 (row 4, col 11)
        assertEquals(0, TopLoaderGeometry.raycastBay(Direction.NORTH, 4, 2.5 / 16.0, topY, 3.0 / 16.0, Direction.UP));
        assertEquals(11, TopLoaderGeometry.raycastBay(Direction.NORTH, 4, 13.5 / 16.0, topY, 3.0 / 16.0, Direction.UP));
        assertEquals(48, TopLoaderGeometry.raycastBay(Direction.NORTH, 4, 2.5 / 16.0, topY, 11.0 / 16.0, Direction.UP));
        assertEquals(59, TopLoaderGeometry.raycastBay(Direction.NORTH, 4, 13.5 / 16.0, topY, 11.0 / 16.0, Direction.UP));
        // Center bay: row 2, col 5 -> 29
        assertEquals(29, TopLoaderGeometry.raycastBay(Direction.NORTH, 4, 7.5 / 16.0, topY, 7.0 / 16.0, Direction.UP));
    }

    @Test
    void rejectsOutOfBoundsWrongFaceAndWrongHeight() {
        double topY = (4 + TopLoaderGeometry.DRAWER_HEIGHT_U) / 16.0;

        // Outside bay grid on top face
        assertEquals(-1, TopLoaderGeometry.raycastBay(Direction.NORTH, 4, 1.99 / 16.0, topY, 5.0 / 16.0, Direction.UP));
        assertEquals(-1, TopLoaderGeometry.raycastBay(Direction.NORTH, 4, 14.0 / 16.0, topY, 5.0 / 16.0, Direction.UP));
        assertEquals(-1, TopLoaderGeometry.raycastBay(Direction.NORTH, 4, 5.0 / 16.0, topY, 1.99 / 16.0, Direction.UP));
        assertEquals(-1, TopLoaderGeometry.raycastBay(Direction.NORTH, 4, 5.0 / 16.0, topY, 12.0 / 16.0, Direction.UP));

        // Non-UP faces
        for (Direction face : Direction.values()) {
            if (face == Direction.UP) {
                continue;
            }
            assertEquals(-1, TopLoaderGeometry.raycastBay(Direction.NORTH, 4, 5.0 / 16.0, topY, 5.0 / 16.0, face));
        }

        // Wrong Y beyond tolerance (0.015)
        assertEquals(-1, TopLoaderGeometry.raycastBay(Direction.NORTH, 4, 5.0 / 16.0, topY + 0.02, 5.0 / 16.0, Direction.UP));
        assertEquals(-1, TopLoaderGeometry.raycastBay(Direction.NORTH, 4, 5.0 / 16.0, topY - 0.02, 5.0 / 16.0, Direction.UP));

        // Invalid facing / baseU
        assertEquals(-1, TopLoaderGeometry.raycastBay(Direction.UP, 4, 5.0 / 16.0, topY, 5.0 / 16.0, Direction.UP));
        assertEquals(-1, TopLoaderGeometry.raycastBay(null, 4, 5.0 / 16.0, topY, 5.0 / 16.0, Direction.UP));
        assertEquals(-1, TopLoaderGeometry.raycastBay(Direction.NORTH, -1, 5.0 / 16.0, 3.0 / 16.0, 5.0 / 16.0, Direction.UP));
        assertEquals(-1, TopLoaderGeometry.raycastBay(Direction.NORTH, 13, 5.0 / 16.0, 17.0 / 16.0, 5.0 / 16.0, Direction.UP));

        // Out-of-range slotIndex throws
        assertThrows(IllegalArgumentException.class, () -> TopLoaderGeometry.bayBoxWorldLocal(Direction.NORTH, 0, -1));
        assertThrows(IllegalArgumentException.class, () -> TopLoaderGeometry.bayBoxWorldLocal(Direction.NORTH, 0, 60));
    }

    @Test
    void detectsFrontPlateHitOnlyOnMatchingHorizontalFacing() {
        for (Direction facing : HORIZONTAL) {
            for (Direction face : Direction.values()) {
                assertEquals(facing == face, TopLoaderGeometry.isFrontPlateHit(facing, face));
            }
        }
        assertFalse(TopLoaderGeometry.isFrontPlateHit(Direction.UP, Direction.UP));
        assertFalse(TopLoaderGeometry.isFrontPlateHit(null, Direction.NORTH));
        assertFalse(TopLoaderGeometry.isFrontPlateHit(Direction.NORTH, null));
    }

    @Test
    void cachesNonEmptyShapesAndAlignsHighlightBox() {
        for (Direction facing : HORIZONTAL) {
            for (int baseU = TopLoaderGeometry.MIN_BASE_U; baseU <= TopLoaderGeometry.MAX_BASE_U; baseU++) {
                VoxelShape first = TopLoaderGeometry.buildShape(facing, baseU);
                VoxelShape second = TopLoaderGeometry.buildShape(facing, baseU);
                assertFalse(first.isEmpty());
                assertSame(first, second);
            }
        }
        // Highlight box matches X/Z footprint of bayBoxWorldLocal with crisp vertical relief
        AABB bay = TopLoaderGeometry.bayBoxWorldLocal(Direction.EAST, 8, 17);
        AABB highlight = TopLoaderGeometry.bayTopHighlightBox(Direction.EAST, 8, 17);
        assertEquals(bay.minX, highlight.minX, 1.0e-9);
        assertEquals(bay.maxX, highlight.maxX, 1.0e-9);
        assertEquals(bay.minZ, highlight.minZ, 1.0e-9);
        assertEquals(bay.maxZ, highlight.maxZ, 1.0e-9);
        assertTrue(highlight.minY > bay.minY && highlight.maxY > bay.maxY);
    }
}
