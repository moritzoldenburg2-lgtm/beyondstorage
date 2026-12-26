package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.menu.TopLoaderGridMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client-to-server action payload sent from {@code TopLoaderGridScreen}.
 */
public record TopLoaderActionPayload(
        BlockPos drawerPos,
        byte action
) implements CustomPacketPayload {
    public static final byte ACTION_RETRACT = 1;

    public static final CustomPacketPayload.Type<TopLoaderActionPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "toploader_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TopLoaderActionPayload> STREAM_CODEC =
            StreamCodec.of(TopLoaderActionPayload::encode, TopLoaderActionPayload::decode);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(FriendlyByteBuf buf, TopLoaderActionPayload payload) {
        BlockPos.STREAM_CODEC.encode(buf, payload.drawerPos);
        buf.writeByte(payload.action);
    }

    public static TopLoaderActionPayload decode(FriendlyByteBuf buf) {
        return new TopLoaderActionPayload(
                BlockPos.STREAM_CODEC.decode(buf),
                buf.readByte()
        );
    }

    public static void handleOnServer(TopLoaderActionPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        if (!(player.containerMenu instanceof TopLoaderGridMenu menu)) {
            return;
        }
        if (!menu.getDrawerPos().equals(payload.drawerPos) || !menu.stillValid(player)) {
            return;
        }
        menu.handleAction(player, payload.action);
    }
}
