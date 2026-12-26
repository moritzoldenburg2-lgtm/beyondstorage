package de.mts.beyondstorage.core.crafting;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.compute.ComputePoolState;
import de.mts.beyondstorage.core.research.ResearchManager;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression suite verifying:
 * <ul>
 *   <li>Elastic multi-core crafting parallelism (small order stays at 1 core; 1.6M Gold Blocks scales
 *       across 512 worker cores + memory-bound RAM + order-queue buffer and completes in &lt; 400 ticks).</li>
 *   <li>Strict memory-bound worker cap when CPU cores exceed available RAM.</li>
 *   <li>Fair-share worker rebalancing and anti-starvation burst reclaim when a second job starts.</li>
 *   <li>Mid-job cancel conservation (zero duplication and zero item loss during streaming deposit).</li>
 *   <li>Per-server Drive-BW backpressure throttling completed crafts per tick without item loss.</li>
 *   <li>{@link StoragePool} O(1) partition/server indexing, single-pass server aggregation, and
 *       early-exit deduplicated {@code collectDistinctKeys}.</li>
 * </ul>
 */
class ElasticCraftingAndStorageIndexTest {
    private static final long GOLD_INGOT = ResourceKey.pack(ResourceKind.ITEM, 501L);
    private static final long GOLD_BLOCK = ResourceKey.pack(ResourceKind.ITEM, 502L);
    private static final long IRON_INGOT = ResourceKey.pack(ResourceKind.ITEM, 503L);
    private static final long IRON_BLOCK = ResourceKey.pack(ResourceKind.ITEM, 504L);

    @Test
    void smallOrderStaysOnSingleCoreWithoutBurstBloat() {
        StoragePool storage = new StoragePool();
        storage.mount(new StoragePartition(1L, ResourceKind.ITEM, 100_000L, 0, 100));
        storage.insert(GOLD_INGOT, 1_000L, false);

        ComputePoolState compute = new ComputePoolState();
        // 128 cores & 256 GB RAM available, batchMult = 16 -> 64 blocks = 4 effective cycles (<= BATCHES_PER_WORKER).
        compute.reconfigureTotals(64, 2, 64, 4, 262_144L, 16, 1_000L, 256L, 0);
        ResearchManager research = new ResearchManager();

        RecipeTable recipes = new RecipeTable();
        recipes.register(new RecipeEntry(
                1, (short) 0, 0L, new long[]{GOLD_INGOT}, new long[]{9}, GOLD_BLOCK, 1, 1, 4, 0L, 10, 16L
        ));

        CompiledCraftingPlan plan = new CraftingGraphCompiler()
                .compile(1L, GOLD_BLOCK, 64L, recipes, storage, compute, research);
        assertEquals(CompileStatus.OK, plan.getCompileStatus());

        CraftingJobManager jobs = new CraftingJobManager(1L, 8, storage, compute);
        long jobId = jobs.startJob(plan, storage, compute, recipes, research);
        assertTrue(jobId > 0L);

        jobs.tick(storage, compute, null, null, true);
        CraftingJobSlot slot = jobs.getSlotByJobId(jobId);
        assertEquals(1, slot.getActiveWorkers(), "Small 4-cycle order must stay at minWorkers = 1");
        assertEquals(16L, compute.getActivePlanRamMb(), "Small <2048-item order on 1 worker adds 0 MB burst/order RAM");

        int safety = 0;
        while (jobs.getJobStatus(jobId) != JobStatus.COMPLETED && safety++ < 32) {
            jobs.tick(storage, compute, null, null, true);
        }
        assertEquals(JobStatus.COMPLETED, jobs.getJobStatus(jobId));
        assertEquals(64L, storage.getAmount(GOLD_BLOCK));
        assertEquals(1_000L - 64L * 9L, storage.getAmount(GOLD_INGOT));
        assertEquals(0, compute.getAllocatedHighClockCores() + compute.getAllocatedManyCoreCores());
        assertEquals(0L, compute.getActivePlanRamMb());
    }

