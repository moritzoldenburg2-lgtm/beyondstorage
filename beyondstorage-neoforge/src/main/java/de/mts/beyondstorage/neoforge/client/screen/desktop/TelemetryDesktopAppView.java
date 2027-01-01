package de.mts.beyondstorage.neoforge.client.screen.desktop;

import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.client.ui.desktop.BeyondDesktopTokens;
import de.mts.beyondstorage.neoforge.client.ui.desktop.DesktopViewportLayout;
import de.mts.beyondstorage.neoforge.client.ui.desktop.EnterpriseDataTable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import org.jspecify.annotations.Nullable;

/**
 * Live datacenter telemetry desktop dashboard for BeyondOS.
 *
 * <p>Displays top KPI cards, a sortable Fabric Links {@link EnterpriseDataTable}, and side-by-side
 * Switch PoE Budgets and Rack Thermals summary panels with crisp horizontal utilization bars. All
 * strings are pre-formatted on snapshot updates so steady-state {@link #render} performs zero
 * heap allocations.
 */
public final class TelemetryDesktopAppView {
    private static final int KPI_COUNT = 5;
    private static final int KPI_HEIGHT = 38;
    private static final int SECTION_HEADER_H = 16;
    private static final int BAR_ROW_HEIGHT = 24;
    private static final int SCROLLBAR_WIDTH = 5;
    private static final int GAP = 5;

    private static final List<EnterpriseDataTable.TableColumn> LINK_COLUMNS = List.of(
            new EnterpriseDataTable.TableColumn("link", "LINK", 4, 58, EnterpriseDataTable.Alignment.LEFT, true),
            new EnterpriseDataTable.TableColumn("speed", "SPEED", 2, 36, EnterpriseDataTable.Alignment.RIGHT, true),
            new EnterpriseDataTable.TableColumn("util", "UTIL %", 2, 34, EnterpriseDataTable.Alignment.RIGHT, true),
            new EnterpriseDataTable.TableColumn("vlan", "VLAN", 1, 28, EnterpriseDataTable.Alignment.CENTER, true),
            new EnterpriseDataTable.TableColumn("poe", "POE", 2, 38, EnterpriseDataTable.Alignment.RIGHT, true),
            new EnterpriseDataTable.TableColumn("status", "STATUS", 2, 36, EnterpriseDataTable.Alignment.CENTER, true)
    );

    private static final List<EnterpriseDataTable.TableColumn> NIC_COLUMNS = List.of(
            new EnterpriseDataTable.TableColumn("device", "DEVICE", 3, 56, EnterpriseDataTable.Alignment.LEFT, true),
            new EnterpriseDataTable.TableColumn("role", "ROLE", 2, 34, EnterpriseDataTable.Alignment.CENTER, true),
            new EnterpriseDataTable.TableColumn("ports", "PORTS", 1, 30, EnterpriseDataTable.Alignment.CENTER, true),
            new EnterpriseDataTable.TableColumn("media", "MEDIA", 4, 62, EnterpriseDataTable.Alignment.LEFT, true),
            new EnterpriseDataTable.TableColumn("maxspd", "MAX SPD", 2, 38, EnterpriseDataTable.Alignment.RIGHT, true),
            new EnterpriseDataTable.TableColumn("aggbw", "AGG BW", 2, 38, EnterpriseDataTable.Alignment.RIGHT, true),
            new EnterpriseDataTable.TableColumn("state", "STATE", 2, 38, EnterpriseDataTable.Alignment.CENTER, true)
    );

    public enum LinkStatus {
        UP("UP", BeyondDesktopTokens.STATUS_ONLINE),
        DEGRADED("DEG", BeyondDesktopTokens.STATUS_WARN),
        DOWN("DOWN", BeyondDesktopTokens.STATUS_ERROR),
        STP_BLOCKED("STP BLK", BeyondDesktopTokens.STATUS_WARN);

        private final String label;
        private final int color;

        LinkStatus(String label, int color) {
            this.label = label;
            this.color = color;
        }

        public String label() {
            return this.label;
        }

        public int color() {
            return this.color;
        }
    }

    public record KpiSnapshotVm(
            double totalThroughputGbps,
            double maxEdgeUtilPct,
            long activePoeDrawFePerTick,
            long totalPoeBudgetFePerTick,
            float upsChargePct,
            long upsAutonomySeconds,
            int peakRackHeatHu,
            int maxRackHeatHu
    ) {
        public static final KpiSnapshotVm ZERO = new KpiSnapshotVm(0.0, 0.0, 0L, 0L, 0.0f, 0L, 0, 0);
    }

    public record FabricLinkVm(
            long linkId,
            String linkLabel,
            String speedLabel,
            long speedMbps,
            double utilPct,
            int vlanId,
            long poeFePerTick,
            LinkStatus status
    ) {
    }

    public record NicInventoryVm(
            long deviceId,
            String deviceName,
            String roleLabel,
            String portsUsedTotal,
            String mediaSummary,
            String maxSpeedLabel,
            long maxSpeedMbps,
            String aggregateBwLabel,
            long aggregateBwMbps,
            String statusLabel,
            int statusColor
    ) {
    }

