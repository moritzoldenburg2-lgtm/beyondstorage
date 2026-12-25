package de.mts.beyondstorage.neoforge.runtime;

import com.google.gson.JsonParser;
import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.network.BandwidthPool;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKeyInterner;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import de.mts.beyondstorage.neoforge.component.GateConfigComponent;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GateFilterAndPriorityTest {
    private static final Identifier IRON = Identifier.withDefaultNamespace("iron_ingot");
    private static final Identifier GOLD = Identifier.withDefaultNamespace("gold_ingot");
    private static final Identifier WATER = Identifier.withDefaultNamespace("water");
    private static final Identifier DIAMOND_SWORD = Identifier.withDefaultNamespace("diamond_sword");

    @Test
    void importerAllowsAllWhenEmptyAndFiltersWhenConfigured() {
        assertTrue(GateFilterMatcher.matchesImporter(List.of(), IRON));
        assertTrue(GateFilterMatcher.matchesImporter(null, WATER));

        List<Identifier> filters = List.of(IRON, WATER);
        assertTrue(GateFilterMatcher.matchesImporter(filters, IRON));
        assertTrue(GateFilterMatcher.matchesImporter(filters, WATER));
        assertFalse(GateFilterMatcher.matchesImporter(filters, GOLD));

        assertFalse(GateFilterMatcher.matchesImporter(GateConfigComponent.FILTER_MODE_BLACKLIST, List.of(IRON), IRON));
        assertTrue(GateFilterMatcher.matchesImporter(GateConfigComponent.FILTER_MODE_BLACKLIST, List.of(IRON), GOLD));
        assertTrue(GateFilterMatcher.matchesImporter(GateConfigComponent.FILTER_MODE_BLACKLIST, List.of(IRON), WATER));
    }

    @Test
    void exporterBlocksAllWhenEmptyWhitelistAndExportsAllWhenEmptyBlacklist() {
        assertTrue(GateFilterMatcher.isExporterPaused(GateConfigComponent.FILTER_MODE_WHITELIST, List.of()));
        assertFalse(GateFilterMatcher.matchesExporter(List.of(), IRON));
        assertFalse(GateFilterMatcher.matchesExporter(null, WATER));

        List<Identifier> filters = List.of(GOLD, WATER);
        assertTrue(GateFilterMatcher.matchesExporter(filters, GOLD));
        assertTrue(GateFilterMatcher.matchesExporter(filters, WATER));
        assertFalse(GateFilterMatcher.matchesExporter(filters, IRON));

        // BLACKLIST empty = Export-All
        assertFalse(GateFilterMatcher.isExporterPaused(GateConfigComponent.FILTER_MODE_BLACKLIST, List.of()));
        assertTrue(GateFilterMatcher.matchesExporter(GateConfigComponent.FILTER_MODE_BLACKLIST, List.of(), IRON));
        assertTrue(GateFilterMatcher.matchesExporter(GateConfigComponent.FILTER_MODE_BLACKLIST, List.of(), GOLD));
        assertTrue(GateFilterMatcher.matchesExporter(GateConfigComponent.FILTER_MODE_BLACKLIST, List.of(), WATER));

        // BLACKLIST with 1 blocked ID skips only that ID
        List<Identifier> blockedGold = List.of(GOLD);
        assertFalse(GateFilterMatcher.matchesExporter(GateConfigComponent.FILTER_MODE_BLACKLIST, blockedGold, GOLD));
        assertTrue(GateFilterMatcher.matchesExporter(GateConfigComponent.FILTER_MODE_BLACKLIST, blockedGold, IRON));
        assertTrue(GateFilterMatcher.matchesExporter(GateConfigComponent.FILTER_MODE_BLACKLIST, blockedGold, WATER));
    }

    @Test
    void whitelistMatchesEnchantedVariantAndBlacklistExportsAllRespectingBandwidthPool() {
        ResourceKeyInterner interner = new ResourceKeyInterner();
        ResourceVariantRegistry variants = new ResourceVariantRegistry(interner);

        long enchantedKey = variants.internCanonical(
                ResourceKind.ITEM,
                DIAMOND_SWORD,
                JsonParser.parseString("{\"minecraft:custom_name\":\"DrainTest\",\"minecraft:enchantments\":{\"minecraft:sharpness\":5}}")
        );
        long plainKey = variants.internPlainItem(DIAMOND_SWORD);
        long waterKey = variants.internPlainFluid(WATER);

        StoragePool pool = new StoragePool();
        pool.mount(new StoragePartition(1L, ResourceKind.ITEM, 100L, 1, 2));
        pool.mount(new StoragePartition(2L, ResourceKind.FLUID, 10_000L, 1, 2));
        pool.insert(enchantedKey, 1L, false);
        pool.insert(plainKey, 2L, false);
        pool.insert(waterKey, 500L, false);

        // WHITELIST on minecraft:diamond_sword matches enchanted variant via getRegistryId(key)
        assertTrue(GateFilterMatcher.matchesExporter(
                GateConfigComponent.FILTER_MODE_WHITELIST, List.of(DIAMOND_SWORD), variants.getRegistryId(enchantedKey)));

        // BLACKLIST empty exports all items (plain + enchanted) and fluids while respecting BandwidthPool
        List<Long> keys = new ArrayList<>();
        pool.forEachEntry((byte) 0, (key, amount) -> {
            if (!keys.contains(key)) {
                keys.add(key);
            }
        });
        assertEquals(3, keys.size());

        BandwidthPool bw = new BandwidthPool();
        bw.configureTotalBwPerTick(2L); // 500 sub-units = 2 items OR 500 mB fluid
        bw.resetTick();

        long exportedItems = 0L;
        long exportedFluidMb = 0L;
        for (long key : keys) {
            if (!GateFilterMatcher.matchesExporter(GateConfigComponent.FILTER_MODE_BLACKLIST, List.of(), variants.getRegistryId(key))) {
                continue;
            }
            byte kind = ResourceKey.kindOf(key);
            long unitCost = (kind == ResourceKind.ITEM) ? CoreConstants.ITEM_BANDWIDTH_UNITS : CoreConstants.FLUID_MB_BANDWIDTH_UNITS;
            long maxUnitsByBw = bw.getRemainingSubUnits() / unitCost;
            if (maxUnitsByBw <= 0L) {
                continue;
            }
            long extracted = pool.extract(key, Math.min(pool.getAmount(key), maxUnitsByBw), false);
            bw.tryConsumeExact(extracted * unitCost);
            if (kind == ResourceKind.ITEM) {
                exportedItems += extracted;
            } else {
                exportedFluidMb += extracted;
            }
        }
        assertEquals(2L, exportedItems);
        assertEquals(0L, exportedFluidMb);
        assertEquals(0L, bw.getRemainingSubUnits());
    }

    @Test
    void priorityClampsAndSortsDescendingWithGateIdTieBreak() {
        assertEquals(-99, GateFilterMatcher.clampPriority(-150));
        assertEquals(99, GateFilterMatcher.clampPriority(250));
        assertEquals(12, GateFilterMatcher.clampPriority(12));

        List<GateFilterMatcher.PrioritizedGate> gates = new ArrayList<>(List.of(
                new GateFilterMatcher.PrioritizedGate(3L, 0),
                new GateFilterMatcher.PrioritizedGate(5L, 99),
                new GateFilterMatcher.PrioritizedGate(2L, -99),
                new GateFilterMatcher.PrioritizedGate(1L, 99)
        ));
        gates.sort(GateFilterMatcher.PRIORITY_ORDER);

        assertEquals(List.of(1L, 5L, 3L, 2L), gates.stream().map(GateFilterMatcher.PrioritizedGate::gateId).toList());
    }
}
