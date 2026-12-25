package de.mts.beyondstorage.neoforge.runtime;

import de.mts.beyondstorage.core.network.RouterLink;
import de.mts.beyondstorage.core.network.RouterPermission;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.resource.ResourceKeyInterner;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.neoforge.block.GateMode;
import de.mts.beyondstorage.neoforge.component.GateConfigComponent;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless, FML-free JUnit 5 tests for {@link RouterLink} persistence round-trips and
 * {@code SUBNET_UPLINK} disconnect/reconnect rule preservation.
 */
class RouterConfigPersistenceTest {
    private static NodePos np(int x, int y, int z) {
        return NodePos.of("minecraft:overworld", x, y, z);
    }

    private static final class SimpleGraph implements TopologyGraphAccess {
        final Set<NodePos> cables = new HashSet<>();
        final Map<NodePos, Direction> racks = new HashMap<>();
        final Map<NodePos, EnumSet<Direction>> gates = new HashMap<>();

        void addRack(NodePos pos, Direction facing) {
            this.racks.put(pos, facing);
        }

        void addCable(NodePos pos) {
            this.cables.add(pos);
        }

        void setGate(NodePos pos, Direction side, boolean present) {
            if (present) {
                this.gates.computeIfAbsent(pos, k -> EnumSet.noneOf(Direction.class)).add(side);
            } else {
                EnumSet<Direction> set = this.gates.get(pos);
                if (set != null) {
                    set.remove(side);
                    if (set.isEmpty()) {
                        this.gates.remove(pos);
                    }
                }
            }
        }

        @Override
        public boolean isNetworkNode(NodePos pos) {
            return this.cables.contains(pos) || this.racks.containsKey(pos);
        }

        @Override
        public boolean isServerRack(NodePos pos) {
            return this.racks.containsKey(pos);
        }

        @Override
        public @Nullable Direction getRackFacing(NodePos pos) {
            return this.racks.get(pos);
        }

        @Override
        public boolean rackHasCoolingTower(NodePos pos) {
            return false;
        }

        @Override
        public boolean hasGateOnSide(NodePos pos, Direction side) {
            EnumSet<Direction> set = this.gates.get(pos);
            return set != null && set.contains(side);
        }
    }

