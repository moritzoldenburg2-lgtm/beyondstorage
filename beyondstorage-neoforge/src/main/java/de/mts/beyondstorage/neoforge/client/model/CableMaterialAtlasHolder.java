package de.mts.beyondstorage.neoforge.client.model;

import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * Shared client-side holder for baked {@code cable_tray} and per-{@code paletteId}
 * {@code block/cable_<id>} sprites stitched during blockstate model baking in MC 26.1.2.
 */
public final class CableMaterialAtlasHolder {
    public static final Material TRAY_MATERIAL =
            new Material(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "block/cable_tray"));

    public static final Material[] CABLE_MATERIALS = new Material[CablePalette.MAX_PALETTE_ID + 1];

    static {
        for (CableSpec spec : CablePalette.allSpecs()) {
            CABLE_MATERIALS[spec.paletteId()] =
                    new Material(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "block/cable_" + spec.id()));
        }
    }

    private static volatile Material.@Nullable Baked bakedTrayMat;
    private static volatile Material.@Nullable Baked @Nullable [] bakedCableMats;

    private CableMaterialAtlasHolder() {
    }

    public static void publish(Material.Baked trayMat, Material.Baked[] cableMats) {
        bakedTrayMat = trayMat;
        bakedCableMats = cableMats;
    }

    public static Material.@Nullable Baked getBakedTrayMaterial() {
        return bakedTrayMat;
    }

    public static Material.@Nullable Baked @Nullable [] getBakedCableMaterials() {
        return bakedCableMats;
    }

    public static Material.@Nullable Baked getBakedCableMaterial(short paletteId) {
        Material.@Nullable Baked[] arr = bakedCableMats;
        if (arr == null || paletteId <= 0 || paletteId >= arr.length) {
            return null;
        }
        return arr[paletteId];
    }
}
