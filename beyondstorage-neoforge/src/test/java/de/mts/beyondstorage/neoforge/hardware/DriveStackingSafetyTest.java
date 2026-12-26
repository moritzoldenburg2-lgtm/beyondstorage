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
            "hdd_item_t1", "hdd_item_t2", "hdd_item_t3",
            "hdd_item_t4", "hdd_item_t5", "hdd_item_t6",
            "hdd_fluid_t1", "hdd_fluid_t2", "hdd_fluid_t3",
            "hdd_fluid_t4", "hdd_fluid_t5", "hdd_fluid_t6",
            "sata_ssd_item_t1", "sata_ssd_item_t2", "sata_ssd_item_t3",
            "sata_ssd_fluid_t1", "sata_ssd_fluid_t2", "sata_ssd_fluid_t3",
            "sas_ssd_item_t1", "sas_ssd_item_t2", "sas_ssd_item_t3",
            "sas_ssd_fluid_t1", "sas_ssd_fluid_t2", "sas_ssd_fluid_t3",
            "nvme_item_t1", "nvme_item_t2", "nvme_item_t3",
            "nvme_fluid_t1", "nvme_fluid_t2", "nvme_fluid_t3"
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
        for (int slot = 99; slot <= 102; slot++) {
            assertEquals(1, DriveStackingLogic.benchSlotMaxStackSize(slot, 64),
                    "Front module slot " + slot + " must clamp max stack size to 1");
        }
    }

    @Test
    void recognizesAllThirtyDrivePaths() {
        assertEquals(30, ALL_DRIVE_PATHS.size());
        for (String path : ALL_DRIVE_PATHS) {
            assertTrue(DriveStackingLogic.isDrivePath(path), "Expected drive path: " + path);
        }
        assertFalse(DriveStackingLogic.isDrivePath("item_drive_t1"));
        assertFalse(DriveStackingLogic.isDrivePath("fluid_drive_t1"));
        assertFalse(DriveStackingLogic.isDrivePath("hdd_item_t7"));
        assertFalse(DriveStackingLogic.isDrivePath("sata_ssd_item_t4"));
        assertFalse(DriveStackingLogic.isDrivePath("server_1u"));
        assertFalse(DriveStackingLogic.isDrivePath("chassis_1u"));
        assertFalse(DriveStackingLogic.isDrivePath("bezel_proline"));
        assertFalse(DriveStackingLogic.isDrivePath(null));
    }
}
