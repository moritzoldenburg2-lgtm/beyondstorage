package de.mts.beyondstorage.neoforge.client.screen;

import de.mts.beyondstorage.neoforge.client.network.ClientPayloadHandlers;
import de.mts.beyondstorage.neoforge.client.ui.SharpPanel;
import de.mts.beyondstorage.neoforge.client.ui.StatusBadge;
import de.mts.beyondstorage.neoforge.client.ui.TelemetryBar;
import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.menu.WaferPressMenu;
import de.mts.beyondstorage.neoforge.network.WaferPressTelemetryPayload;
import de.mts.beyondstorage.neoforge.process.DripArrayLogic;
import de.mts.beyondstorage.neoforge.process.WaferPressLogic;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Industrial datacenter UI for {@code beyondstorage:wafer_press} built on the shared
 * {@code client.ui} primitives with 5-tick pull-delta telemetry sync.
 */
public final class WaferPressScreen extends AbstractContainerScreen<WaferPressMenu> {
    private static final int TANK_X = 12;
    private static final int TANK_Y = 30;
    private static final int TANK_W = 16;
    private static final int TANK_H = 58;

    private @Nullable WaferPressTelemetryPayload telemetry;

    public WaferPressScreen(WaferPressMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title, WaferPressMenu.IMAGE_WIDTH, WaferPressMenu.IMAGE_HEIGHT);
    }

    @Override
    protected void init() {
        super.init();
        WaferPressTelemetryPayload cached = ClientPayloadHandlers.consumeCachedWaferPressTelemetry(this.menu.getPressPos());
        if (cached != null) {
            this.telemetry = cached;
        }
    }

    @Override
    public void removed() {
        ClientPayloadHandlers.clearWaferPressCache(this.menu.getPressPos());
        super.removed();
    }

    public void applyTelemetry(WaferPressTelemetryPayload payload) {
        this.telemetry = payload;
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

        // 20 px header bar
        g.fill(x + 1, y + 1, x + this.imageWidth - 1, y + UiTokens.HEADER_HEIGHT, UiTokens.PANEL_SURFACE);
        g.horizontalLine(x + 1, x + this.imageWidth - 2, y + UiTokens.HEADER_HEIGHT - 1, UiTokens.BORDER_LINE);
        g.text(this.font, I18n.get("beyondstorage.ui.press.title"), x + 6, y + 6, UiTokens.TEXT_PRIMARY, false);

        byte status = (this.telemetry != null) ? this.telemetry.status() : WaferPressLogic.STATUS_IDLE;
        StatusBadge.drawRight(g, this.font, x + this.imageWidth - 6, y + 4, statusText(status), statusColor(status));

        // Work area panel
        SharpPanel.draw(g, x + 6, y + 24, this.imageWidth - 12, 74, UiTokens.PANEL_SURFACE, UiTokens.BORDER_LINE, false);

        // Vertical 4,000 mB fluid tank bar
        int tx = x + TANK_X;
        int ty = y + TANK_Y;
        SharpPanel.draw(g, tx, ty, TANK_W, TANK_H, UiTokens.BG_DEEP, UiTokens.BORDER_LINE, false);
        int fluidAmt = (this.telemetry != null) ? this.telemetry.fluidAmountMb() : 0;
        int fluidCap = (this.telemetry != null && this.telemetry.fluidCapacityMb() > 0)
                ? this.telemetry.fluidCapacityMb()
                : WaferPressLogic.FLUID_CAPACITY_MB;
        if (fluidAmt > 0) {
            Identifier fid = this.telemetry.fluidId().isEmpty() ? null : Identifier.tryParse(this.telemetry.fluidId());
            int color = DripArrayLogic.fluidColorArgb(fid);
            int fillH = Math.clamp((int) Math.round(((double) fluidAmt / fluidCap) * (TANK_H - 2)), 1, TANK_H - 2);
            g.fill(tx + 1, ty + TANK_H - 1 - fillH, tx + TANK_W - 1, ty + TANK_H - 1, color);
        }

        // MASK label next to Slot 0
        g.text(this.font, I18n.get("beyondstorage.ui.press.slot.mask"),
                x + WaferPressMenu.MASK_SLOT_X + 20, y + WaferPressMenu.MASK_SLOT_Y + 4, UiTokens.ACCENT_CYAN, false);

        // Center telemetry bars (progress + FE buffer)
        int barX = x + 92;
        int barW = 84;
        int progress = (this.telemetry != null) ? this.telemetry.progress() : 0;
        int maxProgress = (this.telemetry != null) ? this.telemetry.maxProgress() : 0;
        float progressRatio = (maxProgress > 0) ? Math.clamp((float) progress / maxProgress, 0.0f, 1.0f) : 0.0f;
        int pct = Math.round(progressRatio * 100.0f);

        g.text(this.font, I18n.get("beyondstorage.ui.press.progress", pct),
                barX, y + 32, UiTokens.TEXT_SECONDARY, false);
        TelemetryBar.drawSimple(g, barX, y + 43, barW, 8, progressRatio,
                status == WaferPressLogic.STATUS_PRESSING ? UiTokens.ACCENT_CYAN : UiTokens.STATUS_EMERALD);

        int storedFe = (this.telemetry != null) ? this.telemetry.storedFe() : 0;
        int feCap = (this.telemetry != null && this.telemetry.feCapacity() > 0)
                ? this.telemetry.feCapacity()
                : WaferPressLogic.ENERGY_CAPACITY_FE;
        int fePerTick = (this.telemetry != null) ? this.telemetry.fePerTick() : 0;
        float feRatio = Math.clamp((float) storedFe / feCap, 0.0f, 1.0f);

        String feLabel = I18n.get("beyondstorage.ui.press.energy",
                UiNumberFormatter.formatCompact(storedFe),
                UiNumberFormatter.formatCompact(feCap));
        g.text(this.font, feLabel, barX, y + 60, UiTokens.TEXT_SECONDARY, false);
        TelemetryBar.drawSimple(g, barX, y + 71, barW, 8, feRatio,
                status == WaferPressLogic.STATUS_NO_POWER ? UiTokens.STATUS_CRIMSON : UiTokens.STATUS_AMBER);
        if (fePerTick > 0) {
            g.text(this.font, fePerTick + " FE/t", barX, y + 83, UiTokens.TEXT_SECONDARY, false);
        }

        // Slot frames (cyan highlight on Mask Slot 0, emerald accent on Output Slot 3)
        for (int i = 0; i < this.menu.slots.size(); i++) {
            Slot slot = this.menu.slots.get(i);
            int sx = x + slot.x - 1;
            int sy = y + slot.y - 1;
            int border = switch (i) {
                case WaferPressLogic.SLOT_MASK -> UiTokens.ACCENT_CYAN;
                case WaferPressLogic.SLOT_OUTPUT -> UiTokens.STATUS_EMERALD;
                default -> UiTokens.BORDER_LINE;
            };
            SharpPanel.draw(g, sx, sy, 18, 18, UiTokens.SLOT_SURFACE, border, false);
        }

        // Player inventory panel header line
        g.horizontalLine(x + 6, x + this.imageWidth - 7, y + 106, UiTokens.BORDER_LINE);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        int tx = this.leftPos + TANK_X;
        int ty = this.topPos + TANK_Y;
        if (mouseX >= tx && mouseX < tx + TANK_W && mouseY >= ty && mouseY < ty + TANK_H) {
            int fluidAmt = (this.telemetry != null) ? this.telemetry.fluidAmountMb() : 0;
            int fluidCap = (this.telemetry != null && this.telemetry.fluidCapacityMb() > 0)
                    ? this.telemetry.fluidCapacityMb()
                    : WaferPressLogic.FLUID_CAPACITY_MB;
            String fluidName = (this.telemetry != null && !this.telemetry.fluidId().isEmpty())
                    ? stripNamespace(this.telemetry.fluidId())
                    : "Empty";
            g.setComponentTooltipForNextFrame(
                    this.font,
                    List.of(Component.literal(I18n.get("beyondstorage.ui.press.fluid_tooltip", fluidName, fluidAmt, fluidCap))),
                    mouseX,
                    mouseY
            );
        }
    }

    private static String stripNamespace(String raw) {
        int colon = raw.indexOf(':');
        return (colon >= 0 && colon + 1 < raw.length()) ? raw.substring(colon + 1) : raw;
    }

    private static String statusText(byte status) {
        return switch (status) {
            case WaferPressLogic.STATUS_PRESSING -> I18n.get("beyondstorage.ui.press.status.pressing");
            case WaferPressLogic.STATUS_NO_POWER -> I18n.get("beyondstorage.ui.press.status.no_power");
            case WaferPressLogic.STATUS_OUTPUT_FULL -> I18n.get("beyondstorage.ui.press.status.output_full");
            default -> I18n.get("beyondstorage.ui.press.status.idle");
        };
    }

    private static int statusColor(byte status) {
        return switch (status) {
            case WaferPressLogic.STATUS_PRESSING -> UiTokens.ACCENT_CYAN;
            case WaferPressLogic.STATUS_NO_POWER -> UiTokens.STATUS_CRIMSON;
            case WaferPressLogic.STATUS_OUTPUT_FULL -> UiTokens.STATUS_AMBER;
            default -> UiTokens.TEXT_SECONDARY;
        };
    }
}
