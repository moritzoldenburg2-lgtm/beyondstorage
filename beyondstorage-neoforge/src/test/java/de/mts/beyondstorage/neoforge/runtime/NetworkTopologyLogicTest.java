package de.mts.beyondstorage.neoforge.runtime;

import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkTopologyLogicTest {
    private static NodePos np(int x, int y, int z) {
        return NodePos.of("minecraft:overworld", x, y, z);
    }

    private static final class InMemoryGraph implements TopologyGraphAccess {
        final Set<NodePos> cables = new HashSet<>();
        final Map<NodePos, Direction> racks = new HashMap<>();
        final Set<NodePos> towers = new HashSet<>();

        void addRack(NodePos pos, Direction facing) {
            this.racks.put(pos, facing);
        }

        void addCable(NodePos pos) {
            this.cables.add(pos);
        }

        void removeNode(NodePos pos) {
            this.cables.remove(pos);
            this.racks.remove(pos);
        }

        void setTower(NodePos rackPos, boolean attached) {
            if (attached) {
                this.towers.add(rackPos);
            } else {
                this.towers.remove(rackPos);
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
            return this.towers.contains(pos);
        }
    }

    @Test
    void mergesIntoSmallestNetworkIdAndSplitsOnCableRemoval() {
        InMemoryGraph graph = new InMemoryGraph();
        NetworkTopologyService topo = new NetworkTopologyService();

        long itemKey = ResourceKey.pack(ResourceKind.ITEM, 1L);
        StoragePartition p1 = new StoragePartition(1L, ResourceKind.ITEM, 4_000L, 1, 2);
        p1.insert(itemKey, 100L, false);
        StoragePartition p2 = new StoragePartition(2L, ResourceKind.ITEM, 4_000L, 1, 2);
        p2.insert(itemKey, 250L, false);
        topo.registerPartition(p1);
        topo.registerPartition(p2);

        RackState r1 = new RackState(topo.allocateRackId());
        r1.place(0, RackModuleSpec.server(topo.allocateModuleId(), ServerFrontVariant.STORAGE, 1, 1, 10, 20, 40, 1L));
        r1.place(1, RackModuleSpec.power(topo.allocateModuleId(), 2, 100_000L, 1_000L, 5, 10));
        NodePos rackPos1 = np(0, 64, 0);
        graph.addRack(rackPos1, Direction.NORTH);
        ManagedNetwork net1 = topo.onNodePlaced(rackPos1, true, r1, graph);
        net1.getState().forceRefreshTopology();
        net1.getState().getPowerGrid().setStoredFe(40_000L);

        RackState r2 = new RackState(topo.allocateRackId());
        r2.place(0, RackModuleSpec.server(topo.allocateModuleId(), ServerFrontVariant.STORAGE, 1, 1, 10, 20, 40, 2L));
        r2.place(1, RackModuleSpec.power(topo.allocateModuleId(), 2, 100_000L, 1_000L, 5, 10));
        NodePos rackPos2 = np(2, 64, 0);
        graph.addRack(rackPos2, Direction.NORTH);
        ManagedNetwork net2 = topo.onNodePlaced(rackPos2, true, r2, graph);
        net2.getState().forceRefreshTopology();
        net2.getState().getPowerGrid().setStoredFe(20_000L);

        long smallerId = Math.min(net1.getNetworkId(), net2.getNetworkId());
        long largerId = Math.max(net1.getNetworkId(), net2.getNetworkId());

        // Bridge the two racks with a cable at (1,64,0)
        NodePos bridge = np(1, 64, 0);
        graph.addCable(bridge);
        ManagedNetwork merged = topo.onNodePlaced(bridge, false, null, graph);
        assertEquals(smallerId, merged.getNetworkId());
        assertNull(topo.getNetwork(largerId));
        assertEquals(2, merged.getState().getRackCount());
        assertEquals(1, merged.getState().getRackLinkPorts());
        assertEquals(350L, merged.getState().getStoragePool().getAmount(itemKey));
        assertEquals(60_000L, merged.getState().getPowerGrid().getStoredFe());

        // Remove bridging cable -> clean BFS split with proportional UPS share
        graph.removeNode(bridge);
        topo.onNodeRemoved(bridge, graph);

        ManagedNetwork splitA = topo.getNetworkAt(rackPos1);
        ManagedNetwork splitB = topo.getNetworkAt(rackPos2);
        assertNotNull(splitA);
        assertNotNull(splitB);
        assertNotEquals(splitA.getNetworkId(), splitB.getNetworkId());
        assertEquals(smallerId, splitA.getNetworkId()); // anchor stays on original ID
        assertEquals(100L, splitA.getState().getStoragePool().getAmount(itemKey));
        assertEquals(250L, splitB.getState().getStoragePool().getAmount(itemKey));
        assertEquals(30_000L, splitA.getState().getPowerGrid().getStoredFe());
        assertEquals(30_000L, splitB.getState().getPowerGrid().getStoredFe());
        assertEquals(0, splitA.getState().getRackLinkPorts());
    }

    @Test
    void coolingTowerBlocksBackFaceAndAnchorFailoverPreservesPartitions() {
        InMemoryGraph graph = new InMemoryGraph();
        NetworkTopologyService topo = new NetworkTopologyService();

        long itemKey = ResourceKey.pack(ResourceKind.ITEM, 5L);
        StoragePartition p1 = new StoragePartition(10L, ResourceKind.ITEM, 4_000L, 1, 2);
        p1.insert(itemKey, 777L, false);
        topo.registerPartition(p1);

        // Rack 1 faces NORTH -> rear face is SOUTH (+Z)
        NodePos rackPos1 = np(0, 64, 0);
        RackState r1 = new RackState(topo.allocateRackId());
        r1.place(0, RackModuleSpec.server(topo.allocateModuleId(), ServerFrontVariant.STORAGE, 1, 1, 10, 20, 40, 10L));
        graph.addRack(rackPos1, Direction.NORTH);
        ManagedNetwork net = topo.onNodePlaced(rackPos1, true, r1, graph);
        long r1Id = r1.getRackId();

        // Cable placed directly behind rack at (0,64,1) connects initially
        NodePos backCable = np(0, 64, 1);
        graph.addCable(backCable);
        topo.onNodePlaced(backCable, false, null, graph);
        assertEquals(net.getNetworkId(), topo.getNetworkAt(backCable).getNetworkId());

        // Attach cooling tower to rack 1 rear face -> splits backCable off!
        graph.setTower(rackPos1, true);
        topo.onCoolingTowerChanged(rackPos1, true, graph);
        assertNotEquals(topo.getNetworkAt(rackPos1).getNetworkId(), topo.getNetworkAt(backCable).getNetworkId());

        // Detach cooling tower -> re-merges backCable into rack 1's network!
        graph.setTower(rackPos1, false);
        topo.onCoolingTowerChanged(rackPos1, false, graph);
        assertEquals(topo.getNetworkAt(rackPos1).getNetworkId(), topo.getNetworkAt(backCable).getNetworkId());

        // Attach a second rack on the EAST side of rack 1 and remove anchor rack 1
        NodePos rackPos2 = np(1, 64, 0);
        RackState r2 = new RackState(topo.allocateRackId());
        graph.addRack(rackPos2, Direction.NORTH);
        topo.onNodePlaced(rackPos2, true, r2, graph);
        assertEquals(r1Id, topo.getNetworkAt(rackPos2).getState().getAnchorRackId());

        graph.removeNode(rackPos1);
        topo.onNodeRemoved(rackPos1, graph);

        ManagedNetwork remaining = topo.getNetworkAt(rackPos2);
        assertNotNull(remaining);
        assertEquals(r2.getRackId(), remaining.getState().getAnchorRackId());
        assertEquals(0L, remaining.getState().getStoragePool().getAmount(itemKey));
        // Critical: offloaded partition data survives in globalPartitions even after rack break!
        assertTrue(topo.getPartition(10L) != null);
        assertEquals(777L, topo.getPartition(10L).getAmount(itemKey));
    }
}
