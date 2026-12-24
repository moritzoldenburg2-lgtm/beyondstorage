package de.mts.beyondstorage.neoforge.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Pure mathematical helper mapping a {@code server_rack} hit position to local 16x16 front-face
 * coordinates ({@code pixelX: 0..15}, {@code targetU: 0..15} from bottom U0 to top U15).
 */
public final class RackRaycastHelper {
    public record RaycastHit(boolean frontFace, int pixelX, int targetU) {
        public boolean isRail() {
            return this.pixelX == 0 || this.pixelX == 15;
        }
    }

    private RackRaycastHelper() {
    }

    public static RaycastHit compute(Direction rackFacing, BlockPos pos, BlockHitResult hit) {
        Vec3 loc = hit.getLocation();
        return compute(
                rackFacing,
                hit.getDirection(),
                loc.x - pos.getX(),
                loc.y - pos.getY(),
                loc.z - pos.getZ()
        );
    }

    public static RaycastHit compute(
            Direction rackFacing,
            Direction hitFace,
            double localX,
            double localY,
            double localZ
    ) {
        boolean frontFace = (hitFace == rackFacing);
        int targetU = Math.clamp((int) Math.floor(localY * 16.0), 0, 15);
        double horiz = switch (rackFacing) {
            case NORTH -> 1.0 - localX;
            case SOUTH -> localX;
            case WEST -> localZ;
            case EAST -> 1.0 - localZ;
            default -> localX;
        };
        int pixelX = Math.clamp((int) Math.floor(horiz * 16.0), 0, 15);
        return new RaycastHit(frontFace, pixelX, targetU);
    }
}
