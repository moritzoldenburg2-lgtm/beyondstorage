package de.mts.beyondstorage.neoforge.datagen.texture;

import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;

/**
 * Generates crisp 16x16 textures for the {@code cable_tray} block (opaque galvanized perforated
 * ladder metalwork) and all 9 TIA-598 structured {@code CableStrandItem} 2D icons (transparent
 * background silhouette with coiled cable + distinct connector head).
 */
public final class CableAndTrayIconDrawer {
    private static final int METAL_OUTER = 0xFF6B7785;
    private static final int METAL_BASE = 0xFF8B97A6;
    private static final int METAL_LIGHT = 0xFFB5C0CE;
    private static final int METAL_DARK = 0xFF47505C;
    private static final int SLOT_DARK = 0xFF1A1F26;
    private static final int SLOT_MID = 0xFF28303B;
    private static final int BOLT_DARK = 0xFF2F3742;

    private static final int BOOT_DARK = 0xFF1F242C;
    private static final int BOOT_MID = 0xFF39414D;
    private static final int SHELL_LIGHT = 0xFFCBD5E1;
    private static final int SHELL_MID = 0xFF94A3B8;
    private static final int SHELL_DARK = 0xFF475569;
    private static final int GOLD_PIN = 0xFFE5B54A;
    private static final int FERRULE_WHITE = 0xFFF1F5F9;
    private static final int CLEAR_PLASTIC = 0xFFDBEAFE;
    private static final int COPPER_TERMINAL = 0xFFD98245;

    private CableAndTrayIconDrawer() {
    }

