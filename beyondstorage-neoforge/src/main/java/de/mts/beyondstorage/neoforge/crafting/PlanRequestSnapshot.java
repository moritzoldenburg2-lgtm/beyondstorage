package de.mts.beyondstorage.neoforge.crafting;

import de.mts.beyondstorage.core.crafting.CompileStatus;
import de.mts.beyondstorage.core.crafting.CompiledCraftingPlan;
import org.jspecify.annotations.Nullable;

/**
 * Immutable snapshot of a pending, compiled, or failed crafting plan request owned by
 * {@link CraftingPlanCoordinator}.
 */
public record PlanRequestSnapshot(
        long requestId,
        long networkId,
        long targetKey,
        long targetAmount,
        byte compileStatus,
        boolean ready,
        boolean failed,
        boolean compiledFromPin,
        long compileTimeMs,
        long createdGameTick,
        int totalNodeCount,
        int virtualNodeCount,
        int externalNodeCount,
        int rawInputCount,
        int missingRawCount,
        long totalRamMb,
        int peakCoresRequired,
        long totalFeCost,
        long estimatedTotalTicks,
        @Nullable CompiledCraftingPlan plan,
        @Nullable String errorMessage
) {
    public static PlanRequestSnapshot pending(
            long requestId,
            long networkId,
            long targetKey,
            long targetAmount,
            long createdGameTick
    ) {
        return new PlanRequestSnapshot(
                requestId,
                networkId,
                targetKey,
                targetAmount,
                CompileStatus.OK,
                false,
                false,
                false,
                0L,
                createdGameTick,
                0,
                0,
                0,
                0,
                0,
                0L,
                0,
                0L,
                0L,
                null,
                null
        );
    }

    public static PlanRequestSnapshot fromCompiled(
            long requestId,
            long networkId,
            CompiledCraftingPlan plan,
            boolean compiledFromPin,
            long compileTimeMs,
            long createdGameTick
    ) {
        int rawCount = plan.getRawInputCount();
        int missingCount = 0;
        for (int i = 0; i < rawCount; i++) {
            if (plan.getRawInputMissing(i) > 0L) {
                missingCount++;
            }
        }
        boolean ok = plan.getCompileStatus() == CompileStatus.OK;
        return new PlanRequestSnapshot(
                requestId,
                networkId,
                plan.getTargetKey(),
                plan.getTargetAmount(),
                plan.getCompileStatus(),
                true,
                !ok,
                compiledFromPin,
                Math.max(0L, compileTimeMs),
                createdGameTick,
                plan.getNodeCount(),
                plan.getVirtualNodeCount(),
                plan.getExternalNodeCount(),
                rawCount,
                missingCount,
                plan.getTotalRamMb(),
                plan.getPeakCoresRequired(),
                plan.getTotalFeCost(),
                plan.getEstimatedTotalTicks(),
                plan,
                ok ? null : ("Compile failed with status " + plan.getCompileStatus())
        );
    }

    public static PlanRequestSnapshot failed(
            long requestId,
            long networkId,
            long targetKey,
            long targetAmount,
            byte compileStatus,
            long compileTimeMs,
            long createdGameTick,
            @Nullable String errorMessage
    ) {
        return new PlanRequestSnapshot(
                requestId,
                networkId,
                targetKey,
                targetAmount,
                compileStatus,
                true,
                true,
                false,
                Math.max(0L, compileTimeMs),
                createdGameTick,
                0,
                0,
                0,
                0,
                0,
                0L,
                0,
                0L,
                0L,
                null,
                errorMessage
        );
    }

    public boolean isExpired(long currentGameTick, long ttlTicks) {
        return currentGameTick - this.createdGameTick >= ttlTicks;
    }

    public boolean canStart() {
        return this.ready
                && !this.failed
                && this.plan != null
                && this.compileStatus == CompileStatus.OK;
    }
}
