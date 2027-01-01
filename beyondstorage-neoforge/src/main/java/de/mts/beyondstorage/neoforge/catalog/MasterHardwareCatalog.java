package de.mts.beyondstorage.neoforge.catalog;

import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.fabric.SwitchLinkCatalog;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * FML-free master registry combining all seven hardware catalog shards, overridden switch/router
 * recipes, cable recipes, effective {@link HardwareDefinition} construction, and switch link specs.
 */
public final class MasterHardwareCatalog {
    private static final String MOD_PREFIX = "beyondstorage:";

    private static final List<CatalogSkuSpec> ALL_SKUS;
    private static final Map<String, CatalogSkuSpec> BY_ID;
    private static final Map<CreativeTabId, List<CatalogSkuSpec>> BY_TAB;
    private static final List<CatalogRecipeSpec> OVERRIDDEN_SWITCH_ROUTER_RECIPES;
    private static final List<CatalogRecipeSpec> CABLE_RECIPES;
    private static final List<SwitchLinkCatalog.SwitchLinkSpec> ALL_SWITCH_LINK_SPECS;

    static {
        List<CatalogSkuSpec> combined = new ArrayList<>(620);
        combined.addAll(IntrixExonCpuShard.build());
        combined.addAll(AmdyneMbcCpuShard.build());
        combined.addAll(MainboardAndRiserShard.build());
        combined.addAll(RamAndCarrierShard.build());
        combined.addAll(GpuAcceleratorShard.build());
        combined.addAll(NicAndStorageCardShard.build());
        combined.addAll(NetworkingAndOpticsShard.build());
        combined.addAll(EnterpriseSwitchCatalogShard.build());
        ALL_SKUS = Collections.unmodifiableList(combined);

        Map<String, CatalogSkuSpec> byId = new LinkedHashMap<>(combined.size() * 2);
        Map<CreativeTabId, List<CatalogSkuSpec>> byTabMutable = new EnumMap<>(CreativeTabId.class);
        for (CreativeTabId tab : CreativeTabId.values()) {
            byTabMutable.put(tab, new ArrayList<>());
        }
        for (CatalogSkuSpec sku : ALL_SKUS) {
            CatalogSkuSpec prev = byId.put(sku.id(), sku);
            if (prev != null) {
                throw new IllegalStateException("Duplicate catalog SKU id: " + sku.id());
            }
            byTabMutable.get(sku.tab()).add(sku);
        }
        BY_ID = Collections.unmodifiableMap(byId);

        Comparator<CatalogSkuSpec> tabOrder = Comparator
                .comparingInt(CatalogSkuSpec::tabSortOrder)
                .thenComparing(CatalogSkuSpec::id);
        Map<CreativeTabId, List<CatalogSkuSpec>> byTabImmutable = new EnumMap<>(CreativeTabId.class);
        for (CreativeTabId tab : CreativeTabId.values()) {
            List<CatalogSkuSpec> list = byTabMutable.get(tab);
            list.sort(tabOrder);
            byTabImmutable.put(tab, Collections.unmodifiableList(list));
        }
        BY_TAB = Collections.unmodifiableMap(byTabImmutable);

        OVERRIDDEN_SWITCH_ROUTER_RECIPES = List.copyOf(NetworkingAndOpticsShard.existingSwitchAndRouterRecipes());
        CABLE_RECIPES = List.copyOf(NetworkingAndOpticsShard.cableRecipes());

        Map<String, SwitchLinkCatalog.SwitchLinkSpec> switchSpecs = new LinkedHashMap<>();
        for (SwitchLinkCatalog.SwitchLinkSpec existing : SwitchLinkCatalog.allSpecs()) {
            switchSpecs.put(existing.itemPath(), existing);
        }
        for (CatalogSkuSpec sku : ALL_SKUS) {
            CatalogSkuSpec.SwitchLinkMetadata meta = sku.switchLink();
            if (meta == null) {
                continue;
            }
            switchSpecs.putIfAbsent(sku.id(), new SwitchLinkCatalog.SwitchLinkSpec(
                    sku.id(),
                    meta.tier(),
                    meta.classB(),
                    meta.isL3Router(),
                    meta.linkClassMbps(),
                    meta.downlinkPorts(),
                    meta.uplinkPorts(),
                    meta.backplaneMbps(),
                    meta.l3ThroughputMbps(),
                    meta.brand(),
                    meta.rackUnits(),
                    meta.downlinkMedia(),
                    meta.downlinkMbps(),
                    meta.uplinkMedia(),
                    meta.uplinkMbps(),
                    meta.poeBudgetFePerTick()
            ));
        }
        ALL_SWITCH_LINK_SPECS = List.copyOf(switchSpecs.values());
        SwitchLinkCatalog.registerSpecs(ALL_SWITCH_LINK_SPECS);
    }

    private MasterHardwareCatalog() {
    }

    public static List<CatalogSkuSpec> allSkus() {
        return ALL_SKUS;
    }

    public static @Nullable CatalogSkuSpec findById(@Nullable String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        String key = id.startsWith(MOD_PREFIX) ? id.substring(MOD_PREFIX.length()) : id;
        return BY_ID.get(key);
    }

    public static List<CatalogSkuSpec> skusForTab(CreativeTabId tab) {
        Objects.requireNonNull(tab, "tab");
        return BY_TAB.getOrDefault(tab, List.of());
    }

