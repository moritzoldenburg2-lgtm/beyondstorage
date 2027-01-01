package de.mts.beyondstorage.neoforge.datagen.texture;

import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;

/**
 * Pure Java {@link BufferedImage} generator for Beyond Storage's branded 3D switch and router
 * item textures ({@code 16x16}) and dynamic {@code server_rack} atlas columns
 * ({@code COL6: x=194..222} and {@code COL7: x=226..254} inside the {@code 256x128}
 * {@code rack_modules.png} / {@code rack_modules_emissive.png} atlases).
 *
 * <p>Strictly leaves {@code x=0..191} untouched so all existing server, bezel, cooling, and
 * power UVs remain bit-identical.
 */
public final class Switch3dTextureDrawer {
    public static final byte STYLE_LEGACY = 0;
    public static final byte STYLE_UNIFLUX = 1;
    public static final byte STYLE_ARUBIX = 2;
    public static final byte STYLE_HPEON = 3;
    public static final byte STYLE_NETVEAR = 4;
    public static final byte STYLE_CISCORE = 5;
    public static final byte STYLE_ARISTIX = 6;
    public static final byte STYLE_JUNIPEX = 7;
    public static final byte STYLE_GENERIC = 8;

    // Atlas column X origins (active width 28 px, 2 px left/right mipmap padding).
    // COL6 footprint with padding: x = 192..223. COL7 footprint with padding: x = 224..255.
    public static final int COL6_X = 194;
    public static final int COL7_X = 226;
    public static final int STRIP_W = 28;

    // COL6 1U strips (h = 2 px, 1 px top/bottom pad -> stride 4 px). Indexed by (style - 1) in 0..7.
    public static final int[] COL6_1U_Y = {1, 5, 9, 13, 17, 21, 25, 29};
    // COL6 2U strips (h = 4 px, 1 px top/bottom pad -> stride 6 px).
    public static final int[] COL6_2U_Y = {36, 42, 48, 54, 60, 66};
    // COL7 4U strips (h = 8 px, 1 px top/bottom pad -> stride 10 px).
    public static final int[] COL7_4U_Y = {2, 12, 22, 32};
    // COL7 8U strips (h = 16 px, 1 px top/bottom pad -> stride 18 px).
    public static final int[] COL7_8U_Y = {44, 62, 80, 98};

    // Shared industrial palette constants.
    private static final int VOID_DARK = 0xFF0B0E14;
    private static final int PANEL_DARK = 0xFF141821;
    private static final int STEEL = 0xFF3B4454;
    private static final int STEEL_LIGHT = 0xFF64748B;
    private static final int SILVER_BRIGHT = 0xFFCBD5E1;
    private static final int GOLD = 0xFFD4A745;
    private static final int LED_CYAN = 0xFF22D3EE;
    private static final int LED_EMERALD = 0xFF10B981;
    private static final int LED_AMBER = 0xFFF59E0B;
    private static final int LED_ORANGE = 0xFFF97316;
    private static final int LED_TEAL = 0xFF14B8A6;
    private static final int LED_BLUE = 0xFF3B82F6;
    private static final int LED_ROSE = 0xFFF43F5E;
    private static final int LED_VIOLET = 0xFFA855F7;

    private record BrandPalette(
            int body,
            int bodyDark,
            int bodyLight,
            int accent,
            int secondaryLed,
            int portCage,
            int earColor,
            boolean silverOptics,
            boolean hasOled
    ) {
    }

    private Switch3dTextureDrawer() {
    }

