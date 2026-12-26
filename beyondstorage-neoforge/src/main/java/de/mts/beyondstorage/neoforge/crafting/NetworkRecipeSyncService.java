package de.mts.beyondstorage.neoforge.crafting;

import de.mts.beyondstorage.core.crafting.RecipeEntry;
import de.mts.beyondstorage.core.crafting.RecipeTable;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.research.EmulationKernelSpec;
import de.mts.beyondstorage.core.research.EnergyClass;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.neoforge.api.ExoticCostAdapter;
import de.mts.beyondstorage.neoforge.api.ExoticTranslationResult;
import de.mts.beyondstorage.neoforge.crafting.CraftingProviderBindingResolver.ResolvedProviderBinding;
import de.mts.beyondstorage.neoforge.data.research.ExoticCostDefinition;
import de.mts.beyondstorage.neoforge.data.research.ResearchProfileDefinition;
import de.mts.beyondstorage.neoforge.data.research.ResearchProfileResolver;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.recipe.WaferPressingRecipe;
import de.mts.beyondstorage.neoforge.registry.ModRecipeTypes;
import de.mts.beyondstorage.neoforge.research.exotic.ExoticCostAdapterRegistry;
import de.mts.beyondstorage.neoforge.runtime.ExtractorRecipeCatalog;
import de.mts.beyondstorage.neoforge.runtime.LoadedGateEndpoint;
import de.mts.beyondstorage.neoforge.runtime.NetworkTopologyService;
import de.mts.beyondstorage.neoforge.runtime.ResourceVariantRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.StonecutterRecipe;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.fluids.FluidStackTemplate;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Synchronizes live Minecraft {@code 26.1.2} recipes, datapack {@code research_profiles},
 * Class-C exotic cost translations, and gate-bound {@code ManualProcessingPattern}s into a
 * network's core {@link RecipeTable}.
 *
 * <p>Uses the 13-argument {@link RecipeEntry} constructor preserving reusable catalysts in
 * {@code catalystKeys} (never consumed from storage).
 */
public final class NetworkRecipeSyncService {
    private static final long[] EMPTY_LONGS = new long[0];

    public static final int STAGE1_BASE_CORES = 1;
    public static final int STAGE1_STEP_TICKS = 4;
    public static final long STAGE1_FE_COST = 10L;
    public static final int STAGE1_HEAT_HU = 2;
    public static final long STAGE1_RAM_MB = 4L;

    private static final Identifier RT_CRAFTING = Identifier.withDefaultNamespace("crafting");
    private static final Identifier RT_STONECUTTING = Identifier.withDefaultNamespace("stonecutting");
    private static final Identifier RT_SMELTING = Identifier.withDefaultNamespace("smelting");
    private static final Identifier RT_BLASTING = Identifier.withDefaultNamespace("blasting");
    private static final Identifier RT_SMOKING = Identifier.withDefaultNamespace("smoking");
    private static final Identifier RT_WAFER_PRESSING =
            Identifier.fromNamespaceAndPath("beyondstorage", "wafer_pressing");
    private static final Identifier RT_CONDENSATE_EXTRACTING =
            Identifier.fromNamespaceAndPath("beyondstorage", "condensate_extracting");

    private static final Identifier MC_CRAFTING_TABLE = Identifier.withDefaultNamespace("crafting_table");
    private static final Identifier MC_STONECUTTER = Identifier.withDefaultNamespace("stonecutter");
    private static final Identifier MC_FURNACE = Identifier.withDefaultNamespace("furnace");
    private static final Identifier MC_BLAST_FURNACE = Identifier.withDefaultNamespace("blast_furnace");
    private static final Identifier MC_SMOKER = Identifier.withDefaultNamespace("smoker");
    private static final Identifier BS_WAFER_PRESS =
            Identifier.fromNamespaceAndPath("beyondstorage", "wafer_press");
    private static final Identifier BS_CONDENSATE_EXTRACTOR =
            Identifier.fromNamespaceAndPath("beyondstorage", "condensate_extractor");

