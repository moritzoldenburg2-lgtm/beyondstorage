package de.mts.beyondstorage.core.rack.column;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable topology model for a contiguous vertical column of up to {@value #MAX_COLUMN_BLOCKS}
 * same-facing rack blocks (64U total), including ToR/MLAG switch discovery, conflict standby
 * detection, virtual patch-panel assignment, and East-West vs North-South traffic classification.
 */
public final class RackColumnTopology {
    public static final int MAX_COLUMN_BLOCKS = 4;
    public static final int UNITS_PER_BLOCK = 16;
    public static final int MAX_COLUMN_UNITS = MAX_COLUMN_BLOCKS * UNITS_PER_BLOCK;

    public enum TrafficClass {
        EAST_WEST_BACKPLANE,
        NORTH_SOUTH_UPLINK
    }

    /**
     * Switch descriptor placed inside a single rack block segment at {@code unitIndex}.
     */
    public record SwitchCandidate(
            int unitIndex,
            int linkClassMbps,
            int downlinkPorts,
            int uplinkPorts,
            boolean isL3Router
    ) {
        public SwitchCandidate {
            if (unitIndex < 0 || unitIndex >= UNITS_PER_BLOCK) {
                throw new IllegalArgumentException(
                        "unitIndex must be in 0.." + (UNITS_PER_BLOCK - 1) + ": " + unitIndex);
            }
            if (linkClassMbps < 0) {
                throw new IllegalArgumentException("linkClassMbps must be >= 0: " + linkClassMbps);
            }
            if (downlinkPorts < 0) {
                throw new IllegalArgumentException("downlinkPorts must be >= 0: " + downlinkPorts);
            }
            if (uplinkPorts < 0) {
                throw new IllegalArgumentException("uplinkPorts must be >= 0: " + uplinkPorts);
            }
        }
    }

    /**
     * Input descriptor for a single physical 16U rack block segment within a vertical stack.
     * Relative {@code unitIndex -> vlanId} bindings stay attached to the block segment when
     * columns are split.
     */
    public record SegmentInput(
            long posLong,
            int facingId,
            List<SwitchCandidate> switches,
            List<Integer> serverUnits,
            Map<Integer, Integer> unitVlanBindings
    ) {
        public SegmentInput {
            Objects.requireNonNull(switches, "switches");
            Objects.requireNonNull(serverUnits, "serverUnits");
            Objects.requireNonNull(unitVlanBindings, "unitVlanBindings");

            List<SwitchCandidate> sortedSwitches = new ArrayList<>(switches);
            sortedSwitches.sort(Comparator.comparingInt(SwitchCandidate::unitIndex));
            switches = List.copyOf(sortedSwitches);

            List<Integer> validatedServers = new ArrayList<>(serverUnits.size());
            Set<Integer> seen = new HashSet<>(serverUnits.size() * 2);
            for (Integer unit : serverUnits) {
                Objects.requireNonNull(unit, "serverUnit");
                if (unit < 0 || unit >= UNITS_PER_BLOCK) {
                    throw new IllegalArgumentException(
                            "server unitIndex must be in 0.." + (UNITS_PER_BLOCK - 1) + ": " + unit);
                }
                if (seen.add(unit)) {
                    validatedServers.add(unit);
                }
            }
            validatedServers.sort(Integer::compareTo);
            serverUnits = List.copyOf(validatedServers);

            Map<Integer, Integer> validatedVlans = new LinkedHashMap<>(unitVlanBindings.size() * 2);
            for (Map.Entry<Integer, Integer> entry : unitVlanBindings.entrySet()) {
                int unit = Objects.requireNonNull(entry.getKey(), "vlanBinding unitIndex");
                int vlan = Objects.requireNonNull(entry.getValue(), "vlanBinding vlanId");
                if (unit < 0 || unit >= UNITS_PER_BLOCK) {
                    throw new IllegalArgumentException(
                            "vlanBinding unitIndex must be in 0.." + (UNITS_PER_BLOCK - 1) + ": " + unit);
                }
                if (vlan < VirtualPatchEntry.MIN_VLAN_ID || vlan > VirtualPatchEntry.MAX_VLAN_ID) {
                    throw new IllegalArgumentException(
                            "vlanBinding vlanId must be in " + VirtualPatchEntry.MIN_VLAN_ID
                                    + ".." + VirtualPatchEntry.MAX_VLAN_ID + ": " + vlan);
                }
                validatedVlans.put(unit, vlan);
            }
            unitVlanBindings = Map.copyOf(validatedVlans);
        }

        public SegmentInput(
                long posLong,
                int facingId,
                List<SwitchCandidate> switches,
                List<Integer> serverUnits
        ) {
            this(posLong, facingId, switches, serverUnits, Map.of());
        }
    }

    private final RackColumnId columnId;
    private final int facingId;
    private final List<Long> segmentPosLongs;
    private final List<RackColumnSwitchInfo> switches;
    private final List<RackColumnSwitchInfo> activeTorSwitches;
    private final List<RackSlotAddress> serverSlots;
    private final Map<RackSlotAddress, Integer> segmentVlanBySlot;
    private final List<VirtualPatchEntry> patches;
    private final boolean hasConflictStandby;
    private final boolean hasMlagPair;
    private final boolean hasL3Router;
    private final int totalActiveDownlinkPorts;
    private final int totalActiveUplinkPorts;
    private final long totalActiveBackplaneMbps;
    private final long totalActiveUplinkMbps;

    private RackColumnTopology(
            RackColumnId columnId,
            int facingId,
            List<Long> segmentPosLongs,
            List<RackColumnSwitchInfo> switches,
            List<RackColumnSwitchInfo> activeTorSwitches,
            List<RackSlotAddress> serverSlots,
            Map<RackSlotAddress, Integer> segmentVlanBySlot,
            List<VirtualPatchEntry> patches,
            boolean hasConflictStandby,
            boolean hasMlagPair,
            boolean hasL3Router,
            int totalActiveDownlinkPorts,
            int totalActiveUplinkPorts,
            long totalActiveBackplaneMbps,
            long totalActiveUplinkMbps
    ) {
        this.columnId = columnId;
        this.facingId = facingId;
        this.segmentPosLongs = segmentPosLongs;
        this.switches = switches;
        this.activeTorSwitches = activeTorSwitches;
        this.serverSlots = serverSlots;
        this.segmentVlanBySlot = segmentVlanBySlot;
        this.patches = patches;
        this.hasConflictStandby = hasConflictStandby;
        this.hasMlagPair = hasMlagPair;
        this.hasL3Router = hasL3Router;
        this.totalActiveDownlinkPorts = totalActiveDownlinkPorts;
        this.totalActiveUplinkPorts = totalActiveUplinkPorts;
        this.totalActiveBackplaneMbps = totalActiveBackplaneMbps;
        this.totalActiveUplinkMbps = totalActiveUplinkMbps;
    }

    /**
     * Builds an immutable rack column topology from 1..{@value #MAX_COLUMN_BLOCKS} contiguous,
     * same-facing segments ordered bottom-to-top.
     */
    public static RackColumnTopology build(List<SegmentInput> bottomToTopSegments) {
        Objects.requireNonNull(bottomToTopSegments, "bottomToTopSegments");
        if (bottomToTopSegments.isEmpty() || bottomToTopSegments.size() > MAX_COLUMN_BLOCKS) {
            throw new IllegalArgumentException(
                    "Column must contain 1.." + MAX_COLUMN_BLOCKS + " segments, got " + bottomToTopSegments.size());
        }

        SegmentInput first = bottomToTopSegments.getFirst();
        int baseX = RackColumnId.unpackX(first.posLong());
        int baseY = RackColumnId.unpackY(first.posLong());
        int baseZ = RackColumnId.unpackZ(first.posLong());
        int facing = first.facingId();

        List<Long> posLongs = new ArrayList<>(bottomToTopSegments.size());
        List<RackColumnSwitchInfo> allSwitches = new ArrayList<>();
        List<RackColumnSwitchInfo> activeSwitches = new ArrayList<>();
        List<RackSlotAddress> servers = new ArrayList<>();
        Map<RackSlotAddress, Integer> vlanBySlot = new LinkedHashMap<>();

        int switchIndex = 0;
        int primaryLinkClass = -1;
        boolean conflictStandby = false;
        boolean mlagPair = false;
        boolean l3Router = false;
        int activeDownlinks = 0;
        int activeUplinks = 0;
        long activeBackplaneMbps = 0L;
        long activeUplinkMbps = 0L;

        for (int segIdx = 0; segIdx < bottomToTopSegments.size(); segIdx++) {
            SegmentInput seg = Objects.requireNonNull(bottomToTopSegments.get(segIdx), "segment[" + segIdx + "]");
            int x = RackColumnId.unpackX(seg.posLong());
            int y = RackColumnId.unpackY(seg.posLong());
            int z = RackColumnId.unpackZ(seg.posLong());
            if (x != baseX || z != baseZ || y != baseY + segIdx) {
                throw new IllegalArgumentException(
                        "Segments must be contiguous vertically along Y from (" + baseX + "," + baseY + "," + baseZ
                                + "); segment " + segIdx + " is at (" + x + "," + y + "," + z + ")");
            }
            if (seg.facingId() != facing) {
                throw new IllegalArgumentException(
                        "All segments in a column must share facingId=" + facing
                                + "; segment " + segIdx + " has facingId=" + seg.facingId());
            }

            posLongs.add(seg.posLong());

            for (SwitchCandidate cand : seg.switches()) {
                RackSlotAddress slot = new RackSlotAddress(segIdx, cand.unitIndex());
                SwitchMountRole role;
                if (switchIndex == 0) {
                    role = SwitchMountRole.TOR_PRIMARY;
                    primaryLinkClass = cand.linkClassMbps();
                } else if (switchIndex == 1 && cand.linkClassMbps() == primaryLinkClass) {
                    role = SwitchMountRole.TOR_MLAG_PEER;
                    mlagPair = true;
                } else {
                    role = SwitchMountRole.CONFLICT_STANDBY;
                    conflictStandby = true;
                }

                RackColumnSwitchInfo info = new RackColumnSwitchInfo(
                        switchIndex,
                        slot,
                        cand.linkClassMbps(),
                        cand.downlinkPorts(),
                        cand.uplinkPorts(),
                        cand.isL3Router(),
                        role
                );
                allSwitches.add(info);
                if (info.isActiveTor()) {
                    activeSwitches.add(info);
                    activeDownlinks += info.downlinkPorts();
                    activeUplinks += info.uplinkPorts();
                    activeBackplaneMbps += info.downlinkBackplaneMbps();
                    activeUplinkMbps += info.uplinkCapacityMbps();
                    if (info.isL3Router()) {
                        l3Router = true;
                    }
                }
                switchIndex++;
            }

            for (int unit : seg.serverUnits()) {
                RackSlotAddress slot = new RackSlotAddress(segIdx, unit);
                servers.add(slot);
                int vlan = seg.unitVlanBindings().getOrDefault(unit, VirtualPatchEntry.DEFAULT_VLAN_ID);
                vlanBySlot.put(slot, vlan);
            }
        }

        List<VirtualPatchEntry> defaultPatches = computeVirtualPatches(
                activeSwitches,
                servers,
                vlanBySlot,
                List.of()
        );

        return new RackColumnTopology(
                new RackColumnId(first.posLong()),
                facing,
                List.copyOf(posLongs),
                List.copyOf(allSwitches),
                List.copyOf(activeSwitches),
                List.copyOf(servers),
                Map.copyOf(vlanBySlot),
                defaultPatches,
                conflictStandby,
                mlagPair,
                l3Router,
                activeDownlinks,
                activeUplinks,
                activeBackplaneMbps,
                activeUplinkMbps
        );
    }

    /**
     * Deterministically partitions an ordered bottom-to-top sequence of rack block segments into
     * contiguous same-facing columns of at most {@value #MAX_COLUMN_BLOCKS} blocks each.
     *
     * <p>A 5th contiguous block starts a new column. Removing a middle block creates a Y gap that
     * splits the remaining segments into separate bottom and top columns while keeping each
     * segment's relative {@code unitIndex} bindings intact.
     */
    public static List<RackColumnTopology> partitionStack(List<SegmentInput> bottomToTopSegments) {
        Objects.requireNonNull(bottomToTopSegments, "bottomToTopSegments");
        if (bottomToTopSegments.isEmpty()) {
            return List.of();
        }

        List<RackColumnTopology> columns = new ArrayList<>();
        List<SegmentInput> current = new ArrayList<>(MAX_COLUMN_BLOCKS);

        for (SegmentInput seg : bottomToTopSegments) {
            Objects.requireNonNull(seg, "segment");
            if (!current.isEmpty()) {
                SegmentInput prev = current.getLast();
                boolean sameXZ = RackColumnId.unpackX(seg.posLong()) == RackColumnId.unpackX(prev.posLong())
                        && RackColumnId.unpackZ(seg.posLong()) == RackColumnId.unpackZ(prev.posLong());
                boolean contiguousY = RackColumnId.unpackY(seg.posLong()) == RackColumnId.unpackY(prev.posLong()) + 1;
                boolean sameFacing = seg.facingId() == prev.facingId();

                if (!sameXZ || !contiguousY || !sameFacing || current.size() >= MAX_COLUMN_BLOCKS) {
                    columns.add(build(current));
                    current.clear();
                }
            }
            current.add(seg);
        }

        if (!current.isEmpty()) {
            columns.add(build(current));
        }
        return List.copyOf(columns);
    }

    /**
     * Builds default virtual patch entries assigning server/compute slots round-robin across
     * active ToR/MLAG downlink ports using segment VLAN bindings (default VLAN {@code 1}).
     */
    public List<VirtualPatchEntry> buildDefaultVirtualPatches() {
        return this.patches;
    }

    /**
     * Builds virtual patch entries preserving any still-valid bindings from
     * {@code preferredBindings} and assigning remaining server/compute slots round-robin across
     * free active ToR/MLAG downlink ports.
     */
    public List<VirtualPatchEntry> buildDefaultVirtualPatches(List<VirtualPatchEntry> preferredBindings) {
        Objects.requireNonNull(preferredBindings, "preferredBindings");
        return computeVirtualPatches(
                this.activeTorSwitches,
                this.serverSlots,
                this.segmentVlanBySlot,
                preferredBindings
        );
    }

    private static List<VirtualPatchEntry> computeVirtualPatches(
            List<RackColumnSwitchInfo> activeSwitches,
            List<RackSlotAddress> servers,
            Map<RackSlotAddress, Integer> segmentVlanBySlot,
            List<VirtualPatchEntry> preferredBindings
    ) {
        if (activeSwitches.isEmpty() || servers.isEmpty()) {
            return List.of();
        }

        int switchCount = activeSwitches.size();
        Map<Integer, RackColumnSwitchInfo> activeByInstance = new HashMap<>(switchCount * 2);
        Map<Integer, boolean[]> portUsedByInstance = new HashMap<>(switchCount * 2);
        for (RackColumnSwitchInfo sw : activeSwitches) {
            activeByInstance.put(sw.switchInstanceIndex(), sw);
            portUsedByInstance.put(sw.switchInstanceIndex(), new boolean[sw.downlinkPorts()]);
        }

        Set<RackSlotAddress> validServers = new HashSet<>(servers);
        Map<RackSlotAddress, VirtualPatchEntry> assigned = new LinkedHashMap<>(servers.size() * 2);
        Map<RackSlotAddress, Integer> preferredVlanBySlot = new HashMap<>();

        for (VirtualPatchEntry entry : preferredBindings) {
            if (entry == null || !validServers.contains(entry.sourceSlot())) {
                continue;
            }
            preferredVlanBySlot.putIfAbsent(entry.sourceSlot(), entry.vlanId());
            if (assigned.containsKey(entry.sourceSlot())) {
                continue;
            }
            RackColumnSwitchInfo sw = activeByInstance.get(entry.switchInstanceIndex());
            if (sw == null || entry.downlinkPortIndex() >= sw.downlinkPorts()) {
                continue;
            }
            boolean[] usedPorts = portUsedByInstance.get(sw.switchInstanceIndex());
            if (!usedPorts[entry.downlinkPortIndex()]) {
                usedPorts[entry.downlinkPortIndex()] = true;
                assigned.put(entry.sourceSlot(), new VirtualPatchEntry(
                        entry.sourceSlot(),
                        sw.switchInstanceIndex(),
                        entry.downlinkPortIndex(),
                        sw.linkClassMbps(),
                        entry.vlanId()
                ));
            }
        }

        int[] nextPortScan = new int[switchCount];
        int switchCursor = 0;

        for (RackSlotAddress slot : servers) {
            if (assigned.containsKey(slot)) {
                continue;
            }
            int placedSwitchPos = -1;
            int placedPort = -1;
            for (int attempt = 0; attempt < switchCount; attempt++) {
                int swPos = (switchCursor + attempt) % switchCount;
                RackColumnSwitchInfo sw = activeSwitches.get(swPos);
                boolean[] usedPorts = portUsedByInstance.get(sw.switchInstanceIndex());
                int scan = nextPortScan[swPos];
                while (scan < usedPorts.length && usedPorts[scan]) {
                    scan++;
                }
                nextPortScan[swPos] = scan;
                if (scan < usedPorts.length) {
                    usedPorts[scan] = true;
                    nextPortScan[swPos] = scan + 1;
                    placedSwitchPos = swPos;
                    placedPort = scan;
                    switchCursor = (swPos + 1) % switchCount;
                    break;
                }
            }
            if (placedSwitchPos < 0) {
                break; // All active downlink ports are saturated.
            }
            RackColumnSwitchInfo sw = activeSwitches.get(placedSwitchPos);
            int vlan = preferredVlanBySlot.getOrDefault(
                    slot,
                    segmentVlanBySlot.getOrDefault(slot, VirtualPatchEntry.DEFAULT_VLAN_ID)
            );
            assigned.put(slot, new VirtualPatchEntry(
                    slot,
                    sw.switchInstanceIndex(),
                    placedPort,
                    sw.linkClassMbps(),
                    vlan
            ));
        }

        List<VirtualPatchEntry> result = new ArrayList<>(assigned.size());
        for (RackSlotAddress slot : servers) {
            VirtualPatchEntry entry = assigned.get(slot);
            if (entry != null) {
                result.add(entry);
            }
        }
        return List.copyOf(result);
    }

    /**
     * Builds NIC-aware virtual patch entries binding each server endpoint's ports to active ToR
     * switches ({@link SwitchMountRole#TOR_PRIMARY} first, then
     * {@link SwitchMountRole#TOR_MLAG_PEER}; {@link SwitchMountRole#CONFLICT_STANDBY} and
     * non-ToR roles are strictly excluded).
     *
     * <p>When two or more active ToR switches are present, ports for multi-port NICs (and
     * repeated single-port endpoints on the same slot) alternate across active ToR switches so
     * dual-port NICs automatically achieve active-active MLAG dual-homing. Each assigned leg's
     * bandwidth is negotiated as {@code min(endpoint.perPortMbps(), switch.linkClassMbps())}.
     */
    public static List<VirtualPatchEntry> buildNicAwareVirtualPatches(
            List<RackColumnSwitchInfo> switches,
            List<ServerNicEndpoint> endpoints
    ) {
        Objects.requireNonNull(switches, "switches");
        Objects.requireNonNull(endpoints, "endpoints");

        if (switches.isEmpty() || endpoints.isEmpty()) {
            return List.of();
        }

        List<RackColumnSwitchInfo> activeTors = new ArrayList<>(switches.size());
        for (RackColumnSwitchInfo sw : switches) {
            Objects.requireNonNull(sw, "switch");
            if (sw.role().isActiveTor()) {
                activeTors.add(sw);
            }
        }
        if (activeTors.isEmpty()) {
            return List.of();
        }

        activeTors.sort(Comparator
                .comparingInt((RackColumnSwitchInfo sw) -> sw.role() == SwitchMountRole.TOR_PRIMARY ? 0 : 1)
                .thenComparingInt(RackColumnSwitchInfo::switchInstanceIndex));

        int torCount = activeTors.size();
        int[] nextPort = new int[torCount];
        int[] remainingPorts = new int[torCount];
        int totalRemainingPorts = 0;
        for (int i = 0; i < torCount; i++) {
            int ports = activeTors.get(i).downlinkPorts();
            remainingPorts[i] = ports;
            totalRemainingPorts += ports;
        }
        if (totalRemainingPorts <= 0) {
            return List.of();
        }

        List<VirtualPatchEntry> result = new ArrayList<>();
        Map<RackSlotAddress, Integer> slotCursorMap = new HashMap<>(endpoints.size() * 2);
        int globalCursor = 0;

        for (ServerNicEndpoint endpoint : endpoints) {
            Objects.requireNonNull(endpoint, "endpoint");
            if (totalRemainingPorts <= 0) {
                break;
            }
            if (endpoint.portCount() <= 0 || endpoint.perPortMbps() <= 0L) {
                continue;
            }

            RackSlotAddress slot = endpoint.slot();
            Integer existingCursor = slotCursorMap.get(slot);
            boolean firstForSlot = existingCursor == null;
            int cursor = firstForSlot ? globalCursor : existingCursor;

            for (int p = 0; p < endpoint.portCount() && totalRemainingPorts > 0; p++) {
                int assignedIdx = -1;
                for (int attempt = 0; attempt < torCount; attempt++) {
                    int candidateIdx = (cursor + attempt) % torCount;
                    if (remainingPorts[candidateIdx] > 0) {
                        assignedIdx = candidateIdx;
                        break;
                    }
                }
                if (assignedIdx < 0) {
                    break;
                }

                RackColumnSwitchInfo sw = activeTors.get(assignedIdx);
                int portIdx = nextPort[assignedIdx]++;
                remainingPorts[assignedIdx]--;
                totalRemainingPorts--;

                long negotiatedMbps = Math.min(endpoint.perPortMbps(), (long) sw.linkClassMbps());
                result.add(new VirtualPatchEntry(
                        slot,
                        sw.switchInstanceIndex(),
                        portIdx,
                        negotiatedMbps,
                        endpoint.vlanId()
                ));

                cursor = (assignedIdx + 1) % torCount;
                if (firstForSlot && p == 0) {
                    globalCursor = cursor;
                }
            }

            slotCursorMap.put(slot, cursor);
        }

        return List.copyOf(result);
    }

    /**
     * Returns the aggregate negotiated bandwidth (in Mbps) across all virtual patch entries
     * bound to {@code serverSlot}.
     */
    public static long computeAggregateServerNicMbps(
            List<VirtualPatchEntry> patches,
            RackSlotAddress serverSlot
    ) {
        Objects.requireNonNull(patches, "patches");
        Objects.requireNonNull(serverSlot, "serverSlot");

        long total = 0L;
        for (int i = 0; i < patches.size(); i++) {
            VirtualPatchEntry entry = patches.get(i);
            if (entry == null || !serverSlot.equals(entry.sourceSlot())) {
                continue;
            }
            long next = total + entry.negotiatedMbps();
            total = next < total ? Long.MAX_VALUE : next;
        }
        return total;
    }

    /**
     * Returns {@code true} iff {@code patches} binds {@code serverSlot} to at least two distinct
     * {@code switchInstanceIndex} values.
     */
    public static boolean isServerMlagDualHomed(
            List<VirtualPatchEntry> patches,
            RackSlotAddress serverSlot
    ) {
        Objects.requireNonNull(patches, "patches");
        Objects.requireNonNull(serverSlot, "serverSlot");

        int firstSwitch = -1;
        for (int i = 0; i < patches.size(); i++) {
            VirtualPatchEntry entry = patches.get(i);
            if (entry == null || !serverSlot.equals(entry.sourceSlot())) {
                continue;
            }
            int swIdx = entry.switchInstanceIndex();
            if (firstSwitch < 0) {
                firstSwitch = swIdx;
            } else if (swIdx != firstSwitch) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the aggregate negotiated bandwidth (in Mbps) bound to {@code serverSlot} in this
     * column's virtual patch table.
     */
    public long computeAggregateServerNicMbps(RackSlotAddress serverSlot) {
        return computeAggregateServerNicMbps(this.patches, serverSlot);
    }

    /**
     * Returns {@code true} iff {@code serverSlot} is bound to at least two distinct switches in
     * this column's virtual patch table.
     */
    public boolean isServerMlagDualHomed(RackSlotAddress serverSlot) {
        return isServerMlagDualHomed(this.patches, serverSlot);
    }

    /**
     * Classifies traffic between a source slot in this column and a destination slot/column.
     *
     * <p>Traffic within the same column and same VLAN stays on the East-West backplane with
     * zero uplink load; cross-column or cross-VLAN traffic requires North-South uplink forwarding.
     */
    public TrafficClass classifyTraffic(
            RackSlotAddress src,
            int srcVlan,
            RackSlotAddress dst,
            int dstVlan,
            RackColumnId dstColumn
    ) {
        Objects.requireNonNull(src, "src");
        Objects.requireNonNull(dst, "dst");
        Objects.requireNonNull(dstColumn, "dstColumn");
        validateVlan(srcVlan, "srcVlan");
        validateVlan(dstVlan, "dstVlan");
        if (this.columnId.equals(dstColumn) && srcVlan == dstVlan) {
            return TrafficClass.EAST_WEST_BACKPLANE;
        }
        return TrafficClass.NORTH_SOUTH_UPLINK;
    }

    private static void validateVlan(int vlanId, String name) {
        if (vlanId < VirtualPatchEntry.MIN_VLAN_ID || vlanId > VirtualPatchEntry.MAX_VLAN_ID) {
            throw new IllegalArgumentException(
                    name + " must be in " + VirtualPatchEntry.MIN_VLAN_ID
                            + ".." + VirtualPatchEntry.MAX_VLAN_ID + ": " + vlanId);
        }
    }

    public RackColumnId columnId() {
        return columnId;
    }

    public int facingId() {
        return facingId;
    }

    public int segmentCount() {
        return segmentPosLongs.size();
    }

    public int totalUnits() {
        return segmentPosLongs.size() * UNITS_PER_BLOCK;
    }

    public List<Long> segmentPosLongs() {
        return segmentPosLongs;
    }

    public int segmentIndexForPos(long posLong) {
        for (int i = 0; i < segmentPosLongs.size(); i++) {
            if (segmentPosLongs.get(i) == posLong) {
                return i;
            }
        }
        return -1;
    }

    public List<RackColumnSwitchInfo> switches() {
        return switches;
    }

    public List<RackColumnSwitchInfo> activeTorSwitches() {
        return activeTorSwitches;
    }

    public List<RackSlotAddress> serverSlots() {
        return serverSlots;
    }

    public List<VirtualPatchEntry> patches() {
        return patches;
    }

    public boolean hasConflictStandby() {
        return hasConflictStandby;
    }

    public boolean hasMlagPair() {
        return hasMlagPair;
    }

    public boolean isIsolated() {
        return activeTorSwitches.isEmpty();
    }

    public boolean hasL3Router() {
        return hasL3Router;
    }

    public int totalActiveDownlinkPorts() {
        return totalActiveDownlinkPorts;
    }

    public int totalActiveUplinkPorts() {
        return totalActiveUplinkPorts;
    }

    public long totalActiveBackplaneMbps() {
        return totalActiveBackplaneMbps;
    }

    public long totalActiveUplinkMbps() {
        return totalActiveUplinkMbps;
    }
}
