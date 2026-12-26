package de.mts.beyondstorage.core.cabling;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CableTrayCoreTest {

    @Test
    void cablePaletteRegistersAllNineCanonicalSpecs() {
        List<CableSpec> specs = CablePalette.allSpecs();
        assertEquals(9, specs.size());
        assertNull(CablePalette.byPaletteId(CablePalette.EMPTY_PALETTE_ID));
        assertNull(CablePalette.byPaletteId((short) -1));
        assertNull(CablePalette.byPaletteId((short) 10));
        assertNull(CablePalette.byId(null));
        assertNull(CablePalette.byId("nonexistent"));

        assertSpec(1, "cat_6a_10g", StrandDomain.DATA_COPPER, 10_000L, 0x2563EB, 0.625f, false);
        assertSpec(2, "cat_7_25g", StrandDomain.DATA_COPPER, 25_000L, 0xF97316, 0.625f, false);
        assertSpec(3, "dac_100g", StrandDomain.DATA_DAC, 100_000L, 0x18181B, 0.750f, true);
        assertSpec(4, "fiber_om4_100g", StrandDomain.DATA_FIBER_MM, 100_000L, 0x06B6D4, 0.625f, false);
        assertSpec(5, "fiber_os2_100g", StrandDomain.DATA_FIBER_SM, 100_000L, 0xFACC15, 0.625f, false);
        assertSpec(6, "mpo_400g", StrandDomain.DATA_FIBER_MPO, 400_000L, 0xD946EF, 0.875f, true);
        assertSpec(7, "osfp_800g", StrandDomain.DATA_FIBER_MPO, 800_000L, 0xEC4899, 0.875f, true);
        assertSpec(8, "power_cable_230v", StrandDomain.POWER_230V, 0L, 0xDC2626, 0.750f, false);
        assertSpec(9, "power_cable_48v_dc", StrandDomain.POWER_48V_DC, 0L, 0xD97706, 0.750f, false);
    }

    @Test
    void strandDomainClassifiesPowerDataFiberAndEmiProperly() {
        assertTrue(StrandDomain.POWER_230V.isPower());
        assertFalse(StrandDomain.POWER_230V.isData());
        assertFalse(StrandDomain.POWER_230V.isFiber());
        assertTrue(StrandDomain.POWER_230V.isEmiSource());
        assertFalse(StrandDomain.POWER_230V.isEmiSensitive());

        assertTrue(StrandDomain.POWER_48V_DC.isPower());
        assertFalse(StrandDomain.POWER_48V_DC.isData());
        assertFalse(StrandDomain.POWER_48V_DC.isFiber());
        assertFalse(StrandDomain.POWER_48V_DC.isEmiSource());
        assertFalse(StrandDomain.POWER_48V_DC.isEmiSensitive());

        assertTrue(StrandDomain.DATA_COPPER.isData());
        assertFalse(StrandDomain.DATA_COPPER.isPower());
        assertFalse(StrandDomain.DATA_COPPER.isFiber());
        assertFalse(StrandDomain.DATA_COPPER.isEmiSource());
        assertTrue(StrandDomain.DATA_COPPER.isEmiSensitive());

        assertTrue(StrandDomain.DATA_DAC.isData());
        assertFalse(StrandDomain.DATA_DAC.isFiber());
        assertFalse(StrandDomain.DATA_DAC.isEmiSensitive());

        for (StrandDomain fiber : List.of(
                StrandDomain.DATA_FIBER_MM,
                StrandDomain.DATA_FIBER_SM,
                StrandDomain.DATA_FIBER_MPO
        )) {
            assertTrue(fiber.isData());
            assertTrue(fiber.isFiber());
            assertFalse(fiber.isPower());
            assertFalse(fiber.isEmiSource());
            assertFalse(fiber.isEmiSensitive());
        }
    }

    @Test
    void trayStrandAddressingAndLinksWorkAcrossTwoByFourGrid() {
        for (int slot = 0; slot < TrayStrand.SLOT_COUNT; slot++) {
            TrayStrand strand = new TrayStrand(slot);
            assertTrue(strand.isEmpty());
            assertEquals(slot & 3, strand.column());
            assertEquals(slot >= 4, strand.isTopLayer());
            assertEquals(slot ^ 4, strand.stackedPartnerSlot());
            assertFalse(strand.hasAnyLink());
            assertEquals(TrayStrand.EXTERNAL_EXIT, strand.getExternalPortHint());
            for (int dir = 0; dir < TrayStrand.DIRECTION_COUNT; dir++) {
                assertFalse(strand.isLinked(dir));
                assertFalse(strand.isExternalExit(dir));
                assertEquals(TrayStrand.NO_LINK, strand.getNeighborSlot(dir));
            }
        }

        TrayStrand strand = new TrayStrand(2);
        strand.setStrand(CablePalette.MPO_400G);
        assertFalse(strand.isEmpty());
        assertEquals(6, strand.stackedPartnerSlot());
        assertEquals(CablePalette.MPO_400G.paletteId(), strand.getCablePaletteId());
        assertEquals(StrandDomain.DATA_FIBER_MPO, strand.getDomain());

        strand.setLink(TrayStrand.DIR_NORTH, (byte) 5);
        strand.setLink(TrayStrand.DIR_EAST, TrayStrand.EXTERNAL_EXIT);
        strand.setExternalPortHint((byte) 3);

        assertTrue(strand.hasAnyLink());
        assertEquals(2, strand.linkCount());
        assertTrue(strand.isLinked(TrayStrand.DIR_NORTH));
        assertFalse(strand.isExternalExit(TrayStrand.DIR_NORTH));
        assertEquals((byte) 5, strand.getNeighborSlot(TrayStrand.DIR_NORTH));
        assertTrue(strand.isLinked(TrayStrand.DIR_EAST));
        assertTrue(strand.isExternalExit(TrayStrand.DIR_EAST));
        assertEquals((byte) 3, strand.getExternalPortHint());
        assertEquals((byte) ((1 << TrayStrand.DIR_NORTH) | (1 << TrayStrand.DIR_EAST)), strand.getConnectionMask());

        TrayStrand copy = strand.copy();
        assertEquals(strand, copy);
        copy.clearLink(TrayStrand.DIR_NORTH);
        assertNotEquals(strand, copy);
        assertTrue(strand.isLinked(TrayStrand.DIR_NORTH));
        assertFalse(copy.isLinked(TrayStrand.DIR_NORTH));
        assertEquals(TrayStrand.NO_LINK, copy.getNeighborSlot(TrayStrand.DIR_NORTH));
    }

    @Test
    void compactSyncRoundtripsWithZeroStringsAndFixedLengths() {
        CableBundleNode source = new CableBundleNode();
        assertTrue(source.isEmpty());
        assertEquals(0, source.occupiedCount());
        assertEquals(0, source.findFirstFreeSlot());

        source.placeStrand(0, CablePalette.CAT_6A_10G);
        source.getStrand(0).setLink(TrayStrand.DIR_NORTH, (byte) 0);
        source.getStrand(0).setLink(TrayStrand.DIR_SOUTH, TrayStrand.EXTERNAL_EXIT);
        source.getStrand(0).setExternalPortHint((byte) 7);

        source.placeStrand(3, CablePalette.OSFP_800G);
        source.getStrand(3).setLink(TrayStrand.DIR_WEST, (byte) 4);
        source.getStrand(3).setLink(TrayStrand.DIR_UP, (byte) 7);

        source.placeStrand(5, CablePalette.POWER_CABLE_230V);
        source.getStrand(5).setLink(TrayStrand.DIR_DOWN, (byte) 1);
        source.getStrand(5).setLink(TrayStrand.DIR_EAST, TrayStrand.EXTERNAL_EXIT);
        source.getStrand(5).setExternalPortHint((byte) 2);

        source.placeStrand(7, CablePalette.POWER_CABLE_48V_DC);

        assertEquals(4, source.occupiedCount());
        assertEquals(1, source.findFirstFreeSlot());

        short[] paletteIds = source.encodePaletteIds();
        byte[] topologyBytes = source.encodeTopologyBytes();
        assertEquals(8, paletteIds.length);
        assertEquals(64, topologyBytes.length);

        assertEquals(CablePalette.CAT_6A_10G.paletteId(), paletteIds[0]);
        assertEquals(CablePalette.EMPTY_PALETTE_ID, paletteIds[1]);
        assertEquals(CablePalette.OSFP_800G.paletteId(), paletteIds[3]);
        assertEquals(CablePalette.POWER_CABLE_230V.paletteId(), paletteIds[5]);
        assertEquals(CablePalette.POWER_CABLE_48V_DC.paletteId(), paletteIds[7]);

        CableBundleNode target = new CableBundleNode();
        target.placeStrand(1, CablePalette.DAC_100G); // stale slot must be cleared by sync
        target.applyCompactSync(paletteIds, topologyBytes);

        assertEquals(source, target);
        assertTrue(target.getStrand(1).isEmpty());
        assertEquals((byte) 7, target.getStrand(0).getExternalPortHint());
        assertTrue(target.getStrand(0).isExternalExit(TrayStrand.DIR_SOUTH));
        assertEquals((byte) 4, target.getStrand(3).getNeighborSlot(TrayStrand.DIR_WEST));
        assertEquals((byte) 2, target.getStrand(5).getExternalPortHint());

        // Invalid palette ID must fail without mutating target
        short[] badPaletteIds = paletteIds.clone();
        badPaletteIds[2] = (short) 99;
        assertThrows(IllegalArgumentException.class, () -> target.applyCompactSync(badPaletteIds, topologyBytes));
        assertEquals(source, target);

        // Wrong array lengths must fail
        assertThrows(IllegalArgumentException.class, () -> target.applyCompactSync(new short[7], topologyBytes));
        assertThrows(IllegalArgumentException.class, () -> target.applyCompactSync(paletteIds, new byte[63]));
    }

    @Test
    void emiHazardRulesMatchColumnIsolationAndImmunity() {
        CableBundleNode node = new CableBundleNode();

        // POWER_230V + DATA_COPPER in same column (0 and 4) -> hazard
        node.placeStrand(0, CablePalette.CAT_6A_10G);
        node.placeStrand(4, CablePalette.POWER_CABLE_230V);
        assertTrue(node.hasColumnEmiHazard(0));
        assertTrue(node.hasColumnEmiHazard(4));
        assertEquals(1, node.countEmiHazards());

        // Reversed polarity: POWER_230V bottom + CAT_7 top in column 1 -> hazard
        node.placeStrand(1, CablePalette.POWER_CABLE_230V);
        node.placeStrand(5, CablePalette.CAT_7_25G);
        assertTrue(node.hasColumnEmiHazard(1));
        assertTrue(node.hasColumnEmiHazard(5));
        assertEquals(2, node.countEmiHazards());

        // Different column -> safe
        node.clearAll();
        node.placeStrand(0, CablePalette.CAT_6A_10G);
        node.placeStrand(5, CablePalette.POWER_CABLE_230V);
        assertFalse(node.hasColumnEmiHazard(0));
        assertFalse(node.hasColumnEmiHazard(5));
        assertEquals(0, node.countEmiHazards());

        // POWER_230V + every fiber variant & DAC -> immune
        for (CableSpec immune : List.of(
                CablePalette.DAC_100G,
                CablePalette.FIBER_OM4_100G,
                CablePalette.FIBER_OS2_100G,
                CablePalette.MPO_400G,
                CablePalette.OSFP_800G
        )) {
            node.clearAll();
            node.placeStrand(2, CablePalette.POWER_CABLE_230V);
            node.placeStrand(6, immune);
            assertFalse(node.hasColumnEmiHazard(2), "Expected immunity for " + immune.id());
            assertFalse(node.hasColumnEmiHazard(6), "Expected immunity for " + immune.id());
            assertEquals(0, node.countEmiHazards());
        }

        // POWER_48V_DC + DATA_COPPER -> safe
        node.clearAll();
        node.placeStrand(3, CablePalette.POWER_CABLE_48V_DC);
        node.placeStrand(7, CablePalette.CAT_7_25G);
        assertFalse(node.hasColumnEmiHazard(3));
        assertFalse(node.hasColumnEmiHazard(7));
        assertEquals(0, node.countEmiHazards());
    }

    @Test
    void maxLagMembersBoundaryIsEnforced() {
        assertEquals(8, CableBundleNode.MAX_LAG_MEMBERS);
        assertFalse(CableBundleNode.canAddParallelLagMember(-1));
        assertTrue(CableBundleNode.canAddParallelLagMember(0));
        assertTrue(CableBundleNode.canAddParallelLagMember(7));
        assertFalse(CableBundleNode.canAddParallelLagMember(8));
        assertFalse(CableBundleNode.canAddParallelLagMember(9));
    }

    private static void assertSpec(
            int paletteId,
            String id,
            StrandDomain domain,
            long capacityMbps,
            int jacketRgb,
            float radiusPx,
            boolean brushedSheath
    ) {
        CableSpec byPid = CablePalette.byPaletteId((short) paletteId);
        CableSpec byId = CablePalette.byId(id);
        assertNotNull(byPid);
        assertSame(byPid, byId);
        assertEquals((short) paletteId, byPid.paletteId());
        assertEquals(id, byPid.id());
        assertEquals(domain, byPid.domain());
        assertEquals(capacityMbps, byPid.capacityMbps());
        assertEquals(jacketRgb, byPid.jacketRgb());
        assertEquals(radiusPx, byPid.radiusPx(), 1e-6f);
        assertEquals(brushedSheath, byPid.brushedSheath());
    }
}
