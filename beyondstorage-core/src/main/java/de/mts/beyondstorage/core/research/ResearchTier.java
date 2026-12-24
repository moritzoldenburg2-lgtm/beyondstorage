package de.mts.beyondstorage.core.research;

/**
 * Primitive {@code byte} identifiers for kernel research tiers.
 */
public final class ResearchTier {
    public static final byte TIER_1_DIRECT = 1;
    public static final byte TIER_2_RECIPE_ANALYSIS = 2;

    private ResearchTier() {
    }

    public static boolean isValid(byte tier) {
        return tier == TIER_1_DIRECT || tier == TIER_2_RECIPE_ANALYSIS;
    }
}
