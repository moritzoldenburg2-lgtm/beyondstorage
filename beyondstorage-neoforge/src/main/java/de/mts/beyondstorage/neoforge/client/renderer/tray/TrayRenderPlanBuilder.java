package de.mts.beyondstorage.neoforge.client.renderer.tray;

import de.mts.beyondstorage.core.cabling.CableBundleNode;
import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.core.cabling.TrayStrand;

import java.util.Arrays;
import java.util.Objects;

/**
 * Pure-Java, FML-free geometry builder that compiles a {@link TraySnapshotInput} into an immutable
 * {@link TrayRenderPlan}.
 *
 * <p>Invoked ONLY when tray state or neighbor sync changes — never per frame.
 */
public final class TrayRenderPlanBuilder {
    // Direction indices match TrayStrand & Minecraft Direction.get3DDataValue().
    public static final int DIR_DOWN = TrayStrand.DIR_DOWN;
    public static final int DIR_UP = TrayStrand.DIR_UP;
    public static final int DIR_NORTH = TrayStrand.DIR_NORTH;
    public static final int DIR_SOUTH = TrayStrand.DIR_SOUTH;
    public static final int DIR_WEST = TrayStrand.DIR_WEST;
    public static final int DIR_EAST = TrayStrand.DIR_EAST;

    // Theme ordinals matching TrayVisualTheme.
    public static final int THEME_INDUSTRIAL_GALVANIZED = 0;
    public static final int THEME_DATACENTER_ANTHRACITE = 1;
    public static final int THEME_FIBER_RACEWAY_YELLOW = 2;

    // Solid U-channel bounds in block-local pixel units (0..16).
    // 1.0 px walls & floor -> clear interior is exact 10.0 px (3.0..13.0), outer width 12.0 px (2.0..14.0).
    public static final float CHANNEL_MIN = 2.0f;
    public static final float CHANNEL_MAX = 14.0f;
    public static final float WALL_THICK = 1.0f;
    public static final float FLOOR_THICK = 1.0f;
    public static final float FLANGE_OVERHANG = 0.0f;
    public static final float FLANGE_HEIGHT = 0.50f;
    private static final float INNER_LINER_THICK = 0.12f;

    public static final float FLOOR_CHANNEL_Y0 = 2.0f;
    public static final float FLOOR_CHANNEL_Y1 = 7.4f;
    public static final float CEILING_OFFSET_Y = 6.6f;
    public static final float CEILING_CHANNEL_Y0 = FLOOR_CHANNEL_Y0 + CEILING_OFFSET_Y; // 8.6f
    public static final float CEILING_CHANNEL_Y1 = FLOOR_CHANNEL_Y1 + CEILING_OFFSET_Y; // 14.0f

    // Vertical riser channel bounds (back plate Z=2.0..2.6, rungs 2.6..3.0, side walls Z=2.6..9.4).
    public static final float RISER_BACK_Z0 = 2.0f;
    public static final float RISER_BACK_Z1 = 3.0f;
    public static final float RISER_PLATE_Z1 = 2.6f;
    public static final float RISER_SIDE_Z1 = 9.4f;
    public static final float RISER_FLANGE_Z0 = 8.9f;

    // Threaded ceiling hanger rods (0.5 x 2.0 x 0.5 px at x=2.5..3.0 and 13.0..13.5, y=14.0..16.0, z centered).
    public static final float HANGER_ROD_LEFT_X0 = 2.5f;
    public static final float HANGER_ROD_LEFT_X1 = 3.0f;
    public static final float HANGER_ROD_RIGHT_X0 = 13.0f;
    public static final float HANGER_ROD_RIGHT_X1 = 13.5f;
    public static final float HANGER_ROD_Y0 = 14.0f;
    public static final float HANGER_ROD_Y1 = 16.0f;
    public static final float HANGER_ROD_Z0 = 7.75f;
    public static final float HANGER_ROD_Z1 = 8.25f;

    // Waterfall brush-strip grommet margin around [minCol, maxCol] exiting lanes.
    public static final float WATERFALL_MARGIN_PX = 0.6f;
    public static final float SINGLE_GLAND_HALF_WIDTH_PX = 1.35f;

    // Industrial wire termination colors (no pure #000000).
    private static final int RGB_VDE_BROWN = 0x8F4A22;
    private static final int RGB_VDE_BLACK = 0x252D3A;
    private static final int RGB_VDE_BLUE = 0x2968C8;
    private static final int RGB_CAT_ORANGE = 0xD9772B;
    private static final int RGB_CAT_GREEN = 0x36B34E;
    private static final int RGB_COPPER_TIP = 0xE59E49;
    private static final int RGB_ACCENT_DATA = 0x3B8DF8;
    private static final int RGB_ACCENT_POWER = 0xE0A82E;
    private static final int RGB_EMI_WARN = 0xF59E0B;
    private static final int RGB_COLLAR_DARK = 0x2A2F36;

    private static final float MIN_BOX_EXTENT = 0.002f;
    private static final float[] ZERO_DOCK_STUBS = new float[6];

    private TrayRenderPlanBuilder() {
    }

    /**
     * Pure-primitive snapshot describing a cable tray block and its immediate neighborhood.
     */
    public record TraySnapshotInput(
            CableBundleNode node,
            boolean ceilingMount,
            boolean ceilingSupportedAbove,
            int themeOrdinal,
            byte trayConnectionMask,
            byte neighborCeilingMask,
            float[] dockStubPxByDir6
    ) {
        public TraySnapshotInput {
            Objects.requireNonNull(node, "node");
            dockStubPxByDir6 = (dockStubPxByDir6 == null || dockStubPxByDir6.length < 6)
                    ? ZERO_DOCK_STUBS
                    : Arrays.copyOf(dockStubPxByDir6, 6);
        }

        public float dockStubPx(int dir) {
            return (dir >= 0 && dir < 6) ? Math.max(0.0f, this.dockStubPxByDir6[dir]) : 0.0f;
        }

        public boolean isTrayConnected(int dir) {
            return (this.trayConnectionMask & (1 << dir)) != 0;
        }

        public boolean isNeighborCeiling(int dir) {
            return (this.neighborCeilingMask & (1 << dir)) != 0;
        }
    }

    private record ThemePalette(
            int steelRgb,
            int flangeRgb,
            int rungRgb,
            int rodRgb,
            int glandRgb,
            int bevelRgb,
            int grommetRgb
    ) {
    }

    // Bright galvanized brushed steel palette matching real datacenter cable trays (#A8B0B8..#C6CED6).
    private static final ThemePalette PALETTE_GALVANIZED = new ThemePalette(
            0xB0B8C0, 0xC6CED6, 0x8A929B, 0xB8C0C8, 0x2A2F36, 0x9AA2AC, 0x363D47);
    private static final ThemePalette PALETTE_ANTHRACITE = new ThemePalette(
            0x2A313C, 0x455061, 0x1F252E, 0x6B778A, 0x1B2029, 0x384252, 0x232934);
    private static final ThemePalette PALETTE_RACEWAY_YELLOW = new ThemePalette(
            0xD49B1A, 0xF2BE38, 0x9E710E, 0x9AA8BC, 0x252B36, 0x485263, 0x2C3442);

    private static ThemePalette paletteFor(int themeOrdinal) {
        return switch (themeOrdinal) {
            case THEME_DATACENTER_ANTHRACITE -> PALETTE_ANTHRACITE;
            case THEME_FIBER_RACEWAY_YELLOW -> PALETTE_RACEWAY_YELLOW;
            default -> PALETTE_GALVANIZED;
        };
    }

    /**
     * Lateral lane center in block-local pixels ({@code 4.7, 6.9, 9.1, 11.3 px}).
     */
    public static float laneCoordPx(int slot) {
        int col = slot & 3;
        return 4.7f + col * 2.2f;
    }

    /**
     * Depth lane center inside vertical riser channels ({@code 4.60 px} layer 0, {@code 7.00 px} layer 1).
     * Keeps all 8 lanes (even {@code 1.75 px} trunks) cleanly inside {@code Z = [3.0 .. 9.4]} with zero overlap.
     */
    public static float riserLaneZPx(int slot) {
        int layer = (slot >> 2) & 1;
        return 4.60f + layer * 2.40f;
    }

    /**
     * Vertical lane center in block-local pixels adjusted for {@code FLOOR} vs {@code CEILING} mount.
     * Layer 0 center {@code 4.05 px} keeps even {@code 1.75 px} trunks strictly above the
     * {@code 3.00 px} floor top ({@code minY = 3.175 px}); layer 1 center {@code 6.05 px} keeps a
     * {@code 0.25 px} gap above layer 0 ({@code 4.925..5.175 px}).
     */
    public static float laneYPx(int slot, boolean ceilingMount) {
        int layer = (slot >> 2) & 1;
        return (ceilingMount ? CEILING_OFFSET_Y : 0.0f) + 4.05f + layer * 2.00f;
    }

    public static float trayFloorTopYPx(boolean ceilingMount) {
        return channelMinY(ceilingMount) + FLOOR_THICK;
    }

    public static float channelMinY(boolean ceilingMount) {
        return ceilingMount ? CEILING_CHANNEL_Y0 : FLOOR_CHANNEL_Y0;
    }

