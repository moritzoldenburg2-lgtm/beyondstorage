package de.mts.beyondstorage.neoforge.catalog;

import de.mts.beyondstorage.neoforge.catalog.CatalogIconStyle.IconArchetype;
import de.mts.beyondstorage.neoforge.catalog.CatalogRecipeSpec.IngredientEntry;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * FML-free catalog shard defining 78 infrastructure and mainboard SKUs:
 * <ul>
 *     <li>10 horizontal PCIe riser cages matching {@code RiserCageSpec} canonical IDs 1:1</li>
 *     <li>4 enterprise chassis (1U dense, 2U DL380, 2U R760, 4U AI compute)</li>
 *     <li>4 blade nodes (G4 and G6 Exon/MBC)</li>
 *     <li>60 mainboards sorted 1U Single -> 1U Dual-Socket -> 2U -> 4U</li>
 * </ul>
 * Every recipe fits in a 3x3 grid ({@code totalSlots() <= 9}) and belongs to a strictly
 * disjoint monotonic crafting chain so zero multiset collisions occur.
 * Icon {@code variantSeed} values occupy the disjoint range {@code 3000..3415}.
 */
public final class MainboardAndRiserShard {
    private static final String NS = "beyondstorage:";
    private static final String MC = "minecraft:";

    private static final HardwareDefinition.Synergy SXM_SYNERGY =
            new HardwareDefinition.Synergy(2, 1.35, 1.25, 1.25);

    private static final int EXON_PRIMARY = 0x1E6BB8;
    private static final int EXON_SECONDARY = 0x5CC8FF;
    private static final int MBC_PRIMARY = 0xC83A2B;
    private static final int MBC_SECONDARY = 0xFF8A5B;
    private static final int RISER_PRIMARY = 0x4A5568;
    private static final int RISER_SECONDARY = 0xD69E2E;
    private static final int CHASSIS_PRIMARY = 0x2D3748;
    private static final int CHASSIS_SECONDARY = 0x38B2AC;
    private static final int SXM_SECONDARY = 0x48BB78;
    private static final int STORAGE_SECONDARY = 0xECC94B;

    private MainboardAndRiserShard() {
    }

    /**
     * Builds the immutable list of all 78 mainboard, riser cage, chassis, and blade SKUs.
     */
    public static List<CatalogSkuSpec> build() {
        List<CatalogSkuSpec> skus = new ArrayList<>(78);
        addRisers(skus);
        addChassis(skus);
        addBlades(skus);
        addBoards1uSingle(skus);
        addBoards1uDual(skus);
        addBoards2u(skus);
        addBoards4u(skus);
        return List.copyOf(skus);
    }

    // -------------------------------------------------------------------------
    // 1. 10 Horizontal PCIe Riser Cages (tab = INFRASTRUCTURE, sort 600..609, seeds 3000..3009)
    // -------------------------------------------------------------------------
    private static void addRisers(List<CatalogSkuSpec> out) {
        out.add(riser("riser_1u_butterfly_2lp", 600, 3000, 1, 1, 2, 5, 4,
                "1U Butterfly Riser Cage (2x LP)", "1U-Butterfly-Riser-K\u00e4fig (2x LP)",
                recipe("riser_1u_butterfly_2lp",
                        mc("iron_ingot", 2), bs("copper_trace", 2), bs("ceramic_substrate", 1))));
        out.add(riser("riser_1u_butterfly_3lp", 601, 3001, 2, 1, 3, 8, 6,
                "1U Butterfly Riser Cage (3x LP)", "1U-Butterfly-Riser-K\u00e4fig (3x LP)",
                recipe("riser_1u_butterfly_3lp",
                        bs("riser_1u_butterfly_2lp", 1), mc("iron_ingot", 1), bs("copper_trace", 1))));
        out.add(riser("riser_2u_dual_gpu", 602, 3002, 3, 2, 4, 14, 10,
                "2U Dual-GPU Riser Cage (2x FH-DW + 2x LP)", "2U-Dual-GPU-Riser-K\u00e4fig (2x FH-DW + 2x LP)",
                recipe("riser_2u_dual_gpu",
                        bs("riser_1u_butterfly_3lp", 1), mc("iron_ingot", 2), bs("gold_trace", 1))));
        out.add(riser("riser_2u_quad_io", 603, 3003, 3, 2, 6, 16, 12,
                "2U Quad-I/O Riser Cage (4x FH + 2x LP)", "2U-Quad-I/O-Riser-K\u00e4fig (4x FH + 2x LP)",
                recipe("riser_2u_quad_io",
                        bs("riser_2u_dual_gpu", 1), bs("copper_trace", 2), bs("gold_trace", 1))));
        out.add(riser("riser_2u_balanced", 604, 3004, 3, 2, 5, 15, 11,
                "2U Balanced Riser Cage (1x FH-DW + 3x FH + 1x LP)", "2U-Balanced-Riser-K\u00e4fig (1x FH-DW + 3x FH + 1x LP)",
                recipe("riser_2u_balanced",
                        bs("riser_2u_quad_io", 1), bs("copper_trace", 1), mc("redstone", 2))));
        out.add(riser("riser_2u_storage_nvme", 605, 3005, 4, 2, 5, 18, 13,
                "2U NVMe Storage Riser Cage (4x FH x16 + 1x LP)", "2U-NVMe-Storage-Riser-K\u00e4fig (4x FH x16 + 1x LP)",
                recipe("riser_2u_storage_nvme",
                        bs("riser_2u_balanced", 1), bs("optic_bus", 1), bs("gold_trace", 1))));
        out.add(riser("riser_2u_octa_lp", 606, 3006, 3, 2, 6, 14, 10,
                "2U High-Density LP Riser Cage (6x LP)", "2U-High-Density-LP-Riser-K\u00e4fig (6x LP)",
                recipe("riser_2u_octa_lp",
                        bs("riser_2u_storage_nvme", 1), mc("iron_bars", 2), bs("copper_trace", 1))));
        out.add(riser("riser_4u_quad_gpu", 607, 3007, 4, 4, 6, 24, 18,
                "4U Quad-GPU Riser Cage (4x FH-DW + 2x FH)", "4U-Quad-GPU-Riser-K\u00e4fig (4x FH-DW + 2x FH)",
                recipe("riser_4u_quad_gpu",
                        bs("riser_2u_octa_lp", 1), mc("iron_ingot", 2), bs("optic_bus", 1), bs("gold_trace", 1))));
        out.add(riser("riser_4u_octa_gpu", 608, 3008, 5, 4, 8, 36, 26,
                "4U Octa-GPU Riser Cage (8x FH-DW)", "4U-Octa-GPU-Riser-K\u00e4fig (8x FH-DW)",
                recipe("riser_4u_octa_gpu",
                        bs("riser_4u_quad_gpu", 1), bs("optic_bus", 2), bs("interposer_3d", 1))));
        out.add(riser("riser_4u_max_io", 609, 3009, 5, 4, 7, 28, 20,
                "4U Max-I/O Riser Cage (7x FH x16)", "4U-Max-I/O-Riser-K\u00e4fig (7x FH x16)",
                recipe("riser_4u_max_io",
                        bs("riser_4u_octa_gpu", 1), bs("gold_trace", 2), bs("optic_bus", 1), bs("ceramic_substrate", 1))));
    }

