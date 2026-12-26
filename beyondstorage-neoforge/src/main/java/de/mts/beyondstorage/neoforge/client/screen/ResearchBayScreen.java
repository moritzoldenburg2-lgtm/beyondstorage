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
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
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

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Industrial datacenter UI for {@code beyondstorage:research_bay} with 2 sub-tabs:
 * <ul>
 *     <li>{@code [1 · ANALYSIS]} — preview slot, station telemetry card, 2-step destructive
 *         hardware scan confirmation, active scan bar w/ ETA, and searchable/filterable Stage-2 recipe list</li>
 *     <li>{@code [2 KERNELS]} — resident kernel RAM telemetry bar and researched kernel
 *         load/unload manager</li>
 * </ul>
 *
 * <p>Uses zero-frame-formatting: all formatted strings, clipped labels, and filtered Stage-2 recipe
 * rows are cached strictly when telemetry arrives or user filters/tab states change.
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
    private static final int RECIPE_TOOLBAR_Y = 55;
    private static final int RECIPE_LIST_Y = 69;
    private static final int RECIPE_ROW_H = 19;
    private static final int RECIPE_VISIBLE_ROWS = 4;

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
    private @Nullable EditBox stage2SearchBox;
    private @Nullable FlatButton machineFilterBtn;

    private int activeTab = TAB_ANALYSIS;
    private int recipeScrollOffset;
    private int kernelScrollOffset;

    private String stage2SearchText = "";
    private String selectedMachineFilter = ""; // "" means ALL
    private final List<String> availableMachines = new ArrayList<>();
    private final List<CachedRecipeRow> filteredRecipes = new ArrayList<>();
    private final List<CachedKernelRow> cachedKernels = new ArrayList<>();

    // Zero-frame-formatting cached strings
    private String lblTitle = "RESEARCH BAY";
    private String lblSectionRecipes = "STAGE-2 RECIPES";
    private String lblRecipesEmpty = "No Stage-2 recipes";
    private String lblBadgeUnlocked = "UNLOCKED";
    private String lblBtnAnalyzeRecipe = "ANALYZE";
    private String lblSectionKernelRam = "RESIDENT KERNEL RAM";
    private String lblKernelsEmpty = "No researched kernels";
    private String lblBtnLoad = "LOAD";
    private String lblBtnUnload = "UNLOAD";
    private String lblPreviewEmpty = "";
    private String lblScanIdle = "";
    private String lblMachineAll = "ALL";
    private String cachedGpuRateText = "";
    private String cachedRamSummaryText = "";
    private String cachedHeaderBadgeText = "";
    private int cachedHeaderBadgeColor = UiTokens.STATUS_CRIMSON;
    private String cachedRecipeCountText = "0";
    private String cachedKernelRamRight = "0 MB / 0 MB";
    private boolean cachedPreviewPresent;
    private String cachedPreviewName = "";
    private String cachedPreviewClassLabel = "";
    private int cachedPreviewClassColor = UiTokens.STATUS_EMERALD;
    private String cachedPreviewTierLabel = "";
    private int cachedPreviewTierColor = UiTokens.ACCENT_CYAN;
    private String cachedPreviewCostLine = "";
    private String cachedPreviewMultLine = "";
    private String cachedPreviewStatusLine = "";
    private int cachedPreviewStatusColor = UiTokens.TEXT_SECONDARY;
    private boolean cachedScanActive;
    private double cachedScanRatio;
    private String cachedScanLine = "";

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

        this.lblTitle = I18n.get("beyondstorage.ui.research.title");
        this.lblSectionRecipes = I18n.get("beyondstorage.ui.research.section_recipes");
        this.lblRecipesEmpty = I18n.get("beyondstorage.ui.research.recipes_empty");
        this.lblBadgeUnlocked = I18n.get("beyondstorage.ui.research.badge_unlocked");
        this.lblBtnAnalyzeRecipe = I18n.get("beyondstorage.ui.research.btn_analyze_recipe");
        this.lblSectionKernelRam = I18n.get("beyondstorage.ui.research.section_kernel_ram");
        this.lblKernelsEmpty = I18n.get("beyondstorage.ui.research.kernels_empty");
        this.lblBtnLoad = I18n.get("beyondstorage.ui.research.btn_load");
        this.lblBtnUnload = I18n.get("beyondstorage.ui.research.btn_unload");
        this.lblPreviewEmpty = I18n.get("beyondstorage.ui.research.preview_empty");
        this.lblScanIdle = I18n.get("beyondstorage.ui.research.scan_idle");
        this.lblMachineAll = I18n.exists("beyondstorage.ui.research.filter_all")
                ? I18n.get("beyondstorage.ui.research.filter_all")
                : "ALL";

        this.tabAnalysisBtn = addRenderableWidget(new FlatButton(
                x + 6, y + TAB_Y, 96, TAB_H,
                Component.literal(I18n.get("beyondstorage.ui.research.tab_analysis")),
                () -> switchTab(TAB_ANALYSIS)
        ));
        this.tabKernelsBtn = addRenderableWidget(new FlatButton(
                x + 104, y + TAB_Y, 84, TAB_H,
                Component.literal(I18n.get("beyondstorage.ui.research.tab_kernels")),
                () -> switchTab(TAB_KERNELS)
        ));
        this.analyzeHardwareBtn = addRenderableWidget(new FlatButton(
                x + LEFT_PANEL_X + 6, y + MAIN_Y + 64, LEFT_PANEL_W - 12, 14,
                Component.literal(I18n.get("beyondstorage.ui.research.btn_analyze_hardware")),
                this::onAnalyzeHardwareClicked
        ));

        String searchHint = I18n.exists("beyondstorage.ui.research.stage2_search_hint")
                ? I18n.get("beyondstorage.ui.research.stage2_search_hint")
                : "Search";
        this.stage2SearchBox = addRenderableWidget(new EditBox(
                this.font, x + RIGHT_PANEL_X + 4, y + RECIPE_TOOLBAR_Y, 92, 12,
                Component.literal(searchHint)
        ));
        this.stage2SearchBox.setMaxLength(48);
        this.stage2SearchBox.setBordered(true);
        this.stage2SearchBox.setTextColor(UiTokens.TEXT_PRIMARY);
        this.stage2SearchBox.setHint(Component.literal(searchHint).withColor(UiTokens.TEXT_SECONDARY));
        this.stage2SearchBox.setValue(this.stage2SearchText);
        this.stage2SearchBox.setResponder(text -> {
            this.stage2SearchText = text;
            this.recipeScrollOffset = 0;
            rebuildFilteredRecipes();
        });

        this.machineFilterBtn = addRenderableWidget(new FlatButton(
                x + RIGHT_PANEL_X + 98, y + RECIPE_TOOLBAR_Y, 64, 12,
                Component.literal(formatMachineFilterButtonText()),
                this::cycleMachineFilter
        ));

        ResearchBayTelemetryPayload cached =
                ClientPayloadHandlers.consumeCachedResearchBayTelemetry(this.menu.getResearchBayPos());
        if (cached != null) {
            this.telemetry = cached;
        }
        this.lastPreviewKey = currentPreviewSignature();
        rebuildTelemetryCache();
        updateWidgets();
    }

    @Override
    public void removed() {
        ClientPayloadHandlers.clearResearchBayCache(this.menu.getResearchBayPos());
        super.removed();
    }

    public void applyTelemetry(ResearchBayTelemetryPayload payload) {
        this.telemetry = payload;
        rebuildTelemetryCache();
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
            if (tab != TAB_ANALYSIS && this.stage2SearchBox != null) {
                this.stage2SearchBox.setFocused(false);
            }
            this.setFocused(null);
            updateWidgets();
        }
    }

    private void cycleMachineFilter() {
        if (this.availableMachines.isEmpty()) {
            this.selectedMachineFilter = "";
        } else if (this.selectedMachineFilter.isEmpty()) {
            this.selectedMachineFilter = this.availableMachines.getFirst();
        } else {
            int idx = this.availableMachines.indexOf(this.selectedMachineFilter);
            if (idx < 0 || idx + 1 >= this.availableMachines.size()) {
                this.selectedMachineFilter = "";
            } else {
                this.selectedMachineFilter = this.availableMachines.get(idx + 1);
            }
        }
        this.recipeScrollOffset = 0;
        if (this.machineFilterBtn != null) {
            this.machineFilterBtn.setMessage(Component.literal(formatMachineFilterButtonText()));
            this.machineFilterBtn.setToggled(!this.selectedMachineFilter.isEmpty());
        }
        rebuildFilteredRecipes();
    }

    private String formatMachineFilterButtonText() {
        String raw = this.selectedMachineFilter.isEmpty() ? this.lblMachineAll : this.selectedMachineFilter;
        return clipToWidth(raw, 58);
    }

    private void rebuildTelemetryCache() {
        long gcuPerSec = (this.telemetry != null) ? this.telemetry.effectiveGcuPerSec() : 0L;
        this.cachedGpuRateText = " · " + I18n.get("beyondstorage.ui.research.gpu_rate",
                UiNumberFormatter.formatCompact(gcuPerSec));

        long ramUsed = (this.telemetry != null) ? this.telemetry.kernelRamUsedMb() : 0L;
        long ramTotal = (this.telemetry != null) ? this.telemetry.totalRamMb() : 0L;
        this.cachedRamSummaryText = I18n.get("beyondstorage.ui.research.ram_summary",
                UiNumberFormatter.formatRamCompact(ramUsed),
                UiNumberFormatter.formatRamCompact(ramTotal));
        this.cachedKernelRamRight = UiNumberFormatter.formatRamPairCompact(ramUsed, ramTotal);

        if (this.telemetry == null || this.telemetry.networkId() <= 0L) {
            this.cachedHeaderBadgeText = I18n.get("beyondstorage.ui.research.status_offline");
            this.cachedHeaderBadgeColor = UiTokens.STATUS_CRIMSON;
        } else if (!this.telemetry.powered()) {
            this.cachedHeaderBadgeText = I18n.get("beyondstorage.ui.research.status_unpowered");
            this.cachedHeaderBadgeColor = UiTokens.STATUS_CRIMSON;
        } else if (this.telemetry.hasPortDeficit()) {
            this.cachedHeaderBadgeText = I18n.get("beyondstorage.ui.research.status_no_port");
            this.cachedHeaderBadgeColor = UiTokens.STATUS_AMBER;
        } else if (this.telemetry.jobActive()) {
            this.cachedHeaderBadgeText = I18n.get("beyondstorage.ui.research.status_scanning");
            this.cachedHeaderBadgeColor = UiTokens.ACCENT_CYAN;
        } else {
            this.cachedHeaderBadgeText = I18n.get("beyondstorage.ui.research.status_online");
            this.cachedHeaderBadgeColor = UiTokens.STATUS_EMERALD;
        }

        if (this.telemetry != null && this.telemetry.hasPreview()) {
            this.cachedPreviewPresent = true;
            Identifier stId = Identifier.tryParse(this.telemetry.previewStationId());
            String stName = (stId != null)
                    ? ResearchStationBridge.formatDisplayName(stId)
                    : this.telemetry.previewStationId();
            this.cachedPreviewName = clipToWidth(stName, LEFT_PANEL_W - 36);
            this.cachedPreviewClassLabel = energyClassLabel(this.telemetry.previewEnergyClass());
            this.cachedPreviewClassColor = energyClassColor(this.telemetry.previewEnergyClass());
            this.cachedPreviewTierLabel = tierLabel(this.telemetry.previewTier());
            this.cachedPreviewTierColor = (this.telemetry.previewTier() == ResearchTier.TIER_2_RECIPE_ANALYSIS)
                    ? UiTokens.STATUS_AMBER : UiTokens.ACCENT_CYAN;
            this.cachedPreviewCostLine = clipToWidth(I18n.get("beyondstorage.ui.research.metrics_cost",
                    UiNumberFormatter.formatCompact(this.telemetry.previewRequiredGcu()),
                    UiNumberFormatter.formatRamMb(this.telemetry.previewResidentRamMb())), LEFT_PANEL_W - 12);
            String feMult = String.format(Locale.ROOT, "%.1f", this.telemetry.previewFeMultiplierBps() / 10_000.0);
            String cpuExp = String.format(Locale.ROOT, "%.2f", this.telemetry.previewCpuExponentBps() / 10_000.0);
            this.cachedPreviewMultLine = clipToWidth(
                    I18n.get("beyondstorage.ui.research.metrics_mult", feMult, cpuExp),
                    LEFT_PANEL_W - 12);
            byte status = this.telemetry.previewStartStatus();
            this.cachedPreviewStatusColor = (status == ResearchStartResult.OK) ? UiTokens.STATUS_EMERALD
                    : (status == ResearchStartResult.ALREADY_RESEARCHED ? UiTokens.ACCENT_CYAN : UiTokens.STATUS_CRIMSON);
            this.cachedPreviewStatusLine = clipToWidth(startStatusText(status), LEFT_PANEL_W - 12);
        } else {
            this.cachedPreviewPresent = false;
            this.cachedPreviewName = "";
        }

        if (this.telemetry != null && this.telemetry.jobActive() && this.telemetry.requiredGcu() > 0L) {
            this.cachedScanActive = true;
            this.cachedScanRatio = Math.clamp(
                    (double) this.telemetry.completedGcu() / (double) this.telemetry.requiredGcu(), 0.0, 1.0);
            int pct = (int) Math.round(this.cachedScanRatio * 100.0);
            long remGcu = Math.max(0L, this.telemetry.requiredGcu() - this.telemetry.completedGcu());
            long effGcu = this.telemetry.effectiveGcuPerSec();
            int multBps = 10_000 + Math.max(0, this.telemetry.researchSpeedBonusBps());
            long etaTicks = (effGcu > 0L)
                    ? (long) Math.ceil((remGcu * 20.0 * 10_000.0) / (effGcu * (double) multBps))
                    : Long.MAX_VALUE;
            this.cachedScanLine = clipToWidth(I18n.get("beyondstorage.ui.research.scan_progress",
                    this.telemetry.jobTargetName(),
                    Integer.toString(pct),
                    UiNumberFormatter.formatDurationTicks(etaTicks)), LEFT_PANEL_W - 12);
        } else {
            this.cachedScanActive = false;
            this.cachedScanRatio = 0.0;
            this.cachedScanLine = "";
        }

        // Rebuild distinct researched Stage-2 machine names for the cycle filter
        this.availableMachines.clear();
        if (this.telemetry != null) {
            Set<String> distinct = new LinkedHashSet<>();
            for (ResearchBayTelemetryPayload.KernelUiEntry k : this.telemetry.kernels()) {
                if (k.researched() && k.researchTier() == ResearchTier.TIER_2_RECIPE_ANALYSIS) {
                    distinct.add(resolveStationDisplayName(k.stationId()));
                }
            }
            for (ResearchBayTelemetryPayload.RecipeUiEntry r : this.telemetry.recipes()) {
                String mName = resolveRecipeMachineName(r);
                if (!mName.isEmpty()) {
                    distinct.add(mName);
                }
            }
            this.availableMachines.addAll(distinct);
        }
        if (!this.selectedMachineFilter.isEmpty() && !this.availableMachines.contains(this.selectedMachineFilter)) {
            this.selectedMachineFilter = "";
        }
        if (this.machineFilterBtn != null) {
            this.machineFilterBtn.setMessage(Component.literal(formatMachineFilterButtonText()));
            this.machineFilterBtn.setToggled(!this.selectedMachineFilter.isEmpty());
        }

        // Rebuild kernel rows cache (Tab 2: 2 KERNELS) with guaranteed non-overlapping column margins
        this.cachedKernels.clear();
        if (this.telemetry != null) {
            for (ResearchBayTelemetryPayload.KernelUiEntry k : this.telemetry.kernels()) {
                String name = clipToWidth(resolveStationDisplayName(k.stationId()), 86);
                String classLabel = energyClassLabel(k.energyClass());
                int classColor = energyClassColor(k.energyClass());
                String tierText = tierShortLabel(k.researchTier());
                int tierColor = (k.researchTier() == ResearchTier.TIER_2_RECIPE_ANALYSIS)
                        ? UiTokens.STATUS_AMBER : UiTokens.ACCENT_CYAN;
                String ramText = UiNumberFormatter.formatRamMb(k.residentRamMb());
                String statusText = kernelStatusLabel(k.status());
                int statusColor = kernelStatusColor(k.status());
                this.cachedKernels.add(new CachedKernelRow(
                        k, name, classLabel, classColor, tierText, tierColor, ramText, statusText, statusColor
                ));
            }
        }

        rebuildFilteredRecipes();
    }

    private void rebuildFilteredRecipes() {
        this.filteredRecipes.clear();
        List<ResearchBayTelemetryPayload.RecipeUiEntry> all =
                (this.telemetry != null) ? this.telemetry.recipes() : List.of();
        String query = this.stage2SearchText.trim().toLowerCase(Locale.ROOT);

        for (ResearchBayTelemetryPayload.RecipeUiEntry r : all) {
            String machineName = resolveRecipeMachineName(r);
            if (!this.selectedMachineFilter.isEmpty() && !this.selectedMachineFilter.equals(machineName)) {
                continue;
            }
            if (!query.isEmpty()) {
                String haystack = (r.label() + " " + r.outputId() + " " + machineName).toLowerCase(Locale.ROOT);
                if (!haystack.contains(query)) {
                    continue;
                }
            }
            ItemStack icon = resolveIconStack(r.outputId());
            int rightReserveW = r.unlocked()
                    ? StatusBadge.measureWidth(this.font, this.lblBadgeUnlocked) + 4
                    : 48;
            int availPixels = Math.max(36, (RIGHT_PANEL_W - 9 - rightReserveW) - 23);
            int availUnscaled = (int) (availPixels / 0.75f);
            String clippedTitle = clipToWidth(r.label(), availUnscaled);
            String gcuStr = UiNumberFormatter.formatCompact(r.requiredGcu()) + " GCU";
            String subRaw = machineName.isEmpty() ? gcuStr : (machineName + " · " + gcuStr);
            String clippedSub = clipToWidth(subRaw, availUnscaled);
            this.filteredRecipes.add(new CachedRecipeRow(r, icon, clippedTitle, clippedSub));
        }

        this.cachedRecipeCountText = (this.filteredRecipes.size() == all.size())
                ? Integer.toString(all.size())
                : (this.filteredRecipes.size() + "/" + all.size());
        clampScrollOffsets();
    }

    private String resolveRecipeMachineName(ResearchBayTelemetryPayload.RecipeUiEntry r) {
        if (!r.machineName().isEmpty()) {
            Identifier maybeId = Identifier.tryParse(r.machineName());
            if (maybeId != null && r.machineName().indexOf(':') >= 0) {
                return resolveStationDisplayName(r.machineName());
            }
            return r.machineName();
        }
        if (this.telemetry != null) {
            for (ResearchBayTelemetryPayload.KernelUiEntry k : this.telemetry.kernels()) {
                if (k.kernelId() == r.kernelId()) {
                    return resolveStationDisplayName(k.stationId());
                }
            }
        }
        return "";
    }

    private static String resolveStationDisplayName(String stationId) {
        Identifier stId = Identifier.tryParse(stationId);
        if (stId != null) {
            if (BuiltInRegistries.BLOCK.containsKey(stId)) {
                return I18n.get(BuiltInRegistries.BLOCK.getValue(stId).getDescriptionId());
            }
            return ResearchStationBridge.formatDisplayName(stId);
        }
        return stationId;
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
        boolean isAnalysis = (this.activeTab == TAB_ANALYSIS);
        if (this.tabAnalysisBtn != null) {
            this.tabAnalysisBtn.setToggled(isAnalysis);
            this.tabAnalysisBtn.setAccentColor(UiTokens.ACCENT_CYAN);
        }
        if (this.tabKernelsBtn != null) {
            this.tabKernelsBtn.setToggled(!isAnalysis);
            this.tabKernelsBtn.setAccentColor(UiTokens.ACCENT_CYAN);
        }
        if (this.stage2SearchBox != null) {
            this.stage2SearchBox.visible = isAnalysis;
            this.stage2SearchBox.active = isAnalysis;
            this.stage2SearchBox.setEditable(isAnalysis);
            if (!isAnalysis) {
                this.stage2SearchBox.setFocused(false);
            }
        }
        if (this.machineFilterBtn != null) {
            this.machineFilterBtn.visible = isAnalysis;
            this.machineFilterBtn.active = isAnalysis;
        }
        if (this.analyzeHardwareBtn != null) {
            this.analyzeHardwareBtn.visible = isAnalysis;
            boolean canStart = isAnalysis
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
        int maxRecipeScroll = Math.max(0, this.filteredRecipes.size() - RECIPE_VISIBLE_ROWS);
        this.recipeScrollOffset = Math.clamp(this.recipeScrollOffset, 0, maxRecipeScroll);

        int maxKernelScroll = Math.max(0, this.cachedKernels.size() - KERNEL_VISIBLE_ROWS);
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
        g.text(this.font, this.lblTitle, x + 6, y + 6, UiTokens.TEXT_PRIMARY, false);
        g.text(this.font, this.cachedGpuRateText, x + 6 + this.font.width(this.lblTitle), y + 6, UiTokens.ACCENT_CYAN, false);
        StatusBadge.drawRight(g, this.font, x + this.imageWidth - 6, y + 4,
                this.cachedHeaderBadgeText, this.cachedHeaderBadgeColor);

        // Right-aligned RAM summary on the sub-tab row (x = 192..334, 142 px clear after 2 KERNELS button!)
        int rw = this.font.width(this.cachedRamSummaryText);
        g.text(this.font, this.cachedRamSummaryText, x + this.imageWidth - 6 - rw, y + TAB_Y + 3, UiTokens.TEXT_SECONDARY, false);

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
        if (this.cachedPreviewPresent) {
            g.text(this.font, this.cachedPreviewName, infoX, ly + 6, UiTokens.TEXT_PRIMARY, false);

            int bx = infoX;
            bx += StatusBadge.draw(g, this.font, bx, ly + 17,
                    this.cachedPreviewClassLabel, this.cachedPreviewClassColor) + 3;
            StatusBadge.draw(g, this.font, bx, ly + 17,
                    this.cachedPreviewTierLabel, this.cachedPreviewTierColor);

            g.text(this.font, this.cachedPreviewCostLine, lx + 6, ly + 33, UiTokens.TEXT_SECONDARY, false);
            g.text(this.font, this.cachedPreviewMultLine, lx + 6, ly + 43, UiTokens.TEXT_SECONDARY, false);
            g.text(this.font, this.cachedPreviewStatusLine, lx + 6, ly + 53, this.cachedPreviewStatusColor, false);
        } else {
            g.text(this.font, this.lblPreviewEmpty, infoX, ly + 12, UiTokens.TEXT_SECONDARY, false);
        }

        // Active scan telemetry bar w/ ETA
        int barX = lx + 6;
        int barW = LEFT_PANEL_W - 12;
        if (this.cachedScanActive) {
            g.text(this.font, this.cachedScanLine, barX, ly + 83, UiTokens.ACCENT_CYAN, false);
            TelemetryBar.drawSimple(g, barX, ly + 94, barW, 8, this.cachedScanRatio, UiTokens.ACCENT_CYAN);
        } else {
            g.text(this.font, this.lblScanIdle, barX, ly + 83, UiTokens.TEXT_SECONDARY, false);
            TelemetryBar.drawSimple(g, barX, ly + 94, barW, 8, 0.0, UiTokens.LED_OFF);
        }

        // Right panel: Stage-2 recipe header + search/machine filter bar + scrollable list
        int rx = x + RIGHT_PANEL_X;
        int ry = y + MAIN_Y;
        SharpPanel.drawPanel(g, rx, ry, RIGHT_PANEL_W, MAIN_H);
        g.text(this.font, this.lblSectionRecipes, rx + 6, ry + 4, UiTokens.TEXT_SECONDARY, false);
        g.text(this.font, this.cachedRecipeCountText,
                rx + RIGHT_PANEL_W - 6 - this.font.width(this.cachedRecipeCountText),
                ry + 4, UiTokens.TEXT_SECONDARY, false);
        g.horizontalLine(rx + 1, rx + RIGHT_PANEL_W - 2, ry + 13, UiTokens.BORDER_LINE);
        g.horizontalLine(rx + 1, rx + RIGHT_PANEL_W - 2, y + RECIPE_LIST_Y - 1, UiTokens.GRID_LINE_SUBTLE);

        int listTop = y + RECIPE_LIST_Y;
        int listH = RECIPE_VISIBLE_ROWS * RECIPE_ROW_H;
        if (this.filteredRecipes.isEmpty()) {
            g.text(this.font, this.lblRecipesEmpty, rx + 6, listTop + 6, UiTokens.TEXT_SECONDARY, false);
            return;
        }

        g.enableScissor(rx + 2, listTop, rx + RIGHT_PANEL_W - 2, listTop + listH);
        int end = Math.min(this.filteredRecipes.size(), this.recipeScrollOffset + RECIPE_VISIBLE_ROWS);
        for (int i = this.recipeScrollOffset; i < end; i++) {
            CachedRecipeRow row = this.filteredRecipes.get(i);
            ResearchBayTelemetryPayload.RecipeUiEntry entry = row.entry;
            int rowY = listTop + (i - this.recipeScrollOffset) * RECIPE_ROW_H;
            g.fill(rx + 4, rowY + 1, rx + RIGHT_PANEL_W - 7, rowY + RECIPE_ROW_H - 1, UiTokens.BG_DEEP);
            g.outline(rx + 4, rowY + 1, RIGHT_PANEL_W - 11, RECIPE_ROW_H - 2, UiTokens.GRID_LINE_SUBTLE);

            if (!row.icon.isEmpty()) {
                g.fakeItem(row.icon, rx + 5, rowY + 1);
            } else {
                g.fill(rx + 7, rowY + 3, rx + 19, rowY + 15, UiTokens.BORDER_LINE);
            }

            int btnRight = rx + RIGHT_PANEL_W - 9;
            if (entry.unlocked()) {
                StatusBadge.drawRight(g, this.font, btnRight, rowY + 4, this.lblBadgeUnlocked, UiTokens.STATUS_EMERALD);
            } else {
                int bw = 44;
                int bx = btnRight - bw;
                int by = rowY + 4;
                int bh = 11;
                boolean canAnalyze = this.telemetry != null && !this.telemetry.jobActive()
                        && this.telemetry.effectiveGcuPerSec() > 0L
                        && isKernelReadyForRecipe(entry.kernelId());
                boolean hovered = canAnalyze && mouseX >= bx && mouseX < bx + bw && mouseY >= by && mouseY < by + bh;
                g.fill(bx, by, bx + bw, by + bh, hovered ? UiTokens.SLOT_SURFACE_HOVER : UiTokens.SLOT_SURFACE);
                g.outline(bx, by, bw, bh, hovered ? UiTokens.ACCENT_CYAN : (canAnalyze ? UiTokens.BORDER_LINE : UiTokens.GRID_LINE_SUBTLE));
                g.text(this.font, this.lblBtnAnalyzeRecipe, bx + (bw - this.font.width(this.lblBtnAnalyzeRecipe)) / 2, by + 2,
                        canAnalyze ? (hovered ? UiTokens.ACCENT_CYAN : UiTokens.TEXT_PRIMARY) : UiTokens.TEXT_SECONDARY, false);
            }

            final float textScale = 0.75f;
            int textLeftX = rx + 23;
            g.pose().pushMatrix();
            g.pose().translate((float) textLeftX, (float) (rowY + 3));
            g.pose().scale(textScale, textScale);
            g.text(this.font, row.clippedTitle, 0, 0, UiTokens.TEXT_PRIMARY, false);
            g.pose().popMatrix();

            g.pose().pushMatrix();
            g.pose().translate((float) textLeftX, (float) (rowY + 11));
            g.pose().scale(textScale, textScale);
            g.text(this.font, row.clippedSubtitle, 0, 0, UiTokens.TEXT_SECONDARY, false);
            g.pose().popMatrix();
        }
        g.disableScissor();

        if (this.filteredRecipes.size() > RECIPE_VISIBLE_ROWS) {
            drawScrollbar(g, rx + RIGHT_PANEL_W - 5, listTop, listH, this.filteredRecipes.size(), RECIPE_VISIBLE_ROWS, this.recipeScrollOffset);
        }
    }

    private void renderKernelsTab(GuiGraphicsExtractor g, int x, int y, int mouseX, int mouseY) {
        int px = x + KERNEL_PANEL_X;
        int py = y + MAIN_Y;
        SharpPanel.drawPanel(g, px, py, KERNEL_PANEL_W, MAIN_H);

        long used = (this.telemetry != null) ? this.telemetry.kernelRamUsedMb() : 0L;
        long total = (this.telemetry != null) ? this.telemetry.totalRamMb() : 0L;
        double ratio = (total > 0L) ? Math.clamp((double) used / (double) total, 0.0, 1.0) : 0.0;

        g.text(this.font, this.lblSectionKernelRam, px + 6, py + 5, UiTokens.TEXT_SECONDARY, false);
        g.text(this.font, this.cachedKernelRamRight, px + KERNEL_PANEL_W - 6 - this.font.width(this.cachedKernelRamRight), py + 5,
                used > total ? UiTokens.STATUS_CRIMSON : UiTokens.TEXT_PRIMARY, false);

        int barColor = (used > total) ? UiTokens.STATUS_CRIMSON : (ratio > 0.8 ? UiTokens.STATUS_AMBER : UiTokens.ACCENT_CYAN);
        TelemetryBar.drawSimple(g, px + 6, py + 16, KERNEL_PANEL_W - 12, 8, ratio, barColor);

        int listTop = y + KERNEL_LIST_Y;
        int listH = KERNEL_VISIBLE_ROWS * KERNEL_ROW_H;
        if (this.cachedKernels.isEmpty()) {
            g.text(this.font, this.lblKernelsEmpty, px + 6, listTop + 8, UiTokens.TEXT_SECONDARY, false);
            return;
        }

        // Column layout across KERNEL_PANEL_W = 328 (inner row x = px+5 .. px+320, button right = px+318):
        // Name:   px + 9 .. px + 95 (86 px)
        // Class:  px + 98 (badge ~44 px)
        // Stage:  px + 146 (badge ~22 px: S1 / S2)
        // RAM:    right-aligned ending at px + 210 (never touches Stage badge at ~168 or Status badge at >=216!)
        // Status: right-aligned ending at px + 271 (or px + 316 when no button), guaranteed >= 6 px clear of RAM & Action btn!
        // Action: px + 276 .. px + 318 (w = 42)
        g.enableScissor(px + 2, listTop, px + KERNEL_PANEL_W - 2, listTop + listH);
        int end = Math.min(this.cachedKernels.size(), this.kernelScrollOffset + KERNEL_VISIBLE_ROWS);
        for (int i = this.kernelScrollOffset; i < end; i++) {
            CachedKernelRow row = this.cachedKernels.get(i);
            ResearchBayTelemetryPayload.KernelUiEntry k = row.entry;
            int rowY = listTop + (i - this.kernelScrollOffset) * KERNEL_ROW_H;
            g.fill(px + 5, rowY + 1, px + KERNEL_PANEL_W - 8, rowY + KERNEL_ROW_H - 1, UiTokens.BG_DEEP);
            g.outline(px + 5, rowY + 1, KERNEL_PANEL_W - 13, KERNEL_ROW_H - 2, UiTokens.GRID_LINE_SUBTLE);

            g.text(this.font, row.clippedName, px + 9, rowY + 5, UiTokens.TEXT_PRIMARY, false);
            int nextBadgeX = px + 98;
            nextBadgeX += StatusBadge.draw(g, this.font, nextBadgeX, rowY + 3, row.classLabel, row.classColor) + 3;
            int tierEnd = nextBadgeX + StatusBadge.draw(g, this.font, nextBadgeX, rowY + 3, row.tierLabel, row.tierColor);

            int bw = 42;
            int bx = px + KERNEL_PANEL_W - 10 - bw; // px + 276
            boolean hasToggleBtn = (k.status() == KernelStatus.LOADED || k.status() == KernelStatus.UNLOADED);

            int statusRightEdge = hasToggleBtn ? (bx - 5) : (px + KERNEL_PANEL_W - 12);
            int ramLeftBound = StatusBadge.drawRight(g, this.font, statusRightEdge, rowY + 3, row.statusLabel, row.statusColor) - 4;
            int ramW = this.font.width(row.ramText);
            int ramX = Math.max(tierEnd + 6, ramLeftBound - ramW);
            g.text(this.font, row.ramText, ramX, rowY + 5, UiTokens.TEXT_SECONDARY, false);

            if (hasToggleBtn) {
                int by = rowY + 3;
                int bh = 12;
                boolean loaded = (k.status() == KernelStatus.LOADED);
                boolean hovered = mouseX >= bx && mouseX < bx + bw && mouseY >= by && mouseY < by + bh;
                g.fill(bx, by, bx + bw, by + bh, hovered ? UiTokens.SLOT_SURFACE_HOVER : UiTokens.SLOT_SURFACE);
                g.outline(bx, by, bw, bh, hovered ? UiTokens.ACCENT_CYAN : UiTokens.BORDER_LINE);
                String btnTxt = loaded ? this.lblBtnUnload : this.lblBtnLoad;
                g.text(this.font, btnTxt, bx + (bw - this.font.width(btnTxt)) / 2, by + 2,
                        hovered ? UiTokens.ACCENT_CYAN : UiTokens.TEXT_PRIMARY, false);
            }
        }
        g.disableScissor();

        if (this.cachedKernels.size() > KERNEL_VISIBLE_ROWS) {
            drawScrollbar(g, px + KERNEL_PANEL_W - 6, listTop, listH, this.cachedKernels.size(), KERNEL_VISIBLE_ROWS, this.kernelScrollOffset);
        }
    }

    private void drawScrollbar(GuiGraphicsExtractor g, int sx, int sy, int height, int total, int visible, int offset) {
        g.fill(sx, sy, sx + 3, sy + height, UiTokens.BG_DEEP);
        int maxOff = Math.max(1, total - visible);
        int thumbH = Math.max(10, (height * visible) / total);
        int thumbY = sy + ((height - thumbH) * offset) / maxOff;
        g.fill(sx, thumbY, sx + 3, thumbY + thumbH, UiTokens.ACCENT_CYAN);
    }

    private static ItemStack resolveIconStack(String rawId) {
        Identifier id = Identifier.tryParse(rawId);
        if (id != null) {
            if (BuiltInRegistries.ITEM.containsKey(id)) {
                Item item = BuiltInRegistries.ITEM.getValue(id);
                if (item != Items.AIR) {
                    return new ItemStack(item);
                }
            }
            if (BuiltInRegistries.FLUID.containsKey(id)) {
                Fluid fluid = BuiltInRegistries.FLUID.getValue(id);
                Item bucket = fluid.getBucket();
                if (bucket != Items.AIR) {
                    return new ItemStack(bucket);
                }
            }
        }
        return ItemStack.EMPTY;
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
    public boolean keyPressed(KeyEvent event) {
        if (this.activeTab == TAB_ANALYSIS
                && this.stage2SearchBox != null
                && this.stage2SearchBox.visible
                && this.stage2SearchBox.isFocused()) {
            if (event.isEscape()) {
                this.stage2SearchBox.setFocused(false);
                this.setFocused(null);
                return true;
            }
            if (this.stage2SearchBox.keyPressed(event) || this.stage2SearchBox.canConsumeInput()) {
                return true;
            }
        }
        return super.keyPressed(event);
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
        if (this.telemetry == null) {
            return false;
        }
        int rx = this.leftPos + RIGHT_PANEL_X;
        int listTop = this.topPos + RECIPE_LIST_Y;
        int end = Math.min(this.filteredRecipes.size(), this.recipeScrollOffset + RECIPE_VISIBLE_ROWS);
        for (int i = this.recipeScrollOffset; i < end; i++) {
            ResearchBayTelemetryPayload.RecipeUiEntry entry = this.filteredRecipes.get(i).entry;
            if (entry.unlocked()) {
                continue;
            }
            int rowY = listTop + (i - this.recipeScrollOffset) * RECIPE_ROW_H;
            int bw = 44;
            int bx = rx + RIGHT_PANEL_W - 9 - bw;
            int by = rowY + 4;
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
        int px = this.leftPos + KERNEL_PANEL_X;
        int listTop = this.topPos + KERNEL_LIST_Y;
        int end = Math.min(this.cachedKernels.size(), this.kernelScrollOffset + KERNEL_VISIBLE_ROWS);
        for (int i = this.kernelScrollOffset; i < end; i++) {
            ResearchBayTelemetryPayload.KernelUiEntry k = this.cachedKernels.get(i).entry;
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

    private static String tierShortLabel(byte tier) {
        return (tier == ResearchTier.TIER_2_RECIPE_ANALYSIS) ? "S2" : "S1";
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

    private record CachedRecipeRow(
            ResearchBayTelemetryPayload.RecipeUiEntry entry,
            ItemStack icon,
            String clippedTitle,
            String clippedSubtitle
    ) {
    }

    private record CachedKernelRow(
            ResearchBayTelemetryPayload.KernelUiEntry entry,
            String clippedName,
            String classLabel,
            int classColor,
            String tierLabel,
            int tierColor,
            String ramText,
            String statusLabel,
            int statusColor
    ) {
    }
}
