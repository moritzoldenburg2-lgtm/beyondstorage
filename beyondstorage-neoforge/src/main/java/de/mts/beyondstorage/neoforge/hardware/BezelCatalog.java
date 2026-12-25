package de.mts.beyondstorage.neoforge.hardware;

import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * Pure, registry-free catalog of all 10 cosmetic server front bezels ({@code bezel_*}).
 *
 * <p>Kind indices map directly onto the {@code 256x128} {@code rack_modules} atlas and
 * {@code RackRenderState.SlotVisual#bezelKind()} without touching core or Minecraft registries.
 */
public final class BezelCatalog {
    public static final String MOD_ID = "beyondstorage";

    public static final byte NONE = 0;
    public static final byte PROLINE = 1;
    public static final byte POWEREDGE = 2;
    public static final byte THINKSYS = 3;
    public static final byte UNIFI_ALU = 4;
    public static final byte OBSIDIAN_MESH = 5;
    public static final byte SUPERMICRO = 6;
    public static final byte CISCO_UCS = 7;
    public static final byte FUJITSU_PRIMERGY = 8;
    public static final byte IBM_POWER = 9;
    public static final byte APPLE_XSERVE = 10;
    public static final byte MAX_KIND = APPLE_XSERVE;

    /**
     * Ordered bezel item paths where index corresponds to {@code kind - 1}.
     */
    public static final List<String> PATHS = List.of(
            "bezel_proline",
            "bezel_poweredge",
            "bezel_thinksys",
            "bezel_unifi_alu",
            "bezel_obsidian_mesh",
            "bezel_supermicro",
            "bezel_cisco_ucs",
            "bezel_fujitsu_primergy",
            "bezel_ibm_power",
            "bezel_apple_xserve"
    );

    private static final List<Identifier> ITEM_IDS = PATHS.stream()
            .map(path -> Identifier.fromNamespaceAndPath(MOD_ID, path))
            .toList();

    private BezelCatalog() {
    }

    public static byte kindForPath(@Nullable String path) {
        if (path == null || path.isEmpty()) {
            return NONE;
        }
        return switch (path) {
            case "bezel_proline" -> PROLINE;
            case "bezel_poweredge" -> POWEREDGE;
            case "bezel_thinksys" -> THINKSYS;
            case "bezel_unifi_alu" -> UNIFI_ALU;
            case "bezel_obsidian_mesh" -> OBSIDIAN_MESH;
            case "bezel_supermicro" -> SUPERMICRO;
            case "bezel_cisco_ucs" -> CISCO_UCS;
            case "bezel_fujitsu_primergy" -> FUJITSU_PRIMERGY;
            case "bezel_ibm_power" -> IBM_POWER;
            case "bezel_apple_xserve" -> APPLE_XSERVE;
            default -> NONE;
        };
    }

    public static byte kindForItemId(@Nullable Identifier itemId) {
        if (itemId == null || !MOD_ID.equals(itemId.getNamespace())) {
            return NONE;
        }
        return kindForPath(itemId.getPath());
    }

    public static byte kindOf(Optional<Identifier> bezelId) {
        if (bezelId == null || bezelId.isEmpty()) {
            return NONE;
        }
        return kindForItemId(bezelId.get());
    }

    public static @Nullable Identifier itemIdForKind(byte kind) {
        if (kind < PROLINE || kind > MAX_KIND) {
            return null;
        }
        return ITEM_IDS.get(kind - 1);
    }

    public static boolean isBezelItemId(@Nullable Identifier itemId) {
        return kindForItemId(itemId) != NONE;
    }

    public static String pathForKind(byte kind) {
        if (kind < PROLINE || kind > MAX_KIND) {
            return "none";
        }
        return PATHS.get(kind - 1);
    }
}