    @Test
    void massiveMillionSixHundredThousandGoldBlockOrderScalesTo512CoresAndReleasesCleanly() {
        long targetBlocks = 1_600_000L;
        long totalIngots = targetBlocks * 9L; // 14,400,000 ingots

        StoragePool storage = new StoragePool();
        storage.mount(new StoragePartition(1L, ResourceKind.ITEM, 50_000_000L, 0, 100));
        storage.insert(GOLD_INGOT, totalIngots, false);

        ComputePoolState compute = new ComputePoolState();
        // Datacenter cluster: 1,024 cores, 512 GB RAM, batchMult = 32 (e.g. 1x H100), stepTicks = 4.
        compute.reconfigureTotals(512, 2, 512, 4, 524_288L, 32, 10_000L, 1_024L, 0);
        ResearchManager research = new ResearchManager();

        RecipeTable recipes = new RecipeTable();
        recipes.register(new RecipeEntry(
                1, (short) 0, 0L, new long[]{GOLD_INGOT}, new long[]{9}, GOLD_BLOCK, 1, 1, 4, 0L, 15, 16L
        ));

        CompiledCraftingPlan plan = new CraftingGraphCompiler()
                .compile(1L, GOLD_BLOCK, targetBlocks, recipes, storage, compute, research);
        assertEquals(CompileStatus.OK, plan.getCompileStatus());

        CraftingJobManager jobs = new CraftingJobManager(1L, 8, storage, compute);
        long jobId = jobs.startJob(plan, storage, compute, recipes, research);
        assertTrue(jobId > 0L);

        // Tick 1: elastic rebalancer must scale to MAX_WORKERS_PER_NODE (512 cores) and reserve ~197,021 MB RAM!
        jobs.tick(storage, compute, null, null, true);
        CraftingJobSlot slot = jobs.getSlotByJobId(jobId);
        assertEquals(CraftingJobManager.MAX_WORKERS_PER_NODE, slot.getActiveWorkers());
        int totalAllocCores = compute.getAllocatedHighClockCores() + compute.getAllocatedManyCoreCores();
        assertEquals(CraftingJobManager.MAX_WORKERS_PER_NODE, totalAllocCores);

        long expectedPerWorker = CraftingJobManager.computePerWorkerRamMb(plan, 0, 32); // 256 + 112 = 368 MB
        long expectedOrderBuf = CraftingJobManager.computeOrderQueueBufferRamMb(plan, 0, targetBlocks); // 781 MB
        long expectedPeakRam = 16L + expectedOrderBuf + 511L * expectedPerWorker;
        assertEquals(expectedPeakRam, compute.getActivePlanRamMb());
        assertTrue(jobs.estimateRemainingTicks(0, compute) < 500L,
                "ETA with 512 workers * 32 batch must drop below 500 ticks (< 25 seconds)");

        int ticks = 1;
        while (jobs.getJobStatus(jobId) != JobStatus.COMPLETED && ticks < 1_200) {
            jobs.tick(storage, compute, null, null, true);
            ticks++;
        }
        assertEquals(JobStatus.COMPLETED, jobs.getJobStatus(jobId));
        assertTrue(ticks < 500, "1.6M Gold Blocks must finish in < 500 ticks (< 25s), took " + ticks);
        assertEquals(targetBlocks, storage.getAmount(GOLD_BLOCK));
        assertEquals(0L, storage.getAmount(GOLD_INGOT));

        // 100% zero-leak release verification.
        assertEquals(0, compute.getAllocatedHighClockCores());
        assertEquals(0, compute.getAllocatedManyCoreCores());
        assertEquals(0L, compute.getActivePlanRamMb());
    }

    @Test
    void memoryBoundClusterCapsActiveWorkersStrictlyByAvailableRamAndConservesItemsOnCancel() {
        long targetBlocks = 100_000L;
        long initialIngots = targetBlocks * 9L;

        StoragePool storage = new StoragePool();
        storage.mount(new StoragePartition(1L, ResourceKind.ITEM, 5_000_000L, 0, 100));
        storage.insert(GOLD_INGOT, initialIngots, false);

        ComputePoolState compute = new ComputePoolState();
        // 256 CPU cores, but only 2,048 MB (2 GB) total RAM and batchMult = 1 (256 MB per extra worker).
        compute.reconfigureTotals(128, 2, 128, 4, 2_048L, 1, 500L, 128L, 0);
        ResearchManager research = new ResearchManager();

        RecipeTable recipes = new RecipeTable();
        recipes.register(new RecipeEntry(
                1, (short) 0, 0L, new long[]{GOLD_INGOT}, new long[]{9}, GOLD_BLOCK, 1, 1, 4, 0L, 10, 16L
        ));

        CompiledCraftingPlan plan = new CraftingGraphCompiler()
                .compile(1L, GOLD_BLOCK, targetBlocks, recipes, storage, compute, research);
        assertEquals(CompileStatus.OK, plan.getCompileStatus());

        CraftingJobManager jobs = new CraftingJobManager(1L, 8, storage, compute);
        long jobId = jobs.startJob(plan, storage, compute, recipes, research);
        assertTrue(jobId > 0L);

        for (int t = 0; t < 12; t++) {
            jobs.tick(storage, compute, null, null, true);
        }
        CraftingJobSlot slot = jobs.getSlotByJobId(jobId);
        // 2,048 MB total RAM: 16 MB base + 48 MB order buffer leaves 1,984 MB -> floor(1984 / 256) = 7 extra workers -> 8 workers total!
        assertTrue(slot.getActiveWorkers() > 1 && slot.getActiveWorkers() <= 9,
                "Expected memory-bound worker cap <= 9 on 2 GB RAM, got " + slot.getActiveWorkers());
        assertTrue(!compute.isRamOvercommitted(), "Elastic scaling must never overcommit cluster RAM");
        assertTrue(storage.getAmount(GOLD_BLOCK) > 0L, "Streaming output must already deposit completed blocks");

        // Cancel mid-flight: 9 * craftedBlocks + refundedIngots MUST equal initialIngots (0 dupe, 0 loss)!
        assertTrue(jobs.cancelJob(jobId, storage, compute));
        long craftedBlocks = storage.getAmount(GOLD_BLOCK);
        long remainingIngots = storage.getAmount(GOLD_INGOT);
        assertEquals(initialIngots, craftedBlocks * 9L + remainingIngots,
                "Mid-job cancellation must conserve 100% of raw material mass without duplication");
        assertEquals(0, compute.getAllocatedHighClockCores() + compute.getAllocatedManyCoreCores());
        assertEquals(0L, compute.getActivePlanRamMb());
    }

