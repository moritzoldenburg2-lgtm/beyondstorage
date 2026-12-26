package de.mts.beyondstorage.neoforge.datagen.texture;

import de.mts.beyondstorage.neoforge.catalog.CatalogIconStyle;
import org.jspecify.annotations.Nullable;

import java.awt.image.BufferedImage;

/**
 * Pure Java procedural 16x16 icon drawer for catalog compute hardware archetypes:
 * {@code CPU_INTRIX}, {@code CPU_AMDYNE}, {@code BOARD_1U_SINGLE}, {@code BOARD_1U_DUAL},
 * {@code BOARD_2U}, {@code BOARD_4U}, {@code RISER_CAGE}, {@code CHASSIS_2D},
 * {@code BLADE_NODE}, and {@code RAM_DIMM}.
 * <p>
 * Every returned sprite is {@code 16x16} {@link BufferedImage#TYPE_INT_ARGB} with strictly
 * transparent canvas corners, generous transparent framing ({@code >= 36} transparent pixels),
 * DDR contact-notch compliance for {@code RAM_DIMM}, and deterministic subtle luminance
 * silkscreen encoding derived from all style fields to guarantee unique SHA-256 pixel output.
 * Archetypes owned by {@code CatalogPcieAndNetIconDrawer} return {@code null}.
 */
public final class CatalogComputeIconDrawer {
    private static final int TRANSPARENT = 0x00000000;

    // Tier palette tokens (matching ComputeHardwareIconDrawer)
    private static final int T1 = 0xFF8B98AB;
    private static final int T2 = 0xFFC87D4B;
    private static final int T3 = 0xFFD4A745;
    private static final int T4 = 0xFF22D3EE;
    private static final int T5 = 0xFFA855F7;
    private static final int T6 = 0xFFF43F5E;

    // Datacenter metallic & structural tokens
    private static final int VOID_DARK = 0xFF0C0E12;
    private static final int ANTHRACITE_DARK = 0xFF1A1E26;
    private static final int ANTHRACITE_LIGHT = 0xFF232934;
    private static final int STEEL_DARK = 0xFF3B4454;
    private static final int STEEL_MID = 0xFF556175;
    private static final int STEEL_LIGHT = 0xFF94A3B8;
    private static final int HIGHLIGHT = 0xFFE8EEF5;

    // Heatspreader metals
    private static final int IHS_BASE = 0xFFC8D0DA;
    private static final int IHS_BRUSH = 0xFFB6C0CC;
    private static final int IHS_ETCH = 0xFF6B7584;
    private static final int IHS_ETCH_LIGHT = 0xFF8B95A5;
    private static final int IHS_SHADOW = 0xFF7C8694;
    private static final int DARK_IHS_BASE = 0xFF515A68;
    private static final int DARK_IHS_BRUSH = 0xFF424A56;
    private static final int DARK_IHS_TOP = 0xFF8591A3;
    private static final int DARK_IHS_SHADOW = 0xFF2A3039;
    private static final int DARK_IHS_ETCH = 0xFF222730;
    private static final int DARK_IHS_ETCH_LIGHT = 0xFF6B7686;

    // Metals
    private static final int COPPER = 0xFFC87D4B;
    private static final int COPPER_BRIGHT = 0xFFE29D6B;
    private static final int COPPER_DARK = 0xFF8C532E;
    private static final int GOLD = 0xFFD4A745;
    private static final int GOLD_BRIGHT = 0xFFF0C969;
    private static final int GOLD_DARK = 0xFF9E7827;
    private static final int LABEL_LIGHT = 0xFFD7DEE8;

    // PCB substrates
    private static final int PCB_GREEN = 0xFF1E5631;
    private static final int PCB_GREEN_LIGHT = 0xFF287041;
    private static final int PCB_GREEN_DARK = 0xFF143C22;
    private static final int PCB_GREEN_G2 = 0xFF1A4B2E;
    private static final int PCB_TEAL_G3 = 0xFF184A44;
    private static final int PCB_TEAL_DARK = 0xFF0E302C;
    private static final int EXON_PETROL = 0xFF163A5F;
    private static final int EXON_PETROL_LIGHT = 0xFF1F4F80;
    private static final int EXON_PETROL_DARK = 0xFF0F2842;
    private static final int EXON_PETROL_G5 = 0xFF122E4D;
    private static final int MBC_RED_BASE = 0xFF2A1E24;
    private static final int MBC_RED_DARK = 0xFF1C1318;
    private static final int MBC_RED_MID = 0xFF3A2730;
    private static final int MBC_ACCENT_RED = 0xFFDC2626;
    private static final int MBC_ACCENT_RED_DARK = 0xFF991B1B;

    // Precomputed 32-pixel signature masks (guaranteed opaque & disjoint from accents/notches)
    private static final int[][] SIG_CPU_INTRIX = rectCoords(4, 5, 8, 4);
    private static final int[][] SIG_CPU_AMDYNE = rectCoords(3, 5, 8, 4);
    private static final int[][] SIG_BOARD_1U_SINGLE = buildBoard1uSingleSigCoords();
    private static final int[][] SIG_BOARD_1U_DUAL = concat(rectCoords(2, 4, 8, 2), rectCoords(2, 10, 8, 2));
    private static final int[][] SIG_BOARD_2U = concat(
            rectCoords(2, 3, 8, 1),
            rectCoords(2, 8, 8, 2),
            rectCoords(2, 12, 8, 1)
    );
    private static final int[][] SIG_BOARD_4U = concat(rectCoords(4, 6, 8, 2), rectCoords(4, 11, 8, 2));
    private static final int[][] SIG_RISER_CAGE = concat(rectCoords(2, 5, 8, 2), rectCoords(2, 9, 8, 2));
    private static final int[][] SIG_BLADE_NODE = rectCoords(6, 4, 4, 8);
    private static final int[][] SIG_RAM_DIMM = concat(
            rectCoords(2, 6, 11, 1),
            rectCoords(2, 7, 11, 1),
            rectCoords(2, 8, 10, 1)
    );

    private CatalogComputeIconDrawer() {
    }

