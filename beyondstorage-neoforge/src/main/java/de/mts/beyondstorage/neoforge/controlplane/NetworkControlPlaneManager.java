package de.mts.beyondstorage.neoforge.controlplane;

import de.mts.beyondstorage.core.cabling.CableBundleNode;
import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.core.cabling.StrandDomain;
import de.mts.beyondstorage.core.cabling.TrayStrand;
import de.mts.beyondstorage.core.controlplane.ApHardwareTier;
import de.mts.beyondstorage.core.controlplane.AutoPatchPlanner;
import de.mts.beyondstorage.core.controlplane.CompiledControlPlaneSnapshot;
import de.mts.beyondstorage.core.controlplane.ControlPlaneDevice;
import de.mts.beyondstorage.core.controlplane.ControlPlaneInput;
import de.mts.beyondstorage.core.controlplane.DevicePortDescriptor;
import de.mts.beyondstorage.core.controlplane.NetworkControlPlaneCompiler;
import de.mts.beyondstorage.core.controlplane.PhysicalPortLink;
import de.mts.beyondstorage.core.controlplane.PortEndpoint;
import de.mts.beyondstorage.core.controlplane.PortMediaKind;
import de.mts.beyondstorage.core.controlplane.PortNegotiator;
import de.mts.beyondstorage.core.controlplane.RouterInterfaceBinding;
import de.mts.beyondstorage.core.controlplane.StaticRouteEntry;
import de.mts.beyondstorage.core.controlplane.SubnetDefinition;
import de.mts.beyondstorage.core.controlplane.SwitchPortConfig;
import de.mts.beyondstorage.core.controlplane.WirelessClientSession;
import de.mts.beyondstorage.core.controlplane.WirelessSsidConfig;
import de.mts.beyondstorage.core.routing.RouterAclRule;
import de.mts.beyondstorage.neoforge.cabling.CableConductorGraphAccess;
import de.mts.beyondstorage.neoforge.controlplane.ControlPlaneSavedRecord.DeviceStaticIpEntry;
import de.mts.beyondstorage.neoforge.controlplane.ControlPlaneSavedRecord.RouterAclEntry;
import de.mts.beyondstorage.neoforge.controlplane.ControlPlaneSavedRecord.SwitchPortConfigEntry;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import de.mts.beyondstorage.neoforge.runtime.TopologyGraphAccess;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Central event-driven runtime coordinator for the Beyond Storage L1/L2/L3/WiFi control plane.
 *
 * <p>All hot-path runtime checks delegate to the immutable {@code volatile}
 * {@link CompiledControlPlaneSnapshot} with zero heap allocations and zero locks. Topology
 * mutations mark the manager dirty and debounce recompilation at {@link #DEBOUNCE_TICKS} ticks
 * so {@link #tick()} returns immediately whenever the graph is clean.</p>
 */
public final class NetworkControlPlaneManager {
    public static final int DEBOUNCE_TICKS = 10;
    private static final int INTER_DIM_RSSI_DBM = -82;

    /**
     * Discovery result returned by {@link #scanNearbySsids(String, double, double, double, String)}.
     */
    public record ScannedSsid(
            int ssidId,
            long apDeviceNodeId,
            String apHostname,
            String ssidName,
            int vlanId,
            long maxBandwidthMbps,
            boolean passwordProtected,
            boolean passcodeMatched,
            int rssiDbm,
            int signalBars,
            double distanceBlocks,
            boolean interDimensional
    ) {
    }

    /**
     * Aggregated summary of physical Layer 1 data cable trunks connecting two distinct rack enclosures.
     */
    public record PhysicalRackTrunkSummary(
            int rackColumnA,
            long rackIdA,
            int rackColumnB,
            long rackIdB,
            String primaryCableSpecId,
            long maxMbps,
            int totalStrands,
            int usedStrands,
            boolean hasOptical,
            boolean hasCopper
    ) {
        public PhysicalRackTrunkSummary {
            primaryCableSpecId = (primaryCableSpecId == null) ? "" : primaryCableSpecId;
            maxMbps = Math.max(0L, maxMbps);
            totalStrands = Math.max(0, totalStrands);
            usedStrands = Math.max(0, usedStrands);
        }
    }

    private record RackEnclosureKey(int rackColumnIndex, long rackId) implements Comparable<RackEnclosureKey> {
        @Override
        public int compareTo(RackEnclosureKey other) {
            int colCmp = Integer.compare(this.rackColumnIndex, other.rackColumnIndex);
            if (colCmp != 0) {
                return colCmp;
            }
            return Long.compare(this.rackId, other.rackId);
        }
    }

    private record RackPairKey(RackEnclosureKey a, RackEnclosureKey b) {
        static RackPairKey canonical(RackEnclosureKey first, RackEnclosureKey second) {
            return (first.compareTo(second) <= 0)
                    ? new RackPairKey(first, second)
                    : new RackPairKey(second, first);
        }
    }

    private static final class RackEnclosureInfo {
        final RackEnclosureKey key;
        long displayRackId;
        @Nullable NodePos representativePos;

        RackEnclosureInfo(RackEnclosureKey key, long displayRackId, @Nullable NodePos representativePos) {
            this.key = key;
            this.displayRackId = displayRackId;
            this.representativePos = representativePos;
        }
    }

    private static final class TrunkAccum {
        final RackEnclosureInfo a;
        final RackEnclosureInfo b;
        String primaryCableSpecId = "";
        long maxMbps;
        int usedStrands;
        int freeStrands;
        boolean hasOptical;
        boolean hasCopper;

        TrunkAccum(RackEnclosureInfo a, RackEnclosureInfo b) {
            this.a = a;
            this.b = b;
        }

        void recordStrand(@Nullable String cableSpecId, long pathMbps, boolean used) {
            String safeSpec = (cableSpecId == null) ? "" : cableSpecId;
            CableSpec spec = safeSpec.isEmpty() ? null : CablePalette.byId(safeSpec);
            long specMbps = (spec != null && spec.capacityMbps() > 0L)
                    ? spec.capacityMbps()
                    : Math.max(0L, pathMbps);
            if (spec != null) {
                if (spec.domain() == StrandDomain.DATA_COPPER) {
                    this.hasCopper = true;
                } else if (spec.domain().isData()) {
                    this.hasOptical = true;
                }
            } else if (!safeSpec.isEmpty()) {
                if (PortNegotiator.isCopperCable(safeSpec)) {
                    this.hasCopper = true;
                } else {
                    this.hasOptical = true;
                }
            }
            if (specMbps > this.maxMbps
                    || (this.primaryCableSpecId.isEmpty() && !safeSpec.isEmpty())) {
                this.maxMbps = specMbps;
                this.primaryCableSpecId = safeSpec;
            }
            if (used) {
                this.usedStrands++;
            } else {
                this.freeStrands++;
            }
        }

        PhysicalRackTrunkSummary toSummary() {
            int total = this.usedStrands + this.freeStrands;
            return new PhysicalRackTrunkSummary(
                    this.a.key.rackColumnIndex(),
                    this.a.displayRackId,
                    this.b.key.rackColumnIndex(),
                    this.b.displayRackId,
                    this.primaryCableSpecId,
                    this.maxMbps,
                    total,
                    this.usedStrands,
                    this.hasOptical,
                    this.hasCopper
            );
        }
    }

    private static final Comparator<ScannedSsid> SCANNED_SSID_ORDER =
            Comparator.comparingInt(ScannedSsid::rssiDbm).reversed()
                    .thenComparing(ScannedSsid::ssidName, String.CASE_INSENSITIVE_ORDER);

    private final Map<Long, ControlPlaneDevice> devices = new LinkedHashMap<>();
    private final Map<Long, NodePos> devicePositions = new LinkedHashMap<>();
    private final Map<Long, ApHardwareTier> apTiers = new LinkedHashMap<>();
    private final Map<Long, PhysicalPortLink> links = new LinkedHashMap<>();
    private final Map<Long, List<L1PhysicalPathTracer.ConductorSegment>> linkReservedSegments = new LinkedHashMap<>();
    private final Map<PortEndpoint, SwitchPortConfig> switchPortConfigs = new LinkedHashMap<>();
    private final Map<Long, DeviceStaticIpEntry> staticIps = new LinkedHashMap<>();
    private final Map<Integer, SubnetDefinition> subnets = new LinkedHashMap<>();
    private final List<RouterInterfaceBinding> routerInterfaces = new ArrayList<>();
    private final Map<Integer, StaticRouteEntry> staticRoutes = new LinkedHashMap<>();
    private final Map<Long, List<RouterAclRule>> routerAclRules = new LinkedHashMap<>();
    private final Map<Integer, WirelessSsidConfig> wirelessSsids = new LinkedHashMap<>();
    private final Map<Long, WirelessClientSession> wirelessClients = new LinkedHashMap<>();

    private static final long INITIAL_WIRELESS_CLIENT_SESSION_ID = 1_000_000_000L;

    private long nextLinkId = 1L;
    private int nextSubnetId = 1;
    private int nextSsidId = 1;
    private int nextStaticRouteId = 1;
    private long nextDeviceNodeId = 1L;
    private long nextWirelessClientSessionId = INITIAL_WIRELESS_CLIENT_SESSION_ID;

    private volatile boolean dirty = false;
    private int debounceRemaining = 0;
    private long compileGeneration = 0L;
    private volatile CompiledControlPlaneSnapshot activeSnapshot = CompiledControlPlaneSnapshot.EMPTY;

    // -------------------------------------------------------------------------
    // Debounced compilation lifecycle
    // -------------------------------------------------------------------------

    /**
     * Marks the control plane dirty and schedules a debounced rebuild in {@link #DEBOUNCE_TICKS} ticks.
     */
    public synchronized void markDirty() {
        if (!this.dirty) {
            this.dirty = true;
            this.debounceRemaining = DEBOUNCE_TICKS;
        }
    }

    /**
     * Event-driven tick hook. Returns immediately with zero allocations and zero locking when clean.
     */
    public void tick() {
        if (!this.dirty) {
            return;
        }
        synchronized (this) {
            if (!this.dirty) {
                return;
            }
            if (this.debounceRemaining > 0) {
                this.debounceRemaining--;
                if (this.debounceRemaining > 0) {
                    return;
                }
            }
            rebuildNowLocked();
        }
    }

    /**
     * Immediately compiles a fresh {@link CompiledControlPlaneSnapshot} and publishes it atomically.
     */
    public synchronized CompiledControlPlaneSnapshot rebuildNow() {
        return rebuildNowLocked();
    }

    private CompiledControlPlaneSnapshot rebuildNowLocked() {
        CompiledControlPlaneSnapshot compiled = NetworkControlPlaneCompiler.compile(buildInputLocked());
        this.activeSnapshot = compiled;
        this.dirty = false;
        this.debounceRemaining = 0;
        this.compileGeneration++;
        return compiled;
    }

    /**
     * Builds an immutable {@link ControlPlaneInput} reflecting the current manager state.
     */
    public synchronized ControlPlaneInput buildInput() {
        return buildInputLocked();
    }

    private ControlPlaneInput buildInputLocked() {
        return new ControlPlaneInput(
                new ArrayList<>(this.devices.values()),
                new ArrayList<>(this.links.values()),
                this.switchPortConfigs,
                new ArrayList<>(this.subnets.values()),
                this.routerInterfaces,
                new ArrayList<>(this.staticRoutes.values()),
                this.routerAclRules,
                new ArrayList<>(this.wirelessSsids.values()),
                new ArrayList<>(this.wirelessClients.values())
        );
    }

    public boolean isDirty() {
        return this.dirty;
    }

    public synchronized int getDebounceRemaining() {
        return this.debounceRemaining;
    }

    public synchronized long getCompileGeneration() {
        return this.compileGeneration;
    }

    // -------------------------------------------------------------------------
    // Hot-path zero-allocation snapshot delegation
    // -------------------------------------------------------------------------

    public CompiledControlPlaneSnapshot getActiveSnapshot() {
        return this.activeSnapshot;
    }

    public boolean canReachStorage(
            long srcDeviceNodeId,
            long dstStorageDeviceNodeId,
            int requiredPermissionBit,
            int keyIndex
    ) {
        return this.activeSnapshot.canReachStorage(
                srcDeviceNodeId,
                dstStorageDeviceNodeId,
                requiredPermissionBit,
                keyIndex
        );
    }

    public long getEffectiveTransferMbps(long srcDeviceNodeId, long dstStorageDeviceNodeId) {
        return this.activeSnapshot.getEffectiveTransferMbps(srcDeviceNodeId, dstStorageDeviceNodeId);
    }

    public byte getReachabilityKind(long srcDeviceNodeId, long dstStorageDeviceNodeId) {
        return this.activeSnapshot.getReachabilityKind(srcDeviceNodeId, dstStorageDeviceNodeId);
    }

    // -------------------------------------------------------------------------
    // Device registration & ID allocation
    // -------------------------------------------------------------------------

    public synchronized long allocateDeviceNodeId() {
        return this.nextDeviceNodeId++;
    }

    public synchronized void registerDevice(ControlPlaneDevice device) {
        Objects.requireNonNull(device, "device");
        ControlPlaneDevice effective = applyStaticIpOverlay(device);
        this.devices.put(effective.deviceNodeId(), effective);
        if (effective.deviceNodeId() >= this.nextDeviceNodeId) {
            this.nextDeviceNodeId = effective.deviceNodeId() + 1L;
        }
        ApHardwareTier inferredAp = ApHardwareTier.byItemId(effective.modelId());
        if (inferredAp != null) {
            this.apTiers.put(effective.deviceNodeId(), inferredAp);
        }
        markDirty();
    }

    public synchronized void registerDevice(ControlPlaneDevice device, @Nullable NodePos worldPos) {
        registerDevice(device);
        if (worldPos != null) {
            this.devicePositions.put(device.deviceNodeId(), worldPos);
        }
    }

    public synchronized void setDevicePosition(long deviceNodeId, @Nullable NodePos worldPos) {
        if (worldPos == null) {
            this.devicePositions.remove(deviceNodeId);
        } else {
            this.devicePositions.put(deviceNodeId, worldPos);
        }
    }

    public synchronized @Nullable NodePos getDevicePosition(long deviceNodeId) {
        return this.devicePositions.get(deviceNodeId);
    }

    public synchronized void setAccessPointTier(long apDeviceNodeId, ApHardwareTier tier) {
        Objects.requireNonNull(tier, "tier");
        this.apTiers.put(apDeviceNodeId, tier);
    }

    public synchronized boolean removeDevice(long deviceNodeId) {
        ControlPlaneDevice removed = this.devices.remove(deviceNodeId);
        this.devicePositions.remove(deviceNodeId);
        this.apTiers.remove(deviceNodeId);
        this.staticIps.remove(deviceNodeId);
        this.routerAclRules.remove(deviceNodeId);
        this.links.entrySet().removeIf(entry -> {
            if (entry.getValue().touches(deviceNodeId)) {
                this.linkReservedSegments.remove(entry.getKey());
                return true;
            }
            return false;
        });
        this.switchPortConfigs.keySet().removeIf(ep -> ep.deviceNodeId() == deviceNodeId);
        this.routerInterfaces.removeIf(binding -> binding.routerNodeId() == deviceNodeId);
        this.staticRoutes.values().removeIf(route -> route.routerNodeId() == deviceNodeId);

        List<Integer> removedSsidIds = new ArrayList<>();
        this.wirelessSsids.values().removeIf(ssid -> {
            if (ssid.apDeviceNodeId() == deviceNodeId) {
                removedSsidIds.add(ssid.ssidId());
                return true;
            }
            return false;
        });
        if (!removedSsidIds.isEmpty()) {
            this.wirelessClients.values().removeIf(client -> removedSsidIds.contains(client.ssidId()));
        } else {
            this.wirelessClients.values().removeIf(client -> client.apDeviceNodeId() == deviceNodeId);
        }
        markDirty();
        return removed != null;
    }

    public synchronized @Nullable ControlPlaneDevice getDevice(long deviceNodeId) {
        return this.devices.get(deviceNodeId);
    }

    public synchronized Collection<ControlPlaneDevice> getDevices() {
        return Collections.unmodifiableList(new ArrayList<>(this.devices.values()));
    }

    // -------------------------------------------------------------------------
    // Auto-seeding
    // -------------------------------------------------------------------------

    /**
     * When no subnets exist yet, seeds {@link SubnetDefinition#defaultLan()} ({@code Default-LAN},
     * VLAN 1, {@code 10.0.1.0/24}, GW {@code 10.0.1.1}, DHCP {@code .100-.250}) and binds the
     * supplied router port to VLAN 1 / Subnet 1.
     */
    public synchronized boolean autoSeedDefaultSubnetIfFirstRouter(long routerNodeId, int portIndex) {
        if (!this.subnets.isEmpty()) {
            return false;
        }
        SubnetDefinition defaultLan = SubnetDefinition.defaultLan();
        this.subnets.put(defaultLan.subnetId(), defaultLan);
        if (this.nextSubnetId <= defaultLan.subnetId()) {
            this.nextSubnetId = defaultLan.subnetId() + 1;
        }
        bindRouterInterfaceLocked(new RouterInterfaceBinding(
                routerNodeId,
                portIndex,
                defaultLan.vlanId(),
                defaultLan.subnetId(),
                false
        ));
        markDirty();
        return true;
    }

    // -------------------------------------------------------------------------
    // Layer 1 patching & physical link revalidation
    // -------------------------------------------------------------------------

    /**
     * Creates an explicit point-to-point {@link PhysicalPortLink} between {@code a} and {@code b}.
     * Automatically negotiates link speed and PoE eligibility when both devices are registered.
     */
    public synchronized PhysicalPortLink patchPorts(
            PortEndpoint a,
            PortEndpoint b,
            String cableSpecId,
            long cableMaxMbps,
            long physicalPathHash
    ) {
        return patchPorts(a, b, cableSpecId, cableMaxMbps, physicalPathHash, true);
    }

    /**
     * Creates an explicit point-to-point {@link PhysicalPortLink} with explicit {@code physicalMediaIntact}.
     */
    public synchronized PhysicalPortLink patchPorts(
            PortEndpoint a,
            PortEndpoint b,
            String cableSpecId,
            long cableMaxMbps,
            long physicalPathHash,
            boolean physicalMediaIntact
    ) {
        Objects.requireNonNull(a, "a");
        Objects.requireNonNull(b, "b");
        Objects.requireNonNull(cableSpecId, "cableSpecId");
        if (a.equals(b)) {
            throw new IllegalArgumentException("Cannot patch a port to itself: " + a);
        }
        // Reject already-occupied endpoints cleanly.
        for (PhysicalPortLink existing : this.links.values()) {
            if (existing.endpointA().equals(a) || existing.endpointB().equals(a)) {
                throw new IllegalStateException("Endpoint already patched: " + a);
            }
            if (existing.endpointA().equals(b) || existing.endpointB().equals(b)) {
                throw new IllegalStateException("Endpoint already patched: " + b);
            }
        }

        long negotiatedMbps = computeNegotiatedMbps(a, b, cableMaxMbps);
        boolean carriesPoe = computeCarriesPoe(a, b, cableSpecId);
        long linkId = this.nextLinkId++;
        PhysicalPortLink link = new PhysicalPortLink(
                linkId,
                a,
                b,
                cableSpecId,
                negotiatedMbps,
                carriesPoe,
                physicalPathHash,
                physicalMediaIntact
        );
        this.links.put(linkId, link);
        markDirty();
        return link;
    }

    /**
     * Validates port media compatibility, rack colocation, physical L1 cable continuity,
     * cable media compatibility, and dedicated strand reservation before creating a link.
     */
    public synchronized PhysicalPortLink patchPortsValidated(
            PortEndpoint a,
            PortEndpoint b,
            @Nullable TopologyGraphAccess topo,
            @Nullable CableConductorGraphAccess conductors,
            @Nullable Predicate<NodePos> isNetworkCable
    ) {
        Objects.requireNonNull(a, "a");
        Objects.requireNonNull(b, "b");
        if (a.equals(b)) {
            throw new IllegalArgumentException("Cannot patch a port to itself: " + a);
        }

        ControlPlaneDevice devA = this.devices.get(a.deviceNodeId());
        if (devA == null) {
            throw new IllegalStateException("Unknown source device: " + a.deviceNodeId());
        }
        ControlPlaneDevice devB = this.devices.get(b.deviceNodeId());
        if (devB == null) {
            throw new IllegalStateException("Unknown target device: " + b.deviceNodeId());
        }
        DevicePortDescriptor portA = devA.port(a.portIndex());
        if (portA == null) {
            throw new IllegalStateException("Unknown source port: " + a);
        }
        DevicePortDescriptor portB = devB.port(b.portIndex());
        if (portB == null) {
            throw new IllegalStateException("Unknown target port: " + b);
        }

        for (PhysicalPortLink existing : this.links.values()) {
            if (existing.endpointA().equals(a) || existing.endpointB().equals(a)) {
                throw new IllegalStateException("Endpoint already patched: " + a);
            }
            if (existing.endpointA().equals(b) || existing.endpointB().equals(b)) {
                throw new IllegalStateException("Endpoint already patched: " + b);
            }
        }

        if (!PortNegotiator.arePortMediaCompatible(portA.mediaKind(), portB.mediaKind())) {
            throw new IllegalStateException(
                    "Port media mismatch: " + portA.mediaKind() + " cannot connect to " + portB.mediaKind()
            );
        }

        NodePos posA = this.devicePositions.get(a.deviceNodeId());
        NodePos posB = this.devicePositions.get(b.deviceNodeId());
        boolean sameRack = L1PhysicalPathTracer.areSameRackOrColumn(devA, posA, devB, posB);

        L1PhysicalPathTracer.PathResult path;
        if (sameRack) {
            path = L1PhysicalPathTracer.sameRackLocationPath(posA, posB, portA.mediaKind());
        } else {
            if (posA == null || posB == null) {
                throw new IllegalStateException(
                        "No physical data cable between devices - connect racks with a Cable Tray strand or Data Cable first"
                );
            }
            if (topo == null || conductors == null) {
                throw new IllegalStateException("World topology unavailable for physical cable validation");
            }
            Set<L1PhysicalPathTracer.ConductorSegment> reserved = collectReservedSegmentsLocked();
            path = L1PhysicalPathTracer.traceAvailableDataPath(
                    posA, posB, false, portA.mediaKind(), reserved, topo, conductors, isNetworkCable
            );
            if (!path.connected()) {
                L1PhysicalPathTracer.PathResult mediaOnly = L1PhysicalPathTracer.traceAvailableDataPath(
                        posA, posB, false, portA.mediaKind(), Set.of(), topo, conductors, isNetworkCable
                );
                if (mediaOnly.connected()) {
                    throw new IllegalStateException(
                            "All physical cable strands between racks are already in use - pull another cable strand"
                    );
                }
                L1PhysicalPathTracer.PathResult anyMedia = L1PhysicalPathTracer.traceAvailableDataPath(
                        posA, posB, false, null, Set.of(), topo, conductors, isNetworkCable
                );
                if (anyMedia.connected()) {
                    String requiredLabel = (portA.mediaKind() == PortMediaKind.RJ45_COPPER)
                            ? "Copper (Cat6A/Cat7)"
                            : "Optical Fiber / DAC";
                    throw new IllegalStateException(
                            "Cable media mismatch: port requires " + requiredLabel + " cable"
                    );
                }
                throw new IllegalStateException(
                        "No physical data cable between devices - connect racks with a Cable Tray strand or Data Cable first"
                );
            }
        }

        long negotiatedMbps = Math.min(portA.maxMbps(), Math.min(portB.maxMbps(), path.maxMbps()));
        boolean carriesPoe = computeCarriesPoe(a, b, path.cableSpecId());
        long linkId = this.nextLinkId++;
        PhysicalPortLink link = new PhysicalPortLink(
                linkId,
                a,
                b,
                path.cableSpecId(),
                negotiatedMbps,
                carriesPoe,
                path.physicalPathHash(),
                true
        );
        this.links.put(linkId, link);
        if (!sameRack && !path.segments().isEmpty()) {
            this.linkReservedSegments.put(linkId, path.segments());
        }
        markDirty();
        return link;
    }

    /**
     * Returns the immutable list of physical conductor segments reserved by {@code linkId},
     * or an empty list for intra-rack, direct-adjacent, or synthetic links.
     */
    public synchronized List<L1PhysicalPathTracer.ConductorSegment> getReservedSegmentsForLink(long linkId) {
        List<L1PhysicalPathTracer.ConductorSegment> segs = this.linkReservedSegments.get(linkId);
        return (segs == null || segs.isEmpty()) ? List.of() : List.copyOf(segs);
    }

    public synchronized boolean unpatchLink(long linkId) {
        PhysicalPortLink removed = this.links.remove(linkId);
        this.linkReservedSegments.remove(linkId);
        if (removed != null) {
            markDirty();
            return true;
        }
        return false;
    }

    public synchronized boolean unpatchPort(long devId, int portIndex) {
        PortEndpoint target = new PortEndpoint(devId, portIndex);
        boolean removed = this.links.entrySet().removeIf(entry -> {
            PhysicalPortLink link = entry.getValue();
            if (link.endpointA().equals(target) || link.endpointB().equals(target)) {
                this.linkReservedSegments.remove(entry.getKey());
                return true;
            }
            return false;
        });
        if (removed) {
            markDirty();
        }
        return removed;
    }

    /**
     * Runs {@link AutoPatchPlanner} for all registered devices inside {@code rackColumnIndex},
     * persisting the resulting intra-rack copper patch links and marking the graph dirty.
     */
    public synchronized List<PhysicalPortLink> autoPatchRackColumn(int rackColumnIndex) {
        if (rackColumnIndex < 0) {
            return List.of();
        }
        List<ControlPlaneDevice> columnDevices = new ArrayList<>();
        for (ControlPlaneDevice d : this.devices.values()) {
            if (d.rackColumnIndex() == rackColumnIndex) {
                columnDevices.add(d);
            }
        }
        if (columnDevices.isEmpty()) {
            return List.of();
        }
        List<PhysicalPortLink> planned = AutoPatchPlanner.planColumn(
                columnDevices,
                this.links.values(),
                this.nextLinkId
        );
        if (planned.isEmpty()) {
            return List.of();
        }
        for (PhysicalPortLink link : planned) {
            this.links.put(link.linkId(), link);
            if (link.linkId() >= this.nextLinkId) {
                this.nextLinkId = link.linkId() + 1L;
            }
        }
        markDirty();
        return planned;
    }

    /**
     * Re-traces all physical patch links whose endpoints have known {@link NodePos} coordinates.
     * Marks the control plane dirty if any link's continuity, hash, or negotiated speed changed.
     *
     * @return number of links whose physical state changed
     */
    public synchronized int revalidatePhysicalLinks(
            TopologyGraphAccess topo,
            CableConductorGraphAccess conductors
    ) {
        return revalidatePhysicalLinks(topo, conductors, null);
    }

    /**
     * Re-traces all physical patch links with an optional {@code isNetworkCable} predicate for
     * distinguishing legacy {@code network_cable} blocks from other network nodes.
     * Rebuilds dedicated conductor reservations greedily in ascending {@code linkId} order.
     */
    public synchronized int revalidatePhysicalLinks(
            TopologyGraphAccess topo,
            CableConductorGraphAccess conductors,
            @Nullable Predicate<NodePos> isNetworkCable
    ) {
        Objects.requireNonNull(topo, "topo");
        Objects.requireNonNull(conductors, "conductors");

        int changed = 0;
        List<Long> linkIds = new ArrayList<>(this.links.keySet());
        linkIds.sort(Long::compareTo);
        this.linkReservedSegments.clear();
        Set<L1PhysicalPathTracer.ConductorSegment> claimedSegments = new HashSet<>();

        for (Long linkId : linkIds) {
            PhysicalPortLink link = this.links.get(linkId);
            if (link == null) {
                continue;
            }
            NodePos posA = this.devicePositions.get(link.endpointA().deviceNodeId());
            NodePos posB = this.devicePositions.get(link.endpointB().deviceNodeId());
            if (posA == null || posB == null) {
                continue;
            }
            ControlPlaneDevice devA = this.devices.get(link.endpointA().deviceNodeId());
            ControlPlaneDevice devB = this.devices.get(link.endpointB().deviceNodeId());
            DevicePortDescriptor portA = (devA == null) ? null : devA.port(link.endpointA().portIndex());
            DevicePortDescriptor portB = (devB == null) ? null : devB.port(link.endpointB().portIndex());
            PortMediaKind requiredMedia = (portA != null) ? portA.mediaKind() : null;
            boolean sameRack = L1PhysicalPathTracer.areSameRackOrColumn(devA, posA, devB, posB);

            L1PhysicalPathTracer.PathResult result;
            if (sameRack) {
                result = (requiredMedia != null)
                        ? L1PhysicalPathTracer.sameRackLocationPath(posA, posB, requiredMedia)
                        : L1PhysicalPathTracer.sameRackColumnPath(posA, posB);
            } else if (portA != null && portB != null
                    && !PortNegotiator.arePortMediaCompatible(portA.mediaKind(), portB.mediaKind())) {
                result = L1PhysicalPathTracer.PathResult.DISCONNECTED;
            } else {
                result = L1PhysicalPathTracer.traceAvailableDataPath(
                        posA, posB, false, requiredMedia, claimedSegments, topo, conductors, isNetworkCable
                );
                if (result.connected() && !result.segments().isEmpty()) {
                    this.linkReservedSegments.put(linkId, result.segments());
                    claimedSegments.addAll(result.segments());
                }
            }

            boolean nextIntact = result.connected();
            long nextHash = nextIntact ? result.physicalPathHash() : link.physicalPathHash();
            long nextMbps = nextIntact
                    ? computeNegotiatedMbps(link.endpointA(), link.endpointB(), result.maxMbps())
                    : link.negotiatedMbps();
            String nextCableSpec = nextIntact ? result.cableSpecId() : link.cableSpecId();
            boolean nextPoe = nextIntact && computeCarriesPoe(link.endpointA(), link.endpointB(), nextCableSpec);

            if (nextIntact != link.physicalMediaIntact()
                    || nextHash != link.physicalPathHash()
                    || nextMbps != link.negotiatedMbps()
                    || nextPoe != link.carriesPoe()
                    || !nextCableSpec.equals(link.cableSpecId())) {
                this.links.put(linkId, new PhysicalPortLink(
                        link.linkId(),
                        link.endpointA(),
                        link.endpointB(),
                        nextCableSpec,
                        nextMbps,
                        nextPoe,
                        nextHash,
                        nextIntact
                ));
                changed++;
            }
        }
        if (changed > 0) {
            markDirty();
        }
        return changed;
    }

    private Set<L1PhysicalPathTracer.ConductorSegment> collectReservedSegmentsLocked() {
        if (this.linkReservedSegments.isEmpty()) {
            return Set.of();
        }
        Set<L1PhysicalPathTracer.ConductorSegment> reserved = new HashSet<>();
        for (List<L1PhysicalPathTracer.ConductorSegment> segs : this.linkReservedSegments.values()) {
            reserved.addAll(segs);
        }
        return reserved;
    }

    public synchronized List<PhysicalPortLink> getLinks() {
        return List.copyOf(this.links.values());
    }

    /**
     * Summarizes all physical Layer 1 data cable trunks connecting distinct rack enclosures.
     * Tallies intact cross-rack patched links first, then probes up to {@code 8} additional free
     * physical paths per rack pair within Manhattan distance {@code <= 48} blocks (for up to
     * {@code 48} rack enclosures). Unpatched transitive daisy-chain paths passing through an
     * intermediate rack are suppressed to keep multi-rack topology views clean and legible.
     */
    public synchronized List<PhysicalRackTrunkSummary> summarizePhysicalRackTrunks(
            @Nullable TopologyGraphAccess topo,
            @Nullable CableConductorGraphAccess conductors
    ) {
        Map<RackEnclosureKey, RackEnclosureInfo> enclosureMap = new LinkedHashMap<>();
        Map<Long, RackEnclosureKey> devToRack = new HashMap<>(this.devices.size() * 2 + 1);
        Map<NodePos, RackEnclosureKey> allRackColumnPositions = new HashMap<>();

        for (ControlPlaneDevice d : this.devices.values()) {
            int col = d.rackColumnIndex();
            long rackId = d.rackId();
            if (col < 0 && rackId <= 0L) {
                continue;
            }
            RackEnclosureKey key = (col >= 0) ? new RackEnclosureKey(col, 0L) : new RackEnclosureKey(-1, rackId);
            NodePos pos = this.devicePositions.get(d.deviceNodeId());
            RackEnclosureInfo info = enclosureMap.get(key);
            if (info == null) {
                info = new RackEnclosureInfo(key, Math.max(0L, rackId), pos);
                enclosureMap.put(key, info);
            } else {
                if (rackId > 0L && (info.displayRackId <= 0L || rackId < info.displayRackId)) {
                    info.displayRackId = rackId;
                }
                if (info.representativePos == null && pos != null) {
                    info.representativePos = pos;
                }
            }
            devToRack.put(d.deviceNodeId(), key);
            if (pos != null) {
                if (topo != null) {
                    for (NodePos segPos : L1PhysicalPathTracer.collectRackColumnSegments(pos, topo)) {
                        allRackColumnPositions.putIfAbsent(segPos, key);
                    }
                } else {
                    allRackColumnPositions.putIfAbsent(pos, key);
                }
            }
        }

        if (enclosureMap.size() < 2) {
            return List.of();
        }

        Map<RackPairKey, TrunkAccum> accumByPair = new LinkedHashMap<>();
        for (PhysicalPortLink link : this.links.values()) {
            if (!link.physicalMediaIntact()) {
                continue;
            }
            RackEnclosureKey rA = devToRack.get(link.endpointA().deviceNodeId());
            RackEnclosureKey rB = devToRack.get(link.endpointB().deviceNodeId());
            if (rA == null || rB == null || rA.equals(rB)) {
                continue;
            }
            RackPairKey pairKey = RackPairKey.canonical(rA, rB);
            RackEnclosureInfo infoA = enclosureMap.get(pairKey.a());
            RackEnclosureInfo infoB = enclosureMap.get(pairKey.b());
            if (infoA == null || infoB == null) {
                continue;
            }
            TrunkAccum acc = accumByPair.computeIfAbsent(pairKey, k -> new TrunkAccum(infoA, infoB));
            acc.recordStrand(link.cableSpecId(), link.negotiatedMbps(), true);
        }

        if (topo != null && conductors != null && enclosureMap.size() <= 48) {
            List<RackEnclosureInfo> enclosures = new ArrayList<>(enclosureMap.values());
            enclosures.sort(Comparator.comparing(e -> e.key));
            Set<L1PhysicalPathTracer.ConductorSegment> baseReserved = collectReservedSegmentsLocked();

            for (int i = 0; i < enclosures.size(); i++) {
                RackEnclosureInfo encA = enclosures.get(i);
                NodePos posA = encA.representativePos;
                if (posA == null) {
                    continue;
                }
                for (int j = i + 1; j < enclosures.size(); j++) {
                    RackEnclosureInfo encB = enclosures.get(j);
                    NodePos posB = encB.representativePos;
                    if (posB == null || !posA.dimension().equals(posB.dimension())) {
                        continue;
                    }
                    int manhattan = Math.abs(posA.x() - posB.x())
                            + Math.abs(posA.y() - posB.y())
                            + Math.abs(posA.z() - posB.z());
                    if (manhattan > 48) {
                        continue;
                    }
                    RackPairKey pairKey = RackPairKey.canonical(encA.key, encB.key);
                    boolean alreadyPatched = accumByPair.containsKey(pairKey);
                    Set<L1PhysicalPathTracer.ConductorSegment> pairReserved = new HashSet<>(baseReserved);
                    for (int probe = 0; probe < 8; probe++) {
                        L1PhysicalPathTracer.PathResult path = L1PhysicalPathTracer.traceAvailableDataPath(
                                posA, posB, false, null, pairReserved, topo, conductors, null
                        );
                        if (!path.connected() || path.segments().isEmpty()) {
                            break;
                        }
                        if (!alreadyPatched
                                && passesThroughIntermediateRack(path, encA.key, encB.key, allRackColumnPositions, conductors)) {
                            break;
                        }
                        pairReserved.addAll(path.segments());
                        RackEnclosureInfo infoA = enclosureMap.get(pairKey.a());
                        RackEnclosureInfo infoB = enclosureMap.get(pairKey.b());
                        TrunkAccum acc = accumByPair.computeIfAbsent(pairKey, k -> new TrunkAccum(infoA, infoB));
                        acc.recordStrand(path.cableSpecId(), path.maxMbps(), false);
                    }
                }
            }
        }

        if (accumByPair.isEmpty()) {
            return List.of();
        }
        List<PhysicalRackTrunkSummary> summaries = new ArrayList<>(accumByPair.size());
        for (TrunkAccum acc : accumByPair.values()) {
            if (acc.usedStrands + acc.freeStrands > 0) {
                summaries.add(acc.toSummary());
            }
        }
        summaries.sort(Comparator.comparingInt(PhysicalRackTrunkSummary::rackColumnA)
                .thenComparingLong(PhysicalRackTrunkSummary::rackIdA)
                .thenComparingInt(PhysicalRackTrunkSummary::rackColumnB)
                .thenComparingLong(PhysicalRackTrunkSummary::rackIdB));
        return summaries;
    }

    private static boolean passesThroughIntermediateRack(
            L1PhysicalPathTracer.PathResult path,
            RackEnclosureKey keyA,
            RackEnclosureKey keyB,
            Map<NodePos, RackEnclosureKey> allRackColumnPositions,
            CableConductorGraphAccess conductors
    ) {
        for (NodePos hop : path.hops()) {
            RackEnclosureKey hopRack = allRackColumnPositions.get(hop);
            if (hopRack != null && !hopRack.equals(keyA) && !hopRack.equals(keyB)) {
                return true;
            }
        }
        Direction[] dirs = Direction.values();
        for (L1PhysicalPathTracer.ConductorSegment seg : path.segments()) {
            if (seg.slot() == L1PhysicalPathTracer.SLOT_STANDALONE
                    || seg.slot() == L1PhysicalPathTracer.SLOT_NETWORK_CABLE) {
                for (Direction d : dirs) {
                    RackEnclosureKey adjRack = allRackColumnPositions.get(seg.pos().relative(d));
                    if (adjRack != null && !adjRack.equals(keyA) && !adjRack.equals(keyB)) {
                        return true;
                    }
                }
                if (seg.spanDir() >= 0 && seg.spanDir() < dirs.length) {
                    NodePos farEnd = seg.pos().relative(dirs[seg.spanDir()]);
                    for (Direction d : dirs) {
                        RackEnclosureKey adjRack = allRackColumnPositions.get(farEnd.relative(d));
                        if (adjRack != null && !adjRack.equals(keyA) && !adjRack.equals(keyB)) {
                            return true;
                        }
                    }
                }
            } else if (seg.slot() >= 0) {
                CableBundleNode bundle = conductors.getTrayBundleAt(seg.pos());
                if (bundle != null) {
                    TrayStrand strand = bundle.getStrand(seg.slot());
                    if (strand != null) {
                        for (Direction d : dirs) {
                            if (strand.isExternalExit(d.get3DDataValue())) {
                                RackEnclosureKey exitRack = allRackColumnPositions.get(seg.pos().relative(d));
                                if (exitRack != null && !exitRack.equals(keyA) && !exitRack.equals(keyB)) {
                                    return true;
                                }
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Layer 2 port configs & Static IPv4
    // -------------------------------------------------------------------------

    public synchronized void setSwitchPortConfig(long deviceNodeId, SwitchPortConfig config) {
        Objects.requireNonNull(config, "config");
        this.switchPortConfigs.put(new PortEndpoint(deviceNodeId, config.portIndex()), config);
        markDirty();
    }

    public synchronized @Nullable SwitchPortConfig getSwitchPortConfig(long deviceNodeId, int portIndex) {
        return this.switchPortConfigs.get(new PortEndpoint(deviceNodeId, portIndex));
    }

    public synchronized void setDeviceStaticIp(long deviceNodeId, int ipv4, int prefixLength, int gatewayIpv4) {
        DeviceStaticIpEntry entry = new DeviceStaticIpEntry(deviceNodeId, ipv4, prefixLength, gatewayIpv4);
        if (ipv4 == 0 && prefixLength == 0 && gatewayIpv4 == 0) {
            this.staticIps.remove(deviceNodeId);
        } else {
            this.staticIps.put(deviceNodeId, entry);
        }
        ControlPlaneDevice existing = this.devices.get(deviceNodeId);
        if (existing != null) {
            this.devices.put(deviceNodeId, withStaticIp(existing, entry.ipv4(), entry.prefixLength(), entry.gatewayIpv4()));
        }
        markDirty();
    }

    public synchronized void clearDeviceStaticIp(long deviceNodeId) {
        setDeviceStaticIp(deviceNodeId, 0, 0, 0);
    }

    // -------------------------------------------------------------------------
    // Layer 3 Subnets, Router Interfaces, Static Routes, ACLs
    // -------------------------------------------------------------------------

    public synchronized SubnetDefinition upsertSubnet(SubnetDefinition subnet) {
        Objects.requireNonNull(subnet, "subnet");
        SubnetDefinition stored;
        if (subnet.subnetId() <= 0) {
            int id = this.nextSubnetId++;
            stored = new SubnetDefinition(
                    id,
                    subnet.name(),
                    subnet.vlanId(),
                    subnet.networkIpv4(),
                    subnet.prefixLength(),
                    subnet.gatewayIpv4(),
                    subnet.dhcpEnabled(),
                    subnet.dhcpRangeStart(),
                    subnet.dhcpRangeEnd()
            );
        } else {
            stored = subnet;
            if (subnet.subnetId() >= this.nextSubnetId) {
                this.nextSubnetId = subnet.subnetId() + 1;
            }
        }
        this.subnets.put(stored.subnetId(), stored);
        markDirty();
        return stored;
    }

    public synchronized boolean deleteSubnet(int subnetId) {
        SubnetDefinition removed = this.subnets.remove(subnetId);
        if (removed != null) {
            this.routerInterfaces.removeIf(binding -> binding.subnetId() == subnetId);
            markDirty();
            return true;
        }
        return false;
    }

    public synchronized List<SubnetDefinition> getSubnets() {
        return List.copyOf(this.subnets.values());
    }

    public synchronized void bindRouterInterface(RouterInterfaceBinding binding) {
        Objects.requireNonNull(binding, "binding");
        bindRouterInterfaceLocked(binding);
        markDirty();
    }

    private void bindRouterInterfaceLocked(RouterInterfaceBinding binding) {
        for (int i = 0; i < this.routerInterfaces.size(); i++) {
            RouterInterfaceBinding existing = this.routerInterfaces.get(i);
            if (existing.routerNodeId() == binding.routerNodeId()
                    && existing.portIndex() == binding.portIndex()
                    && existing.vlanId() == binding.vlanId()) {
                this.routerInterfaces.set(i, binding);
                return;
            }
        }
        this.routerInterfaces.add(binding);
    }

    public synchronized boolean unbindRouterInterface(long routerNodeId, int portIndex, int vlanId) {
        boolean removed = this.routerInterfaces.removeIf(
                b -> b.routerNodeId() == routerNodeId && b.portIndex() == portIndex && b.vlanId() == vlanId
        );
        if (removed) {
            markDirty();
        }
        return removed;
    }

    public synchronized StaticRouteEntry upsertStaticRoute(StaticRouteEntry route) {
        Objects.requireNonNull(route, "route");
        StaticRouteEntry stored;
        if (route.routeId() <= 0) {
            int id = this.nextStaticRouteId++;
            stored = new StaticRouteEntry(
                    id,
                    route.routerNodeId(),
                    route.destinationNetworkIpv4(),
                    route.prefixLength(),
                    route.nextHopIpv4(),
                    route.metric(),
                    route.enabled()
            );
        } else {
            stored = route;
            if (route.routeId() >= this.nextStaticRouteId) {
                this.nextStaticRouteId = route.routeId() + 1;
            }
        }
        this.staticRoutes.put(stored.routeId(), stored);
        markDirty();
        return stored;
    }

    public synchronized boolean deleteStaticRoute(int routeId) {
        StaticRouteEntry removed = this.staticRoutes.remove(routeId);
        if (removed != null) {
            markDirty();
            return true;
        }
        return false;
    }

    public synchronized void upsertRouterAclRules(long routerNodeId, @Nullable List<RouterAclRule> rules) {
        if (rules == null || rules.isEmpty()) {
            this.routerAclRules.remove(routerNodeId);
        } else {
            this.routerAclRules.put(routerNodeId, List.copyOf(rules));
        }
        markDirty();
    }

    // -------------------------------------------------------------------------
    // Wireless SSIDs, Clients & AP Discovery
    // -------------------------------------------------------------------------

    public synchronized WirelessSsidConfig upsertWirelessSsid(WirelessSsidConfig ssid) {
        Objects.requireNonNull(ssid, "ssid");
        WirelessSsidConfig stored;
        if (ssid.ssidId() <= 0) {
            enforceApSsidLimit(ssid.apDeviceNodeId());
            int id = this.nextSsidId++;
            stored = new WirelessSsidConfig(
                    id,
                    ssid.apDeviceNodeId(),
                    ssid.ssidName(),
                    ssid.vlanId(),
                    ssid.maxBandwidthMbps(),
                    ssid.passcodeOptional(),
                    ssid.enabled()
            );
        } else {
            if (!this.wirelessSsids.containsKey(ssid.ssidId())) {
                enforceApSsidLimit(ssid.apDeviceNodeId());
            }
            stored = ssid;
            if (ssid.ssidId() >= this.nextSsidId) {
                this.nextSsidId = ssid.ssidId() + 1;
            }
        }
        this.wirelessSsids.put(stored.ssidId(), stored);
        markDirty();
        return stored;
    }

    public synchronized boolean deleteWirelessSsid(int ssidId) {
        WirelessSsidConfig removed = this.wirelessSsids.remove(ssidId);
        if (removed != null) {
            this.wirelessClients.values().removeIf(client -> client.ssidId() == ssidId);
            markDirty();
            return true;
        }
        return false;
    }

    public synchronized WirelessClientSession connectWirelessClient(WirelessClientSession session) {
        Objects.requireNonNull(session, "session");
        WirelessClientSession stored;
        if (session.clientSessionId() <= 0L) {
            long id = this.nextWirelessClientSessionId++;
            stored = new WirelessClientSession(
                    id,
                    session.clientName(),
                    session.apDeviceNodeId(),
                    session.ssidId(),
                    session.vlanId(),
                    session.assignedIpv4(),
                    session.rssiDbm(),
                    session.signalBars(),
                    session.interDimensional()
            );
        } else {
            stored = session;
            if (session.clientSessionId() >= this.nextWirelessClientSessionId) {
                this.nextWirelessClientSessionId = session.clientSessionId() + 1L;
            }
        }
        this.wirelessClients.put(stored.clientSessionId(), stored);
        markDirty();
        return stored;
    }

    public synchronized boolean disconnectWirelessClient(long clientSessionId) {
        WirelessClientSession removed = this.wirelessClients.remove(clientSessionId);
        if (removed != null) {
            markDirty();
            return true;
        }
        return false;
    }

    /**
     * Scans all enabled SSIDs hosted on online Access Points reachable from {@code (dimId, x, y, z)}.
     * Computes RSSI dBm linearly from {@code -35} (adjacent) to {@code -90} (max AP range) and
     * derives {@code 1..4} signal bars using {@link ApHardwareTier#rangeBlocks()}.
     */
    public synchronized List<ScannedSsid> scanNearbySsids(
            String dimId,
            double x,
            double y,
            double z,
            @Nullable String optionalPasscode
    ) {
        Objects.requireNonNull(dimId, "dimId");
        CompiledControlPlaneSnapshot snap = this.activeSnapshot;
        List<ScannedSsid> results = new ArrayList<>();

        for (WirelessSsidConfig ssid : this.wirelessSsids.values()) {
            if (!ssid.enabled()) {
                continue;
            }
            long apId = ssid.apDeviceNodeId();
            ControlPlaneDevice apDevice = this.devices.get(apId);
            NodePos apPos = this.devicePositions.get(apId);
            if (apDevice == null || apPos == null) {
                continue;
            }
            if (!snap.isDeviceOnline(apId)) {
                continue;
            }

            ApHardwareTier tier = resolveApTier(apId, apDevice);
            boolean sameDim = dimId.equals(apPos.dimension());
            int rssiDbm;
            int bars;
            double distance;
            boolean interDimensional;

            if (sameDim) {
                double dx = x - (apPos.x() + 0.5);
                double dy = y - (apPos.y() + 0.5);
                double dz = z - (apPos.z() + 0.5);
                distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
                double maxRange = Math.max(1.0, tier.rangeBlocks());
                if (distance > maxRange) {
                    continue;
                }
                double t = Math.clamp(distance / maxRange, 0.0, 1.0);
                rssiDbm = (int) Math.round(-35.0 - (t * 55.0));
                bars = rssiToBars(rssiDbm);
                interDimensional = false;
            } else {
                if (!tier.supportsDimRelay()) {
                    continue;
                }
                distance = -1.0;
                rssiDbm = INTER_DIM_RSSI_DBM;
                bars = 1;
                interDimensional = true;
            }

            boolean protectedSsid = !ssid.passcodeOptional().isEmpty();
            boolean passcodeMatched = !protectedSsid
                    || (optionalPasscode != null && ssid.passcodeOptional().equals(optionalPasscode));
            long effectiveMbps = (ssid.maxBandwidthMbps() > 0L)
                    ? Math.min(ssid.maxBandwidthMbps(), tier.maxMbps())
                    : tier.maxMbps();

            results.add(new ScannedSsid(
                    ssid.ssidId(),
                    apId,
                    apDevice.hostname(),
                    ssid.ssidName(),
                    ssid.vlanId(),
                    effectiveMbps,
                    protectedSsid,
                    passcodeMatched,
                    rssiDbm,
                    bars,
                    distance,
                    interDimensional
            ));
        }

        results.sort(SCANNED_SSID_ORDER);
        return results;
    }

    /**
     * Converts an RSSI value in dBm ({@code -35..-90}) into signal bars ({@code 1..4}).
     */
    public static int rssiToBars(int rssiDbm) {
        if (rssiDbm >= -52) {
            return 4;
        }
        if (rssiDbm >= -67) {
            return 3;
        }
        if (rssiDbm >= -80) {
            return 2;
        }
        return 1;
    }

    // -------------------------------------------------------------------------
    // Persistence bridge
    // -------------------------------------------------------------------------

    public synchronized ControlPlaneSavedRecord exportSavedRecord() {
        List<SwitchPortConfigEntry> portEntries = new ArrayList<>(this.switchPortConfigs.size());
        for (Map.Entry<PortEndpoint, SwitchPortConfig> entry : this.switchPortConfigs.entrySet()) {
            portEntries.add(SwitchPortConfigEntry.fromConfig(entry.getKey().deviceNodeId(), entry.getValue()));
        }
        List<RouterAclEntry> aclEntries = new ArrayList<>(this.routerAclRules.size());
        for (Map.Entry<Long, List<RouterAclRule>> entry : this.routerAclRules.entrySet()) {
            if (entry.getValue() != null && !entry.getValue().isEmpty()) {
                aclEntries.add(new RouterAclEntry(entry.getKey(), entry.getValue()));
            }
        }
        return new ControlPlaneSavedRecord(
                new ArrayList<>(this.links.values()),
                portEntries,
                new ArrayList<>(this.staticIps.values()),
                new ArrayList<>(this.subnets.values()),
                this.routerInterfaces,
                new ArrayList<>(this.staticRoutes.values()),
                aclEntries,
                new ArrayList<>(this.wirelessSsids.values()),
                new ArrayList<>(this.wirelessClients.values()),
                this.nextLinkId,
                this.nextSubnetId,
                this.nextSsidId,
                this.nextStaticRouteId,
                this.nextDeviceNodeId
        );
    }

    public synchronized void importSavedRecord(ControlPlaneSavedRecord record) {
        ControlPlaneSavedRecord safe = (record == null) ? ControlPlaneSavedRecord.EMPTY : record;

        this.links.clear();
        this.linkReservedSegments.clear();
        this.switchPortConfigs.clear();
        this.staticIps.clear();
        this.subnets.clear();
        this.routerInterfaces.clear();
        this.staticRoutes.clear();
        this.routerAclRules.clear();
        this.wirelessSsids.clear();
        this.wirelessClients.clear();

        long maxLinkId = 0L;
        for (PhysicalPortLink link : safe.links()) {
            if (link != null) {
                this.links.put(link.linkId(), link);
                if (link.linkId() > maxLinkId) {
                    maxLinkId = link.linkId();
                }
            }
        }
        for (SwitchPortConfigEntry entry : safe.switchPortConfigs()) {
            if (entry != null) {
                this.switchPortConfigs.put(
                        new PortEndpoint(entry.deviceNodeId(), entry.portIndex()),
                        entry.toSwitchPortConfig()
                );
            }
        }
        for (DeviceStaticIpEntry ip : safe.staticIps()) {
            if (ip != null) {
                this.staticIps.put(ip.deviceNodeId(), ip);
                ControlPlaneDevice dev = this.devices.get(ip.deviceNodeId());
                if (dev != null) {
                    this.devices.put(dev.deviceNodeId(), withStaticIp(dev, ip.ipv4(), ip.prefixLength(), ip.gatewayIpv4()));
                }
            }
        }
        int maxSubnetId = 0;
        for (SubnetDefinition subnet : safe.subnets()) {
            if (subnet != null) {
                this.subnets.put(subnet.subnetId(), subnet);
                if (subnet.subnetId() > maxSubnetId) {
                    maxSubnetId = subnet.subnetId();
                }
            }
        }
        for (RouterInterfaceBinding binding : safe.routerInterfaces()) {
            if (binding != null) {
                this.routerInterfaces.add(binding);
            }
        }
        int maxRouteId = 0;
        for (StaticRouteEntry route : safe.staticRoutes()) {
            if (route != null) {
                this.staticRoutes.put(route.routeId(), route);
                if (route.routeId() > maxRouteId) {
                    maxRouteId = route.routeId();
                }
            }
        }
        for (RouterAclEntry acl : safe.routerAcls()) {
            if (acl != null && !acl.rules().isEmpty()) {
                this.routerAclRules.put(acl.routerNodeId(), List.copyOf(acl.rules()));
            }
        }
        int maxSsidId = 0;
        for (WirelessSsidConfig ssid : safe.wirelessSsids()) {
            if (ssid != null) {
                this.wirelessSsids.put(ssid.ssidId(), ssid);
                if (ssid.ssidId() > maxSsidId) {
                    maxSsidId = ssid.ssidId();
                }
            }
        }
        long maxClientId = 0L;
        for (WirelessClientSession client : safe.wirelessClients()) {
            if (client != null) {
                this.wirelessClients.put(client.clientSessionId(), client);
                if (client.clientSessionId() > maxClientId) {
                    maxClientId = client.clientSessionId();
                }
            }
        }

        this.nextLinkId = Math.max(safe.nextLinkId(), maxLinkId + 1L);
        this.nextSubnetId = Math.max(safe.nextSubnetId(), maxSubnetId + 1);
        this.nextSsidId = Math.max(safe.nextSsidId(), maxSsidId + 1);
        this.nextStaticRouteId = Math.max(safe.nextStaticRouteId(), maxRouteId + 1);
        this.nextDeviceNodeId = Math.max(1L, safe.nextDeviceNodeId());
        this.nextWirelessClientSessionId = Math.max(INITIAL_WIRELESS_CLIENT_SESSION_ID, maxClientId + 1L);
        markDirty();
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    private long computeNegotiatedMbps(PortEndpoint a, PortEndpoint b, long cableMaxMbps) {
        long effectiveCableMbps = cableMaxMbps;
        if (effectiveCableMbps <= 0L) {
            return 0L;
        }
        ControlPlaneDevice devA = this.devices.get(a.deviceNodeId());
        ControlPlaneDevice devB = this.devices.get(b.deviceNodeId());
        DevicePortDescriptor portA = (devA == null) ? null : devA.port(a.portIndex());
        DevicePortDescriptor portB = (devB == null) ? null : devB.port(b.portIndex());
        if (portA == null || portB == null) {
            return effectiveCableMbps;
        }
        return PortNegotiator.negotiateMbps(portA, portB, effectiveCableMbps);
    }

    private boolean computeCarriesPoe(PortEndpoint a, PortEndpoint b, String cableSpecId) {
        ControlPlaneDevice devA = this.devices.get(a.deviceNodeId());
        ControlPlaneDevice devB = this.devices.get(b.deviceNodeId());
        DevicePortDescriptor portA = (devA == null) ? null : devA.port(a.portIndex());
        DevicePortDescriptor portB = (devB == null) ? null : devB.port(b.portIndex());
        if (portA == null || portB == null) {
            return false;
        }
        SwitchPortConfig cfgA = this.switchPortConfigs.get(a);
        SwitchPortConfig cfgB = this.switchPortConfigs.get(b);
        boolean poeA = (cfgA != null) ? cfgA.poeEnabled() : portA.poeCapable();
        boolean poeB = (cfgB != null) ? cfgB.poeEnabled() : portB.poeCapable();
        if (!PortNegotiator.isCopperCable(cableSpecId)) {
            CableSpec spec = CablePalette.byId(cableSpecId);
            if (spec == null || !spec.domain().isData()) {
                return false;
            }
        }
        return PortNegotiator.canCarryPoe(portA, portB, cableSpecId, poeA, poeB);
    }

    private ApHardwareTier resolveApTier(long apDeviceNodeId, ControlPlaneDevice apDevice) {
        ApHardwareTier registered = this.apTiers.get(apDeviceNodeId);
        if (registered != null) {
            return registered;
        }
        ApHardwareTier inferred = ApHardwareTier.byItemId(apDevice.modelId());
        return (inferred != null) ? inferred : ApHardwareTier.WIFI6_1G;
    }

    private void enforceApSsidLimit(long apDeviceNodeId) {
        ControlPlaneDevice apDevice = this.devices.get(apDeviceNodeId);
        if (apDevice == null) {
            return;
        }
        ApHardwareTier tier = resolveApTier(apDeviceNodeId, apDevice);
        int count = 0;
        for (WirelessSsidConfig existing : this.wirelessSsids.values()) {
            if (existing.apDeviceNodeId() == apDeviceNodeId) {
                count++;
            }
        }
        if (count >= tier.maxSsids()) {
            throw new IllegalStateException(
                    "AP " + apDeviceNodeId + " (" + tier.itemId() + ") reached max SSID limit: " + tier.maxSsids()
            );
        }
    }

    private ControlPlaneDevice applyStaticIpOverlay(ControlPlaneDevice device) {
        DeviceStaticIpEntry ip = this.staticIps.get(device.deviceNodeId());
        if (ip == null) {
            return device;
        }
        return withStaticIp(device, ip.ipv4(), ip.prefixLength(), ip.gatewayIpv4());
    }

    private static ControlPlaneDevice withStaticIp(
            ControlPlaneDevice d,
            int ipv4,
            int prefixLen,
            int gatewayIpv4
    ) {
        return new ControlPlaneDevice(
                d.deviceNodeId(),
                d.role(),
                d.hostname(),
                d.modelId(),
                d.rackColumnIndex(),
                d.rackId(),
                d.baseU(),
                d.devicePowered(),
                d.poeBudgetFePerTick(),
                d.poeDrawFePerTick(),
                d.backplaneMbps(),
                d.l3ThroughputMbps(),
                d.ports(),
                ipv4,
                prefixLen,
                gatewayIpv4
        );
    }
}
