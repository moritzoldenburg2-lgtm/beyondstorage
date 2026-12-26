package de.mts.beyondstorage.neoforge.client.screen;

/**
 * Pure FML-free responsive layout calculator for {@code ServerBenchScreen} and
 * {@code ServerBenchMenu}.
 *
 * <p>Guarantees zero screen-edge overflow and zero overlap across {@code 854x480@2}
 * ({@code 427x240}), {@code 1920x1080@3} ({@code 640x360}), {@code 1920x1080@4}
 * ({@code 480x270}), and {@code 2560x1440@3/4}. The {@code BLUEPRINTS} view replaces
 * {@code rightPanelBounds} exactly in place ({@code blueprintsBounds.equals(rightPanelBounds)}).</p>
 */
public final class ServerBenchLayoutCalculator {
    public static final int MAIN_W = 356;
    public static final int MAIN_H = 240;

    public static final int LEFT_PANEL_X = 3;
    public static final int LEFT_PANEL_Y = 20;
    public static final int LEFT_PANEL_W = 40;
    public static final int LEFT_PANEL_H = 134;

    public static final int CENTER_PANEL_X = 45;
    public static final int CENTER_PANEL_Y = 20;
    public static final int CENTER_PANEL_W = 218;
    public static final int CENTER_PANEL_H = 134;

    public static final int INV_PANEL_X = 3;
    public static final int INV_PANEL_Y = 156;
    public static final int INV_PANEL_W = 168;
    public static final int INV_PANEL_H = 81;

    public static final int STATUS_PANEL_X = 173;
    public static final int STATUS_PANEL_Y = 156;
    public static final int STATUS_PANEL_W = 90;
    public static final int STATUS_PANEL_H = 81;

    public static final int RIGHT_PANEL_X = 265;
    public static final int RIGHT_PANEL_Y = 20;
    public static final int RIGHT_PANEL_W = 88;
    public static final int RIGHT_PANEL_H = 217;

    // Slot coordinates relative to main bench origin (mainBounds.x(), mainBounds.y())
    public static final int BASE_SLOT_X = 15;
    public static final int BASE_SLOT_Y = 26;
    public static final int BOARD_SLOT_X = 15;
    public static final int BOARD_SLOT_Y = 52;
    public static final int BEZEL_SLOT_X = 15;
    public static final int BEZEL_SLOT_Y = 78;
    public static final int FRONT_START_X = 5;
    public static final int FRONT_START_Y = 108;

    public static final int CPU_START_X = 48;
    public static final int CPU_START_Y = 29;
    public static final int EXP_START_X = 120;
    public static final int EXP_START_Y = 29;

    public static final int RAM_START_X = 48;
    public static final int RAM_START_Y = 69;
    public static final int RAM_COLS = 12;

    public static final int DRIVE_START_X = 48;
    public static final int DRIVE_START_Y = 113;

    public static final int PAGER_X = 228;
    public static final int PAGER_Y = 121;
    public static final int PAGER_BTN_W = 15;
    public static final int PAGER_BTN_H = 16;

    public static final int INV_LEFT_X = 7;
    public static final int INV_TOP_Y = 162;

    public static final int DRAWER_ROWS = 8;
    public static final int DRAWER_WIDE_THRESHOLD = 460;
    public static final int DRAWER_COLS_WIDE = 5;
    public static final int DRAWER_COLS_COMPACT = 4;
    public static final int DRAWER_CELL_WIDE = 18;
    public static final int DRAWER_CELL_COMPACT = 16;
    public static final int DRAWER_W_WIDE = DRAWER_COLS_WIDE * DRAWER_CELL_WIDE + 8;       // 98 px
    public static final int DRAWER_W_COMPACT = DRAWER_COLS_COMPACT * DRAWER_CELL_COMPACT + 6; // 70 px
    public static final int DRAWER_GAP_WIDE = 2;
    public static final int DRAWER_GAP_COMPACT = 1;

    public static final int DRAWER_HEADER_H = 16;
    public static final int DRAWER_SEARCH_Y = 18;
    public static final int DRAWER_SEARCH_H = 12;
    public static final int DRAWER_BANNER_Y = 32;
    public static final int DRAWER_BANNER_H = 10;
    public static final int DRAWER_TABS_Y = 44;
    public static final int DRAWER_TAB_H = 11;
    public static final int DRAWER_GRID_Y = 69;