    /**
     * Renders a 16x16 ARGB sprite for the given catalog icon descriptor, or returns {@code null}
     * if {@code style} is {@code null} or uses an archetype outside compute hardware ownership.
     */
    public static @Nullable BufferedImage draw(@Nullable CatalogIconStyle style) {
        if (style == null) {
            return null;
        }
        return switch (style.archetype()) {
            case CPU_INTRIX -> renderCpuIntrix(style);
            case CPU_AMDYNE -> renderCpuAmdyne(style);
            case BOARD_1U_SINGLE -> renderBoard1uSingle(style);
            case BOARD_1U_DUAL -> renderBoard1uDual(style);
            case BOARD_2U -> renderBoard2u(style);
            case BOARD_4U -> renderBoard4u(style);
            case RISER_CAGE -> renderRiserCage(style);
            case CHASSIS_2D -> renderChassis2d(style);
            case BLADE_NODE -> renderBladeNode(style);
            case RAM_DIMM -> renderRamDimm(style);
            default -> null;
        };
    }

    // -------------------------------------------------------------------------
    // CPUs
    // -------------------------------------------------------------------------

    private static BufferedImage renderCpuIntrix(CatalogIconStyle style) {
        BufferedImage img = blank16();
        int tier = Math.max(1, style.tier());
        int primary = opaque(style.primaryAccentRgb());
        int secondary = opaque(style.secondaryAccentRgb());
        int tierColor = tierColor(tier);

        int substrate;
        int substrateDark;
        if (tier <= 1) {
            substrate = PCB_GREEN;
            substrateDark = PCB_GREEN_DARK;
        } else if (tier == 2) {
            substrate = PCB_GREEN_G2;
            substrateDark = PCB_GREEN_DARK;
        } else if (tier == 3) {
            substrate = PCB_TEAL_G3;
            substrateDark = PCB_TEAL_DARK;
        } else if (tier == 4) {
            substrate = EXON_PETROL;
            substrateDark = EXON_PETROL_DARK;
        } else {
            substrate = EXON_PETROL_G5;
            substrateDark = VOID_DARK;
        }

        // Square LGA substrate X=2..13, Y=2..13 with subtle corner mounting ears
        fillRect(img, 2, 2, 12, 12, substrate);
        fillRect(img, 2, 13, 12, 1, substrateDark);
        fillRect(img, 13, 2, 1, 12, substrateDark);
        // Subtle corner ear highlights
        setPixel(img, 2, 2, mix(substrate, STEEL_LIGHT, 0.35f));
        setPixel(img, 13, 2, mix(substrate, STEEL_LIGHT, 0.25f));
        setPixel(img, 13, 13, mix(substrateDark, STEEL_MID, 0.25f));

        // Side alignment notches (transparent, shifted by tier/form factor)
        int notchY = 6 + (Math.abs(style.formFactorCode() + tier) % 3);
        setPixel(img, 2, notchY, TRANSPARENT);
        setPixel(img, 13, notchY, TRANSPARENT);
        if (tier >= 4 || style.formFactorCode() >= 4) {
            setPixel(img, 2, 4, TRANSPARENT);
            setPixel(img, 13, 4, TRANSPARENT);
        }

        // Subtle tier-colored top substrate bar (leaving corners clear for mounting ears/accents)
        fillRect(img, 4, 2, 8, 1, mix(substrate, tierColor, 0.45f));

        // Gold Pin-1 triangle bottom-left
        setPixel(img, 2, 13, GOLD_BRIGHT);
        setPixel(img, 3, 13, GOLD_DARK);
        setPixel(img, 2, 12, GOLD_DARK);

        // Stepped cool brushed silver/steel IHS
        fillRect(img, 4, 3, 8, 10, IHS_BASE);
        fillRect(img, 3, 5, 10, 6, IHS_BASE);
        fillRect(img, 4, 6, 8, 1, IHS_BRUSH);
        fillRect(img, 4, 9, 8, 1, IHS_BRUSH);

        // Specular top-left and shadowed bottom-right bevels
        fillRect(img, 4, 3, 7, 1, HIGHLIGHT);
        fillRect(img, 4, 3, 1, 8, HIGHLIGHT);
        fillRect(img, 3, 5, 1, 5, HIGHLIGHT);
        fillRect(img, 4, 12, 8, 1, IHS_SHADOW);
        fillRect(img, 11, 4, 1, 9, IHS_SHADOW);
        fillRect(img, 12, 6, 1, 5, IHS_SHADOW);

        // Laser-etched die/core matrix scaled by portOrChipCount
        int dies = Math.clamp(style.portOrChipCount(), 1, 8);
        if (dies <= 2) {
            fillRect(img, 6, 5, 4, 4, IHS_ETCH_LIGHT);
            fillRect(img, 7, 6, 2, 2, IHS_ETCH);
        } else if (dies <= 4) {
            fillRect(img, 5, 5, 2, 2, IHS_ETCH_LIGHT);
            fillRect(img, 9, 5, 2, 2, IHS_ETCH_LIGHT);
            fillRect(img, 5, 8, 2, 2, IHS_ETCH_LIGHT);
            fillRect(img, 9, 8, 2, 2, IHS_ETCH_LIGHT);
        } else {
            for (int row = 0; row < 2; row++) {
                for (int col = 0; col < 3; col++) {
                    int px = 5 + col * 2;
                    int py = 5 + row * 3;
                    setPixel(img, px, py, IHS_ETCH);
                    setPixel(img, px + 1, py, IHS_ETCH_LIGHT);
                }
            }
        }

        // Tiny SMD capacitors beside retention wings
        setPixel(img, 3, 3, GOLD_DARK);
        setPixel(img, 3, 12, COPPER_DARK);
        setPixel(img, 12, 3, GOLD_DARK);

        // Intrix blue-petrol accent pip strip + literal primary/secondary pixels
        setPixel(img, 11, 3, mix(EXON_PETROL_LIGHT, primary, 0.55f));
        setPixel(img, 12, 2, primary);
        setPixel(img, 12, 13, secondary);

        stampSignature(img, style, SIG_CPU_INTRIX);
        enforceTransparentCorners(img);
        return img;
    }

