package de.mts.beyondstorage.core.rack.column;

/**
 * Logical slot address within a rack column ({@code segmentIndex} in {@code 0..3},
 * {@code unitIndex} in {@code 0..15}).
 */
public record RackSlotAddress(int segmentIndex, int unitIndex) implements Comparable<RackSlotAddress> {
    public RackSlotAddress {
        if (segmentIndex < 0 || segmentIndex >= RackColumnTopology.MAX_COLUMN_BLOCKS) {
            throw new IllegalArgumentException(
                    "segmentIndex must be in 0.." + (RackColumnTopology.MAX_COLUMN_BLOCKS - 1) + ": " + segmentIndex);
        }
        if (unitIndex < 0 || unitIndex >= RackColumnTopology.UNITS_PER_BLOCK) {
            throw new IllegalArgumentException(
                    "unitIndex must be in 0.." + (RackColumnTopology.UNITS_PER_BLOCK - 1) + ": " + unitIndex);
        }
    }

    public int globalUnit() {
        return segmentIndex * RackColumnTopology.UNITS_PER_BLOCK + unitIndex;
    }

    public static RackSlotAddress fromGlobalUnit(int globalUnit) {
        int maxUnits = RackColumnTopology.MAX_COLUMN_UNITS;
        if (globalUnit < 0 || globalUnit >= maxUnits) {
            throw new IllegalArgumentException("globalUnit must be in 0.." + (maxUnits - 1) + ": " + globalUnit);
        }
        return new RackSlotAddress(
                globalUnit / RackColumnTopology.UNITS_PER_BLOCK,
                globalUnit % RackColumnTopology.UNITS_PER_BLOCK
        );
    }

    @Override
    public int compareTo(RackSlotAddress other) {
        return Integer.compare(this.globalUnit(), other.globalUnit());
    }
}
