package de.mts.beyondstorage.neoforge.hardware;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Outcome of validating a {@code ServerHardwareComponent} configuration.
 */
public record HardwareValidationResult(
        boolean valid,
        List<ValidationIssue> issues,
        Optional<ResolvedServerProfile> profile
) {
    public HardwareValidationResult {
        issues = (issues == null) ? List.of() : List.copyOf(issues);
        Objects.requireNonNull(profile, "profile");
    }

    public static HardwareValidationResult ok(ResolvedServerProfile profile) {
        return new HardwareValidationResult(true, List.of(), Optional.of(Objects.requireNonNull(profile, "profile")));
    }

    public static HardwareValidationResult failed(List<ValidationIssue> issues) {
        return new HardwareValidationResult(false, issues, Optional.empty());
    }

    public boolean hasIssueKey(String translationKey) {
        for (ValidationIssue issue : this.issues) {
            if (issue.translationKey().equals(translationKey)) {
                return true;
            }
        }
        return false;
    }
}
