package de.mts.beyondstorage.neoforge.client.ui.desktop;

import java.util.Collections;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.Nullable;

/**
 * Unified desktop window frame for BeyondOS: outer chamfered border, fixed top titlebar with
 * pre-formatted status pills, and fixed left app navigation sidebar with hit-testing.
 *
 * <p>Uses zero Vanilla textures, zero emojis, and performs zero per-frame string formatting inside
 * {@link #render(GuiGraphicsExtractor, Font, int, int)}.
 */
public final class AppWindowFrame {
    public static final int NAV_TOP_PAD = 4;
    public static final int NAV_ITEM_HEIGHT_WIDE = 22;
    public static final int NAV_ITEM_HEIGHT_COMPACT = 20;
    public static final int NAV_ITEM_GAP = 2;

    /**
     * Pre-formatted titlebar status pill (e.g., {@code "10.0.1.42/24"}, {@code "VLAN 10"}).
     */
    public record StatusPill(String text, int color) {
    }

    private String appTitle = "BeyondOS";
    private DesktopAppId activeApp = DesktopAppId.STORAGE;
    private String activeSubtitle = DesktopAppId.STORAGE.subtitle();
    private List<StatusPill> titlePills = Collections.emptyList();
    private final int[] sidebarStatusDotColors = new int[DesktopAppId.count()];
    private DesktopViewportLayout layout = DesktopViewportLayout.compute(480, 270, false);

    // Pre-cached clipped subtitle to avoid per-frame string allocations.
    private String cachedSubtitle = DesktopAppId.STORAGE.subtitle();
    private int cachedSubtitleMaxWidth = -1;
    private @Nullable Font cachedFont;

    public void setAppTitle(String appTitle) {
        this.appTitle = (appTitle != null && !appTitle.isEmpty()) ? appTitle : "BeyondOS";
    }

    public String getAppTitle() {
        return this.appTitle;
    }

    public void setActiveApp(DesktopAppId activeApp) {
        DesktopAppId resolved = (activeApp != null) ? activeApp : DesktopAppId.STORAGE;
        if (this.activeApp != resolved) {
            this.activeApp = resolved;
            this.activeSubtitle = resolved.subtitle();
            this.cachedSubtitle = this.activeSubtitle;
            this.cachedSubtitleMaxWidth = -1;
        }
    }

    public DesktopAppId getActiveApp() {
        return this.activeApp;
    }

    public void setActiveSubtitle(String subtitle) {
        String next = (subtitle != null) ? subtitle : "";
        if (!this.activeSubtitle.equals(next)) {
            this.activeSubtitle = next;
            this.cachedSubtitle = next;
            this.cachedSubtitleMaxWidth = -1;
        }
    }

    public void setTitlePills(List<StatusPill> pills) {
        this.titlePills = (pills != null && !pills.isEmpty()) ? List.copyOf(pills) : Collections.emptyList();
        this.cachedSubtitleMaxWidth = -1;
    }

    public List<StatusPill> getTitlePills() {
        return this.titlePills;
    }

    /**
     * Sets an optional {@code 4x4} status dot color on the right edge of a sidebar app item.
     * Pass {@code 0} to hide the indicator dot.
     */
    public void setSidebarStatusDot(DesktopAppId app, int argbColor) {
        if (app != null) {
            this.sidebarStatusDotColors[app.ordinal()] = argbColor;
        }
    }

    public void setLayout(DesktopViewportLayout layout) {
        if (layout != null) {
            this.layout = layout;
            this.cachedSubtitleMaxWidth = -1;
        }
    }

    public DesktopViewportLayout getLayout() {
        return this.layout;
    }

    public static void drawBackdrop(GuiGraphicsExtractor g, int guiWidth, int guiHeight) {
        if (guiWidth > 0 && guiHeight > 0) {
            g.fill(0, 0, guiWidth, guiHeight, BeyondDesktopTokens.BACKDROP_DIM);
        }
    }

    public void render(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        render(g, font, this.layout, mouseX, mouseY);
    }

    public void render(
            GuiGraphicsExtractor g,
            Font font,
            DesktopViewportLayout frameLayout,
            int mouseX,
            int mouseY
    ) {
        if (frameLayout != this.layout) {
            this.layout = frameLayout;
            this.cachedSubtitleMaxWidth = -1;
        }
        DesktopViewportLayout.Rect win = frameLayout.window();
        if (win.isEmpty()) {
            return;
        }

        // Outer chamfered window shell (zero Vanilla textures).
        BeyondDesktopTokens.drawChamferedBox(
                g,
                win.x(),
                win.y(),
                win.w(),
                win.h(),
                BeyondDesktopTokens.APP_CANVAS,
                BeyondDesktopTokens.BORDER
        );

        renderTitlebar(g, font, frameLayout);
        renderSidebar(g, font, frameLayout, mouseX, mouseY);
    }

