package de.mts.beyondstorage.core.crafting;

import de.mts.beyondstorage.core.compute.ComputePoolState;
import de.mts.beyondstorage.core.research.ComplexityCalculator;
import de.mts.beyondstorage.core.research.EmulationKernelSpec;
import de.mts.beyondstorage.core.research.ResearchManager;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.storage.StoragePool;

import java.util.ArrayList;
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
        RecipeEntry rootEntry = recipes.getPrimaryRecipeForOutput(targetKey);
        if (rootEntry == null) {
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

        // Topologically sort all active recipe nodes (prerequisites first, root target last).
        List<Integer> orderedRecipeIds = new ArrayList<>(ctx.batchesByRecipeId.size());
        Map<Integer, Byte> topoState = new HashMap<>(ctx.batchesByRecipeId.size() * 2);
        byte topoStatus = topoSort(rootEntry.getRecipeId(), ctx, topoState, orderedRecipeIds);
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
            long nodeDuration = saturatingMultiply(entry.getBaseStepTicks(), batches);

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
                RecipeEntry sub = ctx.recipes.getPrimaryRecipeForOutput(inKeys[i]);
                if (sub != null && ctx.batchesByRecipeId.containsKey(sub.getRecipeId())) {
                    byte st = topoSort(sub.getRecipeId(), ctx, topoState, outOrder);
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
        final RecipeTable recipes;
        final StoragePool storage;
        final ResearchManager research;
        final long maxGraphNodes;
        final boolean ignoreStock;

        final Map<Long, Byte> visitState = new HashMap<>();
        final Map<Long, Long> virtualStock = new HashMap<>();
        final Map<Long, Long> craftSurplus = new HashMap<>();
        final Map<Long, Long> rawRequired = new LinkedHashMap<>();
        final Map<Integer, Long> batchesByRecipeId = new LinkedHashMap<>();
        boolean usesEmulationKernels;

        ResolveContext(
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

            RecipeEntry entry = this.recipes.getPrimaryRecipeForOutput(key);
            if (entry == null) {
                addRawRequired(key, remaining);
                return CompileStatus.OK;
            }

            byte state = this.visitState.getOrDefault(key, UNVISITED);
            if (state == VISITING) {
                return CompileStatus.CYCLE_DETECTED;
            }

            if (entry.getKernelId() > 0) {
                this.usesEmulationKernels = true;
                if (!this.research.isRecipeVirtualizableNow(entry.getKernelId(), entry.getRecipeId())
                        && entry.getExternalGateId() <= 0L) {
                    return CompileStatus.NO_EXTERNAL_GATE;
                }
            }

            int recipeId = entry.getRecipeId();
            if (!this.batchesByRecipeId.containsKey(recipeId)
                    && this.batchesByRecipeId.size() + 1L > this.maxGraphNodes) {
                return CompileStatus.EXCEEDS_GPU_NODE_LIMIT;
            }

            long batches = ceilDiv(remaining, entry.getOutputAmount());
            long prevBatches = this.batchesByRecipeId.getOrDefault(recipeId, 0L);
            this.batchesByRecipeId.put(recipeId, saturatingAdd(prevBatches, batches));

            long produced = saturatingMultiply(batches, entry.getOutputAmount());
            long extraSurplus = (produced > remaining) ? (produced - remaining) : 0L;
            if (extraSurplus > 0L) {
                long prevSurplus = this.craftSurplus.getOrDefault(key, 0L);
                this.craftSurplus.put(key, saturatingAdd(prevSurplus, extraSurplus));
            }

            this.visitState.put(key, VISITING);
            long[] inKeys = entry.rawInputKeys();
            long[] inAmounts = entry.rawInputAmounts();
            for (int i = 0; i < inKeys.length; i++) {
                long childNeed = saturatingMultiply(batches, inAmounts[i]);
                byte status = resolve(inKeys[i], childNeed, false);
                if (status != CompileStatus.OK) {
                    return status;
                }
            }
            this.visitState.put(key, VISITED);
            return CompileStatus.OK;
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
}
