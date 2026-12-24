package de.mts.beyondstorage.neoforge.runtime;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import de.mts.beyondstorage.core.compute.ComputeProfile;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.core.research.KernelStatus;
import de.mts.beyondstorage.core.resource.ResourceKeyInterner;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BeyondStorageSavedDataCodecTest {

    @Test
    void roundTripsFullSavedDataAcrossJsonOpsAndNbtOpsAndRestoresCoreState() {
        // Prepare interner
        ResourceKeyInterner interner = new ResourceKeyInterner();
        long ironKey = interner.intern(ResourceKind.ITEM, "minecraft:iron_ingot");
        long coolantKey = interner.intern(ResourceKind.FLUID, "beyondstorage:dielectric_coolant");

        // Prepare offloaded partitions (including one intentionally over capacity to verify lossless restore)
        StoragePartition itemPart = new StoragePartition(10L, ResourceKind.ITEM, 4_000L, 1, 2);
        itemPart.insert(ironKey, 1_234L, false);
        StoragePartition fluidPart = new StoragePartition(20L, ResourceKind.FLUID, 1_000L, 1, 3);
        fluidPart.restoreEntry(coolantKey, 2_500L);

        // Prepare rack with server + power module
        NodePos rackPos = NodePos.of("minecraft:overworld", 12, 64, -8);
        NodePos cablePos = NodePos.of("minecraft:overworld", 13, 64, -8);
        RackState rack = new RackState(7L);
        rack.setHasCoolingTower(true);
        rack.setCoolantModeRequested(true);
        ComputeProfile cp = new ComputeProfile(2, 5, 8, 12, 16_384L, 4, 400L, 2_048L, 2_500);
        rack.place(0, RackModuleSpec.server(101L, ServerFrontVariant.STORAGE, 2, 1, 25, 80, 120, cp, 10L, 20L));
        rack.place(2, RackModuleSpec.power(102L, 2, 2_000_000L, 4_000L, 10, 20));

        BeyondStorageSavedData original = new BeyondStorageSavedData(
                5L,
                8L,
                21L,
                103L,
                BeyondStorageSavedData.exportInterner(interner),
                BeyondStorageSavedData.exportPartitions(Map.of(10L, itemPart, 20L, fluidPart)),
                List.of(new BeyondStorageSavedData.NetworkRecord(
                        4L,
                        7L,
                        750_000L,
                        Set.of(rackPos),
                        Set.of(rackPos, cablePos),
                        List.of(BeyondStorageSavedData.exportRack(rack, rackPos)),
                        List.of(
                                new BeyondStorageSavedData.KernelProgressRecord((short) 1, true, KernelStatus.LOADED, List.of()),
                                new BeyondStorageSavedData.KernelProgressRecord((short) 3, true, KernelStatus.UNLOADED, List.of(11, 42, 99))
                        )
                ))
        );

        // JSON roundtrip
        JsonElement json = BeyondStorageSavedData.CODEC.encodeStart(JsonOps.INSTANCE, original).getOrThrow();
        BeyondStorageSavedData fromJson = BeyondStorageSavedData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertRestoredMatches(fromJson, ironKey, coolantKey, rackPos, cablePos);

        // NBT roundtrip
        Tag nbt = BeyondStorageSavedData.CODEC.encodeStart(NbtOps.INSTANCE, original).getOrThrow();
        BeyondStorageSavedData fromNbt = BeyondStorageSavedData.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow();
        assertRestoredMatches(fromNbt, ironKey, coolantKey, rackPos, cablePos);
    }

    private static void assertRestoredMatches(
            BeyondStorageSavedData decoded,
            long ironKey,
            long coolantKey,
            NodePos rackPos,
            NodePos cablePos
    ) {
        assertEquals(5L, decoded.getNextNetworkId());
        assertEquals(8L, decoded.getNextRackId());
        assertEquals(21L, decoded.getNextPartitionId());
        assertEquals(103L, decoded.getNextModuleId());

        // Restore interner -> exact same long keys
        ResourceKeyInterner restoredInterner = new ResourceKeyInterner();
        decoded.restoreInterner(restoredInterner);
        assertEquals(ironKey, restoredInterner.getKey(ResourceKind.ITEM, "minecraft:iron_ingot"));
        assertEquals(coolantKey, restoredInterner.getKey(ResourceKind.FLUID, "beyondstorage:dielectric_coolant"));

        // Restore partitions -> lossless amounts including > capacity
        Map<Long, StoragePartition> parts = decoded.restorePartitions();
        assertEquals(1_234L, parts.get(10L).getAmount(ironKey));
        assertEquals(2_500L, parts.get(20L).getAmount(coolantKey));

        // Restore network via NetworkTopologyService
        NetworkTopologyService topo = new NetworkTopologyService();
        parts.values().forEach(topo::registerPartition);
        ManagedNetwork net = topo.restoreNetwork(decoded.getNetworks().getFirst());
        assertEquals(4L, net.getNetworkId());
        assertEquals(7L, net.getState().getAnchorRackId());
        assertEquals(750_000L, net.getState().getPowerGrid().getStoredFe());
        assertTrue(net.getMemberRacks().contains(rackPos));
        assertTrue(net.getMemberNodes().contains(cablePos));
        assertEquals(1_234L, net.getState().getStoragePool().getAmount(ironKey));
        assertEquals(2_500L, net.getState().getStoragePool().getAmount(coolantKey));
        assertTrue(net.getState().getResearchManager().isKernelResearched((short) 1));
        net.getState().getResearchManager().registerKernel(
                new de.mts.beyondstorage.core.research.EmulationKernelSpec(
                        (short) 3,
                        de.mts.beyondstorage.core.research.EnergyClass.CLASS_A_MATERIAL_FE,
                        de.mts.beyondstorage.core.research.ResearchTier.TIER_2_RECIPE_ANALYSIS,
                        true,
                        true,
                        10_000L,
                        4_096L,
                        20_000,
                        100,
                        2
                )
        );
        assertTrue(net.getState().getResearchManager().isRecipeUnlocked((short) 3, 42));
        assertEquals(KernelStatus.UNLOADED, net.getState().getResearchManager().getKernelStatus((short) 3));
        assertTrue(net.getState().getRack(7L).hasCoolingTower());
        assertEquals(16_384L, net.getState().getComputePool().getTotalRamMb());
    }
}
