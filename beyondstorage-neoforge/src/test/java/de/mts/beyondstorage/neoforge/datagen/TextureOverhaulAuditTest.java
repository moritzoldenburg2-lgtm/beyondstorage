package de.mts.beyondstorage.neoforge.datagen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.mts.beyondstorage.neoforge.catalog.MasterHardwareCatalog;
import de.mts.beyondstorage.neoforge.fabric.SwitchLinkCatalog;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Headless pixel-level QA audit for Phase 2.4C-2 16x16 2D texture overhaul
 * and Phase 2.4C-1 / Enterprise Switch Catalog 3D & atlas regression guards.
 * Reads generated PNGs directly from {@code src/generated/resources} without bootstrapping Minecraft.
 */
class TextureOverhaulAuditTest {
    private static final Path TEXTURES_ROOT = Path.of("src/generated/resources/assets/beyondstorage/textures");
    private static final Path BLOCK_DIR = TEXTURES_ROOT.resolve("block");
    private static final Path ITEM_DIR = TEXTURES_ROOT.resolve("item");
    private static final Path MODELS_ITEM_DIR = Path.of("src/generated/resources/assets/beyondstorage/models/item");

    /**
     * Exact 42 flat legacy PNGs belonging to Phase 2.4C-1 / 2.4D / 3.0B1-A / power addon 3D-modeled items (incl. all 10 bezels).
     * Combined with the 123 catalog 3D switch/router flat PNGs in {@link #ALL_3D_FLAT_EXCLUSIONS} = 165 total unreferenced PNGs.
     */
    private static final Set<String> LEGACY_3D_FLAT_EXCLUSIONS = Set.of(
            "chassis_1u.png", "chassis_2u.png", "chassis_2u_sxm.png",
            "chassis_3u.png", "chassis_3u_sxm.png", "chassis_4u.png",
            "chassis_4u_blade.png", "chassis_4u_sxm.png", "chassis_4u_storage_cluster.png",
            "server_1u.png", "server_2u.png", "server_3u.png", "server_4u.png",
            "switch_a_t1.png", "switch_a_t2.png", "switch_a_t3.png",
            "switch_a_t4.png", "switch_a_t5.png", "switch_a_t6.png",
            "switch_b_t1.png", "switch_b_t2.png", "switch_b_t3.png",
            "switch_b_t4.png", "switch_b_t5.png", "switch_b_t6.png",
            "router_module.png", "cooling_module_2u.png",
            "power_module_2u.png", "power_module_4u.png", "power_module_8u.png",
            "power_module_16u.png", "power_module_creative_8u.png",
            "bezel_proline.png", "bezel_poweredge.png", "bezel_thinksys.png",
            "bezel_unifi_alu.png", "bezel_obsidian_mesh.png",
            "bezel_supermicro.png", "bezel_cisco_ucs.png", "bezel_fujitsu_primergy.png",
            "bezel_ibm_power.png", "bezel_apple_xserve.png"
    );

    private static final Set<String> ALL_3D_FLAT_EXCLUSIONS = buildAll3dFlatExclusions();

    private static Set<String> buildAll3dFlatExclusions() {
        Set<String> all = new HashSet<>(LEGACY_3D_FLAT_EXCLUSIONS);
        for (SwitchLinkCatalog.SwitchLinkSpec spec : MasterHardwareCatalog.allSwitchLinkSpecs()) {
            all.add(spec.itemPath() + ".png");
        }
        return Collections.unmodifiableSet(all);
    }

    private static final String[] ORE_MASK = {
            "................",
            "..HM......HM....",
            "..MSM....HMS....",
            "..DSD....DSD....",
            "...D......D.....",
            "............HM..",
            "....HM.....HSM..",
            "....MSM....SDD..",
            "....DSD....D....",
            ".....D..........",
            ".HM......HM.....",
            ".HSM.....MSM....",
            ".DSD....HSSD....",
            "..D.....DDD.....",
            "................",
            "................"
    };

    private static final Map<Character, Integer> SILICATE_ORE_PALETTE = Map.of(
            'H', 0xFFE8EEF5,
            'M', 0xFF9BB1C9,
            'S', 0xFF667B94,
            'D', 0xFF4A4E54
    );