    private void renderTitlebar(GuiGraphicsExtractor g, Font font, DesktopViewportLayout frameLayout) {
        DesktopViewportLayout.Rect tb = frameLayout.titlebar();
        if (tb.w() < 4 || tb.h() < 4) {
            return;
        }

        g.fill(tb.x() + 1, tb.y() + 1, tb.right() - 1, tb.bottom(), BeyondDesktopTokens.TITLEBAR_BG);
        BeyondDesktopTokens.drawDividerH(g, tb.x() + 1, tb.bottom() - 1, tb.w() - 2, BeyondDesktopTokens.BORDER);

        // Brand emblem: crisp geometric blue accent mark.
        int bx = tb.x() + 6;
        int by = tb.y() + (tb.h() - 8) / 2;
        g.fill(bx, by, bx + 6, by + 8, BeyondDesktopTokens.BORDER_ACTIVE);
        g.fill(bx + 2, by + 2, bx + 4, by + 6, BeyondDesktopTokens.TITLEBAR_BG);

        int titleX = bx + 10;
        int textY = tb.y() + (tb.h() - 8) / 2;
        g.text(font, this.appTitle, titleX, textY, BeyondDesktopTokens.TEXT_PRIMARY, false);
        int leftOccupiedEnd = titleX + font.width(this.appTitle) + 6;

        // Right-aligned pre-formatted status pills.
        int rightEdge = tb.right() - 6;
        int pillY = tb.y() + (tb.h() - BeyondDesktopTokens.BADGE_HEIGHT) / 2;
        List<StatusPill> pills = this.titlePills;
        for (int i = pills.size() - 1; i >= 0; i--) {
            StatusPill pill = pills.get(i);
            int pillW = BeyondDesktopTokens.measureBadgeWidth(font, pill.text());
            if (rightEdge - pillW < leftOccupiedEnd + 10) {
                break;
            }
            rightEdge = BeyondDesktopTokens.drawBadgeRight(g, font, rightEdge, pillY, pill.text(), pill.color());
        }

        // Subtitle separator + pre-cached truncated active app subtitle.
        int availSubtitleW = rightEdge - leftOccupiedEnd - 8;
        if (availSubtitleW >= 18 && !this.activeSubtitle.isEmpty()) {
            BeyondDesktopTokens.drawDividerV(g, leftOccupiedEnd, tb.y() + 5, Math.max(0, tb.h() - 10), BeyondDesktopTokens.BORDER);
            int subX = leftOccupiedEnd + 6;
            if (this.cachedSubtitleMaxWidth != availSubtitleW || this.cachedFont != font) {
                this.cachedFont = font;
                this.cachedSubtitleMaxWidth = availSubtitleW;
                if (font.width(this.activeSubtitle) <= availSubtitleW) {
                    this.cachedSubtitle = this.activeSubtitle;
                } else {
                    this.cachedSubtitle = font.plainSubstrByWidth(this.activeSubtitle, availSubtitleW);
                }
            }
            g.text(font, this.cachedSubtitle, subX, textY, BeyondDesktopTokens.TEXT_SECONDARY, false);
        }
    }

    private void renderSidebar(
            GuiGraphicsExtractor g,
            Font font,
            DesktopViewportLayout frameLayout,
            int mouseX,
            int mouseY
    ) {
        DesktopViewportLayout.Rect sb = frameLayout.sidebar();
        if (sb.w() < 4 || sb.h() < 4) {
            return;
        }

        g.fill(sb.x() + 1, sb.y(), sb.right(), sb.bottom() - 1, BeyondDesktopTokens.SIDEBAR_BG);
        BeyondDesktopTokens.drawDividerV(g, sb.right() - 1, sb.y(), Math.max(0, sb.h() - 1), BeyondDesktopTokens.BORDER);

        boolean compact = frameLayout.compactSidebar();
        int itemH = compact ? NAV_ITEM_HEIGHT_COMPACT : NAV_ITEM_HEIGHT_WIDE;
        int itemX = sb.x() + 1;
        int itemW = Math.max(0, sb.w() - 2);
        int bottomLimit = sb.bottom() - 2;

        DesktopAppId[] apps = DesktopAppId.VALUES;
        for (int i = 0; i < apps.length; i++) {
            DesktopAppId app = apps[i];
            int itemY = navItemY(sb, compact, i);
            if (itemY + itemH > bottomLimit) {
                break;
            }
            boolean active = (app == this.activeApp);
            boolean hovered = !active
                    && mouseX >= itemX && mouseX < itemX + itemW
                    && mouseY >= itemY && mouseY < itemY + itemH;

            if (active) {
                g.fill(itemX, itemY, itemX + itemW, itemY + itemH, BeyondDesktopTokens.ROW_SELECTED_BG);
                g.fill(itemX, itemY, itemX + 2, itemY + itemH, BeyondDesktopTokens.BORDER_ACTIVE);
            } else if (hovered) {
                g.fill(itemX, itemY, itemX + itemW, itemY + itemH, BeyondDesktopTokens.ROW_HOVER_BG);
            }

            int textColor = active
                    ? BeyondDesktopTokens.TEXT_PRIMARY
                    : (hovered ? BeyondDesktopTokens.TEXT_PRIMARY : BeyondDesktopTokens.TEXT_SECONDARY);
            int iconColor = active
                    ? BeyondDesktopTokens.BORDER_ACTIVE
                    : (hovered ? BeyondDesktopTokens.TEXT_PRIMARY : BeyondDesktopTokens.TEXT_MUTED);

            if (compact) {
                String label = app.compactLabel();
                int lw = font.width(label);
                int lx = itemX + (itemW - lw) / 2;
                int ly = itemY + (itemH - 8) / 2;
                g.text(font, label, lx, ly, textColor, false);
            } else {
                int iconX = itemX + 7;
                int iconY = itemY + (itemH - 6) / 2;
                drawAppIcon(g, app, iconX, iconY, iconColor);
                g.text(font, app.sidebarLabel(), itemX + 18, itemY + (itemH - 8) / 2, textColor, false);
            }

            int dotColor = this.sidebarStatusDotColors[i];
            if (dotColor != 0) {
                int dotSize = compact ? 3 : 4;
                int dotX = itemX + itemW - dotSize - (compact ? 2 : 5);
                int dotY = itemY + (compact ? 2 : (itemH - dotSize) / 2);
                g.fill(dotX, dotY, dotX + dotSize, dotY + dotSize, dotColor);
            }
        }
    }

