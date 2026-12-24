package de.mts.beyondstorage.neoforge.block;

import net.minecraft.util.StringRepresentable;

/**
 * Vertical stacking state for {@code server_rack} blocks.
 */
public enum RackStackPart implements StringRepresentable {
    SINGLE("single"),
    BOTTOM("bottom"),
    MIDDLE("middle"),
    TOP("top");

    private final String serializedName;

    RackStackPart(String serializedName) {
        this.serializedName = serializedName;
    }

    @Override
    public String getSerializedName() {
        return this.serializedName;
    }
}
