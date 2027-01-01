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

/**
 * Generates German ({@code de_de.json}) translations for tabs, blocks, fluids, items, validation
 * messages, and Class-C exotic adapter descriptions.
 */
public final class ModDeDeLanguageProvider extends LanguageProvider {
    public ModDeDeLanguageProvider(PackOutput output) {
        super(output, BeyondStorageMod.MOD_ID, "de_de");
    }

    @Override
    protected void addTranslations() {
        add("itemGroup.beyondstorage.hardware", "Beyond Storage: Hardware");
        add("itemGroup.beyondstorage.materials", "Beyond Storage: Materialien");
        for (de.mts.beyondstorage.neoforge.catalog.CreativeTabId tab
                : de.mts.beyondstorage.neoforge.catalog.CreativeTabId.values()) {
            add(tab.translationKey(), tab.deTitle());
        }

        // Fluids
        add("fluid.beyondstorage.liquid_monosilicon", "Flüssiges Monosilizium");
        add("fluid.beyondstorage.doped_photonic_fluid", "Dotiertes Photonenfluid");
        add("fluid.beyondstorage.dielectric_coolant", "Dielektrisches Kühlmittel");

        // Gameplay blocks
        add(ModBlocks.SERVER_RACK.get(), "Server-Rack");
        add(ModBlocks.TOPLOADER_DRAWER.get(), "Top-Loader-Schublade");
        add(ModBlocks.COOLING_TOWER.get(), "Kühlturm");
        add(ModBlocks.ACTIVE_COOLING_TOWER.get(), "Aktiver Kühlturm");
        add(ModBlocks.NETWORK_CABLE.get(), "Netzwerkkabel");
        add(ModBlocks.CABLE_TRAY.get(), "Kabeltrasse");
        add(ModBlocks.STANDALONE_CABLE.get(), "Strukturkabel");
        add(ModBlocks.MACHINE_GATE.get(), "Maschinen-Gate");
        add(ModBlocks.TERMINAL.get(), "Terminal");
        add(ModBlocks.ACCESS_POINT.get(), "Access Point");
        add(ModBlocks.SERVER_BENCH.get(), "Server-Werkbank");
        add(ModBlocks.RESEARCH_BAY.get(), "Forschungsstation");
        add(ModBlocks.WAFER_PRESS.get(), "Wafer-Presse");
        add(ModBlocks.CONDENSATE_EXTRACTOR.get(), "Kondensat-Extraktor");
        add(ModBlocks.SILICA_MATRIX.get(), "Silizium-Matrix");
        add(ModBlocks.SILICON_STALACTITE.get(), "Silizium-Stalaktit");
        add(ModBlocks.CONDENSATE_BASIN.get(), "Kondensat-Becken");
        add(ModBlocks.SILICATE_ORE.get(), "Silikaterz");
        add(ModBlocks.DEEPSLATE_SILICATE_ORE.get(), "Tiefenschiefer-Silikaterz");
        add(ModBlocks.CREATIVE_ITEM_POOL.get(), "Kreativ-Item-Pool");
        add(ModBlocks.CREATIVE_ITEM_DRAIN.get(), "Kreativ-Item-Drain");
        add(ModBlocks.AP_WIFI6_1G.get(), "WiFi-6-Access-Point (1G)");
        add(ModBlocks.AP_WIFI7_10G.get(), "WiFi-7-Access-Point (10G)");
        add(ModBlocks.AP_ENTERPRISE_25G.get(), "Enterprise-Access-Point (25G)");

        // Fluid blocks
        add(ModFluids.LIQUID_MONOSILICON_BLOCK.get(), "Flüssiges Monosilizium");
        add(ModFluids.DOPED_PHOTONIC_FLUID_BLOCK.get(), "Dotiertes Photonenfluid");
        add(ModFluids.DIELECTRIC_COOLANT_BLOCK.get(), "Dielektrisches Kühlmittel");

        // Non-BlockItem items (Germanized labels for key materials/buckets/modules, technical names preserved)
        for (DeferredHolder<Item, ? extends Item> entry : ModItems.ITEMS.getEntries()) {
            Item item = entry.get();
            if (item instanceof BlockItem) {
                continue;
            }
            String path = entry.getId().getPath();
            de.mts.beyondstorage.neoforge.catalog.CatalogSkuSpec sku =
                    de.mts.beyondstorage.neoforge.catalog.MasterHardwareCatalog.findById(path);
            if (sku != null) {
                add(item, sku.deName());
                continue;
            }
            add(item, translateItem(path));
        }

        // Hardware validation keys
        add("beyondstorage.validation.missing_chassis", "Fehlende Chassis-Definition: %s");
        add("beyondstorage.validation.invalid_chassis_category", "Item %s ist kein Chassis (erhalten: %s)");
        add("beyondstorage.validation.missing_board", "Fehlende Platinen-Definition: %s");
        add("beyondstorage.validation.invalid_board_category", "Item %s ist keine Platine (erhalten: %s)");
        add("beyondstorage.validation.unknown_component", "Unbekannte Hardware-Komponente: %s");
        add("beyondstorage.validation.blade_board_rejects_direct_ram", "Blade-Backplane %s akzeptiert keinen direkten RAM");
        add("beyondstorage.validation.blade_enclosure_empty", "Blade-Gehäuse muss mindestens einen Blade-Node enthalten");
        add("beyondstorage.validation.too_many_blades", "Zu viele Blade-Nodes verbaut (%s / %s)");
        add("beyondstorage.validation.invalid_blade_category", "Item %s ist kein Blade-Node");
        add("beyondstorage.validation.missing_cpu", "CPU fehlt in %s");
        add("beyondstorage.validation.too_many_cpus", "Zu viele CPUs verbaut (%s / %s)");
        add("beyondstorage.validation.too_many_ram_sticks", "Zu viele RAM-Module verbaut (%s / %s)");
        add("beyondstorage.validation.blade_not_allowed_on_board", "Blade-Node %s passt nicht auf eine Standard-Platine");
        add("beyondstorage.validation.too_many_gpus", "Zu viele GPUs verbaut (%s / %s)");
        add("beyondstorage.validation.invalid_gpu_category", "Item %s ist keine GPU");
        add("beyondstorage.validation.incompatible_gpu_slot", "GPU %s (%s) ist inkompatibel mit Slot %s");
        add("beyondstorage.validation.invalid_card_category", "Item %s ist keine Erweiterungskarte");
        add("beyondstorage.validation.incompatible_card_slot", "Erweiterungskarte %s (%s) ist inkompatibel mit Slot %s");
        add("beyondstorage.validation.expansion_slots_exceeded", "Erweiterungs-Slots überschritten (%s / %s)");
        add("beyondstorage.validation.invalid_drive_category", "Item %s ist kein Speicher-Drive");
        add("beyondstorage.validation.drive_bays_exceeded", "Drive-Bays überschritten (%s / %s)");
        add("beyondstorage.validation.max_per_server_exceeded", "Limit für %s überschritten (%s / %s pro Server)");
        add("beyondstorage.validation.min_chassis_u_violated", "%s %s benötigt mindestens %sU-Chassis (verbaut: %sU)");
        add("beyondstorage.validation.required_chassis_tag_mismatch", "%s benötigt Chassis-Tag '%s' (verbaut: '%s')");
        add("beyondstorage.validation.invalid_cpu_category", "Item %s ist keine CPU");
        add("beyondstorage.validation.incompatible_cpu_socket", "CPU %s Sockel %s ist inkompatibel mit %s");
        add("beyondstorage.validation.invalid_ram_category", "Item %s ist kein RAM-Modul");
        add("beyondstorage.validation.incompatible_memory_type", "RAM %s (%s) ist inkompatibel mit %s");
        add("beyondstorage.validation.lanes_exceeded", "PCIe-Lanes überschritten (%s / %s)");
        add("beyondstorage.validation.expander_requires_controller", "%s benötigt Onboard-Ports oder einen HBA-Controller");

        // Class-C Exotic adapter descriptions
        add("beyondstorage.exotic.fe_conversion", "%s FE (Fremdenergie-Umwandlung)");
        add("beyondstorage.exotic.substitute_item", "%sx %s + %s FE");
        add("beyondstorage.exotic.substitute_fluid", "%s mB %s + %s FE");

        // Server Rack UI & diegetic messages
        add("beyondstorage.ui.rack.title", "SERVER RACK");
        add("beyondstorage.ui.rack.status_offline", "OFFLINE");
        add("beyondstorage.ui.rack.badge_host", "HOST");
        add("beyondstorage.ui.rack.badge_follower", "FOLLOWER");
        add("beyondstorage.ui.rack.badge_unpowered", "STROMLOS");
        add("beyondstorage.ui.rack.badge_throttled", "DROSSELUNG");
        add("beyondstorage.ui.rack.badge_port_deficit", "PORT-DEFIZIT");
        add("beyondstorage.ui.rack.badge_ups_discharge", "USV-ENTLADUNG");
        add("beyondstorage.ui.rack.section_16u", "16U");
        add("beyondstorage.ui.rack.section_thermals", "THERMIK");
        add("beyondstorage.ui.rack.section_inspector", "INSPEKTOR");
        add("beyondstorage.ui.rack.throttling_pct", "DROSSELUNG: %s%%");
        add("beyondstorage.ui.rack.cooling_none", "COOLING TOWER: NICHT VERBUNDEN");
        add("beyondstorage.ui.rack.cooling_air", "COOLING TOWER: LUFT -%s HU");
        add("beyondstorage.ui.rack.cooling_fluid", "COOLING TOWER: FLUID -%s HU");
        add("beyondstorage.ui.rack.cooling_unpowered", "COOLING TOWER: STROMLOS 0 HU");
        add("beyondstorage.ui.rack.active_cooling_air", "AKTIV-TURM: LUFT (+%s HU)");
        add("beyondstorage.ui.rack.active_cooling_fluid", "AKTIV-TURM: FLUID (+%s HU)");
        add("beyondstorage.ui.rack.active_cooling_unpowered", "AKTIV-TURM: STROMLOS (0 HU)");
        add("beyondstorage.ui.rack.summary_units", "Belegt: %s / 16U");
        add("beyondstorage.ui.rack.summary_modules", "Verbaute Module: %s");
        add("beyondstorage.ui.rack.inspector_hint", "Modul anklicken für Details");
        add("beyondstorage.ui.rack.insp_role", "Rolle");
        add("beyondstorage.ui.rack.insp_cpu", "CPU");
        add("beyondstorage.ui.rack.insp_ram", "RAM");
        add("beyondstorage.ui.rack.insp_gpu", "GPU");
        add("beyondstorage.ui.rack.insp_drives", "Drive-Bays");
        add("beyondstorage.ui.rack.insp_power_heat", "FE/t · Hitze");
        add("beyondstorage.ui.rack.insp_ports", "Ports");
        add("beyondstorage.ui.rack.insp_bw_pool", "Switch-Pool");
        add("beyondstorage.ui.rack.insp_power", "Strom");
        add("beyondstorage.ui.rack.insp_heat", "Hitze");
        add("beyondstorage.ui.rack.insp_ups_charge", "USV-Ladung");
        add("beyondstorage.ui.rack.insp_ups_io", "I/O-Limit");
        add("beyondstorage.ui.rack.insp_autonomy", "Autarkie");
        add("beyondstorage.ui.rack.insp_cooling", "Kühlung");
        add("beyondstorage.ui.rack.insp_subnet", "Subnetz");
        add("beyondstorage.ui.rack.insp_router_active", "ISOLIERT");
        add("beyondstorage.ui.rack.router_phase3_hint", "Router-Regelmatrix folgt in Phase 3");
        add("beyondstorage.ui.rack.btn_network_overview", "[NETZ-ÜBERSICHT]");
        add("beyondstorage.ui.rack.btn_open_terminal", "[TERMINAL ÖFFNEN]");
        add("beyondstorage.ui.rack.btn_close", "[SCHLIESSEN]");
        add("beyondstorage.ui.rack.overview_title", "NETZ-ÜBERSICHT");
        add("beyondstorage.ui.rack.ov_network", "Netzwerk");
        add("beyondstorage.ui.rack.ov_racks", "Racks");
        add("beyondstorage.ui.rack.ov_anchor", "Anchor-Status");
        add("beyondstorage.ui.rack.ov_ports", "Ports (Belegt / Gesamt)");
        add("beyondstorage.ui.rack.ov_port_breakdown", "Links / Server / Knoten");
        add("beyondstorage.ui.rack.ov_bandwidth", "Switch-Pool (BW/t)");
        add("beyondstorage.ui.rack.ov_energy", "Energiebedarf");
        add("beyondstorage.ui.rack.ov_ups", "USV-Puffer");
        add("beyondstorage.ui.rack.ov_autonomy", "Autarkiezeit");
        add("beyondstorage.ui.rack.ov_items", "Item-Speicher");
        add("beyondstorage.ui.rack.ov_fluids", "Fluid-Speicher");
        add("beyondstorage.ui.rack.msg_offline", "Rack ist nicht mit einem Netzwerk verbunden");
        add("beyondstorage.ui.rack.msg_no_space", "Kein freier Platz im 16U-Rack (%sU benötigt)");
        add("beyondstorage.ui.rack.msg_installed", "Eingebaut: %s @ %s");
        add("beyondstorage.ui.rack.msg_extracted", "Entnommen: %s");

        // Machine Gate UI
        add("beyondstorage.ui.gate.title", "MACHINE GATE");
        add("beyondstorage.ui.gate.mode_importer", "IMPORT");
        add("beyondstorage.ui.gate.mode_exporter", "EXPORT");
        add("beyondstorage.ui.gate.mode_crafting", "CRAFT");
        add("beyondstorage.ui.gate.mode_subnet", "SUBNETZ");
        add("beyondstorage.ui.gate.badge_offline", "OFFLINE");
        add("beyondstorage.ui.gate.badge_no_port", "KEIN PORT");
        add("beyondstorage.ui.gate.badge_paused", "PAUSIERT");
        add("beyondstorage.ui.gate.badge_loaded", "CHUNK GELADEN");
        add("beyondstorage.ui.gate.section_filter", "FILTER");
        add("beyondstorage.ui.gate.section_priority", "PRIORITÄT");
        add("beyondstorage.ui.gate.target_face", "ZIEL (%s)");
        add("beyondstorage.ui.gate.fe_bridge_on", "FE-BRÜCKE: AN");
        add("beyondstorage.ui.gate.fe_bridge_off", "FE-BRÜCKE: AUS");
        add("beyondstorage.ui.gate.filter_whitelist", "WHITELIST");
        add("beyondstorage.ui.gate.filter_blacklist", "BLACKLIST (ALLE)");
        add("beyondstorage.ui.gate.filter_whitelist_tooltip", "Nur gelistete IDs (leerer Exporter pausiert)");
        add("beyondstorage.ui.gate.filter_blacklist_tooltip", "Blockiert gelistete IDs (leer exportiert alle Items & Fluids)");
        add("beyondstorage.ui.gate.filter_set_hint", "Klick mit Item/Eimer setzt Filter");
        add("beyondstorage.ui.gate.filter_clear_hint", "Rechtsklick löscht Filter");
        add("beyondstorage.ui.gate.msg_attach_to_cable", "An ein Netzwerkkabel anflanschen");
        add("beyondstorage.ui.gate.msg_side_occupied", "Kabelseite bereits belegt");

        // Condensate Extractor UI
        add("beyondstorage.ui.extractor.title", "KONDENSAT-EXTRAKTOR");
        add("beyondstorage.ui.extractor.batch_cycle", "ZYKLUS: 20 Ticks");
        add("beyondstorage.ui.extractor.status_offline", "OFFLINE");
        add("beyondstorage.ui.extractor.status_unpowered", "STROMLOS");
        add("beyondstorage.ui.extractor.status_no_port", "KEIN PORT");
        add("beyondstorage.ui.extractor.status_ok", "OK");
        add("beyondstorage.ui.extractor.status_missing_input", "INPUT FEHLT");
        add("beyondstorage.ui.extractor.status_storage_full", "SPEICHER VOLL");
        add("beyondstorage.ui.extractor.status_bw_limit", "BW-LIMIT");
        add("beyondstorage.ui.extractor.status_empty", "LEER");

        // Access Point UI
        add("beyondstorage.ui.ap.title", "ACCESS POINT");
        add("beyondstorage.ui.ap.btn_link", "TABLET KOPPELN");
        add("beyondstorage.ui.ap.btn_show_range", "REICHWEITE");
        add("beyondstorage.ui.ap.status_offline", "OFFLINE");
        add("beyondstorage.ui.ap.status_unpowered", "STROMLOS");
        add("beyondstorage.ui.ap.status_no_port", "KEIN PORT");
        add("beyondstorage.ui.ap.status_online", "ONLINE");
        add("beyondstorage.ui.ap.radius_line", "RADIUS: %s Chunks (%sx%s)");
        add("beyondstorage.ui.ap.load_line", "LAST: %s FE/t · 1 PORT");
        add("beyondstorage.ui.ap.tablet_bound", "GEKOPPELT: NET #%s");
        add("beyondstorage.ui.ap.tablet_unbound", "TABLET UNGEKOPPELT");
        add("beyondstorage.ui.ap.tablet_missing", "TABLET EINLEGEN");

        // Unified Terminal UI
        add("beyondstorage.ui.terminal.title", "TERMINAL");
        add("beyondstorage.ui.terminal.title_kvm", "RACK KVM TERMINAL");
        add("beyondstorage.ui.terminal.title_tablet", "NETZWERK-TABLET");
        add("beyondstorage.ui.terminal.tab_storage", "SPEICHER");
        add("beyondstorage.ui.terminal.tab_compute", "RECHENKRAFT & JOBS");
        add("beyondstorage.ui.terminal.tab_topology", "TOPOLOGIE");
        add("beyondstorage.ui.terminal.tab_recipes", "4 REZEPTE");
        add("beyondstorage.ui.terminal.tab_storage_tree", "5 BAUM");
        add("beyondstorage.ui.terminal.hsm.empty_tree", "Keine HSM-Volumes");
        add("beyondstorage.ui.terminal.hsm.empty_policies", "Keine Tiering-Regeln");
        add("beyondstorage.ui.terminal.hsm.tab_node", "KNOTEN / VOL");
        add("beyondstorage.ui.terminal.hsm.tab_policies", "REGELN");
        add("beyondstorage.ui.terminal.hsm.policy_pin_hot", "PIN HOT");
        add("beyondstorage.ui.terminal.hsm.policy_write_cold", "COLD");
        add("beyondstorage.ui.terminal.hsm.btn_add", "+NEU");
        add("beyondstorage.ui.terminal.hsm.lbl_role", "LAYER-ROLLE");
        add("beyondstorage.ui.terminal.hsm.lbl_watermarks", "GRENZWERTE");
        add("beyondstorage.ui.terminal.hsm.lbl_t0_high", "T0 MAX");
        add("beyondstorage.ui.terminal.hsm.lbl_t0_low", "T0 MIN");
        add("beyondstorage.ui.terminal.hsm.lbl_t1_high", "T1 MAX");
        add("beyondstorage.ui.terminal.hsm.lbl_t1_low", "T1 MIN");
        add("beyondstorage.ui.terminal.hsm.lbl_promo_heat", "PROMO");
        add("beyondstorage.ui.terminal.tab_crafting", "CRAFTING");
        add("beyondstorage.ui.terminal.tab_network", "NETZ-INFO");
        add("beyondstorage.ui.terminal.search_hint", "Suche (@#$)");
        add("beyondstorage.ui.terminal.recipes_search_hint", "Rezepte suchen");
        add("beyondstorage.ui.terminal.badge_ram_overcommit", "RAM-ÜBERBELEGUNG");
        add("beyondstorage.ui.terminal.ap_signal", "AP-SIGNAL: %s/%s Chunks");
        add("beyondstorage.ui.terminal.filter_all", "ALLE");
        add("beyondstorage.ui.terminal.filter_items", "ITEMS");
        add("beyondstorage.ui.terminal.filter_fluids", "FLUIDS");
        add("beyondstorage.ui.terminal.sort_amount", "MENGE");
        add("beyondstorage.ui.terminal.sort_name", "NAME");
        add("beyondstorage.ui.terminal.btn_clear", "[LEEREN]");
        add("beyondstorage.ui.terminal.storage_stats", "SPEICHER");
        add("beyondstorage.ui.terminal.lbl_items", "Items");
        add("beyondstorage.ui.terminal.lbl_fluids", "Fluids");
        add("beyondstorage.ui.terminal.lbl_bandwidth", "Bandbreite");
        add("beyondstorage.ui.terminal.recent_jobs", "LETZTE JOBS");
        add("beyondstorage.ui.terminal.tooltip_craftable", "Shift+Klick / Mittelklick für Craft-Auftrag");
        add("beyondstorage.ui.terminal.tooltip_subnet", "Sichtbar über Subnetz-Router");
        add("beyondstorage.ui.terminal.routed_vlan", "[ROUTED VLAN %s]");
        add("beyondstorage.ui.terminal.warning_offline", "NETZ OFFLINE / STROMLOS");
        add("beyondstorage.ui.terminal.warning_full", "SPEICHER VOLL");
        add("beyondstorage.ui.terminal.hint_lmb", "LMB: Stack · Shift: Inv");
        add("beyondstorage.ui.terminal.hint_rmb", "RMB: Halber Stack / Einlegen");
        add("beyondstorage.ui.terminal.crafting_grid", "3×3-FERTIGUNG");
        add("beyondstorage.ui.terminal.compute_pool", "COMPUTE-POOL");
        add("beyondstorage.ui.terminal.cpu_pool", "CPU-POOL");
        add("beyondstorage.ui.terminal.ram_pool", "RAM-POOL");
        add("beyondstorage.ui.terminal.gpu_pool", "GPU-POOL");
        add("beyondstorage.ui.terminal.ram.tip_active", "Aktive Pläne: %s");
        add("beyondstorage.ui.terminal.ram.tip_pinned", "Gepinnte Pläne: %s");
        add("beyondstorage.ui.terminal.ram.tip_kernel", "Geladene Kernel: %s");
        add("beyondstorage.ui.terminal.ram.tip_free", "Frei: %s / %s");
        add("beyondstorage.ui.terminal.active_jobs", "AKTIVE JOBS");
        add("beyondstorage.ui.terminal.no_jobs", "Keine aktiven Jobs");
        add("beyondstorage.ui.terminal.job_running", "LÄUFT");
        add("beyondstorage.ui.terminal.job_chunk_paused", "CHUNK PAUSIERT");
        add("beyondstorage.ui.terminal.job_power_paused", "STROM PAUSIERT");
        add("beyondstorage.ui.terminal.pinned_plans", "GEPINNTE RAM-PLÄNE");
        add("beyondstorage.ui.terminal.no_pins", "Keine gepinnten Pläne");
        add("beyondstorage.ui.terminal.pin_valid", "GÜLTIG");
        add("beyondstorage.ui.terminal.pin_stale", "VERALTET");
        add("beyondstorage.ui.terminal.pin_stale_recipe", "Rezept-Hash geändert");
        add("beyondstorage.ui.terminal.pin_stale_kernel", "Kernel entladen oder geändert");
        add("beyondstorage.ui.terminal.btn_cancel", "ABBRUCH");
        add("beyondstorage.ui.terminal.btn_start", "START");
        add("beyondstorage.ui.terminal.btn_unpin", "LÖSEN");
        add("beyondstorage.ui.terminal.lbl_ports", "PORTS");
        add("beyondstorage.ui.terminal.lbl_switch_pool", "SWITCH-POOL");
        add("beyondstorage.ui.terminal.lbl_power_ups", "STROM & USV");
        add("beyondstorage.ui.terminal.rack_health", "RACK-ZUSTAND");
        add("beyondstorage.ui.terminal.subnets", "SUBNETZE");
        add("beyondstorage.ui.terminal.no_subnets", "Keine Subnetz-Links");
        add("beyondstorage.ui.terminal.col_output", "AUSGABE");
        add("beyondstorage.ui.terminal.col_mode", "MODUS");
        add("beyondstorage.ui.terminal.col_cpu", "CPU");
        add("beyondstorage.ui.terminal.col_fe", "FE");
        add("beyondstorage.ui.terminal.col_source", "QUELLE");
        add("beyondstorage.ui.terminal.recipe_cpu_scaled", "CPU skaliert: %s → %s Kerne");
        add("beyondstorage.ui.terminal.modal.title", "CRAFTING-ANFORDERUNG");
        add("beyondstorage.ui.terminal.modal.pin_ram", "Plan im RAM pinnen");
        add("beyondstorage.ui.terminal.modal.btn_start", "JOB STARTEN");
        add("beyondstorage.ui.terminal.modal.btn_cancel", "ABBRECHEN");
        add("beyondstorage.ui.terminal.modal.btn_plan", "PLANEN");
        add("beyondstorage.ui.terminal.modal.pinned_fast", "PINNED FAST-PATH (0ms)");
        add("beyondstorage.ui.terminal.modal.status_ready", "PLAN BEREIT");
        add("beyondstorage.ui.terminal.modal.status_failed", "PLAN FEHLGESCHLAGEN");
        add("beyondstorage.ui.terminal.modal.no_materials", "Keine Rohstoffe benötigt");
        add("beyondstorage.ui.terminal.modal.compiling", "Kompiliere Graph (%s Knoten)...");
        add("beyondstorage.ui.terminal.modal.pin_ram_low", "RAM knapp (%s frei)");
        add("beyondstorage.ui.terminal.modal.pin_ram_free", "Freier RAM: %s");
        add("beyondstorage.ui.terminal.err.missing_raw", "Rohstoffe fehlen");
        add("beyondstorage.ui.terminal.err.insufficient_ram", "Nicht genug freier RAM");
        add("beyondstorage.ui.terminal.err.cycle_detected", "Rezept-Zyklus erkannt");
        add("beyondstorage.ui.terminal.err.positive_dupe_cycle", "Positiver Dupe-Zyklus blockiert");
        add("beyondstorage.ui.terminal.err.exceeds_gpu_limit", "GPU-Knotenlimit überschritten");
        add("beyondstorage.ui.terminal.err.no_gpu", "Keine GPU zum Kompilieren verfügbar");
        add("beyondstorage.ui.terminal.err.no_external_gate", "Externes Provider-Gate fehlt");
        add("beyondstorage.ui.terminal.err.invalid_amount", "Ungültige Menge");
        add("beyondstorage.ui.terminal.err.unknown_target", "Unbekanntes Crafting-Ziel");
        add("beyondstorage.ui.terminal.tablet.runtime_offline", "Netzwerk-Runtime offline");
        add("beyondstorage.ui.terminal.tablet.lost_item", "Gekoppeltes Tablet entfernt");
        add("beyondstorage.ui.terminal.tablet.out_of_range", "Außerhalb AP-Reichweite (%s / %s Chunks)");
        add("beyondstorage.ui.terminal.tablet.wrong_dimension", "NET #%s nicht erreichbar aus %s");
        add("beyondstorage.ui.terminal.tablet.no_ap", "NET #%s hat keinen aktiven Access Point");
        add("beyondstorage.ui.terminal.tablet.port_deficit", "NET #%s hat ein Port-Defizit");
        add("beyondstorage.ui.terminal.tablet.unpowered", "NET #%s ist stromlos");
        add("beyondstorage.ui.terminal.tablet.offline", "NET #%s ist offline");
        add("beyondstorage.ui.terminal.btn_pin_plan", "PLAN PINNEN");
        add("beyondstorage.ui.terminal.filter.all", "Filter: Alle Typen");
        add("beyondstorage.ui.terminal.filter.items", "Filter: Items");
        add("beyondstorage.ui.terminal.filter.fluids", "Filter: Flüssigkeiten");
        add("beyondstorage.ui.terminal.sort.amount", "Sortierung: Menge");
        add("beyondstorage.ui.terminal.sort.name", "Sortierung: Name");
        add("beyondstorage.ui.terminal.sort.type", "Sortierung: Typ");
        add("beyondstorage.ui.terminal.view.stock", "Ansicht: Bestand (Suche inkl. herstellbar)");
        add("beyondstorage.ui.terminal.view.craftable", "Ansicht: Herstellbar");
        add("beyondstorage.ui.terminal.view.all", "Ansicht: Alle");

        // Network Tablet Tooltip
        add("beyondstorage.tooltip.tablet.unlinked", "Nicht gekoppelt — Im Access Point koppeln");
        add("beyondstorage.tooltip.tablet.linked", "Gekoppelt: NET #%s (%s)");

        // Wafer Press UI
        add("beyondstorage.ui.press.title", "WAFER-PRESSE");
        add("beyondstorage.ui.press.status.idle", "BEREIT");
        add("beyondstorage.ui.press.status.pressing", "PRESST");
        add("beyondstorage.ui.press.status.no_power", "STROMLOS");
        add("beyondstorage.ui.press.status.output_full", "AUSGANG VOLL");
        add("beyondstorage.ui.press.slot.mask", "MASKE");
        add("beyondstorage.ui.press.fluid_tooltip", "Fluid: %s (%s / %s mB)");
        add("beyondstorage.ui.press.progress", "Fortschritt: %s%%");
        add("beyondstorage.ui.press.energy", "FE: %s / %s");

        // Drive Partition Tooltip
        add("beyondstorage.tooltip.drive.partition", "Partition #%s");

        // Server Rack Router Button
        add("beyondstorage.ui.rack.btn_open_router", "[ROUTER KONFIGURIEREN]");

        // Server Bench UI (Screen 1)
        add("beyondstorage.ui.bench.title", "SERVER-WERKBANK");
        add("beyondstorage.ui.bench.mode_server", "[SERVER]");
        add("beyondstorage.ui.bench.mode_blade", "[BLADE]");
        add("beyondstorage.ui.bench.mode_standby", "[BEREIT]");
        add("beyondstorage.ui.bench.slot_base", "BASIS");
        add("beyondstorage.ui.bench.slot_board", "BOARD");
        add("beyondstorage.ui.bench.blade_no_board", "Keine Platine nötig");
        add("beyondstorage.ui.bench.section_cpu", "CPU-SOCKEL");
        add("beyondstorage.ui.bench.section_blades", "BLADE-BAYS");
        add("beyondstorage.ui.bench.section_exp", "ERWEITERUNG");
        add("beyondstorage.ui.bench.section_ram", "SPEICHER");
        add("beyondstorage.ui.bench.section_drives", "LAUFWERKE");
        add("beyondstorage.ui.bench.section_status", "KOMPATIBILITÄT");
        add("beyondstorage.ui.bench.section_telemetry", "LIVE-TELEMETRIE");
        add("beyondstorage.ui.bench.status_standby", "BEREIT");
        add("beyondstorage.ui.bench.status_ready", "OK");
        add("beyondstorage.ui.bench.status_error", "FEHLER (%s)");
        add("beyondstorage.ui.bench.hint_insert_base", "Chassis, Server oder Blade einlegen");
        add("beyondstorage.ui.bench.hint_insert_board", "Passendes Mainboard einlegen");
        add("beyondstorage.ui.bench.dual_gpu_locked", "2×");
        add("beyondstorage.ui.bench.dual_gpu_tooltip", "Durch Dual-Slot-GPU blockiert");
        add("beyondstorage.ui.bench.synergy_active", "SXM-SYNERGIE");
        add("beyondstorage.ui.bench.insp_height", "Höhe");
        add("beyondstorage.ui.bench.insp_variant", "Typ");
        add("beyondstorage.ui.bench.insp_cores", "Kerne");
        add("beyondstorage.ui.bench.insp_clock", "Takt");
        add("beyondstorage.ui.bench.insp_ram", "RAM");
        add("beyondstorage.ui.bench.insp_gpu_batch", "GPU-Batch");
        add("beyondstorage.ui.bench.insp_gpu_gcu", "GPU GCU/s");
        add("beyondstorage.ui.bench.insp_gpu_nodes", "Max. Knoten");
        add("beyondstorage.ui.bench.insp_bays", "Drive-Bays");
        add("beyondstorage.ui.bench.insp_lanes", "PCIe-Lanes");
        add("beyondstorage.ui.bench.no_local_ram_hint", "0 GB lokaler RAM (Netz-Pool)");
        add("beyondstorage.ui.bench.insp_item_cap", "Item-Kap.");
        add("beyondstorage.ui.bench.insp_fluid_cap", "Fluid-Kap.");
        add("beyondstorage.ui.bench.insp_bandwidth", "Bandbreite");
        add("beyondstorage.ui.bench.insp_power", "Strom");
        add("beyondstorage.ui.bench.insp_heat", "Wärme");
        add("beyondstorage.ui.bench.btn_build_server", "SERVER BAUEN");
        add("beyondstorage.ui.bench.btn_save_changes", "SPEICHERN");
        add("beyondstorage.ui.bench.btn_build_blade", "BLADE SPEICHERN");

        // Research Bay UI (Screen 3)
        add("beyondstorage.ui.research.title", "FORSCHUNGSSTATION");
        add("beyondstorage.ui.research.tab_analysis", "1 · ANALYSE");
        add("beyondstorage.ui.research.tab_kernels", "2 KERNELS");
        add("beyondstorage.ui.research.status_online", "ONLINE");
        add("beyondstorage.ui.research.status_offline", "OFFLINE");
        add("beyondstorage.ui.research.status_unpowered", "STROMLOS");
        add("beyondstorage.ui.research.status_no_port", "KEIN PORT");
        add("beyondstorage.ui.research.status_scanning", "SCANNT");
        add("beyondstorage.ui.research.gpu_rate", "%s GCU/s");
        add("beyondstorage.ui.research.ram_summary", "RAM: %s / %s");
        add("beyondstorage.ui.research.preview_empty", "Station/Maschine einlegen");
        add("beyondstorage.ui.research.class_a", "KLASSE A");
        add("beyondstorage.ui.research.class_b", "KLASSE B");
        add("beyondstorage.ui.research.class_c", "KLASSE C");
        add("beyondstorage.ui.research.tier_1", "STUFE 1");
        add("beyondstorage.ui.research.tier_2", "STUFE 2");
        add("beyondstorage.ui.research.metrics_cost", "Kosten: %s GCU · RAM: %s");
        add("beyondstorage.ui.research.metrics_mult", "FE×%s · CPU-Exp %s");
        add("beyondstorage.ui.research.btn_analyze_hardware", "ANALYSIEREN (ZERSTÖRT ITEM)");
        add("beyondstorage.ui.research.btn_confirm_destroy", "ZERSTÖRUNG BESTÄTIGEN (%ss)");
        add("beyondstorage.ui.research.scan_idle", "Kein aktiver Scan");
        add("beyondstorage.ui.research.scan_progress", "%s · %s%% · ETA %s");
        add("beyondstorage.ui.research.section_recipes", "STUFE-2-REZEPTE");
        add("beyondstorage.ui.research.recipes_empty", "Keine Stufe-2-Rezepte");
        add("beyondstorage.ui.research.badge_unlocked", "FREI");
        add("beyondstorage.ui.research.btn_analyze_recipe", "SCAN");
        add("beyondstorage.ui.research.section_kernel_ram", "RESIDENTER KERNEL-RAM");
        add("beyondstorage.ui.research.kernels_empty", "Keine erforschten Kernel");
        add("beyondstorage.ui.research.kernel_loaded", "GELADEN");
        add("beyondstorage.ui.research.kernel_unloaded", "ENTLADEN");
        add("beyondstorage.ui.research.kernel_suspended", "GESPERRT");
        add("beyondstorage.ui.research.btn_load", "LADEN");
        add("beyondstorage.ui.research.btn_unload", "ENTLADEN");
        add("beyondstorage.ui.research.block_not_virtualizable", "Nicht virtualisierbar");
        add("beyondstorage.ui.research.block_exotic_no_adapter", "Gesperrt: Klasse-C-Adapter fehlt");
        add("beyondstorage.ui.research.block_already_researched", "Bereits erforscht");
        add("beyondstorage.ui.research.block_job_active", "Anderer Scan läuft");
        add("beyondstorage.ui.research.block_no_gpu", "Keine GPU-Leistung verfügbar");
        add("beyondstorage.ui.research.block_ready", "Bereit zur Analyse");

        // Router Config UI (Screen 4)
        add("beyondstorage.ui.router.title", "SUBNETZ-ROUTER");
        add("beyondstorage.ui.router.btn_back", "< RACK");
        add("beyondstorage.ui.router.acl_status_online", "ONLINE");
        add("beyondstorage.ui.router.acl_status_offline", "OFFLINE");
        add("beyondstorage.ui.router.acl_tab_rules", "ACL-EDITOR");
        add("beyondstorage.ui.router.acl_tab_power", "STROM-BRIDGE");
        add("beyondstorage.ui.router.acl_ghost_hint", "Item droppen / #tag / mod:*");
        add("beyondstorage.ui.router.acl_no_rules", "Default-Deny: keine ACL-Regeln");
        add("beyondstorage.ui.router.acl_btn_save", "SPEICHERN");
        add("beyondstorage.ui.router.acl_btn_apply_pwr", "STROM ANWENDEN");
        add("beyondstorage.ui.router.badge_linked", "AKTIV #%s → #%s");
        add("beyondstorage.ui.router.badge_cycle_blocked", "ZYKLUS BLOCKIERT");
        add("beyondstorage.ui.router.badge_standby", "BEREIT");
        add("beyondstorage.ui.router.hop_bw", "Hop %s/%s · %s BW/t");
        add("beyondstorage.ui.router.fe_bridge_on", "FE-BRÜCKE: AN");
        add("beyondstorage.ui.router.fe_bridge_off", "FE-BRÜCKE: AUS");
        add("beyondstorage.ui.router.max_fe_label", "Max FE/t:");
        add("beyondstorage.ui.router.max_fe_hint", "0 = ∞");
        add("beyondstorage.ui.router.unsaved", "UNGESPEICHERT");
        add("beyondstorage.ui.router.col_inbound", "EINGEHEND · MAIN → SUB");
        add("beyondstorage.ui.router.col_outbound", "AUSGEHEND · SUB → MAIN");
        add("beyondstorage.ui.router.mode_whitelist", "WHITELIST");
        add("beyondstorage.ui.router.mode_blacklist", "BLACKLIST");
        add("beyondstorage.ui.router.empty_slot_hint", "Klick m. Item/Eimer");
        add("beyondstorage.ui.router.btn_apply", "[REGELN ÜBERNEHMEN]");
        add("beyondstorage.ui.router.hint_controls", "LMB: Hinzufügen · RMB: Löschen · V/T/C");
        add("beyondstorage.ui.router.tooltip_perm_v", "Im Terminal sichtbar");
        add("beyondstorage.ui.router.tooltip_perm_t", "Transfer erlaubt");
        add("beyondstorage.ui.router.tooltip_perm_c", "Crafting-Zugriff erlaubt");

        // Phase 2.4C-1: Server Bench bezel slot, server tooltip & rack bezel messages
        add("beyondstorage.ui.server_bench.bezel", "BLENDE");
        add("beyondstorage.ui.server_bench.bezel_tooltip", "Optionale kosmetische Server-Frontblende");
        add("tooltip.beyondstorage.server_bezel", "Blende: %s");
        add("beyondstorage.ui.rack.msg_bezel_mounted", "%s an %s montiert");
        add("beyondstorage.ui.rack.msg_bezel_swapped", "Blende gewechselt: %s → %s");
        add("beyondstorage.ui.rack.msg_bezel_identical", "Diese Blende ist bereits montiert");
        add("beyondstorage.ui.rack.msg_bezel_not_server", "Blenden passen nur auf Server-Module");

        // Phase 2.4C-1.5: Data-driven hardware tooltip keys
        add("beyondstorage.tooltip.label.memory", "Speicher");
        add("beyondstorage.tooltip.label.cores", "Kerne");
        add("beyondstorage.tooltip.label.clock", "Takt");
        add("beyondstorage.tooltip.label.socket", "Sockel");
        add("beyondstorage.tooltip.label.fits", "Passt in");
        add("beyondstorage.tooltip.label.min_chassis", "Min. Chassis");
        add("beyondstorage.tooltip.label.blade_bays", "Blade-Bays");
        add("beyondstorage.tooltip.label.cpu_sockets", "CPU-Sockel");
        add("beyondstorage.tooltip.label.expansion", "Erweiterung");
        add("beyondstorage.tooltip.label.native_drives", "Native Drives");
        add("beyondstorage.tooltip.label.slot", "Slot");
        add("beyondstorage.tooltip.label.batch_factor", "Batch-Faktor");
        add("beyondstorage.tooltip.label.max_nodes", "Max. Knoten");
        add("beyondstorage.tooltip.label.height", "Höhe");
        add("beyondstorage.tooltip.label.max_drive_bays", "Max. Drive-Bays");
        add("beyondstorage.tooltip.label.max_expansion", "Max. Erweiterung");
        add("beyondstorage.tooltip.label.form_factor", "Formfaktor");
        add("beyondstorage.tooltip.label.capacity", "Kapazität");
        add("beyondstorage.tooltip.label.installed_cpus", "Verbaute CPUs");
        add("beyondstorage.tooltip.label.installed_ram", "Verbauter RAM");
        add("beyondstorage.tooltip.label.cooling", "Kühlung");
        add("beyondstorage.tooltip.label.stored", "Gespeichert");
        add("beyondstorage.tooltip.label.range", "Funkreichweite");
        add("beyondstorage.tooltip.label.output", "Ausstoß");
        add("beyondstorage.tooltip.label.board", "Platine");
        add("beyondstorage.tooltip.label.blades", "Blades");
        add("beyondstorage.tooltip.label.cpu", "CPU");
        add("beyondstorage.tooltip.label.ram", "RAM");
        add("beyondstorage.tooltip.label.gpu", "GPU");
        add("beyondstorage.tooltip.label.drives", "Drives");
        add("beyondstorage.tooltip.label.power", "Strom");
        add("beyondstorage.tooltip.label.heat", "Wärme");
        add("beyondstorage.tooltip.lanes_count", "%s PCIe-Lanes");
        add("beyondstorage.tooltip.lanes_short", "%s Lanes");
        add("beyondstorage.tooltip.slot_single", "Single-Slot");
        add("beyondstorage.tooltip.slot_dual", "Dual-Slot");
        add("beyondstorage.tooltip.cpu.profile_high_clock", "High-Clock");
        add("beyondstorage.tooltip.cpu.profile_many_core", "Many-Core");
        add("beyondstorage.tooltip.cpu.profile_standard", "Standard");
        add("beyondstorage.tooltip.cpu.step_ticks", "%s Ticks/Schritt");
        add("beyondstorage.tooltip.board.ram_slots", "%s Slots");
        add("beyondstorage.tooltip.board.ram_via_blades", "Über Blade-Nodes");
        add("beyondstorage.tooltip.board.onboard_bays", "%s Onboard-Bays");
        add("beyondstorage.tooltip.board.synergy", "Synergie (%s+ gleiche GPUs): GCU %s · Batch %s · Hitze %s");
        add("beyondstorage.tooltip.gpu.role_sxm", "SXM-Interconnect-Beschleuniger");
        add("beyondstorage.tooltip.gpu.role_mbc", "MBC Instinct — GCU-/Graph-Fokus");
        add("beyondstorage.tooltip.gpu.role_vidia", "Vidia — Batch-Fokus");
        add("beyondstorage.tooltip.gpu.sxm_synergy", "Unterstützt SXM-Multi-GPU-Synergie");
        add("beyondstorage.tooltip.chassis.max_gpus", "max. %s GPUs");
        add("beyondstorage.tooltip.blade.capacity", "%s× [%s] CPU · %s× %s RAM");
        add("beyondstorage.tooltip.card.max_per_server", "Max. %s/Server");
        add("beyondstorage.tooltip.card.sas_expander", "+%s Drive-Bays (SAS-Expander — benötigt Onboard/HBA)");
        add("beyondstorage.tooltip.card.hba", "+%s Drive-Bays (HBA-Controller)");
        add("beyondstorage.tooltip.card.bandwidth", "+%s BW/t");
        add("beyondstorage.tooltip.card.overdrive", "+%s%% Takt (+%s%% CPU FE/HU)");
        add("beyondstorage.tooltip.card.eco", "-%s%% Idle FE/HU");
        add("beyondstorage.tooltip.card.research", "+%s%% Forschungs-GCU/s");
        add("beyondstorage.tooltip.drive.item", "Item-Speicher");
        add("beyondstorage.tooltip.drive.fluid", "Fluid-Speicher");
        add("beyondstorage.tooltip.router.summary", "%sU · Subnetz-Grenze (1 Port)");
        add("beyondstorage.tooltip.rack_terminal.summary", "%sU · Ausfahrbare KVM-Konsole (1 Port)");
        add("beyondstorage.tooltip.extractor.base_fe", "Basis %s FE/t");
        add("beyondstorage.tooltip.bezel.summary", "Kosmetische Server-Frontblende (1U–4U)");
        add("beyondstorage.tooltip.bezel.usage", "Rechtsklick auf Server im Rack oder in der Server-Werkbank");

        // Phase 3.0B1-A: Storage cluster validation, bench UI & tooltips
        add("beyondstorage.validation.too_many_front_modules", "Zu viele Front-Module verbaut (%s / %s)");
        add("beyondstorage.validation.invalid_front_module_category", "Item %s ist kein Front-Modul");
        add("beyondstorage.validation.disallowed_front_module", "Front-Modul %s ist in %s nicht erlaubt");
        add("beyondstorage.validation.missing_lff_bay", "Nicht genug 3,5\"-LFF-Bays (%s / %s)");
        add("beyondstorage.validation.missing_sff_bay", "Nicht genug 2,5\"-SFF/LFF-Bays (%s / %s)");
        add("beyondstorage.validation.missing_nvme_bay", "Nicht genug NVMe-Bays (%s / %s)");
        add("beyondstorage.validation.missing_nvme_lanes", "Nicht genug NVMe-Expander-Lanes (%s / %s)");
        add("beyondstorage.validation.missing_sas_port", "SAS-SSD benötigt freie SAS-Ports (%s / %s)");
        add("beyondstorage.validation.missing_sata_sas_port", "Nicht genug SATA/SAS-Ports (%s / %s)");

        add("beyondstorage.ui.bench.slot_front", "FRONT");
        add("beyondstorage.ui.bench.section_priority", "PRIORITÄT");
        add("beyondstorage.ui.bench.insp_sata_sas", "SATA/SAS");
        add("beyondstorage.ui.bench.insp_u2_nvme", "U.2 NVMe");
        add("beyondstorage.ui.bench.insp_m2_carrier", "M.2 Carrier");
        add("beyondstorage.ui.bench.insp_storage_bw", "Storage-BW");
        add("beyondstorage.ui.bench.insp_priority", "Priorität");
        add("beyondstorage.ui.bench.insp_fan_cooling", "Lüfterkühl.");

        add("beyondstorage.tooltip.label.interface", "Schnittstelle");
        add("beyondstorage.tooltip.label.drive_speed", "Tempo");
        add("beyondstorage.tooltip.label.front_slots", "Front-Slots");
        add("beyondstorage.tooltip.label.internal_bays", "Interne Bays");
        add("beyondstorage.tooltip.label.storage_bw", "Storage-BW");
        add("beyondstorage.tooltip.label.priority", "Priorität");
        add("beyondstorage.tooltip.drive.ff_lff", "3,5\" LFF");
        add("beyondstorage.tooltip.drive.ff_sff", "2,5\" SFF");
        add("beyondstorage.tooltip.drive.ff_nvme", "U.2 / M.2 NVMe");
        add("beyondstorage.tooltip.front.blank", "Front-Blindblende (0 FE/t, 0 HU)");
        add("beyondstorage.tooltip.front.fan", "Aktive Kühlung: -%s HU (Min: Chassis-Basis)");
        add("beyondstorage.tooltip.front.bay_lff", "+%s × 3,5\"-LFF-Bays (HDD / SATA / SAS)");
        add("beyondstorage.tooltip.front.bay_sff", "+%s × 2,5\"-SFF-Bays (SATA / SAS)");
        add("beyondstorage.tooltip.front.bay_nvme", "+%s × U.2-NVMe-Bays (benötigt NVMe-Expander)");
        add("beyondstorage.tooltip.card.sata_ports", "+%s SATA-Ports (HDD / SATA-SSD)");
        add("beyondstorage.tooltip.card.sas_ports", "+%s SAS-Ports (SAS / SATA / HDD)");
        add("beyondstorage.tooltip.card.nvme_lanes", "+%s U.2-NVMe-Lanes");
        add("beyondstorage.tooltip.card.nvme_carrier", "+%s interne M.2-NVMe-Bays (eigene Anbindung)");

        // Phase 3.0B1-B: Top-Loader Storage Drawer UI & messages
        add("beyondstorage.ui.rack.btn_extend_drawer", "[SCHUBLADE AUSFAHREN]");
        add("beyondstorage.ui.rack.btn_retract_drawer", "[SCHUBLADE EINFAHREN]");
        add("beyondstorage.ui.rack.badge_drawer_open", "SCHUBLADE OFFEN (+25% HITZE)");
        add("beyondstorage.ui.toploader.title", "4U-STORAGE-CLUSTER — TOP-LOADER");
        add("beyondstorage.ui.toploader.btn_retract", "[EINFAHREN]");
        add("beyondstorage.ui.toploader.msg_aisle_blocked", "Gang vor dem Rack blockiert — 1 Block Platz nötig");
        add("beyondstorage.ui.toploader.msg_no_port", "Bay #%s: Kein aktiver SAS/SATA-Port — HBA-Karte einbauen");
        add("beyondstorage.ui.toploader.msg_nvme_rejected", "NVMe-Laufwerke passen nicht in Top-Loader-Bays");
        add("beyondstorage.ui.toploader.msg_invalid_drive", "Nur HDD-, SATA-SSD- oder SAS-SSD-Laufwerke passen hier");
        add("beyondstorage.ui.toploader.msg_sas_port_required", "Kein freier SAS-Port für SAS-SSD — SAS-HBA einbauen");
        add("beyondstorage.ui.toploader.hud_empty", "Bay #%s: Leer");
        add("beyondstorage.ui.toploader.hud_no_port", "Bay #%s: Kein SAS/SATA-Port");
        add("beyondstorage.ui.toploader.tooltip_no_port", "Benötigt zusätzliche SAS/SATA-HBA-Ports");

        // Phase 3.0B2-B: Terminal 3-column 3x3 crafting grid & mini-jobs
        add("beyondstorage.ui.terminal.lbl_bandwidth_short", "BW");
        add("beyondstorage.ui.terminal.storage_bw", "SPEICHER & BW");
        add("beyondstorage.ui.terminal.mini_jobs", "JOBS");
        add("beyondstorage.ui.terminal.crafting_header", "CRAFTING");
        add("beyondstorage.ui.terminal.craft_refill_on", "REFILL: AN");
        add("beyondstorage.ui.terminal.craft_refill_off", "REFILL: AUS");
        add("beyondstorage.ui.terminal.craft_hint_batch", "Shift: ×64");
        add("beyondstorage.ui.terminal.craft_hint_clear", "[C] Leeren");
        add("beyondstorage.ui.terminal.craft_hint_refill", "[R] Refill");
        add("beyondstorage.ui.terminal.tooltip_craft_clear", "Raster ins Lager leeren (Rest ins Inventar)");
        add("beyondstorage.ui.terminal.tooltip_craft_refill_on", "Auto-Refill: AN (zieht exakten Treffer aus Lager)");
        add("beyondstorage.ui.terminal.tooltip_craft_refill_off", "Auto-Refill: AUS (Klick zum Aktivieren)");

        // Phase 3.0B2-B: Networked Server Bench blueprints & BOM
        add("beyondstorage.ui.bench.bp_toggle", "BAUPLÄNE");
        add("beyondstorage.ui.bench.bp_title", "BAUPLÄNE");
        add("beyondstorage.ui.bench.bp_name_hint", "Name");
        add("beyondstorage.ui.bench.bp_save", "SPEICHERN");
        add("beyondstorage.ui.bench.bp_auto_fill", "AUTO-FÜLLEN");
        add("beyondstorage.ui.bench.bp_craft_missing", "FEHL. BAUEN");
        add("beyondstorage.ui.bench.bp_auto_refill", "[ ] Auto-Refill");
        add("beyondstorage.ui.bench.bp_auto_refill_on", "[x] Auto-Refill");
        add("beyondstorage.ui.bench.bp_auto_refill_off", "[ ] Auto-Refill");
        add("beyondstorage.ui.bench.bp_bom", "STÜCKLISTE");
        add("beyondstorage.ui.bench.bp_empty", "Keine Baupläne gespeichert");
        add("beyondstorage.ui.bench.bom_select", "Bauplan auswählen");
        add("beyondstorage.ui.bench.bom_craft", "BAUEN");
        add("beyondstorage.ui.bench.bom_miss", "FEHLT");
        add("beyondstorage.ui.bench.bp_ready", "BEREIT");
        add("beyondstorage.ui.bench.bp_missing_count", "FEHLT %s");
        add("beyondstorage.ui.bench.net_offline", "OFFLINE");
        add("beyondstorage.ui.bench.net_no_power", "STROMLOS");
        add("beyondstorage.ui.bench.net_no_port", "KEIN PORT");
        add("beyondstorage.ui.bench.net_online", "NET #%s");
        add("beyondstorage.ui.bench.bp_status_saved", "Bauplan gespeichert");
        add("beyondstorage.ui.bench.bp_status_deleted", "Bauplan gelöscht");
        add("beyondstorage.ui.bench.bp_status_filled", "Werkbank befüllt");
        add("beyondstorage.ui.bench.bp_status_partial", "Befüllt (Teile fehlen)");
        add("beyondstorage.ui.bench.bp_status_no_room", "Kein Platz zum Leeren");
        add("beyondstorage.ui.bench.bp_status_offline", "Netzwerk offline");
        add("beyondstorage.ui.bench.bp_status_craft_started", "Fertigung gestartet");
        add("beyondstorage.ui.bench.bp_status_craft_failed", "Auftrag fehlgeschlagen");
        add("beyondstorage.ui.bench.bp_status_save_invalid", "Gültiger Server nötig");
        add("beyondstorage.ui.bench.bp_status_save_limit", "Bauplan-Limit (64)");

        // Addon: 16U UPS & 8U Creative Power Module
        add("beyondstorage.ui.rack.badge_creative", "KREATIV-STROM");
        add("beyondstorage.ui.power.infinite", "UNENDLICH");
        add("beyondstorage.tooltip.power.creative_infinite", "KREATIV · UNENDLICH FE/t");

        // Addon: Creative Benchmark Blocks
        add("beyondstorage.ui.benchmark.creative_badge", "KREATIV");
        add("beyondstorage.ui.benchmark.mode.pool", "QUELLE");
        add("beyondstorage.ui.benchmark.mode.drain", "VOID-DRAIN");
        add("beyondstorage.ui.benchmark.net_prefix", "NETZ #%s");
        add("beyondstorage.ui.benchmark.standalone", "ISOLIERT");
        add("beyondstorage.ui.benchmark.section_throughput", "LIVE-DURCHSATZ");
        add("beyondstorage.ui.benchmark.section_filter", "ZIELFILTER");
        add("beyondstorage.ui.benchmark.kpi_rate", "RATE");
        add("beyondstorage.ui.benchmark.kpi_peak", "PEAK");
        add("beyondstorage.ui.benchmark.kpi_total", "GESAMT");
        add("beyondstorage.ui.benchmark.btn_clear", "LEEREN");
        add("beyondstorage.ui.benchmark.btn_reset", "RESET");
        add("beyondstorage.ui.benchmark.direct_on", "DIREKTKABEL: AN");
        add("beyondstorage.ui.benchmark.direct_off", "DIREKTKABEL: AUS");
        add("beyondstorage.ui.benchmark.label_cap", "LIMIT:");
        add("beyondstorage.ui.benchmark.wildcard_all", "Wildcard (Alle Items)");
        add("beyondstorage.ui.benchmark.pool_empty_hint", "Filter-Item setzen");
        add("beyondstorage.ui.benchmark.status.idle", "BEREIT");
        add("beyondstorage.ui.benchmark.status.nominal", "NOMINAL");
        add("beyondstorage.ui.benchmark.status.switch_bw", "SWITCH-BW-LIMIT");
        add("beyondstorage.ui.benchmark.status.drive_bw", "DRIVE-BW-LIMIT");
        add("beyondstorage.ui.benchmark.status.storage_full", "SPEICHER VOLL");
        add("beyondstorage.ui.benchmark.status.storage_empty", "SPEICHER LEER");
        add("beyondstorage.ui.benchmark.status.rate_capped", "LIMITIERT");
        add("beyondstorage.ui.benchmark.status.no_power", "KEIN STROM");
        add("beyondstorage.ui.benchmark.status.port_deficit", "PORT-DEFIZIT");
        add("beyondstorage.ui.benchmark.status.capability_active", "PIPE AKTIV");
        add("beyondstorage.ui.benchmark.status.cache_saturated_bypass", "CACHE-BYPASS");
        add("beyondstorage.ui.benchmark.status.acl_denied", "ACL BLOCKIERT");
        add("beyondstorage.tooltip.benchmark.creative_header", "KREATIV · BENCHMARK-WERKZEUG");
        add("beyondstorage.tooltip.benchmark.pool_desc", "Unendliche virtuelle Item-Quelle (Ingress)");
        add("beyondstorage.tooltip.benchmark.drain_desc", "Unendlicher Item-Void-Drain (Egress)");
        add("beyondstorage.tooltip.benchmark.zero_overhead", "0 Switch-Ports · 0 FE/t");

        // Hotfix 3.0B2-C: HP iLO Locator Beacon, Live BW, Recent Jobs, Stage-2 Filter & ANY ITEM
        add("beyondstorage.ui.locator.hud_prefix", "LOCATOR");
        add("beyondstorage.ui.locator.badge_loc", "LOC");
        add("beyondstorage.ui.terminal.lbl_switch_bw", "SWITCH-BW");
        add("beyondstorage.ui.terminal.lbl_drive_bw", "DRIVE-BW");
        add("beyondstorage.ui.terminal.lbl_bw_in", "IN");
        add("beyondstorage.ui.terminal.lbl_bw_out", "OUT");
        add("beyondstorage.ui.terminal.no_recent_jobs", "Keine letzten Jobs");
        add("beyondstorage.ui.terminal.job_done", "FERTIG");
        add("beyondstorage.ui.terminal.job_cancelled", "ABBRUCH");
        add("beyondstorage.ui.terminal.btn_racks", "RACKS");
        add("beyondstorage.ui.terminal.btn_servers", "SERVER");
        add("beyondstorage.ui.terminal.btn_clear_beacon", "BEACON AUS");
        add("beyondstorage.ui.terminal.no_servers", "Keine Server verbaut");
        add("beyondstorage.ui.terminal.no_gate_named", "%s (Kein Gate)");
        add("beyondstorage.ui.research.stage2_search_hint", "Suche");
        add("beyondstorage.ui.research.filter_all", "ALLE");
        add("beyondstorage.ui.benchmark.any_item", "JEDES ITEM");

        // Wave 3 hardware expansion: validation & tooltip keys (zero emojis)
        add("beyondstorage.validation.riser_chassis_mismatch", "%s benötigt ein %sU-Chassis (verbaut: %sU)");
        add("beyondstorage.validation.height_or_width_exceeded", "%s (%s, %s) passt nicht in %s");
        add("beyondstorage.validation.riser_slot_capacity_exceeded", "Kein freier Riser-Slot für %s (%s, %s, %s Lanes)");
        add("beyondstorage.validation.mismatched_multi_socket_cpus", "Multi-Sockel-Platine benötigt identische CPUs (%s vs %s)");
        add("beyondstorage.tooltip.riser.summary", "%sU Riser-Käfig · %s PCIe-Slots");
        add("beyondstorage.tooltip.label.slots", "Slots");
        add("beyondstorage.tooltip.nic.ports", "%sx %s");
        add("beyondstorage.tooltip.nic.mlag_ready", "MLAG-Dual-Homing-fähig");
        add("beyondstorage.tooltip.card.zero_pcie_lanes", "0 PCIe-Lanes");
        add("beyondstorage.tooltip.card.sas_expander_requires_hba", "Benötigt HBA / Controller");
        add("beyondstorage.tooltip.gpu.form_lp_single", "LP Single-Slot");
        add("beyondstorage.tooltip.gpu.form_lp_dual", "LP Dual-Slot");
        add("beyondstorage.tooltip.gpu.form_fh_single", "FH Single-Slot");
        add("beyondstorage.tooltip.gpu.form_fh_dual", "FH Dual-Slot");
        add("beyondstorage.tooltip.gpu.form_sxm", "SXM Mezzanine");

        // HOTFIX-02: server naming, in-place blueprints, smart bench drawer & TrueNAS 5 TREE (zero emojis)
        add("beyondstorage.tooltip.label.server_name", "Name");
        add("beyondstorage.ui.bench.server_name", "SERVERNAME");
        add("beyondstorage.ui.bench.tab_telemetry", "TELEM");
        add("beyondstorage.ui.bench.drawer_title", "NETZ-TEILE");
        add("beyondstorage.ui.bench.smart_on", "SMART");
        add("beyondstorage.ui.bench.smart_off", "ALLE");
        add("beyondstorage.ui.bench.no_network_link", "KEIN NETZWERKLINK");

        // BeyondOS Desktop Shell & Enterprise Control Plane (zero emojis)
        add("beyondstorage.ui.beyondos.title", "BeyondOS");
        add("beyondstorage.ui.beyondos.app.storage", "SPEICHER");
        add("beyondstorage.ui.beyondos.app.volumes", "VOLUMES");
        add("beyondstorage.ui.beyondos.app.network", "NETZWERK");
        add("beyondstorage.ui.beyondos.app.routing", "ROUTING");
        add("beyondstorage.ui.beyondos.app.wireless", "WLAN");
        add("beyondstorage.ui.beyondos.app.compute", "RECHENKRAFT");
        add("beyondstorage.ui.beyondos.app.telemetry", "TELEMETRIE");
        add("beyondstorage.ui.beyondos.status.offline", "OFFLINE");
        add("beyondstorage.ui.beyondos.status.online", "ONLINE");
        add("beyondstorage.ui.beyondos.status.unpowered", "KEIN STROM");
        add("beyondstorage.ui.beyondos.status.vlan_fmt", "VLAN %s");
        add("beyondstorage.ui.beyondos.patch_tool.title", "PATCH-WERKZEUG");
        add("beyondstorage.ui.beyondos.patch_tool.cleared", "Patch-Auswahl geloescht");
        add("beyondstorage.ui.beyondos.wireless.disconnected", "Getrennt");
        add("beyondstorage.ui.beyondos.network.disconnect", "TRENNEN");
        add("beyondstorage.ui.beyondos.network.disconnect_link", "X LINK TRENNEN");
        add("beyondstorage.ui.beyondos.network.disconnect_port", "PORT TRENNEN");
        add("beyondstorage.ui.beyondos.telemetry.tab_links", "FABRIC-LINKS");
        add("beyondstorage.ui.beyondos.telemetry.tab_nic_inventory", "NIC- & PORT-INVENTAR");
        add("beyondstorage.ui.beyondos.telemetry.col_device", "GERAET");
        add("beyondstorage.ui.beyondos.telemetry.col_media", "MEDIUM");
        add("beyondstorage.ui.beyondos.telemetry.col_max_spd", "MAX TEMPO");
        add("beyondstorage.ui.beyondos.telemetry.col_agg_bw", "GESAMT BW");
        add("beyondstorage.ui.creative_filter.all", "ALLE");
        add("beyondstorage.ui.creative_filter.speed_1g", "1G/2.5G");
        add("beyondstorage.ui.creative_filter.speed_10g", "10G");
        add("beyondstorage.ui.creative_filter.speed_25g", "25G/40G");
        add("beyondstorage.ui.creative_filter.speed_100g", "100G");
        add("beyondstorage.ui.creative_filter.speed_400g", "400G/800G");
        add("beyondstorage.ui.creative_filter.role_rtr", "RTR");
        add("beyondstorage.ui.creative_filter.role_poe", "PoE");
        add("beyondstorage.ui.creative_filter.role_infra", "INFRA");
        add("beyondstorage.ui.creative_filter.brand_prefix", "MARKE: %s");
        add("beyondstorage.ui.creative_filter.brand_all", "ALLE");
    }

