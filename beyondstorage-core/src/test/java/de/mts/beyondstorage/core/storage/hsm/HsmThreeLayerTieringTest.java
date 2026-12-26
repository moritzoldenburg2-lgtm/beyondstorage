package de.mts.beyondstorage.core.storage.hsm;

import de.mts.beyondstorage.core.fabric.AggregatedLinkEdge;
import de.mts.beyondstorage.core.fabric.EcmpFabricSolver;
import de.mts.beyondstorage.core.fabric.FabricFlowDemand;
import de.mts.beyondstorage.core.fabric.FabricNode;
import de.mts.beyondstorage.core.fabric.FabricSnapshot;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.rack.RackThermalCalculator;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HsmThreeLayerTieringTest {
    private static final long IRON = ResourceKey.pack(ResourceKind.ITEM, 1L);
    private static final long COBBLE = ResourceKey.pack(ResourceKind.ITEM, 2L);
    private static final long DIAMOND = ResourceKey.pack(ResourceKind.ITEM, 3L);
    private static final long GOLD = ResourceKey.pack(ResourceKind.ITEM, 4L);

    private static StoragePartition makePart(long partId, long serverId, long cap, StorageLayerRole role, int volId, int idleHu, int maxHu) {
        StoragePartition p = new StoragePartition(partId, ResourceKind.ITEM, cap, idleHu, maxHu, serverId, 0);
        p.setVolumeId(volId);
        p.setLayerRole(role, false);
        return p;
    }

    @Test
    void tierRoutingPinToHotAndWriteAroundColdWorkCorrectly() {
        StoragePool pool = new StoragePool();
        StoragePartition t0 = makePart(1, 100, 1000, StorageLayerRole.HOT_CACHE, 0, 5, 14);
        StoragePartition t1 = makePart(2, 200, 1000, StorageLayerRole.WARM_ACTIVE, 0, 3, 8);
        StoragePartition t2 = makePart(3, 300, 2000, StorageLayerRole.COLD_BULK, 0, 1, 10);
        pool.mount(t0);
        pool.mount(t1);
        pool.mount(t2);

        HsmTieringEngine hsm = pool.getHsmEngine();
        hsm.setKeyPolicy(0, DIAMOND, TieringPolicy.PIN_TO_HOT);
        hsm.setKeyPolicy(0, COBBLE, TieringPolicy.WRITE_AROUND_COLD);

        assertEquals(200, pool.insert(IRON, 200, false));
        assertEquals(200, t0.getAmount(IRON));

        assertEquals(300, pool.insert(DIAMOND, 300, false));
        assertEquals(300, t0.getAmount(DIAMOND));

        // WRITE_AROUND_COLD bypasses Tier 0 and writes directly to Tier 2.
        assertEquals(500, pool.insert(COBBLE, 500, false));
        assertEquals(0, t0.getAmount(COBBLE));
        assertEquals(0, t1.getAmount(COBBLE));
        assertEquals(500, t2.getAmount(COBBLE));
        assertFalse(hsm.didLastWriteBypassSaturatedTier0());

        // Fill Tier 0 past 80% high watermark (500 already + 400 = 900/1000 = 90%).
        assertEquals(400, pool.insert(GOLD, 400, false));
        assertEquals(900, t0.getUsedAmount());

        // Tick destaging: should push unpinned cold data down to <= 60% (600) while keeping DIAMOND pinned!
        hsm.setMigrationBudgetPerTick(500);
        hsm.tick(1L, FabricSnapshot.EMPTY);
        assertEquals(300, t0.getAmount(DIAMOND));
        assertEquals(600, t0.getUsedAmount());
        assertEquals(300, t1.getUsedAmount());
        assertEquals(HsmTieringEngine.STATUS_IDLE, hsm.getHysteresisStatus(0));
    }

    @Test
    void hysteresisBandDoesNotDestageBetweenLowAndHighWatermark() {
        StoragePool pool = new StoragePool();
        StoragePartition t0 = makePart(1, 100, 1000, StorageLayerRole.HOT_CACHE, 0, 5, 14);
        StoragePartition t1 = makePart(2, 200, 1000, StorageLayerRole.WARM_ACTIVE, 0, 3, 8);
        pool.mount(t0);
        pool.mount(t1);

        // 70% fill is between low (60%) and high (80%) watermarks: idle!
        assertEquals(700, pool.insert(IRON, 700, false));
        HsmTieringEngine hsm = pool.getHsmEngine();
        hsm.tick(1L, FabricSnapshot.EMPTY);
        assertEquals(700, t0.getUsedAmount());
        assertEquals(0, t1.getUsedAmount());
        assertFalse(hsm.isDestagingActive(0));

        // Push to 85% (> 80% high watermark) with small migration budget to observe multi-tick hysteresis.
        assertEquals(150, pool.insert(GOLD, 150, false));
        hsm.setMigrationBudgetPerTick(100);
        hsm.tick(2L, FabricSnapshot.EMPTY);
        assertEquals(750, t0.getUsedAmount());
        assertTrue(hsm.isTier0DestagingActive(0));
        assertEquals(HsmTieringEngine.STATUS_DESTAGING_ACTIVE, hsm.getHysteresisStatus(0));

        hsm.tick(3L, FabricSnapshot.EMPTY);
        assertEquals(650, t0.getUsedAmount());
        assertTrue(hsm.isTier0DestagingActive(0));

        hsm.tick(4L, FabricSnapshot.EMPTY);
        assertEquals(600, t0.getUsedAmount());
        assertFalse(hsm.isTier0DestagingActive(0));
        assertEquals(HsmTieringEngine.STATUS_IDLE, hsm.getHysteresisStatus(0));
    }

    @Test
    void heatTrackerSaturatesDecaysAndDrivesAutoPromotion() {
        PrimitiveHeatTracker tracker = new PrimitiveHeatTracker();
        tracker.setHeatForKey(IRON, 65_000);
        tracker.recordReadKey(IRON, 2_000);
        assertEquals(PrimitiveHeatTracker.MAX_HEAT, tracker.getHeatForKey(IRON));

        tracker.stepDecaySlice(tracker.getCapacity());
        assertEquals(PrimitiveHeatTracker.MAX_HEAT >>> 1, tracker.getHeatForKey(IRON));

        StoragePool pool = new StoragePool();
        StoragePartition t0 = makePart(1, 100, 1000, StorageLayerRole.HOT_CACHE, 0, 5, 14);
        StoragePartition t1 = makePart(2, 200, 1000, StorageLayerRole.WARM_ACTIVE, 0, 3, 8);
        StoragePartition t2 = makePart(3, 300, 1000, StorageLayerRole.COLD_BULK, 0, 1, 10);
        pool.mount(t0);
        pool.mount(t1);
        pool.mount(t2);

        // Seed directly into Tier 2.
        t2.insert(IRON, 100, false);
        HsmTieringEngine hsm = pool.getHsmEngine();
        hsm.putVolume(new StorageVolumeConfig(0, "Main", 0.80f, 0.60f, 0.85f, 0.65f, 512, 200));

        // Hot reads raise heat above 512 threshold.
        for (int i = 0; i < 4; i++) {
            assertEquals(1, pool.extract(IRON, 1, false));
        }
        assertTrue(hsm.getHeatTracker().getHeatForKey(IRON) >= 512);

        // First tick promotes Tier 2 -> Tier 1; second tick promotes Tier 1 -> Tier 0.
        hsm.tick(1L, FabricSnapshot.EMPTY);
        assertEquals(96, t1.getAmount(IRON));
        assertEquals(0, t2.getAmount(IRON));

        hsm.tick(2L, FabricSnapshot.EMPTY);
        assertEquals(96, t0.getAmount(IRON));
        assertEquals(0, t1.getAmount(IRON));
        assertTrue(hsm.getPromotionsPerSec(0) > 0L);
    }

    @Test
    void saturatedTier0TriggersWriteThroughBypassWithZeroLoss() {
        StoragePool pool = new StoragePool();
        StoragePartition t0 = makePart(1, 100, 100, StorageLayerRole.HOT_CACHE, 0, 5, 14);
        StoragePartition t1 = makePart(2, 200, 500, StorageLayerRole.WARM_ACTIVE, 0, 3, 8);
        StoragePartition t2 = makePart(3, 300, 500, StorageLayerRole.COLD_BULK, 0, 1, 10);
        pool.mount(t0);
        pool.mount(t1);
        pool.mount(t2);

        HsmTieringEngine hsm = pool.getHsmEngine();
        // Saturate Tier 0 with pinned items so inline eviction cannot free space.
        hsm.setKeyPolicy(0, DIAMOND, TieringPolicy.PIN_TO_HOT);
        assertEquals(100, pool.insert(DIAMOND, 100, false));
        assertEquals(100, t0.getUsedAmount());

        // Write more while Tier 0 is 100% saturated: must bypass cleanly into Tier 1 without blocking or losing items.
        assertEquals(250, pool.insertThrottled(IRON, 250, false));
        assertTrue(hsm.didLastWriteBypassSaturatedTier0());
        assertEquals(250, t1.getAmount(IRON));
        assertEquals(100, t0.getAmount(DIAMOND));
        assertEquals(HsmTieringEngine.STATUS_BYPASS_SATURATED, hsm.getHysteresisStatus(0));
        assertTrue(hsm.getBypassItemsPerSec(0) >= 250L);

        // Multi-volume writeAcrossNetwork must preserve bypass flag from Volume 0.
        StoragePartition v1t2 = makePart(4, 400, 500, StorageLayerRole.COLD_BULK, 1, 1, 10);
        pool.mount(v1t2);
        hsm.putVolume(StorageVolumeConfig.defaultForId(1, "Overflow"));
        assertEquals(1_000, pool.insertThrottled(GOLD, 1_000, false));
        assertTrue(hsm.didLastWriteBypassSaturatedTier0());
        assertEquals(250, t1.getAmount(GOLD));
        assertEquals(500, t2.getAmount(GOLD));
        assertEquals(250, v1t2.getAmount(GOLD));
    }

    @Test
    void crossColumnMigrationRespectsFabricSnapshotWhileIntraColumnStaysUnthrottled() {
        // Cross-column snapshot allowing 200 Mbps = 100 items/tick between column 0 and column 1 on VLAN 1.
        FabricNode col0 = new FabricNode(1, 0, false, 1_000_000L, 0L);
        FabricNode col1 = new FabricNode(2, 1, false, 1_000_000L, 0L);
        List<AggregatedLinkEdge> edges = List.of(AggregatedLinkEdge.ofSingle(1, 2, 200L));
        List<FabricFlowDemand> demands = List.of(new FabricFlowDemand(0, 1, 1, 2, 1, 1, 200L));
        FabricSnapshot snapshot = EcmpFabricSolver.solve(List.of(col0, col1), edges, demands);
        assertEquals(100L, snapshot.getAllowedItemsPerTick(0, 1, 1));

        // Cross-column test
        StoragePool crossPool = new StoragePool();
        StoragePartition c0t0 = makePart(1, 100, 1000, StorageLayerRole.HOT_CACHE, 0, 5, 14);
        StoragePartition c1t1 = makePart(2, 200, 1000, StorageLayerRole.WARM_ACTIVE, 0, 3, 8);
        c0t0.setRackColumnIndex(0);
        c0t0.setVlanId(1);
        c1t1.setRackColumnIndex(1);
        c1t1.setVlanId(1);
        crossPool.mount(c0t0);
        crossPool.mount(c1t1);
        c0t0.insert(IRON, 900, false);

        crossPool.getHsmEngine().setMigrationBudgetPerTick(1000);
        crossPool.getHsmEngine().tick(1L, snapshot);
        assertEquals(100L, c1t1.getAmount(IRON));
        assertEquals(800L, c0t0.getAmount(IRON));

        // Intra-column test (same column 0 -> ToR backplane, unthrottled by inter-column limit)
        StoragePool samePool = new StoragePool();
        StoragePartition s0t0 = makePart(10, 101, 1000, StorageLayerRole.HOT_CACHE, 0, 5, 14);
        StoragePartition s0t1 = makePart(11, 201, 1000, StorageLayerRole.WARM_ACTIVE, 0, 3, 8);
        s0t0.setRackColumnIndex(0);
        s0t0.setVlanId(1);
        s0t1.setRackColumnIndex(0);
        s0t1.setVlanId(1);
        samePool.mount(s0t0);
        samePool.mount(s0t1);
        s0t0.insert(IRON, 900, false);

        samePool.getHsmEngine().setMigrationBudgetPerTick(1000);
        samePool.getHsmEngine().tick(1L, snapshot);
        assertEquals(300L, s0t1.getAmount(IRON));
        assertEquals(600L, s0t0.getAmount(IRON));
    }

    @Test
    void coldTierThermalReliefReducesIdleHddHeat() {
        StoragePartition hdd = makePart(1, 300, 1000, StorageLayerRole.COLD_BULK, 0, 2, 12);
        hdd.insert(COBBLE, 1000, false);
        assertEquals(12, hdd.getCurrentHeatHu());

        // Recently active -> full heat.
        hdd.markIoActivity(50L);
        assertEquals(12, RackThermalCalculator.computeHsmAdjustedPartitionHeatHu(hdd, 100L, 100));

        // Idle past spin-down threshold -> drops to idle heat (2 HU).
        assertEquals(2, RackThermalCalculator.computeHsmAdjustedPartitionHeatHu(hdd, 150L, 100));
        assertEquals(10, RackThermalCalculator.computeHsmRackDriveHeatReliefHu(hdd, 100));

        // NetworkState stores and accepts FabricSnapshot cleanly.
        NetworkState ns = new NetworkState(42L);
        assertEquals(FabricSnapshot.EMPTY, ns.getActiveFabricSnapshot());
    }

    @Test
    void tagGroupPolicyAppliesWithoutKeySpecificOverride() {
        StoragePool pool = new StoragePool();
        StoragePartition t0 = makePart(1, 100, 1000, StorageLayerRole.HOT_CACHE, 0, 5, 14);
        StoragePartition t2 = makePart(2, 300, 1000, StorageLayerRole.COLD_BULK, 0, 1, 10);
        pool.mount(t0);
        pool.mount(t2);

        HsmTieringEngine hsm = pool.getHsmEngine();
        hsm.bindKeyToTagGroup(COBBLE, 3);
        hsm.setTagPolicy(0, 3, TieringPolicy.WRITE_AROUND_COLD);

        assertEquals(TieringPolicy.WRITE_AROUND_COLD, hsm.resolvePolicy(0, COBBLE));
        assertEquals(200, pool.insert(COBBLE, 200, false));
        assertEquals(0, t0.getAmount(COBBLE));
        assertEquals(200, t2.getAmount(COBBLE));
    }
}
