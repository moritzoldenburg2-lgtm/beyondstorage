package de.mts.beyondstorage.neoforge.cabling;

import net.minecraft.util.StringRepresentable;

/**
 * Visual finish presets for cable tray metalwork, grommets, and threaded ceiling hanger rods.
 */
public enum TrayVisualTheme implements StringRepresentable {
    INDUSTRIAL_GALVANIZED(
            "industrial_galvanized",
            0x9CA3AF,
            0x6B7280,
            0x8A939E,
            0x27272A,
            0xA1A1AA
    ),
    DATACENTER_ANTHRACITE(
            "datacenter_anthracite",
            0x334155,
            0x1E293B,
            0x475569,
            0x111827,
            0x64748B
    ),
    FIBER_RACEWAY_YELLOW(
            "fiber_raceway_yellow",
            0xEAB308,
            0xCA8A04,
            0xFACC15,
            0x1C1917,
            0x71717A
    );

    private static final TrayVisualTheme[] VALUES = values();

    private final String serializedName;
    private final int frameRgb;
    private final int railRgb;
    private final int rungRgb;
    private final int grommetRgb;
    private final int rodRgb;

    TrayVisualTheme(
            String serializedName,
            int frameRgb,
            int railRgb,
            int rungRgb,
            int grommetRgb,
            int rodRgb
    ) {
        this.serializedName = serializedName;
        this.frameRgb = frameRgb & 0xFFFFFF;
        this.railRgb = railRgb & 0xFFFFFF;
        this.rungRgb = rungRgb & 0xFFFFFF;
        this.grommetRgb = grommetRgb & 0xFFFFFF;
        this.rodRgb = rodRgb & 0xFFFFFF;
    }

    @Override
    public String getSerializedName() {
        return this.serializedName;
    }

    public int frameRgb() {
        return this.frameRgb;
    }

    public int railRgb() {
        return this.railRgb;
    }

    public int rungRgb() {
        return this.rungRgb;
    }

    public int grommetRgb() {
        return this.grommetRgb;
    }

    public int rodRgb() {
        return this.rodRgb;
    }

    public TrayVisualTheme next() {
        return VALUES[(ordinal() + 1) % VALUES.length];
    }

    public static TrayVisualTheme byOrdinal(int ordinal) {
        if (ordinal < 0 || ordinal >= VALUES.length) {
            return INDUSTRIAL_GALVANIZED;
        }
        return VALUES[ordinal];
    }
}
