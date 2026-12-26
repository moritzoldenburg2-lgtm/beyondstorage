package de.mts.beyondstorage.neoforge.crafting;

import de.mts.beyondstorage.core.compute.ComputePoolState;
import de.mts.beyondstorage.core.crafting.CompileStatus;
import de.mts.beyondstorage.core.crafting.CompiledCraftingPlan;
import de.mts.beyondstorage.core.crafting.CraftingGraphCompiler;
import de.mts.beyondstorage.core.crafting.CraftingJobManager;
import de.mts.beyondstorage.core.crafting.PinnedPlanCache;
import de.mts.beyondstorage.core.crafting.RecipeTable;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.research.ResearchManager;
import de.mts.beyondstorage.core.storage.StoragePool;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Coordinates crafting plan requests with a {@code 0 ms} pinned fast-path, off-thread GPU
 * compilation on the {@code BeyondStorage-PlanCompiler} daemon thread, TTL eviction, and
 * validated job confirmation/cancellation.
 */
public final class CraftingPlanCoordinator {
    /**
     * Pending plan snapshot TTL: {@code 1,200} ticks ({@code 60 s} at {@code 20 TPS}).
     */
    public static final long TTL_TICKS = 1_200L;
    public static final int DEFAULT_MAX_PENDING = 128;

    private final int maxPending;
    private final CraftingGraphCompiler compiler = new CraftingGraphCompiler();
    private final AtomicLong nextRequestId = new AtomicLong(1L);
    private final AtomicLong nextPlanId = new AtomicLong(1L);
    private final AtomicBoolean shutdown = new AtomicBoolean(false);
    private final ConcurrentHashMap<Long, PlanRequestSnapshot> snapshots = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, CompletableFuture<PlanRequestSnapshot>> futures = new ConcurrentHashMap<>();
    private final ExecutorService executor;

    public CraftingPlanCoordinator() {
        this(DEFAULT_MAX_PENDING);
    }

    public CraftingPlanCoordinator(int maxPending) {
        if (maxPending <= 0) {
            throw new IllegalArgumentException("maxPending must be > 0: " + maxPending);
        }
        this.maxPending = maxPending;
        this.executor = Executors.newSingleThreadExecutor(runnable -> {
            Thread t = new Thread(runnable, "BeyondStorage-PlanCompiler");
            t.setDaemon(true);
            return t;
        });
    }

    /**
     * Convenience overload pulling core managers directly from {@code netState}.
     */
    public PlanRequestSnapshot requestPlan(
            long networkId,
            long targetKey,
            long targetAmount,
            long gameTick,
            NetworkState netState
    ) {
        return requestPlan(
                networkId,
                targetKey,
                targetAmount,
                gameTick,
                netState.getRecipeTable(),
                netState.getStoragePool(),
                netState.getComputePool(),
                netState.getResearchManager(),
                netState.getPinnedPlanCache()
        );
    }

