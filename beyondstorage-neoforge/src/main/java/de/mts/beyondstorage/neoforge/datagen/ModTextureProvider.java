package de.mts.beyondstorage.neoforge.datagen;

import com.google.common.hash.HashCode;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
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
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/rack_modules.png"), drawRackModulesAtlas()));
            } else if ("cooling_tower".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/cooling_tower_side.png"), drawCoolingTowerSide()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/cooling_tower_top.png"), drawCoolingTowerTop()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/cooling_tower_front_off.png"), drawCoolingTowerFront(0)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/cooling_tower_front_air.png"), drawCoolingTowerFront(1)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/cooling_tower_front_fluid.png"), drawCoolingTowerFront(2)));
            } else if ("network_cable".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/network_cable.png"), drawNetworkCable()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/network_cable_collar.png"), drawNetworkCableCollar()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/cable_white.png"), drawCableWhite()));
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
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/silicate_ore.png"), drawOre(0xFF7D7D7D, 0xFF686868, MONOSILICON)));
            } else if ("deepslate_silicate_ore".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/deepslate_silicate_ore.png"), drawOre(0xFF4A4A52, 0xFF393940, MONOSILICON)));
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
        drawBevelBox(img, ANTHRACITE, SLATE, STEEL);
        fillRect(img, 3, 3, 10, 10, ANTHRACITE);
        for (int y = 4; y <= 10; y += 2) {
            fillRect(img, 4, y, 8, 1, VOID_DARK);
        }
        return img;
    }

    /**
     * Generates the deterministic {@code 128x64} (8x4 grid of 16x16 cells) texture atlas for all
     * dynamic {@code server_rack} modules.
     */
    private static BufferedImage drawRackModulesAtlas() {
        BufferedImage atlas = new BufferedImage(128, 64, BufferedImage.TYPE_INT_ARGB);

        // (0,0) Module chassis metal (sides/top/bottom/back of inserted tray)
        fillCell(atlas, 0, 0, 0, 0, 16, 16, SLATE);
        fillCell(atlas, 0, 0, 0, 0, 16, 1, STEEL_LIGHT);
        fillCell(atlas, 0, 0, 0, 15, 16, 1, VOID_DARK);
        fillCell(atlas, 0, 0, 1, 1, 14, 14, ANTHRACITE);
        for (int y = 3; y <= 11; y += 3) {
            fillCell(atlas, 0, 0, 2, y, 12, 1, PANEL_DARK);
            fillCell(atlas, 0, 0, 2, y + 1, 12, 1, 0xFF202631);
        }
        atlas.setRGB(1, 1, CERAMIC);
        atlas.setRGB(14, 1, CERAMIC);
        atlas.setRGB(1, 14, STEEL);
        atlas.setRGB(14, 14, STEEL);

        // (1,0) SERVER / STORAGE: left handle bar, high-contrast drive caddies w/ pull latches, right LED slot
        fillCell(atlas, 1, 0, 0, 0, 16, 16, ANTHRACITE);
        fillCell(atlas, 1, 0, 0, 0, 16, 1, STEEL_LIGHT);
        fillCell(atlas, 1, 0, 0, 15, 16, 1, VOID_DARK);
        fillCell(atlas, 1, 0, 0, 1, 1, 14, STEEL_LIGHT);
        fillCell(atlas, 1, 0, 15, 1, 1, 14, STEEL);
        fillCell(atlas, 1, 0, 1, 2, 1, 12, STEEL); // left rack ear handle
        for (int y = 2; y <= 12; y += 3) {
            // Left & right drive caddy bays with dark divider seam
            fillCell(atlas, 1, 0, 3, y, 4, 2, SLATE);
            fillCell(atlas, 1, 0, 8, y, 4, 2, SLATE);
            fillCell(atlas, 1, 0, 4, y + 1, 3, 1, PANEL_DARK);
            fillCell(atlas, 1, 0, 9, y + 1, 3, 1, PANEL_DARK);
            // High-contrast ceramic/steel pull latches
            atlas.setRGB(16 + 3, y, CERAMIC);
            atlas.setRGB(16 + 3, y + 1, STEEL_LIGHT);
            atlas.setRGB(16 + 8, y, CERAMIC);
            atlas.setRGB(16 + 8, y + 1, STEEL_LIGHT);
            // Drive bay micro vents
            atlas.setRGB(16 + 5, y, VOID_DARK);
            atlas.setRGB(16 + 10, y, VOID_DARK);
        }
        fillCell(atlas, 1, 0, 13, 2, 1, 3, VOID_DARK); // LED socket

        // (2,0) SERVER / COMPUTE: fine perforation matrix + vertical load indicator track
        fillCell(atlas, 2, 0, 0, 0, 16, 16, ANTHRACITE);
        fillCell(atlas, 2, 0, 0, 0, 16, 1, STEEL_LIGHT);
        fillCell(atlas, 2, 0, 0, 15, 16, 1, VOID_DARK);
        fillCell(atlas, 2, 0, 0, 1, 1, 14, STEEL);
        fillCell(atlas, 2, 0, 15, 1, 1, 14, STEEL);
        for (int y = 2; y <= 13; y++) {
            for (int x = 1; x <= 10; x++) {
                if ((x + y) % 2 == 0) {
                    atlas.setRGB(32 + x, y, VOID_DARK);
                } else if (y % 2 == 0) {
                    atlas.setRGB(32 + x, y, SLATE);
                }
            }
        }
        fillCell(atlas, 2, 0, 11, 2, 2, 12, BG_DEEP); // vertical load track
        for (int y = 3; y <= 12; y += 2) {
            fillCell(atlas, 2, 0, 11, y, 2, 1, PANEL_DARK);
        }
        fillCell(atlas, 2, 0, 13, 2, 1, 3, VOID_DARK);

        // (3,0) SERVER / GPU: dual deep air intakes + louver slats + cyan accent channel
        fillCell(atlas, 3, 0, 0, 0, 16, 16, PANEL_DARK);
        fillCell(atlas, 3, 0, 0, 0, 16, 1, STEEL_LIGHT);
        fillCell(atlas, 3, 0, 0, 15, 16, 1, VOID_DARK);
        fillCell(atlas, 3, 0, 0, 1, 1, 14, STEEL);
        fillCell(atlas, 3, 0, 15, 1, 1, 14, STEEL);
        fillCell(atlas, 3, 0, 1, 2, 6, 12, VOID_DARK);
        fillCell(atlas, 3, 0, 8, 2, 6, 12, VOID_DARK);
        for (int y = 3; y <= 12; y += 2) {
            fillCell(atlas, 3, 0, 2, y, 4, 1, STEEL);
            fillCell(atlas, 3, 0, 9, y, 4, 1, STEEL);
        }
        fillCell(atlas, 3, 0, 1, 7, 14, 1, COOLANT_DIM); // cyan accent groove
        atlas.setRGB(48 + 7, 7, LED_CYAN);

        // (4,0) SERVER / SXM: copper manifold left + deep fin channels + GPU LED bank
        fillCell(atlas, 4, 0, 0, 0, 16, 16, ANTHRACITE);
        fillCell(atlas, 4, 0, 0, 0, 16, 1, STEEL_LIGHT);
        fillCell(atlas, 4, 0, 0, 15, 16, 1, VOID_DARK);
        fillCell(atlas, 4, 0, 0, 1, 3, 14, COPPER);
        fillCell(atlas, 4, 0, 0, 1, 1, 14, 0xFFD99566); // copper edge specular
        fillCell(atlas, 4, 0, 1, 2, 1, 12, COPPER_DARK);
        fillCell(atlas, 4, 0, 2, 3, 1, 1, GOLD);
        fillCell(atlas, 4, 0, 2, 12, 1, 1, GOLD);
        fillCell(atlas, 4, 0, 4, 2, 9, 12, VOID_DARK);
        for (int x = 4; x <= 12; x += 2) {
            fillCell(atlas, 4, 0, x, 2, 1, 12, SLATE);
            atlas.setRGB(64 + x, 2, STEEL_LIGHT);
        }
        fillCell(atlas, 4, 0, 14, 2, 1, 11, VOID_DARK);

        // (5,0) SERVER / BLADE: 4 distinct 3px vertical blades with crisp 1px dividers
        fillCell(atlas, 5, 0, 0, 0, 16, 16, VOID_DARK);
        int[] bladeXs = {0, 4, 8, 12};
        for (int bx : bladeXs) {
            fillCell(atlas, 5, 0, bx, 0, 3, 1, STEEL_LIGHT); // top seam
            fillCell(atlas, 5, 0, bx, 1, 3, 14, STEEL);
            fillCell(atlas, 5, 0, bx, 15, 3, 1, BG_DEEP); // bottom seam
            fillCell(atlas, 5, 0, bx + 1, 4, 1, 9, ANTHRACITE);
            fillCell(atlas, 5, 0, bx + 1, 2, 1, 1, VOID_DARK); // top LED slot
            atlas.setRGB(80 + bx, 13, CERAMIC); // pull latch dot
        }

        // (6,0) SWITCH (SW-A): dense RJ45 port matrix + left tier pixel slot
        fillCell(atlas, 6, 0, 0, 0, 16, 16, STEEL);
        fillCell(atlas, 6, 0, 0, 0, 16, 1, STEEL_LIGHT);
        fillCell(atlas, 6, 0, 0, 15, 16, 1, VOID_DARK);
        fillCell(atlas, 6, 0, 0, 1, 1, 14, ANTHRACITE); // tier pixel column
        for (int x = 2; x <= 12; x += 2) {
            fillCell(atlas, 6, 0, x, 3, 1, 4, VOID_DARK);
            fillCell(atlas, 6, 0, x, 9, 1, 4, VOID_DARK);
            atlas.setRGB(96 + x, 3, GOLD); // tiny contact lip
            atlas.setRGB(96 + x, 12, GOLD);
        }
        fillCell(atlas, 6, 0, 14, 2, 1, 2, VOID_DARK); // status LED slot

        // (7,0) SWITCH (SW-B): 3 optical transceiver cages with cyan fiber core
        fillCell(atlas, 7, 0, 0, 0, 16, 16, SLATE);
        fillCell(atlas, 7, 0, 0, 0, 16, 1, STEEL_LIGHT);
        fillCell(atlas, 7, 0, 0, 15, 16, 1, VOID_DARK);
        fillCell(atlas, 7, 0, 0, 1, 1, 14, ANTHRACITE); // tier pixel column
        int[] cageXs = {2, 6, 10};
        for (int cx : cageXs) {
            fillCell(atlas, 7, 0, cx, 2, 3, 1, STEEL_LIGHT); // cage lip
            fillCell(atlas, 7, 0, cx, 3, 3, 10, VOID_DARK);
            fillCell(atlas, 7, 0, cx + 1, 5, 1, 6, COOLANT);
            atlas.setRGB(112 + cx + 1, 7, LED_CYAN);
            fillCell(atlas, 7, 0, cx, 13, 3, 1, STEEL);
        }
        fillCell(atlas, 7, 0, 14, 2, 1, 2, VOID_DARK);

        // (0,1) ROUTER: WAN port left (amber), brushed steel center plate, LAN port right (cyan)
        fillCell(atlas, 0, 1, 0, 0, 16, 16, STEEL);
        fillCell(atlas, 0, 1, 0, 0, 16, 1, STEEL_LIGHT);
        fillCell(atlas, 0, 1, 0, 15, 16, 1, VOID_DARK);
        fillCell(atlas, 0, 1, 1, 3, 3, 10, VOID_DARK); // WAN socket
        fillCell(atlas, 0, 1, 2, 5, 1, 6, LED_AMBER);
        fillCell(atlas, 0, 1, 5, 2, 6, 12, 0xFF475266); // brushed steel center plate
        fillCell(atlas, 0, 1, 5, 7, 6, 1, STEEL_LIGHT);
        fillCell(atlas, 0, 1, 5, 8, 6, 1, SLATE);
        atlas.setRGB(5, 16 + 2, CERAMIC);
        atlas.setRGB(10, 16 + 2, CERAMIC);
        atlas.setRGB(5, 16 + 13, CERAMIC);
        atlas.setRGB(10, 16 + 13, CERAMIC);
        fillCell(atlas, 0, 1, 12, 3, 3, 10, VOID_DARK); // LAN socket
        fillCell(atlas, 0, 1, 13, 5, 1, 6, LED_CYAN);

        // (1,1) COOLING (2U): 3 side-by-side fan grilles with dark shroud and cross blades
        fillCell(atlas, 1, 1, 0, 0, 16, 16, ANTHRACITE);
        fillCell(atlas, 1, 1, 0, 0, 16, 1, STEEL_LIGHT);
        fillCell(atlas, 1, 1, 0, 15, 16, 1, VOID_DARK);
        int[] fanXs = {1, 6, 11};
        for (int fx : fanXs) {
            fillCell(atlas, 1, 1, fx, 2, 4, 1, SLATE);
            fillCell(atlas, 1, 1, fx, 3, 4, 10, VOID_DARK);
            fillCell(atlas, 1, 1, fx + 1, 4, 2, 8, SLATE);
            fillCell(atlas, 1, 1, fx, 7, 4, 2, SLATE);
            fillCell(atlas, 1, 1, fx + 1, 7, 2, 2, STEEL_LIGHT);
            fillCell(atlas, 1, 1, fx, 13, 4, 1, SLATE);
        }

        // (2,1) POWER / UPS: matte battery cassette + copper seam + crisp charge scale
        fillCell(atlas, 2, 1, 0, 0, 16, 16, ANTHRACITE);
        fillCell(atlas, 2, 1, 0, 0, 16, 1, STEEL_LIGHT);
        fillCell(atlas, 2, 1, 0, 15, 16, 1, VOID_DARK);
        fillCell(atlas, 2, 1, 1, 2, 10, 12, SLATE);
        fillCell(atlas, 2, 1, 2, 3, 8, 10, PANEL_DARK);
        fillCell(atlas, 2, 1, 2, 3, 8, 1, COPPER); // terminal bus bar
        for (int y = 5; y <= 11; y += 3) {
            fillCell(atlas, 2, 1, 3, y, 6, 1, STEEL);
        }
        fillCell(atlas, 2, 1, 12, 2, 3, 12, VOID_DARK); // vertical charge bar cavity
        for (int y = 3; y <= 12; y += 2) {
            atlas.setRGB(32 + 12, y, STEEL); // crisp charge scale ticks
        }

        // (3,1) Pure white swatch for tinted full-bright emissive LEDs, bars, strips & tier pixels
        fillCell(atlas, 3, 1, 0, 0, 16, 16, 0xFFFFFFFF);

        // (4,1) RACK_TERMINAL / KVM retracted 1U front bezel (steel handle + latch + LED socket)
        fillCell(atlas, 4, 1, 0, 0, 16, 16, ANTHRACITE);
        fillCell(atlas, 4, 1, 0, 0, 16, 1, STEEL_LIGHT);
        fillCell(atlas, 4, 1, 0, 1, 16, 1, STEEL);
        fillCell(atlas, 4, 1, 0, 14, 16, 1, SLATE);
        fillCell(atlas, 4, 1, 0, 15, 16, 1, VOID_DARK);
        fillCell(atlas, 4, 1, 4, 6, 8, 3, STEEL_LIGHT); // center pull handle
        fillCell(atlas, 4, 1, 5, 7, 6, 1, VOID_DARK);
        fillCell(atlas, 4, 1, 1, 5, 1, 5, SLATE); // left release latch
        atlas.setRGB(64 + 1, 7, CERAMIC);
        fillCell(atlas, 4, 1, 13, 6, 2, 3, VOID_DARK); // status LED cavity

        // (5,1) RACK_TERMINAL / KVM keyboard deck (anthracite body + key grid + trackpad)
        fillCell(atlas, 5, 1, 0, 0, 16, 16, ANTHRACITE);
        fillCell(atlas, 5, 1, 0, 0, 16, 1, STEEL_LIGHT);
        fillCell(atlas, 5, 1, 0, 15, 16, 1, VOID_DARK);
        fillCell(atlas, 5, 1, 0, 0, 1, 16, STEEL);
        fillCell(atlas, 5, 1, 15, 0, 1, 16, STEEL);
        for (int ky = 2; ky <= 6; ky += 2) {
            for (int kx = 2; kx <= 12; kx += 2) {
                fillCell(atlas, 5, 1, kx, ky, 1, 1, STEEL_LIGHT);
            }
        }
        // Spacebar row
        fillCell(atlas, 5, 1, 2, 8, 2, 1, STEEL);
        fillCell(atlas, 5, 1, 5, 8, 6, 1, STEEL_LIGHT);
        fillCell(atlas, 5, 1, 12, 8, 2, 1, STEEL);
        // Trackpad with crisp cyan bottom line
        fillCell(atlas, 5, 1, 6, 10, 4, 3, SLATE);
        fillCell(atlas, 5, 1, 6, 13, 4, 1, COOLANT_DIM);

        return atlas;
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
        // Brushed steel coupling cuff (#3B4454/#556175) with dark recessed ring & micro rivets
        for (int y = 0; y < 16; y++) {
            int rowColor = switch (y & 3) {
                case 0 -> STEEL_LIGHT;
                case 1 -> 0xFF424C5E;
                default -> STEEL;
            };
            fillRect(img, 0, y, 16, 1, rowColor);
        }
        // Outer chamfer bevels
        fillRect(img, 0, 0, 16, 1, 0xFF6B778C);
        fillRect(img, 0, 15, 16, 1, ANTHRACITE);
        fillRect(img, 0, 0, 1, 16, STEEL_LIGHT);
        fillRect(img, 15, 0, 1, 16, ANTHRACITE);
        // Dark recessed center coupling ring
        fillRect(img, 1, 6, 14, 1, ANTHRACITE);
        fillRect(img, 1, 7, 14, 2, PANEL_DARK);
        fillRect(img, 1, 9, 14, 1, ANTHRACITE);
        // Micro rivets with shadow dots
        int[][] rivets = {{2, 2}, {13, 2}, {2, 12}, {13, 12}};
        for (int[] r : rivets) {
            img.setRGB(r[0], r[1], CERAMIC);
            img.setRGB(r[0], r[1] + 1, VOID_DARK);
        }
        img.setRGB(2, 7, STEEL_LIGHT);
        img.setRGB(13, 7, STEEL_LIGHT);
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
        BufferedImage img = blank();
        int tierColor = detectTierColor(name);

        if (name.endsWith("_bucket")) {
            int fluidColor = name.contains("monosilicon") ? MONOSILICON : (name.contains("photonic") ? PHOTONIC : COOLANT);
            fillRect(img, 4, 4, 8, 9, CERAMIC);
            fillRect(img, 5, 5, 6, 7, STEEL);
            fillRect(img, 5, 4, 6, 4, fluidColor);
            fillRect(img, 6, 13, 4, 1, ANTHRACITE);
            return img;
        }
        if (name.startsWith("chassis_") || name.startsWith("server_")) {
            drawBevelBox(img, ANTHRACITE, STEEL, name.contains("sxm") ? PHOTONIC : (name.contains("blade") ? GOLD : COOLANT));
            fillRect(img, 3, 5, 10, 2, ANTHRACITE);
            fillRect(img, 3, 9, 10, 2, ANTHRACITE);
            fillRect(img, 4, 5, 2, 1, 0xFF22C55E);
            return img;
        }
        if (name.startsWith("board_") || name.startsWith("blade_node_")) {
            int pcb = name.contains("_m") || name.contains("sxm5") ? PCB_DARK : PCB_GREEN;
            fillRect(img, 1, 2, 14, 12, pcb);
            fillRect(img, 2, 3, 12, 10, pcb);
            fillRect(img, 3, 4, 4, 4, ANTHRACITE);
            fillRect(img, 9, 4, 4, 4, STEEL_LIGHT);
            fillRect(img, 3, 12, 10, 1, GOLD);
            fillRect(img, 2, 2, 12, 1, COPPER);
            return img;
        }
        if (name.startsWith("cpu_")) {
            fillRect(img, 2, 2, 12, 12, name.contains("mbc") ? PCB_DARK : PCB_GREEN);
            fillRect(img, 4, 4, 8, 8, CERAMIC);
            fillRect(img, 5, 5, 6, 6, name.contains("mbc") ? PHOTONIC : COOLANT);
            fillRect(img, 3, 13, 10, 1, GOLD);
            return img;
        }
        if (name.startsWith("ram_")) {
            fillRect(img, 1, 5, 14, 6, PCB_GREEN);
            for (int x = 2; x <= 12; x += 3) {
                fillRect(img, x, 6, 2, 3, ANTHRACITE);
            }
            fillRect(img, 2, 10, 12, 1, GOLD);
            fillRect(img, 2, 5, 12, 1, tierColor);
            return img;
        }
        if (name.startsWith("gpu_")) {
            int accent = name.contains("mbc") ? 0xFFEF4444 : (name.contains("sxm") ? GOLD : 0xFF22C55E);
            fillRect(img, 1, 4, 14, 8, ANTHRACITE);
            fillRect(img, 2, 5, 12, 6, STEEL);
            fillRect(img, 3, 6, 4, 4, ANTHRACITE);
            fillRect(img, 9, 6, 4, 4, ANTHRACITE);
            fillRect(img, 2, 11, 12, 1, GOLD);
            fillRect(img, 2, 4, 12, 1, accent);
            return img;
        }
        if (name.startsWith("card_")) {
            fillRect(img, 2, 4, 12, 8, PCB_DARK);
            fillRect(img, 4, 6, 8, 4, STEEL_LIGHT);
            fillRect(img, 3, 11, 10, 1, GOLD);
            fillRect(img, 2, 4, 12, 1, COPPER);
            return img;
        }
        if (name.startsWith("item_drive_") || name.startsWith("fluid_drive_")) {
            int accent = name.startsWith("fluid_") ? COOLANT : GOLD;
            fillRect(img, 3, 2, 10, 12, STEEL);
            fillRect(img, 4, 3, 8, 10, ANTHRACITE);
            fillRect(img, 4, 4, 8, 2, tierColor);
            fillRect(img, 5, 9, 6, 2, accent);
            return img;
        }
        if (name.equals("rack_terminal")) {
            // 1U slide-out KVM console icon (dark tray + steel pull handle + cyan status LED + mini keyboard dots)
            fillRect(img, 1, 5, 14, 6, ANTHRACITE);
            fillRect(img, 1, 5, 14, 1, STEEL_LIGHT);
            fillRect(img, 2, 6, 12, 4, 0xFF1E242E);
            fillRect(img, 5, 7, 6, 2, STEEL);
            fillRect(img, 6, 7, 4, 1, 0xFF0C0E12);
            fillRect(img, 12, 7, 1, 2, COOLANT);
            // subtle flip-up display hint line above tray
            fillRect(img, 3, 3, 10, 2, STEEL);
            fillRect(img, 4, 4, 8, 1, COOLANT);
            return img;
        }
        if (name.startsWith("switch_") || name.equals("router_module") || name.equals("cooling_module_2u") || name.startsWith("power_module_")) {
            int accent = name.startsWith("cooling") ? COOLANT : (name.startsWith("power") ? 0xFFF59E0B : tierColor);
            fillRect(img, 1, 4, 14, 8, ANTHRACITE);
            fillRect(img, 2, 5, 12, 6, STEEL);
            fillRect(img, 2, 5, 12, 1, accent);
            for (int x = 3; x <= 11; x += 2) {
                fillRect(img, x, 8, 1, 2, ANTHRACITE);
            }
            return img;
        }
        if (name.equals("network_tablet") || name.startsWith("ap_transceiver_") || name.startsWith("extractor_core_")) {
            fillRect(img, 3, 2, 10, 12, ANTHRACITE);
            fillRect(img, 4, 3, 8, 10, STEEL);
            fillRect(img, 5, 4, 6, 6, name.startsWith("ap_") ? PHOTONIC : COOLANT);
            fillRect(img, 4, 11, 8, 1, tierColor);
            return img;
        }
        // Industrial intermediates
        int mainColor = switch (name) {
            case "raw_silicate" -> MONOSILICON;
            case "monosilicon_boule" -> 0xFF94A3B8;
            case "silicon_wafer" -> 0xFF60A5FA;
            case "ceramic_substrate" -> CERAMIC;
            case "graphite_heatspreader" -> STEEL;
            case "thermal_compound" -> COOLANT;
            case "copper_trace" -> COPPER;
            case "gold_trace" -> GOLD;
            case "piezo_oscillator" -> 0xFFEAB308;
            case "optic_bus" -> PHOTONIC;
            case "interposer_3d" -> 0xFF38BDF8;
            case "die_mask_logic", "logic_die" -> 0xFFEF4444;
            case "die_mask_memory", "memory_die" -> 0xFF3B82F6;
            case "die_mask_compute", "compute_die" -> PHOTONIC;
            case "die_mask_optic", "optic_die" -> COOLANT;
            default -> tierColor;
        };
        if (name.startsWith("die_mask_")) {
            fillRect(img, 2, 2, 12, 12, STEEL);
            fillRect(img, 4, 4, 8, 8, ANTHRACITE);
            fillRect(img, 6, 6, 4, 4, mainColor);
        } else {
            fillRect(img, 3, 3, 10, 10, ANTHRACITE);
            fillRect(img, 4, 4, 8, 8, mainColor);
            fillRect(img, 5, 5, 6, 2, 0x66FFFFFF);
        }
        return img;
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
}
