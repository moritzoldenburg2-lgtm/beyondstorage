package de.mts.beyondstorage.neoforge.datagen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.neoforge.component.BladeHardwareComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.data.research.ResearchProfileDefinition;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.hardware.HardwareProfileValidator;
import de.mts.beyondstorage.neoforge.hardware.HardwareValidationResult;
import de.mts.beyondstorage.neoforge.hardware.ResolvedServerProfile;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.hardware.ServerProfileBuilder;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Automated QA audit over all Phase 2.2B DataGen outputs under {@code src/generated/resources}.
 * Runs headlessly in JUnit 5 without starting Minecraft.
 */
class DataGenAuditTest {
    private static final Path GENERATED_ROOT = Path.of("src/generated/resources");

    private static final List<String> GAMEPLAY_BLOCKS = List.of(
            "server_rack", "toploader_drawer", "cooling_tower", "active_cooling_tower", "network_cable", "cable_tray", "standalone_cable", "machine_gate", "terminal",
            "access_point", "ap_wifi6_1g", "ap_wifi7_10g", "ap_enterprise_25g",
            "server_bench", "research_bay", "wafer_press", "condensate_extractor",
            "silica_matrix", "silicon_stalactite", "condensate_basin", "silicate_ore", "deepslate_silicate_ore",
            "creative_item_pool", "creative_item_drain"
    );

    private static final List<String> FLUID_IDS = List.of(
            "liquid_monosilicon", "doped_photonic_fluid", "dielectric_coolant"
    );

    private static final Set<String> PROHIBITED_RECIPE_OUTPUTS = Set.of(
            "beyondstorage:server_1u",
            "beyondstorage:server_2u",
            "beyondstorage:server_3u",
            "beyondstorage:server_4u",
            "beyondstorage:silicon_stalactite",
            "beyondstorage:power_module_creative_8u",
            "beyondstorage:creative_item_pool",
            "beyondstorage:creative_item_drain"
    );

    private static final List<String> EXPECTED_RESEARCH_PROFILES = List.of(
            "crafting_table", "stonecutter", "furnace", "blast_furnace",
            "smoker", "wafer_press", "condensate_extractor"
    );

    private static final List<String> VALIDATION_KEYS = List.of(
            "beyondstorage.validation.missing_chassis",
            "beyondstorage.validation.invalid_chassis_category",
            "beyondstorage.validation.missing_board",
            "beyondstorage.validation.invalid_board_category",
            "beyondstorage.validation.unknown_component",
            "beyondstorage.validation.blade_board_rejects_direct_ram",
            "beyondstorage.validation.blade_enclosure_empty",
            "beyondstorage.validation.too_many_blades",
            "beyondstorage.validation.invalid_blade_category",
            "beyondstorage.validation.missing_cpu",
            "beyondstorage.validation.too_many_cpus",
            "beyondstorage.validation.too_many_ram_sticks",
            "beyondstorage.validation.blade_not_allowed_on_board",
            "beyondstorage.validation.too_many_gpus",
            "beyondstorage.validation.invalid_gpu_category",
            "beyondstorage.validation.incompatible_gpu_slot",
            "beyondstorage.validation.invalid_card_category",
            "beyondstorage.validation.incompatible_card_slot",
            "beyondstorage.validation.expansion_slots_exceeded",
            "beyondstorage.validation.invalid_drive_category",
            "beyondstorage.validation.drive_bays_exceeded",
            "beyondstorage.validation.max_per_server_exceeded",
            "beyondstorage.validation.min_chassis_u_violated",
            "beyondstorage.validation.required_chassis_tag_mismatch",
            "beyondstorage.validation.invalid_cpu_category",
            "beyondstorage.validation.incompatible_cpu_socket",
            "beyondstorage.validation.invalid_ram_category",
            "beyondstorage.validation.incompatible_memory_type",
            "beyondstorage.validation.lanes_exceeded",
            "beyondstorage.validation.expander_requires_controller",
            "beyondstorage.validation.too_many_front_modules",
            "beyondstorage.validation.invalid_front_module_category",
            "beyondstorage.validation.disallowed_front_module",
            "beyondstorage.validation.missing_lff_bay",
            "beyondstorage.validation.missing_sff_bay",
            "beyondstorage.validation.missing_nvme_bay",
            "beyondstorage.validation.missing_nvme_lanes",
            "beyondstorage.validation.missing_sas_port",
            "beyondstorage.validation.missing_sata_sas_port",
            "beyondstorage.validation.riser_chassis_mismatch",
            "beyondstorage.validation.height_or_width_exceeded",
            "beyondstorage.validation.riser_slot_capacity_exceeded",
            "beyondstorage.validation.mismatched_multi_socket_cpus"
    );

    private static final List<String> EXOTIC_KEYS = List.of(
            "beyondstorage.exotic.fe_conversion",
            "beyondstorage.exotic.substitute_item",
            "beyondstorage.exotic.substitute_fluid"
    );

