package de.mts.beyondstorage.neoforge.client.screen;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.crafting.CompileStatus;
import de.mts.beyondstorage.core.crafting.JobStatus;
import de.mts.beyondstorage.core.crafting.NodeExecutionKind;
import de.mts.beyondstorage.core.crafting.PlanValidity;
import de.mts.beyondstorage.core.rack.CoolingMode;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.hsm.HsmTieringEngine;
import de.mts.beyondstorage.core.storage.hsm.StorageLayerRole;
import de.mts.beyondstorage.core.storage.hsm.TieringPolicy;
import de.mts.beyondstorage.neoforge.client.locator.ServerLocatorBeaconManager;
import de.mts.beyondstorage.neoforge.client.network.ClientPayloadHandlers;
import de.mts.beyondstorage.neoforge.client.screen.desktop.BeyondOsControlPlaneBinder;
import de.mts.beyondstorage.neoforge.client.screen.desktop.NetworkDesktopAppView;
import de.mts.beyondstorage.neoforge.client.screen.desktop.RoutingDesktopAppView;
import de.mts.beyondstorage.neoforge.client.screen.desktop.TelemetryDesktopAppView;
import de.mts.beyondstorage.neoforge.client.screen.desktop.VolumesDesktopAppView;
import de.mts.beyondstorage.neoforge.client.screen.desktop.WirelessDesktopAppView;
import de.mts.beyondstorage.neoforge.client.ui.FlatButton;
import de.mts.beyondstorage.neoforge.client.ui.SharpPanel;
import de.mts.beyondstorage.neoforge.client.ui.StatusBadge;
import de.mts.beyondstorage.neoforge.client.ui.TelemetryBar;
import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.client.ui.desktop.AppWindowFrame;
import de.mts.beyondstorage.neoforge.client.ui.desktop.BeyondDesktopTokens;
import de.mts.beyondstorage.neoforge.client.ui.desktop.DesktopAppId;
import de.mts.beyondstorage.neoforge.client.ui.desktop.DesktopViewportLayout;
import de.mts.beyondstorage.neoforge.menu.TerminalAccessSource;
import de.mts.beyondstorage.neoforge.menu.TerminalMenu;
import de.mts.beyondstorage.neoforge.network.controlplane.ControlPlaneActionPayload;
import de.mts.beyondstorage.neoforge.network.controlplane.ControlPlaneDeltaPayload;
import de.mts.beyondstorage.neoforge.network.controlplane.RouteTraceResultPayload;
import de.mts.beyondstorage.neoforge.network.terminal.BulkAssignStorageTierPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalActionPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalComputeDeltaPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalHeaderSnapshot;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalHsmActionPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalPlanPreviewPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalRecipesDeltaPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageDeltaPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalTopologyDeltaPayload;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Unified 5-tab industrial control screen for {@code terminal}, 1U {@code rack_terminal} KVM console,
 * and wireless {@code network_tablet}, including the Crafting Request Modal overlay, HP iLO Locator
 * Beacon row triggers, and the 3-Layer HSM Storage-Tree tab.
 *
 * <p>All telemetry strings, clipped names, and hover tooltips are pre-formatted strictly when delta
 * payloads arrive or user filters change — zero per-frame formatting or Component allocations.
 */
public final class TerminalScreen extends AbstractContainerScreen<TerminalMenu> {
    private static final int RAM_COLOR_ACTIVE = UiTokens.ACCENT_CYAN;
    private static final int RAM_COLOR_PINNED = 0xFF3B82F6;
    private static final int RAM_COLOR_KERNEL = UiTokens.STATUS_AMBER;

    private static final int TAB_Y = 22;
    private static final int TAB_H = 14;
    private static final int[] TAB_X = {6, 76, 158, 228, 304};
    private static final int[] TAB_W = {68, 80, 68, 74, 74};

    private static final int INNER_X = 6;
    private static final int INNER_W = 372;

    // Tab 0 (STORAGE) 3-column geometry (y = 39..234, h = 195)
    // Left column (x = 6..92, w = 86)
    private static final int STG_STATS_X = 6;
    private static final int STG_STATS_W = 86;
    private static final int STG_STATS_Y = 39;
    private static final int STG_STATS_H = 122;
    private static final int STG_JOBS_Y = 164;
    private static final int STG_JOBS_H = 70;
    private static final int MINI_JOB_ROW_H = 10;

    // Center column (x = 96..282, w = 186)
    private static final int STG_CENTER_X = 96;
    private static final int STG_CENTER_W = 186;
    private static final int STG_PANEL_Y = 39;
    private static final int STG_PANEL_H = 112;
    private static final int GRID_X = 106;
    private static final int GRID_Y = 57;
    private static final int GRID_COLS = 9;
    private static final int GRID_ROWS = 5;
    private static final int CELL_SIZE = 18;
    private static final int GRID_SCROLL_X = 271;
    private static final int INV_PANEL_Y = 153;
    private static final int INV_PANEL_H = 81;

    // Right column (x = 286..378, w = 92)
    private static final int CRAFT_PANEL_X = 286;
    private static final int CRAFT_PANEL_W = 92;
    private static final int CRAFT_PANEL_Y = 39;
    private static final int CRAFT_PANEL_H = 195;
    private static final int CRAFT_CLEAR_BTN_X = 346;
    private static final int CRAFT_REFILL_BTN_X = 360;
    private static final int CRAFT_BTN_Y = 43;
    private static final int CRAFT_BTN_SIZE = 12;

    // Tab 1 (COMPUTE & JOBS) geometry (w = 372, y = 39..234)
    private static final int CPU_CARD_X = 6;
    private static final int RAM_CARD_X = 131;
    private static final int GPU_CARD_X = 256;
    private static final int CARD_W = 121;
    private static final int GPU_CARD_W = 122;
    private static final int COMP_CARD_Y = 39;
    private static final int COMP_CARD_H = 44;
    private static final int RAM_BAR_X = RAM_CARD_X + 5;
    private static final int RAM_BAR_Y = COMP_CARD_Y + 23;
    private static final int RAM_BAR_W = CARD_W - 10;
    private static final int RAM_BAR_H = 8;
    private static final int JOBS_PANEL_Y = 86;
    private static final int JOBS_PANEL_H = 54;
    private static final int JOBS_ROW_H = 13;
    private static final int JOBS_VISIBLE = 3;
    private static final int RECENT_PANEL_Y = 142;
    private static final int RECENT_PANEL_H = 44;
    private static final int RECENT_ROW_H = 13;
    private static final int RECENT_VISIBLE = 2;
    private static final int PINS_PANEL_Y = 188;
    private static final int PINS_PANEL_H = 46;
    private static final int PINS_ROW_H = 13;
    private static final int PINS_VISIBLE = 2;
    private static final int JOBS_BTN_CANCEL_X = 334;
    private static final int PINS_BTN_START_X = 294;
    private static final int PINS_BTN_UNPIN_X = 334;

    // Tab 2 (TOPOLOGY) geometry (w = 372, y = 39..234)
    private static final int TOPO_CARD_Y = 39;
    private static final int TOPO_CARD_H = 48;
    private static final int TOPO_PORT_X = 6;
    private static final int TOPO_PORT_W = 128;
    private static final int TOPO_BW_X = 138;
    private static final int TOPO_BW_W = 114;
    private static final int TOPO_PWR_X = 256;
    private static final int TOPO_PWR_W = 122;
    private static final int RACKS_PANEL_X = 6;
    private static final int RACKS_PANEL_W = 216;
    private static final int TOPO_LIST_Y = 90;
    private static final int TOPO_LIST_H = 144;
    private static final int TOPO_LIST_ROWS_Y = TOPO_LIST_Y + 17;
    private static final int RACK_ROW_H = 21;
    private static final int RACKS_VISIBLE = 6;
    private static final int SERVER_ROW_H = 21;
    private static final int SERVERS_VISIBLE = 6;
    private static final int SUBNETS_PANEL_X = 226;
    private static final int SUBNETS_PANEL_W = 152;
    private static final int SUBNET_ROW_H = 25;
    private static final int SUBNETS_VISIBLE = 5;

    private static final int TOPO_MODE_RACKS = 0;
    private static final int TOPO_MODE_SERVERS = 1;

    // Tab 3 (RECIPES & KERNELS) geometry (w = 372, y = 39..234)
    private static final int REC_BAR_Y = 39;
    private static final int REC_BAR_H = 16;
    private static final int REC_TABLE_Y = 58;
    private static final int REC_TABLE_H = 176;
    private static final int REC_HEADER_H = 13;
    private static final int REC_ROW_H = 16;
    private static final int REC_VISIBLE = 10;

    // Crafting Modal geometry (centered inside 384×240)
    private static final int MODAL_W = 290;
    private static final int MODAL_H = 204;
    private static final int MAT_ROW_H = 13;
    private static final int MAT_VISIBLE = 6;

    // Filters
    private static final int FILTER_ALL = 0;
    private static final int FILTER_ITEMS = 1;
    private static final int FILTER_FLUIDS = 2;

    private static final int SORT_AMOUNT = 0;
    private static final int SORT_NAME = 1;
    private static final int SORT_TYPE = 2;

    private static final int VIEW_ALL = TerminalSearchFilter.VIEW_ALL;
    private static final int VIEW_STOCK = TerminalSearchFilter.VIEW_STOCK_ONLY;
    private static final int VIEW_CRAFTABLE = TerminalSearchFilter.VIEW_CRAFTABLE;

    private static final int REC_FILTER_ALL = 0;
    private static final int REC_FILTER_SYSTEMIC = 1;
    private static final int REC_FILTER_VIRTUAL = 2;
    private static final int REC_FILTER_EXTERNAL = 3;

    // State
    private TerminalHeaderSnapshot header = TerminalHeaderSnapshot.OFFLINE;
    private @Nullable TerminalStorageDeltaPayload storageDelta;
    private @Nullable TerminalComputeDeltaPayload computeDelta;
    private @Nullable TerminalTopologyDeltaPayload topologyDelta;
    private @Nullable TerminalRecipesDeltaPayload recipesDelta;
    private @Nullable TerminalPlanPreviewPayload planPreview;

    // Tab 0 cache
    private int storageFilterKind = FILTER_ALL;
    private int storageSort = SORT_AMOUNT;
    private int storageView = VIEW_STOCK;
    private String storageSearchText = "";
    private TerminalSearchFilter.CompiledQuery storageCompiledQuery = TerminalSearchFilter.compile("");
    private final List<CachedStorageItem> allStorageItems = new ArrayList<>();
    private final List<CachedStorageItem> filteredStorageItems = new ArrayList<>();
    private final List<CachedMiniJob> cachedMiniJobs = new ArrayList<>();
    private int storageScrollRow;
    private String itemBarLabel = "0/0";
    private String itemBarPct = "0%";
    private double itemBarRatio;
    private int itemBarColor = UiTokens.ACCENT_CYAN;
    private String fluidBarLabel = "0m/0m";
    private String fluidBarPct = "0%";
    private double fluidBarRatio;
    private int fluidBarColor = UiTokens.STATUS_EMERALD;
    private String stgSwitchBwVal = "0/0";
    private double stgSwitchBwRatio;
    private String stgInBwLine = "IN: 0/t (0/s)";
    private String stgOutBwLine = "OUT: 0/t (0/s)";
    private String stgDriveBwVal = "0/0";
    private double stgDriveBwRatio;

    // Tab 1 cache
    private String cpuTotalLabel = "0 / 0";
    private String cpuHcLine = "HC: 0/0 (0t)";
    private String cpuMcLine = "MC: 0/0 (0t)";
    private double cpuBarRatio;
    private String ramTotalLabel = "0 MB / 0 MB";
    private String ramLegendLine = "";
    private double ramActiveRatio;
    private double ramPinnedRatio;
    private double ramKernelRatio;
    private boolean ramOvercommitted;
    private List<Component> ramTooltip = List.of();
    private String gpuQueueLabel = "Q: 0";
    private String gpuBatchLabel = "×1";
    private String gpuGcuLabel = "0 GCU/s";
    private String gpuNodesLabel = "Max: 0";
    private final List<CachedActiveJob> cachedActiveJobs = new ArrayList<>();
    private final List<CachedCompletedJob> cachedCompletedJobs = new ArrayList<>();
    private final List<CachedPinnedPlan> cachedPinnedPlans = new ArrayList<>();
    private int jobsScroll;
    private int recentJobsScroll;
    private int pinsScroll;

    // Tab 2 cache
    private int topoDiagMode = TOPO_MODE_RACKS;
    private String topoPortsVal = "0 / 0";
    private int topoPortsColor = UiTokens.STATUS_EMERALD;
    private String topoPortsLine1 = "";
    private String topoPortsLine2 = "";
    private String topoBwTotalLine = "0 / 0 BW/t";
    private double topoBwRatio;
    private String topoBwInOutLine = "IN: 0 · OUT: 0";
    private String topoDriveBwLine = "DRV: 0 / 0 BW/t";
    private String topoFeStatus = "UNPOWERED";
    private int topoFeColor = UiTokens.STATUS_CRIMSON;
    private String topoFeDemand = "0 FE/t";
    private String topoUpsLabel = "0 / 0 FE";
    private String topoAutonomyLabel = "0s";
    private final List<CachedRackHealth> cachedRacks = new ArrayList<>();
    private final List<CachedServerUtil> cachedServers = new ArrayList<>();
    private final List<CachedSubnet> cachedSubnets = new ArrayList<>();
    private int racksScroll;
    private int serversScroll;
    private int subnetsScroll;

    // Tab 3 cache
    private int recipeFilterKind = REC_FILTER_ALL;
    private String recipeSearchText = "";
    private TerminalSearchFilter.CompiledQuery recipeCompiledQuery = TerminalSearchFilter.compile("");
    private final List<CachedRecipeRow> allRecipes = new ArrayList<>();
    private final List<CachedRecipeRow> filteredRecipes = new ArrayList<>();
    private int recipesScroll;
    private String recipeCountLabel = "0";

    // Header cache
    private String headerTitle = "TERMINAL";
    private String headerNetText = " #OFFLINE";
    private int headerNetColor = UiTokens.STATUS_CRIMSON;
    private String apSignalText = "";
    private int apSignalColor = UiTokens.STATUS_EMERALD;
    private final List<CachedBadge> headerBadges = new ArrayList<>();

    // Static localized labels (cached in init)
    private String lblItems = "ITEMS";
    private String lblFluids = "FLUIDS";
    private String lblSwitchBw = "SWITCH BW";
    private String lblDriveBw = "DRIVE BW";
    private String lblInPrefix = "IN";
    private String lblOutPrefix = "OUT";
    private String lblStorageBw = "STORAGE & BW";
    private String lblMiniJobs = "JOBS";
    private String lblCrafting = "CRAFTING";
    private String lblRefillOn = "REFILL: ON";
    private String lblRefillOff = "REFILL: OFF";
    private String lblCraftHintBatch = "Shift: ×64";
    private String lblCraftHintClear = "[C] Clear";
    private String lblCraftHintRefill = "[R] Refill";
    private String lblCpuPool = "CPU POOL";
    private String lblRamPool = "RAM POOL";
    private String lblGpuPool = "GPU POOL";
    private String lblActiveJobs = "ACTIVE JOBS";
    private String lblRecentJobsHeader = "RECENT JOBS";
    private String lblNoJobs = "No active jobs";
    private String lblNoRecentJobs = "No recent jobs";
    private String lblNoJobsMini = "No active jobs";
    private String lblJobDoneBadge = "DONE";
    private String lblJobCancelBadge = "CANCEL";
    private String lblPinnedPlans = "PINNED RAM PLANS";
    private String lblNoPins = "No pinned plans";
    private String lblBtnCancel = "CANCEL";
    private String lblBtnStart = "START";
    private String lblBtnUnpin = "UNPIN";
    private String lblPorts = "PORTS";
    private String lblSwitchPool = "SWITCH POOL";
    private String lblPowerUps = "POWER & UPS";
    private String lblRacksBtn = "RACKS";
    private String lblServersBtn = "SERVERS";
    private String lblClearBeaconBtn = "CLEAR BEACON";
    private String lblLocBadge = "LOC";
    private String lblNoServers = "No mounted servers";
    private String lblSubnets = "SUBNETS";
    private String lblNoSubnets = "No subnet links";
    private String lblColOutput = "OUTPUT";
    private String lblColMode = "MODE";
    private String lblColCpu = "CPU";
    private String lblColFe = "FE";
    private String lblColSource = "SOURCE";
    private String lblModalTitle = "CRAFT REQUEST";
    private String lblModalPin = "Pin plan in RAM";
    private String lblModalPinPlan = "PIN PLAN";
    private String lblModalStart = "START JOB";
    private String lblModalCancel = "CANCEL";
    private String lblModalPlan = "PLAN";
    private String lblModalPinnedFast = "PINNED · 0 ms";
    private String lblModalReady = "READY";
    private String lblModalFailed = "BLOCKED";
    private String lblModalNoMat = "No raw materials";

    // Tab 0 icon toolbar & crafting button cached tooltips
    private List<Component> stgTypeTooltip = List.of();
    private List<Component> stgSortTooltip = List.of();
    private List<Component> stgViewTooltip = List.of();
    private List<Component> craftClearTooltip = List.of();
    private List<Component> craftRefillOnTooltip = List.of();
    private List<Component> craftRefillOffTooltip = List.of();

    // Crafting Modal state
    private boolean modalOpen;
    private long modalTargetKey;
    private Identifier modalTargetId = Identifier.withDefaultNamespace("air");
    private byte modalTargetKind = ResourceKind.ITEM;
    private String modalTargetName = "";
    private ItemStack modalTargetIcon = ItemStack.EMPTY;
    private long modalAmount = 1L;
    private boolean modalPinInRam;
    private int modalDebounceTicks = -1;
    private boolean modalSuppressAmountResponder;
    private int modalMatScroll;
    private String modalStatusText = "";
    private int modalStatusColor = UiTokens.ACCENT_CYAN;
    private String modalSummaryLine = "";
    private String modalErrorReason = "";
    private String modalPinHint = "";
    private int modalPinHintColor = UiTokens.TEXT_SECONDARY;
    private boolean modalCanStart;
    private boolean modalCanPin;
    private final List<CachedMaterialLine> modalMaterials = new ArrayList<>();

    // Widgets
    private final FlatButton[] tabButtons = new FlatButton[TerminalMenu.TAB_COUNT];
    private @Nullable EditBox storageSearchBox;
    private @Nullable FlatButton stgTypeBtn;
    private @Nullable FlatButton stgSortBtn;
    private @Nullable FlatButton stgViewBtn;
    private @Nullable FlatButton craftClearBtn;
    private @Nullable FlatButton craftRefillBtn;
    private @Nullable FlatButton topoRacksModeBtn;
    private @Nullable FlatButton topoServersModeBtn;
    private @Nullable FlatButton topoClearBeaconBtn;
    private @Nullable EditBox recipeSearchBox;
    private @Nullable FlatButton recipeFilterBtn;
    // Modal EditBox & FlatButton kept outside Screen widget list so they render strictly on top of modal stratum.
    private @Nullable EditBox modalAmountBox;
    private @Nullable FlatButton modalPinPlanBtn;

    // Tab 5 (TrueNAS STORAGE POOL & BULK MANAGER) geometry (x = 6..378, y = 39..234, 372x195)
    private static final int HSM_TOP_Y = 39;
    private static final int HSM_TOP_H = 24;
    private static final int HSM_BODY_Y = 65;
    private static final int HSM_BODY_H = 169;
    private static final int HSM_TREE_X = 6;
    private static final int HSM_TREE_W = 224;
    private static final int HSM_INSP_X = 233;
    private static final int HSM_INSP_W = 145;
    private static final int HSM_LIST_Y_OFF = 32;
    private static final int HSM_ROW_H = 13;
    private static final int HSM_TREE_VISIBLE = 10;
    private static final int HSM_POL_VISIBLE = 7;

    private static final int HSM_INSP_NODE = 0;
    private static final int HSM_INSP_WATERMARKS = 1;
    private static final int HSM_INSP_POLICIES = 2;

    private @Nullable TerminalStorageTreeDeltaPayload hsmDelta;
    private int hsmSelectedVolumeId;
    private int hsmTargetMoveVolumeId;
    private long hsmSelectedServerId;
    private long hsmSelectionAnchorId;
    private final java.util.Set<Long> hsmSelectedServerIds = new java.util.LinkedHashSet<>();
    private final boolean[] hsmTierCollapsed = new boolean[3];
    private String hsmSearchText = "";
    private de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.SortMode hsmSortMode =
            de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.SortMode.NAME;
    private boolean hsmSortAsc = true;
    private int hsmInspectorMode = HSM_INSP_NODE;
    private int hsmTreeScroll;
    private int hsmPolicyScroll;
    private String hsmPolicyInputText = "";
    private byte hsmPolicySelectedCode = TieringPolicy.PIN_TO_HOT.code();

    private final List<CachedHsmTreeRow> hsmTreeRows = new ArrayList<>();
    private final List<TerminalStorageTreeDeltaPayload.ServerNodeView> hsmOrderedVisibleServers = new ArrayList<>();
    private final List<CachedHsmPolicyRow> hsmPolicyRows = new ArrayList<>();
    private String hsmHeaderVolLabel = "Main-Fabric";
    private String hsmHeaderBadgeText = "IDLE";
    private int hsmHeaderBadgeColor = UiTokens.STATUS_EMERALD;
    private String hsmHeaderMetricsLine = "HIT 0%  T0:0% T1:0% T2:0%";
    private String hsmHeaderRatesLine = "DST 0/s  PRM 0/s  BYP 0/s";
    private String hsmSelectedServerLine = "Select server node(s)";
    private String hsmSelectedDetailLine1 = "";
    private String hsmSelectedDetailLine2 = "";
    private String hsmSelectedDetailLine3 = "";
    private String hsmSelectedServerVolBtn = "V0: Main-Fabric";
    private String hsmT0HighText = "80%";
    private String hsmT0LowText = "60%";
    private String hsmT1HighText = "85%";
    private String hsmT1LowText = "65%";
    private String hsmPromoHeatText = "1024";
    private byte hsmSelectedServerRole = StorageLayerRole.UNASSIGNED_CODE;
    private boolean hsmSelectedServerManual;
    private String hsmLblEmptyTree = "No matching server nodes";
    private String hsmLblEmptyPol = "No tiering policies";
    private String hsmLblNodeBtn = "NODES";
    private String hsmLblWmBtn = "WMARK";
    private String hsmLblPolBtn = "POLICY";
    private String hsmLblPin = "PIN HOT";
    private String hsmLblCold = "COLD";
    private String hsmLblAdd = "+ADD";
    private String hsmLblRoleHdr = "SET ROLE";
    private String hsmLblWmHdr = "WATERMARKS";
    private String hsmLblT0H = "T0 HI";
    private String hsmLblT0L = "T0 LO";
    private String hsmLblT1H = "T1 HI";
    private String hsmLblT1L = "T1 LO";
    private String hsmLblPromo = "PROMO";

    private @Nullable FlatButton hsmAddVolBtn;
    private @Nullable FlatButton hsmDelVolBtn;
    private @Nullable FlatButton hsmInspNodeBtn;
    private @Nullable FlatButton hsmInspWmBtn;
    private @Nullable FlatButton hsmInspPolBtn;
    private @Nullable EditBox hsmSearchBox;
    private @Nullable FlatButton hsmSortModeBtn;
    private @Nullable FlatButton hsmSortDirBtn;
    private @Nullable EditBox hsmPolicyInputBox;
    private @Nullable FlatButton hsmPolicyModeBtn;
    private @Nullable FlatButton hsmPolicyAddBtn;

    // BeyondOS Desktop Shell state (Wave 4B)
    private static volatile @Nullable DesktopAppId requestedInitialApp;

    private final AppWindowFrame desktopFrame = new AppWindowFrame();
    private DesktopViewportLayout viewportLayout = DesktopViewportLayout.compute(480, 270, false);
    private DesktopAppId activeApp = DesktopAppId.STORAGE;
    private boolean initialAppConsumed;

    private final VolumesDesktopAppView volumesView = new VolumesDesktopAppView();
    private final NetworkDesktopAppView networkView = new NetworkDesktopAppView();
    private final RoutingDesktopAppView routingView = new RoutingDesktopAppView();
    private final WirelessDesktopAppView wirelessView = new WirelessDesktopAppView();
    private final TelemetryDesktopAppView telemetryView = new TelemetryDesktopAppView();

    private @Nullable ControlPlaneDeltaPayload controlPlaneDelta;
    private @Nullable RouteTraceResultPayload lastRouteTrace;
    private String pendingWirelessPasscode = "";

    /**
     * Requests the next opened {@link TerminalScreen} to focus the specified BeyondOS desktop app
     * (consumed once on the next {@link #init()} call; defaults to {@link DesktopAppId#STORAGE}).
     */
    public static void requestInitialApp(@Nullable DesktopAppId app) {
        requestedInitialApp = app;
    }

    public DesktopAppId getActiveApp() {
        return this.activeApp;
    }

