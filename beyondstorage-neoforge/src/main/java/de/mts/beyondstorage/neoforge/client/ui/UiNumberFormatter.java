package de.mts.beyondstorage.neoforge.client.ui;

import java.util.Locale;

/**
 * Pure Java compact number and duration formatter for UI telemetry.
 *
 * <p>Call exclusively when applying incoming payload deltas — never inside per-frame render paths.
 */
public final class UiNumberFormatter {
    private static final long THOUSAND = 1_000L;
    private static final long MILLION = 1_000_000L;
    private static final long BILLION = 1_000_000_000L;
    private static final long TRILLION = 1_000_000_000_000L;
    private static final int TICKS_PER_SECOND = 20;

    private UiNumberFormatter() {
    }

    /**
     * Formats an integer count using compact SI suffixes ({@code 14.2K}, {@code 4.8M}, {@code 16.0B}).
     */
    public static String formatCompact(long value) {
        if (value == Long.MIN_VALUE) {
            return "-9.2E";
        }
        String sign = value < 0L ? "-" : "";
        long abs = Math.abs(value);
        if (abs < THOUSAND) {
            return sign + abs;
        }
        if (abs < 999_950L) {
            return sign + String.format(Locale.ROOT, "%.1fK", abs / 1_000.0);
        }
        if (abs < 999_950_000L) {
            return sign + String.format(Locale.ROOT, "%.1fM", abs / 1_000_000.0);
        }
        if (abs < 999_950_000_000L) {
            return sign + String.format(Locale.ROOT, "%.1fB", abs / 1_000_000_000.0);
        }
        return sign + String.format(Locale.ROOT, "%.1fT", abs / 1_000_000_000_000.0);
    }

    /**
     * Formats a fluid amount in millibuckets as {@code mB} or buckets ({@code 16.0 B}, {@code 4.1K B}).
     */
    public static String formatBucketsFromMb(long mb) {
        if (mb < 0L) {
            return "-" + formatBucketsFromMb(mb == Long.MIN_VALUE ? Long.MAX_VALUE : -mb);
        }
        if (mb < THOUSAND) {
            return mb + " mB";
        }
        if (mb < MILLION) {
            return String.format(Locale.ROOT, "%.1f B", mb / 1_000.0);
        }
        return formatCompact(mb / THOUSAND) + " B";
    }

    /**
     * Formats a single Forge Energy value with automatic SI scaling ({@code FE}, {@code kFE}, {@code MFE}, {@code GFE}).
     */
    public static String formatFe(long fe) {
        if (fe < 0L) {
            return "-" + formatFe(fe == Long.MIN_VALUE ? Long.MAX_VALUE : -fe);
        }
        if (fe < THOUSAND) {
            return fe + " FE";
        }
        if (fe < MILLION) {
            return String.format(Locale.ROOT, "%.1f kFE", fe / 1_000.0);
        }
        if (fe < BILLION) {
            return String.format(Locale.ROOT, "%.1f MFE", fe / 1_000_000.0);
        }
        return String.format(Locale.ROOT, "%.1f GFE", fe / 1_000_000_000.0);
    }

    /**
     * Formats a stored/capacity FE pair using a shared unit (e.g. {@code "5.0 / 16.0 MFE"}).
     */
    public static String formatFePair(long storedFe, long capacityFe) {
        long ref = Math.max(Math.abs(storedFe), Math.abs(capacityFe));
        if (ref < THOUSAND) {
            return storedFe + " / " + capacityFe + " FE";
        }
        if (ref < MILLION) {
            return String.format(Locale.ROOT, "%.1f / %.1f kFE", storedFe / 1_000.0, capacityFe / 1_000.0);
        }
        if (ref < BILLION) {
            return String.format(Locale.ROOT, "%.1f / %.1f MFE", storedFe / 1_000_000.0, capacityFe / 1_000_000.0);
        }
        return String.format(Locale.ROOT, "%.1f / %.1f GFE", storedFe / 1_000_000_000.0, capacityFe / 1_000_000_000.0);
    }

