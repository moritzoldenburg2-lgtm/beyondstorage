package de.mts.beyondstorage.neoforge.hsm;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKeyInterner;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import de.mts.beyondstorage.core.storage.hsm.HsmTieringEngine;
import de.mts.beyondstorage.core.storage.hsm.StorageLayerRole;
import de.mts.beyondstorage.core.storage.hsm.TieringPolicy;
import de.mts.beyondstorage.neoforge.benchmark.BenchmarkBottleneck;
import de.mts.beyondstorage.neoforge.benchmark.CreativeBenchmarkEngine;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalHeaderSnapshot;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalHsmActionPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageSavedData;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Strictly FML-free headless JUnit 5 integration tests for 3-layer HSM persistence, payloads,
 * {@link HsmNetworkController} actions (including tag membership resolution), and Creative
 * Benchmark Tier-0 saturation bypass telemetry.
 */
class HsmStorageTreeIntegrationTest {
    @Test
    void savedDataCodecRoundTripsHsmVolumesRolesAndPoliciesInJsonAndNbt() {
        HsmNetworkController ctrl = new HsmNetworkController();
        int v1 = ctrl.createVolume("Archive-Cold");
        assertTrue(v1 > 0);
        assertTrue(ctrl.updateVolumeConfig(v1, (byte) 0, 90, 0, null));
        assertTrue(ctrl.updateVolumeConfig(v1, (byte) 1, 55, 0, null));
        assertTrue(ctrl.updateVolumeConfig(v1, (byte) 4, 2048, 0, null));
        assertTrue(ctrl.setServerRole(42L, StorageLayerRole.HOT_CACHE.code()));
        assertTrue(ctrl.setServerVolume(42L, v1));
        assertTrue(ctrl.upsertPolicy(0, false, "minecraft:diamond", TieringPolicy.PIN_TO_HOT));
        assertTrue(ctrl.upsertPolicy(v1, true, "minecraft:cobblestone", TieringPolicy.WRITE_AROUND_COLD));

        BeyondStorageSavedData.NetworkRecord netRec = new BeyondStorageSavedData.NetworkRecord(
                1L, 10L, 50_000L, Set.of(), Set.of(), List.of(), List.of(), List.of(),
                ctrl.exportSavedRecord()
        );
        BeyondStorageSavedData original = new BeyondStorageSavedData(
                2L, 11L, 5L, 43L, 1L, 1L,
                List.of(), List.of(), List.of(netRec),
                List.of(), List.of(), List.of()
        );

        // JsonOps round-trip
        JsonElement json = BeyondStorageSavedData.CODEC.encodeStart(JsonOps.INSTANCE, original)
                .getOrThrow(AssertionError::new);
        BeyondStorageSavedData fromJson = BeyondStorageSavedData.CODEC.parse(JsonOps.INSTANCE, json)
                .getOrThrow(AssertionError::new);
        assertEquals(ctrl.exportSavedRecord(), fromJson.getNetworks().get(0).hsmConfig());

        // NbtOps round-trip
        Tag nbt = BeyondStorageSavedData.CODEC.encodeStart(NbtOps.INSTANCE, original)
                .getOrThrow(AssertionError::new);
        BeyondStorageSavedData fromNbt = BeyondStorageSavedData.CODEC.parse(NbtOps.INSTANCE, nbt)
                .getOrThrow(AssertionError::new);
        assertEquals(ctrl.exportSavedRecord(), fromNbt.getNetworks().get(0).hsmConfig());

        HsmNetworkController restored = new HsmNetworkController();
        restored.restoreFromSavedRecord(fromNbt.getNetworks().get(0).hsmConfig());
        assertEquals(2, restored.listVolumes().size());
        assertEquals("Archive-Cold", restored.getVolume(v1).name());
        assertEquals(90, restored.getVolume(v1).tier0HighPct());
        assertEquals(55, restored.getVolume(v1).tier0LowPct());
        assertEquals(2048, restored.getVolume(v1).promotionHeatThreshold());
        assertEquals(2, restored.listPolicies().size());
        assertFalse(NodePos.of("minecraft:overworld", 0, 0, 0).dimension().isEmpty());
    }