    /**
     * Resolves the rack/3D brand visual style id from an item id or bare registry path.
     *
     * @return {@code 0} for legacy switches/routers, or {@code 1..8} for catalog brands
     */
    public static byte resolveBrandStyle(@Nullable String itemIdOrPath) {
        if (itemIdOrPath == null || itemIdOrPath.isBlank()) {
            return STYLE_LEGACY;
        }
        int colon = itemIdOrPath.indexOf(':');
        String path = (colon >= 0) ? itemIdOrPath.substring(colon + 1) : itemIdOrPath;
        if (path.startsWith("switch_a_") || path.startsWith("switch_b_") || "router_module".equals(path)) {
            return STYLE_LEGACY;
        }
        if (path.startsWith("sw_uniflux_") || path.startsWith("rtr_uniflux_") || path.contains("uniflux")) {
            return STYLE_UNIFLUX;
        }
        if (path.startsWith("sw_arubix_") || path.startsWith("rtr_arubix_") || path.contains("arubix")) {
            return STYLE_ARUBIX;
        }
        if (path.startsWith("sw_hpeon_") || path.startsWith("rtr_hpeon_") || path.contains("hpeon")) {
            return STYLE_HPEON;
        }
        if (path.startsWith("sw_netvear_") || path.startsWith("rtr_netvear_") || path.contains("netvear")) {
            return STYLE_NETVEAR;
        }
        if (path.startsWith("sw_ciscore_") || path.startsWith("rtr_ciscore_") || path.contains("ciscore")) {
            return STYLE_CISCORE;
        }
        if (path.startsWith("sw_aristix_") || path.startsWith("rtr_aristix_") || path.contains("aristix")) {
            return STYLE_ARISTIX;
        }
        if (path.startsWith("rtr_junipex_") || path.startsWith("sw_junipex_") || path.contains("junipex")) {
            return STYLE_JUNIPEX;
        }
        return STYLE_GENERIC;
    }