    private static final Set<Identifier> BUILT_IN_RECIPE_TYPES = Set.of(
            RT_CRAFTING,
            RT_STONECUTTING,
            RT_SMELTING,
            RT_BLASTING,
            RT_SMOKING,
            RT_WAFER_PRESSING,
            RT_CONDENSATE_EXTRACTING
    );

    /**
     * Infers the canonical station block identifier for built-in recipe types.
     */
    public static @Nullable Identifier inferredStationForRecipeType(@Nullable Identifier recipeTypeId) {
        if (recipeTypeId == null) {
            return null;
        }
        if (RT_CRAFTING.equals(recipeTypeId)) {
            return MC_CRAFTING_TABLE;
        }
        if (RT_STONECUTTING.equals(recipeTypeId)) {
            return MC_STONECUTTER;
        }
        if (RT_SMELTING.equals(recipeTypeId)) {
            return MC_FURNACE;
        }
        if (RT_BLASTING.equals(recipeTypeId)) {
            return MC_BLAST_FURNACE;
        }
        if (RT_SMOKING.equals(recipeTypeId)) {
            return MC_SMOKER;
        }
        if (RT_WAFER_PRESSING.equals(recipeTypeId)) {
            return BS_WAFER_PRESS;
        }
        if (RT_CONDENSATE_EXTRACTING.equals(recipeTypeId)) {
            return BS_CONDENSATE_EXTRACTOR;
        }
        return null;
    }

    /**
     * Resolves the canonical station identifier shared by {@link NetworkRecipeSyncService} and
     * {@code ResearchStationBridge} so both always allocate identical {@code kernelId} and
     * {@code recipeId} values.
     */
    public static Identifier resolveCanonicalStationId(
            @Nullable ResearchProfileDefinition profile,
            Identifier recipeTypeId
    ) {
        if (profile != null && profile.targetBlock().isPresent()) {
            return profile.targetBlock().get();
        }
        Identifier inferred = inferredStationForRecipeType(recipeTypeId);
        return (inferred != null) ? inferred : recipeTypeId;
    }

    /**
     * FML-free allocator assigning stable integer recipe IDs for {@code (kernelId, canonicalKey)}.
     */
    @FunctionalInterface
    public interface RecipeIdAllocator {
        int getOrAllocateRecipeId(short kernelId, String canonicalKey);
    }

    /**
     * FML-free allocator assigning stable short kernel IDs for station/recipe-type identifiers.
     */
    @FunctionalInterface
    public interface KernelIdAllocator {
        short getOrAllocateKernelId(Identifier stationId);
    }

    /**
     * Sync diagnostics for CLI, telemetry, and automated audits.
     */
    public record SyncStats(
            int syncedCount,
            int blacklistedCount,
            int manualPatternCount,
            int stage1VirtualCount,
            int stage2MachineCount
    ) {
        public static final SyncStats EMPTY = new SyncStats(0, 0, 0, 0, 0);
    }

    private record OutputRef(Identifier id, long count) {
    }

    private volatile SyncStats lastStats = SyncStats.EMPTY;

    public SyncStats getLastStats() {
        return this.lastStats;
    }

    /**
     * Hard-blacklist predicate for dynamic/special recipes that cannot be represented statically.
     */
    public static boolean shouldBlacklist(@Nullable Recipe<?> recipe) {
        return recipe == null || recipe instanceof CustomRecipe || recipe.isSpecial();
    }

    /**
     * FML-free validation predicate enforcing the recipe sync hard blacklist.
     */
    public static boolean shouldBlacklistRaw(
            boolean isSpecialOrCustom,
            int validInputCount,
            long outputAmount,
            short kernelId,
            long externalGateId,
            boolean kernelVirtualizable
    ) {
        if (isSpecialOrCustom || validInputCount <= 0 || outputAmount <= 0L) {
            return true;
        }
        return kernelId > 0 && !kernelVirtualizable && externalGateId <= 0L;
    }

