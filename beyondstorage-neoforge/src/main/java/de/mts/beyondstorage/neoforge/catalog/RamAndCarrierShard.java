package de.mts.beyondstorage.neoforge.catalog;

import de.mts.beyondstorage.neoforge.catalog.CatalogIconStyle.IconArchetype;
import de.mts.beyondstorage.neoforge.catalog.CatalogRecipeSpec.IngredientEntry;

import java.util.ArrayList;
import java.util.List;

/**
 * Catalog shard defining 56 ECC server memory modules (DDR1 through DDR5)
 * and 16 NVMe PCIe carrier cards for {@link CreativeTabId#MEMORY_STORAGE}.
 *
 * <p>Strictly FML-free: uses only immutable catalog specs and JDK types.</p>
 */
public final class RamAndCarrierShard {
    private static final String NS = "beyondstorage:";

    private static final String CERAMIC = NS + "ceramic_substrate";
    private static final String COPPER = NS + "copper_trace";
    private static final String GOLD = NS + "gold_trace";
    private static final String GRAPHITE = NS + "graphite_heatspreader";
    private static final String THERMAL = NS + "thermal_compound";
    private static final String OPTIC_BUS = NS + "optic_bus";
    private static final String INTERPOSER = NS + "interposer_3d";
    private static final String LOGIC_DIE = NS + "logic_die";
    private static final String MEMORY_DIE = NS + "memory_die";
    private static final String SWITCH_T2 = NS + "switch_fabric_t2";
    private static final String SWITCH_T3 = NS + "switch_fabric_t3";
    private static final String SWITCH_T4 = NS + "switch_fabric_t4";
    private static final String SWITCH_T5 = NS + "switch_fabric_t5";

    private static final String MC_QUARTZ = "minecraft:quartz";
    private static final String MC_IRON = "minecraft:iron_ingot";

    private RamAndCarrierShard() {
    }

    public static List<CatalogSkuSpec> build() {
        List<CatalogSkuSpec> skus = new ArrayList<>(72);
        addDdr1(skus);
        addDdr2(skus);
        addDdr3(skus);
        addDdr4(skus);
        addDdr5(skus);
        addNvmeCarriers(skus);
        return List.copyOf(skus);
    }

    // -------------------------------------------------------------------------
    // DDR1 (6 SKUs, T1, sort 2100..2105, seeds 4000..4005)
    // -------------------------------------------------------------------------
    private static void addDdr1(List<CatalogSkuSpec> out) {
        final int gen = 1;
        final int tier = 1;
        int seed = 4000;
        int idx = 0;

        String prev = "ram_ddr1_1g_ecc";
        out.add(dimm(prev, gen, idx++, tier,
                "1GB DDR1-266 ECC", "1GB DDR1-266 ECC",
                1_024L, 4, 2, 0x2E7D32, 0x81C784, 4, seed++,
                anchorRam(prev, gen)));

        out.add(dimm("ram_ddr1_2g_ecc", gen, idx++, tier,
                "2GB DDR1-333 ECC", "2GB DDR1-333 ECC",
                2_048L, 5, 2, 0x2E7D32, 0xA5D6A7, 6, seed++,
                chainRam("ram_ddr1_2g_ecc", prev, item(MEMORY_DIE, 1), item(COPPER, 1))));
        prev = "ram_ddr1_2g_ecc";

        out.add(dimm("ram_ddr1_4g_ecc", gen, idx++, tier,
                "4GB DDR1-400 ECC", "4GB DDR1-400 ECC",
                4_096L, 6, 3, 0x256D2A, 0xB89B3B, 8, seed++,
                chainRam("ram_ddr1_4g_ecc", prev, item(MEMORY_DIE, 1), item(COPPER, 2))));
        prev = "ram_ddr1_4g_ecc";

        out.add(dimm("ram_ddr1_4g_reg", gen, idx++, tier,
                "4GB DDR1-333 RDIMM ECC", "4GB DDR1-333 RDIMM ECC",
                4_096L, 7, 3, 0x256D2A, 0xC6A23A, 9, seed++,
                chainRam("ram_ddr1_4g_reg", prev, item(LOGIC_DIE, 1), item(CERAMIC, 1))));
        prev = "ram_ddr1_4g_reg";

        out.add(dimm("ram_ddr1_8g_reg", gen, idx++, tier,
                "8GB DDR1-400 RDIMM ECC", "8GB DDR1-400 RDIMM ECC",
                8_192L, 9, 4, 0x1E5E24, 0xD4B14A, 12, seed++,
                chainRam("ram_ddr1_8g_reg", prev, item(MEMORY_DIE, 2), item(GOLD, 1))));
        prev = "ram_ddr1_8g_reg";

        out.add(dimm("ram_ddr1_16g_quad_rank", gen, idx, tier,
                "16GB DDR1-400 Quad-Rank ECC", "16GB DDR1-400 Quad-Rank ECC",
                16_384L, 12, 5, 0x1A4E20, 0xE0C15A, 16, seed,
                chainRam("ram_ddr1_16g_quad_rank", prev, item(MEMORY_DIE, 2), item(GRAPHITE, 1), item(GOLD, 1))));
    }