    /**
     * Generates a {@code 16x16} ARGB PNG matching {@code ModModelProvider}'s 3D switch/router
     * template UV layout: {@code y=0..9} top/bottom lid & louvers, {@code y=10..12} front
     * faceplate & port banks, {@code y=13..15} rear PSU/exhaust vents & flanks.
     */
    public static BufferedImage drawSwitch3dItemTexture(
            String itemId,
            int heightU,
            int portsProvided,
            int variantSeed
    ) {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        byte style = resolveBrandStyle(itemId);
        int hash = mixHash(itemId, variantSeed, heightU, portsProvided);
        boolean isRouter = itemId.startsWith("rtr_") || itemId.startsWith("router_");
        boolean isCompact = !isRouter && heightU <= 1 && portsProvided <= 8;
        boolean highSpeedOptical = isOpticalSku(itemId);
        boolean isPoe = itemId.contains("poe") || ((hash & 0x04) != 0 && !highSpeedOptical && !isRouter);

        BrandPalette pal = paletteForStyle(style, itemId, isRouter);

        // -----------------------------------------------------------------
        // Y=0..9: Top/bottom brushed chassis lid, louvers, rivets, brand stripe
        // -----------------------------------------------------------------
        fillRect(img, 0, 0, 16, 10, pal.body);
        fillRect(img, 0, 0, 16, 1, pal.bodyLight);
        fillRect(img, 0, 9, 16, 1, pal.bodyDark);

        int louverPattern = Math.abs(hash) % 3;
        if (louverPattern == 0) {
            for (int y = 2; y <= 7; y += 2) {
                fillRect(img, 2, y, 12, 1, pal.bodyDark);
            }
        } else if (louverPattern == 1) {
            for (int x = 3; x <= 12; x += 2) {
                fillRect(img, x, 2, 1, 6, pal.bodyDark);
            }
        } else {
            fillRect(img, 2, 2, 5, 6, pal.bodyDark);
            fillRect(img, 9, 2, 5, 6, pal.bodyDark);
            for (int y = 3; y <= 6; y += 2) {
                fillRect(img, 3, y, 3, 1, pal.body);
                fillRect(img, 10, y, 3, 1, pal.body);
            }
        }

        // Brand lid accent stripe (varied position/width per model).
        int stripeY = (heightU >= 4) ? 5 : 4;
        int stripeW = isCompact ? 6 : (8 + (Math.abs(hash >>> 4) % 5));
        int stripeX = (16 - stripeW) / 2;
        fillRect(img, stripeX, stripeY, stripeW, 1, pal.accent);
        if (heightU >= 4) {
            fillRect(img, stripeX, stripeY - 2, stripeW, 1, pal.secondaryLed);
        } else if (style == STYLE_UNIFLUX) {
            // Subtle brushed aluminum sheen across top lid.
            fillRect(img, 1, 1, 14, 1, 0xFFE2E8F0);
        }

        // Corner chassis screws / rivets.
        int rivet = (style == STYLE_UNIFLUX) ? STEEL_LIGHT : SILVER_BRIGHT;
        setPx(img, 1, 1, rivet);
        setPx(img, 14, 1, rivet);
        setPx(img, 1, 8, pal.portCage);
        setPx(img, 14, 8, pal.portCage);

        // -----------------------------------------------------------------
        // Y=10..12: Front faceplate (brand colors, port banks, OLED, linecards)
        // -----------------------------------------------------------------
        fillRect(img, 0, 10, 16, 3, pal.body);
        if (!isCompact) {
            // Rack ears on left and right edges.
            fillRect(img, 0, 10, 1, 3, pal.earColor);
            fillRect(img, 15, 10, 1, 3, pal.earColor);
            setPx(img, 0, 11, VOID_DARK);
            setPx(img, 15, 11, VOID_DARK);
        } else {
            // Compact desktop chamfer bezel.
            fillRect(img, 0, 10, 16, 1, pal.bodyLight);
            fillRect(img, 0, 12, 16, 1, pal.bodyDark);
            setPx(img, 0, 10, pal.earColor);
            setPx(img, 15, 10, pal.earColor);
        }

        // Left signature accent stripe / OLED badge.
        if (pal.hasOled) {
            fillRect(img, 1, 10, 2, 3, VOID_DARK);
            setPx(img, 1, 11, pal.accent);
            setPx(img, 2, 11, LED_CYAN);
            setPx(img, 1, 10, pal.portCage);
        } else if (style == STYLE_JUNIPEX) {
            fillRect(img, 1, 10, 1, 3, SILVER_BRIGHT);
            setPx(img, 2, 10, LED_EMERALD);
            setPx(img, 2, 12, LED_AMBER);
        } else {
            fillRect(img, 1, 10, 1, 3, pal.accent);
        }

        if (heightU >= 8) {
            // Modular 8U core router front: dual supervisor blades + linecard bays + optical bank.
            fillRect(img, 2, 10, 12, 3, pal.bodyDark);
            fillRect(img, 2, 10, 2, 3, pal.portCage);
            setPx(img, 2, 11, pal.accent);
            setPx(img, 3, 11, LED_EMERALD);
            for (int bx = 5; bx <= 12; bx += 2) {
                fillRect(img, bx, 10, 1, 3, pal.portCage);
                setPx(img, bx, 10, VOID_DARK);
                setPx(img, bx, 11, ((bx + hash) & 1) == 0 ? pal.accent : pal.secondaryLed);
                setPx(img, bx, 12, VOID_DARK);
            }
            setPx(img, 14, 10, LED_EMERALD);
            setPx(img, 14, 11, pal.accent);
            setPx(img, 14, 12, pal.secondaryLed);
        } else if (heightU >= 4) {
            // 4U chassis switch / core router: split linecards + center handle bar.
            fillRect(img, 2, 10, 12, 3, pal.bodyDark);
            fillRect(img, 2, 10, 5, 3, VOID_DARK);
            fillRect(img, 9, 10, 5, 3, VOID_DARK);
            fillRect(img, 7, 10, 2, 3, pal.portCage);
            for (int x = 3; x <= 6; x++) {
                setPx(img, x, 11, pal.silverOptics ? SILVER_BRIGHT : pal.accent);
                setPx(img, x, 12, ((x + hash) & 1) == 0 ? pal.secondaryLed : LED_EMERALD);
            }
            for (int x = 9; x <= 13; x++) {
                setPx(img, x, 10, pal.silverOptics ? opticColorAt(x + hash) : pal.accent);
                setPx(img, x, 12, pal.secondaryLed);
            }
            setPx(img, 14, 10, pal.accent);
            setPx(img, 14, 12, LED_EMERALD);
        } else if (highSpeedOptical || style == STYLE_ARISTIX) {
            // High-density SFP/QSFP/OSFP optical cages.
            int cageCount = (portsProvided >= 32) ? 4 : 3;
            int startX = pal.hasOled ? 4 : 3;
            int step = (cageCount >= 4) ? 3 : 4;
            for (int c = 0; c < cageCount; c++) {
                int cx = startX + c * step;
                if (cx + 1 >= 14) {
                    break;
                }
                fillRect(img, cx, 10, 2, 3, VOID_DARK);
                int cageRim = pal.silverOptics ? SILVER_BRIGHT : pal.portCage;
                setPx(img, cx, 10, cageRim);
                int optic = pal.silverOptics ? opticColorAt(c + hash) : pal.accent;
                setPx(img, cx + 1, 11, optic);
                setPx(img, cx, 12, (c % 2 == 0) ? pal.secondaryLed : LED_CYAN);
            }
            setPx(img, 14, 10, LED_EMERALD);
            setPx(img, 14, 11, pal.accent);
        } else if (isRouter) {
            // 1U/2U router: WAN amber/console left, brushed center divider, LAN/SFP right.
            fillRect(img, 2, 10, 3, 3, VOID_DARK);
            setPx(img, 3, 11, LED_AMBER);
            fillRect(img, 6, 10, 3, 3, pal.portCage);
            fillRect(img, 6, 10, 3, 1, pal.bodyLight);
            setPx(img, 7, 11, pal.accent);
            fillRect(img, 10, 10, 4, 3, VOID_DARK);
            setPx(img, 11, 11, pal.accent);
            setPx(img, 12, 11, pal.secondaryLed);
            setPx(img, 14, 10, LED_EMERALD);
            setPx(img, 14, 12, LED_CYAN);
        } else {
            // RJ45 access/PoE/aggregation switch faceplate.
            int startX = pal.hasOled ? 4 : 3;
            int portBanks = isCompact ? Math.max(2, Math.min(4, portsProvided / 2))
                    : (portsProvided >= 48 ? 5 : 4);
            int x = startX;
            for (int b = 0; b < portBanks && x < 11; b++) {
                setPx(img, x, 10, VOID_DARK);
                setPx(img, x, 12, VOID_DARK);
                int ledTop = isPoe && ((b + hash) & 1) == 0 ? LED_AMBER : LED_EMERALD;
                setPx(img, x, 11, ledTop);
                if (x + 1 < 12) {
                    setPx(img, x + 1, 10, pal.bodyDark);
                    setPx(img, x + 1, 11, ((b + hash) & 2) == 0 ? GOLD : pal.bodyDark);
                    setPx(img, x + 1, 12, pal.bodyDark);
                }
                x += 2;
            }
            // Right uplink SFP+ cage(s).
            fillRect(img, 12, 10, 2, 3, VOID_DARK);
            setPx(img, 12, 11, pal.accent);
            setPx(img, 13, 11, pal.secondaryLed);
            setPx(img, 14, 10, LED_EMERALD);
            setPx(img, 14, 12, pal.accent);
        }

        // -----------------------------------------------------------------
        // Y=13..15: Rear PSU/exhaust vents & side flanks
        // -----------------------------------------------------------------
        fillRect(img, 0, 13, 16, 3, pal.bodyDark);
        fillRect(img, 0, 13, 16, 1, pal.body);
        fillRect(img, 0, 15, 16, 1, VOID_DARK);
        int ventOffset = (hash & 1);
        for (int x = 1 + ventOffset; x <= 11; x += 2) {
            setPx(img, x, 14, VOID_DARK);
        }
        // Rear PSU inlet block on right side of back panel.
        fillRect(img, 12, 13, 3, 2, PANEL_DARK);
        setPx(img, 13, 14, (heightU >= 4) ? LED_AMBER : pal.portCage);
        if (heightU >= 2) {
            setPx(img, 14, 14, LED_EMERALD);
        }
        return img;
    }