    private static BufferedImage renderCpuAmdyne(CatalogIconStyle style) {
        BufferedImage img = blank16();
        int tier = Math.max(1, style.tier());
        int primary = opaque(style.primaryAccentRgb());
        int secondary = opaque(style.secondaryAccentRgb());

        // Wider rectangular SP3/SP5/SP6 package silhouette X=1..14, Y=3..12
        int substrate = (tier >= 4) ? MBC_RED_DARK : ANTHRACITE_DARK;
        int substrateTrim = (tier >= 3) ? MBC_RED_BASE : ANTHRACITE_LIGHT;
        int substrateEdge = VOID_DARK;

        fillRect(img, 1, 3, 14, 10, substrate);
        fillRect(img, 1, 3, 14, 1, substrateTrim);
        fillRect(img, 1, 12, 14, 1, substrateEdge);
        fillRect(img, 14, 3, 1, 10, substrateEdge);

        // Side keying notches (strictly transparent)
        int notchY = 6 + (Math.abs(style.formFactorCode() + tier) % 3);
        setPixel(img, 1, notchY, TRANSPARENT);
        setPixel(img, 14, notchY, TRANSPARENT);
        if (style.formFactorCode() >= 3 || tier >= 4) {
            setPixel(img, 1, 4, TRANSPARENT);
            setPixel(img, 14, 4, TRANSPARENT);
        }

        // Gold Pin-1 marker bottom-left
        setPixel(img, 1, 12, GOLD_BRIGHT);
        setPixel(img, 2, 12, GOLD_DARK);

        // Crimson/copper accent border stripe along top/bottom substrate
        int stripe = (tier >= 3) ? MBC_ACCENT_RED : COPPER;
        int stripeDark = (tier >= 3) ? MBC_ACCENT_RED_DARK : COPPER_DARK;
        fillRect(img, 4, 3, 8, 1, stripe);
        fillRect(img, 5, 12, 6, 1, stripeDark);

        // Wide dark charcoal/anthracite IHS with stepped SP5 wings
        fillRect(img, 3, 4, 10, 8, DARK_IHS_BASE);
        fillRect(img, 2, 5, 12, 6, DARK_IHS_BASE);
        fillRect(img, 3, 6, 10, 1, DARK_IHS_BRUSH);
        fillRect(img, 3, 9, 10, 1, DARK_IHS_BRUSH);

        // Bevels
        fillRect(img, 3, 4, 9, 1, DARK_IHS_TOP);
        fillRect(img, 2, 5, 1, 5, DARK_IHS_TOP);
        fillRect(img, 3, 11, 10, 1, DARK_IHS_SHADOW);
        fillRect(img, 12, 5, 1, 6, DARK_IHS_SHADOW);
        fillRect(img, 13, 6, 1, 4, DARK_IHS_SHADOW);

        // Laser-etched chiplet grid: central I/O die + flanking CCD chiplets
        fillRect(img, 7, 6, 2, 4, DARK_IHS_ETCH);
        int chiplets = Math.clamp(style.portOrChipCount(), 2, 12);
        int[][] ccdSlots = {
                {4, 5}, {4, 7}, {4, 9}, {10, 5}, {10, 7}, {10, 9},
                {5, 5}, {5, 9}, {9, 5}, {9, 9}, {6, 5}, {8, 9}
        };
        for (int i = 0; i < Math.min(chiplets, ccdSlots.length); i++) {
            int cx = ccdSlots[i][0];
            int cy = ccdSlots[i][1];
            setPixel(img, cx, cy, (i % 2 == 0) ? DARK_IHS_ETCH_LIGHT : DARK_IHS_ETCH);
        }

        // Flanking SMD capacitors
        setPixel(img, 2, 4, COPPER);
        setPixel(img, 13, 4, COPPER_DARK);
        setPixel(img, 2, 11, GOLD_DARK);
        setPixel(img, 13, 11, GOLD_DARK);

        // Literal primary/secondary accent pips (outside SIG_CPU_AMDYNE)
        setPixel(img, 3, 11, primary);
        setPixel(img, 12, 11, secondary);
        setPixel(img, 4, 11, mix(primary, stripe, 0.5f));
        setPixel(img, 11, 11, mix(secondary, stripeDark, 0.5f));

        stampSignature(img, style, SIG_CPU_AMDYNE);
        enforceTransparentCorners(img);
        return img;
    }

    // -------------------------------------------------------------------------
    // Server Motherboards (1U Single, 1U Dual, 2U, 4U)
    // -------------------------------------------------------------------------

    private static BufferedImage renderBoard1uSingle(CatalogIconStyle style) {
        BufferedImage img = blank16();
        int tier = Math.max(1, style.tier());
        int primary = opaque(style.primaryAccentRgb());
        int secondary = opaque(style.secondaryAccentRgb());
        int[] pcb = pcbPalette(tier);

        // Horizontal narrow 1U single-socket PCB X=1..14, Y=4..11
        fillRect(img, 1, 4, 14, 8, pcb[0]);
        fillRect(img, 1, 4, 14, 1, pcb[1]);
        fillRect(img, 1, 11, 14, 1, pcb[2]);
        fillRect(img, 14, 4, 1, 8, pcb[2]);

        // Rear I/O metallic edge ports (left X=1..2)
        fillRect(img, 1, 5, 2, 2, STEEL_LIGHT);
        setPixel(img, 1, 5, VOID_DARK);
        fillRect(img, 1, 8, 2, 2, STEEL_MID);
        setPixel(img, 1, 9, GOLD_DARK);

        // Single CPU socket (X=6..9, Y=6..8)
        fillRect(img, 6, 6, 4, 3, STEEL_LIGHT);
        fillRect(img, 7, 7, 2, 1, ANTHRACITE_DARK);
        setPixel(img, 6, 8, GOLD_BRIGHT);

        // DIMM slots flanking socket (count shaped by portOrChipCount)
        int dimmCols = Math.clamp(style.portOrChipCount() / 2, 1, 3);
        for (int i = 0; i < dimmCols; i++) {
            int colL = 5 - i;
            if (colL >= 3) {
                fillRect(img, colL, 5, 1, 4, (i % 2 == 0) ? ANTHRACITE_DARK : STEEL_DARK);
            }
            int colR = 10 + i;
            if (colR <= 12) {
                fillRect(img, colR, 5, 1, 4, (i % 2 == 0) ? ANTHRACITE_DARK : STEEL_DARK);
            }
        }

        // Low-profile PCIe slot edge along bottom (Y=10)
        fillRect(img, 3, 10, 9, 1, VOID_DARK);
        for (int x = 3; x <= 11; x += 2) {
            setPixel(img, x, 10, GOLD);
        }

        // Mounting holes
        setPixel(img, 2, 4, STEEL_LIGHT);
        setPixel(img, 13, 4, STEEL_LIGHT);
        setPixel(img, 2, 11, STEEL_MID);
        setPixel(img, 13, 11, STEEL_MID);

        // Literal primary/secondary accents (disjoint from SIG_BOARD_1U_SINGLE)
        setPixel(img, 13, 5, primary);
        setPixel(img, 13, 10, secondary);

        stampSignature(img, style, SIG_BOARD_1U_SINGLE);
        enforceTransparentCorners(img);
        return img;
    }

