package de.mts.beyondstorage.neoforge.research;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import de.mts.beyondstorage.core.compute.ComputePoolState;
import de.mts.beyondstorage.core.crafting.RecipeEntry;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.research.KernelStatus;
import de.mts.beyondstorage.core.research.ResearchManager;
import de.mts.beyondstorage.core.research.ResearchStartResult;
import de.mts.beyondstorage.core.research.ResearchTier;
import de.mts.beyondstorage.core.resource.ResourceKeyInterner;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.neoforge.data.research.ExoticCostDefinition;
import de.mts.beyondstorage.neoforge.data.research.ResearchProfileDefinition;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.research.exotic.ExoticCostAdapterRegistry;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageSavedData;
import de.mts.beyondstorage.neoforge.runtime.NetworkTopologyService;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless FML-free JUnit 5 workflow tests covering Phase 2.4B {@code research_bay} bridge logic:
 * profile specificity, Tier-1 auto-load &amp; RAM reservation, Tier-2 per-recipe gating, Class-C
 * exotic blocking, kernel load/unload RAM management, and {@code SavedData} ID-binding round-trip.
 */
class ResearchBayWorkflowTest {
    private static Identifier id(String namespace, String path) {
        return Identifier.fromNamespaceAndPath(namespace, path);
    }

    @Test
    void profileSpecificityAndTier1AutoLoadReservesRam() {
        ResearchProfileDefinition modProfile = new ResearchProfileDefinition(
                Optional.empty(), Optional.empty(), Optional.of("minecraft"),
                true, 2, "B", 2, 10_000L, 2_000L, 0L, 1_024L, 2.5, 1.5, List.of(), Optional.empty()
        );
        ResearchProfileDefinition recipeTypeProfile = new ResearchProfileDefinition(
                Optional.empty(), Optional.of(id("minecraft", "smelting")), Optional.empty(),
                true, 1, "A", 1, 500L, 0L, 0L, 512L, 2.2, 1.0, List.of(), Optional.empty()
        );
        ResearchProfileDefinition blockProfile = new ResearchProfileDefinition(
                Optional.of(id("minecraft", "furnace")), Optional.empty(), Optional.empty(),
                true, 1, "A", 1, 20L, 0L, 0L, 256L, 2.0, 1.0, List.of(), Optional.empty()
        );

        NetworkTopologyService topo = new NetworkTopologyService();
        List<ResearchProfileDefinition> profiles = List.of(modProfile, recipeTypeProfile, blockProfile);

        ResearchStationBridge.PreviewEvaluation eval = ResearchStationBridge.evaluateStation(
                id("minecraft", "furnace"), profiles, ScalingSnapshot.DEFAULT, ExoticCostAdapterRegistry.SHARED, topo
        );
        assertEquals(blockProfile, eval.profile());
        assertEquals(ResearchTier.TIER_1_DIRECT, eval.researchTier());
        assertTrue(eval.startAllowed());
        assertEquals(ResearchStartResult.OK, eval.blockReason());
        assertEquals(20L, eval.kernelSpec().getHardwareResearchGcu());

        NetworkState state = new NetworkState(1L);
        ComputePoolState pool = state.getComputePool();
        pool.reconfigureTotals(8, 1, 0, 0, 2_048L, 1, 1_000L, 1_000L, 0);
        ResearchStationBridge.registerKernelAndRecipes(state, eval.kernelSpec(), List.of());

        ResearchManager rm = state.getResearchManager();
        short kernelId = eval.kernelSpec().getKernelId();
        assertEquals(ResearchStartResult.OK, rm.startHardwareAnalysis(kernelId, pool));
        assertTrue(rm.tick(pool, true));
        assertTrue(rm.isKernelResearched(kernelId));
        assertEquals(KernelStatus.LOADED, rm.getKernelStatus(kernelId));
        assertEquals(256L, pool.getLoadedKernelRamMb());
        assertTrue(rm.isRecipeVirtualizableNow(kernelId, 999));
    }

