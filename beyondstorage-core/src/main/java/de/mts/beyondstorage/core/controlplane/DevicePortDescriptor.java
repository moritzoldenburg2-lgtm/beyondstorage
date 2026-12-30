package de.mts.beyondstorage.core.controlplane;

import java.util.Objects;

/**
 * Immutable descriptor of a single physical or virtual port on a {@link ControlPlaneDevice}.
 */
public record DevicePortDescriptor(
        int portIndex,
        String label,
        boolean uplink,
        PortMediaKind mediaKind,
        long maxMbps,
        boolean poeCapable,
        long macAddress
) {
    /**
     * Locally administered unicast OUI prefix {@code 02:B5:00:00:00:00}.
     */
    public static final long OUI_PREFIX = 0x02_B5_00_00_00_00L;

    /**
     * Bitmask covering the 48 bits of an IEEE 802.3 MAC address.
     */
    public static final long MAC_MASK = 0xFFFF_FFFF_FFFFL;

    private static final char[] HEX_UPPER = "0123456789ABCDEF".toCharArray();

    public DevicePortDescriptor {
        if (portIndex < 0) {
            throw new IllegalArgumentException("portIndex must be >= 0: " + portIndex);
        }
        Objects.requireNonNull(label, "label");
        if (label.isBlank()) {
            throw new IllegalArgumentException("label must not be blank");
        }
        Objects.requireNonNull(mediaKind, "mediaKind");
        if (maxMbps <= 0L) {
            throw new IllegalArgumentException("maxMbps must be > 0: " + maxMbps);
        }
        if ((macAddress & ~MAC_MASK) != 0L) {
            throw new IllegalArgumentException("macAddress must fit in 48 bits: " + macAddress);
        }
    }

    /**
     * Deterministically derives a locally administered unicast MAC address under {@code 02:B5:xx:xx:xx:xx}.
     * Adjacent port indices on the same device receive distinct consecutive suffixes modulo {@code 2^32}.
     */
    public static long generateMac(long deviceNodeId, int portIndex) {
        long h = mix64(deviceNodeId);
        long deviceBase = (h ^ (h >>> 32)) & 0xFFFF_FFFFL;
        long suffix = (deviceBase + (portIndex & 0xFFFF_FFFFL)) & 0xFFFF_FFFFL;
        return OUI_PREFIX | suffix;
    }

    /**
     * Formats the lower 48 bits of {@code mac} as uppercase colon-delimited hex ({@code XX:XX:XX:XX:XX:XX}).
     */
    public static String formatMac(long mac) {
        long masked = mac & MAC_MASK;
        char[] out = new char[17];
        int pos = 0;
        for (int shift = 40; shift >= 0; shift -= 8) {
            int octet = (int) ((masked >>> shift) & 0xFFL);
            out[pos++] = HEX_UPPER[octet >>> 4];
            out[pos++] = HEX_UPPER[octet & 0x0F];
            if (shift > 0) {
                out[pos++] = ':';
            }
        }
        return new String(out);
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