    /**
     * Draws all new branded {@code 1U}, {@code 2U}, {@code 4U}, and {@code 8U} switch/router
     * strips strictly inside {@code COL6} ({@code x=194..222}) and {@code COL7}
     * ({@code x=226..254}) of the paired {@code 256x128} rack module atlases.
     */
    public static void drawRackAtlasColumns(BufferedImage base, BufferedImage emissive) {
        // -----------------------------------------------------------------
        // COL6 (x=194..222): 8 distinct 1U strips (2 px high)
        // -----------------------------------------------------------------
        byte[] styles1u = {
                STYLE_UNIFLUX, STYLE_ARUBIX, STYLE_HPEON, STYLE_NETVEAR,
                STYLE_CISCORE, STYLE_ARISTIX, STYLE_JUNIPEX, STYLE_GENERIC
        };
        for (int i = 0; i < styles1u.length; i++) {
            int y = COL6_1U_Y[i];
            drawAtlasSwitch1u(base, emissive, COL6_X, y, STRIP_W, 2, styles1u[i]);
            padStripPair(base, emissive, COL6_X, y, STRIP_W, 2);
        }

        // -----------------------------------------------------------------
        // COL6 (x=194..222): 6 distinct 2U strips (4 px high)
        // -----------------------------------------------------------------
        byte[] styles2u = {
                STYLE_UNIFLUX, STYLE_ARUBIX, STYLE_HPEON,
                STYLE_NETVEAR, STYLE_CISCORE, STYLE_ARISTIX
        };
        for (int i = 0; i < styles2u.length; i++) {
            int y = COL6_2U_Y[i];
            drawAtlasSwitch2u(base, emissive, COL6_X, y, STRIP_W, 4, styles2u[i]);
            padStripPair(base, emissive, COL6_X, y, STRIP_W, 4);
        }

        // -----------------------------------------------------------------
        // COL7 (x=226..254): 4 distinct 4U strips (8 px high)
        // -----------------------------------------------------------------
        byte[] styles4u = {
                STYLE_ARUBIX, STYLE_HPEON, STYLE_ARISTIX, STYLE_GENERIC
        };
        for (int i = 0; i < styles4u.length; i++) {
            int y = COL7_4U_Y[i];
            drawAtlasRouter4u(base, emissive, COL7_X, y, STRIP_W, 8, styles4u[i]);
            padStripPair(base, emissive, COL7_X, y, STRIP_W, 8);
        }

        // -----------------------------------------------------------------
        // COL7 (x=226..254): 4 distinct 8U modular core router strips (16 px high)
        // ARUBIX CX8400, HPEON FF12908, CISCORE 8808, JUNIPEX PTX10008
        // -----------------------------------------------------------------
        byte[] styles8u = {
                STYLE_ARUBIX, STYLE_HPEON, STYLE_CISCORE, STYLE_JUNIPEX
        };
        for (int i = 0; i < styles8u.length; i++) {
            int y = COL7_8U_Y[i];
            drawAtlasRouter8u(base, emissive, COL7_X, y, STRIP_W, 16, styles8u[i]);
            padStripPair(base, emissive, COL7_X, y, STRIP_W, 16);
        }
    }

