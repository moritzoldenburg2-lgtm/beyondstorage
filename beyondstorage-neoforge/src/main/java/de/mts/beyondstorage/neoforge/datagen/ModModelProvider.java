package de.mts.beyondstorage.neoforge.datagen;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.math.Quadrant;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.block.AccessPointBlock;
import de.mts.beyondstorage.neoforge.block.CondensateExtractorBlock;
import de.mts.beyondstorage.neoforge.block.CoolingTowerBlock;
import de.mts.beyondstorage.neoforge.block.CoolingTowerMode;
import de.mts.beyondstorage.neoforge.block.MachineGateBlock;
import de.mts.beyondstorage.neoforge.block.MachineGateStatus;
import de.mts.beyondstorage.neoforge.block.NetworkCableBlock;
import de.mts.beyondstorage.neoforge.block.RackStackPart;
import de.mts.beyondstorage.neoforge.block.ServerRackBlock;
import de.mts.beyondstorage.neoforge.block.SiliconStalactiteBlock;
import de.mts.beyondstorage.neoforge.client.model.ServerRackDynamicModel;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModFluids;
import de.mts.beyondstorage.neoforge.registry.ModItems;
import net.minecraft.client.data.models.BlockModelGenerators;
import net.minecraft.client.data.models.ItemModelGenerators;
import net.minecraft.client.data.models.ModelProvider;
import net.minecraft.client.data.models.MultiVariant;
import net.minecraft.client.data.models.blockstates.MultiPartGenerator;
import net.minecraft.client.data.models.blockstates.MultiVariantGenerator;
import net.minecraft.client.data.models.blockstates.PropertyDispatch;
import net.minecraft.client.data.models.model.ModelTemplates;
import net.minecraft.client.data.models.model.TextureMapping;
import net.minecraft.client.data.models.model.TextureSlot;
import net.minecraft.client.renderer.block.dispatch.Variant;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.client.model.generators.blockstate.CustomBlockStateModelBuilder;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.stream.Stream;

