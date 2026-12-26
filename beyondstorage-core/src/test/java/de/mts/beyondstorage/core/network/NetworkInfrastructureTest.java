package de.mts.beyondstorage.core.network;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.rack.CoolingMode;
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

class NetworkInfrastructureTest {
    @Test
    void aggregatesLongBandwidthAndSwitchPortsWithoutOverflow() {
        NetworkState net = new NetworkState(1L);
        long moduleId = 1L;

        // 20x T6 Backbone Switches @ 131_072 BW/t each = 2_621_440 BW/t = 655_360_000L sub-units/t.
        for (int r = 0; r < 2; r++) {
            RackState rack = new RackState(r + 1L);
            for (int i = 0; i < 10; i++) {
                rack.place(i, RackModuleSpec.networkSwitch(moduleId++, 1, 16, 131_072, 10, 20, 50));
            }
            net.addRack(rack);
        }

        // Also test extreme BW/t exceeding Integer.MAX_VALUE sub-units without overflow.
        RackState ultraRack = new RackState(3L);
        ultraRack.place(0, RackModuleSpec.networkSwitch(moduleId++, 1, 8, 10_000_000, 10, 20, 50));
        ultraRack.place(1, RackModuleSpec.server(moduleId++, ServerFrontVariant.STORAGE, 4, 3, 20, 80, 100));
        net.addRack(ultraRack);

        net.setRackLinkPorts(2);
        net.setGateCount(4);
        net.setTerminalCount(5);
        net.setAccessPointCount(6);
        ExtractorNode ext = new ExtractorNode(1L);
        net.addExtractor(ext);

        net.tick(100_000L, 1L);

        long expectedBw = 20L * 131_072L + 10_000_000L;
        assertEquals(expectedBw, net.getTotalBwPerTick());
        assertEquals(expectedBw * CoreConstants.SUB_UNITS_PER_BW, net.getBandwidthPool().getCapacitySubUnits());
        assertTrue(net.getBandwidthPool().getCapacitySubUnits() > Integer.MAX_VALUE);

        int expectedProvided = 20 * 16 + 8;
        int expectedUsed = 3 + 2 + 4 + 5 + 6 + 1;
        assertEquals(expectedProvided, net.getTotalPortsProvided());
        assertEquals(expectedUsed, net.getTotalPortsUsed());
        assertFalse(net.hasPortDeficit());

        net.setAccessPointCount(500);
        assertTrue(net.hasPortDeficit());
    }

    @Test
    void coolingTowerIsBandwidthFreeGracefullyFallsBackAndStopsWhenUnpowered() {
        long coolantKey = ResourceKey.pack(ResourceKind.FLUID, 1L);
        StoragePool pool = new StoragePool();
        StoragePartition fluidDrive = new StoragePartition(1L, ResourceKind.FLUID, 10_000L, 10, 50);
        pool.mount(fluidDrive);
        fluidDrive.insert(coolantKey, 350L, false);

        NetworkState net = new NetworkState(1L, pool);
        net.setDielectricCoolantKey(coolantKey);

        // No switch => BandwidthPool capacity is strictly 0!
        RackState rack = new RackState(1L);
        rack.setHasCoolingTower(true);
        rack.setCoolantModeRequested(true);
        rack.place(0, RackModuleSpec.server(1L, ServerFrontVariant.COMPUTE, 4, 1, 200, 500, 100));
        net.addRack(rack);

        // Tick 0 (batch tick): consumes 200 mB bandwidth-free -> FLUID (1200 HU), 150 mB left.
        net.tick(1_000L, 0L);
        assertEquals(0L, net.getBandwidthPool().getCapacitySubUnits());
        assertEquals(CoolingMode.FLUID, rack.getActiveCoolingMode());
        assertEquals(CoreConstants.COOLING_TOWER_COOLANT_HU, rack.getActiveExternalCoolingHu());
        assertEquals(150L, pool.getAmount(coolantKey));
        assertEquals(1_200, rack.getLastCoolingCapacityHu());

        // Tick 10 (non-batch): keeps FLUID cooling active without extracting more coolant.
        net.tick(1_000L, 10L);
        assertEquals(CoolingMode.FLUID, rack.getActiveCoolingMode());
        assertEquals(150L, pool.getAmount(coolantKey));

        // Tick 20 (batch tick): only 150 mB left (< 200 mB) -> atomic fallback to AIR (600 HU), 150 mB preserved!
        net.tick(1_000L, 20L);
        assertEquals(CoolingMode.AIR, rack.getActiveCoolingMode());
        assertEquals(CoreConstants.COOLING_TOWER_AIR_HU, rack.getActiveExternalCoolingHu());
        assertEquals(150L, pool.getAmount(coolantKey));

        // Tick 21 (power outage): immediate shutoff to OFF (0 HU) even on non-batch tick!
        net.tick(0L, 21L);
        assertFalse(net.getPowerGrid().isPowered());
        assertEquals(CoolingMode.OFF, rack.getActiveCoolingMode());
        assertEquals(0, rack.getActiveExternalCoolingHu());
        assertEquals(0, rack.getLastCoolingCapacityHu());

        // Tick 22 (power restored between batches): fans recover to AIR immediately.
        net.tick(1_000L, 22L);
        assertTrue(net.getPowerGrid().isPowered());
        assertEquals(CoolingMode.AIR, rack.getActiveCoolingMode());
        assertEquals(CoreConstants.COOLING_TOWER_AIR_HU, rack.getActiveExternalCoolingHu());
    }

