package de.mts.beyondstorage.neoforge.client.ui.desktop;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.LongConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import org.jspecify.annotations.Nullable;

/**
 * Reusable multi-column desktop data table with sortable headers, zebra striping, hover/selected
 * row states, optional checkbox multi-select with {@code Shift+Click} range select, vertical
 * scrollbar with drag thumb, and scissor-clipped row rendering.
 *
 * <p>All cell text truncation is pre-cached on data, column, bounds, or font changes so steady
 * state {@link #render(GuiGraphicsExtractor, Font, int, int)} performs zero heap allocations.
 */
public final class EnterpriseDataTable {
    public static final int HEADER_HEIGHT = 16;
    public static final int DEFAULT_ROW_HEIGHT = 16;
    public static final int CHECKBOX_COL_WIDTH = 16;
    public static final int SCROLLBAR_WIDTH = 5;
    public static final int CELL_PAD_X = 4;

    public enum SortOrder {
        NONE,
        ASC,
        DESC
    }

    public enum Alignment {
        LEFT,
        RIGHT,
        CENTER
    }

    public record TableColumn(
            String id,
            String header,
            int weight,
            int minWidth,
            Alignment alignment,
            boolean sortable
    ) {
        public TableColumn {
            if (weight < 1) {
                weight = 1;
            }
            if (minWidth < 16) {
                minWidth = 16;
            }
            if (alignment == null) {
                alignment = Alignment.LEFT;
            }
        }
    }

    /**
     * Pre-cached cell value. If {@code badgeColor != 0}, renders as a compact sharp semantic pill.
     */
    public record TableCell(String text, int textColor, int badgeColor) {
        public static TableCell text(String value) {
            return new TableCell(value != null ? value : "", BeyondDesktopTokens.TEXT_PRIMARY, 0);
        }

        public static TableCell text(String value, int color) {
            return new TableCell(value != null ? value : "", color, 0);
        }

        public static TableCell badge(String value, int semanticColor) {
            return new TableCell(value != null ? value : "", semanticColor, semanticColor);
        }
    }

    /**
     * Pre-cached row data. Optional {@code numericSortKeys} enables allocation-free numeric sorting
     * per column index when non-null.
     */
    public record TableRow(long rowId, TableCell[] cells, long @Nullable [] numericSortKeys) {
        public TableRow(long rowId, TableCell[] cells) {
            this(rowId, cells, null);
        }
    }

    private int x;
    private int y;
    private int width;
    private int height;
    private int rowHeight = DEFAULT_ROW_HEIGHT;
    private boolean multiSelect;
    private String emptyMessage = "No entries";

    private List<TableColumn> columns = Collections.emptyList();
    private final List<TableRow> sourceRows = new ArrayList<>();
    private final List<TableRow> displayRows = new ArrayList<>();

    private int[] colX = new int[0];
    private int[] colW = new int[0];
    private String[] cachedHeaders = new String[0];
    private String[][] cachedCellText = new String[0][0];
    private int[][] cachedCellWidth = new int[0][0];
    private boolean layoutDirty = true;
    private boolean textCacheDirty = true;
    private @Nullable Font cachedFont;

    private int sortColumnIndex = -1;
    private SortOrder sortOrder = SortOrder.NONE;

    private int scrollOffset;
    private boolean draggingScrollbar;
    private int dragStartY;
    private int dragStartScroll;

    private final Set<Long> selectedRowIds = new LinkedHashSet<>();
    private final Set<Long> selectedRowIdsView = Collections.unmodifiableSet(this.selectedRowIds);
    private long focusedRowId = -1L;
    private int lastAnchorRowIndex = -1;

    private @Nullable LongConsumer onRowClick;
    private @Nullable LongConsumer onRowDoubleClick;
    private @Nullable Runnable onSelectionChanged;
    private @Nullable BiConsumer<String, SortOrder> onSortChanged;

