package de.mts.beyondstorage.core.routing;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Event-driven compiler converting human-readable {@link RouterAclRule} lists into immutable,
 * zero-allocation {@link CompiledAclSnapshot} lookup tables.
 *
 * <p>Runs strictly on rule edits, topology rebuilds, or storage key-registry growth — never in
 * the server tick loop.</p>
 */
public final class RouterAclCompiler {
    private static final Comparator<RouterAclRule> RULE_PRIORITY_ORDER =
            Comparator.comparingInt(RouterAclRule::priority).thenComparingInt(RouterAclRule::ruleId);

    private RouterAclCompiler() {
    }

    /**
     * Pure-Java representation of a registered storage key used during ACL compilation.
     *
     * <p>{@code canonicalId} may include a DataComponent suffix after {@code '|'}
     * (for example {@code "minecraft:diamond_sword|{...}"}); exact ID and {@code modid:*} matching
     * evaluate the base ID preceding {@code '|'}.</p>
     */
    public record IndexedKeyEntry(int keyIndex, String canonicalId, Set<String> tags) {
        public IndexedKeyEntry {
            if (keyIndex < 0) {
                throw new IllegalArgumentException("keyIndex must be >= 0, got " + keyIndex);
            }
            canonicalId = (canonicalId == null) ? "" : canonicalId;
            tags = (tags == null || tags.isEmpty()) ? Set.of() : Set.copyOf(tags);
        }

        public String baseId() {
            int pipe = this.canonicalId.indexOf('|');
            return (pipe >= 0) ? this.canonicalId.substring(0, pipe) : this.canonicalId;
        }

        public String namespace() {
            String base = baseId();
            int colon = base.indexOf(':');
            return (colon > 0) ? base.substring(0, colon) : "";
        }
    }

    /**
     * Compiles ACL rules for a single L3 router into a {@link CompiledAclSnapshot}.
     */
    public static CompiledAclSnapshot compile(
            List<RouterAclRule> rules,
            long routerL3RoutingMbps,
            Collection<Integer> activeVlans,
            Collection<IndexedKeyEntry> keyEntries
    ) {
        long clampedRouterCap = Math.max(0L, routerL3RoutingMbps);
        if (rules == null || rules.isEmpty() || clampedRouterCap <= 0L) {
            return CompiledAclSnapshot.DEFAULT_DENY;
        }

        List<RouterAclRule> enabledRules = new ArrayList<>(rules.size());
        Set<Integer> candidateVlans = new TreeSet<>();
        if (activeVlans != null) {
            for (Integer vlan : activeVlans) {
                if (vlan != null && vlan >= RouterAclRule.MIN_VLAN_ID && vlan <= RouterAclRule.MAX_VLAN_ID) {
                    candidateVlans.add(vlan);
                }
            }
        }
        for (int i = 0; i < rules.size(); i++) {
            RouterAclRule rule = rules.get(i);
            if (rule == null || !rule.enabled()) {
                continue;
            }
            enabledRules.add(rule);
            if (rule.sourceVlanId() > 0) {
                candidateVlans.add(rule.sourceVlanId());
            }
            if (rule.targetVlanId() > 0) {
                candidateVlans.add(rule.targetVlanId());
            }
        }

        if (enabledRules.isEmpty() || candidateVlans.size() < 2) {
            return CompiledAclSnapshot.DEFAULT_DENY;
        }

        enabledRules.sort(RULE_PRIORITY_ORDER);
        List<IndexedKeyEntry> keys = (keyEntries == null || keyEntries.isEmpty())
                ? List.of()
                : List.copyOf(keyEntries);
        List<CompiledVlanRoute> compiledRoutes = new ArrayList<>();

        Integer[] vlanArray = candidateVlans.toArray(new Integer[0]);
        for (int s = 0; s < vlanArray.length; s++) {
            int srcVlan = vlanArray[s];
            for (int d = 0; d < vlanArray.length; d++) {
                int dstVlan = vlanArray[d];
                if (srcVlan == dstVlan) {
                    continue;
                }
                List<RouterAclRule> matching = new ArrayList<>(enabledRules.size());
                for (int r = 0; r < enabledRules.size(); r++) {
                    RouterAclRule rule = enabledRules.get(r);
                    if (rule.matchesDirection(srcVlan, dstVlan)) {
                        matching.add(rule);
                    }
                }
                if (matching.isEmpty()) {
                    continue;
                }
                CompiledVlanRoute route = compilePair(srcVlan, dstVlan, matching, keys, clampedRouterCap);
                if (route != null) {
                    compiledRoutes.add(route);
                }
            }
        }

        return CompiledAclSnapshot.fromRoutes(compiledRoutes, clampedRouterCap);
    }

