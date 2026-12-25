package de.mts.beyondstorage.neoforge.block;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pure, FML-free sub-part geometry, slab raycasting, hit resolution, and AE2-style attachment
 * placement math for {@code network_cable} conduits carrying up to 6 attached {@code machine_gate}
 * buses.
 */
public final class CablePartRaycast {
    private static final double EPS = 1.0e-4;
    private static final double PX = 1.0 / 16.0;
    private static final double QUADRANT_MIN = 7.0 / 16.0;
    private static final double QUADRANT_MAX = 9.0 / 16.0;
    private static final int MASK_6 = 0x3F;

    private static final Direction[] DIRS = Direction.values();

    private static final Box CORE_BOX = boxPx(6, 6, 6, 10, 10, 10);

    // Indexed by Direction#get3DDataValue(): 0=DOWN, 1=UP, 2=NORTH, 3=SOUTH, 4=WEST, 5=EAST.
    private static final Box[] ARM_BOXES = new Box[]{
            boxPx(6, 0, 6, 10, 6, 10),    // DOWN
            boxPx(6, 10, 6, 10, 16, 10),  // UP
            boxPx(6, 6, 0, 10, 10, 6),    // NORTH
            boxPx(6, 6, 10, 10, 10, 16),  // SOUTH
            boxPx(0, 6, 6, 6, 10, 10),    // WEST
            boxPx(10, 6, 6, 16, 10, 10)   // EAST
    };

    private static final Box[] BUS_PLATE_BOXES = new Box[]{
            boxPx(3, 0, 3, 13, 2, 13),    // DOWN
            boxPx(3, 14, 3, 13, 16, 13),  // UP
            boxPx(3, 3, 0, 13, 13, 2),    // NORTH
            boxPx(3, 3, 14, 13, 13, 16),  // SOUTH
            boxPx(0, 3, 3, 2, 13, 13),    // WEST
            boxPx(14, 3, 3, 16, 13, 13)   // EAST
    };

    private static final Box[] BUS_NECK_BOXES = new Box[]{
            boxPx(6, 2, 6, 10, 6, 10),    // DOWN
            boxPx(6, 10, 6, 10, 14, 10),  // UP
            boxPx(6, 6, 2, 10, 10, 6),    // NORTH
            boxPx(6, 6, 10, 10, 10, 14),  // SOUTH
            boxPx(2, 6, 6, 6, 10, 10),    // WEST
            boxPx(10, 6, 6, 14, 10, 10)   // EAST
    };

    private static final VoxelShape CORE_SHAPE = CORE_BOX.toVoxelShape();
    private static final VoxelShape[] ARM_SHAPES = buildArmShapes();
    private static final VoxelShape[] BUS_SHAPES = buildBusShapes();
    private static final Map<Integer, VoxelShape> COMPOSITE_SHAPE_CACHE = new ConcurrentHashMap<>();

    public enum PartKind {
        NONE,
        CORE,
        CABLE_ARM,
        MACHINE_GATE
    }

    public record CableHit(PartKind kind, @Nullable Direction side, double tMin) {
        public static final CableHit NONE = new CableHit(PartKind.NONE, null, Double.POSITIVE_INFINITY);
    }

    private record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        VoxelShape toVoxelShape() {
            return Shapes.box(this.minX, this.minY, this.minZ, this.maxX, this.maxY, this.maxZ);
        }

        boolean contains(double x, double y, double z, double eps) {
            return x >= this.minX - eps && x <= this.maxX + eps
                    && y >= this.minY - eps && y <= this.maxY + eps
                    && z >= this.minZ - eps && z <= this.maxZ + eps;
        }

