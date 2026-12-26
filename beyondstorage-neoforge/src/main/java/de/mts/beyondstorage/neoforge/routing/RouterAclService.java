package de.mts.beyondstorage.neoforge.routing;

import de.mts.beyondstorage.core.fabric.FabricSnapshot;
import de.mts.beyondstorage.core.fabric.LinkStandard;
import de.mts.beyondstorage.core.resource.ResourceKeyInterner;
import de.mts.beyondstorage.core.routing.CompiledAclSnapshot;
import de.mts.beyondstorage.core.routing.RoutePermissions;
import de.mts.beyondstorage.core.routing.RouterAclCompiler;
import de.mts.beyondstorage.core.routing.RouterAclCompiler.IndexedKeyEntry;
import de.mts.beyondstorage.neoforge.fabric.SwitchLinkCatalog;
import de.mts.beyondstorage.neoforge.hsm.HsmNetworkController.TagMembershipResolver;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * FML-free coordinator compiling {@link RouterSlotConfig} into {@link CompiledAclSnapshot},
 * tracking per-router live telemetry counters, and evaluating directional ACL permissions.
 */
public final class RouterAclService {
    public static final class RouterTelemetry {
        private final AtomicLong routedOkCount = new AtomicLong();
        private final AtomicLong aclDeniedCount = new AtomicLong();
        private volatile long activeL3Mbps;
        private volatile long lastPowerBridgeFePerTick;

        public void recordRoutedOk() {
            this.routedOkCount.incrementAndGet();
        }

        public void recordAclDenied() {
            this.aclDeniedCount.incrementAndGet();
        }

        public long getRoutedOkCount() {
            return this.routedOkCount.get();
        }

        public long getAclDeniedCount() {
            return this.aclDeniedCount.get();
        }

        public long getActiveL3Mbps() {
            return this.activeL3Mbps;
        }

        public void setActiveL3Mbps(long mbps) {
            this.activeL3Mbps = Math.max(0L, mbps);
        }

        public long getLastPowerBridgeFePerTick() {
            return this.lastPowerBridgeFePerTick;
        }

        public void setLastPowerBridgeFePerTick(long fePerTick) {
            this.lastPowerBridgeFePerTick = Math.max(0L, fePerTick);
        }

        public void resetCounters() {
            this.routedOkCount.set(0L);
            this.aclDeniedCount.set(0L);
            this.activeL3Mbps = 0L;
            this.lastPowerBridgeFePerTick = 0L;
        }
    }

    public record TransferDecision(boolean allowed, long allowedItemsPerTick, long allowedMbps, boolean aclDenied) {
        public static final TransferDecision DENIED = new TransferDecision(false, 0L, 0L, true);
    }

    private final ConcurrentHashMap<Long, CompiledAclSnapshot> compiledByRouterId = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, RouterTelemetry> telemetryByRouterId = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, RouterSlotConfig> configsByRouterId = new ConcurrentHashMap<>();
    private volatile CompiledAclSnapshot mergedSnapshot = CompiledAclSnapshot.DEFAULT_DENY;

    public static long resolveRouterL3ThroughputMbps(@Nullable String routerItemIdOrPath) {
        SwitchLinkCatalog.SwitchLinkSpec spec = SwitchLinkCatalog.lookup(routerItemIdOrPath);
        if (spec == null) {
            return SwitchLinkCatalog.DEFAULT_ROUTER_THROUGHPUT_MBPS;
        }
        return Math.max(spec.l3ThroughputMbps(), spec.backplaneMbps());
    }

    /**
     * Compiles a single router's {@link RouterSlotConfig} against the provided key catalog.
     */
    public static CompiledAclSnapshot compileSingle(
            RouterSlotConfig config,
            long routerL3RoutingMbps,
            Collection<Integer> activeVlans,
            Collection<IndexedKeyEntry> keyEntries
    ) {
        if (config == null || config.rules().isEmpty()) {
            return CompiledAclSnapshot.DEFAULT_DENY;
        }
        return RouterAclCompiler.compile(config.rules(), routerL3RoutingMbps, activeVlans, keyEntries);
    }

    /**
     * Extracts {@link IndexedKeyEntry} records from a {@link ResourceKeyInterner} using an
     * optional {@link TagMembershipResolver}.
     */
    public static List<IndexedKeyEntry> buildKeyEntries(
            ResourceKeyInterner interner,
            @Nullable TagMembershipResolver tagResolver,
            Collection<String> candidateTags
    ) {
        List<IndexedKeyEntry> entries = new ArrayList<>();
        Set<String> tagsToCheck = (candidateTags == null || candidateTags.isEmpty())
                ? Set.of()
                : new LinkedHashSet<>(candidateTags);
        interner.exportAll((key, canonicalId) -> {
            int keyIdx = CompiledAclSnapshot.keyIndexOf(key);
            Set<String> matchedTags;
            if (tagResolver == null || tagsToCheck.isEmpty()) {
                matchedTags = Set.of();
            } else {
                Set<String> found = null;
                String baseId = stripComponentSuffix(canonicalId);
                for (String rawTag : tagsToCheck) {
                    String tagName = rawTag.startsWith("#") ? rawTag.substring(1) : rawTag;
                    if (tagResolver.matchesTag(baseId, tagName)) {
                        if (found == null) {
                            found = new LinkedHashSet<>();
                        }
                        found.add(tagName);
                    }
                }
                matchedTags = (found == null) ? Set.of() : found;
            }
            entries.add(new IndexedKeyEntry(keyIdx, canonicalId, matchedTags));
        });
        return entries;
    }

