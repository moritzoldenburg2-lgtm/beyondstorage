package de.mts.beyondstorage.core.network;

import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RouterAndSubnetTest {
    @Test
    void ruleSetSupportsWhitelistAndBlacklistWithThreeBitPermissions() {
        long iron = ResourceKey.pack(ResourceKind.ITEM, 1L);
        long gold = ResourceKey.pack(ResourceKind.ITEM, 2L);
        long diamond = ResourceKey.pack(ResourceKind.ITEM, 3L);

        RouterRuleSet rules = new RouterRuleSet();
        // Default mode is WHITELIST.
        assertEquals(RouterPermission.MODE_WHITELIST, rules.getMode());
        assertEquals(RouterPermission.NONE, rules.evaluatePermissions(iron));
        assertFalse(rules.isVisible(iron));

        rules.setRule(iron, (byte) (RouterPermission.VISIBLE | RouterPermission.CRAFTING));
        assertTrue(rules.isVisible(iron));
        assertFalse(rules.isTransferAllowed(iron));
        assertTrue(rules.isCraftingAllowed(iron));
        assertEquals(RouterPermission.NONE, rules.evaluatePermissions(gold));

        // Switch to BLACKLIST: unlisted resources get ALL, listed bits are blocked.
        rules.setMode(RouterPermission.MODE_BLACKLIST);
        rules.setRule(diamond, RouterPermission.TRANSFER);
        assertEquals(RouterPermission.ALL, rules.evaluatePermissions(gold));
        assertTrue(rules.isVisible(gold));
        assertTrue(rules.isTransferAllowed(gold));
        assertTrue(rules.isCraftingAllowed(gold));

        assertTrue(rules.isVisible(diamond));
        assertFalse(rules.isTransferAllowed(diamond));
        assertTrue(rules.isCraftingAllowed(diamond));

        // Removing a rule restores BLACKLIST default (ALL).
        assertTrue(rules.removeRule(diamond));
        assertEquals(RouterPermission.ALL, rules.evaluatePermissions(diamond));
        assertFalse(rules.removeRule(diamond));
    }

    @Test
    void routerLinkComputesBandwidthBottleneckAndFeBridgeLimits() {
        RouterLink link = new RouterLink(10L, 1L, 2L);
        assertEquals(2_500L, link.computeEffectiveBandwidthSubUnits(5_000L, 2_500L));
        assertEquals(1_000L, link.computeEffectiveBandwidthSubUnits(1_000L, 8_000L));
        assertEquals(0L, link.computeEffectiveBandwidthSubUnits(0L, 8_000L));

        assertFalse(link.isFeBridgeEnabled());
        assertEquals(0L, link.computeAllowedFeTransfer(500L));

        // Enabled with maxFeBridgePerTick == 0 => unlimited.
        link.setFeBridgeEnabled(true);
        assertEquals(500L, link.computeAllowedFeTransfer(500L));
        assertEquals(Long.MAX_VALUE, link.computeAllowedFeTransfer(Long.MAX_VALUE));

        // Enabled with explicit cap.
        link.setMaxFeBridgePerTick(200L);
        assertEquals(200L, link.computeAllowedFeTransfer(500L));
        assertEquals(120L, link.computeAllowedFeTransfer(120L));
        assertEquals(0L, link.computeAllowedFeTransfer(0L));

        link.setLastTransferredSubUnits(750L);
        assertEquals(750L, link.getLastTransferredSubUnits());
    }

    @Test
    void cycleGuardDetectsDirectIndirectCyclesAndEnforcesMaxHops() {
        RouterCycleGuard guard = new RouterCycleGuard(16, 4);

        // Direct cycle: A -> B -> A
        guard.reset();
        assertTrue(guard.tryEnter(1L));
        assertTrue(guard.tryEnter(2L));
        assertFalse(guard.tryEnter(1L));
        assertTrue(guard.isCycleDetected());
        assertEquals(2, guard.getCurrentDepth());

        // Indirect cycle: A -> B -> C -> A
        guard.reset();
        assertFalse(guard.isCycleDetected());
        assertTrue(guard.tryEnter(1L));
        assertTrue(guard.tryEnter(2L));
        assertTrue(guard.tryEnter(3L));
        assertFalse(guard.tryEnter(1L));
        assertTrue(guard.isCycleDetected());

        // Backtracking via leave() allows visiting a different branch.
        guard.reset();
        assertTrue(guard.tryEnter(1L));
        assertTrue(guard.tryEnter(2L));
        guard.leave();
        assertTrue(guard.tryEnter(2L));
        assertFalse(guard.isCycleDetected());

        // Max-hops enforcement (maxHops = 4): 5th distinct network rejected without flagging cycle.
        guard.reset();
        assertTrue(guard.tryEnter(10L));
        assertTrue(guard.tryEnter(20L));
        assertTrue(guard.tryEnter(30L));
        assertTrue(guard.tryEnter(40L));
        assertFalse(guard.tryEnter(50L));
        assertFalse(guard.isCycleDetected());
        assertEquals(4, guard.getCurrentDepth());
    }

    @Test
    void indexedRuleGettersAndUpdateEndpointsPreserveRules() {
        long iron = ResourceKey.pack(ResourceKind.ITEM, 10L);
        long water = ResourceKey.pack(ResourceKind.FLUID, 20L);
        RouterLink link = new RouterLink(99L, 1L, 2L);
        link.getInboundRules().setRule(iron, RouterPermission.VISIBLE);
        link.getInboundRules().setRule(water, (byte) (RouterPermission.VISIBLE | RouterPermission.TRANSFER));
        assertEquals(2, link.getInboundRules().getRuleCount());

        int seen = 0;
        for (int i = 0; i < link.getInboundRules().getRuleCount(); i++) {
            long k = link.getInboundRules().getRuleKeyAt(i);
            byte perms = link.getInboundRules().getRulePermissionsAt(i);
            if (k == iron) {
                assertEquals(RouterPermission.VISIBLE, perms);
                seen++;
            } else if (k == water) {
                assertEquals((byte) (RouterPermission.VISIBLE | RouterPermission.TRANSFER), perms);
                seen++;
            }
        }
        assertEquals(2, seen);

        link.updateEndpoints(3L, 4L);
        assertEquals(3L, link.getMainNetworkId());
        assertEquals(4L, link.getSubNetworkId());
        assertEquals(2, link.getInboundRules().getRuleCount());
    }
}
