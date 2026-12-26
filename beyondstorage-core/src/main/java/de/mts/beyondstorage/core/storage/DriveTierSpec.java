package de.mts.beyondstorage.core.storage;

import de.mts.beyondstorage.core.resource.ResourceKind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Data-driven drive specification parameterized strictly by primitive numeric fields.
 *
 * <p>Provides the canonical catalog of all 30 Beyond Storage drives matching the datapack
 * definitions 1:1 (HDD T1-T6, SATA SSD T1-T3, SAS SSD T1-T3, NVMe T1-T3 for both item and fluid).
 */
public record DriveTierSpec(
        String id,
        String mediaType,
        byte resourceKind,
        int tier,
        long capacity,
        long bandwidthPerTick,
        int idleHeatHu,
        int maxHeatHu,
        int fePerTick
) {
    public static final int CANONICAL_DRIVE_COUNT = 30;

    private static final List<DriveTierSpec> CANONICAL_CATALOG;
    private static final Map<String, DriveTierSpec> BY_ID;

    static {
        List<DriveTierSpec> list = new ArrayList<>(CANONICAL_DRIVE_COUNT);

        long[] hddItemCap = {65_536L, 262_144L, 1_048_576L, 4_194_304L, 8_388_608L, 16_777_216L};
        long[] hddFluidCap = {64_000L, 256_000L, 1_024_000L, 4_096_000L, 8_192_000L, 16_384_000L};
        long[] hddBw = {8L, 12L, 16L, 24L, 32L, 48L};
        int[] hddIdleHu = {1, 1, 1, 2, 2, 3};
        int[] hddMaxHu = {2, 2, 3, 4, 5, 6};
        int[] hddFe = {5, 8, 12, 18, 26, 36};
        for (int i = 0; i < 6; i++) {
            int tier = i + 1;
            list.add(new DriveTierSpec("hdd_item_t" + tier, "hdd", ResourceKind.ITEM, tier,
                    hddItemCap[i], hddBw[i], hddIdleHu[i], hddMaxHu[i], hddFe[i]));
            list.add(new DriveTierSpec("hdd_fluid_t" + tier, "hdd", ResourceKind.FLUID, tier,
                    hddFluidCap[i], hddBw[i], hddIdleHu[i], hddMaxHu[i], hddFe[i]));
        }

        long[] sataSsdItemCap = {16_384L, 131_072L, 1_048_576L};
        long[] sataSsdFluidCap = {16_000L, 128_000L, 1_024_000L};
        long[] sataSsdBw = {64L, 128L, 256L};
        int[] sataSsdIdleHu = {1, 2, 2};
        int[] sataSsdMaxHu = {2, 4, 5};
        int[] sataSsdFe = {8, 16, 30};
        for (int i = 0; i < 3; i++) {
            int tier = i + 1;
            list.add(new DriveTierSpec("sata_ssd_item_t" + tier, "sata_ssd", ResourceKind.ITEM, tier,
                    sataSsdItemCap[i], sataSsdBw[i], sataSsdIdleHu[i], sataSsdMaxHu[i], sataSsdFe[i]));
            list.add(new DriveTierSpec("sata_ssd_fluid_t" + tier, "sata_ssd", ResourceKind.FLUID, tier,
                    sataSsdFluidCap[i], sataSsdBw[i], sataSsdIdleHu[i], sataSsdMaxHu[i], sataSsdFe[i]));
        }

        long[] sasSsdItemCap = {65_536L, 524_288L, 2_097_152L};
        long[] sasSsdFluidCap = {64_000L, 512_000L, 2_048_000L};
        long[] sasSsdBw = {512L, 1_024L, 2_048L};
        int[] sasSsdIdleHu = {2, 3, 4};
        int[] sasSsdMaxHu = {4, 6, 8};
        int[] sasSsdFe = {18, 36, 70};
        for (int i = 0; i < 3; i++) {
            int tier = i + 1;
            list.add(new DriveTierSpec("sas_ssd_item_t" + tier, "sas_ssd", ResourceKind.ITEM, tier,
                    sasSsdItemCap[i], sasSsdBw[i], sasSsdIdleHu[i], sasSsdMaxHu[i], sasSsdFe[i]));
            list.add(new DriveTierSpec("sas_ssd_fluid_t" + tier, "sas_ssd", ResourceKind.FLUID, tier,
                    sasSsdFluidCap[i], sasSsdBw[i], sasSsdIdleHu[i], sasSsdMaxHu[i], sasSsdFe[i]));
        }

        long[] nvmeItemCap = {32_768L, 262_144L, 1_048_576L};
        long[] nvmeFluidCap = {32_000L, 256_000L, 1_024_000L};
        long[] nvmeBw = {4_096L, 8_192L, 16_384L};
        int[] nvmeIdleHu = {4, 5, 6};
        int[] nvmeMaxHu = {8, 11, 14};
        int[] nvmeFe = {32, 64, 128};
        for (int i = 0; i < 3; i++) {
            int tier = i + 1;
            list.add(new DriveTierSpec("nvme_item_t" + tier, "nvme", ResourceKind.ITEM, tier,
                    nvmeItemCap[i], nvmeBw[i], nvmeIdleHu[i], nvmeMaxHu[i], nvmeFe[i]));
            list.add(new DriveTierSpec("nvme_fluid_t" + tier, "nvme", ResourceKind.FLUID, tier,
                    nvmeFluidCap[i], nvmeBw[i], nvmeIdleHu[i], nvmeMaxHu[i], nvmeFe[i]));
        }

        Map<String, DriveTierSpec> map = new LinkedHashMap<>(list.size() * 2);
        for (DriveTierSpec spec : list) {
            if (map.put(spec.id(), spec) != null) {
                throw new IllegalStateException("Duplicate canonical drive spec id: " + spec.id());
            }
        }
        CANONICAL_CATALOG = Collections.unmodifiableList(list);
        BY_ID = Collections.unmodifiableMap(map);
    }

    public DriveTierSpec {
        Objects.requireNonNull(id, "id");
        if (id.isBlank()) {
            throw new IllegalArgumentException("id must not be blank");
        }
        Objects.requireNonNull(mediaType, "mediaType");
        if (mediaType.isBlank()) {
            throw new IllegalArgumentException("mediaType must not be blank");
        }
        if (!ResourceKind.isValid(resourceKind)) {
            throw new IllegalArgumentException("resourceKind must not be 0");
        }
        if (tier < 1) {
            throw new IllegalArgumentException("tier must be >= 1: " + tier);
        }
        if (capacity < 0L) {
            throw new IllegalArgumentException("capacity must be >= 0: " + capacity);
        }
        if (bandwidthPerTick < 0L) {
            throw new IllegalArgumentException("bandwidthPerTick must be >= 0: " + bandwidthPerTick);
        }
        if (idleHeatHu < 0) {
            throw new IllegalArgumentException("idleHeatHu must be >= 0: " + idleHeatHu);
        }
        if (maxHeatHu < idleHeatHu) {
            throw new IllegalArgumentException(
                    "maxHeatHu (" + maxHeatHu + ") must be >= idleHeatHu (" + idleHeatHu + ")");
        }
        if (fePerTick < 0) {
            throw new IllegalArgumentException("fePerTick must be >= 0: " + fePerTick);
        }
    }

    /**
     * Returns the immutable catalog of all 30 canonical drive specifications.
     */
    public static List<DriveTierSpec> canonicalCatalog() {
        return CANONICAL_CATALOG;
    }

    /**
     * Looks up a canonical drive specification by its string ID.
     */
    public static Optional<DriveTierSpec> findById(String id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(BY_ID.get(id));
    }

    /**
     * Returns the canonical drive specification for {@code id}, throwing if unknown.
     */
    public static DriveTierSpec requireById(String id) {
        DriveTierSpec spec = (id == null) ? null : BY_ID.get(id);
        if (spec == null) {
            throw new IllegalArgumentException("Unknown canonical drive spec id: " + id);
        }
        return spec;
    }

    /**
     * Linearly interpolates heat in HU between {@link #idleHeatHu()} and {@link #maxHeatHu()}
     * for the given activity or fill ratio, strictly clamped to {@code [idleHeatHu, maxHeatHu]}.
     */
    public int computeDynamicHeatHu(double activityOrFillRatio) {
        if (Double.isNaN(activityOrFillRatio) || activityOrFillRatio <= 0.0 || maxHeatHu <= idleHeatHu) {
            return idleHeatHu;
        }
        if (activityOrFillRatio >= 1.0) {
            return maxHeatHu;
        }
        int interpolated = idleHeatHu + (int) Math.round((maxHeatHu - idleHeatHu) * activityOrFillRatio);
        return Math.clamp(interpolated, idleHeatHu, maxHeatHu);
    }
}