    private static void drawAtlasSwitch1u(
            BufferedImage base,
            BufferedImage emissive,
            int x0, int y0, int w, int h,
            byte style
    ) {
        BrandPalette pal = paletteForStyle(style, "", style == STYLE_JUNIPEX);
        fillRectAny(base, x0, y0, w, h, pal.body);
        fillRectAny(base, x0, y0, 1, h, pal.earColor);
        fillRectAny(base, x0 + w - 1, y0, 1, h, pal.earColor);

        if (pal.hasOled) {
            fillRectAny(base, x0 + 1, y0, 3, h, VOID_DARK);
            setPxBoth(base, emissive, x0 + 2, y0, LED_CYAN);
            setPxBoth(base, emissive, x0 + 2, y0 + 1, 0xFF06B6D4);
        } else {
            fillRectAny(base, x0 + 1, y0, 1, h, pal.accent);
            setPxBoth(base, emissive, x0 + 1, y0, pal.accent);
        }

        if (style == STYLE_ARISTIX) {
            for (int x = 3; x <= 23; x += 3) {
                fillRectAny(base, x0 + x, y0, 2, h, VOID_DARK);
                setPxAny(base, x0 + x, y0, SILVER_BRIGHT);
                setPxBoth(base, emissive, x0 + x + 1, y0 + 1, opticColorAt(x));
            }
        } else if (style == STYLE_JUNIPEX) {
            fillRectAny(base, x0 + 2, y0, 1, h, SILVER_BRIGHT);
            for (int x = 4; x <= 22; x += 3) {
                fillRectAny(base, x0 + x, y0, 2, h, VOID_DARK);
                setPxBoth(base, emissive, x0 + x, y0, (x % 6 == 4) ? LED_EMERALD : LED_AMBER);
            }
        } else {
            int startX = pal.hasOled ? 5 : 3;
            for (int x = startX; x <= 21; x += 2) {
                setPxAny(base, x0 + x, y0, VOID_DARK);
                setPxAny(base, x0 + x, y0 + 1, VOID_DARK);
                setPxAny(base, x0 + x + 1, y0, pal.bodyDark);
                setPxAny(base, x0 + x + 1, y0 + 1, (x % 4 == 1) ? GOLD : pal.bodyDark);
                if (x % 4 == 1) {
                    setPxBoth(base, emissive, x0 + x, y0, pal.accent);
                }
            }
            // Right SFP+ uplink pair.
            fillRectAny(base, x0 + 23, y0, 2, h, VOID_DARK);
            setPxBoth(base, emissive, x0 + 23, y0, pal.secondaryLed);
            setPxBoth(base, emissive, x0 + 24, y0 + 1, LED_CYAN);
        }
        // Dark status LED cavity reserved at local x=26..27 for live overlay.
        fillRectAny(base, x0 + 26, y0, 2, h, VOID_DARK);
    }