    // -------------------------------------------------------------------------
    // 2. 4 New Chassis (tab = INFRASTRUCTURE, sort 620..623, seeds 3020..3023)
    // -------------------------------------------------------------------------
    private static void addChassis(List<CatalogSkuSpec> out) {
        out.add(CatalogSkuSpec.chassis(
                "chassis_1u_dense", 620,
                "1U Dense Server Chassis (4-Bay)", "1U-Dense-Servergeh\u00e4use (4-Bay)",
                1, 32, 4, 0, 3, "pcie_lp",
                Optional.empty(), List.of(), false, 2, 18, 18,
                new CatalogIconStyle(IconArchetype.CHASSIS_2D, 2, CHASSIS_PRIMARY, CHASSIS_SECONDARY, 1, 4, 3020),
                recipe("chassis_1u_dense",
                        bs("chassis_1u", 1), mc("iron_bars", 2), bs("copper_trace", 1))
        ));
        out.add(CatalogSkuSpec.chassis(
                "chassis_2u_dl380", 621,
                "2U DL380 Enterprise Chassis (24-Bay)", "2U-DL380-Enterprise-Geh\u00e4use (24-Bay)",
                2, 24, 3, 0, 6, "pcie_fh",
                Optional.empty(), List.of(), false, 3, 32, 26,
                new CatalogIconStyle(IconArchetype.CHASSIS_2D, 3, CHASSIS_PRIMARY, EXON_SECONDARY, 2, 6, 3021),
                recipe("chassis_2u_dl380",
                        bs("chassis_1u_dense", 1), bs("chassis_2u", 1), mc("iron_ingot", 2), bs("gold_trace", 1))
        ));
        out.add(CatalogSkuSpec.chassis(
                "chassis_2u_r760", 622,
                "2U R760 Power Chassis (24-Bay)", "2U-R760-Power-Geh\u00e4use (24-Bay)",
                2, 24, 3, 0, 6, "pcie_fh",
                Optional.empty(), List.of(), false, 4, 36, 28,
                new CatalogIconStyle(IconArchetype.CHASSIS_2D, 4, CHASSIS_PRIMARY, MBC_SECONDARY, 2, 6, 3022),
                recipe("chassis_2u_r760",
                        bs("chassis_2u_dl380", 1), bs("ceramic_substrate", 1), bs("optic_bus", 1), mc("iron_bars", 1))
        ));
        out.add(CatalogSkuSpec.chassis(
                "chassis_4u_ai_compute", 623,
                "4U AI Compute Chassis (8x GPU / SXM)", "4U-AI-Compute-Geh\u00e4use (8x GPU / SXM)",
                4, 60, 4, 0, 8, "pcie_fh",
                Optional.of("sxm"),
                List.of("beyondstorage:front_blank", "beyondstorage:front_fan"),
                false, 8, 95, 65,
                new CatalogIconStyle(IconArchetype.CHASSIS_2D, 5, CHASSIS_PRIMARY, SXM_SECONDARY, 4, 8, 3023),
                recipe("chassis_4u_ai_compute",
                        bs("chassis_2u_r760", 1), bs("chassis_4u_sxm", 1), bs("interposer_3d", 1), bs("graphite_heatspreader", 2))
        ));
    }

