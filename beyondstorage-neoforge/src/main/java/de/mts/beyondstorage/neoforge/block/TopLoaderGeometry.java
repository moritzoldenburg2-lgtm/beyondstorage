package de.mts.beyondstorage.neoforge.block;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Single source of truth for the extended 4U 60-bay top-loader storage drawer geometry across all
 * four horizontal facings ({@code NORTH}, {@code SOUTH}, {@code EAST}, {@code WEST}).
 *
 * <p>In North-facing local pixel coordinates ({@code 0..16}, {@code -Z} is the drawer front away
 * from the rack and {@code +Z} attaches back to the rack):
 * <ul>
 *     <li>Body: {@code [1, baseU, 1] -> [15, baseU + 4, 16]}</li>
 *     <li>Left telescoping rail: {@code [0.5, baseU + 1.5, 2] -> [1.0, baseU + 2.5, 16]}</li>
 *     <li>Right telescoping rail: {@code [15.0, baseU + 1.5, 2] -> [15.5, baseU + 2.5, 16]}</li>
 *     <li>Top-face bay grid ({@code 12 × 5}, {@code slotIndex = row * 12 + col}):
 *         {@code X = [2 + col, 3 + col]}, {@code Z = [2 + row * 2, 4 + row * 2]} at
 *         {@code Y = baseU + 4}.</li>
 * </ul>
 *
 * <p>Horizontal rotation matches {@link RackFaceRaycast#rotateLocalBoxToWorldShape} exactly.
 */
public final class TopLoaderGeometry {
    public static final int COLS = 12;
    public static final int ROWS = 5;
    public static final int BAY_COUNT = COLS * ROWS;
    public static final int MIN_BASE_U = 0;
    public static final int MAX_BASE_U = 12;
    public static final int DRAWER_HEIGHT_U = 4;

    private static final double GRID_MIN_X_PX = 2.0;
    private static final double GRID_MAX_X_PX = 14.0;
    private static final double GRID_MIN_Z_PX = 2.0;
    private static final double GRID_MAX_Z_PX = 12.0;
    private static final double TOP_Y_EPSILON = 0.015;
    private static final double INV_16 = 1.0 / 16.0;

    private static final Direction[] HORIZONTAL_FACINGS = {
            Direction.NORTH,
            Direction.SOUTH,
            Direction.WEST,
            Direction.EAST
    };

    private static final VoxelShape[][] SHAPES = buildShapeCache();

    private TopLoaderGeometry() {
    }

    /**
     * Returns the precomputed, zero-allocation {@link VoxelShape} for the extended drawer at the
     * given horizontal {@code facing} and {@code baseU} (clamped to {@code 0..12}).
     */
    public static VoxelShape buildShape(Direction facing, int baseU) {
        int dirIdx = facingIndex(facing);
        int clampedBase = Math.clamp(baseU, MIN_BASE_U, MAX_BASE_U);
        return SHAPES[dirIdx][clampedBase];
    }

    /**
     * Returns the block-local ({@code [0..1]}) AABB covering the top portion of drive bay
     * {@code slotIndex} ({@code 0..59}), with its upper face flush at {@code (baseU + 4) / 16.0}.
     */
    public static AABB bayBoxWorldLocal(Direction facing, int baseU, int slotIndex) {
        int clampedBase = Math.clamp(baseU, MIN_BASE_U, MAX_BASE_U);
        return rotateBayBox(facing, slotIndex, clampedBase + 3.5, clampedBase + 4.0);
    }

    /**
     * Returns a slightly raised block-local ({@code [0..1]}) highlight box for crisp top-face
     * outline rendering of drive bay {@code slotIndex} ({@code 0..59}).
     */
    public static AABB bayTopHighlightBox(Direction facing, int baseU, int slotIndex) {
        int clampedBase = Math.clamp(baseU, MIN_BASE_U, MAX_BASE_U);
        return rotateBayBox(facing, slotIndex, clampedBase + 3.75, clampedBase + 4.03);
    }

    /**
     * Maps a block-local hit position ({@code [0..1]}) and face to a top-loader bay index
     * ({@code 0..59}), or {@code -1} if the hit is not on the drawer's top bay grid.
     */
    public static int raycastBay(
            @Nullable Direction facing,
            int baseU,
            double localX,
            double localY,
            double localZ,
            @Nullable Direction hitFace
    ) {
        if (facing == null || !facing.getAxis().isHorizontal() || hitFace != Direction.UP) {
            return -1;
        }
        if (baseU < MIN_BASE_U || baseU > MAX_BASE_U) {
            return -1;
        }
        double expectedTopY = (baseU + DRAWER_HEIGHT_U) * INV_16;
        if (Math.abs(localY - expectedTopY) > TOP_Y_EPSILON) {
            return -1;
        }

        double worldXPx = localX * 16.0;
        double worldZPx = localZ * 16.0;
        double xPx;
        double zPx;
        switch (facing) {
            case SOUTH -> {
                xPx = 16.0 - worldXPx;
                zPx = 16.0 - worldZPx;
            }
            case EAST -> {
                xPx = worldZPx;
                zPx = 16.0 - worldXPx;
            }
            case WEST -> {
                xPx = 16.0 - worldZPx;
                zPx = worldXPx;
            }
            default -> {
                xPx = worldXPx;
                zPx = worldZPx;
            }
        }

        if (xPx < GRID_MIN_X_PX || xPx >= GRID_MAX_X_PX || zPx < GRID_MIN_Z_PX || zPx >= GRID_MAX_Z_PX) {
            return -1;
        }

        int col = (int) Math.floor(xPx - GRID_MIN_X_PX);
        int row = (int) Math.floor((zPx - GRID_MIN_Z_PX) * 0.5);
        return row * COLS + col;
    }

    /**
     * Returns {@code true} when {@code hitFace} matches the drawer's horizontal front plate.
     */
    public static boolean isFrontPlateHit(@Nullable Direction facing, @Nullable Direction hitFace) {
        return facing != null && facing.getAxis().isHorizontal() && hitFace == facing;
    }

    private static VoxelShape[][] buildShapeCache() {
        VoxelShape[][] cache = new VoxelShape[HORIZONTAL_FACINGS.length][MAX_BASE_U + 1];
        for (int dirIdx = 0; dirIdx < HORIZONTAL_FACINGS.length; dirIdx++) {
            Direction dir = HORIZONTAL_FACINGS[dirIdx];
            for (int baseU = MIN_BASE_U; baseU <= MAX_BASE_U; baseU++) {
                double y0 = baseU;
                double y1 = baseU + DRAWER_HEIGHT_U;
                VoxelShape body = RackFaceRaycast.rotateLocalBoxToWorldShape(
                        dir, 1.0, y0, 1.0, 15.0, y1, 16.0
                );
                VoxelShape leftRail = RackFaceRaycast.rotateLocalBoxToWorldShape(
                        dir, 0.5, y0 + 1.5, 2.0, 1.0, y0 + 2.5, 16.0
                );
                VoxelShape rightRail = RackFaceRaycast.rotateLocalBoxToWorldShape(
                        dir, 15.0, y0 + 1.5, 2.0, 15.5, y0 + 2.5, 16.0
                );
                cache[dirIdx][baseU] = Shapes.or(body, leftRail, rightRail);
            }
        }
        return cache;
    }

    private static AABB rotateBayBox(Direction facing, int slotIndex, double y0Px, double y1Px) {
        if (slotIndex < 0 || slotIndex >= BAY_COUNT) {
            throw new IllegalArgumentException("Bay slotIndex out of range [0, " + (BAY_COUNT - 1) + "]: " + slotIndex);
        }
        int row = slotIndex / COLS;
        int col = slotIndex % COLS;
        double x0 = GRID_MIN_X_PX + col;
        double x1 = x0 + 1.0;
        double z0 = GRID_MIN_Z_PX + row * 2.0;
        double z1 = z0 + 2.0;

        double wx0;
        double wz0;
        double wx1;
        double wz1;
        switch (facing) {
            case SOUTH -> {
                wx0 = 16.0 - x1;
                wz0 = 16.0 - z1;
                wx1 = 16.0 - x0;
                wz1 = 16.0 - z0;
            }
            case EAST -> {
                wx0 = 16.0 - z1;
                wz0 = x0;
                wx1 = 16.0 - z0;
                wz1 = x1;
            }
            case WEST -> {
                wx0 = z0;
                wz0 = 16.0 - x1;
                wx1 = z1;
                wz1 = 16.0 - x0;
            }
            default -> {
                wx0 = x0;
                wz0 = z0;
                wx1 = x1;
                wz1 = z1;
            }
        }
        return new AABB(wx0 * INV_16, y0Px * INV_16, wz0 * INV_16, wx1 * INV_16, y1Px * INV_16, wz1 * INV_16);
    }

    private static int facingIndex(@Nullable Direction facing) {
        if (facing == null) {
            return 0;
        }
        return switch (facing) {
            case SOUTH -> 1;
            case WEST -> 2;
            case EAST -> 3;
            default -> 0;
        };
    }
}
