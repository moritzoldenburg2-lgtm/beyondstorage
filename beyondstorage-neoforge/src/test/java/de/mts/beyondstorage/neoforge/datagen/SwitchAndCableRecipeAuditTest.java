package de.mts.beyondstorage.neoforge.datagen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.mts.beyondstorage.neoforge.catalog.CatalogSkuSpec;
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
 * Headless FML-free QA audit covering all 136 switches/routers (13 legacy + 123 catalog),
 * all 7 fantasy networking brands, T1-T6 CPU/RAM recipe tags, all 9 cables, 6 switch ASICs,
 * 6 transceivers, 3 cable raw materials, 10 riser cages, and all 618 expanded catalog SKU recipes.
 */
class SwitchAndCableRecipeAuditTest {
    private static final Path GENERATED_ROOT = Path.of("src/generated/resources");
    private static final Path RECIPE_DIR = GENERATED_ROOT.resolve("data/beyondstorage/recipe");
    private static final Path HW_DIR = GENERATED_ROOT.resolve("data/beyondstorage/beyondstorage/hardware");
    private static final Path ITEM_TAGS_DIR = GENERATED_ROOT.resolve("data/beyondstorage/tags/item");

    private static final List<String> LEGACY_SWITCH_AND_ROUTERS = List.of(
            "switch_a_t1", "switch_a_t2", "switch_a_t3", "switch_a_t4", "switch_a_t5", "switch_a_t6",
            "switch_b_t1", "switch_b_t2", "switch_b_t3", "switch_b_t4", "switch_b_t5", "switch_b_t6",
            "router_module"
    );

    private static final Set<SwitchLinkCatalog.SwitchBrand> EXPECTED_FANTASY_BRANDS = Set.of(
            SwitchLinkCatalog.SwitchBrand.NETVEAR,
            SwitchLinkCatalog.SwitchBrand.UNIFLUX,
            SwitchLinkCatalog.SwitchBrand.ARUBIX,
            SwitchLinkCatalog.SwitchBrand.HPEON,
            SwitchLinkCatalog.SwitchBrand.CISCORE,
            SwitchLinkCatalog.SwitchBrand.ARISTIX,
            SwitchLinkCatalog.SwitchBrand.JUNIPEX
    );

    private static final List<String> ALL_CABLES = List.of(
            "cat_6a_10g", "cat_7_25g", "dac_100g", "fiber_om4_100g",
            "fiber_os2_100g", "mpo_400g", "osfp_800g",
            "power_cable_230v", "power_cable_48v_dc"
    );

