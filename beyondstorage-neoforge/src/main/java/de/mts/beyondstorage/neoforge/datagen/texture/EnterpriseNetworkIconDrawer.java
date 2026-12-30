package de.mts.beyondstorage.neoforge.datagen.texture;

import de.mts.beyondstorage.core.controlplane.ApHardwareTier;

import java.awt.image.BufferedImage;
import java.util.Objects;

/**
 * Procedural 16x16 ARGB texture generator for enterprise wireless AP blocks and network tools:
 * <ul>
 *     <li>{@code network_patch_tool} (transparent silhouette)</li>
 *     <li>{@code wireless_network_terminal} (transparent silhouette)</li>
 *     <li>{@code ap_wifi6_1g / ap_wifi7_10g / ap_enterprise_25g} top and side housings (opaque)</li>
 *     <li>shared enterprise AP mounting plate bottom (opaque)</li>
 * </ul>
 * Self-contained with zero cross-imports to other classes in {@code datagen.texture}.
 */
public final class EnterpriseNetworkIconDrawer {
    private static final int TRANSPARENT = 0x00000000;

    // Shared industrial slate / aluminum palette
    private static final int VOID_DARK = 0xFF0A0D12;
    private static final int BG_DEEP = 0xFF10151E;
    private static final int SLATE_DARK = 0xFF1E2633;
    private static final int SLATE_MID = 0xFF2E3A4C;
    private static final int SLATE_LIGHT = 0xFF47566E;
    private static final int STEEL_MID = 0xFF7B899C;
    private static final int STEEL_BRIGHT = 0xFFAEBAC9;
    private static final int ALUMINUM = 0xFFD4DCE6;
    private static final int HIGHLIGHT = 0xFFF1F5F9;

    // Ceramic AP housing palette (bright matte off-white / light-slate)
    private static final int CERAMIC_EDGE = 0xFFB5BFCA;
    private static final int CERAMIC_SHADE = 0xFFCCD5DE;
    private static final int CERAMIC_MID = 0xFFDDE4EC;
    private static final int CERAMIC_BASE = 0xFFE8EDF3;
    private static final int CERAMIC_TOP = 0xFFF2F6FA;
    private static final int VENT_DARK = 0xFF5C6878;
    private static final int VENT_DEEP = 0xFF28313E;

    // Tool accents
    private static final int GRIP_DARK = 0xFF1F2730;
    private static final int GRIP_MID = 0xFF313D4B;
    private static final int GRIP_RIB = 0xFF445466;
    private static final int CYAN_GLOW = 0xFF22D3EE;
    private static final int CYAN_MID = 0xFF0891B2;
    private static final int CYAN_DARK = 0xFF0E4F61;
    private static final int GOLD_PIN = 0xFFE5B54A;
    private static final int GOLD_DARK = 0xFF9F7824;

    // Wireless terminal blue UI glow
    private static final int BLUE_DEEP = 0xFF172554;
    private static final int BLUE_MID = 0xFF2563EB;
    private static final int BLUE_BRIGHT = 0xFF3B82F6;
    private static final int BLUE_GLOW = 0xFF60A5FA;
    private static final int BLUE_SPEC = 0xFF93C5FD;
    private static final int ANTENNA_CAP = 0xFF38BDF8;

    // AP tier LED ring palettes
    private static final int WIFI6_CORE = 0xFF10B981;
    private static final int WIFI6_GLOW = 0xFF22D3EE;
    private static final int WIFI6_DIM = 0xFF0D8276;

    private static final int WIFI7_CORE = 0xFF2563EB;
    private static final int WIFI7_GLOW = 0xFF60A5FA;
    private static final int WIFI7_DIM = 0xFF1D4ED8;

    private static final int ENT_CORE = 0xFF9333EA;
    private static final int ENT_GLOW = 0xFFC084FC;
    private static final int ENT_GOLD = 0xFFD4A745;
    private static final int ENT_SLATE = 0xFF364152;

    private EnterpriseNetworkIconDrawer() {
    }

