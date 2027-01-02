package de.mts.beyondstorage.neoforge.network.controlplane;

import de.mts.beyondstorage.core.controlplane.CompiledControlPlaneSnapshot;
import de.mts.beyondstorage.core.controlplane.CompiledIpLease;
import de.mts.beyondstorage.core.controlplane.ControlPlaneDevice;
import de.mts.beyondstorage.core.controlplane.ControlPlaneInput;
import de.mts.beyondstorage.core.controlplane.DevicePortDescriptor;
import de.mts.beyondstorage.core.controlplane.DeviceRole;
import de.mts.beyondstorage.core.controlplane.IpLeaseState;
import de.mts.beyondstorage.core.controlplane.MacFdbEntry;
import de.mts.beyondstorage.core.controlplane.PhysicalPortLink;
import de.mts.beyondstorage.core.controlplane.PortEndpoint;
import de.mts.beyondstorage.core.controlplane.PortMediaKind;
import de.mts.beyondstorage.core.controlplane.PortOperationalStatus;
import de.mts.beyondstorage.core.controlplane.RouterInterfaceBinding;
import de.mts.beyondstorage.core.controlplane.StaticRouteEntry;
import de.mts.beyondstorage.core.controlplane.SubnetDefinition;
import de.mts.beyondstorage.core.controlplane.SwitchPortConfig;
import de.mts.beyondstorage.core.controlplane.SwitchPortMode;
import de.mts.beyondstorage.core.controlplane.VlanBitset;
import de.mts.beyondstorage.core.controlplane.WirelessClientSession;
import de.mts.beyondstorage.core.controlplane.WirelessSsidConfig;
import de.mts.beyondstorage.core.fabric.FabricSnapshot;
import de.mts.beyondstorage.core.routing.AclFilterMode;
import de.mts.beyondstorage.core.routing.RouterAclRule;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.component.WirelessTerminalSessionComponent;
import de.mts.beyondstorage.neoforge.controlplane.NetworkControlPlaneManager;
import de.mts.beyondstorage.neoforge.controlplane.NetworkControlPlaneManager.PhysicalRackTrunkSummary;
import de.mts.beyondstorage.neoforge.controlplane.NetworkControlPlaneManager.ScannedSsid;
import de.mts.beyondstorage.neoforge.item.WirelessNetworkTerminalItem;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * S2C control-plane delta snapshot carrying compact UI DTO lists for devices, ports, physical links,
 * L2 switch port configurations and statuses, L3 subnets, router interfaces, static routes, ACL rules,
 * IPv4 leases, MAC FDB entries, wireless SSIDs/clients/scan results, PoE draw, physical inter-rack
 * trunks, action feedback notices, and active session state.
 */
