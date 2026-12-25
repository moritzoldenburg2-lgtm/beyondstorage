package de.mts.beyondstorage.neoforge.runtime;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.rack.RackModuleKind;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.neoforge.blockentity.RackRenderState;
import de.mts.beyondstorage.neoforge.hardware.BezelCatalog;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * FML-free unit tests for {@link RackBezelLogic}, {@link BezelCatalog}, and bezel/switch fields
 * on {@link RackRenderState}.
 */
class RackBezelInteractionTest {
    private static final Identifier PROLINE = Identifier.fromNamespaceAndPath("beyondstorage", "bezel_proline");
    private static final Identifier POWEREDGE = Identifier.fromNamespaceAndPath("beyondstorage", "bezel_poweredge");
    private static final Identifier THINKSYS = Identifier.fromNamespaceAndPath("beyondstorage", "bezel_thinksys");
    private static final Identifier UNIFI_ALU = Identifier.fromNamespaceAndPath("beyondstorage", "bezel_unifi_alu");
    private static final Identifier OBSIDIAN_MESH = Identifier.fromNamespaceAndPath("beyondstorage", "bezel_obsidian_mesh");
    private static final Identifier SUPERMICRO = Identifier.fromNamespaceAndPath("beyondstorage", "bezel_supermicro");
    private static final Identifier CISCO_UCS = Identifier.fromNamespaceAndPath("beyondstorage", "bezel_cisco_ucs");
    private static final Identifier FUJITSU_PRIMERGY = Identifier.fromNamespaceAndPath("beyondstorage", "bezel_fujitsu_primergy");
    private static final Identifier IBM_POWER = Identifier.fromNamespaceAndPath("beyondstorage", "bezel_ibm_power");
    private static final Identifier APPLE_XSERVE = Identifier.fromNamespaceAndPath("beyondstorage", "bezel_apple_xserve");

    @Test
    void mountProlineOnBareServerInSurvival() {
        RackBezelLogic.Result result = RackBezelLogic.evaluate(true, null, PROLINE, false);
        assertEquals(RackBezelLogic.Outcome.MOUNTED, result.outcome());
        assertEquals(PROLINE, result.newBezel());
        assertNull(result.returnedBezel());
        assertTrue(result.consumeHeld());
    }

    @Test
    void swapProlineToPoweredgeInSurvivalReturnsProline() {
        RackBezelLogic.Result result = RackBezelLogic.evaluate(true, PROLINE, POWEREDGE, false);
        assertEquals(RackBezelLogic.Outcome.SWAPPED, result.outcome());
        assertEquals(POWEREDGE, result.newBezel());
        assertEquals(PROLINE, result.returnedBezel());
        assertTrue(result.consumeHeld());
    }

    @Test
    void clickingWithIdenticalBezelIsNoOp() {
        RackBezelLogic.Result result = RackBezelLogic.evaluate(true, POWEREDGE, POWEREDGE, false);
        assertEquals(RackBezelLogic.Outcome.NO_OP_IDENTICAL, result.outcome());
        assertEquals(POWEREDGE, result.newBezel());
        assertNull(result.returnedBezel());
        assertFalse(result.consumeHeld());
    }

    @Test
    void creativeMountAndSwapDoNotConsumeHeldAndSwapStillReportsReturnedBezel() {
        RackBezelLogic.Result mount = RackBezelLogic.evaluate(true, null, PROLINE, true);
        assertEquals(RackBezelLogic.Outcome.MOUNTED, mount.outcome());
        assertEquals(PROLINE, mount.newBezel());
        assertNull(mount.returnedBezel());
        assertFalse(mount.consumeHeld());

        RackBezelLogic.Result swap = RackBezelLogic.evaluate(true, PROLINE, POWEREDGE, true);
        assertEquals(RackBezelLogic.Outcome.SWAPPED, swap.outcome());
        assertEquals(POWEREDGE, swap.newBezel());
        assertEquals(PROLINE, swap.returnedBezel());
        assertFalse(swap.consumeHeld());
    }

