package de.mts.beyondstorage.neoforge.catalog;

import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.fabric.SwitchLinkCatalog;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * FML-free single source of truth mapping 100% of registered Beyond Storage items (all 225 legacy
 * items plus all 618 expanded catalog SKUs = 843 total) to exactly one of the six creative tabs.
 */
public final class CreativeTabCatalog {
    public record LegacyCpuMeta(String id, int tier, boolean amdyne, int cores, int clockMhz) {
    }

    private static final List<LegacyCpuMeta> LEGACY_CPUS = List.of(
            new LegacyCpuMeta("cpu_exon_5160", 1, false, 2, 3000),
            new LegacyCpuMeta("cpu_mbc_optra_2356", 1, true, 4, 2300),
            new LegacyCpuMeta("cpu_exon_x5460", 2, false, 4, 3200),
            new LegacyCpuMeta("cpu_exon_e3_1290", 2, false, 4, 4000),
            new LegacyCpuMeta("cpu_mbc_optra_2435", 2, true, 6, 2600),
            new LegacyCpuMeta("cpu_exon_e5_2643_v3", 3, false, 6, 3700),
            new LegacyCpuMeta("cpu_exon_e5_2680", 3, false, 8, 2700),
            new LegacyCpuMeta("cpu_exon_e5_2697_v2", 3, false, 12, 2700),
            new LegacyCpuMeta("cpu_mbc_optra_6276", 3, true, 16, 2300),
            new LegacyCpuMeta("cpu_mbc_epyk_72f3", 4, true, 8, 4100),
            new LegacyCpuMeta("cpu_exon_gold_6244", 4, false, 8, 4400),
            new LegacyCpuMeta("cpu_exon_gold_6248r", 4, false, 24, 3000),
            new LegacyCpuMeta("cpu_exon_plat_8280", 4, false, 28, 2700),
            new LegacyCpuMeta("cpu_mbc_epyk_7543", 4, true, 32, 2800),
            new LegacyCpuMeta("cpu_mbc_epyk_7763", 4, true, 64, 2500),
            new LegacyCpuMeta("cpu_mbc_epyk_4364p", 5, true, 8, 5400),
            new LegacyCpuMeta("cpu_mbc_epyk_9174f", 5, true, 16, 4400),
            new LegacyCpuMeta("cpu_exon_plat_8592", 5, false, 64, 2900),
            new LegacyCpuMeta("cpu_mbc_epyk_9654", 5, true, 96, 3500),
            new LegacyCpuMeta("cpu_mbc_epyk_9754", 5, true, 128, 2300)
    );

    private record OrderedEntry(String id, int sortKeyA, int sortKeyB, int sortKeyC, int sortKeyD) {
    }

    private static final Map<CreativeTabId, List<String>> ITEMS_BY_TAB;
    private static final Map<String, CreativeTabId> TAB_BY_ITEM;
    private static final Map<Integer, List<String>> LEGACY_CPUS_BY_TIER;

