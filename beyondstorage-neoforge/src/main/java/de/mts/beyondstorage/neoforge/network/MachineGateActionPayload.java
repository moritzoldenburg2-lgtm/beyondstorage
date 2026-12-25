package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.menu.MachineGateMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S action payload for {@code MachineGateMenu} (validates open container + distance server-side).
 */
public record MachineGateActionPayload(
        BlockPos pos,
        byte sideIndex,
        byte action,
        int value,
        boolean clearFilter
) implements CustomPacketPayload {
    public static final byte ACTION_SET_MODE = 1;
    public static final byte ACTION_ADJUST_PRIORITY = 2;
    public static final byte ACTION_CLICK_FILTER_SLOT = 3;
    public static final byte ACTION_TOGGLE_FE_BRIDGE = 4;
    public static final byte ACTION_TOGGLE_FILTER_MODE = 5;

    public static final CustomPacketPayload.Type<MachineGateActionPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "machine_gate_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MachineGateActionPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, MachineGateActionPayload::pos,
            ByteBufCodecs.BYTE, MachineGateActionPayload::sideIndex,
            ByteBufCodecs.BYTE, MachineGateActionPayload::action,
            ByteBufCodecs.VAR_INT, MachineGateActionPayload::value,
            ByteBufCodecs.BOOL, MachineGateActionPayload::clearFilter,
            MachineGateActionPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnServer(MachineGateActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (!(player.containerMenu instanceof MachineGateMenu menu)) {
                return;
            }
            if (!menu.getGatePos().equals(payload.pos())
                    || menu.getSideIndex() != payload.sideIndex()
                    || !menu.stillValid(player)) {
                return;
            }
            menu.handleAction(player, payload.action(), payload.value(), payload.clearFilter());
        });
    }
}
