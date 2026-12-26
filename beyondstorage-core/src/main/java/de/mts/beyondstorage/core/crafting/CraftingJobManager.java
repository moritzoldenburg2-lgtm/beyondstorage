package de.mts.beyondstorage.core.crafting;

import de.mts.beyondstorage.core.compute.ComputePoolState;
import de.mts.beyondstorage.core.concurrency.BridgeCommandRingBuffer;
import de.mts.beyondstorage.core.concurrency.BridgeOpCode;
import de.mts.beyondstorage.core.research.ResearchManager;
import de.mts.beyondstorage.core.storage.StoragePool;

/**
 * Zero-allocation parallel crafting job executor running off the Main Thread over pre-allocated
 * {@link CraftingJobSlot}s.
 *
 * <p>Supports atomic escrow reservation and rollback, Vidia GPU batch acceleration, thermal
 * throttling via {@link ComputePoolState#getEffectiveComputeScale()}, power-loss pausing, and
 * chunk-aware dispatch to external {@code machine_gate} nodes via {@link BridgeCommandRingBuffer}.
 */
public final class CraftingJobManager {
    public static final int DEFAULT_MAX_SLOTS = 32;
    public static final int MAX_RECENT_JOBS = 10;
    private static final int BPS_ONE = 10_000;

    private final long networkId;
    private final CraftingJobSlot[] slots;
    private long nextJobId = 1L;
    private long revision;

    private final long[] recentJobIds = new long[MAX_RECENT_JOBS];
    private final long[] recentTargetKeys = new long[MAX_RECENT_JOBS];
    private final long[] recentTargetAmounts = new long[MAX_RECENT_JOBS];
    private final long[] recentElapsedTicks = new long[MAX_RECENT_JOBS];
    private final byte[] recentFinalStatuses = new byte[MAX_RECENT_JOBS];
    private int recentHead;
    private int recentCount;

    private StoragePool lastStorage;
    private ComputePoolState lastComputePool;

    public CraftingJobManager(long networkId) {
        this(networkId, DEFAULT_MAX_SLOTS, null, null);
    }

    public CraftingJobManager(long networkId, int maxSlots) {
        this(networkId, maxSlots, null, null);
    }

    public CraftingJobManager(
            long networkId,
            int maxSlots,
            StoragePool defaultStorage,
            ComputePoolState defaultComputePool
    ) {
        if (maxSlots <= 0) {
            throw new IllegalArgumentException("maxSlots must be > 0: " + maxSlots);
        }
        this.networkId = networkId;
        this.slots = new CraftingJobSlot[maxSlots];
        for (int i = 0; i < maxSlots; i++) {
            this.slots[i] = new CraftingJobSlot();
        }
        this.lastStorage = defaultStorage;
        this.lastComputePool = defaultComputePool;
    }

