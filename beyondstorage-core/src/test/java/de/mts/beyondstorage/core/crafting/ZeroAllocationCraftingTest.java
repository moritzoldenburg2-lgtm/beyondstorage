package de.mts.beyondstorage.core.crafting;

import com.sun.management.ThreadMXBean;
import de.mts.beyondstorage.core.compute.ComputePoolState;
import de.mts.beyondstorage.core.compute.ComputeProfile;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Fourth hard QA gate verifying zero heap allocations across 50,000 full crafting job lifecycles
 * (startJob of a pinned VALID plan -> NetworkState.tick() -> COMPLETED & slot recycle).
 */
class ZeroAllocationCraftingTest {
    private static final int WARMUP_JOBS = 200_000;
    private static final int MEASURED_JOBS = 50_000;

    @Test
    void pinnedPlanStartAndFullExecutionAllocateZeroBytes() {
        java.lang.management.ThreadMXBean baseBean = ManagementFactory.getThreadMXBean();
        assertTrue(baseBean instanceof ThreadMXBean, "Expected com.sun.management.ThreadMXBean");
        ThreadMXBean threadBean = (ThreadMXBean) baseBean;
        assertTrue(threadBean.isThreadAllocatedMemorySupported(), "Thread allocated memory tracking must be supported");
        threadBean.setThreadAllocatedMemoryEnabled(true);

        long rawLog = ResourceKey.pack(ResourceKind.ITEM, 1L);
        long planks = ResourceKey.pack(ResourceKind.ITEM, 2L);
        long sticks = ResourceKey.pack(ResourceKind.ITEM, 3L);

        StoragePool storage = new StoragePool(4);
        storage.mount(new StoragePartition(1L, ResourceKind.ITEM, 100_000_000L, 10, 100, 64));
        storage.insert(rawLog, 10_000_000L, false);
        storage.insert(sticks, 1_000L, false);

        NetworkState net = new NetworkState(1L, storage);
        RackState rack = new RackState(1L);
        rack.place(0, RackModuleSpec.server(1L, ServerFrontVariant.COMPUTE, 4, 1, 50, 150, 100,
                ComputeProfile.cpuRam(8, 1, 8, 2, 65_536L), 1L));
        rack.place(4, RackModuleSpec.server(2L, ServerFrontVariant.GPU, 4, 1, 50, 150, 100,
                ComputeProfile.vidiaGpu(4, 200L, 100L, 16_384L, 0)));
        rack.place(8, RackModuleSpec.cooling(3L, 2, 1_000, 50));
        net.addRack(rack);

        RecipeTable recipes = net.getRecipeTable();
        recipes.register(new RecipeEntry(1, (short) 0, 0L, new long[]{rawLog}, new long[]{1}, planks, 4, 1, 1, 0L, 20, 8L));
        recipes.register(new RecipeEntry(2, (short) 0, 0L, new long[]{planks}, new long[]{2}, sticks, 4, 1, 1, 0L, 20, 8L));

        net.tick(1_000L, 0L);

        CraftingGraphCompiler compiler = new CraftingGraphCompiler();
        CompiledCraftingPlan compiled = compiler.compile(
                1L, sticks, 4L, recipes, storage, net.getComputePool(), net.getResearchManager()
        );
        assertEquals(CompileStatus.OK, compiled.getCompileStatus());
        assertTrue(net.getPinnedPlanCache().pin(compiled, net.getComputePool()));

        CompiledCraftingPlan pinned = net.getPinnedPlanCache().getPinnedPlan(1L);
        ComputePoolState compute = net.getComputePool();
        CraftingJobManager jobs = net.getCraftingJobManager();

        long tick = 1L;
        tick = runLifecycles(net, storage, compute, recipes, jobs, pinned, tick, WARMUP_JOBS);

        long dummy = threadBean.getCurrentThreadAllocatedBytes();
        long before = threadBean.getCurrentThreadAllocatedBytes();
        tick = runLifecycles(net, storage, compute, recipes, jobs, pinned, tick, MEASURED_JOBS);
        long after = threadBean.getCurrentThreadAllocatedBytes();

        long allocatedBytes = after - before;
        assertEquals(0L, allocatedBytes,
                "Expected 0 bytes allocated over " + MEASURED_JOBS + " full crafting lifecycles (tick=" + tick
                        + ", dummy=" + dummy + "), got " + allocatedBytes);
        assertEquals(0L, compute.getActivePlanRamMb());
        assertEquals(0, compute.getAllocatedHighClockCores());
    }

    private static long runLifecycles(
            NetworkState net,
            StoragePool storage,
            ComputePoolState compute,
            RecipeTable recipes,
            CraftingJobManager jobs,
            CompiledCraftingPlan pinned,
            long startTick,
            int jobCount
    ) {
        long tick = startTick;
        for (int i = 0; i < jobCount; i++) {
            long jobId = jobs.startJob(pinned, storage, compute, recipes, net.getResearchManager());
            if (jobId == 0L) {
                throw new AssertionError("Failed to start pinned job at i=" + i);
            }
            // Two 1-tick nodes (Planks -> Sticks) complete in 2 ticks.
            net.tick(1_000L, tick++);
            net.tick(1_000L, tick++);
            if (jobs.getJobStatus(jobId) != JobStatus.COMPLETED) {
                throw new AssertionError("Expected COMPLETED status for jobId=" + jobId);
            }
        }
        return tick;
    }
}
