package de.mts.beyondstorage.neoforge.client.screen.desktop;

import de.mts.beyondstorage.neoforge.client.ui.desktop.BeyondDesktopTokens;
import de.mts.beyondstorage.neoforge.client.ui.desktop.DesktopViewportLayout;
import de.mts.beyondstorage.neoforge.client.ui.desktop.EnterpriseDataTable;
import de.mts.beyondstorage.neoforge.client.ui.desktop.PropertyInspectorDrawer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * BeyondOS Wireless &amp; Access Point Manager desktop application view.
 *
 * <p>Designed to be rendered inside {@link de.mts.beyondstorage.neoforge.client.ui.desktop.AppWindowFrame}'s
 * content region using {@link BeyondDesktopTokens}, {@link EnterpriseDataTable}, and
 * {@link PropertyInspectorDrawer}. Exposes self-contained view-model DTOs and a pluggable
 * {@link Listener} callback interface so network payloads can bind cleanly without tight coupling.
 *
 * <p>Adheres strictly to enterprise zero-texture rendering (zero Vanilla GUI sprites, zero emojis)
 * and pre-caches all displayed/truncated strings outside {@code render(...)}.
 */
public final class WirelessDesktopAppView {
    public static final int SUBTAB_BAR_HEIGHT = 18;
    public static final int BANNER_HEIGHT = 22;
    public static final int SCAN_TOOLBAR_HEIGHT = 18;
    public static final int TABLE_HEADER_HEIGHT = 16;
    public static final int ROW_HEIGHT = 16;
    public static final int SSID_ROW_HEIGHT = 15;
    public static final int SCROLLBAR_WIDTH = 5;
    public static final int SIDE_BY_SIDE_BREAKPOINT = 580;

    public static final int MAX_SSID_NAME_LEN = 24;
    public static final int MAX_PASSCODE_LEN = 32;

    private static final int KEY_ENTER = 257;
    private static final int KEY_KP_ENTER = 335;
    private static final int KEY_TAB = 258;

    private static final long[] BW_CAP_PRESETS = {
            0L, 100L, 500L, 1000L, 2500L, 5000L, 10000L, 25000L
    };

    private static final String[] BW_CAP_LABELS = {
            "UNL", "100M", "500M", "1G", "2.5G", "5G", "10G", "25G"
    };

    private static final List<EnterpriseDataTable.TableColumn> AP_COLUMNS = List.of(
            new EnterpriseDataTable.TableColumn("name", "AP NAME", 3, 52, EnterpriseDataTable.Alignment.LEFT, true),
            new EnterpriseDataTable.TableColumn("model", "MODEL", 2, 46, EnterpriseDataTable.Alignment.LEFT, true),
            new EnterpriseDataTable.TableColumn("ip", "IP", 2, 54, EnterpriseDataTable.Alignment.LEFT, true),
            new EnterpriseDataTable.TableColumn("uplink", "UPLINK", 2, 40, EnterpriseDataTable.Alignment.CENTER, true),
            new EnterpriseDataTable.TableColumn("poe", "POE", 1, 34, EnterpriseDataTable.Alignment.RIGHT, true),
            new EnterpriseDataTable.TableColumn("range", "RANGE", 1, 34, EnterpriseDataTable.Alignment.RIGHT, true),
            new EnterpriseDataTable.TableColumn("clients", "CLIENTS", 1, 36, EnterpriseDataTable.Alignment.RIGHT, true),
            new EnterpriseDataTable.TableColumn("status", "STATUS", 2, 44, EnterpriseDataTable.Alignment.CENTER, true)
    );

    public enum SubTab {
        ACCESS_POINTS("ACCESS POINTS & SSIDS", "APS & SSIDS"),
        NEARBY_WIFI("NEARBY WI-FI & CLIENTS", "WI-FI & CLIENTS");

        private final String label;
        private final String compactLabel;

        SubTab(String label, String compactLabel) {
            this.label = label;
            this.compactLabel = compactLabel;
        }

        public String label() {
            return this.label;
        }

        public String compactLabel() {
            return this.compactLabel;
        }
    }

    /**
     * Immutable Access Point entry displayed in the AP table and right-hand inspector.
     */
    public record AccessPointEntry(
            long apDeviceNodeId,
            String apName,
            String modelId,
            String modelLabel,
            String ipAddress,
            String uplinkLabel,
            long poeDrawFePerTick,
            boolean poePowered,
            int rangeBlocks,
            int clientCount,
            int maxSsids,
            long maxMbps,
            boolean supportsDimRelay,
            boolean dimRelayEnabled,
            boolean online,
            String statusLabel,
            List<SsidEntry> ssids
    ) {
        public AccessPointEntry {
            apName = safeTrim(apName, "AP-" + apDeviceNodeId);
            modelId = safeTrim(modelId, "ap_wifi6_1g");
            modelLabel = safeTrim(modelLabel, defaultModelLabel(modelId));
            ipAddress = safeTrim(ipAddress, "--");
            uplinkLabel = safeTrim(uplinkLabel, "--");
            poeDrawFePerTick = Math.max(0L, poeDrawFePerTick);
            rangeBlocks = Math.max(0, rangeBlocks);
            clientCount = Math.max(0, clientCount);
            maxSsids = Math.max(1, maxSsids);
            maxMbps = Math.max(0L, maxMbps);
            statusLabel = safeTrim(statusLabel, online ? (poePowered ? "ONLINE" : "NO POE") : "OFFLINE");
            ssids = (ssids != null && !ssids.isEmpty()) ? List.copyOf(ssids) : Collections.emptyList();
        }
    }

    /**
     * Immutable SSID configuration row hosted on an Access Point.
     */
    public record SsidEntry(
            int ssidId,
            long apDeviceNodeId,
            String ssidName,
            int vlanId,
            long maxBandwidthMbps,
            String passcodeOptional,
            boolean enabled
    ) {
        public SsidEntry {
            ssidName = safeTrim(ssidName, "");
            vlanId = clampInt(vlanId, 1, 4094);
            maxBandwidthMbps = Math.max(0L, maxBandwidthMbps);
            passcodeOptional = (passcodeOptional == null) ? "" : passcodeOptional;
        }
    }

    /**
     * Immutable scan entry in the Nearby Wi-Fi scanner table.
     */
    public record NearbyWifiEntry(
            long entryId,
            long apDeviceNodeId,
            int ssidId,
            String ssidName,
            String apName,
            int vlanId,
            String subnetCidr,
            int rssiDbm,
            int signalBars,
            boolean requiresPasscode,
            boolean connected,
            boolean interDimensional
    ) {
        public NearbyWifiEntry {
            ssidName = safeTrim(ssidName, "UNKNOWN");
            apName = safeTrim(apName, "--");
            vlanId = clampInt(vlanId, 1, 4094);
            subnetCidr = safeTrim(subnetCidr, "--");
            signalBars = clampInt(signalBars, 0, 4);
        }
    }

    /**
     * Immutable active wireless client session row.
     */
    public record WirelessClientEntry(
            long clientSessionId,
            String clientName,
            long apDeviceNodeId,
            String apName,
            int ssidId,
            String ssidName,
            int vlanId,
            String ipAddress,
            int rssiDbm,
            int signalBars,
            String dimensionLabel,
            boolean interDimensional
    ) {
        public WirelessClientEntry {
            clientName = safeTrim(clientName, "CLIENT");
            apName = safeTrim(apName, "--");
            ssidName = safeTrim(ssidName, "--");
            vlanId = clampInt(vlanId, 0, 4094);
            ipAddress = safeTrim(ipAddress, "--");
            signalBars = clampInt(signalBars, 0, 4);
            dimensionLabel = safeTrim(dimensionLabel, "OVERWORLD");
        }
    }

    /**
     * Current association banner state for the {@code wireless_network_terminal}.
     */
    public record ActiveConnectionBanner(
            boolean connected,
            String deviceName,
            String ssidName,
            String ipAddress,
            int vlanId,
            String gateway,
            int rssiDbm,
            int signalBars,
            String apName
    ) {
        public ActiveConnectionBanner {
            deviceName = safeTrim(deviceName, "wireless_network_terminal");
            ssidName = safeTrim(ssidName, "");
            ipAddress = safeTrim(ipAddress, "--");
            vlanId = clampInt(vlanId, 0, 4094);
            gateway = safeTrim(gateway, "--");
            signalBars = clampInt(signalBars, 0, 4);
            apName = safeTrim(apName, "--");
        }

        public static ActiveConnectionBanner disconnected() {
            return new ActiveConnectionBanner(false, "wireless_network_terminal", "", "--", 0, "--", -100, 0, "--");
        }
    }

    /**
     * Complete self-contained snapshot consumed by {@link WirelessDesktopAppView}.
     */
    public record WirelessViewModel(
            List<AccessPointEntry> accessPoints,
            List<NearbyWifiEntry> nearbyNetworks,
            List<WirelessClientEntry> activeClients,
            ActiveConnectionBanner activeConnection,
            List<Integer> availableVlans,
            String statusMessage,
            int statusMessageColor
    ) {
        public WirelessViewModel {
            accessPoints = (accessPoints != null && !accessPoints.isEmpty()) ? List.copyOf(accessPoints) : Collections.emptyList();
            nearbyNetworks = (nearbyNetworks != null && !nearbyNetworks.isEmpty()) ? List.copyOf(nearbyNetworks) : Collections.emptyList();
            activeClients = (activeClients != null && !activeClients.isEmpty()) ? List.copyOf(activeClients) : Collections.emptyList();
            activeConnection = (activeConnection != null) ? activeConnection : ActiveConnectionBanner.disconnected();
            availableVlans = (availableVlans != null && !availableVlans.isEmpty()) ? List.copyOf(availableVlans) : Collections.emptyList();
            statusMessage = (statusMessage != null) ? statusMessage : "";
            statusMessageColor = (statusMessageColor != 0) ? statusMessageColor : BeyondDesktopTokens.TEXT_SECONDARY;
        }

        public static WirelessViewModel empty() {
            return new WirelessViewModel(
                    Collections.emptyList(),
                    Collections.emptyList(),
                    Collections.emptyList(),
                    ActiveConnectionBanner.disconnected(),
                    Collections.emptyList(),
                    "",
                    BeyondDesktopTokens.TEXT_SECONDARY
            );
        }
    }

    /**
     * Pluggable callback interface for network payload integration.
     */
    public interface Listener {
        default void onSelectAccessPoint(long apDeviceNodeId) {
        }

        default void onToggleDimRelay(long apDeviceNodeId, boolean enabled) {
        }

        default void onSaveSsid(long apDeviceNodeId, SsidEntry ssid) {
        }

        default void onDeleteSsid(long apDeviceNodeId, int ssidId) {
        }

        default void onToggleSsidEnabled(long apDeviceNodeId, int ssidId, boolean enabled) {
        }

        default void onScanNearbyWifi() {
        }

        default void onConnectWifi(long apDeviceNodeId, int ssidId, String ssidName, String passcode) {
        }

        default void onDisconnectTerminal() {
        }

        default void onDisconnectClient(long clientSessionId, long apDeviceNodeId) {
        }
    }

    private static final class CachedSsidRow {
        final SsidEntry entry;
        String displayName = "";
        final String vlanText;
        final String capText;
        final String passText;
        final boolean hasPass;
        final String onText;

        CachedSsidRow(SsidEntry entry) {
            this.entry = entry;
            this.vlanText = "V" + entry.vlanId();
            this.capText = formatBandwidthCap(entry.maxBandwidthMbps());
            this.hasPass = !entry.passcodeOptional().isEmpty();
            this.passText = this.hasPass ? "PSK" : "OPEN";
            this.onText = entry.enabled() ? "ON" : "OFF";
        }
    }

    private static final class CachedNearbyRow {
        final NearbyWifiEntry entry;
        String displaySsid = "";
        String displayAp = "";
        String displaySubnet = "";
        final String vlanSubnetRaw;
        final String rssiText;
        final String passText;
        final String actionText;
        final int rssiColor;

        CachedNearbyRow(NearbyWifiEntry entry) {
            this.entry = entry;
            this.vlanSubnetRaw = "V" + entry.vlanId() + " " + entry.subnetCidr();
            this.rssiText = entry.rssiDbm() + "dBm";
            this.passText = entry.requiresPasscode() ? "PSK" : "OPEN";
            this.actionText = entry.connected() ? "ACTIVE" : "CONNECT";
            this.rssiColor = signalColor(entry.signalBars());
        }
    }

    private static final class CachedClientRow {
        final WirelessClientEntry entry;
        String displayClient = "";
        String displaySsid = "";
        String displayIp = "";
        String displayDim = "";
        final String vlanText;
        final String rssiText;
        final int rssiColor;

        CachedClientRow(WirelessClientEntry entry) {
            this.entry = entry;
            this.vlanText = "V" + entry.vlanId();
            this.rssiText = entry.rssiDbm() + "dBm";
            this.rssiColor = signalColor(entry.signalBars());
        }
    }

    private static final int NEARBY_SORT_SSID = 0;
    private static final int NEARBY_SORT_AP = 1;
    private static final int NEARBY_SORT_VLAN = 2;
    private static final int NEARBY_SORT_SIGNAL = 3;

    private static final int CLIENT_SORT_NAME = 0;
    private static final int CLIENT_SORT_SSID = 1;
    private static final int CLIENT_SORT_VLAN = 2;
    private static final int CLIENT_SORT_IP = 3;
    private static final int CLIENT_SORT_SIGNAL = 4;

    private @Nullable Listener listener;
    private WirelessViewModel viewModel = WirelessViewModel.empty();
    private SubTab activeSubTab = SubTab.ACCESS_POINTS;

    private final EnterpriseDataTable apTable = new EnterpriseDataTable();
    private final PropertyInspectorDrawer inspector = new PropertyInspectorDrawer();

    // Outer bounds and cached layout coordinates (zero Rect allocations inside render).
    private int x;
    private int y;
    private int width;
    private int height;

    // Sub-tab bar hitboxes
    private int tab0X;
    private int tab0W;
    private int tab1X;
    private int tab1W;
    private boolean compactSubTabs;
    private String cachedTab0Label = SubTab.ACCESS_POINTS.label();
    private String cachedTab1Label = SubTab.NEARBY_WIFI.label();

    // Tab 1 inspector layout
    private int inspBodyX;
    private int inspBodyY;
    private int inspBodyW;
    private int inspBodyH;
    private int hwCardY;
    private int hwCardH;
    private int relayBtnX;
    private int relayBtnY;
    private int relayBtnW;
    private int relayBtnH;
    private int ssidHeaderY;
    private int addSsidBtnX;
    private int addSsidBtnY;
    private int addSsidBtnW;
    private int addSsidBtnH;
    private int ssidListY;
    private int ssidListH;
    private int ssidEditorY;
    private int ssidEditorH;
    private int ssidEditorNameBoxX;
    private int ssidEditorNameBoxY;
    private int ssidEditorNameBoxW;
    private int ssidEditorPassBoxX;
    private int ssidEditorPassBoxY;
    private int ssidEditorPassBoxW;
    private int vlanDecBtnX;
    private int vlanDecBtnY;
    private int vlanIncBtnX;
    private int vlanIncBtnY;
    private int vlanValX;
    private int vlanValW;
    private int capBtnX;
    private int capBtnY;
    private int capBtnW;
    private int ssidEnBtnX;
    private int ssidEnBtnY;
    private int ssidEnBtnW;
    private int ssidSaveBtnX;
    private int ssidSaveBtnY;
    private int ssidSaveBtnW;
    private int ssidDelBtnX;
    private int ssidDelBtnY;
    private int ssidDelBtnW;

