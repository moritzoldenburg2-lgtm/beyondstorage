package de.mts.beyondstorage.neoforge.client.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Horizontal industrial progress bar with optional 3-point thermal reference markers.
 */
public final class TelemetryBar {
    private TelemetryBar() {
    }

    public static void drawSimple(GuiGraphicsExtractor g, int x, int y, int width, int height, double ratio, int fillColor) {
        if (width <= 2 || height <= 2) {
            return;
        }
        g.fill(x, y, x + width, y + height, UiTokens.SLOT_SURFACE);
        g.outline(x, y, width, height, UiTokens.BORDER_LINE);
        int innerW = width - 2;
        double clamped = Math.max(0.0, Math.min(1.0, ratio));
        int fillW = (int) Math.round(innerW * clamped);
        if (fillW > 0) {
            g.fill(x + 1, y + 1, x + 1 + fillW, y + height - 1, fillColor);
        }
    }

    /**
     * Renders the 3-point HU thermal bar:
     * <ul>
     *     <li>Filled bar: current load ({@code currentHeatHu})</li>
     *     <li>Thin solid vertical line: minimum idle demand ({@code idleHeatHu})</li>
     *     <li>Dashed vertical line: maximum full-load demand ({@code maxHeatHu})</li>
     *     <li>Emerald limit marker: {@code totalCoolingHu} when exceeded by max/current heat</li>
     * </ul>
     */
    public static void drawThermalThreePoint(
            GuiGraphicsExtractor g,
            int x,
            int y,
            int width,
            int height,
            int idleHeatHu,
            int currentHeatHu,
            int maxHeatHu,
            int totalCoolingHu,
            boolean powered
    ) {
        if (width <= 2 || height <= 2) {
            return;
        }
        g.fill(x, y, x + width, y + height, UiTokens.BG_DEEP);
        g.outline(x, y, width, height, UiTokens.BORDER_LINE);

        int innerX = x + 1;
        int innerY = y + 1;
        int innerW = width - 2;
        int innerH = height - 2;
        int scaleMax = Math.max(Math.max(totalCoolingHu, maxHeatHu), Math.max(currentHeatHu, 1));

        int fillColor;
        if (!powered || currentHeatHu > totalCoolingHu) {
            fillColor = UiTokens.STATUS_CRIMSON;
        } else if (totalCoolingHu > 0 && (long) currentHeatHu * 100L > (long) totalCoolingHu * 80L) {
            fillColor = UiTokens.STATUS_AMBER;
        } else {
            fillColor = UiTokens.ACCENT_CYAN;
        }

        if (currentHeatHu > 0) {
            int fillW = Math.max(1, markerOffset(currentHeatHu, scaleMax, innerW));
            g.fill(innerX, innerY, innerX + Math.min(innerW, fillW), innerY + innerH, fillColor);
        }

        // Cooling capacity limit marker when max or current load exceeds available cooling.
        if (totalCoolingHu > 0 && (maxHeatHu > totalCoolingHu || currentHeatHu > totalCoolingHu)) {
            int coolX = innerX + Math.min(innerW - 1, markerOffset(totalCoolingHu, scaleMax, innerW));
            g.fill(coolX, y, coolX + 1, y + height, UiTokens.STATUS_EMERALD);
        }

        // Thin solid vertical line: minimum idle heat demand.
        if (idleHeatHu > 0) {
            int idleX = innerX + Math.min(innerW - 1, markerOffset(idleHeatHu, scaleMax, innerW));
            g.fill(idleX, innerY, idleX + 1, innerY + innerH, UiTokens.TEXT_PRIMARY);
        }

        // Dashed vertical line: maximum full-load heat demand.
        if (maxHeatHu > 0) {
            int maxX = innerX + Math.min(innerW - 1, markerOffset(maxHeatHu, scaleMax, innerW));
            int dashColor = (maxHeatHu > totalCoolingHu || !powered) ? UiTokens.STATUS_CRIMSON : UiTokens.STATUS_AMBER;
            for (int py = y; py < y + height; py += 2) {
                g.fill(maxX, py, maxX + 1, Math.min(y + height, py + 1), dashColor);
            }
        }
    }

    private static int markerOffset(int value, int scaleMax, int innerW) {
        if (value <= 0 || scaleMax <= 0) {
            return 0;
        }
        return (int) Math.min(innerW, Math.round(((double) value / (double) scaleMax) * innerW));
    }
}
