package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.menu.ServerRackMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client-to-server action payload sent from {@code ServerRackScreen} for 16U slot placement and extraction.
 */
public record RackActionPayload(
        BlockPos rackPos,
        byte action,
        int targetU,
        boolean toCursor
) implements CustomPacketPayload {
    public static final byte ACTION_PLACE_FROM_CARRIED = 1;
    public static final byte ACTION_EXTRACT_AT_U = 2;
    public static final byte ACTION_OPEN_RACK_TERMINAL = 3;
    public static final byte ACTION_OPEN_ROUTER_CONFIG = 4;
    public static final byte ACTION_TOGGLE_DRAWER = 5;

    public static final CustomPacketPayload.Type<RackActionPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "rack_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RackActionPayload> STREAM_CODEC =
            StreamCodec.of(RackActionPayload::encode, RackActionPayload::decode);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(FriendlyByteBuf buf, RackActionPayload payload) {
        BlockPos.STREAM_CODEC.encode(buf, payload.rackPos);
        buf.writeByte(payload.action);
        buf.writeByte(payload.targetU);
        buf.writeBoolean(payload.toCursor);
    }

    public static RackActionPayload decode(FriendlyByteBuf buf) {
        return new RackActionPayload(
                BlockPos.STREAM_CODEC.decode(buf),
                buf.readByte(),
                buf.readByte(),
                buf.readBoolean()
        );
    }

    public static void handleOnServer(RackActionPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        if (payload.targetU < 0 || payload.targetU >= CoreConstants.RACK_UNITS) {
            return;
        }
        if (!(player.containerMenu instanceof ServerRackMenu menu)) {
            return;
        }
        if (!menu.getRackPos().equals(payload.rackPos) || !menu.stillValid(player)) {
            return;
        }
        menu.handleRackAction(player, payload.action, payload.targetU, payload.toCursor);
    }
}
