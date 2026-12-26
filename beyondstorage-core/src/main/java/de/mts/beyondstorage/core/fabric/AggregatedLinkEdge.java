package de.mts.beyondstorage.core.fabric;

/**
 * Undirected Link Aggregation Group (LAG) edge bundling up to {@link #MAX_LAG_MEMBERS}
 * parallel physical strands between two {@link FabricNode} endpoints.
 */
public final class AggregatedLinkEdge {
    public static final int MAX_LAG_MEMBERS = 8;

    private final int nodeA;
    private final int nodeB;
    private final long[] memberMbps = new long[MAX_LAG_MEMBERS];
    private int memberCount;
    private long effectiveMbps;

    public AggregatedLinkEdge(int nodeA, int nodeB) {
        if (nodeA == nodeB) {
            throw new IllegalArgumentException("Self-loop LAG edge is not allowed on node " + nodeA);
        }
        if (nodeA < nodeB) {
            this.nodeA = nodeA;
            this.nodeB = nodeB;
        } else {
            this.nodeA = nodeB;
            this.nodeB = nodeA;
        }
    }

    public static AggregatedLinkEdge ofSingle(int nodeA, int nodeB, long strandEffectiveMbps) {
        AggregatedLinkEdge edge = new AggregatedLinkEdge(nodeA, nodeB);
        edge.addMember(strandEffectiveMbps);
        return edge;
    }

    public static AggregatedLinkEdge ofSingle(
            int nodeA,
            int nodeB,
            long portAMbps,
            long cableMbps,
            long portBMbps
    ) {
        AggregatedLinkEdge edge = new AggregatedLinkEdge(nodeA, nodeB);
        edge.addMember(portAMbps, cableMbps, portBMbps);
        return edge;
    }

    public static long strandCapacity(long portAMbps, long cableMbps, long portBMbps) {
        if (portAMbps < 0L || cableMbps < 0L || portBMbps < 0L) {
            throw new IllegalArgumentException("Link capacities must be >= 0");
        }
        return Math.min(portAMbps, Math.min(cableMbps, portBMbps));
    }

    /**
     * Adds one parallel physical strand computed as {@code min(portAMbps, cableMbps, portBMbps)}.
     *
     * @return {@code true} if added, {@code false} if this LAG already holds {@link #MAX_LAG_MEMBERS} strands.
     */
    public boolean addMember(long portAMbps, long cableMbps, long portBMbps) {
        return addMember(strandCapacity(portAMbps, cableMbps, portBMbps));
    }

    /**
     * Adds one parallel physical strand with the given effective capacity.
     *
     * @return {@code true} if added, {@code false} if this LAG already holds {@link #MAX_LAG_MEMBERS} strands.
     */
    public boolean addMember(long strandEffectiveMbps) {
        if (strandEffectiveMbps < 0L) {
            throw new IllegalArgumentException("strandEffectiveMbps must be >= 0, got " + strandEffectiveMbps);
        }
        if (this.memberCount >= MAX_LAG_MEMBERS) {
            return false;
        }
        this.memberMbps[this.memberCount++] = strandEffectiveMbps;
        long sum = this.effectiveMbps + strandEffectiveMbps;
        this.effectiveMbps = sum < this.effectiveMbps ? Long.MAX_VALUE : sum;
        return true;
    }

    public int nodeA() {
        return this.nodeA;
    }

    public int nodeB() {
        return this.nodeB;
    }

    public int memberCount() {
        return this.memberCount;
    }

    public long effectiveMbps() {
        return this.effectiveMbps;
    }

    public boolean isFull() {
        return this.memberCount >= MAX_LAG_MEMBERS;
    }

    public long getMemberMbps(int index) {
        if (index < 0 || index >= this.memberCount) {
            throw new IndexOutOfBoundsException("member index " + index + " out of range [0, " + this.memberCount + ")");
        }
        return this.memberMbps[index];
    }

    public int otherEnd(int nodeId) {
        if (nodeId == this.nodeA) {
            return this.nodeB;
        }
        if (nodeId == this.nodeB) {
            return this.nodeA;
        }
        throw new IllegalArgumentException("Node " + nodeId + " is not an endpoint of edge (" + this.nodeA + ", " + this.nodeB + ")");
    }

    public boolean connects(int a, int b) {
        return (this.nodeA == a && this.nodeB == b) || (this.nodeA == b && this.nodeB == a);
    }

    @Override
    public String toString() {
        return "AggregatedLinkEdge{nodeA=" + this.nodeA
                + ", nodeB=" + this.nodeB
                + ", memberCount=" + this.memberCount
                + ", effectiveMbps=" + this.effectiveMbps + '}';
    }
}
