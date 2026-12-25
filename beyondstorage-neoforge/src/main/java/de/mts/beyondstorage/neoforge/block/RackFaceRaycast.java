package de.mts.beyondstorage.neoforge.block;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.rack.RackState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Pure, independently testable front-face raycast and placement math for the hollow 16U
 * {@code server_rack}.
 *
 * <p>Coordinates are projected onto the rack's front face from the viewer's perspective looking
 * directly at the cabinet: {@code frontX} runs left-to-right ({@code 0..15}, rails at {@code 0}
 * and {@code 15}) and {@code targetU} runs bottom-to-top ({@code 0..15}).
 */
public final class RackFaceRaycast {
    public record FrontHit(boolean isFront, int frontX, int targetU, boolean onRail) {
        public static final FrontHit MISS = new FrontHit(false, -1, -1, false);
    }

    private RackFaceRaycast() {
    }

    public static FrontHit resolve(Direction rackFacing, BlockPos pos, BlockHitResult hit) {
        Vec3 loc = hit.getLocation();
        return resolve(
                rackFacing,
                hit.getDirection(),
                loc.x - pos.getX(),
                loc.y - pos.getY(),
                loc.z - pos.getZ()
        );
    }

    public static FrontHit resolve(
            Direction rackFacing,
            Direction hitFace,
            double localX,
            double localY,
            double localZ
    ) {
        if (!rackFacing.getAxis().isHorizontal() || hitFace != rackFacing) {
            return FrontHit.MISS;
        }
        double uHoriz = switch (rackFacing) {
            case NORTH -> 1.0 - localX;
            case SOUTH -> localX;
            case WEST -> localZ;
            case EAST -> 1.0 - localZ;
            default -> localX;
        };
        int frontX = Math.clamp((int) Math.floor(uHoriz * 16.0), 0, 15);
        int targetU = Math.clamp((int) Math.floor(localY * 16.0), 0, 15);
        boolean onRail = (frontX == 0 || frontX == 15);
        return new FrontHit(true, frontX, targetU, onRail);
    }

    /**
     * Finds the best contiguous {@code heightU}-slot placement starting near {@code targetU}.
     *
     * <ol>
     *     <li>Clamps {@code targetU} into {@code [0, 16 - heightU]} and returns it if free.</li>
     *     <li>Otherwise searches outward by minimal distance ({@code clampedStart - d}, then {@code clampedStart + d}).</li>
     *     <li>Returns {@code -1} if no contiguous span of {@code heightU} slots fits.</li>
     * </ol>
     */
    public static int resolvePlacementBaseU(int occupiedMask, int targetU, int heightU) {
        if (heightU < 1 || heightU > CoreConstants.RACK_UNITS) {
            return -1;
        }
        int maxBase = CoreConstants.RACK_UNITS - heightU;
        int clampedStart = Math.clamp(targetU, 0, maxBase);
        if ((occupiedMask & RackState.spanMask(clampedStart, heightU)) == 0) {
            return clampedStart;
        }
        for (int delta = 1; delta < CoreConstants.RACK_UNITS; delta++) {
            int below = clampedStart - delta;
            if (below >= 0 && (occupiedMask & RackState.spanMask(below, heightU)) == 0) {
                return below;
            }
            int above = clampedStart + delta;
            if (above <= maxBase && (occupiedMask & RackState.spanMask(above, heightU)) == 0) {
                return above;
            }
        }
        return -1;
    }

    /**
     * Rotates a North-facing local pixel box ({@code 0..16}, front at {@code Z = 0}) into world
     * space around the block center for the given horizontal rack {@code facing}.
     */
    public static VoxelShape rotateLocalBoxToWorldShape(
            Direction facing,
            double x0, double y0, double z0,
            double x1, double y1, double z1
    ) {
        return switch (facing) {
            case SOUTH -> Block.box(16.0 - x1, y0, 16.0 - z1, 16.0 - x0, y1, 16.0 - z0);
            case EAST -> Block.box(16.0 - z1, y0, x0, 16.0 - z0, y1, x1);
            case WEST -> Block.box(z0, y0, 16.0 - x1, z1, y1, 16.0 - x0);
            default -> Block.box(x0, y0, z0, x1, y1, z1);
        };
    }
}
