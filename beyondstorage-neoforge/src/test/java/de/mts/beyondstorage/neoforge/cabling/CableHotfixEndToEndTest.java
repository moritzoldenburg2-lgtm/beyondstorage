package de.mts.beyondstorage.neoforge.cabling;

import com.sun.management.ThreadMXBean;
import de.mts.beyondstorage.core.cabling.CableBundleNode;
import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.TrayStrand;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.rack.CoolingMode;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.neoforge.block.ActiveCoolingTowerBlock;
import de.mts.beyondstorage.neoforge.runtime.ManagedNetwork;
import de.mts.beyondstorage.neoforge.runtime.NetworkTopologyService;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import de.mts.beyondstorage.neoforge.runtime.TopologyGraphAccess;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Strictly FML-free end-to-end verification of HOTFIX-01:
 * <ul>
 *     <li>Review setup: Left Rack (Creative Power 8U) <-> Cable Tray (230V + Cat 7) <-> Right Rack (Switch) + ActiveCoolingTower.</li>
 *     <li>Independent removal of data cable (splits network, keeps power) vs power cable (drops power &amp; tower, keeps network).</li>
 *     <li>Standalone &amp; hybrid Standalone <-> Tray <-> Standalone paths with strict domain/lane isolation.</li>
 *     <li>Zero-allocation steady-state gate on {@link CablePowerNetworkManager#tick()}.</li>
 * </ul>
 */
class CableHotfixEndToEndTest {
    private static final String DIM = "minecraft:overworld";

    private static NodePos p(int x, int y, int z) {
        return new NodePos(DIM, x, y, z);
    }

    private static final class InMemoryWorld implements TopologyGraphAccess, CableConductorGraphAccess {
        final Set<NodePos> racks = new HashSet<>();
        final Map<NodePos, Direction> rackFacings = new HashMap<>();
        final Map<NodePos, NodePos> towerToRack = new HashMap<>();
        final Map<NodePos, CableBundleNode> trays = new HashMap<>();
        final Map<NodePos, Short> standaloneCables = new HashMap<>();

        void addRack(NodePos pos, Direction facing) {
            this.racks.add(pos);
            this.rackFacings.put(pos, facing);
        }

        void addCoolingTower(NodePos towerPos, NodePos rackPos) {
            this.towerToRack.put(towerPos, rackPos);
        }

        CableBundleNode addTray(NodePos pos) {
            CableBundleNode b = new CableBundleNode();
            this.trays.put(pos, b);
            return b;
        }

        void setStandalone(NodePos pos, short paletteId) {
            this.standaloneCables.put(pos, paletteId);
        }

        Set<NodePos> allConductors() {
            Set<NodePos> all = new LinkedHashSet<>();
            all.addAll(this.trays.keySet());
            all.addAll(this.standaloneCables.keySet());
            return all;
        }

        @Override
        public boolean isNetworkNode(NodePos pos) {
            return this.racks.contains(pos);
        }

        @Override
        public boolean isServerRack(NodePos pos) {
            return this.racks.contains(pos);
        }

        @Override
        public @Nullable Direction getRackFacing(NodePos pos) {
            return this.rackFacings.get(pos);
        }

        @Override
        public boolean rackHasCoolingTower(NodePos pos) {
            return this.towerToRack.containsValue(pos);
        }

        @Override
        public void forEachBridgedNetworkNeighbor(NodePos pos, Consumer<NodePos> consumer) {
            CableNetworkBridgeTracer.traceBridgedNetworkNeighbors(pos, this, this, consumer);
        }

        @Override
        public @Nullable CableBundleNode getTrayBundleAt(NodePos pos) {
            return this.trays.get(pos);
        }

        @Override
        public short getStandaloneCablePaletteAt(NodePos pos) {
            return this.standaloneCables.getOrDefault(pos, CablePalette.EMPTY_PALETTE_ID);
        }

        @Override
        public @Nullable NodePos getCoolingTowerCoupledRackPos(NodePos towerPos) {
            return this.towerToRack.get(towerPos);
        }
    }

    @Test
    void trayBridgeMergesNetworkAndPowersRemoteRackAndActiveCoolingTowerWithIndependentFailures() {
        InMemoryWorld world = new InMemoryWorld();
        NetworkTopologyService topo = new NetworkTopologyService();
        CablePowerNetworkManager powerMgr = new CablePowerNetworkManager();

        // Exact review setup:
        // Left Rack at (0,0,0) with Creative Power 8U
        // Tray bridge at (1,0,0) and (2,0,0) carrying lane 0 = power_cable_230v, lane 1 = cat_7_25g
        // Right Rack at (3,0,0) with Access Switch (200 FE/t) + ActiveCoolingTower behind it at (3,0,1)
        // Power lane continues across tray (3,0,1)? Wait: dock power into Right Tower via (2,0,1) tray!
        NodePos leftRackPos = p(0, 0, 0);
        NodePos tray1Pos = p(1, 0, 0);
        NodePos tray2Pos = p(2, 0, 0);
        NodePos trayTowerPos = p(2, 0, 1);
        NodePos rightRackPos = p(3, 0, 0);
        NodePos towerPos = p(3, 0, 1);

        world.addRack(leftRackPos, Direction.NORTH);
        world.addRack(rightRackPos, Direction.NORTH);
        world.addCoolingTower(towerPos, rightRackPos);

        RackState leftRack = new RackState(topo.allocateRackId());
        leftRack.place(0, RackModuleSpec.creativePower(topo.allocateModuleId(), 8));

        RackState rightRack = new RackState(topo.allocateRackId());
        rightRack.place(0, RackModuleSpec.networkSwitch(topo.allocateModuleId(), 1, 24, 1_000_000, 10, 40, 200));
        rightRack.setCoolingTowerProfile(true, false,
                ActiveCoolingTowerBlock.ACTIVE_AIR_COOLING_HU,
                ActiveCoolingTowerBlock.ACTIVE_FLUID_COOLING_HU,
                ActiveCoolingTowerBlock.ACTIVE_COOLANT_BATCH_MB,
                ActiveCoolingTowerBlock.ACTIVE_FE_PER_TICK);

        CableBundleNode t1 = world.addTray(tray1Pos);
        CableBundleNode t2 = world.addTray(tray2Pos);
        CableBundleNode tTower = world.addTray(trayTowerPos);

        // Install power_cable_230v on lane 0: LeftRack <-WEST- t1 -EAST-> t2 -EAST-> RightRack AND t2 -SOUTH-> tTower -EAST-> Tower
        t1.placeStrand(0, CablePalette.POWER_CABLE_230V);
        t1.getStrand(0).setLink(TrayStrand.DIR_WEST, TrayStrand.EXTERNAL_EXIT);
        t1.getStrand(0).setLink(TrayStrand.DIR_EAST, (byte) 0);

        t2.placeStrand(0, CablePalette.POWER_CABLE_230V);
        t2.getStrand(0).setLink(TrayStrand.DIR_WEST, (byte) 0);
        t2.getStrand(0).setLink(TrayStrand.DIR_EAST, TrayStrand.EXTERNAL_EXIT);
        t2.getStrand(0).setLink(TrayStrand.DIR_SOUTH, (byte) 0);

        tTower.placeStrand(0, CablePalette.POWER_CABLE_230V);
        tTower.getStrand(0).setLink(TrayStrand.DIR_NORTH, (byte) 0);
        tTower.getStrand(0).setLink(TrayStrand.DIR_EAST, TrayStrand.EXTERNAL_EXIT);

        // Install cat_7_25g on lane 1: LeftRack <-WEST- t1 -EAST-> t2 -EAST-> RightRack
        t1.placeStrand(1, CablePalette.CAT_7_25G);
        t1.getStrand(1).setLink(TrayStrand.DIR_WEST, TrayStrand.EXTERNAL_EXIT);
        t1.getStrand(1).setLink(TrayStrand.DIR_EAST, (byte) 1);

        t2.placeStrand(1, CablePalette.CAT_7_25G);
        t2.getStrand(1).setLink(TrayStrand.DIR_WEST, (byte) 1);
        t2.getStrand(1).setLink(TrayStrand.DIR_EAST, TrayStrand.EXTERNAL_EXIT);

        topo.onNodePlaced(leftRackPos, true, leftRack, world);
        topo.onNodePlaced(rightRackPos, true, rightRack, world);

        ManagedNetwork netLeft = topo.getNetworkAt(leftRackPos);
        ManagedNetwork netRight = topo.getNetworkAt(rightRackPos);
        assertNotNull(netLeft);
        assertNotNull(netRight);
        assertEquals(netLeft.getNetworkId(), netRight.getNetworkId(),
                "Left and Right racks bridged by cat_7_25g must share the exact same ManagedNetwork ID");

        // Zero ports consumed by cable trays (only switch/rack ports).
        NetworkTopologyService.PortBreakdown ports = topo.computePortBreakdown(netLeft);
        assertEquals(ports.portsUsed(), ports.sumComponents());
        assertEquals(0, ports.gateCount());

        // Rebuild power manager and tick network.
        powerMgr.markDirty();
        powerMgr.rebuildIfDirty(topo, world, world, world.allConductors());
        powerMgr.tick();

        NetworkState mergedState = netLeft.getState();
        mergedState.tick(netLeft.harvestTotalExternalFeForTick(), 1L);
        assertTrue(mergedState.getPowerGrid().isPowered(), "Merged network must be powered by Creative Power 8U");
        assertTrue(mergedState.isRackPowered(rightRack), "Right rack must be POWERED");
        assertTrue(rightRack.isTowerExternallyPowered(), "Right ActiveCoolingTower must be externally powered");
        assertEquals(CoolingMode.AIR, rightRack.getActiveCoolingMode(), "ActiveCoolingTower must run in AIR mode");
        assertTrue(rightRack.getActiveExternalCoolingHu() >= ActiveCoolingTowerBlock.ACTIVE_AIR_COOLING_HU,
                "ActiveCoolingTower must deliver >= 1000 HU active cooling");

        // --- STEP A: Remove ONLY cat_7_25g (lane 1) -> network splits, power stays alive ---
        t1.getStrand(1).clear();
        t2.getStrand(1).clear();
        topo.onConductorBridgeChanged(Set.of(leftRackPos, rightRackPos), world);
        powerMgr.markDirty();
        powerMgr.rebuildIfDirty(topo, world, world, world.allConductors());
        powerMgr.tick();

        netLeft = topo.getNetworkAt(leftRackPos);
        netRight = topo.getNetworkAt(rightRackPos);
        assertNotNull(netLeft);
        assertNotNull(netRight);
        assertNotEquals(netLeft.getNetworkId(), netRight.getNetworkId(),
                "Removing ONLY cat_7_25g must split Left and Right racks into distinct ManagedNetwork IDs");

        netLeft.getState().tick(netLeft.harvestTotalExternalFeForTick(), 2L);
        netRight.getState().tick(netRight.harvestTotalExternalFeForTick(), 2L);
        assertTrue(netRight.getState().isRackPowered(rightRack),
                "Right rack must stay POWERED via power_cable_230v after data cable removal");
        assertTrue(rightRack.getActiveExternalCoolingHu() >= ActiveCoolingTowerBlock.ACTIVE_AIR_COOLING_HU,
                "Right ActiveCoolingTower must stay active via power_cable_230v after data cable removal");

        // --- STEP B: Restore cat_7_25g and remove ONLY power_cable_230v (lane 0) -> network merged, right rack & tower lose power ---
        t1.placeStrand(1, CablePalette.CAT_7_25G);
        t1.getStrand(1).setLink(TrayStrand.DIR_WEST, TrayStrand.EXTERNAL_EXIT);
        t1.getStrand(1).setLink(TrayStrand.DIR_EAST, (byte) 1);
        t2.placeStrand(1, CablePalette.CAT_7_25G);
        t2.getStrand(1).setLink(TrayStrand.DIR_WEST, (byte) 1);
        t2.getStrand(1).setLink(TrayStrand.DIR_EAST, TrayStrand.EXTERNAL_EXIT);

        t1.getStrand(0).clear();
        t2.getStrand(0).clear();
        tTower.getStrand(0).clear();

        topo.onConductorBridgeChanged(Set.of(leftRackPos, rightRackPos), world);
        powerMgr.markDirty();
        powerMgr.rebuildIfDirty(topo, world, world, world.allConductors());
        powerMgr.tick();

        netLeft = topo.getNetworkAt(leftRackPos);
        netRight = topo.getNetworkAt(rightRackPos);
        assertNotNull(netLeft);
        assertNotNull(netRight);
        assertEquals(netLeft.getNetworkId(), netRight.getNetworkId(),
                "Restoring cat_7_25g must keep Left and Right racks in the same ManagedNetwork ID");

        netLeft.getState().tick(netLeft.harvestTotalExternalFeForTick(), 3L);
        assertTrue(netLeft.getState().isRackPowered(leftRack), "Left rack with Creative Power stays powered");
        assertFalse(netLeft.getState().isRackPowered(rightRack),
                "Right rack must lose power when ONLY power_cable_230v is removed");
        assertFalse(rightRack.isTowerExternallyPowered(),
                "Right ActiveCoolingTower must lose external power when power_cable_230v is removed");
        assertEquals(CoolingMode.OFF, rightRack.getActiveCoolingMode(),
                "Right ActiveCoolingTower must drop to CoolingMode.OFF");
        assertEquals(0, rightRack.getActiveExternalCoolingHu(),
                "Right ActiveCoolingTower must report 0 HU when unpowered");
    }

    @Test
    void hybridStandaloneTrayStandalonePathBridgesDataAndPowerWithStrictDomainIsolation() {
        InMemoryWorld world = new InMemoryWorld();
        NetworkTopologyService topo = new NetworkTopologyService();
        CablePowerNetworkManager powerMgr = new CablePowerNetworkManager();

        // Hybrid data path along Z=0:
        // LeftRack (0,0,0) -> Standalone cat_7_25g (1,0,0) -> Tray (2,0,0) lane 0 -> Standalone cat_7_25g (3,0,0) -> RightRack (4,0,0)
        // Separate power path along Z=1 (never touches data path!):
        // LeftRack (0,0,0) -> Standalone 230V (0,0,1) -> (1,0,1) -> Tray (2,0,1) lane 0 -> Standalone 230V (3,0,1) -> (4,0,1) -> RightRack (4,0,0) & Tower (4,0,2)
        NodePos leftRackPos = p(0, 0, 0);
        NodePos rightRackPos = p(4, 0, 0);
        NodePos towerPos = p(4, 0, 2);
        world.addRack(leftRackPos, Direction.NORTH);
        world.addRack(rightRackPos, Direction.NORTH);
        world.addCoolingTower(towerPos, rightRackPos);

        RackState leftRack = new RackState(topo.allocateRackId());
        leftRack.place(0, RackModuleSpec.creativePower(topo.allocateModuleId(), 8));
        RackState rightRack = new RackState(topo.allocateRackId());
        rightRack.place(0, RackModuleSpec.networkSwitch(topo.allocateModuleId(), 1, 24, 1_000_000, 10, 40, 150));
        rightRack.setCoolingTowerProfile(true, false,
                ActiveCoolingTowerBlock.ACTIVE_AIR_COOLING_HU,
                ActiveCoolingTowerBlock.ACTIVE_FLUID_COOLING_HU,
                ActiveCoolingTowerBlock.ACTIVE_COOLANT_BATCH_MB,
                ActiveCoolingTowerBlock.ACTIVE_FE_PER_TICK);

        // Data hybrid chain
        world.setStandalone(p(1, 0, 0), CablePalette.CAT_7_25G.paletteId());
        CableBundleNode dataTray = world.addTray(p(2, 0, 0));
        dataTray.placeStrand(0, CablePalette.CAT_7_25G);
        dataTray.getStrand(0).setLink(TrayStrand.DIR_WEST, TrayStrand.EXTERNAL_EXIT);
        dataTray.getStrand(0).setLink(TrayStrand.DIR_EAST, TrayStrand.EXTERNAL_EXIT);
        world.setStandalone(p(3, 0, 0), CablePalette.CAT_7_25G.paletteId());

        // Power hybrid chain
        world.setStandalone(p(0, 0, 1), CablePalette.POWER_CABLE_230V.paletteId());
        world.setStandalone(p(1, 0, 1), CablePalette.POWER_CABLE_230V.paletteId());
        CableBundleNode powerTray = world.addTray(p(2, 0, 1));
        powerTray.placeStrand(0, CablePalette.POWER_CABLE_230V);
        powerTray.getStrand(0).setLink(TrayStrand.DIR_WEST, TrayStrand.EXTERNAL_EXIT);
        powerTray.getStrand(0).setLink(TrayStrand.DIR_EAST, TrayStrand.EXTERNAL_EXIT);
        world.setStandalone(p(3, 0, 1), CablePalette.POWER_CABLE_230V.paletteId());
        world.setStandalone(p(4, 0, 1), CablePalette.POWER_CABLE_230V.paletteId());

        topo.onNodePlaced(leftRackPos, true, leftRack, world);
        topo.onNodePlaced(rightRackPos, true, rightRack, world);

        assertEquals(topo.getNetworkAt(leftRackPos).getNetworkId(), topo.getNetworkAt(rightRackPos).getNetworkId(),
                "Hybrid Standalone->Tray->Standalone data run must merge networks");

        powerMgr.markDirty();
        powerMgr.rebuildIfDirty(topo, world, world, world.allConductors());
        powerMgr.tick();

        ManagedNetwork net = topo.getNetworkAt(leftRackPos);
        net.getState().tick(net.harvestTotalExternalFeForTick(), 1L);
        assertTrue(net.getState().isRackPowered(rightRack), "Hybrid power path must power Right rack");
        assertTrue(rightRack.isTowerExternallyPowered(), "Hybrid power path must power ActiveCoolingTower");
        assertTrue(rightRack.getActiveExternalCoolingHu() >= ActiveCoolingTowerBlock.ACTIVE_AIR_COOLING_HU);

        // Domain isolation check: removing standalone data cable (1,0,0) splits network despite adjacent 230V cable at (1,0,1)!
        world.standaloneCables.remove(p(1, 0, 0));
        topo.onConductorBridgeChanged(Set.of(leftRackPos, rightRackPos), world);
        assertNotEquals(topo.getNetworkAt(leftRackPos).getNetworkId(), topo.getNetworkAt(rightRackPos).getNetworkId(),
                "Power standalone cable must NEVER bridge logical ManagedNetworks");
    }

    @Test
    void cablePowerManagerTickAllocatesZeroBytesInSteadyState() {
        InMemoryWorld world = new InMemoryWorld();
        NetworkTopologyService topo = new NetworkTopologyService();
        CablePowerNetworkManager powerMgr = new CablePowerNetworkManager();

        NodePos left = p(0, 0, 0);
        NodePos right = p(2, 0, 0);
        NodePos cable = p(1, 0, 0);
        world.addRack(left, Direction.NORTH);
        world.addRack(right, Direction.NORTH);
        world.setStandalone(cable, CablePalette.POWER_CABLE_230V.paletteId());

        RackState leftRack = new RackState(topo.allocateRackId());
        leftRack.place(0, RackModuleSpec.creativePower(topo.allocateModuleId(), 8));
        RackState rightRack = new RackState(topo.allocateRackId());
        rightRack.place(0, RackModuleSpec.networkSwitch(topo.allocateModuleId(), 1, 24, 1_000_000, 10, 40, 200));

        topo.onNodePlaced(left, true, leftRack, world);
        topo.onNodePlaced(right, true, rightRack, world);
        powerMgr.markDirty();
        powerMgr.rebuildIfDirty(topo, world, world, world.allConductors());

        // Warm up JIT thoroughly so one-time runtime compilation settles outside measurement
        for (int r = 0; r < 5; r++) {
            runPowerTicks(powerMgr, 4_000);
        }

        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long prime = bean.getCurrentThreadAllocatedBytes();
        runPowerTicks(powerMgr, 10_000);
        long start = bean.getCurrentThreadAllocatedBytes();
        runPowerTicks(powerMgr, 10_000);
        long end = bean.getCurrentThreadAllocatedBytes();
        long allocated = end - start;
        assertTrue(prime >= 0L);
        assertEquals(0L, allocated, "CablePowerNetworkManager.tick() must allocate 0 Bytes in steady state, got " + allocated);
    }

    private static void runPowerTicks(CablePowerNetworkManager mgr, int count) {
        for (int i = 0; i < count; i++) {
            mgr.tick();
        }
    }
}
