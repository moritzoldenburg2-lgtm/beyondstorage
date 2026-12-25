package de.mts.beyondstorage.neoforge.crafting;

import de.mts.beyondstorage.core.crafting.RecipeEntry;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.neoforge.block.GateMode;
import de.mts.beyondstorage.neoforge.component.ManualProcessingPattern;
import de.mts.beyondstorage.neoforge.data.research.ResearchProfileDefinition;
import de.mts.beyondstorage.neoforge.runtime.GateFilterMatcher;
import de.mts.beyondstorage.neoforge.runtime.LoadedGateEndpoint;
import de.mts.beyondstorage.neoforge.runtime.ResourceVariantRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Resolves {@code machine_gate} endpoints in {@link GateMode#CRAFTING_PROVIDER} mode into bound
 * recipe types (auto-binding) and manual {@link ManualProcessingPattern} {@link RecipeEntry}
 * definitions.
 *
 * <p>Core resolution methods are FML-free for fast headless JUnit 5 verification.
 */
public final class CraftingProviderBindingResolver {
    private static final long[] EMPTY_LONGS = new long[0];

    public static final int DEFAULT_MANUAL_BASE_CORES = 1;
    public static final int DEFAULT_MANUAL_HEAT_HU = 10;
    public static final long DEFAULT_MANUAL_RAM_MB = 16L;

    private static final Identifier MC_FURNACE = Identifier.withDefaultNamespace("furnace");
    private static final Identifier MC_BLAST_FURNACE = Identifier.withDefaultNamespace("blast_furnace");
    private static final Identifier MC_SMOKER = Identifier.withDefaultNamespace("smoker");
    private static final Identifier BS_WAFER_PRESS = Identifier.fromNamespaceAndPath("beyondstorage", "wafer_press");
    private static final Identifier BS_CONDENSATE_EXTRACTOR =
            Identifier.fromNamespaceAndPath("beyondstorage", "condensate_extractor");

    private static final Identifier RT_SMELTING = Identifier.withDefaultNamespace("smelting");
    private static final Identifier RT_BLASTING = Identifier.withDefaultNamespace("blasting");
    private static final Identifier RT_SMOKING = Identifier.withDefaultNamespace("smoking");
    private static final Identifier RT_WAFER_PRESSING =
            Identifier.fromNamespaceAndPath("beyondstorage", "wafer_pressing");
    private static final Identifier RT_CONDENSATE_EXTRACTING =
            Identifier.fromNamespaceAndPath("beyondstorage", "condensate_extracting");

    private static final Map<Identifier, Identifier> BUILT_IN_BLOCK_TO_RECIPE_TYPE = Map.of(
            MC_FURNACE, RT_SMELTING,
            MC_BLAST_FURNACE, RT_BLASTING,
            MC_SMOKER, RT_SMOKING,
            BS_WAFER_PRESS, RT_WAFER_PRESSING,
            BS_CONDENSATE_EXTRACTOR, RT_CONDENSATE_EXTRACTING
    );

    /**
     * Resolved binding descriptor for a single {@link GateMode#CRAFTING_PROVIDER} gate.
     */
    public record ResolvedProviderBinding(
            long gateId,
            int priority,
            @Nullable Identifier targetBlockId,
            List<Identifier> boundRecipeTypes,
            byte filterMode,
            List<Identifier> filterIds,
            List<ManualProcessingPattern> manualPatterns,
            @Nullable ResearchProfileDefinition matchedProfile
    ) {
        public ResolvedProviderBinding {
            boundRecipeTypes = (boundRecipeTypes == null) ? List.of() : List.copyOf(boundRecipeTypes);
            filterMode = GateFilterMatcher.clampFilterMode(filterMode);
            filterIds = (filterIds == null) ? List.of() : List.copyOf(filterIds);
            manualPatterns = (manualPatterns == null) ? List.of() : List.copyOf(manualPatterns);
        }

        public boolean matchesRecipeOutput(@Nullable Identifier outputId) {
            return matchesOutputFilter(this.filterMode, this.filterIds, outputId);
        }

        public boolean bindsRecipeType(@Nullable Identifier recipeTypeId) {
            return recipeTypeId != null && this.boundRecipeTypes.contains(recipeTypeId);
        }
    }

    private CraftingProviderBindingResolver() {
    }

    /**
     * Evaluates a provider gate output filter:
     * <ul>
     *     <li>Empty filter on WHITELIST: allows all recipes of the bound machine.</li>
     *     <li>Non-empty filter on WHITELIST: allows only recipes whose output ID is listed.</li>
     *     <li>BLACKLIST: excludes recipes whose output ID is listed.</li>
     * </ul>
     */
    public static boolean matchesOutputFilter(
            byte filterMode,
            @Nullable List<Identifier> filterIds,
            @Nullable Identifier outputId
    ) {
        return GateFilterMatcher.matchesImporter(filterMode, filterIds, outputId);
    }

    /**
     * Maps a target machine block ID to its deterministic auto-bound {@code RecipeType} IDs using
     * built-in mappings plus any matching datapack {@link ResearchProfileDefinition} entries.
     */
    public static List<Identifier> resolveBoundRecipeTypes(
            @Nullable Identifier targetBlockId,
            @Nullable Collection<ResearchProfileDefinition> profiles
    ) {
        if (targetBlockId == null) {
            return List.of();
        }
        Set<Identifier> types = new LinkedHashSet<>();
        Identifier builtIn = BUILT_IN_BLOCK_TO_RECIPE_TYPE.get(targetBlockId);
        if (builtIn != null) {
            types.add(builtIn);
        }
        if (profiles != null) {
            for (ResearchProfileDefinition profile : profiles) {
                if (profile == null) {
                    continue;
                }
                if (profile.targetBlock().isPresent()
                        && targetBlockId.equals(profile.targetBlock().get())
                        && profile.targetRecipeType().isPresent()) {
                    types.add(profile.targetRecipeType().get());
                }
            }
        }
        return types.isEmpty() ? List.of() : List.copyOf(types);
    }

    /**
     * Pure FML-free binding resolution from explicit gate parameters.
     */
    public static Optional<ResolvedProviderBinding> resolve(
            long gateId,
            byte mode,
            int priority,
            @Nullable Identifier targetBlockId,
            byte filterMode,
            @Nullable List<Identifier> filterIds,
            @Nullable List<ManualProcessingPattern> processingPatterns,
            @Nullable Collection<ResearchProfileDefinition> profiles
    ) {
        if (gateId <= 0L || mode != GateMode.CRAFTING_PROVIDER) {
            return Optional.empty();
        }
        List<Identifier> boundTypes = resolveBoundRecipeTypes(targetBlockId, profiles);
        ResearchProfileDefinition matchedProfile = findBlockProfile(targetBlockId, profiles);

        List<ManualProcessingPattern> validPatterns = List.of();
        if (processingPatterns != null && !processingPatterns.isEmpty()) {
            List<ManualProcessingPattern> filtered = new ArrayList<>(processingPatterns.size());
            for (ManualProcessingPattern pattern : processingPatterns) {
                if (pattern != null && pattern.isValid()) {
                    filtered.add(pattern);
                }
            }
            validPatterns = List.copyOf(filtered);
        }

        return Optional.of(new ResolvedProviderBinding(
                gateId,
                priority,
                targetBlockId,
                boundTypes,
                filterMode,
                filterIds,
                validPatterns,
                matchedProfile
        ));
    }

    /**
     * Resolves a {@link LoadedGateEndpoint} against an explicit {@code targetBlockId}.
     */
    public static Optional<ResolvedProviderBinding> resolve(
            @Nullable LoadedGateEndpoint endpoint,
            @Nullable Identifier targetBlockId,
            @Nullable Collection<ResearchProfileDefinition> profiles
    ) {
        if (endpoint == null || !endpoint.isEndpointValid()) {
            return Optional.empty();
        }
        return resolve(
                endpoint.getGateId(),
                endpoint.getMode(),
                endpoint.getPriority(),
                targetBlockId,
                endpoint.getFilterMode(),
                endpoint.getActiveFilterIds(),
                endpoint.getProcessingPatterns(),
                profiles
        );
    }

    /**
     * Live server-side resolution reading the block immediately in front of {@code endpoint}.
     * Returns empty if the target chunk is unloaded or the gate is not a valid provider.
     */
    public static Optional<ResolvedProviderBinding> resolveLive(
            @Nullable LoadedGateEndpoint endpoint,
            @Nullable Collection<ResearchProfileDefinition> profiles
    ) {
        if (endpoint == null || !endpoint.isEndpointValid() || endpoint.getMode() != GateMode.CRAFTING_PROVIDER) {
            return Optional.empty();
        }
        ServerLevel level = endpoint.getServerLevel();
        Identifier targetBlockId = null;
        if (level != null) {
            BlockPos targetPos = endpoint.getHostPos().relative(endpoint.getFacing());
            if (!level.isLoaded(targetPos)) {
                return Optional.empty();
            }
            targetBlockId = BuiltInRegistries.BLOCK.getKey(level.getBlockState(targetPos).getBlock());
        }
        return resolve(endpoint, targetBlockId, profiles);
    }

    /**
     * Converts valid manual {@link ManualProcessingPattern}s into core {@link RecipeEntry}
     * definitions bound directly to {@code gateId} ({@code kernelId = 0, externalGateId = gateId}).
     */
    public static List<RecipeEntry> resolveManualPatterns(
            long gateId,
            @Nullable List<ManualProcessingPattern> patterns,
            ResourceVariantRegistry variants,
            NetworkRecipeSyncService.RecipeIdAllocator idAllocator
    ) {
        if (gateId <= 0L || patterns == null || patterns.isEmpty()) {
            return List.of();
        }
        List<RecipeEntry> out = new ArrayList<>(patterns.size());
        for (ManualProcessingPattern pattern : patterns) {
            if (pattern == null || !pattern.isValid()) {
                continue;
            }
            Map<Long, Long> mergedInputs = new LinkedHashMap<>(pattern.inputs().size() * 2);
            boolean allInputsValid = true;
            for (ManualProcessingPattern.PatternResourceEntry in : pattern.inputs()) {
                if (in == null || in.resourceId() == null || in.amount() <= 0L) {
                    allInputsValid = false;
                    break;
                }
                long key = internPatternResource(variants, in);
                if (!ResourceKey.isValid(key)) {
                    allInputsValid = false;
                    break;
                }
                IngredientCanonicalResolver.addMergedInput(mergedInputs, key, in.amount());
            }
            if (!allInputsValid || mergedInputs.isEmpty()) {
                continue;
            }

            ManualProcessingPattern.PatternResourceEntry output = pattern.output();
            if (output == null || output.resourceId() == null || output.amount() <= 0L) {
                continue;
            }
            long outKey = internPatternResource(variants, output);
            if (!ResourceKey.isValid(outKey)) {
                continue;
            }

            IngredientCanonicalResolver.MergedInputs inputs =
                    IngredientCanonicalResolver.toMergedInputs(mergedInputs);
            if (inputs.isEmpty()) {
                continue;
            }

            String canonicalKey = "manual/" + gateId + "/" + pattern.patternId();
            int recipeId = idAllocator.getOrAllocateRecipeId((short) 0, canonicalKey);
            if (recipeId <= 0) {
                continue;
            }

            out.add(new RecipeEntry(
                    recipeId,
                    (short) 0,
                    gateId,
                    inputs.keys(),
                    inputs.amounts(),
                    EMPTY_LONGS,
                    outKey,
                    output.amount(),
                    DEFAULT_MANUAL_BASE_CORES,
                    Math.max(1, pattern.baseStepTicks()),
                    Math.max(0L, pattern.baseFeCost()),
                    DEFAULT_MANUAL_HEAT_HU,
                    DEFAULT_MANUAL_RAM_MB
            ));
        }
        return out;
    }

    private static long internPatternResource(
            ResourceVariantRegistry variants,
            ManualProcessingPattern.PatternResourceEntry entry
    ) {
        return (entry.resourceKind() == ResourceKind.FLUID)
                ? variants.internPlainFluid(entry.resourceId())
                : variants.internPlainItem(entry.resourceId());
    }

    private static @Nullable ResearchProfileDefinition findBlockProfile(
            @Nullable Identifier targetBlockId,
            @Nullable Collection<ResearchProfileDefinition> profiles
    ) {
        if (targetBlockId == null || profiles == null) {
            return null;
        }
        for (ResearchProfileDefinition profile : profiles) {
            if (profile != null
                    && profile.targetBlock().isPresent()
                    && targetBlockId.equals(profile.targetBlock().get())) {
                return profile;
            }
        }
        return null;
    }
}
