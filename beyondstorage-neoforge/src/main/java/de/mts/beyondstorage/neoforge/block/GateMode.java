package de.mts.beyondstorage.neoforge.block;

/**
 * Operating modes for {@code machine_gate} network peripherals.
 */
public final class GateMode {
    public static final byte IMPORTER = 0;
    public static final byte EXPORTER = 1;
    public static final byte CRAFTING_PROVIDER = 2;
    public static final byte SUBNET_UPLINK = 3;

    private GateMode() {
    }

    public static byte clamp(byte mode) {
        return (mode >= IMPORTER && mode <= SUBNET_UPLINK) ? mode : IMPORTER;
    }

    public static String nameKey(byte mode) {
        return switch (mode) {
            case IMPORTER -> "beyondstorage.ui.gate.mode_importer";
            case EXPORTER -> "beyondstorage.ui.gate.mode_exporter";
            case CRAFTING_PROVIDER -> "beyondstorage.ui.gate.mode_crafting";
            case SUBNET_UPLINK -> "beyondstorage.ui.gate.mode_subnet";
            default -> "beyondstorage.ui.gate.mode_importer";
        };
    }

    public static String shortLabel(byte mode) {
        return switch (mode) {
            case IMPORTER -> "IMPORT";
            case EXPORTER -> "EXPORT";
            case CRAFTING_PROVIDER -> "CRAFT";
            case SUBNET_UPLINK -> "SUBNET";
            default -> "IMPORT";
        };
    }
}
