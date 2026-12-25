package de.mts.beyondstorage.neoforge.process;

import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.Set;

/**
 * Pure, FML-free domain logic for {@code beyondstorage:wafer_press} slot rules,
 * FE scaling, plunger kinematics, recipe progression, and automation boundaries.
 */
public final class WaferPressLogic {
    public static final int SLOT_MASK = 0;
    public static final int SLOT_PRIMARY = 1;
    public static final int SLOT_SECONDARY = 2;
    public static final int SLOT_OUTPUT = 3;
    public static final int SLOT_COUNT = 4;

    public static final int FLUID_CAPACITY_MB = 4_000;
    public static final int ENERGY_CAPACITY_FE = 100_000;
    public static final int MAX_ENERGY_INSERT_PER_TICK = 4_000;

    public static final byte STATUS_IDLE = 0;
    public static final byte STATUS_PRESSING = 1;
    public static final byte STATUS_NO_POWER = 2;
    public static final byte STATUS_OUTPUT_FULL = 3;

    private static final Set<String> VALID_MASK_PATHS = Set.of(
            "die_mask_logic",
            "die_mask_memory",
            "die_mask_compute",
            "die_mask_optic"
    );

    private WaferPressLogic() {
    }

    public static boolean isValidMaskId(@Nullable Identifier itemId) {
        return itemId != null
                && "beyondstorage".equals(itemId.getNamespace())
                && VALID_MASK_PATHS.contains(itemId.getPath());
    }

    public static int computeEffectiveFe(int baseFe, double feConsumptionMultiplier) {
        return Math.max(1, (int) Math.round(baseFe * feConsumptionMultiplier));
    }

    public static int computeFePerTick(int effectiveFe, int ticks) {
        return Math.max(1, (int) Math.ceil((double) effectiveFe / Math.max(1, ticks)));
    }

    /**
     * Smooth 4-phase press cycle mapping normalized recipe progress {@code [0..1]} to plunger
     * descent {@code [0..1]} ({@code 0} = top rest, {@code 1} = full stamp dwell).
     */
    public static float computePlungerDescentProgress(float normalizedProgress) {
        float t = Math.clamp(normalizedProgress, 0.0f, 1.0f);
        if (t < 0.35f) {
            float u = t / 0.35f;
            float inv = 1.0f - u;
            return 1.0f - (inv * inv * inv);
        }
        if (t <= 0.65f) {
            return 1.0f;
        }
        if (t < 0.90f) {
            float u = (t - 0.65f) / 0.25f;
            return 1.0f - u;
        }
        return 0.0f;
    }

    /**
     * External automation maps strictly to 3 indices: {@code 0 -> PRIMARY}, {@code 1 -> SECONDARY},
     * {@code 2 -> OUTPUT}. {@link #SLOT_MASK} is never exposed.
     */
    public static boolean canAutomationInsert(int internalSlot) {
        return internalSlot == SLOT_PRIMARY || internalSlot == SLOT_SECONDARY;
    }

    public static boolean canAutomationExtract(int internalSlot) {
        return internalSlot == SLOT_OUTPUT;
    }

    public static boolean shouldDropOnBreak(int internalSlot) {
        return internalSlot == SLOT_PRIMARY || internalSlot == SLOT_SECONDARY || internalSlot == SLOT_OUTPUT;
    }

    public static int mapExternalIndexToInternalSlot(int externalIndex) {
        return switch (externalIndex) {
            case 0 -> SLOT_PRIMARY;
            case 1 -> SLOT_SECONDARY;
            case 2 -> SLOT_OUTPUT;
            default -> -1;
        };
    }

