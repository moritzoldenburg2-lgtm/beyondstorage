package de.mts.beyondstorage.core.controlplane;

import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.core.fabric.AggregatedLinkEdge;
import de.mts.beyondstorage.core.fabric.EcmpFabricSolver;
import de.mts.beyondstorage.core.fabric.FabricFlowDemand;
import de.mts.beyondstorage.core.fabric.FabricNode;
import de.mts.beyondstorage.core.fabric.FabricSnapshot;
import de.mts.beyondstorage.core.routing.AclFilterMode;
import de.mts.beyondstorage.core.routing.CompiledAclSnapshot;
import de.mts.beyondstorage.core.routing.RoutePermissions;
import de.mts.beyondstorage.core.routing.RouterAclCompiler;
import de.mts.beyondstorage.core.routing.RouterAclRule;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.TreeSet;

/**
 * Event-driven compiler transforming a {@link ControlPlaneInput} topology description into an
 * immutable, zero-allocation {@link CompiledControlPlaneSnapshot}.
 */
public final class NetworkControlPlaneCompiler {
    public static final int DEFAULT_TTL = 8;
    public static final int RTT_L2_HOP_US = 50;
    public static final int RTT_L3_HOP_US = 250;
    public static final int RTT_WIFI_HOP_US = 1200;
    private static final int MAX_EXACT_PAIR_ENDPOINTS = 256;

    private static final Comparator<RouterAclRule> ACL_PRIORITY_ORDER =
            Comparator.comparingInt(RouterAclRule::priority).thenComparingInt(RouterAclRule::ruleId);

    private static final Comparator<StaticRouteEntry> ROUTE_ORDER =
            Comparator.comparingInt(StaticRouteEntry::prefixLength).reversed()
                    .thenComparingInt(StaticRouteEntry::metric)
                    .thenComparingInt(StaticRouteEntry::routeId);

    private NetworkControlPlaneCompiler() {
    }

