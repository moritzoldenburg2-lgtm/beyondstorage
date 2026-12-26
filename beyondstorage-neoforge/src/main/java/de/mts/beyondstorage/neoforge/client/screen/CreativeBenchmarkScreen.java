package de.mts.beyondstorage.neoforge.client.screen;

import de.mts.beyondstorage.neoforge.benchmark.BenchmarkBottleneck;
import de.mts.beyondstorage.neoforge.benchmark.BenchmarkMode;
import de.mts.beyondstorage.neoforge.client.network.ClientPayloadHandlers;
import de.mts.beyondstorage.neoforge.client.ui.FlatButton;
import de.mts.beyondstorage.neoforge.client.ui.SharpPanel;
import de.mts.beyondstorage.neoforge.client.ui.StatusBadge;
import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.component.CreativeBenchmarkComponent;
import de.mts.beyondstorage.neoforge.menu.CreativeBenchmarkMenu;
import de.mts.beyondstorage.neoforge.network.CreativeBenchmarkActionPayload;
import de.mts.beyondstorage.neoforge.network.CreativeBenchmarkTelemetryPayload;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

/**
 * Industrial 300×214 configuration and live throughput screen shared by
 * {@code creative_item_pool} and {@code creative_item_drain}.
 *
 * <p>Uses zero-frame-formatting: every formatted KPI string and badge label is recomputed strictly
 * when an incoming {@link CreativeBenchmarkTelemetryPayload} arrives.
 */
public final class CreativeBenchmarkScreen extends AbstractContainerScreen<CreativeBenchmarkMenu> {
    private static final int KPI_PANEL_X = 6;
    private static final int KPI_PANEL_Y = 24;
    private static final int KPI_PANEL_W = 288;
    private static final int KPI_PANEL_H = 44;

    private static final int CONFIG_PANEL_X = 6;
    private static final int CONFIG_PANEL_Y = 72;
    private static final int CONFIG_PANEL_W = 288;
    private static final int CONFIG_PANEL_H = 54;

    private static final int PHANTOM_SLOT_X = 14;
    private static final int PHANTOM_SLOT_Y = 85;

    private static final String[] RATE_PRESET_LABELS = {"MAX", "16/t", "64/t", "256/t", "1K/t", "16K/t"};

    private @Nullable CreativeBenchmarkTelemetryPayload telemetry;
    private final FlatButton[] rateButtons = new FlatButton[CreativeBenchmarkComponent.RATE_CAP_PRESETS.length];
    private @Nullable FlatButton clearButton;
    private @Nullable FlatButton directCableButton;
    private @Nullable FlatButton resetStatsButton;

    // Zero-frame-formatting cached strings (updated only on telemetry change)
    private String cachedTitle = "";
    private String cachedModeBadge = "";
    private int cachedModeColor = UiTokens.ACCENT_CYAN;
    private String cachedCreativeBadge = "";
    private String cachedNetBadge = "";
    private int cachedNetColor = UiTokens.TEXT_SECONDARY;
    private String cachedStatusBadge = "";
    private int cachedStatusColor = UiTokens.TEXT_SECONDARY;
    private String cachedRateLine = "0/s";
    private String cachedBwLine = "0 BW/t";
    private String cachedPeakLine = "0/s";
    private String cachedTotalLine = "0";
    private String cachedFilterHint = "";
    private String cachedFilterName = "";
    private String cachedSectionThroughput = "";
    private String cachedSectionFilter = "";
    private String cachedKpiRateLabel = "";
    private String cachedKpiPeakLabel = "";
    private String cachedKpiTotalLabel = "";
    private String cachedCapLabel = "";
    private ItemStack cachedFilterStack = ItemStack.EMPTY;

