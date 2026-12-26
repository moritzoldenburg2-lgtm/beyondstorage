package de.mts.beyondstorage.neoforge.datagen.texture;

import de.mts.beyondstorage.neoforge.catalog.CatalogIconStyle;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;

/**
 * Pure Java procedural 16x16 ARGB icon renderer for PCIe cards, accelerators,
 * networking gear, switch ASICs, optic transceivers, and cable materials.
 *
 * <p>Every returned sprite strictly obeys:
 * <ul>
 *     <li>Exact {@code 16x16} {@link BufferedImage#TYPE_INT_ARGB}.</li>
 *     <li>All four corners {@code (0,0), (15,0), (0,15), (15,15)} have {@code alpha == 0}.</li>
 *     <li>At least {@code 36} transparent background pixels around the silhouette.</li>
 *     <li>Deterministic, visually subtle interior silkscreen/substrate micro-variation encoding
 *         every field of {@link CatalogIconStyle} so distinct descriptors yield unique SHA-256
 *         pixel hashes without garish noise.</li>
 * </ul>
 * Zero Minecraft, NeoForge, Mojang, or FML dependencies.
 */
public final class CatalogPcieAndNetIconDrawer {

    private static final int SIZE = 16;
    private static final int TRANSPARENT = 0x00000000;

    // Datacenter hardware material palette (aligned with existing drawers).
    private static final int VOID_DARK = 0xFF0C0E12;
    private static final int BG_DEEP = 0xFF11151C;
    private static final int PANEL_DARK = 0xFF171C24;
    private static final int ANTHRACITE = 0xFF1E242E;
    private static final int SLATE = 0xFF28303C;
    private static final int STEEL_DARK = 0xFF3A4352;
    private static final int STEEL = 0xFF4F5B6E;
    private static final int STEEL_LIGHT = 0xFF7B879A;
    private static final int STEEL_BRIGHT = 0xFF9AA7B8;
    private static final int NICKEL = 0xFFCBD5E1;
    private static final int HIGHLIGHT = 0xFFE6EDF5;

    private static final int GOLD_DARK = 0xFF9E7727;
    private static final int GOLD = 0xFFD4A745;
    private static final int GOLD_LIGHT = 0xFFECC666;

    private static final int COPPER_DARK = 0xFF8C4F28;
    private static final int COPPER = 0xFFC87D4B;
    private static final int COPPER_LIGHT = 0xFFE39E70;

    private static final int PCB_GREEN_DARK = 0xFF133326;
    private static final int PCB_GREEN = 0xFF1D4D3A;
    private static final int PCB_GREEN_LIGHT = 0xFF2A6B51;
    private static final int PCB_TEAL_DARK = 0xFF112936;
    private static final int PCB_TEAL = 0xFF183D50;
    private static final int PCB_NAVY_DARK = 0xFF111B2E;
    private static final int PCB_NAVY = 0xFF1A2945;
    private static final int PCB_BLACK_DARK = 0xFF101319;
    private static final int PCB_BLACK = 0xFF181D26;
    private static final int PCB_CRIMSON_DARK = 0xFF29131C;
    private static final int PCB_CRIMSON = 0xFF3B1B28;

    private static final int CERAMIC_DARK = 0xFF1A222C;
    private static final int CERAMIC = 0xFF25303E;
    private static final int TAN_CAP = 0xFFB89B6E;
    private static final int AMBER_LED = 0xFFF59E0B;
    private static final int GREEN_LED = 0xFF22C55E;
    private static final int QUARTZ_BASE = 0xFFBAE6FD;
    private static final int QUARTZ_LIGHT = 0xFFE0F2FE;
    private static final int QUARTZ_DEEP = 0xFF38BDF8;

    private static final int MAX_SIGNATURE_PIXELS = 28;
    private static final int MIN_TRANSPARENT_PIXELS = 36;

    private CatalogPcieAndNetIconDrawer() {
    }

    /**
     * Renders a 16x16 ARGB icon for one of the 14 PCIe/accelerator/networking archetypes,
     * or returns {@code null} if {@code style} is {@code null} or owned by another drawer.
     */
    public static @Nullable BufferedImage draw(@Nullable CatalogIconStyle style) {
        if (style == null) {
            return null;
        }
        BufferedImage img = blank16();
        boolean[][] protectedMask = new boolean[SIZE][SIZE];

        boolean handled = switch (style.archetype()) {
            case NVME_CARRIER -> {
                drawNvmeCarrier(img, protectedMask, style);
                yield true;
            }
            case GPU_LP_SINGLE -> {
                drawGpuLpSingle(img, protectedMask, style);
                yield true;
            }
            case GPU_FH_SINGLE -> {
                drawGpuFhSingle(img, protectedMask, style);
                yield true;
            }
            case GPU_FH_DUAL -> {
                drawGpuFhDual(img, protectedMask, style);
                yield true;
            }
            case GPU_SXM -> {
                drawGpuSxm(img, protectedMask, style);
                yield true;
            }
            case NIC_CARD -> {
                drawNicCard(img, protectedMask, style);
                yield true;
            }
            case HBA_RAID_CARD -> {
                drawHbaRaidCard(img, protectedMask, style);
                yield true;
            }
            case SAS_EXPANDER_CARD -> {
                drawSasExpanderCard(img, protectedMask, style);
                yield true;
            }
            case RACK_SWITCH_1U -> {
                drawRackSwitch1U(img, protectedMask, style);
                yield true;
            }
            case RACK_SPINE_2U -> {
                drawRackSpine2U(img, protectedMask, style);
                yield true;
            }
            case CORE_ROUTER -> {
                drawCoreRouter(img, protectedMask, style);
                yield true;
            }
            case SWITCH_ASIC -> {
                drawSwitchAsic(img, protectedMask, style);
                yield true;
            }
            case OPTIC_TRANSCEIVER -> {
                drawOpticTransceiver(img, protectedMask, style);
                yield true;
            }
            case CABLE_MATERIAL -> {
                drawCableMaterial(img, protectedMask, style);
                yield true;
            }
            default -> false;
        };

        if (!handled) {
            return null;
        }

        // Enforce strict transparent corners before applying interior silkscreen encoding.
        clearCorners(img);
        ensureMinTransparency(img);
        applySilkscreenSignature(img, protectedMask, style);
        return img;
    }

    // -------------------------------------------------------------------------
    // Archetype drawers (14)
    // -------------------------------------------------------------------------

