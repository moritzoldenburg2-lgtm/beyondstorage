package de.mts.beyondstorage.neoforge.blockentity;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.mts.beyondstorage.neoforge.block.TopLoaderGeometry;
import de.mts.beyondstorage.neoforge.hardware.BezelCatalog;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.model.data.ModelProperty;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Compact immutable visual snapshot passed via {@link ModelProperty} to the dynamic
 * {@code toploader_drawer} chunk model and synchronized to nearby clients.
 *
 * <p>Uses immutable {@link List}{@code <Byte>} fields so structural {@code equals}/{@code hashCode}
 * work out of the box for chunk model caching.
 */
public record TopLoaderRenderState(
        int baseU,
        boolean powered,
        boolean animating,
        List<Byte> frontModuleKinds,
        int activePortCount,
        List<Byte> bayDriveKind,
        List<Byte> bayTier,
        byte bezelKind
) {
    public static final ModelProperty<TopLoaderRenderState> PROPERTY = new ModelProperty<>();

    public static final int FRONT_SLOT_COUNT = 4;
    public static final int BAY_COUNT = TopLoaderGeometry.BAY_COUNT;

    public static final byte DRIVE_EMPTY = 0;
    public static final byte DRIVE_HDD_ITEM = 1;
    public static final byte DRIVE_HDD_FLUID = 2;
    public static final byte DRIVE_SATA_ITEM = 3;
    public static final byte DRIVE_SATA_FLUID = 4;
    public static final byte DRIVE_SAS_ITEM = 5;
    public static final byte DRIVE_SAS_FLUID = 6;

    private static final List<Byte> EMPTY_FRONT_KINDS =
            Collections.nCopies(FRONT_SLOT_COUNT, (byte) 0);
    private static final List<Byte> EMPTY_BAYS =
            Collections.nCopies(BAY_COUNT, (byte) 0);

    public static final TopLoaderRenderState EMPTY = new TopLoaderRenderState(
            0, false, false, EMPTY_FRONT_KINDS, 0, EMPTY_BAYS, EMPTY_BAYS, BezelCatalog.NONE
    );

    public static final Codec<TopLoaderRenderState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.intRange(TopLoaderGeometry.MIN_BASE_U, TopLoaderGeometry.MAX_BASE_U)
                    .optionalFieldOf("base_u", 0).forGetter(TopLoaderRenderState::baseU),
            Codec.BOOL.optionalFieldOf("powered", false).forGetter(TopLoaderRenderState::powered),
            Codec.BOOL.optionalFieldOf("animating", false).forGetter(TopLoaderRenderState::animating),
            Codec.BYTE.listOf(0, FRONT_SLOT_COUNT)
                    .optionalFieldOf("front_kinds", List.of()).forGetter(TopLoaderRenderState::frontModuleKinds),
            Codec.intRange(0, BAY_COUNT)
                    .optionalFieldOf("active_ports", 0).forGetter(TopLoaderRenderState::activePortCount),
            Codec.BYTE.listOf(0, BAY_COUNT)
                    .optionalFieldOf("bay_kinds", List.of()).forGetter(TopLoaderRenderState::bayDriveKind),
            Codec.BYTE.listOf(0, BAY_COUNT)
                    .optionalFieldOf("bay_tiers", List.of()).forGetter(TopLoaderRenderState::bayTier),
            Codec.BYTE.optionalFieldOf("bezel", BezelCatalog.NONE).forGetter(TopLoaderRenderState::bezelKind)
    ).apply(instance, TopLoaderRenderState::new));

    public TopLoaderRenderState(
            int baseU,
            boolean powered,
            boolean animating,
            List<Byte> frontModuleKinds,
            int activePortCount,
            List<Byte> bayDriveKind,
            List<Byte> bayTier
    ) {
        this(baseU, powered, animating, frontModuleKinds, activePortCount, bayDriveKind, bayTier, BezelCatalog.NONE);
    }

    public TopLoaderRenderState {
        baseU = Math.clamp(baseU, TopLoaderGeometry.MIN_BASE_U, TopLoaderGeometry.MAX_BASE_U);
        activePortCount = Math.clamp(activePortCount, 0, BAY_COUNT);
        frontModuleKinds = normalizeBytes(frontModuleKinds, FRONT_SLOT_COUNT);
        bayDriveKind = normalizeBytes(bayDriveKind, BAY_COUNT);
        bayTier = normalizeBytes(bayTier, BAY_COUNT);
        if (bezelKind < BezelCatalog.NONE || bezelKind > BezelCatalog.MAX_KIND) {
            bezelKind = BezelCatalog.NONE;
        }
    }

    public TopLoaderRenderState withAnimating(boolean nextAnimating) {
        if (this.animating == nextAnimating) {
            return this;
        }
        return new TopLoaderRenderState(
                this.baseU,
                this.powered,
                nextAnimating,
                this.frontModuleKinds,
                this.activePortCount,
                this.bayDriveKind,
                this.bayTier,
                this.bezelKind
        );
    }

    public byte driveKindAt(int slotIndex) {
        if (slotIndex < 0 || slotIndex >= BAY_COUNT) {
            return DRIVE_EMPTY;
        }
        return this.bayDriveKind.get(slotIndex);
    }

    public byte tierAt(int slotIndex) {
        if (slotIndex < 0 || slotIndex >= BAY_COUNT) {
            return 0;
        }
        return this.bayTier.get(slotIndex);
    }

    public boolean isBayAddressed(int slotIndex) {
        return slotIndex >= 0 && slotIndex < this.activePortCount;
    }

    /**
     * Maps a drive item identifier to its compact top-loader visual kind ({@code 0..6}).
     * NVMe and unknown items map to {@link #DRIVE_EMPTY}.
     */
    public static byte encodeDriveKind(@Nullable Identifier driveItemId) {
        if (driveItemId == null) {
            return DRIVE_EMPTY;
        }
        String path = driveItemId.getPath();
        if (path.startsWith("hdd_item_t")) {
            return DRIVE_HDD_ITEM;
        }
        if (path.startsWith("hdd_fluid_t")) {
            return DRIVE_HDD_FLUID;
        }
        if (path.startsWith("sata_ssd_item_t")) {
            return DRIVE_SATA_ITEM;
        }
        if (path.startsWith("sata_ssd_fluid_t")) {
            return DRIVE_SATA_FLUID;
        }
        if (path.startsWith("sas_ssd_item_t")) {
            return DRIVE_SAS_ITEM;
        }
        if (path.startsWith("sas_ssd_fluid_t")) {
            return DRIVE_SAS_FLUID;
        }
        return DRIVE_EMPTY;
    }

    /**
     * Extracts the numeric tier ({@code 1..6}) from a drive item identifier, or {@code 0}.
     */
    public static byte encodeDriveTier(@Nullable Identifier driveItemId) {
        if (driveItemId == null) {
            return 0;
        }
        String path = driveItemId.getPath();
        int idx = path.lastIndexOf("_t");
        if (idx < 0 || idx + 2 >= path.length() || idx + 3 != path.length()) {
            return 0;
        }
        char digit = path.charAt(idx + 2);
        if (digit >= '1' && digit <= '6') {
            return (byte) (digit - '0');
        }
        return 0;
    }

    private static List<Byte> normalizeBytes(@Nullable List<Byte> input, int exactLength) {
        if (input == null || input.isEmpty()) {
            return (exactLength == FRONT_SLOT_COUNT) ? EMPTY_FRONT_KINDS : EMPTY_BAYS;
        }
        if (input.size() == exactLength) {
            boolean allNonNull = true;
            for (int i = 0; i < exactLength; i++) {
                if (input.get(i) == null) {
                    allNonNull = false;
                    break;
                }
            }
            if (allNonNull) {
                return List.copyOf(input);
            }
        }
        List<Byte> normalized = new ArrayList<>(exactLength);
        for (int i = 0; i < exactLength; i++) {
            Byte v = (i < input.size()) ? input.get(i) : null;
            normalized.add(v != null ? v : (byte) 0);
        }
        return List.copyOf(normalized);
    }
}