    /**
     * Convenience entrypoint wired directly to {@link NetworkTopologyService}.
     */
    public SyncStats syncNetwork(
            ServerLevel level,
            NetworkState netState,
            ResourceVariantRegistry variants,
            NetworkTopologyService topo,
            Collection<ResearchProfileDefinition> profiles,
            Collection<LoadedGateEndpoint> loadedGates,
            ExoticCostAdapterRegistry exoticAdapters,
            ScalingSnapshot scaling
    ) {
        SyncStats stats = syncAll(
                level,
                netState,
                variants,
                topo::getOrAllocateRecipeId,
                topo::getOrAllocateKernelId,
                profiles,
                loadedGates,
                exoticAdapters,
                scaling,
                true
        );
        this.lastStats = stats;
        return stats;
    }

    /**
     * Full recipe sync rebuilding the network's {@link RecipeTable} deterministically.
     */
    public static SyncStats syncAll(
            ServerLevel level,
            NetworkState netState,
            ResourceVariantRegistry variants,
            RecipeIdAllocator recipeIds,
            KernelIdAllocator kernelIds,
            Collection<ResearchProfileDefinition> profiles,
            Collection<LoadedGateEndpoint> loadedGates,
            ExoticCostAdapterRegistry exoticAdapters,
            ScalingSnapshot scaling,
            boolean clearExisting
    ) {
        ScalingSnapshot effectiveScaling = (scaling == null) ? ScalingSnapshot.DEFAULT : scaling;
        ExoticCostAdapterRegistry effectiveAdapters =
                (exoticAdapters == null) ? ExoticCostAdapterRegistry.SHARED : exoticAdapters;
        Collection<ResearchProfileDefinition> effectiveProfiles = (profiles == null) ? List.of() : profiles;

        RecipeTable table = netState.getRecipeTable();
        if (clearExisting) {
            table.clear();
        }

        // 1. Resolve live CRAFTING_PROVIDER gates deterministically (priority desc, gateId asc).
        List<ResolvedProviderBinding> bindings = new ArrayList<>();
        if (loadedGates != null) {
            for (LoadedGateEndpoint endpoint : loadedGates) {
                CraftingProviderBindingResolver.resolveLive(endpoint, effectiveProfiles)
                        .ifPresent(bindings::add);
            }
        }
        bindings.sort(Comparator.comparingInt(ResolvedProviderBinding::priority).reversed()
                .thenComparingLong(ResolvedProviderBinding::gateId));

        Map<Identifier, List<ResolvedProviderBinding>> bindingsByRecipeType = new LinkedHashMap<>();
        for (ResolvedProviderBinding binding : bindings) {
            for (Identifier typeId : binding.boundRecipeTypes()) {
                bindingsByRecipeType.computeIfAbsent(typeId, ignored -> new ArrayList<>()).add(binding);
            }
        }

        // 2. Determine all recipe types to scan (built-ins + datapack research_profiles) and
        // idempotently register every profile's EmulationKernelSpec before any ResearchBay opens.
        Set<Identifier> scanTypes = new LinkedHashSet<>(BUILT_IN_RECIPE_TYPES);
        Set<Short> registeredKernelIds = new HashSet<>();
        for (ResearchProfileDefinition profile : effectiveProfiles) {
            if (profile == null) {
                continue;
            }
            if (profile.targetRecipeType().isPresent()) {
                scanTypes.add(profile.targetRecipeType().get());
            }
            Identifier canonicalProfileStation = profile.targetBlock().orElseGet(
                    () -> profile.targetRecipeType()
                            .map(rt -> resolveCanonicalStationId(profile, rt))
                            .orElse(null)
            );
            if (canonicalProfileStation != null) {
                short kId = kernelIds.getOrAllocateKernelId(canonicalProfileStation);
                if (kId > 0 && registeredKernelIds.add(kId)) {
                    EmulationKernelSpec spec = ResearchProfileResolver.toKernelSpec(
                            kId, profile, effectiveScaling, effectiveAdapters
                    );
                    netState.getResearchManager().applyConfigUpdate(spec, netState.getComputePool());
                }
            }
        }

        int synced = 0;
        int blacklisted = 0;
        int manualCount = 0;
        int stage1Count = 0;
        int stage2Count = 0;
        Set<String> seenRecipes = new HashSet<>();

        // 3. Scan live recipes in deterministic order.
        List<RecipeHolder<?>> allRecipes = new ArrayList<>(level.recipeAccess().getRecipes());
        allRecipes.sort(Comparator.comparing(h -> h.id().identifier().toString()));

        for (RecipeHolder<?> holder : allRecipes) {
            Recipe<?> recipe = holder.value();
            if (shouldBlacklist(recipe)) {
                blacklisted++;
                continue;
            }
            Identifier recipeTypeId = resolveRecipeTypeId(recipe);
            if (recipeTypeId == null) {
                blacklisted++;
                continue;
            }
            if (!scanTypes.contains(recipeTypeId)) {
                continue;
            }

            boolean isStage1BuiltIn = RT_CRAFTING.equals(recipeTypeId) || RT_STONECUTTING.equals(recipeTypeId);
            RecipeEntry entry = buildUnifiedRecipeEntry(
                    holder,
                    recipe,
                    recipeTypeId,
                    isStage1BuiltIn,
                    netState,
                    variants,
                    recipeIds,
                    kernelIds,
                    registeredKernelIds,
                    effectiveProfiles,
                    bindingsByRecipeType,
                    effectiveAdapters,
                    effectiveScaling
            );
            if (entry != null) {
                String canonicalKey = holder.id().identifier().toString();
                String dedupeKey = entry.getOutputKey() + "|" + canonicalKey;
                if (seenRecipes.add(dedupeKey)) {
                    table.register(entry);
                    synced++;
                    if (isStage1BuiltIn) {
                        stage1Count++;
                    } else {
                        stage2Count++;
                    }
                }
            } else {
                blacklisted++;
            }
        }

        // 4. Built-in condensate_extractor catalog (not stored in vanilla RecipeManager).
        int[] extCounts = syncExtractorCatalog(
                table,
                netState,
                variants,
                recipeIds,
                kernelIds,
                registeredKernelIds,
                seenRecipes,
                effectiveProfiles,
                bindingsByRecipeType,
                effectiveAdapters,
                effectiveScaling
        );
        synced += extCounts[0];
        stage2Count += extCounts[0];
        blacklisted += extCounts[1];

        // 5. Manual processing patterns bound directly to CRAFTING_PROVIDER gates.
        for (ResolvedProviderBinding binding : bindings) {
            List<RecipeEntry> manualEntries = CraftingProviderBindingResolver.resolveManualPatterns(
                    binding.gateId(),
                    binding.manualPatterns(),
                    variants,
                    recipeIds
            );
            for (RecipeEntry entry : manualEntries) {
                String dedupeKey = entry.getOutputKey() + "|manual/" + binding.gateId() + "/" + entry.getRecipeId();
                if (seenRecipes.add(dedupeKey)) {
                    table.register(entry);
                    synced++;
                    manualCount++;
                }
            }
        }

        return new SyncStats(synced, blacklisted, manualCount, stage1Count, stage2Count);
    }