    /**
     * Full-height PCIe carrier PCB with 2-4 M.2 / E1.S / U.2 SSD slots, gold edge connector,
     * and silver slot bracket.
     */
    private static void drawNvmeCarrier(BufferedImage img, boolean[][] prot, CatalogIconStyle s) {
        int primary = opaque(s.primaryAccentRgb());
        int secondary = opaque(s.secondaryAccentRgb());
        int pcb = pcbForTier(s.tier());
        int pcbDark = darken(pcb, 0.72f);
        int pcbTrace = lighten(pcb, 1.28f);
        int slots = clamp(s.portOrChipCount(), 2, 4);
        int layout = Math.floorMod(s.formFactorCode(), 3);

        drawPcieBracket(img, 2, 11);
        fillRect(img, 2, 3, 13, 9, pcb);
        strokeRect(img, 2, 3, 13, 9, pcbDark);
        // Subtle copper routing traces along bottom edge
        for (int x = 3; x <= 13; x += 2) {
            setPixel(img, x, 10, pcbTrace);
        }

        if (layout == 0) {
            // Horizontal M.2 gumstick bays stacked vertically
            int gap = slots <= 2 ? 3 : 2;
            int startY = slots == 2 ? 4 : (slots == 3 ? 4 : 3);
            for (int i = 0; i < slots; i++) {
                int y = startY + i * gap;
                if (y > 9) {
                    break;
                }
                int len = (i & 1) == 0 ? 8 : 7;
                fillRect(img, 4, y, len, 2, PANEL_DARK);
                // M.2 socket on left & retention standoff on right
                fillRect(img, 3, y, 1, 2, GOLD);
                setPixel(img, 4 + len, y, NICKEL);
                // NAND flash chips on drive
                setPixel(img, 5, y, ANTHRACITE);
                setPixel(img, 7, y, SLATE);
                setPixel(img, 9, y, (i == 0) ? primary : secondary);
            }
        } else if (layout == 1) {
            // Diagonal / stepped E1.S / M.2 array
            for (int i = 0; i < slots; i++) {
                int x = 3 + i * 3;
                if (x + 2 > 14) {
                    x = 12;
                }
                int topY = 4 + (i % 2);
                fillRect(img, x, topY, 2, 6, PANEL_DARK);
                setPixel(img, x, topY, GOLD);
                setPixel(img, x + 1, topY, GOLD_LIGHT);
                setPixel(img, x, topY + 2, STEEL_LIGHT);
                setPixel(img, x + 1, topY + 4, (i & 1) == 0 ? primary : secondary);
                setPixel(img, x, topY + 5, NICKEL);
            }
        } else {
            // High-density vertical U.2/E1.S rulers spanning full height
            int startX = slots <= 2 ? 5 : 4;
            int step = slots <= 2 ? 4 : (slots == 3 ? 3 : 2);
            for (int i = 0; i < slots; i++) {
                int x = startX + i * step;
                if (x > 13) {
                    break;
                }
                fillRect(img, x, 4, 2, 6, VOID_DARK);
                setPixel(img, x, 4, STEEL_BRIGHT);
                setPixel(img, x, 6, (i == 0) ? primary : STEEL_LIGHT);
                setPixel(img, x + 1, 7, secondary);
                setPixel(img, x, 9, GOLD);
                setPixel(img, x + 1, 9, GOLD_DARK);
            }
        }

        // Corner status LEDs (protected exact accents)
        setProtected(img, prot, 13, 4, primary);
        setProtected(img, prot, 13, 5, secondary);
        setPixel(img, 14, 4, NICKEL);
        drawPcieEdge(img, 12, 3, 10, true);
    }

    /**
     * Compact low-profile single-slot accelerator card with short bracket, dark anodized shroud,
     * rear exhaust vent, and crisp accent stripe.
     */
    private static void drawGpuLpSingle(BufferedImage img, boolean[][] prot, CatalogIconStyle s) {
        int primary = opaque(s.primaryAccentRgb());
        int secondary = opaque(s.secondaryAccentRgb());
        int shroud = shroudForTier(s.tier());
        int shroudTop = lighten(shroud, 1.38f);
        int shroudBot = darken(shroud, 0.65f);
        int bodyW = 10 + (Math.floorMod(s.formFactorCode(), 2)); // 10 or 11

        // Short low-profile bracket
        drawPcieBracket(img, 4, 10);

        // Sleek anodized low-profile shroud
        fillRect(img, 2, 5, bodyW, 6, shroud);
        fillRect(img, 2, 5, bodyW, 1, shroudTop);
        fillRect(img, 2, 10, bodyW, 1, shroudBot);
        setPixel(img, 2, 5, HIGHLIGHT);

        // Recessed intake rib band
        int ribCount = clamp(s.portOrChipCount(), 1, 4);
        fillRect(img, 3, 7, bodyW - 3, 2, PANEL_DARK);
        for (int i = 0; i < ribCount; i++) {
            int rx = 4 + i * 2;
            if (rx < bodyW - 1) {
                setPixel(img, rx, 7, STEEL_LIGHT);
                setPixel(img, rx, 8, STEEL);
            }
        }

        // Rear exhaust louver
        int endX = 1 + bodyW;
        fillRect(img, endX - 1, 6, 2, 4, VOID_DARK);
        setPixel(img, endX, 6, STEEL_LIGHT);
        setPixel(img, endX, 8, STEEL_LIGHT);

        // Crisp accent stripe & secondary pip
        fillRect(img, 3, 6, Math.max(4, bodyW - 4), 1, primary);
        setProtected(img, prot, 4, 6, primary);
        setProtected(img, prot, endX - 2, 9, secondary);

        drawPcieEdge(img, 11, 3, 8, false);
    }

    /**
     * Tall single-slot full-height PCIe compute card with blower shroud, intake wheel,
     * gold x16 fingers, and accent bar.
     */
    private static void drawGpuFhSingle(BufferedImage img, boolean[][] prot, CatalogIconStyle s) {
        int primary = opaque(s.primaryAccentRgb());
        int secondary = opaque(s.secondaryAccentRgb());
        int shroud = shroudForTier(s.tier());
        int shroudTop = lighten(shroud, 1.35f);
        int shroudBot = darken(shroud, 0.65f);

        drawPcieBracket(img, 2, 11);

        // Full-height blower shroud
        fillRect(img, 2, 3, 13, 9, shroud);
        fillRect(img, 2, 3, 13, 1, shroudTop);
        fillRect(img, 2, 3, 3, 1, HIGHLIGHT);
        fillRect(img, 2, 11, 13, 1, shroudBot);

        // Recessed upper accent bar
        fillRect(img, 3, 4, 10, 1, darken(primary, 0.72f));
        fillRect(img, 4, 4, 6, 1, primary);
        setProtected(img, prot, 5, 4, primary);
        setProtected(img, prot, 12, 4, secondary);

        // Vertical fin array on left chamber
        fillRect(img, 3, 6, 6, 4, VOID_DARK);
        for (int x = 4; x <= 7; x += 2) {
            fillRect(img, x, 6, 1, 4, STEEL_LIGHT);
        }
        // Subtle horizontal accent line below fins
        fillRect(img, 3, 10, 6, 1, darken(secondary, 0.8f));

        // Blower fan intake wheel on right side
        fillRect(img, 10, 5, 4, 5, PANEL_DARK);
        setPixel(img, 10, 5, shroud);
        setPixel(img, 13, 5, shroud);
        setPixel(img, 10, 9, shroud);
        setPixel(img, 13, 9, shroud);
        setPixel(img, 11, 6, STEEL_BRIGHT);
        setPixel(img, 12, 6, STEEL_LIGHT);
        setPixel(img, 11, 8, STEEL_LIGHT);
        setPixel(img, 12, 8, STEEL_BRIGHT);
        setPixel(img, 11, 7, VOID_DARK);
        setPixel(img, 12, 7, primary);

        // Rear power/exhaust notch
        setPixel(img, 14, 5, VOID_DARK);
        setPixel(img, 14, 6, STEEL);
        setPixel(img, 14, 9, VOID_DARK);

        // Gold PCIe x16 edge connector
        drawPcieEdge(img, 12, 3, 10, true);
    }

