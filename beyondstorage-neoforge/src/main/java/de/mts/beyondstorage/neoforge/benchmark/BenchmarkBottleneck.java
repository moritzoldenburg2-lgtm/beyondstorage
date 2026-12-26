package de.mts.beyondstorage.neoforge.benchmark;

import de.mts.beyondstorage.neoforge.client.ui.UiTokens;

/**
 * Primitive status / bottleneck codes shared by {@code creative_item_pool} and
 * {@code creative_item_drain} across server logic, payloads, screen, and look-at HUD.
 */
public final class BenchmarkBottleneck {
    public static final byte IDLE = 0;
    public static final byte NOMINAL = 1;
    public static final byte SWITCH_BW_LIMITED = 2;
    public static final byte DRIVE_BW_LIMITED = 3;
    public static final byte STORAGE_FULL = 4;
    public static final byte STORAGE_EMPTY = 5;
    public static final byte RATE_CAPPED = 6;
    public static final byte NO_POWER = 7;
    public static final byte PORT_DEFICIT = 8;
    public static final byte CAPABILITY_ACTIVE = 9;
    public static final byte CACHE_SATURATED_BYPASS = 10;
    public static final byte ACL_DENIED = 11;

    private BenchmarkBottleneck() {
    }

    public static byte clamp(byte code) {
        if (code < IDLE || code > ACL_DENIED) {
            return IDLE;
        }
        return code;
    }

    public static String translationKey(byte code) {
        return switch (code) {
            case NOMINAL -> "beyondstorage.ui.benchmark.status.nominal";
            case SWITCH_BW_LIMITED -> "beyondstorage.ui.benchmark.status.switch_bw";
            case DRIVE_BW_LIMITED -> "beyondstorage.ui.benchmark.status.drive_bw";
            case STORAGE_FULL -> "beyondstorage.ui.benchmark.status.storage_full";
            case STORAGE_EMPTY -> "beyondstorage.ui.benchmark.status.storage_empty";
            case RATE_CAPPED -> "beyondstorage.ui.benchmark.status.rate_capped";
            case NO_POWER -> "beyondstorage.ui.benchmark.status.no_power";
            case PORT_DEFICIT -> "beyondstorage.ui.benchmark.status.port_deficit";
            case CAPABILITY_ACTIVE -> "beyondstorage.ui.benchmark.status.capability_active";
            case CACHE_SATURATED_BYPASS -> "beyondstorage.ui.benchmark.status.cache_saturated_bypass";
            case ACL_DENIED -> "beyondstorage.ui.benchmark.status.acl_denied";
            default -> "beyondstorage.ui.benchmark.status.idle";
        };
    }

    public static int semanticColor(byte code) {
        return switch (code) {
            case NOMINAL, CAPABILITY_ACTIVE -> UiTokens.STATUS_EMERALD;
            case SWITCH_BW_LIMITED, DRIVE_BW_LIMITED, RATE_CAPPED, CACHE_SATURATED_BYPASS -> UiTokens.STATUS_AMBER;
            case STORAGE_FULL, STORAGE_EMPTY, NO_POWER, PORT_DEFICIT, ACL_DENIED -> UiTokens.STATUS_CRIMSON;
            default -> UiTokens.TEXT_SECONDARY;
        };
    }
}
