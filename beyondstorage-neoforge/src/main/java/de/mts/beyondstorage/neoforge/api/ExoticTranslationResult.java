package de.mts.beyondstorage.neoforge.api;

import net.minecraft.resources.Identifier;

import java.util.Objects;
import java.util.Optional;

/**
 * Result of translating a Class-C exotic energy requirement into mod-agnostic core costs.
 */
public record ExoticTranslationResult(
        long additionalFe,
        Optional<Identifier> substituteResourceId,
        byte substituteResourceKind,
        long substituteAmount
) {
    public static final ExoticTranslationResult NONE = new ExoticTranslationResult(0L, Optional.empty(), (byte) 0, 0L);

    public ExoticTranslationResult {
        Objects.requireNonNull(substituteResourceId, "substituteResourceId");
        if (additionalFe < 0L) {
            throw new IllegalArgumentException("additionalFe must be >= 0: " + additionalFe);
        }
        if (substituteAmount < 0L) {
            throw new IllegalArgumentException("substituteAmount must be >= 0: " + substituteAmount);
        }
    }

    public static ExoticTranslationResult feOnly(long additionalFe) {
        return new ExoticTranslationResult(additionalFe, Optional.empty(), (byte) 0, 0L);
    }

    public static ExoticTranslationResult withSubstitute(
            Identifier resourceId,
            byte resourceKind,
            long amount,
            long additionalFe
    ) {
        Objects.requireNonNull(resourceId, "resourceId");
        return new ExoticTranslationResult(additionalFe, Optional.of(resourceId), resourceKind, amount);
    }
}
