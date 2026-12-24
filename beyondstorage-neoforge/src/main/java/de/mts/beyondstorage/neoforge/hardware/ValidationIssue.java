package de.mts.beyondstorage.neoforge.hardware;

import java.util.List;
import java.util.Objects;

/**
 * Structured validation error carrying a stable translation key ({@code beyondstorage.validation.*})
 * and format arguments for the {@code server_bench} UI.
 */
public record ValidationIssue(
        String translationKey,
        List<Object> arguments
) {
    public ValidationIssue {
        Objects.requireNonNull(translationKey, "translationKey");
        arguments = (arguments == null) ? List.of() : List.copyOf(arguments);
    }

    public static ValidationIssue of(String translationKey, Object... args) {
        return new ValidationIssue(translationKey, (args == null) ? List.of() : List.of(args));
    }
}
