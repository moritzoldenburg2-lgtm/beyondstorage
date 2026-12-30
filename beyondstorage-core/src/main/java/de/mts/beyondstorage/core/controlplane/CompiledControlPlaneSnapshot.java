package de.mts.beyondstorage.core.controlplane;

import de.mts.beyondstorage.core.fabric.FabricSnapshot;
import de.mts.beyondstorage.core.routing.CompiledAclSnapshot;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Immutable compiled control-plane snapshot backed by primitive open-addressing hash tables
 * so all hot-path runtime lookups execute in O(1) time with strictly zero heap allocations.
 */
public final class CompiledControlPlaneSnapshot {
    public static final byte REACH_LOCAL = 0;
    public static final byte REACH_ROUTED = 1;
    public static final byte REACH_UNREACHABLE = 2;

    private static final int[] EMPTY_INTS = new int[0];

    public static final CompiledControlPlaneSnapshot EMPTY = new CompiledControlPlaneSnapshot(
            LongIntMap.EMPTY,
            LongIntMap.EMPTY,
            LongIntMap.EMPTY,
            LongIntMap.EMPTY,
            LongBoolMap.EMPTY,
            LongBoolMap.EMPTY,
            LongBoolMap.EMPTY,
            LongBoolMap.EMPTY,
            LongLongMap.EMPTY,
            PortStatusMap.EMPTY,
            IntObjMap.empty(),
            IntLongMap.EMPTY,
            LongPairLongMap.EMPTY,
            Map.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            FabricSnapshot.EMPTY,
            CompiledAclSnapshot.DEFAULT_DENY,
            Map.of(),
            Map.of(),
            Map.of(),
            Map.of(),
            (src, dst, perm, keyIdx, optItemId) -> new RouteTraceResult(
                    false, RouteDiagnosticCode.UNKNOWN_ENDPOINT, 0L, 0, 0, 0, List.of()
            )
    );

    @FunctionalInterface
    interface RouteTracer {
        RouteTraceResult trace(
                long srcDeviceNodeId,
                long dstDeviceNodeId,
                int requiredPermissionBit,
                int keyIndex,
                String optionalItemId
        );
    }

    // Hot-path primitive tables (0 allocations on lookup)
    private final LongIntMap endpointVlan;
    private final LongIntMap endpointSubnetId;
    private final LongIntMap endpointIpv4;
    private final LongIntMap endpointL2Component;
    private final LongBoolMap endpointHasL3Gateway;
    private final LongBoolMap deviceOnline;
    private final LongBoolMap devicePoePowered;
    private final LongBoolMap endpointIpConflict;
    private final LongLongMap endpointAccessMbps;
    private final PortStatusMap portStatuses;
    // Key: (srcVlan << 16) | dstVlan -> array of CompiledAclSnapshot along the L3 path (empty if unreachable)
    private final IntObjMap<CompiledAclSnapshot[]> l3PathAcls;
    // Key: (srcVlan << 16) | dstVlan -> bottleneck Mbps of L3 route (router caps + inter-router links + route ACL cap)
    private final IntLongMap l3PathMbps;
    // Exact precomputed (srcDeviceNodeId, dstDeviceNodeId) -> bottleneck Mbps
    private final LongPairLongMap exactPairMbps;

    // Slow-path read-only diagnostic / UI views
    private final Map<PortEndpoint, PortOperationalStatus> allPortStatuses;
    private final List<CompiledIpLease> ipLeases;
    private final List<MacFdbEntry> macFdbEntries;
    private final List<PhysicalPortLink> activeLinks;
    private final List<PhysicalPortLink> nativeVlanMismatchLinks;
    private final FabricSnapshot fabricSnapshot;
    private final CompiledAclSnapshot mergedAclSnapshot;
    private final Map<Long, CompiledAclSnapshot> routerAclSnapshots;
    private final Map<Long, int[]> routerSubnetIds;
    private final Map<Integer, Set<Long>> connectedDevicesByVlan;
    private final Map<Long, Long> poeUsedFeBySwitch;
    private final RouteTracer routeTracer;

