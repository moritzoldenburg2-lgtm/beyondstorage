package de.mts.beyondstorage.core.crafting;

import de.mts.beyondstorage.core.compute.ComputePoolState;
import de.mts.beyondstorage.core.research.ResearchManager;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecentJobsRingBufferTest {
    private static final long RAW_INGOT = ResourceKey.pack(ResourceKind.ITEM, 1L);

    @Test
    void recordsCompletedAndCancelledJobsNewestFirstWithWrapAroundAndClampedElapsedTicks() {
        StoragePool storage = new StoragePool();
        storage.mount(new StoragePartition(1L, ResourceKind.ITEM, 100_000L, 10, 100));
        storage.insert(RAW_INGOT, 10_000L, false);

        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(32, 1, 0, 0, 16_384L, 1, 500L, 100L, 0);
        ResearchManager research = new ResearchManager();

        RecipeTable recipes = new RecipeTable();
        int totalJobs = 15; // > MAX_RECENT_JOBS (10) to exercise wrap-around
        long[] targetKeys = new long[totalJobs];
        CompiledCraftingPlan[] plans = new CompiledCraftingPlan[totalJobs];
        CraftingGraphCompiler compiler = new CraftingGraphCompiler();

        for (int i = 0; i < totalJobs; i++) {
            targetKeys[i] = ResourceKey.pack(ResourceKind.ITEM, 100L + i);
            int stepTicks = (i % 4) + 1;
            long externalGateId = (i == 13) ? 900L : 0L;
            recipes.register(new RecipeEntry(
                    i + 1, (short) 0, externalGateId,
                    new long[]{RAW_INGOT}, new long[]{1},
                    targetKeys[i], i + 1L, 1, stepTicks, 0L, 5, 8L
            ));
        }
        for (int i = 0; i < totalJobs; i++) {
            plans[i] = compiler.compile(i + 1L, targetKeys[i], i + 1L, recipes, storage, compute, research);
            assertEquals(CompileStatus.OK, plans[i].getCompileStatus());
        }

        CraftingJobManager jobs = new CraftingJobManager(1L, 8, storage, compute);
        assertEquals(0, jobs.getRecentJobCount());
        assertThrows(IndexOutOfBoundsException.class, () -> jobs.getRecentJobIdAt(0));
        assertThrows(IndexOutOfBoundsException.class, () -> jobs.getRecentJobIdAt(-1));

        long[] recordedIds = new long[totalJobs];
        byte[] expectedStatuses = new byte[totalJobs];
        long[] expectedElapsed = new long[totalJobs];

        for (int i = 0; i < totalJobs; i++) {
            long jobId = jobs.startJob(plans[i], storage, compute, recipes, research);
            assertTrue(jobId > 0L);
            recordedIds[i] = jobId;

            if (i == 7) {
                // Immediate cancel before any tick -> elapsedTicks must clamp to >= 1!
                assertTrue(jobs.cancelJob(jobId, storage, compute));
                expectedStatuses[i] = JobStatus.CANCELLED;
                expectedElapsed[i] = 1L;
            } else if (i == 11) {
                // Tick once, then cancelAllJobs -> recorded as CANCELLED with elapsedTicks == 1.
                jobs.tick(storage, compute, null, null, true);
                assertEquals(1, jobs.cancelAllJobs(storage, compute));
                expectedStatuses[i] = JobStatus.CANCELLED;
                expectedElapsed[i] = 1L;
            } else if (i == 13) {
                // External gate node failed after 2 ticks -> recorded as CANCELLED with elapsedTicks == 2.
                jobs.tick(storage, compute, null, null, true);
                jobs.tick(storage, compute, null, null, true);
                assertTrue(jobs.onExternalNodeFailed(jobId, storage, compute));
                expectedStatuses[i] = JobStatus.CANCELLED;
                expectedElapsed[i] = 2L;
            } else {
                int ticks = 0;
                while (jobs.getJobStatus(jobId) != JobStatus.COMPLETED && ticks < 20) {
                    jobs.tick(storage, compute, null, null, true);
                    ticks++;
                }
                assertEquals(JobStatus.COMPLETED, jobs.getJobStatus(jobId));
                expectedStatuses[i] = JobStatus.COMPLETED;
                expectedElapsed[i] = Math.max(1L, ticks);
            }

            int expectedCount = Math.min(i + 1, CraftingJobManager.MAX_RECENT_JOBS);
            assertEquals(expectedCount, jobs.getRecentJobCount());
            assertEquals(jobId, jobs.getRecentJobIdAt(0));
            assertEquals(targetKeys[i], jobs.getRecentTargetKeyAt(0));
            assertEquals(i + 1L, jobs.getRecentTargetAmountAt(0));
            assertEquals(expectedElapsed[i], jobs.getRecentElapsedTicksAt(0));
            assertEquals(expectedStatuses[i], jobs.getRecentFinalStatusAt(0));
        }

        // Verify all 10 retained entries after wrap-around are strictly newest-first (jobs 14 down to 5).
        assertEquals(CraftingJobManager.MAX_RECENT_JOBS, jobs.getRecentJobCount());
        for (int idx = 0; idx < CraftingJobManager.MAX_RECENT_JOBS; idx++) {
            int src = totalJobs - 1 - idx;
            assertEquals(recordedIds[src], jobs.getRecentJobIdAt(idx), "Mismatch jobId at recent index " + idx);
            assertEquals(targetKeys[src], jobs.getRecentTargetKeyAt(idx), "Mismatch targetKey at recent index " + idx);
            assertEquals(src + 1L, jobs.getRecentTargetAmountAt(idx), "Mismatch targetAmount at recent index " + idx);
            assertEquals(expectedElapsed[src], jobs.getRecentElapsedTicksAt(idx), "Mismatch elapsedTicks at recent index " + idx);
            assertTrue(jobs.getRecentElapsedTicksAt(idx) >= 1L);
            assertEquals(expectedStatuses[src], jobs.getRecentFinalStatusAt(idx), "Mismatch status at recent index " + idx);
        }
        assertThrows(IndexOutOfBoundsException.class, () -> jobs.getRecentJobIdAt(CraftingJobManager.MAX_RECENT_JOBS));
    }
}
