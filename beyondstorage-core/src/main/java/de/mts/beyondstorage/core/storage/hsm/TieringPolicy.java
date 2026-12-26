package de.mts.beyondstorage.core.storage.hsm;

/**
 * Per-item or per-tag placement policy controlling HSM tiering behavior within a volume.
 */
public enum TieringPolicy {
    /** Default: dynamic placement via heat score and volume watermarks. */
    AUTO_TIER((byte) 0),
    /** Pinned permanently in Tier 0 (never destaged). */
    PIN_TO_HOT((byte) 1),
    /** Bulk items bypass Tier 0 and write directly to Tier 2. */
    WRITE_AROUND_COLD((byte) 2);

    private static final TieringPolicy[] BY_CODE = {AUTO_TIER, PIN_TO_HOT, WRITE_AROUND_COLD};

    private final byte code;

    TieringPolicy(byte code) {
        this.code = code;
    }

    public byte code() {
        return this.code;
    }

    public static TieringPolicy fromCode(byte code) {
        if (code < 0 || code >= BY_CODE.length) {
            return AUTO_TIER;
        }
        return BY_CODE[code];
    }
}
