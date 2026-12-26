package de.mts.beyondstorage.neoforge.research;

import de.mts.beyondstorage.core.crafting.RecipeEntry;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.research.ComplexityCalculator;
import de.mts.beyondstorage.core.research.EmulationKernelSpec;
import de.mts.beyondstorage.core.research.ResearchStartResult;
import de.mts.beyondstorage.core.research.ResearchTier;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.neoforge.data.research.ResearchProfileDefinition;
import de.mts.beyondstorage.neoforge.data.research.ResearchProfileResolver;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.registry.ModDatapackRegistries;
import de.mts.beyondstorage.neoforge.registry.ModRecipeTypes;
import de.mts.beyondstorage.neoforge.recipe.WaferPressingRecipe;
import de.mts.beyondstorage.neoforge.research.exotic.ExoticCostAdapterRegistry;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.ExtractorRecipeCatalog;
import de.mts.beyondstorage.neoforge.runtime.NetworkTopologyService;
import de.mts.beyondstorage.neoforge.runtime.ResourceVariantRegistry;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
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
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Bridge connecting datapack {@link ResearchProfileDefinition}s, live Minecraft {@code 26.1.2}
 * recipes, and core {@code ResearchManager} / {@code RecipeTable} emulation kernels.
 *
 * <p>Core resolution methods ({@link #evaluateStation}, {@link #inferredRecipeType},
 * {@link #computeRecipeAnalysisGcu}, {@link #computeAnalysisFePerTick}, {@link #registerKernelAndRecipes})
 * are 100% FML-free and safe to execute from headless JUnit 5 tests.
 */
public final class ResearchStationBridge {
    public static final int MAX_DISCOVERED_RECIPES = 128;
    public static final long DEFAULT_UNPROFILED_COMPLEXITY = 10L;
    public static final long DEFAULT_UNPROFILED_RAM_MB = 8_192L;
    public static final int DEFAULT_UNPROFILED_TIER = 3;

    private static final Identifier MC_FURNACE = Identifier.withDefaultNamespace("furnace");
    private static final Identifier MC_BLAST_FURNACE = Identifier.withDefaultNamespace("blast_furnace");
    private static final Identifier MC_SMOKER = Identifier.withDefaultNamespace("smoker");
    private static final Identifier MC_CRAFTING_TABLE = Identifier.withDefaultNamespace("crafting_table");
    private static final Identifier MC_STONECUTTER = Identifier.withDefaultNamespace("stonecutter");
    private static final Identifier MC_SMITHING_TABLE = Identifier.withDefaultNamespace("smithing_table");
    private static final Identifier BS_WAFER_PRESS = Identifier.fromNamespaceAndPath("beyondstorage", "wafer_press");
    private static final Identifier BS_CONDENSATE_EXTRACTOR = Identifier.fromNamespaceAndPath("beyondstorage", "condensate_extractor");

    private static final Identifier RT_SMELTING = Identifier.withDefaultNamespace("smelting");
    private static final Identifier RT_BLASTING = Identifier.withDefaultNamespace("blasting");
    private static final Identifier RT_SMOKING = Identifier.withDefaultNamespace("smoking");
    private static final Identifier RT_CRAFTING = Identifier.withDefaultNamespace("crafting");
    private static final Identifier RT_STONECUTTING = Identifier.withDefaultNamespace("stonecutting");
    private static final Identifier RT_SMITHING = Identifier.withDefaultNamespace("smithing");
    private static final Identifier RT_WAFER_PRESSING = Identifier.fromNamespaceAndPath("beyondstorage", "wafer_pressing");
    private static final Identifier RT_CONDENSATE_EXTRACTING = Identifier.fromNamespaceAndPath("beyondstorage", "condensate_extracting");

    public record PreviewEvaluation(
            Identifier stationId,
            @Nullable ResearchProfileDefinition profile,
            EmulationKernelSpec kernelSpec,
            byte energyClass,
            byte researchTier,
            boolean startAllowed,
            byte blockReason,
            int recipeCount
    ) {
    }

    public record DiscoveredStationRecipe(
            String canonicalRecipeKey,
            int recipeId,
            short kernelId,
            String displayLabel,
            Identifier primaryOutputId,
            long outputAmount,
            long requiredAnalysisGcu,
            int analysisFePerTick,
            RecipeEntry coreEntry
    ) {
    }

    private ResearchStationBridge() {
    }

    /**
     * Infers a canonical recipe type ID for well-known vanilla and Beyond Storage crafting stations.
     */
    public static @Nullable Identifier inferredRecipeType(@Nullable Identifier stationId) {
        if (stationId == null) {
            return null;
        }
        if (stationId.equals(MC_FURNACE)) {
            return RT_SMELTING;
        }
        if (stationId.equals(MC_BLAST_FURNACE)) {
            return RT_BLASTING;
        }
        if (stationId.equals(MC_SMOKER)) {
            return RT_SMOKING;
        }
        if (stationId.equals(MC_CRAFTING_TABLE)) {
            return RT_CRAFTING;
        }
        if (stationId.equals(MC_STONECUTTER)) {
            return RT_STONECUTTING;
        }
        if (stationId.equals(MC_SMITHING_TABLE)) {
            return RT_SMITHING;
        }
        if (stationId.equals(BS_WAFER_PRESS)) {
            return RT_WAFER_PRESSING;
        }
        if (stationId.equals(BS_CONDENSATE_EXTRACTOR)) {
            return RT_CONDENSATE_EXTRACTING;
        }
        return null;
    }

    /**
     * FML-free station profile resolution and kernel specification evaluation.
     */
    public static PreviewEvaluation evaluateStation(
            Identifier stationId,
            Collection<ResearchProfileDefinition> profiles,
            ScalingSnapshot scaling,
            ExoticCostAdapterRegistry adapters,
            NetworkTopologyService topo
    ) {
        return evaluateStation(stationId, profiles, scaling, adapters, topo, 0);
    }

    /**
     * Pure helper returning {@code true} only for Stage-2 per-recipe analysis tiers.
     */
    public static boolean isStage2RecipeAnalysisTier(byte researchTier) {
        return researchTier == ResearchTier.TIER_2_RECIPE_ANALYSIS;
    }

    /**
     * FML-free station profile resolution with an explicit discovered recipe count.
     */
    public static PreviewEvaluation evaluateStation(
            Identifier stationId,
            Collection<ResearchProfileDefinition> profiles,
            ScalingSnapshot scaling,
            ExoticCostAdapterRegistry adapters,
            NetworkTopologyService topo,
            int recipeCount
    ) {
        ScalingSnapshot effectiveScaling = (scaling == null) ? ScalingSnapshot.DEFAULT : scaling;
        ExoticCostAdapterRegistry effectiveAdapters = (adapters == null) ? ExoticCostAdapterRegistry.SHARED : adapters;
        Identifier inferredType = inferredRecipeType(stationId);

        Optional<ResearchProfileDefinition> resolved = ResearchProfileResolver.resolve(
                profiles,
                stationId,
                inferredType,
                stationId.getNamespace()
        );

        ResearchProfileDefinition profile = resolved.orElse(null);
        Identifier canonicalStationId = (profile != null && profile.targetBlock().isPresent())
                ? profile.targetBlock().get()
                : stationId;
        short kernelId = topo.getOrAllocateKernelId(canonicalStationId);
        EmulationKernelSpec kernelSpec;
        if (profile != null) {
            kernelSpec = ResearchProfileResolver.toKernelSpec(kernelId, profile, effectiveScaling, effectiveAdapters);
        } else {
            kernelSpec = ResearchProfileResolver.toUnprofiledClassCKernelSpec(
                    kernelId,
                    ComplexityCalculator.calculateHardwareRequiredGcu(DEFAULT_UNPROFILED_COMPLEXITY),
                    DEFAULT_UNPROFILED_RAM_MB,
                    DEFAULT_UNPROFILED_TIER,
                    effectiveScaling
            );
        }

        boolean startAllowed;
        byte blockReason;
        if (!kernelSpec.isVirtualizable()) {
            startAllowed = false;
            blockReason = ResearchStartResult.BLOCKED_NOT_VIRTUALIZABLE;
        } else if (kernelSpec.isExoticBlocked()) {
            startAllowed = false;
            blockReason = ResearchStartResult.BLOCKED_EXOTIC_NO_ADAPTER;
        } else {
            startAllowed = true;
            blockReason = ResearchStartResult.OK;
        }

        return new PreviewEvaluation(
                canonicalStationId,
                profile,
                kernelSpec,
                kernelSpec.getEnergyClass(),
                kernelSpec.getResearchTier(),
                startAllowed,
                blockReason,
                Math.max(0, recipeCount)
        );
    }

    /**
     * FML-free helper computing Stage-2 recipe analysis GCU cost.
     */
    public static long computeRecipeAnalysisGcu(
            @Nullable ResearchProfileDefinition profile,
            int inputCount,
            int tierBonus,
            ScalingSnapshot scaling
    ) {
        ScalingSnapshot effectiveScaling = (scaling == null) ? ScalingSnapshot.DEFAULT : scaling;
        long baseGcu = (profile != null && profile.recipeAnalysisGcu() > 0L)
                ? profile.recipeAnalysisGcu()
                : ComplexityCalculator.calculateRecipeAnalysisGcu(inputCount, 1, tierBonus);
        return Math.max(1L, Math.round((double) baseGcu * effectiveScaling.gcuCostMultiplier()));
    }

    /**
     * FML-free helper computing scaled analysis FE/t.
     */
    public static int computeAnalysisFePerTick(ScalingSnapshot scaling) {
        ScalingSnapshot effectiveScaling = (scaling == null) ? ScalingSnapshot.DEFAULT : scaling;
        return Math.max(0, (int) Math.round(
                (double) ResearchProfileResolver.DEFAULT_ANALYSIS_FE_PER_TICK * effectiveScaling.feConsumptionMultiplier()
        ));
    }

    /**
     * FML-free registration of a resolved kernel specification and its discovered recipes in a
     * network's core {@link NetworkState}.
     */
    public static void registerKernelAndRecipes(
            NetworkState netState,
            EmulationKernelSpec kernelSpec,
            List<DiscoveredStationRecipe> recipes
    ) {
        netState.getResearchManager().applyConfigUpdate(kernelSpec, netState.getComputePool());
        if (recipes != null) {
            for (DiscoveredStationRecipe recipe : recipes) {
                if (netState.getRecipeTable().getRecipeById(recipe.recipeId()) == null) {
                    netState.getRecipeTable().register(recipe.coreEntry());
                }
            }
        }
    }

    /**
     * Pure, FML-free collector gathering ALL Stage-2 recipes across every researched
     * ({@link de.mts.beyondstorage.core.research.KernelStatus#LOADED} or
     * {@link de.mts.beyondstorage.core.research.KernelStatus#UNLOADED}) Stage-2 machine kernel in
     * {@code netState}, strictly excluding Stage-1 kernels ({@code crafting_table}, {@code stonecutter})
     * and manual patterns ({@code kernelId == 0}).
     */
    public static List<de.mts.beyondstorage.neoforge.network.ResearchBayTelemetryPayload.RecipeUiEntry> collectResearchedStage2Recipes(
            NetworkState netState,
            NetworkTopologyService topo,
            ResourceVariantRegistry variants,
            Collection<ResearchProfileDefinition> profiles,
            ScalingSnapshot scaling
    ) {
        if (netState == null || topo == null || variants == null) {
            return List.of();
        }
        ScalingSnapshot effectiveScaling = (scaling == null) ? ScalingSnapshot.DEFAULT : scaling;
        Collection<ResearchProfileDefinition> effectiveProfiles = (profiles == null) ? List.of() : profiles;
        de.mts.beyondstorage.core.research.ResearchManager rm = netState.getResearchManager();

        int kernelCount = rm.getKernelCount();
        if (kernelCount <= 0) {
            return List.of();
        }

        java.util.Map<Short, String> machineNameByKernel = new java.util.LinkedHashMap<>();
        java.util.Map<Short, ResearchProfileDefinition> profileByKernel = new java.util.LinkedHashMap<>();
        java.util.Map<Short, EmulationKernelSpec> specByKernel = new java.util.LinkedHashMap<>();

        for (int i = 0; i < kernelCount; i++) {
            short kId = rm.getKernelIdAt(i);
            EmulationKernelSpec spec = rm.getKernelSpec(kId);
            if (spec == null || !isStage2RecipeAnalysisTier(spec.getResearchTier())) {
                continue;
            }
            if (!rm.isKernelResearched(kId)) {
                continue;
            }
            byte status = rm.getKernelStatus(kId);
            if (status != de.mts.beyondstorage.core.research.KernelStatus.LOADED
                    && status != de.mts.beyondstorage.core.research.KernelStatus.UNLOADED) {
                continue;
            }
            Identifier stationId = topo.getStationIdForKernel(kId);
            String machineName = (stationId != null)
                    ? formatDisplayName(stationId)
                    : ("Kernel #" + kId);
            machineNameByKernel.put(kId, machineName);
            specByKernel.put(kId, spec);
            if (stationId != null) {
                Identifier inferredRt = inferredRecipeType(stationId);
                ResearchProfileResolver.resolve(effectiveProfiles, stationId, inferredRt, stationId.getNamespace())
                        .ifPresent(p -> profileByKernel.put(kId, p));
            }
        }

        if (machineNameByKernel.isEmpty()) {
            return List.of();
        }

        List<de.mts.beyondstorage.neoforge.network.ResearchBayTelemetryPayload.RecipeUiEntry> out = new ArrayList<>();
        netState.getRecipeTable().forEachRecipe(entry -> {
            short kId = entry.getKernelId();
            if (kId <= 0 || !machineNameByKernel.containsKey(kId)) {
                return;
            }
            String machineName = machineNameByKernel.get(kId);
            EmulationKernelSpec spec = specByKernel.get(kId);
            ResearchProfileDefinition profile = profileByKernel.get(kId);
            int tierBonus = (profile != null)
                    ? Math.max(1, profile.complexityTier())
                    : ((spec != null) ? Math.max(1, spec.getAbstractComplexityLevel()) : 1);
            long reqGcu = computeRecipeAnalysisGcu(profile, Math.max(1, entry.getInputCount()), tierBonus, effectiveScaling);
            boolean unlocked = rm.isRecipeUnlocked(kId, entry.getRecipeId());

            Identifier outId = variants.getRegistryId(entry.getOutputKey());
            String outIdStr = (outId != null) ? outId.toString() : "beyondstorage:unknown";
            String label = (outId != null) ? formatDisplayName(outId) : ("Recipe #" + entry.getRecipeId());

            out.add(new de.mts.beyondstorage.neoforge.network.ResearchBayTelemetryPayload.RecipeUiEntry(
                    kId,
                    machineName,
                    entry.getRecipeId(),
                    label,
                    outIdStr,
                    entry.getOutputAmount(),
                    reqGcu,
                    unlocked
            ));
        });

        out.sort(Comparator
                .comparing(de.mts.beyondstorage.neoforge.network.ResearchBayTelemetryPayload.RecipeUiEntry::machineName)
                .thenComparing(de.mts.beyondstorage.neoforge.network.ResearchBayTelemetryPayload.RecipeUiEntry::label)
                .thenComparingInt(de.mts.beyondstorage.neoforge.network.ResearchBayTelemetryPayload.RecipeUiEntry::recipeId));

        if (out.size() > de.mts.beyondstorage.neoforge.network.ResearchBayTelemetryPayload.MAX_RECIPE_ENTRIES) {
            return List.copyOf(out.subList(0, de.mts.beyondstorage.neoforge.network.ResearchBayTelemetryPayload.MAX_RECIPE_ENTRIES));
        }
        return List.copyOf(out);
    }

    private static final java.util.Map<Registry<ResearchProfileDefinition>, List<ResearchProfileDefinition>> PROFILE_CACHE =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /**
     * Loads all datapack {@link ResearchProfileDefinition} entries from the server level's registry access,
     * caching the immutable snapshot per registry instance (automatically invalidated on datapack reload).
     */
    public static List<ResearchProfileDefinition> loadProfiles(ServerLevel level) {
        Optional<Registry<ResearchProfileDefinition>> opt =
                level.registryAccess().lookup(ModDatapackRegistries.RESEARCH_PROFILE_REGISTRY_KEY);
        if (opt.isEmpty()) {
            return List.of();
        }
        Registry<ResearchProfileDefinition> reg = opt.get();
        List<ResearchProfileDefinition> cached = PROFILE_CACHE.get(reg);
        if (cached != null) {
            return cached;
        }
        List<ResearchProfileDefinition> loaded = List.copyOf(reg.stream().toList());
        PROFILE_CACHE.put(reg, loaded);
        return loaded;
    }

    /**
     * Live server-side recipe discovery for a crafting station, allocating stable {@code recipeId}s
     * inside {@code topo} and constructing core {@link RecipeEntry} descriptors.
     */
    public static List<DiscoveredStationRecipe> discoverRecipesForStation(
            ServerLevel level,
            Identifier stationId,
            short kernelId,
            @Nullable ResearchProfileDefinition profile,
            ScalingSnapshot scaling,
            BeyondStorageRuntimeManager runtime,
            NetworkTopologyService topo
    ) {
        ScalingSnapshot effectiveScaling = (scaling == null) ? ScalingSnapshot.DEFAULT : scaling;
        ResourceVariantRegistry variants = runtime.getVariantRegistry();
        int tierBonus = (profile != null) ? Math.max(1, profile.complexityTier()) : DEFAULT_UNPROFILED_TIER;
        int analysisFe = computeAnalysisFePerTick(effectiveScaling);
        int heatHu = Math.max(10, tierBonus * 25);
        long ramPerNode = Math.max(16L, 16L * (long) tierBonus);

        List<DiscoveredStationRecipe> results = new ArrayList<>();
        Identifier effectiveRecipeType = (profile != null && profile.targetRecipeType().isPresent())
                ? profile.targetRecipeType().get()
                : inferredRecipeType(stationId);

        if (stationId.equals(BS_CONDENSATE_EXTRACTOR) || RT_CONDENSATE_EXTRACTING.equals(effectiveRecipeType)) {
            for (ExtractorRecipeCatalog.ExtractorRecipe rec : ExtractorRecipeCatalog.ALL) {
                List<Long> inKeys = new ArrayList<>(rec.inputs().size());
                List<Long> inAmts = new ArrayList<>(rec.inputs().size());
                for (ExtractorRecipeCatalog.InputIngredient ing : rec.inputs()) {
                    long k = (ing.resourceKind() == ResourceKind.FLUID)
                            ? variants.internPlainFluid(ing.id())
                            : variants.internPlainItem(ing.id());
                    if (ResourceKey.isValid(k) && ing.amountPerUnit() > 0L) {
                        inKeys.add(k);
                        inAmts.add(ing.amountPerUnit());
                    }
                }
                long outKey = variants.internPlainFluid(rec.outputFluidId());
                if (inKeys.isEmpty() || !ResourceKey.isValid(outKey)) {
                    continue;
                }
                String canonicalKey = BS_CONDENSATE_EXTRACTOR + "/" + rec.outputFluidId().getPath();
                int recipeId = topo.getOrAllocateRecipeId(kernelId, canonicalKey);
                long reqGcu = computeRecipeAnalysisGcu(profile, inKeys.size(), tierBonus, effectiveScaling);
                RecipeEntry entry = new RecipeEntry(
                        recipeId,
                        kernelId,
                        0L,
                        toLongArray(inKeys),
                        toLongArray(inAmts),
                        outKey,
                        ExtractorRecipeCatalog.UNIT_OUTPUT_MB,
                        Math.max(1, tierBonus),
                        20,
                        (long) rec.computeFePerTick(200) * 20L,
                        heatHu,
                        ramPerNode
                );
                results.add(new DiscoveredStationRecipe(
                        canonicalKey,
                        recipeId,
                        kernelId,
                        formatDisplayName(rec.outputFluidId()),
                        rec.outputFluidId(),
                        ExtractorRecipeCatalog.UNIT_OUTPUT_MB,
                        reqGcu,
                        analysisFe,
                        entry
                ));
            }
            return results;
        }

        Collection<RecipeHolder<?>> allRecipes = level.recipeAccess().getRecipes();
        List<RecipeHolder<?>> matched = new ArrayList<>();

        for (RecipeHolder<?> holder : allRecipes) {
            Recipe<?> recipe = holder.value();
            if (matchesStation(stationId, effectiveRecipeType, recipe)) {
                matched.add(holder);
            }
        }
        matched.sort(Comparator.comparing(h -> h.id().identifier().toString()));

        for (RecipeHolder<?> holder : matched) {
            if (results.size() >= MAX_DISCOVERED_RECIPES) {
                break;
            }
            DiscoveredStationRecipe built = convertLiveRecipe(
                    holder, kernelId, profile, effectiveScaling, tierBonus, analysisFe, heatHu, ramPerNode, variants, topo
            );
            if (built != null) {
                results.add(built);
            }
        }
        return results;
    }

    private static boolean matchesStation(Identifier stationId, @Nullable Identifier targetRecipeType, Recipe<?> recipe) {
        if (stationId.equals(BS_WAFER_PRESS) || RT_WAFER_PRESSING.equals(targetRecipeType)) {
            return recipe instanceof WaferPressingRecipe || recipe.getType() == ModRecipeTypes.WAFER_PRESSING.get();
        }
        if (stationId.equals(MC_FURNACE) || RT_SMELTING.equals(targetRecipeType)) {
            return recipe.getType() == RecipeType.SMELTING;
        }
        if (stationId.equals(MC_BLAST_FURNACE) || RT_BLASTING.equals(targetRecipeType)) {
            return recipe.getType() == RecipeType.BLASTING;
        }
        if (stationId.equals(MC_SMOKER) || RT_SMOKING.equals(targetRecipeType)) {
            return recipe.getType() == RecipeType.SMOKING;
        }
        if (targetRecipeType != null) {
            Identifier typeId = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
            return targetRecipeType.equals(typeId);
        }
        return false;
    }

    private static @Nullable DiscoveredStationRecipe convertLiveRecipe(
            RecipeHolder<?> holder,
            short kernelId,
            @Nullable ResearchProfileDefinition profile,
            ScalingSnapshot scaling,
            int tierBonus,
            int analysisFe,
            int heatHu,
            long ramPerNode,
            ResourceVariantRegistry variants,
            NetworkTopologyService topo
    ) {
        Recipe<?> recipe = holder.value();
        String canonicalKey = holder.id().identifier().toString();
        List<Long> inKeys = new ArrayList<>();
        List<Long> inAmts = new ArrayList<>();
        Identifier outId = null;
        long outKey = ResourceKey.EMPTY;
        long outAmount = 0L;
        int baseStepTicks = 20;
        long baseFeCost = 100L;

        if (recipe instanceof WaferPressingRecipe wp) {
            addFirstIngredientItem(wp.input(), variants, inKeys, inAmts);
            if (wp.secondary().isPresent()) {
                addFirstIngredientItem(wp.secondary().get(), variants, inKeys, inAmts);
            }
            if (wp.fluid().isPresent()) {
                FluidStackTemplate ft = wp.fluid().get();
                Fluid fluid = ft.fluid().value();
                if (fluid != Fluids.EMPTY && ft.amount() > 0) {
                    Identifier fid = BuiltInRegistries.FLUID.getKey(fluid);
                    long fkey = variants.internPlainFluid(fid);
                    if (ResourceKey.isValid(fkey)) {
                        inKeys.add(fkey);
                        inAmts.add((long) ft.amount());
                    }
                }
            }
            ItemStackTemplate res = wp.result();
            Item outItem = res.item().value();
            if (outItem != Items.AIR && res.count() > 0) {
                outId = BuiltInRegistries.ITEM.getKey(outItem);
                outKey = variants.internPlainItem(outId);
                outAmount = res.count();
            }
            baseStepTicks = Math.max(1, wp.ticks());
            baseFeCost = Math.max(0L, wp.fe());
        } else if (recipe instanceof AbstractCookingRecipe cooking) {
            addFirstIngredientItem(cooking.input(), 1L, variants, inKeys, inAmts);
            OutputRef outRef = extractOutputFromDisplay(cooking.display());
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
            if (outRef != null) {
                outId = outRef.id();
                outKey = variants.internPlainItem(outId);
                outAmount = outRef.count();
            }
            baseStepTicks = Math.max(1, cooking.cookingTime());
            baseFeCost = Math.max(0L, (long) baseStepTicks * 10L);
        } else {
            for (Ingredient ing : recipe.placementInfo().ingredients()) {
                addFirstIngredientItem(ing, 1L, variants, inKeys, inAmts);
            }
            OutputRef outRef = extractOutputFromDisplay(recipe.display());
            if (outRef != null) {
                outId = outRef.id();
                outKey = variants.internPlainItem(outId);
                outAmount = outRef.count();
            }
            baseStepTicks = 20;
            baseFeCost = 200L;
        }

        if (inKeys.isEmpty() || outId == null || !ResourceKey.isValid(outKey) || outAmount <= 0L) {
            return null;
        }

        int recipeId = topo.getOrAllocateRecipeId(kernelId, canonicalKey);
        long reqGcu = computeRecipeAnalysisGcu(profile, inKeys.size(), tierBonus, scaling);
        RecipeEntry entry = new RecipeEntry(
                recipeId,
                kernelId,
                0L,
                toLongArray(inKeys),
                toLongArray(inAmts),
                outKey,
                outAmount,
                1,
                baseStepTicks,
                baseFeCost,
                heatHu,
                ramPerNode
        );
        return new DiscoveredStationRecipe(
                canonicalKey,
                recipeId,
                kernelId,
                formatDisplayName(outId),
                outId,
                outAmount,
                reqGcu,
                analysisFe,
                entry
        );
    }

    private record OutputRef(Identifier id, long count) {
    }

    private static @Nullable OutputRef extractOutputFromDisplay(List<RecipeDisplay> displays) {
        if (displays == null || displays.isEmpty()) {
            return null;
        }
        for (RecipeDisplay display : displays) {
            SlotDisplay resultSlot = display.result();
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
        }
        return null;
    }

    private static void addFirstIngredientItem(
            SizedIngredient sized,
            ResourceVariantRegistry variants,
            List<Long> keys,
            List<Long> amounts
    ) {
        addFirstIngredientItem(sized.ingredient(), Math.max(1L, sized.count()), variants, keys, amounts);
    }

    private static void addFirstIngredientItem(
            Ingredient ingredient,
            long count,
            ResourceVariantRegistry variants,
            List<Long> keys,
            List<Long> amounts
    ) {
        if (count <= 0L) {
            return;
        }
        Optional<Holder<Item>> first = ingredient.items().findFirst();
        if (first.isEmpty()) {
            return;
        }
        Item item = first.get().value();
        if (item == Items.AIR) {
            return;
        }
        Identifier itemId = BuiltInRegistries.ITEM.getKey(item);
        long key = variants.internPlainItem(itemId);
        if (ResourceKey.isValid(key)) {
            keys.add(key);
            amounts.add(count);
        }
    }

    private static long[] toLongArray(List<Long> list) {
        long[] out = new long[list.size()];
        for (int i = 0; i < list.size(); i++) {
            out[i] = list.get(i);
        }
        return out;
    }

    /**
     * Converts a registry ID such as {@code beyondstorage:liquid_monosilicon} into a compact display label.
     */
    public static String formatDisplayName(Identifier id) {
        String path = id.getPath();
        int slash = path.lastIndexOf('/');
        if (slash >= 0 && slash + 1 < path.length()) {
            path = path.substring(slash + 1);
        }
        String[] parts = path.split("_");
        StringBuilder sb = new StringBuilder(path.length() + 4);
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                sb.append(part.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return sb.isEmpty() ? id.toString() : sb.toString();
    }
}