    @Test
    void nonServerTargetIsRejectedWithoutConsuming() {
        RackBezelLogic.Result result = RackBezelLogic.evaluate(false, null, PROLINE, false);
        assertEquals(RackBezelLogic.Outcome.NOT_A_SERVER, result.outcome());
        assertNull(result.newBezel());
        assertNull(result.returnedBezel());
        assertFalse(result.consumeHeld());

        RackBezelLogic.Result resultWithExisting = RackBezelLogic.evaluate(false, PROLINE, POWEREDGE, false);
        assertEquals(RackBezelLogic.Outcome.NOT_A_SERVER, resultWithExisting.outcome());
        assertNull(resultWithExisting.newBezel());
        assertNull(resultWithExisting.returnedBezel());
        assertFalse(resultWithExisting.consumeHeld());
    }

    @Test
    void bezelCatalogMapsAllTenBezelsAndRejectsUnknownOrForeignIds() {
        assertEquals(10, BezelCatalog.PATHS.size());
        assertEquals(10, BezelCatalog.MAX_KIND);
        assertEquals(BezelCatalog.PROLINE, BezelCatalog.kindForItemId(PROLINE));
        assertEquals(BezelCatalog.POWEREDGE, BezelCatalog.kindForItemId(POWEREDGE));
        assertEquals(BezelCatalog.THINKSYS, BezelCatalog.kindForItemId(THINKSYS));
        assertEquals(BezelCatalog.UNIFI_ALU, BezelCatalog.kindForItemId(UNIFI_ALU));
        assertEquals(BezelCatalog.OBSIDIAN_MESH, BezelCatalog.kindForItemId(OBSIDIAN_MESH));
        assertEquals(BezelCatalog.SUPERMICRO, BezelCatalog.kindForItemId(SUPERMICRO));
        assertEquals(BezelCatalog.CISCO_UCS, BezelCatalog.kindForItemId(CISCO_UCS));
        assertEquals(BezelCatalog.FUJITSU_PRIMERGY, BezelCatalog.kindForItemId(FUJITSU_PRIMERGY));
        assertEquals(BezelCatalog.IBM_POWER, BezelCatalog.kindForItemId(IBM_POWER));
        assertEquals(BezelCatalog.APPLE_XSERVE, BezelCatalog.kindForItemId(APPLE_XSERVE));

        assertEquals(BezelCatalog.NONE, BezelCatalog.kindForPath(null));
        assertEquals(BezelCatalog.NONE, BezelCatalog.kindForPath(""));
        assertEquals(BezelCatalog.NONE, BezelCatalog.kindForPath("bezel_unknown"));
        assertEquals(BezelCatalog.NONE, BezelCatalog.kindForItemId(null));
        assertEquals(
                BezelCatalog.NONE,
                BezelCatalog.kindForItemId(Identifier.fromNamespaceAndPath("minecraft", "bezel_proline"))
        );
        assertEquals(
                BezelCatalog.NONE,
                BezelCatalog.kindForItemId(Identifier.fromNamespaceAndPath("beyondstorage", "server_1u"))
        );
        assertEquals(BezelCatalog.NONE, BezelCatalog.kindOf(Optional.empty()));
        assertEquals(BezelCatalog.THINKSYS, BezelCatalog.kindOf(Optional.of(THINKSYS)));

        assertTrue(BezelCatalog.isBezelItemId(PROLINE));
        assertTrue(BezelCatalog.isBezelItemId(APPLE_XSERVE));
        assertFalse(BezelCatalog.isBezelItemId(Identifier.fromNamespaceAndPath("beyondstorage", "switch_1u")));
        assertFalse(BezelCatalog.isBezelItemId(null));

        for (byte kind = BezelCatalog.PROLINE; kind <= BezelCatalog.MAX_KIND; kind++) {
            Identifier id = BezelCatalog.itemIdForKind(kind);
            assertNotNull(id);
            assertEquals(kind, BezelCatalog.kindForItemId(id));
            String path = BezelCatalog.pathForKind(kind);
            assertEquals(id.getPath(), path);
            assertEquals(kind, BezelCatalog.kindForPath(path));
        }
        assertNull(BezelCatalog.itemIdForKind(BezelCatalog.NONE));
        assertNull(BezelCatalog.itemIdForKind((byte) 99));
        assertEquals("none", BezelCatalog.pathForKind(BezelCatalog.NONE));
        assertEquals("none", BezelCatalog.pathForKind((byte) 99));
    }