    /**
     * Ultra-compact FE pair for narrow 16U module rows (e.g. {@code "5.0/16M FE"}).
     */
    public static String formatFeShortPair(long storedFe, long capacityFe) {
        long ref = Math.max(Math.abs(storedFe), Math.abs(capacityFe));
        if (ref < THOUSAND) {
            return storedFe + "/" + capacityFe + " FE";
        }
        double divisor;
        String suffix;
        if (ref < MILLION) {
            divisor = 1_000.0;
            suffix = "k";
        } else if (ref < BILLION) {
            divisor = 1_000_000.0;
            suffix = "M";
        } else {
            divisor = 1_000_000_000.0;
            suffix = "G";
        }
        long divLong = (long) divisor;
        String capStr = (capacityFe % divLong == 0L)
                ? Long.toString(capacityFe / divLong)
                : String.format(Locale.ROOT, "%.1f", capacityFe / divisor);
        return String.format(Locale.ROOT, "%.1f/%s%s FE", storedFe / divisor, capStr, suffix);
    }

    private static final long MB_PER_GB = 1_024L;
    private static final long MB_PER_TB = 1_048_576L;
    private static final long MB_PER_PB = 1_073_741_824L;

    /**
     * Formats RAM in MB without a space before GB/TB/PB (compact, e.g. {@code "64GB"}, {@code "2TB"}, {@code "512 MB"}).
     */
    public static String formatRamMb(long ramMb) {
        if (ramMb < MB_PER_GB) {
            return ramMb + " MB";
        }
        if (ramMb >= MB_PER_PB) {
            if (ramMb % MB_PER_PB == 0L) {
                return (ramMb / MB_PER_PB) + "PB";
            }
            return String.format(Locale.ROOT, "%.1fPB", ramMb / (double) MB_PER_PB);
        }
        if (ramMb >= MB_PER_TB) {
            if (ramMb % MB_PER_TB == 0L) {
                return (ramMb / MB_PER_TB) + "TB";
            }
            return String.format(Locale.ROOT, "%.1fTB", ramMb / (double) MB_PER_TB);
        }
        if (ramMb % MB_PER_GB == 0L) {
            return (ramMb / MB_PER_GB) + "GB";
        }
        return String.format(Locale.ROOT, "%.1fGB", ramMb / (double) MB_PER_GB);
    }

    /**
     * Formats RAM in MB with a space before the unit (e.g. {@code "64 GB"}, {@code "116.4 TB"}, {@code "512 MB"}).
     */
    public static String formatRamMbSpaced(long ramMb) {
        if (ramMb < MB_PER_GB) {
            return ramMb + " MB";
        }
        if (ramMb >= MB_PER_PB) {
            if (ramMb % MB_PER_PB == 0L) {
                return (ramMb / MB_PER_PB) + " PB";
            }
            return String.format(Locale.ROOT, "%.1f PB", ramMb / (double) MB_PER_PB);
        }
        if (ramMb >= MB_PER_TB) {
            if (ramMb % MB_PER_TB == 0L) {
                return (ramMb / MB_PER_TB) + " TB";
            }
            return String.format(Locale.ROOT, "%.1f TB", ramMb / (double) MB_PER_TB);
        }
        if (ramMb % MB_PER_GB == 0L) {
            return (ramMb / MB_PER_GB) + " GB";
        }
        return String.format(Locale.ROOT, "%.1f GB", ramMb / (double) MB_PER_GB);
    }

