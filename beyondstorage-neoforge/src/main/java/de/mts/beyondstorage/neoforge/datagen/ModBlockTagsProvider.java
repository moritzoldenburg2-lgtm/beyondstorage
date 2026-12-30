package de.mts.beyondstorage.neoforge.datagen;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModTags;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.tags.BlockTags;
import net.neoforged.neoforge.common.data.BlockTagsProvider;

import java.util.concurrent.CompletableFuture;

/**
 * Generates block tags for mining tiers, common silicate ores, and network nodes.
 */
public final class ModBlockTagsProvider extends BlockTagsProvider {
    public ModBlockTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> lookupProvider) {
        super(output, lookupProvider, BeyondStorageMod.MOD_ID);
    }

    @Override
    protected void addTags(HolderLookup.Provider provider) {
        tag(BlockTags.MINEABLE_WITH_PICKAXE).add(
                ModBlocks.SERVER_RACK.get(),
                ModBlocks.TOPLOADER_DRAWER.get(),
                ModBlocks.COOLING_TOWER.get(),
                ModBlocks.ACTIVE_COOLING_TOWER.get(),
                ModBlocks.NETWORK_CABLE.get(),
                ModBlocks.CABLE_TRAY.get(),
                ModBlocks.MACHINE_GATE.get(),
                ModBlocks.TERMINAL.get(),
                ModBlocks.ACCESS_POINT.get(),
                ModBlocks.SERVER_BENCH.get(),
                ModBlocks.RESEARCH_BAY.get(),
                ModBlocks.WAFER_PRESS.get(),
                ModBlocks.CONDENSATE_EXTRACTOR.get(),
                ModBlocks.SILICA_MATRIX.get(),
                ModBlocks.SILICON_STALACTITE.get(),
                ModBlocks.CONDENSATE_BASIN.get(),
                ModBlocks.SILICATE_ORE.get(),
                ModBlocks.DEEPSLATE_SILICATE_ORE.get(),
                ModBlocks.CREATIVE_ITEM_POOL.get(),
                ModBlocks.CREATIVE_ITEM_DRAIN.get(),
                ModBlocks.AP_WIFI6_1G.get(),
                ModBlocks.AP_WIFI7_10G.get(),
                ModBlocks.AP_ENTERPRISE_25G.get()
        );

        tag(BlockTags.NEEDS_STONE_TOOL).add(
                ModBlocks.SERVER_RACK.get(),
                ModBlocks.SERVER_BENCH.get(),
                ModBlocks.WAFER_PRESS.get(),
                ModBlocks.SILICA_MATRIX.get(),
                ModBlocks.SILICON_STALACTITE.get(),
                ModBlocks.CONDENSATE_BASIN.get(),
                ModBlocks.SILICATE_ORE.get(),
                ModBlocks.DEEPSLATE_SILICATE_ORE.get()
        );

        tag(BlockTags.NEEDS_IRON_TOOL).add(
                ModBlocks.COOLING_TOWER.get(),
                ModBlocks.ACTIVE_COOLING_TOWER.get(),
                ModBlocks.RESEARCH_BAY.get(),
                ModBlocks.CONDENSATE_EXTRACTOR.get()
        );

        tag(ModTags.Blocks.SILICATE_ORES).add(
                ModBlocks.SILICATE_ORE.get(),
                ModBlocks.DEEPSLATE_SILICATE_ORE.get()
        );

        tag(ModTags.Blocks.COMMON_SILICATE_ORES).add(
                ModBlocks.SILICATE_ORE.get(),
                ModBlocks.DEEPSLATE_SILICATE_ORE.get()
        );

        tag(ModTags.Blocks.NETWORK_NODES).add(
                ModBlocks.SERVER_RACK.get(),
                ModBlocks.NETWORK_CABLE.get(),
                ModBlocks.MACHINE_GATE.get(),
                ModBlocks.TERMINAL.get(),
                ModBlocks.ACCESS_POINT.get(),
                ModBlocks.CONDENSATE_EXTRACTOR.get(),
                ModBlocks.RESEARCH_BAY.get(),
                ModBlocks.SERVER_BENCH.get(),
                ModBlocks.CREATIVE_ITEM_POOL.get(),
                ModBlocks.CREATIVE_ITEM_DRAIN.get(),
                ModBlocks.AP_WIFI6_1G.get(),
                ModBlocks.AP_WIFI7_10G.get(),
                ModBlocks.AP_ENTERPRISE_25G.get()
        );
    }
}
