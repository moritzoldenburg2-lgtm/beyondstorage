package de.mts.beyondstorage.neoforge.network.terminal;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * S2C payload carrying the live crafting plan compilation preview while the Terminal's
 * crafting request modal is open.
 */
public record TerminalPlanPreviewPayload(
        long requestId,
        byte state,
        int progressNodes,
        int estimatedTotalNodes,
        boolean fromPinnedCache,
        byte compileStatus,
        byte planValidity,
        long targetKey,
        Identifier targetId,
        byte targetKind,
        long targetAmount,
        long totalRamMb,
        long freeRamMb,
        boolean powered,
        int peakCoresRequired,
        long totalFeCost,
        long estimatedTotalTicks,
        int virtualNodes,
        int externalNodes,
        List<PlanMaterialLine> materials
) implements CustomPacketPayload {
    public static final byte STATE_QUEUED = 0;
    public static final byte STATE_COMPILING = 1;
    public static final byte STATE_READY = 2;
    public static final byte STATE_FAILED = 3;

    public static final int MAX_MATERIALS = 256;

    public static final CustomPacketPayload.Type<TerminalPlanPreviewPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "terminal_plan_preview"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TerminalPlanPreviewPayload> STREAM_CODEC =
            StreamCodec.of(TerminalPlanPreviewPayload::encode, TerminalPlanPreviewPayload::decode);

    public record PlanMaterialLine(
            Identifier resourceId,
            byte kind,
            long required,
            long available,
            long missing
    ) {
        public static void encode(RegistryFriendlyByteBuf buf, PlanMaterialLine m) {
            Identifier.STREAM_CODEC.encode(buf, m.resourceId);
            buf.writeByte(m.kind);
            ByteBufCodecs.VAR_LONG.encode(buf, m.required);
            ByteBufCodecs.VAR_LONG.encode(buf, m.available);
            ByteBufCodecs.VAR_LONG.encode(buf, m.missing);
        }

        public static PlanMaterialLine decode(RegistryFriendlyByteBuf buf) {
            return new PlanMaterialLine(
                    Identifier.STREAM_CODEC.decode(buf),
                    buf.readByte(),
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf)
            );
        }
    }

    public TerminalPlanPreviewPayload {
        materials = (materials.size() > MAX_MATERIALS)
                ? List.copyOf(materials.subList(0, MAX_MATERIALS))
                : List.copyOf(materials);
    }

    private static void encode(RegistryFriendlyByteBuf buf, TerminalPlanPreviewPayload p) {
        ByteBufCodecs.VAR_LONG.encode(buf, p.requestId);
        buf.writeByte(p.state);
        ByteBufCodecs.VAR_INT.encode(buf, p.progressNodes);
        ByteBufCodecs.VAR_INT.encode(buf, p.estimatedTotalNodes);
        int flags = (p.fromPinnedCache ? 1 : 0) | (p.powered ? 2 : 0);
        buf.writeByte(flags);
        buf.writeByte(p.compileStatus);
        buf.writeByte(p.planValidity);
        ByteBufCodecs.VAR_LONG.encode(buf, p.targetKey);
        Identifier.STREAM_CODEC.encode(buf, p.targetId);
        buf.writeByte(p.targetKind);
        ByteBufCodecs.VAR_LONG.encode(buf, p.targetAmount);
        ByteBufCodecs.VAR_LONG.encode(buf, p.totalRamMb);
        ByteBufCodecs.VAR_LONG.encode(buf, p.freeRamMb);
        ByteBufCodecs.VAR_INT.encode(buf, p.peakCoresRequired);
        ByteBufCodecs.VAR_LONG.encode(buf, p.totalFeCost);
        ByteBufCodecs.VAR_LONG.encode(buf, p.estimatedTotalTicks);
        ByteBufCodecs.VAR_INT.encode(buf, p.virtualNodes);
        ByteBufCodecs.VAR_INT.encode(buf, p.externalNodes);
        ByteBufCodecs.VAR_INT.encode(buf, p.materials.size());
        for (PlanMaterialLine m : p.materials) {
            PlanMaterialLine.encode(buf, m);
        }
    }

    private static TerminalPlanPreviewPayload decode(RegistryFriendlyByteBuf buf) {
        long reqId = ByteBufCodecs.VAR_LONG.decode(buf);
        byte state = buf.readByte();
        int prog = ByteBufCodecs.VAR_INT.decode(buf);
        int est = ByteBufCodecs.VAR_INT.decode(buf);
        int flags = buf.readUnsignedByte();
        byte status = buf.readByte();
        byte validity = buf.readByte();
        long targetKey = ByteBufCodecs.VAR_LONG.decode(buf);
        Identifier targetId = Identifier.STREAM_CODEC.decode(buf);
        byte targetKind = buf.readByte();
        long targetAmt = ByteBufCodecs.VAR_LONG.decode(buf);
        long totalRam = ByteBufCodecs.VAR_LONG.decode(buf);
        long freeRam = ByteBufCodecs.VAR_LONG.decode(buf);
        int peakCores = ByteBufCodecs.VAR_INT.decode(buf);
        long feCost = ByteBufCodecs.VAR_LONG.decode(buf);
        long estTicks = ByteBufCodecs.VAR_LONG.decode(buf);
        int vNodes = ByteBufCodecs.VAR_INT.decode(buf);
        int eNodes = ByteBufCodecs.VAR_INT.decode(buf);
        int matCount = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, MAX_MATERIALS);
        List<PlanMaterialLine> mats = new ArrayList<>(matCount);
        for (int i = 0; i < matCount; i++) {
            mats.add(PlanMaterialLine.decode(buf));
        }
        return new TerminalPlanPreviewPayload(
                reqId, state, prog, est, (flags & 1) != 0, status, validity,
                targetKey, targetId, targetKind, targetAmt, totalRam, freeRam, (flags & 2) != 0,
                peakCores, feCost, estTicks, vNodes, eNodes, mats
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
