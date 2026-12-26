package de.mts.beyondstorage.neoforge.hardware;

import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.neoforge.component.BladeHardwareComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.AssembledBladeResult;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.AssembledServerResult;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchLayout;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchMode;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchSnapshot;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BladeSlotInput;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.DriveSlotInput;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.UnpackedBladePlan;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.UnpackedServerPlan;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure FML-free JUnit 5 tests for {@link ServerBenchEngine}.
 */
class ServerBenchUnpackAndBladeTest {
    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("beyondstorage", path);
    }

    private static HardwareLookup buildCatalog() {
        return HardwareLookup.ofDefinitions(List.of(
                // Chassis
                chassis("chassis_1u", 1, "standard", 2, 1, 1),
                chassis("chassis_2u", 2, "standard", 6, 2, 2),
                chassis("chassis_4u", 4, "standard", 16, 4, 4),
                chassis("chassis_4u_blade", 4, "blade", 8, 2, 0),

                // Motherboards
                board("board_e1_entry", 1, Optional.empty(), List.of("lga771"), "ddr2", "pcie_lp", 1, 2, 1, 2, 0, 30, 20),
                board("board_e4_ent", 2, Optional.empty(), List.of("lga3647"), "ddr4", "pcie_fh", 2, 8, 4, 4, 4, 80, 50),
                board("board_blade_backplane", 4, Optional.of("blade"), List.of("blade_bay"), "none", "blade_bay", 4, 0, 4, 0, 0, 120, 60),

                // Front modules
                frontModule("front_blank", 0, 0, 0, 0, 0, 0),
                frontModule("front_fan", 0, 0, 0, 15, 0, 45),
                frontModule("front_bay_lff", 4, 0, 0, 5, 2, 0),
                frontModule("front_bay_sff", 0, 8, 0, 8, 4, 0),
                frontModule("front_bay_nvme", 0, 0, 8, 15, 8, 0),

                // Blade nodes
                blade("blade_node_e5", "exon_g5", "ddr5", 2, 8, 20, 15),
                blade("blade_node_m5", "mbc_g5", "ddr5", 2, 8, 20, 15),

                // CPUs
                cpu("cpu_exon_plat_8280", "lga3647", 28, 2_700, false, 120, 60, 110, 0),
                cpu("cpu_exon_g5_8592", "exon_g5", 64, 3_900, false, 220, 110, 190, 0),
                cpu("cpu_mbc_epyk_9654", "mbc_g5", 96, 3_700, false, 200, 100, 180, 0),
                cpu("cpu_unique_test", "lga3647", 8, 4_000, true, 90, 40, 80, 1),

                // RAM
                ram("ram_ddr4", "ddr4", 32_768L, 4, 2),
                ram("ram_ddr5", "ddr5", 65_536L, 6, 3),

                // GPUs & cards
                gpu("gpu_vidia_a100", 2, "pcie_fh", 2, 16, 1_900L, 16_384L, 1_600, 42, 160),
                storageCard("card_hba_sata_8", "pcie_lp", 4, 8, 0, 0, 0, 20, 10, 0),
                card("card_eco_unique", "pcie_lp", 1, 1, 0, 0, 10, 5, 1),

                // Drives
                drive("hdd_item_t1", "item", "lff", "sata", 4_000L, 8, 5, 1, 2),
                drive("hdd_fluid_t1", "fluid", "lff", "sata", 16_000L, 8, 6, 2, 3)
        ));
    }

    @Test
    void server2uAssembleAndUnpackPreservesExistingPartitionIdsAndAllocatesOnlyNew() {
        HardwareLookup lookup = buildCatalog();
        AtomicLong nextPid = new AtomicLong(500L);

        BladeSlotInput[] cpus = new BladeSlotInput[ServerBenchEngine.CPU_SLOT_COUNT];
        cpus[0] = BladeSlotInput.cpu(id("cpu_exon_plat_8280"));

        Identifier[] rams = new Identifier[ServerBenchEngine.RAM_SLOT_COUNT];
        rams[0] = id("ram_ddr4");
        rams[1] = id("ram_ddr4");

        DriveSlotInput[] drives = new DriveSlotInput[ServerBenchEngine.DRIVE_SLOT_COUNT];
        drives[0] = new DriveSlotInput(id("hdd_item_t1"), 42L);   // existing
        drives[1] = new DriveSlotInput(id("hdd_fluid_t1"), 0L);   // new
        drives[2] = new DriveSlotInput(id("hdd_item_t1"), 99L);   // existing
        drives[3] = new DriveSlotInput(id("hdd_item_t1"), 0L);    // new

        Identifier[] fronts = new Identifier[ServerBenchEngine.FRONT_SLOT_COUNT];
        fronts[0] = id("front_bay_lff");

        BenchSnapshot snap = new BenchSnapshot(
                id("chassis_2u"),
                id("board_e4_ent"),
                cpus,
                rams,
                new Identifier[ServerBenchEngine.EXP_SLOT_COUNT],
                drives,
                Optional.empty(),
                fronts,
                15
        );

        assertEquals(BenchMode.SERVER_MODE, ServerBenchEngine.detectMode(snap.baseId(), lookup));
        AssembledServerResult built = ServerBenchEngine.assembleServer(snap, lookup, ScalingSnapshot.DEFAULT, nextPid::getAndIncrement);
        assertTrue(built.valid(), () -> "Unexpected issues: " + built.validation().issues());
        assertEquals(id("server_2u"), built.targetItemId());
        assertNotNull(built.component());

        // Only the 2 brand-new drives should allocate IDs (500, 501).
        assertArrayEquals(new long[]{500L, 501L}, built.newlyAllocatedPartitionIds());
        assertEquals(502L, nextPid.get());
        assertEquals(2, built.newlyAllocatedDrives().size());
        assertEquals(ResourceKind.FLUID, built.newlyAllocatedDrives().get(0).resourceKind());
        assertEquals(ResourceKind.ITEM, built.newlyAllocatedDrives().get(1).resourceKind());
        assertEquals(12_000L, built.totalItemCapacity());
        assertEquals(16_000L, built.totalFluidCapacityMb());

        // Unpack preserves every partitionId verbatim.
        UnpackedServerPlan unpacked = ServerBenchEngine.unpackServer(built.component(), lookup);
        assertEquals(id("chassis_2u"), unpacked.chassisId());
        assertEquals(id("board_e4_ent"), unpacked.boardId());
        assertEquals(id("cpu_exon_plat_8280"), unpacked.cpuOrBladeSlots()[0].itemId());
        assertEquals(42L, unpacked.driveSlots()[0].partitionId());
        assertEquals(500L, unpacked.driveSlots()[1].partitionId());
        assertEquals(99L, unpacked.driveSlots()[2].partitionId());
        assertEquals(501L, unpacked.driveSlots()[3].partitionId());
        assertEquals(id("front_bay_lff"), unpacked.frontSlots()[0]);
        assertNull(unpacked.frontSlots()[1]);
        assertEquals(15, unpacked.storagePriority());

        // Re-assembling the unpacked plan allocates ZERO new partitions.
        BenchSnapshot roundTrip = new BenchSnapshot(
                unpacked.chassisId(),
                unpacked.boardId(),
                unpacked.cpuOrBladeSlots(),
                unpacked.ramSlots(),
                unpacked.expansionSlots(),
                unpacked.driveSlots(),
                ServerBenchEngine.bezelToMaterialize(built.component()),
                unpacked.frontSlots(),
                unpacked.storagePriority()
        );
        AssembledServerResult reSaved = ServerBenchEngine.assembleServer(roundTrip, lookup, ScalingSnapshot.DEFAULT, nextPid::getAndIncrement);
        assertTrue(reSaved.valid(), () -> "Unexpected roundtrip issues: " + reSaved.validation().issues());
        assertEquals(0, reSaved.newlyAllocatedPartitionIds().length);
        assertEquals(502L, nextPid.get());
        assertEquals(15, reSaved.component().storagePriority());
    }

    @Test
    void bladeNodesAndBladeBackplaneDepthOneAssembleAndUnpack() {
        HardwareLookup lookup = buildCatalog();

        // Build blade_node_e5 in BLADE_MODE
        BladeSlotInput[] e5Cpus = new BladeSlotInput[ServerBenchEngine.CPU_SLOT_COUNT];
        e5Cpus[0] = BladeSlotInput.cpu(id("cpu_exon_g5_8592"));
        Identifier[] e5Rams = new Identifier[ServerBenchEngine.RAM_SLOT_COUNT];
        e5Rams[0] = id("ram_ddr5");
        e5Rams[1] = id("ram_ddr5");
        BenchSnapshot e5Snap = new BenchSnapshot(
                id("blade_node_e5"),
                null,
                e5Cpus,
                e5Rams,
                new Identifier[ServerBenchEngine.EXP_SLOT_COUNT],
                new DriveSlotInput[ServerBenchEngine.DRIVE_SLOT_COUNT]
        );
        assertEquals(BenchMode.BLADE_MODE, ServerBenchEngine.detectMode(e5Snap.baseId(), lookup));
        BenchLayout bladeLayout = ServerBenchEngine.computeLayout(e5Snap, lookup);
        assertFalse(bladeLayout.boardActive());
        assertEquals(2, bladeLayout.activeCpuOrBladeSlots());
        assertEquals(8, bladeLayout.activeRamSlots());
        assertEquals(0, bladeLayout.activeExpansionSlots());
        assertEquals(0, bladeLayout.activeDriveBays());

        AssembledBladeResult e5Built = ServerBenchEngine.assembleBlade(e5Snap, lookup, ScalingSnapshot.DEFAULT);
        assertTrue(e5Built.valid(), () -> "Unexpected blade issues: " + e5Built.summary().issues());
        assertEquals(id("blade_node_e5"), e5Built.targetBladeId());
        assertEquals(131_072L, e5Built.summary().totalRamMb());

        // Unpack blade_node_e5
        UnpackedBladePlan e5Unpacked = ServerBenchEngine.unpackBlade(e5Built.targetBladeId(), e5Built.component());
        assertEquals(id("cpu_exon_g5_8592"), e5Unpacked.cpuSlots()[0]);
        assertNull(e5Unpacked.cpuSlots()[1]);
        assertEquals(id("ram_ddr5"), e5Unpacked.ramSlots()[0]);
        assertEquals(id("ram_ddr5"), e5Unpacked.ramSlots()[1]);

        // Build blade_node_m5
        BladeSlotInput[] m5Cpus = new BladeSlotInput[ServerBenchEngine.CPU_SLOT_COUNT];
        m5Cpus[0] = BladeSlotInput.cpu(id("cpu_mbc_epyk_9654"));
        Identifier[] m5Rams = new Identifier[ServerBenchEngine.RAM_SLOT_COUNT];
        m5Rams[0] = id("ram_ddr5");
        AssembledBladeResult m5Built = ServerBenchEngine.assembleBlade(
                new BenchSnapshot(id("blade_node_m5"), null, m5Cpus, m5Rams,
                        new Identifier[ServerBenchEngine.EXP_SLOT_COUNT],
                        new DriveSlotInput[ServerBenchEngine.DRIVE_SLOT_COUNT]),
                lookup,
                ScalingSnapshot.DEFAULT
        );
        assertTrue(m5Built.valid(), () -> "Unexpected m5 issues: " + m5Built.summary().issues());

        // Assemble chassis_4u_blade + board_blade_backplane with both blades at depth 1
        BladeSlotInput[] bladeBays = new BladeSlotInput[ServerBenchEngine.CPU_SLOT_COUNT];
        bladeBays[0] = BladeSlotInput.blade(id("blade_node_e5"), e5Built.component());
        bladeBays[1] = BladeSlotInput.blade(id("blade_node_m5"), m5Built.component());
        BenchSnapshot encSnap = new BenchSnapshot(
                id("chassis_4u_blade"),
                id("board_blade_backplane"),
                bladeBays,
                new Identifier[ServerBenchEngine.RAM_SLOT_COUNT],
                new Identifier[ServerBenchEngine.EXP_SLOT_COUNT],
                new DriveSlotInput[ServerBenchEngine.DRIVE_SLOT_COUNT]
        );
        BenchLayout encLayout = ServerBenchEngine.computeLayout(encSnap, lookup);
        assertTrue(encLayout.bladeBackplane());
        assertEquals(4, encLayout.activeCpuOrBladeSlots());
        assertEquals(0, encLayout.activeRamSlots());
        assertEquals(0, encLayout.activeExpansionSlots());
        assertEquals(0, encLayout.activeDriveBays());

        AssembledServerResult encBuilt = ServerBenchEngine.assembleServer(encSnap, lookup, ScalingSnapshot.DEFAULT, () -> 1L);
        assertTrue(encBuilt.valid(), () -> "Unexpected enclosure issues: " + encBuilt.validation().issues());
        assertEquals(id("server_4u"), encBuilt.targetItemId());
        assertEquals(ServerFrontVariant.BLADE, encBuilt.validation().profile().orElseThrow().frontVariant());

        // Unpack preserves depth-1 BladeHardwareComponent on each blade bay
        UnpackedServerPlan encUnpacked = ServerBenchEngine.unpackServer(encBuilt.component(), lookup);
        assertEquals(id("blade_node_e5"), encUnpacked.cpuOrBladeSlots()[0].itemId());
        assertEquals(e5Built.component(), encUnpacked.cpuOrBladeSlots()[0].bladeHardware().orElseThrow());
        assertEquals(id("blade_node_m5"), encUnpacked.cpuOrBladeSlots()[1].itemId());
        assertEquals(m5Built.component(), encUnpacked.cpuOrBladeSlots()[1].bladeHardware().orElseThrow());
    }

    @Test
    void dualSlotGpuLocksNextExpansionSlotAndUnpacksWithGap() {
        HardwareLookup lookup = buildCatalog();

        BladeSlotInput[] cpus = new BladeSlotInput[ServerBenchEngine.CPU_SLOT_COUNT];
        cpus[0] = BladeSlotInput.cpu(id("cpu_exon_plat_8280"));
        Identifier[] rams = new Identifier[ServerBenchEngine.RAM_SLOT_COUNT];
        rams[0] = id("ram_ddr4");

        Identifier[] exps = new Identifier[ServerBenchEngine.EXP_SLOT_COUNT];
        exps[0] = id("gpu_vidia_a100"); // slot_width = 2 -> locks index 1
        exps[2] = id("card_hba_sata_8"); // placed in index 2

        BenchSnapshot snap = new BenchSnapshot(
                id("chassis_4u"),
                id("board_e4_ent"),
                cpus,
                rams,
                exps,
                new DriveSlotInput[ServerBenchEngine.DRIVE_SLOT_COUNT]
        );
        BenchLayout layout = ServerBenchEngine.computeLayout(snap, lookup);
        assertTrue(layout.isExpansionSlotBlockedByDualGpu(1));
        assertFalse(layout.isExpansionSlotBlockedByDualGpu(2));
        assertFalse(layout.isExpansionSlotActive(1));
        assertTrue(layout.isExpansionSlotActive(2));
        assertFalse(ServerBenchEngine.isSlotPlacementAllowed(
                ServerBenchEngine.SLOT_EXP_START + 1, id("card_hba_sata_8"), snap, layout, lookup
        ));

        AssembledServerResult built = ServerBenchEngine.assembleServer(snap, lookup, ScalingSnapshot.DEFAULT, () -> 1L);
        assertTrue(built.valid(), () -> "Unexpected issues: " + built.validation().issues());
        assertEquals(3, built.validation().profile().orElseThrow().usedExpansionSlots());

        // Unpack keeps index 0 = A100, index 1 = null (gap), index 2 = HBA
        UnpackedServerPlan unpacked = ServerBenchEngine.unpackServer(built.component(), lookup);
        assertEquals(id("gpu_vidia_a100"), unpacked.expansionSlots()[0]);
        assertNull(unpacked.expansionSlots()[1]);
        assertEquals(id("card_hba_sata_8"), unpacked.expansionSlots()[2]);
    }

    @Test
    void invalidCombinationsAreRejectedWithExpectedTranslationKeys() {
        HardwareLookup lookup = buildCatalog();

        // 1. Wrong CPU socket & DDR mismatch inside a blade node
        BladeSlotInput[] wrongBladeCpu = new BladeSlotInput[ServerBenchEngine.CPU_SLOT_COUNT];
        wrongBladeCpu[0] = BladeSlotInput.cpu(id("cpu_mbc_epyk_9654")); // mbc_g5 != exon_g5
        Identifier[] wrongBladeRam = new Identifier[ServerBenchEngine.RAM_SLOT_COUNT];
        wrongBladeRam[0] = id("ram_ddr4"); // ddr4 != ddr5
        AssembledBladeResult badBlade = ServerBenchEngine.assembleBlade(
                new BenchSnapshot(id("blade_node_e5"), null, wrongBladeCpu, wrongBladeRam,
                        new Identifier[ServerBenchEngine.EXP_SLOT_COUNT],
                        new DriveSlotInput[ServerBenchEngine.DRIVE_SLOT_COUNT]),
                lookup,
                ScalingSnapshot.DEFAULT
        );
        assertFalse(badBlade.valid());
        assertTrue(badBlade.summary().hasIssueKey("beyondstorage.validation.incompatible_cpu_socket"));
        assertTrue(badBlade.summary().hasIssueKey("beyondstorage.validation.incompatible_memory_type"));

        // 2. Direct RAM on blade backplane
        BladeSlotInput[] validBladeBay = new BladeSlotInput[ServerBenchEngine.CPU_SLOT_COUNT];
        validBladeBay[0] = BladeSlotInput.blade(
                id("blade_node_m5"),
                new BladeHardwareComponent(List.of(id("cpu_mbc_epyk_9654")), List.of(id("ram_ddr5")))
        );
        Identifier[] directRam = new Identifier[ServerBenchEngine.RAM_SLOT_COUNT];
        directRam[0] = id("ram_ddr5");
        AssembledServerResult badDirectRam = ServerBenchEngine.previewServer(
                new BenchSnapshot(id("chassis_4u_blade"), id("board_blade_backplane"), validBladeBay, directRam,
                        new Identifier[ServerBenchEngine.EXP_SLOT_COUNT],
                        new DriveSlotInput[ServerBenchEngine.DRIVE_SLOT_COUNT]),
                lookup,
                ScalingSnapshot.DEFAULT
        );
        assertFalse(badDirectRam.valid());
        assertTrue(badDirectRam.validation().hasIssueKey("beyondstorage.validation.blade_board_rejects_direct_ram"));

        // 3. max_per_server violation (two unique CPUs / two unique expansion cards)
        BladeSlotInput[] dupUniqueCpus = new BladeSlotInput[ServerBenchEngine.CPU_SLOT_COUNT];
        dupUniqueCpus[0] = BladeSlotInput.cpu(id("cpu_unique_test"));
        dupUniqueCpus[1] = BladeSlotInput.cpu(id("cpu_unique_test"));
        Identifier[] dupUniqueCards = new Identifier[ServerBenchEngine.EXP_SLOT_COUNT];
        dupUniqueCards[0] = id("card_eco_unique");
        dupUniqueCards[1] = id("card_eco_unique");
        Identifier[] okRam = new Identifier[ServerBenchEngine.RAM_SLOT_COUNT];
        okRam[0] = id("ram_ddr4");
        AssembledServerResult badMaxPerServer = ServerBenchEngine.previewServer(
                new BenchSnapshot(id("chassis_4u"), id("board_e4_ent"), dupUniqueCpus, okRam, dupUniqueCards,
                        new DriveSlotInput[ServerBenchEngine.DRIVE_SLOT_COUNT]),
                lookup,
                ScalingSnapshot.DEFAULT
        );
        assertFalse(badMaxPerServer.valid());
        assertTrue(badMaxPerServer.validation().hasIssueKey("beyondstorage.validation.max_per_server_exceeded"));

        // 4. min_chassis_u violation (2U board + 2U GPU inside 1U chassis)
        BladeSlotInput[] okCpu = new BladeSlotInput[ServerBenchEngine.CPU_SLOT_COUNT];
        okCpu[0] = BladeSlotInput.cpu(id("cpu_exon_plat_8280"));
        Identifier[] fhGpu = new Identifier[ServerBenchEngine.EXP_SLOT_COUNT];
        fhGpu[0] = id("gpu_vidia_a100");
        AssembledServerResult badHeight = ServerBenchEngine.previewServer(
                new BenchSnapshot(id("chassis_1u"), id("board_e4_ent"), okCpu, okRam, fhGpu,
                        new DriveSlotInput[ServerBenchEngine.DRIVE_SLOT_COUNT]),
                lookup,
                ScalingSnapshot.DEFAULT
        );
        assertFalse(badHeight.valid());
        assertTrue(badHeight.validation().hasIssueKey("beyondstorage.validation.min_chassis_u_violated"));
    }

    private static HardwareDefinition chassis(String path, int heightU, String tag, int maxBays, int maxExp, int frontSlots) {
        return new HardwareDefinition(
                id(path), "chassis",
                new HardwareDefinition.Compatibility(1, Optional.empty(), Optional.of(tag), Optional.empty(), List.of(),
                        Optional.empty(), Optional.empty(), 1, 0, 0),
                new HardwareDefinition.Slots(0, 0, 0, 0, maxBays, maxExp, 0, frontSlots, 0, 0, 0, 0, 0),
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(heightU, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, 10, 5, 5)
        );
    }

    private static HardwareDefinition frontModule(
            String path, int lffBays, int sffBays, int nvmeBays, int fe, int heat, int fanCoolingHu
    ) {
        return new HardwareDefinition(
                id(path), "front_module",
                HardwareDefinition.Compatibility.EMPTY,
                new HardwareDefinition.Slots(0, 0, 0, 0, 0, 0, 0, 0, 0, lffBays, sffBays, nvmeBays, 0),
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, heat, heat, 0, fanCoolingHu)
        );
    }

    private static HardwareDefinition board(
            String path, int minU, Optional<String> reqTag, List<String> sockets, String memType, String slotType,
            int cpuSockets, int ramSlots, int expSlots, int onboardBays, int maxGpus, int fe, int heat
    ) {
        return new HardwareDefinition(
                id(path), "board",
                new HardwareDefinition.Compatibility(minU, reqTag, Optional.empty(), Optional.empty(), sockets,
                        Optional.of(memType), Optional.of(slotType), 1, 0, maxGpus),
                new HardwareDefinition.Slots(cpuSockets, ramSlots, expSlots, onboardBays, 0, 0),
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, heat, heat)
        );
    }

    private static HardwareDefinition blade(
            String path, String socket, String memType, int cpuSockets, int ramSlots, int fe, int heat
    ) {
        return new HardwareDefinition(
                id(path), "blade",
                new HardwareDefinition.Compatibility(4, Optional.of("blade"), Optional.empty(), Optional.of(socket), List.of(),
                        Optional.of(memType), Optional.of("blade_bay"), 1, 0, 0),
                new HardwareDefinition.Slots(cpuSockets, ramSlots, 0, 0, 0, 0),
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, heat, heat)
        );
    }

    private static HardwareDefinition cpu(
            String path, String socket, int cores, int clockMhz, boolean highClock, int fe, int idle, int load, int maxPerServer
    ) {
        return new HardwareDefinition(
                id(path), "cpu",
                new HardwareDefinition.Compatibility(1, Optional.empty(), Optional.empty(), Optional.of(socket), List.of(),
                        Optional.empty(), Optional.empty(), 1, maxPerServer, 0),
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, cores, clockMhz, highClock, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, idle, load)
        );
    }

    private static HardwareDefinition ram(String path, String memType, long ramMb, int fe, int heat) {
        return new HardwareDefinition(
                id(path), "ram",
                new HardwareDefinition.Compatibility(1, Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                        Optional.of(memType), Optional.empty(), 1, 0, 0),
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, ramMb, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, heat, heat)
        );
    }

    private static HardwareDefinition gpu(
            String path, int minU, String slotType, int slotWidth, int batch, long gcu, long maxNodes, int fe, int idle, int load
    ) {
        return new HardwareDefinition(
                id(path), "gpu",
                new HardwareDefinition.Compatibility(minU, Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                        Optional.empty(), Optional.of(slotType), slotWidth, 0, 0),
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, batch, gcu, maxNodes, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, idle, load)
        );
    }

    private static HardwareDefinition card(
            String path, String slotType, int slotWidth, int minU, int addBays, int addBw, int fe, int heat, int maxPerServer
    ) {
        return new HardwareDefinition(
                id(path), "expansion_card",
                new HardwareDefinition.Compatibility(Math.max(1, minU), Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                        Optional.empty(), Optional.of(slotType), slotWidth, maxPerServer, 0),
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                new HardwareDefinition.Modifiers(addBays, addBw, 1.0, 1.0, 1.0, 1.0, 0.0, 1.0, 1.0),
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, heat, heat)
        );
    }

    private static HardwareDefinition storageCard(
            String path, String slotType, int lanesRequired,
            int addSataPorts, int addSasPorts, int addNvmeLanes, int addInternalNvmeBays,
            int fe, int heat, int maxPerServer
    ) {
        return new HardwareDefinition(
                id(path), "expansion_card",
                new HardwareDefinition.Compatibility(1, Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                        Optional.empty(), Optional.of(slotType), 1, maxPerServer, 0, lanesRequired, false),
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                new HardwareDefinition.Modifiers(0, 0, 1.0, 1.0, 1.0, 1.0, 0.0, 1.0, 1.0,
                        addSataPorts, addSasPorts, addNvmeLanes, addInternalNvmeBays),
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, heat, heat)
        );
    }

    private static HardwareDefinition drive(
            String path, String kind, String formFactor, String storageInterface,
            long capacity, int bwPerTick, int fe, int idle, int load
    ) {
        return new HardwareDefinition(
                id(path), "drive",
                new HardwareDefinition.Compatibility(1, Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                        Optional.empty(), Optional.empty(), 1, 0, 0, 0, false,
                        List.of(), List.of(), Optional.of(formFactor), Optional.of(storageInterface), false),
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.of(kind), capacity,
                        0, 0, 0, 0L, 0L, 0, 0, fe, idle, load, bwPerTick, 0)
        );
    }
}