    private static final List<String> UI_KEYS = List.of(
            "beyondstorage.ui.rack.title",
            "beyondstorage.ui.rack.status_offline",
            "beyondstorage.ui.rack.badge_host",
            "beyondstorage.ui.rack.badge_follower",
            "beyondstorage.ui.rack.badge_unpowered",
            "beyondstorage.ui.rack.badge_throttled",
            "beyondstorage.ui.rack.badge_port_deficit",
            "beyondstorage.ui.rack.badge_ups_discharge",
            "beyondstorage.ui.rack.section_16u",
            "beyondstorage.ui.rack.section_thermals",
            "beyondstorage.ui.rack.section_inspector",
            "beyondstorage.ui.rack.throttling_pct",
            "beyondstorage.ui.rack.cooling_none",
            "beyondstorage.ui.rack.cooling_air",
            "beyondstorage.ui.rack.cooling_fluid",
            "beyondstorage.ui.rack.cooling_unpowered",
            "beyondstorage.ui.rack.active_cooling_air",
            "beyondstorage.ui.rack.active_cooling_fluid",
            "beyondstorage.ui.rack.active_cooling_unpowered",
            "beyondstorage.ui.rack.summary_units",
            "beyondstorage.ui.rack.summary_modules",
            "beyondstorage.ui.rack.inspector_hint",
            "beyondstorage.ui.rack.insp_role",
            "beyondstorage.ui.rack.insp_cpu",
            "beyondstorage.ui.rack.insp_ram",
            "beyondstorage.ui.rack.insp_gpu",
            "beyondstorage.ui.rack.insp_drives",
            "beyondstorage.ui.rack.insp_power_heat",
            "beyondstorage.ui.rack.insp_ports",
            "beyondstorage.ui.rack.insp_bw_pool",
            "beyondstorage.ui.rack.insp_power",
            "beyondstorage.ui.rack.insp_heat",
            "beyondstorage.ui.rack.insp_ups_charge",
            "beyondstorage.ui.rack.insp_ups_io",
            "beyondstorage.ui.rack.insp_autonomy",
            "beyondstorage.ui.rack.insp_cooling",
            "beyondstorage.ui.rack.insp_subnet",
            "beyondstorage.ui.rack.insp_router_active",
            "beyondstorage.ui.rack.router_phase3_hint",
            "beyondstorage.ui.rack.btn_network_overview",
            "beyondstorage.ui.rack.btn_open_terminal",
            "beyondstorage.ui.rack.btn_close",
            "beyondstorage.ui.rack.overview_title",
            "beyondstorage.ui.rack.ov_network",
            "beyondstorage.ui.rack.ov_racks",
            "beyondstorage.ui.rack.ov_anchor",
            "beyondstorage.ui.rack.ov_ports",
            "beyondstorage.ui.rack.ov_port_breakdown",
            "beyondstorage.ui.rack.ov_bandwidth",
            "beyondstorage.ui.rack.ov_energy",
            "beyondstorage.ui.rack.ov_ups",
            "beyondstorage.ui.rack.ov_autonomy",
            "beyondstorage.ui.rack.ov_items",
            "beyondstorage.ui.rack.ov_fluids",
            "beyondstorage.ui.rack.msg_offline",
            "beyondstorage.ui.rack.msg_no_space",
            "beyondstorage.ui.rack.msg_installed",
            "beyondstorage.ui.rack.msg_extracted",
            "beyondstorage.ui.rack.msg_bezel_mounted",
            "beyondstorage.ui.rack.msg_bezel_swapped",
            "beyondstorage.ui.rack.msg_bezel_identical",
            "beyondstorage.ui.rack.msg_bezel_not_server",
            "beyondstorage.ui.server_bench.bezel",
            "beyondstorage.ui.server_bench.bezel_tooltip",
            "tooltip.beyondstorage.server_bezel",
            "beyondstorage.ui.gate.title",
            "beyondstorage.ui.gate.mode_importer",
            "beyondstorage.ui.gate.mode_exporter",
            "beyondstorage.ui.gate.mode_crafting",
            "beyondstorage.ui.gate.mode_subnet",
            "beyondstorage.ui.gate.badge_offline",
            "beyondstorage.ui.gate.badge_no_port",
            "beyondstorage.ui.gate.badge_paused",
            "beyondstorage.ui.gate.badge_loaded",
            "beyondstorage.ui.gate.section_filter",
            "beyondstorage.ui.gate.section_priority",
            "beyondstorage.ui.gate.target_face",
            "beyondstorage.ui.gate.fe_bridge_on",
            "beyondstorage.ui.gate.fe_bridge_off",
            "beyondstorage.ui.gate.filter_whitelist",
            "beyondstorage.ui.gate.filter_blacklist",
            "beyondstorage.ui.gate.filter_whitelist_tooltip",
            "beyondstorage.ui.gate.filter_blacklist_tooltip",
            "beyondstorage.ui.gate.filter_set_hint",
            "beyondstorage.ui.gate.filter_clear_hint",
            "beyondstorage.ui.gate.msg_attach_to_cable",
            "beyondstorage.ui.gate.msg_side_occupied",
            "beyondstorage.ui.extractor.title",
            "beyondstorage.ui.extractor.batch_cycle",
            "beyondstorage.ui.extractor.status_offline",
            "beyondstorage.ui.extractor.status_unpowered",
            "beyondstorage.ui.extractor.status_no_port",
            "beyondstorage.ui.extractor.status_ok",
            "beyondstorage.ui.extractor.status_missing_input",
            "beyondstorage.ui.extractor.status_storage_full",
            "beyondstorage.ui.extractor.status_bw_limit",
            "beyondstorage.ui.extractor.status_empty",
            "beyondstorage.ui.ap.title",
            "beyondstorage.ui.ap.btn_link",
            "beyondstorage.ui.ap.btn_show_range",
            "beyondstorage.ui.ap.status_offline",
            "beyondstorage.ui.ap.status_unpowered",
            "beyondstorage.ui.ap.status_no_port",
            "beyondstorage.ui.ap.status_online",
            "beyondstorage.ui.ap.radius_line",
            "beyondstorage.ui.ap.load_line",
            "beyondstorage.ui.ap.tablet_bound",
            "beyondstorage.ui.ap.tablet_unbound",
            "beyondstorage.ui.ap.tablet_missing",
            "beyondstorage.ui.terminal.title",
            "beyondstorage.ui.terminal.title_kvm",
            "beyondstorage.ui.terminal.title_tablet",
            "beyondstorage.ui.terminal.tab_storage",
            "beyondstorage.ui.terminal.tab_compute",
            "beyondstorage.ui.terminal.tab_topology",
            "beyondstorage.ui.terminal.tab_recipes",
            "beyondstorage.ui.terminal.tab_crafting",
            "beyondstorage.ui.terminal.tab_network",
            "beyondstorage.ui.terminal.search_hint",
            "beyondstorage.ui.terminal.recipes_search_hint",
            "beyondstorage.ui.terminal.badge_ram_overcommit",
            "beyondstorage.ui.terminal.ap_signal",
            "beyondstorage.ui.terminal.filter_all",
            "beyondstorage.ui.terminal.filter_items",
            "beyondstorage.ui.terminal.filter_fluids",
            "beyondstorage.ui.terminal.sort_amount",
            "beyondstorage.ui.terminal.sort_name",
            "beyondstorage.ui.terminal.btn_clear",
            "beyondstorage.ui.terminal.storage_stats",
            "beyondstorage.ui.terminal.lbl_items",
            "beyondstorage.ui.terminal.lbl_fluids",
            "beyondstorage.ui.terminal.lbl_bandwidth",
            "beyondstorage.ui.terminal.recent_jobs",
            "beyondstorage.ui.terminal.tooltip_craftable",
            "beyondstorage.ui.terminal.tooltip_subnet",
            "beyondstorage.ui.terminal.warning_offline",
            "beyondstorage.ui.terminal.warning_full",
            "beyondstorage.ui.terminal.hint_lmb",
            "beyondstorage.ui.terminal.hint_rmb",
            "beyondstorage.ui.terminal.crafting_grid",
            "beyondstorage.ui.terminal.compute_pool",
            "beyondstorage.ui.terminal.cpu_pool",
            "beyondstorage.ui.terminal.ram_pool",
            "beyondstorage.ui.terminal.gpu_pool",
            "beyondstorage.ui.terminal.ram.tip_active",
            "beyondstorage.ui.terminal.ram.tip_pinned",
            "beyondstorage.ui.terminal.ram.tip_kernel",
            "beyondstorage.ui.terminal.ram.tip_free",
            "beyondstorage.ui.terminal.active_jobs",
            "beyondstorage.ui.terminal.no_jobs",
            "beyondstorage.ui.terminal.job_running",
            "beyondstorage.ui.terminal.job_chunk_paused",
            "beyondstorage.ui.terminal.job_power_paused",
            "beyondstorage.ui.terminal.pinned_plans",
            "beyondstorage.ui.terminal.no_pins",
            "beyondstorage.ui.terminal.pin_valid",
            "beyondstorage.ui.terminal.pin_stale",
            "beyondstorage.ui.terminal.pin_stale_recipe",
            "beyondstorage.ui.terminal.pin_stale_kernel",
            "beyondstorage.ui.terminal.btn_cancel",
            "beyondstorage.ui.terminal.btn_start",
            "beyondstorage.ui.terminal.btn_unpin",
            "beyondstorage.ui.terminal.lbl_ports",
            "beyondstorage.ui.terminal.lbl_switch_pool",
            "beyondstorage.ui.terminal.lbl_power_ups",
            "beyondstorage.ui.terminal.rack_health",
            "beyondstorage.ui.terminal.subnets",
            "beyondstorage.ui.terminal.no_subnets",
            "beyondstorage.ui.terminal.col_output",
            "beyondstorage.ui.terminal.col_mode",
            "beyondstorage.ui.terminal.col_cpu",
            "beyondstorage.ui.terminal.col_fe",
            "beyondstorage.ui.terminal.col_source",
            "beyondstorage.ui.terminal.recipe_cpu_scaled",
            "beyondstorage.ui.terminal.modal.title",
            "beyondstorage.ui.terminal.modal.pin_ram",
            "beyondstorage.ui.terminal.modal.btn_start",
            "beyondstorage.ui.terminal.modal.btn_cancel",
            "beyondstorage.ui.terminal.modal.btn_plan",
            "beyondstorage.ui.terminal.modal.pinned_fast",
            "beyondstorage.ui.terminal.modal.status_ready",
            "beyondstorage.ui.terminal.modal.status_failed",
            "beyondstorage.ui.terminal.modal.no_materials",
            "beyondstorage.ui.terminal.modal.compiling",
            "beyondstorage.ui.terminal.modal.pin_ram_low",
            "beyondstorage.ui.terminal.modal.pin_ram_free",
            "beyondstorage.ui.terminal.err.missing_raw",
            "beyondstorage.ui.terminal.err.insufficient_ram",
            "beyondstorage.ui.terminal.err.cycle_detected",
            "beyondstorage.ui.terminal.err.positive_dupe_cycle",
            "beyondstorage.ui.terminal.err.exceeds_gpu_limit",
            "beyondstorage.ui.terminal.err.no_gpu",
            "beyondstorage.ui.terminal.err.no_external_gate",
            "beyondstorage.ui.terminal.err.invalid_amount",
            "beyondstorage.ui.terminal.err.unknown_target",
            "beyondstorage.ui.terminal.tablet.runtime_offline",
            "beyondstorage.ui.terminal.tablet.lost_item",
            "beyondstorage.ui.terminal.tablet.out_of_range",
            "beyondstorage.ui.terminal.tablet.wrong_dimension",
            "beyondstorage.ui.terminal.tablet.no_ap",
            "beyondstorage.ui.terminal.tablet.port_deficit",
            "beyondstorage.ui.terminal.tablet.unpowered",
            "beyondstorage.ui.terminal.tablet.offline",
            "beyondstorage.tooltip.tablet.unlinked",
            "beyondstorage.tooltip.tablet.linked",
            "beyondstorage.ui.press.title",
            "beyondstorage.ui.press.status.idle",
            "beyondstorage.ui.press.status.pressing",
            "beyondstorage.ui.press.status.no_power",
            "beyondstorage.ui.press.status.output_full",
            "beyondstorage.ui.press.slot.mask",
            "beyondstorage.ui.press.fluid_tooltip",
            "beyondstorage.ui.press.progress",
            "beyondstorage.ui.press.energy",
            "beyondstorage.tooltip.drive.partition",
            "beyondstorage.ui.rack.btn_open_router",
            "beyondstorage.ui.bench.title",
            "beyondstorage.ui.bench.mode_server",
            "beyondstorage.ui.bench.mode_blade",
            "beyondstorage.ui.bench.mode_standby",
            "beyondstorage.ui.bench.slot_base",
            "beyondstorage.ui.bench.slot_board",
            "beyondstorage.ui.bench.blade_no_board",
            "beyondstorage.ui.bench.section_cpu",
            "beyondstorage.ui.bench.section_blades",
            "beyondstorage.ui.bench.section_exp",
            "beyondstorage.ui.bench.section_ram",
            "beyondstorage.ui.bench.section_drives",
            "beyondstorage.ui.bench.section_status",
            "beyondstorage.ui.bench.section_telemetry",
            "beyondstorage.ui.bench.status_standby",
            "beyondstorage.ui.bench.status_ready",
            "beyondstorage.ui.bench.status_error",
            "beyondstorage.ui.bench.hint_insert_base",
            "beyondstorage.ui.bench.hint_insert_board",
            "beyondstorage.ui.bench.dual_gpu_locked",
            "beyondstorage.ui.bench.dual_gpu_tooltip",
            "beyondstorage.ui.bench.synergy_active",
            "beyondstorage.ui.bench.insp_height",
            "beyondstorage.ui.bench.insp_variant",
            "beyondstorage.ui.bench.insp_cores",
            "beyondstorage.ui.bench.insp_clock",
            "beyondstorage.ui.bench.insp_ram",
            "beyondstorage.ui.bench.insp_gpu_batch",
            "beyondstorage.ui.bench.insp_gpu_gcu",
            "beyondstorage.ui.bench.insp_gpu_nodes",
            "beyondstorage.ui.bench.insp_bays",
            "beyondstorage.ui.bench.insp_lanes",
            "beyondstorage.ui.bench.no_local_ram_hint",
            "beyondstorage.ui.bench.insp_item_cap",
            "beyondstorage.ui.bench.insp_fluid_cap",
            "beyondstorage.ui.bench.insp_bandwidth",
            "beyondstorage.ui.bench.insp_power",
            "beyondstorage.ui.bench.insp_heat",
            "beyondstorage.ui.bench.btn_build_server",
            "beyondstorage.ui.bench.btn_save_changes",
            "beyondstorage.ui.bench.btn_build_blade",
            "beyondstorage.ui.research.title",
            "beyondstorage.ui.research.tab_analysis",
            "beyondstorage.ui.research.tab_kernels",
            "beyondstorage.ui.research.status_online",
            "beyondstorage.ui.research.status_offline",
            "beyondstorage.ui.research.status_unpowered",
            "beyondstorage.ui.research.status_no_port",
            "beyondstorage.ui.research.status_scanning",
            "beyondstorage.ui.research.gpu_rate",
            "beyondstorage.ui.research.ram_summary",
            "beyondstorage.ui.research.preview_empty",
            "beyondstorage.ui.research.class_a",
            "beyondstorage.ui.research.class_b",
            "beyondstorage.ui.research.class_c",
            "beyondstorage.ui.research.tier_1",
            "beyondstorage.ui.research.tier_2",
            "beyondstorage.ui.research.metrics_cost",
            "beyondstorage.ui.research.metrics_mult",
            "beyondstorage.ui.research.btn_analyze_hardware",
            "beyondstorage.ui.research.btn_confirm_destroy",
            "beyondstorage.ui.research.scan_idle",
            "beyondstorage.ui.research.scan_progress",
            "beyondstorage.ui.research.section_recipes",
            "beyondstorage.ui.research.recipes_empty",
            "beyondstorage.ui.research.badge_unlocked",
            "beyondstorage.ui.research.btn_analyze_recipe",
            "beyondstorage.ui.research.section_kernel_ram",
            "beyondstorage.ui.research.kernels_empty",
            "beyondstorage.ui.research.kernel_loaded",
            "beyondstorage.ui.research.kernel_unloaded",
            "beyondstorage.ui.research.kernel_suspended",
            "beyondstorage.ui.research.btn_load",
            "beyondstorage.ui.research.btn_unload",
            "beyondstorage.ui.research.block_not_virtualizable",
            "beyondstorage.ui.research.block_exotic_no_adapter",
            "beyondstorage.ui.research.block_already_researched",
            "beyondstorage.ui.research.block_job_active",
            "beyondstorage.ui.research.block_no_gpu",
            "beyondstorage.ui.research.block_ready",
            "beyondstorage.ui.router.title",
            "beyondstorage.ui.router.btn_back",
            "beyondstorage.ui.router.badge_linked",
            "beyondstorage.ui.router.badge_cycle_blocked",
            "beyondstorage.ui.router.badge_standby",
            "beyondstorage.ui.router.hop_bw",
            "beyondstorage.ui.router.fe_bridge_on",
            "beyondstorage.ui.router.fe_bridge_off",
            "beyondstorage.ui.router.max_fe_label",
            "beyondstorage.ui.router.max_fe_hint",
            "beyondstorage.ui.router.unsaved",
            "beyondstorage.ui.router.col_inbound",
            "beyondstorage.ui.router.col_outbound",
            "beyondstorage.ui.router.mode_whitelist",
            "beyondstorage.ui.router.mode_blacklist",
            "beyondstorage.ui.router.empty_slot_hint",
            "beyondstorage.ui.router.btn_apply",
            "beyondstorage.ui.router.hint_controls",
            "beyondstorage.ui.router.tooltip_perm_v",
            "beyondstorage.ui.router.tooltip_perm_t",
            "beyondstorage.ui.router.tooltip_perm_c",
            "beyondstorage.tooltip.label.memory",
            "beyondstorage.tooltip.label.cores",
            "beyondstorage.tooltip.label.clock",
            "beyondstorage.tooltip.label.socket",
            "beyondstorage.tooltip.label.fits",
            "beyondstorage.tooltip.label.min_chassis",
            "beyondstorage.tooltip.label.blade_bays",
            "beyondstorage.tooltip.label.cpu_sockets",
            "beyondstorage.tooltip.label.expansion",
            "beyondstorage.tooltip.label.native_drives",
            "beyondstorage.tooltip.label.slot",
            "beyondstorage.tooltip.label.batch_factor",
            "beyondstorage.tooltip.label.max_nodes",
            "beyondstorage.tooltip.label.height",
            "beyondstorage.tooltip.label.max_drive_bays",
            "beyondstorage.tooltip.label.max_expansion",
            "beyondstorage.tooltip.label.form_factor",
            "beyondstorage.tooltip.label.capacity",
            "beyondstorage.tooltip.label.installed_cpus",
            "beyondstorage.tooltip.label.installed_ram",
            "beyondstorage.tooltip.label.cooling",
            "beyondstorage.tooltip.label.stored",
            "beyondstorage.tooltip.label.range",
            "beyondstorage.tooltip.label.output",
            "beyondstorage.tooltip.label.board",
            "beyondstorage.tooltip.label.blades",
            "beyondstorage.tooltip.label.cpu",
            "beyondstorage.tooltip.label.ram",
            "beyondstorage.tooltip.label.gpu",
            "beyondstorage.tooltip.label.drives",
            "beyondstorage.tooltip.label.power",
            "beyondstorage.tooltip.label.heat",
            "beyondstorage.tooltip.lanes_count",
            "beyondstorage.tooltip.lanes_short",
            "beyondstorage.tooltip.slot_single",
            "beyondstorage.tooltip.slot_dual",
            "beyondstorage.tooltip.cpu.profile_high_clock",
            "beyondstorage.tooltip.cpu.profile_many_core",
            "beyondstorage.tooltip.cpu.profile_standard",
            "beyondstorage.tooltip.cpu.step_ticks",
            "beyondstorage.tooltip.board.ram_slots",
            "beyondstorage.tooltip.board.ram_via_blades",
            "beyondstorage.tooltip.board.onboard_bays",
            "beyondstorage.tooltip.board.synergy",
            "beyondstorage.tooltip.gpu.role_sxm",
            "beyondstorage.tooltip.gpu.role_mbc",
            "beyondstorage.tooltip.gpu.role_vidia",
            "beyondstorage.tooltip.gpu.sxm_synergy",
            "beyondstorage.tooltip.chassis.max_gpus",
            "beyondstorage.tooltip.blade.capacity",
            "beyondstorage.tooltip.card.max_per_server",
            "beyondstorage.tooltip.card.sas_expander",
            "beyondstorage.tooltip.card.hba",
            "beyondstorage.tooltip.card.bandwidth",
            "beyondstorage.tooltip.card.overdrive",
            "beyondstorage.tooltip.card.eco",
            "beyondstorage.tooltip.card.research",
            "beyondstorage.tooltip.drive.item",
            "beyondstorage.tooltip.drive.fluid",
            "beyondstorage.tooltip.router.summary",
            "beyondstorage.tooltip.rack_terminal.summary",
            "beyondstorage.tooltip.extractor.base_fe",
            "beyondstorage.tooltip.bezel.summary",
            "beyondstorage.tooltip.bezel.usage",
            "beyondstorage.ui.bench.slot_front",
            "beyondstorage.ui.bench.section_priority",
            "beyondstorage.ui.bench.insp_sata_sas",
            "beyondstorage.ui.bench.insp_u2_nvme",
            "beyondstorage.ui.bench.insp_m2_carrier",
            "beyondstorage.ui.bench.insp_storage_bw",
            "beyondstorage.ui.bench.insp_priority",
            "beyondstorage.ui.bench.insp_fan_cooling",
            "beyondstorage.tooltip.label.interface",
            "beyondstorage.tooltip.label.drive_speed",
            "beyondstorage.tooltip.label.front_slots",
            "beyondstorage.tooltip.label.internal_bays",
            "beyondstorage.tooltip.label.storage_bw",
            "beyondstorage.tooltip.label.priority",
            "beyondstorage.tooltip.drive.ff_lff",
            "beyondstorage.tooltip.drive.ff_sff",
            "beyondstorage.tooltip.drive.ff_nvme",
            "beyondstorage.tooltip.front.blank",
            "beyondstorage.tooltip.front.fan",
            "beyondstorage.tooltip.front.bay_lff",
            "beyondstorage.tooltip.front.bay_sff",
            "beyondstorage.tooltip.front.bay_nvme",
            "beyondstorage.tooltip.card.sata_ports",
            "beyondstorage.tooltip.card.sas_ports",
            "beyondstorage.tooltip.card.nvme_lanes",
            "beyondstorage.tooltip.card.nvme_carrier",
            "beyondstorage.ui.rack.btn_extend_drawer",
            "beyondstorage.ui.rack.btn_retract_drawer",
            "beyondstorage.ui.rack.badge_drawer_open",
            "beyondstorage.ui.toploader.title",
            "beyondstorage.ui.toploader.btn_retract",
            "beyondstorage.ui.toploader.msg_aisle_blocked",
            "beyondstorage.ui.toploader.msg_no_port",
            "beyondstorage.ui.toploader.msg_nvme_rejected",
            "beyondstorage.ui.toploader.msg_invalid_drive",
            "beyondstorage.ui.toploader.msg_sas_port_required",
            "beyondstorage.ui.toploader.hud_empty",
            "beyondstorage.ui.toploader.hud_no_port",
            "beyondstorage.ui.toploader.tooltip_no_port",
            "beyondstorage.ui.rack.badge_creative",
            "beyondstorage.ui.power.infinite",
            "beyondstorage.tooltip.power.creative_infinite",
            "beyondstorage.ui.benchmark.creative_badge",
            "beyondstorage.ui.benchmark.mode.pool",
            "beyondstorage.ui.benchmark.mode.drain",
            "beyondstorage.ui.benchmark.net_prefix",
            "beyondstorage.ui.benchmark.standalone",
            "beyondstorage.ui.benchmark.section_throughput",
            "beyondstorage.ui.benchmark.section_filter",
            "beyondstorage.ui.benchmark.kpi_rate",
            "beyondstorage.ui.benchmark.kpi_peak",
            "beyondstorage.ui.benchmark.kpi_total",
            "beyondstorage.ui.benchmark.btn_clear",
            "beyondstorage.ui.benchmark.btn_reset",
            "beyondstorage.ui.benchmark.direct_on",
            "beyondstorage.ui.benchmark.direct_off",
            "beyondstorage.ui.benchmark.label_cap",
            "beyondstorage.ui.benchmark.wildcard_all",
            "beyondstorage.ui.benchmark.pool_empty_hint",
            "beyondstorage.ui.benchmark.status.idle",
            "beyondstorage.ui.benchmark.status.nominal",
            "beyondstorage.ui.benchmark.status.switch_bw",
            "beyondstorage.ui.benchmark.status.drive_bw",
            "beyondstorage.ui.benchmark.status.storage_full",
            "beyondstorage.ui.benchmark.status.storage_empty",
            "beyondstorage.ui.benchmark.status.rate_capped",
            "beyondstorage.ui.benchmark.status.no_power",
            "beyondstorage.ui.benchmark.status.port_deficit",
            "beyondstorage.ui.benchmark.status.capability_active",
            "beyondstorage.tooltip.benchmark.creative_header",
            "beyondstorage.tooltip.benchmark.pool_desc",
            "beyondstorage.tooltip.benchmark.drain_desc",
            "beyondstorage.tooltip.benchmark.zero_overhead",
            "beyondstorage.ui.locator.hud_prefix",
            "beyondstorage.ui.locator.badge_loc",
            "beyondstorage.ui.terminal.lbl_switch_bw",
            "beyondstorage.ui.terminal.lbl_drive_bw",
            "beyondstorage.ui.terminal.lbl_bw_in",
            "beyondstorage.ui.terminal.lbl_bw_out",
            "beyondstorage.ui.terminal.no_recent_jobs",
            "beyondstorage.ui.terminal.job_done",
            "beyondstorage.ui.terminal.job_cancelled",
            "beyondstorage.ui.terminal.btn_racks",
            "beyondstorage.ui.terminal.btn_servers",
            "beyondstorage.ui.terminal.btn_clear_beacon",
            "beyondstorage.ui.terminal.no_servers",
            "beyondstorage.ui.terminal.no_gate_named",
            "beyondstorage.ui.research.stage2_search_hint",
            "beyondstorage.ui.research.filter_all",
            "beyondstorage.ui.benchmark.any_item",
            "beyondstorage.tooltip.riser.summary",
            "beyondstorage.tooltip.label.slots",
            "beyondstorage.tooltip.nic.ports",
            "beyondstorage.tooltip.nic.mlag_ready",
            "beyondstorage.tooltip.card.zero_pcie_lanes",
            "beyondstorage.tooltip.card.sas_expander_requires_hba",
            "beyondstorage.tooltip.gpu.form_lp_single",
            "beyondstorage.tooltip.gpu.form_lp_dual",
            "beyondstorage.tooltip.gpu.form_fh_single",
            "beyondstorage.tooltip.gpu.form_fh_dual",
            "beyondstorage.tooltip.gpu.form_sxm"
    );

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("beyondstorage", path);
    }

    private static JsonObject readJson(Path path) throws IOException {
        String content = Files.readString(path, StandardCharsets.UTF_8);
        return JsonParser.parseString(content).getAsJsonObject();
    }

    private static List<Path> listJsonFiles(Path dir) throws IOException {
        assertTrue(Files.isDirectory(dir), "Expected directory to exist: " + dir.toAbsolutePath());
        try (Stream<Path> stream = Files.walk(dir)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".json"))
                    .sorted()
                    .toList();
        }
    }

    @Test
    void hardwareDatapackContains741ValidDefinitionsAndValidatesRealBuilds() throws IOException {
        Path hwDir = GENERATED_ROOT.resolve("data/beyondstorage/beyondstorage/hardware");
        List<Path> files = listJsonFiles(hwDir);
        assertEquals(741, files.size(), "Expected exactly 741 hardware datapack JSON files");

        List<HardwareDefinition> definitions = new ArrayList<>(files.size());
        Map<String, Integer> categoryCounts = new TreeMap<>();
        int boardWithLanes = 0;
        for (Path file : files) {
            JsonObject json = readJson(file);
            HardwareDefinition def = HardwareDefinition.CODEC
                    .parse(JsonOps.INSTANCE, json)
                    .getOrThrow(err -> new IllegalStateException("Failed to parse " + file + ": " + err));
            definitions.add(def);
            categoryCounts.merge(def.category(), 1, Integer::sum);
            if ("board".equals(def.category())) {
                assertTrue(def.slots().pcieLanes() > 0, () -> "Board must declare pcie_lanes > 0: " + def.item());
                boardWithLanes++;
            }
        }
        assertEquals(74, boardWithLanes, "Expected all 74 boards to declare pcie_lanes > 0");

        Map<String, Integer> expectedCategories = new TreeMap<>();
        expectedCategories.put("chassis", 13);
        expectedCategories.put("board", 74);
        expectedCategories.put("front_module", 5);
        expectedCategories.put("blade", 6);
        expectedCategories.put("cpu", 190);
        expectedCategories.put("ram", 61);
        expectedCategories.put("gpu", 90);
        expectedCategories.put("expansion_card", 122);
        expectedCategories.put("drive", 30);
        expectedCategories.put("switch", 120);
        expectedCategories.put("router", 16);
        expectedCategories.put("rack_terminal", 1);
        expectedCategories.put("cooling", 1);
        expectedCategories.put("power", 5);
        expectedCategories.put("transceiver", 3);
        expectedCategories.put("extractor_core", 4);
        assertEquals(expectedCategories, categoryCounts, "Hardware category distribution mismatch");

        HardwareLookup lookup = HardwareLookup.ofDefinitions(definitions);

        int builtSwitchRouterSpecs = 0;
        for (HardwareDefinition def : definitions) {
            if ("switch".equals(def.category()) || "router".equals(def.category())) {
                RackModuleSpec spec = ServerProfileBuilder.buildSimpleRackModuleSpec(
                        1000L + builtSwitchRouterSpecs, def.item(), lookup, ScalingSnapshot.DEFAULT
                ).orElseThrow(() -> new AssertionError("Switch/router must build RackModuleSpec: " + def.item()));
                int h = spec.getHeightU();
                assertTrue(h == 1 || h == 2 || h == 4 || h == 8,
                        () -> "Unexpected switch/router RackModuleSpec heightU=" + h + " for " + def.item());
                builtSwitchRouterSpecs++;
            }
        }
        assertEquals(136, builtSwitchRouterSpecs, "Expected all 136 switches/routers to build valid RackModuleSpecs");

        HardwareDefinition ups16 = lookup.findByItem(id("power_module_16u"))
                .orElseThrow(() -> new AssertionError("Missing power_module_16u"));
        assertEquals(16, ups16.stats().heightU());
        assertEquals(1_024_000_000L, ups16.stats().energyCapacityFe());
        assertEquals(2_048_000L, ups16.stats().energyIoPerTick());
        assertFalse(ups16.stats().creativePower());

        HardwareDefinition creative8 = lookup.findByItem(id("power_module_creative_8u"))
                .orElseThrow(() -> new AssertionError("Missing power_module_creative_8u"));
        assertEquals(8, creative8.stats().heightU());
        assertEquals(0L, creative8.stats().energyCapacityFe());
        assertTrue(creative8.stats().creativePower());

        HardwareDefinition hbaSata8 = lookup.findByItem(id("card_hba_sata_8"))
                .orElseThrow(() -> new AssertionError("Missing card_hba_sata_8"));
        assertEquals(8, hbaSata8.modifiers().addSataPorts());
        assertEquals(4, hbaSata8.compatibility().lanesRequired());

        HardwareDefinition hbaSas32 = lookup.findByItem(id("card_hba_sas_32"))
                .orElseThrow(() -> new AssertionError("Missing card_hba_sas_32"));
        assertEquals(32, hbaSas32.modifiers().addSasPorts());
        assertEquals(8, hbaSas32.compatibility().lanesRequired());

        HardwareDefinition nvmeExp16 = lookup.findByItem(id("card_nvme_expander_16"))
                .orElseThrow(() -> new AssertionError("Missing card_nvme_expander_16"));
        assertEquals(16, nvmeExp16.modifiers().addNvmeLanes());
        assertEquals(16, nvmeExp16.compatibility().lanesRequired());

        HardwareDefinition nvmeCarrier8 = lookup.findByItem(id("card_nvme_carrier_8"))
                .orElseThrow(() -> new AssertionError("Missing card_nvme_carrier_8"));
        assertEquals(8, nvmeCarrier8.modifiers().addInternalNvmeBays());
        assertEquals(16, nvmeCarrier8.compatibility().lanesRequired());

        RackModuleSpec kvmSpec = ServerProfileBuilder.buildSimpleRackModuleSpec(99L, id("rack_terminal"), lookup, ScalingSnapshot.DEFAULT)
                .orElseThrow(() -> new AssertionError("rack_terminal must build a RackModuleSpec"));
        assertEquals(de.mts.beyondstorage.core.rack.RackModuleKind.TERMINAL, kvmSpec.getKind());
        assertEquals(1, kvmSpec.getHeightU());
        assertEquals(1, kvmSpec.getPortsConsumed());
        assertEquals(15, kvmSpec.getFePerTick());

        // 1. Standard 1U server build (with front_bay_lff for hdd_item_t1)
        ServerHardwareComponent server1u = new ServerHardwareComponent(
                id("chassis_1u"),
                id("board_e1_entry"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_5160"))),
                List.of(id("ram_ddr1"), id("ram_ddr1")),
                List.of(id("gpu_vidia_t4")),
                List.of(),
                List.of(new ServerHardwareComponent.DriveRef(id("hdd_item_t1"), 1L)),
                java.util.Optional.empty(),
                List.of(id("front_bay_lff")),
                0
        );
        HardwareValidationResult res1u = HardwareProfileValidator.validate(server1u, lookup, ScalingSnapshot.DEFAULT);
        assertTrue(res1u.valid(), () -> "1U build failed: " + res1u.issues());
        ResolvedServerProfile profile1u = res1u.profile().orElseThrow();
        assertEquals(1, profile1u.heightU());
        assertEquals(ServerFrontVariant.GPU, profile1u.frontVariant());
        assertEquals(2_048L, profile1u.totalRamMb());
        RackModuleSpec spec1u = ServerProfileBuilder.buildServerRackModuleSpec(1L, server1u, lookup, ScalingSnapshot.DEFAULT).orElseThrow();
        assertEquals(1, spec1u.getHeightU());

        // 1b. 4U Storage Cluster with storage backplane, 2x SAS32, 4x front_fan, and 60 HDDs
        List<ServerHardwareComponent.DriveRef> clusterDrives = new ArrayList<>(60);
        for (int i = 1; i <= 60; i++) {
            clusterDrives.add(new ServerHardwareComponent.DriveRef(id("hdd_item_t1"), i));
        }
        ServerHardwareComponent storageCluster = new ServerHardwareComponent(
                id("chassis_4u_storage_cluster"),
                id("board_storage_backplane"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(id("cpu_exon_plat_8280"))),
                List.of(id("ram_ddr4"), id("ram_ddr5")),
                List.of(),
                List.of(id("card_hba_sas_32"), id("card_hba_sas_32")),
                clusterDrives,
                java.util.Optional.empty(),
                Collections.nCopies(4, id("front_fan")),
                25
        );
        HardwareValidationResult resCluster = HardwareProfileValidator.validate(storageCluster, lookup, ScalingSnapshot.DEFAULT);
        assertTrue(resCluster.valid(), () -> "4U storage cluster build failed: " + resCluster.issues());
        RackModuleSpec specCluster = ServerProfileBuilder.buildServerRackModuleSpec(4L, storageCluster, lookup, ScalingSnapshot.DEFAULT).orElseThrow();
        assertTrue(specCluster.isPulloutCapable(), "4U storage cluster must be pulloutCapable");
        assertEquals(25, specCluster.getStoragePriority());

        // 2. 4U SXM5 server build (verifies SXM synergy)
        ServerHardwareComponent server4uSxm = new ServerHardwareComponent(
                id("chassis_4u_sxm"),
                id("board_sxm5_octa"),
                List.of(
                        ServerHardwareComponent.InstalledBlade.cpu(id("cpu_mbc_epyk_9654")),
                        ServerHardwareComponent.InstalledBlade.cpu(id("cpu_mbc_epyk_9654"))
                ),
                Collections.nCopies(8, id("ram_ddr5")),
                Collections.nCopies(4, id("gpu_vidia_b200_sxm")),
                List.of(),
                List.of()
        );
        HardwareValidationResult resSxm = HardwareProfileValidator.validate(server4uSxm, lookup, ScalingSnapshot.DEFAULT);
        assertTrue(resSxm.valid(), () -> "4U SXM5 build failed: " + resSxm.issues());
        ResolvedServerProfile profileSxm = resSxm.profile().orElseThrow();
        assertEquals(4, profileSxm.heightU());
        assertTrue(profileSxm.sxmSynergyActive(), "Expected SXM synergy active for 4x identical B200 SXM GPUs");
        assertEquals(ServerFrontVariant.SXM, profileSxm.frontVariant());
        assertEquals(8 * 131_072L, profileSxm.totalRamMb());
        assertTrue(profileSxm.gpuGcuPerSec() > 4 * 51_200L, "Expected SXM GCU synergy boost above base 4x sum");
        assertTrue(ServerProfileBuilder.buildServerRackModuleSpec(2L, server4uSxm, lookup, ScalingSnapshot.DEFAULT).isPresent());

        // 3. 4U Blade enclosure build
        BladeHardwareComponent bladeHw = new BladeHardwareComponent(
                List.of(id("cpu_mbc_epyk_9754"), id("cpu_mbc_epyk_9754")),
                Collections.nCopies(4, id("ram_ddr5"))
        );
        ServerHardwareComponent server4uBlade = new ServerHardwareComponent(
                id("chassis_4u_blade"),
                id("board_blade_backplane"),
                List.of(
                        ServerHardwareComponent.InstalledBlade.blade(id("blade_node_m5"), bladeHw),
                        ServerHardwareComponent.InstalledBlade.blade(id("blade_node_m5"), bladeHw)
                ),
                List.of(),
                List.of(),
                List.of(),
                List.of()
        );
        HardwareValidationResult resBlade = HardwareProfileValidator.validate(server4uBlade, lookup, ScalingSnapshot.DEFAULT);
        assertTrue(resBlade.valid(), () -> "4U Blade build failed: " + resBlade.issues());
        ResolvedServerProfile profileBlade = resBlade.profile().orElseThrow();
        assertEquals(4, profileBlade.heightU());
        assertEquals(ServerFrontVariant.BLADE, profileBlade.frontVariant());
        assertEquals(4 * 128, profileBlade.manyCoreCores());
        assertEquals(8 * 131_072L, profileBlade.totalRamMb());
        assertTrue(ServerProfileBuilder.buildServerRackModuleSpec(3L, server4uBlade, lookup, ScalingSnapshot.DEFAULT).isPresent());
    }

    @Test
    void researchProfileDatapackContainsAll7ValidProfiles() throws IOException {
        Path rpDir = GENERATED_ROOT.resolve("data/beyondstorage/beyondstorage/research_profiles");
        List<Path> files = listJsonFiles(rpDir);
        assertEquals(7, files.size(), "Expected exactly 7 research profile datapack JSON files");

        Set<String> names = new HashSet<>();
        for (Path file : files) {
            JsonObject json = readJson(file);
            ResearchProfileDefinition def = ResearchProfileDefinition.CODEC
                    .parse(JsonOps.INSTANCE, json)
                    .getOrThrow(err -> new IllegalStateException("Failed to parse " + file + ": " + err));
            assertNotNull(def);
            String baseName = file.getFileName().toString().replace(".json", "");
            names.add(baseName);
        }
        assertEquals(new HashSet<>(EXPECTED_RESEARCH_PROFILES), names);
    }

    @Test
    void craftingRecipesHaveZeroIngredientMultisetCollisionsAndNoProhibitedOutputs() throws IOException {
        Path recipeDir = GENERATED_ROOT.resolve("data/beyondstorage/recipe");
        List<Path> files = listJsonFiles(recipeDir);
        assertFalse(files.isEmpty(), "Expected generated recipes");

        Map<Map<String, Integer>, String> seenMultisets = new HashMap<>();
        List<String> collisions = new ArrayList<>();
        List<String> prohibited = new ArrayList<>();

        for (Path file : files) {
            String relName = recipeDir.relativize(file).toString();
            JsonObject json = readJson(file);
            String type = json.get("type").getAsString();

            // Prohibited output check across ALL recipe types
            if (json.has("result") && json.get("result").isJsonObject()) {
                JsonObject result = json.getAsJsonObject("result");
                if (result.has("id")) {
                    String outId = result.get("id").getAsString();
                    if (PROHIBITED_RECIPE_OUTPUTS.contains(outId)) {
                        prohibited.add(relName + " -> " + outId);
                    }
                }
            }

            if ("minecraft:crafting_shaped".equals(type) || "minecraft:crafting_shapeless".equals(type)) {
                Map<String, Integer> multiset = normalizeIngredients(type, json);
                String previous = seenMultisets.putIfAbsent(multiset, relName);
                if (previous != null) {
                    collisions.add(previous + "  <==>  " + relName + " | ingredients=" + multiset);
                }
            }
        }

        assertTrue(prohibited.isEmpty(), () -> "Prohibited recipe outputs found:\n" + String.join("\n", prohibited));
        assertTrue(collisions.isEmpty(), () -> "Crafting recipe ingredient multiset collisions found:\n" + String.join("\n", collisions));
    }

    private static Map<String, Integer> normalizeIngredients(String type, JsonObject json) {
        Map<String, Integer> multiset = new TreeMap<>();
        if ("minecraft:crafting_shaped".equals(type)) {
            JsonObject keyObj = json.getAsJsonObject("key");
            JsonArray pattern = json.getAsJsonArray("pattern");
            for (JsonElement rowEl : pattern) {
                String row = rowEl.getAsString();
                for (int i = 0; i < row.length(); i++) {
                    char ch = row.charAt(i);
                    if (ch == ' ') {
                        continue;
                    }
                    String symbol = String.valueOf(ch);
                    assertTrue(keyObj.has(symbol), "Missing key '" + symbol + "' in shaped recipe");
                    String canonical = canonicalizeElement(keyObj.get(symbol));
                    multiset.merge(canonical, 1, Integer::sum);
                }
            }
        } else {
            JsonArray ingredients = json.getAsJsonArray("ingredients");
            for (JsonElement el : ingredients) {
                String canonical = canonicalizeElement(el);
                multiset.merge(canonical, 1, Integer::sum);
            }
        }
        return multiset;
    }

    private static String canonicalizeElement(JsonElement el) {
        if (el.isJsonPrimitive()) {
            return el.getAsString();
        }
        if (el.isJsonArray()) {
            List<String> parts = new ArrayList<>();
            for (JsonElement child : el.getAsJsonArray()) {
                parts.add(canonicalizeElement(child));
            }
            Collections.sort(parts);
            return "[" + String.join(",", parts) + "]";
        }
        if (el.isJsonObject()) {
            Map<String, String> sorted = new TreeMap<>();
            for (Map.Entry<String, JsonElement> e : el.getAsJsonObject().entrySet()) {
                sorted.put(e.getKey(), canonicalizeElement(e.getValue()));
            }
            return "{" + sorted + "}";
        }
        return el.toString();
    }

    @Test
    void lootTablesWorldgenModelsTexturesAndLangAreComplete() throws IOException {
        // 1. Loot tables for all non-proxy gameplay blocks (toploader_drawer and standalone_cable have NO loot tables)
        Path lootDir = GENERATED_ROOT.resolve("data/beyondstorage/loot_table/blocks");
        for (String block : GAMEPLAY_BLOCKS) {
            Path file = lootDir.resolve(block + ".json");
            if ("toploader_drawer".equals(block) || "standalone_cable".equals(block)) {
                assertFalse(Files.exists(file), "Block " + block + " must NOT have a loot table");
            } else {
                assertTrue(Files.isRegularFile(file), "Missing loot table for block: " + block);
            }
        }
        String serverRackLoot = Files.readString(lootDir.resolve("server_rack.json"), StandardCharsets.UTF_8);
        assertTrue(serverRackLoot.contains("beyondstorage:rack_contents"), "server_rack loot table must copy beyondstorage:rack_contents");
        assertFalse(serverRackLoot.contains("networkId"), "server_rack loot table must never leak networkId");
        assertFalse(serverRackLoot.contains("network_id"), "server_rack loot table must never leak network_id");

        String gateLoot = Files.readString(lootDir.resolve("machine_gate.json"), StandardCharsets.UTF_8);
        assertTrue(gateLoot.contains("beyondstorage:gate_config"), "machine_gate loot table must copy beyondstorage:gate_config");
        assertFalse(gateLoot.contains("network_id"), "machine_gate loot table must never leak network_id");
        assertFalse(gateLoot.contains("networkId"), "machine_gate loot table must never leak networkId");

        String extractorLoot = Files.readString(lootDir.resolve("condensate_extractor.json"), StandardCharsets.UTF_8);
        assertTrue(extractorLoot.contains("beyondstorage:extractor_cores"), "condensate_extractor loot table must copy beyondstorage:extractor_cores");
        assertFalse(extractorLoot.contains("network_id"), "condensate_extractor loot table must never leak network_id");
        assertFalse(extractorLoot.contains("networkId"), "condensate_extractor loot table must never leak networkId");

        String apLoot = Files.readString(lootDir.resolve("access_point.json"), StandardCharsets.UTF_8);
        assertTrue(apLoot.contains("beyondstorage:ap_transceiver"), "access_point loot table must copy beyondstorage:ap_transceiver");
        assertFalse(apLoot.contains("network_id"), "access_point loot table must never leak network_id");
        assertFalse(apLoot.contains("networkId"), "access_point loot table must never leak networkId");

        for (String benchBlock : List.of("creative_item_pool", "creative_item_drain")) {
            String benchLoot = Files.readString(lootDir.resolve(benchBlock + ".json"), StandardCharsets.UTF_8);
            assertTrue(benchLoot.contains("beyondstorage:creative_benchmark_config"),
                    benchBlock + " loot table must copy beyondstorage:creative_benchmark_config");
            assertFalse(benchLoot.contains("network_id"), benchBlock + " loot table must never leak network_id");
            assertFalse(benchLoot.contains("networkId"), benchBlock + " loot table must never leak networkId");
            assertFalse(benchLoot.contains("throughput"), benchBlock + " loot table must never leak throughput");
        }

        String stalactiteLoot = Files.readString(lootDir.resolve("silicon_stalactite.json"), StandardCharsets.UTF_8);
        assertTrue(stalactiteLoot.contains("\"age\": \"2\""), "silicon_stalactite must require age == 2");
        assertTrue(stalactiteLoot.contains("beyondstorage:raw_silicate"), "silicon_stalactite must drop raw_silicate");
        assertFalse(stalactiteLoot.contains("minecraft:fortune"), "silicon_stalactite must not scale with Fortune");

        // 2. Worldgen JSONs
        assertTrue(Files.isRegularFile(GENERATED_ROOT.resolve("data/beyondstorage/worldgen/configured_feature/ore_silicate_upper.json")));
        assertTrue(Files.isRegularFile(GENERATED_ROOT.resolve("data/beyondstorage/worldgen/configured_feature/ore_silicate_lower.json")));
        Path pfUpper = GENERATED_ROOT.resolve("data/beyondstorage/worldgen/placed_feature/ore_silicate_upper.json");
        Path pfLower = GENERATED_ROOT.resolve("data/beyondstorage/worldgen/placed_feature/ore_silicate_lower.json");
        for (Path pf : List.of(pfUpper, pfLower)) {
            String text = Files.readString(pf, StandardCharsets.UTF_8);
            assertTrue(text.contains("beyondstorage:config_gate"), "Missing config_gate in " + pf);
            assertTrue(text.contains("enable_silicate_ore"), "Missing enable_silicate_ore flag in " + pf);
        }
        assertTrue(Files.isRegularFile(GENERATED_ROOT.resolve("data/beyondstorage/neoforge/biome_modifier/add_silicate_ores.json")));

        // 3. Blockstates (24 gameplay + 3 fluid blocks = 27) and client item defs (843)
        Path blockstatesDir = GENERATED_ROOT.resolve("assets/beyondstorage/blockstates");
        List<Path> blockstates = listJsonFiles(blockstatesDir);
        assertEquals(27, blockstates.size(), "Expected 27 blockstates (24 gameplay + 3 fluid blocks)");
        for (String block : GAMEPLAY_BLOCKS) {
            assertTrue(Files.isRegularFile(blockstatesDir.resolve(block + ".json")), "Missing blockstate: " + block);
        }
        for (String fluid : FLUID_IDS) {
            assertTrue(Files.isRegularFile(blockstatesDir.resolve(fluid + ".json")), "Missing fluid blockstate: " + fluid);
        }
        JsonObject drawerBs = readJson(blockstatesDir.resolve("toploader_drawer.json"));
        assertEquals(4 * 13, drawerBs.getAsJsonObject("variants").size(),
                "toploader_drawer blockstate must cover 4 facings x 13 base_u values");
        assertTrue(drawerBs.toString().contains("beyondstorage:toploader_drawer"),
                "toploader_drawer blockstate must reference its dynamic model");

        Path itemsDir = GENERATED_ROOT.resolve("assets/beyondstorage/items");
        List<Path> itemDefs = listJsonFiles(itemsDir);
        assertEquals(843, itemDefs.size(), "Expected 843 client item definitions (220 legacy + 618 catalog SKUs + 5 Phase 6 items)");
        assertFalse(Files.exists(itemsDir.resolve("toploader_drawer.json")),
                "Technical proxy block toploader_drawer must NOT have a client item definition");
        assertFalse(Files.exists(itemsDir.resolve("standalone_cable.json")),
                "standalone_cable must NOT have a separate client item definition");
        assertFalse(Files.exists(GENERATED_ROOT.resolve("data/beyondstorage/recipe/toploader_drawer.json")),
                "Technical proxy block toploader_drawer must NOT have a recipe");
        assertFalse(Files.exists(GENERATED_ROOT.resolve("data/beyondstorage/recipe/standalone_cable.json")),
                "standalone_cable must NOT have a recipe");
        assertTrue(Files.isRegularFile(GENERATED_ROOT.resolve("data/beyondstorage/recipe/power_module_16u.json")),
                "power_module_16u must have a survival recipe");
        assertTrue(Files.isRegularFile(GENERATED_ROOT.resolve("data/beyondstorage/recipe/cable_tray.json")),
                "cable_tray must have a survival recipe");
        for (String cableId : List.of("cat_6a_10g", "cat_7_25g", "dac_100g", "fiber_om4_100g",
                "fiber_os2_100g", "mpo_400g", "osfp_800g", "power_cable_230v", "power_cable_48v_dc")) {
            assertTrue(Files.isRegularFile(GENERATED_ROOT.resolve("data/beyondstorage/recipe/" + cableId + ".json")),
                    cableId + " must have a survival recipe");
        }
        assertFalse(Files.exists(GENERATED_ROOT.resolve("data/beyondstorage/recipe/power_module_creative_8u.json")),
                "power_module_creative_8u must NOT have a recipe");
        assertFalse(Files.exists(GENERATED_ROOT.resolve("data/beyondstorage/recipe/creative_item_pool.json")),
                "creative_item_pool must NOT have a recipe");
        assertFalse(Files.exists(GENERATED_ROOT.resolve("data/beyondstorage/recipe/creative_item_drain.json")),
                "creative_item_drain must NOT have a recipe");

        // 4. Every beyondstorage: texture referenced by any model JSON exists as a valid 16x16 PNG
        Path modelsDir = GENERATED_ROOT.resolve("assets/beyondstorage/models");
        Path texturesRoot = GENERATED_ROOT.resolve("assets/beyondstorage/textures");
        Set<String> checkedTextures = new HashSet<>();
        for (Path modelFile : listJsonFiles(modelsDir)) {
            JsonObject json = readJson(modelFile);
            if (!json.has("textures")) {
                continue;
            }
            for (Map.Entry<String, JsonElement> e : json.getAsJsonObject("textures").entrySet()) {
                String texRef = e.getValue().getAsString();
                if (!texRef.startsWith("beyondstorage:")) {
                    continue;
                }
                String texPath = texRef.substring("beyondstorage:".length());
                if (!checkedTextures.add(texPath)) {
                    continue;
                }
                Path png = texturesRoot.resolve(texPath + ".png");
                assertTrue(Files.isRegularFile(png), "Missing texture PNG referenced by " + modelFile + ": " + texRef);
                BufferedImage img = ImageIO.read(png.toFile());
                assertNotNull(img, "Unreadable PNG: " + png);
                if ("block/rack_modules".equals(texPath) || "block/rack_modules_emissive".equals(texPath)) {
                    assertEquals(256, img.getWidth(), "Expected 256px width for " + texPath + " atlas");
                    assertEquals(128, img.getHeight(), "Expected 128px height for " + texPath + " atlas");
                } else {
                    assertEquals(16, img.getWidth(), "Expected 16px width for " + png);
                    assertEquals(16, img.getHeight(), "Expected 16px height for " + png);
                }
            }
        }
        assertFalse(checkedTextures.isEmpty(), "Expected models to reference beyondstorage textures");
        // Verify rack_modules.png and rack_modules_emissive.png atlases exist and are 256x128.
        for (String atlasRel : List.of("block/rack_modules.png", "block/rack_modules_emissive.png")) {
            Path atlasPng = texturesRoot.resolve(atlasRel);
            assertTrue(Files.isRegularFile(atlasPng), "Missing dynamic atlas PNG: " + atlasRel);
            BufferedImage atlasImg = ImageIO.read(atlasPng.toFile());
            assertNotNull(atlasImg);
            assertEquals(256, atlasImg.getWidth(), "Expected 256px width for " + atlasRel);
            assertEquals(128, atlasImg.getHeight(), "Expected 128px height for " + atlasRel);
        }
        // Verify Phase 3.0B1-B front modules animated atlas (64x256 + .mcmeta) and top-loader drawer atlas (64x64).
        Path frontAtlas = texturesRoot.resolve("block/rack_front_modules.png");
        assertTrue(Files.isRegularFile(frontAtlas), "Missing block/rack_front_modules.png");
        BufferedImage frontImg = ImageIO.read(frontAtlas.toFile());
        assertNotNull(frontImg);
        assertEquals(64, frontImg.getWidth(), "Expected 64px width for rack_front_modules.png");
        assertEquals(256, frontImg.getHeight(), "Expected 256px height for rack_front_modules.png (4x 64x64 frames)");
        Path frontMcmeta = texturesRoot.resolve("block/rack_front_modules.png.mcmeta");
        assertTrue(Files.isRegularFile(frontMcmeta), "Missing block/rack_front_modules.png.mcmeta");
        String mcmetaText = Files.readString(frontMcmeta, StandardCharsets.UTF_8);
        assertTrue(mcmetaText.contains("\"frametime\":2"), "Expected frametime 2 in rack_front_modules.png.mcmeta");
        assertTrue(mcmetaText.contains("\"width\":64") && mcmetaText.contains("\"height\":64"),
                "Expected 64x64 frame dimensions in rack_front_modules.png.mcmeta");

        Path drawerAtlas = texturesRoot.resolve("block/toploader_drawer.png");
        assertTrue(Files.isRegularFile(drawerAtlas), "Missing block/toploader_drawer.png");
        BufferedImage drawerImg = ImageIO.read(drawerAtlas.toFile());
        assertNotNull(drawerImg);
        assertEquals(64, drawerImg.getWidth(), "Expected 64px width for toploader_drawer.png");
        assertEquals(64, drawerImg.getHeight(), "Expected 64px height for toploader_drawer.png");

        // Verify dynamic-model and standalone BlockItem 16x16 textures exist.
        for (String requiredTex : List.of(
                "item/machine_gate.png",
                "block/network_cable_collar.png",
                "block/cable_white.png",
                "block/cable_tray.png",
                "block/cable_cat_6a_10g.png",
                "block/cable_cat_7_25g.png",
                "block/cable_dac_100g.png",
                "block/cable_fiber_om4_100g.png",
                "block/cable_fiber_os2_100g.png",
                "block/cable_mpo_400g.png",
                "block/cable_osfp_800g.png",
                "block/cable_power_cable_230v.png",
                "block/cable_power_cable_48v_dc.png",
                "block/machine_gate_plate.png",
                "block/access_point_side.png",
                "block/ap_wifi6_1g_top.png",
                "block/ap_wifi7_10g_top.png",
                "block/ap_enterprise_25g_top.png",
                "block/ap_enterprise_bottom.png",
                "item/network_patch_tool.png",
                "item/wireless_network_terminal.png"
        )) {
            Path png = texturesRoot.resolve(requiredTex);
            assertTrue(Files.isRegularFile(png), "Missing required 16x16 texture: " + requiredTex);
            BufferedImage img = ImageIO.read(png.toFile());
            assertNotNull(img, "Unreadable PNG: " + png);
            assertEquals(16, img.getWidth(), "Expected 16px width for " + requiredTex);
            assertEquals(16, img.getHeight(), "Expected 16px height for " + requiredTex);
        }

        // 5. Localization completeness in both en_us.json and de_de.json
        JsonObject enUs = readJson(GENERATED_ROOT.resolve("assets/beyondstorage/lang/en_us.json"));
        JsonObject deDe = readJson(GENERATED_ROOT.resolve("assets/beyondstorage/lang/de_de.json"));

        List<String> requiredKeys = new ArrayList<>();
        requiredKeys.add("itemGroup.beyondstorage.hardware");
        requiredKeys.add("itemGroup.beyondstorage.materials");
        requiredKeys.add("itemGroup.beyondstorage.infrastructure");
        requiredKeys.add("itemGroup.beyondstorage.cpus");
        requiredKeys.add("itemGroup.beyondstorage.mainboards");
        requiredKeys.add("itemGroup.beyondstorage.memory_storage");
        requiredKeys.add("itemGroup.beyondstorage.pcie_expansion");
        requiredKeys.add("itemGroup.beyondstorage.networking");
        for (String block : GAMEPLAY_BLOCKS) {
            requiredKeys.add("block.beyondstorage." + block);
        }
        for (String fluid : FLUID_IDS) {
            requiredKeys.add("fluid.beyondstorage." + fluid);
            requiredKeys.add("block.beyondstorage." + fluid);
        }
        // Every non-BlockItem item from assets/beyondstorage/items must have item.beyondstorage.<id>
        Set<String> blockSet = new HashSet<>(GAMEPLAY_BLOCKS);
        for (Path itemDef : itemDefs) {
            String name = itemDef.getFileName().toString().replace(".json", "");
            if (!blockSet.contains(name)) {
                requiredKeys.add("item.beyondstorage." + name);
            }
        }
        requiredKeys.addAll(VALIDATION_KEYS);
        requiredKeys.addAll(EXOTIC_KEYS);
        requiredKeys.addAll(UI_KEYS);

        List<String> missingEn = requiredKeys.stream().filter(k -> !enUs.has(k) || enUs.get(k).getAsString().isBlank()).toList();
        List<String> missingDe = requiredKeys.stream().filter(k -> !deDe.has(k) || deDe.get(k).getAsString().isBlank()).toList();
        if (!missingEn.isEmpty()) {
            fail("Missing en_us.json keys: " + missingEn);
        }
        if (!missingDe.isEmpty()) {
            fail("Missing de_de.json keys: " + missingDe);
        }
    }

    @Test
    void phase24aBlockstatesAndLootTablesMatchSpec() throws IOException {
        Path bsDir = GENERATED_ROOT.resolve("assets/beyondstorage/blockstates");
        JsonObject matrixBs = readJson(bsDir.resolve("silica_matrix.json"));
        assertTrue(matrixBs.getAsJsonObject("variants").has("catalyst=none"));
        assertTrue(matrixBs.getAsJsonObject("variants").has("catalyst=silicon"));
        assertTrue(matrixBs.getAsJsonObject("variants").has("catalyst=photonic"));

        JsonObject stalactiteBs = readJson(bsDir.resolve("silicon_stalactite.json"));
        assertEquals(6, stalactiteBs.getAsJsonObject("variants").size(),
                "silicon_stalactite should have 3 ages x 2 variants");

        assertTrue(Files.exists(bsDir.resolve("condensate_basin.json")));

        JsonObject pressBs = readJson(bsDir.resolve("wafer_press.json"));
        assertEquals(8, pressBs.getAsJsonObject("variants").size(),
                "wafer_press should have 4 horizontal facings x 2 working states");

        JsonObject extBs = readJson(bsDir.resolve("condensate_extractor.json"));
        assertTrue(extBs.toString().contains("beyondstorage:condensate_extractor"),
                "condensate_extractor should reference its dynamic model");

        Path lootDir = GENERATED_ROOT.resolve("data/beyondstorage/loot_table/blocks");
        String pressLoot = Files.readString(lootDir.resolve("wafer_press.json"), StandardCharsets.UTF_8);
        assertTrue(pressLoot.contains("beyondstorage:press_mask"));
        assertTrue(pressLoot.contains("beyondstorage:fluid_tank"));

        String basinLoot = Files.readString(lootDir.resolve("condensate_basin.json"), StandardCharsets.UTF_8);
        assertTrue(basinLoot.contains("beyondstorage:fluid_tank"));
    }

    @Test
    void phase24bWorkstationsAndNetworkNodeTagMatchSpec() throws IOException {
        Path bsDir = GENERATED_ROOT.resolve("assets/beyondstorage/blockstates");
        JsonObject benchBs = readJson(bsDir.resolve("server_bench.json"));
        assertEquals(4, benchBs.getAsJsonObject("variants").size(),
                "server_bench should have 4 horizontal facing variants");

        JsonObject bayBs = readJson(bsDir.resolve("research_bay.json"));
        assertEquals(8, bayBs.getAsJsonObject("variants").size(),
                "research_bay should have 4 horizontal facings x 2 scanning states");

        Path modelsDir = GENERATED_ROOT.resolve("assets/beyondstorage/models/block");
        assertTrue(Files.exists(modelsDir.resolve("server_bench.json")));
        assertTrue(Files.exists(modelsDir.resolve("research_bay_idle.json")));
        assertTrue(Files.exists(modelsDir.resolve("research_bay_scanning.json")));

        String networkNodesTag = Files.readString(
                GENERATED_ROOT.resolve("data/beyondstorage/tags/block/network_nodes.json"),
                StandardCharsets.UTF_8
        );
        assertTrue(networkNodesTag.contains("beyondstorage:research_bay"),
                "research_bay must be listed in beyondstorage:network_nodes block tag");
        assertTrue(networkNodesTag.contains("beyondstorage:creative_item_pool"),
                "creative_item_pool must be listed in beyondstorage:network_nodes block tag");
        assertTrue(networkNodesTag.contains("beyondstorage:creative_item_drain"),
                "creative_item_drain must be listed in beyondstorage:network_nodes block tag");
        for (String apBlock : List.of("ap_wifi6_1g", "ap_wifi7_10g", "ap_enterprise_25g")) {
            assertTrue(networkNodesTag.contains("beyondstorage:" + apBlock),
                    apBlock + " must be listed in beyondstorage:network_nodes block tag");
        }
        assertFalse(networkNodesTag.contains("beyondstorage:cable_tray"),
                "cable_tray must NOT be listed in beyondstorage:network_nodes block tag");
        assertFalse(networkNodesTag.contains("beyondstorage:standalone_cable"),
                "standalone_cable must NOT be listed in beyondstorage:network_nodes block tag");
    }

    @Test
    void phase24c1And24dBezelsActiveTowerAnd3dItemModelsMatchSpec() throws IOException {
        Path blockModelsDir = GENERATED_ROOT.resolve("assets/beyondstorage/models/block");
        Path itemModelsDir = GENERATED_ROOT.resolve("assets/beyondstorage/models/item");
        Path itemsDir = GENERATED_ROOT.resolve("assets/beyondstorage/items");
        Path recipesDir = GENERATED_ROOT.resolve("data/beyondstorage/recipe");
        List<String> bezels = List.of(
                "bezel_proline", "bezel_poweredge", "bezel_thinksys", "bezel_unifi_alu", "bezel_obsidian_mesh",
                "bezel_supermicro", "bezel_cisco_ucs", "bezel_fujitsu_primergy", "bezel_ibm_power", "bezel_apple_xserve"
        );
        List<String> bezelShorts = List.of(
                "proline", "poweredge", "thinksys", "unifi_alu", "obsidian_mesh",
                "supermicro", "cisco_ucs", "fujitsu_primergy", "ibm_power", "apple_xserve"
        );

        String bezelTag = Files.readString(
                GENERATED_ROOT.resolve("data/beyondstorage/tags/item/server_bezels.json"),
                StandardCharsets.UTF_8
        );
        assertTrue(Files.isRegularFile(itemModelsDir.resolve("template_bezel_3d.json")), "Missing template_bezel_3d.json");
        for (String b : bezels) {
            assertTrue(bezelTag.contains("beyondstorage:" + b), "Missing bezel in server_bezels tag: " + b);
            assertTrue(Files.isRegularFile(itemsDir.resolve(b + ".json")), "Missing bezel client item: " + b);
            assertTrue(Files.isRegularFile(itemModelsDir.resolve(b + ".json")), "Missing bezel 3D model: " + b);
            assertTrue(Files.isRegularFile(recipesDir.resolve(b + ".json")), "Missing bezel recipe: " + b);
        }

        // Active Cooling Tower blockstate, models & recipe
        assertTrue(Files.isRegularFile(GENERATED_ROOT.resolve("assets/beyondstorage/blockstates/active_cooling_tower.json")));
        assertTrue(Files.isRegularFile(blockModelsDir.resolve("active_cooling_tower_off.json")));
        assertTrue(Files.isRegularFile(blockModelsDir.resolve("active_cooling_tower_air.json")));
        assertTrue(Files.isRegularFile(blockModelsDir.resolve("active_cooling_tower_fluid.json")));
        assertTrue(Files.isRegularFile(blockModelsDir.resolve("active_cooling_tower_inventory.json")));
        assertTrue(Files.isRegularFile(recipesDir.resolve("active_cooling_tower.json")));

        // Templates
        for (String tpl : List.of("template_switch_1u", "template_module_2u", "template_module_4u", "template_module_8u", "template_module_16u")) {
            assertTrue(Files.isRegularFile(itemModelsDir.resolve(tpl + ".json")), "Missing 3D template: " + tpl);
        }
        // 13 switch/router children
        List<String> switches = new ArrayList<>();
        for (int t = 1; t <= 6; t++) {
            switches.add("switch_a_t" + t);
            switches.add("switch_b_t" + t);
        }
        switches.add("router_module");
        for (String sw : switches) {
            assertTrue(Files.isRegularFile(itemModelsDir.resolve(sw + ".json")), "Missing switch 3D model: " + sw);
            assertTrue(Files.isRegularFile(itemsDir.resolve(sw + ".json")), "Missing switch client item: " + sw);
        }
        // 6 cooling/power modules
        for (String m : List.of("cooling_module_2u", "power_module_2u", "power_module_4u", "power_module_8u",
                "power_module_16u", "power_module_creative_8u")) {
            assertTrue(Files.isRegularFile(itemModelsDir.resolve(m + ".json")), "Missing module 3D model: " + m);
            assertTrue(Files.isRegularFile(itemsDir.resolve(m + ".json")), "Missing module client item: " + m);
        }
        // 9 hollow chassis
        for (String c : List.of(
                "chassis_1u", "chassis_2u", "chassis_3u", "chassis_4u",
                "chassis_2u_sxm", "chassis_3u_sxm", "chassis_4u_sxm", "chassis_4u_blade",
                "chassis_4u_storage_cluster"
        )) {
            assertTrue(Files.isRegularFile(itemModelsDir.resolve(c + ".json")), "Missing chassis 3D model: " + c);
            assertTrue(Files.isRegularFile(itemsDir.resolve(c + ".json")), "Missing chassis client item: " + c);
        }
        // 4 assembled servers + 40 bezel variants + select client item JSON
        int variantCount = 0;
        for (int u = 1; u <= 4; u++) {
            String srv = "server_" + u + "u";
            assertTrue(Files.isRegularFile(itemModelsDir.resolve(srv + ".json")), "Missing server bare model: " + srv);
            for (String shortName : bezelShorts) {
                assertTrue(Files.isRegularFile(itemModelsDir.resolve(srv + "_bezel_" + shortName + ".json")),
                        "Missing server bezel model: " + srv + "_bezel_" + shortName);
                variantCount++;
            }
            String clientDef = Files.readString(itemsDir.resolve(srv + ".json"), StandardCharsets.UTF_8);
            assertTrue(clientDef.contains("beyondstorage:server_bezel"),
                    "Expected server_bezel select property in items/" + srv + ".json");
        }
        assertEquals(40, variantCount, "Expected 4x10 = 40 server bezel model variants");
    }
}