    private static String translateItem(String path) {
        return switch (path) {
            case "liquid_monosilicon_bucket" -> "Eimer mit flüssigem Monosilizium";
            case "doped_photonic_fluid_bucket" -> "Eimer mit dotiertem Photonenfluid";
            case "dielectric_coolant_bucket" -> "Eimer mit dielektrischem Kühlmittel";
            case "raw_silicate" -> "Rohsilikat";
            case "monosilicon_boule" -> "Monosilizium-Stab";
            case "silicon_wafer" -> "Silizium-Wafer";
            case "ceramic_substrate" -> "Keramiksubstrat";
            case "graphite_heatspreader" -> "Graphit-Heatspreader";
            case "thermal_compound" -> "Wärmeleitpaste";
            case "copper_trace" -> "Kupferleiterbahn";
            case "gold_trace" -> "Goldleiterbahn";
            case "piezo_oscillator" -> "Piezo-Oszillator";
            case "optic_bus" -> "Optischer Bus";
            case "interposer_3d" -> "3D-Interposer";
            case "die_mask_logic" -> "Stanzmaske (Logik)";
            case "die_mask_memory" -> "Stanzmaske (Speicher)";
            case "die_mask_compute" -> "Stanzmaske (Compute)";
            case "die_mask_optic" -> "Stanzmaske (Optik)";
            case "logic_die" -> "Logik-Die";
            case "memory_die" -> "Speicher-Die";
            case "compute_die" -> "Compute-Die";
            case "optic_die" -> "Optik-Die";
            case "router_module" -> "Router-Modul";
            case "rack_terminal" -> "1U-Rack-KVM-Terminal";
            case "cooling_module_2u" -> "Kühlmodul 2U";
            case "power_module_2u" -> "USV-Modul 2U";
            case "power_module_4u" -> "USV-Modul 4U";
            case "power_module_8u" -> "USV-Modul 8U";
            case "power_module_16u" -> "16U Power-Modul (USV)";
            case "power_module_creative_8u" -> "8U Creative Power-Modul";
            case "network_tablet" -> "Netzwerk-Tablet";
            case "bezel_proline" -> "ProLine-Blende";
            case "bezel_poweredge" -> "PowerEdge-Blende";
            case "bezel_thinksys" -> "ThinkSys-Blende";
            case "bezel_unifi_alu" -> "UniFi-Alu-Blende";
            case "bezel_obsidian_mesh" -> "Obsidian-Mesh-Blende";
            case "bezel_supermicro" -> "Supermicro-Enterprise-Blende";
            case "bezel_cisco_ucs" -> "Cisco-UCS-Titan-Blende";
            case "bezel_fujitsu_primergy" -> "Fujitsu-PRIMERGY-Blende";
            case "bezel_ibm_power" -> "IBM-Power-Lamellen-Blende";
            case "bezel_apple_xserve" -> "Apple-Xserve-Alu-Blende";
            case "card_hba_sata_8" -> "SATA-HBA 8-Port";
            case "card_hba_sas_16" -> "SAS-HBA 16-Port";
            case "card_hba_sas_32" -> "SAS-HBA 32-Port";
            case "card_nvme_expander_8" -> "NVMe-Expander 8-Lane";
            case "card_nvme_expander_16" -> "NVMe-Expander 16-Lane";
            case "card_nvme_carrier_4" -> "M.2-NVMe-Carrier (4×)";
            case "card_nvme_carrier_8" -> "M.2-NVMe-Carrier (8×)";
            case "chassis_4u_storage_cluster" -> "4U-Storage-Cluster-Chassis";
            case "board_storage_backplane" -> "Storage-Cluster-Backplane";
            case "front_blank" -> "Front-Blindblende";
            case "front_fan" -> "Aktives Front-Lüftermodul";
            case "front_bay_lff" -> "Front 3,5\"-LFF-Laufwerkskäfig (4×)";
            case "front_bay_sff" -> "Front 2,5\"-SFF-Laufwerkskäfig (8×)";
            case "front_bay_nvme" -> "Front U.2-NVMe-Laufwerkskäfig (8×)";
            case "cat_6a_10g" -> "Cat6a-Kabel (10G)";
            case "cat_7_25g" -> "Cat7-Kabel (25G)";
            case "dac_100g" -> "SFP28-DAC-Twinax (100G)";
            case "fiber_om4_100g" -> "OM4-Multimode-Glasfaser (100G)";
            case "fiber_os2_100g" -> "OS2-Singlemode-Glasfaser (100G)";
            case "mpo_400g" -> "MPO-16-Glasfaser-Trunk (400G)";
            case "osfp_800g" -> "OSFP-Optik-Link (800G)";
            case "power_cable_230v" -> "230V-AC-Stromkabel";
            case "power_cable_48v_dc" -> "48V-DC-Rack-Stromkabel";
            case "network_patch_tool" -> "Netzwerk-Patchwerkzeug";
            case "wireless_network_terminal" -> "Drahtloses Netzwerk-Terminal";
            case "hdd_item_t1", "hdd_item_t2", "hdd_item_t3", "hdd_item_t4", "hdd_item_t5", "hdd_item_t6" ->
                    "HDD-Item-Laufwerk T" + path.charAt(path.length() - 1);
            case "hdd_fluid_t1", "hdd_fluid_t2", "hdd_fluid_t3", "hdd_fluid_t4", "hdd_fluid_t5", "hdd_fluid_t6" ->
                    "HDD-Fluid-Laufwerk T" + path.charAt(path.length() - 1);
            case "sata_ssd_item_t1", "sata_ssd_item_t2", "sata_ssd_item_t3" ->
                    "SATA-SSD-Item-Laufwerk T" + path.charAt(path.length() - 1);
            case "sata_ssd_fluid_t1", "sata_ssd_fluid_t2", "sata_ssd_fluid_t3" ->
                    "SATA-SSD-Fluid-Laufwerk T" + path.charAt(path.length() - 1);
            case "sas_ssd_item_t1", "sas_ssd_item_t2", "sas_ssd_item_t3" ->
                    "SAS-SSD-Item-Laufwerk T" + path.charAt(path.length() - 1);
            case "sas_ssd_fluid_t1", "sas_ssd_fluid_t2", "sas_ssd_fluid_t3" ->
                    "SAS-SSD-Fluid-Laufwerk T" + path.charAt(path.length() - 1);
            case "nvme_item_t1", "nvme_item_t2", "nvme_item_t3" ->
                    "NVMe-Item-Laufwerk T" + path.charAt(path.length() - 1);
            case "nvme_fluid_t1", "nvme_fluid_t2", "nvme_fluid_t3" ->
                    "NVMe-Fluid-Laufwerk T" + path.charAt(path.length() - 1);
            default -> ModEnUsLanguageProvider.humanize(path);
        };
    }
}
