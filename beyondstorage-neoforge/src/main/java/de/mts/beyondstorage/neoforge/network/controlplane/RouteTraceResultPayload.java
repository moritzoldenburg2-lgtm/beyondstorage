package de.mts.beyondstorage.neoforge.network.controlplane;

import de.mts.beyondstorage.core.controlplane.RouteDiagnosticCode;
import de.mts.beyondstorage.core.controlplane.RouteTraceHop;
import de.mts.beyondstorage.core.controlplane.RouteTraceResult;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * S2C payload carrying a hop-by-hop {@link RouteTraceResult} diagnostic trace.
 */
public record RouteTraceResultPayload(
        long srcDeviceNodeId,
        long dstDeviceNodeId,
        boolean reachable,
        byte finalCodeOrdinal,
        long bottleneckMbps,
        int simulatedRttUs,
        int matchedAclRuleId,
        int grantedPermissions,
        List<HopEntry> hops
) implements CustomPacketPayload {
    private static final RouteDiagnosticCode[] CODES = RouteDiagnosticCode.values();
    private static final int MAX_HOPS = 256;
    private static final int MAX_TEXT_LEN = 128;

    public static final CustomPacketPayload.Type<RouteTraceResultPayload> TYPE =
            new CustomPacketPayload.Type<>(
                    Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "route_trace_result")
            );

    public static final StreamCodec<FriendlyByteBuf, RouteTraceResultPayload> STREAM_CODEC =
            StreamCodec.of(RouteTraceResultPayload::encode, RouteTraceResultPayload::decode);

    public record HopEntry(
            int hopIndex,
            long deviceNodeId,
            String deviceName,
            int portIndex,
            int vlanId,
            String action,
            long bottleneckMbps,
            byte codeOrdinal
    ) {
        public HopEntry {
            hopIndex = Math.max(0, hopIndex);
            deviceName = clampText(deviceName);
            action = clampText(action);
            bottleneckMbps = Math.max(0L, bottleneckMbps);
        }

        public RouteDiagnosticCode code() {
            int idx = codeOrdinal & 0xFF;
            return (idx < CODES.length) ? CODES[idx] : RouteDiagnosticCode.UNKNOWN_ENDPOINT;
        }

        public RouteTraceHop toHop() {
            return new RouteTraceHop(
                    this.hopIndex,
                    this.deviceNodeId,
                    this.deviceName,
                    this.portIndex,
                    this.vlanId,
                    this.action,
                    this.bottleneckMbps,
                    code()
            );
        }

        public static HopEntry fromHop(RouteTraceHop hop) {
            return new HopEntry(
                    hop.hopIndex(),
                    hop.deviceNodeId(),
                    hop.deviceName(),
                    hop.portIndex(),
                    hop.vlanId(),
                    hop.action(),
                    hop.bottleneckMbps(),
                    (byte) hop.code().ordinal()
            );
        }
    }

    public RouteTraceResultPayload {
        bottleneckMbps = Math.max(0L, bottleneckMbps);
        simulatedRttUs = Math.max(0, simulatedRttUs);
        if (hops == null || hops.isEmpty()) {
            hops = List.of();
        } else {
            hops = List.copyOf(hops.size() > MAX_HOPS ? hops.subList(0, MAX_HOPS) : hops);
        }
    }

    public RouteDiagnosticCode finalCode() {
        int idx = finalCodeOrdinal & 0xFF;
        return (idx < CODES.length) ? CODES[idx] : RouteDiagnosticCode.UNKNOWN_ENDPOINT;
    }

    public RouteTraceResult toResult() {
        List<RouteTraceHop> converted = new ArrayList<>(this.hops.size());
        for (HopEntry h : this.hops) {
            converted.add(h.toHop());
        }
        return new RouteTraceResult(
                this.reachable,
                finalCode(),
                this.bottleneckMbps,
                this.simulatedRttUs,
                this.matchedAclRuleId,
                this.grantedPermissions,
                converted
        );
    }

    public static RouteTraceResultPayload fromResult(
            long srcDeviceNodeId,
            long dstDeviceNodeId,
            RouteTraceResult result
    ) {
        List<HopEntry> entries = new ArrayList<>(result.hops().size());
        for (RouteTraceHop hop : result.hops()) {
            entries.add(HopEntry.fromHop(hop));
        }
        return new RouteTraceResultPayload(
                srcDeviceNodeId,
                dstDeviceNodeId,
                result.reachable(),
                (byte) result.finalCode().ordinal(),
                result.bottleneckMbps(),
                result.simulatedRttUs(),
                result.matchedAclRuleId(),
                result.grantedPermissions(),
                entries
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(FriendlyByteBuf buf, RouteTraceResultPayload p) {
        ByteBufCodecs.VAR_LONG.encode(buf, p.srcDeviceNodeId);
        ByteBufCodecs.VAR_LONG.encode(buf, p.dstDeviceNodeId);
        buf.writeBoolean(p.reachable);
        buf.writeByte(p.finalCodeOrdinal);
        ByteBufCodecs.VAR_LONG.encode(buf, p.bottleneckMbps);
        ByteBufCodecs.VAR_INT.encode(buf, p.simulatedRttUs);
        ByteBufCodecs.VAR_INT.encode(buf, p.matchedAclRuleId);
        ByteBufCodecs.VAR_INT.encode(buf, p.grantedPermissions);
        ByteBufCodecs.VAR_INT.encode(buf, p.hops.size());
        for (HopEntry hop : p.hops) {
            ByteBufCodecs.VAR_INT.encode(buf, hop.hopIndex);
            ByteBufCodecs.VAR_LONG.encode(buf, hop.deviceNodeId);
            ByteBufCodecs.STRING_UTF8.encode(buf, hop.deviceName);
            ByteBufCodecs.VAR_INT.encode(buf, hop.portIndex);
            ByteBufCodecs.VAR_INT.encode(buf, hop.vlanId);
            ByteBufCodecs.STRING_UTF8.encode(buf, hop.action);
            ByteBufCodecs.VAR_LONG.encode(buf, hop.bottleneckMbps);
            buf.writeByte(hop.codeOrdinal);
        }
    }

    public static RouteTraceResultPayload decode(FriendlyByteBuf buf) {
        long src = ByteBufCodecs.VAR_LONG.decode(buf);
        long dst = ByteBufCodecs.VAR_LONG.decode(buf);
        boolean reachable = buf.readBoolean();
        byte finalCode = buf.readByte();
        long bottleneck = ByteBufCodecs.VAR_LONG.decode(buf);
        int rttUs = ByteBufCodecs.VAR_INT.decode(buf);
        int matchedRule = ByteBufCodecs.VAR_INT.decode(buf);
        int perms = ByteBufCodecs.VAR_INT.decode(buf);
        int count = Math.min(Math.max(0, ByteBufCodecs.VAR_INT.decode(buf)), MAX_HOPS);
        List<HopEntry> hops = (count == 0) ? List.of() : new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            hops.add(new HopEntry(
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    buf.readByte()
            ));
        }
        return new RouteTraceResultPayload(src, dst, reachable, finalCode, bottleneck, rttUs, matchedRule, perms, hops);
    }

    private static String clampText(@Nullable String s) {
        if (s == null) {
            return "";
        }
        return s.length() > MAX_TEXT_LEN ? s.substring(0, MAX_TEXT_LEN) : s;
    }
}
