package de.mts.beyondstorage.neoforge.client.screen;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless JUnit 5 verification for {@link TerminalSearchFilter} multi-token AND parsing.
 */
class TerminalSearchFilterTest {
    private static final TerminalSearchFilter.SearchTarget SILICON_WAFER = new TerminalSearchFilter.SearchTarget(
            Identifier.fromNamespaceAndPath("beyondstorage", "silicon_wafer"),
            "Silicon Wafer",
            List.of("beyondstorage:silicon", "c:wafers/silicon"),
            List.of("Precision lithography base", "Tier 2 Substrate")
    );

    private static final TerminalSearchFilter.SearchTarget IRON_INGOT = new TerminalSearchFilter.SearchTarget(
            Identifier.withDefaultNamespace("iron_ingot"),
            "Iron Ingot",
            List.of("c:ingots/iron", "minecraft:beacon_payment_items"),
            List.of("Basic metal bar")
    );

    @Test
    void emptyAndWhitespaceAndBarePrefixQueriesMatchEverything() {
        assertTrue(TerminalSearchFilter.compile(null).isEmpty());
        assertTrue(TerminalSearchFilter.compile("").isEmpty());
        assertTrue(TerminalSearchFilter.compile("   \t  ").isEmpty());
        assertTrue(TerminalSearchFilter.compile("@ # $").isEmpty());

        assertTrue(TerminalSearchFilter.matches("", SILICON_WAFER));
        assertTrue(TerminalSearchFilter.matches("   ", IRON_INGOT));
        assertTrue(TerminalSearchFilter.matches("@ # $", SILICON_WAFER));
    }

    @Test
    void plainTextMatchesDisplayNameOrRegistryPathCaseInsensitively() {
        assertTrue(TerminalSearchFilter.matches("wafer", SILICON_WAFER));
        assertTrue(TerminalSearchFilter.matches("SILICON", SILICON_WAFER));
        assertTrue(TerminalSearchFilter.matches("silicon_wafer", SILICON_WAFER));
        assertTrue(TerminalSearchFilter.matches("beyondstorage:silicon", SILICON_WAFER));
        assertFalse(TerminalSearchFilter.matches("diamond", SILICON_WAFER));
    }

    @Test
    void modTagAndTooltipPrefixesFilterCorrectly() {
        assertTrue(TerminalSearchFilter.matches("@beyondstorage", SILICON_WAFER));
        assertTrue(TerminalSearchFilter.matches("@BEYOND", SILICON_WAFER));
        assertFalse(TerminalSearchFilter.matches("@beyondstorage", IRON_INGOT));

        assertTrue(TerminalSearchFilter.matches("#silicon", SILICON_WAFER));
        assertTrue(TerminalSearchFilter.matches("#c:wafers", SILICON_WAFER));
        assertFalse(TerminalSearchFilter.matches("#ingots", SILICON_WAFER));

        assertTrue(TerminalSearchFilter.matches("$lithography", SILICON_WAFER));
        assertTrue(TerminalSearchFilter.matches("$SUBSTRATE", SILICON_WAFER));
        assertFalse(TerminalSearchFilter.matches("$lithography", IRON_INGOT));
    }

    @Test
    void combinedMultiTokenQueriesUseLogicalAnd() {
        assertTrue(TerminalSearchFilter.matches("@beyondstorage #silicon wafer", SILICON_WAFER));
        assertTrue(TerminalSearchFilter.matches("@beyondstorage #wafers $tier wafer", SILICON_WAFER));
        assertFalse(TerminalSearchFilter.matches("@beyondstorage #silicon ingot", SILICON_WAFER));
        assertFalse(TerminalSearchFilter.matches("@minecraft #silicon wafer", SILICON_WAFER));
        assertFalse(TerminalSearchFilter.matches("@beyondstorage #silicon $missing", SILICON_WAFER));
    }

    @Test
    void preLoweredMatcherMatchesCompiledSearchTargetBehavior() {
        TerminalSearchFilter.CompiledQuery query = TerminalSearchFilter.compile("@beyondstorage #silicon $tier wafer");
        assertTrue(query.matches(
                Identifier.fromNamespaceAndPath("beyondstorage", "silicon_wafer"),
                "silicon wafer",
                List.of("beyondstorage:silicon", "c:wafers/silicon"),
                List.of("precision lithography base", "tier 2 substrate")
        ));
        assertFalse(query.matches(
                Identifier.fromNamespaceAndPath("beyondstorage", "silicon_wafer"),
                "silicon wafer",
                List.of("beyondstorage:silicon"),
                List.of("no matching tooltip")
        ));
    }
}
