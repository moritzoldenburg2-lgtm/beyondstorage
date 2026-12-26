package de.mts.beyondstorage.neoforge.client.screen;

import de.mts.beyondstorage.core.research.EnergyClass;
import de.mts.beyondstorage.core.research.KernelStatus;
import de.mts.beyondstorage.core.research.ResearchStartResult;
import de.mts.beyondstorage.core.research.ResearchTier;
import de.mts.beyondstorage.neoforge.client.network.ClientPayloadHandlers;
import de.mts.beyondstorage.neoforge.client.ui.FlatButton;
import de.mts.beyondstorage.neoforge.client.ui.SharpPanel;
import de.mts.beyondstorage.neoforge.client.ui.StatusBadge;
import de.mts.beyondstorage.neoforge.client.ui.TelemetryBar;
import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.menu.ResearchBayMenu;
import de.mts.beyondstorage.neoforge.network.ResearchBayActionPayload;
import de.mts.beyondstorage.neoforge.network.ResearchBayTelemetryPayload;
import de.mts.beyondstorage.neoforge.research.ResearchStationBridge;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * Industrial datacenter UI for {@code beyondstorage:research_bay} with 2 sub-tabs:
 * <ul>
 *     <li>{@code [1 · ANALYSIS]} — preview slot, station telemetry card, 2-step destructive
 *         hardware scan confirmation, active scan bar w/ ETA, and Stage-2 recipe list</li>
 *     <li>{@code [2 · KERNEL RAM]} — resident kernel RAM telemetry bar and researched kernel
 *         load/unload manager</li>
 * </ul>
 */
public final class ResearchBayScreen extends AbstractContainerScreen<ResearchBayMenu> {
    private static final long CONFIRM_WINDOW_MS = 3_000L;

    private static final int TAB_Y = 23;
    private static final int TAB_H = 14;
    private static final int TAB_ANALYSIS = 0;
    private static final int TAB_KERNELS = 1;

    private static final int MAIN_Y = 40;
    private static final int MAIN_H = 108;

    private static final int LEFT_PANEL_X = 6;
    private static final int LEFT_PANEL_W = 158;

    private static final int RIGHT_PANEL_X = 168;
    private static final int RIGHT_PANEL_W = 166;
    private static final int RECIPE_LIST_Y = 56;
    private static final int RECIPE_ROW_H = 17;
    private static final int RECIPE_VISIBLE_ROWS = 5;

    private static final int KERNEL_PANEL_X = 6;
    private static final int KERNEL_PANEL_W = 328;
    private static final int KERNEL_LIST_Y = 69;
    private static final int KERNEL_ROW_H = 18;
    private static final int KERNEL_VISIBLE_ROWS = 4;

    private static final int INV_PANEL_X = 83;
    private static final int INV_PANEL_Y = 151;
    private static final int INV_PANEL_W = 174;
    private static final int INV_PANEL_H = 83;

    private @Nullable ResearchBayTelemetryPayload telemetry;
    private @Nullable FlatButton tabAnalysisBtn;
    private @Nullable FlatButton tabKernelsBtn;
    private @Nullable FlatButton analyzeHardwareBtn;

    private int activeTab = TAB_ANALYSIS;
    private int recipeScrollOffset;
    private int kernelScrollOffset;

    private long armedUntilMillis;
    private String lastPreviewKey = "";

