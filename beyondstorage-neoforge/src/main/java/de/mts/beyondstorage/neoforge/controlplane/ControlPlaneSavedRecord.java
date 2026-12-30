package de.mts.beyondstorage.neoforge.controlplane;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.mts.beyondstorage.core.controlplane.PhysicalPortLink;
import de.mts.beyondstorage.core.controlplane.PortEndpoint;
import de.mts.beyondstorage.core.controlplane.RouterInterfaceBinding;
import de.mts.beyondstorage.core.controlplane.StaticRouteEntry;
import de.mts.beyondstorage.core.controlplane.SubnetDefinition;
import de.mts.beyondstorage.core.controlplane.SwitchPortConfig;
import de.mts.beyondstorage.core.controlplane.SwitchPortMode;
import de.mts.beyondstorage.core.controlplane.VlanBitset;
import de.mts.beyondstorage.core.controlplane.WirelessClientSession;
import de.mts.beyondstorage.core.controlplane.WirelessSsidConfig;
import de.mts.beyondstorage.core.routing.RouterAclRule;
import de.mts.beyondstorage.neoforge.routing.RouterSlotConfig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Immutable Mojang {@link Codec} persistence bundle for the network control plane.
 * All fields use optional defaults so legacy saves without control-plane data load cleanly as {@link #EMPTY}.
 */
public record ControlPlaneSavedRecord(
        List<PhysicalPortLink> links,
        List<SwitchPortConfigEntry> switchPortConfigs,
        List<DeviceStaticIpEntry> staticIps,
        List<SubnetDefinition> subnets,
        List<RouterInterfaceBinding> routerInterfaces,
        List<StaticRouteEntry> staticRoutes,
        List<RouterAclEntry> routerAcls,
        List<WirelessSsidConfig> wirelessSsids,
        List<WirelessClientSession> wirelessClients,
        long nextLinkId,
        int nextSubnetId,
        int nextSsidId,
        int nextStaticRouteId,
        long nextDeviceNodeId
) {
    private static final long[] ALL_VLANS_SENTINEL = VlanBitset.allVlans();

    public static final ControlPlaneSavedRecord EMPTY = new ControlPlaneSavedRecord(
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            List.of(),
            1L,
            1,
            1,
            1,
            1L
    );

    public static final Codec<PortEndpoint> PORT_ENDPOINT_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.fieldOf("device_node_id").forGetter(PortEndpoint::deviceNodeId),
            Codec.INT.fieldOf("port_index").forGetter(PortEndpoint::portIndex)
    ).apply(instance, PortEndpoint::new));

    public static final Codec<PhysicalPortLink> PHYSICAL_PORT_LINK_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.fieldOf("link_id").forGetter(PhysicalPortLink::linkId),
            PORT_ENDPOINT_CODEC.fieldOf("endpoint_a").forGetter(PhysicalPortLink::endpointA),
            PORT_ENDPOINT_CODEC.fieldOf("endpoint_b").forGetter(PhysicalPortLink::endpointB),
            Codec.STRING.fieldOf("cable_spec_id").forGetter(PhysicalPortLink::cableSpecId),
            Codec.LONG.optionalFieldOf("negotiated_mbps", 0L).forGetter(PhysicalPortLink::negotiatedMbps),
            Codec.BOOL.optionalFieldOf("carries_poe", false).forGetter(PhysicalPortLink::carriesPoe),
            Codec.LONG.optionalFieldOf("physical_path_hash", 0L).forGetter(PhysicalPortLink::physicalPathHash),
            Codec.BOOL.optionalFieldOf("physical_media_intact", true).forGetter(PhysicalPortLink::physicalMediaIntact)
    ).apply(instance, PhysicalPortLink::new));

    public static final Codec<SwitchPortMode> SWITCH_PORT_MODE_CODEC = SwitchPortConfigEntry.MODE_CODEC;

    /**
     * Persisted per-port switch configuration keyed by {@code (deviceNodeId, portIndex)}.
     * When {@code mode == TRUNK} and {@code allowedVlanIds} is empty, all VLANs {@code 1..4094} are allowed.
     */
    public record SwitchPortConfigEntry(
            long deviceNodeId,
            int portIndex,
            boolean adminEnabled,
            SwitchPortMode mode,
            int nativeOrAccessVlan,
            List<Integer> allowedVlanIds,
            int lagGroupId,
            boolean poeEnabled
    ) {
        public static final Codec<SwitchPortMode> MODE_CODEC = Codec.STRING.xmap(
                raw -> "TRUNK".equalsIgnoreCase(raw) ? SwitchPortMode.TRUNK : SwitchPortMode.ACCESS,
                SwitchPortMode::name
        );

        public static final Codec<SwitchPortConfigEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.LONG.fieldOf("device_node_id").forGetter(SwitchPortConfigEntry::deviceNodeId),
                Codec.INT.fieldOf("port_index").forGetter(SwitchPortConfigEntry::portIndex),
                Codec.BOOL.optionalFieldOf("admin_enabled", true).forGetter(SwitchPortConfigEntry::adminEnabled),
                MODE_CODEC.optionalFieldOf("mode", SwitchPortMode.ACCESS).forGetter(SwitchPortConfigEntry::mode),
                Codec.INT.optionalFieldOf("native_or_access_vlan", 1).forGetter(SwitchPortConfigEntry::nativeOrAccessVlan),
                Codec.INT.listOf().optionalFieldOf("allowed_vlan_ids", List.of()).forGetter(SwitchPortConfigEntry::allowedVlanIds),
                Codec.INT.optionalFieldOf("lag_group_id", 0).forGetter(SwitchPortConfigEntry::lagGroupId),
                Codec.BOOL.optionalFieldOf("poe_enabled", false).forGetter(SwitchPortConfigEntry::poeEnabled)
        ).apply(instance, SwitchPortConfigEntry::new));

        public SwitchPortConfigEntry {
            portIndex = Math.max(0, portIndex);
            mode = (mode == null) ? SwitchPortMode.ACCESS : mode;
            nativeOrAccessVlan = Math.clamp(nativeOrAccessVlan, VlanBitset.MIN_VLAN_ID, VlanBitset.MAX_VLAN_ID);
            lagGroupId = Math.max(0, lagGroupId);
            if (allowedVlanIds == null || allowedVlanIds.isEmpty()) {
                allowedVlanIds = List.of();
            } else {
                List<Integer> clean = new ArrayList<>(allowedVlanIds.size());
                for (Integer vlan : allowedVlanIds) {
                    if (vlan != null && VlanBitset.isValidVlan(vlan)) {
                        clean.add(vlan);
                    }
                }
                allowedVlanIds = List.copyOf(clean);
            }
        }

        public static SwitchPortConfigEntry fromConfig(long deviceNodeId, SwitchPortConfig cfg) {
            Objects.requireNonNull(cfg, "cfg");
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
                    allowed = List.copyOf(ids);
                }
            }
            return new SwitchPortConfigEntry(
                    deviceNodeId,
                    cfg.portIndex(),
                    cfg.adminEnabled(),
                    cfg.mode(),
                    cfg.nativeOrAccessVlan(),
                    allowed,
                    cfg.lagGroupId(),
                    cfg.poeEnabled()
            );
        }

        public SwitchPortConfig toSwitchPortConfig() {
            long[] bitset;
            if (this.mode == SwitchPortMode.ACCESS) {
                bitset = VlanBitset.singleVlan(this.nativeOrAccessVlan);
            } else if (this.allowedVlanIds.isEmpty()) {
                bitset = VlanBitset.allVlans();
            } else {
                bitset = new long[VlanBitset.ARRAY_LENGTH];
                for (int vlan : this.allowedVlanIds) {
                    if (VlanBitset.isValidVlan(vlan)) {
                        VlanBitset.set(bitset, vlan);
                    }
                }
            }
            return new SwitchPortConfig(
                    this.portIndex,
                    this.adminEnabled,
                    this.mode,
                    this.nativeOrAccessVlan,
                    bitset,
                    this.lagGroupId,
                    this.poeEnabled
            );
        }
    }

    /**
     * Persisted static IPv4 assignment for a managed device.
     */
    public record DeviceStaticIpEntry(
            long deviceNodeId,
            int ipv4,
            int prefixLength,
            int gatewayIpv4
    ) {
        public static final Codec<DeviceStaticIpEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.LONG.fieldOf("device_node_id").forGetter(DeviceStaticIpEntry::deviceNodeId),
                Codec.INT.optionalFieldOf("ipv4", 0).forGetter(DeviceStaticIpEntry::ipv4),
                Codec.INT.optionalFieldOf("prefix_length", 0).forGetter(DeviceStaticIpEntry::prefixLength),
                Codec.INT.optionalFieldOf("gateway_ipv4", 0).forGetter(DeviceStaticIpEntry::gatewayIpv4)
        ).apply(instance, DeviceStaticIpEntry::new));

        public DeviceStaticIpEntry {
            prefixLength = Math.clamp(prefixLength, 0, 32);
        }
    }

    public static final Codec<SubnetDefinition> SUBNET_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.fieldOf("subnet_id").forGetter(SubnetDefinition::subnetId),
            Codec.STRING.fieldOf("name").forGetter(SubnetDefinition::name),
            Codec.INT.fieldOf("vlan_id").forGetter(SubnetDefinition::vlanId),
            Codec.INT.fieldOf("network_ipv4").forGetter(SubnetDefinition::networkIpv4),
            Codec.INT.fieldOf("prefix_length").forGetter(SubnetDefinition::prefixLength),
            Codec.INT.fieldOf("gateway_ipv4").forGetter(SubnetDefinition::gatewayIpv4),
            Codec.BOOL.optionalFieldOf("dhcp_enabled", true).forGetter(SubnetDefinition::dhcpEnabled),
            Codec.INT.optionalFieldOf("dhcp_range_start", 0).forGetter(SubnetDefinition::dhcpRangeStart),
            Codec.INT.optionalFieldOf("dhcp_range_end", 0).forGetter(SubnetDefinition::dhcpRangeEnd)
    ).apply(instance, SubnetDefinition::new));

    public static final Codec<RouterInterfaceBinding> ROUTER_INTERFACE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.fieldOf("router_node_id").forGetter(RouterInterfaceBinding::routerNodeId),
            Codec.INT.fieldOf("port_index").forGetter(RouterInterfaceBinding::portIndex),
            Codec.INT.fieldOf("vlan_id").forGetter(RouterInterfaceBinding::vlanId),
            Codec.INT.optionalFieldOf("subnet_id", 0).forGetter(RouterInterfaceBinding::subnetId),
            Codec.BOOL.optionalFieldOf("sub_interface_svi", false).forGetter(RouterInterfaceBinding::subInterfaceSvi)
    ).apply(instance, RouterInterfaceBinding::new));

    public static final Codec<StaticRouteEntry> STATIC_ROUTE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.fieldOf("route_id").forGetter(StaticRouteEntry::routeId),
            Codec.LONG.fieldOf("router_node_id").forGetter(StaticRouteEntry::routerNodeId),
            Codec.INT.fieldOf("destination_network_ipv4").forGetter(StaticRouteEntry::destinationNetworkIpv4),
            Codec.INT.fieldOf("prefix_length").forGetter(StaticRouteEntry::prefixLength),
            Codec.INT.fieldOf("next_hop_ipv4").forGetter(StaticRouteEntry::nextHopIpv4),
            Codec.INT.optionalFieldOf("metric", 1).forGetter(StaticRouteEntry::metric),
            Codec.BOOL.optionalFieldOf("enabled", true).forGetter(StaticRouteEntry::enabled)
    ).apply(instance, StaticRouteEntry::new));

    /**
     * Persisted L3 ACL rule list bound to a specific router node ID. Reuses {@link RouterSlotConfig#RULE_CODEC}.
     */
    public record RouterAclEntry(
            long routerNodeId,
            List<RouterAclRule> rules
    ) {
        public static final Codec<RouterAclEntry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.LONG.fieldOf("router_node_id").forGetter(RouterAclEntry::routerNodeId),
                RouterSlotConfig.RULE_CODEC.listOf().optionalFieldOf("rules", List.of()).forGetter(RouterAclEntry::rules)
        ).apply(instance, RouterAclEntry::new));

        public RouterAclEntry {
            rules = (rules == null || rules.isEmpty()) ? List.of() : List.copyOf(rules);
        }
    }

    public static final Codec<WirelessSsidConfig> WIRELESS_SSID_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.fieldOf("ssid_id").forGetter(WirelessSsidConfig::ssidId),
            Codec.LONG.fieldOf("ap_device_node_id").forGetter(WirelessSsidConfig::apDeviceNodeId),
            Codec.STRING.fieldOf("ssid_name").forGetter(WirelessSsidConfig::ssidName),
            Codec.INT.fieldOf("vlan_id").forGetter(WirelessSsidConfig::vlanId),
            Codec.LONG.optionalFieldOf("max_bandwidth_mbps", 0L).forGetter(WirelessSsidConfig::maxBandwidthMbps),
            Codec.STRING.optionalFieldOf("passcode_optional", "").forGetter(WirelessSsidConfig::passcodeOptional),
            Codec.BOOL.optionalFieldOf("enabled", true).forGetter(WirelessSsidConfig::enabled)
    ).apply(instance, WirelessSsidConfig::new));

    public static final Codec<WirelessClientSession> WIRELESS_CLIENT_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.fieldOf("client_session_id").forGetter(WirelessClientSession::clientSessionId),
            Codec.STRING.optionalFieldOf("client_name", "").forGetter(WirelessClientSession::clientName),
            Codec.LONG.fieldOf("ap_device_node_id").forGetter(WirelessClientSession::apDeviceNodeId),
            Codec.INT.fieldOf("ssid_id").forGetter(WirelessClientSession::ssidId),
            Codec.INT.optionalFieldOf("vlan_id", 0).forGetter(WirelessClientSession::vlanId),
            Codec.INT.optionalFieldOf("assigned_ipv4", 0).forGetter(WirelessClientSession::assignedIpv4),
            Codec.INT.optionalFieldOf("rssi_dbm", -60).forGetter(WirelessClientSession::rssiDbm),
            Codec.INT.optionalFieldOf("signal_bars", 1).forGetter(WirelessClientSession::signalBars),
            Codec.BOOL.optionalFieldOf("inter_dimensional", false).forGetter(WirelessClientSession::interDimensional)
    ).apply(instance, WirelessClientSession::new));

    public static final Codec<ControlPlaneSavedRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            PHYSICAL_PORT_LINK_CODEC.listOf().optionalFieldOf("links", List.of()).forGetter(ControlPlaneSavedRecord::links),
            SwitchPortConfigEntry.CODEC.listOf().optionalFieldOf("switch_port_configs", List.of()).forGetter(ControlPlaneSavedRecord::switchPortConfigs),
            DeviceStaticIpEntry.CODEC.listOf().optionalFieldOf("static_ips", List.of()).forGetter(ControlPlaneSavedRecord::staticIps),
            SUBNET_CODEC.listOf().optionalFieldOf("subnets", List.of()).forGetter(ControlPlaneSavedRecord::subnets),
            ROUTER_INTERFACE_CODEC.listOf().optionalFieldOf("router_interfaces", List.of()).forGetter(ControlPlaneSavedRecord::routerInterfaces),
            STATIC_ROUTE_CODEC.listOf().optionalFieldOf("static_routes", List.of()).forGetter(ControlPlaneSavedRecord::staticRoutes),
            RouterAclEntry.CODEC.listOf().optionalFieldOf("router_acls", List.of()).forGetter(ControlPlaneSavedRecord::routerAcls),
            WIRELESS_SSID_CODEC.listOf().optionalFieldOf("wireless_ssids", List.of()).forGetter(ControlPlaneSavedRecord::wirelessSsids),
            WIRELESS_CLIENT_CODEC.listOf().optionalFieldOf("wireless_clients", List.of()).forGetter(ControlPlaneSavedRecord::wirelessClients),
            Codec.LONG.optionalFieldOf("next_link_id", 1L).forGetter(ControlPlaneSavedRecord::nextLinkId),
            Codec.INT.optionalFieldOf("next_subnet_id", 1).forGetter(ControlPlaneSavedRecord::nextSubnetId),
            Codec.INT.optionalFieldOf("next_ssid_id", 1).forGetter(ControlPlaneSavedRecord::nextSsidId),
            Codec.INT.optionalFieldOf("next_static_route_id", 1).forGetter(ControlPlaneSavedRecord::nextStaticRouteId),
            Codec.LONG.optionalFieldOf("next_device_node_id", 1L).forGetter(ControlPlaneSavedRecord::nextDeviceNodeId)
    ).apply(instance, ControlPlaneSavedRecord::new));

    public ControlPlaneSavedRecord {
        links = copyList(links);
        switchPortConfigs = copyList(switchPortConfigs);
        staticIps = copyList(staticIps);
        subnets = copyList(subnets);
        routerInterfaces = copyList(routerInterfaces);
        staticRoutes = copyList(staticRoutes);
        routerAcls = copyList(routerAcls);
        wirelessSsids = copyList(wirelessSsids);
        wirelessClients = copyList(wirelessClients);
        nextLinkId = Math.max(1L, nextLinkId);
        nextSubnetId = Math.max(1, nextSubnetId);
        nextSsidId = Math.max(1, nextSsidId);
        nextStaticRouteId = Math.max(1, nextStaticRouteId);
        nextDeviceNodeId = Math.max(1L, nextDeviceNodeId);
    }

    private static <T> List<T> copyList(List<T> input) {
        return (input == null || input.isEmpty()) ? List.of() : List.copyOf(input);
    }
}
