package de.mts.beyondstorage.neoforge.datagen.texture;

import java.awt.image.BufferedImage;

/**
 * Self-contained 16x16 pixel-art icon drawer for core compute hardware items:
 * storage drives (30: 12 HDD + 6 SATA SSD + 6 SAS SSD + 6 NVMe),
 * motherboards &amp; blade nodes (16, incl. {@code board_storage_backplane}),
 * CPUs (20), and RAM DIMMs (5).
 * <p>
 * Every returned image is {@code 16x16} {@link BufferedImage#TYPE_INT_ARGB} with a transparent
 * background, strictly transparent canvas corners, and generous transparent framing.
 * Unknown item names return {@code null}.
 */
public final class ComputeHardwareIconDrawer {
    private static final int TRANSPARENT = 0x00000000;

    // Tier palette tokens
    private static final int T1 = 0xFF8B98AB;
    private static final int T2 = 0xFFC87D4B;
    private static final int T3 = 0xFFD4A745;
    private static final int T4 = 0xFF22D3EE;
    private static final int T5 = 0xFFA855F7;
    private static final int T6 = 0xFFF43F5E;

    // Common datacenter metallic & structural tokens
    private static final int VOID_DARK = 0xFF0C0E12;
    private static final int ANTHRACITE_DARK = 0xFF1A1E26;
    private static final int ANTHRACITE_LIGHT = 0xFF232934;
    private static final int STEEL_DARK = 0xFF3B4454;
    private static final int STEEL_MID = 0xFF556175;
    private static final int STEEL_LIGHT = 0xFF94A3B8;
    private static final int HIGHLIGHT = 0xFFE8EEF5;
    private static final int IHS_BASE = 0xFFC8D0DA;
    private static final int IHS_BRUSH = 0xFFB6C0CC;
    private static final int IHS_ETCH = 0xFF6B7584;
    private static final int IHS_ETCH_LIGHT = 0xFF8B95A5;
    private static final int IHS_SHADOW = 0xFF7C8694;

    // Metals & fluids
    private static final int COPPER = 0xFFC87D4B;
    private static final int COPPER_DARK = 0xFF8C532E;
    private static final int GOLD = 0xFFD4A745;
    private static final int GOLD_BRIGHT = 0xFFF0C969;
    private static final int GOLD_DARK = 0xFF9E7827;
    private static final int FLUID_CYAN = 0xFF06B6D4;
    private static final int FLUID_BRIGHT = 0xFF22D3EE;
    private static final int FLUID_DEEP = 0xFF0E7490;
    private static final int FLUID_SPECULAR = 0xFFA5F3FC;

    // PCB substrates & accents
    private static final int PCB_GREEN = 0xFF1E5631;
    private static final int PCB_GREEN_LIGHT = 0xFF287041;
    private static final int PCB_GREEN_DARK = 0xFF143C22;
    private static final int PCB_GREEN_G2 = 0xFF1A4B2E;
    private static final int PCB_TEAL_G3 = 0xFF184A44;
    private static final int EXON_PETROL = 0xFF163A5F;
    private static final int EXON_PETROL_LIGHT = 0xFF1F4F80;
    private static final int EXON_PETROL_DARK = 0xFF0F2842;
    private static final int EXON_PETROL_G5 = 0xFF122E4D;
    private static final int MBC_RED_BASE = 0xFF2A1E24;
    private static final int MBC_RED_DARK = 0xFF1C1318;
    private static final int MBC_RED_MID = 0xFF3A2730;
    private static final int MBC_ACCENT_RED = 0xFFDC2626;
    private static final int MBC_ACCENT_RED_DARK = 0xFF991B1B;
    private static final int LABEL_LIGHT = 0xFFD7DEE8;

    private ComputeHardwareIconDrawer() {
    }

    // -------------------------------------------------------------------------
    // Public API
    // -------------------------------------------------------------------------

    /**
     * Draws one of the 30 storage drives ({@code hdd_item/fluid_t1..t6},
     * {@code sata_ssd_item/fluid_t1..t3}, {@code sas_ssd_item/fluid_t1..t3},
     * {@code nvme_item/fluid_t1..t3}).
     */
    public static BufferedImage drawDrive(String name) {
        if (name == null) {
            return null;
        }
        Integer tier;
        if ((tier = parseTier(name, "hdd_item_t", 6)) != null) {
            return renderHdd(false, tier);
        }
        if ((tier = parseTier(name, "hdd_fluid_t", 6)) != null) {
            return renderHdd(true, tier);
        }
        if ((tier = parseTier(name, "sata_ssd_item_t", 3)) != null) {
            return renderSataSsd(false, tier);
        }
        if ((tier = parseTier(name, "sata_ssd_fluid_t", 3)) != null) {
            return renderSataSsd(true, tier);
        }
        if ((tier = parseTier(name, "sas_ssd_item_t", 3)) != null) {
            return renderSasSsd(false, tier);
        }
        if ((tier = parseTier(name, "sas_ssd_fluid_t", 3)) != null) {
            return renderSasSsd(true, tier);
        }
        if ((tier = parseTier(name, "nvme_item_t", 3)) != null) {
            return renderNvme(false, tier);
        }
        if ((tier = parseTier(name, "nvme_fluid_t", 3)) != null) {
            return renderNvme(true, tier);
        }
        return null;
    }

    private static Integer parseTier(String name, String prefix, int maxTier) {
        if (!name.startsWith(prefix) || name.length() != prefix.length() + 1) {
            return null;
        }
        int t = name.charAt(name.length() - 1) - '0';
        return (t >= 1 && t <= maxTier) ? t : null;
    }

    /**
     * Draws one of the 14 motherboards or 2 blade nodes.
     */
    public static BufferedImage drawBoardOrBlade(String name) {
        if (name == null) {
            return null;
        }
        return switch (name) {
            case "board_e1_entry" -> renderStandardBoard(1, false);
            case "board_m1_entry" -> renderStandardBoard(1, true);
            case "board_e2_std" -> renderStandardBoard(2, false);
            case "board_m2_std" -> renderStandardBoard(2, true);
            case "board_e3_dual" -> renderStandardBoard(3, false);
            case "board_m3_dual" -> renderStandardBoard(3, true);
            case "board_e4_ent" -> renderStandardBoard(4, false);
            case "board_m4_ent" -> renderStandardBoard(4, true);
            case "board_e5_hyper" -> renderStandardBoard(5, false);
            case "board_m5_hyper" -> renderStandardBoard(5, true);
            case "board_sxm2_quad" -> renderSxm2QuadBoard();
            case "board_sxm5_octa" -> renderSxm5OctaBoard();
            case "board_blade_backplane" -> renderBladeBackplane();
            case "board_storage_backplane" -> renderStorageBackplane();
            case "blade_node_e5" -> renderBladeNode(false);
            case "blade_node_m5" -> renderBladeNode(true);
            default -> null;
        };
    }

