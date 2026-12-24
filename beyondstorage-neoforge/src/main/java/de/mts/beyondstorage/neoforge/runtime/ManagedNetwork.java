package de.mts.beyondstorage.neoforge.runtime;

import de.mts.beyondstorage.core.network.NetworkState;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Runtime wrapper binding a core {@link NetworkState} to its world node sets and lock-free
 * external FE accumulation buffer.
 */
public final class ManagedNetwork {
    private final NetworkState state;
    private final Set<NodePos> memberRacks = new LinkedHashSet<>();
    private final Set<NodePos> memberNodes = new LinkedHashSet<>();
    private final AtomicLong pendingExternalFe = new AtomicLong();

    // Cached telemetry hints safely readable from any thread (e.g., EnergyHandler queries).
    private volatile long cachedStoredFe;
    private volatile long cachedUpsCapacityFe;
    private volatile long cachedFeDemand;

    // Reusable pre-tick cooling mode buffer for the worker thread (0 steady-state allocation).
    byte[] prevCoolingModes = new byte[8];

    public ManagedNetwork(NetworkState state) {
        this.state = state;
        refreshCachedPowerHints();
    }

    public long getNetworkId() {
        return this.state.getNetworkId();
    }

    public NetworkState getState() {
        return this.state;
    }

    public Set<NodePos> getMemberRacks() {
        return this.memberRacks;
    }

    public Set<NodePos> getMemberNodes() {
        return this.memberNodes;
    }

    public void addPendingExternalFe(long amount) {
        if (amount <= 0L) {
            return;
        }
        this.pendingExternalFe.accumulateAndGet(amount, (curr, add) -> {
            long sum = curr + add;
            return (sum < 0L) ? Long.MAX_VALUE : sum;
        });
    }

    public long harvestPendingExternalFe() {
        return this.pendingExternalFe.getAndSet(0L);
    }

    public long peekPendingExternalFe() {
        return this.pendingExternalFe.get();
    }

    public long getCachedStoredFe() {
        return this.cachedStoredFe;
    }

    public long getCachedUpsCapacityFe() {
        return this.cachedUpsCapacityFe;
    }

    public long getCachedFeDemand() {
        return this.cachedFeDemand;
    }

    public void refreshCachedPowerHints() {
        this.cachedStoredFe = this.state.getPowerGrid().getStoredFe();
        this.cachedUpsCapacityFe = this.state.getTotalUpsCapacityFe();
        this.cachedFeDemand = this.state.getTotalFeDemand();
    }
}
