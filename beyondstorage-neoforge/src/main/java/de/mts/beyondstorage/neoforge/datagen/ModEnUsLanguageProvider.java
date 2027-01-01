package de.mts.beyondstorage.neoforge.datagen;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModFluids;
import de.mts.beyondstorage.neoforge.registry.ModItems;
import net.minecraft.data.PackOutput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.data.LanguageProvider;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.Locale;

/**
 * Generates English ({@code en_us.json}) translations for tabs, blocks, fluids, items, validation
 * messages, and Class-C exotic adapter descriptions.
 */
public final class ModEnUsLanguageProvider extends LanguageProvider {
    public ModEnUsLanguageProvider(PackOutput output) {
        super(output, BeyondStorageMod.MOD_ID, "en_us");
    }

    @Override
    protected void addTranslations() {
        add("itemGroup.beyondstorage.hardware", "Beyond Storage: Hardware");
        add("itemGroup.beyondstorage.materials", "Beyond Storage: Materials");
        for (de.mts.beyondstorage.neoforge.catalog.CreativeTabId tab
                : de.mts.beyondstorage.neoforge.catalog.CreativeTabId.values()) {
            add(tab.translationKey(), tab.enTitle());
        }

        // Fluids
        add("fluid.beyondstorage.liquid_monosilicon", "Liquid Monosilicon");
        add("fluid.beyondstorage.doped_photonic_fluid", "Doped Photonic Fluid");
        add("fluid.beyondstorage.dielectric_coolant", "Dielectric Coolant");

        // Gameplay blocks
        for (DeferredHolder<Block, ? extends Block> entry : ModBlocks.BLOCKS.getEntries()) {
            String blockPath = entry.getId().getPath();
            String blockLabel = switch (blockPath) {
                case "ap_wifi6_1g" -> "WiFi 6 Access Point (1G)";
                case "ap_wifi7_10g" -> "WiFi 7 Access Point (10G)";
                case "ap_enterprise_25g" -> "Enterprise Access Point (25G)";
                default -> humanize(blockPath);
            };
            add(entry.get(), blockLabel);
        }
        // Fluid blocks
        for (DeferredHolder<Block, ? extends Block> entry : ModFluids.FLUID_BLOCKS.getEntries()) {
            add(entry.get(), humanize(entry.getId().getPath()));
        }

        // Non-BlockItem items
        for (DeferredHolder<Item, ? extends Item> entry : ModItems.ITEMS.getEntries()) {
            Item item = entry.get();
            if (item instanceof BlockItem) {
                continue;
            }
            String path = entry.getId().getPath();
            de.mts.beyondstorage.neoforge.catalog.CatalogSkuSpec sku =
                    de.mts.beyondstorage.neoforge.catalog.MasterHardwareCatalog.findById(path);
            if (sku != null) {
                add(item, sku.enName());
                continue;
            }
            String label = switch (path) {
                case "rack_terminal" -> "1U Rack KVM Terminal";
                case "power_module_16u" -> "Power Module 16U";
                case "power_module_creative_8u" -> "Creative Power Module 8U";
                case "bezel_proline" -> "ProLine Bezel";
                case "bezel_poweredge" -> "PowerEdge Bezel";
                case "bezel_thinksys" -> "ThinkSys Bezel";
                case "bezel_unifi_alu" -> "UniFi Aluminum Bezel";
                case "bezel_obsidian_mesh" -> "Obsidian Mesh Bezel";
                case "bezel_supermicro" -> "Supermicro Enterprise Bezel";
                case "bezel_cisco_ucs" -> "Cisco UCS Titanium Bezel";
                case "bezel_fujitsu_primergy" -> "Fujitsu PRIMERGY Bezel";
                case "bezel_ibm_power" -> "IBM Power Louver Bezel";
                case "bezel_apple_xserve" -> "Apple Xserve Brushed Bezel";
                case "chassis_4u_storage_cluster" -> "4U Storage Cluster Chassis";
                case "board_storage_backplane" -> "Storage Cluster Backplane";
                case "front_blank" -> "Front Blank Cover";
                case "front_fan" -> "Front Active Fan Module";
                case "front_bay_lff" -> "Front 3.5\" LFF Drive Bay (4×)";
                case "front_bay_sff" -> "Front 2.5\" SFF Drive Bay (8×)";
                case "front_bay_nvme" -> "Front U.2 NVMe Drive Bay (8×)";
                case "card_hba_sata_8" -> "SATA HBA 8-Port";
                case "card_hba_sas_16" -> "SAS HBA 16-Port";
                case "card_hba_sas_32" -> "SAS HBA 32-Port";
                case "card_nvme_expander_8" -> "NVMe Expander 8-Lane";
                case "card_nvme_expander_16" -> "NVMe Expander 16-Lane";
                case "card_nvme_carrier_4" -> "M.2 NVMe Carrier (4×)";
                case "card_nvme_carrier_8" -> "M.2 NVMe Carrier (8×)";
                case "cat_6a_10g" -> "Cat6a Cable (10G)";
                case "cat_7_25g" -> "Cat7 Cable (25G)";
                case "dac_100g" -> "SFP28 DAC Twinax (100G)";
                case "fiber_om4_100g" -> "OM4 Multimode Fiber (100G)";
                case "fiber_os2_100g" -> "OS2 Singlemode Fiber (100G)";
                case "mpo_400g" -> "MPO-16 Optical Trunk (400G)";
                case "osfp_800g" -> "OSFP Optical Link (800G)";
                case "power_cable_230v" -> "230V AC Power Cable";
                case "power_cable_48v_dc" -> "48V DC Rack Power Cable";
                case "network_patch_tool" -> "Network Patch Tool";
                case "wireless_network_terminal" -> "Wireless Network Terminal";
                default -> humanize(path);
            };
            add(item, label);
        }

        // Hardware validation keys
        add("beyondstorage.validation.missing_chassis", "Missing chassis definition: %s");
        add("beyondstorage.validation.invalid_chassis_category", "Item %s is not a chassis (got: %s)");
        add("beyondstorage.validation.missing_board", "Missing motherboard definition: %s");
        add("beyondstorage.validation.invalid_board_category", "Item %s is not a motherboard (got: %s)");
        add("beyondstorage.validation.unknown_component", "Unknown hardware component: %s");
        add("beyondstorage.validation.blade_board_rejects_direct_ram", "Blade backplane %s does not accept direct RAM modules");
        add("beyondstorage.validation.blade_enclosure_empty", "Blade enclosure must contain at least one blade node");
        add("beyondstorage.validation.too_many_blades", "Too many blade nodes installed (%s / %s)");
        add("beyondstorage.validation.invalid_blade_category", "Item %s is not a blade node");
        add("beyondstorage.validation.missing_cpu", "Missing CPU in %s");
        add("beyondstorage.validation.too_many_cpus", "Too many CPUs installed (%s / %s)");
        add("beyondstorage.validation.too_many_ram_sticks", "Too many RAM modules installed (%s / %s)");
        add("beyondstorage.validation.blade_not_allowed_on_board", "Blade node %s cannot be installed on a standard motherboard");
        add("beyondstorage.validation.too_many_gpus", "Too many GPUs installed (%s / %s)");
        add("beyondstorage.validation.invalid_gpu_category", "Item %s is not a GPU");
        add("beyondstorage.validation.incompatible_gpu_slot", "GPU %s (%s) is incompatible with slot %s");
        add("beyondstorage.validation.invalid_card_category", "Item %s is not an expansion card");
        add("beyondstorage.validation.incompatible_card_slot", "Expansion card %s (%s) is incompatible with slot %s");
        add("beyondstorage.validation.expansion_slots_exceeded", "Expansion slots exceeded (%s / %s)");
        add("beyondstorage.validation.invalid_drive_category", "Item %s is not a storage drive");
        add("beyondstorage.validation.drive_bays_exceeded", "Drive bays exceeded (%s / %s)");
        add("beyondstorage.validation.max_per_server_exceeded", "Limit exceeded for %s (%s / %s per server)");
        add("beyondstorage.validation.min_chassis_u_violated", "%s %s requires at least %sU chassis (installed: %sU)");
        add("beyondstorage.validation.required_chassis_tag_mismatch", "%s requires chassis tag '%s' (installed: '%s')");
        add("beyondstorage.validation.invalid_cpu_category", "Item %s is not a CPU");
        add("beyondstorage.validation.incompatible_cpu_socket", "CPU %s socket %s is incompatible with %s");
        add("beyondstorage.validation.invalid_ram_category", "Item %s is not a RAM module");
        add("beyondstorage.validation.incompatible_memory_type", "RAM %s (%s) is incompatible with %s");
        add("beyondstorage.validation.lanes_exceeded", "PCIe lanes exceeded (%s / %s)");
        add("beyondstorage.validation.expander_requires_controller", "%s requires onboard drive ports or an HBA controller");

        // Class-C Exotic adapter descriptions
        add("beyondstorage.exotic.fe_conversion", "%s FE (exotic conversion)");
        add("beyondstorage.exotic.substitute_item", "%sx %s + %s FE");
        add("beyondstorage.exotic.substitute_fluid", "%s mB %s + %s FE");

        // Server Rack UI & diegetic messages
        add("beyondstorage.ui.rack.title", "SERVER RACK");
        add("beyondstorage.ui.rack.status_offline", "OFFLINE");
        add("beyondstorage.ui.rack.badge_host", "HOST");
        add("beyondstorage.ui.rack.badge_follower", "FOLLOWER");
        add("beyondstorage.ui.rack.badge_unpowered", "UNPOWERED");
        add("beyondstorage.ui.rack.badge_throttled", "THROTTLED");
        add("beyondstorage.ui.rack.badge_port_deficit", "PORT DEFICIT");
        add("beyondstorage.ui.rack.badge_ups_discharge", "UPS DRAIN");
        add("beyondstorage.ui.rack.section_16u", "16U");
        add("beyondstorage.ui.rack.section_thermals", "THERMALS");
        add("beyondstorage.ui.rack.section_inspector", "INSPECTOR");
        add("beyondstorage.ui.rack.throttling_pct", "THROTTLING: %s%%");
        add("beyondstorage.ui.rack.cooling_none", "COOLING TOWER: NOT CONNECTED");
        add("beyondstorage.ui.rack.cooling_air", "COOLING TOWER: AIR -%s HU");
        add("beyondstorage.ui.rack.cooling_fluid", "COOLING TOWER: FLUID -%s HU");
        add("beyondstorage.ui.rack.cooling_unpowered", "COOLING TOWER: UNPOWERED 0 HU");
        add("beyondstorage.ui.rack.active_cooling_air", "ACTIVE TOWER: AIR (+%s HU)");
        add("beyondstorage.ui.rack.active_cooling_fluid", "ACTIVE TOWER: FLUID (+%s HU)");
        add("beyondstorage.ui.rack.active_cooling_unpowered", "ACTIVE TOWER: UNPOWERED (0 HU)");
        add("beyondstorage.ui.rack.summary_units", "Occupied: %s / 16U");
        add("beyondstorage.ui.rack.summary_modules", "Installed Modules: %s");
        add("beyondstorage.ui.rack.inspector_hint", "Click a module for details");
        add("beyondstorage.ui.rack.insp_role", "Role");
        add("beyondstorage.ui.rack.insp_cpu", "CPU");
        add("beyondstorage.ui.rack.insp_ram", "RAM");
        add("beyondstorage.ui.rack.insp_gpu", "GPU");
        add("beyondstorage.ui.rack.insp_drives", "Drive Bays");
        add("beyondstorage.ui.rack.insp_power_heat", "Power / Heat");
        add("beyondstorage.ui.rack.insp_ports", "Ports");
        add("beyondstorage.ui.rack.insp_bw_pool", "Switch Pool");
        add("beyondstorage.ui.rack.insp_power", "Power");
        add("beyondstorage.ui.rack.insp_heat", "Heat");
        add("beyondstorage.ui.rack.insp_ups_charge", "UPS Charge");
        add("beyondstorage.ui.rack.insp_ups_io", "I/O Limit");
        add("beyondstorage.ui.rack.insp_autonomy", "Autonomy");
        add("beyondstorage.ui.rack.insp_cooling", "Cooling");
        add("beyondstorage.ui.rack.insp_subnet", "Subnet");
        add("beyondstorage.ui.rack.insp_router_active", "ISOLATED");
        add("beyondstorage.ui.rack.router_phase3_hint", "Rule matrix overlay arrives in Phase 3");
        add("beyondstorage.ui.rack.btn_network_overview", "[NETWORK OVERVIEW]");
        add("beyondstorage.ui.rack.btn_open_terminal", "[OPEN TERMINAL]");
        add("beyondstorage.ui.rack.btn_close", "[CLOSE]");
        add("beyondstorage.ui.rack.overview_title", "NETWORK OVERVIEW");
        add("beyondstorage.ui.rack.ov_network", "Network");
        add("beyondstorage.ui.rack.ov_racks", "Racks");
        add("beyondstorage.ui.rack.ov_anchor", "Anchor Status");
        add("beyondstorage.ui.rack.ov_ports", "Ports (Used / Total)");
        add("beyondstorage.ui.rack.ov_port_breakdown", "Links / Servers / Nodes");
        add("beyondstorage.ui.rack.ov_bandwidth", "Switch Pool (BW/t)");
        add("beyondstorage.ui.rack.ov_energy", "Energy Demand");
        add("beyondstorage.ui.rack.ov_ups", "UPS Buffer");
        add("beyondstorage.ui.rack.ov_autonomy", "UPS Autonomy");
        add("beyondstorage.ui.rack.ov_items", "Item Pool");
        add("beyondstorage.ui.rack.ov_fluids", "Fluid Pool");
        add("beyondstorage.ui.rack.msg_offline", "Rack is not connected to a network");
        add("beyondstorage.ui.rack.msg_no_space", "No free space in 16U rack (%sU required)");
        add("beyondstorage.ui.rack.msg_installed", "Installed: %s @ %s");
        add("beyondstorage.ui.rack.msg_extracted", "Removed: %s");

        // Machine Gate UI
        add("beyondstorage.ui.gate.title", "MACHINE GATE");
        add("beyondstorage.ui.gate.mode_importer", "IMPORT");
        add("beyondstorage.ui.gate.mode_exporter", "EXPORT");
        add("beyondstorage.ui.gate.mode_crafting", "CRAFT");
        add("beyondstorage.ui.gate.mode_subnet", "SUBNET");
        add("beyondstorage.ui.gate.badge_offline", "OFFLINE");
        add("beyondstorage.ui.gate.badge_no_port", "NO PORT");
        add("beyondstorage.ui.gate.badge_paused", "PAUSED");
        add("beyondstorage.ui.gate.badge_loaded", "CHUNK LOADED");
        add("beyondstorage.ui.gate.section_filter", "FILTER");
        add("beyondstorage.ui.gate.section_priority", "PRIORITY");
        add("beyondstorage.ui.gate.target_face", "TARGET (%s)");
        add("beyondstorage.ui.gate.fe_bridge_on", "FE BRIDGE: ON");
        add("beyondstorage.ui.gate.fe_bridge_off", "FE BRIDGE: OFF");
        add("beyondstorage.ui.gate.filter_whitelist", "WHITELIST");
        add("beyondstorage.ui.gate.filter_blacklist", "BLACKLIST (ALL)");
        add("beyondstorage.ui.gate.filter_whitelist_tooltip", "Only listed IDs pass (empty exporter pauses)");
        add("beyondstorage.ui.gate.filter_blacklist_tooltip", "Blocks listed IDs (empty exports all items & fluids)");
        add("beyondstorage.ui.gate.filter_set_hint", "Click with item/bucket to set filter");
        add("beyondstorage.ui.gate.filter_clear_hint", "Right-click to clear filter");
        add("beyondstorage.ui.gate.msg_attach_to_cable", "Attach to a Network Cable");
        add("beyondstorage.ui.gate.msg_side_occupied", "Cable side already has an attachment");

        // Condensate Extractor UI
        add("beyondstorage.ui.extractor.title", "CONDENSATE EXTRACTOR");
        add("beyondstorage.ui.extractor.batch_cycle", "BATCH: 20 Ticks");
        add("beyondstorage.ui.extractor.status_offline", "OFFLINE");
        add("beyondstorage.ui.extractor.status_unpowered", "UNPOWERED");
        add("beyondstorage.ui.extractor.status_no_port", "NO PORT");
        add("beyondstorage.ui.extractor.status_ok", "OK");
        add("beyondstorage.ui.extractor.status_missing_input", "MISSING INPUT");
        add("beyondstorage.ui.extractor.status_storage_full", "STORAGE FULL");
        add("beyondstorage.ui.extractor.status_bw_limit", "BW LIMIT");
        add("beyondstorage.ui.extractor.status_empty", "EMPTY");

        // Access Point UI
        add("beyondstorage.ui.ap.title", "ACCESS POINT");
        add("beyondstorage.ui.ap.btn_link", "LINK TABLET");
        add("beyondstorage.ui.ap.btn_show_range", "SHOW RANGE");
        add("beyondstorage.ui.ap.status_offline", "OFFLINE");
        add("beyondstorage.ui.ap.status_unpowered", "UNPOWERED");
        add("beyondstorage.ui.ap.status_no_port", "NO PORT");
        add("beyondstorage.ui.ap.status_online", "ONLINE");
        add("beyondstorage.ui.ap.radius_line", "RADIUS: %s Chunks (%sx%s)");
        add("beyondstorage.ui.ap.load_line", "POWER: %s FE/t · 1 PORT");
        add("beyondstorage.ui.ap.tablet_bound", "LINKED: NET #%s");
        add("beyondstorage.ui.ap.tablet_unbound", "TABLET UNLINKED");
        add("beyondstorage.ui.ap.tablet_missing", "INSERT TABLET TO PAIR");

        // Unified Terminal UI
        add("beyondstorage.ui.terminal.title", "TERMINAL");
        add("beyondstorage.ui.terminal.title_kvm", "RACK KVM TERMINAL");
        add("beyondstorage.ui.terminal.title_tablet", "NETWORK TABLET");
        add("beyondstorage.ui.terminal.tab_storage", "STORAGE");
        add("beyondstorage.ui.terminal.tab_compute", "COMPUTE & JOBS");
        add("beyondstorage.ui.terminal.tab_topology", "TOPOLOGY");
        add("beyondstorage.ui.terminal.tab_recipes", "4 RECIPES");
        add("beyondstorage.ui.terminal.tab_storage_tree", "5 TREE");
        add("beyondstorage.ui.terminal.hsm.empty_tree", "No HSM storage volumes");
        add("beyondstorage.ui.terminal.hsm.empty_policies", "No tiering policies");
        add("beyondstorage.ui.terminal.hsm.tab_node", "NODE / VOL");
        add("beyondstorage.ui.terminal.hsm.tab_policies", "POLICIES");
        add("beyondstorage.ui.terminal.hsm.policy_pin_hot", "PIN HOT");
        add("beyondstorage.ui.terminal.hsm.policy_write_cold", "COLD");
        add("beyondstorage.ui.terminal.hsm.btn_add", "+ADD");
        add("beyondstorage.ui.terminal.hsm.lbl_role", "TIER ROLE");
        add("beyondstorage.ui.terminal.hsm.lbl_watermarks", "WATERMARKS");
        add("beyondstorage.ui.terminal.hsm.lbl_t0_high", "T0 HI");
        add("beyondstorage.ui.terminal.hsm.lbl_t0_low", "T0 LO");
        add("beyondstorage.ui.terminal.hsm.lbl_t1_high", "T1 HI");
        add("beyondstorage.ui.terminal.hsm.lbl_t1_low", "T1 LO");
        add("beyondstorage.ui.terminal.hsm.lbl_promo_heat", "PROMO");
        add("beyondstorage.ui.terminal.tab_crafting", "CRAFTING");
        add("beyondstorage.ui.terminal.tab_network", "NETWORK INFO");
        add("beyondstorage.ui.terminal.search_hint", "Search (@#$)");
        add("beyondstorage.ui.terminal.recipes_search_hint", "Search recipes");
        add("beyondstorage.ui.terminal.badge_ram_overcommit", "RAM OVERCOMMIT");
        add("beyondstorage.ui.terminal.ap_signal", "AP-SIGNAL: %s/%s Chunks");
        add("beyondstorage.ui.terminal.filter_all", "ALL");
        add("beyondstorage.ui.terminal.filter_items", "ITEMS");
        add("beyondstorage.ui.terminal.filter_fluids", "FLUIDS");
        add("beyondstorage.ui.terminal.sort_amount", "AMOUNT");
        add("beyondstorage.ui.terminal.sort_name", "NAME");
        add("beyondstorage.ui.terminal.btn_clear", "[CLEAR]");
        add("beyondstorage.ui.terminal.storage_stats", "STORAGE");
        add("beyondstorage.ui.terminal.lbl_items", "Items");
        add("beyondstorage.ui.terminal.lbl_fluids", "Fluids");
        add("beyondstorage.ui.terminal.lbl_bandwidth", "Bandwidth");
        add("beyondstorage.ui.terminal.recent_jobs", "RECENT JOBS");
        add("beyondstorage.ui.terminal.tooltip_craftable", "Shift+Click / Middle-Click to request craft");
        add("beyondstorage.ui.terminal.tooltip_subnet", "Visible via subnet router");
        add("beyondstorage.ui.terminal.routed_vlan", "[ROUTED VLAN %s]");
        add("beyondstorage.ui.terminal.warning_offline", "NET OFFLINE / UNPOWERED");
        add("beyondstorage.ui.terminal.warning_full", "STORAGE FULL");
        add("beyondstorage.ui.terminal.hint_lmb", "LMB: Stack · Shift: Inv");
        add("beyondstorage.ui.terminal.hint_rmb", "RMB: Half Stack / Insert");
        add("beyondstorage.ui.terminal.crafting_grid", "3×3 CRAFTING");
        add("beyondstorage.ui.terminal.compute_pool", "COMPUTE POOL");
        add("beyondstorage.ui.terminal.cpu_pool", "CPU POOL");
        add("beyondstorage.ui.terminal.ram_pool", "RAM POOL");
        add("beyondstorage.ui.terminal.gpu_pool", "GPU POOL");
        add("beyondstorage.ui.terminal.ram.tip_active", "Active Plans: %s");
        add("beyondstorage.ui.terminal.ram.tip_pinned", "Pinned Plans: %s");
        add("beyondstorage.ui.terminal.ram.tip_kernel", "Loaded Kernels: %s");
        add("beyondstorage.ui.terminal.ram.tip_free", "Free: %s / %s");
        add("beyondstorage.ui.terminal.active_jobs", "ACTIVE JOBS");
        add("beyondstorage.ui.terminal.no_jobs", "No active jobs");
        add("beyondstorage.ui.terminal.job_running", "RUNNING");
        add("beyondstorage.ui.terminal.job_chunk_paused", "CHUNK PAUSED");
        add("beyondstorage.ui.terminal.job_power_paused", "POWER PAUSED");
        add("beyondstorage.ui.terminal.pinned_plans", "PINNED RAM PLANS");
        add("beyondstorage.ui.terminal.no_pins", "No pinned plans");
        add("beyondstorage.ui.terminal.pin_valid", "VALID");
        add("beyondstorage.ui.terminal.pin_stale", "STALE");
        add("beyondstorage.ui.terminal.pin_stale_recipe", "Recipe hash changed");
        add("beyondstorage.ui.terminal.pin_stale_kernel", "Kernel unloaded or changed");
        add("beyondstorage.ui.terminal.btn_cancel", "CANCEL");
        add("beyondstorage.ui.terminal.btn_start", "START");
        add("beyondstorage.ui.terminal.btn_unpin", "UNPIN");
        add("beyondstorage.ui.terminal.lbl_ports", "PORTS");
        add("beyondstorage.ui.terminal.lbl_switch_pool", "SWITCH POOL");
        add("beyondstorage.ui.terminal.lbl_power_ups", "POWER & UPS");
        add("beyondstorage.ui.terminal.rack_health", "RACK HEALTH");
        add("beyondstorage.ui.terminal.subnets", "SUBNETS");
        add("beyondstorage.ui.terminal.no_subnets", "No subnet links");
        add("beyondstorage.ui.terminal.col_output", "OUTPUT");
        add("beyondstorage.ui.terminal.col_mode", "MODE");
        add("beyondstorage.ui.terminal.col_cpu", "CPU");
        add("beyondstorage.ui.terminal.col_fe", "FE");
        add("beyondstorage.ui.terminal.col_source", "SOURCE");
        add("beyondstorage.ui.terminal.recipe_cpu_scaled", "CPU scaled: %s → %s cores");
        add("beyondstorage.ui.terminal.modal.title", "CRAFTING REQUEST");
        add("beyondstorage.ui.terminal.modal.pin_ram", "Pin plan in RAM");
        add("beyondstorage.ui.terminal.modal.btn_start", "START JOB");
        add("beyondstorage.ui.terminal.modal.btn_cancel", "CANCEL");
        add("beyondstorage.ui.terminal.modal.btn_plan", "PLAN");
        add("beyondstorage.ui.terminal.modal.pinned_fast", "PINNED FAST-PATH (0ms)");
        add("beyondstorage.ui.terminal.modal.status_ready", "PLAN READY");
        add("beyondstorage.ui.terminal.modal.status_failed", "PLAN FAILED");
        add("beyondstorage.ui.terminal.modal.no_materials", "No raw materials required");
        add("beyondstorage.ui.terminal.modal.compiling", "Compiling graph (%s nodes)...");
        add("beyondstorage.ui.terminal.modal.pin_ram_low", "RAM tight (%s free)");
        add("beyondstorage.ui.terminal.modal.pin_ram_free", "Free RAM: %s");
        add("beyondstorage.ui.terminal.err.missing_raw", "Missing raw materials");
        add("beyondstorage.ui.terminal.err.insufficient_ram", "Insufficient free RAM");
        add("beyondstorage.ui.terminal.err.cycle_detected", "Recipe cycle detected");
        add("beyondstorage.ui.terminal.err.positive_dupe_cycle", "Positive dupe cycle blocked");
        add("beyondstorage.ui.terminal.err.exceeds_gpu_limit", "Exceeds GPU node limit");
        add("beyondstorage.ui.terminal.err.no_gpu", "No GPU available to compile");
        add("beyondstorage.ui.terminal.err.no_external_gate", "External provider gate missing");
        add("beyondstorage.ui.terminal.err.invalid_amount", "Invalid craft amount");
        add("beyondstorage.ui.terminal.err.unknown_target", "Unknown crafting target");
        add("beyondstorage.ui.terminal.tablet.runtime_offline", "Network runtime offline");
        add("beyondstorage.ui.terminal.tablet.lost_item", "Bound tablet removed from inventory");
        add("beyondstorage.ui.terminal.tablet.out_of_range", "Out of AP range (%s / %s Chunks)");
        add("beyondstorage.ui.terminal.tablet.wrong_dimension", "NET #%s is not reachable from %s");
        add("beyondstorage.ui.terminal.tablet.no_ap", "NET #%s has no active Access Point");
        add("beyondstorage.ui.terminal.tablet.port_deficit", "NET #%s has a port deficit");
        add("beyondstorage.ui.terminal.tablet.unpowered", "NET #%s is unpowered");
        add("beyondstorage.ui.terminal.tablet.offline", "NET #%s is offline");
        add("beyondstorage.ui.terminal.btn_pin_plan", "PIN PLAN");
        add("beyondstorage.ui.terminal.filter.all", "Filter: All Types");
        add("beyondstorage.ui.terminal.filter.items", "Filter: Items");
        add("beyondstorage.ui.terminal.filter.fluids", "Filter: Fluids");
        add("beyondstorage.ui.terminal.sort.amount", "Sort: Amount");
        add("beyondstorage.ui.terminal.sort.name", "Sort: Name");
        add("beyondstorage.ui.terminal.sort.type", "Sort: Type");
        add("beyondstorage.ui.terminal.view.stock", "View: Stock (search includes craftables)");
        add("beyondstorage.ui.terminal.view.craftable", "View: Craftable");
        add("beyondstorage.ui.terminal.view.all", "View: All");

        // Network Tablet Tooltip
        add("beyondstorage.tooltip.tablet.unlinked", "Unlinked — Pair in Access Point");
        add("beyondstorage.tooltip.tablet.linked", "Linked: NET #%s (%s)");

        // Wafer Press UI
        add("beyondstorage.ui.press.title", "WAFER PRESS");
        add("beyondstorage.ui.press.status.idle", "IDLE");
        add("beyondstorage.ui.press.status.pressing", "PRESSING");
        add("beyondstorage.ui.press.status.no_power", "NO POWER");
        add("beyondstorage.ui.press.status.output_full", "OUTPUT FULL");
        add("beyondstorage.ui.press.slot.mask", "MASK");
        add("beyondstorage.ui.press.fluid_tooltip", "Fluid: %s (%s / %s mB)");
        add("beyondstorage.ui.press.progress", "Progress: %s%%");
        add("beyondstorage.ui.press.energy", "FE: %s / %s");

        // Drive Partition Tooltip
        add("beyondstorage.tooltip.drive.partition", "Partition #%s");

        // Server Rack Router Button
        add("beyondstorage.ui.rack.btn_open_router", "[CONFIGURE ROUTER]");

        // Server Bench UI (Screen 1)
        add("beyondstorage.ui.bench.title", "SERVER BENCH");
        add("beyondstorage.ui.bench.mode_server", "[SERVER]");
        add("beyondstorage.ui.bench.mode_blade", "[BLADE]");
        add("beyondstorage.ui.bench.mode_standby", "[STANDBY]");
        add("beyondstorage.ui.bench.slot_base", "BASE");
        add("beyondstorage.ui.bench.slot_board", "BOARD");
        add("beyondstorage.ui.bench.blade_no_board", "No board required");
        add("beyondstorage.ui.bench.section_cpu", "CPU SOCKETS");
        add("beyondstorage.ui.bench.section_blades", "BLADE BAYS");
        add("beyondstorage.ui.bench.section_exp", "EXPANSION");
        add("beyondstorage.ui.bench.section_ram", "MEMORY");
        add("beyondstorage.ui.bench.section_drives", "DRIVE BAYS");
        add("beyondstorage.ui.bench.section_status", "COMPATIBILITY");
        add("beyondstorage.ui.bench.section_telemetry", "LIVE TELEMETRY");
        add("beyondstorage.ui.bench.status_standby", "STANDBY");
        add("beyondstorage.ui.bench.status_ready", "READY");
        add("beyondstorage.ui.bench.status_error", "ERROR (%s)");
        add("beyondstorage.ui.bench.hint_insert_base", "Insert chassis, server, or blade");
        add("beyondstorage.ui.bench.hint_insert_board", "Insert compatible board");
        add("beyondstorage.ui.bench.dual_gpu_locked", "2×");
        add("beyondstorage.ui.bench.dual_gpu_tooltip", "Blocked by adjacent dual-slot GPU");
        add("beyondstorage.ui.bench.synergy_active", "SXM SYNERGY");
        add("beyondstorage.ui.bench.insp_height", "Height");
        add("beyondstorage.ui.bench.insp_variant", "Role");
        add("beyondstorage.ui.bench.insp_cores", "Cores");
        add("beyondstorage.ui.bench.insp_clock", "Clock");
        add("beyondstorage.ui.bench.insp_ram", "RAM");
        add("beyondstorage.ui.bench.insp_gpu_batch", "GPU Batch");
        add("beyondstorage.ui.bench.insp_gpu_gcu", "GPU GCU/s");
        add("beyondstorage.ui.bench.insp_gpu_nodes", "Max Nodes");
        add("beyondstorage.ui.bench.insp_bays", "Drive Bays");
        add("beyondstorage.ui.bench.insp_lanes", "PCIe Lanes");
        add("beyondstorage.ui.bench.no_local_ram_hint", "0 GB local RAM (Net Pool)");
        add("beyondstorage.ui.bench.insp_item_cap", "Item Cap");
        add("beyondstorage.ui.bench.insp_fluid_cap", "Fluid Cap");
        add("beyondstorage.ui.bench.insp_bandwidth", "Bandwidth");
        add("beyondstorage.ui.bench.insp_power", "Power");
        add("beyondstorage.ui.bench.insp_heat", "Heat");
        add("beyondstorage.ui.bench.btn_build_server", "BUILD SERVER");
        add("beyondstorage.ui.bench.btn_save_changes", "SAVE SERVER");
        add("beyondstorage.ui.bench.btn_build_blade", "SAVE BLADE");

        // Research Bay UI (Screen 3)
        add("beyondstorage.ui.research.title", "RESEARCH BAY");
        add("beyondstorage.ui.research.tab_analysis", "1 · ANALYSIS");
        add("beyondstorage.ui.research.tab_kernels", "2 KERNELS");
        add("beyondstorage.ui.research.status_online", "ONLINE");
        add("beyondstorage.ui.research.status_offline", "OFFLINE");
        add("beyondstorage.ui.research.status_unpowered", "UNPOWERED");
        add("beyondstorage.ui.research.status_no_port", "NO PORT");
        add("beyondstorage.ui.research.status_scanning", "SCANNING");
        add("beyondstorage.ui.research.gpu_rate", "%s GCU/s");
        add("beyondstorage.ui.research.ram_summary", "RAM: %s / %s");
        add("beyondstorage.ui.research.preview_empty", "Insert station/machine to scan");
        add("beyondstorage.ui.research.class_a", "CLASS A");
        add("beyondstorage.ui.research.class_b", "CLASS B");
        add("beyondstorage.ui.research.class_c", "CLASS C");
        add("beyondstorage.ui.research.tier_1", "TIER 1");
        add("beyondstorage.ui.research.tier_2", "TIER 2");
        add("beyondstorage.ui.research.metrics_cost", "Cost: %s GCU · RAM: %s");
        add("beyondstorage.ui.research.metrics_mult", "FE×%s · CPU-Exp %s");
        add("beyondstorage.ui.research.btn_analyze_hardware", "ANALYZE (DESTROYS ITEM)");
        add("beyondstorage.ui.research.btn_confirm_destroy", "CONFIRM DESTRUCTION (%ss)");
        add("beyondstorage.ui.research.scan_idle", "No active scan");
        add("beyondstorage.ui.research.scan_progress", "%s · %s%% · ETA %s");
        add("beyondstorage.ui.research.section_recipes", "STAGE-2 RECIPES");
        add("beyondstorage.ui.research.recipes_empty", "No Stage-2 recipes");
        add("beyondstorage.ui.research.badge_unlocked", "UNLOCKED");
        add("beyondstorage.ui.research.btn_analyze_recipe", "ANALYZE");
        add("beyondstorage.ui.research.section_kernel_ram", "RESIDENT KERNEL RAM");
        add("beyondstorage.ui.research.kernels_empty", "No researched kernels");
        add("beyondstorage.ui.research.kernel_loaded", "LOADED");
        add("beyondstorage.ui.research.kernel_unloaded", "UNLOADED");
        add("beyondstorage.ui.research.kernel_suspended", "SUSPENDED");
        add("beyondstorage.ui.research.btn_load", "LOAD");
        add("beyondstorage.ui.research.btn_unload", "UNLOAD");
        add("beyondstorage.ui.research.block_not_virtualizable", "Not virtualizable");
        add("beyondstorage.ui.research.block_exotic_no_adapter", "Blocked: Class-C adapter missing");
        add("beyondstorage.ui.research.block_already_researched", "Already researched");
        add("beyondstorage.ui.research.block_job_active", "Another scan is active");
        add("beyondstorage.ui.research.block_no_gpu", "No GPU compute available");
        add("beyondstorage.ui.research.block_ready", "Ready for analysis");

        // Router Config UI (Screen 4)
        add("beyondstorage.ui.router.title", "SUBNET ROUTER");
        add("beyondstorage.ui.router.btn_back", "< RACK");
        add("beyondstorage.ui.router.acl_status_online", "ONLINE");
        add("beyondstorage.ui.router.acl_status_offline", "OFFLINE");
        add("beyondstorage.ui.router.acl_tab_rules", "ACL EDITOR");
        add("beyondstorage.ui.router.acl_tab_power", "PWR BRIDGE");
        add("beyondstorage.ui.router.acl_ghost_hint", "Drop item or add #tag / mod:*");
        add("beyondstorage.ui.router.acl_no_rules", "Default-Deny: no ACL rules");
        add("beyondstorage.ui.router.acl_btn_save", "SAVE RULE");
        add("beyondstorage.ui.router.acl_btn_apply_pwr", "APPLY PWR BRIDGE");
        add("beyondstorage.ui.router.badge_linked", "LINKED #%s → #%s");
        add("beyondstorage.ui.router.badge_cycle_blocked", "CYCLE BLOCKED");
        add("beyondstorage.ui.router.badge_standby", "STANDBY");
        add("beyondstorage.ui.router.hop_bw", "Hop %s/%s · %s BW/t");
        add("beyondstorage.ui.router.fe_bridge_on", "FE BRIDGE: ON");
        add("beyondstorage.ui.router.fe_bridge_off", "FE BRIDGE: OFF");
        add("beyondstorage.ui.router.max_fe_label", "Max FE/t:");
        add("beyondstorage.ui.router.max_fe_hint", "0 = ∞");
        add("beyondstorage.ui.router.unsaved", "UNSAVED");
        add("beyondstorage.ui.router.col_inbound", "INBOUND · MAIN → SUB");
        add("beyondstorage.ui.router.col_outbound", "OUTBOUND · SUB → MAIN");
        add("beyondstorage.ui.router.mode_whitelist", "WHITELIST");
        add("beyondstorage.ui.router.mode_blacklist", "BLACKLIST");
        add("beyondstorage.ui.router.empty_slot_hint", "Click w/ item or bucket");
        add("beyondstorage.ui.router.btn_apply", "[APPLY RULES]");
        add("beyondstorage.ui.router.hint_controls", "LMB: Add · RMB: Remove · V/T/C: Perms");
        add("beyondstorage.ui.router.tooltip_perm_v", "Visible in terminal");
        add("beyondstorage.ui.router.tooltip_perm_t", "Transfer allowed");
        add("beyondstorage.ui.router.tooltip_perm_c", "Crafting access allowed");

        // Phase 2.4C-1: Server Bench bezel slot, server tooltip & rack bezel messages
        add("beyondstorage.ui.server_bench.bezel", "BEZEL");
        add("beyondstorage.ui.server_bench.bezel_tooltip", "Optional cosmetic server front bezel");
        add("tooltip.beyondstorage.server_bezel", "Bezel: %s");
        add("beyondstorage.ui.rack.msg_bezel_mounted", "Mounted %s on %s");
        add("beyondstorage.ui.rack.msg_bezel_swapped", "Swapped bezel: %s → %s");
        add("beyondstorage.ui.rack.msg_bezel_identical", "That bezel is already mounted");
        add("beyondstorage.ui.rack.msg_bezel_not_server", "Bezels only fit server modules");

        // Phase 2.4C-1.5: Data-driven hardware tooltip keys
        add("beyondstorage.tooltip.label.memory", "Memory");
        add("beyondstorage.tooltip.label.cores", "Cores");
        add("beyondstorage.tooltip.label.clock", "Clock");
        add("beyondstorage.tooltip.label.socket", "Socket");
        add("beyondstorage.tooltip.label.fits", "Fits");
        add("beyondstorage.tooltip.label.min_chassis", "Min Chassis");
        add("beyondstorage.tooltip.label.blade_bays", "Blade Bays");
        add("beyondstorage.tooltip.label.cpu_sockets", "CPU Sockets");
        add("beyondstorage.tooltip.label.expansion", "Expansion");
        add("beyondstorage.tooltip.label.native_drives", "Native Drives");
        add("beyondstorage.tooltip.label.slot", "Slot");
        add("beyondstorage.tooltip.label.batch_factor", "Batch Factor");
        add("beyondstorage.tooltip.label.max_nodes", "Max Graph Nodes");
        add("beyondstorage.tooltip.label.height", "Height");
        add("beyondstorage.tooltip.label.max_drive_bays", "Max Drive Bays");
        add("beyondstorage.tooltip.label.max_expansion", "Max Expansion");
        add("beyondstorage.tooltip.label.form_factor", "Form Factor");
        add("beyondstorage.tooltip.label.capacity", "Capacity");
        add("beyondstorage.tooltip.label.installed_cpus", "Installed CPUs");
        add("beyondstorage.tooltip.label.installed_ram", "Installed RAM");
        add("beyondstorage.tooltip.label.cooling", "Cooling");
        add("beyondstorage.tooltip.label.stored", "Stored");
        add("beyondstorage.tooltip.label.range", "Wireless Range");
        add("beyondstorage.tooltip.label.output", "Output");
        add("beyondstorage.tooltip.label.board", "Board");
        add("beyondstorage.tooltip.label.blades", "Blades");
        add("beyondstorage.tooltip.label.cpu", "CPU");
        add("beyondstorage.tooltip.label.ram", "RAM");
        add("beyondstorage.tooltip.label.gpu", "GPU");
        add("beyondstorage.tooltip.label.drives", "Drives");
        add("beyondstorage.tooltip.label.power", "Power");
        add("beyondstorage.tooltip.label.heat", "Heat");
        add("beyondstorage.tooltip.lanes_count", "%s PCIe Lanes");
        add("beyondstorage.tooltip.lanes_short", "%s Lanes");
        add("beyondstorage.tooltip.slot_single", "Single-Slot");
        add("beyondstorage.tooltip.slot_dual", "Dual-Slot");
        add("beyondstorage.tooltip.cpu.profile_high_clock", "High-Clock");
        add("beyondstorage.tooltip.cpu.profile_many_core", "Many-Core");
        add("beyondstorage.tooltip.cpu.profile_standard", "Standard");
        add("beyondstorage.tooltip.cpu.step_ticks", "%s Ticks/Step");
        add("beyondstorage.tooltip.board.ram_slots", "%s Slots");
        add("beyondstorage.tooltip.board.ram_via_blades", "Via Blade Nodes");
        add("beyondstorage.tooltip.board.onboard_bays", "%s Onboard Bays");
        add("beyondstorage.tooltip.board.synergy", "Synergy (%s+ identical GPUs): GCU %s · Batch %s · Heat %s");
        add("beyondstorage.tooltip.gpu.role_sxm", "SXM Interconnect Accelerator");
        add("beyondstorage.tooltip.gpu.role_mbc", "MBC Instinct — GCU / Graph Focus");
        add("beyondstorage.tooltip.gpu.role_vidia", "Vidia — Batch Parallelism Focus");
        add("beyondstorage.tooltip.gpu.sxm_synergy", "Supports SXM Multi-GPU Synergy");
        add("beyondstorage.tooltip.chassis.max_gpus", "max %s GPUs");
        add("beyondstorage.tooltip.blade.capacity", "%s× [%s] CPU · %s× %s RAM");
        add("beyondstorage.tooltip.card.max_per_server", "Max %s/Server");
        add("beyondstorage.tooltip.card.sas_expander", "+%s Drive Bays (SAS Expander — requires Onboard/HBA)");
        add("beyondstorage.tooltip.card.hba", "+%s Drive Bays (HBA Controller)");
        add("beyondstorage.tooltip.card.bandwidth", "+%s BW/t");
        add("beyondstorage.tooltip.card.overdrive", "+%s%% Clock (+%s%% CPU FE/HU)");
        add("beyondstorage.tooltip.card.eco", "-%s%% Idle FE/HU");
        add("beyondstorage.tooltip.card.research", "+%s%% Research GCU/s");
        add("beyondstorage.tooltip.drive.item", "Item Storage");
        add("beyondstorage.tooltip.drive.fluid", "Fluid Storage");
        add("beyondstorage.tooltip.router.summary", "%sU · Subnet Boundary (1 Port)");
        add("beyondstorage.tooltip.rack_terminal.summary", "%sU · Pull-Out KVM Console (1 Port)");
        add("beyondstorage.tooltip.extractor.base_fe", "Base %s FE/t");
        add("beyondstorage.tooltip.bezel.summary", "Cosmetic Server Front Bezel (1U–4U)");
        add("beyondstorage.tooltip.bezel.usage", "Right-click mounted Server or install in Server Bench");

        // Phase 3.0B1-A: Storage cluster validation, bench UI & tooltips
        add("beyondstorage.validation.too_many_front_modules", "Too many front modules installed (%s / %s)");
        add("beyondstorage.validation.invalid_front_module_category", "Item %s is not a front module");
        add("beyondstorage.validation.disallowed_front_module", "Front module %s is not allowed in %s");
        add("beyondstorage.validation.missing_lff_bay", "Not enough 3.5\" LFF bays (%s / %s)");
        add("beyondstorage.validation.missing_sff_bay", "Not enough 2.5\" SFF/LFF bays (%s / %s)");
        add("beyondstorage.validation.missing_nvme_bay", "Not enough NVMe bays (%s / %s)");
        add("beyondstorage.validation.missing_nvme_lanes", "Not enough NVMe expander lanes (%s / %s)");
        add("beyondstorage.validation.missing_sas_port", "SAS SSD requires free SAS ports (%s / %s)");
        add("beyondstorage.validation.missing_sata_sas_port", "Not enough SATA/SAS ports (%s / %s)");

        add("beyondstorage.ui.bench.slot_front", "FRONT");
        add("beyondstorage.ui.bench.section_priority", "PRIORITY");
        add("beyondstorage.ui.bench.insp_sata_sas", "SATA/SAS");
        add("beyondstorage.ui.bench.insp_u2_nvme", "U.2 NVMe");
        add("beyondstorage.ui.bench.insp_m2_carrier", "M.2 Carrier");
        add("beyondstorage.ui.bench.insp_storage_bw", "Storage BW");
        add("beyondstorage.ui.bench.insp_priority", "Priority");
        add("beyondstorage.ui.bench.insp_fan_cooling", "Fan Cool");

        add("beyondstorage.tooltip.label.interface", "Interface");
        add("beyondstorage.tooltip.label.drive_speed", "Speed");
        add("beyondstorage.tooltip.label.front_slots", "Front Slots");
        add("beyondstorage.tooltip.label.internal_bays", "Internal Bays");
        add("beyondstorage.tooltip.label.storage_bw", "Storage BW");
        add("beyondstorage.tooltip.label.priority", "Priority");
        add("beyondstorage.tooltip.drive.ff_lff", "3.5\" LFF");
        add("beyondstorage.tooltip.drive.ff_sff", "2.5\" SFF");
        add("beyondstorage.tooltip.drive.ff_nvme", "U.2 / M.2 NVMe");
        add("beyondstorage.tooltip.front.blank", "Blank front cover (0 FE/t, 0 HU)");
        add("beyondstorage.tooltip.front.fan", "Active cooling: -%s HU (floor: chassis base)");
        add("beyondstorage.tooltip.front.bay_lff", "+%s × 3.5\" LFF Bays (HDD / SATA / SAS)");
        add("beyondstorage.tooltip.front.bay_sff", "+%s × 2.5\" SFF Bays (SATA / SAS)");
        add("beyondstorage.tooltip.front.bay_nvme", "+%s × U.2 NVMe Bays (needs NVMe Expander)");
        add("beyondstorage.tooltip.card.sata_ports", "+%s SATA Ports (HDD / SATA SSD)");
        add("beyondstorage.tooltip.card.sas_ports", "+%s SAS Ports (SAS / SATA / HDD)");
        add("beyondstorage.tooltip.card.nvme_lanes", "+%s U.2 NVMe Lanes");
        add("beyondstorage.tooltip.card.nvme_carrier", "+%s Internal M.2 NVMe Bays (self-wired)");

        // Phase 3.0B1-B: Top-Loader Storage Drawer UI & messages
        add("beyondstorage.ui.rack.btn_extend_drawer", "[EXTEND DRAWER]");
        add("beyondstorage.ui.rack.btn_retract_drawer", "[RETRACT DRAWER]");
        add("beyondstorage.ui.rack.badge_drawer_open", "DRAWER OPEN (+25% HEAT)");
        add("beyondstorage.ui.toploader.title", "4U STORAGE CLUSTER — TOP-LOADER");
        add("beyondstorage.ui.toploader.btn_retract", "[RETRACT]");
        add("beyondstorage.ui.toploader.msg_aisle_blocked", "Aisle in front of rack is blocked — 1 block clearance required");
        add("beyondstorage.ui.toploader.msg_no_port", "Bay #%s: No active SAS/SATA port — install HBA card");
        add("beyondstorage.ui.toploader.msg_nvme_rejected", "NVMe drives cannot be installed in Top-Loader bays");
        add("beyondstorage.ui.toploader.msg_invalid_drive", "Only HDD, SATA SSD, or SAS SSD drives fit in Top-Loader bays");
        add("beyondstorage.ui.toploader.msg_sas_port_required", "No free SAS port for SAS SSD — install SAS HBA");
        add("beyondstorage.ui.toploader.hud_empty", "Bay #%s: Empty");
        add("beyondstorage.ui.toploader.hud_no_port", "Bay #%s: No SAS/SATA Port");
        add("beyondstorage.ui.toploader.tooltip_no_port", "Requires additional SAS/SATA HBA ports");

        // Phase 3.0B2-B: Terminal 3-column 3x3 crafting grid & mini-jobs
        add("beyondstorage.ui.terminal.lbl_bandwidth_short", "BW");
        add("beyondstorage.ui.terminal.storage_bw", "STORAGE & BW");
        add("beyondstorage.ui.terminal.mini_jobs", "JOBS");
        add("beyondstorage.ui.terminal.crafting_header", "CRAFTING");
        add("beyondstorage.ui.terminal.craft_refill_on", "REFILL: ON");
        add("beyondstorage.ui.terminal.craft_refill_off", "REFILL: OFF");
        add("beyondstorage.ui.terminal.craft_hint_batch", "Shift: ×64");
        add("beyondstorage.ui.terminal.craft_hint_clear", "[C] Clear");
        add("beyondstorage.ui.terminal.craft_hint_refill", "[R] Refill");
        add("beyondstorage.ui.terminal.tooltip_craft_clear", "Clear grid to storage (overflow to inventory)");
        add("beyondstorage.ui.terminal.tooltip_craft_refill_on", "Auto-Refill: ON (pulls exact match from storage)");
        add("beyondstorage.ui.terminal.tooltip_craft_refill_off", "Auto-Refill: OFF (click to enable)");

        // Phase 3.0B2-B: Networked Server Bench blueprints & BOM
        add("beyondstorage.ui.bench.bp_toggle", "BLUEPRINTS");
        add("beyondstorage.ui.bench.bp_title", "BLUEPRINTS");
        add("beyondstorage.ui.bench.bp_name_hint", "Name");
        add("beyondstorage.ui.bench.bp_save", "SAVE");
        add("beyondstorage.ui.bench.bp_auto_fill", "AUTO-FILL");
        add("beyondstorage.ui.bench.bp_craft_missing", "CRAFT MISS");
        add("beyondstorage.ui.bench.bp_auto_refill", "[ ] Auto-Refill");
        add("beyondstorage.ui.bench.bp_auto_refill_on", "[x] Auto-Refill");
        add("beyondstorage.ui.bench.bp_auto_refill_off", "[ ] Auto-Refill");
        add("beyondstorage.ui.bench.bp_bom", "BOM");
        add("beyondstorage.ui.bench.bp_empty", "No blueprints saved");
        add("beyondstorage.ui.bench.bom_select", "Select a blueprint");
        add("beyondstorage.ui.bench.bom_craft", "CRAFT");
        add("beyondstorage.ui.bench.bom_miss", "MISS");
        add("beyondstorage.ui.bench.bp_ready", "READY");
        add("beyondstorage.ui.bench.bp_missing_count", "MISS %s");
        add("beyondstorage.ui.bench.net_offline", "OFFLINE");
        add("beyondstorage.ui.bench.net_no_power", "NO POWER");
        add("beyondstorage.ui.bench.net_no_port", "NO PORT");
        add("beyondstorage.ui.bench.net_online", "NET #%s");
        add("beyondstorage.ui.bench.bp_status_saved", "Blueprint saved");
        add("beyondstorage.ui.bench.bp_status_deleted", "Blueprint deleted");
        add("beyondstorage.ui.bench.bp_status_filled", "Bench filled");
        add("beyondstorage.ui.bench.bp_status_partial", "Filled (missing parts)");
        add("beyondstorage.ui.bench.bp_status_no_room", "No space to clear bench");
        add("beyondstorage.ui.bench.bp_status_offline", "Network offline");
        add("beyondstorage.ui.bench.bp_status_craft_started", "Crafting started");
        add("beyondstorage.ui.bench.bp_status_craft_failed", "Craft request failed");
        add("beyondstorage.ui.bench.bp_status_save_invalid", "Valid server required");
        add("beyondstorage.ui.bench.bp_status_save_limit", "Blueprint limit (64)");

        // Addon: 16U UPS & 8U Creative Power Module
        add("beyondstorage.ui.rack.badge_creative", "CREATIVE POWER");
        add("beyondstorage.ui.power.infinite", "INFINITE");
        add("beyondstorage.tooltip.power.creative_infinite", "CREATIVE · INFINITE FE/t");

        // Addon: Creative Benchmark Blocks
        add("beyondstorage.ui.benchmark.creative_badge", "CREATIVE");
        add("beyondstorage.ui.benchmark.mode.pool", "SOURCE");
        add("beyondstorage.ui.benchmark.mode.drain", "VOID DRAIN");
        add("beyondstorage.ui.benchmark.net_prefix", "NET #%s");
        add("beyondstorage.ui.benchmark.standalone", "STANDALONE");
        add("beyondstorage.ui.benchmark.section_throughput", "LIVE THROUGHPUT");
        add("beyondstorage.ui.benchmark.section_filter", "TARGET FILTER");
        add("beyondstorage.ui.benchmark.kpi_rate", "RATE");
        add("beyondstorage.ui.benchmark.kpi_peak", "PEAK");
        add("beyondstorage.ui.benchmark.kpi_total", "TOTAL");
        add("beyondstorage.ui.benchmark.btn_clear", "CLEAR");
        add("beyondstorage.ui.benchmark.btn_reset", "RESET");
        add("beyondstorage.ui.benchmark.direct_on", "DIRECT CABLE: ON");
        add("beyondstorage.ui.benchmark.direct_off", "DIRECT CABLE: OFF");
        add("beyondstorage.ui.benchmark.label_cap", "RATE CAP:");
        add("beyondstorage.ui.benchmark.wildcard_all", "Wildcard (All items)");
        add("beyondstorage.ui.benchmark.pool_empty_hint", "Set filter item");
        add("beyondstorage.ui.benchmark.status.idle", "IDLE");
        add("beyondstorage.ui.benchmark.status.nominal", "NOMINAL");
        add("beyondstorage.ui.benchmark.status.switch_bw", "SWITCH BW LIMIT");
        add("beyondstorage.ui.benchmark.status.drive_bw", "DRIVE BW LIMIT");
        add("beyondstorage.ui.benchmark.status.storage_full", "STORAGE FULL");
        add("beyondstorage.ui.benchmark.status.storage_empty", "STORAGE EMPTY");
        add("beyondstorage.ui.benchmark.status.rate_capped", "RATE CAPPED");
        add("beyondstorage.ui.benchmark.status.no_power", "NO POWER");
        add("beyondstorage.ui.benchmark.status.port_deficit", "PORT DEFICIT");
        add("beyondstorage.ui.benchmark.status.capability_active", "PIPE ACTIVE");
        add("beyondstorage.ui.benchmark.status.cache_saturated_bypass", "CACHE BYPASS");
        add("beyondstorage.ui.benchmark.status.acl_denied", "ACL DENIED");
        add("beyondstorage.tooltip.benchmark.creative_header", "CREATIVE · BENCHMARK TOOL");
        add("beyondstorage.tooltip.benchmark.pool_desc", "Infinite virtual item source (Ingress)");
        add("beyondstorage.tooltip.benchmark.drain_desc", "Infinite item void drain (Egress)");
        add("beyondstorage.tooltip.benchmark.zero_overhead", "0 Switch-Ports · 0 FE/t");

        // Hotfix 3.0B2-C: HP iLO Locator Beacon, Live BW, Recent Jobs, Stage-2 Filter & ANY ITEM
        add("beyondstorage.ui.locator.hud_prefix", "LOCATOR");
        add("beyondstorage.ui.locator.badge_loc", "LOC");
        add("beyondstorage.ui.terminal.lbl_switch_bw", "SWITCH BW");
        add("beyondstorage.ui.terminal.lbl_drive_bw", "DRIVE BW");
        add("beyondstorage.ui.terminal.lbl_bw_in", "IN");
        add("beyondstorage.ui.terminal.lbl_bw_out", "OUT");
        add("beyondstorage.ui.terminal.no_recent_jobs", "No recent jobs");
        add("beyondstorage.ui.terminal.job_done", "DONE");
        add("beyondstorage.ui.terminal.job_cancelled", "CANCEL");
        add("beyondstorage.ui.terminal.btn_racks", "RACKS");
        add("beyondstorage.ui.terminal.btn_servers", "SERVERS");
        add("beyondstorage.ui.terminal.btn_clear_beacon", "CLEAR BEACON");
        add("beyondstorage.ui.terminal.no_servers", "No mounted servers");
        add("beyondstorage.ui.terminal.no_gate_named", "%s (No Gate)");
        add("beyondstorage.ui.research.stage2_search_hint", "Search");
        add("beyondstorage.ui.research.filter_all", "ALL");
        add("beyondstorage.ui.benchmark.any_item", "ANY ITEM");

        // Wave 3 hardware expansion: validation & tooltip keys (zero emojis)
        add("beyondstorage.validation.riser_chassis_mismatch", "%s requires a %sU chassis (installed: %sU)");
        add("beyondstorage.validation.height_or_width_exceeded", "%s (%s, %s) does not fit in %s");
        add("beyondstorage.validation.riser_slot_capacity_exceeded", "No free riser slot for %s (%s, %s, %s lanes)");
        add("beyondstorage.validation.mismatched_multi_socket_cpus", "Multi-socket board requires identical CPUs (%s vs %s)");
        add("beyondstorage.tooltip.riser.summary", "%sU Riser Cage · %s PCIe Slots");
        add("beyondstorage.tooltip.label.slots", "Slots");
        add("beyondstorage.tooltip.nic.ports", "%sx %s");
        add("beyondstorage.tooltip.nic.mlag_ready", "MLAG Dual-Homing Ready");
        add("beyondstorage.tooltip.card.zero_pcie_lanes", "0 PCIe Lanes");
        add("beyondstorage.tooltip.card.sas_expander_requires_hba", "Requires HBA / Controller");
        add("beyondstorage.tooltip.gpu.form_lp_single", "LP Single-Slot");
        add("beyondstorage.tooltip.gpu.form_lp_dual", "LP Dual-Slot");
        add("beyondstorage.tooltip.gpu.form_fh_single", "FH Single-Slot");
        add("beyondstorage.tooltip.gpu.form_fh_dual", "FH Dual-Slot");
        add("beyondstorage.tooltip.gpu.form_sxm", "SXM Mezzanine");

        // HOTFIX-02: server naming, in-place blueprints, smart bench drawer & TrueNAS 5 TREE (zero emojis)
        add("beyondstorage.tooltip.label.server_name", "Name");
        add("beyondstorage.ui.bench.server_name", "SERVER NAME");
        add("beyondstorage.ui.bench.tab_telemetry", "TELEM");
        add("beyondstorage.ui.bench.drawer_title", "NET PARTS");
        add("beyondstorage.ui.bench.smart_on", "SMART");
        add("beyondstorage.ui.bench.smart_off", "ALL");
        add("beyondstorage.ui.bench.no_network_link", "NO NETWORK LINK");

        // BeyondOS Desktop Shell & Enterprise Control Plane (zero emojis)
        add("beyondstorage.ui.beyondos.title", "BeyondOS");
        add("beyondstorage.ui.beyondos.app.storage", "STORAGE");
        add("beyondstorage.ui.beyondos.app.volumes", "VOLUMES");
        add("beyondstorage.ui.beyondos.app.network", "NETWORK");
        add("beyondstorage.ui.beyondos.app.routing", "ROUTING");
        add("beyondstorage.ui.beyondos.app.wireless", "WIRELESS");
        add("beyondstorage.ui.beyondos.app.compute", "COMPUTE");
        add("beyondstorage.ui.beyondos.app.telemetry", "TELEMETRY");
        add("beyondstorage.ui.beyondos.status.offline", "OFFLINE");
        add("beyondstorage.ui.beyondos.status.online", "ONLINE");
        add("beyondstorage.ui.beyondos.status.unpowered", "NO POWER");
        add("beyondstorage.ui.beyondos.status.vlan_fmt", "VLAN %s");
        add("beyondstorage.ui.beyondos.patch_tool.title", "PATCH TOOL");
        add("beyondstorage.ui.beyondos.patch_tool.cleared", "Patch selection cleared");
        add("beyondstorage.ui.beyondos.wireless.disconnected", "Disconnected");
        add("beyondstorage.ui.beyondos.network.disconnect", "DISCONNECT");
        add("beyondstorage.ui.beyondos.network.disconnect_link", "X DISCONNECT LINK");
        add("beyondstorage.ui.beyondos.network.disconnect_port", "DISCONNECT PORT");
        add("beyondstorage.ui.beyondos.telemetry.tab_links", "FABRIC LINKS");
        add("beyondstorage.ui.beyondos.telemetry.tab_nic_inventory", "NIC & PORT INVENTORY");
        add("beyondstorage.ui.beyondos.telemetry.col_device", "DEVICE");
        add("beyondstorage.ui.beyondos.telemetry.col_media", "MEDIA");
        add("beyondstorage.ui.beyondos.telemetry.col_max_spd", "MAX SPD");
        add("beyondstorage.ui.beyondos.telemetry.col_agg_bw", "AGG BW");
        add("beyondstorage.ui.creative_filter.all", "ALL");
        add("beyondstorage.ui.creative_filter.speed_1g", "1G/2.5G");
        add("beyondstorage.ui.creative_filter.speed_10g", "10G");
        add("beyondstorage.ui.creative_filter.speed_25g", "25G/40G");
        add("beyondstorage.ui.creative_filter.speed_100g", "100G");
        add("beyondstorage.ui.creative_filter.speed_400g", "400G/800G");
        add("beyondstorage.ui.creative_filter.role_rtr", "RTR");
        add("beyondstorage.ui.creative_filter.role_poe", "PoE");
        add("beyondstorage.ui.creative_filter.role_infra", "INFRA");
        add("beyondstorage.ui.creative_filter.brand_prefix", "BRAND: %s");
        add("beyondstorage.ui.creative_filter.brand_all", "ALL");
    }

    static String humanize(String path) {
        String[] parts = path.split("_");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                sb.append(' ');
            }
            String p = parts[i];
            if (p.matches("t[1-6]|([1-9]|1[0-6])u|ddr[1-5]|sxm2|sxm5|e[1-5]|m[1-5]")) {
                sb.append(p.toUpperCase(Locale.ROOT));
            } else if ("cpu".equals(p) || "gpu".equals(p) || "ram".equals(p) || "hba".equals(p)
                    || "nic".equals(p) || "ap".equals(p) || "mbc".equals(p)
                    || "hdd".equals(p) || "ssd".equals(p) || "sata".equals(p) || "sas".equals(p)
                    || "lff".equals(p) || "sff".equals(p)) {
                sb.append(p.toUpperCase(Locale.ROOT));
            } else if ("nvme".equals(p)) {
                sb.append("NVMe");
            } else {
                sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
            }
        }
        return sb.toString();
    }
}