    // -------------------------------------------------------------------------
    // DDR2 (8 SKUs, T2, sort 2200..2207, seeds 4006..4013)
    // -------------------------------------------------------------------------
    private static void addDdr2(List<CatalogSkuSpec> out) {
        final int gen = 2;
        final int tier = 2;
        int seed = 4006;
        int idx = 0;

        String prev = "ram_ddr2_2g_fbd";
        out.add(dimm(prev, gen, idx++, tier,
                "2GB DDR2-533 FB-DIMM", "2GB DDR2-533 FB-DIMM",
                2_048L, 6, 3, 0x163D28, 0x4FC3F7, 6, seed++,
                anchorRam(prev, gen)));

        out.add(dimm("ram_ddr2_4g_fbd", gen, idx++, tier,
                "4GB DDR2-667 FB-DIMM", "4GB DDR2-667 FB-DIMM",
                4_096L, 8, 3, 0x163D28, 0x29B6F6, 8, seed++,
                chainRam("ram_ddr2_4g_fbd", prev, item(MEMORY_DIE, 1), item(GRAPHITE, 1))));
        prev = "ram_ddr2_4g_fbd";

        out.add(dimm("ram_ddr2_8g_fbd", gen, idx++, tier,
                "8GB DDR2-800 FB-DIMM", "8GB DDR2-800 FB-DIMM",
                8_192L, 11, 4, 0x1A4730, 0x26C6DA, 9, seed++,
                chainRam("ram_ddr2_8g_fbd", prev, item(MEMORY_DIE, 2), item(GRAPHITE, 1))));
        prev = "ram_ddr2_8g_fbd";

        out.add(dimm("ram_ddr2_8g_reg", gen, idx++, tier,
                "8GB DDR2-667 RDIMM ECC", "8GB DDR2-667 RDIMM ECC",
                8_192L, 10, 4, 0x164E35, 0x66BB6A, 9, seed++,
                chainRam("ram_ddr2_8g_reg", prev, item(LOGIC_DIE, 1), item(COPPER, 2))));
        prev = "ram_ddr2_8g_reg";

        out.add(dimm("ram_ddr2_16g_reg", gen, idx++, tier,
                "16GB DDR2-800 RDIMM ECC", "16GB DDR2-800 RDIMM ECC",
                16_384L, 14, 5, 0x145238, 0x4DB6AC, 12, seed++,
                chainRam("ram_ddr2_16g_reg", prev, item(MEMORY_DIE, 2), item(GOLD, 1))));
        prev = "ram_ddr2_16g_reg";

        out.add(dimm("ram_ddr2_16g_low_volt", gen, idx++, tier,
                "16GB DDR2-667L LV-RDIMM", "16GB DDR2-667L LV-RDIMM",
                16_384L, 11, 4, 0x1B5E3F, 0x80CBC4, 12, seed++,
                chainRam("ram_ddr2_16g_low_volt", prev, item(LOGIC_DIE, 1), item(THERMAL, 1))));
        prev = "ram_ddr2_16g_low_volt";

        out.add(dimm("ram_ddr2_32g_quad_rank", gen, idx++, tier,
                "32GB DDR2-800 Quad-Rank ECC", "32GB DDR2-800 Quad-Rank ECC",
                32_768L, 18, 6, 0x123C2C, 0x26A69A, 16, seed++,
                chainRam("ram_ddr2_32g_quad_rank", prev, item(MEMORY_DIE, 3), item(CERAMIC, 1))));
        prev = "ram_ddr2_32g_quad_rank";

        out.add(dimm("ram_ddr2_32g_ecc_hi", gen, idx, tier,
                "32GB DDR2-800 High-Density ECC", "32GB DDR2-800 High-Density ECC",
                32_768L, 20, 6, 0x103526, 0x00ACC1, 18, seed,
                chainRam("ram_ddr2_32g_ecc_hi", prev, item(MEMORY_DIE, 3), item(GOLD, 1), item(GRAPHITE, 1))));
    }

