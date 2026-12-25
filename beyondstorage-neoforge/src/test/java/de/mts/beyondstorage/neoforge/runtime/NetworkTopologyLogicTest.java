package de.mts.beyondstorage.neoforge.runtime;

import de.mts.beyondstorage.core.rack.CoolingMode;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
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
        final Map<NodePos, Direction> gates = new HashMap<>();
        final Set<NodePos> towers = new HashSet<>();

        void addRack(NodePos pos, Direction facing) {
            this.racks.put(pos, facing);
        }

        void addCable(NodePos pos) {
            this.cables.add(pos);
        }

        void addGate(NodePos pos, Direction facing) {
            this.gates.put(pos, facing);
        }

        void removeNode(NodePos pos) {
            this.cables.remove(pos);
            this.racks.remove(pos);
            this.gates.remove(pos);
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
            return this.cables.contains(pos) || this.racks.containsKey(pos) || this.gates.containsKey(pos);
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
        public @Nullable Direction getGateFacing(NodePos pos) {
            return this.gates.get(pos);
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

        // Attach cooling tower to rack 1 rear face -> detaches rackless backCable (purged, no empty network!)
        graph.setTower(rackPos1, true);
        topo.onCoolingTowerChanged(rackPos1, true, graph);
        assertNotNull(topo.getNetworkAt(rackPos1));
        assertNull(topo.getNetworkAt(backCable));

        // Detach cooling tower -> re-absorbs backCable into rack 1's network!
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

    @Test
    void onRackRemovedTriggersAnchorFailoverHostCallbackSplitAndSavedDataCleanup() {
        InMemoryGraph graph = new InMemoryGraph();
        NetworkTopologyService topo = new NetworkTopologyService();

        Map<NodePos, Boolean> hostFlags = new HashMap<>();
        topo.setRackBindingCallback((pos, rackId, netId, anchorHost) -> {
            if (netId == 0L) {
                hostFlags.remove(pos);
            } else {
                hostFlags.put(pos, anchorHost);
            }
        });

        long itemKey = ResourceKey.pack(ResourceKind.ITEM, 9L);
        StoragePartition p1 = new StoragePartition(42L, ResourceKind.ITEM, 4_000L, 1, 2);
        p1.insert(itemKey, 512L, false);
        topo.registerPartition(p1);

        // Topology: Rack2 (west) - Cable - Rack1 (HOST, center) - Rack3 (east)
        NodePos rackPos2 = np(-2, 64, 0);
        NodePos cablePos = np(-1, 64, 0);
        NodePos rackPos1 = np(0, 64, 0);
        NodePos rackPos3 = np(1, 64, 0);

        RackState r1 = new RackState(topo.allocateRackId());
        r1.place(0, RackModuleSpec.server(topo.allocateModuleId(), ServerFrontVariant.STORAGE, 1, 1, 10, 20, 40, 42L));
        RackState r2 = new RackState(topo.allocateRackId());
        RackState r3 = new RackState(topo.allocateRackId());

        graph.addRack(rackPos1, Direction.NORTH);
        ManagedNetwork net = topo.onNodePlaced(rackPos1, true, r1, graph);
        long originalNetId = net.getNetworkId();

        graph.addCable(cablePos);
        topo.onNodePlaced(cablePos, false, null, graph);
        graph.addRack(rackPos2, Direction.NORTH);
        topo.onNodePlaced(rackPos2, true, r2, graph);
        graph.addRack(rackPos3, Direction.NORTH);
        topo.onNodePlaced(rackPos3, true, r3, graph);

        assertEquals(3, net.getState().getRackCount());
        assertEquals(r1.getRackId(), net.getState().getAnchorRackId());
        assertTrue(hostFlags.get(rackPos1));
        assertFalse(hostFlags.get(rackPos2));
        assertFalse(hostFlags.get(rackPos3));
        assertTrue(topo.isPartitionAssignedToAnyRack(42L));

        // Remove HOST Rack1 (simulate both preRemoveSideEffects and affectNeighborsAfterRemoval calling onRackRemoved)
        graph.removeNode(rackPos1);
        topo.onRackRemoved(rackPos1, graph);
        topo.onRackRemoved(rackPos1, graph); // idempotent second call

        // Rack1 is completely gone from topology and saved-data export (0 ghost racks)
        assertNull(topo.getNetworkAt(rackPos1));
        assertNull(topo.getRackIdAt(rackPos1));
        assertNull(hostFlags.get(rackPos1));
        assertFalse(topo.isPartitionAssignedToAnyRack(42L));
        assertEquals(512L, topo.getPartition(42L).getAmount(itemKey));

        // Rack2 and Rack3 split into 2 independent networks, each with its own promoted HOST anchor
        ManagedNetwork net2 = topo.getNetworkAt(rackPos2);
        ManagedNetwork net3 = topo.getNetworkAt(rackPos3);
        assertNotNull(net2);
        assertNotNull(net3);
        assertNotEquals(net2.getNetworkId(), net3.getNetworkId());
        assertTrue(net2.getNetworkId() == originalNetId || net3.getNetworkId() == originalNetId);
        assertEquals(1, net2.getState().getRackCount());
        assertEquals(1, net3.getState().getRackCount());
        assertEquals(r2.getRackId(), net2.getState().getAnchorRackId());
        assertEquals(r3.getRackId(), net3.getState().getAnchorRackId());
        assertTrue(hostFlags.get(rackPos2));
        assertTrue(hostFlags.get(rackPos3));
    }

    @Test
    void injectFeChargesUpsDirectlyAndSetFeRateSustainsCoolingTowerAcrossBatches() {
        InMemoryGraph graph = new InMemoryGraph();
        NetworkTopologyService topo = new NetworkTopologyService();

        long coolantKey = ResourceKey.pack(ResourceKind.FLUID, 99L);
        topo.setDielectricCoolantKey(coolantKey);
        StoragePartition fluidPart = new StoragePartition(77L, ResourceKind.FLUID, 16_000L, 1, 3);
        fluidPart.insert(coolantKey, 1_000L, false);
        topo.registerPartition(fluidPart);

        NodePos rackPos = np(0, 64, 0);
        RackState rack = new RackState(topo.allocateRackId());
        rack.setHasCoolingTower(true);
        rack.setCoolantModeRequested(true);
        rack.place(0, RackModuleSpec.server(topo.allocateModuleId(), ServerFrontVariant.STORAGE, 2, 1, 20, 40, 100, 77L));
        // power_module_2u: 2,000,000 FE cap, 4,000 FE/t IO
        rack.place(2, RackModuleSpec.power(topo.allocateModuleId(), 2, 2_000_000L, 4_000L, 10, 20));
        graph.addRack(rackPos, Direction.NORTH);
        ManagedNetwork managed = topo.onNodePlaced(rackPos, true, rack, graph);

        // Direct UPS charge bypasses the 4,000 FE/t IO cap immediately
        long charged = managed.injectFeAndChargeUps(1_500_000L);
        assertEquals(1_500_000L, charged);
        assertEquals(1_500_000L, managed.getState().getPowerGrid().getStoredFe());
        assertEquals(1_500_000L, managed.getCachedStoredFe());
        assertEquals(1_500_000L, managed.harvestPendingExternalFe());

        // Constant debug FE rate sustains CoolingMode.FLUID across multiple 20-tick batches (demand = 100 + 160 = 260 FE/t)
        managed.setDebugFeRatePerTick(500L);
        for (long t = 0L; t <= 40L; t++) {
            long fe = managed.harvestTotalExternalFeForTick();
            assertEquals(500L, fe);
            managed.getState().tick(fe, t);
        }
        assertTrue(managed.getState().getPowerGrid().isPowered());
        assertEquals(CoolingMode.FLUID, rack.getActiveCoolingMode());
        // Batches at t=0, t=20, t=40 -> 3 * 200 mB = 600 mB consumed, 400 mB remaining
        assertEquals(400L, managed.getState().getStoragePool().getAmount(coolantKey));

        // Disabling debug FE rate stops external feed cleanly
        managed.setDebugFeRatePerTick(0L);
        assertEquals(0L, managed.harvestTotalExternalFeForTick());
        long storedBefore = managed.getState().getPowerGrid().getStoredFe();
        managed.getState().tick(0L, 41L);
        assertTrue(managed.getState().getPowerGrid().getStoredFe() < storedBefore);
        assertTrue(managed.getState().getPowerGrid().isPowered()); // UPS seamlessly takes over
    }

    @Test
    void racklessCableIslandsArePurgedAndBfsAttachesPreplacedPeripheralsWhenRackConnects() {
        InMemoryGraph graph = new InMemoryGraph();
        NetworkTopologyService topo = new NetworkTopologyService();

        NodePos c1 = np(0, 64, 0);
        NodePos c2 = np(1, 64, 0);
        NodePos c3 = np(2, 64, 0);
        NodePos apPos = np(0, 65, 0);
        NodePos extPos = np(1, 65, 0);
        NodePos gatePos = np(2, 65, 0);

        graph.addCable(c1);
        graph.addCable(c2);
        graph.addCable(c3);
        graph.addCable(apPos);
        graph.addCable(extPos);
        graph.addGate(gatePos, Direction.NORTH);

        assertNull(topo.onNodePlaced(c1, false, null, graph));
        assertNull(topo.onNodePlaced(c2, false, null, graph));
        assertNull(topo.onNodePlaced(c3, false, null, graph));
        topo.upsertAccessPoint(apPos, 16, 360);
        assertNull(topo.onNodePlaced(apPos, false, null, graph));
        topo.getOrCreateExtractor(extPos, 0L);
        assertNull(topo.onNodePlaced(extPos, false, null, graph));
        topo.upsertGate(new NetworkTopologyService.GateNodeMeta(
                topo.allocateGateId(), gatePos, de.mts.beyondstorage.neoforge.block.GateMode.IMPORTER,
                0, java.util.List.of(), false, 0L, Direction.NORTH
        ));
        assertNull(topo.onNodePlaced(gatePos, false, null, graph));

        // Zero active networks exist while no rack is connected
        assertTrue(topo.getAllNetworks().isEmpty());
        assertEquals(0L, topo.getAccessPointRegistry().getAt(apPos).networkId());

        // Connecting a single rack captures the entire pre-placed chain + peripherals via BFS
        NodePos rackPos = np(3, 64, 0);
        RackState rack = new RackState(topo.allocateRackId());
        rack.place(0, RackModuleSpec.networkSwitch(topo.allocateModuleId(), 1, 8, 64, 10, 20, 50));
        graph.addRack(rackPos, Direction.NORTH);
        ManagedNetwork net = topo.onNodePlaced(rackPos, true, rack, graph);
        assertNotNull(net);
        assertEquals(1, topo.getAllNetworks().size());
        assertEquals(1, net.getState().getGateCount());
        assertEquals(1, net.getState().getAccessPointCount());
        assertEquals(1, net.getState().getExtractorCount());
        assertEquals(360, net.getState().getExternalAccessPointFePerTick());
        assertTrue(topo.getAccessPointRegistry().querySignal(
                net.getNetworkId(), "minecraft:overworld", 0, 0).isConnected());

        // Removing the only rack purges the entire rackless cable/peripheral island
        graph.removeNode(rackPos);
        topo.onRackRemoved(rackPos, graph);
        assertTrue(topo.getAllNetworks().isEmpty());
        assertEquals(0L, topo.getAccessPointRegistry().getAt(apPos).networkId());
    }

    @Test
    void machineGateFrontClampFaceDoesNotMergeSubnetRackAndCreatesCycleSafeRouterLink() {
        InMemoryGraph graph = new InMemoryGraph();
        NetworkTopologyService topo = new NetworkTopologyService();

        // Main network: RackA (0,64,0) - Gate (1,64,0) facing EAST -> Subnet: RackB (2,64,0) with ROUTER
        NodePos rackAPos = np(0, 64, 0);
        NodePos gatePos = np(1, 64, 0);
        NodePos rackBPos = np(2, 64, 0);

        RackState rackA = new RackState(topo.allocateRackId());
        rackA.place(0, RackModuleSpec.networkSwitch(topo.allocateModuleId(), 1, 8, 64, 10, 20, 50));
        rackA.place(1, RackModuleSpec.router(topo.allocateModuleId(), 1, 1, 5, 10, 20));
        graph.addRack(rackAPos, Direction.NORTH);
        ManagedNetwork mainNet = topo.onNodePlaced(rackAPos, true, rackA, graph);

        RackState rackB = new RackState(topo.allocateRackId());
        rackB.place(0, RackModuleSpec.networkSwitch(topo.allocateModuleId(), 1, 8, 64, 10, 20, 50));
        rackB.place(1, RackModuleSpec.router(topo.allocateModuleId(), 1, 1, 5, 10, 20));
        graph.addRack(rackBPos, Direction.NORTH);
        ManagedNetwork subNet = topo.onNodePlaced(rackBPos, true, rackB, graph);
        assertNotEquals(mainNet.getNetworkId(), subNet.getNetworkId());

        graph.addGate(gatePos, Direction.EAST);
        long gateId = topo.allocateGateId();
        NetworkTopologyService.GateNodeMeta mainToSubGate = new NetworkTopologyService.GateNodeMeta(
                gateId, gatePos, de.mts.beyondstorage.neoforge.block.GateMode.SUBNET_UPLINK,
                10, java.util.List.of(), true, 500L, Direction.EAST
        );
        topo.upsertGate(mainToSubGate);
        ManagedNetwork gateNet = topo.onNodePlaced(gatePos, false, null, graph);
        assertNotNull(gateNet);
        assertEquals(mainNet.getNetworkId(), gateNet.getNetworkId());
        // Gate front clamp face MUST NOT merge mainNet and subNet!
        assertNotEquals(topo.getNetworkAt(rackAPos).getNetworkId(), topo.getNetworkAt(rackBPos).getNetworkId());

        var link = topo.syncSubnetUplink(mainToSubGate, mainNet);
        assertNotNull(link);
        assertEquals(subNet.getNetworkId(), link.getSubNetworkId());
        assertTrue(link.isFeBridgeEnabled());
        assertEquals(500L, link.getMaxFeBridgePerTick());

        // Attempting a reverse link back into mainNet must be blocked by RouterCycleGuard
        NodePos reverseGatePos = np(3, 64, 0);
        NetworkTopologyService.GateNodeMeta reverseMeta = new NetworkTopologyService.GateNodeMeta(
                topo.allocateGateId(), reverseGatePos, de.mts.beyondstorage.neoforge.block.GateMode.SUBNET_UPLINK,
                0, java.util.List.of(), false, 0L, Direction.WEST
        );
        // Simulate direct target lookup pointing at mainNet via a gate at (1,64,0) facing WEST
        NetworkTopologyService.GateNodeMeta cycleAttempt = new NetworkTopologyService.GateNodeMeta(
                topo.allocateGateId(), np(1, 64, 0), de.mts.beyondstorage.neoforge.block.GateMode.SUBNET_UPLINK,
                0, java.util.List.of(), false, 0L, Direction.WEST
        );
        assertNull(topo.syncSubnetUplink(cycleAttempt, subNet));
        assertNotNull(reverseMeta);
    }
}
