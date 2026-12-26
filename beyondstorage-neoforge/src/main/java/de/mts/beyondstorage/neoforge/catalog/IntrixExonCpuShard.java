package de.mts.beyondstorage.neoforge.catalog;

import de.mts.beyondstorage.neoforge.catalog.CatalogIconStyle.IconArchetype;
import de.mts.beyondstorage.neoforge.catalog.CatalogRecipeSpec.IngredientEntry;

import java.util.ArrayList;
import java.util.List;

/**
 * FML-free catalog shard defining 85 Intrix Exon server CPUs across Tiers 1-6
 * (sockets {@code exon_g1} through {@code exon_g6}).
 *
 * <p>Every SKU ID is distinct from all legacy {@code cpu_exon_*} items in {@code ModItems}.
 * Recipes are collision-free by construction: index 0 of each tier crafts from
 * {@code processor_t<tier>} + substrate/trace/lapis/die, and every subsequent SKU chains
 * monotonically from the previous SKU in the same tier.
 */
public final class IntrixExonCpuShard {
    private static final String MOD_NS = "beyondstorage:";

    private IntrixExonCpuShard() {
    }

    private record CpuDef(
            String id,
            String enName,
            String deName,
            int tier,
            int cores,
            int clockMhz,
            boolean highClock,
            int pcieLanes,
            int fePerTick,
            int idleHeatHu,
            int loadHeatHu,
            int primaryRgb,
            int secondaryRgb,
            int formFactorCode
    ) {
    }

    // Tier palette constants (24-bit RGB, no alpha).
    private static final int T1_PRI = 0x3B82F6;
    private static final int T1_SEC = 0x94A3B8;
    private static final int T2_PRI = 0x2563EB;
    private static final int T2_SEC = 0x38BDF8;
    private static final int T3_PRI = 0x1D4ED8;
    private static final int T3_SEC = 0x60A5FA;
    private static final int T3_EX_SEC = 0xF59E0B;
    private static final int T4_SIL_PRI = 0x94A3B8;
    private static final int T4_SIL_SEC = 0x60A5FA;
    private static final int T4_GLD_PRI = 0xD97706;
    private static final int T4_GLD_SEC = 0x3B82F6;
    private static final int T4_PLT_PRI = 0xE2E8F0;
    private static final int T4_PLT_SEC = 0x38BDF8;
    private static final int T5_GLD_PRI = 0xF59E0B;
    private static final int T5_GLD_SEC = 0x0EA5E9;
    private static final int T5_PLT_PRI = 0xF1F5F9;
    private static final int T5_PLT_SEC = 0x22D3EE;
    private static final int T6_P_PRI = 0x0284C7;
    private static final int T6_P_SEC = 0x38BDF8;
    private static final int T6_E_PRI = 0x0D9488;
    private static final int T6_E_SEC = 0x2DD4BF;
    private static final int T6_FLAG_PRI = 0x1E40AF;
    private static final int T6_FLAG_SEC = 0xFBBF24;