    // -------------------------------------------------------------------------
    // DDR3 (12 SKUs, T3, sort 2300..2311, seeds 4014..4025)
    // -------------------------------------------------------------------------
    private static void addDdr3(List<CatalogSkuSpec> out) {
        final int gen = 3;
        final int tier = 3;
        int seed = 4014;
        int idx = 0;

        String prev = "ram_ddr3_4g_1333";
        out.add(dimm(prev, gen, idx++, tier,
                "4GB DDR3-1333 ECC RDIMM", "4GB DDR3-1333 ECC RDIMM",
                4_096L, 10, 3, 0x262D35, 0x90A4AE, 8, seed++,
                anchorRam(prev, gen)));

        out.add(dimm("ram_ddr3_8g_1333", gen, idx++, tier,
                "8GB DDR3-1333 ECC RDIMM", "8GB DDR3-1333 ECC RDIMM",
                8_192L, 12, 4, 0x262D35, 0x78909C, 8, seed++,
                chainRam("ram_ddr3_8g_1333", prev, item(MEMORY_DIE, 1), item(COPPER, 1))));
        prev = "ram_ddr3_8g_1333";

        out.add(dimm("ram_ddr3_8g_1600", gen, idx++, tier,
                "8GB DDR3-1600 ECC RDIMM", "8GB DDR3-1600 ECC RDIMM",
                8_192L, 14, 4, 0x232A33, 0x64B5F6, 9, seed++,
                chainRam("ram_ddr3_8g_1600", prev, item(MEMORY_DIE, 1), item(GOLD, 1))));
        prev = "ram_ddr3_8g_1600";

        out.add(dimm("ram_ddr3_16g_1333", gen, idx++, tier,
                "16GB DDR3-1333 ECC RDIMM", "16GB DDR3-1333 ECC RDIMM",
                16_384L, 16, 4, 0x222A32, 0x42A5F5, 9, seed++,
                chainRam("ram_ddr3_16g_1333", prev, item(MEMORY_DIE, 2), item(CERAMIC, 1))));
        prev = "ram_ddr3_16g_1333";

        out.add(dimm("ram_ddr3_16g_1600", gen, idx++, tier,
                "16GB DDR3-1600 ECC RDIMM", "16GB DDR3-1600 ECC RDIMM",
                16_384L, 18, 5, 0x202830, 0x2196F3, 12, seed++,
                chainRam("ram_ddr3_16g_1600", prev, item(MEMORY_DIE, 2), item(GOLD, 1))));
        prev = "ram_ddr3_16g_1600";

        out.add(dimm("ram_ddr3_16g_1866", gen, idx++, tier,
                "16GB DDR3-1866 ECC RDIMM", "16GB DDR3-1866 ECC RDIMM",
                16_384L, 20, 5, 0x1E262E, 0x1E88E5, 12, seed++,
                chainRam("ram_ddr3_16g_1866", prev, item(MEMORY_DIE, 2), item(GOLD, 1), item(GRAPHITE, 1))));
        prev = "ram_ddr3_16g_1866";

        out.add(dimm("ram_ddr3_32g_1333l", gen, idx++, tier,
                "32GB DDR3L-1333 ECC RDIMM", "32GB DDR3L-1333 ECC RDIMM",
                32_768L, 20, 5, 0x263238, 0x4FC3F7, 16, seed++,
                chainRam("ram_ddr3_32g_1333l", prev, item(MEMORY_DIE, 3), item(THERMAL, 1))));
        prev = "ram_ddr3_32g_1333l";

        out.add(dimm("ram_ddr3_32g_1600", gen, idx++, tier,
                "32GB DDR3-1600 ECC RDIMM", "32GB DDR3-1600 ECC RDIMM",
                32_768L, 24, 6, 0x1D252E, 0x29B6F6, 16, seed++,
                chainRam("ram_ddr3_32g_1600", prev, item(MEMORY_DIE, 3), item(GOLD, 1))));
        prev = "ram_ddr3_32g_1600";

        out.add(dimm("ram_ddr3_32g_1866", gen, idx++, tier,
                "32GB DDR3-1866 ECC RDIMM", "32GB DDR3-1866 ECC RDIMM",
                32_768L, 27, 6, 0x1A222B, 0x039BE5, 18, seed++,
                chainRam("ram_ddr3_32g_1866", prev, item(MEMORY_DIE, 3), item(GOLD, 1), item(GRAPHITE, 1))));
        prev = "ram_ddr3_32g_1866";

        out.add(dimm("ram_ddr3_64g_lrdimm_1333", gen, idx++, tier,
                "64GB DDR3-1333 LRDIMM", "64GB DDR3-1333 LRDIMM",
                65_536L, 30, 7, 0x1F2833, 0x80DEEA, 18, seed++,
                chainRam("ram_ddr3_64g_lrdimm_1333", prev, item(MEMORY_DIE, 4), item(LOGIC_DIE, 1))));
        prev = "ram_ddr3_64g_lrdimm_1333";

        out.add(dimm("ram_ddr3_64g_lrdimm_1600", gen, idx++, tier,
                "64GB DDR3-1600 LRDIMM", "64GB DDR3-1600 LRDIMM",
                65_536L, 34, 7, 0x1C2530, 0x26C6DA, 18, seed++,
                chainRam("ram_ddr3_64g_lrdimm_1600", prev, item(MEMORY_DIE, 4), item(GOLD, 1), item(LOGIC_DIE, 1))));
        prev = "ram_ddr3_64g_lrdimm_1600";

        out.add(dimm("ram_ddr3_64g_lrdimm_1866", gen, idx, tier,
                "64GB DDR3-1866 LRDIMM", "64GB DDR3-1866 LRDIMM",
                65_536L, 38, 8, 0x19212B, 0x00ACC1, 18, seed,
                chainRam("ram_ddr3_64g_lrdimm_1866", prev, item(MEMORY_DIE, 4), item(GOLD, 2), item(GRAPHITE, 1))));
    }

