package de.mts.beyondstorage.neoforge.block;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * FML-free unit tests for {@link CablePartRaycast} verifying core/arm/bus hit detection across
 * all 6 directions, composite {@link VoxelShape} bounds, slab raycasting, and AE2 placement rules.
 */
class CablePartRaycastTest {
    private static final double EPS = 1.0e-6;

    @Test
    void coreAndArmShapesAndHitsResolveAcrossAllSixDirections() {
        AABB core = CablePartRaycast.getCoreShape().bounds();
        assertEquals(6.0 / 16.0, core.minX, EPS);
        assertEquals(6.0 / 16.0, core.minY, EPS);
        assertEquals(6.0 / 16.0, core.minZ, EPS);
        assertEquals(10.0 / 16.0, core.maxX, EPS);
        assertEquals(10.0 / 16.0, core.maxY, EPS);
        assertEquals(10.0 / 16.0, core.maxZ, EPS);

        CablePartRaycast.CableHit coreHit = CablePartRaycast.resolveHit(
                new Vec3(0.5, 0.5, 6.0 / 16.0), Direction.NORTH, 0, 0
        );
        assertEquals(CablePartRaycast.PartKind.CORE, coreHit.kind());
        assertNull(coreHit.side());

        for (Direction dir : Direction.values()) {
            int mask = CablePartRaycast.bit(dir);
            // Midpoint of arm (distance 3 px from block center along dir).
            Vec3 armStart = new Vec3(
                    0.5 + dir.getStepX() * (8.0 / 16.0),
                    0.5 + dir.getStepY() * (8.0 / 16.0),
                    0.5 + dir.getStepZ() * (8.0 / 16.0)
            );
            Vec3 armEnd = new Vec3(0.5, 0.5, 0.5);

            CablePartRaycast.CableHit rayHit = CablePartRaycast.raycast(armStart, armEnd, mask, 0);
            assertEquals(CablePartRaycast.PartKind.CABLE_ARM, rayHit.kind(), "Expected arm raycast hit for " + dir);
            assertEquals(dir, rayHit.side());

            // Perpendicular point on arm face (distance 5 px from center along dir, offset 2 px on perp axis).
            Direction perp = (dir.getAxis() == Direction.Axis.Y) ? Direction.EAST : Direction.UP;
            Vec3 surfaceHit = new Vec3(
                    0.5 + dir.getStepX() * (5.0 / 16.0) + perp.getStepX() * (2.0 / 16.0),
                    0.5 + dir.getStepY() * (5.0 / 16.0) + perp.getStepY() * (2.0 / 16.0),
                    0.5 + dir.getStepZ() * (5.0 / 16.0) + perp.getStepZ() * (2.0 / 16.0)
            );
            CablePartRaycast.CableHit resolved = CablePartRaycast.resolveHit(surfaceHit, perp, mask, 0);
            assertEquals(CablePartRaycast.PartKind.CABLE_ARM, resolved.kind(), "Expected arm surface hit for " + dir);
            assertEquals(dir, resolved.side());
        }
    }

    @Test
    void sixSimultaneousBusesResolvePlateNeckAndAngledRays() {
        int allSix = 0x3F;
        for (Direction dir : Direction.values()) {
            // Direct hit on outer clamp plate face.
            Vec3 platePoint = new Vec3(
                    0.5 + dir.getStepX() * 0.5,
                    0.5 + dir.getStepY() * 0.5,
                    0.5 + dir.getStepZ() * 0.5
            );
            CablePartRaycast.CableHit plateHit = CablePartRaycast.resolveHit(platePoint, dir, allSix, allSix);
            assertEquals(CablePartRaycast.PartKind.MACHINE_GATE, plateHit.kind(), "Plate hit failed for " + dir);
            assertEquals(dir, plateHit.side());

            // Hit on bus neck (4 px from block center along dir).
            Direction perp = (dir.getAxis() == Direction.Axis.Y) ? Direction.NORTH : Direction.UP;
            Vec3 neckPoint = new Vec3(
                    0.5 + dir.getStepX() * (4.0 / 16.0) + perp.getStepX() * (2.0 / 16.0),
                    0.5 + dir.getStepY() * (4.0 / 16.0) + perp.getStepY() * (2.0 / 16.0),
                    0.5 + dir.getStepZ() * (4.0 / 16.0) + perp.getStepZ() * (2.0 / 16.0)
            );
            CablePartRaycast.CableHit neckHit = CablePartRaycast.resolveHit(neckPoint, perp, allSix, allSix);
            assertEquals(CablePartRaycast.PartKind.MACHINE_GATE, neckHit.kind(), "Neck hit failed for " + dir);
            assertEquals(dir, neckHit.side());

            // Axial ray from outside directly into the clamp plate must select this bus first.
            Vec3 rayStart = new Vec3(
                    0.5 + dir.getStepX() * 0.9,
                    0.5 + dir.getStepY() * 0.9,
                    0.5 + dir.getStepZ() * 0.9
            );
            CablePartRaycast.CableHit rayHit = CablePartRaycast.raycast(rayStart, new Vec3(0.5, 0.5, 0.5), allSix, allSix);
            assertEquals(CablePartRaycast.PartKind.MACHINE_GATE, rayHit.kind(), "Ray hit failed for " + dir);
            assertEquals(dir, rayHit.side());
            assertTrue(rayHit.tMin() > 0.0 && rayHit.tMin() < 1.0);
        }

        // Angled ray aiming at EAST clamp plate corner (avoiding core).
        CablePartRaycast.CableHit angled = CablePartRaycast.raycast(
                new Vec3(1.5, 0.72, 0.72),
                new Vec3(0.2, 0.72, 0.72),
                0,
                CablePartRaycast.bit(Direction.EAST)
        );
        assertEquals(CablePartRaycast.PartKind.MACHINE_GATE, angled.kind());
        assertEquals(Direction.EAST, angled.side());

        // Ray completely missing cable returns NONE.
        assertEquals(CablePartRaycast.CableHit.NONE,
                CablePartRaycast.raycast(new Vec3(0.0, 0.95, 0.95), new Vec3(1.0, 0.95, 0.95), 0, 0));
    }

