package de.mts.beyondstorage.neoforge.datagen.texture;

import java.awt.image.BufferedImage;

/**
 * Generates crisp 16x16 industrial datacenter ARGB item icons for:
 * <ul>
 *     <li>GPUs (11 PCIe + 4 SXM)</li>
 *     <li>PCIe / SAS / NVMe expansion cards (11, incl. 3 HBAs, 2 NVMe expanders, 2 M.2 carriers)</li>
 *     <li>Peripherals ({@code ap_transceiver_t2..t4}, {@code extractor_core_t3..t6}, {@code network_tablet}, {@code rack_terminal})</li>
 *     <li>2D cosmetic bezel icons (10, strictly {@code 14x6} at {@code X=1..14, Y=5..10})</li>
 *     <li>Storage cluster front modules (5: {@code front_blank}, {@code front_fan}, {@code front_bay_lff/sff/nvme})</li>
 * </ul>
 * Self-contained with zero cross-imports to other classes in {@code datagen.texture}.
 */
public final class ExpansionAndPeriphIconDrawer {
    // Tier accent tokens
    private static final int T1 = 0xFF8B98AB;
    private static final int T2 = 0xFFC87D4B;
    private static final int T3 = 0xFFD4A745;
    private static final int T4 = 0xFF22D3EE;
    private static final int T5 = 0xFFA855F7;
    private static final int T6 = 0xFFF43F5E;

    // Datacenter material palette
    private static final int TRANSPARENT = 0x00000000;
    private static final int VOID_DARK = 0xFF0C0E12;
    private static final int BG_DEEP = 0xFF0F1115;
    private static final int PANEL_DARK = 0xFF151920;
    private static final int ANTHRACITE = 0xFF1A1E26;
    private static final int SLATE = 0xFF232934;
    private static final int STEEL = 0xFF3B4454;
    private static final int STEEL_LIGHT = 0xFF556175;
    private static final int STEEL_BRIGHT = 0xFF94A3B8;
    private static final int NICKEL = 0xFFCBD5E1;
    private static final int HIGHLIGHT = 0xFFE8EEF5;

    private static final int COPPER = 0xFFC87D4B;
    private static final int COPPER_DARK = 0xFF9A5B32;
    private static final int COPPER_SPEC = 0xFFD99566;
    private static final int GOLD = 0xFFD4A745;
    private static final int GOLD_LIGHT = 0xFFECC666;
    private static final int GOLD_DARK = 0xFF9E7727;

    private static final int PCB_GREEN = 0xFF1E4D3B;
    private static final int PCB_GREEN_DARK = 0xFF143528;
    private static final int PCB_DARK = 0xFF142A36;
    private static final int PCB_BLACK = 0xFF11161F;

    private static final int CRIMSON = 0xFFE11D48;
    private static final int CRIMSON_DARK = 0xFF9F1239;
    private static final int THINK_RED = 0xFFDC2626;
    private static final int EMERALD = 0xFF10B981;
    private static final int EMERALD_DARK = 0xFF047857;
    private static final int CYAN = 0xFF22D3EE;
    private static final int CYAN_DIM = 0xFF0E7490;
    private static final int BLUE_LED = 0xFF3B82F6;
    private static final int PIEZO_VIOLET = 0xFFA855F7;
    private static final int PIEZO_DARK = 0xFF6B21A8;

    private static final int BEZEL_PE_DARK = 0xFF1E242E;
    private static final int BEZEL_PE_MID = 0xFF64748B;
    private static final int BEZEL_PE_LIGHT = 0xFF94A3B8;
    private static final int BEZEL_UNIFI_ALU = 0xFFD1D8E2;
    private static final int BEZEL_UNIFI_HI = 0xFFE6ECF3;
    private static final int BEZEL_UNIFI_SH = 0xFFA2ACB9;
    private static final int OBSIDIAN_DARK = 0xFF0E1117;
    private static final int OBSIDIAN_MID = 0xFF1B2029;

    private ExpansionAndPeriphIconDrawer() {
    }

    // -------------------------------------------------------------------------
    // Public API
    // -------------------------------------------------------------------------

    /**
     * Draws one of the 15 GPU icons (11 PCIe + 4 SXM), or returns {@code null} for unknown names.
     */
    public static BufferedImage drawGpu(String name) {
        if (name == null) {
            return null;
        }
        return switch (name) {
            // Low-Profile PCIe (1)
            case "gpu_vidia_t4" -> drawGpuT4();
            // Single-Slot FH PCIe (5)
            case "gpu_vidia_k80" -> drawGpuK80();
            case "gpu_mbc_mi50" -> drawGpuMi50();
            case "gpu_vidia_p40" -> drawGpuP40();
            case "gpu_mbc_mi100" -> drawGpuMi100();
            case "gpu_vidia_v100" -> drawGpuV100();
            // Dual-Slot FH PCIe (5)
            case "gpu_mbc_mi210" -> drawGpuMi210();
            case "gpu_vidia_a100" -> drawGpuA100();
            case "gpu_vidia_h100" -> drawGpuH100();
            case "gpu_mbc_mi300x" -> drawGpuMi300x();
            case "gpu_vidia_b200" -> drawGpuB200();
            // SXM Mezzanine (4)
            case "gpu_vidia_v100_sxm2" -> drawGpuSxmV100();
            case "gpu_vidia_a100_sxm" -> drawGpuSxmA100();
            case "gpu_vidia_h100_sxm" -> drawGpuSxmH100();
            case "gpu_vidia_b200_sxm" -> drawGpuSxmB200();
            default -> null;
        };
    }

    /**
     * Draws one of the 11 PCIe/SAS/NVMe expansion card icons, or returns {@code null} for unknown names.
     */
    public static BufferedImage drawCard(String name) {
        if (name == null) {
            return null;
        }
        return switch (name) {
            case "card_hba_sata_8" -> drawCardHbaSata8();
            case "card_hba_sas_16" -> drawCardHbaSas16();
            case "card_hba_sas_32" -> drawCardHbaSas32();
            case "card_nvme_expander_8" -> drawCardNvmeExpander8();
            case "card_nvme_expander_16" -> drawCardNvmeExpander16();
            case "card_nvme_carrier_4" -> drawCardNvmeCarrier4();
            case "card_nvme_carrier_8" -> drawCardNvmeCarrier8();
            case "card_nic_offload" -> drawCardNicOffload();
            case "card_clock_overdrive" -> drawCardClockOverdrive();
            case "card_eco_controller" -> drawCardEcoController();
            case "card_research_coproc" -> drawCardResearchCoproc();
            default -> null;
        };
    }

    /**
     * Draws one of the 5 storage cluster front module icons, or returns {@code null} for unknown names.
     */
    public static BufferedImage drawFrontModule(String name) {
        if (name == null) {
            return null;
        }
        return switch (name) {
            case "front_blank" -> drawFrontBlank();
            case "front_fan" -> drawFrontFan();
            case "front_bay_lff" -> drawFrontBayLff();
            case "front_bay_sff" -> drawFrontBaySff();
            case "front_bay_nvme" -> drawFrontBayNvme();
            default -> null;
        };
    }

    /**
     * Draws one of the 9 peripheral icons ({@code ap_transceiver_t2..t4},
     * {@code extractor_core_t3..t6}, {@code network_tablet}, {@code rack_terminal}),
     * or returns {@code null} for unknown names.
     */
    public static BufferedImage drawPeripheral(String name) {
        if (name == null) {
            return null;
        }
        return switch (name) {
            case "ap_transceiver_t2" -> drawApTransceiverT2();
            case "ap_transceiver_t3" -> drawApTransceiverT3();
            case "ap_transceiver_t4" -> drawApTransceiverT4();
            case "extractor_core_t3" -> drawExtractorCore(3, T3);
            case "extractor_core_t4" -> drawExtractorCore(4, T4);
            case "extractor_core_t5" -> drawExtractorCore(5, T5);
            case "extractor_core_t6" -> drawExtractorCore(6, T6);
            case "network_tablet" -> drawNetworkTablet();
            case "rack_terminal" -> drawRackTerminal();
            default -> null;
        };
    }