    public void setBounds(DesktopViewportLayout.Rect rect) {
        if (rect != null) {
            setBounds(rect.x(), rect.y(), rect.w(), rect.h());
        }
    }

    public void setBounds(int x, int y, int width, int height) {
        int safeW = Math.max(0, width);
        int safeH = Math.max(0, height);
        if (this.x != x || this.y != y || this.width != safeW || this.height != safeH) {
            this.x = x;
            this.y = y;
            this.width = safeW;
            this.height = safeH;
            this.layoutDirty = true;
            this.textCacheDirty = true;
            clampScroll();
        }
    }

    public int getX() {
        return this.x;
    }

    public int getY() {
        return this.y;
    }

    public int getWidth() {
        return this.width;
    }

    public int getHeight() {
        return this.height;
    }

    public void setRowHeight(int rowHeight) {
        int safe = Math.max(10, rowHeight);
        if (this.rowHeight != safe) {
            this.rowHeight = safe;
            clampScroll();
        }
    }

    public void setMultiSelect(boolean multiSelect) {
        if (this.multiSelect != multiSelect) {
            this.multiSelect = multiSelect;
            this.layoutDirty = true;
            this.textCacheDirty = true;
        }
    }

    public boolean isMultiSelect() {
        return this.multiSelect;
    }

    public void setEmptyMessage(String emptyMessage) {
        this.emptyMessage = (emptyMessage != null) ? emptyMessage : "";
    }

    public void setColumns(List<TableColumn> columns) {
        this.columns = (columns != null && !columns.isEmpty()) ? List.copyOf(columns) : Collections.emptyList();
        if (this.sortColumnIndex >= this.columns.size()) {
            this.sortColumnIndex = -1;
            this.sortOrder = SortOrder.NONE;
        }
        this.layoutDirty = true;
        this.textCacheDirty = true;
    }

    public void setRows(List<TableRow> rows) {
        this.sourceRows.clear();
        if (rows != null && !rows.isEmpty()) {
            this.sourceRows.addAll(rows);
        }
        rebuildDisplayRows();
        pruneStaleSelection();
        clampScroll();
    }

    public int getRowCount() {
        return this.displayRows.size();
    }

    public Set<Long> getSelectedRowIds() {
        return this.selectedRowIdsView;
    }

    public long getFocusedRowId() {
        return this.focusedRowId;
    }

    public void clearSelection() {
        if (!this.selectedRowIds.isEmpty() || this.focusedRowId != -1L) {
            this.selectedRowIds.clear();
            this.focusedRowId = -1L;
            this.lastAnchorRowIndex = -1;
            notifySelectionChanged();
        }
    }

    public void selectRow(long rowId, boolean selected) {
        boolean changed = selected ? this.selectedRowIds.add(rowId) : this.selectedRowIds.remove(rowId);
        if (selected) {
            this.focusedRowId = rowId;
        } else if (this.focusedRowId == rowId) {
            this.focusedRowId = -1L;
        }
        if (changed) {
            notifySelectionChanged();
        }
    }

    public void setSort(String columnId, SortOrder order) {
        int found = -1;
        if (columnId != null) {
            for (int i = 0; i < this.columns.size(); i++) {
                if (this.columns.get(i).id().equals(columnId)) {
                    found = i;
                    break;
                }
            }
        }
        this.sortColumnIndex = found;
        this.sortOrder = (found >= 0 && order != null) ? order : SortOrder.NONE;
        rebuildDisplayRows();
        clampScroll();
    }

    public SortOrder getSortOrder() {
        return this.sortOrder;
    }

    public @Nullable String getSortColumnId() {
        if (this.sortColumnIndex >= 0 && this.sortColumnIndex < this.columns.size()) {
            return this.columns.get(this.sortColumnIndex).id();
        }
        return null;
    }

    public void setOnRowClick(@Nullable LongConsumer onRowClick) {
        this.onRowClick = onRowClick;
    }

    public void setOnRowDoubleClick(@Nullable LongConsumer onRowDoubleClick) {
        this.onRowDoubleClick = onRowDoubleClick;
    }

