package de.mts.beyondstorage.neoforge.datagen.texture;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

/**
 * Self-contained 16x16 texture drawer for silicate ores, process fluid buckets,
 * and lithographic die masks. Keeps zero dependencies on other classes in
 * {@code datagen.texture}.
 */
public final class OreAndWorldIconDrawer {
    private static final int SIZE = 16;
    private static final int TRANSPARENT = 0x00000000;
    private static final int MIN_BASE_SHADES = 8;

    private static final String VANILLA_STONE_PATH = "assets/minecraft/textures/block/stone.png";
    private static final String VANILLA_DEEPSLATE_PATH = "assets/minecraft/textures/block/deepslate.png";

    // Angular, diagonally branching silicate crystal vein mask (16x16):
    // '.' preserves underlying rock pixel; no clipped pixels on outer borders (x=0/15, y=0/15).
    // Every mineral column (H/M/S) has a hard 1px embedding shadow 'D' directly at y + 1.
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

    // Staggered horizontal 3-6 px vanilla-style deepslate strata (brightened ~12.5% vs previous fallback).
    // Bright ledges: L=#68686E, l=#636369, e=#5E5E64
    // Base slate:    B=#535358, b=#4F4F54, m=#4C4C51, n=#4A4A4F
    // Dark seams:    c=#3E3E43, s=#3B3B40, d=#36363B
    private static final String[] DEEPSLATE_STRATA = {
            "LLllBBBBBBbbccLL",
            "bmmnBBLLllBBbbmm",
            "ccsdccBbmmnnbbcc",
            "eLLllBBLLlleeeeB",
            "bmmnnbbBBmmnnbBB",
            "dcscddcbBBccsddB",
            "LLlleeeBBLLllBBL",
            "bmmnnbbmmBBmnnbb",
            "sddccBBLlleeeccc",
            "BBLLllBBBBLLllee",
            "bmmnnbBBmmnnBBmm",
            "ccsdccbBBccsddcc",
            "LLlleeeLLllBBBBL",
            "bmmnnbbmmnnbbmmn",
            "sddccBBLlleeeccb",
            "BBBBLLlleeeeLLBB"
    };

    // Silicate ore palettes (cool quartz-silicate, no neon cyan, no emissive).
    private static final int STONE_ORE_H = 0xFFE8EEF5;
    private static final int STONE_ORE_M = 0xFF9BB1C9;
    private static final int STONE_ORE_S = 0xFF667B94;
    private static final int STONE_ORE_D = 0xFF4A4E54;

    private static final int DEEPSLATE_ORE_H = 0xFFDCE6F2;
    private static final int DEEPSLATE_ORE_M = 0xFF8DA4BE;
    private static final int DEEPSLATE_ORE_S = 0xFF586E87;
    private static final int DEEPSLATE_ORE_D = 0xFF26282D;

    // Iron bucket palette.
    private static final int BUCKET_OUTLINE = 0xFF3B4454;
    private static final int BUCKET_SHADOW = 0xFF556175;
    private static final int BUCKET_MID = 0xFF94A3B8;
    private static final int BUCKET_HIGHLIGHT = 0xFFE8EEF5;

    // Process fluid palettes (base, highlight, meniscus shadow).
    private static final int FLUID_MONOSILICON_BASE = 0xFFCBD5E1;
    private static final int FLUID_MONOSILICON_HIGH = 0xFFE8EEF5;
    private static final int FLUID_MONOSILICON_SHAD = 0xFF8C9BAE;

    private static final int FLUID_PHOTONIC_BASE = 0xFFA855F7;
    private static final int FLUID_PHOTONIC_HIGH = 0xFFE9D5FF;
    private static final int FLUID_PHOTONIC_SHAD = 0xFF7E22CE;

    private static final int FLUID_COOLANT_BASE = 0xFF06B6D4;
    private static final int FLUID_COOLANT_HIGH = 0xFFA5F3FC;
    private static final int FLUID_COOLANT_SHAD = 0xFF0E7490;