    @Test
    void withBezelKindsUpdatesOnlyMatchingBaseUAndPreservesReferenceWhenUnchanged() {
        RackRenderState.SlotVisual serverSlot = new RackRenderState.SlotVisual(
                0, 2, RackModuleKind.SERVER, ServerFrontVariant.NONE,
                RackRenderState.SWITCH_NONE, 0xFF06B6D4, RackRenderState.LED_EMERALD, 0.5f
        );
        RackRenderState.SlotVisual switchSlot = new RackRenderState.SlotVisual(
                2, 1, RackModuleKind.SWITCH, ServerFrontVariant.NONE,
                RackRenderState.SWITCH_A, 0xFF38BDF8, RackRenderState.LED_CYAN, 0.0f,
                BezelCatalog.NONE, (byte) 3
        );
        RackRenderState initial = new RackRenderState(List.of(serverSlot, switchSlot), true, false, -1, 0);

        byte[] emptyKinds = new byte[CoreConstants.RACK_UNITS];
        assertSame(initial, initial.withBezelKinds(emptyKinds));
        assertSame(initial, initial.withBezelKinds(null));

        byte[] kinds = new byte[CoreConstants.RACK_UNITS];
        kinds[0] = BezelCatalog.OBSIDIAN_MESH;
        kinds[1] = BezelCatalog.PROLINE; // interior row of the 2U server at baseU=0; must be ignored
        RackRenderState updated = initial.withBezelKinds(kinds);

        assertEquals(BezelCatalog.OBSIDIAN_MESH, updated.slots().get(0).bezelKind());
        assertEquals(BezelCatalog.NONE, updated.slots().get(1).bezelKind());
        assertEquals((byte) 3, updated.slots().get(1).switchTier());
        assertSame(updated, updated.withBezelKinds(kinds));
    }

    @Test
    void rackRenderStateCodecRoundTripsBezelAndSwitchTierAndDefaultsMissingFieldsToZero() {
        RackRenderState.SlotVisual server = new RackRenderState.SlotVisual(
                0, 2, RackModuleKind.SERVER, ServerFrontVariant.NONE,
                RackRenderState.SWITCH_NONE, 0xFF06B6D4, RackRenderState.LED_EMERALD, 0.25f,
                BezelCatalog.UNIFI_ALU, (byte) 0
        );
        RackRenderState.SlotVisual sw = new RackRenderState.SlotVisual(
                4, 1, RackModuleKind.SWITCH, ServerFrontVariant.NONE,
                RackRenderState.SWITCH_B, 0xFF22D3EE, RackRenderState.LED_CYAN, 0.0f,
                BezelCatalog.NONE, (byte) 2
        );
        RackRenderState original = new RackRenderState(List.of(server, sw), true, false, -1, 0);

        JsonElement encoded = RackRenderState.CODEC.encodeStart(JsonOps.INSTANCE, original).getOrThrow();
        RackRenderState decoded = RackRenderState.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow();

        assertEquals(original, decoded);
        assertEquals(BezelCatalog.UNIFI_ALU, decoded.slots().get(0).bezelKind());
        assertEquals((byte) 0, decoded.slots().get(0).switchTier());
        assertEquals(BezelCatalog.NONE, decoded.slots().get(1).bezelKind());
        assertEquals((byte) 2, decoded.slots().get(1).switchTier());

        // Legacy JSON missing both "bezel" and "switch_tier" must default both to 0.
        JsonObject legacySlot = new JsonObject();
        legacySlot.addProperty("base_u", 1);
        legacySlot.addProperty("height_u", 1);
        legacySlot.addProperty("kind", RackModuleKind.SERVER);

        RackRenderState.SlotVisual legacyDecoded =
                RackRenderState.SlotVisual.CODEC.parse(JsonOps.INSTANCE, legacySlot).getOrThrow();
        assertEquals((byte) 0, legacyDecoded.bezelKind());
        assertEquals((byte) 0, legacyDecoded.switchTier());
    }
}