    /**
     * Collects every {@code #namespace:tag} filter referenced by {@code config}.
     */
    public static Set<String> collectTagFilters(RouterSlotConfig config) {
        if (config == null || config.rules().isEmpty()) {
            return Set.of();
        }
        Set<String> tags = new LinkedHashSet<>();
        for (int i = 0; i < config.rules().size(); i++) {
            List<String> filters = config.rules().get(i).itemFilterIds();
            for (int f = 0; f < filters.size(); f++) {
                String token = filters.get(f);
                if (token != null && token.startsWith("#") && token.length() > 1) {
                    tags.add(token.substring(1));
                }
            }
        }
        return tags;
    }

    public CompiledAclSnapshot updateRouterConfig(
            long routerModuleId,
            RouterSlotConfig config,
            long routerL3RoutingMbps,
            Collection<Integer> activeVlans,
            Collection<IndexedKeyEntry> keyEntries
    ) {
        RouterSlotConfig safeConfig = (config == null) ? RouterSlotConfig.EMPTY : config;
        this.configsByRouterId.put(routerModuleId, safeConfig);
        CompiledAclSnapshot compiled = compileSingle(safeConfig, routerL3RoutingMbps, activeVlans, keyEntries);
        this.compiledByRouterId.put(routerModuleId, compiled);
        this.telemetryByRouterId.computeIfAbsent(routerModuleId, k -> new RouterTelemetry());
        rebuildMergedSnapshot();
        return compiled;
    }

    public void removeRouter(long routerModuleId) {
        this.configsByRouterId.remove(routerModuleId);
        this.compiledByRouterId.remove(routerModuleId);
        this.telemetryByRouterId.remove(routerModuleId);
        rebuildMergedSnapshot();
    }

    public RouterSlotConfig getConfig(long routerModuleId) {
        return this.configsByRouterId.getOrDefault(routerModuleId, RouterSlotConfig.EMPTY);
    }

    public CompiledAclSnapshot getCompiledSnapshot(long routerModuleId) {
        return this.compiledByRouterId.getOrDefault(routerModuleId, CompiledAclSnapshot.DEFAULT_DENY);
    }

    public CompiledAclSnapshot getMergedSnapshot() {
        return this.mergedSnapshot;
    }

    public RouterTelemetry getTelemetry(long routerModuleId) {
        return this.telemetryByRouterId.computeIfAbsent(routerModuleId, k -> new RouterTelemetry());
    }

    public void clear() {
        this.configsByRouterId.clear();
        this.compiledByRouterId.clear();
        this.telemetryByRouterId.clear();
        this.mergedSnapshot = CompiledAclSnapshot.DEFAULT_DENY;
    }

    /**
     * Evaluates an inter-VLAN item transfer against both the router's {@link CompiledAclSnapshot}
     * and the active {@link FabricSnapshot}, updating {@code routedOkCount} / {@code aclDeniedCount}.
     */
    public TransferDecision evaluateTransfer(
            long routerModuleId,
            int srcColIdx,
            int dstColIdx,
            int srcVlan,
            int dstVlan,
            int keyIndex,
            int requiredPermBit,
            FabricSnapshot fabricSnapshot
    ) {
        RouterTelemetry tel = getTelemetry(routerModuleId);
        if (srcVlan == dstVlan) {
            long mbps = fabricSnapshot.getAllowedMbps(srcColIdx, dstColIdx, srcVlan);
            tel.recordRoutedOk();
            return new TransferDecision(true, LinkStandard.toItemsPerTick(mbps), mbps, false);
        }
        CompiledAclSnapshot acl = getCompiledSnapshot(routerModuleId);
        if (!acl.hasPermission(srcVlan, dstVlan, keyIndex, requiredPermBit)) {
            tel.recordAclDenied();
            return TransferDecision.DENIED;
        }
        if (fabricSnapshot.isAclDenied(srcColIdx, dstColIdx, srcVlan, dstVlan)) {
            tel.recordAclDenied();
            return TransferDecision.DENIED;
        }
        long mbps = Math.min(
                fabricSnapshot.getAllowedMbps(srcColIdx, dstColIdx, srcVlan, dstVlan),
                acl.getRouteBandwidthCapMbps(srcVlan, dstVlan)
        );
        if (mbps <= 0L) {
            tel.recordAclDenied();
            return TransferDecision.DENIED;
        }
        tel.recordRoutedOk();
        return new TransferDecision(true, LinkStandard.toItemsPerTick(mbps), mbps, false);
    }

    private void rebuildMergedSnapshot() {
        if (this.compiledByRouterId.isEmpty()) {
            this.mergedSnapshot = CompiledAclSnapshot.DEFAULT_DENY;
            return;
        }
        this.mergedSnapshot = RouterAclCompiler.mergeSnapshots(this.compiledByRouterId.values());
    }

    private static String stripComponentSuffix(String canonicalId) {
        int pipe = canonicalId.indexOf('|');
        return (pipe >= 0) ? canonicalId.substring(0, pipe) : canonicalId;
    }
}
