package de.mts.beyondstorage.neoforge.registry;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Registers the 3 process fluids ({@code FluidType}, source/flowing {@link FlowingFluid}, and
 * {@link LiquidBlock}). Their bucket items live in {@link ModItems#ITEMS}.
 */
public final class ModFluids {
    public static final int COLOR_LIQUID_MONOSILICON = 0xFFCBD5E1;
    public static final int COLOR_DOPED_PHOTONIC_FLUID = 0xFFA855F7;
    public static final int COLOR_DIELECTRIC_COOLANT = 0xFF06B6D4;

    public static final DeferredRegister<FluidType> FLUID_TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.FLUID_TYPES, BeyondStorageMod.MOD_ID);
    public static final DeferredRegister<Fluid> FLUIDS =
            DeferredRegister.create(Registries.FLUID, BeyondStorageMod.MOD_ID);
    public static final DeferredRegister.Blocks FLUID_BLOCKS =
            DeferredRegister.createBlocks(BeyondStorageMod.MOD_ID);

    // 1. Liquid Monosilicon (#CBD5E1, viscous)
    public static final DeferredHolder<FluidType, FluidType> LIQUID_MONOSILICON_TYPE =
            FLUID_TYPES.register("liquid_monosilicon", () -> new FluidType(FluidType.Properties.create()
                    .descriptionId("fluid.beyondstorage.liquid_monosilicon")
                    .density(2200)
                    .viscosity(3000)
                    .temperature(1687)));

    public static final DeferredHolder<Fluid, FlowingFluid> LIQUID_MONOSILICON_SOURCE =
            FLUIDS.register("liquid_monosilicon", () -> new BaseFlowingFluid.Source(liquidMonosiliconProperties()));
    public static final DeferredHolder<Fluid, FlowingFluid> LIQUID_MONOSILICON_FLOWING =
            FLUIDS.register("flowing_liquid_monosilicon", () -> new BaseFlowingFluid.Flowing(liquidMonosiliconProperties()));
    public static final DeferredBlock<LiquidBlock> LIQUID_MONOSILICON_BLOCK =
            FLUID_BLOCKS.registerBlock("liquid_monosilicon",
                    props -> new LiquidBlock(LIQUID_MONOSILICON_SOURCE.get(), props),
                    ModFluids::baseLiquidProperties);

    // 2. Doped Photonic Fluid (#A855F7, light level 6)
    public static final DeferredHolder<FluidType, FluidType> DOPED_PHOTONIC_FLUID_TYPE =
            FLUID_TYPES.register("doped_photonic_fluid", () -> new FluidType(FluidType.Properties.create()
                    .descriptionId("fluid.beyondstorage.doped_photonic_fluid")
                    .density(1300)
                    .viscosity(1500)
                    .temperature(320)
                    .lightLevel(6)));

    public static final DeferredHolder<Fluid, FlowingFluid> DOPED_PHOTONIC_FLUID_SOURCE =
            FLUIDS.register("doped_photonic_fluid", () -> new BaseFlowingFluid.Source(dopedPhotonicFluidProperties()));
    public static final DeferredHolder<Fluid, FlowingFluid> DOPED_PHOTONIC_FLUID_FLOWING =
            FLUIDS.register("flowing_doped_photonic_fluid", () -> new BaseFlowingFluid.Flowing(dopedPhotonicFluidProperties()));
    public static final DeferredBlock<LiquidBlock> DOPED_PHOTONIC_FLUID_BLOCK =
            FLUID_BLOCKS.registerBlock("doped_photonic_fluid",
                    props -> new LiquidBlock(DOPED_PHOTONIC_FLUID_SOURCE.get(), props),
                    props -> baseLiquidProperties(props).lightLevel(state -> 6));

    // 3. Dielectric Coolant (#06B6D4, fast flowing)
    public static final DeferredHolder<FluidType, FluidType> DIELECTRIC_COOLANT_TYPE =
            FLUID_TYPES.register("dielectric_coolant", () -> new FluidType(FluidType.Properties.create()
                    .descriptionId("fluid.beyondstorage.dielectric_coolant")
                    .density(900)
                    .viscosity(500)
                    .temperature(265)
                    .isWaterLike(true)));

    public static final DeferredHolder<Fluid, FlowingFluid> DIELECTRIC_COOLANT_SOURCE =
            FLUIDS.register("dielectric_coolant", () -> new BaseFlowingFluid.Source(dielectricCoolantProperties()));
    public static final DeferredHolder<Fluid, FlowingFluid> DIELECTRIC_COOLANT_FLOWING =
            FLUIDS.register("flowing_dielectric_coolant", () -> new BaseFlowingFluid.Flowing(dielectricCoolantProperties()));
    public static final DeferredBlock<LiquidBlock> DIELECTRIC_COOLANT_BLOCK =
            FLUID_BLOCKS.registerBlock("dielectric_coolant",
                    props -> new LiquidBlock(DIELECTRIC_COOLANT_SOURCE.get(), props),
                    ModFluids::baseLiquidProperties);

    private ModFluids() {
    }

    private static BlockBehaviour.Properties baseLiquidProperties(BlockBehaviour.Properties props) {
        return props
                .noCollision()
                .strength(100.0F)
                .pushReaction(PushReaction.DESTROY)
                .noLootTable()
                .liquid()
                .replaceable();
    }

    private static BaseFlowingFluid.Properties liquidMonosiliconProperties() {
        return new BaseFlowingFluid.Properties(
                LIQUID_MONOSILICON_TYPE,
                LIQUID_MONOSILICON_SOURCE,
                LIQUID_MONOSILICON_FLOWING
        )
                .block(LIQUID_MONOSILICON_BLOCK)
                .bucket(ModItems.LIQUID_MONOSILICON_BUCKET)
                .tickRate(15)
                .levelDecreasePerBlock(2)
                .slopeFindDistance(3);
    }

    private static BaseFlowingFluid.Properties dopedPhotonicFluidProperties() {
        return new BaseFlowingFluid.Properties(
                DOPED_PHOTONIC_FLUID_TYPE,
                DOPED_PHOTONIC_FLUID_SOURCE,
                DOPED_PHOTONIC_FLUID_FLOWING
        )
                .block(DOPED_PHOTONIC_FLUID_BLOCK)
                .bucket(ModItems.DOPED_PHOTONIC_FLUID_BUCKET)
                .tickRate(8)
                .levelDecreasePerBlock(1)
                .slopeFindDistance(4);
    }

    private static BaseFlowingFluid.Properties dielectricCoolantProperties() {
        return new BaseFlowingFluid.Properties(
                DIELECTRIC_COOLANT_TYPE,
                DIELECTRIC_COOLANT_SOURCE,
                DIELECTRIC_COOLANT_FLOWING
        )
                .block(DIELECTRIC_COOLANT_BLOCK)
                .bucket(ModItems.DIELECTRIC_COOLANT_BUCKET)
                .tickRate(3)
                .levelDecreasePerBlock(1)
                .slopeFindDistance(5);
    }

    public static void register(IEventBus modEventBus) {
        FLUID_TYPES.register(modEventBus);
        FLUIDS.register(modEventBus);
        FLUID_BLOCKS.register(modEventBus);
    }
}
