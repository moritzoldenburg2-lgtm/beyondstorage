package de.mts.beyondstorage.core.network;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.compute.ComputeProfile;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BandwidthLatchingAndDriveBwTest {

    @Test
    void directionalConsumptionLatchesAcrossResetTickAndMaintains20TickRollingWindow() {
        BandwidthPool bw = new BandwidthPool();
        bw.configureTotalBwPerTick(100L); // 25,000 sub-units/t

        assertEquals(0L, bw.getUsedSubUnits());
        assertEquals(0L, bw.getIngressUsedSubUnits());
        assertEquals(0L, bw.getEgressUsedSubUnits());
        assertEquals(0L, bw.getLastTickUsedSubUnits());
        assertEquals(0L, bw.getEffectiveDisplayedSubUnits());

        // Tick 1: 4,000 INGRESS + 6,000 EGRESS + 2,000 INTERNAL = 12,000 total
        assertEquals(4_000L, bw.consumeUpTo(4_000L, BandwidthPool.DIR_INGRESS));
        assertTrue(bw.tryConsumeExact(6_000L, BandwidthPool.DIR_EGRESS));
        assertEquals(2_000L, bw.consumeUpTo(2_000L)); // DIR_INTERNAL default

        assertEquals(12_000L, bw.getUsedSubUnits());
        assertEquals(4_000L, bw.getIngressUsedSubUnits());
        assertEquals(6_000L, bw.getEgressUsedSubUnits());
        assertEquals(13_000L, bw.getRemainingSubUnits());

        // Reset tick latches finished values and keeps effectiveDisplayed > 0 immediately after reset!
        bw.resetTick();
        assertEquals(0L, bw.getUsedSubUnits());
        assertEquals(0L, bw.getIngressUsedSubUnits());
        assertEquals(0L, bw.getEgressUsedSubUnits());

        assertEquals(12_000L, bw.getLastTickUsedSubUnits());
        assertEquals(4_000L, bw.getLastTickIngressSubUnits());
        assertEquals(6_000L, bw.getLastTickEgressSubUnits());

        assertEquals(12_000L / 20L, bw.getRolling20AvgTotalSubUnitsPerTick());
        assertEquals(4_000L / 20L, bw.getRolling20AvgIngressSubUnitsPerTick());
        assertEquals(6_000L / 20L, bw.getRolling20AvgEgressSubUnitsPerTick());

        assertEquals(12_000L, bw.getEffectiveDisplayedSubUnits());
        assertEquals(4_000L, bw.getEffectiveDisplayedIngressSubUnits());
        assertEquals(6_000L, bw.getEffectiveDisplayedEgressSubUnits());

        // Fill remaining 19 ticks of the 20-tick window with identical traffic -> rolling avg reaches exact steady state!
        for (int t = 1; t < 20; t++) {
            assertEquals(4_000L, bw.consumeUpTo(4_000L, BandwidthPool.DIR_INGRESS));
            assertTrue(bw.tryConsumeExact(6_000L, BandwidthPool.DIR_EGRESS));
            assertTrue(bw.tryConsumeExact(2_000L));
            bw.resetTick();
        }

        assertEquals(12_000L, bw.getRolling20AvgTotalSubUnitsPerTick());
        assertEquals(4_000L, bw.getRolling20AvgIngressSubUnitsPerTick());
        assertEquals(6_000L, bw.getRolling20AvgEgressSubUnitsPerTick());
        assertEquals(12_000L, bw.getEffectiveDisplayedSubUnits());
        assertEquals(4_000L, bw.getEffectiveDisplayedIngressSubUnits());
        assertEquals(6_000L, bw.getEffectiveDisplayedEgressSubUnits());

        // Even after 1 silent tick, rolling 20-tick average still keeps effectiveDisplayed > 0 (19/20 of traffic).
        bw.resetTick();
        assertEquals(0L, bw.getLastTickUsedSubUnits());
        assertEquals((19L * 12_000L) / 20L, bw.getRolling20AvgTotalSubUnitsPerTick());
        assertEquals((19L * 12_000L) / 20L, bw.getEffectiveDisplayedSubUnits());
        assertEquals((19L * 4_000L) / 20L, bw.getEffectiveDisplayedIngressSubUnits());
        assertEquals((19L * 6_000L) / 20L, bw.getEffectiveDisplayedEgressSubUnits());

        // After 19 more silent ticks (20 total silent ticks), rolling averages decay cleanly to 0.
        for (int t = 0; t < 19; t++) {
            bw.resetTick();
        }
        assertEquals(0L, bw.getRolling20AvgTotalSubUnitsPerTick());
        assertEquals(0L, bw.getRolling20AvgIngressSubUnitsPerTick());
        assertEquals(0L, bw.getRolling20AvgEgressSubUnitsPerTick());
        assertEquals(0L, bw.getEffectiveDisplayedSubUnits());
        assertEquals(0L, bw.getEffectiveDisplayedIngressSubUnits());
        assertEquals(0L, bw.getEffectiveDisplayedEgressSubUnits());

        // Verify exact cap rejection does not mutate directional counters.
        assertFalse(bw.tryConsumeExact(30_000L, BandwidthPool.DIR_INGRESS));
        assertEquals(0L, bw.getIngressUsedSubUnits());
    }

    @Test
    void networkTickPreservesLatchedBandwidthAndPerServerDriveBandwidthPlusStorageMetrics() {
        long itemA = ResourceKey.pack(ResourceKind.ITEM, 1L);
        long fluidA = ResourceKey.pack(ResourceKind.FLUID, 2L);

        StoragePool pool = new StoragePool(2); // small initial cap to exercise array growth too
        StoragePartition srv1Item1 = new StoragePartition(1L, ResourceKind.ITEM, 10_000L, 10, 50, 101L, 80);
        StoragePartition srv1Item2 = new StoragePartition(2L, ResourceKind.ITEM, 20_000L, 10, 50, 101L, 70);
        StoragePartition srv1Fluid = new StoragePartition(3L, ResourceKind.FLUID, 50_000L, 10, 50, 101L, 60);
        StoragePartition srv2Item = new StoragePartition(4L, ResourceKind.ITEM, 40_000L, 10, 50, 202L, 50);

        pool.mount(srv1Item1);
        pool.mount(srv1Item2);
        pool.mount(srv1Fluid);
        pool.mount(srv2Item);

        // Verify per-server storage capacity & used metrics across mounted drives.
        assertEquals(80_000L, pool.getServerStorageCapacity(101L));
        assertEquals(40_000L, pool.getServerStorageCapacity(202L));
        assertEquals(0L, pool.getServerStorageCapacity(999L));
        assertEquals(0L, pool.getServerStorageCapacity(0L));

        NetworkState net = new NetworkState(1L, pool);
        RackState rack = new RackState(10L);
        rack.place(0, RackModuleSpec.server(
                101L, ServerFrontVariant.STORAGE, 4, 1, 20, 60, 50,
                ComputeProfile.NONE, 0, 0, 80, 2_000L, true, 1L, 2L, 3L
        ));
        rack.place(4, RackModuleSpec.server(
                202L, ServerFrontVariant.STORAGE, 4, 1, 20, 60, 50,
                ComputeProfile.NONE, 0, 0, 50, 1_000L, true, 4L
        ));
        rack.place(8, RackModuleSpec.networkSwitch(301L, 1, 16, 40, 10, 20, 30)); // 40 * 250 = 10,000 sub-units/t
        rack.place(9, RackModuleSpec.cooling(302L, 2, 1_000, 30));
        net.addRack(rack);

        // Initial tick configures switch & per-server drive bandwidth capacities.
        net.tick(1_000L, 0L);
        assertEquals(40L * CoreConstants.SUB_UNITS_PER_BW, net.getBandwidthPool().getCapacitySubUnits());
        assertEquals(2_000L, pool.getServerDriveBwCapacitySubUnits(101L));
        assertEquals(1_000L, pool.getServerDriveBwCapacitySubUnits(202L));
        assertEquals(0L, pool.getServerDriveBwCapacitySubUnits(999L));
        assertEquals(Long.MAX_VALUE, pool.getServerBandwidthCapacitySubUnits(999L)); // backward-compat preserved!
        assertEquals(3_000L, pool.getTotalDriveBwCapacitySubUnits());

        // Simulate 20 ticks of traffic: each tick inserts 10 items (2,500 sub-units -> 8 items=2,000 on srv 101,
        // 2 items=500 on srv 202) and extracts 2 items (500 sub-units from srv 101? Wait: srv 101 exhausted at 2,000,
        // so extract spills to srv 202 for 2 items = 500 sub-units -> srv 202 hits 1,000 sub-units!).
        for (int t = 1; t <= 20; t++) {
            long bwIn = net.getBandwidthPool().consumeUpTo(2_500L, BandwidthPool.DIR_INGRESS);
            assertEquals(2_500L, bwIn);
            assertEquals(10L, pool.insertThrottled(itemA, 10L, false));

            long bwOut = net.getBandwidthPool().consumeUpTo(500L, BandwidthPool.DIR_EGRESS);
            assertEquals(500L, bwOut);
            assertEquals(2L, pool.extractThrottled(itemA, 2L, false));

            assertEquals(2_000L, pool.getServerBandwidthUsedSubUnits(101L));
            assertEquals(1_000L, pool.getServerBandwidthUsedSubUnits(202L));

            // Advance NetworkState.tick -> resets current used to 0, but latches lastTick and rolling20!
            net.tick(1_000L, t);

            assertEquals(0L, net.getBandwidthPool().getUsedSubUnits());
            assertEquals(3_000L, net.getBandwidthPool().getLastTickUsedSubUnits());
            assertEquals(2_500L, net.getBandwidthPool().getLastTickIngressSubUnits());
            assertEquals(500L, net.getBandwidthPool().getLastTickEgressSubUnits());
            assertTrue(net.getBandwidthPool().getEffectiveDisplayedSubUnits() >= 3_000L);

            assertEquals(0L, pool.getServerBandwidthUsedSubUnits(101L));
            assertEquals(2_000L, pool.getServerDriveBwLastTickUsedSubUnits(101L));
            assertEquals(1_000L, pool.getServerDriveBwLastTickUsedSubUnits(202L));
            assertEquals(3_000L, pool.getTotalDriveBwLastTickUsedSubUnits());
            assertEquals(2_000L, pool.getServerDriveBwEffectiveSubUnitsPerTick(101L));
            assertEquals(1_000L, pool.getServerDriveBwEffectiveSubUnitsPerTick(202L));
            assertEquals(3_000L, pool.getTotalDriveBwEffectiveSubUnitsPerTick());
        }

        // After 20 ticks of steady traffic, rolling averages equal exact per-tick rates!
        assertEquals(3_000L, net.getBandwidthPool().getRolling20AvgTotalSubUnitsPerTick());
        assertEquals(2_500L, net.getBandwidthPool().getRolling20AvgIngressSubUnitsPerTick());
        assertEquals(500L, net.getBandwidthPool().getRolling20AvgEgressSubUnitsPerTick());

        assertEquals(2_000L, pool.getServerDriveBwRollingAvgSubUnitsPerTick(101L));
        assertEquals(1_000L, pool.getServerDriveBwRollingAvgSubUnitsPerTick(202L));
        assertEquals(3_000L, pool.getTotalDriveBwRollingAvgSubUnitsPerTick());

        // Check per-server storage used: 20 ticks * (8 inserted on 101, +2-2=0 net on 202) = 160 on 101, 0 on 202.
        pool.insert(fluidA, 1_500L, false); // goes to srv1Fluid (server 101)
        assertEquals(160L + 1_500L, pool.getServerStorageUsed(101L));
        assertEquals(0L, pool.getServerStorageUsed(202L));

        // Verify clearServerBandwidths resets serverCount and history cleanly, and Long.MAX_VALUE is ignored in total cap.
        pool.clearServerBandwidths();
        assertEquals(0, pool.getServerCount());
        assertEquals(0L, pool.getTotalDriveBwCapacitySubUnits());
        assertEquals(0L, pool.getTotalDriveBwRollingAvgSubUnitsPerTick());

        for (long id = 1L; id <= 12L; id++) {
            pool.configureServerBandwidth(id, (id == 12L) ? Long.MAX_VALUE : 100L);
        }
        assertEquals(12, pool.getServerCount());
        assertEquals(1_100L, pool.getTotalDriveBwCapacitySubUnits());
        assertEquals(0L, pool.getServerDriveBwCapacitySubUnits(12L));
    }
}
