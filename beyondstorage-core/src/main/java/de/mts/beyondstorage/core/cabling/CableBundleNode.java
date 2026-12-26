package de.mts.beyondstorage.core.cabling;

import java.util.Arrays;
import java.util.Objects;

/**
 * Pure-Java 8-lane (2x4) structured cable tray node backed by {@link TrayStrand} entries ({@code 0..7}).
 *
 * <p>Provides compact string-free synchronization encoding ({@code short[8]} palette IDs and a
 * fixed {@value #TOPOLOGY_BYTE_LENGTH}-byte topology block), vertical column EMI hazard detection,
 * and parallel LAG member gating.
 */
public final class CableBundleNode {
    public static final int MAX_SLOTS = TrayStrand.SLOT_COUNT;
    public static final int MAX_LAG_MEMBERS = 8;

    /** Bytes per lane in compact topology layout: 1 connectionMask + 6 neighborSlots + 1 externalPortHint. */
    public static final int STRAND_TOPOLOGY_BYTES = 8;
    public static final int TOPOLOGY_BYTE_LENGTH = MAX_SLOTS * STRAND_TOPOLOGY_BYTES;

    private final TrayStrand[] strands;

    public CableBundleNode() {
        this.strands = new TrayStrand[MAX_SLOTS];
        for (int i = 0; i < MAX_SLOTS; i++) {
            this.strands[i] = new TrayStrand(i);
        }
    }

    public void placeStrand(int slot, CableSpec spec) {
        validateSlot(slot);
        Objects.requireNonNull(spec, "spec");
        this.strands[slot].setStrand(spec);
    }

    public void clearSlot(int slot) {
        validateSlot(slot);
        this.strands[slot].clear();
    }

    public void clearAll() {
        for (int i = 0; i < MAX_SLOTS; i++) {
            this.strands[i].clear();
        }
    }

    public int findFirstFreeSlot() {
        for (int i = 0; i < MAX_SLOTS; i++) {
            if (this.strands[i].isEmpty()) {
                return i;
            }
        }
        return -1;
    }

    public TrayStrand getStrand(int slot) {
        validateSlot(slot);
        return this.strands[slot];
    }

    public int occupiedCount() {
        int count = 0;
        for (int i = 0; i < MAX_SLOTS; i++) {
            if (!this.strands[i].isEmpty()) {
                count++;
            }
        }
        return count;
    }

    public boolean isEmpty() {
        for (int i = 0; i < MAX_SLOTS; i++) {
            if (!this.strands[i].isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Encodes the 8 slot palette IDs for compact network sync (no strings).
     */
    public short[] encodePaletteIds() {
        short[] paletteIds = new short[MAX_SLOTS];
        writePaletteIds(paletteIds);
        return paletteIds;
    }

    /**
     * Zero-allocation write of the 8 slot palette IDs into {@code dest} (length {@value #MAX_SLOTS}).
     */
    public void writePaletteIds(short[] dest) {
        if (dest == null || dest.length != MAX_SLOTS) {
            throw new IllegalArgumentException("paletteIds length must be " + MAX_SLOTS);
        }
        for (int i = 0; i < MAX_SLOTS; i++) {
            dest[i] = this.strands[i].getCablePaletteId();
        }
    }

    /**
     * Encodes per-lane topology into a fixed {@value #TOPOLOGY_BYTE_LENGTH}-byte buffer (no strings).
     */
    public byte[] encodeTopologyBytes() {
        byte[] topologyBytes = new byte[TOPOLOGY_BYTE_LENGTH];
        writeTopologyBytes(topologyBytes);
        return topologyBytes;
    }

    /**
     * Zero-allocation write of per-lane topology into {@code dest} (length {@value #TOPOLOGY_BYTE_LENGTH}).
     */
    public void writeTopologyBytes(byte[] dest) {
        if (dest == null || dest.length != TOPOLOGY_BYTE_LENGTH) {
            throw new IllegalArgumentException("topologyBytes length must be " + TOPOLOGY_BYTE_LENGTH);
        }
        for (int i = 0; i < MAX_SLOTS; i++) {
            this.strands[i].writeTopology(dest, i * STRAND_TOPOLOGY_BYTES);
        }
    }

    /**
     * Applies a compact string-free sync payload atomically after validating all palette IDs.
     */
    public void applyCompactSync(short[] paletteIds, byte[] topologyBytes) {
        if (paletteIds == null || paletteIds.length != MAX_SLOTS) {
            throw new IllegalArgumentException("paletteIds length must be " + MAX_SLOTS);
        }
        if (topologyBytes == null || topologyBytes.length != TOPOLOGY_BYTE_LENGTH) {
            throw new IllegalArgumentException("topologyBytes length must be " + TOPOLOGY_BYTE_LENGTH);
        }
        for (int i = 0; i < MAX_SLOTS; i++) {
            short pid = paletteIds[i];
            if (pid != CablePalette.EMPTY_PALETTE_ID && CablePalette.byPaletteId(pid) == null) {
                throw new IllegalArgumentException("Unknown cable palette id at slot " + i + ": " + pid);
            }
        }
        for (int i = 0; i < MAX_SLOTS; i++) {
            short pid = paletteIds[i];
            TrayStrand strand = this.strands[i];
            if (pid == CablePalette.EMPTY_PALETTE_ID) {
                strand.clear();
            } else {
                strand.applyPaletteSpec(CablePalette.byPaletteId(pid));
                strand.readTopology(topologyBytes, i * STRAND_TOPOLOGY_BYTES);
            }
        }
    }

    /**
     * Returns {@code true} iff {@code slot} and its vertically stacked partner ({@code slot ^ 4})
     * are both occupied and one carries {@link StrandDomain#POWER_230V} while the other carries
     * {@link StrandDomain#DATA_COPPER}. Fiber, DAC, and 48V DC strands never trigger an EMI hazard.
     */
    public boolean hasColumnEmiHazard(int slot) {
        validateSlot(slot);
        TrayStrand a = this.strands[slot];
        TrayStrand b = this.strands[slot ^ 4];
        if (a.isEmpty() || b.isEmpty()) {
            return false;
        }
        StrandDomain da = a.getDomain();
        StrandDomain db = b.getDomain();
        return (da.isEmiSource() && db.isEmiSensitive())
                || (db.isEmiSource() && da.isEmiSensitive());
    }

    /**
     * Counts the number of vertical columns ({@code 0..3}) exhibiting a 230V-over-copper EMI hazard.
     */
    public int countEmiHazards() {
        int hazards = 0;
        for (int col = 0; col < TrayStrand.COLUMNS; col++) {
            if (hasColumnEmiHazard(col)) {
                hazards++;
            }
        }
        return hazards;
    }

    /**
     * Returns {@code true} when another parallel link aggregation member may be added.
     */
    public static boolean canAddParallelLagMember(int currentParallelCount) {
        return currentParallelCount >= 0 && currentParallelCount < MAX_LAG_MEMBERS;
    }

    public CableBundleNode copy() {
        CableBundleNode copy = new CableBundleNode();
        for (int i = 0; i < MAX_SLOTS; i++) {
            copy.strands[i].copyFrom(this.strands[i]);
        }
        return copy;
    }

    private static void validateSlot(int slot) {
        if (slot < 0 || slot >= MAX_SLOTS) {
            throw new IllegalArgumentException("slot must be in 0.." + (MAX_SLOTS - 1) + ": " + slot);
        }
    }

    @Override
    public boolean equals(Object o) {
        return (this == o) || (o instanceof CableBundleNode other
                && Arrays.equals(this.strands, other.strands));
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(this.strands);
    }
}