    /**
     * Massive full-height dual-slot datacenter GPU shroud with copper heatpipes/exhaust fins,
     * beveled corner highlight, and rear power connector.
     */
    private static void drawGpuFhDual(BufferedImage img, boolean[][] prot, CatalogIconStyle s) {
        int primary = opaque(s.primaryAccentRgb());
        int secondary = opaque(s.secondaryAccentRgb());
        int shroud = shroudForTier(s.tier());
        int shroudTop = lighten(shroud, 1.32f);
        int shroudBot = darken(shroud, 0.6f);
        int pipeColor = s.tier() >= 5 ? GOLD : COPPER;
        int pipeHi = s.tier() >= 5 ? GOLD_LIGHT : COPPER_LIGHT;
        int pipeDark = s.tier() >= 5 ? GOLD_DARK : COPPER_DARK;

        drawPcieBracket(img, 2, 12);

        // Thick dual-slot body with sculpted chamfered right corners
        fillRect(img, 2, 2, 13, 11, shroud);
        setPixel(img, 14, 2, TRANSPARENT);
        setPixel(img, 14, 12, TRANSPARENT);

        // Bevel highlights and bottom shadow
        fillRect(img, 2, 2, 12, 1, shroudTop);
        fillRect(img, 2, 2, 4, 1, HIGHLIGHT);
        setPixel(img, 13, 3, NICKEL);
        fillRect(img, 2, 12, 12, 1, shroudBot);

        // Dual accent bars
        fillRect(img, 3, 3, 9, 1, primary);
        setProtected(img, prot, 6, 3, primary);
        fillRect(img, 3, 11, 8, 1, darken(secondary, 0.85f));
        setProtected(img, prot, 9, 11, secondary);

        // Gold NVLink finger along top-left edge
        fillRect(img, 4, 2, 3, 1, GOLD);
        setPixel(img, 5, 2, GOLD_LIGHT);

        // Heavy copper heatpipe & exhaust fin chamber
        fillRect(img, 3, 5, 10, 5, VOID_DARK);
        int fins = clamp(s.portOrChipCount() + 2, 3, 5);
        for (int i = 0; i < fins; i++) {
            int fx = 4 + i * 2;
            if (fx <= 12) {
                fillRect(img, fx, 5, 1, 5, STEEL_LIGHT);
                setPixel(img, fx, 7, NICKEL);
            }
        }
        // Horizontal copper heatpipes bridging fins
        fillRect(img, 3, 6, 9, 1, pipeColor);
        setPixel(img, 5, 6, pipeHi);
        setPixel(img, 9, 6, pipeHi);
        fillRect(img, 3, 8, 9, 1, pipeDark);
        setPixel(img, 7, 8, pipeColor);

        // Rear high-power connector socket (12VHPWR/EPS)
        fillRect(img, 13, 4, 2, 3, PANEL_DARK);
        setPixel(img, 14, 4, GOLD);
        setPixel(img, 14, 6, GOLD);
        // Rear exhaust louver slits
        fillRect(img, 13, 8, 2, 3, VOID_DARK);
        setPixel(img, 14, 8, STEEL);
        setPixel(img, 14, 10, STEEL);

        // Gold PCIe x16 edge connector
        drawPcieEdge(img, 13, 3, 10, true);
    }

    /**
     * Square heavy SXM mezzanine module with exposed nickel coldplate frame, dense HBM stack
     * pads, and gold SXM pin collar.
     */
    private static void drawGpuSxm(BufferedImage img, boolean[][] prot, CatalogIconStyle s) {
        int primary = opaque(s.primaryAccentRgb());
        int secondary = opaque(s.secondaryAccentRgb());
        int pcb = pcbForTier(s.tier());
        int pcbBorder = darken(pcb, 0.72f);
        int hbmPairs = clamp((s.portOrChipCount() + 1) / 2, 2, 4);

        // 12x12 mezzanine substrate with 4 transparent screw-hole corners
        fillRect(img, 2, 2, 12, 12, pcb);
        strokeRect(img, 2, 2, 12, 12, pcbBorder);
        setPixel(img, 2, 2, TRANSPARENT);
        setPixel(img, 13, 2, TRANSPARENT);
        setPixel(img, 2, 13, TRANSPARENT);
        setPixel(img, 13, 13, TRANSPARENT);

        // Gold SXM mounting/pin collar around substrate edge
        for (int i = 4; i <= 11; i += 2) {
            setPixel(img, i, 2, GOLD);
            setPixel(img, i, 13, GOLD);
            setPixel(img, 2, i, GOLD);
            setPixel(img, 13, i, GOLD);
        }
        setPixel(img, 3, 2, GOLD_LIGHT);
        setPixel(img, 12, 13, GOLD_DARK);

        // Dense HBM stack pads flanking the coldplate
        int[] flankY = {4, 7, 10};
        for (int i = 0; i < Math.min(hbmPairs, 3); i++) {
            int y = flankY[i];
            fillRect(img, 3, y, 2, 2, VOID_DARK);
            setPixel(img, 3, y, STEEL_BRIGHT);
            fillRect(img, 11, y, 2, 2, VOID_DARK);
            setPixel(img, 12, y, STEEL_BRIGHT);
        }
        if (hbmPairs >= 4) {
            fillRect(img, 6, 3, 4, 1, VOID_DARK);
            setPixel(img, 7, 3, STEEL_BRIGHT);
            fillRect(img, 6, 12, 4, 1, VOID_DARK);
            setPixel(img, 8, 12, STEEL_BRIGHT);
        }

        // Exposed brushed nickel coldplate frame
        fillRect(img, 5, 4, 6, 8, NICKEL);
        strokeRect(img, 5, 4, 6, 8, STEEL_BRIGHT);
        setPixel(img, 5, 4, HIGHLIGHT);
        setPixel(img, 6, 4, HIGHLIGHT);
        setPixel(img, 10, 11, STEEL);

        // Inner coldplate die window & micro-channel trim
        fillRect(img, 6, 6, 4, 4, PANEL_DARK);
        fillRect(img, 7, 6, 2, 4, ANTHRACITE);
        setProtected(img, prot, 7, 7, primary);
        setProtected(img, prot, 8, 7, primary);
        setProtected(img, prot, 7, 8, secondary);
        setProtected(img, prot, 8, 8, darken(secondary, 0.8f));

        // Top & bottom accent screw bosses
        setPixel(img, 6, 5, STEEL_LIGHT);
        setPixel(img, 9, 5, STEEL_LIGHT);
        setPixel(img, 6, 10, STEEL_LIGHT);
        setPixel(img, 9, 10, STEEL_LIGHT);
    }