    /**
     * 16x16 RGBA industrial RJ45 crimper / patch tester with slate grip, cyan LCD screen,
     * and steel crimp jaw. All 4 corners are transparent with well over 24 transparent pixels.
     */
    public static BufferedImage drawNetworkPatchTool() {
        BufferedImage img = blank16();

        // Steel RJ45 crimp jaw at top (Y=1..4)
        fillRect(img, 5, 1, 6, 1, STEEL_BRIGHT);
        fillRect(img, 4, 2, 8, 2, STEEL_MID);
        fillRect(img, 5, 2, 6, 1, ALUMINUM);
        // Dark RJ45 recessed socket mouth with gold contact pins
        fillRect(img, 6, 2, 4, 2, VOID_DARK);
        setPixel(img, 6, 2, GOLD_PIN);
        setPixel(img, 7, 2, GOLD_DARK);
        setPixel(img, 8, 2, GOLD_PIN);
        setPixel(img, 9, 2, GOLD_PIN);
        // Jaw hinge neck
        fillRect(img, 5, 4, 6, 1, SLATE_LIGHT);
        setPixel(img, 5, 4, STEEL_BRIGHT);
        setPixel(img, 10, 4, STEEL_BRIGHT);

        // Main tester body housing (Y=5..10)
        fillRect(img, 4, 5, 8, 6, SLATE_DARK);
        strokeRect(img, 4, 5, 8, 6, SLATE_LIGHT);
        setPixel(img, 4, 5, STEEL_MID);
        setPixel(img, 11, 5, STEEL_MID);

        // Cyan LCD diagnostic screen
        fillRect(img, 5, 6, 6, 3, CYAN_DARK);
        fillRect(img, 6, 6, 4, 1, CYAN_GLOW);
        setPixel(img, 5, 7, CYAN_MID);
        setPixel(img, 6, 7, HIGHLIGHT);
        setPixel(img, 8, 7, CYAN_GLOW);
        setPixel(img, 9, 7, CYAN_MID);
        fillRect(img, 5, 8, 6, 1, CYAN_MID);
        setPixel(img, 10, 8, CYAN_GLOW);

        // Mode indicator pips below LCD
        setPixel(img, 5, 9, GOLD_PIN);
        setPixel(img, 7, 9, WIFI6_CORE);
        setPixel(img, 9, 9, CYAN_GLOW);
        setPixel(img, 10, 9, STEEL_MID);

        // Ergonomic split rubberized slate grips (Y=11..14)
        fillRect(img, 4, 11, 3, 3, GRIP_MID);
        fillRect(img, 9, 11, 3, 3, GRIP_MID);
        // Inner grip contour and shadow
        fillRect(img, 4, 11, 1, 3, GRIP_RIB);
        fillRect(img, 11, 11, 1, 3, GRIP_DARK);
        setPixel(img, 5, 12, GRIP_DARK);
        setPixel(img, 10, 12, GRIP_RIB);
        // Lower flared handle tips
        fillRect(img, 3, 13, 3, 2, GRIP_MID);
        fillRect(img, 10, 13, 3, 2, GRIP_MID);
        setPixel(img, 3, 13, GRIP_RIB);
        setPixel(img, 5, 14, GRIP_DARK);
        setPixel(img, 10, 14, GRIP_DARK);
        setPixel(img, 12, 14, GRIP_DARK);

        // Spring pivot bar between grips
        setPixel(img, 7, 11, STEEL_MID);
        setPixel(img, 8, 11, STEEL_BRIGHT);
        setPixel(img, 7, 12, VOID_DARK);
        setPixel(img, 8, 12, VOID_DARK);

        return img;
    }

