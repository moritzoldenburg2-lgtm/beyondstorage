package de.mts.beyondstorage.core.routing;

/**
 * Immutable compiled L3 ACL route for a single directed {@code (srcVlan, dstVlan)} pair
 * ({@code srcVlan != dstVlan}).
 *
 * <p>All hot-path permission queries execute in O(1) time with zero heap allocations using either
 * a dense {@code byte[]} fast-path indexed directly by {@code keyIndex} or a compact primitive
 * open-addressing fallback for sparse indices above {@link #MAX_DENSE_KEY_INDEX}.</p>
 */
public final class CompiledVlanRoute {
    static final int MAX_DENSE_KEY_INDEX = 65_536;
    static final byte[] EMPTY_BYTES = new byte[0];
    static final int[] EMPTY_INTS = new int[0];

    private final int srcVlan;
    private final int dstVlan;
    private final byte defaultPermMask;
    private final byte[] densePermByKeyIndex;
    private final int[] sparseKeysPlusOne;
    private final byte[] sparseVals;
    private final int sparseMask;
    private final boolean anyTransitPermitted;
    private final boolean anyViewPermitted;
    private final long effectiveRouteCapMbps;

    CompiledVlanRoute(
            int srcVlan,
            int dstVlan,
            byte defaultPermMask,
            byte[] densePermByKeyIndex,
            int[] sparseKeysPlusOne,
            byte[] sparseVals,
            int sparseMask,
            boolean anyTransitPermitted,
            boolean anyViewPermitted,
            long effectiveRouteCapMbps
    ) {
        this.srcVlan = srcVlan;
        this.dstVlan = dstVlan;
        this.defaultPermMask = defaultPermMask;
        this.densePermByKeyIndex = densePermByKeyIndex;
        this.sparseKeysPlusOne = sparseKeysPlusOne;
        this.sparseVals = sparseVals;
        this.sparseMask = sparseMask;
        this.anyTransitPermitted = anyTransitPermitted;
        this.anyViewPermitted = anyViewPermitted;
        this.effectiveRouteCapMbps = anyTransitPermitted ? Math.max(0L, effectiveRouteCapMbps) : 0L;
    }

    public int srcVlan() {
        return this.srcVlan;
    }

    public int dstVlan() {
        return this.dstVlan;
    }

    public int defaultPermMask() {
        return this.defaultPermMask & 0xFF;
    }

    public boolean anyTransitPermitted() {
        return this.anyTransitPermitted;
    }

    public boolean anyViewPermitted() {
        return this.anyViewPermitted;
    }

    public long effectiveRouteCapMbps() {
        return this.effectiveRouteCapMbps;
    }

    /**
     * Returns the resolved {@link RoutePermissions} bitmask for {@code keyIndex}. Zero allocations.
     */
    public int getPermissions(int keyIndex) {
        if (keyIndex >= 0) {
            byte[] dense = this.densePermByKeyIndex;
            if (keyIndex < dense.length) {
                return dense[keyIndex] & 0xFF;
            }
            int[] sk = this.sparseKeysPlusOne;
            if (sk.length > 0) {
                int target = keyIndex + 1;
                int mask = this.sparseMask;
                int slot = mixInt(target) & mask;
                while (true) {
                    int existing = sk[slot];
                    if (existing == 0) {
                        break;
                    }
                    if (existing == target) {
                        return this.sparseVals[slot] & 0xFF;
                    }
                    slot = (slot + 1) & mask;
                }
            }
        }
        return this.defaultPermMask & 0xFF;
    }

    static int mixInt(int x) {
        int h = x * 0x9E3779B9;
        return h ^ (h >>> 16);
    }

    int[] sparseKeysPlusOne() {
        return this.sparseKeysPlusOne;
    }

    byte[] sparseVals() {
        return this.sparseVals;
    }

    byte[] densePermByKeyIndex() {
        return this.densePermByKeyIndex;
    }
}