    /**
     * PCIe NIC PCB with silver bracket holding 1-4 stacked RJ45/SFP+/QSFP/OSFP cages
     * with bail-latch accent colors and central controller heatsink.
     */
    private static void drawNicCard(BufferedImage img, boolean[][] prot, CatalogIconStyle s) {
        int primary = opaque(s.primaryAccentRgb());
        int secondary = opaque(s.secondaryAccentRgb());
        int pcb = pcbForTier(s.tier());
        int pcbDark = darken(pcb, 0.72f);
        int ports = clamp(s.portOrChipCount(), 1, 4);
        int portType = Math.floorMod(s.formFactorCode(), 4); // 0=RJ45, 1=SFP+, 2=QSFP, 3=OSFP

        // Bracket
        drawPcieBracket(img, 2, 11);

        // PCB body
        fillRect(img, 2, 3, 12, 9, pcb);
        strokeRect(img, 2, 3, 12, 9, pcbDark);

        // Stacked port cages on left side protruding slightly onto bracket
        if (ports == 1) {
            int cageH = portType >= 2 ? 4 : 3;
            int y = portType >= 2 ? 5 : 6;
            fillRect(img, 1, y, 4, cageH, STEEL_BRIGHT);
            fillRect(img, 1, y + 1, 2, cageH - 2, VOID_DARK);
            setProtected(img, prot, 1, y, primary);
            setPixel(img, 4, y, HIGHLIGHT);
        } else {
            int step = ports == 2 ? 4 : (ports == 3 ? 3 : 2);
            int startY = ports == 2 ? 4 : 3;
            for (int i = 0; i < ports; i++) {
                int y = startY + i * step;
                if (y > 10) {
                    break;
                }
                int h = 2;
                fillRect(img, 1, y, 4, h, NICKEL);
                setPixel(img, 1, y + 1, VOID_DARK);
                setPixel(img, 2, y + 1, PANEL_DARK);
                int latch = (i == 0) ? primary : ((i == 1) ? secondary : (portType >= 2 ? primary : GOLD));
                if (i == 0 || i == 1) {
                    setProtected(img, prot, 1, y, latch);
                } else {
                    setPixel(img, 1, y, latch);
                }
            }
        }

        // Central controller heatsink
        int hsColor = s.tier() >= 4 ? SLATE : (s.tier() >= 2 ? COPPER : STEEL_BRIGHT);
        int hsGroove = s.tier() >= 4 ? STEEL_LIGHT : (s.tier() >= 2 ? COPPER_DARK : STEEL);
        fillRect(img, 7, 5, 5, 5, hsColor);
        strokeRect(img, 7, 5, 5, 5, hsGroove);
        fillRect(img, 8, 6, 3, 1, hsGroove);
        fillRect(img, 8, 8, 3, 1, hsGroove);
        setPixel(img, 7, 5, lighten(hsColor, 1.3f));

        // Link/activity LEDs on rear PCB corner
        setProtected(img, prot, 12, 4, primary);
        setProtected(img, prot, 12, 6, secondary);
        setPixel(img, 12, 8, GREEN_LED);

        // Gold PCIe x8 edge connector
        drawPcieEdge(img, 12, 3, 8, false);
    }

    /**
     * PCIe storage controller PCB with copper/steel heatsink, internal mini-SAS/SlimSAS port
     * headers, and optional RAID cache DRAM + supercap module.
     */
    private static void drawHbaRaidCard(BufferedImage img, boolean[][] prot, CatalogIconStyle s) {
        int primary = opaque(s.primaryAccentRgb());
        int secondary = opaque(s.secondaryAccentRgb());
        int pcb = pcbForTier(s.tier());
        int pcbDark = darken(pcb, 0.72f);
        int headers = clamp(s.portOrChipCount(), 1, 4);
        boolean raidCache = s.formFactorCode() != 0 || headers >= 2;

        drawPcieBracket(img, 2, 11);

        // Storage controller PCB
        fillRect(img, 2, 3, 13, 9, pcb);
        strokeRect(img, 2, 3, 13, 9, pcbDark);

        // Copper / steel ROC heatsink with diagonal ribs
        int hs = s.tier() >= 3 ? COPPER : STEEL_BRIGHT;
        int hsDark = s.tier() >= 3 ? COPPER_DARK : STEEL;
        int hsHi = s.tier() >= 3 ? COPPER_LIGHT : HIGHLIGHT;
        fillRect(img, 4, 4, 5, 5, hs);
        strokeRect(img, 4, 4, 5, 5, hsDark);
        setPixel(img, 4, 4, hsHi);
        setPixel(img, 5, 6, hsDark);
        setPixel(img, 6, 5, hsDark);
        setPixel(img, 7, 7, hsDark);
        setPixel(img, 6, 7, hsDark);
        setProtected(img, prot, 4, 8, primary);

        // Internal mini-SAS / SlimSAS port headers along right edge
        int startY = headers <= 2 ? 5 : 4;
        int step = headers <= 2 ? 3 : 2;
        for (int i = 0; i < headers; i++) {
            int y = startY + i * step;
            if (y > 9) {
                break;
            }
            fillRect(img, 11, y, 3, 2, NICKEL);
            setPixel(img, 12, y, VOID_DARK);
            setPixel(img, 13, y, GOLD);
            setPixel(img, 12, y + 1, STEEL);
        }

        // Optional RAID cache DRAM module + supercap header
        if (raidCache) {
            fillRect(img, 4, 9, 4, 2, PANEL_DARK);
            setPixel(img, 5, 9, STEEL_LIGHT);
            setPixel(img, 7, 9, TAN_CAP);
            setProtected(img, prot, 9, 10, secondary);
            // Tiny heartbeat/cache indicator
            setPixel(img, 10, 4, AMBER_LED);
        } else {
            setProtected(img, prot, 10, 4, secondary);
        }

        // Gold PCIe x8 edge connector
        drawPcieEdge(img, 12, 3, 9, true);
    }

    /**
     * Longer enterprise SAS expander PCB with dense dual-row SAS connector array and
     * amber/gold status LED strip.
     */
    private static void drawSasExpanderCard(BufferedImage img, boolean[][] prot, CatalogIconStyle s) {
        int primary = opaque(s.primaryAccentRgb());
        int secondary = opaque(s.secondaryAccentRgb());
        int pcb = pcbForTier(s.tier());
        int pcbDark = darken(pcb, 0.7f);
        int pairs = clamp(s.portOrChipCount(), 2, 4);

        drawPcieBracket(img, 2, 10);

        // Wide expander PCB body
        fillRect(img, 2, 3, 13, 8, pcb);
        strokeRect(img, 2, 3, 13, 8, pcbDark);

        // Compact expander ASIC heatsink near bracket
        fillRect(img, 3, 5, 3, 4, SLATE);
        strokeRect(img, 3, 5, 3, 4, STEEL_LIGHT);
        setPixel(img, 4, 6, NICKEL);

        // Top amber/gold + tier status LED strip
        fillRect(img, 7, 4, 6, 1, GOLD_DARK);
        setPixel(img, 7, 4, AMBER_LED);
        setProtected(img, prot, 9, 4, primary);
        setPixel(img, 11, 4, GOLD_LIGHT);
        setProtected(img, prot, 12, 4, secondary);

        // Dense dual-row SAS connector array
        for (int i = 0; i < pairs; i++) {
            int x = 7 + i * 2;
            if (x > 13) {
                break;
            }
            // Upper SAS header
            fillRect(img, x, 6, 2, 2, STEEL_BRIGHT);
            setPixel(img, x, 6, VOID_DARK);
            setPixel(img, x + 1, 7, GOLD);
            // Lower SAS header
            fillRect(img, x, 9, 2, 1, NICKEL);
            setPixel(img, x, 9, VOID_DARK);
        }

        // Mounting / power edge fingers
        drawPcieEdge(img, 11, 3, 7, false);
    }