    // Tab 2 layout
    private int bannerX;
    private int bannerY;
    private int bannerW;
    private int bannerH;
    private int bannerDiscBtnX;
    private int bannerDiscBtnY;
    private int bannerDiscBtnW;
    private int bannerDiscBtnH;

    private int scanBarX;
    private int scanBarY;
    private int scanBarW;
    private int scanBtnX;
    private int scanBtnY;
    private int scanBtnW;
    private int scanPassBoxX;
    private int scanPassBoxY;
    private int scanPassBoxW;
    private int scanCountX;

    private int nearbyX;
    private int nearbyY;
    private int nearbyW;
    private int nearbyH;
    private int[] nearbyColX = new int[6];
    private int[] nearbyColW = new int[6];

    private int clientsX;
    private int clientsY;
    private int clientsW;
    private int clientsH;
    private int[] clientColX = new int[7];
    private int[] clientColW = new int[7];

    // MC EditBox widgets (created in initWidgets, zero vanilla border sprites).
    private @Nullable EditBox ssidNameBox;
    private @Nullable EditBox ssidPassBox;
    private @Nullable EditBox connectPassBox;
    private String draftSsidName = "";
    private String draftSsidPass = "";
    private String connectPassText = "";

    // AP / SSID selection & editor draft state
    private long selectedApId = -1L;
    private @Nullable AccessPointEntry selectedAp;
    private int editingSsidId = -1; // -1 = adding new
    private int draftVlanId = 1;
    private long draftMaxMbps = 0L;
    private boolean draftEnabled = true;
    private String draftVlanLabel = "V1";
    private String draftCapLabel = "UNL";
    private String draftEnabledLabel = "ON";
    private String feedbackMessage = "";
    private String cachedFeedback = "";
    private int feedbackColor = BeyondDesktopTokens.TEXT_SECONDARY;

    // Tab 1 cached strings
    private String tabSummaryText = "0 AP | 0 CLI";
    private String hwLine1 = "";
    private String cachedHwLine1 = "";
    private String hwLine2 = "";
    private String cachedHwLine2 = "";
    private String hwPoeText = "";
    private int hwPoeColor = BeyondDesktopTokens.STATUS_POE;
    private String relayBtnText = "DIM RELAY: OFF";
    private String cachedRelayBtnText = "DIM RELAY: OFF";
    private String cachedDimRelayUnsupported = "DIM RELAY: N/A";
    private String ssidCountHeader = "SSIDS (0/0)";
    private String cachedSsidCountHeader = "SSIDS (0/0)";
    private final List<CachedSsidRow> cachedSsids = new ArrayList<>();
    private int ssidScroll;
    private boolean draggingSsidScroll;

    // Tab 2 cached rows & scrolling/sorting
    private String bannerLine = "";
    private String cachedBannerLine = "";
    private String bannerMeta = "";
    private String cachedBannerMeta = "";
    private String bannerRssi = "";
    private int bannerRssiColor = BeyondDesktopTokens.TEXT_MUTED;
    private String scanCountText = "0 FOUND";
    private final String[] cachedNearbyHeaders = new String[6];
    private final String[] cachedClientHeaders = new String[7];
    private final List<CachedNearbyRow> cachedNearby = new ArrayList<>();
    private final List<CachedClientRow> cachedClients = new ArrayList<>();
    private long selectedNearbyEntryId = -1L;
    private long selectedClientSessionId = -1L;
    private int nearbySortCol = NEARBY_SORT_SIGNAL;
    private boolean nearbySortAsc;
    private int clientSortCol = CLIENT_SORT_NAME;
    private boolean clientSortAsc = true;
    private int nearbyScroll;
    private int clientScroll;
    private boolean draggingNearbyScroll;
    private boolean draggingClientScroll;
    private int scrollDragStartY;
    private int scrollDragStartOffset;

    private boolean layoutDirty = true;
    private boolean textCacheDirty = true;
    private @Nullable Font cachedFont;

    public WirelessDesktopAppView() {
        this(null);
    }

    public WirelessDesktopAppView(@Nullable Listener listener) {
        this.listener = listener;
        this.apTable.setColumns(AP_COLUMNS);
        this.apTable.setEmptyMessage("No access points discovered");
        this.apTable.setRowHeight(ROW_HEIGHT);
        this.apTable.setOnRowClick(this::handleApRowClicked);

        this.inspector.setShowCloseButton(false);
        this.inspector.setHeaderTitle("NO AP SELECTED");
        this.inspector.setTabs(Collections.emptyList());
    }

    public void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

    public @Nullable Listener getListener() {
        return this.listener;
    }

    public void setActiveSubTab(SubTab tab) {
        SubTab next = (tab != null) ? tab : SubTab.ACCESS_POINTS;
        if (this.activeSubTab != next) {
            this.activeSubTab = next;
            clearFocus();
            this.layoutDirty = true;
            syncWidgetVisibilityAndBounds();
        }
    }

    public SubTab getActiveSubTab() {
        return this.activeSubTab;
    }

    public void setBounds(DesktopViewportLayout.Rect rect) {
        if (rect != null) {
            setBounds(rect.x(), rect.y(), rect.w(), rect.h());
        }
    }

    public void setBounds(int x, int y, int width, int height) {
        int safeW = Math.max(0, width);
        int safeH = Math.max(0, height);
        if (this.x != x || this.y != y || this.width != safeW || this.height != safeH) {
            this.x = x;
            this.y = y;
            this.width = safeW;
            this.height = safeH;
            this.layoutDirty = true;
            this.textCacheDirty = true;
            recomputeLayout();
            syncWidgetVisibilityAndBounds();
        }
    }

    public void setFont(Font font) {
        if (this.cachedFont != font) {
            this.cachedFont = font;
            this.textCacheDirty = true;
        }
    }

    /**
     * Initializes or refreshes managed Minecraft {@link EditBox} instances. Safe to call on screen
     * resize; preserves draft input text and clears vanilla borders so zero vanilla textures render.
     */
    public void initWidgets(Font font) {
        this.cachedFont = font;

        this.ssidNameBox = createFlatEditBox(font, MAX_SSID_NAME_LEN, "SSID name", this.draftSsidName);
        this.ssidNameBox.setResponder(val -> this.draftSsidName = val);

        this.ssidPassBox = createFlatEditBox(font, MAX_PASSCODE_LEN, "Optional pass", this.draftSsidPass);
        this.ssidPassBox.setResponder(val -> this.draftSsidPass = val);

        this.connectPassBox = createFlatEditBox(font, MAX_PASSCODE_LEN, "Passcode (if PSK)", this.connectPassText);
        this.connectPassBox.setResponder(val -> this.connectPassText = val);

        this.layoutDirty = true;
        this.textCacheDirty = true;
        recomputeLayout();
        syncWidgetVisibilityAndBounds();
    }

    private static EditBox createFlatEditBox(Font font, int maxLen, String hint, String initialValue) {
        EditBox box = new EditBox(font, 0, 0, 60, 10, Component.literal(hint));
        box.setMaxLength(maxLen);
        box.setBordered(false);
        box.setTextColor(BeyondDesktopTokens.TEXT_PRIMARY);
        box.setTextColorUneditable(BeyondDesktopTokens.TEXT_MUTED);
        box.setHint(Component.literal(hint).withColor(BeyondDesktopTokens.TEXT_MUTED));
        box.setValue(initialValue != null ? initialValue : "");
        return box;
    }

    public void setViewModel(WirelessViewModel viewModel) {
        this.viewModel = (viewModel != null) ? viewModel : WirelessViewModel.empty();
        if (!this.viewModel.statusMessage().isEmpty()) {
            this.feedbackMessage = this.viewModel.statusMessage();
            this.feedbackColor = this.viewModel.statusMessageColor();
        }
        rebuildApTableRows();
        refreshSelectedAp(false);
        rebuildNearbyRows();
        rebuildClientRows();
        rebuildSummaryAndBannerCaches();
        this.textCacheDirty = true;
        clampAllScrolls();
    }

    public WirelessViewModel getViewModel() {
        return this.viewModel;
    }

    public long getSelectedApDeviceNodeId() {
        return this.selectedApId;
    }

    public void selectAccessPoint(long apDeviceNodeId) {
        if (this.selectedApId != apDeviceNodeId) {
            this.selectedApId = apDeviceNodeId;
            this.apTable.clearSelection();
            this.apTable.selectRow(apDeviceNodeId, true);
            refreshSelectedAp(true);
            this.textCacheDirty = true;
        }
    }

    public boolean hasFocusedInput() {
        return (this.ssidNameBox != null && this.ssidNameBox.visible && this.ssidNameBox.isFocused())
                || (this.ssidPassBox != null && this.ssidPassBox.visible && this.ssidPassBox.isFocused())
                || (this.connectPassBox != null && this.connectPassBox.visible && this.connectPassBox.isFocused());
    }

    public void clearFocus() {
        if (this.ssidNameBox != null) {
            this.ssidNameBox.setFocused(false);
        }
        if (this.ssidPassBox != null) {
            this.ssidPassBox.setFocused(false);
        }
        if (this.connectPassBox != null) {
            this.connectPassBox.setFocused(false);
        }
    }

    public void render(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        render(g, font, mouseX, mouseY, 0.0F);
    }

    public void render(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY, float partialTick) {
        if (this.width < 16 || this.height < 24) {
            return;
        }
        if (this.layoutDirty) {
            recomputeLayout();
            syncWidgetVisibilityAndBounds();
        }
        if (this.textCacheDirty || this.cachedFont != font) {
            rebuildTextCaches(font);
        }

        renderSubTabBar(g, font, mouseX, mouseY);

        if (this.activeSubTab == SubTab.ACCESS_POINTS) {
            renderAccessPointsTab(g, font, mouseX, mouseY, partialTick);
        } else {
            renderNearbyWifiTab(g, font, mouseX, mouseY, partialTick);
        }
    }

    private void renderSubTabBar(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        g.fill(this.x, this.y, this.x + this.width, this.y + SUBTAB_BAR_HEIGHT, BeyondDesktopTokens.SIDEBAR_BG);
        BeyondDesktopTokens.drawDividerH(g, this.x, this.y + SUBTAB_BAR_HEIGHT - 1, this.width, BeyondDesktopTokens.BORDER);

        drawSubTabButton(g, font, this.tab0X, this.y, this.tab0W, this.cachedTab0Label,
                this.activeSubTab == SubTab.ACCESS_POINTS, mouseX, mouseY);
        drawSubTabButton(g, font, this.tab1X, this.y, this.tab1W, this.cachedTab1Label,
                this.activeSubTab == SubTab.NEARBY_WIFI, mouseX, mouseY);

        int sumW = BeyondDesktopTokens.measureBadgeWidth(font, this.tabSummaryText);
        int rightTabsEnd = this.tab1X + this.tab1W + 6;
        if (this.x + this.width - 6 - sumW >= rightTabsEnd) {
            BeyondDesktopTokens.drawBadgeRight(
                    g, font, this.x + this.width - 6,
                    this.y + (SUBTAB_BAR_HEIGHT - BeyondDesktopTokens.BADGE_HEIGHT) / 2,
                    this.tabSummaryText, BeyondDesktopTokens.STATUS_HIGH_SPEED
            );
        }
    }

    private void drawSubTabButton(
            GuiGraphicsExtractor g,
            Font font,
            int bx,
            int by,
            int bw,
            String label,
            boolean active,
            int mouseX,
            int mouseY
    ) {
        if (bw <= 4) {
            return;
        }
        boolean hovered = !active && mouseX >= bx && mouseX < bx + bw && mouseY >= by && mouseY < by + SUBTAB_BAR_HEIGHT;
        if (active) {
            g.fill(bx, by, bx + bw, by + SUBTAB_BAR_HEIGHT - 1, BeyondDesktopTokens.PANEL_BG);
            g.fill(bx, by + SUBTAB_BAR_HEIGHT - 2, bx + bw, by + SUBTAB_BAR_HEIGHT, BeyondDesktopTokens.BORDER_ACTIVE);
        } else if (hovered) {
            g.fill(bx, by, bx + bw, by + SUBTAB_BAR_HEIGHT - 1, BeyondDesktopTokens.ROW_HOVER_BG);
        }
        int maxW = Math.max(4, bw - 6);
        String shown = (font.width(label) <= maxW) ? label : font.plainSubstrByWidth(label, maxW);
        int tw = font.width(shown);
        int tx = bx + Math.max(2, (bw - tw) / 2);
        int ty = by + (SUBTAB_BAR_HEIGHT - 8) / 2;
        int tc = active ? BeyondDesktopTokens.TEXT_PRIMARY : (hovered ? BeyondDesktopTokens.TEXT_PRIMARY : BeyondDesktopTokens.TEXT_SECONDARY);
        g.text(font, shown, tx, ty, tc, false);
        BeyondDesktopTokens.drawDividerV(g, bx + bw + 2, by + 3, SUBTAB_BAR_HEIGHT - 6, BeyondDesktopTokens.DIVIDER);
    }

    // -------------------------------------------------------------------------
    // Sub-Tab 1: ACCESS POINTS & SSIDS
    // -------------------------------------------------------------------------