        double intersectRay(Vec3 start, double dx, double dy, double dz) {
            double tEnter = 0.0;
            double tExit = 1.0;

            if (dx == 0.0) {
                if (start.x < this.minX - EPS || start.x > this.maxX + EPS) {
                    return Double.POSITIVE_INFINITY;
                }
            } else {
                double inv = 1.0 / dx;
                double t0 = (this.minX - start.x) * inv;
                double t1 = (this.maxX - start.x) * inv;
                if (t0 > t1) {
                    double tmp = t0;
                    t0 = t1;
                    t1 = tmp;
                }
                if (t0 > tEnter) tEnter = t0;
                if (t1 < tExit) tExit = t1;
                if (tEnter > tExit) return Double.POSITIVE_INFINITY;
            }

            if (dy == 0.0) {
                if (start.y < this.minY - EPS || start.y > this.maxY + EPS) {
                    return Double.POSITIVE_INFINITY;
                }
            } else {
                double inv = 1.0 / dy;
                double t0 = (this.minY - start.y) * inv;
                double t1 = (this.maxY - start.y) * inv;
                if (t0 > t1) {
                    double tmp = t0;
                    t0 = t1;
                    t1 = tmp;
                }
                if (t0 > tEnter) tEnter = t0;
                if (t1 < tExit) tExit = t1;
                if (tEnter > tExit) return Double.POSITIVE_INFINITY;
            }

            if (dz == 0.0) {
                if (start.z < this.minZ - EPS || start.z > this.maxZ + EPS) {
                    return Double.POSITIVE_INFINITY;
                }
            } else {
                double inv = 1.0 / dz;
                double t0 = (this.minZ - start.z) * inv;
                double t1 = (this.maxZ - start.z) * inv;
                if (t0 > t1) {
                    double tmp = t0;
                    t0 = t1;
                    t1 = tmp;
                }
                if (t0 > tEnter) tEnter = t0;
                if (t1 < tExit) tExit = t1;
                if (tEnter > tExit) return Double.POSITIVE_INFINITY;
            }

            return tEnter;
        }
    }

    private CablePartRaycast() {
    }

    public static int bit(Direction side) {
        return 1 << side.get3DDataValue();
    }

    public static VoxelShape getCoreShape() {
        return CORE_SHAPE;
    }

    public static VoxelShape getArmShape(Direction side) {
        return ARM_SHAPES[side.get3DDataValue()];
    }

    public static VoxelShape getBusShape(Direction side) {
        return BUS_SHAPES[side.get3DDataValue()];
    }

    public static VoxelShape buildCompositeShape(int armMask, int busMask) {
        int cleanBus = busMask & MASK_6;
        int effectiveArms = (armMask & ~cleanBus) & MASK_6;
        int key = effectiveArms | (cleanBus << 6);
        return COMPOSITE_SHAPE_CACHE.computeIfAbsent(key, k -> {
            int arms = k & MASK_6;
            int buses = (k >>> 6) & MASK_6;
            VoxelShape shape = CORE_SHAPE;
            for (int i = 0; i < 6; i++) {
                int b = 1 << i;
                if ((buses & b) != 0) {
                    shape = Shapes.or(shape, BUS_SHAPES[i]);
                } else if ((arms & b) != 0) {
                    shape = Shapes.or(shape, ARM_SHAPES[i]);
                }
            }
            return shape;
        });
    }

    public static CableHit raycast(Vec3 localStart, Vec3 localEnd, int armMask, int busMask) {
        double dx = localEnd.x - localStart.x;
        double dy = localEnd.y - localStart.y;
        double dz = localEnd.z - localStart.z;

        int cleanBus = busMask & MASK_6;
        int effectiveArms = (armMask & ~cleanBus) & MASK_6;

        CableHit best = CableHit.NONE;

        for (Direction dir : DIRS) {
            int idx = dir.get3DDataValue();
            if ((cleanBus & (1 << idx)) == 0) {
                continue;
            }
            double tPlate = BUS_PLATE_BOXES[idx].intersectRay(localStart, dx, dy, dz);
            double tNeck = BUS_NECK_BOXES[idx].intersectRay(localStart, dx, dy, dz);
            double t = Math.min(tPlate, tNeck);
            if (t < best.tMin()) {
                best = new CableHit(PartKind.MACHINE_GATE, dir, t);
            }
        }

        for (Direction dir : DIRS) {
            int idx = dir.get3DDataValue();
            if ((effectiveArms & (1 << idx)) == 0) {
                continue;
            }
            double t = ARM_BOXES[idx].intersectRay(localStart, dx, dy, dz);
            if (t < best.tMin()) {
                best = new CableHit(PartKind.CABLE_ARM, dir, t);
            }
        }

        double tCore = CORE_BOX.intersectRay(localStart, dx, dy, dz);
        if (tCore < best.tMin()) {
            best = new CableHit(PartKind.CORE, null, tCore);
        }

        return best;
    }

    public static CableHit resolveHit(Vec3 localHit, Direction hitFace, int armMask, int busMask) {
        double px = localHit.x - hitFace.getStepX() * EPS;
        double py = localHit.y - hitFace.getStepY() * EPS;
        double pz = localHit.z - hitFace.getStepZ() * EPS;

        int cleanBus = busMask & MASK_6;
        int effectiveArms = (armMask & ~cleanBus) & MASK_6;

        for (Direction dir : DIRS) {
            int idx = dir.get3DDataValue();
            if ((cleanBus & (1 << idx)) == 0) {
                continue;
            }
            if (BUS_PLATE_BOXES[idx].contains(px, py, pz, EPS)
                    || BUS_NECK_BOXES[idx].contains(px, py, pz, EPS)) {
                return new CableHit(PartKind.MACHINE_GATE, dir, 0.0);
            }
        }

        for (Direction dir : DIRS) {
            int idx = dir.get3DDataValue();
            if ((effectiveArms & (1 << idx)) == 0) {
                continue;
            }
            if (ARM_BOXES[idx].contains(px, py, pz, EPS)) {
                return new CableHit(PartKind.CABLE_ARM, dir, 0.0);
            }
        }

        if (CORE_BOX.contains(px, py, pz, EPS)) {
            return new CableHit(PartKind.CORE, null, 0.0);
        }

        return CableHit.NONE;
    }

    public static @Nullable Direction resolveAttachmentPlacementSide(
            Vec3 localHit,
            Direction hitFace,
            int armMask,
            int busMask,
            int adjacentTargetMask
    ) {
        CableHit hit = resolveHit(localHit, hitFace, armMask, busMask);
        if (hit.kind() == PartKind.MACHINE_GATE) {
            return null;
        }

        Direction candidate;
        if (hit.kind() == PartKind.CABLE_ARM && hit.side() != null) {
            candidate = hit.side();
        } else {
            candidate = pickQuadrantOrFace(localHit, hitFace, busMask, adjacentTargetMask);
        }

        return ((busMask & bit(candidate)) == 0) ? candidate : null;
    }

    private static Direction pickQuadrantOrFace(
            Vec3 localHit,
            Direction hitFace,
            int busMask,
            int adjacentTargetMask
    ) {
        Direction.Axis hitAxis = hitFace.getAxis();
        Direction bestDir = null;
        double bestDist = -1.0;

        if (hitAxis != Direction.Axis.X) {
            double dist = Math.abs(localHit.x - 0.5);
            if ((localHit.x < QUADRANT_MIN || localHit.x > QUADRANT_MAX) && dist > bestDist) {
                bestDist = dist;
                bestDir = (localHit.x < QUADRANT_MIN) ? Direction.WEST : Direction.EAST;
            }
        }
        if (hitAxis != Direction.Axis.Y) {
            double dist = Math.abs(localHit.y - 0.5);
            if ((localHit.y < QUADRANT_MIN || localHit.y > QUADRANT_MAX) && dist > bestDist) {
                bestDist = dist;
                bestDir = (localHit.y < QUADRANT_MIN) ? Direction.DOWN : Direction.UP;
            }
        }
        if (hitAxis != Direction.Axis.Z) {
            double dist = Math.abs(localHit.z - 0.5);
            if ((localHit.z < QUADRANT_MIN || localHit.z > QUADRANT_MAX) && dist > bestDist) {
                bestDist = dist;
                bestDir = (localHit.z < QUADRANT_MIN) ? Direction.NORTH : Direction.SOUTH;
            }
        }

        if (bestDir != null) {
            return bestDir;
        }

        Direction opposite = hitFace.getOpposite();
        if ((adjacentTargetMask & bit(hitFace)) == 0
                && (adjacentTargetMask & bit(opposite)) != 0
                && (busMask & bit(opposite)) == 0) {
            return opposite;
        }
        return hitFace;
    }

    private static Box boxPx(double x0, double y0, double z0, double x1, double y1, double z1) {
        return new Box(x0 * PX, y0 * PX, z0 * PX, x1 * PX, y1 * PX, z1 * PX);
    }

    private static VoxelShape[] buildArmShapes() {
        VoxelShape[] shapes = new VoxelShape[6];
        for (int i = 0; i < 6; i++) {
            shapes[i] = ARM_BOXES[i].toVoxelShape();
        }
        return shapes;
    }

    private static VoxelShape[] buildBusShapes() {
        VoxelShape[] shapes = new VoxelShape[6];
        for (int i = 0; i < 6; i++) {
            shapes[i] = Shapes.or(BUS_PLATE_BOXES[i].toVoxelShape(), BUS_NECK_BOXES[i].toVoxelShape());
        }
        return shapes;
    }
}
