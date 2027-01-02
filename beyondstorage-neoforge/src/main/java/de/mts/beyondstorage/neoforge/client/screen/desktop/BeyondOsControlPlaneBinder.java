package de.mts.beyondstorage.neoforge.client.screen.desktop;

import de.mts.beyondstorage.core.controlplane.ApHardwareTier;
import de.mts.beyondstorage.core.controlplane.DeviceRole;
import de.mts.beyondstorage.core.controlplane.Ipv4Cidr;
import de.mts.beyondstorage.core.controlplane.PortMediaKind;
import de.mts.beyondstorage.core.controlplane.PortOperationalStatus;
import de.mts.beyondstorage.core.controlplane.RouteDiagnosticCode;
import de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary;
import de.mts.beyondstorage.core.storage.hsm.HsmTieringEngine;
import de.mts.beyondstorage.core.storage.hsm.StorageLayerRole;
import de.mts.beyondstorage.neoforge.client.locator.ServerLocatorBeaconManager;
import de.mts.beyondstorage.neoforge.client.screen.PatchToolPopupScreen;
import de.mts.beyondstorage.neoforge.client.ui.desktop.BeyondDesktopTokens;
import de.mts.beyondstorage.neoforge.client.ui.desktop.PortMatrixWidget;
import de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort;
import de.mts.beyondstorage.neoforge.network.controlplane.ControlPlaneDeltaPayload;
import de.mts.beyondstorage.neoforge.network.controlplane.PatchToolPopupOpenPayload;
import de.mts.beyondstorage.neoforge.network.controlplane.RouteTraceResultPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalTopologyDeltaPayload;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure adapter converting control-plane and HSM wire payloads into self-contained view models
 * consumed by BeyondOS desktop app views and {@link PatchToolPopupScreen}.
 *
 * <p>All conversions happen strictly on payload receipt or view switch — never per frame.
 */
public final class BeyondOsControlPlaneBinder {
    private static final int[] EMPTY_INT_ARRAY = new int[0];

    private BeyondOsControlPlaneBinder() {
    }

    // -------------------------------------------------------------------------
    // Patch Tool Popup
    // -------------------------------------------------------------------------

    public static PatchToolPopupScreen.PopupData toPatchToolPopupData(PatchToolPopupOpenPayload payload) {
        PatchToolPopupScreen.PendingSource pending = null;
        if (payload.hasPendingSource()) {
            pending = new PatchToolPopupScreen.PendingSource(
                    0L,
                    -1,
                    payload.pendingSourceDeviceNodeId(),
                    payload.pendingSourcePortIndex(),
                    payload.pendingSourceDeviceLabel(),
                    payload.pendingSourcePortLabel(),
                    ""
            );
        }
        List<PatchToolPopupScreen.PortRow> rows = new ArrayList<>(payload.ports().size());
        for (PatchToolPopupOpenPayload.PortSummaryEntry entry : payload.ports()) {
            String speedLabel = formatSpeedShort(entry.maxMbps());
            boolean patched = !entry.peerLabel().isEmpty();
            boolean poeExceeded = "POE_BUDGET_EXCEEDED".equals(entry.statusLabel());
            int statusColor = statusColorForName(entry.statusLabel());
            int speedColor = speedColorForMbps(entry.maxMbps());
            rows.add(new PatchToolPopupScreen.PortRow(
                    entry.portIndex(),
                    entry.label(),
                    entry.uplink() ? "UP" : "",
                    formatMediaBadgeFromName(entry.mediaLabel(), entry.maxMbps()),
                    speedLabel,
                    entry.poeCapable(),
                    entry.poeCapable() && patched && !poeExceeded,
                    poeExceeded,
                    entry.statusLabel(),
                    statusColor,
                    speedColor,
                    patched,
                    entry.peerLabel(),
                    0
            ));
        }
        return new PatchToolPopupScreen.PopupData(
                0L,
                -1,
                payload.targetDeviceNodeId(),
                payload.hostname(),
                payload.modelId(),
                "NODE",
                BeyondDesktopTokens.STATUS_L3,
                pending,
                rows
        );
    }

    // -------------------------------------------------------------------------
    // Network Desktop App View
    // -------------------------------------------------------------------------