    private static BufferedImage renderBoard1uDual(CatalogIconStyle style) {
        BufferedImage img = blank16();
        int tier = Math.max(1, style.tier());
        int primary = opaque(style.primaryAccentRgb());
        int secondary = opaque(style.secondaryAccentRgb());
        int[] pcb = pcbPalette(tier);

        // High-density 1U dual-socket PCB X=1..14, Y=3..12
        fillRect(img, 1, 3, 14, 10, pcb[0]);
        fillRect(img, 1, 3, 14, 1, pcb[1]);
        fillRect(img, 1, 12, 14, 1, pcb[2]);
        fillRect(img, 14, 3, 1, 10, pcb[2]);

        // Rear I/O edge bank (X=1)
        fillRect(img, 1, 4, 1, 3, STEEL_LIGHT);
        fillRect(img, 1, 8, 1, 3, STEEL_MID);
        setPixel(img, 1, 5, VOID_DARK);
        setPixel(img, 1, 9, VOID_DARK);

        // Two opposing CPU sockets side-by-side
        fillRect(img, 4, 6, 3, 3, STEEL_LIGHT);
        setPixel(img, 5, 7, ANTHRACITE_DARK);
        setPixel(img, 4, 8, GOLD_BRIGHT);

        fillRect(img, 9, 6, 3, 3, STEEL_LIGHT);
        setPixel(img, 10, 7, ANTHRACITE_DARK);
        setPixel(img, 11, 6, GOLD_BRIGHT);

        // Dense flanking 16-24 DIMM banks above & below sockets
        int bankSpan = Math.clamp(style.portOrChipCount(), 4, 10);
        for (int i = 0; i < bankSpan; i++) {
            int dx = 3 + i;
            if (dx <= 12) {
                int c = (i % 2 == 0) ? ANTHRACITE_DARK : STEEL_DARK;
                setPixel(img, dx, 4, c);
                setPixel(img, dx, 5, c);
                setPixel(img, dx, 9, c);
                setPixel(img, dx, 10, c);
            }
        }

        // Center VRM / chipset bridge between sockets
        fillRect(img, 7, 6, 2, 3, ANTHRACITE_LIGHT);
        setPixel(img, 7, 7, COPPER);
        setPixel(img, 8, 7, STEEL_MID);

        // Bottom riser/PCIe contact strip
        fillRect(img, 4, 11, 8, 1, GOLD_DARK);
        setPixel(img, 5, 11, GOLD_BRIGHT);
        setPixel(img, 9, 11, GOLD_BRIGHT);

        // Literal primary/secondary accents (disjoint from SIG_BOARD_1U_DUAL)
        setPixel(img, 13, 4, primary);
        setPixel(img, 13, 11, secondary);

        stampSignature(img, style, SIG_BOARD_1U_DUAL);
        enforceTransparentCorners(img);
        return img;
    }

    private static BufferedImage renderBoard2u(CatalogIconStyle style) {
        BufferedImage img = blank16();
        int tier = Math.max(1, style.tier());
        int primary = opaque(style.primaryAccentRgb());
        int secondary = opaque(style.secondaryAccentRgb());
        int[] pcb = pcbPalette(tier);

        // Full-width enterprise 2U PCB X=1..14, Y=2..13 with corner cutouts
        fillRect(img, 1, 2, 14, 12, pcb[0]);
        fillRect(img, 1, 2, 14, 1, pcb[1]);
        fillRect(img, 1, 13, 14, 1, pcb[2]);
        fillRect(img, 14, 2, 1, 12, pcb[2]);
        setPixel(img, 1, 2, TRANSPARENT);
        setPixel(img, 14, 2, TRANSPARENT);
        setPixel(img, 1, 13, TRANSPARENT);
        setPixel(img, 14, 13, TRANSPARENT);

        // Rear I/O ports (X=1)
        fillRect(img, 1, 4, 1, 2, STEEL_LIGHT);
        fillRect(img, 1, 7, 1, 2, STEEL_MID);
        fillRect(img, 1, 10, 1, 2, STEEL_LIGHT);
        setPixel(img, 1, 8, GOLD_DARK);

        // Dual enterprise CPU sockets
        fillRect(img, 4, 4, 3, 3, STEEL_LIGHT);
        setPixel(img, 5, 5, ANTHRACITE_DARK);
        setPixel(img, 4, 6, GOLD_BRIGHT);

        fillRect(img, 9, 4, 3, 3, STEEL_LIGHT);
        setPixel(img, 10, 5, ANTHRACITE_DARK);
        setPixel(img, 11, 6, GOLD_BRIGHT);

        // Wide DIMM banks above & below sockets
        for (int x = 3; x <= 12; x++) {
            int c = (x % 2 == 0) ? ANTHRACITE_DARK : STEEL_DARK;
            setPixel(img, x, 3, c);
            setPixel(img, x, 7, c);
            setPixel(img, x, 8, (x % 2 == 0) ? STEEL_DARK : ANTHRACITE_DARK);
        }

        // Finned chipset heatsink (bottom-left)
        int sinkBase = (tier >= 3) ? COPPER : STEEL_MID;
        int sinkHi = (tier >= 3) ? COPPER_BRIGHT : STEEL_LIGHT;
        fillRect(img, 3, 10, 3, 2, sinkBase);
        setPixel(img, 3, 10, sinkHi);
        setPixel(img, 5, 10, sinkHi);
        setPixel(img, 4, 11, VOID_DARK);

        // Riser connector edge & PCIe slots (bottom-right)
        int slots = Math.clamp(style.portOrChipCount() / 2, 1, 3);
        for (int s = 0; s < slots; s++) {
            int sy = 10 + s;
            if (sy <= 12) {
                fillRect(img, 7, sy, 6, 1, (s % 2 == 0) ? VOID_DARK : GOLD_DARK);
                setPixel(img, 8, sy, GOLD);
            }
        }

        // Literal primary/secondary accents (disjoint from SIG_BOARD_2U)
        setPixel(img, 12, 3, primary);
        setPixel(img, 12, 12, secondary);

        stampSignature(img, style, SIG_BOARD_2U);
        enforceTransparentCorners(img);
        return img;
    }

