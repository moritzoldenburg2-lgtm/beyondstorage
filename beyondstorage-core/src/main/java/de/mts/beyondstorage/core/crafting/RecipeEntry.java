package de.mts.beyondstorage.core.crafting;

import de.mts.beyondstorage.core.resource.ResourceKey;

import java.util.Objects;

/**
 * Immutable recipe definition supplied by the bridge/datapack layer into {@link RecipeTable}.
 *
 * <p>Uses flat primitive arrays for inputs so compilation and auditing remain compact and
 * allocation-minimal. Catalysts and fluids are represented directly via their {@link ResourceKey}.
 */
public final class RecipeEntry {
    private static final long[] EMPTY_LONGS = new long[0];

    private final int recipeId;
    private final short kernelId;
    private final long externalGateId;
    private final long[] inputKeys;
    private final long[] inputAmounts;
    private final int[] inputAltOffsets;
    private final long[] inputAltKeys;
    private final boolean hasAlternatives;
    private final long[] catalystKeys;
    private final long outputKey;
    private final long outputAmount;
    private final int baseCores;
    private final int baseStepTicks;
    private final long baseFeCost;
    private final int heatHuWhileActive;
    private final long ramMbPerNode;

    public RecipeEntry(
            int recipeId,
            short kernelId,
            long externalGateId,
            long[] inputKeys,
            long[] inputAmounts,
            long outputKey,
            long outputAmount,
            int baseCores,
            int baseStepTicks,
            long baseFeCost,
            int heatHuWhileActive,
            long ramMbPerNode
    ) {
        this(
                recipeId,
                kernelId,
                externalGateId,
                inputKeys,
                inputAmounts,
                null,
                null,
                EMPTY_LONGS,
                outputKey,
                outputAmount,
                baseCores,
                baseStepTicks,
                baseFeCost,
                heatHuWhileActive,
                ramMbPerNode
        );
    }

    public RecipeEntry(
            int recipeId,
            short kernelId,
            long externalGateId,
            long[] inputKeys,
            long[] inputAmounts,
            long[] catalystKeys,
            long outputKey,
            long outputAmount,
            int baseCores,
            int baseStepTicks,
            long baseFeCost,
            int heatHuWhileActive,
            long ramMbPerNode
    ) {
        this(
                recipeId,
                kernelId,
                externalGateId,
                inputKeys,
                inputAmounts,
                null,
                null,
                catalystKeys,
                outputKey,
                outputAmount,
                baseCores,
                baseStepTicks,
                baseFeCost,
                heatHuWhileActive,
                ramMbPerNode
        );
    }

