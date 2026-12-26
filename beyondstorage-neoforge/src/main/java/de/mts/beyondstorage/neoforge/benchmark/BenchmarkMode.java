package de.mts.beyondstorage.neoforge.benchmark;

/**
 * Operating mode for Creative throughput benchmark blocks.
 */
public final class BenchmarkMode {
    public static final byte POOL_SOURCE = 0;
    public static final byte DRAIN_SINK = 1;

    private BenchmarkMode() {
    }

    public static byte fromCode(byte code) {
        return code == DRAIN_SINK ? DRAIN_SINK : POOL_SOURCE;
    }

    public static String badgeTranslationKey(byte mode) {
        return mode == DRAIN_SINK
                ? "beyondstorage.ui.benchmark.mode.drain"
                : "beyondstorage.ui.benchmark.mode.pool";
    }
}
