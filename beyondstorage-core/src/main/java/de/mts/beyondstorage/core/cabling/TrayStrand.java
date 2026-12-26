package de.mts.beyondstorage.core.cabling;

import java.util.Arrays;
import java.util.Objects;

/**
 * Mutable state of a single physical lane ({@code 0..7}) in a 2x4 cable tray bundle.
 *
 * <p>Lane addressing arranges 8 strands as 2 stacked layers across 4 lateral columns:
 * <ul>
 *     <li>Bottom layer: slots {@code 0..3} (columns {@code 0..3})</li>
 *     <li>Top layer: slots {@code 4..7} (columns {@code 0..3})</li>
 *     <li>Vertical partner in the same column: {@code slotIndex ^ 4}</li>
 * </ul>
 *
 * <p>Each strand carries a 6-bit {@code connectionMask} ordered {@code D, U, N, S, W, E}
 * (bits {@code 0..5}) and a 6-byte {@code neighborSlots} table where {@link #NO_LINK} ({@code -2})
 * marks an unlinked direction, {@link #EXTERNAL_EXIT} ({@code -1}) marks an exit into an external
 * cable or device port, and {@code 0..7} names the paired lane in the adjacent tray.
 */
public final class TrayStrand {
    public static final int SLOT_COUNT = 8;
    public static final int COLUMNS = 4;
    public static final int DIRECTION_COUNT = 6;

    public static final int DIR_DOWN = 0;
    public static final int DIR_UP = 1;
    public static final int DIR_NORTH = 2;
    public static final int DIR_SOUTH = 3;
    public static final int DIR_WEST = 4;
    public static final int DIR_EAST = 5;

    public static final byte NO_LINK = -2;
    public static final byte EXTERNAL_EXIT = -1;

    private static final int MASK_ALL_DIRS = 0x3F;

    private final int slotIndex;
    private short cablePaletteId;
    private StrandDomain domain;
    private byte connectionMask;
    private final byte[] neighborSlots;
    private byte externalPortHint;

    public TrayStrand(int slotIndex) {
        if (slotIndex < 0 || slotIndex >= SLOT_COUNT) {
            throw new IllegalArgumentException("slotIndex must be in 0.." + (SLOT_COUNT - 1) + ": " + slotIndex);
        }
        this.slotIndex = slotIndex;
        this.cablePaletteId = CablePalette.EMPTY_PALETTE_ID;
        this.domain = null;
        this.connectionMask = 0;
        this.neighborSlots = new byte[DIRECTION_COUNT];
        Arrays.fill(this.neighborSlots, NO_LINK);
        this.externalPortHint = EXTERNAL_EXIT;
    }

    public int getSlotIndex() {
        return this.slotIndex;
    }

    public short getCablePaletteId() {
        return this.cablePaletteId;
    }

    public StrandDomain getDomain() {
        return this.domain;
    }

    public byte getConnectionMask() {
        return this.connectionMask;
    }

    public byte getNeighborSlot(int dir) {
        validateDir(dir);
        return this.neighborSlots[dir];
    }

    public byte[] getNeighborSlotsCopy() {
        return Arrays.copyOf(this.neighborSlots, DIRECTION_COUNT);
    }

    public byte getExternalPortHint() {
        return this.externalPortHint;
    }

    public void setExternalPortHint(byte externalPortHint) {
        this.externalPortHint = externalPortHint;
    }

    public boolean isEmpty() {
        return this.cablePaletteId == CablePalette.EMPTY_PALETTE_ID;
    }

    public int column() {
        return this.slotIndex & 3;
    }

    public boolean isTopLayer() {
        return (this.slotIndex & 4) != 0;
    }

    public int stackedPartnerSlot() {
        return this.slotIndex ^ 4;
    }

    public void setStrand(CableSpec spec) {
        Objects.requireNonNull(spec, "spec");
        clear();
        this.cablePaletteId = spec.paletteId();
        this.domain = spec.domain();
    }

    public void clear() {
        this.cablePaletteId = CablePalette.EMPTY_PALETTE_ID;
        this.domain = null;
        this.connectionMask = 0;
        Arrays.fill(this.neighborSlots, NO_LINK);
        this.externalPortHint = EXTERNAL_EXIT;
    }