    /**
     * Requests compilation of a crafting plan:
     * <ol>
     *     <li>Checks {@link PinnedPlanCache#findValidPinnedPlan} first for a {@code 0 ms} fast-path hit.</li>
     *     <li>Verifies GPU availability via {@link ComputePoolState#getEffectiveGcuPerSec()} and
     *     {@link ComputePoolState#getTotalGpuMaxGraphNodes()}.</li>
     *     <li>Submits graph compilation off-thread to {@code BeyondStorage-PlanCompiler}.</li>
     * </ol>
     */
    public PlanRequestSnapshot requestPlan(
            long networkId,
            long targetKey,
            long targetAmount,
            long gameTick,
            RecipeTable recipes,
            StoragePool storage,
            ComputePoolState computePool,
            ResearchManager research,
            @Nullable PinnedPlanCache pinnedCache
    ) {
        long requestId = this.nextRequestId.getAndIncrement();
        if (this.shutdown.get()) {
            return PlanRequestSnapshot.failed(
                    requestId, networkId, targetKey, targetAmount,
                    CompileStatus.NO_GPU_AVAILABLE, 0L, gameTick, "Coordinator shut down"
            );
        }

        // 1. Pinned fast-path (0 ms).
        if (pinnedCache != null) {
            CompiledCraftingPlan pinned = pinnedCache.findValidPinnedPlan(
                    targetKey, targetAmount, recipes, research
            );
            if (pinned != null) {
                PlanRequestSnapshot fast = PlanRequestSnapshot.fromCompiled(
                        requestId, networkId, pinned, true, 0L, gameTick
                );
                storeSnapshot(requestId, fast);
                this.futures.put(requestId, CompletableFuture.completedFuture(fast));
                return fast;
            }
        }

        // 2. Enforce GPU availability and capture immutable snapshot of compute limits.
        long effectiveGcuPerSec = computePool.getEffectiveGcuPerSec();
        long maxGraphNodes = computePool.getTotalGpuMaxGraphNodes();
        long freeRamMb = computePool.getFreeRamMb();
        if (effectiveGcuPerSec <= 0L || maxGraphNodes <= 0L) {
            PlanRequestSnapshot noGpu = PlanRequestSnapshot.failed(
                    requestId, networkId, targetKey, targetAmount,
                    CompileStatus.NO_GPU_AVAILABLE, 0L, gameTick, "No active GPU available"
            );
            storeSnapshot(requestId, noGpu);
            this.futures.put(requestId, CompletableFuture.completedFuture(noGpu));
            return noGpu;
        }

        // 3. Evict oldest expired snapshot if at capacity before accepting new request.
        if (this.snapshots.size() >= this.maxPending) {
            tickEviction(gameTick);
            if (this.snapshots.size() >= this.maxPending) {
                PlanRequestSnapshot full = PlanRequestSnapshot.failed(
                        requestId, networkId, targetKey, targetAmount,
                        CompileStatus.NO_GPU_AVAILABLE, 0L, gameTick, "Plan compiler queue full"
                );
                return full;
            }
        }

        long planId = this.nextPlanId.getAndIncrement();
        ComputePoolState compileComputeSnapshot = new ComputePoolState();
        compileComputeSnapshot.reconfigureTotals(
                computePool.getTotalHighClockCores(),
                computePool.getBestHighClockStepTicks(),
                computePool.getTotalManyCoreCores(),
                computePool.getBestManyCoreStepTicks(),
                freeRamMb,
                computePool.getTotalGpuBatchFactor(),
                effectiveGcuPerSec,
                maxGraphNodes,
                0
        );

        PlanRequestSnapshot pending = PlanRequestSnapshot.pending(
                requestId, networkId, targetKey, targetAmount, gameTick
        );
        CompletableFuture<PlanRequestSnapshot> future = new CompletableFuture<>();
        storeSnapshot(requestId, pending);
        this.futures.put(requestId, future);

        try {
            this.executor.execute(() -> {
                long startNanos = System.nanoTime();
                PlanRequestSnapshot result;
                try {
                    CompiledCraftingPlan compiled = this.compiler.compile(
                            planId,
                            targetKey,
                            targetAmount,
                            recipes,
                            storage,
                            compileComputeSnapshot,
                            research,
                            false
                    );
                    long elapsedMs = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
                    result = PlanRequestSnapshot.fromCompiled(
                            requestId, networkId, compiled, false, elapsedMs, gameTick
                    );
                } catch (Throwable t) {
                    long elapsedMs = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
                    result = PlanRequestSnapshot.failed(
                            requestId, networkId, targetKey, targetAmount,
                            CompileStatus.UNKNOWN_TARGET, elapsedMs, gameTick, t.getMessage()
                    );
                }
                // Replace only if the request was not already evicted or cancelled.
                this.snapshots.replace(requestId, pending, result);
                future.complete(result);
            });
        } catch (RejectedExecutionException ex) {
            PlanRequestSnapshot rejected = PlanRequestSnapshot.failed(
                    requestId, networkId, targetKey, targetAmount,
                    CompileStatus.NO_GPU_AVAILABLE, 0L, gameTick, "Compiler executor rejected task"
            );
            this.snapshots.replace(requestId, pending, rejected);
            future.complete(rejected);
            return rejected;
        }

        return pending;
    }

