package de.mts.beyondstorage.neoforge.network.controlplane;

import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.controlplane.ControlPlaneDevice;
import de.mts.beyondstorage.core.controlplane.Ipv4Cidr;
import de.mts.beyondstorage.core.controlplane.PortEndpoint;
import de.mts.beyondstorage.core.controlplane.RouteTraceResult;
import de.mts.beyondstorage.core.controlplane.RouterInterfaceBinding;
import de.mts.beyondstorage.core.controlplane.StaticRouteEntry;
import de.mts.beyondstorage.core.controlplane.SubnetDefinition;
import de.mts.beyondstorage.core.controlplane.SwitchPortConfig;
import de.mts.beyondstorage.core.controlplane.SwitchPortMode;
import de.mts.beyondstorage.core.controlplane.VlanBitset;
import de.mts.beyondstorage.core.controlplane.WirelessClientSession;
import de.mts.beyondstorage.core.controlplane.WirelessSsidConfig;
import de.mts.beyondstorage.core.routing.AclFilterMode;
import de.mts.beyondstorage.core.routing.RouterAclRule;
import de.mts.beyondstorage.core.routing.SubnetPowerBridgeConfig;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.blockentity.EnterpriseAccessPointBlockEntity;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.component.WirelessTerminalSessionComponent;
import de.mts.beyondstorage.neoforge.controlplane.NetworkControlPlaneManager;
import de.mts.beyondstorage.neoforge.controlplane.NetworkControlPlaneManager.ScannedSsid;
import de.mts.beyondstorage.neoforge.item.WirelessNetworkTerminalItem;
import de.mts.beyondstorage.neoforge.routing.RouterAclService;
import de.mts.beyondstorage.neoforge.routing.RouterSlotConfig;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * C2S generic action payload for the BeyondOS Network, Routing, ACL, Wireless, and Route Trace control plane.
 */