    public TerminalScreen(TerminalMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title, TerminalMenu.IMAGE_WIDTH, TerminalMenu.IMAGE_HEIGHT);
    }

    @Override
    protected void init() {
        super.init();
        cacheStaticLabels();

        if (!this.initialAppConsumed) {
            this.initialAppConsumed = true;
            DesktopAppId requested = requestedInitialApp;
            requestedInitialApp = null;
            if (requested != null) {
                this.activeApp = requested;
            } else if (this.menu.getAccessSource().isWirelessTerminal()) {
                this.activeApp = DesktopAppId.WIRELESS;
            }
        }

        // Compute responsive BeyondOS desktop viewport (zero Vanilla stone chrome).
        this.viewportLayout = DesktopViewportLayout.compute(this.width, this.height, false);
        this.desktopFrame.setAppTitle(I18n.exists("beyondstorage.ui.beyondos.title")
                ? I18n.get("beyondstorage.ui.beyondos.title") : "BeyondOS");
        this.desktopFrame.setLayout(this.viewportLayout);
        this.desktopFrame.setActiveApp(this.activeApp);

        // CRITICAL SLOT INVARIANT: Keep TerminalMenu slot coordinates (INV_LEFT_X/Y, CRAFT_GRID_X/Y)
        // aligned 1:1 with the rendered STORAGE panels inside viewportLayout.content().
        DesktopViewportLayout.Rect content = this.viewportLayout.content();
        int storagePanelOriginX = content.x() + (content.w() - INNER_W) / 2 - INNER_X;
        int storagePanelOriginY = content.y() + (content.h() - 195) / 2 - 39;
        this.leftPos = storagePanelOriginX;
        this.topPos = storagePanelOriginY;

        // Initialize BeyondOS desktop app views inside content rect.
        DesktopViewportLayout.Rect appBounds = content.inset(3);
        this.volumesView.init(this.font);
        this.volumesView.setBounds(appBounds);
        this.volumesView.setListener(createVolumesListener());

        this.networkView.init(this.font);
        this.networkView.setBounds(appBounds);
        this.networkView.setListener(createNetworkListener());

        this.routingView.init(this.font);
        this.routingView.setBounds(appBounds);
        this.routingView.setListener(createRoutingListener());

        this.wirelessView.initWidgets(this.font);
        this.wirelessView.setBounds(appBounds);
        this.wirelessView.setListener(createWirelessListener());

        this.telemetryView.setBounds(appBounds);
        this.telemetryView.setListener(new TelemetryDesktopAppView.Listener() {
            @Override
            public void onRefreshRequested() {
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.requestDelta());
                ClientPacketDistributor.sendToServer(TerminalActionPayload.switchTab(TerminalMenu.TAB_TOPOLOGY));
            }
        });

        int x = this.leftPos;
        int y = this.topPos;

        String tabRecipesRaw = I18n.exists("beyondstorage.ui.terminal.tab_recipes")
                ? I18n.get("beyondstorage.ui.terminal.tab_recipes")
                : "4 RECIPES";
        String tabRecipesLabel = tabRecipesRaw.startsWith("4 ") ? tabRecipesRaw : ("4 " + tabRecipesRaw);
        String tabTreeRaw = I18n.exists("beyondstorage.ui.terminal.tab_storage_tree")
                ? I18n.get("beyondstorage.ui.terminal.tab_storage_tree")
                : "5 TREE";
        String tabTreeLabel = tabTreeRaw.startsWith("5 ") ? tabTreeRaw : ("5 " + tabTreeRaw);
        String[] tabLabels = {
                "1 " + I18n.get("beyondstorage.ui.terminal.tab_storage"),
                "2 " + I18n.get("beyondstorage.ui.terminal.tab_compute"),
                "3 " + I18n.get("beyondstorage.ui.terminal.tab_topology"),
                tabRecipesLabel,
                tabTreeLabel
        };
        for (int i = 0; i < TerminalMenu.TAB_COUNT; i++) {
            final int tabIdx = i;
            this.tabButtons[i] = addRenderableWidget(new FlatButton(
                    x + TAB_X[i], y + TAB_Y, TAB_W[i], TAB_H,
                    Component.literal(clipToWidth(tabLabels[i], TAB_W[i] - 4)),
                    () -> selectTab(tabIdx)
            ));
        }

        // Tab 0 center toolbar (search box + 3 crisp 16×12 icon buttons inside x = 96..282)
        this.storageSearchBox = addRenderableWidget(new EditBox(
                this.font, x + STG_CENTER_X + 4, y + STG_PANEL_Y + 3, 120, 12,
                Component.translatable("beyondstorage.ui.terminal.search_hint")
        ));
        this.storageSearchBox.setMaxLength(64);
        this.storageSearchBox.setBordered(true);
        this.storageSearchBox.setTextColor(UiTokens.TEXT_PRIMARY);
        this.storageSearchBox.setHint(Component.literal(I18n.get("beyondstorage.ui.terminal.search_hint"))
                .withColor(UiTokens.TEXT_SECONDARY));
        this.storageSearchBox.setValue(this.storageSearchText);
        this.storageSearchBox.setResponder(text -> {
            this.storageSearchText = text;
            this.storageCompiledQuery = TerminalSearchFilter.compile(text);
            this.storageScrollRow = 0;
            applyStorageFilterAndSort();
        });

        this.stgTypeBtn = addRenderableWidget(new FlatButton(
                x + STG_CENTER_X + 127, y + STG_PANEL_Y + 3, 16, 12,
                Component.empty(),
                () -> {
                    this.storageFilterKind = (this.storageFilterKind + 1) % 3;
                    this.storageScrollRow = 0;
                    refreshStorageToolbarTooltips();
                    applyStorageFilterAndSort();
                }
        ));
        this.stgSortBtn = addRenderableWidget(new FlatButton(
                x + STG_CENTER_X + 145, y + STG_PANEL_Y + 3, 16, 12,
                Component.empty(),
                () -> {
                    this.storageSort = (this.storageSort + 1) % 3;
                    refreshStorageToolbarTooltips();
                    applyStorageFilterAndSort();
                }
        ));
        this.stgViewBtn = addRenderableWidget(new FlatButton(
                x + STG_CENTER_X + 163, y + STG_PANEL_Y + 3, 16, 12,
                Component.empty(),
                () -> {
                    this.storageView = (this.storageView + 1) % 3;
                    this.storageScrollRow = 0;
                    refreshStorageToolbarTooltips();
                    applyStorageFilterAndSort();
                }
        ));

        // Tab 0 right column crafting header buttons: [C] Clear to Storage, [R] Auto-Refill toggle
        this.craftClearBtn = addRenderableWidget(new FlatButton(
                x + CRAFT_CLEAR_BTN_X, y + CRAFT_BTN_Y, CRAFT_BTN_SIZE, CRAFT_BTN_SIZE,
                Component.literal("C"),
                () -> ClientPacketDistributor.sendToServer(TerminalActionPayload.clearCraftingGrid())
        ));
        this.craftRefillBtn = addRenderableWidget(new FlatButton(
                x + CRAFT_REFILL_BTN_X, y + CRAFT_BTN_Y, CRAFT_BTN_SIZE, CRAFT_BTN_SIZE,
                Component.literal("R"),
                () -> ClientPacketDistributor.sendToServer(
                        TerminalActionPayload.toggleCraftRefill(!this.menu.isAutoRefillEnabled()))
        ));
        this.craftRefillBtn.setAccentColor(UiTokens.ACCENT_CYAN);
        refreshStorageToolbarTooltips();

        // Tab 2 (TOPOLOGY) diagnostic mode & locator beacon controls inside RACKS/SERVERS header
        int rpx = x + RACKS_PANEL_X;
        int rpy = y + TOPO_LIST_Y;
        this.topoRacksModeBtn = addRenderableWidget(new FlatButton(
                rpx + 4, rpy + 2, 54, 12,
                Component.literal(clipToWidth(this.lblRacksBtn, 50)),
                () -> {
                    this.topoDiagMode = TOPO_MODE_RACKS;
                    refreshWidgetVisibility();
                }
        ));
        this.topoServersModeBtn = addRenderableWidget(new FlatButton(
                rpx + 60, rpy + 2, 60, 12,
                Component.literal(clipToWidth(this.lblServersBtn, 56)),
                () -> {
                    this.topoDiagMode = TOPO_MODE_SERVERS;
                    refreshWidgetVisibility();
                }
        ));
        this.topoClearBeaconBtn = addRenderableWidget(new FlatButton(
                rpx + 124, rpy + 2, 88, 12,
                Component.literal(clipToWidth(this.lblClearBeaconBtn, 82)),
                () -> {
                    ServerLocatorBeaconManager.getInstance().clear();
                    refreshWidgetVisibility();
                }
        ));
        this.topoClearBeaconBtn.setAccentColor(UiTokens.ACCENT_CYAN);

        // Tab 3 toolbar
        this.recipeSearchBox = addRenderableWidget(new EditBox(
                this.font, x + 9, y + REC_BAR_Y + 2, 180, 12,
                Component.translatable("beyondstorage.ui.terminal.recipes_search_hint")
        ));
        this.recipeSearchBox.setMaxLength(64);
        this.recipeSearchBox.setBordered(true);
        this.recipeSearchBox.setTextColor(UiTokens.TEXT_PRIMARY);
        this.recipeSearchBox.setHint(Component.literal(I18n.get("beyondstorage.ui.terminal.recipes_search_hint"))
                .withColor(UiTokens.TEXT_SECONDARY));
        this.recipeSearchBox.setValue(this.recipeSearchText);
        this.recipeSearchBox.setResponder(text -> {
            this.recipeSearchText = text;
            this.recipeCompiledQuery = TerminalSearchFilter.compile(text);
            this.recipesScroll = 0;
            applyRecipeFilter();
        });

        this.recipeFilterBtn = addRenderableWidget(new FlatButton(
                x + 193, y + REC_BAR_Y + 2, 78, 12,
                Component.literal(recipeFilterLabel()),
                () -> {
                    this.recipeFilterKind = (this.recipeFilterKind + 1) % 4;
                    this.recipesScroll = 0;
                    if (this.recipeFilterBtn != null) {
                        this.recipeFilterBtn.setMessage(Component.literal(recipeFilterLabel()));
                    }
                    applyRecipeFilter();
                }
        ));

        // Modal numeric input & [PIN PLAN] button (rendered strictly inside modal stratum).
        int mx = modalX();
        int my = modalY();
        this.modalAmountBox = new EditBox(
                this.font, mx + 6, my + 22, 62, 12,
                Component.literal("Amount")
        ) {
            @Override
            public void insertText(String textToWrite) {
                String digits = filterDigits(textToWrite);
                if (!digits.isEmpty()) {
                    super.insertText(digits);
                }
            }
        };
        this.modalAmountBox.setMaxLength(10);
        this.modalAmountBox.setBordered(true);
        this.modalAmountBox.setTextColor(UiTokens.TEXT_PRIMARY);
        this.modalAmountBox.setValue(Long.toString(this.modalAmount));
        this.modalAmountBox.setVisible(this.modalOpen);
        this.modalAmountBox.active = this.modalOpen;
        this.modalAmountBox.setEditable(this.modalOpen);
        this.modalAmountBox.setResponder(raw -> {
            if (this.modalSuppressAmountResponder) {
                return;
            }
            long parsed = parsePositiveLong(filterDigits(raw), 1L);
            if (parsed != this.modalAmount) {
                this.modalAmount = parsed;
                this.modalDebounceTicks = 5;
            }
        });
        this.modalPinPlanBtn = new FlatButton(
                mx + MODAL_W - 192, my + 182, 54, 14,
                Component.literal(this.lblModalPinPlan),
                this::onPinPlanOnlyClicked
        );
        this.modalPinPlanBtn.setAccentColor(RAM_COLOR_PINNED);
        this.modalPinPlanBtn.visible = this.modalOpen;
        this.modalPinPlanBtn.active = false;

        // Tab 5 (TrueNAS STORAGE POOL & BULK MANAGER) controls
        this.hsmAddVolBtn = addRenderableWidget(new FlatButton(
                x + INNER_X + INNER_W - 60, y + HSM_TOP_Y + 2, 28, 10,
                Component.literal("+VOL"),
                () -> {
                    int nextNum = (this.hsmDelta != null ? this.hsmDelta.volumes().size() : 1);
                    ClientPacketDistributor.sendToServer(TerminalHsmActionPayload.createVolume("Volume-" + nextNum));
                }
        ));
        this.hsmAddVolBtn.setAccentColor(UiTokens.ACCENT_CYAN);
        this.hsmDelVolBtn = addRenderableWidget(new FlatButton(
                x + INNER_X + INNER_W - 30, y + HSM_TOP_Y + 2, 26, 10,
                Component.literal("-VOL"),
                () -> {
                    if (this.hsmSelectedVolumeId > 0) {
                        ClientPacketDistributor.sendToServer(
                                TerminalHsmActionPayload.deleteVolume(this.hsmSelectedVolumeId));
                        this.hsmSelectedVolumeId = 0;
                    }
                }
        ));
        this.hsmSearchBox = addRenderableWidget(new EditBox(
                this.font, x + HSM_TREE_X + 3, y + HSM_BODY_Y + 3, 132, 12,
                Component.literal("Search servers")
        ));
        this.hsmSearchBox.setMaxLength(48);
        this.hsmSearchBox.setBordered(true);
        this.hsmSearchBox.setTextColor(UiTokens.TEXT_PRIMARY);
        this.hsmSearchBox.setHint(Component.literal("name, id, media...").withColor(UiTokens.TEXT_SECONDARY));
        this.hsmSearchBox.setValue(this.hsmSearchText);
        this.hsmSearchBox.setResponder(text -> {
            this.hsmSearchText = text;
            this.hsmTreeScroll = 0;
            rebuildHsmCache();
        });
        this.hsmSortModeBtn = addRenderableWidget(new FlatButton(
                x + HSM_TREE_X + 137, y + HSM_BODY_Y + 3, 68, 12,
                Component.literal("SORT:" + this.hsmSortMode.label()),
                () -> {
                    this.hsmSortMode = this.hsmSortMode.next();
                    if (this.hsmSortModeBtn != null) {
                        this.hsmSortModeBtn.setMessage(Component.literal("SORT:" + this.hsmSortMode.label()));
                    }
                    this.hsmTreeScroll = 0;
                    rebuildHsmCache();
                }
        ));
        this.hsmSortDirBtn = addRenderableWidget(new FlatButton(
                x + HSM_TREE_X + 207, y + HSM_BODY_Y + 3, 14, 12,
                Component.literal(this.hsmSortAsc ? "^" : "v"),
                () -> {
                    this.hsmSortAsc = !this.hsmSortAsc;
                    if (this.hsmSortDirBtn != null) {
                        this.hsmSortDirBtn.setMessage(Component.literal(this.hsmSortAsc ? "^" : "v"));
                    }
                    this.hsmTreeScroll = 0;
                    rebuildHsmCache();
                }
        ));
        this.hsmInspNodeBtn = addRenderableWidget(new FlatButton(
                x + HSM_INSP_X + 3, y + HSM_BODY_Y + 3, 45, 12,
                Component.literal(clipToWidth(this.hsmLblNodeBtn, 41)),
                () -> {
                    this.hsmInspectorMode = HSM_INSP_NODE;
                    refreshWidgetVisibility();
                }
        ));
        this.hsmInspWmBtn = addRenderableWidget(new FlatButton(
                x + HSM_INSP_X + 50, y + HSM_BODY_Y + 3, 45, 12,
                Component.literal(clipToWidth(this.hsmLblWmBtn, 41)),
                () -> {
                    this.hsmInspectorMode = HSM_INSP_WATERMARKS;
                    refreshWidgetVisibility();
                }
        ));
        this.hsmInspPolBtn = addRenderableWidget(new FlatButton(
                x + HSM_INSP_X + 97, y + HSM_BODY_Y + 3, 45, 12,
                Component.literal(clipToWidth(this.hsmLblPolBtn, 41)),
                () -> {
                    this.hsmInspectorMode = HSM_INSP_POLICIES;
                    refreshWidgetVisibility();
                }
        ));
        this.hsmPolicyInputBox = addRenderableWidget(new EditBox(
                this.font, x + HSM_INSP_X + 4, y + HSM_BODY_Y + 20, 137, 12,
                Component.literal("Policy Target")
        ));
        this.hsmPolicyInputBox.setMaxLength(96);
        this.hsmPolicyInputBox.setBordered(true);
        this.hsmPolicyInputBox.setTextColor(UiTokens.TEXT_PRIMARY);
        this.hsmPolicyInputBox.setHint(Component.literal("item_id or #tag").withColor(UiTokens.TEXT_SECONDARY));
        this.hsmPolicyInputBox.setValue(this.hsmPolicyInputText);
        this.hsmPolicyInputBox.setResponder(text -> this.hsmPolicyInputText = text);

        this.hsmPolicyModeBtn = addRenderableWidget(new FlatButton(
                x + HSM_INSP_X + 4, y + HSM_BODY_Y + 35, 85, 12,
                Component.literal(hsmPolicyModeLabel()),
                () -> {
                    this.hsmPolicySelectedCode = (this.hsmPolicySelectedCode == TieringPolicy.PIN_TO_HOT.code())
                            ? TieringPolicy.WRITE_AROUND_COLD.code()
                            : TieringPolicy.PIN_TO_HOT.code();
                    if (this.hsmPolicyModeBtn != null) {
                        this.hsmPolicyModeBtn.setMessage(Component.literal(hsmPolicyModeLabel()));
                    }
                }
        ));
        this.hsmPolicyAddBtn = addRenderableWidget(new FlatButton(
                x + HSM_INSP_X + 91, y + HSM_BODY_Y + 35, 50, 12,
                Component.literal(this.hsmLblAdd),
                this::onHsmPolicyAddClicked
        ));
        this.hsmPolicyAddBtn.setAccentColor(UiTokens.STATUS_EMERALD);

        // Restore any cached delta snapshots received immediately on open.
        TerminalStorageDeltaPayload stg = ClientPayloadHandlers.consumeCachedTerminalStorage();
        if (stg != null) {
            applyStorageDelta(stg);
        }
        TerminalComputeDeltaPayload cmp = ClientPayloadHandlers.consumeCachedTerminalCompute();
        if (cmp != null) {
            applyComputeDelta(cmp);
        }
        TerminalTopologyDeltaPayload topo = ClientPayloadHandlers.consumeCachedTerminalTopology();
        if (topo != null) {
            applyTopologyDelta(topo);
        }
        TerminalRecipesDeltaPayload rec = ClientPayloadHandlers.consumeCachedTerminalRecipes();
        if (rec != null) {
            applyRecipesDelta(rec);
        }
        TerminalStorageTreeDeltaPayload tree = ClientPayloadHandlers.consumeCachedTerminalStorageTree();
        if (tree != null) {
            applyStorageTreeDelta(tree);
        }
        TerminalPlanPreviewPayload prev = ClientPayloadHandlers.consumeCachedTerminalPlanPreview();
        if (prev != null && this.modalOpen) {
            applyPlanPreview(prev);
        }
        ControlPlaneDeltaPayload cp = ClientPayloadHandlers.consumeCachedControlPlaneDelta();
        if (cp != null) {
            applyControlPlaneDelta(cp);
        }
        RouteTraceResultPayload trace = ClientPayloadHandlers.consumeCachedRouteTraceResult();
        if (trace != null) {
            applyRouteTraceResult(trace);
        }
        ClientPayloadHandlers.setControlPlaneDeltaListener(this::applyControlPlaneDelta);
        ClientPayloadHandlers.setRouteTraceResultListener(this::applyRouteTraceResult);

        this.menu.setActiveTabClient(menuTabForApp(this.activeApp));
        ClientPacketDistributor.sendToServer(TerminalActionPayload.switchTab(menuTabForApp(this.activeApp)));
        ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.requestDelta());
        refreshHeaderCache();
        refreshWidgetVisibility();
    }

    private void cacheStaticLabels() {
        TerminalAccessSource src = this.menu.getAccessSource();
        this.headerTitle = switch (src.kind()) {
            case TerminalAccessSource.KIND_RACK_KVM -> I18n.get("beyondstorage.ui.terminal.title_kvm");
            case TerminalAccessSource.KIND_WIRELESS_TABLET -> I18n.get("beyondstorage.ui.terminal.title_tablet");
            case TerminalAccessSource.KIND_WIRELESS_TERMINAL -> I18n.exists("beyondstorage.ui.beyondos.wireless_title")
                    ? I18n.get("beyondstorage.ui.beyondos.wireless_title") : "BEYONDOS WIRELESS";
            default -> I18n.get("beyondstorage.ui.terminal.title");
        };
        this.lblItems = I18n.get("beyondstorage.ui.terminal.lbl_items");
        this.lblFluids = I18n.get("beyondstorage.ui.terminal.lbl_fluids");
        this.lblSwitchBw = I18n.exists("beyondstorage.ui.terminal.lbl_switch_bw")
                ? I18n.get("beyondstorage.ui.terminal.lbl_switch_bw")
                : "SWITCH BW";
        this.lblDriveBw = I18n.exists("beyondstorage.ui.terminal.lbl_drive_bw")
                ? I18n.get("beyondstorage.ui.terminal.lbl_drive_bw")
                : "DRIVE BW";
        this.lblInPrefix = I18n.exists("beyondstorage.ui.terminal.lbl_bw_in")
                ? I18n.get("beyondstorage.ui.terminal.lbl_bw_in")
                : "IN";
        this.lblOutPrefix = I18n.exists("beyondstorage.ui.terminal.lbl_bw_out")
                ? I18n.get("beyondstorage.ui.terminal.lbl_bw_out")
                : "OUT";
        this.lblStorageBw = clipToWidth(
                I18n.exists("beyondstorage.ui.terminal.storage_bw")
                        ? I18n.get("beyondstorage.ui.terminal.storage_bw")
                        : "STORAGE & BW",
                STG_STATS_W - 10);
        this.lblMiniJobs = I18n.exists("beyondstorage.ui.terminal.mini_jobs")
                ? I18n.get("beyondstorage.ui.terminal.mini_jobs")
                : "JOBS";
        this.lblCrafting = clipToWidth(
                I18n.exists("beyondstorage.ui.terminal.crafting_header")
                        ? I18n.get("beyondstorage.ui.terminal.crafting_header")
                        : "CRAFTING",
                52);
        this.lblRefillOn = I18n.exists("beyondstorage.ui.terminal.craft_refill_on")
                ? I18n.get("beyondstorage.ui.terminal.craft_refill_on")
                : "REFILL: ON";
        this.lblRefillOff = I18n.exists("beyondstorage.ui.terminal.craft_refill_off")
                ? I18n.get("beyondstorage.ui.terminal.craft_refill_off")
                : "REFILL: OFF";
        this.lblCraftHintBatch = clipToWidth(
                I18n.exists("beyondstorage.ui.terminal.craft_hint_batch")
                        ? I18n.get("beyondstorage.ui.terminal.craft_hint_batch")
                        : "Shift: ×64",
                CRAFT_PANEL_W - 12);
        this.lblCraftHintClear = clipToWidth(
                I18n.exists("beyondstorage.ui.terminal.craft_hint_clear")
                        ? I18n.get("beyondstorage.ui.terminal.craft_hint_clear")
                        : "[C] Clear",
                CRAFT_PANEL_W - 12);
        this.lblCraftHintRefill = clipToWidth(
                I18n.exists("beyondstorage.ui.terminal.craft_hint_refill")
                        ? I18n.get("beyondstorage.ui.terminal.craft_hint_refill")
                        : "[R] Refill",
                CRAFT_PANEL_W - 12);
        this.lblCpuPool = I18n.get("beyondstorage.ui.terminal.cpu_pool");
        this.lblRamPool = I18n.get("beyondstorage.ui.terminal.ram_pool");
        this.lblGpuPool = I18n.get("beyondstorage.ui.terminal.gpu_pool");
        this.lblActiveJobs = I18n.get("beyondstorage.ui.terminal.active_jobs");
        this.lblRecentJobsHeader = I18n.exists("beyondstorage.ui.terminal.recent_jobs")
                ? I18n.get("beyondstorage.ui.terminal.recent_jobs")
                : "RECENT JOBS";
        this.lblNoJobs = I18n.get("beyondstorage.ui.terminal.no_jobs");
        this.lblNoRecentJobs = I18n.exists("beyondstorage.ui.terminal.no_recent_jobs")
                ? I18n.get("beyondstorage.ui.terminal.no_recent_jobs")
                : "No recent jobs";
        this.lblNoJobsMini = clipToWidth(this.lblNoJobs, STG_STATS_W - 10);
        this.lblJobDoneBadge = I18n.exists("beyondstorage.ui.terminal.job_done")
                ? I18n.get("beyondstorage.ui.terminal.job_done")
                : "DONE";
        this.lblJobCancelBadge = I18n.exists("beyondstorage.ui.terminal.job_cancelled")
                ? I18n.get("beyondstorage.ui.terminal.job_cancelled")
                : "CANCEL";
        this.lblPinnedPlans = I18n.get("beyondstorage.ui.terminal.pinned_plans");
        this.lblNoPins = I18n.get("beyondstorage.ui.terminal.no_pins");
        this.lblBtnCancel = I18n.get("beyondstorage.ui.terminal.btn_cancel");
        this.lblBtnStart = I18n.get("beyondstorage.ui.terminal.btn_start");
        this.lblBtnUnpin = I18n.get("beyondstorage.ui.terminal.btn_unpin");
        this.lblPorts = I18n.get("beyondstorage.ui.terminal.lbl_ports");
        this.lblSwitchPool = I18n.get("beyondstorage.ui.terminal.lbl_switch_pool");
        this.lblPowerUps = I18n.get("beyondstorage.ui.terminal.lbl_power_ups");
        this.lblRacksBtn = I18n.exists("beyondstorage.ui.terminal.btn_racks")
                ? I18n.get("beyondstorage.ui.terminal.btn_racks")
                : "RACKS";
        this.lblServersBtn = I18n.exists("beyondstorage.ui.terminal.btn_servers")
                ? I18n.get("beyondstorage.ui.terminal.btn_servers")
                : "SERVERS";
        this.lblClearBeaconBtn = I18n.exists("beyondstorage.ui.terminal.btn_clear_beacon")
                ? I18n.get("beyondstorage.ui.terminal.btn_clear_beacon")
                : "CLEAR BEACON";
        this.lblLocBadge = I18n.exists("beyondstorage.ui.locator.badge_loc")
                ? I18n.get("beyondstorage.ui.locator.badge_loc")
                : "LOC";
        this.lblNoServers = I18n.exists("beyondstorage.ui.terminal.no_servers")
                ? I18n.get("beyondstorage.ui.terminal.no_servers")
                : "No mounted servers";
        this.lblSubnets = I18n.get("beyondstorage.ui.terminal.subnets");
        this.lblNoSubnets = I18n.get("beyondstorage.ui.terminal.no_subnets");
        this.lblColOutput = I18n.get("beyondstorage.ui.terminal.col_output");
        this.lblColMode = I18n.get("beyondstorage.ui.terminal.col_mode");
        this.lblColCpu = I18n.get("beyondstorage.ui.terminal.col_cpu");
        this.lblColFe = I18n.get("beyondstorage.ui.terminal.col_fe");
        this.lblColSource = I18n.get("beyondstorage.ui.terminal.col_source");
        this.lblModalTitle = I18n.get("beyondstorage.ui.terminal.modal.title");
        this.lblModalPin = I18n.get("beyondstorage.ui.terminal.modal.pin_ram");
        this.lblModalPinPlan = I18n.exists("beyondstorage.ui.terminal.btn_pin_plan")
                ? I18n.get("beyondstorage.ui.terminal.btn_pin_plan")
                : "PIN PLAN";
        this.lblModalStart = I18n.get("beyondstorage.ui.terminal.modal.btn_start");
        this.lblModalCancel = I18n.get("beyondstorage.ui.terminal.modal.btn_cancel");
        this.lblModalPlan = I18n.get("beyondstorage.ui.terminal.modal.btn_plan");
        this.lblModalPinnedFast = I18n.get("beyondstorage.ui.terminal.modal.pinned_fast");
        this.lblModalReady = I18n.get("beyondstorage.ui.terminal.modal.status_ready");
        this.lblModalFailed = I18n.get("beyondstorage.ui.terminal.modal.status_failed");
        this.lblModalNoMat = I18n.get("beyondstorage.ui.terminal.modal.no_materials");
        this.craftClearTooltip = List.of(Component.literal(
                I18n.exists("beyondstorage.ui.terminal.tooltip_craft_clear")
                        ? I18n.get("beyondstorage.ui.terminal.tooltip_craft_clear")
                        : "Clear grid to storage (overflow to inventory)"
        ).withColor(UiTokens.ACCENT_CYAN));
        this.craftRefillOnTooltip = List.of(Component.literal(
                I18n.exists("beyondstorage.ui.terminal.tooltip_craft_refill_on")
                        ? I18n.get("beyondstorage.ui.terminal.tooltip_craft_refill_on")
                        : "Auto-Refill: ON (pulls exact match from storage)"
        ).withColor(UiTokens.ACCENT_CYAN));
        this.craftRefillOffTooltip = List.of(Component.literal(
                I18n.exists("beyondstorage.ui.terminal.tooltip_craft_refill_off")
                        ? I18n.get("beyondstorage.ui.terminal.tooltip_craft_refill_off")
                        : "Auto-Refill: OFF (click to enable)"
        ).withColor(UiTokens.TEXT_SECONDARY));
        this.hsmLblEmptyTree = I18n.exists("beyondstorage.ui.terminal.hsm.empty_tree")
                ? I18n.get("beyondstorage.ui.terminal.hsm.empty_tree") : "No HSM storage volumes";
        this.hsmLblEmptyPol = I18n.exists("beyondstorage.ui.terminal.hsm.empty_policies")
                ? I18n.get("beyondstorage.ui.terminal.hsm.empty_policies") : "No tiering policies";
        this.hsmLblNodeBtn = I18n.exists("beyondstorage.ui.terminal.hsm.tab_node")
                ? I18n.get("beyondstorage.ui.terminal.hsm.tab_node") : "NODE / VOL";
        this.hsmLblPolBtn = I18n.exists("beyondstorage.ui.terminal.hsm.tab_policies")
                ? I18n.get("beyondstorage.ui.terminal.hsm.tab_policies") : "POLICIES";
        this.hsmLblPin = I18n.exists("beyondstorage.ui.terminal.hsm.policy_pin_hot")
                ? I18n.get("beyondstorage.ui.terminal.hsm.policy_pin_hot") : "PIN HOT";
        this.hsmLblCold = I18n.exists("beyondstorage.ui.terminal.hsm.policy_write_cold")
                ? I18n.get("beyondstorage.ui.terminal.hsm.policy_write_cold") : "COLD";
        this.hsmLblAdd = I18n.exists("beyondstorage.ui.terminal.hsm.btn_add")
                ? I18n.get("beyondstorage.ui.terminal.hsm.btn_add") : "+ADD";
        this.hsmLblRoleHdr = I18n.exists("beyondstorage.ui.terminal.hsm.lbl_role")
                ? I18n.get("beyondstorage.ui.terminal.hsm.lbl_role") : "TIER ROLE";
        this.hsmLblWmHdr = I18n.exists("beyondstorage.ui.terminal.hsm.lbl_watermarks")
                ? I18n.get("beyondstorage.ui.terminal.hsm.lbl_watermarks") : "WATERMARKS";
        this.hsmLblT0H = I18n.exists("beyondstorage.ui.terminal.hsm.lbl_t0_high")
                ? I18n.get("beyondstorage.ui.terminal.hsm.lbl_t0_high") : "T0 HI";
        this.hsmLblT0L = I18n.exists("beyondstorage.ui.terminal.hsm.lbl_t0_low")
                ? I18n.get("beyondstorage.ui.terminal.hsm.lbl_t0_low") : "T0 LO";
        this.hsmLblT1H = I18n.exists("beyondstorage.ui.terminal.hsm.lbl_t1_high")
                ? I18n.get("beyondstorage.ui.terminal.hsm.lbl_t1_high") : "T1 HI";
        this.hsmLblT1L = I18n.exists("beyondstorage.ui.terminal.hsm.lbl_t1_low")
                ? I18n.get("beyondstorage.ui.terminal.hsm.lbl_t1_low") : "T1 LO";
        this.hsmLblPromo = I18n.exists("beyondstorage.ui.terminal.hsm.lbl_promo_heat")
                ? I18n.get("beyondstorage.ui.terminal.hsm.lbl_promo_heat") : "PROMO";
        refreshStorageToolbarTooltips();
    }

    private void refreshStorageToolbarTooltips() {
        String typeKey = switch (this.storageFilterKind) {
            case FILTER_ITEMS -> "beyondstorage.ui.terminal.filter.items";
            case FILTER_FLUIDS -> "beyondstorage.ui.terminal.filter.fluids";
            default -> "beyondstorage.ui.terminal.filter.all";
        };
        String typeFallback = switch (this.storageFilterKind) {
            case FILTER_ITEMS -> "Filter: Items";
            case FILTER_FLUIDS -> "Filter: Fluids";
            default -> "Filter: All Types";
        };
        this.stgTypeTooltip = List.of(Component.literal(I18n.exists(typeKey) ? I18n.get(typeKey) : typeFallback)
                .withColor(UiTokens.ACCENT_CYAN));

        String sortKey = switch (this.storageSort) {
            case SORT_NAME -> "beyondstorage.ui.terminal.sort.name";
            case SORT_TYPE -> "beyondstorage.ui.terminal.sort.type";
            default -> "beyondstorage.ui.terminal.sort.amount";
        };
        String sortFallback = switch (this.storageSort) {
            case SORT_NAME -> "Sort: Name";
            case SORT_TYPE -> "Sort: Type";
            default -> "Sort: Amount";
        };
        this.stgSortTooltip = List.of(Component.literal(I18n.exists(sortKey) ? I18n.get(sortKey) : sortFallback)
                .withColor(UiTokens.ACCENT_CYAN));

        String viewKey = switch (this.storageView) {
            case VIEW_STOCK -> "beyondstorage.ui.terminal.view.stock";
            case VIEW_CRAFTABLE -> "beyondstorage.ui.terminal.view.craftable";
            default -> "beyondstorage.ui.terminal.view.all";
        };
        String viewFallback = switch (this.storageView) {
            case VIEW_STOCK -> "View: Stock (search includes craftables)";
            case VIEW_CRAFTABLE -> "View: Craftable";
            default -> "View: All";
        };
        this.stgViewTooltip = List.of(Component.literal(I18n.exists(viewKey) ? I18n.get(viewKey) : viewFallback)
                .withColor(UiTokens.ACCENT_CYAN));
    }

    @Override
    public void removed() {
        ClientPayloadHandlers.setControlPlaneDeltaListener(null);
        ClientPayloadHandlers.setRouteTraceResultListener(null);
        ClientPayloadHandlers.clearTerminalCache();
        ClientPayloadHandlers.clearControlPlaneDelta();
        ClientPayloadHandlers.clearRouteTraceResult();
        super.removed();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (this.craftRefillBtn != null) {
            this.craftRefillBtn.setToggled(this.menu.isAutoRefillEnabled());
        }
        if (this.activeApp == DesktopAppId.ROUTING) {
            this.routingView.tick();
        }
        if (this.modalOpen && this.modalDebounceTicks > 0) {
            this.modalDebounceTicks--;
            if (this.modalDebounceTicks == 0) {
                requestModalPlan();
            }
        }
    }

    private static int menuTabForApp(DesktopAppId app) {
        return switch (app) {
            case STORAGE -> TerminalMenu.TAB_STORAGE;
            case COMPUTE -> TerminalMenu.TAB_COMPUTE_JOBS;
            case VOLUMES -> TerminalMenu.TAB_STORAGE_TREE;
            case NETWORK, ROUTING, WIRELESS, TELEMETRY -> TerminalMenu.TAB_TOPOLOGY;
        };
    }

    private void selectApp(DesktopAppId app) {
        if (this.modalOpen || app == null) {
            return;
        }
        this.activeApp = app;
        this.desktopFrame.setActiveApp(app);
        this.setFocused(null);
        this.volumesView.clearTextFocus();
        this.routingView.clearEditBoxFocus();
        this.wirelessView.clearFocus();

        int menuTab = menuTabForApp(app);
        this.menu.setActiveTabClient(menuTab);
        ClientPacketDistributor.sendToServer(TerminalActionPayload.switchTab(menuTab));

        if (app == DesktopAppId.NETWORK
                || app == DesktopAppId.ROUTING
                || app == DesktopAppId.WIRELESS
                || app == DesktopAppId.VOLUMES
                || app == DesktopAppId.TELEMETRY) {
            ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.requestDelta());
        }
        if (app == DesktopAppId.WIRELESS) {
            this.wirelessView.setViewModel(BeyondOsControlPlaneBinder.toWirelessViewModel(
                    this.controlPlaneDelta != null ? this.controlPlaneDelta : ControlPlaneDeltaPayload.EMPTY));
        } else if (app == DesktopAppId.NETWORK) {
            this.networkView.setData(BeyondOsControlPlaneBinder.toNetworkSnapshot(
                    this.controlPlaneDelta != null ? this.controlPlaneDelta : ControlPlaneDeltaPayload.EMPTY));
        } else if (app == DesktopAppId.ROUTING) {
            this.routingView.setSnapshot(BeyondOsControlPlaneBinder.toRoutingSnapshot(
                    this.controlPlaneDelta != null ? this.controlPlaneDelta : ControlPlaneDeltaPayload.EMPTY,
                    this.lastRouteTrace));
        } else if (app == DesktopAppId.VOLUMES) {
            this.volumesView.setSnapshot(BeyondOsControlPlaneBinder.toVolumesSnapshot(
                    this.hsmDelta, this.controlPlaneDelta));
        } else if (app == DesktopAppId.TELEMETRY) {
            this.telemetryView.setSnapshot(BeyondOsControlPlaneBinder.toTelemetrySnapshot(
                    this.controlPlaneDelta, this.topologyDelta));
        }
        refreshWidgetVisibility();
    }

    private void selectTab(int tabIdx) {
        if (this.modalOpen) {
            return;
        }
        DesktopAppId mapped = switch (tabIdx) {
            case TerminalMenu.TAB_COMPUTE_JOBS -> DesktopAppId.COMPUTE;
            case TerminalMenu.TAB_TOPOLOGY -> DesktopAppId.TELEMETRY;
            case TerminalMenu.TAB_STORAGE_TREE -> DesktopAppId.VOLUMES;
            default -> DesktopAppId.STORAGE;
        };
        selectApp(mapped);
    }

    private void refreshWidgetVisibility() {
        for (int i = 0; i < TerminalMenu.TAB_COUNT; i++) {
            if (this.tabButtons[i] != null) {
                this.tabButtons[i].visible = false;
                this.tabButtons[i].active = false;
            }
        }
        boolean isStg = (this.activeApp == DesktopAppId.STORAGE);
        boolean isTopo = false;
        boolean isRec = false;
        boolean isHsm = false;
        boolean isHsmPol = false;

        this.volumesView.setVisible(this.activeApp == DesktopAppId.VOLUMES);
        this.networkView.setEditBoxesVisible(this.activeApp == DesktopAppId.NETWORK);
        this.telemetryView.setVisible(this.activeApp == DesktopAppId.TELEMETRY);

        if (this.storageSearchBox != null) {
            boolean allowStgSearch = isStg && !this.modalOpen;
            this.storageSearchBox.visible = isStg;
            this.storageSearchBox.setVisible(isStg);
            this.storageSearchBox.active = allowStgSearch;
            this.storageSearchBox.setEditable(allowStgSearch);
            if (!allowStgSearch) {
                this.storageSearchBox.setFocused(false);
            }
        }
        if (this.stgTypeBtn != null) {
            this.stgTypeBtn.visible = isStg;
            this.stgTypeBtn.active = isStg && !this.modalOpen;
        }
        if (this.stgSortBtn != null) {
            this.stgSortBtn.visible = isStg;
            this.stgSortBtn.active = isStg && !this.modalOpen;
        }
        if (this.stgViewBtn != null) {
            this.stgViewBtn.visible = isStg;
            this.stgViewBtn.active = isStg && !this.modalOpen;
        }
        if (this.craftClearBtn != null) {
            this.craftClearBtn.visible = isStg;
            this.craftClearBtn.active = isStg && !this.modalOpen;
        }
        if (this.craftRefillBtn != null) {
            this.craftRefillBtn.visible = isStg;
            this.craftRefillBtn.active = isStg && !this.modalOpen;
            this.craftRefillBtn.setToggled(this.menu.isAutoRefillEnabled());
        }
        if (this.topoRacksModeBtn != null) {
            this.topoRacksModeBtn.visible = isTopo;
            this.topoRacksModeBtn.active = isTopo && !this.modalOpen;
            this.topoRacksModeBtn.setToggled(this.topoDiagMode == TOPO_MODE_RACKS);
        }
        if (this.topoServersModeBtn != null) {
            this.topoServersModeBtn.visible = isTopo;
            this.topoServersModeBtn.active = isTopo && !this.modalOpen;
            this.topoServersModeBtn.setToggled(this.topoDiagMode == TOPO_MODE_SERVERS);
        }
        if (this.topoClearBeaconBtn != null) {
            boolean beaconOn = ServerLocatorBeaconManager.getInstance().isActive();
            this.topoClearBeaconBtn.visible = isTopo;
            this.topoClearBeaconBtn.active = isTopo && !this.modalOpen && beaconOn;
            this.topoClearBeaconBtn.setToggled(beaconOn);
        }
        if (this.recipeSearchBox != null) {
            boolean allowRecSearch = isRec && !this.modalOpen;
            this.recipeSearchBox.visible = isRec;
            this.recipeSearchBox.setVisible(isRec);
            this.recipeSearchBox.active = allowRecSearch;
            this.recipeSearchBox.setEditable(allowRecSearch);
            if (!allowRecSearch) {
                this.recipeSearchBox.setFocused(false);
            }
        }
        if (this.recipeFilterBtn != null) {
            this.recipeFilterBtn.visible = isRec;
            this.recipeFilterBtn.active = isRec && !this.modalOpen;
        }
        if (this.hsmAddVolBtn != null) {
            this.hsmAddVolBtn.visible = isHsm;
            this.hsmAddVolBtn.active = isHsm && !this.modalOpen;
        }
        if (this.hsmDelVolBtn != null) {
            this.hsmDelVolBtn.visible = isHsm;
            this.hsmDelVolBtn.active = isHsm && !this.modalOpen && this.hsmSelectedVolumeId > 0;
        }
        if (this.hsmSearchBox != null) {
            boolean allowHsmSearch = isHsm && !this.modalOpen;
            this.hsmSearchBox.visible = isHsm;
            this.hsmSearchBox.setVisible(isHsm);
            this.hsmSearchBox.active = allowHsmSearch;
            this.hsmSearchBox.setEditable(allowHsmSearch);
            if (!allowHsmSearch) {
                this.hsmSearchBox.setFocused(false);
            }
        }
        if (this.hsmSortModeBtn != null) {
            this.hsmSortModeBtn.visible = isHsm;
            this.hsmSortModeBtn.active = isHsm && !this.modalOpen;
        }
        if (this.hsmSortDirBtn != null) {
            this.hsmSortDirBtn.visible = isHsm;
            this.hsmSortDirBtn.active = isHsm && !this.modalOpen;
        }
        if (this.hsmInspNodeBtn != null) {
            this.hsmInspNodeBtn.visible = isHsm;
            this.hsmInspNodeBtn.active = isHsm && !this.modalOpen;
            this.hsmInspNodeBtn.setToggled(this.hsmInspectorMode == HSM_INSP_NODE);
        }
        if (this.hsmInspWmBtn != null) {
            this.hsmInspWmBtn.visible = isHsm;
            this.hsmInspWmBtn.active = isHsm && !this.modalOpen;
            this.hsmInspWmBtn.setToggled(this.hsmInspectorMode == HSM_INSP_WATERMARKS);
        }
        if (this.hsmInspPolBtn != null) {
            this.hsmInspPolBtn.visible = isHsm;
            this.hsmInspPolBtn.active = isHsm && !this.modalOpen;
            this.hsmInspPolBtn.setToggled(this.hsmInspectorMode == HSM_INSP_POLICIES);
        }
        if (this.hsmPolicyInputBox != null) {
            boolean allowInput = isHsmPol && !this.modalOpen;
            this.hsmPolicyInputBox.visible = isHsmPol;
            this.hsmPolicyInputBox.setVisible(isHsmPol);
            this.hsmPolicyInputBox.active = allowInput;
            this.hsmPolicyInputBox.setEditable(allowInput);
            if (!allowInput) {
                this.hsmPolicyInputBox.setFocused(false);
            }
        }
        if (this.hsmPolicyModeBtn != null) {
            this.hsmPolicyModeBtn.visible = isHsmPol;
            this.hsmPolicyModeBtn.active = isHsmPol && !this.modalOpen;
        }
        if (this.hsmPolicyAddBtn != null) {
            this.hsmPolicyAddBtn.visible = isHsmPol;
            this.hsmPolicyAddBtn.active = isHsmPol && !this.modalOpen;
        }
        if (!this.modalOpen) {
            if (this.modalAmountBox != null) {
                this.modalAmountBox.setFocused(false);
                this.modalAmountBox.setEditable(false);
                this.modalAmountBox.setVisible(false);
                this.modalAmountBox.visible = false;
                this.modalAmountBox.active = false;
            }
            if (this.modalPinPlanBtn != null) {
                this.modalPinPlanBtn.setFocused(false);
                this.modalPinPlanBtn.visible = false;
                this.modalPinPlanBtn.active = false;
            }
        }
    }

    // -------------------------------------------------------------------------
    // Delta Payload Handlers (ALL formatting & Component creation happens HERE)
    // -------------------------------------------------------------------------

    private void applyHeader(TerminalHeaderSnapshot next) {
        this.header = next;
        refreshHeaderCache();
    }

    private void refreshHeaderCache() {
        TerminalHeaderSnapshot h = this.header;
        ControlPlaneDeltaPayload cp = this.controlPlaneDelta;
        boolean hasControlPlane = cp != null && !cp.devices().isEmpty();
        List<AppWindowFrame.StatusPill> pills = new ArrayList<>();
        this.headerBadges.clear();

        if (hasControlPlane) {
            int onlineCount = 0;
            int totalCount = cp.devices().size();
            boolean hasAccessPoint = false;
            for (ControlPlaneDeltaPayload.DeviceEntry d : cp.devices()) {
                if (d.online()) {
                    onlineCount++;
                }
                if (d.role() == de.mts.beyondstorage.core.controlplane.DeviceRole.ACCESS_POINT) {
                    hasAccessPoint = true;
                }
            }
            if (cp.links().isEmpty()) {
                this.headerNetText = " UNPATCHED";
                this.headerNetColor = UiTokens.STATUS_AMBER;
                pills.add(new AppWindowFrame.StatusPill("UNPATCHED", BeyondDesktopTokens.STATUS_WARN));
            } else {
                String onlineLabel = onlineCount + "/" + totalCount + " ONLINE";
                this.headerNetText = " " + onlineLabel;
                this.headerNetColor = onlineCount > 0 ? UiTokens.STATUS_EMERALD : UiTokens.STATUS_CRIMSON;
                pills.add(new AppWindowFrame.StatusPill(
                        onlineLabel,
                        onlineCount > 0 ? BeyondDesktopTokens.STATUS_ONLINE : BeyondDesktopTokens.STATUS_ERROR));
            }
            if (cp.activeVlanId() > 0) {
                pills.add(new AppWindowFrame.StatusPill("VLAN " + cp.activeVlanId(), BeyondDesktopTokens.STATUS_ONLINE));
            }
            if (cp.activeIpv4() != 0) {
                pills.add(new AppWindowFrame.StatusPill(
                        de.mts.beyondstorage.core.controlplane.Ipv4Cidr.format(cp.activeIpv4()),
                        BeyondDesktopTokens.STATUS_HIGH_SPEED));
            }
            if (!cp.routerInterfaces().isEmpty()) {
                pills.add(new AppWindowFrame.StatusPill("GW UP", BeyondDesktopTokens.STATUS_L3));
            }
            if (h.hasThrottledRack()) {
                String lbl = I18n.get("beyondstorage.ui.rack.badge_throttled");
                this.headerBadges.add(new CachedBadge(lbl, UiTokens.STATUS_CRIMSON));
                pills.add(new AppWindowFrame.StatusPill(lbl, BeyondDesktopTokens.STATUS_WARN));
            }
            if (h.ramOvercommitted()) {
                String lbl = I18n.get("beyondstorage.ui.terminal.badge_ram_overcommit");
                this.headerBadges.add(new CachedBadge(lbl, UiTokens.STATUS_CRIMSON));
                pills.add(new AppWindowFrame.StatusPill(lbl, BeyondDesktopTokens.STATUS_ERROR));
            }
            if (h.wireless() && h.apRangeChunks() > 0) {
                this.apSignalText = I18n.get("beyondstorage.ui.terminal.ap_signal",
                        h.apDistanceChunks(), h.apRangeChunks());
                this.apSignalColor = ((long) h.apDistanceChunks() * 4L > (long) h.apRangeChunks() * 3L)
                        ? UiTokens.STATUS_AMBER
                        : UiTokens.STATUS_EMERALD;
                pills.add(new AppWindowFrame.StatusPill(this.apSignalText, this.apSignalColor));
            } else {
                this.apSignalText = "";
            }
            this.desktopFrame.setTitlePills(pills);
            this.desktopFrame.setSidebarStatusDot(DesktopAppId.STORAGE,
                    onlineCount > 0 ? BeyondDesktopTokens.STATUS_ONLINE : BeyondDesktopTokens.STATUS_ERROR);
            this.desktopFrame.setSidebarStatusDot(DesktopAppId.NETWORK,
                    cp.links().isEmpty() ? BeyondDesktopTokens.STATUS_WARN : BeyondDesktopTokens.STATUS_ONLINE);
            this.desktopFrame.setSidebarStatusDot(DesktopAppId.ROUTING,
                    !cp.routerInterfaces().isEmpty() ? BeyondDesktopTokens.STATUS_L3 : 0);
            this.desktopFrame.setSidebarStatusDot(DesktopAppId.WIRELESS,
                    hasAccessPoint ? BeyondDesktopTokens.STATUS_ONLINE : 0);
            this.desktopFrame.setSidebarStatusDot(DesktopAppId.COMPUTE,
                    h.ramOvercommitted() ? BeyondDesktopTokens.STATUS_ERROR : 0);
            this.desktopFrame.setSidebarStatusDot(DesktopAppId.TELEMETRY,
                    h.hasThrottledRack() ? BeyondDesktopTokens.STATUS_WARN : 0);
            return;
        }

        if (h.networkId() > 0L) {
            this.headerNetText = " #NET-" + h.networkId();
            this.headerNetColor = UiTokens.ACCENT_CYAN;
            pills.add(new AppWindowFrame.StatusPill("NET-" + h.networkId(), BeyondDesktopTokens.STATUS_L3));
        } else {
            this.headerNetText = " OFFLINE";
            this.headerNetColor = UiTokens.STATUS_CRIMSON;
            pills.add(new AppWindowFrame.StatusPill("OFFLINE", BeyondDesktopTokens.STATUS_ERROR));
        }
        if (cp != null && cp.activeVlanId() > 0) {
            pills.add(new AppWindowFrame.StatusPill("VLAN " + cp.activeVlanId(), BeyondDesktopTokens.STATUS_ONLINE));
        }
        if (cp != null && cp.activeIpv4() != 0) {
            pills.add(new AppWindowFrame.StatusPill(
                    de.mts.beyondstorage.core.controlplane.Ipv4Cidr.format(cp.activeIpv4()),
                    BeyondDesktopTokens.TEXT_SECONDARY));
        }
        if (h.networkId() > 0L && !h.powered()) {
            String lbl = I18n.get("beyondstorage.ui.rack.badge_unpowered");
            this.headerBadges.add(new CachedBadge(lbl, UiTokens.STATUS_CRIMSON));
            pills.add(new AppWindowFrame.StatusPill(lbl, BeyondDesktopTokens.STATUS_ERROR));
        }
        if (h.portDeficit()) {
            String lbl = I18n.get("beyondstorage.ui.rack.badge_port_deficit");
            this.headerBadges.add(new CachedBadge(lbl, UiTokens.STATUS_CRIMSON));
            pills.add(new AppWindowFrame.StatusPill(lbl, BeyondDesktopTokens.STATUS_ERROR));
        }
        if (h.hasThrottledRack()) {
            String lbl = I18n.get("beyondstorage.ui.rack.badge_throttled");
            this.headerBadges.add(new CachedBadge(lbl, UiTokens.STATUS_CRIMSON));
            pills.add(new AppWindowFrame.StatusPill(lbl, BeyondDesktopTokens.STATUS_WARN));
        }
        if (h.ramOvercommitted()) {
            String lbl = I18n.get("beyondstorage.ui.terminal.badge_ram_overcommit");
            this.headerBadges.add(new CachedBadge(lbl, UiTokens.STATUS_CRIMSON));
            pills.add(new AppWindowFrame.StatusPill(lbl, BeyondDesktopTokens.STATUS_ERROR));
        }
        if (h.wireless() && h.apRangeChunks() > 0) {
            this.apSignalText = I18n.get("beyondstorage.ui.terminal.ap_signal",
                    h.apDistanceChunks(), h.apRangeChunks());
            this.apSignalColor = ((long) h.apDistanceChunks() * 4L > (long) h.apRangeChunks() * 3L)
                    ? UiTokens.STATUS_AMBER
                    : UiTokens.STATUS_EMERALD;
            pills.add(new AppWindowFrame.StatusPill(this.apSignalText, this.apSignalColor));
        } else {
            this.apSignalText = "";
        }
        this.desktopFrame.setTitlePills(pills);
        this.desktopFrame.setSidebarStatusDot(DesktopAppId.STORAGE,
                h.networkId() > 0L && h.powered() ? BeyondDesktopTokens.STATUS_ONLINE : BeyondDesktopTokens.STATUS_ERROR);
        this.desktopFrame.setSidebarStatusDot(DesktopAppId.NETWORK,
                h.portDeficit() ? BeyondDesktopTokens.STATUS_ERROR : 0);
        this.desktopFrame.setSidebarStatusDot(DesktopAppId.ROUTING, 0);
        this.desktopFrame.setSidebarStatusDot(DesktopAppId.WIRELESS, 0);
        this.desktopFrame.setSidebarStatusDot(DesktopAppId.COMPUTE,
                h.ramOvercommitted() ? BeyondDesktopTokens.STATUS_ERROR : 0);
        this.desktopFrame.setSidebarStatusDot(DesktopAppId.TELEMETRY,
                h.hasThrottledRack() ? BeyondDesktopTokens.STATUS_WARN : 0);
    }

    public void applyControlPlaneDelta(ControlPlaneDeltaPayload payload) {
        this.controlPlaneDelta = payload;
        this.networkView.setData(BeyondOsControlPlaneBinder.toNetworkSnapshot(payload));
        if (!payload.lastActionNotice().isEmpty()) {
            this.networkView.setStatusMessage(
                    payload.lastActionNotice(),
                    payload.lastActionError() ? BeyondDesktopTokens.STATUS_ERROR : BeyondDesktopTokens.STATUS_ONLINE
            );
        }
        this.routingView.setSnapshot(BeyondOsControlPlaneBinder.toRoutingSnapshot(payload, this.lastRouteTrace));
        this.wirelessView.setViewModel(BeyondOsControlPlaneBinder.toWirelessViewModel(payload));
        this.volumesView.setSnapshot(BeyondOsControlPlaneBinder.toVolumesSnapshot(this.hsmDelta, payload));
        this.telemetryView.setSnapshot(BeyondOsControlPlaneBinder.toTelemetrySnapshot(payload, this.topologyDelta));
        refreshHeaderCache();
    }

    public void applyRouteTraceResult(RouteTraceResultPayload payload) {
        this.lastRouteTrace = payload;
        this.routingView.setTraceResult(BeyondOsControlPlaneBinder.toTraceResultView(payload));
    }

    private VolumesDesktopAppView.Listener createVolumesListener() {
        return new VolumesDesktopAppView.Listener() {
            @Override
            public void onCreateVolume(String suggestedName) {
                String name = (suggestedName == null || suggestedName.isBlank())
                        ? ("Volume-" + (TerminalScreen.this.hsmDelta != null ? TerminalScreen.this.hsmDelta.volumes().size() : 1))
                        : suggestedName.trim();
                ClientPacketDistributor.sendToServer(TerminalHsmActionPayload.createVolume(name));
            }

            @Override
            public void onDeleteVolume(int volumeId) {
                if (volumeId > 0) {
                    ClientPacketDistributor.sendToServer(TerminalHsmActionPayload.deleteVolume(volumeId));
                }
            }

            @Override
            public void onBulkAssignRole(long[] serverIds, VolumesDesktopAppView.RoleAssignment role) {
                if (serverIds != null && serverIds.length > 0 && role != null) {
                    ClientPacketDistributor.sendToServer(BulkAssignStorageTierPayload.setRole(serverIds, role.code()));
                }
            }

            @Override
            public void onBulkMoveToVolume(long[] serverIds, int targetVolumeId) {
                if (serverIds != null && serverIds.length > 0) {
                    ClientPacketDistributor.sendToServer(BulkAssignStorageTierPayload.setVolume(serverIds, targetVolumeId));
                }
            }

            @Override
            public void onToggleLocatorBeacon(long serverId) {
                Identifier dim = currentClientDimensionId();
                if (dim == null || TerminalScreen.this.hsmDelta == null) {
                    return;
                }
                for (TerminalStorageTreeDeltaPayload.VolumeView v : TerminalScreen.this.hsmDelta.volumes()) {
                    for (TerminalStorageTreeDeltaPayload.ServerNodeView s : v.servers()) {
                        if (s.serverModuleId() == serverId) {
                            Direction facing = Direction.from3DDataValue(s.rackFacing3D() & 7);
                            String disp = de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.displayNameOf(s);
                            ServerLocatorBeaconManager.getInstance().toggleServer(
                                    s.rackPos(), facing, s.baseU(), s.heightU(), dim, disp);
                            TerminalScreen.this.volumesView.setSnapshot(BeyondOsControlPlaneBinder.toVolumesSnapshot(
                                    TerminalScreen.this.hsmDelta, TerminalScreen.this.controlPlaneDelta));
                            return;
                        }
                    }
                }
            }

            @Override
            public void onUpdateWatermarks(
                    int volumeId,
                    float t0High,
                    float t0Low,
                    float t1High,
                    float t1Low,
                    int promotionHeatThreshold,
                    int decayIntervalTicks
            ) {
                ClientPacketDistributor.sendToServer(TerminalHsmActionPayload.updateVolumeConfig(
                        volumeId, (byte) 0, Math.clamp(Math.round(t0High * 100.0f), 1, 100)));
                ClientPacketDistributor.sendToServer(TerminalHsmActionPayload.updateVolumeConfig(
                        volumeId, (byte) 1, Math.clamp(Math.round(t0Low * 100.0f), 1, 100)));
                ClientPacketDistributor.sendToServer(TerminalHsmActionPayload.updateVolumeConfig(
                        volumeId, (byte) 2, Math.clamp(Math.round(t1High * 100.0f), 1, 100)));
                ClientPacketDistributor.sendToServer(TerminalHsmActionPayload.updateVolumeConfig(
                        volumeId, (byte) 3, Math.clamp(Math.round(t1Low * 100.0f), 1, 100)));
                ClientPacketDistributor.sendToServer(TerminalHsmActionPayload.updateVolumeConfig(
                        volumeId, (byte) 4, Math.clamp(promotionHeatThreshold, 1, 65_535)));
            }

            @Override
            public void onAddPolicy(int volumeId, String target, boolean isTag, VolumesDesktopAppView.PolicyMode mode) {
                if (target != null && !target.isBlank() && mode != null) {
                    ClientPacketDistributor.sendToServer(TerminalHsmActionPayload.upsertPolicy(
                            volumeId, isTag, target.trim(), mode.code()));
                }
            }

            @Override
            public void onDeletePolicy(int volumeId, long policyId, String target, boolean isTag) {
                if (target != null && !target.isBlank()) {
                    ClientPacketDistributor.sendToServer(TerminalHsmActionPayload.removePolicy(
                            volumeId, isTag, target.trim()));
                }
            }
        };
    }

    private NetworkDesktopAppView.Listener createNetworkListener() {
        return new NetworkDesktopAppView.Listener() {
            @Override
            public void onPatchPorts(long srcNodeId, int srcPort, long dstNodeId, int dstPort) {
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.patchPorts(
                        srcNodeId, srcPort, dstNodeId, dstPort, "cat_6a_10g", 10_000L));
            }

            @Override
            public void onUnpatchLink(long linkId) {
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.unpatchLink(linkId));
            }

            @Override
            public void onUnpatchPort(long nodeId, int portIndex) {
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.unpatchPort(nodeId, portIndex));
            }

            @Override
            public void onAutoPatchColumn(long selectedNodeId) {
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.autoPatchRackColumn(0));
            }

            @Override
            public void onUpdateSwitchPort(NetworkDesktopAppView.PortUpdateRequest update) {
                List<Integer> allowed = new ArrayList<>();
                if (!update.allowAllVlans()) {
                    for (int v : update.allowedVlans()) {
                        allowed.add(v);
                    }
                }
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.setSwitchPortConfig(
                        update.deviceNodeId(),
                        update.portIndex(),
                        update.adminUp(),
                        update.mode() == NetworkDesktopAppView.PortMode.TRUNK,
                        update.accessOrNativeVlan(),
                        update.lagGroup(),
                        update.poeEnabled(),
                        allowed));
            }

            @Override
            public void onSetStaticIp(NetworkDesktopAppView.StaticIpRequest request) {
                int ip = BeyondOsControlPlaneBinder.parseIpv4OrZero(request.ipAddress());
                int gw = BeyondOsControlPlaneBinder.parseIpv4OrZero(request.gateway());
                if (ip != 0) {
                    ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.setDeviceStaticIp(
                            request.deviceNodeId(), ip, request.prefixLength(), gw));
                }
            }

            @Override
            public void onClearStaticIp(long deviceNodeId) {
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.clearDeviceStaticIp(deviceNodeId));
            }
        };
    }

    private RoutingDesktopAppView.Listener createRoutingListener() {
        return new RoutingDesktopAppView.Listener() {
            @Override
            public void onUpsertSubnet(
                    long routerNodeId,
                    int subnetId,
                    String name,
                    int vlanId,
                    String cidr,
                    String gateway,
                    boolean dhcpEnabled,
                    String dhcpRange
            ) {
                int[] parsedCidr = BeyondOsControlPlaneBinder.parseCidr(cidr);
                if (parsedCidr == null) {
                    return;
                }
                int gw = BeyondOsControlPlaneBinder.parseIpv4OrZero(gateway);
                int[] range = BeyondOsControlPlaneBinder.parseDhcpRange(dhcpRange);
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.upsertSubnet(
                        subnetId, name, vlanId, parsedCidr[0], parsedCidr[1], gw, dhcpEnabled, range[0], range[1]));
            }

            @Override
            public void onDeleteSubnet(long routerNodeId, int subnetId) {
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.deleteSubnet(subnetId));
            }

            @Override
            public void onBindRouterInterface(long routerNodeId, int portIndex, int subnetId, int vlanId) {
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.bindRouterInterface(
                        routerNodeId, portIndex, vlanId, subnetId, false));
            }

            @Override
            public void onUpsertStaticRoute(
                    long routerNodeId,
                    int routeId,
                    String dstCidr,
                    String nextHop,
                    int metric,
                    boolean enabled
            ) {
                int[] parsedCidr = BeyondOsControlPlaneBinder.parseCidr(dstCidr);
                int nh = BeyondOsControlPlaneBinder.parseIpv4OrZero(nextHop);
                if (parsedCidr == null || nh == 0) {
                    return;
                }
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.upsertStaticRoute(
                        routeId, routerNodeId, parsedCidr[0], parsedCidr[1], nh, metric, enabled));
            }

            @Override
            public void onDeleteStaticRoute(long routerNodeId, int routeId) {
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.deleteStaticRoute(routeId));
            }

            @Override
            public void onToggleStaticRoute(long routerNodeId, int routeId, boolean enabled) {
                if (TerminalScreen.this.controlPlaneDelta == null) {
                    return;
                }
                for (ControlPlaneDeltaPayload.StaticRouteDto r : TerminalScreen.this.controlPlaneDelta.staticRoutes()) {
                    if (r.routeId() == routeId) {
                        ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.upsertStaticRoute(
                                r.routeId(), r.routerNodeId(), r.destinationNetworkIpv4(),
                                r.prefixLength(), r.nextHopIpv4(), r.metric(), enabled));
                        return;
                    }
                }
            }

            @Override
            public void onUpsertAclRule(
                    long routerNodeId,
                    int ruleId,
                    int priority,
                    boolean enabled,
                    int srcVlanId,
                    int dstVlanId,
                    int permissionMask,
                    String filterMode,
                    List<String> filters,
                    long bwCapMbps
            ) {
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.upsertAclRule(
                        routerNodeId, ruleId, priority, enabled, srcVlanId, dstVlanId,
                        permissionMask, BeyondOsControlPlaneBinder.filterModeCodeFromName(filterMode),
                        filters, bwCapMbps));
            }

            @Override
            public void onDeleteAclRule(long routerNodeId, int ruleId) {
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.deleteAclRule(routerNodeId, ruleId));
            }

            @Override
            public void onReorderAclRule(long routerNodeId, int ruleId, boolean moveUp) {
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.reorderAclRule(routerNodeId, ruleId, moveUp));
            }

            @Override
            public void onToggleAclRuleEnabled(long routerNodeId, int ruleId, boolean enabled) {
                if (TerminalScreen.this.controlPlaneDelta == null) {
                    return;
                }
                for (ControlPlaneDeltaPayload.AclRuleEntry a : TerminalScreen.this.controlPlaneDelta.aclRules()) {
                    if (a.routerNodeId() == routerNodeId && a.ruleId() == ruleId) {
                        ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.upsertAclRule(
                                a.routerNodeId(), a.ruleId(), a.priority(), enabled,
                                a.sourceVlanId(), a.targetVlanId(), a.permissionMask(),
                                a.filterModeCode(), a.itemFilterIds(), a.bandwidthCapMbps()));
                        return;
                    }
                }
            }

            @Override
            public void onSetPowerBridge(long routerNodeId, boolean enabled, int srcVlanId, int dstVlanId, long maxFePerTick) {
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.setPowerBridge(
                        routerNodeId, enabled, srcVlanId, dstVlanId, maxFePerTick));
            }

            @Override
            public void onRunRouteTrace(long srcDeviceNodeId, long dstDeviceNodeId, String operation, String itemId) {
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.requestRouteTrace(
                        srcDeviceNodeId,
                        dstDeviceNodeId,
                        BeyondOsControlPlaneBinder.permissionBitForOperation(operation),
                        0,
                        itemId == null ? "" : itemId.trim()));
            }
        };
    }

    private WirelessDesktopAppView.Listener createWirelessListener() {
        return new WirelessDesktopAppView.Listener() {
            @Override
            public void onToggleDimRelay(long apDeviceNodeId, boolean enabled) {
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.toggleApDimRelay(apDeviceNodeId, enabled));
            }

            @Override
            public void onSaveSsid(long apDeviceNodeId, WirelessDesktopAppView.SsidEntry ssid) {
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.upsertSsid(
                        ssid.ssidId(), apDeviceNodeId, ssid.ssidName(), ssid.vlanId(),
                        ssid.maxBandwidthMbps(), ssid.passcodeOptional(), ssid.enabled()));
            }

            @Override
            public void onDeleteSsid(long apDeviceNodeId, int ssidId) {
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.deleteSsid(ssidId));
            }

            @Override
            public void onToggleSsidEnabled(long apDeviceNodeId, int ssidId, boolean enabled) {
                if (TerminalScreen.this.controlPlaneDelta == null) {
                    return;
                }
                for (ControlPlaneDeltaPayload.SsidEntry s : TerminalScreen.this.controlPlaneDelta.ssids()) {
                    if (s.ssidId() == ssidId) {
                        ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.upsertSsid(
                                s.ssidId(), s.apDeviceNodeId(), s.ssidName(), s.vlanId(),
                                s.maxBandwidthMbps(), "", enabled));
                        return;
                    }
                }
            }

            @Override
            public void onScanNearbyWifi() {
                ClientPacketDistributor.sendToServer(
                        ControlPlaneActionPayload.scanNearbySsids(TerminalScreen.this.pendingWirelessPasscode));
            }

            @Override
            public void onConnectWifi(long apDeviceNodeId, int ssidId, String ssidName, String passcode) {
                TerminalScreen.this.pendingWirelessPasscode = (passcode == null) ? "" : passcode;
                String clientName = (TerminalScreen.this.minecraft != null && TerminalScreen.this.minecraft.player != null)
                        ? TerminalScreen.this.minecraft.player.getName().getString()
                        : "wireless_terminal";
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.connectWirelessClient(
                        ssidId, TerminalScreen.this.pendingWirelessPasscode, clientName));
            }

            @Override
            public void onDisconnectTerminal() {
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.disconnectWirelessClient(0L));
            }

            @Override
            public void onDisconnectClient(long clientSessionId, long apDeviceNodeId) {
                ClientPacketDistributor.sendToServer(ControlPlaneActionPayload.disconnectWirelessClient(clientSessionId));
            }
        };
    }

    public void applyStorageDelta(TerminalStorageDeltaPayload payload) {
        this.storageDelta = payload;
        applyHeader(payload.header());

        this.allStorageItems.clear();
        for (TerminalStorageDeltaPayload.StorageEntryView e : payload.entries()) {
            ItemStack icon = resolveIcon(e.resourceKind(), e.resourceId(), e.itemTemplate().orElse(null));
            String name = resolveDisplayName(e.resourceKind(), e.resourceId(), icon);
            List<String> tagsLower = resolveTagsLower(e.resourceKind(), e.resourceId(), icon);
            List<Component> rawTip = buildStorageTooltip(e, icon, name);
            List<String> tipLower = new ArrayList<>(rawTip.size());
            for (Component c : rawTip) {
                tipLower.add(c.getString().toLowerCase(Locale.ROOT));
            }
            String countLabel;
            if (e.amount() <= 0L && e.craftable()) {
                countLabel = "+";
            } else if (e.resourceKind() == ResourceKind.FLUID) {
                countLabel = compactFluidShort(e.amount());
            } else {
                countLabel = UiNumberFormatter.formatCompact(e.amount());
            }
            this.allStorageItems.add(new CachedStorageItem(
                    e, icon, name, name.toLowerCase(Locale.ROOT), countLabel, tagsLower, tipLower, rawTip
            ));
        }
        applyStorageFilterAndSort();

        long iUsed = payload.itemUsed();
        long iCap = payload.itemCapacity();
        this.itemBarRatio = (iCap > 0L) ? Math.min(1.0, (double) iUsed / iCap) : 0.0;
        this.itemBarLabel = UiNumberFormatter.formatCompact(iUsed) + "/" + UiNumberFormatter.formatCompact(iCap);
        this.itemBarPct = Math.round(this.itemBarRatio * 100.0) + "%";
        this.itemBarColor = this.itemBarRatio > 0.9 ? UiTokens.STATUS_CRIMSON
                : (this.itemBarRatio > 0.8 ? UiTokens.STATUS_AMBER : UiTokens.ACCENT_CYAN);

        long fUsed = payload.fluidUsed();
        long fCap = payload.fluidCapacity();
        this.fluidBarRatio = (fCap > 0L) ? Math.min(1.0, (double) fUsed / fCap) : 0.0;
        this.fluidBarLabel = compactFluidShort(fUsed) + "/" + compactFluidShort(fCap);
        this.fluidBarPct = Math.round(this.fluidBarRatio * 100.0) + "%";
        this.fluidBarColor = this.fluidBarRatio > 0.9 ? UiTokens.STATUS_CRIMSON
                : (this.fluidBarRatio > 0.8 ? UiTokens.STATUS_AMBER : UiTokens.STATUS_EMERALD);

        long totalSub = payload.totalBwSubUnitsPerTick() > 0L ? payload.totalBwSubUnitsPerTick() : payload.currentBwSubUnits();
        long maxSub = payload.maxBwSubUnitsPerTick() > 0L ? payload.maxBwSubUnitsPerTick() : payload.maxBwSubUnits();
        long bwUsed = totalSub / CoreConstants.SUB_UNITS_PER_BW;
        long bwMax = maxSub / CoreConstants.SUB_UNITS_PER_BW;
        this.stgSwitchBwRatio = (bwMax > 0L) ? Math.min(1.0, (double) bwUsed / bwMax) : 0.0;
        this.stgSwitchBwVal = UiNumberFormatter.formatCompact(bwUsed) + "/" + UiNumberFormatter.formatCompact(bwMax);

        long inBwPerTick = payload.ingressBwSubUnitsPerTick() / CoreConstants.SUB_UNITS_PER_BW;
        long outBwPerTick = payload.egressBwSubUnitsPerTick() / CoreConstants.SUB_UNITS_PER_BW;
        this.stgInBwLine = this.lblInPrefix + ": " + UiNumberFormatter.formatCompact(inBwPerTick)
                + "/t (" + UiNumberFormatter.formatCompact(inBwPerTick * 20L) + "/s)";
        this.stgOutBwLine = this.lblOutPrefix + ": " + UiNumberFormatter.formatCompact(outBwPerTick)
                + "/t (" + UiNumberFormatter.formatCompact(outBwPerTick * 20L) + "/s)";

        long drvUsed = payload.driveBwUsedSubUnitsPerTick() / CoreConstants.SUB_UNITS_PER_BW;
        long drvCap = payload.driveBwCapacitySubUnitsPerTick() / CoreConstants.SUB_UNITS_PER_BW;
        this.stgDriveBwRatio = (drvCap > 0L) ? Math.min(1.0, (double) drvUsed / drvCap) : 0.0;
        this.stgDriveBwVal = UiNumberFormatter.formatCompact(drvUsed) + "/" + UiNumberFormatter.formatCompact(drvCap);

        this.cachedMiniJobs.clear();
        if (!payload.miniJobs().isEmpty()) {
            for (TerminalStorageDeltaPayload.MiniJobEntry m : payload.miniJobs()) {
                String pct = Math.clamp(m.progressPercent(), 0, 100) + "%";
                int pw = this.font.width(pct);
                String name = clipToWidth(m.label(), Math.max(20, STG_STATS_W - 18 - pw));
                int color = (m.progressPercent() >= 100) ? UiTokens.STATUS_EMERALD : UiTokens.ACCENT_CYAN;
                this.cachedMiniJobs.add(new CachedMiniJob(m.jobId(), name, pct, color));
            }
        } else {
            for (TerminalStorageDeltaPayload.RecentJobSummary r : payload.recentJobs()) {
                String pct = r.progressPercent() + "%";
                int pw = this.font.width(pct);
                ItemStack icon = resolveIcon(r.targetKind(), r.targetId(), null);
                String name = clipToWidth(resolveDisplayName(r.targetKind(), r.targetId(), icon),
                        Math.max(20, STG_STATS_W - 18 - pw));
                int color = switch (r.status()) {
                    case JobStatus.COMPLETED -> UiTokens.STATUS_EMERALD;
                    case JobStatus.CANCELLED, JobStatus.POWER_PAUSED -> UiTokens.STATUS_CRIMSON;
                    case JobStatus.CHUNK_PAUSED -> UiTokens.STATUS_AMBER;
                    default -> UiTokens.ACCENT_CYAN;
                };
                this.cachedMiniJobs.add(new CachedMiniJob(r.jobId(), name, pct, color));
            }
        }
    }

    private void applyStorageFilterAndSort() {
        this.filteredStorageItems.clear();
        for (CachedStorageItem item : this.allStorageItems) {
            TerminalStorageDeltaPayload.StorageEntryView e = item.entry;
            if (this.storageFilterKind == FILTER_ITEMS && e.resourceKind() != ResourceKind.ITEM) {
                continue;
            }
            if (this.storageFilterKind == FILTER_FLUIDS && e.resourceKind() != ResourceKind.FLUID) {
                continue;
            }
            boolean hasSearchQuery = !this.storageCompiledQuery.isEmpty();
            if (!TerminalSearchFilter.matchesViewMode(this.storageView, e.amount(), e.craftable(), hasSearchQuery)) {
                continue;
            }
            if (!this.storageCompiledQuery.matches(e.resourceId(), item.nameLower, item.tagsLower, item.tooltipLower)) {
                continue;
            }
            this.filteredStorageItems.add(item);
        }
        switch (this.storageSort) {
            case SORT_NAME -> this.filteredStorageItems.sort(Comparator.comparing(c -> c.nameLower));
            case SORT_TYPE -> this.filteredStorageItems.sort(Comparator
                    .comparingInt((CachedStorageItem c) -> c.entry.resourceKind())
                    .thenComparing(c -> c.nameLower));
            default -> this.filteredStorageItems.sort(Comparator
                    .comparingLong((CachedStorageItem c) -> c.entry.amount()).reversed()
                    .thenComparing(c -> c.nameLower));
        }
        int maxScroll = Math.max(0, (this.filteredStorageItems.size() + GRID_COLS - 1) / GRID_COLS - GRID_ROWS);
        this.storageScrollRow = Math.clamp(this.storageScrollRow, 0, maxScroll);
    }

    public void applyComputeDelta(TerminalComputeDeltaPayload payload) {
        this.computeDelta = payload;
        applyHeader(payload.header());

        long allocCpu = (long) payload.allocatedHighClock() + payload.allocatedManyCore();
        long totalCpu = (long) payload.totalHighClock() + payload.totalManyCore();
        this.cpuTotalLabel = UiNumberFormatter.formatCompact(allocCpu) + " / " + UiNumberFormatter.formatCompact(totalCpu);
        this.cpuBarRatio = (totalCpu > 0L) ? Math.min(1.0, (double) allocCpu / totalCpu) : 0.0;
        this.cpuHcLine = clipToWidth("HC: " + UiNumberFormatter.formatCompact(payload.allocatedHighClock())
                + "/" + UiNumberFormatter.formatCompact(payload.totalHighClock())
                + " (" + payload.bestHighClockStepTicks() + "t)", CARD_W - 10);
        this.cpuMcLine = clipToWidth("MC: " + UiNumberFormatter.formatCompact(payload.allocatedManyCore())
                + "/" + UiNumberFormatter.formatCompact(payload.totalManyCore())
                + " (" + payload.bestManyCoreStepTicks() + "t)", CARD_W - 10);

        long totRam = payload.totalRamMb();
        long actRam = payload.activePlanRamMb();
        long pinRam = payload.pinnedPlanRamMb();
        long krnRam = payload.loadedKernelRamMb();
        long usedRam = actRam + pinRam + krnRam;
        long freeRam = Math.max(0L, totRam - usedRam);
        this.ramOvercommitted = payload.overcommitted();
        this.ramTotalLabel = UiNumberFormatter.formatRamPairCompact(usedRam, totRam);
        long denom = Math.max(1L, Math.max(totRam, usedRam));
        this.ramActiveRatio = (double) actRam / denom;
        this.ramPinnedRatio = (double) pinRam / denom;
        this.ramKernelRatio = (double) krnRam / denom;
        this.ramLegendLine = "A:" + UiNumberFormatter.formatRamMb(actRam)
                + " P:" + UiNumberFormatter.formatRamMb(pinRam)
                + " K:" + UiNumberFormatter.formatRamMb(krnRam);
        this.ramTooltip = List.of(
                Component.translatable("beyondstorage.ui.terminal.ram.tip_active", UiNumberFormatter.formatRamMbSpaced(actRam))
                        .withColor(RAM_COLOR_ACTIVE),
                Component.translatable("beyondstorage.ui.terminal.ram.tip_pinned", UiNumberFormatter.formatRamMbSpaced(pinRam))
                        .withColor(RAM_COLOR_PINNED),
                Component.translatable("beyondstorage.ui.terminal.ram.tip_kernel", UiNumberFormatter.formatRamMbSpaced(krnRam))
                        .withColor(RAM_COLOR_KERNEL),
                Component.translatable("beyondstorage.ui.terminal.ram.tip_free",
                                UiNumberFormatter.formatRamMbSpaced(freeRam), UiNumberFormatter.formatRamMbSpaced(totRam))
                        .withColor(this.ramOvercommitted ? UiTokens.STATUS_CRIMSON : UiTokens.TEXT_SECONDARY)
        );

        this.gpuQueueLabel = "Q: " + UiNumberFormatter.formatCompact(payload.activeCompileQueueSize());
        this.gpuBatchLabel = UiNumberFormatter.formatBatchMultiplier(payload.effectiveBatchMultiplier());
        this.gpuGcuLabel = UiNumberFormatter.formatCompact(payload.effectiveGcuPerSec()) + " GCU/s";
        this.gpuNodesLabel = "Max: " + UiNumberFormatter.formatCompact(payload.maxGraphNodes());

        this.cachedActiveJobs.clear();
        for (TerminalComputeDeltaPayload.ActiveJobView j : payload.activeJobs()) {
            ItemStack icon = resolveIcon(j.targetKind(), j.targetId(), null);
            String name = clipToWidth(resolveDisplayName(j.targetKind(), j.targetId(), icon)
                    + " ×" + UiNumberFormatter.formatCompact(j.targetAmount()), 108);
            String eta = clipToWidth(UiNumberFormatter.formatDurationTicks(j.etaTicks()), 34);
            int cores = Math.max(1, j.activeCores());
            String computeInfo = (j.allocatedRamMb() > 0L)
                    ? clipToWidth(cores + "C " + UiNumberFormatter.formatRamMb(j.allocatedRamMb()), 66)
                    : clipToWidth(cores + "C V:" + j.virtualNodeCount() + " E:" + j.externalNodeCount(), 66);
            int computeColor = (cores > 1) ? UiTokens.ACCENT_CYAN : UiTokens.TEXT_SECONDARY;
            String badge;
            int badgeColor;
            if (j.status() == JobStatus.CHUNK_PAUSED) {
                badge = I18n.get("beyondstorage.ui.terminal.job_chunk_paused");
                badgeColor = UiTokens.STATUS_AMBER;
            } else if (j.status() == JobStatus.POWER_PAUSED) {
                badge = I18n.get("beyondstorage.ui.terminal.job_power_paused");
                badgeColor = UiTokens.STATUS_CRIMSON;
            } else {
                badge = I18n.get("beyondstorage.ui.terminal.job_running");
                badgeColor = UiTokens.ACCENT_CYAN;
            }
            this.cachedActiveJobs.add(new CachedActiveJob(
                    j.jobId(), icon, name, j.progress(), eta, computeInfo, computeColor, badge, badgeColor
            ));
        }
        this.jobsScroll = Math.clamp(this.jobsScroll, 0, Math.max(0, this.cachedActiveJobs.size() - JOBS_VISIBLE));

        this.cachedCompletedJobs.clear();
        for (TerminalComputeDeltaPayload.RecentJobView r : payload.recentJobs()) {
            ItemStack icon = resolveIcon(r.resourceKind(), r.outputId(), null);
            String qty = (r.resourceKind() == ResourceKind.FLUID)
                    ? UiNumberFormatter.formatBucketsFromMb(r.targetAmount())
                    : ("×" + UiNumberFormatter.formatCompact(r.targetAmount()));
            String name = clipToWidth(resolveDisplayName(r.resourceKind(), r.outputId(), icon) + " " + qty, 176);
            boolean completed = (r.finalStatus() == JobStatus.COMPLETED);
            String badge = completed ? this.lblJobDoneBadge : this.lblJobCancelBadge;
            int badgeColor = completed ? UiTokens.STATUS_EMERALD : UiTokens.STATUS_AMBER;
            String duration = UiNumberFormatter.formatJobElapsedTicks(r.elapsedTicks());
            this.cachedCompletedJobs.add(new CachedCompletedJob(r.jobId(), icon, name, badge, badgeColor, duration));
        }
        this.recentJobsScroll = Math.clamp(this.recentJobsScroll, 0, Math.max(0, this.cachedCompletedJobs.size() - RECENT_VISIBLE));

        this.cachedPinnedPlans.clear();
        for (TerminalComputeDeltaPayload.PinnedPlanView p : payload.pinnedPlans()) {
            ItemStack icon = resolveIcon(p.targetKind(), p.targetId(), null);
            String name = clipToWidth(resolveDisplayName(p.targetKind(), p.targetId(), icon)
                    + " ×" + UiNumberFormatter.formatCompact(p.targetAmount()), 130);
            String ram = UiNumberFormatter.formatRamMb(p.ramMb());
            boolean valid = (p.validity() == PlanValidity.VALID);
            String badge = valid
                    ? I18n.get("beyondstorage.ui.terminal.pin_valid")
                    : I18n.get("beyondstorage.ui.terminal.pin_stale");
            int badgeColor = valid ? UiTokens.STATUS_EMERALD : UiTokens.STATUS_AMBER;
            List<Component> staleTip = valid ? List.of() : List.of(
                    Component.translatable(p.validity() == PlanValidity.STALE_KERNEL_CHANGED
                                    ? "beyondstorage.ui.terminal.pin_stale_kernel"
                                    : "beyondstorage.ui.terminal.pin_stale_recipe")
                            .withColor(UiTokens.STATUS_AMBER)
            );
            this.cachedPinnedPlans.add(new CachedPinnedPlan(
                    p.planId(), icon, name, ram, badge, badgeColor, valid && this.header.powered(), staleTip
            ));
        }
        this.pinsScroll = Math.clamp(this.pinsScroll, 0, Math.max(0, this.cachedPinnedPlans.size() - PINS_VISIBLE));
    }

    public void applyTopologyDelta(TerminalTopologyDeltaPayload payload) {
        this.topologyDelta = payload;
        applyHeader(payload.header());
        this.telemetryView.setSnapshot(BeyondOsControlPlaneBinder.toTelemetrySnapshot(this.controlPlaneDelta, payload));

        this.topoPortsVal = UiNumberFormatter.formatCompact(payload.portsUsed())
                + " / " + UiNumberFormatter.formatCompact(payload.portsProvided());
        this.topoPortsColor = (payload.portsUsed() > payload.portsProvided())
                ? UiTokens.STATUS_CRIMSON : UiTokens.STATUS_EMERALD;
        this.topoPortsLine1 = clipToWidth("L:" + payload.rackLinkPorts()
                + " S:" + payload.serverPorts()
                + " G:" + payload.gateCount()
                + " T:" + payload.terminalCount(), TOPO_PORT_W - 8);
        String benchSeg = payload.serverBenchCount() > 0 ? (" B:" + payload.serverBenchCount()) : "";
        this.topoPortsLine2 = clipToWidth("AP:" + payload.accessPointCount()
                + " E:" + payload.extractorCount()
                + " Res:" + payload.researchBayCount()
                + benchSeg, TOPO_PORT_W - 8);

        long totalSub = payload.totalBwSubUnitsPerTick() > 0L ? payload.totalBwSubUnitsPerTick() : payload.currentBwSubUnits();
        long maxSub = payload.maxBwSubUnitsPerTick() > 0L ? payload.maxBwSubUnitsPerTick() : payload.maxBwSubUnits();
        long bwUsed = totalSub / CoreConstants.SUB_UNITS_PER_BW;
        long bwMax = maxSub / CoreConstants.SUB_UNITS_PER_BW;
        long bwIn = payload.ingressBwSubUnitsPerTick() / CoreConstants.SUB_UNITS_PER_BW;
        long bwOut = payload.egressBwSubUnitsPerTick() / CoreConstants.SUB_UNITS_PER_BW;
        long drvUsed = payload.driveBwUsedSubUnitsPerTick() / CoreConstants.SUB_UNITS_PER_BW;
        long drvCap = payload.driveBwCapacitySubUnitsPerTick() / CoreConstants.SUB_UNITS_PER_BW;
        this.topoBwRatio = (bwMax > 0L) ? Math.min(1.0, (double) bwUsed / bwMax) : 0.0;
        this.topoBwTotalLine = UiNumberFormatter.formatCompact(bwUsed) + "/" + UiNumberFormatter.formatCompact(bwMax) + " BW/t";
        this.topoBwInOutLine = this.lblInPrefix + ":" + UiNumberFormatter.formatCompact(bwIn)
                + " · " + this.lblOutPrefix + ":" + UiNumberFormatter.formatCompact(bwOut);
        this.topoDriveBwLine = "DRV: " + UiNumberFormatter.formatCompact(drvUsed)
                + "/" + UiNumberFormatter.formatCompact(drvCap);

        if (payload.creativePowered()) {
            this.topoFeStatus = I18n.get("beyondstorage.ui.rack.badge_creative");
            this.topoFeColor = UiTokens.CREATIVE_VIOLET;
        } else if (!payload.header().powered()) {
            this.topoFeStatus = I18n.get("beyondstorage.ui.rack.badge_unpowered");
            this.topoFeColor = UiTokens.STATUS_CRIMSON;
        } else if (payload.upsDischarging()) {
            this.topoFeStatus = I18n.get("beyondstorage.ui.rack.badge_ups_discharge");
            this.topoFeColor = UiTokens.STATUS_AMBER;
        } else {
            this.topoFeStatus = "OK";
            this.topoFeColor = UiTokens.STATUS_EMERALD;
        }
        this.topoFeDemand = UiNumberFormatter.formatCompact(payload.feDemandPerTick()) + " FE/t";
        this.topoUpsLabel = payload.creativePowered() && payload.upsCapacityFe() <= 0L
                ? I18n.get("beyondstorage.ui.power.infinite")
                : UiNumberFormatter.formatFeShortPair(payload.storedFe(), payload.upsCapacityFe());
        this.topoAutonomyLabel = "UPS: " + (payload.creativePowered()
                ? "∞"
                : UiNumberFormatter.formatDurationTicks(payload.autonomyTicks()));

        this.cachedRacks.clear();
        boolean powered = payload.header().powered();
        for (TerminalTopologyDeltaPayload.RackHealthView r : payload.racks()) {
            int tier = r.urgencyTier(powered);
            int color = switch (tier) {
                case TerminalTopologyDeltaPayload.RackHealthView.URGENCY_CRITICAL -> UiTokens.STATUS_CRIMSON;
                case TerminalTopologyDeltaPayload.RackHealthView.URGENCY_WARNING -> UiTokens.STATUS_AMBER;
                default -> UiTokens.ACCENT_CYAN;
            };
            String mode = switch (r.coolingMode()) {
                case CoolingMode.FLUID -> "FLUID";
                case CoolingMode.AIR -> "AIR";
                default -> "OFF";
            };
            String role = r.anchorHost() ? "[HOST]" : "[FLW]";
            String beaconLabel = "Rack #" + r.rackId();
            String line1 = clipToWidth("#" + r.rackId() + " " + role + "  " + r.usedU() + "/16U", RACKS_PANEL_W - 44);
            int effPct = (int) Math.clamp(Math.round(r.efficiency() * 100.0), 0L, 100L);
            String towerTag = r.hasCoolingTower() ? (r.activeCoolingTower() ? " ACT" : " PAS") : "";
            String line2 = clipToWidth(r.currentHeatHu() + "/" + r.coolingCapacityHu()
                    + " HU · " + effPct + "% · " + mode + towerTag, RACKS_PANEL_W - 16);
            List<Component> tip = List.of(
                    Component.literal("Rack #" + r.rackId() + " " + role).withColor(color),
                    Component.literal("Pos: " + r.pos().getX() + ", " + r.pos().getY() + ", " + r.pos().getZ())
                            .withColor(UiTokens.TEXT_PRIMARY),
                    Component.literal("Heat Idle/Cur/Max: " + r.idleHeatHu() + " / " + r.currentHeatHu() + " / " + r.maxHeatHu() + " HU")
                            .withColor(UiTokens.TEXT_SECONDARY),
                    Component.literal("Cooling: " + r.coolingCapacityHu() + " HU (" + mode
                                    + (r.hasCoolingTower() ? (r.activeCoolingTower() ? ", Active Tower" : ", Cooling Tower") : ", Internal") + ")")
                            .withColor(UiTokens.TEXT_SECONDARY)
            );
            this.cachedRacks.add(new CachedRackHealth(r.pos(), beaconLabel, line1, line2, color, tip));
        }
        this.racksScroll = Math.clamp(this.racksScroll, 0, Math.max(0, this.cachedRacks.size() - RACKS_VISIBLE));

        this.cachedServers.clear();
        for (TerminalTopologyDeltaPayload.ServerUtilizationView s : payload.servers()) {
            int baseU = Byte.toUnsignedInt(s.baseU());
            int heightU = Math.max(1, Byte.toUnsignedInt(s.heightU()));
            int topU = baseU + heightU - 1;
            String uSpan = (heightU == 1) ? ("U" + (baseU + 1)) : ("U" + (baseU + 1) + "..U" + (topU + 1));
            String slotTag = "R#" + s.rackId() + " " + uSpan;
            String titleLine = clipToWidth(s.label() + " · " + slotTag, RACKS_PANEL_W - 44);
            String beaconLabel = s.label() + " (" + slotTag + ")";

            long sBwUsed = s.driveBwUsedSubUnits() / CoreConstants.SUB_UNITS_PER_BW;
            long sBwCap = s.driveBwCapSubUnits() / CoreConstants.SUB_UNITS_PER_BW;
            double bwRatio = (s.driveBwCapSubUnits() > 0L)
                    ? Math.clamp((double) s.driveBwUsedSubUnits() / (double) s.driveBwCapSubUnits(), 0.0, 1.0)
                    : 0.0;
            int bwPct = (int) Math.round(bwRatio * 100.0);
            double fillRatio = (s.storageCap() > 0L)
                    ? Math.clamp((double) s.storageUsed() / (double) s.storageCap(), 0.0, 1.0)
                    : 0.0;
            int fillPct = (int) Math.round(fillRatio * 100.0);

            int barColor = bwRatio >= 0.9 ? UiTokens.STATUS_CRIMSON
                    : (bwRatio >= 0.7 ? UiTokens.STATUS_AMBER : UiTokens.ACCENT_CYAN);
            String metricsLine = clipToWidth(
                    UiNumberFormatter.formatCompact(sBwUsed) + "/" + UiNumberFormatter.formatCompact(sBwCap)
                            + " (" + bwPct + "%) · Fill " + fillPct + "% · " + s.currentHeatHu() + "HU",
                    RACKS_PANEL_W - 60
            );
            List<Component> tip = List.of(
                    Component.literal(beaconLabel).withColor(UiTokens.ACCENT_CYAN),
                    Component.literal("Pos: " + s.rackPos().getX() + ", " + s.rackPos().getY() + ", " + s.rackPos().getZ())
                            .withColor(UiTokens.TEXT_PRIMARY),
                    Component.literal("Drive BW: " + UiNumberFormatter.formatCompact(sBwUsed) + " / "
                            + UiNumberFormatter.formatCompact(sBwCap) + " BW/t (" + bwPct + "%)")
                            .withColor(barColor),
                    Component.literal("Storage: " + UiNumberFormatter.formatCompact(s.storageUsed()) + " / "
                            + UiNumberFormatter.formatCompact(s.storageCap()) + " (" + fillPct + "%) · Heat: "
                            + s.currentHeatHu() + "/" + s.maxHeatHu() + " HU")
                            .withColor(UiTokens.TEXT_SECONDARY)
            );
            this.cachedServers.add(new CachedServerUtil(
                    s, baseU, heightU, beaconLabel, titleLine, metricsLine, bwRatio, barColor, tip
            ));
        }
        this.serversScroll = Math.clamp(this.serversScroll, 0, Math.max(0, this.cachedServers.size() - SERVERS_VISIBLE));

        this.cachedSubnets.clear();
        for (TerminalTopologyDeltaPayload.SubnetView s : payload.subnets()) {
            String title = "#" + s.mainNetworkId() + " ↔ #" + s.subNetworkId();
            String hopText = s.cycleBlocked()
                    ? I18n.get("beyondstorage.ui.router.badge_cycle_blocked")
                    : ("HOP: " + s.hopDepth() + " — OK");
            int hopColor = s.cycleBlocked() ? UiTokens.STATUS_CRIMSON : UiTokens.STATUS_EMERALD;
            long bw = s.lastTransferredSubUnits() / CoreConstants.SUB_UNITS_PER_BW;
            String feTxt = s.feBridgeEnabled()
                    ? (s.maxFeBridgePerTick() > 0L ? ("FE:" + UiNumberFormatter.formatCompact(s.maxFeBridgePerTick())) : "FE:∞")
                    : "FE:OFF";
            String detail = "IN:" + s.inboundRuleCount() + " OUT:" + s.outboundRuleCount()
                    + " · " + feTxt + " · " + bw + " BW/t";
            this.cachedSubnets.add(new CachedSubnet(s.routerId(), title, hopText, hopColor, clipToWidth(detail, SUBNETS_PANEL_W - 10)));
        }
        this.subnetsScroll = Math.clamp(this.subnetsScroll, 0, Math.max(0, this.cachedSubnets.size() - SUBNETS_VISIBLE));
    }

    public void applyRecipesDelta(TerminalRecipesDeltaPayload payload) {
        this.recipesDelta = payload;
        applyHeader(payload.header());

        this.allRecipes.clear();
        for (TerminalRecipesDeltaPayload.RecipeView r : payload.recipes()) {
            ItemStack icon = resolveIcon(r.outputKind(), r.outputId(), null);
            String outName = resolveDisplayName(r.outputKind(), r.outputId(), icon);
            String outCol = clipToWidth(outName + " ×" + r.outputAmount(), 106);
            String modeLabel;
            int modeColor;
            if (r.executionKind() == NodeExecutionKind.VIRTUAL_SYSTEMIC) {
                modeLabel = "SYSTEMIC";
                modeColor = UiTokens.ACCENT_CYAN;
            } else if (r.executionKind() == NodeExecutionKind.VIRTUAL_EMULATED) {
                modeLabel = "VIRTUAL S" + Math.max(1, r.researchStage());
                modeColor = UiTokens.STATUS_EMERALD;
            } else {
                modeLabel = "EXTERNAL";
                modeColor = UiTokens.STATUS_AMBER;
            }
            boolean scaled = r.coresRequired() > r.baseCores();
            String cpuTxt = UiNumberFormatter.formatCompact(r.coresRequired()) + (scaled ? "^" : "");
            List<Component> cpuTip = scaled
                    ? List.of(Component.translatable("beyondstorage.ui.terminal.recipe_cpu_scaled",
                            r.baseCores(), r.coresRequired()).withColor(UiTokens.STATUS_AMBER))
                    : List.of();
            String feTxt = UiNumberFormatter.formatCompact(r.effectiveFeCost());
            String formattedSource = localizeSourceLabel(r.sourceLabel());
            String srcClip = clipToWidth(formattedSource, 70);
            String searchHaystack = (outName + " " + r.outputId() + " " + modeLabel + " " + formattedSource)
                    .toLowerCase(Locale.ROOT);
            this.allRecipes.add(new CachedRecipeRow(
                    r, icon, outName, outCol, modeLabel, modeColor, cpuTxt, scaled, cpuTip, feTxt, srcClip, searchHaystack
            ));
        }
        applyRecipeFilter();
    }

    private static String localizeSourceLabel(String rawSource) {
        String suffix = " (No Gate)";
        if (rawSource.endsWith(suffix) && I18n.exists("beyondstorage.ui.terminal.no_gate_named")) {
            String machine = rawSource.substring(0, rawSource.length() - suffix.length());
            return I18n.get("beyondstorage.ui.terminal.no_gate_named", machine);
        }
        return rawSource;
    }

    private void applyRecipeFilter() {
        this.filteredRecipes.clear();
        String q = this.recipeSearchText.trim().toLowerCase(Locale.ROOT);
        for (CachedRecipeRow row : this.allRecipes) {
            byte ek = row.view.executionKind();
            if (this.recipeFilterKind == REC_FILTER_SYSTEMIC && ek != NodeExecutionKind.VIRTUAL_SYSTEMIC) {
                continue;
            }
            if (this.recipeFilterKind == REC_FILTER_VIRTUAL && ek != NodeExecutionKind.VIRTUAL_EMULATED) {
                continue;
            }
            if (this.recipeFilterKind == REC_FILTER_EXTERNAL && ek != NodeExecutionKind.EXTERNAL_GATE) {
                continue;
            }
            if (!q.isEmpty() && !row.searchHaystack.contains(q)) {
                continue;
            }
            this.filteredRecipes.add(row);
        }
        this.recipeCountLabel = String.valueOf(this.filteredRecipes.size());
        this.recipesScroll = Math.clamp(this.recipesScroll, 0, Math.max(0, this.filteredRecipes.size() - REC_VISIBLE));
    }

    public void applyPlanPreview(TerminalPlanPreviewPayload payload) {
        if (!this.modalOpen || payload.targetKey() != this.modalTargetKey) {
            return;
        }
        this.planPreview = payload;
        this.modalMaterials.clear();
        for (TerminalPlanPreviewPayload.PlanMaterialLine m : payload.materials()) {
            ItemStack icon = resolveIcon(m.kind(), m.resourceId(), null);
            String name = clipToWidth(resolveDisplayName(m.kind(), m.resourceId(), icon), 130);
            String reqStr = (m.kind() == ResourceKind.FLUID)
                    ? UiNumberFormatter.formatBucketsFromMb(m.required())
                    : UiNumberFormatter.formatCompact(m.required());
            String availStr = (m.kind() == ResourceKind.FLUID)
                    ? UiNumberFormatter.formatBucketsFromMb(m.available())
                    : UiNumberFormatter.formatCompact(m.available());
            String qtyLine;
            int color;
            if (m.missing() > 0L) {
                String missStr = (m.kind() == ResourceKind.FLUID)
                        ? UiNumberFormatter.formatBucketsFromMb(m.missing())
                        : UiNumberFormatter.formatCompact(m.missing());
                qtyLine = availStr + "/" + reqStr + " (-" + missStr + ")";
                color = UiTokens.STATUS_CRIMSON;
            } else {
                qtyLine = availStr + "/" + reqStr;
                color = UiTokens.STATUS_EMERALD;
            }
            this.modalMaterials.add(new CachedMaterialLine(icon, name, qtyLine, color));
        }
        this.modalMatScroll = Math.clamp(this.modalMatScroll, 0, Math.max(0, this.modalMaterials.size() - MAT_VISIBLE));

        if (payload.state() == TerminalPlanPreviewPayload.STATE_QUEUED
                || payload.state() == TerminalPlanPreviewPayload.STATE_COMPILING) {
            this.modalStatusText = I18n.get("beyondstorage.ui.terminal.modal.compiling", payload.progressNodes());
            this.modalStatusColor = UiTokens.ACCENT_CYAN;
            this.modalCanStart = false;
            this.modalCanPin = false;
            this.modalErrorReason = "";
        } else if (payload.state() == TerminalPlanPreviewPayload.STATE_READY && payload.compileStatus() == CompileStatus.OK) {
            this.modalStatusText = payload.fromPinnedCache() ? this.lblModalPinnedFast : this.lblModalReady;
            this.modalStatusColor = UiTokens.STATUS_EMERALD;
            this.modalCanPin = !payload.fromPinnedCache() && payload.requestId() > 0L;
            if (!payload.powered()) {
                this.modalCanStart = false;
                this.modalErrorReason = I18n.get("beyondstorage.ui.rack.badge_unpowered");
            } else {
                this.modalCanStart = true;
                this.modalErrorReason = "";
            }
        } else {
            this.modalStatusText = this.lblModalFailed;
            this.modalStatusColor = UiTokens.STATUS_CRIMSON;
            this.modalCanStart = false;
            this.modalCanPin = false;
            this.modalErrorReason = translateCompileStatus(payload.compileStatus(), payload.powered());
        }

        this.modalSummaryLine = "ETA:" + UiNumberFormatter.formatDurationTicks(payload.estimatedTotalTicks())
                + " · CPU:" + UiNumberFormatter.formatCompact(payload.peakCoresRequired())
                + " · RAM:" + UiNumberFormatter.formatRamMb(payload.totalRamMb())
                + " · FE:" + UiNumberFormatter.formatCompact(payload.totalFeCost())
                + " · V:" + payload.virtualNodes() + " E:" + payload.externalNodes();

        long pinNeeded = payload.fromPinnedCache() ? payload.totalRamMb() : (payload.totalRamMb() * 2L);
        if (payload.totalRamMb() > 0L && payload.freeRamMb() < pinNeeded) {
            this.modalPinHint = I18n.get("beyondstorage.ui.terminal.modal.pin_ram_low",
                    UiNumberFormatter.formatRamMb(payload.freeRamMb()));
            this.modalPinHintColor = UiTokens.STATUS_AMBER;
        } else {
            this.modalPinHint = I18n.get("beyondstorage.ui.terminal.modal.pin_ram_free",
                    UiNumberFormatter.formatRamMb(payload.freeRamMb()));
            this.modalPinHintColor = UiTokens.TEXT_SECONDARY;
        }
    }

    private String translateCompileStatus(byte status, boolean powered) {
        if (!powered) {
            return I18n.get("beyondstorage.ui.rack.badge_unpowered");
        }
        String key = switch (status) {
            case CompileStatus.MISSING_RAW_MATERIALS -> "beyondstorage.ui.terminal.err.missing_raw";
            case CompileStatus.INSUFFICIENT_RAM -> "beyondstorage.ui.terminal.err.insufficient_ram";
            case CompileStatus.CYCLE_DETECTED -> "beyondstorage.ui.terminal.err.cycle_detected";
            case CompileStatus.POSITIVE_DUPE_CYCLE -> "beyondstorage.ui.terminal.err.positive_dupe_cycle";
            case CompileStatus.EXCEEDS_GPU_NODE_LIMIT -> "beyondstorage.ui.terminal.err.exceeds_gpu_limit";
            case CompileStatus.NO_GPU_AVAILABLE -> "beyondstorage.ui.terminal.err.no_gpu";
            case CompileStatus.NO_EXTERNAL_GATE -> "beyondstorage.ui.terminal.err.no_external_gate";
            case CompileStatus.INVALID_AMOUNT -> "beyondstorage.ui.terminal.err.invalid_amount";
            default -> "beyondstorage.ui.terminal.err.unknown_target";
        };
        return I18n.get(key);
    }

    private void openCraftingModal(long targetKey, Identifier targetId, byte targetKind, String targetName, ItemStack icon, long defaultAmount) {
        this.modalOpen = true;
        this.modalTargetKey = targetKey;
        this.modalTargetId = targetId;
        this.modalTargetKind = targetKind;
        this.modalTargetName = clipToWidth(targetName, MODAL_W - 36);
        this.modalTargetIcon = icon;
        this.modalAmount = Math.max(1L, defaultAmount);
        this.modalPinInRam = false;
        this.modalMatScroll = 0;
        this.modalMaterials.clear();
        this.planPreview = null;
        this.modalCanStart = false;
        this.modalCanPin = false;
        this.modalErrorReason = "";
        this.modalStatusText = I18n.get("beyondstorage.ui.terminal.modal.compiling", 0);
        this.modalStatusColor = UiTokens.ACCENT_CYAN;
        this.modalSummaryLine = "";
        this.modalPinHint = "";
        this.modalDebounceTicks = -1;

        this.setFocused(null);
        refreshWidgetVisibility();
        if (this.modalAmountBox != null) {
            this.modalAmountBox.visible = true;
            this.modalAmountBox.setVisible(true);
            this.modalAmountBox.active = true;
            this.modalAmountBox.setEditable(true);
            this.modalSuppressAmountResponder = true;
            this.modalAmountBox.setValue(Long.toString(this.modalAmount));
            this.modalSuppressAmountResponder = false;
            this.modalAmountBox.setFocused(true);
        }
        requestModalPlan();
    }

    private void requestModalPlan() {
        this.modalDebounceTicks = -1;
        this.modalCanStart = false;
        this.modalCanPin = false;
        this.modalErrorReason = "";
        this.modalStatusText = I18n.get("beyondstorage.ui.terminal.modal.compiling", 0);
        this.modalStatusColor = UiTokens.ACCENT_CYAN;
        ClientPacketDistributor.sendToServer(TerminalActionPayload.requestCraftPlan(this.modalTargetKey, this.modalAmount));
    }

    private void onPinPlanOnlyClicked() {
        if (this.modalCanPin && this.planPreview != null && this.planPreview.requestId() > 0L) {
            this.modalPinInRam = true;
            ClientPacketDistributor.sendToServer(
                    TerminalActionPayload.pinCraftPlan(this.planPreview.requestId()));
        }
    }

    private void closeCraftingModal(boolean sendCancel) {
        if (sendCancel && this.planPreview != null && this.planPreview.requestId() > 0L) {
            ClientPacketDistributor.sendToServer(
                    TerminalActionPayload.cancelCraftPlanRequest(this.planPreview.requestId()));
        }
        this.modalOpen = false;
        this.modalDebounceTicks = -1;
        this.planPreview = null;
        if (this.modalAmountBox != null) {
            this.modalAmountBox.setFocused(false);
            this.modalAmountBox.setEditable(false);
            this.modalAmountBox.setVisible(false);
            this.modalAmountBox.visible = false;
            this.modalAmountBox.active = false;
        }
        if (this.modalPinPlanBtn != null) {
            this.modalPinPlanBtn.setFocused(false);
            this.modalPinPlanBtn.visible = false;
            this.modalPinPlanBtn.active = false;
        }
        this.setFocused(null);
        refreshWidgetVisibility();
    }

    private void setModalAmount(long next) {
        this.modalAmount = Math.max(1L, Math.min(999_999_999L, next));
        if (this.modalAmountBox != null) {
            this.modalSuppressAmountResponder = true;
            this.modalAmountBox.setValue(Long.toString(this.modalAmount));
            this.modalSuppressAmountResponder = false;
        }
        this.modalDebounceTicks = 5;
    }

    // -------------------------------------------------------------------------
    // Rendering (ZERO string formatting or Component allocation per frame!)
    // -------------------------------------------------------------------------

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
    }

    @Override
    protected void extractSlots(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (this.activeApp != DesktopAppId.STORAGE) {
            return;
        }
        int effectiveMx = this.modalOpen ? -1000 : mouseX;
        int effectiveMy = this.modalOpen ? -1000 : mouseY;
        super.extractSlots(g, effectiveMx, effectiveMy);
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top) {
        if (this.desktopFrame.hitTestWindow(mouseX, mouseY)) {
            return false;
        }
        return true;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        // Pure BeyondOS dark desktop backdrop + chamfered AppWindowFrame (zero Vanilla stone chrome).
        AppWindowFrame.drawBackdrop(g, this.width, this.height);
        this.desktopFrame.render(g, this.font, this.viewportLayout, mouseX, mouseY);

        int x = this.leftPos;
        int y = this.topPos;
        switch (this.activeApp) {
            case STORAGE -> drawStorageTab(g, x, y, mouseX, mouseY);
            case COMPUTE -> drawComputeTab(g, x, y, mouseX, mouseY);
            case VOLUMES -> this.volumesView.render(g, this.font, mouseX, mouseY, partialTick);
            case NETWORK -> this.networkView.render(g, this.font, mouseX, mouseY, partialTick);
            case ROUTING -> this.routingView.render(g, this.font, mouseX, mouseY, partialTick);
            case WIRELESS -> this.wirelessView.render(g, this.font, mouseX, mouseY, partialTick);
            case TELEMETRY -> this.telemetryView.render(g, this.font, mouseX, mouseY);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        if (this.activeApp == DesktopAppId.STORAGE) {
            drawStorageToolbarIcons(g);
        } else if (this.activeApp == DesktopAppId.NETWORK && !this.modalOpen) {
            this.networkView.renderTooltips(g, this.font, mouseX, mouseY);
        }
        if (this.modalOpen) {
            g.nextStratum();
            extractCraftingModal(g, mouseX, mouseY, partialTick);
        }
    }

    private void drawStorageToolbarIcons(GuiGraphicsExtractor g) {
        if (this.stgTypeBtn != null && this.stgTypeBtn.visible) {
            int ix = this.stgTypeBtn.getX() + 4;
            int iy = this.stgTypeBtn.getY() + 2;
            switch (this.storageFilterKind) {
                case FILTER_ITEMS -> {
                    g.outline(ix + 1, iy + 1, 6, 6, UiTokens.TEXT_PRIMARY);
                    g.fill(ix + 2, iy + 3, ix + 6, iy + 4, UiTokens.ACCENT_CYAN);
                }
                case FILTER_FLUIDS -> {
                    g.fill(ix + 3, iy, ix + 5, iy + 2, UiTokens.ACCENT_CYAN);
                    g.fill(ix + 2, iy + 2, ix + 6, iy + 4, UiTokens.ACCENT_CYAN);
                    g.fill(ix + 1, iy + 4, ix + 7, iy + 7, UiTokens.ACCENT_CYAN);
                    g.fill(ix + 2, iy + 7, ix + 6, iy + 8, UiTokens.ACCENT_CYAN);
                    g.fill(ix + 2, iy + 4, ix + 3, iy + 5, UiTokens.TEXT_PRIMARY);
                }
                default -> {
                    g.fill(ix, iy, ix + 3, iy + 3, UiTokens.ACCENT_CYAN);
                    g.fill(ix + 5, iy, ix + 8, iy + 3, UiTokens.STATUS_EMERALD);
                    g.fill(ix, iy + 5, ix + 3, iy + 8, UiTokens.STATUS_EMERALD);
                    g.fill(ix + 5, iy + 5, ix + 8, iy + 8, UiTokens.ACCENT_CYAN);
                }
            }
        }
        if (this.stgSortBtn != null && this.stgSortBtn.visible) {
            int ix = this.stgSortBtn.getX() + 4;
            int iy = this.stgSortBtn.getY() + 2;
            switch (this.storageSort) {
                case SORT_NAME -> {
                    g.fill(ix + 2, iy + 1, ix + 6, iy + 2, UiTokens.TEXT_PRIMARY);
                    g.fill(ix + 1, iy + 2, ix + 2, iy + 7, UiTokens.TEXT_PRIMARY);
                    g.fill(ix + 6, iy + 2, ix + 7, iy + 7, UiTokens.TEXT_PRIMARY);
                    g.fill(ix + 2, iy + 4, ix + 6, iy + 5, UiTokens.ACCENT_CYAN);
                }
                case SORT_TYPE -> {
                    g.fill(ix + 1, iy + 1, ix + 7, iy + 3, UiTokens.ACCENT_CYAN);
                    g.fill(ix + 1, iy + 5, ix + 7, iy + 7, UiTokens.STATUS_EMERALD);
                }
                default -> {
                    g.fill(ix, iy + 1, ix + 8, iy + 2, UiTokens.ACCENT_CYAN);
                    g.fill(ix, iy + 3, ix + 6, iy + 4, UiTokens.ACCENT_CYAN);
                    g.fill(ix, iy + 5, ix + 4, iy + 6, UiTokens.ACCENT_CYAN);
                    g.fill(ix, iy + 7, ix + 2, iy + 8, UiTokens.ACCENT_CYAN);
                }
            }
        }
        if (this.stgViewBtn != null && this.stgViewBtn.visible) {
            int ix = this.stgViewBtn.getX() + 4;
            int iy = this.stgViewBtn.getY() + 2;
            switch (this.storageView) {
                case VIEW_STOCK -> {
                    g.fill(ix + 1, iy + 1, ix + 7, iy + 7, UiTokens.STATUS_EMERALD);
                    g.fill(ix + 2, iy + 3, ix + 6, iy + 4, UiTokens.BG_DEEP);
                    g.fill(ix + 3, iy + 5, ix + 5, iy + 6, UiTokens.BG_DEEP);
                }
                case VIEW_CRAFTABLE -> {
                    g.fill(ix + 3, iy + 1, ix + 5, iy + 7, UiTokens.ACCENT_CYAN);
                    g.fill(ix + 1, iy + 3, ix + 7, iy + 5, UiTokens.ACCENT_CYAN);
                }
                default -> {
                    g.outline(ix, iy + 2, 8, 4, UiTokens.TEXT_PRIMARY);
                    g.fill(ix + 3, iy + 3, ix + 5, iy + 5, UiTokens.ACCENT_CYAN);
                }
            }
        }
    }

    private void drawScaledLine(GuiGraphicsExtractor g, String text, float x, float y, float scale, int color) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.text(this.font, text, 0, 0, color, false);
        g.pose().popMatrix();
    }

    private void drawStorageTab(GuiGraphicsExtractor g, int x, int y, int mouseX, int mouseY) {
        // -----------------------------------------------------------------
        // Left Column (x = 6..92, w = 86): STORAGE & Live Bandwidth + JOBS
        // -----------------------------------------------------------------
        int lx = x + STG_STATS_X;
        int lsy = y + STG_STATS_Y;
        SharpPanel.drawPanel(g, lx, lsy, STG_STATS_W, STG_STATS_H);
        g.text(this.font, this.lblStorageBw, lx + 5, lsy + 3, UiTokens.ACCENT_CYAN, false);
        g.horizontalLine(lx + 1, lx + STG_STATS_W - 2, lsy + 12, UiTokens.BORDER_LINE);

        int barW = STG_STATS_W - 10;
        final float subScale = 0.72f;

        // Items
        drawScaledLine(g, this.lblItems, lx + 5, lsy + 15, subScale, UiTokens.TEXT_SECONDARY);
        drawScaledLine(g, this.itemBarLabel, lx + STG_STATS_W - 5 - this.font.width(this.itemBarLabel) * subScale, lsy + 15, subScale, this.itemBarColor);
        TelemetryBar.drawSimple(g, lx + 5, lsy + 23, barW, 5, this.itemBarRatio, this.itemBarColor);

        // Fluids
        drawScaledLine(g, this.lblFluids, lx + 5, lsy + 32, subScale, UiTokens.TEXT_SECONDARY);
        drawScaledLine(g, this.fluidBarLabel, lx + STG_STATS_W - 5 - this.font.width(this.fluidBarLabel) * subScale, lsy + 32, subScale, this.fluidBarColor);
        TelemetryBar.drawSimple(g, lx + 5, lsy + 40, barW, 5, this.fluidBarRatio, this.fluidBarColor);

        g.horizontalLine(lx + 4, lx + STG_STATS_W - 5, lsy + 48, UiTokens.GRID_LINE_SUBTLE);

        // SWITCH BW + IN / OUT lines
        drawScaledLine(g, this.lblSwitchBw, lx + 5, lsy + 52, subScale, UiTokens.TEXT_SECONDARY);
        drawScaledLine(g, this.stgSwitchBwVal, lx + STG_STATS_W - 5 - this.font.width(this.stgSwitchBwVal) * subScale, lsy + 52, subScale, UiTokens.ACCENT_CYAN);
        TelemetryBar.drawSimple(g, lx + 5, lsy + 60, barW, 5, this.stgSwitchBwRatio, UiTokens.ACCENT_CYAN);

        drawScaledLine(g, this.stgInBwLine, lx + 5, lsy + 69, subScale, UiTokens.ACCENT_CYAN);
        drawScaledLine(g, this.stgOutBwLine, lx + 5, lsy + 78, subScale, UiTokens.STATUS_AMBER);

        // DRIVE BW
        drawScaledLine(g, this.lblDriveBw, lx + 5, lsy + 89, subScale, UiTokens.TEXT_SECONDARY);
        drawScaledLine(g, this.stgDriveBwVal, lx + STG_STATS_W - 5 - this.font.width(this.stgDriveBwVal) * subScale, lsy + 89, subScale, UiTokens.STATUS_EMERALD);
        TelemetryBar.drawSimple(g, lx + 5, lsy + 97, barW, 5, this.stgDriveBwRatio, UiTokens.STATUS_EMERALD);

        String pctSummary = "I:" + this.itemBarPct + " F:" + this.fluidBarPct;
        drawScaledLine(g, pctSummary, lx + 5, lsy + 108, subScale, UiTokens.TEXT_SECONDARY);

        // Mini JOBS panel (clicking switches to Tab 1 COMPUTE & JOBS)
        int ljy = y + STG_JOBS_Y;
        boolean jobsHovered = !this.modalOpen && inRect(mouseX, mouseY, lx, ljy, STG_STATS_W, STG_JOBS_H);
        SharpPanel.draw(g, lx, ljy, STG_STATS_W, STG_JOBS_H,
                UiTokens.PANEL_SURFACE, jobsHovered ? UiTokens.ACCENT_CYAN : UiTokens.BORDER_LINE, false);
        g.text(this.font, this.lblMiniJobs, lx + 5, ljy + 3, UiTokens.ACCENT_CYAN, false);
        g.horizontalLine(lx + 1, lx + STG_STATS_W - 2, ljy + 12, UiTokens.BORDER_LINE);
        int jy = ljy + 15;
        if (this.cachedMiniJobs.isEmpty()) {
            g.text(this.font, this.lblNoJobsMini, lx + 5, jy, UiTokens.TEXT_SECONDARY, false);
        } else {
            int maxShow = Math.min(this.cachedMiniJobs.size(), TerminalStorageDeltaPayload.MAX_MINI_JOBS);
            for (int i = 0; i < maxShow; i++) {
                CachedMiniJob j = this.cachedMiniJobs.get(i);
                g.fill(lx + 5, jy + 2, lx + 8, jy + 5, j.statusColor);
                g.text(this.font, j.label, lx + 11, jy, UiTokens.TEXT_PRIMARY, false);
                int pw = this.font.width(j.pct);
                g.text(this.font, j.pct, lx + STG_STATS_W - 5 - pw, jy, j.statusColor, false);
                jy += MINI_JOB_ROW_H;
            }
        }

        // -----------------------------------------------------------------
        // Center Column (x = 96..282, w = 186): Storage Grid + Player Inv
        // -----------------------------------------------------------------
        SharpPanel.drawPanel(g, x + STG_CENTER_X, y + STG_PANEL_Y, STG_CENTER_W, STG_PANEL_H);
        int hovered = this.modalOpen ? -1 : hoveredStorageCell(mouseX, mouseY);
        int start = this.storageScrollRow * GRID_COLS;

        for (int row = 0; row < GRID_ROWS; row++) {
            for (int col = 0; col < GRID_COLS; col++) {
                int cx = x + GRID_X + col * CELL_SIZE;
                int cy = y + GRID_Y + row * CELL_SIZE;
                int idx = start + row * GRID_COLS + col;
                SharpPanel.drawSlotFrame(g, cx + 1, cy + 1);
                if (idx == hovered) {
                    g.outline(cx, cy, CELL_SIZE, CELL_SIZE, UiTokens.ACCENT_CYAN);
                }
                if (idx < this.filteredStorageItems.size()) {
                    CachedStorageItem item = this.filteredStorageItems.get(idx);
                    if (!item.icon.isEmpty()) {
                        g.fakeItem(item.icon, cx + 1, cy + 1);
                    } else {
                        g.fill(cx + 3, cy + 3, cx + 15, cy + 15, UiTokens.BORDER_LINE);
                    }
                    if (item.entry.craftable()) {
                        g.fill(cx + 13, cy + 1, cx + 17, cy + 2, UiTokens.ACCENT_CYAN);
                        g.fill(cx + 14, cy + 2, cx + 17, cy + 3, UiTokens.ACCENT_CYAN);
                        g.fill(cx + 15, cy + 3, cx + 17, cy + 4, UiTokens.ACCENT_CYAN);
                        g.fill(cx + 16, cy + 4, cx + 17, cy + 5, UiTokens.ACCENT_CYAN);
                    }
                    if (item.entry.fromSubnet()) {
                        g.fill(cx + 1, cy + 15, cx + 3, cy + 17, UiTokens.STATUS_AMBER);
                    }
                    int countColor = item.entry.amount() <= 0L
                            ? UiTokens.ACCENT_CYAN
                            : (item.entry.resourceKind() == ResourceKind.FLUID ? UiTokens.ACCENT_CYAN : UiTokens.TEXT_PRIMARY);
                    final float qtyScale = 0.55f;
                    int cw = this.font.width(item.countLabel);
                    float drawX = cx + 17.0f - (cw * qtyScale);
                    float drawY = cy + 17.0f - (8.0f * qtyScale);
                    g.pose().pushMatrix();
                    g.pose().translate(drawX, drawY);
                    g.pose().scale(qtyScale, qtyScale);
                    g.text(this.font, item.countLabel, 0, 0, countColor, true);
                    g.pose().popMatrix();
                }
            }
        }
        drawScrollbar(g, x + GRID_SCROLL_X, y + GRID_Y, GRID_ROWS * CELL_SIZE,
                this.storageScrollRow, (this.filteredStorageItems.size() + GRID_COLS - 1) / GRID_COLS, GRID_ROWS);

        // Player inventory panel
        SharpPanel.drawPanel(g, x + STG_CENTER_X, y + INV_PANEL_Y, STG_CENTER_W, INV_PANEL_H);

        // -----------------------------------------------------------------
        // Right Column (x = 286..378, w = 92): 3×3 Crafting Matrix & Controls
        // -----------------------------------------------------------------
        int rx = x + CRAFT_PANEL_X;
        int ry = y + CRAFT_PANEL_Y;
        SharpPanel.drawPanel(g, rx, ry, CRAFT_PANEL_W, CRAFT_PANEL_H);
        g.text(this.font, this.lblCrafting, rx + 5, ry + 6, UiTokens.ACCENT_CYAN, false);
        g.horizontalLine(rx + 1, rx + CRAFT_PANEL_W - 2, ry + 19, UiTokens.BORDER_LINE);

        for (int i = 0; i < this.menu.slots.size(); i++) {
            Slot slot = this.menu.slots.get(i);
            if (!slot.isActive()) {
                continue;
            }
            if (i == TerminalMenu.CRAFT_RESULT_SLOT) {
                int ox = x + slot.x - 2;
                int oy = y + slot.y - 2;
                g.fill(ox, oy, ox + 20, oy + 20, UiTokens.SLOT_SURFACE);
                g.outline(ox, oy, 20, 20, UiTokens.ACCENT_CYAN);
            } else {
                SharpPanel.drawSlotFrame(g, x + slot.x, y + slot.y);
            }
        }

        int ax = x + TerminalMenu.CRAFT_RESULT_X + 7;
        int ay = y + 123;
        g.fill(ax, ay, ax + 2, ay + 6, UiTokens.ACCENT_CYAN);
        g.fill(ax - 3, ay + 6, ax + 5, ay + 7, UiTokens.ACCENT_CYAN);
        g.fill(ax - 2, ay + 7, ax + 4, ay + 8, UiTokens.ACCENT_CYAN);
        g.fill(ax - 1, ay + 8, ax + 3, ay + 9, UiTokens.ACCENT_CYAN);
        g.fill(ax, ay + 9, ax + 2, ay + 10, UiTokens.ACCENT_CYAN);

        g.horizontalLine(rx + 4, rx + CRAFT_PANEL_W - 5, ry + 127, UiTokens.GRID_LINE_SUBTLE);
        boolean refillOn = this.menu.isAutoRefillEnabled();
        String refillText = refillOn ? this.lblRefillOn : this.lblRefillOff;
        int refillColor = refillOn ? UiTokens.ACCENT_CYAN : UiTokens.TEXT_SECONDARY;
        g.text(this.font, refillText, rx + (CRAFT_PANEL_W - this.font.width(refillText)) / 2, ry + 133, refillColor, false);

        g.text(this.font, this.lblCraftHintBatch, rx + 6, ry + 148, UiTokens.TEXT_SECONDARY, false);
        g.text(this.font, this.lblCraftHintClear, rx + 6, ry + 159, UiTokens.TEXT_SECONDARY, false);
        g.text(this.font, this.lblCraftHintRefill, rx + 6, ry + 170, UiTokens.TEXT_SECONDARY, false);
    }

    private void drawComputeTab(GuiGraphicsExtractor g, int x, int y, int mouseX, int mouseY) {
        // CPU card
        int cx = x + CPU_CARD_X;
        int cy = y + COMP_CARD_Y;
        SharpPanel.drawPanel(g, cx, cy, CARD_W, COMP_CARD_H);
        g.text(this.font, this.lblCpuPool, cx + 5, cy + 4, UiTokens.ACCENT_CYAN, false);
        g.text(this.font, this.cpuTotalLabel, cx + CARD_W - 5 - this.font.width(this.cpuTotalLabel), cy + 4, UiTokens.TEXT_PRIMARY, false);
        TelemetryBar.drawSimple(g, cx + 5, cy + 14, CARD_W - 10, 6, this.cpuBarRatio, UiTokens.ACCENT_CYAN);
        g.text(this.font, this.cpuHcLine, cx + 5, cy + 23, UiTokens.TEXT_SECONDARY, false);
        g.text(this.font, this.cpuMcLine, cx + 5, cy + 33, UiTokens.TEXT_SECONDARY, false);

        // RAM card (3-way segmented bar — scaled compact pair so 116.4 TB never clips!)
        int rx = x + RAM_CARD_X;
        SharpPanel.drawPanel(g, rx, cy, CARD_W, COMP_CARD_H);
        if (this.ramOvercommitted) {
            g.outline(rx, cy, CARD_W, COMP_CARD_H, UiTokens.STATUS_CRIMSON);
        }
        int ramRightX = rx + CARD_W - 5;
        g.text(this.font, this.lblRamPool, rx + 5, cy + 4,
                this.ramOvercommitted ? UiTokens.STATUS_CRIMSON : UiTokens.ACCENT_CYAN, false);
        int availRamW = Math.max(36, ramRightX - (rx + 5 + this.font.width(this.lblRamPool) + 3));
        int rawRamW = this.font.width(this.ramTotalLabel);
        int ramColor = this.ramOvercommitted ? UiTokens.STATUS_CRIMSON : UiTokens.TEXT_PRIMARY;
        if (rawRamW <= availRamW) {
            g.text(this.font, this.ramTotalLabel, ramRightX - rawRamW, cy + 4, ramColor, false);
        } else {
            float scale = Math.max(0.68f, (float) availRamW / (float) rawRamW);
            float drawW = rawRamW * scale;
            drawScaledLine(g, this.ramTotalLabel, ramRightX - drawW, cy + 5, scale, ramColor);
        }
        drawScaledLine(g, this.ramLegendLine, ramRightX - this.font.width(this.ramLegendLine) * 0.72f, cy + 14.5f, 0.72f, UiTokens.TEXT_SECONDARY);
        drawSegmentedRamBar(g, x + RAM_BAR_X, y + RAM_BAR_Y, RAM_BAR_W, RAM_BAR_H);
        int wAct = this.font.width("ACT");
        int wPin = this.font.width("PIN");
        int wKrn = this.font.width("KRN");
        int legendTotalW = (6 + wAct) + 6 + (6 + wPin) + 6 + (6 + wKrn);
        int lx = Math.max(rx + 5, ramRightX - legendTotalW);
        g.fill(lx, cy + 35, lx + 4, cy + 39, RAM_COLOR_ACTIVE);
        g.text(this.font, "ACT", lx + 6, cy + 33, UiTokens.TEXT_SECONDARY, false);
        lx += 6 + wAct + 6;
        g.fill(lx, cy + 35, lx + 4, cy + 39, RAM_COLOR_PINNED);
        g.text(this.font, "PIN", lx + 6, cy + 33, UiTokens.TEXT_SECONDARY, false);
        lx += 6 + wPin + 6;
        g.fill(lx, cy + 35, lx + 4, cy + 39, RAM_COLOR_KERNEL);
        g.text(this.font, "KRN", lx + 6, cy + 33, UiTokens.TEXT_SECONDARY, false);

        // GPU card
        int gx = x + GPU_CARD_X;
        SharpPanel.drawPanel(g, gx, cy, GPU_CARD_W, COMP_CARD_H);
        g.text(this.font, this.lblGpuPool, gx + 5, cy + 4, UiTokens.ACCENT_CYAN, false);
        g.text(this.font, this.gpuQueueLabel, gx + GPU_CARD_W - 5 - this.font.width(this.gpuQueueLabel), cy + 4, UiTokens.TEXT_PRIMARY, false);
        g.text(this.font, this.gpuBatchLabel, gx + 5, cy + 16, UiTokens.STATUS_EMERALD, false);
        g.text(this.font, this.gpuGcuLabel, gx + GPU_CARD_W - 5 - this.font.width(this.gpuGcuLabel), cy + 16, UiTokens.ACCENT_CYAN, false);
        g.text(this.font, this.gpuNodesLabel, gx + 5, cy + 29, UiTokens.TEXT_SECONDARY, false);

        // Active Jobs panel
        int jpx = x + INNER_X;
        int jpy = y + JOBS_PANEL_Y;
        SharpPanel.drawPanel(g, jpx, jpy, INNER_W, JOBS_PANEL_H);
        g.text(this.font, this.lblActiveJobs, jpx + 5, jpy + 3, UiTokens.ACCENT_CYAN, false);
        g.horizontalLine(jpx + 1, jpx + INNER_W - 2, jpy + 12, UiTokens.BORDER_LINE);
        if (this.cachedActiveJobs.isEmpty()) {
            g.text(this.font, this.lblNoJobs, jpx + 6, jpy + 16, UiTokens.TEXT_SECONDARY, false);
        } else {
            int rowY = jpy + 13;
            for (int i = this.jobsScroll; i < Math.min(this.cachedActiveJobs.size(), this.jobsScroll + JOBS_VISIBLE); i++) {
                CachedActiveJob j = this.cachedActiveJobs.get(i);
                if (!j.icon.isEmpty()) {
                    g.fakeItem(j.icon, jpx + 4, rowY - 2);
                }
                g.text(this.font, j.label, jpx + 22, rowY + 2, UiTokens.TEXT_PRIMARY, false);
                TelemetryBar.drawSimple(g, jpx + 134, rowY + 3, 46, 6, j.progress, j.badgeColor);
                g.text(this.font, j.eta, jpx + 184, rowY + 2, UiTokens.TEXT_SECONDARY, false);
                g.text(this.font, j.computeInfo, jpx + 222, rowY + 2, j.computeColor, false);
                StatusBadge.draw(g, this.font, jpx + 290, rowY + 1, j.badge, j.badgeColor);
                drawInlineBtn(g, jpx + JOBS_BTN_CANCEL_X - INNER_X, rowY + 1, 34, 11, this.lblBtnCancel, UiTokens.STATUS_CRIMSON, mouseX, mouseY);
                rowY += JOBS_ROW_H;
            }
            drawScrollbar(g, jpx + INNER_W - 4, jpy + 13, JOBS_VISIBLE * JOBS_ROW_H, this.jobsScroll, this.cachedActiveJobs.size(), JOBS_VISIBLE);
        }

        // Recent Jobs panel (shows DONE / CANCEL + sub-second 50 ms (1t) duration for instant GPU batches!)
        int rpy = y + RECENT_PANEL_Y;
        SharpPanel.drawPanel(g, jpx, rpy, INNER_W, RECENT_PANEL_H);
        g.text(this.font, this.lblRecentJobsHeader, jpx + 5, rpy + 3, UiTokens.ACCENT_CYAN, false);
        g.horizontalLine(jpx + 1, jpx + INNER_W - 2, rpy + 12, UiTokens.BORDER_LINE);
        if (this.cachedCompletedJobs.isEmpty()) {
            g.text(this.font, this.lblNoRecentJobs, jpx + 6, rpy + 16, UiTokens.TEXT_SECONDARY, false);
        } else {
            int rowY = rpy + 14;
            for (int i = this.recentJobsScroll; i < Math.min(this.cachedCompletedJobs.size(), this.recentJobsScroll + RECENT_VISIBLE); i++) {
                CachedCompletedJob r = this.cachedCompletedJobs.get(i);
                if (!r.icon.isEmpty()) {
                    g.fakeItem(r.icon, jpx + 4, rowY - 2);
                }
                g.text(this.font, r.label, jpx + 22, rowY + 2, UiTokens.TEXT_PRIMARY, false);
                int durW = this.font.width(r.duration);
                int durRightX = jpx + INNER_W - 8;
                g.text(this.font, r.duration, durRightX - durW, rowY + 2, UiTokens.TEXT_SECONDARY, false);
                StatusBadge.drawRight(g, this.font, durRightX - durW - 8, rowY, r.badge, r.badgeColor);
                rowY += RECENT_ROW_H;
            }
            drawScrollbar(g, jpx + INNER_W - 4, rpy + 13, RECENT_VISIBLE * RECENT_ROW_H,
                    this.recentJobsScroll, this.cachedCompletedJobs.size(), RECENT_VISIBLE);
        }

        // Pinned Plans panel
        int ppy = y + PINS_PANEL_Y;
        SharpPanel.drawPanel(g, jpx, ppy, INNER_W, PINS_PANEL_H);
        g.text(this.font, this.lblPinnedPlans, jpx + 5, ppy + 3, UiTokens.ACCENT_CYAN, false);
        g.horizontalLine(jpx + 1, jpx + INNER_W - 2, ppy + 12, UiTokens.BORDER_LINE);
        if (this.cachedPinnedPlans.isEmpty()) {
            g.text(this.font, this.lblNoPins, jpx + 6, ppy + 16, UiTokens.TEXT_SECONDARY, false);
        } else {
            int rowY = ppy + 14;
            for (int i = this.pinsScroll; i < Math.min(this.cachedPinnedPlans.size(), this.pinsScroll + PINS_VISIBLE); i++) {
                CachedPinnedPlan p = this.cachedPinnedPlans.get(i);
                if (!p.icon.isEmpty()) {
                    g.fakeItem(p.icon, jpx + 4, rowY - 2);
                }
                g.text(this.font, p.label, jpx + 22, rowY + 2, UiTokens.TEXT_PRIMARY, false);
                StatusBadge.draw(g, this.font, jpx + 162, rowY, "0 ms", UiTokens.STATUS_EMERALD);
                g.text(this.font, p.ram, jpx + 198, rowY + 2, UiTokens.TEXT_SECONDARY, false);
                StatusBadge.draw(g, this.font, jpx + 244, rowY, p.badge, p.badgeColor);
                drawInlineBtn(g, jpx + PINS_BTN_START_X - INNER_X, rowY, 36, 11, this.lblBtnStart,
                        p.canStart ? UiTokens.STATUS_EMERALD : UiTokens.BORDER_LINE, p.canStart, mouseX, mouseY);
                drawInlineBtn(g, jpx + PINS_BTN_UNPIN_X - INNER_X, rowY, 34, 11, this.lblBtnUnpin, UiTokens.STATUS_AMBER, mouseX, mouseY);
                rowY += PINS_ROW_H;
            }
            drawScrollbar(g, jpx + INNER_W - 4, ppy + 13, PINS_VISIBLE * PINS_ROW_H, this.pinsScroll, this.cachedPinnedPlans.size(), PINS_VISIBLE);
        }
    }

    private void drawSegmentedRamBar(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, UiTokens.SLOT_SURFACE);
        g.outline(x, y, w, h, this.ramOvercommitted ? UiTokens.STATUS_CRIMSON : UiTokens.BORDER_LINE);
        int innerW = w - 2;
        int curX = x + 1;
        int actW = segmentWidth(this.ramActiveRatio, innerW);
        int pinW = segmentWidth(this.ramPinnedRatio, innerW);
        int krnW = segmentWidth(this.ramKernelRatio, innerW);
        int endX = x + 1 + innerW;
        if (actW > 0) {
            int next = Math.min(endX, curX + actW);
            g.fill(curX, y + 1, next, y + h - 1, RAM_COLOR_ACTIVE);
            curX = next;
        }
        if (pinW > 0 && curX < endX) {
            int next = Math.min(endX, curX + pinW);
            g.fill(curX, y + 1, next, y + h - 1, RAM_COLOR_PINNED);
            curX = next;
        }
        if (krnW > 0 && curX < endX) {
            int next = Math.min(endX, curX + krnW);
            g.fill(curX, y + 1, next, y + h - 1, RAM_COLOR_KERNEL);
        }
    }

    private static int segmentWidth(double ratio, int innerW) {
        if (ratio <= 0.0) {
            return 0;
        }
        return Math.max(1, (int) Math.round(Math.min(1.0, ratio) * innerW));
    }

    private void drawTopologyTab(GuiGraphicsExtractor g, int x, int y, int mouseX, int mouseY) {
        int cy = y + TOPO_CARD_Y;
        // Ports Card
        SharpPanel.drawPanel(g, x + TOPO_PORT_X, cy, TOPO_PORT_W, TOPO_CARD_H);
        g.text(this.font, this.lblPorts, x + TOPO_PORT_X + 5, cy + 4, UiTokens.ACCENT_CYAN, false);
        g.text(this.font, this.topoPortsVal, x + TOPO_PORT_X + TOPO_PORT_W - 5 - this.font.width(this.topoPortsVal),
                cy + 4, this.topoPortsColor, false);
        drawScaledLine(g, this.topoPortsLine1, x + TOPO_PORT_X + 5, cy + 19, 0.8f, UiTokens.TEXT_SECONDARY);
        drawScaledLine(g, this.topoPortsLine2, x + TOPO_PORT_X + 5, cy + 31, 0.8f, UiTokens.TEXT_SECONDARY);

        // Bandwidth Card (TOTAL + IN/OUT + DRIVE BW)
        SharpPanel.drawPanel(g, x + TOPO_BW_X, cy, TOPO_BW_W, TOPO_CARD_H);
        g.text(this.font, this.lblSwitchPool, x + TOPO_BW_X + 5, cy + 4, UiTokens.ACCENT_CYAN, false);
        drawScaledLine(g, this.topoBwTotalLine, x + TOPO_BW_X + 5, cy + 15, 0.78f, UiTokens.TEXT_PRIMARY);
        TelemetryBar.drawSimple(g, x + TOPO_BW_X + 5, cy + 23, TOPO_BW_W - 10, 5, this.topoBwRatio, UiTokens.ACCENT_CYAN);
        drawScaledLine(g, this.topoBwInOutLine, x + TOPO_BW_X + 5, cy + 31, 0.72f, UiTokens.ACCENT_CYAN);
        drawScaledLine(g, this.topoDriveBwLine, x + TOPO_BW_X + 5, cy + 39, 0.72f, UiTokens.STATUS_EMERALD);

        // POWER & UPS Card (strictly separated sub-rows so FE demand NEVER overlaps status badge!)
        SharpPanel.drawPanel(g, x + TOPO_PWR_X, cy, TOPO_PWR_W, TOPO_CARD_H);
        drawScaledLine(g, this.lblPowerUps, x + TOPO_PWR_X + 5, cy + 4.5f, 0.75f, UiTokens.ACCENT_CYAN);
        StatusBadge.drawRight(g, this.font, x + TOPO_PWR_X + TOPO_PWR_W - 4, cy + 2, this.topoFeStatus, this.topoFeColor);
        g.text(this.font, this.topoFeDemand, x + TOPO_PWR_X + 5, cy + 16, UiTokens.TEXT_PRIMARY, false);
        drawScaledLine(g, this.topoUpsLabel, x + TOPO_PWR_X + 5, cy + 28, 0.78f, UiTokens.TEXT_SECONDARY);
        drawScaledLine(g, this.topoAutonomyLabel, x + TOPO_PWR_X + 5, cy + 38, 0.78f, UiTokens.ACCENT_CYAN);

        // Dual [RACKS] | [SERVERS] + [CLEAR BEACON] diagnostic list panel
        int rpx = x + RACKS_PANEL_X;
        int rpy = y + TOPO_LIST_Y;
        SharpPanel.drawPanel(g, rpx, rpy, RACKS_PANEL_W, TOPO_LIST_H);
        g.horizontalLine(rpx + 1, rpx + RACKS_PANEL_W - 2, rpy + 15, UiTokens.BORDER_LINE);

        ServerLocatorBeaconManager beaconMgr = ServerLocatorBeaconManager.getInstance();
        int ry = y + TOPO_LIST_ROWS_Y;
        if (this.topoDiagMode == TOPO_MODE_RACKS) {
            int hovRow = this.modalOpen ? -1 : hoveredRackRow(mouseX, mouseY);
            for (int i = this.racksScroll; i < Math.min(this.cachedRacks.size(), this.racksScroll + RACKS_VISIBLE); i++) {
                CachedRackHealth r = this.cachedRacks.get(i);
                boolean activeBeacon = beaconMgr.isActiveForRack(r.pos);
                boolean rowHov = (i == hovRow);
                if (activeBeacon || rowHov) {
                    g.fill(rpx + 2, ry, rpx + RACKS_PANEL_W - 5, ry + RACK_ROW_H - 1,
                            activeBeacon ? UiTokens.MODULE_SELECTED_FILL : UiTokens.SLOT_SURFACE_HOVER);
                }
                g.fill(rpx + 3, ry + 1, rpx + 5, ry + RACK_ROW_H - 3, r.color);
                g.text(this.font, r.line1, rpx + 8, ry + 1, UiTokens.TEXT_PRIMARY, false);
                if (activeBeacon) {
                    StatusBadge.drawRight(g, this.font, rpx + RACKS_PANEL_W - 7, ry, this.lblLocBadge, UiTokens.ACCENT_CYAN);
                }
                drawScaledLine(g, r.line2, rpx + 8, ry + 11, 0.8f, r.color);
                ry += RACK_ROW_H;
            }
            drawScrollbar(g, rpx + RACKS_PANEL_W - 4, rpy + 16, RACKS_VISIBLE * RACK_ROW_H,
                    this.racksScroll, this.cachedRacks.size(), RACKS_VISIBLE);
        } else {
            if (this.cachedServers.isEmpty()) {
                g.text(this.font, this.lblNoServers, rpx + 6, ry + 4, UiTokens.TEXT_SECONDARY, false);
            } else {
                int hovRow = this.modalOpen ? -1 : hoveredServerRow(mouseX, mouseY);
                for (int i = this.serversScroll; i < Math.min(this.cachedServers.size(), this.serversScroll + SERVERS_VISIBLE); i++) {
                    CachedServerUtil s = this.cachedServers.get(i);
                    boolean activeBeacon = beaconMgr.isActiveForServer(s.view.rackPos(), s.baseU);
                    boolean rowHov = (i == hovRow);
                    if (activeBeacon || rowHov) {
                        g.fill(rpx + 2, ry, rpx + RACKS_PANEL_W - 5, ry + SERVER_ROW_H - 1,
                                activeBeacon ? UiTokens.MODULE_SELECTED_FILL : UiTokens.SLOT_SURFACE_HOVER);
                    }
                    g.fill(rpx + 3, ry + 1, rpx + 5, ry + SERVER_ROW_H - 3, s.barColor);
                    g.text(this.font, s.titleLine, rpx + 8, ry + 1, UiTokens.TEXT_PRIMARY, false);
                    if (activeBeacon) {
                        StatusBadge.drawRight(g, this.font, rpx + RACKS_PANEL_W - 7, ry, this.lblLocBadge, UiTokens.ACCENT_CYAN);
                    }
                    TelemetryBar.drawSimple(g, rpx + 8, ry + 12, 42, 5, s.bwRatio, s.barColor);
                    drawScaledLine(g, s.metricsLine, rpx + 54, ry + 11.5f, 0.74f, UiTokens.TEXT_SECONDARY);
                    ry += SERVER_ROW_H;
                }
                drawScrollbar(g, rpx + RACKS_PANEL_W - 4, rpy + 16, SERVERS_VISIBLE * SERVER_ROW_H,
                        this.serversScroll, this.cachedServers.size(), SERVERS_VISIBLE);
            }
        }

        // Subnets panel
        int spx = x + SUBNETS_PANEL_X;
        SharpPanel.drawPanel(g, spx, rpy, SUBNETS_PANEL_W, TOPO_LIST_H);
        g.text(this.font, this.lblSubnets, spx + 5, rpy + 4, UiTokens.ACCENT_CYAN, false);
        g.horizontalLine(spx + 1, spx + SUBNETS_PANEL_W - 2, rpy + 15, UiTokens.BORDER_LINE);
        int sy = y + TOPO_LIST_ROWS_Y;
        if (this.cachedSubnets.isEmpty()) {
            g.text(this.font, this.lblNoSubnets, spx + 6, sy, UiTokens.TEXT_SECONDARY, false);
        } else {
            for (int i = this.subnetsScroll; i < Math.min(this.cachedSubnets.size(), this.subnetsScroll + SUBNETS_VISIBLE); i++) {
                CachedSubnet s = this.cachedSubnets.get(i);
                g.text(this.font, s.title, spx + 5, sy, UiTokens.TEXT_PRIMARY, false);
                StatusBadge.drawRight(g, this.font, spx + SUBNETS_PANEL_W - 5, sy - 1, s.hopText, s.hopColor);
                drawScaledLine(g, s.detail, spx + 5, sy + 11, 0.78f, UiTokens.TEXT_SECONDARY);
                g.horizontalLine(spx + 4, spx + SUBNETS_PANEL_W - 5, sy + 22, UiTokens.GRID_LINE_SUBTLE);
                sy += SUBNET_ROW_H;
            }
            drawScrollbar(g, spx + SUBNETS_PANEL_W - 4, rpy + 16, SUBNETS_VISIBLE * SUBNET_ROW_H,
                    this.subnetsScroll, this.cachedSubnets.size(), SUBNETS_VISIBLE);
        }
    }

    private void drawRecipesTab(GuiGraphicsExtractor g, int x, int y, int mouseX, int mouseY) {
        SharpPanel.drawPanel(g, x + INNER_X, y + REC_BAR_Y, INNER_W, REC_BAR_H);
        int cw = this.font.width(this.recipeCountLabel);
        g.text(this.font, this.recipeCountLabel, x + INNER_X + INNER_W - 6 - cw, y + REC_BAR_Y + 4, UiTokens.TEXT_SECONDARY, false);

        int tx = x + INNER_X;
        int ty = y + REC_TABLE_Y;
        SharpPanel.drawPanel(g, tx, ty, INNER_W, REC_TABLE_H);
        g.fill(tx + 1, ty + 1, tx + INNER_W - 1, ty + REC_HEADER_H, UiTokens.BG_DEEP);
        g.horizontalLine(tx + 1, tx + INNER_W - 2, ty + REC_HEADER_H, UiTokens.BORDER_LINE);
        g.text(this.font, this.lblColOutput, tx + 6, ty + 3, UiTokens.TEXT_SECONDARY, false);
        g.text(this.font, this.lblColMode, tx + 140, ty + 3, UiTokens.TEXT_SECONDARY, false);
        g.text(this.font, this.lblColCpu, tx + 212, ty + 3, UiTokens.TEXT_SECONDARY, false);
        g.text(this.font, this.lblColFe, tx + 252, ty + 3, UiTokens.TEXT_SECONDARY, false);
        g.text(this.font, this.lblColSource, tx + 296, ty + 3, UiTokens.TEXT_SECONDARY, false);

        int rowY = ty + REC_HEADER_H + 1;
        for (int i = this.recipesScroll; i < Math.min(this.filteredRecipes.size(), this.recipesScroll + REC_VISIBLE); i++) {
            CachedRecipeRow r = this.filteredRecipes.get(i);
            boolean hov = !this.modalOpen && mouseX >= tx + 1 && mouseX < tx + INNER_W - 6 && mouseY >= rowY && mouseY < rowY + REC_ROW_H;
            if (hov) {
                g.fill(tx + 1, rowY, tx + INNER_W - 5, rowY + REC_ROW_H, UiTokens.SLOT_SURFACE_HOVER);
            }
            if (!r.icon.isEmpty()) {
                g.fakeItem(r.icon, tx + 3, rowY);
            }
            g.text(this.font, r.outCol, tx + 22, rowY + 4, UiTokens.TEXT_PRIMARY, false);
            StatusBadge.draw(g, this.font, tx + 140, rowY + 2, r.modeLabel, r.modeColor);
            g.text(this.font, r.cpuTxt, tx + 212, rowY + 4, r.scaled ? UiTokens.STATUS_AMBER : UiTokens.TEXT_PRIMARY, false);
            g.text(this.font, r.feTxt, tx + 252, rowY + 4, UiTokens.TEXT_SECONDARY, false);
            g.text(this.font, r.sourceLabel, tx + 296, rowY + 4, UiTokens.TEXT_SECONDARY, false);
            g.horizontalLine(tx + 2, tx + INNER_W - 6, rowY + REC_ROW_H - 1, UiTokens.GRID_LINE_SUBTLE);
            rowY += REC_ROW_H;
        }
        drawScrollbar(g, tx + INNER_W - 4, ty + REC_HEADER_H + 1, REC_VISIBLE * REC_ROW_H,
                this.recipesScroll, this.filteredRecipes.size(), REC_VISIBLE);
    }

    private void extractCraftingModal(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(this.leftPos + 1, this.topPos + UiTokens.HEADER_HEIGHT,
                this.leftPos + this.imageWidth - 1, this.topPos + this.imageHeight - 1, UiTokens.MODAL_BACKDROP);
        int mx = modalX();
        int my = modalY();
        SharpPanel.draw(g, mx, my, MODAL_W, MODAL_H, UiTokens.PANEL_SURFACE, UiTokens.ACCENT_CYAN, false);

        // Header
        g.fill(mx + 1, my + 1, mx + MODAL_W - 1, my + 18, UiTokens.BG_DEEP);
        g.horizontalLine(mx + 1, mx + MODAL_W - 2, my + 18, UiTokens.BORDER_LINE);
        if (!this.modalTargetIcon.isEmpty()) {
            g.fakeItem(this.modalTargetIcon, mx + 4, my + 1);
        }
        g.text(this.font, this.modalTargetName, mx + 24, my + 5, UiTokens.TEXT_PRIMARY, false);
        int tw = this.font.width(this.lblModalTitle);
        g.text(this.font, this.lblModalTitle, mx + MODAL_W - 6 - tw, my + 5, UiTokens.ACCENT_CYAN, false);

        // Amount EditBox + quick buttons
        if (this.modalAmountBox != null) {
            this.modalAmountBox.setX(mx + 6);
            this.modalAmountBox.setY(my + 22);
            this.modalAmountBox.extractRenderState(g, mouseX, mouseY, partialTick);
        }
        drawInlineBtn(g, mx + 72, my + 22, 22, 12, "+1", UiTokens.BORDER_LINE, mouseX, mouseY);
        drawInlineBtn(g, mx + 96, my + 22, 26, 12, "+16", UiTokens.BORDER_LINE, mouseX, mouseY);
        drawInlineBtn(g, mx + 124, my + 22, 26, 12, "+64", UiTokens.BORDER_LINE, mouseX, mouseY);
        drawInlineBtn(g, mx + 152, my + 22, 26, 12, "+1K", UiTokens.BORDER_LINE, mouseX, mouseY);
        drawInlineBtn(g, mx + 180, my + 22, 22, 12, "×4", UiTokens.BORDER_LINE, mouseX, mouseY);
        drawInlineBtn(g, mx + MODAL_W - 50, my + 22, 44, 12, this.lblModalPlan, UiTokens.ACCENT_CYAN, mouseX, mouseY);

        // Status badge row
        int sy = my + 38;
        boolean compiling = this.planPreview == null
                || this.planPreview.state() == TerminalPlanPreviewPayload.STATE_QUEUED
                || this.planPreview.state() == TerminalPlanPreviewPayload.STATE_COMPILING;
        boolean readyOk = !compiling
                && this.planPreview.state() == TerminalPlanPreviewPayload.STATE_READY
                && this.planPreview.compileStatus() == CompileStatus.OK;
        boolean failed = !compiling && !readyOk;

        if (compiling) {
            g.text(this.font, this.modalStatusText, mx + 6, sy + 2, this.modalStatusColor, false);
            TelemetryBar.drawSimple(g, mx + 148, sy + 3, MODAL_W - 154, 6, 0.45, UiTokens.ACCENT_CYAN);
        } else {
            StatusBadge.draw(g, this.font, mx + 6, sy, this.modalStatusText, this.modalStatusColor);
        }

        // Telemetry summary row
        int sumY = my + 52;
        if (!compiling && !this.modalSummaryLine.isEmpty()) {
            g.text(this.font, clipToWidth(this.modalSummaryLine, MODAL_W - 12), mx + 6, sumY, UiTokens.TEXT_SECONDARY, false);
        }

        // Material table
        int matY = my + 64;
        SharpPanel.draw(g, mx + 6, matY, MODAL_W - 12, 82, UiTokens.BG_DEEP, UiTokens.BORDER_LINE, false);
        if (this.modalMaterials.isEmpty()) {
            if (failed) {
                String errMsg = this.modalErrorReason.isEmpty() ? this.lblModalFailed : this.modalErrorReason;
                g.text(this.font, clipToWidth(errMsg, MODAL_W - 24), mx + 12, matY + 8, UiTokens.STATUS_CRIMSON, false);
            } else if (readyOk) {
                g.text(this.font, this.lblModalNoMat, mx + 12, matY + 8, UiTokens.TEXT_SECONDARY, false);
            }
        } else {
            int ry = matY + 3;
            for (int i = this.modalMatScroll; i < Math.min(this.modalMaterials.size(), this.modalMatScroll + MAT_VISIBLE); i++) {
                CachedMaterialLine m = this.modalMaterials.get(i);
                if (!m.icon.isEmpty()) {
                    g.fakeItem(m.icon, mx + 9, ry - 2);
                }
                g.text(this.font, m.name, mx + 28, ry + 2, m.color == UiTokens.STATUS_CRIMSON ? UiTokens.STATUS_CRIMSON : UiTokens.TEXT_PRIMARY, false);
                int qw = this.font.width(m.qtyLine);
                g.text(this.font, m.qtyLine, mx + MODAL_W - 14 - qw, ry + 2, m.color, false);
                ry += MAT_ROW_H;
            }
            drawScrollbar(g, mx + MODAL_W - 10, matY + 1, 80, this.modalMatScroll, this.modalMaterials.size(), MAT_VISIBLE);
        }

        // Pin checkbox row
        int pinY = my + 151;
        g.fill(mx + 6, pinY, mx + 15, pinY + 9, UiTokens.SLOT_SURFACE);
        g.outline(mx + 6, pinY, 9, 9, this.modalPinInRam ? UiTokens.ACCENT_CYAN : UiTokens.BORDER_LINE);
        if (this.modalPinInRam) {
            g.fill(mx + 8, pinY + 2, mx + 13, pinY + 7, UiTokens.ACCENT_CYAN);
        }
        g.text(this.font, this.lblModalPin, mx + 19, pinY + 1, UiTokens.TEXT_PRIMARY, false);
        if (!this.modalPinHint.isEmpty()) {
            int hw = this.font.width(this.modalPinHint);
            g.text(this.font, this.modalPinHint, mx + MODAL_W - 6 - hw, pinY + 1, this.modalPinHintColor, false);
        }

        // Error reason & action buttons
        int actY = my + 166;
        if (!this.modalErrorReason.isEmpty() && !this.modalMaterials.isEmpty()) {
            g.text(this.font, clipToWidth(this.modalErrorReason, MODAL_W - 12), mx + 6, actY, UiTokens.STATUS_CRIMSON, false);
        }
        int btnY = my + 182;
        if (this.modalPinPlanBtn != null) {
            this.modalPinPlanBtn.setX(mx + MODAL_W - 192);
            this.modalPinPlanBtn.setY(btnY);
            this.modalPinPlanBtn.active = this.modalCanPin;
            this.modalPinPlanBtn.visible = true;
            this.modalPinPlanBtn.setMessage(Component.literal(this.lblModalPinPlan));
            this.modalPinPlanBtn.extractRenderState(g, mouseX, mouseY, partialTick);
        }
        drawInlineBtn(g, mx + MODAL_W - 134, btnY, 74, 14, this.lblModalStart,
                this.modalCanStart ? UiTokens.STATUS_EMERALD : UiTokens.BORDER_LINE, this.modalCanStart, mouseX, mouseY);
        drawInlineBtn(g, mx + MODAL_W - 56, btnY, 50, 14, this.lblModalCancel,
                UiTokens.STATUS_CRIMSON, true, mouseX, mouseY);
    }

    private void drawInlineBtn(GuiGraphicsExtractor g, int bx, int by, int bw, int bh, String text, int accent, int mx, int my) {
        drawInlineBtn(g, bx, by, bw, bh, text, accent, true, mx, my);
    }

    private void drawInlineBtn(GuiGraphicsExtractor g, int bx, int by, int bw, int bh, String text, int accent, boolean enabled, int mx, int my) {
        boolean hov = enabled && mx >= bx && mx < bx + bw && my >= by && my < by + bh;
        int bg = !enabled ? UiTokens.BG_DEEP : (hov ? UiTokens.SLOT_SURFACE_HOVER : UiTokens.SLOT_SURFACE);
        int border = !enabled ? UiTokens.BORDER_LINE : (hov ? accent : UiTokens.BORDER_LINE);
        int fg = !enabled ? UiTokens.TEXT_SECONDARY : (hov ? accent : UiTokens.TEXT_PRIMARY);
        g.fill(bx, by, bx + bw, by + bh, bg);
        g.outline(bx, by, bw, bh, border);
        int tw = this.font.width(text);
        g.text(this.font, text, bx + (bw - tw) / 2, by + (bh - 8) / 2, fg, false);
    }

    private static void drawScrollbar(GuiGraphicsExtractor g, int sx, int sy, int h, int scroll, int total, int visible) {
        if (total <= visible || h <= 4) {
            return;
        }
        g.fill(sx, sy, sx + 3, sy + h, UiTokens.BG_DEEP);
        int thumbH = Math.max(8, (h * visible) / total);
        int maxScroll = total - visible;
        int thumbY = sy + ((h - thumbH) * scroll) / Math.max(1, maxScroll);
        g.fill(sx, thumbY, sx + 3, thumbY + thumbH, UiTokens.ACCENT_CYAN);
    }

    // -------------------------------------------------------------------------
    // Tooltips (pre-built Component lists cached on delta!)
    // -------------------------------------------------------------------------

    @Override
    protected void extractTooltip(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (this.modalOpen) {
            return;
        }
        if (this.activeApp == DesktopAppId.STORAGE) {
            if (this.stgTypeBtn != null && this.stgTypeBtn.visible && this.stgTypeBtn.isHovered()) {
                g.setComponentTooltipForNextFrame(this.font, this.stgTypeTooltip, mouseX, mouseY);
                return;
            }
            if (this.stgSortBtn != null && this.stgSortBtn.visible && this.stgSortBtn.isHovered()) {
                g.setComponentTooltipForNextFrame(this.font, this.stgSortTooltip, mouseX, mouseY);
                return;
            }
            if (this.stgViewBtn != null && this.stgViewBtn.visible && this.stgViewBtn.isHovered()) {
                g.setComponentTooltipForNextFrame(this.font, this.stgViewTooltip, mouseX, mouseY);
                return;
            }
            if (this.craftClearBtn != null && this.craftClearBtn.visible && this.craftClearBtn.isHovered()) {
                g.setComponentTooltipForNextFrame(this.font, this.craftClearTooltip, mouseX, mouseY);
                return;
            }
            if (this.craftRefillBtn != null && this.craftRefillBtn.visible && this.craftRefillBtn.isHovered()) {
                g.setComponentTooltipForNextFrame(this.font,
                        this.menu.isAutoRefillEnabled() ? this.craftRefillOnTooltip : this.craftRefillOffTooltip,
                        mouseX, mouseY);
                return;
            }
            int idx = hoveredStorageCell(mouseX, mouseY);
            if (idx >= 0 && idx < this.filteredStorageItems.size()) {
                g.setComponentTooltipForNextFrame(this.font, this.filteredStorageItems.get(idx).tooltip, mouseX, mouseY);
                return;
            }
            super.extractTooltip(g, mouseX, mouseY);
            return;
        }
        if (this.activeApp == DesktopAppId.COMPUTE) {
            if (!this.ramTooltip.isEmpty()
                    && mouseX >= this.leftPos + RAM_CARD_X && mouseX < this.leftPos + RAM_CARD_X + CARD_W
                    && mouseY >= this.topPos + COMP_CARD_Y && mouseY < this.topPos + COMP_CARD_Y + COMP_CARD_H) {
                g.setComponentTooltipForNextFrame(this.font, this.ramTooltip, mouseX, mouseY);
                return;
            }
            int pIdx = hoveredPinnedRow(mouseX, mouseY);
            if (pIdx >= 0 && pIdx < this.cachedPinnedPlans.size()) {
                List<Component> staleTip = this.cachedPinnedPlans.get(pIdx).staleTooltip;
                if (!staleTip.isEmpty()) {
                    g.setComponentTooltipForNextFrame(this.font, staleTip, mouseX, mouseY);
                    return;
                }
            }
        }
    }

    private void unusedLegacyTooltipTail(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int tab = -1;
        if (tab == TerminalMenu.TAB_STORAGE) {
            if (this.stgTypeBtn != null && this.stgTypeBtn.visible && this.stgTypeBtn.isHovered()) {
                g.setComponentTooltipForNextFrame(this.font, this.stgTypeTooltip, mouseX, mouseY);
                return;
            }
            if (this.stgSortBtn != null && this.stgSortBtn.visible && this.stgSortBtn.isHovered()) {
                g.setComponentTooltipForNextFrame(this.font, this.stgSortTooltip, mouseX, mouseY);
                return;
            }
            if (this.stgViewBtn != null && this.stgViewBtn.visible && this.stgViewBtn.isHovered()) {
                g.setComponentTooltipForNextFrame(this.font, this.stgViewTooltip, mouseX, mouseY);
                return;
            }
            if (this.craftClearBtn != null && this.craftClearBtn.visible && this.craftClearBtn.isHovered()) {
                g.setComponentTooltipForNextFrame(this.font, this.craftClearTooltip, mouseX, mouseY);
                return;
            }
            if (this.craftRefillBtn != null && this.craftRefillBtn.visible && this.craftRefillBtn.isHovered()) {
                g.setComponentTooltipForNextFrame(this.font,
                        this.menu.isAutoRefillEnabled() ? this.craftRefillOnTooltip : this.craftRefillOffTooltip,
                        mouseX, mouseY);
                return;
            }
            int idx = hoveredStorageCell(mouseX, mouseY);
            if (idx >= 0 && idx < this.filteredStorageItems.size()) {
                g.setComponentTooltipForNextFrame(this.font, this.filteredStorageItems.get(idx).tooltip, mouseX, mouseY);
                return;
            }
        } else if (tab == TerminalMenu.TAB_COMPUTE_JOBS) {
            if (!this.ramTooltip.isEmpty()
                    && mouseX >= this.leftPos + RAM_CARD_X && mouseX < this.leftPos + RAM_CARD_X + CARD_W
                    && mouseY >= this.topPos + COMP_CARD_Y && mouseY < this.topPos + COMP_CARD_Y + COMP_CARD_H) {
                g.setComponentTooltipForNextFrame(this.font, this.ramTooltip, mouseX, mouseY);
                return;
            }
            int pIdx = hoveredPinnedRow(mouseX, mouseY);
            if (pIdx >= 0 && pIdx < this.cachedPinnedPlans.size()) {
                List<Component> staleTip = this.cachedPinnedPlans.get(pIdx).staleTooltip;
                if (!staleTip.isEmpty()) {
                    g.setComponentTooltipForNextFrame(this.font, staleTip, mouseX, mouseY);
                    return;
                }
            }
        } else if (tab == TerminalMenu.TAB_TOPOLOGY) {
            if (this.topoDiagMode == TOPO_MODE_RACKS) {
                int rIdx = hoveredRackRow(mouseX, mouseY);
                if (rIdx >= 0 && rIdx < this.cachedRacks.size()) {
                    g.setComponentTooltipForNextFrame(this.font, this.cachedRacks.get(rIdx).tooltip, mouseX, mouseY);
                    return;
                }
            } else {
                int sIdx = hoveredServerRow(mouseX, mouseY);
                if (sIdx >= 0 && sIdx < this.cachedServers.size()) {
                    g.setComponentTooltipForNextFrame(this.font, this.cachedServers.get(sIdx).tooltip, mouseX, mouseY);
                    return;
                }
            }
        } else if (tab == TerminalMenu.TAB_RECIPES_KERNELS) {
            int recIdx = hoveredRecipeRow(mouseX, mouseY);
            if (recIdx >= 0 && recIdx < this.filteredRecipes.size()) {
                CachedRecipeRow r = this.filteredRecipes.get(recIdx);
                if (!r.cpuTooltip.isEmpty() && mouseX >= this.leftPos + INNER_X + 210 && mouseX < this.leftPos + INNER_X + 252) {
                    g.setComponentTooltipForNextFrame(this.font, r.cpuTooltip, mouseX, mouseY);
                    return;
                }
            }
        } else if (tab == TerminalMenu.TAB_STORAGE_TREE) {
            int rowIdx = hoveredHsmRow(mouseX, mouseY);
            if (rowIdx >= 0 && rowIdx < this.hsmTreeRows.size()) {
                CachedHsmTreeRow row = this.hsmTreeRows.get(rowIdx);
                if (!row.tooltip.isEmpty()) {
                    g.setComponentTooltipForNextFrame(this.font, row.tooltip, mouseX, mouseY);
                    return;
                }
            }
        }
        super.extractTooltip(g, mouseX, mouseY);
    }

    // -------------------------------------------------------------------------
    // Input Handling
    // -------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (this.modalOpen) {
            return handleModalClick(event, doubleClick);
        }

        if (event.button() == 0) {
            DesktopAppId clickedApp = this.desktopFrame.hitTestSidebar(event.x(), event.y());
            if (clickedApp != null) {
                selectApp(clickedApp);
                return true;
            }
        }

        switch (this.activeApp) {
            case VOLUMES -> {
                if (this.volumesView.mouseClicked(event, doubleClick)) {
                    return true;
                }
                return super.mouseClicked(event, doubleClick);
            }
            case NETWORK -> {
                if (this.networkView.mouseClicked(event, doubleClick)) {
                    return true;
                }
                return super.mouseClicked(event, doubleClick);
            }
            case ROUTING -> {
                if (this.routingView.mouseClicked(event, doubleClick)) {
                    return true;
                }
                return super.mouseClicked(event, doubleClick);
            }
            case WIRELESS -> {
                if (this.wirelessView.mouseClicked(event, doubleClick)) {
                    return true;
                }
                return super.mouseClicked(event, doubleClick);
            }
            case TELEMETRY -> {
                if (this.telemetryView.mouseClicked(event, doubleClick)) {
                    return true;
                }
                return super.mouseClicked(event, doubleClick);
            }
            default -> {
            }
        }

        int tab = (this.activeApp == DesktopAppId.COMPUTE) ? TerminalMenu.TAB_COMPUTE_JOBS : TerminalMenu.TAB_STORAGE;
        if (tab == TerminalMenu.TAB_STORAGE) {
            // Left mini JOBS panel click -> jump to Tab 1 (COMPUTE & JOBS)
            int lx = this.leftPos + STG_STATS_X;
            int ljy = this.topPos + STG_JOBS_Y;
            if (event.x() >= lx && event.x() < lx + STG_STATS_W && event.y() >= ljy && event.y() < ljy + STG_JOBS_H) {
                selectTab(TerminalMenu.TAB_COMPUTE_JOBS);
                return true;
            }
            int gx = this.leftPos + GRID_X;
            int gy = this.topPos + GRID_Y;
            boolean inGrid = event.x() >= gx && event.x() < gx + GRID_COLS * CELL_SIZE
                    && event.y() >= gy && event.y() < gy + GRID_ROWS * CELL_SIZE;
            if (inGrid) {
                if (!this.menu.getCarried().isEmpty()) {
                    ClientPacketDistributor.sendToServer(
                            TerminalActionPayload.storageInsertCarried(event.button() == 1));
                    return true;
                }
                int idx = hoveredStorageCell(event.x(), event.y());
                if (idx >= 0 && idx < this.filteredStorageItems.size()) {
                    CachedStorageItem item = this.filteredStorageItems.get(idx);
                    TerminalStorageDeltaPayload.StorageEntryView e = item.entry;
                    boolean openModal = (event.button() == 2 && e.craftable())
                            || (event.button() == 0 && !event.hasShiftDown() && e.craftable() && e.amount() <= 0L);
                    if (openModal) {
                        openCraftingModal(e.resourceKey(), e.resourceId(), e.resourceKind(), item.displayName, item.icon, 1L);
                        return true;
                    }
                    if (e.amount() > 0L) {
                        int mode;
                        if (event.button() == 0 && event.hasShiftDown()) {
                            mode = TerminalActionPayload.EXTRACT_TO_INVENTORY;
                        } else if (event.button() == 1 && event.hasShiftDown()) {
                            mode = TerminalActionPayload.EXTRACT_SINGLE;
                        } else if (event.button() == 1) {
                            mode = TerminalActionPayload.EXTRACT_HALF_STACK;
                        } else {
                            mode = TerminalActionPayload.EXTRACT_FULL_STACK;
                        }
                        ClientPacketDistributor.sendToServer(
                                TerminalActionPayload.storageExtract(e.resourceKey(), mode));
                    }
                    return true;
                }
            }
        } else if (tab == TerminalMenu.TAB_COMPUTE_JOBS) {
            int jpx = this.leftPos + INNER_X;
            int rowY = this.topPos + JOBS_PANEL_Y + 13;
            for (int i = this.jobsScroll; i < Math.min(this.cachedActiveJobs.size(), this.jobsScroll + JOBS_VISIBLE); i++) {
                if (inRect(event.x(), event.y(), jpx + JOBS_BTN_CANCEL_X - INNER_X, rowY + 1, 34, 11)) {
                    ClientPacketDistributor.sendToServer(
                            TerminalActionPayload.cancelJob(this.cachedActiveJobs.get(i).jobId));
                    return true;
                }
                rowY += JOBS_ROW_H;
            }
            int pRowY = this.topPos + PINS_PANEL_Y + 14;
            for (int i = this.pinsScroll; i < Math.min(this.cachedPinnedPlans.size(), this.pinsScroll + PINS_VISIBLE); i++) {
                CachedPinnedPlan p = this.cachedPinnedPlans.get(i);
                if (p.canStart && inRect(event.x(), event.y(), jpx + PINS_BTN_START_X - INNER_X, pRowY, 36, 11)) {
                    ClientPacketDistributor.sendToServer(TerminalActionPayload.startPinnedPlan(p.planId));
                    return true;
                }
                if (inRect(event.x(), event.y(), jpx + PINS_BTN_UNPIN_X - INNER_X, pRowY, 34, 11)) {
                    ClientPacketDistributor.sendToServer(TerminalActionPayload.unpinPlan(p.planId));
                    return true;
                }
                pRowY += PINS_ROW_H;
            }
        } else if (tab == TerminalMenu.TAB_TOPOLOGY && event.button() == 0) {
            Identifier dimId = currentClientDimensionId();
            if (dimId != null) {
                if (this.topoDiagMode == TOPO_MODE_RACKS) {
                    int rIdx = hoveredRackRow(event.x(), event.y());
                    if (rIdx >= 0 && rIdx < this.cachedRacks.size()) {
                        CachedRackHealth r = this.cachedRacks.get(rIdx);
                        ServerLocatorBeaconManager.getInstance().toggleRack(r.pos, dimId, r.beaconLabel);
                        refreshWidgetVisibility();
                        return true;
                    }
                } else {
                    int sIdx = hoveredServerRow(event.x(), event.y());
                    if (sIdx >= 0 && sIdx < this.cachedServers.size()) {
                        CachedServerUtil s = this.cachedServers.get(sIdx);
                        ServerLocatorBeaconManager.getInstance().toggleServer(
                                s.view.rackPos(),
                                s.view.rackFacing(),
                                s.baseU,
                                s.heightU,
                                dimId,
                                s.beaconLabel
                        );
                        refreshWidgetVisibility();
                        return true;
                    }
                }
            }
            int spx = this.leftPos + SUBNETS_PANEL_X;
            int sy = this.topPos + TOPO_LIST_ROWS_Y;
            for (int i = this.subnetsScroll; i < Math.min(this.cachedSubnets.size(), this.subnetsScroll + SUBNETS_VISIBLE); i++) {
                if (inRect(event.x(), event.y(), spx + 2, sy - 1, SUBNETS_PANEL_W - 8, SUBNET_ROW_H)) {
                    CachedSubnet sub = this.cachedSubnets.get(i);
                    if (sub.routerId() > 0L) {
                        ClientPacketDistributor.sendToServer(TerminalActionPayload.openRouterOverlay(sub.routerId()));
                        return true;
                    }
                }
                sy += SUBNET_ROW_H;
            }
        } else if (tab == TerminalMenu.TAB_RECIPES_KERNELS) {
            int recIdx = hoveredRecipeRow(event.x(), event.y());
            if (recIdx >= 0 && recIdx < this.filteredRecipes.size()) {
                CachedRecipeRow r = this.filteredRecipes.get(recIdx);
                openCraftingModal(
                        r.view.outputKey(),
                        r.view.outputId(),
                        r.view.outputKind(),
                        r.outputName,
                        r.icon,
                        Math.max(1L, r.view.outputAmount())
                );
                return true;
            }
        } else if (tab == TerminalMenu.TAB_STORAGE_TREE) {
            if (handleStorageTreeClick(event.x(), event.y(), event.button(), event.hasShiftDown())) {
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private @Nullable Identifier currentClientDimensionId() {
        if (this.minecraft != null && this.minecraft.level != null) {
            return this.minecraft.level.dimension().identifier();
        }
        return null;
    }

    private boolean handleModalClick(MouseButtonEvent event, boolean doubleClick) {
        int mx = modalX();
        int my = modalY();
        if (!inRect(event.x(), event.y(), mx, my, MODAL_W, MODAL_H)) {
            closeCraftingModal(true);
            return true;
        }
        if (this.modalAmountBox != null) {
            boolean inBox = inRect(event.x(), event.y(), mx + 6, my + 22, 62, 12);
            this.modalAmountBox.setFocused(inBox);
            if (inBox) {
                return this.modalAmountBox.mouseClicked(event, doubleClick);
            }
        }
        if (inRect(event.x(), event.y(), mx + 72, my + 22, 22, 12)) {
            setModalAmount(this.modalAmount + 1L);
            return true;
        }
        if (inRect(event.x(), event.y(), mx + 96, my + 22, 26, 12)) {
            setModalAmount(this.modalAmount + 16L);
            return true;
        }
        if (inRect(event.x(), event.y(), mx + 124, my + 22, 26, 12)) {
            setModalAmount(this.modalAmount + 64L);
            return true;
        }
        if (inRect(event.x(), event.y(), mx + 152, my + 22, 26, 12)) {
            setModalAmount(this.modalAmount + 1_000L);
            return true;
        }
        if (inRect(event.x(), event.y(), mx + 180, my + 22, 22, 12)) {
            setModalAmount(this.modalAmount * 4L);
            return true;
        }
        if (inRect(event.x(), event.y(), mx + MODAL_W - 50, my + 22, 44, 12)) {
            requestModalPlan();
            return true;
        }
        // Pin checkbox
        if (inRect(event.x(), event.y(), mx + 6, my + 150, 130, 12)) {
            this.modalPinInRam = !this.modalPinInRam;
            return true;
        }
        // [PIN PLAN]
        if (this.modalPinPlanBtn != null && this.modalPinPlanBtn.mouseClicked(event, doubleClick)) {
            return true;
        }
        // [START JOB]
        if (inRect(event.x(), event.y(), mx + MODAL_W - 134, my + 182, 74, 14)) {
            if (this.modalCanStart && this.planPreview != null && this.planPreview.requestId() > 0L) {
                ClientPacketDistributor.sendToServer(
                        TerminalActionPayload.confirmCraftPlan(this.planPreview.requestId(), this.modalPinInRam));
                closeCraftingModal(false);
            }
            return true;
        }
        // [CANCEL]
        if (inRect(event.x(), event.y(), mx + MODAL_W - 56, my + 182, 50, 14)) {
            closeCraftingModal(true);
            return true;
        }
        // Absorb all clicks inside modal bounds so underlying UI never fires.
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (!this.modalOpen) {
            boolean handled = switch (this.activeApp) {
                case VOLUMES -> this.volumesView.mouseDragged(event, dragX, dragY);
                case NETWORK -> this.networkView.mouseDragged(event, dragX, dragY);
                case ROUTING -> this.routingView.mouseDragged(event, dragX, dragY);
                case WIRELESS -> this.wirelessView.mouseDragged(event, dragX, dragY);
                case TELEMETRY -> this.telemetryView.mouseDragged(event, dragX, dragY);
                default -> false;
            };
            if (handled) {
                return true;
            }
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (!this.modalOpen) {
            boolean handled = switch (this.activeApp) {
                case VOLUMES -> this.volumesView.mouseReleased(event);
                case NETWORK -> this.networkView.mouseReleased(event);
                case ROUTING -> this.routingView.mouseReleased(event);
                case WIRELESS -> this.wirelessView.mouseReleased(event);
                case TELEMETRY -> this.telemetryView.mouseReleased(event);
                default -> false;
            };
            if (handled) {
                return true;
            }
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int delta = (scrollY > 0) ? -1 : 1;
        if (this.modalOpen) {
            int max = Math.max(0, this.modalMaterials.size() - MAT_VISIBLE);
            this.modalMatScroll = Math.clamp(this.modalMatScroll + delta, 0, max);
            return true;
        }
        switch (this.activeApp) {
            case VOLUMES -> {
                if (this.volumesView.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
                    return true;
                }
            }
            case NETWORK -> {
                if (this.networkView.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
                    return true;
                }
            }
            case ROUTING -> {
                if (this.routingView.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
                    return true;
                }
            }
            case WIRELESS -> {
                if (this.wirelessView.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
                    return true;
                }
            }
            case TELEMETRY -> {
                if (this.telemetryView.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
                    return true;
                }
            }
            case STORAGE -> {
                int max = Math.max(0, (this.filteredStorageItems.size() + GRID_COLS - 1) / GRID_COLS - GRID_ROWS);
                this.storageScrollRow = Math.clamp(this.storageScrollRow + delta, 0, max);
                return true;
            }
            case COMPUTE -> {
                if (mouseY < this.topPos + RECENT_PANEL_Y) {
                    this.jobsScroll = Math.clamp(this.jobsScroll + delta, 0, Math.max(0, this.cachedActiveJobs.size() - JOBS_VISIBLE));
                } else if (mouseY < this.topPos + PINS_PANEL_Y) {
                    this.recentJobsScroll = Math.clamp(this.recentJobsScroll + delta, 0, Math.max(0, this.cachedCompletedJobs.size() - RECENT_VISIBLE));
                } else {
                    this.pinsScroll = Math.clamp(this.pinsScroll + delta, 0, Math.max(0, this.cachedPinnedPlans.size() - PINS_VISIBLE));
                }
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.modalOpen) {
            if (event.isEscape()) {
                closeCraftingModal(true);
                return true;
            }
            if (this.modalAmountBox != null && this.modalAmountBox.isFocused()) {
                if (event.isConfirmation()) {
                    requestModalPlan();
                    return true;
                }
                if (this.modalAmountBox.keyPressed(event) || this.modalAmountBox.canConsumeInput()) {
                    return true;
                }
            }
            return true;
        }

        // Delegate keyboard input directly to focused desktop app EditBoxes (blocks E from closing screen).
        switch (this.activeApp) {
            case VOLUMES -> {
                if (this.volumesView.hasFocusedTextInput()) {
                    if (event.isEscape()) {
                        this.volumesView.clearTextFocus();
                        return true;
                    }
                    this.volumesView.keyPressed(event);
                    return true;
                }
            }
            case NETWORK -> {
                if (this.networkView.isTextInputFocused()) {
                    this.networkView.keyPressed(event);
                    return true;
                }
            }
            case ROUTING -> {
                if (this.routingView.hasFocusedEditBox()) {
                    if (event.isEscape()) {
                        this.routingView.clearEditBoxFocus();
                        return true;
                    }
                    this.routingView.keyPressed(event);
                    return true;
                }
            }
            case WIRELESS -> {
                if (this.wirelessView.hasFocusedInput()) {
                    if (event.isEscape()) {
                        this.wirelessView.clearFocus();
                        return true;
                    }
                    this.wirelessView.keyPressed(event);
                    return true;
                }
            }
            case STORAGE -> {
                if (this.storageSearchBox != null && this.storageSearchBox.isFocused()) {
                    if (event.isEscape()) {
                        this.storageSearchBox.setFocused(false);
                        this.setFocused(null);
                        return true;
                    }
                    if (this.storageSearchBox.keyPressed(event) || this.storageSearchBox.canConsumeInput()) {
                        return true;
                    }
                }
            }
            default -> {
            }
        }

        if (event.isCycleFocus()) {
            int count = DesktopAppId.count();
            int step = event.hasShiftDown() ? (count - 1) : 1;
            selectApp(DesktopAppId.fromOrdinal((this.activeApp.ordinal() + step) % count));
            return true;
        }
        int digit = event.getDigit();
        if (digit >= 1 && digit <= DesktopAppId.count()) {
            selectApp(DesktopAppId.fromOrdinal(digit - 1));
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (this.modalOpen) {
            if (this.modalAmountBox != null && this.modalAmountBox.isFocused()) {
                return this.modalAmountBox.charTyped(event);
            }
            return true;
        }
        switch (this.activeApp) {
            case VOLUMES -> {
                if (this.volumesView.charTyped(event)) {
                    return true;
                }
            }
            case NETWORK -> {
                if (this.networkView.charTyped(event)) {
                    return true;
                }
            }
            case ROUTING -> {
                if (this.routingView.charTyped(event)) {
                    return true;
                }
            }
            case WIRELESS -> {
                if (this.wirelessView.charTyped(event)) {
                    return true;
                }
            }
            default -> {
            }
        }
        return super.charTyped(event);
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private int modalX() {
        return this.leftPos + (this.imageWidth - MODAL_W) / 2;
    }

    private int modalY() {
        return this.topPos + UiTokens.HEADER_HEIGHT + ((this.imageHeight - UiTokens.HEADER_HEIGHT) - MODAL_H) / 2;
    }

    private int hoveredStorageCell(double mouseX, double mouseY) {
        if (this.menu.getActiveTab() != TerminalMenu.TAB_STORAGE) {
            return -1;
        }
        int gx = this.leftPos + GRID_X;
        int gy = this.topPos + GRID_Y;
        if (mouseX < gx || mouseX >= gx + GRID_COLS * CELL_SIZE || mouseY < gy || mouseY >= gy + GRID_ROWS * CELL_SIZE) {
            return -1;
        }
        int col = (int) ((mouseX - gx) / CELL_SIZE);
        int row = (int) ((mouseY - gy) / CELL_SIZE);
        return (this.storageScrollRow + row) * GRID_COLS + col;
    }

    private int hoveredPinnedRow(double mouseX, double mouseY) {
        int px = this.leftPos + INNER_X;
        int py = this.topPos + PINS_PANEL_Y + 14;
        if (mouseX < px || mouseX >= px + INNER_W - 6 || mouseY < py || mouseY >= py + PINS_VISIBLE * PINS_ROW_H) {
            return -1;
        }
        return this.pinsScroll + (int) ((mouseY - py) / PINS_ROW_H);
    }

    private int hoveredRackRow(double mouseX, double mouseY) {
        int px = this.leftPos + RACKS_PANEL_X;
        int py = this.topPos + TOPO_LIST_ROWS_Y;
        if (mouseX < px || mouseX >= px + RACKS_PANEL_W - 4 || mouseY < py || mouseY >= py + RACKS_VISIBLE * RACK_ROW_H) {
            return -1;
        }
        return this.racksScroll + (int) ((mouseY - py) / RACK_ROW_H);
    }

    private int hoveredServerRow(double mouseX, double mouseY) {
        int px = this.leftPos + RACKS_PANEL_X;
        int py = this.topPos + TOPO_LIST_ROWS_Y;
        if (mouseX < px || mouseX >= px + RACKS_PANEL_W - 4 || mouseY < py || mouseY >= py + SERVERS_VISIBLE * SERVER_ROW_H) {
            return -1;
        }
        return this.serversScroll + (int) ((mouseY - py) / SERVER_ROW_H);
    }

    private int hoveredRecipeRow(double mouseX, double mouseY) {
        int tx = this.leftPos + INNER_X;
        int ty = this.topPos + REC_TABLE_Y + REC_HEADER_H + 1;
        if (mouseX < tx + 1 || mouseX >= tx + INNER_W - 6 || mouseY < ty || mouseY >= ty + REC_VISIBLE * REC_ROW_H) {
            return -1;
        }
        return this.recipesScroll + (int) ((mouseY - ty) / REC_ROW_H);
    }

    private static boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private String recipeFilterLabel() {
        return switch (this.recipeFilterKind) {
            case REC_FILTER_SYSTEMIC -> "SYSTEMIC";
            case REC_FILTER_VIRTUAL -> "VIRTUAL";
            case REC_FILTER_EXTERNAL -> "EXTERNAL";
            default -> "ALL";
        };
    }

    private ItemStack resolveIcon(byte kind, Identifier id, net.minecraft.world.item.@Nullable ItemStackTemplate template) {
        if (template != null) {
            return template.create();
        }
        if (kind == ResourceKind.ITEM && BuiltInRegistries.ITEM.containsKey(id)) {
            Item item = BuiltInRegistries.ITEM.getValue(id);
            if (item != Items.AIR) {
                return new ItemStack(item);
            }
        } else if (kind == ResourceKind.FLUID && BuiltInRegistries.FLUID.containsKey(id)) {
            Fluid fluid = BuiltInRegistries.FLUID.getValue(id);
            Item bucket = fluid.getBucket();
            if (bucket != Items.AIR) {
                return new ItemStack(bucket);
            }
        }
        return ItemStack.EMPTY;
    }

    private String resolveDisplayName(byte kind, Identifier id, ItemStack icon) {
        if (!icon.isEmpty()) {
            return icon.getHoverName().getString();
        }
        return id.getPath().replace('_', ' ');
    }

    private List<String> resolveTagsLower(byte kind, Identifier id, ItemStack icon) {
        List<String> out = new ArrayList<>();
        if (kind == ResourceKind.ITEM && !icon.isEmpty()) {
            Holder<Item> holder = icon.typeHolder();
            holder.tags().forEach(tk -> {
                String full = tk.location().toString().toLowerCase(Locale.ROOT);
                out.add(full);
            });
        } else if (kind == ResourceKind.FLUID && BuiltInRegistries.FLUID.containsKey(id)) {
            Fluid fluid = BuiltInRegistries.FLUID.getValue(id);
            fluid.builtInRegistryHolder().tags().forEach(tk ->
                    out.add(tk.location().toString().toLowerCase(Locale.ROOT)));
        }
        return out;
    }

    private List<Component> buildStorageTooltip(
            TerminalStorageDeltaPayload.StorageEntryView e,
            ItemStack icon,
            String displayName
    ) {
        List<Component> lines = new ArrayList<>();
        if (!icon.isEmpty() && this.minecraft != null) {
            lines.addAll(Screen.getTooltipFromItem(this.minecraft, icon));
        } else {
            lines.add(Component.literal(displayName).withColor(UiTokens.TEXT_PRIMARY));
        }
        String amtLine = (e.resourceKind() == ResourceKind.FLUID)
                ? UiNumberFormatter.formatThousands(e.amount()) + " mB"
                : UiNumberFormatter.formatThousands(e.amount());
        lines.add(Component.literal("Stored: " + amtLine).withColor(UiTokens.ACCENT_CYAN));
        if (e.craftable()) {
            lines.add(Component.translatable("beyondstorage.ui.terminal.tooltip_craftable").withColor(UiTokens.ACCENT_CYAN));
        }
        if (e.routedVlanId() > 0) {
            lines.add(Component.translatable("beyondstorage.ui.terminal.routed_vlan", e.routedVlanId())
                    .withColor(UiTokens.ACCENT_CYAN));
        } else if (e.fromSubnet()) {
            lines.add(Component.translatable("beyondstorage.ui.terminal.tooltip_subnet").withColor(UiTokens.STATUS_AMBER));
        }
        lines.add(Component.literal(e.resourceId().toString()).withColor(UiTokens.TEXT_SECONDARY));
        return lines;
    }

    private static String compactFluidShort(long mb) {
        if (mb >= 1_000_000L) {
            return UiNumberFormatter.formatCompact(mb / 1_000L) + "B";
        }
        if (mb >= 1_000L) {
            return (mb / 1_000L) + "B";
        }
        return mb + "m";
    }

    private static String filterDigits(String raw) {
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c >= '0' && c <= '9') {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static long parsePositiveLong(String digits, long fallback) {
        if (digits.isEmpty()) {
            return fallback;
        }
        try {
            long val = Long.parseLong(digits);
            return Math.max(1L, Math.min(999_999_999L, val));
        } catch (NumberFormatException e) {
            return 999_999_999L;
        }
    }

    private String clipToWidth(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String ell = "…";
        int ew = this.font.width(ell);
        int end = text.length();
        while (end > 0 && this.font.width(text.substring(0, end)) + ew > maxWidth) {
            end--;
        }
        return (end == 0) ? ell : text.substring(0, end) + ell;
    }

    private record CachedBadge(String text, int color) {
    }

    private record CachedStorageItem(
            TerminalStorageDeltaPayload.StorageEntryView entry,
            ItemStack icon,
            String displayName,
            String nameLower,
            String countLabel,
            List<String> tagsLower,
            List<String> tooltipLower,
            List<Component> tooltip
    ) {
    }

    private record CachedMiniJob(long jobId, String label, String pct, int statusColor) {
    }

    private record CachedActiveJob(
            long jobId,
            ItemStack icon,
            String label,
            float progress,
            String eta,
            String computeInfo,
            int computeColor,
            String badge,
            int badgeColor
    ) {
    }

    private record CachedCompletedJob(
            long jobId,
            ItemStack icon,
            String label,
            String badge,
            int badgeColor,
            String duration
    ) {
    }

    private record CachedPinnedPlan(
            long planId,
            ItemStack icon,
            String label,
            String ram,
            String badge,
            int badgeColor,
            boolean canStart,
            List<Component> staleTooltip
    ) {
    }

    private record CachedRackHealth(
            BlockPos pos,
            String beaconLabel,
            String line1,
            String line2,
            int color,
            List<Component> tooltip
    ) {
    }

    private record CachedServerUtil(
            TerminalTopologyDeltaPayload.ServerUtilizationView view,
            int baseU,
            int heightU,
            String beaconLabel,
            String titleLine,
            String metricsLine,
            double bwRatio,
            int barColor,
            List<Component> tooltip
    ) {
    }

    private record CachedSubnet(long routerId, String title, String hopText, int hopColor, String detail) {
    }

    private record CachedRecipeRow(
            TerminalRecipesDeltaPayload.RecipeView view,
            ItemStack icon,
            String outputName,
            String outCol,
            String modeLabel,
            int modeColor,
            String cpuTxt,
            boolean scaled,
            List<Component> cpuTooltip,
            String feTxt,
            String sourceLabel,
            String searchHaystack
    ) {
    }

    private record CachedMaterialLine(ItemStack icon, String name, String qtyLine, int color) {
    }

    // -------------------------------------------------------------------------
    // Tab 5: TrueNAS-Style Storage Pool & Bulk Manager (zero per-frame format!)
    // -------------------------------------------------------------------------

    private static final int HSM_ROW_VOLUME = 0;
    private static final int HSM_ROW_TIER = 1;
    private static final int HSM_ROW_SERVER = 2;

    private record CachedHsmTreeRow(
            int kind,
            int volumeId,
            byte roleCode,
            int tierIdx,
            boolean lastInTier,
            long serverModuleId,
            TerminalStorageTreeDeltaPayload.@Nullable ServerNodeView server,
            String label,
            String subTag,
            String mediaBadge,
            int mediaColor,
            String capText,
            String roleBadge,
            int roleColor,
            double fillRatio,
            List<Component> tooltip
    ) {
    }

    private record CachedHsmPolicyRow(
            TerminalStorageTreeDeltaPayload.PolicyView policy,
            String displayText,
            String badgeText,
            int badgeColor
    ) {
    }

    public void applyStorageTreeDelta(TerminalStorageTreeDeltaPayload payload) {
        this.hsmDelta = payload;
        applyHeader(payload.header());
        this.volumesView.setSnapshot(BeyondOsControlPlaneBinder.toVolumesSnapshot(payload, this.controlPlaneDelta));
        rebuildHsmCache();
        refreshWidgetVisibility();
    }

    private String hsmPolicyModeLabel() {
        return (this.hsmPolicySelectedCode == TieringPolicy.PIN_TO_HOT.code()) ? this.hsmLblPin : this.hsmLblCold;
    }

    private void onHsmPolicyAddClicked() {
        if (this.hsmPolicyInputBox == null) {
            return;
        }
        String raw = this.hsmPolicyInputBox.getValue().trim();
        if (raw.isEmpty()) {
            return;
        }
        boolean isTag = raw.startsWith("#");
        String target = isTag ? raw.substring(1).trim() : raw;
        if (target.isEmpty()) {
            return;
        }
        ClientPacketDistributor.sendToServer(TerminalHsmActionPayload.upsertPolicy(
                this.hsmSelectedVolumeId, isTag, target, this.hsmPolicySelectedCode));
        this.hsmPolicyInputBox.setValue("");
        this.hsmPolicyInputText = "";
    }

    private void rebuildHsmCache() {
        this.hsmTreeRows.clear();
        this.hsmOrderedVisibleServers.clear();
        this.hsmPolicyRows.clear();
        TerminalStorageTreeDeltaPayload delta = this.hsmDelta;
        if (delta == null || delta.volumes().isEmpty()) {
            this.hsmSelectedServerIds.clear();
            this.hsmSelectedServerId = 0L;
            this.hsmHeaderVolLabel = "OFFLINE";
            this.hsmHeaderBadgeText = "IDLE";
            this.hsmHeaderBadgeColor = UiTokens.TEXT_SECONDARY;
            this.hsmHeaderMetricsLine = "";
            this.hsmHeaderRatesLine = "";
            this.hsmSelectedServerLine = "OFFLINE";
            this.hsmSelectedDetailLine1 = "";
            this.hsmSelectedDetailLine2 = "";
            this.hsmSelectedDetailLine3 = "";
            this.hsmSelectedServerRole = StorageLayerRole.UNASSIGNED_CODE;
            this.hsmSelectedServerManual = false;
            return;
        }

        // Collect all valid server IDs for pruning stale selections
        java.util.Map<Long, TerminalStorageTreeDeltaPayload.ServerNodeView> allServersById = new java.util.HashMap<>();
        java.util.Map<Long, Integer> serverVolById = new java.util.HashMap<>();
        for (TerminalStorageTreeDeltaPayload.VolumeView v : delta.volumes()) {
            for (TerminalStorageTreeDeltaPayload.ServerNodeView s : v.servers()) {
                allServersById.put(s.serverModuleId(), s);
                serverVolById.put(s.serverModuleId(), v.volumeId());
            }
        }
        this.hsmSelectedServerIds.removeIf(id -> !allServersById.containsKey(id));
        if (this.hsmSelectedServerId > 0L && !allServersById.containsKey(this.hsmSelectedServerId)) {
            this.hsmSelectedServerId = this.hsmSelectedServerIds.isEmpty()
                    ? 0L : this.hsmSelectedServerIds.iterator().next();
        }

        // Ensure selected & target move volumes still exist
        TerminalStorageTreeDeltaPayload.VolumeView selVol = null;
        TerminalStorageTreeDeltaPayload.VolumeView moveVol = null;
        for (TerminalStorageTreeDeltaPayload.VolumeView v : delta.volumes()) {
            if (v.volumeId() == this.hsmSelectedVolumeId) {
                selVol = v;
            }
            if (v.volumeId() == this.hsmTargetMoveVolumeId) {
                moveVol = v;
            }
        }
        if (selVol == null) {
            selVol = delta.volumes().get(0);
            this.hsmSelectedVolumeId = selVol.volumeId();
        }
        if (moveVol == null) {
            moveVol = selVol;
            this.hsmTargetMoveVolumeId = moveVol.volumeId();
        }

        byte[] tierCodes = {
                StorageLayerRole.HOT_CACHE.code(),
                StorageLayerRole.WARM_ACTIVE.code(),
                StorageLayerRole.COLD_BULK.code()
        };
        String[] tierNames = {
                "T0 HOT CACHE",
                "T1 WARM ACTIVE",
                "T2 COLD BULK"
        };
        int[] tierColors = {UiTokens.ACCENT_CYAN, UiTokens.STATUS_EMERALD, UiTokens.TEXT_SECONDARY};

        boolean hasSearch = this.hsmSearchText != null && !this.hsmSearchText.isBlank();

        for (TerminalStorageTreeDeltaPayload.VolumeView v : delta.volumes()) {
            String volPrefix = "[V" + v.volumeId() + "] ";
            String volRight = v.tier0FillPct() + "%/" + v.tier1FillPct() + "%/" + v.tier2FillPct() + "%";
            this.hsmTreeRows.add(new CachedHsmTreeRow(
                    HSM_ROW_VOLUME, v.volumeId(), StorageLayerRole.UNASSIGNED_CODE, -1, false, 0L, null,
                    clipToWidth(volPrefix + v.name(), 144), "", "", UiTokens.TEXT_SECONDARY,
                    volRight, "", UiTokens.TEXT_PRIMARY, 0.0, List.of()
            ));

            long[] tierUsed = {v.tier0Used(), v.tier1Used(), v.tier2Used()};
            long[] tierCap = {v.tier0Cap(), v.tier1Cap(), v.tier2Cap()};
            int[] tierPct = {v.tier0FillPct(), v.tier1FillPct(), v.tier2FillPct()};

            for (int t = 0; t < 3; t++) {
                List<TerminalStorageTreeDeltaPayload.ServerNodeView> tierRaw = new ArrayList<>();
                for (TerminalStorageTreeDeltaPayload.ServerNodeView s : v.servers()) {
                    if (s.roleCode() == tierCodes[t]) {
                        tierRaw.add(s);
                    }
                }
                List<TerminalStorageTreeDeltaPayload.ServerNodeView> tierFiltered =
                        de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.filterAndSort(
                                tierRaw, this.hsmSearchText, this.hsmSortMode, this.hsmSortAsc);

                if (hasSearch && tierFiltered.isEmpty()) {
                    continue;
                }

                boolean collapsed = this.hsmTierCollapsed[t];
                String chevron = collapsed ? "[>] " : "[v] ";
                String countSuffix = " (" + tierFiltered.size() + ")";
                String tRight = (tierCap[t] > 0L)
                        ? (UiNumberFormatter.formatCompact(tierUsed[t]) + "/" + UiNumberFormatter.formatCompact(tierCap[t]))
                        : "EMPTY";
                this.hsmTreeRows.add(new CachedHsmTreeRow(
                        HSM_ROW_TIER, v.volumeId(), tierCodes[t], t, false, 0L, null,
                        chevron + tierNames[t] + countSuffix, "", "", tierColors[t],
                        tRight, "", tierColors[t], tierPct[t] / 100.0, List.of()
                ));

                if (collapsed) {
                    continue;
                }

                for (int si = 0; si < tierFiltered.size(); si++) {
                    TerminalStorageTreeDeltaPayload.ServerNodeView s = tierFiltered.get(si);
                    this.hsmOrderedVisibleServers.add(s);
                    String dispName = de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.displayNameOf(s);
                    String shortLoc = de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.shortIdOf(s);
                    String mediaBadge = de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.mediaBadgeOf(s);
                    String roleBadge = de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.roleBadgeOf(s);
                    int fillPct = de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.fillPercentOf(s);
                    double fillRatio = s.capacity() > 0L
                            ? Math.min(1.0, (double) s.used() / (double) s.capacity()) : 0.0;
                    int mediaColor = switch (s.mediaCode()) {
                        case de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.MEDIA_NVME -> UiTokens.ACCENT_CYAN;
                        case de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.MEDIA_SAS -> UiTokens.STATUS_EMERALD;
                        case de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.MEDIA_SATA -> 0xFF60A5FA;
                        case de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.MEDIA_MIXED -> UiTokens.STATUS_AMBER;
                        default -> UiTokens.TEXT_SECONDARY;
                    };
                    int roleColor = switch (roleBadge) {
                        case "HOT" -> UiTokens.ACCENT_CYAN;
                        case "WARM" -> UiTokens.STATUS_EMERALD;
                        case "COLD" -> UiTokens.STATUS_AMBER;
                        default -> UiTokens.TEXT_SECONDARY;
                    };
                    String capTxt = UiNumberFormatter.formatCompact(s.used()) + "/"
                            + UiNumberFormatter.formatCompact(s.capacity());
                    String tipDetail = s.mediaDetail().isBlank() ? mediaBadge : s.mediaDetail();
                    List<Component> tooltip = List.of(
                            Component.literal(dispName + " [" + s.heightU() + "U | " + shortLoc + "]")
                                    .withColor(UiTokens.TEXT_PRIMARY),
                            Component.literal("Rack #" + s.rackId() + " (" + s.rackPos().getX() + ","
                                    + s.rackPos().getY() + "," + s.rackPos().getZ() + ") U" + s.baseU())
                                    .withColor(UiTokens.TEXT_SECONDARY),
                            Component.literal("Media: " + tipDetail).withColor(mediaColor),
                            Component.literal("Fill: " + capTxt + " (" + fillPct + "%)").withColor(UiTokens.TEXT_PRIMARY),
                            Component.literal("BW: " + UiNumberFormatter.formatCompact(s.storageBwPerTick())
                                    + "/t  Heat: " + s.currentHeatHu() + "/" + s.maxHeatHu() + " HU")
                                    .withColor(UiTokens.TEXT_SECONDARY),
                            Component.literal("Volume V" + s.volumeId() + "  Role: " + roleBadge
                                    + (s.manualOverride() ? " (PIN)" : ""))
                                    .withColor(roleColor),
                            Component.literal("Shift+Click: Range | RMB: Locator")
                                    .withColor(UiTokens.TEXT_SECONDARY)
                    );
                    this.hsmTreeRows.add(new CachedHsmTreeRow(
                            HSM_ROW_SERVER, v.volumeId(), s.roleCode(), t, si == tierFiltered.size() - 1,
                            s.serverModuleId(), s,
                            clipToWidth(dispName, 76),
                            clipToWidth(shortLoc, 34),
                            clipToWidth(mediaBadge, 36),
                            mediaColor,
                            capTxt,
                            roleBadge,
                            roleColor,
                            fillRatio,
                            tooltip
                    ));
                }
            }
        }

        // Top telemetry strip for selected volume
        this.hsmHeaderVolLabel = clipToWidth("VOL " + selVol.volumeId() + ": " + selVol.name(), 126);
        if (selVol.hysteresisStatus() == HsmTieringEngine.STATUS_BYPASS_SATURATED) {
            this.hsmHeaderBadgeText = "BYPASS";
            this.hsmHeaderBadgeColor = UiTokens.STATUS_AMBER;
        } else if (selVol.hysteresisStatus() == HsmTieringEngine.STATUS_DESTAGING_ACTIVE) {
            this.hsmHeaderBadgeText = "DESTAGING";
            this.hsmHeaderBadgeColor = UiTokens.ACCENT_CYAN;
        } else {
            this.hsmHeaderBadgeText = "IDLE";
            this.hsmHeaderBadgeColor = UiTokens.STATUS_EMERALD;
        }
        this.hsmHeaderMetricsLine = "HIT " + selVol.cacheHitRatePct() + "%  "
                + "T0:" + selVol.tier0FillPct() + "%  "
                + "T1:" + selVol.tier1FillPct() + "%  "
                + "T2:" + selVol.tier2FillPct() + "%";
        this.hsmHeaderRatesLine = "DST " + UiNumberFormatter.formatCompact(selVol.destagingItemsPerSec()) + "/s  "
                + "PRM " + UiNumberFormatter.formatCompact(selVol.promotionsPerSec()) + "/s  "
                + "BYP " + UiNumberFormatter.formatCompact(selVol.bypassItemsPerSec()) + "/s";

        this.hsmT0HighText = selVol.tier0HighPct() + "%";
        this.hsmT0LowText = selVol.tier0LowPct() + "%";
        this.hsmT1HighText = selVol.tier1HighPct() + "%";
        this.hsmT1LowText = selVol.tier1LowPct() + "%";
        this.hsmPromoHeatText = Integer.toString(selVol.promotionHeatThreshold());

        // Right panel selection summary
        int selCount = this.hsmSelectedServerIds.size();
        if (selCount > 1) {
            long sumUsed = 0L;
            long sumCap = 0L;
            long sumBw = 0L;
            int sumDrives = 0;
            for (Long id : this.hsmSelectedServerIds) {
                TerminalStorageTreeDeltaPayload.ServerNodeView s = allServersById.get(id);
                if (s != null) {
                    sumUsed += s.used();
                    sumCap += s.capacity();
                    sumBw += s.storageBwPerTick();
                    sumDrives += s.driveCount();
                }
            }
            this.hsmSelectedServerLine = clipToWidth("SELECTED: " + selCount + " SERVERS", 135);
            this.hsmSelectedDetailLine1 = clipToWidth("DRIVES: " + sumDrives + " total", 135);
            this.hsmSelectedDetailLine2 = clipToWidth("CAP: " + UiNumberFormatter.formatCompact(sumUsed)
                    + "/" + UiNumberFormatter.formatCompact(sumCap), 135);
            this.hsmSelectedDetailLine3 = clipToWidth("BW: " + UiNumberFormatter.formatCompact(sumBw) + "/t", 135);
            this.hsmSelectedServerRole = StorageLayerRole.UNASSIGNED_CODE;
            this.hsmSelectedServerManual = false;
        } else {
            long singleId = (selCount == 1) ? this.hsmSelectedServerIds.iterator().next() : this.hsmSelectedServerId;
            TerminalStorageTreeDeltaPayload.ServerNodeView selSrv = allServersById.get(singleId);
            if (selSrv != null) {
                String disp = de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.displayNameOf(selSrv);
                String tag = de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.locationTagOf(selSrv);
                int pct = de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.fillPercentOf(selSrv);
                this.hsmSelectedServerLine = clipToWidth(disp, 135);
                this.hsmSelectedDetailLine1 = clipToWidth(tag + " "
                        + de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.mediaBadgeOf(selSrv), 135);
                this.hsmSelectedDetailLine2 = clipToWidth(UiNumberFormatter.formatCompact(selSrv.used())
                        + "/" + UiNumberFormatter.formatCompact(selSrv.capacity()) + " (" + pct + "%)", 135);
                this.hsmSelectedDetailLine3 = clipToWidth("BW " + UiNumberFormatter.formatCompact(selSrv.storageBwPerTick())
                        + "/t  " + selSrv.currentHeatHu() + " HU", 135);
                this.hsmSelectedServerRole = selSrv.roleCode();
                this.hsmSelectedServerManual = selSrv.manualOverride();
            } else {
                this.hsmSelectedServerLine = "Select server node(s)";
                this.hsmSelectedDetailLine1 = "Click row or checkbox";
                this.hsmSelectedDetailLine2 = "Shift+Click: range";
                this.hsmSelectedDetailLine3 = "RMB: locate rack";
                this.hsmSelectedServerRole = StorageLayerRole.UNASSIGNED_CODE;
                this.hsmSelectedServerManual = false;
            }
        }
        this.hsmSelectedServerVolBtn = clipToWidth("V" + moveVol.volumeId() + ": " + moveVol.name(), 93);

        // Policy list for selected volume
        for (TerminalStorageTreeDeltaPayload.PolicyView p : delta.policies()) {
            if (p.volumeId() != selVol.volumeId()) {
                continue;
            }
            String prefix = p.isTag() ? "#" : "";
            String badge = (p.policyCode() == TieringPolicy.PIN_TO_HOT.code()) ? "HOT" : "COLD";
            int bColor = (p.policyCode() == TieringPolicy.PIN_TO_HOT.code())
                    ? UiTokens.ACCENT_CYAN : UiTokens.STATUS_AMBER;
            this.hsmPolicyRows.add(new CachedHsmPolicyRow(
                    p, clipToWidth(prefix + p.targetId(), 86), badge, bColor
            ));
        }

        this.hsmTreeScroll = Math.clamp(this.hsmTreeScroll, 0, Math.max(0, this.hsmTreeRows.size() - HSM_TREE_VISIBLE));
        this.hsmPolicyScroll = Math.clamp(this.hsmPolicyScroll, 0, Math.max(0, this.hsmPolicyRows.size() - HSM_POL_VISIBLE));
    }

    private void drawStorageTreeTab(GuiGraphicsExtractor g, int x, int y, int mouseX, int mouseY) {
        // Top live telemetry strip (y = 39..63)
        SharpPanel.drawPanel(g, x + INNER_X, y + HSM_TOP_Y, INNER_W, HSM_TOP_H);
        g.text(this.font, this.hsmHeaderVolLabel, x + INNER_X + 5, y + HSM_TOP_Y + 3, UiTokens.TEXT_PRIMARY, false);
        int badgeX = x + INNER_X + 136;
        StatusBadge.draw(g, this.font, badgeX, y + HSM_TOP_Y + 2, this.hsmHeaderBadgeText, this.hsmHeaderBadgeColor);
        g.text(this.font, this.hsmHeaderMetricsLine, x + INNER_X + 5, y + HSM_TOP_Y + 13, UiTokens.ACCENT_CYAN, false);
        int ratesW = this.font.width(this.hsmHeaderRatesLine);
        g.text(this.font, this.hsmHeaderRatesLine, x + INNER_X + INNER_W - ratesW - 5, y + HSM_TOP_Y + 13,
                UiTokens.TEXT_SECONDARY, false);

        // Left TrueNAS pool/tree panel (x = 6..230, y = 65..234)
        SharpPanel.drawPanel(g, x + HSM_TREE_X, y + HSM_BODY_Y, HSM_TREE_W, HSM_BODY_H);

        // Quick-select micro-button row at y = 82 (HSM_BODY_Y + 17)
        int qbY = y + HSM_BODY_Y + 17;
        drawHsmMicroBtn(g, x + HSM_TREE_X + 3, qbY, 26, 11, "ALL", false, mouseX, mouseY);
        drawHsmMicroBtn(g, x + HSM_TREE_X + 31, qbY, 30, 11, "NONE", false, mouseX, mouseY);
        drawHsmMicroBtn(g, x + HSM_TREE_X + 63, qbY, 34, 11, "NVMe", false, mouseX, mouseY);
        drawHsmMicroBtn(g, x + HSM_TREE_X + 99, qbY, 26, 11, "SSD", false, mouseX, mouseY);
        drawHsmMicroBtn(g, x + HSM_TREE_X + 127, qbY, 26, 11, "HDD", false, mouseX, mouseY);
        String selCountTxt = "SEL:" + this.hsmSelectedServerIds.size();
        int scW = this.font.width(selCountTxt);
        g.text(this.font, selCountTxt, x + HSM_TREE_X + HSM_TREE_W - scW - 4, qbY + 2,
                this.hsmSelectedServerIds.isEmpty() ? UiTokens.TEXT_SECONDARY : UiTokens.ACCENT_CYAN, false);

        g.horizontalLine(x + HSM_TREE_X + 2, x + HSM_TREE_X + HSM_TREE_W - 3, y + HSM_BODY_Y + 30, UiTokens.BORDER_LINE);

        int listTop = y + HSM_BODY_Y + HSM_LIST_Y_OFF;
        if (this.hsmTreeRows.isEmpty()) {
            g.text(this.font, this.hsmLblEmptyTree, x + HSM_TREE_X + 8, listTop + 10, UiTokens.TEXT_SECONDARY, false);
        } else {
            int rowY = listTop;
            int end = Math.min(this.hsmTreeRows.size(), this.hsmTreeScroll + HSM_TREE_VISIBLE);
            int rx = x + HSM_TREE_X + 3;
            int rw = HSM_TREE_W - 10;
            for (int i = this.hsmTreeScroll; i < end; i++) {
                CachedHsmTreeRow row = this.hsmTreeRows.get(i);
                boolean hovered = inRect(mouseX, mouseY, rx, rowY, rw, HSM_ROW_H);

                if (row.kind == HSM_ROW_VOLUME) {
                    boolean activeVol = row.volumeId == this.hsmSelectedVolumeId;
                    g.fill(rx, rowY, rx + rw, rowY + HSM_ROW_H - 1, activeVol ? 0xFF1A2533 : 0xFF141820);
                    if (activeVol) {
                        g.outline(rx, rowY, rw, HSM_ROW_H - 1, UiTokens.BORDER_LINE);
                    }
                    g.text(this.font, row.label, rx + 3, rowY + 2, UiTokens.TEXT_PRIMARY, false);
                    int cw = this.font.width(row.capText);
                    g.text(this.font, row.capText, rx + rw - cw - 3, rowY + 2, UiTokens.TEXT_SECONDARY, false);
                } else if (row.kind == HSM_ROW_TIER) {
                    g.fill(rx, rowY, rx + rw, rowY + HSM_ROW_H - 1, hovered ? UiTokens.SLOT_SURFACE : 0xFF12161D);
                    g.verticalLine(rx + 2, rowY, rowY + HSM_ROW_H - 1, UiTokens.BORDER_LINE);
                    g.text(this.font, row.label, rx + 6, rowY + 2, row.mediaColor, false);
                    // Mini tier fill bar
                    int barX = rx + rw - 68;
                    int barW = 24;
                    g.fill(barX, rowY + 4, barX + barW, rowY + 8, UiTokens.BG_DEEP);
                    int fillW = (int) Math.round(barW * Math.clamp(row.fillRatio, 0.0, 1.0));
                    if (fillW > 0) {
                        g.fill(barX, rowY + 4, barX + fillW, rowY + 8, row.mediaColor);
                    }
                    int cw = this.font.width(row.capText);
                    g.text(this.font, row.capText, rx + rw - cw - 2, rowY + 2, UiTokens.TEXT_SECONDARY, false);
                } else {
                    boolean selected = this.hsmSelectedServerIds.contains(row.serverModuleId);
                    if (selected) {
                        g.fill(rx, rowY, rx + rw, rowY + HSM_ROW_H - 1, 0xFF182C3A);
                        g.outline(rx, rowY, rw, HSM_ROW_H - 1, UiTokens.ACCENT_CYAN);
                    } else if (hovered) {
                        g.fill(rx, rowY, rx + rw, rowY + HSM_ROW_H - 1, UiTokens.SLOT_SURFACE);
                    }
                    // Crisp 1px vertical & horizontal tree connector lines
                    int guideX = rx + 3;
                    g.verticalLine(guideX, rowY, row.lastInTier ? (rowY + 6) : (rowY + HSM_ROW_H - 1), UiTokens.BORDER_LINE);
                    g.horizontalLine(guideX, guideX + 4, rowY + 6, UiTokens.BORDER_LINE);

                    // Checkbox [ ] / [x]
                    int cbX = rx + 8;
                    int cbY = rowY + 2;
                    g.fill(cbX, cbY, cbX + 8, cbY + 8, selected ? UiTokens.ACCENT_CYAN : UiTokens.BG_DEEP);
                    g.outline(cbX, cbY, 8, 8, selected ? UiTokens.ACCENT_CYAN : UiTokens.BORDER_LINE);
                    if (selected) {
                        g.fill(cbX + 2, cbY + 2, cbX + 6, cbY + 6, UiTokens.BG_DEEP);
                    }

                    // Custom server name
                    g.text(this.font, row.label, rx + 19, rowY + 2, UiTokens.TEXT_PRIMARY, false);

                    // Media summary badge
                    int mbX = rx + rw - 108;
                    g.text(this.font, row.mediaBadge, mbX, rowY + 2, row.mediaColor, false);

                    // Micro capacity bar
                    int barX = rx + rw - 54;
                    int barW = 22;
                    g.fill(barX, rowY + 4, barX + barW, rowY + 8, UiTokens.BG_DEEP);
                    int fillW = (int) Math.round(barW * Math.clamp(row.fillRatio, 0.0, 1.0));
                    int barCol = row.fillRatio >= 0.90 ? UiTokens.STATUS_CRIMSON
                            : (row.fillRatio >= 0.75 ? UiTokens.STATUS_AMBER : row.roleColor);
                    if (fillW > 0) {
                        g.fill(barX, rowY + 4, barX + fillW, rowY + 8, barCol);
                    }

                    // Compact role pill badge on right edge
                    int rpW = 28;
                    int rpX = rx + rw - rpW - 1;
                    g.fill(rpX, rowY + 1, rpX + rpW, rowY + 11, UiTokens.BG_DEEP);
                    g.outline(rpX, rowY + 1, rpW, 10, row.roleColor);
                    int rtW = this.font.width(row.roleBadge);
                    g.text(this.font, row.roleBadge, rpX + Math.max(1, (rpW - rtW) / 2), rowY + 2, row.roleColor, false);
                }
                rowY += HSM_ROW_H;
            }
            // Scrollbar
            if (this.hsmTreeRows.size() > HSM_TREE_VISIBLE) {
                int trackX = x + HSM_TREE_X + HSM_TREE_W - 4;
                int trackH = HSM_TREE_VISIBLE * HSM_ROW_H;
                g.fill(trackX, listTop, trackX + 2, listTop + trackH, UiTokens.BG_DEEP);
                int thumbH = Math.max(12, trackH * HSM_TREE_VISIBLE / this.hsmTreeRows.size());
                int maxScroll = Math.max(1, this.hsmTreeRows.size() - HSM_TREE_VISIBLE);
                int thumbY = listTop + (trackH - thumbH) * this.hsmTreeScroll / maxScroll;
                g.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, UiTokens.ACCENT_CYAN);
            }
        }

        // Right 3-subtab Inspector / Bulk Control Panel (x = 233..378, w = 145)
        SharpPanel.drawPanel(g, x + HSM_INSP_X, y + HSM_BODY_Y, HSM_INSP_W, HSM_BODY_H);
        int ix = x + HSM_INSP_X + 4;
        int iy = y + HSM_BODY_Y;
        g.horizontalLine(x + HSM_INSP_X + 2, x + HSM_INSP_X + HSM_INSP_W - 3, iy + 17, UiTokens.BORDER_LINE);

        if (this.hsmInspectorMode == HSM_INSP_NODE) {
            boolean hasTarget = !this.hsmSelectedServerIds.isEmpty() || this.hsmSelectedServerId > 0L;
            g.text(this.font, this.hsmSelectedServerLine, ix, iy + 21,
                    hasTarget ? UiTokens.TEXT_PRIMARY : UiTokens.TEXT_SECONDARY, false);
            g.text(this.font, this.hsmSelectedDetailLine1, ix, iy + 32, UiTokens.ACCENT_CYAN, false);
            g.text(this.font, this.hsmSelectedDetailLine2, ix, iy + 42, UiTokens.TEXT_SECONDARY, false);
            g.text(this.font, this.hsmSelectedDetailLine3, ix, iy + 52, UiTokens.TEXT_SECONDARY, false);

            g.horizontalLine(ix, ix + 136, iy + 63, UiTokens.BORDER_LINE);
            g.text(this.font, this.hsmLblRoleHdr, ix, iy + 66, UiTokens.TEXT_SECONDARY, false);

            String[] roleLabels = {"HOT", "WARM", "COLD", "AUTO"};
            byte[] roleCodes = {
                    StorageLayerRole.HOT_CACHE.code(),
                    StorageLayerRole.WARM_ACTIVE.code(),
                    StorageLayerRole.COLD_BULK.code(),
                    StorageLayerRole.UNASSIGNED_CODE
            };
            int bx = ix;
            boolean singleSelected = this.hsmSelectedServerIds.size() <= 1 && hasTarget;
            for (int r = 0; r < 4; r++) {
                boolean active = singleSelected && (
                        (r == 3 && !this.hsmSelectedServerManual)
                                || (r < 3 && this.hsmSelectedServerManual && this.hsmSelectedServerRole == roleCodes[r])
                );
                drawHsmMicroBtn(g, bx, iy + 76, 33, 13, roleLabels[r], active, mouseX, mouseY);
                bx += 34;
            }

            g.text(this.font, "MOVE TO VOL", ix, iy + 95, UiTokens.TEXT_SECONDARY, false);
            drawHsmMicroBtn(g, ix, iy + 105, 18, 13, "<", false, mouseX, mouseY);
            drawHsmMicroBtn(g, ix + 20, iy + 105, 97, 13, this.hsmSelectedServerVolBtn, false, mouseX, mouseY);
            drawHsmMicroBtn(g, ix + 119, iy + 105, 18, 13, ">", false, mouseX, mouseY);
            drawHsmMicroBtn(g, ix, iy + 122, 137, 13, "APPLY VOL", hasTarget, mouseX, mouseY);

            g.horizontalLine(ix, ix + 136, iy + 141, UiTokens.BORDER_LINE);
            g.text(this.font, "Shift+Click: Range select", ix, iy + 146, UiTokens.TEXT_SECONDARY, false);
            g.text(this.font, "RMB row: Locator beacon", ix, iy + 156, UiTokens.TEXT_SECONDARY, false);
        } else if (this.hsmInspectorMode == HSM_INSP_WATERMARKS) {
            g.text(this.font, this.hsmLblWmHdr, ix, iy + 22, UiTokens.TEXT_SECONDARY, false);
            drawHsmStepperRow(g, ix, iy + 36, this.hsmLblT0H, this.hsmT0HighText, mouseX, mouseY);
            drawHsmStepperRow(g, ix, iy + 55, this.hsmLblT0L, this.hsmT0LowText, mouseX, mouseY);
            drawHsmStepperRow(g, ix, iy + 74, this.hsmLblT1H, this.hsmT1HighText, mouseX, mouseY);
            drawHsmStepperRow(g, ix, iy + 93, this.hsmLblT1L, this.hsmT1LowText, mouseX, mouseY);
            drawHsmStepperRow(g, ix, iy + 112, this.hsmLblPromo, this.hsmPromoHeatText, mouseX, mouseY);
        } else {
            int py = iy + 53;
            g.horizontalLine(ix, ix + 136, py - 2, UiTokens.BORDER_LINE);
            if (this.hsmPolicyRows.isEmpty()) {
                g.text(this.font, this.hsmLblEmptyPol, ix + 2, py + 8, UiTokens.TEXT_SECONDARY, false);
            } else {
                int end = Math.min(this.hsmPolicyRows.size(), this.hsmPolicyScroll + HSM_POL_VISIBLE);
                for (int i = this.hsmPolicyScroll; i < end; i++) {
                    CachedHsmPolicyRow pr = this.hsmPolicyRows.get(i);
                    g.fill(ix, py, ix + 137, py + 13, UiTokens.SLOT_SURFACE);
                    g.text(this.font, pr.displayText, ix + 2, py + 3, UiTokens.TEXT_PRIMARY, false);
                    StatusBadge.draw(g, this.font, ix + 91, py + 1, pr.badgeText, pr.badgeColor);
                    int delX = ix + 125;
                    boolean delHover = inRect(mouseX, mouseY, delX, py + 1, 12, 11);
                    g.fill(delX, py + 1, delX + 12, py + 12, delHover ? UiTokens.STATUS_CRIMSON : UiTokens.BG_DEEP);
                    g.outline(delX, py + 1, 12, 11, UiTokens.BORDER_LINE);
                    g.text(this.font, "X", delX + 3, py + 3, UiTokens.TEXT_PRIMARY, false);
                    py += 15;
                }
            }
        }
    }

    private void drawHsmMicroBtn(
            GuiGraphicsExtractor g, int bx, int by, int bw, int bh, String text,
            boolean active, int mouseX, int mouseY
    ) {
        boolean hover = inRect(mouseX, mouseY, bx, by, bw, bh);
        int bg = active ? 0xFF1D3342 : (hover ? 0xFF28303E : UiTokens.SLOT_SURFACE);
        int border = active ? UiTokens.ACCENT_CYAN : (hover ? UiTokens.ACCENT_CYAN : UiTokens.BORDER_LINE);
        g.fill(bx, by, bx + bw, by + bh, bg);
        g.outline(bx, by, bw, bh, border);
        int tw = this.font.width(text);
        g.text(this.font, text, bx + Math.max(1, (bw - tw) / 2), by + Math.max(1, (bh - 8) / 2),
                active ? UiTokens.ACCENT_CYAN : UiTokens.TEXT_PRIMARY, false);
    }

    private void drawHsmStepperRow(
            GuiGraphicsExtractor g, int ix, int ry, String label, String valueText, int mouseX, int mouseY
    ) {
        g.text(this.font, label, ix, ry + 2, UiTokens.TEXT_SECONDARY, false);
        drawHsmMicroBtn(g, ix + 58, ry, 18, 12, "-", false, mouseX, mouseY);
        int vw = this.font.width(valueText);
        g.text(this.font, valueText, ix + 97 - vw / 2, ry + 2, UiTokens.TEXT_PRIMARY, false);
        drawHsmMicroBtn(g, ix + 119, ry, 18, 12, "+", false, mouseX, mouseY);
    }

    private int hoveredHsmRow(double mouseX, double mouseY) {
        int listX = this.leftPos + HSM_TREE_X + 3;
        int listY = this.topPos + HSM_BODY_Y + HSM_LIST_Y_OFF;
        int listW = HSM_TREE_W - 10;
        if (!inRect(mouseX, mouseY, listX, listY, listW, HSM_TREE_VISIBLE * HSM_ROW_H)) {
            return -1;
        }
        int idx = this.hsmTreeScroll + (int) ((mouseY - listY) / HSM_ROW_H);
        return (idx >= 0 && idx < this.hsmTreeRows.size()) ? idx : -1;
    }

    private long[] collectHsmSelectedIdsArray() {
        if (!this.hsmSelectedServerIds.isEmpty()) {
            long[] ids = new long[this.hsmSelectedServerIds.size()];
            int idx = 0;
            for (Long id : this.hsmSelectedServerIds) {
                ids[idx++] = id;
            }
            return ids;
        }
        return (this.hsmSelectedServerId > 0L) ? new long[]{this.hsmSelectedServerId} : new long[0];
    }

    private boolean handleStorageTreeClick(double mouseX, double mouseY, int button, boolean shiftDown) {
        int x = this.leftPos;
        int y = this.topPos;

        // Quick-select row inside left panel
        int qbY = y + HSM_BODY_Y + 17;
        if (button == 0 && inRect(mouseX, mouseY, x + HSM_TREE_X + 3, qbY, 150, 11)) {
            de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.QuickSelect qs = null;
            if (inRect(mouseX, mouseY, x + HSM_TREE_X + 3, qbY, 26, 11)) {
                qs = de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.QuickSelect.ALL;
            } else if (inRect(mouseX, mouseY, x + HSM_TREE_X + 31, qbY, 30, 11)) {
                qs = de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.QuickSelect.NONE;
            } else if (inRect(mouseX, mouseY, x + HSM_TREE_X + 63, qbY, 34, 11)) {
                qs = de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.QuickSelect.NVME;
            } else if (inRect(mouseX, mouseY, x + HSM_TREE_X + 99, qbY, 26, 11)) {
                qs = de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.QuickSelect.SSD;
            } else if (inRect(mouseX, mouseY, x + HSM_TREE_X + 127, qbY, 26, 11)) {
                qs = de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.QuickSelect.HDD;
            }
            if (qs != null) {
                this.hsmSelectedServerIds.clear();
                this.hsmSelectedServerIds.addAll(
                        de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.applyQuickSelect(
                                this.hsmOrderedVisibleServers, qs));
                this.hsmSelectedServerId = this.hsmSelectedServerIds.isEmpty()
                        ? 0L : this.hsmSelectedServerIds.iterator().next();
                rebuildHsmCache();
                refreshWidgetVisibility();
                return true;
            }
        }

        // Left tree rows
        int rowIdx = hoveredHsmRow(mouseX, mouseY);
        if (rowIdx >= 0) {
            CachedHsmTreeRow row = this.hsmTreeRows.get(rowIdx);
            if (row.kind == HSM_ROW_SERVER && row.server != null) {
                // Right-click anywhere on a server row toggles HP iLO locator beacon
                if (button == 1) {
                    Identifier dim = currentClientDimensionId();
                    if (dim != null) {
                        Direction facing = Direction.from3DDataValue(row.server.rackFacing3D() & 7);
                        String disp = de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.displayNameOf(row.server);
                        ServerLocatorBeaconManager.getInstance().toggleServer(
                                row.server.rackPos(), facing, row.server.baseU(), row.server.heightU(),
                                dim, disp);
                    }
                    return true;
                }
                int rx = x + HSM_TREE_X + 3;
                boolean onCheckbox = inRect(mouseX, mouseY, rx + 7,
                        y + HSM_BODY_Y + HSM_LIST_Y_OFF + (rowIdx - this.hsmTreeScroll) * HSM_ROW_H, 11, HSM_ROW_H);
                if (shiftDown && this.hsmSelectionAnchorId > 0L) {
                    java.util.Set<Long> range = de.mts.beyondstorage.neoforge.hsm.HsmTreeFilterAndSort.applyRangeSelect(
                            this.hsmOrderedVisibleServers, this.hsmSelectedServerIds,
                            this.hsmSelectionAnchorId, row.serverModuleId);
                    this.hsmSelectedServerIds.clear();
                    this.hsmSelectedServerIds.addAll(range);
                    this.hsmSelectedServerId = row.serverModuleId;
                } else if (onCheckbox) {
                    if (!this.hsmSelectedServerIds.remove(row.serverModuleId)) {
                        this.hsmSelectedServerIds.add(row.serverModuleId);
                    }
                    this.hsmSelectedServerId = row.serverModuleId;
                    this.hsmSelectionAnchorId = row.serverModuleId;
                } else {
                    this.hsmSelectedServerIds.clear();
                    this.hsmSelectedServerIds.add(row.serverModuleId);
                    this.hsmSelectedServerId = row.serverModuleId;
                    this.hsmSelectionAnchorId = row.serverModuleId;
                }
                this.hsmSelectedVolumeId = row.volumeId;
                rebuildHsmCache();
                refreshWidgetVisibility();
                return true;
            } else if (row.kind == HSM_ROW_TIER && row.tierIdx >= 0 && row.tierIdx < 3) {
                this.hsmTierCollapsed[row.tierIdx] = !this.hsmTierCollapsed[row.tierIdx];
                this.hsmSelectedVolumeId = row.volumeId;
                rebuildHsmCache();
                refreshWidgetVisibility();
                return true;
            } else if (row.kind == HSM_ROW_VOLUME) {
                this.hsmSelectedVolumeId = row.volumeId;
                this.hsmTargetMoveVolumeId = row.volumeId;
                rebuildHsmCache();
                refreshWidgetVisibility();
                return true;
            }
        }

        // Right inspector panel click (x = 233..378, ix = x + 237, width = 137)
        int ix = x + HSM_INSP_X + 4;
        int iy = y + HSM_BODY_Y;
        if (button != 0) {
            return false;
        }
        if (this.hsmInspectorMode == HSM_INSP_NODE) {
            long[] targetIds = collectHsmSelectedIdsArray();
            if (targetIds.length > 0 && inRect(mouseX, mouseY, ix, iy + 76, 136, 13)) {
                byte[] roleCodes = {
                        StorageLayerRole.HOT_CACHE.code(),
                        StorageLayerRole.WARM_ACTIVE.code(),
                        StorageLayerRole.COLD_BULK.code(),
                        StorageLayerRole.UNASSIGNED_CODE
                };
                int idx = (int) ((mouseX - ix) / 34);
                if (idx >= 0 && idx < 4) {
                    ClientPacketDistributor.sendToServer(
                            de.mts.beyondstorage.neoforge.network.terminal.BulkAssignStorageTierPayload.setRole(
                                    targetIds, roleCodes[idx]));
                    return true;
                }
            }
            if (this.hsmDelta != null && !this.hsmDelta.volumes().isEmpty()) {
                List<TerminalStorageTreeDeltaPayload.VolumeView> vols = this.hsmDelta.volumes();
                int curPos = 0;
                for (int i = 0; i < vols.size(); i++) {
                    if (vols.get(i).volumeId() == this.hsmTargetMoveVolumeId) {
                        curPos = i;
                        break;
                    }
                }
                if (inRect(mouseX, mouseY, ix, iy + 105, 18, 13)) {
                    this.hsmTargetMoveVolumeId = vols.get((curPos + vols.size() - 1) % vols.size()).volumeId();
                    rebuildHsmCache();
                    return true;
                }
                if (inRect(mouseX, mouseY, ix + 119, iy + 105, 18, 13)) {
                    this.hsmTargetMoveVolumeId = vols.get((curPos + 1) % vols.size()).volumeId();
                    rebuildHsmCache();
                    return true;
                }
                if (targetIds.length > 0 && inRect(mouseX, mouseY, ix, iy + 122, 137, 13)) {
                    ClientPacketDistributor.sendToServer(
                            de.mts.beyondstorage.neoforge.network.terminal.BulkAssignStorageTierPayload.setVolume(
                                    targetIds, this.hsmTargetMoveVolumeId));
                    this.hsmSelectedVolumeId = this.hsmTargetMoveVolumeId;
                    return true;
                }
            }
        } else if (this.hsmInspectorMode == HSM_INSP_WATERMARKS) {
            TerminalStorageTreeDeltaPayload.VolumeView selVol = findSelectedHsmVolume();
            if (selVol != null) {
                int[] rowYs = {iy + 36, iy + 55, iy + 74, iy + 93, iy + 112};
                int[] vals = {
                        selVol.tier0HighPct(), selVol.tier0LowPct(),
                        selVol.tier1HighPct(), selVol.tier1LowPct(),
                        selVol.promotionHeatThreshold()
                };
                int[] steps = {5, 5, 5, 5, 256};
                for (int i = 0; i < 5; i++) {
                    if (inRect(mouseX, mouseY, ix + 58, rowYs[i], 18, 12)) {
                        ClientPacketDistributor.sendToServer(TerminalHsmActionPayload.updateVolumeConfig(
                                selVol.volumeId(), (byte) i, Math.max(1, vals[i] - steps[i])));
                        return true;
                    }
                    if (inRect(mouseX, mouseY, ix + 119, rowYs[i], 18, 12)) {
                        int max = (i == 4) ? 65_535 : 100;
                        ClientPacketDistributor.sendToServer(TerminalHsmActionPayload.updateVolumeConfig(
                                selVol.volumeId(), (byte) i, Math.min(max, vals[i] + steps[i])));
                        return true;
                    }
                }
            }
        } else {
            int py = iy + 53;
            int end = Math.min(this.hsmPolicyRows.size(), this.hsmPolicyScroll + HSM_POL_VISIBLE);
            for (int i = this.hsmPolicyScroll; i < end; i++) {
                if (inRect(mouseX, mouseY, ix + 125, py + 1, 12, 11)) {
                    TerminalStorageTreeDeltaPayload.PolicyView p = this.hsmPolicyRows.get(i).policy;
                    ClientPacketDistributor.sendToServer(
                            TerminalHsmActionPayload.removePolicy(p.volumeId(), p.isTag(), p.targetId()));
                    return true;
                }
                py += 15;
            }
        }
        return false;
    }

    private TerminalStorageTreeDeltaPayload.@Nullable VolumeView findSelectedHsmVolume() {
        if (this.hsmDelta == null) {
            return null;
        }
        for (TerminalStorageTreeDeltaPayload.VolumeView v : this.hsmDelta.volumes()) {
            if (v.volumeId() == this.hsmSelectedVolumeId) {
                return v;
            }
        }
        return this.hsmDelta.volumes().isEmpty() ? null : this.hsmDelta.volumes().get(0);
    }
}
