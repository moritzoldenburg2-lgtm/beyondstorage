package de.mts.beyondstorage.neoforge.registry;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.catalog.CatalogSkuSpec;
import de.mts.beyondstorage.neoforge.catalog.MasterHardwareCatalog;
import de.mts.beyondstorage.neoforge.hardware.DriveStackingLogic;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Registers all Beyond Storage items:
 * <ul>
 *     <li>15 {@link BlockItem}s (every block in {@link ModBlocks} except {@code silicon_stalactite})</li>
 *     <li>3 fluid {@link BucketItem}s</li>
 *     <li>9 raw chassis + 4 assembled servers + 5 front modules + 16 boards/blades + 20 CPUs + 5 RAM + 15 GPUs
 *     + 11 PCIe cards + 30 drives + 18 rack infrastructure modules + 8 peripherals/upgrades
 *     + 10 cosmetic bezels + 37 explicitly named industrial intermediates = 188 standalone items</li>
 * </ul>
 * Total registered items: 206.
 */
public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(BeyondStorageMod.MOD_ID);

    // -------------------------------------------------------------------------
    // BlockItems (15) — silicon_stalactite intentionally has NO BlockItem
    // -------------------------------------------------------------------------
    public static final DeferredItem<BlockItem> SERVER_RACK = ITEMS.registerSimpleBlockItem(ModBlocks.SERVER_RACK);
    public static final DeferredItem<BlockItem> COOLING_TOWER = ITEMS.registerSimpleBlockItem(ModBlocks.COOLING_TOWER);
    public static final DeferredItem<BlockItem> ACTIVE_COOLING_TOWER = ITEMS.registerSimpleBlockItem(ModBlocks.ACTIVE_COOLING_TOWER);
    public static final DeferredItem<BlockItem> NETWORK_CABLE = ITEMS.registerSimpleBlockItem(ModBlocks.NETWORK_CABLE);
    public static final DeferredItem<BlockItem> CABLE_TRAY = ITEMS.registerSimpleBlockItem(ModBlocks.CABLE_TRAY);
    public static final DeferredItem<BlockItem> MACHINE_GATE =
            ITEMS.registerItem("machine_gate", props -> new de.mts.beyondstorage.neoforge.item.MachineGateItem(ModBlocks.MACHINE_GATE.get(), props));
    public static final DeferredItem<BlockItem> TERMINAL = ITEMS.registerSimpleBlockItem(ModBlocks.TERMINAL);
    public static final DeferredItem<BlockItem> ACCESS_POINT = ITEMS.registerSimpleBlockItem(ModBlocks.ACCESS_POINT);
    public static final DeferredItem<BlockItem> AP_WIFI6_1G = ITEMS.registerSimpleBlockItem(ModBlocks.AP_WIFI6_1G);
    public static final DeferredItem<BlockItem> AP_WIFI7_10G = ITEMS.registerSimpleBlockItem(ModBlocks.AP_WIFI7_10G);
    public static final DeferredItem<BlockItem> AP_ENTERPRISE_25G = ITEMS.registerSimpleBlockItem(ModBlocks.AP_ENTERPRISE_25G);
    public static final DeferredItem<BlockItem> SERVER_BENCH = ITEMS.registerSimpleBlockItem(ModBlocks.SERVER_BENCH);
    public static final DeferredItem<BlockItem> RESEARCH_BAY = ITEMS.registerSimpleBlockItem(ModBlocks.RESEARCH_BAY);
    public static final DeferredItem<BlockItem> WAFER_PRESS = ITEMS.registerSimpleBlockItem(ModBlocks.WAFER_PRESS);
    public static final DeferredItem<BlockItem> CONDENSATE_EXTRACTOR = ITEMS.registerSimpleBlockItem(ModBlocks.CONDENSATE_EXTRACTOR);

    public static final DeferredItem<BlockItem> SILICA_MATRIX = ITEMS.registerSimpleBlockItem(ModBlocks.SILICA_MATRIX);
    public static final DeferredItem<BlockItem> CONDENSATE_BASIN = ITEMS.registerSimpleBlockItem(ModBlocks.CONDENSATE_BASIN);
    public static final DeferredItem<BlockItem> SILICATE_ORE = ITEMS.registerSimpleBlockItem(ModBlocks.SILICATE_ORE);
    public static final DeferredItem<BlockItem> DEEPSLATE_SILICATE_ORE = ITEMS.registerSimpleBlockItem(ModBlocks.DEEPSLATE_SILICATE_ORE);
    public static final DeferredItem<BlockItem> CREATIVE_ITEM_POOL = ITEMS.registerSimpleBlockItem(ModBlocks.CREATIVE_ITEM_POOL);
    public static final DeferredItem<BlockItem> CREATIVE_ITEM_DRAIN = ITEMS.registerSimpleBlockItem(ModBlocks.CREATIVE_ITEM_DRAIN);

    // -------------------------------------------------------------------------
    // Fluid Buckets (3)
    // -------------------------------------------------------------------------
    public static final DeferredItem<BucketItem> LIQUID_MONOSILICON_BUCKET =
            bucket("liquid_monosilicon_bucket", ModFluids.LIQUID_MONOSILICON_SOURCE);
    public static final DeferredItem<BucketItem> DOPED_PHOTONIC_FLUID_BUCKET =
            bucket("doped_photonic_fluid_bucket", ModFluids.DOPED_PHOTONIC_FLUID_SOURCE);
    public static final DeferredItem<BucketItem> DIELECTRIC_COOLANT_BUCKET =
            bucket("dielectric_coolant_bucket", ModFluids.DIELECTRIC_COOLANT_SOURCE);

    // -------------------------------------------------------------------------
    // Raw Chassis (9)
    // -------------------------------------------------------------------------
    public static final DeferredItem<Item> CHASSIS_1U = simple("chassis_1u");
    public static final DeferredItem<Item> CHASSIS_2U = simple("chassis_2u");
    public static final DeferredItem<Item> CHASSIS_3U = simple("chassis_3u");
    public static final DeferredItem<Item> CHASSIS_4U = simple("chassis_4u");
    public static final DeferredItem<Item> CHASSIS_2U_SXM = simple("chassis_2u_sxm");
    public static final DeferredItem<Item> CHASSIS_3U_SXM = simple("chassis_3u_sxm");
    public static final DeferredItem<Item> CHASSIS_4U_SXM = simple("chassis_4u_sxm");
    public static final DeferredItem<Item> CHASSIS_4U_BLADE = simple("chassis_4u_blade");
    public static final DeferredItem<Item> CHASSIS_4U_STORAGE_CLUSTER = simple("chassis_4u_storage_cluster");

    // -------------------------------------------------------------------------
    // Server Front Modules (5)
    // -------------------------------------------------------------------------
    public static final DeferredItem<Item> FRONT_BLANK = simple("front_blank");
    public static final DeferredItem<Item> FRONT_FAN = simple("front_fan");
    public static final DeferredItem<Item> FRONT_BAY_LFF = simple("front_bay_lff");
    public static final DeferredItem<Item> FRONT_BAY_SFF = simple("front_bay_sff");
    public static final DeferredItem<Item> FRONT_BAY_NVME = simple("front_bay_nvme");

    // -------------------------------------------------------------------------
    // Assembled Servers (4, stacksTo(1)) — excluded from Creative Tabs when empty
    // -------------------------------------------------------------------------
    public static final DeferredItem<Item> SERVER_1U = single("server_1u");
    public static final DeferredItem<Item> SERVER_2U = single("server_2u");
    public static final DeferredItem<Item> SERVER_3U = single("server_3u");
    public static final DeferredItem<Item> SERVER_4U = single("server_4u");

    // -------------------------------------------------------------------------
    // Motherboards & Blade Nodes (16)
    // -------------------------------------------------------------------------
    public static final DeferredItem<Item> BOARD_E1_ENTRY = simple("board_e1_entry");
    public static final DeferredItem<Item> BOARD_M1_ENTRY = simple("board_m1_entry");
    public static final DeferredItem<Item> BOARD_E2_STD = simple("board_e2_std");
    public static final DeferredItem<Item> BOARD_M2_STD = simple("board_m2_std");
    public static final DeferredItem<Item> BOARD_E3_DUAL = simple("board_e3_dual");
    public static final DeferredItem<Item> BOARD_M3_DUAL = simple("board_m3_dual");
    public static final DeferredItem<Item> BOARD_E4_ENT = simple("board_e4_ent");
    public static final DeferredItem<Item> BOARD_M4_ENT = simple("board_m4_ent");
    public static final DeferredItem<Item> BOARD_E5_HYPER = simple("board_e5_hyper");
    public static final DeferredItem<Item> BOARD_M5_HYPER = simple("board_m5_hyper");
    public static final DeferredItem<Item> BOARD_SXM2_QUAD = simple("board_sxm2_quad");
    public static final DeferredItem<Item> BOARD_SXM5_OCTA = simple("board_sxm5_octa");
    public static final DeferredItem<Item> BOARD_BLADE_BACKPLANE = simple("board_blade_backplane");
    public static final DeferredItem<Item> BOARD_STORAGE_BACKPLANE = simple("board_storage_backplane");
    public static final DeferredItem<Item> BLADE_NODE_E5 = single("blade_node_e5");
    public static final DeferredItem<Item> BLADE_NODE_M5 = single("blade_node_m5");

    // -------------------------------------------------------------------------
    // CPUs (20)
    // -------------------------------------------------------------------------
    public static final DeferredItem<Item> CPU_EXON_5160 = simple("cpu_exon_5160");
    public static final DeferredItem<Item> CPU_MBC_OPTRA_2356 = simple("cpu_mbc_optra_2356");
    public static final DeferredItem<Item> CPU_EXON_X5460 = simple("cpu_exon_x5460");
    public static final DeferredItem<Item> CPU_MBC_OPTRA_2435 = simple("cpu_mbc_optra_2435");
    public static final DeferredItem<Item> CPU_EXON_E5_2680 = simple("cpu_exon_e5_2680");
    public static final DeferredItem<Item> CPU_EXON_E5_2697_V2 = simple("cpu_exon_e5_2697_v2");
    public static final DeferredItem<Item> CPU_MBC_OPTRA_6276 = simple("cpu_mbc_optra_6276");
    public static final DeferredItem<Item> CPU_EXON_GOLD_6248R = simple("cpu_exon_gold_6248r");
    public static final DeferredItem<Item> CPU_EXON_PLAT_8280 = simple("cpu_exon_plat_8280");
    public static final DeferredItem<Item> CPU_MBC_EPYK_7543 = simple("cpu_mbc_epyk_7543");
    public static final DeferredItem<Item> CPU_MBC_EPYK_7763 = simple("cpu_mbc_epyk_7763");
    public static final DeferredItem<Item> CPU_EXON_PLAT_8592 = simple("cpu_exon_plat_8592");
    public static final DeferredItem<Item> CPU_MBC_EPYK_9654 = simple("cpu_mbc_epyk_9654");
    public static final DeferredItem<Item> CPU_MBC_EPYK_9754 = simple("cpu_mbc_epyk_9754");
    public static final DeferredItem<Item> CPU_EXON_E3_1290 = simple("cpu_exon_e3_1290");
    public static final DeferredItem<Item> CPU_EXON_E5_2643_V3 = simple("cpu_exon_e5_2643_v3");
    public static final DeferredItem<Item> CPU_MBC_EPYK_72F3 = simple("cpu_mbc_epyk_72f3");
    public static final DeferredItem<Item> CPU_EXON_GOLD_6244 = simple("cpu_exon_gold_6244");
    public static final DeferredItem<Item> CPU_MBC_EPYK_9174F = simple("cpu_mbc_epyk_9174f");
    public static final DeferredItem<Item> CPU_MBC_EPYK_4364P = simple("cpu_mbc_epyk_4364p");

    // -------------------------------------------------------------------------
    // RAM (5)
    // -------------------------------------------------------------------------
    public static final DeferredItem<Item> RAM_DDR1 = simple("ram_ddr1");
    public static final DeferredItem<Item> RAM_DDR2 = simple("ram_ddr2");
    public static final DeferredItem<Item> RAM_DDR3 = simple("ram_ddr3");
    public static final DeferredItem<Item> RAM_DDR4 = simple("ram_ddr4");
    public static final DeferredItem<Item> RAM_DDR5 = simple("ram_ddr5");

    // -------------------------------------------------------------------------
    // GPUs (15)
    // -------------------------------------------------------------------------
    public static final DeferredItem<Item> GPU_VIDIA_T4 = simple("gpu_vidia_t4");
    public static final DeferredItem<Item> GPU_VIDIA_K80 = simple("gpu_vidia_k80");
    public static final DeferredItem<Item> GPU_MBC_MI50 = simple("gpu_mbc_mi50");
    public static final DeferredItem<Item> GPU_VIDIA_P40 = simple("gpu_vidia_p40");
    public static final DeferredItem<Item> GPU_MBC_MI100 = simple("gpu_mbc_mi100");
    public static final DeferredItem<Item> GPU_VIDIA_V100 = simple("gpu_vidia_v100");
    public static final DeferredItem<Item> GPU_MBC_MI210 = simple("gpu_mbc_mi210");
    public static final DeferredItem<Item> GPU_VIDIA_A100 = simple("gpu_vidia_a100");
    public static final DeferredItem<Item> GPU_VIDIA_H100 = simple("gpu_vidia_h100");
    public static final DeferredItem<Item> GPU_MBC_MI300X = simple("gpu_mbc_mi300x");
    public static final DeferredItem<Item> GPU_VIDIA_B200 = simple("gpu_vidia_b200");
    public static final DeferredItem<Item> GPU_VIDIA_V100_SXM2 = simple("gpu_vidia_v100_sxm2");
    public static final DeferredItem<Item> GPU_VIDIA_A100_SXM = simple("gpu_vidia_a100_sxm");
    public static final DeferredItem<Item> GPU_VIDIA_H100_SXM = simple("gpu_vidia_h100_sxm");
    public static final DeferredItem<Item> GPU_VIDIA_B200_SXM = simple("gpu_vidia_b200_sxm");

    // -------------------------------------------------------------------------
    // PCIe Expansion Cards (11)
    // -------------------------------------------------------------------------
    public static final DeferredItem<Item> CARD_HBA_SATA_8 = simple("card_hba_sata_8");
    public static final DeferredItem<Item> CARD_HBA_SAS_16 = simple("card_hba_sas_16");
    public static final DeferredItem<Item> CARD_HBA_SAS_32 = simple("card_hba_sas_32");
    public static final DeferredItem<Item> CARD_NVME_EXPANDER_8 = simple("card_nvme_expander_8");
    public static final DeferredItem<Item> CARD_NVME_EXPANDER_16 = simple("card_nvme_expander_16");
    public static final DeferredItem<Item> CARD_NVME_CARRIER_4 = simple("card_nvme_carrier_4");
    public static final DeferredItem<Item> CARD_NVME_CARRIER_8 = simple("card_nvme_carrier_8");
    public static final DeferredItem<Item> CARD_CLOCK_OVERDRIVE = simple("card_clock_overdrive");
    public static final DeferredItem<Item> CARD_NIC_OFFLOAD = simple("card_nic_offload");
    public static final DeferredItem<Item> CARD_ECO_CONTROLLER = simple("card_eco_controller");
    public static final DeferredItem<Item> CARD_RESEARCH_COPROC = simple("card_research_coproc");

    // -------------------------------------------------------------------------
    // Storage Drives (30, stacksTo(64) when empty; bound drives set MAX_STACK_SIZE=1)
    // -------------------------------------------------------------------------
    public static final DeferredItem<Item> HDD_ITEM_T1 = drive("hdd_item_t1");
    public static final DeferredItem<Item> HDD_ITEM_T2 = drive("hdd_item_t2");
    public static final DeferredItem<Item> HDD_ITEM_T3 = drive("hdd_item_t3");
    public static final DeferredItem<Item> HDD_ITEM_T4 = drive("hdd_item_t4");
    public static final DeferredItem<Item> HDD_ITEM_T5 = drive("hdd_item_t5");
    public static final DeferredItem<Item> HDD_ITEM_T6 = drive("hdd_item_t6");
    public static final DeferredItem<Item> HDD_FLUID_T1 = drive("hdd_fluid_t1");
    public static final DeferredItem<Item> HDD_FLUID_T2 = drive("hdd_fluid_t2");
    public static final DeferredItem<Item> HDD_FLUID_T3 = drive("hdd_fluid_t3");
    public static final DeferredItem<Item> HDD_FLUID_T4 = drive("hdd_fluid_t4");
    public static final DeferredItem<Item> HDD_FLUID_T5 = drive("hdd_fluid_t5");
    public static final DeferredItem<Item> HDD_FLUID_T6 = drive("hdd_fluid_t6");

    public static final DeferredItem<Item> SATA_SSD_ITEM_T1 = drive("sata_ssd_item_t1");
    public static final DeferredItem<Item> SATA_SSD_ITEM_T2 = drive("sata_ssd_item_t2");
    public static final DeferredItem<Item> SATA_SSD_ITEM_T3 = drive("sata_ssd_item_t3");
    public static final DeferredItem<Item> SATA_SSD_FLUID_T1 = drive("sata_ssd_fluid_t1");
    public static final DeferredItem<Item> SATA_SSD_FLUID_T2 = drive("sata_ssd_fluid_t2");
    public static final DeferredItem<Item> SATA_SSD_FLUID_T3 = drive("sata_ssd_fluid_t3");

    public static final DeferredItem<Item> SAS_SSD_ITEM_T1 = drive("sas_ssd_item_t1");
    public static final DeferredItem<Item> SAS_SSD_ITEM_T2 = drive("sas_ssd_item_t2");
    public static final DeferredItem<Item> SAS_SSD_ITEM_T3 = drive("sas_ssd_item_t3");
    public static final DeferredItem<Item> SAS_SSD_FLUID_T1 = drive("sas_ssd_fluid_t1");
    public static final DeferredItem<Item> SAS_SSD_FLUID_T2 = drive("sas_ssd_fluid_t2");
    public static final DeferredItem<Item> SAS_SSD_FLUID_T3 = drive("sas_ssd_fluid_t3");

    public static final DeferredItem<Item> NVME_ITEM_T1 = drive("nvme_item_t1");
    public static final DeferredItem<Item> NVME_ITEM_T2 = drive("nvme_item_t2");
    public static final DeferredItem<Item> NVME_ITEM_T3 = drive("nvme_item_t3");
    public static final DeferredItem<Item> NVME_FLUID_T1 = drive("nvme_fluid_t1");
    public static final DeferredItem<Item> NVME_FLUID_T2 = drive("nvme_fluid_t2");
    public static final DeferredItem<Item> NVME_FLUID_T3 = drive("nvme_fluid_t3");

    // -------------------------------------------------------------------------
    // Rack Infrastructure (18, stacksTo(1))
    // -------------------------------------------------------------------------
    public static final DeferredItem<Item> SWITCH_A_T1 = single("switch_a_t1");
    public static final DeferredItem<Item> SWITCH_A_T2 = single("switch_a_t2");
    public static final DeferredItem<Item> SWITCH_A_T3 = single("switch_a_t3");
    public static final DeferredItem<Item> SWITCH_A_T4 = single("switch_a_t4");
    public static final DeferredItem<Item> SWITCH_A_T5 = single("switch_a_t5");
    public static final DeferredItem<Item> SWITCH_A_T6 = single("switch_a_t6");
    public static final DeferredItem<Item> SWITCH_B_T1 = single("switch_b_t1");
    public static final DeferredItem<Item> SWITCH_B_T2 = single("switch_b_t2");
    public static final DeferredItem<Item> SWITCH_B_T3 = single("switch_b_t3");
    public static final DeferredItem<Item> SWITCH_B_T4 = single("switch_b_t4");
    public static final DeferredItem<Item> SWITCH_B_T5 = single("switch_b_t5");
    public static final DeferredItem<Item> SWITCH_B_T6 = single("switch_b_t6");
    public static final DeferredItem<Item> ROUTER_MODULE = single("router_module");
    public static final DeferredItem<Item> RACK_TERMINAL = single("rack_terminal");
    public static final DeferredItem<Item> COOLING_MODULE_2U = single("cooling_module_2u");
    public static final DeferredItem<Item> POWER_MODULE_2U = single("power_module_2u");
    public static final DeferredItem<Item> POWER_MODULE_4U = single("power_module_4u");
    public static final DeferredItem<Item> POWER_MODULE_8U = single("power_module_8u");
    public static final DeferredItem<Item> POWER_MODULE_16U = single("power_module_16u");
    public static final DeferredItem<Item> POWER_MODULE_CREATIVE_8U = single("power_module_creative_8u");

    // -------------------------------------------------------------------------
    // Peripherals & Upgrades (8)
    // -------------------------------------------------------------------------
    public static final DeferredItem<Item> AP_TRANSCEIVER_T2 = simple("ap_transceiver_t2");
    public static final DeferredItem<Item> AP_TRANSCEIVER_T3 = simple("ap_transceiver_t3");
    public static final DeferredItem<Item> AP_TRANSCEIVER_T4 = simple("ap_transceiver_t4");
    public static final DeferredItem<Item> EXTRACTOR_CORE_T3 = simple("extractor_core_t3");
    public static final DeferredItem<Item> EXTRACTOR_CORE_T4 = simple("extractor_core_t4");
    public static final DeferredItem<Item> EXTRACTOR_CORE_T5 = simple("extractor_core_t5");
    public static final DeferredItem<Item> EXTRACTOR_CORE_T6 = simple("extractor_core_t6");
    public static final DeferredItem<de.mts.beyondstorage.neoforge.item.NetworkTabletItem> NETWORK_TABLET =
            ITEMS.registerItem("network_tablet", de.mts.beyondstorage.neoforge.item.NetworkTabletItem::new, p -> p.stacksTo(1));
    public static final DeferredItem<de.mts.beyondstorage.neoforge.item.NetworkPatchToolItem> NETWORK_PATCH_TOOL =
            ITEMS.registerItem("network_patch_tool", de.mts.beyondstorage.neoforge.item.NetworkPatchToolItem::new, p -> p.stacksTo(1));
    public static final DeferredItem<de.mts.beyondstorage.neoforge.item.WirelessNetworkTerminalItem> WIRELESS_NETWORK_TERMINAL =
            ITEMS.registerItem("wireless_network_terminal", de.mts.beyondstorage.neoforge.item.WirelessNetworkTerminalItem::new, p -> p.stacksTo(1));

    // -------------------------------------------------------------------------
    // Industrial Intermediates (37 explicitly listed IDs)
    // -------------------------------------------------------------------------
    public static final DeferredItem<Item> RAW_SILICATE = simple("raw_silicate");
    public static final DeferredItem<Item> MONOSILICON_BOULE = simple("monosilicon_boule");
    public static final DeferredItem<Item> SILICON_WAFER = simple("silicon_wafer");
    public static final DeferredItem<Item> CERAMIC_SUBSTRATE = simple("ceramic_substrate");
    public static final DeferredItem<Item> GRAPHITE_HEATSPREADER = simple("graphite_heatspreader");
    public static final DeferredItem<Item> THERMAL_COMPOUND = simple("thermal_compound");
    public static final DeferredItem<Item> COPPER_TRACE = simple("copper_trace");
    public static final DeferredItem<Item> GOLD_TRACE = simple("gold_trace");
    public static final DeferredItem<Item> PIEZO_OSCILLATOR = simple("piezo_oscillator");
    public static final DeferredItem<Item> OPTIC_BUS = simple("optic_bus");
    public static final DeferredItem<Item> INTERPOSER_3D = simple("interposer_3d");
    public static final DeferredItem<Item> DIE_MASK_LOGIC = simple("die_mask_logic");
    public static final DeferredItem<Item> DIE_MASK_MEMORY = simple("die_mask_memory");
    public static final DeferredItem<Item> DIE_MASK_COMPUTE = simple("die_mask_compute");
    public static final DeferredItem<Item> DIE_MASK_OPTIC = simple("die_mask_optic");
    public static final DeferredItem<Item> LOGIC_DIE = simple("logic_die");
    public static final DeferredItem<Item> MEMORY_DIE = simple("memory_die");
    public static final DeferredItem<Item> COMPUTE_DIE = simple("compute_die");
    public static final DeferredItem<Item> OPTIC_DIE = simple("optic_die");
    public static final DeferredItem<Item> PROCESSOR_T1 = simple("processor_t1");
    public static final DeferredItem<Item> PROCESSOR_T2 = simple("processor_t2");
    public static final DeferredItem<Item> PROCESSOR_T3 = simple("processor_t3");
    public static final DeferredItem<Item> PROCESSOR_T4 = simple("processor_t4");
    public static final DeferredItem<Item> PROCESSOR_T5 = simple("processor_t5");
    public static final DeferredItem<Item> PROCESSOR_T6 = simple("processor_t6");
    public static final DeferredItem<Item> STORAGE_CELL_T1 = simple("storage_cell_t1");
    public static final DeferredItem<Item> STORAGE_CELL_T2 = simple("storage_cell_t2");
    public static final DeferredItem<Item> STORAGE_CELL_T3 = simple("storage_cell_t3");
    public static final DeferredItem<Item> STORAGE_CELL_T4 = simple("storage_cell_t4");
    public static final DeferredItem<Item> STORAGE_CELL_T5 = simple("storage_cell_t5");
    public static final DeferredItem<Item> STORAGE_CELL_T6 = simple("storage_cell_t6");
    public static final DeferredItem<Item> SWITCH_FABRIC_T1 = simple("switch_fabric_t1");
    public static final DeferredItem<Item> SWITCH_FABRIC_T2 = simple("switch_fabric_t2");
    public static final DeferredItem<Item> SWITCH_FABRIC_T3 = simple("switch_fabric_t3");
    public static final DeferredItem<Item> SWITCH_FABRIC_T4 = simple("switch_fabric_t4");
    public static final DeferredItem<Item> SWITCH_FABRIC_T5 = simple("switch_fabric_t5");
    public static final DeferredItem<Item> SWITCH_FABRIC_T6 = simple("switch_fabric_t6");

    // -------------------------------------------------------------------------
    // Cosmetic Server Front Bezels (10)
    // -------------------------------------------------------------------------
    public static final DeferredItem<Item> BEZEL_PROLINE = simple("bezel_proline");
    public static final DeferredItem<Item> BEZEL_POWEREDGE = simple("bezel_poweredge");
    public static final DeferredItem<Item> BEZEL_THINKSYS = simple("bezel_thinksys");
    public static final DeferredItem<Item> BEZEL_UNIFI_ALU = simple("bezel_unifi_alu");
    public static final DeferredItem<Item> BEZEL_OBSIDIAN_MESH = simple("bezel_obsidian_mesh");
    public static final DeferredItem<Item> BEZEL_SUPERMICRO = simple("bezel_supermicro");
    public static final DeferredItem<Item> BEZEL_CISCO_UCS = simple("bezel_cisco_ucs");
    public static final DeferredItem<Item> BEZEL_FUJITSU_PRIMERGY = simple("bezel_fujitsu_primergy");
    public static final DeferredItem<Item> BEZEL_IBM_POWER = simple("bezel_ibm_power");
    public static final DeferredItem<Item> BEZEL_APPLE_XSERVE = simple("bezel_apple_xserve");

    // -------------------------------------------------------------------------
    // Structured Cabling Strands (9, stacksTo(64), matching CablePalette IDs)
    // -------------------------------------------------------------------------
    public static final DeferredItem<Item> CAT_6A_10G = cableStrand("cat_6a_10g");
    public static final DeferredItem<Item> CAT_7_25G = cableStrand("cat_7_25g");
    public static final DeferredItem<Item> DAC_100G = cableStrand("dac_100g");
    public static final DeferredItem<Item> FIBER_OM4_100G = cableStrand("fiber_om4_100g");
    public static final DeferredItem<Item> FIBER_OS2_100G = cableStrand("fiber_os2_100g");
    public static final DeferredItem<Item> MPO_400G = cableStrand("mpo_400g");
    public static final DeferredItem<Item> OSFP_800G = cableStrand("osfp_800g");
    public static final DeferredItem<Item> POWER_CABLE_230V = cableStrand("power_cable_230v");
    public static final DeferredItem<Item> POWER_CABLE_48V_DC = cableStrand("power_cable_48v_dc");

    // -------------------------------------------------------------------------
    // Expanded Hardware Catalog SKUs (518 items registered dynamically)
    // -------------------------------------------------------------------------
    public static final Map<String, DeferredItem<Item>> CATALOG_ITEMS = registerCatalogItems();

    private static Map<String, DeferredItem<Item>> registerCatalogItems() {
        Map<String, DeferredItem<Item>> map = new LinkedHashMap<>();
        for (CatalogSkuSpec sku : MasterHardwareCatalog.allSkus()) {
            int maxStack = sku.maxStackSize();
            DeferredItem<Item> registered = (maxStack == 64)
                    ? ITEMS.registerSimpleItem(sku.id())
                    : ITEMS.registerSimpleItem(sku.id(), p -> p.stacksTo(maxStack));
            map.put(sku.id(), registered);
        }
        return Collections.unmodifiableMap(map);
    }

    // Ordered display lists for CreativeModeTabs matching Design-Freeze v1.0
    // (excluding silicon_stalactite and empty server_1u..4u).
    public static final List<DeferredItem<? extends Item>> HARDWARE_TAB_ITEMS = List.of(
            // 1. Infrastruktur & Rack (8)
            SERVER_RACK, COOLING_TOWER, ACTIVE_COOLING_TOWER, NETWORK_CABLE, CABLE_TRAY, MACHINE_GATE, TERMINAL, ACCESS_POINT,
            // 1b. Strukturierte Verkabelung (9)
            CAT_6A_10G, CAT_7_25G, DAC_100G, FIBER_OM4_100G, FIBER_OS2_100G,
            MPO_400G, OSFP_800G, POWER_CABLE_230V, POWER_CABLE_48V_DC,
            // 2. Workstations & Verarbeitung (6)
            SERVER_BENCH, RESEARCH_BAY, WAFER_PRESS, CONDENSATE_EXTRACTOR, SILICA_MATRIX, CONDENSATE_BASIN,
            // 3. Rack-Module (20)
            SWITCH_A_T1, SWITCH_A_T2, SWITCH_A_T3, SWITCH_A_T4, SWITCH_A_T5, SWITCH_A_T6,
            SWITCH_B_T1, SWITCH_B_T2, SWITCH_B_T3, SWITCH_B_T4, SWITCH_B_T5, SWITCH_B_T6,
            ROUTER_MODULE, RACK_TERMINAL, COOLING_MODULE_2U,
            POWER_MODULE_2U, POWER_MODULE_4U, POWER_MODULE_8U, POWER_MODULE_16U, POWER_MODULE_CREATIVE_8U,
            CREATIVE_ITEM_POOL, CREATIVE_ITEM_DRAIN,
            // 4. Peripherie & Upgrades (8)
            NETWORK_TABLET,
            AP_TRANSCEIVER_T2, AP_TRANSCEIVER_T3, AP_TRANSCEIVER_T4,
            EXTRACTOR_CORE_T3, EXTRACTOR_CORE_T4, EXTRACTOR_CORE_T5, EXTRACTOR_CORE_T6,
            // 5. Server-Chassis (9)
            CHASSIS_1U, CHASSIS_2U, CHASSIS_3U, CHASSIS_4U,
            CHASSIS_2U_SXM, CHASSIS_3U_SXM, CHASSIS_4U_SXM, CHASSIS_4U_BLADE, CHASSIS_4U_STORAGE_CLUSTER,
            // 6. Serverfront-Module (5)
            FRONT_BLANK, FRONT_FAN, FRONT_BAY_LFF, FRONT_BAY_SFF, FRONT_BAY_NVME,
            // 7. Platinen & Blade-Nodes (16)
            BOARD_E1_ENTRY, BOARD_M1_ENTRY, BOARD_E2_STD, BOARD_M2_STD,
            BOARD_E3_DUAL, BOARD_M3_DUAL, BOARD_E4_ENT, BOARD_M4_ENT,
            BOARD_E5_HYPER, BOARD_M5_HYPER, BOARD_SXM2_QUAD, BOARD_SXM5_OCTA,
            BOARD_BLADE_BACKPLANE, BOARD_STORAGE_BACKPLANE, BLADE_NODE_E5, BLADE_NODE_M5,
            // 8. CPUs chronologisch nach Gen 1–5 (20)
            // Gen 1
            CPU_EXON_5160, CPU_MBC_OPTRA_2356,
            // Gen 2
            CPU_EXON_X5460, CPU_EXON_E3_1290, CPU_MBC_OPTRA_2435,
            // Gen 3
            CPU_EXON_E5_2643_V3, CPU_EXON_E5_2680, CPU_EXON_E5_2697_V2, CPU_MBC_OPTRA_6276,
            // Gen 4
            CPU_EXON_GOLD_6244, CPU_EXON_GOLD_6248R, CPU_EXON_PLAT_8280,
            CPU_MBC_EPYK_72F3, CPU_MBC_EPYK_7543, CPU_MBC_EPYK_7763,
            // Gen 5
            CPU_EXON_PLAT_8592, CPU_MBC_EPYK_4364P, CPU_MBC_EPYK_9174F, CPU_MBC_EPYK_9654, CPU_MBC_EPYK_9754,
            // 9. Arbeitsspeicher (5)
            RAM_DDR1, RAM_DDR2, RAM_DDR3, RAM_DDR4, RAM_DDR5,
            // 10. GPUs (15)
            GPU_VIDIA_T4, GPU_VIDIA_K80, GPU_MBC_MI50, GPU_VIDIA_P40, GPU_MBC_MI100,
            GPU_VIDIA_V100, GPU_MBC_MI210, GPU_VIDIA_A100, GPU_VIDIA_H100, GPU_MBC_MI300X,
            GPU_VIDIA_B200, GPU_VIDIA_V100_SXM2, GPU_VIDIA_A100_SXM, GPU_VIDIA_H100_SXM, GPU_VIDIA_B200_SXM,
            // 11. Erweiterungs-/HBA-/NVMe-Carrier-Karten (11)
            CARD_HBA_SATA_8, CARD_HBA_SAS_16, CARD_HBA_SAS_32,
            CARD_NVME_EXPANDER_8, CARD_NVME_EXPANDER_16,
            CARD_NVME_CARRIER_4, CARD_NVME_CARRIER_8,
            CARD_CLOCK_OVERDRIVE, CARD_NIC_OFFLOAD, CARD_ECO_CONTROLLER, CARD_RESEARCH_COPROC,
            // 12. Speicher-Drives (30)
            // HDD Item/Fluid T1-T6
            HDD_ITEM_T1, HDD_ITEM_T2, HDD_ITEM_T3, HDD_ITEM_T4, HDD_ITEM_T5, HDD_ITEM_T6,
            HDD_FLUID_T1, HDD_FLUID_T2, HDD_FLUID_T3, HDD_FLUID_T4, HDD_FLUID_T5, HDD_FLUID_T6,
            // SATA SSD Item/Fluid T1-T3
            SATA_SSD_ITEM_T1, SATA_SSD_ITEM_T2, SATA_SSD_ITEM_T3,
            SATA_SSD_FLUID_T1, SATA_SSD_FLUID_T2, SATA_SSD_FLUID_T3,
            // SAS SSD Item/Fluid T1-T3
            SAS_SSD_ITEM_T1, SAS_SSD_ITEM_T2, SAS_SSD_ITEM_T3,
            SAS_SSD_FLUID_T1, SAS_SSD_FLUID_T2, SAS_SSD_FLUID_T3,
            // NVMe SSD Item/Fluid T1-T3
            NVME_ITEM_T1, NVME_ITEM_T2, NVME_ITEM_T3,
            NVME_FLUID_T1, NVME_FLUID_T2, NVME_FLUID_T3,
            // 13. Server-Kosmetik / Bezels (10)
            BEZEL_PROLINE, BEZEL_POWEREDGE, BEZEL_THINKSYS, BEZEL_UNIFI_ALU, BEZEL_OBSIDIAN_MESH,
            BEZEL_SUPERMICRO, BEZEL_CISCO_UCS, BEZEL_FUJITSU_PRIMERGY, BEZEL_IBM_POWER, BEZEL_APPLE_XSERVE
    );

    public static final List<DeferredItem<? extends Item>> MATERIALS_TAB_ITEMS = List.of(
            // 1. Erze & Rohstoffe (5)
            SILICATE_ORE, DEEPSLATE_SILICATE_ORE, RAW_SILICATE, MONOSILICON_BOULE, SILICON_WAFER,
            // 2. Prozess-Fluid-Eimer (3)
            LIQUID_MONOSILICON_BUCKET, DOPED_PHOTONIC_FLUID_BUCKET, DIELECTRIC_COOLANT_BUCKET,
            // 3. Substrate, Leiter & Thermik (8)
            CERAMIC_SUBSTRATE, THERMAL_COMPOUND, GRAPHITE_HEATSPREADER,
            COPPER_TRACE, GOLD_TRACE, PIEZO_OSCILLATOR, OPTIC_BUS, INTERPOSER_3D,
            // 4. Lithografie-Masken & Dies (8)
            DIE_MASK_LOGIC, DIE_MASK_MEMORY, DIE_MASK_COMPUTE, DIE_MASK_OPTIC,
            LOGIC_DIE, MEMORY_DIE, COMPUTE_DIE, OPTIC_DIE,
            // 5. Rekursive 6-Tier-Kerne (18)
            PROCESSOR_T1, PROCESSOR_T2, PROCESSOR_T3, PROCESSOR_T4, PROCESSOR_T5, PROCESSOR_T6,
            STORAGE_CELL_T1, STORAGE_CELL_T2, STORAGE_CELL_T3, STORAGE_CELL_T4, STORAGE_CELL_T5, STORAGE_CELL_T6,
            SWITCH_FABRIC_T1, SWITCH_FABRIC_T2, SWITCH_FABRIC_T3, SWITCH_FABRIC_T4, SWITCH_FABRIC_T5, SWITCH_FABRIC_T6
    );

    private ModItems() {
    }

    private static DeferredItem<Item> simple(String name) {
        return ITEMS.registerSimpleItem(name);
    }

    private static DeferredItem<Item> single(String name) {
        return ITEMS.registerSimpleItem(name, p -> p.stacksTo(1));
    }

    private static DeferredItem<Item> drive(String name) {
        return ITEMS.registerSimpleItem(name, p -> p.stacksTo(DriveStackingLogic.UNBOUND_DRIVE_MAX_STACK));
    }

    private static DeferredItem<Item> cableStrand(String name) {
        return ITEMS.registerItem(
                name,
                props -> new de.mts.beyondstorage.neoforge.cabling.CableStrandItem(props, name),
                p -> p.stacksTo(64)
        );
    }

    private static DeferredItem<BucketItem> bucket(String name, Supplier<? extends Fluid> fluid) {
        return ITEMS.registerItem(
                name,
                props -> new BucketItem(fluid.get(), props),
                p -> p.craftRemainder(Items.BUCKET).stacksTo(1)
        );
    }

    private static Map<String, DeferredItem<? extends Item>> allItemsById;

    @SuppressWarnings("unchecked")
    public static DeferredItem<? extends Item> findRegisteredItem(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        String path = id.startsWith("beyondstorage:") ? id.substring("beyondstorage:".length()) : id;
        Map<String, DeferredItem<? extends Item>> cache = allItemsById;
        if (cache == null) {
            Map<String, DeferredItem<? extends Item>> map = new LinkedHashMap<>();
            for (DeferredHolder<Item, ? extends Item> holder : ITEMS.getEntries()) {
                if (holder instanceof DeferredItem<?> di) {
                    map.put(holder.getId().getPath(), (DeferredItem<? extends Item>) di);
                }
            }
            cache = Collections.unmodifiableMap(map);
            allItemsById = cache;
        }
        return cache.get(path);
    }

    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
        de.mts.beyondstorage.neoforge.item.NetworkPatchToolItem.setSelectionComponentSupplier(
                ModDataComponents.PATCH_TOOL_SELECTION);
        de.mts.beyondstorage.neoforge.item.WirelessNetworkTerminalItem.setSessionComponentSupplier(
                ModDataComponents.WIRELESS_TERMINAL_SESSION);
    }
}