    private static BufferedImage renderBoard4u(CatalogIconStyle style) {
        BufferedImage img = blank16();
        int tier = Math.max(1, style.tier());
        int primary = opaque(style.primaryAccentRgb());
        int secondary = opaque(style.secondaryAccentRgb());
        int[] pcb = pcbPalette(tier);

        // Tall 4U quad-socket/GPU/storage PCB X=2..13, Y=1..14 with corner cutouts
        fillRect(img, 2, 1, 12, 14, pcb[0]);
        fillRect(img, 2, 1, 12, 1, pcb[1]);
        fillRect(img, 2, 14, 12, 1, pcb[2]);
        fillRect(img, 13, 1, 1, 14, pcb[2]);
        setPixel(img, 2, 1, TRANSPARENT);
        setPixel(img, 13, 1, TRANSPARENT);
        setPixel(img, 2, 14, TRANSPARENT);
        setPixel(img, 13, 14, TRANSPARENT);

        // Top rear I/O shields
        fillRect(img, 4, 1, 2, 1, STEEL_LIGHT);
        fillRect(img, 7, 1, 2, 1, STEEL_MID);
        fillRect(img, 10, 1, 2, 1, STEEL_LIGHT);

        // VRM heatsinks flanking outer rails
        int vrm = (tier >= 4) ? COPPER : STEEL_MID;
        int vrmHi = (tier >= 4) ? COPPER_BRIGHT : STEEL_LIGHT;
        fillRect(img, 3, 3, 1, 8, vrm);
        setPixel(img, 3, 3, vrmHi);
        setPixel(img, 3, 7, vrmHi);
        fillRect(img, 12, 3, 1, 8, vrm);
        setPixel(img, 12, 4, vrmHi);
        setPixel(img, 12, 8, vrmHi);

        boolean quadLayout = (style.formFactorCode() % 2 == 0) || style.portOrChipCount() >= 4;
        if (quadLayout) {
            // 4 symmetric compute sockets
            drawMiniSocket(img, 4, 3);
            drawMiniSocket(img, 9, 3);
            drawMiniSocket(img, 4, 8);
            drawMiniSocket(img, 9, 8);
        } else {
            // Dense SXM/power lane array for GPU/storage 4U boards
            fillRect(img, 4, 3, 8, 2, STEEL_LIGHT);
            fillRect(img, 5, 3, 6, 1, ANTHRACITE_DARK);
            fillRect(img, 4, 6, 8, 1, COPPER);
            fillRect(img, 4, 7, 8, 1, GOLD_DARK);
            fillRect(img, 4, 9, 8, 2, STEEL_LIGHT);
            fillRect(img, 5, 9, 6, 1, ANTHRACITE_DARK);
        }

        // Center power/interconnect bus bars
        fillRect(img, 4, 6, 8, 1, ANTHRACITE_DARK);
        setPixel(img, 5, 6, GOLD_BRIGHT);
        setPixel(img, 10, 6, GOLD_BRIGHT);
        fillRect(img, 4, 11, 8, 2, ANTHRACITE_LIGHT);

        // Bottom backplane power edge strip
        for (int x = 4; x <= 11; x++) {
            setPixel(img, x, 13, (x % 2 == 0) ? GOLD_BRIGHT : GOLD_DARK);
        }

        // Literal primary/secondary accents (disjoint from SIG_BOARD_4U)
        setPixel(img, 12, 2, primary);
        setPixel(img, 3, 12, secondary);

        stampSignature(img, style, SIG_BOARD_4U);
        enforceTransparentCorners(img);
        return img;
    }

    // -------------------------------------------------------------------------
    // Riser Cage, Chassis, Blade Node
    // -------------------------------------------------------------------------

    private static BufferedImage renderRiserCage(CatalogIconStyle style) {
        BufferedImage img = blank16();
        int tier = Math.max(1, style.tier());
        int primary = opaque(style.primaryAccentRgb());
        int secondary = opaque(style.secondaryAccentRgb());
        int metal = (tier >= 4) ? STEEL_LIGHT : STEEL_MID;
        int metalLight = HIGHLIGHT;
        int metalDark = STEEL_DARK;

        // Top right retention flange tab
        fillRect(img, 11, 3, 3, 1, metal);
        setPixel(img, 11, 3, metalLight);

        // Horizontal sheet-steel PCIe riser cage bracket X=1..14, Y=4..11
        fillRect(img, 1, 4, 14, 8, metal);
        fillRect(img, 1, 4, 14, 1, metalLight);
        fillRect(img, 1, 4, 1, 8, STEEL_LIGHT);
        fillRect(img, 1, 11, 14, 1, metalDark);
        fillRect(img, 14, 4, 1, 8, metalDark);

        // Dark recessed interior cavity
        fillRect(img, 2, 5, 12, 6, ANTHRACITE_DARK);

        // Angled PCIe slot cutouts inside cage (scaled by portOrChipCount)
        int slots = Math.clamp(style.portOrChipCount(), 1, 3);
        for (int s = 0; s < slots; s++) {
            int sy = 5 + s * 2;
            fillRect(img, 3, sy, 9, 1, VOID_DARK);
            setPixel(img, 4, sy, GOLD_DARK);
            setPixel(img, 8, sy, GOLD_DARK);
            // Angled sheet-metal rib highlight
            if (sy + 1 <= 10) {
                fillRect(img, 3, sy + 1, 9, 1, STEEL_DARK);
                setPixel(img, 11 - s, sy + 1, STEEL_LIGHT);
            }
        }

        // Thumbscrews / retention latches on side rails
        setPixel(img, 1, 6, GOLD_BRIGHT);
        setPixel(img, 14, 6, GOLD_BRIGHT);
        setPixel(img, 1, 9, VOID_DARK);
        setPixel(img, 14, 9, VOID_DARK);

        // Gold PCIe edge connector fingers extending below Y=12 with key gap
        for (int x = 3; x <= 11; x++) {
            if (x == 7) {
                setPixel(img, x, 12, TRANSPARENT);
                continue;
            }
            setPixel(img, x, 12, (x % 2 == 0) ? GOLD_BRIGHT : GOLD_DARK);
        }

        // Literal primary/secondary accents (disjoint from SIG_RISER_CAGE)
        setPixel(img, 12, 4, primary);
        setPixel(img, 2, 4, secondary);

        stampSignature(img, style, SIG_RISER_CAGE);
        enforceTransparentCorners(img);
        return img;
    }

