package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.menu.TerminalMenu;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S action payload for {@link TerminalMenu} (validated against open container and access context).
 */
public record TerminalActionPayload(
        byte action,
        long targetId,
        byte clickKind
) implements CustomPacketPayload {
    public static final byte ACTION_SET_TAB = 1;
    public static final byte ACTION_EXTRACT_RESOURCE = 2;
    public static final byte ACTION_INSERT_CARRIED = 3;
    public static final byte ACTION_CLEAR_CRAFT_GRID = 4;
    public static final byte ACTION_CANCEL_CRAFT_JOB = 5;

    public static final byte CLICK_FULL_STACK_TO_CURSOR = 0;
    public static final byte CLICK_ONE_OR_HALF_TO_CURSOR = 1;
    public static final byte CLICK_SHIFT_TO_INVENTORY = 2;

    public static final byte INSERT_ALL = 0;
    public static final byte INSERT_SINGLE = 1;

    public static final CustomPacketPayload.Type<TerminalActionPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "terminal_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TerminalActionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BYTE, TerminalActionPayload::action,
            ByteBufCodecs.VAR_LONG, TerminalActionPayload::targetId,
            ByteBufCodecs.BYTE, TerminalActionPayload::clickKind,
            TerminalActionPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnServer(TerminalActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (!(player.containerMenu instanceof TerminalMenu menu)) {
                return;
            }
            if (!menu.stillValid(player)) {
                return;
            }
            menu.handleAction(player, payload.action(), payload.targetId(), payload.clickKind());
        });
    }
}
