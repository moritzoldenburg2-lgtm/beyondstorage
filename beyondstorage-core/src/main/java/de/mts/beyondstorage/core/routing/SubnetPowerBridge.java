package de.mts.beyondstorage.core.routing;

import de.mts.beyondstorage.core.network.PowerGridState;

/**
 * Zero-allocation energy bridge transferring FE from a source VLAN/subnet {@link PowerGridState}
 * to a target VLAN/subnet {@link PowerGridState} without granting any storage or ACL permissions.
 */
public final class SubnetPowerBridge {
    private SubnetPowerBridge() {
    }

    /**
     * Deducts up to {@code config.maxTransferFePerTick()} from {@code sourceGrid} (or supplies up
     * to the cap directly when {@code sourceGrid} is creatively powered) to cover
     * {@code targetTickDemandFe} and top up {@code targetGrid}'s UPS battery.
     *
     * @return the exact FE/t transferred to the target subnet (0 if disabled, unpowered, or no need).
     */
    public static long transferTick(
            PowerGridState sourceGrid,
            PowerGridState targetGrid,
            long targetTickDemandFe,
            SubnetPowerBridgeConfig config
    ) {
        if (sourceGrid == null || targetGrid == null || config == null || !config.isActive()) {
            return 0L;
        }
        if (!sourceGrid.isPowered()) {
            return 0L;
        }
        long demand = Math.max(0L, targetTickDemandFe);
        long upsRoom = Math.max(0L, targetGrid.getTotalCapacityFe() - targetGrid.getStoredFe());
        long maxCharge = Math.min(upsRoom, targetGrid.getTotalIoPerTick());
        long targetNeed = saturatingAdd(demand, maxCharge);
        if (targetNeed <= 0L) {
            return 0L;
        }
        long cap = config.maxTransferFePerTick();
        long avail = sourceGrid.isCreativePowered()
                ? cap
                : Math.min(cap, sourceGrid.getStoredFe());
        long transfer = Math.min(avail, targetNeed);
        if (transfer <= 0L) {
            return 0L;
        }
        if (!sourceGrid.isCreativePowered()) {
            sourceGrid.setStoredFe(sourceGrid.getStoredFe() - transfer);
        }
        return transfer;
    }

    /**
     * Transfers energy from {@code sourceGrid} and immediately steps {@code targetGrid} for one
     * tick so target demand is supplied and target UPS batteries charge smoothly (or take over when
     * the source grid loses power).
     *
     * @return the exact FE/t supplied by the bridge during this tick.
     */
    public static long stepBridgedTargetTick(
            PowerGridState sourceGrid,
            PowerGridState targetGrid,
            long targetOwnExternalFe,
            long targetDemandFe,
            boolean targetCreative,
            SubnetPowerBridgeConfig config
    ) {
        long own = Math.max(0L, targetOwnExternalFe);
        long demand = Math.max(0L, targetDemandFe);
        long uncoveredDemand = Math.max(0L, demand - own);
        long bridged = transferTick(sourceGrid, targetGrid, uncoveredDemand, config);
        targetGrid.stepTick(saturatingAdd(own, bridged), demand, targetCreative);
        return bridged;
    }

    private static long saturatingAdd(long a, long b) {
        long r = a + b;
        if (((a ^ r) & (b ^ r)) < 0L) {
            return Long.MAX_VALUE;
        }
        return r;
    }
}