    // -------------------------------------------------------------------------
    // DDR4 (15 SKUs, T4, sort 2400..2414, seeds 4026..4040)
    // -------------------------------------------------------------------------
    private static void addDdr4(List<CatalogSkuSpec> out) {
        final int gen = 4;
        final int tier = 4;
        int seed = 4026;
        int idx = 0;

        String prev = "ram_ddr4_8g_2133";
        out.add(dimm(prev, gen, idx++, tier,
                "8GB DDR4-2133 ECC RDIMM", "8GB DDR4-2133 ECC RDIMM",
                8_192L, 18, 4, 0x2C3E50, 0x4DD0E1, 8, seed++,
                anchorRam(prev, gen)));

        out.add(dimm("ram_ddr4_16g_2400", gen, idx++, tier,
                "16GB DDR4-2400 ECC RDIMM", "16GB DDR4-2400 ECC RDIMM",
                16_384L, 22, 5, 0x2C3E50, 0x26C6DA, 8, seed++,
                chainRam("ram_ddr4_16g_2400", prev, item(MEMORY_DIE, 1), item(COPPER, 1))));
        prev = "ram_ddr4_16g_2400";

        out.add(dimm("ram_ddr4_16g_2666", gen, idx++, tier,
                "16GB DDR4-2666 ECC RDIMM", "16GB DDR4-2666 ECC RDIMM",
                16_384L, 24, 5, 0x2A3B4C, 0x00BCD4, 9, seed++,
                chainRam("ram_ddr4_16g_2666", prev, item(MEMORY_DIE, 1), item(GOLD, 1))));
        prev = "ram_ddr4_16g_2666";

        out.add(dimm("ram_ddr4_16g_2933", gen, idx++, tier,
                "16GB DDR4-2933 ECC RDIMM", "16GB DDR4-2933 ECC RDIMM",
                16_384L, 26, 5, 0x273848, 0x00ACC1, 9, seed++,
                chainRam("ram_ddr4_16g_2933", prev, item(MEMORY_DIE, 1), item(GOLD, 1), item(GRAPHITE, 1))));
        prev = "ram_ddr4_16g_2933";

        out.add(dimm("ram_ddr4_32g_2400", gen, idx++, tier,
                "32GB DDR4-2400 ECC RDIMM", "32GB DDR4-2400 ECC RDIMM",
                32_768L, 28, 6, 0x283747, 0x29B6F6, 12, seed++,
                chainRam("ram_ddr4_32g_2400", prev, item(MEMORY_DIE, 2), item(CERAMIC, 1))));
        prev = "ram_ddr4_32g_2400";

        out.add(dimm("ram_ddr4_32g_2666", gen, idx++, tier,
                "32GB DDR4-2666 ECC RDIMM", "32GB DDR4-2666 ECC RDIMM",
                32_768L, 30, 6, 0x263545, 0x03A9F4, 12, seed++,
                chainRam("ram_ddr4_32g_2666", prev, item(MEMORY_DIE, 2), item(GOLD, 1))));
        prev = "ram_ddr4_32g_2666";

        out.add(dimm("ram_ddr4_32g_2933", gen, idx++, tier,
                "32GB DDR4-2933 ECC RDIMM", "32GB DDR4-2933 ECC RDIMM",
                32_768L, 33, 6, 0x233140, 0x039BE5, 16, seed++,
                chainRam("ram_ddr4_32g_2933", prev, item(MEMORY_DIE, 2), item(GOLD, 1), item(THERMAL, 1))));
        prev = "ram_ddr4_32g_2933";

        out.add(dimm("ram_ddr4_32g_3200", gen, idx++, tier,
                "32GB DDR4-3200 ECC RDIMM", "32GB DDR4-3200 ECC RDIMM",
                32_768L, 36, 7, 0x212F3C, 0x00E5FF, 16, seed++,
                chainRam("ram_ddr4_32g_3200", prev, item(MEMORY_DIE, 2), item(GOLD, 1), item(GRAPHITE, 1))));
        prev = "ram_ddr4_32g_3200";

        out.add(dimm("ram_ddr4_64g_2666", gen, idx++, tier,
                "64GB DDR4-2666 ECC RDIMM", "64GB DDR4-2666 ECC RDIMM",
                65_536L, 38, 7, 0x1F2D3A, 0x4FC3F7, 16, seed++,
                chainRam("ram_ddr4_64g_2666", prev, item(MEMORY_DIE, 3), item(LOGIC_DIE, 1))));
        prev = "ram_ddr4_64g_2666";

        out.add(dimm("ram_ddr4_64g_2933", gen, idx++, tier,
                "64GB DDR4-2933 ECC RDIMM", "64GB DDR4-2933 ECC RDIMM",
                65_536L, 42, 7, 0x1D2A36, 0x26C6DA, 18, seed++,
                chainRam("ram_ddr4_64g_2933", prev, item(MEMORY_DIE, 3), item(GOLD, 1), item(LOGIC_DIE, 1))));
        prev = "ram_ddr4_64g_2933";

        out.add(dimm("ram_ddr4_64g_3200", gen, idx++, tier,
                "64GB DDR4-3200 ECC RDIMM", "64GB DDR4-3200 ECC RDIMM",
                65_536L, 46, 8, 0x1B2733, 0x00B8D4, 18, seed++,
                chainRam("ram_ddr4_64g_3200", prev, item(MEMORY_DIE, 3), item(GOLD, 1), item(GRAPHITE, 1))));
        prev = "ram_ddr4_64g_3200";

        out.add(dimm("ram_ddr4_128g_lrdimm_2666", gen, idx++, tier,
                "128GB DDR4-2666 LRDIMM", "128GB DDR4-2666 LRDIMM",
                131_072L, 52, 8, 0x222F3E, 0x64FFDA, 18, seed++,
                chainRam("ram_ddr4_128g_lrdimm_2666", prev, item(MEMORY_DIE, 4), item(LOGIC_DIE, 1))));
        prev = "ram_ddr4_128g_lrdimm_2666";

        out.add(dimm("ram_ddr4_128g_lrdimm_2933", gen, idx++, tier,
                "128GB DDR4-2933 LRDIMM", "128GB DDR4-2933 LRDIMM",
                131_072L, 56, 9, 0x1E2B38, 0x1DE9B6, 18, seed++,
                chainRam("ram_ddr4_128g_lrdimm_2933", prev, item(MEMORY_DIE, 4), item(GOLD, 1), item(GRAPHITE, 1))));
        prev = "ram_ddr4_128g_lrdimm_2933";

        out.add(dimm("ram_ddr4_128g_3ds_3200", gen, idx++, tier,
                "128GB DDR4-3200 3DS RDIMM", "128GB DDR4-3200 3DS RDIMM",
                131_072L, 62, 9, 0x1A2530, 0x00BFA5, 18, seed++,
                chainRam("ram_ddr4_128g_3ds_3200", prev, item(MEMORY_DIE, 3), item(INTERPOSER, 1), item(GOLD, 1))));
        prev = "ram_ddr4_128g_3ds_3200";

        out.add(dimm("ram_ddr4_256g_3ds_3200", gen, idx, tier,
                "256GB DDR4-3200 3DS LRDIMM", "256GB DDR4-3200 3DS LRDIMM",
                262_144L, 80, 11, 0x16202B, 0x69F0AE, 18, seed,
                chainRam("ram_ddr4_256g_3ds_3200", prev, item(MEMORY_DIE, 4), item(INTERPOSER, 2), item(GRAPHITE, 1))));
    }