    public static NetworkDesktopAppView.NetworkSnapshot toNetworkSnapshot(ControlPlaneDeltaPayload delta) {
        if (delta == null) {
            return new NetworkDesktopAppView.NetworkSnapshot(List.of(), List.of(), List.of());
        }

        Map<Long, ControlPlaneDeltaPayload.DeviceEntry> devById = new HashMap<>(delta.devices().size() * 2 + 1);
        for (ControlPlaneDeltaPayload.DeviceEntry d : delta.devices()) {
            devById.put(d.deviceNodeId(), d);
        }

        Map<Long, ControlPlaneDeltaPayload.PortEntry> portByKey = new HashMap<>(delta.ports().size() * 2 + 1);
        Map<Long, List<ControlPlaneDeltaPayload.PortEntry>> portsByDev = new HashMap<>();
        for (ControlPlaneDeltaPayload.PortEntry p : delta.ports()) {
            portByKey.put(endpointKey(p.deviceNodeId(), p.portIndex()), p);
            portsByDev.computeIfAbsent(p.deviceNodeId(), k -> new ArrayList<>()).add(p);
        }

        Map<Long, ControlPlaneDeltaPayload.SwitchPortConfigDto> cfgByKey = new HashMap<>();
        for (ControlPlaneDeltaPayload.SwitchPortConfigDto c : delta.switchPortConfigs()) {
            cfgByKey.put(endpointKey(c.deviceNodeId(), c.portIndex()), c);
        }

        Map<Long, PortOperationalStatus> statusByKey = new HashMap<>();
        for (ControlPlaneDeltaPayload.PortStatusEntry s : delta.portStatuses()) {
            statusByKey.put(endpointKey(s.deviceNodeId(), s.portIndex()), s.status());
        }

        Map<Long, ControlPlaneDeltaPayload.LinkEntry> linkByEndpoint = new HashMap<>();
        for (ControlPlaneDeltaPayload.LinkEntry l : delta.links()) {
            linkByEndpoint.put(endpointKey(l.deviceA(), l.portA()), l);
            linkByEndpoint.put(endpointKey(l.deviceB(), l.portB()), l);
        }

        Map<Long, ControlPlaneDeltaPayload.IpLeaseEntry> leaseByDev = new HashMap<>();
        for (ControlPlaneDeltaPayload.IpLeaseEntry lease : delta.ipLeases()) {
            leaseByDev.putIfAbsent(lease.deviceNodeId(), lease);
        }

        Set<Long> mismatchLinks = new HashSet<>(delta.nativeVlanMismatchLinkIds());

        List<NetworkDesktopAppView.DeviceView> devices = new ArrayList<>(delta.devices().size());
        for (ControlPlaneDeltaPayload.DeviceEntry d : delta.devices()) {
            List<ControlPlaneDeltaPayload.PortEntry> rawPorts = portsByDev.getOrDefault(d.deviceNodeId(), List.of());
            List<NetworkDesktopAppView.PortConfigView> portViews = new ArrayList<>(rawPorts.size());
            String uplinkSummary = "--";
            long totalLinkMbps = 0L;

            for (ControlPlaneDeltaPayload.PortEntry p : rawPorts) {
                long epKey = endpointKey(d.deviceNodeId(), p.portIndex());
                ControlPlaneDeltaPayload.SwitchPortConfigDto cfg = cfgByKey.get(epKey);
                PortOperationalStatus status = statusByKey.getOrDefault(epKey, PortOperationalStatus.UNPATCHED);
                ControlPlaneDeltaPayload.LinkEntry link = linkByEndpoint.get(epKey);

                long peerNodeId = -1L;
                int peerPortIdx = -1;
                String peerSummary = "";
                long negotiatedMbps = p.maxMbps();
                boolean carriesPoe = false;
                if (link != null) {
                    boolean isA = (link.deviceA() == d.deviceNodeId() && link.portA() == p.portIndex());
                    peerNodeId = isA ? link.deviceB() : link.deviceA();
                    peerPortIdx = isA ? link.portB() : link.portA();
                    ControlPlaneDeltaPayload.DeviceEntry peerDev = devById.get(peerNodeId);
                    ControlPlaneDeltaPayload.PortEntry peerPort = portByKey.get(endpointKey(peerNodeId, peerPortIdx));
                    String peerHost = (peerDev != null) ? peerDev.hostname() : ("node-" + peerNodeId);
                    String peerLabel = (peerPort != null) ? peerPort.label() : ("P" + (peerPortIdx + 1));
                    peerSummary = peerHost + ":" + peerLabel;
                    negotiatedMbps = link.negotiatedMbps() > 0L ? link.negotiatedMbps() : p.maxMbps();
                    carriesPoe = link.carriesPoe();
                    if (status == PortOperationalStatus.UP) {
                        totalLinkMbps += negotiatedMbps;
                    }
                    if (p.uplink() && "--".equals(uplinkSummary)) {
                        uplinkSummary = formatSpeedShort(negotiatedMbps);
                    }
                }

                boolean adminUp = (cfg == null) || cfg.adminEnabled();
                NetworkDesktopAppView.PortMode mode = (cfg != null && cfg.trunkMode())
                        ? NetworkDesktopAppView.PortMode.TRUNK
                        : NetworkDesktopAppView.PortMode.ACCESS;
                int vlan = (cfg != null) ? clampVlan(cfg.nativeOrAccessVlan()) : 1;
                boolean allowAll = (cfg == null) || cfg.allowedVlanIds().isEmpty();
                int[] allowedArr = (cfg == null || cfg.allowedVlanIds().isEmpty())
                        ? EMPTY_INT_ARRAY
                        : toIntArray(cfg.allowedVlanIds());
                int lag = (cfg != null) ? cfg.lagGroupId() : 0;
                boolean poeEnabled = (cfg != null) ? cfg.poeEnabled() : p.poeCapable();
                boolean poeExceeded = (status == PortOperationalStatus.POE_BUDGET_EXCEEDED);
                int poeWatts = (int) Math.min(999L, carriesPoe ? 15L : 0L);

                String tipLine1 = (p.uplink() ? "UPLINK " : "PORT ") + p.label()
                        + " [" + formatSpeedShort(p.maxMbps()) + " " + formatPortMediaTag(p.mediaKind(), p.maxMbps())
                        + (p.poeCapable() ? " | PoE" : "") + "]";
                String tipLine2 = status.name()
                        + (link != null ? (" @ " + formatSpeedShort(negotiatedMbps)) : "")
                        + " | " + mode.name() + " VLAN " + vlan
                        + (carriesPoe && !poeExceeded ? " | PoE ACTIVE" : "");
                String tipLine3 = !peerSummary.isEmpty()
                        ? ("Peer: " + peerSummary)
                        : (p.uplink()
                                ? "Unpatched Uplink Cage (Switch / Router Trunk)"
                                : "Unpatched Access Port (Server / AP / Endpoint)");
                String tip = tipLine1 + "\n" + tipLine2 + "\n" + tipLine3;

                portViews.add(new NetworkDesktopAppView.PortConfigView(
                        p.portIndex(),
                        p.label(),
                        p.uplink(),
                        toJackType(p.mediaKind(), p.maxMbps()),
                        toPortState(status),
                        adminUp,
                        mode,
                        vlan,
                        allowAll,
                        allowedArr,
                        lag,
                        p.poeCapable(),
                        poeEnabled,
                        carriesPoe && !poeExceeded,
                        poeExceeded,
                        poeWatts,
                        negotiatedMbps,
                        peerNodeId,
                        peerPortIdx,
                        peerSummary,
                        tip
                ));
            }

            ControlPlaneDeltaPayload.IpLeaseEntry lease = leaseByDev.get(d.deviceNodeId());
            boolean hasStatic = (d.staticIpv4() != 0 && d.staticPrefixLen() > 0);
            String ipStr = "--";
            int prefixLen = 24;
            String gwStr = "";
            int vlanId = 1;
            if (hasStatic) {
                ipStr = Ipv4Cidr.format(d.staticIpv4());
                prefixLen = d.staticPrefixLen();
                gwStr = (d.staticGatewayIpv4() != 0) ? Ipv4Cidr.format(d.staticGatewayIpv4()) : "";
            } else if (lease != null && lease.ipv4() != 0) {
                ipStr = Ipv4Cidr.format(lease.ipv4());
                prefixLen = lease.prefixLength();
                gwStr = (lease.gatewayIpv4() != 0) ? Ipv4Cidr.format(lease.gatewayIpv4()) : "";
                vlanId = Math.max(1, lease.vlanId());
            }

            DeviceRole role = d.role();
            String rackGroupLabel = formatRackGroupLabel(d.rackColumnIndex(), d.rackId());
            String trafficSummary = formatSpeedShort(totalLinkMbps);
            String devTip = d.hostname() + " [" + role.name() + "] " + d.modelId()
                    + (ipStr.equals("--") ? "" : (" | " + ipStr + "/" + prefixLen));

            devices.add(new NetworkDesktopAppView.DeviceView(
                    d.deviceNodeId(),
                    d.hostname().isEmpty() ? ("DEV-" + d.deviceNodeId()) : d.hostname(),
                    shortRoleLabel(role),
                    d.roleOrdinal(),
                    roleTier(role),
                    d.modelId(),
                    ipStr,
                    prefixLen,
                    gwStr,
                    !hasStatic,
                    vlanId,
                    uplinkSummary,
                    trafficSummary,
                    totalLinkMbps,
                    0,
                    d.online(),
                    d.poePowered(),
                    roleAccentColor(role),
                    devTip,
                    portViews,
                    d.rackColumnIndex(),
                    d.rackId(),
                    rackGroupLabel,
                    d.displayBaseU()
            ));
        }

        List<NetworkDesktopAppView.LinkView> links = new ArrayList<>(delta.links().size());
        for (ControlPlaneDeltaPayload.LinkEntry l : delta.links()) {
            long epA = endpointKey(l.deviceA(), l.portA());
            long epB = endpointKey(l.deviceB(), l.portB());
            PortOperationalStatus sA = statusByKey.getOrDefault(epA, PortOperationalStatus.UP);
            PortOperationalStatus sB = statusByKey.getOrDefault(epB, PortOperationalStatus.UP);
            boolean stpBlocked = (sA == PortOperationalStatus.STP_ALTERNATE_BLOCKING
                    || sB == PortOperationalStatus.STP_ALTERNATE_BLOCKING);
            boolean lacpSusp = (sA == PortOperationalStatus.LACP_SUSPENDED
                    || sB == PortOperationalStatus.LACP_SUSPENDED);
            ControlPlaneDeltaPayload.SwitchPortConfigDto cfgA = cfgByKey.get(epA);
            int vlanId = (cfgA != null) ? cfgA.nativeOrAccessVlan() : 1;
            String label = formatSpeedShort(l.negotiatedMbps())
                    + (mismatchLinks.contains(l.linkId()) ? " [VLAN MISMATCH]" : "");

            links.add(new NetworkDesktopAppView.LinkView(
                    l.linkId(),
                    l.deviceA(),
                    l.portA(),
                    l.deviceB(),
                    l.portB(),
                    l.negotiatedMbps(),
                    delta.maxEdgeUtilPct(),
                    l.carriesPoe(),
                    stpBlocked,
                    !l.physicalMediaIntact(),
                    lacpSusp,
                    vlanId,
                    label
            ));
        }

        List<NetworkDesktopAppView.MacFdbEntryView> fdb = new ArrayList<>(delta.macFdbEntries().size());
        for (ControlPlaneDeltaPayload.MacFdbDto entry : delta.macFdbEntries()) {
            ControlPlaneDeltaPayload.PortEntry egress = portByKey.get(endpointKey(entry.switchNodeId(), entry.portIndex()));
            ControlPlaneDeltaPayload.DeviceEntry learnedDev = devById.get(entry.learnedFromDeviceId());
            fdb.add(new NetworkDesktopAppView.MacFdbEntryView(
                    entry.switchNodeId(),
                    formatMac(entry.macAddress()),
                    entry.vlanId(),
                    entry.portIndex(),
                    (egress != null) ? egress.label() : ("P" + (entry.portIndex() + 1)),
                    false,
                    0,
                    (learnedDev != null) ? learnedDev.hostname() : ""
            ));
        }

        List<NetworkDesktopAppView.RackTrunkView> rackTrunks = new ArrayList<>(delta.rackTrunks().size());
        for (ControlPlaneDeltaPayload.RackTrunkEntry t : delta.rackTrunks()) {
            String labelA = formatRackGroupLabel(t.rackColumnA(), t.rackIdA());
            String labelB = formatRackGroupLabel(t.rackColumnB(), t.rackIdB());
            String cableBadge = formatCableTrunkBadge(t.primaryCableSpecId(), t.maxMbps(), t.hasOptical(), t.hasCopper());
            String mediaText = (t.hasOptical() && t.hasCopper())
                    ? "Optical + Copper"
                    : (t.hasOptical() ? "Optical Fiber/DAC" : (t.hasCopper() ? "Copper RJ45" : "Data"));
            String tip = labelA + " <-> " + labelB
                    + "\n" + cableBadge + " (" + mediaText + ")"
                    + "\nStrands: " + t.usedStrands() + "/" + t.totalStrands() + " patched";
            rackTrunks.add(new NetworkDesktopAppView.RackTrunkView(
                    labelA,
                    labelB,
                    cableBadge,
                    t.maxMbps(),
                    t.usedStrands(),
                    t.totalStrands(),
                    t.hasOptical(),
                    t.hasCopper(),
                    tip
            ));
        }

        return new NetworkDesktopAppView.NetworkSnapshot(devices, links, fdb, rackTrunks);
    }