public record ControlPlaneActionPayload(
        byte action,
        long idA,
        long idB,
        int intA,
        int intB,
        int intC,
        int intD,
        long longA,
        boolean flagA,
        String textA,
        String textB,
        List<Integer> intList,
        List<String> stringList
) implements CustomPacketPayload {
    public static final byte REQUEST_DELTA = 0;
    public static final byte PATCH_PORTS = 1;
    public static final byte UNPATCH_LINK = 2;
    public static final byte UNPATCH_PORT = 3;
    public static final byte AUTO_PATCH_RACK_COLUMN = 4;
    public static final byte SET_SWITCH_PORT_CONFIG = 5;
    public static final byte SET_DEVICE_STATIC_IP = 6;
    public static final byte CLEAR_DEVICE_STATIC_IP = 7;
    public static final byte UPSERT_SUBNET = 8;
    public static final byte DELETE_SUBNET = 9;
    public static final byte BIND_ROUTER_INTERFACE = 10;
    public static final byte UPSERT_STATIC_ROUTE = 11;
    public static final byte DELETE_STATIC_ROUTE = 12;
    public static final byte UPSERT_ACL_RULE = 13;
    public static final byte DELETE_ACL_RULE = 14;
    public static final byte REORDER_ACL_RULE = 15;
    public static final byte SET_POWER_BRIDGE = 16;
    public static final byte UPSERT_SSID = 17;
    public static final byte DELETE_SSID = 18;
    public static final byte TOGGLE_AP_DIM_RELAY = 19;
    public static final byte SCAN_NEARBY_SSIDS = 20;
    public static final byte CONNECT_WIRELESS_CLIENT = 21;
    public static final byte DISCONNECT_WIRELESS_CLIENT = 22;
    public static final byte REQUEST_ROUTE_TRACE = 23;

    public static final int PORT_FLAG_TRUNK = 1;
    public static final int PORT_FLAG_POE_ENABLED = 2;

    private static final int MAX_TEXT_LEN = 128;
    private static final int MAX_INT_LIST = 4096;
    private static final int MAX_STRING_LIST = 64;
    private static final Comparator<RouterAclRule> ACL_PRIORITY_SORT =
            Comparator.comparingInt(RouterAclRule::priority).thenComparingInt(RouterAclRule::ruleId);

    public static final CustomPacketPayload.Type<ControlPlaneActionPayload> TYPE =
            new CustomPacketPayload.Type<>(
                    Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "control_plane_action")
            );

    public static final StreamCodec<FriendlyByteBuf, ControlPlaneActionPayload> STREAM_CODEC =
            StreamCodec.of(ControlPlaneActionPayload::encode, ControlPlaneActionPayload::decode);

    public ControlPlaneActionPayload {
        textA = clampText(textA);
        textB = clampText(textB);
        intList = (intList == null || intList.isEmpty())
                ? List.of()
                : List.copyOf(intList.size() > MAX_INT_LIST ? intList.subList(0, MAX_INT_LIST) : intList);
        if (stringList == null || stringList.isEmpty()) {
            stringList = List.of();
        } else {
            int count = Math.min(stringList.size(), MAX_STRING_LIST);
            List<String> clean = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                clean.add(clampText(stringList.get(i)));
            }
            stringList = List.copyOf(clean);
        }
    }

    // -------------------------------------------------------------------------
    // Static factories
    // -------------------------------------------------------------------------

    public static ControlPlaneActionPayload requestDelta() {
        return new ControlPlaneActionPayload(REQUEST_DELTA, 0L, 0L, 0, 0, 0, 0, 0L, false, "", "", List.of(), List.of());
    }

    public static ControlPlaneActionPayload patchPorts(
            long deviceA,
            int portA,
            long deviceB,
            int portB,
            String cableSpecId,
            long cableMaxMbps
    ) {
        return new ControlPlaneActionPayload(
                PATCH_PORTS, deviceA, deviceB, portA, portB, 0, 0, cableMaxMbps, false, cableSpecId, "", List.of(), List.of()
        );
    }

    public static ControlPlaneActionPayload unpatchLink(long linkId) {
        return new ControlPlaneActionPayload(UNPATCH_LINK, linkId, 0L, 0, 0, 0, 0, 0L, false, "", "", List.of(), List.of());
    }

    public static ControlPlaneActionPayload unpatchPort(long deviceNodeId, int portIndex) {
        return new ControlPlaneActionPayload(UNPATCH_PORT, deviceNodeId, 0L, portIndex, 0, 0, 0, 0L, false, "", "", List.of(), List.of());
    }

    public static ControlPlaneActionPayload autoPatchRackColumn(int rackColumnIndex) {
        return new ControlPlaneActionPayload(AUTO_PATCH_RACK_COLUMN, 0L, 0L, rackColumnIndex, 0, 0, 0, 0L, false, "", "", List.of(), List.of());
    }

    public static ControlPlaneActionPayload setSwitchPortConfig(
            long deviceNodeId,
            int portIndex,
            boolean adminEnabled,
            boolean trunkMode,
            int nativeOrAccessVlan,
            int lagGroupId,
            boolean poeEnabled,
            List<Integer> allowedVlanIds
    ) {
        int portFlags = (trunkMode ? PORT_FLAG_TRUNK : 0) | (poeEnabled ? PORT_FLAG_POE_ENABLED : 0);
        return new ControlPlaneActionPayload(
                SET_SWITCH_PORT_CONFIG,
                deviceNodeId,
                0L,
                portIndex,
                nativeOrAccessVlan,
                lagGroupId,
                portFlags,
                0L,
                adminEnabled,
                "",
                "",
                allowedVlanIds == null ? List.of() : allowedVlanIds,
                List.of()
        );
    }

    public static ControlPlaneActionPayload setDeviceStaticIp(
            long deviceNodeId,
            int ipv4,
            int prefixLength,
            int gatewayIpv4
    ) {
        return new ControlPlaneActionPayload(
                SET_DEVICE_STATIC_IP, deviceNodeId, 0L, ipv4, prefixLength, gatewayIpv4, 0, 0L, false, "", "", List.of(), List.of()
        );
    }

    public static ControlPlaneActionPayload clearDeviceStaticIp(long deviceNodeId) {
        return new ControlPlaneActionPayload(
                CLEAR_DEVICE_STATIC_IP, deviceNodeId, 0L, 0, 0, 0, 0, 0L, false, "", "", List.of(), List.of()
        );
    }

    public static ControlPlaneActionPayload upsertSubnet(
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
        return new ControlPlaneActionPayload(
                UPSERT_SUBNET,
                subnetId,
                Integer.toUnsignedLong(dhcpRangeStart),
                vlanId,
                networkIpv4,
                prefixLength,
                gatewayIpv4,
                Integer.toUnsignedLong(dhcpRangeEnd),
                dhcpEnabled,
                name,
                "",
                List.of(),
                List.of()
        );
    }

    public static ControlPlaneActionPayload deleteSubnet(int subnetId) {
        return new ControlPlaneActionPayload(
                DELETE_SUBNET, 0L, 0L, subnetId, 0, 0, 0, 0L, false, "", "", List.of(), List.of()
        );
    }

    public static ControlPlaneActionPayload bindRouterInterface(
            long routerNodeId,
            int portIndex,
            int vlanId,
            int subnetId,
            boolean subInterfaceSvi
    ) {
        return new ControlPlaneActionPayload(
                BIND_ROUTER_INTERFACE, routerNodeId, 0L, portIndex, vlanId, subnetId, 0, 0L, subInterfaceSvi, "", "", List.of(), List.of()
        );
    }

    public static ControlPlaneActionPayload upsertStaticRoute(
            int routeId,
            long routerNodeId,
            int destinationNetworkIpv4,
            int prefixLength,
            int nextHopIpv4,
            int metric,
            boolean enabled
    ) {
        return new ControlPlaneActionPayload(
                UPSERT_STATIC_ROUTE,
                routerNodeId,
                0L,
                routeId,
                destinationNetworkIpv4,
                prefixLength,
                metric,
                Integer.toUnsignedLong(nextHopIpv4),
                enabled,
                "",
                "",
                List.of(),
                List.of()
        );
    }

    public static ControlPlaneActionPayload deleteStaticRoute(int routeId) {
        return new ControlPlaneActionPayload(
                DELETE_STATIC_ROUTE, 0L, 0L, routeId, 0, 0, 0, 0L, false, "", "", List.of(), List.of()
        );
    }

    public static ControlPlaneActionPayload upsertAclRule(long routerNodeId, RouterAclRule rule) {
        return upsertAclRule(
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
        );
    }

    public static ControlPlaneActionPayload upsertAclRule(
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
        int packedVlans = (sourceVlanId & 0xFFFF) | ((targetVlanId & 0xFFFF) << 16);
        return new ControlPlaneActionPayload(
                UPSERT_ACL_RULE,
                routerNodeId,
                Math.max(0L, bandwidthCapMbps),
                ruleId,
                priority,
                packedVlans,
                permissionMask,
                filterModeCode,
                enabled,
                "",
                "",
                List.of(),
                itemFilterIds == null ? List.of() : itemFilterIds
        );
    }

    public static ControlPlaneActionPayload deleteAclRule(long routerNodeId, int ruleId) {
        return new ControlPlaneActionPayload(
                DELETE_ACL_RULE, routerNodeId, 0L, ruleId, 0, 0, 0, 0L, false, "", "", List.of(), List.of()
        );
    }

    public static ControlPlaneActionPayload reorderAclRule(long routerNodeId, int ruleId, boolean moveUp) {
        return new ControlPlaneActionPayload(
                REORDER_ACL_RULE, routerNodeId, 0L, ruleId, 0, 0, 0, 0L, moveUp, "", "", List.of(), List.of()
        );
    }

    public static ControlPlaneActionPayload setPowerBridge(
            long routerNodeId,
            boolean enabled,
            int sourceVlanId,
            int targetVlanId,
            long maxTransferFePerTick
    ) {
        return new ControlPlaneActionPayload(
                SET_POWER_BRIDGE,
                routerNodeId,
                0L,
                sourceVlanId,
                targetVlanId,
                0,
                0,
                Math.max(0L, maxTransferFePerTick),
                enabled,
                "",
                "",
                List.of(),
                List.of()
        );
    }

    public static ControlPlaneActionPayload upsertSsid(
            int ssidId,
            long apDeviceNodeId,
            String ssidName,
            int vlanId,
            long maxBandwidthMbps,
            String passcodeOptional,
            boolean enabled
    ) {
        return new ControlPlaneActionPayload(
                UPSERT_SSID,
                apDeviceNodeId,
                0L,
                ssidId,
                vlanId,
                0,
                0,
                Math.max(0L, maxBandwidthMbps),
                enabled,
                ssidName,
                passcodeOptional,
                List.of(),
                List.of()
        );
    }

    public static ControlPlaneActionPayload deleteSsid(int ssidId) {
        return new ControlPlaneActionPayload(
                DELETE_SSID, 0L, 0L, ssidId, 0, 0, 0, 0L, false, "", "", List.of(), List.of()
        );
    }

    public static ControlPlaneActionPayload toggleApDimRelay(long apDeviceNodeId, boolean enabled) {
        return new ControlPlaneActionPayload(
                TOGGLE_AP_DIM_RELAY, apDeviceNodeId, 0L, 0, 0, 0, 0, 0L, enabled, "", "", List.of(), List.of()
        );
    }

    public static ControlPlaneActionPayload scanNearbySsids(String optionalPasscode) {
        return new ControlPlaneActionPayload(
                SCAN_NEARBY_SSIDS, 0L, 0L, 0, 0, 0, 0, 0L, false, optionalPasscode, "", List.of(), List.of()
        );
    }

    public static ControlPlaneActionPayload connectWirelessClient(
            int ssidId,
            String passcodeOptional,
            String clientName
    ) {
        return new ControlPlaneActionPayload(
                CONNECT_WIRELESS_CLIENT, 0L, 0L, ssidId, 0, 0, 0, 0L, false, passcodeOptional, clientName, List.of(), List.of()
        );
    }

    public static ControlPlaneActionPayload disconnectWirelessClient(long clientSessionId) {
        return new ControlPlaneActionPayload(
                DISCONNECT_WIRELESS_CLIENT, clientSessionId, 0L, 0, 0, 0, 0, 0L, false, "", "", List.of(), List.of()
        );
    }

    public static ControlPlaneActionPayload requestRouteTrace(
            long srcDeviceNodeId,
            long dstDeviceNodeId,
            int requiredPermissionBit,
            int keyIndex,
            String optionalItemId
    ) {
        return new ControlPlaneActionPayload(
                REQUEST_ROUTE_TRACE,
                srcDeviceNodeId,
                dstDeviceNodeId,
                requiredPermissionBit,
                keyIndex,
                0,
                0,
                0L,
                false,
                optionalItemId,
                "",
                List.of(),
                List.of()
        );
    }

    // -------------------------------------------------------------------------
    // StreamCodec
    // -------------------------------------------------------------------------

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(FriendlyByteBuf buf, ControlPlaneActionPayload p) {
        buf.writeByte(p.action);
        ByteBufCodecs.VAR_LONG.encode(buf, p.idA);
        ByteBufCodecs.VAR_LONG.encode(buf, p.idB);
        ByteBufCodecs.VAR_INT.encode(buf, p.intA);
        ByteBufCodecs.VAR_INT.encode(buf, p.intB);
        ByteBufCodecs.VAR_INT.encode(buf, p.intC);
        ByteBufCodecs.VAR_INT.encode(buf, p.intD);
        ByteBufCodecs.VAR_LONG.encode(buf, p.longA);
        buf.writeBoolean(p.flagA);
        ByteBufCodecs.STRING_UTF8.encode(buf, p.textA);
        ByteBufCodecs.STRING_UTF8.encode(buf, p.textB);
        ByteBufCodecs.VAR_INT.encode(buf, p.intList.size());
        for (Integer value : p.intList) {
            ByteBufCodecs.VAR_INT.encode(buf, value == null ? 0 : value);
        }
        ByteBufCodecs.VAR_INT.encode(buf, p.stringList.size());
        for (String value : p.stringList) {
            ByteBufCodecs.STRING_UTF8.encode(buf, value == null ? "" : value);
        }
    }

    public static ControlPlaneActionPayload decode(FriendlyByteBuf buf) {
        byte action = buf.readByte();
        long idA = ByteBufCodecs.VAR_LONG.decode(buf);
        long idB = ByteBufCodecs.VAR_LONG.decode(buf);
        int intA = ByteBufCodecs.VAR_INT.decode(buf);
        int intB = ByteBufCodecs.VAR_INT.decode(buf);
        int intC = ByteBufCodecs.VAR_INT.decode(buf);
        int intD = ByteBufCodecs.VAR_INT.decode(buf);
        long longA = ByteBufCodecs.VAR_LONG.decode(buf);
        boolean flagA = buf.readBoolean();
        String textA = ByteBufCodecs.STRING_UTF8.decode(buf);
        String textB = ByteBufCodecs.STRING_UTF8.decode(buf);
        int intCount = Math.min(Math.max(0, ByteBufCodecs.VAR_INT.decode(buf)), MAX_INT_LIST);
        List<Integer> intList = (intCount == 0) ? List.of() : new ArrayList<>(intCount);
        for (int i = 0; i < intCount; i++) {
            intList.add(ByteBufCodecs.VAR_INT.decode(buf));
        }
        int strCount = Math.min(Math.max(0, ByteBufCodecs.VAR_INT.decode(buf)), MAX_STRING_LIST);
        List<String> stringList = (strCount == 0) ? List.of() : new ArrayList<>(strCount);
        for (int i = 0; i < strCount; i++) {
            stringList.add(ByteBufCodecs.STRING_UTF8.decode(buf));
        }
        return new ControlPlaneActionPayload(
                action, idA, idB, intA, intB, intC, intD, longA, flagA, textA, textB, intList, stringList
        );
    }

    // -------------------------------------------------------------------------
    // Server handler
    // -------------------------------------------------------------------------

    public static void handleOnServer(ControlPlaneActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime == null) {
                return;
            }
            NetworkControlPlaneManager manager = runtime.getControlPlaneManager();
            try {
                dispatch(player, runtime, manager, payload);
            } catch (RuntimeException ex) {
                String msg = safeMessage(ex);
                BeyondStorageMod.LOGGER.warn("Control-plane action {} failed: {}", payload.action, ex.getMessage());
                player.sendOverlayMessage(
                        Component.literal("Control plane error: " + msg).withColor(UiTokens.STATUS_CRIMSON)
                );
                ControlPlaneDeltaPayload.sendToPlayerWithNotice(player, manager, msg, true);
            }
        });
    }

    private static void dispatch(
            ServerPlayer player,
            BeyondStorageRuntimeManager runtime,
            NetworkControlPlaneManager manager,
            ControlPlaneActionPayload p
    ) {
        switch (p.action) {
            case REQUEST_DELTA -> {
                ControlPlaneDeltaPayload.sendToPlayer(player, manager, null);
            }
            case PATCH_PORTS -> {
                var link = manager.patchPortsValidated(
                        new PortEndpoint(p.idA, p.intA),
                        new PortEndpoint(p.idB, p.intB),
                        runtime.getWorldAccess(),
                        runtime.getConductorAccess(),
                        null
                );
                manager.rebuildNow();
                String speed = (link.negotiatedMbps() >= 1000L)
                        ? ((link.negotiatedMbps() / 1000L) + "G")
                        : (link.negotiatedMbps() + "M");
                ControlPlaneDeltaPayload.sendToPlayerWithNotice(
                        player, manager, "Patched " + speed + " link #" + link.linkId(), false
                );
            }
            case UNPATCH_LINK -> {
                manager.unpatchLink(p.idA);
                rebuildAndPush(player, manager);
            }
            case UNPATCH_PORT -> {
                manager.unpatchPort(p.idA, p.intA);
                rebuildAndPush(player, manager);
            }
            case AUTO_PATCH_RACK_COLUMN -> {
                var created = manager.autoPatchRackColumn(p.intA);
                manager.rebuildNow();
                String notice = created.isEmpty()
                        ? "No free compatible ports to auto-patch"
                        : ("Auto-patched " + created.size() + " intra-rack link(s)");
                ControlPlaneDeltaPayload.sendToPlayerWithNotice(player, manager, notice, false);
            }
            case SET_SWITCH_PORT_CONFIG -> {
                boolean trunkMode = (p.intD & PORT_FLAG_TRUNK) != 0;
                boolean poeEnabled = (p.intD & PORT_FLAG_POE_ENABLED) != 0;
                int nativeVlan = Math.clamp(p.intB, VlanBitset.MIN_VLAN_ID, VlanBitset.MAX_VLAN_ID);
                long[] bitset;
                if (!trunkMode) {
                    bitset = VlanBitset.singleVlan(nativeVlan);
                } else if (p.intList.isEmpty()) {
                    bitset = VlanBitset.allVlans();
                } else {
                    bitset = new long[VlanBitset.ARRAY_LENGTH];
                    for (Integer vlan : p.intList) {
                        if (vlan != null && VlanBitset.isValidVlan(vlan)) {
                            VlanBitset.set(bitset, vlan);
                        }
                    }
                }
                SwitchPortConfig cfg = new SwitchPortConfig(
                        Math.max(0, p.intA),
                        p.flagA,
                        trunkMode ? SwitchPortMode.TRUNK : SwitchPortMode.ACCESS,
                        nativeVlan,
                        bitset,
                        Math.max(0, p.intC),
                        poeEnabled
                );
                manager.setSwitchPortConfig(p.idA, cfg);
                rebuildAndPush(player, manager);
            }
            case SET_DEVICE_STATIC_IP -> {
                manager.setDeviceStaticIp(p.idA, p.intA, Math.clamp(p.intB, 0, 32), p.intC);
                rebuildAndPush(player, manager);
            }
            case CLEAR_DEVICE_STATIC_IP -> {
                manager.clearDeviceStaticIp(p.idA);
                rebuildAndPush(player, manager);
            }
            case UPSERT_SUBNET -> {
                SubnetDefinition subnet = new SubnetDefinition(
                        (int) Math.max(0L, p.idA),
                        p.textA,
                        p.intA,
                        p.intB,
                        p.intC,
                        p.intD,
                        p.flagA,
                        (int) p.idB,
                        (int) p.longA
                );
                manager.upsertSubnet(subnet);
                rebuildAndPush(player, manager);
            }
            case DELETE_SUBNET -> {
                manager.deleteSubnet(p.intA);
                rebuildAndPush(player, manager);
            }
            case BIND_ROUTER_INTERFACE -> {
                manager.bindRouterInterface(new RouterInterfaceBinding(
                        p.idA,
                        Math.max(0, p.intA),
                        p.intB,
                        Math.max(0, p.intC),
                        p.flagA
                ));
                rebuildAndPush(player, manager);
            }
            case UPSERT_STATIC_ROUTE -> {
                StaticRouteEntry route = new StaticRouteEntry(
                        Math.max(0, p.intA),
                        p.idA,
                        p.intB,
                        p.intC,
                        (int) p.longA,
                        Math.max(0, p.intD),
                        p.flagA
                );
                manager.upsertStaticRoute(route);
                rebuildAndPush(player, manager);
            }
            case DELETE_STATIC_ROUTE -> {
                manager.deleteStaticRoute(p.intA);
                rebuildAndPush(player, manager);
            }
            case UPSERT_ACL_RULE -> {
                handleUpsertAclRule(manager, p);
                rebuildAndPush(player, manager);
            }
            case DELETE_ACL_RULE -> {
                handleDeleteAclRule(manager, p.idA, p.intA);
                rebuildAndPush(player, manager);
            }
            case REORDER_ACL_RULE -> {
                handleReorderAclRule(manager, p.idA, p.intA, p.flagA);
                rebuildAndPush(player, manager);
            }
            case SET_POWER_BRIDGE -> {
                SubnetPowerBridgeConfig bridge = new SubnetPowerBridgeConfig(
                        p.flagA,
                        RouterSlotConfig.clampVlan(p.intA),
                        RouterSlotConfig.clampVlan(p.intB),
                        Math.max(0L, p.longA)
                );
                RouterAclService aclService = runtime.getRouterAclService();
                RouterSlotConfig current = aclService.getConfig(p.idA);
                RouterSlotConfig next = new RouterSlotConfig(current.rules(), bridge);
                ControlPlaneDevice dev = manager.getDevice(p.idA);
                long l3Mbps = (dev != null && dev.l3ThroughputMbps() > 0L)
                        ? dev.l3ThroughputMbps()
                        : RouterAclService.resolveRouterL3ThroughputMbps(dev == null ? null : dev.modelId());
                List<Integer> activeVlans = new ArrayList<>();
                for (SubnetDefinition s : manager.getSubnets()) {
                    activeVlans.add(s.vlanId());
                }
                aclService.updateRouterConfig(p.idA, next, l3Mbps, activeVlans, List.of());
                rebuildAndPush(player, manager);
            }
            case UPSERT_SSID -> {
                WirelessSsidConfig ssid = new WirelessSsidConfig(
                        Math.max(0, p.intA),
                        p.idA,
                        p.textA,
                        p.intB,
                        Math.max(0L, p.longA),
                        p.textB,
                        p.flagA
                );
                manager.upsertWirelessSsid(ssid);
                rebuildAndPush(player, manager);
            }
            case DELETE_SSID -> {
                manager.deleteWirelessSsid(p.intA);
                rebuildAndPush(player, manager);
            }
            case TOGGLE_AP_DIM_RELAY -> {
                NodePos apPos = manager.getDevicePosition(p.idA);
                if (apPos != null) {
                    ServerLevel level = player.level().getServer().getLevel(apPos.toDimensionKey());
                    if (level != null && level.isLoaded(apPos.toBlockPos())
                            && level.getBlockEntity(apPos.toBlockPos()) instanceof EnterpriseAccessPointBlockEntity apBe) {
                        apBe.setInterDimensionalRelay(p.flagA);
                    }
                }
                rebuildAndPush(player, manager);
            }
            case SCAN_NEARBY_SSIDS -> {
                String dimId = player.level().dimension().identifier().toString();
                List<ScannedSsid> scanned = manager.scanNearbySsids(
                        dimId, player.getX(), player.getY(), player.getZ(), p.textA
                );
                List<ControlPlaneDeltaPayload.NearbySsidEntry> entries = new ArrayList<>(scanned.size());
                for (ScannedSsid s : scanned) {
                    entries.add(ControlPlaneDeltaPayload.NearbySsidEntry.fromScanned(s));
                }
                ControlPlaneDeltaPayload.sendToPlayer(player, manager, entries);
            }
            case CONNECT_WIRELESS_CLIENT -> {
                handleConnectWirelessClient(player, manager, p.intA, p.textA, p.textB);
                rebuildAndPush(player, manager);
            }
            case DISCONNECT_WIRELESS_CLIENT -> {
                handleDisconnectWirelessClient(player, manager, p.idA);
                rebuildAndPush(player, manager);
            }
            case REQUEST_ROUTE_TRACE -> {
                RouteTraceResult result = manager.getActiveSnapshot().traceRoute(
                        p.idA, p.idB, p.intA, p.intB, p.textA
                );
                PacketDistributor.sendToPlayer(player, RouteTraceResultPayload.fromResult(p.idA, p.idB, result));
            }
            default -> {
                BeyondStorageMod.LOGGER.warn("Unknown control-plane action: {}", p.action);
            }
        }
    }

    private static void rebuildAndPush(ServerPlayer player, NetworkControlPlaneManager manager) {
        manager.rebuildNow();
        ControlPlaneDeltaPayload.sendToPlayer(player, manager, null);
    }

    private static void handleUpsertAclRule(NetworkControlPlaneManager manager, ControlPlaneActionPayload p) {
        long routerNodeId = p.idA;
        List<RouterAclRule> existing = manager.buildInput().routerAclRules().getOrDefault(routerNodeId, List.of());
        List<RouterAclRule> updated = new ArrayList<>(existing);
        int ruleId = p.intA;
        if (ruleId <= 0) {
            int maxId = 0;
            for (RouterAclRule r : existing) {
                if (r.ruleId() > maxId) {
                    maxId = r.ruleId();
                }
            }
            ruleId = maxId + 1;
        }
        int srcVlan = p.intC & 0xFFFF;
        int dstVlan = (p.intC >>> 16) & 0xFFFF;
        RouterAclRule nextRule = RouterSlotConfig.sanitizeRule(new RouterAclRule(
                ruleId,
                p.intB,
                p.flagA,
                srcVlan,
                dstVlan,
                p.intD,
                AclFilterMode.fromCode((byte) p.longA),
                p.stringList,
                Math.max(0L, p.idB)
        ));
        boolean replaced = false;
        for (int i = 0; i < updated.size(); i++) {
            if (updated.get(i).ruleId() == ruleId) {
                updated.set(i, nextRule);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            updated.add(nextRule);
        }
        updated.sort(ACL_PRIORITY_SORT);
        manager.upsertRouterAclRules(routerNodeId, updated);
    }

    private static void handleDeleteAclRule(NetworkControlPlaneManager manager, long routerNodeId, int ruleId) {
        List<RouterAclRule> existing = manager.buildInput().routerAclRules().getOrDefault(routerNodeId, List.of());
        if (existing.isEmpty()) {
            return;
        }
        List<RouterAclRule> updated = new ArrayList<>(existing.size());
        for (RouterAclRule r : existing) {
            if (r.ruleId() != ruleId) {
                updated.add(r);
            }
        }
        manager.upsertRouterAclRules(routerNodeId, updated);
    }

    private static void handleReorderAclRule(
            NetworkControlPlaneManager manager,
            long routerNodeId,
            int ruleId,
            boolean moveUp
    ) {
        List<RouterAclRule> existing = manager.buildInput().routerAclRules().getOrDefault(routerNodeId, List.of());
        if (existing.size() < 2) {
            return;
        }
        List<RouterAclRule> sorted = new ArrayList<>(existing);
        sorted.sort(ACL_PRIORITY_SORT);
        int idx = -1;
        for (int i = 0; i < sorted.size(); i++) {
            if (sorted.get(i).ruleId() == ruleId) {
                idx = i;
                break;
            }
        }
        int swapIdx = moveUp ? (idx - 1) : (idx + 1);
        if (idx < 0 || swapIdx < 0 || swapIdx >= sorted.size()) {
            return;
        }
        RouterAclRule moving = sorted.get(idx);
        RouterAclRule other = sorted.get(swapIdx);
        sorted.set(idx, other);
        sorted.set(swapIdx, moving);
        List<RouterAclRule> renumbered = new ArrayList<>(sorted.size());
        for (int i = 0; i < sorted.size(); i++) {
            renumbered.add(sorted.get(i).withPriority((i + 1) * 10));
        }
        manager.upsertRouterAclRules(routerNodeId, renumbered);
    }

    private static void handleConnectWirelessClient(
            ServerPlayer player,
            NetworkControlPlaneManager manager,
            int ssidId,
            String passcode,
            String clientName
    ) {
        WirelessSsidConfig target = null;
        for (WirelessSsidConfig cfg : manager.buildInput().wirelessSsids()) {
            if (cfg.ssidId() == ssidId) {
                target = cfg;
                break;
            }
        }
        if (target == null || !target.enabled()) {
            throw new IllegalStateException("SSID unavailable or disabled");
        }
        if (!target.passcodeOptional().isEmpty() && !target.passcodeOptional().equals(passcode)) {
            throw new IllegalArgumentException("Invalid SSID passcode");
        }

        String dimId = player.level().dimension().identifier().toString();
        ScannedSsid matchedScan = null;
        for (ScannedSsid s : manager.scanNearbySsids(dimId, player.getX(), player.getY(), player.getZ(), passcode)) {
            if (s.ssidId() == ssidId) {
                matchedScan = s;
                break;
            }
        }
        if (matchedScan == null) {
            throw new IllegalStateException("Access Point out of range or offline");
        }

        int assignedIp = 0;
        int prefixLen = 0;
        int gatewayIp = 0;
        SubnetDefinition subnet = null;
        for (SubnetDefinition candidate : manager.getSubnets()) {
            if (candidate.vlanId() == target.vlanId()) {
                subnet = candidate;
                break;
            }
        }
        if (subnet != null) {
            prefixLen = subnet.prefixLength();
            gatewayIp = subnet.gatewayIpv4();
            if (subnet.dhcpEnabled()) {
                assignedIp = allocateNextWirelessIp(manager, subnet);
            }
        }

        String safeClient = (clientName == null || clientName.isBlank()) ? player.getScoreboardName() : clientName;
        WirelessClientSession session = manager.connectWirelessClient(new WirelessClientSession(
                0L,
                safeClient,
                target.apDeviceNodeId(),
                target.ssidId(),
                target.vlanId(),
                assignedIp,
                matchedScan.rssiDbm(),
                matchedScan.signalBars(),
                matchedScan.interDimensional()
        ));

        ItemStack terminal = findHeldWirelessTerminal(player);
        if (!terminal.isEmpty()) {
            WirelessNetworkTerminalItem.setSession(terminal, new WirelessTerminalSessionComponent(
                    session.apDeviceNodeId(),
                    session.ssidId(),
                    target.ssidName(),
                    session.vlanId(),
                    session.assignedIpv4(),
                    prefixLen,
                    gatewayIp,
                    passcode == null ? "" : passcode
            ));
        }

        String ipText = (session.assignedIpv4() != 0) ? Ipv4Cidr.format(session.assignedIpv4()) : "No-DHCP";
        player.sendOverlayMessage(
                Component.literal("Connected to " + target.ssidName() + " | VLAN " + target.vlanId() + " | " + ipText)
                        .withColor(UiTokens.ACCENT_CYAN)
        );
    }

    private static void handleDisconnectWirelessClient(
            ServerPlayer player,
            NetworkControlPlaneManager manager,
            long clientSessionId
    ) {
        if (clientSessionId > 0L) {
            manager.disconnectWirelessClient(clientSessionId);
        }
        ItemStack terminal = findHeldWirelessTerminal(player);
        if (!terminal.isEmpty()) {
            WirelessNetworkTerminalItem.setSession(terminal, WirelessTerminalSessionComponent.DISCONNECTED);
        }
        player.sendOverlayMessage(
                Component.literal("Wireless client disconnected").withColor(UiTokens.STATUS_AMBER)
        );
    }

    private static int allocateNextWirelessIp(NetworkControlPlaneManager manager, SubnetDefinition subnet) {
        Set<Integer> used = new java.util.HashSet<>();
        used.add(subnet.gatewayIpv4());
        for (de.mts.beyondstorage.core.controlplane.CompiledIpLease lease : manager.getActiveSnapshot().getIpLeases()) {
            if (lease.subnetId() == subnet.subnetId() && lease.ipv4() != 0) {
                used.add(lease.ipv4());
            }
        }
        for (WirelessClientSession client : manager.buildInput().wirelessClients()) {
            if (client.vlanId() == subnet.vlanId() && client.assignedIpv4() != 0) {
                used.add(client.assignedIpv4());
            }
        }
        long start = Integer.toUnsignedLong(subnet.dhcpRangeStart());
        long end = Integer.toUnsignedLong(subnet.dhcpRangeEnd());
        for (long candidate = start; candidate <= end; candidate++) {
            int ip = (int) candidate;
            if (!used.contains(ip) && Ipv4Cidr.isValidHost(subnet.networkIpv4(), subnet.prefixLength(), ip)) {
                return ip;
            }
        }
        return 0;
    }

    private static ItemStack findHeldWirelessTerminal(ServerPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof WirelessNetworkTerminalItem) {
            return main;
        }
        ItemStack off = player.getOffhandItem();
        if (off.getItem() instanceof WirelessNetworkTerminalItem) {
            return off;
        }
        return ItemStack.EMPTY;
    }

    private static String clampText(@Nullable String raw) {
        if (raw == null) {
            return "";
        }
        return raw.length() > MAX_TEXT_LEN ? raw.substring(0, MAX_TEXT_LEN) : raw;
    }

    private static String safeMessage(RuntimeException ex) {
        String msg = ex.getMessage();
        if (msg == null || msg.isBlank()) {
            return ex.getClass().getSimpleName();
        }
        return msg.length() > 128 ? msg.substring(0, 128) : msg;
    }
}
