package de.mts.beyondstorage.core.crafting;

import de.mts.beyondstorage.core.compute.ComputePoolState;
import de.mts.beyondstorage.core.research.EmulationKernelSpec;
import de.mts.beyondstorage.core.research.EnergyClass;
import de.mts.beyondstorage.core.research.ResearchManager;
import de.mts.beyondstorage.core.research.ResearchStartResult;
import de.mts.beyondstorage.core.research.ResearchTier;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CraftingCatalystAndShutdownTest {
    private static final long SILICON = ResourceKey.pack(ResourceKind.ITEM, 100L);
    private static final long DIE_STAMP = ResourceKey.pack(ResourceKind.ITEM, 101L);
    private static final long WAFER = ResourceKey.pack(ResourceKind.ITEM, 102L);
    private static final long ORE = ResourceKey.pack(ResourceKind.ITEM, 103L);
    private static final long DUST = ResourceKey.pack(ResourceKind.ITEM, 104L);

    @Test
    void recipeEntryHandlesOptionalCatalystsDefensively() {
        RecipeEntry noCat = new RecipeEntry(
                1, (short) 0, 0L, new long[]{SILICON}, new long[]{2}, WAFER, 1, 1, 2, 0L, 10, 8L
        );
        assertEquals(0, noCat.getCatalystCount());
        assertEquals(0, noCat.getCatalystKeys().length);

        long[] catalysts = new long[]{DIE_STAMP};
        RecipeEntry withCat = new RecipeEntry(
                2, (short) 0, 0L, new long[]{SILICON}, new long[]{2}, catalysts, WAFER, 1, 1, 2, 0L, 10, 8L
        );
        catalysts[0] = ORE; // mutate caller array
        assertEquals(1, withCat.getCatalystCount());
        assertEquals(DIE_STAMP, withCat.getCatalystKey(0));
        long[] copy = withCat.getCatalystKeys();
        copy[0] = DUST; // mutate returned copy
        assertEquals(DIE_STAMP, withCat.getCatalystKey(0));

        RecipeEntry nullCat = new RecipeEntry(
                3, (short) 0, 0L, new long[]{SILICON}, new long[]{2}, null, WAFER, 1, 1, 2, 0L, 10, 8L
        );
        assertEquals(0, nullCat.getCatalystCount());

        assertThrows(IllegalArgumentException.class, () -> new RecipeEntry(
                4, (short) 0, 0L, new long[]{SILICON}, new long[]{2}, new long[]{ResourceKey.EMPTY},
                WAFER, 1, 1, 2, 0L, 10, 8L
        ));
    }

    @Test
    void catalystRequiredAbortsCleanlyWhenMissingAndIsNeverConsumedWhenPresent() {
        StoragePool storage = new StoragePool();
        storage.mount(new StoragePartition(1L, ResourceKind.ITEM, 10_000L, 0, 100));
        storage.insert(SILICON, 20L, false);

        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(8, 1, 0, 0, 4_096L, 2, 100L, 50L, 0);
        ResearchManager research = new ResearchManager();

        RecipeTable recipes = new RecipeTable();
        recipes.register(new RecipeEntry(
                10, (short) 0, 0L,
                new long[]{SILICON}, new long[]{4},
                new long[]{DIE_STAMP},
                WAFER, 2, 1, 2, 0L, 15, 16L
        ));

        CraftingGraphCompiler compiler = new CraftingGraphCompiler();
        CompiledCraftingPlan plan = compiler.compile(1L, WAFER, 2L, recipes, storage, compute, research);
        assertEquals(CompileStatus.OK, plan.getCompileStatus());

        CraftingJobManager jobs = new CraftingJobManager(1L);
        // Catalyst missing -> returns 0L and mutates zero state.
        assertEquals(0L, jobs.startJob(plan, storage, compute, recipes, research));
        assertEquals(20L, storage.getAmount(SILICON));
        assertEquals(0L, storage.getAmount(WAFER));
        assertEquals(0L, compute.getActivePlanRamMb());
        assertEquals(0, compute.getAllocatedHighClockCores());
        assertEquals(0, jobs.getActiveJobCount());

        // Add catalyst -> job starts, completes, and catalyst count is unchanged.
        storage.insert(DIE_STAMP, 1L, false);
        long jobId = jobs.startJob(plan, storage, compute, recipes, research);
        assertTrue(jobId > 0L);
        assertEquals(16L, storage.getAmount(SILICON));
        assertEquals(1L, storage.getAmount(DIE_STAMP));

        assertEquals(0, jobs.tick(storage, compute, null, null, true));
        assertEquals(1, jobs.tick(storage, compute, null, null, true));
        assertEquals(JobStatus.COMPLETED, jobs.getJobStatus(jobId));
        assertEquals(2L, storage.getAmount(WAFER));
        assertEquals(1L, storage.getAmount(DIE_STAMP)); // preserved!
        assertEquals(16L, storage.getAmount(SILICON));
        assertEquals(0L, compute.getActivePlanRamMb());
        assertEquals(0, compute.getAllocatedHighClockCores());
    }

    @Test
    void manualExternalGateRecipeWithZeroKernelCompilesAsExternalGateWithoutFalseDupeCycle() {
        StoragePool storage = new StoragePool();
        storage.mount(new StoragePartition(1L, ResourceKind.ITEM, 10_000L, 0, 100));
        storage.insert(ORE, 10L, false);

        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(8, 1, 0, 0, 4_096L, 2, 100L, 50L, 0);
        ResearchManager research = new ResearchManager();

        RecipeTable recipes = new RecipeTable();
        // Manual external machine recipe: kernelId == 0 && externalGateId == 555L.
        // Ore -> 2 Dust (external), paired with 1 Dust -> 1 Ore (virtual) must NOT be treated as a virtual dupe cycle.
        recipes.register(new RecipeEntry(
                1, (short) 0, 555L, new long[]{ORE}, new long[]{1}, DUST, 2, 1, 4, 20L, 30, 16L
        ));
        recipes.register(new RecipeEntry(
                2, (short) 0, 0L, new long[]{DUST}, new long[]{1}, ORE, 1, 1, 2, 0L, 10, 8L
        ));

        assertFalse(recipes.hasPositiveResourceCycle());
        assertFalse(recipes.hasPositiveResourceCycle(research));

        CompiledCraftingPlan plan = new CraftingGraphCompiler()
                .compile(1L, DUST, 2L, recipes, storage, compute, research);
        assertEquals(CompileStatus.OK, plan.getCompileStatus());
        assertEquals(1, plan.getNodeCount());
        assertEquals(NodeExecutionKind.EXTERNAL_GATE, plan.getNodeKind(0));
        assertEquals(555L, plan.getNodeExternalGateId(0));
        assertEquals(0, plan.getVirtualNodeCount());
        assertEquals(1, plan.getExternalNodeCount());
    }

    @Test
    void externalNodeCompletedAlreadyDepositedDoesNotDoubleDepositAndFailedRollsBackEscrow() {
        StoragePool storage = new StoragePool();
        storage.mount(new StoragePartition(1L, ResourceKind.ITEM, 10_000L, 0, 100));
        storage.insert(ORE, 20L, false);

        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(8, 1, 0, 0, 4_096L, 1, 100L, 50L, 0);
        ResearchManager research = new ResearchManager();

        RecipeTable recipes = new RecipeTable();
        recipes.register(new RecipeEntry(
                1, (short) 0, 700L, new long[]{ORE}, new long[]{2}, DUST, 4, 1, 2, 10L, 20, 16L
        ));

        CompiledCraftingPlan plan = new CraftingGraphCompiler()
                .compile(1L, DUST, 4L, recipes, storage, compute, research);
        assertEquals(CompileStatus.OK, plan.getCompileStatus());

        CraftingJobManager jobs = new CraftingJobManager(1L);
        long job1 = jobs.startJob(plan, storage, compute, recipes, research);
        assertTrue(job1 > 0L);
        assertEquals(18L, storage.getAmount(ORE));

        // Simulate bridge already depositing output into StoragePool.
        storage.insert(DUST, 4L, false);
        assertTrue(jobs.onExternalNodeCompleted(job1, 1L, storage, compute, true));
        assertEquals(JobStatus.COMPLETED, jobs.getJobStatus(job1));
        assertEquals(4L, storage.getAmount(DUST)); // NOT 8!
        assertEquals(0L, compute.getActivePlanRamMb());
        assertEquals(0, compute.getAllocatedHighClockCores());

        // Overload with outputAlreadyDeposited = false still deposits normally.
        long job2 = jobs.startJob(plan, storage, compute, recipes, research);
        assertTrue(job2 > 0L);
        assertEquals(16L, storage.getAmount(ORE));
        assertTrue(jobs.onExternalNodeCompleted(job2, 1L, storage, compute, false));
        assertEquals(JobStatus.COMPLETED, jobs.getJobStatus(job2));
        assertEquals(8L, storage.getAmount(DUST));

        // onExternalNodeFailed rolls back escrow and frees RAM/cores.
        long job3 = jobs.startJob(plan, storage, compute, recipes, research);
        assertTrue(job3 > 0L);
        assertEquals(14L, storage.getAmount(ORE));
        assertEquals(16L, compute.getActivePlanRamMb());
        assertTrue(jobs.onExternalNodeFailed(job3, storage, compute));
        assertEquals(JobStatus.IDLE, jobs.getJobStatus(job3));
        assertEquals(16L, storage.getAmount(ORE)); // refunded!
        assertEquals(0L, compute.getActivePlanRamMb());
        assertEquals(0, compute.getAllocatedHighClockCores());
    }

    @Test
    void cancelAllJobsRefundsAllEscrowAndCopyActiveJobIdsTracksActiveJobs() {
        StoragePool storage = new StoragePool();
        storage.mount(new StoragePartition(1L, ResourceKind.ITEM, 10_000L, 0, 100));
        storage.insert(SILICON, 50L, false);

        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(8, 1, 0, 0, 4_096L, 1, 100L, 50L, 0);
        ResearchManager research = new ResearchManager();

        RecipeTable recipes = new RecipeTable();
        recipes.register(new RecipeEntry(
                1, (short) 0, 0L, new long[]{SILICON}, new long[]{5}, WAFER, 1, 1, 10, 0L, 10, 16L
        ));
        recipes.register(new RecipeEntry(
                2, (short) 0, 888L, new long[]{SILICON}, new long[]{7}, DUST, 1, 1, 10, 0L, 10, 16L
        ));

        CraftingGraphCompiler compiler = new CraftingGraphCompiler();
        CompiledCraftingPlan virtPlan = compiler.compile(1L, WAFER, 1L, recipes, storage, compute, research);
        CompiledCraftingPlan extPlan = compiler.compile(2L, DUST, 1L, recipes, storage, compute, research);

        CraftingJobManager jobs = new CraftingJobManager(1L);
        long j1 = jobs.startJob(virtPlan, storage, compute, recipes, research);
        long j2 = jobs.startJob(virtPlan, storage, compute, recipes, research);
        long j3 = jobs.startJob(extPlan, storage, compute, recipes, research);
        assertEquals(3, jobs.getActiveJobCount());
        assertEquals(33L, storage.getAmount(SILICON)); // 50 - 5 - 5 - 7
        assertEquals(48L, compute.getActivePlanRamMb());

        // Move j3 into CHUNK_PAUSED to confirm cancelAllJobs covers paused states too.
        ExternalGateRegistry gates = new ExternalGateRegistry();
        jobs.tick(storage, compute, gates, null, true);
        assertEquals(JobStatus.CHUNK_PAUSED, jobs.getJobStatus(j3));

        long[] smallOut = new long[2];
        assertEquals(2, jobs.copyActiveJobIds(smallOut));

        long[] allOut = new long[8];
        int count = jobs.copyActiveJobIds(allOut);
        assertEquals(3, count);
        Set<Long> idSet = new HashSet<>();
        for (int i = 0; i < count; i++) {
            idSet.add(allOut[i]);
        }
        assertEquals(Set.of(j1, j2, j3), idSet);

        assertEquals(3, jobs.cancelAllJobs(storage, compute));
        assertEquals(0, jobs.getActiveJobCount());
        assertEquals(0, jobs.copyActiveJobIds(allOut));
        assertEquals(50L, storage.getAmount(SILICON)); // 100% refunded!
        assertEquals(0L, compute.getActivePlanRamMb());
        assertEquals(0, compute.getAllocatedHighClockCores());
        assertEquals(0, jobs.cancelAllJobs(storage, compute));
    }

    @Test
    void pinnedPlanCacheIndexedGettersAndFindValidPinnedPlanAndRecipeTableHelpers() {
        StoragePool storage = new StoragePool();
        storage.mount(new StoragePartition(1L, ResourceKind.ITEM, 10_000L, 0, 100));
        storage.insert(SILICON, 100L, false);

        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(8, 1, 0, 0, 4_096L, 2, 200L, 50L, 0);

        ResearchManager research = new ResearchManager();
        research.registerKernel(new EmulationKernelSpec(
                (short) 3, EnergyClass.CLASS_A_MATERIAL_FE, ResearchTier.TIER_1_DIRECT,
                true, false, 10L, 64L, 20_000, 10, 1
        ));
        assertEquals(ResearchStartResult.OK, research.startHardwareAnalysis((short) 3, compute));
        assertTrue(research.tick(compute, true));

        RecipeTable recipes = new RecipeTable();
        recipes.register(new RecipeEntry(
                11, (short) 0, 0L, new long[]{SILICON}, new long[]{1}, WAFER, 1, 1, 2, 0L, 5, 16L
        ));
        recipes.register(new RecipeEntry(
                22, (short) 3, 999L, new long[]{SILICON}, new long[]{2}, DUST, 1, 1, 2, 10L, 5, 16L
        ));

        // RecipeTable helpers.
        assertEquals(2, recipes.getRegisteredCount());
        int[] ids = new int[4];
        int copied = recipes.copyRecipeIds(ids);
        assertEquals(2, copied);
        int[] sortedIds = Arrays.copyOf(ids, copied);
        Arrays.sort(sortedIds);
        assertEquals(11, sortedIds[0]);
        assertEquals(22, sortedIds[1]);

        int[] limited = new int[1];
        assertEquals(1, recipes.copyRecipeIds(limited));

        Set<Integer> visited = new HashSet<>();
        recipes.forEachRecipe(entry -> visited.add(entry.getRecipeId()));
        assertEquals(Set.of(11, 22), visited);

        // PinnedPlanCache helpers.
        CraftingGraphCompiler compiler = new CraftingGraphCompiler();
        CompiledCraftingPlan waferPlan = compiler.compile(1L, WAFER, 2L, recipes, storage, compute, research);
        CompiledCraftingPlan dustPlan = compiler.compile(2L, DUST, 1L, recipes, storage, compute, research);

        PinnedPlanCache cache = new PinnedPlanCache();
        assertTrue(cache.pin(waferPlan, compute));
        assertTrue(cache.pin(dustPlan, compute));
        assertEquals(2, cache.getPinnedCount());
        assertSame(waferPlan, cache.getPinnedAt(0));
        assertSame(dustPlan, cache.getPinnedAt(1));
        assertThrows(IndexOutOfBoundsException.class, () -> cache.getPinnedAt(2));
        assertThrows(IndexOutOfBoundsException.class, () -> cache.getPinnedAt(-1));

        assertSame(waferPlan, cache.findValidPinnedPlan(WAFER, 2L, recipes, research));
        assertNull(cache.findValidPinnedPlan(WAFER, 3L, recipes, research));
        assertNotNull(cache.findValidPinnedPlan(DUST, 1L, recipes, research));

        // Unloading kernel invalidates dustPlan (kernel-dependent) but keeps waferPlan valid.
        assertTrue(research.unloadKernel((short) 3, compute));
        assertNull(cache.findValidPinnedPlan(DUST, 1L, recipes, research));
        assertSame(waferPlan, cache.findValidPinnedPlan(WAFER, 2L, recipes, research));

        // Mutating recipe table invalidates both plans.
        recipes.register(new RecipeEntry(
                11, (short) 0, 0L, new long[]{SILICON}, new long[]{2}, WAFER, 1, 1, 2, 0L, 5, 16L
        ));
        assertNull(cache.findValidPinnedPlan(WAFER, 2L, recipes, research));
    }
}
