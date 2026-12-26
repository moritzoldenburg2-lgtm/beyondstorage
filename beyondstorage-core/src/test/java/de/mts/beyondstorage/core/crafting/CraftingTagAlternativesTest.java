package de.mts.beyondstorage.core.crafting;

import de.mts.beyondstorage.core.compute.ComputePoolState;
import de.mts.beyondstorage.core.research.ResearchManager;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CraftingTagAlternativesTest {
    private static final long ACACIA_LOG = ResourceKey.pack(ResourceKind.ITEM, 10L);
    private static final long BIRCH_LOG = ResourceKey.pack(ResourceKind.ITEM, 11L);
    private static final long OAK_LOG = ResourceKey.pack(ResourceKind.ITEM, 12L);
    private static final long STRIPPED_OAK_LOG = ResourceKey.pack(ResourceKind.ITEM, 13L);

    private static final long ACACIA_PLANKS = ResourceKey.pack(ResourceKind.ITEM, 20L);
    private static final long BIRCH_PLANKS = ResourceKey.pack(ResourceKind.ITEM, 21L);
    private static final long OAK_PLANKS = ResourceKey.pack(ResourceKind.ITEM, 22L);

    private static final long STICKS = ResourceKey.pack(ResourceKind.ITEM, 30L);
    private static final long WOODEN_PICKAXE = ResourceKey.pack(ResourceKind.ITEM, 40L);

    @Test
    void recipeEntryValidatesAlternativeSlicesAndPreservesBackwardCompatibility() {
        RecipeEntry legacy = new RecipeEntry(
                1, (short) 0, 0L, new long[]{OAK_LOG}, new long[]{1}, OAK_PLANKS, 4, 1, 2, 0L, 5, 8L
        );
        assertFalse(legacy.hasInputAlternatives());
        assertEquals(1, legacy.getInputAlternativeCount(0));
        assertEquals(OAK_LOG, legacy.getInputAlternativeKey(0, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> legacy.getInputAlternativeKey(0, 1));

        RecipeEntry withAlts = new RecipeEntry(
                2,
                (short) 0,
                0L,
                new long[]{ACACIA_PLANKS, STICKS},
                new long[]{3, 2},
                new int[]{0, 3, 4},
                new long[]{ACACIA_PLANKS, BIRCH_PLANKS, OAK_PLANKS, STICKS},
                null,
                WOODEN_PICKAXE,
                1,
                1,
                4,
                0L,
                10,
                16L
        );
        assertTrue(withAlts.hasInputAlternatives());
        assertEquals(3, withAlts.getInputAlternativeCount(0));
        assertEquals(ACACIA_PLANKS, withAlts.getInputAlternativeKey(0, 0));
        assertEquals(BIRCH_PLANKS, withAlts.getInputAlternativeKey(0, 1));
        assertEquals(OAK_PLANKS, withAlts.getInputAlternativeKey(0, 2));
        assertEquals(1, withAlts.getInputAlternativeCount(1));
        assertEquals(STICKS, withAlts.getInputAlternativeKey(1, 0));

        // Reject mismatched or empty slices.
        assertThrows(IllegalArgumentException.class, () -> new RecipeEntry(
                3, (short) 0, 0L, new long[]{OAK_LOG}, new long[]{1},
                new int[]{0}, new long[]{OAK_LOG}, null, OAK_PLANKS, 4, 1, 2, 0L, 5, 8L
        ));
        assertThrows(IllegalArgumentException.class, () -> new RecipeEntry(
                4, (short) 0, 0L, new long[]{OAK_LOG}, new long[]{1},
                new int[]{0, 0}, new long[0], null, OAK_PLANKS, 4, 1, 2, 0L, 5, 8L
        ));
        assertThrows(IllegalArgumentException.class, () -> new RecipeEntry(
                5, (short) 0, 0L, new long[]{OAK_LOG}, new long[]{1},
                new int[]{0, 1}, null, null, OAK_PLANKS, 4, 1, 2, 0L, 5, 8L
        ));
    }

    @Test
    void compilesAndExecutesWoodenPickaxeFromOakLogsWhenAcaciaIsPrimaryTagRepresentative() {
        RecipeTable recipes = buildWoodCraftingTable();

        StoragePool storage = new StoragePool();
        storage.mount(new StoragePartition(1L, ResourceKind.ITEM, 10_000L, 10, 100));
        // ONLY oak_log is in stock (acacia_log == 0, birch_log == 0, all planks == 0).
        storage.insert(OAK_LOG, 10L, false);

        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(8, 1, 0, 0, 4_096L, 2, 100L, 100L, 0);
        ResearchManager research = new ResearchManager();

        CraftingGraphCompiler compiler = new CraftingGraphCompiler();
        CompiledCraftingPlan plan = compiler.compile(1L, WOODEN_PICKAXE, 1L, recipes, storage, compute, research);

        assertEquals(CompileStatus.OK, plan.getCompileStatus());
        assertEquals(3, plan.getNodeCount());
        // Topological order: Oak Planks (recipe 3) -> Sticks (recipe 4) -> Wooden Pickaxe (recipe 5).
        assertEquals(3, plan.getNodeRecipeId(0));
        assertEquals(OAK_PLANKS, plan.getNodeOutputKey(0));
        assertEquals(2L, plan.getNodeCraftBatches(0)); // 2 oak_log -> 8 oak_planks (3 for pickaxe + 2 for sticks, 3 surplus)
        assertEquals(4, plan.getNodeRecipeId(1));
        assertEquals(STICKS, plan.getNodeOutputKey(1));
        assertEquals(1L, plan.getNodeCraftBatches(1));
        assertEquals(5, plan.getNodeRecipeId(2));
        assertEquals(WOODEN_PICKAXE, plan.getNodeOutputKey(2));
        assertEquals(1L, plan.getNodeCraftBatches(2));

        assertEquals(1, plan.getRawInputCount());
        assertEquals(OAK_LOG, plan.getRawInputKey(0));
        assertEquals(2L, plan.getRawInputRequired(0));
        assertEquals(0L, plan.getRawInputMissing(0));

        // Execute full job through CraftingJobManager to completion and verify wooden_pickaxe is deposited!
        CraftingJobManager jobs = new CraftingJobManager(1L, 8, storage, compute);
        long jobId = jobs.startJob(plan, storage, compute, recipes, research);
        assertTrue(jobId > 0L);
        assertEquals(8L, storage.getAmount(OAK_LOG)); // 2 oak_log moved to escrow

        int guard = 0;
        while (jobs.getJobStatus(jobId) != JobStatus.COMPLETED && guard++ < 20) {
            jobs.tick(storage, compute, null, null, true);
        }
        assertEquals(JobStatus.COMPLETED, jobs.getJobStatus(jobId));
        assertEquals(1L, storage.getAmount(WOODEN_PICKAXE));
        assertEquals(8L, storage.getAmount(OAK_LOG));
        assertEquals(0L, storage.getAmount(ACACIA_LOG));
    }

    @Test
    void prefersDirectPlankStockAndPrefersCraftableOakOverUncraftablePartialBirchPlank() {
        RecipeTable recipes = buildWoodCraftingTable();
        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(8, 1, 0, 0, 4_096L, 2, 100L, 100L, 0);
        ResearchManager research = new ResearchManager();
        CraftingGraphCompiler compiler = new CraftingGraphCompiler();

        // Case A: 5 Birch Planks directly in stock -> skips log-to-plank node entirely and uses Birch Planks!
        StoragePool directStock = new StoragePool();
        directStock.mount(new StoragePartition(1L, ResourceKind.ITEM, 10_000L, 10, 100));
        directStock.insert(BIRCH_PLANKS, 5L, false);
        directStock.insert(OAK_LOG, 100L, false);

        CompiledCraftingPlan directPlan = compiler.compile(
                10L, WOODEN_PICKAXE, 1L, recipes, directStock, compute, research
        );
        assertEquals(CompileStatus.OK, directPlan.getCompileStatus());
        assertEquals(2, directPlan.getNodeCount()); // Only Sticks -> Wooden Pickaxe
        assertEquals(1, directPlan.getRawInputCount());
        assertEquals(BIRCH_PLANKS, directPlan.getRawInputKey(0));
        assertEquals(5L, directPlan.getRawInputRequired(0));

        // Case B: 1 Birch Plank (insufficient for 3 needed, 0 Birch Logs) vs 0 Oak Planks + 10 Oak Logs ->
        // Craftability priority chooses Oak Planks so the Wooden Pickaxe compiles to OK!
        StoragePool mixedStock = new StoragePool();
        mixedStock.mount(new StoragePartition(1L, ResourceKind.ITEM, 10_000L, 10, 100));
        mixedStock.insert(BIRCH_PLANKS, 1L, false);
        mixedStock.insert(OAK_LOG, 10L, false);

        CompiledCraftingPlan craftablePlan = compiler.compile(
                11L, WOODEN_PICKAXE, 1L, recipes, mixedStock, compute, research
        );
        assertEquals(CompileStatus.OK, craftablePlan.getCompileStatus());
        assertEquals(1, craftablePlan.getRawInputCount());
        assertEquals(OAK_LOG, craftablePlan.getRawInputKey(0));
        assertEquals(2L, craftablePlan.getRawInputRequired(0));

        // Case C: Empty storage falls back cleanly to primary alternative (ACACIA_LOG) with MISSING_RAW_MATERIALS.
        StoragePool emptyStock = new StoragePool();
        emptyStock.mount(new StoragePartition(1L, ResourceKind.ITEM, 10_000L, 10, 100));
        CompiledCraftingPlan emptyPlan = compiler.compile(
                12L, WOODEN_PICKAXE, 1L, recipes, emptyStock, compute, research
        );
        assertEquals(CompileStatus.MISSING_RAW_MATERIALS, emptyPlan.getCompileStatus());
        assertEquals(1, emptyPlan.getRawInputCount());
        assertEquals(ACACIA_LOG, emptyPlan.getRawInputKey(0));
        assertEquals(2L, emptyPlan.getRawInputMissing(0));
    }

    private static RecipeTable buildWoodCraftingTable() {
        RecipeTable recipes = new RecipeTable();
        // 1: acacia_log -> 4 acacia_planks
        recipes.register(new RecipeEntry(
                1, (short) 0, 0L, new long[]{ACACIA_LOG}, new long[]{1}, ACACIA_PLANKS, 4, 1, 2, 0L, 5, 8L
        ));
        // 2: birch_log -> 4 birch_planks
        recipes.register(new RecipeEntry(
                2, (short) 0, 0L, new long[]{BIRCH_LOG}, new long[]{1}, BIRCH_PLANKS, 4, 1, 2, 0L, 5, 8L
        ));
        // 3: #oak_logs (stripped_oak_log primary, oak_log alternative) -> 4 oak_planks
        recipes.register(new RecipeEntry(
                3,
                (short) 0,
                0L,
                new long[]{STRIPPED_OAK_LOG},
                new long[]{1},
                new int[]{0, 2},
                new long[]{STRIPPED_OAK_LOG, OAK_LOG},
                null,
                OAK_PLANKS,
                4,
                1,
                2,
                0L,
                5,
                8L
        ));
        // 4: 2 #planks (acacia_planks primary, birch_planks, oak_planks) -> 4 sticks
        recipes.register(new RecipeEntry(
                4,
                (short) 0,
                0L,
                new long[]{ACACIA_PLANKS},
                new long[]{2},
                new int[]{0, 3},
                new long[]{ACACIA_PLANKS, BIRCH_PLANKS, OAK_PLANKS},
                null,
                STICKS,
                4,
                1,
                2,
                0L,
                5,
                8L
        ));
        // 5: 3 #planks + 2 sticks -> 1 wooden_pickaxe
        recipes.register(new RecipeEntry(
                5,
                (short) 0,
                0L,
                new long[]{ACACIA_PLANKS, STICKS},
                new long[]{3, 2},
                new int[]{0, 3, 4},
                new long[]{ACACIA_PLANKS, BIRCH_PLANKS, OAK_PLANKS, STICKS},
                null,
                WOODEN_PICKAXE,
                1,
                1,
                4,
                0L,
                10,
                16L
        ));
        return recipes;
    }
}
