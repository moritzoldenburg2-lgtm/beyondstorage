package de.mts.beyondstorage.core.rack.column;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.rack.RackThermalCalculator;
import de.mts.beyondstorage.core.rack.column.RackColumnTopology.SegmentInput;
import de.mts.beyondstorage.core.rack.column.RackColumnTopology.SwitchCandidate;
import de.mts.beyondstorage.core.rack.column.RackColumnTopology.TrafficClass;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.DriveTierSpec;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DriveThermalAndRackColumnTest {

    @Test
    void driveTierSpecCatalogHas30CanonicalEntriesMatchingDatapack() {
        List<DriveTierSpec> catalog = DriveTierSpec.canonicalCatalog();
        assertEquals(30, catalog.size());
        assertEquals(DriveTierSpec.CANONICAL_DRIVE_COUNT, catalog.size());

        // Check global HU envelope across all 30 drives: 1..14 HU.
        int minIdleHu = catalog.stream().mapToInt(DriveTierSpec::idleHeatHu).min().orElseThrow();
        int maxLoadHu = catalog.stream().mapToInt(DriveTierSpec::maxHeatHu).max().orElseThrow();
        assertEquals(1, minIdleHu);
        assertEquals(14, maxLoadHu);

        // Spot-check every media family (item & fluid endpoints + mid tiers).
        DriveTierSpec hddItemT1 = DriveTierSpec.requireById("hdd_item_t1");
        assertEquals("hdd", hddItemT1.mediaType());
        assertEquals(ResourceKind.ITEM, hddItemT1.resourceKind());
        assertEquals(1, hddItemT1.tier());
        assertEquals(65_536L, hddItemT1.capacity());
        assertEquals(8L, hddItemT1.bandwidthPerTick());
        assertEquals(1, hddItemT1.idleHeatHu());
        assertEquals(2, hddItemT1.maxHeatHu());
        assertEquals(5, hddItemT1.fePerTick());

        DriveTierSpec hddFluidT6 = DriveTierSpec.requireById("hdd_fluid_t6");
        assertEquals(ResourceKind.FLUID, hddFluidT6.resourceKind());
        assertEquals(6, hddFluidT6.tier());
        assertEquals(16_384_000L, hddFluidT6.capacity());
        assertEquals(48L, hddFluidT6.bandwidthPerTick());
        assertEquals(3, hddFluidT6.idleHeatHu());
        assertEquals(6, hddFluidT6.maxHeatHu());
        assertEquals(36, hddFluidT6.fePerTick());

        DriveTierSpec sataItemT2 = DriveTierSpec.requireById("sata_ssd_item_t2");
        assertEquals("sata_ssd", sataItemT2.mediaType());
        assertEquals(131_072L, sataItemT2.capacity());
        assertEquals(128L, sataItemT2.bandwidthPerTick());
        assertEquals(2, sataItemT2.idleHeatHu());
        assertEquals(4, sataItemT2.maxHeatHu());
        assertEquals(16, sataItemT2.fePerTick());

        DriveTierSpec sataFluidT3 = DriveTierSpec.requireById("sata_ssd_fluid_t3");
        assertEquals(1_024_000L, sataFluidT3.capacity());
        assertEquals(256L, sataFluidT3.bandwidthPerTick());
        assertEquals(2, sataFluidT3.idleHeatHu());
        assertEquals(5, sataFluidT3.maxHeatHu());
        assertEquals(30, sataFluidT3.fePerTick());

        DriveTierSpec sasItemT3 = DriveTierSpec.requireById("sas_ssd_item_t3");
        assertEquals("sas_ssd", sasItemT3.mediaType());
        assertEquals(2_097_152L, sasItemT3.capacity());
        assertEquals(2_048L, sasItemT3.bandwidthPerTick());
        assertEquals(4, sasItemT3.idleHeatHu());
        assertEquals(8, sasItemT3.maxHeatHu());
        assertEquals(70, sasItemT3.fePerTick());

        DriveTierSpec sasFluidT1 = DriveTierSpec.requireById("sas_ssd_fluid_t1");
        assertEquals(64_000L, sasFluidT1.capacity());
        assertEquals(512L, sasFluidT1.bandwidthPerTick());
        assertEquals(2, sasFluidT1.idleHeatHu());
        assertEquals(4, sasFluidT1.maxHeatHu());
        assertEquals(18, sasFluidT1.fePerTick());

        DriveTierSpec nvmeItemT1 = DriveTierSpec.requireById("nvme_item_t1");
        assertEquals("nvme", nvmeItemT1.mediaType());
        assertEquals(32_768L, nvmeItemT1.capacity());
        assertEquals(4_096L, nvmeItemT1.bandwidthPerTick());
        assertEquals(4, nvmeItemT1.idleHeatHu());
        assertEquals(8, nvmeItemT1.maxHeatHu());
        assertEquals(32, nvmeItemT1.fePerTick());

        DriveTierSpec nvmeFluidT2 = DriveTierSpec.requireById("nvme_fluid_t2");
        assertEquals(256_000L, nvmeFluidT2.capacity());
        assertEquals(8_192L, nvmeFluidT2.bandwidthPerTick());
        assertEquals(5, nvmeFluidT2.idleHeatHu());
        assertEquals(11, nvmeFluidT2.maxHeatHu());
        assertEquals(64, nvmeFluidT2.fePerTick());

        DriveTierSpec nvmeItemT3 = DriveTierSpec.requireById("nvme_item_t3");
        assertEquals(1_048_576L, nvmeItemT3.capacity());
        assertEquals(16_384L, nvmeItemT3.bandwidthPerTick());
        assertEquals(6, nvmeItemT3.idleHeatHu());
        assertEquals(14, nvmeItemT3.maxHeatHu());
        assertEquals(128, nvmeItemT3.fePerTick());

        assertTrue(DriveTierSpec.findById("nonexistent_drive").isEmpty());
        assertTrue(DriveTierSpec.findById(null).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> DriveTierSpec.requireById("missing"));

        // Dynamic heat linear interpolation and clamping.
        assertEquals(6, nvmeItemT3.computeDynamicHeatHu(-0.5));
        assertEquals(6, nvmeItemT3.computeDynamicHeatHu(Double.NaN));
        assertEquals(6, nvmeItemT3.computeDynamicHeatHu(Double.NEGATIVE_INFINITY));
        assertEquals(6, nvmeItemT3.computeDynamicHeatHu(0.0));
        assertEquals(8, nvmeItemT3.computeDynamicHeatHu(0.25));
        assertEquals(10, nvmeItemT3.computeDynamicHeatHu(0.5));
        assertEquals(12, nvmeItemT3.computeDynamicHeatHu(0.75));
        assertEquals(14, nvmeItemT3.computeDynamicHeatHu(1.0));
        assertEquals(14, nvmeItemT3.computeDynamicHeatHu(1.75));
        assertEquals(14, nvmeItemT3.computeDynamicHeatHu(Double.POSITIVE_INFINITY));
    }

    @Test
    void rackThermalCalculatorMatchesMasterSpecSoftThrottling() {
        assertEquals(600, RackThermalCalculator.DEFAULT_TOWER_AIR_COOLING_HU);
        assertEquals(1200, RackThermalCalculator.DEFAULT_TOWER_FLUID_COOLING_HU);
        assertEquals(CoreConstants.MIN_THERMAL_EFFICIENCY, RackThermalCalculator.DEFAULT_MIN_EFFICIENCY, 1e-9);

        assertEquals(600, RackThermalCalculator.computeTowerCoolingHu(false));
        assertEquals(1200, RackThermalCalculator.computeTowerCoolingHu(true));
        assertEquals(800, RackThermalCalculator.computeTowerCoolingHu(false, 800, 1500));
        assertEquals(1500, RackThermalCalculator.computeTowerCoolingHu(true, 800, 1500));

        assertEquals(1.0, RackThermalCalculator.computeEfficiency(0, 0, 0.10), 1e-9);
        assertEquals(1.0, RackThermalCalculator.computeEfficiency(450, 600, 0.10), 1e-9);
        assertEquals(1.0, RackThermalCalculator.computeEfficiency(600, 600, 0.10), 1e-9);
        assertEquals(0.5, RackThermalCalculator.computeEfficiency(1200, 600, 0.10), 1e-9);
        assertEquals(1.0, RackThermalCalculator.computeEfficiency(1200, 1200, 0.10), 1e-9);
        assertEquals(0.10, RackThermalCalculator.computeEfficiency(12000, 600, 0.10), 1e-9);
        assertEquals(0.10, RackThermalCalculator.computeEfficiency(500, 0, 0.10), 1e-9);

        assertThrows(IllegalArgumentException.class, () -> RackThermalCalculator.computeEfficiency(500, 500, -0.01));
        assertThrows(IllegalArgumentException.class, () -> RackThermalCalculator.computeEfficiency(500, 500, 1.01));
        assertThrows(IllegalArgumentException.class, () -> RackThermalCalculator.computeEfficiency(500, 500, Double.NaN));
    }

    @Test
    void rackColumnIdAndSlotAddressAndVirtualPatchValidation() {
        long packed = RackColumnId.packBlockPos(-12345, 72, 98765);
        assertEquals(-12345, RackColumnId.unpackX(packed));
        assertEquals(72, RackColumnId.unpackY(packed));
        assertEquals(98765, RackColumnId.unpackZ(packed));

        RackColumnId minId = RackColumnId.of(RackColumnId.MIN_XZ, RackColumnId.MIN_Y, RackColumnId.MIN_XZ);
        assertEquals(RackColumnId.MIN_XZ, minId.x());
        assertEquals(RackColumnId.MIN_Y, minId.y());
        assertEquals(RackColumnId.MIN_XZ, minId.z());

        RackColumnId maxId = RackColumnId.of(RackColumnId.MAX_XZ, RackColumnId.MAX_Y, RackColumnId.MAX_XZ);
        assertEquals(RackColumnId.MAX_XZ, maxId.x());
        assertEquals(RackColumnId.MAX_Y, maxId.y());
        assertEquals(RackColumnId.MAX_XZ, maxId.z());

        assertThrows(IllegalArgumentException.class, () -> RackColumnId.packBlockPos(RackColumnId.MAX_XZ + 1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> RackColumnId.packBlockPos(0, RackColumnId.MIN_Y - 1, 0));

        RackSlotAddress addr = new RackSlotAddress(3, 15);
        assertEquals(63, addr.globalUnit());
        assertEquals(addr, RackSlotAddress.fromGlobalUnit(63));
        assertThrows(IllegalArgumentException.class, () -> new RackSlotAddress(4, 0));
        assertThrows(IllegalArgumentException.class, () -> new RackSlotAddress(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> new RackSlotAddress(0, 16));
        assertThrows(IllegalArgumentException.class, () -> RackSlotAddress.fromGlobalUnit(64));

        VirtualPatchEntry defaultPatch = new VirtualPatchEntry(addr, 0, 2, 10_000L);
        assertEquals(1, defaultPatch.vlanId());
        assertThrows(IllegalArgumentException.class, () -> new VirtualPatchEntry(addr, 0, 0, 1000L, 0));
        assertThrows(IllegalArgumentException.class, () -> new VirtualPatchEntry(addr, 0, 0, 1000L, 4095));
    }

    @Test
    void buildsThreeAndFourBlockColumnsAndSplitsFifthBlockDeterministically() {
        long p0 = RackColumnId.packBlockPos(10, 64, -5);
        long p1 = RackColumnId.packBlockPos(10, 65, -5);
        long p2 = RackColumnId.packBlockPos(10, 66, -5);
        long p3 = RackColumnId.packBlockPos(10, 67, -5);
        long p4 = RackColumnId.packBlockPos(10, 68, -5);

        SwitchCandidate sw = new SwitchCandidate(15, 10_000, 12, 2, true);

        RackColumnTopology col3 = RackColumnTopology.build(List.of(
                new SegmentInput(p0, 2, List.of(), List.of(0, 4)),
                new SegmentInput(p1, 2, List.of(), List.of(0, 4)),
                new SegmentInput(p2, 2, List.of(sw), List.of(0))
        ));
        assertEquals(3, col3.segmentCount());
        assertEquals(48, col3.totalUnits());
        assertEquals(RackColumnId.of(10, 64, -5), col3.columnId());
        assertEquals(5, col3.serverSlots().size());
        assertEquals(5, col3.patches().size());
        assertTrue(col3.hasL3Router());

        List<SegmentInput> fiveBlocks = List.of(
                new SegmentInput(p0, 2, List.of(), List.of(0, 4)),
                new SegmentInput(p1, 2, List.of(), List.of(0, 4)),
                new SegmentInput(p2, 2, List.of(), List.of(0)),
                new SegmentInput(p3, 2, List.of(sw), List.of(0)),
                new SegmentInput(p4, 2, List.of(), List.of(0, 8))
        );

        assertThrows(IllegalArgumentException.class, () -> RackColumnTopology.build(fiveBlocks));

        List<RackColumnTopology> split = RackColumnTopology.partitionStack(fiveBlocks);
        assertEquals(2, split.size());

        RackColumnTopology lower = split.get(0);
        RackColumnTopology upper = split.get(1);
        assertEquals(4, lower.segmentCount());
        assertEquals(64, lower.totalUnits());
        assertEquals(RackColumnId.of(10, 64, -5), lower.columnId());
        assertEquals(6, lower.patches().size());
        assertFalse(lower.isIsolated());

        assertEquals(1, upper.segmentCount());
        assertEquals(16, upper.totalUnits());
        assertEquals(RackColumnId.of(10, 68, -5), upper.columnId());
        assertTrue(upper.isIsolated());
        assertEquals(0, upper.patches().size());
    }

    @Test
    void middleBlockRemovalSplitsColumnAndPreservesRelativeUnitBindings() {
        long p0 = RackColumnId.packBlockPos(0, 10, 0);
        // p1 at y=11 removed!
        long p2 = RackColumnId.packBlockPos(0, 12, 0);
        long p3 = RackColumnId.packBlockPos(0, 13, 0);

        SwitchCandidate swBottom = new SwitchCandidate(15, 1_000, 8, 1, false);
        SwitchCandidate swTop = new SwitchCandidate(15, 10_000, 8, 2, true);

        List<RackColumnTopology> columns = RackColumnTopology.partitionStack(List.of(
                new SegmentInput(p0, 3, List.of(swBottom), List.of(0, 4), Map.of(4, 10)),
                new SegmentInput(p2, 3, List.of(), List.of(2, 6), Map.of(2, 42, 6, 99)),
                new SegmentInput(p3, 3, List.of(swTop), List.of(0), Map.of(0, 7))
        ));

        assertEquals(2, columns.size());

        RackColumnTopology bottom = columns.get(0);
        assertEquals(1, bottom.segmentCount());
        assertEquals(RackColumnId.of(0, 10, 0), bottom.columnId());
        assertEquals(2, bottom.patches().size());
        assertEquals(1, bottom.patches().get(0).vlanId());
        assertEquals(10, bottom.patches().get(1).vlanId());
        assertEquals(new RackSlotAddress(0, 4), bottom.patches().get(1).sourceSlot());

        RackColumnTopology top = columns.get(1);
        assertEquals(2, top.segmentCount());
        assertEquals(RackColumnId.of(0, 12, 0), top.columnId());
        assertEquals(0, top.segmentIndexForPos(p2));
        assertEquals(1, top.segmentIndexForPos(p3));
        assertEquals(3, top.patches().size());

        // Relative unitIndex 2 and 6 from block p2 remain on unitIndex 2 and 6 with VLAN 42 and 99.
        assertEquals(new RackSlotAddress(0, 2), top.patches().get(0).sourceSlot());
        assertEquals(42, top.patches().get(0).vlanId());
        assertEquals(new RackSlotAddress(0, 6), top.patches().get(1).sourceSlot());
        assertEquals(99, top.patches().get(1).vlanId());
        assertEquals(new RackSlotAddress(1, 0), top.patches().get(2).sourceSlot());
        assertEquals(7, top.patches().get(2).vlanId());
    }

    @Test
    void facingChangeStartsSeparateColumn() {
        long p0 = RackColumnId.packBlockPos(5, 20, 5);
        long p1 = RackColumnId.packBlockPos(5, 21, 5);
        List<RackColumnTopology> columns = RackColumnTopology.partitionStack(List.of(
                new SegmentInput(p0, 2, List.of(), List.of(0)),
                new SegmentInput(p1, 3, List.of(), List.of(0))
        ));
        assertEquals(2, columns.size());
        assertEquals(2, columns.get(0).facingId());
        assertEquals(3, columns.get(1).facingId());
    }

    @Test
    void switchDiscoveryHandlesZeroOneTwoMlagThreeAndMismatchedSwitches() {
        long p0 = RackColumnId.packBlockPos(2, 64, 2);
        long p1 = RackColumnId.packBlockPos(2, 65, 2);

        // 0 switches: isolated, 0 capacity, 0 patches.
        RackColumnTopology zero = RackColumnTopology.build(List.of(
                new SegmentInput(p0, 2, List.of(), List.of(0, 4))
        ));
        assertTrue(zero.isIsolated());
        assertFalse(zero.hasMlagPair());
        assertFalse(zero.hasConflictStandby());
        assertEquals(0, zero.totalActiveDownlinkPorts());
        assertEquals(0L, zero.totalActiveBackplaneMbps());
        assertTrue(zero.patches().isEmpty());

        // 1 switch: TOR_PRIMARY.
        SwitchCandidate sw10gA = new SwitchCandidate(14, 10_000, 8, 2, false);
        RackColumnTopology one = RackColumnTopology.build(List.of(
                new SegmentInput(p0, 2, List.of(sw10gA), List.of(0, 4, 8))
        ));
        assertFalse(one.isIsolated());
        assertFalse(one.hasMlagPair());
        assertFalse(one.hasConflictStandby());
        assertEquals(SwitchMountRole.TOR_PRIMARY, one.switches().get(0).role());
        assertEquals(8, one.totalActiveDownlinkPorts());
        assertEquals(80_000L, one.totalActiveBackplaneMbps());
        assertEquals(20_000L, one.totalActiveUplinkMbps());
        assertEquals(3, one.patches().size());
        for (VirtualPatchEntry patch : one.patches()) {
            assertEquals(1, patch.vlanId());
            assertEquals(0, patch.switchInstanceIndex());
        }

        // 2 compatible switches: active-active TOR_PRIMARY + TOR_MLAG_PEER doubling capacity.
        SwitchCandidate sw10gB = new SwitchCandidate(15, 10_000, 8, 2, true);
        RackColumnTopology mlag = RackColumnTopology.build(List.of(
                new SegmentInput(p0, 2, List.of(sw10gA, sw10gB), List.of(0, 2, 4, 6))
        ));
        assertTrue(mlag.hasMlagPair());
        assertFalse(mlag.hasConflictStandby());
        assertEquals(SwitchMountRole.TOR_PRIMARY, mlag.switches().get(0).role());
        assertEquals(SwitchMountRole.TOR_MLAG_PEER, mlag.switches().get(1).role());
        assertEquals(16, mlag.totalActiveDownlinkPorts());
        assertEquals(160_000L, mlag.totalActiveBackplaneMbps());
        assertEquals(40_000L, mlag.totalActiveUplinkMbps());
        // Balanced round-robin across sw0 and sw1.
        assertEquals(0, mlag.patches().get(0).switchInstanceIndex());
        assertEquals(1, mlag.patches().get(1).switchInstanceIndex());
        assertEquals(0, mlag.patches().get(2).switchInstanceIndex());
        assertEquals(1, mlag.patches().get(3).switchInstanceIndex());

        // Preserving preferred patch bindings when rebuilding.
        VirtualPatchEntry customBinding = new VirtualPatchEntry(new RackSlotAddress(0, 0), 1, 5, 10_000L, 100);
        List<VirtualPatchEntry> rebuilt = mlag.buildDefaultVirtualPatches(List.of(customBinding));
        assertEquals(1, rebuilt.get(0).switchInstanceIndex());
        assertEquals(5, rebuilt.get(0).downlinkPortIndex());
        assertEquals(100, rebuilt.get(0).vlanId());

        // 3 switches: 3rd is CONFLICT_STANDBY and excluded from capacity & routing.
        SwitchCandidate sw10gC = new SwitchCandidate(15, 10_000, 8, 2, false);
        RackColumnTopology three = RackColumnTopology.build(List.of(
                new SegmentInput(p0, 2, List.of(sw10gA, sw10gB), List.of(0, 4)),
                new SegmentInput(p1, 2, List.of(sw10gC), List.of(0))
        ));
        assertTrue(three.hasMlagPair());
        assertTrue(three.hasConflictStandby());
        assertEquals(SwitchMountRole.TOR_PRIMARY, three.switches().get(0).role());
        assertEquals(SwitchMountRole.TOR_MLAG_PEER, three.switches().get(1).role());
        assertEquals(SwitchMountRole.CONFLICT_STANDBY, three.switches().get(2).role());
        assertEquals(2, three.activeTorSwitches().size());
        assertEquals(16, three.totalActiveDownlinkPorts());
        assertEquals(160_000L, three.totalActiveBackplaneMbps());
        assertTrue(three.patches().stream().noneMatch(p -> p.switchInstanceIndex() == 2));

        // Mismatched link-class 2nd switch: CONFLICT_STANDBY.
        SwitchCandidate sw1g = new SwitchCandidate(15, 1_000, 12, 1, false);
        RackColumnTopology mismatched = RackColumnTopology.build(List.of(
                new SegmentInput(p0, 2, List.of(sw10gA, sw1g), List.of(0, 4))
        ));
        assertFalse(mismatched.hasMlagPair());
        assertTrue(mismatched.hasConflictStandby());
        assertEquals(SwitchMountRole.TOR_PRIMARY, mismatched.switches().get(0).role());
        assertEquals(SwitchMountRole.CONFLICT_STANDBY, mismatched.switches().get(1).role());
        assertEquals(1, mismatched.activeTorSwitches().size());
        assertEquals(8, mismatched.totalActiveDownlinkPorts());
        assertEquals(80_000L, mismatched.totalActiveBackplaneMbps());
        assertTrue(mismatched.patches().stream().allMatch(p -> p.switchInstanceIndex() == 0));
    }

    @Test
    void classifiesEastWestBackplaneVsNorthSouthUplinkTraffic() {
        long p0 = RackColumnId.packBlockPos(1, 64, 1);
        RackColumnTopology colA = RackColumnTopology.build(List.of(
                new SegmentInput(p0, 2, List.of(new SwitchCandidate(15, 10_000, 8, 2, true)), List.of(0, 4))
        ));
        RackColumnId colAId = colA.columnId();
        RackColumnId colBId = RackColumnId.of(2, 64, 1);
        RackSlotAddress src = new RackSlotAddress(0, 0);
        RackSlotAddress dst = new RackSlotAddress(0, 4);

        // Same column AND same VLAN -> East-West backplane (0 uplink load).
        assertEquals(TrafficClass.EAST_WEST_BACKPLANE, colA.classifyTraffic(src, 1, dst, 1, colAId));
        assertEquals(TrafficClass.EAST_WEST_BACKPLANE, colA.classifyTraffic(src, 100, dst, 100, colAId));

        // Same column, different VLAN -> North-South uplink (L3 routing).
        assertEquals(TrafficClass.NORTH_SOUTH_UPLINK, colA.classifyTraffic(src, 10, dst, 20, colAId));

        // Different column, same VLAN -> North-South uplink.
        assertEquals(TrafficClass.NORTH_SOUTH_UPLINK, colA.classifyTraffic(src, 10, dst, 10, colBId));

        // Different column AND different VLAN -> North-South uplink.
        assertEquals(TrafficClass.NORTH_SOUTH_UPLINK, colA.classifyTraffic(src, 10, dst, 20, colBId));

        assertThrows(IllegalArgumentException.class, () -> colA.classifyTraffic(src, 0, dst, 1, colAId));
        assertThrows(IllegalArgumentException.class, () -> colA.classifyTraffic(src, 1, dst, 4095, colAId));
    }
}