    private static final Map<Character, Integer> DEEPSLATE_SILICATE_ORE_PALETTE = Map.of(
            'H', 0xFFDCE6F2,
            'M', 0xFF8DA4BE,
            'S', 0xFF586E87,
            'D', 0xFF26282D
    );

    private static final List<String> EXPECTED_3D_ITEM_TEXTURES = List.of(
            "switch/switch_a_t1.png",
            "switch/switch_a_t2.png",
            "switch/switch_a_t3.png",
            "switch/switch_a_t4.png",
            "switch/switch_a_t5.png",
            "switch/switch_a_t6.png",
            "switch/switch_b_t1.png",
            "switch/switch_b_t2.png",
            "switch/switch_b_t3.png",
            "switch/switch_b_t4.png",
            "switch/switch_b_t5.png",
            "switch/switch_b_t6.png",
            "switch/router_module.png",
            "module/cooling_module_2u.png",
            "module/power_module_2u.png",
            "module/power_module_4u.png",
            "module/power_module_8u.png",
            "module/power_module_16u.png",
            "module/power_module_creative_8u.png",
            "chassis/chassis_outer.png",
            "chassis/chassis_inner.png",
            "chassis/chassis_rail.png",
            "chassis/chassis_copper.png",
            "server/server_front_bare.png",
            "server/server_front_proline.png",
            "server/server_front_poweredge.png",
            "server/server_front_thinksys.png",
            "server/server_front_unifi_alu.png",
            "server/server_front_obsidian_mesh.png",
            "server/server_front_supermicro.png",
            "server/server_front_cisco_ucs.png",
            "server/server_front_fujitsu_primergy.png",
            "server/server_front_ibm_power.png",
            "server/server_front_apple_xserve.png"
    );

