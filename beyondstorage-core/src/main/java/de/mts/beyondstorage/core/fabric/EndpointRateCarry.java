package de.mts.beyondstorage.core.fabric;

/**
 * Zero-allocation 1-bit carry accumulator for odd-Mbps fixed-point conversion.
 *
 * <p>Because {@code 1 Mbps = 0.5 Items/Tick}, alternating odd Mbps values carry the
 * fractional half-item bit across ticks so long-term throughput stays exact.</p>
 */
public final class EndpointRateCarry {
    private long fractionalCarry;

    public long nextItemsThisTick(long mbps) {
        if (mbps <= 0L) {
            return 0L;
        }
        long total = this.fractionalCarry + mbps;
        long itemsThisTick = total >>> 1;
        this.fractionalCarry = total & 1L;
        return itemsThisTick;
    }

    public void reset() {
        this.fractionalCarry = 0L;
    }

    public long getCarry() {
        return this.fractionalCarry;
    }
}
