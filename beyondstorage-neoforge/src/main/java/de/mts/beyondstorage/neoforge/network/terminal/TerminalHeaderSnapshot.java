package de.mts.beyondstorage.neoforge.network.terminal;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Shared header telemetry included with every tab-driven terminal delta payload.
 */
public record TerminalHeaderSnapshot(
        long networkId,
        boolean powered,
        boolean portDeficit,
        boolean ramOvercommitted,
        boolean hasThrottledRack,
        boolean wireless,
        int apDistanceChunks,
        int apRangeChunks,
        long revision
) {
    public static final TerminalHeaderSnapshot OFFLINE =
            new TerminalHeaderSnapshot(0L, false, false, false, false, false, -1, 0, 0L);

    public static final StreamCodec<FriendlyByteBuf, TerminalHeaderSnapshot> STREAM_CODEC =
            StreamCodec.of(TerminalHeaderSnapshot::encode, TerminalHeaderSnapshot::decode);

    public static void encode(FriendlyByteBuf buf, TerminalHeaderSnapshot h) {
        ByteBufCodecs.VAR_LONG.encode(buf, h.networkId);
        int flags = (h.powered ? 1 : 0)
                | (h.portDeficit ? 2 : 0)
                | (h.ramOvercommitted ? 4 : 0)
                | (h.hasThrottledRack ? 8 : 0)
                | (h.wireless ? 16 : 0);
        buf.writeByte(flags);
        ByteBufCodecs.VAR_INT.encode(buf, h.apDistanceChunks);
        ByteBufCodecs.VAR_INT.encode(buf, h.apRangeChunks);
        ByteBufCodecs.VAR_LONG.encode(buf, h.revision);
    }

    public static TerminalHeaderSnapshot decode(FriendlyByteBuf buf) {
        long networkId = ByteBufCodecs.VAR_LONG.decode(buf);
        int flags = buf.readUnsignedByte();
        int apDist = ByteBufCodecs.VAR_INT.decode(buf);
        int apRange = ByteBufCodecs.VAR_INT.decode(buf);
        long rev = ByteBufCodecs.VAR_LONG.decode(buf);
        return new TerminalHeaderSnapshot(
                networkId,
                (flags & 1) != 0,
                (flags & 2) != 0,
                (flags & 4) != 0,
                (flags & 8) != 0,
                (flags & 16) != 0,
                apDist,
                apRange,
                rev
        );
    }

    public boolean isOnline() {
        return this.networkId > 0L && this.powered && !this.portDeficit;
    }
}