    private void renderAccessPointsTab(
            GuiGraphicsExtractor g,
            Font font,
            int mouseX,
            int mouseY,
            float partialTick
    ) {
        this.apTable.render(g, font, mouseX, mouseY);
        if (!this.inspector.isVisible()) {
            return;
        }

        this.inspector.renderFrame(g, font, mouseX, mouseY);

        AccessPointEntry ap = this.selectedAp;
        if (ap == null) {
            int msgW = font.width("Select an access point");
            g.text(font, "Select an access point",
                    this.inspBodyX + Math.max(0, (this.inspBodyW - msgW) / 2),
                    this.inspBodyY + 14, BeyondDesktopTokens.TEXT_MUTED, false);
            return;
        }

        // Hardware spec card
        BeyondDesktopTokens.drawFlatPanel(
                g, this.inspBodyX, this.hwCardY, this.inspBodyW, this.hwCardH,
                BeyondDesktopTokens.INPUT_BG, BeyondDesktopTokens.BORDER
        );
        int px = this.inspBodyX + 4;
        g.text(font, this.cachedHwLine1, px, this.hwCardY + 3, BeyondDesktopTokens.TEXT_PRIMARY, false);
        int poeW = BeyondDesktopTokens.measureBadgeWidth(font, this.hwPoeText);
        if (this.inspBodyW >= poeW + 64) {
            BeyondDesktopTokens.drawBadgeRight(
                    g, font, this.inspBodyX + this.inspBodyW - 3, this.hwCardY + 2,
                    this.hwPoeText, this.hwPoeColor
            );
        }
        g.text(font, this.cachedHwLine2, px, this.hwCardY + 14, BeyondDesktopTokens.TEXT_SECONDARY, false);

        // Inter-Dim Relay toggle when supported
        if (ap.supportsDimRelay()) {
            int relayColor = ap.dimRelayEnabled() ? BeyondDesktopTokens.STATUS_POE : BeyondDesktopTokens.BORDER;
            int relayTextColor = ap.dimRelayEnabled() ? BeyondDesktopTokens.STATUS_POE : BeyondDesktopTokens.TEXT_SECONDARY;
            drawFlatActionButton(g, font, this.relayBtnX, this.relayBtnY, this.relayBtnW, this.relayBtnH,
                    this.cachedRelayBtnText, relayColor, relayTextColor, mouseX, mouseY);
        } else if (this.hwCardH >= 36) {
            g.text(font, this.cachedDimRelayUnsupported, px, this.relayBtnY + 2, BeyondDesktopTokens.TEXT_MUTED, false);
        }

        // SSID section header + ADD button
        g.text(font, this.cachedSsidCountHeader, this.inspBodyX, this.ssidHeaderY + 2, BeyondDesktopTokens.TEXT_SECONDARY, false);
        drawFlatActionButton(g, font, this.addSsidBtnX, this.addSsidBtnY, this.addSsidBtnW, this.addSsidBtnH,
                "+ ADD", BeyondDesktopTokens.BORDER_ACTIVE, BeyondDesktopTokens.TEXT_PRIMARY, mouseX, mouseY);

        // Scrollable SSID list
        renderSsidList(g, font, mouseX, mouseY);

        // Inline SSID Editor
        renderSsidEditor(g, font, ap, mouseX, mouseY, partialTick);
    }

    private void renderSsidList(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        int lx = this.inspBodyX;
        int ly = this.ssidListY;
        int lw = this.inspBodyW;
        int lh = this.ssidListH;
        if (lw < 20 || lh < 14) {
            return;
        }
        BeyondDesktopTokens.drawFlatPanel(g, lx, ly, lw, lh, BeyondDesktopTokens.INPUT_BG, BeyondDesktopTokens.BORDER);

        int innerX = lx + 1;
        int innerY = ly + 1;
        int innerW = Math.max(0, lw - 2);
        int innerH = Math.max(0, lh - 2);

        if (this.cachedSsids.isEmpty()) {
            int mw = font.width("No SSIDs configured");
            g.text(font, "No SSIDs configured", innerX + Math.max(0, (innerW - mw) / 2),
                    innerY + Math.max(0, (innerH - 8) / 2), BeyondDesktopTokens.TEXT_MUTED, false);
            return;
        }

        int totalH = this.cachedSsids.size() * SSID_ROW_HEIGHT;
        boolean needsScroll = totalH > innerH;
        int areaRight = needsScroll ? (innerX + innerW - SCROLLBAR_WIDTH) : (innerX + innerW);
        int areaW = Math.max(0, areaRight - innerX);

        g.enableScissor(innerX, innerY, areaRight, innerY + innerH);
        int first = this.ssidScroll / SSID_ROW_HEIGHT;
        int offsetY = -(this.ssidScroll % SSID_ROW_HEIGHT);
        int end = Math.min(this.cachedSsids.size(), first + (innerH / SSID_ROW_HEIGHT) + 2);
        for (int i = first; i < end; i++) {
            CachedSsidRow row = this.cachedSsids.get(i);
            int ry = innerY + (i - first) * SSID_ROW_HEIGHT + offsetY;
            if (ry >= innerY + innerH) {
                break;
            }
            boolean selected = (row.entry.ssidId() == this.editingSsidId && this.editingSsidId >= 0);
            boolean hovered = mouseX >= innerX && mouseX < areaRight
                    && mouseY >= Math.max(ry, innerY) && mouseY < Math.min(ry + SSID_ROW_HEIGHT, innerY + innerH);
            int bg = selected ? BeyondDesktopTokens.ROW_SELECTED_BG
                    : (hovered ? BeyondDesktopTokens.ROW_HOVER_BG
                    : ((i & 1) == 1 ? BeyondDesktopTokens.ROW_ALT_BG : BeyondDesktopTokens.PANEL_BG));
            g.fill(innerX, ry, areaRight, ry + SSID_ROW_HEIGHT, bg);
            if (selected) {
                g.fill(innerX, ry, innerX + 2, ry + SSID_ROW_HEIGHT, BeyondDesktopTokens.BORDER_ACTIVE);
            }
            BeyondDesktopTokens.drawDividerH(g, innerX, ry + SSID_ROW_HEIGHT - 1, areaW, BeyondDesktopTokens.DIVIDER);

            int ty = ry + (SSID_ROW_HEIGHT - 8) / 2;
            int badgeY = ry + (SSID_ROW_HEIGHT - BeyondDesktopTokens.BADGE_HEIGHT) / 2;

            // Right-aligned ON/OFF pill
            int rightCursor = areaRight - 2;
            int onColor = row.entry.enabled() ? BeyondDesktopTokens.STATUS_ONLINE : BeyondDesktopTokens.TEXT_MUTED;
            rightCursor = BeyondDesktopTokens.drawBadgeRight(g, font, rightCursor, badgeY, row.onText, onColor);

            // Passcode lock indicator
            int passW = font.width(row.passText) + (row.hasPass ? 8 : 0);
            if (rightCursor - passW > innerX + 56) {
                int px = rightCursor - passW;
                if (row.hasPass) {
                    drawLockGlyph(g, px, ry + (SSID_ROW_HEIGHT - 7) / 2, BeyondDesktopTokens.STATUS_WARN);
                    g.text(font, row.passText, px + 7, ty, BeyondDesktopTokens.STATUS_WARN, false);
                } else {
                    g.text(font, row.passText, px, ty, BeyondDesktopTokens.TEXT_MUTED, false);
                }
                rightCursor = px - 4;
            }

            // Cap text
            int capW = font.width(row.capText);
            if (rightCursor - capW > innerX + 44) {
                g.text(font, row.capText, rightCursor - capW, ty, BeyondDesktopTokens.STATUS_HIGH_SPEED, false);
                rightCursor -= (capW + 4);
            }

            // VLAN text
            int vlanW = font.width(row.vlanText);
            if (rightCursor - vlanW > innerX + 30) {
                g.text(font, row.vlanText, rightCursor - vlanW, ty, BeyondDesktopTokens.STATUS_L3, false);
                rightCursor -= vlanW;
            }

            // SSID name (pre-truncated; clamp defensively for >= 6px gap)
            int maxNameW = Math.max(0, rightCursor - (innerX + 4) - 6);
            if (maxNameW > 0) {
                String shownName = (font.width(row.displayName) <= maxNameW)
                        ? row.displayName
                        : font.plainSubstrByWidth(row.displayName, maxNameW);
                g.text(font, shownName, innerX + 4, ty,
                        row.entry.enabled() ? BeyondDesktopTokens.TEXT_PRIMARY : BeyondDesktopTokens.TEXT_MUTED, false);
            }
        }
        g.disableScissor();

        if (needsScroll) {
            drawScrollbar(g, areaRight, innerY, SCROLLBAR_WIDTH, innerH, this.ssidScroll, totalH, this.draggingSsidScroll);
        }
    }

    private void renderSsidEditor(
            GuiGraphicsExtractor g,
            Font font,
            AccessPointEntry ap,
            int mouseX,
            int mouseY,
            float partialTick
    ) {
        int ex = this.inspBodyX;
        int ey = this.ssidEditorY;
        int ew = this.inspBodyW;
        int eh = this.ssidEditorH;
        if (ew < 60 || eh < 60) {
            return;
        }
        BeyondDesktopTokens.drawFlatPanel(g, ex, ey, ew, eh, BeyondDesktopTokens.ELEVATED_BG, BeyondDesktopTokens.BORDER);

        // Row 1: SSID Name EditBox
        g.text(font, "NAME", ex + 4, ey + 5, BeyondDesktopTokens.TEXT_SECONDARY, false);
        renderFlatEditBox(g, this.ssidNameBox, this.ssidEditorNameBoxX, this.ssidEditorNameBoxY,
                this.ssidEditorNameBoxW, 13, mouseX, mouseY, partialTick);

        // Row 2: Optional Passcode EditBox
        g.text(font, "PASS", ex + 4, ey + 21, BeyondDesktopTokens.TEXT_SECONDARY, false);
        renderFlatEditBox(g, this.ssidPassBox, this.ssidEditorPassBoxX, this.ssidEditorPassBoxY,
                this.ssidEditorPassBoxW, 13, mouseX, mouseY, partialTick);

        // Row 3: VLAN -/+ and Mbps Cap cycle
        drawFlatActionButton(g, font, this.vlanDecBtnX, this.vlanDecBtnY, 13, 13,
                "-", BeyondDesktopTokens.BORDER, BeyondDesktopTokens.TEXT_PRIMARY, mouseX, mouseY);
        BeyondDesktopTokens.drawFlatPanel(g, this.vlanValX, this.vlanDecBtnY, this.vlanValW, 13,
                BeyondDesktopTokens.INPUT_BG, BeyondDesktopTokens.BORDER);
        int vw = font.width(this.draftVlanLabel);
        g.text(font, this.draftVlanLabel, this.vlanValX + Math.max(1, (this.vlanValW - vw) / 2),
                this.vlanDecBtnY + 3, BeyondDesktopTokens.STATUS_L3, false);
        drawFlatActionButton(g, font, this.vlanIncBtnX, this.vlanIncBtnY, 13, 13,
                "+", BeyondDesktopTokens.BORDER, BeyondDesktopTokens.TEXT_PRIMARY, mouseX, mouseY);

        drawFlatActionButton(g, font, this.capBtnX, this.capBtnY, this.capBtnW, 13,
                this.draftCapLabel, BeyondDesktopTokens.STATUS_HIGH_SPEED, BeyondDesktopTokens.STATUS_HIGH_SPEED, mouseX, mouseY);

        // Row 4: ON/OFF | SAVE | DEL
        int enColor = this.draftEnabled ? BeyondDesktopTokens.STATUS_ONLINE : BeyondDesktopTokens.TEXT_MUTED;
        drawFlatActionButton(g, font, this.ssidEnBtnX, this.ssidEnBtnY, this.ssidEnBtnW, 13,
                this.draftEnabledLabel, enColor, enColor, mouseX, mouseY);
        drawFlatActionButton(g, font, this.ssidSaveBtnX, this.ssidSaveBtnY, this.ssidSaveBtnW, 13,
                "SAVE", BeyondDesktopTokens.BORDER_ACTIVE, BeyondDesktopTokens.TEXT_PRIMARY, mouseX, mouseY);
        boolean canDel = (this.editingSsidId >= 0);
        int delBorder = canDel ? BeyondDesktopTokens.STATUS_ERROR : BeyondDesktopTokens.DIVIDER;
        int delText = canDel ? BeyondDesktopTokens.STATUS_ERROR : BeyondDesktopTokens.TEXT_MUTED;
        drawFlatActionButton(g, font, this.ssidDelBtnX, this.ssidDelBtnY, this.ssidDelBtnW, 13,
                "DEL", delBorder, delText, mouseX, mouseY);

        // Optional compact feedback row
        if (!this.cachedFeedback.isEmpty() && eh >= 72) {
            g.text(font, this.cachedFeedback, ex + 4, ey + eh - 10, this.feedbackColor, false);
        }
    }

    // -------------------------------------------------------------------------
    // Sub-Tab 2: NEARBY WI-FI & CLIENTS
    // -------------------------------------------------------------------------

    private void renderNearbyWifiTab(
            GuiGraphicsExtractor g,
            Font font,
            int mouseX,
            int mouseY,
            float partialTick
    ) {
        renderActiveConnectionBanner(g, font, mouseX, mouseY);
        renderScanToolbar(g, font, mouseX, mouseY, partialTick);
        renderNearbyTable(g, font, mouseX, mouseY);
        renderClientsTable(g, font, mouseX, mouseY);
    }

    private void renderActiveConnectionBanner(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        ActiveConnectionBanner banner = this.viewModel.activeConnection();
        int borderCol = banner.connected() ? BeyondDesktopTokens.STATUS_ONLINE : BeyondDesktopTokens.BORDER;
        BeyondDesktopTokens.drawFlatPanel(g, this.bannerX, this.bannerY, this.bannerW, this.bannerH,
                BeyondDesktopTokens.PANEL_BG, borderCol);

        int cy = this.bannerY + (this.bannerH - 8) / 2;
        int badgeY = this.bannerY + (this.bannerH - BeyondDesktopTokens.BADGE_HEIGHT) / 2;
        int cx = this.bannerX + 6;

        String stateText = banner.connected() ? "CONNECTED" : "DISCONNECTED";
        int stateColor = banner.connected() ? BeyondDesktopTokens.STATUS_ONLINE : BeyondDesktopTokens.TEXT_MUTED;
        cx += BeyondDesktopTokens.drawBadge(g, font, cx, badgeY, stateText, stateColor) + 6;

        if (banner.connected()) {
            g.text(font, this.cachedBannerLine, cx, cy, BeyondDesktopTokens.TEXT_PRIMARY, false);
            int rightLimit = this.bannerDiscBtnX - 6;
            int lineEnd = cx + font.width(this.cachedBannerLine) + 8;
            if (!this.cachedBannerMeta.isEmpty() && lineEnd + font.width(this.cachedBannerMeta) <= rightLimit - 46) {
                g.text(font, this.cachedBannerMeta, lineEnd, cy, BeyondDesktopTokens.TEXT_SECONDARY, false);
            }
            int barsX = rightLimit - 16;
            int barsY = this.bannerY + (this.bannerH - 8) / 2;
            drawSignalBars(g, barsX, barsY, banner.signalBars(), this.bannerRssiColor);
            int rssiW = font.width(this.bannerRssi);
            if (barsX - rssiW - 4 >= lineEnd) {
                g.text(font, this.bannerRssi, barsX - rssiW - 4, cy, this.bannerRssiColor, false);
            }
            drawFlatActionButton(g, font, this.bannerDiscBtnX, this.bannerDiscBtnY,
                    this.bannerDiscBtnW, this.bannerDiscBtnH, "DISCONNECT",
                    BeyondDesktopTokens.STATUS_ERROR, BeyondDesktopTokens.STATUS_ERROR, mouseX, mouseY);
        } else {
            g.text(font, this.cachedBannerLine, cx, cy, BeyondDesktopTokens.TEXT_SECONDARY, false);
            if (!this.cachedFeedback.isEmpty()) {
                int msgW = font.width(this.cachedFeedback);
                int leftEnd = cx + font.width(this.cachedBannerLine) + 10;
                if (this.bannerX + this.bannerW - 6 - msgW >= leftEnd) {
                    g.text(font, this.cachedFeedback, this.bannerX + this.bannerW - 6 - msgW, cy, this.feedbackColor, false);
                }
            }
        }
    }