    /**
     * Merges multiple router {@link CompiledAclSnapshot} instances into a union snapshot for
     * network-wide visibility/HSM/crafting permission checks (bitwise OR of permissions per
     * {@code (srcVlan, dstVlan, keyIndex)}).
     */
    public static CompiledAclSnapshot mergeSnapshots(Collection<CompiledAclSnapshot> snapshots) {
        if (snapshots == null || snapshots.isEmpty()) {
            return CompiledAclSnapshot.DEFAULT_DENY;
        }
        Map<Integer, List<CompiledVlanRoute>> byPair = new LinkedHashMap<>();
        long totalCap = 0L;
        for (CompiledAclSnapshot snap : snapshots) {
            if (snap == null || snap == CompiledAclSnapshot.DEFAULT_DENY) {
                continue;
            }
            totalCap = saturatingAdd(totalCap, snap.getRouterL3CapMbps());
            CompiledVlanRoute[] routes = snap.pairRoutes();
            for (int i = 0; i < routes.length; i++) {
                CompiledVlanRoute route = routes[i];
                if (route != null) {
                    int pairKey = CompiledAclSnapshot.packVlanPair(route.srcVlan(), route.dstVlan());
                    byPair.computeIfAbsent(pairKey, k -> new ArrayList<>()).add(route);
                }
            }
        }
        if (byPair.isEmpty()) {
            return CompiledAclSnapshot.DEFAULT_DENY;
        }
        List<CompiledVlanRoute> merged = new ArrayList<>(byPair.size());
        for (List<CompiledVlanRoute> pairList : byPair.values()) {
            if (pairList.size() == 1) {
                merged.add(pairList.get(0));
            } else {
                merged.add(mergePairRoutes(pairList));
            }
        }
        return CompiledAclSnapshot.fromRoutes(merged, totalCap);
    }

    private static CompiledVlanRoute compilePair(
            int srcVlan,
            int dstVlan,
            List<RouterAclRule> matchingRules,
            List<IndexedKeyEntry> keys,
            long routerL3CapMbps
    ) {
        int defaultPerm = evaluateDefaultPerm(matchingRules);
        boolean anyFilterRules = false;
        for (int i = 0; i < matchingRules.size(); i++) {
            RouterAclRule rule = matchingRules.get(i);
            if (rule.filterMode() != AclFilterMode.ALLOW_ALL && !rule.itemFilterIds().isEmpty()) {
                anyFilterRules = true;
                break;
            }
        }

        int maxDenseIdx = -1;
        Map<Integer, Byte> overrides = anyFilterRules && !keys.isEmpty() ? new HashMap<>() : null;
        boolean anyTransit = RoutePermissions.hasAnyTransit(defaultPerm);
        boolean anyView = RoutePermissions.has(defaultPerm, RoutePermissions.VIEW_STOCK);
        boolean anySparse = false;

        if (overrides != null) {
            for (int k = 0; k < keys.size(); k++) {
                IndexedKeyEntry entry = keys.get(k);
                int perm = evaluateKeyPerm(matchingRules, entry);
                if (perm != defaultPerm) {
                    overrides.put(entry.keyIndex(), (byte) perm);
                    if (entry.keyIndex() < CompiledVlanRoute.MAX_DENSE_KEY_INDEX) {
                        if (entry.keyIndex() > maxDenseIdx) {
                            maxDenseIdx = entry.keyIndex();
                        }
                    } else {
                        anySparse = true;
                    }
                    if (RoutePermissions.hasAnyTransit(perm)) {
                        anyTransit = true;
                    }
                    if (RoutePermissions.has(perm, RoutePermissions.VIEW_STOCK)) {
                        anyView = true;
                    }
                }
            }
        }

        if (defaultPerm == RoutePermissions.NONE && (overrides == null || overrides.isEmpty())) {
            return null;
        }

        byte[] dense = CompiledVlanRoute.EMPTY_BYTES;
        if (maxDenseIdx >= 0) {
            dense = new byte[maxDenseIdx + 1];
            Arrays.fill(dense, (byte) defaultPerm);
            for (Map.Entry<Integer, Byte> e : overrides.entrySet()) {
                int idx = e.getKey();
                if (idx < dense.length) {
                    dense[idx] = e.getValue();
                }
            }
        }

        int[] sparseKeys = CompiledVlanRoute.EMPTY_INTS;
        byte[] sparseVals = CompiledVlanRoute.EMPTY_BYTES;
        int sparseMask = 0;
        if (anySparse) {
            int sparseCount = 0;
            for (Integer idx : overrides.keySet()) {
                if (idx >= CompiledVlanRoute.MAX_DENSE_KEY_INDEX) {
                    sparseCount++;
                }
            }
            int cap = 8;
            while (cap < sparseCount * 2) {
                cap <<= 1;
            }
            sparseMask = cap - 1;
            sparseKeys = new int[cap];
            sparseVals = new byte[cap];
            for (Map.Entry<Integer, Byte> e : overrides.entrySet()) {
                int idx = e.getKey();
                if (idx >= CompiledVlanRoute.MAX_DENSE_KEY_INDEX) {
                    int target = idx + 1;
                    int slot = CompiledVlanRoute.mixInt(target) & sparseMask;
                    while (sparseKeys[slot] != 0) {
                        slot = (slot + 1) & sparseMask;
                    }
                    sparseKeys[slot] = target;
                    sparseVals[slot] = e.getValue();
                }
            }
        }

        long effectiveCap = anyTransit ? resolveRouteBandwidthCapMbps(matchingRules, routerL3CapMbps) : 0L;
        return new CompiledVlanRoute(
                srcVlan,
                dstVlan,
                (byte) defaultPerm,
                dense,
                sparseKeys,
                sparseVals,
                sparseMask,
                anyTransit,
                anyView,
                effectiveCap
        );
    }

