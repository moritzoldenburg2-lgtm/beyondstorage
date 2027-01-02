package de.mts.beyondstorage.neoforge.fabric;

import de.mts.beyondstorage.core.fabric.FabricNode;
import de.mts.beyondstorage.core.rack.column.RackColumnId;
import de.mts.beyondstorage.core.rack.column.RackColumnSwitchInfo;
import de.mts.beyondstorage.core.rack.column.RackColumnTopology;
import de.mts.beyondstorage.core.rack.column.SwitchMountRole;
import de.mts.beyondstorage.core.rack.column.VirtualPatchEntry;
import de.mts.beyondstorage.core.routing.CompiledAclSnapshot;
import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * World-level, strictly event-driven cache of active {@link RackColumnTopology} instances across
 * dimensions. Never performs per-tick world scanning.
 */
public final class RackColumnManager {
    private static final class DimensionColumnState {
        final Map<RackColumnId, RackColumnTopology> columnsById = new LinkedHashMap<>();
        final Map<Long, RackColumnId> columnIdByPos = new HashMap<>();
        final Map<Long, SwitchMountRole[]> switchRolesByPos = new HashMap<>();
        final Map<Long, List<VirtualPatchEntry>> relativePatchesByPos = new HashMap<>();
    }

    private record SwitchNodeKey(String dimension, RackColumnId columnId, int switchInstanceIndex) {
    }

    private record ColumnGroupKey(String dimension, RackColumnId columnId) {
    }

    private final Map<String, DimensionColumnState> dimensions = new LinkedHashMap<>();
    // Secondary flat index supporting dimension-agnostic packed-pos lookups.
    private final Map<Long, String> dimensionByPackedPos = new HashMap<>();
    // Stable dimension-aware FabricNode IDs shared between buildFabricNodes() and CableTrayFabricBridge.
    private final Map<SwitchNodeKey, Integer> switchNodeIds = new HashMap<>();
    private final Map<ColumnGroupKey, Integer> columnGroupIds = new HashMap<>();
    private final Map<Long, CompiledAclSnapshot[]> routerAclByRackPos = new HashMap<>();
    private final Map<Long, long[]> routerMaxL3ByRackPos = new HashMap<>();
    private int nextFabricNodeId = 1;
    private int nextColumnGroupId = 0;

    private @Nullable FabricTopologyManager boundFabricManager;
    private @Nullable BiConsumer<ServerLevel, BlockPos> conflictLedRefreshCallback;

    public void bindFabricTopologyManager(@Nullable FabricTopologyManager fabricManager) {
        this.boundFabricManager = fabricManager;
    }

    public void setConflictLedRefreshCallback(@Nullable BiConsumer<ServerLevel, BlockPos> callback) {
        this.conflictLedRefreshCallback = callback;
    }

    /**
     * Hook for Wave 2B ({@code datagen-wiring}) to supply physical cable-tray strand edges into
     * the bound {@link FabricTopologyManager}.
     */
    public void registerPhysicalEdgeProvider(FabricTopologyManager.ExternalEdgeProvider provider) {
        FabricTopologyManager fabric = this.boundFabricManager;
        if (fabric != null) {
            fabric.addExternalEdgeProvider(provider);
        }
    }

    /**
     * Packs a {@link BlockPos} using {@link RackColumnId#packBlockPos(int, int, int)}.
     */
    public static long packPos(BlockPos pos) {
        return RackColumnId.packBlockPos(pos.getX(), pos.getY(), pos.getZ());
    }

