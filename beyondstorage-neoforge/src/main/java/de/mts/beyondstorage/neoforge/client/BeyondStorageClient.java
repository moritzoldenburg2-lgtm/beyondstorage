package de.mts.beyondstorage.neoforge.client;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.registry.ModFluids;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RegisterFluidModelsEvent;
import net.neoforged.neoforge.client.fluid.FluidTintSources;

/**
 * Client-only entrypoint registering tinted fluid models for the 3 process fluids.
 * Isolated behind {@link Dist#CLIENT} so dedicated servers never load client classes.
 */
@Mod(value = BeyondStorageMod.MOD_ID, dist = Dist.CLIENT)
public final class BeyondStorageClient {
    private static final Material WATER_STILL = new Material(Identifier.withDefaultNamespace("block/water_still"));
    private static final Material WATER_FLOW = new Material(Identifier.withDefaultNamespace("block/water_flow"));
    private static final Material WATER_OVERLAY = new Material(Identifier.withDefaultNamespace("block/water_overlay"));

    public BeyondStorageClient(IEventBus modEventBus) {
        modEventBus.addListener(BeyondStorageClient::onRegisterFluidModels);
        modEventBus.addListener(de.mts.beyondstorage.neoforge.datagen.ModDataGenerators::registerClientProviders);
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