    @Test
    void activeCoolingTowerProfileConsumes300Mb320FeAndFallsBackTo1000HuAir() {
        long coolantKey = ResourceKey.pack(ResourceKind.FLUID, 1L);
        StoragePool pool = new StoragePool();
        StoragePartition fluidDrive = new StoragePartition(1L, ResourceKind.FLUID, 10_000L, 10, 50);
        pool.mount(fluidDrive);
        fluidDrive.insert(coolantKey, 450L, false);

        NetworkState net = new NetworkState(2L, pool);
        net.setDielectricCoolantKey(coolantKey);

        RackState rack = new RackState(10L);
        rack.setCoolingTowerProfile(true, true, 1_000, 2_000, 300, 320);
        rack.place(0, RackModuleSpec.server(1L, ServerFrontVariant.COMPUTE, 4, 1, 100, 500, 100));
        net.addRack(rack);

        // FE demand = 100 (server) + 320 (active cooling tower) = 420 FE/t
        assertEquals(420L, net.getTotalFeDemand());
        assertEquals(1_000, rack.getExternalAirCoolingHu());
        assertEquals(2_000, rack.getExternalFluidCoolingHu());
        assertEquals(300, rack.getExternalCoolantBatchMb());
        assertEquals(320, rack.getExternalTowerFePerTick());

        // Tick 0 (batch tick): consumes 300 mB bandwidth-free -> FLUID (2000 HU), 150 mB left.
        net.tick(1_000L, 0L);
        assertEquals(CoolingMode.FLUID, rack.getActiveCoolingMode());
        assertEquals(2_000, rack.getActiveExternalCoolingHu());
        assertEquals(150L, pool.getAmount(coolantKey));
        assertEquals(2_000, rack.getLastCoolingCapacityHu());

        // Tick 10 (non-batch): keeps FLUID cooling active without extracting more coolant.
        net.tick(1_000L, 10L);
        assertEquals(CoolingMode.FLUID, rack.getActiveCoolingMode());
        assertEquals(150L, pool.getAmount(coolantKey));

        // Tick 20 (batch tick): only 150 mB left (< 300 mB) -> atomic fallback to AIR (1000 HU), 150 mB preserved!
        net.tick(1_000L, 20L);
        assertEquals(CoolingMode.AIR, rack.getActiveCoolingMode());
        assertEquals(1_000, rack.getActiveExternalCoolingHu());
        assertEquals(150L, pool.getAmount(coolantKey));
        assertEquals(1_000, rack.getLastCoolingCapacityHu());

        // Tick 21 (power outage): immediate shutoff to OFF (0 HU).
        net.tick(0L, 21L);
        assertFalse(net.getPowerGrid().isPowered());
        assertEquals(CoolingMode.OFF, rack.getActiveCoolingMode());
        assertEquals(0, rack.getActiveExternalCoolingHu());
        assertEquals(0, rack.getLastCoolingCapacityHu());
    }

