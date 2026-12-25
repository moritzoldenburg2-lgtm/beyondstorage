package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Pull-delta server-to-client telemetry payload sent every 5 ticks only while
 * {@code WaferPressMenu} is open.
 */
public record WaferPressTelemetryPayload(
        BlockPos pos,
        byte status,
        int progress,
        int maxProgress,
        int storedFe,
        int feCapacity,
        int fePerTick,
        String fluidId,
        int fluidAmountMb,
        int fluidCapacityMb
) implements CustomPacketPayload {
    public static final Type<WaferPressTelemetryPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "wafer_press_telemetry"));

    public static final StreamCodec<RegistryFriendlyByteBuf, WaferPressTelemetryPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public WaferPressTelemetryPayload decode(RegistryFriendlyByteBuf buf) {
                    BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
                    byte status = buf.readByte();
                    int progress = ByteBufCodecs.VAR_INT.decode(buf);
                    int maxProgress = ByteBufCodecs.VAR_INT.decode(buf);
                    int storedFe = ByteBufCodecs.VAR_INT.decode(buf);
                    int feCapacity = ByteBufCodecs.VAR_INT.decode(buf);
                    int fePerTick = ByteBufCodecs.VAR_INT.decode(buf);
                    String fluidId = ByteBufCodecs.STRING_UTF8.decode(buf);
                    int fluidAmountMb = ByteBufCodecs.VAR_INT.decode(buf);
                    int fluidCapacityMb = ByteBufCodecs.VAR_INT.decode(buf);
                    return new WaferPressTelemetryPayload(
                            pos, status, progress, maxProgress,
                            storedFe, feCapacity, fePerTick,
                            fluidId, fluidAmountMb, fluidCapacityMb
                    );
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, WaferPressTelemetryPayload value) {
                    BlockPos.STREAM_CODEC.encode(buf, value.pos());
                    buf.writeByte(value.status());
                    ByteBufCodecs.VAR_INT.encode(buf, value.progress());
                    ByteBufCodecs.VAR_INT.encode(buf, value.maxProgress());
                    ByteBufCodecs.VAR_INT.encode(buf, value.storedFe());
                    ByteBufCodecs.VAR_INT.encode(buf, value.feCapacity());
                    ByteBufCodecs.VAR_INT.encode(buf, value.fePerTick());
                    ByteBufCodecs.STRING_UTF8.encode(buf, value.fluidId());
                    ByteBufCodecs.VAR_INT.encode(buf, value.fluidAmountMb());
                    ByteBufCodecs.VAR_INT.encode(buf, value.fluidCapacityMb());
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