    public record SwitchPoeBudgetVm(
            long switchId,
            String switchName,
            String modelLabel,
            long drawFePerTick,
            long budgetFePerTick,
            int activePorts,
            int totalPorts
    ) {
        public double ratio() {
            return (this.budgetFePerTick > 0L)
                    ? Math.max(0.0, Math.min(1.0, (double) this.drawFePerTick / this.budgetFePerTick))
                    : 0.0;
        }
    }

    public record RackThermalVm(
            long rackId,
            String rackLabel,
            int heatHu,
            int maxHeatHu,
            int coolingCapacityHu,
            boolean activeCooling,
            boolean thermalAlert
    ) {
        public double ratio() {
            return (this.maxHeatHu > 0)
                    ? Math.max(0.0, Math.min(1.0, (double) this.heatHu / this.maxHeatHu))
                    : 0.0;
        }
    }

    public record TelemetrySnapshotVm(
            KpiSnapshotVm kpi,
            List<FabricLinkVm> links,
            List<SwitchPoeBudgetVm> switchPoeBudgets,
            List<RackThermalVm> rackThermals,
            List<NicInventoryVm> nicInventory
    ) {
        public TelemetrySnapshotVm {
            nicInventory = (nicInventory == null) ? Collections.emptyList() : nicInventory;
        }

        public TelemetrySnapshotVm(
                KpiSnapshotVm kpi,
                List<FabricLinkVm> links,
                List<SwitchPoeBudgetVm> switchPoeBudgets,
                List<RackThermalVm> rackThermals
        ) {
            this(kpi, links, switchPoeBudgets, rackThermals, Collections.emptyList());
        }

        public static final TelemetrySnapshotVm EMPTY = new TelemetrySnapshotVm(
                KpiSnapshotVm.ZERO,
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList()
        );
    }

    public interface Listener {
        default void onSelectLink(long linkId) {
        }

        default void onSelectSwitch(long switchId) {
        }

        default void onSelectRack(long rackId) {
        }

        default void onRefreshRequested() {
        }
    }

    private static final class CachedBarRow {
        final long entityId;
        final String leftLabel;
        final String rightValue;
        final String badgeText;
        final int badgeColor;
        final double ratio;
        final int barColor;
        String clippedLeft = "";
        int cachedWidth = -1;

        CachedBarRow(
                long entityId,
                String leftLabel,
                String rightValue,
                String badgeText,
                int badgeColor,
                double ratio,
                int barColor
        ) {
            this.entityId = entityId;
            this.leftLabel = leftLabel;
            this.rightValue = rightValue;
            this.badgeText = badgeText;
            this.badgeColor = badgeColor;
            this.ratio = ratio;
            this.barColor = barColor;
        }
    }

    private static final class CachedKpi {
        String label = "";
        String value = "";
        String subValue = "";
        double ratio;
        int accent = BeyondDesktopTokens.BORDER_ACTIVE;
    }

    public static final int MODE_LINKS = 0;
    public static final int MODE_NIC_INVENTORY = 1;

    private DesktopViewportLayout.Rect bounds = new DesktopViewportLayout.Rect(0, 0, 0, 0);
    private DesktopViewportLayout.Rect poePanelRect = new DesktopViewportLayout.Rect(0, 0, 0, 0);
    private DesktopViewportLayout.Rect thermalPanelRect = new DesktopViewportLayout.Rect(0, 0, 0, 0);
    private DesktopViewportLayout.Rect refreshBtnRect = new DesktopViewportLayout.Rect(0, 0, 0, 0);
    private DesktopViewportLayout.Rect tabLinksRect = new DesktopViewportLayout.Rect(0, 0, 0, 0);
    private DesktopViewportLayout.Rect tabNicRect = new DesktopViewportLayout.Rect(0, 0, 0, 0);
    private boolean visible = true;
    private int activeTableMode = MODE_LINKS;

    private final EnterpriseDataTable linksTable = new EnterpriseDataTable();
    private final EnterpriseDataTable nicTable = new EnterpriseDataTable();
    private final CachedKpi[] kpis = new CachedKpi[KPI_COUNT];
    private final List<CachedBarRow> poeRows = new ArrayList<>();
    private final List<CachedBarRow> thermalRows = new ArrayList<>();

    private int poeScrollOffset;
    private int thermalScrollOffset;
    private String linkCountBadge = "0";
    private String nicCountBadge = "0";
    private String poeCountBadge = "0";
    private String thermalCountBadge = "0";
    private boolean layoutDirty = true;
    private boolean textClipDirty = true;
    private @Nullable Font cachedFont;
    private @Nullable Listener listener;

    private static final String HDR_LINKS = "FABRIC LINKS";
    private static final String HDR_NIC_INV = "NIC & PORT INVENTORY";
    private static final String HDR_POE = "SWITCH POE BUDGETS";
    private static final String HDR_THERMAL = "RACK THERMALS";
    private static final String BTN_REFRESH = "REFRESH";
    private static final String EMPTY_POE = "No PoE switches reported";
    private static final String EMPTY_THERMAL = "No rack thermals reported";