    private static @Nullable Identifier resolveRecipeTypeId(Recipe<?> recipe) {
        if (recipe instanceof WaferPressingRecipe || recipe.getType() == ModRecipeTypes.WAFER_PRESSING.get()) {
            return RT_WAFER_PRESSING;
        }
        if (recipe.getType() == RecipeType.CRAFTING) {
            return RT_CRAFTING;
        }
        if (recipe.getType() == RecipeType.STONECUTTING || recipe instanceof StonecutterRecipe) {
            return RT_STONECUTTING;
        }
        if (recipe.getType() == RecipeType.SMELTING) {
            return RT_SMELTING;
        }
        if (recipe.getType() == RecipeType.BLASTING) {
            return RT_BLASTING;
        }
        if (recipe.getType() == RecipeType.SMOKING) {
            return RT_SMOKING;
        }
        return BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
    }

    private static @Nullable RecipeEntry buildUnifiedRecipeEntry(
            RecipeHolder<?> holder,
            Recipe<?> recipe,
            Identifier recipeTypeId,
            boolean isStage1BuiltIn,
            NetworkState netState,
            ResourceVariantRegistry variants,
            RecipeIdAllocator recipeIds,
            KernelIdAllocator kernelIds,
            Set<Short> registeredKernelIds,
            Collection<ResearchProfileDefinition> profiles,
            Map<Identifier, List<ResolvedProviderBinding>> bindingsByRecipeType,
            ExoticCostAdapterRegistry exoticAdapters,
            ScalingSnapshot scaling
    ) {
        Map<Long, Long> mergedInputs = new LinkedHashMap<>();
        Map<Long, List<Long>> mergedAlts = new LinkedHashMap<>();
        List<Long> catalystList = new ArrayList<>();
        OutputRef outRef = null;
        int baseStepTicks = isStage1BuiltIn ? STAGE1_STEP_TICKS : 20;
        long baseFeCost = isStage1BuiltIn ? STAGE1_FE_COST : 200L;

        if (recipe instanceof WaferPressingRecipe wp) {
            // Reusable wafer press mask is strictly a catalyst (never consumed).
            IngredientCanonicalResolver.resolveCanonicalIdentifier(wp.mask())
                    .map(variants::internPlainItem)
                    .filter(ResourceKey::isValid)
                    .ifPresent(catalystList::add);
            addCanonicalSizedIngredient(wp.input(), variants, mergedInputs, mergedAlts);
            if (wp.secondary().isPresent()) {
                addCanonicalSizedIngredient(wp.secondary().get(), variants, mergedInputs, mergedAlts);
            }
            if (wp.fluid().isPresent()) {
                FluidStackTemplate ft = wp.fluid().get();
                Fluid fluid = ft.fluid().value();
                if (fluid != Fluids.EMPTY && ft.amount() > 0) {
                    Identifier fid = BuiltInRegistries.FLUID.getKey(fluid);
                    long fkey = variants.internPlainFluid(fid);
                    IngredientCanonicalResolver.addMergedInput(mergedInputs, fkey, ft.amount());
                }
            }
            ItemStackTemplate res = wp.result();
            Item outItem = res.item().value();
            if (outItem != Items.AIR && res.count() > 0) {
                outRef = new OutputRef(BuiltInRegistries.ITEM.getKey(outItem), res.count());
            }
            baseStepTicks = Math.max(1, wp.ticks());
            baseFeCost = Math.max(0L, wp.fe());
        } else if (recipe instanceof StonecutterRecipe sc) {
            addCanonicalIngredient(sc.input(), 1L, variants, mergedInputs, mergedAlts);
            outRef = extractOutputFromDisplay(sc.display());
            if (outRef == null) {
                outRef = extractOutputFromSlotDisplay(sc.resultDisplay());
            }
        } else if (recipe instanceof AbstractCookingRecipe cooking) {
            addCanonicalIngredient(cooking.input(), 1L, variants, mergedInputs, mergedAlts);
            outRef = extractOutputFromDisplay(cooking.display());
            if (outRef == null) {
                try {
                    ItemStack assembled = cooking.assemble(new SingleRecipeInput(ItemStack.EMPTY));
                    if (!assembled.isEmpty()) {
                        outRef = new OutputRef(BuiltInRegistries.ITEM.getKey(assembled.getItem()), assembled.getCount());
                    }
                } catch (Throwable ignored) {
                    outRef = null;
                }
            }
            baseStepTicks = Math.max(1, cooking.cookingTime());
            baseFeCost = Math.max(0L, (long) baseStepTicks * 10L);
        } else {
            for (Ingredient ing : recipe.placementInfo().ingredients()) {
                addCanonicalIngredient(ing, 1L, variants, mergedInputs, mergedAlts);
            }
            outRef = extractOutputFromDisplay(recipe.display());
        }

        if (outRef == null || outRef.count() <= 0L) {
            return null;
        }
        long outKey = variants.internPlainItem(outRef.id());
        if (!ResourceKey.isValid(outKey)) {
            return null;
        }

        Identifier inferredStation = inferredStationForRecipeType(recipeTypeId);
        ResearchProfileDefinition profile = ResearchProfileResolver.resolve(
                profiles, inferredStation, recipeTypeId, holder.id().identifier().getNamespace()
        ).orElse(null);

        applyPreservedCatalysts(profile, variants, mergedInputs, mergedAlts, catalystList);
        if (mergedInputs.isEmpty()) {
            return null;
        }

        long exoticExtraFe = applyExoticCostAdapter(profile, exoticAdapters, variants, mergedInputs);
        baseFeCost = IngredientCanonicalResolver.saturatingAdd(baseFeCost, exoticExtraFe);

        long boundGateId = findBoundGateId(bindingsByRecipeType.get(recipeTypeId), outRef.id());
        boolean virtualizable = isKernelVirtualizable(profile, exoticAdapters, scaling);
        Identifier canonicalStationId = resolveCanonicalStationId(profile, recipeTypeId);
        short kernelId = kernelIds.getOrAllocateKernelId(canonicalStationId);

        if (kernelId > 0 && profile != null && registeredKernelIds.add(kernelId)) {
            EmulationKernelSpec spec = ResearchProfileResolver.toKernelSpec(
                    kernelId, profile, scaling, exoticAdapters
            );
            netState.getResearchManager().applyConfigUpdate(spec, netState.getComputePool());
        }

        if (shouldBlacklistRaw(false, mergedInputs.size(), outRef.count(), kernelId, boundGateId, virtualizable)) {
            return null;
        }

        IngredientCanonicalResolver.MergedInputsWithAlternatives inputs =
                IngredientCanonicalResolver.toMergedInputsWithAlternatives(mergedInputs, mergedAlts);
        if (inputs.isEmpty()) {
            return null;
        }
        long[] catalysts = IngredientCanonicalResolver.uniqueValidKeys(catalystList);

        int baseCores = isStage1BuiltIn ? STAGE1_BASE_CORES : 1;
        int tierBonus = (profile != null) ? Math.max(1, profile.complexityTier()) : 1;
        int heatHu = isStage1BuiltIn ? STAGE1_HEAT_HU : Math.max(10, tierBonus * 25);
        long ramMb = isStage1BuiltIn ? STAGE1_RAM_MB : Math.max(16L, 16L * (long) tierBonus);

        String canonicalKey = holder.id().identifier().toString();
        int recipeId = recipeIds.getOrAllocateRecipeId(kernelId, canonicalKey);
        if (recipeId <= 0) {
            return null;
        }

        return new RecipeEntry(
                recipeId,
                kernelId,
                boundGateId,
                inputs.keys(),
                inputs.amounts(),
                inputs.altOffsets(),
                inputs.altKeys(),
                catalysts,
                outKey,
                outRef.count(),
                baseCores,
                baseStepTicks,
                baseFeCost,
                heatHu,
                ramMb
        );
    }

