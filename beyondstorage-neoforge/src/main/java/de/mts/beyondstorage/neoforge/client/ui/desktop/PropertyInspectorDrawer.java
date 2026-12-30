package de.mts.beyondstorage.neoforge.client.ui.desktop;

import java.util.Collections;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import org.jspecify.annotations.Nullable;

/**
 * Docked right property inspector drawer with header bar, optional close button, sub-tab strip
 * with active accent underline, hit-testing, and a scissor-clipped body rectangle.
 */
public final class PropertyInspectorDrawer {
    public static final int HEADER_HEIGHT = 18;
    public static final int TAB_BAR_HEIGHT = 17;
    public static final int BODY_PADDING = 6;
    public static final int CLOSE_BTN_SIZE = 12;

    private DesktopViewportLayout.Rect bounds = new DesktopViewportLayout.Rect(0, 0, 0, 0);
    private String headerTitle = "INSPECTOR";
    private String headerSubtitle = "";
    private boolean showCloseButton;
    private List<String> tabLabels = Collections.emptyList();
    private int activeTabIndex;

    // Pre-cached truncated labels to avoid per-frame allocations.
    private String cachedTitle = "INSPECTOR";
    private String[] cachedTabLabels = new String[0];
    private int cachedWidth = -1;
    private boolean textCacheDirty = true;
    private @Nullable Font cachedFont;

    private @Nullable IntConsumer onTabChanged;
    private @Nullable Runnable onClose;

    public void setBounds(DesktopViewportLayout.Rect rect) {
        DesktopViewportLayout.Rect safe = (rect != null) ? rect : new DesktopViewportLayout.Rect(0, 0, 0, 0);
        if (!this.bounds.equals(safe)) {
            this.bounds = safe;
            if (this.cachedWidth != safe.w()) {
                this.cachedWidth = safe.w();
                this.textCacheDirty = true;
            }
        }
    }

    public void setBounds(int x, int y, int width, int height) {
        setBounds(new DesktopViewportLayout.Rect(x, y, width, height));
    }

    public DesktopViewportLayout.Rect bounds() {
        return this.bounds;
    }

    public boolean isVisible() {
        return !this.bounds.isEmpty();
    }

    public void setHeaderTitle(String title) {
        String next = (title != null) ? title : "";
        if (!this.headerTitle.equals(next)) {
            this.headerTitle = next;
            this.textCacheDirty = true;
        }
    }

    public void setHeaderSubtitle(String subtitle) {
        this.headerSubtitle = (subtitle != null) ? subtitle : "";
    }

    public void setShowCloseButton(boolean showCloseButton) {
        if (this.showCloseButton != showCloseButton) {
            this.showCloseButton = showCloseButton;
            this.textCacheDirty = true;
        }
    }

    public void setTabs(List<String> labels) {
        this.tabLabels = (labels != null && !labels.isEmpty()) ? List.copyOf(labels) : Collections.emptyList();
        if (this.activeTabIndex >= this.tabLabels.size()) {
            this.activeTabIndex = 0;
        }
        this.textCacheDirty = true;
    }

    public int getActiveTabIndex() {
        return this.activeTabIndex;
    }

    public void setActiveTabIndex(int index) {
        int clamped = this.tabLabels.isEmpty() ? 0 : Math.max(0, Math.min(this.tabLabels.size() - 1, index));
        this.activeTabIndex = clamped;
    }

    public void setOnTabChanged(@Nullable IntConsumer onTabChanged) {
        this.onTabChanged = onTabChanged;
    }

    public void setOnClose(@Nullable Runnable onClose) {
        this.onClose = onClose;
    }

    /**
     * Returns the inner padded rectangle below the header and optional sub-tab bar for scissor
     * clipping and content placement. Guaranteed non-negative dimensions.
     */
    public DesktopViewportLayout.Rect bodyRect() {
        if (this.bounds.isEmpty()) {
            return this.bounds;
        }
        int topChrome = HEADER_HEIGHT + (this.tabLabels.isEmpty() ? 0 : TAB_BAR_HEIGHT);
        int bx = this.bounds.x() + 1 + BODY_PADDING;
        int by = this.bounds.y() + topChrome + BODY_PADDING;
        int bw = Math.max(0, this.bounds.w() - 2 - (BODY_PADDING * 2));
        int bh = Math.max(0, this.bounds.h() - topChrome - 1 - (BODY_PADDING * 2));
        return new DesktopViewportLayout.Rect(bx, by, bw, bh);
    }