    public TelemetryDesktopAppView() {
        for (int i = 0; i < KPI_COUNT; i++) {
            this.kpis[i] = new CachedKpi();
        }
        this.kpis[0].label = "THROUGHPUT";
        this.kpis[1].label = "MAX EDGE UTIL";
        this.kpis[2].label = "POE DRAW";
        this.kpis[3].label = "UPS AUTONOMY";
        this.kpis[4].label = "PEAK HEAT";

        this.linksTable.setColumns(LINK_COLUMNS);
        this.linksTable.setRowHeight(15);
        this.linksTable.setEmptyMessage("No active fabric links");
        this.linksTable.setOnRowClick(id -> {
            if (this.listener != null) {
                this.listener.onSelectLink(id);
            }
        });

        this.nicTable.setColumns(NIC_COLUMNS);
        this.nicTable.setRowHeight(15);
        this.nicTable.setEmptyMessage("No network devices reported");
        this.nicTable.setOnRowClick(id -> {
            if (this.listener != null) {
                this.listener.onSelectSwitch(id);
            }
        });
        applyKpiCache(KpiSnapshotVm.ZERO);
    }

    public int getActiveTableMode() {
        return this.activeTableMode;
    }

    public void setActiveTableMode(int mode) {
        this.activeTableMode = (mode == MODE_NIC_INVENTORY) ? MODE_NIC_INVENTORY : MODE_LINKS;
    }

