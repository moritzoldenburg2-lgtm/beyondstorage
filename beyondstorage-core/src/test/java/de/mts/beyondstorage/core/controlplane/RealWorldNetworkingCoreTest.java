package de.mts.beyondstorage.core.controlplane;

import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.routing.AclFilterMode;
import de.mts.beyondstorage.core.routing.RoutePermissions;
import de.mts.beyondstorage.core.routing.RouterAclRule;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RealWorldNetworkingCoreTest {

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static DevicePortDescriptor rj45(int idx, boolean uplink, long mbps, boolean poe, long devId) {
        return new DevicePortDescriptor(
                idx, "eth" + idx, uplink, PortMediaKind.RJ45_COPPER, mbps, poe,
                DevicePortDescriptor.generateMac(devId, idx));
    }

    private static DevicePortDescriptor sfp(int idx, boolean uplink, long mbps, long devId) {
        return new DevicePortDescriptor(
                idx, "sfp" + idx, uplink, PortMediaKind.SFP_OPTICAL_OR_DAC, mbps, false,
                DevicePortDescriptor.generateMac(devId, idx));
    }

    private static ControlPlaneDevice makeSwitch(long id, String name, int col, int baseU, long poeBudget,
                                                 List<DevicePortDescriptor> ports) {
        return new ControlPlaneDevice(
                id, DeviceRole.SWITCH, name, "switch_test_24p", col, col, baseU,
                true, poeBudget, 0L, 100_000L, 0L, ports, 0, 0, 0);
    }

    private static ControlPlaneDevice makeRouter(long id, String name, int col, long l3Mbps,
                                                 int staticIpv4, List<DevicePortDescriptor> ports) {
        return new ControlPlaneDevice(
                id, DeviceRole.L3_ROUTER, name, "router_core_test", col, col, 60,
                true, 0L, 0L, 200_000L, l3Mbps, ports, staticIpv4, staticIpv4 == 0 ? 0 : 24, 0);
    }

    private static ControlPlaneDevice makeServer(long id, String name, int col, int baseU,
                                                 boolean powered, int staticIpv4,
                                                 List<DevicePortDescriptor> ports) {
        return new ControlPlaneDevice(
                id, DeviceRole.SERVER, name, "server_2u", col, col, baseU,
                powered, 0L, 0L, 100_000L, 0L, ports, staticIpv4, staticIpv4 == 0 ? 0 : 24, 0);
    }

    private static ControlPlaneDevice makeAp(long id, String name, int col, boolean powered,
                                             long poeDraw, List<DevicePortDescriptor> ports) {
        return new ControlPlaneDevice(
                id, DeviceRole.ACCESS_POINT, name, ApHardwareTier.WIFI7_10G.itemId(), col, col, 1,
                powered, 0L, poeDraw, 10_000L, 0L, ports, 0, 0, 0);
    }

    private static ControlPlaneDevice makeTerminal(long id, String name, boolean powered, long poeDraw,
                                                   List<DevicePortDescriptor> ports) {
        return new ControlPlaneDevice(
                id, DeviceRole.TERMINAL, name, "rack_terminal", -1, -1, -1,
                powered, 0L, poeDraw, 10_000L, 0L, ports, 0, 0, 0);
    }

    private static PhysicalPortLink link(long id, long devA, int portA, long devB, int portB,
                                         String cableId, long mbps, boolean poe, boolean intact) {
        return new PhysicalPortLink(
                id, new PortEndpoint(devA, portA), new PortEndpoint(devB, portB),
                cableId, mbps, poe, id * 31L, intact);
    }

    private static SubnetDefinition subnet(int id, String name, int vlan, String net, String gw,
                                           String dhcpStart, String dhcpEnd) {
        return new SubnetDefinition(
                id, name, vlan,
                Ipv4Cidr.parse(net), 24, Ipv4Cidr.parse(gw),
                true, Ipv4Cidr.parse(dhcpStart), Ipv4Cidr.parse(dhcpEnd));
    }

    private static CompiledIpLease leaseOf(CompiledControlPlaneSnapshot snap, long deviceId) {
        for (CompiledIpLease lease : snap.getIpLeases()) {
            if (lease.deviceNodeId() == deviceId) {
                return lease;
            }
        }
        return null;
    }

    private static void assertSequentialHops(RouteTraceResult trace) {
        assertFalse(trace.hops().isEmpty(), "Trace should contain at least one hop");
        for (int i = 0; i < trace.hops().size(); i++) {
            assertEquals(i, trace.hops().get(i).hopIndex(), "Hop indices must be sequential starting at 0");
        }
    }

    // -------------------------------------------------------------------------
    // 1. L1 port negotiation & media PoE rules
    // -------------------------------------------------------------------------

    @Test
    void l1NegotiationComputesMinimumSpeedAndCopperOnlyPoe() {
        DevicePortDescriptor copper10g = rj45(0, false, 10_000L, true, 1L);
        DevicePortDescriptor copper25g = rj45(1, false, 25_000L, true, 2L);
        DevicePortDescriptor copper1g = rj45(2, false, 1_000L, true, 3L);
        DevicePortDescriptor copperNoPoe = rj45(3, false, 10_000L, false, 4L);
        DevicePortDescriptor fiber100g = sfp(4, true, 100_000L, 5L);

        assertEquals(10_000L, PortNegotiator.negotiateMbps(copper10g, copper25g, CablePalette.CAT_7_25G.capacityMbps()));
        assertEquals(10_000L, PortNegotiator.negotiateMbps(copper25g, copper25g, CablePalette.CAT_6A_10G.capacityMbps()));
        assertEquals(1_000L, PortNegotiator.negotiateMbps(copper1g, copper25g, CablePalette.CAT_7_25G.capacityMbps()));
        assertEquals(0L, PortNegotiator.negotiateMbps(null, copper10g, 10_000L));
        assertEquals(0L, PortNegotiator.negotiateMbps(copper10g, copper25g, 0L));

        assertTrue(PortNegotiator.isCopperCable("cat_6a_10g"));
        assertTrue(PortNegotiator.isCopperCable("cat_7_25g"));
        assertTrue(PortNegotiator.isCopperCable(PortNegotiator.CABLE_RACK_PATCH_COPPER));
        assertFalse(PortNegotiator.isCopperCable("fiber_om4_100g"));
        assertFalse(PortNegotiator.isCopperCable("fiber_os2_100g"));
        assertFalse(PortNegotiator.isCopperCable("mpo_400g"));
        assertFalse(PortNegotiator.isCopperCable("dac_100g"));
        assertFalse(PortNegotiator.isCopperCable("power_cable_48v_dc"));

        assertTrue(PortNegotiator.canCarryPoe(copper10g, copper25g, "cat_6a_10g", true, true));
        assertFalse(PortNegotiator.canCarryPoe(copper10g, copper25g, "cat_6a_10g", true, false));
        assertFalse(PortNegotiator.canCarryPoe(copper10g, copperNoPoe, "cat_6a_10g", true, true));
        assertFalse(PortNegotiator.canCarryPoe(copper10g, copper25g, "fiber_om4_100g", true, true));
        assertFalse(PortNegotiator.canCarryPoe(copper10g, copper25g, "dac_100g", true, true));
        assertFalse(PortNegotiator.canCarryPoe(fiber100g, fiber100g, "cat_6a_10g", true, true));

        // Verify in compiled snapshot: fiber link never supplies PoE, and bandwidth clamps to min(1G, 10G, 25G).
        ControlPlaneDevice sw = makeSwitch(1, "sw-1", 0, 60, 100L, List.of(
                rj45(0, false, 10_000L, true, 1),
                rj45(1, false, 10_000L, true, 1),
                sfp(2, false, 10_000L, 1)));
        ControlPlaneDevice srvA = makeServer(10, "srv-a", 0, 1, true, 0, List.of(rj45(0, false, 1_000L, false, 10)));
        ControlPlaneDevice srvB = makeServer(11, "srv-b", 0, 2, true, 0, List.of(rj45(0, false, 10_000L, false, 11)));
        ControlPlaneDevice apFiber = makeAp(20, "ap-fiber", 0, false, 20L, List.of(sfp(0, false, 10_000L, 20)));

        ControlPlaneInput input = ControlPlaneInput.builder()
                .addDevice(sw).addDevice(srvA).addDevice(srvB).addDevice(apFiber)
                .addLink(link(1, 1, 0, 10, 0, "cat_6a_10g", 10_000L, false, true))
                .addLink(link(2, 1, 1, 11, 0, "cat_6a_10g", 10_000L, false, true))
                .addLink(link(3, 1, 2, 20, 0, "fiber_om4_100g", 10_000L, false, true))
                .build();
        CompiledControlPlaneSnapshot snap = NetworkControlPlaneCompiler.compile(input);

        assertEquals(1_000L, snap.getEffectiveTransferMbps(10, 11));
        assertFalse(snap.isDevicePoePowered(20));
        assertFalse(snap.isDeviceOnline(20));
    }

    // -------------------------------------------------------------------------
    // 2. Broken L1 physical media -> L1_CABLE_BROKEN
    // -------------------------------------------------------------------------

    @Test
    void brokenPhysicalMediaReportsL1CableBroken() {
        ControlPlaneDevice sw = makeSwitch(1, "sw-1", 0, 60, 0L, List.of(
                rj45(0, false, 10_000L, false, 1),
                rj45(1, false, 10_000L, false, 1)));
        ControlPlaneDevice srvA = makeServer(10, "srv-a", 0, 1, true, 0, List.of(rj45(0, false, 10_000L, false, 10)));
        ControlPlaneDevice srvB = makeServer(11, "srv-b", 0, 2, true, 0, List.of(rj45(0, false, 10_000L, false, 11)));

        ControlPlaneInput input = ControlPlaneInput.builder()
                .addDevice(sw).addDevice(srvA).addDevice(srvB)
                .addLink(link(1, 1, 0, 10, 0, "cat_6a_10g", 10_000L, false, false))
                .addLink(link(2, 1, 1, 11, 0, "cat_6a_10g", 10_000L, false, true))
                .build();
        CompiledControlPlaneSnapshot snap = NetworkControlPlaneCompiler.compile(input);

        assertEquals(PortOperationalStatus.L1_CABLE_BROKEN, snap.getPortStatus(1, 0));
        assertEquals(PortOperationalStatus.L1_CABLE_BROKEN, snap.getPortStatus(10, 0));
        assertEquals(PortOperationalStatus.UP, snap.getPortStatus(1, 1));
        assertEquals(CompiledControlPlaneSnapshot.REACH_UNREACHABLE, snap.getReachabilityKind(10, 11));
        assertFalse(snap.canReachStorage(10, 11, RoutePermissions.VIEW_STOCK, 0));
        assertEquals(0L, snap.getEffectiveTransferMbps(10, 11));

        RouteTraceResult trace = snap.traceRoute(10, 11, RoutePermissions.VIEW_STOCK, 0, null);
        assertFalse(trace.reachable());
        assertEquals(RouteDiagnosticCode.L1_CABLE_BROKEN, trace.finalCode());
        assertSequentialHops(trace);
    }

    // -------------------------------------------------------------------------
    // 3. Access/Trunk 802.1Q VLAN isolation & missing VLAN on trunk
    // -------------------------------------------------------------------------

    @Test
    void vlanIsolationAndMissingVlanOnTrunk() {
        ControlPlaneDevice sw1 = makeSwitch(1, "sw-1", 0, 60, 0L, List.of(
                rj45(0, false, 10_000L, false, 1),
                rj45(1, false, 10_000L, false, 1),
                sfp(2, true, 10_000L, 1)));
        ControlPlaneDevice sw2 = makeSwitch(2, "sw-2", 1, 60, 0L, List.of(
                rj45(0, false, 10_000L, false, 2),
                rj45(1, false, 10_000L, false, 2),
                sfp(2, true, 10_000L, 2)));
        ControlPlaneDevice srv10A = makeServer(10, "srv-v10-a", 0, 1, true, 0, List.of(rj45(0, false, 10_000L, false, 10)));
        ControlPlaneDevice srv20A = makeServer(11, "srv-v20-a", 0, 2, true, 0, List.of(rj45(0, false, 10_000L, false, 11)));
        ControlPlaneDevice srv10B = makeServer(20, "srv-v10-b", 1, 1, true, 0, List.of(rj45(0, false, 10_000L, false, 20)));
        ControlPlaneDevice srv20B = makeServer(21, "srv-v20-b", 1, 2, true, 0, List.of(rj45(0, false, 10_000L, false, 21)));

        long[] onlyVlan10 = VlanBitset.singleVlan(10);
        ControlPlaneInput input = ControlPlaneInput.builder()
                .addDevice(sw1).addDevice(sw2)
                .addDevice(srv10A).addDevice(srv20A).addDevice(srv10B).addDevice(srv20B)
                .putSwitchPortConfig(new PortEndpoint(1, 0), SwitchPortConfig.defaultAccess(0, 10, false))
                .putSwitchPortConfig(new PortEndpoint(1, 1), SwitchPortConfig.defaultAccess(1, 20, false))
                .putSwitchPortConfig(new PortEndpoint(1, 2), SwitchPortConfig.defaultTrunk(2, 1, false, onlyVlan10))
                .putSwitchPortConfig(new PortEndpoint(2, 0), SwitchPortConfig.defaultAccess(0, 10, false))
                .putSwitchPortConfig(new PortEndpoint(2, 1), SwitchPortConfig.defaultAccess(1, 20, false))
                .putSwitchPortConfig(new PortEndpoint(2, 2), SwitchPortConfig.defaultTrunk(2, 1, false, onlyVlan10))
                .addLink(link(1, 1, 0, 10, 0, "cat_6a_10g", 10_000L, false, true))
                .addLink(link(2, 1, 1, 11, 0, "cat_6a_10g", 10_000L, false, true))
                .addLink(link(3, 2, 0, 20, 0, "cat_6a_10g", 10_000L, false, true))
                .addLink(link(4, 2, 1, 21, 0, "cat_6a_10g", 10_000L, false, true))
                .addLink(link(5, 1, 2, 2, 2, "fiber_om4_100g", 10_000L, false, true))
                .build();
        CompiledControlPlaneSnapshot snap = NetworkControlPlaneCompiler.compile(input);

        // Same VLAN 10 across trunk works.
        assertEquals(CompiledControlPlaneSnapshot.REACH_LOCAL, snap.getReachabilityKind(10, 20));
        assertTrue(snap.canReachStorage(10, 20, RoutePermissions.ALL, 0));
        assertEquals(RouteDiagnosticCode.OK_L2_LOCAL,
                snap.traceRoute(10, 20, RoutePermissions.VIEW_STOCK, 0, null).finalCode());

        // Cross-VLAN isolated without router.
        assertEquals(CompiledControlPlaneSnapshot.REACH_UNREACHABLE, snap.getReachabilityKind(10, 11));
        assertFalse(snap.canReachStorage(10, 11, RoutePermissions.VIEW_STOCK, 0));

        // Same VLAN 20 blocked because trunk prunes VLAN 20.
        assertEquals(CompiledControlPlaneSnapshot.REACH_UNREACHABLE, snap.getReachabilityKind(11, 21));
        RouteTraceResult prunedTrace = snap.traceRoute(11, 21, RoutePermissions.VIEW_STOCK, 0, null);
        assertFalse(prunedTrace.reachable());
        assertEquals(RouteDiagnosticCode.VLAN_NOT_ON_TRUNK, prunedTrace.finalCode());
        assertSequentialHops(prunedTrace);
    }

    // -------------------------------------------------------------------------
    // 4. Native VLAN mismatch on connected trunks
    // -------------------------------------------------------------------------

    @Test
    void nativeVlanMismatchIsDetectedAndBlocksTrunk() {
        ControlPlaneDevice sw1 = makeSwitch(1, "sw-1", 0, 60, 0L, List.of(
                rj45(0, false, 10_000L, false, 1),
                sfp(1, true, 10_000L, 1)));
        ControlPlaneDevice sw2 = makeSwitch(2, "sw-2", 1, 60, 0L, List.of(
                rj45(0, false, 10_000L, false, 2),
                sfp(1, true, 10_000L, 2)));
        ControlPlaneDevice srvA = makeServer(10, "srv-a", 0, 1, true, 0, List.of(rj45(0, false, 10_000L, false, 10)));
        ControlPlaneDevice srvB = makeServer(20, "srv-b", 1, 1, true, 0, List.of(rj45(0, false, 10_000L, false, 20)));

        ControlPlaneInput input = ControlPlaneInput.builder()
                .addDevice(sw1).addDevice(sw2).addDevice(srvA).addDevice(srvB)
                .putSwitchPortConfig(new PortEndpoint(1, 0), SwitchPortConfig.defaultAccess(0, 10, false))
                .putSwitchPortConfig(new PortEndpoint(2, 0), SwitchPortConfig.defaultAccess(0, 10, false))
                .putSwitchPortConfig(new PortEndpoint(1, 1), SwitchPortConfig.defaultTrunk(1, 1, true, null))
                .putSwitchPortConfig(new PortEndpoint(2, 1), SwitchPortConfig.defaultTrunk(1, 99, true, null))
                .addLink(link(1, 1, 0, 10, 0, "cat_6a_10g", 10_000L, false, true))
                .addLink(link(2, 2, 0, 20, 0, "cat_6a_10g", 10_000L, false, true))
                .addLink(link(3, 1, 1, 2, 1, "fiber_om4_100g", 10_000L, false, true))
                .build();
        CompiledControlPlaneSnapshot snap = NetworkControlPlaneCompiler.compile(input);

        assertEquals(1, snap.getNativeVlanMismatchLinks().size());
        assertEquals(3L, snap.getNativeVlanMismatchLinks().get(0).linkId());
        assertEquals(CompiledControlPlaneSnapshot.REACH_UNREACHABLE, snap.getReachabilityKind(10, 20));

        RouteTraceResult trace = snap.traceRoute(10, 20, RoutePermissions.VIEW_STOCK, 0, null);
        assertFalse(trace.reachable());
        assertEquals(RouteDiagnosticCode.NATIVE_VLAN_MISMATCH, trace.finalCode());
        assertSequentialHops(trace);
    }

    // -------------------------------------------------------------------------
    // 5. IEEE 802.1D/RSTP loop blocking + automatic failover
    // -------------------------------------------------------------------------

    @Test
    void stpBlocksRedundantRingLinkAndFailsOverWhenActiveLinkBreaks() {
        ControlPlaneDevice sw1 = makeSwitch(1, "sw-root", 0, 60, 0L, List.of(
                sfp(0, true, 10_000L, 1), sfp(1, true, 10_000L, 1)));
        ControlPlaneDevice sw2 = makeSwitch(2, "sw-left", 1, 60, 0L, List.of(
                sfp(0, true, 10_000L, 2), sfp(1, true, 10_000L, 2), rj45(2, false, 10_000L, false, 2)));
        ControlPlaneDevice sw3 = makeSwitch(3, "sw-right", 2, 60, 0L, List.of(
                sfp(0, true, 10_000L, 3), sfp(1, true, 10_000L, 3), rj45(2, false, 10_000L, false, 3)));
        ControlPlaneDevice srv2 = makeServer(20, "srv-2", 1, 1, true, 0, List.of(rj45(0, false, 10_000L, false, 20)));
        ControlPlaneDevice srv3 = makeServer(30, "srv-3", 2, 1, true, 0, List.of(rj45(0, false, 10_000L, false, 30)));

        PhysicalPortLink l12 = link(1, 1, 0, 2, 0, "fiber_om4_100g", 10_000L, false, true);
        PhysicalPortLink l13 = link(2, 1, 1, 3, 0, "fiber_om4_100g", 10_000L, false, true);
        PhysicalPortLink l23 = link(3, 2, 1, 3, 1, "fiber_om4_100g", 10_000L, false, true);
        PhysicalPortLink s2 = link(4, 2, 2, 20, 0, "cat_6a_10g", 10_000L, false, true);
        PhysicalPortLink s3 = link(5, 3, 2, 30, 0, "cat_6a_10g", 10_000L, false, true);

        SpanningTreeLoopResolver.Resolution res = SpanningTreeLoopResolver.resolve(
                List.of(sw1, sw2, sw3), List.of(l12, l13, l23), java.util.Map.of());
        assertEquals(1L, res.rootBridgeBySwitchId().get(1L));
        assertEquals(1L, res.rootBridgeBySwitchId().get(2L));
        assertEquals(1L, res.rootBridgeBySwitchId().get(3L));
        assertEquals(Set.of(3L), res.blockedLinkIds());
        assertEquals(Set.of(1L, 2L), res.forwardingLinkIds());

        CompiledControlPlaneSnapshot healthy = NetworkControlPlaneCompiler.compile(
                ControlPlaneInput.builder()
                        .addDevice(sw1).addDevice(sw2).addDevice(sw3).addDevice(srv2).addDevice(srv3)
                        .addLink(l12).addLink(l13).addLink(l23).addLink(s2).addLink(s3)
                        .build());

        assertEquals(PortOperationalStatus.STP_ALTERNATE_BLOCKING, healthy.getPortStatus(2, 1));
        assertEquals(PortOperationalStatus.STP_ALTERNATE_BLOCKING, healthy.getPortStatus(3, 1));
        assertEquals(PortOperationalStatus.UP, healthy.getPortStatus(1, 0));
        assertEquals(PortOperationalStatus.UP, healthy.getPortStatus(1, 1));
        assertEquals(CompiledControlPlaneSnapshot.REACH_LOCAL, healthy.getReachabilityKind(20, 30));

        // Failover: break link 1-2; link 2-3 must promote to UP and keep srv2 <-> srv3 reachable.
        PhysicalPortLink l12Broken = link(1, 1, 0, 2, 0, "fiber_om4_100g", 10_000L, false, false);
        CompiledControlPlaneSnapshot failedOver = NetworkControlPlaneCompiler.compile(
                ControlPlaneInput.builder()
                        .addDevice(sw1).addDevice(sw2).addDevice(sw3).addDevice(srv2).addDevice(srv3)
                        .addLink(l12Broken).addLink(l13).addLink(l23).addLink(s2).addLink(s3)
                        .build());

        assertEquals(PortOperationalStatus.L1_CABLE_BROKEN, failedOver.getPortStatus(1, 0));
        assertEquals(PortOperationalStatus.UP, failedOver.getPortStatus(2, 1));
        assertEquals(PortOperationalStatus.UP, failedOver.getPortStatus(3, 1));
        assertEquals(CompiledControlPlaneSnapshot.REACH_LOCAL, failedOver.getReachabilityKind(20, 30));
        assertEquals(RouteDiagnosticCode.OK_L2_LOCAL,
                failedOver.traceRoute(20, 30, RoutePermissions.VIEW_STOCK, 0, null).finalCode());
    }

    // -------------------------------------------------------------------------
    // 6. 802.3ad LACP/LAG aggregation vs mismatch -> LACP_SUSPENDED
    // -------------------------------------------------------------------------

    @Test
    void lacpAggregatesCompatibleMembersAndSuspendsMismatchedMember() {
        ControlPlaneDevice sw1 = makeSwitch(1, "sw-1", 0, 60, 0L, List.of(
                sfp(0, true, 10_000L, 1),
                sfp(1, true, 10_000L, 1),
                sfp(2, true, 10_000L, 1)));
        ControlPlaneDevice sw2 = makeSwitch(2, "sw-2", 1, 60, 0L, List.of(
                sfp(0, true, 10_000L, 2),
                sfp(1, true, 10_000L, 2),
                sfp(2, true, 1_000L, 2)));

        long[] vlans = VlanBitset.ofVlans(10, 20);
        SwitchPortConfig lagTrunk0 = new SwitchPortConfig(0, true, SwitchPortMode.TRUNK, 1, vlans, 1, false);
        SwitchPortConfig lagTrunk1 = new SwitchPortConfig(1, true, SwitchPortMode.TRUNK, 1, vlans, 1, false);
        SwitchPortConfig lagTrunk2 = new SwitchPortConfig(2, true, SwitchPortMode.TRUNK, 1, vlans, 1, false);

        CompiledControlPlaneSnapshot snap = NetworkControlPlaneCompiler.compile(
                ControlPlaneInput.builder()
                        .addDevice(sw1).addDevice(sw2)
                        .putSwitchPortConfig(new PortEndpoint(1, 0), lagTrunk0)
                        .putSwitchPortConfig(new PortEndpoint(2, 0), lagTrunk0)
                        .putSwitchPortConfig(new PortEndpoint(1, 1), lagTrunk1)
                        .putSwitchPortConfig(new PortEndpoint(2, 1), lagTrunk1)
                        .putSwitchPortConfig(new PortEndpoint(1, 2), lagTrunk2)
                        .putSwitchPortConfig(new PortEndpoint(2, 2), lagTrunk2)
                        .addLink(link(1, 1, 0, 2, 0, "fiber_om4_100g", 10_000L, false, true))
                        .addLink(link(2, 1, 1, 2, 1, "fiber_om4_100g", 10_000L, false, true))
                        // Speed mismatch (1 Gbps vs 10 Gbps anchor) inside LAG 1.
                        .addLink(link(3, 1, 2, 2, 2, "fiber_om4_100g", 1_000L, false, true))
                        .build());

        assertEquals(PortOperationalStatus.UP, snap.getPortStatus(1, 0));
        assertEquals(PortOperationalStatus.UP, snap.getPortStatus(1, 1));
        assertEquals(PortOperationalStatus.LACP_SUSPENDED, snap.getPortStatus(1, 2));
        assertEquals(PortOperationalStatus.LACP_SUSPENDED, snap.getPortStatus(2, 2));
        // Compatible LAG bundle is united under STP and never split.
        assertEquals(2, snap.getActiveLinks().size());

        // Also verify cross-peer mismatched LAG group IDs suspend the link.
        CompiledControlPlaneSnapshot mismatchGroup = NetworkControlPlaneCompiler.compile(
                ControlPlaneInput.builder()
                        .addDevice(sw1).addDevice(sw2)
                        .putSwitchPortConfig(new PortEndpoint(1, 0), new SwitchPortConfig(0, true, SwitchPortMode.TRUNK, 1, vlans, 1, false))
                        .putSwitchPortConfig(new PortEndpoint(2, 0), new SwitchPortConfig(0, true, SwitchPortMode.TRUNK, 1, vlans, 2, false))
                        .addLink(link(1, 1, 0, 2, 0, "fiber_om4_100g", 10_000L, false, true))
                        .build());
        assertEquals(PortOperationalStatus.LACP_SUSPENDED, mismatchGroup.getPortStatus(1, 0));
        assertEquals(PortOperationalStatus.LACP_SUSPENDED, mismatchGroup.getPortStatus(2, 0));
    }

    // -------------------------------------------------------------------------
    // 7. PoE power budgeting & priority port shedding
    // -------------------------------------------------------------------------

    @Test
    void poeBudgetPowersLowIndexPortsAndShedsExcess() {
        ControlPlaneDevice sw = makeSwitch(1, "sw-poe", 0, 60, 30L, List.of(
                rj45(0, false, 10_000L, true, 1),
                rj45(1, false, 10_000L, true, 1),
                rj45(2, false, 10_000L, true, 1),
                rj45(3, false, 10_000L, true, 1)));
        ControlPlaneDevice ap1 = makeAp(10, "ap-1", 0, false, 12L, List.of(rj45(0, false, 10_000L, true, 10)));
        ControlPlaneDevice term = makeTerminal(11, "term-1", false, 15L, List.of(rj45(0, false, 1_000L, true, 11)));
        ControlPlaneDevice ap2 = makeAp(12, "ap-2", 0, false, 12L, List.of(rj45(0, false, 10_000L, true, 12)));
        ControlPlaneDevice srv = makeServer(20, "srv", 0, 1, true, 0, List.of(rj45(0, false, 10_000L, false, 20)));

        CompiledControlPlaneSnapshot snap = NetworkControlPlaneCompiler.compile(
                ControlPlaneInput.builder()
                        .addDevice(sw).addDevice(ap1).addDevice(term).addDevice(ap2).addDevice(srv)
                        .addLink(link(1, 1, 0, 10, 0, "cat_6a_10g", 10_000L, true, true))
                        .addLink(link(2, 1, 1, 11, 0, "cat_6a_10g", 1_000L, true, true))
                        .addLink(link(3, 1, 2, 12, 0, "cat_6a_10g", 10_000L, true, true))
                        .addLink(link(4, 1, 3, 20, 0, "cat_6a_10g", 10_000L, false, true))
                        .build());

        assertEquals(27L, snap.getPoeUsedFe(1));
        assertTrue(snap.isDevicePoePowered(10));
        assertTrue(snap.isDeviceOnline(10));
        assertTrue(snap.isDevicePoePowered(11));
        assertTrue(snap.isDeviceOnline(11));
        assertFalse(snap.isDevicePoePowered(12));
        assertFalse(snap.isDeviceOnline(12));
        assertEquals(PortOperationalStatus.POE_BUDGET_EXCEEDED, snap.getPortStatus(1, 2));
        assertEquals(PortOperationalStatus.POE_BUDGET_EXCEEDED, snap.getPortStatus(12, 0));

        RouteTraceResult shedTrace = snap.traceRoute(12, 20, RoutePermissions.VIEW_STOCK, 0, null);
        assertFalse(shedTrace.reachable());
        assertEquals(RouteDiagnosticCode.POE_BUDGET_EXCEEDED, shedTrace.finalCode());
        assertSequentialHops(shedTrace);
    }

    // -------------------------------------------------------------------------
    // 8. DHCP, Static IP, duplicate/gateway conflict -> IP_CONFLICT
    // -------------------------------------------------------------------------

    @Test
    void dhcpStaticAndIpConflictIsolation() {
        ControlPlaneDevice sw = makeSwitch(1, "sw-1", 0, 60, 0L, List.of(
                rj45(0, false, 10_000L, false, 1),
                rj45(1, false, 10_000L, false, 1),
                rj45(2, false, 10_000L, false, 1),
                rj45(3, false, 10_000L, false, 1),
                rj45(4, false, 10_000L, false, 1),
                rj45(5, false, 10_000L, false, 1),
                rj45(6, false, 10_000L, false, 1),
                sfp(7, true, 10_000L, 1)));
        ControlPlaneDevice r1 = makeRouter(2, "r-core", 0, 100_000L, Ipv4Cidr.parse("10.10.0.1"),
                List.of(sfp(0, true, 10_000L, 2)));
        ControlPlaneDevice dhcp1 = makeServer(10, "dhcp-1", 0, 1, true, 0, List.of(rj45(0, false, 10_000L, false, 10)));
        ControlPlaneDevice dhcp2 = makeServer(11, "dhcp-2", 0, 2, true, 0, List.of(rj45(0, false, 10_000L, false, 11)));
        ControlPlaneDevice statOk = makeServer(12, "static-ok", 0, 3, true, Ipv4Cidr.parse("10.10.0.50"), List.of(rj45(0, false, 10_000L, false, 12)));
        ControlPlaneDevice dupA = makeServer(13, "dup-a", 0, 4, true, Ipv4Cidr.parse("10.10.0.60"), List.of(rj45(0, false, 10_000L, false, 13)));
        ControlPlaneDevice dupB = makeServer(14, "dup-b", 0, 5, true, Ipv4Cidr.parse("10.10.0.60"), List.of(rj45(0, false, 10_000L, false, 14)));
        ControlPlaneDevice gwClash = makeServer(15, "gw-clash", 0, 6, true, Ipv4Cidr.parse("10.10.0.1"), List.of(rj45(0, false, 10_000L, false, 15)));
        ControlPlaneDevice dstV20 = makeServer(20, "dst-v20", 0, 7, true, 0, List.of(rj45(0, false, 10_000L, false, 20)));

        SubnetDefinition s10 = subnet(1, "VLAN10", 10, "10.10.0.0", "10.10.0.1", "10.10.0.100", "10.10.0.110");
        SubnetDefinition s20 = subnet(2, "VLAN20", 20, "10.20.0.0", "10.20.0.1", "10.20.0.100", "10.20.0.110");

        ControlPlaneInput.Builder b = ControlPlaneInput.builder()
                .addDevice(sw).addDevice(r1)
                .addDevice(dhcp1).addDevice(dhcp2).addDevice(statOk).addDevice(dupA).addDevice(dupB).addDevice(gwClash).addDevice(dstV20)
                .addSubnet(s10).addSubnet(s20)
                .addRouterInterface(new RouterInterfaceBinding(2, 0, 10, 1, true))
                .addRouterInterface(new RouterInterfaceBinding(2, 0, 20, 2, true))
                .putSwitchPortConfig(new PortEndpoint(1, 6), SwitchPortConfig.defaultAccess(6, 20, false))
                .putSwitchPortConfig(new PortEndpoint(1, 7), SwitchPortConfig.defaultTrunk(7, 1, true, null))
                .addRouterAclRule(2, new RouterAclRule(1, 10, true, 10, 20, RoutePermissions.ALL, AclFilterMode.ALLOW_ALL, List.of(), 0L));
        for (int i = 0; i < 6; i++) {
            b.putSwitchPortConfig(new PortEndpoint(1, i), SwitchPortConfig.defaultAccess(i, 10, false));
        }
        b.addLink(link(1, 1, 0, 10, 0, "cat_6a_10g", 10_000L, false, true))
                .addLink(link(2, 1, 1, 11, 0, "cat_6a_10g", 10_000L, false, true))
                .addLink(link(3, 1, 2, 12, 0, "cat_6a_10g", 10_000L, false, true))
                .addLink(link(4, 1, 3, 13, 0, "cat_6a_10g", 10_000L, false, true))
                .addLink(link(5, 1, 4, 14, 0, "cat_6a_10g", 10_000L, false, true))
                .addLink(link(6, 1, 5, 15, 0, "cat_6a_10g", 10_000L, false, true))
                .addLink(link(7, 1, 6, 20, 0, "cat_6a_10g", 10_000L, false, true))
                .addLink(link(8, 1, 7, 2, 0, "fiber_om4_100g", 10_000L, false, true));

        CompiledControlPlaneSnapshot snap = NetworkControlPlaneCompiler.compile(b.build());

        assertEquals(IpLeaseState.DHCP_ACTIVE, leaseOf(snap, 10).state());
        assertEquals(Ipv4Cidr.parse("10.10.0.100"), snap.getEndpointIpv4(10));
        assertEquals(IpLeaseState.DHCP_ACTIVE, leaseOf(snap, 11).state());
        assertEquals(Ipv4Cidr.parse("10.10.0.101"), snap.getEndpointIpv4(11));
        assertEquals(IpLeaseState.STATIC_ACTIVE, leaseOf(snap, 12).state());
        assertEquals(Ipv4Cidr.parse("10.10.0.50"), snap.getEndpointIpv4(12));
        assertEquals(IpLeaseState.IP_CONFLICT, leaseOf(snap, 13).state());
        assertEquals(IpLeaseState.IP_CONFLICT, leaseOf(snap, 14).state());
        assertEquals(IpLeaseState.IP_CONFLICT, leaseOf(snap, 15).state());

        // Healthy endpoint routes fine; conflicted endpoints are isolated from L3.
        assertTrue(snap.canReachStorage(10, 20, RoutePermissions.VIEW_STOCK, 0));
        assertFalse(snap.canReachStorage(13, 20, RoutePermissions.VIEW_STOCK, 0));
        assertFalse(snap.canReachStorage(15, 20, RoutePermissions.VIEW_STOCK, 0));
        assertEquals(CompiledControlPlaneSnapshot.REACH_UNREACHABLE, snap.getReachabilityKind(13, 20));
        assertEquals(RouteDiagnosticCode.IP_CONFLICT,
                snap.traceRoute(13, 20, RoutePermissions.VIEW_STOCK, 0, null).finalCode());
        assertEquals(RouteDiagnosticCode.IP_CONFLICT,
                snap.traceRoute(15, 20, RoutePermissions.VIEW_STOCK, 0, null).finalCode());
    }

    // -------------------------------------------------------------------------
    // 9. Multi-router StaticRouteEntry forwarding + TTL=8 loop guard
    // -------------------------------------------------------------------------

    @Test
    void multiRouterStaticRoutesForwardAndDetectTtlLoop() {
        ControlPlaneDevice swA = makeSwitch(1, "sw-a", 0, 60, 0L, List.of(
                rj45(0, false, 10_000L, false, 1),
                sfp(1, true, 10_000L, 1)));
        ControlPlaneDevice swB = makeSwitch(2, "sw-b", 1, 60, 0L, List.of(
                rj45(0, false, 10_000L, false, 2),
                sfp(1, true, 10_000L, 2)));
        ControlPlaneDevice swC = makeSwitch(3, "sw-c", 2, 60, 0L, List.of(
                rj45(0, false, 10_000L, false, 3),
                sfp(1, true, 10_000L, 3)));
        ControlPlaneDevice r1 = makeRouter(101, "r-1", 0, 50_000L, Ipv4Cidr.parse("10.99.0.1"),
                List.of(sfp(0, true, 10_000L, 101), sfp(1, true, 10_000L, 101)));
        ControlPlaneDevice r2 = makeRouter(102, "r-2", 1, 40_000L, Ipv4Cidr.parse("10.99.0.2"),
                List.of(sfp(0, true, 10_000L, 102), sfp(1, true, 10_000L, 102)));
        ControlPlaneDevice r3 = makeRouter(103, "r-3", 2, 40_000L, Ipv4Cidr.parse("10.99.0.3"),
                List.of(sfp(0, true, 10_000L, 103)));

        ControlPlaneDevice srv10 = makeServer(10, "srv-10", 0, 1, true, 0, List.of(rj45(0, false, 10_000L, false, 10)));
        ControlPlaneDevice srv20 = makeServer(20, "srv-20", 1, 1, true, 0, List.of(rj45(0, false, 10_000L, false, 20)));
        ControlPlaneDevice srv30 = makeServer(30, "srv-30", 2, 1, true, 0, List.of(rj45(0, false, 10_000L, false, 30)));

        SubnetDefinition s10 = subnet(1, "V10", 10, "10.10.0.0", "10.10.0.1", "10.10.0.100", "10.10.0.120");
        SubnetDefinition s20 = subnet(2, "V20", 20, "10.20.0.0", "10.20.0.1", "10.20.0.100", "10.20.0.120");
        SubnetDefinition s30 = subnet(3, "V30", 30, "10.30.0.0", "10.30.0.1", "10.30.0.100", "10.30.0.120");
        SubnetDefinition sTransit = subnet(99, "TRANSIT", 99, "10.99.0.0", "10.99.0.254", "10.99.0.100", "10.99.0.120");

        CompiledControlPlaneSnapshot snap = NetworkControlPlaneCompiler.compile(
                ControlPlaneInput.builder()
                        .addDevice(swA).addDevice(swB).addDevice(swC)
                        .addDevice(r1).addDevice(r2).addDevice(r3)
                        .addDevice(srv10).addDevice(srv20).addDevice(srv30)
                        .addSubnet(s10).addSubnet(s20).addSubnet(s30).addSubnet(sTransit)
                        .putSwitchPortConfig(new PortEndpoint(1, 0), SwitchPortConfig.defaultAccess(0, 10, false))
                        .putSwitchPortConfig(new PortEndpoint(1, 1), SwitchPortConfig.defaultTrunk(1, 1, true, null))
                        .putSwitchPortConfig(new PortEndpoint(2, 0), SwitchPortConfig.defaultAccess(0, 20, false))
                        .putSwitchPortConfig(new PortEndpoint(2, 1), SwitchPortConfig.defaultTrunk(1, 1, true, null))
                        .putSwitchPortConfig(new PortEndpoint(3, 0), SwitchPortConfig.defaultAccess(0, 30, false))
                        .putSwitchPortConfig(new PortEndpoint(3, 1), SwitchPortConfig.defaultTrunk(1, 1, true, null))
                        .addRouterInterface(new RouterInterfaceBinding(101, 0, 10, 1, true))
                        .addRouterInterface(new RouterInterfaceBinding(101, 1, 99, 99, false))
                        .addRouterInterface(new RouterInterfaceBinding(102, 0, 20, 2, true))
                        .addRouterInterface(new RouterInterfaceBinding(102, 1, 99, 99, false))
                        .addRouterInterface(new RouterInterfaceBinding(103, 0, 30, 3, true))
                        // Valid static route R1 -> R2 for VLAN 20.
                        .addStaticRoute(new StaticRouteEntry(1, 101, Ipv4Cidr.parse("10.20.0.0"), 24,
                                Ipv4Cidr.parse("10.99.0.2"), 10, true))
                        // Intentional routing loop R1 <-> R2 for VLAN 30.
                        .addStaticRoute(new StaticRouteEntry(2, 101, Ipv4Cidr.parse("10.30.0.0"), 24,
                                Ipv4Cidr.parse("10.99.0.2"), 10, true))
                        .addStaticRoute(new StaticRouteEntry(3, 102, Ipv4Cidr.parse("10.30.0.0"), 24,
                                Ipv4Cidr.parse("10.99.0.1"), 10, true))
                        .addRouterAclRule(101, new RouterAclRule(1, 10, true, 10, 20, RoutePermissions.ALL, AclFilterMode.ALLOW_ALL, List.of(), 0L))
                        .addRouterAclRule(102, new RouterAclRule(2, 10, true, 10, 20, RoutePermissions.ALL, AclFilterMode.ALLOW_ALL, List.of(), 0L))
                        .addLink(link(1, 1, 0, 10, 0, "cat_6a_10g", 10_000L, false, true))
                        .addLink(link(2, 1, 1, 101, 0, "fiber_om4_100g", 10_000L, false, true))
                        .addLink(link(3, 2, 0, 20, 0, "cat_6a_10g", 10_000L, false, true))
                        .addLink(link(4, 2, 1, 102, 0, "fiber_om4_100g", 10_000L, false, true))
                        .addLink(link(5, 101, 1, 102, 1, "fiber_om4_100g", 10_000L, false, true))
                        .addLink(link(6, 3, 0, 30, 0, "cat_6a_10g", 10_000L, false, true))
                        .addLink(link(7, 3, 1, 103, 0, "fiber_om4_100g", 10_000L, false, true))
                        .build());

        assertTrue(snap.canReachStorage(10, 20, RoutePermissions.VIEW_STOCK, 0));
        assertEquals(CompiledControlPlaneSnapshot.REACH_ROUTED, snap.getReachabilityKind(10, 20));
        RouteTraceResult okTrace = snap.traceRoute(10, 20, RoutePermissions.ITEM_PULL, 0, null);
        assertTrue(okTrace.reachable());
        assertEquals(RouteDiagnosticCode.OK_L3_ROUTED, okTrace.finalCode());
        assertTrue(okTrace.hops().stream().anyMatch(h -> h.deviceNodeId() == 101L));
        assertTrue(okTrace.hops().stream().anyMatch(h -> h.deviceNodeId() == 102L));
        assertSequentialHops(okTrace);

        RouteTraceResult loopTrace = snap.traceRoute(10, 30, RoutePermissions.VIEW_STOCK, 0, null);
        assertFalse(loopTrace.reachable());
        assertEquals(RouteDiagnosticCode.TTL_EXCEEDED, loopTrace.finalCode());
        assertTrue(loopTrace.hops().stream().anyMatch(h -> h.code() == RouteDiagnosticCode.TTL_EXCEEDED));
        assertSequentialHops(loopTrace);
    }

    // -------------------------------------------------------------------------
    // 10. L3 inter-subnet Default-Deny + ACL rule allowlist & bandwidth cap
    // -------------------------------------------------------------------------

    @Test
    void l3DefaultDenyAndAclRulePermissionsAndBandwidthCap() {
        ControlPlaneDevice sw = makeSwitch(1, "sw-1", 0, 60, 0L, List.of(
                rj45(0, false, 10_000L, false, 1),
                rj45(1, false, 10_000L, false, 1),
                sfp(2, true, 10_000L, 1)));
        ControlPlaneDevice router = makeRouter(2, "r-1", 0, 100_000L, 0, List.of(sfp(0, true, 10_000L, 2)));
        ControlPlaneDevice src = makeServer(10, "src", 0, 1, true, 0, List.of(rj45(0, false, 10_000L, false, 10)));
        ControlPlaneDevice dst = makeServer(20, "dst", 0, 2, true, 0, List.of(rj45(0, false, 10_000L, false, 20)));

        SubnetDefinition s10 = subnet(1, "V10", 10, "10.10.0.0", "10.10.0.1", "10.10.0.100", "10.10.0.110");
        SubnetDefinition s20 = subnet(2, "V20", 20, "10.20.0.0", "10.20.0.1", "10.20.0.100", "10.20.0.110");

        ControlPlaneInput.Builder base = ControlPlaneInput.builder()
                .addDevice(sw).addDevice(router).addDevice(src).addDevice(dst)
                .addSubnet(s10).addSubnet(s20)
                .putSwitchPortConfig(new PortEndpoint(1, 0), SwitchPortConfig.defaultAccess(0, 10, false))
                .putSwitchPortConfig(new PortEndpoint(1, 1), SwitchPortConfig.defaultAccess(1, 20, false))
                .putSwitchPortConfig(new PortEndpoint(1, 2), SwitchPortConfig.defaultTrunk(2, 1, true, null))
                .addRouterInterface(new RouterInterfaceBinding(2, 0, 10, 1, true))
                .addRouterInterface(new RouterInterfaceBinding(2, 0, 20, 2, true))
                .addLink(link(1, 1, 0, 10, 0, "cat_6a_10g", 10_000L, false, true))
                .addLink(link(2, 1, 1, 20, 0, "cat_6a_10g", 10_000L, false, true))
                .addLink(link(3, 1, 2, 2, 0, "fiber_om4_100g", 10_000L, false, true));

        // Default-Deny without rules.
        CompiledControlPlaneSnapshot denied = NetworkControlPlaneCompiler.compile(base.build());
        assertFalse(denied.canReachStorage(10, 20, RoutePermissions.VIEW_STOCK, 0));
        assertEquals(0L, denied.getEffectiveTransferMbps(10, 20));
        RouteTraceResult deniedTrace = denied.traceRoute(10, 20, RoutePermissions.VIEW_STOCK, 0, null);
        assertFalse(deniedTrace.reachable());
        assertEquals(RouteDiagnosticCode.ACL_DENIED, deniedTrace.finalCode());

        // Explicit allowlist rule: VIEW_STOCK | ITEM_PULL, 2,500 Mbps cap.
        int perms = RoutePermissions.VIEW_STOCK | RoutePermissions.ITEM_PULL;
        CompiledControlPlaneSnapshot allowed = NetworkControlPlaneCompiler.compile(
                base.addRouterAclRule(2, new RouterAclRule(7, 10, true, 10, 20, perms,
                        AclFilterMode.ALLOW_ALL, List.of(), 2_500L)).build());

        assertTrue(allowed.canReachStorage(10, 20, RoutePermissions.VIEW_STOCK, 0));
        assertTrue(allowed.canReachStorage(10, 20, RoutePermissions.ITEM_PULL, 0));
        assertFalse(allowed.canReachStorage(10, 20, RoutePermissions.ITEM_PUSH, 0));
        assertEquals(2_500L, allowed.getEffectiveTransferMbps(10, 20));

        RouteTraceResult okTrace = allowed.traceRoute(10, 20, RoutePermissions.ITEM_PULL, 0, null);
        assertTrue(okTrace.reachable());
        assertEquals(RouteDiagnosticCode.OK_L3_ROUTED, okTrace.finalCode());
        assertEquals(7, okTrace.matchedAclRuleId());
        assertEquals(perms, okTrace.grantedPermissions());
        assertEquals(2_500L, okTrace.bottleneckMbps());
        assertSequentialHops(okTrace);

        RouteTraceResult pushDenied = allowed.traceRoute(10, 20, RoutePermissions.ITEM_PUSH, 0, null);
        assertFalse(pushDenied.reachable());
        assertEquals(RouteDiagnosticCode.ACL_DENIED, pushDenied.finalCode());
        assertEquals(7, pushDenied.matchedAclRuleId());
    }

    // -------------------------------------------------------------------------
    // 11. Wireless AP SSID-to-VLAN bridging & client reachability
    // -------------------------------------------------------------------------

    @Test
    void wirelessClientVlan20ReachesVlan10StorageOnlyAfterAclAllow() {
        ControlPlaneDevice sw = makeSwitch(1, "sw-1", 0, 60, 100L, List.of(
                rj45(0, false, 10_000L, false, 1),
                rj45(1, false, 10_000L, true, 1),
                sfp(2, true, 10_000L, 1)));
        ControlPlaneDevice router = makeRouter(2, "r-core", 0, 100_000L, 0, List.of(sfp(0, true, 10_000L, 2)));
        ControlPlaneDevice storage = makeServer(10, "storage", 0, 1, true, 0, List.of(rj45(0, false, 10_000L, false, 10)));
        ControlPlaneDevice ap = makeAp(20, "ap-main", 0, false, 28L, List.of(rj45(0, false, 10_000L, true, 20)));

        SubnetDefinition s10 = subnet(1, "STORAGE", 10, "10.10.0.0", "10.10.0.1", "10.10.0.100", "10.10.0.110");
        SubnetDefinition s20 = subnet(2, "WIFI", 20, "10.20.0.0", "10.20.0.1", "10.20.0.100", "10.20.0.110");
        WirelessSsidConfig ssid = new WirelessSsidConfig(1, 20, "Corp-WiFi", 20, 1_500L, "", true);
        WirelessSsidConfig disabledSsid = new WirelessSsidConfig(2, 20, "Guest-Off", 20, 500L, "", false);
        WirelessClientSession tablet = new WirelessClientSession(900L, "tablet-1", 20, 1, 20, 0, -52, 4, false);
        WirelessClientSession guest = new WirelessClientSession(901L, "guest-1", 20, 2, 20, 0, -60, 3, false);

        ControlPlaneInput.Builder base = ControlPlaneInput.builder()
                .addDevice(sw).addDevice(router).addDevice(storage).addDevice(ap)
                .addSubnet(s10).addSubnet(s20)
                .addWirelessSsid(ssid).addWirelessSsid(disabledSsid)
                .addWirelessClient(tablet).addWirelessClient(guest)
                .putSwitchPortConfig(new PortEndpoint(1, 0), SwitchPortConfig.defaultAccess(0, 10, false))
                .putSwitchPortConfig(new PortEndpoint(1, 1), new SwitchPortConfig(1, true, SwitchPortMode.TRUNK, 1, VlanBitset.ofVlans(1, 20), 0, true))
                .putSwitchPortConfig(new PortEndpoint(1, 2), SwitchPortConfig.defaultTrunk(2, 1, true, null))
                .addRouterInterface(new RouterInterfaceBinding(2, 0, 10, 1, true))
                .addRouterInterface(new RouterInterfaceBinding(2, 0, 20, 2, true))
                .addLink(link(1, 1, 0, 10, 0, "cat_6a_10g", 10_000L, false, true))
                .addLink(link(2, 1, 1, 20, 0, "cat_6a_10g", 10_000L, true, true))
                .addLink(link(3, 1, 2, 2, 0, "fiber_om4_100g", 10_000L, false, true));

        CompiledControlPlaneSnapshot beforeAcl = NetworkControlPlaneCompiler.compile(base.build());
        assertTrue(beforeAcl.isDevicePoePowered(20));
        assertTrue(beforeAcl.isDeviceOnline(900L));
        assertEquals(20, beforeAcl.getEndpointVlan(900L));
        assertFalse(beforeAcl.canReachStorage(900L, 10, RoutePermissions.VIEW_STOCK, 0));
        assertEquals(RouteDiagnosticCode.ACL_DENIED,
                beforeAcl.traceRoute(900L, 10, RoutePermissions.VIEW_STOCK, 0, null).finalCode());

        // Disabled SSID client is offline and reports SSID_DISABLED.
        assertFalse(beforeAcl.isDeviceOnline(901L));
        assertEquals(RouteDiagnosticCode.SSID_DISABLED,
                beforeAcl.traceRoute(901L, 10, RoutePermissions.VIEW_STOCK, 0, null).finalCode());

        // After ACL allow for VLAN 20 -> VLAN 10, tablet reaches storage over wireless routed path.
        CompiledControlPlaneSnapshot afterAcl = NetworkControlPlaneCompiler.compile(
                base.addRouterAclRule(2, new RouterAclRule(11, 10, true, 20, 10,
                        RoutePermissions.VIEW_STOCK | RoutePermissions.ITEM_PULL,
                        AclFilterMode.ALLOW_ALL, List.of(), 0L)).build());

        assertTrue(afterAcl.canReachStorage(900L, 10, RoutePermissions.VIEW_STOCK, 0));
        assertEquals(CompiledControlPlaneSnapshot.REACH_ROUTED, afterAcl.getReachabilityKind(900L, 10));
        RouteTraceResult wifiTrace = afterAcl.traceRoute(900L, 10, RoutePermissions.ITEM_PULL, 0, null);
        assertTrue(wifiTrace.reachable());
        assertEquals(RouteDiagnosticCode.OK_WIRELESS_ROUTED, wifiTrace.finalCode());
        assertTrue(wifiTrace.bottleneckMbps() <= 1_500L);
        assertTrue(wifiTrace.simulatedRttUs() >= NetworkControlPlaneCompiler.RTT_WIFI_HOP_US
                + NetworkControlPlaneCompiler.RTT_L3_HOP_US);
        assertSequentialHops(wifiTrace);
    }

    // -------------------------------------------------------------------------
    // 12. AutoPatchPlanner alternating MLAG peers
    // -------------------------------------------------------------------------

    @Test
    void autoPatchPlannerAlternatesMlagPeersAndMatchesMedia() {
        ControlPlaneDevice swA = makeSwitch(1, "tor-a", 0, 62, 0L, List.of(
                rj45(0, false, 10_000L, false, 1),
                rj45(1, false, 10_000L, false, 1),
                sfp(2, false, 100_000L, 1),
                sfp(3, true, 100_000L, 1)));
        ControlPlaneDevice swB = makeSwitch(2, "tor-b", 0, 60, 0L, List.of(
                rj45(0, false, 10_000L, false, 2),
                rj45(1, false, 10_000L, false, 2),
                sfp(2, false, 100_000L, 2),
                sfp(3, true, 100_000L, 2)));
        ControlPlaneDevice srv1 = makeServer(10, "srv-1", 0, 1, true, 0, List.of(
                rj45(0, false, 10_000L, false, 10),
                rj45(1, false, 10_000L, false, 10)));
        ControlPlaneDevice srv2 = makeServer(11, "srv-2", 0, 2, true, 0, List.of(
                sfp(0, false, 100_000L, 11),
                sfp(1, false, 100_000L, 11)));

        List<PhysicalPortLink> planned = AutoPatchPlanner.planColumn(
                List.of(swA, swB, srv1, srv2), List.of(), 100L);

        assertEquals(4, planned.size());
        // srv-1 dual copper alternates tor-a (1) and tor-b (2).
        assertEquals(1L, planned.get(0).endpointB().deviceNodeId());
        assertEquals(2L, planned.get(1).endpointB().deviceNodeId());
        assertEquals(PortNegotiator.CABLE_RACK_PATCH_COPPER, planned.get(0).cableSpecId());
        assertEquals(PortNegotiator.CABLE_RACK_PATCH_COPPER, planned.get(1).cableSpecId());

        // srv-2 dual SFP alternates starting from tor-b (2) then tor-a (1) using dac_100g.
        assertEquals(2L, planned.get(2).endpointB().deviceNodeId());
        assertEquals(1L, planned.get(3).endpointB().deviceNodeId());
        assertEquals(CablePalette.DAC_100G.id(), planned.get(2).cableSpecId());
        assertEquals(CablePalette.DAC_100G.id(), planned.get(3).cableSpecId());

        // No uplink port (index 3) used.
        assertTrue(planned.stream().noneMatch(l -> l.endpointB().portIndex() == 3));
    }

    @Test
    void autoPatchPlannerRejectsMediaMismatchAndUsesOpticalPatchAbove100G() {
        DevicePortDescriptor qsfp400 = new DevicePortDescriptor(
                0, "qsfp0", false, PortMediaKind.QSFP_HIGH_SPEED, 400_000L, false,
                DevicePortDescriptor.generateMac(1, 0));
        DevicePortDescriptor osfp800 = new DevicePortDescriptor(
                1, "osfp1", false, PortMediaKind.QSFP_HIGH_SPEED, 800_000L, false,
                DevicePortDescriptor.generateMac(1, 1));
        ControlPlaneDevice opticalSwitch = makeSwitch(1, "spine-opt", 0, 62, 0L, List.of(qsfp400, osfp800));
        ControlPlaneDevice copperOnlyServer = makeServer(10, "srv-rj45", 0, 1, true, 0, List.of(
                rj45(0, false, 10_000L, false, 10)));
        DevicePortDescriptor srv400 = new DevicePortDescriptor(
                0, "qsfp0", false, PortMediaKind.QSFP_HIGH_SPEED, 400_000L, false,
                DevicePortDescriptor.generateMac(11, 0));
        DevicePortDescriptor srv800 = new DevicePortDescriptor(
                1, "osfp1", false, PortMediaKind.QSFP_HIGH_SPEED, 800_000L, false,
                DevicePortDescriptor.generateMac(11, 1));
        ControlPlaneDevice opticalServer = makeServer(11, "srv-opt", 0, 2, true, 0, List.of(srv400, srv800));

        List<PhysicalPortLink> planned = AutoPatchPlanner.planColumn(
                List.of(opticalSwitch, copperOnlyServer, opticalServer), List.of(), 500L);

        assertEquals(2, planned.size());
        assertTrue(planned.stream().noneMatch(l -> l.endpointA().deviceNodeId() == 10L),
                "RJ45 server must never be auto-patched onto QSFP/OSFP optical cages");
        assertEquals(PortNegotiator.CABLE_RACK_PATCH_OPTICAL, planned.get(0).cableSpecId());
        assertEquals(400_000L, planned.get(0).negotiatedMbps());
        assertEquals(PortNegotiator.CABLE_RACK_PATCH_OPTICAL, planned.get(1).cableSpecId());
        assertEquals(800_000L, planned.get(1).negotiatedMbps());
    }

    // -------------------------------------------------------------------------
    // 13. Additional traceRoute diagnostics for OK & error codes
    // -------------------------------------------------------------------------

    @Test
    void traceRouteReportsDiagnosticErrorCodesAccurately() {
        ControlPlaneDevice sw = makeSwitch(1, "sw-1", 0, 60, 0L, List.of(
                rj45(0, false, 10_000L, false, 1),
                rj45(1, false, 10_000L, false, 1),
                rj45(2, false, 10_000L, false, 1),
                rj45(3, false, 10_000L, false, 1)));
        ControlPlaneDevice unpatched = makeServer(10, "unpatched", 0, 1, true, 0, List.of(rj45(0, false, 10_000L, false, 10)));
        ControlPlaneDevice adminDown = makeServer(11, "admin-down", 0, 2, true, 0, List.of(rj45(0, false, 10_000L, false, 11)));
        ControlPlaneDevice unpowered = makeServer(12, "unpowered", 0, 3, false, 0, List.of(rj45(0, false, 10_000L, false, 12)));
        ControlPlaneDevice noSubnetA = makeServer(13, "no-sub-a", 0, 4, true, 0, List.of(rj45(0, false, 10_000L, false, 13)));
        ControlPlaneDevice noSubnetB = makeServer(14, "no-sub-b", 0, 5, true, 0, List.of(rj45(0, false, 10_000L, false, 14)));

        CompiledControlPlaneSnapshot snap = NetworkControlPlaneCompiler.compile(
                ControlPlaneInput.builder()
                        .addDevice(sw).addDevice(unpatched).addDevice(adminDown).addDevice(unpowered)
                        .addDevice(noSubnetA).addDevice(noSubnetB)
                        .putSwitchPortConfig(new PortEndpoint(1, 0), new SwitchPortConfig(0, false, SwitchPortMode.ACCESS, 1, null, 0, false))
                        .putSwitchPortConfig(new PortEndpoint(1, 2), SwitchPortConfig.defaultAccess(2, 10, false))
                        .putSwitchPortConfig(new PortEndpoint(1, 3), SwitchPortConfig.defaultAccess(3, 20, false))
                        .addLink(link(1, 1, 0, 11, 0, "cat_6a_10g", 10_000L, false, true))
                        .addLink(link(2, 1, 1, 12, 0, "cat_6a_10g", 10_000L, false, true))
                        .addLink(link(3, 1, 2, 13, 0, "cat_6a_10g", 10_000L, false, true))
                        .addLink(link(4, 1, 3, 14, 0, "cat_6a_10g", 10_000L, false, true))
                        .build());

        assertEquals(RouteDiagnosticCode.UNKNOWN_ENDPOINT,
                snap.traceRoute(9999L, 13, RoutePermissions.VIEW_STOCK, 0, null).finalCode());
        assertEquals(RouteDiagnosticCode.PORT_UNPATCHED,
                snap.traceRoute(10, 13, RoutePermissions.VIEW_STOCK, 0, null).finalCode());
        assertEquals(RouteDiagnosticCode.ADMIN_DOWN,
                snap.traceRoute(11, 13, RoutePermissions.VIEW_STOCK, 0, null).finalCode());
        assertEquals(RouteDiagnosticCode.DEVICE_UNPOWERED,
                snap.traceRoute(12, 13, RoutePermissions.VIEW_STOCK, 0, null).finalCode());
        assertEquals(RouteDiagnosticCode.NO_SUBNET_FOR_VLAN,
                snap.traceRoute(13, 14, RoutePermissions.VIEW_STOCK, 0, null).finalCode());

        // With subnets defined but no L3 router attached, expect NO_L3_GATEWAY.
        CompiledControlPlaneSnapshot noGw = NetworkControlPlaneCompiler.compile(
                ControlPlaneInput.builder()
                        .addDevice(sw).addDevice(noSubnetA).addDevice(noSubnetB)
                        .addSubnet(subnet(1, "V10", 10, "10.10.0.0", "10.10.0.1", "10.10.0.100", "10.10.0.110"))
                        .addSubnet(subnet(2, "V20", 20, "10.20.0.0", "10.20.0.1", "10.20.0.100", "10.20.0.110"))
                        .putSwitchPortConfig(new PortEndpoint(1, 2), SwitchPortConfig.defaultAccess(2, 10, false))
                        .putSwitchPortConfig(new PortEndpoint(1, 3), SwitchPortConfig.defaultAccess(3, 20, false))
                        .addLink(link(3, 1, 2, 13, 0, "cat_6a_10g", 10_000L, false, true))
                        .addLink(link(4, 1, 3, 14, 0, "cat_6a_10g", 10_000L, false, true))
                        .build());
        RouteTraceResult noGwTrace = noGw.traceRoute(13, 14, RoutePermissions.VIEW_STOCK, 0, null);
        assertFalse(noGwTrace.reachable());
        assertEquals(RouteDiagnosticCode.NO_L3_GATEWAY, noGwTrace.finalCode());
        assertNotNull(noGwTrace.hops());
        assertSequentialHops(noGwTrace);
    }
}