    private void renderScanToolbar(
            GuiGraphicsExtractor g,
            Font font,
            int mouseX,
            int mouseY,
            float partialTick
    ) {
        BeyondDesktopTokens.drawFlatPanel(g, this.scanBarX, this.scanBarY, this.scanBarW, SCAN_TOOLBAR_HEIGHT,
                BeyondDesktopTokens.ELEVATED_BG, BeyondDesktopTokens.BORDER);

        drawFlatActionButton(g, font, this.scanBtnX, this.scanBtnY, this.scanBtnW, 12,
                "SCAN", BeyondDesktopTokens.BORDER_ACTIVE, BeyondDesktopTokens.TEXT_PRIMARY, mouseX, mouseY);

        int lockX = this.scanBtnX + this.scanBtnW + 8;
        drawLockGlyph(g, lockX, this.scanBarY + 5, BeyondDesktopTokens.STATUS_WARN);
        g.text(font, "PASS", lockX + 7, this.scanBarY + 5, BeyondDesktopTokens.TEXT_SECONDARY, false);

        renderFlatEditBox(g, this.connectPassBox, this.scanPassBoxX, this.scanPassBoxY,
                this.scanPassBoxW, 12, mouseX, mouseY, partialTick);

        if (this.scanCountX + font.width(this.scanCountText) <= this.scanBarX + this.scanBarW - 4) {
            g.text(font, this.scanCountText, this.scanCountX, this.scanBarY + 5,
                    BeyondDesktopTokens.STATUS_HIGH_SPEED, false);
        }
    }

    private void renderNearbyTable(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        if (this.nearbyW < 24 || this.nearbyH < TABLE_HEADER_HEIGHT + 4) {
            return;
        }
        BeyondDesktopTokens.drawFlatPanel(g, this.nearbyX, this.nearbyY, this.nearbyW, this.nearbyH,
                BeyondDesktopTokens.PANEL_BG, BeyondDesktopTokens.BORDER);

        // Header
        int hx = this.nearbyX + 1;
        int hy = this.nearbyY + 1;
        int hw = this.nearbyW - 2;
        g.fill(hx, hy, hx + hw, hy + TABLE_HEADER_HEIGHT - 1, BeyondDesktopTokens.ELEVATED_BG);
        BeyondDesktopTokens.drawDividerH(g, hx, this.nearbyY + TABLE_HEADER_HEIGHT, hw, BeyondDesktopTokens.BORDER);

        drawTableHeaderCell(g, font, this.nearbyColX[0], this.nearbyColW[0], this.nearbyY, this.cachedNearbyHeaders[0],
                this.nearbySortCol == NEARBY_SORT_SSID, this.nearbySortAsc, true, mouseX, mouseY);
        drawTableHeaderCell(g, font, this.nearbyColX[1], this.nearbyColW[1], this.nearbyY, this.cachedNearbyHeaders[1],
                this.nearbySortCol == NEARBY_SORT_AP, this.nearbySortAsc, true, mouseX, mouseY);
        drawTableHeaderCell(g, font, this.nearbyColX[2], this.nearbyColW[2], this.nearbyY, this.cachedNearbyHeaders[2],
                this.nearbySortCol == NEARBY_SORT_VLAN, this.nearbySortAsc, true, mouseX, mouseY);
        drawTableHeaderCell(g, font, this.nearbyColX[3], this.nearbyColW[3], this.nearbyY, this.cachedNearbyHeaders[3],
                this.nearbySortCol == NEARBY_SORT_SIGNAL, this.nearbySortAsc, true, mouseX, mouseY);
        drawTableHeaderCell(g, font, this.nearbyColX[4], this.nearbyColW[4], this.nearbyY, this.cachedNearbyHeaders[4],
                false, false, false, mouseX, mouseY);
        drawTableHeaderCell(g, font, this.nearbyColX[5], this.nearbyColW[5], this.nearbyY, this.cachedNearbyHeaders[5],
                false, false, false, mouseX, mouseY);

        int bodyY = this.nearbyY + TABLE_HEADER_HEIGHT + 1;
        int bodyH = Math.max(0, this.nearbyH - TABLE_HEADER_HEIGHT - 2);
        if (this.cachedNearby.isEmpty()) {
            int mw = font.width("No networks in range - click SCAN");
            g.text(font, "No networks in range - click SCAN",
                    hx + Math.max(0, (hw - mw) / 2), bodyY + Math.max(0, (bodyH - 8) / 2),
                    BeyondDesktopTokens.TEXT_MUTED, false);
            return;
        }

        int totalH = this.cachedNearby.size() * ROW_HEIGHT;
        boolean needsScroll = totalH > bodyH;
        int areaRight = needsScroll ? (this.nearbyX + this.nearbyW - 1 - SCROLLBAR_WIDTH) : (this.nearbyX + this.nearbyW - 1);

        g.enableScissor(hx, bodyY, areaRight, bodyY + bodyH);
        int first = this.nearbyScroll / ROW_HEIGHT;
        int offsetY = -(this.nearbyScroll % ROW_HEIGHT);
        int end = Math.min(this.cachedNearby.size(), first + (bodyH / ROW_HEIGHT) + 2);
        for (int i = first; i < end; i++) {
            CachedNearbyRow row = this.cachedNearby.get(i);
            int ry = bodyY + (i - first) * ROW_HEIGHT + offsetY;
            if (ry >= bodyY + bodyH) {
                break;
            }
            boolean selected = row.entry.entryId() == this.selectedNearbyEntryId;
            boolean hovered = mouseX >= hx && mouseX < areaRight
                    && mouseY >= Math.max(ry, bodyY) && mouseY < Math.min(ry + ROW_HEIGHT, bodyY + bodyH);
            int bg = selected ? BeyondDesktopTokens.ROW_SELECTED_BG
                    : (hovered ? BeyondDesktopTokens.ROW_HOVER_BG
                    : ((i & 1) == 1 ? BeyondDesktopTokens.ROW_ALT_BG : BeyondDesktopTokens.PANEL_BG));
            g.fill(hx, ry, areaRight, ry + ROW_HEIGHT, bg);
            if (selected) {
                g.fill(hx, ry, hx + 2, ry + ROW_HEIGHT, BeyondDesktopTokens.BORDER_ACTIVE);
            }
            BeyondDesktopTokens.drawDividerH(g, hx, ry + ROW_HEIGHT - 1, areaRight - hx, BeyondDesktopTokens.DIVIDER);

            int ty = ry + (ROW_HEIGHT - 8) / 2;
            g.text(font, row.displaySsid, this.nearbyColX[0] + 3, ty, BeyondDesktopTokens.TEXT_PRIMARY, false);
            g.text(font, row.displayAp, this.nearbyColX[1] + 3, ty, BeyondDesktopTokens.TEXT_SECONDARY, false);
            g.text(font, row.displaySubnet, this.nearbyColX[2] + 3, ty, BeyondDesktopTokens.STATUS_L3, false);

            // 4 procedural signal bars + dBm
            int sigX = this.nearbyColX[3] + 3;
            drawSignalBars(g, sigX, ry + (ROW_HEIGHT - 8) / 2, row.entry.signalBars(), row.rssiColor);
            if (this.nearbyColW[3] >= 44) {
                g.text(font, row.rssiText, sigX + 14, ty, row.rssiColor, false);
            }

            // Passcode lock indicator
            int passX = this.nearbyColX[4] + 3;
            if (row.entry.requiresPasscode()) {
                drawLockGlyph(g, passX, ry + (ROW_HEIGHT - 7) / 2, BeyondDesktopTokens.STATUS_WARN);
                if (this.nearbyColW[4] >= 26) {
                    g.text(font, row.passText, passX + 7, ty, BeyondDesktopTokens.STATUS_WARN, false);
                }
            } else {
                g.text(font, row.passText, passX, ty, BeyondDesktopTokens.STATUS_ONLINE, false);
            }

            // Inline [CONNECT] button / ACTIVE badge
            int btnX = this.nearbyColX[5] + 2;
            int btnW = Math.max(24, this.nearbyColW[5] - 4);
            int btnY = ry + 2;
            if (row.entry.connected()) {
                int bw = BeyondDesktopTokens.measureBadgeWidth(font, row.actionText);
                BeyondDesktopTokens.drawBadge(g, font, btnX + Math.max(0, (btnW - bw) / 2),
                        ry + (ROW_HEIGHT - BeyondDesktopTokens.BADGE_HEIGHT) / 2,
                        row.actionText, BeyondDesktopTokens.STATUS_ONLINE);
            } else {
                drawFlatActionButton(g, font, btnX, btnY, btnW, ROW_HEIGHT - 4,
                        row.actionText, BeyondDesktopTokens.BORDER_ACTIVE, BeyondDesktopTokens.TEXT_PRIMARY, mouseX, mouseY);
            }
        }
        g.disableScissor();

        if (needsScroll) {
            drawScrollbar(g, areaRight, bodyY, SCROLLBAR_WIDTH, bodyH, this.nearbyScroll, totalH, this.draggingNearbyScroll);
        }
    }

    private void renderClientsTable(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        if (this.clientsW < 24 || this.clientsH < TABLE_HEADER_HEIGHT + 4) {
            return;
        }
        BeyondDesktopTokens.drawFlatPanel(g, this.clientsX, this.clientsY, this.clientsW, this.clientsH,
                BeyondDesktopTokens.PANEL_BG, BeyondDesktopTokens.BORDER);

        int hx = this.clientsX + 1;
        int hy = this.clientsY + 1;
        int hw = this.clientsW - 2;
        g.fill(hx, hy, hx + hw, hy + TABLE_HEADER_HEIGHT - 1, BeyondDesktopTokens.ELEVATED_BG);
        BeyondDesktopTokens.drawDividerH(g, hx, this.clientsY + TABLE_HEADER_HEIGHT, hw, BeyondDesktopTokens.BORDER);

        drawTableHeaderCell(g, font, this.clientColX[0], this.clientColW[0], this.clientsY, this.cachedClientHeaders[0],
                this.clientSortCol == CLIENT_SORT_NAME, this.clientSortAsc, true, mouseX, mouseY);
        drawTableHeaderCell(g, font, this.clientColX[1], this.clientColW[1], this.clientsY, this.cachedClientHeaders[1],
                this.clientSortCol == CLIENT_SORT_SSID, this.clientSortAsc, true, mouseX, mouseY);
        drawTableHeaderCell(g, font, this.clientColX[2], this.clientColW[2], this.clientsY, this.cachedClientHeaders[2],
                this.clientSortCol == CLIENT_SORT_VLAN, this.clientSortAsc, true, mouseX, mouseY);
        drawTableHeaderCell(g, font, this.clientColX[3], this.clientColW[3], this.clientsY, this.cachedClientHeaders[3],
                this.clientSortCol == CLIENT_SORT_IP, this.clientSortAsc, true, mouseX, mouseY);
        drawTableHeaderCell(g, font, this.clientColX[4], this.clientColW[4], this.clientsY, this.cachedClientHeaders[4],
                this.clientSortCol == CLIENT_SORT_SIGNAL, this.clientSortAsc, true, mouseX, mouseY);
        drawTableHeaderCell(g, font, this.clientColX[5], this.clientColW[5], this.clientsY, this.cachedClientHeaders[5],
                false, false, false, mouseX, mouseY);
        drawTableHeaderCell(g, font, this.clientColX[6], this.clientColW[6], this.clientsY, this.cachedClientHeaders[6],
                false, false, false, mouseX, mouseY);

        int bodyY = this.clientsY + TABLE_HEADER_HEIGHT + 1;
        int bodyH = Math.max(0, this.clientsH - TABLE_HEADER_HEIGHT - 2);
        if (this.cachedClients.isEmpty()) {
            int mw = font.width("No active wireless clients");
            g.text(font, "No active wireless clients",
                    hx + Math.max(0, (hw - mw) / 2), bodyY + Math.max(0, (bodyH - 8) / 2),
                    BeyondDesktopTokens.TEXT_MUTED, false);
            return;
        }

        int totalH = this.cachedClients.size() * ROW_HEIGHT;
        boolean needsScroll = totalH > bodyH;
        int areaRight = needsScroll ? (this.clientsX + this.clientsW - 1 - SCROLLBAR_WIDTH) : (this.clientsX + this.clientsW - 1);

        g.enableScissor(hx, bodyY, areaRight, bodyY + bodyH);
        int first = this.clientScroll / ROW_HEIGHT;
        int offsetY = -(this.clientScroll % ROW_HEIGHT);
        int end = Math.min(this.cachedClients.size(), first + (bodyH / ROW_HEIGHT) + 2);
        for (int i = first; i < end; i++) {
            CachedClientRow row = this.cachedClients.get(i);
            int ry = bodyY + (i - first) * ROW_HEIGHT + offsetY;
            if (ry >= bodyY + bodyH) {
                break;
            }
            boolean selected = row.entry.clientSessionId() == this.selectedClientSessionId;
            boolean hovered = mouseX >= hx && mouseX < areaRight
                    && mouseY >= Math.max(ry, bodyY) && mouseY < Math.min(ry + ROW_HEIGHT, bodyY + bodyH);
            int bg = selected ? BeyondDesktopTokens.ROW_SELECTED_BG
                    : (hovered ? BeyondDesktopTokens.ROW_HOVER_BG
                    : ((i & 1) == 1 ? BeyondDesktopTokens.ROW_ALT_BG : BeyondDesktopTokens.PANEL_BG));
            g.fill(hx, ry, areaRight, ry + ROW_HEIGHT, bg);
            if (selected) {
                g.fill(hx, ry, hx + 2, ry + ROW_HEIGHT, BeyondDesktopTokens.BORDER_ACTIVE);
            }
            BeyondDesktopTokens.drawDividerH(g, hx, ry + ROW_HEIGHT - 1, areaRight - hx, BeyondDesktopTokens.DIVIDER);

            int ty = ry + (ROW_HEIGHT - 8) / 2;
            g.text(font, row.displayClient, this.clientColX[0] + 3, ty, BeyondDesktopTokens.TEXT_PRIMARY, false);
            g.text(font, row.displaySsid, this.clientColX[1] + 3, ty, BeyondDesktopTokens.TEXT_SECONDARY, false);
            g.text(font, row.vlanText, this.clientColX[2] + 3, ty, BeyondDesktopTokens.STATUS_L3, false);
            g.text(font, row.displayIp, this.clientColX[3] + 3, ty, BeyondDesktopTokens.TEXT_PRIMARY, false);

            int sigX = this.clientColX[4] + 3;
            drawSignalBars(g, sigX, ry + (ROW_HEIGHT - 8) / 2, row.entry.signalBars(), row.rssiColor);
            if (this.clientColW[4] >= 44) {
                g.text(font, row.rssiText, sigX + 14, ty, row.rssiColor, false);
            }

            int dimColor = row.entry.interDimensional() ? BeyondDesktopTokens.STATUS_POE : BeyondDesktopTokens.TEXT_SECONDARY;
            g.text(font, row.displayDim, this.clientColX[5] + 3, ty, dimColor, false);

            int btnX = this.clientColX[6] + 2;
            int btnW = Math.max(24, this.clientColW[6] - 4);
            drawFlatActionButton(g, font, btnX, ry + 2, btnW, ROW_HEIGHT - 4,
                    "DISCONNECT", BeyondDesktopTokens.STATUS_ERROR, BeyondDesktopTokens.STATUS_ERROR, mouseX, mouseY);
        }
        g.disableScissor();

        if (needsScroll) {
            drawScrollbar(g, areaRight, bodyY, SCROLLBAR_WIDTH, bodyH, this.clientScroll, totalH, this.draggingClientScroll);
        }
    }