    CompiledControlPlaneSnapshot(
            LongIntMap endpointVlan,
            LongIntMap endpointSubnetId,
            LongIntMap endpointIpv4,
            LongIntMap endpointL2Component,
            LongBoolMap deviceOnline,
            LongBoolMap devicePoePowered,
            LongBoolMap endpointIpConflict,
            LongLongMap endpointAccessMbps,
            PortStatusMap portStatuses,
            IntObjMap<CompiledAclSnapshot[]> l3PathAcls,
            IntLongMap l3PathMbps,
            LongPairLongMap exactPairMbps,
            Map<PortEndpoint, PortOperationalStatus> allPortStatuses,
            List<CompiledIpLease> ipLeases,
            List<MacFdbEntry> macFdbEntries,
            List<PhysicalPortLink> activeLinks,
            List<PhysicalPortLink> nativeVlanMismatchLinks,
            FabricSnapshot fabricSnapshot,
            CompiledAclSnapshot mergedAclSnapshot,
            Map<Long, CompiledAclSnapshot> routerAclSnapshots,
            Map<Long, int[]> routerSubnetIds,
            Map<Integer, Set<Long>> connectedDevicesByVlan,
            Map<Long, Long> poeUsedFeBySwitch,
            RouteTracer routeTracer
    ) {
        this(
                endpointVlan,
                endpointSubnetId,
                endpointIpv4,
                endpointL2Component,
                LongBoolMap.EMPTY,
                deviceOnline,
                devicePoePowered,
                endpointIpConflict,
                endpointAccessMbps,
                portStatuses,
                l3PathAcls,
                l3PathMbps,
                exactPairMbps,
                allPortStatuses,
                ipLeases,
                macFdbEntries,
                activeLinks,
                nativeVlanMismatchLinks,
                fabricSnapshot,
                mergedAclSnapshot,
                routerAclSnapshots,
                routerSubnetIds,
                connectedDevicesByVlan,
                poeUsedFeBySwitch,
                routeTracer
        );
    }

    CompiledControlPlaneSnapshot(
            LongIntMap endpointVlan,
            LongIntMap endpointSubnetId,
            LongIntMap endpointIpv4,
            LongIntMap endpointL2Component,
            LongBoolMap endpointHasL3Gateway,
            LongBoolMap deviceOnline,
            LongBoolMap devicePoePowered,
            LongBoolMap endpointIpConflict,
            LongLongMap endpointAccessMbps,
            PortStatusMap portStatuses,
            IntObjMap<CompiledAclSnapshot[]> l3PathAcls,
            IntLongMap l3PathMbps,
            LongPairLongMap exactPairMbps,
            Map<PortEndpoint, PortOperationalStatus> allPortStatuses,
            List<CompiledIpLease> ipLeases,
            List<MacFdbEntry> macFdbEntries,
            List<PhysicalPortLink> activeLinks,
            List<PhysicalPortLink> nativeVlanMismatchLinks,
            FabricSnapshot fabricSnapshot,
            CompiledAclSnapshot mergedAclSnapshot,
            Map<Long, CompiledAclSnapshot> routerAclSnapshots,
            Map<Long, int[]> routerSubnetIds,
            Map<Integer, Set<Long>> connectedDevicesByVlan,
            Map<Long, Long> poeUsedFeBySwitch,
            RouteTracer routeTracer
    ) {
        this.endpointVlan = endpointVlan;
        this.endpointSubnetId = endpointSubnetId;
        this.endpointIpv4 = endpointIpv4;
        this.endpointL2Component = endpointL2Component;
        this.endpointHasL3Gateway = endpointHasL3Gateway == null ? LongBoolMap.EMPTY : endpointHasL3Gateway;
        this.deviceOnline = deviceOnline;
        this.devicePoePowered = devicePoePowered;
        this.endpointIpConflict = endpointIpConflict;
        this.endpointAccessMbps = endpointAccessMbps;
        this.portStatuses = portStatuses;
        this.l3PathAcls = l3PathAcls;
        this.l3PathMbps = l3PathMbps;
        this.exactPairMbps = exactPairMbps;
        this.allPortStatuses = Collections.unmodifiableMap(new LinkedHashMap<>(allPortStatuses));
        this.ipLeases = List.copyOf(ipLeases);
        this.macFdbEntries = List.copyOf(macFdbEntries);
        this.activeLinks = List.copyOf(activeLinks);
        this.nativeVlanMismatchLinks = List.copyOf(nativeVlanMismatchLinks);
        this.fabricSnapshot = fabricSnapshot == null ? FabricSnapshot.EMPTY : fabricSnapshot;
        this.mergedAclSnapshot = mergedAclSnapshot == null ? CompiledAclSnapshot.DEFAULT_DENY : mergedAclSnapshot;
        this.routerAclSnapshots = Collections.unmodifiableMap(new LinkedHashMap<>(routerAclSnapshots));
        Map<Long, int[]> subnetCopy = new LinkedHashMap<>(routerSubnetIds.size());
        for (Map.Entry<Long, int[]> entry : routerSubnetIds.entrySet()) {
            int[] arr = entry.getValue();
            subnetCopy.put(entry.getKey(), (arr == null || arr.length == 0) ? EMPTY_INTS : arr.clone());
        }
        this.routerSubnetIds = Collections.unmodifiableMap(subnetCopy);
        this.connectedDevicesByVlan = Collections.unmodifiableMap(new LinkedHashMap<>(connectedDevicesByVlan));
        this.poeUsedFeBySwitch = Collections.unmodifiableMap(new LinkedHashMap<>(poeUsedFeBySwitch));
        this.routeTracer = routeTracer;
    }

