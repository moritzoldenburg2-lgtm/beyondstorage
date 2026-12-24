package de.mts.beyondstorage.neoforge.client;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.client.network.ClientPayloadHandlers;
import de.mts.beyondstorage.neoforge.client.screen.ServerRackScreen;
import de.mts.beyondstorage.neoforge.network.RackTelemetryPayload;
import de.mts.beyondstorage.neoforge.registry.ModFluids;
import de.mts.beyondstorage.neoforge.registry.ModMenus;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RegisterFluidModelsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.fluid.FluidTintSources;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

/**
 * Client-only entrypoint registering tinted fluid models, container screens, and clientbound
 * payload handlers. Isolated behind {@link Dist#CLIENT} so dedicated servers never load client classes.
 */
@Mod(value = BeyondStorageMod.MOD_ID, dist = Dist.CLIENT)
public final class BeyondStorageClient {
    private static final Material WATER_STILL = new Material(Identifier.withDefaultNamespace("block/water_still"));
    private static final Material WATER_FLOW = new Material(Identifier.withDefaultNamespace("block/water_flow"));
    private static final Material WATER_OVERLAY = new Material(Identifier.withDefaultNamespace("block/water_overlay"));

    public BeyondStorageClient(IEventBus modEventBus) {
        modEventBus.addListener(BeyondStorageClient::onRegisterFluidModels);
        modEventBus.addListener(BeyondStorageClient::onRegisterMenuScreens);
        modEventBus.addListener(BeyondStorageClient::onRegisterClientPayloads);
        modEventBus.addListener(de.mts.beyondstorage.neoforge.datagen.ModDataGenerators::registerClientProviders);
    }

    private static void onRegisterMenuScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.SERVER_RACK.get(), ServerRackScreen::new);
    }

    private static void onRegisterClientPayloads(RegisterClientPayloadHandlersEvent event) {
        event.register(RackTelemetryPayload.TYPE, ClientPayloadHandlers::handleRackTelemetry);
    }

    private static void onRegisterFluidModels(RegisterFluidModelsEvent event) {
        event.register(
                new FluidModel.Unbaked(WATER_STILL, WATER_FLOW, WATER_OVERLAY,
                        FluidTintSources.constant(ModFluids.COLOR_LIQUID_MONOSILICON)),
                ModFluids.LIQUID_MONOSILICON_SOURCE,
                ModFluids.LIQUID_MONOSILICON_FLOWING
        );
        event.register(
                new FluidModel.Unbaked(WATER_STILL, WATER_FLOW, WATER_OVERLAY,
                        FluidTintSources.constant(ModFluids.COLOR_DOPED_PHOTONIC_FLUID)),
                ModFluids.DOPED_PHOTONIC_FLUID_SOURCE,
                ModFluids.DOPED_PHOTONIC_FLUID_FLOWING
        );
        event.register(
                new FluidModel.Unbaked(WATER_STILL, WATER_FLOW, WATER_OVERLAY,
                        FluidTintSources.constant(ModFluids.COLOR_DIELECTRIC_COOLANT)),
                ModFluids.DIELECTRIC_COOLANT_SOURCE,
                ModFluids.DIELECTRIC_COOLANT_FLOWING
        );
    }
}
