package de.mts.beyondstorage.neoforge.runtime;

import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.neoforge.blockentity.RackRenderState;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.hardware.BezelCatalog;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless regression tests proving bezels survive Creative partition-id sanitization,
 * multi-server rack render-state building, and {@link ServerBenchEngine} roundtrips.
 */
class MultiServerBezelRegressionTest {
    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("beyondstorage", path);
    }

    private static ServerHardwareComponent serverWithBezel(Optional<Identifier> bezelId) {
        return new ServerHardwareComponent(
                id("chassis_2u"),
                id("board_e2_std"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_e2"))),
                List.of(id("ram_ddr2")),
                List.of(),
                List.of(),
                List.of(new ServerHardwareComponent.DriveRef(id("item_drive_t1"), 11L)),
                bezelId
        );
    }

    @Test
    void withDrivesPreservesBezelId() {
        Identifier bezel = id("bezel_supermicro");
        ServerHardwareComponent original = serverWithBezel(Optional.of(bezel));
        ServerHardwareComponent cloned = original.withDrives(List.of(
                new ServerHardwareComponent.DriveRef(id("item_drive_t1"), 99L)
        ));
        assertEquals(Optional.of(bezel), cloned.bezelId());
        assertEquals(99L, cloned.drives().getFirst().partitionId());
    }

    @Test
    void multiServerRackRendersDistinctBezelPerSlot() {
        RackState rack = new RackState(1L);
        rack.place(0, RackModuleSpec.server(1L, ServerFrontVariant.STORAGE, 1, 1, 20, 100, 50));
        rack.place(1, RackModuleSpec.server(2L, ServerFrontVariant.STORAGE, 2, 1, 25, 120, 60));
        rack.place(3, RackModuleSpec.server(3L, ServerFrontVariant.COMPUTE, 1, 1, 20, 100, 50));
        rack.place(4, RackModuleSpec.server(4L, ServerFrontVariant.STORAGE, 1, 1, 20, 100, 50));

        ManagedNetwork net = new ManagedNetwork(new NetworkState(10L));
        net.getState().addRack(rack);

        RackDirectInteractionService.ModuleData[] modules = new RackDirectInteractionService.ModuleData[16];
        modules[0] = new RackDirectInteractionService.ModuleData(id("server_1u"), serverWithBezel(Optional.of(id("bezel_proline"))), 0L);
        modules[1] = new RackDirectInteractionService.ModuleData(id("server_2u"), serverWithBezel(Optional.of(id("bezel_supermicro"))), 0L);
        modules[3] = new RackDirectInteractionService.ModuleData(id("server_1u"), serverWithBezel(Optional.of(id("bezel_apple_xserve"))), 0L);
        modules[4] = new RackDirectInteractionService.ModuleData(id("server_1u"), serverWithBezel(Optional.empty()), 0L);

        int[] heights = new int[16];
        heights[0] = 1;
        heights[1] = 2;
        heights[3] = 1;
        heights[4] = 1;

        RackRenderState state = RackDirectInteractionService.buildRackRenderState(net, rack, modules, heights, 0);
        assertEquals(4, state.slots().size());

        assertEquals(BezelCatalog.PROLINE, state.findSlotAtU(0).bezelKind());
        assertEquals(BezelCatalog.SUPERMICRO, state.findSlotAtU(1).bezelKind());
        assertEquals(BezelCatalog.APPLE_XSERVE, state.findSlotAtU(3).bezelKind());
        assertEquals(BezelCatalog.NONE, state.findSlotAtU(4).bezelKind());
    }

    @Test
    void serverBenchEvaluatePreservesBezelId() {
        Identifier chassisId = id("chassis_1u");
        Identifier boardId = id("board_e1_entry");
        Identifier cpuId = id("cpu_exon_e1");
        Identifier bezelId = id("bezel_ibm_power");

        HardwareLookup lookup = HardwareLookup.ofDefinitions(List.of(
                new HardwareDefinition(
                        chassisId, "chassis",
                        new HardwareDefinition.Compatibility(1, Optional.of("standard"), Optional.empty(), Optional.empty(),
                                List.of(), Optional.empty(), Optional.empty(), 1, 0, 0),
                        new HardwareDefinition.Slots(0, 0, 2, 1, 0, 0),
                        HardwareDefinition.Synergy.DEFAULT,
                        HardwareDefinition.Modifiers.DEFAULT,
                        new HardwareDefinition.Stats(1, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                                0, 0, 0, 0L, 0L, 0, 0, 0, 0, 0)
                ),
                new HardwareDefinition(
                        boardId, "board",
                        new HardwareDefinition.Compatibility(1, Optional.empty(), Optional.of("standard"), Optional.of("lga_e1"),
                                List.of(), Optional.of("ddr1"), Optional.of("pcie_lp"), 1, 0, 0),
                        new HardwareDefinition.Slots(1, 4, 2, 1, 2, 16),
                        HardwareDefinition.Synergy.DEFAULT,
                        HardwareDefinition.Modifiers.DEFAULT,
                        new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                                0, 0, 0, 0L, 0L, 0, 0, 10, 5, 5)
                ),
                new HardwareDefinition(
                        cpuId, "cpu",
                        new HardwareDefinition.Compatibility(1, Optional.empty(), Optional.empty(), Optional.of("lga_e1"),
                                List.of(), Optional.empty(), Optional.empty(), 1, 0, 0),
                        HardwareDefinition.Slots.EMPTY,
                        HardwareDefinition.Synergy.DEFAULT,
                        HardwareDefinition.Modifiers.DEFAULT,
                        new HardwareDefinition.Stats(0, 4, 2_400, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                                0, 0, 0, 0L, 0L, 0, 0, 40, 20, 40)
                )
        ));

        ServerBenchEngine.BladeSlotInput[] cpus = new ServerBenchEngine.BladeSlotInput[ServerBenchEngine.CPU_SLOT_COUNT];
        cpus[0] = ServerBenchEngine.BladeSlotInput.cpu(cpuId);
        ServerBenchEngine.BenchSnapshot snapshot = new ServerBenchEngine.BenchSnapshot(
                chassisId,
                boardId,
                cpus,
                new Identifier[ServerBenchEngine.RAM_SLOT_COUNT],
                new Identifier[ServerBenchEngine.EXP_SLOT_COUNT],
                new ServerBenchEngine.DriveSlotInput[ServerBenchEngine.DRIVE_SLOT_COUNT],
                Optional.of(bezelId)
        );
        ServerBenchEngine.AssembledServerResult eval = ServerBenchEngine.previewServer(snapshot, lookup, ScalingSnapshot.DEFAULT);
        assertTrue(eval.valid(), () -> "Expected valid server: " + eval.validation().issues());
        assertNotNull(eval.component());
        assertEquals(Optional.of(bezelId), eval.component().bezelId());
    }
}
