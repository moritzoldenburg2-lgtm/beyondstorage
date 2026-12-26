package de.mts.beyondstorage.core.hardware;

import java.util.Locale;
import java.util.Objects;

/**
 * Physical slot-width footprint of a PCIe expansion card or slot.
 */
public enum PcieSlotWidth {
    SINGLE_SLOT(1, "single_slot"),
    DOUBLE_SLOT(2, "double_slot");

    private final int slotsConsumed;
    private final String id;

    PcieSlotWidth(int slotsConsumed, String id) {
        this.slotsConsumed = slotsConsumed;
        this.id = id;
    }

    public int slotsConsumed() {
        return this.slotsConsumed;
    }

    public String id() {
        return this.id;
    }

    /**
     * Returns {@code true} if a card of this width fits into a slot with {@code slotMaxWidth}.
     *
     * <p>{@link #SINGLE_SLOT} fits both {@link #SINGLE_SLOT} and {@link #DOUBLE_SLOT};
     * {@link #DOUBLE_SLOT} fits {@link #DOUBLE_SLOT} only.</p>
     */
    public boolean fitsInto(PcieSlotWidth slotMaxWidth) {
        Objects.requireNonNull(slotMaxWidth, "slotMaxWidth");
        return this.slotsConsumed <= slotMaxWidth.slotsConsumed;
    }

    /**
     * Resolves a slot width from its canonical id, enum name, or common alias.
     */
    public static PcieSlotWidth fromId(String id) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("PcieSlotWidth id must not be null or blank");
        }
        String normalized = id.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "single_slot", "single", "1" -> SINGLE_SLOT;
            case "double_slot", "double", "dual_slot", "dual", "2" -> DOUBLE_SLOT;
            default -> throw new IllegalArgumentException("Unknown PcieSlotWidth id: " + id);
        };
    }
}
