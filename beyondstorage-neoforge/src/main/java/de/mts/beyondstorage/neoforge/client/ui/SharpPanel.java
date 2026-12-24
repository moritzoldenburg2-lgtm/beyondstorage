package de.mts.beyondstorage.neoforge.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Industrial sharp-edged panel primitive ({@code 0 px} corner radius, {@code 1 px} border line,
 * optional {@code 1 px} chamfered outer corner cut).
 */
public final class SharpPanel {
    private SharpPanel() {
    }

    public static void draw(
            GuiGraphicsExtractor g,
            int x,
            int y,
            int width,
            int height,
            int fillColor,
            int borderColor,
            boolean chamferedOuter
    ) {
        if (width <= 0 || height <= 0) {
            return;
        }
        if (!chamferedOuter || width < 4 || height < 4) {
            g.fill(x, y, x + width, y + height, fillColor);
            g.outline(x, y, width, height, borderColor);
            return;
        }

        // Fill body leaving 1 px corner notches cut cleanly out.
        g.fill(x + 1, y, x + width - 1, y + height, fillColor);
        g.fill(x, y + 1, x + width, y + height - 1, fillColor);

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

    public static void drawPanel(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        draw(g, x, y, width, height, UiTokens.PANEL_SURFACE, UiTokens.BORDER_LINE, false);
    }

    public static void drawDeepWindow(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        draw(g, x, y, width, height, UiTokens.BG_DEEP, UiTokens.BORDER_LINE, true);
    }

    public static void drawSlotFrame(GuiGraphicsExtractor g, int slotIconX, int slotIconY) {
        int sx = slotIconX - 1;
        int sy = slotIconY - 1;
        g.fill(sx, sy, sx + 18, sy + 18, UiTokens.SLOT_SURFACE);
        g.outline(sx, sy, 18, 18, UiTokens.BORDER_LINE);
    }
}