    // -------------------------------------------------------------------------
    // 3. 4 New Blade Nodes (tab = INFRASTRUCTURE, sort 630..633, seeds 3030..3033)
    // -------------------------------------------------------------------------
    private static void addBlades(List<CatalogSkuSpec> out) {
        out.add(CatalogSkuSpec.blade(
                "blade_node_e4", 630,
                "G4 Exon Blade Compute Node", "G4-Exon-Blade-Rechenknoten",
                "exon_g4", 2, "ddr4", 8, 32, 18, 12, 12,
                new CatalogIconStyle(IconArchetype.BLADE_NODE, 4, EXON_PRIMARY, EXON_SECONDARY, 4, 8, 3030),
                recipe("blade_node_e4",
                        bs("board_e4_ent", 1), bs("ceramic_substrate", 1), mc("iron_ingot", 2))
        ));
        out.add(CatalogSkuSpec.blade(
                "blade_node_m4", 631,
                "G4 MBC Blade Compute Node", "G4-MBC-Blade-Rechenknoten",
                "mbc_g4", 2, "ddr4", 8, 32, 18, 12, 12,
                new CatalogIconStyle(IconArchetype.BLADE_NODE, 4, MBC_PRIMARY, MBC_SECONDARY, 4, 8, 3031),
                recipe("blade_node_m4",
                        bs("blade_node_e4", 1), bs("gold_trace", 1), mc("copper_ingot", 1))
        ));
        out.add(CatalogSkuSpec.blade(
                "blade_node_e6", 632,
                "G6 Exon Blade Compute Node", "G6-Exon-Blade-Rechenknoten",
                "exon_g6", 2, "ddr5", 16, 32, 26, 18, 18,
                new CatalogIconStyle(IconArchetype.BLADE_NODE, 6, EXON_PRIMARY, EXON_SECONDARY, 6, 16, 3032),
                recipe("blade_node_e6",
                        bs("blade_node_m4", 1), bs("processor_t6", 1), bs("optic_bus", 1))
        ));
        out.add(CatalogSkuSpec.blade(
                "blade_node_m6", 633,
                "G6 MBC Blade Compute Node", "G6-MBC-Blade-Rechenknoten",
                "mbc_g6", 2, "ddr5", 16, 32, 26, 18, 18,
                new CatalogIconStyle(IconArchetype.BLADE_NODE, 6, MBC_PRIMARY, MBC_SECONDARY, 6, 16, 3033),
                recipe("blade_node_m6",
                        bs("blade_node_e6", 1), bs("interposer_3d", 1), bs("gold_trace", 1))
        ));
    }

    // -------------------------------------------------------------------------
    // 4a. 12 Mainboards: 1U Single-Socket (sort 100..111, seeds 3100..3111)
    //     Chain A anchored on board_e1_entry(1) + minecraft:iron_nugget(1)
    // -------------------------------------------------------------------------
    private static void addBoards1uSingle(List<CatalogSkuSpec> out) {
        out.add(board1uS("board_1u_e1_single", 100, 3100, 1, true, "exon_g1", "ddr1", 4, 4, 2, 16, 1, 22, 16,
                "1U Single Exon G1 Mainboard", "1U-Single-Exon-G1-Mainboard",
                recipe("board_1u_e1_single", bs("board_e1_entry", 1), mc("iron_nugget", 1))));
        out.add(board1uS("board_1u_m1_single", 101, 3101, 1, false, "mbc_g1", "ddr1", 4, 4, 2, 20, 1, 24, 17,
                "1U Single MBC G1 Mainboard", "1U-Single-MBC-G1-Mainboard",
                chainStep("board_1u_m1_single", "board_1u_e1_single", bs("copper_trace", 1))));
        out.add(board1uS("board_1u_e2_single", 102, 3102, 2, true, "exon_g2", "ddr2", 6, 6, 2, 24, 1, 32, 21,
                "1U Single Exon G2 Mainboard", "1U-Single-Exon-G2-Mainboard",
                chainStep("board_1u_e2_single", "board_1u_m1_single", bs("processor_t2", 1))));
        out.add(board1uS("board_1u_m2_single", 103, 3103, 2, false, "mbc_g2", "ddr2", 6, 6, 2, 32, 1, 34, 22,
                "1U Single MBC G2 Mainboard", "1U-Single-MBC-G2-Mainboard",
                chainStep("board_1u_m2_single", "board_1u_e2_single", bs("ceramic_substrate", 1))));
        out.add(board1uS("board_1u_e3_single", 104, 3104, 3, true, "exon_g3", "ddr3", 8, 8, 2, 40, 1, 45, 28,
                "1U Single Exon G3 Mainboard", "1U-Single-Exon-G3-Mainboard",
                chainStep("board_1u_e3_single", "board_1u_m2_single", bs("processor_t3", 1))));
        out.add(board1uS("board_1u_m3_single", 105, 3105, 3, false, "mbc_g3", "ddr3", 8, 8, 2, 48, 1, 48, 30,
                "1U Single MBC G3 Mainboard", "1U-Single-MBC-G3-Mainboard",
                chainStep("board_1u_m3_single", "board_1u_e3_single", bs("gold_trace", 1))));
        out.add(board1uS("board_1u_e4_single", 106, 3106, 4, true, "exon_g4", "ddr4", 12, 8, 3, 64, 2, 65, 38,
                "1U Single Exon G4 Mainboard", "1U-Single-Exon-G4-Mainboard",
                chainStep("board_1u_e4_single", "board_1u_m3_single", bs("processor_t4", 1))));
        out.add(board1uS("board_1u_m4_single", 107, 3107, 4, false, "mbc_g4", "ddr4", 12, 8, 3, 80, 2, 70, 40,
                "1U Single MBC G4 Mainboard", "1U-Single-MBC-G4-Mainboard",
                chainStep("board_1u_m4_single", "board_1u_e4_single", bs("logic_die", 1))));
        out.add(board1uS("board_1u_e5_single", 108, 3108, 5, true, "exon_g5", "ddr5", 12, 10, 3, 96, 2, 90, 48,
                "1U Single Exon G5 Mainboard", "1U-Single-Exon-G5-Mainboard",
                chainStep("board_1u_e5_single", "board_1u_m4_single", bs("processor_t5", 1))));
        out.add(board1uS("board_1u_m5_single", 109, 3109, 5, false, "mbc_g5", "ddr5", 12, 10, 3, 128, 2, 98, 52,
                "1U Single MBC G5 Mainboard", "1U-Single-MBC-G5-Mainboard",
                chainStep("board_1u_m5_single", "board_1u_e5_single", bs("optic_bus", 1))));
        out.add(board1uS("board_1u_e6_single", 110, 3110, 6, true, "exon_g6", "ddr5", 16, 12, 3, 128, 2, 120, 62,
                "1U Single Exon G6 Mainboard", "1U-Single-Exon-G6-Mainboard",
                chainStep("board_1u_e6_single", "board_1u_m5_single", bs("processor_t6", 1))));
        out.add(board1uS("board_1u_m6_single", 111, 3111, 6, false, "mbc_g6", "ddr5", 16, 12, 3, 160, 2, 128, 66,
                "1U Single MBC G6 Mainboard", "1U-Single-MBC-G6-Mainboard",
                chainStep("board_1u_m6_single", "board_1u_e6_single", bs("interposer_3d", 1))));
    }