    public static String formatRackGroupLabel(int rackColumnIndex, long rackId) {
        if (rackColumnIndex >= 0) {
            return "RACK " + (rackColumnIndex < 9 ? "0" : "") + (rackColumnIndex + 1);
        }
        if (rackId > 0L) {
            return "RACK #" + rackId;
        }
        return "PERIPHERALS";
    }

    public static String formatCableTrunkBadge(
            @Nullable String cableSpecId,
            long maxMbps,
            boolean hasOptical,
            boolean hasCopper
    ) {
        String id = (cableSpecId == null) ? "" : cableSpecId.trim().toLowerCase(Locale.ROOT);
        return switch (id) {
            case "fiber_om4_100g" -> "OM4 100G";
            case "fiber_os2_100g" -> "OS2 100G";
            case "mpo_400g", "mpo_trunk_400g" -> "MPO 400G";
            case "osfp_800g", "mpo_800g" -> "MPO 800G";
            case "dac_100g" -> "DAC 100G";
            case "dac_25g" -> "DAC 25G";
            case "cat_6a_10g", "network_cable" -> "CAT6A 10G";
            case "cat_7_25g" -> "CAT7 25G";
            case "cat_7_10g" -> "CAT7 10G";
            default -> {
                String spd = formatSpeedShort(maxMbps);
                if (hasOptical) {
                    yield "FIBER " + spd;
                }
                if (hasCopper) {
                    yield "CAT6A " + spd;
                }
                yield spd.equals("--") ? "TRUNK" : spd;
            }
        };
    }

    // -------------------------------------------------------------------------
    // Routing & Firewall Desktop App View
    // -------------------------------------------------------------------------

    public static RoutingDesktopAppView.Snapshot toRoutingSnapshot(
            ControlPlaneDeltaPayload delta,
            @Nullable RouteTraceResultPayload lastTrace
    ) {
        if (delta == null) {
            return RoutingDesktopAppView.Snapshot.EMPTY;
        }

        Map<Long, List<ControlPlaneDeltaPayload.PortEntry>> portsByDev = new HashMap<>();
        Map<Long, ControlPlaneDeltaPayload.PortEntry> portByKey = new HashMap<>();
        for (ControlPlaneDeltaPayload.PortEntry p : delta.ports()) {
            portsByDev.computeIfAbsent(p.deviceNodeId(), k -> new ArrayList<>()).add(p);
            portByKey.put(endpointKey(p.deviceNodeId(), p.portIndex()), p);
        }

        Map<Long, PortOperationalStatus> statusByKey = new HashMap<>();
        for (ControlPlaneDeltaPayload.PortStatusEntry s : delta.portStatuses()) {
            statusByKey.put(endpointKey(s.deviceNodeId(), s.portIndex()), s.status());
        }

        Map<Integer, ControlPlaneDeltaPayload.RouterInterfaceEntry> ifaceBySubnet = new HashMap<>();
        Map<Long, ControlPlaneDeltaPayload.RouterInterfaceEntry> ifaceByRouterPort = new HashMap<>();
        Map<Long, Integer> subnetCountByRouter = new HashMap<>();
        for (ControlPlaneDeltaPayload.RouterInterfaceEntry ri : delta.routerInterfaces()) {
            ifaceBySubnet.putIfAbsent(ri.subnetId(), ri);
            ifaceByRouterPort.putIfAbsent(endpointKey(ri.routerNodeId(), ri.portIndex()), ri);
            subnetCountByRouter.merge(ri.routerNodeId(), 1, Integer::sum);
        }

        Map<Integer, Integer> clientCountBySubnet = new HashMap<>();
        Map<Long, ControlPlaneDeltaPayload.IpLeaseEntry> leaseByDev = new HashMap<>();
        for (ControlPlaneDeltaPayload.IpLeaseEntry l : delta.ipLeases()) {
            if (l.subnetId() > 0) {
                clientCountBySubnet.merge(l.subnetId(), 1, Integer::sum);
            }
            leaseByDev.putIfAbsent(l.deviceNodeId(), l);
        }

        List<RoutingDesktopAppView.RouterView> routers = new ArrayList<>();
        long defaultRouterId = 0L;
        for (ControlPlaneDeltaPayload.DeviceEntry d : delta.devices()) {
            if (d.role() != DeviceRole.L3_ROUTER) {
                continue;
            }
            if (defaultRouterId == 0L) {
                defaultRouterId = d.deviceNodeId();
            }
            List<ControlPlaneDeltaPayload.PortEntry> rawPorts = portsByDev.getOrDefault(d.deviceNodeId(), List.of());
            List<RoutingDesktopAppView.RouterPortView> rpViews = new ArrayList<>(rawPorts.size());
            for (ControlPlaneDeltaPayload.PortEntry p : rawPorts) {
                long epKey = endpointKey(d.deviceNodeId(), p.portIndex());
                ControlPlaneDeltaPayload.RouterInterfaceEntry ri = ifaceByRouterPort.get(epKey);
                PortOperationalStatus st = statusByKey.getOrDefault(epKey, PortOperationalStatus.UNPATCHED);
                rpViews.add(new RoutingDesktopAppView.RouterPortView(
                        p.portIndex(),
                        p.label(),
                        (ri != null) ? ri.vlanId() : 0,
                        (ri != null) ? ri.subnetId() : 0,
                        st.name(),
                        st == PortOperationalStatus.UP
                ));
            }
            routers.add(new RoutingDesktopAppView.RouterView(
                    d.deviceNodeId(),
                    d.hostname().isEmpty() ? ("ROUTER-" + d.deviceNodeId()) : d.hostname(),
                    d.modelId(),
                    d.l3ThroughputMbps(),
                    delta.totalAllocatedMbps(),
                    subnetCountByRouter.getOrDefault(d.deviceNodeId(), 0),
                    rawPorts.size(),
                    d.online(),
                    rpViews
            ));
        }

        List<RoutingDesktopAppView.SubnetView> subnets = new ArrayList<>(delta.subnets().size());
        for (ControlPlaneDeltaPayload.SubnetEntry s : delta.subnets()) {
            ControlPlaneDeltaPayload.RouterInterfaceEntry ri = ifaceBySubnet.get(s.subnetId());
            long routerId = (ri != null) ? ri.routerNodeId() : defaultRouterId;
            int portIdx = (ri != null) ? ri.portIndex() : -1;
            ControlPlaneDeltaPayload.PortEntry pe = (portIdx >= 0) ? portByKey.get(endpointKey(routerId, portIdx)) : null;
            String cidr = Ipv4Cidr.formatCidr(s.networkIpv4(), s.prefixLength());
            String gw = (s.gatewayIpv4() != 0) ? Ipv4Cidr.format(s.gatewayIpv4()) : "";
            String range = (s.dhcpRangeStart() != 0 && s.dhcpRangeEnd() != 0)
                    ? (Ipv4Cidr.format(s.dhcpRangeStart()) + "-" + Ipv4Cidr.format(s.dhcpRangeEnd()))
                    : "";
            subnets.add(new RoutingDesktopAppView.SubnetView(
                    s.subnetId(),
                    routerId,
                    s.name(),
                    s.vlanId(),
                    cidr,
                    gw,
                    s.dhcpEnabled(),
                    range,
                    clientCountBySubnet.getOrDefault(s.subnetId(), 0),
                    0L,
                    portIdx,
                    (pe != null) ? pe.label() : ""
            ));
        }

        List<RoutingDesktopAppView.StaticRouteView> routes = new ArrayList<>(delta.staticRoutes().size());
        for (ControlPlaneDeltaPayload.StaticRouteDto r : delta.staticRoutes()) {
            routes.add(new RoutingDesktopAppView.StaticRouteView(
                    r.routeId(),
                    r.routerNodeId(),
                    Ipv4Cidr.formatCidr(r.destinationNetworkIpv4(), r.prefixLength()),
                    Ipv4Cidr.format(r.nextHopIpv4()),
                    r.metric(),
                    r.enabled()
            ));
        }

        List<RoutingDesktopAppView.AclRuleView> acls = new ArrayList<>(delta.aclRules().size());
        for (ControlPlaneDeltaPayload.AclRuleEntry a : delta.aclRules()) {
            acls.add(new RoutingDesktopAppView.AclRuleView(
                    a.ruleId(),
                    a.routerNodeId(),
                    a.priority(),
                    a.enabled(),
                    a.sourceVlanId(),
                    a.targetVlanId(),
                    a.permissionMask(),
                    a.filterMode().name(),
                    a.itemFilterIds(),
                    a.bandwidthCapMbps(),
                    0L,
                    0L
            ));
        }

        List<RoutingDesktopAppView.TraceDeviceView> traceDevices = new ArrayList<>(delta.devices().size());
        for (ControlPlaneDeltaPayload.DeviceEntry d : delta.devices()) {
            ControlPlaneDeltaPayload.IpLeaseEntry l = leaseByDev.get(d.deviceNodeId());
            String ip = (d.staticIpv4() != 0)
                    ? Ipv4Cidr.format(d.staticIpv4())
                    : ((l != null && l.ipv4() != 0) ? Ipv4Cidr.format(l.ipv4()) : "--");
            int vlan = (l != null) ? l.vlanId() : 0;
            traceDevices.add(new RoutingDesktopAppView.TraceDeviceView(
                    d.deviceNodeId(),
                    d.hostname().isEmpty() ? ("DEV-" + d.deviceNodeId()) : d.hostname(),
                    shortRoleLabel(d.role()),
                    vlan,
                    ip
            ));
        }

        RoutingDesktopAppView.TraceResultView traceVm = (lastTrace != null) ? toTraceResultView(lastTrace) : null;
        return new RoutingDesktopAppView.Snapshot(
                routers,
                subnets,
                routes,
                acls,
                List.of(),
                traceDevices,
                traceVm
        );
    }

