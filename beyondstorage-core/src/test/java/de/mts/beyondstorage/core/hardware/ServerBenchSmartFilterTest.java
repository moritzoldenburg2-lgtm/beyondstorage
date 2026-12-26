package de.mts.beyondstorage.core.hardware;

import de.mts.beyondstorage.core.hardware.ServerBenchComponentFilter.BenchFilterContext;
import de.mts.beyondstorage.core.hardware.ServerBenchComponentFilter.ComponentCandidate;
import de.mts.beyondstorage.core.hardware.ServerBenchComponentFilter.DrawerCategory;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerBenchSmartFilterTest {

    private static List<ComponentCandidate> sampleCatalog() {
        return List.of(
                // Non-hardware items (MUST NEVER pass even when SMART: OFF)
                ComponentCandidate.nonHardware("minecraft:feather"),
                ComponentCandidate.nonHardware("minecraft:wooden_sword"),
                ComponentCandidate.nonHardware("beyondstorage:raw_silicon"),
                // Chassis
                ComponentCandidate.chassis("beyondstorage:chassis_1u", 1),
                ComponentCandidate.chassis("beyondstorage:chassis_2u", 2),
                ComponentCandidate.chassis("beyondstorage:chassis_4u_storage_cluster", 4),
                // Motherboards
                ComponentCandidate.board("beyondstorage:board_e2_std", 1, 4, "", false, Set.of("exon_g2"), Set.of("ddr2")),
                ComponentCandidate.board("beyondstorage:board_e4_ent", 2, 4, "", false, Set.of("exon_g4"), Set.of("ddr4")),
                ComponentCandidate.board("beyondstorage:board_sxm5_octa", 4, 4, "sxm", true, Set.of("exon_g5"), Set.of("ddr5")),
                // CPUs
                ComponentCandidate.cpu("beyondstorage:cpu_exon_g2_8c", "exon_g2"),
                ComponentCandidate.cpu("beyondstorage:cpu_amdyne_sp3_32c", "amdyne_sp3"),
                ComponentCandidate.cpu("beyondstorage:cpu_exon_g5_64c", "exon_g5"),
                // RAM
                ComponentCandidate.ram("beyondstorage:ram_ddr2_4g", "ddr2"),
                ComponentCandidate.ram("beyondstorage:ram_ddr3_8g", "ddr3"),
                ComponentCandidate.ram("beyondstorage:ram_ddr4_32g", "ddr4"),
                ComponentCandidate.ram("beyondstorage:ram_ddr5_64g", "ddr5"),
                // PCIe cards & GPUs
                ComponentCandidate.pcieCard("beyondstorage:card_hba_sata_8", 1, PcieCardHeight.LOW_PROFILE, PcieSlotWidth.SINGLE_SLOT, 8, false),
                ComponentCandidate.pcieCard("beyondstorage:card_sas_expander_24", 1, PcieCardHeight.LOW_PROFILE, PcieSlotWidth.SINGLE_SLOT, 0, true),
                ComponentCandidate.pcieCard("beyondstorage:gpu_vidia_rtx_dual", 2, PcieCardHeight.FULL_HEIGHT, PcieSlotWidth.DOUBLE_SLOT, 16, false),
                ComponentCandidate.pcieCard("beyondstorage:card_heavy_nic_x32", 1, PcieCardHeight.LOW_PROFILE, PcieSlotWidth.SINGLE_SLOT, 32, false),
                ComponentCandidate.riser("beyondstorage:riser_2u_fh", 2),
                // Drives & Front
                ComponentCandidate.drive("beyondstorage:drive_hdd_t1", "lff", "sata"),
                ComponentCandidate.drive("beyondstorage:drive_nvme_t1", "nvme", "nvme"),
                ComponentCandidate.frontModule("beyondstorage:front_8sff"),
                ComponentCandidate.bezel("beyondstorage:bezel_ibm_power")
        );
    }

    private static List<String> filterIds(BenchFilterContext ctx) {
        return ServerBenchComponentFilter.filter(sampleCatalog(), ctx).stream()
                .map(ComponentCandidate::itemId)
                .toList();
    }

    @Test
    void stage0OffersChassisAndStrictlyExcludesNonHardware() {
        BenchFilterContext ctx = BenchFilterContext.stage0Empty(true, DrawerCategory.ALL, "");
        List<String> ids = filterIds(ctx);

        assertTrue(ids.contains("beyondstorage:chassis_1u"));
        assertTrue(ids.contains("beyondstorage:chassis_2u"));
        assertTrue(ids.contains("beyondstorage:chassis_4u_storage_cluster"));
        assertFalse(ids.contains("minecraft:feather"));
        assertFalse(ids.contains("minecraft:wooden_sword"));
        assertFalse(ids.contains("beyondstorage:raw_silicon"));
        assertFalse(ids.contains("beyondstorage:board_e2_std"));
        assertFalse(ids.contains("beyondstorage:ram_ddr2_4g"));
        assertEquals("FILTER: BASE CHASSIS", ServerBenchComponentFilter.formatContextBanner(ctx));
    }

    @Test
    void stage1Chassis1uAllowsOnly1uBoardsAndLowProfileSingleSlotCards() {
        List<PcieSlotSpec> oneUSlots = List.of(
                new PcieSlotSpec(0, PcieCardHeight.LOW_PROFILE, PcieSlotWidth.SINGLE_SLOT, 16),
                new PcieSlotSpec(1, PcieCardHeight.LOW_PROFILE, PcieSlotWidth.SINGLE_SLOT, 16)
        );
        BenchFilterContext ctx = BenchFilterContext.stage1Chassis(
                true, DrawerCategory.ALL, "",
                1, "", false, Set.of(), oneUSlots,
                8, true, true, false
        );
        List<String> ids = filterIds(ctx);

        assertTrue(ids.contains("beyondstorage:board_e2_std"));
        assertTrue(ids.contains("beyondstorage:card_hba_sata_8"));
        assertFalse(ids.contains("beyondstorage:board_e4_ent"));
        assertFalse(ids.contains("beyondstorage:board_sxm5_octa"));
        assertFalse(ids.contains("beyondstorage:gpu_vidia_rtx_dual"));
        assertFalse(ids.contains("beyondstorage:riser_2u_fh"));
        assertFalse(ids.contains("minecraft:feather"));
        assertFalse(ids.contains("minecraft:wooden_sword"));
        assertEquals("FILTER: 1U CHASSIS", ServerBenchComponentFilter.formatContextBanner(ctx));
    }

    @Test
    void stage2Chassis1uWithBoardE2StdNarrowsToSocketDdrLanesAndController() {
        List<PcieSlotSpec> oneUSlots = List.of(
                new PcieSlotSpec(0, PcieCardHeight.LOW_PROFILE, PcieSlotWidth.SINGLE_SLOT, 16),
                new PcieSlotSpec(1, PcieCardHeight.LOW_PROFILE, PcieSlotWidth.SINGLE_SLOT, 16)
        );
        BenchFilterContext ctxWithoutHba = BenchFilterContext.stage2ChassisAndBoard(
                true, DrawerCategory.ALL, "",
                1, "", false, Set.of(), false,
                Set.of("exon_g2"), "", Set.of("ddr2"),
                oneUSlots, false, 24, false, 8,
                true, false, false, false, false, false
        );
        List<String> idsNoHba = filterIds(ctxWithoutHba);

        // Exact socket & DDR matches only
        assertTrue(idsNoHba.contains("beyondstorage:cpu_exon_g2_8c"));
        assertFalse(idsNoHba.contains("beyondstorage:cpu_amdyne_sp3_32c"));
        assertFalse(idsNoHba.contains("beyondstorage:cpu_exon_g5_64c"));
        assertTrue(idsNoHba.contains("beyondstorage:ram_ddr2_4g"));
        assertFalse(idsNoHba.contains("beyondstorage:ram_ddr3_8g"));
        assertFalse(idsNoHba.contains("beyondstorage:ram_ddr4_32g"));
        assertFalse(idsNoHba.contains("beyondstorage:ram_ddr5_64g"));

        // PCIe lane budget and SAS expander controller guard
        assertTrue(idsNoHba.contains("beyondstorage:card_hba_sata_8"));
        assertFalse(idsNoHba.contains("beyondstorage:card_heavy_nic_x32"));
        assertFalse(idsNoHba.contains("beyondstorage:card_sas_expander_24"));
        assertFalse(idsNoHba.contains("beyondstorage:gpu_vidia_rtx_dual"));

        // Drive bay filter
        assertTrue(idsNoHba.contains("beyondstorage:drive_hdd_t1"));
        assertFalse(idsNoHba.contains("beyondstorage:drive_nvme_t1"));

        assertEquals("FILTER: 1U | exon_g2 | DDR2", ServerBenchComponentFilter.formatContextBanner(ctxWithoutHba));

        // With storage controller present, 0-lane SAS expander passes!
        BenchFilterContext ctxWithHba = BenchFilterContext.stage2ChassisAndBoard(
                true, DrawerCategory.ALL, "",
                1, "", false, Set.of(), false,
                Set.of("exon_g2"), "", Set.of("ddr2"),
                oneUSlots, false, 8, true, 8,
                true, false, false, false, false, false
        );
        List<String> idsWithHba = filterIds(ctxWithHba);
        assertTrue(idsWithHba.contains("beyondstorage:card_sas_expander_24"));
    }

    @Test
    void smartFilterOffShowsAllHardwareButStillExcludesNonHardware() {
        List<PcieSlotSpec> oneUSlots = List.of(
                new PcieSlotSpec(0, PcieCardHeight.LOW_PROFILE, PcieSlotWidth.SINGLE_SLOT, 16)
        );
        BenchFilterContext ctx = BenchFilterContext.stage2ChassisAndBoard(
                false, DrawerCategory.ALL, "",
                1, "", false, Set.of(), false,
                Set.of("exon_g2"), "", Set.of("ddr2"),
                oneUSlots, false, 0, false, 0,
                false, false, false, false, false, false
        );
        List<String> ids = filterIds(ctx);

        assertTrue(ids.contains("beyondstorage:chassis_4u_storage_cluster"));
        assertTrue(ids.contains("beyondstorage:board_sxm5_octa"));
        assertTrue(ids.contains("beyondstorage:cpu_exon_g5_64c"));
        assertTrue(ids.contains("beyondstorage:ram_ddr5_64g"));
        assertTrue(ids.contains("beyondstorage:gpu_vidia_rtx_dual"));
        assertFalse(ids.contains("minecraft:feather"));
        assertFalse(ids.contains("minecraft:wooden_sword"));
        assertFalse(ids.contains("beyondstorage:raw_silicon"));
        assertEquals("FILTER: ALL HARDWARE", ServerBenchComponentFilter.formatContextBanner(ctx));
    }
}