    /**
     * Pure recipe specification matching the JSON structure of {@code data/beyondstorage/recipe/wafer_pressing/*.json}.
     */
    public record RecipeSpec(
            Identifier maskId,
            Identifier inputId,
            int inputCount,
            @Nullable Identifier secondaryId,
            int secondaryCount,
            @Nullable Identifier fluidId,
            int fluidAmountMb,
            Identifier resultId,
            int resultCount,
            int fe,
            int ticks
    ) {
        public boolean matches(
                @Nullable Identifier mask,
                @Nullable Identifier primary,
                int primaryCount,
                @Nullable Identifier secondary,
                int secCount,
                @Nullable Identifier fluid,
                int fluidMb
        ) {
            if (!maskId.equals(mask)) {
                return false;
            }
            if (!inputId.equals(primary) || primaryCount < inputCount) {
                return false;
            }
            if (secondaryId != null) {
                if (!secondaryId.equals(secondary) || secCount < secondaryCount) {
                    return false;
                }
            } else if (secondary != null && secCount > 0) {
                return false;
            }
            if (fluidId != null) {
                if (!fluidId.equals(fluid) || fluidMb < fluidAmountMb) {
                    return false;
                }
            }
            return true;
        }
    }

    /**
     * Mutable headless simulation state for verifying press cycle behavior in JUnit 5 tests.
     */
    public static final class PressSimState {
        public @Nullable Identifier maskId;
        public @Nullable Identifier primaryId;
        public int primaryCount;
        public @Nullable Identifier secondaryId;
        public int secondaryCount;
        public @Nullable Identifier fluidId;
        public int fluidAmountMb;
        public @Nullable Identifier outputId;
        public int outputCount;
        public int outputMaxStack = 64;
        public int storedFe;
        public int progress;
        public int maxProgress;
        public int fePerTick;
        public byte status = STATUS_IDLE;
        public boolean working;

        public void step(@Nullable RecipeSpec recipe, double feMultiplier) {
            if (recipe == null || !recipe.matches(maskId, primaryId, primaryCount, secondaryId, secondaryCount, fluidId, fluidAmountMb)) {
                this.progress = 0;
                this.maxProgress = 0;
                this.fePerTick = 0;
                this.status = STATUS_IDLE;
                this.working = false;
                return;
            }
            this.maxProgress = recipe.ticks();
            int effectiveFe = computeEffectiveFe(recipe.fe(), feMultiplier);
            this.fePerTick = computeFePerTick(effectiveFe, this.maxProgress);

            if (!canFitOutput(recipe.resultId(), recipe.resultCount())) {
                this.status = STATUS_OUTPUT_FULL;
                this.working = false;
                return;
            }
            if (this.storedFe < this.fePerTick) {
                this.status = STATUS_NO_POWER;
                this.working = false;
                return;
            }

            this.storedFe -= this.fePerTick;
            this.progress++;
            this.status = STATUS_PRESSING;
            this.working = true;

            if (this.progress >= this.maxProgress) {
                this.primaryCount -= recipe.inputCount();
                if (this.primaryCount <= 0) {
                    this.primaryCount = 0;
                    this.primaryId = null;
                }
                if (recipe.secondaryId() != null) {
                    this.secondaryCount -= recipe.secondaryCount();
                    if (this.secondaryCount <= 0) {
                        this.secondaryCount = 0;
                        this.secondaryId = null;
                    }
                }
                if (recipe.fluidId() != null) {
                    this.fluidAmountMb -= recipe.fluidAmountMb();
                    if (this.fluidAmountMb <= 0) {
                        this.fluidAmountMb = 0;
                        this.fluidId = null;
                    }
                }
                // Catalyst mask in Slot 0 is intentionally NEVER consumed.
                if (this.outputId == null || this.outputCount == 0) {
                    this.outputId = recipe.resultId();
                    this.outputCount = recipe.resultCount();
                } else {
                    this.outputCount += recipe.resultCount();
                }
                this.progress = 0;
            }
        }

        private boolean canFitOutput(Identifier resultId, int count) {
            if (this.outputId == null || this.outputCount <= 0) {
                return count <= this.outputMaxStack;
            }
            return this.outputId.equals(resultId) && this.outputCount + count <= this.outputMaxStack;
        }
    }
}