    @Test
    void powerGridHandlesUpsChargingDischargingBrownoutAndAutonomy() {
        PowerGridState grid = new PowerGridState();
        grid.configureUps(1_000L, 100L);

        assertEquals(Long.MAX_VALUE, grid.getAutonomyTicks(0L));

        // Surplus 250 FE, capped by IO = 100 FE/t.
        assertTrue(grid.stepTick(350L, 100L));
        assertEquals(100L, grid.getStoredFe());
        assertEquals(100L, grid.getLastNetDeltaFe());
        assertFalse(grid.isDischargingUps());

        // Charge to 180 FE.
        assertTrue(grid.stepTick(180L, 100L));
        assertEquals(180L, grid.getStoredFe());
        assertEquals(3L, grid.getAutonomyTicks(60L));

        // Deficit 80 FE covered by UPS.
        assertTrue(grid.stepTick(20L, 100L));
        assertEquals(100L, grid.getStoredFe());
        assertEquals(-80L, grid.getLastNetDeltaFe());
        assertTrue(grid.isDischargingUps());

        // Deficit 150 FE exceeds IO = 100 FE/t -> brownout (powered=false), drains 100 FE.
        assertFalse(grid.stepTick(0L, 150L));
        assertEquals(0L, grid.getStoredFe());
        assertEquals(-100L, grid.getLastNetDeltaFe());
        assertFalse(grid.isPowered());
    }

