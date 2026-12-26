package de.mts.beyondstorage.neoforge.catalog;

import de.mts.beyondstorage.neoforge.catalog.CatalogIconStyle.IconArchetype;
import de.mts.beyondstorage.neoforge.catalog.CatalogRecipeSpec.IngredientEntry;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Catalog shard defining 75 Vidia and MBC Instinkt datacenter GPUs and AI accelerators
 * grouped by physical form factor:
 * <ul>
 *     <li>22 Low-Profile Single-Slot 1U PCIe accelerators ({@code pcie_lp}, 13 Vidia + 9 MBC)</li>
 *     <li>10 Full-Height Single-Slot PCIe accelerators ({@code pcie_fh}, width 1)</li>
 *     <li>25 Full-Height Double-Slot PCIe GPUs ({@code pcie_fh}, width 2, 15 Vidia + 10 MBC)</li>
 *     <li>18 SXM / OAM mezzanine accelerators (6 {@code sxm2} + 12 {@code sxm5})</li>
 * </ul>
 * <p>
 * Uses 4 strictly disjoint monotonic crafting chains (all {@code <= 9} slots) and unique
 * {@code variantSeed} values in {@code 5000..5074}. FML-free.
 */
public final class GpuAcceleratorShard {

    private static final String VIDIA_LP_PREV_ANCHOR = "beyondstorage:gpu_vidia_t4";
    private static final String FH_ANCHOR = "beyondstorage:gpu_vidia_k80";
    private static final String SXM_ANCHOR = "beyondstorage:gpu_vidia_v100_sxm2";

    private static final Optional<String> NO_TAG = Optional.empty();
    private static final Optional<String> SXM_TAG = Optional.of("sxm");

    // Vidia palette accents
    private static final int VIDIA_GREEN = 0x76B900;
    private static final int VIDIA_LIME = 0x8CD600;
    private static final int VIDIA_FOREST = 0x3E8E41;
    private static final int VIDIA_TEAL = 0x2D9B78;
    private static final int VIDIA_CYAN = 0x00A88F;
    private static final int VIDIA_EMERALD = 0x22C55E;

    // MBC Instinkt palette accents
    private static final int MBC_RED = 0xED1C24;
    private static final int MBC_CRIMSON = 0xC82333;
    private static final int MBC_ORANGE = 0xE85D04;
    private static final int MBC_AMBER = 0xFF6B35;
    private static final int MBC_MAGENTA = 0xD61F69;
    private static final int MBC_ROSE = 0xF43F5E;

    // Secondary hardware trim accents
    private static final int TRIM_SLATE = 0x2C353D;
    private static final int TRIM_STEEL = 0x64748B;
    private static final int TRIM_SILVER = 0xB0BEC5;
    private static final int TRIM_GOLD = 0xD4AF37;
    private static final int TRIM_SKY = 0x38BDF8;
    private static final int TRIM_COPPER = 0xC87533;

    // Rotating secondary ingredients used to keep every chained recipe well within 9 slots
    private static final String[] LP_VIDIA_EXTRA = {
            "beyondstorage:ceramic_substrate",
            "beyondstorage:graphite_heatspreader",
            "minecraft:quartz",
            "beyondstorage:thermal_compound",
            "minecraft:lapis_lazuli",
            "beyondstorage:copper_trace",
            "beyondstorage:piezo_oscillator",
            "minecraft:redstone",
            "beyondstorage:memory_die",
            "beyondstorage:gold_trace",
            "beyondstorage:compute_die",
            "beyondstorage:optic_bus"
    };

    private static final String[] LP_MBC_EXTRA = {
            "beyondstorage:ceramic_substrate",
            "beyondstorage:graphite_heatspreader",
            "minecraft:copper_ingot",
            "beyondstorage:thermal_compound",
            "beyondstorage:copper_trace",
            "minecraft:glowstone_dust",
            "beyondstorage:memory_die",
            "beyondstorage:compute_die"
    };

    private static final String[] FH_EXTRA = {
            "beyondstorage:copper_trace",
            "beyondstorage:ceramic_substrate",
            "beyondstorage:graphite_heatspreader",
            "beyondstorage:thermal_compound",
            "minecraft:quartz",
            "beyondstorage:gold_trace",
            "beyondstorage:memory_die",
            "beyondstorage:compute_die",
            "beyondstorage:piezo_oscillator",
            "beyondstorage:optic_bus",
            "beyondstorage:interposer_3d",
            "beyondstorage:optic_die"
    };

    private static final String[] SXM_EXTRA = {
            "beyondstorage:gold_trace",
            "beyondstorage:thermal_compound",
            "beyondstorage:memory_die",
            "beyondstorage:compute_die",
            "beyondstorage:optic_bus",
            "beyondstorage:interposer_3d",
            "beyondstorage:optic_die",
            "beyondstorage:graphite_heatspreader",
            "minecraft:quartz",
            "minecraft:lapis_lazuli"
    };