    public CreativeBenchmarkScreen(CreativeBenchmarkMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title, CreativeBenchmarkMenu.IMAGE_WIDTH, CreativeBenchmarkMenu.IMAGE_HEIGHT);
    }

    @Override
    protected void init() {
        super.init();
        int x = this.leftPos;
        int y = this.topPos;

        this.clearButton = addRenderableWidget(new FlatButton(
                x + 36, y + 87, 40, 14,
                Component.literal(I18n.get("beyondstorage.ui.benchmark.btn_clear")),
                () -> ClientPacketDistributor.sendToServer(new CreativeBenchmarkActionPayload(
                        this.menu.getBlockPos(),
                        CreativeBenchmarkActionPayload.ACTION_CLEAR_FILTER,
                        0,
                        Optional.empty()
                ))
        ));

        this.directCableButton = addRenderableWidget(new FlatButton(
                x + 150, y + 84, 86, 14,
                Component.literal(I18n.get("beyondstorage.ui.benchmark.direct_on")),
                () -> ClientPacketDistributor.sendToServer(new CreativeBenchmarkActionPayload(
                        this.menu.getBlockPos(),
                        CreativeBenchmarkActionPayload.ACTION_TOGGLE_DIRECT_CABLE,
                        0,
                        Optional.empty()
                ))
        ));

        this.resetStatsButton = addRenderableWidget(new FlatButton(
                x + 239, y + 84, 49, 14,
                Component.literal(I18n.get("beyondstorage.ui.benchmark.btn_reset")),
                () -> ClientPacketDistributor.sendToServer(new CreativeBenchmarkActionPayload(
                        this.menu.getBlockPos(),
                        CreativeBenchmarkActionPayload.ACTION_RESET_STATS,
                        0,
                        Optional.empty()
                ))
        ));

        int rateStartX = x + 68;
        int rateY = y + 106;
        int rateW = 35;
        for (int i = 0; i < CreativeBenchmarkComponent.RATE_CAP_PRESETS.length; i++) {
            final int capValue = CreativeBenchmarkComponent.RATE_CAP_PRESETS[i];
            this.rateButtons[i] = addRenderableWidget(new FlatButton(
                    rateStartX + i * (rateW + 2),
                    rateY,
                    rateW,
                    14,
                    Component.literal(RATE_PRESET_LABELS[i]),
                    () -> ClientPacketDistributor.sendToServer(new CreativeBenchmarkActionPayload(
                            this.menu.getBlockPos(),
                            CreativeBenchmarkActionPayload.ACTION_SET_RATE_CAP,
                            capValue,
                            Optional.empty()
                    ))
            ));
        }

        this.cachedCreativeBadge = I18n.get("beyondstorage.ui.benchmark.creative_badge");
        this.cachedSectionThroughput = I18n.get("beyondstorage.ui.benchmark.section_throughput");
        this.cachedSectionFilter = I18n.get("beyondstorage.ui.benchmark.section_filter");
        this.cachedKpiRateLabel = I18n.get("beyondstorage.ui.benchmark.kpi_rate");
        this.cachedKpiPeakLabel = I18n.get("beyondstorage.ui.benchmark.kpi_peak");
        this.cachedKpiTotalLabel = I18n.get("beyondstorage.ui.benchmark.kpi_total");
        this.cachedCapLabel = I18n.get("beyondstorage.ui.benchmark.label_cap");
        CreativeBenchmarkTelemetryPayload cached = ClientPayloadHandlers.consumeCachedBenchmarkTelemetry(this.menu.getBlockPos());
        if (cached != null) {
            applyTelemetry(cached);
        } else {
            rebuildCachedLabels(null);
        }
    }

    public void applyTelemetry(CreativeBenchmarkTelemetryPayload payload) {
        this.telemetry = payload;
        rebuildCachedLabels(payload);
    }

    private void rebuildCachedLabels(@Nullable CreativeBenchmarkTelemetryPayload p) {
        byte mode = (p != null) ? p.mode() : BenchmarkMode.POOL_SOURCE;
        this.cachedTitle = I18n.get(mode == BenchmarkMode.DRAIN_SINK
                ? "block.beyondstorage.creative_item_drain"
                : "block.beyondstorage.creative_item_pool");
        this.cachedModeBadge = I18n.get(BenchmarkMode.badgeTranslationKey(mode));
        this.cachedModeColor = (mode == BenchmarkMode.DRAIN_SINK) ? UiTokens.STATUS_AMBER : UiTokens.ACCENT_CYAN;

        long netId = (p != null) ? p.networkId() : 0L;
        if (netId > 0L) {
            this.cachedNetBadge = I18n.get("beyondstorage.ui.benchmark.net_prefix", netId);
            this.cachedNetColor = UiTokens.STATUS_EMERALD;
        } else {
            this.cachedNetBadge = I18n.get("beyondstorage.ui.benchmark.standalone");
            this.cachedNetColor = UiTokens.TEXT_SECONDARY;
        }

        byte status = (p != null) ? p.bottleneckStatus() : BenchmarkBottleneck.IDLE;
        this.cachedStatusBadge = I18n.get(BenchmarkBottleneck.translationKey(status));
        this.cachedStatusColor = BenchmarkBottleneck.semanticColor(status);

        long rate = (p != null) ? p.itemsPerSecond() : 0L;
        long bw = (p != null) ? p.averageBwPerTick() : 0L;
        long peak = (p != null) ? p.peakItemsPerSecond() : 0L;
        long total = (p != null) ? p.totalTransferred() : 0L;
        this.cachedRateLine = UiNumberFormatter.formatCompact(rate) + "/s";
        this.cachedBwLine = UiNumberFormatter.formatCompact(bw) + " BW/t";
        this.cachedPeakLine = UiNumberFormatter.formatCompact(peak) + "/s";
        this.cachedTotalLine = UiNumberFormatter.formatCompact(total);

        CreativeBenchmarkComponent cfg = (p != null) ? p.config() : CreativeBenchmarkComponent.DEFAULT;
        if (cfg.filterItem().isPresent()) {
            this.cachedFilterStack = cfg.filterItem().get().create();
            String displayName = this.cachedFilterStack.getHoverName().getString();
            this.cachedFilterName = clipToWidth(displayName, 66);
            this.cachedFilterHint = "";
        } else {
            this.cachedFilterStack = ItemStack.EMPTY;
            this.cachedFilterName = "";
            this.cachedFilterHint = clipToWidth(I18n.get(mode == BenchmarkMode.DRAIN_SINK
                    ? "beyondstorage.ui.benchmark.any_item"
                    : "beyondstorage.ui.benchmark.pool_empty_hint"), 66);
        }

        if (this.directCableButton != null) {
            this.directCableButton.setMessage(Component.literal(I18n.get(cfg.directCableTransfer()
                    ? "beyondstorage.ui.benchmark.direct_on"
                    : "beyondstorage.ui.benchmark.direct_off")));
            this.directCableButton.setToggled(cfg.directCableTransfer());
        }
        int activeCap = cfg.maxItemsPerTick();
        for (int i = 0; i < this.rateButtons.length; i++) {
            FlatButton btn = this.rateButtons[i];
            if (btn != null) {
                btn.setToggled(CreativeBenchmarkComponent.RATE_CAP_PRESETS[i] == activeCap);
            }
        }
    }

    private String clipToWidth(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "…";
        int ellW = this.font.width(ellipsis);
        int end = text.length();
        while (end > 0 && this.font.width(text.substring(0, end)) + ellW > maxWidth) {
            end--;
        }
        return (end == 0) ? ellipsis : text.substring(0, end) + ellipsis;
    }

    private boolean isOverPhantomSlot(double mouseX, double mouseY) {
        int sx = this.leftPos + PHANTOM_SLOT_X;
        int sy = this.topPos + PHANTOM_SLOT_Y;
        return mouseX >= sx && mouseX < sx + 18 && mouseY >= sy && mouseY < sy + 18;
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
        g.text(this.font, this.cachedTitle, x + 6, y + 6, UiTokens.TEXT_PRIMARY, false);

        int right = x + this.imageWidth - 6;
        right = StatusBadge.drawRight(g, this.font, right, y + 4, this.cachedNetBadge, this.cachedNetColor);
        right = StatusBadge.drawRight(g, this.font, right, y + 4, this.cachedCreativeBadge, UiTokens.CREATIVE_VIOLET);
        StatusBadge.drawRight(g, this.font, right, y + 4, this.cachedModeBadge, this.cachedModeColor);

        // KPI panel
        SharpPanel.drawPanel(g, x + KPI_PANEL_X, y + KPI_PANEL_Y, KPI_PANEL_W, KPI_PANEL_H);
        g.text(this.font, this.cachedSectionThroughput,
                x + KPI_PANEL_X + 6, y + KPI_PANEL_Y + 4, UiTokens.TEXT_SECONDARY, false);
        StatusBadge.drawRight(g, this.font, x + KPI_PANEL_X + KPI_PANEL_W - 6, y + KPI_PANEL_Y + 3,
                this.cachedStatusBadge, this.cachedStatusColor);

        int tileY = y + KPI_PANEL_Y + 16;
        int tileW = 90;
        drawKpiTile(g, x + KPI_PANEL_X + 6, tileY, tileW,
                this.cachedKpiRateLabel, this.cachedRateLine, this.cachedBwLine, UiTokens.ACCENT_CYAN);
        drawKpiTile(g, x + KPI_PANEL_X + 99, tileY, tileW,
                this.cachedKpiPeakLabel, this.cachedPeakLine, "", UiTokens.STATUS_EMERALD);
        drawKpiTile(g, x + KPI_PANEL_X + 192, tileY, tileW,
                this.cachedKpiTotalLabel, this.cachedTotalLine, "", UiTokens.TEXT_PRIMARY);

        // Config panel
        SharpPanel.drawPanel(g, x + CONFIG_PANEL_X, y + CONFIG_PANEL_Y, CONFIG_PANEL_W, CONFIG_PANEL_H);
        g.text(this.font, this.cachedSectionFilter,
                x + CONFIG_PANEL_X + 6, y + CONFIG_PANEL_Y + 3, UiTokens.TEXT_SECONDARY, false);

        int slotX = x + PHANTOM_SLOT_X;
        int slotY = y + PHANTOM_SLOT_Y;
        SharpPanel.drawSlotFrame(g, slotX + 1, slotY + 1);
        if (isOverPhantomSlot(mouseX, mouseY)) {
            g.outline(slotX, slotY, 18, 18, UiTokens.ACCENT_CYAN);
        }
        if (!this.cachedFilterStack.isEmpty()) {
            g.item(this.cachedFilterStack, slotX + 1, slotY + 1);
            g.text(this.font, this.cachedFilterName, x + 80, y + 90, UiTokens.TEXT_PRIMARY, false);
        } else {
            g.text(this.font, this.cachedFilterHint, x + 80, y + 90, UiTokens.TEXT_SECONDARY, false);
        }

        g.text(this.font, this.cachedCapLabel, x + 12, y + 109, UiTokens.TEXT_SECONDARY, false);

        // Player inventory panel
        SharpPanel.drawPanel(g, x + CreativeBenchmarkMenu.INV_LEFT_X - 3, y + CreativeBenchmarkMenu.INV_TOP_Y - 3, 168, 80);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                SharpPanel.drawSlotFrame(g,
                        x + CreativeBenchmarkMenu.INV_LEFT_X + col * 18,
                        y + CreativeBenchmarkMenu.INV_TOP_Y + row * 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            SharpPanel.drawSlotFrame(g,
                    x + CreativeBenchmarkMenu.INV_LEFT_X + col * 18,
                    y + CreativeBenchmarkMenu.INV_TOP_Y + 58);
        }
    }

    private void drawKpiTile(GuiGraphicsExtractor g, int x, int y, int w, String label, String value, String sub, int valueColor) {
        g.fill(x, y, x + w, y + 23, UiTokens.BG_DEEP);
        g.outline(x, y, w, 23, UiTokens.BORDER_LINE);
        g.text(this.font, label, x + 4, y + 3, UiTokens.TEXT_SECONDARY, false);
        int vw = this.font.width(value);
        g.text(this.font, value, x + w - 4 - vw, y + 3, valueColor, false);
        if (!sub.isEmpty()) {
            int sw = this.font.width(sub);
            g.text(this.font, sub, x + w - 4 - sw, y + 13, UiTokens.TEXT_SECONDARY, false);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (isOverPhantomSlot(event.x(), event.y())) {
            ItemStack carried = this.menu.getCarried();
            if (event.button() == 1 || carried.isEmpty()) {
                ClientPacketDistributor.sendToServer(new CreativeBenchmarkActionPayload(
                        this.menu.getBlockPos(),
                        CreativeBenchmarkActionPayload.ACTION_CLEAR_FILTER,
                        0,
                        Optional.empty()
                ));
            } else {
                Optional<ItemStackTemplate> template = CreativeBenchmarkComponent.fromStack(carried);
                ClientPacketDistributor.sendToServer(new CreativeBenchmarkActionPayload(
                        this.menu.getBlockPos(),
                        CreativeBenchmarkActionPayload.ACTION_SET_FILTER,
                        0,
                        template
                ));
            }
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        if (isOverPhantomSlot(mouseX, mouseY) && !this.cachedFilterStack.isEmpty()) {
            g.setTooltipForNextFrame(this.font, this.cachedFilterStack, mouseX, mouseY);
        } else {
            extractTooltip(g, mouseX, mouseY);
        }
    }

    @Override
    public void onClose() {
        ClientPayloadHandlers.clearBenchmarkCache(this.menu.getBlockPos());
        super.onClose();
    }
}