    /**
     * Draws one of the 5 flat 2D bezel item icons (strictly {@code 14x6} at {@code X=1..14, Y=5..10}),
     * or returns {@code null} for unknown names.
     */
    public static BufferedImage drawBezelIcon(String name) {
        if (name == null) {
            return null;
        }
        return switch (name) {
            case "bezel_proline" -> drawBezelProline();
            case "bezel_poweredge" -> drawBezelPoweredge();
            case "bezel_thinksys" -> drawBezelThinksys();
            case "bezel_unifi_alu" -> drawBezelUnifiAlu();
            case "bezel_obsidian_mesh" -> drawBezelObsidianMesh();
            case "bezel_supermicro" -> drawBezelSupermicro();
            case "bezel_cisco_ucs" -> drawBezelCiscoUcs();
            case "bezel_fujitsu_primergy" -> drawBezelFujitsuPrimergy();
            case "bezel_ibm_power" -> drawBezelIbmPower();
            case "bezel_apple_xserve" -> drawBezelAppleXserve();
            default -> null;
        };
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static BufferedImage blank16() {
        return new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
    }

    private static void setPixel(BufferedImage img, int x, int y, int argb) {
        if (x >= 0 && x < 16 && y >= 0 && y < 16) {
            img.setRGB(x, y, argb);
        }
    }

    private static void fillRect(BufferedImage img, int x, int y, int w, int h, int argb) {
        int xEnd = Math.min(16, x + w);
        int yEnd = Math.min(16, y + h);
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

    /**
     * Draws a silver L-shaped PCIe slot bracket at {@code X=1} with a top flange tab at {@code X=0}.
     */
    private static void drawPcieBracket(BufferedImage img, int topY, int bottomY) {
        // Bent top retention tab on X=0 (never touches (0,0))
        setPixel(img, 0, Math.max(1, topY - 1), HIGHLIGHT);
        setPixel(img, 1, Math.max(1, topY - 1), STEEL_BRIGHT);
        // Vertical bracket face along X=1
        for (int y = topY; y <= bottomY; y++) {
            int color = (y == topY || y == bottomY) ? STEEL_LIGHT : STEEL_BRIGHT;
            setPixel(img, 1, y, color);
        }
        // Subtle ventilation cutouts / screw notch
        if (bottomY - topY >= 6) {
            setPixel(img, 1, topY + 2, STEEL);
            setPixel(img, 1, bottomY - 2, STEEL);
        }
    }

    /**
     * Draws the short gold PCIe x16 edge connector strictly at {@code X=3..9} with a transparent
     * key notch at {@code X=4}.
     */
    private static void drawPcieX16Finger(BufferedImage img, int y) {
        setPixel(img, 3, y, GOLD);
        setPixel(img, 4, y, TRANSPARENT);
        for (int x = 5; x <= 9; x++) {
            setPixel(img, x, y, (x & 1) == 1 ? GOLD_LIGHT : GOLD);
        }
    }

    /**
     * Draws the short gold PCIe x8 edge connector strictly at {@code X=3..7} with a transparent
     * key notch at {@code X=4}.
     */
    private static void drawPcieX8Finger(BufferedImage img, int y) {
        setPixel(img, 3, y, GOLD);
        setPixel(img, 4, y, TRANSPARENT);
        setPixel(img, 5, y, GOLD_LIGHT);
        setPixel(img, 6, y, GOLD);
        setPixel(img, 7, y, GOLD_DARK);
    }

    /**
     * Draws a crisp circular/octagonal blower fan impeller inside the shroud.
     */
    private static void drawBlowerFan(BufferedImage img, int x, int y, int size, int bladeColor, int hubColor) {
        fillRect(img, x, y, size, size, VOID_DARK);
        // Round off the 4 corners with dark slate so the cavity reads circular
        setPixel(img, x, y, SLATE);
        setPixel(img, x + size - 1, y, SLATE);
        setPixel(img, x, y + size - 1, SLATE);
        setPixel(img, x + size - 1, y + size - 1, SLATE);
        if (size == 4) {
            setPixel(img, x + 1, y, bladeColor);
            setPixel(img, x + 2, y + 1, bladeColor);
            setPixel(img, x, y + 2, bladeColor);
            setPixel(img, x + 3, y + 1, bladeColor);
            setPixel(img, x + 1, y + 3, bladeColor);
            setPixel(img, x + 2, y + 2, bladeColor);
            fillRect(img, x + 1, y + 1, 2, 2, hubColor);
        } else {
            // 5x5 or larger
            int cx = x + size / 2;
            int cy = y + size / 2;
            for (int i = 1; i < size - 1; i++) {
                setPixel(img, cx, y + i, bladeColor);
                setPixel(img, x + i, cy, bladeColor);
            }
            setPixel(img, cx - 1, cy - 1, STEEL);
            setPixel(img, cx + 1, cy + 1, STEEL);
            setPixel(img, cx + 1, cy - 1, STEEL);
            setPixel(img, cx - 1, cy + 1, STEEL);
            setPixel(img, cx, cy, hubColor);
        }
    }

    // -------------------------------------------------------------------------
    // 1. GPUs (11 PCIe + 4 SXM)
    // -------------------------------------------------------------------------

    /** Low-Profile PCIe: 14x6 body (X=1..14, Y=5..10), finger Y=11, blower fan. */
    private static BufferedImage drawGpuT4() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 5, 10);
        // Compact matte dark charcoal shroud
        fillRect(img, 2, 5, 13, 6, ANTHRACITE);
        fillRect(img, 2, 5, 13, 1, STEEL);
        fillRect(img, 2, 10, 13, 1, VOID_DARK);
        fillRect(img, 14, 6, 1, 4, BG_DEEP);
        // Cooling fin grooves left of blower
        fillRect(img, 3, 6, 5, 1, SLATE);
        fillRect(img, 3, 8, 5, 1, SLATE);
        fillRect(img, 3, 9, 4, 1, PANEL_DARK);
        // Subtle emerald brand pip
        setPixel(img, 3, 7, EMERALD);
        setPixel(img, 4, 7, EMERALD_DARK);
        setPixel(img, 6, 7, STEEL_LIGHT);
        // Compact 4x4 blower fan
        drawBlowerFan(img, 9, 6, 4, STEEL_LIGHT, STEEL_BRIGHT);
        drawPcieX16Finger(img, 11);
        return img;
    }

