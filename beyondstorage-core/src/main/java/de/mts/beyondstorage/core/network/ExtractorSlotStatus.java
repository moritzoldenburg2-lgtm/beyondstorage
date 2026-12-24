package de.mts.beyondstorage.core.network;

/**
 * Primitive {@code byte} status codes for each slot of an {@link ExtractorNode}.
 */
public final class ExtractorSlotStatus {
    public static final byte EMPTY = 0;
    public static final byte OK = 1;
    public static final byte MISSING_INPUT = 2;
    public static final byte STORAGE_FULL = 3;
    public static final byte BANDWIDTH_SCALED = 4;
    public static final byte UNPOWERED = 5;

    private ExtractorSlotStatus() {
    }
}
