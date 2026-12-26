package de.mts.beyondstorage.neoforge.benchmark;

import java.util.Arrays;

/**
 * Allocation-free 20-tick (1-second) rolling throughput ring buffer shared by
 * {@code creative_item_pool} and {@code creative_item_drain}.
 */
public final class ThroughputRingBuffer {
    public static final int WINDOW_TICKS = 20;

    private final long[] history20Ticks = new long[WINDOW_TICKS];
    private int cursor;
    private long currentTickTransferred;
    private long lastTickTransferred;
    private long rollingItemsPerSecond;
    private long peakItemsPerSecond;
    private long totalTransferred;

    /**
     * Records committed item transfers for the current server tick.
     */
    public void recordTransfer(long count) {
        if (count <= 0L) {
            return;
        }
        this.currentTickTransferred = saturatingAdd(this.currentTickTransferred, count);
        this.totalTransferred = saturatingAdd(this.totalTransferred, count);
    }

    /**
     * Finalizes the current tick in {@code O(1)} with zero heap allocations.
     */
    public void advanceTick() {
        long tickValue = this.currentTickTransferred;
        this.lastTickTransferred = tickValue;
        this.currentTickTransferred = 0L;

        long evicted = this.history20Ticks[this.cursor];
        this.history20Ticks[this.cursor] = tickValue;
        this.cursor++;
        if (this.cursor == WINDOW_TICKS) {
            this.cursor = 0;
        }

        long nextRolling = this.rollingItemsPerSecond - evicted;
        if (nextRolling < 0L) {
            nextRolling = 0L;
        }
        nextRolling = saturatingAdd(nextRolling, tickValue);
        this.rollingItemsPerSecond = nextRolling;

        if (nextRolling > this.peakItemsPerSecond) {
            this.peakItemsPerSecond = nextRolling;
        }
    }

    /**
     * Resets peak and total counters plus the 20-tick rolling window.
     */
    public void resetStats() {
        Arrays.fill(this.history20Ticks, 0L);
        this.cursor = 0;
        this.currentTickTransferred = 0L;
        this.lastTickTransferred = 0L;
        this.rollingItemsPerSecond = 0L;
        this.peakItemsPerSecond = 0L;
        this.totalTransferred = 0L;
    }

    public long getItemsPerSecond() {
        return this.rollingItemsPerSecond;
    }

    public long getAverageBwPerTick() {
        return this.rollingItemsPerSecond / WINDOW_TICKS;
    }

    public long getPeakItemsPerSecond() {
        return this.peakItemsPerSecond;
    }

    public long getTotalTransferred() {
        return this.totalTransferred;
    }

    public long getLastTickTransferred() {
        return this.lastTickTransferred;
    }

    public long getCurrentTickTransferred() {
        return this.currentTickTransferred;
    }

    public boolean isNonZero() {
        return this.rollingItemsPerSecond > 0L
                || this.currentTickTransferred > 0L
                || this.peakItemsPerSecond > 0L
                || this.totalTransferred > 0L;
    }

    private static long saturatingAdd(long a, long b) {
        long sum = a + b;
        return sum < 0L ? Long.MAX_VALUE : sum;
    }
}
