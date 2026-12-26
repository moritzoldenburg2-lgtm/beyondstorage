package de.mts.beyondstorage.core.hardware;

import java.util.Objects;

/**
 * Validated descriptor of a single physical PCIe (or SXM mezzanine) slot inside a chassis or riser cage.
 */
public record PcieSlotSpec(
        int slotIndex,
        PcieCardHeight maxHeight,
        PcieSlotWidth maxWidth,
        int maxLanes
) {
    public PcieSlotSpec {
        if (slotIndex < 0) {
            throw new IllegalArgumentException("slotIndex must be >= 0: " + slotIndex);
        }
        Objects.requireNonNull(maxHeight, "maxHeight");
        Objects.requireNonNull(maxWidth, "maxWidth");
        if (maxLanes < 1) {
            throw new IllegalArgumentException("maxLanes must be >= 1: " + maxLanes);
        }
    }

    /**
     * Returns {@code true} if the card geometry {@code (cardHeight, cardWidth)} physically fits in this slot.
     */
    public boolean physicallyFits(PcieCardHeight cardHeight, PcieSlotWidth cardWidth) {
        Objects.requireNonNull(cardHeight, "cardHeight");
        Objects.requireNonNull(cardWidth, "cardWidth");
        return cardHeight.fitsInto(this.maxHeight) && cardWidth.fitsInto(this.maxWidth);
    }

    /**
     * Returns {@code true} if both physical geometry and effective PCIe lane width fit in this slot.
     */
    public boolean canFit(PcieCardHeight cardHeight, PcieSlotWidth cardWidth, int effectiveLanes) {
        if (effectiveLanes < 0) {
            throw new IllegalArgumentException("effectiveLanes must be >= 0: " + effectiveLanes);
        }
        return physicallyFits(cardHeight, cardWidth) && effectiveLanes <= this.maxLanes;
    }
}
