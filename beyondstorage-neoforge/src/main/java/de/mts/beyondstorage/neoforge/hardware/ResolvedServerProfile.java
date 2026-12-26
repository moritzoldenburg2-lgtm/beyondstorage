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
        ComputeProfile computeProfile,
        int chassisBaseHeatHu,
        int internalFanCoolingHu,
        int storagePriority,
        long maxStorageBwUnitsPerTick,
        boolean pulloutCapable,
        int sataSasBaysTotal,
        int sataSasPortsTotal,
        int sataSasUsed,
        int u2NvmeBaysTotal,
        int u2NvmeLanesTotal,
        int u2NvmeUsed,
        int m2CarrierBaysTotal,
        int m2CarrierUsed,
        int totalNicPorts,
        int maxNicPortMbps,
        long aggregateNicMbps,
        int thermalDensitySurchargeHu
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
        chassisBaseHeatHu = Math.max(0, chassisBaseHeatHu);
        internalFanCoolingHu = Math.max(0, internalFanCoolingHu);
        storagePriority = Math.clamp(storagePriority, -100, 100);
        maxStorageBwUnitsPerTick = Math.max(0L, maxStorageBwUnitsPerTick);
        totalNicPorts = Math.max(0, totalNicPorts);
        maxNicPortMbps = Math.max(0, maxNicPortMbps);
        aggregateNicMbps = Math.max(0L, aggregateNicMbps);
        thermalDensitySurchargeHu = Math.max(0, thermalDensitySurchargeHu);
    }

    public boolean mlagCapable() {
        return this.totalNicPorts >= 2;
    }

    public ResolvedServerProfile(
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
            ComputeProfile computeProfile,
            int chassisBaseHeatHu,
            int internalFanCoolingHu,
            int storagePriority,
            long maxStorageBwUnitsPerTick,
            boolean pulloutCapable,
            int sataSasBaysTotal,
            int sataSasPortsTotal,
            int sataSasUsed,
            int u2NvmeBaysTotal,
            int u2NvmeLanesTotal,
            int u2NvmeUsed,
            int m2CarrierBaysTotal,
            int m2CarrierUsed
    ) {
        this(
                heightU, frontVariant, effectiveExpansionSlots, usedExpansionSlots,
                effectiveDriveBays, usedDriveBays, maxChassisDriveBays, totalPcieLanes, usedPcieLanes,
                noLocalRamWarning, sxmSynergyActive, highClockCores, bestHighClockStepTicks,
                manyCoreCores, bestManyCoreStepTicks, totalRamMb, gpuBatchFactor, gpuGcuPerSec,
                gpuMaxGraphNodes, gpuLoadHeatHu, researchSpeedBonusBps, bonusBandwidthPerTick,
                fePerTick, idleHeatHu, maxHeatHu, partitionIds, computeProfile,
                chassisBaseHeatHu, internalFanCoolingHu, storagePriority, maxStorageBwUnitsPerTick,
                pulloutCapable, sataSasBaysTotal, sataSasPortsTotal, sataSasUsed,
                u2NvmeBaysTotal, u2NvmeLanesTotal, u2NvmeUsed, m2CarrierBaysTotal, m2CarrierUsed,
                0, 0, 0L, 0
        );
    }

    public ResolvedServerProfile(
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
        this(
                heightU, frontVariant, effectiveExpansionSlots, usedExpansionSlots,
                effectiveDriveBays, usedDriveBays, maxChassisDriveBays, totalPcieLanes, usedPcieLanes,
                noLocalRamWarning, sxmSynergyActive, highClockCores, bestHighClockStepTicks,
                manyCoreCores, bestManyCoreStepTicks, totalRamMb, gpuBatchFactor, gpuGcuPerSec,
                gpuMaxGraphNodes, gpuLoadHeatHu, researchSpeedBonusBps, bonusBandwidthPerTick,
                fePerTick, idleHeatHu, maxHeatHu, partitionIds, computeProfile,
                0, 0, 0, 0L, false,
                maxChassisDriveBays, effectiveDriveBays, usedDriveBays,
                0, 0, 0, 0, 0,
                0, 0, 0L, 0
        );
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
                fePerTick, idleHeatHu, maxHeatHu, partitionIds, computeProfile,
                0, 0, 0, 0L, false,
                effectiveDriveBays, effectiveDriveBays, usedDriveBays,
                0, 0, 0, 0, 0,
                0, 0, 0L, 0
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
                this.chassisBaseHeatHu,
                this.internalFanCoolingHu,
                this.storagePriority,
                this.maxStorageBwUnitsPerTick,
                this.pulloutCapable,
                this.partitionIds
        );
    }
}
