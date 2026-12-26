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

        List<Long> resolvedInputs = ctx.resolvedInputKeysByRecipeId.get(recipeId);
        if (resolvedInputs != null) {
            for (int i = 0, n = resolvedInputs.size(); i < n; i++) {
                int subRecipeId = ctx.chosenRecipeIds.getOrDefault(resolvedInputs.get(i), 0);
                if (subRecipeId > 0 && ctx.batchesByRecipeId.containsKey(subRecipeId)) {
                    byte st = topoSort(subRecipeId, ctx, topoState, outOrder);
                    if (st != CompileStatus.OK) {
                        return st;
                    }
                }
            }
        } else {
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
        private static final int MAX_CRAFTABLE_LOOKAHEAD_DEPTH = 16;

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
        final Map<Integer, List<Long>> resolvedInputKeysByRecipeId = new HashMap<>();
        final LongIntHashMap chosenRecipeIds = new LongIntHashMap(256);
        final LongByteHashMap scratchSeen = new LongByteHashMap(256);
        long[] bfsStack = new long[256];
        long[] lookaheadVisiting = new long[MAX_CRAFTABLE_LOOKAHEAD_DEPTH + 4];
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
            this.resolvedInputKeysByRecipeId.clear();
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
                    } else if (!isRecipeUsable(prior)) {
                        sawNoExternalGate = true;
                    } else {
                        chosen = prior;
                    }
                }
            }

            if (chosen == null) {
                RecipeEntry firstUsableFallback = null;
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
                    if (!isRecipeUsable(cand)) {
                        sawNoExternalGate = true;
                        continue;
                    }
                    if (firstUsableFallback == null) {
                        firstUsableFallback = cand;
                    }
                    if (this.ignoreStock || candCount == 1) {
                        chosen = cand;
                        break;
                    }
                    this.lookaheadVisiting[0] = key;
                    int score = evaluateRecipeFulfillment(cand, batches, 1);
                    if (score == 2) {
                        chosen = cand;
                        break;
                    }
                }
                if (chosen == null) {
                    chosen = firstUsableFallback;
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
            List<Long> depList = this.resolvedInputKeysByRecipeId.computeIfAbsent(
                    recipeId, k -> new ArrayList<>(inKeys.length)
            );
            for (int i = 0; i < inKeys.length; i++) {
                long childNeed = saturatingMultiply(batches, inAmounts[i]);
                long resolvedInKey = selectConcreteInputAlternative(chosen, i, childNeed, key);
                if (!depList.contains(resolvedInKey)) {
                    depList.add(resolvedInKey);
                }
                byte status = resolve(resolvedInKey, childNeed, false);
                if (status != CompileStatus.OK) {
                    this.visitState.put(key, VISITED);
                    return status;
                }
            }
            this.visitState.put(key, VISITED);
            return CompileStatus.OK;
        }

        private boolean isRecipeUsable(RecipeEntry entry) {
            if (entry.getKernelId() <= 0) {
                return true;
            }
            return this.research.isRecipeVirtualizableNow(entry.getKernelId(), entry.getRecipeId())
                    || entry.getExternalGateId() > 0L;
        }

        /**
         * Deterministically picks the best concrete {@link ResourceKey} for input {@code inputIndex}
         * of {@code recipe} requiring {@code needed} units:
         * <ol>
         *   <li><b>Full direct stock/surplus priority:</b> first non-visiting alternative with
         *       {@code available >= needed}, preferring an already-chosen active DAG recipe key on
         *       ties, or highest available stock. Wait: first covering alternative with highest
         *       available stock (tie-broken by alternative order).</li>
         *   <li><b>Craftability priority (lookahead):</b> first non-visiting alternative whose
         *       remaining deficit is fully craftable from available stock in {@link RecipeTable},
         *       followed by any non-visiting alternative with at least 1 batch / partial craftable
         *       material available.</li>
         *   <li><b>Partial stock priority:</b> alternative with highest {@code available > 0}.</li>
         *   <li><b>Fallback:</b> primary {@code recipe.getInputKeyAt(inputIndex)} (or first
         *       non-visiting alternative if primary is currently {@code VISITING}).</li>
         * </ol>
         */
        private long selectConcreteInputAlternative(
                RecipeEntry recipe,
                int inputIndex,
                long needed,
                long parentOutputKey
        ) {
            int altCount = recipe.getInputAlternativeCount(inputIndex);
            if (altCount <= 1) {
                return recipe.getInputAlternativeKey(inputIndex, 0);
            }
            if (this.ignoreStock) {
                long primary = recipe.getInputKeyAt(inputIndex);
                if (!isKeyVisiting(primary, parentOutputKey)) {
                    return primary;
                }
                for (int a = 0; a < altCount; a++) {
                    long altKey = recipe.getInputAlternativeKey(inputIndex, a);
                    if (!isKeyVisiting(altKey, parentOutputKey)) {
                        return altKey;
                    }
                }
                return primary;
            }

            // Pass 0: If an alternative is already produced by an active node in this DAG AND has surplus
            // or full craftability, check all alternatives fairly.
            // Pass 1: Direct stock/surplus covers needed completely (avail >= needed).
            long bestFullStockKey = ResourceKey.EMPTY;
            long bestFullStockAvail = -1L;
            long bestPartialStockKey = ResourceKey.EMPTY;
            long bestPartialStockAvail = 0L;
            long firstNonVisitingKey = ResourceKey.EMPTY;

            for (int a = 0; a < altCount; a++) {
                long altKey = recipe.getInputAlternativeKey(inputIndex, a);
                if (isKeyVisiting(altKey, parentOutputKey)) {
                    continue;
                }
                if (firstNonVisitingKey == ResourceKey.EMPTY) {
                    firstNonVisitingKey = altKey;
                }
                long avail = getAvailableStockOrSurplus(altKey);
                if (avail >= needed) {
                    if (avail > bestFullStockAvail) {
                        bestFullStockAvail = avail;
                        bestFullStockKey = altKey;
                    }
                } else if (avail > bestPartialStockAvail) {
                    bestPartialStockAvail = avail;
                    bestPartialStockKey = altKey;
                }
            }

            if (bestFullStockKey != ResourceKey.EMPTY) {
                return bestFullStockKey;
            }

            // Pass 2: Craftability priority (1-hop & multi-hop cycle-safe lookahead against available stock).
            long bestFullCraftKey = ResourceKey.EMPTY;
            long bestPartialCraftKey = ResourceKey.EMPTY;
            this.lookaheadVisiting[0] = parentOutputKey;

            for (int a = 0; a < altCount; a++) {
                long altKey = recipe.getInputAlternativeKey(inputIndex, a);
                if (isKeyVisiting(altKey, parentOutputKey)) {
                    continue;
                }
                long avail = getAvailableStockOrSurplus(altKey);
                long deficit = (needed > avail) ? (needed - avail) : 0L;
                int score = evaluateKeyCraftability(altKey, Math.max(1L, deficit), 1);
                if (score == 2) {
                    // Prefer an alternative that is already chosen in the DAG if multiple are fully craftable.
                    if (this.chosenRecipeIds.getOrDefault(altKey, 0) > 0) {
                        return altKey;
                    }
                    if (bestFullCraftKey == ResourceKey.EMPTY) {
                        bestFullCraftKey = altKey;
                    }
                } else if (score == 1 && bestPartialCraftKey == ResourceKey.EMPTY) {
                    bestPartialCraftKey = altKey;
                }
            }

            if (bestFullCraftKey != ResourceKey.EMPTY) {
                return bestFullCraftKey;
            }
            if (bestPartialCraftKey != ResourceKey.EMPTY) {
                return bestPartialCraftKey;
            }
            if (bestPartialStockKey != ResourceKey.EMPTY) {
                return bestPartialStockKey;
            }
            long primary = recipe.getInputKeyAt(inputIndex);
            if (!isKeyVisiting(primary, parentOutputKey)) {
                return primary;
            }
            return (firstNonVisitingKey != ResourceKey.EMPTY) ? firstNonVisitingKey : primary;
        }

        /**
         * Allocation-free recursive craftability lookahead returning:
         * <ul>
         *   <li>{@code 2} if {@code needed} units of {@code key} can be satisfied from current
         *       virtual stock/surplus and/or usable non-cyclic recipes whose inputs have sufficient stock.</li>
         *   <li>{@code 1} if {@code key} has a usable non-cyclic recipe whose inputs have at least
         *       partial stock ({@code > 0}) or partial craftability.</li>
         *   <li>{@code 0} otherwise.</li>
         * </ul>
         */
        private int evaluateKeyCraftability(long key, long needed, int lookaheadDepth) {
            if (lookaheadDepth >= MAX_CRAFTABLE_LOOKAHEAD_DEPTH) {
                return 0;
            }
            if (isLookaheadVisiting(key, lookaheadDepth)) {
                return 0;
            }
            int candCount = this.recipes.getRecipeCountForOutput(key);
            if (candCount <= 0) {
                return 0;
            }

            ensureLookaheadCapacity(lookaheadDepth + 1);
            this.lookaheadVisiting[lookaheadDepth] = key;

            int bestScore = 0;
            for (int c = 0; c < candCount; c++) {
                RecipeEntry cand = this.recipes.getRecipeById(this.recipes.getRecipeIdForOutputAt(key, c));
                if (cand == null || !isRecipeUsable(cand)) {
                    continue;
                }
                long batches = ceilDiv(needed, cand.getOutputAmount());
                int score = evaluateRecipeFulfillment(cand, batches, lookaheadDepth + 1);
                if (score == 2) {
                    return 2;
                }
                if (score > bestScore) {
                    bestScore = score;
                }
            }
            return bestScore;
        }

        private int evaluateRecipeFulfillment(RecipeEntry cand, long batches, int lookaheadDepth) {
            int inCount = cand.getInputCount();
            long[] inAmounts = cand.rawInputAmounts();
            boolean allFull = true;
            for (int i = 0; i < inCount; i++) {
                long inNeed = saturatingMultiply(batches, inAmounts[i]);
                int altCount = cand.getInputAlternativeCount(i);
                int bestInputScore = 0;
                for (int a = 0; a < altCount; a++) {
                    long altKey = cand.getInputAlternativeKey(i, a);
                    if (isLookaheadVisiting(altKey, lookaheadDepth)) {
                        continue;
                    }
                    long avail = getAvailableStockOrSurplus(altKey);
                    if (avail >= inNeed) {
                        bestInputScore = 2;
                        break;
                    }
                    long deficit = inNeed - avail;
                    int subScore = evaluateKeyCraftability(altKey, deficit, lookaheadDepth);
                    if (subScore == 2) {
                        bestInputScore = 2;
                        break;
                    }
                    if (avail > 0L || subScore == 1) {
                        bestInputScore = 1;
                    }
                }
                if (bestInputScore == 0) {
                    return 0;
                }
                if (bestInputScore < 2) {
                    allFull = false;
                }
            }
            return allFull ? 2 : 1;
        }

        private boolean isKeyVisiting(long key, long parentOutputKey) {
            return key == parentOutputKey || this.visitState.getOrDefault(key, UNVISITED) == VISITING;
        }

        private boolean isLookaheadVisiting(long key, int lookaheadDepth) {
            if (this.visitState.getOrDefault(key, UNVISITED) == VISITING) {
                return true;
            }
            for (int i = 0; i < lookaheadDepth; i++) {
                if (this.lookaheadVisiting[i] == key) {
                    return true;
                }
            }
            return false;
        }

        private void ensureLookaheadCapacity(int required) {
            if (required > this.lookaheadVisiting.length) {
                this.lookaheadVisiting = Arrays.copyOf(this.lookaheadVisiting, required << 1);
            }
        }

        private boolean hasDirectVisitingInput(RecipeEntry candidate, long rootKey) {
            int inCount = candidate.getInputCount();
            for (int i = 0; i < inCount; i++) {
                int altCount = candidate.getInputAlternativeCount(i);
                boolean hasNonVisitingAlt = false;
                for (int a = 0; a < altCount; a++) {
                    long altKey = candidate.getInputAlternativeKey(i, a);
                    if (altKey != rootKey && this.visitState.getOrDefault(altKey, UNVISITED) != VISITING) {
                        hasNonVisitingAlt = true;
                        break;
                    }
                }
                if (!hasNonVisitingAlt) {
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
         * 2. Only if reachable, runs an exact alternate-recipe-aware and tag-alternative-aware check
         *    so reversible rings do not reject valid branches when another acyclic recipe or tag
         *    alternative exists for an intermediate input.
         */
        private boolean isCandidateCyclic(RecipeEntry candidate, long rootKey, long batches) {
            if (!canReachVisitingBfs(candidate, rootKey, batches)) {
                return false;
            }
            this.scratchSeen.clear();
            int inCount = candidate.getInputCount();
            long[] inAmounts = candidate.rawInputAmounts();
            for (int i = 0; i < inCount; i++) {
                long childNeed = saturatingMultiply(batches, inAmounts[i]);
                if (inputSlotForcedCyclic(candidate, i, rootKey, childNeed, 0)) {
                    return true;
                }
            }
            return false;
        }

        private boolean inputSlotForcedCyclic(
                RecipeEntry entry,
                int inputIndex,
                long rootKey,
                long childNeed,
                int depth
        ) {
            int altCount = entry.getInputAlternativeCount(inputIndex);
            if (altCount <= 1) {
                return keyForcedCyclic(entry.getInputAlternativeKey(inputIndex, 0), rootKey, childNeed, depth);
            }
            boolean anyAcyclic = false;
            boolean anyUsedStock = true;
            for (int a = 0; a < altCount; a++) {
                long altKey = entry.getInputAlternativeKey(inputIndex, a);
                if (!keyForcedCyclic(altKey, rootKey, childNeed, depth)) {
                    anyAcyclic = true;
                    if (!this.lastBranchUsedStock) {
                        anyUsedStock = false;
                        break;
                    }
                }
            }
            if (!anyAcyclic) {
                return true;
            }
            this.lastBranchUsedStock = anyUsedStock;
            return false;
        }

        private boolean canReachVisitingBfs(RecipeEntry candidate, long rootKey, long batches) {
            this.scratchSeen.clear();
            int sp = 0;
            int inCount = candidate.getInputCount();
            long[] inAmounts = candidate.rawInputAmounts();
            for (int i = 0; i < inCount; i++) {
                long childNeed = saturatingMultiply(batches, inAmounts[i]);
                int altCount = candidate.getInputAlternativeCount(i);
                for (int a = 0; a < altCount; a++) {
                    long inKey = candidate.getInputAlternativeKey(i, a);
                    if (inKey == rootKey || this.visitState.getOrDefault(inKey, UNVISITED) == VISITING) {
                        return true;
                    }
                    if (!this.ignoreStock && getAvailableStockOrSurplus(inKey) >= childNeed) {
                        continue;
                    }
                    if (this.recipes.getRecipeCountForOutput(inKey) <= 0) {
                        continue;
                    }
                    if (this.scratchSeen.getOrDefault(inKey, UNVISITED) == UNVISITED) {
                        this.scratchSeen.put(inKey, SCRATCH_EXPLORING);
                        sp = pushBfs(sp, inKey);
                    }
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
                    int subInCount = r.getInputCount();
                    for (int i = 0; i < subInCount; i++) {
                        int altCount = r.getInputAlternativeCount(i);
                        for (int a = 0; a < altCount; a++) {
                            long subKey = r.getInputAlternativeKey(i, a);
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
                int subInCount = r.getInputCount();
                long[] subAmounts = r.rawInputAmounts();
                boolean candCyclic = false;
                boolean candUsedStock = false;
                for (int i = 0; i < subInCount; i++) {
                    long subNeed = saturatingMultiply(batches, subAmounts[i]);
                    if (inputSlotForcedCyclic(r, i, rootKey, subNeed, depth + 1)) {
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