    public void setOnSelectionChanged(@Nullable Runnable onSelectionChanged) {
        this.onSelectionChanged = onSelectionChanged;
    }

    public void setOnSortChanged(@Nullable BiConsumer<String, SortOrder> onSortChanged) {
        this.onSortChanged = onSortChanged;
    }

    public void render(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        if (this.width < 4 || this.height < HEADER_HEIGHT + 2) {
            return;
        }
        if (this.layoutDirty) {
            recomputeColumnLayout();
        }
        if (this.textCacheDirty || this.cachedFont != font) {
            rebuildTextCache(font);
        }

        // Table surface shell.
        BeyondDesktopTokens.drawFlatPanel(
                g,
                this.x,
                this.y,
                this.width,
                this.height,
                BeyondDesktopTokens.PANEL_BG,
                BeyondDesktopTokens.BORDER
        );

        renderHeader(g, font, mouseX, mouseY);
        renderBody(g, font, mouseX, mouseY);
    }

    private void renderHeader(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        int hx = this.x + 1;
        int hy = this.y + 1;
        int hw = this.width - 2;
        int hh = HEADER_HEIGHT - 1;
        g.fill(hx, hy, hx + hw, hy + hh, BeyondDesktopTokens.ELEVATED_BG);
        BeyondDesktopTokens.drawDividerH(g, hx, this.y + HEADER_HEIGHT, hw, BeyondDesktopTokens.BORDER);

        if (this.multiSelect) {
            int cbX = this.x + 4;
            int cbY = this.y + (HEADER_HEIGHT - 8) / 2;
            boolean allSelected = !this.displayRows.isEmpty() && this.selectedRowIds.size() >= this.displayRows.size();
            drawCheckbox(g, cbX, cbY, allSelected);
        }

        int textY = this.y + (HEADER_HEIGHT - 8) / 2;
        int colCount = this.columns.size();
        for (int c = 0; c < colCount; c++) {
            TableColumn col = this.columns.get(c);
            int cx = this.colX[c];
            int cw = this.colW[c];
            boolean hovered = col.sortable()
                    && mouseX >= cx && mouseX < cx + cw
                    && mouseY >= this.y && mouseY < this.y + HEADER_HEIGHT;
            if (hovered) {
                g.fill(cx, hy, cx + cw, hy + hh, BeyondDesktopTokens.ROW_HOVER_BG);
            }
            String headerText = this.cachedHeaders[c];
            int color = (c == this.sortColumnIndex && this.sortOrder != SortOrder.NONE)
                    ? BeyondDesktopTokens.BORDER_ACTIVE
                    : (hovered ? BeyondDesktopTokens.TEXT_PRIMARY : BeyondDesktopTokens.TEXT_SECONDARY);
            int tx = cx + CELL_PAD_X;
            if (col.alignment() == Alignment.RIGHT) {
                int tw = font.width(headerText);
                int indicatorPad = (c == this.sortColumnIndex && this.sortOrder != SortOrder.NONE) ? 8 : 0;
                tx = cx + cw - CELL_PAD_X - indicatorPad - tw;
            } else if (col.alignment() == Alignment.CENTER) {
                tx = cx + (cw - font.width(headerText)) / 2;
            }
            g.text(font, headerText, tx, textY, color, false);

            if (c == this.sortColumnIndex && this.sortOrder != SortOrder.NONE) {
                int arrowX = cx + cw - 8;
                int arrowY = this.y + (HEADER_HEIGHT - 4) / 2;
                drawSortArrow(g, arrowX, arrowY, this.sortOrder == SortOrder.ASC, BeyondDesktopTokens.BORDER_ACTIVE);
            }
            if (c < colCount - 1) {
                BeyondDesktopTokens.drawDividerV(g, cx + cw - 1, hy + 2, Math.max(0, hh - 4), BeyondDesktopTokens.DIVIDER);
            }
        }
    }