    /**
     * Atomically validates and starts a compiled (or pinned) crafting plan with zero heap
     * allocations in steady state.
     *
     * @return assigned {@code jobId > 0}, or {@code 0L} if rejected
     */
    public long startJob(
            CompiledCraftingPlan plan,
            StoragePool storage,
            ComputePoolState computePool,
            RecipeTable recipes,
            ResearchManager research
    ) {
        this.lastStorage = storage;
        this.lastComputePool = computePool;

        if (plan == null
                || storage == null
                || computePool == null
                || plan.getCompileStatus() != CompileStatus.OK
                || plan.getNodeCount() <= 0) {
            return 0L;
        }
        if (PinnedPlanCache.validate(plan, recipes, research) != PlanValidity.VALID) {
            return 0L;
        }

        CraftingJobSlot slot = acquireSlot();
        if (slot == null) {
            return 0L;
        }

        // Phase 1: Pure simulation checks (mutate zero state on failure).
        long requiredRam = plan.getTotalRamMb();
        if (computePool.getFreeRamMb() < requiredRam) {
            return 0L;
        }
        int freeCores = computePool.getFreeHighClockCores() + computePool.getFreeManyCoreCores();
        if (freeCores < 1) {
            return 0L;
        }
        int rawCount = plan.getRawInputCount();
        for (int i = 0; i < rawCount; i++) {
            long key = plan.getRawInputKey(i);
            long req = plan.getRawInputRequired(i);
            if (req > 0L && storage.extract(key, req, true) != req) {
                return 0L;
            }
        }
        if (recipes != null) {
            int nodeCount = plan.getNodeCount();
            for (int i = 0; i < nodeCount; i++) {
                RecipeEntry entry = recipes.getRecipeById(plan.getNodeRecipeId(i));
                if (entry == null) {
                    continue;
                }
                int catalystCount = entry.getCatalystCount();
                for (int c = 0; c < catalystCount; c++) {
                    if (storage.getAmount(entry.getCatalystKey(c)) < 1L) {
                        return 0L;
                    }
                }
            }
        }

        // Phase 2: Commit reservations and move raw materials into slot escrow.
        if (!computePool.tryReserveActivePlanRam(requiredRam)) {
            return 0L;
        }
        int coresToAlloc = Math.min(Math.max(1, plan.getPeakCoresRequired()), freeCores);
        long packedCores = computePool.allocateCoresPacked(coresToAlloc, true);
        if (packedCores == ComputePoolState.ALLOCATION_FAILED) {
            computePool.releaseActivePlanRam(requiredRam);
            return 0L;
        }

        slot.ensureEscrowCapacity(rawCount);
        slot.escrowCount = 0;
        for (int i = 0; i < rawCount; i++) {
            long key = plan.getRawInputKey(i);
            long req = plan.getRawInputRequired(i);
            if (req <= 0L) {
                continue;
            }
            long extracted = storage.extract(key, req, false);
            if (extracted > 0L) {
                slot.escrowKeys[slot.escrowCount] = key;
                slot.escrowAmounts[slot.escrowCount] = extracted;
                slot.escrowCount++;
            }
            if (extracted != req) {
                // Defensive rollback if concurrent external mutation occurred.
                refundEscrow(slot, storage);
                computePool.releaseCoresPacked(packedCores);
                computePool.releaseActivePlanRam(requiredRam);
                slot.resetToIdle();
                return 0L;
            }
        }

        long jobId = this.nextJobId++;
        slot.jobId = jobId;
        slot.plan = plan;
        slot.reservedRamMb = requiredRam;
        slot.allocatedCoresPacked = packedCores;
        slot.elapsedTicks = 0L;
        slot.status = JobStatus.RUNNING;
        slot.enterNode(0);
        this.revision++;
        return jobId;
    }