    /**
     * Event-driven rebuild of the column(s) affected by a place, remove, rotate, or module edit
     * at {@code pos}. Updates reconciled per-segment patch bindings, marks the bound
     * {@link FabricTopologyManager} dirty, and refreshes LEDs only for racks whose conflict
     * standby state changed.
     */
    public synchronized RackColumnScannerLogic.ScanResult rebuildColumnAt(ServerLevel level, BlockPos pos) {
        String dimKey = level.dimension().identifier().toString();
        DimensionColumnState dimState = this.dimensions.computeIfAbsent(dimKey, ignored -> new DimensionColumnState());
        long targetPacked = packPos(pos);

        // Snapshot previous conflict flags and affected old column IDs before mutating cache.
        Set<RackColumnId> oldColumnIds = new HashSet<>();
        Set<Long> affectedPositions = new HashSet<>();
        affectedPositions.add(targetPacked);

        collectOldColumn(dimState, targetPacked, oldColumnIds, affectedPositions);
        if (pos.getY() - 1 >= RackColumnId.MIN_Y) {
            collectOldColumn(dimState, RackColumnId.packBlockPos(pos.getX(), pos.getY() - 1, pos.getZ()), oldColumnIds, affectedPositions);
        }
        if (pos.getY() + 1 <= RackColumnId.MAX_Y) {
            collectOldColumn(dimState, RackColumnId.packBlockPos(pos.getX(), pos.getY() + 1, pos.getZ()), oldColumnIds, affectedPositions);
        }

        Map<Long, boolean[]> prevStandbyByPos = new HashMap<>(affectedPositions.size() * 2);
        Map<Long, List<VirtualPatchEntry>> existingBindings = new HashMap<>(affectedPositions.size() * 2);
        for (long segPos : affectedPositions) {
            prevStandbyByPos.put(segPos, copyStandbyMask(dimState.switchRolesByPos.get(segPos)));
            List<VirtualPatchEntry> prevPatches = dimState.relativePatchesByPos.get(segPos);
            if (prevPatches != null && !prevPatches.isEmpty()) {
                existingBindings.put(segPos, prevPatches);
            }
        }

        RackColumnScannerLogic.SegmentProbe probe = (x, y, z) -> {
            BlockPos probePos = new BlockPos(x, y, z);
            if (!level.isLoaded(probePos)) {
                return null;
            }
            BlockState state = level.getBlockState(probePos);
            if (!(state.getBlock() instanceof IRackColumnMember)) {
                return null;
            }
            if (!(level.getBlockEntity(probePos) instanceof ServerRackBlockEntity rackBe)) {
                return null;
            }
            // Seed existing relative bindings from BE if cache was cold (e.g., chunk reload).
            long packed = RackColumnId.packBlockPos(x, y, z);
            if (!existingBindings.containsKey(packed)) {
                List<VirtualPatchEntry> bePatches = rackBe.getRelativePatchBindings();
                if (!bePatches.isEmpty()) {
                    existingBindings.put(packed, bePatches);
                }
            }
            return rackBe.buildColumnSegmentInput(state);
        };

        RackColumnScannerLogic.ScanResult scanResult = RackColumnScannerLogic.scanAndReconcileAt(
                pos.getX(), pos.getY(), pos.getZ(), probe, existingBindings
        );

        // Remove stale old columns and their flat mappings.
        for (RackColumnId oldId : oldColumnIds) {
            RackColumnTopology removed = dimState.columnsById.remove(oldId);
            if (removed != null) {
                for (long segPos : removed.segmentPosLongs()) {
                    dimState.columnIdByPos.remove(segPos);
                    dimState.switchRolesByPos.remove(segPos);
                    dimState.relativePatchesByPos.remove(segPos);
                    if (dimKey.equals(this.dimensionByPackedPos.get(segPos))) {
                        this.dimensionByPackedPos.remove(segPos);
                    }
                }
            }
        }
        // Also clear target pos explicitly in case it was removed without an active column entry.
        dimState.columnIdByPos.remove(targetPacked);
        dimState.switchRolesByPos.remove(targetPacked);
        dimState.relativePatchesByPos.remove(targetPacked);
        if (dimKey.equals(this.dimensionByPackedPos.get(targetPacked))) {
            this.dimensionByPackedPos.remove(targetPacked);
        }

        // Insert newly reconciled columns.
        for (RackColumnTopology col : scanResult.columns()) {
            RackColumnId colId = col.columnId();
            dimState.columnsById.put(colId, col);
            List<Long> segPositions = col.segmentPosLongs();
            for (long segPos : segPositions) {
                affectedPositions.add(segPos);
                dimState.columnIdByPos.put(segPos, colId);
                this.dimensionByPackedPos.put(segPos, dimKey);

                List<VirtualPatchEntry> patches = scanResult.relativePatchesForPos(segPos);
                dimState.relativePatchesByPos.put(segPos, patches);
            }
            for (RackColumnSwitchInfo sw : col.switches()) {
                int segIdx = sw.slot().segmentIndex();
                if (segIdx >= 0 && segIdx < segPositions.size()) {
                    long segPos = segPositions.get(segIdx);
                    SwitchMountRole[] roles = dimState.switchRolesByPos.computeIfAbsent(
                            segPos,
                            ignored -> new SwitchMountRole[RackColumnTopology.UNITS_PER_BLOCK]
                    );
                    roles[sw.slot().unitIndex()] = sw.role();
                }
            }
        }

        // Persist reconciled relative bindings back onto loaded rack BlockEntities and refresh changed LEDs.
        BiConsumer<ServerLevel, BlockPos> ledRefresh = this.conflictLedRefreshCallback;
        for (long segPos : affectedPositions) {
            BlockPos segBlockPos = new BlockPos(
                    RackColumnId.unpackX(segPos),
                    RackColumnId.unpackY(segPos),
                    RackColumnId.unpackZ(segPos)
            );
            if (!level.isLoaded(segBlockPos)) {
                continue;
            }
            if (level.getBlockEntity(segBlockPos) instanceof ServerRackBlockEntity rackBe) {
                List<VirtualPatchEntry> reconciled = dimState.relativePatchesByPos.get(segPos);
                if (reconciled != null) {
                    rackBe.applyReconciledColumnPatches(reconciled);
                }
                boolean[] before = prevStandbyByPos.get(segPos);
                boolean[] after = copyStandbyMask(dimState.switchRolesByPos.get(segPos));
                if (ledRefresh != null && !java.util.Arrays.equals(before, after)) {
                    ledRefresh.accept(level, segBlockPos);
                }
            }
        }

        if (dimState.columnsById.isEmpty()) {
            this.dimensions.remove(dimKey);
        }

        markFabricDirty();
        return scanResult;
    }

