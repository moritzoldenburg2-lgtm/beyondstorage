package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Server-to-client pull-delta telemetry payload sent strictly while a player has
 * {@code TopLoaderGridMenu} open.
 */
public record TopLoaderGridTelemetryPayload(
        BlockPos drawerPos,
        BlockPos parentRackPos,
        int baseU,
        boolean powered,
        boolean throttled,
        int efficiencyPercent,
        int currentHeatHu,
        int maxHeatHu,
        int activeSataSasPorts,
        int totalSasPorts,
        int usedSasPorts,
        int occupiedBays,
        int totalControllerPorts,
        int installedSataSasDrives
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<TopLoaderGridTelemetryPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "toploader_grid_telemetry"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TopLoaderGridTelemetryPayload> STREAM_CODEC =
            StreamCodec.of(TopLoaderGridTelemetryPayload::encode, TopLoaderGridTelemetryPayload::decode);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(FriendlyByteBuf buf, TopLoaderGridTelemetryPayload p) {
        BlockPos.STREAM_CODEC.encode(buf, p.drawerPos);
        BlockPos.STREAM_CODEC.encode(buf, p.parentRackPos);
        buf.writeVarInt(p.baseU);
        buf.writeBoolean(p.powered);
        buf.writeBoolean(p.throttled);
        buf.writeVarInt(p.efficiencyPercent);
        buf.writeVarInt(p.currentHeatHu);
        buf.writeVarInt(p.maxHeatHu);
        buf.writeVarInt(p.activeSataSasPorts);
        buf.writeVarInt(p.totalSasPorts);
        buf.writeVarInt(p.usedSasPorts);
        buf.writeVarInt(p.occupiedBays);
        buf.writeVarInt(p.totalControllerPorts);
        buf.writeVarInt(p.installedSataSasDrives);
    }

    public static TopLoaderGridTelemetryPayload decode(FriendlyByteBuf buf) {
        return new TopLoaderGridTelemetryPayload(
                BlockPos.STREAM_CODEC.decode(buf),
                BlockPos.STREAM_CODEC.decode(buf),
                buf.readVarInt(),
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt()
        );
    }
}