    /**
     * 16x16 opaque galvanized perforated ladder tray block texture.
     */
    public static BufferedImage drawCableTrayBlock() {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        // Base brushed steel plate
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int grain = ((x * 7 + y * 13) % 3 == 0) ? METAL_LIGHT : METAL_BASE;
                img.setRGB(x, y, grain);
            }
        }
        // Outer rails & bottom/top flanges
        for (int i = 0; i < 16; i++) {
            img.setRGB(i, 0, METAL_LIGHT);
            img.setRGB(i, 1, METAL_BASE);
            img.setRGB(i, 14, METAL_OUTER);
            img.setRGB(i, 15, METAL_DARK);
            img.setRGB(0, i, METAL_LIGHT);
            img.setRGB(1, i, METAL_BASE);
            img.setRGB(14, i, METAL_OUTER);
            img.setRGB(15, i, METAL_DARK);
        }
        // Horizontal rungs and recessed ventilation slots (3 bays)
        int[] slotRows = {3, 4, 7, 8, 11, 12};
        for (int y : slotRows) {
            for (int x = 3; x <= 6; x++) {
                img.setRGB(x, y, (y % 4 == 3) ? SLOT_DARK : SLOT_MID);
            }
            for (int x = 9; x <= 12; x++) {
                img.setRGB(x, y, (y % 4 == 3) ? SLOT_DARK : SLOT_MID);
            }
        }
        // Center spine bevel
        for (int y = 2; y <= 13; y++) {
            img.setRGB(7, y, METAL_OUTER);
            img.setRGB(8, y, METAL_LIGHT);
        }
        // Corner rivets
        img.setRGB(1, 1, BOLT_DARK);
        img.setRGB(14, 1, BOLT_DARK);
        img.setRGB(1, 14, BOLT_DARK);
        img.setRGB(14, 14, BOLT_DARK);
        return img;
    }

    /**
     * Returns a 16x16 RGBA 2D item icon for the given cable item path, or {@code null} if not a cable item.
     */
    public static @Nullable BufferedImage drawCableItem(String name) {
        CableSpec spec = CablePalette.byId(name);
        if (spec == null) {
            return null;
        }
        int base = 0xFF000000 | spec.jacketRgb();
        int hi = brighten(spec.jacketRgb(), 0.28f);
        int lo = darken(spec.jacketRgb(), 0.65f);
        int outline = darken(spec.jacketRgb(), 0.35f);

        return switch (name) {
            case "cat_6a_10g" -> drawRj45Coil(base, hi, lo, outline, SHELL_LIGHT, false);
            case "cat_7_25g" -> drawRj45Coil(base, hi, lo, outline, GOLD_PIN, true);
            case "dac_100g" -> drawDacSfpCoil(base, hi, lo, outline);
            case "fiber_om4_100g" -> drawFiberLcCoil(base, hi, lo, outline, 0xFF67E8F9);
            case "fiber_os2_100g" -> drawFiberLcCoil(base, hi, lo, outline, 0xFFFEF08A);
            case "mpo_400g" -> drawMpoTrunkCoil(base, hi, lo, outline);
            case "osfp_800g" -> drawOsfpCoil(base, hi, lo, outline);
            case "power_cable_230v" -> drawPowerAcCoil(base, hi, lo, outline);
            case "power_cable_48v_dc" -> drawPowerDcCoil(base, hi, lo, outline);
            default -> null;
        };
    }

    private static void drawCoilLoop(BufferedImage img, int base, int hi, int lo, int outline, boolean thick) {
        // Oval coiled loop centered around (6, 9), leaving crisp transparent margins and corners.
        int[] outerRing = {
                5, 5, 6, 5, 7, 5, 8, 5,
                4, 6, 9, 6,
                3, 7, 10, 7,
                3, 8, 10, 8,
                3, 9, 10, 9,
                3, 10, 10, 10,
                4, 11, 9, 11,
                5, 12, 6, 12, 7, 12, 8, 12
        };
        for (int i = 0; i < outerRing.length; i += 2) {
            px(img, outerRing[i], outerRing[i + 1], outline);
        }
        // Main jacket ring
        px(img, 5, 6, hi);
        px(img, 6, 6, hi);
        px(img, 7, 6, hi);
        px(img, 8, 6, base);
        px(img, 4, 7, hi);
        px(img, 4, 8, base);
        px(img, 4, 9, base);
        px(img, 4, 10, lo);
        px(img, 9, 7, base);
        px(img, 9, 8, base);
        px(img, 9, 9, lo);
        px(img, 9, 10, lo);
        px(img, 5, 11, lo);
        px(img, 6, 11, lo);
        px(img, 7, 11, lo);
        px(img, 8, 11, lo);
        if (thick) {
            px(img, 5, 7, base);
            px(img, 8, 7, lo);
            px(img, 5, 10, hi);
            px(img, 8, 10, base);
            px(img, 6, 10, base);
            px(img, 7, 10, lo);
        }
        // Velcro cable tie strap holding coil on the left side
        px(img, 2, 9, BOOT_DARK);
        px(img, 3, 9, BOOT_MID);
        px(img, 4, 9, BOOT_DARK);
        px(img, 5, 9, BOOT_MID);
    }

    private static BufferedImage drawRj45Coil(int base, int hi, int lo, int outline, int collarColor, boolean shielded) {
        BufferedImage img = blank();
        drawCoilLoop(img, base, hi, lo, outline, shielded);
        // Lead tail rising to upper-right RJ45 plug
        px(img, 9, 6, base);
        px(img, 10, 5, hi);
        px(img, 11, 5, lo);
        // Snagless boot
        px(img, 10, 4, BOOT_DARK);
        px(img, 11, 4, BOOT_MID);
        // RJ45 body & metal shield/clear clip
        rect(img, 11, 2, 3, 2, shielded ? SHELL_MID : CLEAR_PLASTIC);
        px(img, 11, 2, collarColor);
        px(img, 12, 1, GOLD_PIN);
        px(img, 13, 1, GOLD_PIN);
        px(img, 14, 2, SHELL_DARK);
        px(img, 14, 3, SHELL_DARK);
        if (shielded) {
            px(img, 6, 13, SHELL_LIGHT);
            px(img, 7, 13, SHELL_MID);
        }
        return img;
    }

    private static BufferedImage drawDacSfpCoil(int base, int hi, int lo, int outline) {
        BufferedImage img = blank();
        drawCoilLoop(img, base, hi, lo, outline, true);
        // Braided metallic sheen flecks along dark twinax jacket
        px(img, 5, 6, SHELL_MID);
        px(img, 7, 6, SHELL_DARK);
        px(img, 9, 8, SHELL_MID);
        px(img, 6, 11, SHELL_DARK);
        // Lead to SFP28 transceiver
        px(img, 10, 5, SHELL_DARK);
        px(img, 10, 6, base);
        // Metallic SFP28 housing + crimson/silver pull bail
        rect(img, 11, 2, 3, 4, SHELL_MID);
        px(img, 11, 2, SHELL_LIGHT);
        px(img, 12, 2, SHELL_LIGHT);
        px(img, 13, 5, SHELL_DARK);
        px(img, 12, 1, GOLD_PIN);
        px(img, 13, 1, GOLD_PIN);
        px(img, 10, 3, 0xFFEF4444); // pull tab
        px(img, 10, 4, 0xFFB91C1C);
        return img;
    }

    private static BufferedImage drawFiberLcCoil(int base, int hi, int lo, int outline, int bootAccent) {
        BufferedImage img = blank();
        drawCoilLoop(img, base, hi, lo, outline, false);
        // Slim lead rising to duplex LC connector
        px(img, 9, 5, hi);
        px(img, 10, 4, base);
        // Strain boot
        px(img, 11, 4, bootAccent);
        px(img, 11, 5, lo);
        // Duplex LC clip & white ceramic ferrules
        rect(img, 11, 2, 3, 2, SHELL_LIGHT);
        px(img, 12, 3, SHELL_DARK);
        px(img, 12, 1, FERRULE_WHITE);
        px(img, 14, 1, FERRULE_WHITE);
        px(img, 14, 2, SHELL_MID);
        px(img, 10, 2, bootAccent);
        return img;
    }

    private static BufferedImage drawMpoTrunkCoil(int base, int hi, int lo, int outline) {
        BufferedImage img = blank();
        drawCoilLoop(img, base, hi, lo, outline, true);
        // Wide trunk lead
        px(img, 9, 5, hi);
        px(img, 10, 5, lo);
        px(img, 10, 6, outline);
        // Wide MPO-16 housing with twin alignment pins
        rect(img, 10, 2, 5, 3, base);
        px(img, 10, 2, hi);
        px(img, 11, 2, hi);
        px(img, 12, 2, hi);
        px(img, 13, 2, lo);
        px(img, 14, 2, outline);
        px(img, 10, 4, outline);
        px(img, 14, 4, outline);
        // Ferrule window & twin stainless guide pins
        px(img, 11, 1, SHELL_LIGHT);
        px(img, 12, 1, BOOT_DARK);
        px(img, 13, 1, SHELL_LIGHT);
        px(img, 14, 3, SHELL_MID);
        return img;
    }

    private static BufferedImage drawOsfpCoil(int base, int hi, int lo, int outline) {
        BufferedImage img = blank();
        drawCoilLoop(img, base, hi, lo, outline, true);
        // Thick twin-jacket lead
        px(img, 9, 6, hi);
        px(img, 10, 6, lo);
        px(img, 10, 5, base);
        // Chunky OSFP finned heatsink transceiver shell
        rect(img, 11, 1, 4, 5, SHELL_MID);
        px(img, 11, 1, SHELL_LIGHT);
        px(img, 13, 1, SHELL_LIGHT);
        px(img, 11, 2, SHELL_DARK);
        px(img, 13, 2, SHELL_DARK);
        px(img, 11, 3, SHELL_LIGHT);
        px(img, 13, 3, SHELL_LIGHT);
        px(img, 14, 5, SHELL_DARK);
        // Pink optical strain-relief collar + bail
        px(img, 11, 5, base);
        px(img, 12, 5, hi);
        px(img, 10, 2, hi);
        px(img, 10, 3, base);
        return img;
    }

    private static BufferedImage drawPowerAcCoil(int base, int hi, int lo, int outline) {
        BufferedImage img = blank();
        drawCoilLoop(img, base, hi, lo, outline, true);
        // Heavy power cord lead
        px(img, 9, 5, base);
        px(img, 10, 5, lo);
        // Molded dark IEC/Schuko AC plug head
        rect(img, 10, 2, 4, 4, BOOT_DARK);
        px(img, 11, 2, BOOT_MID);
        px(img, 12, 2, BOOT_MID);
        px(img, 11, 3, base); // red safety stripe
        px(img, 12, 3, hi);
        // Two solid brass prongs
        px(img, 11, 1, GOLD_PIN);
        px(img, 13, 1, GOLD_PIN);
        px(img, 14, 3, BOOT_MID);
        px(img, 14, 4, BOOT_DARK);
        return img;
    }

    private static BufferedImage drawPowerDcCoil(int base, int hi, int lo, int outline) {
        BufferedImage img = blank();
        drawCoilLoop(img, base, hi, lo, outline, true);
        // Dual DC feed lead
        px(img, 9, 5, hi);
        px(img, 10, 5, COPPER_TERMINAL);
        // Polarized 2-pin DC lug housing
        rect(img, 10, 2, 4, 3, BOOT_DARK);
        px(img, 10, 2, base);
        px(img, 11, 2, hi);
        px(img, 12, 2, BOOT_MID);
        px(img, 13, 2, BOOT_MID);
        // Exposed tinned copper / silver ring lugs
        px(img, 11, 1, COPPER_TERMINAL);
        px(img, 13, 1, SHELL_LIGHT);
        px(img, 10, 4, lo);
        px(img, 13, 4, SHELL_DARK);
        return img;
    }

    private static BufferedImage blank() {
        return new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
    }

    private static void px(BufferedImage img, int x, int y, int argb) {
        if (x >= 0 && x < 16 && y >= 0 && y < 16) {
            img.setRGB(x, y, argb);
        }
    }

    private static void rect(BufferedImage img, int x, int y, int w, int h, int argb) {
        for (int dy = 0; dy < h; dy++) {
            for (int dx = 0; dx < w; dx++) {
                px(img, x + dx, y + dy, argb);
            }
        }
    }

    private static int brighten(int rgb, float amount) {
        int r = (rgb >>> 16) & 0xFF;
        int g = (rgb >>> 8) & 0xFF;
        int b = rgb & 0xFF;
        r = Math.min(255, Math.round(r + (255 - r) * amount));
        g = Math.min(255, Math.round(g + (255 - g) * amount));
        b = Math.min(255, Math.round(b + (255 - b) * amount));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static int darken(int rgb, float factor) {
        int r = Math.max(0, Math.round(((rgb >>> 16) & 0xFF) * factor));
        int g = Math.max(0, Math.round(((rgb >>> 8) & 0xFF) * factor));
        int b = Math.max(0, Math.round((rgb & 0xFF) * factor));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