    // -------------------------------------------------------------------------
    // Hot-path zero-allocation lookups
    // -------------------------------------------------------------------------

    /**
     * Returns the resolved VLAN ID for {@code deviceNodeId}, or {@code 0} if unpatched/unknown.
     * Zero allocations.
     */
    public int getEndpointVlan(long deviceNodeId) {
        return this.endpointVlan.getOrDefault(deviceNodeId, 0);
    }

    /**
     * Returns the resolved subnet ID for {@code deviceNodeId}, or {@code 0} if none.
     * Zero allocations.
     */
    public int getEndpointSubnetId(long deviceNodeId) {
        return this.endpointSubnetId.getOrDefault(deviceNodeId, 0);
    }

    /**
     * Returns the assigned packed IPv4 address for {@code deviceNodeId}, or {@code 0} if unassigned.
     * Zero allocations.
     */
    public int getEndpointIpv4(long deviceNodeId) {
        return this.endpointIpv4.getOrDefault(deviceNodeId, 0);
    }

    /**
     * Returns {@code true} if {@code deviceNodeId} is online (locally powered or PoE-powered).
     * Zero allocations.
     */
    public boolean isDeviceOnline(long deviceNodeId) {
        return this.deviceOnline.getOrDefault(deviceNodeId, false);
    }

    /**
     * Returns {@code true} if {@code deviceNodeId} receives valid PoE power from an active PSE switch.
     * Zero allocations.
     */
    public boolean isDevicePoePowered(long deviceNodeId) {
        return this.devicePoePowered.getOrDefault(deviceNodeId, false);
    }

    /**
     * Returns the derived operational status for {@code (deviceNodeId, portIndex)}, or
     * {@link PortOperationalStatus#UNPATCHED} if unknown. Zero allocations.
     */
    public PortOperationalStatus getPortStatus(long deviceNodeId, int portIndex) {
        PortOperationalStatus status = this.portStatuses.get(deviceNodeId, portIndex);
        return status == null ? PortOperationalStatus.UNPATCHED : status;
    }

