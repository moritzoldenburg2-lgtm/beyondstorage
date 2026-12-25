package de.mts.beyondstorage.neoforge.process;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.mts.beyondstorage.core.network.BandwidthPool;
import de.mts.beyondstorage.core.network.ExtractorNode;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import de.mts.beyondstorage.neoforge.blockentity.ExtractorRenderState;
import de.mts.beyondstorage.neoforge.component.ExtractorCoresComponent;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageSavedData;
import de.mts.beyondstorage.neoforge.runtime.ExtractorRecipeCatalog;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CondensateExtractorMappingTest {
    private static final Path HW_DIR = Path.of("src/generated/resources/data/beyondstorage/beyondstorage/hardware");

    @Test
    void generatedCoreStatsAndFeMultipliersMatchAllThreeFluids() throws IOException {
        String[] tiers = {"t3", "t4", "t5", "t6"};
        int[] expectedMbPerSec = {200, 800, 3_200, 12_800};

        for (int i = 0; i < tiers.length; i++) {
            Path path = HW_DIR.resolve("extractor_core_" + tiers[i] + ".json");
            assertTrue(Files.exists(path), "Missing hardware JSON: " + path);
            JsonObject json = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
            JsonObject stats = json.getAsJsonObject("stats");
            int mbPerSec = stats.get("extractor_mb_per_sec").getAsInt();
            int baseFe = stats.get("fe_per_tick").getAsInt();
            assertEquals(expectedMbPerSec[i], mbPerSec, "Unexpected mb/s for " + tiers[i]);

            ExtractorRecipeCatalog.ExtractorRecipe mono =
                    ExtractorRecipeCatalog.byFluidId(ExtractorRecipeCatalog.LIQUID_MONOSILICON);
            ExtractorRecipeCatalog.ExtractorRecipe photonic =
                    ExtractorRecipeCatalog.byFluidId(ExtractorRecipeCatalog.DOPED_PHOTONIC_FLUID);
            ExtractorRecipeCatalog.ExtractorRecipe coolant =
                    ExtractorRecipeCatalog.byFluidId(ExtractorRecipeCatalog.DIELECTRIC_COOLANT);

            assertEquals(baseFe, mono.computeFePerTick(baseFe));
            assertEquals(baseFe * 3, photonic.computeFePerTick(baseFe));
            assertEquals(baseFe * 6, coolant.computeFePerTick(baseFe));
            assertEquals(2, mono.inputs().size());
            assertEquals(3, photonic.inputs().size());
            assertEquals(3, coolant.inputs().size());
        }
    }

    @Test
    void tierAndFluidRenderColorsAreDistinct() {
        assertEquals(ExtractorRenderState.TIER_COLOR_T3,
                ExtractorRenderState.tierColorForCoreId(Identifier.parse("beyondstorage:extractor_core_t3")));
        assertEquals(ExtractorRenderState.TIER_COLOR_T4,
                ExtractorRenderState.tierColorForCoreId(Identifier.parse("beyondstorage:extractor_core_t4")));
        assertEquals(ExtractorRenderState.TIER_COLOR_T5,
                ExtractorRenderState.tierColorForCoreId(Identifier.parse("beyondstorage:extractor_core_t5")));
        assertEquals(ExtractorRenderState.TIER_COLOR_T6,
                ExtractorRenderState.tierColorForCoreId(Identifier.parse("beyondstorage:extractor_core_t6")));

        assertEquals(ExtractorRenderState.FLUID_COLOR_MONOSILICON,
                ExtractorRenderState.fluidColorForId(ExtractorRecipeCatalog.LIQUID_MONOSILICON));
        assertEquals(ExtractorRenderState.FLUID_COLOR_PHOTONIC,
                ExtractorRenderState.fluidColorForId(ExtractorRecipeCatalog.DOPED_PHOTONIC_FLUID));
        assertEquals(ExtractorRenderState.FLUID_COLOR_COOLANT,
                ExtractorRenderState.fluidColorForId(ExtractorRecipeCatalog.DIELECTRIC_COOLANT));
    }

    @Test
    void componentAndSavedDataPersistCadenceWithoutNetworkId() {
        ExtractorCoresComponent comp = new ExtractorCoresComponent(List.of(
                new ExtractorCoresComponent.ExtractorCoreSlotData(
                        0,
                        Identifier.parse("beyondstorage:extractor_core_t3"),
                        ExtractorRecipeCatalog.LIQUID_MONOSILICON
                ),
                new ExtractorCoresComponent.ExtractorCoreSlotData(
                        3,
                        Identifier.parse("beyondstorage:extractor_core_t6"),
                        ExtractorRecipeCatalog.DIELECTRIC_COOLANT
                )
        ));
        assertEquals(2, comp.slots().size());

        // Headless unloaded-chunk execution via core ExtractorNode
        StoragePool pool = new StoragePool();
        StoragePartition items = new StoragePartition(1L, ResourceKind.ITEM, 10_000L, 0, 0, 16);
        StoragePartition fluids = new StoragePartition(2L, ResourceKind.FLUID, 100_000L, 0, 0, 16);
        pool.mount(items);
        pool.mount(fluids);

        long rawSilicate = ResourceKey.pack(ResourceKind.ITEM, 1L);
        long monoFluid = ResourceKey.pack(ResourceKind.FLUID, 2L);
        items.insert(rawSilicate, 100L, false);

        ExtractorNode node = new ExtractorNode(42L);
        node.configureCadencedSlot(0, monoFluid, 200L, 1_000L, rawSilicate, 2L, ResourceKey.EMPTY, 0L, ResourceKey.EMPTY, 0L, 100);

        BandwidthPool bw = new BandwidthPool();
        bw.configureTotalBwPerTick(10_000L);
        for (int batch = 0; batch < 5; batch++) {
            bw.resetTick();
            node.executeBatch(pool, bw, true);
        }
        assertEquals(1_000L, pool.getAmount(monoFluid));
        assertEquals(98L, pool.getAmount(rawSilicate));

        // Verify persisted extractor record round-trip fields
        var slotRec = new BeyondStorageSavedData.PersistedExtractorSlotRecord(
                0, monoFluid, 200L, 1_000L, 0L, rawSilicate, 2L, ResourceKey.EMPTY, 0L, ResourceKey.EMPTY, 0L, 100
        );
        var rec = new BeyondStorageSavedData.PersistedExtractorRecord(
                42L, new NodePos("minecraft:overworld", 10, 64, 10), List.of(slotRec)
        );
        assertEquals(42L, rec.nodeId());
        assertEquals(1_000L, rec.slots().getFirst().unitOutputMb());
    }
}