    private GpuAcceleratorShard() {
    }

    public static List<CatalogSkuSpec> build() {
        List<CatalogSkuSpec> list = new ArrayList<>(75);

        int seed = 5000;
        seed = addVidiaLowProfile(list, seed);
        seed = addMbcLowProfile(list, seed);
        seed = addFullHeightSingleSlot(list, seed);
        seed = addFullHeightDoubleSlot(list, seed);
        seed = addSxmAndOam(list, seed);

        return List.copyOf(list);
    }

    // -------------------------------------------------------------------------
    // 1A. Vidia Low-Profile Single-Slot 1U Accelerators (13 SKUs, sort 100..112)
    //     Recipe chain 1: anchor on gpu_vidia_t4 + copper_trace + iron_nugget
    // -------------------------------------------------------------------------
    private static int addVidiaLowProfile(List<CatalogSkuSpec> out, int seed) {
        String prevId = null;
        int sort = 100;
        int idx = 0;

        // Ordered cleanly within the Vidia LP chain; recipes chain monotonically
        GpuDef[] defs = {
                new GpuDef("gpu_vidia_l4", "Vidia L4 24GB LP Accelerator", "Vidia L4 24GB LP-Beschleuniger",
                        4, 16, 6, 620L, 4_096L, 140, 12, 46, VIDIA_TEAL, TRIM_SILVER, 2),
                new GpuDef("gpu_vidia_l4_lp_72w", "Vidia L4 72W Server Bin LP", "Vidia L4 72W Server-Bin LP",
                        4, 16, 6, 660L, 4_096L, 145, 12, 48, VIDIA_TEAL, TRIM_GOLD, 2),
                new GpuDef("gpu_vidia_a2", "Vidia A2 16GB LP Accelerator", "Vidia A2 16GB LP-Beschleuniger",
                        3, 8, 3, 240L, 1_536L, 95, 9, 34, VIDIA_GREEN, TRIM_SLATE, 1),
                new GpuDef("gpu_vidia_a2_lp_60w", "Vidia A2 60W Boost LP", "Vidia A2 60W Boost-LP",
                        3, 8, 4, 290L, 1_792L, 110, 10, 38, VIDIA_GREEN, TRIM_SILVER, 1),
                new GpuDef("gpu_vidia_t4_lp_ref", "Vidia T4 16GB Reference LP", "Vidia T4 16GB Referenz-LP",
                        2, 16, 2, 95L, 640L, 125, 10, 42, VIDIA_LIME, TRIM_STEEL, 1),
                new GpuDef("gpu_vidia_t4_lp_70w", "Vidia T4 70W Low-Temp LP", "Vidia T4 70W Niedrigtemp-LP",
                        2, 16, 3, 110L, 768L, 120, 9, 38, VIDIA_LIME, TRIM_SKY, 1),
                new GpuDef("gpu_vidia_p4", "Vidia P4 8GB LP Accelerator", "Vidia P4 8GB LP-Beschleuniger",
                        1, 16, 2, 65L, 384L, 100, 9, 36, VIDIA_FOREST, TRIM_SLATE, 1),
                new GpuDef("gpu_vidia_p4_lp_50w", "Vidia P4 50W Eco LP", "Vidia P4 50W Eco-LP",
                        1, 16, 2, 55L, 320L, 85, 8, 28, VIDIA_FOREST, TRIM_COPPER, 1),
                new GpuDef("gpu_vidia_k2", "Vidia GRID K2 8GB LP Legacy", "Vidia GRID K2 8GB LP Legacy",
                        1, 16, 2, 70L, 448L, 130, 12, 44, VIDIA_FOREST, TRIM_STEEL, 2),
                new GpuDef("gpu_vidia_quadro_rtx_4000_sff", "Vidia Quadro RTX 4000 SFF", "Vidia Quadro RTX 4000 SFF",
                        3, 16, 4, 340L, 2_048L, 135, 11, 44, VIDIA_EMERALD, TRIM_GOLD, 1),
                new GpuDef("gpu_vidia_rtx_2000_ada_lp", "Vidia RTX 2000 Ada 16GB LP", "Vidia RTX 2000 Ada 16GB LP",
                        3, 8, 4, 380L, 2_304L, 120, 10, 40, VIDIA_TEAL, TRIM_SLATE, 2),
                new GpuDef("gpu_vidia_rtx_4000_ada_sff", "Vidia RTX 4000 Ada 20GB SFF", "Vidia RTX 4000 Ada 20GB SFF",
                        4, 16, 6, 700L, 4_608L, 150, 12, 50, VIDIA_CYAN, TRIM_GOLD, 2),
                new GpuDef("gpu_vidia_l2_lp", "Vidia L2 24GB Ada LP", "Vidia L2 24GB Ada LP",
                        4, 16, 7, 780L, 5_120L, 155, 13, 52, VIDIA_CYAN, TRIM_SILVER, 2)
        };

        for (GpuDef d : defs) {
            CatalogRecipeSpec recipe = (prevId == null)
                    ? CatalogRecipeSpec.of(
                            d.id, 1,
                            IngredientEntry.item(VIDIA_LP_PREV_ANCHOR, 1),
                            IngredientEntry.item("beyondstorage:copper_trace", 1),
                            IngredientEntry.item("minecraft:iron_nugget", 1))
                    : CatalogRecipeSpec.of(
                            d.id, 1,
                            IngredientEntry.item("beyondstorage:" + prevId, 1),
                            IngredientEntry.item(LP_VIDIA_EXTRA[(idx - 1) % LP_VIDIA_EXTRA.length], 1),
                            IngredientEntry.item("minecraft:iron_nugget", 1));

            out.add(CatalogSkuSpec.gpu(
                    d.id, sort++, d.enName, d.deName,
                    "pcie_lp", 1, 1, d.lanes, 0, NO_TAG,
                    d.batch, d.gcuPerSec, d.maxNodes,
                    d.fePerTick, d.idleHu, d.loadHu,
                    new CatalogIconStyle(IconArchetype.GPU_LP_SINGLE, d.tier, d.primary, d.secondary, 1, d.chips, seed++),
                    recipe
            ));
            prevId = d.id;
            idx++;
        }
        return seed;
    }

