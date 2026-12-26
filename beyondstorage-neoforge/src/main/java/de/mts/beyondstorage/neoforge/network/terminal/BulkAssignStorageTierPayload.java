package de.mts.beyondstorage.neoforge.network.terminal;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.menu.TerminalMenu;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S batched action payload for TrueNAS-style bulk tier role and volume assignment on
 * Terminal Tab {@code 5 TREE}. Updates all selected server nodes in a single event-driven
 * {@code HsmNetworkController} rebuild with zero per-tick allocation impact.
 */
public record BulkAssignStorageTierPayload(
        byte operation,
        byte roleCode,
        int targetVolumeId,
        long[] serverModuleIds
) implements CustomPacketPayload {
    public static final byte OP_SET_ROLE = 0;
    public static final byte OP_SET_VOLUME = 1;
    public static final byte OP_SET_ROLE_AND_VOLUME = 2;

    public static final int MAX_BATCH_SIZE = 2048;

    public static final CustomPacketPayload.Type<BulkAssignStorageTierPayload> TYPE =
            new CustomPacketPayload.Type<>(
                    Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "bulk_assign_storage_tier")
            );

    public static final StreamCodec<FriendlyByteBuf, BulkAssignStorageTierPayload> STREAM_CODEC =
            StreamCodec.of(BulkAssignStorageTierPayload::encode, BulkAssignStorageTierPayload::decode);

    public BulkAssignStorageTierPayload {
        if (serverModuleIds == null || serverModuleIds.length == 0) {
            serverModuleIds = new long[0];
        } else if (serverModuleIds.length > MAX_BATCH_SIZE) {
            long[] trimmed = new long[MAX_BATCH_SIZE];
            System.arraycopy(serverModuleIds, 0, trimmed, 0, MAX_BATCH_SIZE);
            serverModuleIds = trimmed;
        } else {
            serverModuleIds = serverModuleIds.clone();
        }
    }

    public static BulkAssignStorageTierPayload setRole(long[] serverModuleIds, byte roleCode) {
        return new BulkAssignStorageTierPayload(OP_SET_ROLE, roleCode, 0, serverModuleIds);
    }

    public static BulkAssignStorageTierPayload setVolume(long[] serverModuleIds, int targetVolumeId) {
        return new BulkAssignStorageTierPayload(OP_SET_VOLUME, (byte) 0, targetVolumeId, serverModuleIds);
    }

    public static BulkAssignStorageTierPayload setRoleAndVolume(
            long[] serverModuleIds,
            byte roleCode,
            int targetVolumeId
    ) {
        return new BulkAssignStorageTierPayload(OP_SET_ROLE_AND_VOLUME, roleCode, targetVolumeId, serverModuleIds);
    }

    public boolean appliesRole() {
        return this.operation == OP_SET_ROLE || this.operation == OP_SET_ROLE_AND_VOLUME;
    }

    public boolean appliesVolume() {
        return this.operation == OP_SET_VOLUME || this.operation == OP_SET_ROLE_AND_VOLUME;
    }

    @Override
    public long[] serverModuleIds() {
        return this.serverModuleIds.clone();
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(FriendlyByteBuf buf, BulkAssignStorageTierPayload payload) {
        buf.writeByte(payload.operation);
        buf.writeByte(payload.roleCode);
        ByteBufCodecs.VAR_INT.encode(buf, payload.targetVolumeId);
        int count = Math.min(MAX_BATCH_SIZE, payload.serverModuleIds.length);
        ByteBufCodecs.VAR_INT.encode(buf, count);
        for (int i = 0; i < count; i++) {
            ByteBufCodecs.VAR_LONG.encode(buf, payload.serverModuleIds[i]);
        }
    }

    public static BulkAssignStorageTierPayload decode(FriendlyByteBuf buf) {
        byte op = buf.readByte();
        byte role = buf.readByte();
        int targetVol = ByteBufCodecs.VAR_INT.decode(buf);
        int count = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, MAX_BATCH_SIZE);
        long[] ids = new long[count];
        for (int i = 0; i < count; i++) {
            ids[i] = ByteBufCodecs.VAR_LONG.decode(buf);
        }
        return new BulkAssignStorageTierPayload(op, role, targetVol, ids);
    }

    public static void handleOnServer(BulkAssignStorageTierPayload payload, IPayloadContext context) {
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
            menu.handleBulkHsmAssign(player, payload);
        });
    }
}