    @Test
    void routerLinkFeBridgeAndDirectionalRulesRoundTripLosslessly() {
        ResourceKeyInterner srcInterner = new ResourceKeyInterner();
        NetworkTopologyService srcTopo = new NetworkTopologyService();

        long routerId = 42L;
        long mainNetId = 10L;
        long subNetId = 20L;

        long ironIngot = srcInterner.intern(ResourceKind.ITEM, "minecraft:iron_ingot");
        long diamond = srcInterner.intern(ResourceKind.ITEM, "minecraft:diamond");
        long water = srcInterner.intern(ResourceKind.FLUID, "minecraft:water");
        long coolant = srcInterner.intern(ResourceKind.FLUID, "beyondstorage:dielectric_coolant");
        long unlistedItem = srcInterner.intern(ResourceKind.ITEM, "minecraft:cobblestone");

        RouterLink link = srcTopo.getOrCreateRouterLink(routerId, mainNetId, subNetId);
        link.setFeBridgeEnabled(true);
        link.setMaxFeBridgePerTick(12_500L);
        link.getInboundRules().setMode(RouterPermission.MODE_WHITELIST);
        link.getInboundRules().setRule(ironIngot, (byte) (RouterPermission.VISIBLE | RouterPermission.TRANSFER));
        link.getInboundRules().setRule(water, RouterPermission.ALL);

        link.getOutboundRules().setMode(RouterPermission.MODE_BLACKLIST);
        link.getOutboundRules().setRule(diamond, RouterPermission.CRAFTING);
        link.getOutboundRules().setRule(coolant, RouterPermission.VISIBLE);

        List<BeyondStorageSavedData.InternedKeyRecord> savedKeys = BeyondStorageSavedData.exportInterner(srcInterner);
        BeyondStorageSavedData.ResearchAndRouterSavedRecord savedRecord =
                srcTopo.exportResearchAndRoutingMetadata(srcInterner);

        ResourceKeyInterner dstInterner = new ResourceKeyInterner();
        for (BeyondStorageSavedData.InternedKeyRecord rec : savedKeys) {
            dstInterner.restore(rec.key(), rec.canonicalId());
        }
        NetworkTopologyService dstTopo = new NetworkTopologyService();
        dstTopo.restoreResearchAndRoutingMetadata(savedRecord, dstInterner);

        RouterLink restored = dstTopo.getPersistedRouterLink(routerId);
        assertNotNull(restored);
        assertEquals(mainNetId, restored.getMainNetworkId());
        assertEquals(subNetId, restored.getSubNetworkId());
        assertTrue(restored.isFeBridgeEnabled());
        assertEquals(12_500L, restored.getMaxFeBridgePerTick());

        // Inbound WHITELIST assertions
        assertEquals(RouterPermission.MODE_WHITELIST, restored.getInboundRules().getMode());
        assertEquals(2, restored.getInboundRules().getRuleCount());
        long dstIron = dstInterner.intern(ResourceKind.ITEM, "minecraft:iron_ingot");
        long dstWater = dstInterner.intern(ResourceKind.FLUID, "minecraft:water");
        long dstCobble = dstInterner.intern(ResourceKind.ITEM, "minecraft:cobblestone");
        assertTrue(restored.getInboundRules().isVisible(dstIron));
        assertTrue(restored.getInboundRules().isTransferAllowed(dstIron));
        assertFalse(restored.getInboundRules().isCraftingAllowed(dstIron));
        assertEquals(RouterPermission.ALL, restored.getInboundRules().evaluatePermissions(dstWater));
        assertEquals(RouterPermission.NONE, restored.getInboundRules().evaluatePermissions(dstCobble));

        // Outbound BLACKLIST assertions (listed bits are blocked; unlisted receives ALL)
        assertEquals(RouterPermission.MODE_BLACKLIST, restored.getOutboundRules().getMode());
        assertEquals(2, restored.getOutboundRules().getRuleCount());
        long dstDiamond = dstInterner.intern(ResourceKind.ITEM, "minecraft:diamond");
        long dstCoolant = dstInterner.intern(ResourceKind.FLUID, "beyondstorage:dielectric_coolant");
        assertTrue(restored.getOutboundRules().isVisible(dstDiamond));
        assertTrue(restored.getOutboundRules().isTransferAllowed(dstDiamond));
        assertFalse(restored.getOutboundRules().isCraftingAllowed(dstDiamond));
        assertFalse(restored.getOutboundRules().isVisible(dstCoolant));
        assertTrue(restored.getOutboundRules().isTransferAllowed(dstCoolant));
        assertTrue(restored.getOutboundRules().isCraftingAllowed(dstCoolant));
        assertEquals(RouterPermission.ALL, restored.getOutboundRules().evaluatePermissions(dstCobble));
        assertEquals(unlistedItem, dstCobble);
    }