    /**
     * Advances all active jobs by one tick without allocating heap memory.
     *
     * @return the number of jobs that transitioned to {@link JobStatus#COMPLETED} on this tick
     */
    public int tick(
            StoragePool storage,
            ComputePoolState computePool,
            ExternalGateRegistry gates,
            BridgeCommandRingBuffer outboundToMain,
            boolean powered
    ) {
        this.lastStorage = storage;
        this.lastComputePool = computePool;

        final CraftingJobSlot[] arr = this.slots;
        final int n = arr.length;

        if (!powered) {
            boolean anyPaused = false;
            for (int i = 0; i < n; i++) {
                CraftingJobSlot slot = arr[i];
                byte s = slot.status;
                if (s == JobStatus.RUNNING || s == JobStatus.CHUNK_PAUSED || s == JobStatus.POWER_PAUSED) {
                    if (slot.elapsedTicks < Long.MAX_VALUE) {
                        slot.elapsedTicks++;
                    }
                    if (s == JobStatus.RUNNING || s == JobStatus.CHUNK_PAUSED) {
                        slot.status = JobStatus.POWER_PAUSED;
                        slot.activeHeatHu = 0;
                        anyPaused = true;
                    }
                }
            }
            if (anyPaused) {
                this.revision++;
            }
            return 0;
        }

        double scale = computePool.getEffectiveComputeScale();
        int progressBps = (scale <= 0.0) ? 0 : (int) Math.clamp(Math.round(scale * BPS_ONE), 1L, BPS_ONE);
        int batchMult = Math.max(1, computePool.getEffectiveBatchMultiplier());
        int completedCount = 0;
        boolean changed = false;

        for (int i = 0; i < n; i++) {
            CraftingJobSlot slot = arr[i];
            byte status = slot.status;
            if (status == JobStatus.IDLE || status == JobStatus.COMPLETED || status == JobStatus.CANCELLED) {
                continue;
            }
            if (slot.elapsedTicks < Long.MAX_VALUE) {
                slot.elapsedTicks++;
            }
            if (status == JobStatus.POWER_PAUSED) {
                slot.status = JobStatus.RUNNING;
                changed = true;
            }

            CompiledCraftingPlan plan = slot.plan;
            int idx = slot.currentNodeIndex;
            byte nodeKind = plan.getNodeKind(idx);

            if (nodeKind == NodeExecutionKind.EXTERNAL_GATE) {
                boolean loaded = (gates != null && gates.isGateChunkLoaded(slot.currentGateId));
                if (!loaded) {
                    if (slot.status != JobStatus.CHUNK_PAUSED || slot.activeHeatHu != 0) {
                        slot.status = JobStatus.CHUNK_PAUSED;
                        slot.activeHeatHu = 0;
                        changed = true;
                    }
                    continue;
                }

                if (slot.status != JobStatus.RUNNING) {
                    slot.status = JobStatus.RUNNING;
                    changed = true;
                }
                slot.activeHeatHu = plan.getNodeHeatHu(idx);

                if (!slot.externalDispatched) {
                    int dispatchCount = (int) Math.min((long) Integer.MAX_VALUE, slot.remainingBatchesInNode);
                    if (outboundToMain != null) {
                        if (outboundToMain.tryOffer(
                                BridgeOpCode.DISPATCH_EXTERNAL_NODE,
                                this.networkId,
                                slot.jobId,
                                slot.currentGateId,
                                plan.getNodeRecipeId(idx),
                                dispatchCount
                        )) {
                            slot.externalDispatched = true;
                            changed = true;
                        }
                    } else {
                        slot.externalDispatched = true;
                        changed = true;
                    }
                }
                continue;
            }

            // VIRTUAL_SYSTEMIC or VIRTUAL_EMULATED node execution.
            slot.status = JobStatus.RUNNING;
            slot.activeHeatHu = plan.getNodeHeatHu(idx);
            slot.stepProgressBps += progressBps;
            while (slot.stepProgressBps >= BPS_ONE && slot.currentStepTicksRemaining > 0) {
                slot.stepProgressBps -= BPS_ONE;
                slot.currentStepTicksRemaining--;
            }

            if (slot.currentStepTicksRemaining <= 0) {
                long done = Math.min(slot.remainingBatchesInNode, (long) batchMult);
                slot.remainingBatchesInNode -= done;
                changed = true;

                if (slot.remainingBatchesInNode > 0L) {
                    slot.currentStepTicksRemaining = plan.getNodeStepTicks(idx);
                    slot.stepProgressBps = 0;
                } else if (idx + 1 < plan.getNodeCount()) {
                    slot.enterNode(idx + 1);
                } else {
                    completeSlot(slot, storage, computePool);
                    completedCount++;
                }
            }
        }

        if (changed) {
            this.revision++;
        }
        return completedCount;
    }

    public boolean onExternalNodeCompleted(long jobId, long completedBatches) {
        return onExternalNodeCompleted(jobId, completedBatches, this.lastStorage, this.lastComputePool, false);
    }

    public boolean onExternalNodeCompleted(
            long jobId,
            long completedBatches,
            StoragePool storage,
            ComputePoolState computePool
    ) {
        return onExternalNodeCompleted(jobId, completedBatches, storage, computePool, false);
    }

    public boolean onExternalNodeCompleted(
            long jobId,
            long completedBatches,
            StoragePool storage,
            ComputePoolState computePool,
            boolean outputAlreadyDeposited
    ) {
        if (completedBatches <= 0L) {
            return false;
        }
        CraftingJobSlot slot = getSlotByJobId(jobId);
        if (slot == null || (slot.status != JobStatus.RUNNING && slot.status != JobStatus.CHUNK_PAUSED)) {
            return false;
        }
        CompiledCraftingPlan plan = slot.plan;
        int idx = slot.currentNodeIndex;
        if (plan.getNodeKind(idx) != NodeExecutionKind.EXTERNAL_GATE) {
            return false;
        }

        long done = Math.min(slot.remainingBatchesInNode, completedBatches);
        slot.remainingBatchesInNode -= done;
        slot.externalDispatched = false;

        if (slot.remainingBatchesInNode <= 0L) {
            if (idx + 1 < plan.getNodeCount()) {
                slot.enterNode(idx + 1);
            } else {
                completeSlot(slot, storage, computePool, !outputAlreadyDeposited);
            }
        }
        this.revision++;
        return true;
    }