    public static List<CatalogRecipeSpec> overriddenSwitchAndRouterRecipes() {
        return OVERRIDDEN_SWITCH_ROUTER_RECIPES;
    }

    public static List<CatalogRecipeSpec> cableRecipes() {
        return CABLE_RECIPES;
    }

    public static List<SwitchLinkCatalog.SwitchLinkSpec> allSwitchLinkSpecs() {
        return ALL_SWITCH_LINK_SPECS;
    }

    /**
     * Builds the effective {@link HardwareDefinition} for a catalog SKU, populating optional
     * {@code compatibility.riserProfile} from {@link CatalogSkuSpec#riserMeta()} and
     * {@code stats.nicPorts} / {@code stats.nicPortMbps} from {@link CatalogSkuSpec#nicMeta()}.
     */
    public static @Nullable HardwareDefinition buildEffectiveHardwareDef(CatalogSkuSpec sku) {
        Objects.requireNonNull(sku, "sku");
        HardwareDefinition def = sku.hardwareDef();
        if (def == null) {
            return null;
        }
        CatalogSkuSpec.RiserMetadata riser = sku.riserMeta();
        CatalogSkuSpec.NicMetadata nic = sku.nicMeta();
        if (riser == null && nic == null) {
            return def;
        }

        HardwareDefinition.Compatibility compat = def.compatibility();
        if (riser != null) {
            compat = new HardwareDefinition.Compatibility(
                    compat.minChassisU(),
                    compat.requiredChassisTag(),
                    compat.chassisTag(),
                    compat.socketId(),
                    compat.socketIds(),
                    compat.memoryType(),
                    compat.slotType(),
                    compat.slotWidth(),
                    compat.maxPerServer(),
                    compat.maxGpus(),
                    compat.lanesRequired(),
                    compat.requiresStorageController(),
                    compat.memoryTypes(),
                    compat.allowedFrontModules(),
                    compat.formFactor(),
                    compat.storageInterface(),
                    compat.pulloutCapable(),
                    Optional.of(riser.riserProfileId())
            );
        }

        HardwareDefinition.Stats stats = def.stats();
        if (nic != null) {
            stats = new HardwareDefinition.Stats(
                    stats.heightU(),
                    stats.cores(),
                    stats.clockMhz(),
                    stats.highClock(),
                    stats.ramMb(),
                    stats.gpuBatchFactor(),
                    stats.gpuGcuPerSec(),
                    stats.gpuMaxNodes(),
                    stats.driveKind(),
                    stats.driveCapacity(),
                    stats.portsProvided(),
                    stats.bandwidthPerTick(),
                    stats.coolingCapacityHu(),
                    stats.energyCapacityFe(),
                    stats.energyIoPerTick(),
                    stats.chunkRadius(),
                    stats.extractorMbPerSec(),
                    stats.fePerTick(),
                    stats.idleHeatHu(),
                    stats.loadHeatHu(),
                    stats.driveBandwidthPerTick(),
                    stats.fanCoolingHu(),
                    stats.creativePower(),
                    nic.nicPorts(),
                    nic.nicPortMbps()
            );
        }

        return new HardwareDefinition(
                def.item(),
                def.category(),
                compat,
                def.slots(),
                def.synergy(),
                def.modifiers(),
                stats
        );
    }

    /**
     * Validates structural integrity of all catalog shards, icon seeds, and recipe multisets.
     */
    public static void validateSelf() {
        if (ALL_SKUS.isEmpty()) {
            throw new IllegalStateException("MasterHardwareCatalog is empty");
        }
        Set<String> ids = new HashSet<>(ALL_SKUS.size() * 2);
        Set<Integer> seeds = new HashSet<>(ALL_SKUS.size() * 2);
        Map<String, String> recipeMultisets = new LinkedHashMap<>();

        for (CatalogSkuSpec sku : ALL_SKUS) {
            if (!ids.add(sku.id())) {
                throw new IllegalStateException("Duplicate SKU id: " + sku.id());
            }
            if (!seeds.add(sku.iconStyle().variantSeed())) {
                throw new IllegalStateException("Duplicate icon variantSeed "
                        + sku.iconStyle().variantSeed() + " on SKU " + sku.id());
            }
            assertNoEmojis(sku.id(), sku.enName());
            assertNoEmojis(sku.id(), sku.deName());
            checkRecipe(sku.recipe(), recipeMultisets);
        }
        for (CatalogRecipeSpec recipe : OVERRIDDEN_SWITCH_ROUTER_RECIPES) {
            checkRecipe(recipe, recipeMultisets);
        }
        for (CatalogRecipeSpec recipe : CABLE_RECIPES) {
            checkRecipe(recipe, recipeMultisets);
        }
    }

    private static void checkRecipe(CatalogRecipeSpec recipe, Map<String, String> seen) {
        if (recipe.totalSlots() > 9) {
            throw new IllegalStateException("Recipe exceeds 9 slots: " + recipe.outputItemId());
        }
        String key = recipe.canonicalMultisetKey();
        String existing = seen.put(key, recipe.outputItemId());
        if (existing != null) {
            throw new IllegalStateException("Duplicate recipe multiset '" + key + "' between "
                    + existing + " and " + recipe.outputItemId());
        }
    }

    private static void assertNoEmojis(String id, String text) {
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            if (Character.isSupplementaryCodePoint(cp)) {
                throw new IllegalStateException("Supplementary/emoji codepoint in label for " + id + ": " + text);
            }
            i += Character.charCount(cp);
        }
    }
}