    private static void drawAtlasSwitch2u(
            BufferedImage base,
            BufferedImage emissive,
            int x0, int y0, int w, int h,
            byte style
    ) {
        BrandPalette pal = paletteForStyle(style, "", false);
        fillRectAny(base, x0, y0, w, h, pal.body);
        fillRectAny(base, x0, y0, w, 1, pal.bodyLight);
        fillRectAny(base, x0, y0 + h - 1, w, 1, pal.bodyDark);
        fillRectAny(base, x0, y0, 1, h, pal.earColor);
        fillRectAny(base, x0 + w - 1, y0, 1, h, pal.earColor);

        if (pal.hasOled) {
            fillRectAny(base, x0 + 1, y0 + 1, 4, 2, VOID_DARK);
            fillRectAny(base, x0 + 2, y0 + 1, 2, 1, LED_CYAN);
            fillRectAny(emissive, x0 + 2, y0 + 1, 2, 1, LED_CYAN);
        } else {
            fillRectAny(base, x0 + 1, y0, 1, h, pal.accent);
            setPxBoth(base, emissive, x0 + 1, y0 + 1, pal.accent);
        }

        int startX = pal.hasOled ? 6 : 3;
        if (style == STYLE_ARISTIX) {
            for (int x = startX; x <= 23; x += 3) {
                fillRectAny(base, x0 + x, y0 + 1, 2, 2, VOID_DARK);
                setPxAny(base, x0 + x, y0, SILVER_BRIGHT);
                setPxBoth(base, emissive, x0 + x + 1, y0 + 1, opticColorAt(x));
                setPxBoth(base, emissive, x0 + x, y0 + 2, opticColorAt(x + 1));
            }
        } else {
            for (int row = 1; row <= 2; row++) {
                for (int x = startX; x <= 20; x += 2) {
                    setPxAny(base, x0 + x, y0 + row, VOID_DARK);
                    setPxAny(base, x0 + x + 1, y0 + row, pal.bodyDark);
                    if ((x + row) % 4 == 0) {
                        setPxBoth(base, emissive, x0 + x, y0 + row, (row == 1) ? pal.accent : pal.secondaryLed);
                    }
                }
            }
            // Quad uplink cages.
            fillRectAny(base, x0 + 22, y0 + 1, 3, 2, VOID_DARK);
            setPxBoth(base, emissive, x0 + 22, y0 + 1, LED_CYAN);
            setPxBoth(base, emissive, x0 + 24, y0 + 2, pal.secondaryLed);
        }
        fillRectAny(base, x0 + 26, y0, 2, Math.min(2, h), VOID_DARK);
    }

    private static void drawAtlasRouter4u(
            BufferedImage base,
            BufferedImage emissive,
            int x0, int y0, int w, int h,
            byte style
    ) {
        BrandPalette pal = paletteForStyle(style, "", true);
        fillRectAny(base, x0, y0, w, h, pal.body);
        fillRectAny(base, x0, y0, w, 1, pal.bodyLight);
        fillRectAny(base, x0, y0 + h - 1, w, 1, VOID_DARK);
        fillRectAny(base, x0, y0, 1, h, pal.earColor);
        fillRectAny(base, x0 + w - 1, y0, 1, h, pal.earColor);
        fillRectAny(base, x0 + 1, y0 + 1, 1, h - 2, pal.accent);

        // Two horizontal linecard bays + recessed fan grille row.
        for (int bay = 0; bay < 2; bay++) {
            int by = y0 + 1 + bay * 3;
            fillRectAny(base, x0 + 3, by, 21, 2, VOID_DARK);
            fillRectAny(base, x0 + 3, by, 1, 2, pal.portCage);
            fillRectAny(base, x0 + 23, by, 1, 2, pal.portCage);
            for (int x = 5; x <= 21; x += 2) {
                int led = pal.silverOptics ? opticColorAt(x + bay) : ((x % 4 == 1) ? pal.accent : pal.secondaryLed);
                setPxAny(base, x0 + x, by, pal.silverOptics ? SILVER_BRIGHT : pal.portCage);
                setPxBoth(base, emissive, x0 + x, by + 1, led);
            }
        }
        // Bottom fan/exhaust bar.
        fillRectAny(base, x0 + 3, y0 + 6, 21, 1, PANEL_DARK);
        for (int x = 4; x <= 22; x += 2) {
            setPxAny(base, x0 + x, y0 + 6, VOID_DARK);
        }
        setPxBoth(base, emissive, x0 + 25, y0 + 1, pal.accent);
        setPxBoth(base, emissive, x0 + 25, y0 + 4, LED_EMERALD);
        fillRectAny(base, x0 + 26, y0, 2, 2, VOID_DARK);
    }

