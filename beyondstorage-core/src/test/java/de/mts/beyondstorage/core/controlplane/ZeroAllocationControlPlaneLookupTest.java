package de.mts.beyondstorage.core.controlplane;

import com.sun.management.ThreadMXBean;
import de.mts.beyondstorage.core.routing.AclFilterMode;
import de.mts.beyondstorage.core.routing.RoutePermissions;
import de.mts.beyondstorage.core.routing.RouterAclRule;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 8th hard Zero-Allocation gate: verifies 0 bytes allocated in steady-state control-plane
 * snapshot hot-path queries and primitive helper checks.
 */
class ZeroAllocationControlPlaneLookupTest {
    private static final int WARMUP_ROUNDS = 20;
    private static final int WARMUP_ITERATIONS = 10_000;
    private static final int MEASURED_ITERATIONS = 50_000;

    @Test
    void steadyStateControlPlaneLookupsAllocateZeroBytes() {
        java.lang.management.ThreadMXBean baseBean = ManagementFactory.getThreadMXBean();
        assertTrue(baseBean instanceof ThreadMXBean, "Expected com.sun.management.ThreadMXBean");
        ThreadMXBean threadBean = (ThreadMXBean) baseBean;
        assertTrue(threadBean.isThreadAllocatedMemorySupported(), "Thread allocated memory tracking must be supported");
        threadBean.setThreadAllocatedMemoryEnabled(true);

        ControlPlaneDevice sw = new ControlPlaneDevice(
                1L, DeviceRole.SWITCH, "sw-core", "switch_test_24p", 0, 0, 60,
                true, 100L, 0L, 200_000L, 0L,
                List.of(
                        new DevicePortDescriptor(0, "eth0", false, PortMediaKind.RJ45_COPPER, 10_000L, true,
                                DevicePortDescriptor.generateMac(1L, 0)),
                        new DevicePortDescriptor(1, "eth1", false, PortMediaKind.RJ45_COPPER, 10_000L, false,
                                DevicePortDescriptor.generateMac(1L, 1)),
                        new DevicePortDescriptor(2, "eth2", false, PortMediaKind.RJ45_COPPER, 10_000L, true,
                                DevicePortDescriptor.generateMac(1L, 2)),
                        new DevicePortDescriptor(3, "sfp0", true, PortMediaKind.SFP_OPTICAL_OR_DAC, 10_000L, false,
                                DevicePortDescriptor.generateMac(1L, 3))
                ), 0, 0, 0);
        ControlPlaneDevice router = new ControlPlaneDevice(
                2L, DeviceRole.L3_ROUTER, "r-core", "router_core_test", 0, 0, 62,
                true, 0L, 0L, 200_000L, 100_000L,
                List.of(
                        new DevicePortDescriptor(0, "sfp0", true, PortMediaKind.SFP_OPTICAL_OR_DAC, 10_000L, false,
                                DevicePortDescriptor.generateMac(2L, 0))
                ), Ipv4Cidr.parse("10.10.0.1"), 24, 0);
        ControlPlaneDevice srv10 = new ControlPlaneDevice(
                10L, DeviceRole.SERVER, "srv-10", "server_2u", 0, 0, 1,
                true, 0L, 0L, 100_000L, 0L,
                List.of(new DevicePortDescriptor(0, "eth0", false, PortMediaKind.RJ45_COPPER, 10_000L, false,
                        DevicePortDescriptor.generateMac(10L, 0))), 0, 0, 0);
        ControlPlaneDevice srv20 = new ControlPlaneDevice(
                20L, DeviceRole.SERVER, "srv-20", "server_2u", 0, 0, 2,
                true, 0L, 0L, 100_000L, 0L,
                List.of(new DevicePortDescriptor(0, "eth0", false, PortMediaKind.RJ45_COPPER, 10_000L, false,
                        DevicePortDescriptor.generateMac(20L, 0))), 0, 0, 0);
        ControlPlaneDevice ap = new ControlPlaneDevice(
                30L, DeviceRole.ACCESS_POINT, "ap-1", ApHardwareTier.WIFI7_10G.itemId(), 0, 0, 3,
                false, 0L, 28L, 10_000L, 0L,
                List.of(new DevicePortDescriptor(0, "eth0", false, PortMediaKind.RJ45_COPPER, 10_000L, true,
                        DevicePortDescriptor.generateMac(30L, 0))), 0, 0, 0);

        long[] trunkBits = VlanBitset.ofVlans(1, 10, 20);
        SwitchPortConfig trunkCfg = SwitchPortConfig.defaultTrunk(3, 1, false, trunkBits);
        SubnetDefinition s10 = new SubnetDefinition(1, "V10", 10,
                Ipv4Cidr.parse("10.10.0.0"), 24, Ipv4Cidr.parse("10.10.0.1"),
                true, Ipv4Cidr.parse("10.10.0.100"), Ipv4Cidr.parse("10.10.0.150"));
        SubnetDefinition s20 = new SubnetDefinition(2, "V20", 20,
                Ipv4Cidr.parse("10.20.0.0"), 24, Ipv4Cidr.parse("10.20.0.1"),
                true, Ipv4Cidr.parse("10.20.0.100"), Ipv4Cidr.parse("10.20.0.150"));
        StaticRouteEntry route = new StaticRouteEntry(
                1, 2L, Ipv4Cidr.parse("10.20.0.0"), 24, Ipv4Cidr.parse("10.10.0.2"), 10, true);

        CompiledControlPlaneSnapshot snapshot = NetworkControlPlaneCompiler.compile(
                ControlPlaneInput.builder()
                        .addDevice(sw).addDevice(router).addDevice(srv10).addDevice(srv20).addDevice(ap)
                        .addSubnet(s10).addSubnet(s20)
                        .putSwitchPortConfig(new PortEndpoint(1L, 0), SwitchPortConfig.defaultAccess(0, 10, false))
                        .putSwitchPortConfig(new PortEndpoint(1L, 1), SwitchPortConfig.defaultAccess(1, 20, false))
                        .putSwitchPortConfig(new PortEndpoint(1L, 2), SwitchPortConfig.defaultAccess(2, 10, true))
                        .putSwitchPortConfig(new PortEndpoint(1L, 3), trunkCfg)
                        .addRouterInterface(new RouterInterfaceBinding(2L, 0, 10, 1, true))
                        .addRouterInterface(new RouterInterfaceBinding(2L, 0, 20, 2, true))
                        .addStaticRoute(route)
                        .addRouterAclRule(2L, new RouterAclRule(1, 10, true, 10, 20,
                                RoutePermissions.VIEW_STOCK | RoutePermissions.ITEM_PULL,
                                AclFilterMode.ALLOW_ALL, List.of(), 5_000L))
                        .addLink(new PhysicalPortLink(1L, new PortEndpoint(1L, 0), new PortEndpoint(10L, 0),
                                "cat_6a_10g", 10_000L, false, 1L, true))
                        .addLink(new PhysicalPortLink(2L, new PortEndpoint(1L, 1), new PortEndpoint(20L, 0),
                                "cat_6a_10g", 10_000L, false, 2L, true))
                        .addLink(new PhysicalPortLink(3L, new PortEndpoint(1L, 2), new PortEndpoint(30L, 0),
                                "cat_6a_10g", 10_000L, true, 3L, true))
                        .addLink(new PhysicalPortLink(4L, new PortEndpoint(1L, 3), new PortEndpoint(2L, 0),
                                "fiber_om4_100g", 10_000L, false, 4L, true))
                        .build());

        int netIp = Ipv4Cidr.parse("10.20.0.0");
        int probeIp = Ipv4Cidr.parse("10.20.0.42");

        long sink = 0L;
        for (int round = 0; round < WARMUP_ROUNDS; round++) {
            sink ^= runWorkload(snapshot, trunkBits, trunkCfg, netIp, probeIp, route, WARMUP_ITERATIONS);
        }
        sink ^= threadBean.getCurrentThreadAllocatedBytes();
        sink ^= runWorkload(snapshot, trunkBits, trunkCfg, netIp, probeIp, route, MEASURED_ITERATIONS);

        long before = threadBean.getCurrentThreadAllocatedBytes();
        sink ^= runWorkload(snapshot, trunkBits, trunkCfg, netIp, probeIp, route, MEASURED_ITERATIONS);
        long after = threadBean.getCurrentThreadAllocatedBytes();
        long allocated = after - before;

        assertTrue(sink != Long.MIN_VALUE + 654321L);
        assertEquals(0L, allocated,
                "Expected 0 bytes allocated during steady-state control-plane lookups, got " + allocated + " bytes");
    }