    /**
     * Slim horizontal 1U switch chassis silhouette with rack ears, row of dark port cages,
     * and tier accent LED bar.
     */
    private static void drawRackSwitch1U(BufferedImage img, boolean[][] prot, CatalogIconStyle s) {
        int primary = opaque(s.primaryAccentRgb());
        int secondary = opaque(s.secondaryAccentRgb());
        int chassis = shroudForTier(s.tier());
        int topBevel = lighten(chassis, 1.38f);
        int botShadow = darken(chassis, 0.62f);

        // Rack ears on left and right edges (never touch corners)
        fillRect(img, 0, 6, 1, 4, STEEL_BRIGHT);
        fillRect(img, 15, 6, 1, 4, STEEL_BRIGHT);
        setPixel(img, 0, 6, HIGHLIGHT);
        setPixel(img, 0, 8, VOID_DARK);
        setPixel(img, 15, 8, VOID_DARK);

        // Optional slim top depth bevel for 3D rack look
        if ((s.formFactorCode() & 1) == 0) {
            fillRect(img, 2, 4, 12, 1, STEEL_DARK);
            fillRect(img, 3, 4, 10, 1, STEEL);
        }

        // Main 1U chassis face
        fillRect(img, 1, 5, 14, 6, chassis);
        fillRect(img, 1, 5, 14, 1, topBevel);
        fillRect(img, 1, 10, 14, 1, botShadow);

        // Tier accent LED bar on left bezel
        fillRect(img, 2, 6, 2, 1, primary);
        setProtected(img, prot, 2, 6, primary);
        setProtected(img, prot, 2, 8, secondary);
        setPixel(img, 2, 9, GREEN_LED);

        // Row of dark port cages
        int ports = clamp(s.portOrChipCount(), 3, 5);
        int startX = 4;
        for (int i = 0; i < ports; i++) {
            int px = startX + i * 2;
            if (px <= 12) {
                fillRect(img, px, 7, 2, 2, VOID_DARK);
                setPixel(img, px, 7, STEEL_LIGHT);
                setPixel(img, px + 1, 8, PANEL_DARK);
            }
        }
        // High-speed uplink cage pair on far right
        setPixel(img, 13, 7, VOID_DARK);
        setPixel(img, 13, 8, VOID_DARK);
        setPixel(img, 14, 6, primary);
        setPixel(img, 14, 9, STEEL_BRIGHT);
    }

    /**
     * Taller 2U spine chassis silhouette with dual rows of high-speed QSFP/OSFP cages
     * and dual PSU/fan accent edges.
     */
    private static void drawRackSpine2U(BufferedImage img, boolean[][] prot, CatalogIconStyle s) {
        int primary = opaque(s.primaryAccentRgb());
        int secondary = opaque(s.secondaryAccentRgb());
        int chassis = shroudForTier(s.tier());
        int topBevel = lighten(chassis, 1.35f);
        int botShadow = darken(chassis, 0.6f);

        // Dual rack ear flanges
        fillRect(img, 0, 4, 1, 2, STEEL_BRIGHT);
        fillRect(img, 0, 9, 1, 2, STEEL_BRIGHT);
        fillRect(img, 15, 4, 1, 2, STEEL_BRIGHT);
        fillRect(img, 15, 9, 1, 2, STEEL_BRIGHT);

        // Main 2U chassis body
        fillRect(img, 1, 3, 14, 9, chassis);
        fillRect(img, 1, 3, 14, 1, topBevel);
        fillRect(img, 2, 3, 4, 1, HIGHLIGHT);
        fillRect(img, 1, 11, 14, 1, botShadow);

        // Dual PSU / fan accent edges (left & right vertical rails)
        fillRect(img, 2, 4, 1, 7, PANEL_DARK);
        fillRect(img, 13, 4, 1, 7, PANEL_DARK);
        setProtected(img, prot, 2, 4, primary);
        setPixel(img, 2, 7, GREEN_LED);
        setPixel(img, 2, 10, secondary);
        setProtected(img, prot, 13, 4, secondary);
        setPixel(img, 13, 7, primary);
        setPixel(img, 13, 10, AMBER_LED);

        // Horizontal cage separator bar
        fillRect(img, 3, 7, 10, 1, STEEL_LIGHT);

        // Dual rows of high-speed QSFP / OSFP cages
        int cols = clamp(s.portOrChipCount(), 3, 4);
        for (int i = 0; i < cols; i++) {
            int cx = 4 + i * 2;
            if (cx <= 11) {
                // Upper row
                fillRect(img, cx, 5, 2, 2, VOID_DARK);
                setPixel(img, cx, 5, STEEL);
                setPixel(img, cx + 1, 4, (i & 1) == 0 ? primary : STEEL_BRIGHT);
                // Lower row
                fillRect(img, cx, 8, 2, 2, VOID_DARK);
                setPixel(img, cx, 8, STEEL);
                setPixel(img, cx + 1, 10, (i & 1) == 0 ? secondary : STEEL_BRIGHT);
            }
        }
    }

    /**
     * Massive 2U/4U modular core L3 router chassis with line-card dividers,
     * fabric crossbar status LEDs, and bold accent trim.
     */
    private static void drawCoreRouter(BufferedImage img, boolean[][] prot, CatalogIconStyle s) {
        int primary = opaque(s.primaryAccentRgb());
        int secondary = opaque(s.secondaryAccentRgb());
        int chassis = darken(shroudForTier(s.tier()), 0.9f);
        int railHi = lighten(chassis, 1.45f);
        int lineCards = clamp(s.portOrChipCount(), 2, 4);

        // Massive 14x12 chassis with chamfered corners
        fillRect(img, 1, 2, 14, 12, chassis);
        setPixel(img, 1, 2, TRANSPARENT);
        setPixel(img, 14, 2, TRANSPARENT);
        setPixel(img, 1, 13, TRANSPARENT);
        setPixel(img, 14, 13, TRANSPARENT);

        // Top & bottom bold accent rails
        fillRect(img, 2, 2, 12, 1, railHi);
        fillRect(img, 3, 2, 10, 1, primary);
        setProtected(img, prot, 4, 2, primary);
        fillRect(img, 2, 13, 12, 1, darken(secondary, 0.8f));
        setProtected(img, prot, 11, 13, secondary);

        // Heavy side pull handles / rack flanges
        fillRect(img, 1, 3, 1, 10, STEEL_BRIGHT);
        fillRect(img, 14, 3, 1, 10, STEEL_BRIGHT);
        setPixel(img, 1, 4, HIGHLIGHT);
        setPixel(img, 14, 4, HIGHLIGHT);

        // Modular line-card bay dividers
        int bayW = 10;
        for (int i = 0; i < lineCards; i++) {
            int y = 4 + i * (lineCards == 2 ? 4 : (lineCards == 3 ? 3 : 2));
            if (y > 11) {
                break;
            }
            fillRect(img, 3, y, bayW, 1, PANEL_DARK);
            fillRect(img, 3, y + 1, bayW, 1, VOID_DARK);
            // Tiny line-card ports and handle latch
            setPixel(img, 2, y, STEEL_LIGHT);
            setPixel(img, 13, y, STEEL_LIGHT);
            for (int px = 4; px <= 10; px += 2) {
                setPixel(img, px, y + 1, STEEL);
            }
            setPixel(img, 12, y, (i == 0) ? primary : secondary);
        }

        // Central fabric crossbar status LED column
        setPixel(img, 11, 4, GREEN_LED);
        setPixel(img, 11, 6, primary);
        setPixel(img, 11, 8, secondary);
        setPixel(img, 11, 10, AMBER_LED);
    }

