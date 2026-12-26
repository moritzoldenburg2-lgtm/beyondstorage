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
 * S2C pull-delta payload for Tab 1 ({@code COMPUTE & JOBS}). Sent strictly while {@code activeTab == 1}.
 */
public record TerminalComputeDeltaPayload(
        TerminalHeaderSnapshot header,
        int allocatedHighClock,
        int totalHighClock,
        int bestHighClockStepTicks,
        int allocatedManyCore,
        int totalManyCore,
        int bestManyCoreStepTicks,
        long totalRamMb,
        long activePlanRamMb,
        long pinnedPlanRamMb,
        long loadedKernelRamMb,
        boolean overcommitted,
        int activeCompileQueueSize,
        int effectiveBatchMultiplier,
        long effectiveGcuPerSec,
        long totalGcuPerSec,
        long maxGraphNodes,
        List<ActiveJobView> activeJobs,
        List<PinnedPlanView> pinnedPlans,
        List<RecentJobView> recentJobs
) implements CustomPacketPayload {
    public static final int MAX_JOBS = 128;
    public static final int MAX_PINNED_PLANS = 128;
    public static final int MAX_RECENT_JOBS = 10;

    public static final CustomPacketPayload.Type<TerminalComputeDeltaPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "terminal_compute_delta"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TerminalComputeDeltaPayload> STREAM_CODEC =
            StreamCodec.of(TerminalComputeDeltaPayload::encode, TerminalComputeDeltaPayload::decode);

    /**
     * Backward-compatible 19-argument constructor overload defaulting {@code recentJobs} to {@link List#of()}.
     */
    public TerminalComputeDeltaPayload(
            TerminalHeaderSnapshot header,
            int allocatedHighClock,
            int totalHighClock,
            int bestHighClockStepTicks,
            int allocatedManyCore,
            int totalManyCore,
            int bestManyCoreStepTicks,
            long totalRamMb,
            long activePlanRamMb,
            long pinnedPlanRamMb,
            long loadedKernelRamMb,
            boolean overcommitted,
            int activeCompileQueueSize,
            int effectiveBatchMultiplier,
            long effectiveGcuPerSec,
            long totalGcuPerSec,
            long maxGraphNodes,
            List<ActiveJobView> activeJobs,
            List<PinnedPlanView> pinnedPlans
    ) {
        this(
                header, allocatedHighClock, totalHighClock, bestHighClockStepTicks,
                allocatedManyCore, totalManyCore, bestManyCoreStepTicks,
                totalRamMb, activePlanRamMb, pinnedPlanRamMb, loadedKernelRamMb, overcommitted,
                activeCompileQueueSize, effectiveBatchMultiplier, effectiveGcuPerSec, totalGcuPerSec, maxGraphNodes,
                activeJobs, pinnedPlans, List.of()
        );
    }

    public record ActiveJobView(
            long jobId,
            Identifier targetId,
            byte targetKind,
            long targetAmount,
            byte status,
            float progress,
            long etaTicks,
            int virtualNodeCount,
            int externalNodeCount,
            int activeCores,
            long allocatedRamMb
    ) {
        public ActiveJobView(
                long jobId,
                Identifier targetId,
                byte targetKind,
                long targetAmount,
                byte status,
                float progress,
                long etaTicks,
                int virtualNodeCount,
                int externalNodeCount
        ) {
            this(jobId, targetId, targetKind, targetAmount, status, progress, etaTicks, virtualNodeCount, externalNodeCount, 1, 0L);
        }

        public static void encode(RegistryFriendlyByteBuf buf, ActiveJobView j) {
            ByteBufCodecs.VAR_LONG.encode(buf, j.jobId);
            Identifier.STREAM_CODEC.encode(buf, j.targetId);
            buf.writeByte(j.targetKind);
            ByteBufCodecs.VAR_LONG.encode(buf, j.targetAmount);
            buf.writeByte(j.status);
            buf.writeFloat(j.progress);
            ByteBufCodecs.VAR_LONG.encode(buf, j.etaTicks);
            ByteBufCodecs.VAR_INT.encode(buf, j.virtualNodeCount);
            ByteBufCodecs.VAR_INT.encode(buf, j.externalNodeCount);
            ByteBufCodecs.VAR_INT.encode(buf, j.activeCores);
            ByteBufCodecs.VAR_LONG.encode(buf, j.allocatedRamMb);
        }

        public static ActiveJobView decode(RegistryFriendlyByteBuf buf) {
            return new ActiveJobView(
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    Identifier.STREAM_CODEC.decode(buf),
                    buf.readByte(),
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    buf.readByte(),
                    buf.readFloat(),
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf)
            );
        }
    }

    public record PinnedPlanView(
            long planId,
            Identifier targetId,
            byte targetKind,
            long targetAmount,
            long ramMb,
            byte validity
    ) {
        public static void encode(RegistryFriendlyByteBuf buf, PinnedPlanView p) {
            ByteBufCodecs.VAR_LONG.encode(buf, p.planId);
            Identifier.STREAM_CODEC.encode(buf, p.targetId);
            buf.writeByte(p.targetKind);
            ByteBufCodecs.VAR_LONG.encode(buf, p.targetAmount);
            ByteBufCodecs.VAR_LONG.encode(buf, p.ramMb);
            buf.writeByte(p.validity);
        }

        public static PinnedPlanView decode(RegistryFriendlyByteBuf buf) {
            return new PinnedPlanView(
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    Identifier.STREAM_CODEC.decode(buf),
                    buf.readByte(),
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    buf.readByte()
            );
        }
    }

    public record RecentJobView(
            long jobId,
            Identifier outputId,
            byte resourceKind,
            long targetAmount,
            byte finalStatus,
            long elapsedTicks
    ) {
        public static void encode(RegistryFriendlyByteBuf buf, RecentJobView r) {
            ByteBufCodecs.VAR_LONG.encode(buf, r.jobId);
            Identifier.STREAM_CODEC.encode(buf, r.outputId);
            buf.writeByte(r.resourceKind);
            ByteBufCodecs.VAR_LONG.encode(buf, r.targetAmount);
            buf.writeByte(r.finalStatus);
            ByteBufCodecs.VAR_LONG.encode(buf, r.elapsedTicks);
        }

        public static RecentJobView decode(RegistryFriendlyByteBuf buf) {
            return new RecentJobView(
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    Identifier.STREAM_CODEC.decode(buf),
                    buf.readByte(),
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    buf.readByte(),
                    ByteBufCodecs.VAR_LONG.decode(buf)
            );
        }
    }

    public TerminalComputeDeltaPayload {
        activeJobs = (activeJobs.size() > MAX_JOBS) ? List.copyOf(activeJobs.subList(0, MAX_JOBS)) : List.copyOf(activeJobs);
        pinnedPlans = (pinnedPlans.size() > MAX_PINNED_PLANS)
                ? List.copyOf(pinnedPlans.subList(0, MAX_PINNED_PLANS))
                : List.copyOf(pinnedPlans);
        recentJobs = (recentJobs == null)
                ? List.of()
                : ((recentJobs.size() > MAX_RECENT_JOBS)
                        ? List.copyOf(recentJobs.subList(0, MAX_RECENT_JOBS))
                        : List.copyOf(recentJobs));
    }

    private static void encode(RegistryFriendlyByteBuf buf, TerminalComputeDeltaPayload p) {
        TerminalHeaderSnapshot.encode(buf, p.header);
        ByteBufCodecs.VAR_INT.encode(buf, p.allocatedHighClock);
        ByteBufCodecs.VAR_INT.encode(buf, p.totalHighClock);
        ByteBufCodecs.VAR_INT.encode(buf, p.bestHighClockStepTicks);
        ByteBufCodecs.VAR_INT.encode(buf, p.allocatedManyCore);
        ByteBufCodecs.VAR_INT.encode(buf, p.totalManyCore);
        ByteBufCodecs.VAR_INT.encode(buf, p.bestManyCoreStepTicks);
        ByteBufCodecs.VAR_LONG.encode(buf, p.totalRamMb);
        ByteBufCodecs.VAR_LONG.encode(buf, p.activePlanRamMb);
        ByteBufCodecs.VAR_LONG.encode(buf, p.pinnedPlanRamMb);
        ByteBufCodecs.VAR_LONG.encode(buf, p.loadedKernelRamMb);
        buf.writeBoolean(p.overcommitted);
        ByteBufCodecs.VAR_INT.encode(buf, p.activeCompileQueueSize);
        ByteBufCodecs.VAR_INT.encode(buf, p.effectiveBatchMultiplier);
        ByteBufCodecs.VAR_LONG.encode(buf, p.effectiveGcuPerSec);
        ByteBufCodecs.VAR_LONG.encode(buf, p.totalGcuPerSec);
        ByteBufCodecs.VAR_LONG.encode(buf, p.maxGraphNodes);
        ByteBufCodecs.VAR_INT.encode(buf, p.activeJobs.size());
        for (ActiveJobView j : p.activeJobs) {
            ActiveJobView.encode(buf, j);
        }
        ByteBufCodecs.VAR_INT.encode(buf, p.pinnedPlans.size());
        for (PinnedPlanView pin : p.pinnedPlans) {
            PinnedPlanView.encode(buf, pin);
        }
        ByteBufCodecs.VAR_INT.encode(buf, p.recentJobs.size());
        for (RecentJobView r : p.recentJobs) {
            RecentJobView.encode(buf, r);
        }
    }

    private static TerminalComputeDeltaPayload decode(RegistryFriendlyByteBuf buf) {
        TerminalHeaderSnapshot header = TerminalHeaderSnapshot.decode(buf);
        int allocHc = ByteBufCodecs.VAR_INT.decode(buf);
        int totalHc = ByteBufCodecs.VAR_INT.decode(buf);
        int bestHcTicks = ByteBufCodecs.VAR_INT.decode(buf);
        int allocMc = ByteBufCodecs.VAR_INT.decode(buf);
        int totalMc = ByteBufCodecs.VAR_INT.decode(buf);
        int bestMcTicks = ByteBufCodecs.VAR_INT.decode(buf);
        long totalRam = ByteBufCodecs.VAR_LONG.decode(buf);
        long activeRam = ByteBufCodecs.VAR_LONG.decode(buf);
        long pinnedRam = ByteBufCodecs.VAR_LONG.decode(buf);
        long kernelRam = ByteBufCodecs.VAR_LONG.decode(buf);
        boolean overcommit = buf.readBoolean();
        int queueSize = ByteBufCodecs.VAR_INT.decode(buf);
        int effBatch = ByteBufCodecs.VAR_INT.decode(buf);
        long effGcu = ByteBufCodecs.VAR_LONG.decode(buf);
        long totalGcu = ByteBufCodecs.VAR_LONG.decode(buf);
        long maxNodes = ByteBufCodecs.VAR_LONG.decode(buf);
        int jobCount = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, MAX_JOBS);
        List<ActiveJobView> jobs = new ArrayList<>(jobCount);
        for (int i = 0; i < jobCount; i++) {
            jobs.add(ActiveJobView.decode(buf));
        }
        int pinCount = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, MAX_PINNED_PLANS);
        List<PinnedPlanView> pins = new ArrayList<>(pinCount);
        for (int i = 0; i < pinCount; i++) {
            pins.add(PinnedPlanView.decode(buf));
        }
        int recentCount = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, MAX_RECENT_JOBS);
        List<RecentJobView> recent = new ArrayList<>(recentCount);
        for (int i = 0; i < recentCount; i++) {
            recent.add(RecentJobView.decode(buf));
        }
        return new TerminalComputeDeltaPayload(
                header, allocHc, totalHc, bestHcTicks, allocMc, totalMc, bestMcTicks,
                totalRam, activeRam, pinnedRam, kernelRam, overcommit,
                queueSize, effBatch, effGcu, totalGcu, maxNodes, jobs, pins, recent
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