    // -------------------------------------------------------------------------
    // 1B. MBC Instinkt Low-Profile Single-Slot 1U (9 SKUs, sort 150..158)
    //     Recipe chain 2: anchor on gpu_vidia_t4 + gold_trace + redstone
    // -------------------------------------------------------------------------
    private static int addMbcLowProfile(List<CatalogSkuSpec> out, int seed) {
        String prevId = null;
        int sort = 150;
        int idx = 0;

        GpuDef[] defs = {
                new GpuDef("gpu_mbc_mi25_lp", "MBC Instinkt MI25 LP 16GB", "MBC Instinkt MI25 LP 16GB",
                        1, 16, 2, 140L, 768L, 145, 12, 48, MBC_RED, TRIM_SLATE, 1),
                new GpuDef("gpu_mbc_mi50_lp", "MBC Instinkt MI50 LP 16GB", "MBC Instinkt MI50 LP 16GB",
                        2, 16, 2, 260L, 1_280L, 165, 13, 52, MBC_RED, TRIM_STEEL, 1),
                new GpuDef("gpu_mbc_mi60_lp", "MBC Instinkt MI60 LP 32GB", "MBC Instinkt MI60 LP 32GB",
                        2, 16, 3, 340L, 1_792L, 175, 14, 56, MBC_CRIMSON, TRIM_SILVER, 2),
                new GpuDef("gpu_mbc_mi100_lp", "MBC Instinkt MI100 LP 32GB", "MBC Instinkt MI100 LP 32GB",
                        3, 16, 4, 680L, 3_072L, 195, 15, 60, MBC_ORANGE, TRIM_GOLD, 2),
                new GpuDef("gpu_mbc_w6600_lp", "MBC Radeon Pro W6600 LP", "MBC Radeon Pro W6600 LP",
                        2, 8, 2, 210L, 1_024L, 115, 10, 38, MBC_AMBER, TRIM_SLATE, 1),
                new GpuDef("gpu_mbc_w7500_lp", "MBC Radeon Pro W7500 LP 70W", "MBC Radeon Pro W7500 LP 70W",
                        3, 8, 3, 420L, 2_048L, 130, 11, 42, MBC_AMBER, TRIM_SILVER, 1),
                new GpuDef("gpu_mbc_w7600_lp", "MBC Radeon Pro W7600 LP", "MBC Radeon Pro W7600 LP",
                        3, 8, 4, 540L, 2_560L, 155, 12, 48, MBC_ORANGE, TRIM_SKY, 2),
                new GpuDef("gpu_mbc_pro_v620_lp", "MBC Radeon Pro V620 LP 32GB", "MBC Radeon Pro V620 LP 32GB",
                        4, 16, 5, 920L, 4_608L, 200, 16, 62, MBC_MAGENTA, TRIM_SILVER, 2),
                new GpuDef("gpu_mbc_instinkt_i4_lp", "MBC Instinkt I4 24GB LP", "MBC Instinkt I4 24GB LP",
                        4, 16, 6, 1_240L, 6_144L, 215, 17, 65, MBC_ROSE, TRIM_GOLD, 2)
        };

        for (GpuDef d : defs) {
            CatalogRecipeSpec recipe = (prevId == null)
                    ? CatalogRecipeSpec.of(
                            d.id, 1,
                            IngredientEntry.item(VIDIA_LP_PREV_ANCHOR, 1),
                            IngredientEntry.item("beyondstorage:gold_trace", 1),
                            IngredientEntry.item("minecraft:redstone", 1))
                    : CatalogRecipeSpec.of(
                            d.id, 1,
                            IngredientEntry.item("beyondstorage:" + prevId, 1),
                            IngredientEntry.item(LP_MBC_EXTRA[(idx - 1) % LP_MBC_EXTRA.length], 1),
                            IngredientEntry.item("minecraft:redstone", 1));

            out.add(CatalogSkuSpec.gpu(
                    d.id, sort++, d.enName, d.deName,
                    "pcie_lp", 1, 1, d.lanes, 0, NO_TAG,
                    d.batch, d.gcuPerSec, d.maxNodes,
                    d.fePerTick, d.idleHu, d.loadHu,
                    new CatalogIconStyle(IconArchetype.GPU_LP_SINGLE, d.tier, d.primary, d.secondary, 1, d.chips, seed++),
                    recipe
            ));
            prevId = d.id;
            idx++;
        }
        return seed;
    }

