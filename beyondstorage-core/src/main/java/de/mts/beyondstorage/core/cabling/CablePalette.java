package de.mts.beyondstorage.core.cabling;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Canonical registry of the 9 structured cabling specs with stable compact palette IDs {@code 1..9}.
 * Palette ID {@code 0} ({@link #EMPTY_PALETTE_ID}) always represents an empty tray lane.
 */
public final class CablePalette {
    public static final short EMPTY_PALETTE_ID = 0;

    public static final CableSpec CAT_6A_10G = new CableSpec(
            (short) 1, "cat_6a_10g", StrandDomain.DATA_COPPER, 10_000L, 0x2563EB, 0.625f, false);
    public static final CableSpec CAT_7_25G = new CableSpec(
            (short) 2, "cat_7_25g", StrandDomain.DATA_COPPER, 25_000L, 0xF97316, 0.625f, false);
    public static final CableSpec DAC_100G = new CableSpec(
            (short) 3, "dac_100g", StrandDomain.DATA_DAC, 100_000L, 0x18181B, 0.750f, true);
    public static final CableSpec FIBER_OM4_100G = new CableSpec(
            (short) 4, "fiber_om4_100g", StrandDomain.DATA_FIBER_MM, 100_000L, 0x06B6D4, 0.625f, false);
    public static final CableSpec FIBER_OS2_100G = new CableSpec(
            (short) 5, "fiber_os2_100g", StrandDomain.DATA_FIBER_SM, 100_000L, 0xFACC15, 0.625f, false);
    public static final CableSpec MPO_400G = new CableSpec(
            (short) 6, "mpo_400g", StrandDomain.DATA_FIBER_MPO, 400_000L, 0xD946EF, 0.875f, true);
    public static final CableSpec OSFP_800G = new CableSpec(
            (short) 7, "osfp_800g", StrandDomain.DATA_FIBER_MPO, 800_000L, 0xEC4899, 0.875f, true);
    public static final CableSpec POWER_CABLE_230V = new CableSpec(
            (short) 8, "power_cable_230v", StrandDomain.POWER_230V, 0L, 0xDC2626, 0.750f, false);
    public static final CableSpec POWER_CABLE_48V_DC = new CableSpec(
            (short) 9, "power_cable_48v_dc", StrandDomain.POWER_48V_DC, 0L, 0xD97706, 0.750f, false);

    private static final List<CableSpec> ALL_SPECS = List.of(
            CAT_6A_10G,
            CAT_7_25G,
            DAC_100G,
            FIBER_OM4_100G,
            FIBER_OS2_100G,
            MPO_400G,
            OSFP_800G,
            POWER_CABLE_230V,
            POWER_CABLE_48V_DC
    );

    public static final short MAX_PALETTE_ID = (short) ALL_SPECS.size();

    private static final CableSpec[] BY_PALETTE_ID;
    private static final Map<String, CableSpec> BY_ID;

    static {
        BY_PALETTE_ID = new CableSpec[ALL_SPECS.size() + 1];
        Map<String, CableSpec> byId = new LinkedHashMap<>(ALL_SPECS.size() * 2);
        for (CableSpec spec : ALL_SPECS) {
            int pid = spec.paletteId();
            if (pid <= 0 || pid >= BY_PALETTE_ID.length || BY_PALETTE_ID[pid] != null) {
                throw new IllegalStateException("Duplicate or out-of-range paletteId: " + pid);
            }
            BY_PALETTE_ID[pid] = spec;
            if (byId.put(spec.id(), spec) != null) {
                throw new IllegalStateException("Duplicate cable spec id: " + spec.id());
            }
        }
        BY_ID = Collections.unmodifiableMap(byId);
    }

    private CablePalette() {
    }

    /**
     * Returns the {@link CableSpec} registered under {@code paletteId}, or {@code null} for
     * {@link #EMPTY_PALETTE_ID} or any unknown ID.
     */
    public static CableSpec byPaletteId(short paletteId) {
        if (paletteId <= EMPTY_PALETTE_ID || paletteId >= BY_PALETTE_ID.length) {
            return null;
        }
        return BY_PALETTE_ID[paletteId];
    }

    /**
     * Returns the {@link CableSpec} registered under {@code id}, or {@code null} if unknown or {@code null}.
     */
    public static CableSpec byId(String id) {
        if (id == null) {
            return null;
        }
        return BY_ID.get(id);
    }

    /**
     * Returns an unmodifiable list of all 9 canonical cable specifications ordered by palette ID ({@code 1..9}).
     */
    public static List<CableSpec> allSpecs() {
        return ALL_SPECS;
    }
}
