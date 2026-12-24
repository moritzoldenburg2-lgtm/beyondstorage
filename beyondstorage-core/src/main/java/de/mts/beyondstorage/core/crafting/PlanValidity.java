package de.mts.beyondstorage.core.crafting;

/**
 * Primitive {@code byte} validity codes for compiled and pinned crafting plans.
 */
public final class PlanValidity {
    public static final byte VALID = 0;
    public static final byte STALE_RECIPE_CHANGED = 1;
    public static final byte STALE_KERNEL_CHANGED = 2;

    private PlanValidity() {
    }
}