    public synchronized @Nullable RackColumnTopology getColumnForRack(long packedPos) {
        String dimKey = this.dimensionByPackedPos.get(packedPos);
        return dimKey == null ? null : getColumnForRack(dimKey, packedPos);
    }

    public synchronized @Nullable RackColumnTopology getColumnForRack(String dimension, long packedPos) {
        DimensionColumnState dimState = this.dimensions.get(dimension);
        if (dimState == null) {
            return null;
        }
        RackColumnId colId = dimState.columnIdByPos.get(packedPos);
        return colId == null ? null : dimState.columnsById.get(colId);
    }

    public synchronized @Nullable SwitchMountRole getSwitchRole(long packedPos, int unitIndex) {
        String dimKey = this.dimensionByPackedPos.get(packedPos);
        return dimKey == null ? null : getSwitchRole(dimKey, packedPos, unitIndex);
    }

    public synchronized @Nullable SwitchMountRole getSwitchRole(String dimension, long packedPos, int unitIndex) {
        if (unitIndex < 0 || unitIndex >= RackColumnTopology.UNITS_PER_BLOCK) {
            return null;
        }
        DimensionColumnState dimState = this.dimensions.get(dimension);
        if (dimState == null) {
            return null;
        }
        SwitchMountRole[] roles = dimState.switchRolesByPos.get(packedPos);
        return roles == null ? null : roles[unitIndex];
    }

    public synchronized boolean isUnitConflictStandby(long packedPos, int unitIndex) {
        return getSwitchRole(packedPos, unitIndex) == SwitchMountRole.CONFLICT_STANDBY;
    }

    public synchronized boolean isUnitConflictStandby(String dimension, long packedPos, int unitIndex) {
        return getSwitchRole(dimension, packedPos, unitIndex) == SwitchMountRole.CONFLICT_STANDBY;
    }

