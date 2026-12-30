package de.mts.beyondstorage.neoforge.client.ui.desktop;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Enterprise Dark Navy / Slate design tokens and sharp-edged drawing primitives for the BeyondOS
 * desktop client framework.
 *
 * <p>All colors are {@code 0xAARRGGBB} primitive constants with zero client/OpenGL static
 * initialization so token values remain safe to reference from headless tests.
 */
public final class BeyondDesktopTokens {
    // Surfaces
    public static final int APP_CANVAS = 0xFF0D1117;
    public static final int TITLEBAR_BG = 0xFF0B0F16;
    public static final int SIDEBAR_BG = 0xFF11161F;
    public static final int PANEL_BG = 0xFF161D27;
    public static final int ELEVATED_BG = 0xFF1C2533;
    public static final int INPUT_BG = 0xFF0F151E;
    public static final int ROW_ALT_BG = 0xFF131A24;
    public static final int ROW_HOVER_BG = 0xFF1F2A3B;
    public static final int ROW_SELECTED_BG = 0xFF1B3152;
    public static final int BACKDROP_DIM = 0x9906090F;

    // Borders and dividers
    public static final int BORDER = 0xFF283344;
    public static final int BORDER_ACTIVE = 0xFF3B82F6;
    public static final int DIVIDER = 0xFF1E2736;

    // Typography
    public static final int TEXT_PRIMARY = 0xFFE6EDF3;
    public static final int TEXT_SECONDARY = 0xFF9AA5B4;
    public static final int TEXT_MUTED = 0xFF627084;

    // Semantic statuses
    public static final int STATUS_ONLINE = 0xFF22C55E;
    public static final int STATUS_L3 = 0xFF3B82F6;
    public static final int STATUS_POE = 0xFFA855F7;
    public static final int STATUS_WARN = 0xFFEAB308;
    public static final int STATUS_ERROR = 0xFFEF4444;
    public static final int STATUS_HIGH_SPEED = 0xFF22D3EE;

    // Metrics
    public static final int BADGE_HEIGHT = 11;
    public static final int BADGE_PAD_X = 3;
    public static final int BADGE_BG_ALPHA = 0x24;

    private BeyondDesktopTokens() {
    }

    public static int withAlpha(int argb, int alpha) {
        return ((alpha & 0xFF) << 24) | (argb & 0x00FFFFFF);
    }

    public static void drawFlatPanel(
            GuiGraphicsExtractor g,
            int x,
            int y,
            int width,
            int height
    ) {
        drawFlatPanel(g, x, y, width, height, PANEL_BG, BORDER);
    }

    public static void drawFlatPanel(
            GuiGraphicsExtractor g,
            int x,
            int y,
            int width,
            int height,
            int fillColor,
            int borderColor
    ) {
        if (width <= 0 || height <= 0) {
            return;
        }
        g.fill(x, y, x + width, y + height, fillColor);
        if (borderColor != 0 && width >= 2 && height >= 2) {
            g.outline(x, y, width, height, borderColor);
        }
    }

    /**
     * Draws a crisp panel with {@code 1 px} micro-chamfered outer corners.
     */
    public static void drawChamferedBox(
            GuiGraphicsExtractor g,
            int x,
            int y,
            int width,
            int height,
            int fillColor,
            int borderColor
    ) {
        if (width <= 0 || height <= 0) {
            return;
        }
        if (width < 4 || height < 4) {
            drawFlatPanel(g, x, y, width, height, fillColor, borderColor);
            return;
        }

        // Fill body leaving 1 px corner notches cut cleanly out.
        g.fill(x + 1, y, x + width - 1, y + height, fillColor);
        g.fill(x, y + 1, x + width, y + height - 1, fillColor);

        if (borderColor == 0) {
            return;
        }

        // Straight 1 px border segments between chamfered corners.
        g.fill(x + 1, y, x + width - 1, y + 1, borderColor);
        g.fill(x + 1, y + height - 1, x + width - 1, y + height, borderColor);
        g.fill(x, y + 1, x + 1, y + height - 1, borderColor);
        g.fill(x + width - 1, y + 1, x + width, y + height - 1, borderColor);

        // 1 px diagonal chamfer border pixels.
        g.fill(x + 1, y + 1, x + 2, y + 2, borderColor);
        g.fill(x + width - 2, y + 1, x + width - 1, y + 2, borderColor);
        g.fill(x + 1, y + height - 2, x + 2, y + height - 1, borderColor);
        g.fill(x + width - 2, y + height - 2, x + width - 1, y + height - 1, borderColor);
    }

    public static int measureBadgeWidth(Font font, String text) {
        return font.width(text) + (BADGE_PAD_X * 2);
    }

    /**
     * Draws a sharp semantic status badge at {@code (x, y)} and returns its pixel width.
     * Performs zero allocations beyond what the underlying renderer batches.
     */
    public static int drawBadge(
            GuiGraphicsExtractor g,
            Font font,
            int x,
            int y,
            String text,
            int semanticColor
    ) {
        int w = measureBadgeWidth(font, text);
        g.fill(x, y, x + w, y + BADGE_HEIGHT, APP_CANVAS);
        g.fill(x, y, x + w, y + BADGE_HEIGHT, withAlpha(semanticColor, BADGE_BG_ALPHA));
        g.outline(x, y, w, BADGE_HEIGHT, semanticColor);
        g.text(font, text, x + BADGE_PAD_X, y + 2, semanticColor, false);
        return w;
    }

    /**
     * Draws a badge right-aligned to {@code rightEdgeX} and returns the next available right edge
     * ({@code x - 3}).
     */
    public static int drawBadgeRight(
            GuiGraphicsExtractor g,
            Font font,
            int rightEdgeX,
            int y,
            String text,
            int semanticColor
    ) {
        int w = measureBadgeWidth(font, text);
        int x = rightEdgeX - w;
        drawBadge(g, font, x, y, text, semanticColor);
        return x - 3;
    }

    public static void drawProgressBar(
            GuiGraphicsExtractor g,
            int x,
            int y,
            int width,
            int height,
            double ratio,
            int fillColor
    ) {
        drawProgressBar(g, x, y, width, height, ratio, fillColor, INPUT_BG, BORDER);
    }

    public static void drawProgressBar(
            GuiGraphicsExtractor g,
            int x,
            int y,
            int width,
            int height,
            double ratio,
            int fillColor,
            int trackColor,
            int borderColor
    ) {
        if (width <= 2 || height <= 2) {
            return;
        }
        g.fill(x, y, x + width, y + height, trackColor);
        if (borderColor != 0) {
            g.outline(x, y, width, height, borderColor);
        }
        int innerW = width - 2;
        double clamped = ratio;
        if (clamped < 0.0 || Double.isNaN(clamped)) {
            clamped = 0.0;
        } else if (clamped > 1.0) {
            clamped = 1.0;
        }
        int fillW = (int) Math.round(innerW * clamped);
        if (fillW > 0) {
            g.fill(x + 1, y + 1, x + 1 + fillW, y + height - 1, fillColor);
        }
    }

    public static void drawDividerH(GuiGraphicsExtractor g, int x, int y, int width, int color) {
        if (width > 0) {
            g.fill(x, y, x + width, y + 1, color);
        }
    }

    public static void drawDividerV(GuiGraphicsExtractor g, int x, int y, int height, int color) {
        if (height > 0) {
            g.fill(x, y, x + 1, y + height, color);
        }
    }
}