    public static RoutingDesktopAppView.TraceResultView toTraceResultView(RouteTraceResultPayload payload) {
        List<RoutingDesktopAppView.TraceHopView> hops = new ArrayList<>(payload.hops().size());
        for (RouteTraceResultPayload.HopEntry h : payload.hops()) {
            RouteDiagnosticCode code = h.code();
            boolean ok = isDiagnosticOk(code);
            hops.add(new RoutingDesktopAppView.TraceHopView(
                    h.hopIndex(),
                    h.deviceName(),
                    h.portIndex() >= 0 ? ("P" + (h.portIndex() + 1)) : "--",
                    h.vlanId(),
                    h.action(),
                    formatSpeedShort(h.bottleneckMbps()),
                    code.name(),
                    ok
            ));
        }
        return new RoutingDesktopAppView.TraceResultView(
                payload.reachable(),
                payload.finalCode().name(),
                payload.bottleneckMbps(),
                payload.simulatedRttUs(),
                payload.matchedAclRuleId(),
                payload.grantedPermissions(),
                hops
        );
    }

    private static boolean isDiagnosticOk(RouteDiagnosticCode code) {
        String name = code.name();
        return name.startsWith("OK");
    }

    // -------------------------------------------------------------------------
    // Wireless Desktop App View
    // -------------------------------------------------------------------------

