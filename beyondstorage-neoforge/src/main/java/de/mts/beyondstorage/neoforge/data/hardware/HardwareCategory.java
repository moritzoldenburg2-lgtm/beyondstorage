package de.mts.beyondstorage.neoforge.data.hardware;

import net.minecraft.util.StringRepresentable;

import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Valid categories for {@code beyondstorage:hardware} datapack JSON definitions.
 */
public enum HardwareCategory implements StringRepresentable {
    CHASSIS("chassis"),
    BOARD("board"),
    BLADE("blade"),
    CPU("cpu"),
    RAM("ram"),
    GPU("gpu"),
    EXPANSION_CARD("expansion_card"),
    DRIVE("drive"),
    SWITCH("switch"),
    ROUTER("router"),
    RACK_TERMINAL("rack_terminal"),
    COOLING("cooling"),
    POWER("power"),
    TRANSCEIVER("transceiver"),
    EXTRACTOR_CORE("extractor_core"),
    FRONT_MODULE("front_module");

    private static final Map<String, HardwareCategory> BY_ID = Stream.of(values())
            .collect(Collectors.toUnmodifiableMap(HardwareCategory::getSerializedName, c -> c));

    private final String id;

    HardwareCategory(String id) {
        this.id = id;
    }

    @Override
    public String getSerializedName() {
        return this.id;
    }

    public static Optional<HardwareCategory> fromId(String id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(BY_ID.get(id));
    }
}
