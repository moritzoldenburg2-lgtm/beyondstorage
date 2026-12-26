package de.mts.beyondstorage.neoforge.client.screen;

import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.neoforge.client.ui.FlatButton;
import de.mts.beyondstorage.neoforge.client.ui.SharpPanel;
import de.mts.beyondstorage.neoforge.client.ui.StatusBadge;
import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.hardware.ResolvedServerProfile;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.AssembledServerResult;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchLayout;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchMode;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BladeValidationSummary;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchStateController.UnpackBlockState;
import de.mts.beyondstorage.neoforge.hardware.ValidationIssue;
import de.mts.beyondstorage.neoforge.menu.ServerBenchMenu;
import de.mts.beyondstorage.neoforge.network.ServerBenchActionPayload;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 3-column industrial hardware configurator UI for {@code beyondstorage:server_bench}:
 * Base/Board/Mode (left), dynamic Component Matrix with 3-page drive bays (center), and live
 * Telemetry Inspector with Build/Save trigger (right).
 */
public final class ServerBenchScreen extends AbstractContainerScreen<ServerBenchMenu> {
    private static final int LEFT_PANEL_X = 6;
    private static final int LEFT_PANEL_Y = 24;
    private static final int LEFT_PANEL_W = 52;
    private static final int LEFT_PANEL_H = 148;

    private static final int CENTER_PANEL_X = 61;
    private static final int CENTER_PANEL_Y = 24;
    private static final int CENTER_PANEL_W = 224;
    private static final int CENTER_PANEL_H = 148;

    private static final int INV_PANEL_X = 6;
    private static final int INV_PANEL_Y = 176;
    private static final int INV_PANEL_W = 169;
    private static final int INV_PANEL_H = 94;

    private static final int STATUS_PANEL_X = 178;
    private static final int STATUS_PANEL_Y = 176;
    private static final int STATUS_PANEL_W = 107;
    private static final int STATUS_PANEL_H = 94;

    private static final int RIGHT_PANEL_X = 288;
    private static final int RIGHT_PANEL_Y = 24;
    private static final int RIGHT_PANEL_W = 114;
    private static final int RIGHT_PANEL_H = 246;

    private static final int PAGER_X = 247;
    private static final int PAGER_Y = 137;
    private static final int PAGER_BTN_SIZE = 16;

    private static final int PRIORITY_DIV_Y = 212;
    private static final int PRIORITY_LABEL_Y = 215;
    private static final int PRIORITY_BTN_Y = 226;
    private static final int PRIORITY_BTN_H = 14;

    private static final int ACTION_BTN_X = 292;
    private static final int ACTION_BTN_Y = 245;
    private static final int ACTION_BTN_W = 106;
    private static final int ACTION_BTN_H = 18;

    private static final int BP_TOGGLE_BTN_X = 84;
    private static final int BP_TOGGLE_BTN_Y = 3;
    private static final int BP_TOGGLE_BTN_W = 68;
    private static final int BP_TOGGLE_BTN_H = 14;

    private static final int DRAWER_W = 158;
    private static final int DRAWER_H_DOCKED = ServerBenchMenu.IMAGE_HEIGHT;
    private static final int DRAWER_H_OVERLAY = 248;
    private static final int BP_ROW_H = 14;
    private static final int BP_VISIBLE_ROWS = 5;
    private static final int BOM_ROW_H = 10;
    private static final int BOM_VISIBLE_ROWS = 6;

    private @Nullable FlatButton prevPageButton;
    private @Nullable FlatButton nextPageButton;
    private @Nullable FlatButton prioMinus10Button;
    private @Nullable FlatButton prioMinus1Button;
    private @Nullable FlatButton prioPlus1Button;
    private @Nullable FlatButton prioPlus10Button;
    private @Nullable FlatButton actionButton;

    private @Nullable FlatButton bpToggleButton;
    private net.minecraft.client.gui.components.@Nullable EditBox bpNameBox;
    private @Nullable FlatButton bpSaveButton;
    private @Nullable FlatButton bpAutoFillButton;
    private @Nullable FlatButton bpCraftMissingButton;
    private @Nullable FlatButton bpBatch1Button;
    private @Nullable FlatButton bpBatch2Button;
    private @Nullable FlatButton bpBatch4Button;
    private @Nullable FlatButton bpBatch8Button;
    private @Nullable FlatButton bpAutoRefillButton;

    private boolean blueprintsOpen;
    private boolean drawerDocked;
    private int drawerX;
    private int drawerY;
    private int drawerH;
    private String bpNameDraft = "";
    private int bpScrollOffset;
    private int bomScrollOffset;
    private de.mts.beyondstorage.neoforge.network.@Nullable ServerBenchTelemetryPayload telemetry;

    // Cached display state refreshed strictly when menu.getPreviewRevision() changes.
    private int lastRevision = -1;
    private String modeBadgeText = "";
    private int modeBadgeColor = UiTokens.TEXT_SECONDARY;
    private String statusBadgeText = "";
    private int statusBadgeColor = UiTokens.TEXT_SECONDARY;
    private String netBadgeText = "OFFLINE";
    private int netBadgeColor = UiTokens.TEXT_SECONDARY;
    private String cpuSectionLabel = "";
    private String frontSectionLabel = "";
    private String prioritySectionLabel = "";
    private String priorityValueText = "0";
    private String drivePageLabel = "1/3";
    private String bpHeaderText = "";
    private String bpCountText = "0/64";
    private String bomHeaderText = "";
    private String cachedStatusLine = "";
    private int cachedStatusColor = UiTokens.TEXT_SECONDARY;
    private boolean synergyActive;
    private boolean noLocalRamWarning;
    private boolean unpackBlockedWarning;
    private final List<String> fullIssueLines = new ArrayList<>(8);
    private final List<net.minecraft.util.FormattedCharSequence> wrappedIssueLines = new ArrayList<>(12);
    private final List<TelemetryRow> telemetryRows = new ArrayList<>(20);
    private final List<CachedBpRow> cachedBpRows = new ArrayList<>(16);
    private final List<CachedBomRow> cachedBomRows = new ArrayList<>(16);