    public static WirelessDesktopAppView.WirelessViewModel toWirelessViewModel(ControlPlaneDeltaPayload delta) {
        if (delta == null) {
            return WirelessDesktopAppView.WirelessViewModel.empty();
        }

        Map<Long, ControlPlaneDeltaPayload.DeviceEntry> devById = new HashMap<>();
        for (ControlPlaneDeltaPayload.DeviceEntry d : delta.devices()) {
            devById.put(d.deviceNodeId(), d);
        }

        Map<Integer, ControlPlaneDeltaPayload.SubnetEntry> subnetByVlan = new HashMap<>();
        Set<Integer> vlanSet = new LinkedHashSet<>();
        for (ControlPlaneDeltaPayload.SubnetEntry s : delta.subnets()) {
            subnetByVlan.putIfAbsent(s.vlanId(), s);
            if (s.vlanId() > 0) {
                vlanSet.add(s.vlanId());
            }
        }
        if (vlanSet.isEmpty()) {
            vlanSet.add(1);
        }

        Map<Long, List<WirelessDesktopAppView.SsidEntry>> ssidsByAp = new HashMap<>();
        Map<Integer, String> ssidNameById = new HashMap<>();
        for (ControlPlaneDeltaPayload.SsidEntry s : delta.ssids()) {
            ssidNameById.put(s.ssidId(), s.ssidName());
            ssidsByAp.computeIfAbsent(s.apDeviceNodeId(), k -> new ArrayList<>())
                    .add(new WirelessDesktopAppView.SsidEntry(
                            s.ssidId(),
                            s.apDeviceNodeId(),
                            s.ssidName(),
                            s.vlanId(),
                            s.maxBandwidthMbps(),
                            s.passwordProtected() ? "***" : "",
                            s.enabled()
                    ));
        }

        Map<Long, Integer> clientsByAp = new HashMap<>();
        for (ControlPlaneDeltaPayload.WirelessClientEntry c : delta.wirelessClients()) {
            clientsByAp.merge(c.apDeviceNodeId(), 1, Integer::sum);
        }

        Map<Long, ControlPlaneDeltaPayload.IpLeaseEntry> leaseByDev = new HashMap<>();
        for (ControlPlaneDeltaPayload.IpLeaseEntry l : delta.ipLeases()) {
            leaseByDev.putIfAbsent(l.deviceNodeId(), l);
        }

        List<WirelessDesktopAppView.AccessPointEntry> aps = new ArrayList<>();
        for (ControlPlaneDeltaPayload.DeviceEntry d : delta.devices()) {
            if (d.role() != DeviceRole.ACCESS_POINT) {
                continue;
            }
            ApHardwareTier tier = ApHardwareTier.byItemId(d.modelId());
            if (tier == null) {
                tier = ApHardwareTier.WIFI6_1G;
            }
            ControlPlaneDeltaPayload.IpLeaseEntry lease = leaseByDev.get(d.deviceNodeId());
            String ip = (d.staticIpv4() != 0)
                    ? Ipv4Cidr.format(d.staticIpv4())
                    : ((lease != null && lease.ipv4() != 0) ? Ipv4Cidr.format(lease.ipv4()) : "--");
            aps.add(new WirelessDesktopAppView.AccessPointEntry(
                    d.deviceNodeId(),
                    d.hostname().isEmpty() ? ("AP-" + d.deviceNodeId()) : d.hostname(),
                    tier.itemId(),
                    tier.itemId(),
                    ip,
                    formatSpeedShort(tier.maxMbps()),
                    tier.poeDrawFePerTick(),
                    d.poePowered(),
                    tier.rangeBlocks(),
                    clientsByAp.getOrDefault(d.deviceNodeId(), 0),
                    tier.maxSsids(),
                    tier.maxMbps(),
                    tier.supportsDimRelay(),
                    false,
                    d.online(),
                    d.online() ? (d.poePowered() ? "ONLINE" : "NO POE") : "OFFLINE",
                    ssidsByAp.getOrDefault(d.deviceNodeId(), List.of())
            ));
        }

        List<WirelessDesktopAppView.NearbyWifiEntry> nearby = new ArrayList<>(delta.nearbySsids().size());
        for (ControlPlaneDeltaPayload.NearbySsidEntry n : delta.nearbySsids()) {
            ControlPlaneDeltaPayload.SubnetEntry sub = subnetByVlan.get(n.vlanId());
            String cidr = (sub != null) ? Ipv4Cidr.formatCidr(sub.networkIpv4(), sub.prefixLength()) : "--";
            boolean connected = !delta.activeSsidName().isEmpty()
                    && delta.activeSsidName().equals(n.ssidName())
                    && delta.activeVlanId() == n.vlanId();
            nearby.add(new WirelessDesktopAppView.NearbyWifiEntry(
                    endpointKey(n.apDeviceNodeId(), n.ssidId()),
                    n.apDeviceNodeId(),
                    n.ssidId(),
                    n.ssidName(),
                    n.apHostname(),
                    n.vlanId(),
                    cidr,
                    n.rssiDbm(),
                    n.signalBars(),
                    n.passwordProtected(),
                    connected,
                    n.interDimensional()
            ));
        }

        List<WirelessDesktopAppView.WirelessClientEntry> clients = new ArrayList<>(delta.wirelessClients().size());
        for (ControlPlaneDeltaPayload.WirelessClientEntry c : delta.wirelessClients()) {
            ControlPlaneDeltaPayload.DeviceEntry ap = devById.get(c.apDeviceNodeId());
            clients.add(new WirelessDesktopAppView.WirelessClientEntry(
                    c.clientSessionId(),
                    c.clientName(),
                    c.apDeviceNodeId(),
                    (ap != null) ? ap.hostname() : ("AP-" + c.apDeviceNodeId()),
                    c.ssidId(),
                    ssidNameById.getOrDefault(c.ssidId(), "SSID-" + c.ssidId()),
                    c.vlanId(),
                    (c.assignedIpv4() != 0) ? Ipv4Cidr.format(c.assignedIpv4()) : "--",
                    c.rssiDbm(),
                    c.signalBars(),
                    c.interDimensional() ? "CROSS-DIM" : "LOCAL",
                    c.interDimensional()
            ));
        }

        WirelessDesktopAppView.ActiveConnectionBanner banner;
        if (!delta.activeSsidName().isEmpty()) {
            banner = new WirelessDesktopAppView.ActiveConnectionBanner(
                    true,
                    "wireless_network_terminal",
                    delta.activeSsidName(),
                    (delta.activeIpv4() != 0) ? Ipv4Cidr.format(delta.activeIpv4()) : "--",
                    delta.activeVlanId(),
                    (delta.activeGatewayIpv4() != 0) ? Ipv4Cidr.format(delta.activeGatewayIpv4()) : "--",
                    -50,
                    4,
                    "CONNECTED"
            );
        } else {
            banner = WirelessDesktopAppView.ActiveConnectionBanner.disconnected();
        }

        return new WirelessDesktopAppView.WirelessViewModel(
                aps,
                nearby,
                clients,
                banner,
                new ArrayList<>(vlanSet),
                "",
                BeyondDesktopTokens.TEXT_SECONDARY
        );
    }

    // -------------------------------------------------------------------------
    // Volumes / HSM Desktop App View
    // -------------------------------------------------------------------------

