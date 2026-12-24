package de.mts.beyondstorage.core.rack;

/**
 * Primitive {@code byte} identifiers for server frontplate variants.
 */
public final class ServerFrontVariant {
    public static final byte NONE = 0;
    public static final byte STORAGE = 1;
    public static final byte COMPUTE = 2;
    public static final byte GPU = 3;
    public static final byte SXM = 4;
    public static final byte BLADE = 5;

    private ServerFrontVariant() {
    }

    public static boolean isValid(byte variant) {
        return variant >= NONE && variant <= BLADE;
    }
}