    // -------------------------------------------------------------------------
    // DDR5 (15 SKUs, T5/T6, sort 2500..2514, seeds 4041..4055)
    // -------------------------------------------------------------------------
    private static void addDdr5(List<CatalogSkuSpec> out) {
        final int gen = 5;
        int seed = 4041;
        int idx = 0;

        String prev = "ram_ddr5_16g_4800";
        out.add(dimm(prev, gen, idx++, 5,
                "16GB DDR5-4800 ECC RDIMM", "16GB DDR5-4800 ECC RDIMM",
                16_384L, 36, 6, 0x1A1F28, 0xB39DDB, 8, seed++,
                anchorRam(prev, gen)));

        out.add(dimm("ram_ddr5_32g_4800", gen, idx++, 5,
                "32GB DDR5-4800 ECC RDIMM", "32GB DDR5-4800 ECC RDIMM",
                32_768L, 42, 7, 0x1A1F28, 0x9575CD, 9, seed++,
                chainRam("ram_ddr5_32g_4800", prev, item(MEMORY_DIE, 1), item(GOLD, 1))));
        prev = "ram_ddr5_32g_4800";

        out.add(dimm("ram_ddr5_32g_5600", gen, idx++, 5,
                "32GB DDR5-5600 ECC RDIMM", "32GB DDR5-5600 ECC RDIMM",
                32_768L, 46, 7, 0x191E27, 0x7E57C2, 9, seed++,
                chainRam("ram_ddr5_32g_5600", prev, item(MEMORY_DIE, 1), item(GOLD, 1), item(GRAPHITE, 1))));
        prev = "ram_ddr5_32g_5600";

        out.add(dimm("ram_ddr5_32g_6400", gen, idx++, 5,
                "32GB DDR5-6400 ECC RDIMM", "32GB DDR5-6400 ECC RDIMM",
                32_768L, 50, 8, 0x181D26, 0xAB47BC, 12, seed++,
                chainRam("ram_ddr5_32g_6400", prev, item(MEMORY_DIE, 1), item(OPTIC_BUS, 1))));
        prev = "ram_ddr5_32g_6400";

        out.add(dimm("ram_ddr5_64g_4800", gen, idx++, 5,
                "64GB DDR5-4800 ECC RDIMM", "64GB DDR5-4800 ECC RDIMM",
                65_536L, 52, 8, 0x171C25, 0x9C27B0, 12, seed++,
                chainRam("ram_ddr5_64g_4800", prev, item(MEMORY_DIE, 2), item(CERAMIC, 1))));
        prev = "ram_ddr5_64g_4800";

        out.add(dimm("ram_ddr5_64g_5600", gen, idx++, 5,
                "64GB DDR5-5600 ECC RDIMM", "64GB DDR5-5600 ECC RDIMM",
                65_536L, 56, 8, 0x161B24, 0x8E24AA, 16, seed++,
                chainRam("ram_ddr5_64g_5600", prev, item(MEMORY_DIE, 2), item(GOLD, 1))));
        prev = "ram_ddr5_64g_5600";

        out.add(dimm("ram_ddr5_64g_6400", gen, idx++, 5,
                "64GB DDR5-6400 ECC RDIMM", "64GB DDR5-6400 ECC RDIMM",
                65_536L, 62, 9, 0x151A23, 0xBA68C8, 16, seed++,
                chainRam("ram_ddr5_64g_6400", prev, item(MEMORY_DIE, 2), item(GOLD, 1), item(OPTIC_BUS, 1))));
        prev = "ram_ddr5_64g_6400";

        out.add(dimm("ram_ddr5_96g_5600", gen, idx++, 5,
                "96GB DDR5-5600 ECC RDIMM", "96GB DDR5-5600 ECC RDIMM",
                98_304L, 66, 9, 0x181C26, 0xCE93D8, 16, seed++,
                chainRam("ram_ddr5_96g_5600", prev, item(MEMORY_DIE, 3), item(LOGIC_DIE, 1))));
        prev = "ram_ddr5_96g_5600";

        out.add(dimm("ram_ddr5_96g_6400", gen, idx++, 5,
                "96GB DDR5-6400 ECC RDIMM", "96GB DDR5-6400 ECC RDIMM",
                98_304L, 72, 10, 0x171B24, 0xEA80FC, 18, seed++,
                chainRam("ram_ddr5_96g_6400", prev, item(MEMORY_DIE, 3), item(GOLD, 1), item(THERMAL, 1))));
        prev = "ram_ddr5_96g_6400";

        out.add(dimm("ram_ddr5_128g_4800", gen, idx++, 5,
                "128GB DDR5-4800 ECC RDIMM", "128GB DDR5-4800 ECC RDIMM",
                131_072L, 70, 10, 0x151922, 0xD1C4E9, 18, seed++,
                chainRam("ram_ddr5_128g_4800", prev, item(MEMORY_DIE, 4), item(CERAMIC, 1))));
        prev = "ram_ddr5_128g_4800";

        out.add(dimm("ram_ddr5_128g_5600", gen, idx++, 5,
                "128GB DDR5-5600 ECC RDIMM", "128GB DDR5-5600 ECC RDIMM",
                131_072L, 76, 10, 0x141821, 0xE040FB, 18, seed++,
                chainRam("ram_ddr5_128g_5600", prev, item(MEMORY_DIE, 4), item(GOLD, 1), item(GRAPHITE, 1))));
        prev = "ram_ddr5_128g_5600";

        out.add(dimm("ram_ddr5_128g_3ds_6400", gen, idx++, 6,
                "128GB DDR5-6400 3DS RDIMM", "128GB DDR5-6400 3DS RDIMM",
                131_072L, 86, 11, 0x1C1726, 0xF48FB1, 18, seed++,
                chainRam("ram_ddr5_128g_3ds_6400", prev, item(MEMORY_DIE, 3), item(INTERPOSER, 1), item(OPTIC_BUS, 1))));
        prev = "ram_ddr5_128g_3ds_6400";

        out.add(dimm("ram_ddr5_256g_3ds_5600", gen, idx++, 6,
                "256GB DDR5-5600 3DS RDIMM", "256GB DDR5-5600 3DS RDIMM",
                262_144L, 98, 12, 0x1E1728, 0xF06292, 18, seed++,
                chainRam("ram_ddr5_256g_3ds_5600", prev, item(MEMORY_DIE, 4), item(INTERPOSER, 2), item(GRAPHITE, 1))));
        prev = "ram_ddr5_256g_3ds_5600";

        out.add(dimm("ram_ddr5_256g_mcrdimm_8800", gen, idx++, 6,
                "256GB DDR5-8800 MCR-DIMM", "256GB DDR5-8800 MCR-DIMM",
                262_144L, 120, 14, 0x211820, 0xF5B041, 18, seed++,
                chainRam("ram_ddr5_256g_mcrdimm_8800", prev, item(MEMORY_DIE, 3), item(INTERPOSER, 2), item(OPTIC_BUS, 2))));
        prev = "ram_ddr5_256g_mcrdimm_8800";

        out.add(dimm("ram_ddr5_512g_mcrdimm_8800", gen, idx, 6,
                "512GB DDR5-8800 MCR-DIMM", "512GB DDR5-8800 MCR-DIMM",
                524_288L, 160, 18, 0x241920, 0xFFD54F, 18, seed,
                chainRam("ram_ddr5_512g_mcrdimm_8800", prev, item(MEMORY_DIE, 4), item(INTERPOSER, 2), item(OPTIC_BUS, 2))));
    }