/**
 * Minecraft {@code 26.1.2} {@link ModelProvider} generating blockstates, block models,
 * {@code assets/beyondstorage/items/*.json} client items, and item models for all 15 gameplay
 * blocks (including {@code server_rack}, {@code cooling_tower}, multipart {@code network_cable},
 * 6-way {@code machine_gate}, 6-way {@code access_point}, and orientable {@code condensate_extractor}),
 * 3 fluid {@code LiquidBlock}s, and 165 items.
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

        // 2. Cooling Tower (facing x stack_part x cooling_mode)
        registerCoolingTower(blockModels);

        // 3. Network Cable (6-way multipart cuboid models)
        registerNetworkCable(blockModels);

        // 4. Machine Gate (6-way clamp + neck x 4 status LEDs)
        registerMachineGate(blockModels);

        // 5. Access Point (6-way flat 12x3x12 housing)
        registerAccessPoint(blockModels);

        // 6. Condensate Extractor (orientable horizontal facing)
        registerCondensateExtractor(blockModels);

        // 7. Terminal (6-way 14x14x2 monitor + 4x4x4 rear cable adapter x ONLINE)
        registerTerminal(blockModels);

        // 8. Silicon Stalactite (age = 0..2, no BlockItem)
        registerSiliconStalactite(blockModels);

        // 9. Remaining 7 trivial cube gameplay blocks
        for (DeferredHolder<Block, ? extends Block> entry : ModBlocks.BLOCKS.getEntries()) {
            Block block = entry.get();
            if (block == ModBlocks.SERVER_RACK.get()
                    || block == ModBlocks.COOLING_TOWER.get()
                    || block == ModBlocks.NETWORK_CABLE.get()
                    || block == ModBlocks.MACHINE_GATE.get()
                    || block == ModBlocks.ACCESS_POINT.get()
                    || block == ModBlocks.CONDENSATE_EXTRACTOR.get()
                    || block == ModBlocks.TERMINAL.get()
                    || block == ModBlocks.SILICON_STALACTITE.get()) {
                continue;
            }
            blockModels.createTrivialCube(block);
        }

        // 6. 3 Fluid LiquidBlocks (particle-only air-like model; rendered via FluidStateModelSet)
        blockModels.createAirLikeBlock(ModFluids.LIQUID_MONOSILICON_BLOCK.get(), WATER_STILL);
        blockModels.createAirLikeBlock(ModFluids.DOPED_PHOTONIC_FLUID_BLOCK.get(), WATER_STILL);
        blockModels.createAirLikeBlock(ModFluids.DIELECTRIC_COOLANT_BLOCK.get(), WATER_STILL);

        // 7. All 151 non-BlockItem items (the 14 BlockItems auto-bind via block registration)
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
        Identifier singleId = id("block/server_rack_frame_single");
        Identifier bottomId = id("block/server_rack_frame_bottom");
        Identifier middleId = id("block/server_rack_frame_middle");
        Identifier topId = id("block/server_rack_frame_top");

        blockModels.modelOutput.accept(singleId, () -> buildHollowRackFrameModel(true, true));
        blockModels.modelOutput.accept(bottomId, () -> buildHollowRackFrameModel(false, true));
        blockModels.modelOutput.accept(middleId, () -> buildHollowRackFrameModel(false, false));
        blockModels.modelOutput.accept(topId, () -> buildHollowRackFrameModel(true, false));

        PropertyDispatch.C2<MultiVariant, Direction, RackStackPart> dispatch =
                PropertyDispatch.initial(ServerRackBlock.FACING, ServerRackBlock.STACK_PART);

        for (Direction facing : Direction.Plane.HORIZONTAL) {
            Quadrant yRot = switch (facing) {
                case EAST -> Quadrant.R90;
                case SOUTH -> Quadrant.R180;
                case WEST -> Quadrant.R270;
                default -> Quadrant.R0;
            };
            dispatch.select(facing, RackStackPart.SINGLE,
                    MultiVariant.of(new CustomBlockStateModelBuilder.Simple(
                            new ServerRackDynamicModel.Unbaked(new Variant(singleId).withYRot(yRot), facing))));
            dispatch.select(facing, RackStackPart.BOTTOM,
                    MultiVariant.of(new CustomBlockStateModelBuilder.Simple(
                            new ServerRackDynamicModel.Unbaked(new Variant(bottomId).withYRot(yRot), facing))));
            dispatch.select(facing, RackStackPart.MIDDLE,
                    MultiVariant.of(new CustomBlockStateModelBuilder.Simple(
                            new ServerRackDynamicModel.Unbaked(new Variant(middleId).withYRot(yRot), facing))));
            dispatch.select(facing, RackStackPart.TOP,
                    MultiVariant.of(new CustomBlockStateModelBuilder.Simple(
                            new ServerRackDynamicModel.Unbaked(new Variant(topId).withYRot(yRot), facing))));
        }

        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(rack).with(dispatch));
        blockModels.registerSimpleItemModel(rack, singleId);
    }

    private static JsonObject buildHollowRackFrameModel(boolean hasTop, boolean hasBottom) {
        JsonObject root = new JsonObject();
        root.addProperty("parent", "minecraft:block/block");

        JsonObject textures = new JsonObject();
        textures.addProperty("particle", id("block/server_rack_side").toString());
        textures.addProperty("rail_front", id("block/server_rack_rail_front").toString());
        textures.addProperty("side", id("block/server_rack_side").toString());
        textures.addProperty("inner", id("block/server_rack_inner").toString());
        textures.addProperty("back_mesh", id("block/server_rack_back_mesh").toString());
        textures.addProperty("back", id("block/server_rack_back").toString());
        textures.addProperty("top", id("block/server_rack_top").toString());
        root.add("textures", textures);

        JsonArray elements = new JsonArray();
        // Left vertical rail [0, 0, 0] -> [1, 16, 16]
        elements.add(rackElement(0, 0, 0, 1, 16, 16,
                "#rail_front", "#inner", "#back", "#side", "#top", "#top"));
        // Right vertical rail [15, 0, 0] -> [16, 16, 16]
        elements.add(rackElement(15, 0, 0, 16, 16, 16,
                "#rail_front", "#side", "#back", "#inner", "#top", "#top"));
        // Rear perforated wall [1, 0, 15] -> [15, 16, 16]
        elements.add(rackElement(1, 0, 15, 15, 16, 16,
                "#back_mesh", "#inner", "#back", "#inner", "#top", "#top"));

        if (hasBottom) {
            // Bottom floor plate [1, 0, 1] -> [15, 0.5, 15]
            elements.add(rackElement(1, 0, 1, 15, 0.5, 15,
                    "#inner", "#inner", "#inner", "#inner", "#inner", "#top"));
        }
        if (hasTop) {
            // Top ceiling plate [1, 15.5, 1] -> [15, 16, 15]
            elements.add(rackElement(1, 15.5, 1, 15, 16, 15,
                    "#inner", "#inner", "#inner", "#inner", "#top", "#inner"));
        }

        root.add("elements", elements);
        return root;
    }

    private static JsonObject rackElement(
            double x0, double y0, double z0,
            double x1, double y1, double z1,
            String north, String east, String south, String west, String up, String down
    ) {
        JsonObject elem = new JsonObject();
        JsonArray from = new JsonArray();
        from.add(x0);
        from.add(y0);
        from.add(z0);
        JsonArray to = new JsonArray();
        to.add(x1);
        to.add(y1);
        to.add(z1);
        elem.add("from", from);
        elem.add("to", to);

        JsonObject faces = new JsonObject();
        addFace(faces, "north", north);
        addFace(faces, "east", east);
        addFace(faces, "south", south);
        addFace(faces, "west", west);
        addFace(faces, "up", up);
        addFace(faces, "down", down);
        elem.add("faces", faces);
        return elem;
    }

    private static void addFace(JsonObject faces, String dir, String texRef) {
        JsonObject face = new JsonObject();
        face.addProperty("texture", texRef);
        faces.add(dir, face);
    }

    private void registerCoolingTower(BlockModelGenerators blockModels) {
        Block tower = ModBlocks.COOLING_TOWER.get();
        Material side = new Material(id("block/cooling_tower_side"));
        Material top = new Material(id("block/cooling_tower_top"));

        Identifier offModel = createTowerModel(blockModels, tower, "off", side, top);
        Identifier airModel = createTowerModel(blockModels, tower, "air", side, top);
        Identifier fluidModel = createTowerModel(blockModels, tower, "fluid", side, top);

        MultiVariant offVar = BlockModelGenerators.plainVariant(offModel);
        MultiVariant airVar = BlockModelGenerators.plainVariant(airModel);
        MultiVariant fluidVar = BlockModelGenerators.plainVariant(fluidModel);

        PropertyDispatch.C2<MultiVariant, CoolingTowerMode, RackStackPart> modeDispatch =
                PropertyDispatch.initial(CoolingTowerBlock.COOLING_MODE, CoolingTowerBlock.STACK_PART);
        for (RackStackPart part : RackStackPart.values()) {
            modeDispatch.select(CoolingTowerMode.OFF, part, offVar);
            modeDispatch.select(CoolingTowerMode.AIR, part, airVar);
            modeDispatch.select(CoolingTowerMode.FLUID, part, fluidVar);
        }

        blockModels.blockStateOutput.accept(
                MultiVariantGenerator.dispatch(tower)
                        .with(modeDispatch)
                        .with(BlockModelGenerators.ROTATION_HORIZONTAL_FACING)
        );
        blockModels.registerSimpleItemModel(tower, offModel);
    }

    private static Identifier createTowerModel(
            BlockModelGenerators blockModels,
            Block tower,
            String modeSuffix,
            Material side,
            Material top
    ) {
        TextureMapping mapping = new TextureMapping()
                .put(TextureSlot.SIDE, side)
                .put(TextureSlot.TOP, top)
                .put(TextureSlot.FRONT, new Material(id("block/cooling_tower_front_" + modeSuffix)));
        return ModelTemplates.CUBE_ORIENTABLE.createWithSuffix(tower, "_" + modeSuffix, mapping, blockModels.modelOutput);
    }

    private void registerNetworkCable(BlockModelGenerators blockModels) {
        Block cable = ModBlocks.NETWORK_CABLE.get();
        Identifier coreId = id("block/network_cable_core");
        Identifier armId = id("block/network_cable_arm");
        Identifier invId = id("block/network_cable_inventory");

        String tex = id("block/network_cable").toString();
        blockModels.modelOutput.accept(coreId, () -> buildCableElementModel(tex, 6, 6, 6, 10, 10, 10));
        // Base arm points NORTH (z: 0..6)
        blockModels.modelOutput.accept(armId, () -> buildCableElementModel(tex, 6, 6, 0, 10, 10, 6));
        blockModels.modelOutput.accept(invId, () -> buildCableInventoryModel(tex));

        MultiVariant coreVar = BlockModelGenerators.plainVariant(coreId);
        MultiVariant armVar = BlockModelGenerators.plainVariant(armId);

        blockModels.blockStateOutput.accept(
                MultiPartGenerator.multiPart(cable)
                        .with(coreVar)
                        .with(BlockModelGenerators.condition().term(NetworkCableBlock.NORTH, true), armVar)
                        .with(BlockModelGenerators.condition().term(NetworkCableBlock.EAST, true),
                                armVar.with(BlockModelGenerators.Y_ROT_90))
                        .with(BlockModelGenerators.condition().term(NetworkCableBlock.SOUTH, true),
                                armVar.with(BlockModelGenerators.Y_ROT_180))
                        .with(BlockModelGenerators.condition().term(NetworkCableBlock.WEST, true),
                                armVar.with(BlockModelGenerators.Y_ROT_270))
                        .with(BlockModelGenerators.condition().term(NetworkCableBlock.UP, true),
                                armVar.with(BlockModelGenerators.X_ROT_270))
                        .with(BlockModelGenerators.condition().term(NetworkCableBlock.DOWN, true),
                                armVar.with(BlockModelGenerators.X_ROT_90))
        );
        blockModels.registerSimpleItemModel(cable, invId);
    }

    private static JsonObject buildCableElementModel(String texture, int x0, int y0, int z0, int x1, int y1, int z1) {
        JsonObject root = new JsonObject();
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", texture);
        textures.addProperty("cable", texture);
        root.add("textures", textures);

        JsonArray elements = new JsonArray();
        elements.add(cuboid(x0, y0, z0, x1, y1, z1, "#cable"));
        root.add("elements", elements);
        return root;
    }

    private static JsonObject buildCableInventoryModel(String texture) {
        JsonObject root = new JsonObject();
        root.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", texture);
        textures.addProperty("cable", texture);
        root.add("textures", textures);

        JsonArray elements = new JsonArray();
        elements.add(cuboid(6, 6, 0, 10, 10, 16, "#cable"));
        elements.add(cuboid(5, 5, 5, 11, 11, 11, "#cable"));
        root.add("elements", elements);
        return root;
    }

    private static JsonObject cuboid(int x0, int y0, int z0, int x1, int y1, int z1, String texRef) {
        JsonObject elem = new JsonObject();
        JsonArray from = new JsonArray();
        from.add(x0);
        from.add(y0);
        from.add(z0);
        JsonArray to = new JsonArray();
        to.add(x1);
        to.add(y1);
        to.add(z1);
        elem.add("from", from);
        elem.add("to", to);

        JsonObject faces = new JsonObject();
        for (String faceName : new String[]{"north", "east", "south", "west", "up", "down"}) {
            JsonObject face = new JsonObject();
            face.addProperty("texture", texRef);
            faces.add(faceName, face);
        }
        elem.add("faces", faces);
        return elem;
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

    private void registerMachineGate(BlockModelGenerators blockModels) {
        Block gate = ModBlocks.MACHINE_GATE.get();
        String sideTex = id("block/machine_gate").toString();
        String cableTex = id("block/network_cable").toString();

        PropertyDispatch.C2<MultiVariant, Direction, MachineGateStatus> dispatch =
                PropertyDispatch.initial(MachineGateBlock.FACING, MachineGateBlock.STATUS);

        Identifier activeModelId = id("block/machine_gate_active");
        for (MachineGateStatus status : MachineGateStatus.values()) {
            String suffix = status.getSerializedName();
            Identifier modelId = id("block/machine_gate_" + suffix);
            String faceTex = id("block/machine_gate_" + suffix).toString();
            blockModels.modelOutput.accept(modelId, () -> buildMachineGateModel(faceTex, sideTex, cableTex));

            MultiVariant baseVar = BlockModelGenerators.plainVariant(modelId);
            dispatch.select(Direction.NORTH, status, baseVar);
            dispatch.select(Direction.EAST, status, baseVar.with(BlockModelGenerators.Y_ROT_90));
            dispatch.select(Direction.SOUTH, status, baseVar.with(BlockModelGenerators.Y_ROT_180));
            dispatch.select(Direction.WEST, status, baseVar.with(BlockModelGenerators.Y_ROT_270));
            dispatch.select(Direction.UP, status, baseVar.with(BlockModelGenerators.X_ROT_270));
            dispatch.select(Direction.DOWN, status, baseVar.with(BlockModelGenerators.X_ROT_90));
        }

        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(gate).with(dispatch));
        blockModels.registerSimpleItemModel(gate, activeModelId);
    }

    private static JsonObject buildMachineGateModel(String faceTex, String sideTex, String cableTex) {
        JsonObject root = new JsonObject();
        root.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", sideTex);
        textures.addProperty("face", faceTex);
        textures.addProperty("side", sideTex);
        textures.addProperty("cable", cableTex);
        root.add("textures", textures);

        JsonArray elements = new JsonArray();
        // Clamp plate facing NORTH [3,3,0] -> [13,13,2]
        elements.add(rackElement(3, 3, 0, 13, 13, 2,
                "#face", "#side", "#face", "#side", "#side", "#side"));
        // Cable neck [6,6,2] -> [10,10,6]
        elements.add(cuboid(6, 6, 2, 10, 10, 6, "#cable"));
        root.add("elements", elements);
        return root;
    }

    private void registerAccessPoint(BlockModelGenerators blockModels) {
        Block ap = ModBlocks.ACCESS_POINT.get();
        Identifier modelId = id("block/access_point");
        Identifier invId = id("block/access_point_inventory");
        String tex = id("block/access_point").toString();

        // Base model faces NORTH (mounted on SOUTH wall z: 13..16), matching AccessPointBlock.buildShapes().
        blockModels.modelOutput.accept(modelId, () -> buildAccessPointModel(tex, 2, 2, 13, 14, 14, 16));
        blockModels.modelOutput.accept(invId, () -> buildAccessPointModel(tex, 2, 6, 2, 14, 9, 14));

        MultiVariant baseVar = BlockModelGenerators.plainVariant(modelId);
        PropertyDispatch.C1<MultiVariant, Direction> dispatch = PropertyDispatch.initial(AccessPointBlock.FACING)
                .select(Direction.NORTH, baseVar)
                .select(Direction.EAST, baseVar.with(BlockModelGenerators.Y_ROT_90))
                .select(Direction.SOUTH, baseVar.with(BlockModelGenerators.Y_ROT_180))
                .select(Direction.WEST, baseVar.with(BlockModelGenerators.Y_ROT_270))
                .select(Direction.UP, baseVar.with(BlockModelGenerators.X_ROT_270))
                .select(Direction.DOWN, baseVar.with(BlockModelGenerators.X_ROT_90));

        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(ap).with(dispatch));
        blockModels.registerSimpleItemModel(ap, invId);
    }

    private static JsonObject buildAccessPointModel(String tex, int x0, int y0, int z0, int x1, int y1, int z1) {
        JsonObject root = new JsonObject();
        root.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", tex);
        textures.addProperty("ap", tex);
        root.add("textures", textures);

        JsonArray elements = new JsonArray();
        elements.add(cuboid(x0, y0, z0, x1, y1, z1, "#ap"));
        root.add("elements", elements);
        return root;
    }

    private void registerCondensateExtractor(BlockModelGenerators blockModels) {
        Block ext = ModBlocks.CONDENSATE_EXTRACTOR.get();
        TextureMapping mapping = new TextureMapping()
                .put(TextureSlot.FRONT, new Material(id("block/condensate_extractor")))
                .put(TextureSlot.SIDE, new Material(id("block/condensate_extractor_side")))
                .put(TextureSlot.TOP, new Material(id("block/condensate_extractor_top")));
        Identifier modelId = ModelTemplates.CUBE_ORIENTABLE.create(ext, mapping, blockModels.modelOutput);

        blockModels.blockStateOutput.accept(
                MultiVariantGenerator.dispatch(ext, BlockModelGenerators.plainVariant(modelId))
                        .with(BlockModelGenerators.ROTATION_HORIZONTAL_FACING)
        );
        blockModels.registerSimpleItemModel(ext, modelId);
    }

    private void registerTerminal(BlockModelGenerators blockModels) {
        Block terminal = ModBlocks.TERMINAL.get();
        Identifier onlineId = id("block/terminal_online");
        Identifier offlineId = id("block/terminal_offline");
        String frontOn = id("block/terminal_front_online").toString();
        String frontOff = id("block/terminal_front_offline").toString();
        String sideTex = id("block/terminal_side").toString();
        String backTex = id("block/terminal_back").toString();

        blockModels.modelOutput.accept(onlineId, () -> buildTerminalModel(frontOn, sideTex, backTex));
        blockModels.modelOutput.accept(offlineId, () -> buildTerminalModel(frontOff, sideTex, backTex));

        PropertyDispatch.C2<MultiVariant, Direction, Boolean> dispatch =
                PropertyDispatch.initial(
                        de.mts.beyondstorage.neoforge.block.TerminalBlock.FACING,
                        de.mts.beyondstorage.neoforge.block.TerminalBlock.ONLINE
                );
        for (boolean online : new boolean[]{false, true}) {
            MultiVariant baseVar = BlockModelGenerators.plainVariant(online ? onlineId : offlineId);
            dispatch.select(Direction.NORTH, online, baseVar);
            dispatch.select(Direction.EAST, online, baseVar.with(BlockModelGenerators.Y_ROT_90));
            dispatch.select(Direction.SOUTH, online, baseVar.with(BlockModelGenerators.Y_ROT_180));
            dispatch.select(Direction.WEST, online, baseVar.with(BlockModelGenerators.Y_ROT_270));
            dispatch.select(Direction.UP, online, baseVar.with(BlockModelGenerators.X_ROT_270));
            dispatch.select(Direction.DOWN, online, baseVar.with(BlockModelGenerators.X_ROT_90));
        }

        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(terminal).with(dispatch));
        blockModels.registerSimpleItemModel(terminal, onlineId);
    }

    private static JsonObject buildTerminalModel(String frontTex, String sideTex, String backTex) {
        JsonObject root = new JsonObject();
        root.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", sideTex);
        textures.addProperty("front", frontTex);
        textures.addProperty("side", sideTex);
        textures.addProperty("back", backTex);
        root.add("textures", textures);

        JsonArray elements = new JsonArray();
        // Monitor panel facing NORTH [1,1,10] -> [15,15,12]
        elements.add(rackElement(1, 1, 10, 15, 15, 12,
                "#front", "#side", "#back", "#side", "#side", "#side"));
        // Rear cable adapter [6,6,12] -> [10,10,16]
        elements.add(rackElement(6, 6, 12, 10, 10, 16,
                "#side", "#side", "#back", "#side", "#side", "#side"));
        root.add("elements", elements);
        return root;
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