    /**
     * 16x16 RGBA rugged handheld dark-slate widescreen wireless terminal with twin angled
     * antennas and crisp blue UI glow. All 4 corners are transparent with well over 24 transparent pixels.
     */
    public static BufferedImage drawWirelessNetworkTerminal() {
        BufferedImage img = blank16();

        // Twin angled antennas rising from top shoulders (leaving corners (0,0) and (15,0) empty)
        setPixel(img, 1, 1, ANTENNA_CAP);
        setPixel(img, 2, 2, SLATE_LIGHT);
        setPixel(img, 2, 3, SLATE_MID);
        setPixel(img, 3, 4, STEEL_MID);

        setPixel(img, 14, 1, ANTENNA_CAP);
        setPixel(img, 13, 2, SLATE_LIGHT);
        setPixel(img, 13, 3, SLATE_MID);
        setPixel(img, 12, 4, STEEL_MID);

        // Subtle wireless signal arc pixels floating between antennas
        setPixel(img, 6, 2, BLUE_SPEC);
        setPixel(img, 7, 1, BLUE_GLOW);
        setPixel(img, 8, 1, BLUE_GLOW);
        setPixel(img, 9, 2, BLUE_SPEC);
        setPixel(img, 7, 3, BLUE_BRIGHT);
        setPixel(img, 8, 3, BLUE_BRIGHT);

        // Rugged horizontal widescreen casing (14x9 at X=1..14, Y=5..13)
        fillRect(img, 1, 5, 14, 9, SLATE_DARK);
        strokeRect(img, 1, 5, 14, 9, SLATE_MID);
        // Reinforced bumper corners
        setPixel(img, 1, 5, STEEL_MID);
        setPixel(img, 14, 5, STEEL_MID);
        setPixel(img, 1, 13, STEEL_MID);
        setPixel(img, 14, 13, STEEL_MID);
        // Top bezel highlight
        fillRect(img, 3, 5, 10, 1, SLATE_LIGHT);

        // Recessed widescreen display (10x6 at X=3..12, Y=6..11)
        fillRect(img, 3, 6, 10, 6, BLUE_DEEP);
        // Crisp blue UI header bar and signal graph
        fillRect(img, 3, 6, 10, 1, BLUE_MID);
        fillRect(img, 4, 6, 5, 1, BLUE_SPEC);
        setPixel(img, 11, 6, WIFI6_CORE);
        // Signal / topology bars on screen
        fillRect(img, 4, 8, 3, 1, BLUE_GLOW);
        fillRect(img, 4, 10, 2, 1, BLUE_BRIGHT);
        fillRect(img, 8, 9, 1, 2, BLUE_BRIGHT);
        fillRect(img, 10, 8, 1, 3, BLUE_GLOW);
        setPixel(img, 10, 8, HIGHLIGHT);
        fillRect(img, 11, 7, 1, 4, BLUE_MID);
        setPixel(img, 11, 7, BLUE_SPEC);
        // Side grip notches + bottom chin hardware keys
        setPixel(img, 2, 8, BG_DEEP);
        setPixel(img, 2, 10, BG_DEEP);
        setPixel(img, 13, 8, BG_DEEP);
        setPixel(img, 13, 10, BG_DEEP);
        fillRect(img, 5, 12, 2, 1, STEEL_MID);
        fillRect(img, 9, 12, 2, 1, STEEL_MID);
        setPixel(img, 12, 12, BLUE_GLOW);

        return img;
    }

    /**
     * 16x16 opaque enterprise AP top housing: bright matte off-white/light-slate ceramic bezel
     * with a tier-distinct LED ring/indicator.
     */
    public static BufferedImage drawApTop(ApHardwareTier tier) {
        Objects.requireNonNull(tier, "tier");
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);