    /**
     * Draws one of the 20 server CPUs ({@code cpu_exon_*}, {@code cpu_mbc_*}).
     */
    public static BufferedImage drawCpu(String name) {
        if (name == null) {
            return null;
        }
        CpuSpec spec = switch (name) {
            // Exon (10)
            case "cpu_exon_5160" -> new CpuSpec(false, 1, CpuProfile.STANDARD, 0);
            case "cpu_exon_x5460" -> new CpuSpec(false, 2, CpuProfile.STANDARD, 1);
            case "cpu_exon_e3_1290" -> new CpuSpec(false, 2, CpuProfile.HIGH_CLOCK, 2);
            case "cpu_exon_e5_2643_v3" -> new CpuSpec(false, 3, CpuProfile.HIGH_CLOCK, 3);
            case "cpu_exon_e5_2680" -> new CpuSpec(false, 3, CpuProfile.STANDARD, 4);
            case "cpu_exon_e5_2697_v2" -> new CpuSpec(false, 3, CpuProfile.MANY_CORE, 5);
            case "cpu_exon_gold_6244" -> new CpuSpec(false, 4, CpuProfile.HIGH_CLOCK, 6);
            case "cpu_exon_gold_6248r" -> new CpuSpec(false, 4, CpuProfile.STANDARD, 7);
            case "cpu_exon_plat_8280" -> new CpuSpec(false, 4, CpuProfile.MANY_CORE, 8);
            case "cpu_exon_plat_8592" -> new CpuSpec(false, 5, CpuProfile.MANY_CORE, 9);
            // MBC (10)
            case "cpu_mbc_optra_2356" -> new CpuSpec(true, 1, CpuProfile.STANDARD, 10);
            case "cpu_mbc_optra_2435" -> new CpuSpec(true, 2, CpuProfile.STANDARD, 11);
            case "cpu_mbc_optra_6276" -> new CpuSpec(true, 3, CpuProfile.MANY_CORE, 12);
            case "cpu_mbc_epyk_72f3" -> new CpuSpec(true, 4, CpuProfile.HIGH_CLOCK, 13);
            case "cpu_mbc_epyk_7543" -> new CpuSpec(true, 4, CpuProfile.STANDARD, 14);
            case "cpu_mbc_epyk_7763" -> new CpuSpec(true, 4, CpuProfile.MANY_CORE, 15);
            case "cpu_mbc_epyk_4364p" -> new CpuSpec(true, 5, CpuProfile.HIGH_CLOCK, 16);
            case "cpu_mbc_epyk_9174f" -> new CpuSpec(true, 5, CpuProfile.HIGH_CLOCK, 17);
            case "cpu_mbc_epyk_9654" -> new CpuSpec(true, 5, CpuProfile.MANY_CORE, 18);
            case "cpu_mbc_epyk_9754" -> new CpuSpec(true, 5, CpuProfile.MANY_CORE, 19);
            default -> null;
        };
        if (spec == null) {
            return null;
        }
        return spec.mbc() ? renderMbcCpu(spec) : renderExonCpu(spec);
    }

    /**
     * Draws one of the 5 memory modules ({@code ram_ddr1..ram_ddr5}).
     */
    public static BufferedImage drawRam(String name) {
        if (name == null) {
            return null;
        }
        return switch (name) {
            case "ram_ddr1" -> renderRam(1);
            case "ram_ddr2" -> renderRam(2);
            case "ram_ddr3" -> renderRam(3);
            case "ram_ddr4" -> renderRam(4);
            case "ram_ddr5" -> renderRam(5);
            default -> null;
        };
    }

    // -------------------------------------------------------------------------
    // 1. Storage Drives (30 items: 12 HDD + 6 SATA SSD + 6 SAS SSD + 6 NVMe)
    // -------------------------------------------------------------------------

    /** 3.5" LFF HDD enclosure (X=2..13, Y=1..13) with brushed silver platter lid + T1-T6 stripe. */
    private static BufferedImage renderHdd(boolean fluid, int tier) {
        BufferedImage img = blank16();
        int tc = tierColor(tier);
        int td = shade(tc, 0.65f);

        // Wide 12x13 3.5" LFF brushed metal shell
        fillRect(img, 2, 1, 12, 13, STEEL_MID);
        setPixel(img, 2, 1, TRANSPARENT);
        setPixel(img, 13, 1, TRANSPARENT);
        fillRect(img, 3, 1, 10, 1, HIGHLIGHT);
        fillRect(img, 2, 2, 1, 11, STEEL_LIGHT);
        fillRect(img, 13, 2, 1, 11, ANTHRACITE_DARK);
        fillRect(img, 2, 13, 12, 1, VOID_DARK);

        // Brushed aluminum platter lid X=3..12, Y=2..12
        fillRect(img, 3, 2, 10, 11, IHS_BRUSH);
        fillRect(img, 3, 2, 10, 1, IHS_BASE);
        // Corner Torx screws
        setPixel(img, 3, 2, ANTHRACITE_DARK);
        setPixel(img, 12, 2, ANTHRACITE_DARK);
        setPixel(img, 3, 12, ANTHRACITE_DARK);
        setPixel(img, 12, 12, ANTHRACITE_DARK);

        // Bottom SATA connector lip + gold pins on Y=14
        fillRect(img, 4, 14, 3, 1, GOLD);
        setPixel(img, 5, 14, GOLD_BRIGHT);
        setPixel(img, 7, 14, TRANSPARENT);
        fillRect(img, 8, 14, 4, 1, GOLD);
        setPixel(img, 9, 14, GOLD_BRIGHT);
        setPixel(img, 11, 14, GOLD_DARK);

        if (!fluid) {
            // Tier stripe + white drive label header
            fillRect(img, 4, 2, 8, 1, tc);
            fillRect(img, 4, 3, 8, 1, LABEL_LIGHT);
            setPixel(img, 5, 3, ANTHRACITE_DARK);
            setPixel(img, 7 + (tier % 2), 3, td);

            // Circular spindle platter relief
            fillRect(img, 5, 5, 6, 5, IHS_SHADOW);
            fillRect(img, 6, 4, 4, 7, IHS_SHADOW);
            fillRect(img, 6, 5, 4, 5, STEEL_LIGHT);
            fillRect(img, 7, 6, 2, 3, ANTHRACITE_LIGHT);
            setPixel(img, 7, 7, HIGHLIGHT);
            // Tiny actuator arm line
            setPixel(img, 10, 10, ANTHRACITE_DARK);
            setPixel(img, 9, 9, STEEL_DARK);
            setPixel(img, 8, 8, STEEL_DARK);

            // Bottom tier badge bar
            fillRect(img, 4, 12, 8, 1, ANTHRACITE_DARK);
            fillRect(img, 4, 12, Math.min(7, 1 + tier), 1, tc);
            setPixel(img, 11, 12, td);
        } else {
            // Top tier header above sight-glass
            fillRect(img, 4, 2, 8, 1, tc);
            fillRect(img, 4, 3, 8, 1, ANTHRACITE_DARK);
            setPixel(img, 5, 3, td);
            setPixel(img, 10, 3, td);

            // Side brushed cheeks flanking window
            fillRect(img, 3, 4, 3, 8, STEEL_MID);
            fillRect(img, 10, 4, 3, 8, STEEL_MID);
            for (int y = 5; y <= 10; y += 2) {
                setPixel(img, 4, y, IHS_BASE);
                setPixel(img, 11, y, IHS_SHADOW);
            }
            drawFluidSightGlass(img, tc, td);
            setPixel(img, 4, 12, tc);
            setPixel(img, 11, 12, tc);
        }
        return img;
    }

