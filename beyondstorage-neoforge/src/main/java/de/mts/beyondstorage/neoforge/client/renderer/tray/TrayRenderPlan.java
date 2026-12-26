package de.mts.beyondstorage.neoforge.client.renderer.tray;

import java.util.Arrays;

/**
 * Immutable flat-primitive geometry plan for a single 8-lane cable tray block.
 *
 * <p>Pure Java and FML-free: stores all axis-aligned boxes in packed primitive arrays with
 * zero per-box object allocations. Coordinates are in block-local pixel units ({@code 0..16},
 * with optional docking stub extensions outside {@code [0, 16]} when mating with a
 * {@code BACK_HALF_BLOCK} cabinet).
 */
public final class TrayRenderPlan {
    public static final int BOX_STRIDE = 6;

    /** Directional JAPPA-style face shading enabled (disabled for flat/emissive accents). */
    public static final byte FLAG_SHADED = 1 << 0;
    /** Metallic braided / brushed sheath contrast (DAC, MPO, OSFP). */
    public static final byte FLAG_BRUSHED_SHEATH = 1 << 1;
    /** 230V-over-copper vertical column EMI warning marker. */
    public static final byte FLAG_EMI_WARN = 1 << 2;
    /** Ceiling threaded hanger rod ({@code 0.5 x 2.0 x 0.5 px}). */
    public static final byte FLAG_HANGER_ROD = 1 << 3;
    /** Single-strand transition gland or multi-strand waterfall brush grommet. */
    public static final byte FLAG_GROMMET = 1 << 4;
    /** Primary U-channel structural box (floor, walls, flanges, rungs). */
    public static final byte FLAG_CHANNEL = 1 << 5;
    /** Vertical riser ladder rail or rung. */
    public static final byte FLAG_RISER_LADDER = 1 << 6;
    /** Full-bright emissive element (light emission 15). */
    public static final byte FLAG_EMISSIVE = (byte) (1 << 7);

    public static final TrayRenderPlan EMPTY = new TrayRenderPlan(
            new float[0],
            new int[0],
            new byte[0],
            new byte[0],
            new byte[0],
            0,
            0,
            0,
            0,
            0,
            0
    );

    private final float[] boxes;
    private final int[] boxColors;
    private final byte[] boxFlags;
    private final byte[] boxPaletteIds;
    private final byte[] boxAxes;
    private final int boxCount;
    private final int hangerRodCount;
    private final int waterfallGrommetCount;
    private final int singleGlandCount;
    private final int riserLadderCount;
    private final int strandSegmentCount;

    public TrayRenderPlan(
            float[] boxes,
            int[] boxColors,
            byte[] boxFlags,
            int boxCount,
            int hangerRodCount,
            int waterfallGrommetCount,
            int singleGlandCount,
            int riserLadderCount,
            int strandSegmentCount
    ) {
        this(
                boxes,
                boxColors,
                boxFlags,
                new byte[Math.max(0, boxCount)],
                new byte[Math.max(0, boxCount)],
                boxCount,
                hangerRodCount,
                waterfallGrommetCount,
                singleGlandCount,
                riserLadderCount,
                strandSegmentCount
        );
    }

    public TrayRenderPlan(
            float[] boxes,
            int[] boxColors,
            byte[] boxFlags,
            byte[] boxPaletteIds,
            byte[] boxAxes,
            int boxCount,
            int hangerRodCount,
            int waterfallGrommetCount,
            int singleGlandCount,
            int riserLadderCount,
            int strandSegmentCount
    ) {
        if (boxCount < 0) {
            throw new IllegalArgumentException("boxCount must be >= 0: " + boxCount);
        }
        if (boxes.length < boxCount * BOX_STRIDE) {
            throw new IllegalArgumentException("boxes array too small for boxCount=" + boxCount);
        }
        if (boxColors.length < boxCount) {
            throw new IllegalArgumentException("boxColors array too small for boxCount=" + boxCount);
        }
        if (boxFlags.length < boxCount) {
            throw new IllegalArgumentException("boxFlags array too small for boxCount=" + boxCount);
        }
        if (boxPaletteIds.length < boxCount) {
            throw new IllegalArgumentException("boxPaletteIds array too small for boxCount=" + boxCount);
        }
        if (boxAxes.length < boxCount) {
            throw new IllegalArgumentException("boxAxes array too small for boxCount=" + boxCount);
        }
        this.boxes = boxes;
        this.boxColors = boxColors;
        this.boxFlags = boxFlags;
        this.boxPaletteIds = boxPaletteIds;
        this.boxAxes = boxAxes;
        this.boxCount = boxCount;
        this.hangerRodCount = hangerRodCount;
        this.waterfallGrommetCount = waterfallGrommetCount;
        this.singleGlandCount = singleGlandCount;
        this.riserLadderCount = riserLadderCount;
        this.strandSegmentCount = strandSegmentCount;
    }

    public int boxCount() {
        return this.boxCount;
    }

    public int hangerRodCount() {
        return this.hangerRodCount;
    }

    public int waterfallGrommetCount() {
        return this.waterfallGrommetCount;
    }

    public int singleGlandCount() {
        return this.singleGlandCount;
    }

    public int riserLadderCount() {
        return this.riserLadderCount;
    }

    public int strandSegmentCount() {
        return this.strandSegmentCount;
    }

    public float minX(int index) {
        return this.boxes[index * BOX_STRIDE];
    }

    public float minY(int index) {
        return this.boxes[index * BOX_STRIDE + 1];
    }

    public float minZ(int index) {
        return this.boxes[index * BOX_STRIDE + 2];
    }

    public float maxX(int index) {
        return this.boxes[index * BOX_STRIDE + 3];
    }

    public float maxY(int index) {
        return this.boxes[index * BOX_STRIDE + 4];
    }

    public float maxZ(int index) {
        return this.boxes[index * BOX_STRIDE + 5];
    }

    public int argb(int index) {
        return this.boxColors[index];
    }

    public byte flags(int index) {
        return this.boxFlags[index];
    }

    public byte paletteId(int index) {
        return this.boxPaletteIds[index];
    }

    public byte axis(int index) {
        return this.boxAxes[index];
    }

    public boolean hasFlag(int index, byte flag) {
        return (this.boxFlags[index] & flag) != 0;
    }

    /**
     * Returns an exact-length copy of the packed box coordinates (stride {@value #BOX_STRIDE}).
     */
    public float[] copyBoxes() {
        return Arrays.copyOf(this.boxes, this.boxCount * BOX_STRIDE);
    }

    /**
     * Returns an exact-length copy of the packed ARGB colors.
     */
    public int[] copyBoxColors() {
        return Arrays.copyOf(this.boxColors, this.boxCount);
    }

    /**
     * Returns an exact-length copy of the packed per-box flags.
     */
    public byte[] copyBoxFlags() {
        return Arrays.copyOf(this.boxFlags, this.boxCount);
    }
}
