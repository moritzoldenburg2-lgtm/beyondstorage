package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.core.network.RouterPermission;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.routing.RouterSlotConfig;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * S2C pull-delta telemetry snapshot sent while {@code RouterConfigMenu} is open.
 */
public record RouterConfigTelemetryPayload(
        BlockPos rackPos,
        int routerBaseU,
        long routerModuleId,
        long hostNetworkId,
        long mainNetworkId,
        long subNetworkId,
        boolean uplinkConnected,
        boolean cycleBlocked,
        int hopDepth,
        long effectiveBwPerTick,
        long lastTransferredSubUnits,
        boolean feBridgeEnabled,
        long maxFeBridgePerTick,
        byte inboundMode,
        byte outboundMode,
        List<RuleUiEntry> inboundRules,
        List<RuleUiEntry> outboundRules,
        String routerModelId,
        boolean routerOnline,
        int totalPorts,
        long routerMaxL3Mbps,
        long activeL3Mbps,
        long routedOkCount,
        long aclDeniedCount,
        long activePowerBridgeFePerTick,
        List<Integer> connectedVlans,
        RouterSlotConfig slotConfig
) implements CustomPacketPayload {
    public static final int MAX_RULES_PER_SIDE = 64;
    public static final int MAX_CONNECTED_VLANS = 64;

    public static final CustomPacketPayload.Type<RouterConfigTelemetryPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "router_config_telemetry"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RouterConfigTelemetryPayload> STREAM_CODEC =
            StreamCodec.of(RouterConfigTelemetryPayload::encode, RouterConfigTelemetryPayload::decode);

    /**
     * Backward-compatible 17-argument constructor overload defaulting L3-ACL fields.
     */
    public RouterConfigTelemetryPayload(
            BlockPos rackPos,
            int routerBaseU,
            long routerModuleId,
            long hostNetworkId,
            long mainNetworkId,
            long subNetworkId,
            boolean uplinkConnected,
            boolean cycleBlocked,
            int hopDepth,
            long effectiveBwPerTick,
            long lastTransferredSubUnits,
            boolean feBridgeEnabled,
            long maxFeBridgePerTick,
            byte inboundMode,
            byte outboundMode,
            List<RuleUiEntry> inboundRules,
            List<RuleUiEntry> outboundRules
    ) {
        this(
                rackPos, routerBaseU, routerModuleId, hostNetworkId, mainNetworkId, subNetworkId,
                uplinkConnected, cycleBlocked, hopDepth, effectiveBwPerTick, lastTransferredSubUnits,
                feBridgeEnabled, maxFeBridgePerTick, inboundMode, outboundMode, inboundRules, outboundRules,
                "router_module", uplinkConnected, 0, 100_000L, 0L, 0L, 0L, 0L, List.of(1), RouterSlotConfig.EMPTY
        );
    }

    public record RuleUiEntry(byte resourceKind, Identifier resourceId, byte permissions) {
        public static final StreamCodec<ByteBuf, RuleUiEntry> STREAM_CODEC =
                StreamCodec.of(RuleUiEntry::encode, RuleUiEntry::decode);

        public RuleUiEntry {
            resourceKind = (resourceKind == ResourceKind.FLUID) ? ResourceKind.FLUID : ResourceKind.ITEM;
            permissions = (byte) (permissions & RouterPermission.ALL);
        }

        public static void encode(ByteBuf buf, RuleUiEntry entry) {
            buf.writeByte(entry.resourceKind);
            Identifier.STREAM_CODEC.encode(buf, entry.resourceId);
            buf.writeByte(entry.permissions);
        }

        public static RuleUiEntry decode(ByteBuf buf) {
            byte kind = buf.readByte();
            Identifier id = Identifier.STREAM_CODEC.decode(buf);
            byte perms = buf.readByte();
            return new RuleUiEntry(kind, id, perms);
        }
    }

    public RouterConfigTelemetryPayload {
        maxFeBridgePerTick = Math.max(0L, maxFeBridgePerTick);
        hopDepth = Math.max(0, hopDepth);
        effectiveBwPerTick = Math.max(0L, effectiveBwPerTick);
        lastTransferredSubUnits = Math.max(0L, lastTransferredSubUnits);
        inboundMode = clampMode(inboundMode);
        outboundMode = clampMode(outboundMode);
        inboundRules = clampRuleList(inboundRules);
        outboundRules = clampRuleList(outboundRules);
        routerModelId = (routerModelId == null || routerModelId.isBlank()) ? "router_module" : routerModelId;
        totalPorts = Math.max(0, totalPorts);
        routerMaxL3Mbps = Math.max(0L, routerMaxL3Mbps);
        activeL3Mbps = Math.max(0L, activeL3Mbps);
        routedOkCount = Math.max(0L, routedOkCount);
        aclDeniedCount = Math.max(0L, aclDeniedCount);
        activePowerBridgeFePerTick = Math.max(0L, activePowerBridgeFePerTick);
        if (connectedVlans == null || connectedVlans.isEmpty()) {
            connectedVlans = List.of();
        } else {
            int limit = Math.min(connectedVlans.size(), MAX_CONNECTED_VLANS);
            connectedVlans = List.copyOf(connectedVlans.subList(0, limit));
        }
        slotConfig = (slotConfig == null) ? RouterSlotConfig.EMPTY : slotConfig;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static byte clampMode(byte mode) {
        return (mode == RouterPermission.MODE_BLACKLIST)
                ? RouterPermission.MODE_BLACKLIST
                : RouterPermission.MODE_WHITELIST;
    }

    public static List<RuleUiEntry> clampRuleList(List<RuleUiEntry> rules) {
        if (rules == null || rules.isEmpty()) {
            return List.of();
        }
        int limit = Math.min(rules.size(), MAX_RULES_PER_SIDE);
        List<RuleUiEntry> copy = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            RuleUiEntry entry = rules.get(i);
            if (entry != null && entry.resourceId() != null) {
                copy.add(entry);
            }
        }
        return List.copyOf(copy);
    }

    public static void encode(RegistryFriendlyByteBuf buf, RouterConfigTelemetryPayload p) {
        BlockPos.STREAM_CODEC.encode(buf, p.rackPos);
        buf.writeVarInt(p.routerBaseU);
        buf.writeVarLong(p.routerModuleId);
        buf.writeVarLong(p.hostNetworkId);
        buf.writeVarLong(p.mainNetworkId);
        buf.writeVarLong(p.subNetworkId);
        buf.writeBoolean(p.uplinkConnected);
        buf.writeBoolean(p.cycleBlocked);
        buf.writeVarInt(p.hopDepth);
        buf.writeVarLong(p.effectiveBwPerTick);
        buf.writeVarLong(p.lastTransferredSubUnits);
        buf.writeBoolean(p.feBridgeEnabled);
        buf.writeVarLong(p.maxFeBridgePerTick);
        buf.writeByte(p.inboundMode);
        buf.writeByte(p.outboundMode);
        encodeRules(buf, p.inboundRules);
        encodeRules(buf, p.outboundRules);
        ByteBufCodecs.STRING_UTF8.encode(buf, p.routerModelId);
        buf.writeBoolean(p.routerOnline);
        buf.writeVarInt(p.totalPorts);
        buf.writeVarLong(p.routerMaxL3Mbps);
        buf.writeVarLong(p.activeL3Mbps);
        buf.writeVarLong(p.routedOkCount);
        buf.writeVarLong(p.aclDeniedCount);
        buf.writeVarLong(p.activePowerBridgeFePerTick);
        int vlanCount = Math.min(p.connectedVlans.size(), MAX_CONNECTED_VLANS);
        buf.writeVarInt(vlanCount);
        for (int i = 0; i < vlanCount; i++) {
            buf.writeVarInt(p.connectedVlans.get(i));
        }
        RouterSlotConfig.encode(buf, p.slotConfig);
    }

    public static RouterConfigTelemetryPayload decode(RegistryFriendlyByteBuf buf) {
        BlockPos rackPos = BlockPos.STREAM_CODEC.decode(buf);
        int routerBaseU = buf.readVarInt();
        long routerModuleId = buf.readVarLong();
        long hostNetworkId = buf.readVarLong();
        long mainNetworkId = buf.readVarLong();
        long subNetworkId = buf.readVarLong();
        boolean uplinkConnected = buf.readBoolean();
        boolean cycleBlocked = buf.readBoolean();
        int hopDepth = buf.readVarInt();
        long effectiveBwPerTick = buf.readVarLong();
        long lastTransferredSubUnits = buf.readVarLong();
        boolean feBridgeEnabled = buf.readBoolean();
        long maxFeBridgePerTick = buf.readVarLong();
        byte inboundMode = buf.readByte();
        byte outboundMode = buf.readByte();
        List<RuleUiEntry> inboundRules = decodeRules(buf);
        List<RuleUiEntry> outboundRules = decodeRules(buf);
        String routerModelId = ByteBufCodecs.STRING_UTF8.decode(buf);
        boolean routerOnline = buf.readBoolean();
        int totalPorts = buf.readVarInt();
        long routerMaxL3Mbps = buf.readVarLong();
        long activeL3Mbps = buf.readVarLong();
        long routedOkCount = buf.readVarLong();
        long aclDeniedCount = buf.readVarLong();
        long activePowerBridgeFePerTick = buf.readVarLong();
        int vlanCount = Math.clamp(buf.readVarInt(), 0, MAX_CONNECTED_VLANS);
        List<Integer> connectedVlans = (vlanCount == 0) ? List.of() : new ArrayList<>(vlanCount);
        for (int i = 0; i < vlanCount; i++) {
            connectedVlans.add(RouterSlotConfig.clampVlan(buf.readVarInt()));
        }
        RouterSlotConfig slotConfig = RouterSlotConfig.decode(buf);
        return new RouterConfigTelemetryPayload(
                rackPos, routerBaseU, routerModuleId, hostNetworkId, mainNetworkId, subNetworkId,
                uplinkConnected, cycleBlocked, hopDepth, effectiveBwPerTick, lastTransferredSubUnits,
                feBridgeEnabled, maxFeBridgePerTick, inboundMode, outboundMode,
                inboundRules, outboundRules,
                routerModelId, routerOnline, totalPorts, routerMaxL3Mbps, activeL3Mbps,
                routedOkCount, aclDeniedCount, activePowerBridgeFePerTick, connectedVlans, slotConfig
        );
    }

    public static void encodeRules(ByteBuf buf, List<RuleUiEntry> rules) {
        int count = Math.min(rules.size(), MAX_RULES_PER_SIDE);
        buf.writeByte(count);
        for (int i = 0; i < count; i++) {
            RuleUiEntry.encode(buf, rules.get(i));
        }
    }

    public static List<RuleUiEntry> decodeRules(ByteBuf buf) {
        int count = buf.readUnsignedByte();
        if (count > MAX_RULES_PER_SIDE) {
            throw new IllegalArgumentException("Router rule list exceeds maximum (" + MAX_RULES_PER_SIDE + "): " + count);
        }
        if (count == 0) {
            return List.of();
        }
        List<RuleUiEntry> rules = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            rules.add(RuleUiEntry.decode(buf));
        }
        return rules;
    }
}
