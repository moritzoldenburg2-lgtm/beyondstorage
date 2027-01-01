package de.mts.beyondstorage.neoforge.datagen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.mts.beyondstorage.neoforge.catalog.CreativeTabCatalog;
import de.mts.beyondstorage.neoforge.catalog.CreativeTabId;
import de.mts.beyondstorage.neoforge.catalog.MasterHardwareCatalog;
import de.mts.beyondstorage.neoforge.fabric.SwitchLinkCatalog;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Headless FML-free QA audit ensuring 100% Creative Tab coverage across all 743 generated
 * client item definitions, exact category exclusivity against all 641 hardware definitions,
 * monotonic CPU tier sorting, and emoji-free EN/DE tab translations.
 */
class CreativeTabCoverageAuditTest {
    private static final Path GENERATED_ROOT = Path.of("src/generated/resources");
    private static final Path ITEMS_DIR = GENERATED_ROOT.resolve("assets/beyondstorage/items");
    private static final Path HW_DIR = GENERATED_ROOT.resolve("data/beyondstorage/beyondstorage/hardware");
    private static final Path ITEM_TAGS_DIR = GENERATED_ROOT.resolve("data/beyondstorage/tags/item");
    private static final Path LANG_DIR = GENERATED_ROOT.resolve("assets/beyondstorage/lang");

    private static final Set<String> EXPECTED_TAB_IDS = Set.of(
            "infrastructure", "cpus", "mainboards", "memory_storage", "pcie_expansion", "networking"
    );

    private static final Set<String> BACKPLANE_BOARD_IDS = Set.of(
            "board_blade_backplane", "board_storage_backplane"
    );

    private static final List<String> ALL_CABLES = List.of(
            "cat_6a_10g", "cat_7_25g", "dac_100g", "fiber_om4_100g",
            "fiber_os2_100g", "mpo_400g", "osfp_800g",
            "power_cable_230v", "power_cable_48v_dc"
    );

    private static final List<String> ALL_ASICS = List.of(
            "switch_asic_t1", "switch_asic_t2", "switch_asic_t3",
            "switch_asic_t4", "switch_asic_t5", "switch_asic_t6"
    );

    private static final List<String> ALL_TRANSCEIVERS = List.of(
            "transceiver_sfp_1g",
            "transceiver_sfp_plus_10g",
            "transceiver_sfp28_25g",
            "transceiver_qsfp28_100g",
            "transceiver_qsfp_dd_400g",
            "transceiver_osfp_800g"
    );

    private static JsonObject readJson(Path path) throws IOException {
        return JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static void assertNoEmojis(String label, String text) {
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            if (Character.isSupplementaryCodePoint(cp)) {
                fail("Supplementary/emoji codepoint U+" + Integer.toHexString(cp) + " in " + label + ": " + text);
            }
            i += Character.charCount(cp);
        }
    }

    private static Set<String> listGeneratedItemIds() throws IOException {
        Set<String> ids = new TreeSet<>();
        try (Stream<Path> stream = Files.list(ITEMS_DIR)) {
            for (Path p : stream.filter(Files::isRegularFile).filter(f -> f.toString().endsWith(".json")).toList()) {
                ids.add(p.getFileName().toString().replace(".json", ""));
            }
        }
        return ids;
    }

    @Test
    void exactlySixNonEmptyTabsWithEmojiFreeTranslations() throws IOException {
        CreativeTabId[] tabs = CreativeTabId.values();
        assertEquals(6, tabs.length, "Expected exactly 6 Creative Tabs");

        Set<String> actualIds = new HashSet<>();
        JsonObject enUs = readJson(LANG_DIR.resolve("en_us.json"));
        JsonObject deDe = readJson(LANG_DIR.resolve("de_de.json"));

        for (CreativeTabId tab : tabs) {
            actualIds.add(tab.id());
            List<String> items = CreativeTabCatalog.itemsForTab(tab);
            assertFalse(items.isEmpty(), "Creative Tab must not be empty: " + tab);

            String key = "itemGroup.beyondstorage." + tab.id();
            assertEquals(key, tab.translationKey(), "translationKey mismatch for " + tab);
            assertTrue(enUs.has(key) && !enUs.get(key).getAsString().isBlank(), "Missing en_us key: " + key);
            assertTrue(deDe.has(key) && !deDe.get(key).getAsString().isBlank(), "Missing de_de key: " + key);
            assertNoEmojis("en_us:" + key, enUs.get(key).getAsString());
            assertNoEmojis("de_de:" + key, deDe.get(key).getAsString());
        }
        assertEquals(EXPECTED_TAB_IDS, actualIds, "Creative Tab id set mismatch");
    }