    private static final List<CpuDef> DEFINITIONS = List.of(
            // =================================================================
            // Tier 1 (exon_g1, #cpus/tier_1) - 12 SKUs (2c-4c, 1.8-3.33 GHz, 16-24 lanes)
            // Woodcrest / Wolfdale-DP / Clovertown
            // =================================================================
            new CpuDef("cpu_intrix_5110", "Intrix Exon 5110", "Intrix Exon 5110", 1, 2, 1800, false, 16, 42, 10, 24, T1_PRI, T1_SEC, 1),
            new CpuDef("cpu_intrix_5120", "Intrix Exon 5120", "Intrix Exon 5120", 1, 2, 1866, false, 16, 45, 11, 25, T1_PRI, T1_SEC, 1),
            new CpuDef("cpu_intrix_5130", "Intrix Exon 5130", "Intrix Exon 5130", 1, 2, 2000, false, 16, 48, 12, 27, T1_PRI, T1_SEC, 1),
            new CpuDef("cpu_intrix_5140", "Intrix Exon 5140", "Intrix Exon 5140", 1, 2, 2333, false, 20, 52, 13, 29, T1_PRI, T1_SEC, 1),
            new CpuDef("cpu_intrix_5150", "Intrix Exon 5150", "Intrix Exon 5150", 1, 2, 2666, false, 20, 56, 14, 32, T1_PRI, T1_SEC, 1),
            new CpuDef("cpu_intrix_x5260", "Intrix Exon X5260", "Intrix Exon X5260", 1, 2, 3330, true, 20, 68, 16, 38, T1_PRI, T2_SEC, 1),
            new CpuDef("cpu_intrix_5310", "Intrix Exon 5310", "Intrix Exon 5310", 1, 4, 1800, false, 20, 62, 15, 36, T1_PRI, T1_SEC, 2),
            new CpuDef("cpu_intrix_5320", "Intrix Exon 5320", "Intrix Exon 5320", 1, 4, 1866, false, 20, 66, 16, 38, T1_PRI, T1_SEC, 2),
            new CpuDef("cpu_intrix_5335", "Intrix Exon 5335", "Intrix Exon 5335", 1, 4, 2000, false, 20, 70, 17, 40, T1_PRI, T1_SEC, 2),
            new CpuDef("cpu_intrix_5345", "Intrix Exon 5345", "Intrix Exon 5345", 1, 4, 2333, false, 24, 76, 18, 43, T1_PRI, T1_SEC, 2),
            new CpuDef("cpu_intrix_5355", "Intrix Exon 5355", "Intrix Exon 5355", 1, 4, 2666, false, 24, 84, 20, 48, T1_PRI, T1_SEC, 2),
            new CpuDef("cpu_intrix_5365", "Intrix Exon 5365", "Intrix Exon 5365", 1, 4, 3000, false, 24, 92, 22, 52, T1_PRI, T2_SEC, 2),

            // =================================================================
            // Tier 2 (exon_g2, #cpus/tier_2) - 14 SKUs (4c-6c, 2.0-3.6 GHz, 24-32 lanes)
            // Harpertown / Nehalem / Westmere / E3-1200
            // =================================================================
            new CpuDef("cpu_intrix_e5405", "Intrix Exon E5405", "Intrix Exon E5405", 2, 4, 2000, false, 24, 88, 18, 44, T2_PRI, T2_SEC, 2),
            new CpuDef("cpu_intrix_e5450", "Intrix Exon E5450", "Intrix Exon E5450", 2, 4, 3000, false, 24, 112, 23, 56, T2_PRI, T2_SEC, 2),
            new CpuDef("cpu_intrix_x5482", "Intrix Exon X5482", "Intrix Exon X5482", 2, 4, 3200, false, 28, 128, 26, 63, T2_PRI, T2_SEC, 2),
            new CpuDef("cpu_intrix_x5492", "Intrix Exon X5492", "Intrix Exon X5492", 2, 4, 3400, true, 28, 138, 28, 68, T2_PRI, T3_SEC, 2),
            new CpuDef("cpu_intrix_e5520", "Intrix Exon E5520", "Intrix Exon E5520", 2, 4, 2266, false, 28, 96, 20, 48, T2_PRI, T2_SEC, 2),
            new CpuDef("cpu_intrix_e5540", "Intrix Exon E5540", "Intrix Exon E5540", 2, 4, 2533, false, 28, 104, 21, 52, T2_PRI, T2_SEC, 2),
            new CpuDef("cpu_intrix_w5590", "Intrix Exon W5590", "Intrix Exon W5590", 2, 4, 3333, true, 32, 132, 26, 64, T2_PRI, T3_SEC, 2),
            new CpuDef("cpu_intrix_e5645", "Intrix Exon E5645", "Intrix Exon E5645", 2, 6, 2400, false, 32, 124, 24, 58, T2_PRI, T2_SEC, 3),
            new CpuDef("cpu_intrix_x5650", "Intrix Exon X5650", "Intrix Exon X5650", 2, 6, 2666, false, 32, 134, 26, 62, T2_PRI, T2_SEC, 3),
            new CpuDef("cpu_intrix_x5675", "Intrix Exon X5675", "Intrix Exon X5675", 2, 6, 3066, false, 32, 148, 28, 68, T2_PRI, T2_SEC, 3),
            new CpuDef("cpu_intrix_x5680", "Intrix Exon X5680", "Intrix Exon X5680", 2, 6, 3333, true, 32, 158, 30, 72, T2_PRI, T3_SEC, 3),
            new CpuDef("cpu_intrix_x5690", "Intrix Exon X5690", "Intrix Exon X5690", 2, 6, 3466, true, 32, 166, 31, 76, T2_PRI, T3_SEC, 3),
            new CpuDef("cpu_intrix_e3_1270", "Intrix Exon E3-1270", "Intrix Exon E3-1270", 2, 4, 3400, true, 24, 102, 19, 50, T2_PRI, T3_SEC, 2),
            new CpuDef("cpu_intrix_e3_1280", "Intrix Exon E3-1280", "Intrix Exon E3-1280", 2, 4, 3600, true, 24, 108, 20, 53, T2_PRI, T3_SEC, 2),

            // =================================================================
            // Tier 3 (exon_g3, #cpus/tier_3) - 16 SKUs (6c-22c, 2.0-3.7 GHz, 40 lanes)
            // Sandy / Ivy / Haswell / Broadwell EP & EX
            // =================================================================
            new CpuDef("cpu_intrix_e5_2620", "Intrix Exon E5-2620", "Intrix Exon E5-2620", 3, 6, 2000, false, 40, 175, 28, 70, T3_PRI, T3_SEC, 3),
            new CpuDef("cpu_intrix_e5_2650", "Intrix Exon E5-2650", "Intrix Exon E5-2650", 3, 8, 2000, false, 40, 205, 31, 78, T3_PRI, T3_SEC, 3),
            new CpuDef("cpu_intrix_e5_2670", "Intrix Exon E5-2670", "Intrix Exon E5-2670", 3, 8, 2600, false, 40, 232, 34, 84, T3_PRI, T3_SEC, 3),
            new CpuDef("cpu_intrix_e5_2690", "Intrix Exon E5-2690", "Intrix Exon E5-2690", 3, 8, 2900, false, 40, 255, 36, 89, T3_PRI, T3_SEC, 3),
            new CpuDef("cpu_intrix_e5_2695_v2", "Intrix Exon E5-2695 v2", "Intrix Exon E5-2695 v2", 3, 12, 2400, false, 40, 295, 38, 95, T3_PRI, T3_SEC, 3),
            new CpuDef("cpu_intrix_e5_2697_v3", "Intrix Exon E5-2697 v3", "Intrix Exon E5-2697 v3", 3, 14, 2600, false, 40, 345, 42, 106, T3_PRI, T3_SEC, 3),
            new CpuDef("cpu_intrix_e5_2699_v3", "Intrix Exon E5-2699 v3", "Intrix Exon E5-2699 v3", 3, 18, 2300, false, 40, 395, 46, 114, T3_PRI, T3_SEC, 4),
            new CpuDef("cpu_intrix_e5_2637_v4", "Intrix Exon E5-2637 v4", "Intrix Exon E5-2637 v4", 3, 6, 3700, true, 40, 220, 31, 82, T3_PRI, T3_EX_SEC, 3),
            new CpuDef("cpu_intrix_e5_2667_v4", "Intrix Exon E5-2667 v4", "Intrix Exon E5-2667 v4", 3, 8, 3200, true, 40, 258, 35, 88, T3_PRI, T3_EX_SEC, 3),
            new CpuDef("cpu_intrix_e5_2680_v4", "Intrix Exon E5-2680 v4", "Intrix Exon E5-2680 v4", 3, 14, 2400, false, 40, 330, 40, 102, T3_PRI, T3_SEC, 3),
            new CpuDef("cpu_intrix_e5_2690_v4", "Intrix Exon E5-2690 v4", "Intrix Exon E5-2690 v4", 3, 14, 2600, false, 40, 355, 42, 107, T3_PRI, T3_SEC, 3),
            new CpuDef("cpu_intrix_e5_2696_v4", "Intrix Exon E5-2696 v4", "Intrix Exon E5-2696 v4", 3, 22, 2300, false, 40, 445, 48, 120, T3_PRI, T3_SEC, 4),
            new CpuDef("cpu_intrix_e5_2699_v4", "Intrix Exon E5-2699 v4", "Intrix Exon E5-2699 v4", 3, 22, 2200, false, 40, 435, 47, 118, T3_PRI, T3_SEC, 4),
            new CpuDef("cpu_intrix_e7_8880_v4", "Intrix Exon E7-8880 v4", "Intrix Exon E7-8880 v4", 3, 22, 2400, false, 40, 465, 50, 124, T3_PRI, T3_EX_SEC, 4),
            new CpuDef("cpu_intrix_e7_8890_v4", "Intrix Exon E7-8890 v4", "Intrix Exon E7-8890 v4", 3, 22, 2500, false, 40, 485, 52, 128, T3_PRI, T3_EX_SEC, 4),
            new CpuDef("cpu_intrix_e7_8894_v4", "Intrix Exon E7-8894 v4", "Intrix Exon E7-8894 v4", 3, 22, 2600, false, 40, 505, 54, 132, T3_PRI, T3_EX_SEC, 4),

            // =================================================================
            // Tier 4 (exon_g4, #cpus/tier_4) - 15 SKUs (10c-40c, 2.0-3.6 GHz, 48-64 lanes)
            // Skylake-SP / Cascade Lake-SP / Ice Lake-SP
            // =================================================================
            new CpuDef("cpu_intrix_silver_4114", "Intrix Exon Silver 4114", "Intrix Exon Silver 4114", 4, 10, 2200, false, 48, 390, 44, 106, T4_SIL_PRI, T4_SIL_SEC, 4),
            new CpuDef("cpu_intrix_silver_4216", "Intrix Exon Silver 4216", "Intrix Exon Silver 4216", 4, 16, 2100, false, 48, 460, 48, 118, T4_SIL_PRI, T4_SIL_SEC, 4),
            new CpuDef("cpu_intrix_gold_5120", "Intrix Exon Gold 5120", "Intrix Exon Gold 5120", 4, 14, 2200, false, 48, 470, 49, 120, T4_GLD_PRI, T4_GLD_SEC, 4),
            new CpuDef("cpu_intrix_gold_5218r", "Intrix Exon Gold 5218R", "Intrix Exon Gold 5218R", 4, 20, 2100, false, 48, 540, 52, 128, T4_GLD_PRI, T4_GLD_SEC, 4),
            new CpuDef("cpu_intrix_gold_6138", "Intrix Exon Gold 6138", "Intrix Exon Gold 6138", 4, 20, 2000, false, 48, 530, 51, 126, T4_GLD_PRI, T4_GLD_SEC, 4),
            new CpuDef("cpu_intrix_gold_6148", "Intrix Exon Gold 6148", "Intrix Exon Gold 6148", 4, 20, 2400, false, 48, 595, 54, 134, T4_GLD_PRI, T4_GLD_SEC, 4),
            new CpuDef("cpu_intrix_gold_6252", "Intrix Exon Gold 6252", "Intrix Exon Gold 6252", 4, 24, 2100, false, 48, 620, 55, 136, T4_GLD_PRI, T4_GLD_SEC, 4),
            new CpuDef("cpu_intrix_gold_6258r", "Intrix Exon Gold 6258R", "Intrix Exon Gold 6258R", 4, 28, 2700, false, 48, 760, 62, 152, T4_GLD_PRI, T4_GLD_SEC, 4),
            new CpuDef("cpu_intrix_gold_6342", "Intrix Exon Gold 6342", "Intrix Exon Gold 6342", 4, 24, 2800, false, 64, 730, 60, 148, T4_GLD_PRI, T4_GLD_SEC, 4),
            new CpuDef("cpu_intrix_gold_6354", "Intrix Exon Gold 6354", "Intrix Exon Gold 6354", 4, 18, 3600, true, 64, 680, 58, 144, T4_GLD_PRI, T4_PLT_SEC, 4),
            new CpuDef("cpu_intrix_plat_8168", "Intrix Exon Platinum 8168", "Intrix Exon Platinum 8168", 4, 24, 2700, false, 48, 690, 58, 142, T4_PLT_PRI, T4_PLT_SEC, 4),
            new CpuDef("cpu_intrix_plat_8180", "Intrix Exon Platinum 8180", "Intrix Exon Platinum 8180", 4, 28, 2500, false, 48, 705, 59, 144, T4_PLT_PRI, T4_PLT_SEC, 4),
            new CpuDef("cpu_intrix_plat_8260", "Intrix Exon Platinum 8260", "Intrix Exon Platinum 8260", 4, 24, 2400, false, 48, 650, 56, 138, T4_PLT_PRI, T4_PLT_SEC, 4),
            new CpuDef("cpu_intrix_plat_8276", "Intrix Exon Platinum 8276", "Intrix Exon Platinum 8276", 4, 28, 2200, false, 48, 685, 58, 142, T4_PLT_PRI, T4_PLT_SEC, 4),
            new CpuDef("cpu_intrix_plat_8380", "Intrix Exon Platinum 8380", "Intrix Exon Platinum 8380", 4, 40, 2300, false, 64, 960, 70, 168, T4_PLT_PRI, T4_PLT_SEC, 5),

            // =================================================================
            // Tier 5 (exon_g5, #cpus/tier_5) - 15 SKUs (16c-60c, 2.0-4.1 GHz, 80 lanes)
            // Sapphire Rapids / Emerald Rapids
            // =================================================================
            new CpuDef("cpu_intrix_gold_6430", "Intrix Exon Gold 6430", "Intrix Exon Gold 6430", 5, 32, 2100, false, 80, 980, 68, 162, T5_GLD_PRI, T5_GLD_SEC, 5),
            new CpuDef("cpu_intrix_gold_6444y", "Intrix Exon Gold 6444Y", "Intrix Exon Gold 6444Y", 5, 16, 4100, true, 80, 920, 66, 158, T5_GLD_PRI, T5_PLT_SEC, 5),
            new CpuDef("cpu_intrix_gold_6448y", "Intrix Exon Gold 6448Y", "Intrix Exon Gold 6448Y", 5, 32, 2400, false, 80, 1040, 70, 168, T5_GLD_PRI, T5_GLD_SEC, 5),
            new CpuDef("cpu_intrix_gold_6458q", "Intrix Exon Gold 6458Q", "Intrix Exon Gold 6458Q", 5, 32, 3100, true, 80, 1180, 76, 180, T5_GLD_PRI, T5_PLT_SEC, 5),
            new CpuDef("cpu_intrix_plat_8462y", "Intrix Exon Platinum 8462Y+", "Intrix Exon Platinum 8462Y+", 5, 32, 2800, false, 80, 1140, 74, 176, T5_PLT_PRI, T5_PLT_SEC, 5),
            new CpuDef("cpu_intrix_plat_8468", "Intrix Exon Platinum 8468", "Intrix Exon Platinum 8468", 5, 48, 2100, false, 80, 1320, 82, 192, T5_PLT_PRI, T5_PLT_SEC, 5),
            new CpuDef("cpu_intrix_plat_8470", "Intrix Exon Platinum 8470", "Intrix Exon Platinum 8470", 5, 52, 2000, false, 80, 1380, 84, 198, T5_PLT_PRI, T5_PLT_SEC, 5),
            new CpuDef("cpu_intrix_plat_8480", "Intrix Exon Platinum 8480+", "Intrix Exon Platinum 8480+", 5, 56, 2000, false, 80, 1440, 86, 202, T5_PLT_PRI, T5_PLT_SEC, 5),
            new CpuDef("cpu_intrix_plat_8490h", "Intrix Exon Platinum 8490H", "Intrix Exon Platinum 8490H", 5, 60, 2000, false, 80, 1520, 88, 206, T5_PLT_PRI, T5_PLT_SEC, 5),
            new CpuDef("cpu_intrix_gold_6548y", "Intrix Exon Gold 6548Y+", "Intrix Exon Gold 6548Y+", 5, 32, 2500, false, 80, 1080, 72, 170, T5_GLD_PRI, T5_GLD_SEC, 5),
            new CpuDef("cpu_intrix_gold_6548n", "Intrix Exon Gold 6548N", "Intrix Exon Gold 6548N", 5, 32, 2800, false, 80, 1120, 74, 174, T5_GLD_PRI, T5_GLD_SEC, 5),
            new CpuDef("cpu_intrix_plat_8558", "Intrix Exon Platinum 8558", "Intrix Exon Platinum 8558", 5, 48, 2100, false, 80, 1350, 82, 194, T5_PLT_PRI, T5_PLT_SEC, 5),
            new CpuDef("cpu_intrix_plat_8562y", "Intrix Exon Platinum 8562Y+", "Intrix Exon Platinum 8562Y+", 5, 32, 3800, true, 80, 1280, 78, 188, T5_PLT_PRI, T6_FLAG_SEC, 5),
            new CpuDef("cpu_intrix_plat_8568y", "Intrix Exon Platinum 8568Y+", "Intrix Exon Platinum 8568Y+", 5, 48, 2300, false, 80, 1410, 84, 198, T5_PLT_PRI, T5_PLT_SEC, 5),
            new CpuDef("cpu_intrix_plat_8580", "Intrix Exon Platinum 8580", "Intrix Exon Platinum 8580", 5, 60, 2200, false, 80, 1560, 89, 208, T5_PLT_PRI, T5_PLT_SEC, 5),

            // =================================================================
            // Tier 6 (exon_g6, #cpus/tier_6) - 13 SKUs (32c-288c, 2.0-4.3 GHz, 96-136 lanes)
            // Granite Rapids / Sierra Forest / Clearwater Forest
            // =================================================================
            new CpuDef("cpu_intrix_exon_6730p", "Intrix Exon 6730P", "Intrix Exon 6730P", 6, 32, 2500, false, 96, 1480, 86, 205, T6_P_PRI, T6_P_SEC, 5),
            new CpuDef("cpu_intrix_exon_6740p", "Intrix Exon 6740P", "Intrix Exon 6740P", 6, 48, 2400, false, 96, 1720, 94, 225, T6_P_PRI, T6_P_SEC, 5),
            new CpuDef("cpu_intrix_exon_6760p", "Intrix Exon 6760P", "Intrix Exon 6760P", 6, 64, 2200, false, 96, 1960, 102, 245, T6_P_PRI, T6_P_SEC, 6),
            new CpuDef("cpu_intrix_exon_6780e", "Intrix Exon 6780E", "Intrix Exon 6780E", 6, 144, 2200, false, 96, 2400, 114, 275, T6_E_PRI, T6_E_SEC, 6),
            new CpuDef("cpu_intrix_exon_6788p", "Intrix Exon 6788P", "Intrix Exon 6788P", 6, 86, 2000, false, 96, 2280, 110, 268, T6_P_PRI, T6_P_SEC, 6),
            new CpuDef("cpu_intrix_exon_6952p", "Intrix Exon 6952P", "Intrix Exon 6952P", 6, 96, 2100, false, 128, 2620, 120, 290, T6_P_PRI, T6_P_SEC, 6),
            new CpuDef("cpu_intrix_exon_6960p", "Intrix Exon 6960P", "Intrix Exon 6960P", 6, 72, 4100, true, 128, 2860, 126, 310, T6_P_PRI, T6_FLAG_SEC, 6),
            new CpuDef("cpu_intrix_exon_6972p", "Intrix Exon 6972P", "Intrix Exon 6972P", 6, 96, 2400, false, 128, 2920, 128, 315, T6_P_PRI, T6_P_SEC, 6),
            new CpuDef("cpu_intrix_exon_6979p", "Intrix Exon 6979P", "Intrix Exon 6979P", 6, 120, 2200, false, 128, 3240, 136, 336, T6_P_PRI, T6_P_SEC, 6),
            new CpuDef("cpu_intrix_exon_6980p", "Intrix Exon 6980P", "Intrix Exon 6980P", 6, 128, 2000, false, 128, 3420, 142, 350, T6_P_PRI, T6_P_SEC, 6),
            new CpuDef("cpu_intrix_exon_6985p", "Intrix Exon 6985P", "Intrix Exon 6985P", 6, 128, 4300, true, 128, 3880, 154, 380, T6_P_PRI, T6_FLAG_SEC, 6),
            new CpuDef("cpu_intrix_exon_6990e", "Intrix Exon 6990E", "Intrix Exon 6990E", 6, 288, 2100, false, 136, 4200, 162, 396, T6_E_PRI, T6_E_SEC, 6),
            new CpuDef("cpu_intrix_exon_6992p_288c", "Intrix Exon 6992P (288C)", "Intrix Exon 6992P (288 Kerne)", 6, 288, 2800, false, 136, 4800, 180, 440, T6_FLAG_PRI, T6_FLAG_SEC, 6)
    );

