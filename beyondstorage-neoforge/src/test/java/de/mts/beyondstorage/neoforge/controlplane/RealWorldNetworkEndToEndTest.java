package de.mts.beyondstorage.neoforge.controlplane;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import de.mts.beyondstorage.core.cabling.CableBundleNode;
import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.TrayStrand;
import de.mts.beyondstorage.core.controlplane.ApHardwareTier;
import de.mts.beyondstorage.core.controlplane.CompiledControlPlaneSnapshot;
import de.mts.beyondstorage.core.controlplane.ControlPlaneDevice;
import de.mts.beyondstorage.core.controlplane.DevicePortDescriptor;
import de.mts.beyondstorage.core.controlplane.DeviceRole;
import de.mts.beyondstorage.core.controlplane.Ipv4Cidr;
import de.mts.beyondstorage.core.controlplane.PhysicalPortLink;
import de.mts.beyondstorage.core.controlplane.PortEndpoint;
import de.mts.beyondstorage.core.controlplane.PortMediaKind;
import de.mts.beyondstorage.core.controlplane.PortOperationalStatus;
import de.mts.beyondstorage.core.controlplane.RouteDiagnosticCode;
import de.mts.beyondstorage.core.controlplane.RouteTraceResult;
import de.mts.beyondstorage.core.controlplane.RouterInterfaceBinding;
import de.mts.beyondstorage.core.controlplane.SubnetDefinition;
import de.mts.beyondstorage.core.controlplane.SwitchPortConfig;
import de.mts.beyondstorage.core.controlplane.VlanBitset;
import de.mts.beyondstorage.core.controlplane.WirelessClientSession;
import de.mts.beyondstorage.core.controlplane.WirelessSsidConfig;
import de.mts.beyondstorage.core.routing.AclFilterMode;
import de.mts.beyondstorage.core.routing.RoutePermissions;
import de.mts.beyondstorage.core.routing.RouterAclRule;
import de.mts.beyondstorage.neoforge.cabling.CableConductorGraphAccess;
import de.mts.beyondstorage.neoforge.controlplane.NetworkControlPlaneManager.ScannedSsid;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageSavedData;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import de.mts.beyondstorage.neoforge.runtime.TopologyGraphAccess;
import net.minecraft.core.Direction;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless end-to-end verification of the full realistic L1-L3, PoE, WiFi, 802.1Q trunk pruning,
 * L3 firewall ACL, RSTP loop prevention/failover, and JsonOps/NbtOps persistence workflow.
 */
class RealWorldNetworkEndToEndTest {
    private static final String DIM = "minecraft:overworld";

    // Explicit non-overlapping IDs for physical devices (>= 100) and wireless clients (>= 10_000).
    private static final long SERVER_NVME_ID = 101L;
    private static final long LEAF_SW1_ID = 102L;
    private static final long CORE_ROUTER_ID = 103L;
    private static final long POE_SW2_ID = 104L;
    private static final long AP_WIFI7_ID = 105L;
    private static final long AGG_SW3_ID = 106L;
    private static final long CLIENT_SESSION_ID = 10_001L;

    private static final int VLAN_STORAGE = 10;
    private static final int VLAN_OPS = 20;
    private static final int SUBNET_STORAGE_ID = 10;
    private static final int SUBNET_OPS_ID = 20;

    private static final int ACL_ALLOW_OPS_TO_STORAGE_ID = 42;
    private static final int ACL_TEMP_STORAGE_TO_OPS_ID = 99;
    private static final long ACL_CAP_MBPS = 10_000L;
    private static final long POE_BUDGET_FE = 240L;
    private static final long AP_POE_DRAW_FE = 28L;

    private static final NodePos CORE_ROUTER_POS = NodePos.of(DIM, 0, 64, 0);
    private static final NodePos TRAY_1_POS = NodePos.of(DIM, 1, 64, 0);
    private static final NodePos TRAY_2_POS = NodePos.of(DIM, 2, 64, 0);
    private static final NodePos TRAY_3_POS = NodePos.of(DIM, 3, 64, 0);
    private static final NodePos POE_SW2_POS = NodePos.of(DIM, 4, 64, 0);
    private static final NodePos AP_DROP_POS = NodePos.of(DIM, 4, 65, 0);
    private static final NodePos AP_POS = NodePos.of(DIM, 4, 66, 0);

