package de.mts.beyondstorage.neoforge.fabric;

import de.mts.beyondstorage.core.rack.column.RackColumnId;
import de.mts.beyondstorage.core.rack.column.RackColumnSwitchInfo;
import de.mts.beyondstorage.core.rack.column.RackColumnTopology;
import de.mts.beyondstorage.core.rack.column.RackSlotAddress;
import de.mts.beyondstorage.core.rack.column.SwitchMountRole;
import de.mts.beyondstorage.core.rack.column.VirtualPatchEntry;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Pure-Java (FML-free), strictly event-driven vertical rack column scanner and relative
 * {@link VirtualPatchEntry} binding reconciler.
 *
 * <p>No per-tick scanning is performed here: callers invoke scan/reconcile methods only when a
 * rack block is placed, removed, rotated, or has modules modified.</p>
 */
public final class RackColumnScannerLogic {
    /**
     * Safety bound for scanning a single contiguous same-facing vertical rack stack.
     * Supports arbitrary stacks (such as 5+ blocks requiring deterministic 4+1 splitting)
     * while guaranteeing bounded work.
     */
    public static final int MAX_CONTIGUOUS_SCAN_BLOCKS = 64;

    /**
     * Callback probing whether a rack block exists at {@code (x, y, z)}.
     */
    @FunctionalInterface
    public interface SegmentProbe {
        RackColumnTopology.@Nullable SegmentInput probe(int x, int y, int z);
    }

    /**
     * Immutable outcome of scanning and reconciling one vertical rack stack (or the upper/lower
     * fragments after removing or rotating a block).
     */
    public static final class ScanResult {
        public static final ScanResult EMPTY = new ScanResult(
                List.of(),
                Map.of(),
                Map.of(),
                Map.of()
        );

        private final List<RackColumnTopology> columns;
        private final Map<Long, RackColumnTopology> columnByPos;
        private final Map<Long, SwitchMountRole[]> switchRolesByPos;
        private final Map<Long, List<VirtualPatchEntry>> relativePatchesByPos;

        ScanResult(
                List<RackColumnTopology> columns,
                Map<Long, RackColumnTopology> columnByPos,
                Map<Long, SwitchMountRole[]> switchRolesByPos,
                Map<Long, List<VirtualPatchEntry>> relativePatchesByPos
        ) {
            this.columns = columns;
            this.columnByPos = columnByPos;
            this.switchRolesByPos = switchRolesByPos;
            this.relativePatchesByPos = relativePatchesByPos;
        }

        public List<RackColumnTopology> columns() {
            return this.columns;
        }

        public @Nullable RackColumnTopology columnForPos(long posLong) {
            return this.columnByPos.get(posLong);
        }

        public @Nullable SwitchMountRole switchRole(long posLong, int unitIndex) {
            if (unitIndex < 0 || unitIndex >= RackColumnTopology.UNITS_PER_BLOCK) {
                return null;
            }
            SwitchMountRole[] roles = this.switchRolesByPos.get(posLong);
            return roles == null ? null : roles[unitIndex];
        }

        public boolean isUnitConflictStandby(long posLong, int unitIndex) {
            return switchRole(posLong, unitIndex) == SwitchMountRole.CONFLICT_STANDBY;
        }