    // -------------------------------------------------------------------------
    // Procedural Drawing Helpers (ZERO Vanilla textures, ZERO emojis)
    // -------------------------------------------------------------------------

    private static void drawTableHeaderCell(
            GuiGraphicsExtractor g,
            Font font,
            int cx,
            int cw,
            int tableY,
            String label,
            boolean sorted,
            boolean asc,
            boolean sortable,
            int mouseX,
            int mouseY
    ) {
        if (cw <= 4) {
            return;
        }
        boolean hovered = sortable && mouseX >= cx && mouseX < cx + cw
                && mouseY >= tableY && mouseY < tableY + TABLE_HEADER_HEIGHT;
        if (hovered) {
            g.fill(cx, tableY + 1, cx + cw, tableY + TABLE_HEADER_HEIGHT, BeyondDesktopTokens.ROW_HOVER_BG);
        }
        int col = sorted ? BeyondDesktopTokens.BORDER_ACTIVE
                : (hovered ? BeyondDesktopTokens.TEXT_PRIMARY : BeyondDesktopTokens.TEXT_SECONDARY);
        g.text(font, label, cx + 3, tableY + (TABLE_HEADER_HEIGHT - 8) / 2, col, false);
        if (sorted) {
            int ax = cx + cw - 7;
            int ay = tableY + (TABLE_HEADER_HEIGHT - 3) / 2;
            if (asc) {
                g.fill(ax + 2, ay, ax + 3, ay + 1, BeyondDesktopTokens.BORDER_ACTIVE);
                g.fill(ax + 1, ay + 1, ax + 4, ay + 2, BeyondDesktopTokens.BORDER_ACTIVE);
                g.fill(ax, ay + 2, ax + 5, ay + 3, BeyondDesktopTokens.BORDER_ACTIVE);
            } else {
                g.fill(ax, ay, ax + 5, ay + 1, BeyondDesktopTokens.BORDER_ACTIVE);
                g.fill(ax + 1, ay + 1, ax + 4, ay + 2, BeyondDesktopTokens.BORDER_ACTIVE);
                g.fill(ax + 2, ay + 2, ax + 3, ay + 3, BeyondDesktopTokens.BORDER_ACTIVE);
            }
        }
        BeyondDesktopTokens.drawDividerV(g, cx + cw - 1, tableY + 3, TABLE_HEADER_HEIGHT - 5, BeyondDesktopTokens.DIVIDER);
    }

    private static void drawFlatActionButton(
            GuiGraphicsExtractor g,
            Font font,
            int bx,
            int by,
            int bw,
            int bh,
            String label,
            int borderColor,
            int textColor,
            int mouseX,
            int mouseY
    ) {
        if (bw <= 2 || bh <= 2) {
            return;
        }
        boolean hovered = mouseX >= bx && mouseX < bx + bw && mouseY >= by && mouseY < by + bh;
        int fill = hovered ? BeyondDesktopTokens.ROW_HOVER_BG : BeyondDesktopTokens.INPUT_BG;
        BeyondDesktopTokens.drawFlatPanel(g, bx, by, bw, bh, fill, hovered ? borderColor : borderColor);
        if (hovered && borderColor != BeyondDesktopTokens.DIVIDER) {
            g.fill(bx + 1, by + 1, bx + bw - 1, by + bh - 1, BeyondDesktopTokens.withAlpha(borderColor, 0x26));
        }
        int maxW = Math.max(2, bw - 4);
        String shown = (font.width(label) <= maxW) ? label : font.plainSubstrByWidth(label, maxW);
        int tx = bx + Math.max(1, (bw - font.width(shown)) / 2);
        int ty = by + Math.max(1, (bh - 8) / 2);
        g.text(font, shown, tx, ty, textColor, false);
    }

    private static void renderFlatEditBox(
            GuiGraphicsExtractor g,
            @Nullable EditBox box,
            int outerX,
            int outerY,
            int outerW,
            int outerH,
            int mouseX,
            int mouseY,
            float partialTick
    ) {
        if (box == null || outerW <= 6 || outerH <= 6) {
            return;
        }
        int borderCol = box.isFocused() ? BeyondDesktopTokens.BORDER_ACTIVE : BeyondDesktopTokens.BORDER;
        BeyondDesktopTokens.drawFlatPanel(g, outerX, outerY, outerW, outerH, BeyondDesktopTokens.INPUT_BG, borderCol);
        box.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    /**
     * Draws 4 ascending procedural signal strength bars inside an {@code 11x8} pixel footprint.
     */
    private static void drawSignalBars(GuiGraphicsExtractor g, int sx, int sy, int bars, int activeColor) {
        int clamped = clampInt(bars, 0, 4);
        for (int i = 0; i < 4; i++) {
            int barH = 2 + (i * 2);
            int bx = sx + (i * 3);
            int by = sy + (8 - barH);
            int col = (i < clamped) ? activeColor : BeyondDesktopTokens.DIVIDER;
            g.fill(bx, by, bx + 2, by + barH, col);
        }
    }

    /**
     * Minimal crisp {@code 5x7} geometric padlock glyph (zero emojis, zero Unicode).
     */
    private static void drawLockGlyph(GuiGraphicsExtractor g, int lx, int ly, int color) {
        // Shackle
        g.fill(lx + 1, ly, lx + 4, ly + 1, color);
        g.fill(lx + 1, ly + 1, lx + 2, ly + 3, color);
        g.fill(lx + 3, ly + 1, lx + 4, ly + 3, color);
        // Body
        g.fill(lx, ly + 3, lx + 5, ly + 7, color);
        g.fill(lx + 2, ly + 4, lx + 3, ly + 6, BeyondDesktopTokens.INPUT_BG);
    }

    private static void drawScrollbar(
            GuiGraphicsExtractor g,
            int sx,
            int sy,
            int sw,
            int sh,
            int scrollOffset,
            int totalH,
            boolean dragging
    ) {
        g.fill(sx, sy, sx + sw, sy + sh, BeyondDesktopTokens.INPUT_BG);
        int maxScroll = Math.max(1, totalH - sh);
        int thumbH = Math.min(sh, Math.max(14, (int) Math.round((double) sh * sh / Math.max(1, totalH))));
        int trackRange = Math.max(0, sh - thumbH);
        int thumbY = sy + (int) Math.round((double) scrollOffset * trackRange / maxScroll);
        g.fill(sx + 1, thumbY, sx + sw - 1, thumbY + thumbH,
                dragging ? BeyondDesktopTokens.BORDER_ACTIVE : BeyondDesktopTokens.BORDER);
    }

    // -------------------------------------------------------------------------
    // Input Handling
    // -------------------------------------------------------------------------

    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        int button = event.button();
        if (button != 0) {
            return false;
        }
        if (mx < this.x || mx >= this.x + this.width || my < this.y || my >= this.y + this.height) {
            clearFocus();
            return false;
        }

        // Sub-tab bar clicks
        if (my < this.y + SUBTAB_BAR_HEIGHT) {
            if (mx >= this.tab0X && mx < this.tab0X + this.tab0W) {
                setActiveSubTab(SubTab.ACCESS_POINTS);
                return true;
            }
            if (mx >= this.tab1X && mx < this.tab1X + this.tab1W) {
                setActiveSubTab(SubTab.NEARBY_WIFI);
                return true;
            }
            return true;
        }

        if (this.activeSubTab == SubTab.ACCESS_POINTS) {
            return handleAccessPointsClick(event, doubleClick);
        }
        return handleNearbyWifiClick(event, doubleClick);
    }

    private boolean handleAccessPointsClick(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();

        // Check EditBoxes first inside inspector
        if (this.inspector.isVisible() && this.selectedAp != null) {
            boolean inName = inRect(mx, my, this.ssidEditorNameBoxX, this.ssidEditorNameBoxY, this.ssidEditorNameBoxW, 13);
            boolean inPass = inRect(mx, my, this.ssidEditorPassBoxX, this.ssidEditorPassBoxY, this.ssidEditorPassBoxW, 13);
            if (this.ssidNameBox != null) {
                this.ssidNameBox.setFocused(inName);
                if (inName) {
                    if (this.ssidPassBox != null) {
                        this.ssidPassBox.setFocused(false);
                    }
                    return this.ssidNameBox.mouseClicked(event, doubleClick);
                }
            }
            if (this.ssidPassBox != null) {
                this.ssidPassBox.setFocused(inPass);
                if (inPass) {
                    if (this.ssidNameBox != null) {
                        this.ssidNameBox.setFocused(false);
                    }
                    return this.ssidPassBox.mouseClicked(event, doubleClick);
                }
            }
        }

        if (this.apTable.mouseClicked(event, doubleClick)) {
            return true;
        }

        AccessPointEntry ap = this.selectedAp;
        if (!this.inspector.isVisible() || ap == null) {
            return false;
        }

        // Inter-Dim Relay toggle
        if (ap.supportsDimRelay() && inRect(mx, my, this.relayBtnX, this.relayBtnY, this.relayBtnW, this.relayBtnH)) {
            if (this.listener != null) {
                this.listener.onToggleDimRelay(ap.apDeviceNodeId(), !ap.dimRelayEnabled());
            }
            return true;
        }

        // + ADD SSID button
        if (inRect(mx, my, this.addSsidBtnX, this.addSsidBtnY, this.addSsidBtnW, this.addSsidBtnH)) {
            beginAddSsidDraft(ap);
            return true;
        }

        // SSID list click (scrollbar drag, edit row, OR toggle ON/OFF badge)
        if (inRect(mx, my, this.inspBodyX + 1, this.ssidListY + 1, this.inspBodyW - 2, this.ssidListH - 2)) {
            int innerH = Math.max(0, this.ssidListH - 2);
            int totalH = this.cachedSsids.size() * SSID_ROW_HEIGHT;
            boolean needsScroll = totalH > innerH;
            int areaRight = this.inspBodyX + this.inspBodyW - 1 - (needsScroll ? SCROLLBAR_WIDTH : 0);
            if (needsScroll && mx >= areaRight) {
                this.draggingSsidScroll = true;
                this.scrollDragStartY = (int) Math.round(my);
                this.scrollDragStartOffset = this.ssidScroll;
                return true;
            }
            int relY = (int) Math.floor(my) - (this.ssidListY + 1) + this.ssidScroll;
            int idx = relY / SSID_ROW_HEIGHT;
            if (idx >= 0 && idx < this.cachedSsids.size()) {
                CachedSsidRow row = this.cachedSsids.get(idx);
                // Right-side ~30px is the ON/OFF toggle pill
                int toggleLeft = areaRight - 30;
                if (mx >= toggleLeft) {
                    if (this.listener != null) {
                        this.listener.onToggleSsidEnabled(ap.apDeviceNodeId(), row.entry.ssidId(), !row.entry.enabled());
                    }
                } else {
                    loadSsidIntoDraft(row.entry);
                }
                return true;
            }
        }

        // VLAN -/+ stepper
        if (inRect(mx, my, this.vlanDecBtnX, this.vlanDecBtnY, 13, 13)) {
            stepDraftVlan(event.hasShiftDown() ? -10 : -1);
            return true;
        }
        if (inRect(mx, my, this.vlanIncBtnX, this.vlanIncBtnY, 13, 13)) {
            stepDraftVlan(event.hasShiftDown() ? 10 : 1);
            return true;
        }

        // Mbps cap cycle
        if (inRect(mx, my, this.capBtnX, this.capBtnY, this.capBtnW, 13)) {
            cycleDraftCap(ap.maxMbps());
            return true;
        }

        // Enabled toggle
        if (inRect(mx, my, this.ssidEnBtnX, this.ssidEnBtnY, this.ssidEnBtnW, 13)) {
            this.draftEnabled = !this.draftEnabled;
            this.draftEnabledLabel = this.draftEnabled ? "ON" : "OFF";
            return true;
        }

        // SAVE SSID
        if (inRect(mx, my, this.ssidSaveBtnX, this.ssidSaveBtnY, this.ssidSaveBtnW, 13)) {
            submitDraftSsid(ap);
            return true;
        }

        // DELETE SSID
        if (this.editingSsidId >= 0 && inRect(mx, my, this.ssidDelBtnX, this.ssidDelBtnY, this.ssidDelBtnW, 13)) {
            int deletedId = this.editingSsidId;
            this.editingSsidId = -1;
            if (this.listener != null) {
                this.listener.onDeleteSsid(ap.apDeviceNodeId(), deletedId);
            }
            setFeedback("Deleted SSID", BeyondDesktopTokens.STATUS_WARN);
            return true;
        }

        return this.inspector.mouseClicked(event);
    }