    @Test
    void extractorHandlesFourSlotsCadenceStatusAndProportionalScaling() {
        long mono = ResourceKey.pack(ResourceKind.FLUID, 1L);
        long doped = ResourceKey.pack(ResourceKind.FLUID, 2L);
        long coolant = ResourceKey.pack(ResourceKind.FLUID, 3L);
        long itemIn = ResourceKey.pack(ResourceKind.ITEM, 1L);
        long fullFluid = ResourceKey.pack(ResourceKind.FLUID, 4L);

        StoragePool pool = new StoragePool();
        StoragePartition fluidPart = new StoragePartition(1L, ResourceKind.FLUID, 1_000_000L, 10, 50);
        StoragePartition itemPart = new StoragePartition(2L, ResourceKind.ITEM, 10_000L, 10, 50);
        StoragePartition cappedFullPart = new StoragePartition(3L, ResourceKind.CUSTOM_START, 100L, 0, 10);
        pool.mount(fluidPart);
        pool.mount(itemPart);
        pool.mount(cappedFullPart);
        cappedFullPart.insert(ResourceKey.pack(ResourceKind.CUSTOM_START, 1L), 100L, false);

        ExtractorNode ext = new ExtractorNode(1L);
        // Slot 0: condensate-only (200 mB).
        ext.configureCondensateSlot(0, mono, 200L, 20);
        // Slot 1: requires 2 itemIn (500 BW) to output 200 mB doped (200 BW) => total 700 BW.
        ext.configureSlot(1, doped, 200L, itemIn, 2L, 30);
        // Slot 2: output partition is full.
        ext.configureCondensateSlot(2, ResourceKey.pack(ResourceKind.CUSTOM_START, 1L), 50L, 10);
        // Slot 3: missing input.
        ext.configureSlot(3, coolant, 200L, ResourceKey.pack(ResourceKind.ITEM, 99L), 1L, 15);
        assertEquals(75, ext.getTotalFePerTick());

        // Powered network tick cadence: executes on tick 0, NOT on tick 1..19.
        BandwidthPool bw = new BandwidthPool();
        bw.configureTotalBwPerTick(100L); // 25,000 sub-units.
        bw.resetTick();

        // Missing input on slot 1 initially.
        ext.executeBatch(pool, bw, true);
        assertEquals(ExtractorSlotStatus.OK, ext.getSlotStatus(0));
        assertEquals(200L, pool.getAmount(mono));
        assertEquals(ExtractorSlotStatus.MISSING_INPUT, ext.getSlotStatus(1));
        assertEquals(0L, pool.getAmount(doped));
        assertEquals(ExtractorSlotStatus.STORAGE_FULL, ext.getSlotStatus(2));
        assertEquals(ExtractorSlotStatus.MISSING_INPUT, ext.getSlotStatus(3));

        // Test unpowered status.
        ext.executeBatch(pool, bw, false);
        for (int i = 0; i < ExtractorNode.SLOT_COUNT; i++) {
            assertEquals(ExtractorSlotStatus.UNPOWERED, ext.getSlotStatus(i));
        }

        // Test proportional scaling with zero free output:
        // Slot 1 needs 2 items (500 BW) + 200 mB (200 BW) = 700 BW.
        // Give exactly 400 BW total budget via direct BandwidthPool manipulation (after slot 0 consumes 200 -> wait, use fresh slot 1 only).
        ExtractorNode scaledExt = new ExtractorNode(2L);
        scaledExt.configureSlot(0, doped, 200L, itemIn, 2L, 30);
        pool.insert(itemIn, 10L, false);

        BandwidthPool tightBw = new BandwidthPool();
        tightBw.configureTotalBwPerTick(2L); // 500 sub-units.
        tightBw.resetTick();
        tightBw.consumeUpTo(100L); // 400 sub-units remaining.

        scaledExt.executeBatch(pool, tightBw, true);
        assertEquals(ExtractorSlotStatus.BANDWIDTH_SCALED, scaledExt.getSlotStatus(0));
        // Expected: steps down to 1 itemIn (250 BW) + 100 mB doped (100 BW) = 350 BW, refunding 50 BW.
        assertEquals(100L, pool.getAmount(doped));
        assertEquals(9L, pool.getAmount(itemIn));
        assertEquals(50L, tightBw.getRemainingSubUnits());

        // Give strictly less than 1 input item's BW (< 250 BW): must produce 0 output (no free output!).
        tightBw.resetTick();
        tightBw.consumeUpTo(300L); // 200 sub-units remaining.
        scaledExt.executeBatch(pool, tightBw, true);
        assertEquals(ExtractorSlotStatus.BANDWIDTH_SCALED, scaledExt.getSlotStatus(0));
        assertEquals(100L, pool.getAmount(doped)); // Unchanged!
        assertEquals(9L, pool.getAmount(itemIn));   // Unchanged!
        assertEquals(200L, tightBw.getRemainingSubUnits()); // Refunded cleanly!

        // Verify NetworkState schedules extractors strictly on tick % 20 == 0.
        NetworkState net = new NetworkState(99L, pool);
        RackState r = new RackState(1L);
        r.place(0, RackModuleSpec.networkSwitch(1L, 1, 8, 100, 10, 20, 10));
        net.addRack(r);
        ExtractorNode scheduled = new ExtractorNode(3L);
        scheduled.configureCondensateSlot(0, fullFluid, 200L, 10);
        net.addExtractor(scheduled);

        net.tick(1_000L, 1L);
        assertEquals(0L, pool.getAmount(fullFluid));
        net.tick(1_000L, 19L);
        assertEquals(0L, pool.getAmount(fullFluid));
        net.tick(1_000L, 20L);
        assertEquals(200L, pool.getAmount(fullFluid));
    }

    @Test
    void anchorFailoverPromotesNextRemainingRackAtomically() {
        NetworkState net = new NetworkState(1L);
        assertEquals(0L, net.getAnchorRackId());

        RackState r1 = new RackState(101L);
        RackState r2 = new RackState(202L);
        RackState r3 = new RackState(303L);
        net.addRack(r1);
        net.addRack(r2);
        net.addRack(r3);
        assertEquals(101L, net.getAnchorRackId());

        // Removing non-anchor keeps current anchor.
        assertEquals(101L, net.removeRack(202L));
        // Removing anchor promotes next remaining rack (303).
        assertEquals(303L, net.removeRack(101L));
        // Removing last rack clears anchor to 0L.
        assertEquals(0L, net.removeRack(303L));
    }

