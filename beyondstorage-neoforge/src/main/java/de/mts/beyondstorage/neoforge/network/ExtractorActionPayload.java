package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.menu.CondensateExtractorMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S action payload for cycling target fluids in {@code CondensateExtractorMenu}.
 */
public record ExtractorActionPayload(
        BlockPos pos,
        byte action,
        int slotIndex
) implements CustomPacketPayload {
    public static final byte ACTION_CYCLE_FLUID = 1;

    public static final CustomPacketPayload.Type<ExtractorActionPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "extractor_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ExtractorActionPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ExtractorActionPayload::pos,
            ByteBufCodecs.BYTE, ExtractorActionPayload::action,
            ByteBufCodecs.VAR_INT, ExtractorActionPayload::slotIndex,
            ExtractorActionPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnServer(ExtractorActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (!(player.containerMenu instanceof CondensateExtractorMenu menu)) {
                return;
            }
            if (!menu.getExtractorPos().equals(payload.pos()) || !menu.stillValid(player)) {
                return;
            }
            if (payload.action() == ACTION_CYCLE_FLUID) {
                menu.cycleSlotFluid(player, payload.slotIndex());
            }
        });
    }
}
