package de.mts.beyondstorage.neoforge.runtime;

import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.neoforge.fabric.FabricTopologyManager;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Runtime wrapper binding a core {@link NetworkState} to its world node sets and lock-free
 * external FE accumulation buffer.
 */
public final class ManagedNetwork {
    private final NetworkState state;
    private final FabricTopologyManager fabricTopology = new FabricTopologyManager();
    private final de.mts.beyondstorage.neoforge.hsm.HsmNetworkController hsmController =
            new de.mts.beyondstorage.neoforge.hsm.HsmNetworkController();
    private final Set<NodePos> memberRacks = new LinkedHashSet<>();
    private final Set<NodePos> memberNodes = new LinkedHashSet<>();
    private final AtomicLong pendingExternalFe = new AtomicLong();
    private volatile long debugFeRatePerTick;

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

    public FabricTopologyManager getFabricTopology() {
        return this.fabricTopology;
    }

    public de.mts.beyondstorage.neoforge.hsm.HsmNetworkController getHsmController() {
        return this.hsmController;
    }

    public void markFabricDirty() {
        this.fabricTopology.markDirty();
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
        for (; ; ) {
            long curr = this.pendingExternalFe.get();
            long sum = curr + amount;
            long next = (sum < 0L) ? Long.MAX_VALUE : sum;
            if (this.pendingExternalFe.compareAndSet(curr, next)) {
                return;
            }
        }
    }

    public long harvestPendingExternalFe() {
        return this.pendingExternalFe.getAndSet(0L);
    }

    public void setDebugFeRatePerTick(long fePerTick) {
        this.debugFeRatePerTick = Math.max(0L, fePerTick);
    }

    public long getDebugFeRatePerTick() {
        return this.debugFeRatePerTick;
    }

    /**
     * Harvests any queued 1-tick external FE pulse and adds the configured constant debug FE rate.
     */
    public long harvestTotalExternalFeForTick() {
        long pulse = harvestPendingExternalFe();
        long rate = this.debugFeRatePerTick;
        long sum = pulse + rate;
        return (sum < 0L) ? Long.MAX_VALUE : sum;
    }

    /**
     * Directly charges the aggregated UPS up to {@code totalCapacityFe} (bypassing per-tick IO
     * clamping for QA testing) and also queues the pulse for 1-tick external demand coverage.
     *
     * @return the FE delta actually added to the UPS buffer
     */
    public long injectFeAndChargeUps(long amount) {
        if (amount <= 0L) {
            return 0L;
        }
        this.state.forceRefreshTopology();
        var pg = this.state.getPowerGrid();
        long before = pg.getStoredFe();
        long sum = before + amount;
        pg.setStoredFe(sum < 0L ? Long.MAX_VALUE : sum);
        long chargedDelta = pg.getStoredFe() - before;
        addPendingExternalFe(amount);
        refreshCachedPowerHints();
        return chargedDelta;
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

    public record RecentJobEntry(long jobId, long targetKey, byte status, int progressPercent) {
    }

    private final java.util.ArrayDeque<RecentJobEntry> recentJobs = new java.util.ArrayDeque<>(5);

    public synchronized void recordRecentJob(long jobId, long targetKey, byte status, int progressPercent) {
        this.recentJobs.removeIf(e -> e.jobId() == jobId);
        this.recentJobs.addFirst(new RecentJobEntry(jobId, targetKey, status, Math.clamp(progressPercent, 0, 100)));
        while (this.recentJobs.size() > 5) {
            this.recentJobs.removeLast();
        }
    }

    public synchronized java.util.List<RecentJobEntry> snapshotRecentJobs() {
        return java.util.List.copyOf(this.recentJobs);
    }

    public void refreshCachedPowerHints() {
        this.cachedStoredFe = this.state.getPowerGrid().getStoredFe();
        this.cachedUpsCapacityFe = this.state.getTotalUpsCapacityFe();
        this.cachedFeDemand = this.state.getTotalFeDemand();
    }
}