    /** Single-Slot FH: 15x8 body (X=1..15, Y=4..11), finger Y=12, classic dual-deck blower. */
    private static BufferedImage drawGpuK80() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 4, 11);
        fillRect(img, 2, 4, 14, 8, SLATE);
        fillRect(img, 2, 4, 14, 1, STEEL_LIGHT);
        fillRect(img, 2, 11, 14, 1, VOID_DARK);
        fillRect(img, 2, 5, 1, 6, ANTHRACITE);
        // Dark ribbed intake deck
        fillRect(img, 3, 5, 6, 5, ANTHRACITE);
        for (int y = 6; y <= 9; y += 2) {
            fillRect(img, 4, y, 4, 1, STEEL);
        }
        // Silver badge bar + emerald K80 pin
        fillRect(img, 3, 10, 5, 1, STEEL_BRIGHT);
        setPixel(img, 3, 5, EMERALD);
        setPixel(img, 4, 5, EMERALD);
        // Rear blower fan + power notch
        drawBlowerFan(img, 10, 5, 5, STEEL_LIGHT, HIGHLIGHT);
        fillRect(img, 13, 4, 2, 1, BG_DEEP);
        drawPcieX16Finger(img, 12);
        return img;
    }

    /** Single-Slot FH: 15x8, matte black + #E11D48 crimson stripe. */
    private static BufferedImage drawGpuMi50() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 4, 11);
        fillRect(img, 2, 4, 14, 8, PANEL_DARK);
        fillRect(img, 2, 4, 14, 1, ANTHRACITE);
        fillRect(img, 2, 11, 14, 1, VOID_DARK);
        // Top crimson stripe + rear exhaust trim
        fillRect(img, 3, 5, 12, 1, CRIMSON);
        fillRect(img, 15, 5, 1, 6, CRIMSON_DARK);
        // Recessed horizontal airflow slits
        fillRect(img, 3, 7, 10, 1, VOID_DARK);
        fillRect(img, 3, 9, 10, 1, VOID_DARK);
        fillRect(img, 4, 8, 8, 1, SLATE);
        // Gunmetal center Instinct plate
        fillRect(img, 6, 6, 4, 4, ANTHRACITE);
        setPixel(img, 7, 7, CRIMSON);
        setPixel(img, 8, 8, STEEL_LIGHT);
        drawPcieX16Finger(img, 12);
        return img;
    }

    /** Single-Slot FH: 15x8, anthracite blower shroud + large right blower fan. */
    private static BufferedImage drawGpuP40() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 4, 11);
        fillRect(img, 2, 4, 14, 8, ANTHRACITE);
        fillRect(img, 2, 4, 14, 1, STEEL_BRIGHT);
        fillRect(img, 2, 11, 14, 1, VOID_DARK);
        fillRect(img, 15, 5, 1, 6, BG_DEEP);
        // Angled intake chevron ribs on left
        fillRect(img, 3, 5, 5, 5, BG_DEEP);
        setPixel(img, 3, 6, STEEL_LIGHT);
        setPixel(img, 4, 7, STEEL_LIGHT);
        setPixel(img, 5, 8, STEEL_LIGHT);
        setPixel(img, 5, 5, STEEL_LIGHT);
        setPixel(img, 6, 6, STEEL_LIGHT);
        setPixel(img, 7, 7, STEEL_LIGHT);
        // Subtle silver/gold P-series trim badge
        fillRect(img, 3, 10, 3, 1, GOLD);
        setPixel(img, 7, 10, EMERALD);
        // Large 5x5 blower impeller
        drawBlowerFan(img, 9, 5, 5, STEEL_BRIGHT, NICKEL);
        setPixel(img, 11, 7, ANTHRACITE);
        drawPcieX16Finger(img, 12);
        return img;
    }

    /** Single-Slot FH: 15x8, matte black + bold #E11D48 crimson band & chevron. */
    private static BufferedImage drawGpuMi100() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 4, 11);
        fillRect(img, 2, 4, 14, 8, OBSIDIAN_DARK);
        fillRect(img, 2, 11, 14, 1, VOID_DARK);
        // Bold crimson top band + diagonal right chevron
        fillRect(img, 2, 4, 10, 1, CRIMSON);
        fillRect(img, 12, 4, 4, 1, STEEL_LIGHT);
        setPixel(img, 11, 6, CRIMSON);
        setPixel(img, 12, 7, CRIMSON);
        setPixel(img, 13, 8, CRIMSON);
        setPixel(img, 12, 9, CRIMSON);
        setPixel(img, 11, 10, CRIMSON);
        // Dense vertical heatsink fin matrix
        for (int x = 3; x <= 9; x += 2) {
            fillRect(img, x, 6, 1, 4, STEEL);
            setPixel(img, x, 6, STEEL_LIGHT);
        }
        // Corner rivets
        setPixel(img, 3, 10, STEEL_BRIGHT);
        setPixel(img, 14, 10, STEEL_BRIGHT);
        setPixel(img, 14, 5, CRIMSON_DARK);
        drawPcieX16Finger(img, 12);
        return img;
    }

    /** Single-Slot FH: 15x8, passive Volta datacenter shroud (graphite + gold accents). */
    private static BufferedImage drawGpuV100() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 4, 11);
        fillRect(img, 2, 4, 14, 8, STEEL);
        fillRect(img, 2, 4, 14, 1, STEEL_BRIGHT);
        fillRect(img, 2, 11, 14, 1, SLATE);
        // Inner graphite recessed plate
        fillRect(img, 3, 5, 11, 6, ANTHRACITE);
        // Passive gold accent bars (Volta signature)
        fillRect(img, 3, 5, 11, 1, GOLD);
        fillRect(img, 4, 10, 5, 1, GOLD_DARK);
        // Fine horizontal cooling fins
        fillRect(img, 4, 7, 9, 1, STEEL_LIGHT);
        fillRect(img, 4, 8, 9, 1, BG_DEEP);
        // Rear exhaust louver
        fillRect(img, 14, 5, 2, 6, VOID_DARK);
        fillRect(img, 15, 6, 1, 4, STEEL_LIGHT);
        setPixel(img, 11, 10, GOLD_LIGHT);
        drawPcieX16Finger(img, 12);
        return img;
    }

    /** Dual-Slot FH: 15x10 (X=1..15, Y=3..12), finger Y=13, matte black + crimson stripes. */
    private static BufferedImage drawGpuMi210() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 3, 12);
        fillRect(img, 2, 3, 14, 10, OBSIDIAN_DARK);
        fillRect(img, 2, 3, 14, 1, ANTHRACITE);
        fillRect(img, 2, 12, 14, 1, VOID_DARK);
        // Twin crimson racing stripes top & bottom
        fillRect(img, 3, 4, 12, 1, CRIMSON);
        fillRect(img, 3, 11, 12, 1, CRIMSON);
        // Vertical crimson emblem bar left
        fillRect(img, 3, 6, 1, 4, CRIMSON);
        // Twin recessed heatsink fin bays
        fillRect(img, 5, 6, 9, 4, VOID_DARK);
        for (int x = 5; x <= 13; x += 2) {
            fillRect(img, x, 6, 1, 4, STEEL);
        }
        fillRect(img, 9, 6, 1, 4, SLATE);
        // Rear vent grill
        fillRect(img, 15, 4, 1, 8, BG_DEEP);
        setPixel(img, 15, 6, CRIMSON_DARK);
        setPixel(img, 15, 9, CRIMSON_DARK);
        drawPcieX16Finger(img, 13);
        return img;
    }

    /** Dual-Slot FH: 15x10, passive titanium/graphite A100 shroud + gold center bar. */
    private static BufferedImage drawGpuA100() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 3, 12);
        fillRect(img, 2, 3, 14, 10, STEEL);
        fillRect(img, 2, 3, 14, 1, NICKEL);
        fillRect(img, 2, 12, 14, 1, SLATE);
        // Matte chamfered vent core
        fillRect(img, 3, 5, 11, 6, ANTHRACITE);
        for (int y = 5; y <= 10; y++) {
            for (int x = 4; x <= 12; x++) {
                if ((x + y) % 2 == 0) {
                    setPixel(img, x, y, VOID_DARK);
                }
            }
        }
        // Signature vertical gold bridge divider
        fillRect(img, 8, 4, 1, 8, GOLD);
        setPixel(img, 8, 4, GOLD_LIGHT);
        // Top-left gold accent bar
        fillRect(img, 3, 4, 4, 1, GOLD_DARK);
        // Brushed silver side trim + rear exhaust grille
        fillRect(img, 14, 4, 2, 8, STEEL_LIGHT);
        fillRect(img, 15, 5, 1, 6, BG_DEEP);
        drawPcieX16Finger(img, 13);
        return img;
    }

    /** Dual-Slot FH: 15x10, anodized Hopper passive shroud + cyan micro-ribs. */
    private static BufferedImage drawGpuH100() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 3, 12);
        fillRect(img, 2, 3, 14, 10, SLATE);
        fillRect(img, 2, 3, 14, 1, STEEL_BRIGHT);
        fillRect(img, 2, 3, 4, 1, HIGHLIGHT);
        fillRect(img, 2, 12, 14, 1, VOID_DARK);
        // Gold NVLink tab along top-left edge
        fillRect(img, 4, 3, 3, 1, GOLD);
        // Horizontal twin cyan-tinted accent ribs
        fillRect(img, 3, 4, 11, 1, CYAN_DIM);
        setPixel(img, 12, 4, CYAN);
        setPixel(img, 13, 4, CYAN);
        // Precision vertical cooling fin array
        fillRect(img, 3, 6, 11, 5, PANEL_DARK);
        for (int x = 4; x <= 12; x += 2) {
            fillRect(img, x, 6, 1, 5, STEEL_LIGHT);
            setPixel(img, x, 8, STEEL_BRIGHT);
        }
        // Subtle lower trim + rear chamfer
        fillRect(img, 3, 11, 10, 1, STEEL);
        fillRect(img, 14, 5, 2, 6, ANTHRACITE);
        setPixel(img, 14, 5, CYAN_DIM);
        drawPcieX16Finger(img, 13);
        return img;
    }

    /** Dual-Slot FH: 15x10, flagship matte black MI300X + crimson perimeter & exposed XCD fins. */
    private static BufferedImage drawGpuMi300x() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 3, 12);
        fillRect(img, 2, 3, 14, 10, VOID_DARK);
        // Crimson perimeter frame accent
        fillRect(img, 2, 3, 14, 1, CRIMSON);
        fillRect(img, 2, 4, 1, 8, CRIMSON_DARK);
        fillRect(img, 2, 12, 14, 1, CRIMSON_DARK);
        fillRect(img, 15, 4, 1, 8, CRIMSON);
        // Dark sculpted shroud deck
        fillRect(img, 3, 4, 12, 8, PANEL_DARK);
        // Exposed XCD metallic fin window
        fillRect(img, 5, 5, 8, 6, BG_DEEP);
        for (int y = 5; y <= 10; y += 2) {
            fillRect(img, 6, y, 6, 1, STEEL_BRIGHT);
        }
        setPixel(img, 8, 7, CRIMSON);
        setPixel(img, 9, 7, CRIMSON);
        // Dual left crimson indicator pips
        setPixel(img, 3, 5, CRIMSON);
        setPixel(img, 3, 10, CRIMSON);
        drawPcieX16Finger(img, 13);
        return img;
    }

    /** Dual-Slot FH: 15x10, Blackwell passive stealth gunmetal + platinum/cyan lightbars & gold core. */
    private static BufferedImage drawGpuB200() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 3, 12);
        fillRect(img, 2, 3, 14, 10, BG_DEEP);
        fillRect(img, 2, 3, 14, 1, STEEL_BRIGHT);
        fillRect(img, 2, 12, 14, 1, ANTHRACITE);
        // Signature dual-edge platinum/cyan lightbars
        fillRect(img, 3, 4, 11, 1, HIGHLIGHT);
        fillRect(img, 6, 4, 6, 1, CYAN);
        fillRect(img, 3, 11, 11, 1, CYAN_DIM);
        setPixel(img, 12, 11, CYAN);
        // Precision exhaust louver flanks
        for (int x = 3; x <= 5; x++) {
            fillRect(img, x, 6, 1, 4, x == 4 ? STEEL_LIGHT : ANTHRACITE);
        }
        for (int x = 11; x <= 13; x++) {
            fillRect(img, x, 6, 1, 4, x == 12 ? STEEL_LIGHT : ANTHRACITE);
        }
        // Sculpted brushed-silver center bridge with gold micro-core
        fillRect(img, 6, 6, 4, 4, NICKEL);
        strokeRect(img, 6, 6, 4, 4, STEEL_BRIGHT);
        fillRect(img, 7, 7, 2, 2, GOLD);
        setPixel(img, 7, 7, GOLD_LIGHT);
        // Rear dark exhaust port
        fillRect(img, 14, 5, 2, 6, VOID_DARK);
        fillRect(img, 15, 6, 1, 4, STEEL);
        drawPcieX16Finger(img, 13);
        return img;
    }

    /** SXM base substrate (13x13, X=1..13, Y=1..13) with 4 transparent corner screw holes. */
    private static void drawSxmSubstrate(BufferedImage img, int pcbBase, int border) {
        fillRect(img, 1, 1, 13, 13, pcbBase);
        strokeRect(img, 1, 1, 13, 13, border);
        // 4 corner screw holes strictly transparent
        setPixel(img, 1, 1, TRANSPARENT);
        setPixel(img, 13, 1, TRANSPARENT);
        setPixel(img, 1, 13, TRANSPARENT);
        setPixel(img, 13, 13, TRANSPARENT);
    }

    /** SXM2 V100: 13x13, copper #C87D4B heatspreader + 4 flanking HBM2 stacks. */
    private static BufferedImage drawGpuSxmV100() {
        BufferedImage img = blank16();
        drawSxmSubstrate(img, PCB_GREEN, PCB_GREEN_DARK);
        // Gold mounting corner pads adjacent to screw holes
        setPixel(img, 2, 1, GOLD);
        setPixel(img, 12, 1, GOLD);
        setPixel(img, 2, 13, GOLD);
        setPixel(img, 12, 13, GOLD);
        // 4 flanking HBM2 stacks (2 left, 2 right)
        fillRect(img, 2, 4, 2, 2, VOID_DARK);
        fillRect(img, 2, 8, 2, 2, VOID_DARK);
        fillRect(img, 11, 4, 2, 2, VOID_DARK);
        fillRect(img, 11, 8, 2, 2, VOID_DARK);
        setPixel(img, 2, 4, STEEL_BRIGHT);
        setPixel(img, 2, 8, STEEL_BRIGHT);
        setPixel(img, 12, 4, STEEL_BRIGHT);
        setPixel(img, 12, 8, STEEL_BRIGHT);
        // Central copper heatspreader
        fillRect(img, 4, 4, 7, 7, COPPER);
        fillRect(img, 4, 4, 7, 1, COPPER_SPEC);
        fillRect(img, 4, 4, 1, 7, COPPER_SPEC);
        fillRect(img, 4, 10, 7, 1, COPPER_DARK);
        fillRect(img, 10, 4, 1, 7, COPPER_DARK);
        // Subtle etched center die reticle
        fillRect(img, 6, 6, 3, 3, COPPER_DARK);
        setPixel(img, 7, 7, GOLD_LIGHT);
        return img;
    }

    /** SXM A100: 13x13, nickel #CBD5E1 heatspreader + 6 flanking HBM2e stacks. */
    private static BufferedImage drawGpuSxmA100() {
        BufferedImage img = blank16();
        drawSxmSubstrate(img, PCB_DARK, STEEL);
        // Gold fiducials
        setPixel(img, 3, 2, GOLD);
        setPixel(img, 11, 2, GOLD);
        setPixel(img, 3, 12, GOLD);
        setPixel(img, 11, 12, GOLD);
        // 6 flanking HBM2e stacks (3 left, 3 right)
        int[] ys = {3, 6, 10};
        for (int hy : ys) {
            int h = (hy == 6) ? 3 : 2;
            fillRect(img, 2, hy, 2, h, VOID_DARK);
            setPixel(img, 2, hy, STEEL_LIGHT);
            fillRect(img, 11, hy, 2, h, VOID_DARK);
            setPixel(img, 12, hy, STEEL_LIGHT);
        }
        // Central nickel heatspreader
        fillRect(img, 4, 3, 7, 9, NICKEL);
        fillRect(img, 4, 3, 7, 1, HIGHLIGHT);
        fillRect(img, 4, 3, 1, 9, HIGHLIGHT);
        fillRect(img, 4, 11, 7, 1, STEEL_BRIGHT);
        fillRect(img, 10, 3, 1, 9, STEEL_BRIGHT);
        // Inner matte brushed center lid + emerald corner pip
        fillRect(img, 6, 5, 3, 5, STEEL_BRIGHT);
        fillRect(img, 6, 5, 3, 1, HIGHLIGHT);
        setPixel(img, 5, 4, EMERALD);
        setPixel(img, 9, 10, GOLD);
        return img;
    }

    /** SXM H100: 13x13, nickel #CBD5E1 heatspreader + exposed dark silicon die window + 6 HBM3. */
    private static BufferedImage drawGpuSxmH100() {
        BufferedImage img = blank16();
        drawSxmSubstrate(img, PANEL_DARK, STEEL_LIGHT);
        // Mezzanine gold contact bars top & bottom
        fillRect(img, 5, 2, 5, 1, GOLD);
        fillRect(img, 5, 12, 5, 1, GOLD);
        // Subtle cyan optical traces
        setPixel(img, 4, 2, CYAN_DIM);
        setPixel(img, 10, 2, CYAN_DIM);
        setPixel(img, 4, 12, CYAN_DIM);
        setPixel(img, 10, 12, CYAN_DIM);
        // 6 flanking HBM3 stacks (3 left, 3 right)
        int[] ys = {3, 6, 9};
        for (int hy : ys) {
            fillRect(img, 2, hy, 2, 2, OBSIDIAN_DARK);
            setPixel(img, 3, hy, NICKEL);
            fillRect(img, 11, hy, 2, 2, OBSIDIAN_DARK);
            setPixel(img, 11, hy, NICKEL);
        }
        // Central nickel heatspreader
        fillRect(img, 4, 3, 7, 9, NICKEL);
        strokeRect(img, 4, 3, 7, 9, HIGHLIGHT);
        fillRect(img, 10, 4, 1, 8, STEEL_BRIGHT);
        fillRect(img, 4, 11, 7, 1, STEEL_BRIGHT);
        // Exposed dark rectangular silicon die with cyan shimmer
        fillRect(img, 6, 5, 3, 5, VOID_DARK);
        setPixel(img, 6, 6, CYAN_DIM);
        setPixel(img, 7, 6, CYAN);
        setPixel(img, 8, 6, CYAN_DIM);
        setPixel(img, 7, 8, STEEL_BRIGHT);
        return img;
    }

    /** SXM B200: 13x13, wide dual-die nickel heatspreader + cyan NV-HBI bridge + 8 HBM3e stacks. */
    private static BufferedImage drawGpuSxmB200() {
        BufferedImage img = blank16();
        drawSxmSubstrate(img, VOID_DARK, ANTHRACITE);
        // High-power copper/cyan bus bars along top & bottom edges
        fillRect(img, 4, 1, 7, 1, COPPER);
        fillRect(img, 4, 13, 7, 1, COPPER);
        setPixel(img, 7, 1, CYAN);
        setPixel(img, 7, 13, CYAN);
        // 8 compact flanking HBM3e stacks (4 left, 4 right)
        int[] ys = {2, 5, 8, 11};
        for (int hy : ys) {
            fillRect(img, 2, hy, 1, 2, SLATE);
            setPixel(img, 2, hy, NICKEL);
            fillRect(img, 12, hy, 1, 2, SLATE);
            setPixel(img, 12, hy, NICKEL);
        }
        // Wide dual-die nickel heatspreader
        fillRect(img, 3, 3, 9, 9, NICKEL);
        fillRect(img, 3, 3, 9, 1, HIGHLIGHT);
        fillRect(img, 3, 3, 1, 9, HIGHLIGHT);
        fillRect(img, 3, 11, 9, 1, STEEL_BRIGHT);
        fillRect(img, 11, 3, 1, 9, STEEL_BRIGHT);
        // Twin mirrored Blackwell reticle dies separated by cyan NV-HBI bridge
        fillRect(img, 4, 5, 3, 5, BG_DEEP);
        fillRect(img, 8, 5, 3, 5, BG_DEEP);
        setPixel(img, 5, 6, STEEL_LIGHT);
        setPixel(img, 9, 6, STEEL_LIGHT);
        fillRect(img, 7, 4, 1, 7, CYAN);
        setPixel(img, 7, 7, HIGHLIGHT);
        return img;
    }

    // -------------------------------------------------------------------------
    // 2. PCIe / SAS / NVMe Expansion Cards (11 items)
    // -------------------------------------------------------------------------

    /** SATA 8-port HBA: 13x8 green PCB, gold top trace, 1 SATA/Mini-SAS cage on right. */
    private static BufferedImage drawCardHbaSata8() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 4, 11);
        fillRect(img, 2, 4, 12, 8, PCB_GREEN);
        fillRect(img, 2, 4, 12, 1, GOLD);
        fillRect(img, 2, 11, 12, 1, ANTHRACITE);
        fillRect(img, 4, 6, 4, 4, STEEL);
        fillRect(img, 5, 7, 2, 2, ANTHRACITE);
        setPixel(img, 4, 6, STEEL_BRIGHT);
        fillRect(img, 8, 7, 3, 1, GOLD_DARK);
        fillRect(img, 8, 8, 3, 1, COPPER_DARK);
        drawMiniSasPort(img, 11, 6, 3, 3);
        setPixel(img, 10, 5, GOLD_LIGHT);
        drawPcieX8Finger(img, 12);
        return img;
    }

    /** SAS 16-port HBA: 13x8 dark green PCB, copper top trace, 2 Mini-SAS cages stacked on right. */
    private static BufferedImage drawCardHbaSas16() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 4, 11);
        fillRect(img, 2, 4, 12, 8, PCB_GREEN_DARK);
        fillRect(img, 2, 4, 12, 1, COPPER);
        fillRect(img, 2, 11, 12, 1, ANTHRACITE);
        fillRect(img, 3, 6, 5, 4, STEEL);
        fillRect(img, 4, 7, 3, 2, ANTHRACITE);
        setPixel(img, 3, 6, STEEL_BRIGHT);
        setPixel(img, 6, 7, GOLD);
        fillRect(img, 8, 6, 3, 1, COPPER_SPEC);
        fillRect(img, 8, 9, 3, 1, COPPER_DARK);
        drawMiniSasPort(img, 11, 4, 3, 3);
        drawMiniSasPort(img, 11, 8, 3, 3);
        drawPcieX8Finger(img, 12);
        return img;
    }

    /** SAS 32-port HBA: taller 14x10 dark teal PCB, emerald rail, 4 compact Mini-SAS ports on right. */
    private static BufferedImage drawCardHbaSas32() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 3, 12);
        fillRect(img, 2, 3, 13, 10, PCB_DARK);
        fillRect(img, 2, 3, 13, 1, EMERALD);
        fillRect(img, 2, 12, 13, 1, ANTHRACITE);
        // Enterprise SAS controller heatsink
        fillRect(img, 3, 5, 6, 6, STEEL);
        fillRect(img, 4, 6, 4, 4, ANTHRACITE);
        setPixel(img, 3, 5, HIGHLIGHT);
        setPixel(img, 5, 7, EMERALD);
        setPixel(img, 6, 8, GOLD);
        // 4 compact Mini-SAS cages vertically along X=11..14
        fillRect(img, 10, 3, 5, 10, STEEL_BRIGHT);
        fillRect(img, 10, 3, 5, 1, EMERALD);
        for (int ry : new int[]{4, 6, 8, 10}) {
            fillRect(img, 11, ry, 3, 1, VOID_DARK);
        }
        drawPcieX16Finger(img, 13);
        return img;
    }

    private static void drawMiniSasPort(BufferedImage img, int x, int y, int w, int h) {
        fillRect(img, x, y, w, h, STEEL_BRIGHT);
        if (h >= 3) {
            fillRect(img, x + 1, y + 1, w - 1, h - 2, VOID_DARK);
        } else {
            setPixel(img, x + 1, y, VOID_DARK);
            setPixel(img, x + 2, y, VOID_DARK);
        }
    }

    /** NVMe Expander 8: 13x8 dark PCB, copper/cyan heatsink + 2 OCuLink/SlimSAS HD port cages. */
    private static BufferedImage drawCardNvmeExpander8() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 4, 11);
        fillRect(img, 2, 4, 12, 8, PCB_DARK);
        fillRect(img, 2, 4, 12, 1, T2);
        fillRect(img, 2, 11, 12, 1, ANTHRACITE);
        // Copper/cyan ribbed heatsink
        fillRect(img, 3, 5, 6, 6, COPPER);
        fillRect(img, 3, 5, 6, 1, COPPER_SPEC);
        fillRect(img, 4, 6, 1, 4, COPPER_DARK);
        fillRect(img, 6, 6, 1, 4, COPPER_DARK);
        fillRect(img, 5, 7, 2, 2, ANTHRACITE);
        setPixel(img, 5, 7, CYAN);
        setPixel(img, 6, 8, CYAN_DIM);
        // SlimSAS NVMe port bar on right (2 wide cages)
        fillRect(img, 10, 4, 4, 8, STEEL_BRIGHT);
        fillRect(img, 11, 5, 2, 2, VOID_DARK);
        fillRect(img, 11, 8, 2, 2, VOID_DARK);
        setPixel(img, 10, 4, CYAN);
        setPixel(img, 10, 11, T2);
        drawPcieX8Finger(img, 12);
        return img;
    }

    /** NVMe Expander 16: larger 14x10 matte black PCB, cyan rail + double-row 4-port SlimSAS HD bar. */
    private static BufferedImage drawCardNvmeExpander16() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 3, 12);
        fillRect(img, 2, 3, 13, 10, PCB_BLACK);
        fillRect(img, 2, 3, 13, 1, CYAN);
        fillRect(img, 2, 12, 13, 1, ANTHRACITE);
        // Larger copper/cyan expander heatsink
        fillRect(img, 3, 4, 6, 8, COPPER);
        fillRect(img, 3, 4, 6, 1, COPPER_SPEC);
        for (int y = 5; y <= 10; y += 2) {
            fillRect(img, 4, y, 4, 1, COPPER_DARK);
        }
        fillRect(img, 5, 7, 2, 2, BG_DEEP);
        setPixel(img, 5, 7, CYAN);
        setPixel(img, 6, 7, CYAN);
        setPixel(img, 5, 8, CYAN_DIM);
        setPixel(img, 6, 8, CYAN);
        // Double-row NVMe SlimSAS HD port bar on right (X=10..14, Y=3..12)
        fillRect(img, 10, 3, 5, 10, STEEL_BRIGHT);
        fillRect(img, 10, 3, 5, 1, CYAN);
        for (int ry : new int[]{4, 7, 10}) {
            fillRect(img, 11, ry, 1, 2, VOID_DARK);
            fillRect(img, 13, ry, 1, 2, VOID_DARK);
        }
        setPixel(img, 12, 6, CYAN);
        setPixel(img, 12, 9, CYAN_DIM);
        drawPcieX16Finger(img, 13);
        return img;
    }

    /** M.2 NVMe Carrier 4: 13x8 dark PCB w/ gold top rail and 4 vertical M.2 NVMe stick bays. */
    private static BufferedImage drawCardNvmeCarrier4() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 4, 11);
        fillRect(img, 2, 4, 12, 8, ANTHRACITE);
        fillRect(img, 2, 4, 12, 1, GOLD);
        fillRect(img, 2, 11, 12, 1, VOID_DARK);
        // 4 vertical M.2 NVMe bays across X=3..12
        for (int x : new int[]{3, 6, 9, 12}) {
            fillRect(img, x, 5, 2, 6, BG_DEEP);
            fillRect(img, x, 6, 2, 3, STEEL);
            setPixel(img, x, 5, CYAN);
            setPixel(img, x + 1, 10, GOLD);
        }
        drawPcieX8Finger(img, 12);
        return img;
    }

    /** M.2 NVMe Carrier 8: taller 14x10 matte black PCB w/ cyan top rail and 8 dual-row M.2 bays. */
    private static BufferedImage drawCardNvmeCarrier8() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 3, 12);
        fillRect(img, 2, 3, 13, 10, PCB_BLACK);
        fillRect(img, 2, 3, 13, 1, CYAN);
        fillRect(img, 2, 12, 13, 1, ANTHRACITE);
        // Copper center power bus dividing top & bottom M.2 banks
        fillRect(img, 2, 7, 13, 2, COPPER_DARK);
        fillRect(img, 2, 7, 13, 1, COPPER);
        // 8 compact M.2 NVMe bays (4 top row Y=4..6, 4 bottom row Y=9..11)
        for (int x : new int[]{3, 6, 9, 12}) {
            // Top bay
            fillRect(img, x, 4, 2, 3, SLATE);
            setPixel(img, x, 4, CYAN);
            setPixel(img, x + 1, 6, GOLD);
            // Bottom bay
            fillRect(img, x, 9, 2, 3, SLATE);
            setPixel(img, x, 9, CYAN);
            setPixel(img, x + 1, 11, GOLD);
        }
        drawPcieX16Finger(img, 13);
        return img;
    }

    // -------------------------------------------------------------------------
    // 2b. Storage Cluster Front Modules (5 items, 14x10 at X=1..14, Y=3..12)
    // -------------------------------------------------------------------------

    /** Blank front cover: brushed dark steel panel with corner rivets and subtle stiffener ribs. */
    private static BufferedImage drawFrontBlank() {
        BufferedImage img = blank16();
        fillRect(img, 1, 3, 14, 10, ANTHRACITE);
        strokeRect(img, 1, 3, 14, 10, STEEL);
        fillRect(img, 2, 3, 12, 1, STEEL_BRIGHT);
        fillRect(img, 2, 12, 12, 1, VOID_DARK);
        // Recessed horizontal louver ribs
        for (int y = 5; y <= 10; y += 2) {
            fillRect(img, 3, y, 10, 1, PANEL_DARK);
            fillRect(img, 3, y + 1, 10, 1, SLATE);
        }
        // 4 corner rivets
        setPixel(img, 2, 4, NICKEL);
        setPixel(img, 13, 4, NICKEL);
        setPixel(img, 2, 11, STEEL_BRIGHT);
        setPixel(img, 13, 11, STEEL_BRIGHT);
        return img;
    }

    /** Active fan front module: dark turbine grille housing with twin octagonal impellers. */
    private static BufferedImage drawFrontFan() {
        BufferedImage img = blank16();
        fillRect(img, 1, 3, 14, 10, SLATE);
        strokeRect(img, 1, 3, 14, 10, STEEL_LIGHT);
        fillRect(img, 2, 12, 12, 1, VOID_DARK);
        // Twin dark turbine grilles
        drawBlowerFan(img, 2, 5, 5, STEEL_BRIGHT, EMERALD);
        drawBlowerFan(img, 9, 5, 5, STEEL_BRIGHT, CYAN);
        // Center bridge rib
        fillRect(img, 7, 4, 2, 8, ANTHRACITE);
        setPixel(img, 7, 4, NICKEL);
        setPixel(img, 8, 11, STEEL);
        return img;
    }

    /** 4-bay 3.5" LFF front module: 2x2 grid of wide horizontal caddies w/ silver latches & green LEDs. */
    private static BufferedImage drawFrontBayLff() {
        BufferedImage img = blank16();
        fillRect(img, 1, 3, 14, 10, VOID_DARK);
        strokeRect(img, 1, 3, 14, 10, STEEL);
        for (int row = 0; row < 2; row++) {
            int cy = 4 + row * 4;
            for (int col = 0; col < 2; col++) {
                int cx = 2 + col * 6;
                fillRect(img, cx, cy, 5, 3, ANTHRACITE);
                fillRect(img, cx, cy, 5, 1, STEEL_LIGHT);
                fillRect(img, cx + 1, cy + 1, 3, 1, PANEL_DARK);
                setPixel(img, cx, cy + 1, NICKEL); // silver latch
                setPixel(img, cx + 4, cy + 1, EMERALD); // drive LED
            }
        }
        return img;
    }

    /** 8-bay 2.5" SFF front module: 8 vertical drive caddies w/ latches and amber/emerald LEDs. */
    private static BufferedImage drawFrontBaySff() {
        BufferedImage img = blank16();
        fillRect(img, 1, 3, 14, 10, VOID_DARK);
        strokeRect(img, 1, 3, 14, 10, STEEL_LIGHT);
        // 6 visible crisp vertical SFF blades inside X=2..13 (pairs read as dense 8-bay pack)
        for (int i = 0; i < 6; i++) {
            int cx = 2 + i * 2;
            fillRect(img, cx, 4, 1, 8, STEEL);
            fillRect(img, cx + 1, 4, 1, 8, ANTHRACITE);
            setPixel(img, cx, 4, NICKEL); // top latch
            setPixel(img, cx, 11, (i % 2 == 0) ? GOLD : EMERALD); // activity pip
        }
        return img;
    }

    /** 8-bay U.2 NVMe front module: 8 compact anthracite caddies (2x4) w/ bright cyan LEDs. */
    private static BufferedImage drawFrontBayNvme() {
        BufferedImage img = blank16();
        fillRect(img, 1, 3, 14, 10, VOID_DARK);
        strokeRect(img, 1, 3, 14, 10, CYAN_DIM);
        for (int row = 0; row < 2; row++) {
            int cy = 4 + row * 4;
            for (int col = 0; col < 4; col++) {
                int cx = 2 + col * 3;
                fillRect(img, cx, cy, 2, 3, SLATE);
                setPixel(img, cx, cy, STEEL_BRIGHT);
                setPixel(img, cx + 1, cy, CYAN); // bright cyan NVMe LED
                setPixel(img, cx, cy + 2, BG_DEEP);
            }
        }
        return img;
    }

    /** Standard 13x8: 2 silver SFP+ cages on left + dark PCB/heatsink. */
    private static BufferedImage drawCardNicOffload() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 4, 11);
        fillRect(img, 2, 4, 12, 8, PCB_DARK);
        fillRect(img, 2, 4, 12, 1, STEEL_LIGHT);
        fillRect(img, 2, 11, 12, 1, ANTHRACITE);
        // 2 silver SFP+ cages flush on left behind bracket
        fillRect(img, 2, 5, 3, 3, NICKEL);
        fillRect(img, 2, 6, 2, 1, VOID_DARK);
        setPixel(img, 1, 6, EMERALD);
        fillRect(img, 2, 8, 3, 3, STEEL_BRIGHT);
        fillRect(img, 2, 9, 2, 1, VOID_DARK);
        setPixel(img, 1, 9, CYAN);
        // Dark ribbed offload heatsink
        fillRect(img, 6, 5, 7, 6, ANTHRACITE);
        strokeRect(img, 6, 5, 7, 6, STEEL);
        fillRect(img, 7, 7, 5, 1, STEEL_LIGHT);
        fillRect(img, 7, 9, 5, 1, STEEL_LIGHT);
        setPixel(img, 11, 6, CYAN);
        drawPcieX8Finger(img, 12);
        return img;
    }

    /** Standard 13x8: copper heatsink + #A855F7 piezo oscillator. */
    private static BufferedImage drawCardClockOverdrive() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 4, 11);
        fillRect(img, 2, 4, 12, 8, PCB_BLACK);
        fillRect(img, 2, 4, 12, 1, PIEZO_VIOLET);
        fillRect(img, 2, 11, 12, 1, ANTHRACITE);
        // Copper heatsink left
        fillRect(img, 3, 5, 6, 6, COPPER);
        fillRect(img, 3, 5, 6, 1, COPPER_SPEC);
        fillRect(img, 4, 7, 4, 1, COPPER_DARK);
        fillRect(img, 4, 9, 4, 1, COPPER_DARK);
        // Gold trace bus linking heatsink to piezo crystal
        fillRect(img, 9, 7, 1, 2, GOLD);
        // #A855F7 piezo oscillator module right
        fillRect(img, 10, 5, 3, 5, STEEL_BRIGHT);
        fillRect(img, 11, 6, 1, 3, PIEZO_VIOLET);
        setPixel(img, 10, 6, PIEZO_DARK);
        setPixel(img, 12, 8, PIEZO_DARK);
        setPixel(img, 11, 5, HIGHLIGHT);
        drawPcieX8Finger(img, 12);
        return img;
    }

    /** Standard 13x8: control IC + #10B981 emerald LED. */
    private static BufferedImage drawCardEcoController() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 4, 11);
        fillRect(img, 2, 4, 12, 8, PCB_GREEN);
        fillRect(img, 2, 4, 12, 1, EMERALD_DARK);
        fillRect(img, 2, 10, 12, 1, COPPER_DARK);
        fillRect(img, 2, 11, 12, 1, PCB_GREEN_DARK);
        // Control IC with silver pins
        fillRect(img, 4, 6, 5, 4, VOID_DARK);
        strokeRect(img, 4, 6, 5, 4, ANTHRACITE);
        setPixel(img, 5, 5, STEEL_BRIGHT);
        setPixel(img, 7, 5, STEEL_BRIGHT);
        setPixel(img, 5, 10, STEEL_BRIGHT);
        setPixel(img, 7, 10, STEEL_BRIGHT);
        setPixel(img, 6, 7, STEEL_LIGHT);
        // Emerald LED indicator right
        fillRect(img, 10, 6, 3, 3, EMERALD_DARK);
        setPixel(img, 11, 7, EMERALD);
        setPixel(img, 12, 7, EMERALD);
        drawPcieX8Finger(img, 12);
        return img;
    }

    /** Standard 13x8: coprocessor die + #22D3EE optical traces. */
    private static BufferedImage drawCardResearchCoproc() {
        BufferedImage img = blank16();
        drawPcieBracket(img, 4, 11);
        fillRect(img, 2, 4, 12, 8, PCB_DARK);
        fillRect(img, 2, 4, 12, 1, CYAN_DIM);
        fillRect(img, 2, 11, 12, 1, ANTHRACITE);
        // Coprocessor die frame
        fillRect(img, 3, 5, 6, 6, STEEL_BRIGHT);
        fillRect(img, 4, 6, 4, 4, NICKEL);
        fillRect(img, 5, 7, 2, 2, VOID_DARK);
        setPixel(img, 5, 7, CYAN);
        // Optical trace bus routing to right edge
        fillRect(img, 9, 6, 4, 1, CYAN);
        fillRect(img, 9, 8, 3, 1, CYAN_DIM);
        fillRect(img, 12, 5, 1, 5, CYAN);
        setPixel(img, 11, 5, PIEZO_VIOLET);
        setPixel(img, 11, 9, EMERALD);
        drawPcieX8Finger(img, 12);
        return img;
    }

    // -------------------------------------------------------------------------
    // 3. Peripherals (9 items)
    // -------------------------------------------------------------------------

    /** AP Transceiver T2: dual-dipole RF antenna silhouette + copper T2 accent. */
    private static BufferedImage drawApTransceiverT2() {
        BufferedImage img = blank16();
        // Dual vertical dipole antennas
        fillRect(img, 5, 2, 1, 7, STEEL_LIGHT);
        fillRect(img, 10, 2, 1, 7, STEEL_LIGHT);
        setPixel(img, 5, 2, T2);
        setPixel(img, 10, 2, T2);
        setPixel(img, 5, 4, T2);
        setPixel(img, 10, 4, T2);
        // Gold SMA connectors
        setPixel(img, 5, 8, GOLD);
        setPixel(img, 10, 8, GOLD);
        // Base transceiver module
        fillRect(img, 4, 9, 8, 5, ANTHRACITE);
        strokeRect(img, 4, 9, 8, 5, STEEL);
        fillRect(img, 5, 11, 6, 1, T2);
        setPixel(img, 10, 10, EMERALD);
        setPixel(img, 5, 10, STEEL_BRIGHT);
        // Subtle RF wave ticks
        setPixel(img, 7, 3, T2);
        setPixel(img, 8, 3, T2);
        return img;
    }

    /** AP Transceiver T3: triple-array MIMO antenna silhouette + gold T3 accent. */
    private static BufferedImage drawApTransceiverT3() {
        BufferedImage img = blank16();
        // Center taller mast + two flanking masts
        fillRect(img, 7, 1, 2, 8, STEEL_LIGHT);
        fillRect(img, 7, 1, 2, 1, T3);
        fillRect(img, 4, 3, 1, 6, STEEL_LIGHT);
        fillRect(img, 11, 3, 1, 6, STEEL_LIGHT);
        setPixel(img, 4, 3, T3);
        setPixel(img, 11, 3, T3);
        // Gold SMA collar base
        setPixel(img, 4, 8, GOLD_LIGHT);
        setPixel(img, 7, 8, GOLD_LIGHT);
        setPixel(img, 8, 8, GOLD_LIGHT);
        setPixel(img, 11, 8, GOLD_LIGHT);
        // RF arc ticks flanking center mast
        setPixel(img, 6, 2, T3);
        setPixel(img, 9, 2, T3);
        // Armored MIMO base
        fillRect(img, 3, 9, 10, 5, ANTHRACITE);
        strokeRect(img, 3, 9, 10, 5, STEEL_LIGHT);
        fillRect(img, 4, 11, 8, 1, T3);
        setPixel(img, 5, 10, CYAN);
        setPixel(img, 10, 10, EMERALD);
        return img;
    }

    /** AP Transceiver T4: enterprise phased-array dish + cyan T4 signal arcs. */
    private static BufferedImage drawApTransceiverT4() {
        BufferedImage img = blank16();
        // Concentric RF arc waves radiating upward
        fillRect(img, 5, 1, 6, 1, CYAN_DIM);
        setPixel(img, 4, 2, CYAN_DIM);
        setPixel(img, 11, 2, CYAN_DIM);
        fillRect(img, 6, 3, 4, 1, T4);
        setPixel(img, 5, 4, T4);
        setPixel(img, 10, 4, T4);
        // Phased-array dish head
        fillRect(img, 6, 5, 4, 2, STEEL_BRIGHT);
        fillRect(img, 7, 5, 2, 1, HIGHLIGHT);
        fillRect(img, 7, 7, 2, 2, STEEL);
        // Sleek chamfered transceiver chassis
        fillRect(img, 3, 8, 10, 6, ANTHRACITE);
        strokeRect(img, 3, 8, 10, 6, STEEL_LIGHT);
        setPixel(img, 3, 8, TRANSPARENT);
        setPixel(img, 12, 8, TRANSPARENT);
        fillRect(img, 4, 10, 8, 1, T4);
        fillRect(img, 5, 12, 6, 1, STEEL);
        setPixel(img, 10, 12, EMERALD);
        return img;
    }

    /**
     * Extractor Core T3..T6: strictly {@code 8x14} ({@code X=4..11, Y=1..14}) vertical cartridge
     * with steel end-caps, cyan core window, and tier ring ({@code T3..T6}).
     */
    private static BufferedImage drawExtractorCore(int tier, int ringColor) {
        BufferedImage img = blank16();
        // Main body shell
        fillRect(img, 4, 1, 8, 14, ANTHRACITE);
        // Steel top end-cap (Y=1..2)
        fillRect(img, 4, 1, 8, 2, STEEL);
        fillRect(img, 4, 1, 8, 1, STEEL_BRIGHT);
        setPixel(img, 5, 2, HIGHLIGHT);
        setPixel(img, 10, 2, HIGHLIGHT);
        // Steel bottom end-cap (Y=13..14)
        fillRect(img, 4, 13, 8, 2, STEEL);
        fillRect(img, 4, 14, 8, 1, STEEL_LIGHT);
        setPixel(img, 6, 14, GOLD);
        setPixel(img, 9, 14, GOLD);
        // Side structural rails
        fillRect(img, 4, 3, 1, 10, STEEL_LIGHT);
        fillRect(img, 11, 3, 1, 10, STEEL);
        // Tier rings wrapping cartridge at Y=3 and Y=12
        fillRect(img, 4, 3, 8, 1, ringColor);
        fillRect(img, 4, 12, 8, 1, ringColor);
        // Recessed cyan core window (X=6..9, Y=4..11)
        fillRect(img, 5, 4, 6, 8, VOID_DARK);
        fillRect(img, 6, 4, 4, 8, CYAN_DIM);
        fillRect(img, 7, 5, 2, 6, CYAN);
        // Specular glass streak
        setPixel(img, 6, 5, HIGHLIGHT);
        setPixel(img, 6, 6, HIGHLIGHT);
        // Subtle tier progression notches on core chamber
        if (tier >= 4) {
            fillRect(img, 5, 7, 6, 1, ringColor);
            fillRect(img, 7, 7, 2, 1, HIGHLIGHT);
        }
        if (tier >= 5) {
            setPixel(img, 4, 6, ringColor);
            setPixel(img, 11, 6, ringColor);
            setPixel(img, 4, 9, ringColor);
            setPixel(img, 11, 9, ringColor);
        }
        if (tier >= 6) {
            fillRect(img, 5, 5, 1, 6, ringColor);
            fillRect(img, 10, 5, 1, 6, ringColor);
            setPixel(img, 7, 4, HIGHLIGHT);
            setPixel(img, 8, 11, HIGHLIGHT);
        }
        return img;
    }

    /** Rugged industrial tablet: strictly {@code 10x14} ({@code X=3..12, Y=1..14}). */
    private static BufferedImage drawNetworkTablet() {
        BufferedImage img = blank16();
        // Rugged outer bumper casing
        fillRect(img, 3, 1, 10, 14, ANTHRACITE);
        strokeRect(img, 3, 1, 10, 14, STEEL);
        // Reinforced metallic corner bumpers
        setPixel(img, 3, 1, STEEL_BRIGHT);
        setPixel(img, 12, 1, STEEL_BRIGHT);
        setPixel(img, 3, 14, STEEL_BRIGHT);
        setPixel(img, 12, 14, STEEL_BRIGHT);
        // #0F1115 display glass
        fillRect(img, 4, 3, 8, 9, BG_DEEP);
        // Cyan telemetry bars
        fillRect(img, 5, 4, 6, 1, CYAN);
        fillRect(img, 5, 6, 2, 1, CYAN_DIM);
        fillRect(img, 8, 6, 3, 1, STEEL_LIGHT);
        fillRect(img, 5, 8, 1, 3, CYAN_DIM);
        fillRect(img, 7, 9, 1, 2, CYAN);
        fillRect(img, 9, 7, 1, 4, CYAN);
        setPixel(img, 9, 7, HIGHLIGHT);
        // Lower chin buttons + emerald LED
        fillRect(img, 4, 12, 8, 1, SLATE);
        fillRect(img, 5, 13, 3, 1, STEEL_LIGHT);
        setPixel(img, 10, 12, EMERALD);
        setPixel(img, 10, 13, EMERALD_DARK);
        return img;
    }

    /** 1U KVM tray with flip-up angled monitor screen + tiny keyboard strip + cyan status LED. */
    private static BufferedImage drawRackTerminal() {
        BufferedImage img = blank16();
        // Flip-up angled monitor shell (tapered trapezoid X=3..12 at top -> X=2..13 at hinge)
        fillRect(img, 3, 2, 10, 2, STEEL_LIGHT);
        fillRect(img, 2, 4, 12, 5, STEEL_LIGHT);
        fillRect(img, 3, 2, 10, 1, STEEL_BRIGHT);
        // #0F1115 angled screen display
        fillRect(img, 4, 3, 8, 1, BG_DEEP);
        fillRect(img, 3, 4, 10, 4, BG_DEEP);
        // Crisp cyan telemetry readout
        fillRect(img, 4, 4, 5, 1, CYAN);
        fillRect(img, 10, 4, 2, 1, CYAN_DIM);
        fillRect(img, 4, 6, 3, 1, EMERALD);
        fillRect(img, 8, 6, 4, 1, CYAN_DIM);
        // Hinge crease
        fillRect(img, 2, 8, 12, 1, ANTHRACITE);
        // 1U slide-out tray deck + rack ears
        fillRect(img, 1, 9, 14, 4, ANTHRACITE);
        fillRect(img, 1, 9, 1, 4, STEEL_BRIGHT);
        fillRect(img, 14, 9, 1, 4, STEEL_BRIGHT);
        fillRect(img, 1, 12, 14, 1, VOID_DARK);
        // Tiny keyboard strip
        for (int x = 3; x <= 10; x += 2) {
            setPixel(img, x, 10, STEEL_BRIGHT);
            setPixel(img, x + 1, 10, BG_DEEP);
        }
        // Pull handle along front lip
        fillRect(img, 5, 11, 6, 1, STEEL_LIGHT);
        // Cyan status LED on right
        setPixel(img, 12, 10, CYAN);
        setPixel(img, 13, 10, CYAN_DIM);
        return img;
    }

    // -------------------------------------------------------------------------
    // 4. 2D Bezel Icons (5 items, strictly 14x6 at X=1..14, Y=5..10)
    // -------------------------------------------------------------------------

    /** Proline: dark grille + silver left handle + emerald (#10B981) accent rect. */
    private static BufferedImage drawBezelProline() {
        BufferedImage img = blank16();
        fillRect(img, 1, 5, 14, 6, PANEL_DARK);
        // Perforated dark grille
        for (int y = 5; y <= 10; y++) {
            for (int x = 3; x <= 13; x++) {
                setPixel(img, x, y, ((x + y) & 1) == 0 ? VOID_DARK : ANTHRACITE);
            }
        }
        // Compact side handles
        fillRect(img, 1, 5, 1, 6, NICKEL);
        fillRect(img, 2, 5, 1, 6, STEEL_LIGHT);
        fillRect(img, 14, 5, 1, 6, STEEL);
        // Emerald hollow accent rectangle
        strokeRect(img, 9, 6, 4, 4, EMERALD);
        fillRect(img, 10, 7, 2, 2, PANEL_DARK);
        return img;
    }

    /** Poweredge: silver honeycomb mesh + compact handles + blue indicator dot. */
    private static BufferedImage drawBezelPoweredge() {
        BufferedImage img = blank16();
        for (int y = 5; y <= 10; y++) {
            for (int x = 2; x <= 13; x++) {
                int phase = (x + (y & 1) * 2) & 3;
                int c = switch (phase) {
                    case 0 -> BEZEL_PE_LIGHT;
                    case 1, 3 -> BEZEL_PE_MID;
                    default -> BEZEL_PE_DARK;
                };
                setPixel(img, x, y, c);
            }
        }
        // Compact side handles
        fillRect(img, 1, 5, 1, 6, SLATE);
        setPixel(img, 1, 7, NICKEL);
        fillRect(img, 14, 5, 1, 6, SLATE);
        setPixel(img, 14, 7, STEEL_BRIGHT);
        // Blue indicator dot left
        fillRect(img, 2, 7, 2, 2, BEZEL_PE_DARK);
        setPixel(img, 3, 7, BLUE_LED);
        setPixel(img, 3, 8, CYAN);
        // Small transparent LED slit right
        fillRect(img, 13, 6, 1, 4, TRANSPARENT);
        return img;
    }

    /** ThinkSys: dark face + crimson (#DC2626) left bar + cyan slot. */
    private static BufferedImage drawBezelThinksys() {
        BufferedImage img = blank16();
        for (int y = 5; y <= 10; y++) {
            for (int x = 4; x <= 13; x++) {
                setPixel(img, x, y, ((x + y) & 1) == 0 ? OBSIDIAN_MID : OBSIDIAN_DARK);
            }
        }
        // Red left bar + compact silver divider handle
        fillRect(img, 1, 5, 2, 6, THINK_RED);
        fillRect(img, 3, 5, 1, 6, NICKEL);
        // Compact dark right handle
        fillRect(img, 14, 5, 1, 6, ANTHRACITE);
        setPixel(img, 14, 7, STEEL_LIGHT);
        // Cyan slot
        fillRect(img, 12, 6, 1, 4, CYAN);
        return img;
    }

    /** UniFi Alu: brushed silver aluminum + compact handles + cyan display strip. */
    private static BufferedImage drawBezelUnifiAlu() {
        BufferedImage img = blank16();
        for (int y = 5; y <= 10; y++) {
            int row = switch (y % 3) {
                case 0 -> BEZEL_UNIFI_HI;
                case 1 -> BEZEL_UNIFI_ALU;
                default -> BEZEL_UNIFI_SH;
            };
            fillRect(img, 2, y, 12, 1, row);
        }
        // Compact machined handles
        fillRect(img, 1, 5, 1, 6, BEZEL_UNIFI_HI);
        fillRect(img, 14, 5, 1, 6, BEZEL_UNIFI_SH);
        // Subtle recessed strip + cyan LED display bar
        fillRect(img, 4, 7, 4, 2, BG_DEEP);
        fillRect(img, 4, 7, 4, 1, CYAN);
        return img;
    }

    /** Obsidian Mesh: stealth matte black mesh + compact handles + small LED cutout. */
    private static BufferedImage drawBezelObsidianMesh() {
        BufferedImage img = blank16();
        for (int y = 5; y <= 10; y++) {
            for (int x = 2; x <= 12; x++) {
                setPixel(img, x, y, ((x + y) & 1) == 0 ? OBSIDIAN_MID : OBSIDIAN_DARK);
            }
        }
        // Compact stealth handles
        fillRect(img, 1, 5, 1, 6, ANTHRACITE);
        fillRect(img, 14, 5, 1, 6, ANTHRACITE);
        // Thin horizontal frame above/below cutout
        setPixel(img, 13, 5, OBSIDIAN_DARK);
        setPixel(img, 13, 10, OBSIDIAN_DARK);
        // Small transparent LED cutout window
        fillRect(img, 13, 6, 1, 4, TRANSPARENT);
        return img;
    }

    /** Supermicro: stealth dark mesh + red side release tabs + cyan status pinpoint. */
    private static BufferedImage drawBezelSupermicro() {
        BufferedImage img = blank16();
        for (int y = 5; y <= 10; y++) {
            for (int x = 3; x <= 12; x++) {
                setPixel(img, x, y, ((x + y) & 1) == 0 ? PANEL_DARK : VOID_DARK);
            }
        }
        // Red side latch tabs
        fillRect(img, 1, 6, 2, 4, THINK_RED);
        fillRect(img, 14, 6, 1, 4, THINK_RED);
        setPixel(img, 1, 5, SLATE);
        setPixel(img, 1, 10, SLATE);
        setPixel(img, 14, 5, SLATE);
        setPixel(img, 14, 10, SLATE);
        // Subtle blue enterprise stripe top
        fillRect(img, 3, 5, 10, 1, BLUE_LED);
        // Transparent LED cutout right
        fillRect(img, 13, 6, 1, 2, TRANSPARENT);
        setPixel(img, 13, 5, VOID_DARK);
        setPixel(img, 13, 8, CYAN);
        setPixel(img, 13, 9, VOID_DARK);
        setPixel(img, 13, 10, VOID_DARK);
        return img;
    }

    /** Cisco UCS: titanium horizontal bars + center metallic bridge + cyan pinpoint. */
    private static BufferedImage drawBezelCiscoUcs() {
        BufferedImage img = blank16();
        for (int y = 5; y <= 10; y++) {
            int rowCol = ((y & 1) == 0) ? BEZEL_PE_MID : SLATE;
            fillRect(img, 2, y, 12, 1, rowCol);
        }
        fillRect(img, 1, 5, 1, 6, STEEL_BRIGHT);
        fillRect(img, 14, 5, 1, 6, STEEL_BRIGHT);
        // Center titanium bridge
        fillRect(img, 6, 6, 4, 4, BEZEL_PE_LIGHT);
        fillRect(img, 7, 7, 2, 2, BEZEL_PE_DARK);
        setPixel(img, 7, 7, CYAN);
        // Transparent LED cutout right
        fillRect(img, 13, 5, 1, 2, TRANSPARENT);
        return img;
    }

    /** Fujitsu PRIMERGY: dark anthracite geometric grid + crisp red accent strip + emerald pinpoint. */
    private static BufferedImage drawBezelFujitsuPrimergy() {
        BufferedImage img = blank16();
        for (int y = 5; y <= 10; y++) {
            for (int x = 2; x <= 13; x++) {
                boolean hole = (x % 3 == 0) && (y == 6 || y == 8);
                setPixel(img, x, y, hole ? VOID_DARK : SLATE);
            }
        }
        fillRect(img, 1, 5, 1, 6, ANTHRACITE);
        fillRect(img, 14, 5, 1, 6, ANTHRACITE);
        // Red accent bar mid-left
        fillRect(img, 2, 7, 4, 2, THINK_RED);
        setPixel(img, 2, 7, COPPER);
        // Emerald status dot + transparent LED cutout top right
        setPixel(img, 12, 9, EMERALD);
        fillRect(img, 13, 5, 1, 2, TRANSPARENT);
        return img;
    }

    /** IBM Power: deep charcoal vertical louver slats + blue/copper left spine. */
    private static BufferedImage drawBezelIbmPower() {
        BufferedImage img = blank16();
        for (int y = 5; y <= 10; y++) {
            for (int x = 3; x <= 13; x++) {
                setPixel(img, x, y, ((x & 1) == 0) ? OBSIDIAN_MID : VOID_DARK);
            }
        }
        // Iconic blue & copper left spine
        fillRect(img, 1, 5, 1, 6, BLUE_LED);
        fillRect(img, 2, 5, 1, 6, COPPER);
        fillRect(img, 14, 5, 1, 6, STEEL);
        // Horizontal trim + transparent LED cutout top right
        fillRect(img, 3, 5, 10, 1, STEEL_LIGHT);
        fillRect(img, 3, 10, 10, 1, ANTHRACITE);
        fillRect(img, 13, 5, 1, 2, TRANSPARENT);
        return img;
    }

    /** Apple Xserve: anodized silver-aluminum faceplate + horizontal intake slot. */
    private static BufferedImage drawBezelAppleXserve() {
        BufferedImage img = blank16();
        for (int y = 5; y <= 10; y++) {
            int rowCol = switch (y % 3) {
                case 0 -> HIGHLIGHT;
                case 1 -> BEZEL_UNIFI_HI;
                default -> BEZEL_UNIFI_ALU;
            };
            fillRect(img, 1, y, 14, 1, rowCol);
        }
        // Dark horizontal slot intake
        fillRect(img, 3, 7, 9, 2, VOID_DARK);
        fillRect(img, 3, 7, 9, 1, PANEL_DARK);
        // Anodized side chamfers + tiny white activity pinpoint + LED cutout
        fillRect(img, 1, 5, 1, 6, HIGHLIGHT);
        fillRect(img, 14, 5, 1, 6, STEEL_BRIGHT);
        setPixel(img, 12, 6, HIGHLIGHT);
        fillRect(img, 13, 5, 1, 2, TRANSPARENT);
        return img;
    }
}