    public @Nullable PlanRequestSnapshot getSnapshot(long requestId) {
        return this.snapshots.get(requestId);
    }

    /**
     * Waits up to {@code timeoutMs} milliseconds for an in-flight compilation to complete.
     */
    public @Nullable PlanRequestSnapshot awaitPlan(long requestId, long timeoutMs) {
        CompletableFuture<PlanRequestSnapshot> future = this.futures.get(requestId);
        if (future == null) {
            return this.snapshots.get(requestId);
        }
        try {
            return future.get(Math.max(0L, timeoutMs), TimeUnit.MILLISECONDS);
        } catch (Exception ignored) {
            return this.snapshots.get(requestId);
        }
    }

    public List<PlanRequestSnapshot> getSnapshotsForNetwork(long networkId) {
        List<PlanRequestSnapshot> out = new ArrayList<>();
        for (PlanRequestSnapshot snap : this.snapshots.values()) {
            if (snap.networkId() == networkId) {
                out.add(snap);
            }
        }
        return out;
    }

    /**
     * Validates and starts a compiled plan using managers from {@code netState}.
     *
     * @return assigned {@code jobId > 0L}, or {@code 0L} if rejected/expired/invalid
     */
    public long confirmAndStartPlan(long requestId, boolean pinInRam, NetworkState netState) {
        return confirmAndStartPlan(
                requestId,
                pinInRam,
                netState.getStoragePool(),
                netState.getComputePool(),
                netState.getRecipeTable(),
                netState.getResearchManager(),
                netState.getPinnedPlanCache(),
                netState.getCraftingJobManager()
        );
    }

    /**
     * Validates and starts a compiled plan via {@link CraftingJobManager#startJob}, optionally
     * pinning the plan into RAM when {@code pinInRam == true}.
     */
    public long confirmAndStartPlan(
            long requestId,
            boolean pinInRam,
            StoragePool storage,
            ComputePoolState computePool,
            RecipeTable recipes,
            ResearchManager research,
            @Nullable PinnedPlanCache pinnedCache,
            CraftingJobManager jobManager
    ) {
        PlanRequestSnapshot snapshot = this.snapshots.get(requestId);
        if (snapshot == null || !snapshot.canStart()) {
            return 0L;
        }
        CompiledCraftingPlan plan = snapshot.plan();
        if (plan == null) {
            return 0L;
        }
        long jobId = jobManager.startJob(plan, storage, computePool, recipes, research);
        if (jobId > 0L) {
            if (pinInRam && pinnedCache != null && !snapshot.compiledFromPin()) {
                pinnedCache.pin(plan, computePool);
            }
            removeRequest(requestId);
        }
        return jobId;
    }

    /**
     * Cancels an active crafting job and cleans up any queued external dispatches.
     */
    public boolean cancelJob(
            long networkId,
            long jobId,
            NetworkState netState,
            @Nullable ExternalCraftingDispatchManager dispatchManager
    ) {
        boolean cancelled = netState.getCraftingJobManager().cancelJob(
                jobId, netState.getStoragePool(), netState.getComputePool()
        );
        if (dispatchManager != null) {
            dispatchManager.onJobCancelled(networkId, jobId);
        }
        return cancelled;
    }

    /**
     * Unpins a previously pinned plan and frees its reserved pinned RAM.
     */
    public boolean unpinPlan(long planId, PinnedPlanCache pinnedCache, ComputePoolState computePool) {
        return pinnedCache.unpin(planId, computePool);
    }

    /**
     * Pins a ready {@link CompileStatus#OK} compiled plan into RAM without starting a crafting job.
     *
     * @return {@code true} if the plan was pinned (or was already backed by the pinned cache)
     */
    public boolean pinPlanOnly(long requestId, NetworkState netState) {
        return pinPlanOnly(requestId, netState.getComputePool(), netState.getPinnedPlanCache());
    }