    public void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
    }

    public void setBounds(DesktopViewportLayout.Rect rect) {
        if (rect != null) {
            setBounds(rect.x(), rect.y(), rect.w(), rect.h());
        }
    }

    public void setBounds(int x, int y, int width, int height) {
        DesktopViewportLayout.Rect next = new DesktopViewportLayout.Rect(x, y, Math.max(0, width), Math.max(0, height));
        if (!this.bounds.equals(next)) {
            this.bounds = next;
            this.layoutDirty = true;
            this.textClipDirty = true;
        }
    }

    public void setSnapshot(TelemetrySnapshotVm snapshot) {
        TelemetrySnapshotVm safe = (snapshot != null) ? snapshot : TelemetrySnapshotVm.EMPTY;
        applyKpiCache(safe.kpi());
        rebuildLinksTable(safe.links());
        rebuildNicTable(safe.nicInventory());
        rebuildPoeRows(safe.switchPoeBudgets());
        rebuildThermalRows(safe.rackThermals());
        this.linkCountBadge = Integer.toString(safe.links().size());
        this.nicCountBadge = Integer.toString(safe.nicInventory().size());
        this.poeCountBadge = Integer.toString(safe.switchPoeBudgets().size());
        this.thermalCountBadge = Integer.toString(safe.rackThermals().size());
        this.textClipDirty = true;
        clampScrolls();
    }

    public void render(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        if (!this.visible || this.bounds.w() < 20 || this.bounds.h() < 20) {
            return;
        }
        if (this.layoutDirty) {
            recomputeLayout();
        }
        if (this.textClipDirty || this.cachedFont != font) {
            rebuildTextClipCache(font);
        }

        g.fill(this.bounds.x(), this.bounds.y(), this.bounds.right(), this.bounds.bottom(), BeyondDesktopTokens.APP_CANVAS);

        renderKpiStrip(g, font);
        renderLinksSection(g, font, mouseX, mouseY);
        renderBarPanel(g, font, this.poePanelRect, HDR_POE, this.poeCountBadge, BeyondDesktopTokens.STATUS_POE,
                this.poeRows, this.poeScrollOffset, EMPTY_POE, mouseX, mouseY);
        renderBarPanel(g, font, this.thermalPanelRect, HDR_THERMAL, this.thermalCountBadge, BeyondDesktopTokens.STATUS_WARN,
                this.thermalRows, this.thermalScrollOffset, EMPTY_THERMAL, mouseX, mouseY);
    }

    private void renderKpiStrip(GuiGraphicsExtractor g, Font font) {
        int x = this.bounds.x() + 5;
        int y = this.bounds.y() + 5;
        int availW = Math.max(0, this.bounds.w() - 10);
        int gapTotal = GAP * (KPI_COUNT - 1);
        int baseCardW = Math.max(24, (availW - gapTotal) / KPI_COUNT);
        int curX = x;

        for (int i = 0; i < KPI_COUNT; i++) {
            int cw = (i == KPI_COUNT - 1) ? Math.max(24, (x + availW) - curX) : baseCardW;
            CachedKpi card = this.kpis[i];
            BeyondDesktopTokens.drawChamferedBox(g, curX, y, cw, KPI_HEIGHT, BeyondDesktopTokens.PANEL_BG, BeyondDesktopTokens.BORDER);
            g.fill(curX + 1, y + 2, curX + 3, y + KPI_HEIGHT - 2, card.accent);

            int textX = curX + 6;
            int maxTextW = Math.max(10, cw - 9);
            g.text(font, clipToWidth(font, card.label, maxTextW), textX, y + 4, BeyondDesktopTokens.TEXT_MUTED, false);
            g.text(font, clipToWidth(font, card.value, maxTextW), textX, y + 14, BeyondDesktopTokens.TEXT_PRIMARY, false);

            int barY = y + KPI_HEIGHT - 9;
            BeyondDesktopTokens.drawProgressBar(g, textX, barY, maxTextW - 1, 5, card.ratio, card.accent);
            if (!card.subValue.isEmpty() && maxTextW >= 54) {
                int sw = font.width(card.subValue);
                if (sw < maxTextW - 2) {
                    g.text(font, card.subValue, textX + maxTextW - sw - 1, y + 23, BeyondDesktopTokens.TEXT_SECONDARY, false);
                }
            }
            curX += cw + GAP;
        }
    }

    private void renderLinksSection(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        int hx = this.linksTable.getX();
        int hy = this.linksTable.getY() - SECTION_HEADER_H;
        int hw = this.linksTable.getWidth();
        if (hw < 16 || hy < this.bounds.y()) {
            return;
        }

        g.fill(hx, hy, hx + hw, hy + SECTION_HEADER_H, BeyondDesktopTokens.SIDEBAR_BG);
        g.outline(hx, hy, hw, SECTION_HEADER_H, BeyondDesktopTokens.BORDER);

        boolean linksActive = (this.activeTableMode == MODE_LINKS);
        drawModeTab(g, font, this.tabLinksRect, HDR_LINKS, this.linkCountBadge,
                linksActive, BeyondDesktopTokens.STATUS_L3, mouseX, mouseY);
        drawModeTab(g, font, this.tabNicRect, HDR_NIC_INV, this.nicCountBadge,
                !linksActive, BeyondDesktopTokens.STATUS_HIGH_SPEED, mouseX, mouseY);

        if (!this.refreshBtnRect.isEmpty()) {
            boolean hovered = this.refreshBtnRect.contains(mouseX, mouseY);
            g.fill(this.refreshBtnRect.x(), this.refreshBtnRect.y(), this.refreshBtnRect.right(), this.refreshBtnRect.bottom(),
                    hovered ? BeyondDesktopTokens.ROW_HOVER_BG : BeyondDesktopTokens.ELEVATED_BG);
            g.outline(this.refreshBtnRect.x(), this.refreshBtnRect.y(), this.refreshBtnRect.w(), this.refreshBtnRect.h(),
                    hovered ? BeyondDesktopTokens.BORDER_ACTIVE : BeyondDesktopTokens.BORDER);
            int lw = font.width(BTN_REFRESH);
            g.text(font, BTN_REFRESH,
                    this.refreshBtnRect.x() + (this.refreshBtnRect.w() - lw) / 2,
                    this.refreshBtnRect.y() + 2,
                    hovered ? BeyondDesktopTokens.TEXT_PRIMARY : BeyondDesktopTokens.TEXT_SECONDARY,
                    false);
        }

        if (linksActive) {
            this.linksTable.render(g, font, mouseX, mouseY);
        } else {
            this.nicTable.render(g, font, mouseX, mouseY);
        }
    }

    private static void drawModeTab(
            GuiGraphicsExtractor g,
            Font font,
            DesktopViewportLayout.Rect rect,
            String label,
            String badge,
            boolean active,
            int accent,
            int mouseX,
            int mouseY
    ) {
        if (rect.isEmpty()) {
            return;
        }
        boolean hovered = rect.contains(mouseX, mouseY);
        int bg = active ? BeyondDesktopTokens.withAlpha(accent, 0x33)
                : (hovered ? BeyondDesktopTokens.ROW_HOVER_BG : BeyondDesktopTokens.ELEVATED_BG);
        int border = active ? accent : (hovered ? BeyondDesktopTokens.BORDER_ACTIVE : BeyondDesktopTokens.BORDER);
        g.fill(rect.x(), rect.y(), rect.right(), rect.bottom(), bg);
        g.outline(rect.x(), rect.y(), rect.w(), rect.h(), border);
        int tx = rect.x() + 4;
        int ty = rect.y() + 2;
        g.text(font, label, tx, ty, active ? BeyondDesktopTokens.TEXT_PRIMARY : BeyondDesktopTokens.TEXT_SECONDARY, false);
        int bx = tx + font.width(label) + 4;
        if (bx + font.width(badge) + 4 <= rect.right()) {
            g.text(font, badge, bx, ty, accent, false);
        }
    }

    private void renderBarPanel(
            GuiGraphicsExtractor g,
            Font font,
            DesktopViewportLayout.Rect panel,
            String title,
            String countBadge,
            int accentColor,
            List<CachedBarRow> rows,
            int scrollOffset,
            String emptyMsg,
            int mouseX,
            int mouseY
    ) {
        if (panel.w() < 24 || panel.h() < SECTION_HEADER_H + 8) {
            return;
        }
        BeyondDesktopTokens.drawFlatPanel(g, panel.x(), panel.y(), panel.w(), panel.h(),
                BeyondDesktopTokens.PANEL_BG, BeyondDesktopTokens.BORDER);

        // Panel header bar.
        g.fill(panel.x() + 1, panel.y() + 1, panel.right() - 1, panel.y() + SECTION_HEADER_H, BeyondDesktopTokens.ELEVATED_BG);
        BeyondDesktopTokens.drawDividerH(g, panel.x() + 1, panel.y() + SECTION_HEADER_H, panel.w() - 2, BeyondDesktopTokens.BORDER);
        g.fill(panel.x() + 1, panel.y() + 1, panel.x() + 3, panel.y() + SECTION_HEADER_H, accentColor);
        g.text(font, title, panel.x() + 6, panel.y() + 4, BeyondDesktopTokens.TEXT_PRIMARY, false);
        BeyondDesktopTokens.drawBadgeRight(g, font, panel.right() - 4, panel.y() + 2, countBadge, accentColor);

        int bodyX = panel.x() + 1;
        int bodyY = panel.y() + SECTION_HEADER_H + 1;
        int bodyW = Math.max(0, panel.w() - 2);
        int bodyH = Math.max(0, panel.h() - SECTION_HEADER_H - 2);
        if (rows.isEmpty()) {
            int ew = font.width(emptyMsg);
            g.text(font, emptyMsg, bodyX + Math.max(4, (bodyW - ew) / 2), bodyY + Math.max(4, (bodyH - 8) / 2),
                    BeyondDesktopTokens.TEXT_MUTED, false);
            return;
        }

        int totalH = rows.size() * BAR_ROW_HEIGHT;
        boolean needsScroll = totalH > bodyH;
        int areaRight = needsScroll ? (bodyX + bodyW - SCROLLBAR_WIDTH) : (bodyX + bodyW);
        int areaW = Math.max(0, areaRight - bodyX);

        g.enableScissor(bodyX, bodyY, areaRight, bodyY + bodyH);
        int first = scrollOffset / BAR_ROW_HEIGHT;
        int offsetY = -(scrollOffset % BAR_ROW_HEIGHT);
        int maxVis = (bodyH / BAR_ROW_HEIGHT) + 2;
        int end = Math.min(rows.size(), first + maxVis);

        for (int i = first; i < end; i++) {
            CachedBarRow row = rows.get(i);
            int ry = bodyY + (i - first) * BAR_ROW_HEIGHT + offsetY;
            if (ry >= bodyY + bodyH) {
                break;
            }
            boolean hovered = mouseX >= bodyX && mouseX < areaRight
                    && mouseY >= Math.max(ry, bodyY) && mouseY < Math.min(ry + BAR_ROW_HEIGHT, bodyY + bodyH);
            int bg = hovered ? BeyondDesktopTokens.ROW_HOVER_BG
                    : ((i & 1) == 1 ? BeyondDesktopTokens.ROW_ALT_BG : BeyondDesktopTokens.PANEL_BG);
            g.fill(bodyX, ry, areaRight, ry + BAR_ROW_HEIGHT, bg);
            BeyondDesktopTokens.drawDividerH(g, bodyX, ry + BAR_ROW_HEIGHT - 1, areaW, BeyondDesktopTokens.DIVIDER);

            int rightEdge = areaRight - 4;
            if (!row.badgeText.isEmpty()) {
                rightEdge = BeyondDesktopTokens.drawBadgeRight(g, font, rightEdge, ry + 2, row.badgeText, row.badgeColor);
            }
            int vw = font.width(row.rightValue);
            g.text(font, row.rightValue, rightEdge - vw, ry + 4, BeyondDesktopTokens.TEXT_SECONDARY, false);
            g.text(font, row.clippedLeft, bodyX + 4, ry + 4, BeyondDesktopTokens.TEXT_PRIMARY, false);

            BeyondDesktopTokens.drawProgressBar(g, bodyX + 4, ry + 14, Math.max(4, areaW - 8), 6, row.ratio, row.barColor);
        }
        g.disableScissor();

        if (needsScroll) {
            int sx = areaRight;
            g.fill(sx, bodyY, sx + SCROLLBAR_WIDTH, bodyY + bodyH, BeyondDesktopTokens.INPUT_BG);
            int maxScroll = Math.max(1, totalH - bodyH);
            int thumbH = Math.max(12, (int) Math.round((double) bodyH * bodyH / Math.max(1, totalH)));
            if (thumbH > bodyH) {
                thumbH = bodyH;
            }
            int thumbY = bodyY + (int) Math.round((double) scrollOffset * Math.max(0, bodyH - thumbH) / maxScroll);
            g.fill(sx + 1, thumbY, sx + SCROLLBAR_WIDTH - 1, thumbY + thumbH, BeyondDesktopTokens.BORDER);
        }
    }

    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return mouseClicked(event.x(), event.y(), event.button(), event.hasShiftDown(), doubleClick);
    }

    public boolean mouseClicked(double mx, double my, int button, boolean shiftDown, boolean doubleClick) {
        if (!this.visible || button != 0 || !this.bounds.contains(mx, my)) {
            return false;
        }
        if (this.tabLinksRect.contains(mx, my)) {
            this.activeTableMode = MODE_LINKS;
            return true;
        }
        if (this.tabNicRect.contains(mx, my)) {
            this.activeTableMode = MODE_NIC_INVENTORY;
            return true;
        }
        if (this.refreshBtnRect.contains(mx, my)) {
            if (this.listener != null) {
                this.listener.onRefreshRequested();
            }
            return true;
        }
        EnterpriseDataTable activeTable = (this.activeTableMode == MODE_LINKS) ? this.linksTable : this.nicTable;
        if (activeTable.mouseClicked(mx, my, button, shiftDown, doubleClick)) {
            return true;
        }
        if (this.poePanelRect.contains(mx, my)) {
            int idx = hitTestBarRow(this.poePanelRect, my, this.poeScrollOffset, this.poeRows.size());
            if (idx >= 0 && this.listener != null) {
                this.listener.onSelectSwitch(this.poeRows.get(idx).entityId);
            }
            return true;
        }
        if (this.thermalPanelRect.contains(mx, my)) {
            int idx = hitTestBarRow(this.thermalPanelRect, my, this.thermalScrollOffset, this.thermalRows.size());
            if (idx >= 0 && this.listener != null) {
                this.listener.onSelectRack(this.thermalRows.get(idx).entityId);
            }
            return true;
        }
        return false;
    }

    public boolean mouseReleased(MouseButtonEvent event) {
        boolean a = this.linksTable.mouseReleased();
        boolean b = this.nicTable.mouseReleased();
        return a || b;
    }

    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        return (this.activeTableMode == MODE_LINKS)
                ? this.linksTable.mouseDragged(event.y())
                : this.nicTable.mouseDragged(event.y());
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!this.visible || scrollY == 0.0) {
            return false;
        }
        EnterpriseDataTable activeTable = (this.activeTableMode == MODE_LINKS) ? this.linksTable : this.nicTable;
        if (activeTable.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
            return true;
        }
        if (this.poePanelRect.contains(mouseX, mouseY)) {
            this.poeScrollOffset += (scrollY > 0.0) ? -BAR_ROW_HEIGHT : BAR_ROW_HEIGHT;
            clampScrolls();
            return true;
        }
        if (this.thermalPanelRect.contains(mouseX, mouseY)) {
            this.thermalScrollOffset += (scrollY > 0.0) ? -BAR_ROW_HEIGHT : BAR_ROW_HEIGHT;
            clampScrolls();
            return true;
        }
        return false;
    }

    private int hitTestBarRow(DesktopViewportLayout.Rect panel, double my, int scrollOffset, int count) {
        int bodyY = panel.y() + SECTION_HEADER_H + 1;
        int bodyH = Math.max(0, panel.h() - SECTION_HEADER_H - 2);
        if (my < bodyY || my >= bodyY + bodyH) {
            return -1;
        }
        int idx = ((int) Math.floor(my) - bodyY + scrollOffset) / BAR_ROW_HEIGHT;
        return (idx >= 0 && idx < count) ? idx : -1;
    }

    private void recomputeLayout() {
        int x = this.bounds.x() + 5;
        int y = this.bounds.y() + 5;
        int w = Math.max(0, this.bounds.w() - 10);
        int h = Math.max(0, this.bounds.h() - 10);

        int afterKpiY = y + KPI_HEIGHT + GAP;
        int remH = Math.max(0, (y + h) - afterKpiY);

        int bottomH = Math.max(54, Math.min(104, (remH * 2) / 5));
        int linksTotalH = Math.max(SECTION_HEADER_H + 34, remH - bottomH - GAP);
        if (linksTotalH + bottomH + GAP > remH) {
            bottomH = Math.max(0, remH - linksTotalH - GAP);
        }

        int tableY = afterKpiY + SECTION_HEADER_H;
        int tableH = Math.max(18, linksTotalH - SECTION_HEADER_H);
        this.linksTable.setBounds(x, tableY, w, tableH);
        this.nicTable.setBounds(x, tableY, w, tableH);

        int tabY = afterKpiY + 2;
        int tabH = 12;
        int linksTabW = 86;
        int nicTabW = 128;
        this.tabLinksRect = new DesktopViewportLayout.Rect(x + 2, tabY, linksTabW, tabH);
        this.tabNicRect = new DesktopViewportLayout.Rect(x + 2 + linksTabW + 3, tabY, nicTabW, tabH);

        int btnW = 48;
        this.refreshBtnRect = new DesktopViewportLayout.Rect(x + w - btnW - 2, afterKpiY + 2, btnW, 12);

        int botY = afterKpiY + linksTotalH + GAP;
        if (w >= 300) {
            int halfW = (w - GAP) / 2;
            this.poePanelRect = new DesktopViewportLayout.Rect(x, botY, halfW, bottomH);
            this.thermalPanelRect = new DesktopViewportLayout.Rect(x + halfW + GAP, botY, Math.max(0, w - halfW - GAP), bottomH);
        } else {
            int splitH = Math.max(0, (bottomH - GAP) / 2);
            this.poePanelRect = new DesktopViewportLayout.Rect(x, botY, w, splitH);
            this.thermalPanelRect = new DesktopViewportLayout.Rect(x, botY + splitH + GAP, w, Math.max(0, bottomH - splitH - GAP));
        }

        this.layoutDirty = false;
        this.textClipDirty = true;
        clampScrolls();
    }

    private void applyKpiCache(KpiSnapshotVm kpi) {
        this.kpis[0].value = String.format(Locale.ROOT, "%.1f Gbps", Math.max(0.0, kpi.totalThroughputGbps()));
        this.kpis[0].subValue = "";
        this.kpis[0].ratio = Math.min(1.0, Math.max(0.0, kpi.totalThroughputGbps() / 400.0));
        this.kpis[0].accent = BeyondDesktopTokens.STATUS_HIGH_SPEED;

        double edgePct = Math.max(0.0, Math.min(100.0, kpi.maxEdgeUtilPct()));
        this.kpis[1].value = String.format(Locale.ROOT, "%.1f%%", edgePct);
        this.kpis[1].subValue = "";
        this.kpis[1].ratio = edgePct / 100.0;
        this.kpis[1].accent = utilColor(edgePct / 100.0);

        double poeRatio = (kpi.totalPoeBudgetFePerTick() > 0L)
                ? Math.max(0.0, Math.min(1.0, (double) kpi.activePoeDrawFePerTick() / kpi.totalPoeBudgetFePerTick()))
                : 0.0;
        this.kpis[2].value = UiNumberFormatter.formatFeShortPair(kpi.activePoeDrawFePerTick(), kpi.totalPoeBudgetFePerTick()) + "/t";
        this.kpis[2].subValue = "";
        this.kpis[2].ratio = poeRatio;
        this.kpis[2].accent = poeRatio >= 0.90 ? BeyondDesktopTokens.STATUS_ERROR
                : (poeRatio >= 0.75 ? BeyondDesktopTokens.STATUS_WARN : BeyondDesktopTokens.STATUS_POE);

        float upsPct = Math.max(0.0f, Math.min(100.0f, kpi.upsChargePct()));
        String autoStr = UiNumberFormatter.formatDurationTicks(kpi.upsAutonomySeconds() * 20L);
        this.kpis[3].value = Math.round(upsPct) + "% | " + autoStr;
        this.kpis[3].subValue = "";
        this.kpis[3].ratio = upsPct / 100.0;
        this.kpis[3].accent = upsPct <= 20.0f ? BeyondDesktopTokens.STATUS_ERROR
                : (upsPct <= 45.0f ? BeyondDesktopTokens.STATUS_WARN : BeyondDesktopTokens.STATUS_ONLINE);

        double heatRatio = (kpi.maxRackHeatHu() > 0)
                ? Math.max(0.0, Math.min(1.0, (double) kpi.peakRackHeatHu() / kpi.maxRackHeatHu()))
                : 0.0;
        this.kpis[4].value = kpi.peakRackHeatHu() + " / " + kpi.maxRackHeatHu() + " HU";
        this.kpis[4].subValue = "";
        this.kpis[4].ratio = heatRatio;
        this.kpis[4].accent = utilColor(heatRatio);
    }

    private void rebuildLinksTable(List<FabricLinkVm> links) {
        if (links.isEmpty()) {
            this.linksTable.setRows(Collections.emptyList());
            return;
        }
        List<EnterpriseDataTable.TableRow> rows = new ArrayList<>(links.size());
        for (FabricLinkVm link : links) {
            double util = Math.max(0.0, Math.min(100.0, link.utilPct()));
            int utilCol = utilColor(util / 100.0);
            String utilStr = String.format(Locale.ROOT, "%.1f%%", util);
            String vlanStr = (link.vlanId() > 0) ? ("V" + link.vlanId()) : "ALL";
            String poeStr = (link.poeFePerTick() > 0L) ? (UiNumberFormatter.formatCompact(link.poeFePerTick()) + " FE/t") : "-";
            LinkStatus status = (link.status() != null) ? link.status() : LinkStatus.DOWN;

            EnterpriseDataTable.TableCell[] cells = {
                    EnterpriseDataTable.TableCell.text(link.linkLabel(), BeyondDesktopTokens.TEXT_PRIMARY),
                    EnterpriseDataTable.TableCell.text(link.speedLabel(), BeyondDesktopTokens.STATUS_HIGH_SPEED),
                    EnterpriseDataTable.TableCell.text(utilStr, utilCol),
                    EnterpriseDataTable.TableCell.text(vlanStr, BeyondDesktopTokens.TEXT_SECONDARY),
                    EnterpriseDataTable.TableCell.text(poeStr, link.poeFePerTick() > 0L ? BeyondDesktopTokens.STATUS_POE : BeyondDesktopTokens.TEXT_MUTED),
                    EnterpriseDataTable.TableCell.badge(status.label(), status.color())
            };
            long[] sortKeys = {
                    0L,
                    link.speedMbps(),
                    Math.round(util * 100.0),
                    link.vlanId(),
                    link.poeFePerTick(),
                    status.ordinal()
            };
            rows.add(new EnterpriseDataTable.TableRow(link.linkId(), cells, sortKeys));
        }
        this.linksTable.setRows(rows);
    }

    private void rebuildNicTable(List<NicInventoryVm> inventory) {
        if (inventory.isEmpty()) {
            this.nicTable.setRows(Collections.emptyList());
            return;
        }
        List<EnterpriseDataTable.TableRow> rows = new ArrayList<>(inventory.size());
        for (NicInventoryVm nic : inventory) {
            EnterpriseDataTable.TableCell[] cells = {
                    EnterpriseDataTable.TableCell.text(nic.deviceName(), BeyondDesktopTokens.TEXT_PRIMARY),
                    EnterpriseDataTable.TableCell.badge(nic.roleLabel(), BeyondDesktopTokens.STATUS_L3),
                    EnterpriseDataTable.TableCell.text(nic.portsUsedTotal(), BeyondDesktopTokens.TEXT_PRIMARY),
                    EnterpriseDataTable.TableCell.text(nic.mediaSummary(), BeyondDesktopTokens.TEXT_SECONDARY),
                    EnterpriseDataTable.TableCell.text(nic.maxSpeedLabel(), BeyondDesktopTokens.STATUS_HIGH_SPEED),
                    EnterpriseDataTable.TableCell.text(nic.aggregateBwLabel(), BeyondDesktopTokens.STATUS_ONLINE),
                    EnterpriseDataTable.TableCell.badge(nic.statusLabel(), nic.statusColor())
            };
            long[] sortKeys = {
                    0L,
                    0L,
                    0L,
                    0L,
                    nic.maxSpeedMbps(),
                    nic.aggregateBwMbps(),
                    "ONLINE".equals(nic.statusLabel()) ? 2L : ("NO LINK".equals(nic.statusLabel()) ? 1L : 0L)
            };
            rows.add(new EnterpriseDataTable.TableRow(nic.deviceId(), cells, sortKeys));
        }
        this.nicTable.setRows(rows);
    }

    private void rebuildPoeRows(List<SwitchPoeBudgetVm> budgets) {
        this.poeRows.clear();
        for (SwitchPoeBudgetVm sw : budgets) {
            double ratio = sw.ratio();
            int barColor = ratio >= 0.95 ? BeyondDesktopTokens.STATUS_ERROR
                    : (ratio >= 0.80 ? BeyondDesktopTokens.STATUS_WARN : BeyondDesktopTokens.STATUS_POE);
            String rightVal = UiNumberFormatter.formatFeShortPair(sw.drawFePerTick(), sw.budgetFePerTick()) + "/t";
            String portBadge = sw.activePorts() + "/" + sw.totalPorts() + "P";
            this.poeRows.add(new CachedBarRow(
                    sw.switchId(),
                    sw.switchName(),
                    rightVal,
                    portBadge,
                    BeyondDesktopTokens.STATUS_L3,
                    ratio,
                    barColor
            ));
        }
    }

    private void rebuildThermalRows(List<RackThermalVm> thermals) {
        this.thermalRows.clear();
        for (RackThermalVm rt : thermals) {
            double ratio = rt.ratio();
            int barColor = (rt.thermalAlert() || ratio >= 0.90)
                    ? BeyondDesktopTokens.STATUS_ERROR
                    : (ratio >= 0.70 ? BeyondDesktopTokens.STATUS_WARN : BeyondDesktopTokens.STATUS_ONLINE);
            String badge = rt.thermalAlert() ? "HOT" : (rt.activeCooling() ? "ACT" : "PAS");
            int badgeCol = rt.thermalAlert() ? BeyondDesktopTokens.STATUS_ERROR
                    : (rt.activeCooling() ? BeyondDesktopTokens.STATUS_HIGH_SPEED : BeyondDesktopTokens.TEXT_MUTED);
            String rightVal = rt.heatHu() + "/" + rt.maxHeatHu() + " HU";
            this.thermalRows.add(new CachedBarRow(
                    rt.rackId(),
                    rt.rackLabel(),
                    rightVal,
                    badge,
                    badgeCol,
                    ratio,
                    barColor
            ));
        }
    }

    private void rebuildTextClipCache(Font font) {
        this.cachedFont = font;
        int poeW = this.poePanelRect.w();
        for (CachedBarRow row : this.poeRows) {
            if (row.cachedWidth != poeW) {
                row.cachedWidth = poeW;
                int reserve = font.width(row.rightValue) + font.width(row.badgeText) + 22;
                row.clippedLeft = clipToWidth(font, row.leftLabel, Math.max(20, poeW - reserve));
            }
        }
        int thermW = this.thermalPanelRect.w();
        for (CachedBarRow row : this.thermalRows) {
            if (row.cachedWidth != thermW) {
                row.cachedWidth = thermW;
                int reserve = font.width(row.rightValue) + font.width(row.badgeText) + 22;
                row.clippedLeft = clipToWidth(font, row.leftLabel, Math.max(20, thermW - reserve));
            }
        }
        this.textClipDirty = false;
    }

    private void clampScrolls() {
        int poeBodyH = Math.max(0, this.poePanelRect.h() - SECTION_HEADER_H - 2);
        int maxPoe = Math.max(0, this.poeRows.size() * BAR_ROW_HEIGHT - poeBodyH);
        this.poeScrollOffset = Math.max(0, Math.min(this.poeScrollOffset, maxPoe));

        int thBodyH = Math.max(0, this.thermalPanelRect.h() - SECTION_HEADER_H - 2);
        int maxTh = Math.max(0, this.thermalRows.size() * BAR_ROW_HEIGHT - thBodyH);
        this.thermalScrollOffset = Math.max(0, Math.min(this.thermalScrollOffset, maxTh));
    }

    private static int utilColor(double ratio) {
        if (ratio >= 0.90) {
            return BeyondDesktopTokens.STATUS_ERROR;
        }
        if (ratio >= 0.70) {
            return BeyondDesktopTokens.STATUS_WARN;
        }
        return BeyondDesktopTokens.STATUS_ONLINE;
    }

    private static String clipToWidth(Font font, String text, int maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0) {
            return "";
        }
        return (font.width(text) <= maxWidth) ? text : font.plainSubstrByWidth(text, maxWidth);
    }
}