    private boolean handleNearbyWifiClick(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();

        // Passcode EditBox focus
        boolean inPass = inRect(mx, my, this.scanPassBoxX, this.scanPassBoxY, this.scanPassBoxW, 12);
        if (this.connectPassBox != null) {
            this.connectPassBox.setFocused(inPass);
            if (inPass) {
                return this.connectPassBox.mouseClicked(event, doubleClick);
            }
        }

        // Active banner [DISCONNECT]
        if (this.viewModel.activeConnection().connected()
                && inRect(mx, my, this.bannerDiscBtnX, this.bannerDiscBtnY, this.bannerDiscBtnW, this.bannerDiscBtnH)) {
            if (this.listener != null) {
                this.listener.onDisconnectTerminal();
            }
            return true;
        }

        // [SCAN]
        if (inRect(mx, my, this.scanBtnX, this.scanBtnY, this.scanBtnW, 12)) {
            if (this.listener != null) {
                this.listener.onScanNearbyWifi();
            }
            setFeedback("Scanning...", BeyondDesktopTokens.STATUS_HIGH_SPEED);
            return true;
        }

        // Nearby Wi-Fi table
        if (inRect(mx, my, this.nearbyX, this.nearbyY, this.nearbyW, this.nearbyH)) {
            if (my < this.nearbyY + TABLE_HEADER_HEIGHT) {
                for (int c = 0; c < 4; c++) {
                    if (mx >= this.nearbyColX[c] && mx < this.nearbyColX[c] + this.nearbyColW[c]) {
                        if (this.nearbySortCol == c) {
                            this.nearbySortAsc = !this.nearbySortAsc;
                        } else {
                            this.nearbySortCol = c;
                            this.nearbySortAsc = (c != NEARBY_SORT_SIGNAL);
                        }
                        sortNearbyRows();
                        return true;
                    }
                }
                return true;
            }
            int bodyY = this.nearbyY + TABLE_HEADER_HEIGHT + 1;
            int bodyH = Math.max(0, this.nearbyH - TABLE_HEADER_HEIGHT - 2);
            int totalH = this.cachedNearby.size() * ROW_HEIGHT;
            if (totalH > bodyH && mx >= this.nearbyX + this.nearbyW - 1 - SCROLLBAR_WIDTH) {
                this.draggingNearbyScroll = true;
                this.scrollDragStartY = (int) Math.round(my);
                this.scrollDragStartOffset = this.nearbyScroll;
                return true;
            }
            int idx = ((int) Math.floor(my) - bodyY + this.nearbyScroll) / ROW_HEIGHT;
            if (idx >= 0 && idx < this.cachedNearby.size()) {
                CachedNearbyRow row = this.cachedNearby.get(idx);
                this.selectedNearbyEntryId = row.entry.entryId();
                boolean clickedConnect = !row.entry.connected()
                        && mx >= this.nearbyColX[5] && mx < this.nearbyColX[5] + this.nearbyColW[5];
                if (clickedConnect) {
                    attemptConnect(row.entry);
                }
                return true;
            }
            return true;
        }

        // Active Wireless Clients table
        if (inRect(mx, my, this.clientsX, this.clientsY, this.clientsW, this.clientsH)) {
            if (my < this.clientsY + TABLE_HEADER_HEIGHT) {
                for (int c = 0; c < 5; c++) {
                    if (mx >= this.clientColX[c] && mx < this.clientColX[c] + this.clientColW[c]) {
                        if (this.clientSortCol == c) {
                            this.clientSortAsc = !this.clientSortAsc;
                        } else {
                            this.clientSortCol = c;
                            this.clientSortAsc = (c != CLIENT_SORT_SIGNAL);
                        }
                        sortClientRows();
                        return true;
                    }
                }
                return true;
            }
            int bodyY = this.clientsY + TABLE_HEADER_HEIGHT + 1;
            int bodyH = Math.max(0, this.clientsH - TABLE_HEADER_HEIGHT - 2);
            int totalH = this.cachedClients.size() * ROW_HEIGHT;
            if (totalH > bodyH && mx >= this.clientsX + this.clientsW - 1 - SCROLLBAR_WIDTH) {
                this.draggingClientScroll = true;
                this.scrollDragStartY = (int) Math.round(my);
                this.scrollDragStartOffset = this.clientScroll;
                return true;
            }
            int idx = ((int) Math.floor(my) - bodyY + this.clientScroll) / ROW_HEIGHT;
            if (idx >= 0 && idx < this.cachedClients.size()) {
                CachedClientRow row = this.cachedClients.get(idx);
                this.selectedClientSessionId = row.entry.clientSessionId();
                if (mx >= this.clientColX[6] && mx < this.clientColX[6] + this.clientColW[6]) {
                    if (this.listener != null) {
                        this.listener.onDisconnectClient(row.entry.clientSessionId(), row.entry.apDeviceNodeId());
                    }
                }
                return true;
            }
            return true;
        }

        return false;
    }

    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        int dy = (int) Math.round(event.y()) - this.scrollDragStartY;
        if (this.activeSubTab == SubTab.ACCESS_POINTS) {
            if (this.draggingSsidScroll) {
                int bodyH = Math.max(1, this.ssidListH - 2);
                int totalH = this.cachedSsids.size() * SSID_ROW_HEIGHT;
                int maxScroll = Math.max(1, totalH - bodyH);
                int thumbH = Math.min(bodyH, Math.max(14, (int) Math.round((double) bodyH * bodyH / Math.max(1, totalH))));
                int track = Math.max(1, bodyH - thumbH);
                this.ssidScroll = clampInt(this.scrollDragStartOffset + (int) Math.round((double) dy * maxScroll / track), 0, maxScroll);
                return true;
            }
            return this.apTable.mouseDragged(event, dragX, dragY);
        }
        if (this.draggingNearbyScroll) {
            int bodyH = Math.max(1, this.nearbyH - TABLE_HEADER_HEIGHT - 2);
            int totalH = this.cachedNearby.size() * ROW_HEIGHT;
            int maxScroll = Math.max(1, totalH - bodyH);
            int thumbH = Math.min(bodyH, Math.max(14, (int) Math.round((double) bodyH * bodyH / Math.max(1, totalH))));
            int track = Math.max(1, bodyH - thumbH);
            this.nearbyScroll = clampInt(this.scrollDragStartOffset + (int) Math.round((double) dy * maxScroll / track), 0, maxScroll);
            return true;
        }
        if (this.draggingClientScroll) {
            int bodyH = Math.max(1, this.clientsH - TABLE_HEADER_HEIGHT - 2);
            int totalH = this.cachedClients.size() * ROW_HEIGHT;
            int maxScroll = Math.max(1, totalH - bodyH);
            int thumbH = Math.min(bodyH, Math.max(14, (int) Math.round((double) bodyH * bodyH / Math.max(1, totalH))));
            int track = Math.max(1, bodyH - thumbH);
            this.clientScroll = clampInt(this.scrollDragStartOffset + (int) Math.round((double) dy * maxScroll / track), 0, maxScroll);
            return true;
        }
        return false;
    }

    public boolean mouseReleased(MouseButtonEvent event) {
        boolean handled = this.apTable.mouseReleased(event);
        if (this.draggingSsidScroll) {
            this.draggingSsidScroll = false;
            handled = true;
        }
        if (this.draggingNearbyScroll) {
            this.draggingNearbyScroll = false;
            handled = true;
        }
        if (this.draggingClientScroll) {
            this.draggingClientScroll = false;
            handled = true;
        }
        return handled;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY == 0.0) {
            return false;
        }
        int step = (scrollY > 0.0) ? -(ROW_HEIGHT * 2) : (ROW_HEIGHT * 2);
        if (this.activeSubTab == SubTab.ACCESS_POINTS) {
            if (this.apTable.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
                return true;
            }
            if (inRect(mouseX, mouseY, this.inspBodyX, this.ssidListY, this.inspBodyW, this.ssidListH)) {
                this.ssidScroll += step;
                clampAllScrolls();
                return true;
            }
            return false;
        }
        if (inRect(mouseX, mouseY, this.nearbyX, this.nearbyY, this.nearbyW, this.nearbyH)) {
            this.nearbyScroll += step;
            clampAllScrolls();
            return true;
        }
        if (inRect(mouseX, mouseY, this.clientsX, this.clientsY, this.clientsW, this.clientsH)) {
            this.clientScroll += step;
            clampAllScrolls();
            return true;
        }
        return false;
    }

    public boolean keyPressed(KeyEvent event) {
        EditBox focused = findFocusedBox();
        if (focused == null) {
            return false;
        }
        if (event.isEscape()) {
            focused.setFocused(false);
            return true;
        }
        if (event.key() == KEY_TAB && this.activeSubTab == SubTab.ACCESS_POINTS
                && this.ssidNameBox != null && this.ssidPassBox != null) {
            if (focused == this.ssidNameBox) {
                this.ssidNameBox.setFocused(false);
                this.ssidPassBox.setFocused(true);
            } else {
                this.ssidPassBox.setFocused(false);
                this.ssidNameBox.setFocused(true);
            }
            return true;
        }
        if (event.key() == KEY_ENTER || event.key() == KEY_KP_ENTER) {
            if (focused == this.ssidNameBox || focused == this.ssidPassBox) {
                if (this.selectedAp != null) {
                    submitDraftSsid(this.selectedAp);
                }
                return true;
            }
            if (focused == this.connectPassBox) {
                CachedNearbyRow selected = findNearbyById(this.selectedNearbyEntryId);
                if (selected != null && !selected.entry.connected()) {
                    attemptConnect(selected.entry);
                }
                return true;
            }
        }
        return focused.keyPressed(event);
    }

    public boolean charTyped(CharacterEvent event) {
        EditBox focused = findFocusedBox();
        if (focused == null) {
            return false;
        }
        return focused.charTyped(event);
    }

    private @Nullable EditBox findFocusedBox() {
        if (this.ssidNameBox != null && this.ssidNameBox.visible && this.ssidNameBox.isFocused()) {
            return this.ssidNameBox;
        }
        if (this.ssidPassBox != null && this.ssidPassBox.visible && this.ssidPassBox.isFocused()) {
            return this.ssidPassBox;
        }
        if (this.connectPassBox != null && this.connectPassBox.visible && this.connectPassBox.isFocused()) {
            return this.connectPassBox;
        }
        return null;
    }

    // -------------------------------------------------------------------------
    // Actions & Draft Logic
    // -------------------------------------------------------------------------

    private void handleApRowClicked(long apId) {
        this.selectedApId = apId;
        refreshSelectedAp(true);
        this.textCacheDirty = true;
        if (this.listener != null) {
            this.listener.onSelectAccessPoint(apId);
        }
    }

    private void beginAddSsidDraft(AccessPointEntry ap) {
        this.editingSsidId = -1;
        this.draftSsidName = "";
        this.draftSsidPass = "";
        this.draftVlanId = firstAvailableVlan();
        this.draftMaxMbps = 0L;
        this.draftEnabled = true;
        syncDraftLabelsAndBoxes();
        if (this.ssidNameBox != null) {
            this.ssidNameBox.setFocused(true);
            if (this.ssidPassBox != null) {
                this.ssidPassBox.setFocused(false);
            }
        }
        if (ap.ssids().size() >= ap.maxSsids()) {
            setFeedback("Max SSIDs reached (" + ap.maxSsids() + ")", BeyondDesktopTokens.STATUS_WARN);
        } else {
            setFeedback("New SSID draft", BeyondDesktopTokens.TEXT_SECONDARY);
        }
    }

    private void loadSsidIntoDraft(SsidEntry entry) {
        this.editingSsidId = entry.ssidId();
        this.draftSsidName = entry.ssidName();
        this.draftSsidPass = entry.passcodeOptional();
        this.draftVlanId = entry.vlanId();
        this.draftMaxMbps = entry.maxBandwidthMbps();
        this.draftEnabled = entry.enabled();
        syncDraftLabelsAndBoxes();
        setFeedback("Editing " + entry.ssidName(), BeyondDesktopTokens.TEXT_SECONDARY);
    }

    private void syncDraftLabelsAndBoxes() {
        this.draftVlanLabel = "V" + this.draftVlanId;
        this.draftCapLabel = formatBandwidthCap(this.draftMaxMbps);
        this.draftEnabledLabel = this.draftEnabled ? "ON" : "OFF";
        if (this.ssidNameBox != null && !this.ssidNameBox.getValue().equals(this.draftSsidName)) {
            this.ssidNameBox.setValue(this.draftSsidName);
        }
        if (this.ssidPassBox != null && !this.ssidPassBox.getValue().equals(this.draftSsidPass)) {
            this.ssidPassBox.setValue(this.draftSsidPass);
        }
    }

    private void stepDraftVlan(int delta) {
        List<Integer> vlans = this.viewModel.availableVlans();
        if (!vlans.isEmpty()) {
            int curIdx = vlans.indexOf(this.draftVlanId);
            if (curIdx < 0) {
                this.draftVlanId = vlans.get(0);
            } else {
                int step = (delta > 0) ? 1 : -1;
                int nextIdx = Math.floorMod(curIdx + step, vlans.size());
                this.draftVlanId = clampInt(vlans.get(nextIdx), 1, 4094);
            }
        } else {
            this.draftVlanId = clampInt(this.draftVlanId + delta, 1, 4094);
        }
        this.draftVlanLabel = "V" + this.draftVlanId;
    }

    private void cycleDraftCap(long maxApMbps) {
        int curIdx = 0;
        for (int i = 0; i < BW_CAP_PRESETS.length; i++) {
            if (BW_CAP_PRESETS[i] == this.draftMaxMbps) {
                curIdx = i;
                break;
            }
        }
        for (int attempt = 1; attempt <= BW_CAP_PRESETS.length; attempt++) {
            int nextIdx = (curIdx + attempt) % BW_CAP_PRESETS.length;
            long candidate = BW_CAP_PRESETS[nextIdx];
            if (candidate == 0L || maxApMbps <= 0L || candidate <= maxApMbps) {
                this.draftMaxMbps = candidate;
                break;
            }
        }
        this.draftCapLabel = formatBandwidthCap(this.draftMaxMbps);
    }

    private void submitDraftSsid(AccessPointEntry ap) {
        String name = (this.ssidNameBox != null ? this.ssidNameBox.getValue() : this.draftSsidName).trim();
        String pass = (this.ssidPassBox != null ? this.ssidPassBox.getValue() : this.draftSsidPass);
        if (name.isEmpty()) {
            setFeedback("SSID name required", BeyondDesktopTokens.STATUS_ERROR);
            return;
        }
        if (this.editingSsidId < 0 && ap.ssids().size() >= ap.maxSsids()) {
            setFeedback("Max SSIDs reached (" + ap.maxSsids() + ")", BeyondDesktopTokens.STATUS_ERROR);
            return;
        }
        SsidEntry saved = new SsidEntry(
                this.editingSsidId,
                ap.apDeviceNodeId(),
                name,
                this.draftVlanId,
                this.draftMaxMbps,
                pass,
                this.draftEnabled
        );
        if (this.listener != null) {
            this.listener.onSaveSsid(ap.apDeviceNodeId(), saved);
        }
        setFeedback((this.editingSsidId < 0) ? ("Adding " + name) : ("Saved " + name), BeyondDesktopTokens.STATUS_ONLINE);
    }

    private void attemptConnect(NearbyWifiEntry target) {
        String pass = (this.connectPassBox != null ? this.connectPassBox.getValue() : this.connectPassText);
        if (target.requiresPasscode() && pass.isEmpty()) {
            setFeedback("Passcode required for " + target.ssidName(), BeyondDesktopTokens.STATUS_WARN);
            if (this.connectPassBox != null) {
                this.connectPassBox.setFocused(true);
            }
            return;
        }
        if (this.listener != null) {
            this.listener.onConnectWifi(target.apDeviceNodeId(), target.ssidId(), target.ssidName(), pass);
        }
        setFeedback("Connecting to " + target.ssidName(), BeyondDesktopTokens.STATUS_HIGH_SPEED);
    }

    private int firstAvailableVlan() {
        List<Integer> vlans = this.viewModel.availableVlans();
        if (!vlans.isEmpty()) {
            return clampInt(vlans.get(0), 1, 4094);
        }
        return 1;
    }

    private @Nullable CachedNearbyRow findNearbyById(long entryId) {
        for (int i = 0; i < this.cachedNearby.size(); i++) {
            CachedNearbyRow r = this.cachedNearby.get(i);
            if (r.entry.entryId() == entryId) {
                return r;
            }
        }
        return null;
    }

    // -------------------------------------------------------------------------
    // Layout & Pre-Cache Computation
    // -------------------------------------------------------------------------

    private void recomputeLayout() {
        // Sub-tab bar (at least 4px gap between tabs; compact labels below 440px).
        int tabGap = 4;
        this.compactSubTabs = this.width < 440;
        int badgeReserve = (this.width >= 260)
                ? ((this.cachedFont != null)
                        ? BeyondDesktopTokens.measureBadgeWidth(this.cachedFont, this.tabSummaryText) + 12
                        : 68)
                : 0;
        int availForTabs = Math.max(80, this.width - badgeReserve - tabGap - 4);
        this.tab0X = this.x;
        if (!this.compactSubTabs) {
            this.tab0W = Math.min(144, Math.max(88, availForTabs / 2));
            this.tab1W = Math.min(152, Math.max(92, availForTabs - this.tab0W));
        } else {
            this.tab0W = Math.min(118, Math.max(60, availForTabs / 2));
            this.tab1W = Math.min(126, Math.max(64, availForTabs - this.tab0W));
        }
        this.tab1X = this.tab0X + this.tab0W + tabGap;

        int bodyY = this.y + SUBTAB_BAR_HEIGHT;
        int bodyH = Math.max(0, this.height - SUBTAB_BAR_HEIGHT);

        // Sub-Tab 1: AP Table + Inspector Drawer
        int inspW = 0;
        if (this.width >= 310) {
            inspW = (this.width >= 560) ? 204 : Math.max(150, Math.min(182, (int) Math.round(this.width * 0.40)));
        }
        int apTableW = Math.max(0, this.width - inspW);
        this.apTable.setBounds(this.x, bodyY, apTableW, bodyH);
        this.inspector.setBounds(this.x + apTableW, bodyY, inspW, bodyH);

        DesktopViewportLayout.Rect inspBody = this.inspector.bodyRect();
        this.inspBodyX = inspBody.x();
        this.inspBodyY = inspBody.y();
        this.inspBodyW = inspBody.w();
        this.inspBodyH = inspBody.h();

        this.hwCardY = this.inspBodyY;
        this.hwCardH = (this.inspBodyH >= 175) ? 40 : 38;
        this.relayBtnX = this.inspBodyX + 4;
        this.relayBtnY = this.hwCardY + this.hwCardH - 13;
        this.relayBtnW = Math.max(40, this.inspBodyW - 8);
        this.relayBtnH = 11;

        this.ssidHeaderY = this.hwCardY + this.hwCardH + 4;
        this.addSsidBtnW = 36;
        this.addSsidBtnH = 12;
        this.addSsidBtnX = this.inspBodyX + Math.max(0, this.inspBodyW - this.addSsidBtnW);
        this.addSsidBtnY = this.ssidHeaderY;

        this.ssidEditorH = (this.inspBodyH >= 180) ? 76 : 66;
        this.ssidEditorY = this.inspBodyY + Math.max(0, this.inspBodyH - this.ssidEditorH);

        this.ssidListY = this.ssidHeaderY + 14;
        this.ssidListH = Math.max(0, (this.ssidEditorY - 4) - this.ssidListY);

        int edX = this.inspBodyX;
        int edW = this.inspBodyW;
        int labelColW = 30;
        this.ssidEditorNameBoxX = edX + labelColW;
        this.ssidEditorNameBoxY = this.ssidEditorY + 3;
        this.ssidEditorNameBoxW = Math.max(24, edW - labelColW - 4);
        this.ssidEditorPassBoxX = edX + labelColW;
        this.ssidEditorPassBoxY = this.ssidEditorY + 18;
        this.ssidEditorPassBoxW = Math.max(24, edW - labelColW - 4);

        int row3Y = this.ssidEditorY + 34;
        this.capBtnW = 36;
        this.capBtnX = edX + edW - 4 - this.capBtnW;
        this.capBtnY = row3Y;
        this.vlanDecBtnX = edX + 4;
        this.vlanDecBtnY = row3Y;
        int vlanSpan = Math.max(44, (this.capBtnX - 4) - this.vlanDecBtnX);
        this.vlanValX = this.vlanDecBtnX + 14;
        this.vlanValW = Math.max(16, vlanSpan - 28);
        this.vlanIncBtnX = this.vlanValX + this.vlanValW + 1;
        this.vlanIncBtnY = row3Y;

        int row4Y = this.ssidEditorY + 49;
        int innerW = Math.max(48, edW - 8);
        this.ssidEnBtnW = Math.max(26, (innerW - 6) / 3);
        this.ssidDelBtnW = Math.max(26, (innerW - 6) / 3);
        this.ssidSaveBtnW = Math.max(26, innerW - 6 - this.ssidEnBtnW - this.ssidDelBtnW);
        this.ssidEnBtnX = edX + 4;
        this.ssidEnBtnY = row4Y;
        this.ssidSaveBtnX = this.ssidEnBtnX + this.ssidEnBtnW + 3;
        this.ssidSaveBtnY = row4Y;
        this.ssidDelBtnX = this.ssidSaveBtnX + this.ssidSaveBtnW + 3;
        this.ssidDelBtnY = row4Y;

        // Sub-Tab 2: Active Banner + Scan Toolbar + Nearby & Clients Tables
        int pad = 4;
        this.bannerX = this.x + pad;
        this.bannerY = bodyY + pad;
        this.bannerW = Math.max(0, this.width - pad * 2);
        this.bannerH = BANNER_HEIGHT;
        this.bannerDiscBtnW = 62;
        this.bannerDiscBtnH = 13;
        this.bannerDiscBtnX = this.bannerX + this.bannerW - 5 - this.bannerDiscBtnW;
        this.bannerDiscBtnY = this.bannerY + (this.bannerH - this.bannerDiscBtnH) / 2;

        this.scanBarX = this.x + pad;
        this.scanBarY = this.bannerY + this.bannerH + 3;
        this.scanBarW = Math.max(0, this.width - pad * 2);
        this.scanBtnX = this.scanBarX + 4;
        this.scanBtnY = this.scanBarY + 3;
        this.scanBtnW = 42;
        this.scanPassBoxX = this.scanBtnX + this.scanBtnW + 36;
        this.scanPassBoxY = this.scanBarY + 3;
        this.scanPassBoxW = Math.min(140, Math.max(60, this.scanBarW - 150));
        this.scanCountX = this.scanPassBoxX + this.scanPassBoxW + 8;

        int tablesY = this.scanBarY + SCAN_TOOLBAR_HEIGHT + 3;
        int tablesH = Math.max(0, (this.y + this.height - pad) - tablesY);
        int tablesW = Math.max(0, this.width - pad * 2);
        if (this.width >= SIDE_BY_SIDE_BREAKPOINT) {
            int gap = 4;
            int leftW = (tablesW - gap) / 2 + 8;
            int rightW = Math.max(0, tablesW - gap - leftW);
            this.nearbyX = this.x + pad;
            this.nearbyY = tablesY;
            this.nearbyW = leftW;
            this.nearbyH = tablesH;
            this.clientsX = this.nearbyX + leftW + gap;
            this.clientsY = tablesY;
            this.clientsW = rightW;
            this.clientsH = tablesH;
        } else {
            int gap = 4;
            int topH = Math.max(0, (int) Math.round((tablesH - gap) * 0.54));
            int botH = Math.max(0, tablesH - gap - topH);
            this.nearbyX = this.x + pad;
            this.nearbyY = tablesY;
            this.nearbyW = tablesW;
            this.nearbyH = topH;
            this.clientsX = this.x + pad;
            this.clientsY = tablesY + topH + gap;
            this.clientsW = tablesW;
            this.clientsH = botH;
        }

        computeWeightedColumns(this.nearbyX + 1, Math.max(0, this.nearbyW - 2 - SCROLLBAR_WIDTH),
                new int[]{3, 2, 3, 2, 1, 2}, new int[]{42, 36, 56, 48, 24, 48},
                this.nearbyColX, this.nearbyColW);
        computeWeightedColumns(this.clientsX + 1, Math.max(0, this.clientsW - 2 - SCROLLBAR_WIDTH),
                new int[]{2, 2, 1, 2, 2, 2, 2}, new int[]{42, 38, 26, 48, 46, 36, 54},
                this.clientColX, this.clientColW);

        this.layoutDirty = false;
        this.textCacheDirty = true;
        clampAllScrolls();
    }

    private void syncWidgetVisibilityAndBounds() {
        boolean showApEditor = this.activeSubTab == SubTab.ACCESS_POINTS
                && this.inspector.isVisible() && this.selectedAp != null
                && this.ssidEditorWValid();
        if (this.ssidNameBox != null) {
            this.ssidNameBox.setVisible(showApEditor);
            this.ssidNameBox.active = showApEditor;
            this.ssidNameBox.setX(this.ssidEditorNameBoxX + 3);
            this.ssidNameBox.setY(this.ssidEditorNameBoxY + 3);
            this.ssidNameBox.setWidth(Math.max(8, this.ssidEditorNameBoxW - 6));
        }
        if (this.ssidPassBox != null) {
            this.ssidPassBox.setVisible(showApEditor);
            this.ssidPassBox.active = showApEditor;
            this.ssidPassBox.setX(this.ssidEditorPassBoxX + 3);
            this.ssidPassBox.setY(this.ssidEditorPassBoxY + 3);
            this.ssidPassBox.setWidth(Math.max(8, this.ssidEditorPassBoxW - 6));
        }
        boolean showScanPass = this.activeSubTab == SubTab.NEARBY_WIFI && this.scanPassBoxW >= 32;
        if (this.connectPassBox != null) {
            this.connectPassBox.setVisible(showScanPass);
            this.connectPassBox.active = showScanPass;
            this.connectPassBox.setX(this.scanPassBoxX + 3);
            this.connectPassBox.setY(this.scanPassBoxY + 2);
            this.connectPassBox.setWidth(Math.max(8, this.scanPassBoxW - 6));
        }
    }

    private boolean ssidEditorWValid() {
        return this.inspBodyW >= 60 && this.ssidEditorH >= 60;
    }

    private void rebuildApTableRows() {
        List<AccessPointEntry> aps = this.viewModel.accessPoints();
        List<EnterpriseDataTable.TableRow> rows = new ArrayList<>(aps.size());
        for (int i = 0; i < aps.size(); i++) {
            AccessPointEntry ap = aps.get(i);
            int statusCol = ap.online()
                    ? (ap.poePowered() ? BeyondDesktopTokens.STATUS_ONLINE : BeyondDesktopTokens.STATUS_WARN)
                    : BeyondDesktopTokens.STATUS_ERROR;
            EnterpriseDataTable.TableCell[] cells = new EnterpriseDataTable.TableCell[]{
                    EnterpriseDataTable.TableCell.text(ap.apName(), BeyondDesktopTokens.TEXT_PRIMARY),
                    EnterpriseDataTable.TableCell.text(ap.modelLabel(), BeyondDesktopTokens.TEXT_SECONDARY),
                    EnterpriseDataTable.TableCell.text(ap.ipAddress(), BeyondDesktopTokens.STATUS_L3),
                    EnterpriseDataTable.TableCell.text(ap.uplinkLabel(), BeyondDesktopTokens.STATUS_HIGH_SPEED),
                    EnterpriseDataTable.TableCell.text(ap.poeDrawFePerTick() + "FE",
                            ap.poePowered() ? BeyondDesktopTokens.STATUS_POE : BeyondDesktopTokens.STATUS_ERROR),
                    EnterpriseDataTable.TableCell.text(ap.rangeBlocks() + "m", BeyondDesktopTokens.TEXT_SECONDARY),
                    EnterpriseDataTable.TableCell.text(Integer.toString(ap.clientCount()), BeyondDesktopTokens.TEXT_PRIMARY),
                    EnterpriseDataTable.TableCell.badge(ap.statusLabel(), statusCol)
            };
            long[] sortKeys = new long[]{
                    0L, 0L, parseIpv4SortKey(ap.ipAddress()), 0L,
                    ap.poeDrawFePerTick(), ap.rangeBlocks(), ap.clientCount(), ap.online() ? 1L : 0L
            };
            rows.add(new EnterpriseDataTable.TableRow(ap.apDeviceNodeId(), cells, sortKeys));
        }
        this.apTable.setRows(rows);
    }

    private void refreshSelectedAp(boolean resetDraft) {
        List<AccessPointEntry> aps = this.viewModel.accessPoints();
        AccessPointEntry found = null;
        for (int i = 0; i < aps.size(); i++) {
            if (aps.get(i).apDeviceNodeId() == this.selectedApId) {
                found = aps.get(i);
                break;
            }
        }
        if (found == null && !aps.isEmpty()) {
            found = aps.get(0);
            this.selectedApId = found.apDeviceNodeId();
            this.apTable.clearSelection();
            this.apTable.selectRow(this.selectedApId, true);
            resetDraft = true;
        }
        this.selectedAp = found;
        this.cachedSsids.clear();

        if (found == null) {
            this.selectedApId = -1L;
            this.inspector.setHeaderTitle("NO AP SELECTED");
            this.inspector.setHeaderSubtitle("");
            this.hwLine1 = "";
            this.hwLine2 = "";
            this.hwPoeText = "";
            this.ssidCountHeader = "SSIDS (0/0)";
            syncWidgetVisibilityAndBounds();
            return;
        }

        this.inspector.setHeaderTitle(found.apName());
        this.inspector.setHeaderSubtitle(found.modelId());
        this.hwLine1 = found.modelId();
        this.hwLine2 = "RNG " + found.rangeBlocks() + "m | MAX " + formatBandwidthCap(found.maxMbps()) + " | " + found.maxSsids() + " SSID";
        this.hwPoeText = found.poeDrawFePerTick() + " FE/t";
        this.hwPoeColor = found.poePowered() ? BeyondDesktopTokens.STATUS_POE : BeyondDesktopTokens.STATUS_ERROR;
        this.relayBtnText = found.dimRelayEnabled() ? "INTER-DIM RELAY: ON" : "INTER-DIM RELAY: OFF";
        this.ssidCountHeader = "SSIDS (" + found.ssids().size() + "/" + found.maxSsids() + ")";

        for (int i = 0; i < found.ssids().size(); i++) {
            this.cachedSsids.add(new CachedSsidRow(found.ssids().get(i)));
        }

        if (resetDraft) {
            if (!found.ssids().isEmpty()) {
                loadSsidIntoDraft(found.ssids().get(0));
            } else {
                this.editingSsidId = -1;
                this.draftSsidName = "";
                this.draftSsidPass = "";
                this.draftVlanId = firstAvailableVlan();
                this.draftMaxMbps = 0L;
                this.draftEnabled = true;
                syncDraftLabelsAndBoxes();
            }
        } else if (this.editingSsidId >= 0) {
            boolean stillExists = false;
            for (int i = 0; i < found.ssids().size(); i++) {
                if (found.ssids().get(i).ssidId() == this.editingSsidId) {
                    stillExists = true;
                    break;
                }
            }
            if (!stillExists) {
                this.editingSsidId = -1;
            }
        }
        syncWidgetVisibilityAndBounds();
    }

    private void rebuildNearbyRows() {
        this.cachedNearby.clear();
        List<NearbyWifiEntry> list = this.viewModel.nearbyNetworks();
        for (int i = 0; i < list.size(); i++) {
            this.cachedNearby.add(new CachedNearbyRow(list.get(i)));
        }
        sortNearbyRows();
        this.scanCountText = list.size() + " FOUND";
    }

    private void sortNearbyRows() {
        final int col = this.nearbySortCol;
        final boolean asc = this.nearbySortAsc;
        this.cachedNearby.sort(new Comparator<CachedNearbyRow>() {
            @Override
            public int compare(CachedNearbyRow a, CachedNearbyRow b) {
                int cmp = switch (col) {
                    case NEARBY_SORT_AP -> a.entry.apName().compareToIgnoreCase(b.entry.apName());
                    case NEARBY_SORT_VLAN -> Integer.compare(a.entry.vlanId(), b.entry.vlanId());
                    case NEARBY_SORT_SIGNAL -> Integer.compare(a.entry.rssiDbm(), b.entry.rssiDbm());
                    default -> a.entry.ssidName().compareToIgnoreCase(b.entry.ssidName());
                };
                if (cmp == 0) {
                    cmp = Long.compare(a.entry.entryId(), b.entry.entryId());
                }
                return asc ? cmp : -cmp;
            }
        });
        this.textCacheDirty = true;
    }

    private void rebuildClientRows() {
        this.cachedClients.clear();
        List<WirelessClientEntry> list = this.viewModel.activeClients();
        for (int i = 0; i < list.size(); i++) {
            this.cachedClients.add(new CachedClientRow(list.get(i)));
        }
        sortClientRows();
    }

    private void sortClientRows() {
        final int col = this.clientSortCol;
        final boolean asc = this.clientSortAsc;
        this.cachedClients.sort(new Comparator<CachedClientRow>() {
            @Override
            public int compare(CachedClientRow a, CachedClientRow b) {
                int cmp = switch (col) {
                    case CLIENT_SORT_SSID -> a.entry.ssidName().compareToIgnoreCase(b.entry.ssidName());
                    case CLIENT_SORT_VLAN -> Integer.compare(a.entry.vlanId(), b.entry.vlanId());
                    case CLIENT_SORT_IP -> Long.compare(parseIpv4SortKey(a.entry.ipAddress()), parseIpv4SortKey(b.entry.ipAddress()));
                    case CLIENT_SORT_SIGNAL -> Integer.compare(a.entry.rssiDbm(), b.entry.rssiDbm());
                    default -> a.entry.clientName().compareToIgnoreCase(b.entry.clientName());
                };
                if (cmp == 0) {
                    cmp = Long.compare(a.entry.clientSessionId(), b.entry.clientSessionId());
                }
                return asc ? cmp : -cmp;
            }
        });
        this.textCacheDirty = true;
    }

    private void rebuildSummaryAndBannerCaches() {
        this.tabSummaryText = this.viewModel.accessPoints().size() + " AP | " + this.viewModel.activeClients().size() + " CLI";
        ActiveConnectionBanner b = this.viewModel.activeConnection();
        if (b.connected()) {
            this.bannerLine = b.ssidName() + " | " + b.ipAddress() + " | V" + b.vlanId();
            this.bannerMeta = "GW " + b.gateway() + " (" + b.apName() + ")";
            this.bannerRssi = b.rssiDbm() + "dBm";
            this.bannerRssiColor = signalColor(b.signalBars());
        } else {
            this.bannerLine = b.deviceName() + ": not associated";
            this.bannerMeta = "";
            this.bannerRssi = "";
            this.bannerRssiColor = BeyondDesktopTokens.TEXT_MUTED;
        }
    }

    private void setFeedback(String message, int color) {
        this.feedbackMessage = (message != null) ? message : "";
        this.feedbackColor = color;
        this.textCacheDirty = true;
    }

    private void rebuildTextCaches(Font font) {
        this.cachedFont = font;

        String rawTab0 = (!this.compactSubTabs && font.width(SubTab.ACCESS_POINTS.label()) + 10 <= this.tab0W)
                ? SubTab.ACCESS_POINTS.label()
                : SubTab.ACCESS_POINTS.compactLabel();
        String rawTab1 = (!this.compactSubTabs && font.width(SubTab.NEARBY_WIFI.label()) + 10 <= this.tab1W)
                ? SubTab.NEARBY_WIFI.label()
                : SubTab.NEARBY_WIFI.compactLabel();
        this.cachedTab0Label = clipText(font, rawTab0, Math.max(8, this.tab0W - 6));
        this.cachedTab1Label = clipText(font, rawTab1, Math.max(8, this.tab1W - 6));

        int poeReserve = font.width(this.hwPoeText) + 12;
        this.cachedHwLine1 = clipText(font, this.hwLine1, Math.max(24, this.inspBodyW - 8 - poeReserve));
        this.cachedHwLine2 = clipText(font, this.hwLine2, Math.max(24, this.inspBodyW - 8));
        String relaySource = (this.inspBodyW < 156 && this.relayBtnText.startsWith("INTER-"))
                ? this.relayBtnText.substring(6)
                : this.relayBtnText;
        this.cachedRelayBtnText = clipText(font, relaySource, Math.max(16, this.relayBtnW - 6));
        this.cachedDimRelayUnsupported = clipText(font, "DIM RELAY: N/A", Math.max(16, this.inspBodyW - 8));
        this.cachedSsidCountHeader = clipText(font, this.ssidCountHeader,
                Math.max(16, this.inspBodyW - this.addSsidBtnW - 8));

        int maxFeedbackW = (this.activeSubTab == SubTab.ACCESS_POINTS)
                ? Math.max(16, this.inspBodyW - 8)
                : Math.max(24, this.bannerW / 2);
        this.cachedFeedback = clipText(font, this.feedbackMessage, maxFeedbackW);

        this.cachedBannerLine = clipText(font, this.bannerLine, Math.max(24, this.bannerW - 140));
        this.cachedBannerMeta = clipText(font, this.bannerMeta, Math.max(16, this.bannerW / 3));

        this.cachedNearbyHeaders[0] = clipText(font, "SSID", Math.max(8, this.nearbyColW[0] - 6 - (this.nearbySortCol == NEARBY_SORT_SSID ? 7 : 0)));
        this.cachedNearbyHeaders[1] = clipText(font, "AP", Math.max(8, this.nearbyColW[1] - 6 - (this.nearbySortCol == NEARBY_SORT_AP ? 7 : 0)));
        this.cachedNearbyHeaders[2] = clipText(font, "VLAN / SUBNET", Math.max(8, this.nearbyColW[2] - 6 - (this.nearbySortCol == NEARBY_SORT_VLAN ? 7 : 0)));
        this.cachedNearbyHeaders[3] = clipText(font, "SIGNAL", Math.max(8, this.nearbyColW[3] - 6 - (this.nearbySortCol == NEARBY_SORT_SIGNAL ? 7 : 0)));
        this.cachedNearbyHeaders[4] = clipText(font, "PASS", Math.max(8, this.nearbyColW[4] - 6));
        this.cachedNearbyHeaders[5] = clipText(font, "ACTION", Math.max(8, this.nearbyColW[5] - 6));

        this.cachedClientHeaders[0] = clipText(font, "CLIENT", Math.max(8, this.clientColW[0] - 6 - (this.clientSortCol == CLIENT_SORT_NAME ? 7 : 0)));
        this.cachedClientHeaders[1] = clipText(font, "SSID", Math.max(8, this.clientColW[1] - 6 - (this.clientSortCol == CLIENT_SORT_SSID ? 7 : 0)));
        this.cachedClientHeaders[2] = clipText(font, "VLAN", Math.max(8, this.clientColW[2] - 6 - (this.clientSortCol == CLIENT_SORT_VLAN ? 7 : 0)));
        this.cachedClientHeaders[3] = clipText(font, "IP", Math.max(8, this.clientColW[3] - 6 - (this.clientSortCol == CLIENT_SORT_IP ? 7 : 0)));
        this.cachedClientHeaders[4] = clipText(font, "SIGNAL", Math.max(8, this.clientColW[4] - 6 - (this.clientSortCol == CLIENT_SORT_SIGNAL ? 7 : 0)));
        this.cachedClientHeaders[5] = clipText(font, "DIM", Math.max(8, this.clientColW[5] - 6));
        this.cachedClientHeaders[6] = clipText(font, "ACTION", Math.max(8, this.clientColW[6] - 6));

        int rowInnerW = Math.max(0, this.inspBodyW - 2);
        int ssidTotalH = this.cachedSsids.size() * SSID_ROW_HEIGHT;
        int ssidInnerH = Math.max(0, this.ssidListH - 2);
        int ssidAreaW = (ssidTotalH > ssidInnerH) ? Math.max(0, rowInnerW - SCROLLBAR_WIDTH) : rowInnerW;
        for (int i = 0; i < this.cachedSsids.size(); i++) {
            CachedSsidRow row = this.cachedSsids.get(i);
            int rightCursor = ssidAreaW - 2;
            int onW = BeyondDesktopTokens.measureBadgeWidth(font, row.onText);
            rightCursor -= (onW + 3);
            int passW = font.width(row.passText) + (row.hasPass ? 8 : 0);
            if (rightCursor - passW > 56) {
                rightCursor = (rightCursor - passW) - 4;
            }
            int capW = font.width(row.capText);
            if (rightCursor - capW > 44) {
                rightCursor -= (capW + 4);
            }
            int vlanW = font.width(row.vlanText);
            if (rightCursor - vlanW > 30) {
                rightCursor -= vlanW;
            }
            int maxSsidNameW = Math.max(8, rightCursor - 4 - 6);
            row.displayName = clipText(font, row.entry.ssidName(), maxSsidNameW);
        }

        int n0 = Math.max(12, this.nearbyColW[0] - 6);
        int n1 = Math.max(12, this.nearbyColW[1] - 6);
        int n2 = Math.max(12, this.nearbyColW[2] - 6);
        for (int i = 0; i < this.cachedNearby.size(); i++) {
            CachedNearbyRow row = this.cachedNearby.get(i);
            row.displaySsid = clipText(font, row.entry.ssidName(), n0);
            row.displayAp = clipText(font, row.entry.apName(), n1);
            row.displaySubnet = clipText(font, row.vlanSubnetRaw, n2);
        }

        int c0 = Math.max(12, this.clientColW[0] - 6);
        int c1 = Math.max(12, this.clientColW[1] - 6);
        int c3 = Math.max(12, this.clientColW[3] - 6);
        int c5 = Math.max(12, this.clientColW[5] - 6);
        for (int i = 0; i < this.cachedClients.size(); i++) {
            CachedClientRow row = this.cachedClients.get(i);
            row.displayClient = clipText(font, row.entry.clientName(), c0);
            row.displaySsid = clipText(font, row.entry.ssidName(), c1);
            row.displayIp = clipText(font, row.entry.ipAddress(), c3);
            row.displayDim = clipText(font, row.entry.dimensionLabel(), c5);
        }

        this.textCacheDirty = false;
    }

    private void clampAllScrolls() {
        int ssidBodyH = Math.max(0, this.ssidListH - 2);
        this.ssidScroll = clampInt(this.ssidScroll, 0, Math.max(0, this.cachedSsids.size() * SSID_ROW_HEIGHT - ssidBodyH));

        int nearbyBodyH = Math.max(0, this.nearbyH - TABLE_HEADER_HEIGHT - 2);
        this.nearbyScroll = clampInt(this.nearbyScroll, 0, Math.max(0, this.cachedNearby.size() * ROW_HEIGHT - nearbyBodyH));

        int clientBodyH = Math.max(0, this.clientsH - TABLE_HEADER_HEIGHT - 2);
        this.clientScroll = clampInt(this.clientScroll, 0, Math.max(0, this.cachedClients.size() * ROW_HEIGHT - clientBodyH));
    }

    // -------------------------------------------------------------------------
    // Pure Utility Helpers
    // -------------------------------------------------------------------------

    private static void computeWeightedColumns(
            int startX,
            int availW,
            int[] weights,
            int[] minWidths,
            int[] outX,
            int[] outW
    ) {
        int count = weights.length;
        int totalWeight = 0;
        int minSum = 0;
        for (int i = 0; i < count; i++) {
            totalWeight += weights[i];
            minSum += minWidths[i];
        }
        int assigned = 0;
        if (availW >= minSum && totalWeight > 0) {
            int extra = availW - minSum;
            for (int i = 0; i < count; i++) {
                int w = minWidths[i] + (int) (((long) extra * weights[i]) / totalWeight);
                outW[i] = w;
                assigned += w;
            }
        } else {
            for (int i = 0; i < count; i++) {
                int w = (totalWeight > 0) ? (int) (((long) availW * weights[i]) / totalWeight) : (availW / count);
                outW[i] = Math.max(0, w);
                assigned += outW[i];
            }
        }
        outW[count - 1] += (availW - assigned);
        int cx = startX;
        for (int i = 0; i < count; i++) {
            outX[i] = cx;
            cx += outW[i];
        }
    }

    private static String clipText(Font font, String text, int maxW) {
        if (text == null || text.isEmpty() || maxW <= 2) {
            return "";
        }
        return (font.width(text) <= maxW) ? text : font.plainSubstrByWidth(text, maxW);
    }

    private static boolean inRect(double mx, double my, int rx, int ry, int rw, int rh) {
        return rw > 0 && rh > 0 && mx >= rx && mx < rx + rw && my >= ry && my < ry + rh;
    }

    private static int clampInt(int value, int min, int max) {
        if (value < min) {
            return min;
        }
        if (value > max) {
            return max;
        }
        return value;
    }

    private static String safeTrim(@Nullable String value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? fallback : trimmed;
    }

    private static String defaultModelLabel(String modelId) {
        return switch (modelId) {
            case "ap_wifi6_1g" -> "Wi-Fi 6 1G";
            case "ap_wifi7_10g" -> "Wi-Fi 7 10G";
            case "ap_enterprise_25g" -> "Ent. 25G";
            default -> modelId;
        };
    }

    private static String formatBandwidthCap(long mbps) {
        if (mbps <= 0L) {
            return "UNL";
        }
        for (int i = 1; i < BW_CAP_PRESETS.length; i++) {
            if (BW_CAP_PRESETS[i] == mbps) {
                return BW_CAP_LABELS[i];
            }
        }
        if (mbps >= 1000L && mbps % 1000L == 0L) {
            return (mbps / 1000L) + "G";
        }
        return mbps + "M";
    }

    private static int signalColor(int bars) {
        return switch (bars) {
            case 4 -> BeyondDesktopTokens.STATUS_ONLINE;
            case 3 -> BeyondDesktopTokens.STATUS_HIGH_SPEED;
            case 2 -> BeyondDesktopTokens.STATUS_WARN;
            case 1 -> BeyondDesktopTokens.STATUS_ERROR;
            default -> BeyondDesktopTokens.TEXT_MUTED;
        };
    }

    private static long parseIpv4SortKey(String ip) {
        if (ip == null || ip.isEmpty()) {
            return 0L;
        }
        long result = 0L;
        int octet = 0;
        int parts = 0;
        for (int i = 0; i <= ip.length(); i++) {
            char c = (i < ip.length()) ? ip.charAt(i) : '.';
            if (c >= '0' && c <= '9') {
                octet = octet * 10 + (c - '0');
                if (octet > 255) {
                    return 0L;
                }
            } else if (c == '.' || c == '/') {
                result = (result << 8) | (octet & 0xFFL);
                octet = 0;
                parts++;
                if (c == '/' || parts == 4) {
                    break;
                }
            } else {
                return 0L;
            }
        }
        return (parts == 4) ? result : 0L;
    }
}
