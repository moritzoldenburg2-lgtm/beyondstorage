package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.menu.ResearchBayMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client-to-server action payload sent from {@code ResearchBayScreen} to start hardware or
 * Stage-2 recipe analysis jobs and to load/unload resident emulation kernels.
 */
public record ResearchBayActionPayload(
        BlockPos pos,
        byte action,
        short kernelId,
        int recipeId
) implements CustomPacketPayload {
    public static final byte ACTION_START_HARDWARE_ANALYSIS = 1;
    public static final byte ACTION_START_RECIPE_ANALYSIS = 2;
    public static final byte ACTION_TOGGLE_KERNEL_LOAD = 3;

    public static final Type<ResearchBayActionPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "research_bay_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ResearchBayActionPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public ResearchBayActionPayload decode(RegistryFriendlyByteBuf buf) {
                    return new ResearchBayActionPayload(
                            BlockPos.STREAM_CODEC.decode(buf),
                            buf.readByte(),
                            buf.readShort(),
                            ByteBufCodecs.VAR_INT.decode(buf)
                    );
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, ResearchBayActionPayload value) {
                    BlockPos.STREAM_CODEC.encode(buf, value.pos());
                    buf.writeByte(value.action());
                    buf.writeShort(value.kernelId());
                    ByteBufCodecs.VAR_INT.encode(buf, value.recipeId());
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnServer(ResearchBayActionPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        if (!(player.containerMenu instanceof ResearchBayMenu menu)) {
            return;
        }
        if (!menu.getResearchBayPos().equals(payload.pos()) || !menu.stillValid(player)) {
            return;
        }
        menu.handleAction(player, payload.action(), payload.kernelId(), payload.recipeId());
    }
}
