package de.mts.beyondstorage.neoforge.catalog;

import de.mts.beyondstorage.neoforge.catalog.CatalogIconStyle.IconArchetype;
import de.mts.beyondstorage.neoforge.catalog.CatalogRecipeSpec.IngredientEntry;

import java.util.List;

/**
 * FML-free catalog shard declaring 85 PCIe Network Interface Cards (NICs/DPUs),
 * Storage HBAs, RAID Cache Controllers, and 0-lane SAS Expanders.
 */
public final class NicAndStorageCardShard {
    private static final String MOD = "beyondstorage:";
    private static final String MC = "minecraft:";

    // Existing & networking-shard intermediates used in monotonic upgrade chains
    private static final String CERAMIC = MOD + "ceramic_substrate";
    private static final String COPPER_TRACE = MOD + "copper_trace";
    private static final String GOLD_TRACE = MOD + "gold_trace";
    private static final String HEATSPREADER = MOD + "graphite_heatspreader";
    private static final String PIEZO = MOD + "piezo_oscillator";
    private static final String OPTIC_BUS = MOD + "optic_bus";
    private static final String INTERPOSER = MOD + "interposer_3d";
    private static final String LOGIC_DIE = MOD + "logic_die";
    private static final String MEMORY_DIE = MOD + "memory_die";
    private static final String COMPUTE_DIE = MOD + "compute_die";
    private static final String OPTIC_DIE = MOD + "optic_die";

    private static final String XCVR_1G = MOD + "transceiver_sfp_1g";
    private static final String XCVR_10G = MOD + "transceiver_sfp_plus_10g";
    private static final String XCVR_25G = MOD + "transceiver_sfp28_25g";
    private static final String XCVR_100G = MOD + "transceiver_qsfp28_100g";
    private static final String XCVR_400G = MOD + "transceiver_qsfp_dd_400g";
    private static final String XCVR_800G = MOD + "transceiver_osfp_800g";

    private static final String CARD_HBA_SATA_8 = MOD + "card_hba_sata_8";
    private static final String CARD_HBA_SAS_16 = MOD + "card_hba_sas_16";

    private static final String IRON_INGOT = MC + "iron_ingot";
    private static final String COPPER_INGOT = MC + "copper_ingot";
    private static final String IRON_BARS = MC + "iron_bars";

    private static final String LP = "pcie_lp";
    private static final String FH = "pcie_fh";

    private static final int FF_LP = 0;
    private static final int FF_FH = 1;
    private static final int FF_OCP3 = 2;
    private static final int FF_DPU = 3;

    private NicAndStorageCardShard() {
    }

    public static List<CatalogSkuSpec> build() {
        List<CatalogSkuSpec> skus = new java.util.ArrayList<>(85);
        addNics(skus);
        addHbasAndRaid(skus);
        addSasExpanders(skus);
        return List.copyOf(skus);
    }