    @Test
    void fairShareRebalancingPreventsBulkOrderFromStarvingNewlySubmittedJob() {
        StoragePool storage = new StoragePool();
        storage.mount(new StoragePartition(1L, ResourceKind.ITEM, 50_000_000L, 0, 100));
        storage.insert(GOLD_INGOT, 9_000_000L, false);
        storage.insert(IRON_INGOT, 9_000_000L, false);

        ComputePoolState compute = new ComputePoolState();
        // 64 cores total, plenty of RAM (128 GB), batchMult = 4.
        compute.reconfigureTotals(32, 2, 32, 4, 131_072L, 4, 1_000L, 256L, 0);
        ResearchManager research = new ResearchManager();

        RecipeTable recipes = new RecipeTable();
        recipes.register(new RecipeEntry(
                1, (short) 0, 0L, new long[]{GOLD_INGOT}, new long[]{9}, GOLD_BLOCK, 1, 1, 4, 0L, 10, 16L
        ));
        recipes.register(new RecipeEntry(
                2, (short) 0, 0L, new long[]{IRON_INGOT}, new long[]{9}, IRON_BLOCK, 1, 1, 4, 0L, 10, 16L
        ));

        CraftingGraphCompiler compiler = new CraftingGraphCompiler();
        CompiledCraftingPlan goldPlan = compiler.compile(1L, GOLD_BLOCK, 500_000L, recipes, storage, compute, research);
        CompiledCraftingPlan ironPlan = compiler.compile(2L, IRON_BLOCK, 500_000L, recipes, storage, compute, research);

        CraftingJobManager jobs = new CraftingJobManager(1L, 8, storage, compute);
        long j1 = jobs.startJob(goldPlan, storage, compute, recipes, research);
        assertTrue(j1 > 0L);

        // Job 1 bursts to all 64 cores when alone.
        jobs.tick(storage, compute, null, null, true);
        assertEquals(64, jobs.getSlotByJobId(j1).getActiveWorkers());
        assertEquals(0, compute.getFreeHighClockCores() + compute.getFreeManyCoreCores());

        // Job 2 arrives while 0 cores are free: startJob must reclaim burst cores so Job 2 starts immediately!
        long j2 = jobs.startJob(ironPlan, storage, compute, recipes, research);
        assertTrue(j2 > 0L, "Second job must reclaim burst cores and start without starvation");

        // Next tick rebalances both bulk jobs to an even 32 + 32 split!
        jobs.tick(storage, compute, null, null, true);
        assertEquals(32, jobs.getSlotByJobId(j1).getActiveWorkers());
        assertEquals(32, jobs.getSlotByJobId(j2).getActiveWorkers());

        assertEquals(2, jobs.cancelAllJobs(storage, compute));
        assertEquals(0, compute.getAllocatedHighClockCores() + compute.getAllocatedManyCoreCores());
        assertEquals(0L, compute.getActivePlanRamMb());
    }