    @Test
    void multiInputExtractorHandlesThreeInputsDeduplicationAndBandwidthScaling() {
        long mono = ResourceKey.pack(ResourceKind.FLUID, 10L);
        long doped = ResourceKey.pack(ResourceKind.FLUID, 11L);
        long amethyst = ResourceKey.pack(ResourceKind.ITEM, 10L);
        long redstone = ResourceKey.pack(ResourceKind.ITEM, 11L);

        StoragePool pool = new StoragePool();
        StoragePartition fluidPart = new StoragePartition(1L, ResourceKind.FLUID, 20_000L, 10, 50);
        StoragePartition itemPart = new StoragePartition(2L, ResourceKind.ITEM, 10_000L, 10, 50);
        pool.mount(fluidPart);
        pool.mount(itemPart);

        ExtractorNode ext = new ExtractorNode(42L);
        // Slot 0: doped_photonic_fluid from 3 inputs: 200 mB mono + 2 amethyst + 2 redstone -> 200 mB doped.
        ext.configureSlot(0, doped, 200L, mono, 200L, amethyst, 2L, redstone, 2L, 40);
        assertEquals(mono, ext.getInputResourceKey(0, 0));
        assertEquals(200L, ext.getInputAmountPerBatch(0, 0));
        assertEquals(amethyst, ext.getInputResourceKey(0, 1));
        assertEquals(2L, ext.getInputAmountPerBatch(0, 1));
        assertEquals(redstone, ext.getInputResourceKey(0, 2));
        assertEquals(2L, ext.getInputAmountPerBatch(0, 2));
        assertEquals(mono, ext.getInputResourceKey(0));

        BandwidthPool bw = new BandwidthPool();
        bw.configureTotalBwPerTick(100L);
        bw.resetTick();

        // Missing 3rd input (redstone) -> MISSING_INPUT with zero consumption of other inputs.
        pool.insert(mono, 1_000L, false);
        pool.insert(amethyst, 10L, false);
        ext.executeBatch(pool, bw, true);
        assertEquals(ExtractorSlotStatus.MISSING_INPUT, ext.getSlotStatus(0));
        assertEquals(1_000L, pool.getAmount(mono));
        assertEquals(10L, pool.getAmount(amethyst));
        assertEquals(0L, pool.getAmount(doped));

        // Add redstone and run full batch: consumes 200 mono, 2 amethyst, 2 redstone -> 200 doped.
        pool.insert(redstone, 10L, false);
        bw.resetTick();
        ext.executeBatch(pool, bw, true);
        assertEquals(ExtractorSlotStatus.OK, ext.getSlotStatus(0));
        assertEquals(800L, pool.getAmount(mono));
        assertEquals(8L, pool.getAmount(amethyst));
        assertEquals(8L, pool.getAmount(redstone));
        assertEquals(200L, pool.getAmount(doped));

        // Bandwidth-constrained batch:
        // Full cost = 200 (out) + 200 (mono) + 500 (2 amethyst) + 500 (2 redstone) = 1_400 sub-units.
        // Give exactly 800 sub-units -> scales down to half batch: 100 doped, 100 mono, 1 amethyst, 1 redstone (700 BW).
        BandwidthPool tightBw = new BandwidthPool();
        tightBw.configureTotalBwPerTick(4L); // 1_000 sub-units
        tightBw.resetTick();
        tightBw.consumeUpTo(200L); // 800 sub-units left
        ext.executeBatch(pool, tightBw, true);
        assertEquals(ExtractorSlotStatus.BANDWIDTH_SCALED, ext.getSlotStatus(0));
        assertEquals(300L, pool.getAmount(doped));
        assertEquals(700L, pool.getAmount(mono));
        assertEquals(7L, pool.getAmount(amethyst));
        assertEquals(7L, pool.getAmount(redstone));
        assertEquals(100L, tightBw.getRemainingSubUnits());

        // Insufficient bandwidth for even 1 input item pair + 1 mB mono + 1 mB doped (< 502 BW): 0 output, full refund!
        tightBw.resetTick();
        tightBw.consumeUpTo(501L); // 499 sub-units left
        ext.executeBatch(pool, tightBw, true);
        assertEquals(ExtractorSlotStatus.BANDWIDTH_SCALED, ext.getSlotStatus(0));
        assertEquals(300L, pool.getAmount(doped));
        assertEquals(700L, pool.getAmount(mono));
        assertEquals(7L, pool.getAmount(amethyst));
        assertEquals(7L, pool.getAmount(redstone));
        assertEquals(499L, tightBw.getRemainingSubUnits());
    }

