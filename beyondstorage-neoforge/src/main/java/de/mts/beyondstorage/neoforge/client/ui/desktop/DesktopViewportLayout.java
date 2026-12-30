package de.mts.beyondstorage.neoforge.client.ui.desktop;

/**
 * Pure-Java responsive viewport layout calculator for the BeyondOS desktop window.
 *
 * <p>Scales up to {@code 92%} of {@code (guiWidth, guiHeight)} while guaranteeing that every
 * returned {@link Rect} has non-negative dimensions and lies strictly within
 * {@code [0, guiWidth] x [0, guiHeight]}, including constrained viewports such as
 * {@code 854x480} Scale 2 ({@code 427x240}) and {@code 1920x1080} Scale 4 ({@code 480x270}).
 */
public record DesktopViewportLayout(
        int guiWidth,
        int guiHeight,
        Rect window,
        Rect titlebar,
        Rect sidebar,
        Rect content,
        Rect inspector,
        boolean compactSidebar,
        int storageSlotAnchorX,
        int storageSlotAnchorY,
        int craftingGridAnchorX,
        int craftingGridAnchorY
) {
    public static final double VIEWPORT_FILL_RATIO = 0.92;
    public static final int COMPACT_SIDEBAR_BREAKPOINT = 500;
    public static final int TITLEBAR_HEIGHT = 20;
    public static final int SIDEBAR_WIDE_W = 86;
    public static final int SIDEBAR_COMPACT_W = 40;
    public static final int INSPECTOR_WIDE_W = 160;
    public static final int INSPECTOR_MEDIUM_W = 132;
    public static final int INSPECTOR_MIN_CONTENT_W = 220;

    public static final int SLOT_STEP = 18;
    public static final int PLAYER_INV_COLS = 9;
    public static final int PLAYER_INV_W = PLAYER_INV_COLS * SLOT_STEP;
    public static final int PLAYER_INV_ROWS = 3;
    public static final int PLAYER_INV_HOTBAR_GAP = 4;
    public static final int PLAYER_INV_H = (PLAYER_INV_ROWS * SLOT_STEP) + PLAYER_INV_HOTBAR_GAP + SLOT_STEP;
    public static final int CRAFT_GRID_COLS = 3;
    public static final int CRAFT_GRID_ROWS = 3;
    public static final int CRAFT_GRID_W = CRAFT_GRID_COLS * SLOT_STEP;
    public static final int CRAFT_GRID_H = CRAFT_GRID_ROWS * SLOT_STEP;
    public static final int STORAGE_BOTTOM_PAD = 4;
    public static final int CRAFT_INV_GAP = 6;

    /**
     * Immutable integer rectangle in screen-space GUI pixels.
     */
    public record Rect(int x, int y, int w, int h) {
        public Rect {
            if (w < 0) {
                w = 0;
            }
            if (h < 0) {
                h = 0;
            }
        }

        public int right() {
            return this.x + this.w;
        }

        public int bottom() {
            return this.y + this.h;
        }

        public boolean isEmpty() {
            return this.w <= 0 || this.h <= 0;
        }

        public boolean contains(double mx, double my) {
            return !isEmpty() && mx >= this.x && mx < this.x + this.w && my >= this.y && my < this.y + this.h;
        }

        public Rect inset(int padding) {
            return inset(padding, padding, padding, padding);
        }

        public Rect inset(int left, int top, int right, int bottom) {
            int nx = this.x + Math.max(0, left);
            int ny = this.y + Math.max(0, top);
            int nw = Math.max(0, this.w - Math.max(0, left) - Math.max(0, right));
            int nh = Math.max(0, this.h - Math.max(0, top) - Math.max(0, bottom));
            return new Rect(nx, ny, nw, nh);
        }
    }

    public boolean inspectorVisible() {
        return !this.inspector.isEmpty();
    }

    public static DesktopViewportLayout compute(int guiWidth, int guiHeight) {
        return compute(guiWidth, guiHeight, false);
    }

    /**
     * Computes a responsive, non-overflowing desktop layout for the given scaled GUI dimensions.
     */
    public static DesktopViewportLayout compute(int guiWidth, int guiHeight, boolean withInspector) {
        int safeW = Math.max(0, guiWidth);
        int safeH = Math.max(0, guiHeight);

        int winW = clamp((int) Math.round(safeW * VIEWPORT_FILL_RATIO), 0, safeW);
        int winH = clamp((int) Math.round(safeH * VIEWPORT_FILL_RATIO), 0, safeH);
        int winX = (safeW - winW) / 2;
        int winY = (safeH - winH) / 2;
        Rect window = new Rect(winX, winY, winW, winH);

        int titleH = Math.min(TITLEBAR_HEIGHT, winH);
        Rect titlebar = new Rect(winX, winY, winW, titleH);

        int bodyY = winY + titleH;
        int bodyH = Math.max(0, winH - titleH);

        boolean compactSidebar = safeW < COMPACT_SIDEBAR_BREAKPOINT;
        int desiredSidebarW = compactSidebar ? SIDEBAR_COMPACT_W : SIDEBAR_WIDE_W;
        int sidebarW = Math.min(desiredSidebarW, winW);
        Rect sidebar = new Rect(winX, bodyY, sidebarW, bodyH);

        int remainingX = winX + sidebarW;
        int remainingW = Math.max(0, winW - sidebarW);

        int inspectorW = 0;
        if (withInspector && remainingW > 0) {
            int candidateW = (safeW >= 640) ? INSPECTOR_WIDE_W : INSPECTOR_MEDIUM_W;
            if (remainingW - candidateW >= INSPECTOR_MIN_CONTENT_W) {
                inspectorW = candidateW;
            }
        }

        int contentW = Math.max(0, remainingW - inspectorW);
        Rect content = new Rect(remainingX, bodyY, contentW, bodyH);
        Rect inspector = new Rect(remainingX + contentW, bodyY, inspectorW, bodyH);

        // Deterministic slot anchors for 9x4 player inventory + 3x3 crafting grid inside content.
        int maxInvX = Math.max(content.x(), content.right() - PLAYER_INV_W);
        int playerInvX = clamp(content.x() + (content.w() - PLAYER_INV_W) / 2, content.x(), maxInvX);
        int maxInvY = Math.max(content.y(), content.bottom() - PLAYER_INV_H);
        int desiredInvY = content.bottom() - PLAYER_INV_H - STORAGE_BOTTOM_PAD;
        int playerInvY = clamp(desiredInvY, content.y(), maxInvY);

        int maxCraftX = Math.max(content.x(), content.right() - CRAFT_GRID_W);
        int craftGridX = clamp(playerInvX + (PLAYER_INV_W - CRAFT_GRID_W) / 2, content.x(), maxCraftX);
        int maxCraftY = Math.max(content.y(), content.bottom() - CRAFT_GRID_H);
        int desiredCraftY = playerInvY - CRAFT_INV_GAP - CRAFT_GRID_H;
        int craftGridY = clamp(desiredCraftY, content.y(), maxCraftY);

        return new DesktopViewportLayout(
                safeW,
                safeH,
                window,
                titlebar,
                sidebar,
                content,
                inspector,
                compactSidebar,
                playerInvX,
                playerInvY,
                craftGridX,
                craftGridY
        );
    }

    private static int clamp(int value, int min, int max) {
        if (max < min) {
            return min;
        }
        if (value < min) {
            return min;
        }
        if (value > max) {
            return max;
        }
        return value;
    }
}