    public static float channelMaxY(boolean ceilingMount) {
        return ceilingMount ? CEILING_CHANNEL_Y1 : FLOOR_CHANNEL_Y1;
    }

    /**
     * Compiles the given tray snapshot into an immutable flat-primitive {@link TrayRenderPlan}.
     */
    public static TrayRenderPlan build(TraySnapshotInput input) {
        Objects.requireNonNull(input, "input");
        Buffer buf = new Buffer(96);
        ThemePalette palette = paletteFor(input.themeOrdinal());
        boolean ceil = input.ceilingMount();
        float floor0 = channelMinY(ceil);
        float floor1 = floor0 + FLOOR_THICK;
        float wallTop = channelMaxY(ceil);

        // 1. Galvanized / Anthracite / Raceway-Yellow U-channel housing (strictly non-overlapping boxes)
        appendTrayChannel(buf, input, palette, floor0, floor1, wallTop);

        // 2. Automatic dual threaded hanger rods when ceiling-mounted and supported above
        //    (skip on pure vertical risers which attach directly to upper/lower riser sections).
        boolean hasHoriz = input.isTrayConnected(DIR_NORTH) || input.isTrayConnected(DIR_SOUTH)
                || input.isTrayConnected(DIR_WEST) || input.isTrayConnected(DIR_EAST);
        boolean hasVert = input.isTrayConnected(DIR_UP) || input.isTrayConnected(DIR_DOWN);
        if (ceil && input.ceilingSupportedAbove() && (hasHoriz || !hasVert)) {
            appendCeilingHangerRods(buf, palette);
        }

        // 3. Per-face external exits: single gland vs wide multi-strand waterfall brush grommet
        CableBundleNode node = input.node();
        for (int dir = 0; dir < TrayStrand.DIRECTION_COUNT; dir++) {
            appendFaceExits(buf, node, dir, ceil, floor0, wallTop, input.dockStubPx(dir), palette);
        }

        // 4. EMI hazard dividers (230V over copper in the same vertical column)
        appendEmiWarnings(buf, node, ceil);

        // 5. Individual isolated strands (lanes 0..7)
        for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
            TrayStrand strand = node.getStrand(slot);
            if (strand.isEmpty()) {
                continue;
            }
            CableSpec spec = CablePalette.byPaletteId(strand.getCablePaletteId());
            if (spec == null) {
                continue;
            }
            appendStrand(buf, input, slot, strand, spec, ceil, floor0, wallTop);
        }

