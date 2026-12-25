package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import de.mts.beyondstorage.neoforge.menu.TerminalAccessContext;
import de.mts.beyondstorage.neoforge.menu.TerminalMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Sent by the client strictly once the 26-tick 3D KVM deploy animation completes
 * ({@code progress == 1.0f}) to open the bound {@code rack_terminal} GUI.
 */
public record KvmOpenTerminalPayload(
        BlockPos rackPos,
        int baseU
) implements CustomPacketPayload {
    public static final double MAX_OPEN_DISTANCE = 6.5;
    public static final double MAX_OPEN_DISTANCE_SQR = MAX_OPEN_DISTANCE * MAX_OPEN_DISTANCE;

    public static final CustomPacketPayload.Type<KvmOpenTerminalPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "kvm_open_terminal"));

    public static final StreamCodec<RegistryFriendlyByteBuf, KvmOpenTerminalPayload> STREAM_CODEC =
            StreamCodec.of(KvmOpenTerminalPayload::encode, KvmOpenTerminalPayload::decode);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(FriendlyByteBuf buf, KvmOpenTerminalPayload payload) {
        BlockPos.STREAM_CODEC.encode(buf, payload.rackPos);
        buf.writeByte(payload.baseU);
    }

    public static KvmOpenTerminalPayload decode(FriendlyByteBuf buf) {
        return new KvmOpenTerminalPayload(
                BlockPos.STREAM_CODEC.decode(buf),
                buf.readByte()
        );
    }

    public static void handleOnServer(KvmOpenTerminalPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        if (payload.baseU < 0 || payload.baseU >= CoreConstants.RACK_UNITS) {
            return;
        }
        if (!(player.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (player.distanceToSqr(payload.rackPos.getX() + 0.5, payload.rackPos.getY() + 0.5, payload.rackPos.getZ() + 0.5)
                > MAX_OPEN_DISTANCE_SQR) {
            return;
        }
        if (!serverLevel.isLoaded(payload.rackPos)) {
            return;
        }
        if (!(serverLevel.getBlockEntity(payload.rackPos) instanceof ServerRackBlockEntity rackBe)) {
            return;
        }
        if (!rackBe.isKvmModuleAt(payload.baseU) || !rackBe.isKvmDeployedAtBaseU(payload.baseU)) {
            return;
        }
        TerminalMenu.open(
                player,
                TerminalAccessContext.rackTerminal(payload.rackPos, payload.baseU),
                Component.translatable("beyondstorage.ui.terminal.title_kvm")
        );
    }
}
