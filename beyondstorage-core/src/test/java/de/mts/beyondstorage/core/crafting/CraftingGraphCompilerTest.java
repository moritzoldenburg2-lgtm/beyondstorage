package de.mts.beyondstorage.core.crafting;

import de.mts.beyondstorage.core.compute.ComputePoolState;
import de.mts.beyondstorage.core.research.ComplexityCalculator;
import de.mts.beyondstorage.core.research.EmulationKernelSpec;
import de.mts.beyondstorage.core.research.EnergyClass;
import de.mts.beyondstorage.core.research.KernelStatus;
import de.mts.beyondstorage.core.research.ResearchManager;
import de.mts.beyondstorage.core.research.ResearchStartResult;
import de.mts.beyondstorage.core.research.ResearchTier;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CraftingGraphCompilerTest {
    private static final long OAK_LOG = ResourceKey.pack(ResourceKind.ITEM, 1L);
    private static final long PLANKS = ResourceKey.pack(ResourceKind.ITEM, 2L);
    private static final long STICKS = ResourceKey.pack(ResourceKind.ITEM, 3L);
    private static final long WOOD_PICK = ResourceKey.pack(ResourceKind.ITEM, 4L);
    private static final long IRON_INGOT = ResourceKey.pack(ResourceKind.ITEM, 10L);
    private static final long IRON_BLOCK = ResourceKey.pack(ResourceKind.ITEM, 11L);
    private static final long KEY_A = ResourceKey.pack(ResourceKind.ITEM, 20L);
    private static final long KEY_B = ResourceKey.pack(ResourceKind.ITEM, 21L);
    private static final long RAW_DUST = ResourceKey.pack(ResourceKind.ITEM, 30L);
    private static final long ALLOY = ResourceKey.pack(ResourceKind.ITEM, 31L);

    @Test
    void compilesMultiLevelDiamondDagTopologicallyWithStockAndMissingReports() {
        RecipeTable recipes = new RecipeTable();
        recipes.register(new RecipeEntry(1, (short) 0, 0L, new long[]{OAK_LOG}, new long[]{1}, PLANKS, 4, 1, 2, 0L, 10, 8L));
        recipes.register(new RecipeEntry(2, (short) 0, 0L, new long[]{PLANKS}, new long[]{2}, STICKS, 4, 1, 2, 0L, 10, 8L));
        recipes.register(new RecipeEntry(3, (short) 0, 0L,
                new long[]{PLANKS, STICKS}, new long[]{3, 2}, WOOD_PICK, 1, 1, 4, 0L, 20, 16L));

        StoragePool storage = new StoragePool();
        StoragePartition drive = new StoragePartition(1L, ResourceKind.ITEM, 10_000L, 10, 100);
        storage.mount(drive);
        storage.insert(OAK_LOG, 2L, false);

        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(8, 1, 0, 0, 4_096L, 2, 100L, 100L, 0);
        ResearchManager research = new ResearchManager();

        CraftingGraphCompiler compiler = new CraftingGraphCompiler();
        CompiledCraftingPlan plan = compiler.compile(1L, WOOD_PICK, 1L, recipes, storage, compute, research);

        assertEquals(CompileStatus.OK, plan.getCompileStatus());
        assertEquals(3, plan.getNodeCount());
        // Topological order: Planks -> Sticks -> Wooden Pickaxe.
        assertEquals(1, plan.getNodeRecipeId(0));
        assertEquals(2L, plan.getNodeCraftBatches(0)); // 3 planks + 2 planks (minus 1 surplus) -> 2 log batches = 8 planks.
        assertEquals(2, plan.getNodeRecipeId(1));
        assertEquals(1L, plan.getNodeCraftBatches(1));
        assertEquals(3, plan.getNodeRecipeId(2));
        assertEquals(1L, plan.getNodeCraftBatches(2));

        assertEquals(3, plan.getVirtualNodeCount());
        assertEquals(0, plan.getExternalNodeCount());
        assertEquals(32L, plan.getTotalRamMb());
        assertEquals(1, plan.getRawInputCount());
        assertEquals(OAK_LOG, plan.getRawInputKey(0));
        assertEquals(2L, plan.getRawInputRequired(0));
        assertEquals(0L, plan.getRawInputMissing(0));

        // Partial intermediate stock (2 Sticks already available -> skips Sticks node!).
        storage.insert(STICKS, 2L, false);
        CompiledCraftingPlan withSticks = compiler.compile(2L, WOOD_PICK, 1L, recipes, storage, compute, research);
        assertEquals(CompileStatus.OK, withSticks.getCompileStatus());
        assertEquals(2, withSticks.getNodeCount());
        assertEquals(1, withSticks.getNodeRecipeId(0));
        assertEquals(1L, withSticks.getNodeCraftBatches(0));
        assertEquals(3, withSticks.getNodeRecipeId(1));

        // Missing raw materials returns MISSING_RAW_MATERIALS while keeping full telemetry populated.
        storage.extract(OAK_LOG, 2L, false);
        storage.extract(STICKS, 2L, false);
        CompiledCraftingPlan missing = compiler.compile(3L, WOOD_PICK, 1L, recipes, storage, compute, research);
        assertEquals(CompileStatus.MISSING_RAW_MATERIALS, missing.getCompileStatus());
        assertEquals(3, missing.getNodeCount());
        assertEquals(2L, missing.getRawInputMissing(0));
    }

    @Test
    void detectsDagCycleWithoutFalsePositiveDupeOnReversibleBlocks() {
        RecipeTable recipes = new RecipeTable();
        recipes.register(new RecipeEntry(1, (short) 0, 0L, new long[]{IRON_INGOT}, new long[]{9}, IRON_BLOCK, 1, 1, 2, 0L, 5, 4L));
        recipes.register(new RecipeEntry(2, (short) 0, 0L, new long[]{IRON_BLOCK}, new long[]{1}, IRON_INGOT, 9, 1, 2, 0L, 5, 4L));

        assertFalse(recipes.hasPositiveResourceCycle());

        StoragePool storage = new StoragePool();
        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(4, 1, 0, 0, 4_096L, 1, 50L, 50L, 0);
        ResearchManager research = new ResearchManager();

        CraftingGraphCompiler compiler = new CraftingGraphCompiler();
        CompiledCraftingPlan plan = compiler.compile(10L, IRON_BLOCK, 1L, recipes, storage, compute, research);
        assertEquals(CompileStatus.CYCLE_DETECTED, plan.getCompileStatus());
    }

    @Test
    void detectsPositiveDupeCycle() {
        RecipeTable recipes = new RecipeTable();
        // 1 A -> 2 B, 1 B -> 1 A => net +1 A per closed cycle!
        recipes.register(new RecipeEntry(1, (short) 0, 0L, new long[]{KEY_A}, new long[]{1}, KEY_B, 2, 1, 2, 0L, 5, 4L));
        recipes.register(new RecipeEntry(2, (short) 0, 0L, new long[]{KEY_B}, new long[]{1}, KEY_A, 1, 1, 2, 0L, 5, 4L));

        assertTrue(recipes.hasPositiveResourceCycle());

        StoragePool storage = new StoragePool();
        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(4, 1, 0, 0, 4_096L, 1, 50L, 50L, 0);
        ResearchManager research = new ResearchManager();

        CraftingGraphCompiler compiler = new CraftingGraphCompiler();
        CompiledCraftingPlan plan = compiler.compile(11L, KEY_B, 2L, recipes, storage, compute, research);
        assertEquals(CompileStatus.POSITIVE_DUPE_CYCLE, plan.getCompileStatus());
    }

    @Test
    void enforcesNoGpuAndGpuMaxNodeLimit() {
        RecipeTable recipes = new RecipeTable();
        recipes.register(new RecipeEntry(1, (short) 0, 0L, new long[]{OAK_LOG}, new long[]{1}, PLANKS, 4, 1, 2, 0L, 5, 4L));
        recipes.register(new RecipeEntry(2, (short) 0, 0L, new long[]{PLANKS}, new long[]{2}, STICKS, 4, 1, 2, 0L, 5, 4L));

        StoragePool storage = new StoragePool();
        ComputePoolState compute = new ComputePoolState();
        ResearchManager research = new ResearchManager();
        CraftingGraphCompiler compiler = new CraftingGraphCompiler();

        // No GPU available.
        assertEquals(CompileStatus.NO_GPU_AVAILABLE,
                compiler.compile(1L, STICKS, 4L, recipes, storage, compute, research).getCompileStatus());

        // Max 1 graph node while recipe requires 2 nodes (Planks + Sticks).
        compute.reconfigureTotals(4, 1, 0, 0, 4_096L, 1, 50L, 1L, 0);
        assertEquals(CompileStatus.EXCEEDS_GPU_NODE_LIMIT,
                compiler.compile(2L, STICKS, 4L, recipes, storage, compute, research).getCompileStatus());
    }

    @Test
    void hybridEmulatedNodeFallsBackToExternalGateOrErrorsWhenNoGateBound() {
        StoragePool storage = new StoragePool();
        StoragePartition drive = new StoragePartition(1L, ResourceKind.ITEM, 10_000L, 10, 100);
        storage.mount(drive);
        storage.insert(RAW_DUST, 10L, false);

        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(64, 1, 0, 0, 8_192L, 2, 200L, 50L, 0);

        ResearchManager research = new ResearchManager();
        EmulationKernelSpec kernel = new EmulationKernelSpec(
                (short) 5, EnergyClass.CLASS_B_CATALYST_FLUID, ResearchTier.TIER_2_RECIPE_ANALYSIS,
                true, false, 10L, 256L, 25_000, 100, 3
        );
        research.registerKernel(kernel);

        RecipeTable recipes = new RecipeTable();
        RecipeEntry withGate = new RecipeEntry(
                42, (short) 5, 9001L, new long[]{RAW_DUST}, new long[]{2}, ALLOY, 1, 2, 10, 100L, 40, 32L
        );
        recipes.register(withGate);
        CraftingGraphCompiler compiler = new CraftingGraphCompiler();

        // Kernel UNRESEARCHED -> fallback to EXTERNAL_GATE.
        CompiledCraftingPlan unresearchedPlan = compiler.compile(1L, ALLOY, 1L, recipes, storage, compute, research);
        assertEquals(CompileStatus.OK, unresearchedPlan.getCompileStatus());
        assertEquals(NodeExecutionKind.EXTERNAL_GATE, unresearchedPlan.getNodeKind(0));
        assertEquals(9001L, unresearchedPlan.getNodeExternalGateId(0));
        assertEquals(0, unresearchedPlan.getVirtualNodeCount());
        assertEquals(1, unresearchedPlan.getExternalNodeCount());

        // Complete hardware + Tier-2 recipe analysis -> VIRTUAL_EMULATED with exponential cores & FE multiplier!
        assertEquals(ResearchStartResult.OK, research.startHardwareAnalysis((short) 5, compute));
        assertTrue(research.tick(compute, true));
        assertEquals(ResearchStartResult.OK, research.startRecipeAnalysis((short) 5, 42, 10L, 100, compute));
        assertTrue(research.tick(compute, true));

        CompiledCraftingPlan emulatedPlan = compiler.compile(2L, ALLOY, 2L, recipes, storage, compute, research);
        assertEquals(CompileStatus.OK, emulatedPlan.getCompileStatus());
        assertEquals(NodeExecutionKind.VIRTUAL_EMULATED, emulatedPlan.getNodeKind(0));
        assertEquals(ComplexityCalculator.calculateExponentialCpuCores(2, 3), emulatedPlan.getNodeCoresRequired(0));
        assertEquals(2L * ComplexityCalculator.calculateVirtualizedFeCost(100L, 25_000),
                emulatedPlan.getNodeFeTotalCost(0));
        assertEquals(1, emulatedPlan.getVirtualNodeCount());
        assertEquals(0, emulatedPlan.getExternalNodeCount());

        // Unload kernel -> automatic fallback to EXTERNAL_GATE.
        assertTrue(research.unloadKernel((short) 5, compute));
        CompiledCraftingPlan unloadedPlan = compiler.compile(3L, ALLOY, 1L, recipes, storage, compute, research);
        assertEquals(CompileStatus.OK, unloadedPlan.getCompileStatus());
        assertEquals(NodeExecutionKind.EXTERNAL_GATE, unloadedPlan.getNodeKind(0));

        // Modpack reload disables kernel -> SUSPENDED -> still falls back to EXTERNAL_GATE.
        assertTrue(research.loadKernel((short) 5, compute));
        EmulationKernelSpec disabled = new EmulationKernelSpec(
                (short) 5, EnergyClass.CLASS_B_CATALYST_FLUID, ResearchTier.TIER_2_RECIPE_ANALYSIS,
                false, false, 10L, 256L, 25_000, 100, 3
        );
        research.applyConfigUpdate(disabled, compute);
        assertEquals(KernelStatus.SUSPENDED, research.getKernelStatus((short) 5));
        CompiledCraftingPlan suspendedPlan = compiler.compile(4L, ALLOY, 1L, recipes, storage, compute, research);
        assertEquals(CompileStatus.OK, suspendedPlan.getCompileStatus());
        assertEquals(NodeExecutionKind.EXTERNAL_GATE, suspendedPlan.getNodeKind(0));

        // Remove external gate binding -> NO_EXTERNAL_GATE.
        recipes.register(new RecipeEntry(
                42, (short) 5, 0L, new long[]{RAW_DUST}, new long[]{2}, ALLOY, 1, 2, 10, 100L, 40, 32L
        ));
        CompiledCraftingPlan noGatePlan = compiler.compile(5L, ALLOY, 1L, recipes, storage, compute, research);
        assertEquals(CompileStatus.NO_EXTERNAL_GATE, noGatePlan.getCompileStatus());
    }

    @Test
    void compilerUsesCustomKernelCpuCoreExponentBps() {
        StoragePool storage = new StoragePool();
        StoragePartition drive = new StoragePartition(1L, ResourceKind.ITEM, 10_000L, 10, 100);
        storage.mount(drive);
        storage.insert(RAW_DUST, 10L, false);

        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(64, 1, 0, 0, 8_192L, 2, 200L, 50L, 0);

        ResearchManager research = new ResearchManager();
        EmulationKernelSpec kernel = new EmulationKernelSpec(
                (short) 7, EnergyClass.CLASS_A_MATERIAL_FE, ResearchTier.TIER_1_DIRECT,
                true, false, 10L, 256L, 20_000, 100, 3, 13_500
        );
        assertEquals(13_500, kernel.getCpuCoreExponentBps());
        assertEquals(13_500, kernel.cpuCoreExponentBps());
        research.registerKernel(kernel);
        assertEquals(ResearchStartResult.OK, research.startHardwareAnalysis((short) 7, compute));
        assertTrue(research.tick(compute, true));

        RecipeTable recipes = new RecipeTable();
        recipes.register(new RecipeEntry(
                99, (short) 7, 0L, new long[]{RAW_DUST}, new long[]{2}, ALLOY, 1, 4, 10, 100L, 40, 32L
        ));

        CompiledCraftingPlan plan = new CraftingGraphCompiler()
                .compile(1L, ALLOY, 1L, recipes, storage, compute, research);
        assertEquals(CompileStatus.OK, plan.getCompileStatus());
        assertEquals(NodeExecutionKind.VIRTUAL_EMULATED, plan.getNodeKind(0));
        assertEquals(ComplexityCalculator.calculateExponentialCpuCores(4, 3, 13_500),
                plan.getNodeCoresRequired(0));
    }

    @Test
    void reversibleCompressionRingsDoNotBreakCompositeRecipes() {
        long redstone = ResourceKey.pack(ResourceKind.ITEM, 12L);
        long redstoneBlock = ResourceKey.pack(ResourceKind.ITEM, 13L);
        long quartz = ResourceKey.pack(ResourceKind.ITEM, 14L);
        long quartzBlock = ResourceKey.pack(ResourceKind.ITEM, 15L);
        long accessPoint = ResourceKey.pack(ResourceKind.ITEM, 16L);
        long ironOre = ResourceKey.pack(ResourceKind.ITEM, 17L);

        RecipeTable recipes = new RecipeTable();
        // Register decompression recipes BEFORE compression inverses to exercise counterpart reordering.
        recipes.register(new RecipeEntry(1, (short) 0, 0L, new long[]{IRON_BLOCK}, new long[]{1}, IRON_INGOT, 9, 1, 2, 0L, 5, 4L));
        recipes.register(new RecipeEntry(2, (short) 0, 0L, new long[]{redstoneBlock}, new long[]{1}, redstone, 9, 1, 2, 0L, 5, 4L));
        recipes.register(new RecipeEntry(3, (short) 0, 0L, new long[]{quartzBlock}, new long[]{1}, quartz, 4, 1, 2, 0L, 5, 4L));
        recipes.register(new RecipeEntry(4, (short) 0, 0L, new long[]{IRON_INGOT}, new long[]{9}, IRON_BLOCK, 1, 1, 2, 0L, 5, 4L));
        recipes.register(new RecipeEntry(5, (short) 0, 0L, new long[]{redstone}, new long[]{9}, redstoneBlock, 1, 1, 2, 0L, 5, 4L));
        recipes.register(new RecipeEntry(6, (short) 0, 0L, new long[]{quartz}, new long[]{4}, quartzBlock, 1, 1, 2, 0L, 5, 4L));
        recipes.register(new RecipeEntry(7, (short) 0, 0L,
                new long[]{IRON_INGOT, redstone, quartz}, new long[]{4, 2, 1}, accessPoint, 1, 1, 10, 0L, 10, 8L));

        assertFalse(recipes.hasPositiveResourceCycle());

        StoragePool storage = new StoragePool();
        StoragePartition drive = new StoragePartition(1L, ResourceKind.ITEM, 10_000L, 10, 100);
        storage.mount(drive);
        storage.insert(IRON_INGOT, 4L, false);
        storage.insert(redstone, 2L, false);
        storage.insert(quartz, 1L, false);

        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(8, 1, 0, 0, 4_096L, 1, 50L, 50L, 0);
        ResearchManager research = new ResearchManager();
        CraftingGraphCompiler compiler = new CraftingGraphCompiler();

        // In stock -> OK.
        CompiledCraftingPlan inStock = compiler.compile(1L, accessPoint, 1L, recipes, storage, compute, research);
        assertEquals(CompileStatus.OK, inStock.getCompileStatus());
        assertEquals(1, inStock.getNodeCount());
        assertEquals(7, inStock.getNodeRecipeId(0));

        // Out of stock -> MISSING_RAW_MATERIALS reporting missing Iron Ingot (never CYCLE_DETECTED).
        storage.extract(IRON_INGOT, 4L, false);
        storage.extract(redstone, 2L, false);
        storage.extract(quartz, 1L, false);
        CompiledCraftingPlan outOfStock = compiler.compile(2L, accessPoint, 1L, recipes, storage, compute, research);
        assertEquals(CompileStatus.MISSING_RAW_MATERIALS, outOfStock.getCompileStatus());
        long missingIron = 0L;
        for (int i = 0; i < outOfStock.getRawInputCount(); i++) {
            if (outOfStock.getRawInputKey(i) == IRON_INGOT) {
                missingIron = outOfStock.getRawInputMissing(i);
            }
        }
        assertEquals(4L, missingIron);

        // Registering a non-decompression Iron Ingot recipe pushes decompression to the back.
        RecipeTable ordered = new RecipeTable();
        ordered.register(new RecipeEntry(10, (short) 0, 0L, new long[]{IRON_BLOCK}, new long[]{1}, IRON_INGOT, 9, 1, 2, 0L, 5, 4L));
        ordered.register(new RecipeEntry(11, (short) 0, 0L, new long[]{ironOre}, new long[]{1}, IRON_INGOT, 1, 1, 2, 0L, 5, 4L));
        // Before inverse compression recipe is registered, original order is preserved.
        assertEquals(10, ordered.getRecipesForOutput(IRON_INGOT)[0]);
        assertEquals(11, ordered.getRecipesForOutput(IRON_INGOT)[1]);
        // Once inverse compression recipe is registered, decompression moves to the back.
        ordered.register(new RecipeEntry(12, (short) 0, 0L, new long[]{IRON_INGOT}, new long[]{9}, IRON_BLOCK, 1, 1, 2, 0L, 5, 4L));
        int[] reordered = ordered.getRecipesForOutput(IRON_INGOT);
        assertEquals(2, reordered.length);
        assertEquals(11, reordered[0]);
        assertEquals(10, reordered[1]);
        assertEquals(0, ordered.getRecipesForOutput(accessPoint).length);
    }

    @Test
    void estimatedTotalTicksScalesWithGpuBatchMultiplierAndComputeScale() {
        long outputItem = ResourceKey.pack(ResourceKind.ITEM, 40L);
        long extOutput = ResourceKey.pack(ResourceKind.ITEM, 41L);

        RecipeTable recipes = new RecipeTable();
        recipes.register(new RecipeEntry(1, (short) 0, 0L, new long[]{RAW_DUST}, new long[]{1}, outputItem, 1, 1, 20, 0L, 10, 8L));
        recipes.register(new RecipeEntry(2, (short) 0, 777L, new long[]{RAW_DUST}, new long[]{1}, extOutput, 1, 1, 20, 0L, 10, 8L));

        StoragePool storage = new StoragePool();
        storage.mount(new StoragePartition(1L, ResourceKind.ITEM, 10_000L, 10, 100));
        storage.insert(RAW_DUST, 1_000L, false);

        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(8, 1, 0, 0, 4_096L, 192, 1_000L, 50L, 0);
        ResearchManager research = new ResearchManager();
        CraftingGraphCompiler compiler = new CraftingGraphCompiler();

        // 192 batches of a 20-tick virtual recipe at batchMultiplier = 192 -> 20 ticks (1s), not 3840.
        CompiledCraftingPlan plan192 = compiler.compile(1L, outputItem, 192L, recipes, storage, compute, research);
        assertEquals(CompileStatus.OK, plan192.getCompileStatus());
        assertEquals(20L, plan192.getEstimatedTotalTicks());

        // 193 batches -> 2 rounds -> 40 ticks.
        CompiledCraftingPlan plan193 = compiler.compile(2L, outputItem, 193L, recipes, storage, compute, research);
        assertEquals(CompileStatus.OK, plan193.getCompileStatus());
        assertEquals(40L, plan193.getEstimatedTotalTicks());

        // External gate recipe stays unbatched at 1x -> 192 * 20 = 3840 ticks.
        CompiledCraftingPlan extPlan = compiler.compile(3L, extOutput, 192L, recipes, storage, compute, research);
        assertEquals(CompileStatus.OK, extPlan.getCompileStatus());
        assertEquals(3840L, extPlan.getEstimatedTotalTicks());

        // CraftingJobManager.estimateRemainingTicks matches compiler estimate at start and shrinks with ticks.
        CraftingJobManager jobs = new CraftingJobManager(1L, 4, storage, compute);
        long jobId = jobs.startJob(plan192, storage, compute, recipes, research);
        assertTrue(jobId > 0L);
        assertEquals(20L, jobs.estimateRemainingTicks(0, compute));
        jobs.tick(storage, compute, null, null, true);
        assertEquals(19L, jobs.estimateRemainingTicks(0, compute));

        // Thermal throttling (scale = 0.5): batchMult = floor(192 * 0.5) = 96 -> 2 rounds * 20 = 40 -> / 0.5 = 80 ticks.
        compute.setEffectiveComputeScale(0.5);
        CompiledCraftingPlan throttled = compiler.compile(4L, outputItem, 192L, recipes, storage, compute, research);
        assertEquals(CompileStatus.OK, throttled.getCompileStatus());
        assertEquals(80L, throttled.getEstimatedTotalTicks());
    }
}
