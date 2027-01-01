package de.mts.beyondstorage.neoforge.catalog;

import de.mts.beyondstorage.core.controlplane.PortMediaKind;
import de.mts.beyondstorage.neoforge.catalog.CatalogIconStyle.IconArchetype;
import de.mts.beyondstorage.neoforge.catalog.CatalogRecipeSpec.IngredientEntry;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * FML-free Wave 2 catalog shard for Master-Spec TEIL 1 networking silicon, optic transceivers,
 * cable raw materials, 23 new rack switches and L3 core routers, plus replacement T1-T6
 * control-plane recipes for the 13 existing switch/router modules and 9 cable strands.
 *
 * <p>Uses strictly unique {@link CatalogIconStyle#variantSeed()} values in {@code 7000..7999}
 * and guarantees {@code totalSlots() <= 9} and globally distinct ingredient multisets across
 * all 60 emitted recipes (38 new SKUs + 13 existing switch/router overrides + 9 cable overrides).</p>
 */
public final class NetworkingAndOpticsShard {
    private static final String MOD = "beyondstorage:";
    private static final String MC = "minecraft:";

    private static final int MBPS_1G = 1_000;
    private static final int MBPS_10G = 10_000;
    private static final int MBPS_25G = 25_000;
    private static final int MBPS_100G = 100_000;
    private static final int MBPS_200G = 200_000;
    private static final int MBPS_400G = 400_000;
    private static final int MBPS_800G = 800_000;

    private static final PortMediaKind RJ45 = PortMediaKind.RJ45_COPPER;
    private static final PortMediaKind SFP = PortMediaKind.SFP_OPTICAL_OR_DAC;
    private static final PortMediaKind QSFP = PortMediaKind.QSFP_HIGH_SPEED;

    // Tier accent palette (RGB) matching copper -> RJ45 -> SFP28 -> OM4 -> MPO-400G -> OSFP-800G.
    private static final int[] TIER_PRIMARY = {
            0x5E7C88, // T1: slate cyan (1G)
            0x2E86AB, // T2: RJ45 blue (10G)
            0xE07A2F, // T3: amber orange (25G)
            0x00A896, // T4: OM4 teal (100G)
            0x9C4DCC, // T5: MPO magenta-violet (400G)
            0xEC407A  // T6: OSFP rose (800G)
    };
    private static final int[] TIER_SECONDARY = {
            0x90A4AE,
            0x64B5F6,
            0xFFB74D,
            0x4DD0E1,
            0xE040FB,
            0xFF80AB
    };

    private static final String[] TIER_TRANSCEIVER = {
            MOD + "transceiver_sfp_1g",
            MOD + "transceiver_sfp_plus_10g",
            MOD + "transceiver_sfp28_25g",
            MOD + "transceiver_qsfp28_100g",
            MOD + "transceiver_qsfp_dd_400g",
            MOD + "transceiver_osfp_800g"
    };

    private static final String[] TIER_RAM_TAG = {
            MOD + "ram/ddr3", // T1
            MOD + "ram/ddr4", // T2
            MOD + "ram/ddr4", // T3
            MOD + "ram/ddr5", // T4
            MOD + "ram/ddr5", // T5
            MOD + "ram/ddr5"  // T6
    };

    private NetworkingAndOpticsShard() {
    }

    /**
     * Returns all 38 new catalog SKUs (15 intermediates + 23 switches/core routers).
     */
    public static List<CatalogSkuSpec> build() {
        List<CatalogSkuSpec> skus = new ArrayList<>(38);
        int seed = 7000;

        // ---------------------------------------------------------------------
        // 1. 15 Networking-Silicon & Optic Intermediates
        // ---------------------------------------------------------------------

        // 6 Switch-ASICs (T1..T6)
        skus.add(CatalogSkuSpec.intermediate(
                "switch_asic_t1", 100,
                "Switch ASIC T1 (1G)", "Switch-ASIC T1 (1G)",
                CreativeTabId.NETWORKING, 1,
                icon(IconArchetype.SWITCH_ASIC, 1, 1, 1, seed++),
                CatalogRecipeSpec.of("switch_asic_t1", 1,
                        item(MOD + "switch_fabric_t1", 1),
                        item(MOD + "logic_die", 1),
                        item(MOD + "copper_trace", 2))
        ));
        skus.add(CatalogSkuSpec.intermediate(
                "switch_asic_t2", 101,
                "Switch ASIC T2 (10G)", "Switch-ASIC T2 (10G)",
                CreativeTabId.NETWORKING, 2,
                icon(IconArchetype.SWITCH_ASIC, 2, 2, 2, seed++),
                CatalogRecipeSpec.of("switch_asic_t2", 1,
                        item(MOD + "switch_fabric_t2", 1),
                        item(MOD + "logic_die", 2),
                        item(MOD + "copper_trace", 1))
        ));
        skus.add(CatalogSkuSpec.intermediate(
                "switch_asic_t3", 102,
                "Switch ASIC T3 (25G)", "Switch-ASIC T3 (25G)",
                CreativeTabId.NETWORKING, 3,
                icon(IconArchetype.SWITCH_ASIC, 3, 3, 2, seed++),
                CatalogRecipeSpec.of("switch_asic_t3", 1,
                        item(MOD + "switch_fabric_t3", 1),
                        item(MOD + "logic_die", 1),
                        item(MOD + "compute_die", 1),
                        item(MOD + "gold_trace", 1))
        ));
        skus.add(CatalogSkuSpec.intermediate(
                "switch_asic_t4", 103,
                "Switch ASIC T4 (100G)", "Switch-ASIC T4 (100G)",
                CreativeTabId.NETWORKING, 4,
                icon(IconArchetype.SWITCH_ASIC, 4, 4, 4, seed++),
                CatalogRecipeSpec.of("switch_asic_t4", 1,
                        item(MOD + "switch_fabric_t4", 1),
                        item(MOD + "compute_die", 2),
                        item(MOD + "gold_trace", 1))
        ));
        skus.add(CatalogSkuSpec.intermediate(
                "switch_asic_t5", 104,
                "Switch ASIC T5 (400G)", "Switch-ASIC T5 (400G)",
                CreativeTabId.NETWORKING, 5,
                icon(IconArchetype.SWITCH_ASIC, 5, 5, 4, seed++),
                CatalogRecipeSpec.of("switch_asic_t5", 1,
                        item(MOD + "switch_fabric_t5", 1),
                        item(MOD + "compute_die", 1),
                        item(MOD + "interposer_3d", 1),
                        item(MOD + "optic_bus", 1))
        ));
        skus.add(CatalogSkuSpec.intermediate(
                "switch_asic_t6", 105,
                "Switch ASIC T6 (800G)", "Switch-ASIC T6 (800G)",
                CreativeTabId.NETWORKING, 6,
                icon(IconArchetype.SWITCH_ASIC, 6, 6, 8, seed++),
                CatalogRecipeSpec.of("switch_asic_t6", 1,
                        item(MOD + "switch_fabric_t6", 1),
                        item(MOD + "compute_die", 1),
                        item(MOD + "interposer_3d", 2),
                        item(MOD + "optic_die", 1))
        ));

        // 6 Optical & Pluggable Transceivers (1G..800G)
        skus.add(CatalogSkuSpec.intermediate(
                "transceiver_sfp_1g", 110,
                "SFP Transceiver (1G)", "SFP-Transceiver (1G)",
                CreativeTabId.NETWORKING, 1,
                icon(IconArchetype.OPTIC_TRANSCEIVER, 1, 1, 1, seed++),
                CatalogRecipeSpec.of("transceiver_sfp_1g", 1,
                        item(MOD + "silicon_wafer", 1),
                        item(MOD + "copper_trace", 1),
                        item(MC + "iron_nugget", 1))
        ));
        skus.add(CatalogSkuSpec.intermediate(
                "transceiver_sfp_plus_10g", 111,
                "SFP+ Transceiver (10G)", "SFP+-Transceiver (10G)",
                CreativeTabId.NETWORKING, 2,
                icon(IconArchetype.OPTIC_TRANSCEIVER, 2, 2, 1, seed++),
                CatalogRecipeSpec.of("transceiver_sfp_plus_10g", 1,
                        item(MOD + "logic_die", 1),
                        item(MOD + "copper_trace", 1),
                        item(MC + "iron_ingot", 1))
        ));
        skus.add(CatalogSkuSpec.intermediate(
                "transceiver_sfp28_25g", 112,
                "SFP28 Transceiver (25G)", "SFP28-Transceiver (25G)",
                CreativeTabId.NETWORKING, 3,
                icon(IconArchetype.OPTIC_TRANSCEIVER, 3, 3, 1, seed++),
                CatalogRecipeSpec.of("transceiver_sfp28_25g", 1,
                        item(MOD + "logic_die", 1),
                        item(MOD + "gold_trace", 1),
                        item(MC + "iron_ingot", 1))
        ));
        skus.add(CatalogSkuSpec.intermediate(
                "transceiver_qsfp28_100g", 113,
                "QSFP28 Transceiver (100G)", "QSFP28-Transceiver (100G)",
                CreativeTabId.NETWORKING, 4,
                icon(IconArchetype.OPTIC_TRANSCEIVER, 4, 4, 4, seed++),
                CatalogRecipeSpec.of("transceiver_qsfp28_100g", 1,
                        item(MOD + "optic_die", 1),
                        item(MOD + "gold_trace", 1),
                        item(MC + "iron_ingot", 1))
        ));
        skus.add(CatalogSkuSpec.intermediate(
                "transceiver_qsfp_dd_400g", 114,
                "QSFP-DD Transceiver (400G)", "QSFP-DD-Transceiver (400G)",
                CreativeTabId.NETWORKING, 5,
                icon(IconArchetype.OPTIC_TRANSCEIVER, 5, 5, 8, seed++),
                CatalogRecipeSpec.of("transceiver_qsfp_dd_400g", 1,
                        item(MOD + "optic_die", 1),
                        item(MOD + "optic_bus", 1),
                        item(MOD + "gold_trace", 1),
                        item(MC + "iron_ingot", 1))
        ));
        skus.add(CatalogSkuSpec.intermediate(
                "transceiver_osfp_800g", 115,
                "OSFP Transceiver (800G)", "OSFP-Transceiver (800G)",
                CreativeTabId.NETWORKING, 6,
                icon(IconArchetype.OPTIC_TRANSCEIVER, 6, 6, 8, seed++),
                CatalogRecipeSpec.of("transceiver_osfp_800g", 1,
                        item(MOD + "optic_die", 2),
                        item(MOD + "interposer_3d", 1),
                        item(MC + "iron_ingot", 1))
        ));

        // 3 Cable Raw Materials
        skus.add(CatalogSkuSpec.intermediate(
                "shielded_copper_pair", 120,
                "Shielded Copper Pair", "Geschirmtes Kupferpaar",
                CreativeTabId.NETWORKING, 1,
                new CatalogIconStyle(IconArchetype.CABLE_MATERIAL, 1, 0xC87533, 0xE6A15C, 1, 2, seed++),
                CatalogRecipeSpec.of("shielded_copper_pair", 1,
                        item(MC + "copper_ingot", 1),
                        item(MOD + "copper_trace", 1),
                        item(MC + "iron_nugget", 1))
        ));
        skus.add(CatalogSkuSpec.intermediate(
                "optical_fiber_strand", 121,
                "Optical Fiber Strand", "Glasfaserstrang",
                CreativeTabId.NETWORKING, 3,
                new CatalogIconStyle(IconArchetype.CABLE_MATERIAL, 3, 0x26C6DA, 0xB2EBF2, 2, 1, seed++),
                CatalogRecipeSpec.of("optical_fiber_strand", 1,
                        item(MC + "glass", 1),
                        item(MOD + "silicon_wafer", 1),
                        item(MOD + "optic_die", 1))
        ));
        skus.add(CatalogSkuSpec.intermediate(
                "optical_fiber_ribbon", 122,
                "Optical Fiber Ribbon", "Glasfaserband",
                CreativeTabId.NETWORKING, 5,
                new CatalogIconStyle(IconArchetype.CABLE_MATERIAL, 5, 0xD81B60, 0xF48FB1, 3, 8, seed++),
                CatalogRecipeSpec.of("optical_fiber_ribbon", 1,
                        item(MOD + "optical_fiber_strand", 4),
                        item(MOD + "ceramic_substrate", 1))
        ));

        // ---------------------------------------------------------------------
        // 2. 23 New Switches & L3 Core Routers (T1..T6)
        // ---------------------------------------------------------------------

        // T1 (1G, #cpus/tier_1, #ram/ddr3, switch_asic_t1, transceiver_sfp_1g) — 4 new
        skus.add(CatalogSkuSpec.rackSwitch(
                "switch_acc_8p_1g", 210,
                "Access Switch 8P (1G)", "Access-Switch 8P (1G)",
                1, false, 1, MBPS_1G, 6, RJ45, MBPS_1G, 2, SFP, MBPS_10G, 120L,
                16, 26_000L, 14, 10, 14,
                icon(IconArchetype.RACK_SWITCH_1U, 1, 1, 8, seed++),
                controlPlaneRecipe("switch_acc_8p_1g", 1, 1, 1, 1, 1, 1, null)
        ));
        skus.add(CatalogSkuSpec.rackSwitch(
                "switch_acc_16p_1g", 211,
                "Access Switch 16P (1G)", "Access-Switch 16P (1G)",
                1, false, 1, MBPS_1G, 14, RJ45, MBPS_1G, 2, SFP, MBPS_10G, 120L,
                40, 34_000L, 24, 16, 22,
                icon(IconArchetype.RACK_SWITCH_1U, 1, 1, 16, seed++),
                controlPlaneRecipe("switch_acc_16p_1g", 1, 1, 1, 1, 1, 2, null)
        ));
        skus.add(CatalogSkuSpec.rackSwitch(
                "switch_acc_24p_1g", 212,
                "Access Switch 24P (1G)", "Access-Switch 24P (1G)",
                1, false, 1, MBPS_1G, 20, RJ45, MBPS_1G, 4, SFP, MBPS_10G, 120L,
                64, 60_000L, 32, 20, 28,
                icon(IconArchetype.RACK_SWITCH_1U, 1, 1, 24, seed++),
                controlPlaneRecipe("switch_acc_24p_1g", 1, 1, 1, 1, 1, 3, null)
        ));
        skus.add(CatalogSkuSpec.rackSwitch(
                "switch_acc_48p_1g", 213,
                "Access Switch 48P (1G)", "Access-Switch 48P (1G)",
                1, false, 1, MBPS_1G, 44, RJ45, MBPS_1G, 4, SFP, MBPS_10G, 240L,
                128, 84_000L, 48, 28, 40,
                icon(IconArchetype.RACK_SWITCH_1U, 1, 1, 48, seed++),
                controlPlaneRecipe("switch_acc_48p_1g", 1, 1, 1, 1, 1, 4, null)
        ));

        // T2 (10G, #cpus/tier_2, #ram/ddr4, switch_asic_t2, transceiver_sfp_plus_10g) — 5 new
        skus.add(CatalogSkuSpec.rackSwitch(
                "switch_leaf_12p_10g", 220,
                "Leaf Switch 12P (10G)", "Leaf-Switch 12P (10G)",
                2, false, 1, MBPS_10G, 10, RJ45, MBPS_10G, 2, SFP, MBPS_25G, 240L,
                96, 150_000L, 45, 24, 36,
                icon(IconArchetype.RACK_SWITCH_1U, 2, 1, 12, seed++),
                controlPlaneRecipe("switch_leaf_12p_10g", 2, 1, 1, 1, 2, 1, null)
        ));
        skus.add(CatalogSkuSpec.rackSwitch(
                "switch_leaf_24p_10g", 221,
                "Leaf Switch 24P (10G)", "Leaf-Switch 24P (10G)",
                2, false, 1, MBPS_10G, 20, RJ45, MBPS_10G, 4, SFP, MBPS_25G, 240L,
                160, 300_000L, 65, 32, 48,
                icon(IconArchetype.RACK_SWITCH_1U, 2, 1, 24, seed++),
                controlPlaneRecipe("switch_leaf_24p_10g", 2, 1, 1, 1, 2, 2, null)
        ));
        skus.add(CatalogSkuSpec.rackSwitch(
                "switch_leaf_48p_10g", 222,
                "Leaf Switch 48P (10G)", "Leaf-Switch 48P (10G)",
                2, false, 1, MBPS_10G, 44, RJ45, MBPS_10G, 4, QSFP, MBPS_200G, 0L,
                256, 1_240_000L, 95, 42, 64,
                icon(IconArchetype.RACK_SWITCH_1U, 2, 1, 48, seed++),
                controlPlaneRecipe("switch_leaf_48p_10g", 2, 1, 1, 1, 2, 4, null)
        ));
        skus.add(CatalogSkuSpec.rackSwitch(
                "switch_spine_16p_10g", 223,
                "Spine Switch 16P (10G)", "Spine-Switch 16P (10G)",
                2, true, 2, MBPS_10G, 16, SFP, MBPS_10G, 0, SFP, MBPS_10G, 0L,
                640, 800_000L, 120, 50, 80,
                icon(IconArchetype.RACK_SPINE_2U, 2, 2, 16, seed++),
                controlPlaneRecipe("switch_spine_16p_10g", 2, 2, 1, 2, 2, 2, null)
        ));
        skus.add(CatalogSkuSpec.coreRouter(
                "router_core_4p_10g", 224,
                "Core Router 4P (10G)", "Core-Router 4P (10G)",
                2, 1, MBPS_10G, 4, 40_000L, 85, 35, 55,
                icon(IconArchetype.CORE_ROUTER, 2, 1, 4, seed++),
                controlPlaneRecipe("router_core_4p_10g", 2, 1, 2, 1, 2, 1, MOD + "optic_bus")
        ));

        // T3 (25G, #cpus/tier_3, #ram/ddr4, switch_asic_t3, transceiver_sfp28_25g) — 4 new
        skus.add(CatalogSkuSpec.rackSwitch(
                "switch_leaf_24p_25g", 230,
                "Leaf Switch 24P (25G)", "Leaf-Switch 24P (25G)",
                3, false, 1, MBPS_25G, 20, SFP, MBPS_25G, 4, QSFP, MBPS_100G, 0L,
                384, 900_000L, 140, 46, 70,
                icon(IconArchetype.RACK_SWITCH_1U, 3, 1, 24, seed++),
                controlPlaneRecipe("switch_leaf_24p_25g", 3, 1, 1, 1, 3, 2, null)
        ));
        skus.add(CatalogSkuSpec.rackSwitch(
                "switch_leaf_48p_25g", 231,
                "Leaf Switch 48P (25G)", "Leaf-Switch 48P (25G)",
                3, false, 1, MBPS_25G, 40, SFP, MBPS_25G, 8, QSFP, MBPS_100G, 0L,
                640, 1_800_000L, 210, 62, 96,
                icon(IconArchetype.RACK_SWITCH_1U, 3, 1, 48, seed++),
                controlPlaneRecipe("switch_leaf_48p_25g", 3, 1, 1, 1, 3, 4, null)
        ));
        skus.add(CatalogSkuSpec.rackSwitch(
                "switch_spine_16p_25g", 232,
                "Spine Switch 16P (25G)", "Spine-Switch 16P (25G)",
                3, true, 2, MBPS_25G, 16, SFP, MBPS_25G, 0, SFP, MBPS_25G, 0L,
                2_560, 2_000_000L, 310, 82, 130,
                icon(IconArchetype.RACK_SPINE_2U, 3, 2, 16, seed++),
                controlPlaneRecipe("switch_spine_16p_25g", 3, 2, 1, 2, 3, 2, null)
        ));
        skus.add(CatalogSkuSpec.coreRouter(
                "router_core_8p_25g", 233,
                "Core Router 8P (25G)", "Core-Router 8P (25G)",
                3, 2, MBPS_25G, 8, 200_000L, 220, 65, 105,
                icon(IconArchetype.CORE_ROUTER, 3, 2, 8, seed++),
                controlPlaneRecipe("router_core_8p_25g", 3, 2, 2, 1, 3, 2, MOD + "optic_bus")
        ));

        // T4 (100G, #cpus/tier_4, #ram/ddr5, switch_asic_t4, transceiver_qsfp28_100g) — 5 new
        skus.add(CatalogSkuSpec.rackSwitch(
                "switch_leaf_16p_100g", 240,
                "Leaf Switch 16P (100G)", "Leaf-Switch 16P (100G)",
                4, false, 1, MBPS_100G, 12, QSFP, MBPS_100G, 4, QSFP, MBPS_400G, 0L,
                1_024, 2_800_000L, 380, 72, 110,
                icon(IconArchetype.RACK_SWITCH_1U, 4, 1, 16, seed++),
                controlPlaneRecipe("switch_leaf_16p_100g", 4, 1, 1, 1, 4, 2, null)
        ));
        skus.add(CatalogSkuSpec.rackSwitch(
                "switch_leaf_32p_100g", 241,
                "Leaf Switch 32P (100G)", "Leaf-Switch 32P (100G)",
                4, false, 1, MBPS_100G, 28, QSFP, MBPS_100G, 4, QSFP, MBPS_400G, 0L,
                1_792, 4_400_000L, 480, 88, 135,
                icon(IconArchetype.RACK_SWITCH_1U, 4, 1, 32, seed++),
                controlPlaneRecipe("switch_leaf_32p_100g", 4, 1, 1, 1, 4, 4, null)
        ));
        skus.add(CatalogSkuSpec.rackSwitch(
                "switch_spine_32p_100g", 242,
                "Spine Switch 32P (100G)", "Spine-Switch 32P (100G)",
                4, true, 2, MBPS_100G, 32, QSFP, MBPS_100G, 0, QSFP, MBPS_100G, 0L,
                10_240, 16_000_000L, 920, 145, 220,
                icon(IconArchetype.RACK_SPINE_2U, 4, 2, 32, seed++),
                controlPlaneRecipe("switch_spine_32p_100g", 4, 2, 1, 2, 4, 3, null)
        ));
        skus.add(CatalogSkuSpec.coreRouter(
                "router_core_8p_100g", 243,
                "Core Router 8P (100G)", "Core-Router 8P (100G)",
                4, 2, MBPS_100G, 8, 800_000L, 560, 105, 160,
                icon(IconArchetype.CORE_ROUTER, 4, 2, 8, seed++),
                controlPlaneRecipe("router_core_8p_100g", 4, 2, 2, 1, 4, 2, MOD + "optic_bus")
        ));
        skus.add(CatalogSkuSpec.coreRouter(
                "router_core_16p_100g", 244,
                "Core Router 16P (100G)", "Core-Router 16P (100G)",
                4, 4, MBPS_100G, 16, 1_600_000L, 980, 160, 245,
                icon(IconArchetype.CORE_ROUTER, 4, 4, 16, seed++),
                controlPlaneRecipe("router_core_16p_100g", 4, 4, 2, 2, 4, 2, MOD + "optic_bus")
        ));

        // T5 (100G/400G, #cpus/tier_5, #ram/ddr5, switch_asic_t5) — 3 new
        skus.add(CatalogSkuSpec.rackSwitch(
                "switch_leaf_48p_100g", 250,
                "Leaf Switch 48P (100G)", "Leaf-Switch 48P (100G)",
                5, false, 2, MBPS_100G, 40, QSFP, MBPS_100G, 8, QSFP, MBPS_400G, 0L,
                3_072, 7_200_000L, 760, 125, 190,
                icon(IconArchetype.RACK_SPINE_2U, 5, 2, 48, seed++),
                controlPlaneRecipe("switch_leaf_48p_100g", 5, 2, 1, 2, 4, 4, null)
        ));
        skus.add(CatalogSkuSpec.rackSwitch(
                "switch_spine_32p_400g", 251,
                "Spine Switch 32P (400G)", "Spine-Switch 32P (400G)",
                5, true, 2, MBPS_400G, 32, QSFP, MBPS_400G, 0, QSFP, MBPS_400G, 0L,
                40_960, 64_000_000L, 2_800, 240, 365,
                icon(IconArchetype.RACK_SPINE_2U, 5, 2, 32, seed++),
                controlPlaneRecipe("switch_spine_32p_400g", 5, 2, 1, 2, 5, 3, null)
        ));
        skus.add(CatalogSkuSpec.coreRouter(
                "router_core_16p_400g", 252,
                "Core Router 16P (400G)", "Core-Router 16P (400G)",
                5, 4, MBPS_400G, 16, 6_400_000L, 3_100, 260, 395,
                icon(IconArchetype.CORE_ROUTER, 5, 4, 16, seed++),
                controlPlaneRecipe("router_core_16p_400g", 5, 4, 2, 2, 5, 2, MOD + "optic_bus")
        ));

        // T6 (800G, #cpus/tier_6, #ram/ddr5 x2, switch_asic_t6, transceiver_osfp_800g) — 2 new
        skus.add(CatalogSkuSpec.rackSwitch(
                "switch_spine_32p_800g", 260,
                "Spine Switch 32P (800G)", "Spine-Switch 32P (800G)",
                6, true, 2, MBPS_800G, 32, QSFP, MBPS_800G, 0, QSFP, MBPS_800G, 0L,
                163_840, 128_000_000L, 8_400, 380, 580,
                icon(IconArchetype.RACK_SPINE_2U, 6, 2, 32, seed++),
                controlPlaneRecipe("switch_spine_32p_800g", 6, 2, 2, 2, 6, 3, null)
        ));
        skus.add(CatalogSkuSpec.coreRouter(
                "router_core_16p_800g", 261,
                "Core Router 16P (800G)", "Core-Router 16P (800G)",
                6, 4, MBPS_800G, 16, 12_800_000L, 9_200, 420, 640,
                icon(IconArchetype.CORE_ROUTER, 6, 4, 16, seed++),
                controlPlaneRecipe("router_core_16p_800g", 6, 4, 2, 2, 6, 2, MOD + "optic_bus")
        ));

        verifyInternalInvariants(skus);
        return List.copyOf(skus);
    }

    /**
     * Returns the 13 replacement T1-T6 control-plane recipes for existing modules:
     * {@code switch_a_t1..t6}, {@code switch_b_t1..t6}, and {@code router_module}.
     */
    public static List<CatalogRecipeSpec> existingSwitchAndRouterRecipes() {
        List<CatalogRecipeSpec> recipes = new ArrayList<>(13);
        for (int tier = 1; tier <= 6; tier++) {
            int ramCount = (tier >= 6) ? 2 : 1;
            recipes.add(controlPlaneRecipe(
                    "switch_a_t" + tier, tier, 1, ramCount, 1, tier, 1, MOD + "copper_trace"));
            recipes.add(controlPlaneRecipe(
                    "switch_b_t" + tier, tier, 1, ramCount, 1, tier, 1, MOD + "gold_trace"));
        }
        // Existing 1U L3 router bound to T4 with 2x DDR5 RAM.
        recipes.add(controlPlaneRecipe(
                "router_module", 4, 1, 2, 1, 4, 1, MOD + "optic_bus"));
        return List.copyOf(recipes);
    }

    /**
     * Returns the 9 replacement cable recipes with output counts in {@code 8..16}.
     */
    public static List<CatalogRecipeSpec> cableRecipes() {
        return List.of(
                CatalogRecipeSpec.of("cat_6a_10g", 16,
                        item(MOD + "shielded_copper_pair", 1),
                        item(MOD + "transceiver_sfp_plus_10g", 1),
                        item(MC + "blue_dye", 1)),
                CatalogRecipeSpec.of("cat_7_25g", 16,
                        item(MOD + "shielded_copper_pair", 1),
                        item(MOD + "transceiver_sfp28_25g", 1),
                        item(MC + "orange_dye", 1)),
                CatalogRecipeSpec.of("dac_100g", 8,
                        item(MOD + "shielded_copper_pair", 1),
                        item(MOD + "transceiver_qsfp28_100g", 2),
                        item(MC + "black_dye", 1)),
                CatalogRecipeSpec.of("fiber_om4_100g", 12,
                        item(MOD + "optical_fiber_strand", 1),
                        item(MOD + "transceiver_qsfp28_100g", 1),
                        item(MC + "cyan_dye", 1)),
                CatalogRecipeSpec.of("fiber_os2_100g", 12,
                        item(MOD + "optical_fiber_strand", 1),
                        item(MOD + "transceiver_qsfp28_100g", 1),
                        item(MC + "yellow_dye", 1)),
                CatalogRecipeSpec.of("mpo_400g", 8,
                        item(MOD + "optical_fiber_ribbon", 1),
                        item(MOD + "transceiver_qsfp_dd_400g", 1),
                        item(MC + "magenta_dye", 1)),
                CatalogRecipeSpec.of("osfp_800g", 8,
                        item(MOD + "optical_fiber_ribbon", 2),
                        item(MOD + "transceiver_osfp_800g", 1),
                        item(MC + "pink_dye", 1)),
                CatalogRecipeSpec.of("power_cable_230v", 16,
                        item(MC + "copper_ingot", 2),
                        item(MC + "red_dye", 1),
                        item(MC + "black_wool", 1)),
                CatalogRecipeSpec.of("power_cable_48v_dc", 16,
                        item(MC + "copper_ingot", 2),
                        item(MC + "orange_dye", 1),
                        item(MC + "gray_wool", 1))
        );
    }

    private static CatalogRecipeSpec controlPlaneRecipe(
            String outputId,
            int tier,
            int rackUnits,
            int ramCount,
            int asicCount,
            int transceiverTier,
            int transceiverCount,
            String optionalAccentItem
    ) {
        String chassisItem = switch (rackUnits) {
            case 1 -> MOD + "chassis_1u";
            case 2 -> MOD + "chassis_2u";
            case 4 -> MOD + "chassis_4u";
            default -> throw new IllegalArgumentException("Unsupported rack height for " + outputId + ": " + rackUnits);
        };
        List<IngredientEntry> entries = new ArrayList<>(6);
        entries.add(item(chassisItem, 1));
        entries.add(tag(MOD + "cpus/tier_" + tier, 1));
        entries.add(tag(TIER_RAM_TAG[tier - 1], ramCount));
        entries.add(item(MOD + "switch_asic_t" + tier, asicCount));
        entries.add(item(TIER_TRANSCEIVER[transceiverTier - 1], transceiverCount));
        if (optionalAccentItem != null) {
            entries.add(item(optionalAccentItem, 1));
        }
        return new CatalogRecipeSpec(outputId, 1, entries);
    }

    private static CatalogIconStyle icon(
            IconArchetype archetype,
            int tier,
            int formFactorCode,
            int portOrChipCount,
            int variantSeed
    ) {
        return new CatalogIconStyle(
                archetype,
                tier,
                TIER_PRIMARY[tier - 1],
                TIER_SECONDARY[tier - 1],
                formFactorCode,
                portOrChipCount,
                variantSeed
        );
    }

    private static IngredientEntry item(String id, int count) {
        return IngredientEntry.item(id, count);
    }

    private static IngredientEntry tag(String id, int count) {
        return IngredientEntry.tag(id, count);
    }

    private static void verifyInternalInvariants(List<CatalogSkuSpec> skus) {
        Set<Integer> seeds = new HashSet<>();
        Set<String> multisets = new HashSet<>();
        for (CatalogSkuSpec sku : skus) {
            int seed = sku.iconStyle().variantSeed();
            if (seed < 7000 || seed > 7999 || !seeds.add(seed)) {
                throw new IllegalStateException("Invalid or duplicate variantSeed " + seed + " on " + sku.id());
            }
            String key = sku.recipe().canonicalMultisetKey();
            if (!multisets.add(key)) {
                throw new IllegalStateException("Duplicate recipe multiset in build() for " + sku.id() + ": " + key);
            }
        }
    }
}
