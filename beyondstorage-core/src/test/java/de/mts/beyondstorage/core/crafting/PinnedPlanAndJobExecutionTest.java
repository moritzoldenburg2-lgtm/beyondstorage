package de.mts.beyondstorage.core.crafting;

import de.mts.beyondstorage.core.compute.ComputePoolState;
import de.mts.beyondstorage.core.compute.ComputeProfile;
import de.mts.beyondstorage.core.concurrency.BridgeCommandRingBuffer;
import de.mts.beyondstorage.core.concurrency.BridgeOpCode;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PinnedPlanAndJobExecutionTest {
    private static final long RAW_ORE = ResourceKey.pack(ResourceKind.ITEM, 1L);
    private static final long INGOT = ResourceKey.pack(ResourceKind.ITEM, 2L);
    private static final long GEAR = ResourceKey.pack(ResourceKind.ITEM, 3L);

    @Test
    void pinningReservesRamDetectsStaleRecipeAndKernelAndReleasesOnUnpin() {
        StoragePool storage = new StoragePool();
        storage.mount(new StoragePartition(1L, ResourceKind.ITEM, 10_000L, 10, 100));
        storage.insert(RAW_ORE, 100L, false);

        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(8, 1, 0, 0, 1_024L, 2, 200L, 50L, 0);

        ResearchManager research = new ResearchManager();
        research.registerKernel(new EmulationKernelSpec(
                (short) 1, EnergyClass.CLASS_A_MATERIAL_FE, ResearchTier.TIER_1_DIRECT,
                true, false, 10L, 128L, 20_000, 50, 1
        ));
        assertEquals(ResearchStartResult.OK, research.startHardwareAnalysis((short) 1, compute));
        assertTrue(research.tick(compute, true));

        RecipeTable recipes = new RecipeTable();
        recipes.register(new RecipeEntry(
                1, (short) 1, 500L, new long[]{RAW_ORE}, new long[]{1}, INGOT, 1, 1, 2, 20L, 50, 64L
        ));

        CraftingGraphCompiler compiler = new CraftingGraphCompiler();
        CompiledCraftingPlan plan = compiler.compile(7L, INGOT, 4L, recipes, storage, compute, research);
        assertEquals(CompileStatus.OK, plan.getCompileStatus());

        PinnedPlanCache cache = new PinnedPlanCache();
        assertTrue(cache.pin(plan, compute));
        assertEquals(64L, compute.getPinnedPlanRamMb());
        assertSame(plan, cache.getPinnedPlan(7L));
        assertEquals(PlanValidity.VALID, cache.checkValidity(plan, recipes, research));

        // Unloading kernel invalidates kernel-dependent plan and blocks startJob.
        assertTrue(research.unloadKernel((short) 1, compute));
        assertEquals(PlanValidity.STALE_KERNEL_CHANGED, cache.checkValidity(plan, recipes, research));
        CraftingJobManager jobs = new CraftingJobManager(1L);
        assertEquals(0L, jobs.startJob(plan, storage, compute, recipes, research));

        // Recipe table modification invalidates plan with STALE_RECIPE_CHANGED.
        recipes.register(new RecipeEntry(
                1, (short) 1, 500L, new long[]{RAW_ORE}, new long[]{2}, INGOT, 1, 1, 2, 20L, 50, 64L
        ));
        assertEquals(PlanValidity.STALE_RECIPE_CHANGED, cache.checkValidity(plan, recipes, research));
        assertEquals(0L, jobs.startJob(plan, storage, compute, recipes, research));

        assertTrue(cache.unpin(7L, compute));
        assertEquals(0L, compute.getPinnedPlanRamMb());
        assertEquals(0, cache.size());
    }

    @Test
    void vidiaBatchMultiplierAndThermalThrottlingControlExecutionSpeedWithoutDupes() {
        // Test 1: Batch multiplier = 4 completes 8 batches of 2 ticks each in 4 ticks total!
        StoragePool storage = new StoragePool();
        storage.mount(new StoragePartition(1L, ResourceKind.ITEM, 10_000L, 0, 100));
        storage.insert(RAW_ORE, 100L, false);

        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(8, 1, 0, 0, 4_096L, 4, 100L, 50L, 0);
        compute.setEffectiveComputeScale(1.0);

        RecipeTable recipes = new RecipeTable();
        recipes.register(new RecipeEntry(1, (short) 0, 0L, new long[]{RAW_ORE}, new long[]{1}, INGOT, 1, 1, 2, 0L, 0, 16L));
        ResearchManager research = new ResearchManager();

        CraftingGraphCompiler compiler = new CraftingGraphCompiler();
        CompiledCraftingPlan plan = compiler.compile(1L, INGOT, 8L, recipes, storage, compute, research);
        assertEquals(CompileStatus.OK, plan.getCompileStatus());

        CraftingJobManager jobs = new CraftingJobManager(1L);
        long jobId = jobs.startJob(plan, storage, compute, recipes, research);
        assertTrue(jobId > 0L);
        assertEquals(92L, storage.getAmount(RAW_ORE));

        assertEquals(0, jobs.tick(storage, compute, null, null, true)); // tick 1
        assertEquals(0, jobs.tick(storage, compute, null, null, true)); // tick 2 -> 4 batches done
        assertEquals(0, jobs.tick(storage, compute, null, null, true)); // tick 3
        assertEquals(1, jobs.tick(storage, compute, null, null, true)); // tick 4 -> all 8 batches done!
        assertEquals(JobStatus.COMPLETED, jobs.getJobStatus(jobId));
        assertEquals(8L, storage.getAmount(INGOT));
        assertEquals(92L, storage.getAmount(RAW_ORE));
        assertEquals(0L, compute.getActivePlanRamMb());
        assertEquals(0, compute.getAllocatedHighClockCores());

        // Test 2: Thermal throttling at 0.50 efficiency doubles duration (4 ticks -> 8 ticks for 2 batches @ 2 ticks, batchMult=1).
        ComputePoolState throttled = new ComputePoolState();
        throttled.reconfigureTotals(8, 1, 0, 0, 4_096L, 2, 100L, 50L, 0); // effective batch = floor(2 * 0.5) = 1
        throttled.setEffectiveComputeScale(0.50);
        assertEquals(1, throttled.getEffectiveBatchMultiplier());

        CompiledCraftingPlan plan2 = compiler.compile(2L, INGOT, 2L, recipes, storage, throttled, research);
        CraftingJobManager jobs2 = new CraftingJobManager(1L);
        long job2 = jobs2.startJob(plan2, storage, throttled, recipes, research);
        for (int t = 1; t <= 7; t++) {
            assertEquals(0, jobs2.tick(storage, throttled, null, null, true), "Should not complete at tick " + t);
        }
        assertEquals(1, jobs2.tick(storage, throttled, null, null, true)); // completes on exact 8th tick!
        assertEquals(JobStatus.COMPLETED, jobs2.getJobStatus(job2));
        assertEquals(10L, storage.getAmount(INGOT));
    }

    @Test
    void externalGateChunkPauseDispatchesWhenLoadedWhileVirtualJobRunsAndCancelRefundsEscrow() {
        StoragePool storage = new StoragePool();
        storage.mount(new StoragePartition(1L, ResourceKind.ITEM, 10_000L, 0, 100));
        storage.insert(RAW_ORE, 50L, false);

        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(8, 1, 0, 0, 4_096L, 1, 100L, 50L, 0);
        ResearchManager research = new ResearchManager();
        research.registerKernel(new EmulationKernelSpec(
                (short) 2, EnergyClass.CLASS_A_MATERIAL_FE, ResearchTier.TIER_1_DIRECT,
                true, false, 10L, 64L, 20_000, 10, 1
        ));

        RecipeTable recipes = new RecipeTable();
        recipes.register(new RecipeEntry(1, (short) 2, 777L, new long[]{RAW_ORE}, new long[]{5}, INGOT, 5, 1, 2, 10L, 30, 16L));
        recipes.register(new RecipeEntry(2, (short) 0, 0L, new long[]{RAW_ORE}, new long[]{2}, GEAR, 1, 1, 2, 0L, 10, 16L));

        CraftingGraphCompiler compiler = new CraftingGraphCompiler();
        CompiledCraftingPlan extPlan = compiler.compile(1L, INGOT, 5L, recipes, storage, compute, research);
        CompiledCraftingPlan virtPlan = compiler.compile(2L, GEAR, 1L, recipes, storage, compute, research);
        assertEquals(NodeExecutionKind.EXTERNAL_GATE, extPlan.getNodeKind(0));
        assertEquals(NodeExecutionKind.VIRTUAL_SYSTEMIC, virtPlan.getNodeKind(0));

        ExternalGateRegistry gates = new ExternalGateRegistry();
        BridgeCommandRingBuffer outbound = new BridgeCommandRingBuffer(16);
        CraftingJobManager jobs = new CraftingJobManager(42L);

        long extJob = jobs.startJob(extPlan, storage, compute, recipes, research);
        long virtJob = jobs.startJob(virtPlan, storage, compute, recipes, research);
        assertEquals(43L, storage.getAmount(RAW_ORE));

        // Tick 1: external gate chunk is unloaded -> CHUNK_PAUSED; virtual job keeps running!
        jobs.tick(storage, compute, gates, outbound, true);
        assertEquals(JobStatus.CHUNK_PAUSED, jobs.getJobStatus(extJob));
        assertEquals(JobStatus.RUNNING, jobs.getJobStatus(virtJob));
        assertTrue(outbound.isEmpty());

        // Tick 2: virtual job completes even while external job is paused!
        assertEquals(1, jobs.tick(storage, compute, gates, outbound, true));
        assertEquals(JobStatus.COMPLETED, jobs.getJobStatus(virtJob));
        assertEquals(1L, storage.getAmount(GEAR));
        assertEquals(JobStatus.CHUNK_PAUSED, jobs.getJobStatus(extJob));

        // Load gate chunk -> emits DISPATCH_EXTERNAL_NODE into ringbuffer!
        gates.setGateChunkLoaded(777L, true);
        jobs.tick(storage, compute, gates, outbound, true);
        assertEquals(JobStatus.RUNNING, jobs.getJobStatus(extJob));
        assertEquals(1, outbound.size());
        long[] seen = new long[5];
        int drained = outbound.drain((op, netId, a0, a1, a2, flg) -> {
            seen[0] = op;
            seen[1] = netId;
            seen[2] = a0;
            seen[3] = a1;
            seen[4] = flg;
        }, 4);
        assertEquals(1, drained);
        assertEquals(BridgeOpCode.DISPATCH_EXTERNAL_NODE, (byte) seen[0]);
        assertEquals(42L, seen[1]);
        assertEquals(extJob, seen[2]);
        assertEquals(777L, seen[3]);
        assertEquals(1, (int) seen[4]);

        // Complete via bridge callback.
        assertTrue(jobs.onExternalNodeCompleted(extJob, 1L));
        assertEquals(JobStatus.COMPLETED, jobs.getJobStatus(extJob));
        assertEquals(5L, storage.getAmount(INGOT));

        // Start and cancel a job -> 100% Escrow refund, RAM & cores released.
        long cancelJob = jobs.startJob(virtPlan, storage, compute, recipes, research);
        assertEquals(41L, storage.getAmount(RAW_ORE));
        assertEquals(16L, compute.getActivePlanRamMb());
        assertEquals(1, compute.getAllocatedHighClockCores());
        assertTrue(jobs.cancelJob(cancelJob, storage, compute));
        assertEquals(43L, storage.getAmount(RAW_ORE));
        assertEquals(0L, compute.getActivePlanRamMb());
        assertEquals(0, compute.getAllocatedHighClockCores());
        assertEquals(JobStatus.IDLE, jobs.getJobStatus(cancelJob));
    }

    @Test
    void activeCraftingHeatIncreasesRackTemperatureInNetworkTick() {
        NetworkState net = new NetworkState(1L);
        net.getStoragePool().mount(new StoragePartition(1L, ResourceKind.ITEM, 10_000L, 0, 0));
        net.getStoragePool().insert(RAW_ORE, 100L, false);

        RackState rack = new RackState(1L);
        rack.place(0, RackModuleSpec.server(1L, ServerFrontVariant.COMPUTE, 4, 1, 100, 300, 100,
                ComputeProfile.cpuRam(4, 1, 0, 0, 4_096L)));
        rack.place(4, RackModuleSpec.server(2L, ServerFrontVariant.GPU, 4, 1, 100, 300, 100,
                ComputeProfile.vidiaGpu(1, 100L, 50L, 4_096L, 0)));
        rack.place(8, RackModuleSpec.cooling(3L, 2, 1_000, 50));
        net.addRack(rack);

        net.getRecipeTable().register(new RecipeEntry(
                1, (short) 0, 0L, new long[]{RAW_ORE}, new long[]{1}, INGOT, 1, 1, 10, 0L, 300, 16L
        ));

        net.tick(1_000L, 1L);
        assertEquals(200, rack.getLastCurrentHeatHu());

        CraftingGraphCompiler compiler = new CraftingGraphCompiler();
        CompiledCraftingPlan plan = compiler.compile(
                1L, INGOT, 1L, net.getRecipeTable(), net.getStoragePool(), net.getComputePool(), net.getResearchManager()
        );
        long jobId = net.getCraftingJobManager().startJob(
                plan, net.getStoragePool(), net.getComputePool(), net.getRecipeTable(), net.getResearchManager()
        );
        assertTrue(jobId > 0L);

        net.tick(1_000L, 2L);
        assertEquals(500, rack.getLastCurrentHeatHu()); // 200 idle + 300 active crafting heat!
    }
}
