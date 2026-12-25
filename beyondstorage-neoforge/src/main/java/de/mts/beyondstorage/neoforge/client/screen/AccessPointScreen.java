package de.mts.beyondstorage.neoforge.client.screen;

import de.mts.beyondstorage.neoforge.client.network.ClientPayloadHandlers;
import de.mts.beyondstorage.neoforge.client.renderer.AccessPointRangeRenderer;
import de.mts.beyondstorage.neoforge.client.ui.FlatButton;
import de.mts.beyondstorage.neoforge.client.ui.SharpPanel;
import de.mts.beyondstorage.neoforge.client.ui.StatusBadge;
import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.menu.AccessPointMenu;
import de.mts.beyondstorage.neoforge.network.AccessPointActionPayload;
import de.mts.beyondstorage.neoforge.network.AccessPointTelemetryPayload;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

/**
 * Sharp industrial side-screen for {@code access_point} with transceiver telemetry,
 * tablet pairing button, and 15-second chunk-boundary range overlay toggle.
 */
public final class AccessPointScreen extends AbstractContainerScreen<AccessPointMenu> {
    private @Nullable AccessPointTelemetryPayload telemetry;
    private @Nullable FlatButton linkButton;
    private @Nullable FlatButton rangeButton;

    public AccessPointScreen(AccessPointMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title, AccessPointMenu.IMAGE_WIDTH, AccessPointMenu.IMAGE_HEIGHT);
    }

    @Override
    protected void init() {
        super.init();
        this.linkButton = addRenderableWidget(new FlatButton(
                this.leftPos + 38,
                this.topPos + 67,
                84,
                14,
                Component.literal(I18n.get("beyondstorage.ui.ap.btn_link")),
                () -> ClientPacketDistributor.sendToServer(new AccessPointActionPayload(
                        this.menu.getAccessPointPos(), AccessPointActionPayload.ACTION_LINK_TABLET
                ))
        ));
        this.rangeButton = addRenderableWidget(new FlatButton(
                this.leftPos + 126,
                this.topPos + 67,
                86,
                14,
                Component.literal(I18n.get("beyondstorage.ui.ap.btn_show_range")),
                this::toggleRangePreview
        ));
        AccessPointTelemetryPayload cached = ClientPayloadHandlers.consumeCachedApTelemetry(this.menu.getAccessPointPos());
        if (cached != null) {
            applyTelemetry(cached);
        }
    }

    @Override
    public void removed() {
        ClientPayloadHandlers.clearApCache(this.menu.getAccessPointPos());
        super.removed();
    }

    public void applyTelemetry(AccessPointTelemetryPayload payload) {
        this.telemetry = payload;
        if (this.linkButton != null) {
            this.linkButton.active = payload.networkId() > 0L && payload.tabletPresent();
        }
    }

    private void toggleRangePreview() {
        if (AccessPointRangeRenderer.isPreviewActive()) {
            AccessPointRangeRenderer.clearPreview();
        } else if (this.telemetry != null) {
            AccessPointRangeRenderer.showPreview(
                    this.telemetry.dimensionId(),
                    this.menu.getAccessPointPos(),
                    this.telemetry.rangeChunks()
            );
        }
        if (this.rangeButton != null) {
            this.rangeButton.setToggled(AccessPointRangeRenderer.isPreviewActive());
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(g, mouseX, mouseY, partialTick);
        int x = this.leftPos;
        int y = this.topPos;

        SharpPanel.drawDeepWindow(g, x, y, this.imageWidth, this.imageHeight);

        // Header bar (20 px)
        g.fill(x + 1, y + 1, x + this.imageWidth - 1, y + UiTokens.HEADER_HEIGHT, UiTokens.PANEL_SURFACE);
        g.horizontalLine(x + 1, x + this.imageWidth - 2, y + UiTokens.HEADER_HEIGHT - 1, UiTokens.BORDER_LINE);
        String title = I18n.get("beyondstorage.ui.ap.title");
        g.text(this.font, title, x + 6, y + 6, UiTokens.TEXT_PRIMARY, false);
        long netId = (this.telemetry != null) ? this.telemetry.networkId() : 0L;
        if (netId > 0L) {
            g.text(this.font, " · #" + netId, x + 6 + this.font.width(title), y + 6, UiTokens.ACCENT_CYAN, false);
        }

        String badge;
        int badgeColor;
        if (this.telemetry == null || netId <= 0L) {
            badge = I18n.get("beyondstorage.ui.ap.status_offline");
            badgeColor = UiTokens.STATUS_CRIMSON;
        } else if (!this.telemetry.powered()) {
            badge = I18n.get("beyondstorage.ui.ap.status_unpowered");
            badgeColor = UiTokens.STATUS_CRIMSON;
        } else if (this.telemetry.hasPortDeficit()) {
            badge = I18n.get("beyondstorage.ui.ap.status_no_port");
            badgeColor = UiTokens.STATUS_CRIMSON;
        } else {
            badge = I18n.get("beyondstorage.ui.ap.status_online");
            badgeColor = UiTokens.STATUS_EMERALD;
        }
        StatusBadge.drawRight(g, this.font, x + this.imageWidth - 6, y + 4, badge, badgeColor);

        // Transceiver & Telemetry Panel
        SharpPanel.drawPanel(g, x + 6, y + 25, 212, 32);
        int range = (this.telemetry != null) ? this.telemetry.rangeChunks() : 4;
        int fe = (this.telemetry != null) ? this.telemetry.fePerTick() : 40;
        int side = range * 2 + 1;
        g.text(this.font, I18n.get("beyondstorage.ui.ap.radius_line", range, side, side),
                x + 38, y + 32, UiTokens.ACCENT_CYAN, false);
        g.text(this.font, I18n.get("beyondstorage.ui.ap.load_line", UiNumberFormatter.formatCompact(fe)),
                x + 38, y + 43, UiTokens.TEXT_SECONDARY, false);

        // Tablet Pairing Panel
        SharpPanel.drawPanel(g, x + 6, y + 60, 212, 34);
        String bindLine;
        int bindColor;
        if (this.telemetry != null && this.telemetry.tabletPresent()) {
            if (this.telemetry.tabletBoundNetworkId() > 0L) {
                bindLine = I18n.get("beyondstorage.ui.ap.tablet_bound", this.telemetry.tabletBoundNetworkId());
                bindColor = UiTokens.STATUS_EMERALD;
            } else {
                bindLine = I18n.get("beyondstorage.ui.ap.tablet_unbound");
                bindColor = UiTokens.STATUS_AMBER;
            }
        } else {
            bindLine = I18n.get("beyondstorage.ui.ap.tablet_missing");
            bindColor = UiTokens.TEXT_SECONDARY;
        }
        g.text(this.font, bindLine, x + 38, y + 84, bindColor, false);

        // Player Inventory Panel + slots
        SharpPanel.drawPanel(g, x + 21, y + 100, 182, 80);
        for (Slot slot : this.menu.slots) {
            SharpPanel.drawSlotFrame(g, x + slot.x, y + slot.y);
        }
    }
}