    @Test
    void fullRealisticL1ToL3PoeWifiFirewallRstpAndPersistenceWorkflow() {
        NetworkControlPlaneManager manager = new NetworkControlPlaneManager();
        List<Executable> checks = new ArrayList<>();

        // ---------------------------------------------------------------------
        // 1. Build realistic datacenter + wireless operations topology
        // ---------------------------------------------------------------------
        ControlPlaneDevice nvmeServer = new ControlPlaneDevice(
                SERVER_NVME_ID,
                DeviceRole.SERVER,
                "NVMe-Hot-01",
                "chassis_4u_storage_cluster",
                0,
                1L,
                4,
                true,
                0L,
                0L,
                100_000L,
                0L,
                List.of(port(SERVER_NVME_ID, 0, "NIC0", false, PortMediaKind.SFP_OPTICAL_OR_DAC, 25_000L, false)),
                0,
                0,
                0
        );

        ControlPlaneDevice leafSw1 = new ControlPlaneDevice(
                LEAF_SW1_ID,
                DeviceRole.SWITCH,
                "Leaf-SW-01",
                "switch_acc_t2",
                0,
                1L,
                40,
                true,
                POE_BUDGET_FE,
                0L,
                400_000L,
                0L,
                List.of(
                        port(LEAF_SW1_ID, 0, "P1", false, PortMediaKind.SFP_OPTICAL_OR_DAC, 25_000L, false),
                        port(LEAF_SW1_ID, 1, "U1", true, PortMediaKind.QSFP_HIGH_SPEED, 100_000L, false),
                        port(LEAF_SW1_ID, 2, "U2", true, PortMediaKind.QSFP_HIGH_SPEED, 100_000L, false),
                        port(LEAF_SW1_ID, 3, "U3", true, PortMediaKind.QSFP_HIGH_SPEED, 100_000L, false)
                ),
                0,
                0,
                0
        );

        ControlPlaneDevice coreRouter = new ControlPlaneDevice(
                CORE_ROUTER_ID,
                DeviceRole.L3_ROUTER,
                "Core-Rtr-01",
                "router_core_8p_100g",
                0,
                1L,
                42,
                true,
                0L,
                0L,
                800_000L,
                100_000L,
                List.of(
                        port(CORE_ROUTER_ID, 0, "P1", true, PortMediaKind.QSFP_HIGH_SPEED, 100_000L, false),
                        port(CORE_ROUTER_ID, 1, "P2", true, PortMediaKind.QSFP_HIGH_SPEED, 100_000L, false)
                ),
                0,
                0,
                0
        );

        ControlPlaneDevice poeSw2 = new ControlPlaneDevice(
                POE_SW2_ID,
                DeviceRole.SWITCH,
                "PoE-SW-02",
                "switch_acc_t2",
                1,
                2L,
                40,
                true,
                POE_BUDGET_FE,
                0L,
                400_000L,
                0L,
                List.of(
                        port(POE_SW2_ID, 0, "U1", true, PortMediaKind.QSFP_HIGH_SPEED, 100_000L, false),
                        port(POE_SW2_ID, 1, "P1", false, PortMediaKind.RJ45_COPPER, 10_000L, true),
                        port(POE_SW2_ID, 2, "U2", true, PortMediaKind.QSFP_HIGH_SPEED, 100_000L, false),
                        port(POE_SW2_ID, 3, "U3", true, PortMediaKind.QSFP_HIGH_SPEED, 100_000L, false)
                ),
                0,
                0,
                0
        );

        // AP is powered solely via PoE from PoE Switch 2 (devicePowered = false, poeDraw = 28 FE/t).
        ControlPlaneDevice apWifi7 = new ControlPlaneDevice(
                AP_WIFI7_ID,
                DeviceRole.ACCESS_POINT,
                "AP-Factory-01",
                ApHardwareTier.WIFI7_10G.itemId(),
                -1,
                -1L,
                -1,
                false,
                0L,
                AP_POE_DRAW_FE,
                ApHardwareTier.WIFI7_10G.maxMbps(),
                0L,
                List.of(port(AP_WIFI7_ID, 0, "ETH0", true, PortMediaKind.RJ45_COPPER, 10_000L, true)),
                0,
                0,
                0
        );

        manager.registerDevice(nvmeServer);
        manager.registerDevice(leafSw1);
        manager.registerDevice(coreRouter, CORE_ROUTER_POS);
        manager.registerDevice(poeSw2, POE_SW2_POS);
        manager.registerDevice(apWifi7, AP_POS);

        // Subnets with DHCP pools .100-.250
        SubnetDefinition storageSubnet = manager.upsertSubnet(new SubnetDefinition(
                SUBNET_STORAGE_ID,
                "Storage-VLAN10",
                VLAN_STORAGE,
                Ipv4Cidr.parse("10.0.10.0"),
                24,
                Ipv4Cidr.parse("10.0.10.1"),
                true,
                Ipv4Cidr.parse("10.0.10.100"),
                Ipv4Cidr.parse("10.0.10.250")
        ));
        SubnetDefinition opsSubnet = manager.upsertSubnet(new SubnetDefinition(
                SUBNET_OPS_ID,
                "Factory-Ops-VLAN20",
                VLAN_OPS,
                Ipv4Cidr.parse("10.0.20.0"),
                24,
                Ipv4Cidr.parse("10.0.20.1"),
                true,
                Ipv4Cidr.parse("10.0.20.100"),
                Ipv4Cidr.parse("10.0.20.250")
        ));

        // Verify L1 cable_tray fiber_om4_100g path between Core Router (P2) and PoE Switch 2 (U1)
        FakeTopologyGraph topo = new FakeTopologyGraph(Set.of(CORE_ROUTER_POS, POE_SW2_POS, AP_POS));
        FakeConductorGraph conductors = buildFiberTrayPath();
        L1PhysicalPathTracer.PathResult fiberPath = L1PhysicalPathTracer.traceDataPath(
                CORE_ROUTER_POS, POE_SW2_POS, false, topo, conductors
        );
        assertTrue(fiberPath.connected(), "Expected L1 fiber_om4_100g cable_tray path to be connected");
        assertEquals(CablePalette.FIBER_OM4_100G.id(), fiberPath.cableSpecId());
        assertEquals(CablePalette.FIBER_OM4_100G.capacityMbps(), fiberPath.maxMbps());
        assertNotEquals(0L, fiberPath.physicalPathHash());
        assertEquals(5, fiberPath.hops().size());

        // Verify L1 standalone cat_6a_10g PoE drop between PoE Switch 2 (P1) and AP (ETH0)
        L1PhysicalPathTracer.PathResult apDropPath = L1PhysicalPathTracer.traceDataPath(
                POE_SW2_POS, AP_POS, false, topo, conductors
        );
        assertTrue(apDropPath.connected(), "Expected L1 cat_6a_10g PoE drop to be connected");
        assertEquals(CablePalette.CAT_6A_10G.id(), apDropPath.cableSpecId());
        assertEquals(CablePalette.CAT_6A_10G.capacityMbps(), apDropPath.maxMbps());

        // Patch L1 links
        manager.patchPorts(
                new PortEndpoint(SERVER_NVME_ID, 0),
                new PortEndpoint(LEAF_SW1_ID, 0),
                CablePalette.CAT_7_25G.id(),
                CablePalette.CAT_7_25G.capacityMbps(),
                0L
        );
        manager.patchPorts(
                new PortEndpoint(LEAF_SW1_ID, 1),
                new PortEndpoint(CORE_ROUTER_ID, 0),
                CablePalette.FIBER_OM4_100G.id(),
                CablePalette.FIBER_OM4_100G.capacityMbps(),
                0L
        );
        PhysicalPortLink coreToPoeLink = manager.patchPorts(
                new PortEndpoint(CORE_ROUTER_ID, 1),
                new PortEndpoint(POE_SW2_ID, 0),
                fiberPath.cableSpecId(),
                fiberPath.maxMbps(),
                fiberPath.physicalPathHash()
        );
        manager.patchPorts(
                new PortEndpoint(POE_SW2_ID, 1),
                new PortEndpoint(AP_WIFI7_ID, 0),
                apDropPath.cableSpecId(),
                apDropPath.maxMbps(),
                apDropPath.physicalPathHash()
        );

        // Configure switch ports (access VLAN 10, trunks 10/20, trunk 20, PoE access VLAN 20)
        manager.setSwitchPortConfig(LEAF_SW1_ID, SwitchPortConfig.defaultAccess(0, VLAN_STORAGE, false));
        manager.setSwitchPortConfig(LEAF_SW1_ID, SwitchPortConfig.defaultTrunk(
                1, 1, false, VlanBitset.ofVlans(VLAN_STORAGE, VLAN_OPS)
        ));
        manager.setSwitchPortConfig(POE_SW2_ID, SwitchPortConfig.defaultTrunk(
                0, 1, false, VlanBitset.ofVlans(VLAN_OPS)
        ));
        manager.setSwitchPortConfig(POE_SW2_ID, SwitchPortConfig.defaultAccess(1, VLAN_OPS, true));

        // Bind Core L3 Router SVIs
        manager.bindRouterInterface(new RouterInterfaceBinding(CORE_ROUTER_ID, 0, VLAN_STORAGE, SUBNET_STORAGE_ID, true));
        manager.bindRouterInterface(new RouterInterfaceBinding(CORE_ROUTER_ID, 0, VLAN_OPS, SUBNET_OPS_ID, true));
        manager.bindRouterInterface(new RouterInterfaceBinding(CORE_ROUTER_ID, 1, VLAN_OPS, SUBNET_OPS_ID, true));

        // Confirm revalidation preserves both intact L1 links
        int changedOnRevalidate = manager.revalidatePhysicalLinks(topo, conductors);
        assertEquals(0, changedOnRevalidate);
        assertTrue(manager.getLinks().stream()
                .anyMatch(l -> l.linkId() == coreToPoeLink.linkId()
                        && l.physicalMediaIntact()
                        && CablePalette.FIBER_OM4_100G.id().equals(l.cableSpecId())
                        && l.negotiatedMbps() == 100_000L));

        // Broadcast SSID "Factory-Ops" on VLAN 20 (max 10 Gbps)
        WirelessSsidConfig factorySsid = manager.upsertWirelessSsid(new WirelessSsidConfig(
                0,
                AP_WIFI7_ID,
                "Factory-Ops",
                VLAN_OPS,
                10_000L,
                "",
                true
        ));

        CompiledControlPlaneSnapshot initialSnap = manager.rebuildNow();
        assertTrue(initialSnap.isDevicePoePowered(AP_WIFI7_ID), "AP must be PoE-powered by PoE Switch 2");
        assertTrue(initialSnap.isDeviceOnline(AP_WIFI7_ID), "PoE-powered AP must be online");
        assertEquals(AP_POE_DRAW_FE, initialSnap.getPoeUsedFe(POE_SW2_ID));

        // Wireless terminal scans nearby WiFi networks (24 blocks away from AP)
        List<ScannedSsid> scannedList = manager.scanNearbySsids(DIM, 4.5, 66.5, 24.5, null);
        assertEquals(1, scannedList.size());
        ScannedSsid scanned = scannedList.get(0);
        assertEquals("Factory-Ops", scanned.ssidName());
        assertEquals(VLAN_OPS, scanned.vlanId());
        assertEquals(10_000L, scanned.maxBandwidthMbps());
        assertTrue(scanned.rssiDbm() >= -90 && scanned.rssiDbm() <= -35, "RSSI must be in -90..-35 dBm");
        assertTrue(scanned.signalBars() >= 1 && scanned.signalBars() <= 4, "Signal bars must be in 1..4");
        assertFalse(scanned.interDimensional());

        // Connect wireless_network_terminal via DHCP (assignedIpv4 = 0)
        manager.connectWirelessClient(new WirelessClientSession(
                CLIENT_SESSION_ID,
                "wireless_network_terminal",
                AP_WIFI7_ID,
                factorySsid.ssidId(),
                VLAN_OPS,
                0,
                scanned.rssiDbm(),
                scanned.signalBars(),
                false
        ));

        CompiledControlPlaneSnapshot snap = manager.rebuildNow();
        int clientIp = snap.getEndpointIpv4(CLIENT_SESSION_ID);
        int serverIp = snap.getEndpointIpv4(SERVER_NVME_ID);
        assertTrue(opsSubnet.containsIpv4(clientIp), "Client DHCP IP must lie in 10.0.20.0/24");
        assertTrue(Ipv4Cidr.format(clientIp).startsWith("10.0.20."),
                "Expected 10.0.20.x DHCP lease, got " + Ipv4Cidr.format(clientIp));
        assertTrue(Integer.compareUnsigned(clientIp, opsSubnet.dhcpRangeStart()) >= 0
                && Integer.compareUnsigned(clientIp, opsSubnet.dhcpRangeEnd()) <= 0,
                "Client DHCP IP must be inside .100-.250 pool");
        assertEquals(VLAN_OPS, snap.getEndpointVlan(CLIENT_SESSION_ID));
        assertEquals(SUBNET_OPS_ID, snap.getEndpointSubnetId(CLIENT_SESSION_ID));

        assertTrue(storageSubnet.containsIpv4(serverIp), "Server DHCP IP must lie in 10.0.10.0/24");
        assertEquals(VLAN_STORAGE, snap.getEndpointVlan(SERVER_NVME_ID));

        // ---------------------------------------------------------------------
        // 2. Default-Deny between VLAN 20 and VLAN 10
        // ---------------------------------------------------------------------
        boolean ddViewStock = manager.canReachStorage(CLIENT_SESSION_ID, SERVER_NVME_ID, RoutePermissions.VIEW_STOCK, 0);
        boolean ddItemPull = manager.canReachStorage(CLIENT_SESSION_ID, SERVER_NVME_ID, RoutePermissions.ITEM_PULL, 0);
        byte ddReachKind = manager.getReachabilityKind(CLIENT_SESSION_ID, SERVER_NVME_ID);
        long ddMbps = manager.getEffectiveTransferMbps(CLIENT_SESSION_ID, SERVER_NVME_ID);
        RouteTraceResult deniedTrace = snap.traceRoute(
                CLIENT_SESSION_ID, SERVER_NVME_ID, RoutePermissions.VIEW_STOCK, 0, ""
        );
        checks.add(() -> assertFalse(ddViewStock, "Step 2: default-deny VIEW_STOCK must be false"));
        checks.add(() -> assertFalse(ddItemPull, "Step 2: default-deny ITEM_PULL must be false"));
        checks.add(() -> assertEquals(CompiledControlPlaneSnapshot.REACH_UNREACHABLE, ddReachKind,
                "Step 2: default-deny getReachabilityKind must be REACH_UNREACHABLE"));
        checks.add(() -> assertEquals(0L, ddMbps, "Step 2: default-deny effective Mbps must be 0"));
        checks.add(() -> assertFalse(deniedTrace.reachable(), "Step 2: default-deny trace must be unreachable"));
        checks.add(() -> assertEquals(RouteDiagnosticCode.ACL_DENIED, deniedTrace.finalCode(),
                "Step 2: default-deny trace finalCode must be ACL_DENIED"));

        // ---------------------------------------------------------------------
        // 3. 802.1Q Trunk Pruning on Core Router <-> PoE Switch 2 trunk
        // ---------------------------------------------------------------------
        RouterAclRule tempReturnRule = new RouterAclRule(
                ACL_TEMP_STORAGE_TO_OPS_ID,
                20,
                true,
                VLAN_STORAGE,
                VLAN_OPS,
                RoutePermissions.VIEW_STOCK,
                AclFilterMode.ALLOW_ALL,
                List.of(),
                0L
        );
        manager.upsertRouterAclRules(CORE_ROUTER_ID, List.of(tempReturnRule));

        // Prune VLAN 20 from PoE Switch 2's trunk port facing Core Router
        manager.setSwitchPortConfig(POE_SW2_ID, SwitchPortConfig.defaultTrunk(
                0, 1, false, VlanBitset.ofVlans(1)
        ));
        CompiledControlPlaneSnapshot prunedSnap = manager.rebuildNow();

        boolean prunedCanReach = prunedSnap.canReachStorage(SERVER_NVME_ID, CLIENT_SESSION_ID, RoutePermissions.VIEW_STOCK, 0);
        byte prunedReachKind = prunedSnap.getReachabilityKind(SERVER_NVME_ID, CLIENT_SESSION_ID);
        RouteTraceResult prunedEgressTrace = prunedSnap.traceRoute(
                SERVER_NVME_ID, CLIENT_SESSION_ID, RoutePermissions.VIEW_STOCK, 0, ""
        );
        RouteTraceResult prunedIngressTrace = prunedSnap.traceRoute(
                CLIENT_SESSION_ID, SERVER_NVME_ID, RoutePermissions.VIEW_STOCK, 0, ""
        );
        checks.add(() -> assertFalse(prunedCanReach,
                "Step 3: pruned trunk canReachStorage(server->client) must be false"));
        checks.add(() -> assertEquals(CompiledControlPlaneSnapshot.REACH_UNREACHABLE, prunedReachKind,
                "Step 3: pruned trunk getReachabilityKind(server->client) must be REACH_UNREACHABLE"));
        checks.add(() -> assertFalse(prunedEgressTrace.reachable(),
                "Step 3: pruned trunk egress trace must be unreachable"));
        checks.add(() -> assertEquals(RouteDiagnosticCode.VLAN_NOT_ON_TRUNK, prunedEgressTrace.finalCode(),
                "Step 3: pruned trunk egress trace must report VLAN_NOT_ON_TRUNK"));
        checks.add(() -> assertFalse(prunedIngressTrace.reachable(),
                "Step 3: pruned trunk ingress trace must be unreachable"));
        checks.add(() -> assertEquals(RouteDiagnosticCode.NO_L3_GATEWAY, prunedIngressTrace.finalCode(),
                "Step 3: pruned trunk ingress trace must report NO_L3_GATEWAY"));

        // Restore VLAN 20 on the trunk and confirm recovery
        manager.setSwitchPortConfig(POE_SW2_ID, SwitchPortConfig.defaultTrunk(
                0, 1, false, VlanBitset.ofVlans(VLAN_OPS)
        ));
        CompiledControlPlaneSnapshot restoredTrunkSnap = manager.rebuildNow();
        RouteTraceResult recoveredTrace = restoredTrunkSnap.traceRoute(
                SERVER_NVME_ID, CLIENT_SESSION_ID, RoutePermissions.VIEW_STOCK, 0, ""
        );
        checks.add(() -> assertTrue(recoveredTrace.reachable(),
                "Step 3: restoring VLAN 20 on trunk must recover connectivity"));
        checks.add(() -> assertEquals(RouteDiagnosticCode.OK_WIRELESS_ROUTED, recoveredTrace.finalCode(),
                "Step 3: recovered trace must be OK_WIRELESS_ROUTED"));

        // ---------------------------------------------------------------------
        // 4. Firewall ACL Allow + Bandwidth Cap (VLAN 20 -> VLAN 10)
        // ---------------------------------------------------------------------
        RouterAclRule allowOpsToStorage = new RouterAclRule(
                ACL_ALLOW_OPS_TO_STORAGE_ID,
                10,
                true,
                VLAN_OPS,
                VLAN_STORAGE,
                RoutePermissions.VIEW_STOCK | RoutePermissions.ITEM_PULL,
                AclFilterMode.ALLOW_ALL,
                List.of(),
                ACL_CAP_MBPS
        );
        manager.upsertRouterAclRules(CORE_ROUTER_ID, List.of(allowOpsToStorage));
        CompiledControlPlaneSnapshot aclSnap = manager.rebuildNow();

        boolean aclView = manager.canReachStorage(CLIENT_SESSION_ID, SERVER_NVME_ID, RoutePermissions.VIEW_STOCK, 0);
        boolean aclPull = manager.canReachStorage(CLIENT_SESSION_ID, SERVER_NVME_ID, RoutePermissions.ITEM_PULL, 0);
        boolean aclPush = manager.canReachStorage(CLIENT_SESSION_ID, SERVER_NVME_ID, RoutePermissions.ITEM_PUSH, 0);
        boolean aclCraft = manager.canReachStorage(CLIENT_SESSION_ID, SERVER_NVME_ID, RoutePermissions.CRAFT_REQUEST, 0);
        byte aclReach = manager.getReachabilityKind(CLIENT_SESSION_ID, SERVER_NVME_ID);
        long aclMbps = manager.getEffectiveTransferMbps(CLIENT_SESSION_ID, SERVER_NVME_ID);
        RouteTraceResult allowedTrace = aclSnap.traceRoute(
                CLIENT_SESSION_ID, SERVER_NVME_ID, RoutePermissions.ITEM_PULL, 0, ""
        );
        checks.add(() -> assertTrue(aclView, "Step 4: ACL must allow VIEW_STOCK"));
        checks.add(() -> assertTrue(aclPull, "Step 4: ACL must allow ITEM_PULL"));
        checks.add(() -> assertFalse(aclPush, "Step 4: ACL must deny ITEM_PUSH"));
        checks.add(() -> assertFalse(aclCraft, "Step 4: ACL must deny CRAFT_REQUEST"));
        checks.add(() -> assertEquals(CompiledControlPlaneSnapshot.REACH_ROUTED, aclReach,
                "Step 4: allowed routed path must report REACH_ROUTED"));
        checks.add(() -> assertTrue(aclMbps > 0L && aclMbps <= ACL_CAP_MBPS,
                "Step 4: effective Mbps must be in 1.." + ACL_CAP_MBPS + ", got " + aclMbps));
        checks.add(() -> assertTrue(allowedTrace.reachable(), "Step 4: allowed trace must be reachable"));
        checks.add(() -> assertEquals(RouteDiagnosticCode.OK_WIRELESS_ROUTED, allowedTrace.finalCode(),
                "Step 4: allowed trace must be OK_WIRELESS_ROUTED"));
        checks.add(() -> assertEquals(ACL_ALLOW_OPS_TO_STORAGE_ID, allowedTrace.matchedAclRuleId(),
                "Step 4: allowed trace must report matched ACL rule ID"));
        checks.add(() -> assertTrue(allowedTrace.bottleneckMbps() > 0L && allowedTrace.bottleneckMbps() <= ACL_CAP_MBPS,
                "Step 4: trace bottleneck must be <= " + ACL_CAP_MBPS));

        // ---------------------------------------------------------------------
        // 5. RSTP Loop Prevention & Failover (3-switch triangle ring)
        // ---------------------------------------------------------------------
        ControlPlaneDevice aggSw3 = new ControlPlaneDevice(
                AGG_SW3_ID,
                DeviceRole.SWITCH,
                "Agg-SW-03",
                "switch_acc_t2",
                1,
                2L,
                42,
                true,
                0L,
                0L,
                400_000L,
                0L,
                List.of(
                        port(AGG_SW3_ID, 0, "U1", true, PortMediaKind.QSFP_HIGH_SPEED, 100_000L, false),
                        port(AGG_SW3_ID, 1, "U2", true, PortMediaKind.QSFP_HIGH_SPEED, 100_000L, false)
                ),
                0,
                0,
                0
        );
        manager.registerDevice(aggSw3);

        long[] ringVlans = VlanBitset.ofVlans(VLAN_STORAGE, VLAN_OPS);
        manager.setSwitchPortConfig(LEAF_SW1_ID, SwitchPortConfig.defaultTrunk(2, 1, false, ringVlans));
        manager.setSwitchPortConfig(LEAF_SW1_ID, SwitchPortConfig.defaultTrunk(3, 1, false, ringVlans));
        manager.setSwitchPortConfig(POE_SW2_ID, SwitchPortConfig.defaultTrunk(2, 1, false, ringVlans));
        manager.setSwitchPortConfig(POE_SW2_ID, SwitchPortConfig.defaultTrunk(3, 1, false, ringVlans));
        manager.setSwitchPortConfig(AGG_SW3_ID, SwitchPortConfig.defaultTrunk(0, 1, false, ringVlans));
        manager.setSwitchPortConfig(AGG_SW3_ID, SwitchPortConfig.defaultTrunk(1, 1, false, ringVlans));

        PhysicalPortLink primaryRingLink = manager.patchPorts(
                new PortEndpoint(LEAF_SW1_ID, 2),
                new PortEndpoint(POE_SW2_ID, 2),
                CablePalette.FIBER_OM4_100G.id(),
                CablePalette.FIBER_OM4_100G.capacityMbps(),
                1001L
        );
        PhysicalPortLink sw1ToAggLink = manager.patchPorts(
                new PortEndpoint(LEAF_SW1_ID, 3),
                new PortEndpoint(AGG_SW3_ID, 0),
                CablePalette.FIBER_OM4_100G.id(),
                CablePalette.FIBER_OM4_100G.capacityMbps(),
                1002L
        );
        PhysicalPortLink aggToPoeLink = manager.patchPorts(
                new PortEndpoint(AGG_SW3_ID, 1),
                new PortEndpoint(POE_SW2_ID, 3),
                CablePalette.FIBER_OM4_100G.id(),
                CablePalette.FIBER_OM4_100G.capacityMbps(),
                1003L
        );

        CompiledControlPlaneSnapshot ringSnap = manager.rebuildNow();
        checks.add(() -> assertEquals(PortOperationalStatus.UP, ringSnap.getPortStatus(LEAF_SW1_ID, 2),
                "Step 5: SW1 primary ring port must be UP"));
        checks.add(() -> assertEquals(PortOperationalStatus.UP, ringSnap.getPortStatus(POE_SW2_ID, 2),
                "Step 5: SW2 primary ring port must be UP"));
        checks.add(() -> assertEquals(PortOperationalStatus.UP, ringSnap.getPortStatus(LEAF_SW1_ID, 3),
                "Step 5: SW1->AGG ring port must be UP"));
        checks.add(() -> assertEquals(PortOperationalStatus.UP, ringSnap.getPortStatus(AGG_SW3_ID, 0),
                "Step 5: AGG->SW1 ring port must be UP"));
        checks.add(() -> assertEquals(PortOperationalStatus.STP_ALTERNATE_BLOCKING, ringSnap.getPortStatus(AGG_SW3_ID, 1),
                "Step 5: alternate ring port on AGG must be STP_ALTERNATE_BLOCKING"));
        checks.add(() -> assertEquals(PortOperationalStatus.STP_ALTERNATE_BLOCKING, ringSnap.getPortStatus(POE_SW2_ID, 3),
                "Step 5: alternate ring port on SW2 must be STP_ALTERNATE_BLOCKING"));

        // Break the primary switch-to-switch ring link (physicalMediaIntact = false) and verify seamless failover
        assertTrue(manager.unpatchLink(primaryRingLink.linkId()));
        manager.patchPorts(
                primaryRingLink.endpointA(),
                primaryRingLink.endpointB(),
                primaryRingLink.cableSpecId(),
                primaryRingLink.negotiatedMbps(),
                primaryRingLink.physicalPathHash(),
                false
        );

        CompiledControlPlaneSnapshot failoverSnap = manager.rebuildNow();
        checks.add(() -> assertEquals(PortOperationalStatus.L1_CABLE_BROKEN, failoverSnap.getPortStatus(LEAF_SW1_ID, 2),
                "Step 5: broken ring port on SW1 must be L1_CABLE_BROKEN"));
        checks.add(() -> assertEquals(PortOperationalStatus.L1_CABLE_BROKEN, failoverSnap.getPortStatus(POE_SW2_ID, 2),
                "Step 5: broken ring port on SW2 must be L1_CABLE_BROKEN"));
        checks.add(() -> assertEquals(PortOperationalStatus.UP, failoverSnap.getPortStatus(AGG_SW3_ID, 1),
                "Step 5: alternate ring port on AGG must promote to UP"));
        checks.add(() -> assertEquals(PortOperationalStatus.UP, failoverSnap.getPortStatus(POE_SW2_ID, 3),
                "Step 5: alternate ring port on SW2 must promote to UP"));
        checks.add(() -> assertTrue(failoverSnap.canReachStorage(CLIENT_SESSION_ID, SERVER_NVME_ID, RoutePermissions.VIEW_STOCK, 0),
                "Step 5: client must remain able to reach storage after ring failover"));
        checks.add(() -> assertTrue(manager.getLinks().stream()
                .anyMatch(l -> l.linkId() == sw1ToAggLink.linkId() && l.physicalMediaIntact())));
        checks.add(() -> assertTrue(manager.getLinks().stream()
                .anyMatch(l -> l.linkId() == aggToPoeLink.linkId() && l.physicalMediaIntact())));

        // ---------------------------------------------------------------------
        // 6. PoE Unplug isolates AP and wireless clients
        // ---------------------------------------------------------------------
        manager.setSwitchPortConfig(POE_SW2_ID, SwitchPortConfig.defaultAccess(1, VLAN_OPS, false));
        CompiledControlPlaneSnapshot poeOffSnap = manager.rebuildNow();
        checks.add(() -> assertFalse(poeOffSnap.isDevicePoePowered(AP_WIFI7_ID),
                "Step 6: disabling PoE must drop AP PoE power"));
        checks.add(() -> assertFalse(poeOffSnap.isDeviceOnline(AP_WIFI7_ID),
                "Step 6: PoE-only AP must go offline when PoE is disabled"));
        checks.add(() -> assertFalse(poeOffSnap.isDeviceOnline(CLIENT_SESSION_ID),
                "Step 6: wireless client must disconnect when AP loses PoE"));
        checks.add(() -> assertFalse(poeOffSnap.canReachStorage(CLIENT_SESSION_ID, SERVER_NVME_ID, RoutePermissions.VIEW_STOCK, 0),
                "Step 6: wireless client must not reach storage when AP loses PoE"));
        checks.add(() -> assertEquals(0L, poeOffSnap.getPoeUsedFe(POE_SW2_ID),
                "Step 6: switch PoE used FE must drop to 0"));

        // Restore PoE before persistence round-trip verification so live routed state is verified post-reload.
        manager.setSwitchPortConfig(POE_SW2_ID, SwitchPortConfig.defaultAccess(1, VLAN_OPS, true));
        CompiledControlPlaneSnapshot preSaveSnap = manager.rebuildNow();
        checks.add(() -> assertTrue(preSaveSnap.isDevicePoePowered(AP_WIFI7_ID),
                "Step 6 restore: AP must regain PoE power"));
        checks.add(() -> assertTrue(preSaveSnap.canReachStorage(CLIENT_SESSION_ID, SERVER_NVME_ID, RoutePermissions.ITEM_PULL, 0),
                "Step 6 restore: client must regain storage access"));

        // ---------------------------------------------------------------------
        // 7. Full Persistence Round-Trip (JsonOps AND NbtOps via BeyondStorageSavedData)
        // ---------------------------------------------------------------------
        try {
            ControlPlaneSavedRecord exported = manager.exportSavedRecord();
            BeyondStorageSavedData savedData = new BeyondStorageSavedData(
                    1L, 1L, 1L, 1L, 1L, 1L,
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    BeyondStorageSavedData.ResearchAndRouterSavedRecord.EMPTY,
                    List.of(),
                    exported
            );

            JsonElement json = BeyondStorageSavedData.CODEC.encodeStart(JsonOps.INSTANCE, savedData).getOrThrow();
            BeyondStorageSavedData fromJson = BeyondStorageSavedData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
            checks.add(() -> assertSavedRecordIdentical(exported, fromJson.getControlPlane(), "JsonOps"));

            Tag nbt = BeyondStorageSavedData.CODEC.encodeStart(NbtOps.INSTANCE, savedData).getOrThrow();
            BeyondStorageSavedData fromNbt = BeyondStorageSavedData.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow();
            checks.add(() -> assertSavedRecordIdentical(exported, fromNbt.getControlPlane(), "NbtOps"));

            // Re-import decoded record into a fresh manager and verify identical compiled runtime state
            NetworkControlPlaneManager fresh = new NetworkControlPlaneManager();
            fresh.registerDevice(nvmeServer);
            fresh.registerDevice(leafSw1);
            fresh.registerDevice(coreRouter, CORE_ROUTER_POS);
            fresh.registerDevice(poeSw2, POE_SW2_POS);
            fresh.registerDevice(apWifi7, AP_POS);
            fresh.registerDevice(aggSw3);
            fresh.importSavedRecord(fromNbt.getControlPlane());

            CompiledControlPlaneSnapshot reloadedSnap = fresh.rebuildNow();
            checks.add(() -> assertSavedRecordIdentical(exported, fresh.exportSavedRecord(), "Re-imported manager"));
            checks.add(() -> assertTrue(reloadedSnap.isDevicePoePowered(AP_WIFI7_ID),
                    "Step 7: AP must stay PoE-powered after reload"));
            checks.add(() -> assertEquals(preSaveSnap.getEndpointIpv4(CLIENT_SESSION_ID), reloadedSnap.getEndpointIpv4(CLIENT_SESSION_ID),
                    "Step 7: client DHCP IP must survive reload"));
            checks.add(() -> assertEquals(preSaveSnap.getEndpointVlan(CLIENT_SESSION_ID), reloadedSnap.getEndpointVlan(CLIENT_SESSION_ID),
                    "Step 7: client VLAN must survive reload"));
            checks.add(() -> assertTrue(fresh.canReachStorage(CLIENT_SESSION_ID, SERVER_NVME_ID, RoutePermissions.VIEW_STOCK, 0),
                    "Step 7: VIEW_STOCK must survive reload"));
            checks.add(() -> assertTrue(fresh.canReachStorage(CLIENT_SESSION_ID, SERVER_NVME_ID, RoutePermissions.ITEM_PULL, 0),
                    "Step 7: ITEM_PULL must survive reload"));
            checks.add(() -> assertFalse(fresh.canReachStorage(CLIENT_SESSION_ID, SERVER_NVME_ID, RoutePermissions.ITEM_PUSH, 0),
                    "Step 7: ITEM_PUSH deny must survive reload"));
            checks.add(() -> assertFalse(fresh.canReachStorage(CLIENT_SESSION_ID, SERVER_NVME_ID, RoutePermissions.CRAFT_REQUEST, 0),
                    "Step 7: CRAFT_REQUEST deny must survive reload"));
            checks.add(() -> assertEquals(CompiledControlPlaneSnapshot.REACH_ROUTED,
                    fresh.getReachabilityKind(CLIENT_SESSION_ID, SERVER_NVME_ID),
                    "Step 7: REACH_ROUTED must survive reload"));
            checks.add(() -> assertEquals(preSaveSnap.getEffectiveTransferMbps(CLIENT_SESSION_ID, SERVER_NVME_ID),
                    reloadedSnap.getEffectiveTransferMbps(CLIENT_SESSION_ID, SERVER_NVME_ID),
                    "Step 7: effective Mbps must survive reload"));
            checks.add(() -> assertEquals(PortOperationalStatus.L1_CABLE_BROKEN, reloadedSnap.getPortStatus(LEAF_SW1_ID, 2),
                    "Step 7: broken primary ring link state must survive reload"));
            checks.add(() -> assertEquals(PortOperationalStatus.UP, reloadedSnap.getPortStatus(AGG_SW3_ID, 1),
                    "Step 7: failed-over alternate ring link state must survive reload"));

            RouteTraceResult reloadedTrace = reloadedSnap.traceRoute(
                    CLIENT_SESSION_ID, SERVER_NVME_ID, RoutePermissions.ITEM_PULL, 0, ""
            );
            checks.add(() -> assertTrue(reloadedTrace.reachable(), "Step 7: reloaded trace must be reachable"));
            checks.add(() -> assertEquals(RouteDiagnosticCode.OK_WIRELESS_ROUTED, reloadedTrace.finalCode(),
                    "Step 7: reloaded trace must be OK_WIRELESS_ROUTED"));
            checks.add(() -> assertEquals(ACL_ALLOW_OPS_TO_STORAGE_ID, reloadedTrace.matchedAclRuleId(),
                    "Step 7: reloaded trace must preserve matched ACL rule ID"));
        } catch (Throwable t) {
            checks.add(() -> {
                throw t;
            });
        }

        assertAll("RealWorldNetworkEndToEndTest checks", checks);
    }

