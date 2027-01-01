package de.mts.beyondstorage.neoforge.catalog;

import de.mts.beyondstorage.core.controlplane.PortMediaKind;
import de.mts.beyondstorage.neoforge.catalog.CatalogIconStyle.IconArchetype;
import de.mts.beyondstorage.neoforge.catalog.CatalogRecipeSpec.IngredientEntry;
import de.mts.beyondstorage.neoforge.fabric.SwitchLinkCatalog.SwitchBrand;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * FML-free catalog shard adding 100 branded enterprise switches and Layer 3 core routers across
 * seven fantasy vendors: NetVear (20), UniFlux (22), Arubix (20), HPEon (18), Ciscore (11),
 * Aristix (7), and Junipex (2).
 *
 * <p>Uses strictly unique {@link CatalogIconStyle#variantSeed()} values in {@code 8000..8099},
 * {@link CreativeTabId#NETWORKING} sort orders {@code 2000..2099}, and brand-chained control-plane
 * recipes guaranteeing {@code totalSlots() <= 9} and globally distinct ingredient multisets.</p>
 */
public final class EnterpriseSwitchCatalogShard {
    private static final String MOD = "beyondstorage:";
    private static final String MC = "minecraft:";

    private static final int MBPS_1G = 1_000;
    private static final int MBPS_2_5G = 2_500;
    private static final int MBPS_10G = 10_000;
    private static final int MBPS_25G = 25_000;
    private static final int MBPS_40G = 40_000;
    private static final int MBPS_100G = 100_000;
    private static final int MBPS_200G = 200_000;
    private static final int MBPS_400G = 400_000;
    private static final int MBPS_800G = 800_000;

    private static final PortMediaKind RJ45 = PortMediaKind.RJ45_COPPER;
    private static final PortMediaKind SFP = PortMediaKind.SFP_OPTICAL_OR_DAC;
    private static final PortMediaKind QSFP = PortMediaKind.QSFP_HIGH_SPEED;

    private static final String[] TIER_RAM_TAG = {
            MOD + "ram/ddr3", // T1
            MOD + "ram/ddr4", // T2
            MOD + "ram/ddr4", // T3
            MOD + "ram/ddr5", // T4
            MOD + "ram/ddr5", // T5
            MOD + "ram/ddr5"  // T6
    };

    private static final String[] TIER_TRANSCEIVER = {
            MOD + "transceiver_sfp_1g",
            MOD + "transceiver_sfp_plus_10g",
            MOD + "transceiver_sfp28_25g",
            MOD + "transceiver_qsfp28_100g",
            MOD + "transceiver_qsfp_dd_400g",
            MOD + "transceiver_osfp_800g"
    };

    private EnterpriseSwitchCatalogShard() {
    }

    /**
     * Returns all 100 branded enterprise switch and Layer 3 core router SKUs.
     */
    public static List<CatalogSkuSpec> build() {
        List<CatalogSkuSpec> skus = new ArrayList<>(100);
        BuilderState state = new BuilderState(skus, 8000, 2000);

        addNetVear(state);
        addUniFlux(state);
        addArubix(state);
        addHpeon(state);
        addCiscoreAristixJunipex(state);

        if (skus.size() != 100) {
            throw new IllegalStateException("EnterpriseSwitchCatalogShard must define exactly 100 SKUs, got " + skus.size());
        }
        verifyInternalInvariants(skus);
        return List.copyOf(skus);
    }

    // -------------------------------------------------------------------------
    // NetVear (20)
    // -------------------------------------------------------------------------
    private static void addNetVear(BuilderState s) {
        s.startBrand(SwitchBrand.NETVEAR, 0x1F5673, 0x4FC3F7, MC + "cyan_dye");
        s.sw("sw_netvear_pg104_4p_1g", "NetVear PG104 4P 1G", "NetVear PG104 4P 1G", 1, false, 1, 4, RJ45, MBPS_1G, 0, RJ45, MBPS_1G, 0L);
        s.sw("sw_netvear_pg105_5p_1g", "NetVear PG105 5P 1G", "NetVear PG105 5P 1G", 1, false, 1, 5, RJ45, MBPS_1G, 0, RJ45, MBPS_1G, 0L);
        s.sw("sw_netvear_pg108_8p_1g", "NetVear PG108 8P 1G", "NetVear PG108 8P 1G", 1, false, 1, 8, RJ45, MBPS_1G, 0, RJ45, MBPS_1G, 0L);
        s.sw("sw_netvear_pg108p_8p_1g_poe", "NetVear PG108P 8P 1G PoE", "NetVear PG108P 8P 1G PoE", 1, false, 1, 8, RJ45, MBPS_1G, 0, RJ45, MBPS_1G, 120L);
        s.sw("sw_netvear_pg116_16p_1g", "NetVear PG116 16P 1G", "NetVear PG116 16P 1G", 1, false, 1, 16, RJ45, MBPS_1G, 0, RJ45, MBPS_1G, 0L);
        s.sw("sw_netvear_pg116p_16p_1g_poe", "NetVear PG116P 16P 1G PoE", "NetVear PG116P 16P 1G PoE", 1, false, 1, 16, RJ45, MBPS_1G, 0, RJ45, MBPS_1G, 240L);
        s.sw("sw_netvear_ms505_5p_2_5g", "NetVear MS505 5P 2.5G", "NetVear MS505 5P 2.5G", 1, false, 1, 5, RJ45, MBPS_2_5G, 0, RJ45, MBPS_2_5G, 0L);
        s.sw("sw_netvear_ms508_8p_2_5g", "NetVear MS508 8P 2.5G", "NetVear MS508 8P 2.5G", 1, false, 1, 8, RJ45, MBPS_2_5G, 0, RJ45, MBPS_2_5G, 0L);
        s.sw("sw_netvear_ms508up_8p_2_5g_poe", "NetVear MS508UP 8P 2.5G PoE", "NetVear MS508UP 8P 2.5G PoE", 2, false, 1, 8, RJ45, MBPS_2_5G, 2, SFP, MBPS_10G, 240L);
        s.sw("sw_netvear_ms516_16p_2_5g", "NetVear MS516 16P 2.5G", "NetVear MS516 16P 2.5G", 2, false, 1, 16, RJ45, MBPS_2_5G, 2, SFP, MBPS_10G, 0L);
        s.sw("sw_netvear_m4250_10g2xf_poe", "NetVear M4250-10G2XF PoE", "NetVear M4250-10G2XF PoE", 2, false, 1, 8, RJ45, MBPS_1G, 2, SFP, MBPS_10G, 120L);
        s.sw("sw_netvear_m4250_26g4xf_poe", "NetVear M4250-26G4XF PoE", "NetVear M4250-26G4XF PoE", 2, false, 1, 24, RJ45, MBPS_1G, 4, SFP, MBPS_10G, 360L);
        s.sw("sw_netvear_m4300_12x12f_10g", "NetVear M4300-12X12F 10G", "NetVear M4300-12X12F 10G", 2, false, 1, 12, RJ45, MBPS_10G, 12, SFP, MBPS_10G, 0L);
        s.sw("sw_netvear_m4300_24x_10g", "NetVear M4300-24X 10G/25G", "NetVear M4300-24X 10G/25G", 2, false, 1, 24, RJ45, MBPS_10G, 4, SFP, MBPS_25G, 0L);
        s.sw("sw_netvear_m4300_48x_10g", "NetVear M4300-48X 10G/100G", "NetVear M4300-48X 10G/100G", 2, false, 1, 48, RJ45, MBPS_10G, 4, QSFP, MBPS_100G, 0L);
        s.sw("sw_netvear_m4350_24g4xf_poe", "NetVear M4350-24G4XF PoE", "NetVear M4350-24G4XF PoE", 2, false, 1, 24, RJ45, MBPS_1G, 4, SFP, MBPS_10G, 480L);
        s.sw("sw_netvear_m4350_24x4v_25g", "NetVear M4350-24X4V 10G/25G", "NetVear M4350-24X4V 10G/25G", 3, false, 1, 24, RJ45, MBPS_10G, 4, SFP, MBPS_25G, 0L);
        s.sw("sw_netvear_m4350_44m4x4v_poe", "NetVear M4350-44M4X4V PoE", "NetVear M4350-44M4X4V PoE", 3, false, 1, 44, RJ45, MBPS_2_5G, 4, SFP, MBPS_25G, 720L);
        s.sw("sw_netvear_m4500_32c_100g", "NetVear M4500-32C 100G", "NetVear M4500-32C 100G", 4, true, 1, 32, QSFP, MBPS_100G, 0, QSFP, MBPS_100G, 0L);
        s.sw("sw_netvear_m4500_48xf8c_100g", "NetVear M4500-48XF8C 10G/100G", "NetVear M4500-48XF8C 10G/100G", 4, false, 1, 48, SFP, MBPS_10G, 8, QSFP, MBPS_100G, 0L);
    }

    // -------------------------------------------------------------------------
    // UniFlux (22)
    // -------------------------------------------------------------------------
    private static void addUniFlux(BuilderState s) {
        s.startBrand(SwitchBrand.UNIFLUX, 0x2563EB, 0x93C5FD, MC + "light_blue_dye");
        s.sw("sw_uniflux_flex_mini_5p_1g", "UniFlux Flex Mini 5P 1G", "UniFlux Flex Mini 5P 1G", 1, false, 1, 5, RJ45, MBPS_1G, 0, RJ45, MBPS_1G, 0L);
        s.sw("sw_uniflux_flex_2_5g_5p", "UniFlux Flex 2.5G 5P", "UniFlux Flex 2.5G 5P", 1, false, 1, 5, RJ45, MBPS_2_5G, 0, RJ45, MBPS_2_5G, 0L);
        s.sw("sw_uniflux_lite_8_poe", "UniFlux Lite 8 PoE", "UniFlux Lite 8 PoE", 1, false, 1, 8, RJ45, MBPS_1G, 0, RJ45, MBPS_1G, 120L);
        s.sw("sw_uniflux_ultra_8p_poe", "UniFlux Ultra 8P PoE", "UniFlux Ultra 8P PoE", 1, false, 1, 8, RJ45, MBPS_1G, 0, RJ45, MBPS_1G, 210L);
        s.sw("sw_uniflux_lite_16_poe", "UniFlux Lite 16 PoE", "UniFlux Lite 16 PoE", 1, false, 1, 16, RJ45, MBPS_1G, 0, RJ45, MBPS_1G, 160L);
        s.sw("sw_uniflux_std_16_1g", "UniFlux Standard 16 1G", "UniFlux Standard 16 1G", 1, false, 1, 16, RJ45, MBPS_1G, 2, SFP, MBPS_1G, 0L);
        s.sw("sw_uniflux_std_24_1g", "UniFlux Standard 24 1G", "UniFlux Standard 24 1G", 1, false, 1, 24, RJ45, MBPS_1G, 2, SFP, MBPS_1G, 0L);
        s.sw("sw_uniflux_std_24_poe", "UniFlux Standard 24 PoE", "UniFlux Standard 24 PoE", 1, false, 1, 24, RJ45, MBPS_1G, 2, SFP, MBPS_1G, 240L);
        s.sw("sw_uniflux_std_48_1g", "UniFlux Standard 48 1G", "UniFlux Standard 48 1G", 1, false, 1, 48, RJ45, MBPS_1G, 4, SFP, MBPS_1G, 0L);
        s.sw("sw_uniflux_pro_24_10g", "UniFlux Pro 24 1G/10G", "UniFlux Pro 24 1G/10G", 2, false, 1, 24, RJ45, MBPS_1G, 2, SFP, MBPS_10G, 0L);
        s.sw("sw_uniflux_pro_24_poe", "UniFlux Pro 24 PoE", "UniFlux Pro 24 PoE", 2, false, 1, 24, RJ45, MBPS_1G, 2, SFP, MBPS_10G, 400L);
        s.sw("sw_uniflux_pro_48_poe", "UniFlux Pro 48 PoE", "UniFlux Pro 48 PoE", 2, false, 1, 48, RJ45, MBPS_1G, 4, SFP, MBPS_10G, 600L);
        s.sw("sw_uniflux_promax_16_poe", "UniFlux Pro Max 16 PoE", "UniFlux Pro Max 16 PoE", 2, false, 1, 16, RJ45, MBPS_2_5G, 2, SFP, MBPS_10G, 240L);
        s.sw("sw_uniflux_promax_24_2_5g_poe", "UniFlux Pro Max 24 2.5G PoE", "UniFlux Pro Max 24 2.5G PoE", 2, false, 1, 24, RJ45, MBPS_2_5G, 2, SFP, MBPS_10G, 480L);
        s.sw("sw_uniflux_promax_48_2_5g_poe", "UniFlux Pro Max 48 2.5G PoE", "UniFlux Pro Max 48 2.5G PoE", 2, false, 1, 48, RJ45, MBPS_2_5G, 4, SFP, MBPS_10G, 720L);
        s.sw("sw_uniflux_ent_8_2_5g_poe", "UniFlux Enterprise 8 2.5G PoE", "UniFlux Enterprise 8 2.5G PoE", 2, false, 1, 8, RJ45, MBPS_2_5G, 2, SFP, MBPS_10G, 180L);
        s.sw("sw_uniflux_ent_24_2_5g_poe", "UniFlux Enterprise 24 2.5G PoE", "UniFlux Enterprise 24 2.5G PoE", 2, false, 1, 24, RJ45, MBPS_2_5G, 2, SFP, MBPS_10G, 440L);
        s.sw("sw_uniflux_entxg_24_10g", "UniFlux EnterpriseXG 24 10G", "UniFlux EnterpriseXG 24 10G", 3, false, 1, 24, RJ45, MBPS_10G, 2, SFP, MBPS_25G, 0L);
        s.sw("sw_uniflux_agg_8p_10g", "UniFlux Aggregation 8P 10G", "UniFlux Aggregation 8P 10G", 2, true, 1, 8, SFP, MBPS_10G, 0, SFP, MBPS_10G, 0L);
        s.sw("sw_uniflux_agg_pro_28p_25g", "UniFlux Aggregation Pro 28P 10G/25G", "UniFlux Aggregation Pro 28P 10G/25G", 3, true, 1, 28, SFP, MBPS_10G, 4, SFP, MBPS_25G, 0L);
        s.sw("sw_uniflux_ecs_agg_100g_2u", "UniFlux ECS Aggregation 25G/100G (2U)", "UniFlux ECS Aggregation 25G/100G (2U)", 4, true, 2, 48, SFP, MBPS_25G, 6, QSFP, MBPS_100G, 0L);
        s.rtr("rtr_uniflux_udm_pro_1u", "UniFlux UDM Pro Router (1U)", "UniFlux UDM Pro Router (1U)", 2, 1, 10, SFP, MBPS_10G, 100_000L);
    }

    // -------------------------------------------------------------------------
    // Arubix (20)
    // -------------------------------------------------------------------------
    private static void addArubix(BuilderState s) {
        s.startBrand(SwitchBrand.ARUBIX, 0xEA580C, 0xFDBA74, MC + "orange_dye");
        s.sw("sw_arubix_ion_1830_8g", "Arubix ION 1830 8G", "Arubix ION 1830 8G", 1, false, 1, 8, RJ45, MBPS_1G, 0, RJ45, MBPS_1G, 0L);
        s.sw("sw_arubix_ion_1930_8g_poe", "Arubix ION 1930 8G PoE", "Arubix ION 1930 8G PoE", 1, false, 1, 8, RJ45, MBPS_1G, 2, SFP, MBPS_1G, 124L);
        s.sw("sw_arubix_ion_1930_24g_4sfp", "Arubix ION 1930 24G 4SFP+", "Arubix ION 1930 24G 4SFP+", 2, false, 1, 24, RJ45, MBPS_1G, 4, SFP, MBPS_10G, 0L);
        s.sw("sw_arubix_ion_1930_48g_4sfp_poe", "Arubix ION 1930 48G 4SFP+ PoE", "Arubix ION 1930 48G 4SFP+ PoE", 2, false, 1, 48, RJ45, MBPS_1G, 4, SFP, MBPS_10G, 370L);
        s.sw("sw_arubix_ion_1960_12xt_10g", "Arubix ION 1960 12XT 10G", "Arubix ION 1960 12XT 10G", 2, false, 1, 12, RJ45, MBPS_10G, 4, SFP, MBPS_10G, 0L);
        s.sw("sw_arubix_cx6000_12g_poe", "Arubix CX 6000 12G PoE", "Arubix CX 6000 12G PoE", 1, false, 1, 12, RJ45, MBPS_1G, 2, SFP, MBPS_1G, 139L);
        s.sw("sw_arubix_cx6000_24g_4sfp", "Arubix CX 6000 24G 4SFP", "Arubix CX 6000 24G 4SFP", 1, false, 1, 24, RJ45, MBPS_1G, 4, SFP, MBPS_1G, 0L);
        s.sw("sw_arubix_cx6100_24g_4sfpp", "Arubix CX 6100 24G 4SFP+", "Arubix CX 6100 24G 4SFP+", 2, false, 1, 24, RJ45, MBPS_1G, 4, SFP, MBPS_10G, 0L);
        s.sw("sw_arubix_cx6100_48g_4sfpp", "Arubix CX 6100 48G 4SFP+", "Arubix CX 6100 48G 4SFP+", 2, false, 1, 48, RJ45, MBPS_1G, 4, SFP, MBPS_10G, 0L);
        s.sw("sw_arubix_cx6200f_24g_poe", "Arubix CX 6200F 24G PoE", "Arubix CX 6200F 24G PoE", 2, false, 1, 24, RJ45, MBPS_1G, 4, SFP, MBPS_10G, 370L);
        s.sw("sw_arubix_cx6200m_48g_poe", "Arubix CX 6200M 48G PoE", "Arubix CX 6200M 48G PoE", 2, false, 1, 48, RJ45, MBPS_1G, 4, SFP, MBPS_10G, 740L);
        s.sw("sw_arubix_cx6300m_24sfpp_10g", "Arubix CX 6300M 24SFP+ 10G", "Arubix CX 6300M 24SFP+ 10G", 3, false, 1, 24, SFP, MBPS_10G, 4, SFP, MBPS_25G, 0L);
        s.sw("sw_arubix_cx6300m_48sr5_poe", "Arubix CX 6300M 48SR5 10G PoE", "Arubix CX 6300M 48SR5 10G PoE", 3, false, 1, 48, RJ45, MBPS_10G, 4, SFP, MBPS_25G, 960L);
        s.sw("sw_arubix_cx8100_24xf4c_10g", "Arubix CX 8100 24XF4C 10G/100G", "Arubix CX 8100 24XF4C 10G/100G", 4, true, 1, 24, SFP, MBPS_10G, 4, QSFP, MBPS_100G, 0L);
        s.sw("sw_arubix_cx8325_48y8c_25g", "Arubix CX 8325 48Y8C 25G/100G", "Arubix CX 8325 48Y8C 25G/100G", 4, true, 1, 48, SFP, MBPS_25G, 8, QSFP, MBPS_100G, 0L);
        s.sw("sw_arubix_cx8325_32c_100g", "Arubix CX 8325 32C 100G", "Arubix CX 8325 32C 100G", 4, true, 1, 32, QSFP, MBPS_100G, 0, QSFP, MBPS_100G, 0L);
        s.sw("sw_arubix_cx8360_48y6c_25g_2u", "Arubix CX 8360 48Y6C 25G/200G (2U)", "Arubix CX 8360 48Y6C 25G/200G (2U)", 4, true, 2, 48, SFP, MBPS_25G, 6, QSFP, MBPS_200G, 0L);
        s.sw("sw_arubix_cx9300_32d_400g", "Arubix CX 9300 32D 400G", "Arubix CX 9300 32D 400G", 5, true, 1, 32, QSFP, MBPS_400G, 0, QSFP, MBPS_400G, 0L);
        s.sw("sw_arubix_cx6405_chassis_4u", "Arubix CX 6405 Chassis (4U)", "Arubix CX 6405 Chassis (4U)", 4, true, 4, 48, SFP, MBPS_25G, 8, QSFP, MBPS_100G, 0L);
        s.rtr("rtr_arubix_cx8400_core_8u", "Arubix CX 8400 Core Router (8U)", "Arubix CX 8400 Core Router (8U)", 4, 8, 32, QSFP, MBPS_100G, 3_200_000L);
    }

    // -------------------------------------------------------------------------
    // HPEon (18)
    // -------------------------------------------------------------------------
    private static void addHpeon(BuilderState s) {
        s.startBrand(SwitchBrand.HPEON, 0x059669, 0x6EE7B7, MC + "lime_dye");
        s.sw("sw_hpeon_pc1420_5g", "HPEon PC1420 5G", "HPEon PC1420 5G", 1, false, 1, 5, RJ45, MBPS_1G, 0, RJ45, MBPS_1G, 0L);
        s.sw("sw_hpeon_pc1420_8g_poe", "HPEon PC1420 8G PoE", "HPEon PC1420 8G PoE", 1, false, 1, 8, RJ45, MBPS_1G, 0, RJ45, MBPS_1G, 120L);
        s.sw("sw_hpeon_pc1820_8g", "HPEon PC1820 8G", "HPEon PC1820 8G", 1, false, 1, 8, RJ45, MBPS_1G, 0, RJ45, MBPS_1G, 0L);
        s.sw("sw_hpeon_pc1820_24g_2sfp", "HPEon PC1820 24G 2SFP", "HPEon PC1820 24G 2SFP", 1, false, 1, 24, RJ45, MBPS_1G, 2, SFP, MBPS_1G, 0L);
        s.sw("sw_hpeon_pc1820_48g_4sfp", "HPEon PC1820 48G 4SFP", "HPEon PC1820 48G 4SFP", 1, false, 1, 48, RJ45, MBPS_1G, 4, SFP, MBPS_1G, 0L);
        s.sw("sw_hpeon_pc2530_8g_poe", "HPEon PC2530 8G PoE", "HPEon PC2530 8G PoE", 1, false, 1, 8, RJ45, MBPS_1G, 2, SFP, MBPS_1G, 134L);
        s.sw("sw_hpeon_pc2530_24g_poe", "HPEon PC2530 24G PoE", "HPEon PC2530 24G PoE", 1, false, 1, 24, RJ45, MBPS_1G, 4, SFP, MBPS_1G, 195L);
        s.sw("sw_hpeon_pc2930f_24g_4sfpp", "HPEon PC2930F 24G 4SFP+", "HPEon PC2930F 24G 4SFP+", 2, false, 1, 24, RJ45, MBPS_1G, 4, SFP, MBPS_10G, 0L);
        s.sw("sw_hpeon_pc2930f_48g_4sfpp_poe", "HPEon PC2930F 48G 4SFP+ PoE", "HPEon PC2930F 48G 4SFP+ PoE", 2, false, 1, 48, RJ45, MBPS_1G, 4, SFP, MBPS_10G, 370L);
        s.sw("sw_hpeon_pc3810m_16sfpp_10g", "HPEon PC3810M 16SFP+ 4QSFP+", "HPEon PC3810M 16SFP+ 4QSFP+", 2, false, 1, 16, SFP, MBPS_10G, 4, QSFP, MBPS_40G, 0L);
        s.sw("sw_hpeon_pc3810m_24s_poe", "HPEon PC3810M 24S PoE", "HPEon PC3810M 24S PoE", 2, false, 1, 24, RJ45, MBPS_2_5G, 4, SFP, MBPS_10G, 480L);
        s.sw("sw_hpeon_ff5710_24sfpp_6qsfp", "HPEon FF5710 24SFP+ 6QSFP28", "HPEon FF5710 24SFP+ 6QSFP28", 4, true, 1, 24, SFP, MBPS_10G, 6, QSFP, MBPS_100G, 0L);
        s.sw("sw_hpeon_ff5710_48xgt_10g", "HPEon FF5710 48XGT 10G/100G", "HPEon FF5710 48XGT 10G/100G", 4, false, 1, 48, RJ45, MBPS_10G, 6, QSFP, MBPS_100G, 0L);
        s.sw("sw_hpeon_ff5945_48s2q_25g", "HPEon FF5945 48S2Q 25G/100G", "HPEon FF5945 48S2Q 25G/100G", 4, true, 1, 48, SFP, MBPS_25G, 8, QSFP, MBPS_100G, 0L);
        s.sw("sw_hpeon_ff5945_32qs_100g", "HPEon FF5945 32QS 100G", "HPEon FF5945 32QS 100G", 4, true, 1, 32, QSFP, MBPS_100G, 0, QSFP, MBPS_100G, 0L);
        s.sw("sw_hpeon_ff5960_32qd_400g_2u", "HPEon FF5960 32QD 400G (2U)", "HPEon FF5960 32QD 400G (2U)", 5, true, 2, 32, QSFP, MBPS_400G, 0, QSFP, MBPS_400G, 0L);
        s.rtr("rtr_hpeon_ff7904_core_4u", "HPEon FF7904 Core Router (4U)", "HPEon FF7904 Core Router (4U)", 4, 4, 16, QSFP, MBPS_100G, 1_600_000L);
        s.rtr("rtr_hpeon_ff12908_core_8u", "HPEon FF12908 Core Router (8U)", "HPEon FF12908 Core Router (8U)", 5, 8, 32, QSFP, MBPS_400G, 12_800_000L);
    }

    // -------------------------------------------------------------------------
    // Ciscore (11), Aristix (7), Junipex (2) -> 20 total
    // -------------------------------------------------------------------------
    private static void addCiscoreAristixJunipex(BuilderState s) {
        s.startBrand(SwitchBrand.CISCORE, 0x0369A1, 0x38BDF8, MC + "blue_dye");
        s.sw("sw_ciscore_cat1200_8t_1g", "Ciscore Cat1200 8T 1G", "Ciscore Cat1200 8T 1G", 1, false, 1, 8, RJ45, MBPS_1G, 2, SFP, MBPS_1G, 0L);
        s.sw("sw_ciscore_cat1300_24p_poe", "Ciscore Cat1300 24P PoE", "Ciscore Cat1300 24P PoE", 2, false, 1, 24, RJ45, MBPS_1G, 4, SFP, MBPS_10G, 370L);
        s.sw("sw_ciscore_cat9200_24t_4x", "Ciscore Cat9200 24T 4X", "Ciscore Cat9200 24T 4X", 2, false, 1, 24, RJ45, MBPS_1G, 4, SFP, MBPS_10G, 0L);
        s.sw("sw_ciscore_cat9300_48uxm_poe", "Ciscore Cat9300 48UXM PoE", "Ciscore Cat9300 48UXM PoE", 3, false, 1, 48, RJ45, MBPS_2_5G, 8, SFP, MBPS_25G, 820L);
        s.sw("sw_ciscore_cat9500_24y4c_25g", "Ciscore Cat9500 24Y4C 25G/100G", "Ciscore Cat9500 24Y4C 25G/100G", 4, true, 1, 24, SFP, MBPS_25G, 4, QSFP, MBPS_100G, 0L);
        s.sw("sw_ciscore_nex93180_48fx_25g", "Ciscore Nex93180 48FX 25G/100G", "Ciscore Nex93180 48FX 25G/100G", 4, true, 1, 48, SFP, MBPS_25G, 6, QSFP, MBPS_100G, 0L);
        s.sw("sw_ciscore_nex9336c_36p_100g", "Ciscore Nex9336C 36P 100G", "Ciscore Nex9336C 36P 100G", 4, true, 1, 36, QSFP, MBPS_100G, 0, QSFP, MBPS_100G, 0L);
        s.sw("sw_ciscore_nex9364d_64p_400g_2u", "Ciscore Nex9364D 64P 400G (2U)", "Ciscore Nex9364D 64P 400G (2U)", 5, true, 2, 64, QSFP, MBPS_400G, 0, QSFP, MBPS_400G, 0L);
        s.rtr("rtr_ciscore_asr1001x_1u", "Ciscore ASR 1001-X Router (1U)", "Ciscore ASR 1001-X Router (1U)", 2, 1, 8, SFP, MBPS_10G, 80_000L);
        s.rtr("rtr_ciscore_8201_32fh_400g_1u", "Ciscore 8201-32FH 400G Router (1U)", "Ciscore 8201-32FH 400G Router (1U)", 5, 1, 32, QSFP, MBPS_400G, 12_800_000L);
        s.rtr("rtr_ciscore_8808_core_8u", "Ciscore 8808 Core Router (8U)", "Ciscore 8808 Core Router (8U)", 5, 8, 64, QSFP, MBPS_400G, 25_600_000L);

        s.startBrand(SwitchBrand.ARISTIX, 0x6D28D9, 0xC4B5FD, MC + "purple_dye");
        s.sw("sw_aristix_7010tx_48p_1g", "Aristix 7010TX 48P 1G", "Aristix 7010TX 48P 1G", 2, false, 1, 48, RJ45, MBPS_1G, 4, SFP, MBPS_10G, 0L);
        s.sw("sw_aristix_7050sx3_48yc8_25g", "Aristix 7050SX3 48YC8 25G/100G", "Aristix 7050SX3 48YC8 25G/100G", 4, true, 1, 48, SFP, MBPS_25G, 8, QSFP, MBPS_100G, 0L);
        s.sw("sw_aristix_7060cx_32s_100g", "Aristix 7060CX 32S 100G", "Aristix 7060CX 32S 100G", 4, true, 1, 32, QSFP, MBPS_100G, 0, QSFP, MBPS_100G, 0L);
        s.sw("sw_aristix_7060dx5_32d_400g", "Aristix 7060DX5 32D 400G", "Aristix 7060DX5 32D 400G", 5, true, 1, 32, QSFP, MBPS_400G, 0, QSFP, MBPS_400G, 0L);
        s.sw("sw_aristix_7060px6_32o_800g", "Aristix 7060PX6 32O 800G", "Aristix 7060PX6 32O 800G", 6, true, 1, 32, QSFP, MBPS_800G, 0, QSFP, MBPS_800G, 0L);
        s.sw("sw_aristix_7060px6_64o_800g_2u", "Aristix 7060PX6 64O 800G (2U)", "Aristix 7060PX6 64O 800G (2U)", 6, true, 2, 64, QSFP, MBPS_800G, 0, QSFP, MBPS_800G, 0L);
        s.sw("sw_aristix_7804_spine_800g_4u", "Aristix 7804 Spine 800G (4U)", "Aristix 7804 Spine 800G (4U)", 6, true, 4, 80, QSFP, MBPS_800G, 0, QSFP, MBPS_800G, 0L);

        s.startBrand(SwitchBrand.JUNIPEX, 0x15803D, 0x86EFAC, MC + "green_dye");
        s.rtr("rtr_junipex_mx204_400g_1u", "Junipex MX204 Router (1U)", "Junipex MX204 Router (1U)", 4, 1, 12, QSFP, MBPS_100G, 1_200_000L);
        s.rtr("rtr_junipex_ptx10008_800g_8u", "Junipex PTX10008 800G Core (8U)", "Junipex PTX10008 800G Core (8U)", 6, 8, 64, QSFP, MBPS_800G, 51_200_000L);
    }

    private static final class BuilderState {
        private final List<CatalogSkuSpec> target;
        private int nextSeed;
        private int nextSortOrder;
        private SwitchBrand brand;
        private int primaryRgb;
        private int secondaryRgb;
        private String brandEntryAccent;
        private String prevBrandSkuId;

        BuilderState(List<CatalogSkuSpec> target, int startSeed, int startSortOrder) {
            this.target = target;
            this.nextSeed = startSeed;
            this.nextSortOrder = startSortOrder;
        }

        void startBrand(SwitchBrand brand, int primaryRgb, int secondaryRgb, String brandEntryAccent) {
            this.brand = brand;
            this.primaryRgb = primaryRgb;
            this.secondaryRgb = secondaryRgb;
            this.brandEntryAccent = brandEntryAccent;
            this.prevBrandSkuId = null;
        }

        void sw(
                String id,
                String enName,
                String deName,
                int tier,
                boolean classB,
                int rackUnits,
                int downlinkPorts,
                PortMediaKind downlinkMedia,
                int downlinkMbps,
                int uplinkPorts,
                PortMediaKind uplinkMedia,
                int uplinkMbps,
                long poeBudgetFePerTick
        ) {
            long rawCap = (long) downlinkPorts * downlinkMbps + (long) uplinkPorts * uplinkMbps;
            long backplane = classB ? rawCap * 2L : rawCap;
            IconArchetype archetype = (rackUnits >= 2 || classB) ? IconArchetype.RACK_SPINE_2U : IconArchetype.RACK_SWITCH_1U;
            CatalogIconStyle icon = new CatalogIconStyle(
                    archetype,
                    tier,
                    this.primaryRgb,
                    this.secondaryRgb,
                    rackUnits,
                    Math.min(64, downlinkPorts + uplinkPorts),
                    this.nextSeed++
            );
            CatalogRecipeSpec recipe = buildRecipe(id, tier, rackUnits, false);
            this.target.add(CatalogSkuSpec.brandedSwitch(
                    id,
                    this.nextSortOrder++,
                    enName,
                    deName,
                    this.brand,
                    tier,
                    classB,
                    rackUnits,
                    downlinkPorts,
                    downlinkMedia,
                    downlinkMbps,
                    uplinkPorts,
                    uplinkMedia,
                    uplinkMbps,
                    poeBudgetFePerTick,
                    backplane,
                    icon,
                    recipe
            ));
            this.prevBrandSkuId = id;
        }

        void rtr(
                String id,
                String enName,
                String deName,
                int tier,
                int rackUnits,
                int ports,
                PortMediaKind media,
                int portMbps,
                long l3ThroughputMbps
        ) {
            CatalogIconStyle icon = new CatalogIconStyle(
                    IconArchetype.CORE_ROUTER,
                    tier,
                    this.primaryRgb,
                    this.secondaryRgb,
                    rackUnits,
                    Math.min(64, ports),
                    this.nextSeed++
            );
            CatalogRecipeSpec recipe = buildRecipe(id, tier, rackUnits, true);
            this.target.add(CatalogSkuSpec.brandedRouter(
                    id,
                    this.nextSortOrder++,
                    enName,
                    deName,
                    this.brand,
                    tier,
                    rackUnits,
                    ports,
                    media,
                    portMbps,
                    l3ThroughputMbps,
                    icon,
                    recipe
            ));
            this.prevBrandSkuId = id;
        }

        private CatalogRecipeSpec buildRecipe(String outputId, int tier, int rackUnits, boolean isRouter) {
            int ramCount = (isRouter || tier == 6) ? 2 : 1;
            List<IngredientEntry> entries = new ArrayList<>(6);
            if (rackUnits == 8) {
                entries.add(IngredientEntry.item(MOD + "chassis_4u", 2));
            } else {
                entries.add(IngredientEntry.item(MOD + "chassis_" + rackUnits + "u", 1));
            }
            entries.add(IngredientEntry.tag(MOD + "cpus/tier_" + tier, 1));
            entries.add(IngredientEntry.tag(TIER_RAM_TAG[tier - 1], ramCount));
            entries.add(IngredientEntry.item(MOD + "switch_asic_t" + tier, 1));
            entries.add(IngredientEntry.item(TIER_TRANSCEIVER[tier - 1], 1));
            if (this.prevBrandSkuId == null) {
                entries.add(IngredientEntry.item(this.brandEntryAccent, 1));
            } else {
                entries.add(IngredientEntry.item(MOD + this.prevBrandSkuId, 1));
            }
            return new CatalogRecipeSpec(outputId, 1, entries);
        }
    }

    private static void verifyInternalInvariants(List<CatalogSkuSpec> skus) {
        Set<String> ids = new HashSet<>(skus.size() * 2);
        Set<Integer> seeds = new HashSet<>(skus.size() * 2);
        Set<String> multisets = new HashSet<>(skus.size() * 2);
        for (CatalogSkuSpec sku : skus) {
            if (!ids.add(sku.id())) {
                throw new IllegalStateException("Duplicate SKU id in EnterpriseSwitchCatalogShard: " + sku.id());
            }
            int seed = sku.iconStyle().variantSeed();
            if (seed < 8000 || seed > 8099 || !seeds.add(seed)) {
                throw new IllegalStateException("Invalid or duplicate variantSeed " + seed + " on " + sku.id());
            }
            String key = sku.recipe().canonicalMultisetKey();
            if (!multisets.add(key)) {
                throw new IllegalStateException("Duplicate recipe multiset in EnterpriseSwitchCatalogShard for "
                        + sku.id() + ": " + key);
            }
            CatalogSkuSpec.SwitchLinkMetadata link = sku.switchLink();
            if (link != null && !link.isL3Router() && link.uplinkPorts() > 0) {
                if (link.uplinkMbps() <= link.downlinkMbps() && link.uplinkMedia() == link.downlinkMedia()) {
                    throw new IllegalStateException(
                            "Switch " + sku.id() + " has identical downlink/uplink speed and media ("
                                    + link.downlinkMbps() + " Mbps " + link.downlinkMedia() + ")");
                }
            }
        }
    }
}
