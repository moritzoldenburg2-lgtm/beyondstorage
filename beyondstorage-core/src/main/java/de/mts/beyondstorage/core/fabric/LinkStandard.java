package de.mts.beyondstorage.core.fabric;

/**
 * Standard physical link speeds and fixed-point conversion helpers.
 *
 * <p>Conversion rule: {@code 1 Gbit/s = 1_000 Mbps = 10_000 Items/s = 500 Items/Tick},
 * so {@code itemsPerTick(mbps) = mbps >>> 1}.</p>
 */
public enum LinkStandard {
    LINK_1G(1_000L, 500L),
    LINK_10G(10_000L, 5_000L),
    LINK_25G(25_000L, 12_500L),
    LINK_100G(100_000L, 50_000L),
    LINK_400G(400_000L, 200_000L),
    LINK_800G(800_000L, 400_000L);

    public static final long ITEMS_PER_SECOND_PER_MBPS = 10L;
    public static final long TICKS_PER_SECOND = 20L;

    private static final LinkStandard[] VALUES = values();

    private final long mbps;
    private final long itemsPerTick;

    LinkStandard(long mbps, long itemsPerTick) {
        if (mbps <= 0L || itemsPerTick != (mbps >>> 1)) {
            throw new IllegalArgumentException("Invalid link standard: " + mbps + " Mbps -> " + itemsPerTick + "/t");
        }
        this.mbps = mbps;
        this.itemsPerTick = itemsPerTick;
    }

    public long mbps() {
        return this.mbps;
    }

    public long itemsPerTick() {
        return this.itemsPerTick;
    }

    public long itemsPerSecond() {
        return toItemsPerSecond(this.mbps);
    }

    /**
     * Converts Mbps to whole items per tick using fixed-point division by two ({@code mbps >>> 1}).
     */
    public static long toItemsPerTick(long mbps) {
        return mbps <= 0L ? 0L : (mbps >>> 1);
    }

    /**
     * Converts Mbps to items per second ({@code mbps * 10}).
     */
    public static long toItemsPerSecond(long mbps) {
        return mbps <= 0L ? 0L : (mbps * ITEMS_PER_SECOND_PER_MBPS);
    }

    /**
     * Converts items per second to Mbps ({@code itemsPerSec / 10}).
     */
    public static long fromItemsPerSecond(long itemsPerSec) {
        return itemsPerSec <= 0L ? 0L : (itemsPerSec / ITEMS_PER_SECOND_PER_MBPS);
    }

    /**
     * Returns the exact matching standard for the given Mbps rate, or {@code null} if non-standard.
     */
    public static LinkStandard fromMbps(long mbps) {
        for (LinkStandard standard : VALUES) {
            if (standard.mbps == mbps) {
                return standard;
            }
        }
        return null;
    }
}