    public static List<CatalogSkuSpec> build() {
        List<CatalogSkuSpec> out = new ArrayList<>(DEFINITIONS.size());
        int[] tierCounts = new int[7];
        for (CpuDef def : DEFINITIONS) {
            tierCounts[def.tier()]++;
        }

        int[] tierIndex = new int[7];
        String[] prevIdByTier = new String[7];

        for (CpuDef def : DEFINITIONS) {
            int tier = def.tier();
            int idx = tierIndex[tier]++;
            boolean isFlagship = (idx == tierCounts[tier] - 1);
            int sortOrder = 1000 + tier * 100 + idx;
            int variantSeed = 1000 + tier * 100 + idx;
            int coreBucket = coreBucket(def.cores());
            String socketId = "exon_g" + tier;

            CatalogIconStyle icon = new CatalogIconStyle(
                    IconArchetype.CPU_INTRIX,
                    tier,
                    def.primaryRgb(),
                    def.secondaryRgb(),
                    def.formFactorCode(),
                    coreBucket,
                    variantSeed
            );

            CatalogRecipeSpec recipe = buildRecipe(def, idx, isFlagship, prevIdByTier[tier]);
            prevIdByTier[tier] = def.id();

            out.add(CatalogSkuSpec.cpu(
                    def.id(),
                    sortOrder,
                    def.enName(),
                    def.deName(),
                    socketId,
                    tier,
                    def.cores(),
                    def.clockMhz(),
                    def.highClock(),
                    def.pcieLanes(),
                    def.fePerTick(),
                    def.idleHeatHu(),
                    def.loadHeatHu(),
                    icon,
                    recipe
            ));
        }

        return List.copyOf(out);
    }