    @Test
    void creativeTabCatalogCovers100PercentOfGeneratedItemsWithZeroDuplicates() throws IOException {
        Set<String> generatedItems = listGeneratedItemIds();
        assertEquals(843, generatedItems.size(), "Expected exactly 843 generated client item definitions");

        Map<String, CreativeTabId> assigned = new HashMap<>();
        List<String> duplicates = new ArrayList<>();
        List<String> unknown = new ArrayList<>();

        for (CreativeTabId tab : CreativeTabId.values()) {
            Set<String> seenInTab = new HashSet<>();
            for (String itemId : CreativeTabCatalog.itemsForTab(tab)) {
                if (!seenInTab.add(itemId)) {
                    duplicates.add("Duplicate within tab " + tab + ": " + itemId);
                }
                CreativeTabId prev = assigned.put(itemId, tab);
                if (prev != null && prev != tab) {
                    duplicates.add("Item '" + itemId + "' assigned to both " + prev + " and " + tab);
                }
                if (!generatedItems.contains(itemId)) {
                    unknown.add(tab + ":" + itemId);
                }
                assertEquals(tab, CreativeTabCatalog.tabForItem(itemId),
                        "CreativeTabCatalog.tabForItem mismatch for " + itemId);
            }
        }

        List<String> missing = generatedItems.stream()
                .filter(id -> !assigned.containsKey(id))
                .toList();

        assertTrue(duplicates.isEmpty(), () -> "Creative tab duplicates found:\n" + String.join("\n", duplicates));
        assertTrue(unknown.isEmpty(), () -> "Creative tab references unknown items:\n" + String.join("\n", unknown));
        assertTrue(missing.isEmpty(), () -> "Generated items missing from Creative tabs:\n" + String.join("\n", missing));
        assertEquals(843, assigned.size(), "Expected exactly 843 uniquely assigned items across all 6 tabs");
    }

