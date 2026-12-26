package de.mts.beyondstorage.neoforge.runtime;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.rack.RackModuleKind;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.neoforge.blockentity.RackRenderState;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless JUnit 5 verification for {@link RackDirectInteractionService} and
 * {@link RackRenderState}: exact placement, multi-U extraction at any hit row, UPS energy
 * retention, lossless server partition unmount/remount, Creative duplicate-{@code partitionId}
 * cloning safety, and Codec roundtrip.
 */
class RackDirectInteractionLogicTest {
    private static final Path HW_DIR = Path.of("src/generated/resources/data/beyondstorage/beyondstorage/hardware");

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("beyondstorage", path);
    }

    private static HardwareLookup loadHardwareLookup() throws IOException {
        List<HardwareDefinition> defs = new ArrayList<>();
        try (Stream<Path> s = Files.walk(HW_DIR)) {
            for (Path p : s.filter(Files::isRegularFile).filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                String text = Files.readString(p, StandardCharsets.UTF_8);
                defs.add(HardwareDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(text).getAsJsonObject())
                        .getOrThrow(IllegalStateException::new));
            }
        }
        return HardwareLookup.ofDefinitions(defs);
    }

    @Test
    void multiUExtractAtIntermediateRowRemovesFullSpanAndPreservesEnergyStored() throws IOException {
        HardwareLookup lookup = loadHardwareLookup();
        NetworkTopologyService topo = new NetworkTopologyService();
        NodePos pos = new NodePos("minecraft:overworld", 0, 64, 0);
        RackState rack = new RackState(topo.allocateRackId());
        ManagedNetwork net = topo.onNodePlaced(pos, true, rack, new EmptyTopologyAccess());

        RackDirectInteractionService.ModuleData[] localSlots =
                new RackDirectInteractionService.ModuleData[CoreConstants.RACK_UNITS];
        int[] localHeights = new int[CoreConstants.RACK_UNITS];
        long[] localIds = new long[CoreConstants.RACK_UNITS];

        // Place 4U UPS at U0..U3 with 12_000_000 FE stored.
        RackDirectInteractionService.ModuleData upsData =
                new RackDirectInteractionService.ModuleData(id("power_module_4u"), null, 12_000_000L);
        RackDirectInteractionService.InsertOutcome ins = RackDirectInteractionService.insertModule(
                topo, net, rack, upsData, 0, true, lookup, ScalingSnapshot.DEFAULT,
                localSlots, localHeights, localIds
        );
        assertTrue(ins.success());
        assertEquals(0, ins.placedBaseU());
        assertEquals(4, ins.heightU());
        assertEquals(RackState.spanMask(0, 4), rack.getOccupiedMask());
        assertEquals(12_000_000L, net.getState().getPowerGrid().getStoredFe());

        // Hit intermediate row U2 -> must remove the entire U0..U3 span and preserve 12 MFE.
        RackDirectInteractionService.ExtractOutcome ext = RackDirectInteractionService.extractModuleAt(
                topo, net, rack, 2, localSlots, localHeights, localIds
        );
        assertTrue(ext.success());
        assertEquals(0, ext.removedBaseU());
        assertEquals(4, ext.heightU());
        assertEquals(0, rack.getOccupiedMask());
        assertNotNull(ext.extractedModuleData());
        assertEquals(12_000_000L, ext.extractedModuleData().energyStoredFe());
        assertEquals(0L, net.getState().getPowerGrid().getStoredFe());
    }

    @Test
    void serverExtractPreservesPartitionDataAndCreativeDuplicateClonesNewPartitionId() throws IOException {
        HardwareLookup lookup = loadHardwareLookup();
        NetworkTopologyService topo = new NetworkTopologyService();
        NodePos posA = new NodePos("minecraft:overworld", 0, 64, 0);
        NodePos posB = new NodePos("minecraft:overworld", 10, 64, 0);
        RackState rackA = new RackState(topo.allocateRackId());
        RackState rackB = new RackState(topo.allocateRackId());
        ManagedNetwork netA = topo.onNodePlaced(posA, true, rackA, new EmptyTopologyAccess());
        ManagedNetwork netB = topo.onNodePlaced(posB, true, rackB, new EmptyTopologyAccess());

        RackDirectInteractionService.ModuleData[] slotsA =
                new RackDirectInteractionService.ModuleData[CoreConstants.RACK_UNITS];
        int[] heightsA = new int[CoreConstants.RACK_UNITS];
        long[] idsA = new long[CoreConstants.RACK_UNITS];
        RackDirectInteractionService.ModuleData[] slotsB =
                new RackDirectInteractionService.ModuleData[CoreConstants.RACK_UNITS];
        int[] heightsB = new int[CoreConstants.RACK_UNITS];
        long[] idsB = new long[CoreConstants.RACK_UNITS];

        ServerHardwareComponent serverHw = new ServerHardwareComponent(
                id("chassis_1u"),
                id("board_e1_entry"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_5160"))),
                List.of(id("ram_ddr1")),
                List.of(id("gpu_vidia_t4")),
                List.of(),
                List.of(new ServerHardwareComponent.DriveRef(id("hdd_item_t1"), 0L)),
                Optional.empty(),
                List.of(id("front_bay_lff")),
                0
        );
        RackDirectInteractionService.ModuleData serverData =
                new RackDirectInteractionService.ModuleData(id("server_1u"), serverHw, 0L);

        // Insert into Rack A at U10 -> allocates partitionId.
        RackDirectInteractionService.InsertOutcome insA = RackDirectInteractionService.insertModule(
                topo, netA, rackA, serverData, 10, true, lookup, ScalingSnapshot.DEFAULT,
                slotsA, heightsA, idsA
        );
        assertTrue(insA.success());
        assertEquals(10, insA.placedBaseU());
        long originalPid = insA.storedModuleData().serverHardware().drives().getFirst().partitionId();
        assertTrue(originalPid > 0L);

        // Put real data in that partition.
        long ironKey = ResourceKey.pack(ResourceKind.ITEM, 1L);
        StoragePartition part = topo.getPartition(originalPid);
        assertNotNull(part);
        assertEquals(128L, part.insert(ironKey, 128L, false));
        assertEquals(128L, netA.getState().getStoragePool().getAmount(ironKey));

        // Creative-copy the EXACT same server module (same originalPid) into Rack B -> MUST clone a new partitionId!
        RackDirectInteractionService.InsertOutcome insBCreative = RackDirectInteractionService.insertModule(
                topo, netB, rackB, insA.storedModuleData(), 4, true, lookup, ScalingSnapshot.DEFAULT,
                slotsB, heightsB, idsB
        );
        assertTrue(insBCreative.success());
        long clonedPid = insBCreative.storedModuleData().serverHardware().drives().getFirst().partitionId();
        assertNotEquals(originalPid, clonedPid, "Creative duplicate must allocate a distinct partitionId");
        assertEquals(0L, netB.getState().getStoragePool().getAmount(ironKey));

        // Survival extract from Rack A -> unmounts partition without deleting stored data.
        RackDirectInteractionService.ExtractOutcome extA = RackDirectInteractionService.extractModuleAt(
                topo, netA, rackA, 10, slotsA, heightsA, idsA
        );
        assertTrue(extA.success());
        assertEquals(originalPid, extA.extractedModuleData().serverHardware().drives().getFirst().partitionId());
        assertEquals(0L, netA.getState().getStoragePool().getAmount(ironKey));
        assertEquals(128L, topo.getPartition(originalPid).getAmount(ironKey));

        // Re-insert into Rack A at U14 -> data immediately returns!
        RackDirectInteractionService.InsertOutcome reIns = RackDirectInteractionService.insertModule(
                topo, netA, rackA, extA.extractedModuleData(), 14, true, lookup, ScalingSnapshot.DEFAULT,
                slotsA, heightsA, idsA
        );
        assertTrue(reIns.success());
        assertEquals(14, reIns.placedBaseU());
        assertEquals(128L, netA.getState().getStoragePool().getAmount(ironKey));
    }

    @Test
    void rackRenderStateBuildsAccurateVisualsAndRoundTripsCodec() {
        RackRenderState original = new RackRenderState(
                List.of(
                        new RackRenderState.SlotVisual(0, 4, RackModuleKind.POWER, ServerFrontVariant.NONE,
                                RackRenderState.SWITCH_NONE, 0xFF94A3B8, RackRenderState.LED_EMERALD, 0.73f),
                        new RackRenderState.SlotVisual(4, 1, RackModuleKind.SWITCH, ServerFrontVariant.NONE,
                                RackRenderState.SWITCH_B, 0xFF06B6D4, RackRenderState.LED_CYAN, 0.0f),
                        new RackRenderState.SlotVisual(5, 2, RackModuleKind.COOLING, ServerFrontVariant.NONE,
                                RackRenderState.SWITCH_NONE, 0xFF94A3B8, RackRenderState.LED_CYAN, 0.0f)
                ),
                true,
                false,
                4
        );

        var encoded = RackRenderState.CODEC.encodeStart(JsonOps.INSTANCE, original).getOrThrow();
        RackRenderState decoded = RackRenderState.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow();
        assertEquals(original, decoded);
        assertEquals(RackState.spanMask(0, 7), decoded.occupiedMask());
        assertNotNull(decoded.findSlotAtU(2));
        assertEquals(0, decoded.findSlotAtU(2).baseU());
        assertEquals(4, decoded.findSlotAtU(4).baseU());
        assertFalse(decoded.throttled());
        // Quantized fillRatio must snap to 1/16 steps.
        assertEquals(Math.round(0.73f * 16.0f) / 16.0f, decoded.findSlotAtU(0).fillRatio());
    }

    private static final class EmptyTopologyAccess implements TopologyGraphAccess {
        @Override
        public boolean isNetworkNode(NodePos pos) {
            return false;
        }

        @Override
        public boolean isServerRack(NodePos pos) {
            return false;
        }

        @Override
        public net.minecraft.core.Direction getRackFacing(NodePos pos) {
            return null;
        }

        @Override
        public boolean rackHasCoolingTower(NodePos pos) {
            return false;
        }
    }
}