    /**
     * Pins a ready {@link CompileStatus#OK} compiled plan into {@code pinnedCache} without starting a job.
     * Updates the cached snapshot's {@code compiledFromPin} flag so subsequent previews report
     * the pinned fast-path and {@link #confirmAndStartPlan} does not double-pin.
     */
    public boolean pinPlanOnly(
            long requestId,
            ComputePoolState computePool,
            @Nullable PinnedPlanCache pinnedCache
    ) {
        if (pinnedCache == null) {
            return false;
        }
        PlanRequestSnapshot snapshot = this.snapshots.get(requestId);
        if (snapshot == null || !snapshot.ready() || snapshot.failed()) {
            return false;
        }
        CompiledCraftingPlan plan = snapshot.plan();
        if (plan == null || plan.getCompileStatus() != CompileStatus.OK) {
            return false;
        }
        if (snapshot.compiledFromPin()) {
            return true;
        }
        if (!pinnedCache.pin(plan, computePool)) {
            return false;
        }
        PlanRequestSnapshot updated = PlanRequestSnapshot.fromCompiled(
                requestId,
                snapshot.networkId(),
                plan,
                true,
                snapshot.compileTimeMs(),
                snapshot.createdGameTick()
        );
        this.snapshots.replace(requestId, snapshot, updated);
        this.futures.put(requestId, CompletableFuture.completedFuture(updated));
        return true;
    }

    /**
     * Evicts all snapshots older than {@link #TTL_TICKS} ({@code 1,200} ticks / {@code 60 s}).
     *
     * @return number of expired snapshots evicted
     */
    public int tickEviction(long gameTick) {
        if (this.snapshots.isEmpty()) {
            return 0;
        }
        int evicted = 0;
        Iterator<Map.Entry<Long, PlanRequestSnapshot>> it = this.snapshots.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, PlanRequestSnapshot> entry = it.next();
            if (entry.getValue().isExpired(gameTick, TTL_TICKS)) {
                Long id = entry.getKey();
                it.remove();
                CompletableFuture<PlanRequestSnapshot> f = this.futures.remove(id);
                if (f != null && !f.isDone()) {
                    f.cancel(false);
                }
                evicted++;
            }
        }
        return evicted;
    }

    public void removeRequest(long requestId) {
        this.snapshots.remove(requestId);
        CompletableFuture<PlanRequestSnapshot> f = this.futures.remove(requestId);
        if (f != null && !f.isDone()) {
            f.cancel(false);
        }
    }

    public int getPendingSnapshotCount() {
        return this.snapshots.size();
    }

    public int getActiveCompileCountForNetwork(long networkId) {
        int count = 0;
        for (PlanRequestSnapshot snap : this.snapshots.values()) {
            if (snap.networkId() == networkId && !snap.ready() && !snap.failed()) {
                count++;
            }
        }
        return count;
    }

    /**
     * Starts an already-pinned valid crafting plan directly from RAM with {@code 0 ms} GPU compile time.
     *
     * @return assigned {@code jobId > 0L}, or {@code 0L} if missing, stale, or rejected by job manager
     */
    public long startPinnedPlan(long planId, NetworkState netState) {
        PinnedPlanCache cache = netState.getPinnedPlanCache();
        CompiledCraftingPlan plan = cache.getPinnedPlan(planId);
        if (plan == null) {
            return 0L;
        }
        byte validity = PinnedPlanCache.validate(plan, netState.getRecipeTable(), netState.getResearchManager());
        if (validity != de.mts.beyondstorage.core.crafting.PlanValidity.VALID) {
            return 0L;
        }
        return netState.getCraftingJobManager().startJob(
                plan,
                netState.getStoragePool(),
                netState.getComputePool(),
                netState.getRecipeTable(),
                netState.getResearchManager()
        );
    }

    public void shutdown() {
        if (!this.shutdown.compareAndSet(false, true)) {
            return;
        }
        this.executor.shutdownNow();
        for (CompletableFuture<PlanRequestSnapshot> f : this.futures.values()) {
            if (!f.isDone()) {
                f.cancel(true);
            }
        }
        this.futures.clear();
        this.snapshots.clear();
    }

    private void storeSnapshot(long requestId, PlanRequestSnapshot snapshot) {
        this.snapshots.put(requestId, snapshot);
    }
}
