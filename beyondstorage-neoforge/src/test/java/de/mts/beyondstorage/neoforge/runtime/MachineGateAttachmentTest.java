package de.mts.beyondstorage.neoforge.runtime;

import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.neoforge.block.GateMode;
import de.mts.beyondstorage.neoforge.block.MachineGateStatus;
import de.mts.beyondstorage.neoforge.blockentity.CableRenderState;
import de.mts.beyondstorage.neoforge.blockentity.MachineGateAttachment;
import de.mts.beyondstorage.neoforge.component.GateConfigComponent;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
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
 * Headless, FML-free JUnit 5 tests for multi-bus {@code machine_gate} attachments,
 * Switch-Port accounting, clamp-face split/merge, config preservation, and immediate status calculation.
 */
class MachineGateAttachmentTest {
    private static NodePos np(int x, int y, int z) {
        return NodePos.of("minecraft:overworld", x, y, z);
    }

    private static final class MultiGateGraph implements TopologyGraphAccess {
        final Set<NodePos> cables = new HashSet<>();
        final Map<NodePos, Direction> racks = new HashMap<>();
        final Map<NodePos, EnumSet<Direction>> busSides = new HashMap<>();

        void addRack(NodePos pos, Direction facing) {
            this.racks.put(pos, facing);
        }

        void addCable(NodePos pos) {
            this.cables.add(pos);
        }