    public RecipeEntry(
            int recipeId,
            short kernelId,
            long externalGateId,
            long[] inputKeys,
            long[] inputAmounts,
            int[] inputAltOffsets,
            long[] inputAltKeys,
            long[] catalystKeys,
            long outputKey,
            long outputAmount,
            int baseCores,
            int baseStepTicks,
            long baseFeCost,
            int heatHuWhileActive,
            long ramMbPerNode
    ) {
        if (recipeId <= 0) {
            throw new IllegalArgumentException("recipeId must be > 0: " + recipeId);
        }
        if (kernelId < 0) {
            throw new IllegalArgumentException("kernelId must be >= 0: " + kernelId);
        }
        if (externalGateId < 0L) {
            throw new IllegalArgumentException("externalGateId must be >= 0: " + externalGateId);
        }
        Objects.requireNonNull(inputKeys, "inputKeys");
        Objects.requireNonNull(inputAmounts, "inputAmounts");
        if (inputKeys.length == 0 || inputKeys.length != inputAmounts.length) {
            throw new IllegalArgumentException("inputKeys and inputAmounts must be non-empty and equal length");
        }
        for (int i = 0; i < inputKeys.length; i++) {
            if (!ResourceKey.isValid(inputKeys[i])) {
                throw new IllegalArgumentException("Invalid inputKey at index " + i + ": " + inputKeys[i]);
            }
            if (inputAmounts[i] <= 0L) {
                throw new IllegalArgumentException("inputAmount must be > 0 at index " + i + ": " + inputAmounts[i]);
            }
        }

        int[] copiedOffsets = null;
        long[] copiedAltKeys = null;
        boolean anyMultiAlt = false;
        if (inputAltOffsets != null || inputAltKeys != null) {
            if (inputAltOffsets == null || inputAltKeys == null) {
                throw new IllegalArgumentException("inputAltOffsets and inputAltKeys must both be null or both non-null");
            }
            if (inputAltOffsets.length != inputKeys.length + 1) {
                throw new IllegalArgumentException(
                        "inputAltOffsets.length (" + inputAltOffsets.length + ") must equal inputKeys.length + 1 ("
                                + (inputKeys.length + 1) + ")"
                );
            }
            if (inputAltOffsets[0] != 0) {
                throw new IllegalArgumentException("inputAltOffsets[0] must be 0: " + inputAltOffsets[0]);
            }
            if (inputAltOffsets[inputKeys.length] != inputAltKeys.length) {
                throw new IllegalArgumentException(
                        "inputAltOffsets[last] (" + inputAltOffsets[inputKeys.length]
                                + ") must equal inputAltKeys.length (" + inputAltKeys.length + ")"
                );
            }
            for (int i = 0; i < inputKeys.length; i++) {
                int start = inputAltOffsets[i];
                int end = inputAltOffsets[i + 1];
                if (end <= start) {
                    throw new IllegalArgumentException(
                            "Each input alternative slice must be non-empty at index " + i
                                    + ": [" + start + ", " + end + ")"
                    );
                }
                if (end - start > 1) {
                    anyMultiAlt = true;
                }
                boolean containsPrimary = false;
                for (int j = start; j < end; j++) {
                    long altKey = inputAltKeys[j];
                    if (!ResourceKey.isValid(altKey)) {
                        throw new IllegalArgumentException("Invalid inputAltKey at index " + j + ": " + altKey);
                    }
                    if (altKey == inputKeys[i]) {
                        containsPrimary = true;
                    }
                }
                if (!containsPrimary) {
                    anyMultiAlt = true;
                }
            }
            copiedOffsets = inputAltOffsets.clone();
            copiedAltKeys = inputAltKeys.clone();
        }

        long[] copiedCatalysts;
        if (catalystKeys == null || catalystKeys.length == 0) {
            copiedCatalysts = EMPTY_LONGS;
        } else {
            copiedCatalysts = catalystKeys.clone();
            for (int i = 0; i < copiedCatalysts.length; i++) {
                if (!ResourceKey.isValid(copiedCatalysts[i])) {
                    throw new IllegalArgumentException("Invalid catalystKey at index " + i + ": " + copiedCatalysts[i]);
                }
            }
        }
        if (!ResourceKey.isValid(outputKey)) {
            throw new IllegalArgumentException("Invalid outputKey: " + outputKey);
        }
        if (outputAmount <= 0L) {
            throw new IllegalArgumentException("outputAmount must be > 0: " + outputAmount);
        }
        if (baseCores < 1) {
            throw new IllegalArgumentException("baseCores must be >= 1: " + baseCores);
        }
        if (baseStepTicks < 1) {
            throw new IllegalArgumentException("baseStepTicks must be >= 1: " + baseStepTicks);
        }
        if (baseFeCost < 0L) {
            throw new IllegalArgumentException("baseFeCost must be >= 0: " + baseFeCost);
        }
        if (heatHuWhileActive < 0) {
            throw new IllegalArgumentException("heatHuWhileActive must be >= 0: " + heatHuWhileActive);
        }
        if (ramMbPerNode < 1L) {
            throw new IllegalArgumentException("ramMbPerNode must be >= 1: " + ramMbPerNode);
        }

        this.recipeId = recipeId;
        this.kernelId = kernelId;
        this.externalGateId = externalGateId;
        this.inputKeys = inputKeys.clone();
        this.inputAmounts = inputAmounts.clone();
        this.inputAltOffsets = copiedOffsets;
        this.inputAltKeys = copiedAltKeys;
        this.hasAlternatives = anyMultiAlt;
        this.catalystKeys = copiedCatalysts;
        this.outputKey = outputKey;
        this.outputAmount = outputAmount;
        this.baseCores = baseCores;
        this.baseStepTicks = baseStepTicks;
        this.baseFeCost = baseFeCost;
        this.heatHuWhileActive = heatHuWhileActive;
        this.ramMbPerNode = ramMbPerNode;
    }

