package de.mts.beyondstorage.neoforge.client.renderer.tray;

import de.mts.beyondstorage.core.cabling.CableBundleNode;
import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.core.cabling.TrayStrand;
import de.mts.beyondstorage.neoforge.client.model.StandaloneCableDynamicModel;
import de.mts.beyondstorage.neoforge.datagen.texture.CableAndTrayIconDrawer;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Headless mathematical audit for HOTFIX-01B:
 * <ul>
 *   <li>Strict outward OpenGL CCW winding order on every tray and standalone cable quad.</li>
 *   <li>Exact {@code 2.5 / 3.0 / 3.5 px} standalone cross-sections, monolithic straight runs, and {@code +0.5 px} collars.</li>
 *   <li>Vertical stacking: middle riser tray emits ZERO horizontal U-tubs and spans {@code y=0..16 px}.</li>
 *   <li>Zero 3D structural box overlap across all horizontal/vertical tray connection masks.</li>
 *   <li>Bright galvanized {@code cable_tray.png} texture (opaque, no dark holes) and smooth sheath textures.</li>
 * </ul>
 */
final class VoxelQuadWindingAndStackingTest {
    private static final float EPS = 1.0e-3f;
    private static final float MIN_QUAD_AREA = 1.0e-7f;

    @Test
    void everyTrayAndCableQuadHasStrictOutwardCcwWindingAndNormals() {
        CableBundleNode node = new CableBundleNode();
        node.placeStrand(0, CablePalette.CAT_6A_10G);
        node.getStrand(0).setLink(TrayStrand.DIR_NORTH, (byte) 0);
        node.getStrand(0).setLink(TrayStrand.DIR_SOUTH, (byte) 0);
        node.placeStrand(4, CablePalette.OSFP_800G);
        node.getStrand(4).setLink(TrayStrand.DIR_NORTH, (byte) 4);
        node.getStrand(4).setLink(TrayStrand.DIR_EAST, (byte) 4);

        byte[] masks = {
                0,
                (byte) ((1 << TrayStrand.DIR_NORTH) | (1 << TrayStrand.DIR_SOUTH)),
                (byte) ((1 << TrayStrand.DIR_WEST) | (1 << TrayStrand.DIR_EAST)),
                (byte) ((1 << TrayStrand.DIR_NORTH) | (1 << TrayStrand.DIR_EAST)),
                (byte) ((1 << TrayStrand.DIR_DOWN) | (1 << TrayStrand.DIR_UP)),
                (byte) ((1 << TrayStrand.DIR_EAST) | (1 << TrayStrand.DIR_UP)),
                (byte) 0x3F
        };

        AtomicInteger totalQuads = new AtomicInteger();
        for (byte mask : masks) {
            for (boolean ceil : new boolean[]{false, true}) {
                TrayRenderPlan plan = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                        node, ceil, ceil, TrayRenderPlanBuilder.THEME_INDUSTRIAL_GALVANIZED,
                        mask, (byte) 0, null));
                TrayVoxelQuadBaker.emitQuads(plan, true, true,
                        (face, matKind, pid, argb, shade, emission,
                         x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3,
                         u0, v0, u1, v1, u2, v2, u3, v3) -> {
                            totalQuads.incrementAndGet();
                            assertOutwardCcwAndValidUvs(face,
                                    x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3,
                                    u0, v0, u1, v1, u2, v2, u3, v3,
                                    "tray mask=" + mask + " ceil=" + ceil);
                        });
            }
        }
        assertTrue(totalQuads.get() > 1000, "Expected comprehensive quad audit count");
    }

    @Test
    void allNineStandaloneCableVariantsHaveStrictCcwWindingUniformCrossSectionAndNoCombRibs() {
        for (CableSpec spec : CablePalette.allSpecs()) {
            float halfPx = StandaloneCableDynamicModel.standaloneHalfExtentPx(spec);
            float expectedDiamPx = 2.0f * halfPx;
            if (spec.radiusPx() >= 0.85f) {
                assertEquals(3.50f, expectedDiamPx, EPS, "Trunk diameter for " + spec.id());
            } else if (spec.radiusPx() >= 0.70f) {
                assertEquals(3.00f, expectedDiamPx, EPS, "Power/DAC diameter for " + spec.id());
            } else {
                assertEquals(2.50f, expectedDiamPx, EPS, "Data diameter for " + spec.id());
            }

            // Sweep all 64 armMasks with zero collars for CCW winding & finite UVs.
            for (int armMask = 0; armMask < 64; armMask++) {
                final int maskVal = armMask;
                AtomicInteger quadCount = new AtomicInteger();
                StandaloneCableDynamicModel.emitStandaloneQuads(spec.paletteId(), maskVal, 0,
                        (face, matKind, pid, argb, shade, emission,
                         x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3,
                         u0, v0, u1, v1, u2, v2, u3, v3) -> {
                            quadCount.incrementAndGet();
                            assertOutwardCcwAndValidUvs(face,
                                    x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3,
                                    u0, v0, u1, v1, u2, v2, u3, v3,
                                    "standalone " + spec.id() + " armMask=" + maskVal);
                        });
                assertTrue(quadCount.get() >= 6, "Every standalone cable must emit at least 6 quads");
            }

            // Straight single-axis runs (N-S, W-E, D-U) MUST be 1 monolithic prism = exactly 6 quads!
            int[] straightMasks = {
                    (1 << Direction.NORTH.get3DDataValue()) | (1 << Direction.SOUTH.get3DDataValue()),
                    (1 << Direction.WEST.get3DDataValue()) | (1 << Direction.EAST.get3DDataValue()),
                    (1 << Direction.DOWN.get3DDataValue()) | (1 << Direction.UP.get3DDataValue())
            };
            for (int mask : straightMasks) {
                AtomicInteger quads = new AtomicInteger();
                StandaloneCableDynamicModel.emitStandaloneQuads(spec.paletteId(), mask, 0,
                        (face, matKind, pid, argb, shade, emission,
                         x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3,
                         u0, v0, u1, v1, u2, v2, u3, v3) -> quads.incrementAndGet());
                assertEquals(6, quads.get(),
                        "Straight run for " + spec.id() + " mask=" + mask + " must be 1 monolithic box (6 quads, no comb ribs)");
            }

            // Terminal collar adds +0.5 px per side (total collar width = cable + 1.0 px).
            int northBit = 1 << Direction.NORTH.get3DDataValue();
            float[] bounds = {Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY};
            AtomicInteger collarQuads = new AtomicInteger();
            StandaloneCableDynamicModel.emitStandaloneQuads(spec.paletteId(), northBit, northBit,
                    (face, matKind, pid, argb, shade, emission,
                     x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3,
                     u0, v0, u1, v1, u2, v2, u3, v3) -> {
                        assertOutwardCcwAndValidUvs(face,
                                x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3,
                                u0, v0, u1, v1, u2, v2, u3, v3,
                                "collar " + spec.id());
                        if (matKind == StandaloneCableDynamicModel.MAT_COLLAR) {
                            collarQuads.incrementAndGet();
                            bounds[0] = Math.min(bounds[0], Math.min(Math.min(x0, x1), Math.min(x2, x3)) * 16.0f);
                            bounds[1] = Math.max(bounds[1], Math.max(Math.max(x0, x1), Math.max(x2, x3)) * 16.0f);
                        }
                    });
            assertEquals(6, collarQuads.get(), "Expected 1 collar box (6 quads) on terminal end");
            assertEquals(expectedDiamPx + 1.0f, bounds[1] - bounds[0], EPS,
                    "Collar must add +0.5 px per side for " + spec.id());
        }
    }

    @Test
    void threeStackedVerticalCableTraysHaveNoHorizontalTubInMiddleAndContinuousRiser() {
        // Bottom: EAST + UP
        CableBundleNode bottomNode = new CableBundleNode();
        bottomNode.placeStrand(0, CablePalette.CAT_6A_10G);
        bottomNode.getStrand(0).setLink(TrayStrand.DIR_EAST, (byte) 0);
        bottomNode.getStrand(0).setLink(TrayStrand.DIR_UP, (byte) 0);
        byte bottomConn = (byte) ((1 << TrayStrand.DIR_EAST) | (1 << TrayStrand.DIR_UP));
        TrayRenderPlan bottomPlan = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                bottomNode, false, false, 0, bottomConn, (byte) 0, null));

        // Middle: pure vertical riser (DOWN + UP, zero horizontal connections)
        CableBundleNode midNode = new CableBundleNode();
        for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
            midNode.placeStrand(slot, CablePalette.OSFP_800G);
            midNode.getStrand(slot).setLink(TrayStrand.DIR_DOWN, (byte) slot);
            midNode.getStrand(slot).setLink(TrayStrand.DIR_UP, (byte) slot);
        }
        byte midConn = (byte) ((1 << TrayStrand.DIR_DOWN) | (1 << TrayStrand.DIR_UP));
        TrayRenderPlan midPlan = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                midNode, false, false, 0, midConn, (byte) 0, null));

        // Top: pure vertical riser terminating DOWN
        CableBundleNode topNode = new CableBundleNode();
        topNode.placeStrand(0, CablePalette.CAT_6A_10G);
        topNode.getStrand(0).setLink(TrayStrand.DIR_DOWN, (byte) 0);
        byte topConn = (byte) (1 << TrayStrand.DIR_DOWN);
        TrayRenderPlan topPlan = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                topNode, false, false, 0, topConn, (byte) 0, null));

        assertTrue(bottomPlan.riserLadderCount() >= 1, "Bottom tray must emit upward riser segment");
        assertTrue(midPlan.riserLadderCount() >= 1, "Middle tray must emit continuous vertical riser");
        assertTrue(topPlan.riserLadderCount() >= 1, "Top tray must emit downward vertical riser");

        // Middle tray MUST emit ZERO FLAG_CHANNEL horizontal U-tub boxes!
        int midChannelBoxes = 0;
        float midRiserMinY = Float.POSITIVE_INFINITY;
        float midRiserMaxY = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < midPlan.boxCount(); i++) {
            if (midPlan.hasFlag(i, TrayRenderPlan.FLAG_CHANNEL)) {
                midChannelBoxes++;
            }
            if (midPlan.hasFlag(i, TrayRenderPlan.FLAG_RISER_LADDER)) {
                midRiserMinY = Math.min(midRiserMinY, midPlan.minY(i));
                midRiserMaxY = Math.max(midRiserMaxY, midPlan.maxY(i));
            }
            // All 8 vertical cable strands must stay inside riser interior [3.0..13.0] x [3.0..9.4].
            if (midPlan.paletteId(i) != 0) {
                assertTrue(midPlan.minX(i) >= 3.0f - EPS && midPlan.maxX(i) <= 13.0f + EPS,
                        "Vertical strand X outside riser interior: " + midPlan.minX(i) + ".." + midPlan.maxX(i));
                assertTrue(midPlan.minZ(i) >= 3.0f - EPS && midPlan.maxZ(i) <= 9.4f + EPS,
                        "Vertical strand Z outside riser interior: " + midPlan.minZ(i) + ".." + midPlan.maxZ(i));
                for (int j = i + 1; j < midPlan.boxCount(); j++) {
                    if (midPlan.paletteId(j) != 0) {
                        assertFalse(boxesOverlapVolume(midPlan, i, j),
                                "Vertical riser strands " + i + " and " + j + " must not overlap");
                    }
                }
            }
        }
        assertEquals(0, midChannelBoxes, "Pure vertical riser must NOT render a horizontal U-tub");
        assertEquals(0.0f, midRiserMinY, EPS, "Middle vertical riser must start at y = 0.0 px");
        assertEquals(16.0f, midRiserMaxY, EPS, "Middle vertical riser must span to y = 16.0 px");
    }

    @Test
    void structuralTrayBoxesNeverOverlapIn3DVolumeAndTextureIsBrightGalvanized() {
        CableBundleNode empty = new CableBundleNode();
        // Sweep all 64 (n, s, w, e, u, d) masks for both FLOOR and CEILING mounts.
        for (int mask = 0; mask < 64; mask++) {
            for (boolean ceil : new boolean[]{false, true}) {
                TrayRenderPlan plan = TrayRenderPlanBuilder.build(new TrayRenderPlanBuilder.TraySnapshotInput(
                        empty, ceil, false, TrayRenderPlanBuilder.THEME_INDUSTRIAL_GALVANIZED,
                        (byte) mask, (byte) 0, null));
                for (int i = 0; i < plan.boxCount(); i++) {
                    if (!isStructural(plan, i)) {
                        continue;
                    }
                    for (int j = i + 1; j < plan.boxCount(); j++) {
                        if (!isStructural(plan, j)) {
                            continue;
                        }
                        assertFalse(boxesOverlapVolume(plan, i, j),
                                "Structural boxes " + i + " and " + j + " overlap for mask=" + mask + " ceil=" + ceil
                                        + ": [" + plan.minX(i) + "," + plan.minY(i) + "," + plan.minZ(i)
                                        + "->" + plan.maxX(i) + "," + plan.maxY(i) + "," + plan.maxZ(i) + "] vs ["
                                        + plan.minX(j) + "," + plan.minY(j) + "," + plan.minZ(j)
                                        + "->" + plan.maxX(j) + "," + plan.maxY(j) + "," + plan.maxZ(j) + "]");
                    }
                }
            }
        }

        // Verify bright galvanized cable_tray.png texture (100% opaque, mean RGB in 165..205, no dark holes).
        BufferedImage trayImg = CableAndTrayIconDrawer.drawCableTrayBlock();
        assertEquals(16, trayImg.getWidth());
        assertEquals(16, trayImg.getHeight());
        long sumR = 0, sumG = 0, sumB = 0;
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int argb = trayImg.getRGB(x, y);
                int a = (argb >>> 24) & 0xFF;
                int r = (argb >>> 16) & 0xFF;
                int g = (argb >>> 8) & 0xFF;
                int b = argb & 0xFF;
                assertEquals(255, a, "cable_tray.png must be 100% opaque");
                assertTrue(r >= 150 && g >= 155 && b >= 160,
                        "cable_tray.png must not contain dark blotches/holes, got rgb=(" + r + "," + g + "," + b + ")");
                sumR += r;
                sumG += g;
                sumB += b;
            }
        }
        double meanR = sumR / 256.0;
        double meanG = sumG / 256.0;
        double meanB = sumB / 256.0;
        assertTrue(meanR >= 165 && meanR <= 205, "Expected bright galvanized meanR in [165..205], got " + meanR);
        assertTrue(meanG >= 165 && meanG <= 205, "Expected bright galvanized meanG in [165..205], got " + meanG);
        assertTrue(meanB >= 165 && meanB <= 210, "Expected bright galvanized meanB in [165..210], got " + meanB);

        // Verify all 9 cable sheath textures are 100% opaque with no dark transverse ring stripes.
        for (CableSpec spec : CablePalette.allSpecs()) {
            BufferedImage sheath = CableAndTrayIconDrawer.drawCableSheathBlock(spec);
            for (int v = 0; v < 16; v++) {
                int minLum = Integer.MAX_VALUE;
                int maxLum = Integer.MIN_VALUE;
                for (int u = 0; u < 16; u++) {
                    int argb = sheath.getRGB(u, v);
                    assertEquals(255, (argb >>> 24) & 0xFF, "Sheath texture must be opaque for " + spec.id());
                    int lum = ((argb >>> 16) & 0xFF) + ((argb >>> 8) & 0xFF) + (argb & 0xFF);
                    minLum = Math.min(minLum, lum);
                    maxLum = Math.max(maxLum, lum);
                }
                // No deep periodic transverse blackout bands along U for non-dash rows.
                if (!"power_cable_48v_dc".equals(spec.id()) || v != 7) {
                    assertTrue(maxLum - minLum < 160,
                            "Excessive transverse luminance swing along U for " + spec.id() + " v=" + v
                                    + ": " + minLum + ".." + maxLum);
                }
            }
        }
    }

    private static boolean isStructural(TrayRenderPlan plan, int i) {
        return plan.hasFlag(i, TrayRenderPlan.FLAG_CHANNEL) || plan.hasFlag(i, TrayRenderPlan.FLAG_RISER_LADDER);
    }

    private static boolean boxesOverlapVolume(TrayRenderPlan plan, int a, int b) {
        float ox = Math.min(plan.maxX(a), plan.maxX(b)) - Math.max(plan.minX(a), plan.minX(b));
        float oy = Math.min(plan.maxY(a), plan.maxY(b)) - Math.max(plan.minY(a), plan.minY(b));
        float oz = Math.min(plan.maxZ(a), plan.maxZ(b)) - Math.max(plan.minZ(a), plan.minZ(b));
        return ox > EPS && oy > EPS && oz > EPS;
    }

    private static void assertOutwardCcwAndValidUvs(
            Direction face,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float u0, float v0, float u1, float v1,
            float u2, float v2, float u3, float v3,
            String context
    ) {
        float ax = x1 - x0, ay = y1 - y0, az = z1 - z0;
        float bx = x2 - x0, by = y2 - y0, bz = z2 - z0;
        float nx = ay * bz - az * by;
        float ny = az * bx - ax * bz;
        float nz = ax * by - ay * bx;
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        assertTrue(len > MIN_QUAD_AREA, "Degenerate quad area in " + context + " face=" + face);
        nx /= len;
        ny /= len;
        nz /= len;
        float dot = nx * face.getStepX() + ny * face.getStepY() + nz * face.getStepZ();
        assertTrue(dot > 0.999f,
                "Inverted or skewed winding in " + context + " face=" + face
                        + " computedNormal=(" + nx + "," + ny + "," + nz + ") dot=" + dot);

        float[] uvs = {u0, v0, u1, v1, u2, v2, u3, v3};
        for (float uv : uvs) {
            assertTrue(Float.isFinite(uv) && uv >= 0.0f && uv <= 1.0f,
                    "Invalid UV " + uv + " in " + context + " face=" + face);
        }
    }
}
