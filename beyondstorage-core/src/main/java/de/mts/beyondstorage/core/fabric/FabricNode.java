package de.mts.beyondstorage.core.fabric;

import java.util.Arrays;

/**
 * Active switch node in the compressed network fabric graph.
 *
 * <p>By default, an L3 router permits all inter-VLAN pairs unless explicit ACL rules are
 * configured via allow-list or deny-list mode. ACL checks use binary search over a sorted
 * primitive {@code long[]} and perform zero heap allocations.</p>
 */
public final class FabricNode {
    private static final long[] EMPTY_ACL = new long[0];

    private final int nodeId;
    private final int rackColumnIndex;
    private final boolean isL3Router;
    private final long backplaneMbps;
    private final long l3ThroughputMbps;
    private final boolean aclAllowListMode;
    private final long[] aclPairs;

    public FabricNode(
            int nodeId,
            int rackColumnIndex,
            boolean isL3Router,
            long backplaneMbps,
            long l3ThroughputMbps
    ) {
        this(nodeId, rackColumnIndex, isL3Router, backplaneMbps, l3ThroughputMbps, false, EMPTY_ACL);
    }

    public FabricNode(
            int nodeId,
            int rackColumnIndex,
            boolean isL3Router,
            long backplaneMbps,
            long l3ThroughputMbps,
            boolean aclAllowListMode,
            long[] aclPairs
    ) {
        if (rackColumnIndex < -1) {
            throw new IllegalArgumentException("rackColumnIndex must be >= -1, got " + rackColumnIndex);
        }
        if (backplaneMbps < 0L) {
            throw new IllegalArgumentException("backplaneMbps must be >= 0, got " + backplaneMbps);
        }
        if (l3ThroughputMbps < 0L) {
            throw new IllegalArgumentException("l3ThroughputMbps must be >= 0, got " + l3ThroughputMbps);
        }
        this.nodeId = nodeId;
        this.rackColumnIndex = rackColumnIndex;
        this.isL3Router = isL3Router;
        this.backplaneMbps = backplaneMbps;
        this.l3ThroughputMbps = l3ThroughputMbps;
        this.aclAllowListMode = aclAllowListMode;
        if (aclPairs == null || aclPairs.length == 0) {
            this.aclPairs = EMPTY_ACL;
        } else {
            long[] copy = aclPairs.clone();
            Arrays.sort(copy);
            this.aclPairs = copy;
        }
    }

    public static long packVlanPair(int srcVlan, int dstVlan) {
        return (((long) srcVlan) << 32) | (dstVlan & 0xFFFF_FFFFL);
    }

    public int nodeId() {
        return this.nodeId;
    }

    public int rackColumnIndex() {
        return this.rackColumnIndex;
    }

    public boolean isL3Router() {
        return this.isL3Router;
    }

    public long backplaneMbps() {
        return this.backplaneMbps;
    }

    public long l3ThroughputMbps() {
        return this.l3ThroughputMbps;
    }

    public boolean hasAcl() {
        return this.aclAllowListMode || this.aclPairs.length > 0;
    }

    public boolean isAclAllowListMode() {
        return this.aclAllowListMode;
    }

    /**
     * Evaluates whether this node permits routing between {@code srcVlan} and {@code dstVlan}.
     * Same-VLAN checks always return {@code true}.
     */
    public boolean allowsInterVlan(int srcVlan, int dstVlan) {
        if (srcVlan == dstVlan) {
            return true;
        }
        if (!this.isL3Router) {
            return false;
        }
        if (this.aclPairs.length == 0) {
            return !this.aclAllowListMode;
        }
        long key = packVlanPair(srcVlan, dstVlan);
        boolean matched = Arrays.binarySearch(this.aclPairs, key) >= 0;
        return this.aclAllowListMode ? matched : !matched;
    }

    /**
     * Returns a copy of this node configured in deny-list mode blocking {@code srcVlan -> dstVlan}.
     */
    public FabricNode withDeniedVlanPair(int srcVlan, int dstVlan) {
        long[] next = appendPair(this.aclAllowListMode ? EMPTY_ACL : this.aclPairs, packVlanPair(srcVlan, dstVlan));
        return new FabricNode(
                this.nodeId,
                this.rackColumnIndex,
                this.isL3Router,
                this.backplaneMbps,
                this.l3ThroughputMbps,
                false,
                next
        );
    }

    /**
     * Returns a copy of this node configured in deny-list mode blocking both directions between
     * {@code vlanA} and {@code vlanB}.
     */
    public FabricNode withDeniedVlanPairBidirectional(int vlanA, int vlanB) {
        long[] base = this.aclAllowListMode ? EMPTY_ACL : this.aclPairs;
        long[] next = appendPair(base, packVlanPair(vlanA, vlanB));
        next = appendPair(next, packVlanPair(vlanB, vlanA));
        return new FabricNode(
                this.nodeId,
                this.rackColumnIndex,
                this.isL3Router,
                this.backplaneMbps,
                this.l3ThroughputMbps,
                false,
                next
        );
    }

    /**
     * Returns a copy of this node configured in deny-list mode with the given packed VLAN pairs.
     */
    public FabricNode withDeniedVlanPairs(long... packedPairs) {
        return new FabricNode(
                this.nodeId,
                this.rackColumnIndex,
                this.isL3Router,
                this.backplaneMbps,
                this.l3ThroughputMbps,
                false,
                packedPairs
        );
    }

    /**
     * Returns a copy of this node configured in allow-list mode permitting only the given packed VLAN pairs.
     */
    public FabricNode withAllowedVlanPairs(long... packedPairs) {
        return new FabricNode(
                this.nodeId,
                this.rackColumnIndex,
                this.isL3Router,
                this.backplaneMbps,
                this.l3ThroughputMbps,
                true,
                packedPairs
        );
    }

    private static long[] appendPair(long[] existing, long pair) {
        long[] next = Arrays.copyOf(existing, existing.length + 1);
        next[existing.length] = pair;
        return next;
    }

    @Override
    public String toString() {
        return "FabricNode{nodeId=" + this.nodeId
                + ", rackColumnIndex=" + this.rackColumnIndex
                + ", isL3Router=" + this.isL3Router
                + ", backplaneMbps=" + this.backplaneMbps
                + ", l3ThroughputMbps=" + this.l3ThroughputMbps
                + ", aclAllowListMode=" + this.aclAllowListMode
                + ", aclCount=" + this.aclPairs.length + '}';
    }
}