    public static VolumesDesktopAppView.SnapshotVm toVolumesSnapshot(
            @Nullable TerminalStorageTreeDeltaPayload tree,
            @Nullable ControlPlaneDeltaPayload cp
    ) {
        if (tree == null || tree.volumes().isEmpty()) {
            return VolumesDesktopAppView.SnapshotVm.EMPTY;
        }

        Map<Long, String> ipByDev = new HashMap<>();
        Map<Long, Integer> vlanByDev = new HashMap<>();
        Map<Long, Boolean> onlineByDev = new HashMap<>();
        if (cp != null) {
            for (ControlPlaneDeltaPayload.IpLeaseEntry lease : cp.ipLeases()) {
                if (lease.ipv4() != 0) {
                    ipByDev.putIfAbsent(lease.deviceNodeId(), Ipv4Cidr.format(lease.ipv4()));
                }
                if (lease.vlanId() > 0) {
                    vlanByDev.putIfAbsent(lease.deviceNodeId(), lease.vlanId());
                }
            }
            for (ControlPlaneDeltaPayload.DeviceEntry dev : cp.devices()) {
                onlineByDev.put(dev.deviceNodeId(), dev.online());
                if (dev.staticIpv4() != 0) {
                    ipByDev.put(dev.deviceNodeId(), Ipv4Cidr.format(dev.staticIpv4()));
                }
            }
        }

        Map<Integer, List<VolumesDesktopAppView.PolicyEntryVm>> policiesByVol = new HashMap<>();
        for (TerminalStorageTreeDeltaPayload.PolicyView p : tree.policies()) {
            VolumesDesktopAppView.PolicyMode mode = (p.policyCode() == 1)
                    ? VolumesDesktopAppView.PolicyMode.PIN_TO_HOT
                    : ((p.policyCode() == 2)
                            ? VolumesDesktopAppView.PolicyMode.WRITE_AROUND_COLD
                            : VolumesDesktopAppView.PolicyMode.AUTO_TIER);
            policiesByVol.computeIfAbsent(p.volumeId(), k -> new ArrayList<>())
                    .add(new VolumesDesktopAppView.PolicyEntryVm(0L, p.targetId(), p.isTag(), mode));
        }

        ServerLocatorBeaconManager beaconMgr = ServerLocatorBeaconManager.getInstance();
        List<VolumesDesktopAppView.VolumeVm> volumes = new ArrayList<>(tree.volumes().size());
        List<VolumesDesktopAppView.ServerVm> servers = new ArrayList<>();

        for (TerminalStorageTreeDeltaPayload.VolumeView v : tree.volumes()) {
            long used = v.tier0Used() + v.tier1Used() + v.tier2Used();
            long cap = v.tier0Cap() + v.tier1Cap() + v.tier2Cap();
            String hyst = switch (v.hysteresisStatus()) {
                case HsmTieringEngine.STATUS_BYPASS_SATURATED -> "BYPASS";
                case HsmTieringEngine.STATUS_DESTAGING_ACTIVE -> "DESTAGING";
                default -> "IDLE";
            };
            volumes.add(new VolumesDesktopAppView.VolumeVm(
                    v.volumeId(),
                    v.name(),
                    used,
                    cap,
                    v.cacheHitRatePct(),
                    v.tier0HighPct() / 100.0f,
                    v.tier0LowPct() / 100.0f,
                    v.tier1HighPct() / 100.0f,
                    v.tier1LowPct() / 100.0f,
                    v.promotionHeatThreshold(),
                    v.decayIntervalTicks(),
                    v.destagingItemsPerSec(),
                    v.promotionsPerSec(),
                    v.bypassItemsPerSec(),
                    hyst,
                    policiesByVol.getOrDefault(v.volumeId(), List.of())
            ));

            for (TerminalStorageTreeDeltaPayload.ServerNodeView s : v.servers()) {
                VolumesDesktopAppView.TierRole role = switch (s.roleCode()) {
                    case 0 -> VolumesDesktopAppView.TierRole.HOT_CACHE;
                    case 1 -> VolumesDesktopAppView.TierRole.WARM_ACTIVE;
                    default -> VolumesDesktopAppView.TierRole.COLD_BULK;
                };
                VolumesDesktopAppView.DriveMediaType media = switch (s.mediaCode()) {
                    case DriveMediaSummary.MEDIA_NVME -> VolumesDesktopAppView.DriveMediaType.NVME;
                    case DriveMediaSummary.MEDIA_SAS -> VolumesDesktopAppView.DriveMediaType.SAS_SSD;
                    case DriveMediaSummary.MEDIA_SATA -> VolumesDesktopAppView.DriveMediaType.SATA_SSD;
                    case DriveMediaSummary.MEDIA_HDD -> VolumesDesktopAppView.DriveMediaType.HDD;
                    default -> VolumesDesktopAppView.DriveMediaType.EMPTY;
                };
                int vlanId = vlanByDev.getOrDefault(s.serverModuleId(), 1);
                String ip = ipByDev.getOrDefault(s.serverModuleId(), "--");
                boolean online = onlineByDev.getOrDefault(s.serverModuleId(), true);
                VolumesDesktopAppView.Reachability reach;
                if (!online) {
                    reach = VolumesDesktopAppView.Reachability.UNREACHABLE;
                } else if (cp != null && cp.activeVlanId() > 0 && vlanId > 0 && vlanId != cp.activeVlanId()) {
                    reach = VolumesDesktopAppView.Reachability.ROUTED;
                } else {
                    reach = VolumesDesktopAppView.Reachability.LOCAL;
                }
                boolean beaconOn = beaconMgr.isActiveForServer(s.rackPos(), s.baseU());
                String dispName = HsmTreeFilterAndSort.displayNameOf(s);
                String shortId = HsmTreeFilterAndSort.shortIdOf(s);
                String mediaBadge = HsmTreeFilterAndSort.mediaBadgeOf(s);

                List<VolumesDesktopAppView.DriveBayVm> bays = Collections.emptyList();
                if (s.driveCount() > 0) {
                    int shown = Math.min(s.driveCount(), VolumesDesktopAppView.MAX_DRIVE_BAYS);
                    bays = new ArrayList<>(shown);
                    long perBayUsed = s.used() / shown;
                    long perBayMax = Math.max(1L, s.capacity() / shown);
                    long perBayBw = s.storageBwPerTick() / shown;
                    int perBayHeat = s.currentHeatHu() / shown;
                    for (int b = 0; b < shown; b++) {
                        bays.add(new VolumesDesktopAppView.DriveBayVm(
                                b, media, mediaBadge, perBayUsed, perBayMax, perBayBw, perBayHeat));
                    }
                }

                servers.add(new VolumesDesktopAppView.ServerVm(
                        s.serverModuleId(),
                        s.volumeId(),
                        role,
                        !s.manualOverride(),
                        dispName,
                        shortId,
                        s.heightU(),
                        ip,
                        vlanId,
                        (int) s.rackId(),
                        s.baseU(),
                        mediaBadge,
                        media,
                        reach,
                        s.used(),
                        s.capacity(),
                        s.storageBwPerTick(),
                        s.currentHeatHu(),
                        beaconOn,
                        bays
                ));
            }
        }

        return new VolumesDesktopAppView.SnapshotVm(volumes, servers);
    }

    // -------------------------------------------------------------------------
    // Telemetry Desktop App View
    // -------------------------------------------------------------------------