    // Die mask plate palette (dark beveled steel).
    private static final int PLATE_EDGE_HIGH = 0xFF6E7B91;
    private static final int PLATE_BEVEL_LIGHT = 0xFF556175;
    private static final int PLATE_STEEL = 0xFF3B4454;
    private static final int PLATE_STEEL_DARK = 0xFF232934;
    private static final int PLATE_EDGE_SHADOW = 0xFF151920;
    private static final int PLATE_WELL_DEEP = 0xFF0F1115;
    private static final int PLATE_WELL_MID = 0xFF151920;

    // Die mask motif palettes.
    private static final int MASK_LOGIC_BASE = 0xFFC87D4B;
    private static final int MASK_LOGIC_HIGH = 0xFFE2A273;
    private static final int MASK_LOGIC_DARK = 0xFF8A502C;

    private static final int MASK_MEMORY_BASE = 0xFF2563EB;
    private static final int MASK_MEMORY_HIGH = 0xFF60A5FA;
    private static final int MASK_MEMORY_DARK = 0xFF1E3A8A;

    private static final int MASK_COMPUTE_BASE = 0xFFD4A745;
    private static final int MASK_COMPUTE_HIGH = 0xFFF0CC70;
    private static final int MASK_COMPUTE_DARK = 0xFF8F6A20;

    private static final int MASK_OPTIC_BASE = 0xFFA855F7;
    private static final int MASK_OPTIC_HIGH = 0xFFE9D5FF;
    private static final int MASK_OPTIC_DARK = 0xFF6B21A8;

    // 16x16 authentic vanilla-style iron bucket template:
    // '.' transparent, 'O' dark outline/shadow, 'S' shadow steel, 'M' mid iron, 'H' highlight,
    // 'f' fluid base, 'h' fluid highlight, 's' fluid shadow.
    private static final String[] BUCKET_TEMPLATE = {
            "................",
            "......SMMS......",
            "....SM....MS....",
            "...S.OOMMOO.S...",
            "..S.OshfhffO.S..",
            "..OHfhhfffffsO..",
            "..OMffhffffssO..",
            "..OOSsffffsSOO..",
            "..OMHHHHHHHHSO..",
            "...OHMMMMMSSO...",
            "...OHMMMMMSSO...",
            "...OHMMMMSSOO...",
            "....OHMMMSBO....",
            "....OMMMSSBO....",
            ".....OOOOOO.....",
            "................"
    };

    private static final String[] DIE_LOGIC_RELIEF = {
            "....DH....",
            "..s.MB.s..",
            ".sB.MB.Bs.",
            "DHMMMMMMHD",
            "DHMBBHBMHD",
            ".sB.MB.Bs.",
            "..s.MB.s..",
            "....BD...."
    };

    private static final String[] DIE_MEMORY_RELIEF = {
            ".HM.HM.HB.",
            ".MB.MB.MB.",
            "..........",
            ".HM.HH.HB.",
            ".MB.MB.MB.",
            "..........",
            ".MB.MB.MB.",
            ".BD.BD.BD."
    };

    private static final String[] DIE_COMPUTE_RELIEF = {
            ".HM.ss.MH.",
            ".MBHMMBMB.",
            "..M....M..",
            ".sM.ss.Ms.",
            ".sB.ss.Bs.",
            "..B....B..",
            ".MBBMMBMB.",
            ".BD.ss.DB."
    };

    private static final String[] DIE_OPTIC_RELIEF = {
            "....HH....",
            "...HMMB...",
            "..HMMMMB..",
            "sHMMMMMMBs",
            "sBMMMMMMDs",
            "..BMMMMD..",
            "...BMMD...",
            "....DD...."
    };

    private OreAndWorldIconDrawer() {
    }