    private static int navItemY(DesktopViewportLayout.Rect sidebar, boolean compact, int index) {
        int itemH = compact ? NAV_ITEM_HEIGHT_COMPACT : NAV_ITEM_HEIGHT_WIDE;
        return sidebar.y() + NAV_TOP_PAD + index * (itemH + NAV_ITEM_GAP);
    }

    /**
     * Minimal {@code 6x6} procedural geometric icon per app (zero emojis, zero textures).
     */
    private static void drawAppIcon(GuiGraphicsExtractor g, DesktopAppId app, int x, int y, int color) {
        switch (app) {
            case STORAGE -> {
                g.outline(x, y, 6, 6, color);
                g.fill(x + 1, y + 2, x + 5, y + 3, color);
            }
            case VOLUMES -> {
                g.fill(x, y, x + 6, y + 2, color);
                g.fill(x, y + 3, x + 6, y + 5, color);
            }
            case NETWORK -> {
                g.fill(x + 2, y, x + 4, y + 2, color);
                g.fill(x, y + 4, x + 2, y + 6, color);
                g.fill(x + 4, y + 4, x + 6, y + 6, color);
                g.fill(x + 1, y + 2, x + 5, y + 3, color);
            }
            case ROUTING -> {
                g.outline(x, y + 1, 6, 4, color);
                g.fill(x + 2, y, x + 4, y + 1, color);
                g.fill(x + 2, y + 5, x + 4, y + 6, color);
            }
            case WIRELESS -> {
                g.fill(x + 2, y + 4, x + 4, y + 6, color);
                g.fill(x + 1, y + 2, x + 5, y + 3, color);
                g.fill(x, y, x + 6, y + 1, color);
            }
            case COMPUTE -> {
                g.outline(x + 1, y + 1, 4, 4, color);
                g.fill(x + 2, y, x + 3, y + 1, color);
                g.fill(x + 2, y + 5, x + 3, y + 6, color);
                g.fill(x, y + 2, x + 1, y + 3, color);
                g.fill(x + 5, y + 2, x + 6, y + 3, color);
            }
            case TELEMETRY -> {
                g.fill(x, y + 4, x + 2, y + 6, color);
                g.fill(x + 2, y + 2, x + 4, y + 6, color);
                g.fill(x + 4, y, x + 6, y + 6, color);
            }
        }
    }

    /**
     * Hit-tests the left navigation sidebar and returns the clicked {@link DesktopAppId}, or
     * {@code null} if outside any app button.
     */
    public @Nullable DesktopAppId hitTestSidebar(double mx, double my) {
        DesktopViewportLayout.Rect sb = this.layout.sidebar();
        if (!sb.contains(mx, my)) {
            return null;
        }
        boolean compact = this.layout.compactSidebar();
        int itemH = compact ? NAV_ITEM_HEIGHT_COMPACT : NAV_ITEM_HEIGHT_WIDE;
        int itemX = sb.x() + 1;
        int itemW = Math.max(0, sb.w() - 2);
        if (mx < itemX || mx >= itemX + itemW) {
            return null;
        }
        int bottomLimit = sb.bottom() - 2;
        DesktopAppId[] apps = DesktopAppId.VALUES;
        for (int i = 0; i < apps.length; i++) {
            int itemY = navItemY(sb, compact, i);
            if (itemY + itemH > bottomLimit) {
                break;
            }
            if (my >= itemY && my < itemY + itemH) {
                return apps[i];
            }
        }
        return null;
    }

    public boolean hitTestWindow(double mx, double my) {
        return this.layout.window().contains(mx, my);
    }

    public boolean hitTestContent(double mx, double my) {
        return this.layout.content().contains(mx, my);
    }
}