        return buf.toPlan();
    }

    private static void appendCeilingHangerRods(Buffer buf, ThemePalette palette) {
        byte rodFlags = (byte) (TrayRenderPlan.FLAG_SHADED | TrayRenderPlan.FLAG_HANGER_ROD);
        buf.addBox(HANGER_ROD_LEFT_X0, HANGER_ROD_Y0, HANGER_ROD_Z0,
                HANGER_ROD_LEFT_X1, HANGER_ROD_Y1, HANGER_ROD_Z1,
                palette.rodRgb(), rodFlags);
        buf.hangerRodCount++;

        buf.addBox(HANGER_ROD_RIGHT_X0, HANGER_ROD_Y0, HANGER_ROD_Z0,
                HANGER_ROD_RIGHT_X1, HANGER_ROD_Y1, HANGER_ROD_Z1,
                palette.rodRgb(), rodFlags);
        buf.hangerRodCount++;

        // Top ceiling anchor plates flanking the rod ends (y = 15.65 .. 16.0)
        buf.addBox(2.3f, 15.65f, 7.55f, 3.2f, 16.0f, 8.45f, palette.bevelRgb(), TrayRenderPlan.FLAG_SHADED);
        buf.addBox(12.8f, 15.65f, 7.55f, 13.7f, 16.0f, 8.45f, palette.bevelRgb(), TrayRenderPlan.FLAG_SHADED);
    }

    private static void appendTrayChannel(
            Buffer buf,
            TraySnapshotInput input,
            ThemePalette palette,
            float floor0,
            float floor1,
            float wallTop
    ) {
        boolean n = input.isTrayConnected(DIR_NORTH);
        boolean s = input.isTrayConnected(DIR_SOUTH);
        boolean w = input.isTrayConnected(DIR_WEST);
        boolean e = input.isTrayConnected(DIR_EAST);
        boolean u = input.isTrayConnected(DIR_UP);
        boolean d = input.isTrayConnected(DIR_DOWN);
        boolean ceil = input.ceilingMount();
        boolean hasHoriz = n || s || w || e;
        boolean hasVert = u || d;

        byte chFlags = (byte) (TrayRenderPlan.FLAG_SHADED | TrayRenderPlan.FLAG_CHANNEL);
        float innerFloorY = floor1 - INNER_LINER_THICK;

        // Case 1: Pure vertical riser (no horizontal tray links) -> NO horizontal U-tub,
        // only a continuous vertical galvanized riser channel spanning y = 0.0 .. 16.0 px.
        if (hasVert && !hasHoriz) {
            appendVerticalRiserChannel(buf, 0.0f, 16.0f, palette);
            return;
        }

        // Case 2: Isolated single horizontal tray -> watertight closed U-trough (z = 1.0 .. 15.0).
        if (!hasHoriz) {
            buf.addBox(CHANNEL_MIN, floor0, 1.0f, CHANNEL_MAX, innerFloorY, 15.0f, palette.steelRgb(), chFlags);
            buf.addBox(CHANNEL_MIN + WALL_THICK, innerFloorY, 2.0f, CHANNEL_MAX - WALL_THICK, floor1, 14.0f,
                    palette.rungRgb(), chFlags);
            appendTrayWallZ(buf, CHANNEL_MIN, CHANNEL_MIN + WALL_THICK, 1.0f, 15.0f,
                    innerFloorY, wallTop, palette, chFlags);
            appendTrayWallZ(buf, CHANNEL_MAX - WALL_THICK, CHANNEL_MAX, 1.0f, 15.0f,
                    innerFloorY, wallTop, palette, chFlags);
            appendTrayWallX(buf, CHANNEL_MIN + WALL_THICK, CHANNEL_MAX - WALL_THICK, 1.0f, 2.0f,
                    innerFloorY, wallTop, palette, chFlags);
            appendTrayWallX(buf, CHANNEL_MIN + WALL_THICK, CHANNEL_MAX - WALL_THICK, 14.0f, 15.0f,
                    innerFloorY, wallTop, palette, chFlags);
            return;
        }

        // Case 3: Connected horizontal tray (plus optional vertical riser segments strictly outside [floor0, wallTop]).
        if (u) {
            appendVerticalRiserChannel(buf, wallTop, 16.0f, palette);
        }
        if (d) {
            appendVerticalRiserChannel(buf, 0.0f, floor0, palette);
        }

        boolean transN = n && input.isNeighborCeiling(DIR_NORTH) != ceil;
        boolean transS = s && input.isNeighborCeiling(DIR_SOUTH) != ceil;
        boolean transW = w && input.isNeighborCeiling(DIR_WEST) != ceil;
        boolean transE = e && input.isNeighborCeiling(DIR_EAST) != ceil;

        // Monolithic straight N-S fast path (no side branches, no downward shaft, no height transition).
        if (n && s && !w && !e && !d && !transN && !transS) {
            buf.addBox(CHANNEL_MIN, floor0, 0.0f, CHANNEL_MAX, innerFloorY, 16.0f, palette.steelRgb(), chFlags);
            buf.addBox(CHANNEL_MIN + WALL_THICK, innerFloorY, 0.0f, CHANNEL_MAX - WALL_THICK, floor1, 16.0f,
                    palette.rungRgb(), chFlags);
            appendTrayWallZ(buf, CHANNEL_MIN, CHANNEL_MIN + WALL_THICK, 0.0f, 16.0f,
                    innerFloorY, wallTop, palette, chFlags);
            appendTrayWallZ(buf, CHANNEL_MAX - WALL_THICK, CHANNEL_MAX, 0.0f, 16.0f,
                    innerFloorY, wallTop, palette, chFlags);
            return;
        }

        // Monolithic straight W-E fast path (no side branches, no downward shaft, no height transition).
        if (w && e && !n && !s && !d && !transW && !transE) {
            buf.addBox(0.0f, floor0, CHANNEL_MIN, 16.0f, innerFloorY, CHANNEL_MAX, palette.steelRgb(), chFlags);
            buf.addBox(0.0f, innerFloorY, CHANNEL_MIN + WALL_THICK, 16.0f, floor1, CHANNEL_MAX - WALL_THICK,
                    palette.rungRgb(), chFlags);
            appendTrayWallX(buf, 0.0f, 16.0f, CHANNEL_MIN, CHANNEL_MIN + WALL_THICK,
                    innerFloorY, wallTop, palette, chFlags);
            appendTrayWallX(buf, 0.0f, 16.0f, CHANNEL_MAX - WALL_THICK, CHANNEL_MAX,
                    innerFloorY, wallTop, palette, chFlags);
            return;
        }

        // General disjoint 3x3 XZ junction / corner / end-cap / downward-riser-throat.
        float ix0 = CHANNEL_MIN + WALL_THICK; // 3.0f
        float ix1 = CHANNEL_MAX - WALL_THICK; // 13.0f

        // 4 corner posts (full height floor0..wallTop, disjoint from center and edge strips).
        appendTrayCornerPost(buf, CHANNEL_MIN, ix0, CHANNEL_MIN, ix0, floor0, wallTop, palette, chFlags);
        appendTrayCornerPost(buf, ix1, CHANNEL_MAX, CHANNEL_MIN, ix0, floor0, wallTop, palette, chFlags);
        appendTrayCornerPost(buf, CHANNEL_MIN, ix0, ix1, CHANNEL_MAX, floor0, wallTop, palette, chFlags);
        appendTrayCornerPost(buf, ix1, CHANNEL_MAX, ix1, CHANNEL_MAX, floor0, wallTop, palette, chFlags);

        // Center slab [3..13, 3..13]: leave [3..13, 3..9.4] open when a downward riser connects below.
        if (!d) {
            buf.addBox(ix0, floor0, ix0, ix1, innerFloorY, ix1, palette.steelRgb(), chFlags);
            buf.addBox(ix0, innerFloorY, ix0, ix1, floor1, ix1, palette.rungRgb(), chFlags);
        } else {
            buf.addBox(ix0, floor0, RISER_SIDE_Z1, ix1, innerFloorY, ix1, palette.steelRgb(), chFlags);
            buf.addBox(ix0, innerFloorY, RISER_SIDE_Z1, ix1, floor1, ix1, palette.rungRgb(), chFlags);
        }

        // North edge strip [3..13, 2..3] + optional branch arm [2..14, 0..2].
        if (!n) {
            appendTrayWallX(buf, ix0, ix1, CHANNEL_MIN, ix0, floor0, wallTop, palette, chFlags);
        } else {
            buf.addBox(ix0, floor0, CHANNEL_MIN, ix1, innerFloorY, ix0, palette.steelRgb(), chFlags);
            buf.addBox(ix0, innerFloorY, CHANNEL_MIN, ix1, floor1, ix0, palette.rungRgb(), chFlags);
            float armZ0 = transN ? 1.12f : 0.0f;
            appendUChannelSegmentZ(buf, armZ0, CHANNEL_MIN, CHANNEL_MIN, CHANNEL_MAX,
                    floor0, innerFloorY, floor1, wallTop, WALL_THICK, palette, chFlags);
            if (transN) {
                appendHorizontalTransitionRiserLadder(buf, DIR_NORTH, ceil, palette);
            }
        }

        // South edge strip [3..13, 13..14] + optional branch arm [2..14, 14..16].
        if (!s) {
            appendTrayWallX(buf, ix0, ix1, ix1, CHANNEL_MAX, floor0, wallTop, palette, chFlags);
        } else {
            buf.addBox(ix0, floor0, ix1, ix1, innerFloorY, CHANNEL_MAX, palette.steelRgb(), chFlags);
            buf.addBox(ix0, innerFloorY, ix1, ix1, floor1, CHANNEL_MAX, palette.rungRgb(), chFlags);
            float armZ1 = transS ? (16.0f - 1.12f) : 16.0f;
            appendUChannelSegmentZ(buf, CHANNEL_MAX, armZ1, CHANNEL_MIN, CHANNEL_MAX,
                    floor0, innerFloorY, floor1, wallTop, WALL_THICK, palette, chFlags);
            if (transS) {
                appendHorizontalTransitionRiserLadder(buf, DIR_SOUTH, ceil, palette);
            }
        }

        // West edge strip [2..3, 3..13] + optional branch arm [0..2, 2..14].
        if (!w) {
            appendTrayWallZ(buf, CHANNEL_MIN, ix0, ix0, ix1, floor0, wallTop, palette, chFlags);
        } else {
            buf.addBox(CHANNEL_MIN, floor0, ix0, ix0, innerFloorY, ix1, palette.steelRgb(), chFlags);
            buf.addBox(CHANNEL_MIN, innerFloorY, ix0, ix0, floor1, ix1, palette.rungRgb(), chFlags);
            float armX0 = transW ? 1.12f : 0.0f;
            appendUChannelSegmentX(buf, armX0, CHANNEL_MIN, CHANNEL_MIN, CHANNEL_MAX,
                    floor0, innerFloorY, floor1, wallTop, WALL_THICK, palette, chFlags);
            if (transW) {
                appendHorizontalTransitionRiserLadder(buf, DIR_WEST, ceil, palette);
            }
        }

        // East edge strip [13..14, 3..13] + optional branch arm [14..16, 2..14].
        if (!e) {
            appendTrayWallZ(buf, ix1, CHANNEL_MAX, ix0, ix1, floor0, wallTop, palette, chFlags);
        } else {
            buf.addBox(ix1, floor0, ix0, CHANNEL_MAX, innerFloorY, ix1, palette.steelRgb(), chFlags);
            buf.addBox(ix1, innerFloorY, ix0, CHANNEL_MAX, floor1, ix1, palette.rungRgb(), chFlags);
            float armX1 = transE ? (16.0f - 1.12f) : 16.0f;
            appendUChannelSegmentX(buf, CHANNEL_MAX, armX1, CHANNEL_MIN, CHANNEL_MAX,
                    floor0, innerFloorY, floor1, wallTop, WALL_THICK, palette, chFlags);
            if (transE) {
                appendHorizontalTransitionRiserLadder(buf, DIR_EAST, ceil, palette);
            }
        }
    }

    private static void appendTrayCornerPost(
            Buffer buf,
            float x0, float x1, float z0, float z1, float y0, float y1,
            ThemePalette palette, byte chFlags
    ) {
        buf.addBox(x0, y0, z0, x1, y1 - FLANGE_HEIGHT, z1, palette.steelRgb(), chFlags);
        buf.addBox(x0, y1 - FLANGE_HEIGHT, z0, x1, y1, z1, palette.flangeRgb(), chFlags);
    }

    private static void appendUChannelSegmentZ(
            Buffer buf,
            float z0, float z1, float x0, float x1,
            float floor0, float innerFloorY, float floor1, float wallTop, float wt,
            ThemePalette palette, byte chFlags
    ) {
        if (z1 - z0 <= MIN_BOX_EXTENT) {
            return;
        }
        buf.addBox(x0, floor0, z0, x1, innerFloorY, z1, palette.steelRgb(), chFlags);
        buf.addBox(x0 + wt, innerFloorY, z0, x1 - wt, floor1, z1, palette.rungRgb(), chFlags);
        appendTrayWallZ(buf, x0, x0 + wt, z0, z1, innerFloorY, wallTop, palette, chFlags);
        appendTrayWallZ(buf, x1 - wt, x1, z0, z1, innerFloorY, wallTop, palette, chFlags);
    }

    private static void appendUChannelSegmentX(
            Buffer buf,
            float x0, float x1, float z0, float z1,
            float floor0, float innerFloorY, float floor1, float wallTop, float wt,
            ThemePalette palette, byte chFlags
    ) {
        if (x1 - x0 <= MIN_BOX_EXTENT) {
            return;
        }
        buf.addBox(x0, floor0, z0, x1, innerFloorY, z1, palette.steelRgb(), chFlags);
        buf.addBox(x0, innerFloorY, z0 + wt, x1, floor1, z1 - wt, palette.rungRgb(), chFlags);
        appendTrayWallX(buf, x0, x1, z0, z0 + wt, innerFloorY, wallTop, palette, chFlags);
        appendTrayWallX(buf, x0, x1, z1 - wt, z1, innerFloorY, wallTop, palette, chFlags);
    }

    private static void appendTrayWallZ(
            Buffer buf,
            float x0, float x1, float z0, float z1, float y0, float y1,
            ThemePalette palette, byte chFlags
    ) {
        buf.addBox(x0, y0, z0, x1, y1 - FLANGE_HEIGHT, z1, palette.steelRgb(), chFlags);
        buf.addBox(x0, y1 - FLANGE_HEIGHT, z0, x1, y1, z1, palette.flangeRgb(), chFlags);
    }

    private static void appendTrayWallX(
            Buffer buf,
            float x0, float x1, float z0, float z1, float y0, float y1,
            ThemePalette palette, byte chFlags
    ) {
        buf.addBox(x0, y0, z0, x1, y1 - FLANGE_HEIGHT, z1, palette.steelRgb(), chFlags);
        buf.addBox(x0, y1 - FLANGE_HEIGHT, z0, x1, y1, z1, palette.flangeRgb(), chFlags);
    }

    /**
     * Emits a continuous, strictly non-overlapping vertical galvanized U-channel / ladder
     * spanning {@code [y0, y1]} with solid rear plate ({@code Z=2.0..2.6}), interior cross rungs
     * ({@code Z=2.6..3.0}), and side walls with bright front flanges ({@code Z=2.6..9.4}).
     */
    private static void appendVerticalRiserChannel(
            Buffer buf,
            float y0,
            float y1,
            ThemePalette palette
    ) {
        float span = y1 - y0;
        if (span <= 0.1f) {
            return;
        }
        byte riserFlags = (byte) (TrayRenderPlan.FLAG_SHADED | TrayRenderPlan.FLAG_RISER_LADDER);
        float ix0 = CHANNEL_MIN + WALL_THICK; // 3.0f
        float ix1 = CHANNEL_MAX - WALL_THICK; // 13.0f

        // Solid rear backing plate (no see-through holes from behind).
        buf.addBox(CHANNEL_MIN, y0, RISER_BACK_Z0, CHANNEL_MAX, y1, RISER_PLATE_Z1, palette.steelRgb(), riserFlags);

        // Interior cross rungs flush against the front face of the rear plate (Z = 2.6..3.0).
        int rungs = Math.max(1, Math.min(4, Math.round(span / 4.0f)));
        for (int i = 0; i < rungs; i++) {
            float ry = y0 + (i + 0.5f) * (span / rungs);
            float rHalf = Math.min(0.32f, 0.25f * (span / rungs));
            buf.addBox(ix0, ry - rHalf, RISER_PLATE_Z1, ix1, ry + rHalf, RISER_BACK_Z1, palette.rungRgb(), riserFlags);
        }

        // Left & right side walls + bright front flange strips (Z = 2.6..8.9 and 8.9..9.4).
        buf.addBox(CHANNEL_MIN, y0, RISER_PLATE_Z1, ix0, y1, RISER_FLANGE_Z0, palette.steelRgb(), riserFlags);
        buf.addBox(CHANNEL_MIN, y0, RISER_FLANGE_Z0, ix0, y1, RISER_SIDE_Z1, palette.flangeRgb(), riserFlags);
        buf.addBox(ix1, y0, RISER_PLATE_Z1, CHANNEL_MAX, y1, RISER_FLANGE_Z0, palette.steelRgb(), riserFlags);
        buf.addBox(ix1, y0, RISER_FLANGE_Z0, CHANNEL_MAX, y1, RISER_SIDE_Z1, palette.flangeRgb(), riserFlags);
        buf.riserLadderCount++;
    }

    /**
     * Emits a stepped vertical riser ladder bridging between {@code FLOOR} ({@code 2.0..7.4 px})
     * and {@code CEILING} ({@code 8.6..14.0 px}) trays meeting across a horizontal boundary.
     */
    private static void appendHorizontalTransitionRiserLadder(
            Buffer buf,
            int dir,
            boolean thisCeiling,
            ThemePalette palette
    ) {
        float yLow = thisCeiling ? CEILING_CHANNEL_Y0 : FLOOR_CHANNEL_Y1;
        float yHigh = thisCeiling ? FLOOR_CHANNEL_Y1 : CEILING_CHANNEL_Y0;
        float y0 = Math.min(FLOOR_CHANNEL_Y0, Math.min(yLow, yHigh));
        float y1 = Math.max(CEILING_CHANNEL_Y1, Math.max(yLow, yHigh));
        float faceDepth = 1.12f;
        boolean alongX = (dir == DIR_WEST || dir == DIR_EAST);
        float tFace = dirSign(dir) > 0 ? (16.0f - faceDepth) : 0.0f;
        appendVerticalRiserLadder(buf, y0, y1, CHANNEL_MIN, CHANNEL_MAX, tFace, WALL_THICK, palette, alongX);
    }

    /**
     * Publicly reusable vertical riser ladder builder (rails + strictly non-overlapping rungs).
     */
    public static void appendVerticalRiserLadder(
            Buffer buf,
            float y0,
            float y1,
            float c0,
            float c1,
            float backOffset,
            float wt,
            ThemePalette palette,
            boolean railAlongX
    ) {
        if (y1 - y0 <= 0.1f) {
            return;
        }
        byte riserFlags = (byte) (TrayRenderPlan.FLAG_SHADED | TrayRenderPlan.FLAG_RISER_LADDER);
        float railDepth = wt * 1.12f;
        if (!railAlongX) {
            buf.addBox(c0, y0, backOffset, c0 + wt, y1, backOffset + railDepth, palette.flangeRgb(), riserFlags);
            buf.addBox(c1 - wt, y0, backOffset, c1, y1, backOffset + railDepth, palette.flangeRgb(), riserFlags);
            float span = y1 - y0;
            int rungs = Math.max(1, Math.min(4, Math.round(span / 3.0f)));
            for (int i = 0; i < rungs; i++) {
                float ry = y0 + (i + 0.5f) * (span / rungs);
                buf.addBox(c0 + wt, ry - 0.30f, backOffset, c1 - wt, ry + 0.30f, backOffset + wt,
                        palette.rungRgb(), riserFlags);
            }
        } else {
            buf.addBox(backOffset, y0, c0, backOffset + railDepth, y1, c0 + wt, palette.flangeRgb(), riserFlags);
            buf.addBox(backOffset, y0, c1 - wt, backOffset + railDepth, y1, c1, palette.flangeRgb(), riserFlags);
            float span = y1 - y0;
            int rungs = Math.max(1, Math.min(4, Math.round(span / 3.0f)));
            for (int i = 0; i < rungs; i++) {
                float ry = y0 + (i + 0.5f) * (span / rungs);
                buf.addBox(backOffset, ry - 0.30f, c0 + wt, backOffset + wt, ry + 0.30f, c1 - wt,
                        palette.rungRgb(), riserFlags);
            }
        }
        buf.riserLadderCount++;
    }

    private static void appendFaceExits(
            Buffer buf,
            CableBundleNode node,
            int dir,
            boolean ceil,
            float floor0,
            float wallTop,
            float dockStubPx,
            ThemePalette palette
    ) {
        int exitCount = 0;
        int minCol = 4;
        int maxCol = -1;
        int singleSlot = -1;
        boolean hasPower = false;
        boolean hasData = false;
        float maxRad = 0.48f;

        for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
            TrayStrand strand = node.getStrand(slot);
            if (strand.isEmpty() || !strand.isExternalExit(dir)) {
                continue;
            }
            exitCount++;
            singleSlot = slot;
            int col = strand.column();
            if (col < minCol) {
                minCol = col;
            }
            if (col > maxCol) {
                maxCol = col;
            }
            if (strand.getDomain().isPower()) {
                hasPower = true;
            } else {
                hasData = true;
            }
            CableSpec spec = CablePalette.byPaletteId(strand.getCablePaletteId());
            if (spec != null && spec.radiusPx() > maxRad) {
                maxRad = spec.radiusPx();
            }
        }

        if (exitCount == 0) {
            return;
        }

        int accentRgb = (hasPower && !hasData) ? RGB_ACCENT_POWER : RGB_ACCENT_DATA;
        byte gFlags = (byte) (TrayRenderPlan.FLAG_SHADED | TrayRenderPlan.FLAG_GROMMET);

        if (dir == DIR_UP || dir == DIR_DOWN) {
            appendVerticalFaceGland(buf, dir, ceil, floor0, wallTop, exitCount, minCol, maxCol,
                    singleSlot, maxRad, accentRgb, palette, gFlags);
            return;
        }

        int ax = axisOf(dir);
        float s = dirSign(dir);
        float tInner = s > 0 ? 13.1f : 0.9f;
        float tOuter = s > 0 ? 15.1f : 2.9f;
        float g0 = s > 0 ? 15.1f : 0.0f;
        float g1 = s > 0 ? 16.0f : 0.9f;

        float bodyY0 = floor0 + 0.85f;
        float bodyY1 = wallTop + 1.0f;

        if (exitCount == 1) {
            // Compact single transition blackbox gland centered around the exiting lane
            float c = laneCoordPx(singleSlot);
            float spanMin = c - SINGLE_GLAND_HALF_WIDTH_PX;
            float spanMax = c + SINGLE_GLAND_HALF_WIDTH_PX;
            float gMin = c - Math.max(0.95f, maxRad + 0.35f);
            float gMax = c + Math.max(0.95f, maxRad + 0.35f);

            addFaceBox(buf, ax, tInner, tOuter, spanMin, spanMax, bodyY0, bodyY1, palette.glandRgb(), gFlags);
            addFaceBox(buf, ax, tInner - 0.16f, tOuter + 0.16f, spanMin - 0.18f, spanMax + 0.18f,
                    bodyY1 - 0.38f, bodyY1 + 0.24f, palette.bevelRgb(), gFlags);
            addFaceBox(buf, ax, g0, g1, gMin, gMax, laneYPx(singleSlot, ceil) - 1.15f,
                    laneYPx(singleSlot, ceil) + 1.15f, palette.grommetRgb(), gFlags);
            addFaceBox(buf, ax, tInner + 0.3f, tOuter - 0.3f, c - 0.45f, c + 0.45f,
                    bodyY1 + 0.24f, bodyY1 + 0.42f, accentRgb,
                    (byte) (TrayRenderPlan.FLAG_GROMMET | TrayRenderPlan.FLAG_EMISSIVE));
            buf.singleGlandCount++;
        } else {
            // Continuous wide micro-chamfered waterfall brush-strip grommet spanning [minCol, maxCol] + margin
            float spanMin = laneCoordPx(minCol) - maxRad - WATERFALL_MARGIN_PX;
            float spanMax = laneCoordPx(maxCol) + maxRad + WATERFALL_MARGIN_PX;
            float brushInset = 0.32f;

            // Main housing block
            addFaceBox(buf, ax, tInner, tOuter, spanMin, spanMax, bodyY0, bodyY1, palette.glandRgb(), gFlags);
            // Top & bottom micro-chamfered bevel flange strips
            addFaceBox(buf, ax, tInner - 0.18f, tOuter + 0.18f, spanMin - 0.20f, spanMax + 0.20f,
                    bodyY1 - 0.36f, bodyY1 + 0.28f, palette.bevelRgb(), gFlags);
            addFaceBox(buf, ax, tInner - 0.14f, tOuter + 0.14f, spanMin - 0.16f, spanMax + 0.16f,
                    bodyY0 - 0.22f, bodyY0 + 0.24f, palette.bevelRgb(), gFlags);
            // Left & right side bevel flange cheeks
            addFaceBox(buf, ax, tInner - 0.16f, tOuter + 0.16f, spanMin - 0.22f, spanMin + 0.22f,
                    bodyY0, bodyY1, palette.bevelRgb(), gFlags);
            addFaceBox(buf, ax, tInner - 0.16f, tOuter + 0.16f, spanMax - 0.22f, spanMax + 0.22f,
                    bodyY0, bodyY1, palette.bevelRgb(), gFlags);
            // Continuous brush-strip throat facing the exiting boundary
            addFaceBox(buf, ax, g0, g1, spanMin + brushInset, spanMax - brushInset,
                    bodyY0 + 0.55f, bodyY1 - 0.45f, palette.grommetRgb(), gFlags);
            // Top media marker bar
            float mid = 0.5f * (spanMin + spanMax);
            addFaceBox(buf, ax, tInner + 0.32f, tOuter - 0.32f, mid - 0.9f, mid + 0.9f,
                    bodyY1 + 0.28f, bodyY1 + 0.46f, accentRgb,
                    (byte) (TrayRenderPlan.FLAG_GROMMET | TrayRenderPlan.FLAG_EMISSIVE));
            buf.waterfallGrommetCount++;
        }

        // Docking stub extension beyond block boundary for BACK_HALF_BLOCK cabinets (0 px for FULL_BLOCK)
        if (dockStubPx > 0.0f) {
            float stubStart = s > 0 ? 16.0f : -dockStubPx;
            float stubEnd = stubStart + dockStubPx;
            for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
                TrayStrand strand = node.getStrand(slot);
                if (strand.isEmpty() || !strand.isExternalExit(dir)) {
                    continue;
                }
                CableSpec spec = CablePalette.byPaletteId(strand.getCablePaletteId());
                if (spec == null) {
                    continue;
                }
                float rad = spec.radiusPx();
                float cLat = laneCoordPx(slot);
                float cY = laneYPx(slot, ceil);
                byte sFlags = strandFlags(spec);
                addStrandFaceBox(buf, ax, stubStart, stubEnd, cLat - rad, cLat + rad, cY - rad, cY + rad,
                        spec.jacketRgb(), sFlags, (byte) spec.paletteId(), (byte) ax);
                buf.strandSegmentCount++;
            }
        }
    }

    private static void appendVerticalFaceGland(
            Buffer buf,
            int dir,
            boolean ceil,
            float floor0,
            float wallTop,
            int exitCount,
            int minCol,
            int maxCol,
            int singleSlot,
            float maxRad,
            int accentRgb,
            ThemePalette palette,
            byte gFlags
    ) {
        if (exitCount == 1) {
            float cx = laneCoordPx(singleSlot);
            float cz = laneCoordPx(singleSlot);
            float r = SINGLE_GLAND_HALF_WIDTH_PX;
            if (dir == DIR_UP) {
                buf.addBox(cx - r, wallTop - 0.6f, cz - r, cx + r, 15.2f, cz + r, palette.glandRgb(), gFlags);
                buf.addBox(cx - (r - 0.35f), 15.2f, cz - (r - 0.35f), cx + (r - 0.35f), 16.0f, cz + (r - 0.35f),
                        palette.grommetRgb(), gFlags);
            } else {
                buf.addBox(cx - r, 0.8f, cz - r, cx + r, floor0 + 0.3f, cz + r, palette.glandRgb(), gFlags);
                buf.addBox(cx - (r - 0.35f), 0.0f, cz - (r - 0.35f), cx + (r - 0.35f), 0.8f, cz + (r - 0.35f),
                        palette.grommetRgb(), gFlags);
            }
            buf.singleGlandCount++;
        } else {
            float x0 = laneCoordPx(minCol) - maxRad - WATERFALL_MARGIN_PX;
            float x1 = laneCoordPx(maxCol) + maxRad + WATERFALL_MARGIN_PX;
            float z0 = x0;
            float z1 = x1;
            if (dir == DIR_UP) {
                buf.addBox(x0, wallTop - 0.8f, z0, x1, 15.2f, z1, palette.glandRgb(), gFlags);
                buf.addBox(x0 - 0.25f, wallTop - 0.8f, z0 - 0.25f, x1 + 0.25f, wallTop + 0.2f, z1 + 0.25f,
                        palette.bevelRgb(), gFlags);
                buf.addBox(x0 + 0.35f, 15.2f, z0 + 0.35f, x1 - 0.35f, 16.0f, z1 - 0.35f,
                        palette.grommetRgb(), gFlags);
                float mid = 0.5f * (x0 + x1);
                buf.addBox(mid - 0.8f, ceil ? 14.3f : 10.2f, z0 - 0.12f, mid + 0.8f, ceil ? 15.0f : 11.4f, z0 + 0.05f,
                        accentRgb, (byte) (TrayRenderPlan.FLAG_GROMMET | TrayRenderPlan.FLAG_EMISSIVE));
            } else {
                buf.addBox(x0, 0.8f, z0, x1, floor0 + 0.25f, z1, palette.glandRgb(), gFlags);
                buf.addBox(x0 + 0.35f, 0.0f, z0 + 0.35f, x1 - 0.35f, 0.8f, z1 - 0.35f,
                        palette.grommetRgb(), gFlags);
            }
            buf.waterfallGrommetCount++;
        }
    }

    private static void appendEmiWarnings(Buffer buf, CableBundleNode node, boolean ceil) {
        byte warnFlags = (byte) (TrayRenderPlan.FLAG_EMI_WARN | TrayRenderPlan.FLAG_EMISSIVE);
        float midY = 0.5f * (laneYPx(0, ceil) + laneYPx(4, ceil));
        for (int col = 0; col < TrayStrand.COLUMNS; col++) {
            if (!node.hasColumnEmiHazard(col)) {
                continue;
            }
            float cx = laneCoordPx(col);
            buf.addBox(cx - 0.65f, midY - 0.14f, 3.2f, cx + 0.65f, midY + 0.14f, 12.8f, RGB_EMI_WARN, warnFlags);
        }
    }

    private static void appendStrand(
            Buffer buf,
            TraySnapshotInput input,
            int slot,
            TrayStrand strand,
            CableSpec spec,
            boolean ceil,
            float floor0,
            float wallTop
    ) {
        int rgb = spec.jacketRgb();
        float rad = spec.radiusPx();
        byte pid = (byte) spec.paletteId();
        byte sFlags = strandFlags(spec);

        int connMask = strand.getConnectionMask() & 0x3F;
        boolean vertTrayDown = (connMask & (1 << DIR_DOWN)) != 0
                && !strand.isExternalExit(DIR_DOWN) && input.isTrayConnected(DIR_DOWN);
        boolean vertTrayUp = (connMask & (1 << DIR_UP)) != 0
                && !strand.isExternalExit(DIR_UP) && input.isTrayConnected(DIR_UP);
        boolean hasWestEastLink = (connMask & ((1 << DIR_WEST) | (1 << DIR_EAST))) != 0;

        float cx = laneCoordPx(slot);
        float cy = laneYPx(slot, ceil);
        float cz = ((vertTrayDown || vertTrayUp) && !hasWestEastLink)
                ? riserLaneZPx(slot)
                : laneCoordPx(slot);

        int[] conn = new int[6];
        int deg = 0;
        for (int dir = 0; dir < TrayStrand.DIRECTION_COUNT; dir++) {
            if ((connMask & (1 << dir)) != 0) {
                conn[deg++] = dir;
            }
        }

        if (deg == 0) {
            float z0 = 3.84f;
            float z1 = 12.16f;
            appendAxialStrandBox(buf, 2, z0, z1, cx - rad, cx + rad, cy - rad, cy + rad, rgb, sFlags, pid);
            appendStrippedEnd(buf, 2, z0, -1.0f, 1.15f, cx, cy, rad, strand.getDomain().isPower());
            appendStrippedEnd(buf, 2, z1, 1.0f, 1.15f, cx, cy, rad, strand.getDomain().isPower());
            return;
        }

        if (deg == 1) {
            int dir = conn[0];
            buf.addStrandBox(cx - rad, cy - rad, cz - rad, cx + rad, cy + rad, cz + rad,
                    rgb, sFlags, pid, (byte) axisOf(dir));
            buf.strandSegmentCount++;
            appendStrandArm(buf, input, slot, strand, dir, cx, cy, cz, rad, rgb, sFlags, pid, ceil, floor0, wallTop);
            int tailAxis = (dir == DIR_UP || dir == DIR_DOWN) ? 2 : axisOf(dir);
            float outSign = (dir == DIR_UP || dir == DIR_DOWN) ? 1.0f : -dirSign(dir);
            float ca = compAxis(cx, cy, cz, tailAxis);
            float cu = compU(cx, cy, cz, tailAxis);
            float cv = compV(cx, cy, cz, tailAxis);
            float tStart = ca + outSign * rad;
            float tEnd = ca + outSign * 2.24f;
            appendAxialStrandBox(buf, tailAxis, tStart, tEnd, cu - rad, cu + rad, cv - rad, cv + rad, rgb, sFlags, pid);
            appendStrippedEnd(buf, tailAxis, tEnd, outSign, 1.2f, cu, cv, rad, strand.getDomain().isPower());
            return;
        }

        // Fast path: straight same-lane pass-through with no external exit and matching mount height
        if (deg == 2
                && conn[0] == oppositeDir(conn[1])
                && strand.getNeighborSlot(conn[0]) == slot
                && strand.getNeighborSlot(conn[1]) == slot
                && !needsHeightTransition(input, conn[0], ceil)
                && !needsHeightTransition(input, conn[1], ceil)) {
            int ax = axisOf(conn[0]);
            float cu = compU(cx, cy, cz, ax);
            float cv = compV(cx, cy, cz, ax);
            appendAxialStrandBox(buf, ax, 0.0f, 16.0f, cu - rad, cu + rad, cv - rad, cv + rad, rgb, sFlags, pid);
            return;
        }

        // Fast path: sharp 90-degree orthogonal corner within the same lane and mount height
        if (deg == 2
                && conn[0] != oppositeDir(conn[1])
                && strand.getNeighborSlot(conn[0]) == slot
                && strand.getNeighborSlot(conn[1]) == slot
                && !needsHeightTransition(input, conn[0], ceil)
                && !needsHeightTransition(input, conn[1], ceil)
                && !((vertTrayDown || vertTrayUp) && hasWestEastLink)) {
            appendOrthogonalBend(buf, cx, cy, cz, rad, conn[0], conn[1], rgb, sFlags, pid);
            return;
        }

        // General case: single square hub cube + flush non-overlapping orthogonal arms
        buf.addStrandBox(cx - rad, cy - rad, cz - rad, cx + rad, cy + rad, cz + rad,
                rgb, sFlags, pid, (byte) axisOf(conn[0]));
        buf.strandSegmentCount++;
        for (int i = 0; i < deg; i++) {
            appendStrandArm(buf, input, slot, strand, conn[i], cx, cy, cz, rad, rgb, sFlags, pid, ceil, floor0, wallTop);
        }
    }

    private static boolean needsHeightTransition(TraySnapshotInput input, int dir, boolean thisCeiling) {
        return dir >= DIR_NORTH && input.isTrayConnected(dir) && input.isNeighborCeiling(dir) != thisCeiling;
    }

    private static void appendStrandArm(
            Buffer buf,
            TraySnapshotInput input,
            int slot,
            TrayStrand strand,
            int dir,
            float cx,
            float cy,
            float cz,
            float rad,
            int rgb,
            byte sFlags,
            byte pid,
            boolean ceil,
            float floor0,
            float wallTop
    ) {
        int ax = axisOf(dir);
        float s = dirSign(dir);
        float ca = compAxis(cx, cy, cz, ax);
        float cu = compU(cx, cy, cz, ax);
        float cv = compV(cx, cy, cz, ax);
        float armStart = ca + s * rad;

        if (strand.isExternalExit(dir)) {
            float stub = input.dockStubPx(dir);
            if (dir == DIR_UP) {
                float topY = 16.0f + stub;
                appendAxialStrandBox(buf, 1, armStart, topY, cx - rad, cx + rad, cz - rad, cz + rad, rgb, sFlags, pid);
            } else if (dir == DIR_DOWN) {
                // Flush exit all the way down to y=0.0 (-dockStubPx), zero air gap above racks/towers.
                float bottomY = -stub;
                appendAxialStrandBox(buf, 1, bottomY, armStart, cx - rad, cx + rad, cz - rad, cz + rad, rgb, sFlags, pid);
            } else {
                float tExit = s > 0 ? (16.0f + stub) : -stub;
                appendAxialStrandBox(buf, ax, armStart, tExit, cu - rad, cu + rad, cv - rad, cv + rad, rgb, sFlags, pid);
            }
            return;
        }

        int nbSlot = strand.getNeighborSlot(dir);
        // Orthogonal Z-jog when a horizontal West/East strand turns into a vertical riser shaft.
        if ((dir == DIR_UP || dir == DIR_DOWN) && input.isTrayConnected(dir)) {
            int targetSlot = (nbSlot >= 0) ? nbSlot : slot;
            float targetZ = riserLaneZPx(targetSlot);
            float tFace = (dir == DIR_UP) ? 16.0f : 0.0f;
            if (Math.abs(targetZ - cz) > 0.01f) {
                float zSign = (targetZ > cz) ? 1.0f : -1.0f;
                float jogStart = cz + zSign * rad;
                float jogEnd = targetZ - zSign * rad;
                if ((zSign > 0 && jogStart < jogEnd) || (zSign < 0 && jogStart > jogEnd)) {
                    appendAxialStrandBox(buf, 2, jogStart, jogEnd,
                            cx - rad, cx + rad, cy - rad, cy + rad, rgb, sFlags, pid);
                }
                buf.addStrandBox(cx - rad, cy - rad, targetZ - rad, cx + rad, cy + rad, targetZ + rad,
                        rgb, sFlags, pid, (byte) 1);
                buf.strandSegmentCount++;
                appendAxialStrandBox(buf, 1, armStart, tFace,
                        cx - rad, cx + rad, targetZ - rad, targetZ + rad, rgb, sFlags, pid);
                return;
            }
            appendAxialStrandBox(buf, 1, armStart, tFace,
                    cx - rad, cx + rad, cz - rad, cz + rad, rgb, sFlags, pid);
            return;
        }

        // Horizontal FLOOR <-> CEILING riser cable path using strictly orthogonal 90-degree prisms
        if (needsHeightTransition(input, dir, ceil)) {
            boolean nbCeil = input.isNeighborCeiling(dir);
            int targetSlot = (nbSlot >= 0) ? nbSlot : slot;
            float nbY = laneYPx(targetSlot, nbCeil);
            float tRiser = s > 0 ? 14.5f : 1.5f;
            float tFace = s > 0 ? 16.0f : 0.0f;
            float midY = 0.5f * (cy + nbY);
            float vertSign = (midY >= cy) ? 1.0f : -1.0f;

            // 1. Horizontal run along lane to outer face of lower/upper riser corner cube
            float runEnd = tRiser - s * rad;
            appendAxialStrandBox(buf, ax, armStart, runEnd, cu - rad, cu + rad, cv - rad, cv + rad, rgb, sFlags, pid);
            // 2. Corner cube at (tRiser, cy)
            float bx = (ax == 0) ? tRiser : cx;
            float bz = (ax == 2) ? tRiser : cz;
            buf.addStrandBox(bx - rad, cy - rad, bz - rad, bx + rad, cy + rad, bz + rad,
                    rgb, sFlags, pid, (byte) 1);
            buf.strandSegmentCount++;
            // 3. Vertical riser climb from outer face of corner cube to midY cube outer face
            float vertStart = cy + vertSign * rad;
            float vertEnd = midY - vertSign * rad;
            if ((vertSign > 0 && vertStart < vertEnd) || (vertSign < 0 && vertStart > vertEnd)) {
                appendAxialStrandBox(buf, 1, vertStart, vertEnd, bx - rad, bx + rad, bz - rad, bz + rad, rgb, sFlags, pid);
            }
            // 4. Midpoint corner cube bridging into horizontal face exit
            buf.addStrandBox(bx - rad, midY - rad, bz - rad, bx + rad, midY + rad, bz + rad,
                    rgb, sFlags, pid, (byte) ax);
            buf.strandSegmentCount++;
            // 5. Horizontal stub to face boundary (orthogonal jog if targetSlot differs laterally)
            float exitStart = tRiser + s * rad;
            float midLat = (ax == 0) ? bz : bx;
            float targetLat = laneCoordPx(targetSlot);
            if (Math.abs(targetLat - midLat) > 0.01f) {
                float latSign = (targetLat > midLat) ? 1.0f : -1.0f;
                int latAxis = (ax == 0) ? 2 : 0;
                float jogStart = midLat + latSign * rad;
                float jogEnd = targetLat - latSign * rad;
                if ((latSign > 0 && jogStart < jogEnd) || (latSign < 0 && jogStart > jogEnd)) {
                    if (ax == 0) {
                        appendAxialStrandBox(buf, latAxis, jogStart, jogEnd, tRiser - rad, tRiser + rad,
                                midY - rad, midY + rad, rgb, sFlags, pid);
                    } else {
                        appendAxialStrandBox(buf, latAxis, jogStart, jogEnd, midY - rad, midY + rad,
                                tRiser - rad, tRiser + rad, rgb, sFlags, pid);
                    }
                }
                float tx = (ax == 0) ? tRiser : targetLat;
                float tz = (ax == 2) ? tRiser : targetLat;
                buf.addStrandBox(tx - rad, midY - rad, tz - rad, tx + rad, midY + rad, tz + rad,
                        rgb, sFlags, pid, (byte) ax);
                buf.strandSegmentCount++;
                if (ax == 0) {
                    appendAxialStrandBox(buf, 0, exitStart, tFace, midY - rad, midY + rad,
                            targetLat - rad, targetLat + rad, rgb, sFlags, pid);
                } else {
                    appendAxialStrandBox(buf, 2, exitStart, tFace, targetLat - rad, targetLat + rad,
                            midY - rad, midY + rad, rgb, sFlags, pid);
                }
            } else {
                if (ax == 0) {
                    appendAxialStrandBox(buf, 0, exitStart, tFace, midY - rad, midY + rad,
                            bz - rad, bz + rad, rgb, sFlags, pid);
                } else {
                    appendAxialStrandBox(buf, 2, exitStart, tFace, bx - rad, bx + rad,
                            midY - rad, midY + rad, rgb, sFlags, pid);
                }
            }
            return;
        }

        if (nbSlot >= 0 && nbSlot != slot) {
            float nbCx = laneCoordPx(nbSlot);
            float nbCy = laneYPx(nbSlot, ceil);
            float nbCz = laneCoordPx(nbSlot);
            float midU = 0.5f * (cu + compU(nbCx, nbCy, nbCz, ax));
            float midV = 0.5f * (cv + compV(nbCx, nbCy, nbCz, ax));
            float tJog = s > 0 ? 13.5f : 2.5f;
            float tFace = s > 0 ? 16.0f : 0.0f;

            // 1. Axial run from hub face to jog corner cube
            float runEnd = tJog - s * rad;
            appendAxialStrandBox(buf, ax, armStart, runEnd, cu - rad, cu + rad, cv - rad, cv + rad, rgb, sFlags, pid);

            // 2. Orthogonal jog segments at tJog (full 2*rad cross-section, zero diagonal wedges)
            float jx0 = (ax == 0) ? tJog : cu;
            float jy0 = (ax == 0) ? cu : cv;
            float jz0 = (ax == 2) ? tJog : cv;
            float jx1 = (ax == 0) ? tJog : midU;
            float jy1 = (ax == 0) ? midU : midV;
            float jz1 = (ax == 2) ? tJog : midV;

            float dLat = (ax == 0) ? Math.abs(jz1 - jz0) : Math.abs(jx1 - jx0);
            float dY = Math.abs(jy1 - jy0);
            if ((dLat > 0.01f && dLat < 2.0f * rad) || (dY > 0.01f && dY < 2.0f * rad)) {
                // Tight step: single axis-aligned junction prism bridging [j0..j1] flush at tJog
                buf.addStrandBox(
                        Math.min(jx0, jx1) - rad, Math.min(jy0, jy1) - rad, Math.min(jz0, jz1) - rad,
                        Math.max(jx0, jx1) + rad, Math.max(jy0, jy1) + rad, Math.max(jz0, jz1) + rad,
                        rgb, sFlags, pid, (byte) ax);
                buf.strandSegmentCount++;
            } else {
                buf.addStrandBox(jx0 - rad, jy0 - rad, jz0 - rad, jx0 + rad, jy0 + rad, jz0 + rad,
                        rgb, sFlags, pid, (byte) ax);
                buf.strandSegmentCount++;

                // Lateral step (X or Z) if needed
                if (dLat > 0.01f) {
                    if (ax == 2) {
                        float lxSign = (jx1 > jx0) ? 1.0f : -1.0f;
                        float lx0 = jx0 + lxSign * rad;
                        float lx1 = jx1 - lxSign * rad;
                        if ((lxSign > 0 && lx0 < lx1) || (lxSign < 0 && lx0 > lx1)) {
                            appendAxialStrandBox(buf, 0, lx0, lx1,
                                    jy0 - rad, jy0 + rad, jz0 - rad, jz0 + rad, rgb, sFlags, pid);
                        }
                    } else {
                        float lzSign = (jz1 > jz0) ? 1.0f : -1.0f;
                        float lz0 = jz0 + lzSign * rad;
                        float lz1 = jz1 - lzSign * rad;
                        if ((lzSign > 0 && lz0 < lz1) || (lzSign < 0 && lz0 > lz1)) {
                            appendAxialStrandBox(buf, 2, lz0, lz1,
                                    jx0 - rad, jx0 + rad, jy0 - rad, jy0 + rad, rgb, sFlags, pid);
                        }
                    }
                }
                // Vertical step (Y) if needed
                if (dY > 0.01f) {
                    if (dLat > 0.01f) {
                        buf.addStrandBox(jx1 - rad, jy0 - rad, jz1 - rad, jx1 + rad, jy0 + rad, jz1 + rad,
                                rgb, sFlags, pid, (byte) 1);
                        buf.strandSegmentCount++;
                    }
                    float lySign = (jy1 > jy0) ? 1.0f : -1.0f;
                    float ly0 = jy0 + lySign * rad;
                    float ly1 = jy1 - lySign * rad;
                    if ((lySign > 0 && ly0 < ly1) || (lySign < 0 && ly0 > ly1)) {
                        appendAxialStrandBox(buf, 1, ly0, ly1,
                                jx1 - rad, jx1 + rad, jz1 - rad, jz1 + rad, rgb, sFlags, pid);
                    }
                }

                buf.addStrandBox(jx1 - rad, jy1 - rad, jz1 - rad, jx1 + rad, jy1 + rad, jz1 + rad,
                        rgb, sFlags, pid, (byte) ax);
                buf.strandSegmentCount++;
            }

            // 3. Final orthogonal run from jog corner cube to block face
            appendAxialStrandBox(buf, ax, tJog + s * rad, tFace, midU - rad, midU + rad, midV - rad, midV + rad,
                    rgb, sFlags, pid);
            return;
        }

        float tFace = s > 0 ? 16.0f : 0.0f;
        appendAxialStrandBox(buf, ax, armStart, tFace, cu - rad, cu + rad, cv - rad, cv + rad, rgb, sFlags, pid);
    }

    /**
     * Emits a sharp 90-degree orthogonal corner connecting two perpendicular directions
     * around {@code (cx, cy, cz)} using one flush square corner cube and two non-overlapping arms.
     */
    public static void appendSmoothVoxelBend(
            Buffer buf,
            float cx,
            float cy,
            float cz,
            float rad,
            int d1,
            int d2,
            int rgb,
            byte flags
    ) {
        appendOrthogonalBend(buf, cx, cy, cz, rad, d1, d2, rgb, flags, (byte) 0);
    }

    private static void appendOrthogonalBend(
            Buffer buf,
            float cx,
            float cy,
            float cz,
            float rad,
            int d1,
            int d2,
            int rgb,
            byte flags,
            byte pid
    ) {
        int ax1 = axisOf(d1);
        int ax2 = axisOf(d2);
        float s1 = dirSign(d1);
        float s2 = dirSign(d2);
        float c1 = compAxis(cx, cy, cz, ax1);
        float c2 = compAxis(cx, cy, cz, ax2);

        // Flush square corner cube (2*rad x 2*rad x 2*rad)
        buf.addStrandBox(cx - rad, cy - rad, cz - rad, cx + rad, cy + rad, cz + rad, rgb, flags, pid, (byte) ax1);
        buf.strandSegmentCount++;

        float arm1Start = c1 + s1 * rad;
        float arm1End = s1 > 0 ? 16.0f : 0.0f;
        if ((s1 > 0 && arm1Start < arm1End) || (s1 < 0 && arm1Start > arm1End)) {
            appendAxialStrandBox(buf, ax1, arm1Start, arm1End,
                    compU(cx, cy, cz, ax1) - rad, compU(cx, cy, cz, ax1) + rad,
                    compV(cx, cy, cz, ax1) - rad, compV(cx, cy, cz, ax1) + rad, rgb, flags, pid);
        }

        float arm2Start = c2 + s2 * rad;
        float arm2End = s2 > 0 ? 16.0f : 0.0f;
        if ((s2 > 0 && arm2Start < arm2End) || (s2 < 0 && arm2Start > arm2End)) {
            appendAxialStrandBox(buf, ax2, arm2Start, arm2End,
                    compU(cx, cy, cz, ax2) - rad, compU(cx, cy, cz, ax2) + rad,
                    compV(cx, cy, cz, ax2) - rad, compV(cx, cy, cz, ax2) + rad, rgb, flags, pid);
        }
    }

    private static void appendStrippedEnd(
            Buffer buf,
            int axis,
            float tBase,
            float outSign,
            float length,
            float cu,
            float cv,
            float rad,
            boolean isPower
    ) {
        float tIns = tBase + outSign * (length * 0.56f);
        float tTip = tBase + outSign * length;
        byte f = TrayRenderPlan.FLAG_SHADED;
        appendAxialBoxNoCount(buf, axis, tBase, tBase + outSign * 0.18f, cu - rad, cu + rad, cv - rad, cv + rad,
                RGB_COLLAR_DARK, f);
        if (isPower) {
            appendSubLead(buf, axis, tBase, tIns, tTip, cu, cv, rad, 3.0f, 3.0f, 7.0f, 7.0f, RGB_VDE_BROWN);
            appendSubLead(buf, axis, tBase, tIns, tTip, cu, cv, rad, 9.0f, 3.0f, 13.0f, 7.0f, RGB_VDE_BLACK);
            appendSubLead(buf, axis, tBase, tIns, tTip, cu, cv, rad, 6.0f, 9.0f, 10.0f, 13.0f, RGB_VDE_BLUE);
        } else {
            appendSubLead(buf, axis, tBase, tIns, tTip, cu, cv, rad, 3.2f, 3.2f, 6.6f, 6.6f, RGB_VDE_BLUE);
            appendSubLead(buf, axis, tBase, tIns, tTip, cu, cv, rad, 9.4f, 3.2f, 12.8f, 6.6f, RGB_CAT_ORANGE);
            appendSubLead(buf, axis, tBase, tIns, tTip, cu, cv, rad, 3.2f, 9.4f, 6.6f, 12.8f, RGB_CAT_GREEN);
            appendSubLead(buf, axis, tBase, tIns, tTip, cu, cv, rad, 9.4f, 9.4f, 12.8f, 12.8f, RGB_VDE_BROWN);
        }
    }

    private static void appendSubLead(
            Buffer buf,
            int axis,
            float tBase, float tIns, float tTip,
            float cu, float cv, float halfR,
            float px0, float py0, float px1, float py1,
            int insRgb
    ) {
        byte f = TrayRenderPlan.FLAG_SHADED;
        float u0 = cu + ((px0 - 8.0f) / 8.0f) * halfR;
        float u1 = cu + ((px1 - 8.0f) / 8.0f) * halfR;
        float v0 = cv + ((py0 - 8.0f) / 8.0f) * halfR;
        float v1 = cv + ((py1 - 8.0f) / 8.0f) * halfR;
        appendAxialBoxNoCount(buf, axis, tBase, tIns, u0, u1, v0, v1, insRgb, f);
        float tu0 = cu + ((px0 + 0.8f - 8.0f) / 8.0f) * halfR;
        float tu1 = cu + ((px1 - 0.8f - 8.0f) / 8.0f) * halfR;
        float tv0 = cv + ((py0 + 0.8f - 8.0f) / 8.0f) * halfR;
        float tv1 = cv + ((py1 - 0.8f - 8.0f) / 8.0f) * halfR;
        appendAxialBoxNoCount(buf, axis, tIns, tTip, tu0, tu1, tv0, tv1, RGB_COPPER_TIP, f);
    }

    private static byte strandFlags(CableSpec spec) {
        return spec.brushedSheath()
                ? (byte) (TrayRenderPlan.FLAG_SHADED | TrayRenderPlan.FLAG_BRUSHED_SHEATH)
                : TrayRenderPlan.FLAG_SHADED;
    }

    private static void addFaceBox(
            Buffer buf,
            int axis,
            float t0, float t1,
            float lat0, float lat1,
            float y0, float y1,
            int rgb,
            byte flags
    ) {
        if (axis == 0) {
            buf.addBox(t0, y0, lat0, t1, y1, lat1, rgb, flags);
        } else {
            buf.addBox(lat0, y0, t0, lat1, y1, t1, rgb, flags);
        }
    }

    private static void addStrandFaceBox(
            Buffer buf,
            int axis,
            float t0, float t1,
            float lat0, float lat1,
            float y0, float y1,
            int rgb,
            byte flags,
            byte pid,
            byte runAxis
    ) {
        if (axis == 0) {
            buf.addStrandBox(t0, y0, lat0, t1, y1, lat1, rgb, flags, pid, runAxis);
        } else {
            buf.addStrandBox(lat0, y0, t0, lat1, y1, t1, rgb, flags, pid, runAxis);
        }
    }

    private static void appendAxialStrandBox(
            Buffer buf, int axis, float t0, float t1, float u0, float u1, float v0, float v1,
            int rgb, byte flags, byte pid
    ) {
        boolean added = switch (axis) {
            case 0 -> buf.addStrandBox(t0, u0, v0, t1, u1, v1, rgb, flags, pid, (byte) 0);
            case 1 -> buf.addStrandBox(u0, t0, v0, u1, t1, v1, rgb, flags, pid, (byte) 1);
            default -> buf.addStrandBox(u0, v0, t0, u1, v1, t1, rgb, flags, pid, (byte) 2);
        };
        if (added) {
            buf.strandSegmentCount++;
        }
    }

    private static boolean appendAxialBoxNoCount(
            Buffer buf, int axis, float t0, float t1, float u0, float u1, float v0, float v1, int rgb, byte flags
    ) {
        return switch (axis) {
            case 0 -> buf.addBox(t0, u0, v0, t1, u1, v1, rgb, flags);
            case 1 -> buf.addBox(u0, t0, v0, u1, t1, v1, rgb, flags);
            default -> buf.addBox(u0, v0, t0, u1, v1, t1, rgb, flags);
        };
    }

    private static int axisOf(int dir) {
        return switch (dir) {
            case DIR_WEST, DIR_EAST -> 0;
            case DIR_DOWN, DIR_UP -> 1;
            default -> 2;
        };
    }

    private static float dirSign(int dir) {
        return (dir == DIR_UP || dir == DIR_SOUTH || dir == DIR_EAST) ? 1.0f : -1.0f;
    }

    private static int oppositeDir(int dir) {
        return dir ^ 1;
    }

    private static float compAxis(float cx, float cy, float cz, int axis) {
        return axis == 0 ? cx : (axis == 1 ? cy : cz);
    }

    private static float compU(float cx, float cy, float cz, int axis) {
        return axis == 0 ? cy : cx;
    }

    private static float compV(float cx, float cy, float cz, int axis) {
        return axis == 2 ? cy : cz;
    }

    /**
     * Growable primitive-array accumulator used during cache rebuilds (never per frame).
     */
    public static final class Buffer {
        private float[] boxes;
        private int[] colors;
        private byte[] flags;
        private byte[] paletteIds;
        private byte[] axes;
        private int count;
        int hangerRodCount;
        int waterfallGrommetCount;
        int singleGlandCount;
        int riserLadderCount;
        int strandSegmentCount;

        Buffer(int initialCapacity) {
            int cap = Math.max(16, initialCapacity);
            this.boxes = new float[cap * TrayRenderPlan.BOX_STRIDE];
            this.colors = new int[cap];
            this.flags = new byte[cap];
            this.paletteIds = new byte[cap];
            this.axes = new byte[cap];
        }

        boolean addBox(float x0, float y0, float z0, float x1, float y1, float z1, int rgb, byte boxFlags) {
            return addStrandBox(x0, y0, z0, x1, y1, z1, rgb, boxFlags, (byte) 0, (byte) 0);
        }

        boolean addStrandBox(
                float x0, float y0, float z0, float x1, float y1, float z1,
                int rgb, byte boxFlags, byte paletteId, byte axis
        ) {
            float minX = Math.min(x0, x1);
            float maxX = Math.max(x0, x1);
            float minY = Math.min(y0, y1);
            float maxY = Math.max(y0, y1);
            float minZ = Math.min(z0, z1);
            float maxZ = Math.max(z0, z1);
            if (maxX - minX < MIN_BOX_EXTENT || maxY - minY < MIN_BOX_EXTENT || maxZ - minZ < MIN_BOX_EXTENT) {
                return false;
            }
            ensureCapacity(this.count + 1);
            int base = this.count * TrayRenderPlan.BOX_STRIDE;
            this.boxes[base] = minX;
            this.boxes[base + 1] = minY;
            this.boxes[base + 2] = minZ;
            this.boxes[base + 3] = maxX;
            this.boxes[base + 4] = maxY;
            this.boxes[base + 5] = maxZ;
            this.colors[this.count] = 0xFF000000 | (rgb & 0xFFFFFF);
            this.flags[this.count] = boxFlags;
            this.paletteIds[this.count] = paletteId;
            this.axes[this.count] = axis;
            this.count++;
            return true;
        }

        private void ensureCapacity(int needed) {
            if (needed <= this.colors.length) {
                return;
            }
            int next = Math.max(needed, this.colors.length * 2);
            this.boxes = Arrays.copyOf(this.boxes, next * TrayRenderPlan.BOX_STRIDE);
            this.colors = Arrays.copyOf(this.colors, next);
            this.flags = Arrays.copyOf(this.flags, next);
            this.paletteIds = Arrays.copyOf(this.paletteIds, next);
            this.axes = Arrays.copyOf(this.axes, next);
        }

        TrayRenderPlan toPlan() {
            if (this.count == 0) {
                return TrayRenderPlan.EMPTY;
            }
            return new TrayRenderPlan(
                    Arrays.copyOf(this.boxes, this.count * TrayRenderPlan.BOX_STRIDE),
                    Arrays.copyOf(this.colors, this.count),
                    Arrays.copyOf(this.flags, this.count),
                    Arrays.copyOf(this.paletteIds, this.count),
                    Arrays.copyOf(this.axes, this.count),
                    this.count,
                    this.hangerRodCount,
                    this.waterfallGrommetCount,
                    this.singleGlandCount,
                    this.riserLadderCount,
                    this.strandSegmentCount
            );
        }
    }
}