    private static CatalogRecipeSpec buildRecipe(CpuDef def, int idx, boolean isFlagship, String prevId) {
        int tier = def.tier();
        if (idx == 0) {
            String baseDie = (tier == 6) ? "beyondstorage:interposer_3d" : "beyondstorage:logic_die";
            return CatalogRecipeSpec.of(
                    def.id(),
                    1,
                    IngredientEntry.item(MOD_NS + "processor_t" + tier, 1),
                    IngredientEntry.item("beyondstorage:ceramic_substrate", 1),
                    IngredientEntry.item("beyondstorage:copper_trace", 1),
                    IngredientEntry.item("minecraft:lapis_lazuli", 1),
                    IngredientEntry.item(baseDie, 1)
            );
        }

        IngredientEntry prev = IngredientEntry.item(MOD_NS + prevId, 1);

        if (isFlagship) {
            String topAccent = (tier >= 4) ? "beyondstorage:interposer_3d" : "beyondstorage:gold_trace";
            return CatalogRecipeSpec.of(
                    def.id(),
                    1,
                    prev,
                    IngredientEntry.item(topAccent, 1),
                    IngredientEntry.item("beyondstorage:graphite_heatspreader", 1)
            );
        }

        if (def.highClock()) {
            String second = (idx % 2 == 0)
                    ? "beyondstorage:graphite_heatspreader"
                    : (tier >= 4 ? "beyondstorage:gold_trace" : "beyondstorage:copper_trace");
            return CatalogRecipeSpec.of(
                    def.id(),
                    1,
                    prev,
                    IngredientEntry.item("beyondstorage:piezo_oscillator", 1),
                    IngredientEntry.item(second, 1)
            );
        }

        String primarySecondary = secondaryForTier(tier, idx);
        if (idx % 3 == 0) {
            String extra = (tier >= 5) ? "beyondstorage:graphite_heatspreader" : "beyondstorage:thermal_compound";
            return CatalogRecipeSpec.of(
                    def.id(),
                    1,
                    prev,
                    IngredientEntry.item(primarySecondary, 1),
                    IngredientEntry.item(extra, 1)
            );
        }

        return CatalogRecipeSpec.of(
                def.id(),
                1,
                prev,
                IngredientEntry.item(primarySecondary, 1)
        );
    }

