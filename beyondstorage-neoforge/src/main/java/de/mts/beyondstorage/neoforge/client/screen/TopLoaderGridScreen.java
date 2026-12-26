package de.mts.beyondstorage.neoforge.client.screen;

import de.mts.beyondstorage.neoforge.block.TopLoaderGeometry;
import de.mts.beyondstorage.neoforge.client.network.ClientPayloadHandlers;
import de.mts.beyondstorage.neoforge.client.ui.FlatButton;
import de.mts.beyondstorage.neoforge.client.ui.SharpPanel;
import de.mts.beyondstorage.neoforge.client.ui.StatusBadge;
import de.mts.beyondstorage.neoforge.client.ui.TelemetryBar;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.menu.TopLoaderGridMenu;
import de.mts.beyondstorage.neoforge.network.TopLoaderActionPayload;
import de.mts.beyondstorage.neoforge.network.TopLoaderGridTelemetryPayload;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Screen for the extended 4U 60-bay top-loader storage drawer ({@code 12×5} grid) following the
 * Beyond Storage industrial design system with zero per-frame string/number formatting.
 */
public final class TopLoaderGridScreen extends AbstractContainerScreen<TopLoaderGridMenu> {
    private static final String[] COL_LABELS = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12"};
    private static final String[] ROW_LABELS = {"A", "B", "C", "D", "E"};
    private static final int RETRACT_BTN_W = 56;
    private static final int RETRACT_BTN_H = 12;
    private static final int UNADDRESSED_FILL = 0xFF101319;

    private @Nullable TopLoaderGridTelemetryPayload telemetry;
    private @Nullable FlatButton retractButton;

    // Pre-formatted caches (updated strictly in init / applyTelemetry)
    private String titleText = "";
    private String retractLabel = "";
    private String drawerOpenBadge = "";
    private String noPortTooltip = "";
    private Component noPortTooltipComponent = Component.empty();
    private String rackSubLabel = "";
    private String statusBadgeText = "OFFLINE";
    private int statusBadgeColor = UiTokens.STATUS_CRIMSON;
    private String baySummaryText = "0/60";
    private String sasSummaryText = "SAS 0/0";
    private String heatShortLabel = "0";
    private double heatRatio;
    private int heatColor = UiTokens.STATUS_AMBER;
    private int lastKnownPorts = -1;

