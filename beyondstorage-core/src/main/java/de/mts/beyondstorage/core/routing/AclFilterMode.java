package de.mts.beyondstorage.core.routing;

/**
 * Filter matching mode for an L3 {@link RouterAclRule}.
 */
public enum AclFilterMode {
    ALLOW_ALL((byte) 0),
    WHITELIST((byte) 1),
    BLACKLIST((byte) 2);

    private final byte code;

    AclFilterMode(byte code) {
        this.code = code;
    }

    public byte code() {
        return this.code;
    }

    public static AclFilterMode fromCode(byte code) {
        return switch (code) {
            case 1 -> WHITELIST;
            case 2 -> BLACKLIST;
            default -> ALLOW_ALL;
        };
    }
}