    static {
        Map<Integer, List<String>> cpuTiers = new LinkedHashMap<>();
        for (int t = 1; t <= 6; t++) {
            cpuTiers.put(t, new ArrayList<>());
        }
        for (LegacyCpuMeta meta : LEGACY_CPUS) {
            cpuTiers.get(meta.tier()).add(meta.id());
        }
        Map<Integer, List<String>> cpuTiersImm = new LinkedHashMap<>();
        for (int t = 1; t <= 6; t++) {
            cpuTiersImm.put(t, List.copyOf(cpuTiers.get(t)));
        }
        LEGACY_CPUS_BY_TIER = Collections.unmodifiableMap(cpuTiersImm);

        Map<CreativeTabId, List<OrderedEntry>> buckets = new EnumMap<>(CreativeTabId.class);
        for (CreativeTabId tab : CreativeTabId.values()) {
            buckets.put(tab, new ArrayList<>());
        }

        // ---------------------------------------------------------------------
        // 1. INFRASTRUCTURE (legacy)
        // ---------------------------------------------------------------------
        addLegacySeq(buckets.get(CreativeTabId.INFRASTRUCTURE), 0,
                // Racks & bench
                "server_rack", "server_bench",
                // Legacy chassis (9)
                "chassis_1u", "chassis_2u", "chassis_3u", "chassis_4u",
                "chassis_2u_sxm", "chassis_3u_sxm", "chassis_4u_sxm",
                "chassis_4u_blade", "chassis_4u_storage_cluster",
                // Assembled servers (4)
                "server_1u", "server_2u", "server_3u", "server_4u",
                // Backplanes (2) + legacy blades (2)
                "board_blade_backplane", "board_storage_backplane",
                "blade_node_e5", "blade_node_m5",
                // Cooling & power
                "cooling_module_2u", "cooling_tower", "active_cooling_tower",
                "power_module_2u", "power_module_4u", "power_module_8u",
                "power_module_16u", "power_module_creative_8u",
                // Front modules (5)
                "front_blank", "front_fan", "front_bay_lff", "front_bay_sff", "front_bay_nvme",
                // Bezels (10)
                "bezel_proline", "bezel_poweredge", "bezel_thinksys", "bezel_unifi_alu",
                "bezel_obsidian_mesh", "bezel_supermicro", "bezel_cisco_ucs",
                "bezel_fujitsu_primergy", "bezel_ibm_power", "bezel_apple_xserve",
                // Workstations, blocks, creative benchmark
                "rack_terminal", "wafer_press", "condensate_extractor", "research_bay",
                "silica_matrix", "condensate_basin", "silicate_ore", "deepslate_silicate_ore",
                "creative_item_pool", "creative_item_drain",
                // Fluid buckets (3)
                "liquid_monosilicon_bucket", "doped_photonic_fluid_bucket", "dielectric_coolant_bucket",
                // Raw & process materials
                "raw_silicate", "monosilicon_boule", "silicon_wafer", "ceramic_substrate",
                "graphite_heatspreader", "thermal_compound", "copper_trace", "gold_trace",
                "piezo_oscillator", "optic_bus", "interposer_3d",
                // Masks & dies
                "die_mask_logic", "die_mask_memory", "die_mask_compute", "die_mask_optic",
                "logic_die", "memory_die", "compute_die", "optic_die",
                // Recursive compute & storage cores + extractor cores
                "processor_t1", "processor_t2", "processor_t3", "processor_t4", "processor_t5", "processor_t6",
                "storage_cell_t1", "storage_cell_t2", "storage_cell_t3",
                "storage_cell_t4", "storage_cell_t5", "storage_cell_t6",
                "extractor_core_t3", "extractor_core_t4", "extractor_core_t5", "extractor_core_t6"
        );

        // ---------------------------------------------------------------------
        // 2. CPUS (legacy 20) — Tier -> Intrix/Exon before Amdyne/MBC -> Cores -> Clock
        // ---------------------------------------------------------------------
        List<OrderedEntry> cpuList = buckets.get(CreativeTabId.CPUS);
        for (LegacyCpuMeta meta : LEGACY_CPUS) {
            cpuList.add(new OrderedEntry(meta.id(), meta.tier(), meta.amdyne() ? 1 : 0, meta.cores(), meta.clockMhz()));
        }

        // ---------------------------------------------------------------------
        // 3. MAINBOARDS (legacy 12 — backplanes are in INFRASTRUCTURE)
        // ---------------------------------------------------------------------
        List<OrderedEntry> boardList = buckets.get(CreativeTabId.MAINBOARDS);
        boardList.add(new OrderedEntry("board_e1_entry", 90, 0, 0, 0));
        boardList.add(new OrderedEntry("board_m1_entry", 91, 0, 0, 0));
        boardList.add(new OrderedEntry("board_e2_std", 92, 0, 0, 0));
        boardList.add(new OrderedEntry("board_e3_dual", 290, 0, 0, 0));
        boardList.add(new OrderedEntry("board_m3_dual", 291, 0, 0, 0));
        boardList.add(new OrderedEntry("board_m2_std", 292, 0, 0, 0));
        boardList.add(new OrderedEntry("board_e4_ent", 293, 0, 0, 0));
        boardList.add(new OrderedEntry("board_m4_ent", 294, 0, 0, 0));
        boardList.add(new OrderedEntry("board_e5_hyper", 295, 0, 0, 0));
        boardList.add(new OrderedEntry("board_m5_hyper", 296, 0, 0, 0));
        boardList.add(new OrderedEntry("board_sxm2_quad", 490, 0, 0, 0));
        boardList.add(new OrderedEntry("board_sxm5_octa", 491, 0, 0, 0));

        // ---------------------------------------------------------------------
        // 4. MEMORY_STORAGE (legacy RAM 5 + Drives 30 + NVMe carriers 2)
        // ---------------------------------------------------------------------
        List<OrderedEntry> memList = buckets.get(CreativeTabId.MEMORY_STORAGE);
        memList.add(new OrderedEntry("ram_ddr1", 2099, 0, 0, 0));
        memList.add(new OrderedEntry("ram_ddr2", 2199, 0, 0, 0));
        memList.add(new OrderedEntry("ram_ddr3", 2299, 0, 0, 0));
        memList.add(new OrderedEntry("ram_ddr4", 2399, 0, 0, 0));
        memList.add(new OrderedEntry("ram_ddr5", 2499, 0, 0, 0));
        addLegacySeq(memList, 3000,
                "hdd_item_t1", "hdd_item_t2", "hdd_item_t3", "hdd_item_t4", "hdd_item_t5", "hdd_item_t6",
                "hdd_fluid_t1", "hdd_fluid_t2", "hdd_fluid_t3", "hdd_fluid_t4", "hdd_fluid_t5", "hdd_fluid_t6",
                "sata_ssd_item_t1", "sata_ssd_item_t2", "sata_ssd_item_t3",
                "sata_ssd_fluid_t1", "sata_ssd_fluid_t2", "sata_ssd_fluid_t3",
                "sas_ssd_item_t1", "sas_ssd_item_t2", "sas_ssd_item_t3",
                "sas_ssd_fluid_t1", "sas_ssd_fluid_t2", "sas_ssd_fluid_t3",
                "nvme_item_t1", "nvme_item_t2", "nvme_item_t3",
                "nvme_fluid_t1", "nvme_fluid_t2", "nvme_fluid_t3"
        );
        memList.add(new OrderedEntry("card_nvme_carrier_4", 3998, 0, 0, 0));
        memList.add(new OrderedEntry("card_nvme_carrier_8", 3999, 0, 0, 0));

        // ---------------------------------------------------------------------
        // 5. PCIE_EXPANSION (legacy GPUs 15 + HBAs 3 + Expanders 2 + Utility 4)
        // ---------------------------------------------------------------------
        List<OrderedEntry> pcieList = buckets.get(CreativeTabId.PCIE_EXPANSION);
        // LP Single (1U)
        pcieList.add(new OrderedEntry("gpu_vidia_t4", 99, 0, 0, 0));
        // FH Dual
        addLegacySeq(pcieList, 240,
                "gpu_vidia_k80", "gpu_mbc_mi50", "gpu_vidia_p40", "gpu_mbc_mi100",
                "gpu_vidia_v100", "gpu_mbc_mi210", "gpu_vidia_a100", "gpu_vidia_h100",
                "gpu_mbc_mi300x", "gpu_vidia_b200"
        );
        // SXM
        addLegacySeq(pcieList, 340,
                "gpu_vidia_v100_sxm2", "gpu_vidia_a100_sxm", "gpu_vidia_h100_sxm", "gpu_vidia_b200_sxm"
        );
        // HBAs
        addLegacySeq(pcieList, 590, "card_hba_sata_8", "card_hba_sas_16", "card_hba_sas_32");
        // Expanders
        addLegacySeq(pcieList, 690, "card_nvme_expander_8", "card_nvme_expander_16");
        // Utility cards
        addLegacySeq(pcieList, 900,
                "card_clock_overdrive", "card_nic_offload", "card_eco_controller", "card_research_coproc"
        );

        // ---------------------------------------------------------------------
        // 6. NETWORKING — 4 groups:
        //    sortKeyA = 0: blocks, tools, APs, terminals, cable_tray, network_cable, machine_gate, 9 strands
        //    sortKeyA = 1: all switches (sorted by maxPortMbps -> brand.ordinal -> totalPorts -> id)
        //    sortKeyA = 2: all L3 core routers (sorted by rackUnits -> maxPortMbps -> brand.ordinal -> id)
        //    sortKeyA = 3: networking silicon, ASICs, transceivers, raw cable materials
        // ---------------------------------------------------------------------
        List<OrderedEntry> netList = buckets.get(CreativeTabId.NETWORKING);
        addLegacyNetworkingGroup(netList, 0,
                "cable_tray", "network_cable", "network_patch_tool", "machine_gate", "terminal",
                "access_point", "ap_wifi6_1g", "ap_wifi7_10g", "ap_enterprise_25g",
                "network_tablet", "wireless_network_terminal",
                "cat_6a_10g", "cat_7_25g", "dac_100g", "fiber_om4_100g", "fiber_os2_100g",
                "mpo_400g", "osfp_800g", "power_cable_230v", "power_cable_48v_dc"
        );
        for (String legacySwId : List.of(
                "switch_a_t1", "switch_a_t2", "switch_a_t3", "switch_a_t4", "switch_a_t5", "switch_a_t6",
                "switch_b_t1", "switch_b_t2", "switch_b_t3", "switch_b_t4", "switch_b_t5", "switch_b_t6",
                "router_module"
        )) {
            netList.add(orderedSwitchOrRouter(legacySwId));
        }
        addLegacyNetworkingGroup(netList, 3,
                "ap_transceiver_t2", "ap_transceiver_t3", "ap_transceiver_t4",
                "switch_fabric_t1", "switch_fabric_t2", "switch_fabric_t3",
                "switch_fabric_t4", "switch_fabric_t5", "switch_fabric_t6"
        );

        // ---------------------------------------------------------------------
        // Add ALL catalog SKUs (618)
        // ---------------------------------------------------------------------
        for (CatalogSkuSpec sku : MasterHardwareCatalog.allSkus()) {
            if (sku.tab() == CreativeTabId.CPUS) {
                HardwareDefinition def = sku.hardwareDef();
                boolean isAmdyne = sku.iconStyle().archetype() == CatalogIconStyle.IconArchetype.CPU_AMDYNE;
                int cores = (def != null) ? def.stats().cores() : 0;
                int clock = (def != null) ? def.stats().clockMhz() : 0;
                cpuList.add(new OrderedEntry(sku.id(), sku.progressionTier(), isAmdyne ? 1 : 0, cores, clock));
            } else if (sku.tab() == CreativeTabId.NETWORKING) {
                if (sku.switchLink() != null) {
                    netList.add(orderedSwitchOrRouter(sku.id()));
                } else {
                    netList.add(new OrderedEntry(sku.id(), 3, sku.tabSortOrder(), 0, 0));
                }
            } else {
                buckets.get(sku.tab()).add(new OrderedEntry(sku.id(), sku.tabSortOrder(), 0, 0, 0));
            }
        }

        // Sort deterministically & enforce zero duplicates across all 6 tabs
        Comparator<OrderedEntry> cmp = Comparator
                .comparingInt(OrderedEntry::sortKeyA)
                .thenComparingInt(OrderedEntry::sortKeyB)
                .thenComparingInt(OrderedEntry::sortKeyC)
                .thenComparingInt(OrderedEntry::sortKeyD)
                .thenComparing(OrderedEntry::id);

        Map<CreativeTabId, List<String>> byTabImm = new EnumMap<>(CreativeTabId.class);
        Map<String, CreativeTabId> tabByItem = new LinkedHashMap<>();
        for (CreativeTabId tab : CreativeTabId.values()) {
            List<OrderedEntry> entries = buckets.get(tab);
            entries.sort(cmp);
            List<String> ids = new ArrayList<>(entries.size());
            for (OrderedEntry e : entries) {
                CreativeTabId prev = tabByItem.put(e.id(), tab);
                if (prev != null) {
                    throw new IllegalStateException("Item '" + e.id() + "' assigned to multiple tabs: "
                            + prev + " and " + tab);
                }
                ids.add(e.id());
            }
            byTabImm.put(tab, Collections.unmodifiableList(ids));
        }

        ITEMS_BY_TAB = Collections.unmodifiableMap(byTabImm);
        TAB_BY_ITEM = Collections.unmodifiableMap(tabByItem);
    }

