package de.mts.beyondstorage.neoforge.client.renderer.tray;

import de.mts.beyondstorage.core.cabling.CableBundleNode;
import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.core.cabling.TrayStrand;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Strictly FML-free geometry audit for HOTFIX-01 {@link TrayRenderPlanBuilder}:
 * verifies real 3D cable cross-sections (&gt;= 1.25 px), strictly orthogonal 90-degree corners
 * (zero sub-pixel slices, zero 3D volume overlap), zero bottom clipping through tray floor,
 * and flush {@code DIR_DOWN} exits reaching {@code y = 0.0 px}.
 */
class TrayRenderPlanGeometryTest {
    private static final float EPS = 1.0e-3f;
    private static final float MIN_CROSS_SECTION_PX = 1.25f;

    @Test
    void allNineCableSpecsEnforceReal3DCrossSectionsAndZeroBottomClipping() {
        for (CableSpec spec : CablePalette.allSpecs()) {
            float expectedDiameter = 2.0f * spec.radiusPx();
            assertTrue(expectedDiameter >= MIN_CROSS_SECTION_PX - EPS,
                    "Cable " + spec.id() + " cross-section must be >= 1.25px, got " + expectedDiameter);

            for (boolean ceiling : new boolean[]{false, true}) {
                CableBundleNode node = new CableBundleNode();
                // Straight pass-through on bottom layer (slot 0) and top layer (slot 4)
                node.placeStrand(0, spec);
                node.getStrand(0).setLink(TrayStrand.DIR_NORTH, (byte) 0);
                node.getStrand(0).setLink(TrayStrand.DIR_SOUTH, (byte) 0);
                node.placeStrand(4, spec);
                node.getStrand(4).setLink(TrayStrand.DIR_NORTH, (byte) 4);
                node.getStrand(4).setLink(TrayStrand.DIR_SOUTH, (byte) 4);

                byte conn = (byte) ((1 << TrayStrand.DIR_NORTH) | (1 << TrayStrand.DIR_SOUTH));
                byte neighborCeil = ceiling ? conn : (byte) 0;
                TrayRenderPlan plan = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                        node, ceiling, false, 0, conn, neighborCeil, null));

                float floorTopY = TrayRenderPlanBuilder.trayFloorTopYPx(ceiling);
                int strandBoxes = 0;
                for (int i = 0; i < plan.boxCount(); i++) {
                    if (plan.paletteId(i) != spec.paletteId()) {
                        continue;
                    }
                    strandBoxes++;
                    float dx = plan.maxX(i) - plan.minX(i);
                    float dy = plan.maxY(i) - plan.minY(i);
                    float dz = plan.maxZ(i) - plan.minZ(i);
                    assertEquals(expectedDiameter, dx, EPS, "X thickness mismatch for " + spec.id());
                    assertEquals(expectedDiameter, dy, EPS, "Y thickness mismatch for " + spec.id());
                    assertEquals(16.0f, dz, EPS, "Z span mismatch for " + spec.id());
                    assertTrue(plan.minY(i) >= floorTopY - EPS,
                            "Cable " + spec.id() + " clipped below tray floor (ceil=" + ceiling + "): minY="
                                    + plan.minY(i) + " < floorTopY=" + floorTopY);
                }
                assertEquals(2, strandBoxes, "Expected 2 straight strand boxes for " + spec.id());
            }
        }
    }

    @Test
    void fullEightLaneHighDensityTrunksNeverOverlapOrClipFloor() {
        CableBundleNode node = new CableBundleNode();
        for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
            node.placeStrand(slot, CablePalette.OSFP_800G); // largest 1.75 x 1.75 px trunk
            node.getStrand(slot).setLink(TrayStrand.DIR_NORTH, (byte) slot);
            node.getStrand(slot).setLink(TrayStrand.DIR_SOUTH, (byte) slot);
        }
        byte conn = (byte) ((1 << TrayStrand.DIR_NORTH) | (1 << TrayStrand.DIR_SOUTH));
        TrayRenderPlan plan = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                node, false, false, 0, conn, (byte) 0, null));

        float floorTopY = TrayRenderPlanBuilder.trayFloorTopYPx(false);
        for (int i = 0; i < plan.boxCount(); i++) {
            if (plan.paletteId(i) == 0) {
                continue;
            }
            assertTrue(plan.minY(i) >= floorTopY + 0.05f - EPS,
                    "1.75px trunk must clear floor top by >= 0.05px: minY=" + plan.minY(i) + ", floorTop=" + floorTopY);
            for (int j = i + 1; j < plan.boxCount(); j++) {
                if (plan.paletteId(j) == 0) {
                    continue;
                }
                assertFalse(boxesOverlapVolume(plan, i, j),
                        "Occupied trunk lanes " + i + " and " + j + " must never overlap in 3D");
            }
        }
    }

    @Test
    void orthogonalNinetyDegreeBendsHaveFullThicknessAndZeroOverlap() {
        for (CableSpec spec : CablePalette.allSpecs()) {
            CableBundleNode node = new CableBundleNode();
            node.placeStrand(1, spec);
            node.getStrand(1).setLink(TrayStrand.DIR_NORTH, (byte) 1);
            node.getStrand(1).setLink(TrayStrand.DIR_EAST, (byte) 1);

            byte conn = (byte) ((1 << TrayStrand.DIR_NORTH) | (1 << TrayStrand.DIR_EAST));
            TrayRenderPlan plan = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                    node, false, false, 0, conn, (byte) 0, null));

            float expected = 2.0f * spec.radiusPx();
            int strandBoxes = 0;
            for (int i = 0; i < plan.boxCount(); i++) {
                if (plan.paletteId(i) != spec.paletteId()) {
                    continue;
                }
                strandBoxes++;
                float dx = plan.maxX(i) - plan.minX(i);
                float dy = plan.maxY(i) - plan.minY(i);
                float dz = plan.maxZ(i) - plan.minZ(i);
                assertTrue(dx >= expected - EPS && dy >= expected - EPS && dz >= expected - EPS,
                        "Orthogonal bend box must have full >= " + expected + "px extent (no sub-pixel slices) for "
                                + spec.id() + ": " + dx + "x" + dy + "x" + dz);
                for (int j = i + 1; j < plan.boxCount(); j++) {
                    if (plan.paletteId(j) != spec.paletteId()) {
                        continue;
                    }
                    assertFalse(boxesOverlapVolume(plan, i, j),
                            "Orthogonal bend boxes must not overlap for " + spec.id());
                }
            }
            assertEquals(3, strandBoxes, "Expected exact 3 orthogonal boxes (corner cube + 2 arms) for " + spec.id());
        }
    }

    @Test
    void downExternalExitReachesFlushToZeroPxWithZeroAirGap() {
        for (CableSpec spec : CablePalette.allSpecs()) {
            CableBundleNode node = new CableBundleNode();
            node.placeStrand(0, spec);
            node.getStrand(0).setLink(TrayStrand.DIR_EAST, (byte) 0);
            node.getStrand(0).setLink(TrayStrand.DIR_DOWN, TrayStrand.EXTERNAL_EXIT);

            byte conn = (byte) (1 << TrayStrand.DIR_EAST);
            TrayRenderPlan plan = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                    node, false, false, 0, conn, (byte) 0, null));

            float minStrandY = Float.POSITIVE_INFINITY;
            for (int i = 0; i < plan.boxCount(); i++) {
                if (plan.paletteId(i) == spec.paletteId()) {
                    minStrandY = Math.min(minStrandY, plan.minY(i));
                }
            }
            assertEquals(0.0f, minStrandY, EPS,
                    "DIR_DOWN external exit for " + spec.id() + " must reach flush to y=0.0 px");
        }
    }

    @Test
    void floorToCeilingRiserTransitionsMaintainFullOrthogonalThicknessAndZeroOverlap() {
        for (CableSpec spec : CablePalette.allSpecs()) {
            CableBundleNode node = new CableBundleNode();
            node.placeStrand(0, spec);
            node.getStrand(0).setLink(TrayStrand.DIR_NORTH, (byte) 0);
            node.getStrand(0).setLink(TrayStrand.DIR_SOUTH, (byte) 0);

            byte conn = (byte) ((1 << TrayStrand.DIR_NORTH) | (1 << TrayStrand.DIR_SOUTH));
            byte neighborCeil = (byte) (1 << TrayStrand.DIR_NORTH);
            TrayRenderPlan plan = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                    node, false, false, 0, conn, neighborCeil, null));

            float expected = 2.0f * spec.radiusPx();
            int strandBoxes = 0;
            for (int i = 0; i < plan.boxCount(); i++) {
                if (plan.paletteId(i) != spec.paletteId()) {
                    continue;
                }
                strandBoxes++;
                float dx = plan.maxX(i) - plan.minX(i);
                float dy = plan.maxY(i) - plan.minY(i);
                float dz = plan.maxZ(i) - plan.minZ(i);
                int axis = plan.axis(i);
                float axialLen = (axis == 0) ? dx : (axis == 1 ? dy : dz);
                float crossU = (axis == 0) ? dy : dx;
                float crossV = (axis == 2) ? dy : dz;
                assertEquals(expected, crossU, EPS,
                        "Riser cross-section U mismatch for " + spec.id() + " (axis=" + axis + ")");
                assertEquals(expected, crossV, EPS,
                        "Riser cross-section V mismatch for " + spec.id() + " (axis=" + axis + ")");
                assertTrue(axialLen >= 0.5f - EPS,
                        "Riser box must not be a degenerate sub-pixel slice for " + spec.id()
                                + " (axis=" + axis + "): " + dx + "x" + dy + "x" + dz);
                for (int j = i + 1; j < plan.boxCount(); j++) {
                    if (plan.paletteId(j) != spec.paletteId()) {
                        continue;
                    }
                    assertFalse(boxesOverlapVolume(plan, i, j),
                            "Riser boxes must not overlap in 3D for " + spec.id());
                }
            }
            assertTrue(strandBoxes >= 4, "Expected multi-segment riser transition for " + spec.id());
        }
    }

    @Test
    void verticalRiserEightLanesFitInsideChannelWithoutOverlap() {
        CableBundleNode node = new CableBundleNode();
        for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
            node.placeStrand(slot, CablePalette.OSFP_800G);
            node.getStrand(slot).setLink(TrayStrand.DIR_DOWN, (byte) slot);
            node.getStrand(slot).setLink(TrayStrand.DIR_UP, (byte) slot);
        }
        byte conn = (byte) ((1 << TrayStrand.DIR_DOWN) | (1 << TrayStrand.DIR_UP));
        TrayRenderPlan plan = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                node, false, false, 0, conn, (byte) 0, null));

        int strandBoxes = 0;
        for (int i = 0; i < plan.boxCount(); i++) {
            if (plan.paletteId(i) == 0) {
                continue;
            }
            strandBoxes++;
            assertTrue(plan.minX(i) >= 3.0f - EPS && plan.maxX(i) <= 13.0f + EPS,
                    "Vertical lane X out of [3..13]: " + plan.minX(i) + ".." + plan.maxX(i));
            assertTrue(plan.minZ(i) >= 3.0f - EPS && plan.maxZ(i) <= 9.4f + EPS,
                    "Vertical lane Z out of [3..9.4]: " + plan.minZ(i) + ".." + plan.maxZ(i));
            for (int j = i + 1; j < plan.boxCount(); j++) {
                if (plan.paletteId(j) != 0) {
                    assertFalse(boxesOverlapVolume(plan, i, j),
                            "Vertical riser trunks " + i + " and " + j + " must never overlap in 3D");
                }
            }
        }
        assertEquals(CableBundleNode.MAX_SLOTS, strandBoxes, "Expected 8 monolithic vertical trunk strands");
    }

    private static boolean boxesOverlapVolume(TrayRenderPlan plan, int a, int b) {
        float ox = Math.min(plan.maxX(a), plan.maxX(b)) - Math.max(plan.minX(a), plan.minX(b));
        float oy = Math.min(plan.maxY(a), plan.maxY(b)) - Math.max(plan.minY(a), plan.minY(b));
        float oz = Math.min(plan.maxZ(a), plan.maxZ(b)) - Math.max(plan.minZ(a), plan.minZ(b));
        return ox > EPS && oy > EPS && oz > EPS;
    }
}