    public ResearchBayScreen(ResearchBayMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title, ResearchBayMenu.IMAGE_WIDTH, ResearchBayMenu.IMAGE_HEIGHT);
    }

    @Override
    protected void init() {
        super.init();
        int x = this.leftPos;
        int y = this.topPos;

        this.tabAnalysisBtn = addRenderableWidget(new FlatButton(
                x + 6, y + TAB_Y, 102, TAB_H,
                Component.literal(I18n.get("beyondstorage.ui.research.tab_analysis")),
                () -> switchTab(TAB_ANALYSIS)
        ));
        this.tabKernelsBtn = addRenderableWidget(new FlatButton(
                x + 110, y + TAB_Y, 110, TAB_H,
                Component.literal(I18n.get("beyondstorage.ui.research.tab_kernels")),
                () -> switchTab(TAB_KERNELS)
        ));
        this.analyzeHardwareBtn = addRenderableWidget(new FlatButton(
                x + LEFT_PANEL_X + 6, y + MAIN_Y + 64, LEFT_PANEL_W - 12, 14,
                Component.literal(I18n.get("beyondstorage.ui.research.btn_analyze_hardware")),
                this::onAnalyzeHardwareClicked
        ));

        ResearchBayTelemetryPayload cached =
                ClientPayloadHandlers.consumeCachedResearchBayTelemetry(this.menu.getResearchBayPos());
        if (cached != null) {
            this.telemetry = cached;
        }
        this.lastPreviewKey = currentPreviewSignature();
        updateWidgets();
    }

    @Override
    public void removed() {
        ClientPayloadHandlers.clearResearchBayCache(this.menu.getResearchBayPos());
        super.removed();
    }

    public void applyTelemetry(ResearchBayTelemetryPayload payload) {
        this.telemetry = payload;
        clampScrollOffsets();
        updateWidgets();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        String sig = currentPreviewSignature();
        if (!sig.equals(this.lastPreviewKey)) {
            this.lastPreviewKey = sig;
            this.armedUntilMillis = 0L;
        }
        if (this.armedUntilMillis > 0L && Util.getMillis() >= this.armedUntilMillis) {
            this.armedUntilMillis = 0L;
        }
        updateWidgets();
    }

    private void switchTab(int tab) {
        if (this.activeTab != tab) {
            this.activeTab = tab;
            this.armedUntilMillis = 0L;
            updateWidgets();
        }
    }

    private String currentPreviewSignature() {
        ItemStack stack = this.menu.getPreviewItem();
        if (stack.isEmpty()) {
            return "";
        }
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id + "#" + stack.getCount();
    }

    private void onAnalyzeHardwareClicked() {
        if (this.telemetry == null || !this.telemetry.hasPreview()
                || this.telemetry.previewStartStatus() != ResearchStartResult.OK) {
            this.armedUntilMillis = 0L;
            return;
        }
        long now = Util.getMillis();
        if (this.armedUntilMillis > now) {
            this.armedUntilMillis = 0L;
            ClientPacketDistributor.sendToServer(new ResearchBayActionPayload(
                    this.menu.getResearchBayPos(),
                    ResearchBayActionPayload.ACTION_START_HARDWARE_ANALYSIS,
                    (short) 0,
                    0
            ));
        } else {
            this.armedUntilMillis = now + CONFIRM_WINDOW_MS;
        }
        updateWidgets();
    }

    private void updateWidgets() {
        if (this.tabAnalysisBtn != null) {
            this.tabAnalysisBtn.setToggled(this.activeTab == TAB_ANALYSIS);
            this.tabAnalysisBtn.setAccentColor(UiTokens.ACCENT_CYAN);
        }
        if (this.tabKernelsBtn != null) {
            this.tabKernelsBtn.setToggled(this.activeTab == TAB_KERNELS);
            this.tabKernelsBtn.setAccentColor(UiTokens.ACCENT_CYAN);
        }
        if (this.analyzeHardwareBtn != null) {
            boolean show = (this.activeTab == TAB_ANALYSIS);
            this.analyzeHardwareBtn.visible = show;
            boolean canStart = show
                    && this.telemetry != null
                    && this.telemetry.hasPreview()
                    && this.telemetry.previewStartStatus() == ResearchStartResult.OK;
            this.analyzeHardwareBtn.active = canStart;

            long now = Util.getMillis();
            if (canStart && this.armedUntilMillis > now) {
                long secs = Math.max(1L, (this.armedUntilMillis - now + 999L) / 1_000L);
                this.analyzeHardwareBtn.setToggled(true);
                this.analyzeHardwareBtn.setAccentColor(UiTokens.STATUS_CRIMSON);
                this.analyzeHardwareBtn.setMessage(Component.literal(
                        I18n.get("beyondstorage.ui.research.btn_confirm_destroy", Long.toString(secs))
                ));
            } else {
                if (this.armedUntilMillis > 0L && !canStart) {
                    this.armedUntilMillis = 0L;
                }
                this.analyzeHardwareBtn.setToggled(false);
                this.analyzeHardwareBtn.setAccentColor(UiTokens.STATUS_AMBER);
                this.analyzeHardwareBtn.setMessage(Component.literal(
                        I18n.get("beyondstorage.ui.research.btn_analyze_hardware")
                ));
            }
        }
    }

    private void clampScrollOffsets() {
        int recipeCount = (this.telemetry != null) ? this.telemetry.recipes().size() : 0;
        int maxRecipeScroll = Math.max(0, recipeCount - RECIPE_VISIBLE_ROWS);
        this.recipeScrollOffset = Math.clamp(this.recipeScrollOffset, 0, maxRecipeScroll);

        int kernelCount = (this.telemetry != null) ? this.telemetry.kernels().size() : 0;
        int maxKernelScroll = Math.max(0, kernelCount - KERNEL_VISIBLE_ROWS);
        this.kernelScrollOffset = Math.clamp(this.kernelScrollOffset, 0, maxKernelScroll);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
    }

    @Override
    protected void extractSlots(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        for (Slot slot : this.menu.slots) {
            if (slot.index == 0 && this.activeTab != TAB_ANALYSIS) {
                continue;
            }
            extractSlot(g, slot, mouseX, mouseY);
        }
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
        String title = I18n.get("beyondstorage.ui.research.title");
        g.text(this.font, title, x + 6, y + 6, UiTokens.TEXT_PRIMARY, false);

        long gcuPerSec = (this.telemetry != null) ? this.telemetry.effectiveGcuPerSec() : 0L;
        String gpuLabel = I18n.get("beyondstorage.ui.research.gpu_rate", UiNumberFormatter.formatCompact(gcuPerSec));
        g.text(this.font, " · " + gpuLabel, x + 6 + this.font.width(title), y + 6, UiTokens.ACCENT_CYAN, false);

        drawHeaderBadge(g, x + this.imageWidth - 6, y + 4);

        // Right-aligned RAM summary on the sub-tab row
        long ramUsed = (this.telemetry != null) ? this.telemetry.kernelRamUsedMb() : 0L;
        long ramTotal = (this.telemetry != null) ? this.telemetry.totalRamMb() : 0L;
        String ramSummary = I18n.get("beyondstorage.ui.research.ram_summary",
                UiNumberFormatter.formatRamMb(ramUsed),
                UiNumberFormatter.formatRamMb(ramTotal));
        int rw = this.font.width(ramSummary);
        g.text(this.font, ramSummary, x + this.imageWidth - 6 - rw, y + TAB_Y + 3, UiTokens.TEXT_SECONDARY, false);

        if (this.activeTab == TAB_ANALYSIS) {
            renderAnalysisTab(g, x, y, mouseX, mouseY);
        } else {
            renderKernelsTab(g, x, y, mouseX, mouseY);
        }

        // Player inventory panel + 36 sharp slots
        SharpPanel.drawPanel(g, x + INV_PANEL_X, y + INV_PANEL_Y, INV_PANEL_W, INV_PANEL_H);
        for (int i = 1; i < this.menu.slots.size(); i++) {
            Slot slot = this.menu.slots.get(i);
            SharpPanel.drawSlotFrame(g, x + slot.x, y + slot.y);
        }
    }

    private void drawHeaderBadge(GuiGraphicsExtractor g, int rightX, int y) {
        if (this.telemetry == null || this.telemetry.networkId() <= 0L) {
            StatusBadge.drawRight(g, this.font, rightX, y,
                    I18n.get("beyondstorage.ui.research.status_offline"), UiTokens.STATUS_CRIMSON);
        } else if (!this.telemetry.powered()) {
            StatusBadge.drawRight(g, this.font, rightX, y,
                    I18n.get("beyondstorage.ui.research.status_unpowered"), UiTokens.STATUS_CRIMSON);
        } else if (this.telemetry.hasPortDeficit()) {
            StatusBadge.drawRight(g, this.font, rightX, y,
                    I18n.get("beyondstorage.ui.research.status_no_port"), UiTokens.STATUS_AMBER);
        } else if (this.telemetry.jobActive()) {
            StatusBadge.drawRight(g, this.font, rightX, y,
                    I18n.get("beyondstorage.ui.research.status_scanning"), UiTokens.ACCENT_CYAN);
        } else {
            StatusBadge.drawRight(g, this.font, rightX, y,
                    I18n.get("beyondstorage.ui.research.status_online"), UiTokens.STATUS_EMERALD);
        }
    }

    private void renderAnalysisTab(GuiGraphicsExtractor g, int x, int y, int mouseX, int mouseY) {
        // Left panel: preview slot + station info + 2-step confirm button + active scan bar
        int lx = x + LEFT_PANEL_X;
        int ly = y + MAIN_Y;
        SharpPanel.drawPanel(g, lx, ly, LEFT_PANEL_W, MAIN_H);

        int slotFrameBorder = (this.telemetry != null && this.telemetry.hasPreview())
                ? (this.telemetry.previewStartStatus() == ResearchStartResult.OK
                ? UiTokens.ACCENT_CYAN : UiTokens.STATUS_AMBER)
                : UiTokens.BORDER_LINE;
        SharpPanel.draw(g, x + ResearchBayMenu.PREVIEW_SLOT_X - 1, y + ResearchBayMenu.PREVIEW_SLOT_Y - 1,
                18, 18, UiTokens.SLOT_SURFACE, slotFrameBorder, false);

        int infoX = lx + 30;
        int infoW = LEFT_PANEL_W - 36;
        if (this.telemetry != null && this.telemetry.hasPreview()) {
            Identifier stId = Identifier.tryParse(this.telemetry.previewStationId());
            String stName = (stId != null)
                    ? ResearchStationBridge.formatDisplayName(stId)
                    : this.telemetry.previewStationId();
            g.text(this.font, clipToWidth(stName, infoW), infoX, ly + 6, UiTokens.TEXT_PRIMARY, false);

            // [CLASS A/B/C] + [TIER 1/2] badges
            int bx = infoX;
            bx += StatusBadge.draw(g, this.font, bx, ly + 17,
                    energyClassLabel(this.telemetry.previewEnergyClass()),
                    energyClassColor(this.telemetry.previewEnergyClass())) + 3;
            StatusBadge.draw(g, this.font, bx, ly + 17,
                    tierLabel(this.telemetry.previewTier()),
                    this.telemetry.previewTier() == ResearchTier.TIER_2_RECIPE_ANALYSIS
                            ? UiTokens.STATUS_AMBER : UiTokens.ACCENT_CYAN);

            String costLine = I18n.get("beyondstorage.ui.research.metrics_cost",
                    UiNumberFormatter.formatCompact(this.telemetry.previewRequiredGcu()),
                    UiNumberFormatter.formatRamMb(this.telemetry.previewResidentRamMb()));
            g.text(this.font, clipToWidth(costLine, LEFT_PANEL_W - 12), lx + 6, ly + 33, UiTokens.TEXT_SECONDARY, false);

            String feMult = String.format(Locale.ROOT, "%.1f", this.telemetry.previewFeMultiplierBps() / 10_000.0);
            String cpuExp = String.format(Locale.ROOT, "%.2f", this.telemetry.previewCpuExponentBps() / 10_000.0);
            String multLine = I18n.get("beyondstorage.ui.research.metrics_mult", feMult, cpuExp);
            g.text(this.font, clipToWidth(multLine, LEFT_PANEL_W - 12), lx + 6, ly + 43, UiTokens.TEXT_SECONDARY, false);

            byte status = this.telemetry.previewStartStatus();
            int statusColor = (status == ResearchStartResult.OK) ? UiTokens.STATUS_EMERALD
                    : (status == ResearchStartResult.ALREADY_RESEARCHED ? UiTokens.ACCENT_CYAN : UiTokens.STATUS_CRIMSON);
            g.text(this.font, clipToWidth(startStatusText(status), LEFT_PANEL_W - 12),
                    lx + 6, ly + 53, statusColor, false);
        } else {
            g.text(this.font, I18n.get("beyondstorage.ui.research.preview_empty"),
                    infoX, ly + 12, UiTokens.TEXT_SECONDARY, false);
        }

        // Active scan telemetry bar w/ ETA
        int barX = lx + 6;
        int barW = LEFT_PANEL_W - 12;
        if (this.telemetry != null && this.telemetry.jobActive() && this.telemetry.requiredGcu() > 0L) {
            double ratio = Math.clamp((double) this.telemetry.completedGcu() / (double) this.telemetry.requiredGcu(), 0.0, 1.0);
            int pct = (int) Math.round(ratio * 100.0);
            long remGcu = Math.max(0L, this.telemetry.requiredGcu() - this.telemetry.completedGcu());
            long effGcu = this.telemetry.effectiveGcuPerSec();
            int multBps = 10_000 + Math.max(0, this.telemetry.researchSpeedBonusBps());
            long etaTicks = (effGcu > 0L)
                    ? (long) Math.ceil((remGcu * 20.0 * 10_000.0) / (effGcu * (double) multBps))
                    : Long.MAX_VALUE;
            String line = I18n.get("beyondstorage.ui.research.scan_progress",
                    this.telemetry.jobTargetName(),
                    Integer.toString(pct),
                    UiNumberFormatter.formatDurationTicks(etaTicks));
            g.text(this.font, clipToWidth(line, barW), barX, ly + 83, UiTokens.ACCENT_CYAN, false);
            TelemetryBar.drawSimple(g, barX, ly + 94, barW, 8, ratio, UiTokens.ACCENT_CYAN);
        } else {
            g.text(this.font, I18n.get("beyondstorage.ui.research.scan_idle"),
                    barX, ly + 83, UiTokens.TEXT_SECONDARY, false);
            TelemetryBar.drawSimple(g, barX, ly + 94, barW, 8, 0.0, UiTokens.LED_OFF);
        }

        // Right panel: Stage-2 recipe list
        int rx = x + RIGHT_PANEL_X;
        int ry = y + MAIN_Y;
        SharpPanel.drawPanel(g, rx, ry, RIGHT_PANEL_W, MAIN_H);
        g.text(this.font, I18n.get("beyondstorage.ui.research.section_recipes"),
                rx + 6, ry + 4, UiTokens.TEXT_SECONDARY, false);

        List<ResearchBayTelemetryPayload.RecipeUiEntry> recipes =
                (this.telemetry != null) ? this.telemetry.recipes() : List.of();
        String countStr = Integer.toString(recipes.size());
        g.text(this.font, countStr, rx + RIGHT_PANEL_W - 6 - this.font.width(countStr), ry + 4, UiTokens.TEXT_SECONDARY, false);
        g.horizontalLine(rx + 1, rx + RIGHT_PANEL_W - 2, ry + 14, UiTokens.BORDER_LINE);

        int listTop = y + RECIPE_LIST_Y;
        int listH = RECIPE_VISIBLE_ROWS * RECIPE_ROW_H;
        if (recipes.isEmpty()) {
            g.text(this.font, I18n.get("beyondstorage.ui.research.recipes_empty"),
                    rx + 6, listTop + 6, UiTokens.TEXT_SECONDARY, false);
            return;
        }

        g.enableScissor(rx + 2, listTop, rx + RIGHT_PANEL_W - 2, listTop + listH);
        int end = Math.min(recipes.size(), this.recipeScrollOffset + RECIPE_VISIBLE_ROWS);
        for (int i = this.recipeScrollOffset; i < end; i++) {
            ResearchBayTelemetryPayload.RecipeUiEntry entry = recipes.get(i);
            int rowY = listTop + (i - this.recipeScrollOffset) * RECIPE_ROW_H;
            g.fill(rx + 4, rowY + 1, rx + RIGHT_PANEL_W - 7, rowY + RECIPE_ROW_H - 1, UiTokens.BG_DEEP);
            g.outline(rx + 4, rowY + 1, RIGHT_PANEL_W - 11, RECIPE_ROW_H - 2, UiTokens.GRID_LINE_SUBTLE);

            renderResourceIcon(g, entry.outputId(), rx + 5, rowY);

            int btnRight = rx + RIGHT_PANEL_W - 9;
            int rightReserveX;
            if (entry.unlocked()) {
                String badgeText = I18n.get("beyondstorage.ui.research.badge_unlocked");
                int badgeW = StatusBadge.measureWidth(this.font, badgeText);
                StatusBadge.drawRight(g, this.font, btnRight, rowY + 3, badgeText, UiTokens.STATUS_EMERALD);
                rightReserveX = btnRight - badgeW - 3;
            } else {
                int bw = 44;
                int bx = btnRight - bw;
                int by = rowY + 3;
                int bh = 11;
                boolean canAnalyze = this.telemetry != null && !this.telemetry.jobActive()
                        && this.telemetry.effectiveGcuPerSec() > 0L
                        && isKernelReadyForRecipe(entry.kernelId());
                boolean hovered = canAnalyze && mouseX >= bx && mouseX < bx + bw && mouseY >= by && mouseY < by + bh;
                g.fill(bx, by, bx + bw, by + bh, hovered ? UiTokens.SLOT_SURFACE_HOVER : UiTokens.SLOT_SURFACE);
                g.outline(bx, by, bw, bh, hovered ? UiTokens.ACCENT_CYAN : (canAnalyze ? UiTokens.BORDER_LINE : UiTokens.GRID_LINE_SUBTLE));
                String txt = I18n.get("beyondstorage.ui.research.btn_analyze_recipe");
                g.text(this.font, txt, bx + (bw - this.font.width(txt)) / 2, by + 2,
                        canAnalyze ? (hovered ? UiTokens.ACCENT_CYAN : UiTokens.TEXT_PRIMARY) : UiTokens.TEXT_SECONDARY, false);
                rightReserveX = bx - 3;
            }

            final float textScale = 0.75f;
            int textLeftX = rx + 23;
            int availUnscaledW = Math.max(12, (int) ((rightReserveX - textLeftX) / textScale));
            String label = clipToWidth(entry.label(), availUnscaledW);
            String gcuText = UiNumberFormatter.formatCompact(entry.requiredGcu()) + " GCU";
            float gcuDrawX = rightReserveX - (this.font.width(gcuText) * textScale);
            if (gcuDrawX < textLeftX) {
                gcuDrawX = textLeftX;
            }

            g.pose().pushMatrix();
            g.pose().translate((float) textLeftX, (float) (rowY + 2));
            g.pose().scale(textScale, textScale);
            g.text(this.font, label, 0, 0, UiTokens.TEXT_PRIMARY, false);
            g.pose().popMatrix();

            g.pose().pushMatrix();
            g.pose().translate(gcuDrawX, (float) (rowY + 9));
            g.pose().scale(textScale, textScale);
            g.text(this.font, gcuText, 0, 0, UiTokens.TEXT_SECONDARY, false);
            g.pose().popMatrix();
        }
        g.disableScissor();

        if (recipes.size() > RECIPE_VISIBLE_ROWS) {
            drawScrollbar(g, rx + RIGHT_PANEL_W - 5, listTop, listH, recipes.size(), RECIPE_VISIBLE_ROWS, this.recipeScrollOffset);
        }
    }

    private void renderKernelsTab(GuiGraphicsExtractor g, int x, int y, int mouseX, int mouseY) {
        int px = x + KERNEL_PANEL_X;
        int py = y + MAIN_Y;
        SharpPanel.drawPanel(g, px, py, KERNEL_PANEL_W, MAIN_H);

        long used = (this.telemetry != null) ? this.telemetry.kernelRamUsedMb() : 0L;
        long total = (this.telemetry != null) ? this.telemetry.totalRamMb() : 0L;
        double ratio = (total > 0L) ? Math.clamp((double) used / (double) total, 0.0, 1.0) : 0.0;

        g.text(this.font, I18n.get("beyondstorage.ui.research.section_kernel_ram"),
                px + 6, py + 5, UiTokens.TEXT_SECONDARY, false);
        String ramRight = UiNumberFormatter.formatRamMbSpaced(used) + " / " + UiNumberFormatter.formatRamMbSpaced(total);
        g.text(this.font, ramRight, px + KERNEL_PANEL_W - 6 - this.font.width(ramRight), py + 5,
                used > total ? UiTokens.STATUS_CRIMSON : UiTokens.TEXT_PRIMARY, false);

        int barColor = (used > total) ? UiTokens.STATUS_CRIMSON : (ratio > 0.8 ? UiTokens.STATUS_AMBER : UiTokens.ACCENT_CYAN);
        TelemetryBar.drawSimple(g, px + 6, py + 16, KERNEL_PANEL_W - 12, 8, ratio, barColor);

        List<ResearchBayTelemetryPayload.KernelUiEntry> kernels =
                (this.telemetry != null) ? this.telemetry.kernels() : List.of();
        int listTop = y + KERNEL_LIST_Y;
        int listH = KERNEL_VISIBLE_ROWS * KERNEL_ROW_H;
        if (kernels.isEmpty()) {
            g.text(this.font, I18n.get("beyondstorage.ui.research.kernels_empty"),
                    px + 6, listTop + 8, UiTokens.TEXT_SECONDARY, false);
            return;
        }

        g.enableScissor(px + 2, listTop, px + KERNEL_PANEL_W - 2, listTop + listH);
        int end = Math.min(kernels.size(), this.kernelScrollOffset + KERNEL_VISIBLE_ROWS);
        for (int i = this.kernelScrollOffset; i < end; i++) {
            ResearchBayTelemetryPayload.KernelUiEntry k = kernels.get(i);
            int rowY = listTop + (i - this.kernelScrollOffset) * KERNEL_ROW_H;
            g.fill(px + 5, rowY + 1, px + KERNEL_PANEL_W - 8, rowY + KERNEL_ROW_H - 1, UiTokens.BG_DEEP);
            g.outline(px + 5, rowY + 1, KERNEL_PANEL_W - 13, KERNEL_ROW_H - 2, UiTokens.GRID_LINE_SUBTLE);

            Identifier stId = Identifier.tryParse(k.stationId());
            String name = (stId != null) ? ResearchStationBridge.formatDisplayName(stId) : k.stationId();
            g.text(this.font, clipToWidth(name, 96), px + 9, rowY + 5, UiTokens.TEXT_PRIMARY, false);

            StatusBadge.draw(g, this.font, px + 110, rowY + 3,
                    energyClassLabel(k.energyClass()), energyClassColor(k.energyClass()));

            String ramText = UiNumberFormatter.formatRamMb(k.residentRamMb());
            g.text(this.font, ramText, px + 158, rowY + 5, UiTokens.TEXT_SECONDARY, false);

            String multText = String.format(Locale.ROOT, "×%.1f", k.feMultiplierBps() / 10_000.0);
            g.text(this.font, multText, px + 194, rowY + 5, UiTokens.TEXT_SECONDARY, false);

            int badgeX = px + 220;
            String kBadge = kernelStatusLabel(k.status());
            int kColor = kernelStatusColor(k.status());
            StatusBadge.draw(g, this.font, badgeX, rowY + 3, kBadge, kColor);

            if (k.status() == KernelStatus.LOADED || k.status() == KernelStatus.UNLOADED) {
                int bw = 42;
                int bx = px + KERNEL_PANEL_W - 10 - bw;
                int by = rowY + 3;
                int bh = 12;
                boolean loaded = (k.status() == KernelStatus.LOADED);
                boolean hovered = mouseX >= bx && mouseX < bx + bw && mouseY >= by && mouseY < by + bh;
                g.fill(bx, by, bx + bw, by + bh, hovered ? UiTokens.SLOT_SURFACE_HOVER : UiTokens.SLOT_SURFACE);
                g.outline(bx, by, bw, bh, hovered ? UiTokens.ACCENT_CYAN : UiTokens.BORDER_LINE);
                String btnTxt = I18n.get(loaded
                        ? "beyondstorage.ui.research.btn_unload"
                        : "beyondstorage.ui.research.btn_load");
                g.text(this.font, btnTxt, bx + (bw - this.font.width(btnTxt)) / 2, by + 2,
                        hovered ? UiTokens.ACCENT_CYAN : UiTokens.TEXT_PRIMARY, false);
            }
        }
        g.disableScissor();

        if (kernels.size() > KERNEL_VISIBLE_ROWS) {
            drawScrollbar(g, px + KERNEL_PANEL_W - 6, listTop, listH, kernels.size(), KERNEL_VISIBLE_ROWS, this.kernelScrollOffset);
        }
    }

    private void drawScrollbar(GuiGraphicsExtractor g, int sx, int sy, int height, int total, int visible, int offset) {
        g.fill(sx, sy, sx + 3, sy + height, UiTokens.BG_DEEP);
        int maxOff = Math.max(1, total - visible);
        int thumbH = Math.max(10, (height * visible) / total);
        int thumbY = sy + ((height - thumbH) * offset) / maxOff;
        g.fill(sx, thumbY, sx + 3, thumbY + thumbH, UiTokens.ACCENT_CYAN);
    }

    private void renderResourceIcon(GuiGraphicsExtractor g, String rawId, int x, int y) {
        Identifier id = Identifier.tryParse(rawId);
        if (id != null) {
            if (BuiltInRegistries.ITEM.containsKey(id)) {
                Item item = BuiltInRegistries.ITEM.getValue(id);
                if (item != Items.AIR) {
                    g.fakeItem(new ItemStack(item), x, y);
                    return;
                }
            }
            if (BuiltInRegistries.FLUID.containsKey(id)) {
                Fluid fluid = BuiltInRegistries.FLUID.getValue(id);
                Item bucket = fluid.getBucket();
                if (bucket != Items.AIR) {
                    g.fakeItem(new ItemStack(bucket), x, y);
                    return;
                }
            }
        }
        g.fill(x + 2, y + 2, x + 14, y + 14, UiTokens.BORDER_LINE);
    }

    private boolean isKernelReadyForRecipe(short kernelId) {
        if (this.telemetry == null) {
            return false;
        }
        for (ResearchBayTelemetryPayload.KernelUiEntry k : this.telemetry.kernels()) {
            if (k.kernelId() == kernelId) {
                return k.researched() && k.status() != KernelStatus.SUSPENDED;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0.0 && this.telemetry != null) {
            int delta = (scrollY > 0.0) ? -1 : 1;
            if (this.activeTab == TAB_ANALYSIS) {
                int rx = this.leftPos + RIGHT_PANEL_X;
                int ry = this.topPos + MAIN_Y;
                if (mouseX >= rx && mouseX < rx + RIGHT_PANEL_W && mouseY >= ry && mouseY < ry + MAIN_H) {
                    this.recipeScrollOffset += delta;
                    clampScrollOffsets();
                    return true;
                }
            } else {
                int px = this.leftPos + KERNEL_PANEL_X;
                int py = this.topPos + MAIN_Y;
                if (mouseX >= px && mouseX < px + KERNEL_PANEL_W && mouseY >= py && mouseY < py + MAIN_H) {
                    this.kernelScrollOffset += delta;
                    clampScrollOffsets();
                    return true;
                }
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();

        // Suppress preview slot click hit-box while on Sub-Tab 2
        if (this.activeTab != TAB_ANALYSIS) {
            int sx = this.leftPos + ResearchBayMenu.PREVIEW_SLOT_X - 1;
            int sy = this.topPos + ResearchBayMenu.PREVIEW_SLOT_Y - 1;
            if (mx >= sx && mx < sx + 18 && my >= sy && my < sy + 18) {
                return true;
            }
        }

        if (event.button() == 0 && this.telemetry != null) {
            if (this.activeTab == TAB_ANALYSIS) {
                if (handleRecipeButtonClick(mx, my)) {
                    return true;
                }
            } else if (handleKernelButtonClick(mx, my)) {
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private boolean handleRecipeButtonClick(double mx, double my) {
        List<ResearchBayTelemetryPayload.RecipeUiEntry> recipes = this.telemetry.recipes();
        int rx = this.leftPos + RIGHT_PANEL_X;
        int listTop = this.topPos + RECIPE_LIST_Y;
        int end = Math.min(recipes.size(), this.recipeScrollOffset + RECIPE_VISIBLE_ROWS);
        for (int i = this.recipeScrollOffset; i < end; i++) {
            ResearchBayTelemetryPayload.RecipeUiEntry entry = recipes.get(i);
            if (entry.unlocked()) {
                continue;
            }
            int rowY = listTop + (i - this.recipeScrollOffset) * RECIPE_ROW_H;
            int bw = 44;
            int bx = rx + RIGHT_PANEL_W - 9 - bw;
            int by = rowY + 3;
            int bh = 11;
            if (mx >= bx && mx < bx + bw && my >= by && my < by + bh) {
                if (!this.telemetry.jobActive() && this.telemetry.effectiveGcuPerSec() > 0L
                        && isKernelReadyForRecipe(entry.kernelId())) {
                    ClientPacketDistributor.sendToServer(new ResearchBayActionPayload(
                            this.menu.getResearchBayPos(),
                            ResearchBayActionPayload.ACTION_START_RECIPE_ANALYSIS,
                            entry.kernelId(),
                            entry.recipeId()
                    ));
                    return true;
                }
            }
        }
        return false;
    }

    private boolean handleKernelButtonClick(double mx, double my) {
        List<ResearchBayTelemetryPayload.KernelUiEntry> kernels = this.telemetry.kernels();
        int px = this.leftPos + KERNEL_PANEL_X;
        int listTop = this.topPos + KERNEL_LIST_Y;
        int end = Math.min(kernels.size(), this.kernelScrollOffset + KERNEL_VISIBLE_ROWS);
        for (int i = this.kernelScrollOffset; i < end; i++) {
            ResearchBayTelemetryPayload.KernelUiEntry k = kernels.get(i);
            if (k.status() != KernelStatus.LOADED && k.status() != KernelStatus.UNLOADED) {
                continue;
            }
            int rowY = listTop + (i - this.kernelScrollOffset) * KERNEL_ROW_H;
            int bw = 42;
            int bx = px + KERNEL_PANEL_W - 10 - bw;
            int by = rowY + 3;
            int bh = 12;
            if (mx >= bx && mx < bx + bw && my >= by && my < by + bh) {
                ClientPacketDistributor.sendToServer(new ResearchBayActionPayload(
                        this.menu.getResearchBayPos(),
                        ResearchBayActionPayload.ACTION_TOGGLE_KERNEL_LOAD,
                        k.kernelId(),
                        0
                ));
                return true;
            }
        }
        return false;
    }

    private static String energyClassLabel(byte energyClass) {
        return switch (energyClass) {
            case EnergyClass.CLASS_B_CATALYST_FLUID -> I18n.get("beyondstorage.ui.research.class_b");
            case EnergyClass.CLASS_C_EXOTIC -> I18n.get("beyondstorage.ui.research.class_c");
            default -> I18n.get("beyondstorage.ui.research.class_a");
        };
    }

    private static int energyClassColor(byte energyClass) {
        return switch (energyClass) {
            case EnergyClass.CLASS_B_CATALYST_FLUID -> UiTokens.STATUS_AMBER;
            case EnergyClass.CLASS_C_EXOTIC -> UiTokens.STATUS_CRIMSON;
            default -> UiTokens.STATUS_EMERALD;
        };
    }

    private static String tierLabel(byte tier) {
        return (tier == ResearchTier.TIER_2_RECIPE_ANALYSIS)
                ? I18n.get("beyondstorage.ui.research.tier_2")
                : I18n.get("beyondstorage.ui.research.tier_1");
    }

    private static String kernelStatusLabel(byte status) {
        return switch (status) {
            case KernelStatus.LOADED -> I18n.get("beyondstorage.ui.research.kernel_loaded");
            case KernelStatus.SUSPENDED -> I18n.get("beyondstorage.ui.research.kernel_suspended");
            default -> I18n.get("beyondstorage.ui.research.kernel_unloaded");
        };
    }

    private static int kernelStatusColor(byte status) {
        return switch (status) {
            case KernelStatus.LOADED -> UiTokens.STATUS_EMERALD;
            case KernelStatus.SUSPENDED -> UiTokens.STATUS_CRIMSON;
            default -> UiTokens.STATUS_AMBER;
        };
    }

    private static String startStatusText(byte startResult) {
        return switch (startResult) {
            case ResearchStartResult.OK -> I18n.get("beyondstorage.ui.research.block_ready");
            case ResearchStartResult.BLOCKED_EXOTIC_NO_ADAPTER -> I18n.get("beyondstorage.ui.research.block_exotic_no_adapter");
            case ResearchStartResult.ALREADY_RESEARCHED -> I18n.get("beyondstorage.ui.research.block_already_researched");
            case ResearchStartResult.JOB_ALREADY_ACTIVE -> I18n.get("beyondstorage.ui.research.block_job_active");
            case ResearchStartResult.NO_GPU_AVAILABLE -> I18n.get("beyondstorage.ui.research.block_no_gpu");
            default -> I18n.get("beyondstorage.ui.research.block_not_virtualizable");
        };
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
}