        void setBus(NodePos pos, Direction side, boolean attached) {
            if (attached) {
                this.busSides.computeIfAbsent(pos, k -> EnumSet.noneOf(Direction.class)).add(side);
            } else {
                EnumSet<Direction> set = this.busSides.get(pos);
                if (set != null) {
                    set.remove(side);
                    if (set.isEmpty()) {
                        this.busSides.remove(pos);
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
            EnumSet<Direction> set = this.busSides.get(pos);
            return set != null && set.contains(side);
        }
    }

    @Test
    void multipleBusesOnSingleCableCountOneSwitchPortEachAndDetachIndividually() {
        MultiGateGraph graph = new MultiGateGraph();
        NetworkTopologyService topo = new NetworkTopologyService();

        NodePos rackPos = np(0, 64, 0);
        NodePos cablePos = np(1, 64, 0);

        RackState rack = new RackState(topo.allocateRackId());
        rack.place(0, RackModuleSpec.networkSwitch(topo.allocateModuleId(), 1, 8, 64, 10, 20, 50));
        graph.addRack(rackPos, Direction.NORTH);
        graph.addCable(cablePos);

        ManagedNetwork net = topo.onNodePlaced(rackPos, true, rack, graph);
        assertNotNull(net);
        assertEquals(net.getNetworkId(), topo.onNodePlaced(cablePos, false, null, graph).getNetworkId());

        // Attach gates on all 5 non-rack sides of the same cable node (WEST connects to rackPos).
        long[] ids = new long[6];
        for (Direction dir : Direction.values()) {
            if (dir == Direction.WEST) {
                continue;
            }
            long gateId = topo.allocateGateId();
            ids[dir.get3DDataValue()] = gateId;
            graph.setBus(cablePos, dir, true);
            NetworkTopologyService.GateNodeMeta meta = new NetworkTopologyService.GateNodeMeta(
                    gateId, cablePos, GateMode.IMPORTER, dir.get3DDataValue(),
                    List.of(), false, 0L, dir, GateConfigComponent.FILTER_MODE_WHITELIST
            );
            topo.onGateAttached(meta, graph);
        }

        assertEquals(5, topo.getGatesAt(cablePos).size());
        assertEquals(5, topo.getAllGates().size());
        assertEquals(5, net.getState().getGateCount());
        assertEquals(5, net.getState().getTotalPortsUsed());

        // Re-upserting the same side replaces cleanly without leaking the previous gateId or inflating port count.
        long replacementId = topo.allocateGateId();
        topo.upsertGate(new NetworkTopologyService.GateNodeMeta(
                replacementId, cablePos, GateMode.EXPORTER, 15,
                List.of("minecraft:iron_ingot"), false, 0L, Direction.NORTH, GateConfigComponent.FILTER_MODE_BLACKLIST
        ));
        assertEquals(5, topo.getGatesAt(cablePos).size());
        assertEquals(5, topo.getAllGates().size());
        assertEquals(5, net.getState().getGateCount());
        assertNull(topo.getGateMetaById(ids[Direction.NORTH.get3DDataValue()]));
        assertNotNull(topo.getGateMetaById(replacementId));
        assertEquals(GateMode.EXPORTER, topo.getGateMetaAt(cablePos, Direction.NORTH).mode());

        // Detach only EAST bus: cable remains in network with 4 remaining buses.
        graph.setBus(cablePos, Direction.EAST, false);
        topo.onGateDetached(cablePos, Direction.EAST, graph);

        assertEquals(4, topo.getGatesAt(cablePos).size());
        assertEquals(4, net.getState().getGateCount());
        assertNull(topo.getGateMetaAt(cablePos, Direction.EAST));
        assertNotNull(topo.getGateMetaAt(cablePos, Direction.NORTH));
        assertNotNull(topo.getNetworkAt(cablePos));

        // Attaching a bus on WEST (rack-facing side) isolates the cable from the rack as a rackless island.
        long westGateId = topo.allocateGateId();
        graph.setBus(cablePos, Direction.WEST, true);
        topo.onGateAttached(new NetworkTopologyService.GateNodeMeta(
                westGateId, cablePos, GateMode.IMPORTER, 0,
                List.of(), false, 0L, Direction.WEST, GateConfigComponent.FILTER_MODE_WHITELIST
        ), graph);
        assertNull(topo.getNetworkAt(cablePos));
        assertEquals(0, net.getState().getGateCount());

        // Detaching WEST allows BFS reconnection of the cable and its remaining 4 buses to rackPos.
        graph.setBus(cablePos, Direction.WEST, false);
        topo.onGateDetached(cablePos, Direction.WEST, graph);
        assertNotNull(topo.getNetworkAt(cablePos));
        assertEquals(4, net.getState().getGateCount());

        // Removing the cable removes all remaining 4 gates cleanly.
        graph.cables.remove(cablePos);
        topo.onNodeRemoved(cablePos, graph);
        assertEquals(0, topo.getGatesAt(cablePos).size());
        assertEquals(0, topo.getAllGates().size());
        assertEquals(0, net.getState().getGateCount());
    }

    @Test
    void cableBusClampFaceSplitsOnAttachAndMergesOnDetach() {
        MultiGateGraph graph = new MultiGateGraph();
        NetworkTopologyService topo = new NetworkTopologyService();

        NodePos rackA = np(0, 64, 0);
        NodePos bridgeCable = np(1, 64, 0);
        NodePos rackB = np(2, 64, 0);

        RackState rsA = new RackState(topo.allocateRackId());
        rsA.place(0, RackModuleSpec.networkSwitch(topo.allocateModuleId(), 1, 8, 64, 10, 20, 50));
        RackState rsB = new RackState(topo.allocateRackId());
        rsB.place(0, RackModuleSpec.networkSwitch(topo.allocateModuleId(), 1, 8, 64, 10, 20, 50));

        graph.addRack(rackA, Direction.NORTH);
        graph.addCable(bridgeCable);
        graph.addRack(rackB, Direction.NORTH);

        topo.onNodePlaced(rackA, true, rsA, graph);
        topo.onNodePlaced(bridgeCable, false, null, graph);
        topo.onNodePlaced(rackB, true, rsB, graph);
        assertEquals(1, topo.getAllNetworks().size());
        assertEquals(topo.getNetworkAt(rackA).getNetworkId(), topo.getNetworkAt(rackB).getNetworkId());

        // Attach a bus on bridgeCable facing EAST (toward rackB): isolates rackB and splits into 2 networks.
        long gateId = topo.allocateGateId();
        graph.setBus(bridgeCable, Direction.EAST, true);
        topo.onGateAttached(new NetworkTopologyService.GateNodeMeta(
                gateId, bridgeCable, GateMode.SUBNET_UPLINK, 0,
                List.of(), false, 0L, Direction.EAST, GateConfigComponent.FILTER_MODE_WHITELIST
        ), graph);

        assertEquals(2, topo.getAllNetworks().size());
        assertNotEquals(topo.getNetworkAt(rackA).getNetworkId(), topo.getNetworkAt(rackB).getNetworkId());
        assertEquals(topo.getNetworkAt(rackA).getNetworkId(), topo.getNetworkAt(bridgeCable).getNetworkId());

        // Detach only that EAST bus: clamp face opens and both networks merge back into 1.
        graph.setBus(bridgeCable, Direction.EAST, false);
        topo.onGateDetached(bridgeCable, Direction.EAST, graph);

        assertEquals(1, topo.getAllNetworks().size());
        assertEquals(topo.getNetworkAt(rackA).getNetworkId(), topo.getNetworkAt(rackB).getNetworkId());
    }

    @Test
    void gateConfigComponentRoundTripAndPackedRenderStatePreserved() {
        Identifier iron = Identifier.fromNamespaceAndPath("minecraft", "iron_ingot");
        Identifier water = Identifier.fromNamespaceAndPath("minecraft", "water");
        GateConfigComponent original = new GateConfigComponent(
                GateMode.EXPORTER,
                42,
                List.of(iron, water),
                GateConfigComponent.FILTER_MODE_BLACKLIST
        );

        MachineGateAttachment att = new MachineGateAttachment(Direction.WEST);
        assertFalse(att.hasNonDefaultConfig());
        att.applyGateConfigComponent(original);
        assertTrue(att.hasNonDefaultConfig());

        GateConfigComponent exported = att.toGateConfigComponent();
        assertEquals(original, exported);
        assertEquals(Direction.WEST, att.getFacing());
        assertEquals((byte) Direction.WEST.get3DDataValue(), att.getSideIndex());

        int packedModes = CableRenderState.pack2Bit(0, Direction.WEST, att.getMode());
        int packedStatuses = CableRenderState.pack2Bit(0, Direction.WEST, MachineGateStatus.ACTIVE.code());
        CableRenderState state = new CableRenderState((byte) 2, 1 << Direction.WEST.get3DDataValue(), packedModes, packedStatuses);
        assertTrue(state.hasAttachment(Direction.WEST));
        assertFalse(state.hasAttachment(Direction.EAST));
        assertEquals(GateMode.EXPORTER, state.busMode(Direction.WEST));
        assertEquals(MachineGateStatus.ACTIVE.code(), state.busStatus(Direction.WEST));
    }

    @Test
    void computeExpectedStatusUpdatesImmediatelyForExporterWhitelistVsBlacklist() {
        Identifier iron = Identifier.fromNamespaceAndPath("minecraft", "iron_ingot");

        // Disconnected / unpowered / port deficit override mode rules.
        assertEquals(MachineGateStatus.OFFLINE, MachineGateAttachment.computeExpectedStatus(
                false, true, false, true, GateMode.IMPORTER, GateConfigComponent.FILTER_MODE_WHITELIST, List.of()
        ));
        assertEquals(MachineGateStatus.OFFLINE, MachineGateAttachment.computeExpectedStatus(
                true, false, false, true, GateMode.IMPORTER, GateConfigComponent.FILTER_MODE_WHITELIST, List.of()
        ));
        assertEquals(MachineGateStatus.NO_PORT, MachineGateAttachment.computeExpectedStatus(
                true, true, true, true, GateMode.IMPORTER, GateConfigComponent.FILTER_MODE_WHITELIST, List.of()
        ));

        // EXPORTER + WHITELIST empty -> PAUSED
        assertEquals(MachineGateStatus.PAUSED, MachineGateAttachment.computeExpectedStatus(
                true, true, false, true, GateMode.EXPORTER, GateConfigComponent.FILTER_MODE_WHITELIST, List.of()
        ));

        // Switching to EXPORTER + BLACKLIST empty -> immediately ACTIVE (Export-All drain mode)
        assertEquals(MachineGateStatus.ACTIVE, MachineGateAttachment.computeExpectedStatus(
                true, true, false, true, GateMode.EXPORTER, GateConfigComponent.FILTER_MODE_BLACKLIST, List.of()
        ));

        // EXPORTER + WHITELIST non-empty -> ACTIVE
        assertEquals(MachineGateStatus.ACTIVE, MachineGateAttachment.computeExpectedStatus(
                true, true, false, true, GateMode.EXPORTER, GateConfigComponent.FILTER_MODE_WHITELIST, List.of(iron)
        ));

        // Target capability missing -> PAUSED
        assertEquals(MachineGateStatus.PAUSED, MachineGateAttachment.computeExpectedStatus(
                true, true, false, false, GateMode.IMPORTER, GateConfigComponent.FILTER_MODE_WHITELIST, List.of()
        ));

        // IMPORTER + empty WHITELIST + target ready -> ACTIVE
        assertEquals(MachineGateStatus.ACTIVE, MachineGateAttachment.computeExpectedStatus(
                true, true, false, true, GateMode.IMPORTER, GateConfigComponent.FILTER_MODE_WHITELIST, List.of()
        ));
    }
}