    /**
     * Returns whether {@code srcDeviceNodeId} can reach {@code dstStorageDeviceNodeId} for the given
     * {@code requiredPermissionBit} and storage {@code keyIndex}.
     * Zero allocations.
     */
    public boolean canReachStorage(
            long srcDeviceNodeId,
            long dstStorageDeviceNodeId,
            int requiredPermissionBit,
            int keyIndex
    ) {
        if (!this.deviceOnline.getOrDefault(srcDeviceNodeId, false)
                || !this.deviceOnline.getOrDefault(dstStorageDeviceNodeId, false)) {
            return false;
        }
        int srcVlan = this.endpointVlan.getOrDefault(srcDeviceNodeId, 0);
        int dstVlan = this.endpointVlan.getOrDefault(dstStorageDeviceNodeId, 0);
        if (srcVlan <= 0 || dstVlan <= 0) {
            return false;
        }
        if (srcVlan == dstVlan) {
            int srcComp = this.endpointL2Component.getOrDefault(srcDeviceNodeId, -1);
            int dstComp = this.endpointL2Component.getOrDefault(dstStorageDeviceNodeId, -1);
            return srcComp >= 0 && srcComp == dstComp;
        }
        // Cross-VLAN L3: conflicted or subnetless endpoints are isolated from L3.
        if (this.endpointIpConflict.getOrDefault(srcDeviceNodeId, false)
                || this.endpointIpConflict.getOrDefault(dstStorageDeviceNodeId, false)) {
            return false;
        }
        if (this.endpointSubnetId.getOrDefault(srcDeviceNodeId, 0) <= 0
                || this.endpointSubnetId.getOrDefault(dstStorageDeviceNodeId, 0) <= 0) {
            return false;
        }
        if (!this.endpointHasL3Gateway.getOrDefault(srcDeviceNodeId, false)
                || !this.endpointHasL3Gateway.getOrDefault(dstStorageDeviceNodeId, false)) {
            return false;
        }
        int pairKey = packVlanPair(srcVlan, dstVlan);
        CompiledAclSnapshot[] pathAcls = this.l3PathAcls.get(pairKey);
        if (pathAcls == null || pathAcls.length == 0) {
            return false;
        }
        for (int i = 0; i < pathAcls.length; i++) {
            if (!pathAcls[i].hasPermission(srcVlan, dstVlan, keyIndex, requiredPermissionBit)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns the effective transfer bandwidth in Mbps between {@code srcDeviceNodeId} and
     * {@code dstStorageDeviceNodeId}, or {@code 0L} if unreachable. Zero allocations.
     */
    public long getEffectiveTransferMbps(long srcDeviceNodeId, long dstStorageDeviceNodeId) {
        if (!this.deviceOnline.getOrDefault(srcDeviceNodeId, false)
                || !this.deviceOnline.getOrDefault(dstStorageDeviceNodeId, false)) {
            return 0L;
        }
        int srcVlan = this.endpointVlan.getOrDefault(srcDeviceNodeId, 0);
        int dstVlan = this.endpointVlan.getOrDefault(dstStorageDeviceNodeId, 0);
        if (srcVlan <= 0 || dstVlan <= 0) {
            return 0L;
        }
        if (srcVlan == dstVlan) {
            int srcComp = this.endpointL2Component.getOrDefault(srcDeviceNodeId, -1);
            int dstComp = this.endpointL2Component.getOrDefault(dstStorageDeviceNodeId, -1);
            if (srcComp < 0 || srcComp != dstComp) {
                return 0L;
            }
            long exact = this.exactPairMbps.getOrDefault(srcDeviceNodeId, dstStorageDeviceNodeId, -1L);
            if (exact >= 0L) {
                return exact;
            }
            long srcMbps = this.endpointAccessMbps.getOrDefault(srcDeviceNodeId, 0L);
            long dstMbps = this.endpointAccessMbps.getOrDefault(dstStorageDeviceNodeId, 0L);
            return Math.min(srcMbps, dstMbps);
        }
        if (this.endpointIpConflict.getOrDefault(srcDeviceNodeId, false)
                || this.endpointIpConflict.getOrDefault(dstStorageDeviceNodeId, false)) {
            return 0L;
        }
        if (this.endpointSubnetId.getOrDefault(srcDeviceNodeId, 0) <= 0
                || this.endpointSubnetId.getOrDefault(dstStorageDeviceNodeId, 0) <= 0) {
            return 0L;
        }
        if (!this.endpointHasL3Gateway.getOrDefault(srcDeviceNodeId, false)
                || !this.endpointHasL3Gateway.getOrDefault(dstStorageDeviceNodeId, false)) {
            return 0L;
        }
        int pairKey = packVlanPair(srcVlan, dstVlan);
        CompiledAclSnapshot[] pathAcls = this.l3PathAcls.get(pairKey);
        if (pathAcls == null || pathAcls.length == 0) {
            return 0L;
        }
        long routeCap = this.l3PathMbps.getOrDefault(pairKey, 0L);
        if (routeCap <= 0L) {
            return 0L;
        }
        long minAclCap = routeCap;
        for (int i = 0; i < pathAcls.length; i++) {
            CompiledAclSnapshot acl = pathAcls[i];
            if (!acl.hasAnyTransitPermission(srcVlan, dstVlan)) {
                return 0L;
            }
            long cap = acl.getRouteBandwidthCapMbps(srcVlan, dstVlan);
            if (cap < minAclCap) {
                minAclCap = cap;
            }
        }
        long exact = this.exactPairMbps.getOrDefault(srcDeviceNodeId, dstStorageDeviceNodeId, -1L);
        if (exact >= 0L) {
            return Math.min(exact, minAclCap);
        }
        long srcMbps = this.endpointAccessMbps.getOrDefault(srcDeviceNodeId, 0L);
        long dstMbps = this.endpointAccessMbps.getOrDefault(dstStorageDeviceNodeId, 0L);
        return Math.min(Math.min(srcMbps, dstMbps), minAclCap);
    }

    /**
     * Returns {@link #REACH_LOCAL}, {@link #REACH_ROUTED}, or {@link #REACH_UNREACHABLE}.
     * Zero allocations.
     */
    public byte getReachabilityKind(long srcDeviceNodeId, long dstStorageDeviceNodeId) {
        if (!this.deviceOnline.getOrDefault(srcDeviceNodeId, false)
                || !this.deviceOnline.getOrDefault(dstStorageDeviceNodeId, false)) {
            return REACH_UNREACHABLE;
        }
        int srcVlan = this.endpointVlan.getOrDefault(srcDeviceNodeId, 0);
        int dstVlan = this.endpointVlan.getOrDefault(dstStorageDeviceNodeId, 0);
        if (srcVlan <= 0 || dstVlan <= 0) {
            return REACH_UNREACHABLE;
        }
        if (srcVlan == dstVlan) {
            int srcComp = this.endpointL2Component.getOrDefault(srcDeviceNodeId, -1);
            int dstComp = this.endpointL2Component.getOrDefault(dstStorageDeviceNodeId, -1);
            return (srcComp >= 0 && srcComp == dstComp) ? REACH_LOCAL : REACH_UNREACHABLE;
        }
        if (this.endpointIpConflict.getOrDefault(srcDeviceNodeId, false)
                || this.endpointIpConflict.getOrDefault(dstStorageDeviceNodeId, false)) {
            return REACH_UNREACHABLE;
        }
        if (this.endpointSubnetId.getOrDefault(srcDeviceNodeId, 0) <= 0
                || this.endpointSubnetId.getOrDefault(dstStorageDeviceNodeId, 0) <= 0) {
            return REACH_UNREACHABLE;
        }
        if (!this.endpointHasL3Gateway.getOrDefault(srcDeviceNodeId, false)
                || !this.endpointHasL3Gateway.getOrDefault(dstStorageDeviceNodeId, false)) {
            return REACH_UNREACHABLE;
        }
        int pairKey = packVlanPair(srcVlan, dstVlan);
        CompiledAclSnapshot[] pathAcls = this.l3PathAcls.get(pairKey);
        if (pathAcls == null || pathAcls.length == 0) {
            return REACH_UNREACHABLE;
        }
        for (int i = 0; i < pathAcls.length; i++) {
            if (!pathAcls[i].hasAnyPermission(srcVlan, dstVlan)) {
                return REACH_UNREACHABLE;
            }
        }
        return REACH_ROUTED;
    }

    // -------------------------------------------------------------------------
    // Slow-path read-only UI / diagnostics getters
    // -------------------------------------------------------------------------

    public Map<PortEndpoint, PortOperationalStatus> getAllPortStatuses() {
        return this.allPortStatuses;
    }

    public List<CompiledIpLease> getIpLeases() {
        return this.ipLeases;
    }

    public List<MacFdbEntry> getMacFdbEntries() {
        return this.macFdbEntries;
    }

    public List<PhysicalPortLink> getActiveLinks() {
        return this.activeLinks;
    }

    public List<PhysicalPortLink> getNativeVlanMismatchLinks() {
        return this.nativeVlanMismatchLinks;
    }

    public FabricSnapshot getFabricSnapshot() {
        return this.fabricSnapshot;
    }

    public CompiledAclSnapshot getMergedAclSnapshot() {
        return this.mergedAclSnapshot;
    }

    public CompiledAclSnapshot getRouterAclSnapshot(long routerNodeId) {
        CompiledAclSnapshot snap = this.routerAclSnapshots.get(routerNodeId);
        return snap == null ? CompiledAclSnapshot.DEFAULT_DENY : snap;
    }

    public int[] getRouterSubnetIds(long routerNodeId) {
        int[] ids = this.routerSubnetIds.get(routerNodeId);
        return (ids == null || ids.length == 0) ? EMPTY_INTS : ids.clone();
    }

    public Set<Long> getConnectedDevicesInVlan(int vlanId) {
        Set<Long> set = this.connectedDevicesByVlan.get(vlanId);
        return set == null ? Set.of() : set;
    }

    public long getPoeUsedFe(long switchNodeId) {
        return this.poeUsedFeBySwitch.getOrDefault(switchNodeId, 0L);
    }

    public RouteTraceResult traceRoute(
            long srcDeviceNodeId,
            long dstDeviceNodeId,
            int requiredPermissionBit,
            int keyIndex,
            String optionalItemId
    ) {
        return this.routeTracer.trace(srcDeviceNodeId, dstDeviceNodeId, requiredPermissionBit, keyIndex, optionalItemId);
    }

    static int packVlanPair(int srcVlan, int dstVlan) {
        return ((srcVlan & 0xFFFF) << 16) | (dstVlan & 0xFFFF);
    }

    static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    static int mixInt(int x) {
        int h = x * 0x9E3779B9;
        return h ^ (h >>> 16);
    }

    static int tableCapacityFor(int size) {
        int cap = 16;
        int min = Math.max(16, size * 2);
        while (cap < min) {
            cap <<= 1;
        }
        return cap;
    }

    // -------------------------------------------------------------------------
    // Zero-allocation primitive open-addressing hash tables
    // -------------------------------------------------------------------------

    static final class LongIntMap {
        static final LongIntMap EMPTY = new LongIntMap(new long[0], new boolean[0], new int[0], 0, 0);

        private final long[] keys;
        private final boolean[] occupied;
        private final int[] values;
        private final int mask;
        private final int size;

        private LongIntMap(long[] keys, boolean[] occupied, int[] values, int mask, int size) {
            this.keys = keys;
            this.occupied = occupied;
            this.values = values;
            this.mask = mask;
            this.size = size;
        }

        static LongIntMap from(Map<Long, Integer> source) {
            if (source == null || source.isEmpty()) {
                return EMPTY;
            }
            int cap = tableCapacityFor(source.size());
            int mask = cap - 1;
            long[] keys = new long[cap];
            boolean[] occ = new boolean[cap];
            int[] vals = new int[cap];
            int count = 0;
            for (Map.Entry<Long, Integer> e : source.entrySet()) {
                long k = e.getKey();
                int v = e.getValue();
                int slot = (int) mix64(k) & mask;
                while (occ[slot] && keys[slot] != k) {
                    slot = (slot + 1) & mask;
                }
                if (!occ[slot]) {
                    occ[slot] = true;
                    keys[slot] = k;
                    count++;
                }
                vals[slot] = v;
            }
            return new LongIntMap(keys, occ, vals, mask, count);
        }

        int getOrDefault(long key, int defaultValue) {
            if (this.size == 0) {
                return defaultValue;
            }
            int slot = (int) mix64(key) & this.mask;
            while (this.occupied[slot]) {
                if (this.keys[slot] == key) {
                    return this.values[slot];
                }
                slot = (slot + 1) & this.mask;
            }
            return defaultValue;
        }
    }

    static final class LongLongMap {
        static final LongLongMap EMPTY = new LongLongMap(new long[0], new boolean[0], new long[0], 0, 0);

        private final long[] keys;
        private final boolean[] occupied;
        private final long[] values;
        private final int mask;
        private final int size;

        private LongLongMap(long[] keys, boolean[] occupied, long[] values, int mask, int size) {
            this.keys = keys;
            this.occupied = occupied;
            this.values = values;
            this.mask = mask;
            this.size = size;
        }

        static LongLongMap from(Map<Long, Long> source) {
            if (source == null || source.isEmpty()) {
                return EMPTY;
            }
            int cap = tableCapacityFor(source.size());
            int mask = cap - 1;
            long[] keys = new long[cap];
            boolean[] occ = new boolean[cap];
            long[] vals = new long[cap];
            int count = 0;
            for (Map.Entry<Long, Long> e : source.entrySet()) {
                long k = e.getKey();
                long v = e.getValue();
                int slot = (int) mix64(k) & mask;
                while (occ[slot] && keys[slot] != k) {
                    slot = (slot + 1) & mask;
                }
                if (!occ[slot]) {
                    occ[slot] = true;
                    keys[slot] = k;
                    count++;
                }
                vals[slot] = v;
            }
            return new LongLongMap(keys, occ, vals, mask, count);
        }

        long getOrDefault(long key, long defaultValue) {
            if (this.size == 0) {
                return defaultValue;
            }
            int slot = (int) mix64(key) & this.mask;
            while (this.occupied[slot]) {
                if (this.keys[slot] == key) {
                    return this.values[slot];
                }
                slot = (slot + 1) & this.mask;
            }
            return defaultValue;
        }
    }

    static final class LongBoolMap {
        static final LongBoolMap EMPTY = new LongBoolMap(new long[0], new boolean[0], new boolean[0], 0, 0);

        private final long[] keys;
        private final boolean[] occupied;
        private final boolean[] values;
        private final int mask;
        private final int size;

        private LongBoolMap(long[] keys, boolean[] occupied, boolean[] values, int mask, int size) {
            this.keys = keys;
            this.occupied = occupied;
            this.values = values;
            this.mask = mask;
            this.size = size;
        }

        static LongBoolMap from(Map<Long, Boolean> source) {
            if (source == null || source.isEmpty()) {
                return EMPTY;
            }
            int cap = tableCapacityFor(source.size());
            int mask = cap - 1;
            long[] keys = new long[cap];
            boolean[] occ = new boolean[cap];
            boolean[] vals = new boolean[cap];
            int count = 0;
            for (Map.Entry<Long, Boolean> e : source.entrySet()) {
                long k = e.getKey();
                boolean v = Boolean.TRUE.equals(e.getValue());
                int slot = (int) mix64(k) & mask;
                while (occ[slot] && keys[slot] != k) {
                    slot = (slot + 1) & mask;
                }
                if (!occ[slot]) {
                    occ[slot] = true;
                    keys[slot] = k;
                    count++;
                }
                vals[slot] = v;
            }
            return new LongBoolMap(keys, occ, vals, mask, count);
        }

        boolean getOrDefault(long key, boolean defaultValue) {
            if (this.size == 0) {
                return defaultValue;
            }
            int slot = (int) mix64(key) & this.mask;
            while (this.occupied[slot]) {
                if (this.keys[slot] == key) {
                    return this.values[slot];
                }
                slot = (slot + 1) & this.mask;
            }
            return defaultValue;
        }
    }

    static final class PortStatusMap {
        static final PortStatusMap EMPTY = new PortStatusMap(
                new long[0], new int[0], new boolean[0], new PortOperationalStatus[0], 0, 0
        );

        private final long[] deviceIds;
        private final int[] portIndices;
        private final boolean[] occupied;
        private final PortOperationalStatus[] values;
        private final int mask;
        private final int size;

        private PortStatusMap(
                long[] deviceIds,
                int[] portIndices,
                boolean[] occupied,
                PortOperationalStatus[] values,
                int mask,
                int size
        ) {
            this.deviceIds = deviceIds;
            this.portIndices = portIndices;
            this.occupied = occupied;
            this.values = values;
            this.mask = mask;
            this.size = size;
        }

        static PortStatusMap from(Map<PortEndpoint, PortOperationalStatus> source) {
            if (source == null || source.isEmpty()) {
                return EMPTY;
            }
            int cap = tableCapacityFor(source.size());
            int mask = cap - 1;
            long[] devIds = new long[cap];
            int[] ports = new int[cap];
            boolean[] occ = new boolean[cap];
            PortOperationalStatus[] vals = new PortOperationalStatus[cap];
            int count = 0;
            for (Map.Entry<PortEndpoint, PortOperationalStatus> e : source.entrySet()) {
                PortEndpoint ep = e.getKey();
                long d = ep.deviceNodeId();
                int p = ep.portIndex();
                int slot = hash(d, p) & mask;
                while (occ[slot] && (devIds[slot] != d || ports[slot] != p)) {
                    slot = (slot + 1) & mask;
                }
                if (!occ[slot]) {
                    occ[slot] = true;
                    devIds[slot] = d;
                    ports[slot] = p;
                    count++;
                }
                vals[slot] = e.getValue();
            }
            return new PortStatusMap(devIds, ports, occ, vals, mask, count);
        }

        PortOperationalStatus get(long deviceNodeId, int portIndex) {
            if (this.size == 0) {
                return null;
            }
            int slot = hash(deviceNodeId, portIndex) & this.mask;
            while (this.occupied[slot]) {
                if (this.deviceIds[slot] == deviceNodeId && this.portIndices[slot] == portIndex) {
                    return this.values[slot];
                }
                slot = (slot + 1) & this.mask;
            }
            return null;
        }

        private static int hash(long deviceNodeId, int portIndex) {
            return (int) mix64(deviceNodeId ^ (portIndex * 0x9E3779B97F4A7C15L));
        }
    }

    static final class IntLongMap {
        static final IntLongMap EMPTY = new IntLongMap(new int[0], new boolean[0], new long[0], 0, 0);

        private final int[] keys;
        private final boolean[] occupied;
        private final long[] values;
        private final int mask;
        private final int size;

        private IntLongMap(int[] keys, boolean[] occupied, long[] values, int mask, int size) {
            this.keys = keys;
            this.occupied = occupied;
            this.values = values;
            this.mask = mask;
            this.size = size;
        }

        static IntLongMap from(Map<Integer, Long> source) {
            if (source == null || source.isEmpty()) {
                return EMPTY;
            }
            int cap = tableCapacityFor(source.size());
            int mask = cap - 1;
            int[] keys = new int[cap];
            boolean[] occ = new boolean[cap];
            long[] vals = new long[cap];
            int count = 0;
            for (Map.Entry<Integer, Long> e : source.entrySet()) {
                int k = e.getKey();
                long v = e.getValue();
                int slot = mixInt(k) & mask;
                while (occ[slot] && keys[slot] != k) {
                    slot = (slot + 1) & mask;
                }
                if (!occ[slot]) {
                    occ[slot] = true;
                    keys[slot] = k;
                    count++;
                }
                vals[slot] = v;
            }
            return new IntLongMap(keys, occ, vals, mask, count);
        }

        long getOrDefault(int key, long defaultValue) {
            if (this.size == 0) {
                return defaultValue;
            }
            int slot = mixInt(key) & this.mask;
            while (this.occupied[slot]) {
                if (this.keys[slot] == key) {
                    return this.values[slot];
                }
                slot = (slot + 1) & this.mask;
            }
            return defaultValue;
        }
    }

    static final class IntObjMap<T> {
        private static final IntObjMap<?> EMPTY = new IntObjMap<>(new int[0], new boolean[0], new Object[0], 0, 0);

        private final int[] keys;
        private final boolean[] occupied;
        private final Object[] values;
        private final int mask;
        private final int size;

        private IntObjMap(int[] keys, boolean[] occupied, Object[] values, int mask, int size) {
            this.keys = keys;
            this.occupied = occupied;
            this.values = values;
            this.mask = mask;
            this.size = size;
        }

        @SuppressWarnings("unchecked")
        static <T> IntObjMap<T> empty() {
            return (IntObjMap<T>) EMPTY;
        }

        static <T> IntObjMap<T> from(Map<Integer, T> source) {
            if (source == null || source.isEmpty()) {
                return empty();
            }
            int cap = tableCapacityFor(source.size());
            int mask = cap - 1;
            int[] keys = new int[cap];
            boolean[] occ = new boolean[cap];
            Object[] vals = new Object[cap];
            int count = 0;
            for (Map.Entry<Integer, T> e : source.entrySet()) {
                int k = e.getKey();
                T v = e.getValue();
                int slot = mixInt(k) & mask;
                while (occ[slot] && keys[slot] != k) {
                    slot = (slot + 1) & mask;
                }
                if (!occ[slot]) {
                    occ[slot] = true;
                    keys[slot] = k;
                    count++;
                }
                vals[slot] = v;
            }
            return new IntObjMap<>(keys, occ, vals, mask, count);
        }

        @SuppressWarnings("unchecked")
        T get(int key) {
            if (this.size == 0) {
                return null;
            }
            int slot = mixInt(key) & this.mask;
            while (this.occupied[slot]) {
                if (this.keys[slot] == key) {
                    return (T) this.values[slot];
                }
                slot = (slot + 1) & this.mask;
            }
            return null;
        }
    }

    static final class LongPairLongMap {
        static final LongPairLongMap EMPTY = new LongPairLongMap(
                new long[0], new long[0], new boolean[0], new long[0], 0, 0
        );

        private final long[] keysA;
        private final long[] keysB;
        private final boolean[] occupied;
        private final long[] values;
        private final int mask;
        private final int size;

        private LongPairLongMap(
                long[] keysA,
                long[] keysB,
                boolean[] occupied,
                long[] values,
                int mask,
                int size
        ) {
            this.keysA = keysA;
            this.keysB = keysB;
            this.occupied = occupied;
            this.values = values;
            this.mask = mask;
            this.size = size;
        }

        static final class Builder {
            private long[] keysA;
            private long[] keysB;
            private boolean[] occupied;
            private long[] values;
            private int mask;
            private int size;

            Builder(int expectedEntries) {
                int cap = tableCapacityFor(expectedEntries);
                this.keysA = new long[cap];
                this.keysB = new long[cap];
                this.occupied = new boolean[cap];
                this.values = new long[cap];
                this.mask = cap - 1;
            }

            void put(long a, long b, long value) {
                if ((this.size + 1) * 2 > this.keysA.length) {
                    grow();
                }
                int slot = hash(a, b) & this.mask;
                while (this.occupied[slot] && (this.keysA[slot] != a || this.keysB[slot] != b)) {
                    slot = (slot + 1) & this.mask;
                }
                if (!this.occupied[slot]) {
                    this.occupied[slot] = true;
                    this.keysA[slot] = a;
                    this.keysB[slot] = b;
                    this.size++;
                }
                this.values[slot] = value;
            }

            private void grow() {
                int newCap = this.keysA.length << 1;
                int newMask = newCap - 1;
                long[] nA = new long[newCap];
                long[] nB = new long[newCap];
                boolean[] nOcc = new boolean[newCap];
                long[] nV = new long[newCap];
                for (int i = 0; i < this.keysA.length; i++) {
                    if (!this.occupied[i]) {
                        continue;
                    }
                    int slot = hash(this.keysA[i], this.keysB[i]) & newMask;
                    while (nOcc[slot]) {
                        slot = (slot + 1) & newMask;
                    }
                    nOcc[slot] = true;
                    nA[slot] = this.keysA[i];
                    nB[slot] = this.keysB[i];
                    nV[slot] = this.values[i];
                }
                this.keysA = nA;
                this.keysB = nB;
                this.occupied = nOcc;
                this.values = nV;
                this.mask = newMask;
            }

            LongPairLongMap build() {
                if (this.size == 0) {
                    return EMPTY;
                }
                return new LongPairLongMap(this.keysA, this.keysB, this.occupied, this.values, this.mask, this.size);
            }
        }

        long getOrDefault(long a, long b, long defaultValue) {
            if (this.size == 0) {
                return defaultValue;
            }
            int slot = hash(a, b) & this.mask;
            while (this.occupied[slot]) {
                if (this.keysA[slot] == a && this.keysB[slot] == b) {
                    return this.values[slot];
                }
                slot = (slot + 1) & this.mask;
            }
            return defaultValue;
        }

        private static int hash(long a, long b) {
            return (int) mix64(a ^ mix64(b + 0x9E3779B97F4A7C15L));
        }
    }
}