    /**
     * Square high-radix ceramic flip-chip BGA package with shiny silicon die centerpiece,
     * dense corner capacitor grid, and gold pin perimeter.
     */
    private static void drawSwitchAsic(BufferedImage img, boolean[][] prot, CatalogIconStyle s) {
        int primary = opaque(s.primaryAccentRgb());
        int secondary = opaque(s.secondaryAccentRgb());
        int substrate = s.tier() >= 4 ? PCB_BLACK : (s.tier() >= 2 ? CERAMIC : PCB_GREEN);
        int subBorder = darken(substrate, 0.72f);

        // Outer gold pin perimeter teeth (symmetric around 7.5)
        int[] pins = {4, 6, 9, 11};
        for (int i : pins) {
            setPixel(img, i, 1, GOLD);
            setPixel(img, i, 14, GOLD_DARK);
            setPixel(img, 1, i, GOLD);
            setPixel(img, 14, i, GOLD_DARK);
        }
        setPixel(img, 4, 1, GOLD_LIGHT);
        setPixel(img, 1, 4, GOLD_LIGHT);

        // Square ceramic flip-chip BGA substrate (chamfered corners)
        fillRect(img, 2, 2, 12, 12, substrate);
        strokeRect(img, 2, 2, 12, 12, subBorder);
        setPixel(img, 2, 2, GOLD); // Pin-1 orientation triangle
        setPixel(img, 3, 2, GOLD_LIGHT);
        setPixel(img, 13, 2, TRANSPARENT);
        setPixel(img, 2, 13, TRANSPARENT);
        setPixel(img, 13, 13, TRANSPARENT);

        // Dense corner SMD decoupling capacitor grid
        int[][] caps = {
                {4, 3}, {10, 3}, {11, 3},
                {3, 4}, {12, 4},
                {3, 10}, {12, 10},
                {4, 12}, {10, 12}, {11, 12}
        };
        for (int i = 0; i < caps.length; i++) {
            int cx = caps[i][0];
            int cy = caps[i][1];
            setPixel(img, cx, cy, (i & 1) == 0 ? TAN_CAP : NICKEL);
        }

        // Shiny silicon flip-chip die centerpiece
        int dieSize = clamp(4 + (s.portOrChipCount() >= 3 ? 2 : 0), 4, 6);
        int diePos = (SIZE - dieSize) / 2;
        fillRect(img, diePos, diePos, dieSize, dieSize, STEEL_BRIGHT);
        strokeRect(img, diePos, diePos, dieSize, dieSize, STEEL_DARK);
        // Specular diagonal wafer sheen
        for (int d = 0; d < dieSize - 1; d++) {
            setPixel(img, diePos + d, diePos, HIGHLIGHT);
            setPixel(img, diePos, diePos + d, HIGHLIGHT);
        }
        // Subtle silicon micro-grid + accent cores
        fillRect(img, diePos + 1, diePos + 1, dieSize - 2, dieSize - 2, PANEL_DARK);
        setProtected(img, prot, diePos + 1, diePos + 1, primary);
        setProtected(img, prot, diePos + dieSize - 2, diePos + dieSize - 2, secondary);
        if (dieSize >= 6) {
            setPixel(img, diePos + 2, diePos + 2, NICKEL);
            setPixel(img, diePos + 3, diePos + 3, STEEL_LIGHT);
        }
    }

    /**
     * Sleek metal SFP/SFP28/QSFP/OSFP optic transceiver body with protruding colored
     * bail-latch pull tab matching link tier.
     */
    private static void drawOpticTransceiver(BufferedImage img, boolean[][] prot, CatalogIconStyle s) {
        int primary = opaque(s.primaryAccentRgb());
        int secondary = opaque(s.secondaryAccentRgb());
        int form = Math.floorMod(s.formFactorCode(), 4); // 0=SFP, 1=QSFP, 2=QSFP-DD, 3=OSFP
        int bodyH = form == 0 ? 4 : (form <= 2 ? 5 : 6);
        int startY = (SIZE - bodyH) / 2;
        int bodyW = form >= 2 ? 10 : 9;

        // Gold host-side PCB contact tongue on left
        fillRect(img, 1, startY + 1, 2, bodyH - 2, GOLD);
        setPixel(img, 1, startY + 1, GOLD_LIGHT);
        if (bodyH >= 5) {
            setPixel(img, 1, startY + 2, GOLD_DARK);
        }

        // Sleek brushed metallic transceiver housing
        fillRect(img, 3, startY, bodyW, bodyH, STEEL_BRIGHT);
        fillRect(img, 3, startY, bodyW, 1, HIGHLIGHT);
        fillRect(img, 3, startY + bodyH - 1, bodyW, 1, STEEL_DARK);

        // Collar seam & wavelength band stripe
        fillRect(img, 3 + bodyW - 2, startY, 1, bodyH, STEEL);
        fillRect(img, 3 + bodyW - 1, startY + 1, 1, bodyH - 2, secondary);
        setProtected(img, prot, 3 + bodyW - 1, startY + 1, secondary);

        // OSFP / high-wattage thermal fin ribs on top
        if (form == 3) {
            for (int x = 4; x < 3 + bodyW - 2; x += 2) {
                setPixel(img, x, startY, STEEL_LIGHT);
                setPixel(img, x, startY + 1, PANEL_DARK);
            }
        } else if (form >= 1) {
            // Subtle label plate recess on QSFP body
            fillRect(img, 5, startY + 1, bodyW - 4, 2, NICKEL);
            setPixel(img, 6, startY + 1, STEEL_LIGHT);
        }

        // Protruding optical face bore
        int latchX = 3 + bodyW;
        fillRect(img, latchX, startY + 1, 1, bodyH - 2, VOID_DARK);

        // Colored bail-latch pull tab matching link tier
        int latchDark = darken(primary, 0.72f);
        fillRect(img, latchX, startY, 2, 1, primary);
        fillRect(img, latchX + 1, startY, 1, bodyH, primary);
        fillRect(img, latchX, startY + bodyH - 1, 2, 1, latchDark);
        // Inner open loop hole for authentic bail silhouette
        if (bodyH >= 5) {
            setPixel(img, latchX, startY + 2, TRANSPARENT);
        }
        setProtected(img, prot, latchX + 1, startY, primary);
        if (latchX + 2 < SIZE) {
            setPixel(img, latchX + 2, startY + (bodyH / 2), primary);
        }
    }