    private static void drawAtlasRouter8u(
            BufferedImage base,
            BufferedImage emissive,
            int x0, int y0, int w, int h,
            byte style
    ) {
        BrandPalette pal = paletteForStyle(style, "", true);
        fillRectAny(base, x0, y0, w, h, pal.body);
        fillRectAny(base, x0, y0, w, 1, pal.bodyLight);
        fillRectAny(base, x0, y0 + h - 1, w, 1, VOID_DARK);
        fillRectAny(base, x0, y0, 1, h, pal.earColor);
        fillRectAny(base, x0 + w - 1, y0, 1, h, pal.earColor);
        fillRectAny(base, x0 + 1, y0 + 1, 1, h - 2, pal.accent);

        // Top dual supervisor blade bay (y = 1..3).
        fillRectAny(base, x0 + 3, y0 + 1, 10, 2, pal.portCage);
        fillRectAny(base, x0 + 14, y0 + 1, 10, 2, pal.portCage);
        fillRectAny(base, x0 + 4, y0 + 2, 8, 1, PANEL_DARK);
        fillRectAny(base, x0 + 15, y0 + 2, 8, 1, PANEL_DARK);
        setPxBoth(base, emissive, x0 + 4, y0 + 1, LED_EMERALD);
        setPxBoth(base, emissive, x0 + 6, y0 + 1, pal.accent);
        setPxBoth(base, emissive, x0 + 15, y0 + 1, LED_EMERALD);
        setPxBoth(base, emissive, x0 + 17, y0 + 1, pal.secondaryLed);

        // 4 horizontal high-density optical linecard slots (y = 4..12, each 2 px + 1 px seam).
        for (int slot = 0; slot < 4; slot++) {
            int sy = y0 + 4 + slot * 2;
            fillRectAny(base, x0 + 3, sy, 21, 2, VOID_DARK);
            fillRectAny(base, x0 + 3, sy, 1, 2, SILVER_BRIGHT);
            fillRectAny(base, x0 + 23, sy, 1, 2, SILVER_BRIGHT);
            for (int x = 5; x <= 21; x += 2) {
                int led;
                if (style == STYLE_JUNIPEX) {
                    led = ((x + slot) % 3 == 0) ? LED_AMBER : LED_EMERALD;
                } else if (style == STYLE_CISCORE) {
                    led = ((x + slot) % 4 == 0) ? LED_AMBER : LED_CYAN;
                } else if (style == STYLE_HPEON) {
                    led = ((x + slot) % 3 == 0) ? LED_TEAL : LED_EMERALD;
                } else {
                    led = ((x + slot) % 3 == 0) ? pal.secondaryLed : pal.accent;
                }
                setPxAny(base, x0 + x, sy, pal.portCage);
                setPxBoth(base, emissive, x0 + x, sy + 1, led);
            }
        }

        // Bottom 3-px fan tray & dual redundant PSU status strip (y = 13..15).
        fillRectAny(base, x0 + 3, y0 + 12, 21, 3, PANEL_DARK);
        int[] fans = {4, 11, 18};
        for (int fx : fans) {
            fillRectAny(base, x0 + fx, y0 + 12, 5, 3, VOID_DARK);
            setPxAny(base, x0 + fx + 2, y0 + 13, STEEL_LIGHT);
            setPxAny(base, x0 + fx + 1, y0 + 12, STEEL);
            setPxAny(base, x0 + fx + 3, y0 + 14, STEEL);
        }
        setPxBoth(base, emissive, x0 + 25, y0 + 13, LED_EMERALD);
        setPxBoth(base, emissive, x0 + 26, y0 + 13, LED_EMERALD);
        setPxBoth(base, emissive, x0 + 25, y0 + 14, pal.accent);
        fillRectAny(base, x0 + 26, y0, 2, 2, VOID_DARK);
    }

