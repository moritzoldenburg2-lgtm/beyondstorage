package de.mts.beyondstorage.neoforge.block;

import net.minecraft.resources.Identifier;
import net.minecraft.util.StringRepresentable;

/**
 * Visual and fluid variant of {@code beyondstorage:silicon_stalactite}.
 */
public enum StalactiteVariant implements StringRepresentable {
    SILICON("silicon", 0xCBD5E1, 0xFFCBD5E1, Identifier.fromNamespaceAndPath("beyondstorage", "liquid_monosilicon")),
    PHOTONIC("photonic", 0xA855F7, 0xFFA855F7, Identifier.fromNamespaceAndPath("beyondstorage", "doped_photonic_fluid"));

    private final String serializedName;
    private final int rgbColor;
    private final int argbColor;
    private final Identifier outputFluidId;

    StalactiteVariant(String serializedName, int rgbColor, int argbColor, Identifier outputFluidId) {
        this.serializedName = serializedName;
        this.rgbColor = rgbColor;
        this.argbColor = argbColor;
        this.outputFluidId = outputFluidId;
    }

    @Override
    public String getSerializedName() {
        return this.serializedName;
    }

    public int rgbColor() {
        return this.rgbColor;
    }

    public int argbColor() {
        return this.argbColor;
    }

    public Identifier outputFluidId() {
        return this.outputFluidId;
    }
}
