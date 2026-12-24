package de.mts.beyondstorage.core.concurrency;

/**
 * Primitive {@code byte} opcodes for commands and events exchanged via {@link BridgeCommandRingBuffer}.
 */
public final class BridgeOpCode {
    // Main -> Worker
    public static final byte STORAGE_INSERT = 1;
    public static final byte STORAGE_EXTRACT = 2;
    public static final byte START_CRAFT = 3;
    public static final byte CANCEL_CRAFT = 4;
    public static final byte EXTERNAL_NODE_RESULT = 5;
    public static final byte EXTERNAL_GATE_CHUNK_STATE = 6;
    public static final byte START_HARDWARE_RESEARCH = 7;
    public static final byte START_RECIPE_RESEARCH = 8;
    public static final byte KERNEL_TOGGLE_LOAD = 9;
    public static final byte SET_POWER_INPUT = 10;

    // Worker -> Main
    public static final byte DISPATCH_EXTERNAL_NODE = 64;
    public static final byte JOB_STATE_CHANGED = 65;
    public static final byte RESEARCH_STATE_CHANGED = 66;
    public static final byte NETWORK_SNAPSHOT_DIRTY = 67;

    private BridgeOpCode() {
    }
}