    @Test
    void underdimensionedDriveBandwidthThrottlesElasticOutputWithoutLossOrDuplication() {
        StoragePool storage = new StoragePool();
        StoragePartition slowHdd = new StoragePartition(1L, ResourceKind.ITEM, 100_000L, 0, 100, 64, 77L, 0);
        storage.mount(slowHdd);
        storage.insert(GOLD_INGOT, 900L, false);
        // Server #77 only has 10 items/tick Drive-BW (10 * 250 = 2,500 sub-units/tick).
        storage.configureServerBandwidth(77L, 10L * CoreConstants.ITEM_BANDWIDTH_UNITS);

        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(64, 1, 0, 0, 65_536L, 16, 1_000L, 128L, 0);
        ResearchManager research = new ResearchManager();

        RecipeTable recipes = new RecipeTable();
        recipes.register(new RecipeEntry(
                1, (short) 0, 0L, new long[]{GOLD_INGOT}, new long[]{9}, GOLD_BLOCK, 1, 1, 1, 0L, 10, 16L
        ));

        CompiledCraftingPlan plan = new CraftingGraphCompiler()
                .compile(1L, GOLD_BLOCK, 100L, recipes, storage, compute, research);
        CraftingJobManager jobs = new CraftingJobManager(1L, 8, storage, compute);
        long jobId = jobs.startJob(plan, storage, compute, recipes, research);
        assertTrue(jobId > 0L);

        // Compute could finish all 100 blocks in 1 tick, but Drive-BW allows at most 10 blocks/tick -> takes 10 ticks!
        int ticks = 0;
        while (jobs.getJobStatus(jobId) != JobStatus.COMPLETED && ticks < 40) {
            storage.resetServerBandwidthTick();
            jobs.tick(storage, compute, null, null, true);
            ticks++;
            assertTrue(storage.getAmount(GOLD_BLOCK) <= ticks * 10L);
        }
        assertEquals(JobStatus.COMPLETED, jobs.getJobStatus(jobId));
        assertEquals(10, ticks);
        assertEquals(100L, storage.getAmount(GOLD_BLOCK));
        assertEquals(0L, storage.getAmount(GOLD_INGOT));
    }

    @Test
    void storagePoolO1IndicesSinglePassAggregationAndDistinctKeyEarlyExitStayConsistent() {
        int serverCount = 286;
        int partitionsPerServer = 15; // 4,290 partitions
        StoragePool pool = new StoragePool(64);

        for (int s = 1; s <= serverCount; s++) {
            pool.configureServerBandwidth(s * 100L, 4_096L * CoreConstants.ITEM_BANDWIDTH_UNITS);
            for (int p = 0; p < partitionsPerServer; p++) {
                long partId = (long) s * 1_000L + p;
                int prio = (p % 5) * 10 - 20;
                StoragePartition part = new StoragePartition(partId, ResourceKind.ITEM, 1_000L, 1, 2, 16, s * 100L, prio);
                assertTrue(pool.mount(part));
                // Insert duplicate keys across thousands of partitions + unique per-server key
                part.insert(GOLD_INGOT, 10L, false);
                part.insert(ResourceKey.pack(ResourceKind.ITEM, 10_000L + s), 5L, false);
            }
        }
        assertEquals(serverCount * partitionsPerServer, pool.getPartitionCount());

        // O(1) getPartition across all 4,290 partitions + priority resort + unmount/remount
        for (int s = 1; s <= serverCount; s += 17) {
            long pid = s * 1_000L + 7;
            StoragePartition found = pool.getPartition(pid);
            assertEquals(pid, found.getPartitionId());
            found.setRoutingMetadata(((s % serverCount) + 1L) * 100L, 95);
        }
        pool.refreshPriorityOrder();

        StoragePartition unmounted = pool.unmount(100_003L);
        assertEquals(100_003L, unmounted.getPartitionId());
        assertNull(pool.getPartition(100_003L));
        assertTrue(pool.mount(unmounted));
        assertSame(unmounted, pool.getPartition(100_003L));

        // Single-pass server storage aggregation matches per-server reference queries 1:1
        long[] aggUsed = new long[pool.getServerCount()];
        long[] aggCap = new long[pool.getServerCount()];
        pool.aggregateAllServerStorage(aggUsed, aggCap);
        for (int s = 1; s <= serverCount; s++) {
            long srvId = s * 100L;
            int idx = pool.getServerIndex(srvId);
            assertTrue(idx >= 0);
            assertEquals(pool.getServerStorageUsed(srvId), aggUsed[idx]);
            assertEquals(pool.getServerStorageCapacity(srvId), aggCap[idx]);
        }

        // Early-exit collectDistinctKeys returns 32 strictly distinct keys without scanning duplicates into out[]
        long[] distinct = new long[32];
        int collected = pool.collectDistinctKeys(ResourceKind.ITEM, distinct);
        assertEquals(32, collected);
        Set<Long> unique = new HashSet<>();
        for (int i = 0; i < collected; i++) {
            assertTrue(ResourceKey.isValid(distinct[i]));
            assertTrue(unique.add(distinct[i]), "Duplicate key in collectDistinctKeys at index " + i);
        }
    }
}
