package de.mts.beyondstorage.neoforge;

import com.mojang.logging.LogUtils;
import de.mts.beyondstorage.core.BeyondStorageCore;
import de.mts.beyondstorage.neoforge.command.BeyondStorageCommands;
import de.mts.beyondstorage.neoforge.config.BeyondStorageConfig;
import de.mts.beyondstorage.neoforge.network.ModNetworking;
import de.mts.beyondstorage.neoforge.registry.ModBlockEntities;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModCreativeTabs;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.registry.ModDatapackRegistries;
import de.mts.beyondstorage.neoforge.registry.ModFluids;
import de.mts.beyondstorage.neoforge.registry.ModItems;
import de.mts.beyondstorage.neoforge.registry.ModMenus;
import de.mts.beyondstorage.neoforge.registry.ModPlacementModifiers;
import de.mts.beyondstorage.neoforge.registry.ModRecipeSerializers;
import de.mts.beyondstorage.neoforge.registry.ModRecipeTypes;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

/**
 * NeoForge entrypoint for Beyond Storage.
 */
@Mod(BeyondStorageMod.MOD_ID)
public class BeyondStorageMod {
    public static final String MOD_ID = BeyondStorageCore.MOD_ID;
    public static final Logger LOGGER = LogUtils.getLogger();

    public BeyondStorageMod(IEventBus modEventBus, ModContainer modContainer) {
        LOGGER.info("{}", BeyondStorageCore.banner());

        ModDataComponents.register(modEventBus);
        ModFluids.register(modEventBus);
        ModBlocks.register(modEventBus);
        ModBlockEntities.register(modEventBus);
        ModMenus.register(modEventBus);
        ModItems.register(modEventBus);
        ModCreativeTabs.register(modEventBus);
        ModDatapackRegistries.register(modEventBus);
        ModRecipeTypes.register(modEventBus);
        ModRecipeSerializers.register(modEventBus);
        ModPlacementModifiers.register(modEventBus);
        modEventBus.addListener(ModNetworking::registerPayloads);
        modEventBus.addListener(de.mts.beyondstorage.neoforge.datagen.ModDataGenerators::registerServerProviders);

        NeoForge.EVENT_BUS.addListener(BeyondStorageRuntimeManager::onServerStarting);
        NeoForge.EVENT_BUS.addListener(BeyondStorageRuntimeManager::onDatapackSync);
        NeoForge.EVENT_BUS.addListener(BeyondStorageRuntimeManager::onServerTickPost);
        NeoForge.EVENT_BUS.addListener(BeyondStorageRuntimeManager::onLevelSave);
        NeoForge.EVENT_BUS.addListener(BeyondStorageRuntimeManager::onServerStopping);
        NeoForge.EVENT_BUS.addListener(BeyondStorageCommands::register);
        NeoForge.EVENT_BUS.addListener(de.mts.beyondstorage.neoforge.block.ServerRackBlock::onRightClickBlock);

        modContainer.registerConfig(ModConfig.Type.SERVER, BeyondStorageConfig.SPEC);
    }
}