    /** 2.5" SATA SFF SSD (X=3..12, Y=2..13) with slate/steel body, SATA L-connector, T1-T3 stripe. */
    private static BufferedImage renderSataSsd(boolean fluid, int tier) {
        BufferedImage img = blank16();
        int tc = tierColor(tier);
        int td = shade(tc, 0.65f);

        // Compact 10x12 2.5" shell
        fillRect(img, 3, 2, 10, 12, STEEL_DARK);
        setPixel(img, 3, 2, TRANSPARENT);
        setPixel(img, 12, 2, TRANSPARENT);
        fillRect(img, 4, 2, 8, 1, STEEL_LIGHT);
        fillRect(img, 3, 3, 1, 10, STEEL_MID);
        fillRect(img, 12, 3, 1, 10, ANTHRACITE_DARK);
        fillRect(img, 3, 13, 10, 1, VOID_DARK);

        // Inner slate body
        fillRect(img, 4, 3, 8, 10, ANTHRACITE_LIGHT);

        // Classic SATA L-keyed gold contact bar on Y=14
        fillRect(img, 4, 14, 2, 1, GOLD);
        setPixel(img, 6, 14, TRANSPARENT); // L-key gap
        fillRect(img, 7, 14, 4, 1, GOLD_BRIGHT);
        setPixel(img, 10, 14, GOLD_DARK);
        setPixel(img, 11, 14, STEEL_MID); // plastic L-lip

        if (!fluid) {
            fillRect(img, 4, 3, 8, 1, tc);
            fillRect(img, 4, 4, 8, 2, LABEL_LIGHT);
            fillRect(img, 5, 5, 1 + tier, 1, td);
            setPixel(img, 10, 4, ANTHRACITE_DARK);

            // Subtle solid-state ribbed grip lines
            for (int y = 7; y <= 11; y += 2) {
                fillRect(img, 5, y, 6, 1, STEEL_DARK);
                fillRect(img, 5, y + 1, 6, 1, ANTHRACITE_DARK);
            }
            setPixel(img, 4, 12, STEEL_LIGHT);
            setPixel(img, 11, 12, tc);
            fillRect(img, 6, 12, 4, 1, td);
        } else {
            fillRect(img, 4, 3, 8, 1, tc);
            fillRect(img, 4, 4, 2, 8, STEEL_DARK);
            fillRect(img, 10, 4, 2, 8, STEEL_DARK);
            setPixel(img, 5, 6, STEEL_LIGHT);
            setPixel(img, 10, 9, STEEL_MID);
            drawFluidSightGlass(img, tc, td);
            setPixel(img, 5, 12, STEEL_LIGHT);
        }
        return img;
    }

    /** Enterprise 2.5" SAS SSD (X=3..12, Y=1..13): dark anthracite chassis + dual-port gold SAS notch. */
    private static BufferedImage renderSasSsd(boolean fluid, int tier) {
        BufferedImage img = blank16();
        int tc = tierColor(tier + 2); // T3..T5 palette for enterprise SAS distinction
        int td = shade(tc, 0.65f);

        // Tall enterprise 10x13 anthracite enclosure
        fillRect(img, 3, 1, 10, 13, ANTHRACITE_DARK);
        setPixel(img, 3, 1, TRANSPARENT);
        setPixel(img, 12, 1, TRANSPARENT);
        fillRect(img, 4, 1, 8, 1, STEEL_LIGHT); // machined latch bar
        fillRect(img, 3, 2, 1, 11, STEEL_DARK);
        fillRect(img, 12, 2, 1, 11, VOID_DARK);
        fillRect(img, 3, 13, 10, 1, VOID_DARK);
        // Orange/gold enterprise caddy latch pip top-left
        setPixel(img, 4, 1, COPPER);

        // Dual-port SAS gold edge on Y=14: bridged center bar + flanking ports
        fillRect(img, 3, 14, 3, 1, GOLD_BRIGHT);
        fillRect(img, 6, 14, 4, 1, ANTHRACITE_DARK); // bridged SAS notch
        fillRect(img, 10, 14, 3, 1, GOLD_BRIGHT);
        setPixel(img, 7, 14, GOLD_DARK);
        setPixel(img, 8, 14, GOLD_DARK);

        if (!fluid) {
            fillRect(img, 4, 2, 8, 11, ANTHRACITE_LIGHT);
            fillRect(img, 4, 2, 8, 1, tc);
            // Perforated enterprise front airflow mesh
            for (int y = 4; y <= 10; y += 2) {
                fillRect(img, 5, y, 6, 1, VOID_DARK);
                setPixel(img, 5 + (tier % 3), y, STEEL_DARK);
            }
            // Gold SAS dual-port bus bars along lower face
            fillRect(img, 4, 11, 8, 1, GOLD_DARK);
            fillRect(img, 5, 11, 2, 1, GOLD);
            fillRect(img, 9, 11, 2, 1, GOLD);
            // Tier band + LED
            fillRect(img, 4, 12, 8, 1, ANTHRACITE_DARK);
            fillRect(img, 4, 12, 2 + tier, 1, tc);
            setPixel(img, 11, 12, td);
        } else {
            fillRect(img, 4, 2, 8, 1, tc);
            fillRect(img, 4, 3, 8, 1, VOID_DARK);
            setPixel(img, 5, 3, GOLD);
            setPixel(img, 10, 3, GOLD);
            fillRect(img, 4, 4, 2, 8, ANTHRACITE_LIGHT);
            fillRect(img, 10, 4, 2, 8, ANTHRACITE_LIGHT);
            setPixel(img, 4, 6, GOLD_DARK);
            setPixel(img, 11, 6, GOLD_DARK);
            drawFluidSightGlass(img, tc, td);
        }
        return img;
    }

    /** Compact U.2/M.2 NVMe module (X=4..11, Y=1..13): dark heatsink fins, cyan PCIe accent, gold M-key edge. */
    private static BufferedImage renderNvme(boolean fluid, int tier) {
        BufferedImage img = blank16();
        int tc = tierColor(tier + 3); // T4..T6 vibrant high-tier accent
        int td = shade(tc, 0.65f);

        // Sleek narrow 8x13 heatsink stick
        fillRect(img, 4, 1, 8, 13, VOID_DARK);
        fillRect(img, 4, 1, 8, 1, STEEL_MID);
        fillRect(img, 4, 2, 1, 11, STEEL_DARK);
        fillRect(img, 11, 2, 1, 11, ANTHRACITE_DARK);
        // Chamfer top corners
        setPixel(img, 4, 1, TRANSPARENT);
        setPixel(img, 11, 1, TRANSPARENT);
        // Top mounting half-moon notch
        setPixel(img, 7, 1, TRANSPARENT);
        setPixel(img, 8, 1, TRANSPARENT);

        // M-key gold PCIe fingers on Y=14
        fillRect(img, 4, 14, 4, 1, GOLD_BRIGHT);
        setPixel(img, 8, 14, TRANSPARENT); // M-key slot
        fillRect(img, 9, 14, 3, 1, GOLD);

        if (!fluid) {
            fillRect(img, 5, 2, 6, 11, ANTHRACITE_DARK);
            fillRect(img, 5, 2, 6, 1, tc);
            // Cyan PCIe high-speed rails left & right
            fillRect(img, 5, 3, 1, 8, FLUID_DEEP);
            setPixel(img, 5, 3 + tier * 2, FLUID_BRIGHT);
            // Vertical extruded heatsink fins
            fillRect(img, 6, 4, 1, 7, STEEL_MID);
            fillRect(img, 8, 4, 1, 7, STEEL_MID);
            fillRect(img, 10, 4, 1, 7, STEEL_DARK);
            setPixel(img, 6, 4, HIGHLIGHT);
            setPixel(img, 8, 4, HIGHLIGHT);
            // Bottom NAND controller label band
            fillRect(img, 5, 11, 6, 1, ANTHRACITE_LIGHT);
            fillRect(img, 5, 12, 6, 1, td);
            fillRect(img, 6, 12, 2 + tier, 1, tc);
        } else {
            fillRect(img, 5, 2, 6, 1, tc);
            fillRect(img, 5, 3, 6, 1, FLUID_DEEP);
            fillRect(img, 4, 4, 2, 8, ANTHRACITE_DARK);
            fillRect(img, 10, 4, 2, 8, ANTHRACITE_DARK);
            setPixel(img, 5, 5, STEEL_LIGHT);
            setPixel(img, 10, 7, STEEL_LIGHT);
            setPixel(img, 5, 9, STEEL_LIGHT);
            drawFluidSightGlass(img, tc, td);
        }
        return img;
    }