    // =========================================================================
    // 1. Network Interface Cards & DPUs (42 SKUs, sort 500..541, seed 6000..6041)
    // =========================================================================
    private static void addNics(List<CatalogSkuSpec> out) {
        int sort = 500;
        int seed = 6000;

        // Tier 1: 1G / 2.5G (4)
        out.add(nic("nic_1g_single_lp", sort++, "1G Single-Port NIC (LP)", "1G-Netzwerkkarte 1-Port (LP)",
                LP, 1, 1, 1_000, 64, 8, 3, 5, 1, 0x3B8258, 0x8FC7A2, FF_LP, seed++,
                CatalogRecipeSpec.of("nic_1g_single_lp", 1,
                        item(CERAMIC, 1), item(COPPER_TRACE, 2), item(XCVR_1G, 1), item(IRON_INGOT, 1))));
        out.add(nic("nic_1g_dual_lp", sort++, "1G Dual-Port NIC (LP)", "1G-Netzwerkkarte 2-Port (LP)",
                LP, 4, 2, 1_000, 128, 12, 4, 7, 1, 0x3E8A5E, 0x99D1AB, FF_LP, seed++,
                chain("nic_1g_dual_lp", "nic_1g_single_lp", item(XCVR_1G, 1), item(COPPER_TRACE, 1))));
        out.add(nic("nic_1g_quad_lp", sort++, "1G Quad-Port NIC (LP)", "1G-Netzwerkkarte 4-Port (LP)",
                LP, 4, 4, 1_000, 192, 16, 6, 10, 1, 0x429264, 0xA2DBB4, FF_LP, seed++,
                chain("nic_1g_quad_lp", "nic_1g_dual_lp", item(XCVR_1G, 2), item(LOGIC_DIE, 1))));
        out.add(nic("nic_2_5g_dual_lp", sort++, "2.5G Dual-Port NIC (LP)", "2,5G-Netzwerkkarte 2-Port (LP)",
                LP, 4, 2, 2_500, 256, 18, 7, 11, 1, 0x2F9478, 0x7ED8C0, FF_LP, seed++,
                chain("nic_2_5g_dual_lp", "nic_1g_quad_lp", item(PIEZO, 1), item(COPPER_TRACE, 1))));

        // Tier 2: 10G (6)
        out.add(nic("nic_10g_single_rj45_lp", sort++, "10GBASE-T Single-Port NIC (LP)", "10GBASE-T-Netzwerkkarte 1-Port (LP)",
                LP, 4, 1, 10_000, 320, 22, 8, 14, 2, 0x1D8DA8, 0x7AD3E6, FF_LP, seed++,
                chain("nic_10g_single_rj45_lp", "nic_2_5g_dual_lp", item(XCVR_10G, 1), item(HEATSPREADER, 1))));
        out.add(nic("nic_10g_dual_rj45_lp", sort++, "10GBASE-T Dual-Port NIC (LP)", "10GBASE-T-Netzwerkkarte 2-Port (LP)",
                LP, 8, 2, 10_000, 448, 28, 10, 17, 2, 0x1F95B2, 0x82DAEC, FF_LP, seed++,
                chain("nic_10g_dual_rj45_lp", "nic_10g_single_rj45_lp", item(XCVR_10G, 1), item(COPPER_TRACE, 1))));
        out.add(nic("nic_10g_dual_rj45_fh", sort++, "10GBASE-T Dual-Port NIC (FH)", "10GBASE-T-Netzwerkkarte 2-Port (FH)",
                FH, 8, 2, 10_000, 480, 30, 11, 18, 2, 0x229DBB, 0x8CE0F0, FF_FH, seed++,
                chain("nic_10g_dual_rj45_fh", "nic_10g_dual_rj45_lp", item(HEATSPREADER, 1), item(IRON_INGOT, 1))));
        out.add(nic("nic_10g_dual_sfp_lp", sort++, "10G Dual-Port SFP+ NIC (LP)", "10G-SFP+-Netzwerkkarte 2-Port (LP)",
                LP, 8, 2, 10_000, 512, 26, 9, 15, 2, 0x1A9EC4, 0x7CE6FA, FF_LP, seed++,
                chain("nic_10g_dual_sfp_lp", "nic_10g_dual_rj45_fh", item(OPTIC_DIE, 1), item(GOLD_TRACE, 1))));
        out.add(nic("nic_ocp3_10g_dual_lp", sort++, "10G Dual-Port OCP 3.0 NIC (LP)", "10G-OCP-3.0-Netzwerkkarte 2-Port (LP)",
                LP, 8, 2, 10_000, 512, 24, 8, 14, 2, 0x3A8FA6, 0xC6D2DC, FF_OCP3, seed++,
                chain("nic_ocp3_10g_dual_lp", "nic_10g_dual_sfp_lp", item(CERAMIC, 1), item(LOGIC_DIE, 1))));
        out.add(nic("nic_10g_quad_sfp_fh", sort++, "10G Quad-Port SFP+ NIC (FH)", "10G-SFP+-Netzwerkkarte 4-Port (FH)",
                FH, 8, 4, 10_000, 640, 38, 13, 22, 2, 0x1DA8CF, 0x89ECFF, FF_FH, seed++,
                chain("nic_10g_quad_sfp_fh", "nic_ocp3_10g_dual_lp", item(XCVR_10G, 2), item(GOLD_TRACE, 1))));
        out.add(nic("nic_10g_octa_sfp_fh", sort++, "10G Octa-Port SFP+ NIC (FH)", "10G-SFP+-Netzwerkkarte 8-Port (FH)",
                FH, 16, 8, 10_000, 896, 56, 18, 32, 2, 0x17B2DC, 0x99F0FF, FF_FH, seed++,
                chain("nic_10g_octa_sfp_fh", "nic_10g_quad_sfp_fh", item(XCVR_10G, 4), item(LOGIC_DIE, 1))));

        // Tier 3: 25G / 40G / 50G (9)
        out.add(nic("nic_25g_single_sfp28_lp", sort++, "25G Single-Port SFP28 NIC (LP)", "25G-SFP28-Netzwerkkarte 1-Port (LP)",
                LP, 8, 1, 25_000, 768, 36, 12, 20, 3, 0x2968D9, 0x8AB4FF, FF_LP, seed++,
                chain("nic_25g_single_sfp28_lp", "nic_10g_octa_sfp_fh", item(XCVR_25G, 1), item(OPTIC_BUS, 1))));
        out.add(nic("nic_25g_dual_sfp28_lp", sort++, "25G Dual-Port SFP28 NIC (LP)", "25G-SFP28-Netzwerkkarte 2-Port (LP)",
                LP, 8, 2, 25_000, 1024, 48, 15, 26, 3, 0x2D6CE6, 0x94BAFF, FF_LP, seed++,
                chain("nic_25g_dual_sfp28_lp", "nic_25g_single_sfp28_lp", item(XCVR_25G, 1), item(GOLD_TRACE, 1))));
        out.add(nic("nic_25g_dual_sfp28_fh", sort++, "25G Dual-Port SFP28 NIC (FH)", "25G-SFP28-Netzwerkkarte 2-Port (FH)",
                FH, 8, 2, 25_000, 1088, 52, 16, 28, 3, 0x3172EE, 0x9EC2FF, FF_FH, seed++,
                chain("nic_25g_dual_sfp28_fh", "nic_25g_dual_sfp28_lp", item(HEATSPREADER, 1), item(OPTIC_DIE, 1))));
        out.add(nic("nic_ocp3_25g_dual_lp", sort++, "25G Dual-Port OCP 3.0 NIC (LP)", "25G-OCP-3.0-Netzwerkkarte 2-Port (LP)",
                LP, 8, 2, 25_000, 1088, 46, 14, 24, 3, 0x3E76D6, 0xCFD8E3, FF_OCP3, seed++,
                chain("nic_ocp3_25g_dual_lp", "nic_25g_dual_sfp28_fh", item(CERAMIC, 1), item(COPPER_TRACE, 1))));
        out.add(nic("nic_dpu_bf2_25g_dual_lp", sort++, "25G Dual-Port BF-2 SmartNIC DPU (LP)", "25G-BF-2-SmartNIC-DPU 2-Port (LP)",
                LP, 8, 2, 25_000, 1280, 74, 22, 38, 3, 0x2B5FC4, 0xE6B84C, FF_DPU, seed++,
                chain("nic_dpu_bf2_25g_dual_lp", "nic_ocp3_25g_dual_lp", item(COMPUTE_DIE, 1), item(MEMORY_DIE, 1))));
        out.add(nic("nic_40g_dual_qsfp_fh", sort++, "40G Dual-Port QSFP+ NIC (FH)", "40G-QSFP+-Netzwerkkarte 2-Port (FH)",
                FH, 8, 2, 40_000, 1408, 66, 20, 34, 3, 0x3B66F0, 0xA8BEFF, FF_FH, seed++,
                chain("nic_40g_dual_qsfp_fh", "nic_dpu_bf2_25g_dual_lp", item(XCVR_25G, 2), item(OPTIC_BUS, 1))));
        out.add(nic("nic_50g_dual_sfp56_lp", sort++, "50G Dual-Port SFP56 NIC (LP)", "50G-SFP56-Netzwerkkarte 2-Port (LP)",
                LP, 8, 2, 50_000, 1600, 78, 22, 38, 3, 0x4560EB, 0xB0C2FF, FF_LP, seed++,
                chain("nic_50g_dual_sfp56_lp", "nic_40g_dual_qsfp_fh", item(OPTIC_DIE, 1), item(PIEZO, 1))));
        out.add(nic("nic_50g_dual_sfp56_fh", sort++, "50G Dual-Port SFP56 NIC (FH)", "50G-SFP56-Netzwerkkarte 2-Port (FH)",
                FH, 16, 2, 50_000, 1728, 84, 24, 42, 3, 0x4B64F2, 0xBAC8FF, FF_FH, seed++,
                chain("nic_50g_dual_sfp56_fh", "nic_50g_dual_sfp56_lp", item(HEATSPREADER, 1), item(GOLD_TRACE, 1))));
        out.add(nic("nic_25g_quad_sfp28_fh", sort++, "25G Quad-Port SFP28 NIC (FH)", "25G-SFP28-Netzwerkkarte 4-Port (FH)",
                FH, 16, 4, 25_000, 1792, 88, 25, 44, 3, 0x2674F5, 0x99C7FF, FF_FH, seed++,
                chain("nic_25g_quad_sfp28_fh", "nic_50g_dual_sfp56_fh", item(XCVR_25G, 2), item(LOGIC_DIE, 1))));

        // Tier 4: 100G / 200G (12)
        out.add(nic("nic_100g_single_qsfp28_lp", sort++, "100G Single-Port QSFP28 NIC (LP)", "100G-QSFP28-Netzwerkkarte 1-Port (LP)",
                LP, 16, 1, 100_000, 2048, 96, 26, 46, 4, 0x6248CC, 0xB8A6FF, FF_LP, seed++,
                chain("nic_100g_single_qsfp28_lp", "nic_25g_quad_sfp28_fh", item(XCVR_100G, 1), item(OPTIC_BUS, 1))));
        out.add(nic("nic_100g_single_qsfp28_fh", sort++, "100G Single-Port QSFP28 NIC (FH)", "100G-QSFP28-Netzwerkkarte 1-Port (FH)",
                FH, 16, 1, 100_000, 2176, 102, 27, 48, 4, 0x6A4FD4, 0xC0B0FF, FF_FH, seed++,
                chain("nic_100g_single_qsfp28_fh", "nic_100g_single_qsfp28_lp", item(HEATSPREADER, 1), item(COPPER_TRACE, 1))));
        out.add(nic("nic_100g_dual_qsfp28_lp", sort++, "100G Dual-Port QSFP28 NIC (LP)", "100G-QSFP28-Netzwerkkarte 2-Port (LP)",
                LP, 16, 2, 100_000, 2560, 125, 30, 54, 4, 0x6E4ED6, 0xC8B6FF, FF_LP, seed++,
                chain("nic_100g_dual_qsfp28_lp", "nic_100g_single_qsfp28_fh", item(XCVR_100G, 1), item(GOLD_TRACE, 1))));
        out.add(nic("nic_100g_dual_qsfp28_fh", sort++, "100G Dual-Port QSFP28 NIC (FH)", "100G-QSFP28-Netzwerkkarte 2-Port (FH)",
                FH, 16, 2, 100_000, 2688, 132, 32, 56, 4, 0x7654DE, 0xCEBDFF, FF_FH, seed++,
                chain("nic_100g_dual_qsfp28_fh", "nic_100g_dual_qsfp28_lp", item(HEATSPREADER, 1), item(LOGIC_DIE, 1))));
        out.add(nic("nic_ocp3_100g_dual_lp", sort++, "100G Dual-Port OCP 3.0 NIC (LP)", "100G-OCP-3.0-Netzwerkkarte 2-Port (LP)",
                LP, 16, 2, 100_000, 2688, 120, 29, 52, 4, 0x6C5CE0, 0xD3DCE6, FF_OCP3, seed++,
                chain("nic_ocp3_100g_dual_lp", "nic_100g_dual_qsfp28_fh", item(CERAMIC, 1), item(OPTIC_DIE, 1))));
        out.add(nic("nic_dpu_bf2_100g_dual_fh", sort++, "100G Dual-Port BF-2 SmartNIC DPU (FH)", "100G-BF-2-SmartNIC-DPU 2-Port (FH)",
                FH, 16, 2, 100_000, 3072, 180, 38, 70, 4, 0x5C46BF, 0xF0C04E, FF_DPU, seed++,
                chain("nic_dpu_bf2_100g_dual_fh", "nic_ocp3_100g_dual_lp", item(COMPUTE_DIE, 1), item(MEMORY_DIE, 1))));
        out.add(nic("nic_100g_quad_qsfp28_fh", sort++, "100G Quad-Port QSFP28 NIC (FH)", "100G-QSFP28-Netzwerkkarte 4-Port (FH)",
                FH, 16, 4, 100_000, 3584, 195, 40, 72, 4, 0x7D4EE8, 0xD5BAFF, FF_FH, seed++,
                chain("nic_100g_quad_qsfp28_fh", "nic_dpu_bf2_100g_dual_fh", item(XCVR_100G, 2), item(OPTIC_BUS, 1))));
        out.add(nic("nic_200g_single_qsfp56_lp", sort++, "200G Single-Port QSFP56 NIC (LP)", "200G-QSFP56-Netzwerkkarte 1-Port (LP)",
                LP, 16, 1, 200_000, 3200, 165, 34, 62, 4, 0x8A4AD9, 0xE0B8FF, FF_LP, seed++,
                chain("nic_200g_single_qsfp56_lp", "nic_100g_quad_qsfp28_fh", item(XCVR_100G, 1), item(INTERPOSER, 1))));
        out.add(nic("nic_200g_cx7_dual_lp", sort++, "200G Dual-Port ConnectX-7 NIC (LP)", "200G-ConnectX-7-Netzwerkkarte 2-Port (LP)",
                LP, 16, 2, 200_000, 4096, 220, 42, 76, 4, 0x944CE0, 0xE6C2FF, FF_LP, seed++,
                chain("nic_200g_cx7_dual_lp", "nic_200g_single_qsfp56_lp", item(XCVR_100G, 2), item(PIEZO, 1))));
        out.add(nic("nic_ocp3_200g_dual_lp", sort++, "200G Dual-Port OCP 3.0 NIC (LP)", "200G-OCP-3.0-Netzwerkkarte 2-Port (LP)",
                LP, 16, 2, 200_000, 4096, 210, 40, 72, 4, 0x8B58D8, 0xD8E0EA, FF_OCP3, seed++,
                chain("nic_ocp3_200g_dual_lp", "nic_200g_cx7_dual_lp", item(CERAMIC, 1), item(GOLD_TRACE, 1))));
        out.add(nic("nic_200g_dual_qsfp56_fh", sort++, "200G Dual-Port QSFP56 NIC (FH)", "200G-QSFP56-Netzwerkkarte 2-Port (FH)",
                FH, 16, 2, 200_000, 4352, 235, 44, 78, 4, 0x9B4CE6, 0xEBC8FF, FF_FH, seed++,
                chain("nic_200g_dual_qsfp56_fh", "nic_ocp3_200g_dual_lp", item(HEATSPREADER, 1), item(OPTIC_BUS, 1))));
        out.add(nic("nic_dpu_bf3_200g_dual_fh", sort++, "200G Dual-Port BF-3 SmartNIC DPU (FH)", "200G-BF-3-SmartNIC-DPU 2-Port (FH)",
                FH, 16, 2, 200_000, 4864, 290, 52, 92, 5, 0x8A3AB8, 0xF5C84E, FF_DPU, seed++,
                chain("nic_dpu_bf3_200g_dual_fh", "nic_200g_dual_qsfp56_fh", item(COMPUTE_DIE, 2), item(MEMORY_DIE, 1))));

        // Tier 5: 400G (7)
        out.add(nic("nic_400g_cx7_single_lp", sort++, "400G Single-Port ConnectX-7 NIC (LP)", "400G-ConnectX-7-Netzwerkkarte 1-Port (LP)",
                LP, 16, 1, 400_000, 5120, 260, 46, 82, 5, 0xCC4A88, 0xFFA6CE, FF_LP, seed++,
                chain("nic_400g_cx7_single_lp", "nic_dpu_bf3_200g_dual_fh", item(XCVR_400G, 1), item(INTERPOSER, 1))));
        out.add(nic("nic_ocp3_400g_single_lp", sort++, "400G Single-Port OCP 3.0 NIC (LP)", "400G-OCP-3.0-Netzwerkkarte 1-Port (LP)",
                LP, 16, 1, 400_000, 5120, 250, 44, 78, 5, 0xC4568C, 0xE0E6EE, FF_OCP3, seed++,
                chain("nic_ocp3_400g_single_lp", "nic_400g_cx7_single_lp", item(CERAMIC, 1), item(OPTIC_BUS, 1))));
        out.add(nic("nic_400g_single_qsfp_dd_fh", sort++, "400G Single-Port QSFP-DD NIC (FH)", "400G-QSFP-DD-Netzwerkkarte 1-Port (FH)",
                FH, 16, 1, 400_000, 5632, 285, 48, 86, 5, 0xD94E8F, 0xFFB0D6, FF_FH, seed++,
                chain("nic_400g_single_qsfp_dd_fh", "nic_ocp3_400g_single_lp", item(HEATSPREADER, 1), item(GOLD_TRACE, 1))));
        out.add(nic("nic_400g_single_osfp_fh", sort++, "400G Single-Port OSFP NIC (FH)", "400G-OSFP-Netzwerkkarte 1-Port (FH)",
                FH, 16, 1, 400_000, 5888, 300, 50, 88, 5, 0xE05494, 0xFFBCDD, FF_FH, seed++,
                chain("nic_400g_single_osfp_fh", "nic_400g_single_qsfp_dd_fh", item(OPTIC_DIE, 1), item(LOGIC_DIE, 1))));
        out.add(nic("nic_dpu_bf3_400g_single_fh", sort++, "400G Single-Port BF-3 SmartNIC DPU (FH)", "400G-BF-3-SmartNIC-DPU 1-Port (FH)",
                FH, 16, 1, 400_000, 6656, 360, 58, 104, 5, 0xC23B7D, 0xFAD05A, FF_DPU, seed++,
                chain("nic_dpu_bf3_400g_single_fh", "nic_400g_single_osfp_fh", item(COMPUTE_DIE, 2), item(MEMORY_DIE, 2))));
        out.add(nic("nic_400g_cx7_dual_fh", sort++, "400G Dual-Port ConnectX-7 NIC (FH)", "400G-ConnectX-7-Netzwerkkarte 2-Port (FH)",
                FH, 16, 2, 400_000, 7680, 395, 62, 112, 5, 0xE64B82, 0xFFC2D4, FF_FH, seed++,
                chain("nic_400g_cx7_dual_fh", "nic_dpu_bf3_400g_single_fh", item(XCVR_400G, 1), item(INTERPOSER, 1))));
        out.add(nic("nic_400g_dual_qsfp_dd_fh", sort++, "400G Dual-Port QSFP-DD NIC (FH)", "400G-QSFP-DD-Netzwerkkarte 2-Port (FH)",
                FH, 16, 2, 400_000, 8192, 420, 64, 116, 5, 0xEB5286, 0xFFC9DB, FF_FH, seed++,
                chain("nic_400g_dual_qsfp_dd_fh", "nic_400g_cx7_dual_fh", item(OPTIC_BUS, 2), item(HEATSPREADER, 1))));

        // Tier 6: 400G Dual OSFP & 800G (3)
        out.add(nic("nic_400g_dual_osfp_fh", sort++, "400G Dual-Port OSFP NIC (FH)", "400G-OSFP-Netzwerkkarte 2-Port (FH)",
                FH, 16, 2, 400_000, 9216, 480, 68, 122, 6, 0xE6782C, 0xFFD28F, FF_FH, seed++,
                chain("nic_400g_dual_osfp_fh", "nic_400g_dual_qsfp_dd_fh", item(XCVR_800G, 1), item(GOLD_TRACE, 1))));
        out.add(nic("nic_800g_single_osfp_fh", sort++, "800G Single-Port OSFP NIC (FH)", "800G-OSFP-Netzwerkkarte 1-Port (FH)",
                FH, 16, 1, 800_000, 11264, 580, 74, 132, 6, 0xEB8E2C, 0xFFE09E, FF_FH, seed++,
                chain("nic_800g_single_osfp_fh", "nic_400g_dual_osfp_fh", item(INTERPOSER, 1), item(OPTIC_DIE, 2))));
        out.add(nic("nic_800g_cx8_dual_fh", sort++, "800G Dual-Port ConnectX-8 NIC (FH)", "800G-ConnectX-8-Netzwerkkarte 2-Port (FH)",
                FH, 16, 2, 800_000, 16384, 820, 88, 156, 6, 0xF0A830, 0xFFF0B0, FF_FH, seed++,
                chain("nic_800g_cx8_dual_fh", "nic_800g_single_osfp_fh", item(XCVR_800G, 1), item(INTERPOSER, 2), item(OPTIC_BUS, 1))));
    }

