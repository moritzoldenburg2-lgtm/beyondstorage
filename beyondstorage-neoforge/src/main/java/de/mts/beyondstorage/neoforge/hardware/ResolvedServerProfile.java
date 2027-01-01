package de.mts.beyondstorage.neoforge.hardware;

import de.mts.beyondstorage.core.compute.ComputeProfile;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;

import java.util.List;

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
        int thermalDensitySurchargeHu,
        ServerNicSummary nicSummary
) {
    private static final long[] EMPTY_LONG_ARRAY = new long[0];

    public record NicPortGroup(int count, long portMbps, String mediaLabel) {
        public NicPortGroup {
            count = Math.max(0, count);
            portMbps = Math.max(0L, portMbps);
            mediaLabel = (mediaLabel == null || mediaLabel.isBlank()) ? "RJ45" : mediaLabel;
        }
    }

    public record ServerNicSummary(
            int totalPorts,
            long aggregateMbps,
            boolean usingFallbackLom,
            String compactLabel,
            List<String> portLines
    ) {
        public static final ServerNicSummary FALLBACK_LOM = new ServerNicSummary(
                1,
                1_000L,
                true,
                "1x 1G RJ45",
                List.of("eth0: 1G RJ45 (Onboard LOM)")
        );

        public ServerNicSummary {
            totalPorts = Math.max(0, totalPorts);
            aggregateMbps = Math.max(0L, aggregateMbps);
            compactLabel = (compactLabel == null) ? "" : compactLabel;
            portLines = (portLines == null) ? List.of() : List.copyOf(portLines);
        }

        public static ServerNicSummary fallbackIfEmpty(int totalPorts, int maxPortMbps, long aggregateMbps) {
            if (totalPorts <= 0 || aggregateMbps <= 0L) {
                return FALLBACK_LOM;
            }
            long speedMbps = (maxPortMbps > 0) ? maxPortMbps : Math.max(1L, aggregateMbps / totalPorts);
            String label = totalPorts + "x " + ServerBenchEngine.formatNicSpeed(speedMbps);
            return new ServerNicSummary(totalPorts, aggregateMbps, false, label, List.of(label));
        }
    }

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
        nicSummary = (nicSummary == null)
                ? ServerNicSummary.fallbackIfEmpty(totalNicPorts, maxNicPortMbps, aggregateNicMbps)
                : nicSummary;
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
            int m2CarrierUsed,
            int totalNicPorts,
            int maxNicPortMbps,
            long aggregateNicMbps,
            int thermalDensitySurchargeHu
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
                totalNicPorts, maxNicPortMbps, aggregateNicMbps, thermalDensitySurchargeHu,
                ServerNicSummary.fallbackIfEmpty(totalNicPorts, maxNicPortMbps, aggregateNicMbps)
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
                0, 0, 0L, 0, ServerNicSummary.FALLBACK_LOM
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
