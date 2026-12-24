package de.mts.beyondstorage.neoforge.data.research;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Datapack definition loaded from {@code data/<namespace>/beyondstorage/research_profiles/*.json}.
 */
public record ResearchProfileDefinition(
        Optional<Identifier> targetBlock,
        Optional<Identifier> targetRecipeType,
        Optional<String> targetMod,
        boolean virtualizable,
        int stage,
        String energyClass,
        int complexityTier,
        long requiredGcu,
        long recipeAnalysisGcu,
        long minGpuTierGcu,
        long ramMbResident,
        double feMultiplier,
        double cpuCoreExponent,
        List<Identifier> preserveCatalysts,
        Optional<ExoticCostDefinition> exoticCost
) {
    public static final ResourceKey<Registry<ResearchProfileDefinition>> RESEARCH_PROFILE_REGISTRY_KEY =
            ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "research_profiles"));

    public static final Codec<ResearchProfileDefinition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Identifier.CODEC.optionalFieldOf("target_block").forGetter(ResearchProfileDefinition::targetBlock),
            Identifier.CODEC.optionalFieldOf("target_recipe_type").forGetter(ResearchProfileDefinition::targetRecipeType),
            Codec.STRING.optionalFieldOf("target_mod").forGetter(ResearchProfileDefinition::targetMod),
            Codec.BOOL.optionalFieldOf("virtualizable", true).forGetter(ResearchProfileDefinition::virtualizable),
            Codec.intRange(1, 2).optionalFieldOf("stage", 1).forGetter(ResearchProfileDefinition::stage),
            Codec.STRING.optionalFieldOf("energy_class", "A").forGetter(ResearchProfileDefinition::energyClass),
            Codec.intRange(1, 6).optionalFieldOf("complexity_tier", 1).forGetter(ResearchProfileDefinition::complexityTier),
            Codec.LONG.optionalFieldOf("required_gcu", 5_000L).forGetter(ResearchProfileDefinition::requiredGcu),
            Codec.LONG.optionalFieldOf("recipe_analysis_gcu", 0L).forGetter(ResearchProfileDefinition::recipeAnalysisGcu),
            Codec.LONG.optionalFieldOf("min_gpu_tier_gcu", 0L).forGetter(ResearchProfileDefinition::minGpuTierGcu),
            Codec.LONG.optionalFieldOf("ram_mb_resident", 0L).forGetter(ResearchProfileDefinition::ramMbResident),
            Codec.DOUBLE.optionalFieldOf("fe_multiplier", 2.0).forGetter(ResearchProfileDefinition::feMultiplier),
            Codec.DOUBLE.optionalFieldOf("cpu_core_exponent", 1.0).forGetter(ResearchProfileDefinition::cpuCoreExponent),
            Identifier.CODEC.listOf().optionalFieldOf("preserve_catalysts", List.of()).forGetter(ResearchProfileDefinition::preserveCatalysts),
            ExoticCostDefinition.CODEC.optionalFieldOf("exotic_cost").forGetter(ResearchProfileDefinition::exoticCost)
    ).apply(instance, ResearchProfileDefinition::new));

    public ResearchProfileDefinition {
        targetBlock = (targetBlock == null) ? Optional.empty() : targetBlock;
        targetRecipeType = (targetRecipeType == null) ? Optional.empty() : targetRecipeType;
        targetMod = (targetMod == null) ? Optional.empty() : targetMod;
        energyClass = Objects.requireNonNull(energyClass, "energyClass");
        preserveCatalysts = (preserveCatalysts == null) ? List.of() : List.copyOf(preserveCatalysts);
        exoticCost = (exoticCost == null) ? Optional.empty() : exoticCost;
        if (stage < 1 || stage > 2) {
            throw new IllegalArgumentException("stage must be 1 or 2: " + stage);
        }
        if (complexityTier < 1 || complexityTier > 6) {
            throw new IllegalArgumentException("complexityTier must be in 1..6: " + complexityTier);
        }
        if (requiredGcu < 1L) {
            requiredGcu = 1L;
        }
        if (recipeAnalysisGcu < 0L) {
            recipeAnalysisGcu = 0L;
        }
        if (ramMbResident < 0L) {
            ramMbResident = 0L;
        }
        if (feMultiplier < 0.0 || !Double.isFinite(feMultiplier)) {
            throw new IllegalArgumentException("feMultiplier must be finite and >= 0: " + feMultiplier);
        }
        if (cpuCoreExponent < 0.0 || !Double.isFinite(cpuCoreExponent)) {
            throw new IllegalArgumentException("cpuCoreExponent must be finite and >= 0: " + cpuCoreExponent);
        }
    }
}
