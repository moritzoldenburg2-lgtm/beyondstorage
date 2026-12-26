package de.mts.beyondstorage.neoforge.client.ui;

/**
 * Global industrial UI design tokens shared by all Beyond Storage screens.
 *
 * <p>All colors are {@code 0xAARRGGBB} primitives with zero client/OpenGL static initialization
 * so this class is safe to reference from headless tests and server-side payload builders.
 */
public final class UiTokens {
    public static final int BG_DEEP = 0xFF0F1115;
    public static final int PANEL_SURFACE = 0xFF171B22;
    public static final int SLOT_SURFACE = 0xFF1E242E;
    public static final int SLOT_SURFACE_HOVER = 0xFF242C38;
    public static final int BORDER_LINE = 0xFF2D3645;
    public static final int GRID_LINE_SUBTLE = 0xFF1F2631;
    public static final int TEXT_PRIMARY = 0xFFE6ECF5;
    public static final int TEXT_SECONDARY = 0xFF8B98AB;
    public static final int ACCENT_CYAN = 0xFF22D3EE;
    public static final int STATUS_EMERALD = 0xFF10B981;
    public static final int STATUS_AMBER = 0xFFF59E0B;
    public static final int STATUS_CRIMSON = 0xFFEF4444;
    public static final int CREATIVE_VIOLET = 0xFFA855F7;
    public static final int CREATIVE_ROSE = 0xFFF43F5E;
    public static final int LED_OFF = 0xFF1A1E26;

    public static final int HOVER_VALID_FILL = 0x5510B981;
    public static final int HOVER_INVALID_FILL = 0x55EF4444;
    public static final int MODAL_BACKDROP = 0xCC090B0E;
    public static final int SLOT_HOVER_HIGHLIGHT = 0x3322D3EE;
    public static final int MODULE_SELECTED_FILL = 0xFF1F2733;

    public static final int HEADER_HEIGHT = 20;

    public static final byte STATUS_CODE_OFF = 0;
    public static final byte STATUS_CODE_CYAN = 1;
    public static final byte STATUS_CODE_EMERALD = 2;
    public static final byte STATUS_CODE_AMBER = 3;
    public static final byte STATUS_CODE_CRIMSON = 4;
    public static final byte STATUS_CODE_VIOLET = 5;

    private UiTokens() {
    }

    public static int colorForStatus(byte statusCode) {
        return switch (statusCode) {
            case STATUS_CODE_CYAN -> ACCENT_CYAN;
            case STATUS_CODE_EMERALD -> STATUS_EMERALD;
            case STATUS_CODE_AMBER -> STATUS_AMBER;
            case STATUS_CODE_CRIMSON -> STATUS_CRIMSON;
            case STATUS_CODE_VIOLET -> CREATIVE_VIOLET;
            default -> LED_OFF;
        };
    }

    public static int withAlpha(int argb, int alpha) {
        return ((alpha & 0xFF) << 24) | (argb & 0x00FFFFFF);
    }
}