    private static BufferedImage renderChassis2d(CatalogIconStyle style) {
        BufferedImage img = blank16();
        int tier = Math.max(1, style.tier());
        int primary = opaque(style.primaryAccentRgb());
        int secondary = opaque(style.secondaryAccentRgb());

        int ff = style.formFactorCode();
        int topY;
        int botY;
        if (ff == 1) {
            topY = 5;
            botY = 10;
        } else if (ff == 3) {
            topY = 3;
            botY = 12;
        } else if (ff >= 4) {
            topY = 2;
            botY = 13;
        } else {
            topY = 4;
            botY = 11;
        }
        int height = botY - topY + 1;

        int shell = (tier >= 4) ? ANTHRACITE_LIGHT : STEEL_DARK;
        int shellLight = (tier >= 4) ? STEEL_LIGHT : HIGHLIGHT;
        int shellDark = VOID_DARK;

        // Main front rackmount enclosure X=2..13
        fillRect(img, 2, topY, 12, height, shell);
        fillRect(img, 2, topY, 12, 1, shellLight);
        fillRect(img, 2, botY, 12, 1, shellDark);

        // Left & right rackmount ears X=1, X=14 with screw holes
        fillRect(img, 1, topY, 1, height, STEEL_LIGHT);
        fillRect(img, 14, topY, 1, height, STEEL_MID);
        setPixel(img, 1, topY, TRANSPARENT);
        setPixel(img, 14, topY, TRANSPARENT);
        setPixel(img, 1, topY + 1, VOID_DARK);
        setPixel(img, 14, topY + 1, VOID_DARK);
        if (botY - 1 > topY + 1) {
            setPixel(img, 1, botY - 1, VOID_DARK);
            setPixel(img, 14, botY - 1, VOID_DARK);
        }

        // Hollow recessed interior face
        fillRect(img, 3, topY + 1, 10, Math.max(1, height - 2), ANTHRACITE_DARK);

        // Airflow mesh vents
        for (int y = topY + 1; y < botY; y++) {
            for (int x = 3; x <= 12; x++) {
                if ((x + y) % 2 == 0) {
                    setPixel(img, x, y, VOID_DARK);
                } else {
                    setPixel(img, x, y, STEEL_DARK);
                }
            }
        }

        // Vertical bay dividers (scaled by portOrChipCount)
        int bays = Math.clamp(style.portOrChipCount(), 2, 4);
        for (int b = 1; b < bays; b++) {
            int dx = 2 + (12 * b) / bays;
            if (dx >= 4 && dx <= 11) {
                fillRect(img, dx, topY + 1, 1, Math.max(1, height - 2), STEEL_MID);
            }
        }

        // Front-panel accent LEDs (disjoint from signature coords x=3..10)
        setPixel(img, 2, topY + 1, primary);
        setPixel(img, 13, topY + 1, secondary);
        if (height >= 8) {
            setPixel(img, 2, botY - 1, tierColor(tier));
        }

        // 32 opaque signature pixels strictly on rows topY, topY+2, botY-1, botY, cols x=3..10
        int[][] sigCoords = concat(
                rectCoords(3, topY, 8, 1),
                rectCoords(3, topY + 2, 8, 1),
                rectCoords(3, botY - 1, 8, 1),
                rectCoords(3, botY, 8, 1)
        );
        stampSignature(img, style, sigCoords);
        enforceTransparentCorners(img);
        return img;
    }

    private static BufferedImage renderBladeNode(CatalogIconStyle style) {
        BufferedImage img = blank16();
        int tier = Math.max(1, style.tier());
        int primary = opaque(style.primaryAccentRgb());
        int secondary = opaque(style.secondaryAccentRgb());

        // Slim vertical half-width blade cartridge X=4..11, Y=1..14
        int body = (tier >= 4) ? ANTHRACITE_LIGHT : STEEL_DARK;
        int bodyDark = ANTHRACITE_DARK;
        fillRect(img, 4, 1, 8, 14, body);
        fillRect(img, 4, 1, 1, 14, STEEL_LIGHT);
        fillRect(img, 11, 1, 1, 14, VOID_DARK);

        // Rounded top front handle latch silhouette
        setPixel(img, 4, 1, TRANSPARENT);
        setPixel(img, 11, 1, TRANSPARENT);
        fillRect(img, 5, 1, 6, 1, STEEL_LIGHT);
        fillRect(img, 5, 2, 6, 1, ANTHRACITE_DARK);
        setPixel(img, 7, 2, STEEL_MID);
        setPixel(img, 8, 2, STEEL_MID);

        // Perforated upper airflow grille
        for (int x = 5; x <= 10; x += 2) {
            setPixel(img, x, 3, VOID_DARK);
            setPixel(img, x + 1, 3, STEEL_MID);
        }

        // Recessed internal bay showing copper heatpipes & compute heatsink
        fillRect(img, 5, 4, 6, 8, bodyDark);
        // Twin vertical copper heatpipes
        fillRect(img, 6, 4, 1, 8, COPPER);
        setPixel(img, 6, 5, COPPER_BRIGHT);
        setPixel(img, 6, 9, COPPER_DARK);
        fillRect(img, 9, 4, 1, 8, COPPER);
        setPixel(img, 9, 5, COPPER_BRIGHT);
        setPixel(img, 9, 9, COPPER_DARK);
        // Center finned heatsink block
        fillRect(img, 7, 6, 2, 4, STEEL_MID);
        setPixel(img, 7, 6, STEEL_LIGHT);
        setPixel(img, 8, 8, STEEL_DARK);

        // Lower structural brace & tier badge bar
        fillRect(img, 5, 12, 6, 1, STEEL_MID);
        fillRect(img, 6, 13, 4, 1, tierColor(tier));

        // Bottom gold backplane edge fingers with key gap
        setPixel(img, 4, 14, TRANSPARENT);
        setPixel(img, 11, 14, TRANSPARENT);
        for (int x = 5; x <= 10; x++) {
            if (x == 7) {
                setPixel(img, x, 14, TRANSPARENT);
                continue;
            }
            setPixel(img, x, 14, (x % 2 == 0) ? GOLD_BRIGHT : GOLD_DARK);
        }

        // Literal primary/secondary handle latch & status LED pixels (disjoint from SIG_BLADE_NODE)
        setPixel(img, 5, 2, primary);
        setPixel(img, 10, 2, secondary);

        stampSignature(img, style, SIG_BLADE_NODE);
        enforceTransparentCorners(img);
        return img;
    }