    // -------------------------------------------------------------------------
    // 4b. 16 Mainboards: 1U Dual-Socket (sort 200..215, seeds 3200..3215)
    //     Chain B anchored on board_m1_entry(1) + minecraft:iron_nugget(1)
    // -------------------------------------------------------------------------
    private static void addBoards1uDual(List<CatalogSkuSpec> out) {
        out.add(board1uD("board_1u_e1_dual", 200, 3200, 1, true, "exon_g1", "ddr1", 4, 4, 32, 2, 32, 22,
                "1U Dual Exon G1 Mainboard", "1U-Dual-Exon-G1-Mainboard",
                recipe("board_1u_e1_dual", bs("board_m1_entry", 1), mc("iron_nugget", 1))));
        out.add(board1uD("board_1u_m1_dual", 201, 3201, 1, false, "mbc_g1", "ddr1", 4, 4, 40, 2, 34, 24,
                "1U Dual MBC G1 Mainboard", "1U-Dual-MBC-G1-Mainboard",
                chainStep("board_1u_m1_dual", "board_1u_e1_dual", bs("copper_trace", 1))));
        out.add(board1uD("board_1u_e2_dual", 202, 3202, 2, true, "exon_g2", "ddr2", 8, 6, 48, 2, 48, 30,
                "1U Dual Exon G2 Mainboard", "1U-Dual-Exon-G2-Mainboard",
                chainStep("board_1u_e2_dual", "board_1u_m1_dual", bs("processor_t2", 1))));
        out.add(board1uD("board_1u_m2_dual", 203, 3203, 2, false, "mbc_g2", "ddr2", 8, 6, 56, 2, 52, 32,
                "1U Dual MBC G2 Mainboard", "1U-Dual-MBC-G2-Mainboard",
                chainStep("board_1u_m2_dual", "board_1u_e2_dual", bs("ceramic_substrate", 1))));
        out.add(board1uD("board_1u_e3_dual", 204, 3204, 3, true, "exon_g3", "ddr3", 12, 8, 80, 2, 68, 40,
                "1U Dual Exon G3 Mainboard", "1U-Dual-Exon-G3-Mainboard",
                chainStep("board_1u_e3_dual", "board_1u_m2_dual", bs("processor_t3", 1))));
        out.add(board1uD("board_1u_m3_dual", 205, 3205, 3, false, "mbc_g3", "ddr3", 12, 8, 96, 2, 74, 42,
                "1U Dual MBC G3 Mainboard", "1U-Dual-MBC-G3-Mainboard",
                chainStep("board_1u_m3_dual", "board_1u_e3_dual", bs("gold_trace", 1))));
        out.add(board1uD("board_1u_e4_dual", 206, 3206, 4, true, "exon_g4", "ddr4", 16, 10, 128, 2, 96, 52,
                "1U Dual Exon G4 Mainboard (16-DIMM)", "1U-Dual-Exon-G4-Mainboard (16-DIMM)",
                chainStep("board_1u_e4_dual", "board_1u_m3_dual", bs("processor_t4", 1))));
        out.add(board1uD("board_1u_m4_dual", 207, 3207, 4, false, "mbc_g4", "ddr4", 16, 10, 160, 2, 104, 56,
                "1U Dual MBC G4 Mainboard (16-DIMM)", "1U-Dual-MBC-G4-Mainboard (16-DIMM)",
                chainStep("board_1u_m4_dual", "board_1u_e4_dual", bs("logic_die", 1))));
        out.add(board1uD("board_1u_e5_dual", 208, 3208, 5, true, "exon_g5", "ddr5", 16, 12, 160, 3, 130, 68,
                "1U Dual Exon G5 Mainboard (16-DIMM)", "1U-Dual-Exon-G5-Mainboard (16-DIMM)",
                chainStep("board_1u_e5_dual", "board_1u_m4_dual", bs("processor_t5", 1))));
        out.add(board1uD("board_1u_m5_dual", 209, 3209, 5, false, "mbc_g5", "ddr5", 16, 12, 224, 3, 142, 72,
                "1U Dual MBC G5 Mainboard (16-DIMM)", "1U-Dual-MBC-G5-Mainboard (16-DIMM)",
                chainStep("board_1u_m5_dual", "board_1u_e5_dual", bs("optic_bus", 1))));
        out.add(board1uD("board_1u_e5_dual_24d", 210, 3210, 5, true, "exon_g5", "ddr5", 24, 12, 192, 3, 148, 76,
                "1U Dual Exon G5 Mainboard (24-DIMM)", "1U-Dual-Exon-G5-Mainboard (24-DIMM)",
                chainStep("board_1u_e5_dual_24d", "board_1u_m5_dual", bs("memory_die", 2))));
        out.add(board1uD("board_1u_m5_dual_24d", 211, 3211, 5, false, "mbc_g5", "ddr5", 24, 12, 256, 3, 158, 80,
                "1U Dual MBC G5 Mainboard (24-DIMM)", "1U-Dual-MBC-G5-Mainboard (24-DIMM)",
                chainStep("board_1u_m5_dual_24d", "board_1u_e5_dual_24d", bs("gold_trace", 2))));
        out.add(board1uD("board_1u_e6_dual", 212, 3212, 6, true, "exon_g6", "ddr5", 16, 12, 224, 3, 165, 84,
                "1U Dual Exon G6 Mainboard (16-DIMM)", "1U-Dual-Exon-G6-Mainboard (16-DIMM)",
                chainStep("board_1u_e6_dual", "board_1u_m5_dual_24d", bs("processor_t6", 1))));
        out.add(board1uD("board_1u_m6_dual", 213, 3213, 6, false, "mbc_g6", "ddr5", 16, 12, 256, 3, 175, 88,
                "1U Dual MBC G6 Mainboard (16-DIMM)", "1U-Dual-MBC-G6-Mainboard (16-DIMM)",
                chainStep("board_1u_m6_dual", "board_1u_e6_dual", bs("interposer_3d", 1))));
        out.add(board1uD("board_1u_e6_dual_24d", 214, 3214, 6, true, "exon_g6", "ddr5", 24, 12, 256, 3, 185, 92,
                "1U Dual Exon G6 Mainboard (24-DIMM)", "1U-Dual-Exon-G6-Mainboard (24-DIMM)",
                chainStep("board_1u_e6_dual_24d", "board_1u_m6_dual", bs("memory_die", 2))));
        out.add(board1uD("board_1u_m6_dual_24d", 215, 3215, 6, false, "mbc_g6", "ddr5", 24, 12, 256, 3, 195, 96,
                "1U Dual MBC G6 Mainboard (24-DIMM)", "1U-Dual-MBC-G6-Mainboard (24-DIMM)",
                chainStep("board_1u_m6_dual_24d", "board_1u_e6_dual_24d", bs("optic_bus", 2))));
    }

