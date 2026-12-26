package de.mts.beyondstorage.core.routing;

import de.mts.beyondstorage.core.resource.ResourceKey;

import java.util.Collection;

/**
 * Immutable zero-allocation L3 ACL snapshot evaluated on the hot path.
 *
 * <p>Same-VLAN checks ({@code srcVlan == dstVlan}) short-circuit in O(1) to full permissions.
 * Distinct VLAN pairs without an explicitly compiled route default-deny to
 * {@link RoutePermissions#NONE} and {@code 0L} bandwidth.</p>
 */
public final class CompiledAclSnapshot {
    private static final int[] EMPTY_INTS = new int[0];
    private static final CompiledVlanRoute[] EMPTY_ROUTES = new CompiledVlanRoute[0];

    public static final CompiledAclSnapshot DEFAULT_DENY =
            new CompiledAclSnapshot(EMPTY_INTS, EMPTY_ROUTES, 0, 0, 0L);

    private final int[] pairKeys;
    private final CompiledVlanRoute[] pairRoutes;
    private final int tableMask;
    private final int routeCount;
    private final long routerL3CapMbps;

    CompiledAclSnapshot(
            int[] pairKeys,
            CompiledVlanRoute[] pairRoutes,
            int tableMask,
            int routeCount,
            long routerL3CapMbps
    ) {
        this.pairKeys = pairKeys;
        this.pairRoutes = pairRoutes;
        this.tableMask = tableMask;
        this.routeCount = routeCount;
        this.routerL3CapMbps = Math.max(0L, routerL3CapMbps);
    }

    static CompiledAclSnapshot fromRoutes(Collection<CompiledVlanRoute> routes, long routerL3CapMbps) {
        if (routes == null || routes.isEmpty()) {
            return routerL3CapMbps <= 0L
                    ? DEFAULT_DENY
                    : new CompiledAclSnapshot(EMPTY_INTS, EMPTY_ROUTES, 0, 0, routerL3CapMbps);
        }
        int cap = 16;
        int minCap = routes.size() * 2;
        while (cap < minCap) {
            cap <<= 1;
        }
        int mask = cap - 1;
        int[] keys = new int[cap];
        CompiledVlanRoute[] vals = new CompiledVlanRoute[cap];
        int count = 0;
        for (CompiledVlanRoute route : routes) {
            if (route == null || route.srcVlan() == route.dstVlan()) {
                continue;
            }
            int pairKey = packVlanPair(route.srcVlan(), route.dstVlan());
            int slot = mixInt(pairKey) & mask;
            while (keys[slot] != 0 && keys[slot] != pairKey) {
                slot = (slot + 1) & mask;
            }
            if (keys[slot] == 0) {
                keys[slot] = pairKey;
                count++;
            }
            vals[slot] = route;
        }
        if (count == 0) {
            return routerL3CapMbps <= 0L
                    ? DEFAULT_DENY
                    : new CompiledAclSnapshot(EMPTY_INTS, EMPTY_ROUTES, 0, 0, routerL3CapMbps);
        }
        return new CompiledAclSnapshot(keys, vals, mask, count, routerL3CapMbps);
    }

    /**
     * Converts a 64-bit packed {@link ResourceKey} into a non-negative dense key index suitable
     * for {@link #getPermissions(int, int, int)} and {@link #hasPermission(int, int, int, int)}.
     */
    public static int keyIndexOf(long resourceKey) {
        return (int) (ResourceKey.localIdOf(resourceKey) & 0x7FFF_FFFFL);
    }

    /**
     * Returns the full {@link RoutePermissions} bitmask for {@code (srcVlan -> dstVlan, keyIndex)}.
     * Zero allocations.
     */
    public int getPermissions(int srcVlan, int dstVlan, int keyIndex) {
        if (srcVlan == dstVlan) {
            return RoutePermissions.ALL;
        }
        if (this.routeCount == 0) {
            return RoutePermissions.NONE;
        }
        CompiledVlanRoute route = findRoute(srcVlan, dstVlan);
        return (route == null) ? RoutePermissions.NONE : route.getPermissions(keyIndex);
    }