    @Test
    void hardwareCategoriesAreStrictlyAssignedToExpectedTabsAndCpusAreSortedByTier() throws IOException {
        Map<String, JsonObject> hwDefs = new HashMap<>();
        try (Stream<Path> stream = Files.list(HW_DIR)) {
            for (Path p : stream.filter(Files::isRegularFile).filter(f -> f.toString().endsWith(".json")).toList()) {
                hwDefs.put(p.getFileName().toString().replace(".json", ""), readJson(p));
            }
        }
        assertEquals(741, hwDefs.size(), "Expected exactly 741 generated hardware definitions");

        // Load CPU tier mapping from generated tags cpus/tier_1..6.json
        Map<String, Integer> cpuTierMap = new HashMap<>();
        for (int tier = 1; tier <= 6; tier++) {
            JsonObject tagJson = readJson(ITEM_TAGS_DIR.resolve("cpus/tier_" + tier + ".json"));
            JsonArray values = tagJson.getAsJsonArray("values");
            for (JsonElement el : values) {
                String raw = el.getAsString();
                String id = raw.startsWith("beyondstorage:") ? raw.substring("beyondstorage:".length()) : raw;
                cpuTierMap.put(id, tier);
            }
        }

        int cpuCount = 0;
        int mainboardCount = 0;
        int memStorageCount = 0;
        int switchRouterCount = 0;

        for (Map.Entry<String, JsonObject> entry : hwDefs.entrySet()) {
            String id = entry.getKey();
            JsonObject def = entry.getValue();
            String category = def.get("category").getAsString();
            JsonObject stats = def.getAsJsonObject("stats");
            JsonObject modifiers = def.getAsJsonObject("modifiers");
            CreativeTabId tab = CreativeTabCatalog.tabForItem(id);
            assertNotNull(tab, "Hardware item missing from CreativeTabCatalog: " + id);

            if ("cpu".equals(category)) {
                assertEquals(CreativeTabId.CPUS, tab, "CPU must be in CPUS tab: " + id);
                cpuCount++;
            } else if ("board".equals(category) && !BACKPLANE_BOARD_IDS.contains(id)) {
                assertEquals(CreativeTabId.MAINBOARDS, tab, "Mainboard must be in MAINBOARDS tab: " + id);
                mainboardCount++;
            } else if ("ram".equals(category)
                    || "drive".equals(category)
                    || id.startsWith("card_nvme_carrier_")
                    || id.startsWith("nvme_carrier_")) {
                assertEquals(CreativeTabId.MEMORY_STORAGE, tab,
                        "RAM/drive/NVMe carrier must be in MEMORY_STORAGE tab: " + id);
                memStorageCount++;
            } else if ("gpu".equals(category)) {
                assertEquals(CreativeTabId.PCIE_EXPANSION, tab, "GPU must be in PCIE_EXPANSION tab: " + id);
            } else if ("switch".equals(category) || "router".equals(category)) {
                assertEquals(CreativeTabId.NETWORKING, tab, "Switch/router must be in NETWORKING tab: " + id);
                switchRouterCount++;
            }

            if (stats != null && stats.has("nic_ports") && stats.get("nic_ports").getAsInt() > 0) {
                assertEquals(CreativeTabId.PCIE_EXPANSION, tab, "NIC must be in PCIE_EXPANSION tab: " + id);
            }

            boolean isHba = modifiers != null
                    && ((modifiers.has("add_sata_ports") && modifiers.get("add_sata_ports").getAsInt() > 0)
                    || (modifiers.has("add_sas_ports") && modifiers.get("add_sas_ports").getAsInt() > 0));
            boolean isExpander = "expansion_card".equals(category) && id.contains("expander");
            if (isHba || isExpander) {
                assertEquals(CreativeTabId.PCIE_EXPANSION, tab,
                        "Storage HBA / expander must be in PCIE_EXPANSION tab: " + id);
            }
        }

        // Verify exact totals and strict tab exclusivity for CPUS, MAINBOARDS, MEMORY_STORAGE, NETWORKING
        assertEquals(190, cpuCount, "Expected exactly 190 CPUs");
        assertEquals(190, CreativeTabCatalog.itemsForTab(CreativeTabId.CPUS).size(),
                "CPUS tab must contain ONLY the 190 CPUs");

        assertEquals(72, mainboardCount, "Expected exactly 72 CPU mainboards");
        assertEquals(72, CreativeTabCatalog.itemsForTab(CreativeTabId.MAINBOARDS).size(),
                "MAINBOARDS tab must contain ONLY the 72 CPU mainboards");

        assertEquals(109, memStorageCount, "Expected exactly 109 RAM + drive + NVMe carrier items");
        assertEquals(109, CreativeTabCatalog.itemsForTab(CreativeTabId.MEMORY_STORAGE).size(),
                "MEMORY_STORAGE tab must contain ONLY the 109 RAM/drive/carrier items");

        assertEquals(136, switchRouterCount, "Expected exactly 136 switch/router items");
        List<String> networkingItems = CreativeTabCatalog.itemsForTab(CreativeTabId.NETWORKING);
        assertEquals(180, networkingItems.size(), "Expected exactly 180 items in NETWORKING tab");

        // Verify monotonic ordering inside Group 1 (120 switches by maxPortMbps) and Group 2 (16 routers by rackUnits).
        MasterHardwareCatalog.allSwitchLinkSpecs();
        int switchGroupCount = 0;
        int routerGroupCount = 0;
        int prevSwitchMbps = 0;
        int prevRouterU = 0;
        int lastGroup = 0;
        for (String netId : networkingItems) {
            JsonObject def = hwDefs.get(netId);
            String cat = (def != null) ? def.get("category").getAsString() : "";
            int group;
            if ("switch".equals(cat)) {
                group = 1;
            } else if ("router".equals(cat)) {
                group = 2;
            } else {
                group = (lastGroup >= 1) ? 3 : 0;
            }
            assertTrue(group >= lastGroup,
                    "NETWORKING tab groups must be ordered 0->1(switches)->2(routers)->3: saw group "
                            + group + " after " + lastGroup + " at " + netId);
            lastGroup = group;

            if (group == 1) {
                SwitchLinkCatalog.SwitchLinkSpec spec = SwitchLinkCatalog.lookup(netId);
                assertNotNull(spec, "Missing SwitchLinkSpec for switch in NETWORKING tab: " + netId);
                assertFalse(spec.isL3Router(), "Expected switch, got router: " + netId);
                assertTrue(spec.primaryPortMbps() >= prevSwitchMbps,
                        "Switches in Group 1 must be monotonically ordered by primaryPortMbps: "
                                + netId + " (" + spec.primaryPortMbps() + ") after " + prevSwitchMbps);
                prevSwitchMbps = spec.primaryPortMbps();
                switchGroupCount++;
            } else if (group == 2) {
                SwitchLinkCatalog.SwitchLinkSpec spec = SwitchLinkCatalog.lookup(netId);
                assertNotNull(spec, "Missing SwitchLinkSpec for router in NETWORKING tab: " + netId);
                assertTrue(spec.isL3Router(), "Expected router, got switch: " + netId);
                assertTrue(spec.rackUnits() >= prevRouterU,
                        "Routers in Group 2 must be monotonically ordered by rackUnits: "
                                + netId + " (" + spec.rackUnits() + "U) after " + prevRouterU + "U");
                prevRouterU = spec.rackUnits();
                routerGroupCount++;
            }
        }
        assertEquals(120, switchGroupCount, "Expected exactly 120 switches in NETWORKING Group 1");
        assertEquals(16, routerGroupCount, "Expected exactly 16 routers in NETWORKING Group 2");

        assertEquals(CreativeTabId.NETWORKING, CreativeTabCatalog.tabForItem("cable_tray"));
        for (String netItem : List.of(
                "ap_wifi6_1g",
                "ap_wifi7_10g",
                "ap_enterprise_25g",
                "network_patch_tool",
                "wireless_network_terminal"
        )) {
            assertEquals(CreativeTabId.NETWORKING, CreativeTabCatalog.tabForItem(netItem),
                    "Phase 6 networking item must be in NETWORKING tab: " + netItem);
        }
        for (String cable : ALL_CABLES) {
            assertEquals(CreativeTabId.NETWORKING, CreativeTabCatalog.tabForItem(cable),
                    "Cable must be in NETWORKING tab: " + cable);
        }
        for (String asic : ALL_ASICS) {
            assertEquals(CreativeTabId.NETWORKING, CreativeTabCatalog.tabForItem(asic),
                    "ASIC must be in NETWORKING tab: " + asic);
        }
        for (String transceiver : ALL_TRANSCEIVERS) {
            assertEquals(CreativeTabId.NETWORKING, CreativeTabCatalog.tabForItem(transceiver),
                    "Transceiver must be in NETWORKING tab: " + transceiver);
        }

        // Verify monotonic T1 -> T6 ordering in CPUS tab per generated cpus/tier_1..6.json tags
        int prevTier = 1;
        for (String cpuId : CreativeTabCatalog.itemsForTab(CreativeTabId.CPUS)) {
            Integer tier = cpuTierMap.get(cpuId);
            assertNotNull(tier, "CPU in CPUS tab missing from cpus/tier_1..6 tags: " + cpuId);
            assertTrue(tier >= prevTier,
                    "CPUS tab not monotonically sorted by tier: " + cpuId + " (T" + tier + ") after T" + prevTier);
            prevTier = tier;
        }
        assertEquals(6, prevTier, "Expected CPUS tab to end on tier 6");
    }
}