    @Test
    void silicateOresHaveExactClusterMaskOpacityAndRichHostTexture() throws IOException {
        assertOreMatchesSpec("silicate_ore.png", SILICATE_ORE_PALETTE);
        assertOreMatchesSpec("deepslate_silicate_ore.png", DEEPSLATE_SILICATE_ORE_PALETTE);

        // No emissive layers or animated .mcmeta files.
        for (String name : List.of("silicate_ore", "deepslate_silicate_ore")) {
            assertFalse(Files.exists(BLOCK_DIR.resolve(name + "_emissive.png")),
                    "Ore must not have an emissive layer: " + name);
            assertFalse(Files.exists(BLOCK_DIR.resolve(name + ".png.mcmeta")),
                    "Ore must not have a .mcmeta animation: " + name);
        }

        // Outer borders must stay free of ore/shadow pixels for seamless tiling.
        for (int i = 0; i < 16; i++) {
            assertEquals('.', ORE_MASK[0].charAt(i), "Top edge must be clear");
            assertEquals('.', ORE_MASK[15].charAt(i), "Bottom edge must be clear");
            assertEquals('.', ORE_MASK[i].charAt(0), "Left edge must be clear");
            assertEquals('.', ORE_MASK[i].charAt(15), "Right edge must be clear");
        }

        // Verify deepslate host strata cover dark seams (#36..#3E), base slate (#4A..#53), and bright ledges (#5E..#68).
        BufferedImage deepslate = readPng(BLOCK_DIR.resolve("deepslate_silicate_ore.png"));
        boolean hasDarkSeam = false;
        boolean hasBaseSlate = false;
        boolean hasBrightLedge = false;
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                if (ORE_MASK[y].charAt(x) != '.') {
                    continue;
                }
                int r = (deepslate.getRGB(x, y) >>> 16) & 0xFF;
                if (r >= 0x36 && r <= 0x3E) {
                    hasDarkSeam = true;
                } else if (r >= 0x4A && r <= 0x53) {
                    hasBaseSlate = true;
                } else if (r >= 0x5E && r <= 0x68) {
                    hasBrightLedge = true;
                }
            }
        }
        assertTrue(hasDarkSeam, "Expected dark slate cleavage seams (#36363B..#3E3E43)");
        assertTrue(hasBaseSlate, "Expected base slate plates (#4A4A4F..#535358)");
        assertTrue(hasBrightLedge, "Expected bright slate ledge highlights (#5E5E64..#68686E)");
    }

    @Test
    void all2dItemTexturesHaveTransparentCornersAndSilhouette() throws IOException {
        List<Path> pngs = listDirectItemPngs();
        assertFalse(pngs.isEmpty(), "Expected 2D item PNGs in " + ITEM_DIR);

        List<String> failures = new ArrayList<>();
        for (Path png : pngs) {
            BufferedImage img = readPng(png);
            String name = png.getFileName().toString();
            if (img.getWidth() != 16 || img.getHeight() != 16) {
                failures.add(name + ": expected 16x16, got " + img.getWidth() + "x" + img.getHeight());
                continue;
            }
            for (int[] corner : new int[][]{{0, 0}, {15, 0}, {0, 15}, {15, 15}}) {
                int alpha = alpha(img.getRGB(corner[0], corner[1]));
                if (alpha != 0) {
                    failures.add(name + ": corner (" + corner[0] + "," + corner[1] + ") alpha=" + alpha + " (expected 0)");
                }
            }
            int transparentPixels = 0;
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    if (alpha(img.getRGB(x, y)) == 0) {
                        transparentPixels++;
                    }
                }
            }
            if (transparentPixels < 24) {
                failures.add(name + ": only " + transparentPixels + " transparent pixels (expected >= 24)");
            }
        }
        if (!failures.isEmpty()) {
            fail("2D item silhouette transparency failures (" + failures.size() + "):\n" + String.join("\n", failures));
        }
    }

    @Test
    void itemAndFluidDrivesAreDistinctWithCyanSightGlassOnFluidDrive() throws IOException {
        List<String[]> pairs = List.of(
                new String[]{"hdd_item_t1.png", "hdd_fluid_t1.png"},
                new String[]{"sata_ssd_item_t1.png", "sata_ssd_fluid_t1.png"},
                new String[]{"sas_ssd_item_t1.png", "sas_ssd_fluid_t1.png"},
                new String[]{"nvme_item_t1.png", "nvme_fluid_t1.png"}
        );
        for (String[] pair : pairs) {
            String itemName = pair[0];
            String fluidName = pair[1];
            BufferedImage itemDrive = readPng(ITEM_DIR.resolve(itemName));
            BufferedImage fluidDrive = readPng(ITEM_DIR.resolve(fluidName));
            assertEquals(16, itemDrive.getWidth(), itemName + " width");
            assertEquals(16, itemDrive.getHeight(), itemName + " height");
            assertEquals(16, fluidDrive.getWidth(), fluidName + " width");
            assertEquals(16, fluidDrive.getHeight(), fluidName + " height");

            int differingPixels = 0;
            int fluidCyanPixels = 0;
            int itemCyanPixels = 0;
            for (int y = 4; y <= 11; y++) {
                for (int x = 7; x <= 8; x++) {
                    int itemArgb = itemDrive.getRGB(x, y);
                    int fluidArgb = fluidDrive.getRGB(x, y);
                    if (itemArgb != fluidArgb) {
                        differingPixels++;
                    }
                    if (isBrightCyan(fluidArgb)) {
                        fluidCyanPixels++;
                    }
                    if (isBrightCyan(itemArgb)) {
                        itemCyanPixels++;
                    }
                }
            }

            assertTrue(differingPixels >= 8,
                    "Expected distinct center column (X=7..8, Y=4..11) between " + itemName + " and " + fluidName
                            + ", differed on " + differingPixels + " px");
            assertTrue(fluidCyanPixels >= 8,
                    "Expected bright cyan sight-glass pixels in " + fluidName
                            + " center column (X=7..8, Y=4..11), found " + fluidCyanPixels);
            assertEquals(0, itemCyanPixels,
                    "Expected metallic/dark body without bright cyan sight-glass in " + itemName
                            + " center column, found " + itemCyanPixels);
        }
    }

    @Test
    void ramGenerationsHaveMonotonicallyMigratingContactNotchAndCleanBounds() throws IOException {
        int[] expectedNotchX = {5, 6, 7, 8, 9};
        for (int gen = 1; gen <= 5; gen++) {
            String name = "ram_ddr" + gen + ".png";
            BufferedImage img = readPng(ITEM_DIR.resolve(name));
            assertEquals(16, img.getWidth(), name + " width");
            assertEquals(16, img.getHeight(), name + " height");

            assertRowsTransparent(name, img, 0, 4);
            assertRowsTransparent(name, img, 11, 15);

            int expectedX = expectedNotchX[gen - 1];
            assertEquals(0, alpha(img.getRGB(expectedX, 10)),
                    name + ": expected transparent notch at (" + expectedX + ",10)");
            for (int x = 2; x <= 13; x++) {
                if (x == expectedX) {
                    continue;
                }
                assertEquals(255, alpha(img.getRGB(x, 10)),
                        name + ": expected opaque contact pixel at (" + x + ",10)");
            }
        }
    }

    @Test
    void bezelIconsHaveTransparentTopAndBottomMargins() throws IOException {
        List<String> bezelFiles = List.of(
                "bezel_proline.png", "bezel_poweredge.png", "bezel_thinksys.png",
                "bezel_unifi_alu.png", "bezel_obsidian_mesh.png",
                "bezel_supermicro.png", "bezel_cisco_ucs.png", "bezel_fujitsu_primergy.png",
                "bezel_ibm_power.png", "bezel_apple_xserve.png"
        );
        for (String name : bezelFiles) {
            Path png = ITEM_DIR.resolve(name);
            BufferedImage img = readPng(png);
            assertEquals(16, img.getWidth(), name + " width");
            assertEquals(16, img.getHeight(), name + " height");
            assertRowsTransparent(name, img, 0, 4);
            assertRowsTransparent(name, img, 11, 15);
        }
    }

    @Test
    void all2dItemTexturesAreGloballyPixelUnique() throws IOException, NoSuchAlgorithmException {
        List<Path> pngs = listDirectItemPngs();
        assertFalse(pngs.isEmpty(), "Expected 2D item PNGs in " + ITEM_DIR);

        Map<String, List<String>> digestToFiles = new HashMap<>();
        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        ByteBuffer buf = ByteBuffer.allocate(16 * 16 * 4);
        for (Path png : pngs) {
            BufferedImage img = readPng(png);
            assertEquals(16, img.getWidth(), png.getFileName() + " width");
            assertEquals(16, img.getHeight(), png.getFileName() + " height");
            buf.clear();
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 16; x++) {
                    buf.putInt(img.getRGB(x, y));
                }
            }
            sha256.reset();
            String hex = HexFormat.of().formatHex(sha256.digest(buf.array()));
            digestToFiles.computeIfAbsent(hex, ignored -> new ArrayList<>())
                    .add(png.getFileName().toString());
        }

        List<String> collisions = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : digestToFiles.entrySet()) {
            if (entry.getValue().size() > 1) {
                collisions.add(entry.getValue().toString() + " (sha256=" + entry.getKey().substring(0, 12) + ")");
            }
        }
        if (!collisions.isEmpty()) {
            fail("Duplicate 2D item pixel data detected (" + collisions.size() + " groups):\n"
                    + String.join("\n", collisions));
        }
    }

    @Test
    void phase24c1And24dAtlasesAnd3dItemTexturesRemainIntact() throws IOException, NoSuchAlgorithmException {
        BufferedImage baseAtlas = null;
        for (String atlas : List.of("rack_modules.png", "rack_modules_emissive.png")) {
            Path path = BLOCK_DIR.resolve(atlas);
            assertTrue(Files.isRegularFile(path), "Missing Phase 2.4D atlas: " + path);
            BufferedImage img = readPng(path);
            assertEquals(256, img.getWidth(), atlas + " width");
            assertEquals(128, img.getHeight(), atlas + " height");
            if ("rack_modules.png".equals(atlas)) {
                baseAtlas = img;
            }
        }
        // Verify top-row X_local = 26..27 alpha LED cutout across all 10 bezels (1U..4U strips).
        int[][] bezelCoords = {
                {66, 0}, {66, 28}, {66, 56}, {66, 84},
                {98, 0},
                {130, 0}, {130, 28}, {130, 56}, {130, 84},
                {162, 0}
        };
        int[] offsets1to4 = {1, 5, 11, 19};
        assertNotNull(baseAtlas);
        for (int[] coord : bezelCoords) {
            for (int off : offsets1to4) {
                int y = coord[1] + off;
                assertEquals(0, alpha(baseAtlas.getRGB(coord[0] + 26, y)),
                        "Expected LED cutout at (" + (coord[0] + 26) + "," + y + ")");
                assertEquals(0, alpha(baseAtlas.getRGB(coord[0] + 27, y)),
                        "Expected LED cutout at (" + (coord[0] + 27) + "," + y + ")");
            }
        }

        // Verify rack_modules.png and rack_modules_emissive.png COL6 (x=194..224) and COL7 (x=226..254) are populated.
        BufferedImage emissiveAtlas = readPng(BLOCK_DIR.resolve("rack_modules_emissive.png"));
        for (int[] colRange : new int[][]{{194, 224}, {226, 254}}) {
            int baseOpaque = 0;
            int emissiveOpaque = 0;
            for (int y = 0; y < baseAtlas.getHeight(); y++) {
                for (int x = colRange[0]; x <= colRange[1]; x++) {
                    if (alpha(baseAtlas.getRGB(x, y)) > 0) {
                        baseOpaque++;
                    }
                    if (alpha(emissiveAtlas.getRGB(x, y)) > 0) {
                        emissiveOpaque++;
                    }
                }
            }
            assertTrue(baseOpaque > 0, "Expected non-empty base pixels in rack_modules.png x=" + colRange[0] + ".." + colRange[1]);
            assertTrue(emissiveOpaque > 0, "Expected non-empty emissive pixels in rack_modules_emissive.png x=" + colRange[0] + ".." + colRange[1]);
        }

        // Verify all 136 switch/router 3D textures exist under textures/item/switch/<id>.png as valid 16x16 PNGs.
        int switch3dCount = 0;
        for (SwitchLinkCatalog.SwitchLinkSpec spec : MasterHardwareCatalog.allSwitchLinkSpecs()) {
            Path swPng = ITEM_DIR.resolve("switch/" + spec.itemPath() + ".png");
            BufferedImage swImg = readPng(swPng);
            assertEquals(16, swImg.getWidth(), swPng + " width");
            assertEquals(16, swImg.getHeight(), swPng + " height");
            switch3dCount++;
        }
        assertEquals(136, switch3dCount, "Expected exactly 136 3D switch/router textures under textures/item/switch/");

        assertEquals(34, EXPECTED_3D_ITEM_TEXTURES.size(), "Expected 34 tracked 3D item textures");
        Set<String> serverFrontHashes = new HashSet<>();
        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        ByteBuffer buf = ByteBuffer.allocate(16 * 16 * 4);
        for (String rel : EXPECTED_3D_ITEM_TEXTURES) {
            Path path = ITEM_DIR.resolve(rel);
            assertTrue(Files.isRegularFile(path), "Missing 3D item texture: " + path);
            BufferedImage img = readPng(path);
            assertEquals(16, img.getWidth(), rel + " width");
            assertEquals(16, img.getHeight(), rel + " height");
            if (rel.startsWith("server/server_front_")) {
                buf.clear();
                for (int y = 0; y < 16; y++) {
                    for (int x = 0; x < 16; x++) {
                        buf.putInt(img.getRGB(x, y));
                    }
                }
                sha256.reset();
                String hex = HexFormat.of().formatHex(sha256.digest(buf.array()));
                assertTrue(serverFrontHashes.add(hex), "Duplicate server_front texture pixels for: " + rel);
            }
        }
        assertEquals(11, serverFrontHashes.size(), "Expected 11 unique server_front_*.png textures");
    }

    private static void assertOreMatchesSpec(String fileName, Map<Character, Integer> palette) throws IOException {
        Path path = BLOCK_DIR.resolve(fileName);
        BufferedImage img = readPng(path);
        assertEquals(16, img.getWidth(), fileName + " width");
        assertEquals(16, img.getHeight(), fileName + " height");
        assertEquals(16, ORE_MASK.length, "Ore mask row count");

        Set<Integer> hostShades = new HashSet<>();
        for (int y = 0; y < 16; y++) {
            String row = ORE_MASK[y];
            assertEquals(16, row.length(), "Ore mask length at row " + y);
            for (int x = 0; x < 16; x++) {
                int argb = img.getRGB(x, y);
                assertEquals(255, alpha(argb),
                        fileName + ": pixel (" + x + "," + y + ") must be fully opaque");
                char key = row.charAt(x);
                if (key == '.') {
                    hostShades.add(argb);
                } else {
                    Integer expected = palette.get(key);
                    assertNotNull(expected, "Unknown mask symbol '" + key + "'");
                    assertEquals(expected.intValue(), argb,
                            String.format("%s: mask '%c' at (%d,%d) expected 0x%08X but got 0x%08X",
                                    fileName, key, x, y, expected, argb));
                }
            }
        }

        assertTrue(hostShades.size() >= 8,
                fileName + ": expected >= 8 distinct host stone/deepslate shades outside ore mask, found "
                        + hostShades.size());
    }

    private static void assertRowsTransparent(String name, BufferedImage img, int yStart, int yEndInclusive) {
        for (int y = yStart; y <= yEndInclusive; y++) {
            for (int x = 0; x < 16; x++) {
                int a = alpha(img.getRGB(x, y));
                if (a != 0) {
                    fail(name + ": expected transparent pixel at (" + x + "," + y + ") in margin rows "
                            + yStart + ".." + yEndInclusive + ", found alpha=" + a);
                }
            }
        }
    }

    @Test
    void legacy3dFlatExclusionsAreUnreferencedByLayer0Models() throws IOException {
        assertEquals(42, LEGACY_3D_FLAT_EXCLUSIONS.size(), "Expected exactly 42 legacy 3D flat exclusions");
        assertEquals(165, ALL_3D_FLAT_EXCLUSIONS.size(),
                "Expected exactly 165 total 3D flat exclusions (42 legacy + 123 catalog switches/routers)");
        Set<String> layer0Refs = new HashSet<>();
        try (Stream<Path> stream = Files.list(MODELS_ITEM_DIR)) {
            for (Path modelPath : stream.filter(p -> p.getFileName().toString().endsWith(".json")).toList()) {
                JsonObject json = JsonParser.parseString(Files.readString(modelPath, StandardCharsets.UTF_8))
                        .getAsJsonObject();
                if (!json.has("textures")) {
                    continue;
                }
                JsonObject textures = json.getAsJsonObject("textures");
                if (textures.has("layer0")) {
                    String ref = textures.get("layer0").getAsString();
                    if (ref.startsWith("beyondstorage:item/")) {
                        layer0Refs.add(ref.substring("beyondstorage:item/".length()) + ".png");
                    }
                }
            }
        }
        for (String excluded : ALL_3D_FLAT_EXCLUSIONS) {
            assertFalse(layer0Refs.contains(excluded),
                    "Excluded 3D flat PNG must NOT be referenced via layer0: " + excluded);
        }
        List<Path> active2d = listDirectItemPngs();
        assertEquals(658, active2d.size(),
                "Expected 658 active 2D item PNGs (823 direct PNGs - 165 3D flat exclusions)");
        assertEquals(658, layer0Refs.size(),
                "Expected 658 layer0 references matching active 2D item PNGs");
        assertTrue(Files.isRegularFile(ITEM_DIR.resolve("network_patch_tool.png")),
                "Missing 2D item PNG: network_patch_tool.png");
        assertTrue(Files.isRegularFile(ITEM_DIR.resolve("wireless_network_terminal.png")),
                "Missing 2D item PNG: wireless_network_terminal.png");
        for (String ref : layer0Refs) {
            assertTrue(Files.isRegularFile(ITEM_DIR.resolve(ref)),
                    "Missing layer0-referenced 2D item PNG: " + ref);
        }
    }

    private static List<Path> listDirectItemPngs() throws IOException {
        try (Stream<Path> stream = Files.list(ITEM_DIR)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".png"))
                    .filter(p -> !ALL_3D_FLAT_EXCLUSIONS.contains(p.getFileName().toString()))
                    .sorted()
                    .toList();
        }
    }

    private static BufferedImage readPng(Path path) throws IOException {
        assertTrue(Files.isRegularFile(path), "Missing PNG file: " + path);
        BufferedImage img = ImageIO.read(path.toFile());
        assertNotNull(img, "Unreadable PNG file: " + path);
        return img;
    }

    private static int alpha(int argb) {
        return (argb >>> 24) & 0xFF;
    }

    private static boolean isBrightCyan(int argb) {
        if (alpha(argb) < 200) {
            return false;
        }
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        if (argb == 0xFF06B6D4 || argb == 0xFF22D3EE) {
            return true;
        }
        return b >= 180 && g >= 150 && r <= 120;
    }
}
