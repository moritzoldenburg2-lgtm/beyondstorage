package de.mts.beyondstorage.core.resource;

import de.mts.beyondstorage.core.CoreConstants;

/**
 * Primitive {@code byte} identifiers for resource kinds (extensible across unsigned {@code 1..255}).
 *
 * <p>Value {@code 0} is reserved for empty/unassigned keys.
 */
public final class ResourceKind {
    public static final byte ITEM = 1;
    public static final byte FLUID = 2;
    public static final byte CHEMICAL = 3;
    public static final byte CUSTOM_START = 16;

    private ResourceKind() {
    }

    public static boolean isValid(byte kind) {
        return kind != 0;
    }

    public static int toUnsignedInt(byte kind) {
        return Byte.toUnsignedInt(kind);
    }

    /**
     * Converts a resource quantity into bandwidth units, saturating at {@link Long#MAX_VALUE}.
     */
    public static long bandwidthUnitsFor(byte kind, long amount) {
        if (amount <= 0L) {
            return 0L;
        }
        if (kind == ITEM) {
            return (amount > Long.MAX_VALUE / CoreConstants.ITEM_BANDWIDTH_UNITS)
                    ? Long.MAX_VALUE
                    : amount * CoreConstants.ITEM_BANDWIDTH_UNITS;
        }
        return amount;
    }
}
