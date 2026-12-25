package de.mts.beyondstorage.neoforge.crafting;

import de.mts.beyondstorage.core.crafting.RecipeEntry;
import de.mts.beyondstorage.core.resource.ResourceKeyInterner;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.neoforge.block.GateMode;
import de.mts.beyondstorage.neoforge.component.GateConfigComponent;
import de.mts.beyondstorage.neoforge.component.ManualProcessingPattern;
import de.mts.beyondstorage.neoforge.component.ManualProcessingPattern.PatternResourceEntry;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageSavedData;
import de.mts.beyondstorage.neoforge.runtime.NetworkTopologyService;
import de.mts.beyondstorage.neoforge.runtime.ResourceVariantRegistry;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecipeSyncAndBlacklistTest {

    @Test
    void ingredientCanonicalResolverPrefersMinecraftThenBeyondStorageThenLexSmallest() {
        Identifier otherB = Identifier.fromNamespaceAndPath("zeta", "iron_ingot");
        Identifier otherA = Identifier.fromNamespaceAndPath("alpha", "iron_ingot");
        Identifier bs = Identifier.fromNamespaceAndPath("beyondstorage", "iron_ingot");
        Identifier mc = Identifier.withDefaultNamespace("iron_ingot");

        assertEquals(mc, IngredientCanonicalResolver.resolveCanonicalId(List.of(otherB, bs, otherA, mc)).orElseThrow());
        assertEquals(bs, IngredientCanonicalResolver.resolveCanonicalId(List.of(otherB, otherA, bs)).orElseThrow());
        assertEquals(otherA, IngredientCanonicalResolver.resolveCanonicalId(List.of(otherB, otherA)).orElseThrow());
        assertTrue(IngredientCanonicalResolver.resolveCanonicalId(List.of()).isEmpty());
    }

    @Test
    void duplicateInputsMergeWithSaturatingAddition() {
        ResourceKeyInterner interner = new ResourceKeyInterner();
        long keyA = interner.intern(ResourceKind.ITEM, "minecraft:iron_ingot");
        long keyB = interner.intern(ResourceKind.ITEM, "minecraft:redstone");
        IngredientCanonicalResolver.MergedInputs merged = IngredientCanonicalResolver.mergeInputs(
                new long[]{keyA, keyB, keyA, keyB},
                new long[]{3L, Long.MAX_VALUE - 2L, 5L, 10L}
        );
        assertEquals(2, merged.size());
        assertEquals(keyA, merged.keys()[0]);
        assertEquals(8L, merged.amounts()[0]);
        assertEquals(keyB, merged.keys()[1]);
        assertEquals(Long.MAX_VALUE, merged.amounts()[1]);
    }

    @Test
    void hardBlacklistRejectsSpecialEmptyAndNonVirtualizableRecipes() {
        assertTrue(NetworkRecipeSyncService.shouldBlacklistRaw(true, 1, 1L, (short) 0, 0L, false));
        assertTrue(NetworkRecipeSyncService.shouldBlacklistRaw(false, 0, 1L, (short) 0, 0L, false));
        assertTrue(NetworkRecipeSyncService.shouldBlacklistRaw(false, 1, 0L, (short) 0, 0L, false));
        assertTrue(NetworkRecipeSyncService.shouldBlacklistRaw(false, 1, 1L, (short) 3, 0L, false));

        assertFalse(NetworkRecipeSyncService.shouldBlacklistRaw(false, 1, 1L, (short) 0, 0L, false));
        assertFalse(NetworkRecipeSyncService.shouldBlacklistRaw(false, 1, 1L, (short) 3, 0L, true));
        assertFalse(NetworkRecipeSyncService.shouldBlacklistRaw(false, 1, 1L, (short) 3, 77L, false));
        assertFalse(NetworkRecipeSyncService.shouldBlacklistRaw(false, 1, 1L, (short) 0, 77L, false));
    }

    @Test
    void providerBindingResolverEnforcesWhitelistAndBlacklistFilterModes() {
        Identifier iron = Identifier.withDefaultNamespace("iron_ingot");
        Identifier gold = Identifier.withDefaultNamespace("gold_ingot");

        // Empty whitelist matches all outputs
        assertTrue(CraftingProviderBindingResolver.matchesOutputFilter(
                GateConfigComponent.FILTER_MODE_WHITELIST, List.of(), iron));
        assertTrue(CraftingProviderBindingResolver.matchesOutputFilter(
                GateConfigComponent.FILTER_MODE_WHITELIST, List.of(), gold));

        // Non-empty whitelist matches only listed outputs
        assertTrue(CraftingProviderBindingResolver.matchesOutputFilter(
                GateConfigComponent.FILTER_MODE_WHITELIST, List.of(iron), iron));
        assertFalse(CraftingProviderBindingResolver.matchesOutputFilter(
                GateConfigComponent.FILTER_MODE_WHITELIST, List.of(iron), gold));

        // Blacklist excludes listed outputs and allows others
        assertFalse(CraftingProviderBindingResolver.matchesOutputFilter(
                GateConfigComponent.FILTER_MODE_BLACKLIST, List.of(iron), iron));
        assertTrue(CraftingProviderBindingResolver.matchesOutputFilter(
                GateConfigComponent.FILTER_MODE_BLACKLIST, List.of(iron), gold));

        // Non-crafting-provider gate yields empty
        assertTrue(CraftingProviderBindingResolver.resolve(
                5L, GateMode.IMPORTER, 0, Identifier.withDefaultNamespace("furnace"),
                GateConfigComponent.FILTER_MODE_WHITELIST, List.of(), List.of(), List.of()
        ).isEmpty());

        var provider = CraftingProviderBindingResolver.resolve(
                9L, GateMode.CRAFTING_PROVIDER, 10, Identifier.withDefaultNamespace("furnace"),
                GateConfigComponent.FILTER_MODE_WHITELIST, List.of(iron), List.of(), List.of()
        ).orElseThrow();
        assertTrue(provider.matchesRecipeOutput(iron));
        assertFalse(provider.matchesRecipeOutput(gold));
        assertTrue(provider.bindsRecipeType(Identifier.withDefaultNamespace("smelting")));
    }

    @Test
    void manualPatternsResolveWithZeroKernelAndPositiveGateIdAndSurviveTopologyRoundTrip() {
        ResourceKeyInterner interner = new ResourceKeyInterner();
        ResourceVariantRegistry variants = new ResourceVariantRegistry(interner);
        NetworkTopologyService topo = new NetworkTopologyService();

        Identifier patId = Identifier.fromNamespaceAndPath("beyondstorage", "custom_alloy");
        Identifier inA = Identifier.withDefaultNamespace("iron_ingot");
        Identifier inB = Identifier.withDefaultNamespace("coal");
        Identifier out = Identifier.fromNamespaceAndPath("beyondstorage", "silicon_ingot");

        ManualProcessingPattern pattern = new ManualProcessingPattern(
                patId,
                List.of(
                        new PatternResourceEntry(inA, ResourceKind.ITEM, 2L),
                        new PatternResourceEntry(inB, ResourceKind.ITEM, 1L),
                        new PatternResourceEntry(inA, ResourceKind.ITEM, 1L) // duplicate merges to 3
                ),
                new PatternResourceEntry(out, ResourceKind.ITEM, 2L),
                80,
                1_200L
        );

        List<RecipeEntry> entries = CraftingProviderBindingResolver.resolveManualPatterns(
                42L, List.of(pattern), variants, topo::getOrAllocateRecipeId
        );
        assertEquals(1, entries.size());
        RecipeEntry entry = entries.getFirst();
        assertEquals((short) 0, entry.getKernelId());
        assertEquals(42L, entry.getExternalGateId());
        assertEquals(2, entry.getInputCount());
        assertEquals(3L, entry.getInputAmountAt(0));
        assertEquals(1L, entry.getInputAmountAt(1));
        assertEquals(2L, entry.getOutputAmount());
        assertEquals(80, entry.getBaseStepTicks());
        assertEquals(1_200L, entry.getBaseFeCost());

        // Stage-1 & manual IDs (kernelId == 0) must persist stably across export/restore
        int stage1Id = topo.getOrAllocateRecipeId((short) 0, "minecraft:crafting|minecraft:stick");
        int stage2Id = topo.getOrAllocateRecipeId((short) 3, "minecraft:smelting|minecraft:iron_ingot");

        BeyondStorageSavedData.ResearchAndRouterSavedRecord exported = topo.exportResearchAndRoutingMetadata(interner);
        NetworkTopologyService restored = new NetworkTopologyService();
        restored.restoreResearchAndRoutingMetadata(exported, new ResourceKeyInterner());

        assertEquals(entry.getRecipeId(), restored.getOrAllocateRecipeId((short) 0, "manual/42/" + patId));
        assertEquals(stage1Id, restored.getOrAllocateRecipeId((short) 0, "minecraft:crafting|minecraft:stick"));
        assertEquals(stage2Id, restored.getOrAllocateRecipeId((short) 3, "minecraft:smelting|minecraft:iron_ingot"));
    }
}
