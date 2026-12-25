package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C pull-delta telemetry snapshot sent only while {@code AccessPointMenu} is open.
 */
public record AccessPointTelemetryPayload(
        BlockPos pos,
        Identifier dimensionId,
        long networkId,
        boolean powered,
        boolean hasPortDeficit,
        int rangeChunks,
        int fePerTick,
        boolean tabletPresent,
        long tabletBoundNetworkId
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<AccessPointTelemetryPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "access_point_telemetry"));

    public static final StreamCodec<RegistryFriendlyByteBuf, AccessPointTelemetryPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public AccessPointTelemetryPayload decode(RegistryFriendlyByteBuf buf) {
            return new AccessPointTelemetryPayload(
                    BlockPos.STREAM_CODEC.decode(buf),
                    Identifier.STREAM_CODEC.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.BOOL.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf)
            );
        }

        @Override
        public void encode(RegistryFriendlyByteBuf buf, AccessPointTelemetryPayload p) {
            BlockPos.STREAM_CODEC.encode(buf, p.pos);
            Identifier.STREAM_CODEC.encode(buf, p.dimensionId);
            ByteBufCodecs.VAR_LONG.encode(buf, p.networkId);
            ByteBufCodecs.BOOL.encode(buf, p.powered);
            ByteBufCodecs.BOOL.encode(buf, p.hasPortDeficit);
            ByteBufCodecs.VAR_INT.encode(buf, p.rangeChunks);
            ByteBufCodecs.VAR_INT.encode(buf, p.fePerTick);
            ByteBufCodecs.BOOL.encode(buf, p.tabletPresent);
            ByteBufCodecs.VAR_LONG.encode(buf, p.tabletBoundNetworkId);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
