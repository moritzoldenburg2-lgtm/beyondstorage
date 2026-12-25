package de.mts.beyondstorage.neoforge.runtime;

import de.mts.beyondstorage.neoforge.component.GateConfigComponent;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.List;

/**
 * Pure, headless filter and priority matching helper for {@code machine_gate} operations.
 *
 * <ul>
 *     <li><b>IMPORTER:</b> empty filter allows all resources in both modes.</li>
 *     <li><b>EXPORTER (WHITELIST):</b> empty filter exports nothing (paused).</li>
 *     <li><b>EXPORTER (BLACKLIST):</b> empty filter exports ALL resources (drain mode);
 *         non-empty filter exports everything except listed IDs.</li>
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

    public static byte clampFilterMode(byte filterMode) {
        return (filterMode == GateConfigComponent.FILTER_MODE_BLACKLIST)
                ? GateConfigComponent.FILTER_MODE_BLACKLIST
                : GateConfigComponent.FILTER_MODE_WHITELIST;
    }

    public static boolean isExporterPaused(byte filterMode, @Nullable List<Identifier> activeFilters) {
        return clampFilterMode(filterMode) != GateConfigComponent.FILTER_MODE_BLACKLIST
                && (activeFilters == null || activeFilters.isEmpty());
    }

    public static boolean matchesImporter(@Nullable List<Identifier> activeFilters, Identifier candidateId) {
        return matchesImporter(GateConfigComponent.FILTER_MODE_WHITELIST, activeFilters, candidateId);
    }

    public static boolean matchesImporter(
            byte filterMode,
            @Nullable List<Identifier> activeFilters,
            @Nullable Identifier candidateId
    ) {
        if (candidateId == null) {
            return false;
        }
        if (activeFilters == null || activeFilters.isEmpty()) {
            return true;
        }
        boolean listed = activeFilters.contains(candidateId);
        return (clampFilterMode(filterMode) == GateConfigComponent.FILTER_MODE_BLACKLIST) ? !listed : listed;
    }

    public static boolean matchesExporter(@Nullable List<Identifier> activeFilters, Identifier candidateId) {
        return matchesExporter(GateConfigComponent.FILTER_MODE_WHITELIST, activeFilters, candidateId);
    }

    public static boolean matchesExporter(
            byte filterMode,
            @Nullable List<Identifier> activeFilters,
            @Nullable Identifier candidateId
    ) {
        if (candidateId == null) {
            return false;
        }
        boolean blacklist = (clampFilterMode(filterMode) == GateConfigComponent.FILTER_MODE_BLACKLIST);
        if (activeFilters == null || activeFilters.isEmpty()) {
            return blacklist;
        }
        boolean listed = activeFilters.contains(candidateId);
        return blacklist ? !listed : listed;
    }

    public static boolean matchesSubnetBridge(@Nullable List<Identifier> activeFilters, Identifier candidateId) {
        return matchesExporter(GateConfigComponent.FILTER_MODE_WHITELIST, activeFilters, candidateId);
    }

    public static boolean matchesSubnetBridge(
            byte filterMode,
            @Nullable List<Identifier> activeFilters,
            @Nullable Identifier candidateId
    ) {
        return matchesExporter(filterMode, activeFilters, candidateId);
    }

    public static int clampPriority(int priority) {
        return Math.clamp(priority, -99, 99);
    }
}