    // -------------------------------------------------------------------------
    // 4c. 16 Mainboards: 2U DL380 / R760 (sort 300..315, seeds 3300..3315)
    //     Chain C anchored on board_e3_dual(1) + minecraft:copper_ingot(1)
    // -------------------------------------------------------------------------
    private static void addBoards2u(List<CatalogSkuSpec> out) {
        out.add(board2u("board_2u_e3_dl380", 300, 3300, 3, true, "exon_g3", 2, "ddr3", 12, 12, 80, 3, 72, 42,
                "2U DL380 Exon G3 Mainboard", "2U-DL380-Exon-G3-Mainboard",
                recipe("board_2u_e3_dl380", bs("board_e3_dual", 1), mc("copper_ingot", 1))));
        out.add(board2u("board_2u_m3_dl385", 301, 3301, 3, false, "mbc_g3", 2, "ddr3", 12, 12, 96, 3, 78, 45,
                "2U DL385 MBC G3 Mainboard", "2U-DL385-MBC-G3-Mainboard",
                chainStep("board_2u_m3_dl385", "board_2u_e3_dl380", bs("copper_trace", 1))));
        out.add(board2u("board_2u_e4_r750", 302, 3302, 4, true, "exon_g4", 2, "ddr4", 16, 16, 128, 3, 105, 56,
                "2U R750 Exon G4 Mainboard", "2U-R750-Exon-G4-Mainboard",
                chainStep("board_2u_e4_r750", "board_2u_m3_dl385", bs("processor_t4", 1))));
        out.add(board2u("board_2u_m4_r7525", 303, 3303, 4, false, "mbc_g4", 2, "ddr4", 16, 16, 160, 3, 112, 60,
                "2U R7525 MBC G4 Mainboard", "2U-R7525-MBC-G4-Mainboard",
                chainStep("board_2u_m4_r7525", "board_2u_e4_r750", bs("gold_trace", 1))));
        out.add(board2u("board_2u_e4_io_max", 304, 3304, 4, true, "exon_g4", 1, "ddr4", 16, 20, 160, 4, 118, 62,
                "2U Exon G4 Max-I/O Mainboard", "2U-Exon-G4-Max-I/O-Mainboard",
                chainStep("board_2u_e4_io_max", "board_2u_m4_r7525", bs("switch_fabric_t4", 1))));
        out.add(board2u("board_2u_m4_io_max", 305, 3305, 4, false, "mbc_g4", 1, "ddr4", 16, 20, 192, 4, 124, 65,
                "2U MBC G4 Max-I/O Mainboard", "2U-MBC-G4-Max-I/O-Mainboard",
                chainStep("board_2u_m4_io_max", "board_2u_e4_io_max", bs("ceramic_substrate", 2))));
        out.add(board2u("board_2u_e5_dl380_g11", 306, 3306, 5, true, "exon_g5", 2, "ddr5", 24, 16, 192, 4, 145, 74,
                "2U DL380 Gen11 Exon G5 Mainboard", "2U-DL380-Gen11-Exon-G5-Mainboard",
                chainStep("board_2u_e5_dl380_g11", "board_2u_m4_io_max", bs("processor_t5", 1))));
        out.add(board2u("board_2u_m5_dl385_g11", 307, 3307, 5, false, "mbc_g5", 2, "ddr5", 24, 16, 256, 4, 155, 78,
                "2U DL385 Gen11 MBC G5 Mainboard", "2U-DL385-Gen11-MBC-G5-Mainboard",
                chainStep("board_2u_m5_dl385_g11", "board_2u_e5_dl380_g11", bs("optic_bus", 1))));
        out.add(board2u("board_2u_e5_r760", 308, 3308, 5, true, "exon_g5", 2, "ddr5", 24, 24, 192, 4, 158, 80,
                "2U R760 Exon G5 Mainboard", "2U-R760-Exon-G5-Mainboard",
                chainStep("board_2u_e5_r760", "board_2u_m5_dl385_g11", bs("gold_trace", 2))));
        out.add(board2u("board_2u_m5_r7625", 309, 3309, 5, false, "mbc_g5", 2, "ddr5", 24, 24, 256, 4, 166, 84,
                "2U R7625 MBC G5 Mainboard", "2U-R7625-MBC-G5-Mainboard",
                chainStep("board_2u_m5_r7625", "board_2u_e5_r760", bs("interposer_3d", 1))));
        out.add(board2u("board_2u_e5_nvme_24", 310, 3310, 5, true, "exon_g5", 2, "ddr5", 24, 24, 224, 3, 172, 86,
                "2U Exon G5 24-Bay NVMe Mainboard", "2U-Exon-G5-24-Bay-NVMe-Mainboard",
                chainStep("board_2u_e5_nvme_24", "board_2u_m5_r7625", bs("storage_cell_t5", 1))));
        out.add(board2u("board_2u_m5_nvme_24", 311, 3311, 5, false, "mbc_g5", 2, "ddr5", 24, 24, 256, 3, 180, 90,
                "2U MBC G5 24-Bay NVMe Mainboard", "2U-MBC-G5-24-Bay-NVMe-Mainboard",
                chainStep("board_2u_m5_nvme_24", "board_2u_e5_nvme_24", bs("optic_die", 1))));
        out.add(board2u("board_2u_e6_dl380_g12", 312, 3312, 6, true, "exon_g6", 2, "ddr5", 24, 24, 256, 4, 196, 98,
                "2U DL380 Gen12 Exon G6 Mainboard", "2U-DL380-Gen12-Exon-G6-Mainboard",
                chainStep("board_2u_e6_dl380_g12", "board_2u_m5_nvme_24", bs("processor_t6", 1))));
        out.add(board2u("board_2u_m6_dl385_g12", 313, 3313, 6, false, "mbc_g6", 2, "ddr5", 24, 24, 256, 4, 206, 102,
                "2U DL385 Gen12 MBC G6 Mainboard", "2U-DL385-Gen12-MBC-G6-Mainboard",
                chainStep("board_2u_m6_dl385_g12", "board_2u_e6_dl380_g12", bs("optic_bus", 2))));
        out.add(board2u("board_2u_e6_r770", 314, 3314, 6, true, "exon_g6", 2, "ddr5", 32, 24, 256, 4, 214, 106,
                "2U R770 Exon G6 Mainboard", "2U-R770-Exon-G6-Mainboard",
                chainStep("board_2u_e6_r770", "board_2u_m6_dl385_g12", bs("memory_die", 2))));
        out.add(board2u("board_2u_m6_r7725", 315, 3315, 6, false, "mbc_g6", 2, "ddr5", 32, 24, 256, 4, 224, 110,
                "2U R7725 MBC G6 Mainboard", "2U-R7725-MBC-G6-Mainboard",
                chainStep("board_2u_m6_r7725", "board_2u_e6_r770", bs("interposer_3d", 2))));
    }