    public RecipeEntry(
            int recipeId,
            short kernelId,
            long externalGateId,
            long[] inputKeys,
            long[] inputAmounts,
            long[] catalystKeys,
            long outputKey,
            long outputAmount,
            int baseCores,
            int baseStepTicks,
            long baseFeCost,
            int heatHuWhileActive,
            long ramMbPerNode,
            int[] inputAltOffsets,
            long[] inputAltKeys
    ) {
        this(
                recipeId,
                kernelId,
                externalGateId,
                inputKeys,
                inputAmounts,
                inputAltOffsets,
                inputAltKeys,
                catalystKeys,
                outputKey,
                outputAmount,
                baseCores,
                baseStepTicks,
                baseFeCost,
                heatHuWhileActive,
                ramMbPerNode
        );
    }

    public int getRecipeId() {
        return this.recipeId;
    }

    public short getKernelId() {
        return this.kernelId;
    }

    public long getExternalGateId() {
        return this.externalGateId;
    }

    public int getInputCount() {
        return this.inputKeys.length;
    }

    public long getInputKeyAt(int index) {
        return this.inputKeys[index];
    }

    public long getInputAmountAt(int index) {
        return this.inputAmounts[index];
    }

    public long[] getInputKeys() {
        return this.inputKeys.clone();
    }

    public long[] getInputAmounts() {
        return this.inputAmounts.clone();
    }

    public boolean hasInputAlternatives() {
        return this.hasAlternatives;
    }

    public int getInputAlternativeCount(int inputIndex) {
        if (inputIndex < 0 || inputIndex >= this.inputKeys.length) {
            throw new IndexOutOfBoundsException(
                    "inputIndex " + inputIndex + " out of bounds for length " + this.inputKeys.length
            );
        }
        if (this.inputAltOffsets == null) {
            return 1;
        }
        return this.inputAltOffsets[inputIndex + 1] - this.inputAltOffsets[inputIndex];
    }

    public long getInputAlternativeKey(int inputIndex, int altIndex) {
        if (inputIndex < 0 || inputIndex >= this.inputKeys.length) {
            throw new IndexOutOfBoundsException(
                    "inputIndex " + inputIndex + " out of bounds for length " + this.inputKeys.length
            );
        }
        if (this.inputAltOffsets == null) {
            if (altIndex != 0) {
                throw new IndexOutOfBoundsException("altIndex " + altIndex + " out of bounds for length 1");
            }
            return this.inputKeys[inputIndex];
        }
        int start = this.inputAltOffsets[inputIndex];
        int count = this.inputAltOffsets[inputIndex + 1] - start;
        if (altIndex < 0 || altIndex >= count) {
            throw new IndexOutOfBoundsException("altIndex " + altIndex + " out of bounds for length " + count);
        }
        return this.inputAltKeys[start + altIndex];
    }

    public int getCatalystCount() {
        return this.catalystKeys.length;
    }

    public long getCatalystKey(int index) {
        return this.catalystKeys[index];
    }

    public long[] getCatalystKeys() {
        return this.catalystKeys.length == 0 ? EMPTY_LONGS : this.catalystKeys.clone();
    }

    long[] rawInputKeys() {
        return this.inputKeys;
    }

    long[] rawInputAmounts() {
        return this.inputAmounts;
    }

    int[] rawInputAltOffsets() {
        return this.inputAltOffsets;
    }

    long[] rawInputAltKeys() {
        return this.inputAltKeys;
    }

    long[] rawCatalystKeys() {
        return this.catalystKeys;
    }

    public long getOutputKey() {
        return this.outputKey;
    }

    public long getOutputAmount() {
        return this.outputAmount;
    }

    public int getBaseCores() {
        return this.baseCores;
    }

    public int getBaseStepTicks() {
        return this.baseStepTicks;
    }

    public long getBaseFeCost() {
        return this.baseFeCost;
    }

    public int getHeatHuWhileActive() {
        return this.heatHuWhileActive;
    }

    public long getRamMbPerNode() {
        return this.ramMbPerNode;
    }
}
