package de.mts.beyondstorage.neoforge.runtime;

import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.List;

/**
 * Pure, headless filter and priority matching helper for {@code machine_gate} operations.
 *
 * <ul>
 *     <li><b>IMPORTER:</b> empty filter allows all resources.</li>
 *     <li><b>EXPORTER:</b> empty filter exports nothing (paused).</li>
 *     <li><b>Priority:</b> descending ({@code +99} runs before {@code 0} before {@code -99}),
 *         tie-broken by ascending {@code gateId}.</li>
 * </ul>
 */
public final class GateFilterMatcher {
    public record PrioritizedGate(long gateId, int priority) {
    }

    public static final Comparator<PrioritizedGate> PRIORITY_ORDER = Comparator
            .comparingInt(PrioritizedGate::priority).reversed()
            .thenComparingLong(PrioritizedGate::gateId);

    private GateFilterMatcher() {
    }

    public static boolean matchesImporter(@Nullable List<Identifier> activeFilters, Identifier candidateId) {
        if (activeFilters == null || activeFilters.isEmpty()) {
            return true;
        }
        return activeFilters.contains(candidateId);
    }

    public static boolean matchesExporter(@Nullable List<Identifier> activeFilters, Identifier candidateId) {
        if (activeFilters == null || activeFilters.isEmpty()) {
            return false;
        }
        return activeFilters.contains(candidateId);
    }

    public static boolean matchesSubnetBridge(@Nullable List<Identifier> activeFilters, Identifier candidateId) {
        if (activeFilters == null || activeFilters.isEmpty()) {
            return false;
        }
        return activeFilters.contains(candidateId);
    }

    public static int clampPriority(int priority) {
        return Math.clamp(priority, -99, 99);
    }
}
