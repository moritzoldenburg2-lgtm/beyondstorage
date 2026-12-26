package de.mts.beyondstorage.core.storage;

import de.mts.beyondstorage.core.compute.ComputeProfile;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.rack.RackModuleKind;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StoragePoolPriorityAndBandwidthTest {

    @Test
    void priorityClampingAndConstructorsWork() {
        StoragePartition def = new StoragePartition(1L, ResourceKind.ITEM, 100L, 10, 50);
        assertEquals(0L, def.getServerModuleId());
        assertEquals(0, def.getPriority());

        StoragePartition high = new StoragePartition(2L, ResourceKind.ITEM, 100L, 10, 50, 10L, 500);
        assertEquals(10L, high.getServerModuleId());
        assertEquals(100, high.getPriority());

        StoragePartition low = new StoragePartition(3L, ResourceKind.ITEM, 100L, 10, 50, 32, 11L, -999);
        assertEquals(11L, low.getServerModuleId());
        assertEquals(-100, low.getPriority());

        low.setRoutingMetadata(22L, 150);
        assertEquals(22L, low.getServerModuleId());
        assertEquals(100, low.getPriority());

        low.setRoutingMetadata(23L, -150);
        assertEquals(23L, low.getServerModuleId());
        assertEquals(-100, low.getPriority());
    }

    @Test
    void highPriorityEmptyNvmeBeatsLowPriorityPopulatedHddArchive() {
        long iron = ResourceKey.pack(ResourceKind.ITEM, 1L);
        StoragePool pool = new StoragePool();

        StoragePartition hddArchive = new StoragePartition(1L, ResourceKind.ITEM, 1_000L, 5, 20, 100L, -50);
        hddArchive.insert(iron, 100L, false);

        StoragePartition emptyNvme = new StoragePartition(2L, ResourceKind.ITEM, 50L, 20, 80, 200L, 100);

        // Mount low priority first, then high priority; high priority must sort ahead.
        assertTrue(pool.mount(hddArchive));
        assertTrue(pool.mount(emptyNvme));
        assertEquals(2L, pool.getPartitionAt(0).getPartitionId());
        assertEquals(1L, pool.getPartitionAt(1).getPartitionId());

        // Simulate and execute insert of 80 items: 50 go into empty NVMe (+100), remaining 30 spill to HDD (-50).
        assertEquals(80L, pool.insert(iron, 80L, true));
        assertEquals(0L, emptyNvme.getAmount(iron));
        assertEquals(100L, hddArchive.getAmount(iron));

        assertEquals(80L, pool.insert(iron, 80L, false));
        assertEquals(50L, emptyNvme.getAmount(iron));
        assertEquals(130L, hddArchive.getAmount(iron));
    }

    @Test
    void defragmentsWithinEqualPriorityAndPreservesStableOrder() {
        long copper = ResourceKey.pack(ResourceKind.ITEM, 2L);
        StoragePool pool = new StoragePool();

        StoragePartition p1 = new StoragePartition(1L, ResourceKind.ITEM, 100L, 10, 40, 10L, 50);
        StoragePartition p2 = new StoragePartition(2L, ResourceKind.ITEM, 100L, 10, 40, 10L, 50);
        StoragePartition p3 = new StoragePartition(3L, ResourceKind.ITEM, 100L, 10, 40, 10L, 50);
        StoragePartition low = new StoragePartition(4L, ResourceKind.ITEM, 100L, 10, 40, 20L, 10);

        // Pre-populate p3 (last in same-priority group) so defrag must pick p3 before empty p1/p2.
        p3.insert(copper, 40L, false);

        assertTrue(pool.mount(p1));
        assertTrue(pool.mount(p2));
        assertTrue(pool.mount(p3));
        assertTrue(pool.mount(low));

        // Stable order among equal priority: p1, p2, p3, then low.
        assertEquals(1L, pool.getPartitionAt(0).getPartitionId());
        assertEquals(2L, pool.getPartitionAt(1).getPartitionId());
        assertEquals(3L, pool.getPartitionAt(2).getPartitionId());
        assertEquals(4L, pool.getPartitionAt(3).getPartitionId());

        // Insert 70: 60 fill p3 (defrag), 10 go to p1 (first free in same priority), 0 to p2 or low.
        assertEquals(70L, pool.insert(copper, 70L, true));
        assertEquals(70L, pool.insert(copper, 70L, false));
        assertEquals(100L, p3.getAmount(copper));
        assertEquals(10L, p1.getAmount(copper));
        assertEquals(0L, p2.getAmount(copper));
        assertEquals(0L, low.getAmount(copper));

        // Flip priorities dynamically and refresh order; stability must still hold for ties.
        low.setRoutingMetadata(20L, 90);
        pool.refreshPriorityOrder();
        assertEquals(4L, pool.getPartitionAt(0).getPartitionId());
        assertEquals(1L, pool.getPartitionAt(1).getPartitionId());
        assertEquals(2L, pool.getPartitionAt(2).getPartitionId());
        assertEquals(3L, pool.getPartitionAt(3).getPartitionId());

        assertEquals(25L, pool.insert(copper, 25L, false));
        assertEquals(25L, low.getAmount(copper));
    }

    @Test
    void throttledInsertAndExtractEnforcePerServerBandwidthSpilloverAndSimulationAccuracy() {
        long item = ResourceKey.pack(ResourceKind.ITEM, 10L);
        long fluid = ResourceKey.pack(ResourceKind.FLUID, 20L);

        StoragePool pool = new StoragePool();
        // Primary server (id 100) has two high-priority drives sharing a single 3-item (750 sub-unit) budget.
        StoragePartition s1a = new StoragePartition(1L, ResourceKind.ITEM, 100L, 10, 50, 100L, 80);
        StoragePartition s1b = new StoragePartition(2L, ResourceKind.ITEM, 100L, 10, 50, 100L, 80);
        // Secondary server (id 200) has a lower-priority drive with 2-item (500 sub-unit) budget.
        StoragePartition s2a = new StoragePartition(3L, ResourceKind.ITEM, 100L, 10, 50, 200L, 10);
        // Unregistered server (id 300) and serverModuleId 0L are unthrottled.
        StoragePartition fluidS1 = new StoragePartition(4L, ResourceKind.FLUID, 1_000L, 5, 25, 100L, 80);

        s1a.insert(item, 99L, false); // only 1 free slot left; forces defrag + free-space spillover within server 100

        pool.mount(s1a);
        pool.mount(s1b);
        pool.mount(s2a);
        pool.mount(fluidS1);

        pool.configureServerBandwidth(100L, 750L); // 3 items OR 750 mB fluid per tick
        pool.configureServerBandwidth(200L, 500L); // 2 items per tick
        pool.configureServerBandwidth(0L, 0L);     // ignored

        // Simulate insert of 10 items:
        // - s1a takes 1 (defrag, server 100 used=250)
        // - s1b takes 2 (free-space, server 100 used=750, exhausted)
        // - s2a takes 2 (spillover to server 200, used=500, exhausted)
        // Total = 5, and simulation MUST NOT mutate real usage or partition amounts.
        assertEquals(5L, pool.insertThrottled(item, 10L, true));
        assertEquals(0L, pool.getServerBandwidthUsedSubUnits(100L));
        assertEquals(0L, pool.getServerBandwidthUsedSubUnits(200L));
        assertEquals(99L, s1a.getAmount(item));
        assertEquals(0L, s1b.getAmount(item));
        assertEquals(0L, s2a.getAmount(item));

        // Real insert matches simulation exactly.
        assertEquals(5L, pool.insertThrottled(item, 10L, false));
        assertEquals(100L, s1a.getAmount(item));
        assertEquals(2L, s1b.getAmount(item));
        assertEquals(2L, s2a.getAmount(item));
        assertEquals(750L, pool.getServerBandwidthUsedSubUnits(100L));
        assertEquals(500L, pool.getServerBandwidthUsedSubUnits(200L));

        // Server 100 fluid shares the exact same exhausted server budget.
        assertEquals(0L, pool.insertThrottled(fluid, 100L, false));

        // Reset tick restores full budgets.
        pool.resetServerBandwidthTick();
        assertEquals(0L, pool.getServerBandwidthUsedSubUnits(100L));
        assertEquals(0L, pool.getServerBandwidthUsedSubUnits(200L));

        // Extract simulation across multiple drives sharing server 100 + spillover to server 200.
        assertEquals(5L, pool.extractThrottled(item, 10L, true));
        assertEquals(0L, pool.getServerBandwidthUsedSubUnits(100L));
        assertEquals(100L, s1a.getAmount(item));

        assertEquals(5L, pool.extractThrottled(item, 10L, false));
        assertEquals(97L, s1a.getAmount(item)); // 3 extracted from s1a (750 sub-units)
        assertEquals(2L, s1b.getAmount(item));  // s1b skipped (server 100 exhausted)
        assertEquals(0L, s2a.getAmount(item));  // 2 extracted from s2a (500 sub-units)

        // Fluid insert on server 100 works after reset and costs 1 sub-unit/mB.
        pool.resetServerBandwidthTick();
        assertEquals(600L, pool.insertThrottled(fluid, 600L, false));
        assertEquals(600L, pool.getServerBandwidthUsedSubUnits(100L));
        // Only 150 sub-units left on server 100 -> item spills over to server 200 (500 left),
        // while 150 mB fluid still fits on server 100.
        assertEquals(1L, pool.insertThrottled(item, 1L, false));
        assertEquals(1L, s2a.getAmount(item));
        assertEquals(600L, pool.getServerBandwidthUsedSubUnits(100L));
        assertEquals(250L, pool.getServerBandwidthUsedSubUnits(200L));
        assertEquals(150L, pool.insertThrottled(fluid, 200L, false));
        assertEquals(750L, pool.getServerBandwidthUsedSubUnits(100L));

        // Unthrottled cases: serverModuleId == 0L, unregistered server, Long.MAX_VALUE cap.
        pool.resetServerBandwidthTick();
        StoragePartition unbound = new StoragePartition(5L, ResourceKind.ITEM, 100L, 10, 50, 0L, 100);
        StoragePartition unreg = new StoragePartition(6L, ResourceKind.ITEM, 100L, 10, 50, 999L, 95);
        pool.mount(unbound);
        pool.mount(unreg);
        assertEquals(200L, pool.insertThrottled(item, 200L, false));
        assertEquals(100L, unbound.getAmount(item));
        assertEquals(100L, unreg.getAmount(item));

        pool.clearServerBandwidths();
        assertEquals(0, pool.getServerCount());
        assertEquals(Long.MAX_VALUE, pool.getServerBandwidthCapacitySubUnits(100L));

        pool.configureServerBandwidth(100L, Long.MAX_VALUE);
        assertEquals(Long.MAX_VALUE, pool.getServerBandwidthCapacitySubUnits(100L));
        pool.resetServerBandwidthTick();
        assertEquals(50L, pool.extractThrottled(item, 50L, false));
        assertEquals(0L, pool.getServerBandwidthUsedSubUnits(100L));
    }

    @Test
    void networkTickScalesServerBandwidthByThermalEfficiencyAndPower() {
        long item = ResourceKey.pack(ResourceKind.ITEM, 1L);
        StoragePool pool = new StoragePool();
        StoragePartition drive = new StoragePartition(1L, ResourceKind.ITEM, 10_000L, 100, 100, 1L, 50);
        pool.mount(drive);

        NetworkState net = new NetworkState(1L, pool);
        RackState rack = new RackState(10L);

        RackModuleSpec server = RackModuleSpec.server(
                1L,
                ServerFrontVariant.STORAGE,
                4,
                1,
                100,
                100,
                100,
                ComputeProfile.NONE,
                0,
                0,
                50,
                1_000L,
                true,
                1L
        );
        assertEquals(50, server.getStoragePriority());
        assertEquals(1_000L, server.getMaxStorageBwUnitsPerTick());
        assertTrue(server.isPulloutCapable());
        assertFalse(RackModuleSpec.server(99L, ServerFrontVariant.STORAGE, 2, 1, 10, 20, 10).isPulloutCapable());

        rack.place(0, server);
        // Cooling = 100 HU vs heat = 200 HU -> efficiency = 0.5
        rack.place(4, RackModuleSpec.cooling(2L, 1, 100, 20));
        net.addRack(rack);

        // Powered tick: effective BW = floor(1000 * 0.5) = 500 sub-units (2 items).
        net.tick(1_000L, 1L);
        assertEquals(0.5, rack.getLastEfficiency(), 1e-9);
        assertEquals(500L, pool.getServerBandwidthCapacitySubUnits(1L));
        assertEquals(2L, pool.insertThrottled(item, 10L, false));

        // Next tick unpowered: effective BW = 0L.
        net.tick(0L, 2L);
        assertEquals(0L, pool.getServerBandwidthCapacitySubUnits(1L));
        assertEquals(0L, pool.insertThrottled(item, 10L, false));

        // Add sufficient cooling (200 more HU -> 300 total >= 200 heat -> eff 1.0), powered tick -> 1000 sub-units (4 items).
        rack.place(5, RackModuleSpec.cooling(3L, 1, 200, 20));
        net.tick(1_000L, 3L);
        assertEquals(1.0, rack.getLastEfficiency(), 1e-9);
        assertEquals(1_000L, pool.getServerBandwidthCapacitySubUnits(1L));
        assertEquals(4L, pool.insertThrottled(item, 10L, false));
    }

    @Test
    void frontFanFloorCapAndOpenDrawerHeatPenaltyWork() {
        long item = ResourceKey.pack(ResourceKind.ITEM, 1L);
        StoragePool pool = new StoragePool();
        StoragePartition drive = new StoragePartition(1L, ResourceKind.ITEM, 100L, 20, 100, 1L, 0);
        pool.mount(drive);

        RackState rack = new RackState(1L);
        RackModuleSpec server = RackModuleSpec.server(
                1L,
                ServerFrontVariant.STORAGE,
                4,
                1,
                40,
                80,
                50,
                ComputeProfile.NONE,
                50,   // chassisBaseHeatHu floor
                30,   // internalFanCoolingHu
                100,  // storagePriority
                2_000L,
                true,
                1L
        );
        // Also mount a non-SERVER module to verify fan logic only applies to SERVER modules.
        RackModuleSpec sw = RackModuleSpec.networkSwitch(2L, 1, 8, 1_000, 10, 20, 10);
        assertTrue(rack.place(2, server));
        assertTrue(rack.place(6, sw));

        // Raw idle heat for server = 40 + 20 = 60. With fan -30 -> 30, floored at chassisBaseHeatHu = 50.
        // Plus switch idle 10 = 60.
        assertEquals(60, rack.getIdleHeatHu(pool));
        assertEquals(60, rack.getCurrentHeatHu(pool, 0));

        // Raw max heat for server = 80 + 100 = 180. With fan -30 -> 150 (>= floor 50).
        // Plus switch max 20 = 170.
        assertEquals(170, rack.getMaxHeatHu(pool));

        // Fill drive completely so current heat == max heat (150 server + 10 switch idle = 160).
        // Wait: currentHeat uses server.getIdleHeatHu() (40) + drive.getCurrentHeatHu() (100) = 140 raw.
        // With fan -30 -> 110 (>= floor 50). Plus switch idle 10 = 120.
        drive.insert(item, 100L, false);
        assertEquals(120, rack.getCurrentHeatHu(pool, 0));

        // Test openDrawerBaseU validation & revision bump.
        assertEquals(-1, rack.getOpenDrawerBaseU());
        assertThrows(IllegalArgumentException.class, () -> rack.setOpenDrawerBaseU(-2));
        assertThrows(IllegalArgumentException.class, () -> rack.setOpenDrawerBaseU(16));

        long revBefore = rack.getRevision();
        rack.setOpenDrawerBaseU(2);
        assertEquals(2, rack.getOpenDrawerBaseU());
        assertEquals(revBefore + 1, rack.getRevision());
        // Setting same value does not bump revision.
        rack.setOpenDrawerBaseU(2);
        assertEquals(revBefore + 1, rack.getRevision());

        // Server effective heat = 110. Open drawer penalty = (110 + 3) / 4 = 28 -> 138. Plus switch 10 = 148.
        assertEquals(148, rack.getCurrentHeatHu(pool, 0));
        // getIdleHeatHu and getMaxHeatHu must NOT include open-drawer penalty.
        assertEquals(60, rack.getIdleHeatHu(pool));
        assertEquals(170, rack.getMaxHeatHu(pool));

        // Removing module via an upper U slot (slot 5 belongs to baseU 2) resets openDrawerBaseU to -1.
        assertEquals(server, rack.removeAt(5));
        assertEquals(-1, rack.getOpenDrawerBaseU());
        assertEquals(10, rack.getCurrentHeatHu(pool, 0));

        // clearOpenDrawer clears back to -1.
        rack.setOpenDrawerBaseU(6);
        assertEquals(6, rack.getOpenDrawerBaseU());
        rack.clearOpenDrawer();
        assertEquals(-1, rack.getOpenDrawerBaseU());
    }

    @Test
    void rackModuleSpecClampsPriorityAndRejectsNegativeFields() {
        RackModuleSpec clamped = RackModuleSpec.server(
                1L, ServerFrontVariant.STORAGE, 2, 1, 10, 20, 10,
                ComputeProfile.NONE, 0, 0, 999, 0L, false
        );
        assertEquals(100, clamped.getStoragePriority());

        assertThrows(IllegalArgumentException.class, () -> new RackModuleSpec(
                2L, RackModuleKind.SERVER, ServerFrontVariant.STORAGE, 2, 0, 1, 0,
                10, 20, 0, 10, 0L, 0L, null, ComputeProfile.NONE, -1, 0, 0, 0L, false));
        assertThrows(IllegalArgumentException.class, () -> new RackModuleSpec(
                3L, RackModuleKind.SERVER, ServerFrontVariant.STORAGE, 2, 0, 1, 0,
                10, 20, 0, 10, 0L, 0L, null, ComputeProfile.NONE, 0, -1, 0, 0L, false));
        assertThrows(IllegalArgumentException.class, () -> new RackModuleSpec(
                4L, RackModuleKind.SERVER, ServerFrontVariant.STORAGE, 2, 0, 1, 0,
                10, 20, 0, 10, 0L, 0L, null, ComputeProfile.NONE, 0, 0, 0, -1L, false));
    }
}
