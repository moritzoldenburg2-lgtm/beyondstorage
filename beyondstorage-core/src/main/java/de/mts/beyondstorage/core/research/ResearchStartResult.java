package de.mts.beyondstorage.core.research;

/**
 * Primitive {@code byte} result codes for starting GPU research jobs and kernel auto-load.
 */
public final class ResearchStartResult {
    public static final byte OK = 0;
    public static final byte UNKNOWN_KERNEL = 1;
    public static final byte BLOCKED_NOT_VIRTUALIZABLE = 2;
    public static final byte BLOCKED_EXOTIC_NO_ADAPTER = 3;
    public static final byte ALREADY_RESEARCHED = 4;
    public static final byte KERNEL_NOT_UNLOCKED = 5;
    public static final byte KERNEL_SUSPENDED = 6;
    public static final byte RECIPE_ALREADY_UNLOCKED = 7;
    public static final byte JOB_ALREADY_ACTIVE = 8;
    public static final byte NO_GPU_AVAILABLE = 9;
    public static final byte INSUFFICIENT_RAM_FOR_AUTOLOAD = 10;

    private ResearchStartResult() {
    }
}