    @Test
    void payloadsStreamCodecRoundTripAndControllerActionsWithTagResolverWork() {
        // C2S payload round-trip
        TerminalHsmActionPayload action = TerminalHsmActionPayload.upsertPolicy(
                0, true, "c:ingots/iron", TieringPolicy.PIN_TO_HOT.code());
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        TerminalHsmActionPayload.STREAM_CODEC.encode(buf, action);
        TerminalHsmActionPayload decodedAction = TerminalHsmActionPayload.STREAM_CODEC.decode(buf);
        assertEquals(action, decodedAction);

        // S2C payload round-trip
        TerminalHeaderSnapshot header = new TerminalHeaderSnapshot(7L, true, false, false, false, false, -1, 0, 99L);
        TerminalStorageTreeDeltaPayload.ServerNodeView srv = new TerminalStorageTreeDeltaPayload.ServerNodeView(
                100L, 10L, new BlockPos(12, 64, -4), (byte) 2, 0, 4, 0,
                StorageLayerRole.HOT_CACHE.code(), true, 123L, 1000L, 2, "NVMe Blade"
        );
        TerminalStorageTreeDeltaPayload.VolumeView vol = new TerminalStorageTreeDeltaPayload.VolumeView(
                0, "Main-Fabric", HsmTieringEngine.STATUS_DESTAGING_ACTIVE, 88,
                82, 40, 15, 820L, 1000L, 400L, 1000L, 1500L, 10000L,
                120L, 40L, 0L, 80, 60, 85, 65, 1024, 20, List.of(srv)
        );
        TerminalStorageTreeDeltaPayload.PolicyView pol = new TerminalStorageTreeDeltaPayload.PolicyView(
                0, true, "minecraft:logs", TieringPolicy.WRITE_AROUND_COLD.code());
        TerminalStorageTreeDeltaPayload tree = new TerminalStorageTreeDeltaPayload(header, List.of(vol), List.of(pol));

        FriendlyByteBuf s2cBuf = new FriendlyByteBuf(Unpooled.buffer());
        TerminalStorageTreeDeltaPayload.STREAM_CODEC.encode(s2cBuf, tree);
        TerminalStorageTreeDeltaPayload decodedTree = TerminalStorageTreeDeltaPayload.STREAM_CODEC.decode(s2cBuf);
        assertEquals(tree, decodedTree);

        // Controller actions + TagMembershipResolver
        ResourceKeyInterner interner = new ResourceKeyInterner();
        long oakLogKey = interner.intern(ResourceKind.ITEM, "minecraft:oak_log");
        long diamondKey = interner.intern(ResourceKind.ITEM, "minecraft:diamond");

        NetworkState net = new NetworkState(1L);
        StoragePartition pHot = new StoragePartition(1L, ResourceKind.ITEM, 1000L, 5, 14, 100L, 0);
        StoragePartition pCold = new StoragePartition(2L, ResourceKind.ITEM, 5000L, 1, 10, 200L, 0);
        net.getStoragePool().mount(pHot);
        net.getStoragePool().mount(pCold);

        RackState rack = new RackState(10L);
        rack.place(0, RackModuleSpec.server(100L, ServerFrontVariant.STORAGE, 2, 1, 20, 40, 40, 1L));
        rack.place(2, RackModuleSpec.server(200L, ServerFrontVariant.STORAGE, 4, 1, 20, 40, 40, 2L));
        net.addRack(rack);

        HsmNetworkController ctrl = new HsmNetworkController();
        HsmNetworkController.TagMembershipResolver resolver = (id, tag) ->
                "minecraft:logs".equals(tag) && "minecraft:oak_log".equals(id);

        assertTrue(ctrl.handleAction(HsmNetworkController.ACTION_SET_SERVER_ROLE, 0, 100L,
                StorageLayerRole.HOT_CACHE.code(), 0, 0, "", net, interner, resolver));
        assertTrue(ctrl.handleAction(HsmNetworkController.ACTION_SET_SERVER_ROLE, 0, 200L,
                StorageLayerRole.COLD_BULK.code(), 0, 0, "", net, interner, resolver));
        assertTrue(ctrl.handleAction(HsmNetworkController.ACTION_UPSERT_POLICY, 0, 0L,
                TieringPolicy.WRITE_AROUND_COLD.code(), 1, 0, "#minecraft:logs", net, interner, resolver));

        assertEquals(TieringPolicy.WRITE_AROUND_COLD, net.getStoragePool().getHsmEngine().resolvePolicy(0, oakLogKey));
        assertEquals(TieringPolicy.AUTO_TIER, net.getStoragePool().getHsmEngine().resolvePolicy(0, diamondKey));

        // Verify oak_log routes directly to Cold (Tier 2), diamond to Hot (Tier 0)
        assertEquals(64L, net.getStoragePool().insert(oakLogKey, 64L, false));
        assertEquals(0L, pHot.getAmount(oakLogKey));
        assertEquals(64L, pCold.getAmount(oakLogKey));
        assertEquals(16L, net.getStoragePool().insert(diamondKey, 16L, false));
        assertEquals(16L, pHot.getAmount(diamondKey));

        // Volume create, move server, update watermark, remove policy, delete volume
        assertTrue(ctrl.handleAction(HsmNetworkController.ACTION_CREATE_VOLUME, 0, 0L, (byte) 0, 0, 0, "Bulk", net, interner, resolver));
        assertTrue(ctrl.handleAction(HsmNetworkController.ACTION_SET_SERVER_VOLUME, 1, 200L, (byte) 0, 1, 0, "", net, interner, resolver));
        assertEquals(1, pCold.getVolumeId());
        assertTrue(ctrl.handleAction(HsmNetworkController.ACTION_REMOVE_POLICY, 0, 0L, (byte) 0, 1, 0, "#minecraft:logs", net, interner, resolver));
        assertEquals(TieringPolicy.AUTO_TIER, net.getStoragePool().getHsmEngine().resolvePolicy(0, oakLogKey));
        assertTrue(ctrl.handleAction(HsmNetworkController.ACTION_DELETE_VOLUME, 1, 0L, (byte) 0, 0, 0, "", net, interner, resolver));
        assertEquals(0, pCold.getVolumeId());
    }

