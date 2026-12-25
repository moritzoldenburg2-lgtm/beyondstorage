package de.mts.beyondstorage.neoforge.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Compatibility wrapper delegating to {@link RackFaceRaycast}.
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
        RackFaceRaycast.FrontHit fh = RackFaceRaycast.resolve(rackFacing, hitFace, localX, localY, localZ);
        if (fh.isFront()) {
            return new RaycastHit(true, fh.frontX(), fh.targetU());
        }
        int targetU = Math.clamp((int) Math.floor(localY * 16.0), 0, 15);
        double horiz = switch (rackFacing) {
            case NORTH -> 1.0 - localX;
            case SOUTH -> localX;
            case WEST -> localZ;
            case EAST -> 1.0 - localZ;
            default -> localX;
        };
        int pixelX = Math.clamp((int) Math.floor(horiz * 16.0), 0, 15);
        return new RaycastHit(false, pixelX, targetU);
    }
}