    public void beginBodyScissor(GuiGraphicsExtractor g) {
        DesktopViewportLayout.Rect body = bodyRect();
        g.enableScissor(body.x(), body.y(), body.right(), body.bottom());
    }

    public void endBodyScissor(GuiGraphicsExtractor g) {
        g.disableScissor();
    }

    public void renderFrame(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        if (!isVisible()) {
            return;
        }
        if (this.textCacheDirty || this.cachedFont != font) {
            rebuildTextCache(font);
        }

        DesktopViewportLayout.Rect r = this.bounds;
        g.fill(r.x(), r.y(), r.right(), r.bottom() - 1, BeyondDesktopTokens.PANEL_BG);
        BeyondDesktopTokens.drawDividerV(g, r.x(), r.y(), Math.max(0, r.h() - 1), BeyondDesktopTokens.BORDER);

        // Header bar.
        g.fill(r.x() + 1, r.y(), r.right() - 1, r.y() + HEADER_HEIGHT, BeyondDesktopTokens.ELEVATED_BG);
        BeyondDesktopTokens.drawDividerH(g, r.x() + 1, r.y() + HEADER_HEIGHT - 1, Math.max(0, r.w() - 2), BeyondDesktopTokens.BORDER);

        int titleX = r.x() + 6;
        int titleY = r.y() + (HEADER_HEIGHT - 8) / 2;
        g.text(font, this.cachedTitle, titleX, titleY, BeyondDesktopTokens.TEXT_PRIMARY, false);

        if (this.showCloseButton) {
            int cx = closeButtonX();
            int cy = closeButtonY();
            boolean hovered = hitTestClose(mouseX, mouseY);
            g.fill(cx, cy, cx + CLOSE_BTN_SIZE, cy + CLOSE_BTN_SIZE,
                    hovered ? BeyondDesktopTokens.ROW_HOVER_BG : BeyondDesktopTokens.INPUT_BG);
            g.outline(cx, cy, CLOSE_BTN_SIZE, CLOSE_BTN_SIZE,
                    hovered ? BeyondDesktopTokens.STATUS_ERROR : BeyondDesktopTokens.BORDER);
            int xc = hovered ? BeyondDesktopTokens.STATUS_ERROR : BeyondDesktopTokens.TEXT_SECONDARY;
            // Minimal crisp pixel X glyph (zero Unicode / emojis).
            for (int i = 0; i < 6; i++) {
                g.fill(cx + 3 + i, cy + 3 + i, cx + 4 + i, cy + 4 + i, xc);
                g.fill(cx + 8 - i, cy + 3 + i, cx + 9 - i, cy + 4 + i, xc);
            }
        }

        // Sub-tab bar.
        int tabCount = this.tabLabels.size();
        if (tabCount > 0 && r.h() > HEADER_HEIGHT + TAB_BAR_HEIGHT) {
            int ty = r.y() + HEADER_HEIGHT;
            int tx = r.x() + 1;
            int tw = Math.max(0, r.w() - 2);
            g.fill(tx, ty, tx + tw, ty + TAB_BAR_HEIGHT, BeyondDesktopTokens.SIDEBAR_BG);
            BeyondDesktopTokens.drawDividerH(g, tx, ty + TAB_BAR_HEIGHT - 1, tw, BeyondDesktopTokens.BORDER);

            int baseW = tw / tabCount;
            int rem = tw - (baseW * tabCount);
            int curX = tx;
            int textY = ty + (TAB_BAR_HEIGHT - 8) / 2;
            for (int i = 0; i < tabCount; i++) {
                int segW = baseW + (i < rem ? 1 : 0);
                boolean active = (i == this.activeTabIndex);
                boolean hovered = !active
                        && mouseX >= curX && mouseX < curX + segW
                        && mouseY >= ty && mouseY < ty + TAB_BAR_HEIGHT;

                if (active) {
                    g.fill(curX, ty, curX + segW, ty + TAB_BAR_HEIGHT - 1, BeyondDesktopTokens.PANEL_BG);
                    g.fill(curX, ty + TAB_BAR_HEIGHT - 2, curX + segW, ty + TAB_BAR_HEIGHT, BeyondDesktopTokens.BORDER_ACTIVE);
                } else if (hovered) {
                    g.fill(curX, ty, curX + segW, ty + TAB_BAR_HEIGHT - 1, BeyondDesktopTokens.ROW_HOVER_BG);
                }

                String label = this.cachedTabLabels[i];
                int lw = font.width(label);
                int lx = curX + (segW - lw) / 2;
                int color = active
                        ? BeyondDesktopTokens.TEXT_PRIMARY
                        : (hovered ? BeyondDesktopTokens.TEXT_PRIMARY : BeyondDesktopTokens.TEXT_SECONDARY);
                g.text(font, label, lx, textY, color, false);
                curX += segW;
            }
        }
    }

