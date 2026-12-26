package de.mts.beyondstorage.core.rack;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RackStateTest {
    @Test
    void spanMaskAndBoundaryValidation() {
        assertEquals(0x1, RackState.spanMask(0, 1));
        assertEquals(0xF, RackState.spanMask(0, 4));
        assertEquals(0xFF00, RackState.spanMask(8, 8));
        assertEquals(RackState.FULL_MASK, RackState.spanMask(0, 16));
        assertEquals(0xFFFF, RackState.FULL_MASK);

        assertThrows(IllegalArgumentException.class, () -> RackState.spanMask(-1, 1));
        assertThrows(IllegalArgumentException.class, () -> RackState.spanMask(0, 0));
        assertThrows(IllegalArgumentException.class, () -> RackState.spanMask(15, 2));
        assertThrows(IllegalArgumentException.class, () -> RackState.spanMask(0, 17));
    }

    @Test
    void fullOccupancyTwoByEightUAndMixedHeights() {
        RackState rackA = new RackState(1L);
        RackModuleSpec m1 = RackModuleSpec.server(1L, ServerFrontVariant.SXM, 8, 2, 100, 300, 400);
        RackModuleSpec m2 = RackModuleSpec.server(2L, ServerFrontVariant.GPU, 8, 2, 100, 300, 400);

        assertEquals(0, rackA.findFirstFit(8));
        assertTrue(rackA.place(0, m1));
        assertFalse(rackA.canPlace(7, 2));
        assertFalse(rackA.place(4, m2));
        assertFalse(rackA.place(8, m1)); // Duplicate moduleId rejected.
        assertEquals(8, rackA.findFirstFit(8));
        assertTrue(rackA.place(8, m2));
        assertTrue(rackA.isFull());
        assertEquals(0xFFFF, rackA.getOccupiedMask());
        assertEquals(-1, rackA.findFirstFit(1));

        // Remove by touching the top slot of the lower 8U module.
        assertSame(m1, rackA.getModuleAt(7));
        assertEquals(0, rackA.getBaseUAt(7));
        assertSame(m1, rackA.removeAt(5));
        assertNull(rackA.getModuleAt(0));
        assertNull(rackA.getModuleAt(7));
        assertEquals(-1, rackA.getBaseUAt(5));
        assertEquals(0xFF00, rackA.getOccupiedMask());
        assertFalse(rackA.isFull());
        assertSame(m2, rackA.getModuleAt(15));
        assertEquals(8, rackA.getBaseUAt(15));

        // Mixed full occupancy: 1U + 1U + 2U + 3x4U = 16U.
        RackState rackB = new RackState(2L);
        RackModuleSpec sw1 = RackModuleSpec.networkSwitch(10L, 1, 8, 1_024, 20, 40, 60);
        RackModuleSpec rt1 = RackModuleSpec.router(11L, 1, 1, 15, 30, 40);
        RackModuleSpec cool = RackModuleSpec.cooling(12L, 2, 250, 80);
        RackModuleSpec srv1 = RackModuleSpec.server(13L, ServerFrontVariant.STORAGE, 4, 1, 40, 120, 100);
        RackModuleSpec srv2 = RackModuleSpec.server(14L, ServerFrontVariant.COMPUTE, 4, 1, 60, 180, 150);
        RackModuleSpec srv3 = RackModuleSpec.server(15L, ServerFrontVariant.BLADE, 4, 1, 50, 150, 120);

        assertTrue(rackB.place(rackB.findFirstFit(1), sw1));
        assertTrue(rackB.place(rackB.findFirstFit(1), rt1));
        assertTrue(rackB.place(rackB.findFirstFit(2), cool));
        assertTrue(rackB.place(rackB.findFirstFit(4), srv1));
        assertTrue(rackB.place(rackB.findFirstFit(4), srv2));
        assertTrue(rackB.place(rackB.findFirstFit(4), srv3));

        assertTrue(rackB.isFull());
        assertEquals(0xFFFF, rackB.getOccupiedMask());
        assertEquals(6, rackB.getModuleCount());

        // Remove middle 4U module via its upper slot.
        assertSame(srv2, rackB.removeAt(11));
        assertEquals(8, rackB.findFirstFit(4));
        assertEquals(8, rackB.findFirstFit(2));
        assertEquals(-1, rackB.findFirstFit(5));
        assertNull(rackB.removeAt(10));
        assertNull(rackB.removeAt(-1));
        assertNull(rackB.removeAt(16));
    }

    @Test
    void computesIdleMaxDynamicHeatAndThermalEfficiency() {
        StoragePool pool = new StoragePool();
        StoragePartition drive = new StoragePartition(10L, ResourceKind.ITEM, 1_000L, 40, 240);
        pool.mount(drive);

        RackState rack = new RackState(1L);
        RackModuleSpec storageServer = RackModuleSpec.server(1L, ServerFrontVariant.STORAGE, 4, 1, 60, 160, 120, 10L);
        RackModuleSpec coolingMod = RackModuleSpec.cooling(2L, 2, 250, 80);
        rack.place(0, storageServer);
        rack.place(4, coolingMod);

        assertEquals(100, rack.getIdleHeatHu(pool));
        assertEquals(400, rack.getMaxHeatHu(pool));
        assertEquals(100, rack.getCurrentHeatHu(pool, 0));
        assertEquals(250, rack.getTotalCoolingCapacityHu(true));
        assertEquals(0, rack.getTotalCoolingCapacityHu(false));
        assertEquals(1.0, rack.getThermalEfficiency(true, 100), 1e-9);
        assertEquals(1.0, rack.getThermalEfficiency(true, 0), 1e-9);
        assertEquals(CoreConstants.MIN_THERMAL_EFFICIENCY, rack.getThermalEfficiency(false, 100), 1e-9);

        // Fill drive to 100%: dynamic heat becomes 60 + 240 = 300 HU. Cooling = 250 HU -> efficiency = 250/300.
        long iron = ResourceKey.pack(ResourceKind.ITEM, 1L);
        drive.insert(iron, 1_000L, false);
        assertEquals(300, rack.getCurrentHeatHu(pool, 0));
        assertEquals(250.0 / 300.0, rack.getThermalEfficiency(true, 300), 1e-9);

        // Extra compute heat pushes heat to 5000 HU -> clamped at MIN_THERMAL_EFFICIENCY (0.10).
        assertEquals(5_000, rack.getCurrentHeatHu(pool, 4_700));
        assertEquals(CoreConstants.MIN_THERMAL_EFFICIENCY, rack.getThermalEfficiency(true, 5_000), 1e-9);

        // Power off clamps cooling strictly to 0 HU and efficiency to 0.10.
        rack.setHasCoolingTower(true);
        rack.updateExternalCoolingState(CoolingMode.FLUID, CoreConstants.COOLING_TOWER_COOLANT_HU);
        assertEquals(1_450, rack.getTotalCoolingCapacityHu(true));
        assertEquals(0, rack.getTotalCoolingCapacityHu(false));
        assertEquals(1.0, rack.getThermalEfficiency(true, 300), 1e-9);
        assertEquals(CoreConstants.MIN_THERMAL_EFFICIENCY, rack.getThermalEfficiency(false, 300), 1e-9);

        // Thermal snapshot records computed state and bumps revision on change only.
        long revBefore = rack.getRevision();
        assertTrue(rack.updateThermalSnapshot(pool, true, 0));
        assertEquals(300, rack.getLastCurrentHeatHu());
        assertEquals(1_450, rack.getLastCoolingCapacityHu());
        assertEquals(1.0, rack.getLastEfficiency(), 1e-9);
        long revAfter = rack.getRevision();
        assertTrue(revAfter > revBefore);
        assertFalse(rack.updateThermalSnapshot(pool, true, 0));
        assertEquals(revAfter, rack.getRevision());
    }

    @Test
    void terminalModuleSpecAndPlacement() {
        assertTrue(RackModuleKind.isValid(RackModuleKind.TERMINAL));
        assertEquals((byte) 6, RackModuleKind.TERMINAL);

        RackModuleSpec kvm = RackModuleSpec.terminal(77L, 1, 15, 5, 5);
        assertEquals(77L, kvm.getModuleId());
        assertEquals(RackModuleKind.TERMINAL, kvm.getKind());
        assertEquals(ServerFrontVariant.NONE, kvm.getFrontVariant());
        assertEquals(1, kvm.getHeightU());
        assertEquals(0, kvm.getPortsProvided());
        assertEquals(1, kvm.getPortsConsumed());
        assertEquals(0, kvm.getBandwidthPerTick());
        assertEquals(15, kvm.getFePerTick());
        assertEquals(5, kvm.getIdleHeatHu());
        assertEquals(5, kvm.getMaxHeatHu());

        RackState rack = new RackState(1L);
        assertTrue(rack.place(3, kvm));
        assertSame(kvm, rack.getModuleAt(3));
        assertEquals(3, rack.getBaseUAt(3));
        assertSame(kvm, rack.removeAt(3));
        assertNull(rack.getModuleAt(3));
    }

    @Test
    void fullHeight16uPowerModulePlacementAndRemoval() {
        assertEquals(CoreConstants.RACK_FULL_MASK, RackState.spanMask(0, 16));
        assertEquals(0xFFFF, RackState.spanMask(0, 16));

        RackState rack = new RackState(10L);
        assertEquals(0, rack.findFirstFit(16));
        assertTrue(rack.canPlace(0, 16));

        RackModuleSpec blocker = RackModuleSpec.router(99L, 1, 1, 5, 5, 10);
        assertTrue(rack.place(5, blocker));
        assertEquals(-1, rack.findFirstFit(16));
        assertFalse(rack.canPlace(0, 16));
        assertSame(blocker, rack.removeAt(5));

        RackModuleSpec power16u = RackModuleSpec.power(100L, 16, 1_024_000_000L, 2_048_000L, 115, 230);
        assertFalse(power16u.isCreativePower());
        assertTrue(rack.place(0, power16u));
        assertEquals(0xFFFF, rack.getOccupiedMask());
        assertTrue(rack.isFull());
        assertEquals(-1, rack.findFirstFit(1));
        assertEquals(-1, rack.findFirstFit(16));
        for (int u = 0; u < 16; u++) {
            assertSame(power16u, rack.getModuleAt(u));
            assertEquals(0, rack.getBaseUAt(u));
        }

        assertSame(power16u, rack.removeAt(7));
        assertEquals(0, rack.getOccupiedMask());
        assertEquals(0, rack.getModuleCount());
        assertFalse(rack.isFull());
        for (int u = 0; u < 16; u++) {
            assertNull(rack.getModuleAt(u));
            assertEquals(-1, rack.getBaseUAt(u));
        }
    }
}
