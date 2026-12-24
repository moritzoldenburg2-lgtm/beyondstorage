package de.mts.beyondstorage.core.crafting;

/**
 * Immutable flat primitive compilation result produced by {@link CraftingGraphCompiler}.
 *
 * <p>Can be pinned in {@link PinnedPlanCache} and executed by {@link CraftingJobManager} with
 * zero heap allocations on start or tick.
 */
public final class CompiledCraftingPlan {
    private static final int[] EMPTY_INT_ARRAY = new int[0];
    private static final byte[] EMPTY_BYTE_ARRAY = new byte[0];
    private static final long[] EMPTY_LONG_ARRAY = new long[0];

    private final long planId;
    private final byte compileStatus;
    private final long targetKey;
    private final long targetAmount;
    private final long recipeTableVersion;
    private final long researchRevision;
    private final boolean usesEmulationKernels;

    // Topologically sorted node arrays (prerequisites first, target node last).
    private final int[] nodeRecipeIds;
    private final byte[] nodeKinds;
    private final long[] nodeCraftBatches;
    private final long[] nodeOutputKeys;
    private final long[] nodeOutputAmounts;
    private final int[] nodeCoresRequired;
    private final int[] nodeStepTicks;
    private final long[] nodeFeTotalCost;
    private final int[] nodeHeatHu;
    private final long[] nodeExternalGateIds;

    // Aggregated raw material requirements.
    private final long[] rawInputKeys;
    private final long[] rawInputRequired;
    private final long[] rawInputMissing;

    // Summary telemetry.
    private final long totalRamMb;
    private final int peakCoresRequired;
    private final long totalFeCost;
    private final long estimatedTotalTicks;
    private final int virtualNodeCount;
    private final int externalNodeCount;

    public static CompiledCraftingPlan failed(
            long planId,
            byte compileStatus,
            long targetKey,
            long targetAmount,
            long recipeTableVersion,
            long researchRevision
    ) {
        return new CompiledCraftingPlan(
                planId,
                compileStatus,
                targetKey,
                targetAmount,
                recipeTableVersion,
                researchRevision,
                false,
                EMPTY_INT_ARRAY,
                EMPTY_BYTE_ARRAY,
                EMPTY_LONG_ARRAY,
                EMPTY_LONG_ARRAY,
                EMPTY_LONG_ARRAY,
                EMPTY_INT_ARRAY,
                EMPTY_INT_ARRAY,
                EMPTY_LONG_ARRAY,
                EMPTY_INT_ARRAY,
                EMPTY_LONG_ARRAY,
                EMPTY_LONG_ARRAY,
                EMPTY_LONG_ARRAY,
                EMPTY_LONG_ARRAY,
                0L,
                0,
                0L,
                0L,
                0,
                0
        );
    }

    public CompiledCraftingPlan(
            long planId,
            byte compileStatus,
            long targetKey,
            long targetAmount,
            long recipeTableVersion,
            long researchRevision,
            boolean usesEmulationKernels,
            int[] nodeRecipeIds,
            byte[] nodeKinds,
            long[] nodeCraftBatches,
            long[] nodeOutputKeys,
            long[] nodeOutputAmounts,
            int[] nodeCoresRequired,
            int[] nodeStepTicks,
            long[] nodeFeTotalCost,
            int[] nodeHeatHu,
            long[] nodeExternalGateIds,
            long[] rawInputKeys,
            long[] rawInputRequired,
            long[] rawInputMissing,
            long totalRamMb,
            int peakCoresRequired,
            long totalFeCost,
            long estimatedTotalTicks,
            int virtualNodeCount,
            int externalNodeCount
    ) {
        this.planId = planId;
        this.compileStatus = compileStatus;
        this.targetKey = targetKey;
        this.targetAmount = targetAmount;
        this.recipeTableVersion = recipeTableVersion;
        this.researchRevision = researchRevision;
        this.usesEmulationKernels = usesEmulationKernels;

        this.nodeRecipeIds = nodeRecipeIds;
        this.nodeKinds = nodeKinds;
        this.nodeCraftBatches = nodeCraftBatches;
        this.nodeOutputKeys = nodeOutputKeys;
        this.nodeOutputAmounts = nodeOutputAmounts;
        this.nodeCoresRequired = nodeCoresRequired;
        this.nodeStepTicks = nodeStepTicks;
        this.nodeFeTotalCost = nodeFeTotalCost;
        this.nodeHeatHu = nodeHeatHu;
        this.nodeExternalGateIds = nodeExternalGateIds;

        this.rawInputKeys = rawInputKeys;
        this.rawInputRequired = rawInputRequired;
        this.rawInputMissing = rawInputMissing;

        this.totalRamMb = totalRamMb;
        this.peakCoresRequired = peakCoresRequired;
        this.totalFeCost = totalFeCost;
        this.estimatedTotalTicks = estimatedTotalTicks;
        this.virtualNodeCount = virtualNodeCount;
        this.externalNodeCount = externalNodeCount;
    }

