package de.mts.beyondstorage.neoforge.client.screen;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.hardware.ServerBenchComponentFilter;
import de.mts.beyondstorage.core.hardware.ServerBenchComponentFilter.BenchFilterContext;
import de.mts.beyondstorage.core.hardware.ServerBenchComponentFilter.ComponentCandidate;
import de.mts.beyondstorage.core.hardware.ServerBenchComponentFilter.DrawerCategory;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.core.rack.ServerIdentity;
import de.mts.beyondstorage.neoforge.client.HardwareTooltipHandler;
import de.mts.beyondstorage.neoforge.client.network.ClientPayloadHandlers;
import de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.BenchScreenLayout;
import de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.Rect;
import de.mts.beyondstorage.neoforge.client.ui.FlatButton;
import de.mts.beyondstorage.neoforge.client.ui.SharpPanel;
import de.mts.beyondstorage.neoforge.client.ui.StatusBadge;
import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareCategory;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.hardware.HardwareTooltipFormatter;
import de.mts.beyondstorage.neoforge.hardware.ResolvedServerProfile;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.AssembledServerResult;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchLayout;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchMode;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BladeValidationSummary;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchSmartFilterBridge;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchStateController.UnpackBlockState;
import de.mts.beyondstorage.neoforge.hardware.ValidationIssue;
import de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint;
import de.mts.beyondstorage.neoforge.menu.ServerBenchMenu;
import de.mts.beyondstorage.neoforge.network.ServerBenchActionPayload;
import de.mts.beyondstorage.neoforge.network.ServerBenchTelemetryPayload;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Responsive industrial hardware configurator UI for {@code beyondstorage:server_bench}:
 * docked left smart-filtered network component drawer ({@code 5x8} wide / {@code 4x8} compact),
 * compact {@code 356x240} main bench with in-place {@code TELEMETRY}/{@code BLUEPRINTS} right panel
 * (zero screen-edge overflow), and persistent {@code SERVER NAME} editing.
 */
public final class ServerBenchScreen extends AbstractContainerScreen<ServerBenchMenu> {
    private static final int BP_ROW_H = 13;
    private static final int BP_VISIBLE_ROWS = 4;
    private static final int BOM_ROW_H = 10;
    private static final int BOM_VISIBLE_ROWS = 5;

    private static final int QUICK_NIC_PILL_W = 20;

    private enum PcieSubFilter {
        ALL("ALL"),
        NIC("NIC"),
        GPU("GPU"),
        HBA("HBA");

        private final String label;

        PcieSubFilter(String label) {
            this.label = label;
        }

        String label() {
            return this.label;
        }
    }

    private static final DrawerCategory[] DRAWER_CATS = DrawerCategory.values();
    private static final PcieSubFilter[] PCIE_SUB_FILTERS = PcieSubFilter.values();

    private static final List<Component> TIP_FRONT_MODULES = List.of(
            Component.literal("Front Bay Modules (LFF / SFF / NVMe / Fan)").withColor(UiTokens.TEXT_PRIMARY)
    );
    private static final List<Component> TIP_CPU_SOCKET = List.of(
            Component.literal("CPU Socket").withColor(UiTokens.TEXT_PRIMARY)
    );
    private static final List<Component> TIP_BLADE_BAY = List.of(
            Component.literal("Blade Server Bay").withColor(UiTokens.TEXT_PRIMARY)
    );
    private static final List<Component> TIP_EXP_PCIE = List.of(
            Component.literal("PCIe Expansion & Network Cards (NIC / GPU / HBA / Riser)").withColor(UiTokens.TEXT_PRIMARY)
    );
    private static final List<Component> TIP_EXP_BLADE_NIC = List.of(
            Component.literal("Dedicated Network Card (NIC) Slot").withColor(UiTokens.ACCENT_CYAN)
    );
    private static final List<Component> TIP_RAM_DIMM = List.of(
            Component.literal("RAM DIMM Slot").withColor(UiTokens.TEXT_PRIMARY)
    );
    private static final List<Component> TIP_DRIVE_BAY = List.of(
            Component.literal("Storage Drive Bay (HDD / SATA / SAS / NVMe)").withColor(UiTokens.TEXT_PRIMARY)
    );

    private BenchScreenLayout benchLayout = ServerBenchLayoutCalculator.compute(640, 360);

    // Center & Right-panel (TELEMETRY) widgets
    private @Nullable FlatButton prevPageButton;
    private @Nullable FlatButton nextPageButton;
    private @Nullable FlatButton tabTelemetryButton;
    private @Nullable FlatButton tabBlueprintsButton;
    private @Nullable EditBox serverNameBox;
    private @Nullable FlatButton prioMinus10Button;
    private @Nullable FlatButton prioMinus1Button;
    private @Nullable FlatButton prioPlus1Button;
    private @Nullable FlatButton prioPlus10Button;
    private @Nullable FlatButton actionButton;

    // Right-panel (BLUEPRINTS in-place) widgets
    private @Nullable EditBox bpNameBox;
    private @Nullable FlatButton bpSaveButton;
    private @Nullable FlatButton bpAutoFillButton;
    private @Nullable FlatButton bpCraftMissingButton;
    private @Nullable FlatButton bpBatch1Button;
    private @Nullable FlatButton bpBatch2Button;
    private @Nullable FlatButton bpBatch4Button;
    private @Nullable FlatButton bpBatch8Button;
    private @Nullable FlatButton bpAutoRefillButton;

    // Left smart-filtered network component drawer widgets
    private @Nullable FlatButton drawerSmartToggleBtn;
    private @Nullable EditBox drawerSearchBox;

    private boolean blueprintsOpen;
    private boolean suppressServerNameResponder;
    private boolean smartFilterEnabled = true;
    private DrawerCategory drawerCategory = DrawerCategory.ALL;
    private PcieSubFilter pcieSubFilter = PcieSubFilter.ALL;
    private String drawerSearchText = "";
    private int drawerScrollRow;
    private String bpNameDraft = "";
    private int bpScrollOffset;
    private int bomScrollOffset;
    private @Nullable ServerBenchTelemetryPayload telemetry;

    // Cached display state refreshed strictly when menu revision / telemetry / filter changes
    private int lastRevision = -1;
    private String modeBadgeText = "";
    private int modeBadgeColor = UiTokens.TEXT_SECONDARY;
    private String statusBadgeText = "";
    private int statusBadgeColor = UiTokens.TEXT_SECONDARY;
    private String netBadgeText = "OFFLINE";
    private int netBadgeColor = UiTokens.TEXT_SECONDARY;
    private String cpuSectionLabel = "";
    private String pcieSectionLabel = "PCIe / NIC";
    private String frontSectionLabel = "";
    private String prioritySectionLabel = "";
    private String priorityValueText = "0";
    private String drivePageLabel = "1/3";
    private String bpHeaderText = "";
    private String bpCountText = "0/64";
    private String bomHeaderText = "";
    private String drawerTitleText = "NET PARTS";
    private String drawerFilterBanner = "FILTER: ALL BASE";
    private String cachedStatusLine = "";
    private int cachedStatusColor = UiTokens.TEXT_SECONDARY;
    private boolean synergyActive;
    private boolean noLocalRamWarning;
    private boolean unpackBlockedWarning;
    private int nicRowIndex = -1;
    private final boolean[] expSlotHasNic = new boolean[ServerBenchEngine.EXP_SLOT_COUNT];
    private final List<Component> cachedNicTooltip = new ArrayList<>(8);
    private final List<String> fullIssueLines = new ArrayList<>(8);
    private final List<FormattedCharSequence> wrappedIssueLines = new ArrayList<>(12);
    private final List<TelemetryRow> telemetryRows = new ArrayList<>(20);
    private final List<CachedBpRow> cachedBpRows = new ArrayList<>(16);
    private final List<CachedBomRow> cachedBomRows = new ArrayList<>(16);
    private final List<CachedDrawerItem> filteredDrawerItems = new ArrayList<>(64);
    private final Map<Identifier, Long> drawerCountMap = new LinkedHashMap<>();

