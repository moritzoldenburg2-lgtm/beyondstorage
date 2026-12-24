package de.mts.beyondstorage.core.resource;

/**
 * Bit-packed 64-bit resource identifier: upper 8 bits hold unsigned {@code kind} ({@code 1..255}),
 * lower 56 bits hold {@code localId} ({@code 1..MAX_LOCAL_ID}).
 *
 * <p>{@link #EMPTY} ({@code 0L}) is reserved for empty open-addressing hash-table slots.
 */
public final class ResourceKey {
    public static final long EMPTY = 0L;
    public static final int LOCAL_ID_BITS = 56;
    public static final long LOCAL_ID_MASK = (1L << LOCAL_ID_BITS) - 1L;
    public static final long MAX_LOCAL_ID = LOCAL_ID_MASK;

    private ResourceKey() {
    }

    public static long pack(byte kind, long localId) {
        if (kind == 0) {
            throw new IllegalArgumentException("Resource kind must not be 0");
        }
        if (localId <= 0L || localId > MAX_LOCAL_ID) {
            throw new IllegalArgumentException("localId out of 56-bit range: " + localId);
        }
        return ((kind & 0xFFL) << LOCAL_ID_BITS) | localId;
    }

    public static byte kindOf(long key) {
        return (byte) (key >>> LOCAL_ID_BITS);
    }

    public static long localIdOf(long key) {
        return key & LOCAL_ID_MASK;
    }

    public static boolean isEmpty(long key) {
        return key == EMPTY;
    }

    public static boolean isValid(long key) {
        return key != EMPTY && kindOf(key) != 0 && localIdOf(key) != 0L;
    }
}
