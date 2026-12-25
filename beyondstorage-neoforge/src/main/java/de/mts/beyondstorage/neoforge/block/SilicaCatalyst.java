package de.mts.beyondstorage.neoforge.block;

import net.minecraft.util.StringRepresentable;

/**
 * Catalyst state of {@code beyondstorage:silica_matrix}, determined by the block directly above it.
 */
public enum SilicaCatalyst implements StringRepresentable {
    NONE("none"),
    SILICON("silicon"),
    PHOTONIC("photonic");

    private final String serializedName;

    SilicaCatalyst(String serializedName) {
        this.serializedName = serializedName;
    }

    @Override
    public String getSerializedName() {
        return this.serializedName;
    }
}