    private static String secondaryForTier(int tier, int idx) {
        return switch (tier) {
            case 1, 2 -> switch (idx % 3) {
                case 0 -> "beyondstorage:copper_trace";
                case 1 -> "beyondstorage:logic_die";
                default -> "beyondstorage:graphite_heatspreader";
            };
            case 3 -> switch (idx % 4) {
                case 0 -> "beyondstorage:copper_trace";
                case 1 -> "beyondstorage:logic_die";
                case 2 -> "beyondstorage:gold_trace";
                default -> "beyondstorage:graphite_heatspreader";
            };
            case 4 -> switch (idx % 4) {
                case 0 -> "beyondstorage:gold_trace";
                case 1 -> "beyondstorage:compute_die";
                case 2 -> "beyondstorage:logic_die";
                default -> "beyondstorage:graphite_heatspreader";
            };
            case 5 -> switch (idx % 4) {
                case 0 -> "beyondstorage:compute_die";
                case 1 -> "beyondstorage:interposer_3d";
                case 2 -> "beyondstorage:optic_bus";
                default -> "beyondstorage:gold_trace";
            };
            default -> switch (idx % 4) {
                case 0 -> "beyondstorage:interposer_3d";
                case 1 -> "beyondstorage:optic_bus";
                case 2 -> "beyondstorage:optic_die";
                default -> "beyondstorage:compute_die";
            };
        };
    }

    private static int coreBucket(int cores) {
        if (cores <= 4) {
            return 1;
        }
        if (cores <= 8) {
            return 2;
        }
        if (cores <= 16) {
            return 3;
        }
        if (cores <= 32) {
            return 4;
        }
        if (cores <= 64) {
            return 5;
        }
        if (cores <= 128) {
            return 6;
        }
        return 8;
    }
}