    @Test
    void tier2HardwareAndPerRecipeAnalysisGate() {
        ResearchProfileDefinition pressProfile = new ResearchProfileDefinition(
                Optional.of(id("beyondstorage", "wafer_press")),
                Optional.of(id("beyondstorage", "wafer_pressing")),
                Optional.empty(),
                true, 2, "B", 2, 20L, 25L, 0L, 512L, 2.5, 1.5, List.of(), Optional.empty()
        );

        NetworkTopologyService topo = new NetworkTopologyService();
        ResourceKeyInterner interner = new ResourceKeyInterner();
        long inputKey = interner.intern(ResourceKind.ITEM, "beyondstorage:raw_silicon_wafer");
        long outputKey = interner.intern(ResourceKind.ITEM, "beyondstorage:etched_wafer");

        ResearchStationBridge.PreviewEvaluation eval = ResearchStationBridge.evaluateStation(
                id("beyondstorage", "wafer_press"), List.of(pressProfile),
                ScalingSnapshot.DEFAULT, ExoticCostAdapterRegistry.SHARED, topo
        );
        short kernelId = eval.kernelSpec().getKernelId();
        int recipeId1 = topo.getOrAllocateRecipeId(kernelId, "beyondstorage:wafer_pressing/etched_wafer");
        int recipeId2 = topo.getOrAllocateRecipeId(kernelId, "beyondstorage:wafer_pressing/photonic_wafer");

        RecipeEntry entry = new RecipeEntry(
                recipeId1, kernelId, 0L,
                new long[]{inputKey}, new long[]{1L},
                outputKey, 1L,
                1, 40, 400L, 25, 32L
        );
        long stage2Gcu = ResearchStationBridge.computeRecipeAnalysisGcu(pressProfile, 1, 2, ScalingSnapshot.DEFAULT);
        assertEquals(25L, stage2Gcu);

        ResearchStationBridge.DiscoveredStationRecipe discovered = new ResearchStationBridge.DiscoveredStationRecipe(
                "beyondstorage:wafer_pressing/etched_wafer", recipeId1, kernelId,
                "Etched Wafer", id("beyondstorage", "etched_wafer"), 1L,
                stage2Gcu, ResearchStationBridge.computeAnalysisFePerTick(ScalingSnapshot.DEFAULT), entry
        );

        NetworkState state = new NetworkState(2L);
        ComputePoolState pool = state.getComputePool();
        pool.reconfigureTotals(8, 1, 0, 0, 2_048L, 1, 1_000L, 1_000L, 0);
        ResearchStationBridge.registerKernelAndRecipes(state, eval.kernelSpec(), List.of(discovered));

        ResearchManager rm = state.getResearchManager();
        assertFalse(rm.isRecipeVirtualizableNow(kernelId, recipeId1));

        // Stage 1: hardware analysis loads kernel, but Tier-2 recipe stays gated
        assertEquals(ResearchStartResult.OK, rm.startHardwareAnalysis(kernelId, pool));
        assertTrue(rm.tick(pool, true));
        assertEquals(KernelStatus.LOADED, rm.getKernelStatus(kernelId));
        assertEquals(512L, pool.getLoadedKernelRamMb());
        assertFalse(rm.isRecipeVirtualizableNow(kernelId, recipeId1));
        assertFalse(rm.isRecipeVirtualizableNow(kernelId, recipeId2));

        // Stage 2: analyze recipeId1 only
        assertEquals(ResearchStartResult.OK, rm.startRecipeAnalysis(kernelId, recipeId1, stage2Gcu, 100, pool));
        assertTrue(rm.tick(pool, true));
        assertTrue(rm.isRecipeVirtualizableNow(kernelId, recipeId1));
        assertFalse(rm.isRecipeVirtualizableNow(kernelId, recipeId2));
    }