    public boolean onExternalNodeFailed(long jobId, StoragePool storage, ComputePoolState computePool) {
        return cancelJob(jobId, storage, computePool);
    }

    public boolean cancelJob(long jobId, StoragePool storage, ComputePoolState computePool) {
        CraftingJobSlot slot = getSlotByJobId(jobId);
        if (slot == null
                || slot.status == JobStatus.IDLE
                || slot.status == JobStatus.COMPLETED
                || slot.status == JobStatus.CANCELLED) {
            return false;
        }
        recordRecentJob(slot, JobStatus.CANCELLED);
        if (storage != null) {
            refundEscrow(slot, storage);
        }
        if (computePool != null) {
            computePool.releaseCoresPacked(slot.allocatedCoresPacked);
            computePool.releaseActivePlanRam(slot.reservedRamMb);
        }
        slot.resetToIdle();
        this.revision++;
        return true;
    }

    public int cancelAllJobs(StoragePool storage, ComputePoolState computePool) {
        int cancelled = 0;
        final CraftingJobSlot[] arr = this.slots;
        for (int i = 0; i < arr.length; i++) {
            CraftingJobSlot slot = arr[i];
            byte s = slot.status;
            if (s == JobStatus.RUNNING || s == JobStatus.CHUNK_PAUSED || s == JobStatus.POWER_PAUSED) {
                recordRecentJob(slot, JobStatus.CANCELLED);
                if (storage != null) {
                    refundEscrow(slot, storage);
                }
                if (computePool != null) {
                    computePool.releaseCoresPacked(slot.allocatedCoresPacked);
                    computePool.releaseActivePlanRam(slot.reservedRamMb);
                }
                slot.resetToIdle();
                cancelled++;
            }
        }
        if (cancelled > 0) {
            this.revision++;
        }
        return cancelled;
    }

    public int copyActiveJobIds(long[] out) {
        if (out == null || out.length == 0) {
            return 0;
        }
        int written = 0;
        final CraftingJobSlot[] arr = this.slots;
        final int max = out.length;
        for (int i = 0; i < arr.length && written < max; i++) {
            CraftingJobSlot slot = arr[i];
            byte s = slot.status;
            if (s == JobStatus.RUNNING || s == JobStatus.CHUNK_PAUSED || s == JobStatus.POWER_PAUSED) {
                out[written++] = slot.jobId;
            }
        }
        return written;
    }

    public boolean releaseCompletedSlot(long jobId) {
        CraftingJobSlot slot = getSlotByJobId(jobId);
        if (slot == null || (slot.status != JobStatus.COMPLETED && slot.status != JobStatus.CANCELLED)) {
            return false;
        }
        slot.resetToIdle();
        this.revision++;
        return true;
    }

    public int getTotalActiveHeatHu() {
        int total = 0;
        final CraftingJobSlot[] arr = this.slots;
        for (int i = 0; i < arr.length; i++) {
            CraftingJobSlot slot = arr[i];
            if (slot.status == JobStatus.RUNNING) {
                total += slot.activeHeatHu;
            }
        }
        return total;
    }

    public byte getJobStatus(long jobId) {
        CraftingJobSlot slot = getSlotByJobId(jobId);
        return (slot == null) ? JobStatus.IDLE : slot.status;
    }

    public CraftingJobSlot getSlotByJobId(long jobId) {
        if (jobId <= 0L) {
            return null;
        }
        final CraftingJobSlot[] arr = this.slots;
        for (int i = 0; i < arr.length; i++) {
            CraftingJobSlot slot = arr[i];
            if (slot.jobId == jobId && slot.status != JobStatus.IDLE) {
                return slot;
            }
        }
        return null;
    }

