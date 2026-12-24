package de.mts.beyondstorage.neoforge.block;

import de.mts.beyondstorage.core.rack.CoolingMode;
import net.minecraft.util.StringRepresentable;

/**
 * BlockState property mirroring the core {@link CoolingMode} of a coupled {@code cooling_tower}.
 */
public enum CoolingTowerMode implements StringRepresentable {
    OFF("off"),
    AIR("air"),
    FLUID("fluid");

    private final String serializedName;

    CoolingTowerMode(String serializedName) {
        this.serializedName = serializedName;
    }

    @Override
    public String getSerializedName() {
        return this.serializedName;
    }

    public static CoolingTowerMode fromCoreMode(byte coreMode) {
        return switch (coreMode) {
            case CoolingMode.FLUID -> FLUID;
            case CoolingMode.AIR -> AIR;
            default -> OFF;
        };
    }

    public byte toCoreMode() {
        return switch (this) {
            case FLUID -> CoolingMode.FLUID;
            case AIR -> CoolingMode.AIR;
            case OFF -> CoolingMode.OFF;
        };
    }
}
