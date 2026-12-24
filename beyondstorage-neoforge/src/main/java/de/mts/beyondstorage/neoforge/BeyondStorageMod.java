package de.mts.beyondstorage.neoforge;

import com.mojang.logging.LogUtils;
import de.mts.beyondstorage.core.BeyondStorageCore;
import de.mts.beyondstorage.neoforge.config.BeyondStorageConfig;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModCreativeTabs;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.registry.ModFluids;
import de.mts.beyondstorage.neoforge.registry.ModItems;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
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
        ModItems.register(modEventBus);
        ModCreativeTabs.register(modEventBus);

        modContainer.registerConfig(ModConfig.Type.SERVER, BeyondStorageConfig.SPEC);
    }
}
