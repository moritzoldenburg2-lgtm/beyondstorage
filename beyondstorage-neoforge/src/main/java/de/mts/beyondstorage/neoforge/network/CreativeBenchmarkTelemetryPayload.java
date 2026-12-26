package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.benchmark.BenchmarkBottleneck;
import de.mts.beyondstorage.neoforge.benchmark.BenchmarkMode;
import de.mts.beyondstorage.neoforge.blockentity.AbstractCreativeBenchmarkBlockEntity;
import de.mts.beyondstorage.neoforge.component.CreativeBenchmarkComponent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * S2C pull-delta telemetry payload shared by the {@code CreativeBenchmarkScreen} and the
 * crosshair look-at HUD overlay. Sent strictly when a player has the menu open or is actively
 * looking at the block.
 */
public record CreativeBenchmarkTelemetryPayload(
        BlockPos pos,
        byte mode,
        long networkId,
        byte bottleneckStatus,
        long itemsPerSecond,
        long averageBwPerTick,
        long peakItemsPerSecond,
        long totalTransferred,
        CreativeBenchmarkComponent config
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<CreativeBenchmarkTelemetryPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "creative_benchmark_telemetry"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CreativeBenchmarkTelemetryPayload> STREAM_CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC, CreativeBenchmarkTelemetryPayload::pos,
                    ByteBufCodecs.BYTE, CreativeBenchmarkTelemetryPayload::mode,
                    ByteBufCodecs.VAR_LONG, CreativeBenchmarkTelemetryPayload::networkId,
                    ByteBufCodecs.BYTE, CreativeBenchmarkTelemetryPayload::bottleneckStatus,
                    ByteBufCodecs.VAR_LONG, CreativeBenchmarkTelemetryPayload::itemsPerSecond,
                    ByteBufCodecs.VAR_LONG, CreativeBenchmarkTelemetryPayload::averageBwPerTick,
                    ByteBufCodecs.VAR_LONG, CreativeBenchmarkTelemetryPayload::peakItemsPerSecond,
                    ByteBufCodecs.VAR_LONG, CreativeBenchmarkTelemetryPayload::totalTransferred,
                    CreativeBenchmarkComponent.STREAM_CODEC, CreativeBenchmarkTelemetryPayload::config,
                    CreativeBenchmarkTelemetryPayload::new
            );

    public CreativeBenchmarkTelemetryPayload {
        Objects.requireNonNull(pos, "pos");
        mode = BenchmarkMode.fromCode(mode);
        bottleneckStatus = BenchmarkBottleneck.clamp(bottleneckStatus);
        itemsPerSecond = Math.max(0L, itemsPerSecond);
        averageBwPerTick = Math.max(0L, averageBwPerTick);
        peakItemsPerSecond = Math.max(0L, peakItemsPerSecond);
        totalTransferred = Math.max(0L, totalTransferred);
        config = (config == null) ? CreativeBenchmarkComponent.DEFAULT : config;
    }

    public static CreativeBenchmarkTelemetryPayload fromBlockEntity(AbstractCreativeBenchmarkBlockEntity be) {
        var stats = be.getThroughput();
        return new CreativeBenchmarkTelemetryPayload(
                be.getBlockPos(),
                be.getBenchmarkMode(),
                be.getCachedNetworkId(),
                be.getBottleneckStatus(),
                stats.getItemsPerSecond(),
                stats.getAverageBwPerTick(),
                stats.getPeakItemsPerSecond(),
                stats.getTotalTransferred(),
                be.getBenchmarkConfig()
        );
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
