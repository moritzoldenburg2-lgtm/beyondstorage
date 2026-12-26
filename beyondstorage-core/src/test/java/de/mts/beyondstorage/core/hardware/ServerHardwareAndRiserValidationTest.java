package de.mts.beyondstorage.core.hardware;

import de.mts.beyondstorage.core.hardware.ServerBuildValidationResult.BuildErrorCode;
import de.mts.beyondstorage.core.hardware.ServerBuildValidator.ChassisInput;
import de.mts.beyondstorage.core.hardware.ServerBuildValidator.CpuInput;
import de.mts.beyondstorage.core.hardware.ServerBuildValidator.MainboardInput;
import de.mts.beyondstorage.core.hardware.ServerBuildValidator.PcieCardInput;
import de.mts.beyondstorage.core.hardware.ServerBuildValidator.RamInput;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerHardwareAndRiserValidationTest {

    private static final ChassisInput CHASSIS_1U = new ChassisInput(
            "chassis_1u_std", 1, RiserCageSpec.findCanonical("riser_1u_butterfly_2lp").slots(), false);
    private static final ChassisInput CHASSIS_2U = new ChassisInput(
            "chassis_2u_std", 2, RiserCageSpec.findCanonical("riser_2u_balanced").slots(), false);
    private static final ChassisInput CHASSIS_4U_STD = new ChassisInput(
            "chassis_4u_std", 4, RiserCageSpec.findCanonical("riser_4u_quad_gpu").slots(), false);
    private static final ChassisInput CHASSIS_4U_SXM = new ChassisInput(
            "chassis_4u_sxm",
            4,
            List.of(
                    new PcieSlotSpec(0, PcieCardHeight.SXM_MEZZANINE, PcieSlotWidth.DOUBLE_SLOT, 16),
                    new PcieSlotSpec(1, PcieCardHeight.SXM_MEZZANINE, PcieSlotWidth.DOUBLE_SLOT, 16),
                    new PcieSlotSpec(2, PcieCardHeight.FULL_HEIGHT, PcieSlotWidth.SINGLE_SLOT, 16)
            ),
            true
    );
    private static final ChassisInput CHASSIS_4U_TOPLOADER_60 = new ChassisInput(
            "chassis_4u_toploader_60", 4, RiserCageSpec.findCanonical("riser_4u_max_io").slots(), false);

    private static final MainboardInput BOARD_1U_DUAL_T5 = new MainboardInput(
            "board_1u_dual_t5",
            1,
            2,
            Set.of("lga_4710"),
            Set.of("ddr5"),
            16,
            64,
            0,
            false
    );

    private static final MainboardInput BOARD_2U_DUAL = new MainboardInput(
            "board_2u_dual",
            2,
            2,
            Set.of("sp5"),
            Set.of("ddr5"),
            24,
            128,
            4,
            false
    );

    private static final MainboardInput BOARD_4U_STORAGE = new MainboardInput(
            "board_4u_storage",
            2,
            4,
            2,
            Set.of("sp5"),
            Set.of("ddr5"),
            16,
            128,
            0,
            false
    );

    private static final CpuInput CPU_INTRIX_T5 = new CpuInput("cpu_intrix_t5", "lga_4710", 64, 3200, 64, 240);
    private static final CpuInput CPU_AMDYNE_A = new CpuInput("cpu_amdyne_9554", "sp5", 64, 3100, 64, 220);
    private static final CpuInput CPU_AMDYNE_B = new CpuInput("cpu_amdyne_9654", "sp5", 96, 2400, 64, 260);

    private static final RamInput RAM_DDR5_64G = new RamInput("ddr5", 65_536L);
    private static final RamInput RAM_DDR4_64G = new RamInput("ddr4", 65_536L);

    private static final PcieCardInput NIC_DUAL_100G_LP = new PcieCardInput(
            "nic_dual_100g_lp", PcieCardCategory.NIC_NETWORK,
            PcieCardHeight.LOW_PROFILE, PcieSlotWidth.SINGLE_SLOT, 16, 0, 2, 100_000L);
    private static final PcieCardInput GPU_LP_SINGLE = new PcieCardInput(
            "gpu_l4_lp", PcieCardCategory.GPU_COMPUTE,
            PcieCardHeight.LOW_PROFILE, PcieSlotWidth.SINGLE_SLOT, 16, 0, 0, 0L);
    private static final PcieCardInput GPU_FH_DUAL = new PcieCardInput(
            "gpu_h200_fh_dual", PcieCardCategory.GPU_COMPUTE,
            PcieCardHeight.FULL_HEIGHT, PcieSlotWidth.DOUBLE_SLOT, 16, 0, 0, 0L);
    private static final PcieCardInput NIC_DUAL_25G_LP_X8 = new PcieCardInput(
            "nic_dual_25g_lp", PcieCardCategory.NIC_NETWORK,
            PcieCardHeight.LOW_PROFILE, PcieSlotWidth.SINGLE_SLOT, 8, 0, 2, 25_000L);
    private static final PcieCardInput NIC_DUAL_100G_FH = new PcieCardInput(
            "nic_dual_100g_fh", PcieCardCategory.NIC_NETWORK,
            PcieCardHeight.FULL_HEIGHT, PcieSlotWidth.SINGLE_SLOT, 16, 0, 2, 100_000L);
    private static final PcieCardInput HBA_TRIMODE_16I_FH = new PcieCardInput(
            "hba_trimode_16i_fh", PcieCardCategory.STORAGE_HBA,
            PcieCardHeight.FULL_HEIGHT, PcieSlotWidth.SINGLE_SLOT, 16, 16, 0, 0L);
    private static final PcieCardInput SAS_EXPANDER_48P_FH = new PcieCardInput(
            "sas_expander_48p_fh", PcieCardCategory.SAS_EXPANDER,
            PcieCardHeight.FULL_HEIGHT, PcieSlotWidth.SINGLE_SLOT, 0, 48, 0, 0L);
    private static final PcieCardInput SAS_EXPANDER_DECLARED_LANES = new PcieCardInput(
            "sas_expander_declared_8l", PcieCardCategory.SAS_EXPANDER,
            PcieCardHeight.FULL_HEIGHT, PcieSlotWidth.SINGLE_SLOT, 8, 24, 0, 0L);

    @Test
    void enumFitRulesAndFromIdHelpers() {
        assertTrue(PcieCardHeight.LOW_PROFILE.fitsInto(PcieCardHeight.LOW_PROFILE));
        assertTrue(PcieCardHeight.LOW_PROFILE.fitsInto(PcieCardHeight.FULL_HEIGHT));
        assertFalse(PcieCardHeight.LOW_PROFILE.fitsInto(PcieCardHeight.SXM_MEZZANINE));

        assertFalse(PcieCardHeight.FULL_HEIGHT.fitsInto(PcieCardHeight.LOW_PROFILE));
        assertTrue(PcieCardHeight.FULL_HEIGHT.fitsInto(PcieCardHeight.FULL_HEIGHT));
        assertFalse(PcieCardHeight.FULL_HEIGHT.fitsInto(PcieCardHeight.SXM_MEZZANINE));

        assertFalse(PcieCardHeight.SXM_MEZZANINE.fitsInto(PcieCardHeight.LOW_PROFILE));
        assertFalse(PcieCardHeight.SXM_MEZZANINE.fitsInto(PcieCardHeight.FULL_HEIGHT));
        assertTrue(PcieCardHeight.SXM_MEZZANINE.fitsInto(PcieCardHeight.SXM_MEZZANINE));

        assertEquals(PcieCardHeight.LOW_PROFILE, PcieCardHeight.fromId("low_profile"));
        assertEquals(PcieCardHeight.LOW_PROFILE, PcieCardHeight.fromId("pcie_lp"));
        assertEquals(PcieCardHeight.FULL_HEIGHT, PcieCardHeight.fromId("FULL_HEIGHT"));
        assertEquals(PcieCardHeight.SXM_MEZZANINE, PcieCardHeight.fromId("sxm"));
        assertThrows(IllegalArgumentException.class, () -> PcieCardHeight.fromId("unknown"));

        assertEquals(1, PcieSlotWidth.SINGLE_SLOT.slotsConsumed());
        assertEquals(2, PcieSlotWidth.DOUBLE_SLOT.slotsConsumed());
        assertTrue(PcieSlotWidth.SINGLE_SLOT.fitsInto(PcieSlotWidth.SINGLE_SLOT));
        assertTrue(PcieSlotWidth.SINGLE_SLOT.fitsInto(PcieSlotWidth.DOUBLE_SLOT));
        assertFalse(PcieSlotWidth.DOUBLE_SLOT.fitsInto(PcieSlotWidth.SINGLE_SLOT));
        assertTrue(PcieSlotWidth.DOUBLE_SLOT.fitsInto(PcieSlotWidth.DOUBLE_SLOT));

        assertEquals(PcieSlotWidth.SINGLE_SLOT, PcieSlotWidth.fromId("single_slot"));
        assertEquals(PcieSlotWidth.DOUBLE_SLOT, PcieSlotWidth.fromId("double_slot"));
        assertEquals(PcieSlotWidth.DOUBLE_SLOT, PcieSlotWidth.fromId("dual"));
        assertThrows(IllegalArgumentException.class, () -> PcieSlotWidth.fromId("triple"));
    }

    @Test
    void allTenCanonicalRisersAreRegisteredWithExactGeometry() {
        List<RiserCageSpec> all = RiserCageSpec.canonicalSpecs();
        assertEquals(10, all.size());
        assertNull(RiserCageSpec.findCanonical("riser_does_not_exist"));

        assertRiser("riser_1u_butterfly_2lp", 1, 2, 0, 0, 2, 32);
        assertRiser("riser_1u_butterfly_3lp", 1, 3, 0, 0, 3, 40);
        assertRiser("riser_2u_dual_gpu", 2, 4, 2, 0, 2, 48);
        assertRiser("riser_2u_quad_io", 2, 6, 0, 4, 2, 80);
        assertRiser("riser_2u_balanced", 2, 5, 1, 3, 1, 48);
        assertRiser("riser_2u_storage_nvme", 2, 5, 0, 4, 1, 72);
        assertRiser("riser_2u_octa_lp", 2, 6, 0, 0, 6, 48);
        assertRiser("riser_4u_quad_gpu", 4, 6, 4, 2, 0, 80);
        assertRiser("riser_4u_octa_gpu", 4, 8, 8, 0, 0, 128);
        assertRiser("riser_4u_max_io", 4, 7, 0, 7, 0, 112);
    }

    @Test
    void oneUDualSocketWithTwoLpCardsIsValidAndAppliesThermalSurcharge() {
        ServerBuildValidationResult result = ServerBuildValidator.validate(
                CHASSIS_1U,
                BOARD_1U_DUAL_T5,
                RiserCageSpec.findCanonical("riser_1u_butterfly_2lp"),
                List.of(CPU_INTRIX_T5, CPU_INTRIX_T5),
                List.of(RAM_DDR5_64G, RAM_DDR5_64G, RAM_DDR5_64G, RAM_DDR5_64G),
                List.of(NIC_DUAL_100G_LP, GPU_LP_SINGLE),
                0
        );

        assertTrue(result.valid(), () -> "Expected valid build, got: " + result.errors());
        assertEquals(32, result.usedPcieLanes());
        assertEquals(128, result.availablePcieLanes());
        assertEquals(16, result.availableRamSlots());
        assertTrue(result.thermalDensitySurchargeHu() > 0, "Expected 1U dual-CPU thermal density surcharge > 0");
        assertEquals((480 - ServerBuildValidator.ONE_U_DUAL_CPU_TDP_THRESHOLD_HU)
                / ServerBuildValidator.ONE_U_DUAL_CPU_SURCHARGE_DIVISOR, result.thermalDensitySurchargeHu());
        assertEquals(2, result.totalNicPorts());
        assertEquals(200_000L, result.aggregateNicMbps());
        assertTrue(result.mlagCapable());
    }

    @Test
    void fullHeightDualSlotGpuInOneUChassisIsRejectedForGeometry() {
        ServerBuildValidationResult result = ServerBuildValidator.validate(
                CHASSIS_1U,
                BOARD_1U_DUAL_T5,
                RiserCageSpec.findCanonical("riser_1u_butterfly_2lp"),
                List.of(CPU_INTRIX_T5, CPU_INTRIX_T5),
                List.of(RAM_DDR5_64G),
                List.of(GPU_FH_DUAL),
                0
        );

        assertFalse(result.valid());
        assertTrue(result.hasError(BuildErrorCode.HEIGHT_OR_WIDTH_EXCEEDED));
        assertFalse(result.hasError(BuildErrorCode.RISER_SLOT_CAPACITY_EXCEEDED));
    }

    @Test
    void twoURiserDualGpuAcceptsTwoDualSlotGpusAndTwoLpNicsAndRejectsThirdGpu() {
        RiserCageSpec dualGpuRiser = RiserCageSpec.findCanonical("riser_2u_dual_gpu");

        ServerBuildValidationResult valid = ServerBuildValidator.validate(
                CHASSIS_2U,
                BOARD_2U_DUAL,
                dualGpuRiser,
                List.of(CPU_AMDYNE_A, CPU_AMDYNE_A),
                List.of(RAM_DDR5_64G, RAM_DDR5_64G),
                List.of(NIC_DUAL_25G_LP_X8, GPU_FH_DUAL, NIC_DUAL_25G_LP_X8, GPU_FH_DUAL),
                4
        );
        assertTrue(valid.valid(), () -> "Expected valid build, got: " + valid.errors());
        assertEquals(48, valid.usedPcieLanes());
        assertEquals(0, valid.thermalDensitySurchargeHu());
        assertEquals(4, valid.totalNicPorts());
        assertEquals(100_000L, valid.aggregateNicMbps());
        assertTrue(valid.mlagCapable());

        ServerBuildValidationResult thirdGpu = ServerBuildValidator.validate(
                CHASSIS_2U,
                BOARD_2U_DUAL,
                dualGpuRiser,
                List.of(CPU_AMDYNE_A, CPU_AMDYNE_A),
                List.of(RAM_DDR5_64G),
                List.of(GPU_FH_DUAL, GPU_FH_DUAL, GPU_FH_DUAL),
                0
        );
        assertFalse(thirdGpu.valid());
        assertTrue(thirdGpu.hasError(BuildErrorCode.RISER_SLOT_CAPACITY_EXCEEDED));
        assertFalse(thirdGpu.hasError(BuildErrorCode.HEIGHT_OR_WIDTH_EXCEEDED));
    }

    @Test
    void twoURiserQuadIoValidatesFourNicsHbaPlusExpandersAndRejectsOrphanExpanderAndDualSlotGpu() {
        RiserCageSpec quadIo = RiserCageSpec.findCanonical("riser_2u_quad_io");

        ServerBuildValidationResult fourNics = ServerBuildValidator.validate(
                CHASSIS_2U,
                BOARD_2U_DUAL,
                quadIo,
                List.of(CPU_AMDYNE_A, CPU_AMDYNE_A),
                List.of(RAM_DDR5_64G),
                List.of(NIC_DUAL_100G_FH, NIC_DUAL_100G_FH, NIC_DUAL_100G_FH, NIC_DUAL_100G_FH),
                0
        );
        assertTrue(fourNics.valid(), () -> "Expected valid 4x NIC build, got: " + fourNics.errors());
        assertEquals(64, fourNics.usedPcieLanes());
        assertEquals(8, fourNics.totalNicPorts());
        assertEquals(800_000L, fourNics.aggregateNicMbps());

        ServerBuildValidationResult hbaPlusTwoExpanders = ServerBuildValidator.validate(
                CHASSIS_2U,
                BOARD_2U_DUAL,
                quadIo,
                List.of(CPU_AMDYNE_A, CPU_AMDYNE_A),
                List.of(RAM_DDR5_64G),
                List.of(HBA_TRIMODE_16I_FH, SAS_EXPANDER_48P_FH, SAS_EXPANDER_DECLARED_LANES),
                60
        );
        assertTrue(hbaPlusTwoExpanders.valid(), () -> "Expected valid HBA+2xExpander build, got: " + hbaPlusTwoExpanders.errors());
        assertEquals(16, hbaPlusTwoExpanders.usedPcieLanes());
        assertEquals(4 + 16 + 48 + 24, hbaPlusTwoExpanders.totalDrivePorts());

        ServerBuildValidationResult expanderOnly = ServerBuildValidator.validate(
                CHASSIS_2U,
                BOARD_2U_DUAL,
                quadIo,
                List.of(CPU_AMDYNE_A, CPU_AMDYNE_A),
                List.of(RAM_DDR5_64G),
                List.of(SAS_EXPANDER_48P_FH),
                12
        );
        assertFalse(expanderOnly.valid());
        assertTrue(expanderOnly.hasError(BuildErrorCode.EXPANDER_WITHOUT_HBA));

        ServerBuildValidationResult dualSlotRejected = ServerBuildValidator.validate(
                CHASSIS_2U,
                BOARD_2U_DUAL,
                quadIo,
                List.of(CPU_AMDYNE_A, CPU_AMDYNE_A),
                List.of(RAM_DDR5_64G),
                List.of(GPU_FH_DUAL),
                0
        );
        assertFalse(dualSlotRejected.valid());
        assertTrue(dualSlotRejected.hasError(BuildErrorCode.HEIGHT_OR_WIDTH_EXCEEDED));
    }

    @Test
    void sixtyBayTopLoaderUsesExactlySixteenPcieLanesWithHbaAndExpander() {
        ServerBuildValidationResult result = ServerBuildValidator.validate(
                CHASSIS_4U_TOPLOADER_60,
                BOARD_4U_STORAGE,
                RiserCageSpec.findCanonical("riser_4u_max_io"),
                List.of(CPU_AMDYNE_A, CPU_AMDYNE_A),
                List.of(RAM_DDR5_64G, RAM_DDR5_64G),
                List.of(HBA_TRIMODE_16I_FH, SAS_EXPANDER_48P_FH),
                60
        );

        assertTrue(result.valid(), () -> "Expected valid 60-bay top-loader, got: " + result.errors());
        assertEquals(16, result.usedPcieLanes());
        assertEquals(64, result.totalDrivePorts());
        assertEquals(60, result.installedDriveCount());

        ServerBuildValidationResult overSubscribed = ServerBuildValidator.validate(
                CHASSIS_4U_TOPLOADER_60,
                BOARD_4U_STORAGE,
                RiserCageSpec.findCanonical("riser_4u_max_io"),
                List.of(CPU_AMDYNE_A, CPU_AMDYNE_A),
                List.of(RAM_DDR5_64G),
                List.of(HBA_TRIMODE_16I_FH, SAS_EXPANDER_48P_FH),
                65
        );
        assertFalse(overSubscribed.valid());
        assertTrue(overSubscribed.hasError(BuildErrorCode.DRIVE_PORT_BUDGET_EXCEEDED));
    }

    @Test
    void dualSocketScalesPcieLanesAndRamSlotsAndRejectsMismatchedCpuModels() {
        List<RamInput> twelveDimms = List.of(
                RAM_DDR5_64G, RAM_DDR5_64G, RAM_DDR5_64G, RAM_DDR5_64G,
                RAM_DDR5_64G, RAM_DDR5_64G, RAM_DDR5_64G, RAM_DDR5_64G,
                RAM_DDR5_64G, RAM_DDR5_64G, RAM_DDR5_64G, RAM_DDR5_64G
        );
        List<RamInput> nineDimms = List.of(
                RAM_DDR5_64G, RAM_DDR5_64G, RAM_DDR5_64G, RAM_DDR5_64G,
                RAM_DDR5_64G, RAM_DDR5_64G, RAM_DDR5_64G, RAM_DDR5_64G,
                RAM_DDR5_64G
        );

        ServerBuildValidationResult oneCpu = ServerBuildValidator.validate(
                CHASSIS_2U,
                BOARD_2U_DUAL,
                RiserCageSpec.findCanonical("riser_2u_quad_io"),
                List.of(CPU_AMDYNE_A),
                twelveDimms,
                List.of(),
                0
        );
        assertTrue(oneCpu.valid(), () -> "Expected valid 1-CPU build, got: " + oneCpu.errors());
        assertEquals(64, oneCpu.availablePcieLanes());
        assertEquals(12, oneCpu.availableRamSlots());

        ServerBuildValidationResult oneCpuTooManyDimms = ServerBuildValidator.validate(
                CHASSIS_4U_TOPLOADER_60,
                BOARD_4U_STORAGE,
                null,
                List.of(CPU_AMDYNE_A),
                nineDimms,
                List.of(),
                0
        );
        assertFalse(oneCpuTooManyDimms.valid());
        assertEquals(8, oneCpuTooManyDimms.availableRamSlots());
        assertTrue(oneCpuTooManyDimms.hasError(BuildErrorCode.RAM_CHANNEL_LIMIT_EXCEEDED));

        ServerBuildValidationResult twoCpus = ServerBuildValidator.validate(
                CHASSIS_2U,
                BOARD_2U_DUAL,
                RiserCageSpec.findCanonical("riser_2u_quad_io"),
                List.of(CPU_AMDYNE_A, CPU_AMDYNE_A),
                twelveDimms,
                List.of(),
                0
        );
        assertTrue(twoCpus.valid());
        assertEquals(128, twoCpus.availablePcieLanes());
        assertEquals(24, twoCpus.availableRamSlots());

        ServerBuildValidationResult mismatchedCpus = ServerBuildValidator.validate(
                CHASSIS_2U,
                BOARD_2U_DUAL,
                RiserCageSpec.findCanonical("riser_2u_quad_io"),
                List.of(CPU_AMDYNE_A, CPU_AMDYNE_B),
                List.of(RAM_DDR5_64G),
                List.of(),
                0
        );
        assertFalse(mismatchedCpus.valid());
        assertTrue(mismatchedCpus.hasError(BuildErrorCode.CPU_MODEL_MISMATCH_MULTI_SOCKET));
    }

    @Test
    void riserChassisMismatchIsRejectedForWrongChassisHeight() {
        ServerBuildValidationResult inOneU = ServerBuildValidator.validate(
                CHASSIS_1U,
                BOARD_1U_DUAL_T5,
                RiserCageSpec.findCanonical("riser_2u_dual_gpu"),
                List.of(CPU_INTRIX_T5),
                List.of(RAM_DDR5_64G),
                List.of(),
                0
        );
        assertFalse(inOneU.valid());
        assertTrue(inOneU.hasError(BuildErrorCode.RISER_CHASSIS_MISMATCH));

        ServerBuildValidationResult inFourU = ServerBuildValidator.validate(
                CHASSIS_4U_STD,
                BOARD_4U_STORAGE,
                RiserCageSpec.findCanonical("riser_2u_dual_gpu"),
                List.of(CPU_AMDYNE_A),
                List.of(RAM_DDR5_64G),
                List.of(),
                0
        );
        assertFalse(inFourU.valid());
        assertTrue(inFourU.hasError(BuildErrorCode.RISER_CHASSIS_MISMATCH));
    }

    @Test
    void remainingValidationRulesCoverSxmBoardCpuRamAndPcieBudgets() {
        MainboardInput sxmBoard = new MainboardInput(
                "board_4u_sxm",
                4,
                4,
                2,
                Set.of("sp5"),
                Set.of("ddr5"),
                16,
                128,
                0,
                true
        );
        PcieCardInput sxmGpu = new PcieCardInput(
                "gpu_sxm_h200", PcieCardCategory.GPU_COMPUTE,
                PcieCardHeight.SXM_MEZZANINE, PcieSlotWidth.DOUBLE_SLOT, 16, 0, 0, 0L);

        ServerBuildValidationResult sxmInNonSxm = ServerBuildValidator.validate(
                CHASSIS_4U_STD, sxmBoard, null, List.of(CPU_AMDYNE_A), List.of(RAM_DDR5_64G), List.of(sxmGpu), 0);
        assertFalse(sxmInNonSxm.valid());
        assertTrue(sxmInNonSxm.hasError(BuildErrorCode.CHASSIS_BOARD_MISMATCH));
        assertTrue(sxmInNonSxm.hasError(BuildErrorCode.HEIGHT_OR_WIDTH_EXCEEDED));

        ServerBuildValidationResult sxmValid = ServerBuildValidator.validate(
                CHASSIS_4U_SXM, sxmBoard, null, List.of(CPU_AMDYNE_A, CPU_AMDYNE_A), List.of(RAM_DDR5_64G), List.of(sxmGpu), 0);
        assertTrue(sxmValid.valid(), () -> "Expected valid SXM build, got: " + sxmValid.errors());

        CpuInput lowLaneCpu = new CpuInput("cpu_low_lanes", "sp5", 16, 2800, 16, 100);
        CpuInput zeroLaneCpu = new CpuInput("cpu_zero_lanes", "sp5", 16, 2800, 0, 100);

        ServerBuildValidationResult missingCpu = ServerBuildValidator.validate(
                CHASSIS_2U, BOARD_2U_DUAL, null, List.of(), List.of(RAM_DDR5_64G), List.of(), 0);
        assertTrue(missingCpu.hasError(BuildErrorCode.MISSING_CPU));
        assertTrue(missingCpu.hasError(BuildErrorCode.RAM_CHANNEL_LIMIT_EXCEEDED));

        ServerBuildValidationResult tooManyAndMismatch = ServerBuildValidator.validate(
                CHASSIS_2U,
                BOARD_2U_DUAL,
                RiserCageSpec.findCanonical("riser_2u_quad_io"),
                List.of(CPU_INTRIX_T5, lowLaneCpu, lowLaneCpu),
                List.of(RAM_DDR4_64G),
                List.of(NIC_DUAL_100G_FH, GPU_LP_SINGLE, GPU_LP_SINGLE),
                0
        );
        assertTrue(tooManyAndMismatch.hasError(BuildErrorCode.TOO_MANY_CPUS));
        assertTrue(tooManyAndMismatch.hasError(BuildErrorCode.CPU_SOCKET_MISMATCH));
        assertTrue(tooManyAndMismatch.hasError(BuildErrorCode.RAM_GENERATION_MISMATCH));

        ServerBuildValidationResult laneBudgetExceeded = ServerBuildValidator.validate(
                CHASSIS_2U,
                BOARD_2U_DUAL,
                RiserCageSpec.findCanonical("riser_2u_quad_io"),
                List.of(lowLaneCpu),
                List.of(RAM_DDR5_64G),
                List.of(NIC_DUAL_100G_FH, GPU_LP_SINGLE),
                0
        );
        assertFalse(laneBudgetExceeded.valid());
        assertEquals(32, laneBudgetExceeded.usedPcieLanes());
        assertEquals(16, laneBudgetExceeded.availablePcieLanes());
        assertTrue(laneBudgetExceeded.hasError(BuildErrorCode.PCIE_LANE_BUDGET_EXCEEDED));

        ServerBuildValidationResult fallbackBaseLanes = ServerBuildValidator.validate(
                CHASSIS_2U, BOARD_2U_DUAL, null, List.of(zeroLaneCpu), List.of(RAM_DDR5_64G), List.of(), 0);
        assertTrue(fallbackBaseLanes.valid());
        assertEquals(BOARD_2U_DUAL.basePcieLanes(), fallbackBaseLanes.availablePcieLanes());
    }

    private static void assertRiser(
            String id,
            int expectedU,
            int expectedSlots,
            int expectedFhDouble,
            int expectedFhSingle,
            int expectedLpSingle,
            int expectedTotalLanes
    ) {
        RiserCageSpec spec = RiserCageSpec.findCanonical(id);
        assertNotNull(spec, () -> "Missing canonical riser: " + id);
        assertEquals(id, spec.id());
        assertEquals(expectedU, spec.requiredChassisU());
        assertEquals(expectedSlots, spec.slots().size());

        int fhDouble = 0;
        int fhSingle = 0;
        int lpSingle = 0;
        int totalLanes = 0;
        for (PcieSlotSpec slot : spec.slots()) {
            totalLanes += slot.maxLanes();
            if (slot.maxHeight() == PcieCardHeight.FULL_HEIGHT && slot.maxWidth() == PcieSlotWidth.DOUBLE_SLOT) {
                fhDouble++;
            } else if (slot.maxHeight() == PcieCardHeight.FULL_HEIGHT && slot.maxWidth() == PcieSlotWidth.SINGLE_SLOT) {
                fhSingle++;
            } else if (slot.maxHeight() == PcieCardHeight.LOW_PROFILE && slot.maxWidth() == PcieSlotWidth.SINGLE_SLOT) {
                lpSingle++;
            }
        }
        assertEquals(expectedFhDouble, fhDouble, id + " FH double count");
        assertEquals(expectedFhSingle, fhSingle, id + " FH single count");
        assertEquals(expectedLpSingle, lpSingle, id + " LP single count");
        assertEquals(expectedTotalLanes, totalLanes, id + " total lanes");
    }
}
