package de.mts.beyondstorage.core.network;

import com.sun.management.ThreadMXBean;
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
 * Hard QA gate verifying zero heap allocations across 50,000 steady-state network ticks
 * including 2,500 cooling-tower and 4-slot extractor batches plus router rule/cycle checks.
 */
class ZeroAllocationNetworkTickTest {
    private static final int WARMUP_TICKS = 200_000;
    private static final int MEASURED_TICKS = 50_000;

    @Test
    void fullNetworkTickAllocatesZeroBytesInSteadyState() {
        java.lang.management.ThreadMXBean baseBean = ManagementFactory.getThreadMXBean();
        assertTrue(baseBean instanceof ThreadMXBean, "Expected com.sun.management.ThreadMXBean");
        ThreadMXBean threadBean = (ThreadMXBean) baseBean;
        assertTrue(threadBean.isThreadAllocatedMemorySupported(), "Thread allocated memory tracking must be supported");
        threadBean.setThreadAllocatedMemoryEnabled(true);

        long coolantKey = ResourceKey.pack(ResourceKind.FLUID, 1L);
        long monoKey = ResourceKey.pack(ResourceKind.FLUID, 2L);
        long dopedKey = ResourceKey.pack(ResourceKind.FLUID, 3L);
        long itemInKey = ResourceKey.pack(ResourceKind.ITEM, 1L);

        StoragePool pool = new StoragePool(8);
        StoragePartition itemPart = new StoragePartition(1L, ResourceKind.ITEM, 100_000_000L, 20, 200, 64, 1L, 80);
        StoragePartition fluidPart = new StoragePartition(2L, ResourceKind.FLUID, 500_000_000L, 30, 300, 64, 1L, 80);
        assertTrue(pool.mount(itemPart));
        assertTrue(pool.mount(fluidPart));

        // Generous steady-state stock so no key hits 0 or capacity during warmup + measurement.
        pool.insert(coolantKey, 500_000_000L, false);
        pool.insert(itemInKey, 500_000_000L, false);
        pool.insert(monoKey, 1_000L, false);
        pool.insert(dopedKey, 1_000L, false);

        NetworkState net = new NetworkState(1L, pool);
        net.setDielectricCoolantKey(coolantKey);
        net.setRackLinkPorts(1);
        net.setGateCount(2);
        net.setTerminalCount(2);

        RackState rack1 = new RackState(10L);
        rack1.setHasCoolingTower(true);
        rack1.setCoolantModeRequested(true);
        rack1.place(0, RackModuleSpec.server(
                1L, ServerFrontVariant.STORAGE, 4, 1, 80, 200, 120,
                de.mts.beyondstorage.core.compute.ComputeProfile.NONE,
                50, 30, 80, 25_000L, true, 1L, 2L
        ));
        rack1.setOpenDrawerBaseU(0);
        rack1.place(4, RackModuleSpec.networkSwitch(2L, 1, 16, 16_384, 20, 50, 80));
        rack1.place(5, RackModuleSpec.cooling(3L, 2, 250, 60));
        rack1.place(7, RackModuleSpec.power(4L, 2, 1_000_000L, 10_000L, 10, 30));

        RackState rack2 = new RackState(20L);
        rack2.setHasCoolingTower(true);
        rack2.setCoolantModeRequested(true);
        rack2.place(0, RackModuleSpec.server(5L, ServerFrontVariant.COMPUTE, 4, 1, 120, 300, 200));
        rack2.place(4, RackModuleSpec.router(6L, 1, 1, 15, 40, 40));
        rack2.place(5, RackModuleSpec.cooling(7L, 2, 250, 60));

        net.addRack(rack1);
        net.addRack(rack2);

        ExtractorNode ext = new ExtractorNode(1L);
        ext.configureCondensateSlot(0, monoKey, 200L, 20);
        ext.configureSlot(1, dopedKey, 200L, itemInKey, 1L, 30);
        ext.configureCondensateSlot(2, coolantKey, 200L, 20);
        ext.configureCondensateSlot(3, monoKey, 800L, 40);
        net.addExtractor(ext);

        RouterLink link = new RouterLink(1L, 1L, 2L);
        link.setFeBridgeEnabled(true);
        link.setMaxFeBridgePerTick(5_000L);
        link.getInboundRules().setMode(RouterPermission.MODE_WHITELIST);
        link.getInboundRules().setRule(monoKey, (byte) (RouterPermission.VISIBLE | RouterPermission.TRANSFER));
        link.getOutboundRules().setMode(RouterPermission.MODE_BLACKLIST);
        link.getOutboundRules().setRule(dopedKey, RouterPermission.CRAFTING);
        net.addRouterLink(link);

        RouterCycleGuard guard = new RouterCycleGuard(16, 8);

        long tick = 0L;
        long sink = runTicks(net, link, guard, monoKey, dopedKey, tick, WARMUP_TICKS);
        tick += WARMUP_TICKS;

        sink ^= threadBean.getCurrentThreadAllocatedBytes();
        sink ^= runTicks(net, link, guard, monoKey, dopedKey, tick, MEASURED_TICKS);
        tick += MEASURED_TICKS;

        long before = threadBean.getCurrentThreadAllocatedBytes();
        sink ^= runTicks(net, link, guard, monoKey, dopedKey, tick, MEASURED_TICKS);
        long after = threadBean.getCurrentThreadAllocatedBytes();

        long allocatedBytes = after - before;
        assertEquals(0L, allocatedBytes,
                "Expected 0 bytes allocated over " + MEASURED_TICKS + " steady-state ticks (sink=" + sink
                        + "), got " + allocatedBytes);
    }

    private static long runTicks(
            NetworkState net,
            RouterLink link,
            RouterCycleGuard guard,
            long monoKey,
            long dopedKey,
            long startTick,
            int tickCount
    ) {
        long sink = 0L;
        for (int i = 0; i < tickCount; i++) {
            long currentTick = startTick + i;
            // Alternate slight surplus and deficit to exercise both UPS charge and discharge paths.
            long inputFe = ((i & 1) == 0) ? 2_000L : 800L;
            net.tick(inputFe, currentTick);

            // Exercise router rule evaluation, FE bridge limit, bandwidth bottleneck, and cycle guard.
            sink += link.getInboundRules().evaluatePermissions(monoKey);
            sink += link.getOutboundRules().evaluatePermissions(dopedKey);
            sink += link.computeEffectiveBandwidthSubUnits(net.getBandwidthPool().getRemainingSubUnits(), 50_000L);
            sink += link.computeAllowedFeTransfer(1_200L);

            guard.reset();
            if (guard.tryEnter(1L) && guard.tryEnter(2L)) {
                sink += guard.getCurrentDepth();
                guard.leave();
            }
            sink += net.getRackAt(0).getLastCurrentHeatHu();
            sink += (long) (net.getRackAt(0).getLastEfficiency() * 100.0);
        }
        return sink;
    }
}