    public synchronized boolean hasConflictStandbySwitch(long packedPos) {
        String dimKey = this.dimensionByPackedPos.get(packedPos);
        if (dimKey == null) {
            return false;
        }
        DimensionColumnState dimState = this.dimensions.get(dimKey);
        if (dimState == null) {
            return false;
        }
        SwitchMountRole[] roles = dimState.switchRolesByPos.get(packedPos);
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

    public synchronized List<VirtualPatchEntry> getRelativePatchesForRack(long packedPos) {
        String dimKey = this.dimensionByPackedPos.get(packedPos);
        if (dimKey == null) {
            return List.of();
        }
        DimensionColumnState dimState = this.dimensions.get(dimKey);
        if (dimState == null) {
            return List.of();
        }
        List<VirtualPatchEntry> list = dimState.relativePatchesByPos.get(packedPos);
        return list == null ? List.of() : list;
    }

    public synchronized void removeRack(long packedPos) {
        String dimKey = this.dimensionByPackedPos.remove(packedPos);
        if (dimKey == null) {
            return;
        }
        DimensionColumnState dimState = this.dimensions.get(dimKey);
        if (dimState == null) {
            return;
        }
        RackColumnId colId = dimState.columnIdByPos.remove(packedPos);
        dimState.switchRolesByPos.remove(packedPos);
        dimState.relativePatchesByPos.remove(packedPos);
        if (colId != null) {
            RackColumnTopology removed = dimState.columnsById.remove(colId);
            if (removed != null) {
                for (long segPos : removed.segmentPosLongs()) {
                    if (segPos != packedPos) {
                        dimState.columnIdByPos.remove(segPos);
                        dimState.switchRolesByPos.remove(segPos);
                        dimState.relativePatchesByPos.remove(segPos);
                        if (dimKey.equals(this.dimensionByPackedPos.get(segPos))) {
                            this.dimensionByPackedPos.remove(segPos);
                        }
                    }
                }
            }
        }
        if (dimState.columnsById.isEmpty()) {
            this.dimensions.remove(dimKey);
        }
        markFabricDirty();
    }

    public synchronized Collection<RackColumnTopology> getColumns() {
        List<RackColumnTopology> all = new ArrayList<>();
        for (DimensionColumnState dimState : this.dimensions.values()) {
            all.addAll(dimState.columnsById.values());
        }
        return Collections.unmodifiableList(all);
    }

    public synchronized Collection<RackColumnTopology> getColumns(String dimension) {
        DimensionColumnState dimState = this.dimensions.get(dimension);
        if (dimState == null || dimState.columnsById.isEmpty()) {
            return List.of();
        }
        return List.copyOf(dimState.columnsById.values());
    }

    public synchronized int getColumnCount() {
        int total = 0;
        for (DimensionColumnState dimState : this.dimensions.values()) {
            total += dimState.columnsById.size();
        }
        return total;
    }

    /**
     * Resolves a stable non-negative group ID ({@code 0, 1, 2, ...}) for any registered
     * {@link RackColumnId} regardless of whether an active switch is installed yet.
     * Returns {@code -1} only if no column is registered for {@code (dimension, packedRackPos)}.
     */
    public synchronized int resolveColumnGroupIdForRack(String dimension, long packedRackPos) {
        DimensionColumnState dimState = this.dimensions.get(dimension);
        if (dimState == null) {
            return -1;
        }
        RackColumnId colId = dimState.columnIdByPos.get(packedRackPos);
        if (colId == null) {
            return -1;
        }
        ColumnGroupKey key = new ColumnGroupKey(dimension, colId);
        Integer existing = this.columnGroupIds.get(key);
        if (existing != null) {
            return existing;
        }
        int allocated = this.nextColumnGroupId++;
        this.columnGroupIds.put(key, allocated);
        return allocated;
    }

    /**
     * Resolves the stable {@link FabricNode} ID of the primary active ToR switch serving the rack
     * at {@code (dimension, packedRackPos)}, or {@code -1} if no active ToR switch exists there.
     */
    public synchronized int resolvePrimaryNodeIdForRack(String dimension, long packedRackPos) {
        DimensionColumnState dimState = this.dimensions.get(dimension);
        if (dimState == null) {
            return -1;
        }
        RackColumnId colId = dimState.columnIdByPos.get(packedRackPos);
        if (colId == null) {
            return -1;
        }
        RackColumnTopology col = dimState.columnsById.get(colId);
        if (col == null || col.activeTorSwitches().isEmpty()) {
            return -1;
        }
        RackColumnSwitchInfo primary = col.activeTorSwitches().getFirst();
        return getOrAllocateSwitchNodeId(dimension, colId, primary.switchInstanceIndex());
    }

    /**
     * Dimension-agnostic overload resolving via the flat packed-pos index.
     */
    public synchronized int resolvePrimaryNodeIdForRack(long packedRackPos) {
        String dimKey = this.dimensionByPackedPos.get(packedRackPos);
        return dimKey == null ? -1 : resolvePrimaryNodeIdForRack(dimKey, packedRackPos);
    }

    /**
     * Returns the stable {@link FabricNode} ID of the primary active ToR switch for the given
     * column, or {@code -1} if the column is absent or isolated (no active ToR switch).
     */
    public synchronized int getFabricNodeIdForColumn(String dimension, RackColumnId columnId) {
        DimensionColumnState dimState = this.dimensions.get(dimension);
        if (dimState == null) {
            return -1;
        }
        RackColumnTopology col = dimState.columnsById.get(columnId);
        if (col == null || col.activeTorSwitches().isEmpty()) {
            return -1;
        }
        RackColumnSwitchInfo primary = col.activeTorSwitches().getFirst();
        return getOrAllocateSwitchNodeId(dimension, columnId, primary.switchInstanceIndex());
    }

    /**
     * Returns the stable {@link FabricNode} ID for a specific active switch instance in a column,
     * or {@code -1} if not found.
     */
    public synchronized int getFabricNodeIdForSwitch(String dimension, RackColumnId columnId, int switchInstanceIndex) {
        DimensionColumnState dimState = this.dimensions.get(dimension);
        if (dimState == null) {
            return -1;
        }
        RackColumnTopology col = dimState.columnsById.get(columnId);
        if (col == null) {
            return -1;
        }
        for (RackColumnSwitchInfo sw : col.activeTorSwitches()) {
            if (sw.switchInstanceIndex() == switchInstanceIndex) {
                return getOrAllocateSwitchNodeId(dimension, columnId, switchInstanceIndex);
            }
        }
        return -1;
    }

    private int getOrAllocateSwitchNodeId(String dimension, RackColumnId columnId, int switchInstanceIndex) {
        SwitchNodeKey key = new SwitchNodeKey(dimension, columnId, switchInstanceIndex);
        Integer existing = this.switchNodeIds.get(key);
        if (existing != null) {
            return existing;
        }
        int allocated = this.nextFabricNodeId++;
        this.switchNodeIds.put(key, allocated);
        return allocated;
    }

    /**
     * Stores the compiled {@link CompiledAclSnapshot} and aggregate L3 throughput cap for a
     * {@code CORE_L3} router installed at {@code (packedRackPos, unitIndex)}.
     */
    public synchronized void setRouterCompiledAcl(
            long packedRackPos,
            int unitIndex,
            @Nullable CompiledAclSnapshot aclSnapshot,
            long maxL3Mbps
    ) {
        if (unitIndex < 0 || unitIndex >= RackColumnTopology.UNITS_PER_BLOCK) {
            return;
        }
        CompiledAclSnapshot[] arr = this.routerAclByRackPos.computeIfAbsent(
                packedRackPos, ignored -> new CompiledAclSnapshot[RackColumnTopology.UNITS_PER_BLOCK]
        );
        arr[unitIndex] = (aclSnapshot == null) ? CompiledAclSnapshot.DEFAULT_DENY : aclSnapshot;
        if (maxL3Mbps > 0L) {
            long[] caps = this.routerMaxL3ByRackPos.computeIfAbsent(
                    packedRackPos, ignored -> new long[RackColumnTopology.UNITS_PER_BLOCK]
            );
            caps[unitIndex] = maxL3Mbps;
        }
        markFabricDirty();
    }

    public synchronized CompiledAclSnapshot getRouterCompiledAcl(long packedRackPos, int unitIndex) {
        if (unitIndex < 0 || unitIndex >= RackColumnTopology.UNITS_PER_BLOCK) {
            return CompiledAclSnapshot.DEFAULT_DENY;
        }
        CompiledAclSnapshot[] arr = this.routerAclByRackPos.get(packedRackPos);
        if (arr == null || arr[unitIndex] == null) {
            return CompiledAclSnapshot.DEFAULT_DENY;
        }
        return arr[unitIndex];
    }

    public synchronized long getRouterMaxL3Mbps(long packedRackPos, int unitIndex) {
        if (unitIndex < 0 || unitIndex >= RackColumnTopology.UNITS_PER_BLOCK) {
            return 0L;
        }
        long[] caps = this.routerMaxL3ByRackPos.get(packedRackPos);
        return (caps == null) ? 0L : caps[unitIndex];
    }

    /**
     * Resolves the stable {@link FabricNode} ID for a specific rack unit ({@code baseU}) if it
     * corresponds to an active switch or {@code CORE_L3} router in its column.
     */
    public synchronized int getFabricNodeIdForRackUnit(long packedRackPos, int unitIndex) {
        String dimKey = this.dimensionByPackedPos.get(packedRackPos);
        if (dimKey == null) {
            return -1;
        }
        DimensionColumnState dimState = this.dimensions.get(dimKey);
        if (dimState == null) {
            return -1;
        }
        RackColumnId colId = dimState.columnIdByPos.get(packedRackPos);
        if (colId == null) {
            return -1;
        }
        RackColumnTopology col = dimState.columnsById.get(colId);
        if (col == null) {
            return -1;
        }
        List<Long> segPositions = col.segmentPosLongs();
        for (RackColumnSwitchInfo sw : col.activeTorSwitches()) {
            int segIdx = sw.slot().segmentIndex();
            if (segIdx >= 0 && segIdx < segPositions.size()
                    && segPositions.get(segIdx) == packedRackPos
                    && sw.slot().unitIndex() == unitIndex) {
                return getOrAllocateSwitchNodeId(dimKey, colId, sw.switchInstanceIndex());
            }
        }
        return -1;
    }

    /**
     * Builds {@link FabricNode} descriptors for every active ToR/MLAG switch across cached
     * columns using stable dimension-aware node IDs shared with {@link #resolvePrimaryNodeIdForRack}.
     * All {@code CORE_L3} routers attach their {@link CompiledAclSnapshot} (defaulting to
     * {@link CompiledAclSnapshot#DEFAULT_DENY}).
     */
    public synchronized List<FabricNode> buildFabricNodes() {
        List<FabricNode> nodes = new ArrayList<>();
        int colIdx = 0;
        for (Map.Entry<String, DimensionColumnState> dimEntry : this.dimensions.entrySet()) {
            String dimKey = dimEntry.getKey();
            for (RackColumnTopology col : dimEntry.getValue().columnsById.values()) {
                RackColumnId colId = col.columnId();
                List<Long> segPositions = col.segmentPosLongs();
                for (RackColumnSwitchInfo sw : col.activeTorSwitches()) {
                    int nodeId = getOrAllocateSwitchNodeId(dimKey, colId, sw.switchInstanceIndex());
                    long backplane = sw.downlinkBackplaneMbps();
                    if (sw.isL3Router()) {
                        int segIdx = sw.slot().segmentIndex();
                        long segPos = (segIdx >= 0 && segIdx < segPositions.size()) ? segPositions.get(segIdx) : 0L;
                        int unitIdx = sw.slot().unitIndex();
                        long overrideCap = getRouterMaxL3Mbps(segPos, unitIdx);
                        long fallbackCap = (sw.uplinkPorts() > 0)
                                ? (long) sw.uplinkPorts() * (long) sw.linkClassMbps()
                                : sw.linkClassMbps();
                        long l3Cap = (overrideCap > 0L) ? overrideCap : fallbackCap;
                        CompiledAclSnapshot acl = getRouterCompiledAcl(segPos, unitIdx);
                        nodes.add(new FabricNode(nodeId, colIdx, true, backplane, l3Cap).withCompiledAcl(acl));
                    } else {
                        nodes.add(new FabricNode(nodeId, colIdx, false, backplane, 0L));
                    }
                }
                colIdx++;
            }
        }
        return nodes;
    }

    public synchronized void clear() {
        this.dimensions.clear();
        this.dimensionByPackedPos.clear();
        this.switchNodeIds.clear();
        this.columnGroupIds.clear();
        this.routerAclByRackPos.clear();
        this.routerMaxL3ByRackPos.clear();
        this.nextFabricNodeId = 1;
        this.nextColumnGroupId = 0;
        markFabricDirty();
    }

    private void markFabricDirty() {
        FabricTopologyManager fabric = this.boundFabricManager;
        if (fabric != null) {
            fabric.markDirty();
        }
    }

    private static void collectOldColumn(
            DimensionColumnState dimState,
            long packedPos,
            Set<RackColumnId> oldColumnIds,
            Set<Long> affectedPositions
    ) {
        RackColumnId colId = dimState.columnIdByPos.get(packedPos);
        if (colId == null) {
            return;
        }
        oldColumnIds.add(colId);
        RackColumnTopology col = dimState.columnsById.get(colId);
        if (col != null) {
            affectedPositions.addAll(col.segmentPosLongs());
        }
    }

    private static boolean[] copyStandbyMask(SwitchMountRole @Nullable [] roles) {
        boolean[] mask = new boolean[RackColumnTopology.UNITS_PER_BLOCK];
        if (roles == null) {
            return mask;
        }
        for (int i = 0; i < RackColumnTopology.UNITS_PER_BLOCK; i++) {
            mask[i] = (roles[i] == SwitchMountRole.CONFLICT_STANDBY);
        }
        return mask;
    }
}
