package de.mts.beyondstorage.neoforge.hsm;

import com.mojang.serialization.JsonOps;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.rack.RackModuleKind;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.core.rack.ServerIdentity;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary;
import de.mts.beyondstorage.core.storage.hsm.StorageLayerRole;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint;
import de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.QuickSelect;
import de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.SortMode;
import de.mts.beyondstorage.neoforge.network.terminal.BulkAssignStorageTierPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload.ServerNodeView;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies HOTFIX-02 server custom naming persistence, {@link BulkAssignStorageTierPayload}
 * wire round-trip, batch bulk assignment of 20 HDD servers to COLD + Volume 1, and
 * {@link HsmTreeFilterAndSort} search/sort/quick-select/Shift+Click range selection.
 */
final class TreeBulkAssignmentAndNamingTest {
    @Test
    void serverIdentitySanitizesMax28CharsAndFormatsShortIds() {
        assertEquals("NVMe-Cache-01", ServerIdentity.sanitizeCustomName("  NVMe-Cache-01  "));
        String longName = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
        assertEquals(ServerIdentity.MAX_CUSTOM_NAME_LENGTH, ServerIdentity.sanitizeCustomName(longName).length());
        assertEquals("R1-U14", ServerIdentity.formatShortServerId(1L, 14, 99L));
        assertEquals("S-07", ServerIdentity.formatShortServerId(0L, 0, 7L));
    }

    @Test
    void customNamePersistsAcrossHardwareComponentCodecAndBlueprint() {
        Identifier chassis = Identifier.fromNamespaceAndPath("beyondstorage", "chassis_1u");
        Identifier board = Identifier.fromNamespaceAndPath("beyondstorage", "board_e2_std");
        Identifier cpu = Identifier.fromNamespaceAndPath("beyondstorage", "cpu_exon_e2");
        Identifier ram = Identifier.fromNamespaceAndPath("beyondstorage", "ram_ddr2_8g");
        Identifier drive = Identifier.fromNamespaceAndPath("beyondstorage", "nvme_item_t1");

        ServerHardwareComponent hw = new ServerHardwareComponent(
                chassis,
                board,
                List.of(new ServerHardwareComponent.InstalledBlade(cpu, Optional.empty())),
                List.of(ram),
                List.of(),
                List.of(),
                List.of(new ServerHardwareComponent.DriveRef(drive, 10L)),
                Optional.empty(),
                List.of(),
                10,
                "NVMe-Cache-01"
        );

        var encoded = ServerHardwareComponent.CODEC.encodeStart(JsonOps.INSTANCE, hw).getOrThrow();
        ServerHardwareComponent decoded = ServerHardwareComponent.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow();
        assertEquals("NVMe-Cache-01", decoded.customName());

        // Preserved across copy helpers
        assertEquals("NVMe-Cache-01", decoded.withStoragePriority(50).customName());
        assertEquals("NVMe-Cache-01", decoded.withBezel(Optional.empty()).customName());
        assertEquals("Renamed-02", decoded.withCustomName("Renamed-02").customName());

        // Preserved across ServerBlueprint round-trip
        ServerBlueprint bp = ServerBlueprint.fromHardwareComponent(UUID.randomUUID(), "Cache-BP", decoded);
        assertEquals("NVMe-Cache-01", bp.customServerName());
        var bpJson = ServerBlueprint.CODEC.encodeStart(JsonOps.INSTANCE, bp).getOrThrow();
        ServerBlueprint bpDecoded = ServerBlueprint.CODEC.parse(JsonOps.INSTANCE, bpJson).getOrThrow();
        assertEquals("NVMe-Cache-01", bpDecoded.customServerName());
    }

