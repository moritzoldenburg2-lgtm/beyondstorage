package de.mts.beyondstorage.neoforge.research.exotic;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.api.ExoticCostAdapter;
import de.mts.beyondstorage.neoforge.api.ExoticTranslationResult;
import de.mts.beyondstorage.neoforge.data.research.ExoticCostDefinition;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Built-in Class-C adapter translating exotic energy purely into additional FE ({@code fe_per_unit * exoticAmount}).
 */
public final class FeConversionExoticAdapter implements ExoticCostAdapter {
    public static final Identifier ID = Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "fe_conversion");

    @Override
    public Identifier id() {
        return ID;
    }

    @Override
    public boolean supportsDefinition(ExoticCostDefinition definition) {
        return definition != null && ID.equals(definition.adapter()) && definition.fePerUnit() > 0.0;
    }

    @Override
    public ExoticTranslationResult translateToCoreCosts(ExoticCostDefinition definition, long exoticAmount) {
        if (!supportsDefinition(definition)) {
            throw new IllegalArgumentException("Unsupported exotic cost definition for " + ID);
        }
        if (exoticAmount <= 0L) {
            return ExoticTranslationResult.NONE;
        }
        return ExoticTranslationResult.feOnly(ceilToLong(definition.fePerUnit() * (double) exoticAmount));
    }

    @Override
    public Component describeCost(ExoticCostDefinition definition, long exoticAmount) {
        long fe = translateToCoreCosts(definition, exoticAmount).additionalFe();
        return Component.translatable("beyondstorage.exotic.fe_conversion", fe);
    }

    static long ceilToLong(double value) {
        if (value <= 0.0 || Double.isNaN(value)) {
            return 0L;
        }
        if (value >= (double) Long.MAX_VALUE) {
            return Long.MAX_VALUE;
        }
        return (long) Math.ceil(value);
    }
}