    /** Shared cyan fluid sight-glass column at {@code X=7..8, Y=4..11} with recessed bezel & bottom tier LED. */
    private static void drawFluidSightGlass(BufferedImage img, int tierColor, int tierDark) {
        fillRect(img, 6, 4, 1, 8, VOID_DARK);
        fillRect(img, 9, 4, 1, 8, VOID_DARK);
        fillRect(img, 7, 4, 2, 1, FLUID_DEEP);
        fillRect(img, 7, 5, 2, 7, FLUID_CYAN);
        fillRect(img, 7, 5, 1, 6, FLUID_BRIGHT);
        setPixel(img, 7, 5, FLUID_SPECULAR);
        setPixel(img, 7, 8, FLUID_SPECULAR);
        setPixel(img, 8, 11, FLUID_DEEP);
        fillRect(img, 6, 12, 4, 1, tierDark);
        setPixel(img, 7, 12, tierColor);
        setPixel(img, 8, 12, tierColor);
    }

    // -------------------------------------------------------------------------
    // 2. Motherboards & Blade Nodes (15 items)
    // -------------------------------------------------------------------------

    private static BufferedImage renderStandardBoard(int gen, boolean mbc) {
        BufferedImage img = blank16();

        int pcbBase;
        int pcbShade;
        int pcbTrace;
        int accent;
        if (gen <= 2) {
            pcbBase = (gen == 1) ? PCB_GREEN : PCB_GREEN_G2;
            pcbShade = PCB_GREEN_DARK;
            pcbTrace = mbc ? 0xFF2B6B40 : PCB_GREEN_LIGHT;
            accent = mbc ? COPPER : STEEL_LIGHT;
        } else if (!mbc) {
            pcbBase = (gen == 5) ? EXON_PETROL_G5 : EXON_PETROL;
            pcbShade = EXON_PETROL_DARK;
            pcbTrace = (gen >= 4) ? 0xFF25639E : EXON_PETROL_LIGHT;
            accent = (gen == 5) ? T4 : ((gen == 4) ? 0xFF38BDF8 : STEEL_LIGHT);
        } else {
            pcbBase = (gen == 5) ? MBC_RED_DARK : MBC_RED_BASE;
            pcbShade = VOID_DARK;
            pcbTrace = MBC_RED_MID;
            accent = MBC_ACCENT_RED;
        }

        // Standard 14x14 ATX/E-ATX motherboard body X=1..14, Y=1..14
        fillRect(img, 1, 1, 14, 14, pcbBase);
        // Bottom & right PCB beveled shadow edge
        fillRect(img, 1, 14, 14, 1, pcbShade);
        fillRect(img, 14, 1, 1, 14, pcbShade);
        // Top highlight edge
        fillRect(img, 1, 1, 13, 1, pcbTrace);

        // Subtle routed copper/PCB bus traces for depth
        fillRect(img, 3, 8, 10, 1, pcbTrace);
        fillRect(img, 7, 2, 1, 8, pcbTrace);

        // Corner mounting holes (dark/brass standoffs)
        setPixel(img, 1, 1, GOLD_DARK);
        setPixel(img, 14, 1, GOLD_DARK);
        setPixel(img, 1, 14, GOLD_DARK);
        setPixel(img, 14, 14, GOLD_DARK);

        // Silver I/O shield top-left X=1..2, Y=2..5
        fillRect(img, 1, 2, 2, 4, STEEL_LIGHT);
        fillRect(img, 1, 2, 1, 4, HIGHLIGHT);
        setPixel(img, 2, 3, VOID_DARK);
        setPixel(img, 2, 5, ANTHRACITE_DARK);

        if (gen <= 2) {
            // Single-socket Gen 1-2 board layout
            // CPU socket frame X=4..8, Y=3..7
            drawSocket(img, 4, 3, 5, 5, gen == 2 ? STEEL_MID : STEEL_LIGHT);
            if (mbc) {
                setPixel(img, 4, 3, COPPER); // subtle MBC key corner
            }

            // VRM strip above socket
            int vrmColor = (gen == 2) ? (mbc ? COPPER : STEEL_MID) : ANTHRACITE_LIGHT;
            fillRect(img, 4, 2, 4, 1, vrmColor);
            if (gen == 2) {
                setPixel(img, 5, 2, HIGHLIGHT);
                setPixel(img, 7, 2, HIGHLIGHT);
            }

            // Parallel vertical 1-px DIMM slots on right side
            if (gen == 1) {
                // 2 DIMM slots
                fillRect(img, 10, 2, 1, 6, mbc ? GOLD_DARK : STEEL_LIGHT);
                fillRect(img, 12, 2, 1, 6, mbc ? COPPER : ANTHRACITE_LIGHT);
            } else {
                // 4 DIMM slots (tighter alternating spacing)
                int slotA = mbc ? MBC_ACCENT_RED_DARK : ANTHRACITE_DARK;
                int slotB = mbc ? GOLD : STEEL_LIGHT;
                fillRect(img, 10, 2, 1, 6, slotA);
                fillRect(img, 11, 2, 1, 6, slotB);
                fillRect(img, 12, 2, 1, 6, slotA);
                fillRect(img, 13, 2, 1, 6, slotB);
            }

            // Chipset heatsink bottom-right
            int csColor = mbc ? COPPER_DARK : (gen == 2 ? STEEL_MID : STEEL_DARK);
            fillRect(img, 10, 10, 3, 3, csColor);
            setPixel(img, 10, 10, mbc ? COPPER : STEEL_LIGHT);
            if (gen == 2 && mbc) {
                setPixel(img, 11, 11, GOLD);
            }

            // Horizontal PCIe slots bottom-left
            fillRect(img, 2, 10, 6, 1, ANTHRACITE_DARK);
            fillRect(img, 2, 10, 1, 1, accent);
            fillRect(img, 2, 12, 7, 1, gen == 2 ? STEEL_LIGHT : ANTHRACITE_DARK);
            if (gen == 2) {
                fillRect(img, 3, 12, 5, 1, ANTHRACITE_DARK);
            }
            // Gen 1/2 vendor corner detail
            setPixel(img, 2, 7, mbc ? GOLD : COPPER);
            setPixel(img, 2, 8, gen == 2 ? STEEL_LIGHT : pcbTrace);
        } else {
            // Dual-socket Gen 3-5 enterprise board layout!
            // Two silver CPU sockets side-by-side: X=4..7 and X=9..12 (Y=3..6)
            drawSocket(img, 4, 3, 4, 4, gen >= 4 ? HIGHLIGHT : STEEL_LIGHT);
            drawSocket(img, 9, 3, 4, 4, gen >= 4 ? HIGHLIGHT : STEEL_LIGHT);

            // Top VRM heatsink rail (heavier accent on Gen 4-5, red-accented on MBC)
            int vrmColor = mbc ? MBC_ACCENT_RED_DARK : (gen == 5 ? STEEL_MID : STEEL_DARK);
            fillRect(img, 4, 2, 9, 1, vrmColor);
            setPixel(img, 4, 2, accent);
            setPixel(img, 8, 2, mbc ? MBC_ACCENT_RED : HIGHLIGHT);
            setPixel(img, 12, 2, accent);

            // Parallel vertical 1-px DIMM slots (increasing density Gen 3 -> Gen 4 -> Gen 5)
            int dimmMain = mbc ? MBC_ACCENT_RED : (gen == 5 ? T4 : STEEL_LIGHT);
            int dimmAlt = mbc ? ANTHRACITE_DARK : (gen >= 4 ? STEEL_MID : ANTHRACITE_LIGHT);
            if (gen == 3) {
                // 4 DIMM slots flanking bottom edges of sockets
                fillRect(img, 3, 7, 1, 3, dimmMain);
                fillRect(img, 5, 7, 1, 3, dimmAlt);
                fillRect(img, 10, 7, 1, 3, dimmAlt);
                fillRect(img, 13, 7, 1, 3, dimmMain);
            } else if (gen == 4) {
                // 6 DIMM slots flanking both sockets + center bank
                fillRect(img, 3, 7, 1, 3, dimmMain);
                fillRect(img, 5, 7, 1, 3, dimmAlt);
                fillRect(img, 7, 7, 1, 3, dimmMain);
                fillRect(img, 9, 7, 1, 3, dimmAlt);
                fillRect(img, 11, 7, 1, 3, dimmMain);
                fillRect(img, 13, 7, 1, 3, dimmAlt);
            } else {
                // Gen 5: upper side-channel guides + 8 dense DDR5 DIMM slots (Y=7..9)
                fillRect(img, 3, 3, 1, 3, dimmMain);
                fillRect(img, 8, 3, 1, 3, dimmAlt);
                fillRect(img, 13, 3, 1, 3, dimmMain);
                fillRect(img, 3, 7, 1, 3, dimmMain);
                fillRect(img, 4, 7, 1, 3, dimmAlt);
                fillRect(img, 6, 7, 1, 3, dimmMain);
                fillRect(img, 7, 7, 1, 3, dimmAlt);
                fillRect(img, 9, 7, 1, 3, dimmMain);
                fillRect(img, 10, 7, 1, 3, dimmAlt);
                fillRect(img, 12, 7, 1, 3, dimmMain);
                fillRect(img, 13, 7, 1, 3, dimmAlt);
            }

            // Bottom horizontal PCIe slots (reinforced metallic armor on Gen 4-5)
            int slotOuter = (gen >= 4) ? STEEL_LIGHT : STEEL_MID;
            fillRect(img, 2, 11, 7, 1, slotOuter);
            fillRect(img, 3, 11, 5, 1, VOID_DARK);
            fillRect(img, 2, 13, 8, 1, slotOuter);
            fillRect(img, 3, 13, 6, 1, VOID_DARK);
            // Retention clips on PCIe slots
            setPixel(img, 9, 11, accent);
            setPixel(img, 10, 13, accent);

            // Chipset heatsink bottom-right with generation accent
            fillRect(img, 11, 10, 3, 3, mbc ? ANTHRACITE_DARK : STEEL_DARK);
            fillRect(img, 12, 11, 1, 1, accent);
            setPixel(img, 11, 10, gen == 5 ? HIGHLIGHT : STEEL_LIGHT);
            if (gen >= 4) {
                setPixel(img, 13, 10, mbc ? MBC_ACCENT_RED : accent);
            }
            if (mbc) {
                // Signature red accent trace bar along left side
                fillRect(img, 1, 7, 1, 4, MBC_ACCENT_RED);
            } else if (gen == 5) {
                fillRect(img, 1, 7, 1, 4, T4);
            }
        }

        return img;
    }

