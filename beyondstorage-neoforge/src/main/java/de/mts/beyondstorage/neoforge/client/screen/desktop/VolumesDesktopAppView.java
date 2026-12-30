package de.mts.beyondstorage.neoforge.client.screen.desktop;

import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.client.ui.desktop.BeyondDesktopTokens;
import de.mts.beyondstorage.neoforge.client.ui.desktop.DesktopViewportLayout;
import de.mts.beyondstorage.neoforge.client.ui.desktop.EnterpriseDataTable;
import de.mts.beyondstorage.neoforge.client.ui.desktop.PropertyInspectorDrawer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * TrueNAS SCALE-inspired hierarchical Volume and HSM Tier Tree desktop view for BeyondOS.
 *
 * <p>Uses self-contained view-model DTOs and a pluggable {@link Listener} interface so this view
 * compiles and renders independently of network payload wiring. Performs zero per-frame string
 * formatting or {@code Component.literal} allocations inside {@link #render}.
 */
public final class VolumesDesktopAppView {
    public static final int MAX_DRIVE_BAYS = 60;
    private static final int TOOLBAR_HEIGHT_SINGLE = 22;
    private static final int TOOLBAR_HEIGHT_DOUBLE = 38;
    private static final int WIDE_TOOLBAR_BREAKPOINT = 440;
    private static final int VOL_ROW_HEIGHT = 20;
    private static final int TIER_ROW_HEIGHT = 17;
    private static final int SERVER_ROW_HEIGHT = 28;
    private static final int SCROLLBAR_WIDTH = 5;
    private static final int CONTROL_H = 14;
    private static final int TAB_OVERVIEW = 0;
    private static final int TAB_DRIVES = 1;
    private static final int TAB_TIERING = 2;
    private static final int TAB_POLICIES = 3;
    private static final int POLICY_DEL_COL_W = 28;
    private static final float WATERMARK_STEP = 0.05f;
    private static final int HEAT_STEP = 128;
    private static final int DECAY_STEP_TICKS = 20;

    private static final List<String> INSPECTOR_TABS = List.of("OVERVIEW", "DRIVES", "TIERING", "POLICIES");
    private static final List<String> INSPECTOR_TABS_COMPACT = List.of("INFO", "DRIVES", "TIER", "RULES");
    private static final List<EnterpriseDataTable.TableColumn> POLICY_COLUMNS = List.of(
            new EnterpriseDataTable.TableColumn("target", "TARGET", 5, 42, EnterpriseDataTable.Alignment.LEFT, true),
            new EnterpriseDataTable.TableColumn("type", "TYPE", 2, 24, EnterpriseDataTable.Alignment.CENTER, true),
            new EnterpriseDataTable.TableColumn("policy", "POLICY", 3, 36, EnterpriseDataTable.Alignment.CENTER, true),
            new EnterpriseDataTable.TableColumn("del", "DEL", 1, 22, EnterpriseDataTable.Alignment.CENTER, false)
    );

    public enum TierRole {
        HOT_CACHE("T0 HOT CACHE", "HOT", (byte) 0, BeyondDesktopTokens.STATUS_HIGH_SPEED),
        WARM_ACTIVE("T1 WARM ACTIVE", "WARM", (byte) 1, BeyondDesktopTokens.STATUS_L3),
        COLD_BULK("T2 COLD BULK", "COLD", (byte) 2, BeyondDesktopTokens.STATUS_WARN);

        private final String treeLabel;
        private final String shortLabel;
        private final byte code;
        private final int color;

        TierRole(String treeLabel, String shortLabel, byte code, int color) {
            this.treeLabel = treeLabel;
            this.shortLabel = shortLabel;
            this.code = code;
            this.color = color;
        }

        public String treeLabel() {
            return this.treeLabel;
        }

        public String shortLabel() {
            return this.shortLabel;
        }

        public byte code() {
            return this.code;
        }

        public int color() {
            return this.color;
        }
    }

    public enum RoleAssignment {
        HOT_CACHE("HOT", (byte) 0, BeyondDesktopTokens.STATUS_HIGH_SPEED),
        WARM_ACTIVE("WARM", (byte) 1, BeyondDesktopTokens.STATUS_L3),
        COLD_BULK("COLD", (byte) 2, BeyondDesktopTokens.STATUS_WARN),
        AUTO("AUTO", (byte) -1, BeyondDesktopTokens.STATUS_ONLINE);

        private final String label;
        private final byte code;
        private final int color;

        RoleAssignment(String label, byte code, int color) {
            this.label = label;
            this.code = code;
            this.color = color;
        }

        public String label() {
            return this.label;
        }

        public byte code() {
            return this.code;
        }

        public int color() {
            return this.color;
        }
    }

    public enum Reachability {
        LOCAL("LOCAL", BeyondDesktopTokens.STATUS_ONLINE),
        ROUTED("ROUTED", BeyondDesktopTokens.STATUS_L3),
        UNREACHABLE("UNREACHABLE", BeyondDesktopTokens.STATUS_ERROR);

        private final String label;
        private final int color;

        Reachability(String label, int color) {
            this.label = label;
            this.color = color;
        }

        public String label() {
            return this.label;
        }

        public int color() {
            return this.color;
        }
    }

    public enum DriveMediaType {
        EMPTY("EMPTY", 0xFF1A222E, BeyondDesktopTokens.BORDER),
        NVME("NVMe", BeyondDesktopTokens.STATUS_HIGH_SPEED, BeyondDesktopTokens.STATUS_HIGH_SPEED),
        SAS_SSD("SAS", BeyondDesktopTokens.STATUS_L3, BeyondDesktopTokens.STATUS_L3),
        SATA_SSD("SSD", BeyondDesktopTokens.STATUS_ONLINE, BeyondDesktopTokens.STATUS_ONLINE),
        HDD("HDD", BeyondDesktopTokens.STATUS_WARN, 0xFF6B7B8F);

        private final String label;
        private final int color;
        private final int caddyTint;

        DriveMediaType(String label, int color, int caddyTint) {
            this.label = label;
            this.color = color;
            this.caddyTint = caddyTint;
        }

        public String label() {
            return this.label;
        }

        public int color() {
            return this.color;
        }

        public int caddyTint() {
            return this.caddyTint;
        }
    }

    public enum PolicyMode {
        AUTO_TIER("AUTO", (byte) 0, BeyondDesktopTokens.STATUS_ONLINE),
        PIN_TO_HOT("PIN_HOT", (byte) 1, BeyondDesktopTokens.STATUS_HIGH_SPEED),
        WRITE_AROUND_COLD("COLD", (byte) 2, BeyondDesktopTokens.STATUS_WARN);

        private final String label;
        private final byte code;
        private final int color;

        PolicyMode(String label, byte code, int color) {
            this.label = label;
            this.code = code;
            this.color = color;
        }

        public String label() {
            return this.label;
        }

        public byte code() {
            return this.code;
        }

        public int color() {
            return this.color;
        }

        public PolicyMode next() {
            PolicyMode[] values = values();
            return values[(ordinal() + 1) % values.length];
        }
    }

    public enum SortKey {
        NAME("NAME"),
        MEDIA("MEDIA"),
        TIER("TIER"),
        FILL("FILL%"),
        VLAN("VLAN"),
        RACK("RACK");

        private final String label;

        SortKey(String label) {
            this.label = label;
        }

        public String label() {
            return this.label;
        }

        public SortKey next() {
            SortKey[] values = values();
            return values[(ordinal() + 1) % values.length];
        }
    }

    public enum QuickSelectFilter {
        ALL("ALL"),
        NONE("NONE"),
        NVME("NVMe"),
        SSD("SSD"),
        HDD("HDD");

        private final String label;

        QuickSelectFilter(String label) {
            this.label = label;
        }

        public String label() {
            return this.label;
        }
    }

    public record DriveBayVm(
            int slotIndex,
            DriveMediaType mediaType,
            String mediaLabel,
            long usedItems,
            long maxItems,
            long bwPerTick,
            int heatHu
    ) {
    }

    public record ServerVm(
            long serverId,
            int volumeId,
            TierRole tierRole,
            boolean rolePinnedAuto,
            String customName,
            String shortId,
            int formFactorU,
            String ipAddress,
            int vlanId,
            int rackIndex,
            int baseU,
            String mediaBadge,
            DriveMediaType primaryMedia,
            Reachability reachability,
            long usedItems,
            long maxItems,
            long bwPerTick,
            int heatHu,
            boolean beaconActive,
            List<DriveBayVm> driveBays
    ) {
        public String displayName() {
            return (this.customName != null && !this.customName.isBlank()) ? this.customName : this.shortId;
        }

        public double fillRatio() {
            return (this.maxItems > 0L) ? Math.max(0.0, Math.min(1.0, (double) this.usedItems / this.maxItems)) : 0.0;
        }
    }

    public record PolicyEntryVm(long policyId, String target, boolean isTag, PolicyMode mode) {
    }

    public record VolumeVm(
            int volumeId,
            String name,
            long usedItems,
            long maxItems,
            float hitRatePct,
            float t0HighWatermark,
            float t0LowWatermark,
            float t1HighWatermark,
            float t1LowWatermark,
            int promotionHeatThreshold,
            int decayIntervalTicks,
            float destagingPerSec,
            float promotionsPerSec,
            float bypassPerSec,
            String hysteresisState,
            List<PolicyEntryVm> policies
    ) {
        public double fillRatio() {
            return (this.maxItems > 0L) ? Math.max(0.0, Math.min(1.0, (double) this.usedItems / this.maxItems)) : 0.0;
        }
    }

    public record SnapshotVm(List<VolumeVm> volumes, List<ServerVm> servers) {
        public static final SnapshotVm EMPTY = new SnapshotVm(Collections.emptyList(), Collections.emptyList());
    }

    /**
     * Pluggable callback interface decoupling this desktop view from network payload implementations.
     */
    public interface Listener {
        default void onCreateVolume(String suggestedName) {
        }

        default void onDeleteVolume(int volumeId) {
        }

        default void onBulkAssignRole(long[] serverIds, RoleAssignment role) {
        }

        default void onBulkMoveToVolume(long[] serverIds, int targetVolumeId) {
        }

        default void onToggleLocatorBeacon(long serverId) {
        }

        default void onSelectServer(long serverId) {
        }

        default void onUpdateWatermarks(
                int volumeId,
                float t0High,
                float t0Low,
                float t1High,
                float t1Low,
                int promotionHeatThreshold,
                int decayIntervalTicks
        ) {
        }

        default void onAddPolicy(int volumeId, String target, boolean isTag, PolicyMode mode) {
        }

        default void onDeletePolicy(int volumeId, long policyId, String target, boolean isTag) {
        }
    }

    private enum TreeRowKind {
        VOLUME,
        TIER,
        SERVER
    }

    private static final class TreeRow {
        final TreeRowKind kind;
        final int height;
        final int volumeId;
        final @Nullable TierRole tierRole;
        final @Nullable ServerVm server;
        final boolean expanded;
        final boolean hasMoreVolumeSibling;
        final boolean lastTierInVolume;
        final boolean lastServerInTier;
        final double fillRatio;
        final int accentColor;
        // Pre-formatted strings (zero per-frame allocations).
        final String primaryText;
        final String secondaryText;
        final String rightBadge;
        final int rightBadgeColor;
        final String usageText;
        final String mediaBadge;
        // Font-clipped cache.
        String clippedPrimary = "";
        String clippedSecondary = "";
        int cachedWidth = -1;

        TreeRow(
                TreeRowKind kind,
                int height,
                int volumeId,
                @Nullable TierRole tierRole,
                @Nullable ServerVm server,
                boolean expanded,
                boolean hasMoreVolumeSibling,
                boolean lastTierInVolume,
                boolean lastServerInTier,
                double fillRatio,
                int accentColor,
                String primaryText,
                String secondaryText,
                String rightBadge,
                int rightBadgeColor,
                String usageText,
                String mediaBadge
        ) {
            this.kind = kind;
            this.height = height;
            this.volumeId = volumeId;
            this.tierRole = tierRole;
            this.server = server;
            this.expanded = expanded;
            this.hasMoreVolumeSibling = hasMoreVolumeSibling;
            this.lastTierInVolume = lastTierInVolume;
            this.lastServerInTier = lastServerInTier;
            this.fillRatio = fillRatio;
            this.accentColor = accentColor;
            this.primaryText = primaryText;
            this.secondaryText = secondaryText;
            this.rightBadge = rightBadge;
            this.rightBadgeColor = rightBadgeColor;
            this.usageText = usageText;
            this.mediaBadge = mediaBadge;
        }
    }

    private static final class CachedBay {
        DriveMediaType mediaType = DriveMediaType.EMPTY;
        double fillRatio;
        boolean occupied;
        String tipSlot = "";
        String tipMedia = "";
        String tipUsage = "";
        String tipPerf = "";
    }

    private record UiButton(int x, int y, int w, int h, String label, int accentColor, boolean active) {
        boolean contains(double mx, double my) {
            return w > 0 && h > 0 && mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private static final int BTN_SORT_KEY = 0;
    private static final int BTN_SORT_DIR = 1;
    private static final int BTN_QS_ALL = 2;
    private static final int BTN_QS_NONE = 3;
    private static final int BTN_QS_NVME = 4;
    private static final int BTN_QS_SSD = 5;
    private static final int BTN_QS_HDD = 6;
    private static final int BTN_NEW_VOL = 7;
    private static final int BTN_DEL_VOL = 8;
    private static final int TOOLBAR_BTN_COUNT = 9;

    // Overview/Bulk action button indices.
    private static final int ACT_ROLE_HOT = 0;
    private static final int ACT_ROLE_WARM = 1;
    private static final int ACT_ROLE_COLD = 2;
    private static final int ACT_ROLE_AUTO = 3;
    private static final int ACT_VOL_PREV = 4;
    private static final int ACT_VOL_NEXT = 5;
    private static final int ACT_MOVE_VOL = 6;
    private static final int ACT_BEACON = 7;
    private static final int OVERVIEW_BTN_COUNT = 8;

    // Watermark stepper button indices.
    private static final int WM_T0_HIGH_DEC = 0;
    private static final int WM_T0_HIGH_INC = 1;
    private static final int WM_T0_LOW_DEC = 2;
    private static final int WM_T0_LOW_INC = 3;
    private static final int WM_T1_HIGH_DEC = 4;
    private static final int WM_T1_HIGH_INC = 5;
    private static final int WM_T1_LOW_DEC = 6;
    private static final int WM_T1_LOW_INC = 7;
    private static final int WM_HEAT_DEC = 8;
    private static final int WM_HEAT_INC = 9;
    private static final int WM_DECAY_DEC = 10;
    private static final int WM_DECAY_INC = 11;
    private static final int WM_BTN_COUNT = 12;

    // Policy control button indices.
    private static final int POL_MODE_TOGGLE = 0;
    private static final int POL_ADD = 1;
    private static final int POL_BTN_COUNT = 2;

    private DesktopViewportLayout.Rect bounds = new DesktopViewportLayout.Rect(0, 0, 0, 0);
    private DesktopViewportLayout.Rect toolbarRect = new DesktopViewportLayout.Rect(0, 0, 0, 0);
    private DesktopViewportLayout.Rect treeRect = new DesktopViewportLayout.Rect(0, 0, 0, 0);
    private boolean visible = true;

    private final PropertyInspectorDrawer inspector = new PropertyInspectorDrawer();
    private List<String> currentInspectorTabs = INSPECTOR_TABS;
    private final EnterpriseDataTable policyTable = new EnterpriseDataTable();

    private @Nullable EditBox searchBox;
    private @Nullable EditBox policyInputBox;
    private @Nullable Font initializedFont;

    private SnapshotVm snapshot = SnapshotVm.EMPTY;
    private final Map<Integer, VolumeVm> volumeById = new HashMap<>();
    private final Map<Long, ServerVm> serverById = new HashMap<>();
    private final Set<Integer> collapsedVolumes = new HashSet<>();
    private final Set<Long> collapsedTiers = new HashSet<>();
    private final Set<Long> selectedServerIds = new LinkedHashSet<>();

    private final List<TreeRow> treeRows = new ArrayList<>();
    private int totalTreeHeight;
    private int treeScrollOffset;
    private boolean draggingTreeScroll;
    private int treeDragStartY;
    private int treeDragStartScroll;

    private SortKey sortKey = SortKey.NAME;
    private boolean sortAsc = true;
    private String searchQuery = "";
    private String searchQueryLower = "";
    private int selectedVolumeId = 0;
    private int moveTargetVolumeId = 0;
    private long focusedServerId = -1L;
    private int lastAnchorTreeIndex = -1;
    private PolicyMode draftPolicyMode = PolicyMode.AUTO_TIER;
    private double lastPolicyClickX;

    private final UiButton[] toolbarButtons = new UiButton[TOOLBAR_BTN_COUNT];
    private final UiButton[] overviewButtons = new UiButton[OVERVIEW_BTN_COUNT];
    private final UiButton[] wmButtons = new UiButton[WM_BTN_COUNT];
    private final UiButton[] policyButtons = new UiButton[POL_BTN_COUNT];

    private int searchBoxX;
    private int searchBoxY;
    private int searchBoxW;

    // Cached inspector strings (zero per-frame allocations).
    private String ovTitle = "NO SELECTION";
    private String ovBadge = "";
    private int ovBadgeColor = BeyondDesktopTokens.TEXT_MUTED;
    private String ovMetaLine1 = "";
    private String ovMetaLine2 = "";
    private String ovUsageText = "";
    private double ovFillRatio;
    private String ovBwText = "0/t";
    private String ovHuText = "0 HU";
    private String ovBreakdownText = "";
    private String ovMoveTargetName = "Main-Fabric";
    private boolean ovBulkMode;
    private boolean ovHasServer;
    private boolean ovBeaconActive;
    private String ovBeaconLabel = "LOCATOR: OFF";

    // Cached Drive Matrix (60 bays).
    private final CachedBay[] cachedBays = new CachedBay[MAX_DRIVE_BAYS];
    private String driveHeaderText = "NO SERVER";
    private String driveCountBadge = "0/60";
    private int matrixCols = 10;
    private int matrixRows = 6;
    private int matrixStartX;
    private int matrixStartY;
    private int matrixCellW;
    private int matrixCellH;
    private int hoveredBayIndex = -1;

    // Cached Watermark & Tiering strings.
    private String wmVolName = "Main-Fabric";
    private float draftT0High = 0.80f;
    private float draftT0Low = 0.60f;
    private float draftT1High = 0.85f;
    private float draftT1Low = 0.65f;
    private int draftPromotionHeat = 1024;
    private int draftDecayTicks = 20;
    private String wmT0HighText = "80%";
    private String wmT0LowText = "60%";
    private String wmT1HighText = "85%";
    private String wmT1LowText = "65%";
    private String wmHeatText = "1024";
    private String wmDecayText = "20t (1.0s)";
    private String wmHitRateText = "0.0%";
    private String wmDestageText = "0.0/s";
    private String wmPromoteText = "0.0/s";
    private String wmBypassText = "0.0/s";
    private String wmHysteresisText = "IDLE";
    private int wmHysteresisColor = BeyondDesktopTokens.STATUS_ONLINE;
    private final Map<Long, PolicyEntryVm> policyByRowId = new HashMap<>();

    private boolean layoutDirty = true;
    private boolean treeDirty = true;
    private boolean textClipDirty = true;
    private @Nullable Font cachedClipFont;
    private @Nullable Listener listener;

    // Static legend labels (zero allocations).
    private static final String LEGEND_NVME = "NVMe";
    private static final String LEGEND_SAS = "SAS";
    private static final String LEGEND_SSD = "SSD";
    private static final String LEGEND_HDD = "HDD";
    private static final String EMPTY_TREE_MSG = "No volumes or servers match filter";

    public VolumesDesktopAppView() {
        for (int i = 0; i < MAX_DRIVE_BAYS; i++) {
            this.cachedBays[i] = new CachedBay();
        }
        this.inspector.setHeaderTitle("VOLUME INSPECTOR");
        this.inspector.setTabs(INSPECTOR_TABS);
        this.inspector.setOnTabChanged(tab -> {
            updateWidgetVisibility();
            refreshInspectorCaches();
            this.layoutDirty = true;
        });

        this.policyTable.setColumns(POLICY_COLUMNS);
        this.policyTable.setRowHeight(14);
        this.policyTable.setEmptyMessage("No policies");
        this.policyTable.setOnRowClick(this::handlePolicyRowClick);
    }

    public void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

    public void init(Font font) {
        if (this.initializedFont == font && this.searchBox != null && this.policyInputBox != null) {
            return;
        }
        this.initializedFont = font;
        this.searchBox = new EditBox(font, 0, 0, 80, CONTROL_H, Component.empty());
        this.searchBox.setMaxLength(48);
        this.searchBox.setBordered(true);
        this.searchBox.setTextColor(BeyondDesktopTokens.TEXT_PRIMARY);
        this.searchBox.setHint(Component.literal("Search...").withColor(BeyondDesktopTokens.TEXT_MUTED));
        this.searchBox.setValue(this.searchQuery);
        this.searchBox.setResponder(this::onSearchTextChanged);

        this.policyInputBox = new EditBox(font, 0, 0, 80, CONTROL_H, Component.empty());
        this.policyInputBox.setMaxLength(64);
        this.policyInputBox.setBordered(true);
        this.policyInputBox.setTextColor(BeyondDesktopTokens.TEXT_PRIMARY);
        this.policyInputBox.setHint(Component.literal("item_id or #tag").withColor(BeyondDesktopTokens.TEXT_MUTED));

        this.layoutDirty = true;
        updateWidgetVisibility();
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
        if (!visible) {
            clearTextFocus();
        }
        updateWidgetVisibility();
    }

    public void setBounds(DesktopViewportLayout.Rect rect) {
        if (rect != null) {
            setBounds(rect.x(), rect.y(), rect.w(), rect.h());
        }
    }

    public void setBounds(int x, int y, int width, int height) {
        DesktopViewportLayout.Rect next = new DesktopViewportLayout.Rect(x, y, Math.max(0, width), Math.max(0, height));
        if (!this.bounds.equals(next)) {
            this.bounds = next;
            this.layoutDirty = true;
            this.textClipDirty = true;
        }
    }

    public void setSnapshot(SnapshotVm snapshot) {
        this.snapshot = (snapshot != null) ? snapshot : SnapshotVm.EMPTY;
        this.volumeById.clear();
        for (VolumeVm vol : this.snapshot.volumes()) {
            this.volumeById.put(vol.volumeId(), vol);
        }
        this.serverById.clear();
        for (ServerVm srv : this.snapshot.servers()) {
            this.serverById.put(srv.serverId(), srv);
        }
        this.selectedServerIds.retainAll(this.serverById.keySet());
        if (this.focusedServerId >= 0L && !this.serverById.containsKey(this.focusedServerId)) {
            this.focusedServerId = -1L;
        }
        if (!this.volumeById.containsKey(this.selectedVolumeId)) {
            this.selectedVolumeId = this.snapshot.volumes().isEmpty() ? 0 : this.snapshot.volumes().get(0).volumeId();
        }
        if (!this.volumeById.containsKey(this.moveTargetVolumeId)) {
            this.moveTargetVolumeId = this.selectedVolumeId;
        }
        this.treeDirty = true;
        this.textClipDirty = true;
        syncDraftWatermarksFromVolume();
        refreshPolicyTable();
        refreshInspectorCaches();
    }

    public Set<Long> getSelectedServerIds() {
        return Collections.unmodifiableSet(this.selectedServerIds);
    }

    public int getActiveInspectorTab() {
        return this.inspector.getActiveTabIndex();
    }

    public void setActiveInspectorTab(int tabIndex) {
        this.inspector.setActiveTabIndex(tabIndex);
        updateWidgetVisibility();
        refreshInspectorCaches();
        this.layoutDirty = true;
    }

    public boolean hasFocusedTextInput() {
        return (this.searchBox != null && this.searchBox.isFocused())
                || (this.policyInputBox != null && this.policyInputBox.isFocused());
    }

    public void clearTextFocus() {
        if (this.searchBox != null) {
            this.searchBox.setFocused(false);
        }
        if (this.policyInputBox != null) {
            this.policyInputBox.setFocused(false);
        }
    }

    public void render(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        render(g, font, mouseX, mouseY, 0.0f);
    }

    public void render(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY, float partialTick) {
        if (!this.visible || this.bounds.w() < 20 || this.bounds.h() < 20) {
            return;
        }
        if (this.searchBox == null || this.policyInputBox == null) {
            init(font);
        }
        if (this.treeDirty) {
            rebuildTreeRows();
        }
        if (this.layoutDirty) {
            recomputeLayout(font);
        }
        if (this.textClipDirty || this.cachedClipFont != font) {
            rebuildTreeTextCache(font);
        }

        // Main view background.
        g.fill(this.bounds.x(), this.bounds.y(), this.bounds.right(), this.bounds.bottom(), BeyondDesktopTokens.APP_CANVAS);

        renderToolbar(g, font, mouseX, mouseY, partialTick);
        renderTreePanel(g, font, mouseX, mouseY);
        renderInspector(g, font, mouseX, mouseY, partialTick);

        // Render Drive Matrix hover tooltip above scissor regions.
        if (this.inspector.getActiveTabIndex() == TAB_DRIVES && this.hoveredBayIndex >= 0) {
            renderBayTooltip(g, font, mouseX, mouseY, this.cachedBays[this.hoveredBayIndex]);
        }
    }

    private void renderToolbar(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY, float partialTick) {
        DesktopViewportLayout.Rect tb = this.toolbarRect;
        if (tb.isEmpty()) {
            return;
        }
        g.fill(tb.x(), tb.y(), tb.right(), tb.bottom(), BeyondDesktopTokens.SIDEBAR_BG);
        BeyondDesktopTokens.drawDividerH(g, tb.x(), tb.bottom() - 1, tb.w(), BeyondDesktopTokens.BORDER);

        if (this.searchBox != null) {
            this.searchBox.extractRenderState(g, mouseX, mouseY, partialTick);
        }

        for (int i = 0; i < TOOLBAR_BTN_COUNT; i++) {
            UiButton btn = this.toolbarButtons[i];
            if (btn == null || btn.w <= 0) {
                continue;
            }
            if (i == BTN_SORT_DIR) {
                renderSortDirectionButton(g, btn, mouseX, mouseY);
            } else {
                renderFlatActionButton(g, font, btn, mouseX, mouseY);
            }
        }
    }

    private void renderTreePanel(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        DesktopViewportLayout.Rect tr = this.treeRect;
        if (tr.w() < 8 || tr.h() < 8) {
            return;
        }
        g.fill(tr.x(), tr.y(), tr.right(), tr.bottom(), BeyondDesktopTokens.PANEL_BG);

        if (this.treeRows.isEmpty()) {
            int msgW = font.width(EMPTY_TREE_MSG);
            int mx = tr.x() + Math.max(4, (tr.w() - msgW) / 2);
            int my = tr.y() + Math.max(4, (tr.h() - 8) / 2);
            g.text(font, EMPTY_TREE_MSG, mx, my, BeyondDesktopTokens.TEXT_MUTED, false);
            return;
        }

        boolean needsScroll = this.totalTreeHeight > tr.h();
        int areaRight = needsScroll ? (tr.right() - SCROLLBAR_WIDTH) : tr.right();
        int areaW = Math.max(0, areaRight - tr.x());

        g.enableScissor(tr.x(), tr.y(), areaRight, tr.bottom());
        int yCursor = tr.y() - this.treeScrollOffset;
        int count = this.treeRows.size();
        for (int i = 0; i < count; i++) {
            TreeRow row = this.treeRows.get(i);
            int rowBottom = yCursor + row.height;
            if (rowBottom <= tr.y()) {
                yCursor = rowBottom;
                continue;
            }
            if (yCursor >= tr.bottom()) {
                break;
            }
            boolean hovered = mouseX >= tr.x() && mouseX < areaRight
                    && mouseY >= Math.max(yCursor, tr.y()) && mouseY < Math.min(rowBottom, tr.bottom());
            switch (row.kind) {
                case VOLUME -> renderVolumeRow(g, font, row, tr.x(), yCursor, areaW, hovered);
                case TIER -> renderTierRow(g, font, row, tr.x(), yCursor, areaW, hovered);
                case SERVER -> renderServerRow(g, font, row, tr.x(), yCursor, areaW, hovered);
            }
            yCursor = rowBottom;
        }
        g.disableScissor();

        if (needsScroll) {
            renderTreeScrollbar(g, areaRight, tr.y(), SCROLLBAR_WIDTH, tr.h());
        }
    }

    private void renderVolumeRow(GuiGraphicsExtractor g, Font font, TreeRow row, int rx, int ry, int rw, boolean hovered) {
        boolean selected = (row.volumeId == this.selectedVolumeId && this.focusedServerId < 0L);
        int bg = selected
                ? BeyondDesktopTokens.ROW_SELECTED_BG
                : (hovered ? BeyondDesktopTokens.ROW_HOVER_BG : BeyondDesktopTokens.ELEVATED_BG);
        g.fill(rx, ry, rx + rw, ry + row.height, bg);
        if (selected) {
            g.fill(rx, ry, rx + 2, ry + row.height, BeyondDesktopTokens.BORDER_ACTIVE);
        }
        BeyondDesktopTokens.drawDividerH(g, rx, ry + row.height - 1, rw, BeyondDesktopTokens.BORDER);

        drawDisclosureChevron(g, rx + 6, ry + 7, row.expanded, BeyondDesktopTokens.TEXT_SECONDARY);

        int rightEdge = rx + rw - 4;
        if (!row.rightBadge.isEmpty()) {
            rightEdge = BeyondDesktopTokens.drawBadgeRight(
                    g, font, rightEdge, ry + (row.height - BeyondDesktopTokens.BADGE_HEIGHT) / 2,
                    row.rightBadge, row.rightBadgeColor
            );
        }
        int barW = Math.min(44, Math.max(0, rightEdge - (rx + 90)));
        if (barW >= 24) {
            int barX = rightEdge - barW;
            int barY = ry + (row.height - 5) / 2;
            BeyondDesktopTokens.drawProgressBar(g, barX, barY, barW, 5, row.fillRatio, fillColorForRatio(row.fillRatio));
            rightEdge = barX - 4;
        }
        int usageW = font.width(row.usageText);
        if (rightEdge - usageW > rx + 60) {
            g.text(font, row.usageText, rightEdge - usageW, ry + (row.height - 8) / 2, BeyondDesktopTokens.TEXT_SECONDARY, false);
        }
        g.text(font, row.clippedPrimary, rx + 16, ry + (row.height - 8) / 2, BeyondDesktopTokens.TEXT_PRIMARY, false);
    }

    private void renderTierRow(GuiGraphicsExtractor g, Font font, TreeRow row, int rx, int ry, int rw, boolean hovered) {
        int bg = hovered ? BeyondDesktopTokens.ROW_HOVER_BG : BeyondDesktopTokens.SIDEBAR_BG;
        g.fill(rx, ry, rx + rw, ry + row.height, bg);
        BeyondDesktopTokens.drawDividerH(g, rx + 10, ry + row.height - 1, Math.max(0, rw - 10), BeyondDesktopTokens.DIVIDER);

        // Crisp 1 px vector tree guide lines from Volume -> Tier.
        int vLineX = rx + 9;
        int midY = ry + row.height / 2;
        int vBottom = row.lastTierInVolume ? midY + 1 : ry + row.height;
        g.fill(vLineX, ry, vLineX + 1, vBottom, BeyondDesktopTokens.BORDER);
        g.fill(vLineX, midY, rx + 16, midY + 1, BeyondDesktopTokens.BORDER);

        drawDisclosureChevron(g, rx + 18, ry + 6, row.expanded, row.accentColor);
        g.fill(rx + 26, ry + 5, rx + 30, ry + 11, row.accentColor);
        g.text(font, row.clippedPrimary, rx + 34, ry + (row.height - 8) / 2, row.accentColor, false);

        int usageW = font.width(row.usageText);
        if (rx + rw - usageW - 5 > rx + 90) {
            g.text(font, row.usageText, rx + rw - usageW - 5, ry + (row.height - 8) / 2, BeyondDesktopTokens.TEXT_SECONDARY, false);
        }
    }

    private void renderServerRow(GuiGraphicsExtractor g, Font font, TreeRow row, int rx, int ry, int rw, boolean hovered) {
        ServerVm srv = row.server;
        if (srv == null) {
            return;
        }
        boolean checked = this.selectedServerIds.contains(srv.serverId());
        boolean focused = (srv.serverId() == this.focusedServerId);
        int bg = checked
                ? BeyondDesktopTokens.ROW_SELECTED_BG
                : (hovered ? BeyondDesktopTokens.ROW_HOVER_BG : BeyondDesktopTokens.PANEL_BG);
        g.fill(rx, ry, rx + rw, ry + row.height, bg);
        if (focused || checked) {
            g.fill(rx, ry, rx + 2, ry + row.height, BeyondDesktopTokens.BORDER_ACTIVE);
        }
        BeyondDesktopTokens.drawDividerH(g, rx + 22, ry + row.height - 1, Math.max(0, rw - 22), BeyondDesktopTokens.DIVIDER);

        // Crisp 1 px nested vector tree guide lines.
        int volGuideX = rx + 9;
        if (!row.lastTierInVolume) {
            g.fill(volGuideX, ry, volGuideX + 1, ry + row.height, BeyondDesktopTokens.BORDER);
        }
        int tierGuideX = rx + 21;
        int branchY = ry + 8;
        int tierBottom = row.lastServerInTier ? branchY + 1 : ry + row.height;
        g.fill(tierGuideX, ry, tierGuideX + 1, tierBottom, BeyondDesktopTokens.BORDER);
        g.fill(tierGuideX, branchY, rx + 28, branchY + 1, BeyondDesktopTokens.BORDER);

        // Checkbox (8x8 sharp vector square).
        int cbX = rx + 30;
        int cbY = ry + 4;
        g.fill(cbX, cbY, cbX + 8, cbY + 8, checked ? BeyondDesktopTokens.ROW_SELECTED_BG : BeyondDesktopTokens.INPUT_BG);
        g.outline(cbX, cbY, 8, 8, checked ? BeyondDesktopTokens.BORDER_ACTIVE : BeyondDesktopTokens.BORDER);
        if (checked) {
            g.fill(cbX + 2, cbY + 2, cbX + 6, cbY + 6, BeyondDesktopTokens.BORDER_ACTIVE);
        }

        // Line 1: Server name + optional beacon indicator + reachability badge.
        int rightEdge = rx + rw - 4;
        rightEdge = BeyondDesktopTokens.drawBadgeRight(g, font, rightEdge, ry + 2, row.rightBadge, row.rightBadgeColor);
        if (srv.beaconActive()) {
            g.fill(rightEdge - 6, ry + 4, rightEdge, ry + 10, BeyondDesktopTokens.STATUS_WARN);
            g.outline(rightEdge - 7, ry + 3, 8, 8, BeyondDesktopTokens.TEXT_PRIMARY);
        }
        g.text(font, row.clippedPrimary, rx + 42, ry + 4, BeyondDesktopTokens.TEXT_PRIMARY, false);

        // Line 2: [U | IP | VLAN] badge text + media badge + fill progress bar + Used/Max.
        int line2Y = ry + 15;
        g.text(font, row.clippedSecondary, rx + 42, line2Y + 1, BeyondDesktopTokens.TEXT_SECONDARY, false);

        int l2Right = rx + rw - 4;
        int usageW = font.width(row.usageText);
        int usedX = l2Right - usageW;
        if (usedX > rx + 115) {
            g.text(font, row.usageText, usedX, line2Y + 1, BeyondDesktopTokens.TEXT_SECONDARY, false);
            l2Right = usedX - 4;
        }
        int barW = Math.min(46, Math.max(0, l2Right - (rx + 122)));
        if (barW >= 22) {
            int barX = l2Right - barW;
            BeyondDesktopTokens.drawProgressBar(g, barX, line2Y + 2, barW, 5, row.fillRatio, fillColorForRatio(row.fillRatio));
            l2Right = barX - 4;
        }
        if (!row.mediaBadge.isEmpty()) {
            int mw = BeyondDesktopTokens.measureBadgeWidth(font, row.mediaBadge);
            if (l2Right - mw >= rx + 108) {
                BeyondDesktopTokens.drawBadgeRight(g, font, l2Right, line2Y - 1, row.mediaBadge, row.accentColor);
            }
        }
    }

    private void renderTreeScrollbar(GuiGraphicsExtractor g, int sx, int sy, int sw, int sh) {
        g.fill(sx, sy, sx + sw, sy + sh, BeyondDesktopTokens.INPUT_BG);
        int maxScroll = Math.max(1, this.totalTreeHeight - sh);
        int thumbH = Math.max(14, (int) Math.round((double) sh * sh / Math.max(1, this.totalTreeHeight)));
        if (thumbH > sh) {
            thumbH = sh;
        }
        int trackRange = Math.max(0, sh - thumbH);
        int thumbY = sy + (int) Math.round((double) this.treeScrollOffset * trackRange / maxScroll);
        int thumbColor = this.draggingTreeScroll ? BeyondDesktopTokens.BORDER_ACTIVE : BeyondDesktopTokens.BORDER;
        g.fill(sx + 1, thumbY, sx + sw - 1, thumbY + thumbH, thumbColor);
    }

    private void renderInspector(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY, float partialTick) {
        if (!this.inspector.isVisible()) {
            return;
        }
        this.inspector.renderFrame(g, font, mouseX, mouseY);
        DesktopViewportLayout.Rect body = this.inspector.bodyRect();
        if (body.w() < 12 || body.h() < 12) {
            return;
        }
        this.hoveredBayIndex = -1;
        this.inspector.beginBodyScissor(g);
        switch (this.inspector.getActiveTabIndex()) {
            case TAB_OVERVIEW -> renderOverviewTab(g, font, body, mouseX, mouseY);
            case TAB_DRIVES -> renderDriveMatrixTab(g, font, body, mouseX, mouseY);
            case TAB_TIERING -> renderTieringTab(g, font, body, mouseX, mouseY);
            case TAB_POLICIES -> renderPoliciesTab(g, font, body, mouseX, mouseY, partialTick);
            default -> {
            }
        }
        this.inspector.endBodyScissor(g);
    }

    private void renderOverviewTab(GuiGraphicsExtractor g, Font font, DesktopViewportLayout.Rect body, int mouseX, int mouseY) {
        int x = body.x();
        int y = body.y();
        int w = body.w();

        // Header card.
        int cardH = 40;
        BeyondDesktopTokens.drawFlatPanel(g, x, y, w, cardH, BeyondDesktopTokens.ELEVATED_BG, BeyondDesktopTokens.BORDER);
        if (!this.ovBadge.isEmpty()) {
            BeyondDesktopTokens.drawBadgeRight(g, font, x + w - 4, y + 4, this.ovBadge, this.ovBadgeColor);
        }
        int titleMaxW = Math.max(16, w - (this.ovBadge.isEmpty() ? 10 : font.width(this.ovBadge) + 18));
        g.text(font, clipToWidth(font, this.ovTitle, titleMaxW), x + 5, y + 6, BeyondDesktopTokens.TEXT_PRIMARY, false);
        g.text(font, clipToWidth(font, this.ovMetaLine1, w - 10), x + 5, y + 18, BeyondDesktopTokens.TEXT_SECONDARY, false);
        g.text(font, clipToWidth(font, this.ovMetaLine2, w - 10), x + 5, y + 28, BeyondDesktopTokens.TEXT_MUTED, false);
        y += cardH + 5;

        // Fill bar + live BW/t & HU totals.
        g.text(font, "CAPACITY", x, y, BeyondDesktopTokens.TEXT_MUTED, false);
        int capLabelW = font.width("CAPACITY") + 4;
        String clippedUsage = clipToWidth(font, this.ovUsageText, Math.max(12, w - capLabelW));
        int uw = font.width(clippedUsage);
        g.text(font, clippedUsage, x + w - uw, y, BeyondDesktopTokens.TEXT_PRIMARY, false);
        y += 10;
        BeyondDesktopTokens.drawProgressBar(g, x, y, w, 7, this.ovFillRatio, fillColorForRatio(this.ovFillRatio));
        y += 11;

        int halfW = (w - 4) / 2;
        drawMiniStatCard(g, font, x, y, halfW, "BW / TICK", this.ovBwText, BeyondDesktopTokens.STATUS_HIGH_SPEED);
        drawMiniStatCard(g, font, x + halfW + 4, y, w - halfW - 4, "THERMAL", this.ovHuText, BeyondDesktopTokens.STATUS_WARN);
        y += 28;

        if (!this.ovBreakdownText.isEmpty()) {
            g.text(font, clipToWidth(font, this.ovBreakdownText, w), x, y, BeyondDesktopTokens.TEXT_SECONDARY, false);
            y += 11;
        }

        // SET ROLE buttons.
        if (this.ovBulkMode || this.ovHasServer) {
            g.text(font, "SET ROLE", x, y, BeyondDesktopTokens.TEXT_MUTED, false);
            y += 10;
            for (int i = ACT_ROLE_HOT; i <= ACT_ROLE_AUTO; i++) {
                if (this.overviewButtons[i] != null) {
                    renderFlatActionButton(g, font, this.overviewButtons[i], mouseX, mouseY);
                }
            }
            y += 19;

            // Move to Volume selector.
            g.text(font, "MOVE TO VOLUME", x, y, BeyondDesktopTokens.TEXT_MUTED, false);
            y += 10;
            if (this.overviewButtons[ACT_VOL_PREV] != null) {
                renderFlatActionButton(g, font, this.overviewButtons[ACT_VOL_PREV], mouseX, mouseY);
            }
            if (this.overviewButtons[ACT_VOL_NEXT] != null) {
                renderFlatActionButton(g, font, this.overviewButtons[ACT_VOL_NEXT], mouseX, mouseY);
            }
            int labelStart = x + 16;
            int labelW = Math.max(12, w - 32);
            g.fill(labelStart, y, labelStart + labelW, y + CONTROL_H, BeyondDesktopTokens.INPUT_BG);
            g.outline(labelStart, y, labelW, CONTROL_H, BeyondDesktopTokens.BORDER);
            g.text(font, clipToWidth(font, this.ovMoveTargetName, labelW - 6), labelStart + 3, y + 3,
                    BeyondDesktopTokens.TEXT_PRIMARY, false);
            if (this.overviewButtons[ACT_MOVE_VOL] != null) {
                renderFlatActionButton(g, font, this.overviewButtons[ACT_MOVE_VOL], mouseX, mouseY);
            }
            if (!this.ovBulkMode && this.ovHasServer && this.overviewButtons[ACT_BEACON] != null) {
                renderFlatActionButton(g, font, this.overviewButtons[ACT_BEACON], mouseX, mouseY);
            }
        }
    }

    private void renderDriveMatrixTab(GuiGraphicsExtractor g, Font font, DesktopViewportLayout.Rect body, int mouseX, int mouseY) {
        int x = body.x();
        int y = body.y();
        int w = body.w();

        BeyondDesktopTokens.drawBadgeRight(g, font, x + w, y, this.driveCountBadge, BeyondDesktopTokens.STATUS_L3);
        g.text(font, clipToWidth(font, this.driveHeaderText, w - 42), x, y + 2, BeyondDesktopTokens.TEXT_PRIMARY, false);
        y += 14;

        // Compact color legend strip.
        int lx = x;
        lx = drawLegendChip(g, font, lx, y, DriveMediaType.NVME.color(), LEGEND_NVME);
        lx = drawLegendChip(g, font, lx, y, DriveMediaType.SAS_SSD.color(), LEGEND_SAS);
        lx = drawLegendChip(g, font, lx, y, DriveMediaType.SATA_SSD.color(), LEGEND_SSD);
        drawLegendChip(g, font, lx, y, DriveMediaType.HDD.color(), LEGEND_HDD);

        // Authentic 60-bay graphical bay grid.
        int gap = 2;
        int idx = 0;
        for (int r = 0; r < this.matrixRows; r++) {
            int cy = this.matrixStartY + r * (this.matrixCellH + gap);
            for (int c = 0; c < this.matrixCols && idx < MAX_DRIVE_BAYS; c++, idx++) {
                int cx = this.matrixStartX + c * (this.matrixCellW + gap);
                CachedBay bay = this.cachedBays[idx];
                boolean hovered = mouseX >= cx && mouseX < cx + this.matrixCellW
                        && mouseY >= cy && mouseY < cy + this.matrixCellH
                        && body.contains(mouseX, mouseY);
                if (hovered) {
                    this.hoveredBayIndex = idx;
                }

                int slotBg = bay.occupied ? BeyondDesktopTokens.ELEVATED_BG : BeyondDesktopTokens.INPUT_BG;
                int border = hovered
                        ? BeyondDesktopTokens.TEXT_PRIMARY
                        : (bay.occupied ? BeyondDesktopTokens.withAlpha(bay.mediaType.color(), 0xB0) : BeyondDesktopTokens.DIVIDER);
                g.fill(cx, cy, cx + this.matrixCellW, cy + this.matrixCellH, slotBg);
                g.outline(cx, cy, this.matrixCellW, this.matrixCellH, border);

                if (bay.occupied) {
                    // Top media accent stripe.
                    g.fill(cx + 1, cy + 1, cx + this.matrixCellW - 1, cy + 3, bay.mediaType.color());
                    // Per-bay fill bar along bottom interior.
                    int barX = cx + 1;
                    int barW = Math.max(1, this.matrixCellW - 2);
                    int barH = Math.max(2, this.matrixCellH - 5);
                    int barY = cy + this.matrixCellH - 1 - barH;
                    g.fill(barX, barY, barX + barW, barY + barH, BeyondDesktopTokens.APP_CANVAS);
                    int fillH = (int) Math.round(barH * bay.fillRatio);
                    if (fillH > 0) {
                        int fillColor = bay.fillRatio >= 0.90
                                ? BeyondDesktopTokens.STATUS_ERROR
                                : bay.mediaType.color();
                        g.fill(barX, barY + (barH - fillH), barX + barW, barY + barH, fillColor);
                    }
                } else {
                    // Empty caddy notch.
                    int midY = cy + this.matrixCellH / 2;
                    g.fill(cx + 2, midY, cx + this.matrixCellW - 2, midY + 1, 0xFF232C3B);
                }
            }
        }
    }

    private void renderTieringTab(GuiGraphicsExtractor g, Font font, DesktopViewportLayout.Rect body, int mouseX, int mouseY) {
        int x = body.x();
        int y = body.y();
        int w = body.w();

        int hystBadgeW = BeyondDesktopTokens.measureBadgeWidth(font, this.wmHysteresisText);
        g.text(font, clipToWidth(font, this.wmVolName, Math.max(16, w - hystBadgeW - 6)), x, y + 2, BeyondDesktopTokens.TEXT_PRIMARY, false);
        BeyondDesktopTokens.drawBadgeRight(g, font, x + w, y, this.wmHysteresisText, this.wmHysteresisColor);
        y += 15;

        // T0 Hot Cache Watermark Bar + steppers.
        y = renderWatermarkBlock(g, font, x, y, w, "T0 HOT CACHE",
                this.draftT0Low, this.draftT0High,
                this.wmT0LowText, this.wmT0HighText,
                WM_T0_LOW_DEC, WM_T0_LOW_INC, WM_T0_HIGH_DEC, WM_T0_HIGH_INC,
                BeyondDesktopTokens.STATUS_HIGH_SPEED, mouseX, mouseY);
        y += 4;

        // T1 Warm Active Watermark Bar + steppers.
        y = renderWatermarkBlock(g, font, x, y, w, "T1 WARM ACTIVE",
                this.draftT1Low, this.draftT1High,
                this.wmT1LowText, this.wmT1HighText,
                WM_T1_LOW_DEC, WM_T1_LOW_INC, WM_T1_HIGH_DEC, WM_T1_HIGH_INC,
                BeyondDesktopTokens.STATUS_L3, mouseX, mouseY);
        y += 4;

        // Promotion Heat & Decay Interval steppers.
        drawStepperRow(g, font, x, y, w, "PROMO HEAT", this.wmHeatText,
                this.wmButtons[WM_HEAT_DEC], this.wmButtons[WM_HEAT_INC], mouseX, mouseY);
        y += 16;
        drawStepperRow(g, font, x, y, w, "DECAY", this.wmDecayText,
                this.wmButtons[WM_DECAY_DEC], this.wmButtons[WM_DECAY_INC], mouseX, mouseY);
        y += 18;

        // Live telemetry cards (2x2).
        int halfW = (w - 4) / 2;
        drawMiniStatCard(g, font, x, y, halfW, "CACHE HIT %", this.wmHitRateText, BeyondDesktopTokens.STATUS_ONLINE);
        drawMiniStatCard(g, font, x + halfW + 4, y, w - halfW - 4, "DESTAGE /s", this.wmDestageText, BeyondDesktopTokens.STATUS_WARN);
        y += 28;
        drawMiniStatCard(g, font, x, y, halfW, "PROMOTE /s", this.wmPromoteText, BeyondDesktopTokens.STATUS_HIGH_SPEED);
        drawMiniStatCard(g, font, x + halfW + 4, y, w - halfW - 4, "BYPASS /s", this.wmBypassText, BeyondDesktopTokens.TEXT_SECONDARY);
    }

    private int renderWatermarkBlock(
            GuiGraphicsExtractor g,
            Font font,
            int x,
            int y,
            int w,
            String title,
            float low,
            float high,
            String lowText,
            String highText,
            int lowDecIdx,
            int lowIncIdx,
            int highDecIdx,
            int highIncIdx,
            int accent,
            int mouseX,
            int mouseY
    ) {
        g.text(font, clipToWidth(font, title, w), x, y, accent, false);
        y += 9;

        // Threshold bar showing normal (0..low), hysteresis band (low..high), destage zone (high..100%).
        int barH = 8;
        g.fill(x, y, x + w, y + barH, BeyondDesktopTokens.INPUT_BG);
        int innerW = Math.max(2, w - 2);
        int lowPx = x + 1 + Math.round(innerW * low);
        int highPx = x + 1 + Math.round(innerW * high);
        g.fill(x + 1, y + 1, lowPx, y + barH - 1, BeyondDesktopTokens.withAlpha(BeyondDesktopTokens.STATUS_ONLINE, 0x99));
        g.fill(lowPx, y + 1, highPx, y + barH - 1, BeyondDesktopTokens.withAlpha(BeyondDesktopTokens.STATUS_WARN, 0xAA));
        g.fill(highPx, y + 1, x + 1 + innerW, y + barH - 1, BeyondDesktopTokens.withAlpha(BeyondDesktopTokens.STATUS_ERROR, 0xAA));
        g.fill(lowPx, y, lowPx + 1, y + barH, BeyondDesktopTokens.TEXT_PRIMARY);
        g.fill(highPx, y, highPx + 1, y + barH, BeyondDesktopTokens.TEXT_PRIMARY);
        g.outline(x, y, w, barH, BeyondDesktopTokens.BORDER);
        y += barH + 3;

        drawStepperRow(g, font, x, y, w, "LOW", lowText, this.wmButtons[lowDecIdx], this.wmButtons[lowIncIdx], mouseX, mouseY);
        y += 14;
        drawStepperRow(g, font, x, y, w, "HIGH", highText, this.wmButtons[highDecIdx], this.wmButtons[highIncIdx], mouseX, mouseY);
        return y + 14;
    }

    private void drawStepperRow(
            GuiGraphicsExtractor g,
            Font font,
            int x,
            int y,
            int w,
            String label,
            String value,
            @Nullable UiButton decBtn,
            @Nullable UiButton incBtn,
            int mouseX,
            int mouseY
    ) {
        int rightLimit = (decBtn != null) ? (decBtn.x - 4) : (x + w);
        int maxValW = Math.max(12, rightLimit - x - 34);
        String shownVal = clipToWidth(font, value, maxValW);
        int valW = font.width(shownVal);
        int valX = Math.max(x + 34, rightLimit - valW);
        String shownLabel = clipToWidth(font, label, Math.max(12, valX - x - 4));
        g.text(font, shownLabel, x, y + 2, BeyondDesktopTokens.TEXT_SECONDARY, false);
        g.text(font, shownVal, valX, y + 2, BeyondDesktopTokens.TEXT_PRIMARY, false);
        if (decBtn != null) {
            renderFlatActionButton(g, font, decBtn, mouseX, mouseY);
        }
        if (incBtn != null) {
            renderFlatActionButton(g, font, incBtn, mouseX, mouseY);
        }
    }

    private void renderPoliciesTab(
            GuiGraphicsExtractor g,
            Font font,
            DesktopViewportLayout.Rect body,
            int mouseX,
            int mouseY,
            float partialTick
    ) {
        if (this.policyInputBox != null) {
            this.policyInputBox.extractRenderState(g, mouseX, mouseY, partialTick);
        }
        for (int i = 0; i < POL_BTN_COUNT; i++) {
            if (this.policyButtons[i] != null) {
                renderFlatActionButton(g, font, this.policyButtons[i], mouseX, mouseY);
            }
        }
        this.policyTable.render(g, font, mouseX, mouseY);
    }

    private void renderBayTooltip(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY, CachedBay bay) {
        if (!bay.occupied) {
            return;
        }
        int tw = Math.max(
                Math.max(font.width(bay.tipSlot), font.width(bay.tipMedia)),
                Math.max(font.width(bay.tipUsage), font.width(bay.tipPerf))
        ) + 10;
        int th = 42;
        int tx = mouseX + 10;
        int ty = mouseY - th / 2;
        if (tx + tw > this.bounds.right() - 2) {
            tx = mouseX - tw - 8;
        }
        tx = Math.max(this.bounds.x() + 2, Math.min(tx, this.bounds.right() - tw - 2));
        ty = Math.max(this.bounds.y() + 2, Math.min(ty, this.bounds.bottom() - th - 2));

        BeyondDesktopTokens.drawChamferedBox(g, tx, ty, tw, th, BeyondDesktopTokens.TITLEBAR_BG, bay.mediaType.color());
        g.text(font, bay.tipSlot, tx + 5, ty + 4, BeyondDesktopTokens.TEXT_PRIMARY, false);
        g.text(font, bay.tipMedia, tx + 5, ty + 13, bay.mediaType.color(), false);
        g.text(font, bay.tipUsage, tx + 5, ty + 22, BeyondDesktopTokens.TEXT_SECONDARY, false);
        g.text(font, bay.tipPerf, tx + 5, ty + 31, BeyondDesktopTokens.TEXT_MUTED, false);
    }

    private void drawMiniStatCard(GuiGraphicsExtractor g, Font font, int x, int y, int w, String label, String value, int accent) {
        BeyondDesktopTokens.drawFlatPanel(g, x, y, w, 24, BeyondDesktopTokens.INPUT_BG, BeyondDesktopTokens.BORDER);
        g.fill(x, y, x + 2, y + 24, accent);
        g.text(font, clipToWidth(font, label, w - 7), x + 5, y + 3, BeyondDesktopTokens.TEXT_MUTED, false);
        g.text(font, clipToWidth(font, value, w - 7), x + 5, y + 13, BeyondDesktopTokens.TEXT_PRIMARY, false);
    }

    private static int drawLegendChip(GuiGraphicsExtractor g, Font font, int x, int y, int color, String label) {
        g.fill(x, y + 2, x + 5, y + 7, color);
        g.text(font, label, x + 7, y + 1, BeyondDesktopTokens.TEXT_SECONDARY, false);
        return x + 7 + font.width(label) + 6;
    }

    private static void renderFlatActionButton(GuiGraphicsExtractor g, Font font, UiButton btn, int mouseX, int mouseY) {
        boolean hovered = btn.contains(mouseX, mouseY);
        int bg = btn.active
                ? BeyondDesktopTokens.ROW_SELECTED_BG
                : (hovered ? BeyondDesktopTokens.ROW_HOVER_BG : BeyondDesktopTokens.ELEVATED_BG);
        int border = btn.active
                ? btn.accentColor
                : (hovered ? BeyondDesktopTokens.BORDER_ACTIVE : BeyondDesktopTokens.BORDER);
        g.fill(btn.x, btn.y, btn.x + btn.w, btn.y + btn.h, bg);
        g.outline(btn.x, btn.y, btn.w, btn.h, border);
        int tw = font.width(btn.label);
        int textColor = btn.active ? btn.accentColor : (hovered ? BeyondDesktopTokens.TEXT_PRIMARY : BeyondDesktopTokens.TEXT_SECONDARY);
        g.text(font, btn.label, btn.x + (btn.w - tw) / 2, btn.y + (btn.h - 8) / 2, textColor, false);
    }

    private void renderSortDirectionButton(GuiGraphicsExtractor g, UiButton btn, int mouseX, int mouseY) {
        boolean hovered = btn.contains(mouseX, mouseY);
        g.fill(btn.x, btn.y, btn.x + btn.w, btn.y + btn.h, hovered ? BeyondDesktopTokens.ROW_HOVER_BG : BeyondDesktopTokens.ELEVATED_BG);
        g.outline(btn.x, btn.y, btn.w, btn.h, hovered ? BeyondDesktopTokens.BORDER_ACTIVE : BeyondDesktopTokens.BORDER);
        int cx = btn.x + (btn.w - 5) / 2;
        int cy = btn.y + (btn.h - 3) / 2;
        int color = BeyondDesktopTokens.BORDER_ACTIVE;
        if (this.sortAsc) {
            g.fill(cx + 2, cy, cx + 3, cy + 1, color);
            g.fill(cx + 1, cy + 1, cx + 4, cy + 2, color);
            g.fill(cx, cy + 2, cx + 5, cy + 3, color);
        } else {
            g.fill(cx, cy, cx + 5, cy + 1, color);
            g.fill(cx + 1, cy + 1, cx + 4, cy + 2, color);
            g.fill(cx + 2, cy + 2, cx + 3, cy + 3, color);
        }
    }

    private static void drawDisclosureChevron(GuiGraphicsExtractor g, int x, int y, boolean expanded, int color) {
        if (expanded) {
            g.fill(x, y, x + 5, y + 1, color);
            g.fill(x + 1, y + 1, x + 4, y + 2, color);
            g.fill(x + 2, y + 2, x + 3, y + 3, color);
        } else {
            g.fill(x, y - 1, x + 1, y + 4, color);
            g.fill(x + 1, y, x + 2, y + 3, color);
            g.fill(x + 2, y + 1, x + 3, y + 2, color);
        }
    }

    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return mouseClicked(event.x(), event.y(), event.button(), event.hasShiftDown(), doubleClick);
    }

    public boolean mouseClicked(double mx, double my, int button, boolean shiftDown, boolean doubleClick) {
        if (!this.visible || !this.bounds.contains(mx, my)) {
            return false;
        }
        // Let EditBoxes handle focus first.
        if (this.searchBox != null && this.searchBox.isVisible() && this.searchBox.isMouseOver(mx, my)) {
            clearTextFocus();
            this.searchBox.setFocused(true);
            return this.searchBox.mouseClicked(new MouseButtonEvent(mx, my, new net.minecraft.client.input.MouseButtonInfo(button, shiftDown ? 1 : 0)), doubleClick);
        }
        if (this.policyInputBox != null && this.policyInputBox.isVisible() && this.policyInputBox.isMouseOver(mx, my)) {
            clearTextFocus();
            this.policyInputBox.setFocused(true);
            return this.policyInputBox.mouseClicked(new MouseButtonEvent(mx, my, new net.minecraft.client.input.MouseButtonInfo(button, shiftDown ? 1 : 0)), doubleClick);
        }
        clearTextFocus();

        // Toolbar buttons.
        if (button == 0 && this.toolbarRect.contains(mx, my)) {
            for (int i = 0; i < TOOLBAR_BTN_COUNT; i++) {
                UiButton btn = this.toolbarButtons[i];
                if (btn != null && btn.contains(mx, my)) {
                    handleToolbarAction(i);
                    return true;
                }
            }
            return true;
        }

        // Inspector frame & sub-tabs.
        if (this.inspector.isVisible() && this.inspector.bounds().contains(mx, my)) {
            if (button == 0 && this.inspector.mouseClicked(mx, my)) {
                return true;
            }
            if (button == 0) {
                return handleInspectorClick(mx, my, shiftDown, doubleClick);
            }
            return true;
        }

        // Hierarchical tree click (supports left-click + shift-range select + right-click beacon).
        if (this.treeRect.contains(mx, my)) {
            return handleTreeClick(mx, my, button, shiftDown);
        }
        return false;
    }

    private void handleToolbarAction(int idx) {
        switch (idx) {
            case BTN_SORT_KEY -> {
                this.sortKey = this.sortKey.next();
                this.treeDirty = true;
                this.layoutDirty = true;
            }
            case BTN_SORT_DIR -> {
                this.sortAsc = !this.sortAsc;
                this.treeDirty = true;
            }
            case BTN_QS_ALL -> applyQuickSelect(QuickSelectFilter.ALL);
            case BTN_QS_NONE -> applyQuickSelect(QuickSelectFilter.NONE);
            case BTN_QS_NVME -> applyQuickSelect(QuickSelectFilter.NVME);
            case BTN_QS_SSD -> applyQuickSelect(QuickSelectFilter.SSD);
            case BTN_QS_HDD -> applyQuickSelect(QuickSelectFilter.HDD);
            case BTN_NEW_VOL -> {
                if (this.listener != null) {
                    this.listener.onCreateVolume("Volume-" + (this.snapshot.volumes().size() + 1));
                }
            }
            case BTN_DEL_VOL -> {
                if (this.listener != null && this.volumeById.containsKey(this.selectedVolumeId)) {
                    this.listener.onDeleteVolume(this.selectedVolumeId);
                }
            }
            default -> {
            }
        }
    }

    private void applyQuickSelect(QuickSelectFilter filter) {
        if (filter == QuickSelectFilter.NONE) {
            this.selectedServerIds.clear();
            this.treeDirty = true;
            refreshInspectorCaches();
            return;
        }
        this.selectedServerIds.clear();
        for (TreeRow row : this.treeRows) {
            if (row.kind != TreeRowKind.SERVER || row.server == null) {
                continue;
            }
            DriveMediaType media = row.server.primaryMedia();
            boolean match = switch (filter) {
                case ALL -> true;
                case NVME -> media == DriveMediaType.NVME;
                case SSD -> media == DriveMediaType.SATA_SSD || media == DriveMediaType.SAS_SSD;
                case HDD -> media == DriveMediaType.HDD;
                default -> false;
            };
            if (match) {
                this.selectedServerIds.add(row.server.serverId());
            }
        }
        this.treeDirty = true;
        refreshInspectorCaches();
    }

    private boolean handleTreeClick(double mx, double my, int button, boolean shiftDown) {
        boolean needsScroll = this.totalTreeHeight > this.treeRect.h();
        if (button == 0 && needsScroll && mx >= this.treeRect.right() - SCROLLBAR_WIDTH) {
            this.draggingTreeScroll = true;
            this.treeDragStartY = (int) Math.round(my);
            this.treeDragStartScroll = this.treeScrollOffset;
            int maxScroll = Math.max(1, this.totalTreeHeight - this.treeRect.h());
            double ratio = Math.max(0.0, Math.min(1.0, (my - this.treeRect.y()) / Math.max(1, this.treeRect.h())));
            this.treeScrollOffset = clampInt((int) Math.round(ratio * maxScroll), 0, maxScroll);
            return true;
        }

        int targetY = (int) Math.floor(my) - this.treeRect.y() + this.treeScrollOffset;
        int curY = 0;
        int hitIdx = -1;
        for (int i = 0; i < this.treeRows.size(); i++) {
            TreeRow row = this.treeRows.get(i);
            if (targetY >= curY && targetY < curY + row.height) {
                hitIdx = i;
                break;
            }
            curY += row.height;
        }
        if (hitIdx < 0) {
            return true;
        }
        TreeRow clicked = this.treeRows.get(hitIdx);

        if (clicked.kind == TreeRowKind.VOLUME) {
            if (button == 0) {
                this.selectedVolumeId = clicked.volumeId;
                this.focusedServerId = -1L;
                if (mx < this.treeRect.x() + 18) {
                    if (!this.collapsedVolumes.remove(clicked.volumeId)) {
                        this.collapsedVolumes.add(clicked.volumeId);
                    }
                    this.treeDirty = true;
                    this.textClipDirty = true;
                }
                syncDraftWatermarksFromVolume();
                refreshPolicyTable();
                refreshInspectorCaches();
            }
            return true;
        }

        if (clicked.kind == TreeRowKind.TIER && clicked.tierRole != null) {
            if (button == 0) {
                long tierKey = tierCollapseKey(clicked.volumeId, clicked.tierRole);
                if (!this.collapsedTiers.remove(tierKey)) {
                    this.collapsedTiers.add(tierKey);
                }
                this.selectedVolumeId = clicked.volumeId;
                this.treeDirty = true;
                this.textClipDirty = true;
            }
            return true;
        }

        if (clicked.kind == TreeRowKind.SERVER && clicked.server != null) {
            ServerVm srv = clicked.server;
            if (button == 1) {
                // Right-click triggers HP iLO locator beacon callback!
                if (this.listener != null) {
                    this.listener.onToggleLocatorBeacon(srv.serverId());
                }
                return true;
            }
            if (button == 0) {
                this.selectedVolumeId = srv.volumeId();
                boolean onCheckbox = mx >= this.treeRect.x() + 27 && mx <= this.treeRect.x() + 41;
                if (shiftDown && this.lastAnchorTreeIndex >= 0 && this.lastAnchorTreeIndex < this.treeRows.size()) {
                    int lo = Math.min(this.lastAnchorTreeIndex, hitIdx);
                    int hi = Math.max(this.lastAnchorTreeIndex, hitIdx);
                    for (int i = lo; i <= hi; i++) {
                        TreeRow r = this.treeRows.get(i);
                        if (r.kind == TreeRowKind.SERVER && r.server != null) {
                            this.selectedServerIds.add(r.server.serverId());
                        }
                    }
                    this.focusedServerId = srv.serverId();
                } else if (onCheckbox) {
                    if (!this.selectedServerIds.remove(srv.serverId())) {
                        this.selectedServerIds.add(srv.serverId());
                    }
                    this.focusedServerId = srv.serverId();
                    this.lastAnchorTreeIndex = hitIdx;
                } else {
                    this.focusedServerId = srv.serverId();
                    this.lastAnchorTreeIndex = hitIdx;
                    if (this.listener != null) {
                        this.listener.onSelectServer(srv.serverId());
                    }
                }
                syncDraftWatermarksFromVolume();
                refreshPolicyTable();
                refreshInspectorCaches();
            }
            return true;
        }
        return true;
    }

    private boolean handleInspectorClick(double mx, double my, boolean shiftDown, boolean doubleClick) {
        int tab = this.inspector.getActiveTabIndex();
        if (tab == TAB_OVERVIEW) {
            for (int i = 0; i < OVERVIEW_BTN_COUNT; i++) {
                UiButton btn = this.overviewButtons[i];
                if (btn != null && btn.contains(mx, my)) {
                    handleOverviewAction(i);
                    return true;
                }
            }
        } else if (tab == TAB_TIERING) {
            for (int i = 0; i < WM_BTN_COUNT; i++) {
                UiButton btn = this.wmButtons[i];
                if (btn != null && btn.contains(mx, my)) {
                    handleWatermarkStep(i);
                    return true;
                }
            }
        } else if (tab == TAB_POLICIES) {
            for (int i = 0; i < POL_BTN_COUNT; i++) {
                UiButton btn = this.policyButtons[i];
                if (btn != null && btn.contains(mx, my)) {
                    handlePolicyAction(i);
                    return true;
                }
            }
            this.lastPolicyClickX = mx;
            if (this.policyTable.mouseClicked(mx, my, 0, shiftDown, doubleClick)) {
                return true;
            }
        }
        return true;
    }

    private void handleOverviewAction(int action) {
        long[] targetIds = resolveActionServerIds();
        switch (action) {
            case ACT_ROLE_HOT -> fireRoleAssign(targetIds, RoleAssignment.HOT_CACHE);
            case ACT_ROLE_WARM -> fireRoleAssign(targetIds, RoleAssignment.WARM_ACTIVE);
            case ACT_ROLE_COLD -> fireRoleAssign(targetIds, RoleAssignment.COLD_BULK);
            case ACT_ROLE_AUTO -> fireRoleAssign(targetIds, RoleAssignment.AUTO);
            case ACT_VOL_PREV -> cycleMoveTargetVolume(-1);
            case ACT_VOL_NEXT -> cycleMoveTargetVolume(1);
            case ACT_MOVE_VOL -> {
                if (this.listener != null && targetIds.length > 0 && this.volumeById.containsKey(this.moveTargetVolumeId)) {
                    this.listener.onBulkMoveToVolume(targetIds, this.moveTargetVolumeId);
                }
            }
            case ACT_BEACON -> {
                if (this.listener != null && this.focusedServerId >= 0L) {
                    this.listener.onToggleLocatorBeacon(this.focusedServerId);
                }
            }
            default -> {
            }
        }
    }

    private void fireRoleAssign(long[] ids, RoleAssignment role) {
        if (this.listener != null && ids.length > 0) {
            this.listener.onBulkAssignRole(ids, role);
        }
    }

    private void cycleMoveTargetVolume(int delta) {
        List<VolumeVm> vols = this.snapshot.volumes();
        if (vols.isEmpty()) {
            return;
        }
        int cur = 0;
        for (int i = 0; i < vols.size(); i++) {
            if (vols.get(i).volumeId() == this.moveTargetVolumeId) {
                cur = i;
                break;
            }
        }
        int next = Math.floorMod(cur + delta, vols.size());
        this.moveTargetVolumeId = vols.get(next).volumeId();
        this.ovMoveTargetName = vols.get(next).name();
    }

    private void handleWatermarkStep(int idx) {
        switch (idx) {
            case WM_T0_LOW_DEC -> this.draftT0Low = clampFloat(this.draftT0Low - WATERMARK_STEP, 0.05f, this.draftT0High - WATERMARK_STEP);
            case WM_T0_LOW_INC -> this.draftT0Low = clampFloat(this.draftT0Low + WATERMARK_STEP, 0.05f, this.draftT0High - WATERMARK_STEP);
            case WM_T0_HIGH_DEC -> this.draftT0High = clampFloat(this.draftT0High - WATERMARK_STEP, this.draftT0Low + WATERMARK_STEP, 1.00f);
            case WM_T0_HIGH_INC -> this.draftT0High = clampFloat(this.draftT0High + WATERMARK_STEP, this.draftT0Low + WATERMARK_STEP, 1.00f);
            case WM_T1_LOW_DEC -> this.draftT1Low = clampFloat(this.draftT1Low - WATERMARK_STEP, 0.05f, this.draftT1High - WATERMARK_STEP);
            case WM_T1_LOW_INC -> this.draftT1Low = clampFloat(this.draftT1Low + WATERMARK_STEP, 0.05f, this.draftT1High - WATERMARK_STEP);
            case WM_T1_HIGH_DEC -> this.draftT1High = clampFloat(this.draftT1High - WATERMARK_STEP, this.draftT1Low + WATERMARK_STEP, 1.00f);
            case WM_T1_HIGH_INC -> this.draftT1High = clampFloat(this.draftT1High + WATERMARK_STEP, this.draftT1Low + WATERMARK_STEP, 1.00f);
            case WM_HEAT_DEC -> this.draftPromotionHeat = clampInt(this.draftPromotionHeat - HEAT_STEP, 1, 65_535);
            case WM_HEAT_INC -> this.draftPromotionHeat = clampInt(this.draftPromotionHeat + HEAT_STEP, 1, 65_535);
            case WM_DECAY_DEC -> this.draftDecayTicks = clampInt(this.draftDecayTicks - DECAY_STEP_TICKS, 1, 72_000);
            case WM_DECAY_INC -> this.draftDecayTicks = clampInt(this.draftDecayTicks + DECAY_STEP_TICKS, 1, 72_000);
            default -> {
            }
        }
        refreshWatermarkStrings();
        if (this.listener != null && this.volumeById.containsKey(this.selectedVolumeId)) {
            this.listener.onUpdateWatermarks(
                    this.selectedVolumeId,
                    this.draftT0High,
                    this.draftT0Low,
                    this.draftT1High,
                    this.draftT1Low,
                    this.draftPromotionHeat,
                    this.draftDecayTicks
            );
        }
    }

    private void handlePolicyAction(int idx) {
        if (idx == POL_MODE_TOGGLE) {
            this.draftPolicyMode = this.draftPolicyMode.next();
            this.layoutDirty = true;
        } else if (idx == POL_ADD && this.policyInputBox != null) {
            String raw = this.policyInputBox.getValue().trim();
            if (!raw.isEmpty() && this.listener != null && this.volumeById.containsKey(this.selectedVolumeId)) {
                boolean isTag = raw.startsWith("#");
                this.listener.onAddPolicy(this.selectedVolumeId, raw, isTag, this.draftPolicyMode);
                this.policyInputBox.setValue("");
            }
        }
    }

    private void handlePolicyRowClick(long rowId) {
        int delBoundary = this.policyTable.getX() + this.policyTable.getWidth() - POLICY_DEL_COL_W;
        if (this.lastPolicyClickX >= delBoundary && this.listener != null) {
            PolicyEntryVm entry = this.policyByRowId.get(rowId);
            if (entry != null) {
                this.listener.onDeletePolicy(this.selectedVolumeId, entry.policyId(), entry.target(), entry.isTag());
            }
        }
    }

    public boolean mouseReleased(MouseButtonEvent event) {
        return mouseReleased();
    }

    public boolean mouseReleased() {
        boolean handled = false;
        if (this.draggingTreeScroll) {
            this.draggingTreeScroll = false;
            handled = true;
        }
        if (this.policyTable.mouseReleased()) {
            handled = true;
        }
        return handled;
    }

    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        return mouseDragged(event.y());
    }

    public boolean mouseDragged(double my) {
        if (this.draggingTreeScroll && this.totalTreeHeight > this.treeRect.h()) {
            int viewH = Math.max(1, this.treeRect.h());
            int maxScroll = Math.max(1, this.totalTreeHeight - viewH);
            int thumbH = Math.max(14, (int) Math.round((double) viewH * viewH / Math.max(1, this.totalTreeHeight)));
            int trackRange = Math.max(1, viewH - thumbH);
            int dy = (int) Math.round(my) - this.treeDragStartY;
            this.treeScrollOffset = clampInt(this.treeDragStartScroll + (int) Math.round((double) dy * maxScroll / trackRange), 0, maxScroll);
            return true;
        }
        return this.policyTable.mouseDragged(my);
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!this.visible || scrollY == 0.0) {
            return false;
        }
        if (this.inspector.isVisible() && this.inspector.getActiveTabIndex() == TAB_POLICIES) {
            if (this.policyTable.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
                return true;
            }
        }
        if (this.treeRect.contains(mouseX, mouseY) && this.totalTreeHeight > this.treeRect.h()) {
            this.treeScrollOffset += (scrollY > 0.0) ? -22 : 22;
            clampTreeScroll();
            return true;
        }
        return false;
    }

    public boolean keyPressed(KeyEvent event) {
        if (!this.visible) {
            return false;
        }
        if (this.searchBox != null && this.searchBox.isFocused()) {
            return this.searchBox.keyPressed(event);
        }
        if (this.policyInputBox != null && this.policyInputBox.isFocused()) {
            return this.policyInputBox.keyPressed(event);
        }
        return false;
    }

    public boolean charTyped(CharacterEvent event) {
        if (!this.visible) {
            return false;
        }
        if (this.searchBox != null && this.searchBox.isFocused()) {
            return this.searchBox.charTyped(event);
        }
        if (this.policyInputBox != null && this.policyInputBox.isFocused()) {
            return this.policyInputBox.charTyped(event);
        }
        return false;
    }

    private void onSearchTextChanged(String raw) {
        this.searchQuery = (raw != null) ? raw : "";
        this.searchQueryLower = this.searchQuery.trim().toLowerCase(Locale.ROOT);
        this.treeScrollOffset = 0;
        this.treeDirty = true;
        this.textClipDirty = true;
    }

    private void updateWidgetVisibility() {
        boolean showSearch = this.visible && !this.bounds.isEmpty();
        boolean showPolicy = this.visible && this.inspector.isVisible() && this.inspector.getActiveTabIndex() == TAB_POLICIES;
        if (this.searchBox != null) {
            this.searchBox.setVisible(showSearch);
            this.searchBox.active = showSearch;
        }
        if (this.policyInputBox != null) {
            this.policyInputBox.setVisible(showPolicy);
            this.policyInputBox.active = showPolicy;
            if (!showPolicy) {
                this.policyInputBox.setFocused(false);
            }
        }
    }

    private long[] resolveActionServerIds() {
        if (!this.selectedServerIds.isEmpty()) {
            long[] ids = new long[this.selectedServerIds.size()];
            int i = 0;
            for (Long id : this.selectedServerIds) {
                ids[i++] = id;
            }
            return ids;
        }
        if (this.focusedServerId >= 0L && this.serverById.containsKey(this.focusedServerId)) {
            return new long[]{this.focusedServerId};
        }
        return new long[0];
    }

    private void recomputeLayout(Font font) {
        int bx = this.bounds.x();
        int by = this.bounds.y();
        int bw = this.bounds.w();
        int bh = this.bounds.h();

        boolean singleRow = bw >= WIDE_TOOLBAR_BREAKPOINT;
        int tbH = Math.min(singleRow ? TOOLBAR_HEIGHT_SINGLE : TOOLBAR_HEIGHT_DOUBLE, bh);
        this.toolbarRect = new DesktopViewportLayout.Rect(bx, by, bw, tbH);

        int bodyY = by + tbH;
        int bodyH = Math.max(0, bh - tbH);

        int inspectorW;
        if (bw >= 560) {
            inspectorW = 204;
        } else if (bw >= 440) {
            inspectorW = 176;
        } else if (bw >= 340) {
            inspectorW = 152;
        } else {
            inspectorW = Math.max(0, bw / 2);
        }
        int treeW = Math.max(0, bw - inspectorW);
        this.treeRect = new DesktopViewportLayout.Rect(bx, bodyY, treeW, bodyH);
        this.inspector.setBounds(bx + treeW, bodyY, inspectorW, bodyH);
        List<String> targetTabs = (inspectorW < 188) ? INSPECTOR_TABS_COMPACT : INSPECTOR_TABS;
        if (this.currentInspectorTabs != targetTabs) {
            this.currentInspectorTabs = targetTabs;
            this.inspector.setTabs(targetTabs);
        }

        layoutToolbarControls(font, singleRow);
        layoutInspectorControls(font);
        updateWidgetVisibility();
        clampTreeScroll();
        this.layoutDirty = false;
        this.textClipDirty = true;
    }

    private void layoutToolbarControls(Font font, boolean singleRow) {
        int x = this.toolbarRect.x() + 4;
        int y = this.toolbarRect.y() + 4;
        int right = this.toolbarRect.right() - 4;

        String sortLabel = "SORT:" + this.sortKey.label();
        String newLabel = singleRow ? "+ NEW VOLUME" : "+VOL";
        String delLabel = singleRow ? "- DEL VOLUME" : "-VOL";

        if (singleRow) {
            int newW = font.width(newLabel) + 8;
            int delW = font.width(delLabel) + 8;
            int delX = right - delW;
            int newX = delX - 3 - newW;
            this.toolbarButtons[BTN_DEL_VOL] = new UiButton(delX, y, delW, CONTROL_H, delLabel, BeyondDesktopTokens.STATUS_ERROR, false);
            this.toolbarButtons[BTN_NEW_VOL] = new UiButton(newX, y, newW, CONTROL_H, newLabel, BeyondDesktopTokens.STATUS_ONLINE, false);

            int qsRight = newX - 5;
            QuickSelectFilter[] filters = QuickSelectFilter.values();
            int[] qsBtnIdx = {BTN_QS_ALL, BTN_QS_NONE, BTN_QS_NVME, BTN_QS_SSD, BTN_QS_HDD};
            for (int i = filters.length - 1; i >= 0; i--) {
                String lbl = filters[i].label();
                int fw = font.width(lbl) + 6;
                qsRight -= fw;
                this.toolbarButtons[qsBtnIdx[i]] = new UiButton(qsRight, y, fw, CONTROL_H, lbl, BeyondDesktopTokens.BORDER_ACTIVE, false);
                qsRight -= 2;
            }

            int dirW = 14;
            int dirX = qsRight - dirW - 2;
            int sortW = Math.min(72, font.width(sortLabel) + 8);
            int sortX = dirX - 2 - sortW;
            this.toolbarButtons[BTN_SORT_DIR] = new UiButton(dirX, y, dirW, CONTROL_H, "", BeyondDesktopTokens.BORDER_ACTIVE, false);
            this.toolbarButtons[BTN_SORT_KEY] = new UiButton(sortX, y, sortW, CONTROL_H, sortLabel, BeyondDesktopTokens.BORDER_ACTIVE, false);

            this.searchBoxX = x;
            this.searchBoxY = y;
            this.searchBoxW = Math.max(44, Math.min(130, sortX - 4 - x));
        } else {
            // Compact 2-row toolbar.
            int newW = font.width(newLabel) + 8;
            int delW = font.width(delLabel) + 8;
            int delX = right - delW;
            int newX = delX - 2 - newW;
            this.toolbarButtons[BTN_DEL_VOL] = new UiButton(delX, y, delW, CONTROL_H, delLabel, BeyondDesktopTokens.STATUS_ERROR, false);
            this.toolbarButtons[BTN_NEW_VOL] = new UiButton(newX, y, newW, CONTROL_H, newLabel, BeyondDesktopTokens.STATUS_ONLINE, false);

            this.searchBoxX = x;
            this.searchBoxY = y;
            this.searchBoxW = Math.max(40, newX - 4 - x);

            int r2Y = y + CONTROL_H + 3;
            int dirW = 13;
            int sortW = Math.min(68, font.width(sortLabel) + 6);
            this.toolbarButtons[BTN_SORT_KEY] = new UiButton(x, r2Y, sortW, CONTROL_H, sortLabel, BeyondDesktopTokens.BORDER_ACTIVE, false);
            this.toolbarButtons[BTN_SORT_DIR] = new UiButton(x + sortW + 2, r2Y, dirW, CONTROL_H, "", BeyondDesktopTokens.BORDER_ACTIVE, false);

            int qx = x + sortW + dirW + 6;
            QuickSelectFilter[] filters = QuickSelectFilter.values();
            int[] qsBtnIdx = {BTN_QS_ALL, BTN_QS_NONE, BTN_QS_NVME, BTN_QS_SSD, BTN_QS_HDD};
            for (int i = 0; i < filters.length; i++) {
                String lbl = filters[i].label();
                int fw = font.width(lbl) + 6;
                if (qx + fw > right) {
                    this.toolbarButtons[qsBtnIdx[i]] = new UiButton(0, 0, 0, 0, lbl, BeyondDesktopTokens.BORDER_ACTIVE, false);
                } else {
                    this.toolbarButtons[qsBtnIdx[i]] = new UiButton(qx, r2Y, fw, CONTROL_H, lbl, BeyondDesktopTokens.BORDER_ACTIVE, false);
                    qx += fw + 2;
                }
            }
        }

        if (this.searchBox != null) {
            this.searchBox.setX(this.searchBoxX);
            this.searchBox.setY(this.searchBoxY);
            this.searchBox.setWidth(this.searchBoxW);
            this.searchBox.setHeight(CONTROL_H);
        }
    }

    private void layoutInspectorControls(Font font) {
        DesktopViewportLayout.Rect body = this.inspector.bodyRect();
        int x = body.x();
        int y = body.y();
        int w = body.w();

        // Overview buttons.
        int ovRoleY = y + 40 + 5 + 10 + 11 + 28 + 11 + 10;
        int roleBtnW = Math.max(20, (w - 6) / 4);
        RoleAssignment[] roles = RoleAssignment.values();
        for (int i = 0; i < 4; i++) {
            int bx = x + i * (roleBtnW + 2);
            int bw = (i == 3) ? Math.max(20, x + w - bx) : roleBtnW;
            this.overviewButtons[i] = new UiButton(bx, ovRoleY, bw, CONTROL_H, roles[i].label(), roles[i].color(), false);
        }
        int volSelY = ovRoleY + 19 + 10;
        this.overviewButtons[ACT_VOL_PREV] = new UiButton(x, volSelY, 14, CONTROL_H, "<", BeyondDesktopTokens.BORDER_ACTIVE, false);
        this.overviewButtons[ACT_VOL_NEXT] = new UiButton(x + w - 14, volSelY, 14, CONTROL_H, ">", BeyondDesktopTokens.BORDER_ACTIVE, false);
        int moveY = volSelY + CONTROL_H + 4;
        this.overviewButtons[ACT_MOVE_VOL] = new UiButton(x, moveY, w, CONTROL_H, "MOVE TO VOLUME", BeyondDesktopTokens.STATUS_L3, false);
        int beaconY = moveY + CONTROL_H + 4;
        this.overviewButtons[ACT_BEACON] = new UiButton(
                x, beaconY, w, CONTROL_H, this.ovBeaconLabel,
                this.ovBeaconActive ? BeyondDesktopTokens.STATUS_WARN : BeyondDesktopTokens.BORDER_ACTIVE,
                this.ovBeaconActive
        );

        // Drive matrix 60-bay responsive geometry (10x6 or 6x10).
        int mTop = y + 26;
        int mAvailW = Math.max(20, w);
        int mAvailH = Math.max(20, body.bottom() - mTop);
        if (mAvailW >= mAvailH) {
            this.matrixCols = 10;
            this.matrixRows = 6;
        } else {
            this.matrixCols = 6;
            this.matrixRows = 10;
        }
        int gap = 2;
        this.matrixCellW = Math.max(6, (mAvailW - (this.matrixCols - 1) * gap) / this.matrixCols);
        this.matrixCellH = Math.max(8, (mAvailH - (this.matrixRows - 1) * gap) / this.matrixRows);
        int totalMW = this.matrixCols * this.matrixCellW + (this.matrixCols - 1) * gap;
        this.matrixStartX = x + Math.max(0, (mAvailW - totalMW) / 2);
        this.matrixStartY = mTop;

        // Watermark stepper buttons.
        int wy = y + 15;
        int stepW = 14;
        int incX = x + w - stepW;
        int decX = incX - 2 - stepW;

        // T0 header(9) + bar(11) = +20
        wy += 20;
        this.wmButtons[WM_T0_LOW_DEC] = new UiButton(decX, wy, stepW, 12, "-", BeyondDesktopTokens.STATUS_HIGH_SPEED, false);
        this.wmButtons[WM_T0_LOW_INC] = new UiButton(incX, wy, stepW, 12, "+", BeyondDesktopTokens.STATUS_HIGH_SPEED, false);
        wy += 14;
        this.wmButtons[WM_T0_HIGH_DEC] = new UiButton(decX, wy, stepW, 12, "-", BeyondDesktopTokens.STATUS_HIGH_SPEED, false);
        this.wmButtons[WM_T0_HIGH_INC] = new UiButton(incX, wy, stepW, 12, "+", BeyondDesktopTokens.STATUS_HIGH_SPEED, false);
        wy += 14 + 4;

        // T1 header(9) + bar(11) = +20
        wy += 20;
        this.wmButtons[WM_T1_LOW_DEC] = new UiButton(decX, wy, stepW, 12, "-", BeyondDesktopTokens.STATUS_L3, false);
        this.wmButtons[WM_T1_LOW_INC] = new UiButton(incX, wy, stepW, 12, "+", BeyondDesktopTokens.STATUS_L3, false);
        wy += 14;
        this.wmButtons[WM_T1_HIGH_DEC] = new UiButton(decX, wy, stepW, 12, "-", BeyondDesktopTokens.STATUS_L3, false);
        this.wmButtons[WM_T1_HIGH_INC] = new UiButton(incX, wy, stepW, 12, "+", BeyondDesktopTokens.STATUS_L3, false);
        wy += 14 + 4;

        this.wmButtons[WM_HEAT_DEC] = new UiButton(decX, wy, stepW, 12, "-", BeyondDesktopTokens.BORDER_ACTIVE, false);
        this.wmButtons[WM_HEAT_INC] = new UiButton(incX, wy, stepW, 12, "+", BeyondDesktopTokens.BORDER_ACTIVE, false);
        wy += 16;
        this.wmButtons[WM_DECAY_DEC] = new UiButton(decX, wy, stepW, 12, "-", BeyondDesktopTokens.BORDER_ACTIVE, false);
        this.wmButtons[WM_DECAY_INC] = new UiButton(incX, wy, stepW, 12, "+", BeyondDesktopTokens.BORDER_ACTIVE, false);

        // Policies controls + EnterpriseDataTable.
        int addW = 28;
        String modeLabel = this.draftPolicyMode.label();
        int modeW = Math.max(38, font.width(modeLabel) + 8);
        int row1H = CONTROL_H;
        if (this.policyInputBox != null) {
            this.policyInputBox.setX(x);
            this.policyInputBox.setY(y);
            this.policyInputBox.setWidth(Math.max(40, w));
            this.policyInputBox.setHeight(row1H);
        }
        int row2Y = y + row1H + 3;
        this.policyButtons[POL_MODE_TOGGLE] = new UiButton(x, row2Y, modeW, CONTROL_H, modeLabel, this.draftPolicyMode.color(), true);
        this.policyButtons[POL_ADD] = new UiButton(x + w - addW, row2Y, addW, CONTROL_H, "ADD", BeyondDesktopTokens.STATUS_ONLINE, false);

        int tableY = row2Y + CONTROL_H + 4;
        int tableH = Math.max(24, body.bottom() - tableY);
        this.policyTable.setBounds(x, tableY, w, tableH);
    }

    private void rebuildTreeRows() {
        this.treeRows.clear();
        List<VolumeVm> volumes = this.snapshot.volumes();
        Map<Integer, List<ServerVm>> serversByVol = new HashMap<>();
        for (ServerVm srv : this.snapshot.servers()) {
            if (!matchesSearch(srv)) {
                continue;
            }
            serversByVol.computeIfAbsent(srv.volumeId(), ignored -> new ArrayList<>()).add(srv);
        }

        Comparator<ServerVm> cmp = buildServerComparator();
        int totalH = 0;

        for (int vIdx = 0; vIdx < volumes.size(); vIdx++) {
            VolumeVm vol = volumes.get(vIdx);
            List<ServerVm> volServers = serversByVol.getOrDefault(vol.volumeId(), Collections.emptyList());
            if (!this.searchQueryLower.isEmpty() && volServers.isEmpty()
                    && !vol.name().toLowerCase(Locale.ROOT).contains(this.searchQueryLower)) {
                continue;
            }
            boolean hasMoreVol = (vIdx < volumes.size() - 1);
            boolean volExpanded = !this.collapsedVolumes.contains(vol.volumeId());
            String hitBadge = String.format(Locale.ROOT, "HIT %.1f%%", vol.hitRatePct());
            int hitColor = vol.hitRatePct() >= 80.0f
                    ? BeyondDesktopTokens.STATUS_ONLINE
                    : (vol.hitRatePct() >= 50.0f ? BeyondDesktopTokens.STATUS_WARN : BeyondDesktopTokens.STATUS_ERROR);
            String volUsage = formatUsagePair(vol.usedItems(), vol.maxItems());
            this.treeRows.add(new TreeRow(
                    TreeRowKind.VOLUME,
                    VOL_ROW_HEIGHT,
                    vol.volumeId(),
                    null,
                    null,
                    volExpanded,
                    hasMoreVol,
                    false,
                    false,
                    vol.fillRatio(),
                    BeyondDesktopTokens.BORDER_ACTIVE,
                    vol.name(),
                    "",
                    hitBadge,
                    hitColor,
                    volUsage,
                    ""
            ));
            totalH += VOL_ROW_HEIGHT;

            if (!volExpanded) {
                continue;
            }

            TierRole[] tiers = TierRole.values();
            for (int tIdx = 0; tIdx < tiers.length; tIdx++) {
                TierRole tier = tiers[tIdx];
                boolean lastTier = (tIdx == tiers.length - 1);
                List<ServerVm> tierServers = new ArrayList<>();
                long tierUsed = 0L;
                long tierMax = 0L;
                for (ServerVm srv : volServers) {
                    if (srv.tierRole() == tier) {
                        tierServers.add(srv);
                        tierUsed += srv.usedItems();
                        tierMax += srv.maxItems();
                    }
                }
                tierServers.sort(cmp);
                long tierKey = tierCollapseKey(vol.volumeId(), tier);
                boolean tierExpanded = !this.collapsedTiers.contains(tierKey);
                String tierSummary = tierServers.size() + " | " + formatUsagePair(tierUsed, tierMax);
                double tierRatio = (tierMax > 0L) ? Math.min(1.0, (double) tierUsed / tierMax) : 0.0;

                this.treeRows.add(new TreeRow(
                        TreeRowKind.TIER,
                        TIER_ROW_HEIGHT,
                        vol.volumeId(),
                        tier,
                        null,
                        tierExpanded,
                        hasMoreVol,
                        lastTier,
                        false,
                        tierRatio,
                        tier.color(),
                        tier.treeLabel(),
                        "",
                        "",
                        tier.color(),
                        tierSummary,
                        ""
                ));
                totalH += TIER_ROW_HEIGHT;

                if (!tierExpanded) {
                    continue;
                }

                for (int sIdx = 0; sIdx < tierServers.size(); sIdx++) {
                    ServerVm srv = tierServers.get(sIdx);
                    boolean lastSrv = (sIdx == tierServers.size() - 1);
                    String meta = "[" + srv.formFactorU() + "U | " + srv.ipAddress() + " | V" + srv.vlanId() + "]";
                    this.treeRows.add(new TreeRow(
                            TreeRowKind.SERVER,
                            SERVER_ROW_HEIGHT,
                            vol.volumeId(),
                            tier,
                            srv,
                            false,
                            hasMoreVol,
                            lastTier,
                            lastSrv,
                            srv.fillRatio(),
                            srv.primaryMedia().color(),
                            srv.displayName(),
                            meta,
                            srv.reachability().label(),
                            srv.reachability().color(),
                            formatUsagePair(srv.usedItems(), srv.maxItems()),
                            srv.mediaBadge()
                    ));
                    totalH += SERVER_ROW_HEIGHT;
                }
            }
        }

        this.totalTreeHeight = totalH;
        clampTreeScroll();
        this.treeDirty = false;
        this.textClipDirty = true;
    }

    private void rebuildTreeTextCache(Font font) {
        this.cachedClipFont = font;
        int w = this.treeRect.w();
        for (TreeRow row : this.treeRows) {
            if (row.cachedWidth == w) {
                continue;
            }
            row.cachedWidth = w;
            if (row.kind == TreeRowKind.VOLUME) {
                int maxP = Math.max(24, w - 120);
                row.clippedPrimary = clipToWidth(font, row.primaryText, maxP);
                row.clippedSecondary = "";
            } else if (row.kind == TreeRowKind.TIER) {
                int maxP = Math.max(24, w - 110);
                row.clippedPrimary = clipToWidth(font, row.primaryText, maxP);
                row.clippedSecondary = "";
            } else {
                int badgeReserve = font.width(row.rightBadge) + 18;
                int maxP = Math.max(24, w - 48 - badgeReserve);
                row.clippedPrimary = clipToWidth(font, row.primaryText, maxP);
                int maxS = Math.max(24, Math.min(130, w - 124));
                row.clippedSecondary = clipToWidth(font, row.secondaryText, maxS);
            }
        }
        this.textClipDirty = false;
    }

    private void refreshInspectorCaches() {
        VolumeVm selectedVol = this.volumeById.get(this.selectedVolumeId);
        VolumeVm moveVol = this.volumeById.get(this.moveTargetVolumeId);
        this.ovMoveTargetName = (moveVol != null) ? moveVol.name() : "None";

        // Overview / Bulk.
        if (this.selectedServerIds.size() >= 2) {
            this.ovBulkMode = true;
            this.ovHasServer = true;
            long used = 0L;
            long max = 0L;
            long bw = 0L;
            int hu = 0;
            int nvme = 0;
            int ssd = 0;
            int hdd = 0;
            for (Long id : this.selectedServerIds) {
                ServerVm srv = this.serverById.get(id);
                if (srv == null) {
                    continue;
                }
                used += srv.usedItems();
                max += srv.maxItems();
                bw += srv.bwPerTick();
                hu += srv.heatHu();
                switch (srv.primaryMedia()) {
                    case NVME -> nvme++;
                    case SATA_SSD, SAS_SSD -> ssd++;
                    case HDD -> hdd++;
                    default -> {
                    }
                }
            }
            this.ovTitle = "SELECTED: " + this.selectedServerIds.size() + " SERVERS";
            this.ovBadge = "BULK";
            this.ovBadgeColor = BeyondDesktopTokens.STATUS_L3;
            this.ovMetaLine1 = "Bulk role & volume assignment";
            this.ovMetaLine2 = "Target volume: " + this.ovMoveTargetName;
            this.ovUsageText = formatUsagePair(used, max);
            this.ovFillRatio = (max > 0L) ? Math.min(1.0, (double) used / max) : 0.0;
            this.ovBwText = UiNumberFormatter.formatCompact(bw) + "/t";
            this.ovHuText = hu + " HU";
            this.ovBreakdownText = "MEDIA: " + nvme + " NVMe | " + ssd + " SSD | " + hdd + " HDD";
        } else {
            this.ovBulkMode = false;
            ServerVm srv = resolveFocusedOrSingleSelectedServer();
            if (srv != null) {
                this.ovHasServer = true;
                this.ovTitle = srv.displayName();
                this.ovBadge = srv.reachability().label();
                this.ovBadgeColor = srv.reachability().color();
                this.ovMetaLine1 = srv.formFactorU() + "U | " + srv.ipAddress() + " | VLAN " + srv.vlanId();
                this.ovMetaLine2 = "ID " + srv.shortId() + " | R" + srv.rackIndex() + "-U" + srv.baseU() + " | " + srv.tierRole().shortLabel();
                this.ovUsageText = formatUsagePair(srv.usedItems(), srv.maxItems());
                this.ovFillRatio = srv.fillRatio();
                this.ovBwText = UiNumberFormatter.formatCompact(srv.bwPerTick()) + "/t";
                this.ovHuText = srv.heatHu() + " HU";
                this.ovBreakdownText = "MEDIA: " + srv.mediaBadge() + (srv.rolePinnedAuto() ? " | AUTO" : " | PINNED");
                this.ovBeaconActive = srv.beaconActive();
                this.ovBeaconLabel = srv.beaconActive() ? "LOCATOR BEACON: ON" : "LOCATOR BEACON: OFF";
            } else {
                this.ovHasServer = false;
                this.ovTitle = (selectedVol != null) ? selectedVol.name() : "NO SELECTION";
                this.ovBadge = (selectedVol != null) ? "VOL" : "";
                this.ovBadgeColor = BeyondDesktopTokens.BORDER_ACTIVE;
                this.ovMetaLine1 = "Select a server or check boxes";
                this.ovMetaLine2 = "Right-click server for beacon";
                long used = (selectedVol != null) ? selectedVol.usedItems() : 0L;
                long max = (selectedVol != null) ? selectedVol.maxItems() : 0L;
                this.ovUsageText = formatUsagePair(used, max);
                this.ovFillRatio = (selectedVol != null) ? selectedVol.fillRatio() : 0.0;
                this.ovBwText = "0/t";
                this.ovHuText = "0 HU";
                this.ovBreakdownText = "";
                this.ovBeaconActive = false;
                this.ovBeaconLabel = "LOCATOR BEACON: OFF";
            }
        }

        // Drive Matrix cache (60 bays).
        ServerVm matrixServer = resolveFocusedOrSingleSelectedServer();
        for (int i = 0; i < MAX_DRIVE_BAYS; i++) {
            CachedBay bay = this.cachedBays[i];
            bay.occupied = false;
            bay.mediaType = DriveMediaType.EMPTY;
            bay.fillRatio = 0.0;
            bay.tipSlot = "";
            bay.tipMedia = "";
            bay.tipUsage = "";
            bay.tipPerf = "";
        }
        if (matrixServer != null) {
            this.driveHeaderText = matrixServer.displayName();
            List<DriveBayVm> bays = matrixServer.driveBays();
            int occupiedCount = 0;
            for (int i = 0; i < bays.size() && i < MAX_DRIVE_BAYS; i++) {
                DriveBayVm vm = bays.get(i);
                int slot = (vm.slotIndex() >= 0 && vm.slotIndex() < MAX_DRIVE_BAYS) ? vm.slotIndex() : i;
                CachedBay cb = this.cachedBays[slot];
                if (vm.mediaType() != DriveMediaType.EMPTY) {
                    cb.occupied = true;
                    cb.mediaType = vm.mediaType();
                    cb.fillRatio = (vm.maxItems() > 0L) ? Math.max(0.0, Math.min(1.0, (double) vm.usedItems() / vm.maxItems())) : 0.0;
                    cb.tipSlot = "SLOT #" + (slot + 1);
                    cb.tipMedia = vm.mediaLabel().isEmpty() ? vm.mediaType().label() : vm.mediaLabel();
                    cb.tipUsage = formatUsagePair(vm.usedItems(), vm.maxItems());
                    cb.tipPerf = UiNumberFormatter.formatCompact(vm.bwPerTick()) + "/t | " + vm.heatHu() + " HU";
                    occupiedCount++;
                }
            }
            this.driveCountBadge = occupiedCount + "/" + MAX_DRIVE_BAYS;
        } else {
            this.driveHeaderText = "SELECT SERVER";
            this.driveCountBadge = "0/" + MAX_DRIVE_BAYS;
        }

        // Watermarks & live telemetry strings.
        if (selectedVol != null) {
            this.wmVolName = selectedVol.name();
            this.wmHitRateText = String.format(Locale.ROOT, "%.1f%%", selectedVol.hitRatePct());
            this.wmDestageText = String.format(Locale.ROOT, "%.1f/s", selectedVol.destagingPerSec());
            this.wmPromoteText = String.format(Locale.ROOT, "%.1f/s", selectedVol.promotionsPerSec());
            this.wmBypassText = String.format(Locale.ROOT, "%.1f/s", selectedVol.bypassPerSec());
            String hyst = (selectedVol.hysteresisState() != null && !selectedVol.hysteresisState().isEmpty())
                    ? selectedVol.hysteresisState()
                    : "IDLE";
            this.wmHysteresisText = hyst;
            String upper = hyst.toUpperCase(Locale.ROOT);
            if (upper.contains("CRIT") || upper.contains("FULL") || upper.contains("ERR")) {
                this.wmHysteresisColor = BeyondDesktopTokens.STATUS_ERROR;
            } else if (upper.contains("DESTAG") || upper.contains("WARN") || upper.contains("HIGH")) {
                this.wmHysteresisColor = BeyondDesktopTokens.STATUS_WARN;
            } else {
                this.wmHysteresisColor = BeyondDesktopTokens.STATUS_ONLINE;
            }
        } else {
            this.wmVolName = "No Volume";
            this.wmHitRateText = "0.0%";
            this.wmDestageText = "0.0/s";
            this.wmPromoteText = "0.0/s";
            this.wmBypassText = "0.0/s";
            this.wmHysteresisText = "IDLE";
            this.wmHysteresisColor = BeyondDesktopTokens.TEXT_MUTED;
        }
        refreshWatermarkStrings();
        this.layoutDirty = true;
    }

    private void syncDraftWatermarksFromVolume() {
        VolumeVm vol = this.volumeById.get(this.selectedVolumeId);
        if (vol == null) {
            return;
        }
        this.draftT0High = vol.t0HighWatermark();
        this.draftT0Low = vol.t0LowWatermark();
        this.draftT1High = vol.t1HighWatermark();
        this.draftT1Low = vol.t1LowWatermark();
        this.draftPromotionHeat = vol.promotionHeatThreshold();
        this.draftDecayTicks = vol.decayIntervalTicks();
        refreshWatermarkStrings();
    }

    private void refreshWatermarkStrings() {
        this.wmT0HighText = Math.round(this.draftT0High * 100.0f) + "%";
        this.wmT0LowText = Math.round(this.draftT0Low * 100.0f) + "%";
        this.wmT1HighText = Math.round(this.draftT1High * 100.0f) + "%";
        this.wmT1LowText = Math.round(this.draftT1Low * 100.0f) + "%";
        this.wmHeatText = Integer.toString(this.draftPromotionHeat);
        this.wmDecayText = this.draftDecayTicks + "t (" + String.format(Locale.ROOT, "%.1fs", this.draftDecayTicks / 20.0) + ")";
    }

    private void refreshPolicyTable() {
        this.policyByRowId.clear();
        VolumeVm vol = this.volumeById.get(this.selectedVolumeId);
        if (vol == null || vol.policies().isEmpty()) {
            this.policyTable.setRows(Collections.emptyList());
            return;
        }
        List<EnterpriseDataTable.TableRow> rows = new ArrayList<>(vol.policies().size());
        for (int i = 0; i < vol.policies().size(); i++) {
            PolicyEntryVm p = vol.policies().get(i);
            long rowId = (p.policyId() != 0L) ? p.policyId() : (i + 1L);
            this.policyByRowId.put(rowId, p);
            EnterpriseDataTable.TableCell[] cells = {
                    EnterpriseDataTable.TableCell.text(p.target(), BeyondDesktopTokens.TEXT_PRIMARY),
                    EnterpriseDataTable.TableCell.text(p.isTag() ? "TAG" : "ITEM", BeyondDesktopTokens.TEXT_SECONDARY),
                    EnterpriseDataTable.TableCell.badge(p.mode().label(), p.mode().color()),
                    EnterpriseDataTable.TableCell.badge("X", BeyondDesktopTokens.STATUS_ERROR)
            };
            rows.add(new EnterpriseDataTable.TableRow(rowId, cells));
        }
        this.policyTable.setRows(rows);
    }

    private @Nullable ServerVm resolveFocusedOrSingleSelectedServer() {
        if (this.focusedServerId >= 0L) {
            ServerVm focused = this.serverById.get(this.focusedServerId);
            if (focused != null) {
                return focused;
            }
        }
        if (this.selectedServerIds.size() == 1) {
            long id = this.selectedServerIds.iterator().next();
            return this.serverById.get(id);
        }
        return null;
    }

    private boolean matchesSearch(ServerVm srv) {
        if (this.searchQueryLower.isEmpty()) {
            return true;
        }
        return srv.displayName().toLowerCase(Locale.ROOT).contains(this.searchQueryLower)
                || srv.shortId().toLowerCase(Locale.ROOT).contains(this.searchQueryLower)
                || srv.mediaBadge().toLowerCase(Locale.ROOT).contains(this.searchQueryLower)
                || srv.ipAddress().toLowerCase(Locale.ROOT).contains(this.searchQueryLower);
    }

    private Comparator<ServerVm> buildServerComparator() {
        Comparator<ServerVm> base = switch (this.sortKey) {
            case NAME -> Comparator.comparing(ServerVm::displayName, String.CASE_INSENSITIVE_ORDER);
            case MEDIA -> Comparator.comparing(srv -> srv.primaryMedia().ordinal());
            case TIER -> Comparator.comparingInt(srv -> srv.tierRole().ordinal());
            case FILL -> Comparator.comparingDouble(ServerVm::fillRatio);
            case VLAN -> Comparator.comparingInt(ServerVm::vlanId);
            case RACK -> Comparator.comparingInt(ServerVm::rackIndex).thenComparingInt(ServerVm::baseU);
        };
        Comparator<ServerVm> tied = base.thenComparingLong(ServerVm::serverId);
        return this.sortAsc ? tied : tied.reversed();
    }

    private void clampTreeScroll() {
        int maxScroll = Math.max(0, this.totalTreeHeight - this.treeRect.h());
        if (this.treeScrollOffset < 0) {
            this.treeScrollOffset = 0;
        } else if (this.treeScrollOffset > maxScroll) {
            this.treeScrollOffset = maxScroll;
        }
    }

    private static long tierCollapseKey(int volumeId, TierRole role) {
        return (((long) volumeId) << 8) | (role.ordinal() & 0xFFL);
    }

    private static String formatUsagePair(long used, long max) {
        return UiNumberFormatter.formatCompact(used) + "/" + UiNumberFormatter.formatCompact(max);
    }

    private static int fillColorForRatio(double ratio) {
        if (ratio >= 0.90) {
            return BeyondDesktopTokens.STATUS_ERROR;
        }
        if (ratio >= 0.75) {
            return BeyondDesktopTokens.STATUS_WARN;
        }
        return BeyondDesktopTokens.STATUS_ONLINE;
    }

    private static String clipToWidth(Font font, String text, int maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0) {
            return "";
        }
        return (font.width(text) <= maxWidth) ? text : font.plainSubstrByWidth(text, maxWidth);
    }

    private static int clampInt(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static float clampFloat(float v, float min, float max) {
        if (Float.isNaN(v)) {
            return min;
        }
        return Math.max(min, Math.min(max, v));
    }
}