    @Test
    void creativeBenchmarkReportsCacheSaturatedBypassWithZeroLoss() {
        NetworkState net = new NetworkState(1L);
        StoragePool pool = net.getStoragePool();
        StoragePartition t0 = new StoragePartition(1L, ResourceKind.ITEM, 100L, 5, 14, 100L, 0);
        StoragePartition t1 = new StoragePartition(2L, ResourceKind.ITEM, 500L, 3, 8, 200L, 0);
        t0.setVolumeId(0);
        t0.setLayerRole(StorageLayerRole.HOT_CACHE, true);
        t1.setVolumeId(0);
        t1.setLayerRole(StorageLayerRole.WARM_ACTIVE, true);
        pool.mount(t0);
        pool.mount(t1);

        RackState rack = new RackState(10L);
        rack.place(0, RackModuleSpec.networkSwitch(1L, 1, 16, 1_000_000, 10, 20, 20));
        rack.place(1, RackModuleSpec.creativePower(2L, 8));
        net.addRack(rack);
        net.tick(0L, 1L);

        long pinnedKey = ResourceKey.pack(ResourceKind.ITEM, 10L);
        long floodKey = ResourceKey.pack(ResourceKind.ITEM, 11L);
        pool.getHsmEngine().setKeyPolicy(0, pinnedKey, TieringPolicy.PIN_TO_HOT);
        assertEquals(100L, pool.insert(pinnedKey, 100L, false));
        assertEquals(100L, t0.getUsedAmount());

        CreativeBenchmarkEngine engine = new CreativeBenchmarkEngine();
        long pushed = engine.executeDirectPoolPush(net, floodKey, 250);
        assertEquals(250L, pushed);
        assertEquals(BenchmarkBottleneck.CACHE_SATURATED_BYPASS, engine.getLastBottleneck());
        assertEquals(250L, t1.getAmount(floodKey));
        assertEquals(100L, t0.getAmount(pinnedKey));
    }
}