    /**
     * Clean angled coiled shielded copper pair, translucent quartz fiber strand,
     * wide multi-fiber ribbon bundle, or braided twinax loop.
     */
    private static void drawCableMaterial(BufferedImage img, boolean[][] prot, CatalogIconStyle s) {
        int primary = opaque(s.primaryAccentRgb());
        int secondary = opaque(s.secondaryAccentRgb());
        int form = Math.floorMod(s.formFactorCode(), 4);

        if (form == 0) {
            // Shielded copper twisted-pair coil (continuous closed loop)
            int[] loopX = {5, 6, 7, 8, 9, 10, 11, 11, 11, 11, 10, 9, 8, 7, 6, 5, 4, 4, 4, 4};
            int[] loopY = {4, 3, 3, 3, 3, 4, 5, 6, 7, 8, 9, 10, 10, 10, 10, 10, 9, 8, 7, 6};
            for (int i = 0; i < loopX.length; i++) {
                int x = loopX[i];
                int y = loopY[i];
                int c = (i & 1) == 0 ? COPPER : COPPER_LIGHT;
                setPixel(img, x, y, c);
                setPixel(img, x, Math.min(13, y + 1), COPPER_DARK);
            }
            // Close top-left shoulder cleanly
            setPixel(img, 4, 5, COPPER);
            setPixel(img, 5, 4, COPPER_LIGHT);
            setPixel(img, 11, 5, COPPER_LIGHT);
            // Clear clean oval inner hole
            fillRect(img, 5, 5, 5, 4, TRANSPARENT);
            // Secondary jacket collar & stripped gold copper conductor tips
            fillRect(img, 3, 10, 3, 2, SLATE);
            setProtected(img, prot, 4, 11, primary);
            setPixel(img, 2, 11, GOLD);
            setPixel(img, 2, 12, GOLD_LIGHT);
            setPixel(img, 12, 5, COPPER);
            setProtected(img, prot, 12, 4, secondary);
            setPixel(img, 13, 3, COPPER_LIGHT);
        } else if (form == 1) {
            // Translucent quartz optical fiber strand coil
            int[][] pts = {
                    {6, 3}, {7, 3}, {8, 3}, {9, 3}, {10, 4},
                    {11, 5}, {11, 6}, {11, 7}, {10, 8}, {9, 9},
                    {8, 10}, {7, 10}, {6, 10}, {5, 9}, {4, 8},
                    {4, 7}, {4, 6}, {5, 5}, {5, 4}
            };
            for (int i = 0; i < pts.length; i++) {
                int x = pts[i][0];
                int y = pts[i][1];
                int c = (i % 4 == 0) ? QUARTZ_LIGHT : ((i & 1) == 0 ? QUARTZ_BASE : QUARTZ_DEEP);
                setPixel(img, x, y, c);
            }
            // Highlight arc & ceramic ferrule end-caps
            setPixel(img, 7, 4, QUARTZ_LIGHT);
            setPixel(img, 8, 4, primary);
            setProtected(img, prot, 8, 4, primary);
            setPixel(img, 3, 9, NICKEL);
            setPixel(img, 2, 10, HIGHLIGHT);
            setPixel(img, 12, 7, secondary);
            setProtected(img, prot, 12, 7, secondary);
            setPixel(img, 13, 8, HIGHLIGHT);
        } else if (form == 2) {
            // Wide multi-fiber flat ribbon bundle sweeping diagonally
            int strands = clamp(s.portOrChipCount(), 3, 4);
            for (int i = 0; i < 10; i++) {
                int x = 2 + i;
                int baseY = 10 - (i / 2);
                for (int r = 0; r < strands; r++) {
                    int y = baseY - r;
                    if (y >= 2 && y <= 13 && x >= 1 && x <= 14) {
                        int c = (r == 0) ? primary
                                : ((r == strands - 1) ? secondary
                                : ((r & 1) == 0 ? lighten(primary, 1.25f) : STEEL_BRIGHT));
                        setPixel(img, x, y, c);
                    }
                }
            }
            // Heat-shrink retention collars across ribbon
            fillRect(img, 4, 7, 2, strands, PANEL_DARK);
            fillRect(img, 9, 4, 2, strands, PANEL_DARK);
            setPixel(img, 4, 7, NICKEL);
            setPixel(img, 9, 4, NICKEL);
            setProtected(img, prot, 2, 10, primary);
            setProtected(img, prot, 11, 5 - Math.min(2, strands - 1), secondary);
        } else {
            // Braided armored twinax / trunk cable loop
            int base = darken(primary, 0.78f);
            int hi = lighten(primary, 1.3f);
            int[][] pts = {
                    {5, 3}, {6, 3}, {7, 3}, {8, 3}, {9, 3}, {10, 4},
                    {11, 5}, {12, 6}, {12, 7}, {11, 8}, {10, 9},
                    {9, 10}, {8, 10}, {7, 10}, {6, 10}, {5, 10},
                    {4, 9}, {3, 8}, {3, 7}, {3, 6}, {4, 5}, {4, 4}
            };
            for (int i = 0; i < pts.length; i++) {
                int x = pts[i][0];
                int y = pts[i][1];
                int c = (i % 3 == 0) ? hi : ((i % 3 == 1) ? base : STEEL_LIGHT);
                setPixel(img, x, y, c);
                if (y + 1 < 13 && (i >= 10 && i <= 16)) {
                    setPixel(img, x, y + 1, PANEL_DARK);
                }
            }
            // Metallic connector sleeves
            fillRect(img, 10, 10, 3, 2, STEEL_BRIGHT);
            setProtected(img, prot, 11, 10, primary);
            fillRect(img, 2, 10, 2, 2, NICKEL);
            setProtected(img, prot, 2, 11, secondary);
        }
    }

    // -------------------------------------------------------------------------
    // Shared geometry & palette helpers
    // -------------------------------------------------------------------------

    private static void drawPcieBracket(BufferedImage img, int topY, int bottomY) {
        // Bent top flange tab on X=0 (strictly never touches (0,0))
        int tabY = Math.max(1, topY - 1);
        setPixel(img, 0, tabY, HIGHLIGHT);
        setPixel(img, 1, tabY, STEEL_BRIGHT);
        for (int y = topY; y <= bottomY; y++) {
            int color = (y == topY || y == bottomY) ? STEEL_LIGHT : STEEL_BRIGHT;
            setPixel(img, 1, y, color);
        }
        if (bottomY - topY >= 6) {
            setPixel(img, 1, topY + 2, STEEL);
            setPixel(img, 1, bottomY - 2, STEEL);
        }
    }

    private static void drawPcieEdge(BufferedImage img, int y, int startX, int endX, boolean keyNotch) {
        for (int x = startX; x <= endX; x++) {
            if (keyNotch && x == startX + 1) {
                setPixel(img, x, y, TRANSPARENT);
                continue;
            }
            setPixel(img, x, y, (x & 1) == 1 ? GOLD_LIGHT : GOLD);
        }
    }

    private static int pcbForTier(int tier) {
        return switch (Math.max(1, tier)) {
            case 1 -> PCB_GREEN;
            case 2 -> PCB_TEAL;
            case 3 -> PCB_NAVY;
            case 4 -> PCB_BLACK;
            case 5 -> PCB_CRIMSON;
            default -> CERAMIC_DARK;
        };
    }

    private static int shroudForTier(int tier) {
        return switch (Math.max(1, tier)) {
            case 1 -> STEEL_DARK;
            case 2 -> SLATE;
            case 3 -> ANTHRACITE;
            case 4 -> PANEL_DARK;
            case 5 -> BG_DEEP;
            default -> VOID_DARK;
        };
    }

    private static BufferedImage blank16() {
        return new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
    }

    private static void setPixel(BufferedImage img, int x, int y, int argb) {
        if (x >= 0 && x < SIZE && y >= 0 && y < SIZE) {
            img.setRGB(x, y, argb);
        }
    }

    private static void setProtected(BufferedImage img, boolean[][] prot, int x, int y, int argb) {
        if (x >= 0 && x < SIZE && y >= 0 && y < SIZE) {
            img.setRGB(x, y, argb);
            prot[x][y] = true;
        }
    }

    private static void fillRect(BufferedImage img, int x, int y, int w, int h, int argb) {
        int xEnd = Math.min(SIZE, x + w);
        int yEnd = Math.min(SIZE, y + h);
        int xStart = Math.max(0, x);
        int yStart = Math.max(0, y);
        for (int yy = yStart; yy < yEnd; yy++) {
            for (int xx = xStart; xx < xEnd; xx++) {
                img.setRGB(xx, yy, argb);
            }
        }
    }

    private static void strokeRect(BufferedImage img, int x, int y, int w, int h, int argb) {
        fillRect(img, x, y, w, 1, argb);
        fillRect(img, x, y + h - 1, w, 1, argb);
        fillRect(img, x, y, 1, h, argb);
        fillRect(img, x + w - 1, y, 1, h, argb);
    }

    private static void clearCorners(BufferedImage img) {
        img.setRGB(0, 0, TRANSPARENT);
        img.setRGB(SIZE - 1, 0, TRANSPARENT);
        img.setRGB(0, SIZE - 1, TRANSPARENT);
        img.setRGB(SIZE - 1, SIZE - 1, TRANSPARENT);
    }