    public ServerBenchScreen(ServerBenchMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title, ServerBenchMenu.IMAGE_WIDTH, ServerBenchMenu.IMAGE_HEIGHT);
    }

    @Override
    protected void init() {
        super.init();
        this.drawerDocked = this.width >= (this.imageWidth + DRAWER_W + 8);
        if (this.drawerDocked) {
            this.drawerX = this.leftPos + this.imageWidth + 2;
            this.drawerY = this.topPos;
            this.drawerH = DRAWER_H_DOCKED;
        } else {
            this.drawerX = this.leftPos + this.imageWidth - DRAWER_W - 2;
            this.drawerY = this.topPos + 22;
            this.drawerH = DRAWER_H_OVERLAY;
        }

        this.prevPageButton = addRenderableWidget(new FlatButton(
                this.leftPos + PAGER_X,
                this.topPos + PAGER_Y,
                PAGER_BTN_SIZE,
                PAGER_BTN_SIZE,
                Component.literal("<"),
                () -> setDrivePage(this.menu.getDrivePage() - 1)
        ));
        this.nextPageButton = addRenderableWidget(new FlatButton(
                this.leftPos + PAGER_X + 18,
                this.topPos + PAGER_Y,
                PAGER_BTN_SIZE,
                PAGER_BTN_SIZE,
                Component.literal(">"),
                () -> setDrivePage(this.menu.getDrivePage() + 1)
        ));
        this.prioMinus10Button = addRenderableWidget(new FlatButton(
                this.leftPos + 294,
                this.topPos + PRIORITY_BTN_Y,
                25,
                PRIORITY_BTN_H,
                Component.literal("-10"),
                () -> adjustPriority(-10)
        ));
        this.prioMinus1Button = addRenderableWidget(new FlatButton(
                this.leftPos + 321,
                this.topPos + PRIORITY_BTN_Y,
                23,
                PRIORITY_BTN_H,
                Component.literal("-1"),
                () -> adjustPriority(-1)
        ));
        this.prioPlus1Button = addRenderableWidget(new FlatButton(
                this.leftPos + 346,
                this.topPos + PRIORITY_BTN_Y,
                23,
                PRIORITY_BTN_H,
                Component.literal("+1"),
                () -> adjustPriority(1)
        ));
        this.prioPlus10Button = addRenderableWidget(new FlatButton(
                this.leftPos + 371,
                this.topPos + PRIORITY_BTN_Y,
                25,
                PRIORITY_BTN_H,
                Component.literal("+10"),
                () -> adjustPriority(10)
        ));
        this.actionButton = addRenderableWidget(new FlatButton(
                this.leftPos + ACTION_BTN_X,
                this.topPos + ACTION_BTN_Y,
                ACTION_BTN_W,
                ACTION_BTN_H,
                Component.literal(I18n.get("beyondstorage.ui.bench.btn_build_server")),
                this::sendBuildOrSave
        ));

        this.bpToggleButton = addRenderableWidget(new FlatButton(
                this.leftPos + BP_TOGGLE_BTN_X,
                this.topPos + BP_TOGGLE_BTN_Y,
                BP_TOGGLE_BTN_W,
                BP_TOGGLE_BTN_H,
                Component.literal(tr("beyondstorage.ui.bench.bp_toggle", "BLUEPRINTS")),
                this::toggleBlueprintsDrawer
        ));

        int dx = this.drawerX;
        int dy = this.drawerY;
        int bottomY = dy + this.drawerH;

        this.bpNameBox = addRenderableWidget(new net.minecraft.client.gui.components.EditBox(
                this.font, dx + 4, dy + 17, 110, 14,
                Component.literal(tr("beyondstorage.ui.bench.bp_name_hint", "Name"))
        ));
        this.bpNameBox.setMaxLength(de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint.MAX_NAME_LENGTH);
        this.bpNameBox.setBordered(true);
        this.bpNameBox.setTextColor(UiTokens.TEXT_PRIMARY);
        this.bpNameBox.setHint(Component.literal(tr("beyondstorage.ui.bench.bp_name_hint", "Name"))
                .withColor(UiTokens.TEXT_SECONDARY));
        this.bpNameBox.setValue(this.bpNameDraft);
        this.bpNameBox.setResponder(text -> this.bpNameDraft = text);

        this.bpSaveButton = addRenderableWidget(new FlatButton(
                dx + 116, dy + 17, 38, 14,
                Component.literal(tr("beyondstorage.ui.bench.bp_save", "SAVE")),
                this::sendSaveBlueprint
        ));
        this.bpAutoFillButton = addRenderableWidget(new FlatButton(
                dx + 4, bottomY - 50, 72, 14,
                Component.literal(tr("beyondstorage.ui.bench.bp_auto_fill", "AUTO-FILL")),
                this::sendAutoFillBlueprint
        ));
        this.bpCraftMissingButton = addRenderableWidget(new FlatButton(
                dx + 80, bottomY - 50, 74, 14,
                Component.literal(tr("beyondstorage.ui.bench.bp_craft_missing", "CRAFT MISS")),
                this::sendCraftMissing
        ));
        this.bpBatch1Button = addRenderableWidget(new FlatButton(
                dx + 4, bottomY - 33, 35, 13, Component.literal("×1"), () -> sendBatchMultiplier(1)
        ));
        this.bpBatch2Button = addRenderableWidget(new FlatButton(
                dx + 42, bottomY - 33, 35, 13, Component.literal("×2"), () -> sendBatchMultiplier(2)
        ));
        this.bpBatch4Button = addRenderableWidget(new FlatButton(
                dx + 80, bottomY - 33, 35, 13, Component.literal("×4"), () -> sendBatchMultiplier(4)
        ));
        this.bpBatch8Button = addRenderableWidget(new FlatButton(
                dx + 118, bottomY - 33, 36, 13, Component.literal("×8"), () -> sendBatchMultiplier(8)
        ));
        this.bpAutoRefillButton = addRenderableWidget(new FlatButton(
                dx + 4, bottomY - 17, 150, 13,
                Component.literal(tr("beyondstorage.ui.bench.bp_auto_refill", "[ ] Auto-Refill")),
                this::sendToggleAutoRefill
        ));

        this.lastRevision = -1;
        this.bpHeaderText = tr("beyondstorage.ui.bench.bp_title", "BLUEPRINTS");
        this.bomHeaderText = tr("beyondstorage.ui.bench.bp_bom", "BOM");
        syncCachedView();
        syncDrawerWidgetVisibility();
        rebuildBlueprintCache();
    }

    public void applyTelemetry(de.mts.beyondstorage.neoforge.network.ServerBenchTelemetryPayload payload) {
        this.telemetry = payload;
        rebuildBlueprintCache();
    }

    @Override
    public void removed() {
        super.removed();
        de.mts.beyondstorage.neoforge.client.network.ClientPayloadHandlers.clearServerBenchCache();
    }

    private void setDrivePage(int page) {
        int clamped = Math.clamp(page, 0, ServerBenchEngine.DRIVE_PAGES - 1);
        if (clamped == this.menu.getDrivePage()) {
            return;
        }
        this.menu.setDrivePageClient(clamped);
        ClientPacketDistributor.sendToServer(new ServerBenchActionPayload(
                this.menu.containerId,
                ServerBenchActionPayload.ACTION_SET_DRIVE_PAGE,
                clamped
        ));
        syncCachedView();
    }

    private void adjustPriority(int delta) {
        this.menu.adjustStoragePriorityClient(delta);
        ClientPacketDistributor.sendToServer(new ServerBenchActionPayload(
                this.menu.containerId,
                ServerBenchActionPayload.ACTION_ADJUST_PRIORITY,
                delta
        ));
        syncCachedView();
    }

    private void sendBuildOrSave() {
        if (!this.menu.canBuildCurrent()) {
            return;
        }
        ClientPacketDistributor.sendToServer(new ServerBenchActionPayload(
                this.menu.containerId,
                ServerBenchActionPayload.ACTION_BUILD_OR_SAVE,
                0
        ));
    }

    private void toggleBlueprintsDrawer() {
        this.blueprintsOpen = !this.blueprintsOpen;
        syncDrawerWidgetVisibility();
        rebuildBlueprintCache();
    }

    private void syncDrawerWidgetVisibility() {
        boolean showDrawer = this.blueprintsOpen;
        if (this.bpToggleButton != null) {
            this.bpToggleButton.setToggled(showDrawer);
            this.bpToggleButton.setAccentColor(UiTokens.ACCENT_CYAN);
        }
        if (this.bpNameBox != null) {
            this.bpNameBox.visible = showDrawer;
            this.bpNameBox.active = showDrawer;
            if (!showDrawer) {
                this.bpNameBox.setFocused(false);
            }
        }
        if (this.bpSaveButton != null) {
            this.bpSaveButton.visible = showDrawer;
            this.bpSaveButton.active = showDrawer;
        }
        if (this.bpAutoFillButton != null) {
            this.bpAutoFillButton.visible = showDrawer;
        }
        if (this.bpCraftMissingButton != null) {
            this.bpCraftMissingButton.visible = showDrawer;
        }
        if (this.bpBatch1Button != null) {
            this.bpBatch1Button.visible = showDrawer;
        }
        if (this.bpBatch2Button != null) {
            this.bpBatch2Button.visible = showDrawer;
        }
        if (this.bpBatch4Button != null) {
            this.bpBatch4Button.visible = showDrawer;
        }
        if (this.bpBatch8Button != null) {
            this.bpBatch8Button.visible = showDrawer;
        }
        if (this.bpAutoRefillButton != null) {
            this.bpAutoRefillButton.visible = showDrawer;
        }

        // In narrow overlay mode, hide the covered right-column controls so they don't bleed through.
        boolean showRightControls = !showDrawer || this.drawerDocked;
        if (this.prioMinus10Button != null) this.prioMinus10Button.visible = showRightControls;
        if (this.prioMinus1Button != null) this.prioMinus1Button.visible = showRightControls;
        if (this.prioPlus1Button != null) this.prioPlus1Button.visible = showRightControls;
        if (this.prioPlus10Button != null) this.prioPlus10Button.visible = showRightControls;
        if (this.actionButton != null) this.actionButton.visible = showRightControls;
    }

    private void sendSaveBlueprint() {
        String name = (this.bpNameBox != null) ? this.bpNameBox.getValue().trim() : this.bpNameDraft.trim();
        if (name.isEmpty()) {
            name = de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint.DEFAULT_NAME;
        }
        ClientPacketDistributor.sendToServer(new ServerBenchActionPayload(
                this.menu.containerId,
                ServerBenchActionPayload.ACTION_SAVE_BLUEPRINT,
                0,
                name
        ));
    }

    private void sendSelectBlueprint(String uuidText) {
        ClientPacketDistributor.sendToServer(new ServerBenchActionPayload(
                this.menu.containerId,
                ServerBenchActionPayload.ACTION_SELECT_BLUEPRINT,
                0,
                uuidText
        ));
    }

    private void sendDeleteBlueprint(String uuidText) {
        ClientPacketDistributor.sendToServer(new ServerBenchActionPayload(
                this.menu.containerId,
                ServerBenchActionPayload.ACTION_DELETE_BLUEPRINT,
                0,
                uuidText
        ));
    }

    private void sendAutoFillBlueprint() {
        String selected = (this.telemetry != null) ? this.telemetry.selectedBlueprintId() : "";
        if (selected.isEmpty()) {
            return;
        }
        ClientPacketDistributor.sendToServer(new ServerBenchActionPayload(
                this.menu.containerId,
                ServerBenchActionPayload.ACTION_AUTO_FILL_BLUEPRINT,
                0,
                selected
        ));
    }

    private void sendCraftMissing() {
        String selected = (this.telemetry != null) ? this.telemetry.selectedBlueprintId() : "";
        if (selected.isEmpty() || this.telemetry == null || !this.telemetry.online()) {
            return;
        }
        ClientPacketDistributor.sendToServer(new ServerBenchActionPayload(
                this.menu.containerId,
                ServerBenchActionPayload.ACTION_CRAFT_MISSING,
                0,
                selected
        ));
    }

    private void sendBatchMultiplier(int multiplier) {
        ClientPacketDistributor.sendToServer(new ServerBenchActionPayload(
                this.menu.containerId,
                ServerBenchActionPayload.ACTION_SET_BATCH_MULTIPLIER,
                multiplier
        ));
    }

    private void sendToggleAutoRefill() {
        ClientPacketDistributor.sendToServer(new ServerBenchActionPayload(
                this.menu.containerId,
                ServerBenchActionPayload.ACTION_TOGGLE_AUTO_REFILL,
                0
        ));
    }

    private void rebuildBlueprintCache() {
        var t = this.telemetry;
        if (t == null || t.networkId() <= 0L) {
            this.netBadgeText = tr("beyondstorage.ui.bench.net_offline", "OFFLINE");
            this.netBadgeColor = UiTokens.TEXT_SECONDARY;
        } else if (!t.powered()) {
            this.netBadgeText = tr("beyondstorage.ui.bench.net_no_power", "NO POWER");
            this.netBadgeColor = UiTokens.STATUS_CRIMSON;
        } else if (t.hasPortDeficit()) {
            this.netBadgeText = tr("beyondstorage.ui.bench.net_no_port", "NO PORT");
            this.netBadgeColor = UiTokens.STATUS_AMBER;
        } else {
            this.netBadgeText = tr("beyondstorage.ui.bench.net_online", "NET #%s", t.networkId());
            this.netBadgeColor = UiTokens.ACCENT_CYAN;
        }

        int bpCount = (t != null) ? t.blueprints().size() : 0;
        this.bpCountText = bpCount + "/" + de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint.MAX_BLUEPRINTS;
        boolean hasSelection = t != null && !t.selectedBlueprintId().isEmpty();
        boolean online = t != null && t.online();
        int batch = (t != null) ? t.batchMultiplier() : 1;
        boolean autoRefill = t != null && t.autoRefillEnabled();

        if (this.bpAutoFillButton != null) {
            this.bpAutoFillButton.active = this.blueprintsOpen && hasSelection;
            this.bpAutoFillButton.setAccentColor(hasSelection ? UiTokens.STATUS_EMERALD : UiTokens.BORDER_LINE);
        }
        if (this.bpCraftMissingButton != null) {
            this.bpCraftMissingButton.active = this.blueprintsOpen && hasSelection && online;
            this.bpCraftMissingButton.setAccentColor((hasSelection && online) ? UiTokens.ACCENT_CYAN : UiTokens.BORDER_LINE);
        }
        if (this.bpBatch1Button != null) this.bpBatch1Button.setToggled(batch == 1);
        if (this.bpBatch2Button != null) this.bpBatch2Button.setToggled(batch == 2);
        if (this.bpBatch4Button != null) this.bpBatch4Button.setToggled(batch == 4);
        if (this.bpBatch8Button != null) this.bpBatch8Button.setToggled(batch == 8);
        if (this.bpAutoRefillButton != null) {
            String refillText = autoRefill
                    ? tr("beyondstorage.ui.bench.bp_auto_refill_on", "[x] Auto-Refill")
                    : tr("beyondstorage.ui.bench.bp_auto_refill_off", "[ ] Auto-Refill");
            this.bpAutoRefillButton.setMessage(Component.literal(refillText));
            this.bpAutoRefillButton.setToggled(autoRefill);
            this.bpAutoRefillButton.setAccentColor(autoRefill ? UiTokens.ACCENT_CYAN : UiTokens.BORDER_LINE);
        }

        this.cachedBpRows.clear();
        if (t != null) {
            String sel = t.selectedBlueprintId();
            int maxScroll = Math.max(0, t.blueprints().size() - BP_VISIBLE_ROWS);
            this.bpScrollOffset = Math.clamp(this.bpScrollOffset, 0, maxScroll);
            for (var bp : t.blueprints()) {
                String uuidStr = bp.blueprintId().toString();
                boolean selected = uuidStr.equals(sel);
                String statusText = bp.ready()
                        ? tr("beyondstorage.ui.bench.bp_ready", "READY")
                        : tr("beyondstorage.ui.bench.bp_missing_count", "MISS %s", bp.missingTypes());
                int statusColor = bp.ready() ? UiTokens.STATUS_EMERALD : UiTokens.STATUS_AMBER;
                String clippedName = clipToWidth(bp.name(), 64);
                this.cachedBpRows.add(new CachedBpRow(uuidStr, bp.heightLabel(), clippedName, statusText, statusColor, selected));
            }
        } else {
            this.bpScrollOffset = 0;
        }

        this.cachedBomRows.clear();
        if (t != null && !t.selectedBom().isEmpty()) {
            int maxBomScroll = Math.max(0, t.selectedBom().size() - BOM_VISIBLE_ROWS);
            this.bomScrollOffset = Math.clamp(this.bomScrollOffset, 0, maxBomScroll);
            for (var entry : t.selectedBom()) {
                long have = entry.inNetwork() + entry.inInventory();
                long req = (long) entry.requiredPerUnit() * (long) Math.max(1, batch);
                String countText = UiNumberFormatter.formatCompact(have) + "/" + UiNumberFormatter.formatCompact(req);
                String tagText = "";
                int tagColor = UiTokens.STATUS_EMERALD;
                if (entry.missing() > 0L) {
                    if (entry.craftable()) {
                        tagText = tr("beyondstorage.ui.bench.bom_craft", "CRAFT");
                        tagColor = UiTokens.ACCENT_CYAN;
                    } else {
                        tagText = tr("beyondstorage.ui.bench.bom_miss", "MISS");
                        tagColor = UiTokens.STATUS_CRIMSON;
                    }
                }
                String rawName = de.mts.beyondstorage.neoforge.client.HardwareTooltipHandler
                        .resolveLocalizedItemName(entry.itemId());
                int rightW = this.font.width(countText) + (tagText.isEmpty() ? 0 : this.font.width(tagText) + 3) + 4;
                String clipped = clipToWidth(rawName, Math.max(24, DRAWER_W - 10 - rightW));
                this.cachedBomRows.add(new CachedBomRow(clipped, countText, tagText, tagColor));
            }
        } else {
            this.bomScrollOffset = 0;
        }

        String code = (t != null) ? t.lastStatusCode() : "";
        switch (code) {
            case "saved" -> {
                this.cachedStatusLine = tr("beyondstorage.ui.bench.bp_status_saved", "Blueprint saved");
                this.cachedStatusColor = UiTokens.STATUS_EMERALD;
            }
            case "deleted" -> {
                this.cachedStatusLine = tr("beyondstorage.ui.bench.bp_status_deleted", "Blueprint deleted");
                this.cachedStatusColor = UiTokens.TEXT_SECONDARY;
            }
            case "filled" -> {
                this.cachedStatusLine = tr("beyondstorage.ui.bench.bp_status_filled", "Bench filled");
                this.cachedStatusColor = UiTokens.STATUS_EMERALD;
            }
            case "filled_partial" -> {
                this.cachedStatusLine = tr("beyondstorage.ui.bench.bp_status_partial", "Filled (missing parts)");
                this.cachedStatusColor = UiTokens.STATUS_AMBER;
            }
            case "evac_no_room" -> {
                this.cachedStatusLine = tr("beyondstorage.ui.bench.bp_status_no_room", "No space to clear bench");
                this.cachedStatusColor = UiTokens.STATUS_CRIMSON;
            }
            case "offline" -> {
                this.cachedStatusLine = tr("beyondstorage.ui.bench.bp_status_offline", "Network offline");
                this.cachedStatusColor = UiTokens.STATUS_CRIMSON;
            }
            case "craft_started" -> {
                this.cachedStatusLine = tr("beyondstorage.ui.bench.bp_status_craft_started", "Crafting started");
                this.cachedStatusColor = UiTokens.ACCENT_CYAN;
            }
            case "craft_failed" -> {
                this.cachedStatusLine = tr("beyondstorage.ui.bench.bp_status_craft_failed", "Craft request failed");
                this.cachedStatusColor = UiTokens.STATUS_CRIMSON;
            }
            case "save_invalid" -> {
                this.cachedStatusLine = tr("beyondstorage.ui.bench.bp_status_save_invalid", "Valid server required");
                this.cachedStatusColor = UiTokens.STATUS_AMBER;
            }
            case "save_limit" -> {
                this.cachedStatusLine = tr("beyondstorage.ui.bench.bp_status_save_limit", "Blueprint limit (64)");
                this.cachedStatusColor = UiTokens.STATUS_CRIMSON;
            }
            default -> {
                this.cachedStatusLine = "";
                this.cachedStatusColor = UiTokens.TEXT_SECONDARY;
            }
        }
    }

    private static String tr(String key, String fallback, Object... args) {
        if (I18n.exists(key)) {
            return I18n.get(key, args);
        }
        return (args.length == 0) ? fallback : String.format(fallback, args);
    }

    private void syncCachedView() {
        int rev = this.menu.getPreviewRevision();
        if (rev == this.lastRevision) {
            return;
        }
        this.lastRevision = rev;

        BenchLayout layout = this.menu.getCurrentLayout();
        BenchMode mode = layout.mode();
        int page = this.menu.getDrivePage();
        this.drivePageLabel = (page + 1) + "/" + ServerBenchEngine.DRIVE_PAGES;

        if (this.prevPageButton != null) {
            this.prevPageButton.active = page > 0;
        }
        if (this.nextPageButton != null) {
            this.nextPageButton.active = page < ServerBenchEngine.DRIVE_PAGES - 1;
        }

        int prio = this.menu.getStoragePriority();
        boolean prioEditable = (mode == BenchMode.SERVER_MODE);
        this.prioritySectionLabel = I18n.get("beyondstorage.ui.bench.section_priority");
        this.priorityValueText = (prio > 0 ? "+" : "") + prio;
        if (this.prioMinus10Button != null) {
            this.prioMinus10Button.active = prioEditable && prio > -100;
        }
        if (this.prioMinus1Button != null) {
            this.prioMinus1Button.active = prioEditable && prio > -100;
        }
        if (this.prioPlus1Button != null) {
            this.prioPlus1Button.active = prioEditable && prio < 100;
        }
        if (this.prioPlus10Button != null) {
            this.prioPlus10Button.active = prioEditable && prio < 100;
        }

        this.cpuSectionLabel = layout.bladeBackplane()
                ? I18n.get("beyondstorage.ui.bench.section_blades")
                : I18n.get("beyondstorage.ui.bench.section_cpu");
        this.frontSectionLabel = I18n.get("beyondstorage.ui.bench.slot_front");

        this.fullIssueLines.clear();
        this.wrappedIssueLines.clear();
        this.telemetryRows.clear();
        this.synergyActive = false;
        this.noLocalRamWarning = false;
        this.unpackBlockedWarning = false;

        boolean canBuild = this.menu.canBuildCurrent();
        String btnKey = "beyondstorage.ui.bench.btn_build_server";
        UnpackBlockState blockState = this.menu.getUnpackBlockState();

        if (blockState != UnpackBlockState.NONE) {
            this.unpackBlockedWarning = true;
            this.modeBadgeText = (blockState == UnpackBlockState.BLADE)
                    ? I18n.get("beyondstorage.ui.bench.mode_blade")
                    : I18n.get("beyondstorage.ui.bench.mode_server");
            this.modeBadgeColor = UiTokens.STATUS_AMBER;
            this.statusBadgeText = "[BLOCKED]";
            this.statusBadgeColor = UiTokens.STATUS_AMBER;
            addWrappedIssue(blockState == UnpackBlockState.BLADE
                    ? "Clear bench slots to unpack blade"
                    : "Clear bench slots to unpack server");
        } else switch (mode) {
            case NONE -> {
                this.modeBadgeText = I18n.get("beyondstorage.ui.bench.mode_standby");
                this.modeBadgeColor = UiTokens.TEXT_SECONDARY;
                this.statusBadgeText = I18n.get("beyondstorage.ui.bench.status_standby");
                this.statusBadgeColor = UiTokens.TEXT_SECONDARY;
                addWrappedIssue(I18n.get("beyondstorage.ui.bench.hint_insert_base"));
            }
            case BLADE_MODE -> {
                btnKey = this.menu.isEditingExistingServer()
                        ? "beyondstorage.ui.bench.btn_save_changes"
                        : "beyondstorage.ui.bench.btn_build_blade";
                this.modeBadgeText = I18n.get("beyondstorage.ui.bench.mode_blade");
                this.modeBadgeColor = UiTokens.ACCENT_CYAN;

                BladeValidationSummary blade = this.menu.getBladePreview();
                if (blade != null && blade.valid()) {
                    this.statusBadgeText = I18n.get("beyondstorage.ui.bench.status_ready");
                    this.statusBadgeColor = UiTokens.STATUS_EMERALD;
                } else {
                    int count = (blade != null) ? blade.issues().size() : 1;
                    this.statusBadgeText = I18n.get("beyondstorage.ui.bench.status_error", count);
                    this.statusBadgeColor = UiTokens.STATUS_CRIMSON;
                    if (blade != null) {
                        for (ValidationIssue issue : blade.issues()) {
                            addWrappedIssue(formatIssue(issue));
                        }
                    }
                }
                if (blade != null) {
                    populateBladeTelemetry(blade);
                }
            }
            case SERVER_MODE -> {
                btnKey = this.menu.isEditingExistingServer()
                        ? "beyondstorage.ui.bench.btn_save_changes"
                        : "beyondstorage.ui.bench.btn_build_server";
                this.modeBadgeText = I18n.get("beyondstorage.ui.bench.mode_server");
                this.modeBadgeColor = UiTokens.ACCENT_CYAN;

                AssembledServerResult srv = this.menu.getServerPreview();
                if (this.menu.getCurrentSnapshot().boardId() == null) {
                    this.statusBadgeText = I18n.get("beyondstorage.ui.bench.status_error", 1);
                    this.statusBadgeColor = UiTokens.STATUS_CRIMSON;
                    addWrappedIssue(I18n.get("beyondstorage.ui.bench.hint_insert_board"));
                } else if (srv != null && srv.valid() && srv.validation().profile().isPresent()) {
                    this.statusBadgeText = I18n.get("beyondstorage.ui.bench.status_ready");
                    this.statusBadgeColor = UiTokens.STATUS_EMERALD;
                    ResolvedServerProfile profile = srv.validation().profile().get();
                    this.synergyActive = profile.sxmSynergyActive();
                    this.noLocalRamWarning = profile.noLocalRamWarning();
                    populateServerTelemetry(profile, srv.totalItemCapacity(), srv.totalFluidCapacityMb());
                } else {
                    int count = (srv != null) ? srv.validation().issues().size() : 1;
                    this.statusBadgeText = I18n.get("beyondstorage.ui.bench.status_error", count);
                    this.statusBadgeColor = UiTokens.STATUS_CRIMSON;
                    if (srv != null) {
                        for (ValidationIssue issue : srv.validation().issues()) {
                            addWrappedIssue(formatIssue(issue));
                        }
                    }
                    populateFallbackBudgetTelemetry(layout);
                }
            }
        }

        if (this.actionButton != null) {
            this.actionButton.active = canBuild;
            this.actionButton.setMessage(Component.literal(clipToWidth(I18n.get(btnKey), ACTION_BTN_W - 6)));
            this.actionButton.setAccentColor(canBuild ? UiTokens.STATUS_EMERALD : UiTokens.BORDER_LINE);
        }
    }

    private void addWrappedIssue(String text) {
        this.fullIssueLines.add(text);
        List<net.minecraft.util.FormattedCharSequence> split =
                this.font.split(Component.literal(text), STATUS_PANEL_W - 8);
        this.wrappedIssueLines.addAll(split);
    }

    private void populateFallbackBudgetTelemetry(BenchLayout layout) {
        ServerBenchEngine.BenchSnapshot snap = this.menu.getCurrentSnapshot();
        de.mts.beyondstorage.neoforge.hardware.HardwareLookup lookup = this.menu.getHardwareLookup();
        int totalLanes = 0;
        int usedLanes = 0;
        int maxChassisBays = 0;

        if (snap.baseId() != null) {
            maxChassisBays = lookup.findByItem(snap.baseId())
                    .map(def -> def.slots().maxDriveBays())
                    .orElse(0);
        }
        if (snap.boardId() != null) {
            totalLanes = lookup.findByItem(snap.boardId())
                    .map(def -> def.slots().pcieLanes())
                    .orElse(0);
        }
        for (ServerBenchEngine.BladeSlotInput entry : snap.cpuOrBladeSlots()) {
            if (entry != null && layout.bladeBackplane()) {
                usedLanes += lookup.findByItem(entry.itemId())
                        .map(def -> def.compatibility().lanesRequired())
                        .orElse(0);
            }
        }
        for (net.minecraft.resources.Identifier expId : snap.expansionSlots()) {
            if (expId != null) {
                usedLanes += lookup.findByItem(expId)
                        .map(def -> def.compatibility().lanesRequired())
                        .orElse(0);
            }
        }
        int installedDrives = ServerBenchEngine.countOccupied(snap.driveSlots());
        boolean lanesExceeded = totalLanes > 0 && usedLanes > totalLanes;
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_lanes"),
                usedLanes + "/" + totalLanes,
                lanesExceeded ? UiTokens.STATUS_CRIMSON : UiTokens.ACCENT_CYAN
        ));
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_bays"),
                installedDrives + "/" + layout.activeDriveBays() + " (" + maxChassisBays + ")",
                UiTokens.TEXT_PRIMARY
        ));
    }

    private void populateServerTelemetry(ResolvedServerProfile p, long itemCap, long fluidCapMb) {
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_height"),
                p.heightU() + "U",
                UiTokens.TEXT_PRIMARY
        ));
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_variant"),
                variantName(p.frontVariant()),
                UiTokens.ACCENT_CYAN
        ));
        int totalCores = p.highClockCores() + p.manyCoreCores();
        int bestStep = (p.bestHighClockStepTicks() > 0 && p.bestManyCoreStepTicks() > 0)
                ? Math.min(p.bestHighClockStepTicks(), p.bestManyCoreStepTicks())
                : Math.max(p.bestHighClockStepTicks(), p.bestManyCoreStepTicks());
        int estMhz = ServerBenchEngine.estimateDisplayClockMhz(bestStep);
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_cores"),
                totalCores + "C",
                UiTokens.TEXT_PRIMARY
        ));
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_clock"),
                estMhz > 0 ? estMhz + "MHz" : "—",
                UiTokens.TEXT_SECONDARY
        ));
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_ram"),
                p.noLocalRamWarning() ? "0 GB (Net)" : UiNumberFormatter.formatRamMb(p.totalRamMb()),
                p.noLocalRamWarning() ? UiTokens.STATUS_AMBER : UiTokens.TEXT_PRIMARY
        ));
        boolean lanesExceeded = p.totalPcieLanes() > 0 && p.usedPcieLanes() > p.totalPcieLanes();
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_lanes"),
                p.usedPcieLanes() + "/" + p.totalPcieLanes(),
                lanesExceeded ? UiTokens.STATUS_CRIMSON : UiTokens.ACCENT_CYAN
        ));
        if (p.gpuBatchFactor() > 0 || p.gpuGcuPerSec() > 0L || p.gpuMaxGraphNodes() > 0L) {
            this.telemetryRows.add(new TelemetryRow(
                    I18n.get("beyondstorage.ui.bench.insp_gpu_batch"),
                    "×" + p.gpuBatchFactor(),
                    UiTokens.ACCENT_CYAN
            ));
            this.telemetryRows.add(new TelemetryRow(
                    I18n.get("beyondstorage.ui.bench.insp_gpu_gcu"),
                    UiNumberFormatter.formatCompact(p.gpuGcuPerSec()),
                    UiTokens.ACCENT_CYAN
            ));
            this.telemetryRows.add(new TelemetryRow(
                    I18n.get("beyondstorage.ui.bench.insp_gpu_nodes"),
                    UiNumberFormatter.formatCompact(p.gpuMaxGraphNodes()),
                    UiTokens.TEXT_PRIMARY
            ));
        }
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_sata_sas"),
                p.sataSasUsed() + "/" + p.sataSasBaysTotal() + " (" + p.sataSasPortsTotal() + "P)",
                UiTokens.TEXT_PRIMARY
        ));
        if (p.u2NvmeBaysTotal() > 0 || p.u2NvmeLanesTotal() > 0 || p.u2NvmeUsed() > 0
                || (p.gpuBatchFactor() == 0 && p.gpuGcuPerSec() == 0L)) {
            this.telemetryRows.add(new TelemetryRow(
                    I18n.get("beyondstorage.ui.bench.insp_u2_nvme"),
                    p.u2NvmeUsed() + "/" + p.u2NvmeBaysTotal() + " (" + p.u2NvmeLanesTotal() + "L)",
                    UiTokens.ACCENT_CYAN
            ));
        }
        if (p.m2CarrierBaysTotal() > 0 || p.m2CarrierUsed() > 0
                || (p.gpuBatchFactor() == 0 && p.gpuGcuPerSec() == 0L)) {
            this.telemetryRows.add(new TelemetryRow(
                    I18n.get("beyondstorage.ui.bench.insp_m2_carrier"),
                    p.m2CarrierUsed() + "/" + p.m2CarrierBaysTotal(),
                    UiTokens.ACCENT_CYAN
            ));
        }
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_item_cap"),
                UiNumberFormatter.formatCompact(itemCap),
                UiTokens.TEXT_PRIMARY
        ));
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_fluid_cap"),
                UiNumberFormatter.formatBucketsFromMb(fluidCapMb),
                UiTokens.ACCENT_CYAN
        ));
        long storageBwPerTick = p.maxStorageBwUnitsPerTick() / (long) de.mts.beyondstorage.core.CoreConstants.SUB_UNITS_PER_BW;
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_storage_bw"),
                UiNumberFormatter.formatCompact(storageBwPerTick) + " BW/t",
                storageBwPerTick > 0L ? UiTokens.ACCENT_CYAN : UiTokens.TEXT_SECONDARY
        ));
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_bandwidth"),
                "+" + UiNumberFormatter.formatCompact(p.bonusBandwidthPerTick()),
                UiTokens.ACCENT_CYAN
        ));
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_power"),
                UiNumberFormatter.formatCompact(p.fePerTick()) + " FE/t",
                UiTokens.STATUS_AMBER
        ));
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_heat"),
                UiNumberFormatter.formatCompact(p.idleHeatHu()) + " / " + UiNumberFormatter.formatCompact(p.maxHeatHu()) + " HU",
                UiTokens.STATUS_CRIMSON
        ));
        if (p.internalFanCoolingHu() > 0) {
            this.telemetryRows.add(new TelemetryRow(
                    I18n.get("beyondstorage.ui.bench.insp_fan_cooling"),
                    "-" + UiNumberFormatter.formatThousands(p.internalFanCoolingHu()) + " HU",
                    UiTokens.STATUS_EMERALD
            ));
        }
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_priority"),
                (p.storagePriority() > 0 ? "+" : "") + p.storagePriority(),
                p.storagePriority() == 0 ? UiTokens.TEXT_SECONDARY : UiTokens.ACCENT_CYAN
        ));
    }

    private void populateBladeTelemetry(BladeValidationSummary b) {
        this.noLocalRamWarning = (b.totalRamMb() <= 0L);
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_variant"),
                "BLADE",
                UiTokens.ACCENT_CYAN
        ));
        int totalCores = b.highClockCores() + b.manyCoreCores();
        int bestStep = (b.bestHighClockStepTicks() > 0 && b.bestManyCoreStepTicks() > 0)
                ? Math.min(b.bestHighClockStepTicks(), b.bestManyCoreStepTicks())
                : Math.max(b.bestHighClockStepTicks(), b.bestManyCoreStepTicks());
        int estMhz = ServerBenchEngine.estimateDisplayClockMhz(bestStep);
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_cores"),
                totalCores + "C",
                UiTokens.TEXT_PRIMARY
        ));
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_clock"),
                estMhz > 0 ? estMhz + "MHz" : "—",
                UiTokens.TEXT_SECONDARY
        ));
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_ram"),
                this.noLocalRamWarning ? "0 GB (Net)" : UiNumberFormatter.formatRamMb(b.totalRamMb()),
                this.noLocalRamWarning ? UiTokens.STATUS_AMBER : UiTokens.TEXT_PRIMARY
        ));
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_power"),
                UiNumberFormatter.formatCompact(b.fePerTick()) + " FE/t",
                UiTokens.STATUS_AMBER
        ));
        this.telemetryRows.add(new TelemetryRow(
                I18n.get("beyondstorage.ui.bench.insp_heat"),
                UiNumberFormatter.formatCompact(b.idleHeatHu()) + " / " + UiNumberFormatter.formatCompact(b.maxHeatHu()) + " HU",
                UiTokens.STATUS_CRIMSON
        ));
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(g, mouseX, mouseY, partialTick);
        syncCachedView();

        int x = this.leftPos;
        int y = this.topPos;
        BenchLayout layout = this.menu.getCurrentLayout();
        int drivePage = this.menu.getDrivePage();

        // Outer sharp chamfered window shell
        SharpPanel.drawDeepWindow(g, x, y, this.imageWidth, this.imageHeight);

        // 20 px header bar with mode and validation badges
        g.fill(x + 1, y + 1, x + this.imageWidth - 1, y + UiTokens.HEADER_HEIGHT, UiTokens.PANEL_SURFACE);
        g.horizontalLine(x + 1, x + this.imageWidth - 2, y + UiTokens.HEADER_HEIGHT - 1, UiTokens.BORDER_LINE);
        g.text(this.font, I18n.get("beyondstorage.ui.bench.title"), x + 6, y + 6, UiTokens.TEXT_PRIMARY, false);

        int rightEdge = x + this.imageWidth - 6;
        rightEdge = StatusBadge.drawRight(g, this.font, rightEdge, y + 4, this.statusBadgeText, this.statusBadgeColor);
        if (!this.modeBadgeText.isEmpty() && !this.modeBadgeText.equals(this.statusBadgeText)) {
            rightEdge = StatusBadge.drawRight(g, this.font, rightEdge, y + 4, this.modeBadgeText, this.modeBadgeColor);
        }
        StatusBadge.drawRight(g, this.font, rightEdge, y + 4, this.netBadgeText, this.netBadgeColor);

        // Column 1 (Left): Base, Motherboard, Bezel & Front Modules
        SharpPanel.draw(g, x + LEFT_PANEL_X, y + LEFT_PANEL_Y, LEFT_PANEL_W, LEFT_PANEL_H,
                UiTokens.PANEL_SURFACE, UiTokens.BORDER_LINE, false);
        String baseLbl = I18n.get("beyondstorage.ui.bench.slot_base");
        g.text(this.font, baseLbl, x + LEFT_PANEL_X + (LEFT_PANEL_W - this.font.width(baseLbl)) / 2, y + 26, UiTokens.ACCENT_CYAN, false);
        String brdLbl = I18n.get("beyondstorage.ui.bench.slot_board");
        g.text(this.font, brdLbl, x + LEFT_PANEL_X + (LEFT_PANEL_W - this.font.width(brdLbl)) / 2, y + 56,
                layout.boardActive() ? UiTokens.TEXT_SECONDARY : UiTokens.BORDER_LINE, false);
        Slot bezelSlot = this.menu.slots.get(ServerBenchEngine.SLOT_BEZEL);
        if (layout.mode() == BenchMode.SERVER_MODE || bezelSlot.hasItem()) {
            String bezelLbl = I18n.get("beyondstorage.ui.server_bench.bezel");
            boolean bezelStranded = (layout.mode() != BenchMode.SERVER_MODE) && bezelSlot.hasItem();
            g.text(this.font, bezelLbl, x + LEFT_PANEL_X + (LEFT_PANEL_W - this.font.width(bezelLbl)) / 2, y + 86,
                    bezelStranded ? UiTokens.STATUS_AMBER : UiTokens.TEXT_SECONDARY, false);
            SharpPanel.draw(g, x + bezelSlot.x - 1, y + bezelSlot.y - 1, 18, 18,
                    UiTokens.SLOT_SURFACE, bezelStranded ? UiTokens.STATUS_AMBER : UiTokens.BORDER_LINE, false);
        } else if (layout.mode() == BenchMode.BLADE_MODE) {
            g.text(this.font, "—", x + LEFT_PANEL_X + (LEFT_PANEL_W - this.font.width("—")) / 2, y + 98, UiTokens.TEXT_SECONDARY, false);
        }

        boolean anyFrontStranded = false;
        for (int f = 0; f < ServerBenchEngine.FRONT_SLOT_COUNT; f++) {
            Slot fs = this.menu.slots.get(ServerBenchEngine.SLOT_FRONT_START + f);
            if (!layout.isFrontSlotActive(f) && fs.hasItem()) {
                anyFrontStranded = true;
                break;
            }
        }
        if (layout.mode() == BenchMode.SERVER_MODE || anyFrontStranded) {
            int fColor = anyFrontStranded ? UiTokens.STATUS_AMBER
                    : (layout.activeFrontSlots() > 0 ? UiTokens.TEXT_SECONDARY : UiTokens.BORDER_LINE);
            g.text(this.font, this.frontSectionLabel,
                    x + LEFT_PANEL_X + (LEFT_PANEL_W - this.font.width(this.frontSectionLabel)) / 2, y + 118, fColor, false);
            for (int f = 0; f < ServerBenchEngine.FRONT_SLOT_COUNT; f++) {
                Slot fs = this.menu.slots.get(ServerBenchEngine.SLOT_FRONT_START + f);
                boolean active = layout.isFrontSlotActive(f);
                boolean stranded = !active && fs.hasItem();
                int fill = (active || stranded) ? UiTokens.SLOT_SURFACE : UiTokens.BG_DEEP;
                int border = stranded
                        ? UiTokens.STATUS_AMBER
                        : (active ? UiTokens.BORDER_LINE : UiTokens.GRID_LINE_SUBTLE);
                SharpPanel.draw(g, x + fs.x - 1, y + fs.y - 1, 18, 18, fill, border, false);
            }
        }

        // Column 2 (Center): Dynamic Component Matrix
        SharpPanel.draw(g, x + CENTER_PANEL_X, y + CENTER_PANEL_Y, CENTER_PANEL_W, CENTER_PANEL_H,
                UiTokens.PANEL_SURFACE, UiTokens.BORDER_LINE, false);
        g.text(this.font, this.cpuSectionLabel, x + ServerBenchMenu.CPU_START_X, y + 27, UiTokens.TEXT_SECONDARY, false);
        g.verticalLine(x + 136, y + 28, y + 54, UiTokens.GRID_LINE_SUBTLE);
        g.text(this.font, I18n.get("beyondstorage.ui.bench.section_exp"), x + ServerBenchMenu.EXP_START_X, y + 27, UiTokens.TEXT_SECONDARY, false);

        g.text(this.font, I18n.get("beyondstorage.ui.bench.section_ram"), x + ServerBenchMenu.RAM_START_X, y + 58, UiTokens.TEXT_SECONDARY, false);
        g.text(this.font, I18n.get("beyondstorage.ui.bench.section_drives") + " (" + layout.activeDriveBays() + ")",
                x + ServerBenchMenu.DRIVE_START_X, y + 109, UiTokens.TEXT_SECONDARY, false);

        int pw = this.font.width(this.drivePageLabel);
        int pagerColor = (this.unpackBlockedWarning && this.menu.hasOccupiedDriveOutsideCurrentPage())
                ? UiTokens.STATUS_AMBER
                : UiTokens.ACCENT_CYAN;
        g.text(this.font, this.drivePageLabel, x + PAGER_X + (34 - pw) / 2, y + 123, pagerColor, false);

        // Draw dynamic bench slot frames
        for (int i = 0; i < ServerBenchMenu.BENCH_SLOT_COUNT; i++) {
            Slot slot = this.menu.slots.get(i);
            if (i >= ServerBenchEngine.SLOT_DRIVE_START) {
                int driveIndex = i - ServerBenchEngine.SLOT_DRIVE_START;
                if ((driveIndex / ServerBenchEngine.DRIVES_PER_PAGE) != drivePage) {
                    continue;
                }
            }

            int sx = x + slot.x - 1;
            int sy = y + slot.y - 1;

            if (i == ServerBenchEngine.SLOT_BASE) {
                int baseBorder = this.unpackBlockedWarning ? UiTokens.STATUS_AMBER : UiTokens.ACCENT_CYAN;
                SharpPanel.draw(g, sx, sy, 18, 18, UiTokens.SLOT_SURFACE, baseBorder, false);
                continue;
            }

            if (i >= ServerBenchEngine.SLOT_EXP_START && i < ServerBenchEngine.SLOT_DRIVE_START) {
                int expIdx = i - ServerBenchEngine.SLOT_EXP_START;
                if (layout.isExpansionSlotBlockedByDualGpu(expIdx) && !slot.hasItem()) {
                    SharpPanel.draw(g, sx, sy, 18, 18, UiTokens.BG_DEEP, UiTokens.STATUS_AMBER, false);
                    String lockGlyph = I18n.get("beyondstorage.ui.bench.dual_gpu_locked");
                    g.text(this.font, lockGlyph, sx + (18 - this.font.width(lockGlyph)) / 2, sy + 5, UiTokens.STATUS_AMBER, false);
                    continue;
                }
            }

            boolean active = (i >= ServerBenchEngine.SLOT_DRIVE_START)
                    ? (i - ServerBenchEngine.SLOT_DRIVE_START) < layout.activeDriveBays()
                    : layout.isBenchSlotActive(i);
            boolean stranded = !active && slot.hasItem();
            int fill = (active || stranded) ? UiTokens.SLOT_SURFACE : UiTokens.BG_DEEP;
            int border = stranded
                    ? UiTokens.STATUS_AMBER
                    : (active ? UiTokens.BORDER_LINE : UiTokens.GRID_LINE_SUBTLE);
            SharpPanel.draw(g, sx, sy, 18, 18, fill, border, false);
        }

        // Bottom-Left: Player Inventory
        SharpPanel.draw(g, x + INV_PANEL_X, y + INV_PANEL_Y, INV_PANEL_W, INV_PANEL_H,
                UiTokens.PANEL_SURFACE, UiTokens.BORDER_LINE, false);
        for (int i = ServerBenchMenu.PERSISTED_SLOT_COUNT; i < ServerBenchMenu.PLAYER_SLOT_END; i++) {
            Slot slot = this.menu.slots.get(i);
            SharpPanel.drawSlotFrame(g, x + slot.x, y + slot.y);
        }

        // Bottom-Center: Validation / Status Issues Panel
        SharpPanel.draw(g, x + STATUS_PANEL_X, y + STATUS_PANEL_Y, STATUS_PANEL_W, STATUS_PANEL_H,
                UiTokens.PANEL_SURFACE, UiTokens.BORDER_LINE, false);
        g.text(this.font, I18n.get("beyondstorage.ui.bench.section_status"),
                x + STATUS_PANEL_X + 4, y + STATUS_PANEL_Y + 4, UiTokens.TEXT_SECONDARY, false);
        g.horizontalLine(x + STATUS_PANEL_X + 1, x + STATUS_PANEL_X + STATUS_PANEL_W - 2,
                y + STATUS_PANEL_Y + 14, UiTokens.GRID_LINE_SUBTLE);
        if (this.wrappedIssueLines.isEmpty()) {
            String ready = I18n.get("beyondstorage.ui.bench.status_ready");
            g.text(this.font, ready, x + STATUS_PANEL_X + 4, y + STATUS_PANEL_Y + 19, UiTokens.STATUS_EMERALD, false);
        } else {
            int lineY = y + STATUS_PANEL_Y + 18;
            int maxLines = 7;
            int textColor = this.unpackBlockedWarning
                    ? UiTokens.STATUS_AMBER
                    : ((layout.mode() == BenchMode.NONE) ? UiTokens.TEXT_SECONDARY : UiTokens.STATUS_CRIMSON);
            int visible = Math.min(maxLines, this.wrappedIssueLines.size());
            boolean overflow = this.wrappedIssueLines.size() > maxLines;
            for (int i = 0; i < (overflow ? maxLines - 1 : visible); i++) {
                g.text(this.font, this.wrappedIssueLines.get(i),
                        x + STATUS_PANEL_X + 4, lineY, textColor, false);
                lineY += 10;
            }
            if (overflow) {
                int extra = this.wrappedIssueLines.size() - (maxLines - 1);
                g.text(this.font, "+" + extra + " more…",
                        x + STATUS_PANEL_X + 4, lineY, UiTokens.STATUS_AMBER, false);
            }
        }

        // Column 3 (Right): Live Telemetry Inspector + Priority Controls
        SharpPanel.draw(g, x + RIGHT_PANEL_X, y + RIGHT_PANEL_Y, RIGHT_PANEL_W, RIGHT_PANEL_H,
                UiTokens.PANEL_SURFACE, UiTokens.BORDER_LINE, false);
        g.text(this.font, I18n.get("beyondstorage.ui.bench.section_telemetry"),
                x + RIGHT_PANEL_X + 4, y + RIGHT_PANEL_Y + 4, UiTokens.TEXT_SECONDARY, false);
        g.horizontalLine(x + RIGHT_PANEL_X + 1, x + RIGHT_PANEL_X + RIGHT_PANEL_W - 2,
                y + RIGHT_PANEL_Y + 14, UiTokens.GRID_LINE_SUBTLE);

        int rowY = y + RIGHT_PANEL_Y + 17;
        int maxTelemetryY = y + PRIORITY_DIV_Y - 10;
        for (TelemetryRow row : this.telemetryRows) {
            if (rowY > maxTelemetryY) {
                break;
            }
            g.text(this.font, row.label(), x + RIGHT_PANEL_X + 4, rowY, UiTokens.TEXT_SECONDARY, false);
            String clipped = clipToWidth(row.value(), RIGHT_PANEL_W - 8 - this.font.width(row.label()) - 2);
            int vw = this.font.width(clipped);
            g.text(this.font, clipped, x + RIGHT_PANEL_X + RIGHT_PANEL_W - 4 - vw, rowY, row.color(), false);
            rowY += 9;
        }
        if (this.noLocalRamWarning && rowY <= maxTelemetryY) {
            String hint = clipToWidth(I18n.get("beyondstorage.ui.bench.no_local_ram_hint"), RIGHT_PANEL_W - 8);
            g.text(this.font, hint, x + RIGHT_PANEL_X + 4, rowY, UiTokens.STATUS_AMBER, false);
            rowY += 10;
        }
        if (this.synergyActive && rowY <= maxTelemetryY) {
            StatusBadge.draw(g, this.font, x + RIGHT_PANEL_X + 4, rowY,
                    I18n.get("beyondstorage.ui.bench.synergy_active"), UiTokens.ACCENT_CYAN);
        }

        g.horizontalLine(x + RIGHT_PANEL_X + 1, x + RIGHT_PANEL_X + RIGHT_PANEL_W - 2,
                y + PRIORITY_DIV_Y, UiTokens.GRID_LINE_SUBTLE);
        g.text(this.font, this.prioritySectionLabel, x + RIGHT_PANEL_X + 4, y + PRIORITY_LABEL_Y,
                layout.mode() == BenchMode.SERVER_MODE ? UiTokens.TEXT_SECONDARY : UiTokens.BORDER_LINE, false);
        int prioW = this.font.width(this.priorityValueText);
        int prioColor = this.menu.getStoragePriority() == 0 ? UiTokens.TEXT_SECONDARY : UiTokens.ACCENT_CYAN;
        g.text(this.font, this.priorityValueText, x + RIGHT_PANEL_X + RIGHT_PANEL_W - 4 - prioW, y + PRIORITY_LABEL_Y, prioColor, false);

        if (this.blueprintsOpen) {
            drawBlueprintsDrawer(g, mouseX, mouseY);
        }
    }

    private void drawBlueprintsDrawer(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int dx = this.drawerX;
        int dy = this.drawerY;
        int dh = this.drawerH;
        SharpPanel.drawDeepWindow(g, dx, dy, DRAWER_W, dh);
        g.fill(dx + 1, dy + 1, dx + DRAWER_W - 1, dy + 14, UiTokens.PANEL_SURFACE);
        g.horizontalLine(dx + 1, dx + DRAWER_W - 2, dy + 14, UiTokens.BORDER_LINE);
        g.text(this.font, this.bpHeaderText, dx + 4, dy + 4, UiTokens.ACCENT_CYAN, false);
        int cw = this.font.width(this.bpCountText);
        g.text(this.font, this.bpCountText, dx + DRAWER_W - 4 - cw, dy + 4, UiTokens.TEXT_SECONDARY, false);

        // Blueprint list region
        int listX = dx + 4;
        int listY = dy + 34;
        int listW = DRAWER_W - 8;
        int listH = BP_VISIBLE_ROWS * BP_ROW_H;
        SharpPanel.draw(g, listX, listY, listW, listH, UiTokens.BG_DEEP, UiTokens.GRID_LINE_SUBTLE, false);
        if (this.cachedBpRows.isEmpty()) {
            String empty = tr("beyondstorage.ui.bench.bp_empty", "No blueprints saved");
            g.text(this.font, empty, listX + 4, listY + 6, UiTokens.TEXT_SECONDARY, false);
        } else {
            for (int i = 0; i < BP_VISIBLE_ROWS; i++) {
                int idx = this.bpScrollOffset + i;
                if (idx >= this.cachedBpRows.size()) {
                    break;
                }
                CachedBpRow row = this.cachedBpRows.get(idx);
                int ry = listY + i * BP_ROW_H;
                boolean hover = mouseX >= listX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + BP_ROW_H;
                if (row.selected()) {
                    g.fill(listX + 1, ry + 1, listX + listW - 1, ry + BP_ROW_H - 1, UiTokens.withAlpha(UiTokens.ACCENT_CYAN, 0x26));
                    g.outline(listX, ry, listW, BP_ROW_H, UiTokens.ACCENT_CYAN);
                } else if (hover) {
                    g.fill(listX + 1, ry + 1, listX + listW - 1, ry + BP_ROW_H - 1, UiTokens.SLOT_SURFACE_HOVER);
                }
                g.text(this.font, row.heightLabel(), listX + 3, ry + 3, UiTokens.ACCENT_CYAN, false);
                g.text(this.font, row.name(), listX + 19, ry + 3, UiTokens.TEXT_PRIMARY, false);
                int sw = this.font.width(row.statusText());
                int delX = listX + listW - 12;
                g.text(this.font, row.statusText(), delX - sw - 2, ry + 3, row.statusColor(), false);
                boolean hoverDel = mouseX >= delX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + BP_ROW_H;
                g.text(this.font, "X", delX + 3, ry + 3, hoverDel ? UiTokens.STATUS_CRIMSON : UiTokens.TEXT_SECONDARY, false);
            }
        }

        // BOM table region
        int bomHeaderY = listY + listH + 4;
        g.text(this.font, this.bomHeaderText, dx + 4, bomHeaderY, UiTokens.TEXT_SECONDARY, false);
        int bomY = bomHeaderY + 10;
        int bomH = BOM_VISIBLE_ROWS * BOM_ROW_H;
        SharpPanel.draw(g, listX, bomY, listW, bomH, UiTokens.BG_DEEP, UiTokens.GRID_LINE_SUBTLE, false);
        if (this.cachedBomRows.isEmpty()) {
            String hint = tr("beyondstorage.ui.bench.bom_select", "Select a blueprint");
            g.text(this.font, hint, listX + 4, bomY + 4, UiTokens.TEXT_SECONDARY, false);
        } else {
            for (int i = 0; i < BOM_VISIBLE_ROWS; i++) {
                int idx = this.bomScrollOffset + i;
                if (idx >= this.cachedBomRows.size()) {
                    break;
                }
                CachedBomRow row = this.cachedBomRows.get(idx);
                int ry = bomY + i * BOM_ROW_H;
                g.text(this.font, row.itemName(), listX + 3, ry + 1, UiTokens.TEXT_PRIMARY, false);
                int rightX = listX + listW - 2;
                if (!row.tagText().isEmpty()) {
                    int tw = this.font.width(row.tagText());
                    g.text(this.font, row.tagText(), rightX - tw, ry + 1, row.tagColor(), false);
                    rightX -= (tw + 3);
                }
                int countW = this.font.width(row.countText());
                g.text(this.font, row.countText(), rightX - countW, ry + 1, UiTokens.TEXT_SECONDARY, false);
            }
        }

        // Status feedback line just above bottom controls
        if (!this.cachedStatusLine.isEmpty()) {
            int statusY = dy + dh - 62;
            String clippedStatus = clipToWidth(this.cachedStatusLine, DRAWER_W - 8);
            g.text(this.font, clippedStatus, dx + 4, statusY, this.cachedStatusColor, false);
        }
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        if (this.blueprintsOpen && event.button() == 0) {
            int listX = this.drawerX + 4;
            int listY = this.drawerY + 34;
            int listW = DRAWER_W - 8;
            int listH = BP_VISIBLE_ROWS * BP_ROW_H;
            if (mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH) {
                int rowOffset = (int) ((mouseY - listY) / BP_ROW_H);
                int idx = this.bpScrollOffset + rowOffset;
                if (idx >= 0 && idx < this.cachedBpRows.size()) {
                    CachedBpRow row = this.cachedBpRows.get(idx);
                    int delX = listX + listW - 12;
                    if (mouseX >= delX) {
                        sendDeleteBlueprint(row.uuidText());
                    } else {
                        sendSelectBlueprint(row.uuidText());
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (this.blueprintsOpen && scrollY != 0.0) {
            int listX = this.drawerX + 4;
            int listY = this.drawerY + 34;
            int listW = DRAWER_W - 8;
            int listH = BP_VISIBLE_ROWS * BP_ROW_H;
            if (mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH) {
                int maxScroll = Math.max(0, this.cachedBpRows.size() - BP_VISIBLE_ROWS);
                this.bpScrollOffset = Math.clamp(this.bpScrollOffset + (scrollY > 0 ? -1 : 1), 0, maxScroll);
                return true;
            }
            int bomY = listY + listH + 14;
            int bomH = BOM_VISIBLE_ROWS * BOM_ROW_H;
            if (mouseX >= listX && mouseX < listX + listW && mouseY >= bomY && mouseY < bomY + bomH) {
                int maxScroll = Math.max(0, this.cachedBomRows.size() - BOM_VISIBLE_ROWS);
                this.bomScrollOffset = Math.clamp(this.bomScrollOffset + (scrollY > 0 ? -1 : 1), 0, maxScroll);
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        if (this.blueprintsOpen && this.bpNameBox != null && this.bpNameBox.isFocused()) {
            if (event.isEscape()) {
                this.bpNameBox.setFocused(false);
                return true;
            }
            if (event.isConfirmation()) {
                sendSaveBlueprint();
                return true;
            }
            if (this.bpNameBox.keyPressed(event) || this.bpNameBox.canConsumeInput()) {
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);

        BenchLayout layout = this.menu.getCurrentLayout();
        // Tooltip for dual-slot GPU blocked expansion slot
        for (int k = 0; k < ServerBenchEngine.EXP_SLOT_COUNT; k++) {
            if (!layout.isExpansionSlotBlockedByDualGpu(k)) {
                continue;
            }
            Slot slot = this.menu.slots.get(ServerBenchEngine.SLOT_EXP_START + k);
            int sx = this.leftPos + slot.x - 1;
            int sy = this.topPos + slot.y - 1;
            if (mouseX >= sx && mouseX < sx + 18 && mouseY >= sy && mouseY < sy + 18) {
                g.setComponentTooltipForNextFrame(
                        this.font,
                        List.of(Component.literal(I18n.get("beyondstorage.ui.bench.dual_gpu_tooltip"))),
                        mouseX,
                        mouseY
                );
                return;
            }
        }

        // Tooltip for blade mode inactive board slot
        if (layout.mode() == BenchMode.BLADE_MODE) {
            Slot boardSlot = this.menu.slots.get(ServerBenchEngine.SLOT_BOARD);
            int bx = this.leftPos + boardSlot.x - 1;
            int by = this.topPos + boardSlot.y - 1;
            if (mouseX >= bx && mouseX < bx + 18 && mouseY >= by && mouseY < by + 18) {
                g.setComponentTooltipForNextFrame(
                        this.font,
                        List.of(Component.literal(I18n.get("beyondstorage.ui.bench.blade_no_board"))),
                        mouseX,
                        mouseY
                );
                return;
            }
        } else if (layout.mode() == BenchMode.SERVER_MODE) {
            Slot bezelSlot = this.menu.slots.get(ServerBenchEngine.SLOT_BEZEL);
            int bx = this.leftPos + bezelSlot.x - 1;
            int by = this.topPos + bezelSlot.y - 1;
            if (mouseX >= bx && mouseX < bx + 18 && mouseY >= by && mouseY < by + 18 && !bezelSlot.hasItem()) {
                g.setComponentTooltipForNextFrame(
                        this.font,
                        List.of(Component.literal(I18n.get("beyondstorage.ui.server_bench.bezel_tooltip"))),
                        mouseX,
                        mouseY
                );
                return;
            }
        }

        // Full untruncated localized validation issues tooltip when hovering the status panel
        int spx = this.leftPos + STATUS_PANEL_X;
        int spy = this.topPos + STATUS_PANEL_Y;
        boolean statusCovered = this.blueprintsOpen && !this.drawerDocked;
        if (!statusCovered && !this.fullIssueLines.isEmpty() && mouseX >= spx && mouseX < spx + STATUS_PANEL_W && mouseY >= spy && mouseY < spy + STATUS_PANEL_H) {
            List<Component> tip = new ArrayList<>(this.fullIssueLines.size());
            for (String line : this.fullIssueLines) {
                tip.add(Component.literal(line));
            }
            g.setComponentTooltipForNextFrame(this.font, tip, mouseX, mouseY);
        }
    }

    private static String formatIssue(ValidationIssue issue) {
        Object[] localizedArgs = de.mts.beyondstorage.neoforge.hardware.HardwareTooltipFormatter.localizeIssueArguments(
                issue,
                de.mts.beyondstorage.neoforge.client.HardwareTooltipHandler::resolveLocalizedItemName
        );
        return I18n.get(issue.translationKey(), localizedArgs);
    }

    private static String variantName(byte frontVariant) {
        return switch (frontVariant) {
            case ServerFrontVariant.STORAGE -> "STORAGE";
            case ServerFrontVariant.COMPUTE -> "COMPUTE";
            case ServerFrontVariant.GPU -> "GPU";
            case ServerFrontVariant.SXM -> "SXM";
            case ServerFrontVariant.BLADE -> "BLADE";
            default -> "SERVER";
        };
    }

    private String clipToWidth(String text, int maxWidth) {
        if (maxWidth <= 0) {
            return "";
        }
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

    private record TelemetryRow(String label, String value, int color) {
    }

    private record CachedBpRow(
            String uuidText,
            String heightLabel,
            String name,
            String statusText,
            int statusColor,
            boolean selected
    ) {
    }

    private record CachedBomRow(
            String itemName,
            String countText,
            String tagText,
            int tagColor
    ) {
    }
}