    private static int[] syncExtractorCatalog(
            RecipeTable table,
            NetworkState netState,
            ResourceVariantRegistry variants,
            RecipeIdAllocator recipeIds,
            KernelIdAllocator kernelIds,
            Set<Short> registeredKernelIds,
            Set<String> seenRecipes,
            Collection<ResearchProfileDefinition> profiles,
            Map<Identifier, List<ResolvedProviderBinding>> bindingsByRecipeType,
            ExoticCostAdapterRegistry exoticAdapters,
            ScalingSnapshot scaling
    ) {
        int synced = 0;
        int blacklisted = 0;
        ResearchProfileDefinition profile = ResearchProfileResolver.resolve(
                profiles, BS_CONDENSATE_EXTRACTOR, RT_CONDENSATE_EXTRACTING, "beyondstorage"
        ).orElse(null);
        boolean virtualizable = isKernelVirtualizable(profile, exoticAdapters, scaling);
        Identifier canonicalStationId = resolveCanonicalStationId(profile, RT_CONDENSATE_EXTRACTING);
        short kernelId = kernelIds.getOrAllocateKernelId(canonicalStationId);
        if (kernelId > 0 && profile != null && registeredKernelIds.add(kernelId)) {
            EmulationKernelSpec spec = ResearchProfileResolver.toKernelSpec(
                    kernelId, profile, scaling, exoticAdapters
            );
            netState.getResearchManager().applyConfigUpdate(spec, netState.getComputePool());
        }
        int tierBonus = (profile != null) ? Math.max(1, profile.complexityTier()) : 1;
        int heatHu = Math.max(10, tierBonus * 25);
        long ramMb = Math.max(16L, 16L * (long) tierBonus);

        for (ExtractorRecipeCatalog.ExtractorRecipe rec : ExtractorRecipeCatalog.ALL) {
            Map<Long, Long> mergedInputs = new LinkedHashMap<>();
            List<Long> catalystList = new ArrayList<>();
            for (ExtractorRecipeCatalog.InputIngredient ing : rec.inputs()) {
                long k = (ing.resourceKind() == ResourceKind.FLUID)
                        ? variants.internPlainFluid(ing.id())
                        : variants.internPlainItem(ing.id());
                IngredientCanonicalResolver.addMergedInput(mergedInputs, k, ing.amountPerUnit());
            }
            long outKey = variants.internPlainFluid(rec.outputFluidId());
            long outAmount = ExtractorRecipeCatalog.UNIT_OUTPUT_MB;
            applyPreservedCatalysts(profile, variants, mergedInputs, null, catalystList);
            long exoticExtraFe = applyExoticCostAdapter(profile, exoticAdapters, variants, mergedInputs);

            long boundGateId = findBoundGateId(bindingsByRecipeType.get(RT_CONDENSATE_EXTRACTING), rec.outputFluidId());
            if (!ResourceKey.isValid(outKey)
                    || shouldBlacklistRaw(false, mergedInputs.size(), outAmount, kernelId, boundGateId, virtualizable)) {
                blacklisted++;
                continue;
            }

            IngredientCanonicalResolver.MergedInputs inputs =
                    IngredientCanonicalResolver.toMergedInputs(mergedInputs);
            if (inputs.isEmpty()) {
                blacklisted++;
                continue;
            }
            long[] catalysts = IngredientCanonicalResolver.uniqueValidKeys(catalystList);

            String canonicalKey = canonicalStationId + "/" + rec.outputFluidId().getPath();
            String dedupeKey = outKey + "|" + canonicalKey;
            if (!seenRecipes.add(dedupeKey)) {
                continue;
            }
            int recipeId = recipeIds.getOrAllocateRecipeId(kernelId, canonicalKey);
            if (recipeId <= 0) {
                blacklisted++;
                continue;
            }

            long feCost = IngredientCanonicalResolver.saturatingAdd(
                    (long) rec.computeFePerTick(200) * 20L, exoticExtraFe);
            table.register(new RecipeEntry(
                    recipeId,
                    kernelId,
                    boundGateId,
                    inputs.keys(),
                    inputs.amounts(),
                    catalysts,
                    outKey,
                    outAmount,
                    Math.max(1, tierBonus),
                    20,
                    feCost,
                    heatHu,
                    ramMb
            ));
            synced++;
        }
        return new int[]{synced, blacklisted};
    }