    // -------------------------------------------------------------------------
    // 2A. Full-Height Single-Slot PCIe GPUs (10 SKUs, sort 200..209)
    //     Recipe chain 3 begins here: anchor on gpu_vidia_k80 + compute_die + gold_nugget
    // -------------------------------------------------------------------------
    private static int addFullHeightSingleSlot(List<CatalogSkuSpec> out, int seed) {
        String prevId = null;
        int sort = 200;
        int idx = 0;

        GpuDef[] defs = {
                new GpuDef("gpu_vidia_l40", "Vidia L40 48GB Single-Slot", "Vidia L40 48GB Einzelslot",
                        4, 16, 18, 2_400L, 16_384L, 1_350, 38, 145, VIDIA_TEAL, TRIM_SLATE, 2),
                new GpuDef("gpu_vidia_l40s", "Vidia L40S 48GB Single-Slot", "Vidia L40S 48GB Einzelslot",
                        5, 16, 26, 3_600L, 24_576L, 1_750, 44, 170, VIDIA_CYAN, TRIM_GOLD, 3),
                new GpuDef("gpu_vidia_a10", "Vidia A10 24GB Single-Slot", "Vidia A10 24GB Einzelslot",
                        3, 16, 8, 860L, 6_144L, 580, 26, 98, VIDIA_GREEN, TRIM_STEEL, 1),
                new GpuDef("gpu_vidia_a16", "Vidia A16 64GB VDI Quad-Die", "Vidia A16 64GB VDI Quad-Die",
                        3, 16, 10, 1_100L, 8_192L, 760, 30, 118, VIDIA_GREEN, TRIM_SKY, 4),
                new GpuDef("gpu_vidia_a30_1s", "Vidia A30 24GB Single-Slot", "Vidia A30 24GB Einzelslot",
                        4, 16, 12, 1_450L, 10_240L, 880, 32, 124, VIDIA_EMERALD, TRIM_SILVER, 2),
                new GpuDef("gpu_vidia_p10", "Vidia P10 16GB Single-Slot", "Vidia P10 16GB Einzelslot",
                        1, 16, 3, 160L, 1_024L, 260, 18, 62, VIDIA_FOREST, TRIM_SLATE, 1),
                new GpuDef("gpu_vidia_t10", "Vidia T10 16GB Single-Slot", "Vidia T10 16GB Einzelslot",
                        2, 16, 5, 380L, 2_560L, 380, 22, 78, VIDIA_LIME, TRIM_STEEL, 1),
                new GpuDef("gpu_mbc_v520_fh", "MBC Radeon Pro V520 FH", "MBC Radeon Pro V520 FH",
                        2, 16, 4, 620L, 3_072L, 420, 24, 84, MBC_RED, TRIM_STEEL, 2),
                new GpuDef("gpu_mbc_pro_v710_fh", "MBC Radeon Pro V710 28GB FH", "MBC Radeon Pro V710 28GB FH",
                        4, 16, 10, 2_900L, 16_384L, 1_120, 36, 136, MBC_ORANGE, TRIM_GOLD, 2),
                new GpuDef("gpu_mbc_ai_e1_fh", "MBC Instinkt AI E1 FH", "MBC Instinkt AI E1 FH",
                        5, 16, 16, 5_600L, 32_768L, 1_850, 46, 175, MBC_MAGENTA, TRIM_SILVER, 4)
        };

        for (GpuDef d : defs) {
            CatalogRecipeSpec recipe = (prevId == null)
                    ? CatalogRecipeSpec.of(
                            d.id, 1,
                            IngredientEntry.item(FH_ANCHOR, 1),
                            IngredientEntry.item("beyondstorage:compute_die", 1),
                            IngredientEntry.item("minecraft:gold_nugget", 1))
                    : CatalogRecipeSpec.of(
                            d.id, 1,
                            IngredientEntry.item("beyondstorage:" + prevId, 1),
                            IngredientEntry.item(FH_EXTRA[(idx - 1) % FH_EXTRA.length], 1),
                            IngredientEntry.item("minecraft:gold_nugget", 1));

            out.add(CatalogSkuSpec.gpu(
                    d.id, sort++, d.enName, d.deName,
                    "pcie_fh", 1, 2, d.lanes, 0, NO_TAG,
                    d.batch, d.gcuPerSec, d.maxNodes,
                    d.fePerTick, d.idleHu, d.loadHu,
                    new CatalogIconStyle(IconArchetype.GPU_FH_SINGLE, d.tier, d.primary, d.secondary, 2, d.chips, seed++),
                    recipe
            ));
            prevId = d.id;
            idx++;
        }
        return seed;
    }