    private static final List<String> ALL_SWITCH_ASICS = List.of(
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

    private static final List<String> ALL_CABLE_RAW_MATERIALS = List.of(
            "shielded_copper_pair",
            "optical_fiber_strand",
            "optical_fiber_ribbon"
    );

    private static final List<String> ALL_RISER_CAGES = List.of(
            "riser_1u_butterfly_2lp",
            "riser_1u_butterfly_3lp",
            "riser_2u_balanced",
            "riser_2u_dual_gpu",
            "riser_2u_octa_lp",
            "riser_2u_quad_io",
            "riser_2u_storage_nvme",
            "riser_4u_max_io",
            "riser_4u_octa_gpu",
            "riser_4u_quad_gpu"
    );

    private static JsonObject readJson(Path path) throws IOException {
        return JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static Map<String, Integer> extractIngredients(JsonObject recipeJson) {
        Map<String, Integer> counts = new HashMap<>();
        String type = recipeJson.get("type").getAsString();
        if ("minecraft:crafting_shapeless".equals(type)) {
            JsonArray ingredients = recipeJson.getAsJsonArray("ingredients");
            assertNotNull(ingredients, "Shapeless recipe missing ingredients array");
            assertFalse(ingredients.isEmpty(), "Shapeless recipe must have at least 1 ingredient");
            for (JsonElement el : ingredients) {
                counts.merge(el.getAsString(), 1, Integer::sum);
            }
        } else if ("minecraft:crafting_shaped".equals(type)) {
            JsonObject keyObj = recipeJson.getAsJsonObject("key");
            JsonArray pattern = recipeJson.getAsJsonArray("pattern");
            for (JsonElement rowEl : pattern) {
                String row = rowEl.getAsString();
                for (int i = 0; i < row.length(); i++) {
                    char ch = row.charAt(i);
                    if (ch == ' ') {
                        continue;
                    }
                    String key = String.valueOf(ch);
                    assertTrue(keyObj.has(key), "Shaped recipe missing key '" + key + "'");
                    counts.merge(keyObj.get(key).getAsString(), 1, Integer::sum);
                }
            }
        } else {
            fail("Unexpected crafting recipe type: " + type);
        }
        return counts;
    }

    private static String expectedRamTagForTier(int tier) {
        return switch (tier) {
            case 1 -> "#beyondstorage:ram/ddr3";
            case 2, 3 -> "#beyondstorage:ram/ddr4";
            case 4, 5, 6 -> "#beyondstorage:ram/ddr5";
            default -> throw new IllegalArgumentException("Unexpected switch/router tier: " + tier);
        };
    }

    private static int resolveTier(String id, Map<String, SwitchLinkCatalog.SwitchLinkSpec> specsByPath) {
        if ("router_module".equals(id)) {
            return 4;
        }
        SwitchLinkCatalog.SwitchLinkSpec spec = specsByPath.get(id);
        assertNotNull(spec, "MasterHardwareCatalog.allSwitchLinkSpecs() must include switch/router: " + id);
        int tier = spec.tier();
        assertTrue(tier >= 1 && tier <= 6, "Invalid tier " + tier + " for " + id);
        return tier;
    }

    @Test
    void all136SwitchesAndRoutersHaveValidTierTaggedRecipes() throws IOException {
        List<String> switchAndRouterIds = new ArrayList<>();
        Set<String> newIds = new TreeSet<>();
        try (Stream<Path> stream = Files.list(HW_DIR)) {
            for (Path hwFile : stream.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                JsonObject hw = readJson(hwFile);
                String cat = hw.get("category").getAsString();
                if ("switch".equals(cat) || "router".equals(cat)) {
                    String id = hwFile.getFileName().toString().replace(".json", "");
                    switchAndRouterIds.add(id);
                    if (!LEGACY_SWITCH_AND_ROUTERS.contains(id)) {
                        newIds.add(id);
                    }
                }
            }
        }

        assertEquals(136, switchAndRouterIds.size(), "Expected exactly 136 switches and core routers in hardware datapack");
        assertEquals(123, newIds.size(), "Expected exactly 123 catalog switch/router modules beyond the 13 legacy ones");
        for (String legacy : LEGACY_SWITCH_AND_ROUTERS) {
            assertTrue(switchAndRouterIds.contains(legacy), "Missing legacy switch/router hardware def: " + legacy);
        }
        for (String newId : newIds) {
            assertTrue(newId.startsWith("switch_acc_")
                            || newId.startsWith("switch_leaf_")
                            || newId.startsWith("switch_spine_")
                            || newId.startsWith("router_core_")
                            || newId.startsWith("sw_")
                            || newId.startsWith("rtr_"),
                    "Unexpected new switch/router id prefix: " + newId);
        }

        Map<String, SwitchLinkCatalog.SwitchLinkSpec> specsByPath = new HashMap<>();
        Set<SwitchLinkCatalog.SwitchBrand> seenBrands = new HashSet<>();
        int mixedMediaOrSpeedSwitches = 0;
        int eightUCount = 0;
        for (SwitchLinkCatalog.SwitchLinkSpec spec : MasterHardwareCatalog.allSwitchLinkSpecs()) {
            specsByPath.put(spec.itemPath(), spec);
            seenBrands.add(spec.brand());
            if (!spec.isL3Router() && spec.uplinkPorts() > 0) {
                if (spec.brand() != SwitchLinkCatalog.SwitchBrand.LEGACY) {
                    assertTrue(spec.uplinkMbps() > spec.downlinkMbps() || spec.uplinkMedia() != spec.downlinkMedia(),
                            "Catalog switch " + spec.itemPath() + " has identical downlink/uplink speed and media ("
                                    + spec.downlinkMbps() + " Mbps " + spec.downlinkMedia() + ")");
                }
                if (spec.downlinkMedia() != spec.uplinkMedia() || spec.downlinkMbps() != spec.uplinkMbps()) {
                    mixedMediaOrSpeedSwitches++;
                }
            }
            if (spec.rackUnits() == 8) {
                eightUCount++;
            }
        }
        assertEquals(136, specsByPath.size(), "Expected exactly 136 switch/router specs in MasterHardwareCatalog");
        for (SwitchLinkCatalog.SwitchBrand expectedBrand : EXPECTED_FANTASY_BRANDS) {
            assertTrue(seenBrands.contains(expectedBrand),
                    "Missing fantasy networking brand in MasterHardwareCatalog: " + expectedBrand);
        }
        assertTrue(mixedMediaOrSpeedSwitches >= 30,
                "Expected realistic switches with mixed downlink/uplink media or speed, found " + mixedMediaOrSpeedSwitches);
        assertTrue(eightUCount >= 4, "Expected 8U core chassis routers in catalog, found " + eightUCount);

        for (String id : switchAndRouterIds) {
            Path recipePath = RECIPE_DIR.resolve(id + ".json");
            assertTrue(Files.isRegularFile(recipePath), "Missing recipe JSON for switch/router: " + id);
            JsonObject recipe = readJson(recipePath);
            JsonObject result = recipe.getAsJsonObject("result");
            assertNotNull(result, "Recipe missing result object: " + id);
            assertEquals("beyondstorage:" + id, result.get("id").getAsString(), "Recipe result id mismatch for " + id);

            JsonObject hw = readJson(HW_DIR.resolve(id + ".json"));
            int heightU = hw.getAsJsonObject("stats").get("height_u").getAsInt();
            assertTrue(heightU == 1 || heightU == 2 || heightU == 4 || heightU == 8,
                    "Expected switch/router height 1U, 2U, 4U, or 8U for " + id + ", got " + heightU);

            int tier = resolveTier(id, specsByPath);
            String expectedCpuTag = "#beyondstorage:cpus/tier_" + tier;
            String expectedRamTag = expectedRamTagForTier(tier);
            String expectedAsic = "beyondstorage:switch_asic_t" + tier;

            Map<String, Integer> ingredients = extractIngredients(recipe);

            assertTrue(ingredients.getOrDefault(expectedCpuTag, 0) >= 1,
                    () -> id + " (T" + tier + ") must reference CPU tag " + expectedCpuTag + ", got " + ingredients);
            int ramCount = ingredients.getOrDefault(expectedRamTag, 0);
            int minRam = (id.startsWith("router_") || id.startsWith("rtr_") || tier == 6) ? 2 : 1;
            assertTrue(ramCount >= minRam,
                    () -> id + " (T" + tier + ") must reference >= " + minRam + "x " + expectedRamTag
                            + ", found " + ramCount + " in " + ingredients);
            assertTrue(ingredients.getOrDefault(expectedAsic, 0) >= 1,
                    () -> id + " (T" + tier + ") must reference " + expectedAsic + ", got " + ingredients);
            if (heightU == 8) {
                assertTrue(ingredients.getOrDefault("beyondstorage:chassis_4u", 0) >= 2,
                        () -> id + " (8U) must reference >= 2x beyondstorage:chassis_4u, got " + ingredients);
            } else {
                String expectedChassis = "beyondstorage:chassis_" + heightU + "u";
                assertTrue(ingredients.getOrDefault(expectedChassis, 0) >= 1,
                        () -> id + " (" + heightU + "U) must reference " + expectedChassis + ", got " + ingredients);
            }

            // Ensure no mismatched CPU tier tags or mismatched ASIC tiers slipped in.
            for (int otherTier = 1; otherTier <= 6; otherTier++) {
                if (otherTier == tier) {
                    continue;
                }
                assertFalse(ingredients.containsKey("#beyondstorage:cpus/tier_" + otherTier),
                        id + " must not mix CPU tier tag T" + otherTier);
                assertFalse(ingredients.containsKey("beyondstorage:switch_asic_t" + otherTier),
                        id + " must not mix switch ASIC tier T" + otherTier);
            }
        }
    }

    @Test
    void generatedCpuAndRamTagsAreNonEmptyDisjointAndMatchCatalogCounts() throws IOException {
        Set<String> seenCpus = new HashSet<>();
        int totalCpus = 0;
        for (int tier = 1; tier <= 6; tier++) {
            Path tagPath = ITEM_TAGS_DIR.resolve("cpus/tier_" + tier + ".json");
            assertTrue(Files.isRegularFile(tagPath), "Missing CPU tier tag: " + tagPath);
            JsonObject tagJson = readJson(tagPath);
            JsonArray values = tagJson.getAsJsonArray("values");
            assertNotNull(values, "CPU tier tag missing values: " + tagPath);
            assertFalse(values.isEmpty(), "CPU tier tag must be non-empty: " + tagPath);
            for (JsonElement el : values) {
                String itemId = el.getAsString();
                assertTrue(seenCpus.add(itemId), "Duplicate CPU across tier tags: " + itemId);
                totalCpus++;
            }
        }
        assertEquals(190, totalCpus, "Expected exactly 190 CPUs across cpus/tier_1..6 tags");

        Set<String> seenRams = new HashSet<>();
        int totalRams = 0;
        for (int gen = 1; gen <= 5; gen++) {
            Path tagPath = ITEM_TAGS_DIR.resolve("ram/ddr" + gen + ".json");
            assertTrue(Files.isRegularFile(tagPath), "Missing RAM DDR tag: " + tagPath);
            JsonObject tagJson = readJson(tagPath);
            JsonArray values = tagJson.getAsJsonArray("values");
            assertNotNull(values, "RAM DDR tag missing values: " + tagPath);
            assertFalse(values.isEmpty(), "RAM DDR tag must be non-empty: " + tagPath);
            for (JsonElement el : values) {
                String itemId = el.getAsString();
                assertTrue(seenRams.add(itemId), "Duplicate RAM across ddr tags: " + itemId);
                totalRams++;
            }
        }
        assertEquals(61, totalRams, "Expected exactly 61 RAM modules across ram/ddr1..5 tags");
    }

    @Test
    void allCablesAsicsTransceiversRawMaterialsRisersAnd618CatalogSkusHaveValidRecipes() throws IOException {
        assertEquals(9, ALL_CABLES.size());
        for (String cableId : ALL_CABLES) {
            Path recipePath = RECIPE_DIR.resolve(cableId + ".json");
            assertTrue(Files.isRegularFile(recipePath), "Missing cable recipe JSON: " + cableId);
            JsonObject recipe = readJson(recipePath);
            JsonObject result = recipe.getAsJsonObject("result");
            assertEquals("beyondstorage:" + cableId, result.get("id").getAsString(),
                    "Cable recipe output mismatch for " + cableId);
            int count = result.has("count") ? result.get("count").getAsInt() : 1;
            assertTrue(count >= 8 && count <= 16,
                    "Cable recipe output count for " + cableId + " must be in [8, 16], got " + count);
            extractIngredients(recipe);
        }

        assertEquals(6, ALL_SWITCH_ASICS.size());
        assertEquals(6, ALL_TRANSCEIVERS.size());
        assertEquals(3, ALL_CABLE_RAW_MATERIALS.size());
        assertEquals(10, ALL_RISER_CAGES.size());

        List<String> requiredComponents = new ArrayList<>();
        requiredComponents.addAll(ALL_SWITCH_ASICS);
        requiredComponents.addAll(ALL_TRANSCEIVERS);
        requiredComponents.addAll(ALL_CABLE_RAW_MATERIALS);
        requiredComponents.addAll(ALL_RISER_CAGES);

        for (String id : requiredComponents) {
            Path recipePath = RECIPE_DIR.resolve(id + ".json");
            assertTrue(Files.isRegularFile(recipePath), "Missing required recipe JSON: " + id);
            JsonObject recipe = readJson(recipePath);
            JsonObject result = recipe.getAsJsonObject("result");
            assertEquals("beyondstorage:" + id, result.get("id").getAsString(),
                    "Recipe output mismatch for " + id);
            extractIngredients(recipe);
        }

        MasterHardwareCatalog.validateSelf();
        List<CatalogSkuSpec> allSkus = MasterHardwareCatalog.allSkus();
        assertEquals(618, allSkus.size(), "Expected exactly 618 expanded catalog SKUs");

        for (CatalogSkuSpec sku : allSkus) {
            Path recipePath = RECIPE_DIR.resolve(sku.id() + ".json");
            assertTrue(Files.isRegularFile(recipePath), "Missing catalog SKU recipe JSON: " + sku.id());
            JsonObject recipe = readJson(recipePath);
            JsonObject result = recipe.getAsJsonObject("result");
            assertEquals("beyondstorage:" + sku.id(), result.get("id").getAsString(),
                    "Catalog SKU recipe output mismatch for " + sku.id());
            extractIngredients(recipe);
        }
    }
}
