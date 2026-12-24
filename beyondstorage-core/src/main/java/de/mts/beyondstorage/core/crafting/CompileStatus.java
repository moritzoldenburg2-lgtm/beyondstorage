package de.mts.beyondstorage.core.crafting;

/**
 * Primitive {@code byte} status codes returned by {@link CraftingGraphCompiler}.
 */
public final class CompileStatus {
    public static final byte OK = 0;
    public static final byte UNKNOWN_TARGET = 1;
    public static final byte CYCLE_DETECTED = 2;
    public static final byte POSITIVE_DUPE_CYCLE = 3;
    public static final byte EXCEEDS_GPU_NODE_LIMIT = 4;
    public static final byte NO_GPU_AVAILABLE = 5;
    public static final byte MISSING_RAW_MATERIALS = 6;
    public static final byte INSUFFICIENT_RAM = 7;
    public static final byte NO_EXTERNAL_GATE = 8;
    public static final byte INVALID_AMOUNT = 9;

    private CompileStatus() {
    }
}