    // -------------------------------------------------------------------------
    // 2B. Full-Height Double-Slot PCIe GPUs (25 SKUs, sort 250..274)
    //     Continues recipe chain 3 monotonically from last FH Single-Slot SKU
    // -------------------------------------------------------------------------
    private static int addFullHeightDoubleSlot(List<CatalogSkuSpec> out, int seed) {
        String prevId = "gpu_mbc_ai_e1_fh";
        int sort = 250;
        int idx = 10;

        GpuDef[] defs = {
                // Vidia Double-Slot (15 SKUs, sort 250..264)
                new GpuDef("gpu_vidia_m40", "Vidia Tesla M40 24GB", "Vidia Tesla M40 24GB",
                        1, 16, 4, 180L, 1_280L, 300, 20, 68, VIDIA_FOREST, TRIM_SLATE, 1),
                new GpuDef("gpu_vidia_m60", "Vidia Tesla M60 16GB Dual-GPU", "Vidia Tesla M60 16GB Dual-GPU",
                        1, 16, 5, 220L, 1_536L, 360, 22, 76, VIDIA_FOREST, TRIM_STEEL, 2),
                new GpuDef("gpu_vidia_p100_pcie", "Vidia Tesla P100 16GB PCIe", "Vidia Tesla P100 16GB PCIe",
                        2, 16, 6, 420L, 2_560L, 520, 26, 92, VIDIA_LIME, TRIM_SILVER, 1),
                new GpuDef("gpu_vidia_v100_32g_pcie", "Vidia Tesla V100 32GB PCIe", "Vidia Tesla V100 32GB PCIe",
                        3, 16, 10, 880L, 6_144L, 780, 31, 114, VIDIA_LIME, TRIM_GOLD, 2),
                new GpuDef("gpu_vidia_a30", "Vidia A30 24GB Tensor PCIe", "Vidia A30 24GB Tensor PCIe",
                        3, 16, 12, 1_120L, 8_192L, 860, 32, 118, VIDIA_GREEN, TRIM_SLATE, 2),
                new GpuDef("gpu_vidia_a40", "Vidia A40 48GB PCIe", "Vidia A40 48GB PCIe",
                        4, 16, 16, 1_650L, 12_288L, 1_280, 38, 142, VIDIA_GREEN, TRIM_SILVER, 2),
                new GpuDef("gpu_vidia_a100_80g_pcie", "Vidia A100 80GB PCIe HBM2e", "Vidia A100 80GB PCIe HBM2e",
                        4, 16, 20, 2_350L, 20_480L, 1_780, 44, 168, VIDIA_EMERALD, TRIM_GOLD, 3),
                new GpuDef("gpu_vidia_h100_nvl", "Vidia H100 NVL 94GB PCIe", "Vidia H100 NVL 94GB PCIe",
                        5, 16, 36, 6_200L, 40_960L, 3_100, 56, 224, VIDIA_TEAL, TRIM_GOLD, 4),
                new GpuDef("gpu_vidia_h200_nvl", "Vidia H200 NVL 141GB HBM3e", "Vidia H200 NVL 141GB HBM3e",
                        5, 16, 42, 8_400L, 57_344L, 3_550, 60, 240, VIDIA_CYAN, TRIM_GOLD, 4),
                new GpuDef("gpu_vidia_rtx_6000_ada", "Vidia RTX 6000 Ada 48GB", "Vidia RTX 6000 Ada 48GB",
                        4, 16, 20, 2_600L, 16_384L, 1_450, 40, 152, VIDIA_TEAL, TRIM_SILVER, 2),
                new GpuDef("gpu_vidia_rtx_6000_blackwell", "Vidia RTX 6000 Blackwell 96GB", "Vidia RTX 6000 Blackwell 96GB",
                        5, 16, 38, 7_600L, 49_152L, 3_200, 58, 228, VIDIA_CYAN, TRIM_SKY, 4),
                new GpuDef("gpu_vidia_b100_pcie", "Vidia B100 192GB PCIe", "Vidia B100 192GB PCIe",
                        6, 16, 44, 11_200L, 98_304L, 4_600, 64, 268, VIDIA_CYAN, TRIM_SLATE, 4),
                new GpuDef("gpu_vidia_b200_pcie_x16", "Vidia B200 192GB PCIe x16", "Vidia B200 192GB PCIe x16",
                        6, 16, 52, 14_400L, 147_456L, 5_400, 70, 296, VIDIA_EMERALD, TRIM_SKY, 6),
                new GpuDef("gpu_vidia_gb10_pcie", "Vidia GB10 Grace-Blackwell PCIe", "Vidia GB10 Grace-Blackwell PCIe",
                        6, 16, 56, 16_800L, 163_840L, 5_900, 72, 308, VIDIA_EMERALD, TRIM_GOLD, 6),
                new GpuDef("gpu_vidia_b300_pcie", "Vidia B300 Ultra 288GB PCIe", "Vidia B300 Ultra 288GB PCIe",
                        6, 16, 64, 21_600L, 196_608L, 6_800, 78, 325, VIDIA_LIME, TRIM_GOLD, 8),

                // MBC Instinkt Double-Slot (10 SKUs, sort 265..274)
                new GpuDef("gpu_mbc_mi25", "MBC Instinkt MI25 16GB PCIe", "MBC Instinkt MI25 16GB PCIe",
                        1, 16, 2, 260L, 1_536L, 290, 20, 68, MBC_RED, TRIM_SLATE, 1),
                new GpuDef("gpu_mbc_mi60", "MBC Instinkt MI60 32GB PCIe", "MBC Instinkt MI60 32GB PCIe",
                        2, 16, 3, 560L, 2_560L, 420, 24, 82, MBC_CRIMSON, TRIM_STEEL, 1),
                new GpuDef("gpu_mbc_mi100_32g", "MBC Instinkt MI100 32GB HBM2", "MBC Instinkt MI100 32GB HBM2",
                        3, 16, 5, 1_450L, 6_144L, 700, 30, 108, MBC_RED, TRIM_SILVER, 2),
                new GpuDef("gpu_mbc_mi210_64g", "MBC Instinkt MI210 64GB HBM2e", "MBC Instinkt MI210 64GB HBM2e",
                        4, 16, 8, 4_200L, 20_480L, 1_250, 38, 144, MBC_ORANGE, TRIM_SILVER, 2),
                new GpuDef("gpu_mbc_mi250_pcie", "MBC Instinkt MI250 128GB PCIe", "MBC Instinkt MI250 128GB PCIe",
                        4, 16, 10, 6_800L, 32_768L, 1_950, 46, 178, MBC_ORANGE, TRIM_GOLD, 4),
                new GpuDef("gpu_mbc_mi300a_pcie", "MBC Instinkt MI300A 128GB APU", "MBC Instinkt MI300A 128GB APU",
                        5, 16, 14, 11_200L, 49_152L, 2_750, 54, 212, MBC_AMBER, TRIM_SKY, 4),
                new GpuDef("gpu_mbc_mi300x_192g", "MBC Instinkt MI300X 192GB HBM3", "MBC Instinkt MI300X 192GB HBM3",
                        5, 16, 18, 16_000L, 73_728L, 3_400, 60, 242, MBC_CRIMSON, TRIM_GOLD, 6),
                new GpuDef("gpu_mbc_mi325x_pcie", "MBC Instinkt MI325X 256GB HBM3e", "MBC Instinkt MI325X 256GB HBM3e",
                        5, 16, 22, 19_600L, 98_304L, 3_950, 64, 260, MBC_MAGENTA, TRIM_SILVER, 6),
                new GpuDef("gpu_mbc_mi350x_pcie", "MBC Instinkt MI350X 288GB PCIe", "MBC Instinkt MI350X 288GB PCIe",
                        6, 16, 28, 28_800L, 163_840L, 5_100, 72, 294, MBC_ROSE, TRIM_SKY, 8),
                new GpuDef("gpu_mbc_mi355x_pcie", "MBC Instinkt MI355X Ultra 288GB", "MBC Instinkt MI355X Ultra 288GB",
                        6, 16, 32, 34_400L, 196_608L, 5_850, 76, 316, MBC_ROSE, TRIM_GOLD, 8)
        };

        for (GpuDef d : defs) {
            CatalogRecipeSpec recipe = CatalogRecipeSpec.of(
                    d.id, 1,
                    IngredientEntry.item("beyondstorage:" + prevId, 1),
                    IngredientEntry.item(FH_EXTRA[(idx - 1) % FH_EXTRA.length], 1),
                    IngredientEntry.item("minecraft:gold_nugget", 1));

            out.add(CatalogSkuSpec.gpu(
                    d.id, sort++, d.enName, d.deName,
                    "pcie_fh", 2, 2, d.lanes, 0, NO_TAG,
                    d.batch, d.gcuPerSec, d.maxNodes,
                    d.fePerTick, d.idleHu, d.loadHu,
                    new CatalogIconStyle(IconArchetype.GPU_FH_DUAL, d.tier, d.primary, d.secondary, 3, d.chips, seed++),
                    recipe
            ));
            prevId = d.id;
            idx++;
        }
        return seed;
    }

