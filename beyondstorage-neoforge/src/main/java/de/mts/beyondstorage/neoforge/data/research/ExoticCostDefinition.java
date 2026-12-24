package de.mts.beyondstorage.neoforge.data.research;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;

import java.util.Objects;
import java.util.Optional;

/**
 * Datapack description of how a Class-C exotic energy cost is translated into core FE and/or
 * substitute resource costs without any hard dependency on external mods.
 */
public record ExoticCostDefinition(
        Identifier adapter,
        Identifier energyKey,
        double fePerUnit,
        long unitsPerSubstitute,
        Optional<Identifier> substituteItem,
        Optional<Identifier> substituteFluid,
        double extraFePerUnit
) {
    public static final Codec<ExoticCostDefinition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Identifier.CODEC.fieldOf("adapter").forGetter(ExoticCostDefinition::adapter),
            Identifier.CODEC.fieldOf("energy_key").forGetter(ExoticCostDefinition::energyKey),
            Codec.DOUBLE.optionalFieldOf("fe_per_unit", 0.0).forGetter(ExoticCostDefinition::fePerUnit),
            Codec.LONG.optionalFieldOf("units_per_substitute", 1L).forGetter(ExoticCostDefinition::unitsPerSubstitute),
            Identifier.CODEC.optionalFieldOf("substitute_item").forGetter(ExoticCostDefinition::substituteItem),
            Identifier.CODEC.optionalFieldOf("substitute_fluid").forGetter(ExoticCostDefinition::substituteFluid),
            Codec.DOUBLE.optionalFieldOf("extra_fe_per_unit", 0.0).forGetter(ExoticCostDefinition::extraFePerUnit)
    ).apply(instance, ExoticCostDefinition::new));

    public ExoticCostDefinition {
        Objects.requireNonNull(adapter, "adapter");
        Objects.requireNonNull(energyKey, "energyKey");
        Objects.requireNonNull(substituteItem, "substituteItem");
        Objects.requireNonNull(substituteFluid, "substituteFluid");
        if (fePerUnit < 0.0 || !Double.isFinite(fePerUnit)) {
            throw new IllegalArgumentException("fePerUnit must be finite and >= 0: " + fePerUnit);
        }
        if (extraFePerUnit < 0.0 || !Double.isFinite(extraFePerUnit)) {
            throw new IllegalArgumentException("extraFePerUnit must be finite and >= 0: " + extraFePerUnit);
        }
        if (unitsPerSubstitute < 1L) {
            throw new IllegalArgumentException("unitsPerSubstitute must be >= 1: " + unitsPerSubstitute);
        }
    }
}
