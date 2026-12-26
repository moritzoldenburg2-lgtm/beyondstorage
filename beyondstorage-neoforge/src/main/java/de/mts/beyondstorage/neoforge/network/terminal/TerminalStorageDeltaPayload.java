package de.mts.beyondstorage.neoforge.network.terminal;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStackTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * S2C pull-delta payload for Tab 0 ({@code STORAGE}). Sent strictly while {@code activeTab == 0}.
 */
public record TerminalStorageDeltaPayload(
        TerminalHeaderSnapshot header,
        List<StorageEntryView> entries,
        long itemUsed,
        long itemCapacity,
        long fluidUsed,
        long fluidCapacity,
        long currentBwSubUnits,
        long maxBwSubUnits,
        List<RecentJobSummary> recentJobs,
        List<MiniJobEntry> miniJobs,
        long ingressBwSubUnitsPerTick,
        long egressBwSubUnitsPerTick,
        long totalBwSubUnitsPerTick,
        long maxBwSubUnitsPerTick,
        long driveBwUsedSubUnitsPerTick,
        long driveBwCapacitySubUnitsPerTick
) implements CustomPacketPayload {
    public static final int MAX_ENTRIES = 1_024;
    public static final int MAX_RECENT_JOBS = 5;
    public static final int MAX_MINI_JOBS = 5;

    public static final CustomPacketPayload.Type<TerminalStorageDeltaPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "terminal_storage_delta"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TerminalStorageDeltaPayload> STREAM_CODEC =
            StreamCodec.of(TerminalStorageDeltaPayload::encode, TerminalStorageDeltaPayload::decode);

    /**
     * Backward-compatible constructor overload defaulting {@code miniJobs} to an empty list
     * and live latched bandwidth metrics from {@code currentBwSubUnits}/{@code maxBwSubUnits}.
     */
    public TerminalStorageDeltaPayload(
            TerminalHeaderSnapshot header,
            List<StorageEntryView> entries,
            long itemUsed,
            long itemCapacity,
            long fluidUsed,
            long fluidCapacity,
            long currentBwSubUnits,
            long maxBwSubUnits,
            List<RecentJobSummary> recentJobs
    ) {
        this(header, entries, itemUsed, itemCapacity, fluidUsed, fluidCapacity,
                currentBwSubUnits, maxBwSubUnits, recentJobs, List.of());
    }

    /**
     * Backward-compatible 10-argument constructor overload defaulting latched bandwidth metrics.
     */
    public TerminalStorageDeltaPayload(
            TerminalHeaderSnapshot header,
            List<StorageEntryView> entries,
            long itemUsed,
            long itemCapacity,
            long fluidUsed,
            long fluidCapacity,
            long currentBwSubUnits,
            long maxBwSubUnits,
            List<RecentJobSummary> recentJobs,
            List<MiniJobEntry> miniJobs
    ) {
        this(header, entries, itemUsed, itemCapacity, fluidUsed, fluidCapacity,
                currentBwSubUnits, maxBwSubUnits, recentJobs, miniJobs,
                0L, 0L, currentBwSubUnits, maxBwSubUnits, 0L, 0L);
    }

    public record StorageEntryView(
            long resourceKey,
            byte resourceKind,
            Identifier resourceId,
            Optional<ItemStackTemplate> itemTemplate,
            long amount,
            boolean craftable,
            boolean fromSubnet,
            int routedVlanId
    ) {
        public StorageEntryView(
                long resourceKey,
                byte resourceKind,
                Identifier resourceId,
                Optional<ItemStackTemplate> itemTemplate,
                long amount,
                boolean craftable,
                boolean fromSubnet
        ) {
            this(resourceKey, resourceKind, resourceId, itemTemplate, amount, craftable, fromSubnet, 0);
        }

        public static void encode(RegistryFriendlyByteBuf buf, StorageEntryView e) {
            ByteBufCodecs.VAR_LONG.encode(buf, e.resourceKey);
            buf.writeByte(e.resourceKind);
            Identifier.STREAM_CODEC.encode(buf, e.resourceId);
            ByteBufCodecs.VAR_LONG.encode(buf, e.amount);
            int flags = (e.craftable ? 1 : 0)
                    | (e.fromSubnet ? 2 : 0)
                    | (e.itemTemplate.isPresent() ? 4 : 0)
                    | (e.routedVlanId > 0 ? 8 : 0);
            buf.writeByte(flags);
            e.itemTemplate.ifPresent(t -> ItemStackTemplate.STREAM_CODEC.encode(buf, t));
            if (e.routedVlanId > 0) {
                ByteBufCodecs.VAR_INT.encode(buf, e.routedVlanId);
            }
        }

        public static StorageEntryView decode(RegistryFriendlyByteBuf buf) {
            long key = ByteBufCodecs.VAR_LONG.decode(buf);
            byte kind = buf.readByte();
            Identifier id = Identifier.STREAM_CODEC.decode(buf);
            long amount = ByteBufCodecs.VAR_LONG.decode(buf);
            int flags = buf.readUnsignedByte();
            Optional<ItemStackTemplate> tmpl = (flags & 4) != 0
                    ? Optional.of(ItemStackTemplate.STREAM_CODEC.decode(buf))
                    : Optional.empty();
            int routedVlan = (flags & 8) != 0 ? Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, 4094) : 0;
            return new StorageEntryView(key, kind, id, tmpl, amount, (flags & 1) != 0, (flags & 2) != 0, routedVlan);
        }
    }

    public record RecentJobSummary(
            long jobId,
            Identifier targetId,
            byte targetKind,
            byte status,
            int progressPercent
    ) {
        public static void encode(RegistryFriendlyByteBuf buf, RecentJobSummary j) {
            ByteBufCodecs.VAR_LONG.encode(buf, j.jobId);
            Identifier.STREAM_CODEC.encode(buf, j.targetId);
            buf.writeByte(j.targetKind);
            buf.writeByte(j.status);
            ByteBufCodecs.VAR_INT.encode(buf, j.progressPercent);
        }

        public static RecentJobSummary decode(RegistryFriendlyByteBuf buf) {
            return new RecentJobSummary(
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    Identifier.STREAM_CODEC.decode(buf),
                    buf.readByte(),
                    buf.readByte(),
                    ByteBufCodecs.VAR_INT.decode(buf)
            );
        }
    }

    public record MiniJobEntry(
            long jobId,
            String label,
            long amount,
            int progressPercent
    ) {
        public static void encode(RegistryFriendlyByteBuf buf, MiniJobEntry m) {
            ByteBufCodecs.VAR_LONG.encode(buf, m.jobId);
            ByteBufCodecs.STRING_UTF8.encode(buf, m.label);
            ByteBufCodecs.VAR_LONG.encode(buf, m.amount);
            ByteBufCodecs.VAR_INT.encode(buf, m.progressPercent);
        }

        public static MiniJobEntry decode(RegistryFriendlyByteBuf buf) {
            return new MiniJobEntry(
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf)
            );
        }
    }

    public TerminalStorageDeltaPayload {
        entries = (entries.size() > MAX_ENTRIES) ? List.copyOf(entries.subList(0, MAX_ENTRIES)) : List.copyOf(entries);
        recentJobs = (recentJobs.size() > MAX_RECENT_JOBS)
                ? List.copyOf(recentJobs.subList(0, MAX_RECENT_JOBS))
                : List.copyOf(recentJobs);
        miniJobs = (miniJobs.size() > MAX_MINI_JOBS)
                ? List.copyOf(miniJobs.subList(0, MAX_MINI_JOBS))
                : List.copyOf(miniJobs);
    }

    private static void encode(RegistryFriendlyByteBuf buf, TerminalStorageDeltaPayload p) {
        TerminalHeaderSnapshot.encode(buf, p.header);
        ByteBufCodecs.VAR_INT.encode(buf, p.entries.size());
        for (StorageEntryView e : p.entries) {
            StorageEntryView.encode(buf, e);
        }
        ByteBufCodecs.VAR_LONG.encode(buf, p.itemUsed);
        ByteBufCodecs.VAR_LONG.encode(buf, p.itemCapacity);
        ByteBufCodecs.VAR_LONG.encode(buf, p.fluidUsed);
        ByteBufCodecs.VAR_LONG.encode(buf, p.fluidCapacity);
        ByteBufCodecs.VAR_LONG.encode(buf, p.currentBwSubUnits);
        ByteBufCodecs.VAR_LONG.encode(buf, p.maxBwSubUnits);
        ByteBufCodecs.VAR_INT.encode(buf, p.recentJobs.size());
        for (RecentJobSummary j : p.recentJobs) {
            RecentJobSummary.encode(buf, j);
        }
        ByteBufCodecs.VAR_INT.encode(buf, p.miniJobs.size());
        for (MiniJobEntry m : p.miniJobs) {
            MiniJobEntry.encode(buf, m);
        }
        ByteBufCodecs.VAR_LONG.encode(buf, p.ingressBwSubUnitsPerTick);
        ByteBufCodecs.VAR_LONG.encode(buf, p.egressBwSubUnitsPerTick);
        ByteBufCodecs.VAR_LONG.encode(buf, p.totalBwSubUnitsPerTick);
        ByteBufCodecs.VAR_LONG.encode(buf, p.maxBwSubUnitsPerTick);
        ByteBufCodecs.VAR_LONG.encode(buf, p.driveBwUsedSubUnitsPerTick);
        ByteBufCodecs.VAR_LONG.encode(buf, p.driveBwCapacitySubUnitsPerTick);
    }

    private static TerminalStorageDeltaPayload decode(RegistryFriendlyByteBuf buf) {
        TerminalHeaderSnapshot header = TerminalHeaderSnapshot.decode(buf);
        int entryCount = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, MAX_ENTRIES);
        List<StorageEntryView> entries = new ArrayList<>(entryCount);
        for (int i = 0; i < entryCount; i++) {
            entries.add(StorageEntryView.decode(buf));
        }
        long itemUsed = ByteBufCodecs.VAR_LONG.decode(buf);
        long itemCap = ByteBufCodecs.VAR_LONG.decode(buf);
        long fluidUsed = ByteBufCodecs.VAR_LONG.decode(buf);
        long fluidCap = ByteBufCodecs.VAR_LONG.decode(buf);
        long curBw = ByteBufCodecs.VAR_LONG.decode(buf);
        long maxBw = ByteBufCodecs.VAR_LONG.decode(buf);
        int jobCount = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, MAX_RECENT_JOBS);
        List<RecentJobSummary> jobs = new ArrayList<>(jobCount);
        for (int i = 0; i < jobCount; i++) {
            jobs.add(RecentJobSummary.decode(buf));
        }
        int miniCount = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, MAX_MINI_JOBS);
        List<MiniJobEntry> miniJobs = new ArrayList<>(miniCount);
        for (int i = 0; i < miniCount; i++) {
            miniJobs.add(MiniJobEntry.decode(buf));
        }
        long inBw = ByteBufCodecs.VAR_LONG.decode(buf);
        long outBw = ByteBufCodecs.VAR_LONG.decode(buf);
        long totalBw = ByteBufCodecs.VAR_LONG.decode(buf);
        long maxBwPerTick = ByteBufCodecs.VAR_LONG.decode(buf);
        long driveBwUsed = ByteBufCodecs.VAR_LONG.decode(buf);
        long driveBwCap = ByteBufCodecs.VAR_LONG.decode(buf);
        return new TerminalStorageDeltaPayload(
                header, entries, itemUsed, itemCap, fluidUsed, fluidCap, curBw, maxBw, jobs, miniJobs,
                inBw, outBw, totalBw, maxBwPerTick, driveBwUsed, driveBwCap
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