    @Test
    void bulkAssignPayloadRoundTripsCleanly() {
        long[] ids = {101L, 102L, 103L, 200L};
        BulkAssignStorageTierPayload original = BulkAssignStorageTierPayload.setRoleAndVolume(
                ids, StorageLayerRole.COLD_BULK.code(), 2
        );
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            BulkAssignStorageTierPayload.encode(buf, original);
            BulkAssignStorageTierPayload decoded = BulkAssignStorageTierPayload.decode(buf);
            assertEquals(BulkAssignStorageTierPayload.OP_SET_ROLE_AND_VOLUME, decoded.operation());
            assertEquals(StorageLayerRole.COLD_BULK.code(), decoded.roleCode());
            assertEquals(2, decoded.targetVolumeId());
            assertArrayEquals(ids, decoded.serverModuleIds());
        } finally {
            buf.release();
        }
    }

    @Test
    void bulkAssigns20HddServersToColdAndVolume1InSingleBatch() {
        NetworkState network = new NetworkState(1L);
        HsmNetworkController controller = new HsmNetworkController();
        int vol1 = controller.createVolume("Archive-Pool");
        assertEquals(1, vol1);

        long[] hddServerIds = new long[20];
        for (int i = 0; i < 20; i++) {
            RackState rack = new RackState(i + 1L);
            long srvId = 1000L + i;
            long pid = 5000L + i;
            hddServerIds[i] = srvId;

            StoragePartition part = new StoragePartition(pid, ResourceKind.ITEM, 100_000L, 1, 2, srvId, 0);
            network.getStoragePool().mount(part);

            RackModuleSpec srv = RackModuleSpec.server(
                    srvId, ServerFrontVariant.STORAGE, 1, 1, 2, 10, 10, pid
            ).withCustomName("HDD-Bulk-" + i);
            assertTrue(rack.place(0, srv));
            network.addRack(rack);
        }

        int changed = controller.bulkAssignServers(
                hddServerIds,
                true, StorageLayerRole.COLD_BULK.code(),
                true, vol1,
                network, null, null
        );
        assertEquals(20, changed);

        // Verify backing partitions reflect Volume 1 and Tier 2 COLD_BULK
        for (int i = 0; i < 20; i++) {
            StoragePartition p = network.getStoragePool().getPartition(5000L + i);
            assertEquals(vol1, p.getVolumeId());
            assertEquals(StorageLayerRole.COLD_BULK.code(), p.getLayerRoleCode());
            assertTrue(p.isManualLayerRoleOverride());
        }
        // Verify snapshots surface custom names and inferred HDD media summary
        List<HsmNetworkController.HsmVolumeSnapshot> snaps = controller.buildVolumeSnapshots(network);
        HsmNetworkController.HsmVolumeSnapshot archiveSnap = snaps.stream()
                .filter(v -> v.volumeId() == vol1)
                .findFirst()
                .orElseThrow();
        assertEquals(20, archiveSnap.servers().size());
        assertEquals("HDD-Bulk-0", archiveSnap.servers().get(0).customName());
        assertEquals("1x HDD", archiveSnap.servers().get(0).mediaSummary());
    }

    @Test
    void treeFilterSortQuickSelectAndRangeSelectWorkDeterministically() {
        List<ServerNodeView> nodes = new ArrayList<>();
        nodes.add(node(10L, 1L, 14, 1, "NVMe-Cache-01", DriveMediaSummary.MEDIA_NVME, "8x NVMe", 80, 100, StorageLayerRole.HOT_CACHE.code()));
        nodes.add(node(11L, 1L, 12, 2, "SAS-Warm-02", DriveMediaSummary.MEDIA_SAS, "12x SAS", 40, 100, StorageLayerRole.WARM_ACTIVE.code()));
        nodes.add(node(12L, 2L, 8, 4, "HDD-Bulk-03", DriveMediaSummary.MEDIA_HDD, "60x HDD", 95, 100, StorageLayerRole.COLD_BULK.code()));
        nodes.add(node(13L, 2L, 4, 4, "SATA-App-04", DriveMediaSummary.MEDIA_SATA, "8x SATA", 20, 100, StorageLayerRole.WARM_ACTIVE.code()));

        // Search by custom name, short id, and media
        assertEquals(1, HsmTreeFilterAndSort.filterAndSort(nodes, "NVMe-Cache", SortMode.NAME, true).size());
        assertEquals(1, HsmTreeFilterAndSort.filterAndSort(nodes, "R2-U8", SortMode.NAME, true).size());

        // Sort by FILL% descending -> HDD-Bulk-03 (95%) first
        List<ServerNodeView> byFillDesc = HsmTreeFilterAndSort.filterAndSort(nodes, "", SortMode.FILL_PCT, false);
        assertEquals("HDD-Bulk-03", byFillDesc.get(0).customName());
        assertEquals("SATA-App-04", byFillDesc.get(3).customName());

        // Quick-select media groups (NVMe distinct from SATA/SAS SSD distinct from HDD)
        assertEquals(Set.of(10L), HsmTreeFilterAndSort.applyQuickSelect(nodes, QuickSelect.NVME));
        assertEquals(Set.of(11L, 13L), HsmTreeFilterAndSort.applyQuickSelect(nodes, QuickSelect.SSD));
        assertEquals(Set.of(12L), HsmTreeFilterAndSort.applyQuickSelect(nodes, QuickSelect.HDD));
        assertEquals(Set.of(), HsmTreeFilterAndSort.applyQuickSelect(nodes, QuickSelect.NONE));
        assertEquals(4, HsmTreeFilterAndSort.applyQuickSelect(nodes, QuickSelect.ALL).size());

        // Shift+Click range selection across rows 0..2
        Set<Long> range = HsmTreeFilterAndSort.applyRangeSelect(nodes, Set.of(10L), 10L, 12L);
        assertEquals(Set.of(10L, 11L, 12L), range);
        assertFalse(range.contains(13L));
    }

    private static ServerNodeView node(
            long id, long rackId, int baseU, int heightU, String name,
            byte mediaCode, String mediaBadge, long used, long cap, byte role
    ) {
        return new ServerNodeView(
                id, rackId, BlockPos.ZERO, (byte) 2, baseU, heightU, 0,
                role, true, used, cap, 8, "Server " + heightU + "U",
                name, ServerIdentity.formatShortServerId(rackId, baseU, id),
                mediaCode, mediaBadge, mediaBadge, 1000L, 10, 40
        );
    }
}