    private static void assertSavedRecordIdentical(
            ControlPlaneSavedRecord expected,
            ControlPlaneSavedRecord actual,
            String label
    ) {
        assertEquals(expected.subnets(), actual.subnets(), label + ": subnets mismatch");
        assertEquals(expected.links(), actual.links(), label + ": links mismatch");
        assertEquals(expected.switchPortConfigs(), actual.switchPortConfigs(), label + ": switchPortConfigs mismatch");
        assertEquals(expected.routerInterfaces(), actual.routerInterfaces(), label + ": routerInterfaces mismatch");
        assertEquals(expected.routerAcls(), actual.routerAcls(), label + ": routerAcls mismatch");
        assertEquals(expected.wirelessSsids(), actual.wirelessSsids(), label + ": wirelessSsids mismatch");
        assertEquals(expected.wirelessClients(), actual.wirelessClients(), label + ": wirelessClients mismatch");
        assertEquals(expected.staticIps(), actual.staticIps(), label + ": staticIps mismatch");
        assertEquals(expected.staticRoutes(), actual.staticRoutes(), label + ": staticRoutes mismatch");
        assertEquals(expected.nextLinkId(), actual.nextLinkId(), label + ": nextLinkId mismatch");
        assertEquals(expected.nextSubnetId(), actual.nextSubnetId(), label + ": nextSubnetId mismatch");
        assertEquals(expected.nextSsidId(), actual.nextSsidId(), label + ": nextSsidId mismatch");
        assertEquals(expected.nextStaticRouteId(), actual.nextStaticRouteId(), label + ": nextStaticRouteId mismatch");
        assertEquals(expected.nextDeviceNodeId(), actual.nextDeviceNodeId(), label + ": nextDeviceNodeId mismatch");
    }

