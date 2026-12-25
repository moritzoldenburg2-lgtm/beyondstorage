package de.mts.beyondstorage.neoforge.client.screen;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.network.ExtractorNode;
import de.mts.beyondstorage.core.network.ExtractorSlotStatus;
import de.mts.beyondstorage.neoforge.client.network.ClientPayloadHandlers;
import de.mts.beyondstorage.neoforge.client.ui.FlatButton;
import de.mts.beyondstorage.neoforge.client.ui.SharpPanel;
import de.mts.beyondstorage.neoforge.client.ui.StatusBadge;
import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.menu.CondensateExtractorMenu;
import de.mts.beyondstorage.neoforge.network.ExtractorActionPayload;
import de.mts.beyondstorage.neoforge.network.ExtractorTelemetryPayload;
import de.mts.beyondstorage.neoforge.runtime.ExtractorRecipeCatalog;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

/**
 * Sharp industrial side-screen for {@code condensate_extractor} displaying 4 vertical core slots,
 * 3-way target fluid selectors, live tabular throughput/FE/BW readouts, and per-slot status badges.
 */
public final class CondensateExtractorScreen extends AbstractContainerScreen<CondensateExtractorMenu> {
    private static final int ROW_PANEL_X = 6;
    private static final int ROW_PANEL_W = 264;
    private static final int ROW_PANEL_H = 20;

    private @Nullable ExtractorTelemetryPayload telemetry;
    private final FlatButton[] fluidButtons = new FlatButton[ExtractorNode.SLOT_COUNT];

