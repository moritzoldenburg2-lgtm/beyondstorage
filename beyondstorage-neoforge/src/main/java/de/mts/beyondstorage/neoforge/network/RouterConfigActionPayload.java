package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.core.network.RouterPermission;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.menu.RouterConfigMenu;
import de.mts.beyondstorage.neoforge.network.RouterConfigTelemetryPayload.RuleUiEntry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

/**
 * C2S action payload for {@code RouterConfigMenu} (apply directional router rules or return to rack).
 */
public record RouterConfigActionPayload(
        BlockPos rackPos,
        int routerBaseU,
        byte action,
        boolean feBridgeEnabled,
        long maxFeBridgePerTick,
        byte inboundMode,
        byte outboundMode,
        List<RuleUiEntry> inboundRules,
        List<RuleUiEntry> outboundRules
) implements CustomPacketPayload {
    public static final byte ACTION_APPLY_CONFIG = 1;
    public static final byte ACTION_BACK_TO_RACK = 2;

    public static final CustomPacketPayload.Type<RouterConfigActionPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "router_config_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RouterConfigActionPayload> STREAM_CODEC =
            StreamCodec.of(RouterConfigActionPayload::encode, RouterConfigActionPayload::decode);

    public RouterConfigActionPayload {
        maxFeBridgePerTick = Math.max(0L, maxFeBridgePerTick);
        inboundMode = RouterConfigTelemetryPayload.clampMode(inboundMode);
        outboundMode = RouterConfigTelemetryPayload.clampMode(outboundMode);
        inboundRules = RouterConfigTelemetryPayload.clampRuleList(inboundRules);
        outboundRules = RouterConfigTelemetryPayload.clampRuleList(outboundRules);
    }

    public static RouterConfigActionPayload backToRack(BlockPos rackPos, int routerBaseU) {
        return new RouterConfigActionPayload(
                rackPos, routerBaseU, ACTION_BACK_TO_RACK, false, 0L,
                RouterPermission.MODE_WHITELIST, RouterPermission.MODE_WHITELIST,
                List.of(), List.of()
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(RegistryFriendlyByteBuf buf, RouterConfigActionPayload p) {
        BlockPos.STREAM_CODEC.encode(buf, p.rackPos);
        buf.writeVarInt(p.routerBaseU);
        buf.writeByte(p.action);
        buf.writeBoolean(p.feBridgeEnabled);
        buf.writeVarLong(p.maxFeBridgePerTick);
        buf.writeByte(p.inboundMode);
        buf.writeByte(p.outboundMode);
        RouterConfigTelemetryPayload.encodeRules(buf, p.inboundRules);
        RouterConfigTelemetryPayload.encodeRules(buf, p.outboundRules);
    }

    public static RouterConfigActionPayload decode(RegistryFriendlyByteBuf buf) {
        BlockPos rackPos = BlockPos.STREAM_CODEC.decode(buf);
        int routerBaseU = buf.readVarInt();
        byte action = buf.readByte();
        boolean feBridgeEnabled = buf.readBoolean();
        long maxFeBridgePerTick = buf.readVarLong();
        byte inboundMode = buf.readByte();
        byte outboundMode = buf.readByte();
        List<RuleUiEntry> inboundRules = RouterConfigTelemetryPayload.decodeRules(buf);
        List<RuleUiEntry> outboundRules = RouterConfigTelemetryPayload.decodeRules(buf);
        return new RouterConfigActionPayload(
                rackPos, routerBaseU, action, feBridgeEnabled, maxFeBridgePerTick,
                inboundMode, outboundMode, inboundRules, outboundRules
        );
    }

    public static void handleOnServer(RouterConfigActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (!(player.containerMenu instanceof RouterConfigMenu menu)) {
                return;
            }
            if (!menu.getRackPos().equals(payload.rackPos())
                    || menu.getRouterBaseU() != payload.routerBaseU()
                    || !menu.stillValid(player)) {
                return;
            }
            menu.handleAction(player, payload);
        });
    }
}