    private static BufferedImage renderSxm2QuadBoard() {
        BufferedImage img = blank16();

        // Dark enterprise PCB X=1..14, Y=1..14
        fillRect(img, 1, 1, 14, 14, ANTHRACITE_DARK);
        fillRect(img, 1, 1, 14, 1, STEEL_DARK);
        fillRect(img, 1, 14, 14, 1, VOID_DARK);
        fillRect(img, 14, 1, 1, 14, VOID_DARK);

        // Subtle NVLink copper traces linking the 4 SXM2 pads
        fillRect(img, 3, 9, 10, 1, COPPER_DARK);
        fillRect(img, 3, 12, 10, 1, COPPER_DARK);
        fillRect(img, 5, 7, 1, 7, COPPER_DARK);
        fillRect(img, 10, 7, 1, 7, COPPER_DARK);

        // Silver I/O shield top-left
        fillRect(img, 1, 2, 2, 4, STEEL_LIGHT);
        fillRect(img, 1, 2, 1, 4, HIGHLIGHT);
        setPixel(img, 2, 3, VOID_DARK);

        // 1 central-top CPU socket
        drawSocket(img, 5, 2, 5, 4, STEEL_LIGHT);
        // Side DIMM slots flanking the CPU socket
        fillRect(img, 4, 2, 1, 4, STEEL_MID);
        fillRect(img, 11, 2, 1, 4, STEEL_MID);
        fillRect(img, 12, 2, 1, 4, GOLD_DARK);

        // 4 symmetric golden 2x2 SXM2 pads
        drawGoldPad2x2(img, 3, 7);
        drawGoldPad2x2(img, 11, 7);
        drawGoldPad2x2(img, 3, 11);
        drawGoldPad2x2(img, 11, 11);

        // Central NVLink switch die
        fillRect(img, 7, 9, 2, 2, STEEL_MID);
        setPixel(img, 7, 9, T4);

        // Corner mounting standoffs
        setPixel(img, 1, 1, GOLD_DARK);
        setPixel(img, 14, 1, GOLD_DARK);
        setPixel(img, 1, 14, GOLD_DARK);
        setPixel(img, 14, 14, GOLD_DARK);
        return img;
    }

    private static BufferedImage renderSxm5OctaBoard() {
        BufferedImage img = blank16();

        // Deep obsidian enterprise baseboard X=1..14, Y=1..14
        fillRect(img, 1, 1, 14, 14, ANTHRACITE_DARK);
        fillRect(img, 2, 2, 12, 12, ANTHRACITE_LIGHT);
        fillRect(img, 1, 1, 14, 1, STEEL_MID);
        fillRect(img, 1, 14, 14, 1, VOID_DARK);
        fillRect(img, 14, 1, 1, 14, VOID_DARK);

        // Silver power distribution rails between rows
        fillRect(img, 2, 5, 12, 1, STEEL_DARK);
        fillRect(img, 2, 9, 12, 1, STEEL_MID);
        fillRect(img, 7, 5, 2, 9, STEEL_DARK);

        // 2 CPU sockets along top edge (side-by-side)
        drawSocket(img, 3, 2, 4, 3, HIGHLIGHT);
        drawSocket(img, 9, 2, 4, 3, HIGHLIGHT);
        // Tiny flanking silver VRM/DIMM markers
        fillRect(img, 2, 2, 1, 3, T4);
        fillRect(img, 13, 2, 1, 3, T4);
        setPixel(img, 8, 2, GOLD);

        // 8 symmetric golden 2x2 SXM5 pads in 2x4 grid
        int[] padXs = {2, 5, 9, 12};
        for (int px : padXs) {
            drawGoldPad2x2(img, px, 6);
            drawGoldPad2x2(img, px, 11);
        }

        // Corner standoffs
        setPixel(img, 1, 1, GOLD_BRIGHT);
        setPixel(img, 14, 1, GOLD_BRIGHT);
        setPixel(img, 1, 14, GOLD_BRIGHT);
        setPixel(img, 14, 14, GOLD_BRIGHT);
        return img;
    }

    private static BufferedImage renderBladeBackplane() {
        BufferedImage img = blank16();

        // Upright backplane PCB 12x14 (X=2..13, Y=1..14)
        fillRect(img, 2, 1, 12, 14, EXON_PETROL_DARK);
        fillRect(img, 3, 2, 10, 12, ANTHRACITE_DARK);
        fillRect(img, 2, 1, 12, 1, STEEL_LIGHT);
        fillRect(img, 2, 14, 12, 1, VOID_DARK);
        fillRect(img, 2, 2, 1, 12, STEEL_MID);
        fillRect(img, 13, 2, 1, 12, STEEL_DARK);

        // Chamfer top corners for industrial bracket feel
        setPixel(img, 2, 1, TRANSPARENT);
        setPixel(img, 13, 1, TRANSPARENT);

        // Horizontal copper & gold power/data bus traces across all 4 blade bays
        int[] busYs = {3, 6, 9, 12};
        for (int i = 0; i < busYs.length; i++) {
            int color = (i % 2 == 0) ? GOLD_DARK : COPPER;
            fillRect(img, 3, busYs[i], 10, 1, color);
        }

        // 4 vertical blade connector strips
        int[] stripXs = {3, 6, 9, 11};
        for (int i = 0; i < stripXs.length; i++) {
            int sx = stripXs[i];
            fillRect(img, sx, 2, 1, 11, STEEL_LIGHT);
            for (int y = 3; y <= 11; y += 2) {
                setPixel(img, sx, y, (y % 4 == 3) ? GOLD_BRIGHT : VOID_DARK);
            }
            // Top alignment pin per bay
            setPixel(img, sx, 13, i % 2 == 0 ? GOLD : T4);
        }
        return img;
    }

