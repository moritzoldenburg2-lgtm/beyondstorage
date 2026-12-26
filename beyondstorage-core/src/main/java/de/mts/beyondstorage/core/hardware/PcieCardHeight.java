package de.mts.beyondstorage.core.hardware;

import java.util.Locale;
import java.util.Objects;

/**
 * Physical bracket/form-factor height class of a PCIe expansion card or slot.
 */
public enum PcieCardHeight {
    LOW_PROFILE("low_profile"),
    FULL_HEIGHT("full_height"),
    SXM_MEZZANINE("sxm_mezzanine");

    private final String id;

    PcieCardHeight(String id) {
        this.id = id;
    }

    public String id() {
        return this.id;
    }

    /**
     * Returns {@code true} if a card of this height physically fits into a slot with {@code slotMaxHeight}.
     *
     * <p>{@link #LOW_PROFILE} fits {@link #LOW_PROFILE} and {@link #FULL_HEIGHT};
     * {@link #FULL_HEIGHT} fits {@link #FULL_HEIGHT} only;
     * {@link #SXM_MEZZANINE} fits {@link #SXM_MEZZANINE} only.</p>
     */
    public boolean fitsInto(PcieCardHeight slotMaxHeight) {
        Objects.requireNonNull(slotMaxHeight, "slotMaxHeight");
        return switch (this) {
            case LOW_PROFILE -> slotMaxHeight == LOW_PROFILE || slotMaxHeight == FULL_HEIGHT;
            case FULL_HEIGHT -> slotMaxHeight == FULL_HEIGHT;
            case SXM_MEZZANINE -> slotMaxHeight == SXM_MEZZANINE;
        };
    }

    /**
     * Resolves a height from its canonical id, enum name, or common slot-type alias.
     */
    public static PcieCardHeight fromId(String id) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("PcieCardHeight id must not be null or blank");
        }
        String normalized = id.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "low_profile", "lp", "pcie_lp" -> LOW_PROFILE;
            case "full_height", "fh", "pcie_fh" -> FULL_HEIGHT;
            case "sxm_mezzanine", "sxm" -> SXM_MEZZANINE;
            default -> throw new IllegalArgumentException("Unknown PcieCardHeight id: " + id);
        };
    }
}
