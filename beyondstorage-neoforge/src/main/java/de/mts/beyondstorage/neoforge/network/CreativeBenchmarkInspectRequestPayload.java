package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.blockentity.AbstractCreativeBenchmarkBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Objects;

/**
 * C2S pull request emitted strictly while a player looks directly at a Creative benchmark block
 * within {@code 12} blocks.
 */
public record CreativeBenchmarkInspectRequestPayload(BlockPos pos) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<CreativeBenchmarkInspectRequestPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "creative_benchmark_inspect_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CreativeBenchmarkInspectRequestPayload> STREAM_CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC, CreativeBenchmarkInspectRequestPayload::pos,
                    CreativeBenchmarkInspectRequestPayload::new
            );

    private static final double MAX_DISTANCE_SQ = 12.0 * 12.0;

    public CreativeBenchmarkInspectRequestPayload {
        Objects.requireNonNull(pos, "pos");
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnServer(CreativeBenchmarkInspectRequestPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        if (player.distanceToSqr(payload.pos().getX() + 0.5, payload.pos().getY() + 0.5, payload.pos().getZ() + 0.5) > MAX_DISTANCE_SQ) {
            return;
        }
        ServerLevel level = player.level();
        if (!level.isLoaded(payload.pos())) {
            return;
        }
        if (level.getBlockEntity(payload.pos()) instanceof AbstractCreativeBenchmarkBlockEntity be) {
            PacketDistributor.sendToPlayer(player, CreativeBenchmarkTelemetryPayload.fromBlockEntity(be));
        }
    }
}
