package de.mts.beyondstorage.neoforge.registry;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.blockentity.AccessPointBlockEntity;
import de.mts.beyondstorage.neoforge.blockentity.CondensateExtractorBlockEntity;
import de.mts.beyondstorage.neoforge.blockentity.MachineGateBlockEntity;
import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers all Beyond Storage {@link BlockEntityType}s and their NeoForge {@code 26.1.2}
 * transfer capabilities.
 */
public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, BeyondStorageMod.MOD_ID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ServerRackBlockEntity>> SERVER_RACK =
            BLOCK_ENTITIES.register("server_rack",
                    () -> new BlockEntityType<>(ServerRackBlockEntity::new, ModBlocks.SERVER_RACK.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MachineGateBlockEntity>> MACHINE_GATE =
            BLOCK_ENTITIES.register("machine_gate",
                    () -> new BlockEntityType<>(MachineGateBlockEntity::new, ModBlocks.MACHINE_GATE.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CondensateExtractorBlockEntity>> CONDENSATE_EXTRACTOR =
            BLOCK_ENTITIES.register("condensate_extractor",
                    () -> new BlockEntityType<>(CondensateExtractorBlockEntity::new, ModBlocks.CONDENSATE_EXTRACTOR.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AccessPointBlockEntity>> ACCESS_POINT =
            BLOCK_ENTITIES.register("access_point",
                    () -> new BlockEntityType<>(AccessPointBlockEntity::new, ModBlocks.ACCESS_POINT.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<de.mts.beyondstorage.neoforge.blockentity.EnterpriseAccessPointBlockEntity>> AP_WIFI6_1G =
            BLOCK_ENTITIES.register("ap_wifi6_1g",
                    () -> new BlockEntityType<>(
                            (pos, state) -> de.mts.beyondstorage.neoforge.blockentity.EnterpriseAccessPointBlockEntity.create(
                                    ModBlockEntities.AP_WIFI6_1G.get(),
                                    pos,
                                    state,
                                    de.mts.beyondstorage.core.controlplane.ApHardwareTier.WIFI6_1G),
                            ModBlocks.AP_WIFI6_1G.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<de.mts.beyondstorage.neoforge.blockentity.EnterpriseAccessPointBlockEntity>> AP_WIFI7_10G =
            BLOCK_ENTITIES.register("ap_wifi7_10g",
                    () -> new BlockEntityType<>(
                            (pos, state) -> de.mts.beyondstorage.neoforge.blockentity.EnterpriseAccessPointBlockEntity.create(
                                    ModBlockEntities.AP_WIFI7_10G.get(),
                                    pos,
                                    state,
                                    de.mts.beyondstorage.core.controlplane.ApHardwareTier.WIFI7_10G),
                            ModBlocks.AP_WIFI7_10G.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<de.mts.beyondstorage.neoforge.blockentity.EnterpriseAccessPointBlockEntity>> AP_ENTERPRISE_25G =
            BLOCK_ENTITIES.register("ap_enterprise_25g",
                    () -> new BlockEntityType<>(
                            (pos, state) -> de.mts.beyondstorage.neoforge.blockentity.EnterpriseAccessPointBlockEntity.create(
                                    ModBlockEntities.AP_ENTERPRISE_25G.get(),
                                    pos,
                                    state,
                                    de.mts.beyondstorage.core.controlplane.ApHardwareTier.ENTERPRISE_25G),
                            ModBlocks.AP_ENTERPRISE_25G.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<de.mts.beyondstorage.neoforge.blockentity.TerminalBlockEntity>> TERMINAL =
            BLOCK_ENTITIES.register("terminal",
                    () -> new BlockEntityType<>(de.mts.beyondstorage.neoforge.blockentity.TerminalBlockEntity::new, ModBlocks.TERMINAL.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<de.mts.beyondstorage.neoforge.blockentity.NetworkCableBlockEntity>> NETWORK_CABLE =
            BLOCK_ENTITIES.register("network_cable",
                    () -> new BlockEntityType<>(de.mts.beyondstorage.neoforge.blockentity.NetworkCableBlockEntity::new, ModBlocks.NETWORK_CABLE.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<de.mts.beyondstorage.neoforge.cabling.CableTrayBlockEntity>> CABLE_TRAY =
            BLOCK_ENTITIES.register("cable_tray",
                    () -> new BlockEntityType<>(de.mts.beyondstorage.neoforge.cabling.CableTrayBlockEntity::new, ModBlocks.CABLE_TRAY.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<de.mts.beyondstorage.neoforge.cabling.StandaloneCableBlockEntity>> STANDALONE_CABLE =
            BLOCK_ENTITIES.register("standalone_cable",
                    () -> new BlockEntityType<>(de.mts.beyondstorage.neoforge.cabling.StandaloneCableBlockEntity::new, ModBlocks.STANDALONE_CABLE.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<de.mts.beyondstorage.neoforge.blockentity.CondensateBasinBlockEntity>> CONDENSATE_BASIN =
            BLOCK_ENTITIES.register("condensate_basin",
                    () -> new BlockEntityType<>(de.mts.beyondstorage.neoforge.blockentity.CondensateBasinBlockEntity::new, ModBlocks.CONDENSATE_BASIN.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<de.mts.beyondstorage.neoforge.blockentity.WaferPressBlockEntity>> WAFER_PRESS =
            BLOCK_ENTITIES.register("wafer_press",
                    () -> new BlockEntityType<>(de.mts.beyondstorage.neoforge.blockentity.WaferPressBlockEntity::new, ModBlocks.WAFER_PRESS.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<de.mts.beyondstorage.neoforge.blockentity.ResearchBayBlockEntity>> RESEARCH_BAY =
            BLOCK_ENTITIES.register("research_bay",
                    () -> new BlockEntityType<>(de.mts.beyondstorage.neoforge.blockentity.ResearchBayBlockEntity::new, ModBlocks.RESEARCH_BAY.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<de.mts.beyondstorage.neoforge.blockentity.ServerBenchBlockEntity>> SERVER_BENCH =
            BLOCK_ENTITIES.register("server_bench",
                    () -> new BlockEntityType<>(de.mts.beyondstorage.neoforge.blockentity.ServerBenchBlockEntity::new, ModBlocks.SERVER_BENCH.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<de.mts.beyondstorage.neoforge.blockentity.ActiveCoolingTowerBlockEntity>> ACTIVE_COOLING_TOWER =
            BLOCK_ENTITIES.register("active_cooling_tower",
                    () -> new BlockEntityType<>(de.mts.beyondstorage.neoforge.blockentity.ActiveCoolingTowerBlockEntity::new, ModBlocks.ACTIVE_COOLING_TOWER.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<de.mts.beyondstorage.neoforge.blockentity.TopLoaderDrawerBlockEntity>> TOPLOADER_DRAWER =
            BLOCK_ENTITIES.register("toploader_drawer",
                    () -> new BlockEntityType<>(de.mts.beyondstorage.neoforge.blockentity.TopLoaderDrawerBlockEntity::new, ModBlocks.TOPLOADER_DRAWER.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<de.mts.beyondstorage.neoforge.blockentity.CreativeItemPoolBlockEntity>> CREATIVE_ITEM_POOL =
            BLOCK_ENTITIES.register("creative_item_pool",
                    () -> new BlockEntityType<>(de.mts.beyondstorage.neoforge.blockentity.CreativeItemPoolBlockEntity::new, ModBlocks.CREATIVE_ITEM_POOL.get()));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<de.mts.beyondstorage.neoforge.blockentity.CreativeItemDrainBlockEntity>> CREATIVE_ITEM_DRAIN =
            BLOCK_ENTITIES.register("creative_item_drain",
                    () -> new BlockEntityType<>(de.mts.beyondstorage.neoforge.blockentity.CreativeItemDrainBlockEntity::new, ModBlocks.CREATIVE_ITEM_DRAIN.get()));

    private ModBlockEntities() {
    }

    public static void register(IEventBus modEventBus) {
        BLOCK_ENTITIES.register(modEventBus);
        de.mts.beyondstorage.neoforge.block.EnterpriseAccessPointBlock.registerBlockEntityType(
                de.mts.beyondstorage.core.controlplane.ApHardwareTier.WIFI6_1G, AP_WIFI6_1G);
        de.mts.beyondstorage.neoforge.block.EnterpriseAccessPointBlock.registerBlockEntityType(
                de.mts.beyondstorage.core.controlplane.ApHardwareTier.WIFI7_10G, AP_WIFI7_10G);
        de.mts.beyondstorage.neoforge.block.EnterpriseAccessPointBlock.registerBlockEntityType(
                de.mts.beyondstorage.core.controlplane.ApHardwareTier.ENTERPRISE_25G, AP_ENTERPRISE_25G);
        modEventBus.addListener(ModBlockEntities::registerCapabilities);
    }

    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                Capabilities.Energy.BLOCK,
                SERVER_RACK.get(),
                ServerRackBlockEntity::getEnergyHandler
        );
        event.registerBlockEntity(
                Capabilities.Energy.BLOCK,
                ACTIVE_COOLING_TOWER.get(),
                (be, side) -> be.getEnergyHandler()
        );
        event.registerBlockEntity(
                Capabilities.Energy.BLOCK,
                STANDALONE_CABLE.get(),
                de.mts.beyondstorage.neoforge.cabling.StandaloneCableBlockEntity::getEnergyHandler
        );
        event.registerBlockEntity(
                Capabilities.Energy.BLOCK,
                CABLE_TRAY.get(),
                de.mts.beyondstorage.neoforge.cabling.CableTrayBlockEntity::getEnergyHandler
        );
        event.registerBlockEntity(
                Capabilities.Fluid.BLOCK,
                CONDENSATE_BASIN.get(),
                (be, side) -> be.getFluidHandler()
        );
        event.registerBlockEntity(
                Capabilities.Item.BLOCK,
                CONDENSATE_BASIN.get(),
                (be, side) -> be.getExtractOnlyItemHandler()
        );
        event.registerBlockEntity(
                Capabilities.Energy.BLOCK,
                WAFER_PRESS.get(),
                (be, side) -> be.getEnergyHandler()
        );
        event.registerBlockEntity(
                Capabilities.Fluid.BLOCK,
                WAFER_PRESS.get(),
                (be, side) -> be.getFluidHandler()
        );
        event.registerBlockEntity(
                Capabilities.Item.BLOCK,
                WAFER_PRESS.get(),
                (be, side) -> be.getAutomationItemHandler()
        );
        event.registerBlockEntity(
                Capabilities.Item.BLOCK,
                CREATIVE_ITEM_POOL.get(),
                (be, side) -> be.getCapabilityItemHandler()
        );
        event.registerBlockEntity(
                Capabilities.Item.BLOCK,
                CREATIVE_ITEM_DRAIN.get(),
                (be, side) -> be.getCapabilityItemHandler()
        );
    }
}