    private static DevicePortDescriptor port(
            long deviceId,
            int index,
            String label,
            boolean uplink,
            PortMediaKind media,
            long maxMbps,
            boolean poeCapable
    ) {
        return new DevicePortDescriptor(
                index,
                label,
                uplink,
                media,
                maxMbps,
                poeCapable,
                DevicePortDescriptor.generateMac(deviceId, index)
        );
    }

    private static FakeConductorGraph buildFiberTrayPath() {
        CableBundleNode tray1 = new CableBundleNode();
        tray1.placeStrand(0, CablePalette.FIBER_OM4_100G);
        tray1.getStrand(0).setLink(TrayStrand.DIR_WEST, TrayStrand.EXTERNAL_EXIT);
        tray1.getStrand(0).setLink(TrayStrand.DIR_EAST, (byte) 0);

        CableBundleNode tray2 = new CableBundleNode();
        tray2.placeStrand(0, CablePalette.FIBER_OM4_100G);
        tray2.getStrand(0).setLink(TrayStrand.DIR_WEST, (byte) 0);
        tray2.getStrand(0).setLink(TrayStrand.DIR_EAST, (byte) 0);

        CableBundleNode tray3 = new CableBundleNode();
        tray3.placeStrand(0, CablePalette.FIBER_OM4_100G);
        tray3.getStrand(0).setLink(TrayStrand.DIR_WEST, (byte) 0);
        tray3.getStrand(0).setLink(TrayStrand.DIR_EAST, TrayStrand.EXTERNAL_EXIT);

        FakeConductorGraph graph = new FakeConductorGraph();
        graph.putTray(TRAY_1_POS, tray1);
        graph.putTray(TRAY_2_POS, tray2);
        graph.putTray(TRAY_3_POS, tray3);
        graph.putStandalone(AP_DROP_POS, CablePalette.CAT_6A_10G.paletteId());
        return graph;
    }

