package de.mts.beyondstorage.neoforge.data.research;

import de.mts.beyondstorage.core.research.EmulationKernelSpec;
import de.mts.beyondstorage.core.research.EnergyClass;
import de.mts.beyondstorage.core.research.ResearchTier;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.research.exotic.ExoticCostAdapterRegistry;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;

import java.util.Collection;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Deterministic resolver for {@link ResearchProfileDefinition}s with strict specificity order:
 * {@code target_block} &gt; {@code target_recipe_type} &gt; {@code target_mod}.
 */
public final class ResearchProfileResolver {
    public static final int DEFAULT_ANALYSIS_FE_PER_TICK = 100;

    private ResearchProfileResolver() {
    }

    public static Optional<ResearchProfileDefinition> resolve(
            Registry<ResearchProfileDefinition> registry,
            Identifier blockId,
            Identifier recipeTypeId,
            String modId
    ) {
        Objects.requireNonNull(registry, "registry");
        return resolve(registry.stream().toList(), blockId, recipeTypeId, modId);
    }

    public static Optional<ResearchProfileDefinition> resolve(
            Collection<ResearchProfileDefinition> profiles,
            Identifier blockId,
            Identifier recipeTypeId,
            String modId
    ) {
        Objects.requireNonNull(profiles, "profiles");
        ResearchProfileDefinition blockMatch = null;
        ResearchProfileDefinition recipeTypeMatch = null;
        ResearchProfileDefinition modMatch = null;

        for (ResearchProfileDefinition profile : profiles) {
            if (profile == null) {
                continue;
            }
            if (blockId != null && profile.targetBlock().isPresent() && blockId.equals(profile.targetBlock().get())) {
                if (blockMatch == null) {
                    blockMatch = profile;
                }
            } else if (recipeTypeId != null
                    && profile.targetRecipeType().isPresent()
                    && recipeTypeId.equals(profile.targetRecipeType().get())) {
                if (recipeTypeMatch == null) {
                    recipeTypeMatch = profile;
                }
            } else if (modId != null
                    && profile.targetMod().isPresent()
                    && modId.equals(profile.targetMod().get())) {
                if (modMatch == null) {
                    modMatch = profile;
                }
            }
        }

        if (blockMatch != null) {
            return Optional.of(blockMatch);
        }
        if (recipeTypeMatch != null) {
            return Optional.of(recipeTypeMatch);
        }
        return Optional.ofNullable(modMatch);
    }

    public static EmulationKernelSpec toKernelSpec(
            short kernelId,
            ResearchProfileDefinition profile,
            ScalingSnapshot scaling,
            ExoticCostAdapterRegistry adapters
    ) {
        return toKernelSpec(kernelId, profile, DEFAULT_ANALYSIS_FE_PER_TICK, scaling, adapters);
    }

    public static EmulationKernelSpec toKernelSpec(
            short kernelId,
            ResearchProfileDefinition profile,
            int analysisFePerTick,
            ScalingSnapshot scaling,
            ExoticCostAdapterRegistry adapters
    ) {
        Objects.requireNonNull(profile, "profile");
        ScalingSnapshot effectiveScaling = (scaling == null) ? ScalingSnapshot.DEFAULT : scaling;
        ExoticCostAdapterRegistry adapterRegistry = (adapters == null) ? ExoticCostAdapterRegistry.SHARED : adapters;

        byte energyClass = parseEnergyClass(profile.energyClass());
        byte researchTier = (profile.stage() == 2) ? ResearchTier.TIER_2_RECIPE_ANALYSIS : ResearchTier.TIER_1_DIRECT;

        boolean exoticAdapterAvailable;
        if (energyClass == EnergyClass.CLASS_C_EXOTIC) {
            exoticAdapterAvailable = profile.exoticCost()
                    .flatMap(adapterRegistry::findSupportedAdapter)
                    .isPresent();
        } else {
            exoticAdapterAvailable = true;
        }

        long scaledHardwareGcu = Math.max(1L, Math.round((double) profile.requiredGcu() * effectiveScaling.gcuCostMultiplier()));
        double scaledFeMult = profile.feMultiplier() * effectiveScaling.virtualizationFeMultiplier();
        int feMultiplierBps = toNonNegativeBps(scaledFeMult);
        int cpuCoreExponentBps = toNonNegativeBps(profile.cpuCoreExponent());
        int scaledAnalysisFe = Math.max(0, (int) Math.round((double) analysisFePerTick * effectiveScaling.feConsumptionMultiplier()));

        return new EmulationKernelSpec(
                kernelId,
                energyClass,
                researchTier,
                profile.virtualizable(),
                exoticAdapterAvailable,
                scaledHardwareGcu,
                Math.max(0L, profile.ramMbResident()),
                feMultiplierBps,
                scaledAnalysisFe,
                Math.max(1, profile.complexityTier()),
                cpuCoreExponentBps
        );
    }

    /**
     * Fallback kernel spec for an unprofiled Class-C station honoring {@code allow_unprofiled_class_c}.
     */
    public static EmulationKernelSpec toUnprofiledClassCKernelSpec(
            short kernelId,
            long hardwareGcu,
            long residentRamMb,
            int complexityTier,
            ScalingSnapshot scaling
    ) {
        ScalingSnapshot effectiveScaling = (scaling == null) ? ScalingSnapshot.DEFAULT : scaling;
        long scaledGcu = Math.max(1L, Math.round((double) Math.max(1L, hardwareGcu) * effectiveScaling.gcuCostMultiplier()));
        int feMultBps = toNonNegativeBps(3.5 * effectiveScaling.virtualizationFeMultiplier());
        int analysisFe = Math.max(0, (int) Math.round((double) DEFAULT_ANALYSIS_FE_PER_TICK * effectiveScaling.feConsumptionMultiplier()));
        return new EmulationKernelSpec(
                kernelId,
                EnergyClass.CLASS_C_EXOTIC,
                ResearchTier.TIER_2_RECIPE_ANALYSIS,
                true,
                effectiveScaling.allowUnprofiledClassC(),
                scaledGcu,
                Math.max(0L, residentRamMb),
                feMultBps,
                analysisFe,
                Math.max(1, complexityTier),
                20_000
        );
    }

    public static byte parseEnergyClass(String raw) {
        if (raw == null) {
            return EnergyClass.CLASS_A_MATERIAL_FE;
        }
        return switch (raw.trim().toUpperCase(Locale.ROOT)) {
            case "A", "CLASS_A" -> EnergyClass.CLASS_A_MATERIAL_FE;
            case "B", "CLASS_B" -> EnergyClass.CLASS_B_CATALYST_FLUID;
            case "C", "CLASS_C" -> EnergyClass.CLASS_C_EXOTIC;
            default -> throw new IllegalArgumentException("Unknown energy_class: " + raw);
        };
    }

    private static int toNonNegativeBps(double multiplier) {
        if (multiplier <= 0.0 || Double.isNaN(multiplier)) {
            return 0;
        }
        double raw = multiplier * 10_000.0;
        if (raw >= (double) Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        return (int) Math.round(raw);
    }
}