    // -------------------------------------------------------------------------
    // 3. SXM / OAM Mezzanine Accelerators (18 SKUs, sort 350..367)
    //    Recipe chain 4: anchor on gpu_vidia_v100_sxm2 + interposer_3d + amethyst_shard
    // -------------------------------------------------------------------------
    private static int addSxmAndOam(List<CatalogSkuSpec> out, int seed) {
        String prevId = null;
        int sort = 350;
        int idx = 0;

        SxmDef[] defs = {
                // SXM2 / SXM4 (6 SKUs, slotType = "sxm2", minChassisU = 2)
                new SxmDef("gpu_vidia_p100_sxm2", "Vidia Tesla P100 16GB SXM2", "Vidia Tesla P100 16GB SXM2",
                        2, "sxm2", 2, 4, 8, 920L, 4_096L, 620, 28, 102, VIDIA_LIME, TRIM_STEEL, 1),
                new SxmDef("gpu_vidia_v100_16g_sxm2", "Vidia Tesla V100 16GB SXM2", "Vidia Tesla V100 16GB SXM2",
                        3, "sxm2", 2, 4, 12, 1_450L, 6_144L, 840, 33, 122, VIDIA_LIME, TRIM_SILVER, 2),
                new SxmDef("gpu_vidia_v100_32g_sxm2", "Vidia Tesla V100 32GB SXM2", "Vidia Tesla V100 32GB SXM2",
                        3, "sxm2", 2, 4, 14, 1_850L, 10_240L, 960, 36, 134, VIDIA_LIME, TRIM_GOLD, 2),
                new SxmDef("gpu_vidia_v100s_sxm2", "Vidia Tesla V100S 32GB SXM2", "Vidia Tesla V100S 32GB SXM2",
                        3, "sxm2", 2, 4, 16, 2_250L, 12_288L, 1_080, 38, 142, VIDIA_EMERALD, TRIM_GOLD, 2),
                new SxmDef("gpu_vidia_a100_40g_sxm4", "Vidia A100 40GB SXM4", "Vidia A100 40GB SXM4",
                        4, "sxm2", 2, 4, 22, 4_200L, 24_576L, 1_750, 46, 174, VIDIA_GREEN, TRIM_SILVER, 4),
                new SxmDef("gpu_vidia_a100_80g_sxm4", "Vidia A100 80GB SXM4", "Vidia A100 80GB SXM4",
                        4, "sxm2", 2, 4, 28, 5_600L, 40_960L, 2_100, 50, 196, VIDIA_GREEN, TRIM_GOLD, 4),

                // SXM5 / SXM6 / OAM (12 SKUs, slotType = "sxm5", minChassisU = 4)
                new SxmDef("gpu_vidia_h100_sxm5_80g", "Vidia H100 80GB SXM5", "Vidia H100 80GB SXM5",
                        5, "sxm5", 4, 5, 48, 16_800L, 131_072L, 3_650, 60, 252, VIDIA_TEAL, TRIM_SILVER, 4),
                new SxmDef("gpu_vidia_h200_sxm5_141g", "Vidia H200 141GB SXM5 HBM3e", "Vidia H200 141GB SXM5 HBM3e",
                        5, "sxm5", 4, 5, 56, 22_400L, 163_840L, 4_200, 64, 272, VIDIA_TEAL, TRIM_GOLD, 6),
                new SxmDef("gpu_vidia_b100_sxm6", "Vidia B100 192GB SXM6", "Vidia B100 192GB SXM6",
                        6, "sxm5", 4, 5, 60, 36_800L, 229_376L, 6_200, 70, 310, VIDIA_CYAN, TRIM_SLATE, 6),
                new SxmDef("gpu_vidia_b200_sxm6_192g", "Vidia B200 192GB SXM6", "Vidia B200 192GB SXM6",
                        6, "sxm5", 4, 5, 68, 54_400L, 278_528L, 7_900, 76, 348, VIDIA_CYAN, TRIM_GOLD, 8),
                new SxmDef("gpu_vidia_b300_sxm6_288g", "Vidia B300 Ultra 288GB SXM6", "Vidia B300 Ultra 288GB SXM6",
                        6, "sxm5", 4, 5, 84, 72_000L, 393_216L, 9_400, 84, 388, VIDIA_EMERALD, TRIM_GOLD, 8),
                new SxmDef("gpu_vidia_gh200_superchip", "Vidia GH200 Grace Hopper Superchip", "Vidia GH200 Grace Hopper Superchip",
                        5, "sxm5", 4, 5, 64, 28_800L, 196_608L, 4_900, 68, 290, VIDIA_CYAN, TRIM_SKY, 8),
                new SxmDef("gpu_vidia_gb200_superchip", "Vidia GB200 Grace Blackwell Superchip", "Vidia GB200 Grace Blackwell Superchip",
                        6, "sxm5", 4, 5, 96, 86_400L, 524_288L, 11_200, 92, 420, VIDIA_EMERALD, TRIM_SKY, 8),
                new SxmDef("gpu_mbc_mi250x_oam", "MBC Instinkt MI250X 128GB OAM", "MBC Instinkt MI250X 128GB OAM",
                        4, "sxm5", 4, 5, 20, 11_200L, 49_152L, 2_450, 52, 204, MBC_ORANGE, TRIM_GOLD, 4),
                new SxmDef("gpu_mbc_mi300x_oam", "MBC Instinkt MI300X 192GB OAM", "MBC Instinkt MI300X 192GB OAM",
                        5, "sxm5", 4, 5, 32, 25_600L, 131_072L, 3_850, 62, 260, MBC_CRIMSON, TRIM_GOLD, 6),
                new SxmDef("gpu_mbc_mi325x_oam", "MBC Instinkt MI325X 256GB OAM", "MBC Instinkt MI325X 256GB OAM",
                        5, "sxm5", 4, 5, 40, 34_400L, 196_608L, 4_650, 66, 284, MBC_MAGENTA, TRIM_SILVER, 6),
                new SxmDef("gpu_mbc_mi350x_oam", "MBC Instinkt MI350X 288GB OAM", "MBC Instinkt MI350X 288GB OAM",
                        6, "sxm5", 4, 5, 56, 64_000L, 327_680L, 7_200, 78, 346, MBC_ROSE, TRIM_SKY, 8),
                new SxmDef("gpu_mbc_mi355x_oam", "MBC Instinkt MI355X Ultra OAM", "MBC Instinkt MI355X Ultra OAM",
                        6, "sxm5", 4, 5, 72, 96_000L, 524_288L, 9_600, 88, 402, MBC_ROSE, TRIM_GOLD, 8)
        };

        for (SxmDef d : defs) {
            CatalogRecipeSpec recipe = (prevId == null)
                    ? CatalogRecipeSpec.of(
                            d.id, 1,
                            IngredientEntry.item(SXM_ANCHOR, 1),
                            IngredientEntry.item("beyondstorage:interposer_3d", 1),
                            IngredientEntry.item("minecraft:amethyst_shard", 1))
                    : CatalogRecipeSpec.of(
                            d.id, 1,
                            IngredientEntry.item("beyondstorage:" + prevId, 1),
                            IngredientEntry.item(SXM_EXTRA[(idx - 1) % SXM_EXTRA.length], 1),
                            IngredientEntry.item("minecraft:amethyst_shard", 1));

            out.add(CatalogSkuSpec.gpu(
                    d.id, sort++, d.enName, d.deName,
                    d.slotType, 1, d.minChassisU, 16, 0, SXM_TAG,
                    d.batch, d.gcuPerSec, d.maxNodes,
                    d.fePerTick, d.idleHu, d.loadHu,
                    new CatalogIconStyle(IconArchetype.GPU_SXM, d.tier, d.primary, d.secondary, d.formCode, d.chips, seed++),
                    recipe
            ));
            prevId = d.id;
            idx++;
        }
        return seed;
    }

    private record GpuDef(
            String id,
            String enName,
            String deName,
            int tier,
            int lanes,
            int batch,
            long gcuPerSec,
            long maxNodes,
            int fePerTick,
            int idleHu,
            int loadHu,
            int primary,
            int secondary,
            int chips
    ) {
    }

    private record SxmDef(
            String id,
            String enName,
            String deName,
            int tier,
            String slotType,
            int minChassisU,
            int formCode,
            int batch,
            long gcuPerSec,
            long maxNodes,
            int fePerTick,
            int idleHu,
            int loadHu,
            int primary,
            int secondary,
            int chips
    ) {
    }
}
