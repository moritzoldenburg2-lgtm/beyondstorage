package de.mts.beyondstorage.neoforge.datagen;

import net.neoforged.neoforge.data.event.GatherDataEvent;

/**
 * Shared DataGen wiring so {@link GatherDataEvent.Client} generates all server + client assets in
 * a single {@code runData} invocation while {@link GatherDataEvent.Server} remains supported for
 * server-only runs.
 */
public final class ModDataGenerators {
    private ModDataGenerators() {
    }

    public static void registerServerProviders(GatherDataEvent.Server event) {
        registerCommonServerProviders(event);
    }

    public static void registerClientProviders(GatherDataEvent.Client event) {
        registerCommonServerProviders(event);
        event.createProvider(ModTextureProvider::new);
        event.createProvider(ModModelProvider::new);
        event.createProvider(ModEnUsLanguageProvider::new);
        event.createProvider(ModDeDeLanguageProvider::new);
    }

    private static void registerCommonServerProviders(GatherDataEvent event) {
        event.createDatapackRegistryObjects(ModDatapackEntries.BUILDER);
        event.createProvider(ModBlockTagsProvider::new);
        event.createProvider(ModItemTagsProvider::new);
        event.createProvider(ModFluidTagsProvider::new);
        event.createProvider(ModRecipeProvider.Runner::new);
        event.createProvider(ModLootTableProvider::new);
    }
}
