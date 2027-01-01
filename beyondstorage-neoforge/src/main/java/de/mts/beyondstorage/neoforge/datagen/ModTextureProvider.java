package de.mts.beyondstorage.neoforge.datagen;

import com.google.common.hash.HashCode;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.core.controlplane.ApHardwareTier;
import de.mts.beyondstorage.neoforge.catalog.CatalogSkuSpec;
import de.mts.beyondstorage.neoforge.catalog.MasterHardwareCatalog;
import de.mts.beyondstorage.neoforge.datagen.texture.CableAndTrayIconDrawer;
import de.mts.beyondstorage.neoforge.datagen.texture.ComputeHardwareIconDrawer;
import de.mts.beyondstorage.neoforge.datagen.texture.EnterpriseNetworkIconDrawer;
import de.mts.beyondstorage.neoforge.datagen.texture.ExpansionAndPeriphIconDrawer;
import de.mts.beyondstorage.neoforge.datagen.texture.MaterialIconDrawer;
import de.mts.beyondstorage.neoforge.datagen.texture.OreAndWorldIconDrawer;
import de.mts.beyondstorage.neoforge.datagen.texture.Switch3dTextureDrawer;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModItems;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredHolder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Generates clean 16x16 industrial placeholder PNG textures in the Beyond Storage datacenter
 * palette (anthracite {@code #1A1E26}, brushed steel {@code #3B4454}, ceramic {@code #9AA3B0},
 * copper {@code #C87D4B}, gold {@code #D4A745}, T1-T6 tier stripes, and process fluid colors)
 * so every block and item renders cleanly without missing-texture checkerboards.
 */
public final class ModTextureProvider implements DataProvider {
    private static final int VOID_DARK = 0xFF0C0E12;
    private static final int BG_DEEP = 0xFF0F1115;
    private static final int PANEL_DARK = 0xFF151920;
    private static final int ANTHRACITE = 0xFF1A1E26;
    private static final int SLATE = 0xFF232934;
    private static final int STEEL = 0xFF3B4454;
    private static final int STEEL_LIGHT = 0xFF556175;
    private static final int CERAMIC = 0xFF9AA3B0;
    private static final int COPPER = 0xFFC87D4B;
    private static final int COPPER_DARK = 0xFF9A5B32;
    private static final int GOLD = 0xFFD4A745;
    private static final int PCB_GREEN = 0xFF1E4D3B;
    private static final int PCB_DARK = 0xFF162C38;
    private static final int MONOSILICON = 0xFFCBD5E1;
    private static final int PHOTONIC = 0xFFA855F7;
    private static final int COOLANT = 0xFF06B6D4;
    private static final int COOLANT_DIM = 0xFF0E7490;
    private static final int LED_CYAN = 0xFF22D3EE;
    private static final int LED_EMERALD = 0xFF10B981;
    private static final int LED_AMBER = 0xFFF59E0B;
    private static final int LED_CRIMSON = 0xFFEF4444;

    private static final int[] TIER_COLORS = {
            0xFF94A3B8, // T1
            0xFF22C55E, // T2
            0xFF3B82F6, // T3
            0xFFA855F7, // T4
            0xFFF59E0B, // T5
            0xFF06B6D4  // T6
    };

    private static final int[] SWITCH_BODY_COLORS = {
            0xFF1E3A5F, // T1 Netgear
            0xFFC8D0DA, // T2 UniFi
            0xFF232730, // T3 HPE Aruba
            0xFF1F4E5F, // T4 Cisco
            0xFF384152, // T5 Arista
            0xFF12151C  // T6 Core
    };

    private static final int[] SWITCH_ACCENT_COLORS = {
            0xFF38BDF8, // T1 Netgear
            0xFF22D3EE, // T2 UniFi
            0xFFF97316, // T3 HPE Aruba
            0xFF06B6D4, // T4 Cisco
            0xFF8B5CF6, // T5 Arista
            0xFFE11D48  // T6 Core
    };

    private static final int BEZEL_PROLINE_EMERALD = 0xFF10B981;
    private static final int BEZEL_POWEREDGE_DARK = 0xFF1E242E;
    private static final int BEZEL_POWEREDGE_MID = 0xFF64748B;
    private static final int BEZEL_POWEREDGE_LIGHT = 0xFF94A3B8;
    private static final int BEZEL_POWEREDGE_BLUE = 0xFF38BDF8;
    private static final int BEZEL_THINKSYS_RED = 0xFFDC2626;
    private static final int BEZEL_UNIFI_ALU = 0xFFD1D8E2;
    private static final int COPPER_SPECULAR = 0xFFD99566;
    private static final int CHASSIS_INNER_DARK = 0xFF101319;
    private static final int OBSIDIAN_MESH_DARK = 0xFF0E1117;
    private static final int OBSIDIAN_MESH_MID = 0xFF1B2029;
    private static final int TRANSPARENT = 0x00000000;

    private record RackModuleAtlases(BufferedImage base, BufferedImage emissive) {
    }

    private final PackOutput output;

    public ModTextureProvider(PackOutput output) {
        this.output = output;
    }

    @Override
    public CompletableFuture<?> run(CachedOutput cachedOutput) {
        Path texturesRoot = this.output.getOutputFolder(PackOutput.Target.RESOURCE_PACK)
                .resolve(BeyondStorageMod.MOD_ID)
                .resolve("textures");
        List<CompletableFuture<?>> tasks = new ArrayList<>();

        // Block textures
        for (DeferredHolder<?, ?> entry : ModBlocks.BLOCKS.getEntries()) {
            String path = entry.getId().getPath();
            if ("server_rack".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/server_rack_rail_front.png"), drawRackRailFront()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/server_rack_side.png"), drawRackSide()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/server_rack_inner.png"), drawRackInnerRail()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/server_rack_back_mesh.png"), drawRackBackMesh()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/server_rack_back.png"), drawRackBackExterior()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/server_rack_top.png"), drawRackTop()));
                RackModuleAtlases atlases = drawRackModulesAtlases();
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/rack_modules.png"), atlases.base()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/rack_modules_emissive.png"), atlases.emissive()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/rack_front_modules.png"), drawRackFrontModulesAtlas()));
                tasks.add(saveText(cachedOutput, texturesRoot.resolve("block/rack_front_modules.png.mcmeta"),
                        "{\"animation\":{\"frametime\":2,\"width\":64,\"height\":64}}\n"));
            } else if ("toploader_drawer".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/toploader_drawer.png"), drawTopLoaderDrawerAtlas()));
            } else if ("cooling_tower".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/cooling_tower_side.png"), drawCoolingTowerSide()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/cooling_tower_top.png"), drawCoolingTowerTop()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/cooling_tower_front_off.png"), drawCoolingTowerFront(0)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/cooling_tower_front_air.png"), drawCoolingTowerFront(1)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/cooling_tower_front_fluid.png"), drawCoolingTowerFront(2)));
            } else if ("active_cooling_tower".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/active_cooling_tower_side_off.png"), drawActiveCoolingTowerSide(0)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/active_cooling_tower_side_air.png"), drawActiveCoolingTowerSide(1)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/active_cooling_tower_side_fluid.png"), drawActiveCoolingTowerSide(2)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/active_cooling_tower_top.png"), drawActiveCoolingTowerTop()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/active_cooling_tower_flange.png"), drawActiveCoolingTowerFlange()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/active_cooling_tower_fan_item.png"), drawActiveCoolingTowerFanItem()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/active_cooling_tower_heat_exchanger.png"), drawActiveCoolingTowerHeatExchanger()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/active_cooling_tower_grille.png"), drawActiveCoolingTowerGrille()));
            } else if ("network_cable".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/network_cable.png"), drawNetworkCable()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/network_cable_collar.png"), drawNetworkCableCollar()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/cable_white.png"), drawCableWhite()));
            } else if ("cable_tray".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/cable_tray.png"), CableAndTrayIconDrawer.drawCableTrayBlock()));
                for (de.mts.beyondstorage.core.cabling.CableSpec spec : de.mts.beyondstorage.core.cabling.CablePalette.allSpecs()) {
                    tasks.add(savePng(
                            cachedOutput,
                            texturesRoot.resolve("block/cable_" + spec.id() + ".png"),
                            CableAndTrayIconDrawer.drawCableSheathBlock(spec)
                    ));
                }
            } else if ("machine_gate".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/machine_gate.png"), drawMachineGateSide()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/machine_gate_plate.png"), drawMachineGatePlate()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/machine_gate_offline.png"), drawMachineGateFace(ANTHRACITE)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/machine_gate_active.png"), drawMachineGateFace(LED_EMERALD)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/machine_gate_paused.png"), drawMachineGateFace(LED_AMBER)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/machine_gate_no_port.png"), drawMachineGateFace(LED_CRIMSON)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/machine_gate.png"), drawMachineGateItem()));
            } else if ("access_point".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/access_point.png"), drawAccessPoint()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/access_point_side.png"), drawAccessPointSide()));
            } else if ("ap_wifi6_1g".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/ap_wifi6_1g_top.png"),
                        EnterpriseNetworkIconDrawer.drawApTop(ApHardwareTier.WIFI6_1G)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/ap_wifi6_1g_side.png"),
                        EnterpriseNetworkIconDrawer.drawApSide(ApHardwareTier.WIFI6_1G)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/ap_enterprise_bottom.png"),
                        EnterpriseNetworkIconDrawer.drawApBottom()));
            } else if ("ap_wifi7_10g".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/ap_wifi7_10g_top.png"),
                        EnterpriseNetworkIconDrawer.drawApTop(ApHardwareTier.WIFI7_10G)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/ap_wifi7_10g_side.png"),
                        EnterpriseNetworkIconDrawer.drawApSide(ApHardwareTier.WIFI7_10G)));
            } else if ("ap_enterprise_25g".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/ap_enterprise_25g_top.png"),
                        EnterpriseNetworkIconDrawer.drawApTop(ApHardwareTier.ENTERPRISE_25G)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/ap_enterprise_25g_side.png"),
                        EnterpriseNetworkIconDrawer.drawApSide(ApHardwareTier.ENTERPRISE_25G)));
            } else if ("condensate_extractor".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/condensate_extractor.png"), drawCondensateExtractorFront()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/condensate_extractor_side.png"), drawCondensateExtractorSide()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/condensate_extractor_top.png"), drawCondensateExtractorTop()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/condensate_extractor_cavity.png"), drawCondensateExtractorCavity()));
            } else if ("terminal".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/terminal_front_online.png"), drawTerminalFront(true)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/terminal_front_offline.png"), drawTerminalFront(false)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/terminal_side.png"), drawTerminalSide()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/terminal_back.png"), drawTerminalBack()));
            } else if ("silica_matrix".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/silica_matrix.png"), drawSilicaMatrix(STEEL)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/silica_matrix_silicon.png"), drawSilicaMatrix(MONOSILICON)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/silica_matrix_photonic.png"), drawSilicaMatrix(PHOTONIC)));
            } else if ("silicon_stalactite".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/silicon_stalactite_age0.png"), drawStalactiteVariant(0, MONOSILICON, 0xFF94A3B8)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/silicon_stalactite_age1.png"), drawStalactiteVariant(1, MONOSILICON, 0xFF94A3B8)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/silicon_stalactite_age2.png"), drawStalactiteVariant(2, MONOSILICON, 0xFF94A3B8)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/silicon_stalactite_photonic_age0.png"), drawStalactiteVariant(0, PHOTONIC, 0xFF7E22CE)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/silicon_stalactite_photonic_age1.png"), drawStalactiteVariant(1, PHOTONIC, 0xFF7E22CE)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/silicon_stalactite_photonic_age2.png"), drawStalactiteVariant(2, PHOTONIC, 0xFF7E22CE)));
            } else if ("condensate_basin".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/condensate_basin.png"), drawBasinExterior()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/condensate_basin_inner.png"), drawBasinInner()));
            } else if ("wafer_press".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/wafer_press.png"), drawWaferPressSide(false)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/wafer_press_working.png"), drawWaferPressSide(true)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/wafer_press_bed.png"), drawWaferPressBed()));
            } else if ("server_bench".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/server_bench_top.png"), drawServerBenchTop()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/server_bench_front.png"), drawServerBenchFront()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/server_bench_side.png"), drawServerBenchSide()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/server_bench_bottom.png"), drawServerBenchBottom()));
            } else if ("research_bay".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/research_bay_front_idle.png"), drawResearchBayFront(false)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/research_bay_front_scanning.png"), drawResearchBayFront(true)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/research_bay_side.png"), drawResearchBaySide()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/research_bay_top.png"), drawResearchBayTop()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/research_bay_inner.png"), drawResearchBayInner()));
            } else if ("silicate_ore".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/silicate_ore.png"), OreAndWorldIconDrawer.drawSilicateOre()));
            } else if ("deepslate_silicate_ore".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/deepslate_silicate_ore.png"), OreAndWorldIconDrawer.drawDeepslateSilicateOre()));
            } else if ("creative_item_pool".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/creative_item_pool.png"), drawCreativeBenchmarkBlock(true)));
            } else if ("creative_item_drain".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/creative_item_drain.png"), drawCreativeBenchmarkBlock(false)));
            } else {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/" + path + ".png"), drawMachineBlock(path)));
            }
        }

        // Item textures (every non-BlockItem)
        for (DeferredHolder<Item, ? extends Item> entry : ModItems.ITEMS.getEntries()) {
            Item item = entry.get();
            if (item instanceof BlockItem) {
                continue;
            }
            String path = entry.getId().getPath();
            tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/" + path + ".png"), drawItem(path)));
        }

        // 3D switch & router textures (13 legacy + all catalog switch/router SKUs)
        for (int t = 0; t < 6; t++) {
            int tier = t + 1;
            tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/switch/switch_a_t" + tier + ".png"),
                    drawSwitchItemTexture(false, t)));
            tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/switch/switch_b_t" + tier + ".png"),
                    drawSwitchItemTexture(true, t)));
        }
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/switch/router_module.png"),
                drawRouterItemTexture()));
        for (CatalogSkuSpec sku : MasterHardwareCatalog.allSkus()) {
            if (sku.hardwareDef() == null) {
                continue;
            }
            String category = sku.hardwareDef().category();
            if (!"switch".equals(category) && !"router".equals(category)) {
                continue;
            }
            String skuId = sku.id();
            if (skuId.startsWith("switch_a_t") || skuId.startsWith("switch_b_t") || "router_module".equals(skuId)) {
                continue;
            }
            int heightU = sku.hardwareDef().stats().heightU();
            int portsProvided = sku.hardwareDef().stats().portsProvided();
            tasks.add(savePng(
                    cachedOutput,
                    texturesRoot.resolve("item/switch/" + skuId + ".png"),
                    Switch3dTextureDrawer.drawSwitch3dItemTexture(skuId, heightU, portsProvided, sku.tabSortOrder())
            ));
        }

        // 3D cooling & power module textures (6)
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/module/cooling_module_2u.png"),
                drawCoolingModuleItemTexture()));
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/module/power_module_2u.png"),
                drawPowerModuleItemTexture(2)));
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/module/power_module_4u.png"),
                drawPowerModuleItemTexture(4)));
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/module/power_module_8u.png"),
                drawPowerModuleItemTexture(8)));
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/module/power_module_16u.png"),
                drawPowerModuleItemTexture(16)));
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/module/power_module_creative_8u.png"),
                drawCreativePowerModuleItemTexture()));

        // 3D chassis material textures (4)
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/chassis/chassis_outer.png"),
                drawChassisOuterTexture()));
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/chassis/chassis_inner.png"),
                drawChassisInnerTexture()));
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/chassis/chassis_rail.png"),
                drawChassisRailTexture()));
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/chassis/chassis_copper.png"),
                drawChassisCopperTexture()));

        // 3D assembled server front textures (6)
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/server/server_front_bare.png"),
                drawServerFrontBare()));
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/server/server_front_proline.png"),
                drawServerFrontProline()));
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/server/server_front_poweredge.png"),
                drawServerFrontPoweredge()));
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/server/server_front_thinksys.png"),
                drawServerFrontThinksys()));
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/server/server_front_unifi_alu.png"),
                drawServerFrontUnifiAlu()));
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/server/server_front_obsidian_mesh.png"),
                drawServerFrontObsidianMesh()));
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/server/server_front_supermicro.png"),
                drawServerFrontSupermicro()));
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/server/server_front_cisco_ucs.png"),
                drawServerFrontCiscoUcs()));
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/server/server_front_fujitsu_primergy.png"),
                drawServerFrontFujitsuPrimergy()));
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/server/server_front_ibm_power.png"),
                drawServerFrontIbmPower()));
        tasks.add(savePng(cachedOutput, texturesRoot.resolve("item/server/server_front_apple_xserve.png"),
                drawServerFrontAppleXserve()));

        return CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new));
    }

    @Override
    public String getName() {
        return "Beyond Storage Industrial Datacenter Textures";
    }

    private static CompletableFuture<?> savePng(CachedOutput cache, Path path, BufferedImage image) {
        return CompletableFuture.runAsync(() -> {
            try {
                ByteArrayOutputStream baos = new ByteArrayOutputStream(512);
                ImageIO.write(image, "PNG", baos);
                byte[] bytes = baos.toByteArray();
                MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
                cache.writeIfNeeded(path, bytes, HashCode.fromBytes(sha1.digest(bytes)));
            } catch (IOException | NoSuchAlgorithmException e) {
                throw new RuntimeException("Failed to write texture " + path, e);
            }
        });
    }

    private static BufferedImage blank() {
        return new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
    }

    private static void fillRect(BufferedImage img, int x, int y, int w, int h, int color) {
        for (int yy = y; yy < y + h && yy < 16; yy++) {
            for (int xx = x; xx < x + w && xx < 16; xx++) {
                if (xx >= 0 && yy >= 0) {
                    img.setRGB(xx, yy, color);
                }
            }
        }
    }

    private static BufferedImage blank(int w, int h) {
        return new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
    }

    private static void setPxAny(BufferedImage img, int x, int y, int color) {
        if (x >= 0 && x < img.getWidth() && y >= 0 && y < img.getHeight()) {
            img.setRGB(x, y, color);
        }
    }

    private static void fillRectAny(BufferedImage img, int x, int y, int w, int h, int color) {
        int maxX = Math.min(img.getWidth(), x + w);
        int maxY = Math.min(img.getHeight(), y + h);
        int minX = Math.max(0, x);
        int minY = Math.max(0, y);
        for (int yy = minY; yy < maxY; yy++) {
            for (int xx = minX; xx < maxX; xx++) {
                img.setRGB(xx, yy, color);
            }
        }
    }

    /**
     * Repeats strip edges for mipmap safety: 1 px top/bottom vertical repeat and 2 px left/right
     * horizontal repeat (covering the padded top/bottom rows as well). Preserves alpha verbatim.
     */
    private static void padStrip(BufferedImage img, int x0, int y0, int w, int h) {
        int imgW = img.getWidth();
        int imgH = img.getHeight();
        int xEnd = x0 + w;
        int yEnd = y0 + h;
        // 1 px top and bottom padding
        if (y0 - 1 >= 0) {
            for (int x = x0; x < xEnd && x < imgW; x++) {
                img.setRGB(x, y0 - 1, img.getRGB(x, y0));
            }
        }
        if (yEnd < imgH) {
            for (int x = x0; x < xEnd && x < imgW; x++) {
                img.setRGB(x, yEnd, img.getRGB(x, yEnd - 1));
            }
        }
        // 2 px left and right edge repeat across active + top/bottom padded rows
        int py0 = Math.max(0, y0 - 1);
        int pyEnd = Math.min(imgH, yEnd + 1);
        for (int y = py0; y < pyEnd; y++) {
            int left = img.getRGB(x0, y);
            int right = img.getRGB(xEnd - 1, y);
            if (x0 - 1 >= 0) {
                img.setRGB(x0 - 1, y, left);
            }
            if (x0 - 2 >= 0) {
                img.setRGB(x0 - 2, y, left);
            }
            if (xEnd < imgW) {
                img.setRGB(xEnd, y, right);
            }
            if (xEnd + 1 < imgW) {
                img.setRGB(xEnd + 1, y, right);
            }
        }
    }

    private static void padStripPair(BufferedImage base, BufferedImage emissive, int x0, int y0, int w, int h) {
        padStrip(base, x0, y0, w, h);
        padStrip(emissive, x0, y0, w, h);
    }

    private static int shadeColor(int argb, float factor) {
        int a = (argb >>> 24) & 0xFF;
        int r = Math.clamp(Math.round(((argb >>> 16) & 0xFF) * factor), 0, 255);
        int g = Math.clamp(Math.round(((argb >>> 8) & 0xFF) * factor), 0, 255);
        int b = Math.clamp(Math.round((argb & 0xFF) * factor), 0, 255);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static void drawBevelBox(BufferedImage img, int outer, int inner, int accent) {
        fillRect(img, 0, 0, 16, 16, outer);
        fillRect(img, 1, 1, 14, 14, STEEL);
        fillRect(img, 1, 1, 14, 1, STEEL_LIGHT);
        fillRect(img, 1, 1, 1, 14, STEEL_LIGHT);
        fillRect(img, 1, 14, 14, 1, SLATE);
        fillRect(img, 14, 1, 1, 14, SLATE);
        fillRect(img, 2, 2, 12, 12, inner);
        // 4 corner micro-bolts
        img.setRGB(1, 1, CERAMIC);
        img.setRGB(14, 1, CERAMIC);
        img.setRGB(1, 14, CERAMIC);
        img.setRGB(14, 14, CERAMIC);
        fillRect(img, 2, 12, 12, 1, accent);
    }

    private static BufferedImage drawRackRailFront() {
        BufferedImage img = blank();
        // Transparent interior except the 1 px vertical EIA-310 steel rails on x=0 and x=15.
        fillRect(img, 0, 0, 1, 16, STEEL);
        fillRect(img, 15, 0, 1, 16, STEEL);
        // Sharp metallic edge highlights between mounting holes
        int[] highlights = {0, 3, 5, 8, 10, 13, 15};
        for (int y : highlights) {
            img.setRGB(0, y, STEEL_LIGHT);
            img.setRGB(15, y, STEEL_LIGHT);
        }
        // Standard 3-hole-per-U EIA-310 square mounting hole spacing
        int[] holes = {1, 4, 6, 9, 11, 14};
        for (int y : holes) {
            img.setRGB(0, y, VOID_DARK);
            img.setRGB(15, y, VOID_DARK);
        }
        // Mid-rail crisp metallic catchlight
        img.setRGB(0, 2, CERAMIC);
        img.setRGB(15, 2, CERAMIC);
        img.setRGB(0, 7, CERAMIC);
        img.setRGB(15, 7, CERAMIC);
        img.setRGB(0, 12, CERAMIC);
        img.setRGB(15, 12, CERAMIC);
        return img;
    }

    private static BufferedImage drawRackSide() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, ANTHRACITE);
        fillRect(img, 0, 0, 16, 1, SLATE);
        fillRect(img, 0, 15, 16, 1, VOID_DARK);
        fillRect(img, 0, 0, 1, 16, STEEL);
        fillRect(img, 15, 0, 1, 16, SLATE);
        fillRect(img, 2, 2, 12, 12, SLATE);
        fillRect(img, 3, 3, 10, 10, ANTHRACITE);
        // Corner bolts
        img.setRGB(2, 2, STEEL_LIGHT);
        img.setRGB(13, 2, STEEL_LIGHT);
        img.setRGB(2, 13, STEEL_LIGHT);
        img.setRGB(13, 13, STEEL_LIGHT);
        for (int y = 4; y <= 10; y += 2) {
            fillRect(img, 4, y, 8, 1, PANEL_DARK);
        }
        return img;
    }

    private static BufferedImage drawRackInnerRail() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, SLATE);
        fillRect(img, 0, 0, 1, 16, STEEL);
        for (int y = 0; y < 16; y += 2) {
            fillRect(img, 1, y, 14, 1, ANTHRACITE);
        }
        fillRect(img, 15, 0, 1, 16, PANEL_DARK);
        return img;
    }

    private static BufferedImage drawRackBackMesh() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, VOID_DARK);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                if ((x + y) % 2 == 0) {
                    img.setRGB(x, y, ANTHRACITE);
                }
            }
        }
        fillRect(img, 0, 0, 1, 16, SLATE);
        fillRect(img, 15, 0, 1, 16, SLATE);
        return img;
    }

    private static BufferedImage drawRackBackExterior() {
        BufferedImage img = blank();
        drawBevelBox(img, BG_DEEP, ANTHRACITE, STEEL);
        for (int y = 3; y <= 11; y += 2) {
            fillRect(img, 3, y, 10, 1, VOID_DARK);
        }
        fillRect(img, 1, 0, 1, 16, STEEL);
        fillRect(img, 14, 0, 1, 16, STEEL);
        return img;
    }

    private static BufferedImage drawRackTop() {
        BufferedImage img = blank();
        // 100% mirror-symmetric across X (x <-> 15-x) and Y (y <-> 15-y)
        fillRect(img, 0, 0, 16, 16, ANTHRACITE);
        fillRect(img, 1, 1, 14, 14, STEEL);
        fillRect(img, 2, 2, 12, 12, SLATE);
        fillRect(img, 3, 3, 10, 10, ANTHRACITE);
        // Symmetric corner micro-bolts
        img.setRGB(1, 1, CERAMIC);
        img.setRGB(14, 1, CERAMIC);
        img.setRGB(1, 14, CERAMIC);
        img.setRGB(14, 14, CERAMIC);
        // Symmetric cooling vents (rows 4,6 and mirrored 9,11)
        int[] ventRows = {4, 6, 9, 11};
        for (int y : ventRows) {
            fillRect(img, 4, y, 8, 1, VOID_DARK);
        }
        return img;
    }

    /**
     * Generates the paired {@code 128x128} ARGB atlases for all dynamic {@code server_rack} modules:
     * base ({@code rack_modules.png}) and emissive ({@code rack_modules_emissive.png}, transparent
     * {@code 0x00000000} everywhere except glowing LED/strip pixels).
     * <p>
     * Layout: 2 px per 1U height, 4 columns x 32 px stride, active width 28 px, 2 px left/right
     * edge repeat, and 1 px top/bottom padding repeat on every strip. Legacy 16x16 helper cells
     * reside in Column 3 at {@code Y=32..64}.
     */
    private static RackModuleAtlases drawRackModulesAtlases() {
        BufferedImage base = blank(256, 128);
        BufferedImage emissive = blank(256, 128);

        final int w = 28;
        final int col0X = 2;
        final int col1X = 34;
        final int col2X = 66;
        final int col3X = 98;
        final int col4X = 130;
        final int col5X = 162;

        final int[] offsets1to4 = {1, 5, 11, 19};
        final int[] heights1to4 = {2, 4, 6, 8};
        final int[] offsets2to4 = {1, 7, 15};
        final int[] heights2to4 = {4, 6, 8};

        // ---------------------------------------------------------------------
        // Column 0 (X=2..30): Server faces (STORAGE, COMPUTE, GPU, SXM, BLADE)
        // ---------------------------------------------------------------------
        for (int i = 0; i < 4; i++) {
            int y = offsets1to4[i];
            int h = heights1to4[i];
            drawAtlasStorage(base, emissive, col0X, y, w, h);
            padStripPair(base, emissive, col0X, y, w, h);
        }
        for (int i = 0; i < 4; i++) {
            int y = 28 + offsets1to4[i];
            int h = heights1to4[i];
            drawAtlasCompute(base, emissive, col0X, y, w, h);
            padStripPair(base, emissive, col0X, y, w, h);
        }
        for (int i = 0; i < 3; i++) {
            int y = 56 + offsets2to4[i];
            int h = heights2to4[i];
            drawAtlasGpu(base, emissive, col0X, y, w, h);
            padStripPair(base, emissive, col0X, y, w, h);
        }
        for (int i = 0; i < 3; i++) {
            int y = 80 + offsets2to4[i];
            int h = heights2to4[i];
            drawAtlasSxm(base, emissive, col0X, y, w, h);
            padStripPair(base, emissive, col0X, y, w, h);
        }
        drawAtlasBlade4u(base, emissive, col0X, 105, w, 8);
        padStripPair(base, emissive, col0X, 105, w, 8);

        // ---------------------------------------------------------------------
        // Column 1 (X=34..62): Switches, Router, Cooling (4f), Power, Reserve
        // ---------------------------------------------------------------------
        for (int t = 0; t < 6; t++) {
            int ya = t * 4 + 1;
            drawAtlasSwitchA(base, emissive, col1X, ya, w, 2, SWITCH_BODY_COLORS[t], SWITCH_ACCENT_COLORS[t]);
            padStripPair(base, emissive, col1X, ya, w, 2);

            int yb = 24 + t * 4 + 1;
            drawAtlasSwitchB(base, emissive, col1X, yb, w, 2, SWITCH_BODY_COLORS[t], SWITCH_ACCENT_COLORS[t]);
            padStripPair(base, emissive, col1X, yb, w, 2);
        }
        drawAtlasRouter(base, emissive, col1X, 49, w, 2);
        padStripPair(base, emissive, col1X, 49, w, 2);

        for (int f = 0; f < 4; f++) {
            int yc = 52 + f * 6 + 1;
            drawAtlasCoolingFrame(base, emissive, col1X, yc, w, 4, f);
            padStripPair(base, emissive, col1X, yc, w, 4);
        }

        drawAtlasPower(base, emissive, col1X, 77, w, 4);
        padStripPair(base, emissive, col1X, 77, w, 4);
        drawAtlasPower(base, emissive, col1X, 83, w, 8);
        padStripPair(base, emissive, col1X, 83, w, 8);
        drawAtlasPower(base, emissive, col1X, 93, w, 16);
        padStripPair(base, emissive, col1X, 93, w, 16);

        // Reserve Y=110..113 (dark empty placeholder for future 1U KVM)
        fillRectAny(base, col1X, 111, w, 2, PANEL_DARK);
        fillRectAny(base, col1X, 111, w, 1, ANTHRACITE);
        padStripPair(base, emissive, col1X, 111, w, 2);

        // ---------------------------------------------------------------------
        // Column 2 (X=66..94): Bezel overlays (Proline, Poweredge, ThinkSys, UniFi Alu)
        // ---------------------------------------------------------------------
        for (int i = 0; i < 4; i++) {
            int h = heights1to4[i];
            int yPro = offsets1to4[i];
            drawAtlasBezelProline(base, emissive, col2X, yPro, w, h);
            padStripPair(base, emissive, col2X, yPro, w, h);

            int yPe = 28 + offsets1to4[i];
            drawAtlasBezelPoweredge(base, emissive, col2X, yPe, w, h);
            padStripPair(base, emissive, col2X, yPe, w, h);

            int yTs = 56 + offsets1to4[i];
            drawAtlasBezelThinksys(base, emissive, col2X, yTs, w, h);
            padStripPair(base, emissive, col2X, yTs, w, h);

            int yUa = 84 + offsets1to4[i];
            drawAtlasBezelUnifiAlu(base, emissive, col2X, yUa, w, h);
            padStripPair(base, emissive, col2X, yUa, w, h);
        }

        // ---------------------------------------------------------------------
        // Column 3 (X=98..126): Obsidian Mesh bezel + Legacy 16x16 helper cells
        // ---------------------------------------------------------------------
        for (int i = 0; i < 4; i++) {
            int y = offsets1to4[i];
            int h = heights1to4[i];
            drawAtlasBezelObsidianMesh(base, emissive, col3X, y, w, h);
            padStripPair(base, emissive, col3X, y, w, h);
        }

        // ---------------------------------------------------------------------
        // Column 4 (X=130..158): Supermicro, Cisco UCS, Fujitsu PRIMERGY, IBM Power
        // ---------------------------------------------------------------------
        for (int i = 0; i < 4; i++) {
            int h = heights1to4[i];
            int ySm = offsets1to4[i];
            drawAtlasBezelSupermicro(base, emissive, col4X, ySm, w, h);
            padStripPair(base, emissive, col4X, ySm, w, h);

            int yCu = 28 + offsets1to4[i];
            drawAtlasBezelCiscoUcs(base, emissive, col4X, yCu, w, h);
            padStripPair(base, emissive, col4X, yCu, w, h);

            int yFp = 56 + offsets1to4[i];
            drawAtlasBezelFujitsuPrimergy(base, emissive, col4X, yFp, w, h);
            padStripPair(base, emissive, col4X, yFp, w, h);

            int yIb = 84 + offsets1to4[i];
            drawAtlasBezelIbmPower(base, emissive, col4X, yIb, w, h);
            padStripPair(base, emissive, col4X, yIb, w, h);
        }

        // ---------------------------------------------------------------------
        // Column 5 (X=162..190): Apple Xserve (Y=0..27) + Power extensions (Y=30..82)
        // ---------------------------------------------------------------------
        for (int i = 0; i < 4; i++) {
            int h = heights1to4[i];
            int yAx = offsets1to4[i];
            drawAtlasBezelAppleXserve(base, emissive, col5X, yAx, w, h);
            padStripPair(base, emissive, col5X, yAx, w, h);
        }
        drawAtlasPower16u(base, emissive, col5X, 30, w, 32);
        padStripPair(base, emissive, col5X, 30, w, 32);
        drawAtlasCreativePower8u(base, emissive, col5X, 66, w, 16);
        padStripPair(base, emissive, col5X, 66, w, 16);

        // Legacy 16x16 helper cells in Col 3 Y=32..64 (untouched by strip padding):
        // (96,32)..(112,48) -> cell (6,2): CHASSIS
        fillCell(base, 6, 2, 0, 0, 16, 16, SLATE);
        fillCell(base, 6, 2, 0, 0, 16, 1, STEEL_LIGHT);
        fillCell(base, 6, 2, 0, 15, 16, 1, VOID_DARK);
        fillCell(base, 6, 2, 1, 1, 14, 14, ANTHRACITE);
        for (int y = 3; y <= 11; y += 3) {
            fillCell(base, 6, 2, 2, y, 12, 1, PANEL_DARK);
            fillCell(base, 6, 2, 2, y + 1, 12, 1, 0xFF202631);
        }
        setPxAny(base, 96 + 1, 32 + 1, CERAMIC);
        setPxAny(base, 96 + 14, 32 + 1, CERAMIC);
        setPxAny(base, 96 + 1, 32 + 14, STEEL);
        setPxAny(base, 96 + 14, 32 + 14, STEEL);

        // (112,32)..(128,48) -> cell (7,2): WHITE (pure opaque 0xFFFFFFFF)
        fillCell(base, 7, 2, 0, 0, 16, 16, 0xFFFFFFFF);

        // (96,48)..(112,64) -> cell (6,3): KVM_FRONT (dark LED cavity — dynamic overlay paints LED)
        fillCell(base, 6, 3, 0, 0, 16, 16, ANTHRACITE);
        fillCell(base, 6, 3, 0, 0, 16, 1, STEEL_LIGHT);
        fillCell(base, 6, 3, 0, 1, 16, 1, STEEL);
        fillCell(base, 6, 3, 0, 14, 16, 1, SLATE);
        fillCell(base, 6, 3, 0, 15, 16, 1, VOID_DARK);
        fillCell(base, 6, 3, 4, 6, 8, 3, STEEL_LIGHT);
        fillCell(base, 6, 3, 5, 7, 6, 1, VOID_DARK);
        fillCell(base, 6, 3, 1, 5, 1, 5, SLATE);
        setPxAny(base, 96 + 1, 48 + 7, CERAMIC);
        fillCell(base, 6, 3, 13, 6, 2, 3, VOID_DARK);

        // (112,48)..(128,64) -> cell (7,3): KVM_KEYBOARD
        fillCell(base, 7, 3, 0, 0, 16, 16, ANTHRACITE);
        fillCell(base, 7, 3, 0, 0, 16, 1, STEEL_LIGHT);
        fillCell(base, 7, 3, 0, 15, 16, 1, VOID_DARK);
        fillCell(base, 7, 3, 0, 0, 1, 16, STEEL);
        fillCell(base, 7, 3, 15, 0, 1, 16, STEEL);
        for (int ky = 2; ky <= 6; ky += 2) {
            for (int kx = 2; kx <= 12; kx += 2) {
                fillCell(base, 7, 3, kx, ky, 1, 1, STEEL_LIGHT);
            }
        }
        fillCell(base, 7, 3, 2, 8, 2, 1, STEEL);
        fillCell(base, 7, 3, 5, 8, 6, 1, STEEL_LIGHT);
        fillCell(base, 7, 3, 12, 8, 2, 1, STEEL);
        fillCell(base, 7, 3, 6, 10, 4, 3, SLATE);
        fillCell(base, 7, 3, 6, 13, 4, 1, COOLANT_DIM);

        // Columns 6 & 7 (x=194..222 and x=226..254): branded 1U/2U/4U/8U switches & core routers.
        Switch3dTextureDrawer.drawRackAtlasColumns(base, emissive);

        return new RackModuleAtlases(base, emissive);
    }

    private static void punchTopLedCutout(BufferedImage base, BufferedImage emissive, int x0, int y0, int h) {
        int rows = Math.min(2, h);
        for (int y = 0; y < rows; y++) {
            setPxAny(base, x0 + 26, y0 + y, TRANSPARENT);
            setPxAny(base, x0 + 27, y0 + y, TRANSPARENT);
            setPxAny(emissive, x0 + 26, y0 + y, TRANSPARENT);
            setPxAny(emissive, x0 + 27, y0 + y, TRANSPARENT);
        }
    }

    private static void drawAtlasStorage(BufferedImage base, BufferedImage emissive, int x0, int y0, int w, int h) {
        fillRectAny(base, x0, y0, w, h, ANTHRACITE);
        fillRectAny(base, x0, y0, 1, h, STEEL_LIGHT);
        fillRectAny(base, x0 + w - 1, y0, 1, h, STEEL);
        // Left rack handle
        fillRectAny(base, x0 + 1, y0, 1, h, STEEL);
        if (h >= 4) {
            fillRectAny(base, x0, y0, w, 1, STEEL_LIGHT);
            fillRectAny(base, x0, y0 + h - 1, w, 1, VOID_DARK);
            setPxAny(base, x0 + 1, y0 + 1, CERAMIC);
        }
        // Drive caddies (4 columns across x=3..24)
        int rows = Math.max(1, h / 2);
        int caddyStartX = x0 + 3;
        for (int r = 0; r < rows; r++) {
            int ry = y0 + r * 2;
            for (int c = 0; c < 4; c++) {
                int cx = caddyStartX + c * 5 + (c >= 2 ? 1 : 0);
                fillRectAny(base, cx, ry, 4, 1, SLATE);
                setPxAny(base, cx, ry, CERAMIC);
                setPxAny(base, cx + 2, ry, VOID_DARK);
                if (ry + 1 < y0 + h) {
                    fillRectAny(base, cx, ry + 1, 4, 1, PANEL_DARK);
                    setPxAny(base, cx, ry + 1, STEEL_LIGHT);
                }
            }
        }
        // Recessed dark LED cavity right (local x=26..27) — dynamic overlay paints live status
        fillRectAny(base, x0 + 26, y0, 2, Math.min(2, h), VOID_DARK);
    }

    private static void drawAtlasCompute(BufferedImage base, BufferedImage emissive, int x0, int y0, int w, int h) {
        fillRectAny(base, x0, y0, w, h, ANTHRACITE);
        fillRectAny(base, x0, y0, 1, h, STEEL);
        fillRectAny(base, x0 + w - 1, y0, 1, h, STEEL);
        if (h >= 4) {
            fillRectAny(base, x0, y0, w, 1, STEEL_LIGHT);
            fillRectAny(base, x0, y0 + h - 1, w, 1, VOID_DARK);
        }
        // Perforated vent field (local x=2..20)
        for (int y = 0; y < h; y++) {
            for (int x = 2; x < 21; x++) {
                if ((x + y) % 2 == 0) {
                    setPxAny(base, x0 + x, y0 + y, VOID_DARK);
                } else if (y % 2 == 0) {
                    setPxAny(base, x0 + x, y0 + y, SLATE);
                }
            }
        }
        // Recessed dark load indicator cavity (local x=22..24) — dynamic overlay paints live fill
        fillRectAny(base, x0 + 22, y0, 3, h, BG_DEEP);
        for (int y = 0; y < h; y++) {
            if (y % 2 == 0) {
                fillRectAny(base, x0 + 22, y0 + y, 3, 1, PANEL_DARK);
            }
        }
        // Recessed dark LED cavity right (local x=26..27)
        fillRectAny(base, x0 + 26, y0, 2, Math.min(2, h), VOID_DARK);
    }

    private static void drawAtlasGpu(BufferedImage base, BufferedImage emissive, int x0, int y0, int w, int h) {
        fillRectAny(base, x0, y0, w, h, PANEL_DARK);
        fillRectAny(base, x0, y0, 1, h, STEEL);
        fillRectAny(base, x0 + w - 1, y0, 1, h, STEEL);
        if (h >= 4) {
            fillRectAny(base, x0, y0, w, 1, STEEL_LIGHT);
            fillRectAny(base, x0, y0 + h - 1, w, 1, VOID_DARK);
        }
        // Dual deep air intakes (local x=2..12 and x=14..24)
        int topY = (h >= 6) ? y0 + 1 : y0;
        int intakeH = (h >= 6) ? h - 2 : h;
        fillRectAny(base, x0 + 2, topY, 10, intakeH, VOID_DARK);
        fillRectAny(base, x0 + 14, topY, 10, intakeH, VOID_DARK);
        for (int y = topY; y < topY + intakeH; y += 2) {
            fillRectAny(base, x0 + 3, y, 8, 1, STEEL);
            fillRectAny(base, x0 + 15, y, 8, 1, STEEL);
        }
        // Dark cyan channel (dynamic overlay illuminates when online)
        int stripY = y0 + h / 2;
        fillRectAny(base, x0 + 2, stripY, 22, 1, SLATE);
        // Recessed dark LED cavity right (local x=26..27)
        fillRectAny(base, x0 + 26, y0, 2, Math.min(2, h), VOID_DARK);
    }

    private static void drawAtlasSxm(BufferedImage base, BufferedImage emissive, int x0, int y0, int w, int h) {
        fillRectAny(base, x0, y0, w, h, ANTHRACITE);
        if (h >= 4) {
            fillRectAny(base, x0, y0, w, 1, STEEL_LIGHT);
            fillRectAny(base, x0, y0 + h - 1, w, 1, VOID_DARK);
        }
        // Copper manifold (#C87D4B) left (local x=0..4)
        fillRectAny(base, x0, y0, 5, h, COPPER);
        fillRectAny(base, x0, y0, 1, h, COPPER_SPECULAR);
        fillRectAny(base, x0 + 2, y0, 1, h, COPPER_DARK);
        setPxAny(base, x0 + 3, y0, GOLD);
        setPxAny(base, x0 + 3, y0 + h - 1, GOLD);
        // Fin channels middle (local x=6..23)
        fillRectAny(base, x0 + 6, y0, 18, h, VOID_DARK);
        for (int x = 6; x < 24; x += 2) {
            fillRectAny(base, x0 + x, y0, 1, h, SLATE);
            setPxAny(base, x0 + x, y0, STEEL_LIGHT);
        }
        // Recessed dark LED bank right (local x=25..27)
        fillRectAny(base, x0 + 25, y0, 3, h, VOID_DARK);
    }

    private static void drawAtlasBlade4u(BufferedImage base, BufferedImage emissive, int x0, int y0, int w, int h) {
        // 4 vertical 6px blade bays separated by 1px dark dividers (1 + 6 + 1 + 6 + 1 + 6 + 1 + 6 = 28 exact)
        fillRectAny(base, x0, y0, w, h, VOID_DARK);
        int[] bladeXs = {1, 8, 15, 22};
        for (int bx : bladeXs) {
            fillRectAny(base, x0 + bx, y0, 6, h, STEEL);
            fillRectAny(base, x0 + bx, y0, 6, 1, STEEL_LIGHT);
            fillRectAny(base, x0 + bx, y0 + h - 1, 6, 1, BG_DEEP);
            // Center vertical vent slot
            fillRectAny(base, x0 + bx + 2, y0 + 2, 2, h - 3, ANTHRACITE);
            fillRectAny(base, x0 + bx + 2, y0 + 3, 2, 1, VOID_DARK);
            fillRectAny(base, x0 + bx + 2, y0 + 5, 2, 1, VOID_DARK);
            // Pull latch dot
            setPxAny(base, x0 + bx, y0 + h - 2, CERAMIC);
            // Dark recessed LED cavity per blade
            fillRectAny(base, x0 + bx + 2, y0 + 1, 2, 1, VOID_DARK);
        }
    }

    private static void drawAtlasSwitchA(
            BufferedImage base,
            BufferedImage emissive,
            int x0, int y0, int w, int h,
            int bodyColor,
            int accentColor
    ) {
        int portDark = VOID_DARK;
        int lipColor = shadeColor(bodyColor, 0.72f);
        fillRectAny(base, x0, y0, w, h, bodyColor);
        // Left accent stripe (base only; dynamic overlay illuminates when online)
        fillRectAny(base, x0, y0, 2, h, accentColor);
        // Dense RJ45 port grid (2 rows, 11 pairs across x=3..24)
        for (int x = 3; x <= 23; x += 2) {
            setPxAny(base, x0 + x, y0, portDark);
            setPxAny(base, x0 + x + 1, y0, lipColor);
            setPxAny(base, x0 + x, y0 + 1, portDark);
            setPxAny(base, x0 + x + 1, y0 + 1, (x % 4 == 3) ? GOLD : lipColor);
        }
        // Recessed dark status LED cavity right (local x=26..27)
        fillRectAny(base, x0 + 26, y0, 2, h, VOID_DARK);
    }

    private static void drawAtlasSwitchB(
            BufferedImage base,
            BufferedImage emissive,
            int x0, int y0, int w, int h,
            int bodyColor,
            int accentColor
    ) {
        fillRectAny(base, x0, y0, w, h, bodyColor);
        // Left accent stripe (base only)
        fillRectAny(base, x0, y0, 2, h, accentColor);
        // 3 wide optical transceiver cages (muted coolant tint on base, no false offline glow)
        int[] cageXs = {4, 11, 18};
        for (int cx : cageXs) {
            fillRectAny(base, x0 + cx, y0, 6, h, VOID_DARK);
            fillRectAny(base, x0 + cx, y0, 1, h, STEEL_LIGHT);
            fillRectAny(base, x0 + cx + 5, y0, 1, h, STEEL);
            fillRectAny(base, x0 + cx + 2, y0, 2, h, COOLANT_DIM);
        }
        // Recessed dark status LED cavity right (local x=26..27)
        fillRectAny(base, x0 + 26, y0, 2, h, VOID_DARK);
    }

    private static void drawAtlasRouter(BufferedImage base, BufferedImage emissive, int x0, int y0, int w, int h) {
        fillRectAny(base, x0, y0, w, h, STEEL);
        // Recessed dark WAN port cavity left (local x=2..5)
        fillRectAny(base, x0 + 2, y0, 4, h, VOID_DARK);
        // Brushed steel center plate
        fillRectAny(base, x0 + 8, y0, 12, h, 0xFF475266);
        fillRectAny(base, x0 + 8, y0, 12, 1, STEEL_LIGHT);
        setPxAny(base, x0 + 8, y0, CERAMIC);
        setPxAny(base, x0 + 19, y0, CERAMIC);
        setPxAny(base, x0 + 8, y0 + 1, SLATE);
        setPxAny(base, x0 + 19, y0 + 1, SLATE);
        // Recessed dark LAN port cavity right (local x=22..25)
        fillRectAny(base, x0 + 22, y0, 4, h, VOID_DARK);
    }

    private static void drawAtlasCoolingFrame(BufferedImage base, BufferedImage emissive, int x0, int y0, int w, int h, int frame) {
        fillRectAny(base, x0, y0, w, h, ANTHRACITE);
        fillRectAny(base, x0, y0, w, 1, SLATE);
        int[] fanXs = {2, 9, 16};
        for (int fx : fanXs) {
            fillRectAny(base, x0 + fx, y0, 6, h, VOID_DARK);
            // Rotating fan blade angle per frame (0: +, 1: \, 2: X-skew, 3: /)
            int bladeColor = STEEL_LIGHT;
            int hubColor = CERAMIC;
            switch (frame & 3) {
                case 0 -> {
                    fillRectAny(base, x0 + fx + 2, y0, 2, h, STEEL);
                    fillRectAny(base, x0 + fx, y0 + 1, 6, 2, SLATE);
                    setPxAny(base, x0 + fx + 2, y0 + 1, bladeColor);
                    setPxAny(base, x0 + fx + 3, y0 + 2, bladeColor);
                }
                case 1 -> {
                    setPxAny(base, x0 + fx + 1, y0, bladeColor);
                    setPxAny(base, x0 + fx + 2, y0 + 1, STEEL);
                    setPxAny(base, x0 + fx + 3, y0 + 2, STEEL);
                    setPxAny(base, x0 + fx + 4, y0 + 3, bladeColor);
                    setPxAny(base, x0 + fx + 4, y0 + 1, SLATE);
                    setPxAny(base, x0 + fx + 1, y0 + 2, SLATE);
                }
                case 2 -> {
                    fillRectAny(base, x0 + fx, y0 + 1, 6, 1, bladeColor);
                    fillRectAny(base, x0 + fx, y0 + 2, 6, 1, STEEL);
                    setPxAny(base, x0 + fx + 2, y0, SLATE);
                    setPxAny(base, x0 + fx + 3, y0 + 3, SLATE);
                }
                default -> {
                    setPxAny(base, x0 + fx + 4, y0, bladeColor);
                    setPxAny(base, x0 + fx + 3, y0 + 1, STEEL);
                    setPxAny(base, x0 + fx + 2, y0 + 2, STEEL);
                    setPxAny(base, x0 + fx + 1, y0 + 3, bladeColor);
                    setPxAny(base, x0 + fx + 1, y0 + 1, SLATE);
                    setPxAny(base, x0 + fx + 4, y0 + 2, SLATE);
                }
            }
            // Center rotor hub
            setPxAny(base, x0 + fx + 2, y0 + 1, hubColor);
            setPxAny(base, x0 + fx + 3, y0 + 2, hubColor);
        }
        // Dark RPM LED cavity on right (dynamic overlay paints live status)
        fillRectAny(base, x0 + 25, y0, 3, Math.min(2, h), VOID_DARK);
    }

    private static void drawAtlasPower(BufferedImage base, BufferedImage emissive, int x0, int y0, int w, int h) {
        fillRectAny(base, x0, y0, w, h, ANTHRACITE);
        fillRectAny(base, x0, y0, w, 1, STEEL_LIGHT);
        fillRectAny(base, x0, y0 + h - 1, w, 1, VOID_DARK);
        // Matte battery cassette body
        fillRectAny(base, x0 + 1, y0 + 1, 21, h - 2, SLATE);
        fillRectAny(base, x0 + 2, y0 + 1, 19, h - 2, PANEL_DARK);
        fillRectAny(base, x0 + 2, y0 + 1, 19, 1, COPPER);
        int step = (h >= 16) ? 3 : 2;
        for (int y = y0 + 3; y < y0 + h - 1; y += step) {
            fillRectAny(base, x0 + 3, y, 17, 1, STEEL);
        }
        // Vertical dark charge bar right (local x=23..26) — dynamic overlay paints live segments
        fillRectAny(base, x0 + 23, y0 + 1, 4, h - 2, VOID_DARK);
    }

    private static void drawAtlasPower16u(BufferedImage base, BufferedImage emissive, int x0, int y0, int w, int h) {
        fillRectAny(base, x0, y0, w, h, ANTHRACITE);
        fillRectAny(base, x0, y0, w, 1, STEEL_LIGHT);
        fillRectAny(base, x0, y0 + h - 1, w, 1, VOID_DARK);
        fillRectAny(base, x0 + 1, y0 + 1, 21, h - 2, SLATE);
        // 4 stacked industrial UPS battery drawers (each 7 px tall)
        for (int sec = 0; sec < 4; sec++) {
            int sy = y0 + 2 + sec * 7;
            fillRectAny(base, x0 + 2, sy, 19, 6, PANEL_DARK);
            fillRectAny(base, x0 + 2, sy, 19, 1, (sec == 0) ? 0xFFD4A745 : COPPER);
            fillRectAny(base, x0 + 3, sy + 2, 17, 1, STEEL);
            fillRectAny(base, x0 + 3, sy + 4, 17, 1, 0xFF2B3240);
            setPxAny(base, x0 + 2, sy + 2, STEEL_LIGHT);
            setPxAny(base, x0 + 20, sy + 2, STEEL_LIGHT);
        }
        // Subtle copper busbar along left edge
        fillRectAny(base, x0 + 1, y0 + 2, 1, h - 4, COPPER_DARK);
        // Vertical dark charge bar cavity right (local x=23..26)
        fillRectAny(base, x0 + 23, y0 + 1, 4, h - 2, VOID_DARK);
    }

    private static void drawAtlasCreativePower8u(BufferedImage base, BufferedImage emissive, int x0, int y0, int w, int h) {
        final int violet = 0xFFA855F7;
        final int rose = 0xFFF43F5E;
        fillRectAny(base, x0, y0, w, h, ANTHRACITE);
        fillRectAny(base, x0, y0, w, 1, violet);
        fillRectAny(base, x0, y0 + h - 1, w, 1, rose);
        fillRectAny(emissive, x0, y0, w, 1, violet);
        fillRectAny(emissive, x0, y0 + h - 1, w, 1, rose);
        // Dark core housing
        fillRectAny(base, x0 + 1, y0 + 1, 21, h - 2, VOID_DARK);
        fillRectAny(base, x0 + 2, y0 + 2, 19, h - 4, PANEL_DARK);
        // Infinite loop / energy core lattice in violet & rose
        for (int i = 0; i < 3; i++) {
            int ry = y0 + 3 + i * 4;
            fillRectAny(base, x0 + 4, ry, 15, 2, ANTHRACITE);
            fillRectAny(base, x0 + 5, ry, 13, 1, (i == 1) ? rose : violet);
            fillRectAny(emissive, x0 + 5, ry, 13, 1, (i == 1) ? rose : violet);
        }
        // Corner bolts
        setPxAny(base, x0 + 2, y0 + 2, rose);
        setPxAny(base, x0 + 20, y0 + 2, violet);
        setPxAny(base, x0 + 2, y0 + h - 3, violet);
        setPxAny(base, x0 + 20, y0 + h - 3, rose);
        setPxAny(emissive, x0 + 2, y0 + 2, rose);
        setPxAny(emissive, x0 + 20, y0 + 2, violet);
        setPxAny(emissive, x0 + 2, y0 + h - 3, violet);
        setPxAny(emissive, x0 + 20, y0 + h - 3, rose);
        // Vertical dark charge bar cavity right (local x=23..26) — Layer 3 fills fullbright violet/rose segments
        fillRectAny(base, x0 + 23, y0 + 1, 4, h - 2, VOID_DARK);
    }

    private static void drawAtlasBezelProline(BufferedImage base, BufferedImage emissive, int x0, int y0, int w, int h) {
        // Dark perforated mesh body
        fillRectAny(base, x0, y0, w, h, PANEL_DARK);
        for (int y = 0; y < h; y++) {
            for (int x = 4; x < w; x++) {
                if ((x + y) % 2 == 0) {
                    setPxAny(base, x0 + x, y0 + y, VOID_DARK);
                } else {
                    setPxAny(base, x0 + x, y0 + y, ANTHRACITE);
                }
            }
        }
        // Brushed silver handle left (local x=0..3)
        fillRectAny(base, x0, y0, 4, h, STEEL_LIGHT);
        fillRectAny(base, x0 + 1, y0, 2, h, CERAMIC);
        fillRectAny(base, x0 + 3, y0, 1, h, STEEL);
        // Sharp emerald #10B981 rectangle at local x=20..25
        for (int x = 20; x <= 25; x++) {
            setPxAny(base, x0 + x, y0, BEZEL_PROLINE_EMERALD);
            setPxAny(base, x0 + x, y0 + h - 1, BEZEL_PROLINE_EMERALD);
            setPxAny(emissive, x0 + x, y0, BEZEL_PROLINE_EMERALD);
            setPxAny(emissive, x0 + x, y0 + h - 1, BEZEL_PROLINE_EMERALD);
        }
        if (h >= 4) {
            for (int y = 1; y < h - 1; y++) {
                setPxAny(base, x0 + 20, y0 + y, BEZEL_PROLINE_EMERALD);
                setPxAny(base, x0 + 25, y0 + y, BEZEL_PROLINE_EMERALD);
                setPxAny(emissive, x0 + 20, y0 + y, BEZEL_PROLINE_EMERALD);
                setPxAny(emissive, x0 + 25, y0 + y, BEZEL_PROLINE_EMERALD);
            }
        }
        punchTopLedCutout(base, emissive, x0, y0, h);
    }

    private static void drawAtlasBezelPoweredge(BufferedImage base, BufferedImage emissive, int x0, int y0, int w, int h) {
        // Staggered silver-gray honeycomb pattern (#64748B / #94A3B8 / #1E242E)
        fillRectAny(base, x0, y0, w, h, BEZEL_POWEREDGE_DARK);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int phase = (x + (y & 1) * 2) & 3;
                int c = switch (phase) {
                    case 0 -> BEZEL_POWEREDGE_LIGHT;
                    case 1, 3 -> BEZEL_POWEREDGE_MID;
                    default -> BEZEL_POWEREDGE_DARK;
                };
                setPxAny(base, x0 + x, y0 + y, c);
            }
        }
        // Dark outer side trim
        fillRectAny(base, x0, y0, 1, h, SLATE);
        fillRectAny(base, x0 + w - 1, y0, 1, h, SLATE);
        // Blue dot #38BDF8 left (emissive)
        int dotY = y0 + Math.max(0, (h - 1) / 2);
        fillRectAny(base, x0 + 1, dotY, 3, 1, BEZEL_POWEREDGE_DARK);
        setPxAny(base, x0 + 2, dotY, BEZEL_POWEREDGE_BLUE);
        setPxAny(emissive, x0 + 2, dotY, BEZEL_POWEREDGE_BLUE);
        // Real alpha cutout (0x00000000) at local x=26..27 for underlying server status LED
        for (int y = 0; y < h; y++) {
            setPxAny(base, x0 + 26, y0 + y, TRANSPARENT);
            setPxAny(base, x0 + 27, y0 + y, TRANSPARENT);
            setPxAny(emissive, x0 + 26, y0 + y, TRANSPARENT);
            setPxAny(emissive, x0 + 27, y0 + y, TRANSPARENT);
        }
    }

    private static void drawAtlasBezelThinksys(BufferedImage base, BufferedImage emissive, int x0, int y0, int w, int h) {
        // Fine black perforated mesh body
        fillRectAny(base, x0, y0, w, h, VOID_DARK);
        for (int y = 0; y < h; y++) {
            for (int x = 3; x < w; x++) {
                setPxAny(base, x0 + x, y0 + y, ((x + y) % 2 == 0) ? OBSIDIAN_MESH_MID : OBSIDIAN_MESH_DARK);
            }
        }
        // Crimson vertical bar #DC2626 left (local x=0..1) + silver divider (local x=2)
        fillRectAny(base, x0, y0, 2, h, BEZEL_THINKSYS_RED);
        fillRectAny(base, x0 + 2, y0, 1, h, CERAMIC);
        // Cyan slot right (emissive)
        int slotY = (h >= 4) ? y0 + 1 : y0;
        int slotH = (h >= 4) ? h - 2 : 1;
        fillRectAny(base, x0 + 25, slotY, 1, slotH, LED_CYAN);
        fillRectAny(emissive, x0 + 25, slotY, 1, slotH, LED_CYAN);
        punchTopLedCutout(base, emissive, x0, y0, h);
    }

    private static void drawAtlasBezelUnifiAlu(BufferedImage base, BufferedImage emissive, int x0, int y0, int w, int h) {
        // Bright brushed silver-aluminum #D1D8E2
        for (int y = 0; y < h; y++) {
            int rowCol = switch (y % 3) {
                case 0 -> 0xFFDCE2EA;
                case 1 -> BEZEL_UNIFI_ALU;
                default -> 0xFFC5CDD8;
            };
            fillRectAny(base, x0, y0 + y, w, 1, rowCol);
        }
        // Subtle chamfer edge shading
        fillRectAny(base, x0, y0, 1, h, 0xFFE6ECF3);
        fillRectAny(base, x0 + w - 1, y0, 1, h, 0xFF9AA3B0);
        // 4x1 px cyan LED slot #22D3EE mid-left (emissive)
        int ledY = y0 + Math.max(0, (h - 1) / 2);
        fillRectAny(base, x0 + 5, ledY, 4, 1, LED_CYAN);
        fillRectAny(emissive, x0 + 5, ledY, 4, 1, LED_CYAN);
        punchTopLedCutout(base, emissive, x0, y0, h);
    }

    private static void drawAtlasBezelObsidianMesh(BufferedImage base, BufferedImage emissive, int x0, int y0, int w, int h) {
        // Matte black perforated mesh
        fillRectAny(base, x0, y0, w, h, 0xFF090B0F);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < 26; x++) {
                setPxAny(base, x0 + x, y0 + y, ((x + y) % 2 == 0) ? OBSIDIAN_MESH_MID : OBSIDIAN_MESH_DARK);
            }
        }
        fillRectAny(base, x0, y0, 1, h, ANTHRACITE);
        // Real alpha cutout (0x00000000) at local x=26..27 for underlying server status LED
        for (int y = 0; y < h; y++) {
            setPxAny(base, x0 + 26, y0 + y, TRANSPARENT);
            setPxAny(base, x0 + 27, y0 + y, TRANSPARENT);
            setPxAny(emissive, x0 + 26, y0 + y, TRANSPARENT);
            setPxAny(emissive, x0 + 27, y0 + y, TRANSPARENT);
        }
    }

    private static void drawAtlasBezelSupermicro(BufferedImage base, BufferedImage emissive, int x0, int y0, int w, int h) {
        fillRectAny(base, x0, y0, w, h, PANEL_DARK);
        for (int y = 0; y < h; y++) {
            for (int x = 2; x < 26; x++) {
                setPxAny(base, x0 + x, y0 + y, ((x + y) % 2 == 0) ? VOID_DARK : SLATE);
            }
        }
        // Signature red side release tabs & thin blue top trim
        fillRectAny(base, x0, y0, 2, h, BEZEL_THINKSYS_RED);
        fillRectAny(base, x0 + 26, y0, 2, h, BEZEL_THINKSYS_RED);
        fillRectAny(base, x0 + 2, y0, 24, 1, 0xFF38BDF8);
        setPxAny(emissive, x0 + 24, y0, LED_CYAN);
        punchTopLedCutout(base, emissive, x0, y0, h);
    }

    private static void drawAtlasBezelCiscoUcs(BufferedImage base, BufferedImage emissive, int x0, int y0, int w, int h) {
        for (int y = 0; y < h; y++) {
            int rowCol = ((y & 1) == 0) ? BEZEL_POWEREDGE_MID : STEEL;
            fillRectAny(base, x0, y0 + y, w, 1, rowCol);
        }
        // Titanium outer frames + central metallic bridge
        fillRectAny(base, x0, y0, 2, h, BEZEL_POWEREDGE_LIGHT);
        fillRectAny(base, x0 + 26, y0, 2, h, BEZEL_POWEREDGE_LIGHT);
        fillRectAny(base, x0 + 10, y0, 8, h, BEZEL_POWEREDGE_LIGHT);
        fillRectAny(base, x0 + 12, y0, 4, h, BEZEL_POWEREDGE_DARK);
        setPxAny(emissive, x0 + 13, y0 + Math.max(0, (h - 1) / 2), LED_CYAN);
        punchTopLedCutout(base, emissive, x0, y0, h);
    }

    private static void drawAtlasBezelFujitsuPrimergy(BufferedImage base, BufferedImage emissive, int x0, int y0, int w, int h) {
        fillRectAny(base, x0, y0, w, h, ANTHRACITE);
        for (int y = 0; y < h; y++) {
            for (int x = 2; x < 26; x++) {
                boolean hole = (x % 3 == 0) && (y % 2 == 1);
                setPxAny(base, x0 + x, y0 + y, hole ? VOID_DARK : SLATE);
            }
        }
        // Red horizontal accent bar left + emerald status pinpoint
        fillRectAny(base, x0 + 2, y0 + Math.max(0, (h - 1) / 2), 6, 1, BEZEL_THINKSYS_RED);
        setPxAny(emissive, x0 + 23, y0 + h - 1, LED_EMERALD);
        punchTopLedCutout(base, emissive, x0, y0, h);
    }

    private static void drawAtlasBezelIbmPower(BufferedImage base, BufferedImage emissive, int x0, int y0, int w, int h) {
        // Deep charcoal vertical louver slats
        fillRectAny(base, x0, y0, w, h, VOID_DARK);
        for (int y = 0; y < h; y++) {
            for (int x = 4; x < 26; x++) {
                setPxAny(base, x0 + x, y0 + y, ((x & 1) == 0) ? OBSIDIAN_MESH_MID : OBSIDIAN_MESH_DARK);
            }
        }
        // Blue & copper left spine
        fillRectAny(base, x0, y0, 2, h, 0xFF2563EB);
        fillRectAny(base, x0 + 2, y0, 2, h, COPPER);
        fillRectAny(emissive, x0, y0, 1, 1, 0xFF38BDF8);
        punchTopLedCutout(base, emissive, x0, y0, h);
    }

    private static void drawAtlasBezelAppleXserve(BufferedImage base, BufferedImage emissive, int x0, int y0, int w, int h) {
        // Anodized silver-aluminum faceplate
        for (int y = 0; y < h; y++) {
            int rowCol = switch (y % 3) {
                case 0 -> 0xFFE8EEF5;
                case 1 -> 0xFFD8E0EA;
                default -> 0xFFC5CDD8;
            };
            fillRectAny(base, x0, y0 + y, w, 1, rowCol);
        }
        // Signature horizontal intake slot
        int slotY = y0 + Math.max(0, (h - 1) / 2);
        fillRectAny(base, x0 + 4, slotY, 18, Math.min(1, h), VOID_DARK);
        setPxAny(base, x0 + 24, slotY, 0xFFE8EEF5);
        setPxAny(emissive, x0 + 24, slotY, 0xFFE8EEF5);
        punchTopLedCutout(base, emissive, x0, y0, h);
    }

    private static BufferedImage drawTerminalFront(boolean online) {
        BufferedImage img = blank();
        // 1-px brushed steel bezel
        fillRect(img, 0, 0, 16, 16, STEEL);
        fillRect(img, 0, 0, 16, 1, STEEL_LIGHT);
        fillRect(img, 0, 0, 1, 16, STEEL_LIGHT);
        fillRect(img, 0, 15, 16, 1, SLATE);
        fillRect(img, 15, 0, 1, 16, SLATE);
        // Corner micro-screws
        img.setRGB(0, 0, CERAMIC);
        img.setRGB(15, 0, CERAMIC);
        img.setRGB(0, 15, CERAMIC);
        img.setRGB(15, 15, CERAMIC);
        // 1-px stepped inner frame
        fillRect(img, 1, 1, 14, 14, ANTHRACITE);
        fillRect(img, 1, 1, 14, 1, VOID_DARK);
        fillRect(img, 1, 1, 1, 14, VOID_DARK);
        fillRect(img, 1, 14, 14, 1, SLATE);
        // Deep #0F1115 display glass
        fillRect(img, 2, 2, 12, 11, BG_DEEP);
        // Subtle 1-px telemetry grid rows
        fillRect(img, 2, 5, 12, 1, PANEL_DARK);
        fillRect(img, 2, 8, 12, 1, PANEL_DARK);
        fillRect(img, 2, 11, 12, 1, PANEL_DARK);

        if (online) {
            // Top header bar
            fillRect(img, 3, 3, 6, 1, LED_CYAN);
            fillRect(img, 10, 3, 3, 1, COOLANT_DIM);
            // Telemetry metric bars
            fillRect(img, 3, 5, 4, 1, LED_EMERALD);
            fillRect(img, 8, 5, 4, 1, STEEL_LIGHT);
            fillRect(img, 3, 6, 2, 1, COOLANT_DIM);
            fillRect(img, 6, 6, 6, 1, 0xFF1E3A4A);
            // Crisp 1-px sparkline waveform
            int[][] spark = {{3, 10}, {4, 9}, {5, 9}, {6, 10}, {7, 8}, {8, 8}, {9, 7}, {10, 9}, {11, 8}, {12, 7}};
            for (int[] p : spark) {
                img.setRGB(p[0], p[1], LED_CYAN);
                if (p[1] + 1 <= 11) {
                    img.setRGB(p[0], p[1] + 1, 0xFF103542);
                }
            }
            img.setRGB(9, 7, LED_EMERALD);
            img.setRGB(12, 7, LED_EMERALD);
            // Status LED (emerald)
            img.setRGB(11, 13, VOID_DARK);
            fillRect(img, 12, 13, 2, 1, LED_EMERALD);
        } else {
            // Dimmed no-signal bar + subtle reticle
            fillRect(img, 3, 3, 10, 1, SLATE);
            fillRect(img, 7, 7, 2, 1, 0xFF2D3645);
            // Status LED (crimson)
            img.setRGB(11, 13, VOID_DARK);
            fillRect(img, 12, 13, 2, 1, LED_CRIMSON);
        }
        // Bottom-left chin label ticks
        fillRect(img, 2, 13, 3, 1, STEEL_LIGHT);
        img.setRGB(6, 13, SLATE);
        return img;
    }

    private static BufferedImage drawTerminalSide() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, ANTHRACITE);
        fillRect(img, 0, 0, 16, 1, STEEL_LIGHT);
        fillRect(img, 0, 1, 16, 1, STEEL);
        fillRect(img, 0, 14, 16, 1, STEEL);
        fillRect(img, 0, 15, 16, 1, VOID_DARK);
        fillRect(img, 0, 0, 1, 16, SLATE);
        fillRect(img, 15, 0, 1, 16, PANEL_DARK);
        // Side vent slots
        for (int y = 4; y <= 12; y += 2) {
            fillRect(img, 2, y, 2, 1, VOID_DARK);
            fillRect(img, 12, y, 2, 1, VOID_DARK);
        }
        // Center coupling ring boss
        fillRect(img, 5, 5, 6, 6, SLATE);
        fillRect(img, 6, 6, 4, 4, STEEL);
        fillRect(img, 7, 7, 2, 2, ANTHRACITE);
        return img;
    }

    private static BufferedImage drawTerminalBack() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, PANEL_DARK);
        fillRect(img, 1, 1, 14, 14, STEEL);
        fillRect(img, 2, 2, 12, 12, ANTHRACITE);
        // Corner micro-screws
        img.setRGB(2, 2, CERAMIC);
        img.setRGB(13, 2, CERAMIC);
        img.setRGB(2, 13, CERAMIC);
        img.setRGB(13, 13, CERAMIC);
        // Top & bottom vent slots
        fillRect(img, 4, 3, 8, 1, VOID_DARK);
        fillRect(img, 4, 12, 8, 1, VOID_DARK);
        // Center steel coupling ring + cyan fiber core
        fillRect(img, 4, 4, 8, 8, STEEL_LIGHT);
        fillRect(img, 5, 5, 6, 6, STEEL);
        fillRect(img, 6, 6, 4, 4, VOID_DARK);
        fillRect(img, 7, 7, 2, 2, LED_CYAN);
        return img;
    }

    private static void fillCell(BufferedImage atlas, int cellX, int cellY, int x, int y, int w, int h, int argb) {
        int ox = cellX * 16;
        int oy = cellY * 16;
        for (int yy = y; yy < y + h && yy < 16; yy++) {
            for (int xx = x; xx < x + w && xx < 16; xx++) {
                if (xx >= 0 && yy >= 0) {
                    atlas.setRGB(ox + xx, oy + yy, argb);
                }
            }
        }
    }

    private static BufferedImage drawCoolingTowerSide() {
        BufferedImage img = blank();
        drawBevelBox(img, ANTHRACITE, SLATE, STEEL_LIGHT);
        // Panel seam
        fillRect(img, 2, 7, 12, 1, PANEL_DARK);
        for (int y = 3; y <= 11; y += 2) {
            fillRect(img, 3, y, 10, 1, VOID_DARK);
        }
        return img;
    }

    private static BufferedImage drawCoolingTowerTop() {
        BufferedImage img = blank();
        drawBevelBox(img, ANTHRACITE, STEEL, COOLANT);
        fillRect(img, 3, 3, 10, 10, VOID_DARK);
        fillRect(img, 4, 4, 8, 8, SLATE);
        fillRect(img, 5, 5, 6, 6, ANTHRACITE);
        fillRect(img, 7, 3, 2, 10, STEEL);
        fillRect(img, 3, 7, 10, 2, STEEL);
        fillRect(img, 6, 6, 4, 4, STEEL_LIGHT);
        fillRect(img, 7, 7, 2, 2, ANTHRACITE);
        return img;
    }

    private static BufferedImage drawCoolingTowerFront(int mode) {
        BufferedImage img = blank();
        int led = switch (mode) {
            case 2 -> LED_CYAN;
            case 1 -> LED_EMERALD;
            default -> 0xFF64748B;
        };
        int grille = (mode == 2) ? 0xFF0E4A5A : (mode == 1 ? 0xFF1A2E26 : VOID_DARK);
        drawBevelBox(img, ANTHRACITE, SLATE, led);
        fillRect(img, 3, 3, 10, 8, grille);
        for (int y = 4; y <= 10; y += 2) {
            fillRect(img, 4, y, 8, 1, (mode == 2) ? COOLANT : STEEL_LIGHT);
        }
        img.setRGB(11, 13, VOID_DARK);
        fillRect(img, 12, 13, 2, 1, led);
        return img;
    }

    private static BufferedImage drawNetworkCable() {
        BufferedImage img = blank();
        // Dark braided anthracite jacket (#1A1E26/#232934) with crisp 1-px diagonal weave
        // NO cyan/copper cross-stripes — emissive status strip is dynamic in NetworkCableQuadBuilder.
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int a = (x + y) & 3;
                int b = (x - y + 16) & 3;
                int color = switch (a) {
                    case 0 -> SLATE;
                    case 1 -> 0xFF202630;
                    case 2 -> ANTHRACITE;
                    default -> PANEL_DARK;
                };
                if (b == 0) {
                    color = (a == 0) ? 0xFF2A3240 : SLATE;
                } else if (b == 2 && a == 3) {
                    color = BG_DEEP;
                }
                img.setRGB(x, y, color);
            }
        }
        // Subtle longitudinal center groove flanked by faint braided ridges
        fillRect(img, 6, 0, 1, 16, 0xFF2A3240);
        fillRect(img, 9, 0, 1, 16, 0xFF2A3240);
        fillRect(img, 7, 0, 2, 16, PANEL_DARK);
        for (int y = 0; y < 16; y += 2) {
            img.setRGB(7, y, BG_DEEP);
            img.setRGB(8, y + 1, BG_DEEP);
        }
        return img;
    }

    private static BufferedImage drawNetworkCableCollar() {
        BufferedImage img = blank();
        // Calm solid dark industrial steel: #232934 inner fill + 1 px #3B4454 border, zero speckle
        fillRect(img, 0, 0, 16, 16, STEEL);
        fillRect(img, 1, 1, 14, 14, SLATE);
        return img;
    }

    private static BufferedImage drawCableWhite() {
        BufferedImage img = blank();
        // Crisp near-white swatch with subtle center highlight for emissive fiber strip/LED tinting
        fillRect(img, 0, 0, 16, 16, 0xFFF2F6FA);
        fillRect(img, 0, 0, 16, 1, 0xFFE8EEF5);
        fillRect(img, 0, 15, 16, 1, 0xFFE8EEF5);
        fillRect(img, 0, 0, 1, 16, 0xFFE8EEF5);
        fillRect(img, 15, 0, 1, 16, 0xFFE8EEF5);
        fillRect(img, 5, 5, 6, 6, 0xFFFFFFFF);
        return img;
    }

    private static BufferedImage drawStalactite(int age) {
        BufferedImage img = blank();
        int height = 5 + age * 4;
        int startY = 16 - height;
        int tipColor = (age == 2) ? COOLANT : MONOSILICON;
        for (int y = startY; y < 16; y++) {
            int halfW = Math.max(1, ((y - startY) * (age + 2)) / height + 1);
            int x0 = 8 - halfW;
            int w = halfW * 2;
            fillRect(img, x0, y, w, 1, CERAMIC);
            if (y == startY) {
                fillRect(img, x0, y, w, 1, tipColor);
            }
            if (halfW > 1) {
                fillRect(img, x0 + 1, y, w - 2, 1, MONOSILICON);
            }
        }
        return img;
    }

    private static BufferedImage drawOre(int base, int shade, int speck) {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, base);
        for (int y = 0; y < 16; y += 2) {
            for (int x = (y % 4 == 0 ? 0 : 1); x < 16; x += 3) {
                img.setRGB(x, y, shade);
            }
        }
        int[][] veins = {{2, 3}, {3, 3}, {3, 4}, {10, 2}, {11, 3}, {6, 8}, {7, 8}, {7, 9}, {11, 11}, {12, 11}, {3, 12}};
        for (int[] v : veins) {
            img.setRGB(v[0], v[1], speck);
            if (v[0] + 1 < 16) {
                img.setRGB(v[0] + 1, v[1], COOLANT);
            }
        }
        return img;
    }

    private static BufferedImage drawMachineBlock(String name) {
        BufferedImage img = blank();
        int accent = switch (name) {
            case "cooling_tower" -> COOLANT;
            case "network_cable" -> COPPER;
            case "machine_gate" -> GOLD;
            case "terminal" -> LED_CYAN;
            case "access_point" -> PHOTONIC;
            case "server_bench" -> COPPER;
            case "research_bay" -> PHOTONIC;
            case "wafer_press" -> GOLD;
            case "condensate_extractor" -> COOLANT;
            case "silica_matrix" -> MONOSILICON;
            case "condensate_basin" -> STEEL_LIGHT;
            default -> CERAMIC;
        };
        drawBevelBox(img, ANTHRACITE, SLATE, accent);
        // Subtle panel seam & vent louvers
        fillRect(img, 3, 10, 10, 1, VOID_DARK);
        fillRect(img, 4, 3, 8, 6, PANEL_DARK);
        fillRect(img, 5, 4, 6, 4, accent);
        fillRect(img, 5, 4, 6, 1, 0x33FFFFFF);
        // Corner vent notches
        fillRect(img, 2, 4, 1, 4, VOID_DARK);
        fillRect(img, 13, 4, 1, 4, VOID_DARK);
        if ("network_cable".equals(name)) {
            fillRect(img, 6, 6, 4, 4, COPPER);
        } else if ("silica_matrix".equals(name)) {
            fillRect(img, 3, 3, 10, 10, CERAMIC);
            fillRect(img, 5, 5, 2, 2, MONOSILICON);
            fillRect(img, 9, 9, 2, 2, MONOSILICON);
        }
        return img;
    }

    private static BufferedImage drawItem(String name) {
        BufferedImage img;

        // 0. Expanded hardware catalog SKUs (518 items via 24 archetypes)
        de.mts.beyondstorage.neoforge.catalog.CatalogSkuSpec catalogSku =
                de.mts.beyondstorage.neoforge.catalog.MasterHardwareCatalog.findById(name);
        if (catalogSku != null) {
            if ((img = de.mts.beyondstorage.neoforge.datagen.texture.CatalogComputeIconDrawer.draw(catalogSku.iconStyle())) != null) {
                return img;
            }
            if ((img = de.mts.beyondstorage.neoforge.datagen.texture.CatalogPcieAndNetIconDrawer.draw(catalogSku.iconStyle())) != null) {
                return img;
            }
        }

        // 1. World & lithography icons (3 buckets + 4 die masks)
        if ((img = OreAndWorldIconDrawer.drawBucket(name)) != null) {
            return img;
        }
        if ((img = OreAndWorldIconDrawer.drawDieMask(name)) != null) {
            return img;
        }

        // 2. Compute hardware icons (30 drives + 14 boards/2 blades + 20 CPUs + 5 RAMs)
        if ((img = ComputeHardwareIconDrawer.drawDrive(name)) != null) {
            return img;
        }
        if ((img = ComputeHardwareIconDrawer.drawBoardOrBlade(name)) != null) {
            return img;
        }
        if ((img = ComputeHardwareIconDrawer.drawCpu(name)) != null) {
            return img;
        }
        if ((img = ComputeHardwareIconDrawer.drawRam(name)) != null) {
            return img;
        }

        // 3. Expansion, peripheral, bezel & front module icons (15 GPUs + 11 cards + 9 peripherals + 10 bezels + 5 front modules)
        if ((img = ExpansionAndPeriphIconDrawer.drawGpu(name)) != null) {
            return img;
        }
        if ((img = ExpansionAndPeriphIconDrawer.drawCard(name)) != null) {
            return img;
        }
        if ((img = ExpansionAndPeriphIconDrawer.drawPeripheral(name)) != null) {
            return img;
        }
        if ((img = ExpansionAndPeriphIconDrawer.drawBezelIcon(name)) != null) {
            return img;
        }
        if ((img = ExpansionAndPeriphIconDrawer.drawFrontModule(name)) != null) {
            return img;
        }

        // 4. Industrial materials (11 base/wafer/substrate + 4 dies + 6 processors + 6 storage cells + 6 switch fabrics)
        if ((img = MaterialIconDrawer.drawMaterial(name)) != null) {
            return img;
        }

        // 4b. Structured cabling strand icons (9 TIA-598 cables)
        if ((img = CableAndTrayIconDrawer.drawCableItem(name)) != null) {
            return img;
        }

        // 4c. Enterprise network tools (2 items)
        if ("network_patch_tool".equals(name)) {
            return EnterpriseNetworkIconDrawer.drawNetworkPatchTool();
        }
        if ("wireless_network_terminal".equals(name)) {
            return EnterpriseNetworkIconDrawer.drawWirelessNetworkTerminal();
        }

        // 5. Legacy unreferenced flat PNGs for 3D-modeled items (30 items, kept emitted untouched)
        if (name.startsWith("chassis_") || name.startsWith("server_")) {
            BufferedImage legacy = blank();
            drawBevelBox(legacy, ANTHRACITE, STEEL, name.contains("sxm") ? PHOTONIC : (name.contains("blade") ? GOLD : COOLANT));
            fillRect(legacy, 3, 5, 10, 2, ANTHRACITE);
            fillRect(legacy, 3, 9, 10, 2, ANTHRACITE);
            fillRect(legacy, 4, 5, 2, 1, 0xFF22C55E);
            return legacy;
        }
        if (name.startsWith("switch_a_") || name.startsWith("switch_b_")
                || name.equals("router_module") || name.equals("cooling_module_2u") || name.startsWith("power_module_")) {
            BufferedImage legacy = blank();
            int tierColor = detectTierColor(name);
            int accent = name.startsWith("cooling") ? COOLANT : (name.startsWith("power") ? 0xFFF59E0B : tierColor);
            fillRect(legacy, 1, 4, 14, 8, ANTHRACITE);
            fillRect(legacy, 2, 5, 12, 6, STEEL);
            fillRect(legacy, 2, 5, 12, 1, accent);
            for (int x = 3; x <= 11; x += 2) {
                fillRect(legacy, x, 8, 1, 2, ANTHRACITE);
            }
            return legacy;
        }

        throw new IllegalStateException("Unhandled 2D item texture in ModTextureProvider.drawItem: " + name);
    }

    private static int detectTierColor(String name) {
        if (name.contains("_t1") || name.contains("ddr1")) {
            return TIER_COLORS[0];
        }
        if (name.contains("_t2") || name.contains("ddr2")) {
            return TIER_COLORS[1];
        }
        if (name.contains("_t3") || name.contains("ddr3")) {
            return TIER_COLORS[2];
        }
        if (name.contains("_t4") || name.contains("ddr4")) {
            return TIER_COLORS[3];
        }
        if (name.contains("_t5") || name.contains("ddr5")) {
            return TIER_COLORS[4];
        }
        if (name.contains("_t6")) {
            return TIER_COLORS[5];
        }
        return CERAMIC;
    }

    private static BufferedImage drawMachineGateSide() {
        BufferedImage img = blank();
        // Dark ribbed heatsink collar / bus housing sides (#1A1E26/#232934/#3B4454 vertical fins)
        fillRect(img, 0, 0, 16, 16, ANTHRACITE);
        fillRect(img, 0, 0, 16, 1, STEEL_LIGHT);
        fillRect(img, 0, 1, 16, 1, STEEL);
        fillRect(img, 0, 14, 16, 1, STEEL);
        fillRect(img, 0, 15, 16, 1, VOID_DARK);
        fillRect(img, 0, 2, 1, 12, STEEL);
        fillRect(img, 15, 2, 1, 12, SLATE);
        for (int x = 2; x <= 14; x += 2) {
            fillRect(img, x, 2, 1, 12, VOID_DARK);
            if (x + 1 < 15) {
                fillRect(img, x + 1, 2, 1, 12, SLATE);
                img.setRGB(x + 1, 2, STEEL_LIGHT);
                img.setRGB(x + 1, 13, ANTHRACITE);
            }
        }
        // Horizontal stiffener rib across midpoint
        fillRect(img, 1, 7, 14, 1, STEEL);
        fillRect(img, 1, 8, 14, 1, SLATE);
        return img;
    }

    private static BufferedImage drawMachineGatePlate() {
        BufferedImage img = blank();
        // Machined clamp plate with beveled steel frame, recessed dark core, and 4 bright corner bolts
        fillRect(img, 0, 0, 16, 16, VOID_DARK);
        fillRect(img, 1, 1, 14, 14, STEEL);
        fillRect(img, 1, 1, 14, 1, STEEL_LIGHT);
        fillRect(img, 1, 1, 1, 14, STEEL_LIGHT);
        fillRect(img, 1, 14, 14, 1, SLATE);
        fillRect(img, 14, 1, 1, 14, SLATE);
        // Inner collar groove
        fillRect(img, 4, 4, 8, 8, VOID_DARK);
        fillRect(img, 5, 5, 6, 6, ANTHRACITE);
        // Subtle machined horizontal striations in recessed dark core
        fillRect(img, 5, 6, 6, 1, PANEL_DARK);
        fillRect(img, 5, 9, 6, 1, PANEL_DARK);
        // Inner steel socket
        fillRect(img, 6, 6, 4, 4, SLATE);
        fillRect(img, 7, 7, 2, 2, VOID_DARK);
        // 4 bright steel corner bolts (#556175/#9AA3B0)
        int[][] bolts = {{2, 2}, {13, 2}, {2, 13}, {13, 13}};
        for (int[] b : bolts) {
            img.setRGB(b[0], b[1], CERAMIC);
            img.setRGB(b[0] == 2 ? 3 : 12, b[1], STEEL_LIGHT);
            img.setRGB(b[0], b[1] == 2 ? 3 : 12, STEEL_LIGHT);
        }
        return img;
    }

    private static BufferedImage drawMachineGateFace(int ledColor) {
        BufferedImage img = drawMachineGatePlate();
        // Recessed collar border + mode accent groove
        fillRect(img, 4, 4, 8, 8, VOID_DARK);
        fillRect(img, 5, 5, 6, 6, PANEL_DARK);
        // Subtle copper/steel mode accent grooves on left & right inner edges
        fillRect(img, 4, 6, 1, 4, COPPER);
        fillRect(img, 11, 6, 1, 4, COPPER);
        fillRect(img, 6, 11, 4, 1, STEEL_LIGHT);
        // Sharp 4x4 status LED ring around recessed 2x2 dark socket
        fillRect(img, 6, 6, 4, 1, ledColor);
        fillRect(img, 6, 9, 4, 1, ledColor);
        fillRect(img, 6, 6, 1, 4, ledColor);
        fillRect(img, 9, 6, 1, 4, ledColor);
        fillRect(img, 7, 7, 2, 2, (ledColor == ANTHRACITE) ? VOID_DARK : BG_DEEP);
        return img;
    }

    private static BufferedImage drawMachineGateItem() {
        BufferedImage img = blank();
        // Copper/gold contact pins protruding from top of neck
        fillRect(img, 5, 1, 1, 2, COPPER);
        fillRect(img, 7, 1, 2, 2, GOLD);
        fillRect(img, 10, 1, 1, 2, COPPER);
        img.setRGB(7, 1, 0xFFF3CF7A); // specular tip

        // Dark ribbed neck / collar
        fillRect(img, 4, 3, 8, 3, VOID_DARK);
        fillRect(img, 5, 3, 6, 1, STEEL);
        fillRect(img, 5, 4, 6, 1, ANTHRACITE);
        fillRect(img, 5, 5, 6, 1, STEEL_LIGHT);

        // Wide flanged clamp plate with 1-px outer border
        fillRect(img, 1, 6, 14, 8, VOID_DARK);
        fillRect(img, 2, 7, 12, 6, STEEL);
        fillRect(img, 2, 7, 12, 1, STEEL_LIGHT);
        fillRect(img, 2, 7, 1, 6, STEEL_LIGHT);
        fillRect(img, 2, 12, 12, 1, SLATE);
        fillRect(img, 13, 7, 1, 6, SLATE);

        // Recessed dark core on clamp plate
        fillRect(img, 4, 8, 8, 4, PANEL_DARK);
        fillRect(img, 5, 8, 6, 1, ANTHRACITE);

        // 4 bright corner bolts
        img.setRGB(2, 7, CERAMIC);
        img.setRGB(13, 7, CERAMIC);
        img.setRGB(2, 12, CERAMIC);
        img.setRGB(13, 12, CERAMIC);

        // Crisp cyan indicator dot with dim halo
        fillRect(img, 6, 9, 4, 2, COOLANT_DIM);
        fillRect(img, 7, 9, 2, 2, LED_CYAN);

        // Bottom copper/gold bus contact pads
        fillRect(img, 4, 14, 2, 1, COPPER);
        fillRect(img, 7, 14, 2, 1, GOLD);
        fillRect(img, 10, 14, 2, 1, COPPER);
        return img;
    }

    private static BufferedImage drawAccessPoint() {
        BufferedImage img = blank();
        // Matte anthracite enterprise AP top with recessed beveled chamfer
        fillRect(img, 0, 0, 16, 16, ANTHRACITE);
        fillRect(img, 1, 1, 14, 14, SLATE);
        fillRect(img, 1, 1, 14, 1, 0xFF2E3644);
        fillRect(img, 1, 1, 1, 14, 0xFF2E3644);
        fillRect(img, 1, 14, 14, 1, PANEL_DARK);
        fillRect(img, 14, 1, 1, 14, PANEL_DARK);
        fillRect(img, 2, 2, 12, 12, PANEL_DARK);
        // Continuous 1-px perimeter cyan LED ring
        fillRect(img, 3, 3, 10, 1, LED_CYAN);
        fillRect(img, 3, 12, 10, 1, LED_CYAN);
        fillRect(img, 3, 3, 1, 10, LED_CYAN);
        fillRect(img, 12, 3, 1, 10, LED_CYAN);
        // Recessed inner deck + subtle antenna bevel
        fillRect(img, 4, 4, 8, 8, BG_DEEP);
        fillRect(img, 5, 5, 6, 6, ANTHRACITE);
        // 2x2 transceiver core with dim cyan frame
        img.setRGB(6, 6, STEEL);
        img.setRGB(9, 6, STEEL);
        img.setRGB(6, 9, STEEL);
        img.setRGB(9, 9, STEEL);
        fillRect(img, 7, 6, 2, 1, COOLANT_DIM);
        fillRect(img, 7, 9, 2, 1, COOLANT_DIM);
        fillRect(img, 6, 7, 1, 2, COOLANT_DIM);
        fillRect(img, 9, 7, 1, 2, COOLANT_DIM);
        fillRect(img, 7, 7, 2, 2, LED_CYAN);
        return img;
    }

    private static BufferedImage drawAccessPointSide() {
        BufferedImage img = blank();
        // Matte dark side flange with 1-px brushed steel lip and ventilation notches
        fillRect(img, 0, 0, 16, 16, ANTHRACITE);
        fillRect(img, 0, 0, 16, 1, STEEL_LIGHT);
        fillRect(img, 0, 1, 16, 1, STEEL);
        fillRect(img, 0, 13, 16, 2, SLATE);
        fillRect(img, 0, 15, 16, 1, VOID_DARK);
        fillRect(img, 0, 2, 1, 11, SLATE);
        fillRect(img, 15, 2, 1, 11, PANEL_DARK);
        // Ventilation notches
        fillRect(img, 2, 6, 12, 4, PANEL_DARK);
        fillRect(img, 3, 7, 2, 2, VOID_DARK);
        fillRect(img, 7, 7, 2, 2, VOID_DARK);
        fillRect(img, 11, 7, 2, 2, VOID_DARK);
        return img;
    }

    private static BufferedImage drawCondensateExtractorFront() {
        BufferedImage img = blank();
        drawBevelBox(img, ANTHRACITE, PANEL_DARK, COOLANT);
        // Panel seam above coolant accent
        fillRect(img, 2, 11, 12, 1, VOID_DARK);
        // 4 vertical core bays with bright indicator windows
        for (int i = 0; i < 4; i++) {
            int bx = 3 + i * 3;
            fillRect(img, bx, 3, 2, 7, STEEL);
            fillRect(img, bx, 3, 2, 1, STEEL_LIGHT);
            fillRect(img, bx, 4, 2, 2, LED_CYAN);
            fillRect(img, bx, 7, 2, 2, VOID_DARK);
        }
        return img;
    }

    private static BufferedImage drawCondensateExtractorSide() {
        BufferedImage img = blank();
        drawBevelBox(img, ANTHRACITE, SLATE, STEEL);
        // Horizontal panel seam + dual vent louver slots
        fillRect(img, 2, 4, 12, 1, VOID_DARK);
        fillRect(img, 3, 6, 10, 1, VOID_DARK);
        fillRect(img, 3, 8, 10, 1, VOID_DARK);
        fillRect(img, 3, 10, 10, 1, PANEL_DARK);
        return img;
    }

    private static BufferedImage drawCondensateExtractorTop() {
        BufferedImage img = blank();
        drawBevelBox(img, ANTHRACITE, SLATE, STEEL_LIGHT);
        fillRect(img, 3, 3, 10, 10, VOID_DARK);
        fillRect(img, 4, 4, 8, 8, PANEL_DARK);
        fillRect(img, 5, 5, 6, 6, STEEL);
        fillRect(img, 6, 6, 4, 4, LED_CYAN);
        fillRect(img, 7, 7, 2, 2, COOLANT_DIM);
        return img;
    }

    private static BufferedImage drawCondensateExtractorCavity() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, VOID_DARK);
        fillRect(img, 1, 1, 14, 14, PANEL_DARK);
        for (int y = 2; y < 14; y += 2) {
            fillRect(img, 2, y, 12, 1, BG_DEEP);
        }
        return img;
    }

    private static BufferedImage drawSilicaMatrix(int accent) {
        BufferedImage img = blank();
        drawBevelBox(img, ANTHRACITE, SLATE, STEEL_LIGHT);
        fillRect(img, 2, 2, 12, 12, PANEL_DARK);
        // Lattice nozzle grid with catalyst tint
        for (int y = 3; y <= 11; y += 4) {
            for (int x = 3; x <= 11; x += 4) {
                fillRect(img, x, y, 2, 2, STEEL);
                img.setRGB(x + 1, y + 1, accent);
            }
        }
        fillRect(img, 6, 6, 4, 4, accent);
        fillRect(img, 7, 7, 2, 2, VOID_DARK);
        return img;
    }

    private static BufferedImage drawStalactiteVariant(int age, int body, int shade) {
        BufferedImage img = blank();
        if (age == 0) {
            fillRect(img, 6, 0, 4, 4, shade);
            fillRect(img, 7, 0, 2, 3, body);
        } else if (age == 1) {
            fillRect(img, 5, 0, 6, 6, shade);
            fillRect(img, 6, 0, 4, 5, body);
            fillRect(img, 7, 6, 2, 4, body);
            img.setRGB(7, 9, shade);
        } else {
            fillRect(img, 5, 0, 6, 5, shade);
            fillRect(img, 6, 0, 4, 5, body);
            fillRect(img, 6, 5, 4, 6, shade);
            fillRect(img, 7, 5, 2, 6, body);
            fillRect(img, 7, 11, 2, 5, body);
            img.setRGB(8, 15, shade);
        }
        return img;
    }

    private static BufferedImage drawBasinExterior() {
        BufferedImage img = blank();
        drawBevelBox(img, ANTHRACITE, SLATE, STEEL_LIGHT);
        fillRect(img, 1, 2, 14, 1, VOID_DARK);
        fillRect(img, 2, 6, 12, 6, PANEL_DARK);
        fillRect(img, 3, 7, 10, 4, STEEL);
        fillRect(img, 4, 8, 8, 2, SLATE);
        // Corner feet accents
        fillRect(img, 0, 14, 2, 2, STEEL_LIGHT);
        fillRect(img, 14, 14, 2, 2, STEEL_LIGHT);
        return img;
    }

    private static BufferedImage drawBasinInner() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, PANEL_DARK);
        fillRect(img, 2, 2, 12, 12, VOID_DARK);
        fillRect(img, 3, 3, 10, 10, BG_DEEP);
        fillRect(img, 6, 6, 4, 4, STEEL);
        return img;
    }

    private static BufferedImage drawWaferPressSide(boolean working) {
        BufferedImage img = blank();
        drawBevelBox(img, ANTHRACITE, SLATE, STEEL_LIGHT);
        fillRect(img, 2, 4, 12, 1, VOID_DARK);
        fillRect(img, 2, 11, 12, 1, VOID_DARK);
        // Status strip at top bezel
        fillRect(img, 5, 1, 6, 2, working ? LED_CYAN : VOID_DARK);
        if (working) {
            fillRect(img, 6, 1, 4, 1, LED_EMERALD);
        }
        // Vent louvers on lower base
        fillRect(img, 3, 13, 10, 1, VOID_DARK);
        return img;
    }

    private static BufferedImage drawWaferPressBed() {
        BufferedImage img = blank();
        drawBevelBox(img, STEEL, SLATE, STEEL_LIGHT);
        fillRect(img, 4, 4, 8, 8, PANEL_DARK);
        fillRect(img, 5, 5, 6, 6, VOID_DARK);
        // Vacuum chuck reticle
        fillRect(img, 6, 6, 4, 4, STEEL);
        fillRect(img, 7, 7, 2, 2, COOLANT_DIM);
        return img;
    }

    private static BufferedImage drawServerBenchTop() {
        BufferedImage img = blank();
        drawBevelBox(img, ANTHRACITE, PCB_DARK, COPPER);
        // ESD anti-static grid lines
        for (int x = 3; x <= 12; x += 3) {
            fillRect(img, x, 3, 1, 9, PCB_GREEN);
        }
        for (int y = 4; y <= 10; y += 3) {
            fillRect(img, 3, y, 10, 1, PCB_GREEN);
        }
        // Brass grounding pad corner
        fillRect(img, 12, 2, 2, 2, GOLD);
        fillRect(img, 2, 2, 12, 1, STEEL_LIGHT);
        return img;
    }

    private static BufferedImage drawServerBenchFront() {
        BufferedImage img = blank();
        drawBevelBox(img, ANTHRACITE, SLATE, COPPER_DARK);
        // Drawer / tool rail stripe
        fillRect(img, 2, 3, 12, 2, STEEL);
        fillRect(img, 5, 3, 6, 1, COPPER);
        // ESD grounding port LED
        img.setRGB(12, 4, LED_EMERALD);
        // Lower structural brace
        fillRect(img, 2, 11, 12, 1, VOID_DARK);
        return img;
    }

    private static BufferedImage drawServerBenchSide() {
        BufferedImage img = blank();
        drawBevelBox(img, ANTHRACITE, SLATE, STEEL_LIGHT);
        fillRect(img, 2, 3, 12, 2, STEEL);
        fillRect(img, 4, 7, 8, 5, PANEL_DARK);
        fillRect(img, 5, 8, 6, 1, VOID_DARK);
        fillRect(img, 5, 10, 6, 1, VOID_DARK);
        return img;
    }

    private static BufferedImage drawServerBenchBottom() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, VOID_DARK);
        fillRect(img, 1, 1, 14, 14, PANEL_DARK);
        fillRect(img, 2, 2, 12, 12, SLATE);
        return img;
    }

    private static BufferedImage drawResearchBayFront(boolean scanning) {
        BufferedImage img = blank();
        drawBevelBox(img, ANTHRACITE, SLATE, scanning ? LED_CYAN : STEEL_LIGHT);
        // Top laser emitter bar
        fillRect(img, 3, 2, 10, 2, scanning ? LED_CYAN : COOLANT_DIM);
        if (scanning) {
            fillRect(img, 4, 2, 8, 1, MONOSILICON);
        }
        // Bottom diagnostics strip
        fillRect(img, 3, 13, 4, 1, scanning ? LED_CYAN : LED_EMERALD);
        fillRect(img, 8, 13, 2, 1, PHOTONIC);
        fillRect(img, 11, 13, 2, 1, scanning ? LED_AMBER : VOID_DARK);
        return img;
    }

    private static BufferedImage drawResearchBaySide() {
        BufferedImage img = blank();
        drawBevelBox(img, ANTHRACITE, SLATE, STEEL_LIGHT);
        // Photonic bus conduits
        fillRect(img, 3, 4, 10, 1, PHOTONIC);
        fillRect(img, 3, 7, 10, 4, PANEL_DARK);
        fillRect(img, 4, 8, 8, 1, VOID_DARK);
        fillRect(img, 4, 10, 8, 1, VOID_DARK);
        return img;
    }

    private static BufferedImage drawResearchBayTop() {
        BufferedImage img = blank();
        drawBevelBox(img, STEEL, PANEL_DARK, COOLANT_DIM);
        // Cooling fan shroud
        fillRect(img, 4, 4, 8, 8, VOID_DARK);
        fillRect(img, 5, 5, 6, 6, ANTHRACITE);
        fillRect(img, 7, 5, 2, 6, STEEL);
        fillRect(img, 5, 7, 6, 2, STEEL);
        img.setRGB(7, 7, LED_CYAN);
        img.setRGB(8, 8, LED_CYAN);
        return img;
    }

    private static BufferedImage drawResearchBayInner() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, PANEL_DARK);
        fillRect(img, 2, 2, 12, 12, VOID_DARK);
        // Calibration grid pedestal
        fillRect(img, 4, 4, 8, 8, BG_DEEP);
        fillRect(img, 7, 4, 2, 8, COOLANT_DIM);
        fillRect(img, 4, 7, 8, 2, COOLANT_DIM);
        fillRect(img, 7, 7, 2, 2, LED_CYAN);
        return img;
    }

    // -------------------------------------------------------------------------
    // 3D Switch & Router Textures (Y=0..10 lid, Y=10..13 front, Y=13..16 flank)
    // -------------------------------------------------------------------------
    private static BufferedImage drawSwitchItemTexture(boolean optical, int tierIndex) {
        BufferedImage img = blank();
        int body = SWITCH_BODY_COLORS[tierIndex];
        int accent = SWITCH_ACCENT_COLORS[tierIndex];
        int bodyDark = shadeColor(body, 0.78f);
        int bodyLight = shadeColor(body, 1.15f);

        // Y=0..10: top/bottom brushed metal lid matching tier color
        fillRect(img, 0, 0, 16, 10, body);
        fillRect(img, 0, 0, 16, 1, bodyLight);
        fillRect(img, 0, 9, 16, 1, bodyDark);
        for (int y = 2; y <= 8; y += 2) {
            fillRect(img, 1, y, 14, 1, bodyDark);
        }
        // Subtle rack corner rivets on lid
        img.setRGB(1, 1, CERAMIC);
        img.setRGB(14, 1, CERAMIC);
        img.setRGB(1, 8, STEEL_LIGHT);
        img.setRGB(14, 8, STEEL_LIGHT);
        fillRect(img, 3, 4, 10, 1, accent);

        // Y=10..13: front faceplate + rack ears
        fillRect(img, 0, 10, 16, 3, body);
        fillRect(img, 0, 10, 1, 3, STEEL_LIGHT); // left rack ear
        fillRect(img, 15, 10, 1, 3, STEEL_LIGHT); // right rack ear
        img.setRGB(0, 11, VOID_DARK);
        img.setRGB(15, 11, VOID_DARK);
        fillRect(img, 1, 10, 1, 3, accent); // left accent stripe

        if (optical) {
            // 3 wide optical transceiver cages with cyan core
            int[] cages = {3, 7, 11};
            for (int cx : cages) {
                fillRect(img, cx, 10, 3, 3, VOID_DARK);
                fillRect(img, cx + 1, 11, 1, 1, LED_CYAN);
                img.setRGB(cx + 1, 12, COOLANT);
            }
            img.setRGB(14, 10, LED_CYAN);
            img.setRGB(14, 12, accent);
        } else {
            // Dense RJ45 port grid
            for (int x = 3; x <= 12; x += 2) {
                img.setRGB(x, 10, VOID_DARK);
                img.setRGB(x, 12, VOID_DARK);
                img.setRGB(x + 1, 11, bodyDark);
                if (x % 4 == 3) {
                    img.setRGB(x, 11, GOLD);
                }
            }
            img.setRGB(14, 10, LED_EMERALD);
            img.setRGB(14, 11, accent);
        }

        // Y=13..16: side flank with vents
        fillRect(img, 0, 13, 16, 3, bodyDark);
        fillRect(img, 0, 13, 16, 1, body);
        for (int x = 2; x <= 13; x += 2) {
            img.setRGB(x, 14, VOID_DARK);
        }
        fillRect(img, 0, 15, 16, 1, VOID_DARK);
        return img;
    }

    private static BufferedImage drawRouterItemTexture() {
        BufferedImage img = blank();
        // Y=0..10: brushed steel top/bottom lid
        fillRect(img, 0, 0, 16, 10, STEEL);
        fillRect(img, 0, 0, 16, 1, STEEL_LIGHT);
        fillRect(img, 0, 9, 16, 1, ANTHRACITE);
        fillRect(img, 2, 2, 12, 6, SLATE);
        fillRect(img, 3, 4, 4, 1, LED_AMBER);
        fillRect(img, 9, 4, 4, 1, LED_CYAN);
        img.setRGB(1, 1, CERAMIC);
        img.setRGB(14, 1, CERAMIC);
        img.setRGB(1, 8, CERAMIC);
        img.setRGB(14, 8, CERAMIC);

        // Y=10..13: front faceplate (amber WAN left, brushed steel center, cyan LAN right)
        fillRect(img, 0, 10, 16, 3, STEEL);
        fillRect(img, 0, 10, 1, 3, STEEL_LIGHT);
        fillRect(img, 15, 10, 1, 3, STEEL_LIGHT);
        // WAN amber socket
        fillRect(img, 2, 10, 3, 3, VOID_DARK);
        fillRect(img, 3, 11, 1, 1, LED_AMBER);
        // Center brushed plate
        fillRect(img, 6, 10, 4, 3, 0xFF475266);
        fillRect(img, 6, 10, 4, 1, STEEL_LIGHT);
        img.setRGB(6, 11, CERAMIC);
        img.setRGB(9, 11, CERAMIC);
        // LAN cyan socket
        fillRect(img, 11, 10, 3, 3, VOID_DARK);
        fillRect(img, 12, 11, 1, 1, LED_CYAN);

        // Y=13..16: side flank with vents
        fillRect(img, 0, 13, 16, 3, ANTHRACITE);
        fillRect(img, 0, 13, 16, 1, SLATE);
        for (int x = 2; x <= 13; x += 2) {
            img.setRGB(x, 14, VOID_DARK);
        }
        fillRect(img, 0, 15, 16, 1, VOID_DARK);
        return img;
    }

    // -------------------------------------------------------------------------
    // 3D Cooling & Power Module Textures (Y=0..8 top lid, Y=8..16 front panel)
    // -------------------------------------------------------------------------
    private static BufferedImage drawCoolingModuleItemTexture() {
        BufferedImage img = blank();
        // Y=0..8: top lid
        fillRect(img, 0, 0, 16, 8, SLATE);
        fillRect(img, 0, 0, 16, 1, STEEL_LIGHT);
        fillRect(img, 1, 2, 14, 4, ANTHRACITE);
        for (int x = 2; x <= 12; x += 2) {
            fillRect(img, x, 3, 1, 2, VOID_DARK);
        }
        fillRect(img, 0, 7, 16, 1, VOID_DARK);

        // Y=8..16: front panel with 3 distinct fan openings
        fillRect(img, 0, 8, 16, 8, ANTHRACITE);
        fillRect(img, 0, 8, 16, 1, STEEL_LIGHT);
        fillRect(img, 0, 15, 16, 1, VOID_DARK);
        int[] fanXs = {1, 6, 11};
        for (int fx : fanXs) {
            fillRect(img, fx, 9, 4, 6, VOID_DARK);
            fillRect(img, fx + 1, 10, 2, 4, SLATE);
            fillRect(img, fx, 11, 4, 2, SLATE);
            fillRect(img, fx + 1, 11, 2, 2, STEEL_LIGHT);
            img.setRGB(fx + 1, 11, CERAMIC);
        }
        // RPM LED on right edge
        img.setRGB(15, 10, LED_CYAN);
        img.setRGB(15, 11, LED_EMERALD);
        return img;
    }

    private static BufferedImage drawPowerModuleItemTexture(int units) {
        BufferedImage img = blank();
        // Y=0..8: top lid
        fillRect(img, 0, 0, 16, 8, SLATE);
        fillRect(img, 0, 0, 16, 1, STEEL_LIGHT);
        fillRect(img, 1, 2, 14, 4, PANEL_DARK);
        fillRect(img, 2, 3, 12, 1, COPPER);
        fillRect(img, 0, 7, 16, 1, VOID_DARK);

        // Y=8..16: front panel (matte battery cassette + vertical charge bar)
        fillRect(img, 0, 8, 16, 8, ANTHRACITE);
        fillRect(img, 0, 8, 16, 1, STEEL_LIGHT);
        fillRect(img, 0, 15, 16, 1, VOID_DARK);
        fillRect(img, 1, 9, 10, 6, SLATE);
        fillRect(img, 2, 10, 8, 4, PANEL_DARK);
        fillRect(img, 2, 10, 8, 1, COPPER);
        if (units >= 4) {
            fillRect(img, 2, 12, 8, 1, STEEL);
        }
        if (units >= 8) {
            fillRect(img, 2, 13, 8, 1, COPPER_DARK);
        }
        if (units >= 16) {
            fillRect(img, 2, 10, 8, 1, 0xFFD4A745);
            fillRect(img, 1, 9, 1, 6, COPPER_DARK);
            fillRect(img, 2, 3, 12, 1, 0xFFD4A745);
        }
        // Vertical charge bar right
        fillRect(img, 12, 9, 3, 6, VOID_DARK);
        fillRect(img, 13, 10, 1, 1, LED_EMERALD);
        fillRect(img, 13, 11, 1, 1, LED_EMERALD);
        fillRect(img, 13, 12, 1, 1, LED_CYAN);
        fillRect(img, 13, 13, 1, 1, units >= 4 ? LED_CYAN : LED_AMBER);
        fillRect(img, 13, 14, 1, 1, units >= 16 ? LED_EMERALD : LED_AMBER);
        return img;
    }

    private static BufferedImage drawCreativePowerModuleItemTexture() {
        final int violet = 0xFFA855F7;
        final int rose = 0xFFF43F5E;
        BufferedImage img = blank();
        // Y=0..8: top lid with violet/rose power rails
        fillRect(img, 0, 0, 16, 8, SLATE);
        fillRect(img, 0, 0, 16, 1, violet);
        fillRect(img, 1, 2, 14, 4, VOID_DARK);
        fillRect(img, 2, 3, 12, 1, violet);
        fillRect(img, 4, 4, 8, 1, rose);
        fillRect(img, 0, 7, 16, 1, rose);

        // Y=8..16: front panel with violet/rose energy core + infinite bar
        fillRect(img, 0, 8, 16, 8, ANTHRACITE);
        fillRect(img, 0, 8, 16, 1, violet);
        fillRect(img, 0, 15, 16, 1, rose);
        fillRect(img, 1, 9, 10, 6, VOID_DARK);
        fillRect(img, 2, 10, 8, 4, PANEL_DARK);
        fillRect(img, 3, 11, 6, 1, violet);
        fillRect(img, 4, 12, 4, 1, rose);
        img.setRGB(2, 10, rose);
        img.setRGB(9, 10, violet);
        img.setRGB(2, 13, violet);
        img.setRGB(9, 13, rose);
        // Fullbright violet/rose infinite bar right
        fillRect(img, 12, 9, 3, 6, VOID_DARK);
        fillRect(img, 13, 10, 1, 1, rose);
        fillRect(img, 13, 11, 1, 1, violet);
        fillRect(img, 13, 12, 1, 1, rose);
        fillRect(img, 13, 13, 1, 1, violet);
        fillRect(img, 13, 14, 1, 1, rose);
        return img;
    }

    // -------------------------------------------------------------------------
    // 3D Chassis Material Textures
    // -------------------------------------------------------------------------
    private static BufferedImage drawChassisOuterTexture() {
        BufferedImage img = blank();
        // Matte brushed #232934 outer casing
        for (int y = 0; y < 16; y++) {
            int rowCol = switch (y % 4) {
                case 0 -> 0xFF28303C;
                case 2 -> 0xFF1F252F;
                default -> SLATE;
            };
            fillRect(img, 0, y, 16, 1, rowCol);
        }
        fillRect(img, 0, 0, 16, 1, STEEL);
        fillRect(img, 0, 15, 16, 1, ANTHRACITE);
        fillRect(img, 0, 0, 1, 16, STEEL);
        fillRect(img, 15, 0, 1, 16, ANTHRACITE);
        img.setRGB(1, 1, STEEL_LIGHT);
        img.setRGB(14, 1, STEEL_LIGHT);
        img.setRGB(1, 14, STEEL_LIGHT);
        img.setRGB(14, 14, STEEL_LIGHT);
        return img;
    }

    private static BufferedImage drawChassisInnerTexture() {
        BufferedImage img = blank();
        // Dark #101319 perforated interior
        fillRect(img, 0, 0, 16, 16, CHASSIS_INNER_DARK);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                if ((x + y) % 2 == 0) {
                    img.setRGB(x, y, VOID_DARK);
                } else if (x % 4 == 1 && y % 4 == 1) {
                    img.setRGB(x, y, ANTHRACITE);
                }
            }
        }
        return img;
    }

    private static BufferedImage drawChassisRailTexture() {
        BufferedImage img = blank();
        // Brushed #556175 rack rail/ear with subtle mounting holes
        for (int y = 0; y < 16; y++) {
            int rowCol = (y % 3 == 0) ? 0xFF616E84 : ((y % 3 == 1) ? STEEL_LIGHT : 0xFF4B5669);
            fillRect(img, 0, y, 16, 1, rowCol);
        }
        fillRect(img, 0, 0, 1, 16, CERAMIC);
        fillRect(img, 15, 0, 1, 16, STEEL);
        int[] holeYs = {2, 5, 8, 11, 14};
        for (int hy : holeYs) {
            fillRect(img, 6, hy, 4, 1, ANTHRACITE);
            img.setRGB(7, hy, VOID_DARK);
            img.setRGB(8, hy, VOID_DARK);
        }
        return img;
    }

    private static BufferedImage drawChassisCopperTexture() {
        BufferedImage img = blank();
        // Metallic #C87D4B copper manifold pipe with specular highlight
        for (int y = 0; y < 16; y++) {
            int rowCol = switch (y % 6) {
                case 0 -> COPPER_SPECULAR;
                case 1 -> 0xFFCF8756;
                case 2, 3 -> COPPER;
                case 4 -> COPPER_DARK;
                default -> 0xFF7D4826;
            };
            fillRect(img, 0, y, 16, 1, rowCol);
        }
        // Subtle pipe clamp collars
        fillRect(img, 4, 0, 1, 16, GOLD);
        fillRect(img, 11, 0, 1, 16, GOLD);
        fillRect(img, 0, 1, 16, 1, 0xFFE5AB82);
        return img;
    }

    // -------------------------------------------------------------------------
    // 3D Assembled Server Front Textures (16x16)
    // -------------------------------------------------------------------------
    private static BufferedImage drawServerFrontBare() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, ANTHRACITE);
        fillRect(img, 0, 0, 16, 1, STEEL_LIGHT);
        fillRect(img, 0, 15, 16, 1, VOID_DARK);
        fillRect(img, 0, 0, 1, 16, STEEL_LIGHT);
        fillRect(img, 15, 0, 1, 16, STEEL);
        // Handle bar left
        fillRect(img, 1, 2, 1, 12, STEEL);
        // 4 rows of twin drive caddies
        for (int y = 2; y <= 11; y += 3) {
            fillRect(img, 3, y, 4, 2, SLATE);
            fillRect(img, 8, y, 4, 2, SLATE);
            fillRect(img, 4, y + 1, 3, 1, PANEL_DARK);
            fillRect(img, 9, y + 1, 3, 1, PANEL_DARK);
            img.setRGB(3, y, CERAMIC);
            img.setRGB(8, y, CERAMIC);
            img.setRGB(5, y, VOID_DARK);
            img.setRGB(10, y, VOID_DARK);
        }
        // Status LED top-right
        fillRect(img, 13, 2, 1, 3, VOID_DARK);
        img.setRGB(13, 2, LED_EMERALD);
        return img;
    }

    private static BufferedImage drawServerFrontProline() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, PANEL_DARK);
        for (int y = 0; y < 16; y++) {
            for (int x = 3; x < 16; x++) {
                img.setRGB(x, y, ((x + y) % 2 == 0) ? VOID_DARK : ANTHRACITE);
            }
        }
        // Brushed silver handle left
        fillRect(img, 0, 0, 3, 16, STEEL_LIGHT);
        fillRect(img, 1, 0, 1, 16, CERAMIC);
        // Sharp emerald outline rectangle right-ish
        fillRect(img, 10, 4, 4, 8, BEZEL_PROLINE_EMERALD);
        fillRect(img, 11, 5, 2, 6, PANEL_DARK);
        return img;
    }

    private static BufferedImage drawServerFrontPoweredge() {
        BufferedImage img = blank();
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int phase = (x + (y & 1) * 2) & 3;
                int c = switch (phase) {
                    case 0 -> BEZEL_POWEREDGE_LIGHT;
                    case 1, 3 -> BEZEL_POWEREDGE_MID;
                    default -> BEZEL_POWEREDGE_DARK;
                };
                img.setRGB(x, y, c);
            }
        }
        fillRect(img, 0, 0, 1, 16, SLATE);
        fillRect(img, 15, 0, 1, 16, SLATE);
        // Blue dot left
        fillRect(img, 1, 6, 3, 3, BEZEL_POWEREDGE_DARK);
        img.setRGB(2, 7, BEZEL_POWEREDGE_BLUE);
        // Status LED visible through cutout on right
        fillRect(img, 13, 2, 1, 3, VOID_DARK);
        img.setRGB(13, 2, LED_EMERALD);
        return img;
    }

    private static BufferedImage drawServerFrontThinksys() {
        BufferedImage img = blank();
        for (int y = 0; y < 16; y++) {
            for (int x = 3; x < 16; x++) {
                img.setRGB(x, y, ((x + y) % 2 == 0) ? OBSIDIAN_MESH_MID : OBSIDIAN_MESH_DARK);
            }
        }
        // Crimson vertical bar left + silver divider
        fillRect(img, 0, 0, 2, 16, BEZEL_THINKSYS_RED);
        fillRect(img, 2, 0, 1, 16, CERAMIC);
        // Cyan LED slot right
        fillRect(img, 13, 3, 1, 10, LED_CYAN);
        return img;
    }

    private static BufferedImage drawServerFrontUnifiAlu() {
        BufferedImage img = blank();
        for (int y = 0; y < 16; y++) {
            int rowCol = switch (y % 3) {
                case 0 -> 0xFFDCE2EA;
                case 1 -> BEZEL_UNIFI_ALU;
                default -> 0xFFC5CDD8;
            };
            fillRect(img, 0, y, 16, 1, rowCol);
        }
        fillRect(img, 0, 0, 1, 16, 0xFFE6ECF3);
        fillRect(img, 15, 0, 1, 16, 0xFF9AA3B0);
        // 4x1 cyan LED slot mid-left
        fillRect(img, 3, 7, 4, 2, LED_CYAN);
        return img;
    }

    private static BufferedImage drawServerFrontObsidianMesh() {
        BufferedImage img = blank();
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                img.setRGB(x, y, ((x + y) % 2 == 0) ? OBSIDIAN_MESH_MID : OBSIDIAN_MESH_DARK);
            }
        }
        fillRect(img, 0, 0, 1, 16, ANTHRACITE);
        fillRect(img, 15, 0, 1, 16, ANTHRACITE);
        // Visible underlying emerald LED through mesh cutout on right
        fillRect(img, 13, 2, 2, 3, VOID_DARK);
        fillRect(img, 13, 2, 2, 1, LED_EMERALD);
        return img;
    }

    // -------------------------------------------------------------------------
    // Flat 16x16 Bezel Item Icons
    // -------------------------------------------------------------------------
    private static BufferedImage drawBezelIconProline() {
        BufferedImage img = blank();
        fillRect(img, 0, 4, 16, 8, VOID_DARK);
        fillRect(img, 1, 5, 14, 6, PANEL_DARK);
        for (int y = 5; y < 11; y++) {
            for (int x = 4; x < 15; x++) {
                img.setRGB(x, y, ((x + y) % 2 == 0) ? VOID_DARK : ANTHRACITE);
            }
        }
        // Silver handle left
        fillRect(img, 1, 5, 2, 6, CERAMIC);
        fillRect(img, 3, 5, 1, 6, STEEL_LIGHT);
        // Emerald hollow rectangle right
        fillRect(img, 10, 6, 4, 4, BEZEL_PROLINE_EMERALD);
        fillRect(img, 11, 7, 2, 2, PANEL_DARK);
        return img;
    }

    private static BufferedImage drawBezelIconPoweredge() {
        BufferedImage img = blank();
        fillRect(img, 0, 4, 16, 8, VOID_DARK);
        for (int y = 5; y < 11; y++) {
            for (int x = 1; x < 15; x++) {
                int phase = (x + (y & 1) * 2) & 3;
                int c = switch (phase) {
                    case 0 -> BEZEL_POWEREDGE_LIGHT;
                    case 1, 3 -> BEZEL_POWEREDGE_MID;
                    default -> BEZEL_POWEREDGE_DARK;
                };
                img.setRGB(x, y, c);
            }
        }
        // Blue dot left
        fillRect(img, 2, 7, 2, 2, BEZEL_POWEREDGE_DARK);
        img.setRGB(2, 7, BEZEL_POWEREDGE_BLUE);
        // Small transparent LED window right
        fillRect(img, 13, 6, 1, 4, TRANSPARENT);
        return img;
    }

    private static BufferedImage drawBezelIconThinksys() {
        BufferedImage img = blank();
        fillRect(img, 0, 4, 16, 8, VOID_DARK);
        for (int y = 5; y < 11; y++) {
            for (int x = 4; x < 15; x++) {
                img.setRGB(x, y, ((x + y) % 2 == 0) ? OBSIDIAN_MESH_MID : OBSIDIAN_MESH_DARK);
            }
        }
        // Crimson vertical bar left + silver divider
        fillRect(img, 1, 5, 2, 6, BEZEL_THINKSYS_RED);
        fillRect(img, 3, 5, 1, 6, CERAMIC);
        // Cyan slot right
        fillRect(img, 13, 6, 1, 4, LED_CYAN);
        return img;
    }

    private static BufferedImage drawBezelIconUnifiAlu() {
        BufferedImage img = blank();
        fillRect(img, 0, 4, 16, 8, VOID_DARK);
        for (int y = 5; y < 11; y++) {
            int rowCol = (y % 2 == 0) ? BEZEL_UNIFI_ALU : 0xFFC5CDD8;
            fillRect(img, 1, y, 14, 1, rowCol);
        }
        fillRect(img, 1, 5, 14, 1, 0xFFE6ECF3);
        fillRect(img, 1, 10, 14, 1, 0xFF9AA3B0);
        // 4x1 cyan LED slot mid-left
        fillRect(img, 3, 7, 4, 1, LED_CYAN);
        return img;
    }

    private static BufferedImage drawBezelIconObsidianMesh() {
        BufferedImage img = blank();
        fillRect(img, 0, 4, 16, 8, VOID_DARK);
        for (int y = 5; y < 11; y++) {
            for (int x = 1; x < 13; x++) {
                img.setRGB(x, y, ((x + y) % 2 == 0) ? OBSIDIAN_MESH_MID : OBSIDIAN_MESH_DARK);
            }
        }
        fillRect(img, 1, 5, 1, 6, ANTHRACITE);
        // Alpha cutout window right for status LED
        fillRect(img, 13, 5, 2, 6, TRANSPARENT);
        return img;
    }

    // -------------------------------------------------------------------------
    // 5 New 3D Server Front Textures (Phase 2.4D)
    // -------------------------------------------------------------------------
    private static BufferedImage drawServerFrontSupermicro() {
        BufferedImage img = blank();
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                img.setRGB(x, y, ((x + y) % 2 == 0) ? VOID_DARK : SLATE);
            }
        }
        fillRect(img, 0, 0, 2, 16, BEZEL_THINKSYS_RED);
        fillRect(img, 14, 0, 2, 16, BEZEL_THINKSYS_RED);
        fillRect(img, 2, 0, 12, 1, 0xFF38BDF8);
        fillRect(img, 2, 15, 12, 1, ANTHRACITE);
        fillRect(img, 12, 2, 2, 2, LED_CYAN);
        return img;
    }

    private static BufferedImage drawServerFrontCiscoUcs() {
        BufferedImage img = blank();
        for (int y = 0; y < 16; y++) {
            fillRect(img, 0, y, 16, 1, ((y & 1) == 0) ? BEZEL_POWEREDGE_MID : STEEL);
        }
        fillRect(img, 0, 0, 2, 16, BEZEL_POWEREDGE_LIGHT);
        fillRect(img, 14, 0, 2, 16, BEZEL_POWEREDGE_LIGHT);
        // Central metallic bridge
        fillRect(img, 5, 0, 6, 16, BEZEL_POWEREDGE_LIGHT);
        fillRect(img, 6, 4, 4, 8, BEZEL_POWEREDGE_DARK);
        fillRect(img, 7, 7, 2, 2, LED_CYAN);
        return img;
    }

    private static BufferedImage drawServerFrontFujitsuPrimergy() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, ANTHRACITE);
        for (int y = 1; y < 15; y++) {
            for (int x = 1; x < 15; x++) {
                boolean hole = (x % 3 == 0) && (y % 2 == 1);
                img.setRGB(x, y, hole ? VOID_DARK : SLATE);
            }
        }
        fillRect(img, 0, 0, 1, 16, STEEL);
        fillRect(img, 15, 0, 1, 16, STEEL);
        fillRect(img, 1, 6, 5, 3, BEZEL_THINKSYS_RED);
        fillRect(img, 12, 12, 2, 2, LED_EMERALD);
        return img;
    }

    private static BufferedImage drawServerFrontIbmPower() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, VOID_DARK);
        for (int y = 0; y < 16; y++) {
            for (int x = 3; x < 16; x++) {
                img.setRGB(x, y, ((x & 1) == 0) ? OBSIDIAN_MESH_MID : OBSIDIAN_MESH_DARK);
            }
        }
        fillRect(img, 0, 0, 1, 16, 0xFF2563EB);
        fillRect(img, 1, 0, 2, 16, COPPER);
        fillRect(img, 3, 0, 13, 1, STEEL_LIGHT);
        fillRect(img, 3, 15, 13, 1, ANTHRACITE);
        fillRect(img, 13, 2, 2, 2, 0xFF38BDF8);
        return img;
    }

    private static BufferedImage drawServerFrontAppleXserve() {
        BufferedImage img = blank();
        for (int y = 0; y < 16; y++) {
            int rowCol = switch (y % 3) {
                case 0 -> 0xFFE8EEF5;
                case 1 -> 0xFFD8E0EA;
                default -> 0xFFC5CDD8;
            };
            fillRect(img, 0, y, 16, 1, rowCol);
        }
        fillRect(img, 0, 0, 1, 16, 0xFFE8EEF5);
        fillRect(img, 15, 0, 1, 16, 0xFF9AA3B0);
        // Horizontal intake slot
        fillRect(img, 2, 7, 11, 2, VOID_DARK);
        fillRect(img, 2, 7, 11, 1, PANEL_DARK);
        fillRect(img, 13, 6, 1, 1, 0xFFE8EEF5);
        return img;
    }

    // -------------------------------------------------------------------------
    // Active Cooling Tower Textures (Phase 2.4D)
    // -------------------------------------------------------------------------
    private static BufferedImage drawActiveCoolingTowerSide(int mode) {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, SLATE);
        fillRect(img, 0, 0, 16, 2, STEEL);
        fillRect(img, 0, 14, 16, 2, STEEL);
        fillRect(img, 0, 0, 2, 16, STEEL_LIGHT);
        fillRect(img, 14, 0, 2, 16, ANTHRACITE);
        // Corner bolts
        for (int[] b : new int[][]{{1, 1}, {14, 1}, {1, 14}, {14, 14}}) {
            img.setRGB(b[0], b[1], CERAMIC);
        }
        // Horizontal louver ribs around sight glass
        for (int y = 3; y <= 12; y += 3) {
            fillRect(img, 2, y, 12, 1, PANEL_DARK);
        }
        // Center coolant sight-glass window
        int glassColor = switch (mode) {
            case 2 -> LED_CYAN;      // FLUID: glowing dielectric coolant
            case 1 -> COOLANT_DIM;   // AIR: muted standby cyan/emerald
            default -> VOID_DARK;    // OFF: dark unlit glass
        };
        fillRect(img, 4, 5, 8, 6, ANTHRACITE);
        fillRect(img, 5, 6, 6, 4, glassColor);
        if (mode == 2) {
            fillRect(img, 6, 6, 4, 1, 0xFFA5F3FC);
        } else if (mode == 1) {
            fillRect(img, 5, 6, 6, 1, LED_EMERALD);
        }
        return img;
    }

    private static BufferedImage drawActiveCoolingTowerTop() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, ANTHRACITE);
        fillRect(img, 0, 0, 16, 1, STEEL_LIGHT);
        fillRect(img, 0, 15, 16, 1, VOID_DARK);
        fillRect(img, 1, 1, 14, 14, SLATE);
        fillRect(img, 3, 3, 10, 10, PANEL_DARK);
        for (int x = 4; x <= 11; x += 2) {
            fillRect(img, x, 4, 1, 8, STEEL);
        }
        for (int[] b : new int[][]{{2, 2}, {13, 2}, {2, 13}, {13, 13}}) {
            img.setRGB(b[0], b[1], CERAMIC);
        }
        return img;
    }

    private static BufferedImage drawActiveCoolingTowerFlange() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, STEEL);
        fillRect(img, 0, 0, 16, 1, STEEL_LIGHT);
        fillRect(img, 0, 15, 16, 1, VOID_DARK);
        fillRect(img, 1, 1, 14, 14, ANTHRACITE);
        fillRect(img, 2, 2, 12, 12, VOID_DARK);
        for (int[] b : new int[][]{{1, 1}, {14, 1}, {1, 14}, {14, 14}}) {
            img.setRGB(b[0], b[1], CERAMIC);
        }
        // Subtle copper seal ring around open bore
        fillRect(img, 2, 1, 12, 1, COPPER_DARK);
        fillRect(img, 2, 14, 12, 1, COPPER_DARK);
        return img;
    }

    private static BufferedImage drawActiveCoolingTowerFanItem() {
        BufferedImage img = blank(); // Transparent around blades for inventory preview
        // 6-blade industrial rotor preview
        fillRect(img, 6, 6, 4, 4, STEEL);
        fillRect(img, 7, 7, 2, 2, LED_CYAN);
        // Vertical pair
        fillRect(img, 7, 1, 2, 5, SLATE);
        fillRect(img, 7, 10, 2, 5, SLATE);
        setPxAny(img, 8, 2, 0xFF94A3B8);
        setPxAny(img, 7, 13, 0xFF94A3B8);
        // Diagonal pairs
        fillRect(img, 2, 3, 4, 2, SLATE);
        fillRect(img, 10, 3, 4, 2, SLATE);
        fillRect(img, 2, 11, 4, 2, SLATE);
        fillRect(img, 10, 11, 4, 2, SLATE);
        setPxAny(img, 3, 3, 0xFF94A3B8);
        setPxAny(img, 12, 3, 0xFF94A3B8);
        setPxAny(img, 3, 12, 0xFF94A3B8);
        setPxAny(img, 12, 12, 0xFF94A3B8);
        return img;
    }

    private static BufferedImage drawActiveCoolingTowerHeatExchanger() {
        BufferedImage img = blank();
        // Dark internal radiator partition (#14181F base + #1A1E26 horizontal cooling fins)
        fillRect(img, 0, 0, 16, 16, 0xFF14181F);
        for (int y = 0; y < 16; y += 2) {
            fillRect(img, 0, y, 16, 1, ANTHRACITE);
        }
        // Subtle vertical structural manifold ribs
        fillRect(img, 0, 0, 1, 16, BG_DEEP);
        fillRect(img, 15, 0, 1, 16, BG_DEEP);
        fillRect(img, 7, 0, 2, 16, 0xFF11151C);
        return img;
    }

    private static BufferedImage drawActiveCoolingTowerGrille() {
        BufferedImage img = blank();
        // Calm orthogonal protective steel grille (#525D70 / #5F6B80)
        fillRect(img, 0, 0, 16, 16, 0xFF525D70);
        fillRect(img, 0, 0, 16, 1, 0xFF5F6B80);
        fillRect(img, 0, 15, 16, 1, 0xFF455062);
        return img;
    }

    private static CompletableFuture<?> saveText(CachedOutput cache, Path path, String content) {
        return CompletableFuture.runAsync(() -> {
            try {
                byte[] bytes = content.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
                cache.writeIfNeeded(path, bytes, HashCode.fromBytes(sha1.digest(bytes)));
            } catch (IOException | NoSuchAlgorithmException e) {
                throw new RuntimeException("Failed to write metadata " + path, e);
            }
        });
    }

    /**
     * Generates {@code block/rack_front_modules.png} ({@code 64x256} = 4 vertical animation frames
     * of {@code 64x64}).
     *
     * <p>Inside each {@code 64x64} frame:
     * <ul>
     *     <li>Col A ({@code X = 2..30}, 28 px wide): {@code BLANK} ({@code Y=1..3}),
     *         {@code BAY_LFF} ({@code Y=5..7}), {@code BAY_SFF} ({@code Y=9..11}),
     *         {@code BAY_NVME} ({@code Y=13..15}), {@code FAN_1U} ({@code Y=17..19}),
     *         {@code FAN_2U} ({@code Y=21..25}, 4f), {@code FAN_3U} ({@code Y=27..33}, 4f),
     *         {@code FAN_4U} ({@code Y=35..43}, 4f).</li>
     *     <li>Col B ({@code X = 34..62}, 28 px wide): stationary unpowered {@code FAN_1U..FAN_4U}
     *         (identical across all 4 frames).</li>
     * </ul>
     * Every strip receives 1 px top/bottom and 2 px left/right mipmap edge-repeat padding.
     */
    private static BufferedImage drawRackFrontModulesAtlas() {
        BufferedImage img = blank(64, 256);
        final int w = 28;
        final int colA = 2;
        final int colB = 34;

        for (int frame = 0; frame < 4; frame++) {
            int fy = frame * 64;

            // BLANK (Y = 1..3)
            drawFrontBlank(img, colA, fy + 1, w, 2);
            padStrip(img, colA, fy + 1, w, 2);

            // BAY_LFF (Y = 5..7) — 4 wide 3.5" caddies
            drawFrontBayLff(img, colA, fy + 5, w, 2);
            padStrip(img, colA, fy + 5, w, 2);

            // BAY_SFF (Y = 9..11) — 8 vertical 2.5" caddies
            drawFrontBaySff(img, colA, fy + 9, w, 2);
            padStrip(img, colA, fy + 9, w, 2);

            // BAY_NVME (Y = 13..15) — 8 U.2 NVMe bays w/ cyan LED dots
            drawFrontBayNvme(img, colA, fy + 13, w, 2);
            padStrip(img, colA, fy + 13, w, 2);

            // FAN_1U (Y = 17..19) — 6 narrow horizontal 40mm high-pressure intake slits
            drawFrontFan1u(img, colA, fy + 17, w, 2, frame, true);
            padStrip(img, colA, fy + 17, w, 2);
            drawFrontFan1u(img, colB, fy + 17, w, 2, 0, false);
            padStrip(img, colB, fy + 17, w, 2);

            // FAN_2U (Y = 21..25) — 4 square 80mm fan cages
            drawFrontFanMultiU(img, colA, fy + 21, w, 4, 4, frame, true);
            padStrip(img, colA, fy + 21, w, 4);
            drawFrontFanMultiU(img, colB, fy + 21, w, 4, 4, 0, false);
            padStrip(img, colB, fy + 21, w, 4);

            // FAN_3U (Y = 27..33) — 3 large 120mm fans
            drawFrontFanMultiU(img, colA, fy + 27, w, 6, 3, frame, true);
            padStrip(img, colA, fy + 27, w, 6);
            drawFrontFanMultiU(img, colB, fy + 27, w, 6, 3, 0, false);
            padStrip(img, colB, fy + 27, w, 6);

            // FAN_4U (Y = 35..43) — 3 massive 140mm rotors
            drawFrontFanMultiU(img, colA, fy + 35, w, 8, 3, frame, true);
            padStrip(img, colA, fy + 35, w, 8);
            drawFrontFanMultiU(img, colB, fy + 35, w, 8, 3, 0, false);
            padStrip(img, colB, fy + 35, w, 8);
        }
        return img;
    }

    private static void drawFrontBlank(BufferedImage img, int x0, int y0, int w, int h) {
        fillRectAny(img, x0, y0, w, h, ANTHRACITE);
        fillRectAny(img, x0, y0, w, 1, SLATE);
        fillRectAny(img, x0, y0 + h - 1, w, 1, PANEL_DARK);
        fillRectAny(img, x0, y0, 1, h, STEEL);
        fillRectAny(img, x0 + w - 1, y0, 1, h, STEEL);
        // Subtle brushed horizontal highlight
        fillRectAny(img, x0 + 3, y0, w - 6, 1, 0xFF28303D);
        // Corner mounting screws
        setPxAny(img, x0 + 1, y0, CERAMIC);
        setPxAny(img, x0 + w - 2, y0, CERAMIC);
        setPxAny(img, x0 + 1, y0 + h - 1, STEEL_LIGHT);
        setPxAny(img, x0 + w - 2, y0 + h - 1, STEEL_LIGHT);
    }

    private static void drawFrontBayLff(BufferedImage img, int x0, int y0, int w, int h) {
        fillRectAny(img, x0, y0, w, h, VOID_DARK);
        fillRectAny(img, x0, y0, 1, h, STEEL);
        fillRectAny(img, x0 + w - 1, y0, 1, h, STEEL);
        // 4 wide 3.5" LFF caddy segments with steel latch tabs
        for (int c = 0; c < 4; c++) {
            int cx = x0 + 2 + c * 6;
            fillRectAny(img, cx, y0, 5, h, SLATE);
            fillRectAny(img, cx, y0, 1, h, STEEL_LIGHT);
            setPxAny(img, cx + 1, y0, CERAMIC);
            fillRectAny(img, cx + 2, y0, 2, 1, PANEL_DARK);
            fillRectAny(img, cx + 1, y0 + 1, 4, 1, ANTHRACITE);
            setPxAny(img, cx + 4, y0, STEEL);
        }
    }

    private static void drawFrontBaySff(BufferedImage img, int x0, int y0, int w, int h) {
        fillRectAny(img, x0, y0, w, h, VOID_DARK);
        fillRectAny(img, x0, y0, 1, h, STEEL);
        fillRectAny(img, x0 + w - 1, y0, 1, h, STEEL);
        // 8 narrow vertical 2.5" SFF caddies
        for (int c = 0; c < 8; c++) {
            int cx = x0 + 2 + c * 3;
            fillRectAny(img, cx, y0, 2, h, SLATE);
            setPxAny(img, cx, y0, STEEL_LIGHT);
            setPxAny(img, cx, y0 + 1, ANTHRACITE);
            setPxAny(img, cx + 1, y0, CERAMIC);
            setPxAny(img, cx + 1, y0 + 1, PANEL_DARK);
        }
    }

    private static void drawFrontBayNvme(BufferedImage img, int x0, int y0, int w, int h) {
        fillRectAny(img, x0, y0, w, h, VOID_DARK);
        fillRectAny(img, x0, y0, 1, h, STEEL_LIGHT);
        fillRectAny(img, x0 + w - 1, y0, 1, h, STEEL_LIGHT);
        // 8 U.2 NVMe segments w/ cyan status LED dots (#22D3EE)
        for (int c = 0; c < 8; c++) {
            int cx = x0 + 2 + c * 3;
            fillRectAny(img, cx, y0, 2, h, PANEL_DARK);
            setPxAny(img, cx, y0, STEEL);
            setPxAny(img, cx + 1, y0, LED_CYAN);
            setPxAny(img, cx, y0 + 1, SLATE);
            setPxAny(img, cx + 1, y0 + 1, ANTHRACITE);
        }
    }

    private static void drawFrontFan1u(BufferedImage img, int x0, int y0, int w, int h, int frame, boolean powered) {
        fillRectAny(img, x0, y0, w, h, ANTHRACITE);
        fillRectAny(img, x0, y0, 1, h, STEEL);
        fillRectAny(img, x0 + w - 1, y0, 1, h, STEEL);
        // 6 narrow horizontal 40mm high-pressure intake slits + dark turbine shadow
        for (int c = 0; c < 6; c++) {
            int sx = x0 + 2 + c * 4;
            fillRectAny(img, sx, y0, 3, h, VOID_DARK);
            int shimmer = powered ? ((frame + c) % 2 == 0 ? STEEL_LIGHT : STEEL) : PANEL_DARK;
            int shadow = powered ? SLATE : PANEL_DARK;
            setPxAny(img, sx + (frame % 3), y0, shimmer);
            setPxAny(img, sx + ((frame + 1) % 3), y0 + 1, shadow);
        }
    }

    private static void drawFrontFanMultiU(
            BufferedImage img,
            int x0,
            int y0,
            int w,
            int h,
            int fanCount,
            int frame,
            boolean powered
    ) {
        fillRectAny(img, x0, y0, w, h, ANTHRACITE);
        fillRectAny(img, x0, y0, w, 1, STEEL_LIGHT);
        fillRectAny(img, x0, y0 + h - 1, w, 1, VOID_DARK);
        fillRectAny(img, x0, y0, 1, h, STEEL);
        fillRectAny(img, x0 + w - 1, y0, 1, h, STEEL);

        int innerW = w - 2;
        int cellW = innerW / fanCount;
        int startX = x0 + 1 + (innerW - cellW * fanCount) / 2;
        int bladeColor = powered ? STEEL_LIGHT : SLATE;
        int bladeDark = powered ? STEEL : PANEL_DARK;
        int hubColor = powered ? LED_CYAN : STEEL;

        for (int i = 0; i < fanCount; i++) {
            int fx = startX + i * cellW;
            int padX = (cellW >= 8) ? 1 : 0;
            int boxX = fx + padX;
            int boxW = cellW - padX * 2;
            fillRectAny(img, boxX, y0, boxW, h, VOID_DARK);
            // Cage border
            fillRectAny(img, boxX, y0, 1, h, SLATE);
            fillRectAny(img, boxX + boxW - 1, y0, 1, h, SLATE);

            // Rotating rotor cross blades inside cage
            double cx = boxX + (boxW - 1) * 0.5;
            double cy = y0 + (h - 1) * 0.5;
            double angle = (frame % 4) * (Math.PI / 4.0);
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            double rad = Math.min(boxW, h) * 0.45;
            for (int y = y0; y < y0 + h; y++) {
                for (int x = boxX; x < boxX + boxW; x++) {
                    double dx = x - cx;
                    double dy = y - cy;
                    double dist = Math.sqrt(dx * dx + dy * dy);
                    if (dist <= rad) {
                        double rx = dx * cos - dy * sin;
                        double ry = dx * sin + dy * cos;
                        if (Math.abs(rx) < 0.8 || Math.abs(ry) < 0.8) {
                            setPxAny(img, x, y, (rx + ry >= 0) ? bladeColor : bladeDark);
                        }
                    }
                }
            }
            // Center rotor hub
            setPxAny(img, (int) Math.round(cx), (int) Math.round(cy), hubColor);
        }
    }

    /**
     * Generates {@code block/toploader_drawer.png} ({@code 64x64} static atlas divided into
     * {@code 16x16} cells).
     */
    private static BufferedImage drawTopLoaderDrawerAtlas() {
        BufferedImage img = blank(64, 64);

        // Fill base with dark anthracite
        fillRectAny(img, 0, 0, 64, 64, ANTHRACITE);

        // Cell (0,0): Drawer tray outer wall
        fillRectAny(img, 0, 0, 16, 16, ANTHRACITE);
        fillRectAny(img, 0, 0, 16, 1, STEEL_LIGHT);
        fillRectAny(img, 0, 1, 16, 1, STEEL);
        fillRectAny(img, 0, 14, 16, 1, SLATE);
        fillRectAny(img, 0, 15, 16, 1, VOID_DARK);
        for (int y = 4; y <= 11; y += 3) {
            fillRectAny(img, 1, y, 14, 1, PANEL_DARK);
        }
        setPxAny(img, 2, 2, CERAMIC);
        setPxAny(img, 13, 2, CERAMIC);

        // Cell (1,0): Smooth brushed steel telescoping rail & front pull handle (zero pixel noise)
        fillRectAny(img, 16, 0, 16, 16, 0xFF4B5568);
        fillRectAny(img, 16, 0, 16, 1, 0xFF64748B);
        fillRectAny(img, 16, 1, 16, 6, 0xFF556175);
        fillRectAny(img, 16, 7, 16, 2, STEEL);
        fillRectAny(img, 16, 9, 16, 6, 0xFF4B5568);
        fillRectAny(img, 16, 15, 16, 1, STEEL);

        // Cell (2,0): Empty addressed bay well (#0C0E12)
        fillRectAny(img, 32, 0, 16, 16, SLATE);
        fillRectAny(img, 33, 1, 14, 14, VOID_DARK);
        fillRectAny(img, 34, 2, 12, 12, 0xFF0A0C10);
        // Subtle recessed guide ribs & gold backplane pins
        fillRectAny(img, 34, 12, 12, 1, 0xFF1F2631);
        for (int x = 36; x <= 42; x += 3) {
            setPxAny(img, x, 13, GOLD);
        }

        // Cell (3,0): Unaddressed blank bay well (#1E242E)
        fillRectAny(img, 48, 0, 16, 16, PANEL_DARK);
        fillRectAny(img, 49, 1, 14, 14, 0xFF1E242E);
        fillRectAny(img, 49, 1, 14, 1, STEEL);
        for (int i = 2; i < 14; i += 4) {
            setPxAny(img, 48 + i, i, SLATE);
            setPxAny(img, 48 + Math.min(14, i + 1), i, SLATE);
        }

        // Cell (0,1): Brushed silver HDD caddy (#9AA3B0)
        fillRectAny(img, 0, 16, 16, 16, SLATE);
        fillRectAny(img, 1, 17, 14, 14, CERAMIC);
        fillRectAny(img, 1, 17, 14, 2, 0xFFCBD5E1);
        fillRectAny(img, 1, 29, 14, 2, 0xFF64748B);
        fillRectAny(img, 3, 21, 10, 6, 0xFF838D9C);
        fillRectAny(img, 4, 22, 8, 1, 0xFFB0B8C4);
        fillRectAny(img, 4, 25, 8, 1, STEEL);

        // Cell (1,1): Anthracite SATA SSD caddy (#232934)
        fillRectAny(img, 16, 16, 16, 16, PANEL_DARK);
        fillRectAny(img, 17, 17, 14, 14, SLATE);
        fillRectAny(img, 17, 17, 14, 2, STEEL);
        fillRectAny(img, 17, 29, 14, 2, VOID_DARK);
        fillRectAny(img, 19, 21, 10, 6, ANTHRACITE);
        fillRectAny(img, 20, 22, 8, 1, STEEL_LIGHT);
        fillRectAny(img, 20, 25, 8, 1, COOLANT_DIM);

        // Cell (2,1): Deep anthracite SAS SSD caddy (#1A1E26)
        fillRectAny(img, 32, 16, 16, 16, VOID_DARK);
        fillRectAny(img, 33, 17, 14, 14, ANTHRACITE);
        fillRectAny(img, 33, 17, 14, 2, STEEL_LIGHT);
        fillRectAny(img, 33, 29, 14, 2, 0xFF0A0C10);
        fillRectAny(img, 35, 21, 10, 6, PANEL_DARK);
        fillRectAny(img, 36, 22, 8, 1, CERAMIC);
        fillRectAny(img, 36, 24, 3, 1, LED_CYAN);
        fillRectAny(img, 41, 24, 3, 1, LED_EMERALD);

        // Cell (3,1): Pure white tintable cell (for T1-T6 handles & emissive Emerald LED)
        fillRectAny(img, 48, 16, 16, 16, 0xFFFFFFFF);

        // Cell (0,2): Dark hollow rack bay interior
        fillRectAny(img, 0, 32, 16, 16, 0xFF0A0C10);
        fillRectAny(img, 0, 32, 1, 16, PANEL_DARK);
        fillRectAny(img, 15, 32, 1, 16, PANEL_DARK);

        // Cell (1,2): Drawer top frame bezel steel
        fillRectAny(img, 16, 32, 16, 16, ANTHRACITE);
        fillRectAny(img, 16, 32, 16, 1, STEEL_LIGHT);
        fillRectAny(img, 16, 47, 16, 1, VOID_DARK);
        fillRectAny(img, 16, 32, 1, 16, STEEL);
        fillRectAny(img, 31, 32, 1, 16, STEEL);

        return img;
    }

    private static BufferedImage drawCreativeBenchmarkBlock(boolean isPoolSource) {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        // Anthracite outer housing + brushed steel frame
        fillRectAny(img, 0, 0, 16, 16, ANTHRACITE);
        fillRectAny(img, 1, 1, 14, 14, SLATE);
        fillRectAny(img, 2, 2, 12, 12, PANEL_DARK);
        fillRectAny(img, 3, 3, 10, 10, VOID_DARK);

        // Violet/Rose creative corner caps
        int creativeViolet = PHOTONIC;
        int creativeRose = 0xFFF43F5E;
        int[][] corners = {{0, 0}, {14, 0}, {0, 14}, {14, 14}};
        for (int[] c : corners) {
            fillRectAny(img, c[0], c[1], 2, 2, creativeViolet);
        }
        img.setRGB(1, 1, creativeRose);
        img.setRGB(14, 1, creativeRose);
        img.setRGB(1, 14, creativeRose);
        img.setRGB(14, 14, creativeRose);

        // Steel border ticks at mid-edges
        fillRectAny(img, 6, 0, 4, 1, STEEL_LIGHT);
        fillRectAny(img, 6, 15, 4, 1, STEEL);
        fillRectAny(img, 0, 6, 1, 4, STEEL_LIGHT);
        fillRectAny(img, 15, 6, 1, 4, STEEL);

        if (isPoolSource) {
            // Cyan outward emitter core
            fillRectAny(img, 4, 4, 8, 8, COOLANT_DIM);
            fillRectAny(img, 5, 5, 6, 6, COOLANT);
            fillRectAny(img, 6, 6, 4, 4, LED_CYAN);
            fillRectAny(img, 7, 7, 2, 2, 0xFFE6ECF5);
            // Outward cardinal chevrons
            img.setRGB(7, 2, LED_CYAN);
            img.setRGB(8, 2, LED_CYAN);
            img.setRGB(7, 13, LED_CYAN);
            img.setRGB(8, 13, LED_CYAN);
            img.setRGB(2, 7, LED_CYAN);
            img.setRGB(2, 8, LED_CYAN);
            img.setRGB(13, 7, LED_CYAN);
            img.setRGB(13, 8, LED_CYAN);
        } else {
            // Amber/crimson inward void funnel core
            fillRectAny(img, 4, 4, 8, 8, LED_AMBER);
            fillRectAny(img, 5, 5, 6, 6, LED_CRIMSON);
            fillRectAny(img, 6, 6, 4, 4, 0xFF3F0D14);
            fillRectAny(img, 7, 7, 2, 2, VOID_DARK);
            // Inward cardinal funnel markers
            img.setRGB(7, 2, LED_AMBER);
            img.setRGB(8, 2, LED_AMBER);
            img.setRGB(7, 13, LED_AMBER);
            img.setRGB(8, 13, LED_AMBER);
            img.setRGB(2, 7, LED_AMBER);
            img.setRGB(2, 8, LED_AMBER);
            img.setRGB(13, 7, LED_AMBER);
            img.setRGB(13, 8, LED_AMBER);
        }

        return img;
    }
}
