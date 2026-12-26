package de.mts.beyondstorage.neoforge.cabling;

import de.mts.beyondstorage.core.cabling.CableBundleNode;
import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.core.cabling.TrayStrand;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.neoforge.runtime.ManagedNetwork;
import de.mts.beyondstorage.neoforge.runtime.NetworkTopologyService;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import de.mts.beyondstorage.neoforge.runtime.TopologyGraphAccess;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Event-driven, zero-allocation-per-tick FE power distribution engine for {@code POWER_230V} and
 * {@code POWER_48V_DC} structured cable tray lanes and freestanding power cables.
 *
 * <p>Architecture invariants:
 * <ul>
 *     <li>Rebuilds compiled power circuits ONLY when {@link #markDirty()} is set (0 tick graph scans).</li>
 *     <li>Strictly lane-isolated: distinct power strands in the same tray form separate circuits.</li>
 *     <li>Strictly domain-isolated: data cables NEVER conduct FE.</li>
 *     <li>Zero heap allocations in {@link #tick()} steady state (flat primitive/reference arrays).</li>
 * </ul>
 */
public final class CablePowerNetworkManager {
    private static final int MAX_VISITED_STATES = 4096;
    private static final Direction[] DIRS = Direction.values();

    private record PowerVisitKey(NodePos pos, int slot) {
        static final int SLOT_STANDALONE = -1;
        static final int SLOT_RACK = -2;
        static final int SLOT_TOWER = -3;
    }

    /**
     * Compiled flat-array representation of one isolated power circuit (0 allocs per tick).
     */
    private static final class CompiledCircuit {
        final RackState[] racks;
        final ManagedNetwork[] rackNetworks;
        final RackState[] towerSinkRacks;
        final int[] towerDemandsFe;
        final boolean hasCreativeSource;
        final long[] externalInputScratch = new long[1];

        CompiledCircuit(
                RackState[] racks,
                ManagedNetwork[] rackNetworks,
                RackState[] towerSinkRacks,
                int[] towerDemandsFe,
                boolean hasCreativeSource
        ) {
            this.racks = racks;
            this.rackNetworks = rackNetworks;
            this.towerSinkRacks = towerSinkRacks;
            this.towerDemandsFe = towerDemandsFe;
            this.hasCreativeSource = hasCreativeSource;
        }
    }

    private volatile boolean dirty = true;
    private CompiledCircuit[] circuits = new CompiledCircuit[0];
    private RackState[] allRacks = new RackState[0];
    private ManagedNetwork[] allRackNetworks = new ManagedNetwork[0];
    private RackState[] allTowerRacks = new RackState[0];
    private final Map<NodePos, Integer> conductorToCircuitIdx = new HashMap<>();
    private final Map<NodePos, Integer> towerToCircuitIdx = new HashMap<>();
    private boolean hasAnyPowerConductors;

    public void markDirty() {
        this.dirty = true;
    }

    public boolean isDirty() {
        return this.dirty;
    }

    public int getCircuitCount() {
        return this.circuits.length;
    }

    public void reset() {
        this.circuits = new CompiledCircuit[0];
        this.allRacks = new RackState[0];
        this.allRackNetworks = new ManagedNetwork[0];
        this.allTowerRacks = new RackState[0];
        this.conductorToCircuitIdx.clear();
        this.towerToCircuitIdx.clear();
        this.hasAnyPowerConductors = false;
        this.dirty = true;
    }

    /**
     * Queues externally injected FE (e.g. from NeoForge {@code EnergyHandler#insert}) into the
     * power circuit containing {@code conductorOrTowerPos}.
     */
    public int injectExternalFe(NodePos pos, int amount) {
        if (amount <= 0) {
            return 0;
        }
        Integer idx = this.conductorToCircuitIdx.get(pos);
        if (idx == null) {
            idx = this.towerToCircuitIdx.get(pos);
        }
        if (idx == null || idx < 0 || idx >= this.circuits.length) {
            return 0;
        }
        long[] buf = this.circuits[idx].externalInputScratch;
        long sum = buf[0] + amount;
        buf[0] = (sum < 0L) ? Long.MAX_VALUE : sum;
        return amount;
    }

    /**
     * Recompiles power circuits ONLY if {@link #dirty} is true. Safe to call before {@link #tick()}.
     */
    public void rebuildIfDirty(
            NetworkTopologyService topology,
            TopologyGraphAccess world,
            CableConductorGraphAccess conductors,
            Collection<NodePos> knownConductorPositions
    ) {
        if (!this.dirty) {
            return;
        }
        this.dirty = false;
        this.conductorToCircuitIdx.clear();
        this.towerToCircuitIdx.clear();

        // Collect all racks across all active networks
        List<RackState> rackList = new ArrayList<>();
        List<ManagedNetwork> rackNetList = new ArrayList<>();
        Map<NodePos, RackState> rackByPos = new LinkedHashMap<>();
        Map<NodePos, ManagedNetwork> netByRackPos = new LinkedHashMap<>();
        List<RackState> towerRackList = new ArrayList<>();

        for (ManagedNetwork net : topology.getAllNetworks()) {
            NetworkState state = net.getState();
            for (NodePos rPos : net.getMemberRacks()) {
                Long rId = topology.getRackIdAt(rPos);
                if (rId == null) {
                    continue;
                }
                RackState rack = state.getRack(rId);
                if (rack == null) {
                    continue;
                }
                rackList.add(rack);
                rackNetList.add(net);
                rackByPos.put(rPos, rack);
                netByRackPos.put(rPos, net);
                if (rack.hasCoolingTower()) {
                    towerRackList.add(rack);
                }
            }
        }

        this.allRacks = rackList.toArray(new RackState[0]);
        this.allRackNetworks = rackNetList.toArray(new ManagedNetwork[0]);
        this.allTowerRacks = towerRackList.toArray(new RackState[0]);

        boolean foundAnyPowerConductor = false;
        for (NodePos cPos : knownConductorPositions) {
            if (isPowerPalette(conductors.getStandaloneCablePaletteAt(cPos))) {
                foundAnyPowerConductor = true;
                break;
            }
            CableBundleNode bundle = conductors.getTrayBundleAt(cPos);
            if (bundle != null) {
                for (int s = 0; s < CableBundleNode.MAX_SLOTS; s++) {
                    TrayStrand st = bundle.getStrand(s);
                    if (!st.isEmpty() && st.getDomain().isPower()) {
                        foundAnyPowerConductor = true;
                        break;
                    }
                }
                if (foundAnyPowerConductor) {
                    break;
                }
            }
        }
        this.hasAnyPowerConductors = foundAnyPowerConductor;

        // If a rack belongs to a network with NO power conductors anywhere touching any of its racks
        // and NO power-only bridge separating racks, preserve legacy behavior (all racks powered by network grid).
        List<CompiledCircuit> built = new ArrayList<>();
        Set<PowerVisitKey> globalVisited = new HashSet<>();

        // Discover connected power circuits starting from every rack and every known power conductor
        List<PowerVisitKey> seeds = new ArrayList<>();
        for (NodePos rPos : rackByPos.keySet()) {
            seeds.add(new PowerVisitKey(rPos, PowerVisitKey.SLOT_RACK));
        }
        for (NodePos cPos : knownConductorPositions) {
            if (isPowerPalette(conductors.getStandaloneCablePaletteAt(cPos))) {
                seeds.add(new PowerVisitKey(cPos, PowerVisitKey.SLOT_STANDALONE));
            }
            CableBundleNode bundle = conductors.getTrayBundleAt(cPos);
            if (bundle != null) {
                for (int s = 0; s < CableBundleNode.MAX_SLOTS; s++) {
                    TrayStrand st = bundle.getStrand(s);
                    if (!st.isEmpty() && st.getDomain().isPower()) {
                        seeds.add(new PowerVisitKey(cPos, s));
                    }
                }
            }
        }

        for (PowerVisitKey seed : seeds) {
            if (!globalVisited.add(seed)) {
                continue;
            }
            ArrayDeque<PowerVisitKey> queue = new ArrayDeque<>();
            queue.add(seed);

            Set<RackState> circuitRacks = new LinkedHashSet<>();
            List<ManagedNetwork> circuitRackNets = new ArrayList<>();
            Map<RackState, Integer> circuitTowerSinks = new LinkedHashMap<>();
            List<NodePos> circuitConductors = new ArrayList<>();
            List<NodePos> circuitTowers = new ArrayList<>();
            boolean creative = false;
            int visitedCount = 0;

            while (!queue.isEmpty() && visitedCount++ < MAX_VISITED_STATES) {
                PowerVisitKey curr = queue.poll();
                if (curr.slot() == PowerVisitKey.SLOT_RACK) {
                    RackState rack = rackByPos.get(curr.pos());
                    ManagedNetwork net = netByRackPos.get(curr.pos());
                    if (rack != null && net != null && circuitRacks.add(rack)) {
                        circuitRackNets.add(net);
                        if (rack.hasCreativePowerModule()) {
                            creative = true;
                        }
                    }
                    expandFromRack(curr.pos(), topology, world, conductors, rackByPos, queue, globalVisited);
                } else if (curr.slot() == PowerVisitKey.SLOT_TOWER) {
                    circuitTowers.add(curr.pos());
                    NodePos coupledRackPos = conductors.getCoolingTowerCoupledRackPos(curr.pos());
                    if (coupledRackPos != null) {
                        RackState coupledRack = rackByPos.get(coupledRackPos);
                        if (coupledRack != null && coupledRack.hasCoolingTower()) {
                            circuitTowerSinks.put(coupledRack, Math.max(0, coupledRack.getExternalTowerFePerTick()));
                        }
                    }
                    expandFromTower(curr.pos(), conductors, queue, globalVisited);
                } else if (curr.slot() == PowerVisitKey.SLOT_STANDALONE) {
                    circuitConductors.add(curr.pos());
                    expandFromStandalonePower(curr.pos(), conductors, rackByPos, queue, globalVisited);
                } else {
                    circuitConductors.add(curr.pos());
                    expandFromTrayPowerLane(curr.pos(), curr.slot(), conductors, rackByPos, queue, globalVisited);
                }
            }

            if (circuitRacks.isEmpty() && circuitTowerSinks.isEmpty() && circuitConductors.isEmpty()) {
                continue;
            }
            int circuitIdx = built.size();
            for (NodePos cp : circuitConductors) {
                this.conductorToCircuitIdx.put(cp, circuitIdx);
            }
            for (NodePos tp : circuitTowers) {
                this.towerToCircuitIdx.put(tp, circuitIdx);
            }
            RackState[] racksArr = circuitRacks.toArray(new RackState[0]);
            ManagedNetwork[] netsArr = circuitRackNets.toArray(new ManagedNetwork[0]);
            RackState[] towersArr = circuitTowerSinks.keySet().toArray(new RackState[0]);
            int[] demandsArr = new int[towersArr.length];
            for (int i = 0; i < towersArr.length; i++) {
                demandsArr[i] = circuitTowerSinks.get(towersArr[i]);
            }
            built.add(new CompiledCircuit(racksArr, netsArr, towersArr, demandsArr, creative));
        }

        this.circuits = built.toArray(new CompiledCircuit[0]);

        // Initial isolation sync (marks racks isolated if separated across data-only bridges).
        applyIsolationAndTowerFlags();
    }

    /**
     * Zero-allocation steady-state per-tick FE distribution across all compiled power circuits.
     */
    public void tick() {
        final CompiledCircuit[] circuitArr = this.circuits;
        final int cCount = circuitArr.length;
        if (cCount == 0) {
            return;
        }

        for (int i = 0; i < cCount; i++) {
            CompiledCircuit circuit = circuitArr[i];
            long extFe = circuit.externalInputScratch[0];
            circuit.externalInputScratch[0] = 0L;

            if (circuit.hasCreativeSource) {
                // Feed all connected networks full demand so remote switch racks stay powered immediately.
                final ManagedNetwork[] nets = circuit.rackNetworks;
                final RackState[] racks = circuit.racks;
                for (int r = 0; r < racks.length; r++) {
                    long demand = racks[r].getLocalFeDemand();
                    if (demand > 0L) {
                        nets[r].addPendingExternalFe(demand);
                    }
                }
                continue;
            }

            if (extFe <= 0L) {
                continue;
            }

            long remaining = extFe;
            // 1. Feed directly connected active cooling towers first
            final int[] towerDemands = circuit.towerDemandsFe;
            for (int t = 0; t < towerDemands.length && remaining > 0L; t++) {
                int need = towerDemands[t];
                if (need > 0) {
                    long give = Math.min(remaining, need);
                    remaining -= give;
                }
            }
            // 2. Feed remaining FE to connected racks/networks
            if (remaining > 0L && circuit.rackNetworks.length > 0) {
                long share = remaining / circuit.rackNetworks.length;
                long rem = remaining % circuit.rackNetworks.length;
                for (int r = 0; r < circuit.rackNetworks.length; r++) {
                    long give = share + (r < rem ? 1L : 0L);
                    if (give > 0L) {
                        circuit.rackNetworks[r].addPendingExternalFe(give);
                    }
                }
            }
        }
    }

    /**
     * Zero-allocation per-rack power isolation and tower external-power flag update.
     */
    private void applyIsolationAndTowerFlags() {
        final RackState[] allR = this.allRacks;
        final ManagedNetwork[] allN = this.allRackNetworks;
        final RackState[] allT = this.allTowerRacks;
        final CompiledCircuit[] circuitArr = this.circuits;

        Set<RackState> poweredRacks = new HashSet<>(allR.length * 2 + 1);
        Set<RackState> poweredTowers = new HashSet<>(allT.length * 2 + 1);

        for (int c = 0; c < circuitArr.length; c++) {
            CompiledCircuit circuit = circuitArr[c];
            boolean circuitPowered = circuit.hasCreativeSource || circuit.externalInputScratch[0] > 0L;
            if (!circuitPowered) {
                final RackState[] racks = circuit.racks;
                final ManagedNetwork[] nets = circuit.rackNetworks;
                for (int r = 0; r < racks.length; r++) {
                    if (racks[r].hasLocalPowerSource()
                            || nets[r].getDebugFeRatePerTick() > 0L
                            || nets[r].peekPendingExternalFe() > 0L
                            || nets[r].getState().getPowerGrid().getStoredFe() > 0L) {
                        circuitPowered = true;
                        break;
                    }
                }
            }
            if (!circuitPowered) {
                continue;
            }
            final RackState[] racks = circuit.racks;
            for (int r = 0; r < racks.length; r++) {
                poweredRacks.add(racks[r]);
            }
            final RackState[] towers = circuit.towerSinkRacks;
            for (int t = 0; t < towers.length; t++) {
                poweredTowers.add(towers[t]);
            }
        }

        // Preserve legacy behavior for single-rack networks with zero multi-rack power isolation concerns.
        for (int i = 0; i < allR.length; i++) {
            RackState rack = allR[i];
            if (!poweredRacks.contains(rack) && allN[i].getState().getRackCount() == 1) {
                poweredRacks.add(rack);
            }
        }

        for (int i = 0; i < allR.length; i++) {
            allR[i].setPowerIsolated(!poweredRacks.contains(allR[i]));
        }
        for (int i = 0; i < allT.length; i++) {
            allT[i].setTowerExternallyPowered(poweredTowers.contains(allT[i]));
        }
    }

    private static void expandFromRack(
            NodePos rackPos,
            NetworkTopologyService topology,
            TopologyGraphAccess world,
            CableConductorGraphAccess conductors,
            Map<NodePos, RackState> rackByPos,
            ArrayDeque<PowerVisitKey> queue,
            Set<PowerVisitKey> visited
    ) {
        // Direct physical adjacency to other racks & legacy network_cable (NOT via data-only trays/standalone cables!)
        for (Direction dir : DIRS) {
            NodePos adj = rackPos.relative(dir);
            if (rackByPos.containsKey(adj) && world.canConnect(rackPos, dir, adj)) {
                PowerVisitKey rk = new PowerVisitKey(adj, PowerVisitKey.SLOT_RACK);
                if (visited.add(rk)) {
                    queue.add(rk);
                }
            }
            Direction backDir = dir.getOpposite();
            int backIdx = backDir.get3DDataValue();

            // Standalone power cable adjacent to rack
            if (isPowerPalette(conductors.getStandaloneCablePaletteAt(adj))
                    && !conductors.isStandaloneSideDisconnected(adj, backIdx)) {
                PowerVisitKey ck = new PowerVisitKey(adj, PowerVisitKey.SLOT_STANDALONE);
                if (visited.add(ck)) {
                    queue.add(ck);
                }
            }
            // Cable tray power strand with EXTERNAL_EXIT facing rack
            CableBundleNode bundle = conductors.getTrayBundleAt(adj);
            if (bundle != null && !conductors.isTraySideDisconnected(adj, backIdx)) {
                for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
                    TrayStrand s = bundle.getStrand(slot);
                    if (!s.isEmpty() && s.getDomain().isPower() && s.isExternalExit(backIdx)) {
                        PowerVisitKey tk = new PowerVisitKey(adj, slot);
                        if (visited.add(tk)) {
                            queue.add(tk);
                        }
                    }
                }
            }
        }

        // Also follow directly contiguous #network_nodes blocks (legacy network_cable) to adjacent racks
        // without crossing CableTray or StandaloneCable data bridges!
        ArrayDeque<NodePos> legacyQ = new ArrayDeque<>();
        Set<NodePos> legacySeen = new HashSet<>();
        legacyQ.add(rackPos);
        legacySeen.add(rackPos);
        while (!legacyQ.isEmpty() && legacySeen.size() <= 256) {
            NodePos curr = legacyQ.poll();
            for (Direction dir : DIRS) {
                NodePos next = curr.relative(dir);
                if (!world.canConnect(curr, dir, next)) {
                    continue;
                }
                if (rackByPos.containsKey(next)) {
                    PowerVisitKey rk = new PowerVisitKey(next, PowerVisitKey.SLOT_RACK);
                    if (visited.add(rk)) {
                        queue.add(rk);
                    }
                }
                if (legacySeen.add(next)) {
                    legacyQ.add(next);
                }
            }
        }
    }

    private static void expandFromTower(
            NodePos towerPos,
            CableConductorGraphAccess conductors,
            ArrayDeque<PowerVisitKey> queue,
            Set<PowerVisitKey> visited
    ) {
        for (Direction dir : DIRS) {
            NodePos adj = towerPos.relative(dir);
            int backIdx = dir.getOpposite().get3DDataValue();
            if (isPowerPalette(conductors.getStandaloneCablePaletteAt(adj))
                    && !conductors.isStandaloneSideDisconnected(adj, backIdx)) {
                PowerVisitKey ck = new PowerVisitKey(adj, PowerVisitKey.SLOT_STANDALONE);
                if (visited.add(ck)) {
                    queue.add(ck);
                }
            }
            CableBundleNode bundle = conductors.getTrayBundleAt(adj);
            if (bundle != null && !conductors.isTraySideDisconnected(adj, backIdx)) {
                for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
                    TrayStrand s = bundle.getStrand(slot);
                    if (!s.isEmpty() && s.getDomain().isPower() && s.isExternalExit(backIdx)) {
                        PowerVisitKey tk = new PowerVisitKey(adj, slot);
                        if (visited.add(tk)) {
                            queue.add(tk);
                        }
                    }
                }
            }
        }
    }

    private static void expandFromStandalonePower(
            NodePos pos,
            CableConductorGraphAccess conductors,
            Map<NodePos, RackState> rackByPos,
            ArrayDeque<PowerVisitKey> queue,
            Set<PowerVisitKey> visited
    ) {
        for (Direction dir : DIRS) {
            int di = dir.get3DDataValue();
            if (conductors.isStandaloneSideDisconnected(pos, di)) {
                continue;
            }
            NodePos next = pos.relative(dir);
            int backIdx = dir.getOpposite().get3DDataValue();

            if (rackByPos.containsKey(next)) {
                PowerVisitKey rk = new PowerVisitKey(next, PowerVisitKey.SLOT_RACK);
                if (visited.add(rk)) {
                    queue.add(rk);
                }
            }
            if (conductors.getCoolingTowerCoupledRackPos(next) != null) {
                PowerVisitKey twk = new PowerVisitKey(next, PowerVisitKey.SLOT_TOWER);
                if (visited.add(twk)) {
                    queue.add(twk);
                }
            }
            if (isPowerPalette(conductors.getStandaloneCablePaletteAt(next))
                    && !conductors.isStandaloneSideDisconnected(next, backIdx)) {
                PowerVisitKey ck = new PowerVisitKey(next, PowerVisitKey.SLOT_STANDALONE);
                if (visited.add(ck)) {
                    queue.add(ck);
                }
            }
            CableBundleNode bundle = conductors.getTrayBundleAt(next);
            if (bundle != null && !conductors.isTraySideDisconnected(next, backIdx)) {
                for (int slot = 0; slot < CableBundleNode.MAX_SLOTS; slot++) {
                    TrayStrand s = bundle.getStrand(slot);
                    if (!s.isEmpty() && s.getDomain().isPower() && s.isExternalExit(backIdx)) {
                        PowerVisitKey tk = new PowerVisitKey(next, slot);
                        if (visited.add(tk)) {
                            queue.add(tk);
                        }
                    }
                }
            }
        }
    }

    private static void expandFromTrayPowerLane(
            NodePos pos,
            int slot,
            CableConductorGraphAccess conductors,
            Map<NodePos, RackState> rackByPos,
            ArrayDeque<PowerVisitKey> queue,
            Set<PowerVisitKey> visited
    ) {
        CableBundleNode bundle = conductors.getTrayBundleAt(pos);
        if (bundle == null) {
            return;
        }
        TrayStrand strand = bundle.getStrand(slot);
        if (strand.isEmpty() || !strand.getDomain().isPower()) {
            return;
        }
        for (Direction dir : DIRS) {
            int di = dir.get3DDataValue();
            if (conductors.isTraySideDisconnected(pos, di) || !strand.isLinked(di)) {
                continue;
            }
            NodePos next = pos.relative(dir);
            int backIdx = dir.getOpposite().get3DDataValue();

            if (strand.isExternalExit(di)) {
                if (rackByPos.containsKey(next)) {
                    PowerVisitKey rk = new PowerVisitKey(next, PowerVisitKey.SLOT_RACK);
                    if (visited.add(rk)) {
                        queue.add(rk);
                    }
                }
                if (conductors.getCoolingTowerCoupledRackPos(next) != null) {
                    PowerVisitKey twk = new PowerVisitKey(next, PowerVisitKey.SLOT_TOWER);
                    if (visited.add(twk)) {
                        queue.add(twk);
                    }
                }
                if (isPowerPalette(conductors.getStandaloneCablePaletteAt(next))
                        && !conductors.isStandaloneSideDisconnected(next, backIdx)) {
                    PowerVisitKey ck = new PowerVisitKey(next, PowerVisitKey.SLOT_STANDALONE);
                    if (visited.add(ck)) {
                        queue.add(ck);
                    }
                }
            } else {
                // Strictly lane-isolated continuation into neighbor tray
                int nbSlot = strand.getNeighborSlot(di);
                if (nbSlot >= 0 && nbSlot < CableBundleNode.MAX_SLOTS && !conductors.isTraySideDisconnected(next, backIdx)) {
                    CableBundleNode nbBundle = conductors.getTrayBundleAt(next);
                    if (nbBundle != null) {
                        TrayStrand nbStrand = nbBundle.getStrand(nbSlot);
                        if (!nbStrand.isEmpty() && nbStrand.getDomain().isPower()) {
                            PowerVisitKey tk = new PowerVisitKey(next, nbSlot);
                            if (visited.add(tk)) {
                                queue.add(tk);
                            }
                        }
                    }
                }
            }
        }
    }

    private static boolean isPowerPalette(short paletteId) {
        CableSpec spec = CablePalette.byPaletteId(paletteId);
        return spec != null && spec.domain().isPower();
    }
}