        // Soft ceramic dome gradient from outer bevel to matte off-white center
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int edge = Math.min(Math.min(x, 15 - x), Math.min(y, 15 - y));
                int color;
                if (edge == 0) {
                    color = (x == 0 || y == 0) ? CERAMIC_SHADE : CERAMIC_EDGE;
                } else if (edge == 1) {
                    color = (x == 1 || y == 1) ? CERAMIC_BASE : CERAMIC_MID;
                } else if (edge == 2) {
                    color = CERAMIC_BASE;
                } else {
                    color = ((x + y) % 5 == 0) ? CERAMIC_BASE : CERAMIC_TOP;
                }
                img.setRGB(x, y, color);
            }
        }

        // Subtle recessed inner squircle seam
        for (int i = 3; i <= 12; i++) {
            setPixel(img, i, 2, CERAMIC_SHADE);
            setPixel(img, i, 13, CERAMIC_SHADE);
            setPixel(img, 2, i, CERAMIC_SHADE);
            setPixel(img, 13, i, CERAMIC_SHADE);
        }

        // Tier-distinct central LED ring and micro-accents
        switch (tier) {
            case WIFI6_1G -> {
                // Emerald/cyan crisp ring around bright ceramic center
                drawSquircleRing(img, WIFI6_CORE, WIFI6_GLOW, WIFI6_DIM);
                fillRect(img, 6, 6, 4, 4, CERAMIC_TOP);
                setPixel(img, 7, 7, CERAMIC_MID);
                setPixel(img, 8, 8, CERAMIC_MID);
                // Dual corner status vents
                setPixel(img, 2, 2, VENT_DARK);
                setPixel(img, 13, 13, VENT_DARK);
            }
            case WIFI7_10G -> {
                // Vibrant blue ring with quad precision corner pips
                drawSquircleRing(img, WIFI7_CORE, WIFI7_GLOW, WIFI7_DIM);
                fillRect(img, 6, 6, 4, 4, CERAMIC_BASE);
                strokeRect(img, 6, 6, 4, 4, BLUE_SPEC);
                fillRect(img, 7, 7, 2, 2, CERAMIC_TOP);
                // Corner telemetry accents
                setPixel(img, 2, 2, WIFI7_CORE);
                setPixel(img, 13, 2, WIFI7_CORE);
                setPixel(img, 2, 13, WIFI7_CORE);
                setPixel(img, 13, 13, WIFI7_CORE);
                setPixel(img, 7, 1, WIFI7_GLOW);
                setPixel(img, 8, 1, WIFI7_GLOW);
            }
            case ENTERPRISE_25G -> {
                // Violet/slate-gold enterprise ring with dark brushed slate center cap
                drawSquircleRing(img, ENT_CORE, ENT_GLOW, ENT_GOLD);
                fillRect(img, 6, 6, 4, 4, ENT_SLATE);
                setPixel(img, 6, 6, ENT_GOLD);
                setPixel(img, 9, 6, ENT_GOLD);
                setPixel(img, 6, 9, ENT_GOLD);
                setPixel(img, 9, 9, ENT_GOLD);
                fillRect(img, 7, 7, 2, 2, ENT_GLOW);
                // Enterprise gold bevel ticks on all 4 sides
                fillRect(img, 7, 1, 2, 1, ENT_GOLD);
                fillRect(img, 7, 14, 2, 1, ENT_GOLD);
                fillRect(img, 1, 7, 1, 2, ENT_GOLD);
                fillRect(img, 14, 7, 1, 2, ENT_GOLD);
                // Corner screw dimples
                setPixel(img, 2, 2, ENT_SLATE);
                setPixel(img, 13, 2, ENT_SLATE);
                setPixel(img, 2, 13, ENT_SLATE);
                setPixel(img, 13, 13, ENT_SLATE);
            }
        }

        return img;
    }

    /**
     * 16x16 opaque slim brushed aluminum/slate enterprise AP edge with recessed Ethernet port
     * and tier-distinct status indicator.
     */
    public static BufferedImage drawApSide(ApHardwareTier tier) {
        Objects.requireNonNull(tier, "tier");
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);

        // Top ceramic cap lip (Y=0..3)
        for (int y = 0; y < 4; y++) {
            for (int x = 0; x < 16; x++) {
                int c = (y == 0) ? CERAMIC_TOP : ((y == 3) ? CERAMIC_SHADE : CERAMIC_BASE);
                img.setRGB(x, y, c);
            }
        }

        // Brushed aluminum/slate perimeter housing (Y=4..12)
        for (int y = 4; y < 13; y++) {
            for (int x = 0; x < 16; x++) {
                int grain = ((x * 5 + y * 3) & 3) == 0 ? 1 : 0;
                int c;
                if (y == 4) {
                    c = ALUMINUM;
                } else if (y == 12) {
                    c = SLATE_DARK;
                } else if (y <= 7) {
                    c = (grain == 0) ? STEEL_BRIGHT : STEEL_MID;
                } else {
                    c = (grain == 0) ? SLATE_LIGHT : SLATE_MID;
                }
                img.setRGB(x, y, c);
            }
        }

        // Bottom mounting skirt (Y=13..15)
        for (int y = 13; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                img.setRGB(x, y, (y == 15) ? VOID_DARK : SLATE_DARK);
            }
        }

        // Recessed port bay in center (X=5..10, Y=7..11)
        fillRect(img, 5, 7, 6, 5, VENT_DEEP);
        fillRect(img, 6, 8, 4, 3, VOID_DARK);
        setPixel(img, 6, 8, GOLD_PIN);
        setPixel(img, 7, 8, GOLD_DARK);
        setPixel(img, 8, 8, GOLD_PIN);
        setPixel(img, 9, 8, GOLD_PIN);

        // Tier-distinct edge status LED bar and vent accent
        switch (tier) {
            case WIFI6_1G -> {
                fillRect(img, 2, 6, 2, 1, WIFI6_CORE);
                setPixel(img, 3, 6, WIFI6_GLOW);
                setPixel(img, 12, 9, WIFI6_DIM);
            }
            case WIFI7_10G -> {
                fillRect(img, 2, 6, 2, 1, WIFI7_CORE);
                setPixel(img, 3, 6, WIFI7_GLOW);
                fillRect(img, 12, 6, 2, 1, WIFI7_GLOW);
                setPixel(img, 12, 9, WIFI7_DIM);
            }
            case ENTERPRISE_25G -> {
                fillRect(img, 2, 6, 2, 1, ENT_CORE);
                setPixel(img, 3, 6, ENT_GLOW);
                fillRect(img, 12, 6, 2, 1, ENT_GOLD);
                setPixel(img, 12, 9, ENT_CORE);
                setPixel(img, 13, 9, ENT_GOLD);
            }
        }

        // Side cooling notches
        fillRect(img, 1, 9, 2, 1, VENT_DEEP);
        fillRect(img, 13, 10, 2, 1, VENT_DEEP);

        return img;
    }

    /**
     * 16x16 opaque enterprise AP bottom mounting plate with central twist-lock ring,
     * Ethernet PoE recess, corner screw keyholes, and cooling vent slots.
     */
    public static BufferedImage drawApBottom() {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);

        // Brushed anodized aluminum/slate base plate
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int edge = Math.min(Math.min(x, 15 - x), Math.min(y, 15 - y));
                int brush = ((x + y * 3) & 3) == 0 ? 1 : 0;
                int c;
                if (edge == 0) {
                    c = SLATE_DARK;
                } else if (edge == 1) {
                    c = SLATE_MID;
                } else {
                    c = (brush == 0) ? STEEL_MID : STEEL_BRIGHT;
                }
                img.setRGB(x, y, c);
            }
        }

        // Inner circular/square mounting bracket plate
        fillRect(img, 4, 4, 8, 8, SLATE_LIGHT);
        strokeRect(img, 4, 4, 8, 8, SLATE_DARK);
        setPixel(img, 5, 5, ALUMINUM);
        setPixel(img, 10, 5, ALUMINUM);
        setPixel(img, 5, 10, ALUMINUM);
        setPixel(img, 10, 10, ALUMINUM);

        // Central twist-lock mount hole
        fillRect(img, 6, 6, 4, 3, VENT_DEEP);
        fillRect(img, 7, 7, 2, 1, VOID_DARK);

        // Recessed PoE Ethernet bay along lower center
        fillRect(img, 5, 10, 6, 4, VENT_DEEP);
        fillRect(img, 6, 11, 4, 2, VOID_DARK);
        setPixel(img, 6, 11, GOLD_PIN);
        setPixel(img, 7, 11, GOLD_DARK);
        setPixel(img, 8, 11, GOLD_PIN);
        setPixel(img, 9, 11, GOLD_PIN);

        // Corner mounting screw keyholes
        setPixel(img, 2, 2, VOID_DARK);
        setPixel(img, 2, 3, VENT_DARK);
        setPixel(img, 13, 2, VOID_DARK);
        setPixel(img, 13, 3, VENT_DARK);
        setPixel(img, 2, 13, VOID_DARK);
        setPixel(img, 13, 13, VOID_DARK);

        // Top and side cooling vent slots
        fillRect(img, 5, 2, 2, 1, VENT_DEEP);
        fillRect(img, 9, 2, 2, 1, VENT_DEEP);
        fillRect(img, 2, 6, 1, 2, VENT_DEEP);
        fillRect(img, 2, 9, 1, 2, VENT_DEEP);
        fillRect(img, 13, 6, 1, 2, VENT_DEEP);
        fillRect(img, 13, 9, 1, 2, VENT_DEEP);

        return img;
    }

    private static void drawSquircleRing(BufferedImage img, int primary, int glow, int accent) {
        // Horizontal bars (Y=4 and Y=11)
        for (int x = 5; x <= 10; x++) {
            int cTop = (x == 7 || x == 8) ? glow : primary;
            int cBot = (x == 7 || x == 8) ? accent : primary;
            setPixel(img, x, 4, cTop);
            setPixel(img, x, 11, cBot);
        }
        // Vertical bars (X=4 and X=11)
        for (int y = 5; y <= 10; y++) {
            int cSide = (y == 7 || y == 8) ? glow : primary;
            setPixel(img, 4, y, cSide);
            setPixel(img, 11, y, (y == 7 || y == 8) ? accent : primary);
        }
        // Inner soft chamfer corners
        setPixel(img, 5, 5, glow);
        setPixel(img, 10, 5, primary);
        setPixel(img, 5, 10, primary);
        setPixel(img, 10, 10, accent);
    }

    private static BufferedImage blank16() {
        return new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
    }

    private static void setPixel(BufferedImage img, int x, int y, int argb) {
        if (x >= 0 && x < 16 && y >= 0 && y < 16) {
            img.setRGB(x, y, argb);
        }
    }

    private static void fillRect(BufferedImage img, int x, int y, int w, int h, int argb) {
        for (int dy = 0; dy < h; dy++) {
            for (int dx = 0; dx < w; dx++) {
                setPixel(img, x + dx, y + dy, argb);
            }
        }
    }

    private static void strokeRect(BufferedImage img, int x, int y, int w, int h, int argb) {
        for (int dx = 0; dx < w; dx++) {
            setPixel(img, x + dx, y, argb);
            setPixel(img, x + dx, y + h - 1, argb);
        }
        for (int dy = 0; dy < h; dy++) {
            setPixel(img, x, y + dy, argb);
            setPixel(img, x + w - 1, y + dy, argb);
        }
    }
}