    // =========================================================================
    // 2. Storage HBAs & RAID Controllers (28 SKUs, sort 600..627, seed 6100..6127)
    // =========================================================================
    private static void addHbasAndRaid(List<CatalogSkuSpec> out) {
        int sort = 600;
        int seed = 6100;

        // SATA HBAs (2)
        out.add(hba("hba_sata_4i_lp", sort++, "SATA-3 HBA 4i (LP)", "SATA-3-HBA 4i (LP)",
                LP, 4, 4, 0, 0, 14, 7, 9, 1, 0x35967B, 0x90D9C2, FF_LP, seed++,
                CatalogRecipeSpec.of("hba_sata_4i_lp", 1,
                        item(CARD_HBA_SATA_8, 1), item(COPPER_TRACE, 1), item(COPPER_INGOT, 1))));
        out.add(hba("hba_sata_16i_fh", sort++, "SATA-3 HBA 16i (FH)", "SATA-3-HBA 16i (FH)",
                FH, 8, 16, 0, 0, 42, 16, 20, 2, 0x2F8E72, 0x8CE0C5, FF_FH, seed++,
                chain("hba_sata_16i_fh", "hba_sata_4i_lp", item(COPPER_TRACE, 2), item(IRON_INGOT, 1))));

        // SAS-2 HBAs (2)
        out.add(hba("hba_sas2_8i_lp", sort++, "SAS-2 HBA 8i (LP)", "SAS-2-HBA 8i (LP)",
                LP, 8, 0, 8, 0, 32, 13, 16, 2, 0x4B77A8, 0x9EC2EA, FF_LP, seed++,
                chain("hba_sas2_8i_lp", "hba_sata_16i_fh", item(LOGIC_DIE, 1), item(CERAMIC, 1))));
        out.add(hba("hba_sas2_8e_lp", sort++, "SAS-2 HBA 8e External (LP)", "SAS-2-HBA 8e Extern (LP)",
                LP, 8, 0, 8, 0, 36, 14, 18, 2, 0x4670A0, 0x96BBE6, FF_LP, seed++,
                chain("hba_sas2_8e_lp", "hba_sas2_8i_lp", item(GOLD_TRACE, 1), item(COPPER_INGOT, 1))));

        // SAS-3 HBAs (6)
        out.add(hba("hba_sas3_4i_lp", sort++, "SAS-3 HBA 4i (LP)", "SAS-3-HBA 4i (LP)",
                LP, 4, 0, 4, 0, 28, 11, 14, 2, 0x2C6FB8, 0x8BC2FA, FF_LP, seed++,
                chain("hba_sas3_4i_lp", "hba_sas2_8e_lp", item(LOGIC_DIE, 1), item(COPPER_TRACE, 1))));
        out.add(hba("hba_sas3_8i_lp", sort++, "SAS-3 HBA 8i (LP)", "SAS-3-HBA 8i (LP)",
                LP, 8, 0, 8, 0, 44, 17, 21, 3, 0x2968B0, 0x87BCFA, FF_LP, seed++,
                chain("hba_sas3_8i_lp", "hba_sas3_4i_lp", item(GOLD_TRACE, 1), item(HEATSPREADER, 1))));
        out.add(hba("hba_sas3_8e_lp", sort++, "SAS-3 HBA 8e External (LP)", "SAS-3-HBA 8e Extern (LP)",
                LP, 8, 0, 8, 0, 48, 18, 23, 3, 0x2562AA, 0x82B6F5, FF_LP, seed++,
                chain("hba_sas3_8e_lp", "hba_sas3_8i_lp", item(IRON_INGOT, 1), item(CERAMIC, 1))));
        out.add(hba("hba_sas3_16i_lp", sort++, "SAS-3 HBA 16i (LP)", "SAS-3-HBA 16i (LP)",
                LP, 8, 0, 16, 0, 74, 25, 31, 3, 0x2278C4, 0x8ECCFF, FF_LP, seed++,
                chain("hba_sas3_16i_lp", "hba_sas3_8e_lp", item(LOGIC_DIE, 1), item(GOLD_TRACE, 1))));
        out.add(hba("hba_sas3_16e_fh", sort++, "SAS-3 HBA 16e External (FH)", "SAS-3-HBA 16e Extern (FH)",
                FH, 8, 0, 16, 0, 80, 27, 33, 3, 0x2072BC, 0x8AC8FA, FF_FH, seed++,
                chain("hba_sas3_16e_fh", "hba_sas3_16i_lp", item(HEATSPREADER, 1), item(COPPER_INGOT, 1))));
        out.add(hba("hba_sas3_24i_fh", sort++, "SAS-3 HBA 24i (FH)", "SAS-3-HBA 24i (FH)",
                FH, 16, 0, 24, 0, 112, 34, 42, 3, 0x1D6CB4, 0x85C2F5, FF_FH, seed++,
                chain("hba_sas3_24i_fh", "hba_sas3_16e_fh", item(OPTIC_BUS, 1), item(GOLD_TRACE, 1))));

        // SAS-3 RAID Cache Controllers (3)
        out.add(hba("raid_sas3_8i_2g_lp", sort++, "SAS-3 RAID 8i 2GB Cache (LP)", "SAS-3-RAID 8i 2GB-Cache (LP)",
                LP, 8, 0, 8, 0, 62, 22, 28, 3, 0xC64E38, 0xF5A88C, FF_LP, seed++,
                chain("raid_sas3_8i_2g_lp", "hba_sas3_24i_fh", item(MEMORY_DIE, 1), item(COMPUTE_DIE, 1))));
        out.add(hba("raid_sas3_16i_4g_fh", sort++, "SAS-3 RAID 16i 4GB Cache (FH)", "SAS-3-RAID 16i 4GB-Cache (FH)",
                FH, 8, 0, 16, 0, 98, 32, 42, 3, 0xCC5236, 0xF7B090, FF_FH, seed++,
                chain("raid_sas3_16i_4g_fh", "raid_sas3_8i_2g_lp", item(MEMORY_DIE, 1), item(HEATSPREADER, 1))));
        out.add(hba("raid_sas3_24i_8g_fh", sort++, "SAS-3 RAID 24i 8GB Cache (FH)", "SAS-3-RAID 24i 8GB-Cache (FH)",
                FH, 16, 0, 24, 0, 145, 42, 56, 4, 0xD45832, 0xFAB894, FF_FH, seed++,
                chain("raid_sas3_24i_8g_fh", "raid_sas3_16i_4g_fh", item(MEMORY_DIE, 2), item(GOLD_TRACE, 1))));

        // SAS-4 HBAs (4)
        out.add(hba("hba_sas4_8i_lp", sort++, "SAS-4 24G HBA 8i (LP)", "SAS-4-24G-HBA 8i (LP)",
                LP, 8, 0, 8, 0, 72, 24, 30, 4, 0x20A5D0, 0x99EAFF, FF_LP, seed++,
                chain("hba_sas4_8i_lp", "raid_sas3_24i_8g_fh", item(PIEZO, 1), item(OPTIC_BUS, 1))));
        out.add(hba("hba_sas4_16i_lp", sort++, "SAS-4 24G HBA 16i (LP)", "SAS-4-24G-HBA 16i (LP)",
                LP, 16, 0, 16, 0, 118, 34, 44, 4, 0x1DA0C9, 0x94E6FA, FF_LP, seed++,
                chain("hba_sas4_16i_lp", "hba_sas4_8i_lp", item(LOGIC_DIE, 1), item(GOLD_TRACE, 1))));
        out.add(hba("hba_sas4_24i_fh", sort++, "SAS-4 24G HBA 24i (FH)", "SAS-4-24G-HBA 24i (FH)",
                FH, 16, 0, 24, 0, 162, 44, 58, 4, 0x199AC2, 0x8CE2F5, FF_FH, seed++,
                chain("hba_sas4_24i_fh", "hba_sas4_16i_lp", item(HEATSPREADER, 1), item(INTERPOSER, 1))));
        out.add(hba("hba_sas4_32i_fh", sort++, "SAS-4 24G HBA 32i (FH)", "SAS-4-24G-HBA 32i (FH)",
                FH, 16, 0, 32, 0, 210, 54, 72, 5, 0x1694BA, 0x85DCF0, FF_FH, seed++,
                chain("hba_sas4_32i_fh", "hba_sas4_24i_fh", item(OPTIC_BUS, 2), item(LOGIC_DIE, 1))));

        // Tri-Mode (SAS/SATA/NVMe) HBAs (4)
        out.add(hba("hba_trimode_8i_lp", sort++, "Tri-Mode HBA 8i (LP)", "Tri-Mode-HBA 8i (LP)",
                LP, 8, 0, 8, 4, 86, 28, 36, 4, 0x2EA06E, 0xD8A236, FF_LP, seed++,
                chain("hba_trimode_8i_lp", "hba_sas4_32i_fh", item(OPTIC_DIE, 1), item(CERAMIC, 1))));
        out.add(hba("hba_trimode_16i_fh", sort++, "Tri-Mode HBA 16i (FH)", "Tri-Mode-HBA 16i (FH)",
                FH, 16, 0, 16, 8, 152, 42, 54, 4, 0x2AA872, 0xDFAC3E, FF_FH, seed++,
                chain("hba_trimode_16i_fh", "hba_trimode_8i_lp", item(OPTIC_BUS, 1), item(GOLD_TRACE, 1))));
        out.add(hba("hba_trimode_24i_fh", sort++, "Tri-Mode HBA 24i (FH)", "Tri-Mode-HBA 24i (FH)",
                FH, 16, 0, 24, 12, 205, 52, 68, 5, 0x26B076, 0xE6B646, FF_FH, seed++,
                chain("hba_trimode_24i_fh", "hba_trimode_16i_fh", item(INTERPOSER, 1), item(HEATSPREADER, 1))));
        out.add(hba("hba_trimode_32i_fh", sort++, "Tri-Mode HBA 32i (FH)", "Tri-Mode-HBA 32i (FH)",
                FH, 16, 0, 32, 16, 260, 62, 82, 5, 0x22B87A, 0xEDC04E, FF_FH, seed++,
                chain("hba_trimode_32i_fh", "hba_trimode_24i_fh", item(OPTIC_BUS, 2), item(COMPUTE_DIE, 1))));

        // Tri-Mode RAID Cache Controllers (4)
        out.add(hba("raid_trimode_8i_4g_lp", sort++, "Tri-Mode RAID 8i 4GB Cache (LP)", "Tri-Mode-RAID 8i 4GB-Cache (LP)",
                LP, 8, 0, 8, 4, 118, 36, 48, 4, 0xD06A2E, 0xF5C45A, FF_LP, seed++,
                chain("raid_trimode_8i_4g_lp", "hba_trimode_32i_fh", item(MEMORY_DIE, 1), item(LOGIC_DIE, 1))));
        out.add(hba("raid_trimode_16i_8g_fh", sort++, "Tri-Mode RAID 16i 8GB Cache (FH)", "Tri-Mode-RAID 16i 8GB-Cache (FH)",
                FH, 16, 0, 16, 8, 185, 50, 68, 5, 0xD8742E, 0xF7CC64, FF_FH, seed++,
                chain("raid_trimode_16i_8g_fh", "raid_trimode_8i_4g_lp", item(MEMORY_DIE, 2), item(HEATSPREADER, 1))));
        out.add(hba("raid_trimode_24i_8g_fh", sort++, "Tri-Mode RAID 24i 8GB Cache (FH)", "Tri-Mode-RAID 24i 8GB-Cache (FH)",
                FH, 16, 0, 24, 12, 240, 60, 82, 5, 0xE07E2E, 0xFAD46E, FF_FH, seed++,
                chain("raid_trimode_24i_8g_fh", "raid_trimode_16i_8g_fh", item(INTERPOSER, 1), item(GOLD_TRACE, 1))));
        out.add(hba("raid_trimode_32i_16g_fh", sort++, "Tri-Mode RAID 32i 16GB Cache (FH)", "Tri-Mode-RAID 32i 16GB-Cache (FH)",
                FH, 16, 0, 32, 16, 310, 72, 102, 6, 0xE88A30, 0xFCDE78, FF_FH, seed++,
                chain("raid_trimode_32i_16g_fh", "raid_trimode_24i_8g_fh", item(MEMORY_DIE, 2), item(INTERPOSER, 1), item(COMPUTE_DIE, 1))));

        // Dedicated NVMe U.2 HBAs (3)
        out.add(hba("hba_nvme_u2_4i_lp", sort++, "NVMe U.2 HBA 4i (LP)", "NVMe-U.2-HBA 4i (LP)",
                LP, 8, 0, 0, 4, 78, 22, 30, 4, 0x7A4EC9, 0xC9A8FF, FF_LP, seed++,
                chain("hba_nvme_u2_4i_lp", "raid_trimode_32i_16g_fh", item(OPTIC_BUS, 1), item(CERAMIC, 1))));
        out.add(hba("hba_nvme_u2_8i_fh", sort++, "NVMe U.2 HBA 8i (FH)", "NVMe-U.2-HBA 8i (FH)",
                FH, 16, 0, 0, 8, 138, 36, 48, 5, 0x8454D4, 0xD2B4FF, FF_FH, seed++,
                chain("hba_nvme_u2_8i_fh", "hba_nvme_u2_4i_lp", item(OPTIC_DIE, 1), item(HEATSPREADER, 1))));
        out.add(hba("hba_nvme_u2_16i_fh", sort++, "NVMe U.2 HBA 16i (FH)", "NVMe-U.2-HBA 16i (FH)",
                FH, 16, 0, 0, 16, 228, 52, 72, 6, 0x8E5ADF, 0xDCBEFF, FF_FH, seed++,
                chain("hba_nvme_u2_16i_fh", "hba_nvme_u2_8i_fh", item(INTERPOSER, 2), item(OPTIC_BUS, 1))));
    }

