package de.mts.beyondstorage.neoforge.runtime;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.compute.ComputeProfile;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.rack.RackModuleKind;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.neoforge.benchmark.BenchmarkBottleneck;
import de.mts.beyondstorage.neoforge.benchmark.CreativeBenchmarkEngine;
import de.mts.beyondstorage.neoforge.blockentity.RackClientSyncLogic;
import de.mts.beyondstorage.neoforge.blockentity.RackRenderState;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalComputeDeltaPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalHeaderSnapshot;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless JUnit 5 regression suite for the NeoForge performance & telemetry optimizations
 * (FML-free, runs directly in {@code :beyondstorage-neoforge:test}).
 */
class PerformancePassNeoForgeTest {

    @Test
    void wildcardDrainDeduplicatesKeysAcrossManyPartitionsInSingleTick() {
        NetworkState state = new NetworkState(1L);
        RackState rack = new RackState(1L);
        rack.place(0, RackModuleSpec.creativePower(100L, 8));
        rack.place(8, RackModuleSpec.networkSwitch(200L, 1, 16, 4_096, 0, 0, 10));

        long[] partIds = new long[64];
        for (int i = 0; i < 64; i++) {
            long pid = i + 1L;
            partIds[i] = pid;
            StoragePartition p = new StoragePartition(pid, ResourceKind.ITEM, 10_000L, 0, 0, 16, 10L, 0);
            state.getStoragePool().mount(p);
            // All 64 partitions hold duplicate KEY_A (10 each), while partition #50 also holds KEY_B (25)!
            // Previously, non-deduplicated forEachEntry filled all 32 scratch slots with KEY_A and missed KEY_B!
            p.insert(ResourceKey.pack(ResourceKind.ITEM, 1L), 10L, false);
            if (i == 50) {
                p.insert(ResourceKey.pack(ResourceKind.ITEM, 2L), 25L, false);
            }
        }
        rack.place(9, RackModuleSpec.server(
                10L, ServerFrontVariant.STORAGE, 4, 1, 0, 500, 0, ComputeProfile.NONE,
                0, 0, 0, 4_096L * CoreConstants.SUB_UNITS_PER_BW, false, partIds
        ));
        state.addRack(rack);
        state.forceRefreshTopology();
        state.tick(0L, 0L, null);

        CreativeBenchmarkEngine drain = new CreativeBenchmarkEngine();
        long drained = drain.executeDirectDrainPull(state, ResourceKey.EMPTY, 0);
        // Must drain ALL 64 * 10 = 640 of KEY_A AND all 25 of KEY_B = 665 in 1 single tick!
        assertEquals(665L, drained);
        assertEquals(BenchmarkBottleneck.NOMINAL, drain.getLastBottleneck());
        assertEquals(0L, state.getStoragePool().getAmount(ResourceKey.pack(ResourceKind.ITEM, 1L)));
        assertEquals(0L, state.getStoragePool().getAmount(ResourceKey.pack(ResourceKind.ITEM, 2L)));
    }

    @Test
    void slimRackClientUpdateTagOmitsRackContentsAndClientTopLoaderCheckUsesRenderStateOnly() {
        RackRenderState.SlotVisual openCluster = new RackRenderState.SlotVisual(
                4, 4, RackModuleKind.SERVER, ServerFrontVariant.STORAGE,
                (byte) 0, 0, RackRenderState.LED_CYAN, 0.5f, (byte) 0, (byte) 0, List.of(), true, true
        );
        RackRenderState renderState = new RackRenderState(List.of(openCluster), true, false, -1);

        CompoundTag slimTag = new CompoundTag();
        RackClientSyncLogic.writeSlimClientUpdateTag(
                slimTag, 7L, 42L, true, 0b100, renderState, 99, (byte) 1, openCluster
        );

        assertFalse(slimTag.contains("rack_contents"), "Client UpdateTag must NEVER serialize heavy rack_contents");
        assertFalse(slimTag.contains("module_ids"), "Client UpdateTag must omit server-only module_ids");
        assertEquals(7L, slimTag.getLongOr("network_id", 0L));
        assertEquals(42L, slimTag.getLongOr("rack_id", 0L));
        assertTrue(slimTag.getBooleanOr("anchor_host", false));
        assertEquals(0b100, slimTag.getIntOr("kvm_deployed_mask", 0));
        assertTrue(slimTag.contains("render_state"));
        assertEquals(99, slimTag.getIntOr("anim_nonce", 0));

        // Client-side TopLoader open validation must NOT invoke serverPulloutCheck (modulesByBaseU is empty on client!).
        AtomicBoolean touchedServerInventory = new AtomicBoolean(false);
        assertTrue(RackClientSyncLogic.isValidOpenTopLoader(true, 4, 4, renderState, () -> {
            touchedServerInventory.set(true);
            return false;
        }));
        assertFalse(touchedServerInventory.get(), "Client TopLoader check must rely strictly on RackRenderState");
        assertFalse(RackClientSyncLogic.isValidOpenTopLoader(true, 8, 4, renderState, () -> true));
    }

    @Test
    void activeJobViewStreamCodecPreservesElasticActiveCoresAndAllocatedRam() {
        TerminalHeaderSnapshot header = new TerminalHeaderSnapshot(
                9L, true, true, false, false, false, 0, 0, 120L
        );
        TerminalComputeDeltaPayload.ActiveJobView job = new TerminalComputeDeltaPayload.ActiveJobView(
                55L,
                Identifier.withDefaultNamespace("gold_block"),
                ResourceKind.ITEM,
                1_600_000L,
                (byte) 1,
                0.42f,
                210L,
                1,
                0,
                512,
                197_021L
        );
        TerminalComputeDeltaPayload payload = new TerminalComputeDeltaPayload(
                header, 512, 512, 2, 0, 512, 4, 524_288L, 197_021L, 0L, 4_096L,
                false, 0, 32, 10_000L, 10_000L, 1_024L,
                List.of(job), List.of(), List.of()
        );

        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        TerminalComputeDeltaPayload.STREAM_CODEC.encode(buf, payload);
        TerminalComputeDeltaPayload decoded = TerminalComputeDeltaPayload.STREAM_CODEC.decode(buf);

        assertEquals(1, decoded.activeJobs().size());
        TerminalComputeDeltaPayload.ActiveJobView r = decoded.activeJobs().getFirst();
        assertEquals(512, r.activeCores());
        assertEquals(197_021L, r.allocatedRamMb());
        assertEquals(1_600_000L, r.targetAmount());
    }
}
