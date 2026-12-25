package de.mts.beyondstorage.core.crafting;

import de.mts.beyondstorage.core.compute.ComputePoolState;
import de.mts.beyondstorage.core.research.ResearchManager;

import java.util.Arrays;
import java.util.Objects;

/**
 * Array-backed cache of precompiled {@link CompiledCraftingPlan} instances held permanently in
 * the {@code pinnedPlanRamMb} segment of {@link ComputePoolState}.
 *
 * <p>Lookups and validity checks perform zero heap allocations.
 */
public final class PinnedPlanCache {
    private static final int DEFAULT_INITIAL_CAPACITY = 16;

    private CompiledCraftingPlan[] plans;
    private int count;
    private long revision;

    public PinnedPlanCache() {
        this(DEFAULT_INITIAL_CAPACITY);
    }

    public PinnedPlanCache(int initialCapacity) {
        if (initialCapacity <= 0) {
            throw new IllegalArgumentException("initialCapacity must be > 0: " + initialCapacity);
        }
        this.plans = new CompiledCraftingPlan[initialCapacity];
    }

    public boolean pin(CompiledCraftingPlan plan, ComputePoolState computePool) {
        Objects.requireNonNull(plan, "plan");
        Objects.requireNonNull(computePool, "computePool");
        if (plan.getCompileStatus() != CompileStatus.OK) {
            return false;
        }
        if (getPinnedPlan(plan.getPlanId()) != null) {
            return false;
        }
        if (!computePool.tryReservePinnedPlanRam(plan.getTotalRamMb())) {
            return false;
        }
        if (this.count == this.plans.length) {
            this.plans = Arrays.copyOf(this.plans, this.plans.length << 1);
        }
        this.plans[this.count++] = plan;
        this.revision++;
        return true;
    }

    public boolean unpin(long planId, ComputePoolState computePool) {
        Objects.requireNonNull(computePool, "computePool");
        final CompiledCraftingPlan[] arr = this.plans;
        final int n = this.count;
        for (int i = 0; i < n; i++) {
            CompiledCraftingPlan p = arr[i];
            if (p.getPlanId() == planId) {
                int moved = n - i - 1;
                if (moved > 0) {
                    System.arraycopy(arr, i + 1, arr, i, moved);
                }
                arr[--this.count] = null;
                computePool.releasePinnedPlanRam(p.getTotalRamMb());
                this.revision++;
                return true;
            }
        }
        return false;
    }

    public CompiledCraftingPlan getPinnedPlan(long planId) {
        final CompiledCraftingPlan[] arr = this.plans;
        final int n = this.count;
        for (int i = 0; i < n; i++) {
            CompiledCraftingPlan p = arr[i];
            if (p.getPlanId() == planId) {
                return p;
            }
        }
        return null;
    }

    public byte checkValidity(CompiledCraftingPlan plan, RecipeTable recipes, ResearchManager research) {
        return validate(plan, recipes, research);
    }

    public static byte validate(CompiledCraftingPlan plan, RecipeTable recipes, ResearchManager research) {
        if (plan == null || recipes == null || research == null) {
            return PlanValidity.STALE_RECIPE_CHANGED;
        }
        if (plan.getRecipeTableVersion() != recipes.getVersion()) {
            return PlanValidity.STALE_RECIPE_CHANGED;
        }
        if (plan.usesEmulationKernels() && plan.getResearchRevision() != research.getRevision()) {
            return PlanValidity.STALE_KERNEL_CHANGED;
        }
        return PlanValidity.VALID;
    }

    public int size() {
        return this.count;
    }

    public int getPinnedCount() {
        return this.count;
    }

    public CompiledCraftingPlan getPinnedAt(int index) {
        if (index < 0 || index >= this.count) {
            throw new IndexOutOfBoundsException("index: " + index + ", count: " + this.count);
        }
        return this.plans[index];
    }

    public CompiledCraftingPlan findValidPinnedPlan(
            long targetKey,
            long targetAmount,
            RecipeTable recipeTable,
            ResearchManager researchManager
    ) {
        if (recipeTable == null || researchManager == null || targetAmount <= 0L) {
            return null;
        }
        final CompiledCraftingPlan[] arr = this.plans;
        final int n = this.count;
        for (int i = 0; i < n; i++) {
            CompiledCraftingPlan p = arr[i];
            if (p.getTargetKey() == targetKey
                    && p.getTargetAmount() == targetAmount
                    && validate(p, recipeTable, researchManager) == PlanValidity.VALID) {
                return p;
            }
        }
        return null;
    }

    public long getRevision() {
        return this.revision;
    }
}