    private void renderBody(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        int bodyX = this.x + 1;
        int bodyY = this.y + HEADER_HEIGHT + 1;
        int bodyW = Math.max(0, this.width - 2);
        int bodyH = Math.max(0, this.height - HEADER_HEIGHT - 2);
        if (bodyW <= 0 || bodyH <= 0) {
            return;
        }

        int rowCount = this.displayRows.size();
        if (rowCount == 0) {
            if (!this.emptyMessage.isEmpty()) {
                int ew = font.width(this.emptyMessage);
                g.text(font, this.emptyMessage, bodyX + (bodyW - ew) / 2, bodyY + (bodyH - 8) / 2,
                        BeyondDesktopTokens.TEXT_MUTED, false);
            }
            return;
        }

        boolean needsScroll = needsScrollbar();
        int rowAreaRight = needsScroll ? (this.x + this.width - 1 - SCROLLBAR_WIDTH) : (this.x + this.width - 1);
        int rowAreaW = Math.max(0, rowAreaRight - bodyX);

        g.enableScissor(bodyX, bodyY, bodyX + rowAreaW, bodyY + bodyH);
        int firstRow = this.scrollOffset / this.rowHeight;
        int offsetY = -(this.scrollOffset % this.rowHeight);
        int maxVisible = (bodyH / this.rowHeight) + 2;
        int endRow = Math.min(rowCount, firstRow + maxVisible);
        int colCount = this.columns.size();

        for (int r = firstRow; r < endRow; r++) {
            TableRow row = this.displayRows.get(r);
            int ry = bodyY + (r - firstRow) * this.rowHeight + offsetY;
            if (ry >= bodyY + bodyH) {
                break;
            }
            boolean selected = this.selectedRowIds.contains(row.rowId()) || row.rowId() == this.focusedRowId;
            boolean hovered = mouseX >= bodyX && mouseX < rowAreaRight
                    && mouseY >= Math.max(ry, bodyY) && mouseY < Math.min(ry + this.rowHeight, bodyY + bodyH);

            int bg;
            if (selected) {
                bg = BeyondDesktopTokens.ROW_SELECTED_BG;
            } else if (hovered) {
                bg = BeyondDesktopTokens.ROW_HOVER_BG;
            } else if ((r & 1) == 1) {
                bg = BeyondDesktopTokens.ROW_ALT_BG;
            } else {
                bg = BeyondDesktopTokens.PANEL_BG;
            }
            g.fill(bodyX, ry, rowAreaRight, ry + this.rowHeight, bg);
            if (selected) {
                g.fill(bodyX, ry, bodyX + 2, ry + this.rowHeight, BeyondDesktopTokens.BORDER_ACTIVE);
            }
            BeyondDesktopTokens.drawDividerH(g, bodyX, ry + this.rowHeight - 1, rowAreaW, BeyondDesktopTokens.DIVIDER);

            if (this.multiSelect) {
                int cbX = this.x + 4;
                int cbY = ry + (this.rowHeight - 8) / 2;
                drawCheckbox(g, cbX, cbY, this.selectedRowIds.contains(row.rowId()));
            }

            TableCell[] cells = row.cells();
            String[] cachedRow = this.cachedCellText[r];
            int[] cachedRowW = this.cachedCellWidth[r];
            int textY = ry + (this.rowHeight - 8) / 2;
            int badgeY = ry + (this.rowHeight - BeyondDesktopTokens.BADGE_HEIGHT) / 2;

            for (int c = 0; c < colCount && c < cells.length; c++) {
                TableColumn col = this.columns.get(c);
                TableCell cell = cells[c];
                String display = cachedRow[c];
                int textW = cachedRowW[c];
                int cx = this.colX[c];
                int cw = this.colW[c];

                if (cell.badgeColor() != 0 && cw >= 18) {
                    int bw = textW + (BeyondDesktopTokens.BADGE_PAD_X * 2);
                    int bx = switch (col.alignment()) {
                        case RIGHT -> cx + cw - CELL_PAD_X - bw;
                        case CENTER -> cx + (cw - bw) / 2;
                        default -> cx + CELL_PAD_X;
                    };
                    g.fill(bx, badgeY, bx + bw, badgeY + BeyondDesktopTokens.BADGE_HEIGHT, BeyondDesktopTokens.APP_CANVAS);
                    g.fill(bx, badgeY, bx + bw, badgeY + BeyondDesktopTokens.BADGE_HEIGHT,
                            BeyondDesktopTokens.withAlpha(cell.badgeColor(), BeyondDesktopTokens.BADGE_BG_ALPHA));
                    g.outline(bx, badgeY, bw, BeyondDesktopTokens.BADGE_HEIGHT, cell.badgeColor());
                    g.text(font, display, bx + BeyondDesktopTokens.BADGE_PAD_X, badgeY + 2, cell.textColor(), false);
                } else {
                    int tx = switch (col.alignment()) {
                        case RIGHT -> cx + cw - CELL_PAD_X - textW;
                        case CENTER -> cx + (cw - textW) / 2;
                        default -> cx + CELL_PAD_X;
                    };
                    g.text(font, display, tx, textY, cell.textColor(), false);
                }
            }
        }
        g.disableScissor();

        if (needsScroll) {
            renderScrollbar(g, rowAreaRight, bodyY, SCROLLBAR_WIDTH, bodyH);
        }
    }