    private static void applyPreservedCatalysts(
            @Nullable ResearchProfileDefinition profile,
            ResourceVariantRegistry variants,
            Map<Long, Long> mergedInputs,
            @Nullable Map<Long, List<Long>> mergedAlts,
            List<Long> catalystList
    ) {
        if (profile == null || profile.preserveCatalysts().isEmpty()) {
            return;
        }
        for (Identifier catId : profile.preserveCatalysts()) {
            if (catId == null) {
                continue;
            }
            long catKey = variants.internPlainItem(catId);
            if (ResourceKey.isValid(catKey)) {
                // Move matching entry out of consumed inputs so catalysts are never deducted.
                mergedInputs.remove(catKey);
                if (mergedAlts != null) {
                    mergedAlts.remove(catKey);
                }
                catalystList.add(catKey);
            }
        }
    }

    private static long applyExoticCostAdapter(
            @Nullable ResearchProfileDefinition profile,
            ExoticCostAdapterRegistry adapters,
            ResourceVariantRegistry variants,
            Map<Long, Long> mergedInputs
    ) {
        if (profile == null || profile.exoticCost().isEmpty()) {
            return 0L;
        }
        ExoticCostDefinition def = profile.exoticCost().get();
        Optional<ExoticCostAdapter> adapterOpt = adapters.findSupportedAdapter(def);
        if (adapterOpt.isEmpty()) {
            return 0L;
        }
        ExoticTranslationResult tr = adapterOpt.get().translateToCoreCosts(def, 1L);
        if (tr == null) {
            return 0L;
        }
        if (tr.substituteResourceId().isPresent() && tr.substituteAmount() > 0L) {
            Identifier subId = tr.substituteResourceId().get();
            long subKey = (tr.substituteResourceKind() == ResourceKind.FLUID)
                    ? variants.internPlainFluid(subId)
                    : variants.internPlainItem(subId);
            IngredientCanonicalResolver.addMergedInput(mergedInputs, subKey, tr.substituteAmount());
        }
        return Math.max(0L, tr.additionalFe());
    }

