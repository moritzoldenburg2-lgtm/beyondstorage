package de.mts.beyondstorage.neoforge.crafting;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.network.RouterCycleGuard;
import de.mts.beyondstorage.core.network.RouterLink;
import de.mts.beyondstorage.core.network.RouterPermission;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SubnetAccessServiceTest {
    private static final long IRON = ResourceKey.pack(ResourceKind.ITEM, 1L);
    private static final long GOLD = ResourceKey.pack(ResourceKind.ITEM, 2L);
    private static final long DIAMOND = ResourceKey.pack(ResourceKind.ITEM, 3L);
    private static final long WATER = ResourceKey.pack(ResourceKind.FLUID, 10L);

    private static NetworkState createNetwork(long id, long itemCapacity, long fluidCapacity, long bwPerTick) {
        NetworkState net = new NetworkState(id);
        if (itemCapacity > 0L) {
            net.getStoragePool().mount(new StoragePartition(id * 100L + 1L, ResourceKind.ITEM, itemCapacity, 0, 100));
        }
        if (fluidCapacity > 0L) {
            net.getStoragePool().mount(new StoragePartition(id * 100L + 2L, ResourceKind.FLUID, fluidCapacity, 0, 100));
        }
        net.getBandwidthPool().configureTotalBwPerTick(bwPerTick);
        return net;
    }

    @Test
    void directionalityUsesInboundForMainToSubAndOutboundForSubToMain() {
        NetworkState mainNet = createNetwork(1L, 1_000L, 1_000L, 20L);
        NetworkState subNet = createNetwork(2L, 1_000L, 1_000L, 20L);
        mainNet.getStoragePool().insert(IRON, 100L, false);
        subNet.getStoragePool().insert(GOLD, 250L, false);

        RouterLink link = new RouterLink(10L, 1L, 2L);
        // MAIN -> SUB (inbound): allow IRON only
        link.getInboundRules().setMode(RouterPermission.MODE_WHITELIST);
        link.getInboundRules().setRule(IRON, RouterPermission.ALL);
        // SUB -> MAIN (outbound): allow GOLD only
        link.getOutboundRules().setMode(RouterPermission.MODE_WHITELIST);
        link.getOutboundRules().setRule(GOLD, RouterPermission.ALL);

        assertSame(link.getInboundRules(), SubnetAccessService.resolveRulesForDirection(link, 1L, 2L));
        assertSame(link.getOutboundRules(), SubnetAccessService.resolveRulesForDirection(link, 2L, 1L));
        assertNull(SubnetAccessService.resolveRulesForDirection(link, 1L, 3L));
        assertNull(SubnetAccessService.resolveRulesForDirection(link, 1L, 1L));

        SubnetAccessService service = new SubnetAccessService(
                Map.of(1L, mainNet, 2L, subNet),
                List.of(link)
        );

        // Visibility respects directionality
        assertEquals(100L, service.getVisibleAmount(1L, IRON, 4));
        assertEquals(0L, service.getVisibleAmount(1L, GOLD, 4));
        assertEquals(0L, service.getVisibleAmount(2L, IRON, 4));
        assertEquals(250L, service.getVisibleAmount(2L, GOLD, 4));

        // Transfer MAIN -> SUB uses inboundRules
        assertEquals(0L, service.transferAcrossRouter(1L, 2L, GOLD, 5L, link, mainNet, subNet));
        assertEquals(10L, service.transferAcrossRouter(1L, 2L, IRON, 10L, link, mainNet, subNet));
        assertEquals(90L, mainNet.getStoragePool().getAmount(IRON));
        assertEquals(10L, subNet.getStoragePool().getAmount(IRON));

        // Transfer SUB -> MAIN uses outboundRules
        assertEquals(0L, service.transferAcrossRouter(2L, 1L, IRON, 5L, link, subNet, mainNet));
        assertEquals(5L, service.transferAcrossRouter(2L, 1L, GOLD, 5L, link, subNet, mainNet));
        assertEquals(5L, mainNet.getStoragePool().getAmount(GOLD));
        assertEquals(245L, subNet.getStoragePool().getAmount(GOLD));

        // Crafting respects directionality
        assertTrue(service.canRequestCrossSubnetCrafting(1L, 2L, IRON, 4));
        assertFalse(service.canRequestCrossSubnetCrafting(1L, 2L, GOLD, 4));
        assertTrue(service.canRequestCrossSubnetCrafting(2L, 1L, GOLD, 4));
        assertFalse(service.canRequestCrossSubnetCrafting(2L, 1L, IRON, 4));
    }

    @Test
    void whitelistAndBlacklistModesEvaluatePermissionsAccurately() {
        NetworkState mainNet = createNetwork(1L, 1_000L, 1_000L, 20L);
        NetworkState subNet = createNetwork(2L, 1_000L, 1_000L, 20L);
        mainNet.getStoragePool().insert(IRON, 50L, false);
        mainNet.getStoragePool().insert(GOLD, 60L, false);
        subNet.getStoragePool().insert(IRON, 70L, false);
        subNet.getStoragePool().insert(GOLD, 80L, false);
        subNet.getStoragePool().insert(DIAMOND, 90L, false);

        RouterLink link = new RouterLink(11L, 1L, 2L);
        // Whitelist: only IRON visible & transferable, no crafting
        link.getInboundRules().setMode(RouterPermission.MODE_WHITELIST);
        link.getInboundRules().setRule(IRON, (byte) (RouterPermission.VISIBLE | RouterPermission.TRANSFER));

        SubnetAccessService service = new SubnetAccessService(
                Map.of(1L, mainNet, 2L, subNet),
                List.of(link)
        );

        assertEquals(120L, service.getVisibleAmount(1L, IRON, 2));
        assertEquals(60L, service.getVisibleAmount(1L, GOLD, 2)); // sub GOLD hidden
        assertFalse(service.canRequestCrossSubnetCrafting(1L, 2L, IRON, 2));
        assertEquals(10L, service.transferAcrossRouter(1L, 2L, IRON, 10L, link, mainNet, subNet));
        assertEquals(0L, service.transferAcrossRouter(1L, 2L, GOLD, 10L, link, mainNet, subNet));

        // Switch to Blacklist: unlisted resources get ALL; listed bits are blocked
        link.getInboundRules().clear();
        link.getInboundRules().setMode(RouterPermission.MODE_BLACKLIST);
        link.getInboundRules().setRule(GOLD, RouterPermission.VISIBLE);
        link.getInboundRules().setRule(DIAMOND, RouterPermission.TRANSFER);

        // IRON unlisted -> ALL allowed
        assertEquals(120L, service.getVisibleAmount(1L, IRON, 2));
        assertTrue(service.canRequestCrossSubnetCrafting(1L, 2L, IRON, 2));
        // GOLD has VISIBLE blocked, but TRANSFER & CRAFTING still allowed
        assertEquals(60L, service.getVisibleAmount(1L, GOLD, 2));
        assertTrue(service.canRequestCrossSubnetCrafting(1L, 2L, GOLD, 2));
        assertEquals(5L, service.transferAcrossRouter(1L, 2L, GOLD, 5L, link, mainNet, subNet));
        // DIAMOND has TRANSFER blocked, VISIBLE & CRAFTING still allowed
        assertEquals(90L, service.getVisibleAmount(1L, DIAMOND, 2));
        assertTrue(service.canRequestCrossSubnetCrafting(1L, 2L, DIAMOND, 2));
        mainNet.getStoragePool().insert(DIAMOND, 10L, false);
        assertEquals(0L, service.transferAcrossRouter(1L, 2L, DIAMOND, 5L, link, mainNet, subNet));
    }

    @Test
    void cycleGuardPreventsDirectAndIndirectLoopsAndDiamondDoubleCounting() {
        NetworkState a = createNetwork(1L, 1_000L, 0L, 10L);
        NetworkState b = createNetwork(2L, 1_000L, 0L, 10L);
        NetworkState c = createNetwork(3L, 1_000L, 0L, 10L);
        NetworkState d = createNetwork(4L, 1_000L, 0L, 10L);
        a.getStoragePool().insert(IRON, 10L, false);
        b.getStoragePool().insert(IRON, 20L, false);
        c.getStoragePool().insert(IRON, 30L, false);
        d.getStoragePool().insert(IRON, 40L, false);

        // Direct cycle: A <-> B
        RouterLink ab = new RouterLink(1L, 1L, 2L);
        ab.getInboundRules().setMode(RouterPermission.MODE_BLACKLIST);
        ab.getOutboundRules().setMode(RouterPermission.MODE_BLACKLIST);

        SubnetAccessService directCycle = new SubnetAccessService(
                Map.of(1L, a, 2L, b),
                List.of(ab),
                new RouterCycleGuard(16, 8)
        );
        assertEquals(30L, directCycle.getVisibleAmount(1L, IRON, 8));
        assertTrue(directCycle.lastTraversalDetectedCycle());

        // Indirect cycle: A -> B -> C -> A (all blacklist = allow all)
        RouterLink ab2 = new RouterLink(2L, 1L, 2L);
        RouterLink bc2 = new RouterLink(3L, 2L, 3L);
        RouterLink ca2 = new RouterLink(4L, 3L, 1L);
        for (RouterLink link : List.of(ab2, bc2, ca2)) {
            link.getInboundRules().setMode(RouterPermission.MODE_BLACKLIST);
            // Block reverse edges so graph is strictly directed A -> B -> C -> A
            link.getOutboundRules().setMode(RouterPermission.MODE_WHITELIST);
        }

        SubnetAccessService indirectCycle = new SubnetAccessService(
                Map.of(1L, a, 2L, b, 3L, c, 4L, d),
                List.of(ab2, bc2, ca2),
                new RouterCycleGuard(16, 8)
        );
        assertEquals(60L, indirectCycle.getVisibleAmount(1L, IRON, 8));
        assertTrue(indirectCycle.lastTraversalDetectedCycle());
        assertFalse(indirectCycle.canRequestCrossSubnetCrafting(1L, 99L, IRON, 8));
        assertFalse(indirectCycle.canRequestCrossSubnetCrafting(1L, 4L, IRON, 8)); // 4 exists but not linked
        assertTrue(indirectCycle.lastTraversalDetectedCycle());

        // Diamond DAG: A -> B -> D and A -> C -> D (no cycle, D must be counted once)
        RouterLink d1 = new RouterLink(10L, 1L, 2L);
        RouterLink d2 = new RouterLink(11L, 1L, 3L);
        RouterLink d3 = new RouterLink(12L, 2L, 4L);
        RouterLink d4 = new RouterLink(13L, 3L, 4L);
        for (RouterLink link : List.of(d1, d2, d3, d4)) {
            link.getInboundRules().setMode(RouterPermission.MODE_BLACKLIST);
            link.getOutboundRules().setMode(RouterPermission.MODE_WHITELIST);
        }

        SubnetAccessService diamond = new SubnetAccessService(
                Map.of(1L, a, 2L, b, 3L, c, 4L, d),
                List.of(d1, d2, d3, d4),
                new RouterCycleGuard(16, 8)
        );
        assertEquals(100L, diamond.getVisibleAmount(1L, IRON, 8));
        assertFalse(diamond.lastTraversalDetectedCycle());
    }

    @Test
    void maxHopsLimitIsRespectedForVisibilityAndCrafting() {
        NetworkState n1 = createNetwork(1L, 1_000L, 0L, 10L);
        NetworkState n2 = createNetwork(2L, 1_000L, 0L, 10L);
        NetworkState n3 = createNetwork(3L, 1_000L, 0L, 10L);
        NetworkState n4 = createNetwork(4L, 1_000L, 0L, 10L);
        n1.getStoragePool().insert(IRON, 1L, false);
        n2.getStoragePool().insert(IRON, 2L, false);
        n3.getStoragePool().insert(IRON, 4L, false);
        n4.getStoragePool().insert(IRON, 8L, false);

        RouterLink l12 = new RouterLink(1L, 1L, 2L);
        RouterLink l23 = new RouterLink(2L, 2L, 3L);
        RouterLink l34 = new RouterLink(3L, 3L, 4L);
        for (RouterLink link : List.of(l12, l23, l34)) {
            link.getInboundRules().setMode(RouterPermission.MODE_BLACKLIST);
            link.getOutboundRules().setMode(RouterPermission.MODE_WHITELIST);
        }

        SubnetAccessService service = new SubnetAccessService(
                Map.of(1L, n1, 2L, n2, 3L, n3, 4L, n4),
                List.of(l12, l23, l34),
                new RouterCycleGuard(16, 8)
        );

        assertEquals(1L, service.getVisibleAmount(1L, IRON, 0));
        assertEquals(3L, service.getVisibleAmount(1L, IRON, 1));
        assertEquals(7L, service.getVisibleAmount(1L, IRON, 2));
        assertEquals(15L, service.getVisibleAmount(1L, IRON, 3));

        assertTrue(service.canRequestCrossSubnetCrafting(1L, 1L, IRON, 0));
        assertFalse(service.canRequestCrossSubnetCrafting(1L, 2L, IRON, 0));
        assertTrue(service.canRequestCrossSubnetCrafting(1L, 2L, IRON, 1));
        assertFalse(service.canRequestCrossSubnetCrafting(1L, 3L, IRON, 1));
        assertTrue(service.canRequestCrossSubnetCrafting(1L, 3L, IRON, 2));
        assertFalse(service.canRequestCrossSubnetCrafting(1L, 4L, IRON, 2));
        assertTrue(service.canRequestCrossSubnetCrafting(1L, 4L, IRON, 3));

        // RouterCycleGuard's own maxHops cap (3 nodes = max 2 edges) also applies
        SubnetAccessService guardCapped = new SubnetAccessService(
                Map.of(1L, n1, 2L, n2, 3L, n3, 4L, n4),
                List.of(l12, l23, l34),
                new RouterCycleGuard(16, 3)
        );
        assertEquals(7L, guardCapped.getVisibleAmount(1L, IRON, 10));
        assertFalse(guardCapped.lastTraversalDetectedCycle());
        assertFalse(guardCapped.canRequestCrossSubnetCrafting(1L, 4L, IRON, 10));
    }

    @Test
    void transferAcrossRouterCapsAtMinBandwidthConsumesBothSidesAndRecordsMetric() {
        // mainNet has 10 BW/t (2500 sub-units = 10 items), subNet has 3 BW/t (750 sub-units = 3 items)
        NetworkState mainNet = createNetwork(1L, 1_000L, 10_000L, 10L);
        NetworkState subNet = createNetwork(2L, 1_000L, 10_000L, 3L);
        mainNet.getStoragePool().insert(IRON, 50L, false);
        mainNet.getStoragePool().insert(WATER, 5_000L, false);

        RouterLink link = new RouterLink(42L, 1L, 2L);
        link.getInboundRules().setMode(RouterPermission.MODE_WHITELIST);
        link.getInboundRules().setRule(IRON, RouterPermission.TRANSFER);
        link.getInboundRules().setRule(WATER, RouterPermission.TRANSFER);

        SubnetAccessService service = new SubnetAccessService(
                Map.of(1L, mainNet, 2L, subNet),
                List.of(link)
        );

        // Request 10 items, capped by subNet's 3 items (750 sub-units)
        long movedItems = service.transferAcrossRouter(1L, 2L, IRON, 10L, link, mainNet, subNet);
        assertEquals(3L, movedItems);
        long expectedItemCost = 3L * CoreConstants.ITEM_BANDWIDTH_UNITS;
        assertEquals(expectedItemCost, link.getLastTransferredSubUnits());
        assertEquals(expectedItemCost, mainNet.getBandwidthPool().getUsedSubUnits());
        assertEquals(expectedItemCost, subNet.getBandwidthPool().getUsedSubUnits());
        assertEquals(0L, subNet.getBandwidthPool().getRemainingSubUnits());
        assertEquals(47L, mainNet.getStoragePool().getAmount(IRON));
        assertEquals(3L, subNet.getStoragePool().getAmount(IRON));

        // SubNet bandwidth exhausted -> further transfers denied without consuming mainNet bandwidth
        assertEquals(0L, service.transferAcrossRouter(1L, 2L, IRON, 1L, link, mainNet, subNet));
        assertEquals(expectedItemCost, mainNet.getBandwidthPool().getUsedSubUnits());

        // Reset tick and verify fluid bandwidth (1 sub-unit per mB) capped by subNet's 750 sub-units
        mainNet.getBandwidthPool().resetTick();
        subNet.getBandwidthPool().resetTick();
        long movedFluid = service.transferAcrossRouter(1L, 2L, WATER, 2_000L, link, mainNet, subNet);
        assertEquals(750L, movedFluid);
        assertEquals(750L, link.getLastTransferredSubUnits());
        assertEquals(750L, mainNet.getBandwidthPool().getUsedSubUnits());
        assertEquals(750L, subNet.getBandwidthPool().getUsedSubUnits());
        assertEquals(4_250L, mainNet.getStoragePool().getAmount(WATER));
        assertEquals(750L, subNet.getStoragePool().getAmount(WATER));

        // Target capacity cap respected
        mainNet.getBandwidthPool().resetTick();
        subNet.getBandwidthPool().resetTick();
        NetworkState tinyTarget = createNetwork(3L, 2L, 0L, 100L);
        RouterLink tinyLink = new RouterLink(43L, 1L, 3L);
        tinyLink.getInboundRules().setMode(RouterPermission.MODE_BLACKLIST);
        assertEquals(2L, service.transferAcrossRouter(1L, 3L, IRON, 10L, tinyLink, mainNet, tinyTarget));
        assertEquals(2L * CoreConstants.ITEM_BANDWIDTH_UNITS, tinyLink.getLastTransferredSubUnits());
        assertEquals(2L * CoreConstants.ITEM_BANDWIDTH_UNITS, mainNet.getBandwidthPool().getUsedSubUnits());
        assertEquals(2L * CoreConstants.ITEM_BANDWIDTH_UNITS, tinyTarget.getBandwidthPool().getUsedSubUnits());
        assertEquals(45L, mainNet.getStoragePool().getAmount(IRON));
        assertEquals(2L, tinyTarget.getStoragePool().getAmount(IRON));

        // Mismatched network IDs rejected cleanly
        assertEquals(0L, service.transferAcrossRouter(2L, 1L, IRON, 1L, link, mainNet, subNet));
        assertEquals(0L, service.transferAcrossRouter(1L, 2L, ResourceKey.EMPTY, 1L, link, mainNet, subNet));
    }

    @Test
    void multiHopTransferConsumesBandwidthOnEveryHop() {
        NetworkState a = createNetwork(1L, 1_000L, 0L, 10L); // 2500 sub-units
        NetworkState b = createNetwork(2L, 1_000L, 0L, 4L);  // 1000 sub-units (bottleneck)
        NetworkState c = createNetwork(3L, 1_000L, 0L, 8L);  // 2000 sub-units
        a.getStoragePool().insert(IRON, 20L, false);

        RouterLink ab = new RouterLink(1L, 1L, 2L);
        RouterLink bc = new RouterLink(2L, 2L, 3L);
        ab.getInboundRules().setMode(RouterPermission.MODE_BLACKLIST);
        bc.getInboundRules().setMode(RouterPermission.MODE_BLACKLIST);

        SubnetAccessService service = new SubnetAccessService(
                Map.of(1L, a, 2L, b, 3L, c),
                List.of(ab, bc)
        );

        assertEquals(0L, service.transferAcrossSubnets(1L, 3L, IRON, 10L, 1));
        long moved = service.transferAcrossSubnets(1L, 3L, IRON, 10L, 2);
        assertEquals(4L, moved);
        long cost = 4L * CoreConstants.SUB_UNITS_PER_BW;
        assertEquals(cost, a.getBandwidthPool().getUsedSubUnits());
        assertEquals(cost, b.getBandwidthPool().getUsedSubUnits());
        assertEquals(cost, c.getBandwidthPool().getUsedSubUnits());
        assertEquals(cost, ab.getLastTransferredSubUnits());
        assertEquals(cost, bc.getLastTransferredSubUnits());
        assertEquals(16L, a.getStoragePool().getAmount(IRON));
        assertEquals(4L, c.getStoragePool().getAmount(IRON));
    }

    @Test
    void craftingCheckRejectsMissingPermissionBitAndRespectsShortcutPath() {
        NetworkState a = createNetwork(1L, 100L, 0L, 10L);
        NetworkState b = createNetwork(2L, 100L, 0L, 10L);
        NetworkState c = createNetwork(3L, 100L, 0L, 10L);
        NetworkState d = createNetwork(4L, 100L, 0L, 10L);
        d.getStoragePool().insert(IRON, 55L, false);

        RouterLink ab = new RouterLink(1L, 1L, 2L);
        RouterLink bc = new RouterLink(2L, 2L, 3L);
        RouterLink cd = new RouterLink(3L, 3L, 4L);
        RouterLink ad = new RouterLink(4L, 1L, 4L);
        for (RouterLink link : List.of(ab, bc, cd, ad)) {
            link.getInboundRules().setMode(RouterPermission.MODE_WHITELIST);
            link.getInboundRules().setRule(IRON, (byte) (RouterPermission.VISIBLE | RouterPermission.TRANSFER));
        }
        // Only grant CRAFTING on the direct shortcut A -> D
        ad.getInboundRules().setRule(IRON, (byte) (RouterPermission.VISIBLE | RouterPermission.CRAFTING));

        SubnetAccessService service = new SubnetAccessService(
                Map.of(1L, a, 2L, b, 3L, c, 4L, d),
                List.of(ab, bc, cd, ad)
        );

        // Even with maxHops=2, shortcut A -> D lets D be counted once and reached for crafting
        assertEquals(55L, service.getVisibleAmount(1L, IRON, 2));
        assertTrue(service.canRequestCrossSubnetCrafting(1L, 4L, IRON, 1));
        assertFalse(service.canRequestCrossSubnetCrafting(1L, 2L, IRON, 3));
        assertFalse(service.canRequestCrossSubnetCrafting(1L, 4L, ResourceKey.EMPTY, 3));
    }
}
