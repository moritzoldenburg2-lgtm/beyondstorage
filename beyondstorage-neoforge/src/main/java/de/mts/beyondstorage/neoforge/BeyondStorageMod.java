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
        de.mts.beyondstorage.neoforge.fabric.SwitchLinkCatalog.registerSpecs(
                de.mts.beyondstorage.neoforge.catalog.MasterHardwareCatalog.allSwitchLinkSpecs()
        );
        de.mts.beyondstorage.neoforge.cabling.CableTrayBlockEntity.setTypeSupplier(ModBlockEntities.CABLE_TRAY);
        de.mts.beyondstorage.neoforge.cabling.StandaloneCableBlockEntity.setTypeSupplier(ModBlockEntities.STANDALONE_CABLE);
        de.mts.beyondstorage.neoforge.cabling.CableTrayBlockEntity.setCableItemResolver(id -> {
            String path = de.mts.beyondstorage.neoforge.cabling.CableTypeRegistry.getItemPath(id);
            if (path == null) {
                return null;
            }
            return switch (path) {
                case "cat_6a_10g" -> ModItems.CAT_6A_10G.get();
                case "cat_7_25g" -> ModItems.CAT_7_25G.get();
                case "dac_100g" -> ModItems.DAC_100G.get();
                case "fiber_om4_100g" -> ModItems.FIBER_OM4_100G.get();
                case "fiber_os2_100g" -> ModItems.FIBER_OS2_100G.get();
                case "mpo_400g" -> ModItems.MPO_400G.get();
                case "osfp_800g" -> ModItems.OSFP_800G.get();
                case "power_cable_230v" -> ModItems.POWER_CABLE_230V.get();
                case "power_cable_48v_dc" -> ModItems.POWER_CABLE_48V_DC.get();
                default -> null;
            };
        });
        de.mts.beyondstorage.neoforge.cabling.CableTrayBlockEntity.setOnTopologyChangedListener(
                de.mts.beyondstorage.neoforge.runtime.CableTopologyCoordinator::onTrayChanged
        );
        de.mts.beyondstorage.neoforge.cabling.StandaloneCableBlockEntity.setOnTopologyChangedListener(
                de.mts.beyondstorage.neoforge.runtime.CableTopologyCoordinator::onStandaloneChanged
        );
        de.mts.beyondstorage.neoforge.cabling.StandaloneCableBlockEntity.setExternalEnergySink(
                de.mts.beyondstorage.neoforge.runtime.CableTopologyCoordinator::receiveExternalFeAtCable
        );
        de.mts.beyondstorage.neoforge.cabling.CableTrayBlockEntity.setExternalEnergySink(
                de.mts.beyondstorage.neoforge.runtime.CableTopologyCoordinator::receiveExternalFeAtTray
        );
        de.mts.beyondstorage.neoforge.blockentity.ActiveCoolingTowerBlockEntity.setExternalEnergySink(
                de.mts.beyondstorage.neoforge.runtime.CableTopologyCoordinator::receiveExternalFeAtTower
        );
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