public record ControlPlaneDeltaPayload(
        List<DeviceEntry> devices,
        List<PortEntry> ports,
        List<LinkEntry> links,
        List<SwitchPortConfigDto> switchPortConfigs,
        List<PortStatusEntry> portStatuses,
        List<SubnetEntry> subnets,
        List<RouterInterfaceEntry> routerInterfaces,
        List<StaticRouteDto> staticRoutes,
        List<AclRuleEntry> aclRules,
        List<IpLeaseEntry> ipLeases,
        List<MacFdbDto> macFdbEntries,
        List<SsidEntry> ssids,
        List<WirelessClientEntry> wirelessClients,
        List<NearbySsidEntry> nearbySsids,
        List<Long> nativeVlanMismatchLinkIds,
        List<PoeUsageEntry> poeUsedBySwitch,
        long totalAllocatedMbps,
        int maxEdgeUtilPct,
        int activeVlanId,
        int activeIpv4,
        int activeGatewayIpv4,
        String activeSsidName,
        List<RackTrunkEntry> rackTrunks,
        String lastActionNotice,
        boolean lastActionError
) implements CustomPacketPayload {
    public static final int MAX_LIST_ENTRIES = 16_384;
    public static final int MAX_STRING_LEN = 128;

    private static final long[] ALL_VLANS_SENTINEL = VlanBitset.allVlans();
    private static final DeviceRole[] DEVICE_ROLES = DeviceRole.values();
    private static final PortMediaKind[] PORT_MEDIA_KINDS = PortMediaKind.values();
    private static final PortOperationalStatus[] PORT_STATUSES = PortOperationalStatus.values();
    private static final IpLeaseState[] IP_LEASE_STATES = IpLeaseState.values();

    public static final CustomPacketPayload.Type<ControlPlaneDeltaPayload> TYPE =
            new CustomPacketPayload.Type<>(
                    Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "control_plane_delta")
            );

    public static final StreamCodec<FriendlyByteBuf, ControlPlaneDeltaPayload> STREAM_CODEC =
            StreamCodec.of(ControlPlaneDeltaPayload::encode, ControlPlaneDeltaPayload::decode);

    public static final ControlPlaneDeltaPayload EMPTY = new ControlPlaneDeltaPayload(
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            0L,
            0,
            0,
            0,
            0,
            "",
            List.of(),
            "",
            false
    );

    public ControlPlaneDeltaPayload {
        devices = safeList(devices);
        ports = safeList(ports);
        links = safeList(links);
        switchPortConfigs = safeList(switchPortConfigs);
        portStatuses = safeList(portStatuses);
        subnets = safeList(subnets);
        routerInterfaces = safeList(routerInterfaces);
        staticRoutes = safeList(staticRoutes);
        aclRules = safeList(aclRules);
        ipLeases = safeList(ipLeases);
        macFdbEntries = safeList(macFdbEntries);
        ssids = safeList(ssids);
        wirelessClients = safeList(wirelessClients);
        nearbySsids = safeList(nearbySsids);
        nativeVlanMismatchLinkIds = safeList(nativeVlanMismatchLinkIds);
        poeUsedBySwitch = safeList(poeUsedBySwitch);
        totalAllocatedMbps = Math.max(0L, totalAllocatedMbps);
        maxEdgeUtilPct = Math.clamp(maxEdgeUtilPct, 0, 100);
        activeVlanId = Math.clamp(activeVlanId, 0, SubnetDefinition.MAX_VLAN_ID);
        activeSsidName = clampString(activeSsidName);
        rackTrunks = safeList(rackTrunks);
        lastActionNotice = clampString(lastActionNotice);
    }

    public ControlPlaneDeltaPayload(
            List<DeviceEntry> devices,
            List<PortEntry> ports,
            List<LinkEntry> links,
            List<SwitchPortConfigDto> switchPortConfigs,
            List<PortStatusEntry> portStatuses,
            List<SubnetEntry> subnets,
            List<RouterInterfaceEntry> routerInterfaces,
            List<StaticRouteDto> staticRoutes,
            List<AclRuleEntry> aclRules,
            List<IpLeaseEntry> ipLeases,
            List<MacFdbDto> macFdbEntries,
            List<SsidEntry> ssids,
            List<WirelessClientEntry> wirelessClients,
            List<NearbySsidEntry> nearbySsids,
            List<Long> nativeVlanMismatchLinkIds,
            List<PoeUsageEntry> poeUsedBySwitch,
            long totalAllocatedMbps,
            int maxEdgeUtilPct,
            int activeVlanId,
            int activeIpv4,
            int activeGatewayIpv4,
            String activeSsidName
    ) {
        this(
                devices,
                ports,
                links,
                switchPortConfigs,
                portStatuses,
                subnets,
                routerInterfaces,
                staticRoutes,
                aclRules,
                ipLeases,
                macFdbEntries,
                ssids,
                wirelessClients,
                nearbySsids,
                nativeVlanMismatchLinkIds,
                poeUsedBySwitch,
                totalAllocatedMbps,
                maxEdgeUtilPct,
                activeVlanId,
                activeIpv4,
                activeGatewayIpv4,
                activeSsidName,
                List.of(),
                "",
                false
        );
    }

    // -------------------------------------------------------------------------
    // Compact UI DTOs
    // -------------------------------------------------------------------------

    public record DeviceEntry(
            long deviceNodeId,
            byte roleOrdinal,
            String hostname,
            String modelId,
            int rackColumnIndex,
            long rackId,
            int baseU,
            boolean devicePowered,
            boolean online,
            boolean poePowered,
            long poeBudgetFePerTick,
            long poeDrawFePerTick,
            long backplaneMbps,
            long l3ThroughputMbps,
            int staticIpv4,
            int staticPrefixLen,
            int staticGatewayIpv4,
            int displayBaseU
    ) {
        public DeviceEntry {
            hostname = clampString(hostname);
            modelId = clampString(modelId);
        }

        public DeviceEntry(
                long deviceNodeId,
                byte roleOrdinal,
                String hostname,
                String modelId,
                int rackColumnIndex,
                long rackId,
                int baseU,
                boolean devicePowered,
                boolean online,
                boolean poePowered,
                long poeBudgetFePerTick,
                long poeDrawFePerTick,
                long backplaneMbps,
                long l3ThroughputMbps,
                int staticIpv4,
                int staticPrefixLen,
                int staticGatewayIpv4
        ) {
            this(
                    deviceNodeId,
                    roleOrdinal,
                    hostname,
                    modelId,
                    rackColumnIndex,
                    rackId,
                    baseU,
                    devicePowered,
                    online,
                    poePowered,
                    poeBudgetFePerTick,
                    poeDrawFePerTick,
                    backplaneMbps,
                    l3ThroughputMbps,
                    staticIpv4,
                    staticPrefixLen,
                    staticGatewayIpv4,
                    baseU
            );
        }

        public DeviceRole role() {
            int idx = roleOrdinal & 0xFF;
            return (idx < DEVICE_ROLES.length) ? DEVICE_ROLES[idx] : DeviceRole.SERVER;
        }
    }

    public record PortEntry(
            long deviceNodeId,
            int portIndex,
            String label,
            boolean uplink,
            byte mediaOrdinal,
            long maxMbps,
            boolean poeCapable,
            long macAddress
    ) {
        public PortEntry {
            label = clampString(label);
        }

        public PortMediaKind mediaKind() {
            int idx = mediaOrdinal & 0xFF;
            return (idx < PORT_MEDIA_KINDS.length) ? PORT_MEDIA_KINDS[idx] : PortMediaKind.RJ45_COPPER;
        }
    }

    public record LinkEntry(
            long linkId,
            long deviceA,
            int portA,
            long deviceB,
            int portB,
            String cableSpecId,
            long negotiatedMbps,
            boolean carriesPoe,
            long physicalPathHash,
            boolean physicalMediaIntact
    ) {
        public LinkEntry {
            cableSpecId = clampString(cableSpecId);
        }
    }

    public record SwitchPortConfigDto(
            long deviceNodeId,
            int portIndex,
            boolean adminEnabled,
            boolean trunkMode,
            int nativeOrAccessVlan,
            List<Integer> allowedVlanIds,
            int lagGroupId,
            boolean poeEnabled
    ) {
        public SwitchPortConfigDto {
            allowedVlanIds = safeList(allowedVlanIds);
        }

        public SwitchPortMode mode() {
            return trunkMode ? SwitchPortMode.TRUNK : SwitchPortMode.ACCESS;
        }
    }

    public record PortStatusEntry(
            long deviceNodeId,
            int portIndex,
            byte statusOrdinal
    ) {
        public PortOperationalStatus status() {
            int idx = statusOrdinal & 0xFF;
            return (idx < PORT_STATUSES.length) ? PORT_STATUSES[idx] : PortOperationalStatus.UNPATCHED;
        }
    }

    public record SubnetEntry(
            int subnetId,
            String name,
            int vlanId,
            int networkIpv4,
            int prefixLength,
            int gatewayIpv4,
            boolean dhcpEnabled,
            int dhcpRangeStart,
            int dhcpRangeEnd
    ) {
        public SubnetEntry {
            name = clampString(name);
        }
    }

    public record RouterInterfaceEntry(
            long routerNodeId,
            int portIndex,
            int vlanId,
            int subnetId,
            boolean subInterfaceSvi
    ) {
    }

    public record StaticRouteDto(
            int routeId,
            long routerNodeId,
            int destinationNetworkIpv4,
            int prefixLength,
            int nextHopIpv4,
            int metric,
            boolean enabled
    ) {
    }

    public record AclRuleEntry(
            long routerNodeId,
            int ruleId,
            int priority,
            boolean enabled,
            int sourceVlanId,
            int targetVlanId,
            int permissionMask,
            byte filterModeCode,
            List<String> itemFilterIds,
            long bandwidthCapMbps
    ) {
        public AclRuleEntry {
            itemFilterIds = safeStringList(itemFilterIds);
        }

        public AclFilterMode filterMode() {
            return AclFilterMode.fromCode(filterModeCode);
        }
    }

    public record IpLeaseEntry(
            long deviceNodeId,
            int portIndex,
            int vlanId,
            int subnetId,
            int ipv4,
            int prefixLength,
            int gatewayIpv4,
            byte stateOrdinal,
            long macAddress
    ) {
        public IpLeaseState state() {
            int idx = stateOrdinal & 0xFF;
            return (idx < IP_LEASE_STATES.length) ? IP_LEASE_STATES[idx] : IpLeaseState.UNASSIGNED;
        }
    }

    public record MacFdbDto(
            long switchNodeId,
            long macAddress,
            int vlanId,
            int portIndex,
            long learnedFromDeviceId
    ) {
    }

    public record SsidEntry(
            int ssidId,
            long apDeviceNodeId,
            String ssidName,
            int vlanId,
            long maxBandwidthMbps,
            boolean passwordProtected,
            boolean enabled
    ) {
        public SsidEntry {
            ssidName = clampString(ssidName);
        }
    }

    public record WirelessClientEntry(
            long clientSessionId,
            String clientName,
            long apDeviceNodeId,
            int ssidId,
            int vlanId,
            int assignedIpv4,
            int rssiDbm,
            int signalBars,
            boolean interDimensional
    ) {
        public WirelessClientEntry {
            clientName = clampString(clientName);
        }
    }

    public record NearbySsidEntry(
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
            float distanceBlocks,
            boolean interDimensional
    ) {
        public NearbySsidEntry {
            apHostname = clampString(apHostname);
            ssidName = clampString(ssidName);
        }

        public static NearbySsidEntry fromScanned(ScannedSsid s) {
            return new NearbySsidEntry(
                    s.ssidId(),
                    s.apDeviceNodeId(),
                    s.apHostname(),
                    s.ssidName(),
                    s.vlanId(),
                    s.maxBandwidthMbps(),
                    s.passwordProtected(),
                    s.passcodeMatched(),
                    s.rssiDbm(),
                    s.signalBars(),
                    (float) s.distanceBlocks(),
                    s.interDimensional()
            );
        }
    }

    public record PoeUsageEntry(
            long switchNodeId,
            long usedFePerTick
    ) {
    }

    public record RackTrunkEntry(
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
        public RackTrunkEntry {
            primaryCableSpecId = clampString(primaryCableSpecId);
            maxMbps = Math.max(0L, maxMbps);
            totalStrands = Math.max(0, totalStrands);
            usedStrands = Math.max(0, usedStrands);
        }

        public static RackTrunkEntry fromSummary(PhysicalRackTrunkSummary s) {
            return new RackTrunkEntry(
                    s.rackColumnA(),
                    s.rackIdA(),
                    s.rackColumnB(),
                    s.rackIdB(),
                    s.primaryCableSpecId(),
                    s.maxMbps(),
                    s.totalStrands(),
                    s.usedStrands(),
                    s.hasOptical(),
                    s.hasCopper()
            );
        }
    }

    // -------------------------------------------------------------------------
    // Builders & push helper
    // -------------------------------------------------------------------------

    public static ControlPlaneDeltaPayload fromManager(
            NetworkControlPlaneManager manager,
            @Nullable ServerPlayer player,
            @Nullable List<NearbySsidEntry> overrideNearbySsids
    ) {
        return fromManager(manager, player, overrideNearbySsids, "", false);
    }

    public static ControlPlaneDeltaPayload fromManager(
            NetworkControlPlaneManager manager,
            @Nullable ServerPlayer player,
            @Nullable List<NearbySsidEntry> overrideNearbySsids,
            @Nullable String lastActionNotice,
            boolean lastActionError
    ) {
        int activeVlanId = 0;
        int activeIpv4 = 0;
        int activeGatewayIpv4 = 0;
        String activeSsidName = "";
        List<NearbySsidEntry> nearby = (overrideNearbySsids != null) ? overrideNearbySsids : List.of();

        if (player != null) {
            WirelessTerminalSessionComponent session = findActiveWirelessSession(player);
            if (session.isConnected()) {
                activeVlanId = session.connectedVlanId();
                activeIpv4 = session.assignedIpv4();
                activeGatewayIpv4 = session.gatewayIpv4();
                activeSsidName = session.connectedSsidName();
            }
            if (overrideNearbySsids == null) {
                String dimId = player.level().dimension().identifier().toString();
                String passcode = session.isConnected() ? session.passcodeCache() : "";
                List<ScannedSsid> scanned = manager.scanNearbySsids(
                        dimId, player.getX(), player.getY(), player.getZ(), passcode
                );
                if (!scanned.isEmpty()) {
                    List<NearbySsidEntry> entries = new ArrayList<>(scanned.size());
                    for (ScannedSsid s : scanned) {
                        entries.add(NearbySsidEntry.fromScanned(s));
                    }
                    nearby = entries;
                }
            }
        }

        return fromManager(
                manager, nearby, activeVlanId, activeIpv4, activeGatewayIpv4, activeSsidName,
                lastActionNotice, lastActionError
        );
    }

    public static ControlPlaneDeltaPayload fromManager(
            NetworkControlPlaneManager manager,
            @Nullable List<NearbySsidEntry> nearbySsids,
            int activeVlanId,
            int activeIpv4,
            int activeGatewayIpv4,
            String activeSsidName
    ) {
        return fromManager(manager, nearbySsids, activeVlanId, activeIpv4, activeGatewayIpv4, activeSsidName, "", false);
    }

    public static ControlPlaneDeltaPayload fromManager(
            NetworkControlPlaneManager manager,
            @Nullable List<NearbySsidEntry> nearbySsids,
            int activeVlanId,
            int activeIpv4,
            int activeGatewayIpv4,
            String activeSsidName,
            @Nullable String lastActionNotice,
            boolean lastActionError
    ) {
        ControlPlaneInput input = manager.buildInput();
        CompiledControlPlaneSnapshot snap = manager.getActiveSnapshot();

        Map<Integer, Integer> columnMinY = new HashMap<>();
        for (ControlPlaneDevice d : input.devices()) {
            int col = d.rackColumnIndex();
            if (col >= 0 && d.baseU() >= 0) {
                NodePos pos = manager.getDevicePosition(d.deviceNodeId());
                if (pos != null) {
                    columnMinY.merge(col, pos.y(), Math::min);
                }
            }
        }

        List<DeviceEntry> deviceEntries = new ArrayList<>(input.devices().size());
        List<PortEntry> portEntries = new ArrayList<>();
        List<PoeUsageEntry> poeEntries = new ArrayList<>();
        for (ControlPlaneDevice d : input.devices()) {
            long devId = d.deviceNodeId();
            int displayBaseU = d.baseU();
            if (d.rackColumnIndex() >= 0 && d.baseU() >= 0) {
                NodePos pos = manager.getDevicePosition(devId);
                Integer minY = columnMinY.get(d.rackColumnIndex());
                if (pos != null && minY != null) {
                    displayBaseU = (pos.y() - minY) * 16 + d.baseU();
                }
            }
            deviceEntries.add(new DeviceEntry(
                    devId,
                    (byte) d.role().ordinal(),
                    d.hostname(),
                    d.modelId(),
                    d.rackColumnIndex(),
                    d.rackId(),
                    d.baseU(),
                    d.devicePowered(),
                    snap.isDeviceOnline(devId),
                    snap.isDevicePoePowered(devId),
                    d.poeBudgetFePerTick(),
                    d.poeDrawFePerTick(),
                    d.backplaneMbps(),
                    d.l3ThroughputMbps(),
                    d.staticIpv4(),
                    d.staticPrefixLen(),
                    d.staticGatewayIpv4(),
                    displayBaseU
            ));
            for (DevicePortDescriptor p : d.ports()) {
                portEntries.add(new PortEntry(
                        devId,
                        p.portIndex(),
                        p.label(),
                        p.uplink(),
                        (byte) p.mediaKind().ordinal(),
                        p.maxMbps(),
                        p.poeCapable(),
                        p.macAddress()
                ));
            }
            if (d.poeBudgetFePerTick() > 0L) {
                poeEntries.add(new PoeUsageEntry(devId, snap.getPoeUsedFe(devId)));
            }
        }

        List<LinkEntry> linkEntries = new ArrayList<>(input.links().size());
        for (PhysicalPortLink link : input.links()) {
            linkEntries.add(new LinkEntry(
                    link.linkId(),
                    link.endpointA().deviceNodeId(),
                    link.endpointA().portIndex(),
                    link.endpointB().deviceNodeId(),
                    link.endpointB().portIndex(),
                    link.cableSpecId(),
                    link.negotiatedMbps(),
                    link.carriesPoe(),
                    link.physicalPathHash(),
                    link.physicalMediaIntact()
            ));
        }

        List<SwitchPortConfigDto> cfgEntries = new ArrayList<>(input.switchPortConfigs().size());
        for (Map.Entry<PortEndpoint, SwitchPortConfig> entry : input.switchPortConfigs().entrySet()) {
            SwitchPortConfig cfg = entry.getValue();
            List<Integer> allowed;
            if (cfg.mode() == SwitchPortMode.ACCESS) {
                allowed = List.of(cfg.nativeOrAccessVlan());
            } else {
                long[] bits = cfg.allowedVlanBitset();
                if (Arrays.equals(bits, ALL_VLANS_SENTINEL)) {
                    allowed = List.of();
                } else {
                    List<Integer> ids = new ArrayList<>();
                    for (int vlan = VlanBitset.MIN_VLAN_ID; vlan <= VlanBitset.MAX_VLAN_ID; vlan++) {
                        if (VlanBitset.contains(bits, vlan)) {
                            ids.add(vlan);
                        }
                    }
                    allowed = ids;
                }
            }
            cfgEntries.add(new SwitchPortConfigDto(
                    entry.getKey().deviceNodeId(),
                    cfg.portIndex(),
                    cfg.adminEnabled(),
                    cfg.mode() == SwitchPortMode.TRUNK,
                    cfg.nativeOrAccessVlan(),
                    allowed,
                    cfg.lagGroupId(),
                    cfg.poeEnabled()
            ));
        }

        Map<PortEndpoint, PortOperationalStatus> allStatuses = snap.getAllPortStatuses();
        List<PortStatusEntry> statusEntries = new ArrayList<>(allStatuses.size());
        for (Map.Entry<PortEndpoint, PortOperationalStatus> entry : allStatuses.entrySet()) {
            statusEntries.add(new PortStatusEntry(
                    entry.getKey().deviceNodeId(),
                    entry.getKey().portIndex(),
                    (byte) entry.getValue().ordinal()
            ));
        }

        List<SubnetEntry> subnetEntries = new ArrayList<>(input.subnets().size());
        for (SubnetDefinition s : input.subnets()) {
            subnetEntries.add(new SubnetEntry(
                    s.subnetId(),
                    s.name(),
                    s.vlanId(),
                    s.networkIpv4(),
                    s.prefixLength(),
                    s.gatewayIpv4(),
                    s.dhcpEnabled(),
                    s.dhcpRangeStart(),
                    s.dhcpRangeEnd()
            ));
        }

        List<RouterInterfaceEntry> routerIfEntries = new ArrayList<>(input.routerInterfaces().size());
        for (RouterInterfaceBinding r : input.routerInterfaces()) {
            routerIfEntries.add(new RouterInterfaceEntry(
                    r.routerNodeId(),
                    r.portIndex(),
                    r.vlanId(),
                    r.subnetId(),
                    r.subInterfaceSvi()
            ));
        }

        List<StaticRouteDto> routeEntries = new ArrayList<>(input.staticRoutes().size());
        for (StaticRouteEntry r : input.staticRoutes()) {
            routeEntries.add(new StaticRouteDto(
                    r.routeId(),
                    r.routerNodeId(),
                    r.destinationNetworkIpv4(),
                    r.prefixLength(),
                    r.nextHopIpv4(),
                    r.metric(),
                    r.enabled()
            ));
        }

        List<AclRuleEntry> aclEntries = new ArrayList<>();
        for (Map.Entry<Long, List<RouterAclRule>> entry : input.routerAclRules().entrySet()) {
            long routerNodeId = entry.getKey();
            for (RouterAclRule rule : entry.getValue()) {
                aclEntries.add(new AclRuleEntry(
                        routerNodeId,
                        rule.ruleId(),
                        rule.priority(),
                        rule.enabled(),
                        rule.sourceVlanId(),
                        rule.targetVlanId(),
                        rule.permissionMask(),
                        rule.filterMode().code(),
                        rule.itemFilterIds(),
                        rule.bandwidthCapMbps()
                ));
            }
        }

        List<CompiledIpLease> leases = snap.getIpLeases();
        List<IpLeaseEntry> leaseEntries = new ArrayList<>(leases.size());
        for (CompiledIpLease l : leases) {
            leaseEntries.add(new IpLeaseEntry(
                    l.deviceNodeId(),
                    l.portIndex(),
                    l.vlanId(),
                    l.subnetId(),
                    l.ipv4(),
                    l.prefixLength(),
                    l.gatewayIpv4(),
                    (byte) l.state().ordinal(),
                    l.macAddress()
            ));
        }

        List<MacFdbEntry> fdb = snap.getMacFdbEntries();
        List<MacFdbDto> fdbEntries = new ArrayList<>(fdb.size());
        for (MacFdbEntry m : fdb) {
            fdbEntries.add(new MacFdbDto(
                    m.switchNodeId(),
                    m.macAddress(),
                    m.vlanId(),
                    m.portIndex(),
                    m.learnedFromDeviceId()
            ));
        }

        List<SsidEntry> ssidEntries = new ArrayList<>(input.wirelessSsids().size());
        for (WirelessSsidConfig s : input.wirelessSsids()) {
            ssidEntries.add(new SsidEntry(
                    s.ssidId(),
                    s.apDeviceNodeId(),
                    s.ssidName(),
                    s.vlanId(),
                    s.maxBandwidthMbps(),
                    !s.passcodeOptional().isEmpty(),
                    s.enabled()
            ));
        }

        List<WirelessClientEntry> clientEntries = new ArrayList<>(input.wirelessClients().size());
        for (WirelessClientSession c : input.wirelessClients()) {
            clientEntries.add(new WirelessClientEntry(
                    c.clientSessionId(),
                    c.clientName(),
                    c.apDeviceNodeId(),
                    c.ssidId(),
                    c.vlanId(),
                    c.assignedIpv4(),
                    c.rssiDbm(),
                    c.signalBars(),
                    c.interDimensional()
            ));
        }

        List<PhysicalPortLink> mismatchLinks = snap.getNativeVlanMismatchLinks();
        List<Long> mismatchIds = new ArrayList<>(mismatchLinks.size());
        for (PhysicalPortLink link : mismatchLinks) {
            mismatchIds.add(link.linkId());
        }

        FabricSnapshot fabric = snap.getFabricSnapshot();
        long totalMbps = fabric.getTotalAllocatedMbps();
        int maxUtilPct = (int) Math.round(Math.clamp(fabric.maxEdgeUtilization() * 100.0, 0.0, 100.0));

        BeyondStorageRuntimeManager activeRuntime = BeyondStorageRuntimeManager.getActive();
        List<PhysicalRackTrunkSummary> rawTrunks;
        if (activeRuntime != null && activeRuntime.getControlPlaneManager() == manager) {
            rawTrunks = manager.summarizePhysicalRackTrunks(
                    activeRuntime.getWorldAccess(),
                    activeRuntime.getConductorAccess()
            );
        } else {
            rawTrunks = manager.summarizePhysicalRackTrunks(null, null);
        }
        List<RackTrunkEntry> trunkEntries;
        if (rawTrunks.isEmpty()) {
            trunkEntries = List.of();
        } else {
            trunkEntries = new ArrayList<>(rawTrunks.size());
            for (PhysicalRackTrunkSummary summary : rawTrunks) {
                trunkEntries.add(RackTrunkEntry.fromSummary(summary));
            }
        }

        return new ControlPlaneDeltaPayload(
                deviceEntries,
                portEntries,
                linkEntries,
                cfgEntries,
                statusEntries,
                subnetEntries,
                routerIfEntries,
                routeEntries,
                aclEntries,
                leaseEntries,
                fdbEntries,
                ssidEntries,
                clientEntries,
                nearbySsids == null ? List.of() : nearbySsids,
                mismatchIds,
                poeEntries,
                totalMbps,
                maxUtilPct,
                activeVlanId,
                activeIpv4,
                activeGatewayIpv4,
                activeSsidName,
                trunkEntries,
                lastActionNotice == null ? "" : lastActionNotice,
                lastActionError
        );
    }

    public static void sendToPlayer(
            ServerPlayer player,
            NetworkControlPlaneManager manager,
            @Nullable List<NearbySsidEntry> overrideNearbySsids
    ) {
        PacketDistributor.sendToPlayer(player, fromManager(manager, player, overrideNearbySsids));
    }

    public static void sendToPlayerWithNotice(
            ServerPlayer player,
            NetworkControlPlaneManager manager,
            String notice,
            boolean isError
    ) {
        PacketDistributor.sendToPlayer(player, fromManager(manager, player, null, notice, isError));
    }

    static WirelessTerminalSessionComponent findActiveWirelessSession(ServerPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof WirelessNetworkTerminalItem) {
            WirelessTerminalSessionComponent s = WirelessNetworkTerminalItem.getSession(main);
            if (s.isConnected()) {
                return s;
            }
        }
        ItemStack off = player.getOffhandItem();
        if (off.getItem() instanceof WirelessNetworkTerminalItem) {
            WirelessTerminalSessionComponent s = WirelessNetworkTerminalItem.getSession(off);
            if (s.isConnected()) {
                return s;
            }
        }
        return WirelessTerminalSessionComponent.DISCONNECTED;
    }

    // -------------------------------------------------------------------------
    // StreamCodec
    // -------------------------------------------------------------------------

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(FriendlyByteBuf buf, ControlPlaneDeltaPayload p) {
        writeList(buf, p.devices, (b, d) -> {
            ByteBufCodecs.VAR_LONG.encode(b, d.deviceNodeId);
            b.writeByte(d.roleOrdinal);
            ByteBufCodecs.STRING_UTF8.encode(b, d.hostname);
            ByteBufCodecs.STRING_UTF8.encode(b, d.modelId);
            ByteBufCodecs.VAR_INT.encode(b, d.rackColumnIndex);
            ByteBufCodecs.VAR_LONG.encode(b, d.rackId);
            ByteBufCodecs.VAR_INT.encode(b, d.baseU);
            b.writeBoolean(d.devicePowered);
            b.writeBoolean(d.online);
            b.writeBoolean(d.poePowered);
            ByteBufCodecs.VAR_LONG.encode(b, d.poeBudgetFePerTick);
            ByteBufCodecs.VAR_LONG.encode(b, d.poeDrawFePerTick);
            ByteBufCodecs.VAR_LONG.encode(b, d.backplaneMbps);
            ByteBufCodecs.VAR_LONG.encode(b, d.l3ThroughputMbps);
            b.writeInt(d.staticIpv4);
            ByteBufCodecs.VAR_INT.encode(b, d.staticPrefixLen);
            b.writeInt(d.staticGatewayIpv4);
            ByteBufCodecs.VAR_INT.encode(b, d.displayBaseU);
        });
        writeList(buf, p.ports, (b, pt) -> {
            ByteBufCodecs.VAR_LONG.encode(b, pt.deviceNodeId);
            ByteBufCodecs.VAR_INT.encode(b, pt.portIndex);
            ByteBufCodecs.STRING_UTF8.encode(b, pt.label);
            b.writeBoolean(pt.uplink);
            b.writeByte(pt.mediaOrdinal);
            ByteBufCodecs.VAR_LONG.encode(b, pt.maxMbps);
            b.writeBoolean(pt.poeCapable);
            b.writeLong(pt.macAddress);
        });
        writeList(buf, p.links, (b, l) -> {
            ByteBufCodecs.VAR_LONG.encode(b, l.linkId);
            ByteBufCodecs.VAR_LONG.encode(b, l.deviceA);
            ByteBufCodecs.VAR_INT.encode(b, l.portA);
            ByteBufCodecs.VAR_LONG.encode(b, l.deviceB);
            ByteBufCodecs.VAR_INT.encode(b, l.portB);
            ByteBufCodecs.STRING_UTF8.encode(b, l.cableSpecId);
            ByteBufCodecs.VAR_LONG.encode(b, l.negotiatedMbps);
            b.writeBoolean(l.carriesPoe);
            b.writeLong(l.physicalPathHash);
            b.writeBoolean(l.physicalMediaIntact);
        });
        writeList(buf, p.switchPortConfigs, (b, c) -> {
            ByteBufCodecs.VAR_LONG.encode(b, c.deviceNodeId);
            ByteBufCodecs.VAR_INT.encode(b, c.portIndex);
            b.writeBoolean(c.adminEnabled);
            b.writeBoolean(c.trunkMode);
            ByteBufCodecs.VAR_INT.encode(b, c.nativeOrAccessVlan);
            writeList(b, c.allowedVlanIds, ByteBufCodecs.VAR_INT::encode);
            ByteBufCodecs.VAR_INT.encode(b, c.lagGroupId);
            b.writeBoolean(c.poeEnabled);
        });
        writeList(buf, p.portStatuses, (b, s) -> {
            ByteBufCodecs.VAR_LONG.encode(b, s.deviceNodeId);
            ByteBufCodecs.VAR_INT.encode(b, s.portIndex);
            b.writeByte(s.statusOrdinal);
        });
        writeList(buf, p.subnets, (b, s) -> {
            ByteBufCodecs.VAR_INT.encode(b, s.subnetId);
            ByteBufCodecs.STRING_UTF8.encode(b, s.name);
            ByteBufCodecs.VAR_INT.encode(b, s.vlanId);
            b.writeInt(s.networkIpv4);
            ByteBufCodecs.VAR_INT.encode(b, s.prefixLength);
            b.writeInt(s.gatewayIpv4);
            b.writeBoolean(s.dhcpEnabled);
            b.writeInt(s.dhcpRangeStart);
            b.writeInt(s.dhcpRangeEnd);
        });
        writeList(buf, p.routerInterfaces, (b, r) -> {
            ByteBufCodecs.VAR_LONG.encode(b, r.routerNodeId);
            ByteBufCodecs.VAR_INT.encode(b, r.portIndex);
            ByteBufCodecs.VAR_INT.encode(b, r.vlanId);
            ByteBufCodecs.VAR_INT.encode(b, r.subnetId);
            b.writeBoolean(r.subInterfaceSvi);
        });
        writeList(buf, p.staticRoutes, (b, r) -> {
            ByteBufCodecs.VAR_INT.encode(b, r.routeId);
            ByteBufCodecs.VAR_LONG.encode(b, r.routerNodeId);
            b.writeInt(r.destinationNetworkIpv4);
            ByteBufCodecs.VAR_INT.encode(b, r.prefixLength);
            b.writeInt(r.nextHopIpv4);
            ByteBufCodecs.VAR_INT.encode(b, r.metric);
            b.writeBoolean(r.enabled);
        });
        writeList(buf, p.aclRules, (b, a) -> {
            ByteBufCodecs.VAR_LONG.encode(b, a.routerNodeId);
            ByteBufCodecs.VAR_INT.encode(b, a.ruleId);
            ByteBufCodecs.VAR_INT.encode(b, a.priority);
            b.writeBoolean(a.enabled);
            ByteBufCodecs.VAR_INT.encode(b, a.sourceVlanId);
            ByteBufCodecs.VAR_INT.encode(b, a.targetVlanId);
            ByteBufCodecs.VAR_INT.encode(b, a.permissionMask);
            b.writeByte(a.filterModeCode);
            writeList(b, a.itemFilterIds, ByteBufCodecs.STRING_UTF8::encode);
            ByteBufCodecs.VAR_LONG.encode(b, a.bandwidthCapMbps);
        });
        writeList(buf, p.ipLeases, (b, l) -> {
            ByteBufCodecs.VAR_LONG.encode(b, l.deviceNodeId);
            ByteBufCodecs.VAR_INT.encode(b, l.portIndex);
            ByteBufCodecs.VAR_INT.encode(b, l.vlanId);
            ByteBufCodecs.VAR_INT.encode(b, l.subnetId);
            b.writeInt(l.ipv4);
            ByteBufCodecs.VAR_INT.encode(b, l.prefixLength);
            b.writeInt(l.gatewayIpv4);
            b.writeByte(l.stateOrdinal);
            b.writeLong(l.macAddress);
        });
        writeList(buf, p.macFdbEntries, (b, m) -> {
            ByteBufCodecs.VAR_LONG.encode(b, m.switchNodeId);
            b.writeLong(m.macAddress);
            ByteBufCodecs.VAR_INT.encode(b, m.vlanId);
            ByteBufCodecs.VAR_INT.encode(b, m.portIndex);
            ByteBufCodecs.VAR_LONG.encode(b, m.learnedFromDeviceId);
        });
        writeList(buf, p.ssids, (b, s) -> {
            ByteBufCodecs.VAR_INT.encode(b, s.ssidId);
            ByteBufCodecs.VAR_LONG.encode(b, s.apDeviceNodeId);
            ByteBufCodecs.STRING_UTF8.encode(b, s.ssidName);
            ByteBufCodecs.VAR_INT.encode(b, s.vlanId);
            ByteBufCodecs.VAR_LONG.encode(b, s.maxBandwidthMbps);
            b.writeBoolean(s.passwordProtected);
            b.writeBoolean(s.enabled);
        });
        writeList(buf, p.wirelessClients, (b, c) -> {
            ByteBufCodecs.VAR_LONG.encode(b, c.clientSessionId);
            ByteBufCodecs.STRING_UTF8.encode(b, c.clientName);
            ByteBufCodecs.VAR_LONG.encode(b, c.apDeviceNodeId);
            ByteBufCodecs.VAR_INT.encode(b, c.ssidId);
            ByteBufCodecs.VAR_INT.encode(b, c.vlanId);
            b.writeInt(c.assignedIpv4);
            ByteBufCodecs.VAR_INT.encode(b, c.rssiDbm);
            ByteBufCodecs.VAR_INT.encode(b, c.signalBars);
            b.writeBoolean(c.interDimensional);
        });
        writeList(buf, p.nearbySsids, (b, n) -> {
            ByteBufCodecs.VAR_INT.encode(b, n.ssidId);
            ByteBufCodecs.VAR_LONG.encode(b, n.apDeviceNodeId);
            ByteBufCodecs.STRING_UTF8.encode(b, n.apHostname);
            ByteBufCodecs.STRING_UTF8.encode(b, n.ssidName);
            ByteBufCodecs.VAR_INT.encode(b, n.vlanId);
            ByteBufCodecs.VAR_LONG.encode(b, n.maxBandwidthMbps);
            b.writeBoolean(n.passwordProtected);
            b.writeBoolean(n.passcodeMatched);
            ByteBufCodecs.VAR_INT.encode(b, n.rssiDbm);
            ByteBufCodecs.VAR_INT.encode(b, n.signalBars);
            b.writeFloat(n.distanceBlocks);
            b.writeBoolean(n.interDimensional);
        });
        writeList(buf, p.nativeVlanMismatchLinkIds, ByteBufCodecs.VAR_LONG::encode);
        writeList(buf, p.poeUsedBySwitch, (b, u) -> {
            ByteBufCodecs.VAR_LONG.encode(b, u.switchNodeId);
            ByteBufCodecs.VAR_LONG.encode(b, u.usedFePerTick);
        });
        ByteBufCodecs.VAR_LONG.encode(buf, p.totalAllocatedMbps);
        ByteBufCodecs.VAR_INT.encode(buf, p.maxEdgeUtilPct);
        ByteBufCodecs.VAR_INT.encode(buf, p.activeVlanId);
        buf.writeInt(p.activeIpv4);
        buf.writeInt(p.activeGatewayIpv4);
        ByteBufCodecs.STRING_UTF8.encode(buf, p.activeSsidName);
        writeList(buf, p.rackTrunks, (b, t) -> {
            ByteBufCodecs.VAR_INT.encode(b, t.rackColumnA);
            ByteBufCodecs.VAR_LONG.encode(b, t.rackIdA);
            ByteBufCodecs.VAR_INT.encode(b, t.rackColumnB);
            ByteBufCodecs.VAR_LONG.encode(b, t.rackIdB);
            ByteBufCodecs.STRING_UTF8.encode(b, t.primaryCableSpecId);
            ByteBufCodecs.VAR_LONG.encode(b, t.maxMbps);
            ByteBufCodecs.VAR_INT.encode(b, t.totalStrands);
            ByteBufCodecs.VAR_INT.encode(b, t.usedStrands);
            b.writeBoolean(t.hasOptical);
            b.writeBoolean(t.hasCopper);
        });
        ByteBufCodecs.STRING_UTF8.encode(buf, p.lastActionNotice);
        buf.writeBoolean(p.lastActionError);
    }

    public static ControlPlaneDeltaPayload decode(FriendlyByteBuf buf) {
        List<DeviceEntry> devices = readList(buf, b -> new DeviceEntry(
                ByteBufCodecs.VAR_LONG.decode(b),
                b.readByte(),
                ByteBufCodecs.STRING_UTF8.decode(b),
                ByteBufCodecs.STRING_UTF8.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_LONG.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                b.readBoolean(),
                b.readBoolean(),
                b.readBoolean(),
                ByteBufCodecs.VAR_LONG.decode(b),
                ByteBufCodecs.VAR_LONG.decode(b),
                ByteBufCodecs.VAR_LONG.decode(b),
                ByteBufCodecs.VAR_LONG.decode(b),
                b.readInt(),
                ByteBufCodecs.VAR_INT.decode(b),
                b.readInt(),
                ByteBufCodecs.VAR_INT.decode(b)
        ));
        List<PortEntry> ports = readList(buf, b -> new PortEntry(
                ByteBufCodecs.VAR_LONG.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.STRING_UTF8.decode(b),
                b.readBoolean(),
                b.readByte(),
                ByteBufCodecs.VAR_LONG.decode(b),
                b.readBoolean(),
                b.readLong()
        ));
        List<LinkEntry> links = readList(buf, b -> new LinkEntry(
                ByteBufCodecs.VAR_LONG.decode(b),
                ByteBufCodecs.VAR_LONG.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_LONG.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.STRING_UTF8.decode(b),
                ByteBufCodecs.VAR_LONG.decode(b),
                b.readBoolean(),
                b.readLong(),
                b.readBoolean()
        ));
        List<SwitchPortConfigDto> switchPortConfigs = readList(buf, b -> new SwitchPortConfigDto(
                ByteBufCodecs.VAR_LONG.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                b.readBoolean(),
                b.readBoolean(),
                ByteBufCodecs.VAR_INT.decode(b),
                readList(b, ByteBufCodecs.VAR_INT::decode),
                ByteBufCodecs.VAR_INT.decode(b),
                b.readBoolean()
        ));
        List<PortStatusEntry> portStatuses = readList(buf, b -> new PortStatusEntry(
                ByteBufCodecs.VAR_LONG.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                b.readByte()
        ));
        List<SubnetEntry> subnets = readList(buf, b -> new SubnetEntry(
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.STRING_UTF8.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                b.readInt(),
                ByteBufCodecs.VAR_INT.decode(b),
                b.readInt(),
                b.readBoolean(),
                b.readInt(),
                b.readInt()
        ));
        List<RouterInterfaceEntry> routerInterfaces = readList(buf, b -> new RouterInterfaceEntry(
                ByteBufCodecs.VAR_LONG.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                b.readBoolean()
        ));
        List<StaticRouteDto> staticRoutes = readList(buf, b -> new StaticRouteDto(
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_LONG.decode(b),
                b.readInt(),
                ByteBufCodecs.VAR_INT.decode(b),
                b.readInt(),
                ByteBufCodecs.VAR_INT.decode(b),
                b.readBoolean()
        ));
        List<AclRuleEntry> aclRules = readList(buf, b -> new AclRuleEntry(
                ByteBufCodecs.VAR_LONG.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                b.readBoolean(),
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                b.readByte(),
                readList(b, ByteBufCodecs.STRING_UTF8::decode),
                ByteBufCodecs.VAR_LONG.decode(b)
        ));
        List<IpLeaseEntry> ipLeases = readList(buf, b -> new IpLeaseEntry(
                ByteBufCodecs.VAR_LONG.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                b.readInt(),
                ByteBufCodecs.VAR_INT.decode(b),
                b.readInt(),
                b.readByte(),
                b.readLong()
        ));
        List<MacFdbDto> macFdbEntries = readList(buf, b -> new MacFdbDto(
                ByteBufCodecs.VAR_LONG.decode(b),
                b.readLong(),
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_LONG.decode(b)
        ));
        List<SsidEntry> ssids = readList(buf, b -> new SsidEntry(
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_LONG.decode(b),
                ByteBufCodecs.STRING_UTF8.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_LONG.decode(b),
                b.readBoolean(),
                b.readBoolean()
        ));
        List<WirelessClientEntry> wirelessClients = readList(buf, b -> new WirelessClientEntry(
                ByteBufCodecs.VAR_LONG.decode(b),
                ByteBufCodecs.STRING_UTF8.decode(b),
                ByteBufCodecs.VAR_LONG.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                b.readInt(),
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                b.readBoolean()
        ));
        List<NearbySsidEntry> nearbySsids = readList(buf, b -> new NearbySsidEntry(
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_LONG.decode(b),
                ByteBufCodecs.STRING_UTF8.decode(b),
                ByteBufCodecs.STRING_UTF8.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_LONG.decode(b),
                b.readBoolean(),
                b.readBoolean(),
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                b.readFloat(),
                b.readBoolean()
        ));
        List<Long> mismatchIds = readList(buf, ByteBufCodecs.VAR_LONG::decode);
        List<PoeUsageEntry> poeUsedBySwitch = readList(buf, b -> new PoeUsageEntry(
                ByteBufCodecs.VAR_LONG.decode(b),
                ByteBufCodecs.VAR_LONG.decode(b)
        ));
        long totalAllocatedMbps = ByteBufCodecs.VAR_LONG.decode(buf);
        int maxEdgeUtilPct = ByteBufCodecs.VAR_INT.decode(buf);
        int activeVlanId = ByteBufCodecs.VAR_INT.decode(buf);
        int activeIpv4 = buf.readInt();
        int activeGatewayIpv4 = buf.readInt();
        String activeSsidName = ByteBufCodecs.STRING_UTF8.decode(buf);
        List<RackTrunkEntry> rackTrunks = readList(buf, b -> new RackTrunkEntry(
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_LONG.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_LONG.decode(b),
                ByteBufCodecs.STRING_UTF8.decode(b),
                ByteBufCodecs.VAR_LONG.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                ByteBufCodecs.VAR_INT.decode(b),
                b.readBoolean(),
                b.readBoolean()
        ));
        String lastActionNotice = ByteBufCodecs.STRING_UTF8.decode(buf);
        boolean lastActionError = buf.readBoolean();

        return new ControlPlaneDeltaPayload(
                devices,
                ports,
                links,
                switchPortConfigs,
                portStatuses,
                subnets,
                routerInterfaces,
                staticRoutes,
                aclRules,
                ipLeases,
                macFdbEntries,
                ssids,
                wirelessClients,
                nearbySsids,
                mismatchIds,
                poeUsedBySwitch,
                totalAllocatedMbps,
                maxEdgeUtilPct,
                activeVlanId,
                activeIpv4,
                activeGatewayIpv4,
                activeSsidName,
                rackTrunks,
                lastActionNotice,
                lastActionError
        );
    }

    @FunctionalInterface
    private interface EntryWriter<T> {
        void write(FriendlyByteBuf buf, T value);
    }

    @FunctionalInterface
    private interface EntryReader<T> {
        T read(FriendlyByteBuf buf);
    }

    private static <T> void writeList(FriendlyByteBuf buf, List<T> list, EntryWriter<T> writer) {
        int count = Math.min(list.size(), MAX_LIST_ENTRIES);
        ByteBufCodecs.VAR_INT.encode(buf, count);
        for (int i = 0; i < count; i++) {
            writer.write(buf, list.get(i));
        }
    }

    private static <T> List<T> readList(FriendlyByteBuf buf, EntryReader<T> reader) {
        int count = ByteBufCodecs.VAR_INT.decode(buf);
        if (count <= 0) {
            return List.of();
        }
        int safeCount = Math.min(count, MAX_LIST_ENTRIES);
        List<T> result = new ArrayList<>(safeCount);
        for (int i = 0; i < safeCount; i++) {
            result.add(reader.read(buf));
        }
        return List.copyOf(result);
    }

    private static <T> List<T> safeList(@Nullable List<T> input) {
        if (input == null || input.isEmpty()) {
            return List.of();
        }
        if (input.size() > MAX_LIST_ENTRIES) {
            return List.copyOf(input.subList(0, MAX_LIST_ENTRIES));
        }
        return List.copyOf(input);
    }

    private static List<String> safeStringList(@Nullable List<String> input) {
        if (input == null || input.isEmpty()) {
            return List.of();
        }
        int count = Math.min(input.size(), MAX_LIST_ENTRIES);
        List<String> copy = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            copy.add(clampString(input.get(i)));
        }
        return List.copyOf(copy);
    }

    private static String clampString(@Nullable String s) {
        if (s == null) {
            return "";
        }
        return s.length() > MAX_STRING_LEN ? s.substring(0, MAX_STRING_LEN) : s;
    }
}