    public long getPlanId() {
        return this.planId;
    }

    public byte getCompileStatus() {
        return this.compileStatus;
    }

    public long getTargetKey() {
        return this.targetKey;
    }

    public long getTargetAmount() {
        return this.targetAmount;
    }

    public long getRecipeTableVersion() {
        return this.recipeTableVersion;
    }

    public long getResearchRevision() {
        return this.researchRevision;
    }

    public boolean usesEmulationKernels() {
        return this.usesEmulationKernels;
    }

    public int getNodeCount() {
        return this.nodeRecipeIds.length;
    }

    public int getNodeRecipeId(int index) {
        return this.nodeRecipeIds[index];
    }

    public byte getNodeKind(int index) {
        return this.nodeKinds[index];
    }

    public long getNodeCraftBatches(int index) {
        return this.nodeCraftBatches[index];
    }

    public long getNodeOutputKey(int index) {
        return this.nodeOutputKeys[index];
    }

    public long getNodeOutputAmount(int index) {
        return this.nodeOutputAmounts[index];
    }

    public int getNodeCoresRequired(int index) {
        return this.nodeCoresRequired[index];
    }

    public int getNodeStepTicks(int index) {
        return this.nodeStepTicks[index];
    }

    public long getNodeFeTotalCost(int index) {
        return this.nodeFeTotalCost[index];
    }

    public int getNodeHeatHu(int index) {
        return this.nodeHeatHu[index];
    }

    public long getNodeExternalGateId(int index) {
        return this.nodeExternalGateIds[index];
    }

    public int getRawInputCount() {
        return this.rawInputKeys.length;
    }

    public long getRawInputKey(int index) {
        return this.rawInputKeys[index];
    }

    public long getRawInputRequired(int index) {
        return this.rawInputRequired[index];
    }

    public long getRawInputMissing(int index) {
        return this.rawInputMissing[index];
    }

    public int[] getNodeRecipeIds() {
        return this.nodeRecipeIds.length == 0 ? EMPTY_INT_ARRAY : this.nodeRecipeIds.clone();
    }

    public byte[] getNodeKinds() {
        return this.nodeKinds.length == 0 ? EMPTY_BYTE_ARRAY : this.nodeKinds.clone();
    }

    public long[] getNodeCraftBatches() {
        return this.nodeCraftBatches.length == 0 ? EMPTY_LONG_ARRAY : this.nodeCraftBatches.clone();
    }

    public long[] getNodeOutputKeys() {
        return this.nodeOutputKeys.length == 0 ? EMPTY_LONG_ARRAY : this.nodeOutputKeys.clone();
    }

    public long[] getNodeOutputAmounts() {
        return this.nodeOutputAmounts.length == 0 ? EMPTY_LONG_ARRAY : this.nodeOutputAmounts.clone();
    }

    public int[] getNodeCoresRequired() {
        return this.nodeCoresRequired.length == 0 ? EMPTY_INT_ARRAY : this.nodeCoresRequired.clone();
    }

    public int[] getNodeStepTicks() {
        return this.nodeStepTicks.length == 0 ? EMPTY_INT_ARRAY : this.nodeStepTicks.clone();
    }

    public long[] getNodeFeTotalCost() {
        return this.nodeFeTotalCost.length == 0 ? EMPTY_LONG_ARRAY : this.nodeFeTotalCost.clone();
    }

    public int[] getNodeHeatHu() {
        return this.nodeHeatHu.length == 0 ? EMPTY_INT_ARRAY : this.nodeHeatHu.clone();
    }

    public long[] getNodeExternalGateIds() {
        return this.nodeExternalGateIds.length == 0 ? EMPTY_LONG_ARRAY : this.nodeExternalGateIds.clone();
    }

    public long[] getRawInputKeys() {
        return this.rawInputKeys.length == 0 ? EMPTY_LONG_ARRAY : this.rawInputKeys.clone();
    }

    public long[] getRawInputRequired() {
        return this.rawInputRequired.length == 0 ? EMPTY_LONG_ARRAY : this.rawInputRequired.clone();
    }

    public long[] getRawInputMissing() {
        return this.rawInputMissing.length == 0 ? EMPTY_LONG_ARRAY : this.rawInputMissing.clone();
    }

    public long getTotalRamMb() {
        return this.totalRamMb;
    }

    public int getPeakCoresRequired() {
        return this.peakCoresRequired;
    }

    public long getTotalFeCost() {
        return this.totalFeCost;
    }

    public long getEstimatedTotalTicks() {
        return this.estimatedTotalTicks;
    }

    public int getVirtualNodeCount() {
        return this.virtualNodeCount;
    }

    public int getExternalNodeCount() {
        return this.externalNodeCount;
    }
}