    public static TelemetryDesktopAppView.TelemetrySnapshotVm toTelemetrySnapshot(
            @Nullable ControlPlaneDeltaPayload cp,
            @Nullable TerminalTopologyDeltaPayload topo
    ) {
        long activePoeDraw = 0L;
        long totalPoeBudget = 0L;
        double throughputGbps = 0.0;
        double maxUtilPct = 0.0;

        List<TelemetryDesktopAppView.FabricLinkVm> links = new ArrayList<>();
        List<TelemetryDesktopAppView.SwitchPoeBudgetVm> poeBudgets = new ArrayList<>();
        List<TelemetryDesktopAppView.NicInventoryVm> nicInventory = new ArrayList<>();

        if (cp != null) {
            throughputGbps = cp.totalAllocatedMbps() / 1000.0;
            maxUtilPct = cp.maxEdgeUtilPct();

            Map<Long, ControlPlaneDeltaPayload.DeviceEntry> devById = new HashMap<>();
            Map<Long, Integer> totalPortsByDev = new HashMap<>();
            Map<Long, Integer> activePortsByDev = new HashMap<>();
            Map<Long, List<ControlPlaneDeltaPayload.PortEntry>> portsByDev = new HashMap<>();
            for (ControlPlaneDeltaPayload.DeviceEntry d : cp.devices()) {
                devById.put(d.deviceNodeId(), d);
            }
            for (ControlPlaneDeltaPayload.PortEntry p : cp.ports()) {
                totalPortsByDev.merge(p.deviceNodeId(), 1, Integer::sum);
                portsByDev.computeIfAbsent(p.deviceNodeId(), k -> new ArrayList<>()).add(p);
            }
            Set<Long> patchedEndpoints = new HashSet<>(cp.links().size() * 2 + 1);
            for (ControlPlaneDeltaPayload.LinkEntry l : cp.links()) {
                patchedEndpoints.add(endpointKey(l.deviceA(), l.portA()));
                patchedEndpoints.add(endpointKey(l.deviceB(), l.portB()));
            }
            Map<Long, PortOperationalStatus> statusByKey = new HashMap<>();
            for (ControlPlaneDeltaPayload.PortStatusEntry s : cp.portStatuses()) {
                statusByKey.put(endpointKey(s.deviceNodeId(), s.portIndex()), s.status());
                if (s.status() == PortOperationalStatus.UP) {
                    activePortsByDev.merge(s.deviceNodeId(), 1, Integer::sum);
                }
            }
            Map<Long, Long> poeUsedBySwitch = new HashMap<>();
            for (ControlPlaneDeltaPayload.PoeUsageEntry pu : cp.poeUsedBySwitch()) {
                poeUsedBySwitch.put(pu.switchNodeId(), pu.usedFePerTick());
                activePoeDraw += pu.usedFePerTick();
            }

            for (ControlPlaneDeltaPayload.DeviceEntry d : cp.devices()) {
                String hostName = d.hostname().isEmpty() ? ("DEV-" + d.deviceNodeId()) : d.hostname();
                if (d.role() == DeviceRole.SWITCH && d.poeBudgetFePerTick() > 0L) {
                    totalPoeBudget += d.poeBudgetFePerTick();
                    poeBudgets.add(new TelemetryDesktopAppView.SwitchPoeBudgetVm(
                            d.deviceNodeId(),
                            d.hostname().isEmpty() ? ("SW-" + d.deviceNodeId()) : d.hostname(),
                            d.modelId(),
                            poeUsedBySwitch.getOrDefault(d.deviceNodeId(), 0L),
                            d.poeBudgetFePerTick(),
                            activePortsByDev.getOrDefault(d.deviceNodeId(), 0),
                            totalPortsByDev.getOrDefault(d.deviceNodeId(), 0)
                    ));
                }

                List<ControlPlaneDeltaPayload.PortEntry> devPorts = portsByDev.getOrDefault(d.deviceNodeId(), List.of());
                int usedPorts = 0;
                long maxPortMbps = 0L;
                long aggBwMbps = 0L;
                Map<String, Integer> mediaCounts = new java.util.LinkedHashMap<>();
                for (ControlPlaneDeltaPayload.PortEntry p : devPorts) {
                    if (patchedEndpoints.contains(endpointKey(d.deviceNodeId(), p.portIndex()))) {
                        usedPorts++;
                    }
                    if (p.maxMbps() > maxPortMbps) {
                        maxPortMbps = p.maxMbps();
                    }
                    aggBwMbps += Math.max(0L, p.maxMbps());
                    String mediaTag = formatPortMediaTag(p.mediaKind(), p.maxMbps());
                    mediaCounts.merge(mediaTag, 1, Integer::sum);
                }
                if (aggBwMbps == 0L && d.backplaneMbps() > 0L) {
                    aggBwMbps = d.backplaneMbps();
                }
                StringBuilder mediaSb = new StringBuilder();
                for (Map.Entry<String, Integer> me : mediaCounts.entrySet()) {
                    if (mediaSb.length() > 0) {
                        mediaSb.append(" + ");
                    }
                    mediaSb.append(me.getValue()).append("x ").append(me.getKey());
                }
                String mediaSummary = mediaSb.length() > 0 ? mediaSb.toString() : "--";
                String stateLabel = d.online() ? "ONLINE" : (d.devicePowered() ? "NO LINK" : "OFFLINE");
                int stateColor = d.online()
                        ? BeyondDesktopTokens.STATUS_ONLINE
                        : (d.devicePowered() ? BeyondDesktopTokens.STATUS_WARN : BeyondDesktopTokens.STATUS_ERROR);

                nicInventory.add(new TelemetryDesktopAppView.NicInventoryVm(
                        d.deviceNodeId(),
                        hostName,
                        shortRoleLabel(d.role()),
                        usedPorts + "/" + devPorts.size(),
                        mediaSummary,
                        formatSpeedShort(maxPortMbps),
                        maxPortMbps,
                        formatSpeedShort(aggBwMbps),
                        aggBwMbps,
                        stateLabel,
                        stateColor
                ));
            }

            Map<Long, ControlPlaneDeltaPayload.SwitchPortConfigDto> cfgByKey = new HashMap<>();
            for (ControlPlaneDeltaPayload.SwitchPortConfigDto c : cp.switchPortConfigs()) {
                cfgByKey.put(endpointKey(c.deviceNodeId(), c.portIndex()), c);
            }

            for (ControlPlaneDeltaPayload.LinkEntry l : cp.links()) {
                ControlPlaneDeltaPayload.DeviceEntry a = devById.get(l.deviceA());
                ControlPlaneDeltaPayload.DeviceEntry b = devById.get(l.deviceB());
                String aName = (a != null && !a.hostname().isEmpty()) ? a.hostname() : ("N" + l.deviceA());
                String bName = (b != null && !b.hostname().isEmpty()) ? b.hostname() : ("N" + l.deviceB());
                PortOperationalStatus sA = statusByKey.getOrDefault(endpointKey(l.deviceA(), l.portA()), PortOperationalStatus.UP);
                PortOperationalStatus sB = statusByKey.getOrDefault(endpointKey(l.deviceB(), l.portB()), PortOperationalStatus.UP);
                TelemetryDesktopAppView.LinkStatus st;
                if (!l.physicalMediaIntact()) {
                    st = TelemetryDesktopAppView.LinkStatus.DOWN;
                } else if (sA == PortOperationalStatus.STP_ALTERNATE_BLOCKING
                        || sB == PortOperationalStatus.STP_ALTERNATE_BLOCKING) {
                    st = TelemetryDesktopAppView.LinkStatus.STP_BLOCKED;
                } else if (sA != PortOperationalStatus.UP || sB != PortOperationalStatus.UP) {
                    st = TelemetryDesktopAppView.LinkStatus.DEGRADED;
                } else {
                    st = TelemetryDesktopAppView.LinkStatus.UP;
                }
                ControlPlaneDeltaPayload.SwitchPortConfigDto cfg = cfgByKey.get(endpointKey(l.deviceA(), l.portA()));
                int vlan = (cfg != null) ? cfg.nativeOrAccessVlan() : 1;
                links.add(new TelemetryDesktopAppView.FabricLinkVm(
                        l.linkId(),
                        aName + " <-> " + bName,
                        formatSpeedShort(l.negotiatedMbps()),
                        l.negotiatedMbps(),
                        maxUtilPct,
                        vlan,
                        l.carriesPoe() ? 15L : 0L,
                        st
                ));
            }
        }

        float upsPct = 0.0f;
        long upsAutonomySec = 0L;
        int peakHeat = 0;
        int maxHeat = 0;
        List<TelemetryDesktopAppView.RackThermalVm> rackThermals = new ArrayList<>();
        if (topo != null) {
            if (topo.creativePowered()) {
                upsPct = 100.0f;
                upsAutonomySec = 99_999L;
            } else if (topo.upsCapacityFe() > 0L) {
                upsPct = (float) Math.clamp((topo.storedFe() * 100.0) / topo.upsCapacityFe(), 0.0, 100.0);
                upsAutonomySec = Math.max(0L, topo.autonomyTicks() / 20L);
            }
            for (TerminalTopologyDeltaPayload.RackHealthView r : topo.racks()) {
                if (r.currentHeatHu() > peakHeat) {
                    peakHeat = r.currentHeatHu();
                }
                if (r.maxHeatHu() > maxHeat) {
                    maxHeat = r.maxHeatHu();
                }
                rackThermals.add(new TelemetryDesktopAppView.RackThermalVm(
                        r.rackId(),
                        "Rack #" + r.rackId(),
                        r.currentHeatHu(),
                        r.maxHeatHu(),
                        r.coolingCapacityHu(),
                        r.activeCoolingTower(),
                        r.maxHeatHu() > 0 && r.currentHeatHu() >= (r.maxHeatHu() * 8) / 10
                ));
            }
        }

        TelemetryDesktopAppView.KpiSnapshotVm kpi = new TelemetryDesktopAppView.KpiSnapshotVm(
                throughputGbps,
                maxUtilPct,
                activePoeDraw,
                totalPoeBudget,
                upsPct,
                upsAutonomySec,
                peakHeat,
                maxHeat
        );
        return new TelemetryDesktopAppView.TelemetrySnapshotVm(kpi, links, poeBudgets, rackThermals, nicInventory);
    }

    // -------------------------------------------------------------------------
    // Parsing & formatting helpers
    // -------------------------------------------------------------------------

    public static int parseIpv4OrZero(@Nullable String text) {
        if (text == null) {
            return 0;
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return 0;
        }
        try {
            return Ipv4Cidr.parse(trimmed);
        } catch (IllegalArgumentException ex) {
            return 0;
        }
    }

