package de.mts.beyondstorage.neoforge.registry;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.block.AccessPointBlock;
import de.mts.beyondstorage.neoforge.block.CondensateExtractorBlock;
import de.mts.beyondstorage.neoforge.block.CoolingTowerBlock;
import de.mts.beyondstorage.neoforge.block.MachineGateBlock;
import de.mts.beyondstorage.neoforge.block.NetworkCableBlock;
import de.mts.beyondstorage.neoforge.block.ServerRackBlock;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers all 16 gameplay blocks for Beyond Storage.
 * Note: {@code silicon_stalactite} intentionally has no {@code BlockItem}.
 * The 3 process fluid {@code LiquidBlock}s are registered separately in {@link ModFluids#FLUID_BLOCKS}.
 */
public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(BeyondStorageMod.MOD_ID);

    // Network & Rack (7)
    public static final DeferredBlock<ServerRackBlock> SERVER_RACK =
            BLOCKS.registerBlock("server_rack", ServerRackBlock::new,
                    p -> p.strength(3.0f).requiresCorrectToolForDrops().noOcclusion());
    public static final DeferredBlock<CoolingTowerBlock> COOLING_TOWER =
            BLOCKS.registerBlock("cooling_tower", CoolingTowerBlock::new,
                    p -> p.strength(3.5f).requiresCorrectToolForDrops());
    public static final DeferredBlock<de.mts.beyondstorage.neoforge.block.ActiveCoolingTowerBlock> ACTIVE_COOLING_TOWER =
            BLOCKS.registerBlock("active_cooling_tower", de.mts.beyondstorage.neoforge.block.ActiveCoolingTowerBlock::new,
                    p -> p.strength(3.5f).requiresCorrectToolForDrops().noOcclusion());
    public static final DeferredBlock<NetworkCableBlock> NETWORK_CABLE =
            BLOCKS.registerBlock("network_cable", NetworkCableBlock::new,
                    p -> p.strength(1.0f).noOcclusion());
    public static final DeferredBlock<de.mts.beyondstorage.neoforge.cabling.CableTrayBlock> CABLE_TRAY =
            BLOCKS.registerBlock("cable_tray", de.mts.beyondstorage.neoforge.cabling.CableTrayBlock::new,
                    p -> p.strength(2.5f).requiresCorrectToolForDrops().sound(net.minecraft.world.level.block.SoundType.METAL).noOcclusion());
    // Placed by any of the 9 CableStrandItem items outside cable trays (no BlockItem, no recipe, no creative entry).
    public static final DeferredBlock<de.mts.beyondstorage.neoforge.cabling.StandaloneCableBlock> STANDALONE_CABLE =
            BLOCKS.registerBlock("standalone_cable", de.mts.beyondstorage.neoforge.cabling.StandaloneCableBlock::new,
                    p -> p.noLootTable().strength(1.0f).sound(net.minecraft.world.level.block.SoundType.METAL).noOcclusion());
    public static final DeferredBlock<MachineGateBlock> MACHINE_GATE =
            BLOCKS.registerBlock("machine_gate", MachineGateBlock::new,
                    p -> p.strength(1.5f).noOcclusion());
    public static final DeferredBlock<de.mts.beyondstorage.neoforge.block.TerminalBlock> TERMINAL =
            BLOCKS.registerBlock("terminal", de.mts.beyondstorage.neoforge.block.TerminalBlock::new,
                    p -> p.strength(1.5f).noOcclusion().lightLevel(s -> s.getValue(de.mts.beyondstorage.neoforge.block.TerminalBlock.ONLINE) ? 7 : 0));
    public static final DeferredBlock<AccessPointBlock> ACCESS_POINT =
            BLOCKS.registerBlock("access_point", AccessPointBlock::new,
                    p -> p.strength(2.0f).noOcclusion());
    public static final DeferredBlock<de.mts.beyondstorage.neoforge.block.EnterpriseAccessPointBlock> AP_WIFI6_1G =
            BLOCKS.registerBlock("ap_wifi6_1g",
                    p -> new de.mts.beyondstorage.neoforge.block.EnterpriseAccessPointBlock(
                            p, de.mts.beyondstorage.core.controlplane.ApHardwareTier.WIFI6_1G),
                    p -> p.strength(2.0f).sound(net.minecraft.world.level.block.SoundType.METAL).noOcclusion());
    public static final DeferredBlock<de.mts.beyondstorage.neoforge.block.EnterpriseAccessPointBlock> AP_WIFI7_10G =
            BLOCKS.registerBlock("ap_wifi7_10g",
                    p -> new de.mts.beyondstorage.neoforge.block.EnterpriseAccessPointBlock(
                            p, de.mts.beyondstorage.core.controlplane.ApHardwareTier.WIFI7_10G),
                    p -> p.strength(2.0f).sound(net.minecraft.world.level.block.SoundType.METAL).noOcclusion());
    public static final DeferredBlock<de.mts.beyondstorage.neoforge.block.EnterpriseAccessPointBlock> AP_ENTERPRISE_25G =
            BLOCKS.registerBlock("ap_enterprise_25g",
                    p -> new de.mts.beyondstorage.neoforge.block.EnterpriseAccessPointBlock(
                            p, de.mts.beyondstorage.core.controlplane.ApHardwareTier.ENTERPRISE_25G),
                    p -> p.strength(2.0f).sound(net.minecraft.world.level.block.SoundType.METAL).noOcclusion());
    // Technical proxy block for extended 4U top-loader drawers (intentionally NO BlockItem, recipe, or creative entry).
    public static final DeferredBlock<de.mts.beyondstorage.neoforge.block.TopLoaderDrawerBlock> TOPLOADER_DRAWER =
            BLOCKS.registerBlock("toploader_drawer", de.mts.beyondstorage.neoforge.block.TopLoaderDrawerBlock::new,
                    p -> p.noLootTable().noOcclusion().dynamicShape()
                            .pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)
                            .strength(2.0f));

    // Workstations & Processing (4)
    public static final DeferredBlock<de.mts.beyondstorage.neoforge.block.ServerBenchBlock> SERVER_BENCH =
            BLOCKS.registerBlock("server_bench", de.mts.beyondstorage.neoforge.block.ServerBenchBlock::new,
                    p -> p.strength(2.5f).requiresCorrectToolForDrops().noOcclusion());
    public static final DeferredBlock<de.mts.beyondstorage.neoforge.block.ResearchBayBlock> RESEARCH_BAY =
            BLOCKS.registerBlock("research_bay", de.mts.beyondstorage.neoforge.block.ResearchBayBlock::new,
                    p -> p.strength(3.5f).requiresCorrectToolForDrops().noOcclusion()
                            .lightLevel(s -> s.getValue(de.mts.beyondstorage.neoforge.block.ResearchBayBlock.SCANNING) ? 9 : 0));
    public static final DeferredBlock<de.mts.beyondstorage.neoforge.block.WaferPressBlock> WAFER_PRESS =
            BLOCKS.registerBlock("wafer_press", de.mts.beyondstorage.neoforge.block.WaferPressBlock::new,
                    p -> p.strength(3.0f).requiresCorrectToolForDrops().noOcclusion());
    public static final DeferredBlock<CondensateExtractorBlock> CONDENSATE_EXTRACTOR =
            BLOCKS.registerBlock("condensate_extractor", CondensateExtractorBlock::new,
                    p -> p.strength(3.5f).requiresCorrectToolForDrops().noOcclusion());

    // Early-Game & Ore (5)
    public static final DeferredBlock<de.mts.beyondstorage.neoforge.block.SilicaMatrixBlock> SILICA_MATRIX =
            BLOCKS.registerBlock("silica_matrix", de.mts.beyondstorage.neoforge.block.SilicaMatrixBlock::new,
                    p -> p.strength(2.5f).requiresCorrectToolForDrops().randomTicks());
    public static final DeferredBlock<de.mts.beyondstorage.neoforge.block.SiliconStalactiteBlock> SILICON_STALACTITE =
            BLOCKS.registerBlock("silicon_stalactite", de.mts.beyondstorage.neoforge.block.SiliconStalactiteBlock::new,
                    p -> p.strength(1.0f).noOcclusion());
    public static final DeferredBlock<de.mts.beyondstorage.neoforge.block.CondensateBasinBlock> CONDENSATE_BASIN =
            BLOCKS.registerBlock("condensate_basin", de.mts.beyondstorage.neoforge.block.CondensateBasinBlock::new,
                    p -> p.strength(2.5f).requiresCorrectToolForDrops().noOcclusion());
    public static final DeferredBlock<Block> SILICATE_ORE =
            BLOCKS.registerSimpleBlock("silicate_ore",
                    p -> p.strength(3.0f).requiresCorrectToolForDrops());
    public static final DeferredBlock<Block> DEEPSLATE_SILICATE_ORE =
            BLOCKS.registerSimpleBlock("deepslate_silicate_ore",
                    p -> p.strength(4.5f).requiresCorrectToolForDrops());

    // Creative Benchmark Blocks (2, no recipe, 0 Switch-Ports, 0 FE/t)
    public static final DeferredBlock<de.mts.beyondstorage.neoforge.block.CreativeItemPoolBlock> CREATIVE_ITEM_POOL =
            BLOCKS.registerBlock("creative_item_pool", de.mts.beyondstorage.neoforge.block.CreativeItemPoolBlock::new,
                    p -> p.strength(3.0f));
    public static final DeferredBlock<de.mts.beyondstorage.neoforge.block.CreativeItemDrainBlock> CREATIVE_ITEM_DRAIN =
            BLOCKS.registerBlock("creative_item_drain", de.mts.beyondstorage.neoforge.block.CreativeItemDrainBlock::new,
                    p -> p.strength(3.0f));

    private ModBlocks() {
    }

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
    }
}
