package de.mts.beyondstorage.core.network;

/**
 * Bitflag permissions and filter modes for subnet router rule evaluation.
 */
public final class RouterPermission {
    public static final byte NONE = 0;
    public static final byte VISIBLE = 1;
    public static final byte TRANSFER = 2;
    public static final byte CRAFTING = 4;
    public static final byte ALL = VISIBLE | TRANSFER | CRAFTING;

    public static final byte MODE_WHITELIST = 0;
    public static final byte MODE_BLACKLIST = 1;

    private RouterPermission() {
    }
}