    private static long runWorkload(
            CompiledControlPlaneSnapshot snapshot,
            long[] vlanBits,
            SwitchPortConfig trunkCfg,
            int netIp,
            int probeIp,
            StaticRouteEntry route,
            int iterations
    ) {
        long acc = 0L;
        for (int i = 0; i < iterations; i++) {
            acc += snapshot.getEndpointVlan(10L);
            acc += snapshot.getEndpointSubnetId(10L);
            acc += snapshot.getEndpointIpv4(10L);
            acc += snapshot.isDeviceOnline(30L) ? 1L : 0L;
            acc += snapshot.isDevicePoePowered(30L) ? 1L : 0L;
            acc += snapshot.getPortStatus(1L, i & 3).ordinal();
            acc += snapshot.canReachStorage(10L, 20L, RoutePermissions.ITEM_PULL, 0) ? 1L : 0L;
            acc += snapshot.getEffectiveTransferMbps(10L, 20L);
            acc += snapshot.getReachabilityKind(10L, 20L);
            acc += VlanBitset.contains(vlanBits, 20) ? 1L : 0L;
            acc += trunkCfg.allowsVlan(10) ? 1L : 0L;
            acc += Ipv4Cidr.contains(netIp, 24, probeIp) ? 1L : 0L;
            acc += route.matches(probeIp) ? 1L : 0L;
        }
        return acc;
    }
}
