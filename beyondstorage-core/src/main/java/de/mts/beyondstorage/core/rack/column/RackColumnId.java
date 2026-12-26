package de.mts.beyondstorage.core.rack.column;

/**
 * Identifier for a vertical rack column anchored at its lowest block position,
 * stored as a pure-Java 64-bit packed integer coordinate (26-bit X, 26-bit Z, 12-bit Y).
 */
public record RackColumnId(long basePosLong) {
    private static final int PACKED_X_BITS = 26;
    private static final int PACKED_Z_BITS = 26;
    private static final int PACKED_Y_BITS = 12;

    private static final long PACKED_X_MASK = (1L << PACKED_X_BITS) - 1L;
    private static final long PACKED_Z_MASK = (1L << PACKED_Z_BITS) - 1L;
    private static final long PACKED_Y_MASK = (1L << PACKED_Y_BITS) - 1L;

    private static final int Z_OFFSET = PACKED_Y_BITS;
    private static final int X_OFFSET = PACKED_Y_BITS + PACKED_Z_BITS;

    public static final int MIN_XZ = -(1 << (PACKED_X_BITS - 1));
    public static final int MAX_XZ = (1 << (PACKED_X_BITS - 1)) - 1;
    public static final int MIN_Y = -(1 << (PACKED_Y_BITS - 1));
    public static final int MAX_Y = (1 << (PACKED_Y_BITS - 1)) - 1;

    public static RackColumnId of(int x, int y, int z) {
        return new RackColumnId(packBlockPos(x, y, z));
    }

    public static long packBlockPos(int x, int y, int z) {
        if (x < MIN_XZ || x > MAX_XZ) {
            throw new IllegalArgumentException("x out of 26-bit signed range: " + x);
        }
        if (z < MIN_XZ || z > MAX_XZ) {
            throw new IllegalArgumentException("z out of 26-bit signed range: " + z);
        }
        if (y < MIN_Y || y > MAX_Y) {
            throw new IllegalArgumentException("y out of 12-bit signed range: " + y);
        }
        return ((x & PACKED_X_MASK) << X_OFFSET)
                | ((z & PACKED_Z_MASK) << Z_OFFSET)
                | (y & PACKED_Y_MASK);
    }

    public static int unpackX(long packed) {
        return (int) (packed >> X_OFFSET);
    }

    public static int unpackZ(long packed) {
        return (int) ((packed << PACKED_X_BITS) >> (PACKED_X_BITS + Z_OFFSET));
    }

    public static int unpackY(long packed) {
        return (int) ((packed << (PACKED_X_BITS + PACKED_Z_BITS)) >> (PACKED_X_BITS + PACKED_Z_BITS));
    }

    public int x() {
        return unpackX(basePosLong);
    }

    public int y() {
        return unpackY(basePosLong);
    }

    public int z() {
        return unpackZ(basePosLong);
    }
}