    /** Wide dark storage cluster backplane PCB (14x14) w/ 1 CPU socket, 4 RAM slots, and 12 gold SAS connectors. */
    private static BufferedImage renderStorageBackplane() {
        BufferedImage img = blank16();

        // Dark enterprise storage PCB X=1..14, Y=1..14
        fillRect(img, 1, 1, 14, 14, ANTHRACITE_DARK);
        fillRect(img, 1, 1, 14, 1, STEEL_MID);
        fillRect(img, 1, 14, 14, 1, VOID_DARK);
        fillRect(img, 1, 2, 1, 12, STEEL_DARK);
        fillRect(img, 14, 2, 1, 12, VOID_DARK);
        // Chamfer top corners
        setPixel(img, 1, 1, TRANSPARENT);
        setPixel(img, 14, 1, TRANSPARENT);
        // Brass mounting standoffs
        setPixel(img, 2, 1, GOLD_DARK);
        setPixel(img, 13, 1, GOLD_DARK);
        setPixel(img, 1, 13, GOLD_DARK);
        setPixel(img, 14, 13, GOLD_DARK);

        // 1 CPU socket top-left X=2..5, Y=2..5
        drawSocket(img, 2, 2, 4, 4, HIGHLIGHT);
        setPixel(img, 3, 3, COPPER);

        // 4 vertical RAM slots top-right X=7,9,11,13, Y=2..5
        int[] ramXs = {7, 9, 11, 13};
        for (int i = 0; i < ramXs.length; i++) {
            fillRect(img, ramXs[i], 2, 1, 4, (i % 2 == 0) ? STEEL_LIGHT : T4);
            setPixel(img, ramXs[i], 5, ANTHRACITE_DARK);
        }

        // Copper/slate SAS backplane power rails
        fillRect(img, 2, 7, 12, 1, COPPER_DARK);
        fillRect(img, 2, 10, 12, 1, STEEL_DARK);

        // 12 gold SAS connectors (2 rows x 6 connectors)
        int[] sasXs = {2, 4, 6, 8, 10, 12};
        for (int sx : sasXs) {
            // Upper row Y=8..9
            fillRect(img, sx, 8, 1, 2, GOLD);
            setPixel(img, sx, 8, GOLD_BRIGHT);
            // Lower row Y=11..12
            fillRect(img, sx, 11, 1, 2, GOLD);
            setPixel(img, sx, 11, GOLD_BRIGHT);
        }
        // Bottom SAS indicator bar
        fillRect(img, 2, 13, 12, 1, ANTHRACITE_LIGHT);
        setPixel(img, 3, 13, FLUID_BRIGHT);
        setPixel(img, 12, 13, T2);
        return img;
    }

    private static BufferedImage renderBladeNode(boolean mbc) {
        BufferedImage img = blank16();

        int pcb = mbc ? MBC_RED_BASE : EXON_PETROL;
        int pcbDark = mbc ? MBC_RED_DARK : EXON_PETROL_DARK;
        int accent = mbc ? MBC_ACCENT_RED : T4;

        // Narrow vertical blade sled 8x14 (X=4..11, Y=1..14)
        // Top front release handle bar
        fillRect(img, 4, 1, 8, 1, STEEL_LIGHT);
        setPixel(img, 4, 1, HIGHLIGHT);
        setPixel(img, 5, 1, accent); // status LED
        fillRect(img, 7, 1, 3, 1, ANTHRACITE_DARK); // recessed grip slot
        setPixel(img, 11, 1, STEEL_MID);

        // Sled frame & PCB X=4..11, Y=2..13
        fillRect(img, 4, 2, 8, 12, pcb);
        fillRect(img, 4, 2, 1, 12, STEEL_MID); // left guide rail
        fillRect(img, 11, 2, 1, 12, STEEL_DARK); // right guide rail
        fillRect(img, 5, 13, 6, 1, pcbDark);

        // 2 silver CPU socket blocks stacked vertically with flanking narrow DDR5 slots
        drawSocket(img, 6, 3, 4, 4, HIGHLIGHT);
        fillRect(img, 5, 3, 1, 4, STEEL_LIGHT);
        fillRect(img, 10, 3, 1, 4, STEEL_LIGHT);
        setPixel(img, 5, 4, accent);
        setPixel(img, 10, 5, accent);

        drawSocket(img, 6, 8, 4, 4, STEEL_LIGHT);
        fillRect(img, 5, 8, 1, 4, mbc ? MBC_ACCENT_RED_DARK : STEEL_MID);
        fillRect(img, 10, 8, 1, 4, mbc ? MBC_ACCENT_RED_DARK : STEEL_MID);
        setPixel(img, 5, 9, GOLD_DARK);
        setPixel(img, 10, 10, GOLD_DARK);

        // Copper inter-socket bus bar
        fillRect(img, 6, 7, 4, 1, mbc ? MBC_ACCENT_RED : COPPER);

        // Bottom rear gold backplane connector on Y=14
        fillRect(img, 5, 14, 2, 1, GOLD);
        setPixel(img, 7, 14, TRANSPARENT); // keying notch
        fillRect(img, 8, 14, 3, 1, GOLD);
        setPixel(img, 9, 14, GOLD_BRIGHT);
        setPixel(img, 4, 14, TRANSPARENT);
        setPixel(img, 11, 14, TRANSPARENT);

        return img;
    }

    private static void drawSocket(BufferedImage img, int x, int y, int w, int h, int frameColor) {
        fillRect(img, x, y, w, h, frameColor);
        if (w >= 4 && h >= 4) {
            fillRect(img, x + 1, y + 1, w - 2, h - 2, STEEL_DARK);
            setPixel(img, x + 1, y + 1, ANTHRACITE_DARK);
        } else {
            fillRect(img, x + 1, y + 1, Math.max(1, w - 2), Math.max(1, h - 2), ANTHRACITE_DARK);
        }
        // Subtle metallic specular catchlight on top-left corner
        setPixel(img, x, y, HIGHLIGHT);
    }

    private static void drawGoldPad2x2(BufferedImage img, int x, int y) {
        fillRect(img, x, y, 2, 2, GOLD);
        setPixel(img, x, y, GOLD_BRIGHT);
        setPixel(img, x + 1, y + 1, GOLD_DARK);
    }

    // -------------------------------------------------------------------------
    // 3. CPUs (20 items — metallic silver IHS, NO neon squares!)
    // -------------------------------------------------------------------------

    private enum CpuProfile {
        STANDARD,
        HIGH_CLOCK,
        MANY_CORE
    }

    private record CpuSpec(boolean mbc, int gen, CpuProfile profile, int variantIndex) {
    }