    private ServerBenchLayoutCalculator() {
    }

    public record Rect(int x, int y, int w, int h) {
        public int right() {
            return this.x + this.w;
        }

        public int bottom() {
            return this.y + this.h;
        }

        public boolean contains(double px, double py) {
            return px >= this.x && px < right() && py >= this.y && py < bottom();
        }

        public boolean intersects(Rect other) {
            return this.x < other.right()
                    && right() > other.x
                    && this.y < other.bottom()
                    && bottom() > other.y;
        }
    }

    public record BenchScreenLayout(
            Rect drawerBounds,
            Rect mainBounds,
            Rect leftPanelBounds,
            Rect centerPanelBounds,
            Rect invPanelBounds,
            Rect statusPanelBounds,
            Rect rightPanelBounds,
            Rect blueprintsBounds,
            int drawerCols,
            int drawerRows,
            int drawerCellSize,
            int drawerGridX,
            int drawerGridY,
            int drawerGap
    ) {
        public int drawerGridWidth() {
            return this.drawerCols * this.drawerCellSize;
        }

        public int drawerGridHeight() {
            return this.drawerRows * this.drawerCellSize;
        }

        public int drawerVisibleCount() {
            return this.drawerCols * this.drawerRows;
        }
    }

    public static int guiScaledWidth(int framebufferWidth, int guiScale) {
        int scale = Math.max(1, guiScale);
        return (int) Math.ceil((double) framebufferWidth / (double) scale);
    }

    public static int guiScaledHeight(int framebufferHeight, int guiScale) {
        int scale = Math.max(1, guiScale);
        return (int) Math.ceil((double) framebufferHeight / (double) scale);
    }

    public static BenchScreenLayout compute(int screenWidth, int screenHeight) {
        boolean wide = screenWidth >= DRAWER_WIDE_THRESHOLD;
        int drawerCols = wide ? DRAWER_COLS_WIDE : DRAWER_COLS_COMPACT;
        int drawerCellSize = wide ? DRAWER_CELL_WIDE : DRAWER_CELL_COMPACT;
        int drawerW = wide ? DRAWER_W_WIDE : DRAWER_W_COMPACT;
        int gap = wide ? DRAWER_GAP_WIDE : DRAWER_GAP_COMPACT;

        int totalW = drawerW + gap + MAIN_W;
        int startX = Math.max(0, (screenWidth - totalW) / 2);
        int startY = Math.max(0, (screenHeight - MAIN_H) / 2);

        int mainX = startX + drawerW + gap;
        if (mainX + MAIN_W > screenWidth && screenWidth >= MAIN_W) {
            mainX = screenWidth - MAIN_W;
            startX = Math.max(0, mainX - gap - drawerW);
        }

        int gridPadX = wide ? 4 : 3;
        Rect drawerBounds = new Rect(startX, startY, drawerW, MAIN_H);
        Rect mainBounds = new Rect(mainX, startY, MAIN_W, MAIN_H);
        Rect leftPanelBounds = new Rect(mainX + LEFT_PANEL_X, startY + LEFT_PANEL_Y, LEFT_PANEL_W, LEFT_PANEL_H);
        Rect centerPanelBounds = new Rect(mainX + CENTER_PANEL_X, startY + CENTER_PANEL_Y, CENTER_PANEL_W, CENTER_PANEL_H);
        Rect invPanelBounds = new Rect(mainX + INV_PANEL_X, startY + INV_PANEL_Y, INV_PANEL_W, INV_PANEL_H);
        Rect statusPanelBounds = new Rect(mainX + STATUS_PANEL_X, startY + STATUS_PANEL_Y, STATUS_PANEL_W, STATUS_PANEL_H);
        Rect rightPanelBounds = new Rect(mainX + RIGHT_PANEL_X, startY + RIGHT_PANEL_Y, RIGHT_PANEL_W, RIGHT_PANEL_H);

        return new BenchScreenLayout(
                drawerBounds,
                mainBounds,
                leftPanelBounds,
                centerPanelBounds,
                invPanelBounds,
                statusPanelBounds,
                rightPanelBounds,
                rightPanelBounds,
                drawerCols,
                DRAWER_ROWS,
                drawerCellSize,
                drawerBounds.x() + gridPadX,
                drawerBounds.y() + DRAWER_GRID_Y,
                gap
        );
    }
}
