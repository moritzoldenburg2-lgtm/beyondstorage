package de.mts.beyondstorage.core.crafting;

import de.mts.beyondstorage.core.compute.ComputePoolState;
import de.mts.beyondstorage.core.research.ComplexityCalculator;
import de.mts.beyondstorage.core.research.EmulationKernelSpec;
import de.mts.beyondstorage.core.research.ResearchManager;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.storage.StoragePool;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Off-thread hybrid DAG crafting compiler producing flat, immutable {@link CompiledCraftingPlan}s.
 *
 * <p>Resolves diamond dependencies, accounts for existing storage stock and batch surplus,
 * rejects DAG cycles and positive-net-yield dupe cycles, enforces the GPU graph node limit, and
 * falls back automatically from {@link NodeExecutionKind#VIRTUAL_EMULATED} to
 * {@link NodeExecutionKind#EXTERNAL_GATE} when an emulation kernel is unresearched, unloaded, or
 * suspended.
 */
public final class CraftingGraphCompiler {
    private static final byte UNVISITED = 0;
    private static final byte VISITING = 1;
    private static final byte VISITED = 2;
    private static final byte SCRATCH_EXPLORING = 1;
    private static final byte SCRATCH_SAFE = 2;
    private static final int MAX_PRECHECK_DEPTH = 64;

    public CompiledCraftingPlan compile(
            long planId,
            long targetKey,
            long targetAmount,
            RecipeTable recipes,
            StoragePool storage,
            ComputePoolState computePool,
            ResearchManager research
    ) {
        return compile(planId, targetKey, targetAmount, recipes, storage, computePool, research, false);
    }

    public CompiledCraftingPlan compile(
            long planId,
            long targetKey,
            long targetAmount,
            RecipeTable recipes,
            StoragePool storage,
            ComputePoolState computePool,
            ResearchManager research,
            boolean ignoreAvailableStockForPin
    ) {
        Objects.requireNonNull(recipes, "recipes");
        Objects.requireNonNull(computePool, "computePool");
        Objects.requireNonNull(research, "research");

        long recipeVer = recipes.getVersion();
        long researchRev = research.getRevision();

        if (!ResourceKey.isValid(targetKey) || targetAmount <= 0L) {
            return CompiledCraftingPlan.failed(planId, CompileStatus.INVALID_AMOUNT,
                    targetKey, targetAmount, recipeVer, researchRev);
        }
        long maxGraphNodes = computePool.getTotalGpuMaxGraphNodes();
        if (maxGraphNodes <= 0L) {
            return CompiledCraftingPlan.failed(planId, CompileStatus.NO_GPU_AVAILABLE,
                    targetKey, targetAmount, recipeVer, researchRev);
        }
        if (recipes.hasPositiveResourceCycle(research) || recipes.hasPositiveResourceCycle()) {
            return CompiledCraftingPlan.failed(planId, CompileStatus.POSITIVE_DUPE_CYCLE,
                    targetKey, targetAmount, recipeVer, researchRev);
        }
        if (recipes.getRecipeCountForOutput(targetKey) <= 0) {
            return CompiledCraftingPlan.failed(planId, CompileStatus.UNKNOWN_TARGET,
                    targetKey, targetAmount, recipeVer, researchRev);
        }

        ResolveContext ctx = new ResolveContext(
                recipes, storage, research, maxGraphNodes, ignoreAvailableStockForPin
        );
        byte abortStatus = ctx.resolve(targetKey, targetAmount, true);
        if (abortStatus != CompileStatus.OK) {
            return CompiledCraftingPlan.failed(planId, abortStatus,
                    targetKey, targetAmount, recipeVer, researchRev);
        }

        int chosenRootRecipeId = ctx.chosenRecipeIds.getOrDefault(targetKey, 0);
        if (chosenRootRecipeId <= 0) {
            return CompiledCraftingPlan.failed(planId, CompileStatus.UNKNOWN_TARGET,
                    targetKey, targetAmount, recipeVer, researchRev);
        }

        // Topologically sort all active recipe nodes (prerequisites first, root target last).
        List<Integer> orderedRecipeIds = new ArrayList<>(ctx.batchesByRecipeId.size());
        Map<Integer, Byte> topoState = new HashMap<>(ctx.batchesByRecipeId.size() * 2);
        byte topoStatus = topoSort(chosenRootRecipeId, ctx, topoState, orderedRecipeIds);
        if (topoStatus != CompileStatus.OK) {
            return CompiledCraftingPlan.failed(planId, topoStatus,
                    targetKey, targetAmount, recipeVer, researchRev);
        }
        // Append any remaining active recipes (e.g., reachable via different edge ordering).
        for (Integer recipeId : ctx.batchesByRecipeId.keySet()) {
            if (!topoState.containsKey(recipeId)) {
                topoStatus = topoSort(recipeId, ctx, topoState, orderedRecipeIds);
                if (topoStatus != CompileStatus.OK) {
                    return CompiledCraftingPlan.failed(planId, topoStatus,
                            targetKey, targetAmount, recipeVer, researchRev);
                }
            }
        }

        int nodeCount = orderedRecipeIds.size();
        if (nodeCount > maxGraphNodes) {
            return CompiledCraftingPlan.failed(planId, CompileStatus.EXCEEDS_GPU_NODE_LIMIT,
                    targetKey, targetAmount, recipeVer, researchRev);
        }

        int[] nodeRecipeIds = new int[nodeCount];
        byte[] nodeKinds = new byte[nodeCount];
        long[] nodeCraftBatches = new long[nodeCount];
        long[] nodeOutputKeys = new long[nodeCount];
        long[] nodeOutputAmounts = new long[nodeCount];
        int[] nodeCoresRequired = new int[nodeCount];
        int[] nodeStepTicks = new int[nodeCount];
        long[] nodeFeTotalCost = new long[nodeCount];
        int[] nodeHeatHu = new int[nodeCount];
        long[] nodeExternalGateIds = new long[nodeCount];

        int batchMult = Math.max(1, computePool.getEffectiveBatchMultiplier());
        double scale = computePool.getEffectiveComputeScale() > 0.0 ? computePool.getEffectiveComputeScale() : 1.0;

        long totalRamMb = 0L;
        int peakCoresRequired = 0;
        long totalFeCost = 0L;
        long estimatedTotalTicks = 0L;
        int virtualNodeCount = 0;
        int externalNodeCount = 0;

        for (int i = 0; i < nodeCount; i++) {
            int recipeId = orderedRecipeIds.get(i);
            RecipeEntry entry = recipes.getRecipeById(recipeId);
            long batches = ctx.batchesByRecipeId.get(recipeId);

            byte kind;
            int coresReq;
            long fePerBatch;
            long gateId;

            if (entry.getKernelId() == 0 && entry.getExternalGateId() == 0L) {
                kind = NodeExecutionKind.VIRTUAL_SYSTEMIC;
                coresReq = entry.getBaseCores();
                fePerBatch = entry.getBaseFeCost();
                gateId = 0L;
                virtualNodeCount++;
            } else if (entry.getKernelId() > 0 && research.isRecipeVirtualizableNow(entry.getKernelId(), entry.getRecipeId())) {
                kind = NodeExecutionKind.VIRTUAL_EMULATED;
                EmulationKernelSpec kernel = research.getKernelSpec(entry.getKernelId());
                int complexityLevel = (kernel != null) ? kernel.getAbstractComplexityLevel() : 1;
                int coreExponentBps = (kernel != null)
                        ? kernel.cpuCoreExponentBps()
                        : EmulationKernelSpec.DEFAULT_CPU_CORE_EXPONENT_BPS;
                int feMultBps = (kernel != null) ? kernel.getFeMultiplierBps() : 10_000;
                coresReq = ComplexityCalculator.calculateExponentialCpuCores(
                        entry.getBaseCores(), complexityLevel, coreExponentBps
                );
                fePerBatch = ComplexityCalculator.calculateVirtualizedFeCost(entry.getBaseFeCost(), feMultBps);
                gateId = 0L;
                virtualNodeCount++;
            } else {
                kind = NodeExecutionKind.EXTERNAL_GATE;
                coresReq = entry.getBaseCores();
                fePerBatch = entry.getBaseFeCost();
                gateId = entry.getExternalGateId();
                externalNodeCount++;
            }

            long totalNodeFe = saturatingMultiply(fePerBatch, batches);
            long totalNodeOut = saturatingMultiply(entry.getOutputAmount(), batches);
            long nodeDuration;
            if (kind == NodeExecutionKind.EXTERNAL_GATE) {
                nodeDuration = saturatingMultiply(entry.getBaseStepTicks(), batches);
            } else {
                long effectiveBatches = ceilDiv(batches, batchMult);
                long rawTicks = saturatingMultiply(entry.getBaseStepTicks(), effectiveBatches);
                nodeDuration = Math.max(1L, Math.round(rawTicks / scale));
            }

            nodeRecipeIds[i] = recipeId;
            nodeKinds[i] = kind;
            nodeCraftBatches[i] = batches;
            nodeOutputKeys[i] = entry.getOutputKey();
            nodeOutputAmounts[i] = totalNodeOut;
            nodeCoresRequired[i] = coresReq;
            nodeStepTicks[i] = entry.getBaseStepTicks();
            nodeFeTotalCost[i] = totalNodeFe;
            nodeHeatHu[i] = entry.getHeatHuWhileActive();
            nodeExternalGateIds[i] = gateId;

            totalRamMb = saturatingAdd(totalRamMb, entry.getRamMbPerNode());
            if (coresReq > peakCoresRequired) {
                peakCoresRequired = coresReq;
            }
            totalFeCost = saturatingAdd(totalFeCost, totalNodeFe);
            estimatedTotalTicks = saturatingAdd(estimatedTotalTicks, nodeDuration);
        }

        int rawCount = ctx.rawRequired.size();
        long[] rawInputKeys = new long[rawCount];
        long[] rawInputRequired = new long[rawCount];
        long[] rawInputMissing = new long[rawCount];
        boolean hasMissingRaw = false;

        int rawIdx = 0;
        for (Map.Entry<Long, Long> e : ctx.rawRequired.entrySet()) {
            long rawKey = e.getKey();
            long reqAmt = e.getValue();
            long missing = 0L;
            if (!ignoreAvailableStockForPin) {
                long avail = (storage != null) ? storage.getAmount(rawKey) : 0L;
                if (avail < reqAmt) {
                    missing = reqAmt - avail;
                    hasMissingRaw = true;
                }
            }
            rawInputKeys[rawIdx] = rawKey;
            rawInputRequired[rawIdx] = reqAmt;
            rawInputMissing[rawIdx] = missing;
            rawIdx++;
        }

        byte finalStatus;
        if (hasMissingRaw) {
            finalStatus = CompileStatus.MISSING_RAW_MATERIALS;
        } else if (totalRamMb > computePool.getFreeRamMb()) {
            finalStatus = CompileStatus.INSUFFICIENT_RAM;
        } else {
            finalStatus = CompileStatus.OK;
        }

        return new CompiledCraftingPlan(
                planId,
                finalStatus,
                targetKey,
                targetAmount,
                recipeVer,
                researchRev,
                ctx.usesEmulationKernels,
                nodeRecipeIds,
                nodeKinds,
                nodeCraftBatches,
                nodeOutputKeys,
                nodeOutputAmounts,
                nodeCoresRequired,
                nodeStepTicks,
                nodeFeTotalCost,
                nodeHeatHu,
                nodeExternalGateIds,
                rawInputKeys,
                rawInputRequired,
                rawInputMissing,
                totalRamMb,
                peakCoresRequired,
                totalFeCost,
                estimatedTotalTicks,
                virtualNodeCount,
                externalNodeCount
        );
    }

    private static byte topoSort(
            int recipeId,
            ResolveContext ctx,
            Map<Integer, Byte> topoState,
            List<Integer> outOrder
    ) {
        Byte existing = topoState.get(recipeId);
        if (existing != null) {
            if (existing == VISITING) {
                return CompileStatus.CYCLE_DETECTED;
            }
            return CompileStatus.OK;
        }
        topoState.put(recipeId, VISITING);

        RecipeEntry entry = ctx.recipes.getRecipeById(recipeId);
        if (entry != null) {
            long[] inKeys = entry.rawInputKeys();
            for (int i = 0; i < inKeys.length; i++) {
                int subRecipeId = ctx.chosenRecipeIds.getOrDefault(inKeys[i], 0);
                if (subRecipeId > 0 && ctx.batchesByRecipeId.containsKey(subRecipeId)) {
                    byte st = topoSort(subRecipeId, ctx, topoState, outOrder);
                    if (st != CompileStatus.OK) {
                        return st;
                    }
                }
            }
        }

        topoState.put(recipeId, VISITED);
        outOrder.add(recipeId);
        return CompileStatus.OK;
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

    private static final class ResolveContext {
        RecipeTable recipes;
        StoragePool storage;
        ResearchManager research;
        long maxGraphNodes;
        boolean ignoreStock;

        final Map<Long, Byte> visitState = new HashMap<>();
        final Map<Long, Long> virtualStock = new HashMap<>();
        final Map<Long, Long> craftSurplus = new HashMap<>();
        final Map<Long, Long> rawRequired = new LinkedHashMap<>();
        final Map<Integer, Long> batchesByRecipeId = new LinkedHashMap<>();
        final LongIntHashMap chosenRecipeIds = new LongIntHashMap(256);
        final LongByteHashMap scratchSeen = new LongByteHashMap(256);
        long[] bfsStack = new long[256];
        boolean usesEmulationKernels;
        boolean lastBranchUsedStock;

        ResolveContext(
                RecipeTable recipes,
                StoragePool storage,
                ResearchManager research,
                long maxGraphNodes,
                boolean ignoreStock
        ) {
            reset(recipes, storage, research, maxGraphNodes, ignoreStock);
        }

        void reset(
                RecipeTable recipes,
                StoragePool storage,
                ResearchManager research,
                long maxGraphNodes,
                boolean ignoreStock
        ) {
            this.recipes = recipes;
            this.storage = storage;
            this.research = research;
            this.maxGraphNodes = maxGraphNodes;
            this.ignoreStock = ignoreStock;
            this.visitState.clear();
            this.virtualStock.clear();
            this.craftSurplus.clear();
            this.rawRequired.clear();
            this.batchesByRecipeId.clear();
            this.chosenRecipeIds.clear();
            this.scratchSeen.clear();
            this.usesEmulationKernels = false;
            this.lastBranchUsedStock = false;
        }

        byte resolve(long key, long neededAmount, boolean isRoot) {
            long remaining = neededAmount;
            if (!isRoot) {
                long surplus = this.craftSurplus.getOrDefault(key, 0L);
                if (surplus > 0L) {
                    long usedSurplus = Math.min(remaining, surplus);
                    remaining -= usedSurplus;
                    this.craftSurplus.put(key, surplus - usedSurplus);
                    if (remaining == 0L) {
                        return CompileStatus.OK;
                    }
                }
                if (!this.ignoreStock) {
                    long avail = getVirtualStock(key);
                    if (avail > 0L) {
                        long usedStock = Math.min(remaining, avail);
                        remaining -= usedStock;
                        this.virtualStock.put(key, avail - usedStock);
                        addRawRequired(key, usedStock);
                        if (remaining == 0L) {
                            return CompileStatus.OK;
                        }
                    }
                }
            }

            int candCount = this.recipes.getRecipeCountForOutput(key);
            if (candCount <= 0) {
                if (isRoot) {
                    return CompileStatus.UNKNOWN_TARGET;
                }
                addRawRequired(key, remaining);
                return CompileStatus.OK;
            }

            byte state = this.visitState.getOrDefault(key, UNVISITED);
            if (state == VISITING) {
                if (isRoot) {
                    return CompileStatus.CYCLE_DETECTED;
                }
                addRawRequired(key, remaining);
                return CompileStatus.OK;
            }

            boolean sawVisitingCycle = false;
            boolean sawNoExternalGate = false;
            RecipeEntry chosen = null;

            // Keep diamond nodes consistent by preferring the recipe already chosen for this key.
            int priorRecipeId = this.chosenRecipeIds.getOrDefault(key, 0);
            if (priorRecipeId > 0) {
                RecipeEntry prior = this.recipes.getRecipeById(priorRecipeId);
                if (prior != null && prior.getOutputKey() == key) {
                    long batches = ceilDiv(remaining, prior.getOutputAmount());
                    if (hasDirectVisitingInput(prior, key) || isCandidateCyclic(prior, key, batches)) {
                        sawVisitingCycle = true;
                    } else if (prior.getKernelId() > 0
                            && !this.research.isRecipeVirtualizableNow(prior.getKernelId(), prior.getRecipeId())
                            && prior.getExternalGateId() <= 0L) {
                        sawNoExternalGate = true;
                    } else {
                        chosen = prior;
                    }
                }
            }

            if (chosen == null) {
                for (int c = 0; c < candCount; c++) {
                    int candId = this.recipes.getRecipeIdForOutputAt(key, c);
                    if (candId == priorRecipeId) {
                        continue;
                    }
                    RecipeEntry cand = this.recipes.getRecipeById(candId);
                    if (cand == null) {
                        continue;
                    }
                    long batches = ceilDiv(remaining, cand.getOutputAmount());
                    if (hasDirectVisitingInput(cand, key) || isCandidateCyclic(cand, key, batches)) {
                        sawVisitingCycle = true;
                        continue;
                    }
                    if (cand.getKernelId() > 0
                            && !this.research.isRecipeVirtualizableNow(cand.getKernelId(), cand.getRecipeId())
                            && cand.getExternalGateId() <= 0L) {
                        sawNoExternalGate = true;
                        continue;
                    }
                    chosen = cand;
                    break;
                }
            }

            if (chosen == null) {
                if (sawNoExternalGate && !sawVisitingCycle) {
                    return CompileStatus.NO_EXTERNAL_GATE;
                }
                if (isRoot) {
                    return CompileStatus.CYCLE_DETECTED;
                }
                addRawRequired(key, remaining);
                return CompileStatus.OK;
            }

            if (chosen.getKernelId() > 0) {
                this.usesEmulationKernels = true;
            }

            int recipeId = chosen.getRecipeId();
            if (!this.batchesByRecipeId.containsKey(recipeId)
                    && this.batchesByRecipeId.size() + 1L > this.maxGraphNodes) {
                return CompileStatus.EXCEEDS_GPU_NODE_LIMIT;
            }

            this.chosenRecipeIds.put(key, recipeId);

            long batches = ceilDiv(remaining, chosen.getOutputAmount());
            long prevBatches = this.batchesByRecipeId.getOrDefault(recipeId, 0L);
            this.batchesByRecipeId.put(recipeId, saturatingAdd(prevBatches, batches));

            long produced = saturatingMultiply(batches, chosen.getOutputAmount());
            long extraSurplus = (produced > remaining) ? (produced - remaining) : 0L;
            if (extraSurplus > 0L) {
                long prevSurplus = this.craftSurplus.getOrDefault(key, 0L);
                this.craftSurplus.put(key, saturatingAdd(prevSurplus, extraSurplus));
            }

            this.visitState.put(key, VISITING);
            long[] inKeys = chosen.rawInputKeys();
            long[] inAmounts = chosen.rawInputAmounts();
            for (int i = 0; i < inKeys.length; i++) {
                long childNeed = saturatingMultiply(batches, inAmounts[i]);
                byte status = resolve(inKeys[i], childNeed, false);
                if (status != CompileStatus.OK) {
                    this.visitState.put(key, VISITED);
                    return status;
                }
            }
            this.visitState.put(key, VISITED);
            return CompileStatus.OK;
        }

        private boolean hasDirectVisitingInput(RecipeEntry candidate, long rootKey) {
            long[] inKeys = candidate.rawInputKeys();
            for (int i = 0; i < inKeys.length; i++) {
                long inKey = inKeys[i];
                if (inKey == rootKey || this.visitState.getOrDefault(inKey, UNVISITED) == VISITING) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Two-phase zero-allocation cycle pre-check:
         * 1. O(V+E) BFS over pre-allocated {@code bfsStack} / {@code scratchSeen} to detect whether
         *    any path from {@code candidate} can even reach {@code rootKey} or a {@code VISITING}
         *    ancestor. Returns {@code false} immediately for all acyclic sub-graphs.
         * 2. Only if reachable, runs an exact alternate-recipe-aware check so reversible rings do
         *    not reject valid branches when another acyclic recipe exists for an intermediate key.
         */
        private boolean isCandidateCyclic(RecipeEntry candidate, long rootKey, long batches) {
            if (!canReachVisitingBfs(candidate, rootKey, batches)) {
                return false;
            }
            this.scratchSeen.clear();
            long[] inKeys = candidate.rawInputKeys();
            long[] inAmounts = candidate.rawInputAmounts();
            for (int i = 0; i < inKeys.length; i++) {
                long childNeed = saturatingMultiply(batches, inAmounts[i]);
                if (keyForcedCyclic(inKeys[i], rootKey, childNeed, 0)) {
                    return true;
                }
            }
            return false;
        }

        private boolean canReachVisitingBfs(RecipeEntry candidate, long rootKey, long batches) {
            this.scratchSeen.clear();
            int sp = 0;
            long[] inKeys = candidate.rawInputKeys();
            long[] inAmounts = candidate.rawInputAmounts();
            for (int i = 0; i < inKeys.length; i++) {
                long inKey = inKeys[i];
                if (inKey == rootKey || this.visitState.getOrDefault(inKey, UNVISITED) == VISITING) {
                    return true;
                }
                if (!this.ignoreStock) {
                    long childNeed = saturatingMultiply(batches, inAmounts[i]);
                    if (getAvailableStockOrSurplus(inKey) >= childNeed) {
                        continue;
                    }
                }
                if (this.recipes.getRecipeCountForOutput(inKey) <= 0) {
                    continue;
                }
                if (this.scratchSeen.getOrDefault(inKey, UNVISITED) == UNVISITED) {
                    this.scratchSeen.put(inKey, SCRATCH_EXPLORING);
                    sp = pushBfs(sp, inKey);
                }
            }

            while (sp > 0) {
                long cur = this.bfsStack[--sp];
                int candCount = this.recipes.getRecipeCountForOutput(cur);
                for (int c = 0; c < candCount; c++) {
                    RecipeEntry r = this.recipes.getRecipeById(this.recipes.getRecipeIdForOutputAt(cur, c));
                    if (r == null) {
                        continue;
                    }
                    long[] subKeys = r.rawInputKeys();
                    for (int i = 0; i < subKeys.length; i++) {
                        long subKey = subKeys[i];
                        if (subKey == rootKey || this.visitState.getOrDefault(subKey, UNVISITED) == VISITING) {
                            return true;
                        }
                        if (this.recipes.getRecipeCountForOutput(subKey) <= 0) {
                            continue;
                        }
                        if (this.scratchSeen.getOrDefault(subKey, UNVISITED) == UNVISITED) {
                            this.scratchSeen.put(subKey, SCRATCH_EXPLORING);
                            sp = pushBfs(sp, subKey);
                        }
                    }
                }
            }
            return false;
        }

        private boolean keyForcedCyclic(long key, long rootKey, long needed, int depth) {
            if (key == rootKey || this.visitState.getOrDefault(key, UNVISITED) == VISITING) {
                this.lastBranchUsedStock = false;
                return true;
            }
            if (depth >= MAX_PRECHECK_DEPTH) {
                this.lastBranchUsedStock = true;
                return false;
            }
            byte mark = this.scratchSeen.getOrDefault(key, UNVISITED);
            if (mark == SCRATCH_SAFE) {
                this.lastBranchUsedStock = false;
                return false;
            }
            if (mark == SCRATCH_EXPLORING) {
                // Internal sub-cycle not hitting rootKey or an outer VISITING ancestor;
                // handled cleanly when resolve() recurses on that sub-key with isRoot = false.
                this.lastBranchUsedStock = true;
                return false;
            }
            if (!this.ignoreStock && getAvailableStockOrSurplus(key) >= needed) {
                this.lastBranchUsedStock = true;
                return false;
            }
            int candCount = this.recipes.getRecipeCountForOutput(key);
            if (candCount <= 0) {
                this.lastBranchUsedStock = false;
                return false;
            }

            this.scratchSeen.put(key, SCRATCH_EXPLORING);
            boolean foundAcyclic = false;
            boolean acyclicWithoutStock = false;
            for (int c = 0; c < candCount; c++) {
                RecipeEntry r = this.recipes.getRecipeById(this.recipes.getRecipeIdForOutputAt(key, c));
                if (r == null) {
                    continue;
                }
                long batches = ceilDiv(needed, r.getOutputAmount());
                long[] subKeys = r.rawInputKeys();
                long[] subAmounts = r.rawInputAmounts();
                boolean candCyclic = false;
                boolean candUsedStock = false;
                for (int i = 0; i < subKeys.length; i++) {
                    long subNeed = saturatingMultiply(batches, subAmounts[i]);
                    if (keyForcedCyclic(subKeys[i], rootKey, subNeed, depth + 1)) {
                        candCyclic = true;
                        break;
                    }
                    if (this.lastBranchUsedStock) {
                        candUsedStock = true;
                    }
                }
                if (!candCyclic) {
                    foundAcyclic = true;
                    if (!candUsedStock) {
                        acyclicWithoutStock = true;
                        break;
                    }
                }
            }

            if (acyclicWithoutStock) {
                this.scratchSeen.put(key, SCRATCH_SAFE);
                this.lastBranchUsedStock = false;
            } else {
                this.scratchSeen.put(key, UNVISITED);
                this.lastBranchUsedStock = foundAcyclic;
            }
            return !foundAcyclic;
        }

        private int pushBfs(int sp, long key) {
            if (sp >= this.bfsStack.length) {
                this.bfsStack = Arrays.copyOf(this.bfsStack, this.bfsStack.length << 1);
            }
            this.bfsStack[sp] = key;
            return sp + 1;
        }

        private long getAvailableStockOrSurplus(long key) {
            long surplus = this.craftSurplus.getOrDefault(key, 0L);
            long avail = getVirtualStock(key);
            return saturatingAdd(surplus, avail);
        }

        private long getVirtualStock(long key) {
            Long cached = this.virtualStock.get(key);
            if (cached != null) {
                return cached;
            }
            long avail = (this.storage != null) ? this.storage.getAmount(key) : 0L;
            this.virtualStock.put(key, avail);
            return avail;
        }

        private void addRawRequired(long key, long amount) {
            if (amount <= 0L) {
                return;
            }
            long prev = this.rawRequired.getOrDefault(key, 0L);
            this.rawRequired.put(key, saturatingAdd(prev, amount));
        }
    }

    private static final class LongIntHashMap {
        private static final double LOAD_FACTOR = 0.65;

        private long[] keys;
        private int[] values;
        private int mask;
        private int maxFill;
        private int size;

        LongIntHashMap(int initialCapacity) {
            int tableSize = tableSizeFor(initialCapacity);
            this.keys = new long[tableSize];
            this.values = new int[tableSize];
            this.mask = tableSize - 1;
            this.maxFill = Math.max(1, (int) (tableSize * LOAD_FACTOR));
        }

        void clear() {
            if (this.size == 0) {
                return;
            }
            Arrays.fill(this.keys, ResourceKey.EMPTY);
            Arrays.fill(this.values, 0);
            this.size = 0;
        }

        int getOrDefault(long key, int defaultValue) {
            if (this.size == 0 || key == ResourceKey.EMPTY) {
                return defaultValue;
            }
            final long[] k = this.keys;
            final int m = this.mask;
            int slot = mixLong(key) & m;
            while (true) {
                long existing = k[slot];
                if (existing == key) {
                    return this.values[slot];
                }
                if (existing == ResourceKey.EMPTY) {
                    return defaultValue;
                }
                slot = (slot + 1) & m;
            }
        }

        void put(long key, int value) {
            if (this.size + 1 > this.maxFill) {
                rehash(this.keys.length << 1);
            }
            final long[] k = this.keys;
            final int m = this.mask;
            int slot = mixLong(key) & m;
            while (true) {
                long existing = k[slot];
                if (existing == key) {
                    this.values[slot] = value;
                    return;
                }
                if (existing == ResourceKey.EMPTY) {
                    k[slot] = key;
                    this.values[slot] = value;
                    this.size++;
                    return;
                }
                slot = (slot + 1) & m;
            }
        }

        private void rehash(int newSize) {
            long[] oldKeys = this.keys;
            int[] oldVals = this.values;
            long[] newKeys = new long[newSize];
            int[] newVals = new int[newSize];
            int newMask = newSize - 1;
            for (int i = 0; i < oldKeys.length; i++) {
                long key = oldKeys[i];
                if (key != ResourceKey.EMPTY) {
                    int slot = mixLong(key) & newMask;
                    while (newKeys[slot] != ResourceKey.EMPTY) {
                        slot = (slot + 1) & newMask;
                    }
                    newKeys[slot] = key;
                    newVals[slot] = oldVals[i];
                }
            }
            this.keys = newKeys;
            this.values = newVals;
            this.mask = newMask;
            this.maxFill = Math.max(1, (int) (newSize * LOAD_FACTOR));
        }
    }

    private static final class LongByteHashMap {
        private static final double LOAD_FACTOR = 0.65;

        private long[] keys;
        private byte[] values;
        private int mask;
        private int maxFill;
        private int size;

        LongByteHashMap(int initialCapacity) {
            int tableSize = tableSizeFor(initialCapacity);
            this.keys = new long[tableSize];
            this.values = new byte[tableSize];
            this.mask = tableSize - 1;
            this.maxFill = Math.max(1, (int) (tableSize * LOAD_FACTOR));
        }

        void clear() {
            if (this.size == 0) {
                return;
            }
            Arrays.fill(this.keys, ResourceKey.EMPTY);
            Arrays.fill(this.values, (byte) 0);
            this.size = 0;
        }

        byte getOrDefault(long key, byte defaultValue) {
            if (this.size == 0 || key == ResourceKey.EMPTY) {
                return defaultValue;
            }
            final long[] k = this.keys;
            final int m = this.mask;
            int slot = mixLong(key) & m;
            while (true) {
                long existing = k[slot];
                if (existing == key) {
                    return this.values[slot];
                }
                if (existing == ResourceKey.EMPTY) {
                    return defaultValue;
                }
                slot = (slot + 1) & m;
            }
        }

        void put(long key, byte value) {
            if (this.size + 1 > this.maxFill) {
                rehash(this.keys.length << 1);
            }
            final long[] k = this.keys;
            final int m = this.mask;
            int slot = mixLong(key) & m;
            while (true) {
                long existing = k[slot];
                if (existing == key) {
                    this.values[slot] = value;
                    return;
                }
                if (existing == ResourceKey.EMPTY) {
                    k[slot] = key;
                    this.values[slot] = value;
                    this.size++;
                    return;
                }
                slot = (slot + 1) & m;
            }
        }

        private void rehash(int newSize) {
            long[] oldKeys = this.keys;
            byte[] oldVals = this.values;
            long[] newKeys = new long[newSize];
            byte[] newVals = new byte[newSize];
            int newMask = newSize - 1;
            for (int i = 0; i < oldKeys.length; i++) {
                long key = oldKeys[i];
                if (key != ResourceKey.EMPTY) {
                    int slot = mixLong(key) & newMask;
                    while (newKeys[slot] != ResourceKey.EMPTY) {
                        slot = (slot + 1) & newMask;
                    }
                    newKeys[slot] = key;
                    newVals[slot] = oldVals[i];
                }
            }
            this.keys = newKeys;
            this.values = newVals;
            this.mask = newMask;
            this.maxFill = Math.max(1, (int) (newSize * LOAD_FACTOR));
        }
    }

    private static int mixLong(long key) {
        long h = key * 0x9E3779B97F4A7C15L;
        h ^= (h >>> 32);
        h ^= (h >>> 16);
        return (int) h;
    }

    private static int tableSizeFor(int requested) {
        int highest = Integer.highestOneBit(Math.max(1, requested - 1));
        return Math.max(16, highest << 1);
    }
}
