package de.mts.beyondstorage.core.crafting;

/**
 * Primitive {@code byte} execution modes for compiled crafting graph nodes.
 */
public final class NodeExecutionKind {
    public static final byte VIRTUAL_SYSTEMIC = 1;
    public static final byte VIRTUAL_EMULATED = 2;
    public static final byte EXTERNAL_GATE = 3;

    private NodeExecutionKind() {
    }
}
