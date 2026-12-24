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
    private static final int ANTHRACITE = 0xFF1A1E26;
    private static final int STEEL = 0xFF3B4454;
    private static final int STEEL_LIGHT = 0xFF556075;
    private static final int CERAMIC = 0xFF9AA3B0;
    private static final int COPPER = 0xFFC87D4B;
    private static final int GOLD = 0xFFD4A745;
    private static final int PCB_GREEN = 0xFF1E4D3B;
    private static final int PCB_DARK = 0xFF162C38;
    private static final int MONOSILICON = 0xFFCBD5E1;
    private static final int PHOTONIC = 0xFFA855F7;
    private static final int COOLANT = 0xFF06B6D4;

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
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/server_rack_side.png"), drawRackSide()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/server_rack_top.png"), drawRackTop()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/server_rack_front_single.png"), drawRackFront(true, true)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/server_rack_front_bottom.png"), drawRackFront(false, true)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/server_rack_front_middle.png"), drawRackFront(false, false)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/server_rack_front_top.png"), drawRackFront(true, false)));
            } else if ("cooling_tower".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/cooling_tower_side.png"), drawCoolingTowerSide()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/cooling_tower_top.png"), drawCoolingTowerTop()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/cooling_tower_front_off.png"), drawCoolingTowerFront(0)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/cooling_tower_front_air.png"), drawCoolingTowerFront(1)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/cooling_tower_front_fluid.png"), drawCoolingTowerFront(2)));
            } else if ("network_cable".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/network_cable.png"), drawNetworkCable()));
            } else if ("silicon_stalactite".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/silicon_stalactite_age0.png"), drawStalactite(0)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/silicon_stalactite_age1.png"), drawStalactite(1)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/silicon_stalactite_age2.png"), drawStalactite(2)));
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
        return "Beyond Storage Industrial Placeholder Textures";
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
        fillRect(img, 1, 1, 14, 14, STEEL_LIGHT);
        fillRect(img, 2, 2, 12, 12, inner);
        fillRect(img, 0, 0, 16, 1, outer);
        fillRect(img, 0, 15, 16, 1, outer);
        fillRect(img, 2, 12, 12, 1, accent);
    }

    private static BufferedImage drawRackSide() {
        BufferedImage img = blank();
        drawBevelBox(img, ANTHRACITE, STEEL, ANTHRACITE);
        for (int y = 3; y <= 11; y += 2) {
            fillRect(img, 3, y, 10, 1, ANTHRACITE);
        }
        return img;
    }

    private static BufferedImage drawRackTop() {
        BufferedImage img = blank();
        drawBevelBox(img, ANTHRACITE, STEEL, COOLANT);
        fillRect(img, 4, 4, 8, 8, ANTHRACITE);
        fillRect(img, 5, 5, 6, 6, STEEL);
        return img;
    }

    private static BufferedImage drawRackFront(boolean topEdge, boolean bottomEdge) {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, STEEL);
        fillRect(img, 1, 0, 14, 16, ANTHRACITE);
        if (topEdge) {
            fillRect(img, 0, 0, 16, 1, STEEL_LIGHT);
        }
        if (bottomEdge) {
            fillRect(img, 0, 15, 16, 1, ANTHRACITE);
        }
        for (int y = 2; y <= 13; y += 3) {
            fillRect(img, 2, y, 12, 2, STEEL);
            fillRect(img, 3, y, 1, 1, COOLANT);
            fillRect(img, 5, y, 1, 1, 0xFF22C55E);
        }
        return img;
    }

    private static BufferedImage drawCoolingTowerSide() {
        BufferedImage img = blank();
        drawBevelBox(img, ANTHRACITE, STEEL, STEEL_LIGHT);
        for (int y = 3; y <= 11; y += 2) {
            fillRect(img, 3, y, 10, 1, ANTHRACITE);
        }
        return img;
    }

    private static BufferedImage drawCoolingTowerTop() {
        BufferedImage img = blank();
        drawBevelBox(img, ANTHRACITE, STEEL, COOLANT);
        fillRect(img, 3, 3, 10, 10, ANTHRACITE);
        fillRect(img, 4, 4, 8, 8, STEEL);
        fillRect(img, 6, 6, 4, 4, ANTHRACITE);
        return img;
    }

    private static BufferedImage drawCoolingTowerFront(int mode) {
        BufferedImage img = blank();
        int led = switch (mode) {
            case 2 -> COOLANT;
            case 1 -> 0xFF22C55E;
            default -> 0xFF64748B;
        };
        int grille = (mode == 2) ? 0xFF0E4A5A : (mode == 1 ? 0xFF263830 : ANTHRACITE);
        drawBevelBox(img, ANTHRACITE, STEEL, led);
        fillRect(img, 3, 3, 10, 8, grille);
        for (int y = 4; y <= 10; y += 2) {
            fillRect(img, 4, y, 8, 1, (mode == 2) ? COOLANT : STEEL_LIGHT);
        }
        fillRect(img, 12, 13, 2, 1, led);
        return img;
    }

    private static BufferedImage drawNetworkCable() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, ANTHRACITE);
        fillRect(img, 1, 1, 14, 14, STEEL);
        fillRect(img, 3, 3, 10, 10, STEEL_LIGHT);
        fillRect(img, 6, 0, 4, 16, ANTHRACITE);
        fillRect(img, 7, 0, 2, 16, COOLANT);
        fillRect(img, 0, 6, 16, 4, ANTHRACITE);
        fillRect(img, 0, 7, 16, 2, COPPER);
        fillRect(img, 6, 6, 4, 4, COOLANT);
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
            case "terminal" -> COOLANT;
            case "access_point" -> PHOTONIC;
            case "server_bench" -> COPPER;
            case "research_bay" -> PHOTONIC;
            case "wafer_press" -> GOLD;
            case "condensate_extractor" -> COOLANT;
            case "silica_matrix" -> MONOSILICON;
            case "condensate_basin" -> STEEL_LIGHT;
            default -> CERAMIC;
        };
        drawBevelBox(img, ANTHRACITE, STEEL, accent);
        fillRect(img, 4, 4, 8, 6, ANTHRACITE);
        fillRect(img, 5, 5, 6, 4, accent);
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
}
