package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.core.network.ExtractorNode;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * S2C pull-delta telemetry snapshot sent only while {@code CondensateExtractorMenu} is open.
 */
public record ExtractorTelemetryPayload(
        BlockPos pos,
        long networkId,
        boolean powered,
        boolean hasPortDeficit,
        List<SlotTelemetry> slots
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<ExtractorTelemetryPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "extractor_telemetry"));

    public record SlotTelemetry(
            byte fluidIndex,
            int mbPerSec,
            int fePerTick,
            long bwSubUnitsPerSec,
            byte slotStatus,
            int pendingMb
    ) {
        public static final StreamCodec<RegistryFriendlyByteBuf, SlotTelemetry> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BYTE, SlotTelemetry::fluidIndex,
                ByteBufCodecs.VAR_INT, SlotTelemetry::mbPerSec,
                ByteBufCodecs.VAR_INT, SlotTelemetry::fePerTick,
                ByteBufCodecs.VAR_LONG, SlotTelemetry::bwSubUnitsPerSec,
                ByteBufCodecs.BYTE, SlotTelemetry::slotStatus,
                ByteBufCodecs.VAR_INT, SlotTelemetry::pendingMb,
                SlotTelemetry::new
        );
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, ExtractorTelemetryPayload> STREAM_CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, ExtractorTelemetryPayload::pos,
            ByteBufCodecs.VAR_LONG, ExtractorTelemetryPayload::networkId,
            ByteBufCodecs.BOOL, ExtractorTelemetryPayload::powered,
            ByteBufCodecs.BOOL, ExtractorTelemetryPayload::hasPortDeficit,
            SlotTelemetry.STREAM_CODEC.apply(ByteBufCodecs.list(ExtractorNode.SLOT_COUNT)), ExtractorTelemetryPayload::slots,
            ExtractorTelemetryPayload::new
    );

    public ExtractorTelemetryPayload {
        slots = List.copyOf(slots);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
