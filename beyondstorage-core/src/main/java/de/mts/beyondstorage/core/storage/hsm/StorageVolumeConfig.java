package de.mts.beyondstorage.core.storage.hsm;

/**
 * Immutable configuration of a logical HSM storage volume containing Tier 0, Tier 1, and Tier 2 partitions.
 */
public record StorageVolumeConfig(
        int volumeId,
        String name,
        float tier0HighWatermark,
        float tier0LowWatermark,
        float tier1HighWatermark,
        float tier1LowWatermark,
        int promotionHeatThreshold,
        int decayIntervalTicks
) {
    public static final int DEFAULT_VOLUME_ID = 0;
    public static final String DEFAULT_VOLUME_NAME = "Main-Fabric";
    public static final float DEFAULT_T0_HIGH = 0.80f;
    public static final float DEFAULT_T0_LOW = 0.60f;
    public static final float DEFAULT_T1_HIGH = 0.85f;
    public static final float DEFAULT_T1_LOW = 0.65f;
    public static final int DEFAULT_PROMOTION_HEAT = 1024;
    public static final int DEFAULT_DECAY_INTERVAL_TICKS = 20;

    public static final float MIN_WATERMARK = 0.05f;
    public static final float MAX_WATERMARK = 1.00f;
    public static final int MIN_PROMOTION_HEAT = 1;
    public static final int MAX_PROMOTION_HEAT = 0xFFFF;
    public static final int MIN_DECAY_INTERVAL = 1;
    public static final int MAX_DECAY_INTERVAL = 72_000;

    public StorageVolumeConfig {
        if (volumeId < 0) {
            throw new IllegalArgumentException("volumeId must be >= 0: " + volumeId);
        }
        String trimmed = (name == null) ? "" : name.trim();
        if (trimmed.isEmpty()) {
            name = (volumeId == DEFAULT_VOLUME_ID) ? DEFAULT_VOLUME_NAME : ("Volume-" + volumeId);
        } else {
            name = trimmed;
        }
        if (Float.isNaN(tier0LowWatermark) || Float.isNaN(tier0HighWatermark)) {
            throw new IllegalArgumentException("Tier 0 watermarks must be finite");
        }
        if (Float.isNaN(tier1LowWatermark) || Float.isNaN(tier1HighWatermark)) {
            throw new IllegalArgumentException("Tier 1 watermarks must be finite");
        }
        tier0LowWatermark = Math.clamp(tier0LowWatermark, MIN_WATERMARK, MAX_WATERMARK - 0.01f);
        tier0HighWatermark = Math.clamp(tier0HighWatermark, MIN_WATERMARK + 0.01f, MAX_WATERMARK);
        if (tier0LowWatermark >= tier0HighWatermark) {
            throw new IllegalArgumentException("tier0LowWatermark (" + tier0LowWatermark
                    + ") must be < tier0HighWatermark (" + tier0HighWatermark + ")");
        }
        tier1LowWatermark = Math.clamp(tier1LowWatermark, MIN_WATERMARK, MAX_WATERMARK - 0.01f);
        tier1HighWatermark = Math.clamp(tier1HighWatermark, MIN_WATERMARK + 0.01f, MAX_WATERMARK);
        if (tier1LowWatermark >= tier1HighWatermark) {
            throw new IllegalArgumentException("tier1LowWatermark (" + tier1LowWatermark
                    + ") must be < tier1HighWatermark (" + tier1HighWatermark + ")");
        }
        promotionHeatThreshold = Math.clamp(promotionHeatThreshold, MIN_PROMOTION_HEAT, MAX_PROMOTION_HEAT);
        decayIntervalTicks = Math.clamp(decayIntervalTicks, MIN_DECAY_INTERVAL, MAX_DECAY_INTERVAL);
    }

    public static StorageVolumeConfig defaultVolume() {
        return new StorageVolumeConfig(
                DEFAULT_VOLUME_ID,
                DEFAULT_VOLUME_NAME,
                DEFAULT_T0_HIGH,
                DEFAULT_T0_LOW,
                DEFAULT_T1_HIGH,
                DEFAULT_T1_LOW,
                DEFAULT_PROMOTION_HEAT,
                DEFAULT_DECAY_INTERVAL_TICKS
        );
    }

    public static StorageVolumeConfig defaultForId(int volumeId, String name) {
        return new StorageVolumeConfig(
                volumeId,
                name,
                DEFAULT_T0_HIGH,
                DEFAULT_T0_LOW,
                DEFAULT_T1_HIGH,
                DEFAULT_T1_LOW,
                DEFAULT_PROMOTION_HEAT,
                DEFAULT_DECAY_INTERVAL_TICKS
        );
    }

    public int tier0HighPct() {
        return Math.round(this.tier0HighWatermark * 100.0f);
    }

    public int tier0LowPct() {
        return Math.round(this.tier0LowWatermark * 100.0f);
    }

    public int tier1HighPct() {
        return Math.round(this.tier1HighWatermark * 100.0f);
    }

    public int tier1LowPct() {
        return Math.round(this.tier1LowWatermark * 100.0f);
    }
}
