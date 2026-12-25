package de.mts.beyondstorage.neoforge.registry;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.block.CoolingTowerBlock;
import de.mts.beyondstorage.neoforge.block.NetworkCableBlock;
import de.mts.beyondstorage.neoforge.block.ServerRackBlock;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers all 15 gameplay blocks for Beyond Storage.
 * Note: {@code silicon_stalactite} intentionally has no {@code BlockItem}.
 * The 3 process fluid {@code LiquidBlock}s are registered separately in {@link ModFluids#FLUID_BLOCKS}.
 */
public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(BeyondStorageMod.MOD_ID);

    // Network & Rack (6)
    public static final DeferredBlock<ServerRackBlock> SERVER_RACK =
            BLOCKS.registerBlock("server_rack", ServerRackBlock::new,
                    p -> p.strength(3.0f).requiresCorrectToolForDrops().noOcclusion());
    public static final DeferredBlock<CoolingTowerBlock> COOLING_TOWER =
            BLOCKS.registerBlock("cooling_tower", CoolingTowerBlock::new,
                    p -> p.strength(3.5f).requiresCorrectToolForDrops());
    public static final DeferredBlock<NetworkCableBlock> NETWORK_CABLE =
            BLOCKS.registerBlock("network_cable", NetworkCableBlock::new,
                    p -> p.strength(1.0f).noOcclusion());
    public static final DeferredBlock<Block> MACHINE_GATE =
            BLOCKS.registerSimpleBlock("machine_gate",
                    p -> p.strength(1.5f));
    public static final DeferredBlock<Block> TERMINAL =
            BLOCKS.registerSimpleBlock("terminal",
                    p -> p.strength(1.5f));
    public static final DeferredBlock<Block> ACCESS_POINT =
            BLOCKS.registerSimpleBlock("access_point",
                    p -> p.strength(2.0f));

    // Workstations & Processing (4)
    public static final DeferredBlock<Block> SERVER_BENCH =
            BLOCKS.registerSimpleBlock("server_bench",
                    p -> p.strength(2.5f).requiresCorrectToolForDrops());
    public static final DeferredBlock<Block> RESEARCH_BAY =
            BLOCKS.registerSimpleBlock("research_bay",
                    p -> p.strength(3.5f).requiresCorrectToolForDrops());
    public static final DeferredBlock<Block> WAFER_PRESS =
            BLOCKS.registerSimpleBlock("wafer_press",
                    p -> p.strength(3.0f).requiresCorrectToolForDrops());
    public static final DeferredBlock<Block> CONDENSATE_EXTRACTOR =
            BLOCKS.registerSimpleBlock("condensate_extractor",
                    p -> p.strength(3.5f).requiresCorrectToolForDrops());

    // Early-Game & Ore (5)
    public static final DeferredBlock<Block> SILICA_MATRIX =
            BLOCKS.registerSimpleBlock("silica_matrix",
                    p -> p.strength(2.5f).requiresCorrectToolForDrops());
    public static final DeferredBlock<de.mts.beyondstorage.neoforge.block.SiliconStalactiteBlock> SILICON_STALACTITE =
            BLOCKS.registerBlock("silicon_stalactite", de.mts.beyondstorage.neoforge.block.SiliconStalactiteBlock::new,
                    p -> p.strength(1.0f).noOcclusion());
    public static final DeferredBlock<Block> CONDENSATE_BASIN =
            BLOCKS.registerSimpleBlock("condensate_basin",
                    p -> p.strength(2.5f).requiresCorrectToolForDrops());
    public static final DeferredBlock<Block> SILICATE_ORE =
            BLOCKS.registerSimpleBlock("silicate_ore",
                    p -> p.strength(3.0f).requiresCorrectToolForDrops());
    public static final DeferredBlock<Block> DEEPSLATE_SILICATE_ORE =
            BLOCKS.registerSimpleBlock("deepslate_silicate_ore",
                    p -> p.strength(4.5f).requiresCorrectToolForDrops());

    private ModBlocks() {
    }

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
    }
}
