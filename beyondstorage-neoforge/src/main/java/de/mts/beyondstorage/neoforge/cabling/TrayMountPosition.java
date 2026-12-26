package de.mts.beyondstorage.neoforge.cabling;

import net.minecraft.util.StringRepresentable;

/**
 * Vertical mounting position of a cable tray U-channel within its block space.
 *
 * <ul>
 *     <li>{@link #FLOOR}: U-channel spans {@code y = 2.0 .. 7.4 px}.</li>
 *     <li>{@link #CEILING}: U-channel spans {@code y = 8.6 .. 14.0 px} ({@code +6.6 px} offset).</li>
 * </ul>
 */
public enum TrayMountPosition implements StringRepresentable {
    FLOOR("floor", 2.0f, 7.4f, 0.0f),
    CEILING("ceiling", 8.6f, 14.0f, 6.6f);

    private final String serializedName;
    private final float minYPx;
    private final float maxYPx;
    private final float yOffsetPx;

    TrayMountPosition(String serializedName, float minYPx, float maxYPx, float yOffsetPx) {
        this.serializedName = serializedName;
        this.minYPx = minYPx;
        this.maxYPx = maxYPx;
        this.yOffsetPx = yOffsetPx;
    }

    @Override
    public String getSerializedName() {
        return this.serializedName;
    }

    public float minYPx() {
        return this.minYPx;
    }

    public float maxYPx() {
        return this.maxYPx;
    }

    public float yOffsetPx() {
        return this.yOffsetPx;
    }

    public boolean isCeiling() {
        return this == CEILING;
    }

    public static TrayMountPosition fromCeiling(boolean ceiling) {
        return ceiling ? CEILING : FLOOR;
    }
}