    @Test
    void compositeVoxelShapeMatchesCoreArmAndBusBounds() {
        VoxelShape coreOnly = CablePartRaycast.buildCompositeShape(0, 0);
        assertEquals(CablePartRaycast.getCoreShape().bounds(), coreOnly.bounds());

        VoxelShape northArm = CablePartRaycast.buildCompositeShape(CablePartRaycast.bit(Direction.NORTH), 0);
        AABB nBounds = northArm.bounds();
        assertEquals(0.0, nBounds.minZ, EPS);
        assertEquals(10.0 / 16.0, nBounds.maxZ, EPS);
        assertEquals(6.0 / 16.0, nBounds.minX, EPS);
        assertEquals(10.0 / 16.0, nBounds.maxX, EPS);

        VoxelShape eastBus = CablePartRaycast.buildCompositeShape(0, CablePartRaycast.bit(Direction.EAST));
        AABB eBounds = eastBus.bounds();
        assertEquals(6.0 / 16.0, eBounds.minX, EPS);
        assertEquals(1.0, eBounds.maxX, EPS);
        assertEquals(3.0 / 16.0, eBounds.minY, EPS);
        assertEquals(13.0 / 16.0, eBounds.maxY, EPS);
        assertEquals(3.0 / 16.0, eBounds.minZ, EPS);
        assertEquals(13.0 / 16.0, eBounds.maxZ, EPS);

        VoxelShape full = CablePartRaycast.buildCompositeShape(0x3F, 0x3F);
        AABB fBounds = full.bounds();
        assertEquals(0.0, fBounds.minX, EPS);
        assertEquals(0.0, fBounds.minY, EPS);
        assertEquals(0.0, fBounds.minZ, EPS);
        assertEquals(1.0, fBounds.maxX, EPS);
        assertEquals(1.0, fBounds.maxY, EPS);
        assertEquals(1.0, fBounds.maxZ, EPS);
    }

    @Test
    void ae2PlacementResolvesOccupiedRejectionArmHitQuadrantRimAndOppositeSnap() {
        int northBus = CablePartRaycast.bit(Direction.NORTH);
        int eastArm = CablePartRaycast.bit(Direction.EAST);
        int southTarget = CablePartRaycast.bit(Direction.SOUTH);

        // 1. Clicking an already-occupied bus plate returns null.
        assertNull(CablePartRaycast.resolveAttachmentPlacementSide(
                new Vec3(0.5, 0.5, 0.0), Direction.NORTH, 0, northBus, 0
        ));

        // 2. Clicking a connected arm places on that arm's direction.
        Direction onArm = CablePartRaycast.resolveAttachmentPlacementSide(
                new Vec3(13.0 / 16.0, 10.0 / 16.0, 0.5), Direction.UP, eastArm, 0, 0
        );
        assertEquals(Direction.EAST, onArm);

        // 3. Clicking the quadrant rim of the core (outside [7..9]/16) picks the dominant rim direction.
        Direction rimUp = CablePartRaycast.resolveAttachmentPlacementSide(
                new Vec3(0.5, 9.5 / 16.0, 6.0 / 16.0), Direction.NORTH, 0, 0, 0
        );
        assertEquals(Direction.UP, rimUp);

        Direction rimWest = CablePartRaycast.resolveAttachmentPlacementSide(
                new Vec3(6.2 / 16.0, 8.6 / 16.0, 6.0 / 16.0), Direction.NORTH, 0, 0, 0
        );
        assertEquals(Direction.WEST, rimWest);

        // 4. Rim pointing at an already-occupied bus side rejects placement (returns null).
        assertNull(CablePartRaycast.resolveAttachmentPlacementSide(
                new Vec3(10.0 / 16.0, 0.5, 6.2 / 16.0), Direction.EAST, 0, northBus, 0
        ));

        // 5. Center core hit snaps to opposite side when hitFace has no target and opposite has an unoccupied target.
        Direction snapped = CablePartRaycast.resolveAttachmentPlacementSide(
                new Vec3(0.5, 0.5, 6.0 / 16.0), Direction.NORTH, 0, 0, southTarget
        );
        assertEquals(Direction.SOUTH, snapped);

        // 6. Center hit does NOT snap when hitFace itself already has an adjacent target.
        Direction noSnap = CablePartRaycast.resolveAttachmentPlacementSide(
                new Vec3(0.5, 0.5, 6.0 / 16.0), Direction.NORTH, 0, 0,
                CablePartRaycast.bit(Direction.NORTH) | southTarget
        );
        assertEquals(Direction.NORTH, noSnap);

        // 7. Center hit does NOT snap to opposite when opposite already hosts a bus.
        Direction oppOccupied = CablePartRaycast.resolveAttachmentPlacementSide(
                new Vec3(0.5, 0.5, 6.0 / 16.0), Direction.NORTH, 0, CablePartRaycast.bit(Direction.SOUTH), southTarget
        );
        assertEquals(Direction.NORTH, oppOccupied);

        // 8. Center hit with no adjacent targets stays on hitFace.
        Direction center = CablePartRaycast.resolveAttachmentPlacementSide(
                new Vec3(0.5, 10.0 / 16.0, 0.5), Direction.UP, 0, 0, 0
        );
        assertNotNull(center);
        assertEquals(Direction.UP, center);
    }
}