    /**
     * Formats RAM in MB compactly with a space before the unit (e.g. {@code "32 GB"}, {@code "116.4 TB"}),
     * dropping decimals above 1,000 units so large pools never overflow header cards.
     */
    public static String formatRamCompact(long ramMb) {
        if (ramMb < MB_PER_GB) {
            return ramMb + " MB";
        }
        if (ramMb >= MB_PER_PB) {
            double pb = ramMb / (double) MB_PER_PB;
            if (ramMb % MB_PER_PB == 0L || pb >= 1_000.0) {
                return Math.round(pb) + " PB";
            }
            return String.format(Locale.ROOT, "%.1f PB", pb);
        }
        if (ramMb >= MB_PER_TB) {
            double tb = ramMb / (double) MB_PER_TB;
            if (ramMb % MB_PER_TB == 0L || tb >= 1_000.0) {
                return Math.round(tb) + " TB";
            }
            return String.format(Locale.ROOT, "%.1f TB", tb);
        }
        double gb = ramMb / (double) MB_PER_GB;
        if (ramMb % MB_PER_GB == 0L || gb >= 1_000.0) {
            return Math.round(gb) + " GB";
        }
        return String.format(Locale.ROOT, "%.1f GB", gb);
    }

    /**
     * Formats a {@code used / total} RAM pair compactly (e.g. {@code "32 GB / 116.4 TB"}) for header cards.
     */
    public static String formatRamPairCompact(long usedRamMb, long totalRamMb) {
        return formatRamCompact(usedRamMb) + " / " + formatRamCompact(totalRamMb);
    }

    /**
     * Formats a GPU batch multiplier consistently with {@code ×} and compact SI suffixes (e.g. {@code "×1"}, {@code "×10.0K"}).
     */
    public static String formatBatchMultiplier(long batchFactor) {
        return "×" + formatCompact(Math.max(1L, batchFactor));
    }

    /**
     * Formats a completed/cancelled crafting job's elapsed duration with sub-second tick precision
     * (e.g. {@code "50 ms (1t)"} for {@code < 20} ticks, {@code "2.4 s"} for {@code 20..1199} ticks).
     */
    public static String formatJobElapsedTicks(long ticks) {
        long clamped = Math.max(1L, ticks);
        if (clamped < TICKS_PER_SECOND) {
            long ms = clamped * 50L;
            return ms + " ms (" + clamped + "t)";
        }
        if (clamped < 60L * TICKS_PER_SECOND) {
            return String.format(Locale.ROOT, "%.1f s", clamped / (double) TICKS_PER_SECOND);
        }
        return formatDurationTicks(clamped);
    }

    /**
     * Formats a duration given in server ticks (20 ticks/s), e.g. {@code "12m 30s"}, {@code "45s"}, {@code "<1s"}, {@code "∞"}.
     */
    public static String formatDurationTicks(long ticks) {
        if (ticks < 0L || ticks == Long.MAX_VALUE) {
            return "∞";
        }
        if (ticks == 0L) {
            return "0s";
        }
        if (ticks < TICKS_PER_SECOND) {
            return "<1s";
        }
        long totalSeconds = ticks / TICKS_PER_SECOND;
        if (totalSeconds < 60L) {
            return totalSeconds + "s";
        }
        if (totalSeconds < 3_600L) {
            return (totalSeconds / 60L) + "m " + (totalSeconds % 60L) + "s";
        }
        long hours = totalSeconds / 3_600L;
        long minutes = (totalSeconds % 3_600L) / 60L;
        return hours + "h " + minutes + "m";
    }

    /**
     * Formats an integer using dot thousands separators (e.g. {@code 1200 -> "1.200"}).
     */
    public static String formatThousands(long value) {
        if (value == Long.MIN_VALUE) {
            return "-9.223.372.036.854.775.808";
        }
        boolean neg = value < 0L;
        String digits = Long.toString(Math.abs(value));
        int len = digits.length();
        if (len <= 3) {
            return neg ? "-" + digits : digits;
        }
        StringBuilder sb = new StringBuilder(len + len / 3 + 1);
        if (neg) {
            sb.append('-');
        }
        int firstGroup = len % 3;
        if (firstGroup == 0) {
            firstGroup = 3;
        }
        sb.append(digits, 0, firstGroup);
        for (int i = firstGroup; i < len; i += 3) {
            sb.append('.').append(digits, i, i + 3);
        }
        return sb.toString();
    }
}
