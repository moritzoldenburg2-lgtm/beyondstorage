package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.block.TopLoaderGeometry;
import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import de.mts.beyondstorage.neoforge.blockentity.TopLoaderDrawerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Pull-on-demand inspection payloads for top-loader drawer bays. Zero traffic is generated when
 * no player is actively looking at a drawer.
 */
public record TopLoaderInspectPayload(
        BlockPos drawerPos,
        long revision,
        int activePortCount,
        List<BayInspectEntry> entries
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<TopLoaderInspectPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "toploader_inspect"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TopLoaderInspectPayload> STREAM_CODEC =
            StreamCodec.of(TopLoaderInspectPayload::encode, TopLoaderInspectPayload::decode);

    public TopLoaderInspectPayload {
        activePortCount = Math.clamp(activePortCount, 0, TopLoaderGeometry.BAY_COUNT);
        entries = (entries == null || entries.isEmpty()) ? List.of() : List.copyOf(entries);
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(FriendlyByteBuf buf, TopLoaderInspectPayload p) {
        BlockPos.STREAM_CODEC.encode(buf, p.drawerPos);
        buf.writeVarLong(p.revision);
        buf.writeVarInt(p.activePortCount);
        buf.writeVarInt(p.entries.size());
        for (BayInspectEntry entry : p.entries) {
            BayInspectEntry.encode(buf, entry);
        }
    }

    public static TopLoaderInspectPayload decode(FriendlyByteBuf buf) {
        BlockPos drawerPos = BlockPos.STREAM_CODEC.decode(buf);
        long revision = buf.readVarLong();
        int activePortCount = buf.readVarInt();
        int count = Math.clamp(buf.readVarInt(), 0, TopLoaderGeometry.BAY_COUNT);
        List<BayInspectEntry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            entries.add(BayInspectEntry.decode(buf));
        }
        return new TopLoaderInspectPayload(drawerPos, revision, activePortCount, entries);
    }

    public record BayInspectEntry(
            byte bayIndex,
            Identifier driveItemId,
            long usedAmount,
            long capacity
    ) {
        public static void encode(FriendlyByteBuf buf, BayInspectEntry e) {
            buf.writeByte(e.bayIndex);
            Identifier.STREAM_CODEC.encode(buf, e.driveItemId);
            buf.writeVarLong(e.usedAmount);
            buf.writeVarLong(e.capacity);
        }

        public static BayInspectEntry decode(FriendlyByteBuf buf) {
            return new BayInspectEntry(
                    buf.readByte(),
                    Identifier.STREAM_CODEC.decode(buf),
                    buf.readVarLong(),
                    buf.readVarLong()
            );
        }
    }

    /**
     * Client-to-server request asking for a fresh inspection snapshot of {@code drawerPos}.
     */
    public record Request(BlockPos drawerPos) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<Request> TYPE =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "toploader_inspect_request"));

        public static final StreamCodec<RegistryFriendlyByteBuf, Request> STREAM_CODEC =
                StreamCodec.of(Request::encode, Request::decode);

        private static final double MAX_INSPECT_DISTANCE_SQ = 12.0 * 12.0;

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        public static void encode(FriendlyByteBuf buf, Request req) {
            BlockPos.STREAM_CODEC.encode(buf, req.drawerPos);
        }

        public static Request decode(FriendlyByteBuf buf) {
            return new Request(BlockPos.STREAM_CODEC.decode(buf));
        }

        public static void handleOnServer(Request payload, IPayloadContext context) {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            ServerLevel level = player.level();
            BlockPos pos = payload.drawerPos;
            if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > MAX_INSPECT_DISTANCE_SQ) {
                return;
            }
            if (!level.isLoaded(pos)) {
                return;
            }
            if (!(level.getBlockEntity(pos) instanceof TopLoaderDrawerBlockEntity drawerBe)) {
                return;
            }
            ServerRackBlockEntity rackBe = drawerBe.resolveParentRack(level);
            if (rackBe == null) {
                return;
            }
            TopLoaderInspectPayload response = rackBe.buildTopLoaderInspectPayload(level, pos, drawerBe.getBaseU());
            if (response != null) {
                PacketDistributor.sendToPlayer(player, response);
            }
        }
    }
}