    @Test
    void disconnectingSubnetUplinkRemovesActiveLinkWhilePreservingConfiguredRules() {
        SimpleGraph graph = new SimpleGraph();
        NetworkTopologyService topo = new NetworkTopologyService();
        ResourceKeyInterner interner = new ResourceKeyInterner();

        NodePos mainRackPos = np(0, 64, 0);
        NodePos gateCablePos = np(1, 64, 0);
        NodePos subRackPos = np(2, 64, 0);

        RackState mainRack = new RackState(topo.allocateRackId());
        mainRack.place(0, RackModuleSpec.networkSwitch(topo.allocateModuleId(), 1, 8, 64, 10, 20, 50));

        long routerModuleId = topo.allocateModuleId();
        RackState subRack = new RackState(topo.allocateRackId());
        subRack.place(0, RackModuleSpec.networkSwitch(topo.allocateModuleId(), 1, 8, 64, 10, 20, 50));
        subRack.place(1, RackModuleSpec.router(routerModuleId, 1, 1, 10, 20, 40));

        graph.addRack(mainRackPos, Direction.NORTH);
        graph.addCable(gateCablePos);
        graph.addRack(subRackPos, Direction.NORTH);
        graph.setGate(gateCablePos, Direction.EAST, true);

        ManagedNetwork mainNet = topo.onNodePlaced(mainRackPos, true, mainRack, graph);
        assertEquals(mainNet.getNetworkId(), topo.onNodePlaced(gateCablePos, false, null, graph).getNetworkId());
        ManagedNetwork subNet = topo.onNodePlaced(subRackPos, true, subRack, graph);
        assertNotEquals(mainNet.getNetworkId(), subNet.getNetworkId());

        long gateId = topo.allocateGateId();
        NetworkTopologyService.GateNodeMeta uplinkGate = new NetworkTopologyService.GateNodeMeta(
                gateId, gateCablePos, GateMode.SUBNET_UPLINK, 0,
                List.of(), false, 0L, Direction.EAST, GateConfigComponent.FILTER_MODE_WHITELIST
        );
        topo.upsertGate(uplinkGate);
        RouterLink active = topo.syncSubnetUplink(uplinkGate, mainNet);
        assertNotNull(active);
        assertEquals(routerModuleId, active.getRouterId());
        assertEquals(active, mainNet.getState().getRouterLink(routerModuleId));

        long goldKey = interner.intern(ResourceKind.ITEM, "minecraft:gold_ingot");
        active.setFeBridgeEnabled(true);
        active.setMaxFeBridgePerTick(8_000L);
        active.getInboundRules().setMode(RouterPermission.MODE_WHITELIST);
        active.getInboundRules().setRule(goldKey, (byte) (RouterPermission.VISIBLE | RouterPermission.TRANSFER));
        active.getOutboundRules().setMode(RouterPermission.MODE_BLACKLIST);
        active.getOutboundRules().setRule(goldKey, RouterPermission.CRAFTING);

        // Disconnect the SUBNET_UPLINK gate by changing its mode away from SUBNET_UPLINK.
        NetworkTopologyService.GateNodeMeta importerGate = new NetworkTopologyService.GateNodeMeta(
                gateId, gateCablePos, GateMode.IMPORTER, 0,
                List.of(), false, 0L, Direction.EAST, GateConfigComponent.FILTER_MODE_WHITELIST
        );
        topo.upsertGate(importerGate);
        assertNull(topo.syncSubnetUplink(importerGate, mainNet));
        assertNull(mainNet.getState().getRouterLink(routerModuleId));

        // Persisted rules stay intact in routerLinksById.
        RouterLink persisted = topo.getPersistedRouterLink(routerModuleId);
        assertNotNull(persisted);
        assertTrue(persisted.isFeBridgeEnabled());
        assertEquals(8_000L, persisted.getMaxFeBridgePerTick());
        assertEquals(1, persisted.getInboundRules().getRuleCount());
        assertEquals(1, persisted.getOutboundRules().getRuleCount());

        // Reconnect the SUBNET_UPLINK gate and verify the active link reuses all saved rules.
        NetworkTopologyService.GateNodeMeta reconnectedGate = new NetworkTopologyService.GateNodeMeta(
                gateId, gateCablePos, GateMode.SUBNET_UPLINK, 0,
                List.of(), false, 0L, Direction.EAST, GateConfigComponent.FILTER_MODE_WHITELIST
        );
        topo.upsertGate(reconnectedGate);
        RouterLink reattached = topo.syncSubnetUplink(reconnectedGate, mainNet);
        assertNotNull(reattached);
        assertEquals(reattached, mainNet.getState().getRouterLink(routerModuleId));
        assertTrue(reattached.isFeBridgeEnabled());
        assertEquals(8_000L, reattached.getMaxFeBridgePerTick());
        assertEquals(RouterPermission.MODE_WHITELIST, reattached.getInboundRules().getMode());
        assertEquals((byte) (RouterPermission.VISIBLE | RouterPermission.TRANSFER),
                reattached.getInboundRules().evaluatePermissions(goldKey));
        assertEquals(RouterPermission.MODE_BLACKLIST, reattached.getOutboundRules().getMode());
        assertFalse(reattached.getOutboundRules().isCraftingAllowed(goldKey));
        assertTrue(reattached.getOutboundRules().isVisible(goldKey));
    }
}