    // =========================================================================
    // 3. SAS Expanders — 0 CPU PCIe Lanes, Requires Storage Controller
    //    (15 SKUs, sort 700..714, seed 6200..6214)
    // =========================================================================
    private static void addSasExpanders(List<CatalogSkuSpec> out) {
        int sort = 700;
        int seed = 6200;

        // SAS-3 Expanders (12)
        out.add(expander("sas_expander_12p_lp", sort++, "SAS-3 Expander 12-Port (LP)", "SAS-3-Expander 12-Port (LP)",
                LP, 12, 12, 18, 8, 12, 2, 0x3371B8, 0xD99B30, FF_LP, seed++,
                CatalogRecipeSpec.of("sas_expander_12p_lp", 1,
                        item(CARD_HBA_SAS_16, 1), item(GOLD_TRACE, 1), item(IRON_BARS, 1))));
        out.add(expander("sas_expander_16p_lp", sort++, "SAS-3 Expander 16-Port (LP)", "SAS-3-Expander 16-Port (LP)",
                LP, 16, 16, 24, 10, 15, 2, 0x3676BE, 0xDCA036, FF_LP, seed++,
                chain("sas_expander_16p_lp", "sas_expander_12p_lp", item(COPPER_TRACE, 1), item(IRON_BARS, 1))));
        out.add(expander("sas_expander_24p_lp", sort++, "SAS-3 Expander 24-Port (LP)", "SAS-3-Expander 24-Port (LP)",
                LP, 24, 24, 34, 14, 20, 3, 0x3A7BC4, 0xE0A53C, FF_LP, seed++,
                chain("sas_expander_24p_lp", "sas_expander_16p_lp", item(LOGIC_DIE, 1), item(COPPER_INGOT, 1))));
        out.add(expander("sas_expander_24p_fh", sort++, "SAS-3 Expander 24-Port (FH)", "SAS-3-Expander 24-Port (FH)",
                FH, 24, 24, 36, 14, 21, 3, 0x3E80CA, 0xE2AA42, FF_FH, seed++,
                chain("sas_expander_24p_fh", "sas_expander_24p_lp", item(HEATSPREADER, 1), item(IRON_INGOT, 1))));
        out.add(expander("sas_expander_28p_lp", sort++, "SAS-3 Expander 28-Port (LP)", "SAS-3-Expander 28-Port (LP)",
                LP, 28, 28, 42, 16, 24, 3, 0x4285D0, 0xE5AF48, FF_LP, seed++,
                chain("sas_expander_28p_lp", "sas_expander_24p_fh", item(GOLD_TRACE, 1), item(CERAMIC, 1))));
        out.add(expander("sas_expander_32p_fh", sort++, "SAS-3 Expander 32-Port (FH)", "SAS-3-Expander 32-Port (FH)",
                FH, 32, 32, 48, 18, 27, 3, 0x468AD6, 0xE8B44E, FF_FH, seed++,
                chain("sas_expander_32p_fh", "sas_expander_28p_lp", item(COPPER_TRACE, 2), item(IRON_BARS, 1))));
        out.add(expander("sas_expander_36p_fh", sort++, "SAS-3 Expander 36-Port (FH)", "SAS-3-Expander 36-Port (FH)",
                FH, 36, 36, 54, 20, 30, 3, 0x4A8FDC, 0xEBB954, FF_FH, seed++,
                chain("sas_expander_36p_fh", "sas_expander_32p_fh", item(LOGIC_DIE, 1), item(GOLD_TRACE, 1))));
        out.add(expander("sas_expander_40p_fh", sort++, "SAS-3 Expander 40-Port (FH)", "SAS-3-Expander 40-Port (FH)",
                FH, 40, 40, 62, 22, 34, 4, 0x4E94E2, 0xEEBE5A, FF_FH, seed++,
                chain("sas_expander_40p_fh", "sas_expander_36p_fh", item(OPTIC_BUS, 1), item(HEATSPREADER, 1))));
        out.add(expander("sas_expander_48p_lp", sort++, "SAS-3 Expander 48-Port (LP)", "SAS-3-Expander 48-Port (LP)",
                LP, 48, 48, 72, 26, 40, 4, 0x5299E8, 0xF0C360, FF_LP, seed++,
                chain("sas_expander_48p_lp", "sas_expander_40p_fh", item(CERAMIC, 1), item(GOLD_TRACE, 1))));
        out.add(expander("sas_expander_48p_fh", sort++, "SAS-3 Expander 48-Port (FH)", "SAS-3-Expander 48-Port (FH)",
                FH, 48, 48, 74, 26, 41, 4, 0x569EEE, 0xF2C866, FF_FH, seed++,
                chain("sas_expander_48p_fh", "sas_expander_48p_lp", item(HEATSPREADER, 1), item(IRON_BARS, 1))));
        out.add(expander("sas_expander_60p_fh", sort++, "SAS-3 Expander 60-Port (FH)", "SAS-3-Expander 60-Port (FH)",
                FH, 60, 60, 92, 32, 50, 4, 0x5AA3F4, 0xF5CD6C, FF_FH, seed++,
                chain("sas_expander_60p_fh", "sas_expander_48p_fh", item(LOGIC_DIE, 1), item(OPTIC_BUS, 1))));
        out.add(expander("sas_expander_64p_fh", sort++, "SAS-3 Expander 64-Port (FH)", "SAS-3-Expander 64-Port (FH)",
                FH, 64, 64, 102, 36, 56, 5, 0x5EA8FA, 0xF8D272, FF_FH, seed++,
                chain("sas_expander_64p_fh", "sas_expander_60p_fh", item(INTERPOSER, 1), item(GOLD_TRACE, 1))));

        // SAS-4 24G Expanders (3)
        out.add(expander("sas_expander_sas4_24p_lp", sort++, "SAS-4 24G Expander 24-Port (LP)", "SAS-4-24G-Expander 24-Port (LP)",
                LP, 24, 24, 58, 20, 32, 5, 0x1EA6B5, 0xF0B840, FF_LP, seed++,
                chain("sas_expander_sas4_24p_lp", "sas_expander_64p_fh", item(PIEZO, 1), item(OPTIC_DIE, 1))));
        out.add(expander("sas_expander_sas4_36p_fh", sort++, "SAS-4 24G Expander 36-Port (FH)", "SAS-4-24G-Expander 36-Port (FH)",
                FH, 36, 36, 84, 28, 44, 5, 0x18B0BF, 0xF5C24A, FF_FH, seed++,
                chain("sas_expander_sas4_36p_fh", "sas_expander_sas4_24p_lp", item(OPTIC_BUS, 1), item(HEATSPREADER, 1))));
        out.add(expander("sas_expander_sas4_48p_fh", sort++, "SAS-4 24G Expander 48-Port (FH)", "SAS-4-24G-Expander 48-Port (FH)",
                FH, 48, 48, 114, 36, 58, 6, 0x12BAC9, 0xFACC54, FF_FH, seed++,
                chain("sas_expander_sas4_48p_fh", "sas_expander_sas4_36p_fh", item(INTERPOSER, 1), item(OPTIC_BUS, 1), item(GOLD_TRACE, 1))));
    }

