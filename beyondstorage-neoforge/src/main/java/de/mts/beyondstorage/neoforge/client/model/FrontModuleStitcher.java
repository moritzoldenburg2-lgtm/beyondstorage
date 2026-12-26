package de.mts.beyondstorage.neoforge.client.model;

import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure, headless-testable front-module run stitcher for storage cluster faces ({@code 1U..4U}).
 *
 * <p>Contiguous vertical runs of {@code beyondstorage:front_fan} (rows ordered bottom-to-top,
 * {@code 0..heightU - 1}) are merged into a single multi-U fan strip ({@link FrontStripKind#FAN_1U}
 * through {@link FrontStripKind#FAN_4U}); all other module kinds emit 1U strips.
 */
public final class FrontModuleStitcher {
    private static final String MOD_ID = "beyondstorage";
    private static final int MIN_HEIGHT_U = 1;
    private static final int MAX_HEIGHT_U = 4;

    public static final byte RAW_BLANK = 0;
    public static final byte RAW_FAN = 1;
    public static final byte RAW_BAY_LFF = 2;
    public static final byte RAW_BAY_SFF = 3;
    public static final byte RAW_BAY_NVME = 4;

    public enum FrontStripKind {
        BLANK,
        BAY_LFF,
        BAY_SFF,
        BAY_NVME,
        FAN_1U,
        FAN_2U,
        FAN_3U,
        FAN_4U
    }

    public record FrontStrip(int startRow, int spanRows, FrontStripKind kind) {
    }

    private FrontModuleStitcher() {
    }

    /**
     * Encodes a front-module item identifier into its compact raw byte kind.
     *
     * <p>{@code null}, {@code minecraft:air}, {@code beyondstorage:empty},
     * {@code beyondstorage:front_blank}, and unknown identifiers map to {@link #RAW_BLANK}.
     */
    public static byte encodeModuleId(@Nullable Identifier id) {
        if (id == null || !MOD_ID.equals(id.getNamespace())) {
            return RAW_BLANK;
        }
        return switch (id.getPath()) {
            case "front_fan" -> RAW_FAN;
            case "front_bay_lff" -> RAW_BAY_LFF;
            case "front_bay_sff" -> RAW_BAY_SFF;
            case "front_bay_nvme" -> RAW_BAY_NVME;
            default -> RAW_BLANK;
        };
    }

    /**
     * Encodes {@code frontModules} for rows {@code 0..clampedHeight - 1} (bottom to top), clamping
     * {@code heightU} to {@code 1..4} and filling missing slots with {@link #RAW_BLANK}.
     */
    public static List<Byte> encodeRawKinds(int heightU, @Nullable List<Identifier> frontModules) {
        int clampedHeight = Math.clamp(heightU, MIN_HEIGHT_U, MAX_HEIGHT_U);
        List<Byte> encoded = new ArrayList<>(clampedHeight);
        for (int row = 0; row < clampedHeight; row++) {
            Identifier id = (frontModules != null && row < frontModules.size()) ? frontModules.get(row) : null;
            encoded.add(encodeModuleId(id));
        }
        return List.copyOf(encoded);
    }

    /**
     * Stitches front-module identifiers (bottom to top) into renderable vertical strips.
     */
    public static List<FrontStrip> stitch(int heightU, @Nullable List<Identifier> frontModules) {
        return stitchEncoded(heightU, encodeRawKinds(heightU, frontModules));
    }

    /**
     * Stitches compact raw module-kind bytes from a {@link List} into renderable vertical strips.
     */
    public static List<FrontStrip> stitchEncoded(int heightU, @Nullable List<Byte> rawKinds) {
        int clampedHeight = Math.clamp(heightU, MIN_HEIGHT_U, MAX_HEIGHT_U);
        byte[] buffer = new byte[clampedHeight];
        if (rawKinds != null) {
            int limit = Math.min(clampedHeight, rawKinds.size());
            for (int row = 0; row < limit; row++) {
                Byte value = rawKinds.get(row);
                buffer[row] = value != null ? value : RAW_BLANK;
            }
        }
        return stitchEncoded(clampedHeight, buffer);
    }

    /**
     * Stitches compact raw module-kind bytes from a primitive array into renderable vertical strips.
     */
    public static List<FrontStrip> stitchEncoded(int heightU, byte @Nullable [] rawKinds) {
        int clampedHeight = Math.clamp(heightU, MIN_HEIGHT_U, MAX_HEIGHT_U);
        List<FrontStrip> strips = new ArrayList<>(clampedHeight);
        int row = 0;
        while (row < clampedHeight) {
            byte raw = rawAt(rawKinds, row);
            if (raw == RAW_FAN) {
                int start = row;
                while (row < clampedHeight && rawAt(rawKinds, row) == RAW_FAN) {
                    row++;
                }
                int span = row - start;
                strips.add(new FrontStrip(start, span, fanKindForSpan(span)));
            } else {
                strips.add(new FrontStrip(row, 1, nonFanKind(raw)));
                row++;
            }
        }
        return List.copyOf(strips);
    }

    private static byte rawAt(byte @Nullable [] rawKinds, int index) {
        return (rawKinds != null && index < rawKinds.length) ? rawKinds[index] : RAW_BLANK;
    }

    private static FrontStripKind fanKindForSpan(int span) {
        return switch (span) {
            case 2 -> FrontStripKind.FAN_2U;
            case 3 -> FrontStripKind.FAN_3U;
            case 4 -> FrontStripKind.FAN_4U;
            default -> FrontStripKind.FAN_1U;
        };
    }

    private static FrontStripKind nonFanKind(byte raw) {
        return switch (raw) {
            case RAW_BAY_LFF -> FrontStripKind.BAY_LFF;
            case RAW_BAY_SFF -> FrontStripKind.BAY_SFF;
            case RAW_BAY_NVME -> FrontStripKind.BAY_NVME;
            default -> FrontStripKind.BLANK;
        };
    }
}
