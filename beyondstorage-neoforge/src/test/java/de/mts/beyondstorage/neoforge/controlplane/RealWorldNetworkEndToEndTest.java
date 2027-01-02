package de.mts.beyondstorage.neoforge.controlplane;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import de.mts.beyondstorage.core.cabling.CableBundleNode;
import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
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
import de.mts.beyondstorage.neoforge.catalog.MasterHardwareCatalog;
import de.mts.beyondstorage.neoforge.component.BladeHardwareComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.controlplane.NetworkControlPlaneManager.ScannedSsid;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.fabric.SwitchLinkCatalog;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.hardware.HardwareProfileValidator;
import de.mts.beyondstorage.neoforge.hardware.HardwareValidationResult;
import de.mts.beyondstorage.neoforge.hardware.ResolvedServerProfile;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageSavedData;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import de.mts.beyondstorage.neoforge.runtime.TopologyGraphAccess;
import net.minecraft.core.Direction;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

    @Test
    void brandedMixedPortSwitchIntrospectionAndTerminalPoeCheck() {
        MasterHardwareCatalog.allSwitchLinkSpecs();

        SwitchLinkCatalog.SwitchLinkSpec arubixSpec = SwitchLinkCatalog.lookup("sw_arubix_cx6100_24g_4sfpp");
        assertNotNull(arubixSpec, "Missing SwitchLinkSpec for sw_arubix_cx6100_24g_4sfpp");
        DevicePortIntrospector.DeviceIntrospection arubix = DevicePortIntrospector.introspectSwitch(501L, arubixSpec);
        assertEquals(DeviceRole.SWITCH, arubix.role());
        assertEquals(28, arubix.ports().size());
        assertEquals(0L, arubix.poeBudgetFePerTick());
        for (int i = 0; i < 24; i++) {
            DevicePortDescriptor p = arubix.ports().get(i);
            assertEquals(PortMediaKind.RJ45_COPPER, p.mediaKind());
            assertEquals(1_000L, p.maxMbps());
            assertFalse(p.poeCapable(), "Non-PoE switch downlink must have poeCapable=false");
            assertFalse(p.uplink());
        }
        for (int i = 24; i < 28; i++) {
            DevicePortDescriptor p = arubix.ports().get(i);
            assertEquals(PortMediaKind.SFP_OPTICAL_OR_DAC, p.mediaKind());
            assertEquals(10_000L, p.maxMbps());
            assertFalse(p.poeCapable(), "Optical uplink must have poeCapable=false");
            assertTrue(p.uplink());
        }

        SwitchLinkCatalog.SwitchLinkSpec unifluxSpec = SwitchLinkCatalog.lookup("sw_uniflux_promax_24_2_5g_poe");
        assertNotNull(unifluxSpec, "Missing SwitchLinkSpec for sw_uniflux_promax_24_2_5g_poe");
        DevicePortIntrospector.DeviceIntrospection uniflux = DevicePortIntrospector.introspectSwitch(502L, unifluxSpec);
        assertEquals(26, uniflux.ports().size());
        assertEquals(480L, uniflux.poeBudgetFePerTick());
        for (int i = 0; i < 24; i++) {
            DevicePortDescriptor p = uniflux.ports().get(i);
            assertEquals(PortMediaKind.RJ45_COPPER, p.mediaKind());
            assertEquals(2_500L, p.maxMbps());
            assertTrue(p.poeCapable(), "PoE switch RJ45 downlink must have poeCapable=true");
            assertFalse(p.uplink());
        }
        for (int i = 24; i < 26; i++) {
            DevicePortDescriptor p = uniflux.ports().get(i);
            assertEquals(PortMediaKind.SFP_OPTICAL_OR_DAC, p.mediaKind());
            assertEquals(10_000L, p.maxMbps());
            assertFalse(p.poeCapable(), "SFP+ uplink on PoE switch must have poeCapable=false");
            assertTrue(p.uplink());
        }

        SwitchLinkCatalog.SwitchLinkSpec junipexSpec = SwitchLinkCatalog.lookup("rtr_junipex_ptx10008_800g_8u");
        assertNotNull(junipexSpec, "Missing SwitchLinkSpec for rtr_junipex_ptx10008_800g_8u");
        assertEquals(8, junipexSpec.rackUnits());
        assertTrue(junipexSpec.isL3Router());
        DevicePortIntrospector.DeviceIntrospection junipex = DevicePortIntrospector.introspectRouter(503L, junipexSpec);
        assertEquals(DeviceRole.L3_ROUTER, junipex.role());
        assertEquals(64, junipex.ports().size());
        assertEquals(0L, junipex.poeBudgetFePerTick());
        assertEquals("OSFP1", junipex.ports().get(0).label());
        assertEquals("OSFP64", junipex.ports().get(63).label());
        for (DevicePortDescriptor p : junipex.ports()) {
            assertEquals(PortMediaKind.QSFP_HIGH_SPEED, p.mediaKind());
            assertEquals(800_000L, p.maxMbps());
            assertFalse(p.poeCapable());
            assertTrue(p.uplink());
        }

        DevicePortIntrospector.DeviceIntrospection terminal = DevicePortIntrospector.introspectTerminal(504L);
        assertEquals(DeviceRole.TERMINAL, terminal.role());
        assertEquals(0L, terminal.poeDrawFePerTick());
        assertEquals(1, terminal.ports().size());
        assertFalse(terminal.ports().get(0).poeCapable());
        assertEquals(PortMediaKind.RJ45_COPPER, terminal.ports().get(0).mediaKind());
        assertEquals(1_000L, terminal.ports().get(0).maxMbps());
    }

    @Test
    void patchPortsValidatedEnforcesStrictPhysicalCableStrandReservationAndMedia() {
        NetworkControlPlaneManager manager = new NetworkControlPlaneManager();
        long swA = 601L;
        long swB = 602L;

        ControlPlaneDevice devA = new ControlPlaneDevice(
                swA, DeviceRole.SWITCH, "SW-Rack-A", "sw_arubix_cx6100_24g_4sfpp",
                0, 1L, 0, true, 0L, 0L, 400_000L, 0L,
                List.of(
                        port(swA, 0, "RJ45-1", false, PortMediaKind.RJ45_COPPER, 1_000L, false),
                        port(swA, 1, "SFP-U1", true, PortMediaKind.SFP_OPTICAL_OR_DAC, 10_000L, false),
                        port(swA, 2, "SFP-U2", true, PortMediaKind.SFP_OPTICAL_OR_DAC, 10_000L, false)
                ),
                0, 0, 0
        );
        ControlPlaneDevice devB = new ControlPlaneDevice(
                swB, DeviceRole.SWITCH, "SW-Rack-B", "sw_arubix_cx6100_24g_4sfpp",
                1, 2L, 0, true, 0L, 0L, 400_000L, 0L,
                List.of(
                        port(swB, 0, "RJ45-1", false, PortMediaKind.RJ45_COPPER, 1_000L, false),
                        port(swB, 1, "SFP-U1", true, PortMediaKind.SFP_OPTICAL_OR_DAC, 10_000L, false),
                        port(swB, 2, "SFP-U2", true, PortMediaKind.SFP_OPTICAL_OR_DAC, 10_000L, false)
                ),
                0, 0, 0
        );
        manager.registerDevice(devA, CORE_ROUTER_POS);
        manager.registerDevice(devB, POE_SW2_POS);

        FakeTopologyGraph topo = new FakeTopologyGraph(Set.of(CORE_ROUTER_POS, POE_SW2_POS));
        FakeConductorGraph emptyGraph = new FakeConductorGraph();

        // 1. Separate racks without any physical cable -> must throw IllegalStateException.
        assertThrows(IllegalStateException.class, () -> manager.patchPortsValidated(
                new PortEndpoint(swA, 1), new PortEndpoint(swB, 1), topo, emptyGraph, null
        ));

        // 2. Power cable (power_cable_230v) cannot carry data.
        FakeConductorGraph powerOnlyGraph = buildSingleTrayPath(CablePalette.POWER_CABLE_230V);
        assertThrows(IllegalStateException.class, () -> manager.patchPortsValidated(
                new PortEndpoint(swA, 1), new PortEndpoint(swB, 1), topo, powerOnlyGraph, null
        ));
        assertThrows(IllegalStateException.class, () -> manager.patchPortsValidated(
                new PortEndpoint(swA, 0), new PortEndpoint(swB, 0), topo, powerOnlyGraph, null
        ));

        // 3. Single fiber strand in cable_tray.
        FakeConductorGraph oneFiberGraph = buildFiberTrayPath();

        // Copper RJ45 <-> Optical SFP+ port media mismatch must be rejected.
        IllegalStateException portMismatch = assertThrows(IllegalStateException.class, () -> manager.patchPortsValidated(
                new PortEndpoint(swA, 0), new PortEndpoint(swB, 1), topo, oneFiberGraph, null
        ));
        assertTrue(portMismatch.getMessage().toLowerCase().contains("media"), portMismatch.getMessage());

        // Copper <-> Copper over optical-only fiber must be rejected.
        IllegalStateException cableMismatch = assertThrows(IllegalStateException.class, () -> manager.patchPortsValidated(
                new PortEndpoint(swA, 0), new PortEndpoint(swB, 0), topo, oneFiberGraph, null
        ));
        assertTrue(cableMismatch.getMessage().toLowerCase().contains("media"), cableMismatch.getMessage());

        // 1st cross-rack optical link succeeds and compiles UP.
        PhysicalPortLink firstLink = manager.patchPortsValidated(
                new PortEndpoint(swA, 1), new PortEndpoint(swB, 1), topo, oneFiberGraph, null
        );
        assertTrue(firstLink.physicalMediaIntact());
        assertEquals(CablePalette.FIBER_OM4_100G.id(), firstLink.cableSpecId());
        assertEquals(10_000L, firstLink.negotiatedMbps());
        CompiledControlPlaneSnapshot snap1 = manager.rebuildNow();
        assertEquals(PortOperationalStatus.UP, snap1.getPortStatus(swA, 1));
        assertEquals(PortOperationalStatus.UP, snap1.getPortStatus(swB, 1));

        // 2nd cross-rack optical link over the same single strand must be rejected ("already in use").
        IllegalStateException strandExhausted = assertThrows(IllegalStateException.class, () -> manager.patchPortsValidated(
                new PortEndpoint(swA, 2), new PortEndpoint(swB, 2), topo, oneFiberGraph, null
        ));
        assertTrue(strandExhausted.getMessage().contains("already in use"), strandExhausted.getMessage());

        // Unpatching 1st link immediately frees both ports and the physical strand.
        assertTrue(manager.unpatchLink(firstLink.linkId()));
        assertTrue(manager.getReservedSegmentsForLink(firstLink.linkId()).isEmpty());

        PhysicalPortLink replacementLink = manager.patchPortsValidated(
                new PortEndpoint(swA, 2), new PortEndpoint(swB, 2), topo, oneFiberGraph, null
        );
        assertTrue(replacementLink.physicalMediaIntact());
        CompiledControlPlaneSnapshot snap2 = manager.rebuildNow();
        assertEquals(PortOperationalStatus.UP, snap2.getPortStatus(swA, 2));
        assertEquals(PortOperationalStatus.UP, snap2.getPortStatus(swB, 2));
    }

    @Test
    void serverBenchNicInstallationSummaryAndChassisCompatibility() throws IOException {
        Path hwDir = Path.of("src/generated/resources/data/beyondstorage/beyondstorage/hardware");
        List<HardwareDefinition> defs = new ArrayList<>();
        try (Stream<Path> stream = Files.list(hwDir)) {
            for (Path file : stream.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                JsonObject json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
                defs.add(HardwareDefinition.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
            }
        }
        HardwareLookup lookup = HardwareLookup.ofDefinitions(defs);

        Identifier nic25 = Identifier.fromNamespaceAndPath("beyondstorage", "nic_25g_dual_sfp28_lp");
        Identifier nic100 = Identifier.fromNamespaceAndPath("beyondstorage", "nic_100g_dual_qsfp28_fh");

        // 1. Combined 25G dual SFP28 + 100G dual QSFP28 summary -> 4 ports / 250_000 Mbps.
        BladeHardwareComponent bladeHw = new BladeHardwareComponent(
                List.of(Identifier.fromNamespaceAndPath("beyondstorage", "cpu_mbc_epyk_9754")),
                Collections.nCopies(4, Identifier.fromNamespaceAndPath("beyondstorage", "ram_ddr5"))
        );
        ServerHardwareComponent bladeServer = new ServerHardwareComponent(
                Identifier.fromNamespaceAndPath("beyondstorage", "chassis_4u_blade"),
                Identifier.fromNamespaceAndPath("beyondstorage", "board_blade_backplane"),
                List.of(ServerHardwareComponent.InstalledBlade.blade(
                        Identifier.fromNamespaceAndPath("beyondstorage", "blade_node_m5"), bladeHw
                )),
                List.of(),
                List.of(),
                List.of(nic25, nic100),
                List.of()
        );
        ResolvedServerProfile.ServerNicSummary summary = ServerBenchEngine.computeServerNicSummary(bladeServer, lookup);
        assertEquals(4, summary.totalPorts());
        assertEquals(250_000L, summary.aggregateMbps());
        assertFalse(summary.usingFallbackLom());
        assertEquals(4, summary.portLines().size());
        long sfp28Lines = summary.portLines().stream().filter(l -> l.contains("25G SFP28")).count();
        long qsfp28Lines = summary.portLines().stream().filter(l -> l.contains("100G QSFP28")).count();
        assertEquals(2L, sfp28Lines, "Expected 2x 25G SFP28 lines in " + summary.portLines());
        assertEquals(2L, qsfp28Lines, "Expected 2x 100G QSFP28 lines in " + summary.portLines());

        // 2. board_blade_backplane accepts both NICs cleanly via HardwareProfileValidator.
        HardwareValidationResult bladeValidation = HardwareProfileValidator.validate(bladeServer, lookup, ScalingSnapshot.DEFAULT);
        assertTrue(bladeValidation.valid(), () -> "board_blade_backplane must accept NICs cleanly: " + bladeValidation.issues());
        DevicePortIntrospector.DeviceIntrospection bladeIntro = DevicePortIntrospector.introspectServer(701L, bladeServer, lookup);
        assertEquals(4, bladeIntro.ports().size());
        assertEquals(250_000L, bladeIntro.backplaneMbps());

        // 3. chassis_1u + board_e1_entry accepts nic_25g_dual_sfp28_lp cleanly.
        ServerHardwareComponent server1u = new ServerHardwareComponent(
                Identifier.fromNamespaceAndPath("beyondstorage", "chassis_1u"),
                Identifier.fromNamespaceAndPath("beyondstorage", "board_e1_entry"),
                List.of(ServerHardwareComponent.InstalledBlade.cpu(
                        Identifier.fromNamespaceAndPath("beyondstorage", "cpu_exon_5160")
                )),
                List.of(
                        Identifier.fromNamespaceAndPath("beyondstorage", "ram_ddr1"),
                        Identifier.fromNamespaceAndPath("beyondstorage", "ram_ddr1")
                ),
                List.of(),
                List.of(nic25),
                List.of(),
                Optional.empty(),
                List.of(),
                0
        );
        HardwareValidationResult val1u = HardwareProfileValidator.validate(server1u, lookup, ScalingSnapshot.DEFAULT);
        assertTrue(val1u.valid(), () -> "chassis_1u must accept nic_25g_dual_sfp28_lp cleanly: " + val1u.issues());
        DevicePortIntrospector.DeviceIntrospection intro1u = DevicePortIntrospector.introspectServer(702L, server1u, lookup);
        assertEquals(2, intro1u.ports().size());
        assertEquals(50_000L, intro1u.backplaneMbps());
        assertEquals(PortMediaKind.SFP_OPTICAL_OR_DAC, intro1u.ports().get(0).mediaKind());
        assertEquals(25_000L, intro1u.ports().get(0).maxMbps());
    }

    @Test
    void stackedRackColumnTopOfRackSwitchConnectsViaFloorOm4Tray() {
        NodePos a0 = NodePos.of(DIM, 0, 64, 0);
        NodePos a1 = NodePos.of(DIM, 0, 65, 0);
        NodePos a2 = NodePos.of(DIM, 0, 66, 0);
        NodePos b0 = NodePos.of(DIM, 2, 64, 0);
        NodePos b1 = NodePos.of(DIM, 2, 65, 0);
        NodePos floorTray = NodePos.of(DIM, 1, 64, 0);

        FakeTopologyGraph topo = new FakeTopologyGraph(Set.of(a0, a1, a2, b0, b1));

        CableBundleNode trayBundle = new CableBundleNode();
        trayBundle.placeStrand(0, CablePalette.FIBER_OM4_100G);
        trayBundle.getStrand(0).setLink(TrayStrand.DIR_WEST, TrayStrand.EXTERNAL_EXIT);
        trayBundle.getStrand(0).setLink(TrayStrand.DIR_EAST, TrayStrand.EXTERNAL_EXIT);
        FakeConductorGraph conductors = new FakeConductorGraph();
        conductors.putTray(floorTray, trayBundle);

        Set<NodePos> colASegments = L1PhysicalPathTracer.collectRackColumnSegments(a2, topo);
        assertEquals(Set.of(a0, a1, a2), colASegments);
        assertEquals(List.of(a0, a1, a2), new ArrayList<>(colASegments));

        // Same-column Top-Switch (y+2) <-> Server (y+0) resolves as same rack location.
        L1PhysicalPathTracer.PathResult intraRack = L1PhysicalPathTracer.traceAvailableDataPath(
                a2, a0, false, PortMediaKind.SFP_OPTICAL_OR_DAC, Set.of(), topo, conductors, null
        );
        assertTrue(intraRack.connected());
        assertEquals(L1PhysicalPathTracer.CABLE_RACK_PATCH_OPTICAL, intraRack.cableSpecId());
        assertEquals(0L, intraRack.physicalPathHash());

        // Cross-rack Top-Switch A (y+2) <-> Top-Switch B (y+1) via floor OM4 tray at y+0.
        L1PhysicalPathTracer.PathResult crossRack = L1PhysicalPathTracer.traceAvailableDataPath(
                a2, b1, false, PortMediaKind.SFP_OPTICAL_OR_DAC, Set.of(), topo, conductors, null
        );
        assertTrue(crossRack.connected(), "ToR switch at y+2 must reach peer ToR at y+1 via floor OM4 tray");
        assertEquals(CablePalette.FIBER_OM4_100G.id(), crossRack.cableSpecId());
        assertNotEquals(0L, crossRack.physicalPathHash());

        NetworkControlPlaneManager manager = new NetworkControlPlaneManager();
        long serverAId = 801L;
        long topSwAId = 802L;
        long topSwBId = 803L;

        ControlPlaneDevice serverA = new ControlPlaneDevice(
                serverAId, DeviceRole.SERVER, "SRV-ColA-Bottom", "chassis_1u",
                0, 10L, 4, true, 0L, 0L, 25_000L, 0L,
                List.of(port(serverAId, 0, "SFP0", false, PortMediaKind.SFP_OPTICAL_OR_DAC, 10_000L, false)),
                0, 0, 0
        );
        ControlPlaneDevice topSwA = new ControlPlaneDevice(
                topSwAId, DeviceRole.SWITCH, "ToR-ColA-Top", "sw_arubix_cx6100_24g_4sfpp",
                0, 12L, 14, true, 0L, 0L, 400_000L, 0L,
                List.of(
                        port(topSwAId, 0, "SFP-D1", false, PortMediaKind.SFP_OPTICAL_OR_DAC, 10_000L, false),
                        port(topSwAId, 1, "SFP-U1", true, PortMediaKind.SFP_OPTICAL_OR_DAC, 10_000L, false)
                ),
                0, 0, 0
        );
        ControlPlaneDevice topSwB = new ControlPlaneDevice(
                topSwBId, DeviceRole.SWITCH, "ToR-ColB-Top", "sw_arubix_cx6100_24g_4sfpp",
                1, 21L, 14, true, 0L, 0L, 400_000L, 0L,
                List.of(port(topSwBId, 0, "SFP-U1", true, PortMediaKind.SFP_OPTICAL_OR_DAC, 10_000L, false)),
                0, 0, 0
        );
        manager.registerDevice(serverA, a0);
        manager.registerDevice(topSwA, a2);
        manager.registerDevice(topSwB, b1);

        PhysicalPortLink srvLink = manager.patchPortsValidated(
                new PortEndpoint(topSwAId, 0), new PortEndpoint(serverAId, 0), topo, conductors, null
        );
        assertEquals(L1PhysicalPathTracer.CABLE_RACK_PATCH_OPTICAL, srvLink.cableSpecId());
        assertEquals(0L, srvLink.physicalPathHash());

        PhysicalPortLink uplLink = manager.patchPortsValidated(
                new PortEndpoint(topSwAId, 1), new PortEndpoint(topSwBId, 0), topo, conductors, null
        );
        assertEquals(CablePalette.FIBER_OM4_100G.id(), uplLink.cableSpecId());
        assertEquals(10_000L, uplLink.negotiatedMbps());

        CompiledControlPlaneSnapshot snap = manager.rebuildNow();
        assertEquals(PortOperationalStatus.UP, snap.getPortStatus(topSwAId, 0));
        assertEquals(PortOperationalStatus.UP, snap.getPortStatus(serverAId, 0));
        assertEquals(PortOperationalStatus.UP, snap.getPortStatus(topSwAId, 1));
        assertEquals(PortOperationalStatus.UP, snap.getPortStatus(topSwBId, 0));
    }

    @Test
    void multiRackDaisyChainedStandaloneOm4AllowsSequentialLinksAndBlocksReuse() {
        NodePos r0 = NodePos.of(DIM, 0, 64, 0);
        NodePos r1 = NodePos.of(DIM, 1, 64, 0);
        NodePos r2 = NodePos.of(DIM, 2, 64, 0);
        NodePos r3 = NodePos.of(DIM, 3, 64, 0);

        FakeTopologyGraph topo = new FakeTopologyGraph(Set.of(r0, r1, r2, r3));
        FakeConductorGraph conductors = new FakeConductorGraph();
        short om4 = CablePalette.FIBER_OM4_100G.paletteId();
        for (int x = 0; x <= 3; x++) {
            conductors.putStandalone(NodePos.of(DIM, x, 64, 1), om4);
        }

        NetworkControlPlaneManager manager = new NetworkControlPlaneManager();
        NodePos[] rackPositions = {r0, r1, r2, r3};
        long[] swIds = {901L, 902L, 903L, 904L};
        for (int i = 0; i < 4; i++) {
            long id = swIds[i];
            ControlPlaneDevice sw = new ControlPlaneDevice(
                    id, DeviceRole.SWITCH, "SW-Daisy-" + i, "sw_arubix_cx6100_24g_4sfpp",
                    i, i + 1L, 0, true, 0L, 0L, 400_000L, 0L,
                    List.of(
                            port(id, 0, "SFP-U1", true, PortMediaKind.SFP_OPTICAL_OR_DAC, 10_000L, false),
                            port(id, 1, "SFP-U2", true, PortMediaKind.SFP_OPTICAL_OR_DAC, 10_000L, false),
                            port(id, 2, "SFP-U3", true, PortMediaKind.SFP_OPTICAL_OR_DAC, 10_000L, false)
                    ),
                    0, 0, 0
            );
            manager.registerDevice(sw, rackPositions[i]);
        }

        PhysicalPortLink link01 = manager.patchPortsValidated(
                new PortEndpoint(swIds[0], 0), new PortEndpoint(swIds[1], 0), topo, conductors, null
        );
        PhysicalPortLink link12 = manager.patchPortsValidated(
                new PortEndpoint(swIds[1], 1), new PortEndpoint(swIds[2], 0), topo, conductors, null
        );
        PhysicalPortLink link23 = manager.patchPortsValidated(
                new PortEndpoint(swIds[2], 1), new PortEndpoint(swIds[3], 0), topo, conductors, null
        );
        assertTrue(link01.physicalMediaIntact());
        assertTrue(link12.physicalMediaIntact());
        assertTrue(link23.physicalMediaIntact());
        assertEquals(CablePalette.FIBER_OM4_100G.id(), link01.cableSpecId());
        assertEquals(CablePalette.FIBER_OM4_100G.id(), link12.cableSpecId());
        assertEquals(CablePalette.FIBER_OM4_100G.id(), link23.cableSpecId());

        CompiledControlPlaneSnapshot snap = manager.rebuildNow();
        assertEquals(PortOperationalStatus.UP, snap.getPortStatus(swIds[0], 0));
        assertEquals(PortOperationalStatus.UP, snap.getPortStatus(swIds[1], 0));
        assertEquals(PortOperationalStatus.UP, snap.getPortStatus(swIds[1], 1));
        assertEquals(PortOperationalStatus.UP, snap.getPortStatus(swIds[2], 0));
        assertEquals(PortOperationalStatus.UP, snap.getPortStatus(swIds[2], 1));
        assertEquals(PortOperationalStatus.UP, snap.getPortStatus(swIds[3], 0));

        // 2nd link over the already-reserved Rack 0 <-> Rack 1 span must be rejected.
        IllegalStateException reused = assertThrows(IllegalStateException.class, () -> manager.patchPortsValidated(
                new PortEndpoint(swIds[0], 2), new PortEndpoint(swIds[1], 2), topo, conductors, null
        ));
        assertTrue(reused.getMessage().contains("already in use"), reused.getMessage());
    }

    @Test
    void apOnTopOfStackedRackPrefersRealCat6aPoeDropOverDirectAdjacency() {
        NodePos rackBottom = NodePos.of(DIM, 0, 64, 0);
        NodePos rackTop = NodePos.of(DIM, 0, 65, 0);
        NodePos apPos = NodePos.of(DIM, 0, 66, 0);
        NodePos dropTrayBottom = NodePos.of(DIM, 1, 65, 0);
        NodePos dropTrayTop = NodePos.of(DIM, 1, 66, 0);

        // Only rackBottom and rackTop are server_rack blocks; apPos is a non-rack network node directly atop rackTop.
        TopologyGraphAccess topo = new TopologyGraphAccess() {
            private final Set<NodePos> racks = Set.of(rackBottom, rackTop);
            private final Set<NodePos> nodes = Set.of(rackBottom, rackTop, apPos);

            @Override
            public boolean isNetworkNode(NodePos pos) {
                return this.nodes.contains(pos);
            }

            @Override
            public boolean isServerRack(NodePos pos) {
                return this.racks.contains(pos);
            }

            @Override
            public @Nullable Direction getRackFacing(NodePos pos) {
                return this.racks.contains(pos) ? Direction.NORTH : null;
            }

            @Override
            public boolean rackHasCoolingTower(NodePos pos) {
                return false;
            }
        };

        CableBundleNode trayLower = new CableBundleNode();
        trayLower.placeStrand(0, CablePalette.CAT_6A_10G);
        trayLower.getStrand(0).setLink(TrayStrand.DIR_WEST, TrayStrand.EXTERNAL_EXIT);
        trayLower.getStrand(0).setLink(TrayStrand.DIR_UP, (byte) 0);

        CableBundleNode trayUpper = new CableBundleNode();
        trayUpper.placeStrand(0, CablePalette.CAT_6A_10G);
        trayUpper.getStrand(0).setLink(TrayStrand.DIR_DOWN, (byte) 0);
        trayUpper.getStrand(0).setLink(TrayStrand.DIR_WEST, TrayStrand.EXTERNAL_EXIT);

        FakeConductorGraph conductors = new FakeConductorGraph();
        conductors.putTray(dropTrayBottom, trayLower);
        conductors.putTray(dropTrayTop, trayUpper);

        L1PhysicalPathTracer.PathResult result = L1PhysicalPathTracer.traceAvailableDataPath(
                rackTop, apPos, false, PortMediaKind.RJ45_COPPER, Set.of(), topo, conductors, null
        );
        assertTrue(result.connected(), "AP atop stacked rack must connect via parallel cat_6a_10g drop");
        assertEquals(CablePalette.CAT_6A_10G.id(), result.cableSpecId(),
                "Real cat_6a_10g drop must take precedence over direct adjacency network_cable");
        assertEquals(CablePalette.CAT_6A_10G.capacityMbps(), result.maxMbps());
        assertNotEquals(0L, result.physicalPathHash());
    }

    private static FakeConductorGraph buildSingleTrayPath(CableSpec palette) {
        CableBundleNode tray1 = new CableBundleNode();
        tray1.placeStrand(0, palette);
        tray1.getStrand(0).setLink(TrayStrand.DIR_WEST, TrayStrand.EXTERNAL_EXIT);
        tray1.getStrand(0).setLink(TrayStrand.DIR_EAST, (byte) 0);

        CableBundleNode tray2 = new CableBundleNode();
        tray2.placeStrand(0, palette);
        tray2.getStrand(0).setLink(TrayStrand.DIR_WEST, (byte) 0);
        tray2.getStrand(0).setLink(TrayStrand.DIR_EAST, (byte) 0);

        CableBundleNode tray3 = new CableBundleNode();
        tray3.placeStrand(0, palette);
        tray3.getStrand(0).setLink(TrayStrand.DIR_WEST, (byte) 0);
        tray3.getStrand(0).setLink(TrayStrand.DIR_EAST, TrayStrand.EXTERNAL_EXIT);

        FakeConductorGraph graph = new FakeConductorGraph();
        graph.putTray(TRAY_1_POS, tray1);
        graph.putTray(TRAY_2_POS, tray2);
        graph.putTray(TRAY_3_POS, tray3);
        return graph;
    }
}