    // -------------------------------------------------------------------------
    // NVMe Carrier Cards (16 SKUs, sort 4000..4015, seeds 4100..4115)
    // -------------------------------------------------------------------------
    private static void addNvmeCarriers(List<CatalogSkuSpec> out) {
        int seed = 4100;
        int idx = 0;

        // Anchor recipe verified distinct from all existing ModRecipeProvider recipes.
        String prev = "nvme_carrier_dual_m2_lp";
        out.add(carrier(prev, idx++,
                "Dual M.2 NVMe Carrier (LP x8)", "Dual-M.2-NVMe-Carrier (LP x8)",
                "pcie_lp", 8, 2, 35, 12, 16, 2, 0x2B3440, 0x78909C, 1, seed++,
                CatalogRecipeSpec.of(NS + prev, 1,
                        item(LOGIC_DIE, 2), item(CERAMIC, 2), item(COPPER, 2), item(MC_QUARTZ, 1))));

        out.add(carrier("nvme_carrier_dual_m2_fh", idx++,
                "Dual M.2 NVMe Carrier (FH x8)", "Dual-M.2-NVMe-Carrier (FH x8)",
                "pcie_fh", 8, 2, 40, 14, 18, 2, 0x2B3440, 0x90A4AE, 2, seed++,
                chainCarrier("nvme_carrier_dual_m2_fh", prev, item(MC_IRON, 2), item(COPPER, 1))));
        prev = "nvme_carrier_dual_m2_fh";

        out.add(carrier("nvme_carrier_quad_m2_lp", idx++,
                "Quad M.2 NVMe Carrier (LP x16)", "Quad-M.2-NVMe-Carrier (LP x16)",
                "pcie_lp", 16, 4, 70, 22, 28, 3, 0x26323D, 0x4FC3F7, 1, seed++,
                chainCarrier("nvme_carrier_quad_m2_lp", prev, item(MEMORY_DIE, 2), item(GOLD, 1))));
        prev = "nvme_carrier_quad_m2_lp";

        out.add(carrier("nvme_carrier_quad_m2_fh", idx++,
                "Quad M.2 NVMe Carrier (FH x16)", "Quad-M.2-NVMe-Carrier (FH x16)",
                "pcie_fh", 16, 4, 75, 24, 30, 3, 0x26323D, 0x29B6F6, 2, seed++,
                chainCarrier("nvme_carrier_quad_m2_fh", prev, item(GRAPHITE, 1), item(GOLD, 1), item(MC_IRON, 1))));
        prev = "nvme_carrier_quad_m2_fh";

        out.add(carrier("nvme_carrier_quad_m2_gen5_fh", idx++,
                "Quad M.2 Gen5 NVMe Carrier (FH x16)", "Quad-M.2-Gen5-NVMe-Carrier (FH x16)",
                "pcie_fh", 16, 4, 115, 34, 46, 5, 0x1E2631, 0xBA68C8, 2, seed++,
                chainCarrier("nvme_carrier_quad_m2_gen5_fh", prev, item(OPTIC_BUS, 1), item(INTERPOSER, 1), item(GRAPHITE, 1))));
        prev = "nvme_carrier_quad_m2_gen5_fh";

        out.add(carrier("nvme_carrier_quad_u2_fh", idx++,
                "Quad U.2 NVMe Carrier (FH x16)", "Quad-U.2-NVMe-Carrier (FH x16)",
                "pcie_fh", 16, 4, 95, 28, 38, 4, 0x25303C, 0x26C6DA, 2, seed++,
                chainCarrier("nvme_carrier_quad_u2_fh", prev, item(CERAMIC, 2), item(GOLD, 1), item(SWITCH_T2, 1))));
        prev = "nvme_carrier_quad_u2_fh";

        out.add(carrier("nvme_carrier_octa_m2_fh", idx++,
                "Octa M.2 NVMe Carrier (FH x16)", "Octa-M.2-NVMe-Carrier (FH x16)",
                "pcie_fh", 16, 8, 155, 44, 58, 4, 0x202A36, 0x00BCD4, 2, seed++,
                chainCarrier("nvme_carrier_octa_m2_fh", prev, item(MEMORY_DIE, 2), item(SWITCH_T3, 1), item(GRAPHITE, 1))));
        prev = "nvme_carrier_octa_m2_fh";

        out.add(carrier("nvme_carrier_octa_m2_gen5_fh", idx++,
                "Octa M.2 Gen5 NVMe Carrier (FH x16)", "Octa-M.2-Gen5-NVMe-Carrier (FH x16)",
                "pcie_fh", 16, 8, 220, 56, 76, 6, 0x1A202A, 0xE040FB, 2, seed++,
                chainCarrier("nvme_carrier_octa_m2_gen5_fh", prev, item(OPTIC_BUS, 2), item(INTERPOSER, 1), item(THERMAL, 1))));
        prev = "nvme_carrier_octa_m2_gen5_fh";

        out.add(carrier("nvme_carrier_octa_e1s_fh", idx++,
                "Octa E1.S EDSFF Carrier (FH x16)", "Octa-E1.S-EDSFF-Carrier (FH x16)",
                "pcie_fh", 16, 8, 185, 48, 66, 5, 0x1D2530, 0x9575CD, 2, seed++,
                chainCarrier("nvme_carrier_octa_e1s_fh", prev, item(SWITCH_T4, 1), item(GRAPHITE, 2))));
        prev = "nvme_carrier_octa_e1s_fh";

        out.add(carrier("nvme_carrier_12x_m2_plx_fh", idx++,
                "12x M.2 PLX-Switched Carrier (FH x16)", "12x-M.2-PLX-Carrier (FH x16)",
                "pcie_fh", 16, 12, 240, 64, 86, 5, 0x1B222C, 0xAB47BC, 2, seed++,
                chainCarrier("nvme_carrier_12x_m2_plx_fh", prev, item(SWITCH_T4, 1), item(LOGIC_DIE, 2), item(GOLD, 1))));
        prev = "nvme_carrier_12x_m2_plx_fh";

        out.add(carrier("nvme_carrier_16x_m2_plx_fh", idx++,
                "16x M.2 PLX-Switched Carrier (FH x16)", "16x-M.2-PLX-Carrier (FH x16)",
                "pcie_fh", 16, 16, 320, 82, 112, 6, 0x181E27, 0xF5B041, 2, seed++,
                chainCarrier("nvme_carrier_16x_m2_plx_fh", prev, item(SWITCH_T5, 1), item(INTERPOSER, 2), item(OPTIC_BUS, 1))));
        prev = "nvme_carrier_16x_m2_plx_fh";

        out.add(carrier("nvme_carrier_quad_edsff_lp", idx++,
                "Quad EDSFF NVMe Carrier (LP x16)", "Quad-EDSFF-NVMe-Carrier (LP x16)",
                "pcie_lp", 16, 4, 90, 26, 36, 4, 0x22303C, 0x26A69A, 1, seed++,
                chainCarrier("nvme_carrier_quad_edsff_lp", prev, item(CERAMIC, 1), item(COPPER, 2))));
        prev = "nvme_carrier_quad_edsff_lp";

        out.add(carrier("nvme_carrier_dual_u3_lp", idx++,
                "Dual U.3 NVMe Carrier (LP x8)", "Dual-U.3-NVMe-Carrier (LP x8)",
                "pcie_lp", 8, 2, 50, 16, 22, 3, 0x24313D, 0x66BB6A, 1, seed++,
                chainCarrier("nvme_carrier_dual_u3_lp", prev, item(MC_IRON, 1), item(LOGIC_DIE, 1))));
        prev = "nvme_carrier_dual_u3_lp";

        out.add(carrier("nvme_carrier_quad_u3_fh", idx++,
                "Quad U.3 NVMe Carrier (FH x16)", "Quad-U.3-NVMe-Carrier (FH x16)",
                "pcie_fh", 16, 4, 100, 30, 40, 4, 0x232F3B, 0x00ACC1, 2, seed++,
                chainCarrier("nvme_carrier_quad_u3_fh", prev, item(GOLD, 1), item(SWITCH_T3, 1))));
        prev = "nvme_carrier_quad_u3_fh";

        out.add(carrier("nvme_carrier_octa_e3s_fh", idx++,
                "Octa E3.S EDSFF Carrier (FH x16)", "Octa-E3.S-EDSFF-Carrier (FH x16)",
                "pcie_fh", 16, 8, 195, 52, 70, 5, 0x1B232D, 0xCE93D8, 2, seed++,
                chainCarrier("nvme_carrier_octa_e3s_fh", prev, item(SWITCH_T4, 1), item(OPTIC_BUS, 1), item(THERMAL, 1))));
        prev = "nvme_carrier_octa_e3s_fh";

        out.add(carrier("nvme_carrier_16x_e1s_fh", idx,
                "16x E1.S EDSFF Carrier (FH x16)", "16x-E1.S-EDSFF-Carrier (FH x16)",
                "pcie_fh", 16, 16, 340, 86, 118, 6, 0x161B23, 0xFFD54F, 2, seed,
                chainCarrier("nvme_carrier_16x_e1s_fh", prev, item(SWITCH_T5, 1), item(INTERPOSER, 2), item(OPTIC_BUS, 2))));
    }