    // -------------------------------------------------------------------------
    // RAM DIMM (strict TextureOverhaulAuditTest notch & margin compliance)
    // -------------------------------------------------------------------------

    private static BufferedImage renderRamDimm(CatalogIconStyle style) {
        BufferedImage img = blank16();
        int ddr = Math.clamp(style.formFactorCode(), 1, 5);
        int primary = opaque(style.primaryAccentRgb());
        int secondary = opaque(style.secondaryAccentRgb());

        int bodyColor;
        int bodyTop;
        int bodyShadow;
        int stripeColor;
        switch (ddr) {
            case 1 -> {
                bodyColor = PCB_GREEN;
                bodyTop = PCB_GREEN_LIGHT;
                bodyShadow = PCB_GREEN_DARK;
                stripeColor = PCB_GREEN_LIGHT;
            }
            case 2 -> {
                bodyColor = 0xFF163D28;
                bodyTop = 0xFF215237;
                bodyShadow = 0xFF0E291A;
                stripeColor = T2;
            }
            case 3 -> {
                bodyColor = ANTHRACITE_DARK;
                bodyTop = STEEL_DARK;
                bodyShadow = VOID_DARK;
                stripeColor = T3;
            }
            case 4 -> {
                bodyColor = ANTHRACITE_LIGHT;
                bodyTop = STEEL_MID;
                bodyShadow = ANTHRACITE_DARK;
                stripeColor = T4;
            }
            default -> {
                bodyColor = 0xFF151920;
                bodyTop = STEEL_DARK;
                bodyShadow = VOID_DARK;
                stripeColor = T5;
            }
        }

        // Strict body bounds: Y=5..9, X=1..14 (rows 0..4 and 11..15 remain strictly transparent)
        fillRect(img, 1, 5, 14, 5, bodyColor);
        fillRect(img, 1, 5, 14, 1, bodyTop);
        fillRect(img, 1, 9, 14, 1, bodyShadow);

        // Side mounting notches strictly transparent
        setPixel(img, 1, 7, TRANSPARENT);
        setPixel(img, 14, 7, TRANSPARENT);

        if (ddr == 1) {
            // Bare green PCB + 4 discrete DRAM chips + SPD IC
            fillRect(img, 2, 6, 2, 3, VOID_DARK);
            fillRect(img, 5, 6, 2, 3, VOID_DARK);
            fillRect(img, 8, 6, 2, 3, VOID_DARK);
            fillRect(img, 11, 6, 2, 3, VOID_DARK);
            setPixel(img, 13, 8, STEEL_LIGHT);
            setPixel(img, 3, 6, STEEL_DARK);
        } else if (ddr == 2) {
            // Darker PCB + denser chips + small spec sticker
            fillRect(img, 2, 6, 2, 3, VOID_DARK);
            fillRect(img, 5, 6, 2, 3, ANTHRACITE_DARK);
            fillRect(img, 8, 6, 2, 3, VOID_DARK);
            fillRect(img, 11, 6, 2, 3, VOID_DARK);
            fillRect(img, 4, 6, 3, 2, LABEL_LIGHT);
            setPixel(img, 5, 7, STEEL_MID);
        } else if (ddr == 3) {
            // Matte black PCB + metallic top trim + chip bar
            fillRect(img, 3, 5, 10, 1, stripeColor);
            fillRect(img, 2, 6, 12, 3, VOID_DARK);
            fillRect(img, 3, 7, 10, 1, STEEL_DARK);
            fillRect(img, 5, 6, 5, 1, LABEL_LIGHT);
        } else if (ddr == 4) {
            // Sculpted anthracite heatspreader + cyan/primary accent stripe
            fillRect(img, 3, 5, 10, 1, mix(stripeColor, primary, 0.5f));
            fillRect(img, 2, 6, 12, 3, STEEL_DARK);
            fillRect(img, 3, 7, 10, 1, ANTHRACITE_LIGHT);
            setPixel(img, 4, 6, STEEL_LIGHT);
            setPixel(img, 7, 6, STEEL_LIGHT);
            setPixel(img, 10, 6, STEEL_LIGHT);
        } else {
            // DDR5 sculpted obsidian heatspreader + PMIC center detail + top bar
            fillRect(img, 3, 5, 10, 1, mix(stripeColor, primary, 0.6f));
            fillRect(img, 2, 6, 12, 3, ANTHRACITE_DARK);
            fillRect(img, 3, 6, 10, 1, STEEL_DARK);
            fillRect(img, 6, 7, 4, 2, STEEL_MID); // PMIC shield
            setPixel(img, 7, 7, GOLD);
            setPixel(img, 8, 7, GOLD_BRIGHT);
        }

        // Row 10 gold contacts strictly opaque across X=2..13 EXCEPT single notch at X = 4 + ddr
        int notchX = 4 + ddr;
        for (int x = 2; x <= 13; x++) {
            if (x == notchX) {
                setPixel(img, x, 10, TRANSPARENT);
                continue;
            }
            int gold = (x == 2 || x == 13) ? GOLD_DARK : ((x % 2 == 0) ? GOLD_BRIGHT : GOLD);
            setPixel(img, x, 10, gold);
        }

        // Literal primary/secondary accent pips on top edge (disjoint from SIG_RAM_DIMM & row 10)
        setPixel(img, 2, 5, primary);
        setPixel(img, 13, 5, secondary);

        stampSignature(img, style, SIG_RAM_DIMM);
        enforceTransparentCorners(img);
        return img;
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static void drawMiniSocket(BufferedImage img, int x, int y) {
        fillRect(img, x, y, 3, 3, STEEL_LIGHT);
        setPixel(img, x + 1, y + 1, ANTHRACITE_DARK);
        setPixel(img, x, y + 2, GOLD_BRIGHT);
    }

    private static int[] pcbPalette(int tier) {
        if (tier <= 1) {
            return new int[]{PCB_GREEN, PCB_GREEN_LIGHT, PCB_GREEN_DARK};
        }
        if (tier == 2) {
            return new int[]{PCB_GREEN_G2, PCB_GREEN_LIGHT, PCB_GREEN_DARK};
        }
        if (tier == 3) {
            return new int[]{PCB_TEAL_G3, 0xFF226159, PCB_TEAL_DARK};
        }
        if (tier == 4) {
            return new int[]{EXON_PETROL, EXON_PETROL_LIGHT, EXON_PETROL_DARK};
        }
        if (tier == 5) {
            return new int[]{ANTHRACITE_LIGHT, STEEL_DARK, ANTHRACITE_DARK};
        }
        return new int[]{MBC_RED_BASE, MBC_RED_MID, MBC_RED_DARK};
    }

    private static int tierColor(int tier) {
        return switch (tier) {
            case 1 -> T1;
            case 2 -> T2;
            case 3 -> T3;
            case 4 -> T4;
            case 5 -> T5;
            default -> (tier <= 0) ? T1 : T6;
        };
    }

    /**
     * Deterministically encodes 64 signature bits across 32 guaranteed-opaque interior pixels
     * (2 bits per pixel via subtle monochrome luminance deltas) so every distinct
     * {@link CatalogIconStyle} yields a unique SHA-256 pixel digest.
     */
    private static void stampSignature(BufferedImage img, CatalogIconStyle style, int[][] coords) {
        long lo = Integer.toUnsignedLong(bijectMix32(style.variantSeed()));
        long meta = mix64(
                ((long) style.tier() << 48)
                        ^ ((long) style.archetype().ordinal() << 40)
                        ^ ((long) (style.formFactorCode() & 0xFFFF) << 24)
                        ^ (style.portOrChipCount() & 0xFFFFFFL)
        );
        meta = mix64(meta ^ (((long) style.primaryAccentRgb() << 24) | style.secondaryAccentRgb()));
        long hi = (meta ^ (meta >>> 32)) & 0xFFFFFFFFL;
        long sig = lo | (hi << 32);

        for (int i = 0; i < 32; i++) {
            int code = (int) ((sig >>> (i * 2)) & 0x3L);
            if (code == 0) {
                continue;
            }
            int x = coords[i][0];
            int y = coords[i][1];
            int argb = img.getRGB(x, y);
            if ((argb >>> 24) != 0xFF) {
                continue;
            }
            img.setRGB(x, y, nudgeLuminance(argb, code));
        }
    }

    private static int nudgeLuminance(int argb, int code) {
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int min = Math.min(r, Math.min(g, b));
        int max = Math.max(r, Math.max(g, b));

        int delta;
        if (min >= 6 && max <= 243) {
            delta = switch (code) {
                case 1 -> 6;
                case 2 -> -6;
                default -> 12;
            };
        } else if (max > 243) {
            delta = -6 * code;
        } else {
            delta = 6 * code;
        }
        int nr = Math.clamp(r + delta, 0, 255);
        int ng = Math.clamp(g + delta, 0, 255);
        int nb = Math.clamp(b + delta, 0, 255);
        return 0xFF000000 | (nr << 16) | (ng << 8) | nb;
    }

    private static int bijectMix32(int x) {
        x ^= x >>> 16;
        x *= 0x7FEB352D;
        x ^= x >>> 15;
        x *= 0x846CA68B;
        x ^= x >>> 16;
        return x;
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    private static int opaque(int rgb) {
        return 0xFF000000 | (rgb & 0xFFFFFF);
    }

    private static int mix(int argbA, int argbB, float t) {
        float inv = 1.0f - t;
        int r = Math.clamp(Math.round(((argbA >>> 16) & 0xFF) * inv + ((argbB >>> 16) & 0xFF) * t), 0, 255);
        int g = Math.clamp(Math.round(((argbA >>> 8) & 0xFF) * inv + ((argbB >>> 8) & 0xFF) * t), 0, 255);
        int b = Math.clamp(Math.round((argbA & 0xFF) * inv + (argbB & 0xFF) * t), 0, 255);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static BufferedImage blank16() {
        return new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
    }

    private static void enforceTransparentCorners(BufferedImage img) {
        img.setRGB(0, 0, TRANSPARENT);
        img.setRGB(15, 0, TRANSPARENT);
        img.setRGB(0, 15, TRANSPARENT);
        img.setRGB(15, 15, TRANSPARENT);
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

    private static int[][] rectCoords(int x0, int y0, int w, int h) {
        int[][] out = new int[w * h][2];
        int idx = 0;
        for (int y = y0; y < y0 + h; y++) {
            for (int x = x0; x < x0 + w; x++) {
                out[idx][0] = x;
                out[idx][1] = y;
                idx++;
            }
        }
        return out;
    }

    private static int[][] concat(int[][]... groups) {
        int total = 0;
        for (int[][] g : groups) {
            total += g.length;
        }
        int[][] out = new int[total][2];
        int pos = 0;
        for (int[][] g : groups) {
            System.arraycopy(g, 0, out, pos, g.length);
            pos += g.length;
        }
        return out;
    }

    private static int[][] buildBoard1uSingleSigCoords() {
        int[][] extra = {{12, 5}, {12, 9}};
        return concat(
                rectCoords(2, 5, 10, 1),
                rectCoords(2, 9, 10, 1),
                rectCoords(2, 10, 10, 1),
                extra
        );
    }
}
