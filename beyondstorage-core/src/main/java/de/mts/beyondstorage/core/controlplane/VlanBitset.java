package de.mts.beyondstorage.core.controlplane;

import java.util.Arrays;
import java.util.Objects;

/**
 * Zero-allocation VLAN membership bitset utilities backed by a {@code long[64]} covering IEEE 802.1Q
 * VLAN IDs {@code 1..4094}. Reserved VLAN IDs {@code 0} and {@code 4095} are never valid members.
 */
public final class VlanBitset {
    public static final int MIN_VLAN_ID = 1;
    public static final int MAX_VLAN_ID = 4094;
    public static final int ARRAY_LENGTH = 64;

    private static final long FIRST_WORD_MASK = 0xFFFF_FFFF_FFFF_FFFEL;
    private static final long LAST_WORD_MASK = 0x7FFF_FFFF_FFFF_FFFFL;

    private VlanBitset() {
    }

    /**
     * Returns {@code true} if {@code vlanId} is within the valid IEEE 802.1Q range {@code 1..4094}.
     */
    public static boolean isValidVlan(int vlanId) {
        return vlanId >= MIN_VLAN_ID && vlanId <= MAX_VLAN_ID;
    }

    /**
     * Zero-allocation membership test for {@code vlanId} in {@code bitset}.
     */
    public static boolean contains(long[] bitset, int vlanId) {
        if (bitset == null || vlanId < MIN_VLAN_ID || vlanId > MAX_VLAN_ID) {
            return false;
        }
        int word = vlanId >>> 6;
        if (word >= bitset.length) {
            return false;
        }
        return (bitset[word] & (1L << (vlanId & 63))) != 0L;
    }

    /**
     * Sets the bit for {@code vlanId} in {@code bitset}.
     */
    public static void set(long[] bitset, int vlanId) {
        validateMutation(bitset, vlanId);
        bitset[vlanId >>> 6] |= (1L << (vlanId & 63));
    }

    /**
     * Clears the bit for {@code vlanId} in {@code bitset}.
     */
    public static void clear(long[] bitset, int vlanId) {
        validateMutation(bitset, vlanId);
        bitset[vlanId >>> 6] &= ~(1L << (vlanId & 63));
    }

    /**
     * Allocates a new {@code long[64]} with all valid VLAN IDs {@code 1..4094} enabled.
     */
    public static long[] allVlans() {
        long[] bits = new long[ARRAY_LENGTH];
        Arrays.fill(bits, -1L);
        bits[0] = FIRST_WORD_MASK;
        bits[ARRAY_LENGTH - 1] = LAST_WORD_MASK;
        return bits;
    }

    /**
     * Allocates a new {@code long[64]} with only {@code vlanId} enabled.
     */
    public static long[] singleVlan(int vlanId) {
        requireValidVlan(vlanId);
        long[] bits = new long[ARRAY_LENGTH];
        bits[vlanId >>> 6] = 1L << (vlanId & 63);
        return bits;
    }

    /**
     * Allocates a new {@code long[64]} with each specified valid VLAN ID enabled.
     */
    public static long[] ofVlans(int... vlanIds) {
        long[] bits = new long[ARRAY_LENGTH];
        if (vlanIds != null) {
            for (int vlanId : vlanIds) {
                requireValidVlan(vlanId);
                bits[vlanId >>> 6] |= (1L << (vlanId & 63));
            }
        }
        return bits;
    }

    /**
     * Returns {@link #allVlans()} when {@code bitset} is {@code null}, otherwise returns a defensive
     * {@code long[64]} clone masked to valid VLAN IDs {@code 1..4094}.
     */
    public static long[] cloneOrAll(long[] bitset) {
        if (bitset == null) {
            return allVlans();
        }
        long[] copy = new long[ARRAY_LENGTH];
        int len = Math.min(bitset.length, ARRAY_LENGTH);
        System.arraycopy(bitset, 0, copy, 0, len);
        copy[0] &= FIRST_WORD_MASK;
        copy[ARRAY_LENGTH - 1] &= LAST_WORD_MASK;
        return copy;
    }

    private static void validateMutation(long[] bitset, int vlanId) {
        Objects.requireNonNull(bitset, "bitset");
        requireValidVlan(vlanId);
        int word = vlanId >>> 6;
        if (word >= bitset.length) {
            throw new IllegalArgumentException(
                    "bitset length " + bitset.length + " cannot store VLAN " + vlanId);
        }
    }

    private static void requireValidVlan(int vlanId) {
        if (!isValidVlan(vlanId)) {
            throw new IllegalArgumentException(
                    "vlanId must be in " + MIN_VLAN_ID + ".." + MAX_VLAN_ID + ": " + vlanId);
        }
    }
}
