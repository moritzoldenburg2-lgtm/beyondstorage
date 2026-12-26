package de.mts.beyondstorage.neoforge.network.terminal;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.hsm.HsmNetworkController;
import de.mts.beyondstorage.neoforge.menu.TerminalMenu;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S action payload for Terminal Tab 4 ({@code STORAGE TREE}) HSM volume, role, watermark,
 * and item/tag policy management.
 */
public record TerminalHsmActionPayload(
        byte action,
        int volumeId,
        long serverModuleId,
        byte roleOrFieldCode,
        int paramA,
        int paramB,
        String text
) implements CustomPacketPayload {
    public static final byte ACTION_SET_SERVER_ROLE = HsmNetworkController.ACTION_SET_SERVER_ROLE;
    public static final byte ACTION_SET_SERVER_VOLUME = HsmNetworkController.ACTION_SET_SERVER_VOLUME;
    public static final byte ACTION_UPDATE_VOLUME_CONFIG = HsmNetworkController.ACTION_UPDATE_VOLUME_CONFIG;
    public static final byte ACTION_CREATE_VOLUME = HsmNetworkController.ACTION_CREATE_VOLUME;
    public static final byte ACTION_DELETE_VOLUME = HsmNetworkController.ACTION_DELETE_VOLUME;
    public static final byte ACTION_UPSERT_POLICY = HsmNetworkController.ACTION_UPSERT_POLICY;
    public static final byte ACTION_REMOVE_POLICY = HsmNetworkController.ACTION_REMOVE_POLICY;

    public static final CustomPacketPayload.Type<TerminalHsmActionPayload> TYPE =
            new CustomPacketPayload.Type<>(
                    Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "terminal_hsm_action")
            );

    public static final StreamCodec<FriendlyByteBuf, TerminalHsmActionPayload> STREAM_CODEC =
            StreamCodec.of(TerminalHsmActionPayload::encode, TerminalHsmActionPayload::decode);

    public TerminalHsmActionPayload {
        text = (text == null) ? "" : (text.length() > 128 ? text.substring(0, 128) : text);
    }

    public static TerminalHsmActionPayload setServerRole(long serverModuleId, byte roleCode) {
        return new TerminalHsmActionPayload(ACTION_SET_SERVER_ROLE, 0, serverModuleId, roleCode, 0, 0, "");
    }

    public static TerminalHsmActionPayload setServerVolume(long serverModuleId, int targetVolumeId) {
        return new TerminalHsmActionPayload(ACTION_SET_SERVER_VOLUME, targetVolumeId, serverModuleId, (byte) 0, targetVolumeId, 0, "");
    }

    public static TerminalHsmActionPayload updateVolumeConfig(int volumeId, byte fieldCode, int value) {
        return new TerminalHsmActionPayload(ACTION_UPDATE_VOLUME_CONFIG, volumeId, 0L, fieldCode, value, 0, "");
    }

    public static TerminalHsmActionPayload createVolume(String name) {
        return new TerminalHsmActionPayload(ACTION_CREATE_VOLUME, 0, 0L, (byte) 0, 0, 0, name);
    }

    public static TerminalHsmActionPayload deleteVolume(int volumeId) {
        return new TerminalHsmActionPayload(ACTION_DELETE_VOLUME, volumeId, 0L, (byte) 0, 0, 0, "");
    }

    public static TerminalHsmActionPayload upsertPolicy(int volumeId, boolean isTag, String target, byte policyCode) {
        return new TerminalHsmActionPayload(ACTION_UPSERT_POLICY, volumeId, 0L, policyCode, isTag ? 1 : 0, 0, target);
    }

    public static TerminalHsmActionPayload removePolicy(int volumeId, boolean isTag, String target) {
        return new TerminalHsmActionPayload(ACTION_REMOVE_POLICY, volumeId, 0L, (byte) 0, isTag ? 1 : 0, 0, target);
    }

    public static void encode(FriendlyByteBuf buf, TerminalHsmActionPayload payload) {
        buf.writeByte(payload.action);
        ByteBufCodecs.VAR_INT.encode(buf, payload.volumeId);
        ByteBufCodecs.VAR_LONG.encode(buf, payload.serverModuleId);
        buf.writeByte(payload.roleOrFieldCode);
        ByteBufCodecs.VAR_INT.encode(buf, payload.paramA);
        ByteBufCodecs.VAR_INT.encode(buf, payload.paramB);
        ByteBufCodecs.STRING_UTF8.encode(buf, payload.text);
    }

    public static TerminalHsmActionPayload decode(FriendlyByteBuf buf) {
        return new TerminalHsmActionPayload(
                buf.readByte(),
                ByteBufCodecs.VAR_INT.decode(buf),
                ByteBufCodecs.VAR_LONG.decode(buf),
                buf.readByte(),
                ByteBufCodecs.VAR_INT.decode(buf),
                ByteBufCodecs.VAR_INT.decode(buf),
                ByteBufCodecs.STRING_UTF8.decode(buf)
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnServer(TerminalHsmActionPayload payload, IPayloadContext context) {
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
            menu.handleHsmAction(player, payload);
        });
    }
}
