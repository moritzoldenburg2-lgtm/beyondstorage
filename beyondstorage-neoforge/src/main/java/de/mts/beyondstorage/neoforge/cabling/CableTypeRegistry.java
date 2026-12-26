package de.mts.beyondstorage.neoforge.cabling;

import de.mts.beyondstorage.core.cabling.CableBundleNode;
import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.core.cabling.StrandDomain;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * FML-free bridge mapping the 9 canonical {@link CablePalette} specifications between item path
 * strings, compact {@code short} palette IDs ({@code 0} = empty), {@link CableVisualProfile}s,
 * link capacities, and {@link StrandDomain}s.
 *
 * <p>Also provides lossless int-array packing helpers for {@code ValueOutput#putIntArray} /
 * {@code ValueInput#getIntArray} compact sync tags without string IDs.
 */
public final class CableTypeRegistry {
    public static final String MOD_NAMESPACE_PREFIX = "beyondstorage:";
    public static final short EMPTY_PALETTE_ID = CablePalette.EMPTY_PALETTE_ID;

    public static final int PACKED_PALETTE_INTS = CableBundleNode.MAX_SLOTS / 2;
    public static final int PACKED_TOPOLOGY_INTS = CableBundleNode.TOPOLOGY_BYTE_LENGTH / 4;

    private static final CableVisualProfile[] VISUAL_BY_PALETTE_ID;
    private static final String[] ITEM_PATH_BY_PALETTE_ID;
    private static final Map<String, Short> PALETTE_ID_BY_ITEM_PATH;
    private static final short[] ALL_PALETTE_IDS;

    static {
        List<CableSpec> specs = CablePalette.allSpecs();
        int maxLen = CablePalette.MAX_PALETTE_ID + 1;
        VISUAL_BY_PALETTE_ID = new CableVisualProfile[maxLen];
        ITEM_PATH_BY_PALETTE_ID = new String[maxLen];
        ALL_PALETTE_IDS = new short[specs.size()];
        Map<String, Short> byPath = new LinkedHashMap<>(specs.size() * 2);

        for (int i = 0; i < specs.size(); i++) {
            CableSpec spec = specs.get(i);
            short pid = spec.paletteId();
            VISUAL_BY_PALETTE_ID[pid] = CableVisualProfile.fromSpec(spec);
            ITEM_PATH_BY_PALETTE_ID[pid] = spec.id();
            byPath.put(spec.id(), pid);
            ALL_PALETTE_IDS[i] = pid;
        }
        PALETTE_ID_BY_ITEM_PATH = Collections.unmodifiableMap(byPath);
    }

    private CableTypeRegistry() {
    }

    public static List<CableSpec> allSpecs() {
        return CablePalette.allSpecs();
    }

    public static short[] allPaletteIds() {
        return ALL_PALETTE_IDS.clone();
    }

    /** Strips an optional {@code "beyondstorage:"} prefix and returns the canonical item path. */
    public static String normalizeItemPath(String itemPath) {
        if (itemPath == null) {
            return "";
        }
        if (itemPath.startsWith(MOD_NAMESPACE_PREFIX)) {
            return itemPath.substring(MOD_NAMESPACE_PREFIX.length());
        }
        return itemPath;
    }

    /** Returns the compact palette ID for {@code itemPath}, or {@link #EMPTY_PALETTE_ID} ({@code 0}) if unknown. */
    public static short getPaletteId(String itemPath) {
        String normalized = normalizeItemPath(itemPath);
        Short id = PALETTE_ID_BY_ITEM_PATH.get(normalized);
        return id != null ? id : EMPTY_PALETTE_ID;
    }

    public static boolean isRegisteredItemPath(String itemPath) {
        return getPaletteId(itemPath) != EMPTY_PALETTE_ID;
    }

    /** Returns the canonical item path for {@code paletteId}, or {@code null} if empty or unknown. */
    public static String getItemPath(short paletteId) {
        if (paletteId <= EMPTY_PALETTE_ID || paletteId >= ITEM_PATH_BY_PALETTE_ID.length) {
            return null;
        }
        return ITEM_PATH_BY_PALETTE_ID[paletteId];
    }

    public static CableSpec getSpec(short paletteId) {
        return CablePalette.byPaletteId(paletteId);
    }

    public static CableSpec getSpecByItemPath(String itemPath) {
        return CablePalette.byPaletteId(getPaletteId(itemPath));
    }

    /** Returns the visual profile mapped 1:1 from {@link CablePalette}, or {@code null} if empty or unknown. */
    public static CableVisualProfile getVisualProfile(short paletteId) {
        if (paletteId <= EMPTY_PALETTE_ID || paletteId >= VISUAL_BY_PALETTE_ID.length) {
            return null;
        }
        return VISUAL_BY_PALETTE_ID[paletteId];
    }

    /** Returns nominal capacity in Mbit/s ({@code 0} for power, empty, or unknown IDs). */
    public static long getCapacityMbps(short paletteId) {
        CableSpec spec = CablePalette.byPaletteId(paletteId);
        return spec != null ? spec.capacityMbps() : 0L;
    }

    /** Returns the physical {@link StrandDomain}, or {@code null} if empty or unknown. */
    public static StrandDomain getDomain(short paletteId) {
        CableSpec spec = CablePalette.byPaletteId(paletteId);
        return spec != null ? spec.domain() : null;
    }

    /** Packs {@code short[8]} palette IDs into {@code int[4]} (two 16-bit IDs per int, little-endian). */
    public static int[] packPaletteIds(short[] paletteIds) {
        if (paletteIds == null || paletteIds.length != CableBundleNode.MAX_SLOTS) {
            throw new IllegalArgumentException("paletteIds length must be " + CableBundleNode.MAX_SLOTS);
        }
        int[] packed = new int[PACKED_PALETTE_INTS];
        for (int i = 0; i < PACKED_PALETTE_INTS; i++) {
            int lo = paletteIds[i * 2] & 0xFFFF;
            int hi = paletteIds[i * 2 + 1] & 0xFFFF;
            packed[i] = lo | (hi << 16);
        }
        return packed;
    }

    /** Unpacks {@code int[4]} back into {@code short[8]} palette IDs. */
    public static short[] unpackPaletteIds(int[] packed) {
        short[] paletteIds = new short[CableBundleNode.MAX_SLOTS];
        if (packed == null) {
            return paletteIds;
        }
        int limit = Math.min(packed.length, PACKED_PALETTE_INTS);
        for (int i = 0; i < limit; i++) {
            int word = packed[i];
            paletteIds[i * 2] = (short) (word & 0xFFFF);
            paletteIds[i * 2 + 1] = (short) ((word >>> 16) & 0xFFFF);
        }
        return paletteIds;
    }

    /** Packs {@code byte[64]} topology payload into {@code int[16]} (four bytes per int, little-endian). */
    public static int[] packTopologyBytes(byte[] topologyBytes) {
        if (topologyBytes == null || topologyBytes.length != CableBundleNode.TOPOLOGY_BYTE_LENGTH) {
            throw new IllegalArgumentException("topologyBytes length must be " + CableBundleNode.TOPOLOGY_BYTE_LENGTH);
        }
        int[] packed = new int[PACKED_TOPOLOGY_INTS];
        for (int i = 0; i < PACKED_TOPOLOGY_INTS; i++) {
            int o = i * 4;
            packed[i] = (topologyBytes[o] & 0xFF)
                    | ((topologyBytes[o + 1] & 0xFF) << 8)
                    | ((topologyBytes[o + 2] & 0xFF) << 16)
                    | ((topologyBytes[o + 3] & 0xFF) << 24);
        }
        return packed;
    }

    /** Unpacks {@code int[16]} back into {@code byte[64]} topology payload. */
    public static byte[] unpackTopologyBytes(int[] packed) {
        byte[] topologyBytes = new byte[CableBundleNode.TOPOLOGY_BYTE_LENGTH];
        if (packed == null) {
            return topologyBytes;
        }
        int limit = Math.min(packed.length, PACKED_TOPOLOGY_INTS);
        for (int i = 0; i < limit; i++) {
            int word = packed[i];
            int o = i * 4;
            topologyBytes[o] = (byte) (word & 0xFF);
            topologyBytes[o + 1] = (byte) ((word >>> 8) & 0xFF);
            topologyBytes[o + 2] = (byte) ((word >>> 16) & 0xFF);
            topologyBytes[o + 3] = (byte) ((word >>> 24) & 0xFF);
        }
        return topologyBytes;
    }
}
