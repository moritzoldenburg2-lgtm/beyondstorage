package de.mts.beyondstorage.core.crafting;

import java.util.Arrays;

/**
 * Pre-allocated reusable slot holding live execution state and material escrow for a single
 * crafting job inside {@link CraftingJobManager}.
 */
public final class CraftingJobSlot {
    private static final int INITIAL_ESCROW_CAPACITY = 16;

    long jobId;
    byte status = JobStatus.IDLE;
    CompiledCraftingPlan plan;
    int currentNodeIndex;
    long remainingBatchesInNode;
    int currentStepTicksRemaining;
    int stepProgressBps;
    boolean externalDispatched;
    long allocatedCoresPacked;
    int activeWorkers;
    long basePlanRamMb;
    long reservedRamMb;
    long depositedTargetAmount;
    long currentGateId;
    int activeHeatHu;
    long feCostPerTickRemaining;
    long elapsedTicks;

    long[] escrowKeys = new long[INITIAL_ESCROW_CAPACITY];
    long[] escrowAmounts = new long[INITIAL_ESCROW_CAPACITY];
    int escrowCount;

    void enterNode(int nodeIndex) {
        this.currentNodeIndex = nodeIndex;
        this.remainingBatchesInNode = this.plan.getNodeCraftBatches(nodeIndex);
        this.currentStepTicksRemaining = this.plan.getNodeStepTicks(nodeIndex);
        this.stepProgressBps = 0;
        this.externalDispatched = false;
        this.currentGateId = this.plan.getNodeExternalGateId(nodeIndex);
        this.activeHeatHu = this.plan.getNodeHeatHu(nodeIndex);
        long nodeDuration = Math.max(1L, this.remainingBatchesInNode * this.plan.getNodeStepTicks(nodeIndex));
        this.feCostPerTickRemaining = (this.plan.getNodeFeTotalCost(nodeIndex) + nodeDuration - 1L) / nodeDuration;
    }

    void ensureEscrowCapacity(int required) {
        if (required <= this.escrowKeys.length) {
            return;
        }
        int newCap = this.escrowKeys.length;
        while (newCap < required) {
            newCap <<= 1;
        }
        this.escrowKeys = Arrays.copyOf(this.escrowKeys, newCap);
        this.escrowAmounts = Arrays.copyOf(this.escrowAmounts, newCap);
    }

    void clearEscrow() {
        for (int i = 0; i < this.escrowCount; i++) {
            this.escrowKeys[i] = 0L;
            this.escrowAmounts[i] = 0L;
        }
        this.escrowCount = 0;
    }

    void resetToIdle() {
        clearEscrow();
        this.jobId = 0L;
        this.status = JobStatus.IDLE;
        this.plan = null;
        this.currentNodeIndex = 0;
        this.remainingBatchesInNode = 0L;
        this.currentStepTicksRemaining = 0;
        this.stepProgressBps = 0;
        this.externalDispatched = false;
        this.allocatedCoresPacked = 0L;
        this.activeWorkers = 0;
        this.basePlanRamMb = 0L;
        this.reservedRamMb = 0L;
        this.depositedTargetAmount = 0L;
        this.currentGateId = 0L;
        this.activeHeatHu = 0;
        this.feCostPerTickRemaining = 0L;
        this.elapsedTicks = 0L;
    }

    public long getJobId() {
        return this.jobId;
    }

    public byte getStatus() {
        return this.status;
    }

    public CompiledCraftingPlan getPlan() {
        return this.plan;
    }

    public int getCurrentNodeIndex() {
        return this.currentNodeIndex;
    }

    public long getRemainingBatchesInNode() {
        return this.remainingBatchesInNode;
    }

    public int getCurrentStepTicksRemaining() {
        return this.currentStepTicksRemaining;
    }

    public boolean isExternalDispatched() {
        return this.externalDispatched;
    }

    public long getAllocatedCoresPacked() {
        return this.allocatedCoresPacked;
    }

    public int getActiveWorkers() {
        return this.activeWorkers;
    }

    public long getBasePlanRamMb() {
        return this.basePlanRamMb;
    }

    public long getReservedRamMb() {
        return this.reservedRamMb;
    }

    public long getDepositedTargetAmount() {
        return this.depositedTargetAmount;
    }

    public long getCurrentGateId() {
        return this.currentGateId;
    }

    public int getActiveHeatHu() {
        return this.activeHeatHu;
    }

    public long getFeCostPerTickRemaining() {
        return this.feCostPerTickRemaining;
    }

    public long getElapsedTicks() {
        return this.elapsedTicks;
    }

    public int getEscrowCount() {
        return this.escrowCount;
    }
}
