package de.mts.beyondstorage.neoforge.api;

import de.mts.beyondstorage.neoforge.data.research.ExoticCostDefinition;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Public SPI for translating Class-C exotic energy costs into FE and/or substitute resource
 * costs so {@code :beyondstorage-core} remains completely free of external mod dependencies.
 */
public interface ExoticCostAdapter {
    Identifier id();

    boolean supportsDefinition(ExoticCostDefinition definition);

    ExoticTranslationResult translateToCoreCosts(ExoticCostDefinition definition, long exoticAmount);

    Component describeCost(ExoticCostDefinition definition, long exoticAmount);
}
