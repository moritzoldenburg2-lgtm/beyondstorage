package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.menu.AccessPointMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S action payload for {@code AccessPointMenu} ({@code ACTION_LINK_TABLET}).
 */
public record AccessPointActionPayload(
        BlockPos pos,
        byte action
) implements CustomPacketPayload {
    public static final byte ACTION_LINK_TABLET = 1;

    public static final CustomPacketPayload.Type<AccessPointActionPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "access_point_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, AccessPointActionPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, AccessPointActionPayload::pos,
            ByteBufCodecs.BYTE, AccessPointActionPayload::action,
            AccessPointActionPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnServer(AccessPointActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (!(player.containerMenu instanceof AccessPointMenu menu)) {
                return;
            }
            if (!menu.getAccessPointPos().equals(payload.pos()) || !menu.stillValid(player)) {
                return;
            }
            if (payload.action() == ACTION_LINK_TABLET) {
                menu.linkTablet();
            }
        });
    }
}
