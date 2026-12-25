package de.mts.beyondstorage.neoforge.block;

import net.minecraft.util.StringRepresentable;

/**
 * Visual indicator state property for {@code machine_gate}'s 2x2 status LED.
 */
public enum MachineGateStatus implements StringRepresentable {
    OFFLINE("offline", (byte) 0),
    ACTIVE("active", (byte) 1),
    PAUSED("paused", (byte) 2),
    NO_PORT("no_port", (byte) 3);

    private final String serializedName;
    private final byte code;

    MachineGateStatus(String serializedName, byte code) {
        this.serializedName = serializedName;
        this.code = code;
    }

    @Override
    public String getSerializedName() {
        return this.serializedName;
    }

    public byte code() {
        return this.code;
    }

    public static MachineGateStatus fromCode(byte code) {
        return switch (code) {
            case 1 -> ACTIVE;
            case 2 -> PAUSED;
            case 3 -> NO_PORT;
            default -> OFFLINE;
        };
    }
}