        public boolean hasConflictStandbySwitch(long posLong) {
            SwitchMountRole[] roles = this.switchRolesByPos.get(posLong);
            if (roles == null) {
                return false;
            }
            for (SwitchMountRole role : roles) {
                if (role == SwitchMountRole.CONFLICT_STANDBY) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Returns reconciled per-segment relative patch bindings ({@code sourceSlot.segmentIndex() == 0})
         * for the given physical rack position.
         */
        public List<VirtualPatchEntry> relativePatchesForPos(long posLong) {
            List<VirtualPatchEntry> list = this.relativePatchesByPos.get(posLong);
            return list == null ? List.of() : list;
        }

        public Map<Long, List<VirtualPatchEntry>> allRelativePatchesByPos() {
            return this.relativePatchesByPos;
        }
    }

    private RackColumnScannerLogic() {
    }

    /**
     * Walks downward then upward from {@code (x, y, z)} collecting contiguous same-facing rack
     * segments ordered bottom-to-top. Returns an empty list if no rack exists at {@code (x, y, z)}.
     */
    public static List<RackColumnTopology.SegmentInput> scanContiguousStack(
            int x,
            int y,
            int z,
            SegmentProbe probe
    ) {
        Objects.requireNonNull(probe, "probe");
        RackColumnTopology.SegmentInput origin = probe.probe(x, y, z);
        if (origin == null) {
            return List.of();
        }
        int expectedFacing = origin.facingId();

        List<RackColumnTopology.SegmentInput> below = new ArrayList<>();
        int downSteps = 0;
        while (downSteps < MAX_CONTIGUOUS_SCAN_BLOCKS - 1) {
            int probeY = y - downSteps - 1;
            if (probeY < RackColumnId.MIN_Y) {
                break;
            }
            RackColumnTopology.SegmentInput seg = probe.probe(x, probeY, z);
            if (seg == null || seg.facingId() != expectedFacing) {
                break;
            }
            below.add(seg);
            downSteps++;
        }

        List<RackColumnTopology.SegmentInput> result = new ArrayList<>(below.size() + 4);
        for (int i = below.size() - 1; i >= 0; i--) {
            result.add(below.get(i));
        }
        result.add(origin);

        int upSteps = 1;
        while (result.size() < MAX_CONTIGUOUS_SCAN_BLOCKS) {
            int probeY = y + upSteps;
            if (probeY > RackColumnId.MAX_Y) {
                break;
            }
            RackColumnTopology.SegmentInput seg = probe.probe(x, probeY, z);
            if (seg == null || seg.facingId() != expectedFacing) {
                break;
            }
            result.add(seg);
            upSteps++;
        }

        return result;
    }

    /**
     * Walks downward then upward around {@code (x, y, z)} using a strict
     * {@code MAX_COLUMN_BLOCKS - 1} downward and {@code MAX_COLUMN_BLOCKS} upward cap.
     * Prefer {@link #scanContiguousStack(int, int, int, SegmentProbe)} for stacks of 5+ blocks
     * so splitting is independent of which block in the stack is edited.
     */
    public static List<RackColumnTopology.SegmentInput> scanWindowStack(
            int x,
            int y,
            int z,
            SegmentProbe probe
    ) {
        Objects.requireNonNull(probe, "probe");
        RackColumnTopology.SegmentInput origin = probe.probe(x, y, z);
        if (origin == null) {
            return List.of();
        }
        int expectedFacing = origin.facingId();

        List<RackColumnTopology.SegmentInput> below = new ArrayList<>(RackColumnTopology.MAX_COLUMN_BLOCKS - 1);
        for (int d = 1; d <= RackColumnTopology.MAX_COLUMN_BLOCKS - 1; d++) {
            int probeY = y - d;
            if (probeY < RackColumnId.MIN_Y) {
                break;
            }
            RackColumnTopology.SegmentInput seg = probe.probe(x, probeY, z);
            if (seg == null || seg.facingId() != expectedFacing) {
                break;
            }
            below.add(seg);
        }

        List<RackColumnTopology.SegmentInput> result = new ArrayList<>(RackColumnTopology.MAX_COLUMN_BLOCKS * 2);
        for (int i = below.size() - 1; i >= 0; i--) {
            result.add(below.get(i));
        }
        result.add(origin);

        for (int u = 1; u <= RackColumnTopology.MAX_COLUMN_BLOCKS; u++) {
            int probeY = y + u;
            if (probeY > RackColumnId.MAX_Y) {
                break;
            }
            RackColumnTopology.SegmentInput seg = probe.probe(x, probeY, z);
            if (seg == null || seg.facingId() != expectedFacing) {
                break;
            }
            result.add(seg);
        }
        return result;
    }

    /**
     * Scans the column(s) affected by a block change at {@code (x, y, z)} — handling placement,
     * removal (splitting upper/lower stacks), and rotation (facing mismatch with neighbors) —
     * and reconciles per-segment relative {@link VirtualPatchEntry} bindings.
     */
    public static ScanResult scanAndReconcileAt(
            int x,
            int y,
            int z,
            SegmentProbe probe,
            Map<Long, List<VirtualPatchEntry>> existingRelativeBindingsByPos
    ) {
        Objects.requireNonNull(probe, "probe");
        Map<Long, List<VirtualPatchEntry>> existing = existingRelativeBindingsByPos != null
                ? existingRelativeBindingsByPos
                : Map.of();

        List<RackColumnTopology> columns = new ArrayList<>();
        RackColumnTopology.SegmentInput center = probe.probe(x, y, z);
        if (center != null) {
            List<RackColumnTopology.SegmentInput> centerStack = scanContiguousStack(x, y, z, probe);
            columns.addAll(RackColumnTopology.partitionStack(centerStack));

            // If facing changed via rotation, adjacent different-facing neighbors need their own rebuild.
            if (y - 1 >= RackColumnId.MIN_Y) {
                RackColumnTopology.SegmentInput below = probe.probe(x, y - 1, z);
                if (below != null && below.facingId() != center.facingId()) {
                    columns.addAll(RackColumnTopology.partitionStack(scanContiguousStack(x, y - 1, z, probe)));
                }
            }
            if (y + 1 <= RackColumnId.MAX_Y) {
                RackColumnTopology.SegmentInput above = probe.probe(x, y + 1, z);
                if (above != null && above.facingId() != center.facingId()) {
                    columns.addAll(RackColumnTopology.partitionStack(scanContiguousStack(x, y + 1, z, probe)));
                }
            }
        } else {
            // Block at (x, y, z) was removed: rebuild independent stacks below and above.
            if (y - 1 >= RackColumnId.MIN_Y && probe.probe(x, y - 1, z) != null) {
                columns.addAll(RackColumnTopology.partitionStack(scanContiguousStack(x, y - 1, z, probe)));
            }
            if (y + 1 <= RackColumnId.MAX_Y && probe.probe(x, y + 1, z) != null) {
                columns.addAll(RackColumnTopology.partitionStack(scanContiguousStack(x, y + 1, z, probe)));
            }
        }

        if (columns.isEmpty()) {
            return ScanResult.EMPTY;
        }
        return reconcileColumns(columns, existing);
    }

    /**
     * Reconciles relative per-segment {@link VirtualPatchEntry} bindings and switch mount roles
     * for a set of already-partitioned {@link RackColumnTopology} instances.
     */
    public static ScanResult reconcileColumns(
            List<RackColumnTopology> columns,
            Map<Long, List<VirtualPatchEntry>> existingRelativeBindingsByPos
    ) {
        Objects.requireNonNull(columns, "columns");
        if (columns.isEmpty()) {
            return ScanResult.EMPTY;
        }
        Map<Long, List<VirtualPatchEntry>> existing = existingRelativeBindingsByPos != null
                ? existingRelativeBindingsByPos
                : Map.of();

        Map<Long, RackColumnTopology> columnByPos = new HashMap<>();
        Map<Long, SwitchMountRole[]> switchRolesByPos = new HashMap<>();
        Map<Long, List<VirtualPatchEntry>> reconciledByPos = new LinkedHashMap<>();

        for (RackColumnTopology col : columns) {
            List<Long> segPositions = col.segmentPosLongs();
            List<VirtualPatchEntry> preferred = new ArrayList<>();

            for (int segIdx = 0; segIdx < segPositions.size(); segIdx++) {
                long segPosLong = segPositions.get(segIdx);
                columnByPos.put(segPosLong, col);
                List<VirtualPatchEntry> prev = existing.get(segPosLong);
                if (prev != null) {
                    for (VirtualPatchEntry entry : prev) {
                        if (entry == null) {
                            continue;
                        }
                        preferred.add(new VirtualPatchEntry(
                                new RackSlotAddress(segIdx, entry.sourceSlot().unitIndex()),
                                entry.switchInstanceIndex(),
                                entry.downlinkPortIndex(),
                                entry.negotiatedMbps(),
                                entry.vlanId()
                        ));
                    }
                }
            }

            // Record switch operational roles per physical segment position & unit index.
            for (RackColumnSwitchInfo sw : col.switches()) {
                int segIdx = sw.slot().segmentIndex();
                if (segIdx < 0 || segIdx >= segPositions.size()) {
                    continue;
                }
                long segPosLong = segPositions.get(segIdx);
                SwitchMountRole[] roles = switchRolesByPos.computeIfAbsent(
                        segPosLong,
                        ignored -> new SwitchMountRole[RackColumnTopology.UNITS_PER_BLOCK]
                );
                roles[sw.slot().unitIndex()] = sw.role();
            }

            // Reconcile bindings against active ToR/MLAG switches while keeping relative unitIndex & VLAN.
            List<VirtualPatchEntry> reconciled = col.buildDefaultVirtualPatches(preferred);
            Map<Long, List<VirtualPatchEntry>> grouped = new HashMap<>();
            for (long segPosLong : segPositions) {
                grouped.put(segPosLong, new ArrayList<>());
            }
            for (VirtualPatchEntry entry : reconciled) {
                int segIdx = entry.sourceSlot().segmentIndex();
                if (segIdx < 0 || segIdx >= segPositions.size()) {
                    continue;
                }
                long segPosLong = segPositions.get(segIdx);
                grouped.get(segPosLong).add(toRelativeEntry(entry));
            }
            for (Map.Entry<Long, List<VirtualPatchEntry>> e : grouped.entrySet()) {
                reconciledByPos.put(e.getKey(), e.getValue().isEmpty() ? List.of() : List.copyOf(e.getValue()));
            }
        }

        return new ScanResult(
                List.copyOf(columns),
                Collections.unmodifiableMap(columnByPos),
                Collections.unmodifiableMap(switchRolesByPos),
                Collections.unmodifiableMap(reconciledByPos)
        );
    }

    /**
     * Converts any column-relative {@link VirtualPatchEntry} into a segment-local binding
     * ({@code segmentIndex = 0}, keeping {@code unitIndex}, switch, port, Mbps, and VLAN intact).
     */
    public static VirtualPatchEntry toRelativeEntry(VirtualPatchEntry entry) {
        if (entry.sourceSlot().segmentIndex() == 0) {
            return entry;
        }
        return new VirtualPatchEntry(
                new RackSlotAddress(0, entry.sourceSlot().unitIndex()),
                entry.switchInstanceIndex(),
                entry.downlinkPortIndex(),
                entry.negotiatedMbps(),
                entry.vlanId()
        );
    }

    /**
     * Extracts a {@code unitIndex -> vlanId} map from a list of segment-local patch bindings.
     */
    public static Map<Integer, Integer> extractUnitVlanMap(List<VirtualPatchEntry> relativeBindings) {
        if (relativeBindings == null || relativeBindings.isEmpty()) {
            return Map.of();
        }
        Map<Integer, Integer> map = new LinkedHashMap<>(relativeBindings.size() * 2);
        for (VirtualPatchEntry entry : relativeBindings) {
            if (entry != null) {
                map.put(entry.sourceSlot().unitIndex(), entry.vlanId());
            }
        }
        return map.isEmpty() ? Map.of() : Collections.unmodifiableMap(map);
    }
}