    public CondensateExtractorScreen(CondensateExtractorMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title, CondensateExtractorMenu.IMAGE_WIDTH, CondensateExtractorMenu.IMAGE_HEIGHT);
    }

    @Override
    protected void init() {
        super.init();
        for (int i = 0; i < ExtractorNode.SLOT_COUNT; i++) {
            final int slotIdx = i;
            int ry = this.topPos + CondensateExtractorMenu.CORE_SLOT_TOP_Y + i * CondensateExtractorMenu.CORE_ROW_SPACING;
            this.fluidButtons[i] = addRenderableWidget(new FlatButton(
                    this.leftPos + 34,
                    ry + 1,
                    72,
                    14,
                    Component.literal("MONOSILICON"),
                    () -> ClientPacketDistributor.sendToServer(new ExtractorActionPayload(
                            this.menu.getExtractorPos(), ExtractorActionPayload.ACTION_CYCLE_FLUID, slotIdx
                    ))
            ));
        }
        ExtractorTelemetryPayload cached = ClientPayloadHandlers.consumeCachedExtractorTelemetry(this.menu.getExtractorPos());
        if (cached != null) {
            applyTelemetry(cached);
        }
    }

    @Override
    public void removed() {
        ClientPayloadHandlers.clearExtractorCache(this.menu.getExtractorPos());
        super.removed();
    }

    public void applyTelemetry(ExtractorTelemetryPayload payload) {
        this.telemetry = payload;
        for (int i = 0; i < ExtractorNode.SLOT_COUNT && i < payload.slots().size(); i++) {
            ExtractorTelemetryPayload.SlotTelemetry st = payload.slots().get(i);
            if (this.fluidButtons[i] != null) {
                this.fluidButtons[i].setMessage(Component.literal(ExtractorRecipeCatalog.byIndex(st.fluidIndex()).shortLabel()));
            }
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
        String title = I18n.get("beyondstorage.ui.extractor.title");
        g.text(this.font, title, x + 6, y + 6, UiTokens.TEXT_PRIMARY, false);
        g.text(this.font, " · " + I18n.get("beyondstorage.ui.extractor.batch_cycle"),
                x + 6 + this.font.width(title), y + 6, UiTokens.TEXT_SECONDARY, false);

        // Global status badge
        String globalBadge;
        int globalColor;
        if (this.telemetry == null || this.telemetry.networkId() <= 0L) {
            globalBadge = I18n.get("beyondstorage.ui.extractor.status_offline");
            globalColor = UiTokens.STATUS_CRIMSON;
        } else if (!this.telemetry.powered()) {
            globalBadge = I18n.get("beyondstorage.ui.extractor.status_unpowered");
            globalColor = UiTokens.STATUS_CRIMSON;
        } else if (this.telemetry.hasPortDeficit()) {
            globalBadge = I18n.get("beyondstorage.ui.extractor.status_no_port");
            globalColor = UiTokens.STATUS_CRIMSON;
        } else {
            byte worst = worstSlotStatus(this.telemetry);
            globalBadge = badgeTextFor(worst);
            globalColor = badgeColorFor(worst);
        }
        StatusBadge.drawRight(g, this.font, x + this.imageWidth - 6, y + 4, globalBadge, globalColor);

        // 4 horizontal extractor channel rows
        for (int i = 0; i < ExtractorNode.SLOT_COUNT; i++) {
            int rowY = y + CondensateExtractorMenu.CORE_SLOT_TOP_Y + i * CondensateExtractorMenu.CORE_ROW_SPACING - 2;
            SharpPanel.drawPanel(g, x + ROW_PANEL_X, rowY, ROW_PANEL_W, ROW_PANEL_H);

            if (this.telemetry != null && i < this.telemetry.slots().size()) {
                ExtractorTelemetryPayload.SlotTelemetry st = this.telemetry.slots().get(i);
                String metric = (st.mbPerSec() > 0)
                        ? st.mbPerSec() + " mB/s · " + UiNumberFormatter.formatCompact(st.fePerTick()) + " FE/t"
                        : "—";
                g.text(this.font, metric, x + 111, rowY + 3, UiTokens.TEXT_PRIMARY, false);

                long bwPerTick = st.bwSubUnitsPerSec() / (long) CoreConstants.SUB_UNITS_PER_BW;
                String bwLine = (st.mbPerSec() > 0)
                        ? "BW " + UiNumberFormatter.formatCompact(Math.max(1L, bwPerTick / CoreConstants.TICKS_PER_SECOND))
                        + " · " + st.pendingMb() + "/1000 mB"
                        : "";
                if (!bwLine.isEmpty()) {
                    g.text(this.font, bwLine, x + 111, rowY + 11, UiTokens.TEXT_SECONDARY, false);
                }

                StatusBadge.drawRight(g, this.font, x + ROW_PANEL_X + ROW_PANEL_W - 4, rowY + 4,
                        badgeTextFor(st.slotStatus()), badgeColorFor(st.slotStatus()));
            }
        }

        // Player Inventory panel + all slots
        SharpPanel.drawPanel(g, x + 47, y + 125, 182, 81);
        for (Slot slot : this.menu.slots) {
            SharpPanel.drawSlotFrame(g, x + slot.x, y + slot.y);
        }
    }

    private static byte worstSlotStatus(ExtractorTelemetryPayload p) {
        boolean anyOk = false;
        for (ExtractorTelemetryPayload.SlotTelemetry st : p.slots()) {
            byte s = st.slotStatus();
            if (s == ExtractorSlotStatus.UNPOWERED) return s;
            if (s == ExtractorSlotStatus.MISSING_INPUT || s == ExtractorSlotStatus.STORAGE_FULL || s == ExtractorSlotStatus.BANDWIDTH_SCALED) {
                return s;
            }
            if (s == ExtractorSlotStatus.OK) anyOk = true;
        }
        return anyOk ? ExtractorSlotStatus.OK : ExtractorSlotStatus.EMPTY;
    }

    private static String badgeTextFor(byte status) {
        return switch (status) {
            case ExtractorSlotStatus.OK -> I18n.get("beyondstorage.ui.extractor.status_ok");
            case ExtractorSlotStatus.MISSING_INPUT -> I18n.get("beyondstorage.ui.extractor.status_missing_input");
            case ExtractorSlotStatus.STORAGE_FULL -> I18n.get("beyondstorage.ui.extractor.status_storage_full");
            case ExtractorSlotStatus.BANDWIDTH_SCALED -> I18n.get("beyondstorage.ui.extractor.status_bw_limit");
            case ExtractorSlotStatus.UNPOWERED -> I18n.get("beyondstorage.ui.extractor.status_unpowered");
            default -> I18n.get("beyondstorage.ui.extractor.status_empty");
        };
    }

    private static int badgeColorFor(byte status) {
        return switch (status) {
            case ExtractorSlotStatus.OK -> UiTokens.STATUS_EMERALD;
            case ExtractorSlotStatus.MISSING_INPUT, ExtractorSlotStatus.STORAGE_FULL, ExtractorSlotStatus.BANDWIDTH_SCALED ->
                    UiTokens.STATUS_AMBER;
            case ExtractorSlotStatus.UNPOWERED -> UiTokens.STATUS_CRIMSON;
            default -> UiTokens.TEXT_SECONDARY;
        };
    }
}