    private static BrandPalette paletteForStyle(byte style, String itemId, boolean isRouter) {
        return switch (style) {
            case STYLE_UNIFLUX -> new BrandPalette(
                    0xFFCBD5E1, 0xFF94A3B8, 0xFFE2E8F0, LED_CYAN, LED_EMERALD, STEEL_LIGHT, 0xFFB8C4D4, false, true);
            case STYLE_ARUBIX -> new BrandPalette(
                    0xFF1E2229, 0xFF111318, 0xFF323844, LED_ORANGE, LED_AMBER, STEEL, STEEL_LIGHT, false, false);
            case STYLE_HPEON -> new BrandPalette(
                    0xFF334155, 0xFF1E293B, 0xFF475569, LED_TEAL, LED_EMERALD, STEEL_LIGHT, 0xFF64748B, false, false);
            case STYLE_NETVEAR -> new BrandPalette(
                    0xFF172554, 0xFF0F172A, 0xFF1E3A8A, LED_BLUE, LED_CYAN, 0xFF2563EB, STEEL_LIGHT, false, false);
            case STYLE_CISCORE -> new BrandPalette(
                    0xFF164E63, 0xFF0E3342, 0xFF155E75, LED_CYAN, LED_AMBER, STEEL_LIGHT, 0xFF64748B, false, false);
            case STYLE_ARISTIX -> new BrandPalette(
                    0xFF18181B, 0xFF09090B, 0xFF27272A, LED_CYAN, LED_ROSE, SILVER_BRIGHT, SILVER_BRIGHT, true, false);
            case STYLE_JUNIPEX -> new BrandPalette(
                    0xFF141821, 0xFF0B0E14, 0xFF252C3B, LED_EMERALD, LED_AMBER, SILVER_BRIGHT, SILVER_BRIGHT, false, false);
            default -> genericPalette(itemId, isRouter);
        };
    }

    private static BrandPalette genericPalette(String itemId, boolean isRouter) {
        int accent = LED_CYAN;
        int sec = LED_EMERALD;
        if (itemId.contains("800g")) {
            accent = LED_ROSE;
            sec = LED_VIOLET;
        } else if (itemId.contains("400g")) {
            accent = LED_AMBER;
            sec = LED_ORANGE;
        } else if (itemId.contains("100g")) {
            accent = LED_VIOLET;
            sec = LED_CYAN;
        } else if (itemId.contains("25g")) {
            accent = LED_BLUE;
            sec = LED_CYAN;
        } else if (isRouter) {
            accent = LED_AMBER;
            sec = LED_CYAN;
        }
        return new BrandPalette(
                0xFF232934, 0xFF151920, 0xFF3B4454, accent, sec, STEEL_LIGHT, STEEL_LIGHT,
                itemId.contains("spine_") || itemId.contains("400g") || itemId.contains("800g"), false);
    }

    private static boolean isOpticalSku(String itemId) {
        return itemId.contains("sfp")
                || itemId.contains("qsfp")
                || itemId.contains("osfp")
                || itemId.contains("agg")
                || itemId.contains("spine")
                || itemId.contains("leaf")
                || itemId.contains("100g")
                || itemId.contains("400g")
                || itemId.contains("800g")
                || itemId.contains("25g");
    }

    private static int opticColorAt(int index) {
        return switch (Math.floorMod(index, 3)) {
            case 0 -> LED_CYAN;
            case 1 -> LED_ROSE;
            default -> LED_VIOLET;
        };
    }

    private static int mixHash(String itemId, int variantSeed, int heightU, int portsProvided) {
        int h = itemId.hashCode() ^ (variantSeed * 0x9E3779B9) ^ (heightU * 31) ^ (portsProvided * 131);
        h ^= (h >>> 16);
        h *= 0x7FEB352D;
        h ^= (h >>> 15);
        return h;
    }

    private static void setPx(BufferedImage img, int x, int y, int color) {
        if (x >= 0 && x < img.getWidth() && y >= 0 && y < img.getHeight()) {
            img.setRGB(x, y, color);
        }
    }

    private static void setPxAny(BufferedImage img, int x, int y, int color) {
        setPx(img, x, y, color);
    }

    private static void setPxBoth(BufferedImage base, BufferedImage emissive, int x, int y, int color) {
        setPx(base, x, y, color);
        setPx(emissive, x, y, color);
    }

    private static void fillRect(BufferedImage img, int x, int y, int w, int h, int color) {
        fillRectAny(img, x, y, w, h, color);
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

    private static void padStrip(BufferedImage img, int x0, int y0, int w, int h) {
        int imgW = img.getWidth();
        int imgH = img.getHeight();
        int xEnd = x0 + w;
        int yEnd = y0 + h;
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
}