    /**
     * Parses {@code "a.b.c.d/len"} into {@code [networkIpv4, prefixLen]}, or {@code null} if invalid.
     */
    public static int @Nullable [] parseCidr(@Nullable String cidrText) {
        if (cidrText == null) {
            return null;
        }
        String s = cidrText.trim();
        int slash = s.indexOf('/');
        if (slash <= 0 || slash >= s.length() - 1) {
            return null;
        }
        try {
            int ip = Ipv4Cidr.parse(s.substring(0, slash).trim());
            int prefix = Integer.parseInt(s.substring(slash + 1).trim());
            if (prefix < 0 || prefix > 32) {
                return null;
            }
            return new int[]{Ipv4Cidr.networkOf(ip, prefix), prefix};
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    /**
     * Parses {@code "start-end"} into {@code [startIpv4, endIpv4]}, or {@code [0, 0]} if blank/invalid.
     */
    public static int[] parseDhcpRange(@Nullable String rangeText) {
        if (rangeText == null || rangeText.isBlank()) {
            return new int[]{0, 0};
        }
        int dash = rangeText.indexOf('-');
        if (dash <= 0 || dash >= rangeText.length() - 1) {
            return new int[]{0, 0};
        }
        int start = parseIpv4OrZero(rangeText.substring(0, dash));
        int end = parseIpv4OrZero(rangeText.substring(dash + 1));
        if (start == 0 || end == 0) {
            return new int[]{0, 0};
        }
        return new int[]{start, end};
    }

    public static int permissionBitForOperation(@Nullable String op) {
        if (op == null) {
            return 0;
        }
        return switch (op.toUpperCase(Locale.ROOT)) {
            case "VIEW_STOCK" -> RoutingDesktopAppView.PERM_VIEW;
            case "ITEM_PULL" -> RoutingDesktopAppView.PERM_PULL;
            case "ITEM_PUSH" -> RoutingDesktopAppView.PERM_PUSH;
            case "CRAFT_REQUEST" -> RoutingDesktopAppView.PERM_CRAFT_REQ;
            default -> 0;
        };
    }

    public static byte filterModeCodeFromName(@Nullable String name) {
        if ("WHITELIST".equalsIgnoreCase(name)) {
            return 1;
        }
        if ("BLACKLIST".equalsIgnoreCase(name)) {
            return 2;
        }
        return 0;
    }

    public static String formatSpeedShort(long mbps) {
        if (mbps <= 0L) {
            return "--";
        }
        if (mbps >= 1000L) {
            long g = mbps / 1000L;
            long rem = mbps % 1000L;
            if (rem == 0L) {
                return g + "G";
            }
            return g + "." + (rem / 100L) + "G";
        }
        return mbps + "M";
    }

    private static String formatMac(long mac) {
        StringBuilder sb = new StringBuilder(17);
        for (int i = 5; i >= 0; i--) {
            if (i < 5) {
                sb.append(':');
            }
            int b = (int) ((mac >>> (i * 8)) & 0xFFL);
            if (b < 16) {
                sb.append('0');
            }
            sb.append(Integer.toHexString(b).toUpperCase(Locale.ROOT));
        }
        return sb.toString();
    }

    private static long endpointKey(long devId, int portIndex) {
        return (devId * 31L) ^ ((long) portIndex << 20) ^ portIndex;
    }

    private static int clampVlan(int v) {
        return Math.clamp(v, 1, 4094);
    }

    private static int[] toIntArray(List<Integer> list) {
        int[] arr = new int[list.size()];
        for (int i = 0; i < list.size(); i++) {
            arr[i] = list.get(i);
        }
        return arr;
    }

    private static PortMatrixWidget.JackType toJackType(PortMediaKind kind, long maxMbps) {
        return switch (kind) {
            case RJ45_COPPER -> PortMatrixWidget.JackType.RJ45;
            case SFP_OPTICAL_OR_DAC -> maxMbps <= 1_000L ? PortMatrixWidget.JackType.SFP : PortMatrixWidget.JackType.SFP_PLUS;
            case QSFP_HIGH_SPEED -> maxMbps >= 800_000L ? PortMatrixWidget.JackType.OSFP : PortMatrixWidget.JackType.QSFP;
            case VIRTUAL_BACKPLANE -> PortMatrixWidget.JackType.SFP_PLUS;
        };
    }

    private static String formatPortMediaTag(PortMediaKind kind, long maxMbps) {
        return switch (kind) {
            case RJ45_COPPER -> "RJ45";
            case SFP_OPTICAL_OR_DAC -> {
                if (maxMbps >= 25_000L) {
                    yield "SFP28";
                }
                yield maxMbps <= 1_000L ? "SFP" : "SFP+";
            }
            case QSFP_HIGH_SPEED -> {
                if (maxMbps >= 800_000L) {
                    yield "OSFP";
                }
                if (maxMbps >= 400_000L) {
                    yield "QSFP-DD";
                }
                if (maxMbps >= 200_000L) {
                    yield "QSFP56";
                }
                yield maxMbps <= 40_000L ? "QSFP+" : "QSFP28";
            }
            case VIRTUAL_BACKPLANE -> "BP";
        };
    }

    private static String formatMediaBadgeFromName(@Nullable String rawMediaName, long maxMbps) {
        if (rawMediaName == null || rawMediaName.isBlank()) {
            return formatPortMediaTag(PortMediaKind.RJ45_COPPER, maxMbps);
        }
        try {
            return formatPortMediaTag(PortMediaKind.valueOf(rawMediaName.trim().toUpperCase(Locale.ROOT)), maxMbps);
        } catch (IllegalArgumentException ignored) {
            String upper = rawMediaName.trim().toUpperCase(Locale.ROOT);
            if (upper.contains("RJ45") || upper.contains("COPPER")) {
                return "RJ45";
            }
            if (upper.contains("QSFP") || upper.contains("OSFP") || maxMbps >= 40_000L) {
                return formatPortMediaTag(PortMediaKind.QSFP_HIGH_SPEED, maxMbps);
            }
            if (upper.contains("SFP") || upper.contains("OPTIC") || upper.contains("DAC") || upper.contains("FIBER")) {
                return formatPortMediaTag(PortMediaKind.SFP_OPTICAL_OR_DAC, maxMbps);
            }
            return rawMediaName;
        }
    }

    private static PortMatrixWidget.PortState toPortState(PortOperationalStatus status) {
        return switch (status) {
            case UP -> PortMatrixWidget.PortState.UP;
            case ADMIN_DOWN -> PortMatrixWidget.PortState.ADMIN_DOWN;
            case UNPATCHED -> PortMatrixWidget.PortState.UNPATCHED;
            case L1_CABLE_BROKEN -> PortMatrixWidget.PortState.L1_BROKEN;
            case STP_ALTERNATE_BLOCKING -> PortMatrixWidget.PortState.STP_BLOCKING;
            case LACP_SUSPENDED -> PortMatrixWidget.PortState.LACP_SUSPENDED;
            case POE_BUDGET_EXCEEDED -> PortMatrixWidget.PortState.POE_EXCEEDED;
            case DEVICE_UNPOWERED -> PortMatrixWidget.PortState.UNPOWERED;
        };
    }

    private static int statusColorForName(String statusName) {
        return switch (statusName) {
            case "UP" -> BeyondDesktopTokens.STATUS_ONLINE;
            case "STP_ALTERNATE_BLOCKING" -> BeyondDesktopTokens.STATUS_WARN;
            case "L1_CABLE_BROKEN", "LACP_SUSPENDED", "POE_BUDGET_EXCEEDED" -> BeyondDesktopTokens.STATUS_ERROR;
            default -> BeyondDesktopTokens.TEXT_MUTED;
        };
    }

    private static int speedColorForMbps(long mbps) {
        if (mbps >= 100_000L) {
            return BeyondDesktopTokens.STATUS_HIGH_SPEED;
        }
        if (mbps >= 10_000L) {
            return BeyondDesktopTokens.STATUS_ONLINE;
        }
        if (mbps >= 1_000L) {
            return BeyondDesktopTokens.STATUS_L3;
        }
        return BeyondDesktopTokens.TEXT_SECONDARY;
    }

    private static int roleTier(DeviceRole role) {
        return switch (role) {
            case L3_ROUTER -> 0;
            case SWITCH -> 1;
            case ACCESS_POINT -> 2;
            default -> 3;
        };
    }

    private static String shortRoleLabel(DeviceRole role) {
        return switch (role) {
            case L3_ROUTER -> "ROUTER";
            case SWITCH -> "SWITCH";
            case ACCESS_POINT -> "AP";
            case TERMINAL -> "TERM";
            case PERIPHERAL_GATE -> "GATE";
            default -> "SERVER";
        };
    }

    private static int roleAccentColor(DeviceRole role) {
        return switch (role) {
            case L3_ROUTER -> BeyondDesktopTokens.STATUS_L3;
            case SWITCH -> BeyondDesktopTokens.STATUS_ONLINE;
            case ACCESS_POINT -> BeyondDesktopTokens.STATUS_POE;
            case TERMINAL -> BeyondDesktopTokens.STATUS_HIGH_SPEED;
            default -> BeyondDesktopTokens.TEXT_SECONDARY;
        };
    }
}
