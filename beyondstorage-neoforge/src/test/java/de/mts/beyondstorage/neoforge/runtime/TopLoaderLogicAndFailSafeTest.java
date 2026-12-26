package de.mts.beyondstorage.neoforge.runtime;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import de.mts.beyondstorage.core.compute.ComputeProfile;
import de.mts.beyondstorage.core.rack.RackModuleKind;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.neoforge.block.TopLoaderGeometry;
import de.mts.beyondstorage.neoforge.block.TopLoaderLogic;
import de.mts.beyondstorage.neoforge.blockentity.TopLoaderRenderState;
import de.mts.beyondstorage.neoforge.component.RackContentsComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless JUnit 5 verification of Phase 3.0B1-B Top-Loader port gating, drive filtering,
 * stable {@code bayIndex} / {@code partitionId} preservation, {@code +25%} open-drawer heat
 * penalty lifecycle, and atomic fail-safe codec/record purity.
 */
class TopLoaderLogicAndFailSafeTest {
    private static HardwareLookup lookup;

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("beyondstorage", path);
    }

    @BeforeAll
    static void loadHardwareLookup() throws IOException {
        Path hwDir = Path.of("src/generated/resources/data/beyondstorage/beyondstorage/hardware");
        List<HardwareDefinition> defs = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(hwDir)) {
            for (Path file : stream.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                JsonObject json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                defs.add(HardwareDefinition.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
            }
        }
        lookup = HardwareLookup.ofDefinitions(defs);
    }

    private static ServerHardwareComponent cluster(List<Identifier> cards, List<ServerHardwareComponent.DriveRef> drives) {
        return new ServerHardwareComponent(
                id("chassis_4u_storage_cluster"),
                id("board_storage_backplane"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_plat_8280"))),
                List.of(id("ram_ddr4"), id("ram_ddr5")),
                List.of(),
                cards,
                drives,
                Optional.empty(),
                Collections.nCopies(4, id("front_fan")),
                0
        );
    }

    @Test
    void portBudgetGatesBare12AndCapsDualSas32At60() {
        ServerHardwareComponent bare = cluster(List.of(), List.of());
        TopLoaderLogic.TopLoaderPortBudget bareBudget =
                TopLoaderLogic.computeTopLoaderPortBudget(bare, lookup);
        assertEquals(12, bareBudget.activeSataSasPorts(), "Bare storage backplane must address exactly 12 onboard ports");
        assertNull(TopLoaderLogic.validateTopLoaderDriveInsert(bareBudget, 0, id("hdd_item_t1"), lookup));
        assertNull(TopLoaderLogic.validateTopLoaderDriveInsert(bareBudget, 11, id("hdd_item_t1"), lookup));
        assertEquals(
                "beyondstorage.ui.toploader.msg_no_port",
                TopLoaderLogic.validateTopLoaderDriveInsert(bareBudget, 12, id("hdd_item_t1"), lookup)
        );
        assertEquals(
                "beyondstorage.ui.toploader.msg_no_port",
                TopLoaderLogic.validateTopLoaderDriveInsert(bareBudget, 59, id("hdd_item_t1"), lookup)
        );

        ServerHardwareComponent max = cluster(List.of(id("card_hba_sas_32"), id("card_hba_sas_32")), List.of());
        TopLoaderLogic.TopLoaderPortBudget maxBudget =
                TopLoaderLogic.computeTopLoaderPortBudget(max, lookup);
        assertEquals(TopLoaderGeometry.BAY_COUNT, maxBudget.activeSataSasPorts(),
                "2x SAS-32 HBA + 12 onboard must cap at 60 top-loader bays");
        assertNull(TopLoaderLogic.validateTopLoaderDriveInsert(maxBudget, 59, id("sas_ssd_item_t3"), lookup));
    }

    @Test
    void rejectsNvmeAndSasWhenSasPortsExhausted() {
        ServerHardwareComponent bare = cluster(List.of(), List.of());
        TopLoaderLogic.TopLoaderPortBudget bareBudget =
                TopLoaderLogic.computeTopLoaderPortBudget(bare, lookup);
        assertEquals(
                "beyondstorage.ui.toploader.msg_nvme_rejected",
                TopLoaderLogic.validateTopLoaderDriveInsert(bareBudget, 0, id("nvme_item_t1"), lookup)
        );
        assertEquals(
                "beyondstorage.ui.toploader.msg_nvme_rejected",
                TopLoaderLogic.validateTopLoaderDriveInsert(bareBudget, 0, id("nvme_fluid_t3"), lookup)
        );
        assertEquals(
                "beyondstorage.ui.toploader.msg_invalid_drive",
                TopLoaderLogic.validateTopLoaderDriveInsert(bareBudget, 0, id("ram_ddr5"), lookup)
        );

        TopLoaderLogic.TopLoaderPortBudget sasExhausted =
                new TopLoaderLogic.TopLoaderPortBudget(20, 8, 8);
        assertEquals(
                "beyondstorage.ui.toploader.msg_sas_port_required",
                TopLoaderLogic.validateTopLoaderDriveInsert(sasExhausted, 10, id("sas_ssd_item_t1"), lookup)
        );
        assertEquals(
                "beyondstorage.ui.toploader.msg_sas_port_required",
                TopLoaderLogic.validateTopLoaderDriveInsert(sasExhausted, 10, id("sas_ssd_fluid_t2"), lookup)
        );
        assertNull(TopLoaderLogic.validateTopLoaderDriveInsert(sasExhausted, 10, id("sata_ssd_item_t2"), lookup));
        assertNull(TopLoaderLogic.validateTopLoaderDriveInsert(sasExhausted, 10, id("hdd_item_t4"), lookup));
    }

    @Test
    void preservesPartitionIdsAndStableBayIndicesAndNormalizesLegacy() {
        List<ServerHardwareComponent.DriveRef> mixed = List.of(
                new ServerHardwareComponent.DriveRef(id("hdd_item_t2"), 101L, 7),
                new ServerHardwareComponent.DriveRef(id("sata_ssd_fluid_t1"), 202L, -1),
                new ServerHardwareComponent.DriveRef(id("sas_ssd_item_t3"), 303L, 0),
                new ServerHardwareComponent.DriveRef(id("hdd_fluid_t6"), 404L, 7)
        );
        List<ServerHardwareComponent.DriveRef> normalized = TopLoaderLogic.normalizeDriveBayIndices(mixed);
        assertEquals(4, normalized.size());

        assertEquals(101L, normalized.get(0).partitionId());
        assertEquals(7, normalized.get(0).bayIndex());
        assertEquals(303L, normalized.get(2).partitionId());
        assertEquals(0, normalized.get(2).bayIndex());

        assertEquals(202L, normalized.get(1).partitionId());
        assertEquals(1, normalized.get(1).bayIndex());
        assertEquals(404L, normalized.get(3).partitionId());
        assertEquals(2, normalized.get(3).bayIndex());

        ServerHardwareComponent hw = cluster(List.of(id("card_hba_sas_16")), normalized);
        TopLoaderRenderState rs = TopLoaderLogic.buildTopLoaderRenderState(4, true, hw, lookup);
        assertEquals(4, rs.baseU());
        assertTrue(rs.powered());
        assertFalse(rs.animating());
        assertEquals(TopLoaderRenderState.DRIVE_SAS_ITEM, rs.driveKindAt(0));
        assertEquals(3, rs.tierAt(0));
        assertEquals(TopLoaderRenderState.DRIVE_SATA_FLUID, rs.driveKindAt(1));
        assertEquals(1, rs.tierAt(1));
        assertEquals(TopLoaderRenderState.DRIVE_HDD_FLUID, rs.driveKindAt(2));
        assertEquals(6, rs.tierAt(2));
        assertEquals(TopLoaderRenderState.DRIVE_HDD_ITEM, rs.driveKindAt(7));
        assertEquals(2, rs.tierAt(7));
        assertEquals(TopLoaderRenderState.DRIVE_EMPTY, rs.driveKindAt(3));
    }

    @Test
    void openDrawerApplies25PercentHeatPenaltyAndClearsCleanly() {
        RackState rack = new RackState(1L);
        RackModuleSpec server = new RackModuleSpec(
                42L,
                RackModuleKind.SERVER,
                ServerFrontVariant.STORAGE,
                4,
                0,
                1,
                0,
                100,
                200,
                0,
                40,
                0L,
                0L,
                new long[0],
                ComputeProfile.NONE,
                0,
                0,
                0,
                0L,
                true
        );
        assertTrue(rack.place(4, server));

        assertEquals(100, rack.getCurrentHeatHu(null, 0));
        rack.setOpenDrawerBaseU(4);
        assertEquals(4, rack.getOpenDrawerBaseU());
        assertEquals(125, rack.getCurrentHeatHu(null, 0), "Open drawer must add +25% heat penalty");

        rack.clearOpenDrawer();
        assertEquals(-1, rack.getOpenDrawerBaseU());
        assertEquals(100, rack.getCurrentHeatHu(null, 0), "Closing drawer must restore baseline heat");

        rack.setOpenDrawerBaseU(4);
        assertEquals(125, rack.getCurrentHeatHu(null, 0));
        assertNotNull(rack.removeAt(4));
        assertEquals(-1, rack.getOpenDrawerBaseU(), "Removing open server module must auto-clear openDrawerBaseU");
        assertEquals(0, rack.getCurrentHeatHu(null, 0));
    }

    @Test
    void atomicFailSafeCodecsNeverPersistDrawerOpenFlag() {
        ServerHardwareComponent hw = cluster(List.of(id("card_hba_sas_16")), List.of());
        String hwJson = ServerHardwareComponent.CODEC.encodeStart(JsonOps.INSTANCE, hw)
                .getOrThrow()
                .toString();
        assertFalse(hwJson.contains("drawerOpen"), "ServerHardwareComponent.CODEC must not persist drawerOpen");
        assertFalse(hwJson.contains("drawer_open"), "ServerHardwareComponent.CODEC must not persist drawer_open");

        // Inspect record components via reflection so BuiltInRegistries / ItemStackTemplate.<clinit> are not triggered.
        for (RecordComponent rc : RackContentsComponent.class.getRecordComponents()) {
            assertFalse(rc.getName().toLowerCase().contains("drawer"),
                    "RackContentsComponent must never persist drawer state: " + rc.getName());
        }
        for (RecordComponent rc : RackContentsComponent.RackSlotEntry.class.getRecordComponents()) {
            assertFalse(rc.getName().toLowerCase().contains("drawer"),
                    "RackContentsComponent.RackSlotEntry must never persist drawer state: " + rc.getName());
        }
    }
}