    private static BufferedImage renderExonCpu(CpuSpec spec) {
        BufferedImage img = blank16();
        int gen = spec.gen();
        int v = spec.variantIndex();

        int substrate;
        int substrateDark;
        switch (gen) {
            case 1 -> {
                substrate = PCB_GREEN;
                substrateDark = PCB_GREEN_DARK;
            }
            case 2 -> {
                substrate = PCB_GREEN_G2;
                substrateDark = PCB_GREEN_DARK;
            }
            case 3 -> {
                substrate = PCB_TEAL_G3;
                substrateDark = 0xFF0E302C;
            }
            case 4 -> {
                substrate = EXON_PETROL;
                substrateDark = EXON_PETROL_DARK;
            }
            default -> {
                substrate = EXON_PETROL_G5;
                substrateDark = VOID_DARK;
            }
        }

        // Square LGA substrate 12x12 (X=2..13, Y=2..13)
        fillRect(img, 2, 2, 12, 12, substrate);
        fillRect(img, 2, 13, 12, 1, substrateDark);
        fillRect(img, 13, 2, 1, 12, substrateDark);

        // High-Clock profile: subtle gold/copper substrate accent stripe
        if (spec.profile() == CpuProfile.HIGH_CLOCK) {
            fillRect(img, 3, 2, 10, 1, COPPER);
            fillRect(img, 4, 13, 8, 1, GOLD_DARK);
        }

        // Side alignment notches (transparent, shifted by generation)
        int notchY = (gen <= 2) ? 6 : (gen == 3 ? 7 : 8);
        setPixel(img, 2, notchY, TRANSPARENT);
        setPixel(img, 13, notchY, TRANSPARENT);
        if (gen >= 4) {
            setPixel(img, 2, 4, TRANSPARENT);
            setPixel(img, 13, 4, TRANSPARENT);
        }

        // Tiny gold Pin-1 triangle bottom-left (2,13)
        setPixel(img, 2, 13, GOLD_BRIGHT);
        setPixel(img, 3, 13, GOLD_DARK);
        setPixel(img, 2, 12, GOLD_DARK);

        // Massive brushed silver metallic IHS (stepped LGA shape)
        fillRect(img, 4, 3, 8, 10, IHS_BASE);
        fillRect(img, 3, 5, 10, 6, IHS_BASE); // stepped LGA retention wings

        // Brushed metallic horizontal sheen bands
        fillRect(img, 4, 6, 8, 1, IHS_BRUSH);
        fillRect(img, 4, 9, 8, 1, IHS_BRUSH);

        // Top-left specular highlight bevel
        fillRect(img, 4, 3, 7, 1, HIGHLIGHT);
        fillRect(img, 4, 3, 1, 8, HIGHLIGHT);
        fillRect(img, 3, 5, 1, 5, HIGHLIGHT);

        // Bottom-right shadow bevel
        fillRect(img, 4, 12, 8, 1, IHS_SHADOW);
        fillRect(img, 11, 4, 1, 9, IHS_SHADOW);
        fillRect(img, 12, 6, 1, 5, IHS_SHADOW);

        // Many-Core profile: subtle multi-die engraving lines on IHS
        if (spec.profile() == CpuProfile.MANY_CORE) {
            fillRect(img, 6, 5, 1, 6, IHS_ETCH_LIGHT);
            fillRect(img, 9, 5, 1, 6, IHS_ETCH_LIGHT);
            fillRect(img, 5, 7, 6, 1, IHS_ETCH_LIGHT);
        }

        // Subtle SKU-unique laser-etched markings & tiny SMD cap layout
        applyCpuUniqueMarkings(img, v, false, spec.profile());

        return img;
    }

    private static BufferedImage renderMbcCpu(CpuSpec spec) {
        BufferedImage img = blank16();
        int gen = spec.gen();
        int v = spec.variantIndex();

        int substrate;
        int substrateDark;
        int borderAccent;
        switch (gen) {
            case 1 -> {
                substrate = PCB_GREEN;
                substrateDark = PCB_GREEN_DARK;
                borderAccent = COPPER_DARK;
            }
            case 2 -> {
                substrate = PCB_GREEN_G2;
                substrateDark = PCB_GREEN_DARK;
                borderAccent = STEEL_MID;
            }
            case 3 -> {
                substrate = 0xFF1E3834;
                substrateDark = 0xFF11211F;
                borderAccent = COPPER;
            }
            case 4 -> {
                substrate = MBC_RED_BASE;
                substrateDark = MBC_RED_DARK;
                borderAccent = MBC_ACCENT_RED_DARK;
            }
            default -> {
                substrate = MBC_RED_DARK;
                substrateDark = VOID_DARK;
                borderAccent = MBC_ACCENT_RED;
            }
        }

        // Distinctly wider rectangular package 14x11 (X=1..14, Y=2..12)
        fillRect(img, 1, 2, 14, 11, substrate);
        fillRect(img, 1, 12, 14, 1, substrateDark);
        fillRect(img, 14, 2, 1, 11, substrateDark);

        // Generation substrate accent strip along top/bottom
        fillRect(img, 2, 2, 12, 1, borderAccent);

        // High-Clock profile: subtle gold/copper substrate stripe
        if (spec.profile() == CpuProfile.HIGH_CLOCK) {
            fillRect(img, 2, 2, 12, 1, COPPER);
            fillRect(img, 3, 12, 10, 1, GOLD_DARK);
        }

        // Side alignment notches (transparent)
        int notchY = (gen <= 2) ? 6 : 7;
        setPixel(img, 1, notchY, TRANSPARENT);
        setPixel(img, 14, notchY, TRANSPARENT);

        // Tiny gold Pin-1 triangle bottom-left (1,12)
        setPixel(img, 1, 12, GOLD_BRIGHT);
        setPixel(img, 2, 12, GOLD_DARK);
        setPixel(img, 1, 11, GOLD_DARK);

        // Wide brushed silver metallic IHS X=2..13, Y=3..11 (chamfered corners for SP3/SP5 feel)
        fillRect(img, 2, 3, 12, 9, IHS_BASE);
        // Subtle chamfer corners show substrate underneath
        setPixel(img, 2, 3, substrate);
        setPixel(img, 13, 3, substrate);
        setPixel(img, 2, 11, substrate);
        setPixel(img, 13, 11, substrate);

        // Horizontal brushed aluminum sheen
        fillRect(img, 3, 5, 10, 1, IHS_BRUSH);
        fillRect(img, 3, 8, 10, 1, IHS_BRUSH);

        // Top-left highlight bevel
        fillRect(img, 3, 3, 9, 1, HIGHLIGHT);
        fillRect(img, 2, 4, 1, 6, HIGHLIGHT);

        // Bottom-right shadow bevel
        fillRect(img, 3, 11, 10, 1, IHS_SHADOW);
        fillRect(img, 13, 4, 1, 7, IHS_SHADOW);

        // Many-Core profile: subtle multi-chiplet engraving grid across wide IHS
        if (spec.profile() == CpuProfile.MANY_CORE) {
            fillRect(img, 5, 4, 1, 7, IHS_ETCH_LIGHT);
            fillRect(img, 8, 4, 1, 7, IHS_ETCH_LIGHT);
            fillRect(img, 10, 4, 1, 7, IHS_ETCH_LIGHT);
            fillRect(img, 3, 7, 10, 1, IHS_ETCH_LIGHT);
        }

        // Subtle SKU-unique laser-etched markings & substrate capacitor pads
        applyCpuUniqueMarkings(img, v, true, spec.profile());

        return img;
    }

    /**
     * Applies unique laser-etched SKU micro-markings on the IHS and unique SMD pad bits on the
     * substrate rim so all 20 CPUs are guaranteed pixel-unique with realistic aesthetics.
     */
    private static void applyCpuUniqueMarkings(BufferedImage img, int variant, boolean mbc, CpuProfile profile) {
        int etchA = (profile == CpuProfile.HIGH_CLOCK) ? 0xFF5D6673 : IHS_ETCH;
        int etchB = IHS_ETCH_LIGHT;

        // 5-bit binary code etched subtly as 1-px micro-dots in top text band (realistic laser text)
        int startX = mbc ? 4 : 5;
        int row1Y = mbc ? 5 : 5;
        int row2Y = mbc ? 9 : 9;

        for (int bit = 0; bit < 5; bit++) {
            boolean set = ((variant >> bit) & 1) != 0;
            int px = startX + bit;
            if (px < (mbc ? 12 : 11)) {
                setPixel(img, px, row1Y, set ? etchA : IHS_BRUSH);
                // Complementary faint barcode dot on lower etched line
                boolean set2 = (((variant * 3 + 5) >> bit) & 1) != 0;
                setPixel(img, px + 1, row2Y, set2 ? etchB : IHS_BASE);
            }
        }

        // Unique tiny gold SMD contact pad pair on substrate edge
        int padOffset = variant % 6;
        if (!mbc) {
            setPixel(img, 4 + padOffset, 2, (variant % 2 == 0) ? GOLD_BRIGHT : COPPER);
            setPixel(img, 10 - (variant % 4), 13, (variant % 3 == 0) ? GOLD_BRIGHT : GOLD_DARK);
        } else {
            setPixel(img, 3 + padOffset, 12, (variant % 2 == 0) ? GOLD_BRIGHT : GOLD);
            setPixel(img, 12 - (variant % 5), 2, (variant % 3 == 0) ? GOLD_BRIGHT : COPPER);
        }
    }