    private static int evaluateDefaultPerm(List<RouterAclRule> matchingRules) {
        for (int i = 0; i < matchingRules.size(); i++) {
            RouterAclRule rule = matchingRules.get(i);
            switch (rule.filterMode()) {
                case ALLOW_ALL -> {
                    return rule.permissionMask();
                }
                case WHITELIST -> {
                    // Unlisted keys do not match a whitelist rule; fall through.
                }
                case BLACKLIST -> {
                    // Unlisted keys match a granting blacklist rule; pure-deny blacklist rules fall through.
                    if (rule.permissionMask() != RoutePermissions.NONE) {
                        return rule.permissionMask();
                    }
                }
            }
        }
        return RoutePermissions.NONE;
    }

    private static int evaluateKeyPerm(List<RouterAclRule> matchingRules, IndexedKeyEntry entry) {
        for (int i = 0; i < matchingRules.size(); i++) {
            RouterAclRule rule = matchingRules.get(i);
            switch (rule.filterMode()) {
                case ALLOW_ALL -> {
                    return rule.permissionMask();
                }
                case WHITELIST -> {
                    if (matchesAnyFilter(entry, rule.itemFilterIds())) {
                        return rule.permissionMask();
                    }
                }
                case BLACKLIST -> {
                    if (matchesAnyFilter(entry, rule.itemFilterIds())) {
                        // Explicit blacklist match stops First-Match-Wins evaluation immediately as DENY.
                        return RoutePermissions.NONE;
                    }
                    if (rule.permissionMask() != RoutePermissions.NONE) {
                        return rule.permissionMask();
                    }
                }
            }
        }
        return RoutePermissions.NONE;
    }

    private static long resolveRouteBandwidthCapMbps(List<RouterAclRule> matchingRules, long routerL3CapMbps) {
        for (int i = 0; i < matchingRules.size(); i++) {
            RouterAclRule rule = matchingRules.get(i);
            if (!RoutePermissions.hasAnyTransit(rule.permissionMask())) {
                continue;
            }
            long cap = rule.bandwidthCapMbps();
            if (cap <= 0L) {
                return routerL3CapMbps;
            }
            return Math.min(cap, routerL3CapMbps);
        }
        return routerL3CapMbps;
    }