    // -------------------------------------------------------------------------
    // 4d. 16 Mainboards: 4U Quad-Socket / AI-GPU / SXM5 / Storage (sort 400..415, seeds 3400..3415)
    //     Chain D anchored on board_e5_hyper(1) + minecraft:gold_ingot(1)
    // -------------------------------------------------------------------------
    private static void addBoards4u(List<CatalogSkuSpec> out) {
        // Quad-Socket (4)
        out.add(board4u("board_4u_e3_quad", 400, 3400, 3, EXON_PRIMARY, EXON_SECONDARY, "exon_g3", 4, "ddr3", 32, 16,
                "pcie_fh", 160, 4, Optional.empty(), null, 150, 82,
                "4U Quad-Socket Exon G3 Mainboard", "4U-Quad-Socket-Exon-G3-Mainboard",
                recipe("board_4u_e3_quad", bs("board_e5_hyper", 1), mc("gold_ingot", 1))));
        out.add(board4u("board_4u_e4_quad", 401, 3401, 4, EXON_PRIMARY, EXON_SECONDARY, "exon_g4", 4, "ddr4", 48, 16,
                "pcie_fh", 256, 4, Optional.empty(), null, 190, 100,
                "4U Quad-Socket Exon G4 Mainboard", "4U-Quad-Socket-Exon-G4-Mainboard",
                chainStep("board_4u_e4_quad", "board_4u_e3_quad", bs("processor_t4", 1))));
        out.add(board4u("board_4u_e5_quad", 402, 3402, 5, EXON_PRIMARY, EXON_SECONDARY, "exon_g5", 4, "ddr5", 48, 24,
                "pcie_fh", 384, 4, Optional.empty(), null, 240, 125,
                "4U Quad-Socket Exon G5 Mainboard", "4U-Quad-Socket-Exon-G5-Mainboard",
                chainStep("board_4u_e5_quad", "board_4u_e4_quad", bs("processor_t5", 1))));
        out.add(board4u("board_4u_e6_quad", 403, 3403, 6, EXON_PRIMARY, EXON_SECONDARY, "exon_g6", 4, "ddr5", 64, 24,
                "pcie_fh", 512, 4, Optional.empty(), null, 290, 150,
                "4U Quad-Socket Exon G6 Mainboard", "4U-Quad-Socket-Exon-G6-Mainboard",
                chainStep("board_4u_e6_quad", "board_4u_e5_quad", bs("processor_t6", 1))));

        // Dual-Socket 8-GPU PCIe (5)
        out.add(board4u("board_4u_m4_dual_8gpu", 404, 3404, 4, MBC_PRIMARY, SXM_SECONDARY, "mbc_g4", 2, "ddr4", 24, 12,
                "pcie_fh", 256, 8, Optional.empty(), null, 200, 108,
                "4U Dual MBC G4 8-GPU Mainboard", "4U-Dual-MBC-G4-8-GPU-Mainboard",
                chainStep("board_4u_m4_dual_8gpu", "board_4u_e6_quad", bs("compute_die", 1))));
        out.add(board4u("board_4u_m5_dual_8gpu", 405, 3405, 5, MBC_PRIMARY, SXM_SECONDARY, "mbc_g5", 2, "ddr5", 24, 12,
                "pcie_fh", 384, 8, Optional.empty(), null, 245, 130,
                "4U Dual MBC G5 8-GPU Mainboard", "4U-Dual-MBC-G5-8-GPU-Mainboard",
                chainStep("board_4u_m5_dual_8gpu", "board_4u_m4_dual_8gpu", bs("optic_bus", 1))));
        out.add(board4u("board_4u_m6_dual_8gpu", 406, 3406, 6, MBC_PRIMARY, SXM_SECONDARY, "mbc_g6", 2, "ddr5", 32, 16,
                "pcie_fh", 512, 8, Optional.empty(), null, 285, 148,
                "4U Dual MBC G6 8-GPU Mainboard", "4U-Dual-MBC-G6-8-GPU-Mainboard",
                chainStep("board_4u_m6_dual_8gpu", "board_4u_m5_dual_8gpu", bs("interposer_3d", 1))));
        out.add(board4u("board_4u_e5_dual_8gpu", 407, 3407, 5, EXON_PRIMARY, SXM_SECONDARY, "exon_g5", 2, "ddr5", 24, 12,
                "pcie_fh", 384, 8, Optional.empty(), null, 250, 132,
                "4U Dual Exon G5 8-GPU Mainboard", "4U-Dual-Exon-G5-8-GPU-Mainboard",
                chainStep("board_4u_e5_dual_8gpu", "board_4u_m6_dual_8gpu", bs("gold_trace", 2))));
        out.add(board4u("board_4u_e6_dual_8gpu", 408, 3408, 6, EXON_PRIMARY, SXM_SECONDARY, "exon_g6", 2, "ddr5", 32, 16,
                "pcie_fh", 512, 8, Optional.empty(), null, 295, 152,
                "4U Dual Exon G6 8-GPU Mainboard", "4U-Dual-Exon-G6-8-GPU-Mainboard",
                chainStep("board_4u_e6_dual_8gpu", "board_4u_e5_dual_8gpu", bs("compute_die", 2))));

        // SXM5 Mezzanine AI Mainboards (3)
        out.add(board4u("board_4u_sxm5_quad_e5", 409, 3409, 5, EXON_PRIMARY, SXM_SECONDARY, "exon_g5", 2, "ddr5", 16, 8,
                "sxm5", 384, 4, Optional.of("sxm"), SXM_SYNERGY, 260, 135,
                "4U SXM5 Quad Exon G5 Mainboard", "4U-SXM5-Quad-Exon-G5-Mainboard",
                chainStep("board_4u_sxm5_quad_e5", "board_4u_e6_dual_8gpu", bs("optic_die", 1))));
        out.add(board4u("board_4u_sxm5_octa_e6", 410, 3410, 6, EXON_PRIMARY, SXM_SECONDARY, "exon_g6", 2, "ddr5", 32, 8,
                "sxm5", 512, 8, Optional.of("sxm"), SXM_SYNERGY, 340, 175,
                "4U SXM5 Octa Exon G6 Mainboard", "4U-SXM5-Octa-Exon-G6-Mainboard",
                chainStep("board_4u_sxm5_octa_e6", "board_4u_sxm5_quad_e5", bs("interposer_3d", 2))));
        out.add(board4u("board_4u_sxm5_octa_m6", 411, 3411, 6, MBC_PRIMARY, SXM_SECONDARY, "mbc_g6", 2, "ddr5", 32, 8,
                "sxm5", 512, 8, Optional.of("sxm"), SXM_SYNERGY, 355, 182,
                "4U SXM5 Octa MBC G6 Mainboard", "4U-SXM5-Octa-MBC-G6-Mainboard",
                chainStep("board_4u_sxm5_octa_m6", "board_4u_sxm5_octa_e6", bs("optic_bus", 2))));

        // 60-Bay Storage Mainboards (4)
        out.add(board4u("board_4u_storage_e5_60b", 412, 3412, 5, EXON_PRIMARY, STORAGE_SECONDARY, "exon_g5", 2, "ddr5", 16, 60,
                "pcie_fh", 256, 2, Optional.empty(), null, 210, 110,
                "4U 60-Bay Storage Exon G5 Mainboard", "4U-60-Bay-Storage-Exon-G5-Mainboard",
                chainStep("board_4u_storage_e5_60b", "board_4u_sxm5_octa_m6", bs("storage_cell_t5", 1))));
        out.add(board4u("board_4u_storage_m5_60b", 413, 3413, 5, MBC_PRIMARY, STORAGE_SECONDARY, "mbc_g5", 2, "ddr5", 16, 60,
                "pcie_fh", 320, 2, Optional.empty(), null, 220, 115,
                "4U 60-Bay Storage MBC G5 Mainboard", "4U-60-Bay-Storage-MBC-G5-Mainboard",
                chainStep("board_4u_storage_m5_60b", "board_4u_storage_e5_60b", bs("copper_trace", 2))));
        out.add(board4u("board_4u_storage_e6_60b", 414, 3414, 6, EXON_PRIMARY, STORAGE_SECONDARY, "exon_g6", 2, "ddr5", 24, 60,
                "pcie_fh", 384, 2, Optional.empty(), null, 245, 128,
                "4U 60-Bay Storage Exon G6 Mainboard", "4U-60-Bay-Storage-Exon-G6-Mainboard",
                chainStep("board_4u_storage_e6_60b", "board_4u_storage_m5_60b", bs("storage_cell_t6", 1))));
        out.add(board4u("board_4u_storage_m6_60b", 415, 3415, 6, MBC_PRIMARY, STORAGE_SECONDARY, "mbc_g6", 2, "ddr5", 24, 60,
                "pcie_fh", 512, 2, Optional.empty(), null, 260, 134,
                "4U 60-Bay Storage MBC G6 Mainboard", "4U-60-Bay-Storage-MBC-G6-Mainboard",
                chainStep("board_4u_storage_m6_60b", "board_4u_storage_e6_60b", bs("gold_trace", 2))));
    }