    private static void ensureMinTransparency(BufferedImage img) {
        int transparentCount = countTransparent(img);
        if (transparentCount >= MIN_TRANSPARENT_PIXELS) {
            return;
        }
        // Trim outermost ring if ever needed (corners are already transparent).
        for (int i = 1; i < SIZE - 1 && transparentCount < MIN_TRANSPARENT_PIXELS; i++) {
            transparentCount += clearIfOpaque(img, i, 0);
            transparentCount += clearIfOpaque(img, i, SIZE - 1);
            transparentCount += clearIfOpaque(img, 0, i);
            transparentCount += clearIfOpaque(img, SIZE - 1, i);
        }
    }

    private static int clearIfOpaque(BufferedImage img, int x, int y) {
        if ((img.getRGB(x, y) >>> 24) != 0) {
            img.setRGB(x, y, TRANSPARENT);
            return 1;
        }
        return 0;
    }

    private static int countTransparent(BufferedImage img) {
        int count = 0;
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                if ((img.getRGB(x, y) >>> 24) == 0) {
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * Deterministically encodes all 7 fields of {@link CatalogIconStyle} into subtle monochrome
     * luminance deltas ({@code +/- 6..18}) across up to {@value #MAX_SIGNATURE_PIXELS} opaque
     * interior substrate pixels so the resulting SHA-256 hash is globally unique without altering
     * silhouettes, transparent borders, or protected primary/secondary accent pixels.
     */
    private static void applySilkscreenSignature(BufferedImage img, boolean[][] prot, CatalogIconStyle s) {
        int[] xs = new int[SIZE * SIZE];
        int[] ys = new int[SIZE * SIZE];
        int count = 0;

        // Pass 1: strictly 4-connected interior opaque pixels (best visual subtlety).
        for (int y = 1; y < SIZE - 1; y++) {
            for (int x = 1; x < SIZE - 1; x++) {
                if (!prot[x][y] && isFullyOpaqueInterior(img, x, y)) {
                    xs[count] = x;
                    ys[count] = y;
                    count++;
                }
            }
        }
        // Pass 2: fallback for slender silhouettes (e.g. cables/transceivers).
        if (count < MAX_SIGNATURE_PIXELS) {
            for (int y = 1; y < SIZE - 1 && count < xs.length; y++) {
                for (int x = 1; x < SIZE - 1 && count < xs.length; x++) {
                    if (!prot[x][y] && (img.getRGB(x, y) >>> 24) == 0xFF && !isFullyOpaqueInterior(img, x, y)) {
                        xs[count] = x;
                        ys[count] = y;
                        count++;
                    }
                }
            }
        }
        if (count == 0) {
            return;
        }

        // Build two independent 64-bit SplitMix64 hashes mixing ALL 7 descriptor fields.
        long h1 = mix64(0x9E3779B97F4A7C15L ^ (s.archetype().ordinal() * 0xBF58476D1CE4E5B9L));
        h1 = mix64(h1 ^ s.tier());
        h1 = mix64(h1 ^ ((long) s.primaryAccentRgb() << 1));
        h1 = mix64(h1 ^ ((long) s.secondaryAccentRgb() << 7));
        h1 = mix64(h1 ^ ((long) s.formFactorCode() * 0x94D049BB133111EBL));
        h1 = mix64(h1 ^ ((long) s.portOrChipCount() * 0x517CC1B727220A95L));
        h1 = mix64(h1 ^ ((long) s.variantSeed() * 0xD6E8FEB86659FD93L));

        long h2 = mix64(0xA24BAED4963EE407L ^ (s.variantSeed() * 0x9E3779B97F4A7C15L));
        h2 = mix64(h2 ^ ((long) s.secondaryAccentRgb() << 3));
        h2 = mix64(h2 ^ ((long) s.primaryAccentRgb() << 11));
        h2 = mix64(h2 ^ ((long) s.portOrChipCount() << 19));
        h2 = mix64(h2 ^ ((long) s.formFactorCode() << 27));
        h2 = mix64(h2 ^ ((long) s.tier() << 35));
        h2 = mix64(h2 ^ ((long) s.archetype().ordinal() << 43));

        // Deterministic stride selection so silkscreen marks spread cleanly across the body.
        int target = Math.min(MAX_SIGNATURE_PIXELS, count);
        int start = Math.floorMod((int) (h1 ^ (h1 >>> 32)), count);
        int step = coprimeStep(count, 3 + Math.floorMod((int) h2, Math.max(1, count - 2)));

        long streamA = h1;
        long streamB = h2;
        int idx = start;
        for (int i = 0; i < target; i++) {
            int px = xs[idx];
            int py = ys[idx];
            streamA = mix64(streamA + 0x9E3779B97F4A7C15L);
            streamB = mix64(streamB + 0xD1B54A32D192ED03L);
            long token = streamA ^ Long.rotateLeft(streamB, 17);

            int argb = img.getRGB(px, py);
            int r = (argb >>> 16) & 0xFF;
            int g = (argb >>> 8) & 0xFF;
            int b = argb & 0xFF;
            int lum = (r + g + b) / 3;

            int mag = 6 + Math.floorMod(token, 13); // 6..18 inclusive (13 distinct levels)
            boolean lighten = lum < 22 || (lum <= 233 && ((token >>> 63) == 0L));
            int delta = lighten ? mag : -mag;

            int nr = clamp(r + delta, 0, 255);
            int ng = clamp(g + delta, 0, 255);
            int nb = clamp(b + delta, 0, 255);
            img.setRGB(px, py, 0xFF000000 | (nr << 16) | (ng << 8) | nb);

            idx = (idx + step) % count;
        }
    }

    private static boolean isFullyOpaqueInterior(BufferedImage img, int x, int y) {
        return (img.getRGB(x, y) >>> 24) == 0xFF
                && (img.getRGB(x - 1, y) >>> 24) == 0xFF
                && (img.getRGB(x + 1, y) >>> 24) == 0xFF
                && (img.getRGB(x, y - 1) >>> 24) == 0xFF
                && (img.getRGB(x, y + 1) >>> 24) == 0xFF;
    }

    private static int coprimeStep(int n, int candidate) {
        if (n <= 1) {
            return 1;
        }
        int step = Math.max(1, candidate % n);
        while (gcd(step, n) != 1) {
            step = (step + 1) % n;
            if (step == 0) {
                step = 1;
            }
        }
        return step;
    }

    private static int gcd(int a, int b) {
        int x = a;
        int y = b;
        while (y != 0) {
            int t = x % y;
            x = y;
            y = t;
        }
        return Math.abs(x);
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static int opaque(int rgb) {
        return 0xFF000000 | (rgb & 0xFFFFFF);
    }

    private static int darken(int argb, float factor) {
        int r = clamp(Math.round(((argb >>> 16) & 0xFF) * factor), 0, 255);
        int g = clamp(Math.round(((argb >>> 8) & 0xFF) * factor), 0, 255);
        int b = clamp(Math.round((argb & 0xFF) * factor), 0, 255);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static int lighten(int argb, float factor) {
        int r = clamp(Math.round(((argb >>> 16) & 0xFF) * factor), 0, 255);
        int g = clamp(Math.round(((argb >>> 8) & 0xFF) * factor), 0, 255);
        int b = clamp(Math.round((argb & 0xFF) * factor), 0, 255);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