    private static boolean isKernelVirtualizable(
            @Nullable ResearchProfileDefinition profile,
            ExoticCostAdapterRegistry adapters,
            ScalingSnapshot scaling
    ) {
        if (profile == null) {
            return scaling.allowUnprofiledClassC();
        }
        if (!profile.virtualizable()) {
            return false;
        }
        byte energyClass = ResearchProfileResolver.parseEnergyClass(profile.energyClass());
        if (energyClass == EnergyClass.CLASS_C_EXOTIC) {
            return profile.exoticCost()
                    .flatMap(adapters::findSupportedAdapter)
                    .isPresent();
        }
        return true;
    }

    private static long findBoundGateId(
            @Nullable List<ResolvedProviderBinding> bindings,
            Identifier outputId
    ) {
        if (bindings == null || bindings.isEmpty()) {
            return 0L;
        }
        for (ResolvedProviderBinding binding : bindings) {
            if (binding.matchesRecipeOutput(outputId)) {
                return binding.gateId();
            }
        }
        return 0L;
    }

    private static void addCanonicalSizedIngredient(
            SizedIngredient sized,
            ResourceVariantRegistry variants,
            Map<Long, Long> mergedInputs,
            Map<Long, List<Long>> mergedAlts
    ) {
        addCanonicalIngredient(sized.ingredient(), Math.max(1L, sized.count()), variants, mergedInputs, mergedAlts);
    }

