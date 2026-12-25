package de.mts.beyondstorage.neoforge.menu;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

/**
 * Immutable context describing how a unified {@code TerminalMenu} was opened
 * ({@code terminal} block, {@code rack_terminal} 1U KVM console, or wireless {@code network_tablet}).
 */
public record TerminalAccessContext(
        byte accessMode,
        BlockPos blockPos,
        int rackBaseU,
        long boundNetworkId,
        Identifier boundDimensionId
) {
    public static final byte MODE_TERMINAL_BLOCK = 0;
    public static final byte MODE_RACK_TERMINAL = 1;
    public static final byte MODE_TABLET = 2;

    private static final Identifier DEFAULT_DIM = Identifier.withDefaultNamespace("overworld");

    public static final StreamCodec<FriendlyByteBuf, TerminalAccessContext> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public TerminalAccessContext decode(FriendlyByteBuf buf) {
            byte mode = buf.readByte();
            BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
            int baseU = buf.readVarInt();
            long netId = buf.readVarLong();
            Identifier dimId = Identifier.STREAM_CODEC.decode(buf);
            return new TerminalAccessContext(mode, pos, baseU, netId, dimId);
        }

        @Override
        public void encode(FriendlyByteBuf buf, TerminalAccessContext ctx) {
            buf.writeByte(ctx.accessMode);
            BlockPos.STREAM_CODEC.encode(buf, ctx.blockPos);
            buf.writeVarInt(ctx.rackBaseU);
            buf.writeVarLong(ctx.boundNetworkId);
            Identifier.STREAM_CODEC.encode(buf, ctx.boundDimensionId);
        }
    };

    public TerminalAccessContext {
        blockPos = (blockPos == null) ? BlockPos.ZERO : blockPos.immutable();
        boundDimensionId = (boundDimensionId == null) ? DEFAULT_DIM : boundDimensionId;
    }

    public static TerminalAccessContext terminalBlock(BlockPos pos) {
        return new TerminalAccessContext(MODE_TERMINAL_BLOCK, pos, -1, 0L, DEFAULT_DIM);
    }

    public static TerminalAccessContext rackTerminal(BlockPos rackPos, int baseU) {
        return new TerminalAccessContext(MODE_RACK_TERMINAL, rackPos, baseU, 0L, DEFAULT_DIM);
    }

    public static TerminalAccessContext tablet(long networkId, Identifier dimensionId) {
        return new TerminalAccessContext(
                MODE_TABLET,
                BlockPos.ZERO,
                -1,
                networkId,
                dimensionId != null ? dimensionId : Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "unknown")
        );
    }
}
