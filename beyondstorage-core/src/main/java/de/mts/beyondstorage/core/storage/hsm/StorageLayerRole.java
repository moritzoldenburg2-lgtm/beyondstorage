package de.mts.beyondstorage.core.storage.hsm;

import java.util.Locale;

/**
 * Logical 3-layer Hierarchical Storage Management (HSM) roles decoupled from physical drive priorities.
 */
public enum StorageLayerRole {
    /** Tier 0: NVMe SSD burst write-back cache, hot reads, and autocrafting I/O. */
    HOT_CACHE((byte) 0, 0),
    /** Tier 1: SATA/SAS SSD active working set and intermediate buffer. */
    WARM_ACTIVE((byte) 1, 1),
    /** Tier 2: Enterprise HDD mass storage and long-term cold archive. */
    COLD_BULK((byte) 2, 2);

    public static final byte UNASSIGNED_CODE = -1;
    public static final int TIER_COUNT = 3;

    private static final StorageLayerRole[] BY_CODE = {HOT_CACHE, WARM_ACTIVE, COLD_BULK};

    private final byte code;
    private final int tierIndex;

    StorageLayerRole(byte code, int tierIndex) {
        this.code = code;
        this.tierIndex = tierIndex;
    }

    public byte code() {
        return this.code;
    }

    public int tierIndex() {
        return this.tierIndex;
    }

    public static StorageLayerRole fromCode(byte code) {
        if (code < 0 || code >= BY_CODE.length) {
            return null;
        }
        return BY_CODE[code];
    }

    /**
     * Derives the default HSM layer role from a drive media type or registry item ID.
     */
    public static StorageLayerRole defaultForMediaType(String mediaTypeOrItemId) {
        if (mediaTypeOrItemId == null || mediaTypeOrItemId.isEmpty()) {
            return COLD_BULK;
        }
        String norm = mediaTypeOrItemId.toLowerCase(Locale.ROOT);
        if (norm.contains("nvme")) {
            return HOT_CACHE;
        }
        if (norm.contains("sata_ssd") || norm.contains("sas_ssd")
                || norm.contains("ssd") || norm.equals("sata") || norm.equals("sas")) {
            return WARM_ACTIVE;
        }
        return COLD_BULK;
    }

    /**
     * Derives the default HSM layer role from drive bandwidth per tick when no media label is present.
     */
    public static StorageLayerRole defaultForDriveBandwidth(long bwPerTick) {
        if (bwPerTick >= 4_096L) {
            return HOT_CACHE;
        }
        if (bwPerTick >= 64L) {
            return WARM_ACTIVE;
        }
        return COLD_BULK;
    }
}