    private static CatalogSkuSpec nic(
            String id,
            int sortOrder,
            String enName,
            String deName,
            String slotType,
            int lanesRequired,
            int nicPorts,
            int nicPortMbps,
            int addBandwidthPerTick,
            int fePerTick,
            int idleHeatHu,
            int loadHeatHu,
            int tier,
            int primaryRgb,
            int secondaryRgb,
            int formFactorCode,
            int variantSeed,
            CatalogRecipeSpec recipe
    ) {
        return CatalogSkuSpec.nic(
                id, sortOrder, enName, deName, slotType, lanesRequired,
                nicPorts, nicPortMbps, addBandwidthPerTick,
                fePerTick, idleHeatHu, loadHeatHu,
                new CatalogIconStyle(IconArchetype.NIC_CARD, tier, primaryRgb, secondaryRgb, formFactorCode, nicPorts, variantSeed),
                recipe
        );
    }

    private static CatalogSkuSpec hba(
            String id,
            int sortOrder,
            String enName,
            String deName,
            String slotType,
            int lanesRequired,
            int addSataPorts,
            int addSasPorts,
            int addNvmeLanes,
            int fePerTick,
            int idleHeatHu,
            int loadHeatHu,
            int tier,
            int primaryRgb,
            int secondaryRgb,
            int formFactorCode,
            int variantSeed,
            CatalogRecipeSpec recipe
    ) {
        int portCount = Math.max(addSataPorts, Math.max(addSasPorts, addNvmeLanes));
        return CatalogSkuSpec.hba(
                id, sortOrder, enName, deName, slotType, lanesRequired,
                addSataPorts, addSasPorts, addNvmeLanes,
                fePerTick, idleHeatHu, loadHeatHu,
                new CatalogIconStyle(IconArchetype.HBA_RAID_CARD, tier, primaryRgb, secondaryRgb, formFactorCode, portCount, variantSeed),
                recipe
        );
    }

