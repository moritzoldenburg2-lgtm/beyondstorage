package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.menu.ServerBenchMenu;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Client-to-server action payload sent from {@code ServerBenchScreen} to build/save hardware
 * configurations, switch drive pages, adjust storage priority, or manage server blueprints.
 */
public record ServerBenchActionPayload(
        int containerId,
        byte action,
        int value,
        String text
) implements CustomPacketPayload {
    public static final byte ACTION_BUILD_OR_SAVE = 1;
    public static final byte ACTION_SET_DRIVE_PAGE = 2;
    public static final byte ACTION_ADJUST_PRIORITY = 3;
    public static final byte ACTION_SAVE_BLUEPRINT = 4;
    public static final byte ACTION_DELETE_BLUEPRINT = 5;
    public static final byte ACTION_SELECT_BLUEPRINT = 6;
    public static final byte ACTION_AUTO_FILL_BLUEPRINT = 7;
    public static final byte ACTION_CRAFT_MISSING = 8;
    public static final byte ACTION_TOGGLE_AUTO_REFILL = 9;
    public static final byte ACTION_SET_BATCH_MULTIPLIER = 10;
    public static final byte ACTION_SET_SERVER_NAME = 11;
    public static final byte ACTION_DRAWER_PICKUP = 12;
    public static final byte ACTION_DRAWER_QUICK_INSERT_BENCH = 13;
    public static final byte ACTION_DRAWER_RETURN_CARRIED = 14;

    public static final int MAX_TEXT_LENGTH = 96;

    public static final CustomPacketPayload.Type<ServerBenchActionPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "server_bench_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ServerBenchActionPayload> STREAM_CODEC =
            StreamCodec.of(ServerBenchActionPayload::encode, ServerBenchActionPayload::decode);

    public ServerBenchActionPayload(int containerId, byte action, int value) {
        this(containerId, action, value, "");
    }

    public ServerBenchActionPayload {
        if (text == null) {
            text = "";
        } else if (text.length() > MAX_TEXT_LENGTH) {
            text = text.substring(0, MAX_TEXT_LENGTH);
        }
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(FriendlyByteBuf buf, ServerBenchActionPayload payload) {
        buf.writeVarInt(payload.containerId);
        buf.writeByte(payload.action);
        buf.writeVarInt(payload.value);
        buf.writeUtf(payload.text, MAX_TEXT_LENGTH);
    }

    public static ServerBenchActionPayload decode(FriendlyByteBuf buf) {
        return new ServerBenchActionPayload(
                buf.readVarInt(),
                buf.readByte(),
                buf.readVarInt(),
                buf.readUtf(MAX_TEXT_LENGTH)
        );
    }

    public static void handleOnServer(ServerBenchActionPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        if (!(player.containerMenu instanceof ServerBenchMenu menu)) {
            return;
        }
        if (menu.containerId != payload.containerId || !menu.stillValid(player)) {
            return;
        }
        menu.handleAction(player, payload.action, payload.value, payload.text);
    }
}
