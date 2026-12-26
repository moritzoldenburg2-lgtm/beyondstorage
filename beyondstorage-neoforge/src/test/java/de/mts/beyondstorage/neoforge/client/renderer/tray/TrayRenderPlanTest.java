package de.mts.beyondstorage.neoforge.client.renderer.tray;

import de.mts.beyondstorage.core.cabling.CableBundleNode;
import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.core.cabling.TrayStrand;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Strictly FML-free headless JUnit 5 verification of {@link TrayRenderPlan} and
 * {@link TrayRenderPlanBuilder} geometry invariants.
 */
final class TrayRenderPlanTest {
    private static final float EPS = 1.0e-4f;

    @Test
    void floorVsCeilingChannelBoundsHaveExactOffset() {
        CableBundleNode empty = new CableBundleNode();

        TrayRenderPlan floorPlan = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                empty, false, false, TrayRenderPlanBuilder.THEME_INDUSTRIAL_GALVANIZED,
                (byte) 0, (byte) 0, null));
        TrayRenderPlan ceilingPlan = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                empty, true, false, TrayRenderPlanBuilder.THEME_INDUSTRIAL_GALVANIZED,
                (byte) 0, (byte) 0, null));

        float[] floorBounds = channelYBounds(floorPlan);
        float[] ceilingBounds = channelYBounds(ceilingPlan);

        assertEquals(2.0f, floorBounds[0], EPS, "FLOOR channel minY");
        assertEquals(7.4f, floorBounds[1], EPS, "FLOOR channel maxY");
        assertEquals(8.6f, ceilingBounds[0], EPS, "CEILING channel minY");
        assertEquals(14.0f, ceilingBounds[1], EPS, "CEILING channel maxY");
        assertEquals(6.6f, ceilingBounds[0] - floorBounds[0], EPS, "CEILING Y offset (min)");
        assertEquals(6.6f, ceilingBounds[1] - floorBounds[1], EPS, "CEILING Y offset (max)");
    }

    @Test
    void threadedHangerRodsEmittedOnlyWhenCeilingMountedAndSupportedAbove() {
        CableBundleNode empty = new CableBundleNode();

        TrayRenderPlan floorNoSupport = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                empty, false, false, 0, (byte) 0, (byte) 0, null));
        TrayRenderPlan floorWithSupport = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                empty, false, true, 0, (byte) 0, (byte) 0, null));
        TrayRenderPlan ceilNoSupport = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                empty, true, false, 0, (byte) 0, (byte) 0, null));
        TrayRenderPlan ceilWithSupport = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                empty, true, true, 0, (byte) 0, (byte) 0, null));

        assertEquals(0, floorNoSupport.hangerRodCount());
        assertEquals(0, floorWithSupport.hangerRodCount());
        assertEquals(0, ceilNoSupport.hangerRodCount());
        assertEquals(2, ceilWithSupport.hangerRodCount());

        int verifiedRods = 0;
        boolean sawLeft = false;
        boolean sawRight = false;
        for (int i = 0; i < ceilWithSupport.boxCount(); i++) {
            if (!ceilWithSupport.hasFlag(i, TrayRenderPlan.FLAG_HANGER_ROD)) {
                continue;
            }
            verifiedRods++;
            float w = ceilWithSupport.maxX(i) - ceilWithSupport.minX(i);
            float h = ceilWithSupport.maxY(i) - ceilWithSupport.minY(i);
            float d = ceilWithSupport.maxZ(i) - ceilWithSupport.minZ(i);
            assertEquals(0.5f, w, EPS, "rod width");
            assertEquals(2.0f, h, EPS, "rod height");
            assertEquals(0.5f, d, EPS, "rod depth");
            assertEquals(14.0f, ceilWithSupport.minY(i), EPS);
            assertEquals(16.0f, ceilWithSupport.maxY(i), EPS);
            assertEquals(7.75f, ceilWithSupport.minZ(i), EPS);
            assertEquals(8.25f, ceilWithSupport.maxZ(i), EPS);
            if (Math.abs(ceilWithSupport.minX(i) - 2.5f) < EPS) {
                sawLeft = true;
            } else if (Math.abs(ceilWithSupport.minX(i) - 13.0f) < EPS) {
                sawRight = true;
            }
        }
        assertEquals(2, verifiedRods);
        assertTrue(sawLeft && sawRight, "Expected hanger rods at x=2.5..3.0 and x=13.0..13.5");
    }

    @Test
    void singleExternalExitEmitsCompactGlandOnly() {
        CableBundleNode node = new CableBundleNode();
        node.placeStrand(1, CablePalette.CAT_6A_10G);
        node.getStrand(1).setLink(TrayStrand.DIR_NORTH, TrayStrand.EXTERNAL_EXIT);

        TrayRenderPlan plan = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                node, false, false, 0, (byte) 0, (byte) 0, null));

        assertEquals(1, plan.singleGlandCount());
        assertEquals(0, plan.waterfallGrommetCount());
    }

    @Test
    void multiExternalExitEmitsWideWaterfallGrommetSpanningColumnsWithMargin() {
        CableBundleNode node = new CableBundleNode();
        for (int col = 0; col < 4; col++) {
            node.placeStrand(col, CablePalette.FIBER_OM4_100G);
            node.getStrand(col).setLink(TrayStrand.DIR_NORTH, TrayStrand.EXTERNAL_EXIT);
        }

        float[] stubs = new float[6];
        stubs[TrayStrand.DIR_NORTH] = 8.0f; // BACK_HALF_BLOCK cabinet dock stub

        TrayRenderPlan plan = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                node, false, false, TrayRenderPlanBuilder.THEME_FIBER_RACEWAY_YELLOW,
                (byte) 0, (byte) 0, stubs));

        assertEquals(0, plan.singleGlandCount());
        assertEquals(1, plan.waterfallGrommetCount());

        float minGrommetX = Float.POSITIVE_INFINITY;
        float maxGrommetX = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < plan.boxCount(); i++) {
            if (plan.hasFlag(i, TrayRenderPlan.FLAG_GROMMET)) {
                minGrommetX = Math.min(minGrommetX, plan.minX(i));
                maxGrommetX = Math.max(maxGrommetX, plan.maxX(i));
            }
        }
        float expectedMinLane = TrayRenderPlanBuilder.laneCoordPx(0);
        float expectedMaxLane = TrayRenderPlanBuilder.laneCoordPx(3);
        assertTrue(minGrommetX <= expectedMinLane - 0.6f + EPS,
                "Waterfall grommet must extend at least 0.6 px past minCol lane: minGrommetX=" + minGrommetX);
        assertTrue(maxGrommetX >= expectedMaxLane + 0.6f - EPS,
                "Waterfall grommet must extend at least 0.6 px past maxCol lane: maxGrommetX=" + maxGrommetX);

        // Verify dock stub extended outside block boundary [0, 16] on NORTH (-Z)
        float minZ = Float.POSITIVE_INFINITY;
        for (int i = 0; i < plan.boxCount(); i++) {
            minZ = Math.min(minZ, plan.minZ(i));
        }
        assertEquals(-8.0f, minZ, EPS, "NORTH dock stub must extend to z=-8.0 px");
    }

    @Test
    void floorToCeilingNeighborEmitsRiserLadder() {
        CableBundleNode node = new CableBundleNode();
        node.placeStrand(0, CablePalette.DAC_100G);
        node.getStrand(0).setLink(TrayStrand.DIR_EAST, (byte) 0);
        node.getStrand(0).setLink(TrayStrand.DIR_WEST, (byte) 0);

        byte trayConn = (byte) ((1 << TrayStrand.DIR_EAST) | (1 << TrayStrand.DIR_WEST));
        byte nbCeil = (byte) (1 << TrayStrand.DIR_EAST); // EAST neighbor is CEILING while this tray is FLOOR

        TrayRenderPlan plan = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                node, false, false, TrayRenderPlanBuilder.THEME_DATACENTER_ANTHRACITE,
                trayConn, nbCeil, null));

        assertTrue(plan.riserLadderCount() >= 1, "Expected riser ladder on FLOOR <-> CEILING horizontal transition");
        boolean foundRiserBox = false;
        for (int i = 0; i < plan.boxCount(); i++) {
            if (plan.hasFlag(i, TrayRenderPlan.FLAG_RISER_LADDER)) {
                foundRiserBox = true;
                break;
            }
        }
        assertTrue(foundRiserBox, "Expected FLAG_RISER_LADDER boxes in plan");
    }

    @Test
    void tia598JacketRgbsAndRadiiMatchCablePaletteOneToOne() {
        for (CableSpec spec : CablePalette.allSpecs()) {
            CableBundleNode node = new CableBundleNode();
            node.placeStrand(0, spec);
            node.getStrand(0).setLink(TrayStrand.DIR_NORTH, (byte) 0);
            node.getStrand(0).setLink(TrayStrand.DIR_SOUTH, (byte) 0);

            byte conn = (byte) ((1 << TrayStrand.DIR_NORTH) | (1 << TrayStrand.DIR_SOUTH));
            TrayRenderPlan plan = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                    node, false, false, 0, conn, (byte) 0, null));

            int expectedArgb = 0xFF000000 | spec.jacketRgb();
            boolean matched = false;
            for (int i = 0; i < plan.boxCount(); i++) {
                if (plan.argb(i) == expectedArgb) {
                    float halfWidth = 0.5f * (plan.maxX(i) - plan.minX(i));
                    float halfHeight = 0.5f * (plan.maxY(i) - plan.minY(i));
                    assertEquals(spec.radiusPx(), halfWidth, EPS, "radiusPx width mismatch for " + spec.id());
                    assertEquals(spec.radiusPx(), halfHeight, EPS, "radiusPx height mismatch for " + spec.id());
                    assertEquals(spec.brushedSheath(),
                            plan.hasFlag(i, TrayRenderPlan.FLAG_BRUSHED_SHEATH),
                            "brushedSheath flag mismatch for " + spec.id());
                    matched = true;
                    break;
                }
            }
            assertTrue(matched, "Did not find strand box matching CablePalette spec " + spec.id());
        }
    }

    @Test
    void emiHazardColumnEmitsWarningMarker() {
        CableBundleNode node = new CableBundleNode();
        node.placeStrand(0, CablePalette.CAT_6A_10G);
        node.placeStrand(4, CablePalette.POWER_CABLE_230V);

        TrayRenderPlan plan = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                node, false, false, 0, (byte) 0, (byte) 0, null));

        boolean foundEmi = false;
        for (int i = 0; i < plan.boxCount(); i++) {
            if (plan.hasFlag(i, TrayRenderPlan.FLAG_EMI_WARN)) {
                foundEmi = true;
                assertTrue(plan.hasFlag(i, TrayRenderPlan.FLAG_EMISSIVE));
                break;
            }
        }
        assertTrue(foundEmi, "Expected EMI warning marker when 230V is stacked over Cat 6A");
    }

    private static float[] channelYBounds(TrayRenderPlan plan) {
        float minY = Float.POSITIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < plan.boxCount(); i++) {
            if (plan.hasFlag(i, TrayRenderPlan.FLAG_CHANNEL)) {
                minY = Math.min(minY, plan.minY(i));
                maxY = Math.max(maxY, plan.maxY(i));
            }
        }
        assertTrue(minY < maxY, "Expected at least one FLAG_CHANNEL box");
        return new float[]{minY, maxY};
    }
}