    @Test
    void cadencedExtractorT3AndT4ProduceExactIntegerUnitsAndRespectShortageCap() {
        long mono = ResourceKey.pack(ResourceKind.FLUID, 20L);
        long doped = ResourceKey.pack(ResourceKind.FLUID, 21L);
        long amethyst = ResourceKey.pack(ResourceKind.ITEM, 20L);
        long redstone = ResourceKey.pack(ResourceKind.ITEM, 21L);

        StoragePool pool = new StoragePool();
        StoragePartition fluidPart = new StoragePartition(1L, ResourceKind.FLUID, 50_000L, 10, 50);
        StoragePartition itemPart = new StoragePartition(2L, ResourceKind.ITEM, 10_000L, 10, 50);
        pool.mount(fluidPart);
        pool.mount(itemPart);
        pool.insert(mono, 5_000L, false);
        pool.insert(amethyst, 20L, false);
        pool.insert(redstone, 40L, false);

        BandwidthPool bw = new BandwidthPool();
        bw.configureTotalBwPerTick(100L);

        // Slot 0: T3 (200 mB/s -> exact 1,000 mB doped on batch 5)
        // Slot 1: T4 (800 mB/s -> 0, 1000, 1000, 1000, 1000 = 4,000 mB over 5 batches)
        ExtractorNode ext = new ExtractorNode(77L);
        ext.configureCadencedSlot(0, doped, 200L, 1_000L, amethyst, 1L, redstone, 2L, mono, 500L, 120);

        for (int b = 1; b <= 4; b++) {
            bw.resetTick();
            ext.executeBatch(pool, bw, true);
            assertEquals(ExtractorSlotStatus.OK, ext.getSlotStatus(0));
            assertEquals(0L, pool.getAmount(doped));
            assertEquals(b * 200L, ext.getPendingOutputMb(0));
            assertEquals(20L, pool.getAmount(amethyst));
            assertEquals(40L, pool.getAmount(redstone));
            assertEquals(5_000L, pool.getAmount(mono));
        }

        // Batch 5 hits exact 1,000 mB!
        bw.resetTick();
        ext.executeBatch(pool, bw, true);
        assertEquals(ExtractorSlotStatus.OK, ext.getSlotStatus(0));
        assertEquals(1_000L, pool.getAmount(doped));
        assertEquals(0L, ext.getPendingOutputMb(0));
        assertEquals(19L, pool.getAmount(amethyst));
        assertEquals(38L, pool.getAmount(redstone));
        assertEquals(4_500L, pool.getAmount(mono));

        // T4 (800 mB/s) over 5 batches => exact 4,000 mB and 0 pending!
        long dopedT4 = ResourceKey.pack(ResourceKind.FLUID, 22L);
        ExtractorNode extT4 = new ExtractorNode(78L);
        extT4.configureCadencedSlot(0, dopedT4, 800L, 1_000L, amethyst, 1L, redstone, 2L, mono, 500L, 480);
        long[] expectedTotals = {0L, 1_000L, 2_000L, 3_000L, 4_000L};
        for (int b = 0; b < 5; b++) {
            bw.resetTick();
            extT4.executeBatch(pool, bw, true);
            assertEquals(ExtractorSlotStatus.OK, extT4.getSlotStatus(0));
            assertEquals(expectedTotals[b], pool.getAmount(dopedT4));
        }
        assertEquals(0L, extT4.getPendingOutputMb(0));
        assertEquals(15L, pool.getAmount(amethyst));
        assertEquals(30L, pool.getAmount(redstone));
        assertEquals(2_500L, pool.getAmount(mono));

        // Shortage cap: drain amethyst completely, run 5 batches on T3 -> pending must cap at 1,000 mB.
        pool.extract(amethyst, 15L, false);
        for (int b = 0; b < 6; b++) {
            bw.resetTick();
            ext.executeBatch(pool, bw, true);
            assertEquals(ExtractorSlotStatus.MISSING_INPUT, ext.getSlotStatus(0));
        }
        assertEquals(1_000L, ext.getPendingOutputMb(0));
    }