    /**
     * Checks whether {@code requiredPermBit} is granted for {@code (srcVlan -> dstVlan, keyIndex)}.
     * Zero allocations.
     */
    public boolean hasPermission(int srcVlan, int dstVlan, int keyIndex, int requiredPermBit) {
        if (srcVlan == dstVlan) {
            return true;
        }
        if (requiredPermBit == RoutePermissions.NONE || this.routeCount == 0) {
            return false;
        }
        CompiledVlanRoute route = findRoute(srcVlan, dstVlan);
        if (route == null) {
            return false;
        }
        return (route.getPermissions(keyIndex) & requiredPermBit) == requiredPermBit;
    }

    /**
     * Returns the compiled per-route bandwidth cap in Mbps for {@code (srcVlan -> dstVlan)}.
     * Same-VLAN returns {@link Long#MAX_VALUE}; denied/missing routes return {@code 0L}.
     * Zero allocations.
     */
    public long getRouteBandwidthCapMbps(int srcVlan, int dstVlan) {
        if (srcVlan == dstVlan) {
            return Long.MAX_VALUE;
        }
        if (this.routeCount == 0) {
            return 0L;
        }
        CompiledVlanRoute route = findRoute(srcVlan, dstVlan);
        return (route == null) ? 0L : route.effectiveRouteCapMbps();
    }

    /**
     * Returns {@code true} if {@code srcVlan == dstVlan} or at least one transit permission
     * ({@code ITEM_PULL}, {@code ITEM_PUSH}, {@code CRAFT_REQUEST}, or {@code CRAFT_PROVIDE})
     * is permitted on this route. Zero allocations.
     */
    public boolean hasAnyTransitPermission(int srcVlan, int dstVlan) {
        if (srcVlan == dstVlan) {
            return true;
        }
        if (this.routeCount == 0) {
            return false;
        }
        CompiledVlanRoute route = findRoute(srcVlan, dstVlan);
        return route != null && route.anyTransitPermitted();
    }

    /**
     * Returns {@code true} if {@code srcVlan == dstVlan} or any permission bit (including
     * {@link RoutePermissions#VIEW_STOCK}) is granted on this route. Zero allocations.
     */
    public boolean hasAnyPermission(int srcVlan, int dstVlan) {
        if (srcVlan == dstVlan) {
            return true;
        }
        if (this.routeCount == 0) {
            return false;
        }
        CompiledVlanRoute route = findRoute(srcVlan, dstVlan);
        return route != null && (route.anyTransitPermitted() || route.anyViewPermitted());
    }

    public int getRouteCount() {
        return this.routeCount;
    }

    public long getRouterL3CapMbps() {
        return this.routerL3CapMbps;
    }

    CompiledVlanRoute findRoute(int srcVlan, int dstVlan) {
        int pairKey = packVlanPair(srcVlan, dstVlan);
        int[] keys = this.pairKeys;
        int mask = this.tableMask;
        int slot = mixInt(pairKey) & mask;
        while (true) {
            int existing = keys[slot];
            if (existing == 0) {
                return null;
            }
            if (existing == pairKey) {
                return this.pairRoutes[slot];
            }
            slot = (slot + 1) & mask;
        }
    }

    int[] pairKeys() {
        return this.pairKeys;
    }

    CompiledVlanRoute[] pairRoutes() {
        return this.pairRoutes;
    }

    static int packVlanPair(int srcVlan, int dstVlan) {
        return ((srcVlan & 0xFFFF) << 16) | (dstVlan & 0xFFFF);
    }

    static int mixInt(int x) {
        int h = x * 0x9E3779B9;
        return h ^ (h >>> 16);
    }
}
