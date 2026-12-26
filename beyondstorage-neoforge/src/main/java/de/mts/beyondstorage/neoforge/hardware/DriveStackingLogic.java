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
     * Returns {@code true} for the 30 storage drive item paths:
     * {@code hdd_item/fluid_t1..t6}, {@code sata_ssd_item/fluid_t1..t3},
     * {@code sas_ssd_item/fluid_t1..t3}, and {@code nvme_item/fluid_t1..t3}.
     */
    public static boolean isDrivePath(@Nullable String path) {
        if (path == null || path.isEmpty()) {
            return false;
        }
        return matchesTieredDrive(path, "hdd_item_t", 6)
                || matchesTieredDrive(path, "hdd_fluid_t", 6)
                || matchesTieredDrive(path, "sata_ssd_item_t", 3)
                || matchesTieredDrive(path, "sata_ssd_fluid_t", 3)
                || matchesTieredDrive(path, "sas_ssd_item_t", 3)
                || matchesTieredDrive(path, "sas_ssd_fluid_t", 3)
                || matchesTieredDrive(path, "nvme_item_t", 3)
                || matchesTieredDrive(path, "nvme_fluid_t", 3);
    }

    private static boolean matchesTieredDrive(String path, String prefix, int maxTier) {
        if (!path.startsWith(prefix) || path.length() != prefix.length() + 1) {
            return false;
        }
        char tier = path.charAt(prefix.length());
        return tier >= '1' && tier <= (char) ('0' + maxTier);
    }
}