    public CraftingJobSlot getSlotAt(int index) {
        return this.slots[index];
    }

    public int getMaxSlots() {
        return this.slots.length;
    }

    public int getActiveJobCount() {
        int count = 0;
        final CraftingJobSlot[] arr = this.slots;
        for (int i = 0; i < arr.length; i++) {
            byte s = arr[i].status;
            if (s == JobStatus.RUNNING || s == JobStatus.CHUNK_PAUSED || s == JobStatus.POWER_PAUSED) {
                count++;
            }
        }
        return count;
    }

    /**
     * Estimates the remaining execution ticks for the job in {@code slotIndex}, scaling remaining
     * virtual steps by {@link ComputePoolState#getEffectiveBatchMultiplier()} and
     * {@link ComputePoolState#getEffectiveComputeScale()} while keeping external gate nodes at
     * {@code 1x}. Zero heap allocations.
     */
    public long estimateRemainingTicks(int slotIndex, ComputePoolState computePool) {
        if (slotIndex < 0 || slotIndex >= this.slots.length) {
            return 0L;
        }
        CraftingJobSlot slot = this.slots[slotIndex];
        byte status = slot.status;
        CompiledCraftingPlan plan = slot.plan;
        if (plan == null
                || status == JobStatus.IDLE
                || status == JobStatus.COMPLETED
                || status == JobStatus.CANCELLED) {
            return 0L;
        }
        int idx = slot.currentNodeIndex;
        int nodeCount = plan.getNodeCount();
        if (idx < 0 || idx >= nodeCount) {
            return 0L;
        }

        int batchMult = (computePool != null) ? Math.max(1, computePool.getEffectiveBatchMultiplier()) : 1;
        double rawScale = (computePool != null) ? computePool.getEffectiveComputeScale() : 1.0;
        double scale = rawScale > 0.0 ? rawScale : 1.0;

        long total = 0L;
        if (plan.getNodeKind(idx) == NodeExecutionKind.EXTERNAL_GATE) {
            total = saturatingMultiply(plan.getNodeStepTicks(idx), Math.max(0L, slot.remainingBatchesInNode));
        } else if (slot.remainingBatchesInNode > 0L) {
            long curRoundTicks = Math.max(0L, (long) slot.currentStepTicksRemaining);
            long extraBatches = (slot.remainingBatchesInNode > batchMult)
                    ? (slot.remainingBatchesInNode - batchMult)
                    : 0L;
            long extraRounds = ceilDiv(extraBatches, batchMult);
            long rawTicks = saturatingAdd(curRoundTicks, saturatingMultiply(plan.getNodeStepTicks(idx), extraRounds));
            total = (rawTicks <= 0L) ? 0L : Math.max(1L, Math.round(rawTicks / scale));
        }

        for (int i = idx + 1; i < nodeCount; i++) {
            long batches = plan.getNodeCraftBatches(i);
            long stepTicks = plan.getNodeStepTicks(i);
            long nodeDuration;
            if (plan.getNodeKind(i) == NodeExecutionKind.EXTERNAL_GATE) {
                nodeDuration = saturatingMultiply(stepTicks, batches);
            } else {
                long effectiveBatches = ceilDiv(batches, batchMult);
                long rawTicks = saturatingMultiply(stepTicks, effectiveBatches);
                nodeDuration = (rawTicks <= 0L) ? 0L : Math.max(1L, Math.round(rawTicks / scale));
            }
            total = saturatingAdd(total, nodeDuration);
        }
        return total;
    }

    public long getRevision() {
        return this.revision;
    }

    public int getRecentJobCount() {
        return this.recentCount;
    }

    public long getRecentJobIdAt(int index) {
        return this.recentJobIds[recentPhysicalSlot(index)];
    }

    public long getRecentTargetKeyAt(int index) {
        return this.recentTargetKeys[recentPhysicalSlot(index)];
    }

    public long getRecentTargetAmountAt(int index) {
        return this.recentTargetAmounts[recentPhysicalSlot(index)];
    }

