package de.mts.beyondstorage.core.compute;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ComputePoolStateTest {
    @Test
    void aggregatesCpuRamGpuAndAllocatesPackedCores() {
        NetworkState net = new NetworkState(1L);
        RackState rack = new RackState(10L);

        ComputeProfile cpuFast = ComputeProfile.cpuRam(8, 2, 4, 8, 32_768L);
        ComputeProfile cpuWide = ComputeProfile.cpuRam(4, 1, 16, 6, 65_536L);
        ComputeProfile vidia = ComputeProfile.vidiaGpu(16, 50L, 5_000L, 16_384L, 1_500);
        ComputeProfile mbc = ComputeProfile.mbcGpu(400L, 50_000L, 4, 16_384L, 2_500);

        rack.place(0, RackModuleSpec.server(1L, ServerFrontVariant.COMPUTE, 4, 1, 50, 150, 100, cpuFast));
        rack.place(4, RackModuleSpec.server(2L, ServerFrontVariant.BLADE, 4, 1, 60, 180, 120, cpuWide));
        rack.place(8, RackModuleSpec.server(3L, ServerFrontVariant.SXM, 4, 1, 100, 300, 200, vidia));
        rack.place(12, RackModuleSpec.server(4L, ServerFrontVariant.GPU, 4, 1, 90, 260, 180, mbc));
        net.addRack(rack);

        net.tick(10_000L, 1L);
        ComputePoolState pool = net.getComputePool();

        assertEquals(12, pool.getTotalHighClockCores());
        assertEquals(1, pool.getBestHighClockStepTicks());
        assertEquals(20, pool.getTotalManyCoreCores());
        assertEquals(6, pool.getBestManyCoreStepTicks());
        assertEquals(131_072L, pool.getTotalRamMb());
        assertEquals(20, pool.getTotalGpuBatchFactor());
        assertEquals(450L, pool.getTotalGpuGcuPerSec());
        assertEquals(55_000L, pool.getTotalGpuMaxGraphNodes());
        assertEquals(14_000, pool.getTotalResearchMultiplierBps()); // 10_000 + 1_500 + 2_500

        // Prefer high-clock with spillover to many-core.
        long alloc1 = pool.allocateCoresPacked(15, true);
        assertTrue(alloc1 != ComputePoolState.ALLOCATION_FAILED);
        assertEquals(12, ComputePoolState.unpackHighClockCores(alloc1));
        assertEquals(3, ComputePoolState.unpackManyCoreCores(alloc1));
        assertEquals(0, pool.getFreeHighClockCores());
        assertEquals(17, pool.getFreeManyCoreCores());

        // Insufficient total cores fails without mutating allocation counts.
        assertEquals(ComputePoolState.ALLOCATION_FAILED, pool.allocateCoresPacked(18, false));
        assertEquals(12, pool.getAllocatedHighClockCores());
        assertEquals(3, pool.getAllocatedManyCoreCores());

        pool.releaseCoresPacked(alloc1);
        assertEquals(12, pool.getFreeHighClockCores());
        assertEquals(20, pool.getFreeManyCoreCores());

        // Prefer many-core.
        long alloc2 = pool.allocateCoresPacked(6, false);
        assertEquals(0, ComputePoolState.unpackHighClockCores(alloc2));
        assertEquals(6, ComputePoolState.unpackManyCoreCores(alloc2));
        pool.releaseCoresPacked(alloc2);
    }

    @Test
    void segmentedRamTracksReservationsAndSurvivesHardwareRemovalOvercommit() {
        ComputePoolState pool = new ComputePoolState();
        pool.reconfigureTotals(8, 2, 8, 6, 100L, 4, 100L, 1_000L, 0);

        assertTrue(pool.tryReserveActivePlanRam(40L));
        assertTrue(pool.tryReservePinnedPlanRam(30L));
        assertTrue(pool.tryReserveKernelRam(25L));
        assertEquals(95L, pool.getUsedRamMb());
        assertEquals(5L, pool.getFreeRamMb());
        assertFalse(pool.isRamOvercommitted());

        // Over-booking rejected.
        assertFalse(pool.tryReserveKernelRam(10L));
        assertEquals(25L, pool.getLoadedKernelRamMb());

        // Pull RAM server -> total drops to 50 MB (< 95 MB used): no crash, flags overcommit.
        pool.reconfigureTotals(4, 2, 4, 6, 50L, 4, 100L, 1_000L, 0);
        assertTrue(pool.isRamOvercommitted());
        assertEquals(0L, pool.getFreeRamMb());
        assertFalse(pool.tryReserveActivePlanRam(1L));

        pool.releaseActivePlanRam(40L);
        pool.releasePinnedPlanRam(30L);
        assertEquals(25L, pool.getUsedRamMb());
        assertEquals(25L, pool.getFreeRamMb());
        assertFalse(pool.isRamOvercommitted());
        assertTrue(pool.tryReserveKernelRam(25L));
        assertEquals(50L, pool.getLoadedKernelRamMb());
    }

    @Test
    void thermalScalingAffectsEffectiveBatchAndGcuAndStopsWhenUnpowered() {
        NetworkState net = new NetworkState(1L);
        RackState rack = new RackState(1L);
        ComputeProfile gpu = ComputeProfile.mbcGpu(200L, 10_000L, 10, 16_384L, 0);
        rack.place(0, RackModuleSpec.server(1L, ServerFrontVariant.GPU, 4, 1, 200, 200, 100, gpu));
        rack.place(4, RackModuleSpec.cooling(2L, 2, 100, 50)); // 100 HU / 200 HU = 0.50 efficiency.
        net.addRack(rack);

        net.tick(1_000L, 1L);
        ComputePoolState pool = net.getComputePool();
        assertEquals(0.50, pool.getEffectiveComputeScale(), 1e-9);
        assertEquals(100L, pool.getEffectiveGcuPerSec());
        assertEquals(5, pool.getEffectiveBatchMultiplier());

        // Power outage drops compute scale and GCU/s to 0.
        net.tick(0L, 2L);
        assertFalse(net.getPowerGrid().isPowered());
        assertEquals(0.0, pool.getEffectiveComputeScale(), 1e-9);
        assertEquals(0L, pool.getEffectiveGcuPerSec());
        assertEquals(1, pool.getEffectiveBatchMultiplier());

        // Extreme heat clamps to MIN_THERMAL_EFFICIENCY (0.10).
        rack.setExtraComputeHeatHu(10_000);
        net.tick(1_000L, 3L);
        assertEquals(CoreConstants.MIN_THERMAL_EFFICIENCY, pool.getEffectiveComputeScale(), 1e-9);
        assertEquals(20L, pool.getEffectiveGcuPerSec());
    }
}