    // -------------------------------------------------------------------------
    // Local helpers
    // -------------------------------------------------------------------------
    private static CatalogSkuSpec dimm(
            String id,
            int ddrGen,
            int idx,
            int tier,
            String enName,
            String deName,
            long capacityMb,
            int fePerTick,
            int heatHu,
            int primaryRgb,
            int secondaryRgb,
            int chipCount,
            int variantSeed,
            CatalogRecipeSpec recipe
    ) {
        return CatalogSkuSpec.ram(
                id,
                2000 + ddrGen * 100 + idx,
                enName,
                deName,
                "ddr" + ddrGen,
                tier,
                capacityMb,
                fePerTick,
                heatHu,
                new CatalogIconStyle(IconArchetype.RAM_DIMM, tier, primaryRgb, secondaryRgb, ddrGen, chipCount, variantSeed),
                recipe
        );
    }

    private static CatalogSkuSpec carrier(
            String id,
            int idx,
            String enName,
            String deName,
            String slotType,
            int lanesRequired,
            int bays,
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
        return CatalogSkuSpec.nvmeCarrier(
                id,
                4000 + idx,
                enName,
                deName,
                slotType,
                lanesRequired,
                bays,
                fePerTick,
                idleHeatHu,
                loadHeatHu,
                new CatalogIconStyle(IconArchetype.NVME_CARRIER, tier, primaryRgb, secondaryRgb, formFactorCode, bays, variantSeed),
                recipe
        );
    }

    private static CatalogRecipeSpec anchorRam(String outId, int ddrGen) {
        return CatalogRecipeSpec.of(
                NS + outId,
                1,
                item(NS + "ram_ddr" + ddrGen, 1),
                item(CERAMIC, 1),
                item(COPPER, 1)
        );
    }

    private static CatalogRecipeSpec chainRam(String outId, String prevId, IngredientEntry... extras) {
        List<IngredientEntry> entries = new ArrayList<>(1 + extras.length);
        entries.add(item(NS + prevId, 1));
        for (IngredientEntry extra : extras) {
            entries.add(extra);
        }
        return new CatalogRecipeSpec(NS + outId, 1, entries);
    }

    private static CatalogRecipeSpec chainCarrier(String outId, String prevId, IngredientEntry... extras) {
        return chainRam(outId, prevId, extras);
    }

    private static IngredientEntry item(String id, int count) {
        return IngredientEntry.item(id, count);
    }
}