    // -------------------------------------------------------------------------
    // Local factory helpers
    // -------------------------------------------------------------------------
    private static CatalogSkuSpec riser(
            String id, int sortOrder, int seed, int tier,
            int requiredChassisU, int slotCount, int fePerTick, int idleHeatHu,
            String enName, String deName, CatalogRecipeSpec recipe
    ) {
        return CatalogSkuSpec.riserCage(
                id, sortOrder, enName, deName,
                id, requiredChassisU, slotCount, fePerTick, idleHeatHu,
                new CatalogIconStyle(IconArchetype.RISER_CAGE, tier, RISER_PRIMARY, RISER_SECONDARY, requiredChassisU, slotCount, seed),
                recipe
        );
    }

    private static CatalogSkuSpec board1uS(
            String id, int sortOrder, int seed, int tier, boolean isExon,
            String socketId, String memoryType, int ramSlots, int drivePorts,
            int expansionSlots, int pcieLanes, int maxGpus, int fePerTick, int heatHu,
            String enName, String deName, CatalogRecipeSpec recipe
    ) {
        int primary = isExon ? EXON_PRIMARY : MBC_PRIMARY;
        int secondary = isExon ? EXON_SECONDARY : MBC_SECONDARY;
        return CatalogSkuSpec.board(
                id, sortOrder, enName, deName,
                1, List.of(socketId), 1, memoryType, ramSlots, drivePorts,
                "pcie_lp", expansionSlots, pcieLanes, maxGpus,
                Optional.empty(), null, fePerTick, heatHu, heatHu,
                new CatalogIconStyle(IconArchetype.BOARD_1U_SINGLE, tier, primary, secondary, 1, ramSlots, seed),
                recipe
        );
    }