    private CreativeTabCatalog() {
    }

    private static void addLegacySeq(List<OrderedEntry> target, int startOrder, String... ids) {
        for (int i = 0; i < ids.length; i++) {
            target.add(new OrderedEntry(ids[i], startOrder + i, 0, 0, 0));
        }
    }

    private static void addLegacyNetworkingGroup(List<OrderedEntry> target, int groupKey, String... ids) {
        for (int i = 0; i < ids.length; i++) {
            target.add(new OrderedEntry(ids[i], groupKey, i, 0, 0));
        }
    }

    private static OrderedEntry orderedSwitchOrRouter(String id) {
        // Ensure MasterHardwareCatalog has registered all rich SwitchLinkSpecs before lookup.
        MasterHardwareCatalog.allSwitchLinkSpecs();
        SwitchLinkCatalog.SwitchLinkSpec spec = SwitchLinkCatalog.lookup(id);
        if (spec == null) {
            return new OrderedEntry(id, 1, 0, 0, 0);
        }
        if (spec.isL3Router()) {
            return new OrderedEntry(id, 2, spec.rackUnits(), spec.primaryPortMbps(), spec.brand().ordinal());
        }
        return new OrderedEntry(id, 1, spec.primaryPortMbps(), spec.brand().ordinal(), spec.totalPorts());
    }

    public static List<String> itemsForTab(CreativeTabId tab) {
        Objects.requireNonNull(tab, "tab");
        return ITEMS_BY_TAB.getOrDefault(tab, List.of());
    }

    public static CreativeTabId tabForItem(String id) {
        Objects.requireNonNull(id, "id");
        String key = id.startsWith("beyondstorage:") ? id.substring("beyondstorage:".length()) : id;
        return TAB_BY_ITEM.get(key);
    }

    public static Map<CreativeTabId, List<String>> allTabs() {
        return ITEMS_BY_TAB;
    }

    public static List<String> legacyCpusForTier(int tier) {
        return LEGACY_CPUS_BY_TIER.getOrDefault(tier, List.of());
    }

    public static List<String> legacyRamIds() {
        return List.of("ram_ddr1", "ram_ddr2", "ram_ddr3", "ram_ddr4", "ram_ddr5");
    }
}
