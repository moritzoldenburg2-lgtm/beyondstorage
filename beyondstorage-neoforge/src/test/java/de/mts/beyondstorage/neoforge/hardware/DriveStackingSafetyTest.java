package de.mts.beyondstorage.neoforge.hardware;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless regression tests verifying Phase 2.4D drive stacking rules:
 * empty drives stack to {@code 64}, bound drives (with {@code drive_partition > 0})
 * are locked to {@code 1}, and every {@code ServerBenchMenu} drive bay slot forces {@code 1}.
 */
class DriveStackingSafetyTest {
    private static final List<String> ALL_DRIVE_PATHS = List.of(
            "item_drive_t1", "item_drive_t2", "item_drive_t3",
            "item_drive_t4", "item_drive_t5", "item_drive_t6",
            "fluid_drive_t1", "fluid_drive_t2", "fluid_drive_t3",
            "fluid_drive_t4", "fluid_drive_t5", "fluid_drive_t6"
    );

    @Test
    void unboundAndBoundDriveStackSizes() {
        assertEquals(64, DriveStackingLogic.UNBOUND_DRIVE_MAX_STACK);
        assertEquals(1, DriveStackingLogic.BOUND_DRIVE_MAX_STACK);

        assertEquals(64, DriveStackingLogic.maxStackSizeForPartitionId(0L));
        assertEquals(64, DriveStackingLogic.maxStackSizeForPartitionId(-5L));
        assertEquals(1, DriveStackingLogic.maxStackSizeForPartitionId(1L));
        assertEquals(1, DriveStackingLogic.maxStackSizeForPartitionId(42_000L));
    }

    @Test
    void allSixtyServerBenchDriveBaySlotsForceStackSizeOne() {
        assertEquals(1, DriveStackingLogic.benchSlotMaxStackSize(0, 64));
        assertEquals(1, DriveStackingLogic.benchSlotMaxStackSize(1, 64));
        assertEquals(1, DriveStackingLogic.benchSlotMaxStackSize(98, 64));
        for (int slot = 38; slot <= 97; slot++) {
            assertEquals(1, DriveStackingLogic.benchSlotMaxStackSize(slot, 64),
                    "Drive bay slot " + slot + " must clamp max stack size to 1");
        }
    }

    @Test
    void recognizesAllTwelveDrivePaths() {
        for (String path : ALL_DRIVE_PATHS) {
            assertTrue(DriveStackingLogic.isDrivePath(path), "Expected drive path: " + path);
        }
        assertFalse(DriveStackingLogic.isDrivePath("server_1u"));
        assertFalse(DriveStackingLogic.isDrivePath("chassis_1u"));
        assertFalse(DriveStackingLogic.isDrivePath("bezel_proline"));
        assertFalse(DriveStackingLogic.isDrivePath(null));
    }
}
