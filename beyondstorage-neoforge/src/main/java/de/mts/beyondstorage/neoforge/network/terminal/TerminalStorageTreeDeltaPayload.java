package de.mts.beyondstorage.neoforge.network.terminal;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * S2C pull-delta payload for Terminal Tab 4 ({@code STORAGE TREE}) containing live HSM volume
 * metrics, hierarchical server nodes, and item/tag tiering policies.
 */
public record TerminalStorageTreeDeltaPayload(
        TerminalHeaderSnapshot header,
        List<VolumeView> volumes,
        List<PolicyView> policies
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<TerminalStorageTreeDeltaPayload> TYPE =
            new CustomPacketPayload.Type<>(
                    Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "terminal_storage_tree_delta")
            );

    public static final StreamCodec<FriendlyByteBuf, TerminalStorageTreeDeltaPayload> STREAM_CODEC =
            StreamCodec.of(TerminalStorageTreeDeltaPayload::encode, TerminalStorageTreeDeltaPayload::decode);

    public record ServerNodeView(
            long serverModuleId,
            long rackId,
            BlockPos rackPos,
            byte rackFacing3D,
            int baseU,
            int heightU,
            int volumeId,
            byte roleCode,
            boolean manualOverride,
            long used,
            long capacity,
            int driveCount,
            String label,
            String customName,
            String shortId,
            byte mediaCode,
            String mediaSummary,
            String mediaDetail,
            long storageBwPerTick,
            int currentHeatHu,
            int maxHeatHu
    ) {
        public ServerNodeView(
                long serverModuleId,
                long rackId,
                BlockPos rackPos,
                byte rackFacing3D,
                int baseU,
                int heightU,
                int volumeId,
                byte roleCode,
                boolean manualOverride,
                long used,
                long capacity,
                int driveCount,
                String label
        ) {
            this(
                    serverModuleId, rackId, rackPos, rackFacing3D, baseU, heightU, volumeId,
                    roleCode, manualOverride, used, capacity, driveCount, label,
                    "",
                    de.mts.beyondstorage.core.rack.ServerIdentity.formatShortServerId(rackId, baseU, serverModuleId),
                    de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.MEDIA_NONE,
                    driveCount + "x DRV",
                    driveCount + "x DRV",
                    0L, 0, 0
            );
        }

        public ServerNodeView {
            rackPos = (rackPos == null) ? BlockPos.ZERO : rackPos.immutable();
            label = (label == null) ? "" : label;
            customName = de.mts.beyondstorage.core.rack.ServerIdentity.sanitizeCustomName(customName);
            shortId = (shortId == null || shortId.isBlank())
                    ? de.mts.beyondstorage.core.rack.ServerIdentity.formatShortServerId(rackId, baseU, serverModuleId)
                    : shortId;
            mediaSummary = (mediaSummary == null) ? "" : mediaSummary;
            mediaDetail = (mediaDetail == null) ? "" : mediaDetail;
        }
    }

    public record VolumeView(
            int volumeId,
            String name,
            byte hysteresisStatus,
            int cacheHitRatePct,
            int tier0FillPct,
            int tier1FillPct,
            int tier2FillPct,
            long tier0Used,
            long tier0Cap,
            long tier1Used,
            long tier1Cap,
            long tier2Used,
            long tier2Cap,
            long destagingItemsPerSec,
            long promotionsPerSec,
            long bypassItemsPerSec,
            int tier0HighPct,
            int tier0LowPct,
            int tier1HighPct,
            int tier1LowPct,
            int promotionHeatThreshold,
            int decayIntervalTicks,
            List<ServerNodeView> servers
    ) {
        public VolumeView {
            name = (name == null) ? "" : name;
            servers = (servers == null) ? List.of() : List.copyOf(servers);
        }
    }

    public record PolicyView(
            int volumeId,
            boolean isTag,
            String targetId,
            byte policyCode
    ) {
        public PolicyView {
            targetId = (targetId == null) ? "" : targetId;
        }
    }

    public TerminalStorageTreeDeltaPayload {
        header = (header == null) ? TerminalHeaderSnapshot.OFFLINE : header;
        volumes = (volumes == null) ? List.of() : List.copyOf(volumes);
        policies = (policies == null) ? List.of() : List.copyOf(policies);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(FriendlyByteBuf buf, TerminalStorageTreeDeltaPayload payload) {
        TerminalHeaderSnapshot.encode(buf, payload.header);
        ByteBufCodecs.VAR_INT.encode(buf, payload.volumes.size());
        for (VolumeView v : payload.volumes) {
            ByteBufCodecs.VAR_INT.encode(buf, v.volumeId);
            ByteBufCodecs.STRING_UTF8.encode(buf, v.name);
            buf.writeByte(v.hysteresisStatus);
            ByteBufCodecs.VAR_INT.encode(buf, v.cacheHitRatePct);
            ByteBufCodecs.VAR_INT.encode(buf, v.tier0FillPct);
            ByteBufCodecs.VAR_INT.encode(buf, v.tier1FillPct);
            ByteBufCodecs.VAR_INT.encode(buf, v.tier2FillPct);
            ByteBufCodecs.VAR_LONG.encode(buf, v.tier0Used);
            ByteBufCodecs.VAR_LONG.encode(buf, v.tier0Cap);
            ByteBufCodecs.VAR_LONG.encode(buf, v.tier1Used);
            ByteBufCodecs.VAR_LONG.encode(buf, v.tier1Cap);
            ByteBufCodecs.VAR_LONG.encode(buf, v.tier2Used);
            ByteBufCodecs.VAR_LONG.encode(buf, v.tier2Cap);
            ByteBufCodecs.VAR_LONG.encode(buf, v.destagingItemsPerSec);
            ByteBufCodecs.VAR_LONG.encode(buf, v.promotionsPerSec);
            ByteBufCodecs.VAR_LONG.encode(buf, v.bypassItemsPerSec);
            ByteBufCodecs.VAR_INT.encode(buf, v.tier0HighPct);
            ByteBufCodecs.VAR_INT.encode(buf, v.tier0LowPct);
            ByteBufCodecs.VAR_INT.encode(buf, v.tier1HighPct);
            ByteBufCodecs.VAR_INT.encode(buf, v.tier1LowPct);
            ByteBufCodecs.VAR_INT.encode(buf, v.promotionHeatThreshold);
            ByteBufCodecs.VAR_INT.encode(buf, v.decayIntervalTicks);

            ByteBufCodecs.VAR_INT.encode(buf, v.servers.size());
            for (ServerNodeView s : v.servers) {
                ByteBufCodecs.VAR_LONG.encode(buf, s.serverModuleId);
                ByteBufCodecs.VAR_LONG.encode(buf, s.rackId);
                buf.writeBlockPos(s.rackPos);
                buf.writeByte(s.rackFacing3D);
                ByteBufCodecs.VAR_INT.encode(buf, s.baseU);
                ByteBufCodecs.VAR_INT.encode(buf, s.heightU);
                ByteBufCodecs.VAR_INT.encode(buf, s.volumeId);
                buf.writeByte(s.roleCode);
                buf.writeBoolean(s.manualOverride);
                ByteBufCodecs.VAR_LONG.encode(buf, s.used);
                ByteBufCodecs.VAR_LONG.encode(buf, s.capacity);
                ByteBufCodecs.VAR_INT.encode(buf, s.driveCount);
                ByteBufCodecs.STRING_UTF8.encode(buf, s.label);
                ByteBufCodecs.STRING_UTF8.encode(buf, s.customName);
                ByteBufCodecs.STRING_UTF8.encode(buf, s.shortId);
                buf.writeByte(s.mediaCode);
                ByteBufCodecs.STRING_UTF8.encode(buf, s.mediaSummary);
                ByteBufCodecs.STRING_UTF8.encode(buf, s.mediaDetail);
                ByteBufCodecs.VAR_LONG.encode(buf, s.storageBwPerTick);
                ByteBufCodecs.VAR_INT.encode(buf, s.currentHeatHu);
                ByteBufCodecs.VAR_INT.encode(buf, s.maxHeatHu);
            }
        }
        ByteBufCodecs.VAR_INT.encode(buf, payload.policies.size());
        for (PolicyView p : payload.policies) {
            ByteBufCodecs.VAR_INT.encode(buf, p.volumeId);
            buf.writeBoolean(p.isTag);
            ByteBufCodecs.STRING_UTF8.encode(buf, p.targetId);
            buf.writeByte(p.policyCode);
        }
    }

    public static TerminalStorageTreeDeltaPayload decode(FriendlyByteBuf buf) {
        TerminalHeaderSnapshot header = TerminalHeaderSnapshot.decode(buf);
        int volCount = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, 64);
        List<VolumeView> volumes = new ArrayList<>(volCount);
        for (int i = 0; i < volCount; i++) {
            int volumeId = ByteBufCodecs.VAR_INT.decode(buf);
            String name = ByteBufCodecs.STRING_UTF8.decode(buf);
            byte hysteresisStatus = buf.readByte();
            int hitPct = ByteBufCodecs.VAR_INT.decode(buf);
            int t0Pct = ByteBufCodecs.VAR_INT.decode(buf);
            int t1Pct = ByteBufCodecs.VAR_INT.decode(buf);
            int t2Pct = ByteBufCodecs.VAR_INT.decode(buf);
            long t0Used = ByteBufCodecs.VAR_LONG.decode(buf);
            long t0Cap = ByteBufCodecs.VAR_LONG.decode(buf);
            long t1Used = ByteBufCodecs.VAR_LONG.decode(buf);
            long t1Cap = ByteBufCodecs.VAR_LONG.decode(buf);
            long t2Used = ByteBufCodecs.VAR_LONG.decode(buf);
            long t2Cap = ByteBufCodecs.VAR_LONG.decode(buf);
            long destage = ByteBufCodecs.VAR_LONG.decode(buf);
            long promo = ByteBufCodecs.VAR_LONG.decode(buf);
            long bypass = ByteBufCodecs.VAR_LONG.decode(buf);
            int t0High = ByteBufCodecs.VAR_INT.decode(buf);
            int t0Low = ByteBufCodecs.VAR_INT.decode(buf);
            int t1High = ByteBufCodecs.VAR_INT.decode(buf);
            int t1Low = ByteBufCodecs.VAR_INT.decode(buf);
            int promoHeat = ByteBufCodecs.VAR_INT.decode(buf);
            int decayTicks = ByteBufCodecs.VAR_INT.decode(buf);

            int srvCount = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, 1024);
            List<ServerNodeView> servers = new ArrayList<>(srvCount);
            for (int s = 0; s < srvCount; s++) {
                servers.add(new ServerNodeView(
                        ByteBufCodecs.VAR_LONG.decode(buf),
                        ByteBufCodecs.VAR_LONG.decode(buf),
                        buf.readBlockPos(),
                        buf.readByte(),
                        ByteBufCodecs.VAR_INT.decode(buf),
                        ByteBufCodecs.VAR_INT.decode(buf),
                        ByteBufCodecs.VAR_INT.decode(buf),
                        buf.readByte(),
                        buf.readBoolean(),
                        ByteBufCodecs.VAR_LONG.decode(buf),
                        ByteBufCodecs.VAR_LONG.decode(buf),
                        ByteBufCodecs.VAR_INT.decode(buf),
                        ByteBufCodecs.STRING_UTF8.decode(buf),
                        ByteBufCodecs.STRING_UTF8.decode(buf),
                        ByteBufCodecs.STRING_UTF8.decode(buf),
                        buf.readByte(),
                        ByteBufCodecs.STRING_UTF8.decode(buf),
                        ByteBufCodecs.STRING_UTF8.decode(buf),
                        ByteBufCodecs.VAR_LONG.decode(buf),
                        ByteBufCodecs.VAR_INT.decode(buf),
                        ByteBufCodecs.VAR_INT.decode(buf)
                ));
            }
            volumes.add(new VolumeView(
                    volumeId, name, hysteresisStatus, hitPct,
                    t0Pct, t1Pct, t2Pct,
                    t0Used, t0Cap, t1Used, t1Cap, t2Used, t2Cap,
                    destage, promo, bypass,
                    t0High, t0Low, t1High, t1Low, promoHeat, decayTicks,
                    servers
            ));
        }
        int polCount = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, 512);
        List<PolicyView> policies = new ArrayList<>(polCount);
        for (int i = 0; i < polCount; i++) {
            policies.add(new PolicyView(
                    ByteBufCodecs.VAR_INT.decode(buf),
                    buf.readBoolean(),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    buf.readByte()
            ));
        }
        return new TerminalStorageTreeDeltaPayload(header, volumes, policies);
    }
}
