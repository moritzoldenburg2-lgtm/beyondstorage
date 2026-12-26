package de.mts.beyondstorage.neoforge.cabling;

import net.minecraft.core.Direction;

/**
 * Declares how an adjacent block visually docks cable strands exiting a {@link CableTrayBlock}.
 */
public enum CableTrayDockingProfile {
    /** Standard full-width blocks and server racks (depth {@code 0..16 px}). */
    FULL_BLOCK(0, 8, 0.0f),
    /** Half-depth wall-mounted cabinets flush with their back wall (depth {@code 8..16 px}). */
    BACK_HALF_BLOCK(8, 12, 8.0f);

    private final int frontGapPx;
    private final int anchorDepthPx;
    private final float dockStubPx;

    CableTrayDockingProfile(int frontGapPx, int anchorDepthPx, float dockStubPx) {
        this.frontGapPx = frontGapPx;
        this.anchorDepthPx = anchorDepthPx;
        this.dockStubPx = dockStubPx;
    }

    /** Pixels between the block boundary and the front face when approached from the front. */
    public int frontGapPx() {
        return this.frontGapPx;
    }

    /** Depth (pixels from the front boundary) at which a docked strand should terminate. */
    public int anchorDepthPx() {
        return this.anchorDepthPx;
    }

    /** Extra horizontal stub extension (in block pixels) when docking onto the recessed front face. */
    public float dockStubPx() {
        return this.dockStubPx;
    }

    /**
     * Computes the stub extension in pixels when a tray approaches a block along {@code trayToBlockDir}
     * whose back wall points along {@code blockBackDir}.
     */
    public float dockStubForFace(Direction trayToBlockDir, Direction blockBackDir) {
        if (this.dockStubPx <= 0.0f || trayToBlockDir == null || blockBackDir == null) {
            return 0.0f;
        }
        return trayToBlockDir == blockBackDir ? this.dockStubPx : 0.0f;
    }
}