    public boolean mouseClicked(MouseButtonEvent event) {
        if (event.button() != 0) {
            return false;
        }
        return mouseClicked(event.x(), event.y());
    }

    public boolean mouseClicked(double mx, double my) {
        if (!isVisible() || !this.bounds.contains(mx, my)) {
            return false;
        }
        if (this.showCloseButton && hitTestClose(mx, my)) {
            if (this.onClose != null) {
                this.onClose.run();
            }
            return true;
        }
        int tabIdx = hitTestSubTab(mx, my);
        if (tabIdx >= 0) {
            if (tabIdx != this.activeTabIndex) {
                this.activeTabIndex = tabIdx;
                if (this.onTabChanged != null) {
                    this.onTabChanged.accept(tabIdx);
                }
            }
            return true;
        }
        return false;
    }

    public int hitTestSubTab(double mx, double my) {
        int tabCount = this.tabLabels.size();
        if (!isVisible() || tabCount == 0) {
            return -1;
        }
        DesktopViewportLayout.Rect r = this.bounds;
        int ty = r.y() + HEADER_HEIGHT;
        int tx = r.x() + 1;
        int tw = Math.max(0, r.w() - 2);
        if (my < ty || my >= ty + TAB_BAR_HEIGHT || mx < tx || mx >= tx + tw) {
            return -1;
        }
        int baseW = tw / tabCount;
        int rem = tw - (baseW * tabCount);
        int curX = tx;
        for (int i = 0; i < tabCount; i++) {
            int segW = baseW + (i < rem ? 1 : 0);
            if (mx >= curX && mx < curX + segW) {
                return i;
            }
            curX += segW;
        }
        return -1;
    }

    public boolean hitTestClose(double mx, double my) {
        if (!isVisible() || !this.showCloseButton) {
            return false;
        }
        int cx = closeButtonX();
        int cy = closeButtonY();
        return mx >= cx && mx < cx + CLOSE_BTN_SIZE && my >= cy && my < cy + CLOSE_BTN_SIZE;
    }

    public String getHeaderSubtitle() {
        return this.headerSubtitle;
    }

    private int closeButtonX() {
        return this.bounds.right() - CLOSE_BTN_SIZE - 4;
    }

    private int closeButtonY() {
        return this.bounds.y() + (HEADER_HEIGHT - CLOSE_BTN_SIZE) / 2;
    }

    private void rebuildTextCache(Font font) {
        this.cachedFont = font;
        int rightReserve = this.showCloseButton ? (CLOSE_BTN_SIZE + 8) : 6;
        int maxTitleW = Math.max(8, this.bounds.w() - 6 - rightReserve);
        this.cachedTitle = (font.width(this.headerTitle) <= maxTitleW)
                ? this.headerTitle
                : font.plainSubstrByWidth(this.headerTitle, maxTitleW);

        int tabCount = this.tabLabels.size();
        this.cachedTabLabels = new String[tabCount];
        if (tabCount > 0) {
            int tw = Math.max(0, this.bounds.w() - 2);
            int baseW = tw / tabCount;
            int maxTabW = Math.max(6, baseW - 4);
            for (int i = 0; i < tabCount; i++) {
                String raw = this.tabLabels.get(i);
                this.cachedTabLabels[i] = (font.width(raw) <= maxTabW)
                        ? raw
                        : font.plainSubstrByWidth(raw, maxTabW);
            }
        }
        this.textCacheDirty = false;
    }
}