    public void setLink(int dir, byte neighborSlot) {
        validateDir(dir);
        if (neighborSlot == NO_LINK) {
            clearLink(dir);
            return;
        }
        if (neighborSlot < EXTERNAL_EXIT || neighborSlot >= SLOT_COUNT) {
            throw new IllegalArgumentException(
                    "neighborSlot must be NO_LINK (-2), EXTERNAL_EXIT (-1), or in 0.."
                            + (SLOT_COUNT - 1) + ": " + neighborSlot);
        }
        this.connectionMask = (byte) ((this.connectionMask | (1 << dir)) & MASK_ALL_DIRS);
        this.neighborSlots[dir] = neighborSlot;
    }

    public void clearLink(int dir) {
        validateDir(dir);
        this.connectionMask = (byte) (this.connectionMask & ~(1 << dir) & MASK_ALL_DIRS);
        this.neighborSlots[dir] = NO_LINK;
    }

    public boolean isLinked(int dir) {
        validateDir(dir);
        return (this.connectionMask & (1 << dir)) != 0;
    }

    public boolean isExternalExit(int dir) {
        return isLinked(dir) && this.neighborSlots[dir] == EXTERNAL_EXIT;
    }

    public boolean hasAnyLink() {
        return (this.connectionMask & MASK_ALL_DIRS) != 0;
    }

    public int linkCount() {
        return Integer.bitCount(this.connectionMask & MASK_ALL_DIRS);
    }

    public void copyFrom(TrayStrand other) {
        Objects.requireNonNull(other, "other");
        this.cablePaletteId = other.cablePaletteId;
        this.domain = other.domain;
        this.connectionMask = (byte) (other.connectionMask & MASK_ALL_DIRS);
        System.arraycopy(other.neighborSlots, 0, this.neighborSlots, 0, DIRECTION_COUNT);
        this.externalPortHint = other.externalPortHint;
    }

    public TrayStrand copy() {
        TrayStrand copy = new TrayStrand(this.slotIndex);
        copy.copyFrom(this);
        return copy;
    }

    void writeTopology(byte[] dest, int offset) {
        dest[offset] = (byte) (this.connectionMask & MASK_ALL_DIRS);
        System.arraycopy(this.neighborSlots, 0, dest, offset + 1, DIRECTION_COUNT);
        dest[offset + 7] = this.externalPortHint;
    }

    void readTopology(byte[] src, int offset) {
        int rawMask = src[offset] & MASK_ALL_DIRS;
        int cleanMask = 0;
        for (int dir = 0; dir < DIRECTION_COUNT; dir++) {
            byte neighbor = src[offset + 1 + dir];
            boolean linked = (rawMask & (1 << dir)) != 0
                    && neighbor >= EXTERNAL_EXIT
                    && neighbor < SLOT_COUNT;
            if (linked) {
                cleanMask |= (1 << dir);
                this.neighborSlots[dir] = neighbor;
            } else {
                this.neighborSlots[dir] = NO_LINK;
            }
        }
        this.connectionMask = (byte) cleanMask;
        this.externalPortHint = src[offset + 7];
    }

    void applyPaletteSpec(CableSpec spec) {
        if (spec == null) {
            clear();
        } else {
            this.cablePaletteId = spec.paletteId();
            this.domain = spec.domain();
        }
    }

    private static void validateDir(int dir) {
        if (dir < 0 || dir >= DIRECTION_COUNT) {
            throw new IllegalArgumentException("dir must be in 0.." + (DIRECTION_COUNT - 1) + ": " + dir);
        }
    }

    @Override
    public boolean equals(Object o) {
        return (this == o) || (o instanceof TrayStrand other
                && this.slotIndex == other.slotIndex
                && this.cablePaletteId == other.cablePaletteId
                && this.domain == other.domain
                && this.connectionMask == other.connectionMask
                && this.externalPortHint == other.externalPortHint
                && Arrays.equals(this.neighborSlots, other.neighborSlots));
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(this.slotIndex, this.cablePaletteId, this.domain,
                this.connectionMask, this.externalPortHint);
        return 31 * result + Arrays.hashCode(this.neighborSlots);
    }
}
