package de.mts.beyondstorage.core.research;

/**
 * Primitive {@code byte} lifecycle states for an emulation kernel.
 */
public final class KernelStatus {
    public static final byte UNRESEARCHED = 0;
    public static final byte LOADED = 1;
    public static final byte UNLOADED = 2;
    public static final byte SUSPENDED = 3;

    private KernelStatus() {
    }
}