    private void renderScrollbar(GuiGraphicsExtractor g, int sx, int sy, int sw, int sh) {
        g.fill(sx, sy, sx + sw, sy + sh, BeyondDesktopTokens.INPUT_BG);
        int totalH = totalContentHeight();
        int maxScroll = Math.max(1, totalH - sh);
        int thumbH = Math.max(14, (int) Math.round((double) sh * sh / Math.max(1, totalH)));
        if (thumbH > sh) {
            thumbH = sh;
        }
        int trackRange = Math.max(0, sh - thumbH);
        int thumbY = sy + (int) Math.round((double) this.scrollOffset * trackRange / maxScroll);
        int thumbColor = this.draggingScrollbar ? BeyondDesktopTokens.BORDER_ACTIVE : BeyondDesktopTokens.BORDER;
        g.fill(sx + 1, thumbY, sx + sw - 1, thumbY + thumbH, thumbColor);
    }

    private static void drawCheckbox(GuiGraphicsExtractor g, int x, int y, boolean checked) {
        g.fill(x, y, x + 8, y + 8, checked ? BeyondDesktopTokens.ROW_SELECTED_BG : BeyondDesktopTokens.INPUT_BG);
        g.outline(x, y, 8, 8, checked ? BeyondDesktopTokens.BORDER_ACTIVE : BeyondDesktopTokens.BORDER);
        if (checked) {
            g.fill(x + 2, y + 2, x + 6, y + 6, BeyondDesktopTokens.BORDER_ACTIVE);
        }
    }