    private static final class FakeTopologyGraph implements TopologyGraphAccess {
        private final Set<NodePos> nodes;

        FakeTopologyGraph(Set<NodePos> nodes) {
            this.nodes = nodes;
        }

        @Override
        public boolean isNetworkNode(NodePos pos) {
            return this.nodes.contains(pos);
        }

        @Override
        public boolean isServerRack(NodePos pos) {
            return this.nodes.contains(pos);
        }

        @Override
        public @Nullable Direction getRackFacing(NodePos pos) {
            return Direction.NORTH;
        }

        @Override
        public boolean rackHasCoolingTower(NodePos pos) {
            return false;
        }
    }

    private static final class FakeConductorGraph implements CableConductorGraphAccess {
        private final Map<NodePos, CableBundleNode> trays = new HashMap<>();
        private final Map<NodePos, Short> standalone = new HashMap<>();

        void putTray(NodePos pos, CableBundleNode bundle) {
            this.trays.put(pos, bundle);
        }

        void putStandalone(NodePos pos, short paletteId) {
            this.standalone.put(pos, paletteId);
        }

        @Override
        public @Nullable CableBundleNode getTrayBundleAt(NodePos pos) {
            CableBundleNode bundle = this.trays.get(pos);
            assertNotNull(pos);
            return bundle;
        }

        @Override
        public short getStandaloneCablePaletteAt(NodePos pos) {
            return this.standalone.getOrDefault(pos, CablePalette.EMPTY_PALETTE_ID);
        }
    }
}
