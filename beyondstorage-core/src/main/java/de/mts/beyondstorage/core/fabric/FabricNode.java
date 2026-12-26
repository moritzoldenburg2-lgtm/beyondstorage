package de.mts.beyondstorage.core.fabric;

import de.mts.beyondstorage.core.routing.CompiledAclSnapshot;

import java.util.Arrays;

/**
 * Active switch node in the compressed network fabric graph.
 *
 * <p>When a {@link CompiledAclSnapshot} is attached (used by all runtime {@code CORE_L3} routers),
 * inter-VLAN routing strictly follows Default-Deny L3 ACL rules and per-route bandwidth caps.
 * Legacy constructors without a compiled snapshot preserve their existing allow/deny list behavior.</p>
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
    private final CompiledAclSnapshot compiledAcl;

    public FabricNode(
            int nodeId,
            int rackColumnIndex,
            boolean isL3Router,
            long backplaneMbps,
            long l3ThroughputMbps
    ) {
        this(nodeId, rackColumnIndex, isL3Router, backplaneMbps, l3ThroughputMbps, false, EMPTY_ACL, null);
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
        this(nodeId, rackColumnIndex, isL3Router, backplaneMbps, l3ThroughputMbps, aclAllowListMode, aclPairs, null);
    }

    public FabricNode(
            int nodeId,
            int rackColumnIndex,
            boolean isL3Router,
            long backplaneMbps,
            long l3ThroughputMbps,
            boolean aclAllowListMode,
            long[] aclPairs,
            CompiledAclSnapshot compiledAcl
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
        this.compiledAcl = compiledAcl;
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
        return this.compiledAcl != null || this.aclAllowListMode || this.aclPairs.length > 0;
    }

    public boolean isAclAllowListMode() {
        return this.aclAllowListMode;
    }

    public CompiledAclSnapshot compiledAcl() {
        return this.compiledAcl;
    }

    /**
     * Evaluates whether this node permits routing between {@code srcVlan} and {@code dstVlan}.
     * Same-VLAN checks always return {@code true}.
     */
    public boolean allowsInterVlan(int srcVlan, int dstVlan) {
        if (srcVlan == dstVlan) {
            return true;
        }
        if (!this.isL3Router || this.l3ThroughputMbps <= 0L) {
            return false;
        }
        if (this.compiledAcl != null) {
            return this.compiledAcl.hasAnyTransitPermission(srcVlan, dstVlan);
        }
        if (this.aclPairs.length == 0) {
            return !this.aclAllowListMode;
        }
        long key = packVlanPair(srcVlan, dstVlan);
        boolean matched = Arrays.binarySearch(this.aclPairs, key) >= 0;
        return this.aclAllowListMode ? matched : !matched;
    }

    /**
     * Returns the effective per-route bandwidth cap in Mbps for {@code (srcVlan -> dstVlan)}
     * through this L3 router, clamped to {@link #l3ThroughputMbps()}.
     */
    public long resolveInterVlanRouteCapMbps(int srcVlan, int dstVlan) {
        if (srcVlan == dstVlan) {
            return this.backplaneMbps;
        }
        if (!allowsInterVlan(srcVlan, dstVlan)) {
            return 0L;
        }
        if (this.compiledAcl != null) {
            return Math.min(this.l3ThroughputMbps, this.compiledAcl.getRouteBandwidthCapMbps(srcVlan, dstVlan));
        }
        return this.l3ThroughputMbps;
    }

    /**
     * Returns {@code true} if this node is an active L3 router whose ACL denies transit between
     * {@code srcVlan} and {@code dstVlan}.
     */
    public boolean isInterVlanDeniedByAcl(int srcVlan, int dstVlan) {
        return srcVlan != dstVlan
                && this.isL3Router
                && this.l3ThroughputMbps > 0L
                && !allowsInterVlan(srcVlan, dstVlan);
    }

    /**
     * Returns a copy of this node with the supplied {@link CompiledAclSnapshot} attached.
     */
    public FabricNode withCompiledAcl(CompiledAclSnapshot snapshot) {
        return new FabricNode(
                this.nodeId,
                this.rackColumnIndex,
                this.isL3Router,
                this.backplaneMbps,
                this.l3ThroughputMbps,
                this.aclAllowListMode,
                this.aclPairs,
                snapshot
        );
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
                next,
                null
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
                next,
                null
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
                packedPairs,
                null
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
                packedPairs,
                null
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
                + ", aclCount=" + this.aclPairs.length
                + ", hasCompiledAcl=" + (this.compiledAcl != null) + '}';
    }
}
