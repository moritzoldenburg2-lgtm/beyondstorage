package de.mts.beyondstorage.core.compute;

import com.sun.management.ThreadMXBean;
import de.mts.beyondstorage.core.concurrency.BridgeCommandRingBuffer;
import de.mts.beyondstorage.core.concurrency.BridgeOpCode;
import de.mts.beyondstorage.core.concurrency.CommandConsumer;
import de.mts.beyondstorage.core.network.ExtractorNode;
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

import java.lang.management.ManagementFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Hard QA gate verifying zero heap allocations across 50,000 steady-state iterations exercising
 * {@link BridgeCommandRingBuffer}, {@link ComputePoolState}, {@link ResearchManager}, and
 * {@link NetworkState#tick(long, long)} with active compute and research load.
 */
class ZeroAllocationComputeAndRingBufferTest {
    private static final int WARMUP_ITERATIONS = 200_000;
    private static final int MEASURED_ITERATIONS = 50_000;

    private static final class SinkConsumer implements CommandConsumer {
        long checksum;

        @Override
        public void accept(byte opCode, long networkId, long arg0, long arg1, long arg2, int flags) {
            this.checksum ^= (opCode + networkId + arg0 + arg1 + arg2 + flags);
        }
    }

    @Test
    void bridgeComputeResearchAndNetworkTickAllocateZeroBytes() {
        java.lang.management.ThreadMXBean baseBean = ManagementFactory.getThreadMXBean();
        assertTrue(baseBean instanceof ThreadMXBean, "Expected com.sun.management.ThreadMXBean");
        ThreadMXBean threadBean = (ThreadMXBean) baseBean;
        assertTrue(threadBean.isThreadAllocatedMemorySupported(), "Thread allocated memory tracking must be supported");
        threadBean.setThreadAllocatedMemoryEnabled(true);

        long coolantKey = ResourceKey.pack(ResourceKind.FLUID, 1L);
        long monoKey = ResourceKey.pack(ResourceKind.FLUID, 2L);
        long itemInKey = ResourceKey.pack(ResourceKind.ITEM, 1L);

        StoragePool storagePool = new StoragePool(8);
        StoragePartition itemPart = new StoragePartition(1L, ResourceKind.ITEM, 100_000_000L, 20, 200, 64);
        StoragePartition fluidPart = new StoragePartition(2L, ResourceKind.FLUID, 500_000_000L, 30, 300, 64);
        assertTrue(storagePool.mount(itemPart));
        assertTrue(storagePool.mount(fluidPart));
        storagePool.insert(coolantKey, 100_000_000L, false);
        storagePool.insert(itemInKey, 50_000_000L, false);
        storagePool.insert(monoKey, 1_000L, false);

        NetworkState net = new NetworkState(1L, storagePool);
        net.setDielectricCoolantKey(coolantKey);
        net.setTerminalCount(2);

        RackState rack = new RackState(10L);
        rack.setHasCoolingTower(true);
        rack.setCoolantModeRequested(true);
        rack.place(0, RackModuleSpec.server(1L, ServerFrontVariant.STORAGE, 4, 1, 60, 180, 120,
                ComputeProfile.cpuRam(8, 2, 16, 6, 65_536L), 1L, 2L));
        rack.place(4, RackModuleSpec.server(2L, ServerFrontVariant.GPU, 4, 1, 80, 220, 180,
                ComputeProfile.mbcGpu(200L, 50_000L, 8, 16_384L, 2_500)));
        rack.place(8, RackModuleSpec.networkSwitch(3L, 1, 16, 16_384, 20, 50, 80));
        rack.place(9, RackModuleSpec.cooling(4L, 2, 250, 60));
        rack.place(11, RackModuleSpec.power(5L, 2, 1_000_000L, 10_000L, 10, 30));
        net.addRack(rack);

        ExtractorNode ext = new ExtractorNode(1L);
        ext.configureCondensateSlot(0, monoKey, 200L, 20);
        net.addExtractor(ext);

        ResearchManager rm = net.getResearchManager();
        EmulationKernelSpec tier1Loaded = new EmulationKernelSpec(
                (short) 1, EnergyClass.CLASS_A_MATERIAL_FE, ResearchTier.TIER_1_DIRECT,
                true, false, 10L, 256L, 20_000, 100, 1
        );
        EmulationKernelSpec tier2Loaded = new EmulationKernelSpec(
                (short) 2, EnergyClass.CLASS_B_CATALYST_FLUID, ResearchTier.TIER_2_RECIPE_ANALYSIS,
                true, false, 10L, 256L, 25_000, 150, 2
        );
        // Active long-running research job that stays active throughout warmup and measurement.
        EmulationKernelSpec activeLongJob = new EmulationKernelSpec(
                (short) 3, EnergyClass.CLASS_A_MATERIAL_FE, ResearchTier.TIER_1_DIRECT,
                true, false, 1_000_000_000L, 512L, 20_000, 200, 1
        );
        rm.registerKernel(tier1Loaded);
        rm.registerKernel(tier2Loaded);
        rm.registerKernel(activeLongJob);

        // Prime topology and unlock kernels 1 & 2, then start the long-running job on kernel 3.
        net.tick(2_000L, 0L);
        assertEquals(ResearchStartResult.OK, rm.startHardwareAnalysis((short) 1, net.getComputePool()));
        assertTrue(rm.tick(net.getComputePool(), true));
        assertEquals(ResearchStartResult.OK, rm.startHardwareAnalysis((short) 2, net.getComputePool()));
        assertTrue(rm.tick(net.getComputePool(), true));
        assertEquals(ResearchStartResult.OK, rm.startRecipeAnalysis((short) 2, 77, 10L, 100, net.getComputePool()));
        assertTrue(rm.tick(net.getComputePool(), true));
        assertEquals(ResearchStartResult.OK, rm.startHardwareAnalysis((short) 3, net.getComputePool()));

        BridgeCommandRingBuffer ring = new BridgeCommandRingBuffer(64);
        SinkConsumer consumer = new SinkConsumer();
        ComputePoolState computePool = net.getComputePool();

        long tick = 1L;
        long sink = runLoop(net, computePool, rm, ring, consumer, tick, WARMUP_ITERATIONS);
        tick += WARMUP_ITERATIONS;

        sink ^= threadBean.getCurrentThreadAllocatedBytes();
        long before = threadBean.getCurrentThreadAllocatedBytes();
        sink ^= runLoop(net, computePool, rm, ring, consumer, tick, MEASURED_ITERATIONS);
        long after = threadBean.getCurrentThreadAllocatedBytes();

        long allocatedBytes = after - before;
        assertEquals(0L, allocatedBytes,
                "Expected 0 bytes allocated over " + MEASURED_ITERATIONS + " steady-state iterations (sink=" + sink
                        + "), got " + allocatedBytes);
        assertTrue(rm.getActiveJob().isActive());
    }

    private static long runLoop(
            NetworkState net,
            ComputePoolState computePool,
            ResearchManager rm,
            BridgeCommandRingBuffer ring,
            SinkConsumer consumer,
            long startTick,
            int iterations
    ) {
        long sink = 0L;
        for (int i = 0; i < iterations; i++) {
            ring.tryOffer(BridgeOpCode.STORAGE_INSERT, 1L, i, 16L, 0L, i & 7);
            ring.tryOffer(BridgeOpCode.DISPATCH_EXTERNAL_NODE, 1L, 42L, 10L, 2L, 0);
            sink += ring.drain(consumer, 4);

            long alloc = computePool.allocateCoresPacked(6, (i & 1) == 0);
            if (computePool.tryReserveActivePlanRam(1_024L)) {
                computePool.releaseActivePlanRam(1_024L);
            }
            computePool.releaseCoresPacked(alloc);

            if (rm.isRecipeVirtualizableNow((short) 1, 10)) {
                sink++;
            }
            if (rm.isRecipeVirtualizableNow((short) 2, 77)) {
                sink += 2;
            }

            long inputFe = ((i & 1) == 0) ? 2_500L : 1_500L;
            net.tick(inputFe, startTick + i);
            sink += rm.getActiveJob().getCompletedGcu();
        }
        return sink ^ consumer.checksum;
    }
}
