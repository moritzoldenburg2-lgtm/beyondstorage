package de.mts.beyondstorage.neoforge.hardware;

import org.jspecify.annotations.Nullable;

/**
 * Pure, registry-free stacking rules for empty ({@value #UNBOUND_DRIVE_MAX_STACK}) vs
 * partition-bound ({@value #BOUND_DRIVE_MAX_STACK}) storage drives and {@code server_bench}
 * drive-bay slot capacity ({@value #BENCH_DRIVE_BAY_SLOT_MAX_STACK}).
 */
public final class DriveStackingLogic {
    public static final int UNBOUND_DRIVE_MAX_STACK = 64;
    public static final int BOUND_DRIVE_MAX_STACK = 1;
    public static final int BENCH_DRIVE_BAY_SLOT_MAX_STACK = 1;

    private DriveStackingLogic() {
    }

    /**
     * Returns the enforced {@code DataComponents.MAX_STACK_SIZE} for a drive given its
     * {@code beyondstorage:drive_partition} ID.
     */
    public static int maxStackSizeForPartitionId(long partitionId) {
        return partitionId > 0L ? BOUND_DRIVE_MAX_STACK : UNBOUND_DRIVE_MAX_STACK;
    }

    /**
     * Returns the effective max stack size enforced by a {@code server_bench} slot.
     */
    public static int benchSlotMaxStackSize(int benchSlotIndex, int itemMaxStackSize) {
        return BENCH_DRIVE_BAY_SLOT_MAX_STACK;
    }

    /**
     * Returns {@code true} for {@code item_drive_t1..t6} and {@code fluid_drive_t1..t6}.
     */
    public static boolean isDrivePath(@Nullable String path) {
        if (path == null || path.isEmpty()) {
            return false;
        }
        for (int tier = 1; tier <= 6; tier++) {
            if (path.equals("item_drive_t" + tier) || path.equals("fluid_drive_t" + tier)) {
                return true;
            }
        }
        return false;
    }
}
