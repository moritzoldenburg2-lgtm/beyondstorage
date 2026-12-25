package de.mts.beyondstorage.neoforge.runtime;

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

    @Test
    void importerAllowsAllWhenEmptyAndFiltersWhenConfigured() {
        assertTrue(GateFilterMatcher.matchesImporter(List.of(), IRON));
        assertTrue(GateFilterMatcher.matchesImporter(null, WATER));

        List<Identifier> filters = List.of(IRON, WATER);
        assertTrue(GateFilterMatcher.matchesImporter(filters, IRON));
        assertTrue(GateFilterMatcher.matchesImporter(filters, WATER));
        assertFalse(GateFilterMatcher.matchesImporter(filters, GOLD));
    }

    @Test
    void exporterBlocksAllWhenEmptyAndAllowsOnlyWhitelist() {
        assertFalse(GateFilterMatcher.matchesExporter(List.of(), IRON));
        assertFalse(GateFilterMatcher.matchesExporter(null, WATER));

        List<Identifier> filters = List.of(GOLD, WATER);
        assertTrue(GateFilterMatcher.matchesExporter(filters, GOLD));
        assertTrue(GateFilterMatcher.matchesExporter(filters, WATER));
        assertFalse(GateFilterMatcher.matchesExporter(filters, IRON));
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
