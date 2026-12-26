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

    /** Minimum effective batch cycles required per parallel CPU worker core (prevents small-order core bloat). */
    public static final int BATCHES_PER_WORKER = 4;
    /** Maximum parallel CPU worker cores assignable to a single active crafting node. */
    public static final int MAX_WORKERS_PER_NODE = 512;

    /** Per-burst-worker working-set RAM (MB) for Stage-1 / systemic crafting nodes. */
    public static final long STAGE1_WORKER_BASE_RAM_MB = 256L;
    /** Per-burst-worker working-set RAM (MB) for Stage-2 emulated machine nodes (e.g. furnaces). */
    public static final long STAGE2_WORKER_BASE_RAM_MB = 1_024L;
    /** Per-burst-worker working-set RAM (MB) for Stage-3+ complex emulated nodes (e.g. wafer press / extractor). */
    public static final long STAGE3_WORKER_BASE_RAM_MB = 2_048L;

    /** Queued output items per 1 MB of dynamic order-queue staging RAM buffer. */
    public static final long ORDER_BUFFER_ITEMS_PER_MB = 2_048L;
    /** Maximum order-queue staging RAM buffer per active job (8 GB). */
    public static final long MAX_ORDER_BUFFER_RAM_MB = 8_192L;

    private static final int BPS_ONE = 10_000;

    private final long networkId;
    private final CraftingJobSlot[] slots;
    private long nextJobId = 1L;
    private long revision;

    // Pre-allocated primitive scratch buffers for zero-allocation per-tick elastic rebalancing.
    private final boolean[] scratchElasticEligible;
    private final int[] scratchBaseWorkers;
    private final int[] scratchDesiredWorkers;
    private final int[] scratchTargetWorkers;
    private final long[] scratchPerWorkerRamMb;
    private final long[] scratchGrantedOrderRamMb;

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
        this.scratchElasticEligible = new boolean[maxSlots];
        this.scratchBaseWorkers = new int[maxSlots];
        this.scratchDesiredWorkers = new int[maxSlots];
        this.scratchTargetWorkers = new int[maxSlots];
        this.scratchPerWorkerRamMb = new long[maxSlots];
        this.scratchGrantedOrderRamMb = new long[maxSlots];
        this.lastStorage = defaultStorage;
        this.lastComputePool = defaultComputePool;
    }

    /**
     * Computes the per-burst-worker RAM working set (in MB) for {@code nodeIdx} in {@code plan},
     * parameterized continuously from node execution kind, core complexity, node RAM, and GPU
     * batch staging without rigid tier enums.
     */
    public static long computePerWorkerRamMb(CompiledCraftingPlan plan, int nodeIdx, int batchMult) {
        byte kind = plan.getNodeKind(nodeIdx);
        if (kind == NodeExecutionKind.EXTERNAL_GATE) {
            return 0L;
        }
        int nodeCores = plan.getNodeCoresRequired(nodeIdx);
        long avgNodeRam = plan.getTotalRamMb() / Math.max(1, plan.getNodeCount());
        long effBatch = Math.max(1, batchMult);
        if (kind == NodeExecutionKind.VIRTUAL_SYSTEMIC || (nodeCores <= 1 && avgNodeRam <= 24L)) {
            long batchStaging = Math.min(256L, ((effBatch - 1L) / 4L) * 16L);
            return STAGE1_WORKER_BASE_RAM_MB + batchStaging;
        }
        if (nodeCores <= 3 && avgNodeRam <= 40L) {
            long batchStaging = Math.min(512L, ((effBatch - 1L) / 4L) * 32L);
            return STAGE2_WORKER_BASE_RAM_MB + batchStaging;
        }
        long tierScaledBase = Math.clamp(avgNodeRam * 48L, STAGE3_WORKER_BASE_RAM_MB, 4_096L);
        long batchStaging = Math.min(1_024L, ((effBatch - 1L) / 4L) * 64L);
        return tierScaledBase + batchStaging;
    }

    /**
     * Computes the dynamic order-queue staging RAM buffer (in MB) for remaining items in a node.
     * Small orders ({@code < 2,048} items) require {@code 0 MB} additional queue buffer.
     */
    public static long computeOrderQueueBufferRamMb(
            CompiledCraftingPlan plan,
            int nodeIdx,
            long remainingBatchesInNode
    ) {
        if (remainingBatchesInNode <= 0L || plan.getNodeKind(nodeIdx) == NodeExecutionKind.EXTERNAL_GATE) {
            return 0L;
        }
        long totalBatches = Math.max(1L, plan.getNodeCraftBatches(nodeIdx));
        long outPerBatch = Math.max(1L, plan.getNodeOutputAmount(nodeIdx) / totalBatches);
        long remainingItems = saturatingMultiply(remainingBatchesInNode, outPerBatch);
        return Math.clamp(remainingItems / ORDER_BUFFER_ITEMS_PER_MB, 0L, MAX_ORDER_BUFFER_RAM_MB);
    }

    /**
     * Atomically validates and starts a compiled (or pinned) crafting plan with zero heap
     * allocations in steady state. If existing jobs are currently bursting on extra cores or RAM,
     * reclaims only burst resources as needed so new jobs never starve behind a single bulk order.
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
        long freeRam = Math.max(0L, computePool.getFreeRamMb());
        int freeCores = computePool.getFreeHighClockCores() + computePool.getFreeManyCoreCores();
        long reclaimableRam = (freeRam < requiredRam) ? computeReclaimableBurstRam() : 0L;
        int reclaimableCores = (freeCores < 1) ? computeReclaimableBurstCores() : 0;

        if (freeRam + reclaimableRam < requiredRam) {
            return 0L;
        }
        if (freeCores + reclaimableCores < 1) {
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

        // Reclaim elastic burst cores/RAM from existing bulk jobs if needed so this job can start.
        int desiredInitialCores = Math.max(1, plan.getNodeCoresRequired(0));
        if (freeRam < requiredRam || freeCores < desiredInitialCores) {
            reclaimBurstResources(computePool, Math.max(0L, requiredRam - freeRam), Math.max(0, desiredInitialCores - freeCores));
            freeCores = computePool.getFreeHighClockCores() + computePool.getFreeManyCoreCores();
        }

        // Phase 2: Commit reservations and move raw materials into slot escrow.
        if (!computePool.tryReserveActivePlanRam(requiredRam)) {
            return 0L;
        }
        int coresToAlloc = Math.min(desiredInitialCores, freeCores);
        if (coresToAlloc < 1) {
            computePool.releaseActivePlanRam(requiredRam);
            return 0L;
        }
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
        slot.basePlanRamMb = requiredRam;
        slot.reservedRamMb = requiredRam;
        slot.allocatedCoresPacked = packedCores;
        slot.activeWorkers = ComputePoolState.unpackHighClockCores(packedCores)
                + ComputePoolState.unpackManyCoreCores(packedCores);
        slot.depositedTargetAmount = 0L;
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

        // Resume any POWER_PAUSED jobs before fair-share worker rebalancing so they participate fairly.
        for (int i = 0; i < n; i++) {
            CraftingJobSlot slot = arr[i];
            if (slot.status == JobStatus.POWER_PAUSED) {
                slot.status = JobStatus.RUNNING;
                changed = true;
            }
        }

        // Elastic multi-core & memory-bound fair-share worker rebalancing (0 heap allocations).
        if (rebalanceElasticWorkers(computePool, batchMult)) {
            changed = true;
        }

        for (int i = 0; i < n; i++) {
            CraftingJobSlot slot = arr[i];
            byte status = slot.status;
            if (status == JobStatus.IDLE || status == JobStatus.COMPLETED || status == JobStatus.CANCELLED) {
                continue;
            }
            if (slot.elapsedTicks < Long.MAX_VALUE) {
                slot.elapsedTicks++;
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

            // VIRTUAL_SYSTEMIC or VIRTUAL_EMULATED node execution (scaled linearly by activeWorkers * batchMult).
            slot.status = JobStatus.RUNNING;
            int workers = Math.max(1, slot.activeWorkers);
            int baseNodeHeat = plan.getNodeHeatHu(idx);
            // Scale active compute heat gently with active worker parallelism without overflowing int.
            slot.activeHeatHu = (workers <= 1)
                    ? baseNodeHeat
                    : (int) Math.min((long) Integer.MAX_VALUE, (long) baseNodeHeat + (long) (workers - 1) * Math.max(1, baseNodeHeat / 4));
            slot.stepProgressBps += progressBps;
            while (slot.stepProgressBps >= BPS_ONE && slot.currentStepTicksRemaining > 0) {
                slot.stepProgressBps -= BPS_ONE;
                slot.currentStepTicksRemaining--;
            }

            if (slot.currentStepTicksRemaining <= 0) {
                long maxStepBatches = Math.max(1L, saturatingMultiply(workers, batchMult));
                long candidateBatches = Math.min(slot.remainingBatchesInNode, maxStepBatches);
                boolean isFinalNode = (idx + 1 >= plan.getNodeCount());
                long doneBatches = candidateBatches;

                if (isFinalNode && storage != null) {
                    long remainingTargetOut = Math.max(0L, plan.getTargetAmount() - slot.depositedTargetAmount);
                    if (remainingTargetOut > 0L) {
                        long totalNodeBatches = Math.max(1L, plan.getNodeCraftBatches(idx));
                        long outPerBatch = Math.max(1L, plan.getNodeOutputAmount(idx) / totalNodeBatches);
                        long candidateOut = (candidateBatches >= slot.remainingBatchesInNode)
                                ? remainingTargetOut
                                : Math.min(remainingTargetOut, saturatingMultiply(candidateBatches, outPerBatch));

                        long simAccepted = storage.insertThrottled(plan.getTargetKey(), candidateOut, true);
                        if (simAccepted < candidateOut) {
                            doneBatches = simAccepted / outPerBatch;
                            if (doneBatches <= 0L) {
                                // Storage Drive-BW saturated or drives full this tick: retry next tick with 0 loss/dupe.
                                slot.currentStepTicksRemaining = 1;
                                slot.stepProgressBps = 0;
                                continue;
                            }
                            candidateOut = Math.min(remainingTargetOut, saturatingMultiply(doneBatches, outPerBatch));
                        }

                        long inserted = storage.insertThrottled(plan.getTargetKey(), candidateOut, false);
                        if (inserted <= 0L) {
                            slot.currentStepTicksRemaining = 1;
                            slot.stepProgressBps = 0;
                            continue;
                        }
                        if (inserted < candidateOut) {
                            doneBatches = Math.max(1L, inserted / outPerBatch);
                        }
                        consumeEscrowForRootBatches(slot, doneBatches, slot.remainingBatchesInNode);
                        slot.depositedTargetAmount = saturatingAdd(slot.depositedTargetAmount, inserted);
                    }
                }

                slot.remainingBatchesInNode -= doneBatches;
                changed = true;

                if (slot.remainingBatchesInNode > 0L) {
                    slot.currentStepTicksRemaining = plan.getNodeStepTicks(idx);
                    slot.stepProgressBps = 0;
                } else if (!isFinalNode) {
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

    /**
     * Allocation-free fair-share rebalancing of elastic CPU workers and memory-bound per-worker +
     * order-queue RAM across all active crafting jobs.
     */
    private boolean rebalanceElasticWorkers(ComputePoolState computePool, int batchMult) {
        if (computePool == null) {
            return false;
        }
        final CraftingJobSlot[] arr = this.slots;
        final int n = arr.length;
        final boolean[] eligible = this.scratchElasticEligible;
        final int[] baseW = this.scratchBaseWorkers;
        final int[] desiredW = this.scratchDesiredWorkers;
        final int[] targetW = this.scratchTargetWorkers;
        final long[] perWorkerRam = this.scratchPerWorkerRamMb;
        final long[] grantedOrderRam = this.scratchGrantedOrderRamMb;

        int activeVirtualJobs = 0;
        int pooledCores = Math.max(0, computePool.getFreeHighClockCores() + computePool.getFreeManyCoreCores());
        long pooledBurstRamMb = Math.max(0L, computePool.getFreeRamMb());
        boolean mutated = false;

        // Pass 1: Classify slots, trim non-virtual (EXTERNAL_GATE) slots back to base reservation,
        // and pool all currently allocated virtual cores + burst RAM for fair-share redistribution.
        for (int i = 0; i < n; i++) {
            eligible[i] = false;
            baseW[i] = 0;
            desiredW[i] = 0;
            targetW[i] = 0;
            perWorkerRam[i] = 0L;
            grantedOrderRam[i] = 0L;

            CraftingJobSlot slot = arr[i];
            byte s = slot.status;
            if (s != JobStatus.RUNNING && s != JobStatus.CHUNK_PAUSED) {
                continue;
            }
            CompiledCraftingPlan plan = slot.plan;
            if (plan == null) {
                continue;
            }
            int idx = slot.currentNodeIndex;
            if (idx < 0 || idx >= plan.getNodeCount()) {
                continue;
            }
            byte kind = plan.getNodeKind(idx);
            if (kind == NodeExecutionKind.EXTERNAL_GATE || slot.remainingBatchesInNode <= 0L) {
                // External gate nodes do not run parallel virtual workers: release any burst cores/RAM.
                int keepCores = Math.min(slot.activeWorkers, 1);
                if (slot.activeWorkers > keepCores) {
                    releaseCoresFromSlot(slot, slot.activeWorkers - keepCores, computePool);
                    pooledCores += (slot.activeWorkers - keepCores); // note: already returned to computePool
                    mutated = true;
                }
                if (slot.reservedRamMb > slot.basePlanRamMb) {
                    long releaseRam = slot.reservedRamMb - slot.basePlanRamMb;
                    computePool.releaseActivePlanRam(releaseRam);
                    slot.reservedRamMb = slot.basePlanRamMb;
                    mutated = true;
                }
                continue;
            }

            eligible[i] = true;
            activeVirtualJobs++;
            pooledCores += slot.activeWorkers;
            if (slot.reservedRamMb > slot.basePlanRamMb) {
                pooledBurstRamMb = saturatingAdd(pooledBurstRamMb, slot.reservedRamMb - slot.basePlanRamMb);
            }

            int nodeMin = Math.max(1, plan.getNodeCoresRequired(idx));
            int guaranteedMin = Math.max(1, Math.min(nodeMin, Math.max(1, slot.activeWorkers)));
            long effectiveCycles = ceilDiv(slot.remainingBatchesInNode, batchMult);
            int want = (int) Math.clamp(
                    ceilDiv(effectiveCycles, BATCHES_PER_WORKER),
                    (long) nodeMin,
                    (long) MAX_WORKERS_PER_NODE
            );
            baseW[i] = guaranteedMin;
            desiredW[i] = want;
            perWorkerRam[i] = computePerWorkerRamMb(plan, idx, batchMult);
        }

        if (activeVirtualJobs == 0) {
            return mutated;
        }
        // Re-read exact free pools after any external-gate trim above.
        pooledCores = Math.max(0, computePool.getFreeHighClockCores() + computePool.getFreeManyCoreCores());
        pooledBurstRamMb = Math.max(0L, computePool.getFreeRamMb());
        for (int i = 0; i < n; i++) {
            if (eligible[i]) {
                CraftingJobSlot slot = arr[i];
                pooledCores += slot.activeWorkers;
                if (slot.reservedRamMb > slot.basePlanRamMb) {
                    pooledBurstRamMb = saturatingAdd(pooledBurstRamMb, slot.reservedRamMb - slot.basePlanRamMb);
                }
            }
        }

        // Pass 2: Guarantee each active virtual job its minimum base workers (covered by basePlanRamMb).
        for (int i = 0; i < n; i++) {
            if (!eligible[i]) {
                continue;
            }
            int grantBase = Math.min(baseW[i], pooledCores);
            targetW[i] = grantBase;
            pooledCores -= grantBase;
        }

        // Pass 3: Allocate dynamic order-queue RAM buffers fairly before extra burst worker RAM
        // (capped to at most 50% of pooledBurstRamMb when burst workers are desired so workers aren't starved by buffer).
        long maxOrderPool = pooledBurstRamMb / 2L;
        long perJobOrderCap = Math.max(0L, maxOrderPool / activeVirtualJobs);
        for (int i = 0; i < n; i++) {
            if (!eligible[i]) {
                continue;
            }
            CraftingJobSlot slot = arr[i];
            long wantOrderRam = computeOrderQueueBufferRamMb(
                    slot.plan, slot.currentNodeIndex, slot.remainingBatchesInNode
            );
            long cap = (desiredW[i] > targetW[i]) ? perJobOrderCap : (pooledBurstRamMb / activeVirtualJobs);
            long grantOrder = Math.min(wantOrderRam, Math.min(cap, pooledBurstRamMb));
            grantedOrderRam[i] = grantOrder;
            pooledBurstRamMb -= grantOrder;
        }

        // Pass 4: Water-filling fair-share distribution of remaining cores & RAM across burst-eligible jobs.
        while (pooledCores > 0 && pooledBurstRamMb > 0L) {
            int needyCount = 0;
            for (int i = 0; i < n; i++) {
                if (eligible[i] && targetW[i] < desiredW[i] && pooledBurstRamMb >= perWorkerRam[i]) {
                    needyCount++;
                }
            }
            if (needyCount == 0) {
                break;
            }
            int coreShare = Math.max(1, pooledCores / needyCount);
            long ramShare = pooledBurstRamMb / needyCount;
            boolean grantedAny = false;

            for (int i = 0; i < n; i++) {
                if (!eligible[i] || targetW[i] >= desiredW[i]) {
                    continue;
                }
                long wRam = Math.max(1L, perWorkerRam[i]);
                if (pooledCores <= 0 || pooledBurstRamMb < wRam) {
                    continue;
                }
                int wantExtra = desiredW[i] - targetW[i];
                int byCore = Math.min(wantExtra, Math.min(coreShare, pooledCores));
                long maxByShare = ramShare / wRam;
                int byRam = (maxByShare > 0L)
                        ? (int) Math.min((long) wantExtra, maxByShare)
                        : 1; // pooledBurstRamMb >= wRam verified above
                int grant = Math.min(byCore, Math.min(byRam, (int) Math.min((long) Integer.MAX_VALUE, pooledBurstRamMb / wRam)));
                if (grant > 0) {
                    targetW[i] += grant;
                    pooledCores -= grant;
                    pooledBurstRamMb -= (long) grant * wRam;
                    grantedAny = true;
                }
            }
            if (!grantedAny) {
                break;
            }
        }

        // Pass 5A: Apply SHRINK deltas first so freed cores & RAM return to ComputePoolState before growers allocate.
        for (int i = 0; i < n; i++) {
            if (!eligible[i]) {
                continue;
            }
            CraftingJobSlot slot = arr[i];
            int newW = targetW[i];
            int extraWorkers = Math.max(0, newW - baseW[i]);
            long targetRam = saturatingAdd(
                    slot.basePlanRamMb,
                    saturatingAdd(grantedOrderRam[i], saturatingMultiply(extraWorkers, perWorkerRam[i]))
            );

            if (newW < slot.activeWorkers) {
                releaseCoresFromSlot(slot, slot.activeWorkers - newW, computePool);
                mutated = true;
            }
            if (targetRam < slot.reservedRamMb) {
                computePool.releaseActivePlanRam(slot.reservedRamMb - targetRam);
                slot.reservedRamMb = targetRam;
                mutated = true;
            }
        }

        // Pass 5B: Apply GROW deltas (RAM first, clamping core growth if RAM reservation is tight).
        for (int i = 0; i < n; i++) {
            if (!eligible[i]) {
                continue;
            }
            CraftingJobSlot slot = arr[i];
            int newW = targetW[i];
            int extraWorkers = Math.max(0, newW - baseW[i]);
            long wRam = perWorkerRam[i];
            long targetRam = saturatingAdd(
                    slot.basePlanRamMb,
                    saturatingAdd(grantedOrderRam[i], saturatingMultiply(extraWorkers, wRam))
            );

            if (targetRam > slot.reservedRamMb) {
                long deltaRam = targetRam - slot.reservedRamMb;
                long availRam = Math.max(0L, computePool.getFreeRamMb());
                long tryRam = Math.min(deltaRam, availRam);
                if (tryRam > 0L && computePool.tryReserveActivePlanRam(tryRam)) {
                    slot.reservedRamMb += tryRam;
                    mutated = true;
                }
                // Ensure newW never exceeds the burst RAM actually reserved on this slot.
                if (wRam > 0L) {
                    long burstRamHeld = Math.max(0L, slot.reservedRamMb - slot.basePlanRamMb - grantedOrderRam[i]);
                    int maxExtraByHeldRam = (int) Math.min((long) MAX_WORKERS_PER_NODE, burstRamHeld / wRam);
                    newW = Math.min(newW, baseW[i] + maxExtraByHeldRam);
                }
            }

            if (newW > slot.activeWorkers) {
                int deltaCores = newW - slot.activeWorkers;
                int freeNow = computePool.getFreeHighClockCores() + computePool.getFreeManyCoreCores();
                int toAlloc = Math.min(deltaCores, freeNow);
                if (toAlloc > 0) {
                    long addPacked = computePool.allocateCoresPacked(toAlloc, true);
                    if (addPacked != ComputePoolState.ALLOCATION_FAILED) {
                        slot.allocatedCoresPacked = mergePackedCores(slot.allocatedCoresPacked, addPacked);
                        slot.activeWorkers = ComputePoolState.unpackHighClockCores(slot.allocatedCoresPacked)
                                + ComputePoolState.unpackManyCoreCores(slot.allocatedCoresPacked);
                        mutated = true;
                    }
                }
            }

            int actualExtra = Math.max(0, slot.activeWorkers - baseW[i]);
            long actualTargetRam = saturatingAdd(
                    slot.basePlanRamMb,
                    saturatingAdd(grantedOrderRam[i], saturatingMultiply(actualExtra, wRam))
            );
            if (slot.reservedRamMb > actualTargetRam) {
                computePool.releaseActivePlanRam(slot.reservedRamMb - actualTargetRam);
                slot.reservedRamMb = actualTargetRam;
                mutated = true;
            }
        }

        return mutated;
    }

    private long computeReclaimableBurstRam() {
        long total = 0L;
        final CraftingJobSlot[] arr = this.slots;
        for (int i = 0; i < arr.length; i++) {
            CraftingJobSlot slot = arr[i];
            if ((slot.status == JobStatus.RUNNING || slot.status == JobStatus.CHUNK_PAUSED || slot.status == JobStatus.POWER_PAUSED)
                    && slot.reservedRamMb > slot.basePlanRamMb) {
                total = saturatingAdd(total, slot.reservedRamMb - slot.basePlanRamMb);
            }
        }
        return total;
    }

    private int computeReclaimableBurstCores() {
        int total = 0;
        final CraftingJobSlot[] arr = this.slots;
        for (int i = 0; i < arr.length; i++) {
            CraftingJobSlot slot = arr[i];
            if ((slot.status == JobStatus.RUNNING || slot.status == JobStatus.CHUNK_PAUSED || slot.status == JobStatus.POWER_PAUSED)
                    && slot.plan != null) {
                int idx = Math.clamp(slot.currentNodeIndex, 0, slot.plan.getNodeCount() - 1);
                int minKeep = (slot.plan.getNodeKind(idx) == NodeExecutionKind.EXTERNAL_GATE)
                        ? 1
                        : Math.max(1, slot.plan.getNodeCoresRequired(idx));
                if (slot.activeWorkers > minKeep) {
                    total += (slot.activeWorkers - minKeep);
                }
            }
        }
        return total;
    }

    private void reclaimBurstResources(ComputePoolState computePool, long neededRamMb, int neededCores) {
        long reclaimedRam = 0L;
        int reclaimedCores = 0;
        final CraftingJobSlot[] arr = this.slots;
        for (int i = 0; i < arr.length && (reclaimedRam < neededRamMb || reclaimedCores < neededCores); i++) {
            CraftingJobSlot slot = arr[i];
            if ((slot.status != JobStatus.RUNNING && slot.status != JobStatus.CHUNK_PAUSED && slot.status != JobStatus.POWER_PAUSED)
                    || slot.plan == null) {
                continue;
            }
            int idx = Math.clamp(slot.currentNodeIndex, 0, slot.plan.getNodeCount() - 1);
            int minKeep = (slot.plan.getNodeKind(idx) == NodeExecutionKind.EXTERNAL_GATE)
                    ? 1
                    : Math.max(1, slot.plan.getNodeCoresRequired(idx));

            if (slot.activeWorkers > minKeep) {
                int releaseC = slot.activeWorkers - minKeep;
                releaseCoresFromSlot(slot, releaseC, computePool);
                reclaimedCores += releaseC;
            }
            if (slot.reservedRamMb > slot.basePlanRamMb) {
                long releaseR = slot.reservedRamMb - slot.basePlanRamMb;
                computePool.releaseActivePlanRam(releaseR);
                slot.reservedRamMb = slot.basePlanRamMb;
                reclaimedRam = saturatingAdd(reclaimedRam, releaseR);
            }
        }
    }

    private static void releaseCoresFromSlot(CraftingJobSlot slot, int coresToRelease, ComputePoolState computePool) {
        if (coresToRelease <= 0 || slot.allocatedCoresPacked == 0L) {
            return;
        }
        int curHc = ComputePoolState.unpackHighClockCores(slot.allocatedCoresPacked);
        int curMc = ComputePoolState.unpackManyCoreCores(slot.allocatedCoresPacked);
        // Release many-core first so high-clock cores remain assigned to active workers.
        int relMc = Math.min(curMc, coresToRelease);
        int relHc = Math.min(curHc, coresToRelease - relMc);
        if (relHc > 0 || relMc > 0) {
            computePool.releaseCores(relHc, relMc);
            int remHc = curHc - relHc;
            int remMc = curMc - relMc;
            slot.allocatedCoresPacked = ComputePoolState.packCoreAllocation(remHc, remMc);
            slot.activeWorkers = remHc + remMc;
        }
    }

    private static long mergePackedCores(long packedA, long packedB) {
        int hc = ComputePoolState.unpackHighClockCores(packedA) + ComputePoolState.unpackHighClockCores(packedB);
        int mc = ComputePoolState.unpackManyCoreCores(packedA) + ComputePoolState.unpackManyCoreCores(packedB);
        return ComputePoolState.packCoreAllocation(hc, mc);
    }

    /**
     * Overflow-safe ceiling consumption of raw escrow proportional to completed final-node batches,
     * guaranteeing zero duplication on mid-job cancellation and zero remainder on final batch.
     */
    private static void consumeEscrowForRootBatches(
            CraftingJobSlot slot,
            long completedBatches,
            long remainingRootBatchesBeforeStep
    ) {
        if (completedBatches <= 0L || remainingRootBatchesBeforeStep <= 0L || slot.escrowCount <= 0) {
            return;
        }
        if (completedBatches >= remainingRootBatchesBeforeStep) {
            slot.clearEscrow();
            return;
        }
        final long[] amounts = slot.escrowAmounts;
        final int count = slot.escrowCount;
        for (int i = 0; i < count; i++) {
            long cur = amounts[i];
            if (cur <= 0L) {
                continue;
            }
            long q = cur / remainingRootBatchesBeforeStep;
            long rem = cur % remainingRootBatchesBeforeStep;
            // ceil((cur * completedBatches) / remainingRootBatchesBeforeStep) without 64-bit overflow:
            long term1 = q * completedBatches;
            long term2 = ceilMulDivRemainder(rem, completedBatches, remainingRootBatchesBeforeStep);
            long consumed = Math.min(cur, saturatingAdd(term1, term2));
            amounts[i] = cur - consumed;
        }
    }

    private static long ceilMulDivRemainder(long rem, long b, long r) {
        if (rem <= 0L || b <= 0L) {
            return 0L;
        }
        if (rem <= (Long.MAX_VALUE - (r - 1L)) / b) {
            return (rem * b + (r - 1L)) / r;
        }
        // Fallback for astronomical remainders (> 9e18 / b): double ceiling clamped to b.
        return Math.min(b, (long) Math.ceil(((double) rem * (double) b) / (double) r));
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
                total = saturatingAddInt(total, slot.activeHeatHu);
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
     * virtual steps by {@code activeWorkers * effectiveBatchMultiplier} and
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
        int workers = Math.max(1, slot.activeWorkers);
        long stepThroughput = Math.max(1L, saturatingMultiply(workers, batchMult));
        double rawScale = (computePool != null) ? computePool.getEffectiveComputeScale() : 1.0;
        double scale = rawScale > 0.0 ? rawScale : 1.0;

        long total = 0L;
        if (plan.getNodeKind(idx) == NodeExecutionKind.EXTERNAL_GATE) {
            total = saturatingMultiply(plan.getNodeStepTicks(idx), Math.max(0L, slot.remainingBatchesInNode));
        } else if (slot.remainingBatchesInNode > 0L) {
            long curRoundTicks = Math.max(0L, (long) slot.currentStepTicksRemaining);
            long extraBatches = (slot.remainingBatchesInNode > stepThroughput)
                    ? (slot.remainingBatchesInNode - stepThroughput)
                    : 0L;
            long extraRounds = ceilDiv(extraBatches, stepThroughput);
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
                long effectiveBatches = ceilDiv(batches, stepThroughput);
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
            long remainingToDeposit = Math.max(0L, plan.getTargetAmount() - slot.depositedTargetAmount);
            if (remainingToDeposit > 0L) {
                storage.insert(plan.getTargetKey(), remainingToDeposit, false);
                slot.depositedTargetAmount = plan.getTargetAmount();
            }
        }
        slot.clearEscrow();
        if (computePool != null) {
            computePool.releaseCoresPacked(slot.allocatedCoresPacked);
            computePool.releaseActivePlanRam(slot.reservedRamMb);
        }
        slot.allocatedCoresPacked = 0L;
        slot.activeWorkers = 0;
        slot.basePlanRamMb = 0L;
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

    private static int saturatingAddInt(int a, int b) {
        long sum = (long) a + (long) b;
        if (sum > Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        if (sum < Integer.MIN_VALUE) {
            return Integer.MIN_VALUE;
        }
        return (int) sum;
    }

    private static long saturatingMultiply(long a, long b) {
        if (a <= 0L || b <= 0L) {
            return 0L;
        }
        return (a > Long.MAX_VALUE / b) ? Long.MAX_VALUE : (a * b);
    }
}
