package de.mts.beyondstorage.neoforge.registry;

import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.data.research.ResearchProfileDefinition;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;

/**
 * Registers client-synchronized datapack registries:
 * <ul>
 *     <li>{@code beyondstorage:hardware}</li>
 *     <li>{@code beyondstorage:research_profiles}</li>
 * </ul>
 */
public final class ModDatapackRegistries {
    public static final ResourceKey<Registry<HardwareDefinition>> HARDWARE_REGISTRY_KEY =
            HardwareDefinition.HARDWARE_REGISTRY_KEY;
    public static final ResourceKey<Registry<ResearchProfileDefinition>> RESEARCH_PROFILE_REGISTRY_KEY =
            ResearchProfileDefinition.RESEARCH_PROFILE_REGISTRY_KEY;

    private ModDatapackRegistries() {
    }

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(ModDatapackRegistries::onNewDataPackRegistry);
    }

    private static void onNewDataPackRegistry(DataPackRegistryEvent.NewRegistry event) {
        event.dataPackRegistry(HARDWARE_REGISTRY_KEY, HardwareDefinition.CODEC, HardwareDefinition.CODEC);
        event.dataPackRegistry(RESEARCH_PROFILE_REGISTRY_KEY, ResearchProfileDefinition.CODEC, ResearchProfileDefinition.CODEC);
    }
}
