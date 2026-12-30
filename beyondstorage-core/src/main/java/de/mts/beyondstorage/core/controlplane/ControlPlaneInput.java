package de.mts.beyondstorage.core.controlplane;

import de.mts.beyondstorage.core.routing.RouterAclRule;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable input bundle consumed by {@link NetworkControlPlaneCompiler}.
 */
public record ControlPlaneInput(
        List<ControlPlaneDevice> devices,
        List<PhysicalPortLink> links,
        Map<PortEndpoint, SwitchPortConfig> switchPortConfigs,
        List<SubnetDefinition> subnets,
        List<RouterInterfaceBinding> routerInterfaces,
        List<StaticRouteEntry> staticRoutes,
        Map<Long, List<RouterAclRule>> routerAclRules,
        List<WirelessSsidConfig> wirelessSsids,
        List<WirelessClientSession> wirelessClients
) {
    private static final ControlPlaneInput EMPTY = new ControlPlaneInput(
            List.of(),
            List.of(),
            Map.of(),
            List.of(),
            List.of(),
            List.of(),
            Map.of(),
            List.of(),
            List.of()
    );

    public ControlPlaneInput {
        devices = copyList(devices);
        links = copyList(links);
        switchPortConfigs = copyMap(switchPortConfigs);
        subnets = copyList(subnets);
        routerInterfaces = copyList(routerInterfaces);
        staticRoutes = copyList(staticRoutes);
        routerAclRules = copyAclRuleMap(routerAclRules);
        wirelessSsids = copyList(wirelessSsids);
        wirelessClients = copyList(wirelessClients);
    }

    public static ControlPlaneInput empty() {
        return EMPTY;
    }

    public static Builder builder() {
        return new Builder();
    }

    private static <T> List<T> copyList(List<T> input) {
        if (input == null || input.isEmpty()) {
            return List.of();
        }
        return List.copyOf(input);
    }

    private static <K, V> Map<K, V> copyMap(Map<K, V> input) {
        if (input == null || input.isEmpty()) {
            return Map.of();
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(input));
    }

    private static Map<Long, List<RouterAclRule>> copyAclRuleMap(Map<Long, List<RouterAclRule>> input) {
        if (input == null || input.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<RouterAclRule>> copy = new LinkedHashMap<>(input.size());
        for (Map.Entry<Long, List<RouterAclRule>> entry : input.entrySet()) {
            Long key = Objects.requireNonNull(entry.getKey(), "routerAclRules key");
            List<RouterAclRule> rules = entry.getValue();
            copy.put(key, (rules == null || rules.isEmpty()) ? List.of() : List.copyOf(rules));
        }
        return Collections.unmodifiableMap(copy);
    }

    public static final class Builder {
        private final List<ControlPlaneDevice> devices = new ArrayList<>();
        private final List<PhysicalPortLink> links = new ArrayList<>();
        private final Map<PortEndpoint, SwitchPortConfig> switchPortConfigs = new LinkedHashMap<>();
        private final List<SubnetDefinition> subnets = new ArrayList<>();
        private final List<RouterInterfaceBinding> routerInterfaces = new ArrayList<>();
        private final List<StaticRouteEntry> staticRoutes = new ArrayList<>();
        private final Map<Long, List<RouterAclRule>> routerAclRules = new LinkedHashMap<>();
        private final List<WirelessSsidConfig> wirelessSsids = new ArrayList<>();
        private final List<WirelessClientSession> wirelessClients = new ArrayList<>();

        private Builder() {
        }

        public Builder addDevice(ControlPlaneDevice device) {
            this.devices.add(Objects.requireNonNull(device, "device"));
            return this;
        }

        public Builder devices(List<ControlPlaneDevice> devices) {
            this.devices.clear();
            if (devices != null) {
                this.devices.addAll(devices);
            }
            return this;
        }

        public Builder addLink(PhysicalPortLink link) {
            this.links.add(Objects.requireNonNull(link, "link"));
            return this;
        }

        public Builder links(List<PhysicalPortLink> links) {
            this.links.clear();
            if (links != null) {
                this.links.addAll(links);
            }
            return this;
        }

        public Builder putSwitchPortConfig(PortEndpoint endpoint, SwitchPortConfig config) {
            this.switchPortConfigs.put(
                    Objects.requireNonNull(endpoint, "endpoint"),
                    Objects.requireNonNull(config, "config")
            );
            return this;
        }

        public Builder switchPortConfigs(Map<PortEndpoint, SwitchPortConfig> configs) {
            this.switchPortConfigs.clear();
            if (configs != null) {
                this.switchPortConfigs.putAll(configs);
            }
            return this;
        }

        public Builder addSubnet(SubnetDefinition subnet) {
            this.subnets.add(Objects.requireNonNull(subnet, "subnet"));
            return this;
        }

        public Builder subnets(List<SubnetDefinition> subnets) {
            this.subnets.clear();
            if (subnets != null) {
                this.subnets.addAll(subnets);
            }
            return this;
        }

        public Builder addRouterInterface(RouterInterfaceBinding binding) {
            this.routerInterfaces.add(Objects.requireNonNull(binding, "binding"));
            return this;
        }

        public Builder routerInterfaces(List<RouterInterfaceBinding> bindings) {
            this.routerInterfaces.clear();
            if (bindings != null) {
                this.routerInterfaces.addAll(bindings);
            }
            return this;
        }

        public Builder addStaticRoute(StaticRouteEntry route) {
            this.staticRoutes.add(Objects.requireNonNull(route, "route"));
            return this;
        }

        public Builder staticRoutes(List<StaticRouteEntry> routes) {
            this.staticRoutes.clear();
            if (routes != null) {
                this.staticRoutes.addAll(routes);
            }
            return this;
        }

        public Builder putRouterAclRules(long routerNodeId, List<RouterAclRule> rules) {
            this.routerAclRules.put(routerNodeId, rules == null ? List.of() : new ArrayList<>(rules));
            return this;
        }

        public Builder addRouterAclRule(long routerNodeId, RouterAclRule rule) {
            Objects.requireNonNull(rule, "rule");
            this.routerAclRules.computeIfAbsent(routerNodeId, ignored -> new ArrayList<>()).add(rule);
            return this;
        }

        public Builder routerAclRules(Map<Long, List<RouterAclRule>> rules) {
            this.routerAclRules.clear();
            if (rules != null) {
                for (Map.Entry<Long, List<RouterAclRule>> entry : rules.entrySet()) {
                    List<RouterAclRule> list = entry.getValue();
                    this.routerAclRules.put(entry.getKey(), list == null ? List.of() : new ArrayList<>(list));
                }
            }
            return this;
        }

        public Builder addWirelessSsid(WirelessSsidConfig ssid) {
            this.wirelessSsids.add(Objects.requireNonNull(ssid, "ssid"));
            return this;
        }

        public Builder wirelessSsids(List<WirelessSsidConfig> ssids) {
            this.wirelessSsids.clear();
            if (ssids != null) {
                this.wirelessSsids.addAll(ssids);
            }
            return this;
        }

        public Builder addWirelessClient(WirelessClientSession client) {
            this.wirelessClients.add(Objects.requireNonNull(client, "client"));
            return this;
        }

        public Builder wirelessClients(List<WirelessClientSession> clients) {
            this.wirelessClients.clear();
            if (clients != null) {
                this.wirelessClients.addAll(clients);
            }
            return this;
        }

        public ControlPlaneInput build() {
            return new ControlPlaneInput(
                    devices,
                    links,
                    switchPortConfigs,
                    subnets,
                    routerInterfaces,
                    staticRoutes,
                    routerAclRules,
                    wirelessSsids,
                    wirelessClients
            );
        }
    }
}