    private static void drawSortArrow(GuiGraphicsExtractor g, int x, int y, boolean ascending, int color) {
        if (ascending) {
            g.fill(x + 2, y, x + 3, y + 1, color);
            g.fill(x + 1, y + 1, x + 4, y + 2, color);
            g.fill(x, y + 2, x + 5, y + 3, color);
        } else {
            g.fill(x, y, x + 5, y + 1, color);
            g.fill(x + 1, y + 1, x + 4, y + 2, color);
            g.fill(x + 2, y + 2, x + 3, y + 3, color);
        }
    }

    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return mouseClicked(event.x(), event.y(), event.button(), event.hasShiftDown(), doubleClick);
    }

    public boolean mouseClicked(double mx, double my, int button, boolean shiftDown, boolean doubleClick) {
        if (button != 0 || mx < this.x || mx >= this.x + this.width || my < this.y || my >= this.y + this.height) {
            return false;
        }
        if (this.layoutDirty) {
            recomputeColumnLayout();
        }

        // Header click: select-all checkbox or sortable column.
        if (my < this.y + HEADER_HEIGHT) {
            if (this.multiSelect && mx < this.x + 1 + CHECKBOX_COL_WIDTH) {
                if (this.displayRows.isEmpty()) {
                    return true;
                }
                if (this.selectedRowIds.size() >= this.displayRows.size()) {
                    this.selectedRowIds.clear();
                } else {
                    for (int i = 0; i < this.displayRows.size(); i++) {
                        this.selectedRowIds.add(this.displayRows.get(i).rowId());
                    }
                }
                notifySelectionChanged();
                return true;
            }
            for (int c = 0; c < this.columns.size(); c++) {
                TableColumn col = this.columns.get(c);
                if (mx >= this.colX[c] && mx < this.colX[c] + this.colW[c]) {
                    if (col.sortable()) {
                        if (this.sortColumnIndex == c) {
                            this.sortOrder = (this.sortOrder == SortOrder.ASC) ? SortOrder.DESC : SortOrder.ASC;
                        } else {
                            this.sortColumnIndex = c;
                            this.sortOrder = SortOrder.ASC;
                        }
                        rebuildDisplayRows();
                        clampScroll();
                        if (this.onSortChanged != null) {
                            this.onSortChanged.accept(col.id(), this.sortOrder);
                        }
                    }
                    return true;
                }
            }
            return true;
        }

        // Scrollbar click / drag start.
        int bodyY = this.y + HEADER_HEIGHT + 1;
        int bodyH = Math.max(0, this.height - HEADER_HEIGHT - 2);
        if (needsScrollbar() && mx >= this.x + this.width - 1 - SCROLLBAR_WIDTH) {
            this.draggingScrollbar = true;
            this.dragStartY = (int) Math.round(my);
            this.dragStartScroll = this.scrollOffset;
            int totalH = totalContentHeight();
            int maxScroll = Math.max(1, totalH - bodyH);
            double ratio = Math.max(0.0, Math.min(1.0, (my - bodyY) / Math.max(1, bodyH)));
            this.scrollOffset = clampInt((int) Math.round(ratio * maxScroll), 0, maxScroll);
            return true;
        }

        // Row hit-test.
        int relY = (int) Math.floor(my) - bodyY + this.scrollOffset;
        int rowIndex = relY / this.rowHeight;
        if (rowIndex < 0 || rowIndex >= this.displayRows.size()) {
            return true;
        }
        TableRow clicked = this.displayRows.get(rowIndex);
        boolean clickedCheckbox = this.multiSelect && mx < this.x + 1 + CHECKBOX_COL_WIDTH;

        if (this.multiSelect && shiftDown && this.lastAnchorRowIndex >= 0 && this.lastAnchorRowIndex < this.displayRows.size()) {
            int start = Math.min(this.lastAnchorRowIndex, rowIndex);
            int end = Math.max(this.lastAnchorRowIndex, rowIndex);
            for (int i = start; i <= end; i++) {
                this.selectedRowIds.add(this.displayRows.get(i).rowId());
            }
            this.focusedRowId = clicked.rowId();
            notifySelectionChanged();
        } else if (clickedCheckbox) {
            if (!this.selectedRowIds.remove(clicked.rowId())) {
                this.selectedRowIds.add(clicked.rowId());
            }
            this.focusedRowId = clicked.rowId();
            this.lastAnchorRowIndex = rowIndex;
            notifySelectionChanged();
        } else {
            this.focusedRowId = clicked.rowId();
            this.lastAnchorRowIndex = rowIndex;
            if (this.multiSelect) {
                this.selectedRowIds.clear();
                this.selectedRowIds.add(clicked.rowId());
                notifySelectionChanged();
            }
        }

        if (this.onRowClick != null) {
            this.onRowClick.accept(clicked.rowId());
        }
        if (doubleClick && this.onRowDoubleClick != null) {
            this.onRowDoubleClick.accept(clicked.rowId());
        }
        return true;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY == 0.0 || !needsScrollbar()) {
            return false;
        }
        if (mouseX < this.x || mouseX >= this.x + this.width || mouseY < this.y || mouseY >= this.y + this.height) {
            return false;
        }
        int step = this.rowHeight * 2;
        this.scrollOffset += (scrollY > 0.0) ? -step : step;
        clampScroll();
        return true;
    }

    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        return mouseDragged(event.y());
    }

    public boolean mouseDragged(double my) {
        if (!this.draggingScrollbar || !needsScrollbar()) {
            return false;
        }
        int bodyH = Math.max(1, this.height - HEADER_HEIGHT - 2);
        int totalH = totalContentHeight();
        int maxScroll = Math.max(1, totalH - bodyH);
        int thumbH = Math.max(14, (int) Math.round((double) bodyH * bodyH / Math.max(1, totalH)));
        int trackRange = Math.max(1, bodyH - thumbH);
        int dy = (int) Math.round(my) - this.dragStartY;
        this.scrollOffset = clampInt(this.dragStartScroll + (int) Math.round((double) dy * maxScroll / trackRange), 0, maxScroll);
        return true;
    }

    public boolean mouseReleased(MouseButtonEvent event) {
        return mouseReleased();
    }

    public boolean mouseReleased() {
        if (this.draggingScrollbar) {
            this.draggingScrollbar = false;
            return true;
        }
        return false;
    }

    private void recomputeColumnLayout() {
        int colCount = this.columns.size();
        this.colX = new int[colCount];
        this.colW = new int[colCount];
        if (colCount == 0) {
            this.layoutDirty = false;
            return;
        }

        int reservedLeft = this.multiSelect ? CHECKBOX_COL_WIDTH : 0;
        int reservedRight = needsScrollbar() ? SCROLLBAR_WIDTH : 0;
        int startX = this.x + 1 + reservedLeft;
        int availW = Math.max(0, this.width - 2 - reservedLeft - reservedRight);

        int totalWeight = 0;
        int minSum = 0;
        for (int i = 0; i < colCount; i++) {
            TableColumn col = this.columns.get(i);
            totalWeight += col.weight();
            minSum += col.minWidth();
        }

        int assigned = 0;
        if (availW >= minSum && totalWeight > 0) {
            int extra = availW - minSum;
            for (int i = 0; i < colCount; i++) {
                TableColumn col = this.columns.get(i);
                int w = col.minWidth() + (int) (((long) extra * col.weight()) / totalWeight);
                this.colW[i] = w;
                assigned += w;
            }
            this.colW[colCount - 1] += (availW - assigned);
        } else {
            for (int i = 0; i < colCount; i++) {
                TableColumn col = this.columns.get(i);
                int w = (totalWeight > 0) ? (int) (((long) availW * col.weight()) / totalWeight) : (availW / colCount);
                this.colW[i] = Math.max(0, w);
                assigned += this.colW[i];
            }
            this.colW[colCount - 1] += (availW - assigned);
        }

        int cx = startX;
        for (int i = 0; i < colCount; i++) {
            this.colX[i] = cx;
            cx += this.colW[i];
        }
        this.layoutDirty = false;
    }

    private void rebuildDisplayRows() {
        this.displayRows.clear();
        this.displayRows.addAll(this.sourceRows);

        if (this.sortColumnIndex >= 0 && this.sortColumnIndex < this.columns.size() && this.sortOrder != SortOrder.NONE) {
            final int colIdx = this.sortColumnIndex;
            final boolean asc = (this.sortOrder == SortOrder.ASC);
            this.displayRows.sort((a, b) -> {
                int cmp = compareRows(a, b, colIdx);
                return asc ? cmp : -cmp;
            });
        }
        this.layoutDirty = true;
        this.textCacheDirty = true;
    }

    private static int compareRows(TableRow a, TableRow b, int colIdx) {
        long[] keysA = a.numericSortKeys();
        long[] keysB = b.numericSortKeys();
        if (keysA != null && keysB != null && colIdx < keysA.length && colIdx < keysB.length) {
            int cmp = Long.compare(keysA[colIdx], keysB[colIdx]);
            if (cmp != 0) {
                return cmp;
            }
        }
        String sa = (colIdx < a.cells().length) ? a.cells()[colIdx].text() : "";
        String sb = (colIdx < b.cells().length) ? b.cells()[colIdx].text() : "";
        int cmp = sa.compareToIgnoreCase(sb);
        if (cmp != 0) {
            return cmp;
        }
        return Long.compare(a.rowId(), b.rowId());
    }

    private void rebuildTextCache(Font font) {
        this.cachedFont = font;
        int colCount = this.columns.size();
        this.cachedHeaders = new String[colCount];
        for (int c = 0; c < colCount; c++) {
            int maxW = Math.max(4, this.colW[c] - (CELL_PAD_X * 2) - (c == this.sortColumnIndex ? 8 : 0));
            String raw = this.columns.get(c).header();
            this.cachedHeaders[c] = (font.width(raw) <= maxW) ? raw : font.plainSubstrByWidth(raw, maxW);
        }

        int rowCount = this.displayRows.size();
        this.cachedCellText = new String[rowCount][colCount];
        this.cachedCellWidth = new int[rowCount][colCount];
        for (int r = 0; r < rowCount; r++) {
            TableCell[] cells = this.displayRows.get(r).cells();
            for (int c = 0; c < colCount; c++) {
                if (c >= cells.length) {
                    this.cachedCellText[r][c] = "";
                    this.cachedCellWidth[r][c] = 0;
                    continue;
                }
                TableCell cell = cells[c];
                int pad = (cell.badgeColor() != 0)
                        ? (CELL_PAD_X * 2) + (BeyondDesktopTokens.BADGE_PAD_X * 2)
                        : (CELL_PAD_X * 2);
                int maxW = Math.max(4, this.colW[c] - pad);
                String raw = cell.text();
                String clipped = (font.width(raw) <= maxW) ? raw : font.plainSubstrByWidth(raw, maxW);
                this.cachedCellText[r][c] = clipped;
                this.cachedCellWidth[r][c] = font.width(clipped);
            }
        }
        this.textCacheDirty = false;
    }

    private void pruneStaleSelection() {
        if (this.selectedRowIds.isEmpty() && this.focusedRowId == -1L) {
            return;
        }
        boolean focusedFound = false;
        Set<Long> valid = new LinkedHashSet<>(this.sourceRows.size());
        for (int i = 0; i < this.sourceRows.size(); i++) {
            long id = this.sourceRows.get(i).rowId();
            valid.add(id);
            if (id == this.focusedRowId) {
                focusedFound = true;
            }
        }
        boolean changed = this.selectedRowIds.retainAll(valid);
        if (!focusedFound && this.focusedRowId != -1L) {
            this.focusedRowId = -1L;
            this.lastAnchorRowIndex = -1;
        }
        if (changed) {
            notifySelectionChanged();
        }
    }

    private boolean needsScrollbar() {
        int bodyH = Math.max(0, this.height - HEADER_HEIGHT - 2);
        return totalContentHeight() > bodyH;
    }

    private int totalContentHeight() {
        return this.displayRows.size() * this.rowHeight;
    }

    private void clampScroll() {
        int bodyH = Math.max(0, this.height - HEADER_HEIGHT - 2);
        int maxScroll = Math.max(0, totalContentHeight() - bodyH);
        this.scrollOffset = clampInt(this.scrollOffset, 0, maxScroll);
    }

    private void notifySelectionChanged() {
        if (this.onSelectionChanged != null) {
            this.onSelectionChanged.run();
        }
    }

    private static int clampInt(int value, int min, int max) {
        if (value < min) {
            return min;
        }
        if (value > max) {
            return max;
        }
        return value;
    }
}
