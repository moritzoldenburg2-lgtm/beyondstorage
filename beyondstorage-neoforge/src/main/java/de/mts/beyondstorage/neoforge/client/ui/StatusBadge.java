package de.mts.beyondstorage.neoforge.client.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Compact sharp-edged status badge with {@code 1 px} semantic border and tinted interior.
 */
public final class StatusBadge {
    public static final int HEIGHT = 11;

    private StatusBadge() {
    }

    public static int measureWidth(Font font, String text) {
        return font.width(text) + 6;
    }

    /**
     * Draws a badge at {@code (x, y)} and returns its pixel width.
     */
    public static int draw(GuiGraphicsExtractor g, Font font, int x, int y, String text, int semanticColor) {
        int w = measureWidth(font, text);
        g.fill(x, y, x + w, y + HEIGHT, UiTokens.BG_DEEP);
        g.fill(x, y, x + w, y + HEIGHT, UiTokens.withAlpha(semanticColor, 0x22));
        g.outline(x, y, w, HEIGHT, semanticColor);
        g.text(font, text, x + 3, y + 2, semanticColor, false);
        return w;
    }

    /**
     * Draws a badge aligned to {@code rightEdgeX} and returns the next available right edge ({@code x - 3}).
     */
    public static int drawRight(GuiGraphicsExtractor g, Font font, int rightEdgeX, int y, String text, int semanticColor) {
        int w = measureWidth(font, text);
        int x = rightEdgeX - w;
        draw(g, font, x, y, text, semanticColor);
        return x - 3;
    }
}
