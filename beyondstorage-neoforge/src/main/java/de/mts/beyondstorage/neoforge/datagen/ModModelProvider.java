package de.mts.beyondstorage.neoforge.datagen;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.math.Quadrant;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.block.AccessPointBlock;
import de.mts.beyondstorage.neoforge.block.CondensateExtractorBlock;
import de.mts.beyondstorage.neoforge.block.CoolingTowerBlock;
import de.mts.beyondstorage.neoforge.block.CoolingTowerMode;
import de.mts.beyondstorage.neoforge.block.EnterpriseAccessPointBlock;
import de.mts.beyondstorage.neoforge.block.MachineGateBlock;
import de.mts.beyondstorage.neoforge.block.MachineGateStatus;
import de.mts.beyondstorage.neoforge.block.RackStackPart;
import de.mts.beyondstorage.neoforge.block.ServerRackBlock;
import de.mts.beyondstorage.neoforge.block.SiliconStalactiteBlock;
import de.mts.beyondstorage.neoforge.client.item.ServerBezelSelectProperty;
import de.mts.beyondstorage.neoforge.client.model.NetworkCableDynamicModel;
import de.mts.beyondstorage.neoforge.client.model.ServerRackDynamicModel;
import de.mts.beyondstorage.neoforge.catalog.CatalogSkuSpec;
import de.mts.beyondstorage.neoforge.catalog.MasterHardwareCatalog;
import de.mts.beyondstorage.neoforge.hardware.BezelCatalog;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModFluids;
import de.mts.beyondstorage.neoforge.registry.ModItems;
import net.minecraft.client.data.models.BlockModelGenerators;
import net.minecraft.client.data.models.ItemModelGenerators;
import net.minecraft.client.data.models.ModelProvider;
import net.minecraft.client.data.models.MultiVariant;
import net.minecraft.client.data.models.blockstates.MultiVariantGenerator;
import net.minecraft.client.data.models.blockstates.PropertyDispatch;
import net.minecraft.client.data.models.model.ItemModelUtils;
import net.minecraft.client.data.models.model.ModelTemplates;
import net.minecraft.client.data.models.model.TextureMapping;
import net.minecraft.client.data.models.model.TextureSlot;
import net.minecraft.client.renderer.block.dispatch.Variant;
import net.minecraft.client.renderer.item.SelectItemModel;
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
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Minecraft {@code 26.1.2} {@link ModelProvider} generating blockstates, block models,
 * {@code assets/beyondstorage/items/*.json} client items, and item models for all 15 gameplay
 * blocks (including {@code server_rack}, {@code cooling_tower}, dynamic {@code network_cable},
 * 6-way {@code machine_gate}, chamfered 6-way {@code access_point}, orientable
 * {@code condensate_extractor}, and 6-way {@code terminal}), 3 fluid {@code LiquidBlock}s,
 * and 166 items.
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

        // 2b. Active Cooling Tower (hollow fan tunnel + rear grille + static inventory fan)
        registerActiveCoolingTower(blockModels);

        // 3. Network Cable (dynamic chunk-mesh model + braided inventory model)
        registerNetworkCable(blockModels);

        // 3b. Cable Tray (dynamic BER geometry + particle model + 3D U-channel item model)
        registerCableTray(blockModels);

        // 3c. Standalone Cable (dynamic chunk-mesh model, no BlockItem)
        registerStandaloneCable(blockModels);

        // 4. Machine Gate (6-way clamp + neck x 4 status LEDs; flat bus icon item model)
        registerMachineGate(blockModels);
        itemModels.generateFlatItem(ModItems.MACHINE_GATE.get(), ModelTemplates.FLAT_ITEM);

        // 5. Access Point (6-way chamfered 12x3x12 housing)
        registerAccessPoint(blockModels);

        // 5b. Enterprise Wireless Access Points (6-way slim flat 11x2.2x11 housing)
        registerEnterpriseAccessPoint(blockModels, ModBlocks.AP_WIFI6_1G.get(), "ap_wifi6_1g");
        registerEnterpriseAccessPoint(blockModels, ModBlocks.AP_WIFI7_10G.get(), "ap_wifi7_10g");
        registerEnterpriseAccessPoint(blockModels, ModBlocks.AP_ENTERPRISE_25G.get(), "ap_enterprise_25g");

        // 6. Condensate Extractor (orientable horizontal facing)
        registerCondensateExtractor(blockModels);

        // 7. Terminal (6-way 14x14x2 monitor + 4x4x4 rear cable adapter x ONLINE)
        registerTerminal(blockModels);

        // 8. Silicon Stalactite (age = 0..2 x variant = silicon/photonic, no BlockItem)
        registerSiliconStalactite(blockModels);

        // 9. Silica Matrix (catalyst = none/silicon/photonic)
        registerSilicaMatrix(blockModels);

        // 10. Condensate Basin (hollow [0,0,0]->[16,12,16] basin with corner feet)
        registerCondensateBasin(blockModels);

        // 11. Wafer Press (facing x working, open front chamber)
        registerWaferPress(blockModels);

        // 12. Server Bench (ESD workbench, horizontal facing)
        registerServerBench(blockModels);

        // 13. Research Bay (open glass scanner chamber, facing x scanning)
        registerResearchBay(blockModels);

        // 13b. Top-Loader Storage Drawer (proxy block: facing x base_u 0..12, no BlockItem)
        registerTopLoaderDrawer(blockModels);

        // 14. Remaining trivial cube gameplay blocks
        for (DeferredHolder<Block, ? extends Block> entry : ModBlocks.BLOCKS.getEntries()) {
            Block block = entry.get();
            if (block == ModBlocks.SERVER_RACK.get()
                    || block == ModBlocks.COOLING_TOWER.get()
                    || block == ModBlocks.ACTIVE_COOLING_TOWER.get()
                    || block == ModBlocks.NETWORK_CABLE.get()
                    || block == ModBlocks.CABLE_TRAY.get()
                    || block == ModBlocks.STANDALONE_CABLE.get()
                    || block == ModBlocks.MACHINE_GATE.get()
                    || block == ModBlocks.ACCESS_POINT.get()
                    || block == ModBlocks.AP_WIFI6_1G.get()
                    || block == ModBlocks.AP_WIFI7_10G.get()
                    || block == ModBlocks.AP_ENTERPRISE_25G.get()
                    || block == ModBlocks.CONDENSATE_EXTRACTOR.get()
                    || block == ModBlocks.TERMINAL.get()
                    || block == ModBlocks.SILICON_STALACTITE.get()
                    || block == ModBlocks.SILICA_MATRIX.get()
                    || block == ModBlocks.CONDENSATE_BASIN.get()
                    || block == ModBlocks.WAFER_PRESS.get()
                    || block == ModBlocks.SERVER_BENCH.get()
                    || block == ModBlocks.RESEARCH_BAY.get()
                    || block == ModBlocks.TOPLOADER_DRAWER.get()) {
                continue;
            }
            blockModels.createTrivialCube(block);
        }

        // 6. 3 Fluid LiquidBlocks (particle-only air-like model; rendered via FluidStateModelSet)
        blockModels.createAirLikeBlock(ModFluids.LIQUID_MONOSILICON_BLOCK.get(), WATER_STILL);
        blockModels.createAirLikeBlock(ModFluids.DOPED_PHOTONIC_FLUID_BLOCK.get(), WATER_STILL);
        blockModels.createAirLikeBlock(ModFluids.DIELECTRIC_COOLANT_BLOCK.get(), WATER_STILL);

        // 7. 3D Hardware Item Models (legacy 42 items + all catalog switch/router SKUs)
        Set<Item> custom3dItems = new HashSet<>(Set.of(
                // 13 switches & router
                ModItems.SWITCH_A_T1.get(), ModItems.SWITCH_A_T2.get(), ModItems.SWITCH_A_T3.get(),
                ModItems.SWITCH_A_T4.get(), ModItems.SWITCH_A_T5.get(), ModItems.SWITCH_A_T6.get(),
                ModItems.SWITCH_B_T1.get(), ModItems.SWITCH_B_T2.get(), ModItems.SWITCH_B_T3.get(),
                ModItems.SWITCH_B_T4.get(), ModItems.SWITCH_B_T5.get(), ModItems.SWITCH_B_T6.get(),
                ModItems.ROUTER_MODULE.get(),
                // 6 cooling & power modules
                ModItems.COOLING_MODULE_2U.get(),
                ModItems.POWER_MODULE_2U.get(), ModItems.POWER_MODULE_4U.get(), ModItems.POWER_MODULE_8U.get(),
                ModItems.POWER_MODULE_16U.get(), ModItems.POWER_MODULE_CREATIVE_8U.get(),
                // 9 hollow chassis
                ModItems.CHASSIS_1U.get(), ModItems.CHASSIS_2U.get(), ModItems.CHASSIS_3U.get(), ModItems.CHASSIS_4U.get(),
                ModItems.CHASSIS_2U_SXM.get(), ModItems.CHASSIS_3U_SXM.get(), ModItems.CHASSIS_4U_SXM.get(),
                ModItems.CHASSIS_4U_BLADE.get(), ModItems.CHASSIS_4U_STORAGE_CLUSTER.get(),
                // 4 assembled servers
                ModItems.SERVER_1U.get(), ModItems.SERVER_2U.get(), ModItems.SERVER_3U.get(), ModItems.SERVER_4U.get(),
                // 10 cosmetic 3D server bezels
                ModItems.BEZEL_PROLINE.get(), ModItems.BEZEL_POWEREDGE.get(), ModItems.BEZEL_THINKSYS.get(),
                ModItems.BEZEL_UNIFI_ALU.get(), ModItems.BEZEL_OBSIDIAN_MESH.get(),
                ModItems.BEZEL_SUPERMICRO.get(), ModItems.BEZEL_CISCO_UCS.get(), ModItems.BEZEL_FUJITSU_PRIMERGY.get(),
                ModItems.BEZEL_IBM_POWER.get(), ModItems.BEZEL_APPLE_XSERVE.get()
        ));
        registerSwitches(itemModels, custom3dItems);
        registerModules(itemModels);
        registerChassis(itemModels);
        registerBezels(itemModels);
        registerServers(itemModels);

        // 8. All remaining non-BlockItem items (MACHINE_GATE explicitly uses flat item/machine_gate.png)
        for (DeferredHolder<Item, ? extends Item> entry : ModItems.ITEMS.getEntries()) {
            Item item = entry.get();
            if (item instanceof BlockItem || custom3dItems.contains(item)) {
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
            // Bottom floor plate [1, 0, 1] -> [15, 0.25, 15]
            elements.add(rackElement(1, 0, 1, 15, 0.25, 15,
                    "#inner", "#inner", "#inner", "#inner", "#inner", "#top"));
        }
        if (hasTop) {
            // Top ceiling plate [1, 15.75, 1] -> [15, 16, 15]
            elements.add(rackElement(1, 15.75, 1, 15, 16, 15,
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
        Identifier invId = id("block/network_cable_inventory");

        String cableTex = id("block/network_cable").toString();
        String collarTex = id("block/network_cable_collar").toString();
        String stripTex = id("block/cable_white").toString();
        blockModels.modelOutput.accept(invId, () -> buildCableInventoryModel(cableTex, collarTex, stripTex));

        blockModels.blockStateOutput.accept(
                MultiVariantGenerator.dispatch(
                        cable,
                        MultiVariant.of(new CustomBlockStateModelBuilder.Simple(new NetworkCableDynamicModel.Unbaked()))
                )
        );
        blockModels.registerSimpleItemModel(cable, invId);
    }

    private void registerCableTray(BlockModelGenerators blockModels) {
        Block tray = ModBlocks.CABLE_TRAY.get();
        String trayTex = id("block/cable_tray").toString();
        Identifier particleId = id("block/cable_tray");
        Identifier invId = id("block/cable_tray_inventory");

        blockModels.modelOutput.accept(particleId, () -> buildCableTrayParticleModel(trayTex));
        blockModels.modelOutput.accept(invId, () -> buildCableTrayInventoryModel(trayTex));

        PropertyDispatch.C2<MultiVariant, de.mts.beyondstorage.neoforge.cabling.TrayMountPosition, de.mts.beyondstorage.neoforge.cabling.TrayVisualTheme> dispatch =
                PropertyDispatch.initial(
                        de.mts.beyondstorage.neoforge.cabling.CableTrayBlock.MOUNT_POSITION,
                        de.mts.beyondstorage.neoforge.cabling.CableTrayBlock.THEME
                );
        for (de.mts.beyondstorage.neoforge.cabling.TrayMountPosition mount : de.mts.beyondstorage.neoforge.cabling.TrayMountPosition.values()) {
            for (de.mts.beyondstorage.neoforge.cabling.TrayVisualTheme theme : de.mts.beyondstorage.neoforge.cabling.TrayVisualTheme.values()) {
                dispatch.select(mount, theme, BlockModelGenerators.plainVariant(particleId));
            }
        }
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(tray).with(dispatch));
        blockModels.registerSimpleItemModel(tray, invId);
    }

    private void registerStandaloneCable(BlockModelGenerators blockModels) {
        Block cable = ModBlocks.STANDALONE_CABLE.get();
        blockModels.blockStateOutput.accept(
                MultiVariantGenerator.dispatch(
                        cable,
                        MultiVariant.of(new CustomBlockStateModelBuilder.Simple(
                                new de.mts.beyondstorage.neoforge.client.model.StandaloneCableDynamicModel.Unbaked()))
                )
        );
    }

    private static JsonObject buildCableTrayParticleModel(String trayTex) {
        JsonObject root = new JsonObject();
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", trayTex);
        root.add("textures", textures);
        return root;
    }

    private static JsonObject buildCableTrayInventoryModel(String trayTex) {
        JsonObject root = new JsonObject();
        root.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", trayTex);
        textures.addProperty("tray", trayTex);
        root.add("textures", textures);

        JsonArray elements = new JsonArray();
        // Solid galvanized U-profile floor plate (1.0 px thick)
        elements.add(cuboid(2, 4, 0, 14, 5, 16, "#tray"));
        // Left and right solid galvanized side walls (1.0 px thick, zero overlap with floor)
        elements.add(cuboid(2, 5, 0, 3, 9.4, 16, "#tray"));
        elements.add(cuboid(13, 5, 0, 14, 9.4, 16, "#tray"));
        root.add("elements", elements);
        return root;
    }

    private static JsonObject buildCableInventoryModel(String cableTex, String collarTex, String stripTex) {
        JsonObject root = new JsonObject();
        root.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", cableTex);
        textures.addProperty("cable", cableTex);
        textures.addProperty("collar", collarTex);
        textures.addProperty("strip", stripTex);
        root.add("textures", textures);

        JsonArray elements = new JsonArray();
        // Braided anthracite cable sleeve
        elements.add(cuboid(6, 6, 1, 10, 10, 15, "#cable"));
        // Brushed steel coupling cuffs at both ends
        elements.add(cuboid(5.5, 5.5, 0, 10.5, 10.5, 2, "#collar"));
        elements.add(cuboid(5.5, 5.5, 14, 10.5, 10.5, 16, "#collar"));
        // Center indicator fiber strip along sleeve
        elements.add(cuboid(7.3, 9.95, 2, 8.7, 10.1, 14, "#strip"));
        elements.add(cuboid(7.3, 5.9, 2, 8.7, 6.05, 14, "#strip"));
        elements.add(cuboid(9.95, 7.3, 2, 10.1, 8.7, 14, "#strip"));
        elements.add(cuboid(5.9, 7.3, 2, 6.05, 8.7, 14, "#strip"));
        root.add("elements", elements);
        return root;
    }

    private static JsonObject cuboid(double x0, double y0, double z0, double x1, double y1, double z1, String texRef) {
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

    private static JsonObject rackElementUv(
            double x0, double y0, double z0,
            double x1, double y1, double z1,
            String north, double[] northUv,
            String east, double[] eastUv,
            String south, double[] southUv,
            String west, double[] westUv,
            String up, double[] upUv,
            String down, double[] downUv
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
        addFaceUv(faces, "north", north, northUv);
        addFaceUv(faces, "east", east, eastUv);
        addFaceUv(faces, "south", south, southUv);
        addFaceUv(faces, "west", west, westUv);
        addFaceUv(faces, "up", up, upUv);
        addFaceUv(faces, "down", down, downUv);
        elem.add("faces", faces);
        return elem;
    }

    private static void addFaceUv(JsonObject faces, String dir, String texRef, double[] uv) {
        JsonObject face = new JsonObject();
        face.addProperty("texture", texRef);
        if (uv != null) {
            JsonArray arr = new JsonArray();
            for (double v : uv) {
                arr.add(v);
            }
            face.add("uv", arr);
        }
        faces.add(dir, face);
    }

    private void registerSiliconStalactite(BlockModelGenerators blockModels) {
        Block block = ModBlocks.SILICON_STALACTITE.get();
        PropertyDispatch.C2<MultiVariant, Integer, de.mts.beyondstorage.neoforge.block.StalactiteVariant> dispatch =
                PropertyDispatch.initial(SiliconStalactiteBlock.AGE, SiliconStalactiteBlock.VARIANT);

        for (de.mts.beyondstorage.neoforge.block.StalactiteVariant variant : de.mts.beyondstorage.neoforge.block.StalactiteVariant.values()) {
            String texPrefix = (variant == de.mts.beyondstorage.neoforge.block.StalactiteVariant.PHOTONIC)
                    ? "block/silicon_stalactite_photonic_age"
                    : "block/silicon_stalactite_age";
            String modelPrefix = (variant == de.mts.beyondstorage.neoforge.block.StalactiteVariant.PHOTONIC)
                    ? "_photonic_age"
                    : "_age";
            for (int age = 0; age <= 2; age++) {
                Identifier modelId = ModelTemplates.CROSS.createWithSuffix(
                        block,
                        modelPrefix + age,
                        TextureMapping.cross(new Material(id(texPrefix + age))),
                        blockModels.modelOutput
                );
                dispatch.select(age, variant, BlockModelGenerators.plainVariant(modelId));
            }
        }

        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(block).with(dispatch));
    }

    private void registerSilicaMatrix(BlockModelGenerators blockModels) {
        Block block = ModBlocks.SILICA_MATRIX.get();
        Identifier noneId = ModelTemplates.CUBE_ALL.create(
                block, TextureMapping.cube(new Material(id("block/silica_matrix"))), blockModels.modelOutput);
        Identifier silId = ModelTemplates.CUBE_ALL.createWithSuffix(
                block, "_silicon", TextureMapping.cube(new Material(id("block/silica_matrix_silicon"))), blockModels.modelOutput);
        Identifier phoId = ModelTemplates.CUBE_ALL.createWithSuffix(
                block, "_photonic", TextureMapping.cube(new Material(id("block/silica_matrix_photonic"))), blockModels.modelOutput);

        blockModels.blockStateOutput.accept(
                MultiVariantGenerator.dispatch(block)
                        .with(PropertyDispatch.initial(de.mts.beyondstorage.neoforge.block.SilicaMatrixBlock.CATALYST)
                                .select(de.mts.beyondstorage.neoforge.block.SilicaCatalyst.NONE, BlockModelGenerators.plainVariant(noneId))
                                .select(de.mts.beyondstorage.neoforge.block.SilicaCatalyst.SILICON, BlockModelGenerators.plainVariant(silId))
                                .select(de.mts.beyondstorage.neoforge.block.SilicaCatalyst.PHOTONIC, BlockModelGenerators.plainVariant(phoId)))
        );
        blockModels.registerSimpleItemModel(block, noneId);
    }

    private void registerCondensateBasin(BlockModelGenerators blockModels) {
        Block basin = ModBlocks.CONDENSATE_BASIN.get();
        Identifier modelId = id("block/condensate_basin");
        blockModels.modelOutput.accept(modelId, ModModelProvider::buildCondensateBasinModel);
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(basin, BlockModelGenerators.plainVariant(modelId)));
        blockModels.registerSimpleItemModel(basin, modelId);
    }

    private static JsonObject buildCondensateBasinModel() {
        JsonObject root = new JsonObject();
        root.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", id("block/condensate_basin").toString());
        textures.addProperty("ext", id("block/condensate_basin").toString());
        textures.addProperty("inner", id("block/condensate_basin_inner").toString());
        root.add("textures", textures);

        JsonArray elements = new JsonArray();
        // 4 corner feet [2x1x2]
        elements.add(cuboid(0, 0, 0, 2, 1, 2, "#ext"));
        elements.add(cuboid(14, 0, 0, 16, 1, 2, "#ext"));
        elements.add(cuboid(0, 0, 14, 2, 1, 16, "#ext"));
        elements.add(cuboid(14, 0, 14, 16, 1, 16, "#ext"));
        // Floor slab [0,1,0]->[16,2,16]
        elements.add(rackElement(0, 1, 0, 16, 2, 16, "#ext", "#ext", "#ext", "#ext", "#inner", "#ext"));
        // 4 outer 2px walls leaving [2,2,2]->[14,12,14] hollow
        elements.add(rackElement(0, 2, 0, 16, 12, 2, "#ext", "#ext", "#inner", "#ext", "#ext", "#ext"));
        elements.add(rackElement(0, 2, 14, 16, 12, 16, "#inner", "#ext", "#ext", "#ext", "#ext", "#ext"));
        elements.add(rackElement(0, 2, 2, 2, 12, 14, "#ext", "#inner", "#ext", "#ext", "#ext", "#ext"));
        elements.add(rackElement(14, 2, 2, 16, 12, 14, "#ext", "#ext", "#ext", "#inner", "#ext", "#ext"));
        root.add("elements", elements);
        return root;
    }

    private void registerWaferPress(BlockModelGenerators blockModels) {
        Block press = ModBlocks.WAFER_PRESS.get();
        Identifier idleId = id("block/wafer_press_idle");
        Identifier workId = id("block/wafer_press_working");
        blockModels.modelOutput.accept(idleId, () -> buildWaferPressModel(false));
        blockModels.modelOutput.accept(workId, () -> buildWaferPressModel(true));

        PropertyDispatch.C2<MultiVariant, Direction, Boolean> dispatch =
                PropertyDispatch.initial(
                        de.mts.beyondstorage.neoforge.block.WaferPressBlock.FACING,
                        de.mts.beyondstorage.neoforge.block.WaferPressBlock.WORKING
                );
        MultiVariant idleVar = BlockModelGenerators.plainVariant(idleId);
        MultiVariant workVar = BlockModelGenerators.plainVariant(workId);
        dispatch.select(Direction.NORTH, false, idleVar);
        dispatch.select(Direction.EAST, false, idleVar.with(BlockModelGenerators.Y_ROT_90));
        dispatch.select(Direction.SOUTH, false, idleVar.with(BlockModelGenerators.Y_ROT_180));
        dispatch.select(Direction.WEST, false, idleVar.with(BlockModelGenerators.Y_ROT_270));
        dispatch.select(Direction.NORTH, true, workVar);
        dispatch.select(Direction.EAST, true, workVar.with(BlockModelGenerators.Y_ROT_90));
        dispatch.select(Direction.SOUTH, true, workVar.with(BlockModelGenerators.Y_ROT_180));
        dispatch.select(Direction.WEST, true, workVar.with(BlockModelGenerators.Y_ROT_270));
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(press).with(dispatch));
        blockModels.registerSimpleItemModel(press, idleId);
    }

    private static JsonObject buildWaferPressModel(boolean working) {
        JsonObject root = new JsonObject();
        root.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        String sideTex = id(working ? "block/wafer_press_working" : "block/wafer_press").toString();
        textures.addProperty("particle", sideTex);
        textures.addProperty("side", sideTex);
        textures.addProperty("bed", id("block/wafer_press_bed").toString());
        root.add("textures", textures);

        JsonArray elements = new JsonArray();
        // Base pedestal [0,0,0]->[16,5,16]
        elements.add(rackElement(0, 0, 0, 16, 5, 16, "#side", "#side", "#side", "#side", "#bed", "#side"));
        // Left & right pillars [0,5,0]->[3,13,16] and [13,5,0]->[16,13,16]
        elements.add(cuboid(0, 5, 0, 3, 13, 16, "#side"));
        elements.add(cuboid(13, 5, 0, 16, 13, 16, "#side"));
        // Back wall [3,5,12]->[13,13,16]
        elements.add(cuboid(3, 5, 12, 13, 13, 16, "#side"));
        // Top bridge [0,13,0]->[16,16,16]
        elements.add(cuboid(0, 13, 0, 16, 16, 16, "#side"));
        root.add("elements", elements);
        return root;
    }

    private void registerMachineGate(BlockModelGenerators blockModels) {
        Block gate = ModBlocks.MACHINE_GATE.get();
        String sideTex = id("block/machine_gate").toString();
        String plateTex = id("block/machine_gate_plate").toString();

        PropertyDispatch.C2<MultiVariant, Direction, MachineGateStatus> dispatch =
                PropertyDispatch.initial(MachineGateBlock.FACING, MachineGateBlock.STATUS);

        for (MachineGateStatus status : MachineGateStatus.values()) {
            String suffix = status.getSerializedName();
            Identifier modelId = id("block/machine_gate_" + suffix);
            String faceTex = id("block/machine_gate_" + suffix).toString();
            blockModels.modelOutput.accept(modelId, () -> buildMachineGateModel(faceTex, sideTex, plateTex));

            MultiVariant baseVar = BlockModelGenerators.plainVariant(modelId);
            dispatch.select(Direction.NORTH, status, baseVar);
            dispatch.select(Direction.EAST, status, baseVar.with(BlockModelGenerators.Y_ROT_90));
            dispatch.select(Direction.SOUTH, status, baseVar.with(BlockModelGenerators.Y_ROT_180));
            dispatch.select(Direction.WEST, status, baseVar.with(BlockModelGenerators.Y_ROT_270));
            dispatch.select(Direction.UP, status, baseVar.with(BlockModelGenerators.X_ROT_270));
            dispatch.select(Direction.DOWN, status, baseVar.with(BlockModelGenerators.X_ROT_90));
        }

        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(gate).with(dispatch));
        // Item model is generated via itemModels.generateFlatItem(ModItems.MACHINE_GATE.get(), ModelTemplates.FLAT_ITEM).
    }

    private static JsonObject buildMachineGateModel(String faceTex, String sideTex, String plateTex) {
        JsonObject root = new JsonObject();
        root.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", sideTex);
        textures.addProperty("face", faceTex);
        textures.addProperty("side", sideTex);
        textures.addProperty("plate", plateTex);
        root.add("textures", textures);

        JsonArray elements = new JsonArray();
        // Clamp plate facing NORTH [3,3,0] -> [13,13,2]: #face front, #plate back, #side rim
        elements.add(rackElement(3, 3, 0, 13, 13, 2,
                "#face", "#side", "#plate", "#side", "#side", "#side"));
        // Ribbed heatsink neck [6,6,2] -> [10,10,6]
        elements.add(cuboid(6, 6, 2, 10, 10, 6, "#side"));
        root.add("elements", elements);
        return root;
    }

    private void registerAccessPoint(BlockModelGenerators blockModels) {
        Block ap = ModBlocks.ACCESS_POINT.get();
        Identifier modelId = id("block/access_point");
        Identifier invId = id("block/access_point_inventory");
        String topTex = id("block/access_point").toString();
        String sideTex = id("block/access_point_side").toString();

        // Base model faces NORTH (mounted on SOUTH wall z: 13..16), 2-element chamfered housing inside 12x3x12.
        blockModels.modelOutput.accept(modelId, () -> buildAccessPointWallModel(topTex, sideTex));
        blockModels.modelOutput.accept(invId, () -> buildAccessPointInventoryModel(topTex, sideTex));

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

    private static JsonObject buildAccessPointWallModel(String topTex, String sideTex) {
        JsonObject root = new JsonObject();
        root.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", topTex);
        textures.addProperty("ap", topTex);
        textures.addProperty("side", sideTex);
        root.add("textures", textures);

        double[] full = {0, 0, 16, 16};
        double[] baseSide = {0, 6, 16, 16};
        double[] capSide = {0, 0, 16, 4};
        JsonArray elements = new JsonArray();
        // Base flange [2,2,14] -> [14,14,16]
        elements.add(rackElementUv(2, 2, 14, 14, 14, 16,
                "#side", full,
                "#side", baseSide,
                "#side", full,
                "#side", baseSide,
                "#side", baseSide,
                "#side", baseSide));
        // Raised chamfered top [3,3,13] -> [13,13,14]
        elements.add(rackElementUv(3, 3, 13, 13, 13, 14,
                "#ap", full,
                "#side", capSide,
                "#side", full,
                "#side", capSide,
                "#side", capSide,
                "#side", capSide));
        root.add("elements", elements);
        return root;
    }

    private static JsonObject buildAccessPointInventoryModel(String topTex, String sideTex) {
        JsonObject root = new JsonObject();
        root.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", topTex);
        textures.addProperty("ap", topTex);
        textures.addProperty("side", sideTex);
        root.add("textures", textures);

        double[] full = {0, 0, 16, 16};
        double[] baseSide = {0, 6, 16, 16};
        double[] capSide = {0, 0, 16, 4};
        JsonArray elements = new JsonArray();
        // Base flange [2,6,2] -> [14,8,14]
        elements.add(rackElementUv(2, 6, 2, 14, 8, 14,
                "#side", baseSide,
                "#side", baseSide,
                "#side", baseSide,
                "#side", baseSide,
                "#side", full,
                "#side", full));
        // Raised chamfered top [3,8,3] -> [13,9,13]
        elements.add(rackElementUv(3, 8, 3, 13, 9, 13,
                "#side", capSide,
                "#side", capSide,
                "#side", capSide,
                "#side", capSide,
                "#ap", full,
                "#side", full));
        root.add("elements", elements);
        return root;
    }

    private void registerEnterpriseAccessPoint(BlockModelGenerators blockModels, Block ap, String modelKey) {
        Identifier modelId = id("block/" + modelKey);
        Identifier invId = id("block/" + modelKey + "_inventory");
        String topTex = id("block/" + modelKey + "_top").toString();
        String sideTex = id("block/" + modelKey + "_side").toString();
        String bottomTex = id("block/ap_enterprise_bottom").toString();

        // Base model faces NORTH (mounted on SOUTH wall z: 13.8..16.0), slim flat 11x11x2.2 px matching VoxelShape.
        blockModels.modelOutput.accept(modelId, () -> buildEnterpriseAccessPointWallModel(topTex, sideTex, bottomTex));
        blockModels.modelOutput.accept(invId, () -> buildEnterpriseAccessPointInventoryModel(topTex, sideTex, bottomTex));

        MultiVariant baseVar = BlockModelGenerators.plainVariant(modelId);
        PropertyDispatch.C1<MultiVariant, Direction> dispatch = PropertyDispatch.initial(EnterpriseAccessPointBlock.FACING)
                .select(Direction.NORTH, baseVar)
                .select(Direction.EAST, baseVar.with(BlockModelGenerators.Y_ROT_90))
                .select(Direction.SOUTH, baseVar.with(BlockModelGenerators.Y_ROT_180))
                .select(Direction.WEST, baseVar.with(BlockModelGenerators.Y_ROT_270))
                .select(Direction.UP, baseVar.with(BlockModelGenerators.X_ROT_270))
                .select(Direction.DOWN, baseVar.with(BlockModelGenerators.X_ROT_90));

        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(ap).with(dispatch));
        blockModels.registerSimpleItemModel(ap, invId);
    }

    private static JsonObject buildEnterpriseAccessPointWallModel(String topTex, String sideTex, String bottomTex) {
        JsonObject root = new JsonObject();
        root.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", topTex);
        textures.addProperty("top", topTex);
        textures.addProperty("side", sideTex);
        textures.addProperty("bottom", bottomTex);
        root.add("textures", textures);

        double[] full = {0, 0, 16, 16};
        JsonArray elements = new JsonArray();
        // Slim flat square [2.5, 2.5, 13.8] -> [13.5, 13.5, 16.0] (11x11x2.2 px)
        elements.add(rackElementUv(2.5, 2.5, 13.8, 13.5, 13.5, 16.0,
                "#top", full,
                "#side", full,
                "#bottom", full,
                "#side", full,
                "#side", full,
                "#side", full));
        root.add("elements", elements);
        return root;
    }

    private static JsonObject buildEnterpriseAccessPointInventoryModel(String topTex, String sideTex, String bottomTex) {
        JsonObject root = new JsonObject();
        root.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", topTex);
        textures.addProperty("top", topTex);
        textures.addProperty("side", sideTex);
        textures.addProperty("bottom", bottomTex);
        root.add("textures", textures);

        double[] full = {0, 0, 16, 16};
        JsonArray elements = new JsonArray();
        // Centered flat square [2.5, 6.9, 2.5] -> [13.5, 9.1, 13.5] (11x2.2x11 px)
        elements.add(rackElementUv(2.5, 6.9, 2.5, 13.5, 9.1, 13.5,
                "#side", full,
                "#side", full,
                "#side", full,
                "#side", full,
                "#top", full,
                "#bottom", full));
        root.add("elements", elements);
        return root;
    }

    private void registerCondensateExtractor(BlockModelGenerators blockModels) {
        Block ext = ModBlocks.CONDENSATE_EXTRACTOR.get();
        Identifier frameId = id("block/condensate_extractor_frame");
        Identifier itemModelId = id("block/condensate_extractor");
        blockModels.modelOutput.accept(frameId, ModModelProvider::buildCondensateExtractorFrameModel);
        blockModels.modelOutput.accept(itemModelId, ModModelProvider::buildCondensateExtractorItemModel);

        PropertyDispatch.C1<MultiVariant, Direction> dispatch =
                PropertyDispatch.initial(CondensateExtractorBlock.FACING);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            Quadrant yRot = switch (facing) {
                case EAST -> Quadrant.R90;
                case SOUTH -> Quadrant.R180;
                case WEST -> Quadrant.R270;
                default -> Quadrant.R0;
            };
            dispatch.select(facing, MultiVariant.of(new CustomBlockStateModelBuilder.Simple(
                    new de.mts.beyondstorage.neoforge.client.model.CondensateExtractorDynamicModel.Unbaked(
                            new Variant(frameId).withYRot(yRot), facing))));
        }

        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(ext).with(dispatch));
        blockModels.registerSimpleItemModel(ext, itemModelId);
    }

    private static JsonObject buildCondensateExtractorFrameModel() {
        JsonObject root = new JsonObject();
        root.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", id("block/condensate_extractor_side").toString());
        textures.addProperty("side", id("block/condensate_extractor_side").toString());
        textures.addProperty("top", id("block/condensate_extractor_top").toString());
        textures.addProperty("cavity", id("block/condensate_extractor_cavity").toString());
        root.add("textures", textures);

        JsonArray elements = new JsonArray();
        // Base [0,0,0]->[16,2,16]
        elements.add(rackElement(0, 0, 0, 16, 2, 16, "#side", "#side", "#side", "#side", "#cavity", "#side"));
        // Top [0,13,0]->[16,16,16]
        elements.add(rackElement(0, 13, 0, 16, 16, 16, "#side", "#side", "#side", "#side", "#top", "#cavity"));
        // Left & right walls framing the recessed front cavity [0,2,0]->[2,13,16] & [14,2,0]->[16,13,16]
        elements.add(rackElement(0, 2, 0, 2, 13, 16, "#side", "#cavity", "#side", "#side", "#side", "#side"));
        elements.add(rackElement(14, 2, 0, 16, 13, 16, "#side", "#side", "#side", "#cavity", "#side", "#side"));
        // Recessed back core [2,2,6]->[14,13,16] leaving front [2..14, 2..13, 0..6] open for 4 dynamic pillars
        elements.add(rackElement(2, 2, 6, 14, 13, 16, "#cavity", "#side", "#side", "#side", "#side", "#side"));
        // Center divider mullion between pillar pairs [7,2,2]->[9,13,6]
        elements.add(cuboid(7, 2, 2, 9, 13, 6, "#side"));
        root.add("elements", elements);
        return root;
    }

    private static JsonObject buildCondensateExtractorItemModel() {
        JsonObject root = buildCondensateExtractorFrameModel();
        root.getAsJsonObject("textures").addProperty("front", id("block/condensate_extractor").toString());
        // Static item preview shows the recessed front plate texture
        root.getAsJsonArray("elements").add(cuboid(2, 3, 3, 4, 13, 5, "#front"));
        root.getAsJsonArray("elements").add(cuboid(5, 3, 3, 7, 13, 5, "#front"));
        root.getAsJsonArray("elements").add(cuboid(9, 3, 3, 11, 13, 5, "#front"));
        root.getAsJsonArray("elements").add(cuboid(12, 3, 3, 14, 13, 5, "#front"));
        return root;
    }

    private void registerTerminal(BlockModelGenerators blockModels) {
        Block terminal = ModBlocks.TERMINAL.get();
        Identifier onlineId = id("block/terminal_online");
        Identifier offlineId = id("block/terminal_offline");
        String frontOn = id("block/terminal_front_online").toString();
        String frontOff = id("block/terminal_front_offline").toString();
        String sideTex = id("block/terminal_side").toString();
        String backTex = id("block/terminal_back").toString();
        String collarTex = id("block/network_cable_collar").toString();

        blockModels.modelOutput.accept(onlineId, () -> buildTerminalModel(frontOn, sideTex, backTex, collarTex));
        blockModels.modelOutput.accept(offlineId, () -> buildTerminalModel(frontOff, sideTex, backTex, collarTex));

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

    private static JsonObject buildTerminalModel(String frontTex, String sideTex, String backTex, String collarTex) {
        JsonObject root = new JsonObject();
        root.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", sideTex);
        textures.addProperty("front", frontTex);
        textures.addProperty("side", sideTex);
        textures.addProperty("back", backTex);
        textures.addProperty("collar", collarTex);
        root.add("textures", textures);

        double[] full = {0, 0, 16, 16};
        double[] edgeV = {0, 0, 2, 16};
        double[] edgeH = {0, 0, 16, 2};
        double[] backCore = {4, 4, 12, 12};
        JsonArray elements = new JsonArray();
        // Monitor panel facing NORTH [1,1,10] -> [15,15,12]
        elements.add(rackElementUv(1, 1, 10, 15, 15, 12,
                "#front", full,
                "#side", edgeV,
                "#back", full,
                "#side", edgeV,
                "#side", edgeH,
                "#side", edgeH));
        // Rear steel coupling adapter [6,6,12] -> [10,10,16]
        elements.add(rackElementUv(6, 6, 12, 10, 10, 16,
                "#collar", full,
                "#collar", full,
                "#back", backCore,
                "#collar", full,
                "#collar", full,
                "#collar", full));
        root.add("elements", elements);
        return root;
    }

    private void registerServerBench(BlockModelGenerators blockModels) {
        Block bench = ModBlocks.SERVER_BENCH.get();
        Identifier modelId = id("block/server_bench");
        blockModels.modelOutput.accept(modelId, ModModelProvider::buildServerBenchModel);

        MultiVariant baseVar = BlockModelGenerators.plainVariant(modelId);
        PropertyDispatch.C1<MultiVariant, Direction> dispatch =
                PropertyDispatch.initial(de.mts.beyondstorage.neoforge.block.ServerBenchBlock.FACING)
                        .select(Direction.NORTH, baseVar)
                        .select(Direction.EAST, baseVar.with(BlockModelGenerators.Y_ROT_90))
                        .select(Direction.SOUTH, baseVar.with(BlockModelGenerators.Y_ROT_180))
                        .select(Direction.WEST, baseVar.with(BlockModelGenerators.Y_ROT_270));
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(bench).with(dispatch));
        blockModels.registerSimpleItemModel(bench, modelId);
    }

    private static JsonObject buildServerBenchModel() {
        JsonObject root = new JsonObject();
        root.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", id("block/server_bench_side").toString());
        textures.addProperty("top", id("block/server_bench_top").toString());
        textures.addProperty("front", id("block/server_bench_front").toString());
        textures.addProperty("side", id("block/server_bench_side").toString());
        textures.addProperty("bottom", id("block/server_bench_bottom").toString());
        root.add("textures", textures);

        JsonArray elements = new JsonArray();
        // Tabletop [0,10,0]->[16,14,16]
        elements.add(rackElement(0, 10, 0, 16, 14, 16, "#front", "#side", "#side", "#side", "#top", "#bottom"));
        // Left leg [0,0,0]->[2,10,16]
        elements.add(rackElement(0, 0, 0, 2, 10, 16, "#front", "#side", "#side", "#side", "#side", "#bottom"));
        // Right leg [14,0,0]->[16,10,16]
        elements.add(rackElement(14, 0, 0, 16, 10, 16, "#front", "#side", "#side", "#side", "#side", "#bottom"));
        // Back panel [2,0,12]->[14,10,16]
        elements.add(rackElement(2, 0, 12, 14, 10, 16, "#side", "#side", "#side", "#side", "#side", "#bottom"));
        // Rear shelf [0,14,13]->[16,16,16]
        elements.add(rackElement(0, 14, 13, 16, 16, 16, "#front", "#side", "#side", "#side", "#top", "#side"));
        root.add("elements", elements);
        return root;
    }

    private void registerResearchBay(BlockModelGenerators blockModels) {
        Block bay = ModBlocks.RESEARCH_BAY.get();
        Identifier idleId = id("block/research_bay_idle");
        Identifier scanId = id("block/research_bay_scanning");
        blockModels.modelOutput.accept(idleId, () -> buildResearchBayModel(false));
        blockModels.modelOutput.accept(scanId, () -> buildResearchBayModel(true));

        MultiVariant idleVar = BlockModelGenerators.plainVariant(idleId);
        MultiVariant scanVar = BlockModelGenerators.plainVariant(scanId);
        PropertyDispatch.C2<MultiVariant, Direction, Boolean> dispatch =
                PropertyDispatch.initial(
                        de.mts.beyondstorage.neoforge.block.ResearchBayBlock.FACING,
                        de.mts.beyondstorage.neoforge.block.ResearchBayBlock.SCANNING
                )
                        .select(Direction.NORTH, false, idleVar)
                        .select(Direction.EAST, false, idleVar.with(BlockModelGenerators.Y_ROT_90))
                        .select(Direction.SOUTH, false, idleVar.with(BlockModelGenerators.Y_ROT_180))
                        .select(Direction.WEST, false, idleVar.with(BlockModelGenerators.Y_ROT_270))
                        .select(Direction.NORTH, true, scanVar)
                        .select(Direction.EAST, true, scanVar.with(BlockModelGenerators.Y_ROT_90))
                        .select(Direction.SOUTH, true, scanVar.with(BlockModelGenerators.Y_ROT_180))
                        .select(Direction.WEST, true, scanVar.with(BlockModelGenerators.Y_ROT_270));
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(bay).with(dispatch));
        blockModels.registerSimpleItemModel(bay, idleId);
    }

    private static JsonObject buildResearchBayModel(boolean scanning) {
        JsonObject root = new JsonObject();
        root.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        String frontTex = id(scanning ? "block/research_bay_front_scanning" : "block/research_bay_front_idle").toString();
        textures.addProperty("particle", id("block/research_bay_side").toString());
        textures.addProperty("front", frontTex);
        textures.addProperty("side", id("block/research_bay_side").toString());
        textures.addProperty("top", id("block/research_bay_top").toString());
        textures.addProperty("inner", id("block/research_bay_inner").toString());
        root.add("textures", textures);

        JsonArray elements = new JsonArray();
        // Base pedestal [0,0,0]->[16,4,16]
        elements.add(rackElement(0, 0, 0, 16, 4, 16, "#front", "#side", "#side", "#side", "#inner", "#side"));
        // Top laser hood [0,13,0]->[16,16,16]
        elements.add(rackElement(0, 13, 0, 16, 16, 16, "#front", "#side", "#side", "#side", "#top", "#inner"));
        // Rear wall [0,4,13]->[16,13,16]
        elements.add(rackElement(0, 4, 13, 16, 13, 16, "#inner", "#side", "#side", "#side", "#inner", "#inner"));
        // Left & right scanner pillars [0,4,0]->[2,13,13] & [14,4,0]->[16,13,13]
        elements.add(rackElement(0, 4, 0, 2, 13, 13, "#front", "#inner", "#side", "#side", "#inner", "#inner"));
        elements.add(rackElement(14, 4, 0, 16, 13, 13, "#front", "#side", "#side", "#inner", "#inner", "#inner"));
        root.add("elements", elements);
        return root;
    }

    private void registerTopLoaderDrawer(BlockModelGenerators blockModels) {
        Block drawer = ModBlocks.TOPLOADER_DRAWER.get();
        PropertyDispatch.C2<MultiVariant, Direction, Integer> dispatch =
                PropertyDispatch.initial(
                        de.mts.beyondstorage.neoforge.block.TopLoaderDrawerBlock.FACING,
                        de.mts.beyondstorage.neoforge.block.TopLoaderDrawerBlock.BASE_U
                );
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (int baseU = de.mts.beyondstorage.neoforge.block.TopLoaderGeometry.MIN_BASE_U;
                 baseU <= de.mts.beyondstorage.neoforge.block.TopLoaderGeometry.MAX_BASE_U;
                 baseU++) {
                dispatch.select(facing, baseU, MultiVariant.of(new CustomBlockStateModelBuilder.Simple(
                        new de.mts.beyondstorage.neoforge.client.model.TopLoaderDrawerDynamicModel.Unbaked(facing, baseU)
                )));
            }
        }
        blockModels.blockStateOutput.accept(MultiVariantGenerator.dispatch(drawer).with(dispatch));
        // Technical proxy block has NO BlockItem and NO item model.
    }

    private void registerSwitches(ItemModelGenerators itemModels, Set<Item> custom3dItems) {
        Identifier template1u = id("item/template_switch_1u");
        Identifier templateCompact1u = id("item/template_switch_compact_1u");
        Identifier template2u = id("item/template_switch_2u");
        Identifier template4u = id("item/template_router_4u");
        Identifier template8u = id("item/template_router_8u");

        itemModels.modelOutput.accept(template1u, () -> buildRackSwitchTemplate(6.5, 9.5, 0.78));
        itemModels.modelOutput.accept(templateCompact1u, ModModelProvider::buildCompactSwitchTemplate);
        itemModels.modelOutput.accept(template2u, () -> buildRackSwitchTemplate(5.5, 10.5, 0.74));
        itemModels.modelOutput.accept(template4u, () -> buildRackSwitchTemplate(3.5, 12.5, 0.68));
        itemModels.modelOutput.accept(template8u, () -> buildRackSwitchTemplate(1.0, 15.0, 0.62));

        List<DeferredHolder<Item, ? extends Item>> legacySwitches = List.of(
                ModItems.SWITCH_A_T1, ModItems.SWITCH_A_T2, ModItems.SWITCH_A_T3,
                ModItems.SWITCH_A_T4, ModItems.SWITCH_A_T5, ModItems.SWITCH_A_T6,
                ModItems.SWITCH_B_T1, ModItems.SWITCH_B_T2, ModItems.SWITCH_B_T3,
                ModItems.SWITCH_B_T4, ModItems.SWITCH_B_T5, ModItems.SWITCH_B_T6,
                ModItems.ROUTER_MODULE
        );
        for (DeferredHolder<Item, ? extends Item> holder : legacySwitches) {
            String path = holder.getId().getPath();
            Identifier modelId = id("item/" + path);
            String tex = id("item/switch/" + path).toString();
            itemModels.modelOutput.accept(modelId, () -> buildSwitchChild(template1u, tex));
            itemModels.itemModelOutput.accept(holder.get(), ItemModelUtils.plainModel(modelId));
        }

        // Dynamically emit 3D models for every catalog switch and router SKU (skipping legacy 13).
        for (CatalogSkuSpec sku : MasterHardwareCatalog.allSkus()) {
            if (sku.hardwareDef() == null) {
                continue;
            }
            String category = sku.hardwareDef().category();
            if (!"switch".equals(category) && !"router".equals(category)) {
                continue;
            }
            DeferredItem<? extends Item> holder = ModItems.findRegisteredItem(sku.id());
            if (holder == null) {
                continue;
            }
            Item item = holder.get();
            if (!custom3dItems.add(item)) {
                continue;
            }
            String skuId = sku.id();
            int heightU = sku.hardwareDef().stats().heightU();
            int portsProvided = sku.hardwareDef().stats().portsProvided();
            Identifier chosenTemplate;
            if (heightU >= 8) {
                chosenTemplate = template8u;
            } else if (heightU >= 4) {
                chosenTemplate = template4u;
            } else if (heightU >= 2) {
                chosenTemplate = template2u;
            } else if (portsProvided <= 8 && !skuId.startsWith("rtr_") && !skuId.startsWith("router_")) {
                chosenTemplate = templateCompact1u;
            } else {
                chosenTemplate = template1u;
            }
            Identifier modelId = id("item/" + skuId);
            String tex = id("item/switch/" + skuId).toString();
            itemModels.modelOutput.accept(modelId, () -> buildSwitchChild(chosenTemplate, tex));
            itemModels.itemModelOutput.accept(item, ItemModelUtils.plainModel(modelId));
        }
    }

    private static JsonObject buildRackSwitchTemplate(double y0, double y1, double guiScale) {
        JsonObject root = new JsonObject();
        root.add("display", buildDisplay(guiScale));

        JsonObject textures = new JsonObject();
        textures.addProperty("particle", "#body");
        root.add("textures", textures);

        double[] topBottomUv = {0, 0, 16, 10};
        double[] frontUv = {0, 10, 16, 13};
        double[] backUv = {0, 13, 16, 16};
        double[] flankUv = {0, 13, 10, 16};
        double[] leftEarFaceUv = {0, 10, 1, 13};
        double[] rightEarFaceUv = {15, 10, 16, 13};
        double[] leftEarFlankUv = {0, 13, 1, 16};
        double[] rightEarFlankUv = {15, 13, 16, 16};
        double[] leftEarCapUv = {0, 13, 1, 14};
        double[] rightEarCapUv = {15, 13, 16, 14};

        JsonArray elements = new JsonArray();
        // Main rack body (SOUTH = front faceplate facing GUI camera at [30, 315, 0])
        elements.add(rackElementUv(1, y0, 3, 15, y1, 13,
                "#body", backUv,
                "#body", flankUv,
                "#body", frontUv,
                "#body", flankUv,
                "#body", topBottomUv,
                "#body", topBottomUv));
        // Left & right mounting rack ears
        elements.add(rackElementUv(0, y0, 12.25, 1, y1, 13,
                "#body", leftEarFaceUv,
                "#body", leftEarFlankUv,
                "#body", leftEarFaceUv,
                "#body", leftEarFlankUv,
                "#body", leftEarCapUv,
                "#body", leftEarCapUv));
        elements.add(rackElementUv(15, y0, 12.25, 16, y1, 13,
                "#body", rightEarFaceUv,
                "#body", rightEarFlankUv,
                "#body", rightEarFaceUv,
                "#body", rightEarFlankUv,
                "#body", rightEarCapUv,
                "#body", rightEarCapUv));
        root.add("elements", elements);
        return root;
    }

    private static JsonObject buildCompactSwitchTemplate() {
        JsonObject root = new JsonObject();
        root.add("display", buildDisplay(0.82));

        JsonObject textures = new JsonObject();
        textures.addProperty("particle", "#body");
        root.add("textures", textures);

        double[] topBottomUv = {0, 0, 16, 10};
        double[] frontUv = {0, 10, 16, 13};
        double[] backUv = {0, 13, 16, 16};
        double[] flankUv = {0, 13, 10, 16};

        JsonArray elements = new JsonArray();
        // Compact desktop 4P-8P switch housing (no 19" rack ears)
        elements.add(rackElementUv(2.5, 6.5, 4.5, 13.5, 9.25, 12.5,
                "#body", backUv,
                "#body", flankUv,
                "#body", frontUv,
                "#body", flankUv,
                "#body", topBottomUv,
                "#body", topBottomUv));
        root.add("elements", elements);
        return root;
    }

    private static JsonObject buildSwitchChild(Identifier templateId, String bodyTex) {
        JsonObject root = new JsonObject();
        root.addProperty("parent", templateId.toString());
        JsonObject textures = new JsonObject();
        textures.addProperty("body", bodyTex);
        textures.addProperty("particle", bodyTex);
        root.add("textures", textures);
        return root;
    }

    private void registerModules(ItemModelGenerators itemModels) {
        Identifier template2u = id("item/template_module_2u");
        Identifier template4u = id("item/template_module_4u");
        Identifier template8u = id("item/template_module_8u");
        Identifier template16u = id("item/template_module_16u");
        itemModels.modelOutput.accept(template2u, () -> buildModuleTemplate(5.5, 10.5));
        itemModels.modelOutput.accept(template4u, () -> buildModuleTemplate(3.5, 12.5));
        itemModels.modelOutput.accept(template8u, () -> buildModuleTemplate(1.0, 15.0));
        itemModels.modelOutput.accept(template16u, () -> buildModuleTemplate(0.0, 16.0));

        registerModuleChild(itemModels, ModItems.COOLING_MODULE_2U, template2u);
        registerModuleChild(itemModels, ModItems.POWER_MODULE_2U, template2u);
        registerModuleChild(itemModels, ModItems.POWER_MODULE_4U, template4u);
        registerModuleChild(itemModels, ModItems.POWER_MODULE_8U, template8u);
        registerModuleChild(itemModels, ModItems.POWER_MODULE_16U, template16u);
        registerModuleChild(itemModels, ModItems.POWER_MODULE_CREATIVE_8U, template8u);
    }

    private void registerModuleChild(
            ItemModelGenerators itemModels,
            DeferredHolder<Item, ? extends Item> holder,
            Identifier templateId
    ) {
        String path = holder.getId().getPath();
        Identifier modelId = id("item/" + path);
        String frontTex = id("item/module/" + path).toString();
        itemModels.modelOutput.accept(modelId, () -> buildModuleChild(templateId, frontTex));
        itemModels.itemModelOutput.accept(holder.get(), ItemModelUtils.plainModel(modelId));
    }

    private static JsonObject buildModuleTemplate(double y0, double y1) {
        JsonObject root = new JsonObject();
        root.add("display", buildDisplay(0.68));

        JsonObject textures = new JsonObject();
        textures.addProperty("particle", "#front");
        textures.addProperty("outer", id("item/chassis/chassis_outer").toString());
        root.add("textures", textures);

        double[] frontUv = {0, 8, 16, 16};
        double[] topUv = {0, 0, 16, 8};

        JsonArray elements = new JsonArray();
        // Module body (SOUTH = front, UP = top grille/vents)
        elements.add(rackElementUv(1, y0, 3, 15, y1, 13,
                "#outer", null,
                "#outer", null,
                "#front", frontUv,
                "#outer", null,
                "#front", topUv,
                "#outer", null));
        // Left & right rack ears
        elements.add(cuboid(0, y0, 12.25, 1, y1, 13, "#outer"));
        elements.add(cuboid(15, y0, 12.25, 16, y1, 13, "#outer"));
        root.add("elements", elements);
        return root;
    }

    private static JsonObject buildModuleChild(Identifier templateId, String frontTex) {
        JsonObject root = new JsonObject();
        root.addProperty("parent", templateId.toString());
        JsonObject textures = new JsonObject();
        textures.addProperty("front", frontTex);
        textures.addProperty("particle", frontTex);
        root.add("textures", textures);
        return root;
    }

    private void registerChassis(ItemModelGenerators itemModels) {
        registerChassisItem(itemModels, ModItems.CHASSIS_1U, 6.5, 9.5, 0.78, false, false, null, false);
        registerChassisItem(itemModels, ModItems.CHASSIS_2U, 5.5, 10.5, 0.74, true, false, null, false);
        registerChassisItem(itemModels, ModItems.CHASSIS_3U, 4.5, 11.5, 0.70, true, false, null, false);
        registerChassisItem(itemModels, ModItems.CHASSIS_4U, 3.5, 12.5, 0.68, true, false, null, false);
        registerChassisItem(itemModels, ModItems.CHASSIS_2U_SXM, 5.5, 10.5, 0.74, true, false, new double[][]{
                {1.5, 6.0, 4.0, 2.25, 7.0, 12.8},
                {13.75, 6.0, 4.0, 14.5, 7.0, 12.8}
        }, false);
        registerChassisItem(itemModels, ModItems.CHASSIS_3U_SXM, 4.5, 11.5, 0.70, true, false, new double[][]{
                {1.5, 5.0, 4.0, 2.25, 6.25, 12.8},
                {13.75, 5.0, 4.0, 14.5, 6.25, 12.8}
        }, false);
        registerChassisItem(itemModels, ModItems.CHASSIS_4U_SXM, 3.5, 12.5, 0.68, true, false, new double[][]{
                {1.5, 4.0, 4.0, 2.25, 5.0, 12.8},
                {13.75, 4.0, 4.0, 14.5, 5.0, 12.8},
                {1.5, 6.5, 4.0, 2.25, 7.5, 12.8},
                {13.75, 6.5, 4.0, 14.5, 7.5, 12.8}
        }, false);
        registerChassisItem(itemModels, ModItems.CHASSIS_4U_BLADE, 3.5, 12.5, 0.68, false, true, null, true);

        Identifier clusterModelId = id("item/" + ModItems.CHASSIS_4U_STORAGE_CLUSTER.getId().getPath());
        itemModels.modelOutput.accept(clusterModelId, ModModelProvider::buildStorageClusterChassisModel);
        itemModels.itemModelOutput.accept(ModItems.CHASSIS_4U_STORAGE_CLUSTER.get(), ItemModelUtils.plainModel(clusterModelId));
    }

    private static JsonObject buildStorageClusterChassisModel() {
        JsonObject root = buildChassisModel(3.5, 12.5, 0.68, true, false, null, false);
        JsonArray elements = root.getAsJsonArray("elements");
        // Front 3x2 modular drive-bay cage mullions for the 4U storage cluster
        elements.add(cuboid(5.0, 4.0, 11.75, 5.5, 12.0, 12.75, "#rail"));
        elements.add(cuboid(10.5, 4.0, 11.75, 11.0, 12.0, 12.75, "#rail"));
        elements.add(cuboid(1.5, 7.75, 11.75, 14.5, 8.25, 12.75, "#rail"));
        // Side internal mid-tier shelf guide rails
        elements.add(cuboid(1.5, 7.75, 3.5, 2.25, 8.25, 11.75, "#rail"));
        elements.add(cuboid(13.75, 7.75, 3.5, 14.5, 8.25, 11.75, "#rail"));
        return root;
    }

    private void registerChassisItem(
            ItemModelGenerators itemModels,
            DeferredHolder<Item, ? extends Item> holder,
            double y0,
            double y1,
            double guiScale,
            boolean rearBrace,
            boolean closedLid,
            double[][] copperPipes,
            boolean bladeDividers
    ) {
        Identifier modelId = id("item/" + holder.getId().getPath());
        itemModels.modelOutput.accept(modelId,
                () -> buildChassisModel(y0, y1, guiScale, rearBrace, closedLid, copperPipes, bladeDividers));
        itemModels.itemModelOutput.accept(holder.get(), ItemModelUtils.plainModel(modelId));
    }

    private static JsonObject buildChassisModel(
            double y0,
            double y1,
            double guiScale,
            boolean rearBrace,
            boolean closedLid,
            double[][] copperPipes,
            boolean bladeDividers
    ) {
        JsonObject root = new JsonObject();
        root.add("display", buildDisplay(guiScale));

        String outerTex = id("item/chassis/chassis_outer").toString();
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", outerTex);
        textures.addProperty("outer", outerTex);
        textures.addProperty("inner", id("item/chassis/chassis_inner").toString());
        textures.addProperty("rail", id("item/chassis/chassis_rail").toString());
        textures.addProperty("copper", id("item/chassis/chassis_copper").toString());
        root.add("textures", textures);

        JsonArray elements = new JsonArray();
        // Floor plate
        elements.add(rackElement(1, y0, 3, 15, y0 + 0.5, 13,
                "#outer", "#outer", "#outer", "#outer", "#inner", "#outer"));
        // Left & right 0.5px side walls
        elements.add(rackElement(1, y0 + 0.5, 3, 1.5, y1, 13,
                "#outer", "#inner", "#outer", "#outer", "#outer", "#outer"));
        elements.add(rackElement(14.5, y0 + 0.5, 3, 15, y1, 13,
                "#outer", "#outer", "#outer", "#inner", "#outer", "#outer"));
        // Back wall
        elements.add(rackElement(1.5, y0 + 0.5, 3, 14.5, y1, 3.5,
                "#outer", "#outer", "#inner", "#outer", "#outer", "#outer"));
        // 2 inner floor guide rails
        elements.add(cuboid(2.5, y0 + 0.5, 3.5, 3.5, y0 + 1.0, 12.5, "#rail"));
        elements.add(cuboid(12.5, y0 + 0.5, 3.5, 13.5, y0 + 1.0, 12.5, "#rail"));
        // Left & right rack ears
        elements.add(cuboid(0, y0, 12.25, 1, y1, 13, "#rail"));
        elements.add(cuboid(15, y0, 12.25, 16, y1, 13, "#rail"));

        if (closedLid) {
            elements.add(rackElement(1.5, y1 - 0.5, 3.5, 14.5, y1, 13,
                    "#outer", "#outer", "#outer", "#outer", "#outer", "#inner"));
        } else if (rearBrace) {
            elements.add(rackElement(1.5, y1 - 0.5, 3.5, 14.5, y1, 5.0,
                    "#outer", "#outer", "#outer", "#outer", "#outer", "#inner"));
        }

        if (copperPipes != null) {
            for (double[] p : copperPipes) {
                elements.add(cuboid(p[0], p[1], p[2], p[3], p[4], p[5], "#copper"));
            }
        }

        if (bladeDividers) {
            elements.add(cuboid(4.25, 4.0, 3.5, 4.75, 12.0, 12.8, "#rail"));
            elements.add(cuboid(7.75, 4.0, 3.5, 8.25, 12.0, 12.8, "#rail"));
            elements.add(cuboid(11.25, 4.0, 3.5, 11.75, 12.0, 12.8, "#rail"));
        }

        root.add("elements", elements);
        return root;
    }

    private void registerActiveCoolingTower(BlockModelGenerators blockModels) {
        Block tower = ModBlocks.ACTIVE_COOLING_TOWER.get();
        Identifier offId = id("block/active_cooling_tower_off");
        Identifier airId = id("block/active_cooling_tower_air");
        Identifier fluidId = id("block/active_cooling_tower_fluid");
        Identifier invId = id("block/active_cooling_tower_inventory");

        blockModels.modelOutput.accept(offId, () -> buildActiveCoolingTowerTunnelModel(0, false));
        blockModels.modelOutput.accept(airId, () -> buildActiveCoolingTowerTunnelModel(1, false));
        blockModels.modelOutput.accept(fluidId, () -> buildActiveCoolingTowerTunnelModel(2, false));
        blockModels.modelOutput.accept(invId, () -> buildActiveCoolingTowerTunnelModel(2, true));

        MultiVariant offVar = BlockModelGenerators.plainVariant(offId);
        MultiVariant airVar = BlockModelGenerators.plainVariant(airId);
        MultiVariant fluidVar = BlockModelGenerators.plainVariant(fluidId);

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
        blockModels.registerSimpleItemModel(tower, invId);
    }

    private static JsonObject buildActiveCoolingTowerTunnelModel(int mode, boolean includeStaticFan) {
        String sideTex = id("block/active_cooling_tower_side_" + switch (mode) {
            case 1 -> "air";
            case 2 -> "fluid";
            default -> "off";
        }).toString();
        String topTex = id("block/active_cooling_tower_top").toString();
        String flangeTex = id("block/active_cooling_tower_flange").toString();
        String heatExTex = id("block/active_cooling_tower_heat_exchanger").toString();
        String grilleTex = id("block/active_cooling_tower_grille").toString();

        JsonObject root = new JsonObject();
        root.addProperty("parent", "minecraft:block/block");
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", sideTex);
        textures.addProperty("side", sideTex);
        textures.addProperty("top", topTex);
        textures.addProperty("flange", flangeTex);
        textures.addProperty("heat_exchanger", heatExTex);
        textures.addProperty("grille", grilleTex);
        if (includeStaticFan) {
            textures.addProperty("fan", id("block/active_cooling_tower_fan_item").toString());
        }
        root.add("textures", textures);

        JsonArray elements = new JsonArray();
        // Front coupling flange frame (Z = 0..2), central [2..14, 2..14] completely open
        elements.add(cuboid(0, 0, 0, 16, 2, 2, "#flange"));
        elements.add(cuboid(0, 14, 0, 16, 16, 2, "#flange"));
        elements.add(cuboid(0, 2, 0, 2, 14, 2, "#flange"));
        elements.add(cuboid(14, 2, 0, 16, 14, 2, "#flange"));

        // Four hollow tunnel walls (Z = 2..16), keeping [2..14, 2..14] open
        elements.add(rackElement(0, 0, 2, 16, 2, 16, "#flange", "#side", "#flange", "#side", "#top", "#top"));
        elements.add(rackElement(0, 14, 2, 16, 16, 16, "#flange", "#side", "#flange", "#side", "#top", "#top"));

        JsonObject westWall = rackElement(0, 2, 2, 2, 14, 16, "#flange", "#flange", "#flange", "#side", "#top", "#top");
        JsonObject eastWall = rackElement(14, 2, 2, 16, 14, 16, "#flange", "#side", "#flange", "#flange", "#top", "#top");
        if (mode == 2) {
            westWall.getAsJsonObject("faces").getAsJsonObject("west").addProperty("light_emission", 15);
            eastWall.getAsJsonObject("faces").getAsJsonObject("east").addProperty("light_emission", 15);
        }
        elements.add(westWall);
        elements.add(eastWall);

        // Internal dark heat-exchanger partition wall closing off front half (Z = 8.0..8.8, X = 1..15, Y = 1..15)
        elements.add(cuboid(1, 1, 8.0, 15, 15, 8.8, "#heat_exchanger"));

        // Orthogonal protective steel grille framing 4 symmetric fan windows (Z = 14.6..15.4)
        // Outer perimeter frame
        elements.add(cuboid(1.8, 1.8, 14.6, 14.2, 2.5, 15.4, "#grille"));
        elements.add(cuboid(1.8, 13.5, 14.6, 14.2, 14.2, 15.4, "#grille"));
        elements.add(cuboid(1.8, 2.5, 14.6, 2.5, 13.5, 15.4, "#grille"));
        elements.add(cuboid(13.5, 2.5, 14.6, 14.2, 13.5, 15.4, "#grille"));
        // 1 px center cross dividing rear into 4 symmetric fan windows
        elements.add(cuboid(7.5, 2.5, 14.6, 8.5, 13.5, 15.4, "#grille"));
        elements.add(cuboid(2.5, 7.5, 14.6, 13.5, 8.5, 15.4, "#grille"));
        // Thin horizontal guard bar per quadrant centered across each fan window
        elements.add(cuboid(2.5, 4.3, 14.7, 7.5, 4.7, 15.3, "#grille"));
        elements.add(cuboid(8.5, 4.3, 14.7, 13.5, 4.7, 15.3, "#grille"));
        elements.add(cuboid(2.5, 11.3, 14.7, 7.5, 11.7, 15.3, "#grille"));
        elements.add(cuboid(8.5, 11.3, 14.7, 13.5, 11.7, 15.3, "#grille"));

        if (includeStaticFan) {
            JsonObject fanPlate = new JsonObject();
            JsonArray from = new JsonArray();
            from.add(2); from.add(2); from.add(10.5);
            JsonArray to = new JsonArray();
            to.add(14); to.add(14); to.add(10.7);
            fanPlate.add("from", from);
            fanPlate.add("to", to);
            JsonObject faces = new JsonObject();
            JsonObject fNorth = new JsonObject();
            fNorth.addProperty("texture", "#fan");
            JsonArray uv = new JsonArray();
            uv.add(0); uv.add(0); uv.add(16); uv.add(16);
            fNorth.add("uv", uv);
            JsonObject fSouth = fNorth.deepCopy();
            faces.add("north", fNorth);
            faces.add("south", fSouth);
            fanPlate.add("faces", faces);
            elements.add(fanPlate);
        }

        root.add("elements", elements);
        return root;
    }

    private void registerBezels(ItemModelGenerators itemModels) {
        Identifier templateId = id("item/template_bezel_3d");
        itemModels.modelOutput.accept(templateId, ModModelProvider::buildBezel3dTemplate);

        List<DeferredHolder<Item, ? extends Item>> bezelItems = List.of(
                ModItems.BEZEL_PROLINE,
                ModItems.BEZEL_POWEREDGE,
                ModItems.BEZEL_THINKSYS,
                ModItems.BEZEL_UNIFI_ALU,
                ModItems.BEZEL_OBSIDIAN_MESH,
                ModItems.BEZEL_SUPERMICRO,
                ModItems.BEZEL_CISCO_UCS,
                ModItems.BEZEL_FUJITSU_PRIMERGY,
                ModItems.BEZEL_IBM_POWER,
                ModItems.BEZEL_APPLE_XSERVE
        );
        for (DeferredHolder<Item, ? extends Item> holder : bezelItems) {
            String path = holder.getId().getPath();
            String shortName = path.substring("bezel_".length());
            Identifier modelId = id("item/" + path);
            String frontTex = id("item/server/server_front_" + shortName).toString();
            itemModels.modelOutput.accept(modelId, () -> buildServerBezelChild(templateId, frontTex));
            itemModels.itemModelOutput.accept(holder.get(), ItemModelUtils.plainModel(modelId));
        }
    }

    private static JsonObject buildBezel3dTemplate() {
        JsonObject root = new JsonObject();
        root.add("display", buildDisplay(0.85));

        String outerTex = id("item/chassis/chassis_outer").toString();
        String railTex = id("item/chassis/chassis_rail").toString();
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", outerTex);
        textures.addProperty("outer", outerTex);
        textures.addProperty("rail", railTex);
        textures.addProperty("front", id("item/server/server_front_bare").toString());
        root.add("textures", textures);

        double[] fullFrontUv = {0, 0, 16, 16};
        JsonArray elements = new JsonArray();
        // Extruded 3D bezel faceplate [1, 5.5, 7.2] -> [15, 10.5, 8.2]
        elements.add(rackElementUv(1, 5.5, 7.2, 15, 10.5, 8.2,
                "#outer", null,
                "#outer", null,
                "#front", fullFrontUv,
                "#outer", null,
                "#outer", null,
                "#outer", null));
        // Left & right 3D latch ears
        elements.add(cuboid(0.2, 5.7, 8.2, 1.0, 10.3, 9.2, "#rail"));
        elements.add(cuboid(15.0, 5.7, 8.2, 15.8, 10.3, 9.2, "#rail"));
        // Protruding 3D front accent relief bar
        elements.add(cuboid(2.5, 6.8, 6.7, 6.0, 9.2, 7.2, "#rail"));
        root.add("elements", elements);
        return root;
    }

    private void registerServers(ItemModelGenerators itemModels) {
        registerServerItem(itemModels, ModItems.SERVER_1U, 6.5, 9.5, 0.78);
        registerServerItem(itemModels, ModItems.SERVER_2U, 5.5, 10.5, 0.74);
        registerServerItem(itemModels, ModItems.SERVER_3U, 4.5, 11.5, 0.70);
        registerServerItem(itemModels, ModItems.SERVER_4U, 3.5, 12.5, 0.68);
    }

    private void registerServerItem(
            ItemModelGenerators itemModels,
            DeferredHolder<Item, ? extends Item> holder,
            double y0,
            double y1,
            double guiScale
    ) {
        String name = holder.getId().getPath();
        Identifier bareId = id("item/" + name);
        String bareFrontTex = id("item/server/server_front_bare").toString();
        itemModels.modelOutput.accept(bareId, () -> buildServerModel(y0, y1, guiScale, bareFrontTex));

        List<SelectItemModel.SwitchCase<String>> cases = new ArrayList<>(BezelCatalog.PATHS.size());
        for (String bezelPath : BezelCatalog.PATHS) {
            String shortName = bezelPath.substring("bezel_".length());
            Identifier variantId = id("item/" + name + "_bezel_" + shortName);
            String frontTex = id("item/server/server_front_" + shortName).toString();
            itemModels.modelOutput.accept(variantId, () -> buildServerBezelChild(bareId, frontTex));
            cases.add(ItemModelUtils.when(bezelPath, ItemModelUtils.plainModel(variantId)));
        }

        itemModels.itemModelOutput.accept(
                holder.get(),
                ItemModelUtils.select(
                        new ServerBezelSelectProperty(),
                        ItemModelUtils.plainModel(bareId),
                        cases
                )
        );
    }

    private static JsonObject buildServerModel(double y0, double y1, double guiScale, String frontTex) {
        JsonObject root = new JsonObject();
        root.add("display", buildDisplay(guiScale));

        String outerTex = id("item/chassis/chassis_outer").toString();
        JsonObject textures = new JsonObject();
        textures.addProperty("particle", outerTex);
        textures.addProperty("outer", outerTex);
        textures.addProperty("rail", id("item/chassis/chassis_rail").toString());
        textures.addProperty("front", frontTex);
        root.add("textures", textures);

        double[] fullFrontUv = {0, 0, 16, 16};
        JsonArray elements = new JsonArray();
        // Closed server body (SOUTH = front faceplate)
        elements.add(rackElementUv(1, y0, 3, 15, y1, 13,
                "#outer", null,
                "#outer", null,
                "#front", fullFrontUv,
                "#outer", null,
                "#outer", null,
                "#outer", null));
        // Left & right rack ears
        elements.add(cuboid(0, y0, 12.25, 1, y1, 13, "#rail"));
        elements.add(cuboid(15, y0, 12.25, 16, y1, 13, "#rail"));
        root.add("elements", elements);
        return root;
    }

    private static JsonObject buildServerBezelChild(Identifier parentId, String frontTex) {
        JsonObject root = new JsonObject();
        root.addProperty("parent", parentId.toString());
        JsonObject textures = new JsonObject();
        textures.addProperty("front", frontTex);
        root.add("textures", textures);
        return root;
    }

    private static JsonObject buildDisplay(double guiScale) {
        JsonObject display = new JsonObject();
        display.add("gui", displayTransform(30, 315, 0, 0, 0, 0, guiScale, guiScale, guiScale));
        display.add("ground", displayTransform(0, 0, 0, 0, 3, 0, 0.25, 0.25, 0.25));
        display.add("fixed", displayTransform(0, 0, 0, 0, 0, 0, 0.5, 0.5, 0.5));
        display.add("thirdperson_righthand", displayTransform(75, 45, 0, 0, 2.5, 0, 0.375, 0.375, 0.375));
        display.add("firstperson_righthand", displayTransform(0, 45, 0, 0, 0, 0, 0.4, 0.4, 0.4));
        return display;
    }

    private static JsonObject displayTransform(
            double rx, double ry, double rz,
            double tx, double ty, double tz,
            double sx, double sy, double sz
    ) {
        JsonObject obj = new JsonObject();
        JsonArray rot = new JsonArray();
        rot.add(rx);
        rot.add(ry);
        rot.add(rz);
        JsonArray trans = new JsonArray();
        trans.add(tx);
        trans.add(ty);
        trans.add(tz);
        JsonArray scale = new JsonArray();
        scale.add(sx);
        scale.add(sy);
        scale.add(sz);
        obj.add("rotation", rot);
        obj.add("translation", trans);
        obj.add("scale", scale);
        return obj;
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