    public ServerBenchScreen(ServerBenchMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title, ServerBenchLayoutCalculator.MAIN_W, ServerBenchLayoutCalculator.MAIN_H);
    }

    @Override
    protected void init() {
        super.init();
        this.benchLayout = ServerBenchLayoutCalculator.compute(this.width, this.height);
        this.leftPos = this.benchLayout.mainBounds().x();
        this.topPos = this.benchLayout.mainBounds().y();

        int x = this.leftPos;
        int y = this.topPos;
        Rect rp = this.benchLayout.rightPanelBounds();
        Rect dr = this.benchLayout.drawerBounds();
        int rpx = rp.x();
        int rpy = rp.y();

        // Header right-panel mode switcher ([TELEMETRY] [BLUEPRINTS])
        this.tabTelemetryButton = addRenderableWidget(new FlatButton(
                x + 74, y + 3, 42, 13,
                Component.literal(clipToWidth(tr("beyondstorage.ui.bench.tab_telemetry", "TELEM"), 38)),
                () -> setRightPanelMode(false)
        ));
        this.tabBlueprintsButton = addRenderableWidget(new FlatButton(
                x + 118, y + 3, 48, 13,
                Component.literal(clipToWidth(tr("beyondstorage.ui.bench.bp_toggle", "BLUEPRNT"), 44)),
                () -> setRightPanelMode(true)
        ));

        // Drive pager
        this.prevPageButton = addRenderableWidget(new FlatButton(
                x + ServerBenchLayoutCalculator.PAGER_X,
                y + ServerBenchLayoutCalculator.PAGER_Y,
                ServerBenchLayoutCalculator.PAGER_BTN_W,
                ServerBenchLayoutCalculator.PAGER_BTN_H,
                Component.literal("<"),
                () -> setDrivePage(this.menu.getDrivePage() - 1)
        ));
        this.nextPageButton = addRenderableWidget(new FlatButton(
                x + ServerBenchLayoutCalculator.PAGER_X + 17,
                y + ServerBenchLayoutCalculator.PAGER_Y,
                ServerBenchLayoutCalculator.PAGER_BTN_W,
                ServerBenchLayoutCalculator.PAGER_BTN_H,
                Component.literal(">"),
                () -> setDrivePage(this.menu.getDrivePage() + 1)
        ));

        // Right-panel TELEMETRY controls (w = 88, inner x = rpx + 3, inner w = 82)
        int rix = rpx + 3;
        int riw = rp.w() - 6;

        this.serverNameBox = addRenderableWidget(new EditBox(
                this.font, rix, rpy + 143, riw, 12,
                Component.literal(tr("beyondstorage.ui.bench.server_name", "SERVER NAME"))
        ));
        this.serverNameBox.setMaxLength(ServerIdentity.MAX_CUSTOM_NAME_LENGTH);
        this.serverNameBox.setBordered(true);
        this.serverNameBox.setTextColor(UiTokens.TEXT_PRIMARY);
        this.suppressServerNameResponder = true;
        this.serverNameBox.setValue(this.menu.getCustomServerName());
        this.suppressServerNameResponder = false;
        this.serverNameBox.setResponder(raw -> {
            if (this.suppressServerNameResponder) {
                return;
            }
            String sanitized = ServerIdentity.sanitizeCustomName(raw);
            this.menu.setCustomServerNameClient(sanitized);
            ClientPacketDistributor.sendToServer(new ServerBenchActionPayload(
                    this.menu.containerId,
                    ServerBenchActionPayload.ACTION_SET_SERVER_NAME,
                    0,
                    sanitized
            ));
        });

        this.prioMinus10Button = addRenderableWidget(new FlatButton(
                rix, rpy + 169, 20, 13, Component.literal("-10"), () -> adjustPriority(-10)
        ));
        this.prioMinus1Button = addRenderableWidget(new FlatButton(
                rix + 21, rpy + 169, 19, 13, Component.literal("-1"), () -> adjustPriority(-1)
        ));
        this.prioPlus1Button = addRenderableWidget(new FlatButton(
                rix + 41, rpy + 169, 19, 13, Component.literal("+1"), () -> adjustPriority(1)
        ));
        this.prioPlus10Button = addRenderableWidget(new FlatButton(
                rix + 61, rpy + 169, 21, 13, Component.literal("+10"), () -> adjustPriority(10)
        ));

        this.actionButton = addRenderableWidget(new FlatButton(
                rix, rpy + 194, riw, 18,
                Component.literal(clipToWidth(tr("beyondstorage.ui.bench.btn_build_server", "BUILD"), riw - 4)),
                this::sendBuildOrSave
        ));

        // Right-panel BLUEPRINTS controls (EXACT same rightPanelBounds!)
        this.bpNameBox = addRenderableWidget(new EditBox(
                this.font, rix, rpy + 15, 52, 12,
                Component.literal(tr("beyondstorage.ui.bench.bp_name_hint", "Name"))
        ));
        this.bpNameBox.setMaxLength(ServerBlueprint.MAX_NAME_LENGTH);
        this.bpNameBox.setBordered(true);
        this.bpNameBox.setTextColor(UiTokens.TEXT_PRIMARY);
        this.bpNameBox.setHint(Component.literal(tr("beyondstorage.ui.bench.bp_name_hint", "Name"))
                .withColor(UiTokens.TEXT_SECONDARY));
        this.bpNameBox.setValue(this.bpNameDraft);
        this.bpNameBox.setResponder(text -> this.bpNameDraft = text);

        this.bpSaveButton = addRenderableWidget(new FlatButton(
                rix + 54, rpy + 15, 28, 12,
                Component.literal(tr("beyondstorage.ui.bench.bp_save", "SAVE")),
                this::sendSaveBlueprint
        ));
        this.bpAutoFillButton = addRenderableWidget(new FlatButton(
                rix, rpy + 158, 40, 13,
                Component.literal("FILL"),
                this::sendAutoFillBlueprint
        ));
        this.bpCraftMissingButton = addRenderableWidget(new FlatButton(
                rix + 42, rpy + 158, 40, 13,
                Component.literal("CRAFT"),
                this::sendCraftMissing
        ));
        this.bpBatch1Button = addRenderableWidget(new FlatButton(
                rix, rpy + 174, 20, 12, Component.literal("x1"), () -> sendBatchMultiplier(1)
        ));
        this.bpBatch2Button = addRenderableWidget(new FlatButton(
                rix + 21, rpy + 174, 20, 12, Component.literal("x2"), () -> sendBatchMultiplier(2)
        ));
        this.bpBatch4Button = addRenderableWidget(new FlatButton(
                rix + 42, rpy + 174, 19, 12, Component.literal("x4"), () -> sendBatchMultiplier(4)
        ));
        this.bpBatch8Button = addRenderableWidget(new FlatButton(
                rix + 62, rpy + 174, 20, 12, Component.literal("x8"), () -> sendBatchMultiplier(8)
        ));
        this.bpAutoRefillButton = addRenderableWidget(new FlatButton(
                rix, rpy + 189, riw, 13,
                Component.literal("[ ] Refill"),
                this::sendToggleAutoRefill
        ));

        // Left smart-filtered network component drawer controls
        boolean wide = this.benchLayout.drawerCols() >= ServerBenchLayoutCalculator.DRAWER_COLS_WIDE;
        this.drawerTitleText = wide
                ? tr("beyondstorage.ui.bench.drawer_title", "NET PARTS")
                : "NET";
        int toggleW = wide ? 34 : 28;
        this.drawerSmartToggleBtn = addRenderableWidget(new FlatButton(
                dr.x() + dr.w() - toggleW - 2, dr.y() + 2, toggleW, 12,
                Component.literal(smartToggleLabel()),
                () -> {
                    this.smartFilterEnabled = !this.smartFilterEnabled;
                    if (this.drawerSmartToggleBtn != null) {
                        this.drawerSmartToggleBtn.setMessage(Component.literal(smartToggleLabel()));
                        this.drawerSmartToggleBtn.setToggled(this.smartFilterEnabled);
                        this.drawerSmartToggleBtn.setAccentColor(
                                this.smartFilterEnabled ? UiTokens.ACCENT_CYAN : UiTokens.TEXT_SECONDARY);
                    }
                    this.drawerScrollRow = 0;
                    rebuildDrawerCache();
                }
        ));
        this.drawerSmartToggleBtn.setToggled(this.smartFilterEnabled);
        this.drawerSmartToggleBtn.setAccentColor(
                this.smartFilterEnabled ? UiTokens.ACCENT_CYAN : UiTokens.TEXT_SECONDARY);

        this.drawerSearchBox = addRenderableWidget(new EditBox(
                this.font, dr.x() + 3, dr.y() + ServerBenchLayoutCalculator.DRAWER_SEARCH_Y,
                dr.w() - 6, ServerBenchLayoutCalculator.DRAWER_SEARCH_H,
                Component.literal("Filter parts")
        ));
        this.drawerSearchBox.setMaxLength(40);
        this.drawerSearchBox.setBordered(true);
        this.drawerSearchBox.setTextColor(UiTokens.TEXT_PRIMARY);
        this.drawerSearchBox.setHint(Component.literal("search...").withColor(UiTokens.TEXT_SECONDARY));
        this.drawerSearchBox.setValue(this.drawerSearchText);
        this.drawerSearchBox.setResponder(text -> {
            this.drawerSearchText = text;
            this.drawerScrollRow = 0;
            rebuildDrawerCache();
        });

        this.lastRevision = -1;
        this.bpHeaderText = tr("beyondstorage.ui.bench.bp_title", "BLUEPRINTS");
        this.bomHeaderText = tr("beyondstorage.ui.bench.bp_bom", "BOM");
        syncCachedView();
        syncRightPanelWidgetVisibility();
        rebuildBlueprintCache();
        rebuildDrawerCache();
    }

    public void applyTelemetry(ServerBenchTelemetryPayload payload) {
        this.telemetry = payload;
        if (this.serverNameBox != null && !this.serverNameBox.isFocused()) {
            String remote = ServerIdentity.sanitizeCustomName(payload.customServerName());
            if (!remote.equals(this.serverNameBox.getValue())) {
                this.suppressServerNameResponder = true;
                this.serverNameBox.setValue(remote);
                this.suppressServerNameResponder = false;
                this.menu.setCustomServerNameClient(remote);
            }
        }
        rebuildBlueprintCache();
        rebuildDrawerCache();
    }

    @Override
    public void removed() {
        super.removed();
        ClientPayloadHandlers.clearServerBenchCache();
    }

    private String smartToggleLabel() {
        return this.smartFilterEnabled
                ? tr("beyondstorage.ui.bench.smart_on", "SMART")
                : tr("beyondstorage.ui.bench.smart_off", "ALL");
    }

    private void setRightPanelMode(boolean openBlueprints) {
        this.blueprintsOpen = openBlueprints;
        syncRightPanelWidgetVisibility();
        rebuildBlueprintCache();
    }

    private void syncRightPanelWidgetVisibility() {
        boolean bp = this.blueprintsOpen;
        if (this.tabTelemetryButton != null) {
            this.tabTelemetryButton.setToggled(!bp);
            this.tabTelemetryButton.setAccentColor(UiTokens.ACCENT_CYAN);
        }
        if (this.tabBlueprintsButton != null) {
            this.tabBlueprintsButton.setToggled(bp);
            this.tabBlueprintsButton.setAccentColor(UiTokens.ACCENT_CYAN);
        }

        // Blueprints widgets (in-place inside rightPanelBounds)
        if (this.bpNameBox != null) {
            this.bpNameBox.visible = bp;
            this.bpNameBox.active = bp;
            if (!bp) {
                this.bpNameBox.setFocused(false);
            }
        }
        if (this.bpSaveButton != null) {
            this.bpSaveButton.visible = bp;
            this.bpSaveButton.active = bp;
        }
        if (this.bpAutoFillButton != null) {
            this.bpAutoFillButton.visible = bp;
        }
        if (this.bpCraftMissingButton != null) {
            this.bpCraftMissingButton.visible = bp;
        }
        if (this.bpBatch1Button != null) {
            this.bpBatch1Button.visible = bp;
        }
        if (this.bpBatch2Button != null) {
            this.bpBatch2Button.visible = bp;
        }
        if (this.bpBatch4Button != null) {
            this.bpBatch4Button.visible = bp;
        }
        if (this.bpBatch8Button != null) {
            this.bpBatch8Button.visible = bp;
        }
        if (this.bpAutoRefillButton != null) {
            this.bpAutoRefillButton.visible = bp;
        }

        // Telemetry widgets (exact same rightPanelBounds)
        boolean tel = !bp;
        if (this.serverNameBox != null) {
            this.serverNameBox.visible = tel;
            this.serverNameBox.active = tel;
            if (!tel) {
                this.serverNameBox.setFocused(false);
            }
        }
        if (this.prioMinus10Button != null) this.prioMinus10Button.visible = tel;
        if (this.prioMinus1Button != null) this.prioMinus1Button.visible = tel;
        if (this.prioPlus1Button != null) this.prioPlus1Button.visible = tel;
        if (this.prioPlus10Button != null) this.prioPlus10Button.visible = tel;
        if (this.actionButton != null) this.actionButton.visible = tel;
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

    private void sendSaveBlueprint() {
        String name = (this.bpNameBox != null) ? this.bpNameBox.getValue().trim() : this.bpNameDraft.trim();
        if (name.isEmpty()) {
            name = ServerBlueprint.DEFAULT_NAME;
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

    private void rebuildDrawerCache() {
        this.filteredDrawerItems.clear();
        this.drawerCountMap.clear();

        HardwareLookup lookup = this.menu.getHardwareLookup();
        BenchFilterContext ctx = ServerBenchSmartFilterBridge.buildContext(
                this.menu.getCurrentSnapshot(),
                this.menu.getCurrentLayout(),
                lookup,
                this.smartFilterEnabled,
                this.drawerCategory,
                this.drawerSearchText
        );
        Rect dr = this.benchLayout.drawerBounds();
        int bannerTextMaxW = (this.drawerCategory == DrawerCategory.PCIE)
                ? (dr.w() - 6)
                : Math.max(16, dr.w() - QUICK_NIC_PILL_W - 8);
        this.drawerFilterBanner = clipToWidth(ServerBenchComponentFilter.formatContextBanner(ctx), bannerTextMaxW);

        ServerBenchTelemetryPayload t = this.telemetry;
        if (t == null || !t.online() || !t.powered() || t.hasPortDeficit()) {
            this.drawerScrollRow = 0;
            return;
        }

        List<ComponentCandidate> candidates = new ArrayList<>(t.networkComponents().size());
        Map<String, ServerBenchTelemetryPayload.NetworkComponentEntry> byId = new LinkedHashMap<>();
        for (ServerBenchTelemetryPayload.NetworkComponentEntry entry : t.networkComponents()) {
            if (entry.count() <= 0L) {
                continue;
            }
            String displayName = HardwareTooltipHandler.resolveLocalizedItemName(entry.itemId());
            candidates.add(ServerBenchSmartFilterBridge.toCandidate(entry.itemId(), displayName, lookup));
            byId.put(entry.itemId().toString(), entry);
            this.drawerCountMap.put(entry.itemId(), entry.count());
        }

        List<ComponentCandidate> passed = ServerBenchComponentFilter.filter(candidates, ctx);
        for (ComponentCandidate c : passed) {
            ServerBenchTelemetryPayload.NetworkComponentEntry e = byId.get(c.itemId());
            if (e == null) {
                continue;
            }
            if (this.drawerCategory == DrawerCategory.PCIE && this.pcieSubFilter != PcieSubFilter.ALL) {
                if (!matchesPcieSubFilter(e.itemId(), lookup, this.pcieSubFilter)) {
                    continue;
                }
            }
            Item item = BuiltInRegistries.ITEM.getValue(e.itemId());
            ItemStack icon = (item != Items.AIR) ? new ItemStack(item, 1) : ItemStack.EMPTY;
            this.filteredDrawerItems.add(new CachedDrawerItem(
                    e.itemId(), icon, e.count(), UiNumberFormatter.formatCompact(e.count())
            ));
        }

        int cols = this.benchLayout.drawerCols();
        int totalRows = (this.filteredDrawerItems.size() + cols - 1) / cols;
        int maxScroll = Math.max(0, totalRows - this.benchLayout.drawerRows());
        this.drawerScrollRow = Math.clamp(this.drawerScrollRow, 0, maxScroll);
    }

    private static boolean matchesPcieSubFilter(Identifier itemId, HardwareLookup lookup, PcieSubFilter filter) {
        if (filter == PcieSubFilter.ALL) {
            return true;
        }
        HardwareDefinition def = lookup.findByItem(itemId).orElse(null);
        if (def == null) {
            return false;
        }
        HardwareCategory cat = def.parsedCategory().orElse(null);
        return switch (filter) {
            case ALL -> true;
            case NIC -> cat == HardwareCategory.EXPANSION_CARD && def.stats().nicPorts() > 0;
            case GPU -> cat == HardwareCategory.GPU;
            case HBA -> cat == HardwareCategory.EXPANSION_CARD && (
                    def.modifiers().addSataPorts() > 0
                            || def.modifiers().addSasPorts() > 0
                            || def.modifiers().addNvmeLanes() > 0
                            || def.modifiers().addInternalNvmeBays() > 0
                            || def.modifiers().addDriveBays() > 0
                            || def.compatibility().requiresStorageController()
            );
        };
    }

    private void rebuildBlueprintCache() {
        ServerBenchTelemetryPayload t = this.telemetry;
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
        this.bpCountText = bpCount + "/" + ServerBlueprint.MAX_BLUEPRINTS;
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
            String refillText = autoRefill ? "[x] Auto-Refill" : "[ ] Auto-Refill";
            this.bpAutoRefillButton.setMessage(Component.literal(refillText));
            this.bpAutoRefillButton.setToggled(autoRefill);
            this.bpAutoRefillButton.setAccentColor(autoRefill ? UiTokens.ACCENT_CYAN : UiTokens.BORDER_LINE);
        }

        int innerW = this.benchLayout.rightPanelBounds().w() - 6;
        this.cachedBpRows.clear();
        if (t != null) {
            String sel = t.selectedBlueprintId();
            int maxScroll = Math.max(0, t.blueprints().size() - BP_VISIBLE_ROWS);
            this.bpScrollOffset = Math.clamp(this.bpScrollOffset, 0, maxScroll);
            for (var bp : t.blueprints()) {
                String uuidStr = bp.blueprintId().toString();
                boolean selected = uuidStr.equals(sel);
                String statusText = bp.ready() ? "OK" : ("-" + bp.missingTypes());
                int statusColor = bp.ready() ? UiTokens.STATUS_EMERALD : UiTokens.STATUS_AMBER;
                String clippedName = clipToWidth(bp.name(), Math.max(24, innerW - 38));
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
                int tagColor = entry.missing() > 0L
                        ? (entry.craftable() ? UiTokens.ACCENT_CYAN : UiTokens.STATUS_CRIMSON)
                        : UiTokens.STATUS_EMERALD;
                String rawName = HardwareTooltipHandler.resolveLocalizedItemName(entry.itemId());
                int cw = this.font.width(countText);
                String clipped = clipToWidth(rawName, Math.max(18, innerW - cw - 6));
                this.cachedBomRows.add(new CachedBomRow(clipped, countText, tagColor));
            }
        } else {
            this.bomScrollOffset = 0;
        }

        String code = (t != null) ? t.lastStatusCode() : "";
        switch (code) {
            case "saved" -> {
                this.cachedStatusLine = tr("beyondstorage.ui.bench.bp_status_saved", "Saved");
                this.cachedStatusColor = UiTokens.STATUS_EMERALD;
            }
            case "deleted" -> {
                this.cachedStatusLine = tr("beyondstorage.ui.bench.bp_status_deleted", "Deleted");
                this.cachedStatusColor = UiTokens.TEXT_SECONDARY;
            }
            case "filled" -> {
                this.cachedStatusLine = tr("beyondstorage.ui.bench.bp_status_filled", "Filled");
                this.cachedStatusColor = UiTokens.STATUS_EMERALD;
            }
            case "filled_partial" -> {
                this.cachedStatusLine = tr("beyondstorage.ui.bench.bp_status_partial", "Missing parts");
                this.cachedStatusColor = UiTokens.STATUS_AMBER;
            }
            case "evac_no_room" -> {
                this.cachedStatusLine = tr("beyondstorage.ui.bench.bp_status_no_room", "No room");
                this.cachedStatusColor = UiTokens.STATUS_CRIMSON;
            }
            case "offline" -> {
                this.cachedStatusLine = tr("beyondstorage.ui.bench.bp_status_offline", "Offline");
                this.cachedStatusColor = UiTokens.STATUS_CRIMSON;
            }
            case "craft_started" -> {
                this.cachedStatusLine = tr("beyondstorage.ui.bench.bp_status_craft_started", "Crafting");
                this.cachedStatusColor = UiTokens.ACCENT_CYAN;
            }
            case "craft_failed" -> {
                this.cachedStatusLine = tr("beyondstorage.ui.bench.bp_status_craft_failed", "Craft failed");
                this.cachedStatusColor = UiTokens.STATUS_CRIMSON;
            }
            case "save_invalid" -> {
                this.cachedStatusLine = tr("beyondstorage.ui.bench.bp_status_save_invalid", "Need valid srv");
                this.cachedStatusColor = UiTokens.STATUS_AMBER;
            }
            case "save_limit" -> {
                this.cachedStatusLine = tr("beyondstorage.ui.bench.bp_status_save_limit", "Limit (64)");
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

        if (this.serverNameBox != null) {
            String placeholder = ServerBenchEngine.suggestServerPlaceholderName(
                    this.menu.getCurrentSnapshot(), this.menu.getHardwareLookup());
            this.serverNameBox.setHint(Component.literal(clipToWidth(placeholder, 76))
                    .withColor(UiTokens.TEXT_SECONDARY));
        }

        int prio = this.menu.getStoragePriority();
        boolean prioEditable = (mode == BenchMode.SERVER_MODE);
        this.prioritySectionLabel = tr("beyondstorage.ui.bench.section_priority", "PRIO");
        this.priorityValueText = (prio > 0 ? "+" : "") + prio;
        if (this.prioMinus10Button != null) this.prioMinus10Button.active = prioEditable && prio > -100;
        if (this.prioMinus1Button != null) this.prioMinus1Button.active = prioEditable && prio > -100;
        if (this.prioPlus1Button != null) this.prioPlus1Button.active = prioEditable && prio < 100;
        if (this.prioPlus10Button != null) this.prioPlus10Button.active = prioEditable && prio < 100;

        this.cpuSectionLabel = layout.bladeBackplane()
                ? tr("beyondstorage.ui.bench.section_blades", "BLADES")
                : tr("beyondstorage.ui.bench.section_cpu", "CPU");
        int pcieMaxW = this.benchLayout.centerPanelBounds().w() - (ServerBenchMenu.EXP_START_X - ServerBenchLayoutCalculator.CENTER_PANEL_X) - 4;
        this.pcieSectionLabel = clipToWidth(layout.bladeBackplane() ? "NIC" : "PCIe / NIC", pcieMaxW);
        this.frontSectionLabel = tr("beyondstorage.ui.bench.slot_front", "FRT");

        ServerBenchEngine.BenchSnapshot snapForNic = this.menu.getCurrentSnapshot();
        HardwareLookup lookupForNic = this.menu.getHardwareLookup();
        Identifier[] expSlots = snapForNic.expansionSlots();
        for (int k = 0; k < ServerBenchEngine.EXP_SLOT_COUNT; k++) {
            Identifier expId = (k < expSlots.length) ? expSlots[k] : null;
            if (expId == null) {
                this.expSlotHasNic[k] = false;
            } else {
                HardwareDefinition def = lookupForNic.findByItem(expId).orElse(null);
                this.expSlotHasNic[k] = def != null
                        && def.parsedCategory().orElse(null) == HardwareCategory.EXPANSION_CARD
                        && def.stats().nicPorts() > 0;
            }
        }

        this.fullIssueLines.clear();
        this.wrappedIssueLines.clear();
        this.telemetryRows.clear();
        this.cachedNicTooltip.clear();
        this.nicRowIndex = -1;
        this.synergyActive = false;
        this.noLocalRamWarning = false;
        this.unpackBlockedWarning = false;

        boolean canBuild = this.menu.canBuildCurrent();
        String btnKey = "beyondstorage.ui.bench.btn_build_server";
        UnpackBlockState blockState = this.menu.getUnpackBlockState();

        if (blockState != UnpackBlockState.NONE) {
            this.unpackBlockedWarning = true;
            this.modeBadgeText = (blockState == UnpackBlockState.BLADE) ? "BLADE" : "SERVER";
            this.modeBadgeColor = UiTokens.STATUS_AMBER;
            this.statusBadgeText = "BLK";
            this.statusBadgeColor = UiTokens.STATUS_AMBER;
            addWrappedIssue(blockState == UnpackBlockState.BLADE
                    ? "Clear slots to unpack blade"
                    : "Clear slots to unpack server");
        } else switch (mode) {
            case NONE -> {
                this.modeBadgeText = "IDLE";
                this.modeBadgeColor = UiTokens.TEXT_SECONDARY;
                this.statusBadgeText = "STBY";
                this.statusBadgeColor = UiTokens.TEXT_SECONDARY;
                addWrappedIssue(I18n.get("beyondstorage.ui.bench.hint_insert_base"));
            }
            case BLADE_MODE -> {
                btnKey = this.menu.isEditingExistingServer()
                        ? "beyondstorage.ui.bench.btn_save_changes"
                        : "beyondstorage.ui.bench.btn_build_blade";
                this.modeBadgeText = "BLADE";
                this.modeBadgeColor = UiTokens.ACCENT_CYAN;
                BladeValidationSummary blade = this.menu.getBladePreview();
                if (blade != null && blade.valid()) {
                    this.statusBadgeText = "OK";
                    this.statusBadgeColor = UiTokens.STATUS_EMERALD;
                } else {
                    int count = (blade != null) ? blade.issues().size() : 1;
                    this.statusBadgeText = "ERR " + count;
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
                this.modeBadgeText = "SRV";
                this.modeBadgeColor = UiTokens.ACCENT_CYAN;
                AssembledServerResult srv = this.menu.getServerPreview();
                if (this.menu.getCurrentSnapshot().boardId() == null) {
                    this.statusBadgeText = "ERR";
                    this.statusBadgeColor = UiTokens.STATUS_CRIMSON;
                    addWrappedIssue(I18n.get("beyondstorage.ui.bench.hint_insert_board"));
                } else if (srv != null && srv.valid() && srv.validation().profile().isPresent()) {
                    this.statusBadgeText = "OK";
                    this.statusBadgeColor = UiTokens.STATUS_EMERALD;
                    ResolvedServerProfile profile = srv.validation().profile().get();
                    this.synergyActive = profile.sxmSynergyActive();
                    this.noLocalRamWarning = profile.noLocalRamWarning();
                    populateServerTelemetry(profile, srv.totalItemCapacity(), srv.totalFluidCapacityMb());
                } else {
                    int count = (srv != null) ? srv.validation().issues().size() : 1;
                    this.statusBadgeText = "ERR " + count;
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
            int maxW = this.benchLayout.rightPanelBounds().w() - 10;
            this.actionButton.active = canBuild;
            this.actionButton.setMessage(Component.literal(clipToWidth(I18n.get(btnKey), maxW)));
            this.actionButton.setAccentColor(canBuild ? UiTokens.STATUS_EMERALD : UiTokens.BORDER_LINE);
        }

        // Refresh smart-filtered left drawer whenever bench slots change
        rebuildDrawerCache();
    }

    private void addWrappedIssue(String text) {
        this.fullIssueLines.add(text);
        List<FormattedCharSequence> split =
                this.font.split(Component.literal(text), ServerBenchLayoutCalculator.STATUS_PANEL_W - 6);
        this.wrappedIssueLines.addAll(split);
    }

    private void cacheNicRow(ResolvedServerProfile.ServerNicSummary nic, long maxPortMbps) {
        int color;
        if (nic.usingFallbackLom()) {
            color = UiTokens.TEXT_SECONDARY;
        } else if (maxPortMbps >= 40_000L) {
            color = UiTokens.ACCENT_CYAN;
        } else {
            color = UiTokens.STATUS_EMERALD;
        }
        this.nicRowIndex = this.telemetryRows.size();
        this.telemetryRows.add(new TelemetryRow("NIC", nic.compactLabel(), color));

        this.cachedNicTooltip.clear();
        this.cachedNicTooltip.add(Component.literal(
                "Network Ports (" + nic.totalPorts() + "P · "
                        + ServerBenchEngine.formatAggregateGbps(nic.aggregateMbps()) + ")"
        ).withColor(color));
        for (String line : nic.portLines()) {
            this.cachedNicTooltip.add(Component.literal(line).withColor(UiTokens.TEXT_PRIMARY));
        }
        if (nic.usingFallbackLom()) {
            this.cachedNicTooltip.add(Component.literal(
                    "Install a PCIe/OCP NIC for higher speeds"
            ).withColor(UiTokens.TEXT_SECONDARY));
        }
    }

    private void populateFallbackBudgetTelemetry(BenchLayout layout) {
        ServerBenchEngine.BenchSnapshot snap = this.menu.getCurrentSnapshot();
        HardwareLookup lookup = this.menu.getHardwareLookup();
        int totalLanes = 0;
        int usedLanes = 0;
        if (snap.boardId() != null) {
            totalLanes = lookup.findByItem(snap.boardId()).map(def -> def.slots().pcieLanes()).orElse(0);
        }
        for (ServerBenchEngine.BladeSlotInput entry : snap.cpuOrBladeSlots()) {
            if (entry != null && layout.bladeBackplane()) {
                usedLanes += lookup.findByItem(entry.itemId()).map(def -> def.compatibility().lanesRequired()).orElse(0);
            }
        }
        for (Identifier expId : snap.expansionSlots()) {
            if (expId != null) {
                usedLanes += lookup.findByItem(expId).map(def -> def.compatibility().lanesRequired()).orElse(0);
            }
        }
        int installedDrives = ServerBenchEngine.countOccupied(snap.driveSlots());
        boolean lanesExceeded = totalLanes > 0 && usedLanes > totalLanes;
        this.telemetryRows.add(new TelemetryRow("LANES", usedLanes + "/" + totalLanes,
                lanesExceeded ? UiTokens.STATUS_CRIMSON : UiTokens.ACCENT_CYAN));
        cacheNicRow(
                ServerBenchEngine.computeServerNicSummary(snap, lookup),
                ServerBenchEngine.maxNicPortMbps(snap, lookup)
        );
        this.telemetryRows.add(new TelemetryRow("BAYS", installedDrives + "/" + layout.activeDriveBays(),
                UiTokens.TEXT_PRIMARY));
    }

    private void populateServerTelemetry(ResolvedServerProfile p, long itemCap, long fluidCapMb) {
        int totalCores = p.highClockCores() + p.manyCoreCores();
        long storageBw = p.maxStorageBwUnitsPerTick() / (long) CoreConstants.SUB_UNITS_PER_BW;
        boolean lanesExceeded = p.totalPcieLanes() > 0 && p.usedPcieLanes() > p.totalPcieLanes();
        this.telemetryRows.add(new TelemetryRow("FORM", p.heightU() + "U " + variantName(p.frontVariant()), UiTokens.ACCENT_CYAN));
        this.telemetryRows.add(new TelemetryRow("CPU", totalCores + "C", UiTokens.TEXT_PRIMARY));
        this.telemetryRows.add(new TelemetryRow("RAM", p.noLocalRamWarning() ? "0G" : UiNumberFormatter.formatRamMb(p.totalRamMb()),
                p.noLocalRamWarning() ? UiTokens.STATUS_AMBER : UiTokens.TEXT_PRIMARY));
        this.telemetryRows.add(new TelemetryRow("LANES", p.usedPcieLanes() + "/" + p.totalPcieLanes(),
                lanesExceeded ? UiTokens.STATUS_CRIMSON : UiTokens.ACCENT_CYAN));
        cacheNicRow(p.nicSummary(), p.maxNicPortMbps());
        if (p.gpuBatchFactor() > 0 || p.gpuGcuPerSec() > 0L) {
            this.telemetryRows.add(new TelemetryRow("GPU", "x" + p.gpuBatchFactor() + " " + UiNumberFormatter.formatCompact(p.gpuGcuPerSec()), UiTokens.ACCENT_CYAN));
        }
        this.telemetryRows.add(new TelemetryRow("ITEMS", UiNumberFormatter.formatCompact(itemCap), UiTokens.TEXT_PRIMARY));
        this.telemetryRows.add(new TelemetryRow("FLUID", UiNumberFormatter.formatBucketsFromMb(fluidCapMb), UiTokens.ACCENT_CYAN));
        this.telemetryRows.add(new TelemetryRow("BW/t", UiNumberFormatter.formatCompact(storageBw),
                storageBw > 0L ? UiTokens.ACCENT_CYAN : UiTokens.TEXT_SECONDARY));
        this.telemetryRows.add(new TelemetryRow("PWR", UiNumberFormatter.formatCompact(p.fePerTick()) + " FE", UiTokens.STATUS_AMBER));
        this.telemetryRows.add(new TelemetryRow("HEAT", UiNumberFormatter.formatCompact(p.idleHeatHu()) + "/" + UiNumberFormatter.formatCompact(p.maxHeatHu()), UiTokens.STATUS_CRIMSON));
        if (p.internalFanCoolingHu() > 0) {
            this.telemetryRows.add(new TelemetryRow("COOL", "-" + UiNumberFormatter.formatCompact(p.internalFanCoolingHu()) + " HU", UiTokens.STATUS_EMERALD));
        }
    }

    private void populateBladeTelemetry(BladeValidationSummary b) {
        this.noLocalRamWarning = (b.totalRamMb() <= 0L);
        int totalCores = b.highClockCores() + b.manyCoreCores();
        this.telemetryRows.add(new TelemetryRow("FORM", "BLADE", UiTokens.ACCENT_CYAN));
        this.telemetryRows.add(new TelemetryRow("CPU", totalCores + "C", UiTokens.TEXT_PRIMARY));
        this.telemetryRows.add(new TelemetryRow("RAM", this.noLocalRamWarning ? "0G" : UiNumberFormatter.formatRamMb(b.totalRamMb()),
                this.noLocalRamWarning ? UiTokens.STATUS_AMBER : UiTokens.TEXT_PRIMARY));
        this.telemetryRows.add(new TelemetryRow("PWR", UiNumberFormatter.formatCompact(b.fePerTick()) + " FE", UiTokens.STATUS_AMBER));
        this.telemetryRows.add(new TelemetryRow("HEAT", UiNumberFormatter.formatCompact(b.idleHeatHu()) + "/" + UiNumberFormatter.formatCompact(b.maxHeatHu()), UiTokens.STATUS_CRIMSON));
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

        // Draw left docked smart-filtered network hardware drawer
        drawNetworkPartsDrawer(g, mouseX, mouseY);

        // Main sharp window shell (356x240)
        SharpPanel.drawDeepWindow(g, x, y, this.imageWidth, this.imageHeight);

        // 20 px header bar
        g.fill(x + 1, y + 1, x + this.imageWidth - 1, y + UiTokens.HEADER_HEIGHT, UiTokens.PANEL_SURFACE);
        g.horizontalLine(x + 1, x + this.imageWidth - 2, y + UiTokens.HEADER_HEIGHT - 1, UiTokens.BORDER_LINE);
        g.text(this.font, clipToWidth(I18n.get("beyondstorage.ui.bench.title"), 66), x + 5, y + 6, UiTokens.TEXT_PRIMARY, false);

        int rightEdge = x + this.imageWidth - 4;
        rightEdge = StatusBadge.drawRight(g, this.font, rightEdge, y + 4, this.statusBadgeText, this.statusBadgeColor);
        if (!this.modeBadgeText.isEmpty() && !this.modeBadgeText.equals(this.statusBadgeText)) {
            rightEdge = StatusBadge.drawRight(g, this.font, rightEdge, y + 4, this.modeBadgeText, this.modeBadgeColor);
        }
        StatusBadge.drawRight(g, this.font, rightEdge, y + 4, this.netBadgeText, this.netBadgeColor);

        // Left Column: Base, Board, Bezel, Front 2x2
        Rect lp = this.benchLayout.leftPanelBounds();
        SharpPanel.draw(g, lp.x(), lp.y(), lp.w(), lp.h(), UiTokens.PANEL_SURFACE, UiTokens.BORDER_LINE, false);
        g.text(this.font, "B", lp.x() + 4, y + ServerBenchLayoutCalculator.BASE_SLOT_Y + 4, UiTokens.ACCENT_CYAN, false);
        g.text(this.font, "M", lp.x() + 4, y + ServerBenchLayoutCalculator.BOARD_SLOT_Y + 4,
                layout.boardActive() ? UiTokens.TEXT_SECONDARY : UiTokens.BORDER_LINE, false);

        Slot bezelSlot = this.menu.slots.get(ServerBenchEngine.SLOT_BEZEL);
        if (layout.mode() == BenchMode.SERVER_MODE || bezelSlot.hasItem()) {
            boolean bezelStranded = (layout.mode() != BenchMode.SERVER_MODE) && bezelSlot.hasItem();
            g.text(this.font, "Z", lp.x() + 4, y + ServerBenchLayoutCalculator.BEZEL_SLOT_Y + 4,
                    bezelStranded ? UiTokens.STATUS_AMBER : UiTokens.TEXT_SECONDARY, false);
            SharpPanel.draw(g, x + bezelSlot.x - 1, y + bezelSlot.y - 1, 18, 18,
                    UiTokens.SLOT_SURFACE, bezelStranded ? UiTokens.STATUS_AMBER : UiTokens.BORDER_LINE, false);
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
                    lp.x() + (lp.w() - this.font.width(this.frontSectionLabel)) / 2, y + 98, fColor, false);
            for (int f = 0; f < ServerBenchEngine.FRONT_SLOT_COUNT; f++) {
                Slot fs = this.menu.slots.get(ServerBenchEngine.SLOT_FRONT_START + f);
                boolean active = layout.isFrontSlotActive(f);
                boolean stranded = !active && fs.hasItem();
                int fill = (active || stranded) ? UiTokens.SLOT_SURFACE : UiTokens.BG_DEEP;
                int border = stranded ? UiTokens.STATUS_AMBER
                        : (active ? UiTokens.BORDER_LINE : UiTokens.GRID_LINE_SUBTLE);
                SharpPanel.draw(g, x + fs.x - 1, y + fs.y - 1, 18, 18, fill, border, false);
            }
        }

        // Center Column: Dynamic Component Matrix
        Rect cp = this.benchLayout.centerPanelBounds();
        SharpPanel.draw(g, cp.x(), cp.y(), cp.w(), cp.h(), UiTokens.PANEL_SURFACE, UiTokens.BORDER_LINE, false);
        g.text(this.font, this.cpuSectionLabel, x + ServerBenchMenu.CPU_START_X, y + 21, UiTokens.TEXT_SECONDARY, false);
        g.verticalLine(x + 119, y + 22, y + 63, UiTokens.GRID_LINE_SUBTLE);
        g.text(this.font, this.pcieSectionLabel, x + ServerBenchMenu.EXP_START_X, y + 21, UiTokens.TEXT_SECONDARY, false);
        g.text(this.font, "RAM", x + ServerBenchMenu.RAM_START_X, y + 60, UiTokens.TEXT_SECONDARY, false);
        g.text(this.font, "DRV (" + layout.activeDriveBays() + ")",
                x + ServerBenchMenu.DRIVE_START_X, y + 105, UiTokens.TEXT_SECONDARY, false);

        int pw = this.font.width(this.drivePageLabel);
        int pagerColor = (this.unpackBlockedWarning && this.menu.hasOccupiedDriveOutsideCurrentPage())
                ? UiTokens.STATUS_AMBER : UiTokens.ACCENT_CYAN;
        g.text(this.font, this.drivePageLabel, x + ServerBenchLayoutCalculator.PAGER_X + (32 - pw) / 2, y + 109, pagerColor, false);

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
                SharpPanel.draw(g, sx, sy, 18, 18, UiTokens.SLOT_SURFACE,
                        this.unpackBlockedWarning ? UiTokens.STATUS_AMBER : UiTokens.ACCENT_CYAN, false);
                continue;
            }
            if (i >= ServerBenchEngine.SLOT_EXP_START && i < ServerBenchEngine.SLOT_DRIVE_START) {
                int expIdx = i - ServerBenchEngine.SLOT_EXP_START;
                if (layout.isExpansionSlotBlockedByDualGpu(expIdx) && !slot.hasItem()) {
                    SharpPanel.draw(g, sx, sy, 18, 18, UiTokens.BG_DEEP, UiTokens.STATUS_AMBER, false);
                    String lockGlyph = "X";
                    g.text(this.font, lockGlyph, sx + (18 - this.font.width(lockGlyph)) / 2, sy + 5, UiTokens.STATUS_AMBER, false);
                    continue;
                }
            }
            boolean active = (i >= ServerBenchEngine.SLOT_DRIVE_START)
                    ? (i - ServerBenchEngine.SLOT_DRIVE_START) < layout.activeDriveBays()
                    : layout.isBenchSlotActive(i);
            boolean stranded = !active && slot.hasItem();
            int fill = (active || stranded) ? UiTokens.SLOT_SURFACE : UiTokens.BG_DEEP;
            int border = stranded ? UiTokens.STATUS_AMBER
                    : (active ? UiTokens.BORDER_LINE : UiTokens.GRID_LINE_SUBTLE);
            SharpPanel.draw(g, sx, sy, 18, 18, fill, border, false);
            if (i >= ServerBenchEngine.SLOT_EXP_START && i < ServerBenchEngine.SLOT_DRIVE_START) {
                int expIdx = i - ServerBenchEngine.SLOT_EXP_START;
                if (this.expSlotHasNic[expIdx]) {
                    g.fill(sx + 14, sy + 1, sx + 17, sy + 2, UiTokens.ACCENT_CYAN);
                    g.fill(sx + 16, sy + 1, sx + 17, sy + 4, UiTokens.ACCENT_CYAN);
                }
            }
        }

        // Bottom-Left: Player Inventory
        Rect ip = this.benchLayout.invPanelBounds();
        SharpPanel.draw(g, ip.x(), ip.y(), ip.w(), ip.h(), UiTokens.PANEL_SURFACE, UiTokens.BORDER_LINE, false);
        for (int i = ServerBenchMenu.PERSISTED_SLOT_COUNT; i < ServerBenchMenu.PLAYER_SLOT_END; i++) {
            Slot slot = this.menu.slots.get(i);
            SharpPanel.drawSlotFrame(g, x + slot.x, y + slot.y);
        }

        // Bottom-Center: Validation / Status Issues Panel
        Rect sp = this.benchLayout.statusPanelBounds();
        SharpPanel.draw(g, sp.x(), sp.y(), sp.w(), sp.h(), UiTokens.PANEL_SURFACE, UiTokens.BORDER_LINE, false);
        g.text(this.font, "STATUS", sp.x() + 4, sp.y() + 3, UiTokens.TEXT_SECONDARY, false);
        g.horizontalLine(sp.x() + 1, sp.right() - 2, sp.y() + 12, UiTokens.GRID_LINE_SUBTLE);
        if (this.wrappedIssueLines.isEmpty()) {
            g.text(this.font, "READY", sp.x() + 4, sp.y() + 16, UiTokens.STATUS_EMERALD, false);
        } else {
            int lineY = sp.y() + 15;
            int maxLines = 6;
            int textColor = this.unpackBlockedWarning
                    ? UiTokens.STATUS_AMBER
                    : ((layout.mode() == BenchMode.NONE) ? UiTokens.TEXT_SECONDARY : UiTokens.STATUS_CRIMSON);
            int visible = Math.min(maxLines, this.wrappedIssueLines.size());
            boolean overflow = this.wrappedIssueLines.size() > maxLines;
            for (int i = 0; i < (overflow ? maxLines - 1 : visible); i++) {
                g.text(this.font, this.wrappedIssueLines.get(i), sp.x() + 4, lineY, textColor, false);
                lineY += 10;
            }
            if (overflow) {
                int extra = this.wrappedIssueLines.size() - (maxLines - 1);
                g.text(this.font, "+" + extra + " more", sp.x() + 4, lineY, UiTokens.STATUS_AMBER, false);
            }
        }

        // Right Column: IN-PLACE switch between TELEMETRY and BLUEPRINTS
        Rect rp = this.benchLayout.rightPanelBounds();
        SharpPanel.draw(g, rp.x(), rp.y(), rp.w(), rp.h(), UiTokens.PANEL_SURFACE, UiTokens.BORDER_LINE, false);
        if (this.blueprintsOpen) {
            drawInPlaceBlueprintsPanel(g, rp, mouseX, mouseY);
        } else {
            drawTelemetryPanel(g, rp, layout);
        }
    }

    private void drawTelemetryPanel(GuiGraphicsExtractor g, Rect rp, BenchLayout layout) {
        g.text(this.font, "TELEMETRY", rp.x() + 3, rp.y() + 3, UiTokens.TEXT_SECONDARY, false);
        g.horizontalLine(rp.x() + 1, rp.right() - 2, rp.y() + 12, UiTokens.GRID_LINE_SUBTLE);

        int rowY = rp.y() + 15;
        int maxTelemetryY = rp.y() + 123;
        for (TelemetryRow row : this.telemetryRows) {
            if (rowY > maxTelemetryY) {
                break;
            }
            g.text(this.font, row.label(), rp.x() + 3, rowY, UiTokens.TEXT_SECONDARY, false);
            String clipped = clipToWidth(row.value(), rp.w() - 6 - this.font.width(row.label()) - 2);
            int vw = this.font.width(clipped);
            g.text(this.font, clipped, rp.right() - 3 - vw, rowY, row.color(), false);
            rowY += 9;
        }
        if (this.synergyActive && rowY <= maxTelemetryY) {
            StatusBadge.draw(g, this.font, rp.x() + 3, rowY, "SXM", UiTokens.ACCENT_CYAN);
        }

        g.horizontalLine(rp.x() + 1, rp.right() - 2, rp.y() + 131, UiTokens.GRID_LINE_SUBTLE);
        g.text(this.font, tr("beyondstorage.ui.bench.server_name", "SERVER NAME"),
                rp.x() + 3, rp.y() + 134, UiTokens.TEXT_SECONDARY, false);

        // serverNameBox sits at rp.y() + 143 .. 155
        g.text(this.font, this.prioritySectionLabel, rp.x() + 3, rp.y() + 159,
                layout.mode() == BenchMode.SERVER_MODE ? UiTokens.TEXT_SECONDARY : UiTokens.BORDER_LINE, false);
        int prioW = this.font.width(this.priorityValueText);
        int prioColor = this.menu.getStoragePriority() == 0 ? UiTokens.TEXT_SECONDARY : UiTokens.ACCENT_CYAN;
        g.text(this.font, this.priorityValueText, rp.right() - 3 - prioW, rp.y() + 159, prioColor, false);
    }

    private void drawInPlaceBlueprintsPanel(GuiGraphicsExtractor g, Rect rp, int mouseX, int mouseY) {
        g.text(this.font, clipToWidth(this.bpHeaderText, 56), rp.x() + 3, rp.y() + 3, UiTokens.ACCENT_CYAN, false);
        int cw = this.font.width(this.bpCountText);
        g.text(this.font, this.bpCountText, rp.right() - 3 - cw, rp.y() + 3, UiTokens.TEXT_SECONDARY, false);
        g.horizontalLine(rp.x() + 1, rp.right() - 2, rp.y() + 12, UiTokens.GRID_LINE_SUBTLE);

        // Blueprint list (rp.x()+3, rp.y()+30, w=82, h=52)
        int listX = rp.x() + 3;
        int listY = rp.y() + 30;
        int listW = rp.w() - 6;
        int listH = BP_VISIBLE_ROWS * BP_ROW_H;
        SharpPanel.draw(g, listX, listY, listW, listH, UiTokens.BG_DEEP, UiTokens.GRID_LINE_SUBTLE, false);
        if (this.cachedBpRows.isEmpty()) {
            g.text(this.font, clipToWidth("No blueprints", listW - 4), listX + 2, listY + 4, UiTokens.TEXT_SECONDARY, false);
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
                g.text(this.font, row.heightLabel(), listX + 2, ry + 2, UiTokens.ACCENT_CYAN, false);
                g.text(this.font, row.name(), listX + 15, ry + 2, UiTokens.TEXT_PRIMARY, false);
                int delX = listX + listW - 9;
                boolean hoverDel = mouseX >= delX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + BP_ROW_H;
                g.text(this.font, "X", delX + 1, ry + 2, hoverDel ? UiTokens.STATUS_CRIMSON : UiTokens.TEXT_SECONDARY, false);
            }
        }

        // BOM table (rp.y()+84 header, rp.y()+93 list, h=50)
        int bomHeaderY = listY + listH + 2;
        g.text(this.font, this.bomHeaderText, listX, bomHeaderY, UiTokens.TEXT_SECONDARY, false);
        int bomY = bomHeaderY + 9;
        int bomH = BOM_VISIBLE_ROWS * BOM_ROW_H;
        SharpPanel.draw(g, listX, bomY, listW, bomH, UiTokens.BG_DEEP, UiTokens.GRID_LINE_SUBTLE, false);
        if (this.cachedBomRows.isEmpty()) {
            g.text(this.font, clipToWidth("Select BP", listW - 4), listX + 2, bomY + 3, UiTokens.TEXT_SECONDARY, false);
        } else {
            for (int i = 0; i < BOM_VISIBLE_ROWS; i++) {
                int idx = this.bomScrollOffset + i;
                if (idx >= this.cachedBomRows.size()) {
                    break;
                }
                CachedBomRow row = this.cachedBomRows.get(idx);
                int ry = bomY + i * BOM_ROW_H;
                g.text(this.font, row.itemName(), listX + 2, ry + 1, UiTokens.TEXT_PRIMARY, false);
                int countW = this.font.width(row.countText());
                g.text(this.font, row.countText(), listX + listW - 2 - countW, ry + 1, row.color(), false);
            }
        }

        if (!this.cachedStatusLine.isEmpty()) {
            g.text(this.font, clipToWidth(this.cachedStatusLine, listW), listX, rp.y() + 146, this.cachedStatusColor, false);
        }
    }

    private void drawNetworkPartsDrawer(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        Rect dr = this.benchLayout.drawerBounds();
        SharpPanel.drawDeepWindow(g, dr.x(), dr.y(), dr.w(), dr.h());
        g.fill(dr.x() + 1, dr.y() + 1, dr.right() - 1, dr.y() + ServerBenchLayoutCalculator.DRAWER_HEADER_H,
                UiTokens.PANEL_SURFACE);
        g.horizontalLine(dr.x() + 1, dr.right() - 2, dr.y() + ServerBenchLayoutCalculator.DRAWER_HEADER_H,
                UiTokens.BORDER_LINE);
        g.text(this.font, this.drawerTitleText, dr.x() + 4, dr.y() + 4, UiTokens.ACCENT_CYAN, false);

        // 1-line active smart filter banner (or 4 PCIe sub-filter micro-pills when PCIE tab is active)
        int bannerY = dr.y() + ServerBenchLayoutCalculator.DRAWER_BANNER_Y;
        int bannerH = ServerBenchLayoutCalculator.DRAWER_BANNER_H;
        g.fill(dr.x() + 2, bannerY, dr.right() - 2, bannerY + bannerH, UiTokens.BG_DEEP);
        if (this.drawerCategory == DrawerCategory.PCIE) {
            int pillGap = 1;
            int pillW = (dr.w() - 4 - pillGap * 3) / 4;
            for (int i = 0; i < PCIE_SUB_FILTERS.length; i++) {
                PcieSubFilter sub = PCIE_SUB_FILTERS[i];
                int px = dr.x() + 2 + i * (pillW + pillGap);
                boolean active = (this.pcieSubFilter == sub);
                boolean hover = mouseX >= px && mouseX < px + pillW && mouseY >= bannerY && mouseY < bannerY + bannerH;
                int bg = active ? 0xFF1D3342 : (hover ? 0xFF28303E : UiTokens.SLOT_SURFACE);
                int border = active ? UiTokens.ACCENT_CYAN : (hover ? UiTokens.ACCENT_CYAN : UiTokens.BORDER_LINE);
                g.fill(px, bannerY, px + pillW, bannerY + bannerH, bg);
                g.outline(px, bannerY, pillW, bannerH, border);
                drawMicroPillLabel(g, sub.label(), px, bannerY, pillW, bannerH,
                        active ? UiTokens.ACCENT_CYAN : UiTokens.TEXT_PRIMARY);
            }
        } else {
            g.text(this.font, this.drawerFilterBanner,
                    dr.x() + 4, bannerY + 1,
                    this.smartFilterEnabled ? UiTokens.ACCENT_CYAN : UiTokens.TEXT_SECONDARY, false);
            int pillX = dr.right() - 2 - QUICK_NIC_PILL_W;
            boolean hover = mouseX >= pillX && mouseX < pillX + QUICK_NIC_PILL_W
                    && mouseY >= bannerY && mouseY < bannerY + bannerH;
            int bg = hover ? 0xFF1D3342 : UiTokens.SLOT_SURFACE;
            int border = hover ? UiTokens.ACCENT_CYAN : UiTokens.BORDER_LINE;
            g.fill(pillX, bannerY, pillX + QUICK_NIC_PILL_W, bannerY + bannerH, bg);
            g.outline(pillX, bannerY, QUICK_NIC_PILL_W, bannerH, border);
            drawMicroPillLabel(g, "NIC", pillX, bannerY, QUICK_NIC_PILL_W, bannerH, UiTokens.ACCENT_CYAN);
        }

        // 2x4 Category Tabs (ALL | BASE | BRD | CPU / RAM | PCIe | DRV | FRT)
        int tabGap = 1;
        int tabW = (dr.w() - 4 - tabGap * 3) / 4;
        for (int i = 0; i < DRAWER_CATS.length; i++) {
            int col = i % 4;
            int row = i / 4;
            int tx = dr.x() + 2 + col * (tabW + tabGap);
            int ty = dr.y() + ServerBenchLayoutCalculator.DRAWER_TABS_Y + row * (ServerBenchLayoutCalculator.DRAWER_TAB_H + 1);
            boolean active = (this.drawerCategory == DRAWER_CATS[i]);
            boolean hover = mouseX >= tx && mouseX < tx + tabW && mouseY >= ty && mouseY < ty + ServerBenchLayoutCalculator.DRAWER_TAB_H;
            int bg = active ? 0xFF1D3342 : (hover ? 0xFF28303E : UiTokens.SLOT_SURFACE);
            int border = active ? UiTokens.ACCENT_CYAN : (hover ? UiTokens.ACCENT_CYAN : UiTokens.BORDER_LINE);
            g.fill(tx, ty, tx + tabW, ty + ServerBenchLayoutCalculator.DRAWER_TAB_H, bg);
            g.outline(tx, ty, tabW, ServerBenchLayoutCalculator.DRAWER_TAB_H, border);
            String lbl = clipToWidth(DRAWER_CATS[i].shortLabel(), tabW - 2);
            int lw = this.font.width(lbl);
            g.text(this.font, lbl, tx + Math.max(0, (tabW - lw) / 2), ty + 2,
                    active ? UiTokens.ACCENT_CYAN : UiTokens.TEXT_PRIMARY, false);
        }

        int gx = this.benchLayout.drawerGridX();
        int gy = this.benchLayout.drawerGridY();
        int gw = this.benchLayout.drawerGridWidth();
        int gh = this.benchLayout.drawerGridHeight();

        ServerBenchTelemetryPayload t = this.telemetry;
        boolean online = t != null && t.online() && t.powered() && !t.hasPortDeficit();
        if (!online) {
            SharpPanel.draw(g, gx - 1, gy - 1, gw + 2, gh + 2, UiTokens.BG_DEEP, UiTokens.GRID_LINE_SUBTLE, false);
            String offlineMsg = tr("beyondstorage.ui.bench.no_network_link", "NO NETWORK LINK");
            List<FormattedCharSequence> lines = this.font.split(Component.literal(offlineMsg), Math.max(32, gw - 6));
            int ly = gy + Math.max(8, (gh - lines.size() * 10) / 2);
            for (FormattedCharSequence line : lines) {
                int lw = this.font.width(line);
                g.text(this.font, line, gx + (gw - lw) / 2, ly, UiTokens.STATUS_AMBER, false);
                ly += 10;
            }
            return;
        }

        int cols = this.benchLayout.drawerCols();
        int rows = this.benchLayout.drawerRows();
        int cell = this.benchLayout.drawerCellSize();
        int start = this.drawerScrollRow * cols;
        int hovered = hoveredDrawerIndex(mouseX, mouseY);

        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int cx = gx + c * cell;
                int cy = gy + r * cell;
                int idx = start + r * cols + c;
                g.fill(cx, cy, cx + cell - 1, cy + cell - 1, UiTokens.SLOT_SURFACE);
                g.outline(cx, cy, cell - 1, cell - 1,
                        (idx == hovered) ? UiTokens.ACCENT_CYAN : UiTokens.GRID_LINE_SUBTLE);
                if (idx < this.filteredDrawerItems.size()) {
                    CachedDrawerItem item = this.filteredDrawerItems.get(idx);
                    if (!item.icon.isEmpty()) {
                        if (cell >= 18) {
                            g.fakeItem(item.icon, cx + 1, cy + 1);
                        } else {
                            g.pose().pushMatrix();
                            g.pose().translate(cx + 0.5f, cy + 0.5f);
                            g.pose().scale(0.875f, 0.875f);
                            g.fakeItem(item.icon, 0, 0);
                            g.pose().popMatrix();
                        }
                    }
                    final float qtyScale = 0.55f;
                    int cw = this.font.width(item.countLabel);
                    float drawX = cx + cell - 1.5f - (cw * qtyScale);
                    float drawY = cy + cell - 1.5f - (8.0f * qtyScale);
                    g.pose().pushMatrix();
                    g.pose().translate(drawX, drawY);
                    g.pose().scale(qtyScale, qtyScale);
                    g.text(this.font, item.countLabel, 0, 0, UiTokens.TEXT_PRIMARY, true);
                    g.pose().popMatrix();
                }
            }
        }
        // Bottom drawer stock counter
        String footer = this.filteredDrawerItems.size() + " parts";
        g.text(this.font, footer, dr.x() + 4, dr.bottom() - 12, UiTokens.TEXT_SECONDARY, false);
    }

    private int hoveredDrawerIndex(double mouseX, double mouseY) {
        int gx = this.benchLayout.drawerGridX();
        int gy = this.benchLayout.drawerGridY();
        int gw = this.benchLayout.drawerGridWidth();
        int gh = this.benchLayout.drawerGridHeight();
        if (mouseX < gx || mouseX >= gx + gw || mouseY < gy || mouseY >= gy + gh) {
            return -1;
        }
        int cell = this.benchLayout.drawerCellSize();
        int col = (int) ((mouseX - gx) / cell);
        int row = (int) ((mouseY - gy) / cell);
        return (this.drawerScrollRow + row) * this.benchLayout.drawerCols() + col;
    }

    private void drawMicroPillLabel(GuiGraphicsExtractor g, String label, int px, int py, int pw, int ph, int color) {
        int lw = this.font.width(label);
        if (lw <= pw - 2) {
            g.text(this.font, label, px + (pw - lw) / 2, py + (ph - 7) / 2, color, false);
        } else {
            final float scale = 0.72f;
            float tx = px + Math.max(0.5f, (pw - lw * scale) * 0.5f);
            float ty = py + (ph - 7.0f * scale) * 0.5f;
            g.pose().pushMatrix();
            g.pose().translate(tx, ty);
            g.pose().scale(scale, scale);
            g.text(this.font, label, 0, 0, color, false);
            g.pose().popMatrix();
        }
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top) {
        if (this.benchLayout.drawerBounds().contains(mouseX, mouseY)) {
            return false;
        }
        return super.hasClickedOutside(mouseX, mouseY, left, top);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();

        // Left smart-filtered drawer interactions
        Rect dr = this.benchLayout.drawerBounds();
        if (dr.contains(mouseX, mouseY)) {
            // Drawer banner: 4 PCIe micro-pills when PCIE tab is active, or quick [NIC] pill otherwise
            int bannerY = dr.y() + ServerBenchLayoutCalculator.DRAWER_BANNER_Y;
            int bannerH = ServerBenchLayoutCalculator.DRAWER_BANNER_H;
            if (mouseY >= bannerY && mouseY < bannerY + bannerH) {
                if (this.drawerCategory == DrawerCategory.PCIE) {
                    int pillGap = 1;
                    int pillW = (dr.w() - 4 - pillGap * 3) / 4;
                    for (int i = 0; i < PCIE_SUB_FILTERS.length; i++) {
                        int px = dr.x() + 2 + i * (pillW + pillGap);
                        if (mouseX >= px && mouseX < px + pillW) {
                            this.pcieSubFilter = PCIE_SUB_FILTERS[i];
                            this.drawerScrollRow = 0;
                            rebuildDrawerCache();
                            return true;
                        }
                    }
                } else {
                    int pillX = dr.right() - 2 - QUICK_NIC_PILL_W;
                    if (mouseX >= pillX && mouseX < pillX + QUICK_NIC_PILL_W) {
                        this.drawerCategory = DrawerCategory.PCIE;
                        this.pcieSubFilter = PcieSubFilter.NIC;
                        this.drawerScrollRow = 0;
                        rebuildDrawerCache();
                        return true;
                    }
                }
            }
            // Category tabs (2x4)
            int tabGap = 1;
            int tabW = (dr.w() - 4 - tabGap * 3) / 4;
            for (int i = 0; i < DRAWER_CATS.length; i++) {
                int col = i % 4;
                int row = i / 4;
                int tx = dr.x() + 2 + col * (tabW + tabGap);
                int ty = dr.y() + ServerBenchLayoutCalculator.DRAWER_TABS_Y + row * (ServerBenchLayoutCalculator.DRAWER_TAB_H + 1);
                if (mouseX >= tx && mouseX < tx + tabW && mouseY >= ty && mouseY < ty + ServerBenchLayoutCalculator.DRAWER_TAB_H) {
                    this.drawerCategory = DRAWER_CATS[i];
                    this.drawerScrollRow = 0;
                    rebuildDrawerCache();
                    return true;
                }
            }
            // Drawer grid click: return carried item, Shift+LMB quick-insert, or LMB/RMB pickup
            int gx = this.benchLayout.drawerGridX();
            int gy = this.benchLayout.drawerGridY();
            if (mouseX >= gx && mouseX < gx + this.benchLayout.drawerGridWidth()
                    && mouseY >= gy && mouseY < gy + this.benchLayout.drawerGridHeight()) {
                if (!this.menu.getCarried().isEmpty()) {
                    ClientPacketDistributor.sendToServer(new ServerBenchActionPayload(
                            this.menu.containerId,
                            ServerBenchActionPayload.ACTION_DRAWER_RETURN_CARRIED,
                            0
                    ));
                    return true;
                }
                int idx = hoveredDrawerIndex(mouseX, mouseY);
                if (idx >= 0 && idx < this.filteredDrawerItems.size()) {
                    CachedDrawerItem item = this.filteredDrawerItems.get(idx);
                    if (event.hasShiftDown() && event.button() == 0) {
                        ClientPacketDistributor.sendToServer(new ServerBenchActionPayload(
                                this.menu.containerId,
                                ServerBenchActionPayload.ACTION_DRAWER_QUICK_INSERT_BENCH,
                                1,
                                item.itemId.toString()
                        ));
                    } else {
                        int want = (event.button() == 1) ? 1 : 64;
                        ClientPacketDistributor.sendToServer(new ServerBenchActionPayload(
                                this.menu.containerId,
                                ServerBenchActionPayload.ACTION_DRAWER_PICKUP,
                                want,
                                item.itemId.toString()
                        ));
                    }
                    return true;
                }
            }
        }

        // In-place BLUEPRINTS list clicks
        if (this.blueprintsOpen && event.button() == 0) {
            Rect rp = this.benchLayout.rightPanelBounds();
            int listX = rp.x() + 3;
            int listY = rp.y() + 30;
            int listW = rp.w() - 6;
            int listH = BP_VISIBLE_ROWS * BP_ROW_H;
            if (mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH) {
                int idx = this.bpScrollOffset + (int) ((mouseY - listY) / BP_ROW_H);
                if (idx >= 0 && idx < this.cachedBpRows.size()) {
                    CachedBpRow row = this.cachedBpRows.get(idx);
                    int delX = listX + listW - 9;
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
        if (scrollY != 0.0) {
            if (this.benchLayout.drawerBounds().contains(mouseX, mouseY)) {
                int cols = this.benchLayout.drawerCols();
                int totalRows = (this.filteredDrawerItems.size() + cols - 1) / cols;
                int maxScroll = Math.max(0, totalRows - this.benchLayout.drawerRows());
                this.drawerScrollRow = Math.clamp(this.drawerScrollRow + (scrollY > 0 ? -1 : 1), 0, maxScroll);
                return true;
            }
            if (this.blueprintsOpen) {
                Rect rp = this.benchLayout.rightPanelBounds();
                int listX = rp.x() + 3;
                int listY = rp.y() + 30;
                int listW = rp.w() - 6;
                int listH = BP_VISIBLE_ROWS * BP_ROW_H;
                if (mouseX >= listX && mouseX < listX + listW && mouseY >= listY && mouseY < listY + listH) {
                    int maxScroll = Math.max(0, this.cachedBpRows.size() - BP_VISIBLE_ROWS);
                    this.bpScrollOffset = Math.clamp(this.bpScrollOffset + (scrollY > 0 ? -1 : 1), 0, maxScroll);
                    return true;
                }
                int bomY = listY + listH + 11;
                int bomH = BOM_VISIBLE_ROWS * BOM_ROW_H;
                if (mouseX >= listX && mouseX < listX + listW && mouseY >= bomY && mouseY < bomY + bomH) {
                    int maxScroll = Math.max(0, this.cachedBomRows.size() - BOM_VISIBLE_ROWS);
                    this.bomScrollOffset = Math.clamp(this.bomScrollOffset + (scrollY > 0 ? -1 : 1), 0, maxScroll);
                    return true;
                }
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        EditBox active = null;
        if (this.drawerSearchBox != null && this.drawerSearchBox.isFocused()) {
            active = this.drawerSearchBox;
        } else if (!this.blueprintsOpen && this.serverNameBox != null && this.serverNameBox.isFocused()) {
            active = this.serverNameBox;
        } else if (this.blueprintsOpen && this.bpNameBox != null && this.bpNameBox.isFocused()) {
            active = this.bpNameBox;
        }
        if (active != null) {
            if (event.isEscape()) {
                active.setFocused(false);
                this.setFocused(null);
                return true;
            }
            if (event.isConfirmation()) {
                if (active == this.bpNameBox) {
                    sendSaveBlueprint();
                } else {
                    active.setFocused(false);
                    this.setFocused(null);
                }
                return true;
            }
            if (active.keyPressed(event) || active.canConsumeInput()) {
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (this.drawerSearchBox != null && this.drawerSearchBox.isFocused()) {
            return this.drawerSearchBox.charTyped(event);
        }
        if (!this.blueprintsOpen && this.serverNameBox != null && this.serverNameBox.isFocused()) {
            return this.serverNameBox.charTyped(event);
        }
        if (this.blueprintsOpen && this.bpNameBox != null && this.bpNameBox.isFocused()) {
            return this.bpNameBox.charTyped(event);
        }
        return super.charTyped(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);

        // Hover tooltip for left smart drawer item
        int drawerIdx = hoveredDrawerIndex(mouseX, mouseY);
        if (drawerIdx >= 0 && drawerIdx < this.filteredDrawerItems.size() && this.minecraft != null) {
            CachedDrawerItem item = this.filteredDrawerItems.get(drawerIdx);
            if (!item.icon.isEmpty()) {
                List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(this.minecraft, item.icon));
                lines.add(Component.literal("Stock: " + item.count + "  |  Shift+LMB: Insert").withColor(UiTokens.ACCENT_CYAN));
                g.setComponentTooltipForNextFrame(this.font, lines, mouseX, mouseY);
                return;
            }
        }

        // Empty base/board/bezel tooltips (keeps compact left column crystal clear)
        BenchLayout layout = this.menu.getCurrentLayout();
        if (mouseInSlot(ServerBenchEngine.SLOT_BASE, mouseX, mouseY) && !this.menu.slots.get(ServerBenchEngine.SLOT_BASE).hasItem()) {
            g.setComponentTooltipForNextFrame(this.font, List.of(Component.literal(I18n.get("beyondstorage.ui.bench.slot_base"))), mouseX, mouseY);
            return;
        }
        if (mouseInSlot(ServerBenchEngine.SLOT_BOARD, mouseX, mouseY) && !this.menu.slots.get(ServerBenchEngine.SLOT_BOARD).hasItem()) {
            String key = (layout.mode() == BenchMode.BLADE_MODE)
                    ? "beyondstorage.ui.bench.blade_no_board" : "beyondstorage.ui.bench.slot_board";
            g.setComponentTooltipForNextFrame(this.font, List.of(Component.literal(I18n.get(key))), mouseX, mouseY);
            return;
        }
        if (layout.mode() == BenchMode.SERVER_MODE
                && mouseInSlot(ServerBenchEngine.SLOT_BEZEL, mouseX, mouseY)
                && !this.menu.slots.get(ServerBenchEngine.SLOT_BEZEL).hasItem()) {
            g.setComponentTooltipForNextFrame(this.font,
                    List.of(Component.literal(I18n.get("beyondstorage.ui.server_bench.bezel_tooltip"))),
                    mouseX, mouseY);
            return;
        }

        // Dual-GPU blocked expansion slot tooltip
        for (int k = 0; k < ServerBenchEngine.EXP_SLOT_COUNT; k++) {
            if (!layout.isExpansionSlotBlockedByDualGpu(k)) {
                continue;
            }
            if (mouseInSlot(ServerBenchEngine.SLOT_EXP_START + k, mouseX, mouseY)) {
                g.setComponentTooltipForNextFrame(this.font,
                        List.of(Component.literal(I18n.get("beyondstorage.ui.bench.dual_gpu_tooltip"))),
                        mouseX, mouseY);
                return;
            }
        }

        // Empty slot tooltips for Front, CPU/Blade, RAM, PCIe/NIC, and active-page Drive bays
        int drivePage = this.menu.getDrivePage();
        if (layout.mode() == BenchMode.SERVER_MODE) {
            for (int f = 0; f < ServerBenchEngine.FRONT_SLOT_COUNT; f++) {
                int slotIdx = ServerBenchEngine.SLOT_FRONT_START + f;
                if (mouseInSlot(slotIdx, mouseX, mouseY) && !this.menu.slots.get(slotIdx).hasItem()) {
                    g.setComponentTooltipForNextFrame(this.font, TIP_FRONT_MODULES, mouseX, mouseY);
                    return;
                }
            }
        }
        for (int c = 0; c < ServerBenchEngine.CPU_SLOT_COUNT; c++) {
            int slotIdx = ServerBenchEngine.SLOT_CPU_START + c;
            if (mouseInSlot(slotIdx, mouseX, mouseY) && !this.menu.slots.get(slotIdx).hasItem()) {
                g.setComponentTooltipForNextFrame(this.font,
                        layout.bladeBackplane() ? TIP_BLADE_BAY : TIP_CPU_SOCKET,
                        mouseX, mouseY);
                return;
            }
        }
        for (int k = 0; k < ServerBenchEngine.EXP_SLOT_COUNT; k++) {
            int slotIdx = ServerBenchEngine.SLOT_EXP_START + k;
            if (mouseInSlot(slotIdx, mouseX, mouseY) && !this.menu.slots.get(slotIdx).hasItem()) {
                g.setComponentTooltipForNextFrame(this.font,
                        layout.bladeBackplane() ? TIP_EXP_BLADE_NIC : TIP_EXP_PCIE,
                        mouseX, mouseY);
                return;
            }
        }
        for (int r = 0; r < ServerBenchEngine.RAM_SLOT_COUNT; r++) {
            int slotIdx = ServerBenchEngine.SLOT_RAM_START + r;
            if (mouseInSlot(slotIdx, mouseX, mouseY) && !this.menu.slots.get(slotIdx).hasItem()) {
                g.setComponentTooltipForNextFrame(this.font, TIP_RAM_DIMM, mouseX, mouseY);
                return;
            }
        }
        int drivePageStart = drivePage * ServerBenchEngine.DRIVES_PER_PAGE;
        int drivePageEnd = Math.min(ServerBenchEngine.DRIVE_SLOT_COUNT, drivePageStart + ServerBenchEngine.DRIVES_PER_PAGE);
        for (int d = drivePageStart; d < drivePageEnd; d++) {
            int slotIdx = ServerBenchEngine.SLOT_DRIVE_START + d;
            if (mouseInSlot(slotIdx, mouseX, mouseY) && !this.menu.slots.get(slotIdx).hasItem()) {
                g.setComponentTooltipForNextFrame(this.font, TIP_DRIVE_BAY, mouseX, mouseY);
                return;
            }
        }

        // NIC telemetry row hover tooltip showing per-port speed, connector media, and aggregate Gbps
        if (!this.blueprintsOpen && this.nicRowIndex >= 0 && !this.cachedNicTooltip.isEmpty()) {
            Rect rp = this.benchLayout.rightPanelBounds();
            int nicTopY = rp.y() + 15 + this.nicRowIndex * 9;
            if (nicTopY <= rp.y() + 123
                    && mouseX >= rp.x() + 2 && mouseX < rp.right() - 2
                    && mouseY >= nicTopY && mouseY < nicTopY + 9) {
                g.setComponentTooltipForNextFrame(this.font, this.cachedNicTooltip, mouseX, mouseY);
                return;
            }
        }

        // Full validation issues tooltip when hovering status panel
        Rect sp = this.benchLayout.statusPanelBounds();
        if (!this.fullIssueLines.isEmpty() && sp.contains(mouseX, mouseY)) {
            List<Component> tip = new ArrayList<>(this.fullIssueLines.size());
            for (String line : this.fullIssueLines) {
                tip.add(Component.literal(line));
            }
            g.setComponentTooltipForNextFrame(this.font, tip, mouseX, mouseY);
        }
    }

    private boolean mouseInSlot(int slotIndex, int mouseX, int mouseY) {
        Slot slot = this.menu.slots.get(slotIndex);
        int sx = this.leftPos + slot.x - 1;
        int sy = this.topPos + slot.y - 1;
        return mouseX >= sx && mouseX < sx + 18 && mouseY >= sy && mouseY < sy + 18;
    }

    private static String formatIssue(ValidationIssue issue) {
        Object[] localizedArgs = HardwareTooltipFormatter.localizeIssueArguments(
                issue, HardwareTooltipHandler::resolveLocalizedItemName);
        return I18n.get(issue.translationKey(), localizedArgs);
    }

    private static String variantName(byte frontVariant) {
        return switch (frontVariant) {
            case ServerFrontVariant.STORAGE -> "STG";
            case ServerFrontVariant.COMPUTE -> "CMP";
            case ServerFrontVariant.GPU -> "GPU";
            case ServerFrontVariant.SXM -> "SXM";
            case ServerFrontVariant.BLADE -> "BLD";
            default -> "SRV";
        };
    }

    private String clipToWidth(String text, int maxWidth) {
        if (maxWidth <= 0) {
            return "";
        }
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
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

    private record CachedBomRow(String itemName, String countText, int color) {
    }

    private record CachedDrawerItem(Identifier itemId, ItemStack icon, long count, String countLabel) {
    }
}