    /**
     * Draws an opaque 16x16 {@code silicate_ore} block texture preserving the approved
     * stone background grain and brightness.
     */
    public static BufferedImage drawSilicateOre() {
        BufferedImage img = generateStoneFallback();
        applyOreMask(img, STONE_ORE_H, STONE_ORE_M, STONE_ORE_S, STONE_ORE_D);
        return img;
    }

    /**
     * Draws an opaque 16x16 {@code deepslate_silicate_ore} block texture with staggered
     * horizontal vanilla-style slate strata and cool quartz-silicate crystal veins.
     */
    public static BufferedImage drawDeepslateSilicateOre() {
        BufferedImage img = generateDeepslateBackground();
        applyOreMask(img, DEEPSLATE_ORE_H, DEEPSLATE_ORE_M, DEEPSLATE_ORE_S, DEEPSLATE_ORE_D);
        return img;
    }

    /**
     * Draws a 16x16 ARGB fluid bucket icon for supported process fluid buckets,
     * or returns {@code null} for unknown item names.
     */
    public static BufferedImage drawBucket(String name) {
        if (name == null) {
            return null;
        }
        return switch (name) {
            case "liquid_monosilicon_bucket" -> renderBucket(
                    FLUID_MONOSILICON_BASE, FLUID_MONOSILICON_HIGH, FLUID_MONOSILICON_SHAD);
            case "doped_photonic_fluid_bucket" -> renderBucket(
                    FLUID_PHOTONIC_BASE, FLUID_PHOTONIC_HIGH, FLUID_PHOTONIC_SHAD);
            case "dielectric_coolant_bucket" -> renderBucket(
                    FLUID_COOLANT_BASE, FLUID_COOLANT_HIGH, FLUID_COOLANT_SHAD);
            default -> null;
        };
    }

    /**
     * Draws a 16x16 ARGB lithographic die mask icon for supported die masks,
     * or returns {@code null} for unknown item names.
     */
    public static BufferedImage drawDieMask(String name) {
        if (name == null) {
            return null;
        }
        return switch (name) {
            case "die_mask_logic" -> renderDieMask(
                    MASK_LOGIC_BASE, MASK_LOGIC_HIGH, MASK_LOGIC_DARK, DIE_LOGIC_RELIEF);
            case "die_mask_memory" -> renderDieMask(
                    MASK_MEMORY_BASE, MASK_MEMORY_HIGH, MASK_MEMORY_DARK, DIE_MEMORY_RELIEF);
            case "die_mask_compute" -> renderDieMask(
                    MASK_COMPUTE_BASE, MASK_COMPUTE_HIGH, MASK_COMPUTE_DARK, DIE_COMPUTE_RELIEF);
            case "die_mask_optic" -> renderDieMask(
                    MASK_OPTIC_BASE, MASK_OPTIC_HIGH, MASK_OPTIC_DARK, DIE_OPTIC_RELIEF);
            default -> null;
        };
    }

    private static BufferedImage loadVanillaBase(String resourcePath) {
        InputStream stream = openResource(resourcePath);
        if (stream == null) {
            return null;
        }
        try (InputStream in = stream) {
            BufferedImage source = ImageIO.read(in);
            if (source == null || source.getWidth() < SIZE || source.getHeight() < SIZE) {
                return null;
            }
            BufferedImage copy = blank16();
            Set<Integer> distinctOutsideMask = new HashSet<>();
            for (int y = 0; y < SIZE; y++) {
                String maskRow = ORE_MASK[y];
                for (int x = 0; x < SIZE; x++) {
                    int rgb = source.getRGB(x, y) & 0x00FFFFFF;
                    setPixel(copy, x, y, 0xFF000000 | rgb);
                    if (maskRow.charAt(x) == '.') {
                        distinctOutsideMask.add(rgb);
                    }
                }
            }
            return distinctOutsideMask.size() >= MIN_BASE_SHADES ? copy : null;
        } catch (IOException ignored) {
            return null;
        }
    }