    private static CatalogSkuSpec expander(
            String id,
            int sortOrder,
            String enName,
            String deName,
            String slotType,
            int addDriveBays,
            int addSasPorts,
            int fePerTick,
            int idleHeatHu,
            int loadHeatHu,
            int tier,
            int primaryRgb,
            int secondaryRgb,
            int formFactorCode,
            int variantSeed,
            CatalogRecipeSpec recipe
    ) {
        return CatalogSkuSpec.sasExpander(
                id, sortOrder, enName, deName, slotType,
                addDriveBays, addSasPorts,
                fePerTick, idleHeatHu, loadHeatHu,
                new CatalogIconStyle(IconArchetype.SAS_EXPANDER_CARD, tier, primaryRgb, secondaryRgb, formFactorCode, addSasPorts, variantSeed),
                recipe
        );
    }

    private static CatalogRecipeSpec chain(String id, String prevId, IngredientEntry... extras) {
        IngredientEntry[] entries = new IngredientEntry[extras.length + 1];
        entries[0] = item(MOD + prevId, 1);
        System.arraycopy(extras, 0, entries, 1, extras.length);
        return CatalogRecipeSpec.of(id, 1, entries);
    }

    private static IngredientEntry item(String id, int count) {
        return IngredientEntry.item(id, count);
    }
}
