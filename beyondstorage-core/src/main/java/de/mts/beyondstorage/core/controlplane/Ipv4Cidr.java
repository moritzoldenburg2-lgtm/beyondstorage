package de.mts.beyondstorage.core.controlplane;

/**
 * Pure 32-bit packed {@code int} IPv4 and CIDR utility.
 *
 * <p>Addresses are stored in network byte order inside a signed 32-bit {@code int}
 * ({@code a.b.c.d -> (a << 24) | (b << 16) | (c << 8) | d}). All bitwise operations
 * ({@link #prefixMask}, {@link #networkOf}, {@link #broadcastOf}, {@link #contains},
 * {@link #isValidHost}) execute in O(1) time with zero heap allocations.</p>
 */
public final class Ipv4Cidr {
    private Ipv4Cidr() {
    }

    /**
     * Parses a dotted-quad IPv4 string ({@code a.b.c.d}, each octet {@code 0..255}) into a packed
     * 32-bit integer.
     *
     * @throws IllegalArgumentException if {@code dotted} is {@code null} or not a valid dotted-quad IPv4 address
     */
    public static int parse(String dotted) {
        if (dotted == null || dotted.isEmpty()) {
            throw new IllegalArgumentException("IPv4 address must not be null or empty");
        }
        int len = dotted.length();
        int result = 0;
        int octetIndex = 0;
        int octetValue = 0;
        int octetDigits = 0;

        for (int i = 0; i < len; i++) {
            char c = dotted.charAt(i);
            if (c == '.') {
                if (octetDigits == 0 || octetIndex >= 3) {
                    throw new IllegalArgumentException("Invalid IPv4 address: " + dotted);
                }
                result = (result << 8) | octetValue;
                octetIndex++;
                octetValue = 0;
                octetDigits = 0;
            } else if (c >= '0' && c <= '9') {
                if (octetDigits >= 3) {
                    throw new IllegalArgumentException("Invalid IPv4 octet in address: " + dotted);
                }
                octetValue = (octetValue * 10) + (c - '0');
                if (octetValue > 255) {
                    throw new IllegalArgumentException("IPv4 octet out of range 0..255 in address: " + dotted);
                }
                octetDigits++;
            } else {
                throw new IllegalArgumentException("Invalid character in IPv4 address: " + dotted);
            }
        }

        if (octetDigits == 0 || octetIndex != 3) {
            throw new IllegalArgumentException("Invalid IPv4 address: " + dotted);
        }
        return (result << 8) | octetValue;
    }

    /**
     * Formats a packed 32-bit IPv4 integer as dotted-quad decimal notation ({@code a.b.c.d}).
     */
    public static String format(int ipv4) {
        return ((ipv4 >>> 24) & 0xFF)
                + "." + ((ipv4 >>> 16) & 0xFF)
                + "." + ((ipv4 >>> 8) & 0xFF)
                + "." + (ipv4 & 0xFF);
    }

    /**
     * Computes the contiguous network mask for a CIDR {@code prefixLength} in {@code 0..32}.
     * Zero allocations.
     */
    public static int prefixMask(int prefixLength) {
        if (prefixLength < 0 || prefixLength > 32) {
            throw new IllegalArgumentException("prefixLength must be in 0..32, got " + prefixLength);
        }
        return prefixLength == 0 ? 0 : (-1 << (32 - prefixLength));
    }

    /**
     * Returns the network address for {@code ipv4} with the given {@code prefixLength} ({@code 0..32}).
     * Zero allocations.
     */
    public static int networkOf(int ipv4, int prefixLength) {
        return ipv4 & prefixMask(prefixLength);
    }

    /**
     * Returns the broadcast address for {@code ipv4} with the given {@code prefixLength} ({@code 0..32}).
     * Zero allocations.
     */
    public static int broadcastOf(int ipv4, int prefixLength) {
        int mask = prefixMask(prefixLength);
        return (ipv4 & mask) | ~mask;
    }

    /**
     * Returns {@code true} if {@code candidateIpv4} lies inside the subnet {@code networkIpv4/prefixLength}.
     * Zero allocations.
     */
    public static boolean contains(int networkIpv4, int prefixLength, int candidateIpv4) {
        if (prefixLength < 0 || prefixLength > 32) {
            throw new IllegalArgumentException("prefixLength must be in 0..32, got " + prefixLength);
        }
        if (prefixLength == 0) {
            return true;
        }
        int mask = -1 << (32 - prefixLength);
        return (candidateIpv4 & mask) == (networkIpv4 & mask);
    }

    /**
     * Returns {@code true} if {@code candidateIpv4} is a usable host address inside
     * {@code networkIpv4/prefixLength}. For {@code /0../30}, the network and broadcast addresses
     * are excluded; for {@code /31} (RFC 3021) and {@code /32}, all addresses in the prefix are valid hosts.
     * Zero allocations.
     */
    public static boolean isValidHost(int networkIpv4, int prefixLength, int candidateIpv4) {
        int mask = prefixMask(prefixLength);
        int net = networkIpv4 & mask;
        if ((candidateIpv4 & mask) != net) {
            return false;
        }
        if (prefixLength >= 31) {
            return true;
        }
        int broadcast = net | ~mask;
        return candidateIpv4 != net && candidateIpv4 != broadcast;
    }

    /**
     * Formats the canonical CIDR string {@code network/prefixLength}.
     */
    public static String formatCidr(int networkIpv4, int prefixLength) {
        return format(networkOf(networkIpv4, prefixLength)) + "/" + prefixLength;
    }
}