    private static InputStream openResource(String resourcePath) {
        ClassLoader ownLoader = OreAndWorldIconDrawer.class.getClassLoader();
        if (ownLoader != null) {
            InputStream stream = ownLoader.getResourceAsStream(resourcePath);
            if (stream != null) {
                return stream;
            }
        }
        ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
        if (contextLoader != null && contextLoader != ownLoader) {
            return contextLoader.getResourceAsStream(resourcePath);
        }
        return null;
    }

    private static BufferedImage generateStoneFallback() {
        // Base #7D7D7D with organic mottled grayscale shades across #686868..#8F8F8F.
        int[] rowBias = {
                0, 2, 1, -2, -4, -1, 3, 2,
                -3, -5, -1, 2, 4, 1, -2, -3
        };
        BufferedImage img = blank16();
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                int h = hash(x, y, 0x51A7);
                int coarse = hash(x >> 1, y >> 1, 0x2F11);
                int horizontalStreak = ((x + y * 3) % 5 == 0) ? 4 : (((x * 2 + y) % 7 == 0) ? -6 : 0);
                int v = 0x7D + rowBias[y] + ((coarse & 15) - 7) + ((h & 15) - 8) + horizontalStreak;
                if ((h & 31) == 0) {
                    v -= 8;
                } else if ((h & 31) == 31) {
                    v += 7;
                }
                v = clamp(v, 0x68, 0x8F);
                setPixel(img, x, y, 0xFF000000 | (v << 16) | (v << 8) | v);
            }
        }
        return img;
    }

    private static BufferedImage generateDeepslateBackground() {
        BufferedImage img = blank16();
        for (int y = 0; y < SIZE; y++) {
            String row = DEEPSLATE_STRATA[y];
            for (int x = 0; x < SIZE; x++) {
                int color = switch (row.charAt(x)) {
                    case 'L' -> 0xFF68686E;
                    case 'l' -> 0xFF636369;
                    case 'e' -> 0xFF5E5E64;
                    case 'B' -> 0xFF535358;
                    case 'b' -> 0xFF4F4F54;
                    case 'm' -> 0xFF4C4C51;
                    case 'n' -> 0xFF4A4A4F;
                    case 'c' -> 0xFF3E3E43;
                    case 's' -> 0xFF3B3B40;
                    default -> 0xFF36363B;
                };
                setPixel(img, x, y, color);
            }
        }
        return img;
    }

    private static void applyOreMask(BufferedImage img, int colH, int colM, int colS, int colD) {
        for (int y = 0; y < SIZE; y++) {
            String row = ORE_MASK[y];
            for (int x = 0; x < SIZE; x++) {
                switch (row.charAt(x)) {
                    case 'H' -> setPixel(img, x, y, colH);
                    case 'M' -> setPixel(img, x, y, colM);
                    case 'S' -> setPixel(img, x, y, colS);
                    case 'D' -> setPixel(img, x, y, colD);
                    default -> {
                    }
                }
            }
        }
    }

    private static BufferedImage renderBucket(int fluidBase, int fluidHigh, int fluidShad) {
        BufferedImage img = blank16();
        for (int y = 0; y < SIZE; y++) {
            String row = BUCKET_TEMPLATE[y];
            for (int x = 0; x < SIZE; x++) {
                int color = switch (row.charAt(x)) {
                    case 'O' -> BUCKET_OUTLINE;
                    case 'S' -> BUCKET_SHADOW;
                    case 'B' -> BUCKET_OUTLINE;
                    case 'M' -> BUCKET_MID;
                    case 'H' -> BUCKET_HIGHLIGHT;
                    case 'f' -> fluidBase;
                    case 'h' -> fluidHigh;
                    case 's' -> fluidShad;
                    default -> TRANSPARENT;
                };
                if (color != TRANSPARENT) {
                    setPixel(img, x, y, color);
                }
            }
        }
        return img;
    }

    private static BufferedImage renderDieMask(int accentBase, int accentHigh, int accentDark, String[] relief) {
        BufferedImage img = blank16();

        // Outer beveled steel plate X=1..14, Y=1..14 with chamfered corners transparent.
        fillRect(img, 1, 2, 14, 12, PLATE_STEEL);
        fillRect(img, 2, 1, 12, 14, PLATE_STEEL);

        // Top and left highlights.
        fillRect(img, 2, 1, 12, 1, PLATE_EDGE_HIGH);
        fillRect(img, 1, 2, 1, 12, PLATE_EDGE_HIGH);

        // Bottom and right shadows.
        fillRect(img, 2, 14, 12, 1, PLATE_EDGE_SHADOW);
        fillRect(img, 14, 2, 1, 12, PLATE_EDGE_SHADOW);

        // Subtle inner bevel around top and lower flanges.
        fillRect(img, 2, 3, 12, 1, PLATE_STEEL_DARK);
        fillRect(img, 2, 12, 12, 1, PLATE_BEVEL_LIGHT);
        fillRect(img, 3, 13, 10, 1, PLATE_STEEL_DARK);

        // Distinct colored stripe along Y=2 between registration holes.
        fillRect(img, 3, 2, 10, 1, accentBase);
        fillRect(img, 4, 2, 3, 1, accentHigh);
        setPixel(img, 11, 2, accentDark);
        setPixel(img, 12, 2, accentDark);

        // Subtle lower flange micro-tick matching the mask color.
        fillRect(img, 6, 13, 4, 1, accentDark);
        fillRect(img, 7, 13, 2, 1, accentBase);

        // Deep recessed central stamping well X=3..12, Y=4..11.
        fillRect(img, 2, 4, 1, 8, PLATE_STEEL_DARK);
        fillRect(img, 13, 4, 1, 8, PLATE_BEVEL_LIGHT);
        fillRect(img, 3, 4, 10, 8, PLATE_WELL_DEEP);
        fillRect(img, 4, 5, 8, 6, PLATE_WELL_MID);

        // Subtle dark corner shadow inside well.
        setPixel(img, 3, 4, PLATE_EDGE_SHADOW);
        setPixel(img, 12, 11, PLATE_STEEL_DARK);

        // Apply stamped relief pattern centered inside X=3..12, Y=4..11.
        for (int ry = 0; ry < relief.length; ry++) {
            String row = relief[ry];
            for (int rx = 0; rx < row.length(); rx++) {
                int color = switch (row.charAt(rx)) {
                    case 'H' -> accentHigh;
                    case 'M' -> accentBase;
                    case 'B' -> accentDark;
                    case 'D' -> PLATE_STEEL;
                    case 's' -> PLATE_STEEL_DARK;
                    default -> TRANSPARENT;
                };
                if (color != TRANSPARENT) {
                    setPixel(img, 3 + rx, 4 + ry, color);
                }
            }
        }

        // Four punch-through registration holes at (2,2), (13,2), (2,13), (13,13).
        setPixel(img, 2, 2, TRANSPARENT);
        setPixel(img, 13, 2, TRANSPARENT);
        setPixel(img, 2, 13, TRANSPARENT);
        setPixel(img, 13, 13, TRANSPARENT);

        return img;
    }

    private static int hash(int x, int y, int seed) {
        int h = seed ^ (x * 374761393) ^ (y * 668265263);
        h = (h ^ (h >>> 13)) * 1274126177;
        return h ^ (h >>> 16);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static BufferedImage blank16() {
        return new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
    }

    private static void fillRect(BufferedImage img, int x, int y, int w, int h, int color) {
        for (int dy = 0; dy < h; dy++) {
            for (int dx = 0; dx < w; dx++) {
                setPixel(img, x + dx, y + dy, color);
            }
        }
    }

    private static void setPixel(BufferedImage img, int x, int y, int color) {
        if (x >= 0 && x < SIZE && y >= 0 && y < SIZE) {
            img.setRGB(x, y, color);
        }
    }
}
