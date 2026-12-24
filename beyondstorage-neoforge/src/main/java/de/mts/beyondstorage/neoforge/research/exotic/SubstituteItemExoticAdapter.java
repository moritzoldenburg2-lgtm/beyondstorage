package de.mts.beyondstorage.neoforge.research.exotic;

import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.api.ExoticCostAdapter;
import de.mts.beyondstorage.neoforge.api.ExoticTranslationResult;
import de.mts.beyondstorage.neoforge.data.research.ExoticCostDefinition;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Built-in Class-C adapter translating exotic energy into {@code ceil(exoticAmount / units_per_substitute)}
 * items plus optional {@code extra_fe_per_unit * exoticAmount} FE.
 */
public final class SubstituteItemExoticAdapter implements ExoticCostAdapter {
    public static final Identifier ID = Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "substitute_item");

    @Override
    public Identifier id() {
        return ID;
    }

    @Override
    public boolean supportsDefinition(ExoticCostDefinition definition) {
        return definition != null
                && ID.equals(definition.adapter())
                && definition.substituteItem().isPresent()
                && definition.unitsPerSubstitute() >= 1L;
    }

    @Override
    public ExoticTranslationResult translateToCoreCosts(ExoticCostDefinition definition, long exoticAmount) {
        if (!supportsDefinition(definition)) {
            throw new IllegalArgumentException("Unsupported exotic cost definition for " + ID);
        }
        if (exoticAmount <= 0L) {
            return ExoticTranslationResult.NONE;
        }
        long count = ceilDiv(exoticAmount, definition.unitsPerSubstitute());
        long extraFe = FeConversionExoticAdapter.ceilToLong(definition.extraFePerUnit() * (double) exoticAmount);
        return ExoticTranslationResult.withSubstitute(
                definition.substituteItem().orElseThrow(),
                ResourceKind.ITEM,
                count,
                extraFe
        );
    }

    @Override
    public Component describeCost(ExoticCostDefinition definition, long exoticAmount) {
        ExoticTranslationResult res = translateToCoreCosts(definition, exoticAmount);
        return Component.translatable(
                "beyondstorage.exotic.substitute_item",
                res.substituteAmount(),
                res.substituteResourceId().map(Identifier::toString).orElse(""),
                res.additionalFe()
        );
    }

    static long ceilDiv(long numerator, long denominator) {
        if (numerator <= 0L) {
            return 0L;
        }
        return (numerator - 1L) / denominator + 1L;
    }
}
