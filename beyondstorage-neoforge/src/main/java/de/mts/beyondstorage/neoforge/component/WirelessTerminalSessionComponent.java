package de.mts.beyondstorage.neoforge.component;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.mts.beyondstorage.core.controlplane.Ipv4Cidr;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Immutable wireless session metadata persisted on {@code wireless_network_terminal} items.
 */
public record WirelessTerminalSessionComponent(
        long connectedApDeviceNodeId,
        int connectedSsidId,
        String connectedSsidName,
        int connectedVlanId,
        int assignedIpv4,
        int assignedPrefixLen,
        int gatewayIpv4,
        String passcodeCache
) {
    public static final WirelessTerminalSessionComponent DISCONNECTED =
            new WirelessTerminalSessionComponent(0L, -1, "", 0, 0, 0, 0, "");

    public static final Codec<WirelessTerminalSessionComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.LONG.optionalFieldOf("connected_ap_device_node_id", 0L)
                    .forGetter(WirelessTerminalSessionComponent::connectedApDeviceNodeId),
            Codec.INT.optionalFieldOf("connected_ssid_id", -1)
                    .forGetter(WirelessTerminalSessionComponent::connectedSsidId),
            Codec.STRING.optionalFieldOf("connected_ssid_name", "")
                    .forGetter(WirelessTerminalSessionComponent::connectedSsidName),
            Codec.INT.optionalFieldOf("connected_vlan_id", 0)
                    .forGetter(WirelessTerminalSessionComponent::connectedVlanId),
            Codec.INT.optionalFieldOf("assigned_ipv4", 0)
                    .forGetter(WirelessTerminalSessionComponent::assignedIpv4),
            Codec.INT.optionalFieldOf("assigned_prefix_len", 0)
                    .forGetter(WirelessTerminalSessionComponent::assignedPrefixLen),
            Codec.INT.optionalFieldOf("gateway_ipv4", 0)
                    .forGetter(WirelessTerminalSessionComponent::gatewayIpv4),
            Codec.STRING.optionalFieldOf("passcode_cache", "")
                    .forGetter(WirelessTerminalSessionComponent::passcodeCache)
    ).apply(instance, WirelessTerminalSessionComponent::new));

    public static final StreamCodec<ByteBuf, WirelessTerminalSessionComponent> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public WirelessTerminalSessionComponent decode(ByteBuf buf) {
            long apNodeId = ByteBufCodecs.VAR_LONG.decode(buf);
            int ssidId = ByteBufCodecs.VAR_INT.decode(buf);
            String ssidName = ByteBufCodecs.STRING_UTF8.decode(buf);
            int vlanId = ByteBufCodecs.VAR_INT.decode(buf);
            int assignedIp = ByteBufCodecs.VAR_INT.decode(buf);
            int prefixLen = ByteBufCodecs.VAR_INT.decode(buf);
            int gatewayIp = ByteBufCodecs.VAR_INT.decode(buf);
            String passcode = ByteBufCodecs.STRING_UTF8.decode(buf);
            return new WirelessTerminalSessionComponent(
                    apNodeId, ssidId, ssidName, vlanId, assignedIp, prefixLen, gatewayIp, passcode
            );
        }

        @Override
        public void encode(ByteBuf buf, WirelessTerminalSessionComponent value) {
            ByteBufCodecs.VAR_LONG.encode(buf, value.connectedApDeviceNodeId);
            ByteBufCodecs.VAR_INT.encode(buf, value.connectedSsidId);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.connectedSsidName);
            ByteBufCodecs.VAR_INT.encode(buf, value.connectedVlanId);
            ByteBufCodecs.VAR_INT.encode(buf, value.assignedIpv4);
            ByteBufCodecs.VAR_INT.encode(buf, value.assignedPrefixLen);
            ByteBufCodecs.VAR_INT.encode(buf, value.gatewayIpv4);
            ByteBufCodecs.STRING_UTF8.encode(buf, value.passcodeCache);
        }
    };

    public WirelessTerminalSessionComponent {
        connectedSsidName = (connectedSsidName == null) ? "" : connectedSsidName;
        assignedPrefixLen = Math.clamp(assignedPrefixLen, 0, 32);
        passcodeCache = (passcodeCache == null) ? "" : passcodeCache;
    }

    public boolean isConnected() {
        return this.connectedApDeviceNodeId > 0L
                && this.connectedSsidId >= 0
                && !this.connectedSsidName.isEmpty()
                && this.assignedIpv4 != 0;
    }

    public String formattedAddress() {
        return Ipv4Cidr.format(this.assignedIpv4) + "/" + this.assignedPrefixLen;
    }

    public String formattedGateway() {
        return Ipv4Cidr.format(this.gatewayIpv4);
    }
}
