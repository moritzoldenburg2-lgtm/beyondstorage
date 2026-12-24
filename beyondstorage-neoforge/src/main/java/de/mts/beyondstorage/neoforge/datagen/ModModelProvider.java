package de.mts.beyondstorage.neoforge.datagen;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.block.RackStackPart;
import de.mts.beyondstorage.neoforge.block.ServerRackBlock;
import de.mts.beyondstorage.neoforge.block.SiliconStalactiteBlock;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModFluids;
import de.mts.beyondstorage.neoforge.registry.ModItems;
import net.minecraft.client.data.models.BlockModelGenerators;
import net.minecraft.client.data.models.ItemModelGenerators;
import net.minecraft.client.data.models.ModelProvider;
import net.minecraft.client.data.models.MultiVariant;
import net.minecraft.client.data.models.blockstates.MultiVariantGenerator;
import net.minecraft.client.data.models.blockstates.PropertyDispatch;
import net.minecraft.client.data.models.model.ModelTemplates;
import net.minecraft.client.data.models.model.TextureMapping;
import net.minecraft.client.data.models.model.TextureSlot;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.stream.Stream;

/**
 * Minecraft {@code 26.1.2} {@link ModelProvider} generating blockstates, block models,
 * {@code assets/beyondstorage/items/*.json} client items, and item models for all 15 gameplay
 * blocks, 3 fluid {@code LiquidBlock}s, and 165 items.
 */
public final class ModModelProvider extends ModelProvider {
    private static final Material WATER_STILL = new Material(Identifier.withDefaultNamespace("block/water_still"));

    public ModModelProvider(PackOutput output) {
        super(output, BeyondStorageMod.MOD_ID);
    }

    @Override
    protected void registerModels(BlockModelGenerators blockModels, ItemModelGenerators itemModels) {
        // 1. Server Rack (facing x stack_part)
        registerServerRack(blockModels);

        // 2. Silicon Stalactite (age = 0..2, no BlockItem)
        registerSiliconStalactite(blockModels);

        // 3. Remaining 13 trivial cube gameplay blocks
        for (DeferredHolder<Block, ? extends Block> entry : ModBlocks.BLOCKS.getEntries()) {
            Block block = entry.get();
            if (block == ModBlocks.SERVER_RACK.get() || block == ModBlocks.SILICON_STALACTITE.get()) {
                continue;
            }
            blockModels.createTrivialCube(block);
        }

        // 4. 3 Fluid LiquidBlocks (particle-only air-like model; rendered via FluidStateModelSet)
        blockModels.createAirLikeBlock(ModFluids.LIQUID_MONOSILICON_BLOCK.get(), WATER_STILL);
        blockModels.createAirLikeBlock(ModFluids.DOPED_PHOTONIC_FLUID_BLOCK.get(), WATER_STILL);
        blockModels.createAirLikeBlock(ModFluids.DIELECTRIC_COOLANT_BLOCK.get(), WATER_STILL);

        // 5. All 151 non-BlockItem items (the 14 BlockItems auto-bind via createTrivialCube/registerSimpleItemModel)
        for (DeferredHolder<Item, ? extends Item> entry : ModItems.ITEMS.getEntries()) {
            Item item = entry.get();
            if (item instanceof BlockItem) {
                continue;
            }
            itemModels.generateFlatItem(item, ModelTemplates.FLAT_ITEM);
        }
    }

    private void registerServerRack(BlockModelGenerators blockModels) {
        Block rack = ModBlocks.SERVER_RACK.get();
        Material side = new Material(id("block/server_rack_side"));
        Material top = new Material(id("block/server_rack_top"));

        Identifier singleModel = createRackModel(blockModels, rack, "single", side, top);
        Identifier bottomModel = createRackModel(blockModels, rack, "bottom", side, top);
        Identifier middleModel = createRackModel(blockModels, rack, "middle", side, top);
        Identifier topModel = createRackModel(blockModels, rack, "top", side, top);

        MultiVariant singleVar = BlockModelGenerators.plainVariant(singleModel);
        MultiVariant bottomVar = BlockModelGenerators.plainVariant(bottomModel);
        MultiVariant middleVar = BlockModelGenerators.plainVariant(middleModel);
        MultiVariant topVar = BlockModelGenerators.plainVariant(topModel);

        blockModels.blockStateOutput.accept(
                MultiVariantGenerator.dispatch(rack)
                        .with(PropertyDispatch.initial(ServerRackBlock.STACK_PART)
                                .select(RackStackPart.SINGLE, singleVar)
                                .select(RackStackPart.BOTTOM, bottomVar)
                                .select(RackStackPart.MIDDLE, middleVar)
                                .select(RackStackPart.TOP, topVar))
                        .with(BlockModelGenerators.ROTATION_HORIZONTAL_FACING)
        );
        blockModels.registerSimpleItemModel(rack, singleModel);
    }

    private static Identifier createRackModel(
            BlockModelGenerators blockModels,
            Block rack,
            String partSuffix,
            Material side,
            Material top
    ) {
        TextureMapping mapping = new TextureMapping()
                .put(TextureSlot.SIDE, side)
                .put(TextureSlot.TOP, top)
                .put(TextureSlot.FRONT, new Material(id("block/server_rack_front_" + partSuffix)));
        return ModelTemplates.CUBE_ORIENTABLE.createWithSuffix(rack, "_" + partSuffix, mapping, blockModels.modelOutput);
    }

    private void registerSiliconStalactite(BlockModelGenerators blockModels) {
        Block block = ModBlocks.SILICON_STALACTITE.get();
        Identifier m0 = ModelTemplates.CROSS.createWithSuffix(block, "_age0",
                TextureMapping.cross(new Material(id("block/silicon_stalactite_age0"))), blockModels.modelOutput);
        Identifier m1 = ModelTemplates.CROSS.createWithSuffix(block, "_age1",
                TextureMapping.cross(new Material(id("block/silicon_stalactite_age1"))), blockModels.modelOutput);
        Identifier m2 = ModelTemplates.CROSS.createWithSuffix(block, "_age2",
                TextureMapping.cross(new Material(id("block/silicon_stalactite_age2"))), blockModels.modelOutput);

        blockModels.blockStateOutput.accept(
                MultiVariantGenerator.dispatch(block)
                        .with(PropertyDispatch.initial(SiliconStalactiteBlock.AGE)
                                .select(0, BlockModelGenerators.plainVariant(m0))
                                .select(1, BlockModelGenerators.plainVariant(m1))
                                .select(2, BlockModelGenerators.plainVariant(m2)))
        );
    }

    @Override
    protected Stream<? extends Holder<Block>> getKnownBlocks() {
        return Stream.concat(
                ModBlocks.BLOCKS.getEntries().stream(),
                ModFluids.FLUID_BLOCKS.getEntries().stream()
        );
    }

    @Override
    protected Stream<? extends Holder<Item>> getKnownItems() {
        return ModItems.ITEMS.getEntries().stream();
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, path);
    }
}
