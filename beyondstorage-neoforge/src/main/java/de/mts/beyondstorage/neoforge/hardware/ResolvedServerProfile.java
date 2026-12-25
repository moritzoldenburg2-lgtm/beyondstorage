package de.mts.beyondstorage.neoforge.hardware;

import de.mts.beyondstorage.core.compute.ComputeProfile;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;

/**
 * Resolved server telemetry for {@code server_bench} live previews and direct conversion into a
 * core {@link RackModuleSpec}.
 */
public record ResolvedServerProfile(
        int heightU,
        byte frontVariant,
        int effectiveExpansionSlots,
        int usedExpansionSlots,
        int effectiveDriveBays,
        int usedDriveBays,
        int maxChassisDriveBays,
        int totalPcieLanes,
        int usedPcieLanes,
        boolean noLocalRamWarning,
        boolean sxmSynergyActive,
        int highClockCores,
        int bestHighClockStepTicks,
        int manyCoreCores,
        int bestManyCoreStepTicks,
        long totalRamMb,
        int gpuBatchFactor,
        long gpuGcuPerSec,
        long gpuMaxGraphNodes,
        int gpuLoadHeatHu,
        int researchSpeedBonusBps,
        int bonusBandwidthPerTick,
        int fePerTick,
        int idleHeatHu,
        int maxHeatHu,
        long[] partitionIds,
        ComputeProfile computeProfile
) {
    private static final long[] EMPTY_LONG_ARRAY = new long[0];

    public ResolvedServerProfile {
        if (!ServerFrontVariant.isValid(frontVariant)) {
            throw new IllegalArgumentException("Invalid ServerFrontVariant: " + frontVariant);
        }
        partitionIds = (partitionIds == null || partitionIds.length == 0)
                ? EMPTY_LONG_ARRAY
                : partitionIds.clone();
        computeProfile = (computeProfile == null) ? ComputeProfile.NONE : computeProfile;
    }

    public ResolvedServerProfile(
            int heightU,
            byte frontVariant,
            int effectiveExpansionSlots,
            int usedExpansionSlots,
            int effectiveDriveBays,
            int usedDriveBays,
            boolean sxmSynergyActive,
            int highClockCores,
            int bestHighClockStepTicks,
            int manyCoreCores,
            int bestManyCoreStepTicks,
            long totalRamMb,
            int gpuBatchFactor,
            long gpuGcuPerSec,
            long gpuMaxGraphNodes,
            int gpuLoadHeatHu,
            int researchSpeedBonusBps,
            int bonusBandwidthPerTick,
            int fePerTick,
            int idleHeatHu,
            int maxHeatHu,
            long[] partitionIds,
            ComputeProfile computeProfile
    ) {
        this(
                heightU, frontVariant, effectiveExpansionSlots, usedExpansionSlots,
                effectiveDriveBays, usedDriveBays, effectiveDriveBays, 0, 0, totalRamMb <= 0L,
                sxmSynergyActive, highClockCores, bestHighClockStepTicks, manyCoreCores,
                bestManyCoreStepTicks, totalRamMb, gpuBatchFactor, gpuGcuPerSec,
                gpuMaxGraphNodes, gpuLoadHeatHu, researchSpeedBonusBps, bonusBandwidthPerTick,
                fePerTick, idleHeatHu, maxHeatHu, partitionIds, computeProfile
        );
    }

    @Override
    public long[] partitionIds() {
        return (this.partitionIds.length == 0) ? EMPTY_LONG_ARRAY : this.partitionIds.clone();
    }

    /**
     * Builds an immutable core {@link RackModuleSpec} ready to be placed into {@code RackState}.
     */
    public RackModuleSpec toRackModuleSpec(long moduleId) {
        return RackModuleSpec.server(
                moduleId,
                this.frontVariant,
                this.heightU,
                1,
                this.idleHeatHu,
                Math.max(this.idleHeatHu, this.maxHeatHu),
                this.fePerTick,
                this.computeProfile,
                this.partitionIds
        );
    }
}