    /**
     * Compiles the full L1/PoE/LACP/STP/VLAN/L2/IP/FDB/L3/ACL/ECMP control plane into an
     * immutable snapshot.
     */
    public static CompiledControlPlaneSnapshot compile(ControlPlaneInput input) {
        if (input == null || input.devices().isEmpty()) {
            return CompiledControlPlaneSnapshot.EMPTY;
        }

        // ---------------------------------------------------------------------
        // Stage 0: Index devices, ports, configs, subnets, SSIDs, clients
        // ---------------------------------------------------------------------
        Map<Long, ControlPlaneDevice> devices = new LinkedHashMap<>();
        for (ControlPlaneDevice d : input.devices()) {
            if (d != null) {
                devices.put(d.deviceNodeId(), d);
            }
        }
        if (devices.isEmpty()) {
            return CompiledControlPlaneSnapshot.EMPTY;
        }

        Map<PortEndpoint, SwitchPortConfig> explicitConfigs = input.switchPortConfigs();
        Map<PortEndpoint, SwitchPortConfig> effectiveConfigs = new LinkedHashMap<>();
        Map<PortEndpoint, PortOperationalStatus> portStatuses = new LinkedHashMap<>();
        Map<Long, Boolean> deviceOnline = new LinkedHashMap<>();
        Map<Long, Boolean> devicePoePowered = new LinkedHashMap<>();
        Map<Long, Long> poeUsedFeBySwitch = new LinkedHashMap<>();

        for (ControlPlaneDevice d : devices.values()) {
            deviceOnline.put(d.deviceNodeId(), d.devicePowered());
            devicePoePowered.put(d.deviceNodeId(), false);
            if (d.role() == DeviceRole.SWITCH) {
                poeUsedFeBySwitch.put(d.deviceNodeId(), 0L);
            }
            for (DevicePortDescriptor port : d.ports()) {
                PortEndpoint ep = new PortEndpoint(d.deviceNodeId(), port.portIndex());
                SwitchPortConfig cfg = explicitConfigs.get(ep);
                if (cfg == null) {
                    boolean defaultPoe = (d.role() == DeviceRole.SWITCH)
                            ? port.poeCapable()
                            : (d.poeDrawFePerTick() > 0L && port.poeCapable());
                    cfg = SwitchPortConfig.defaultAccess(port.portIndex(), 1, defaultPoe);
                }
                effectiveConfigs.put(ep, cfg);
                if (!cfg.adminEnabled()) {
                    portStatuses.put(ep, PortOperationalStatus.ADMIN_DOWN);
                } else {
                    portStatuses.put(ep, PortOperationalStatus.UNPATCHED);
                }
            }
        }

        Map<Integer, SubnetDefinition> subnetById = new LinkedHashMap<>();
        Map<Integer, SubnetDefinition> subnetByVlan = new LinkedHashMap<>();
        List<SubnetDefinition> sortedSubnets = new ArrayList<>(input.subnets());
        sortedSubnets.sort(Comparator.comparingInt(SubnetDefinition::subnetId));
        for (SubnetDefinition subnet : sortedSubnets) {
            subnetById.put(subnet.subnetId(), subnet);
            subnetByVlan.putIfAbsent(subnet.vlanId(), subnet);
        }

        Map<Integer, WirelessSsidConfig> ssidById = new LinkedHashMap<>();
        Map<Long, List<WirelessSsidConfig>> ssidsByAp = new LinkedHashMap<>();
        for (WirelessSsidConfig ssid : input.wirelessSsids()) {
            ssidById.put(ssid.ssidId(), ssid);
            ssidsByAp.computeIfAbsent(ssid.apDeviceNodeId(), ignored -> new ArrayList<>()).add(ssid);
        }

        Map<Long, WirelessClientSession> clientById = new LinkedHashMap<>();
        for (WirelessClientSession client : input.wirelessClients()) {
            clientById.put(client.clientSessionId(), client);
        }

        // ---------------------------------------------------------------------
        // Stage 1: L1 link validation & speed negotiation
        // ---------------------------------------------------------------------
        List<PhysicalPortLink> allLinks = new ArrayList<>();
        Map<Long, Long> linkMbps = new LinkedHashMap<>();
        Set<Long> brokenLinks = new HashSet<>();
        Set<Long> adminDownLinks = new HashSet<>();
        List<PhysicalPortLink> l1UpLinks = new ArrayList<>();
        Map<PortEndpoint, List<PhysicalPortLink>> linksByEndpoint = new LinkedHashMap<>();

        List<PhysicalPortLink> sortedInputLinks = new ArrayList<>(input.links());
        sortedInputLinks.sort(Comparator.comparingLong(PhysicalPortLink::linkId));

        for (PhysicalPortLink link : sortedInputLinks) {
            ControlPlaneDevice devA = devices.get(link.endpointA().deviceNodeId());
            ControlPlaneDevice devB = devices.get(link.endpointB().deviceNodeId());
            if (devA == null || devB == null) {
                continue;
            }
            DevicePortDescriptor descA = devA.port(link.endpointA().portIndex());
            DevicePortDescriptor descB = devB.port(link.endpointB().portIndex());
            if (descA == null || descB == null) {
                continue;
            }

            allLinks.add(link);
            linksByEndpoint.computeIfAbsent(link.endpointA(), ignored -> new ArrayList<>()).add(link);
            linksByEndpoint.computeIfAbsent(link.endpointB(), ignored -> new ArrayList<>()).add(link);

            long cableMax = resolveCableMaxMbps(link);
            long effectiveMbps = PortNegotiator.negotiateMbps(descA, descB, cableMax);
            if (link.negotiatedMbps() > 0L && effectiveMbps > 0L) {
                effectiveMbps = Math.min(effectiveMbps, link.negotiatedMbps());
            }
            linkMbps.put(link.linkId(), effectiveMbps);

            SwitchPortConfig cfgA = effectiveConfigs.get(link.endpointA());
            SwitchPortConfig cfgB = effectiveConfigs.get(link.endpointB());

            if (!link.physicalMediaIntact()) {
                brokenLinks.add(link.linkId());
                if (cfgA.adminEnabled()) {
                    portStatuses.put(link.endpointA(), PortOperationalStatus.L1_CABLE_BROKEN);
                }
                if (cfgB.adminEnabled()) {
                    portStatuses.put(link.endpointB(), PortOperationalStatus.L1_CABLE_BROKEN);
                }
                continue;
            }

            if (!cfgA.adminEnabled() || !cfgB.adminEnabled()) {
                adminDownLinks.add(link.linkId());
                if (!cfgA.adminEnabled()) {
                    portStatuses.put(link.endpointA(), PortOperationalStatus.ADMIN_DOWN);
                }
                if (!cfgB.adminEnabled()) {
                    portStatuses.put(link.endpointB(), PortOperationalStatus.ADMIN_DOWN);
                }
                continue;
            }

            l1UpLinks.add(link);
        }

        // ---------------------------------------------------------------------
        // Stage 2: 802.3af/at/bt PoE budget resolution (copper-only, portIndex priority)
        // ---------------------------------------------------------------------
        Set<Long> poeShedLinks = new HashSet<>();
        List<ControlPlaneDevice> pseCandidates = new ArrayList<>();
        for (ControlPlaneDevice d : devices.values()) {
            if (d.role() == DeviceRole.SWITCH || d.poeBudgetFePerTick() > 0L) {
                pseCandidates.add(d);
            }
        }
        pseCandidates.sort(Comparator.comparingLong(ControlPlaneDevice::deviceNodeId));

        for (ControlPlaneDevice pse : pseCandidates) {
            long pseId = pse.deviceNodeId();
            long budget = pse.poeBudgetFePerTick();
            long used = 0L;

            List<DevicePortDescriptor> sortedPorts = new ArrayList<>(pse.ports());
            sortedPorts.sort(Comparator.comparingInt(DevicePortDescriptor::portIndex));

            for (DevicePortDescriptor psePort : sortedPorts) {
                PortEndpoint pseEp = new PortEndpoint(pseId, psePort.portIndex());
                List<PhysicalPortLink> attached = linksByEndpoint.get(pseEp);
                if (attached == null || attached.isEmpty()) {
                    continue;
                }
                SwitchPortConfig pseCfg = effectiveConfigs.get(pseEp);
                for (PhysicalPortLink link : attached) {
                    if (brokenLinks.contains(link.linkId()) || adminDownLinks.contains(link.linkId())) {
                        continue;
                    }
                    PortEndpoint pdEp = link.other(pseEp);
                    ControlPlaneDevice pd = devices.get(pdEp.deviceNodeId());
                    if (pd == null || pd.role() == DeviceRole.SWITCH || pd.poeDrawFePerTick() <= 0L) {
                        continue;
                    }
                    DevicePortDescriptor pdPort = pd.port(pdEp.portIndex());
                    SwitchPortConfig pdCfg = effectiveConfigs.get(pdEp);
                    if (!PortNegotiator.canCarryPoe(psePort, pdPort, link.cableSpecId(), pseCfg.poeEnabled(), pdCfg.poeEnabled())) {
                        continue;
                    }
                    if (!pse.devicePowered()) {
                        // Switch is unpowered; cannot deliver PoE.
                        continue;
                    }
                    long draw = pd.poeDrawFePerTick();
                    if (used + draw <= budget) {
                        used += draw;
                        devicePoePowered.put(pd.deviceNodeId(), true);
                        deviceOnline.put(pd.deviceNodeId(), true);
                    } else {
                        poeShedLinks.add(link.linkId());
                        portStatuses.put(pseEp, PortOperationalStatus.POE_BUDGET_EXCEEDED);
                        if (!pd.devicePowered()) {
                            portStatuses.put(pdEp, PortOperationalStatus.POE_BUDGET_EXCEEDED);
                        }
                    }
                }
            }
            if (pse.role() == DeviceRole.SWITCH || budget > 0L) {
                poeUsedFeBySwitch.put(pseId, used);
            }
        }

        // Update offline device port statuses and filter powered active links.
        for (ControlPlaneDevice d : devices.values()) {
            if (!Boolean.TRUE.equals(deviceOnline.get(d.deviceNodeId()))) {
                for (DevicePortDescriptor port : d.ports()) {
                    PortEndpoint ep = new PortEndpoint(d.deviceNodeId(), port.portIndex());
                    PortOperationalStatus current = portStatuses.get(ep);
                    if (current != PortOperationalStatus.ADMIN_DOWN
                            && current != PortOperationalStatus.L1_CABLE_BROKEN
                            && current != PortOperationalStatus.POE_BUDGET_EXCEEDED) {
                        portStatuses.put(ep, PortOperationalStatus.DEVICE_UNPOWERED);
                    }
                }
            }
        }

        List<PhysicalPortLink> poweredLinks = new ArrayList<>();
        for (PhysicalPortLink link : l1UpLinks) {
            if (poeShedLinks.contains(link.linkId())) {
                continue;
            }
            boolean aOnline = Boolean.TRUE.equals(deviceOnline.get(link.endpointA().deviceNodeId()));
            boolean bOnline = Boolean.TRUE.equals(deviceOnline.get(link.endpointB().deviceNodeId()));
            if (!aOnline || !bOnline) {
                if (!aOnline && portStatuses.get(link.endpointA()) == PortOperationalStatus.UNPATCHED) {
                    portStatuses.put(link.endpointA(), PortOperationalStatus.DEVICE_UNPOWERED);
                }
                if (!bOnline && portStatuses.get(link.endpointB()) == PortOperationalStatus.UNPATCHED) {
                    portStatuses.put(link.endpointB(), PortOperationalStatus.DEVICE_UNPOWERED);
                }
                continue;
            }
            poweredLinks.add(link);
        }

        // ---------------------------------------------------------------------
        // Stage 3: 802.3ad LACP/LAG compatibility check
        // ---------------------------------------------------------------------
        Set<Long> lacpSuspendedLinks = new HashSet<>();
        Map<Long, Map<Integer, List<PhysicalPortLink>>> lagGroupsByDevice = new LinkedHashMap<>();
        for (PhysicalPortLink link : poweredLinks) {
            registerLagMember(lagGroupsByDevice, link.endpointA(), effectiveConfigs.get(link.endpointA()), link);
            registerLagMember(lagGroupsByDevice, link.endpointB(), effectiveConfigs.get(link.endpointB()), link);
        }

        for (Map.Entry<Long, Map<Integer, List<PhysicalPortLink>>> devEntry : lagGroupsByDevice.entrySet()) {
            long devId = devEntry.getKey();
            for (List<PhysicalPortLink> members : devEntry.getValue().values()) {
                if (members.size() < 2) {
                    continue;
                }
                members.sort(Comparator.comparingInt(l -> endpointPortOn(l, devId)));
                PhysicalPortLink anchor = members.get(0);
                PortEndpoint anchorEp = endpointOn(anchor, devId);
                SwitchPortConfig anchorCfg = effectiveConfigs.get(anchorEp);
                long anchorMbps = linkMbps.getOrDefault(anchor.linkId(), 0L);

                for (int i = 1; i < members.size(); i++) {
                    PhysicalPortLink member = members.get(i);
                    PortEndpoint memberEp = endpointOn(member, devId);
                    SwitchPortConfig memberCfg = effectiveConfigs.get(memberEp);
                    long memberMbps = linkMbps.getOrDefault(member.linkId(), 0L);
                    if (!anchorCfg.isCompatibleLagMember(memberCfg, anchorMbps, memberMbps)) {
                        lacpSuspendedLinks.add(member.linkId());
                        portStatuses.put(member.endpointA(), PortOperationalStatus.LACP_SUSPENDED);
                        portStatuses.put(member.endpointB(), PortOperationalStatus.LACP_SUSPENDED);
                    }
                }
            }
        }

        // Also detect cross-peer mismatched LAG group IDs when both ends belong to non-zero LAGs.
        for (PhysicalPortLink link : poweredLinks) {
            if (lacpSuspendedLinks.contains(link.linkId())) {
                continue;
            }
            SwitchPortConfig cfgA = effectiveConfigs.get(link.endpointA());
            SwitchPortConfig cfgB = effectiveConfigs.get(link.endpointB());
            if (cfgA.lagGroupId() > 0 && cfgB.lagGroupId() > 0 && cfgA.lagGroupId() != cfgB.lagGroupId()) {
                lacpSuspendedLinks.add(link.linkId());
                portStatuses.put(link.endpointA(), PortOperationalStatus.LACP_SUSPENDED);
                portStatuses.put(link.endpointB(), PortOperationalStatus.LACP_SUSPENDED);
            }
        }

        List<PhysicalPortLink> stpCandidates = new ArrayList<>();
        for (PhysicalPortLink link : poweredLinks) {
            if (!lacpSuspendedLinks.contains(link.linkId())) {
                stpCandidates.add(new PhysicalPortLink(
                        link.linkId(),
                        link.endpointA(),
                        link.endpointB(),
                        link.cableSpecId(),
                        linkMbps.getOrDefault(link.linkId(), link.negotiatedMbps()),
                        link.carriesPoe(),
                        link.physicalPathHash(),
                        link.physicalMediaIntact()
                ));
            }
        }

        // ---------------------------------------------------------------------
        // Stage 4: 802.1D/RSTP loop prevention
        // ---------------------------------------------------------------------
        SpanningTreeLoopResolver.Resolution stpResolution =
                SpanningTreeLoopResolver.resolve(new ArrayList<>(devices.values()), stpCandidates, effectiveConfigs);
        Set<Long> stpBlockedLinks = stpResolution.blockedLinkIds();

        List<PhysicalPortLink> stpActiveLinks = new ArrayList<>();
        for (PhysicalPortLink link : stpCandidates) {
            if (stpBlockedLinks.contains(link.linkId())) {
                portStatuses.put(link.endpointA(), PortOperationalStatus.STP_ALTERNATE_BLOCKING);
                portStatuses.put(link.endpointB(), PortOperationalStatus.STP_ALTERNATE_BLOCKING);
                continue;
            }
            portStatuses.put(link.endpointA(), PortOperationalStatus.UP);
            portStatuses.put(link.endpointB(), PortOperationalStatus.UP);
            stpActiveLinks.add(link);
        }

        // ---------------------------------------------------------------------
        // Stage 5: 802.1Q trunk native VLAN mismatch detection
        // ---------------------------------------------------------------------
        List<PhysicalPortLink> nativeVlanMismatchLinks = new ArrayList<>();
        Set<Long> mismatchLinkIds = new HashSet<>();
        List<PhysicalPortLink> forwardingLinks = new ArrayList<>();
        for (PhysicalPortLink link : stpActiveLinks) {
            ControlPlaneDevice devA = devices.get(link.endpointA().deviceNodeId());
            ControlPlaneDevice devB = devices.get(link.endpointB().deviceNodeId());
            SwitchPortConfig cfgA = effectiveConfigs.get(link.endpointA());
            SwitchPortConfig cfgB = effectiveConfigs.get(link.endpointB());
            boolean bothInfra = isInfraDevice(devA) && isInfraDevice(devB);
            if (bothInfra && cfgA.mode() == SwitchPortMode.TRUNK && cfgB.mode() == SwitchPortMode.TRUNK
                    && cfgA.nativeOrAccessVlan() != cfgB.nativeOrAccessVlan()) {
                nativeVlanMismatchLinks.add(link);
                mismatchLinkIds.add(link.linkId());
                continue;
            }
            forwardingLinks.add(link);
        }

        // ---------------------------------------------------------------------
        // Stage 6: L2 broadcast-domain connectivity per VLAN (incl. WiFi SSID bridge)
        // ---------------------------------------------------------------------
        Map<Long, List<RouterInterfaceBinding>> interfacesByRouter = new LinkedHashMap<>();
        Map<PortEndpoint, List<RouterInterfaceBinding>> interfacesByEndpoint = new LinkedHashMap<>();
        for (RouterInterfaceBinding binding : input.routerInterfaces()) {
            interfacesByRouter.computeIfAbsent(binding.routerNodeId(), ignored -> new ArrayList<>()).add(binding);
            interfacesByEndpoint.computeIfAbsent(
                    new PortEndpoint(binding.routerNodeId(), binding.portIndex()),
                    ignored -> new ArrayList<>()
            ).add(binding);
        }

        TreeSet<Integer> activeVlans = new TreeSet<>();
        for (SubnetDefinition subnet : sortedSubnets) {
            activeVlans.add(subnet.vlanId());
        }
        for (RouterInterfaceBinding binding : input.routerInterfaces()) {
            activeVlans.add(binding.vlanId());
        }
        for (WirelessSsidConfig ssid : input.wirelessSsids()) {
            activeVlans.add(ssid.vlanId());
        }
        for (SwitchPortConfig cfg : effectiveConfigs.values()) {
            activeVlans.add(cfg.nativeOrAccessVlan());
        }

        // Build per-link VLAN permissions and device primary VLANs.
        Map<Long, Integer> endpointVlan = new LinkedHashMap<>();
        Map<Long, Long> endpointAccessMbps = new LinkedHashMap<>();
        Map<Long, List<PhysicalPortLink>> activeLinksByDevice = new LinkedHashMap<>();
        for (PhysicalPortLink link : forwardingLinks) {
            activeLinksByDevice.computeIfAbsent(link.endpointA().deviceNodeId(), ignored -> new ArrayList<>()).add(link);
            activeLinksByDevice.computeIfAbsent(link.endpointB().deviceNodeId(), ignored -> new ArrayList<>()).add(link);
        }

        // Track AP SSID bridging status (requires AP online, SSID enabled, AP uplink port allows SSID VLAN).
        Set<Integer> bridgedSsidIds = new HashSet<>();
        Map<Integer, Long> ssidUplinkMbps = new HashMap<>();
        for (WirelessSsidConfig ssid : input.wirelessSsids()) {
            if (!ssid.enabled()) {
                continue;
            }
            ControlPlaneDevice ap = devices.get(ssid.apDeviceNodeId());
            if (ap == null || !Boolean.TRUE.equals(deviceOnline.get(ap.deviceNodeId()))) {
                continue;
            }
            List<PhysicalPortLink> apLinks = activeLinksByDevice.getOrDefault(ap.deviceNodeId(), List.of());
            long bestUplink = 0L;
            for (PhysicalPortLink link : apLinks) {
                PortEndpoint apEp = endpointOn(link, ap.deviceNodeId());
                PortEndpoint peerEp = link.other(apEp);
                ControlPlaneDevice peer = devices.get(peerEp.deviceNodeId());
                if (peer == null) {
                    continue;
                }
                if (peer.role() == DeviceRole.SWITCH) {
                    SwitchPortConfig peerCfg = effectiveConfigs.get(peerEp);
                    if (peerCfg.allowsVlan(ssid.vlanId())) {
                        bestUplink = Math.max(bestUplink, link.negotiatedMbps());
                    }
                } else if (peer.role() == DeviceRole.L3_ROUTER) {
                    if (routerPortAllowsVlan(peer.deviceNodeId(), peerEp.portIndex(), ssid.vlanId(), interfacesByRouter, interfacesByEndpoint)) {
                        bestUplink = Math.max(bestUplink, link.negotiatedMbps());
                    }
                }
            }
            if (bestUplink > 0L) {
                bridgedSsidIds.add(ssid.ssidId());
                long cap = ssid.maxBandwidthMbps() > 0L ? Math.min(bestUplink, ssid.maxBandwidthMbps()) : bestUplink;
                ssidUplinkMbps.put(ssid.ssidId(), cap);
            }
        }

        // Determine primary VLAN and access Mbps for physical end devices.
        for (ControlPlaneDevice d : devices.values()) {
            if (d.role() == DeviceRole.SWITCH || d.role() == DeviceRole.L3_ROUTER) {
                continue;
            }
            List<PhysicalPortLink> dLinks = activeLinksByDevice.getOrDefault(d.deviceNodeId(), List.of());
            if (dLinks.isEmpty()) {
                continue;
            }
            int chosenVlan = 0;
            long bestMbps = 0L;
            for (PhysicalPortLink link : dLinks) {
                PortEndpoint dEp = endpointOn(link, d.deviceNodeId());
                PortEndpoint peerEp = link.other(dEp);
                ControlPlaneDevice peer = devices.get(peerEp.deviceNodeId());
                if (peer == null) {
                    continue;
                }
                int candidateVlan = 0;
                if (peer.role() == DeviceRole.SWITCH) {
                    candidateVlan = effectiveConfigs.get(peerEp).nativeOrAccessVlan();
                } else if (peer.role() == DeviceRole.L3_ROUTER) {
                    List<RouterInterfaceBinding> binds = interfacesByEndpoint.getOrDefault(peerEp, List.of());
                    if (!binds.isEmpty()) {
                        candidateVlan = binds.get(0).vlanId();
                    }
                }
                if (chosenVlan == 0 && candidateVlan > 0) {
                    chosenVlan = candidateVlan;
                }
                if (link.negotiatedMbps() > bestMbps) {
                    bestMbps = link.negotiatedMbps();
                }
            }
            if (chosenVlan > 0) {
                endpointVlan.put(d.deviceNodeId(), chosenVlan);
            }
            endpointAccessMbps.put(d.deviceNodeId(), bestMbps);
        }

        // Attach wireless clients.
        for (WirelessClientSession client : input.wirelessClients()) {
            long clientId = client.clientSessionId();
            WirelessSsidConfig ssid = ssidById.get(client.ssidId());
            if (ssid == null) {
                deviceOnline.put(clientId, false);
                devicePoePowered.put(clientId, false);
                continue;
            }
            boolean online = ssid.enabled() && bridgedSsidIds.contains(ssid.ssidId());
            deviceOnline.put(clientId, online);
            devicePoePowered.put(clientId, false);
            if (online) {
                endpointVlan.put(clientId, ssid.vlanId());
                endpointAccessMbps.put(clientId, ssidUplinkMbps.getOrDefault(ssid.ssidId(), 0L));
            }
        }

        // Union-Find L2 broadcast domains per VLAN.
        UnionFind l2Uf = new UnionFind();
        Map<Integer, Map<Long, Integer>> vlanNodeToUfId = new HashMap<>();
        int[] nextUfId = {0};

        // Helper registration via local method calls.
        for (PhysicalPortLink link : forwardingLinks) {
            PortEndpoint epA = link.endpointA();
            PortEndpoint epB = link.endpointB();
            ControlPlaneDevice devA = devices.get(epA.deviceNodeId());
            ControlPlaneDevice devB = devices.get(epB.deviceNodeId());
            SwitchPortConfig cfgA = effectiveConfigs.get(epA);
            SwitchPortConfig cfgB = effectiveConfigs.get(epB);

            if (devA.role() == DeviceRole.SWITCH && devB.role() == DeviceRole.SWITCH) {
                for (int vlan : activeVlans) {
                    if (cfgA.allowsVlan(vlan) && cfgB.allowsVlan(vlan)) {
                        unionVlanNode(l2Uf, vlanNodeToUfId, nextUfId, vlan, devA.deviceNodeId(), devB.deviceNodeId());
                    }
                }
                // Check any trunk allowed VLANs outside pre-collected activeVlans using direct bitset intersection.
                if (cfgA.mode() == SwitchPortMode.TRUNK && cfgB.mode() == SwitchPortMode.TRUNK) {
                    long[] bitsA = cfgA.allowedVlanBitset();
                    long[] bitsB = cfgB.allowedVlanBitset();
                    for (int w = 0; w < VlanBitset.ARRAY_LENGTH; w++) {
                        long common = bitsA[w] & bitsB[w];
                        while (common != 0L) {
                            int bit = Long.numberOfTrailingZeros(common);
                            int vlan = (w << 6) + bit;
                            if (vlan >= 1 && vlan <= VlanBitset.MAX_VLAN_ID) {
                                activeVlans.add(vlan);
                                unionVlanNode(l2Uf, vlanNodeToUfId, nextUfId, vlan, devA.deviceNodeId(), devB.deviceNodeId());
                            }
                            common &= (common - 1L);
                        }
                    }
                }
            } else if (devA.role() == DeviceRole.SWITCH && !isInfraDevice(devB)) {
                handleSwitchToEndDeviceL2(l2Uf, vlanNodeToUfId, nextUfId, devA, cfgA, devB, ssidsByAp, bridgedSsidIds);
            } else if (devB.role() == DeviceRole.SWITCH && !isInfraDevice(devA)) {
                handleSwitchToEndDeviceL2(l2Uf, vlanNodeToUfId, nextUfId, devB, cfgB, devA, ssidsByAp, bridgedSsidIds);
            } else if (devA.role() == DeviceRole.SWITCH && devB.role() == DeviceRole.L3_ROUTER) {
                handleSwitchToRouterL2(l2Uf, vlanNodeToUfId, nextUfId, devA, cfgA, devB, epB.portIndex(), interfacesByRouter, interfacesByEndpoint);
            } else if (devB.role() == DeviceRole.SWITCH && devA.role() == DeviceRole.L3_ROUTER) {
                handleSwitchToRouterL2(l2Uf, vlanNodeToUfId, nextUfId, devB, cfgB, devA, epA.portIndex(), interfacesByRouter, interfacesByEndpoint);
            } else if (devA.role() == DeviceRole.L3_ROUTER && devB.role() == DeviceRole.L3_ROUTER) {
                List<RouterInterfaceBinding> bindsA = getBindingsForPort(devA.deviceNodeId(), epA.portIndex(), interfacesByRouter, interfacesByEndpoint);
                List<RouterInterfaceBinding> bindsB = getBindingsForPort(devB.deviceNodeId(), epB.portIndex(), interfacesByRouter, interfacesByEndpoint);
                for (RouterInterfaceBinding ba : bindsA) {
                    for (RouterInterfaceBinding bb : bindsB) {
                        if (ba.vlanId() == bb.vlanId()) {
                            unionVlanNode(l2Uf, vlanNodeToUfId, nextUfId, ba.vlanId(), devA.deviceNodeId(), devB.deviceNodeId());
                        }
                    }
                }
            } else if (devA.role() == DeviceRole.L3_ROUTER && !isInfraDevice(devB)) {
                handleRouterToEndDeviceL2(l2Uf, vlanNodeToUfId, nextUfId, devA, epA.portIndex(), devB, interfacesByEndpoint, ssidsByAp, bridgedSsidIds);
            } else if (devB.role() == DeviceRole.L3_ROUTER && !isInfraDevice(devA)) {
                handleRouterToEndDeviceL2(l2Uf, vlanNodeToUfId, nextUfId, devB, epB.portIndex(), devA, interfacesByEndpoint, ssidsByAp, bridgedSsidIds);
            }
        }

        // Union wireless clients into their AP's SSID VLAN domain.
        for (WirelessClientSession client : input.wirelessClients()) {
            if (Boolean.TRUE.equals(deviceOnline.get(client.clientSessionId()))) {
                WirelessSsidConfig ssid = ssidById.get(client.ssidId());
                if (ssid != null) {
                    unionVlanNode(l2Uf, vlanNodeToUfId, nextUfId, ssid.vlanId(), ssid.apDeviceNodeId(), client.clientSessionId());
                }
            }
        }

        // Assign dense component IDs per (vlanId, ufRoot).
        Map<Integer, Map<Integer, Integer>> rootToCompIdByVlan = new HashMap<>();
        int nextCompId = 0;
        Map<Long, Integer> endpointL2Component = new LinkedHashMap<>();
        Map<Integer, Set<Long>> connectedDevicesByVlan = new LinkedHashMap<>();

        for (Map.Entry<Integer, Map<Long, Integer>> vlanEntry : vlanNodeToUfId.entrySet()) {
            int vlan = vlanEntry.getKey();
            Map<Integer, Integer> rootMap = rootToCompIdByVlan.computeIfAbsent(vlan, ignored -> new HashMap<>());
            Set<Long> devsInVlan = connectedDevicesByVlan.computeIfAbsent(vlan, ignored -> new LinkedHashSet<>());
            for (Map.Entry<Long, Integer> nodeEntry : vlanEntry.getValue().entrySet()) {
                long nodeId = nodeEntry.getKey();
                int root = l2Uf.find(nodeEntry.getValue());
                Integer compId = rootMap.get(root);
                if (compId == null) {
                    compId = nextCompId++;
                    rootMap.put(root, compId);
                }
                devsInVlan.add(nodeId);
                Integer epVlan = endpointVlan.get(nodeId);
                if (epVlan != null && epVlan == vlan) {
                    endpointL2Component.put(nodeId, compId);
                }
            }
        }
        Map<Integer, Set<Long>> immutableDevicesByVlan = new LinkedHashMap<>();
        for (Map.Entry<Integer, Set<Long>> e : connectedDevicesByVlan.entrySet()) {
            immutableDevicesByVlan.put(e.getKey(), Collections.unmodifiableSet(new LinkedHashSet<>(e.getValue())));
        }

        // ---------------------------------------------------------------------
        // Stage 7: DHCP & Static IP assignment + IP conflict detection
        // ---------------------------------------------------------------------
        List<CompiledIpLease> ipLeases = new ArrayList<>();
        Map<Long, Integer> endpointSubnetId = new LinkedHashMap<>();
        Map<Long, Integer> endpointIpv4 = new LinkedHashMap<>();
        Map<Long, Boolean> endpointIpConflict = new LinkedHashMap<>();
        Map<Integer, Long> activeIpOwner = new HashMap<>();
        Map<Integer, Set<Integer>> reservedIpsBySubnet = new HashMap<>();

        // Router interface gateway leases first.
        Map<Long, List<Integer>> routerSubnetIdLists = new LinkedHashMap<>();
        Set<Integer> gatewayIps = new HashSet<>();
        for (RouterInterfaceBinding binding : input.routerInterfaces()) {
            ControlPlaneDevice router = devices.get(binding.routerNodeId());
            if (router == null || !Boolean.TRUE.equals(deviceOnline.get(router.deviceNodeId()))) {
                continue;
            }
            if (!isDeviceInVlan(vlanNodeToUfId, binding.vlanId(), router.deviceNodeId())) {
                continue;
            }
            SubnetDefinition subnet = subnetById.get(binding.subnetId());
            if (subnet == null) {
                continue;
            }
            routerSubnetIdLists.computeIfAbsent(router.deviceNodeId(), ignored -> new ArrayList<>());
            List<Integer> list = routerSubnetIdLists.get(router.deviceNodeId());
            if (!list.contains(subnet.subnetId())) {
                list.add(subnet.subnetId());
            }
            int gw = subnet.gatewayIpv4();
            gatewayIps.add(gw);
            reservedIpsBySubnet.computeIfAbsent(subnet.subnetId(), ignored -> new HashSet<>()).add(gw);
            activeIpOwner.putIfAbsent(gw, router.deviceNodeId());
            DevicePortDescriptor rPort = router.port(binding.portIndex());
            long mac = rPort != null ? rPort.macAddress() : DevicePortDescriptor.generateMac(router.deviceNodeId(), binding.portIndex());
            ipLeases.add(new CompiledIpLease(
                    router.deviceNodeId(),
                    binding.portIndex(),
                    binding.vlanId(),
                    subnet.subnetId(),
                    gw,
                    subnet.prefixLength(),
                    gw,
                    IpLeaseState.STATIC_ACTIVE,
                    mac
            ));
        }

        // Gather endpoint lease candidates (physical end devices + online wireless clients).
        record LeaseTarget(long deviceId, int portIndex, int vlanId, int requestedStaticIp, long mac) {
        }
        List<LeaseTarget> leaseTargets = new ArrayList<>();
        for (ControlPlaneDevice d : devices.values()) {
            if (d.role() == DeviceRole.SWITCH || d.role() == DeviceRole.L3_ROUTER) {
                continue;
            }
            if (!Boolean.TRUE.equals(deviceOnline.get(d.deviceNodeId()))) {
                continue;
            }
            Integer vlan = endpointVlan.get(d.deviceNodeId());
            if (vlan == null || vlan <= 0) {
                continue;
            }
            int portIdx = d.ports().isEmpty() ? 0 : d.ports().get(0).portIndex();
            long mac = d.ports().isEmpty()
                    ? DevicePortDescriptor.generateMac(d.deviceNodeId(), 0)
                    : d.ports().get(0).macAddress();
            leaseTargets.add(new LeaseTarget(d.deviceNodeId(), portIdx, vlan, d.staticIpv4(), mac));
        }
        for (WirelessClientSession client : input.wirelessClients()) {
            if (!Boolean.TRUE.equals(deviceOnline.get(client.clientSessionId()))) {
                continue;
            }
            Integer vlan = endpointVlan.get(client.clientSessionId());
            if (vlan == null || vlan <= 0) {
                continue;
            }
            long mac = DevicePortDescriptor.generateMac(client.clientSessionId(), 0);
            leaseTargets.add(new LeaseTarget(client.clientSessionId(), 0, vlan, client.assignedIpv4(), mac));
        }
        leaseTargets.sort(Comparator.comparingLong(LeaseTarget::deviceId).thenComparingInt(LeaseTarget::portIndex));

        // Count static IP requests per (subnetId, ipv4) to detect duplicate static assignments.
        Map<Long, Integer> staticClaimCounts = new HashMap<>();
        for (LeaseTarget t : leaseTargets) {
            if (t.requestedStaticIp() == 0) {
                continue;
            }
            SubnetDefinition subnet = subnetByVlan.get(t.vlanId());
            if (subnet == null) {
                continue;
            }
            long key = (((long) subnet.subnetId()) << 32) | (t.requestedStaticIp() & 0xFFFF_FFFFL);
            staticClaimCounts.merge(key, 1, Integer::sum);
        }

        // First pass: assign static IPs and detect conflicts.
        List<LeaseTarget> dhcpTargets = new ArrayList<>();
        for (LeaseTarget t : leaseTargets) {
            SubnetDefinition subnet = subnetByVlan.get(t.vlanId());
            if (subnet == null) {
                ipLeases.add(new CompiledIpLease(
                        t.deviceId(), t.portIndex(), t.vlanId(), 0, 0, 0, 0, IpLeaseState.UNASSIGNED, t.mac()
                ));
                continue;
            }
            endpointSubnetId.put(t.deviceId(), subnet.subnetId());
            if (t.requestedStaticIp() != 0) {
                int ip = t.requestedStaticIp();
                long key = (((long) subnet.subnetId()) << 32) | (ip & 0xFFFF_FFFFL);
                boolean collidesWithGateway = (ip == subnet.gatewayIpv4());
                boolean duplicateStatic = staticClaimCounts.getOrDefault(key, 0) > 1;
                if (collidesWithGateway || duplicateStatic || !subnet.containsIpv4(ip)) {
                    endpointIpv4.put(t.deviceId(), ip);
                    endpointIpConflict.put(t.deviceId(), true);
                    ipLeases.add(new CompiledIpLease(
                            t.deviceId(), t.portIndex(), t.vlanId(), subnet.subnetId(),
                            ip, subnet.prefixLength(), subnet.gatewayIpv4(),
                            IpLeaseState.IP_CONFLICT, t.mac()
                    ));
                } else {
                    endpointIpv4.put(t.deviceId(), ip);
                    endpointIpConflict.put(t.deviceId(), false);
                    reservedIpsBySubnet.computeIfAbsent(subnet.subnetId(), ignored -> new HashSet<>()).add(ip);
                    activeIpOwner.putIfAbsent(ip, t.deviceId());
                    ipLeases.add(new CompiledIpLease(
                            t.deviceId(), t.portIndex(), t.vlanId(), subnet.subnetId(),
                            ip, subnet.prefixLength(), subnet.gatewayIpv4(),
                            IpLeaseState.STATIC_ACTIVE, t.mac()
                    ));
                }
            } else {
                dhcpTargets.add(t);
            }
        }

        // Second pass: allocate DHCP leases deterministically.
        Map<Integer, Integer> dhcpCursorBySubnet = new HashMap<>();
        for (LeaseTarget t : dhcpTargets) {
            SubnetDefinition subnet = subnetByVlan.get(t.vlanId());
            if (!subnet.dhcpEnabled()) {
                ipLeases.add(new CompiledIpLease(
                        t.deviceId(), t.portIndex(), t.vlanId(), subnet.subnetId(),
                        0, subnet.prefixLength(), subnet.gatewayIpv4(),
                        IpLeaseState.NO_DHCP_POOL, t.mac()
                ));
                continue;
            }
            Set<Integer> used = reservedIpsBySubnet.computeIfAbsent(subnet.subnetId(), ignored -> new HashSet<>());
            int start = subnet.dhcpRangeStart();
            int end = subnet.dhcpRangeEnd();
            int candidate = dhcpCursorBySubnet.getOrDefault(subnet.subnetId(), start);
            int assigned = 0;
            while (Integer.compareUnsigned(candidate, end) <= 0) {
                if (!used.contains(candidate) && candidate != subnet.gatewayIpv4()) {
                    assigned = candidate;
                    used.add(candidate);
                    dhcpCursorBySubnet.put(subnet.subnetId(), candidate + 1);
                    break;
                }
                if (candidate == -1) {
                    break;
                }
                candidate++;
            }
            if (assigned != 0) {
                endpointIpv4.put(t.deviceId(), assigned);
                endpointIpConflict.put(t.deviceId(), false);
                activeIpOwner.putIfAbsent(assigned, t.deviceId());
                ipLeases.add(new CompiledIpLease(
                        t.deviceId(), t.portIndex(), t.vlanId(), subnet.subnetId(),
                        assigned, subnet.prefixLength(), subnet.gatewayIpv4(),
                        IpLeaseState.DHCP_ACTIVE, t.mac()
                ));
            } else {
                ipLeases.add(new CompiledIpLease(
                        t.deviceId(), t.portIndex(), t.vlanId(), subnet.subnetId(),
                        0, subnet.prefixLength(), subnet.gatewayIpv4(),
                        IpLeaseState.NO_DHCP_POOL, t.mac()
                ));
            }
        }

        Map<Long, int[]> routerSubnetIds = new LinkedHashMap<>();
        for (Map.Entry<Long, List<Integer>> e : routerSubnetIdLists.entrySet()) {
            List<Integer> list = e.getValue();
            Collections.sort(list);
            int[] arr = new int[list.size()];
            for (int i = 0; i < list.size(); i++) {
                arr[i] = list.get(i);
            }
            routerSubnetIds.put(e.getKey(), arr);
        }

        // ---------------------------------------------------------------------
        // Stage 8: Switch CAM/FDB learning
        // ---------------------------------------------------------------------
        List<MacFdbEntry> macFdbEntries = buildMacFdb(
                devices,
                input.wirelessClients(),
                ssidById,
                deviceOnline,
                endpointVlan,
                forwardingLinks,
                effectiveConfigs,
                activeLinksByDevice
        );

        // ---------------------------------------------------------------------
        // Stage 9: L3 Routing & ACL compilation
        // ---------------------------------------------------------------------
        Map<Long, List<RouterAclRule>> rawAclRules = input.routerAclRules();
        Map<Long, CompiledAclSnapshot> routerAclSnapshots = new LinkedHashMap<>();
        List<CompiledAclSnapshot> allRouterAclSnaps = new ArrayList<>();
        for (ControlPlaneDevice d : devices.values()) {
            if (d.role() != DeviceRole.L3_ROUTER) {
                continue;
            }
            List<RouterAclRule> rules = rawAclRules.getOrDefault(d.deviceNodeId(), List.of());
            CompiledAclSnapshot snap = Boolean.TRUE.equals(deviceOnline.get(d.deviceNodeId()))
                    ? RouterAclCompiler.compile(rules, d.l3ThroughputMbps(), activeVlans, List.of())
                    : CompiledAclSnapshot.DEFAULT_DENY;
            routerAclSnapshots.put(d.deviceNodeId(), snap);
            allRouterAclSnaps.add(snap);
        }
        CompiledAclSnapshot mergedAclSnapshot = RouterAclCompiler.mergeSnapshots(allRouterAclSnaps);

        // Index static routes by routerNodeId sorted by (prefixLength desc, metric asc, routeId asc).
        Map<Long, List<StaticRouteEntry>> routesByRouter = new LinkedHashMap<>();
        for (StaticRouteEntry route : input.staticRoutes()) {
            if (route.enabled()) {
                routesByRouter.computeIfAbsent(route.routerNodeId(), ignored -> new ArrayList<>()).add(route);
            }
        }
        for (List<StaticRouteEntry> list : routesByRouter.values()) {
            list.sort(ROUTE_ORDER);
        }

        // Map router node -> connected VLAN IDs (only active online routers) and static IP -> routerNodeId.
        Map<Long, Set<Integer>> routerConnectedVlans = new LinkedHashMap<>();
        Map<Integer, List<Long>> routersByVlan = new HashMap<>();
        Map<Integer, Long> routerByStaticIp = new HashMap<>();
        for (ControlPlaneDevice d : devices.values()) {
            if (d.role() == DeviceRole.L3_ROUTER
                    && Boolean.TRUE.equals(deviceOnline.get(d.deviceNodeId()))
                    && d.staticIpv4() != 0) {
                routerByStaticIp.put(d.staticIpv4(), d.deviceNodeId());
            }
        }
        for (RouterInterfaceBinding binding : input.routerInterfaces()) {
            long rId = binding.routerNodeId();
            ControlPlaneDevice router = devices.get(rId);
            if (router == null || !Boolean.TRUE.equals(deviceOnline.get(rId))) {
                continue;
            }
            if (!isDeviceInVlan(vlanNodeToUfId, binding.vlanId(), rId)) {
                continue;
            }
            routerConnectedVlans.computeIfAbsent(rId, ignored -> new LinkedHashSet<>()).add(binding.vlanId());
            List<Long> rList = routersByVlan.computeIfAbsent(binding.vlanId(), ignored -> new ArrayList<>());
            if (!rList.contains(rId)) {
                rList.add(rId);
            }
        }
        for (List<Long> rList : routersByVlan.values()) {
            Collections.sort(rList);
        }

        // Determine which endpoints share an L2 broadcast-domain component with an active L3 gateway on their VLAN.
        Set<Integer> componentsWithL3Gateway = new HashSet<>();
        for (Map.Entry<Integer, List<Long>> entry : routersByVlan.entrySet()) {
            int vlan = entry.getKey();
            Map<Long, Integer> nodeMap = vlanNodeToUfId.get(vlan);
            Map<Integer, Integer> rootMap = rootToCompIdByVlan.get(vlan);
            if (nodeMap == null || rootMap == null) {
                continue;
            }
            for (long routerId : entry.getValue()) {
                Integer ufId = nodeMap.get(routerId);
                if (ufId != null) {
                    Integer compId = rootMap.get(l2Uf.find(ufId));
                    if (compId != null) {
                        componentsWithL3Gateway.add(compId);
                    }
                }
            }
        }
        Map<Long, Boolean> endpointHasL3Gateway = new LinkedHashMap<>(endpointL2Component.size());
        for (Map.Entry<Long, Integer> entry : endpointL2Component.entrySet()) {
            endpointHasL3Gateway.put(entry.getKey(), componentsWithL3Gateway.contains(entry.getValue()));
        }

        // Precompute (srcVlan, dstVlan) L3 paths for hot-path zero-alloc snapshot lookups.
        Map<Integer, CompiledAclSnapshot[]> l3PathAcls = new HashMap<>();
        Map<Integer, Long> l3PathMbps = new HashMap<>();
        for (int srcVlan : activeVlans) {
            List<Long> srcRouters = routersByVlan.get(srcVlan);
            if (srcRouters == null || srcRouters.isEmpty()) {
                continue;
            }
            for (int dstVlan : activeVlans) {
                if (srcVlan == dstVlan) {
                    continue;
                }
                SubnetDefinition dstSubnet = subnetByVlan.get(dstVlan);
                if (dstSubnet == null) {
                    continue;
                }
                L3RoutePlan plan = resolveL3RoutePlan(
                        srcRouters.get(0),
                        dstVlan,
                        dstSubnet.gatewayIpv4(),
                        devices,
                        deviceOnline,
                        routerConnectedVlans,
                        routesByRouter,
                        activeIpOwner,
                        routerByStaticIp,
                        forwardingLinks,
                        effectiveConfigs,
                        vlanNodeToUfId,
                        l2Uf
                );
                if (plan.code == RouteDiagnosticCode.OK_L3_ROUTED) {
                    int pairKey = CompiledControlPlaneSnapshot.packVlanPair(srcVlan, dstVlan);
                    CompiledAclSnapshot[] snaps = new CompiledAclSnapshot[plan.routerPath.size()];
                    for (int i = 0; i < plan.routerPath.size(); i++) {
                        snaps[i] = routerAclSnapshots.getOrDefault(plan.routerPath.get(i), CompiledAclSnapshot.DEFAULT_DENY);
                    }
                    l3PathAcls.put(pairKey, snaps);
                    l3PathMbps.put(pairKey, plan.bottleneckMbps);
                }
            }
        }

        // ---------------------------------------------------------------------
        // Stage 10: EcmpFabricSolver integration
        // ---------------------------------------------------------------------
        FabricSnapshot fabricSnapshot = buildFabricSnapshot(
                devices,
                deviceOnline,
                forwardingLinks,
                activeVlans,
                routerAclSnapshots,
                endpointVlan
        );

        // Precompute exact widest-path pair Mbps for small/medium topologies.
        CompiledControlPlaneSnapshot.LongPairLongMap exactPairMbps = computeExactPairMbps(
                devices,
                input.wirelessClients(),
                ssidById,
                deviceOnline,
                endpointVlan,
                endpointL2Component,
                endpointAccessMbps,
                forwardingLinks,
                effectiveConfigs,
                l3PathMbps
        );

        // Build immutable trace context for hop-by-hop traceRoute diagnostics.
        TraceContext traceCtx = new TraceContext(
                devices,
                clientById,
                ssidById,
                bridgedSsidIds,
                ssidUplinkMbps,
                deviceOnline,
                portStatuses,
                allLinks,
                linkMbps,
                forwardingLinks,
                mismatchLinkIds,
                stpBlockedLinks,
                lacpSuspendedLinks,
                brokenLinks,
                adminDownLinks,
                effectiveConfigs,
                endpointVlan,
                endpointSubnetId,
                endpointIpv4,
                endpointIpConflict,
                endpointL2Component,
                subnetByVlan,
                vlanNodeToUfId,
                l2Uf,
                routersByVlan,
                routerConnectedVlans,
                routesByRouter,
                activeIpOwner,
                routerByStaticIp,
                rawAclRules,
                routerAclSnapshots,
                interfacesByRouter,
                interfacesByEndpoint
        );

        return new CompiledControlPlaneSnapshot(
                CompiledControlPlaneSnapshot.LongIntMap.from(endpointVlan),
                CompiledControlPlaneSnapshot.LongIntMap.from(endpointSubnetId),
                CompiledControlPlaneSnapshot.LongIntMap.from(endpointIpv4),
                CompiledControlPlaneSnapshot.LongIntMap.from(endpointL2Component),
                CompiledControlPlaneSnapshot.LongBoolMap.from(endpointHasL3Gateway),
                CompiledControlPlaneSnapshot.LongBoolMap.from(deviceOnline),
                CompiledControlPlaneSnapshot.LongBoolMap.from(devicePoePowered),
                CompiledControlPlaneSnapshot.LongBoolMap.from(endpointIpConflict),
                CompiledControlPlaneSnapshot.LongLongMap.from(endpointAccessMbps),
                CompiledControlPlaneSnapshot.PortStatusMap.from(portStatuses),
                CompiledControlPlaneSnapshot.IntObjMap.from(l3PathAcls),
                CompiledControlPlaneSnapshot.IntLongMap.from(l3PathMbps),
                exactPairMbps,
                portStatuses,
                ipLeases,
                macFdbEntries,
                forwardingLinks,
                nativeVlanMismatchLinks,
                fabricSnapshot,
                mergedAclSnapshot,
                routerAclSnapshots,
                routerSubnetIds,
                immutableDevicesByVlan,
                poeUsedFeBySwitch,
                traceCtx::traceRoute
        );
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static long resolveCableMaxMbps(PhysicalPortLink link) {
        String id = link.cableSpecId();
        if (PortNegotiator.CABLE_RACK_PATCH_COPPER.equals(id)) {
            return PortNegotiator.RACK_PATCH_COPPER_MAX_MBPS;
        }
        CableSpec spec = CablePalette.byId(id);
        if (spec != null) {
            return spec.capacityMbps();
        }
        return link.negotiatedMbps() > 0L ? link.negotiatedMbps() : Long.MAX_VALUE;
    }

    private static boolean isInfraDevice(ControlPlaneDevice d) {
        return d.role() == DeviceRole.SWITCH || d.role() == DeviceRole.L3_ROUTER;
    }

    private static PortEndpoint endpointOn(PhysicalPortLink link, long deviceNodeId) {
        return link.endpointA().deviceNodeId() == deviceNodeId ? link.endpointA() : link.endpointB();
    }

    private static int endpointPortOn(PhysicalPortLink link, long deviceNodeId) {
        return endpointOn(link, deviceNodeId).portIndex();
    }

    private static void registerLagMember(
            Map<Long, Map<Integer, List<PhysicalPortLink>>> lagGroupsByDevice,
            PortEndpoint ep,
            SwitchPortConfig cfg,
            PhysicalPortLink link
    ) {
        if (cfg.lagGroupId() <= 0) {
            return;
        }
        lagGroupsByDevice
                .computeIfAbsent(ep.deviceNodeId(), ignored -> new LinkedHashMap<>())
                .computeIfAbsent(cfg.lagGroupId(), ignored -> new ArrayList<>())
                .add(link);
    }

    private static int getOrCreateUfId(
            Map<Integer, Map<Long, Integer>> vlanNodeToUfId,
            UnionFind uf,
            int[] nextUfId,
            int vlan,
            long nodeId
    ) {
        Map<Long, Integer> nodeMap = vlanNodeToUfId.computeIfAbsent(vlan, ignored -> new LinkedHashMap<>());
        Integer id = nodeMap.get(nodeId);
        if (id == null) {
            id = uf.add();
            nodeMap.put(nodeId, id);
            nextUfId[0]++;
        }
        return id;
    }

    private static void unionVlanNode(
            UnionFind uf,
            Map<Integer, Map<Long, Integer>> vlanNodeToUfId,
            int[] nextUfId,
            int vlan,
            long nodeA,
            long nodeB
    ) {
        int idA = getOrCreateUfId(vlanNodeToUfId, uf, nextUfId, vlan, nodeA);
        int idB = getOrCreateUfId(vlanNodeToUfId, uf, nextUfId, vlan, nodeB);
        uf.union(idA, idB);
    }

    private static boolean isDeviceInVlan(Map<Integer, Map<Long, Integer>> vlanNodeToUfId, int vlan, long nodeId) {
        Map<Long, Integer> map = vlanNodeToUfId.get(vlan);
        return map != null && map.containsKey(nodeId);
    }

    private static void handleSwitchToEndDeviceL2(
            UnionFind uf,
            Map<Integer, Map<Long, Integer>> vlanNodeToUfId,
            int[] nextUfId,
            ControlPlaneDevice sw,
            SwitchPortConfig swCfg,
            ControlPlaneDevice endDev,
            Map<Long, List<WirelessSsidConfig>> ssidsByAp,
            Set<Integer> bridgedSsidIds
    ) {
        unionVlanNode(uf, vlanNodeToUfId, nextUfId, swCfg.nativeOrAccessVlan(), sw.deviceNodeId(), endDev.deviceNodeId());
        if (endDev.role() == DeviceRole.ACCESS_POINT) {
            List<WirelessSsidConfig> ssids = ssidsByAp.getOrDefault(endDev.deviceNodeId(), List.of());
            for (WirelessSsidConfig ssid : ssids) {
                if (ssid.enabled() && bridgedSsidIds.contains(ssid.ssidId()) && swCfg.allowsVlan(ssid.vlanId())) {
                    unionVlanNode(uf, vlanNodeToUfId, nextUfId, ssid.vlanId(), sw.deviceNodeId(), endDev.deviceNodeId());
                }
            }
        }
    }

    private static void handleSwitchToRouterL2(
            UnionFind uf,
            Map<Integer, Map<Long, Integer>> vlanNodeToUfId,
            int[] nextUfId,
            ControlPlaneDevice sw,
            SwitchPortConfig swCfg,
            ControlPlaneDevice router,
            int routerPortIndex,
            Map<Long, List<RouterInterfaceBinding>> interfacesByRouter,
            Map<PortEndpoint, List<RouterInterfaceBinding>> interfacesByEndpoint
    ) {
        List<RouterInterfaceBinding> bindings = getBindingsForPort(
                router.deviceNodeId(), routerPortIndex, interfacesByRouter, interfacesByEndpoint
        );
        for (RouterInterfaceBinding binding : bindings) {
            if (swCfg.allowsVlan(binding.vlanId())) {
                unionVlanNode(uf, vlanNodeToUfId, nextUfId, binding.vlanId(), sw.deviceNodeId(), router.deviceNodeId());
            }
        }
    }

    private static void handleRouterToEndDeviceL2(
            UnionFind uf,
            Map<Integer, Map<Long, Integer>> vlanNodeToUfId,
            int[] nextUfId,
            ControlPlaneDevice router,
            int routerPortIndex,
            ControlPlaneDevice endDev,
            Map<PortEndpoint, List<RouterInterfaceBinding>> interfacesByEndpoint,
            Map<Long, List<WirelessSsidConfig>> ssidsByAp,
            Set<Integer> bridgedSsidIds
    ) {
        List<RouterInterfaceBinding> bindings = interfacesByEndpoint.getOrDefault(
                new PortEndpoint(router.deviceNodeId(), routerPortIndex), List.of()
        );
        if (!bindings.isEmpty()) {
            unionVlanNode(uf, vlanNodeToUfId, nextUfId, bindings.get(0).vlanId(), router.deviceNodeId(), endDev.deviceNodeId());
            if (endDev.role() == DeviceRole.ACCESS_POINT) {
                for (WirelessSsidConfig ssid : ssidsByAp.getOrDefault(endDev.deviceNodeId(), List.of())) {
                    if (ssid.enabled() && bridgedSsidIds.contains(ssid.ssidId())) {
                        for (RouterInterfaceBinding b : bindings) {
                            if (b.vlanId() == ssid.vlanId()) {
                                unionVlanNode(uf, vlanNodeToUfId, nextUfId, ssid.vlanId(), router.deviceNodeId(), endDev.deviceNodeId());
                            }
                        }
                    }
                }
            }
        }
    }

    private static boolean routerPortAllowsVlan(
            long routerNodeId,
            int routerPortIndex,
            int vlanId,
            Map<Long, List<RouterInterfaceBinding>> interfacesByRouter,
            Map<PortEndpoint, List<RouterInterfaceBinding>> interfacesByEndpoint
    ) {
        List<RouterInterfaceBinding> bindings = getBindingsForPort(
                routerNodeId, routerPortIndex, interfacesByRouter, interfacesByEndpoint
        );
        for (RouterInterfaceBinding b : bindings) {
            if (b.vlanId() == vlanId) {
                return true;
            }
        }
        return false;
    }

    private static List<RouterInterfaceBinding> getBindingsForPort(
            long routerNodeId,
            int routerPortIndex,
            Map<Long, List<RouterInterfaceBinding>> interfacesByRouter,
            Map<PortEndpoint, List<RouterInterfaceBinding>> interfacesByEndpoint
    ) {
        List<RouterInterfaceBinding> direct = interfacesByEndpoint.get(new PortEndpoint(routerNodeId, routerPortIndex));
        List<RouterInterfaceBinding> all = interfacesByRouter.get(routerNodeId);
        if (all == null || all.isEmpty()) {
            return direct == null ? List.of() : direct;
        }
        List<RouterInterfaceBinding> merged = new ArrayList<>();
        if (direct != null) {
            merged.addAll(direct);
        }
        for (RouterInterfaceBinding b : all) {
            if (b.subInterfaceSvi() && !merged.contains(b)) {
                merged.add(b);
            }
        }
        return merged;
    }

    private static List<MacFdbEntry> buildMacFdb(
            Map<Long, ControlPlaneDevice> devices,
            List<WirelessClientSession> clients,
            Map<Integer, WirelessSsidConfig> ssidById,
            Map<Long, Boolean> deviceOnline,
            Map<Long, Integer> endpointVlan,
            List<PhysicalPortLink> forwardingLinks,
            Map<PortEndpoint, SwitchPortConfig> effectiveConfigs,
            Map<Long, List<PhysicalPortLink>> activeLinksByDevice
    ) {
        List<MacFdbEntry> entries = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        // Learn physical end-devices on all reachable switches in their VLAN.
        for (ControlPlaneDevice d : devices.values()) {
            if (isInfraDevice(d) || !Boolean.TRUE.equals(deviceOnline.get(d.deviceNodeId()))) {
                continue;
            }
            Integer vlan = endpointVlan.get(d.deviceNodeId());
            if (vlan == null || vlan <= 0) {
                continue;
            }
            long mac = d.ports().isEmpty()
                    ? DevicePortDescriptor.generateMac(d.deviceNodeId(), 0)
                    : d.ports().get(0).macAddress();
            learnMacFromOrigin(d.deviceNodeId(), mac, vlan, devices, activeLinksByDevice, effectiveConfigs, entries, seen);
        }

        // Learn wireless clients via their AP's switch ingress ports.
        for (WirelessClientSession client : clients) {
            if (!Boolean.TRUE.equals(deviceOnline.get(client.clientSessionId()))) {
                continue;
            }
            WirelessSsidConfig ssid = ssidById.get(client.ssidId());
            if (ssid == null) {
                continue;
            }
            long mac = DevicePortDescriptor.generateMac(client.clientSessionId(), 0);
            learnMacFromOrigin(ssid.apDeviceNodeId(), mac, ssid.vlanId(), client.clientSessionId(),
                    devices, activeLinksByDevice, effectiveConfigs, entries, seen);
        }

        return entries;
    }

    private static void learnMacFromOrigin(
            long originNodeId,
            long mac,
            int vlanId,
            Map<Long, ControlPlaneDevice> devices,
            Map<Long, List<PhysicalPortLink>> activeLinksByDevice,
            Map<PortEndpoint, SwitchPortConfig> effectiveConfigs,
            List<MacFdbEntry> entries,
            Set<String> seen
    ) {
        learnMacFromOrigin(originNodeId, mac, vlanId, originNodeId,
                devices, activeLinksByDevice, effectiveConfigs, entries, seen);
    }

    private static void learnMacFromOrigin(
            long originNodeId,
            long mac,
            int vlanId,
            long learnedFromId,
            Map<Long, ControlPlaneDevice> devices,
            Map<Long, List<PhysicalPortLink>> activeLinksByDevice,
            Map<PortEndpoint, SwitchPortConfig> effectiveConfigs,
            List<MacFdbEntry> entries,
            Set<String> seen
    ) {
        Deque<Long> queue = new ArrayDeque<>();
        Set<Long> visited = new HashSet<>();
        queue.add(originNodeId);
        visited.add(originNodeId);

        while (!queue.isEmpty()) {
            long current = queue.poll();
            List<PhysicalPortLink> links = activeLinksByDevice.getOrDefault(current, List.of());
            for (PhysicalPortLink link : links) {
                PortEndpoint curEp = endpointOn(link, current);
                PortEndpoint nextEp = link.other(curEp);
                long nextId = nextEp.deviceNodeId();
                ControlPlaneDevice nextDev = devices.get(nextId);
                if (nextDev == null || nextDev.role() != DeviceRole.SWITCH) {
                    continue;
                }
                SwitchPortConfig nextCfg = effectiveConfigs.get(nextEp);
                if (!nextCfg.allowsVlan(vlanId)) {
                    continue;
                }
                ControlPlaneDevice curDev = devices.get(current);
                if (curDev != null && curDev.role() == DeviceRole.SWITCH) {
                    if (!effectiveConfigs.get(curEp).allowsVlan(vlanId)) {
                        continue;
                    }
                }
                if (visited.add(nextId)) {
                    String dedupe = nextId + ":" + mac + ":" + vlanId;
                    if (seen.add(dedupe)) {
                        entries.add(new MacFdbEntry(nextId, mac, vlanId, nextEp.portIndex(), learnedFromId));
                    }
                    queue.add(nextId);
                }
            }
        }
    }

    private static final class L3RoutePlan {
        final RouteDiagnosticCode code;
        final List<Long> routerPath;
        final List<Integer> transitVlans;
        final long bottleneckMbps;

        L3RoutePlan(RouteDiagnosticCode code, List<Long> routerPath, List<Integer> transitVlans, long bottleneckMbps) {
            this.code = code;
            this.routerPath = routerPath;
            this.transitVlans = transitVlans;
            this.bottleneckMbps = bottleneckMbps;
        }
    }

    private static L3RoutePlan resolveL3RoutePlan(
            long startRouterId,
            int dstVlan,
            int dstIpv4,
            Map<Long, ControlPlaneDevice> devices,
            Map<Long, Boolean> deviceOnline,
            Map<Long, Set<Integer>> routerConnectedVlans,
            Map<Long, List<StaticRouteEntry>> routesByRouter,
            Map<Integer, Long> activeIpOwner,
            Map<Integer, Long> routerByStaticIp,
            List<PhysicalPortLink> forwardingLinks,
            Map<PortEndpoint, SwitchPortConfig> effectiveConfigs,
            Map<Integer, Map<Long, Integer>> vlanNodeToUfId,
            UnionFind l2Uf
    ) {
        List<Long> routerPath = new ArrayList<>();
        List<Integer> transitVlans = new ArrayList<>();
        long currentRouter = startRouterId;
        int ttl = DEFAULT_TTL;
        long bottleneck = Long.MAX_VALUE;

        while (true) {
            ControlPlaneDevice rDev = devices.get(currentRouter);
            if (rDev == null || !Boolean.TRUE.equals(deviceOnline.get(currentRouter))) {
                return new L3RoutePlan(RouteDiagnosticCode.NO_ROUTE_TO_DEST, routerPath, transitVlans, 0L);
            }
            routerPath.add(currentRouter);
            bottleneck = Math.min(bottleneck, rDev.l3ThroughputMbps());

            Set<Integer> connected = routerConnectedVlans.getOrDefault(currentRouter, Set.of());
            if (connected.contains(dstVlan)) {
                return new L3RoutePlan(
                        RouteDiagnosticCode.OK_L3_ROUTED,
                        routerPath,
                        transitVlans,
                        bottleneck == Long.MAX_VALUE ? 0L : bottleneck
                );
            }

            // Static route longest-prefix match.
            StaticRouteEntry matched = null;
            for (StaticRouteEntry route : routesByRouter.getOrDefault(currentRouter, List.of())) {
                if (route.matches(dstIpv4)) {
                    matched = route;
                    break;
                }
            }
            if (matched == null) {
                return new L3RoutePlan(RouteDiagnosticCode.NO_ROUTE_TO_DEST, routerPath, transitVlans, 0L);
            }

            Long nextRouter = routerByStaticIp.get(matched.nextHopIpv4());
            if (nextRouter != null && nextRouter == currentRouter) {
                nextRouter = null;
            }
            if (nextRouter == null) {
                Long owner = activeIpOwner.get(matched.nextHopIpv4());
                if (owner != null && owner != currentRouter) {
                    ControlPlaneDevice ownerDev = devices.get(owner);
                    if (ownerDev != null && ownerDev.role() == DeviceRole.L3_ROUTER) {
                        nextRouter = owner;
                    }
                }
            }
            if (nextRouter == null) {
                // Fallback: locate online router connected to a subnet containing nextHopIpv4.
                nextRouter = findRouterByNextHopIp(matched.nextHopIpv4(), devices, deviceOnline, routerConnectedVlans, currentRouter, forwardingLinks, effectiveConfigs);
            }
            if (nextRouter == null || !devices.containsKey(nextRouter)
                    || devices.get(nextRouter).role() != DeviceRole.L3_ROUTER
                    || !Boolean.TRUE.equals(deviceOnline.get(nextRouter))) {
                return new L3RoutePlan(RouteDiagnosticCode.NO_ROUTE_TO_DEST, routerPath, transitVlans, 0L);
            }

            // Determine shared transit VLAN between currentRouter and nextRouter (if any).
            int sharedVlan = 0;
            Set<Integer> nextConnected = routerConnectedVlans.getOrDefault(nextRouter, Set.of());
            for (int v : connected) {
                if (nextConnected.contains(v) && areSameL2Component(vlanNodeToUfId, l2Uf, v, currentRouter, nextRouter)) {
                    sharedVlan = v;
                    break;
                }
            }
            if (sharedVlan == 0) {
                return new L3RoutePlan(RouteDiagnosticCode.NO_ROUTE_TO_DEST, routerPath, transitVlans, 0L);
            }
            transitVlans.add(sharedVlan);

            ttl--;
            if (ttl <= 0) {
                routerPath.add(nextRouter);
                return new L3RoutePlan(RouteDiagnosticCode.TTL_EXCEEDED, routerPath, transitVlans, 0L);
            }
            currentRouter = nextRouter;
        }
    }

    private static Long findRouterByNextHopIp(
            int nextHopIpv4,
            Map<Long, ControlPlaneDevice> devices,
            Map<Long, Boolean> deviceOnline,
            Map<Long, Set<Integer>> routerConnectedVlans,
            long excludeRouterId,
            List<PhysicalPortLink> forwardingLinks,
            Map<PortEndpoint, SwitchPortConfig> effectiveConfigs
    ) {
        for (ControlPlaneDevice d : devices.values()) {
            if (d.role() == DeviceRole.L3_ROUTER
                    && d.deviceNodeId() != excludeRouterId
                    && Boolean.TRUE.equals(deviceOnline.get(d.deviceNodeId()))
                    && d.staticIpv4() == nextHopIpv4) {
                return d.deviceNodeId();
            }
        }
        return null;
    }

    private static boolean areSameL2Component(
            Map<Integer, Map<Long, Integer>> vlanNodeToUfId,
            UnionFind uf,
            int vlan,
            long nodeA,
            long nodeB
    ) {
        Map<Long, Integer> map = vlanNodeToUfId.get(vlan);
        if (map == null) {
            return false;
        }
        Integer idA = map.get(nodeA);
        Integer idB = map.get(nodeB);
        return idA != null && idB != null && uf.find(idA) == uf.find(idB);
    }

    private static FabricSnapshot buildFabricSnapshot(
            Map<Long, ControlPlaneDevice> devices,
            Map<Long, Boolean> deviceOnline,
            List<PhysicalPortLink> forwardingLinks,
            Set<Integer> activeVlans,
            Map<Long, CompiledAclSnapshot> routerAclSnapshots,
            Map<Long, Integer> endpointVlan
    ) {
        List<FabricNode> fabricNodes = new ArrayList<>();
        Map<Long, Integer> denseIdByDevice = new HashMap<>();
        int nextDenseId = 1;
        Map<Integer, List<Integer>> colToNodes = new LinkedHashMap<>();

        for (ControlPlaneDevice d : devices.values()) {
            if (!isInfraDevice(d) || !Boolean.TRUE.equals(deviceOnline.get(d.deviceNodeId()))) {
                continue;
            }
            int denseId = nextDenseId++;
            denseIdByDevice.put(d.deviceNodeId(), denseId);
            boolean isL3 = d.role() == DeviceRole.L3_ROUTER;
            CompiledAclSnapshot acl = isL3
                    ? routerAclSnapshots.getOrDefault(d.deviceNodeId(), CompiledAclSnapshot.DEFAULT_DENY)
                    : null;
            fabricNodes.add(new FabricNode(
                    denseId,
                    Math.max(-1, d.rackColumnIndex()),
                    isL3,
                    Math.max(0L, d.backplaneMbps()),
                    Math.max(0L, d.l3ThroughputMbps()),
                    isL3,
                    null,
                    acl
            ));
            if (d.rackColumnIndex() >= 0) {
                colToNodes.computeIfAbsent(d.rackColumnIndex(), ignored -> new ArrayList<>()).add(denseId);
            }
        }
        if (fabricNodes.isEmpty()) {
            return FabricSnapshot.EMPTY;
        }

        // Aggregate parallel forwarding links between the same pair of fabric nodes.
        Map<Long, AggregatedLinkEdge> edgeMap = new LinkedHashMap<>();
        for (PhysicalPortLink link : forwardingLinks) {
            Integer a = denseIdByDevice.get(link.endpointA().deviceNodeId());
            Integer b = denseIdByDevice.get(link.endpointB().deviceNodeId());
            if (a == null || b == null || a.equals(b)) {
                continue;
            }
            int lo = Math.min(a, b);
            int hi = Math.max(a, b);
            long key = (((long) lo) << 32) | (hi & 0xFFFF_FFFFL);
            AggregatedLinkEdge edge = edgeMap.get(key);
            if (edge == null) {
                edge = new AggregatedLinkEdge(lo, hi);
                edgeMap.put(key, edge);
            }
            edge.addMember(link.negotiatedMbps());
        }

        // Emit representative demands between distinct rack columns across active VLANs.
        List<FabricFlowDemand> demands = new ArrayList<>();
        List<Integer> cols = new ArrayList<>(colToNodes.keySet());
        Collections.sort(cols);
        for (int i = 0; i < cols.size(); i++) {
            for (int j = 0; j < cols.size(); j++) {
                if (i == j) {
                    continue;
                }
                int srcCol = cols.get(i);
                int dstCol = cols.get(j);
                int srcNode = colToNodes.get(srcCol).get(0);
                int dstNode = colToNodes.get(dstCol).get(0);
                for (int vlan : activeVlans) {
                    demands.add(new FabricFlowDemand(srcCol, dstCol, srcNode, dstNode, vlan, vlan, 1_000L));
                }
            }
        }

        return EcmpFabricSolver.solve(fabricNodes, new ArrayList<>(edgeMap.values()), demands);
    }

    private static CompiledControlPlaneSnapshot.LongPairLongMap computeExactPairMbps(
            Map<Long, ControlPlaneDevice> devices,
            List<WirelessClientSession> clients,
            Map<Integer, WirelessSsidConfig> ssidById,
            Map<Long, Boolean> deviceOnline,
            Map<Long, Integer> endpointVlan,
            Map<Long, Integer> endpointL2Component,
            Map<Long, Long> endpointAccessMbps,
            List<PhysicalPortLink> forwardingLinks,
            Map<PortEndpoint, SwitchPortConfig> effectiveConfigs,
            Map<Integer, Long> l3PathMbps
    ) {
        List<Long> endIds = new ArrayList<>();
        for (ControlPlaneDevice d : devices.values()) {
            if (!isInfraDevice(d) && Boolean.TRUE.equals(deviceOnline.get(d.deviceNodeId()))) {
                endIds.add(d.deviceNodeId());
            }
        }
        for (WirelessClientSession c : clients) {
            if (Boolean.TRUE.equals(deviceOnline.get(c.clientSessionId()))) {
                endIds.add(c.clientSessionId());
            }
        }
        if (endIds.size() > MAX_EXACT_PAIR_ENDPOINTS || endIds.size() < 2) {
            return CompiledControlPlaneSnapshot.LongPairLongMap.EMPTY;
        }

        Map<Long, List<PhysicalPortLink>> adj = new HashMap<>();
        for (PhysicalPortLink link : forwardingLinks) {
            adj.computeIfAbsent(link.endpointA().deviceNodeId(), ignored -> new ArrayList<>()).add(link);
            adj.computeIfAbsent(link.endpointB().deviceNodeId(), ignored -> new ArrayList<>()).add(link);
        }

        CompiledControlPlaneSnapshot.LongPairLongMap.Builder builder =
                new CompiledControlPlaneSnapshot.LongPairLongMap.Builder(endIds.size() * 4);
        Map<Long, Long> wifiClientAp = new HashMap<>();
        for (WirelessClientSession c : clients) {
            WirelessSsidConfig ssid = ssidById.get(c.ssidId());
            if (ssid != null) {
                wifiClientAp.put(c.clientSessionId(), ssid.apDeviceNodeId());
            }
        }

        for (int i = 0; i < endIds.size(); i++) {
            long src = endIds.get(i);
            Integer srcVlan = endpointVlan.get(src);
            Integer srcComp = endpointL2Component.get(src);
            if (srcVlan == null || srcComp == null) {
                continue;
            }
            long srcPhysicalOrigin = wifiClientAp.getOrDefault(src, src);
            long srcAccess = endpointAccessMbps.getOrDefault(src, Long.MAX_VALUE);

            for (int j = 0; j < endIds.size(); j++) {
                if (i == j) {
                    continue;
                }
                long dst = endIds.get(j);
                Integer dstVlan = endpointVlan.get(dst);
                Integer dstComp = endpointL2Component.get(dst);
                if (dstVlan == null || dstComp == null) {
                    continue;
                }
                long dstAccess = endpointAccessMbps.getOrDefault(dst, Long.MAX_VALUE);
                if (srcVlan.equals(dstVlan) && srcComp.equals(dstComp)) {
                    long dstPhysicalOrigin = wifiClientAp.getOrDefault(dst, dst);
                    if (srcPhysicalOrigin == dstPhysicalOrigin) {
                        builder.put(src, dst, Math.min(srcAccess, dstAccess));
                    } else {
                        long pathBw = widestL2PathMbps(
                                srcPhysicalOrigin, dstPhysicalOrigin, srcVlan,
                                devices, adj, effectiveConfigs
                        );
                        builder.put(src, dst, Math.min(Math.min(srcAccess, dstAccess), pathBw));
                    }
                }
            }
        }
        return builder.build();
    }

    private static long widestL2PathMbps(
            long srcId,
            long dstId,
            int vlanId,
            Map<Long, ControlPlaneDevice> devices,
            Map<Long, List<PhysicalPortLink>> adj,
            Map<PortEndpoint, SwitchPortConfig> effectiveConfigs
    ) {
        record NodeBw(long nodeId, long bw) {
        }
        PriorityQueue<NodeBw> pq = new PriorityQueue<>((a, b) -> Long.compare(b.bw, a.bw));
        Map<Long, Long> best = new HashMap<>();
        best.put(srcId, Long.MAX_VALUE);
        pq.add(new NodeBw(srcId, Long.MAX_VALUE));

        while (!pq.isEmpty()) {
            NodeBw cur = pq.poll();
            if (cur.bw < best.getOrDefault(cur.nodeId, 0L)) {
                continue;
            }
            if (cur.nodeId == dstId) {
                return cur.bw;
            }
            for (PhysicalPortLink link : adj.getOrDefault(cur.nodeId, List.of())) {
                PortEndpoint curEp = endpointOn(link, cur.nodeId);
                PortEndpoint nextEp = link.other(curEp);
                long nextId = nextEp.deviceNodeId();
                ControlPlaneDevice curDev = devices.get(cur.nodeId);
                ControlPlaneDevice nextDev = devices.get(nextId);
                if (curDev == null || nextDev == null) {
                    continue;
                }
                if (curDev.role() == DeviceRole.SWITCH && !effectiveConfigs.get(curEp).allowsVlan(vlanId)) {
                    continue;
                }
                if (nextDev.role() == DeviceRole.SWITCH && !effectiveConfigs.get(nextEp).allowsVlan(vlanId)) {
                    continue;
                }
                if (nextId != dstId && nextDev.role() != DeviceRole.SWITCH) {
                    continue;
                }
                long nextBw = Math.min(cur.bw, link.negotiatedMbps());
                if (nextBw > best.getOrDefault(nextId, 0L)) {
                    best.put(nextId, nextBw);
                    pq.add(new NodeBw(nextId, nextBw));
                }
            }
        }
        return 0L;
    }

    private static int findFirstMatchingAclRuleId(
            List<RouterAclRule> rules,
            int srcVlan,
            int dstVlan,
            int requiredPermBit,
            String optionalItemId
    ) {
        if (rules == null || rules.isEmpty()) {
            return 0;
        }
        List<RouterAclRule> sorted = new ArrayList<>(rules);
        sorted.sort(ACL_PRIORITY_ORDER);
        for (RouterAclRule rule : sorted) {
            if (rule == null || !rule.enabled() || !rule.matchesDirection(srcVlan, dstVlan)) {
                continue;
            }
            if (matchesOptionalItem(rule, optionalItemId)) {
                return rule.ruleId();
            }
        }
        return 0;
    }

    private static boolean matchesOptionalItem(RouterAclRule rule, String optionalItemId) {
        AclFilterMode mode = rule.filterMode();
        if (mode == AclFilterMode.ALLOW_ALL) {
            return true;
        }
        List<String> filters = rule.itemFilterIds();
        if (optionalItemId == null || optionalItemId.isBlank()) {
            return mode == AclFilterMode.WHITELIST || mode == AclFilterMode.BLACKLIST;
        }
        int pipe = optionalItemId.indexOf('|');
        String baseId = pipe >= 0 ? optionalItemId.substring(0, pipe) : optionalItemId;
        int colon = baseId.indexOf(':');
        String namespace = colon > 0 ? baseId.substring(0, colon) : "";
        boolean inList = false;
        for (String token : filters) {
            if (token.endsWith(":*")) {
                String mod = token.substring(0, token.length() - 2);
                if (!mod.isEmpty() && mod.equals(namespace)) {
                    inList = true;
                    break;
                }
            } else if (token.equals(baseId) || token.equals(optionalItemId)) {
                inList = true;
                break;
            }
        }
        return (mode == AclFilterMode.WHITELIST) ? inList : !inList;
    }

    // -------------------------------------------------------------------------
    // Union-Find helper
    // -------------------------------------------------------------------------

    private static final class UnionFind {
        private int[] parent = new int[32];
        private int[] rank = new int[32];
        private int size;

        int add() {
            if (this.size == this.parent.length) {
                int nextLen = this.parent.length << 1;
                this.parent = Arrays.copyOf(this.parent, nextLen);
                this.rank = Arrays.copyOf(this.rank, nextLen);
            }
            int id = this.size++;
            this.parent[id] = id;
            return id;
        }

        int find(int x) {
            int root = x;
            while (this.parent[root] != root) {
                root = this.parent[root];
            }
            int cur = x;
            while (cur != root) {
                int next = this.parent[cur];
                this.parent[cur] = root;
                cur = next;
            }
            return root;
        }

        void union(int a, int b) {
            int ra = find(a);
            int rb = find(b);
            if (ra == rb) {
                return;
            }
            if (this.rank[ra] < this.rank[rb]) {
                this.parent[ra] = rb;
            } else if (this.rank[ra] > this.rank[rb]) {
                this.parent[rb] = ra;
            } else {
                this.parent[rb] = ra;
                this.rank[ra]++;
            }
        }
    }

    // -------------------------------------------------------------------------
    // Immutable Trace Context for hop-by-hop traceRoute diagnostics
    // -------------------------------------------------------------------------

    private static final class TraceContext {
        private final Map<Long, ControlPlaneDevice> devices;
        private final Map<Long, WirelessClientSession> clientById;
        private final Map<Integer, WirelessSsidConfig> ssidById;
        private final Set<Integer> bridgedSsidIds;
        private final Map<Integer, Long> ssidUplinkMbps;
        private final Map<Long, Boolean> deviceOnline;
        private final Map<PortEndpoint, PortOperationalStatus> portStatuses;
        private final List<PhysicalPortLink> allLinks;
        private final Map<Long, Long> linkMbps;
        private final List<PhysicalPortLink> forwardingLinks;
        private final Set<Long> mismatchLinkIds;
        private final Set<Long> stpBlockedLinks;
        private final Set<Long> lacpSuspendedLinks;
        private final Set<Long> brokenLinks;
        private final Set<Long> adminDownLinks;
        private final Map<PortEndpoint, SwitchPortConfig> effectiveConfigs;
        private final Map<Long, Integer> endpointVlan;
        private final Map<Long, Integer> endpointSubnetId;
        private final Map<Long, Integer> endpointIpv4;
        private final Map<Long, Boolean> endpointIpConflict;
        private final Map<Long, Integer> endpointL2Component;
        private final Map<Integer, SubnetDefinition> subnetByVlan;
        private final Map<Integer, Map<Long, Integer>> vlanNodeToUfId;
        private final UnionFind l2Uf;
        private final Map<Integer, List<Long>> routersByVlan;
        private final Map<Long, Set<Integer>> routerConnectedVlans;
        private final Map<Long, List<StaticRouteEntry>> routesByRouter;
        private final Map<Integer, Long> activeIpOwner;
        private final Map<Integer, Long> routerByStaticIp;
        private final Map<Long, List<RouterAclRule>> rawAclRules;
        private final Map<Long, CompiledAclSnapshot> routerAclSnapshots;
        private final Map<Long, List<RouterInterfaceBinding>> interfacesByRouter;
        private final Map<PortEndpoint, List<RouterInterfaceBinding>> interfacesByEndpoint;

        TraceContext(
                Map<Long, ControlPlaneDevice> devices,
                Map<Long, WirelessClientSession> clientById,
                Map<Integer, WirelessSsidConfig> ssidById,
                Set<Integer> bridgedSsidIds,
                Map<Integer, Long> ssidUplinkMbps,
                Map<Long, Boolean> deviceOnline,
                Map<PortEndpoint, PortOperationalStatus> portStatuses,
                List<PhysicalPortLink> allLinks,
                Map<Long, Long> linkMbps,
                List<PhysicalPortLink> forwardingLinks,
                Set<Long> mismatchLinkIds,
                Set<Long> stpBlockedLinks,
                Set<Long> lacpSuspendedLinks,
                Set<Long> brokenLinks,
                Set<Long> adminDownLinks,
                Map<PortEndpoint, SwitchPortConfig> effectiveConfigs,
                Map<Long, Integer> endpointVlan,
                Map<Long, Integer> endpointSubnetId,
                Map<Long, Integer> endpointIpv4,
                Map<Long, Boolean> endpointIpConflict,
                Map<Long, Integer> endpointL2Component,
                Map<Integer, SubnetDefinition> subnetByVlan,
                Map<Integer, Map<Long, Integer>> vlanNodeToUfId,
                UnionFind l2Uf,
                Map<Integer, List<Long>> routersByVlan,
                Map<Long, Set<Integer>> routerConnectedVlans,
                Map<Long, List<StaticRouteEntry>> routesByRouter,
                Map<Integer, Long> activeIpOwner,
                Map<Integer, Long> routerByStaticIp,
                Map<Long, List<RouterAclRule>> rawAclRules,
                Map<Long, CompiledAclSnapshot> routerAclSnapshots,
                Map<Long, List<RouterInterfaceBinding>> interfacesByRouter,
                Map<PortEndpoint, List<RouterInterfaceBinding>> interfacesByEndpoint
        ) {
            this.devices = devices;
            this.clientById = clientById;
            this.ssidById = ssidById;
            this.bridgedSsidIds = bridgedSsidIds;
            this.ssidUplinkMbps = ssidUplinkMbps;
            this.deviceOnline = deviceOnline;
            this.portStatuses = portStatuses;
            this.allLinks = allLinks;
            this.linkMbps = linkMbps;
            this.forwardingLinks = forwardingLinks;
            this.mismatchLinkIds = mismatchLinkIds;
            this.stpBlockedLinks = stpBlockedLinks;
            this.lacpSuspendedLinks = lacpSuspendedLinks;
            this.brokenLinks = brokenLinks;
            this.adminDownLinks = adminDownLinks;
            this.effectiveConfigs = effectiveConfigs;
            this.endpointVlan = endpointVlan;
            this.endpointSubnetId = endpointSubnetId;
            this.endpointIpv4 = endpointIpv4;
            this.endpointIpConflict = endpointIpConflict;
            this.endpointL2Component = endpointL2Component;
            this.subnetByVlan = subnetByVlan;
            this.vlanNodeToUfId = vlanNodeToUfId;
            this.l2Uf = l2Uf;
            this.routersByVlan = routersByVlan;
            this.routerConnectedVlans = routerConnectedVlans;
            this.routesByRouter = routesByRouter;
            this.activeIpOwner = activeIpOwner;
            this.routerByStaticIp = routerByStaticIp;
            this.rawAclRules = rawAclRules;
            this.routerAclSnapshots = routerAclSnapshots;
            this.interfacesByRouter = interfacesByRouter;
            this.interfacesByEndpoint = interfacesByEndpoint;
        }

        RouteTraceResult traceRoute(
                long srcId,
                long dstId,
                int requiredPermissionBit,
                int keyIndex,
                String optionalItemId
        ) {
            List<RouteTraceHop> hops = new ArrayList<>();
            boolean srcIsWifi = this.clientById.containsKey(srcId);
            boolean dstIsWifi = this.clientById.containsKey(dstId);
            boolean srcExists = srcIsWifi || this.devices.containsKey(srcId);
            boolean dstExists = dstIsWifi || this.devices.containsKey(dstId);

            if (!srcExists || !dstExists) {
                return fail(RouteDiagnosticCode.UNKNOWN_ENDPOINT, hops, 0);
            }

            int wifiRtt = (srcIsWifi ? RTT_WIFI_HOP_US : 0) + (dstIsWifi ? RTT_WIFI_HOP_US : 0);

            // Check wireless SSID disabled before device power.
            if (srcIsWifi) {
                RouteDiagnosticCode wifiErr = checkWirelessClient(srcId, hops);
                if (wifiErr != null) {
                    return fail(wifiErr, hops, wifiRtt);
                }
            }
            if (dstIsWifi) {
                RouteDiagnosticCode wifiErr = checkWirelessClient(dstId, hops);
                if (wifiErr != null) {
                    return fail(wifiErr, hops, wifiRtt);
                }
            }

            // Check physical endpoint health (power, port status).
            if (!srcIsWifi) {
                RouteDiagnosticCode epErr = checkEndpointHealth(srcId, hops);
                if (epErr != null) {
                    return fail(epErr, hops, wifiRtt);
                }
            }
            if (!dstIsWifi) {
                RouteDiagnosticCode epErr = checkEndpointHealth(dstId, hops);
                if (epErr != null) {
                    return fail(epErr, hops, wifiRtt);
                }
            }

            long srcOrigin = srcIsWifi ? this.ssidById.get(this.clientById.get(srcId).ssidId()).apDeviceNodeId() : srcId;
            long dstOrigin = dstIsWifi ? this.ssidById.get(this.clientById.get(dstId).ssidId()).apDeviceNodeId() : dstId;
            int srcVlan = this.endpointVlan.getOrDefault(srcId, 0);
            int dstVlan = this.endpointVlan.getOrDefault(dstId, 0);

            if (srcVlan <= 0 || dstVlan <= 0) {
                RouteDiagnosticCode cause = diagnoseDisconnectedL2(srcOrigin, dstOrigin, Math.max(srcVlan, dstVlan));
                return fail(cause, hops, wifiRtt);
            }

            // Same VLAN L2 trace.
            if (srcVlan == dstVlan) {
                int srcComp = this.endpointL2Component.getOrDefault(srcId, -1);
                int dstComp = this.endpointL2Component.getOrDefault(dstId, -1);
                if (srcComp >= 0 && srcComp == dstComp) {
                    List<PhysicalPortLink> path = findL2Path(srcOrigin, dstOrigin, srcVlan, true, true, true, true);
                    long bw = computeL2PathHops(srcId, srcIsWifi, dstId, dstIsWifi, srcVlan, path, hops);
                    int rtt = wifiRtt + Math.max(1, hops.size() - 1) * RTT_L2_HOP_US;
                    RouteDiagnosticCode okCode = (srcIsWifi || dstIsWifi)
                            ? RouteDiagnosticCode.OK_WIRELESS_L2
                            : RouteDiagnosticCode.OK_L2_LOCAL;
                    return new RouteTraceResult(true, okCode, bw, rtt, 0, RoutePermissions.ALL, hops);
                }
                RouteDiagnosticCode cause = diagnoseDisconnectedL2(srcOrigin, dstOrigin, srcVlan);
                hops.add(new RouteTraceHop(
                        hops.size(), srcOrigin, deviceName(srcOrigin), 0, srcVlan, "L2_DROP", 0L, cause
                ));
                return fail(cause, hops, wifiRtt);
            }

            // Cross-VLAN L3 routing trace.
            if (this.endpointSubnetId.getOrDefault(srcId, 0) <= 0
                    || this.endpointSubnetId.getOrDefault(dstId, 0) <= 0) {
                hops.add(new RouteTraceHop(
                        hops.size(), srcOrigin, deviceName(srcOrigin), 0, srcVlan, "NO_SUBNET", 0L, RouteDiagnosticCode.NO_SUBNET_FOR_VLAN
                ));
                return fail(RouteDiagnosticCode.NO_SUBNET_FOR_VLAN, hops, wifiRtt);
            }
            if (Boolean.TRUE.equals(this.endpointIpConflict.get(srcId))
                    || Boolean.TRUE.equals(this.endpointIpConflict.get(dstId))) {
                long conflictId = Boolean.TRUE.equals(this.endpointIpConflict.get(srcId)) ? srcId : dstId;
                hops.add(new RouteTraceHop(
                        hops.size(), conflictId, deviceName(conflictId), 0,
                        this.endpointVlan.getOrDefault(conflictId, 0), "IP_CONFLICT_ISOLATED", 0L, RouteDiagnosticCode.IP_CONFLICT
                ));
                return fail(RouteDiagnosticCode.IP_CONFLICT, hops, wifiRtt);
            }

            // Locate gateway L3 router reachable in src's L2 broadcast domain.
            Long gatewayRouterId = findReachableRouterInVlan(srcVlan, srcOrigin);
            if (gatewayRouterId == null) {
                hops.add(new RouteTraceHop(
                        hops.size(), srcOrigin, deviceName(srcOrigin), 0, srcVlan, "ARP_GATEWAY_MISS", 0L, RouteDiagnosticCode.NO_L3_GATEWAY
                ));
                return fail(RouteDiagnosticCode.NO_L3_GATEWAY, hops, wifiRtt);
            }

            // Record source -> gateway L2 hops.
            long bottleneck = Long.MAX_VALUE;
            if (srcIsWifi) {
                WirelessSsidConfig ssid = this.ssidById.get(this.clientById.get(srcId).ssidId());
                long wifiBw = this.ssidUplinkMbps.getOrDefault(ssid.ssidId(), 0L);
                bottleneck = Math.min(bottleneck, wifiBw);
                hops.add(new RouteTraceHop(hops.size(), srcId, deviceName(srcId), 0, srcVlan, "WIFI_TX", wifiBw, RouteDiagnosticCode.OK_WIRELESS_ROUTED));
            }
            List<PhysicalPortLink> toGw = findL2Path(srcOrigin, gatewayRouterId, srcVlan, true, true, true, true);
            bottleneck = appendPathHops(srcOrigin, srcVlan, toGw, bottleneck, hops, RouteDiagnosticCode.OK_L3_ROUTED);

            // Walk L3 static route chain with TTL=8.
            int dstIp = this.endpointIpv4.getOrDefault(dstId, this.subnetByVlan.get(dstVlan).gatewayIpv4());
            L3RoutePlan plan = resolveL3RoutePlan(
                    gatewayRouterId,
                    dstVlan,
                    dstIp,
                    this.devices,
                    this.deviceOnline,
                    this.routerConnectedVlans,
                    this.routesByRouter,
                    this.activeIpOwner,
                    this.routerByStaticIp,
                    this.forwardingLinks,
                    this.effectiveConfigs,
                    this.vlanNodeToUfId,
                    this.l2Uf
            );

            int l3Hops = 0;
            for (int i = 0; i < plan.routerPath.size(); i++) {
                long rId = plan.routerPath.get(i);
                ControlPlaneDevice rDev = this.devices.get(rId);
                long rCap = rDev == null ? 0L : rDev.l3ThroughputMbps();
                bottleneck = Math.min(bottleneck, rCap);
                l3Hops++;
                if (plan.code == RouteDiagnosticCode.TTL_EXCEEDED && i == plan.routerPath.size() - 1) {
                    hops.add(new RouteTraceHop(hops.size(), rId, deviceName(rId), 0, dstVlan, "TTL_EXPIRED", 0L, RouteDiagnosticCode.TTL_EXCEEDED));
                    return new RouteTraceResult(
                            false,
                            RouteDiagnosticCode.TTL_EXCEEDED,
                            0L,
                            wifiRtt + l3Hops * RTT_L3_HOP_US + Math.max(0, hops.size() - l3Hops) * RTT_L2_HOP_US,
                            0,
                            0,
                            hops
                    );
                }
                hops.add(new RouteTraceHop(hops.size(), rId, deviceName(rId), 0,
                        i < plan.transitVlans.size() ? plan.transitVlans.get(i) : dstVlan,
                        "L3_ROUTE", rCap, RouteDiagnosticCode.OK_L3_ROUTED));
            }

            if (plan.code != RouteDiagnosticCode.OK_L3_ROUTED) {
                return new RouteTraceResult(
                        false,
                        plan.code,
                        0L,
                        wifiRtt + l3Hops * RTT_L3_HOP_US,
                        0,
                        0,
                        hops
                );
            }

            // Evaluate ACL on every router along the L3 path.
            int effectivePerm = RoutePermissions.ALL;
            int matchedRuleId = 0;
            long aclCap = Long.MAX_VALUE;
            for (long rId : plan.routerPath) {
                CompiledAclSnapshot acl = this.routerAclSnapshots.getOrDefault(rId, CompiledAclSnapshot.DEFAULT_DENY);
                List<RouterAclRule> rules = this.rawAclRules.getOrDefault(rId, List.of());
                int ruleId = findFirstMatchingAclRuleId(rules, srcVlan, dstVlan, requiredPermissionBit, optionalItemId);
                if (matchedRuleId == 0 && ruleId != 0) {
                    matchedRuleId = ruleId;
                }
                int perm = acl.getPermissions(srcVlan, dstVlan, keyIndex);
                effectivePerm &= perm;
                boolean allowed = requiredPermissionBit == RoutePermissions.NONE
                        ? (perm != RoutePermissions.NONE)
                        : acl.hasPermission(srcVlan, dstVlan, keyIndex, requiredPermissionBit);
                if (!allowed) {
                    hops.add(new RouteTraceHop(
                            hops.size(), rId, deviceName(rId), 0, dstVlan, "ACL_DENY", 0L, RouteDiagnosticCode.ACL_DENIED
                    ));
                    return new RouteTraceResult(
                            false,
                            RouteDiagnosticCode.ACL_DENIED,
                            0L,
                            wifiRtt + l3Hops * RTT_L3_HOP_US + Math.max(0, hops.size() - l3Hops) * RTT_L2_HOP_US,
                            ruleId != 0 ? ruleId : matchedRuleId,
                            effectivePerm,
                            hops
                    );
                }
                aclCap = Math.min(aclCap, acl.getRouteBandwidthCapMbps(srcVlan, dstVlan));
            }
            bottleneck = Math.min(bottleneck, aclCap);

            // Egress router -> destination L2 segment.
            long egressRouter = plan.routerPath.get(plan.routerPath.size() - 1);
            if (!areSameL2Component(this.vlanNodeToUfId, this.l2Uf, dstVlan, egressRouter, dstOrigin)) {
                RouteDiagnosticCode cause = diagnoseDisconnectedL2(egressRouter, dstOrigin, dstVlan);
                return fail(cause, hops, wifiRtt + l3Hops * RTT_L3_HOP_US);
            }
            List<PhysicalPortLink> fromGw = findL2Path(egressRouter, dstOrigin, dstVlan, true, true, true, true);
            bottleneck = appendPathHops(egressRouter, dstVlan, fromGw, bottleneck, hops, RouteDiagnosticCode.OK_L3_ROUTED);

            if (dstIsWifi) {
                WirelessSsidConfig ssid = this.ssidById.get(this.clientById.get(dstId).ssidId());
                long wifiBw = this.ssidUplinkMbps.getOrDefault(ssid.ssidId(), 0L);
                bottleneck = Math.min(bottleneck, wifiBw);
                hops.add(new RouteTraceHop(hops.size(), dstId, deviceName(dstId), 0, dstVlan, "WIFI_RX", wifiBw, RouteDiagnosticCode.OK_WIRELESS_ROUTED));
            }

            if (bottleneck == Long.MAX_VALUE) {
                bottleneck = 0L;
            }
            int l2Count = Math.max(0, hops.size() - l3Hops);
            int totalRtt = wifiRtt + l3Hops * RTT_L3_HOP_US + l2Count * RTT_L2_HOP_US;
            RouteDiagnosticCode okCode = (srcIsWifi || dstIsWifi)
                    ? RouteDiagnosticCode.OK_WIRELESS_ROUTED
                    : RouteDiagnosticCode.OK_L3_ROUTED;
            return new RouteTraceResult(true, okCode, bottleneck, totalRtt, matchedRuleId, effectivePerm, hops);
        }

        private RouteDiagnosticCode checkWirelessClient(long clientId, List<RouteTraceHop> hops) {
            WirelessClientSession client = this.clientById.get(clientId);
            WirelessSsidConfig ssid = this.ssidById.get(client.ssidId());
            if (ssid == null || !ssid.enabled()) {
                hops.add(new RouteTraceHop(hops.size(), clientId, deviceName(clientId), 0,
                        client.vlanId(), "SSID_DISABLED", 0L, RouteDiagnosticCode.SSID_DISABLED));
                return RouteDiagnosticCode.SSID_DISABLED;
            }
            ControlPlaneDevice ap = this.devices.get(ssid.apDeviceNodeId());
            if (ap == null || !Boolean.TRUE.equals(this.deviceOnline.get(ap.deviceNodeId()))) {
                return checkEndpointHealth(ssid.apDeviceNodeId(), hops);
            }
            if (!this.bridgedSsidIds.contains(ssid.ssidId())) {
                RouteDiagnosticCode apHealth = checkEndpointHealth(ap.deviceNodeId(), hops);
                return apHealth != null ? apHealth : RouteDiagnosticCode.VLAN_NOT_ON_TRUNK;
            }
            return null;
        }

        private RouteDiagnosticCode checkEndpointHealth(long deviceId, List<RouteTraceHop> hops) {
            ControlPlaneDevice d = this.devices.get(deviceId);
            if (d == null) {
                return RouteDiagnosticCode.UNKNOWN_ENDPOINT;
            }
            boolean hasPoeExceeded = false;
            boolean hasAdminDown = false;
            boolean hasBroken = false;
            boolean hasLacp = false;
            boolean hasStp = false;
            boolean hasPeerUnpowered = false;
            boolean hasUp = false;
            for (DevicePortDescriptor port : d.ports()) {
                PortOperationalStatus st = this.portStatuses.getOrDefault(
                        new PortEndpoint(deviceId, port.portIndex()), PortOperationalStatus.UNPATCHED
                );
                if (st == PortOperationalStatus.UP) hasUp = true;
                else if (st == PortOperationalStatus.POE_BUDGET_EXCEEDED) hasPoeExceeded = true;
                else if (st == PortOperationalStatus.ADMIN_DOWN) hasAdminDown = true;
                else if (st == PortOperationalStatus.L1_CABLE_BROKEN) hasBroken = true;
                else if (st == PortOperationalStatus.LACP_SUSPENDED) hasLacp = true;
                else if (st == PortOperationalStatus.STP_ALTERNATE_BLOCKING) hasStp = true;
            }
            if (!hasUp) {
                for (PhysicalPortLink link : this.allLinks) {
                    if (!link.touches(deviceId)) {
                        continue;
                    }
                    long linkId = link.linkId();
                    if (this.adminDownLinks.contains(linkId)) {
                        hasAdminDown = true;
                    } else if (this.brokenLinks.contains(linkId)) {
                        hasBroken = true;
                    } else if (this.lacpSuspendedLinks.contains(linkId)) {
                        hasLacp = true;
                    } else if (this.stpBlockedLinks.contains(linkId)) {
                        hasStp = true;
                    }
                    PortEndpoint peerEp = link.other(endpointOn(link, deviceId));
                    PortOperationalStatus peerStatus = this.portStatuses.get(peerEp);
                    if (peerStatus == PortOperationalStatus.POE_BUDGET_EXCEEDED) {
                        hasPoeExceeded = true;
                    } else if (peerStatus == PortOperationalStatus.ADMIN_DOWN) {
                        hasAdminDown = true;
                    } else if (!Boolean.TRUE.equals(this.deviceOnline.get(peerEp.deviceNodeId()))) {
                        hasPeerUnpowered = true;
                    }
                }
            }
            if (!Boolean.TRUE.equals(this.deviceOnline.get(deviceId))) {
                RouteDiagnosticCode code = hasPoeExceeded
                        ? RouteDiagnosticCode.POE_BUDGET_EXCEEDED
                        : RouteDiagnosticCode.DEVICE_UNPOWERED;
                hops.add(new RouteTraceHop(hops.size(), deviceId, d.hostname(), 0, 0, code.name(), 0L, code));
                return code;
            }
            if (hasUp) {
                return null;
            }
            RouteDiagnosticCode code;
            if (hasPoeExceeded) code = RouteDiagnosticCode.POE_BUDGET_EXCEEDED;
            else if (hasAdminDown) code = RouteDiagnosticCode.ADMIN_DOWN;
            else if (hasBroken) code = RouteDiagnosticCode.L1_CABLE_BROKEN;
            else if (hasLacp) code = RouteDiagnosticCode.LACP_SUSPENDED;
            else if (hasStp) code = RouteDiagnosticCode.STP_BLOCKED;
            else if (hasPeerUnpowered) code = RouteDiagnosticCode.DEVICE_UNPOWERED;
            else code = RouteDiagnosticCode.PORT_UNPATCHED;
            hops.add(new RouteTraceHop(hops.size(), deviceId, d.hostname(), 0, 0, code.name(), 0L, code));
            return code;
        }

        private Long findReachableRouterInVlan(int srcVlan, long srcOrigin) {
            List<Long> candidates = this.routersByVlan.getOrDefault(srcVlan, List.of());
            for (long rId : candidates) {
                if (areSameL2Component(this.vlanNodeToUfId, this.l2Uf, srcVlan, srcOrigin, rId)) {
                    return rId;
                }
            }
            return null;
        }

        private RouteDiagnosticCode diagnoseDisconnectedL2(long srcOrigin, long dstOrigin, int vlanId) {
            if (vlanId > 0) {
                if (!findL2Path(srcOrigin, dstOrigin, vlanId, false, true, true, true).isEmpty()) {
                    return RouteDiagnosticCode.NATIVE_VLAN_MISMATCH;
                }
                if (!findL2Path(srcOrigin, dstOrigin, vlanId, true, false, true, true).isEmpty()) {
                    return RouteDiagnosticCode.VLAN_NOT_ON_TRUNK;
                }
                if (!findL2Path(srcOrigin, dstOrigin, vlanId, true, true, false, true).isEmpty()) {
                    return RouteDiagnosticCode.STP_BLOCKED;
                }
                if (!findL2Path(srcOrigin, dstOrigin, vlanId, true, true, true, false).isEmpty()) {
                    return RouteDiagnosticCode.L1_CABLE_BROKEN;
                }
            }
            if (!findL2Path(srcOrigin, dstOrigin, 0, false, false, false, false).isEmpty()) {
                return RouteDiagnosticCode.VLAN_NOT_ON_TRUNK;
            }
            return RouteDiagnosticCode.NO_L2_PATH;
        }

        private List<PhysicalPortLink> findL2Path(
                long srcId,
                long dstId,
                int vlanId,
                boolean enforceNativeMismatch,
                boolean enforceTrunkVlan,
                boolean enforceStp,
                boolean enforceL1Up
        ) {
            if (srcId == dstId) {
                return List.of();
            }
            Map<Long, List<PhysicalPortLink>> adj = new HashMap<>();
            for (PhysicalPortLink link : this.allLinks) {
                long id = link.linkId();
                if (enforceL1Up && (this.brokenLinks.contains(id) || this.adminDownLinks.contains(id) || this.lacpSuspendedLinks.contains(id))) {
                    continue;
                }
                if (enforceStp && this.stpBlockedLinks.contains(id)) {
                    continue;
                }
                if (enforceNativeMismatch && this.mismatchLinkIds.contains(id)) {
                    continue;
                }
                if (enforceTrunkVlan && vlanId > 0 && !linkAllowsVlan(link, vlanId)) {
                    continue;
                }
                adj.computeIfAbsent(link.endpointA().deviceNodeId(), ignored -> new ArrayList<>()).add(link);
                adj.computeIfAbsent(link.endpointB().deviceNodeId(), ignored -> new ArrayList<>()).add(link);
            }

            Deque<Long> q = new ArrayDeque<>();
            Set<Long> visited = new HashSet<>();
            Map<Long, PhysicalPortLink> prevLink = new HashMap<>();
            Map<Long, Long> prevNode = new HashMap<>();
            q.add(srcId);
            visited.add(srcId);

            while (!q.isEmpty()) {
                long cur = q.poll();
                if (cur == dstId) {
                    List<PhysicalPortLink> path = new ArrayList<>();
                    long walk = dstId;
                    while (walk != srcId) {
                        PhysicalPortLink edge = prevLink.get(walk);
                        path.add(edge);
                        walk = prevNode.get(walk);
                    }
                    Collections.reverse(path);
                    return path;
                }
                for (PhysicalPortLink link : adj.getOrDefault(cur, List.of())) {
                    long next = link.other(endpointOn(link, cur)).deviceNodeId();
                    if (visited.add(next)) {
                        prevLink.put(next, link);
                        prevNode.put(next, cur);
                        q.add(next);
                    }
                }
            }
            return List.of();
        }

        private boolean linkAllowsVlan(PhysicalPortLink link, int vlanId) {
            PortEndpoint epA = link.endpointA();
            PortEndpoint epB = link.endpointB();
            ControlPlaneDevice devA = this.devices.get(epA.deviceNodeId());
            ControlPlaneDevice devB = this.devices.get(epB.deviceNodeId());
            if (devA == null || devB == null) {
                return false;
            }
            if (devA.role() == DeviceRole.SWITCH && !this.effectiveConfigs.get(epA).allowsVlan(vlanId)) {
                return false;
            }
            if (devB.role() == DeviceRole.SWITCH && !this.effectiveConfigs.get(epB).allowsVlan(vlanId)) {
                return false;
            }
            if (devA.role() == DeviceRole.L3_ROUTER
                    && !routerPortAllowsVlan(devA.deviceNodeId(), epA.portIndex(), vlanId, this.interfacesByRouter, this.interfacesByEndpoint)) {
                return false;
            }
            if (devB.role() == DeviceRole.L3_ROUTER
                    && !routerPortAllowsVlan(devB.deviceNodeId(), epB.portIndex(), vlanId, this.interfacesByRouter, this.interfacesByEndpoint)) {
                return false;
            }
            return true;
        }

        private long computeL2PathHops(
                long srcId,
                boolean srcIsWifi,
                long dstId,
                boolean dstIsWifi,
                int vlanId,
                List<PhysicalPortLink> path,
                List<RouteTraceHop> hops
        ) {
            RouteDiagnosticCode code = (srcIsWifi || dstIsWifi)
                    ? RouteDiagnosticCode.OK_WIRELESS_L2
                    : RouteDiagnosticCode.OK_L2_LOCAL;
            long bottleneck = Long.MAX_VALUE;
            if (srcIsWifi) {
                WirelessSsidConfig ssid = this.ssidById.get(this.clientById.get(srcId).ssidId());
                long bw = this.ssidUplinkMbps.getOrDefault(ssid.ssidId(), 0L);
                bottleneck = Math.min(bottleneck, bw);
                hops.add(new RouteTraceHop(hops.size(), srcId, deviceName(srcId), 0, vlanId, "WIFI_TX", bw, code));
            }
            long curNode = srcIsWifi ? this.ssidById.get(this.clientById.get(srcId).ssidId()).apDeviceNodeId() : srcId;
            bottleneck = appendPathHops(curNode, vlanId, path, bottleneck, hops, code);
            if (dstIsWifi) {
                WirelessSsidConfig ssid = this.ssidById.get(this.clientById.get(dstId).ssidId());
                long bw = this.ssidUplinkMbps.getOrDefault(ssid.ssidId(), 0L);
                bottleneck = Math.min(bottleneck, bw);
                hops.add(new RouteTraceHop(hops.size(), dstId, deviceName(dstId), 0, vlanId, "WIFI_RX", bw, code));
            }
            return bottleneck == Long.MAX_VALUE ? 0L : bottleneck;
        }

        private long appendPathHops(
                long startNode,
                int vlanId,
                List<PhysicalPortLink> path,
                long bottleneck,
                List<RouteTraceHop> hops,
                RouteDiagnosticCode code
        ) {
            long cur = startNode;
            if (path.isEmpty()) {
                hops.add(new RouteTraceHop(
                        hops.size(), cur, deviceName(cur), 0, vlanId, "LOCAL",
                        bottleneck == Long.MAX_VALUE ? 0L : bottleneck, code
                ));
                return bottleneck;
            }
            hops.add(new RouteTraceHop(
                    hops.size(), cur, deviceName(cur), endpointPortOn(path.get(0), cur), vlanId, "TX",
                    bottleneck == Long.MAX_VALUE ? 0L : bottleneck, code
            ));
            for (PhysicalPortLink link : path) {
                long next = link.other(endpointOn(link, cur)).deviceNodeId();
                long mbps = this.linkMbps.getOrDefault(link.linkId(), link.negotiatedMbps());
                bottleneck = Math.min(bottleneck, mbps);
                hops.add(new RouteTraceHop(
                        hops.size(), next, deviceName(next), endpointPortOn(link, next), vlanId, "FWD",
                        bottleneck, code
                ));
                cur = next;
            }
            return bottleneck;
        }

        private String deviceName(long id) {
            ControlPlaneDevice d = this.devices.get(id);
            if (d != null) {
                return d.hostname();
            }
            WirelessClientSession c = this.clientById.get(id);
            if (c != null) {
                return c.clientName().isEmpty() ? ("client-" + id) : c.clientName();
            }
            return "node-" + id;
        }

        private static RouteTraceResult fail(RouteDiagnosticCode code, List<RouteTraceHop> hops, int rttUs) {
            return new RouteTraceResult(false, code, 0L, rttUs, 0, 0, hops);
        }
    }
}
