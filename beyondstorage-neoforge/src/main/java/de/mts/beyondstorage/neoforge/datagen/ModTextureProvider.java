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
            } else if ("machine_gate".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/machine_gate.png"), drawMachineGateSide()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/machine_gate_offline.png"), drawMachineGateFace(0xFF1A1E26)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/machine_gate_active.png"), drawMachineGateFace(0xFF10B981)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/machine_gate_paused.png"), drawMachineGateFace(0xFFF59E0B)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/machine_gate_no_port.png"), drawMachineGateFace(0xFFEF4444)));
            } else if ("access_point".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/access_point.png"), drawAccessPoint()));
            } else if ("condensate_extractor".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/condensate_extractor.png"), drawCondensateExtractorFront()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/condensate_extractor_side.png"), drawCondensateExtractorSide()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/condensate_extractor_top.png"), drawCondensateExtractorTop()));
            } else if ("terminal".equals(path)) {
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/terminal_front_online.png"), drawTerminalFront(true)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/terminal_front_offline.png"), drawTerminalFront(false)));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/terminal_side.png"), drawTerminalSide()));
                tasks.add(savePng(cachedOutput, texturesRoot.resolve("block/terminal_back.png"), drawTerminalBack()));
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

    private static BufferedImage drawRackRailFront() {
        BufferedImage img = blank();
        // Transparent interior except the 1 px vertical steel rails on x=0 and x=15.
        fillRect(img, 0, 0, 1, 16, STEEL);
        fillRect(img, 15, 0, 1, 16, STEEL);
        for (int y = 0; y < 16; y += 2) {
            fillRect(img, 0, y, 1, 1, 0xFF0F1115);
            fillRect(img, 15, y, 1, 1, 0xFF0F1115);
        }
        return img;
    }

    private static BufferedImage drawRackSide() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, ANTHRACITE);
        fillRect(img, 0, 0, 16, 1, 0xFF232934);
        fillRect(img, 0, 15, 16, 1, 0xFF232934);
        fillRect(img, 0, 0, 1, 16, STEEL);
        fillRect(img, 15, 0, 1, 16, 0xFF232934);
        fillRect(img, 2, 2, 12, 12, 0xFF232934);
        fillRect(img, 3, 3, 10, 10, ANTHRACITE);
        for (int y = 4; y <= 10; y += 3) {
            fillRect(img, 4, y, 8, 1, 0xFF151920);
        }
        return img;
    }

    private static BufferedImage drawRackInnerRail() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, 0xFF232934);
        fillRect(img, 0, 0, 1, 16, STEEL);
        for (int y = 0; y < 16; y += 2) {
            fillRect(img, 1, y, 14, 1, 0xFF1A1E26);
        }
        return img;
    }

    private static BufferedImage drawRackBackMesh() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, 0xFF0C0E12);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                if ((x + y) % 2 == 0) {
                    img.setRGB(x, y, 0xFF1A1E26);
                }
            }
        }
        fillRect(img, 0, 0, 1, 16, 0xFF232934);
        fillRect(img, 15, 0, 1, 16, 0xFF232934);
        return img;
    }

    private static BufferedImage drawRackBackExterior() {
        BufferedImage img = blank();
        drawBevelBox(img, 0xFF0F1115, ANTHRACITE, STEEL);
        for (int y = 3; y <= 11; y += 2) {
            fillRect(img, 3, y, 10, 1, 0xFF0C0E12);
        }
        fillRect(img, 1, 0, 1, 16, STEEL);
        fillRect(img, 14, 0, 1, 16, STEEL);
        return img;
    }

    private static BufferedImage drawRackTop() {
        BufferedImage img = blank();
        drawBevelBox(img, ANTHRACITE, 0xFF232934, STEEL);
        fillRect(img, 3, 3, 10, 10, ANTHRACITE);
        for (int y = 4; y <= 10; y += 2) {
            fillRect(img, 4, y, 8, 1, 0xFF0C0E12);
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
        fillCell(atlas, 0, 0, 0, 0, 16, 16, 0xFF232934);
        fillCell(atlas, 0, 0, 0, 0, 16, 1, STEEL);
        fillCell(atlas, 0, 0, 0, 15, 16, 1, ANTHRACITE);
        fillCell(atlas, 0, 0, 2, 2, 12, 12, 0xFF1A1E26);
        for (int y = 4; y <= 10; y += 3) {
            fillCell(atlas, 0, 0, 3, y, 10, 1, 0xFF13171E);
        }

        // (1,0) SERVER / STORAGE: left handle bar, horizontal drive caddy rows, right LED slot
        fillCell(atlas, 1, 0, 0, 0, 16, 16, ANTHRACITE);
        fillCell(atlas, 1, 0, 0, 0, 1, 16, STEEL_LIGHT);
        fillCell(atlas, 1, 0, 15, 0, 1, 16, STEEL);
        fillCell(atlas, 1, 0, 1, 1, 1, 14, STEEL); // left handle bar
        for (int y = 2; y <= 13; y += 3) {
            fillCell(atlas, 1, 0, 3, y, 4, 2, 0xFF2A3240);
            fillCell(atlas, 1, 0, 8, y, 4, 2, 0xFF2A3240);
            fillCell(atlas, 1, 0, 3, y, 1, 1, 0xFF556075);
            fillCell(atlas, 1, 0, 8, y, 1, 1, 0xFF556075);
        }
        fillCell(atlas, 1, 0, 13, 2, 1, 2, 0xFF0C0E12); // LED socket

        // (2,0) SERVER / COMPUTE: perforated louvers + vertical load indicator track
        fillCell(atlas, 2, 0, 0, 0, 16, 16, ANTHRACITE);
        fillCell(atlas, 2, 0, 0, 0, 16, 1, STEEL);
        fillCell(atlas, 2, 0, 0, 15, 16, 1, 0xFF0F1115);
        for (int y = 2; y <= 13; y += 2) {
            for (int x = 1; x <= 10; x += 2) {
                fillCell(atlas, 2, 0, x, y, 1, 1, 0xFF0C0E12);
            }
        }
        fillCell(atlas, 2, 0, 11, 2, 2, 12, 0xFF141820); // vertical load track
        fillCell(atlas, 2, 0, 13, 2, 2, 2, 0xFF0C0E12);

        // (3,0) SERVER / GPU: dual air intakes + cyan accent channel
        fillCell(atlas, 3, 0, 0, 0, 16, 16, 0xFF151920);
        fillCell(atlas, 3, 0, 0, 0, 16, 1, STEEL);
        fillCell(atlas, 3, 0, 0, 15, 16, 1, 0xFF0C0E12);
        fillCell(atlas, 3, 0, 1, 2, 6, 12, 0xFF0C0E12);
        fillCell(atlas, 3, 0, 8, 2, 5, 12, 0xFF0C0E12);
        for (int y = 3; y <= 12; y += 2) {
            fillCell(atlas, 3, 0, 2, y, 4, 1, 0xFF2B3444);
            fillCell(atlas, 3, 0, 9, y, 3, 1, 0xFF2B3444);
        }
        fillCell(atlas, 3, 0, 1, 7, 14, 1, 0xFF0E7490); // subtle cyan groove under emissive strip

        // (4,0) SERVER / SXM: copper manifold left + dark fin block + GPU LED bank
        fillCell(atlas, 4, 0, 0, 0, 16, 16, ANTHRACITE);
        fillCell(atlas, 4, 0, 0, 0, 16, 1, STEEL);
        fillCell(atlas, 4, 0, 0, 1, 3, 14, COPPER);
        fillCell(atlas, 4, 0, 1, 2, 1, 12, 0xFF9A5B32);
        fillCell(atlas, 4, 0, 4, 2, 9, 12, 0xFF0C0E12);
        for (int x = 5; x <= 11; x += 2) {
            fillCell(atlas, 4, 0, x, 2, 1, 12, 0xFF2A3240);
        }
        fillCell(atlas, 4, 0, 14, 2, 1, 10, 0xFF0C0E12);

        // (5,0) SERVER / BLADE: 4 vertical 3px blades with 1px divider seams
        fillCell(atlas, 5, 0, 0, 0, 16, 16, 0xFF0C0E12);
        int[] bladeXs = {0, 4, 8, 12};
        for (int bx : bladeXs) {
            fillCell(atlas, 5, 0, bx, 0, 3, 16, STEEL);
            fillCell(atlas, 5, 0, bx, 1, 3, 1, 0xFF556075);
            fillCell(atlas, 5, 0, bx + 1, 4, 1, 9, ANTHRACITE);
            fillCell(atlas, 5, 0, bx + 1, 2, 1, 1, 0xFF0C0E12); // top LED slot
        }

        // (6,0) SWITCH (SW-A): dense port grid + left tier pixel slot + right LED socket
        fillCell(atlas, 6, 0, 0, 0, 16, 16, STEEL);
        fillCell(atlas, 6, 0, 0, 0, 16, 1, STEEL_LIGHT);
        fillCell(atlas, 6, 0, 0, 15, 16, 1, ANTHRACITE);
        fillCell(atlas, 6, 0, 0, 1, 1, 14, 0xFF1A1E26); // tier pixel column
        for (int x = 2; x <= 12; x += 2) {
            fillCell(atlas, 6, 0, x, 3, 1, 4, 0xFF0C0E12);
            fillCell(atlas, 6, 0, x, 9, 1, 4, 0xFF0C0E12);
        }

        // (7,0) SWITCH (SW-B): 3 wide optical transceiver cages with cyan core
        fillCell(atlas, 7, 0, 0, 0, 16, 16, 0xFF232934);
        fillCell(atlas, 7, 0, 0, 0, 16, 1, STEEL_LIGHT);
        fillCell(atlas, 7, 0, 0, 15, 16, 1, ANTHRACITE);
        fillCell(atlas, 7, 0, 0, 1, 1, 14, 0xFF1A1E26); // tier pixel column
        int[] cageXs = {2, 6, 10};
        for (int cx : cageXs) {
            fillCell(atlas, 7, 0, cx, 3, 3, 10, 0xFF0C0E12);
            fillCell(atlas, 7, 0, cx + 1, 6, 1, 4, COOLANT);
        }

        // (0,1) ROUTER: WAN port left (amber), brushed steel center, LAN port right (cyan)
        fillCell(atlas, 0, 1, 0, 0, 16, 16, STEEL);
        fillCell(atlas, 0, 1, 0, 0, 16, 1, STEEL_LIGHT);
        fillCell(atlas, 0, 1, 0, 15, 16, 1, ANTHRACITE);
        fillCell(atlas, 0, 1, 1, 3, 3, 10, 0xFF0C0E12); // WAN socket
        fillCell(atlas, 0, 1, 2, 6, 1, 4, 0xFFF59E0B);
        fillCell(atlas, 0, 1, 5, 2, 6, 12, 0xFF475266); // brushed center plate
        fillCell(atlas, 0, 1, 12, 3, 3, 10, 0xFF0C0E12); // LAN socket
        fillCell(atlas, 0, 1, 13, 6, 1, 4, COOLANT);

        // (1,1) COOLING (2U): 3 side-by-side fan openings + RPM LED slot
        fillCell(atlas, 1, 1, 0, 0, 16, 16, ANTHRACITE);
        fillCell(atlas, 1, 1, 0, 0, 16, 1, STEEL);
        fillCell(atlas, 1, 1, 0, 15, 16, 1, STEEL);
        int[] fanXs = {1, 6, 11};
        for (int fx : fanXs) {
            fillCell(atlas, 1, 1, fx, 3, 4, 10, 0xFF0C0E12);
            fillCell(atlas, 1, 1, fx + 1, 4, 2, 8, 0xFF232934);
            fillCell(atlas, 1, 1, fx, 7, 4, 2, 0xFF232934);
            fillCell(atlas, 1, 1, fx + 1, 7, 2, 2, STEEL);
        }

        // (2,1) POWER / UPS: matte battery cassette + right vertical charge bar housing
        fillCell(atlas, 2, 1, 0, 0, 16, 16, 0xFF1A1E26);
        fillCell(atlas, 2, 1, 0, 0, 16, 1, STEEL);
        fillCell(atlas, 2, 1, 0, 15, 16, 1, 0xFF0F1115);
        fillCell(atlas, 2, 1, 1, 2, 10, 12, 0xFF232934);
        fillCell(atlas, 2, 1, 2, 3, 8, 10, 0xFF151920);
        for (int y = 4; y <= 11; y += 3) {
            fillCell(atlas, 2, 1, 3, y, 6, 1, STEEL);
        }
        fillCell(atlas, 2, 1, 12, 2, 3, 12, 0xFF0C0E12); // vertical charge bar cavity

        // (3,1) Pure white swatch for tinted full-bright emissive LEDs, bars, strips & tier pixels
        fillCell(atlas, 3, 1, 0, 0, 16, 16, 0xFFFFFFFF);

        // (4,1) RACK_TERMINAL / KVM retracted 1U front bezel (steel handle + hinge seam + LED socket)
        fillCell(atlas, 4, 1, 0, 0, 16, 16, ANTHRACITE);
        fillCell(atlas, 4, 1, 0, 0, 16, 2, STEEL);
        fillCell(atlas, 4, 1, 0, 14, 16, 2, 0xFF0F1115);
        fillCell(atlas, 4, 1, 4, 6, 8, 3, STEEL_LIGHT); // center pull handle
        fillCell(atlas, 4, 1, 5, 7, 6, 1, 0xFF0C0E12);
        fillCell(atlas, 4, 1, 1, 5, 1, 5, 0xFF232934); // left latch
        fillCell(atlas, 4, 1, 13, 6, 2, 3, 0xFF0C0E12); // status LED cavity

        // (5,1) RACK_TERMINAL / KVM keyboard deck (anthracite body + key grid + trackpad)
        fillCell(atlas, 5, 1, 0, 0, 16, 16, 0xFF1A1E26);
        fillCell(atlas, 5, 1, 0, 0, 16, 1, STEEL);
        fillCell(atlas, 5, 1, 0, 15, 16, 1, STEEL);
        fillCell(atlas, 5, 1, 0, 0, 1, 16, STEEL);
        fillCell(atlas, 5, 1, 15, 0, 1, 16, STEEL);
        for (int ky = 2; ky <= 8; ky += 2) {
            for (int kx = 2; kx <= 12; kx += 2) {
                fillCell(atlas, 5, 1, kx, ky, 1, 1, 0xFF3B4454);
            }
        }
        fillCell(atlas, 5, 1, 6, 10, 4, 3, 0xFF232934); // trackpad
        fillCell(atlas, 5, 1, 6, 13, 4, 1, 0xFF0E7490); // subtle cyan touchpad accent

        return atlas;
    }

    private static BufferedImage drawTerminalFront(boolean online) {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, STEEL);
        fillRect(img, 1, 1, 14, 14, ANTHRACITE);
        fillRect(img, 2, 2, 12, 10, 0xFF0F1115);
        if (online) {
            fillRect(img, 3, 3, 10, 1, COOLANT);
            fillRect(img, 3, 5, 6, 1, 0xFF10B981);
            fillRect(img, 3, 7, 8, 1, 0xFF0E7490);
            fillRect(img, 3, 9, 4, 1, COOLANT);
            fillRect(img, 12, 13, 2, 1, 0xFF10B981);
        } else {
            fillRect(img, 3, 3, 10, 1, 0xFF232934);
            fillRect(img, 12, 13, 2, 1, 0xFFEF4444);
        }
        fillRect(img, 2, 13, 4, 1, STEEL_LIGHT);
        return img;
    }

    private static BufferedImage drawTerminalSide() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, ANTHRACITE);
        fillRect(img, 0, 0, 16, 1, STEEL);
        fillRect(img, 0, 15, 16, 1, STEEL);
        fillRect(img, 6, 6, 4, 4, STEEL);
        return img;
    }

    private static BufferedImage drawTerminalBack() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, 0xFF151920);
        fillRect(img, 1, 1, 14, 14, ANTHRACITE);
        fillRect(img, 5, 5, 6, 6, STEEL);
        fillRect(img, 6, 6, 4, 4, 0xFF0C0E12);
        fillRect(img, 7, 7, 2, 2, COOLANT);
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
        fillRect(img, 0, 0, 16, 16, ANTHRACITE);
        fillRect(img, 1, 1, 14, 14, STEEL);
        fillRect(img, 3, 3, 10, 10, 0xFF232934);
        fillRect(img, 5, 5, 6, 6, 0xFF151920);
        return img;
    }

    private static BufferedImage drawMachineGateFace(int ledColor) {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, ANTHRACITE);
        fillRect(img, 2, 2, 12, 12, STEEL);
        fillRect(img, 3, 3, 10, 10, 0xFF232934);
        fillRect(img, 5, 5, 6, 6, ANTHRACITE);
        // Centered 2x2 status LED
        fillRect(img, 7, 7, 2, 2, ledColor);
        return img;
    }

    private static BufferedImage drawAccessPoint() {
        BufferedImage img = blank();
        fillRect(img, 0, 0, 16, 16, ANTHRACITE);
        fillRect(img, 1, 1, 14, 14, 0xFF232934);
        fillRect(img, 2, 2, 12, 12, CERAMIC);
        fillRect(img, 3, 3, 10, 10, ANTHRACITE);
        // Cyan antenna ring
        fillRect(img, 5, 5, 6, 1, 0xFF22D3EE);
        fillRect(img, 5, 10, 6, 1, 0xFF22D3EE);
        fillRect(img, 5, 5, 1, 6, 0xFF22D3EE);
        fillRect(img, 10, 5, 1, 6, 0xFF22D3EE);
        fillRect(img, 7, 7, 2, 2, 0xFF22D3EE);
        return img;
    }

    private static BufferedImage drawCondensateExtractorFront() {
        BufferedImage img = blank();
        drawBevelBox(img, ANTHRACITE, 0xFF151920, COOLANT);
        // 4 vertical core bays
        for (int i = 0; i < 4; i++) {
            int bx = 3 + i * 3;
            fillRect(img, bx, 3, 2, 7, STEEL);
            fillRect(img, bx, 4, 2, 2, COOLANT);
        }
        return img;
    }

    private static BufferedImage drawCondensateExtractorSide() {
        BufferedImage img = blank();
        drawBevelBox(img, ANTHRACITE, 0xFF232934, STEEL);
        fillRect(img, 3, 5, 10, 1, 0xFF151920);
        fillRect(img, 3, 8, 10, 1, 0xFF151920);
        return img;
    }

    private static BufferedImage drawCondensateExtractorTop() {
        BufferedImage img = blank();
        drawBevelBox(img, ANTHRACITE, 0xFF232934, STEEL_LIGHT);
        fillRect(img, 4, 4, 8, 8, 0xFF151920);
        fillRect(img, 6, 6, 4, 4, COOLANT);
        return img;
    }
}