    public TopLoaderGridScreen(TopLoaderGridMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title, TopLoaderGridMenu.IMAGE_WIDTH, TopLoaderGridMenu.IMAGE_HEIGHT);
        refreshStaticLabels();
    }

    @Override
    protected void init() {
        super.init();
        refreshStaticLabels();
        this.retractButton = addRenderableWidget(new FlatButton(
                this.leftPos + this.imageWidth - 6 - RETRACT_BTN_W,
                this.topPos + 4,
                RETRACT_BTN_W,
                RETRACT_BTN_H,
                Component.literal(this.retractLabel),
                this::onRetractClicked
        ));
        this.retractButton.setAccentColor(UiTokens.STATUS_AMBER);

        TopLoaderGridTelemetryPayload cached =
                ClientPayloadHandlers.consumeCachedTopLoaderTelemetry(this.menu.getDrawerPos());
        if (cached != null) {
            applyTelemetry(cached);
        } else {
            applyFallbackTelemetry();
        }
    }

    private void onRetractClicked() {
        ClientPacketDistributor.sendToServer(new TopLoaderActionPayload(
                this.menu.getDrawerPos(),
                TopLoaderActionPayload.ACTION_RETRACT
        ));
    }

    public void applyTelemetry(TopLoaderGridTelemetryPayload payload) {
        this.telemetry = payload;
        this.lastKnownPorts = payload.activeSataSasPorts();
        this.titleText = "4U TOP-LOADER · U" + payload.baseU();
        this.rackSubLabel = "U" + payload.baseU();
        if (!payload.powered()) {
            this.statusBadgeText = "OFFLINE";
            this.statusBadgeColor = UiTokens.STATUS_CRIMSON;
        } else if (payload.throttled()) {
            this.statusBadgeText = "THROTTLED " + payload.efficiencyPercent() + "%";
            this.statusBadgeColor = UiTokens.STATUS_AMBER;
        } else {
            this.statusBadgeText = "ONLINE";
            this.statusBadgeColor = UiTokens.ACCENT_CYAN;
        }
        this.baySummaryText = payload.occupiedBays() + "/" + payload.activeSataSasPorts();
        int sataPorts = Math.max(0, payload.totalControllerPorts() - payload.totalSasPorts());
        if (sataPorts == 0) {
            this.sasSummaryText = "SAS " + payload.usedSasPorts() + "/" + payload.totalSasPorts();
        } else {
            this.sasSummaryText = "PORTS " + payload.installedSataSasDrives() + "/" + payload.totalControllerPorts()
                    + " · SAS " + payload.usedSasPorts() + "/" + payload.totalSasPorts();
        }
        this.heatShortLabel = payload.currentHeatHu() + "";
        this.heatRatio = (payload.maxHeatHu() > 0)
                ? Math.clamp((double) payload.currentHeatHu() / (double) payload.maxHeatHu(), 0.0, 1.0)
                : 0.0;
        this.heatColor = (!payload.powered() || payload.throttled())
                ? UiTokens.STATUS_CRIMSON
                : (this.heatRatio >= 0.8 ? UiTokens.STATUS_AMBER : UiTokens.ACCENT_CYAN);
    }

    private void applyFallbackTelemetry() {
        int activePorts = this.menu.getActivePortCount();
        int totalSas = this.menu.getTotalSasPorts();
        int usedSas = this.menu.getUsedSasPorts();
        int totalController = this.menu.getTotalControllerPorts();
        int installedDrives = this.menu.getInstalledSataSasDrives();
        this.lastKnownPorts = activePorts;
        this.titleText = "4U TOP-LOADER · U" + this.menu.getBaseU();
        this.rackSubLabel = "U" + this.menu.getBaseU();
        this.statusBadgeText = "ONLINE";
        this.statusBadgeColor = UiTokens.ACCENT_CYAN;
        this.baySummaryText = "0/" + activePorts;
        int sataPorts = Math.max(0, totalController - totalSas);
        if (sataPorts == 0) {
            this.sasSummaryText = "SAS " + usedSas + "/" + totalSas;
        } else {
            this.sasSummaryText = "PORTS " + installedDrives + "/" + totalController
                    + " · SAS " + usedSas + "/" + totalSas;
        }
        this.heatShortLabel = "0";
        this.heatRatio = 0.0;
        this.heatColor = UiTokens.STATUS_AMBER;
    }

    private void refreshStaticLabels() {
        this.titleText = "4U TOP-LOADER · U" + this.menu.getBaseU();
        this.retractLabel = I18n.get("beyondstorage.ui.toploader.btn_retract");
        this.drawerOpenBadge = I18n.get("beyondstorage.ui.rack.badge_drawer_open");
        this.noPortTooltip = I18n.get("beyondstorage.ui.toploader.tooltip_no_port");
        this.noPortTooltipComponent = Component.literal(this.noPortTooltip);
    }

    private int activePorts() {
        return (this.telemetry != null) ? this.telemetry.activeSataSasPorts() : this.menu.getActivePortCount();
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        // Suppress vanilla dark-gray titles; all industrial headers are drawn in extractBackground.
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(g, mouseX, mouseY, partialTick);

        int x = this.leftPos;
        int y = this.topPos;
        int ports = activePorts();
        if (this.telemetry == null && ports != this.lastKnownPorts) {
            this.lastKnownPorts = ports;
            this.baySummaryText = "0/" + ports;
        }

        // Outer window shell with 1 px chamfered corners
        SharpPanel.drawDeepWindow(g, x, y, this.imageWidth, this.imageHeight);

        // Header bar (20 px)
        g.fill(x + 1, y + 1, x + this.imageWidth - 1, y + UiTokens.HEADER_HEIGHT, UiTokens.PANEL_SURFACE);
        g.horizontalLine(x + 1, x + this.imageWidth - 2, y + UiTokens.HEADER_HEIGHT - 1, UiTokens.BORDER_LINE);
        int maxTitleW = this.imageWidth - 18 - RETRACT_BTN_W;
        String drawTitle = (this.font.width(this.titleText) > maxTitleW)
                ? this.font.plainSubstrByWidth(this.titleText, maxTitleW)
                : this.titleText;
        g.text(this.font, drawTitle, x + 6, y + 6, UiTokens.TEXT_PRIMARY, false);

        // Column labels (1..12)
        for (int col = 0; col < TopLoaderGeometry.COLS; col++) {
            String lbl = COL_LABELS[col];
            int cx = x + TopLoaderGridMenu.BAY_GRID_LEFT_X + col * TopLoaderGridMenu.BAY_SLOT_PITCH
                    + (16 - this.font.width(lbl)) / 2;
            g.text(this.font, lbl, cx, y + 20, UiTokens.TEXT_SECONDARY, false);
        }

        // Row labels (A..E)
        for (int row = 0; row < TopLoaderGeometry.ROWS; row++) {
            int ry = y + TopLoaderGridMenu.BAY_GRID_TOP_Y + row * TopLoaderGridMenu.BAY_SLOT_PITCH + 4;
            g.text(this.font, ROW_LABELS[row], x + 6, ry, UiTokens.TEXT_SECONDARY, false);
        }

        // 60 bay slot frames (addressed vs unaddressed shaded + Crimson corner marker)
        for (int i = 0; i < TopLoaderGeometry.BAY_COUNT; i++) {
            Slot slot = this.menu.slots.get(i);
            int sx = x + slot.x - 1;
            int sy = y + slot.y - 1;
            if (i < ports) {
                g.fill(sx, sy, sx + 18, sy + 18, UiTokens.SLOT_SURFACE);
                g.outline(sx, sy, 18, 18, UiTokens.BORDER_LINE);
            } else {
                g.fill(sx, sy, sx + 18, sy + 18, UNADDRESSED_FILL);
                g.outline(sx, sy, 18, 18, UiTokens.GRID_LINE_SUBTLE);
                // Crisp Crimson corner marker indicating missing SAS/SATA HBA port
                g.fill(sx + 1, sy + 1, sx + 5, sy + 2, UiTokens.STATUS_CRIMSON);
                g.fill(sx + 1, sy + 2, sx + 2, sy + 5, UiTokens.STATUS_CRIMSON);
            }
        }

        // Compact telemetry bar between bay grid (y=118) and player inventory (y=133)
        int stripX = x + 6;
        int stripY = y + 119;
        int stripW = this.imageWidth - 12;
        SharpPanel.draw(g, stripX, stripY, stripW, 13, UiTokens.PANEL_SURFACE, UiTokens.BORDER_LINE, false);
        g.text(this.font, this.baySummaryText, stripX + 4, stripY + 3, UiTokens.TEXT_PRIMARY, false);
        int sasX = stripX + 4 + this.font.width(this.baySummaryText) + 6;
        // Mini heat bar + readout right side
        int badgeRight = stripX + stripW - 3;
        badgeRight = StatusBadge.drawRight(g, this.font, badgeRight, stripY + 1, this.statusBadgeText, this.statusBadgeColor);
        int maxSasW = Math.max(0, badgeRight - sasX - 4);
        String drawSas = (this.font.width(this.sasSummaryText) > maxSasW)
                ? this.font.plainSubstrByWidth(this.sasSummaryText, maxSasW)
                : this.sasSummaryText;
        g.text(this.font, drawSas, sasX, stripY + 3, UiTokens.TEXT_SECONDARY, false);
        int heatW = Math.min(48, Math.max(24, badgeRight - (sasX + this.font.width(drawSas) + 6)));
        if (heatW >= 24 && (sasX + this.font.width(drawSas) + 6 + heatW <= badgeRight)) {
            TelemetryBar.drawSimple(g, badgeRight - heatW, stripY + 4, heatW, 5, this.heatRatio, this.heatColor);
        }

        // Player inventory panel + 36 sharp slot frames
        SharpPanel.drawPanel(g, x + TopLoaderGridMenu.INV_LEFT_X - 5, y + TopLoaderGridMenu.INV_TOP_Y - 3, 170, 78);
        for (int i = TopLoaderGeometry.BAY_COUNT; i < this.menu.slots.size(); i++) {
            Slot slot = this.menu.slots.get(i);
            SharpPanel.drawSlotFrame(g, x + slot.x, y + slot.y);
        }

        // Left sidebar (x+4 .. x+36, strictly left of player inventory panel at x+39)
        int sideX = x + 5;
        int sideMaxW = 32;
        int sideY = y + TopLoaderGridMenu.INV_TOP_Y + 2;
        String rackLine = (this.font.width(this.rackSubLabel) > sideMaxW)
                ? this.font.plainSubstrByWidth(this.rackSubLabel, sideMaxW)
                : this.rackSubLabel;
        g.text(this.font, rackLine, sideX, sideY, UiTokens.TEXT_SECONDARY, false);
        g.text(this.font, this.heatShortLabel, sideX, sideY + 12, this.heatColor, false);
        g.text(this.font, "HU", sideX, sideY + 21, UiTokens.TEXT_SECONDARY, false);
        g.fill(sideX, sideY + 32, sideX + 30, sideY + 33, UiTokens.STATUS_AMBER);
        g.text(this.font, "+25%", sideX, sideY + 36, UiTokens.STATUS_AMBER, false);
        g.text(this.font, "HEAT", sideX, sideY + 45, UiTokens.STATUS_AMBER, false);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        this.extractTooltip(g, mouseX, mouseY);
    }

    @Override
    protected void extractTooltip(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        super.extractTooltip(g, mouseX, mouseY);
        int ports = activePorts();
        for (int i = ports; i < TopLoaderGeometry.BAY_COUNT; i++) {
            Slot slot = this.menu.slots.get(i);
            int sx = this.leftPos + slot.x - 1;
            int sy = this.topPos + slot.y - 1;
            if (mouseX >= sx && mouseX < sx + 18 && mouseY >= sy && mouseY < sy + 18) {
                g.setComponentTooltipForNextFrame(this.font, List.of(this.noPortTooltipComponent), mouseX, mouseY);
                return;
            }
        }
        // Hover over left heat/open readout shows full DRAWER OPEN (+25% HEAT) badge text
        int hx = this.leftPos + 4;
        int hy = this.topPos + TopLoaderGridMenu.INV_TOP_Y + 20;
        if (mouseX >= hx && mouseX < hx + 36 && mouseY >= hy && mouseY < hy + 30) {
            g.setComponentTooltipForNextFrame(this.font, List.of(Component.literal(this.drawerOpenBadge)), mouseX, mouseY);
        }
    }
}