    // -------------------------------------------------------------------------
    // 4. RAM DIMMs (5 items, 14x6, X=1..14, Y=5..10)
    // -------------------------------------------------------------------------

    private static BufferedImage renderRam(int ddr) {
        BufferedImage img = blank16();

        // Generation-specific PCB / heatspreader aesthetics
        int bodyColor;
        int bodyTop;
        int bodyShadow;
        int stripeColor;
        switch (ddr) {
            case 1 -> {
                // Bare classic green PCB + black DRAM chips
                bodyColor = PCB_GREEN;
                bodyTop = PCB_GREEN_LIGHT;
                bodyShadow = PCB_GREEN_DARK;
                stripeColor = PCB_GREEN_LIGHT;
            }
            case 2 -> {
                // Darker green/black PCB + small spec sticker
                bodyColor = 0xFF163D28;
                bodyTop = 0xFF215237;
                bodyShadow = 0xFF0E291A;
                stripeColor = T2;
            }
            case 3 -> {
                // Matte black PCB + silver/dark label bar
                bodyColor = ANTHRACITE_DARK;
                bodyTop = STEEL_DARK;
                bodyShadow = VOID_DARK;
                stripeColor = T3;
            }
            case 4 -> {
                // Anthracite heatspreader + cyan accent stripe
                bodyColor = ANTHRACITE_LIGHT;
                bodyTop = STEEL_MID;
                bodyShadow = ANTHRACITE_DARK;
                stripeColor = T4;
            }
            default -> {
                // DDR5 dark sculpted heatspreader + purple/gold accent stripe
                bodyColor = 0xFF151920;
                bodyTop = STEEL_DARK;
                bodyShadow = VOID_DARK;
                stripeColor = T5;
            }
        }

        // Main stick body X=1..14, Y=5..9 (Y=10 is the gold contact bar)
        fillRect(img, 1, 5, 14, 5, bodyColor);
        fillRect(img, 1, 5, 14, 1, bodyTop);
        fillRect(img, 1, 9, 14, 1, bodyShadow);

        // Side mounting notches strictly transparent
        setPixel(img, 1, 7, TRANSPARENT);
        setPixel(img, 14, 7, TRANSPARENT);

        if (ddr == 1) {
            // Bare green PCB: 4 discrete black DRAM chips + tiny SPD chip
            fillRect(img, 2, 6, 2, 3, VOID_DARK);
            fillRect(img, 5, 6, 2, 3, VOID_DARK);
            fillRect(img, 8, 6, 2, 3, VOID_DARK);
            fillRect(img, 11, 6, 2, 3, VOID_DARK);
            setPixel(img, 13, 8, STEEL_LIGHT); // SPD IC
            setPixel(img, 3, 6, STEEL_DARK);
        } else if (ddr == 2) {
            // Darker PCB + denser chips + small white spec sticker
            fillRect(img, 2, 6, 2, 3, VOID_DARK);
            fillRect(img, 5, 6, 2, 3, ANTHRACITE_DARK);
            fillRect(img, 8, 6, 2, 3, VOID_DARK);
            fillRect(img, 11, 6, 2, 3, VOID_DARK);
            // Small white sticker on left-middle
            fillRect(img, 6, 6, 3, 2, LABEL_LIGHT);
            setPixel(img, 7, 7, ANTHRACITE_DARK);
            setPixel(img, 10, 8, GOLD_DARK);
        } else if (ddr == 3) {
            // Black PCB + slim silver/dark label plate across middle
            fillRect(img, 2, 6, 12, 3, ANTHRACITE_LIGHT);
            fillRect(img, 3, 6, 10, 2, STEEL_LIGHT);
            fillRect(img, 3, 6, 10, 1, HIGHLIGHT);
            fillRect(img, 4, 7, 6, 1, ANTHRACITE_DARK);
            fillRect(img, 11, 7, 2, 1, stripeColor); // subtle gold T3 badge
            // Tiny black DRAM chips peeking below
            for (int x = 3; x <= 11; x += 2) {
                setPixel(img, x, 8, VOID_DARK);
            }
        } else if (ddr == 4) {
            // Anthracite beveled heatspreader + cyan top stripe
            fillRect(img, 2, 5, 12, 1, stripeColor);
            setPixel(img, 1, 5, STEEL_LIGHT);
            setPixel(img, 14, 5, STEEL_DARK);
            // Sculpted heatspreader ridges
            fillRect(img, 2, 6, 12, 3, STEEL_DARK);
            fillRect(img, 3, 6, 10, 1, STEEL_MID);
            fillRect(img, 3, 8, 10, 1, ANTHRACITE_DARK);
            // Subtle vertical heatspreader vents
            for (int x = 4; x <= 11; x += 3) {
                fillRect(img, x, 6, 1, 2, ANTHRACITE_DARK);
            }
            setPixel(img, 12, 7, T4); // right-side accent dot
        } else {
            // DDR5: dark anodized heatspreader with purple/gold dual accent stripe & PMIC center ridge
            fillRect(img, 2, 5, 9, 1, stripeColor); // purple accent
            fillRect(img, 11, 5, 3, 1, GOLD); // gold accent
            setPixel(img, 1, 5, HIGHLIGHT);
            // Sculpted armor plates
            fillRect(img, 2, 6, 12, 3, ANTHRACITE_LIGHT);
            fillRect(img, 3, 6, 4, 2, STEEL_DARK);
            fillRect(img, 9, 6, 4, 2, STEEL_DARK);
            // Central PMIC metallic ridge
            fillRect(img, 7, 6, 2, 3, STEEL_MID);
            setPixel(img, 7, 6, HIGHLIGHT);
            setPixel(img, 8, 8, GOLD_BRIGHT);
            // Purple/cyan underside highlight
            fillRect(img, 3, 8, 3, 1, shade(T5, 0.7f));
            fillRect(img, 10, 8, 3, 1, GOLD_DARK);
        }

        // Bottom gold contact bar Y=10 (X=2..13) with monotonically migrating transparent notch
        int notchX = 4 + ddr; // ddr1->5, ddr2->6, ddr3->7, ddr4->8, ddr5->9
        fillRect(img, 2, 10, 12, 1, GOLD);
        for (int x = 3; x <= 12; x += 2) {
            setPixel(img, x, 10, GOLD_BRIGHT);
        }
        setPixel(img, notchX, 10, TRANSPARENT);

        return img;
    }

    // -------------------------------------------------------------------------
    // Local helpers (zero cross-imports to other datagen.texture classes)
    // -------------------------------------------------------------------------

    private static int tierColor(int tier) {
        return switch (tier) {
            case 1 -> T1;
            case 2 -> T2;
            case 3 -> T3;
            case 4 -> T4;
            case 5 -> T5;
            case 6 -> T6;
            default -> T1;
        };
    }

    private static int shade(int argb, float factor) {
        int a = (argb >>> 24) & 0xFF;
        int r = Math.clamp(Math.round(((argb >>> 16) & 0xFF) * factor), 0, 255);
        int g = Math.clamp(Math.round(((argb >>> 8) & 0xFF) * factor), 0, 255);
        int b = Math.clamp(Math.round((argb & 0xFF) * factor), 0, 255);
        return (a << 24) | (r << 16) | (g << 8) | b;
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
}
