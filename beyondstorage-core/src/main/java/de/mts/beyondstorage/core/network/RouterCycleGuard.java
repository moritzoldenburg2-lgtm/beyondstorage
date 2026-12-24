package de.mts.beyondstorage.core.network;

/**
 * Reusable zero-allocation cycle and hop-depth guard for subnet router traversal.
 */
public final class RouterCycleGuard {
    public static final int DEFAULT_CAPACITY = 32;
    public static final int DEFAULT_MAX_HOPS = 8;

    private final long[] visitedNetworkIds;
    private final int maxHops;
    private int depth;
    private boolean cycleDetected;

    public RouterCycleGuard() {
        this(DEFAULT_CAPACITY, DEFAULT_MAX_HOPS);
    }

    public RouterCycleGuard(int capacity, int maxHops) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("capacity must be > 0: " + capacity);
        }
        if (maxHops <= 0 || maxHops > capacity) {
            throw new IllegalArgumentException("maxHops must be in 1.." + capacity + ": " + maxHops);
        }
        this.visitedNetworkIds = new long[capacity];
        this.maxHops = maxHops;
    }

    public void reset() {
        this.depth = 0;
        this.cycleDetected = false;
    }

    public boolean tryEnter(long networkId) {
        for (int i = 0; i < this.depth; i++) {
            if (this.visitedNetworkIds[i] == networkId) {
                this.cycleDetected = true;
                return false;
            }
        }
        if (this.depth >= this.maxHops) {
            return false;
        }
        this.visitedNetworkIds[this.depth++] = networkId;
        return true;
    }

    public void leave() {
        if (this.depth > 0) {
            this.depth--;
        }
    }

    public boolean isCycleDetected() {
        return this.cycleDetected;
    }

    public int getCurrentDepth() {
        return this.depth;
    }

    public int getMaxHops() {
        return this.maxHops;
    }
}