    @Test
    void externalAccessPointFePerTickContributesToNetworkDemand() {
        NetworkState net = new NetworkState(5L);
        RackState rack = new RackState(1L);
        rack.place(0, RackModuleSpec.networkSwitch(1L, 1, 8, 64, 10, 20, 50));
        net.addRack(rack);
        net.setAccessPointCount(2);
        net.setExternalAccessPointFePerTick(40 + 360);

        assertEquals(450L, net.getTotalFeDemand());
        assertEquals(400, net.getExternalAccessPointFePerTick());
        net.tick(400L, 1L);
        assertFalse(net.getPowerGrid().isPowered());
        net.tick(450L, 2L);
        assertTrue(net.getPowerGrid().isPowered());
    }

    @Test
    void creativePower8uSustainsExtremeLoadCharges16uUpsAndHandsOverSeamlessly() {
        NetworkState net = new NetworkState(42L);

        RackState upsRack = new RackState(1L);
        RackModuleSpec power16u = RackModuleSpec.power(201L, 16, 1_024_000_000L, 2_048_000L, 115, 230);
        assertTrue(upsRack.place(0, power16u));

        RackState creativeRack = new RackState(2L);
        RackModuleSpec creative8u = RackModuleSpec.creativePower(202L, 8);
        assertTrue(creative8u.isCreativePower());
        assertEquals(8, creative8u.getHeightU());
        assertEquals(0, creative8u.getIdleHeatHu());
        assertEquals(0, creative8u.getMaxHeatHu());
        assertEquals(0, creative8u.getFePerTick());
        assertEquals(0L, creative8u.getEnergyCapacityFe());
        assertTrue(creativeRack.place(0, creative8u));

        RackState loadRack = new RackState(3L);
        RackModuleSpec extremeLoad = RackModuleSpec.server(203L, ServerFrontVariant.COMPUTE, 4, 1, 0, 0, 10_000_000);
        assertTrue(loadRack.place(0, extremeLoad));

        net.addRack(upsRack);
        net.addRack(creativeRack);
        net.addRack(loadRack);

        assertEquals(0L, net.getPowerGrid().getStoredFe());
        assertTrue(net.hasCreativePower());
        assertEquals(10_000_000L, net.getTotalFeDemand());

        net.tick(0L, 1L);
        assertTrue(net.getPowerGrid().isCreativePowered());
        assertTrue(net.getPowerGrid().isPowered());
        assertFalse(net.getPowerGrid().isDischargingUps());
        assertEquals(0L, net.getPowerGrid().getLastNetDeltaFe());
        assertEquals(Long.MAX_VALUE, net.getPowerGrid().getAutonomyTicks(net.getTotalFeDemand()));
        assertEquals(1_024_000_000L, net.getPowerGrid().getStoredFe());
        assertEquals(0, creativeRack.getIdleHeatHu(net.getStoragePool()));
        assertEquals(0, creativeRack.getMaxHeatHu(net.getStoragePool()));
        assertEquals(0, creativeRack.getCurrentHeatHu(net.getStoragePool(), 0));

        // Remove creative module and reduce load to 1,000,000 FE/t (<= 2,048,000 FE/t IO of 16U UPS).
        creativeRack.removeAt(3);
        loadRack.removeAt(0);
        RackModuleSpec moderateLoad = RackModuleSpec.server(204L, ServerFrontVariant.COMPUTE, 4, 1, 0, 0, 1_000_000);
        assertTrue(loadRack.place(0, moderateLoad));

        assertFalse(net.hasCreativePower());
        net.tick(0L, 2L);
        assertFalse(net.getPowerGrid().isCreativePowered());
        assertTrue(net.getPowerGrid().isPowered());
        assertTrue(net.getPowerGrid().isDischargingUps());
        assertEquals(-1_000_000L, net.getPowerGrid().getLastNetDeltaFe());
        assertEquals(1_023_000_000L, net.getPowerGrid().getStoredFe());
        assertEquals(1_023L, net.getPowerGrid().getAutonomyTicks(1_000_000L));
    }
}
