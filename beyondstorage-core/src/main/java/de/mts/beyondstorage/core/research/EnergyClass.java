package de.mts.beyondstorage.core.research;

/**
 * Primitive {@code byte} identifiers for emulation kernel energy classes.
 */
public final class EnergyClass {
    public static final byte CLASS_A_MATERIAL_FE = 1;
    public static final byte CLASS_B_CATALYST_FLUID = 2;
    public static final byte CLASS_C_EXOTIC = 3;

    private EnergyClass() {
    }

    public static boolean isValid(byte energyClass) {
        return energyClass >= CLASS_A_MATERIAL_FE && energyClass <= CLASS_C_EXOTIC;
    }
}
