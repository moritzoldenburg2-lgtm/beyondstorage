package de.mts.beyondstorage.neoforge.hardware;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.rack.RackModuleKind;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.neoforge.component.BladeHardwareComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HardwareProfileValidatorTest {
    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("beyondstorage", path);
    }

    private static HardwareLookup buildCatalog() {
        return HardwareLookup.ofDefinitions(List.of(
                // Chassis
                chassis("chassis_1u", 1, "standard", 2, 1),
                chassis("chassis_2u", 2, "standard", 6, 2),
                chassis("chassis_4u", 4, "standard", 16, 4),
                chassis("chassis_4u_sxm", 4, "sxm", 4, 8),
                chassis("chassis_4u_blade", 4, "blade", 8, 2),

                // Boards
                board("board_e1_entry", 1, Optional.empty(), List.of("lga771"), "ddr2", "pcie_lp", 1, 2, 1, 2, 0,
                        HardwareDefinition.Synergy.DEFAULT, 30, 20),
                board("board_e4_ent", 2, Optional.empty(), List.of("lga3647"), "ddr4", "pcie_fh", 2, 8, 4, 4, 4,
                        HardwareDefinition.Synergy.DEFAULT, 80, 50),
                board("board_sxm5_octa", 4, Optional.of("sxm"), List.of("sp5"), "ddr5", "sxm5", 2, 16, 8, 4, 8,
                        new HardwareDefinition.Synergy(2, 1.35, 1.25, 1.25), 150, 80),
                board("board_blade_backplane", 4, Optional.of("blade"), List.of("blade_bay"), "", "pcie_lp", 4, 0, 2, 4, 0,
                        HardwareDefinition.Synergy.DEFAULT, 120, 60),

                // Blade nodes
                blade("blade_node_m5", "sp5", "ddr5", 2, 8, 20, 15),

                // CPUs
                cpu("cpu_exon_5160", "lga771", 2, 3_000, true, 40, 25, 40),
                cpu("cpu_exon_plat_8280", "lga3647", 28, 2_700, false, 120, 60, 110),
                cpu("cpu_mbc_epyk_9654", "sp5", 96, 3_700, false, 200, 100, 180),
                cpu("cpu_mbc_epyk_9174f", "sp5", 16, 5_000, true, 160, 80, 140),

                // RAM
                ram("ram_ddr2", "ddr2", 4_096L, 2, 1),
                ram("ram_ddr4", "ddr4", 32_768L, 4, 2),
                ram("ram_ddr5", "ddr5", 65_536L, 6, 3),

                // GPUs
                gpu("gpu_vidia_t4", 1, "pcie_lp", 1, 2, 100L, 1_000L, 50, 20, 40),
                gpu("gpu_vidia_a100", 2, "pcie_fh", 2, 8, 800L, 8_000L, 180, 60, 140),
                gpu("gpu_vidia_b200_sxm", 4, "sxm5", 1, 16, 2_000L, 25_000L, 350, 100, 200),

                // Expansion cards
                card("card_hba_8", "pcie_lp", 1, 0, 8, 0, 1.0, 1.0, 1.0, 1.0, 0.0, 1.0, 1.0, 15, 10),
                card("card_clock_overdrive", "pcie_lp", 1, 2, 0, 0, 1.20, 1.30, 1.30, 1.0, 0.0, 1.0, 1.0, 20, 10),
                card("card_nic_offload", "pcie_lp", 1, 2, 0, 2048, 1.0, 1.0, 1.0, 1.0, 0.0, 1.0, 1.0, 25, 10),
                card("card_eco_controller", "pcie_lp", 1, 1, 0, 0, 1.0, 1.0, 1.0, 1.0, 0.0, 0.65, 0.65, 10, 5),
                card("card_research_coproc", "pcie_lp", 1, 1, 0, 0, 1.0, 1.0, 1.0, 1.0, 0.50, 1.0, 1.0, 30, 15),

                // Drives
                drive("item_drive_t1", "item", 4_000L, 5),

                // Simple rack modules
                new HardwareDefinition(
                        id("switch_a_t1"), "switch",
                        HardwareDefinition.Compatibility.EMPTY, HardwareDefinition.Slots.EMPTY,
                        HardwareDefinition.Synergy.DEFAULT, HardwareDefinition.Modifiers.DEFAULT,
                        new HardwareDefinition.Stats(1, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                                8, 256, 0, 0L, 0L, 0, 0, 40, 15, 10)
                ),
                new HardwareDefinition(
                        id("cooling_module_2u"), "cooling",
                        HardwareDefinition.Compatibility.EMPTY, HardwareDefinition.Slots.EMPTY,
                        HardwareDefinition.Synergy.DEFAULT, HardwareDefinition.Modifiers.DEFAULT,
                        new HardwareDefinition.Stats(2, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                                0, 0, 250, 0L, 0L, 0, 0, 60, 0, 0)
                ),
                new HardwareDefinition(
                        id("power_module_2u"), "power",
                        HardwareDefinition.Compatibility.EMPTY, HardwareDefinition.Slots.EMPTY,
                        HardwareDefinition.Synergy.DEFAULT, HardwareDefinition.Modifiers.DEFAULT,
                        new HardwareDefinition.Stats(2, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                                0, 0, 0, 500_000L, 5_000L, 0, 0, 0, 10, 15)
                )
        ));
    }

    @Test
    void standard1uServerAcceptsLpGpuAndRejectsFhGpu() {
        HardwareLookup lookup = buildCatalog();

        ServerHardwareComponent valid = new ServerHardwareComponent(
                id("chassis_1u"),
                id("board_e1_entry"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_5160"))),
                List.of(id("ram_ddr2"), id("ram_ddr2")),
                List.of(id("gpu_vidia_t4")),
                List.of(),
                List.of(new ServerHardwareComponent.DriveRef(id("item_drive_t1"), 101L))
        );

        HardwareValidationResult res = HardwareProfileValidator.validate(valid, lookup, ScalingSnapshot.DEFAULT);
        assertTrue(res.valid(), () -> "Unexpected issues: " + res.issues());
        ResolvedServerProfile profile = res.profile().orElseThrow();
        assertEquals(1, profile.heightU());
        assertEquals(ServerFrontVariant.GPU, profile.frontVariant());
        assertEquals(8_192L, profile.totalRamMb());
        assertEquals(2, profile.highClockCores());
        assertEquals(CoreConstants.stepTicksForClockMhz(3_000), profile.bestHighClockStepTicks());
        assertEquals(2, profile.gpuBatchFactor());
        assertEquals(100L, profile.gpuGcuPerSec());

        // Place directly in core RackState!
        RackState rack = new RackState(1L);
        RackModuleSpec spec = profile.toRackModuleSpec(10L);
        assertTrue(rack.place(0, spec));
        assertEquals(RackModuleKind.SERVER, rack.getModuleAt(0).getKind());
        assertEquals(1, rack.getModuleAt(0).getPartitionCount());
        assertEquals(101L, rack.getModuleAt(0).getPartitionIdAt(0));

        // Reject FH GPU in 1U LP slot (both slot_type and min_chassis_u violated).
        ServerHardwareComponent invalid = new ServerHardwareComponent(
                id("chassis_1u"),
                id("board_e1_entry"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_5160"))),
                List.of(id("ram_ddr2")),
                List.of(id("gpu_vidia_a100")),
                List.of(),
                List.of()
        );
        HardwareValidationResult badRes = HardwareProfileValidator.validate(invalid, lookup, ScalingSnapshot.DEFAULT);
        assertFalse(badRes.valid());
        assertTrue(badRes.hasIssueKey("beyondstorage.validation.incompatible_gpu_slot"));
        assertTrue(badRes.hasIssueKey("beyondstorage.validation.min_chassis_u_violated"));
    }

    @Test
    void hbaDriveBayCapAndDualSlotGpuAccounting() {
        HardwareLookup lookup = buildCatalog();

        // board_e4_ent: 4 onboard drive bays + 8 from card_hba_8 = 12, capped by chassis_2u.maxDriveBays = 6!
        // expansion slots: min(2, 4) = 2 -> dual-slot GPU consumes both slots, adding HBA exceeds slots.
        ServerHardwareComponent exceededSlots = new ServerHardwareComponent(
                id("chassis_2u"),
                id("board_e4_ent"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_plat_8280"))),
                List.of(id("ram_ddr4")),
                List.of(id("gpu_vidia_a100")),
                List.of(id("card_hba_8")),
                List.of()
        );
        HardwareValidationResult badSlots = HardwareProfileValidator.validate(exceededSlots, lookup, ScalingSnapshot.DEFAULT);
        assertFalse(badSlots.valid());
        assertTrue(badSlots.hasIssueKey("beyondstorage.validation.expansion_slots_exceeded"));

        // In 4U chassis (4 expansion slots, 16 max drive bays): 4 onboard + 8 HBA = 12 drive bays!
        ServerHardwareComponent valid4u = new ServerHardwareComponent(
                id("chassis_4u"),
                id("board_e4_ent"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_plat_8280"))),
                List.of(id("ram_ddr4")),
                List.of(id("gpu_vidia_a100")),
                List.of(id("card_hba_8")),
                List.of(
                        new ServerHardwareComponent.DriveRef(id("item_drive_t1"), 1L),
                        new ServerHardwareComponent.DriveRef(id("item_drive_t1"), 2L),
                        new ServerHardwareComponent.DriveRef(id("item_drive_t1"), 3L),
                        new ServerHardwareComponent.DriveRef(id("item_drive_t1"), 4L),
                        new ServerHardwareComponent.DriveRef(id("item_drive_t1"), 5L)
                )
        );
        HardwareValidationResult ok4u = HardwareProfileValidator.validate(valid4u, lookup, ScalingSnapshot.DEFAULT);
        assertTrue(ok4u.valid(), () -> "Unexpected issues: " + ok4u.issues());
        assertEquals(3, ok4u.profile().orElseThrow().usedExpansionSlots());
        assertEquals(4, ok4u.profile().orElseThrow().effectiveExpansionSlots());
        assertEquals(12, ok4u.profile().orElseThrow().effectiveDriveBays());
        assertEquals(5, ok4u.profile().orElseThrow().usedDriveBays());

        // Verify chassis cap wins when chassis has fewer bays than onboard + HBA (2U: maxDriveBays = 6).
        ServerHardwareComponent cappedByChassis = new ServerHardwareComponent(
                id("chassis_2u"),
                id("board_e4_ent"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_plat_8280"))),
                List.of(id("ram_ddr4")),
                List.of(),
                List.of(id("card_hba_8")),
                List.of()
        );
        HardwareValidationResult ok2u = HardwareProfileValidator.validate(cappedByChassis, lookup, ScalingSnapshot.DEFAULT);
        assertTrue(ok2u.valid());
        assertEquals(6, ok2u.profile().orElseThrow().effectiveDriveBays());
    }

    @Test
    void sxm5SynergyAppliesGcuBatchAndHeatPenalties() {
        HardwareLookup lookup = buildCatalog();

        ServerHardwareComponent sxmDual = new ServerHardwareComponent(
                id("chassis_4u_sxm"),
                id("board_sxm5_octa"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_mbc_epyk_9654"))),
                List.of(id("ram_ddr5"), id("ram_ddr5")),
                List.of(id("gpu_vidia_b200_sxm"), id("gpu_vidia_b200_sxm")),
                List.of(),
                List.of()
        );
        HardwareValidationResult res = HardwareProfileValidator.validate(sxmDual, lookup, ScalingSnapshot.DEFAULT);
        assertTrue(res.valid(), () -> "Unexpected issues: " + res.issues());
        ResolvedServerProfile profile = res.profile().orElseThrow();
        assertTrue(profile.sxmSynergyActive());
        assertEquals(ServerFrontVariant.SXM, profile.frontVariant());
        assertEquals(Math.round(4_000.0 * 1.35), profile.gpuGcuPerSec());
        assertEquals((int) Math.round(32.0 * 1.25), profile.gpuBatchFactor());
        assertEquals((int) Math.round(400.0 * 1.25), profile.gpuLoadHeatHu());
    }

    @Test
    void bladeBackplaneFlattensFourBladesAndRejectsWrongSocket() {
        HardwareLookup lookup = buildCatalog();

        BladeHardwareComponent bladeHw = new BladeHardwareComponent(
                List.of(id("cpu_mbc_epyk_9654"), id("cpu_mbc_epyk_9174f")),
                List.of(
                        id("ram_ddr5"), id("ram_ddr5"), id("ram_ddr5"), id("ram_ddr5"),
                        id("ram_ddr5"), id("ram_ddr5"), id("ram_ddr5"), id("ram_ddr5")
                )
        );
        ServerHardwareComponent bladeServer = new ServerHardwareComponent(
                id("chassis_4u_blade"),
                id("board_blade_backplane"),
                List.of(
                        ServerHardwareComponent.InstalledBlade.blade(id("blade_node_m5"), bladeHw),
                        ServerHardwareComponent.InstalledBlade.blade(id("blade_node_m5"), bladeHw),
                        ServerHardwareComponent.InstalledBlade.blade(id("blade_node_m5"), bladeHw),
                        ServerHardwareComponent.InstalledBlade.blade(id("blade_node_m5"), bladeHw)
                ),
                List.of(),
                List.of(),
                List.of(),
                List.of()
        );
        HardwareValidationResult res = HardwareProfileValidator.validate(bladeServer, lookup, ScalingSnapshot.DEFAULT);
        assertTrue(res.valid(), () -> "Unexpected issues: " + res.issues());
        ResolvedServerProfile profile = res.profile().orElseThrow();
        assertEquals(ServerFrontVariant.BLADE, profile.frontVariant());
        assertEquals(4 * 96, profile.manyCoreCores());
        assertEquals(4 * 16, profile.highClockCores());
        assertEquals(4L * 8L * 65_536L, profile.totalRamMb());
        // Base FE includes 4 * 20 = 80 blade base FE + 120 board FE + 4*(200+160) CPU FE = 1640 FE/t
        assertEquals(120 + (4 * 20) + (4 * (200 + 160)), profile.fePerTick());
        // Base idle heat includes 4 * 15 = 60 blade base HU + 60 board HU + 4*(100+80) CPU idle HU = 840 HU
        assertEquals(60 + (4 * 15) + (4 * (100 + 80)), profile.idleHeatHu());

        // Reject wrong socket inside blade node.
        BladeHardwareComponent badBladeHw = new BladeHardwareComponent(
                List.of(id("cpu_exon_5160")),
                List.of(id("ram_ddr5"))
        );
        ServerHardwareComponent badBladeServer = new ServerHardwareComponent(
                id("chassis_4u_blade"),
                id("board_blade_backplane"),
                List.of(ServerHardwareComponent.InstalledBlade.blade(id("blade_node_m5"), badBladeHw)),
                List.of(),
                List.of(),
                List.of(),
                List.of()
        );
        HardwareValidationResult badRes = HardwareProfileValidator.validate(badBladeServer, lookup, ScalingSnapshot.DEFAULT);
        assertFalse(badRes.valid());
        assertTrue(badRes.hasIssueKey("beyondstorage.validation.incompatible_cpu_socket"));
    }

    @Test
    void cardModifiersStackAndEnforceMaxPerServer() {
        HardwareLookup lookup = buildCatalog();

        ServerHardwareComponent boosted = new ServerHardwareComponent(
                id("chassis_4u"),
                id("board_e4_ent"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_plat_8280"))),
                List.of(id("ram_ddr4")),
                List.of(),
                List.of(
                        id("card_clock_overdrive"),
                        id("card_clock_overdrive"),
                        id("card_nic_offload"),
                        id("card_research_coproc")
                ),
                List.of()
        );
        HardwareValidationResult ok = HardwareProfileValidator.validate(boosted, lookup, ScalingSnapshot.DEFAULT);
        assertTrue(ok.valid(), () -> "Unexpected issues: " + ok.issues());
        ResolvedServerProfile profile = ok.profile().orElseThrow();
        // 2x overdrive: +40% clock (2700 * 1.4 = 3780 MHz), +60% CPU FE/HU
        assertEquals(CoreConstants.stepTicksForClockMhz((int) Math.round(2_700 * 1.4)), profile.bestManyCoreStepTicks());
        assertEquals(2_048, profile.bonusBandwidthPerTick());
        assertEquals(5_000, profile.researchSpeedBonusBps());

        // Eco controller scales idle power & idle heat by 0.65.
        ServerHardwareComponent eco = new ServerHardwareComponent(
                id("chassis_4u"),
                id("board_e4_ent"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_plat_8280"))),
                List.of(id("ram_ddr4")),
                List.of(),
                List.of(id("card_eco_controller")),
                List.of()
        );
        HardwareValidationResult ecoRes = HardwareProfileValidator.validate(eco, lookup, ScalingSnapshot.DEFAULT);
        assertTrue(ecoRes.valid());
        int expectedEcoFe = (int) Math.round((80 + 10) * 0.65 + 120);
        assertEquals(expectedEcoFe, ecoRes.profile().orElseThrow().fePerTick());

        // 2x card_eco_controller violates max_per_server = 1!
        ServerHardwareComponent tooManyEco = new ServerHardwareComponent(
                id("chassis_4u"),
                id("board_e4_ent"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_plat_8280"))),
                List.of(id("ram_ddr4")),
                List.of(),
                List.of(id("card_eco_controller"), id("card_eco_controller")),
                List.of()
        );
        HardwareValidationResult badEco = HardwareProfileValidator.validate(tooManyEco, lookup, ScalingSnapshot.DEFAULT);
        assertFalse(badEco.valid());
        assertTrue(badEco.hasIssueKey("beyondstorage.validation.max_per_server_exceeded"));

        // Simple rack module specs convert cleanly.
        assertEquals(RackModuleKind.SWITCH,
                ServerProfileBuilder.buildSimpleRackModuleSpec(1L, id("switch_a_t1"), lookup, ScalingSnapshot.DEFAULT)
                        .orElseThrow().getKind());
        assertEquals(250,
                ServerProfileBuilder.buildSimpleRackModuleSpec(2L, id("cooling_module_2u"), lookup, ScalingSnapshot.DEFAULT)
                        .orElseThrow().getCoolingCapacityHu());
        assertEquals(500_000L,
                ServerProfileBuilder.buildSimpleRackModuleSpec(3L, id("power_module_2u"), lookup, ScalingSnapshot.DEFAULT)
                        .orElseThrow().getEnergyCapacityFe());
    }

    @Test
    void hardwareDefinitionCodecParsesMinimalAndFullJson() {
        String json = """
                {
                  "item": "beyondstorage:gpu_vidia_b200_sxm",
                  "category": "gpu",
                  "compatibility": {
                    "min_chassis_u": 4,
                    "required_chassis_tag": "sxm",
                    "slot_type": "sxm5",
                    "slot_width": 1
                  },
                  "stats": {
                    "gpu_batch_factor": 16,
                    "gpu_gcu_per_sec": 2000,
                    "gpu_max_nodes": 25000,
                    "fe_per_tick": 350,
                    "idle_heat_hu": 100,
                    "load_heat_hu": 200
                  }
                }
                """;
        HardwareDefinition def = HardwareDefinition.CODEC
                .parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                .getOrThrow();
        assertEquals(id("gpu_vidia_b200_sxm"), def.item());
        assertEquals("gpu", def.category());
        assertEquals(4, def.compatibility().minChassisU());
        assertEquals(Optional.of("sxm"), def.compatibility().requiredChassisTag());
        assertEquals(16, def.stats().gpuBatchFactor());
        assertEquals(2_000L, def.stats().gpuGcuPerSec());
        assertEquals(25_000L, def.stats().gpuMaxNodes());
        assertEquals(350, def.stats().fePerTick());
        assertEquals(100, def.stats().idleHeatHu());
        assertEquals(200, def.stats().loadHeatHu());
    }

    private static HardwareDefinition chassis(String name, int heightU, String tag, int maxBays, int maxExp) {
        return new HardwareDefinition(
                id(name), "chassis",
                new HardwareDefinition.Compatibility(1, Optional.empty(), Optional.of(tag), Optional.empty(), List.of(),
                        Optional.empty(), Optional.empty(), 1, 0, 0),
                new HardwareDefinition.Slots(0, 0, 0, 0, maxBays, maxExp),
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(heightU, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, 0, 0, 0)
        );
    }

    private static HardwareDefinition board(
            String name, int minU, Optional<String> reqTag, List<String> sockets, String memType, String slotType,
            int cpuSockets, int ramSlots, int expSlots, int onboardDrives, int maxGpus,
            HardwareDefinition.Synergy synergy, int fe, int idleHeat
    ) {
        return new HardwareDefinition(
                id(name), "board",
                new HardwareDefinition.Compatibility(minU, reqTag, Optional.empty(), Optional.empty(), sockets,
                        memType.isEmpty() ? Optional.empty() : Optional.of(memType), Optional.of(slotType), 1, 0, maxGpus),
                new HardwareDefinition.Slots(cpuSockets, ramSlots, expSlots, onboardDrives, 0, 0),
                synergy,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, idleHeat, 0)
        );
    }

    private static HardwareDefinition blade(String name, String socket, String memType, int cpuSockets, int ramSlots, int fe, int idleHeat) {
        return new HardwareDefinition(
                id(name), "blade",
                new HardwareDefinition.Compatibility(4, Optional.of("blade"), Optional.empty(), Optional.of(socket), List.of(),
                        Optional.of(memType), Optional.empty(), 1, 0, 0),
                new HardwareDefinition.Slots(cpuSockets, ramSlots, 0, 0, 0, 0),
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, idleHeat, 0)
        );
    }

    private static HardwareDefinition cpu(String name, String socket, int cores, int clockMhz, boolean highClock, int fe, int idleHeat, int loadHeat) {
        return new HardwareDefinition(
                id(name), "cpu",
                new HardwareDefinition.Compatibility(1, Optional.empty(), Optional.empty(), Optional.of(socket), List.of(),
                        Optional.empty(), Optional.empty(), 1, 0, 0),
                HardwareDefinition.Slots.EMPTY, HardwareDefinition.Synergy.DEFAULT, HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, cores, clockMhz, highClock, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, idleHeat, loadHeat)
        );
    }

    private static HardwareDefinition ram(String name, String memType, long ramMb, int fe, int idleHeat) {
        return new HardwareDefinition(
                id(name), "ram",
                new HardwareDefinition.Compatibility(1, Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                        Optional.of(memType), Optional.empty(), 1, 0, 0),
                HardwareDefinition.Slots.EMPTY, HardwareDefinition.Synergy.DEFAULT, HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, ramMb, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, idleHeat, 0)
        );
    }

    private static HardwareDefinition gpu(
            String name, int minU, String slotType, int slotWidth, int batch, long gcu, long maxNodes,
            int fe, int idleHeat, int loadHeat
    ) {
        return new HardwareDefinition(
                id(name), "gpu",
                new HardwareDefinition.Compatibility(minU, Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                        Optional.empty(), Optional.of(slotType), slotWidth, 0, 0),
                HardwareDefinition.Slots.EMPTY, HardwareDefinition.Synergy.DEFAULT, HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, batch, gcu, maxNodes, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, idleHeat, loadHeat)
        );
    }

    private static HardwareDefinition card(
            String name, String slotType, int slotWidth, int maxPerServer, int addBays, int addBw,
            double clockMult, double cpuFeMult, double cpuHeatMult, double gcuMult, double researchBonus,
            double idlePowerMult, double idleHeatMult, int fe, int idleHeat
    ) {
        return new HardwareDefinition(
                id(name), "expansion_card",
                new HardwareDefinition.Compatibility(1, Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                        Optional.empty(), Optional.of(slotType), slotWidth, maxPerServer, 0),
                HardwareDefinition.Slots.EMPTY, HardwareDefinition.Synergy.DEFAULT,
                new HardwareDefinition.Modifiers(addBays, addBw, clockMult, cpuFeMult, cpuHeatMult, gcuMult,
                        researchBonus, idlePowerMult, idleHeatMult),
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, idleHeat, 0)
        );
    }

    private static HardwareDefinition drive(String name, String kind, long capacity, int fe) {
        return new HardwareDefinition(
                id(name), "drive",
                HardwareDefinition.Compatibility.EMPTY, HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT, HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.of(kind), capacity,
                        0, 0, 0, 0L, 0L, 0, 0, fe, 0, 0)
        );
    }
}