    private static void addCanonicalIngredient(
            Ingredient ingredient,
            long count,
            ResourceVariantRegistry variants,
            Map<Long, Long> mergedInputs,
            Map<Long, List<Long>> mergedAlts
    ) {
        if (count <= 0L) {
            return;
        }
        List<Identifier> altIds = IngredientCanonicalResolver.resolveAlternativeIdentifiers(ingredient);
        if (altIds.isEmpty()) {
            return;
        }
        long[] altKeys = new long[altIds.size()];
        int validCount = 0;
        for (Identifier altId : altIds) {
            long k = variants.internPlainItem(altId);
            if (ResourceKey.isValid(k)) {
                altKeys[validCount++] = k;
            }
        }
        if (validCount == 0) {
            return;
        }
        if (validCount != altKeys.length) {
            altKeys = java.util.Arrays.copyOf(altKeys, validCount);
        }
        IngredientCanonicalResolver.addMergedInputWithAlternatives(mergedInputs, mergedAlts, altKeys, count);
    }

    private static @Nullable OutputRef extractOutputFromDisplay(List<RecipeDisplay> displays) {
        if (displays == null || displays.isEmpty()) {
            return null;
        }
        for (RecipeDisplay display : displays) {
            OutputRef ref = extractOutputFromSlotDisplay(display.result());
            if (ref != null) {
                return ref;
            }
        }
        return null;
    }

    private static @Nullable OutputRef extractOutputFromSlotDisplay(SlotDisplay resultSlot) {
        if (resultSlot instanceof SlotDisplay.ItemStackSlotDisplay stackDisp) {
            ItemStackTemplate tmpl = stackDisp.stack();
            Item item = tmpl.item().value();
            if (item != Items.AIR && tmpl.count() > 0) {
                return new OutputRef(BuiltInRegistries.ITEM.getKey(item), tmpl.count());
            }
        } else if (resultSlot instanceof SlotDisplay.ItemSlotDisplay itemDisp) {
            Item item = itemDisp.item().value();
            if (item != Items.AIR) {
                return new OutputRef(BuiltInRegistries.ITEM.getKey(item), 1L);
            }
        }
        return null;
    }
}
