package de.mts.beyondstorage.core.routing;

/**
 * Bitmask flags defining directional L3 inter-VLAN / subnet permissions.
 */
public final class RoutePermissions {
    public static final int NONE = 0;
    public static final int VIEW_STOCK = 1 << 0;
    public static final int ITEM_PULL = 1 << 1;
    public static final int ITEM_PUSH = 1 << 2;
    public static final int CRAFT_REQUEST = 1 << 3;
    public static final int CRAFT_PROVIDE = 1 << 4;

    public static final int ALL = VIEW_STOCK | ITEM_PULL | ITEM_PUSH | CRAFT_REQUEST | CRAFT_PROVIDE;
    public static final int TRANSIT_MASK = ITEM_PULL | ITEM_PUSH | CRAFT_REQUEST | CRAFT_PROVIDE;

    private RoutePermissions() {
    }

    public static boolean has(int mask, int requiredBit) {
        return requiredBit != NONE && (mask & requiredBit) == requiredBit;
    }

    public static boolean hasAnyTransit(int mask) {
        return (mask & TRANSIT_MASK) != 0;
    }
}
