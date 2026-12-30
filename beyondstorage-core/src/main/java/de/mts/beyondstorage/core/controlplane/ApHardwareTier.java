package de.mts.beyondstorage.core.controlplane;

/**
 * Hardware specification tiers for wireless Access Point (AP) devices.
 */
public enum ApHardwareTier {
    WIFI6_1G(2, "ap_wifi6_1g", 48, 1000L, 4, 12L, false),
    WIFI7_10G(3, "ap_wifi7_10g", 96, 10000L, 4, 28L, false),
    ENTERPRISE_25G(4, "ap_enterprise_25g", 160, 25000L, 8, 48L, true);

    private static final ApHardwareTier[] VALUES = values();

    private final int tier;
    private final String itemId;
    private final int rangeBlocks;
    private final long maxMbps;
    private final int maxSsids;
    private final long poeDrawFePerTick;
    private final boolean supportsDimRelay;

    ApHardwareTier(
            int tier,
            String itemId,
            int rangeBlocks,
            long maxMbps,
            int maxSsids,
            long poeDrawFePerTick,
            boolean supportsDimRelay
    ) {
        this.tier = tier;
        this.itemId = itemId;
        this.rangeBlocks = rangeBlocks;
        this.maxMbps = maxMbps;
        this.maxSsids = maxSsids;
        this.poeDrawFePerTick = poeDrawFePerTick;
        this.supportsDimRelay = supportsDimRelay;
    }

    public int tier() {
        return this.tier;
    }

    public String itemId() {
        return this.itemId;
    }

    public int rangeBlocks() {
        return this.rangeBlocks;
    }

    public long maxMbps() {
        return this.maxMbps;
    }

    public int maxSsids() {
        return this.maxSsids;
    }

    public long poeDrawFePerTick() {
        return this.poeDrawFePerTick;
    }

    public boolean supportsDimRelay() {
        return this.supportsDimRelay;
    }

    /**
     * Resolves an {@link ApHardwareTier} by its exact item ID, or returns {@code null} if unknown.
     */
    public static ApHardwareTier byItemId(String itemId) {
        if (itemId == null || itemId.isEmpty()) {
            return null;
        }
        for (ApHardwareTier candidate : VALUES) {
            if (candidate.itemId.equals(itemId)) {
                return candidate;
            }
        }
        return null;
    }
}
