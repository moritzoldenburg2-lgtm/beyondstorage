package de.mts.beyondstorage.neoforge.hardware;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.AssembledServerResult;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchLayout;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchMode;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchSnapshot;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BladeSlotInput;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.DriveSlotInput;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.UnpackedServerPlan;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure FML-free JUnit 5 tests for {@link ServerBenchPersistenceLogic}, bezel slot gating,
 * and {@link ServerHardwareComponent} bezel Codec/StreamCodec/unpack roundtrips.
 */
class ServerBenchPersistenceAndBezelTest {
    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("beyondstorage", path);
    }

    private static HardwareLookup buildCatalog() {
        return HardwareLookup.ofDefinitions(List.of(
                chassis("chassis_2u", 2, "standard", 6, 2, 2),
                board("board_e4_ent", 2, Optional.empty(), List.of("lga3647"), "ddr4", "pcie_fh", 2, 8, 4, 4, 4, 80, 50),
                frontModule("front_blank", 0, 0, 0, 0, 0, 0),
                frontModule("front_fan", 0, 0, 0, 15, 0, 45),
                frontModule("front_bay_lff", 4, 0, 0, 5, 2, 0),
                blade("blade_node_e5", "exon_g5", "ddr5", 2, 8, 20, 15),
                cpu("cpu_exon_plat_8280", "lga3647", 28, 2_700, false, 120, 60, 110, 0),
                ram("ram_ddr4", "ddr4", 32_768L, 4, 2),
                drive("hdd_item_t1", "item", "lff", "sata", 65_536L, 8, 5, 1, 2)
        ));
    }

    @Test
    void persistenceLogicDoesNotReturnItemsAndRoundTripsAll103SlotsIncludingBezelAndFrontModules() {
        assertFalse(ServerBenchPersistenceLogic.returnsItemsOnMenuClose());
        assertEquals(103, ServerBenchPersistenceLogic.PERSISTED_SLOT_COUNT);
        assertEquals(98, ServerBenchEngine.TOTAL_BENCH_SLOTS);
        assertEquals(98, ServerBenchEngine.SLOT_BEZEL);
        assertEquals(99, ServerBenchEngine.SLOT_FRONT_START);
        assertEquals(4, ServerBenchEngine.FRONT_SLOT_COUNT);
        assertEquals(103, ServerBenchEngine.TOTAL_PERSISTED_SLOTS);

        List<String> slots = new ArrayList<>(ServerBenchPersistenceLogic.PERSISTED_SLOT_COUNT);
        for (int i = 0; i < ServerBenchPersistenceLogic.PERSISTED_SLOT_COUNT; i++) {
            slots.add("");
        }
        slots.set(ServerBenchEngine.SLOT_BASE, "chassis_2u");
        slots.set(ServerBenchEngine.SLOT_BOARD, "board_e4_ent");
        slots.set(ServerBenchEngine.SLOT_CPU_START, "cpu_exon_plat_8280");
        slots.set(ServerBenchEngine.SLOT_RAM_START, "ram_ddr4");
        slots.set(ServerBenchEngine.SLOT_DRIVE_START, "hdd_item_t1#77");
        slots.set(ServerBenchEngine.SLOT_BEZEL, "bezel_proline");
        slots.set(ServerBenchEngine.SLOT_FRONT_START, "front_bay_lff");
        slots.set(ServerBenchEngine.SLOT_FRONT_START + 3, "front_fan");

        List<String> drops = ServerBenchPersistenceLogic.collectDrops(slots, String::isEmpty);
        assertEquals(List.of(
                "chassis_2u",
                "board_e4_ent",
                "cpu_exon_plat_8280",
                "ram_ddr4",
                "hdd_item_t1#77",
                "bezel_proline",
                "front_bay_lff",
                "front_fan"
        ), drops);

        Map<Integer, String> encoded = ServerBenchPersistenceLogic.encodeSlots(slots, String::isEmpty);
        assertEquals(8, encoded.size());
        assertEquals("bezel_proline", encoded.get(ServerBenchEngine.SLOT_BEZEL));
        assertEquals("front_bay_lff", encoded.get(ServerBenchEngine.SLOT_FRONT_START));
        assertEquals("front_fan", encoded.get(ServerBenchEngine.SLOT_FRONT_START + 3));

        List<String> decoded = ServerBenchPersistenceLogic.decodeSlots(encoded, "");
        assertEquals(ServerBenchPersistenceLogic.PERSISTED_SLOT_COUNT, decoded.size());
        assertEquals(slots, decoded);
        assertEquals("bezel_proline", decoded.get(ServerBenchEngine.SLOT_BEZEL));
        assertEquals("front_bay_lff", decoded.get(ServerBenchEngine.SLOT_FRONT_START));
        assertEquals("", decoded.get(ServerBenchEngine.SLOT_FRONT_START + 1));
        assertEquals("front_fan", decoded.get(ServerBenchEngine.SLOT_FRONT_START + 3));
    }

    @Test
    void bezelSlotIsActiveOnlyInServerMode() {
        assertFalse(ServerBenchPersistenceLogic.isBezelSlotActive(BenchMode.NONE));
        assertTrue(ServerBenchPersistenceLogic.isBezelSlotActive(BenchMode.SERVER_MODE));
        assertFalse(ServerBenchPersistenceLogic.isBezelSlotActive(BenchMode.BLADE_MODE));

        HardwareLookup lookup = buildCatalog();

        assertFalse(BenchLayout.STANDBY.isBenchSlotActive(ServerBenchEngine.SLOT_BEZEL));

        BenchSnapshot serverSnap = new BenchSnapshot(
                id("chassis_2u"),
                null,
                new BladeSlotInput[ServerBenchEngine.CPU_SLOT_COUNT],
                new Identifier[ServerBenchEngine.RAM_SLOT_COUNT],
                new Identifier[ServerBenchEngine.EXP_SLOT_COUNT],
                new DriveSlotInput[ServerBenchEngine.DRIVE_SLOT_COUNT]
        );
        BenchLayout serverLayout = ServerBenchEngine.computeLayout(serverSnap, lookup);
        assertEquals(BenchMode.SERVER_MODE, serverLayout.mode());
        assertTrue(serverLayout.isBenchSlotActive(ServerBenchEngine.SLOT_BEZEL));
        assertTrue(serverLayout.isBenchSlotActive(ServerBenchEngine.SLOT_FRONT_START));
        assertTrue(serverLayout.isBenchSlotActive(ServerBenchEngine.SLOT_FRONT_START + 1));
        assertFalse(serverLayout.isBenchSlotActive(ServerBenchEngine.SLOT_FRONT_START + 2));

        BenchSnapshot bladeSnap = new BenchSnapshot(
                id("blade_node_e5"),
                null,
                new BladeSlotInput[ServerBenchEngine.CPU_SLOT_COUNT],
                new Identifier[ServerBenchEngine.RAM_SLOT_COUNT],
                new Identifier[ServerBenchEngine.EXP_SLOT_COUNT],
                new DriveSlotInput[ServerBenchEngine.DRIVE_SLOT_COUNT]
        );
        BenchLayout bladeLayout = ServerBenchEngine.computeLayout(bladeSnap, lookup);
        assertEquals(BenchMode.BLADE_MODE, bladeLayout.mode());
        assertFalse(bladeLayout.isBenchSlotActive(ServerBenchEngine.SLOT_BEZEL));
        assertFalse(bladeLayout.isBenchSlotActive(ServerBenchEngine.SLOT_FRONT_START));
    }

    @Test
    void serverHardwareComponentBezelFrontModulesAndPriorityRoundTripJsonAndStreamCodec() {
        Identifier bezelId = id("bezel_proline");
        ServerHardwareComponent original = new ServerHardwareComponent(
                id("chassis_2u"),
                id("board_e4_ent"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_plat_8280"))),
                List.of(id("ram_ddr4")),
                List.of(),
                List.of(),
                List.of(new ServerHardwareComponent.DriveRef(id("hdd_item_t1"), 77L)),
                Optional.of(bezelId),
                List.of(id("front_bay_lff"), Identifier.withDefaultNamespace("air")),
                -45
        );

        JsonElement json = ServerHardwareComponent.CODEC.encodeStart(JsonOps.INSTANCE, original).getOrThrow();
        ServerHardwareComponent fromJson = ServerHardwareComponent.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(original, fromJson);
        assertEquals(Optional.of(bezelId), fromJson.bezelId());
        assertEquals(77L, fromJson.drives().getFirst().partitionId());
        assertEquals(List.of(id("front_bay_lff"), Identifier.withDefaultNamespace("air")), fromJson.frontModules());
        assertEquals(-45, fromJson.storagePriority());

        // Priority clamping [-100..+100]
        assertEquals(-100, original.withStoragePriority(-999).storagePriority());
        assertEquals(100, original.withStoragePriority(999).storagePriority());

        ByteBuf buf = Unpooled.buffer();
        try {
            ServerHardwareComponent.STREAM_CODEC.encode(buf, original);
            ServerHardwareComponent fromBuf = ServerHardwareComponent.STREAM_CODEC.decode(buf);
            assertEquals(original, fromBuf);
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }
    }

    @Test
    void assembledServer2uAttachesBezelFrontModulesPriorityAndUnpacksWithoutBlankDupe() {
        HardwareLookup lookup = buildCatalog();
        AtomicLong nextPid = new AtomicLong(900L);

        BladeSlotInput[] cpus = new BladeSlotInput[ServerBenchEngine.CPU_SLOT_COUNT];
        cpus[0] = BladeSlotInput.cpu(id("cpu_exon_plat_8280"));

        Identifier[] rams = new Identifier[ServerBenchEngine.RAM_SLOT_COUNT];
        rams[0] = id("ram_ddr4");

        DriveSlotInput[] drives = new DriveSlotInput[ServerBenchEngine.DRIVE_SLOT_COUNT];
        drives[0] = new DriveSlotInput(id("hdd_item_t1"), 77L);

        // Leave front slot 1 empty -> must unpack as null (NO free front_blank dupe).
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
                75
        );

        AssembledServerResult built = ServerBenchEngine.assembleServer(snap, lookup, ScalingSnapshot.DEFAULT, nextPid::getAndIncrement);
        assertTrue(built.valid(), () -> "Unexpected issues: " + built.validation().issues());
        assertEquals(id("server_2u"), built.targetItemId());
        assertNotNull(built.component());
        assertEquals(900L, nextPid.get());
        assertEquals(75, built.component().storagePriority());

        Identifier bezelProline = id("bezel_proline");
        ServerHardwareComponent withBezel = ServerBenchEngine.attachBezel(built.component(), bezelProline);
        assertEquals(Optional.of(bezelProline), withBezel.bezelId());
        assertEquals(75, withBezel.storagePriority());

        // Non-bezel item IDs and null must normalize to Optional.empty()
        assertEquals(Optional.empty(), ServerBenchEngine.attachBezel(withBezel, id("ram_ddr4")).bezelId());
        assertEquals(Optional.empty(), ServerBenchEngine.attachBezel(withBezel, null).bezelId());
        assertEquals(Optional.empty(), ServerBenchEngine.bezelToMaterialize(built.component()));

        JsonElement json = ServerHardwareComponent.CODEC.encodeStart(JsonOps.INSTANCE, withBezel).getOrThrow();
        ServerHardwareComponent decoded = ServerHardwareComponent.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();

        UnpackedServerPlan unpacked = ServerBenchEngine.unpackServer(decoded, lookup);
        assertEquals(id("chassis_2u"), unpacked.chassisId());
        assertEquals(id("board_e4_ent"), unpacked.boardId());
        assertEquals(77L, unpacked.driveSlots()[0].partitionId());
        assertEquals(id("front_bay_lff"), unpacked.frontSlots()[0]);
        assertTrue(unpacked.frontSlots()[1] == null, "Empty front slot must unpack as null without front_blank dupe");
        assertEquals(75, unpacked.storagePriority());
        assertEquals(Optional.of(bezelProline), ServerBenchEngine.bezelToMaterialize(decoded));
    }

    @Test
    void legacyJsonWithoutBezelFrontModulesOrPriorityDecodesToDefaults() {
        ServerHardwareComponent withoutOptionalFields = new ServerHardwareComponent(
                id("chassis_2u"),
                id("board_e4_ent"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_plat_8280"))),
                List.of(id("ram_ddr4")),
                List.of(),
                List.of(),
                List.of(new ServerHardwareComponent.DriveRef(id("hdd_item_t1"), 77L))
        );

        JsonObject obj = ServerHardwareComponent.CODEC.encodeStart(JsonOps.INSTANCE, withoutOptionalFields)
                .getOrThrow()
                .getAsJsonObject();
        obj.remove("bezel_id");
        obj.remove("front_modules");
        obj.remove("storage_priority");

        ServerHardwareComponent decoded = ServerHardwareComponent.CODEC.parse(JsonOps.INSTANCE, obj).getOrThrow();
        assertEquals(Optional.empty(), decoded.bezelId());
        assertEquals(List.of(), decoded.frontModules());
        assertEquals(0, decoded.storagePriority());
        assertEquals(withoutOptionalFields, decoded);
        assertEquals(Optional.empty(), ServerBenchEngine.bezelToMaterialize(decoded));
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