    private static CatalogSkuSpec board1uD(
            String id, int sortOrder, int seed, int tier, boolean isExon,
            String socketId, String memoryType, int ramSlots, int drivePorts,
            int pcieLanes, int maxGpus, int fePerTick, int heatHu,
            String enName, String deName, CatalogRecipeSpec recipe
    ) {
        int primary = isExon ? EXON_PRIMARY : MBC_PRIMARY;
        int secondary = isExon ? EXON_SECONDARY : MBC_SECONDARY;
        return CatalogSkuSpec.board(
                id, sortOrder, enName, deName,
                1, List.of(socketId), 2, memoryType, ramSlots, drivePorts,
                "pcie_lp", 3, pcieLanes, maxGpus,
                Optional.empty(), null, fePerTick, heatHu, heatHu,
                new CatalogIconStyle(IconArchetype.BOARD_1U_DUAL, tier, primary, secondary, 1, ramSlots, seed),
                recipe
        );
    }

    private static CatalogSkuSpec board2u(
            String id, int sortOrder, int seed, int tier, boolean isExon,
            String socketId, int cpuSockets, String memoryType, int ramSlots, int drivePorts,
            int pcieLanes, int maxGpus, int fePerTick, int heatHu,
            String enName, String deName, CatalogRecipeSpec recipe
    ) {
        int primary = isExon ? EXON_PRIMARY : MBC_PRIMARY;
        int secondary = isExon ? EXON_SECONDARY : MBC_SECONDARY;
        return CatalogSkuSpec.board(
                id, sortOrder, enName, deName,
                2, List.of(socketId), cpuSockets, memoryType, ramSlots, drivePorts,
                "pcie_fh", 6, pcieLanes, maxGpus,
                Optional.empty(), null, fePerTick, heatHu, heatHu,
                new CatalogIconStyle(IconArchetype.BOARD_2U, tier, primary, secondary, 2, ramSlots, seed),
                recipe
        );
    }

    private static CatalogSkuSpec board4u(
            String id, int sortOrder, int seed, int tier, int primary, int secondary,
            String socketId, int cpuSockets, String memoryType, int ramSlots, int drivePorts,
            String slotType, int pcieLanes, int maxGpus,
            Optional<String> requiredChassisTag, HardwareDefinition.Synergy sxmSynergy,
            int fePerTick, int heatHu, String enName, String deName, CatalogRecipeSpec recipe
    ) {
        return CatalogSkuSpec.board(
                id, sortOrder, enName, deName,
                4, List.of(socketId), cpuSockets, memoryType, ramSlots, drivePorts,
                slotType, 8, pcieLanes, maxGpus,
                requiredChassisTag, sxmSynergy, fePerTick, heatHu, heatHu,
                new CatalogIconStyle(IconArchetype.BOARD_4U, tier, primary, secondary, 4, ramSlots, seed),
                recipe
        );
    }

    private static CatalogRecipeSpec recipe(String outputPath, IngredientEntry... entries) {
        return CatalogRecipeSpec.of(NS + outputPath, 1, entries);
    }

    private static CatalogRecipeSpec chainStep(String outputPath, String prevPath, IngredientEntry accent) {
        return CatalogRecipeSpec.of(NS + outputPath, 1, bs(prevPath, 1), accent);
    }

    private static IngredientEntry bs(String path, int count) {
        return IngredientEntry.item(NS + path, count);
    }

    private static IngredientEntry mc(String path, int count) {
        return IngredientEntry.item(MC + path, count);
    }
}