    public static boolean matchesAnyFilter(IndexedKeyEntry entry, List<String> filters) {
        if (filters == null || filters.isEmpty()) {
            return false;
        }
        String baseId = entry.baseId();
        String namespace = entry.namespace();
        Set<String> tags = entry.tags();
        for (int i = 0; i < filters.size(); i++) {
            String token = filters.get(i);
            if (token == null || token.isEmpty()) {
                continue;
            }
            if (token.charAt(0) == '#') {
                String tagWithoutHash = token.substring(1);
                if (tags.contains(tagWithoutHash) || tags.contains(token)) {
                    return true;
                }
            } else if (token.endsWith(":*")) {
                String modId = token.substring(0, token.length() - 2);
                if (!modId.isEmpty() && modId.equals(namespace)) {
                    return true;
                }
            } else if (baseId.equals(token) || entry.canonicalId().equals(token)) {
                return true;
            }
        }
        return false;
    }

    private static CompiledVlanRoute mergePairRoutes(List<CompiledVlanRoute> routes) {
        CompiledVlanRoute first = routes.get(0);
        int defaultPerm = 0;
        int maxDenseLen = 0;
        boolean anyTransit = false;
        boolean anyView = false;
        long capSum = 0L;
        Set<Integer> sparseIndices = null;

        for (int i = 0; i < routes.size(); i++) {
            CompiledVlanRoute r = routes.get(i);
            defaultPerm |= r.defaultPermMask();
            if (r.densePermByKeyIndex().length > maxDenseLen) {
                maxDenseLen = r.densePermByKeyIndex().length;
            }
            if (r.anyTransitPermitted()) {
                anyTransit = true;
                capSum = saturatingAdd(capSum, r.effectiveRouteCapMbps());
            }
            anyView |= r.anyViewPermitted();
            int[] sk = r.sparseKeysPlusOne();
            for (int s = 0; s < sk.length; s++) {
                if (sk[s] != 0) {
                    if (sparseIndices == null) {
                        sparseIndices = new LinkedHashSet<>();
                    }
                    sparseIndices.add(sk[s] - 1);
                }
            }
        }

        byte[] dense = CompiledVlanRoute.EMPTY_BYTES;
        if (maxDenseLen > 0) {
            dense = new byte[maxDenseLen];
            for (int idx = 0; idx < maxDenseLen; idx++) {
                int combined = 0;
                for (int i = 0; i < routes.size(); i++) {
                    combined |= routes.get(i).getPermissions(idx);
                }
                dense[idx] = (byte) combined;
                anyTransit |= RoutePermissions.hasAnyTransit(combined);
                anyView |= RoutePermissions.has(combined, RoutePermissions.VIEW_STOCK);
            }
        }

        int[] sparseKeys = CompiledVlanRoute.EMPTY_INTS;
        byte[] sparseVals = CompiledVlanRoute.EMPTY_BYTES;
        int sparseMask = 0;
        if (sparseIndices != null && !sparseIndices.isEmpty()) {
            int cap = 8;
            while (cap < sparseIndices.size() * 2) {
                cap <<= 1;
            }
            sparseMask = cap - 1;
            sparseKeys = new int[cap];
            sparseVals = new byte[cap];
            for (Integer idx : sparseIndices) {
                int combined = 0;
                for (int i = 0; i < routes.size(); i++) {
                    combined |= routes.get(i).getPermissions(idx);
                }
                int target = idx + 1;
                int slot = CompiledVlanRoute.mixInt(target) & sparseMask;
                while (sparseKeys[slot] != 0) {
                    slot = (slot + 1) & sparseMask;
                }
                sparseKeys[slot] = target;
                sparseVals[slot] = (byte) combined;
                anyTransit |= RoutePermissions.hasAnyTransit(combined);
                anyView |= RoutePermissions.has(combined, RoutePermissions.VIEW_STOCK);
            }
        }

        return new CompiledVlanRoute(
                first.srcVlan(),
                first.dstVlan(),
                (byte) defaultPerm,
                dense,
                sparseKeys,
                sparseVals,
                sparseMask,
                anyTransit,
                anyView,
                capSum
        );
    }

    private static long saturatingAdd(long a, long b) {
        long r = a + b;
        if (((a ^ r) & (b ^ r)) < 0L) {
            return Long.MAX_VALUE;
        }
        return r;
    }
}