    public long getRecentElapsedTicksAt(int index) {
        return this.recentElapsedTicks[recentPhysicalSlot(index)];
    }

    public byte getRecentFinalStatusAt(int index) {
        return this.recentFinalStatuses[recentPhysicalSlot(index)];
    }

    private int recentPhysicalSlot(int index) {
        if (index < 0 || index >= this.recentCount) {
            throw new IndexOutOfBoundsException("Index " + index + " out of bounds for length " + this.recentCount);
        }
        int slot = this.recentHead - 1 - index;
        if (slot < 0) {
            slot += MAX_RECENT_JOBS;
        }
        return slot;
    }

    private void recordRecentJob(CraftingJobSlot slot, byte finalStatus) {
        CompiledCraftingPlan plan = slot.plan;
        if (plan == null) {
            return;
        }
        int writeSlot = this.recentHead;
        this.recentJobIds[writeSlot] = slot.jobId;
        this.recentTargetKeys[writeSlot] = plan.getTargetKey();
        this.recentTargetAmounts[writeSlot] = plan.getTargetAmount();
        this.recentElapsedTicks[writeSlot] = Math.max(1L, slot.elapsedTicks);
        this.recentFinalStatuses[writeSlot] = finalStatus;

        int next = writeSlot + 1;
        this.recentHead = (next >= MAX_RECENT_JOBS) ? 0 : next;
        if (this.recentCount < MAX_RECENT_JOBS) {
            this.recentCount++;
        }
    }

    private CraftingJobSlot acquireSlot() {
        final CraftingJobSlot[] arr = this.slots;
        CraftingJobSlot reclaimCandidate = null;
        for (int i = 0; i < arr.length; i++) {
            CraftingJobSlot slot = arr[i];
            if (slot.status == JobStatus.IDLE) {
                return slot;
            }
            if (slot.status == JobStatus.COMPLETED || slot.status == JobStatus.CANCELLED) {
                if (reclaimCandidate == null || slot.jobId < reclaimCandidate.jobId) {
                    reclaimCandidate = slot;
                }
            }
        }
        if (reclaimCandidate != null) {
            reclaimCandidate.resetToIdle();
        }
        return reclaimCandidate;
    }

    private void completeSlot(CraftingJobSlot slot, StoragePool storage, ComputePoolState computePool) {
        completeSlot(slot, storage, computePool, true);
    }

    private void completeSlot(
            CraftingJobSlot slot,
            StoragePool storage,
            ComputePoolState computePool,
            boolean depositOutput
    ) {
        CompiledCraftingPlan plan = slot.plan;
        if (depositOutput && storage != null) {
            storage.insert(plan.getTargetKey(), plan.getTargetAmount(), false);
        }
        slot.clearEscrow();
        if (computePool != null) {
            computePool.releaseCoresPacked(slot.allocatedCoresPacked);
            computePool.releaseActivePlanRam(slot.reservedRamMb);
        }
        slot.allocatedCoresPacked = 0L;
        slot.reservedRamMb = 0L;
        slot.activeHeatHu = 0;
        slot.feCostPerTickRemaining = 0L;
        slot.externalDispatched = false;
        slot.status = JobStatus.COMPLETED;
        recordRecentJob(slot, JobStatus.COMPLETED);
    }

    private static void refundEscrow(CraftingJobSlot slot, StoragePool storage) {
        for (int i = 0; i < slot.escrowCount; i++) {
            long key = slot.escrowKeys[i];
            long amt = slot.escrowAmounts[i];
            if (amt > 0L) {
                storage.insert(key, amt, false);
            }
        }
        slot.clearEscrow();
    }

    private static long ceilDiv(long numerator, long denominator) {
        if (numerator <= 0L) {
            return 0L;
        }
        return (numerator - 1L) / denominator + 1L;
    }

    private static long saturatingAdd(long a, long b) {
        long sum = a + b;
        return (sum < 0L) ? Long.MAX_VALUE : sum;
    }

    private static long saturatingMultiply(long a, long b) {
        if (a <= 0L || b <= 0L) {
            return 0L;
        }
        return (a > Long.MAX_VALUE / b) ? Long.MAX_VALUE : (a * b);
    }
}
