package de.mts.beyondstorage.core.crafting;

/**
 * Primitive {@code byte} lifecycle states for a {@link CraftingJobSlot}.
 */
public final class JobStatus {
    public static final byte IDLE = 0;
    public static final byte RUNNING = 1;
    public static final byte CHUNK_PAUSED = 2;
    public static final byte POWER_PAUSED = 3;
    public static final byte COMPLETED = 4;
    public static final byte CANCELLED = 5;

    private JobStatus() {
    }
}
