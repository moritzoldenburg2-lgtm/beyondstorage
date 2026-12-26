package de.mts.beyondstorage.core.rack;

/**
 * Pure identity, sanitization, and compact rack-slot formatting helpers for server naming.
 *
 * <p>Zero Minecraft/NeoForge dependencies. Safe in headless tests and event-driven paths.</p>
 */
public final class ServerIdentity {
    public static final int MAX_CUSTOM_NAME_LENGTH = 28;

    private ServerIdentity() {
    }

    /**
     * Strips ISO control characters, trims leading/trailing whitespace, and truncates to
     * {@value #MAX_CUSTOM_NAME_LENGTH} characters. Returns {@code ""} when {@code raw} is null or blank.
     */
    public static String sanitizeCustomName(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder sb = null;
        int len = raw.length();
        for (int i = 0; i < len; i++) {
            char ch = raw.charAt(i);
            if (Character.isISOControl(ch)) {
                if (sb == null) {
                    sb = new StringBuilder(len);
                    sb.append(raw, 0, i);
                }
            } else if (sb != null) {
                sb.append(ch);
            }
        }
        String cleaned = (sb == null ? raw : sb.toString()).trim();
        if (cleaned.length() > MAX_CUSTOM_NAME_LENGTH) {
            return cleaned.substring(0, MAX_CUSTOM_NAME_LENGTH).trim();
        }
        return cleaned;
    }

    /**
     * Returns a compact deterministic secondary ID: {@code R<rackId>-U<baseU>} when mounted in a rack,
     * otherwise {@code S-01..S-99 / S-<id>} from {@code serverModuleId}.
     */
    public static String formatShortServerId(long rackId, int baseU, long serverModuleId) {
        if (rackId > 0L && baseU >= 0) {
            return "R" + rackId + "-U" + baseU;
        }
        if (serverModuleId > 0L) {
            if (serverModuleId < 10L) {
                return "S-0" + serverModuleId;
            }
            return "S-" + serverModuleId;
        }
        return "S-00";
    }

    /**
     * Returns a compact rack-slot location code ({@code R<rackId>-U<baseU>}).
     */
    public static String formatShortRackLocation(long rackId, int baseU) {
        return formatShortServerId(rackId, baseU, 0L);
    }

    /**
     * Generates a clean placeholder name from chassis height and inferred role/media token
     * (for example {@code 1U-NVMe-Server} or {@code 4U-HDD-Server}).
     */
    public static String suggestPlaceholderName(int heightU, String roleOrMediaToken) {
        int clampedH = Math.clamp(heightU <= 0 ? 1 : heightU, 1, 4);
        String token = (roleOrMediaToken == null) ? "" : sanitizeCustomName(roleOrMediaToken);
        if (token.isEmpty()) {
            return clampedH + "U-Server";
        }
        return sanitizeCustomName(clampedH + "U-" + token + "-Server");
    }
}