    @Test
    void classCBlockedWithoutAdapterRamLifecycleAndSavedDataRoundTrip() {
        NetworkTopologyService topo = new NetworkTopologyService();

        // 1. Unprofiled Class-C exotic block with allow_unprofiled_class_c = false -> blocked
        ResearchStationBridge.PreviewEvaluation unprofiled = ResearchStationBridge.evaluateStation(
                id("someaddon", "mystery_altar"), List.of(),
                ScalingSnapshot.DEFAULT, ExoticCostAdapterRegistry.SHARED, topo
        );
        assertFalse(unprofiled.startAllowed());
        assertEquals(ResearchStartResult.BLOCKED_EXOTIC_NO_ADAPTER, unprofiled.blockReason());

        // 2. Profiled Class-C block missing custom adapter -> blocked
        ExoticCostDefinition missingAdapter = new ExoticCostDefinition(
                id("someaddon", "unsupported_adapter"), id("someaddon", "aether"),
                5.0, 1L, Optional.empty(), Optional.empty(), 0.0
        );
        ResearchProfileDefinition exoticProfile = new ResearchProfileDefinition(
                Optional.of(id("someaddon", "astral_forge")), Optional.empty(), Optional.empty(),
                true, 2, "C", 4, 50L, 50L, 0L, 1_024L, 3.5, 1.85, List.of(), Optional.of(missingAdapter)
        );
        ResearchStationBridge.PreviewEvaluation blockedProfile = ResearchStationBridge.evaluateStation(
                id("someaddon", "astral_forge"), List.of(exoticProfile),
                ScalingSnapshot.DEFAULT, ExoticCostAdapterRegistry.SHARED, topo
        );
        assertFalse(blockedProfile.startAllowed());
        assertEquals(ResearchStartResult.BLOCKED_EXOTIC_NO_ADAPTER, blockedProfile.blockReason());

        // 3. Valid kernel RAM unload/load lifecycle
        ResearchProfileDefinition kilnProfile = new ResearchProfileDefinition(
                Optional.of(id("minecraft", "smoker")), Optional.empty(), Optional.empty(),
                true, 1, "A", 1, 10L, 0L, 0L, 768L, 2.0, 1.0, List.of(), Optional.empty()
        );
        ResearchStationBridge.PreviewEvaluation smokerEval = ResearchStationBridge.evaluateStation(
                id("minecraft", "smoker"), List.of(kilnProfile),
                ScalingSnapshot.DEFAULT, ExoticCostAdapterRegistry.SHARED, topo
        );
        int smokerRecipe = topo.getOrAllocateRecipeId(smokerEval.kernelSpec().getKernelId(), "minecraft:cooked_beef");

        NetworkState state = new NetworkState(3L);
        ComputePoolState pool = state.getComputePool();
        pool.reconfigureTotals(4, 1, 0, 0, 1_024L, 1, 1_000L, 1_000L, 0);
        ResearchStationBridge.registerKernelAndRecipes(state, smokerEval.kernelSpec(), List.of());

        ResearchManager rm = state.getResearchManager();
        short kId = smokerEval.kernelSpec().getKernelId();
        assertEquals(ResearchStartResult.OK, rm.startHardwareAnalysis(kId, pool));
        assertTrue(rm.tick(pool, true));
        assertEquals(768L, pool.getLoadedKernelRamMb());
        assertTrue(rm.isRecipeVirtualizableNow(kId, smokerRecipe));

        assertTrue(rm.unloadKernel(kId, pool));
        assertEquals(KernelStatus.UNLOADED, rm.getKernelStatus(kId));
        assertEquals(0L, pool.getLoadedKernelRamMb());
        assertFalse(rm.isRecipeVirtualizableNow(kId, smokerRecipe));

        assertTrue(rm.loadKernel(kId, pool));
        assertEquals(KernelStatus.LOADED, rm.getKernelStatus(kId));
        assertEquals(768L, pool.getLoadedKernelRamMb());
        assertTrue(rm.isRecipeVirtualizableNow(kId, smokerRecipe));

        // 4. SavedData codec round-trip of kernel/recipe ID bindings & research bay position
        NodePos bayPos = NodePos.of("minecraft:overworld", 10, 64, -5);
        topo.upsertResearchBay(bayPos);
        ResourceKeyInterner interner = new ResourceKeyInterner();
        BeyondStorageSavedData.ResearchAndRouterSavedRecord exported = topo.exportResearchAndRoutingMetadata(interner);
        JsonElement json = BeyondStorageSavedData.ResearchAndRouterSavedRecord.CODEC
                .encodeStart(JsonOps.INSTANCE, exported)
                .getOrThrow();
        BeyondStorageSavedData.ResearchAndRouterSavedRecord decoded = BeyondStorageSavedData.ResearchAndRouterSavedRecord.CODEC
                .parse(JsonOps.INSTANCE, json)
                .getOrThrow();

        NetworkTopologyService restored = new NetworkTopologyService();
        restored.restoreResearchAndRoutingMetadata(decoded, new ResourceKeyInterner());
        assertTrue(restored.getResearchBays().contains(bayPos));
        assertEquals(kId, restored.getOrAllocateKernelId(id("minecraft", "smoker")));
        assertEquals(id("minecraft", "smoker"), restored.getStationIdForKernel(kId));
        assertEquals(smokerRecipe, restored.getOrAllocateRecipeId(kId, "minecraft:cooked_beef"));
        assertEquals(topo.getNextKernelId(), restored.getNextKernelId());
        assertEquals(topo.getNextRecipeId(), restored.getNextRecipeId());
    }
}
