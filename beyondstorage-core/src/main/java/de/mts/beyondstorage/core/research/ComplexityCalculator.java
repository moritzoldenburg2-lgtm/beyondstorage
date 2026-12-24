package de.mts.beyondstorage.core.research;

/**
 * Deterministic, allocation-free formulas for kernel complexity, exponential CPU scaling,
 * and virtualized FE cost multiplication.
 */
public final class ComplexityCalculator {
    public static final int MAX_EXPONENTIAL_CPU_CORES = 1_000_000;
    private static final long BPS_SCALE = 10_000L;

    private ComplexityCalculator() {
    }

    /**
     * Computes \(C = W_{\text{base}} + (I_{\max} \cdot 2) + (R_{\text{types}} \cdot 5)
     * + (D_{\text{avg}} \cdot 3) + T_{\text{mod}}\), clamped to at least {@code 1}.
     */
    public static long calculateComplexity(
            int baseWeight,
            int maxInputSlots,
            int resourceTypeCount,
            int avgDepthOrTime,
            int modTierBonus
    ) {
        long c = (long) baseWeight
                + ((long) maxInputSlots * 2L)
                + ((long) resourceTypeCount * 5L)
                + ((long) avgDepthOrTime * 3L)
                + (long) modTierBonus;
        return Math.max(1L, c);
    }

    /**
     * Computes required GPU compute units for destructive hardware analysis:
     * {@code round(5_000 * max(1, complexityC)^1.4)}, clamped to {@code >= 1}.
     */
    public static long calculateHardwareRequiredGcu(long complexityC) {
        long clamped = Math.max(1L, complexityC);
        double raw = 5_000.0 * Math.pow((double) clamped, 1.4);
        if (Double.isNaN(raw) || raw <= 1.0) {
            return 1L;
        }
        if (raw >= (double) Long.MAX_VALUE) {
            return Long.MAX_VALUE;
        }
        return Math.max(1L, Math.round(raw));
    }

    /**
     * Computes required GPU compute units for Tier-2 recipe analysis:
     * {@code 1_500 * (max(0, inputCount) + max(0, outputCount) * 2) * (1 + max(0, modTierBonus))},
     * overflow-safely clamped to {@code >= 1}.
     */
    public static long calculateRecipeAnalysisGcu(int inputCount, int outputCount, int modTierBonus) {
        long in = Math.max(0, inputCount);
        long out = Math.max(0, outputCount);
        long bonusFactor = 1L + Math.max(0, modTierBonus);
        long ioWeight = in + (out * 2L);
        if (ioWeight <= 0L) {
            return 1L;
        }
        long baseTerm = saturatingMultiply(1_500L, ioWeight);
        return Math.max(1L, saturatingMultiply(baseTerm, bonusFactor));
    }

    /**
     * Exponential CPU core scaling {@code baseCores * 2^(level - 1)}, overflow-safely capped at
     * {@link #MAX_EXPONENTIAL_CPU_CORES}.
     */
    public static int calculateExponentialCpuCores(int baseCores, int abstractComplexityLevel) {
        return calculateExponentialCpuCores(baseCores, abstractComplexityLevel, 20_000);
    }

    /**
     * Parameterized exponential CPU core scaling
     * {@code ceil(baseCores * (cpuCoreExponentBps / 10_000)^(complexityTier - 1))},
     * overflow-safely capped at {@link #MAX_EXPONENTIAL_CPU_CORES}.
     */
    public static int calculateExponentialCpuCores(int baseCores, int complexityTier, int cpuCoreExponentBps) {
        int base = Math.max(1, baseCores);
        if (base >= MAX_EXPONENTIAL_CPU_CORES) {
            return MAX_EXPONENTIAL_CPU_CORES;
        }
        if (complexityTier <= 1 || cpuCoreExponentBps <= 10_000) {
            return base;
        }
        double exponentBase = (double) cpuCoreExponentBps / 10_000.0;
        double scaled = (double) base * Math.pow(exponentBase, complexityTier - 1);
        if (Double.isNaN(scaled)) {
            return base;
        }
        if (scaled >= (double) MAX_EXPONENTIAL_CPU_CORES) {
            return MAX_EXPONENTIAL_CPU_CORES;
        }
        return Math.max(base, (int) Math.ceil(scaled));
    }

    private static long saturatingMultiply(long a, long b) {
        if (a <= 0L || b <= 0L) {
            return 0L;
        }
        return (a > Long.MAX_VALUE / b) ? Long.MAX_VALUE : (a * b);
    }

    /**
     * Scales an FE cost by a basis-points multiplier (e.g. {@code 20_000} = 2.0x, {@code 35_000} = 3.5x),
     * rounding up to at least {@code 1} for positive costs and saturating at {@link Long#MAX_VALUE}.
     */
    public static long calculateVirtualizedFeCost(long originalFeCost, int feMultiplierBps) {
        if (originalFeCost <= 0L || feMultiplierBps <= 0) {
            return 0L;
        }
        long mult = feMultiplierBps;
        long result;
        if (originalFeCost <= (Long.MAX_VALUE - (BPS_SCALE - 1L)) / mult) {
            long prod = originalFeCost * mult;
            result = (prod + (BPS_SCALE - 1L)) / BPS_SCALE;
        } else {
            result = mulDivCeilUnsigned(originalFeCost, mult, BPS_SCALE);
        }
        return Math.max(1L, result);
    }

    private static long mulDivCeilUnsigned(long a, long b, long divisor) {
        long hi = Math.unsignedMultiplyHigh(a, b);
        long lo = a * b;
        if (Long.compareUnsigned(hi, divisor) >= 0) {
            return Long.MAX_VALUE;
        }
        long rem = hi;
        long quot = 0L;
        for (int i = 0; i < 64; i++) {
            boolean remTopBit = (rem < 0L);
            rem = (rem << 1) | ((lo >>> (63 - i)) & 1L);
            quot <<= 1;
            if (remTopBit || Long.compareUnsigned(rem, divisor) >= 0) {
                rem -= divisor;
                quot |= 1L;
            }
        }
        if (quot < 0L) {
            return Long.MAX_VALUE;
        }
        if (rem != 0L && quot < Long.MAX_VALUE) {
            return quot + 1L;
        }
        return quot;
    }
}
