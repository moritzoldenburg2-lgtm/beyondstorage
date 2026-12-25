package de.mts.beyondstorage.core.rack;

/**
 * Primitive {@code byte} identifiers for rack module types (no enum overhead in hot paths).
 */
public final class RackModuleKind {
    public static final byte SERVER = 1;
    public static final byte SWITCH = 2;
    public static final byte ROUTER = 3;
    public static final byte COOLING = 4;
    public static final byte POWER = 5;
    public static final byte TERMINAL = 6;

    private RackModuleKind() {
    }

    public static boolean isValid(byte kind) {
        return kind >= SERVER && kind <= TERMINAL;
    }
}
