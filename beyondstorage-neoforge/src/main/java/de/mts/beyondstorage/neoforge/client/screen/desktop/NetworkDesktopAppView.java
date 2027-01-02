package de.mts.beyondstorage.neoforge.client.screen.desktop;

import de.mts.beyondstorage.neoforge.client.ui.desktop.BeyondDesktopTokens;
import de.mts.beyondstorage.neoforge.client.ui.desktop.DesktopViewportLayout;
import de.mts.beyondstorage.neoforge.client.ui.desktop.EnterpriseDataTable;
import de.mts.beyondstorage.neoforge.client.ui.desktop.InteractiveTopologyCanvas;
import de.mts.beyondstorage.neoforge.client.ui.desktop.PortMatrixWidget;
import de.mts.beyondstorage.neoforge.client.ui.desktop.PropertyInspectorDrawer;
import de.mts.beyondstorage.neoforge.fabric.SwitchLinkCatalog;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * BeyondOS Network Desktop App view rendered inside {@code AppWindowFrame}'s content area.
 *
 * <p>Provides two top-level views:
 * <ol>
 *   <li>{@code TOPOLOGY & PATCHING}: Interactive 4-tier vector topology canvas docked above a
 *       hardware faceplate {@link PortMatrixWidget} for live point-to-point patching.</li>
 *   <li>{@code DEVICES & PORTS}: Full-width {@link EnterpriseDataTable} paired with a 3-tab
 *       {@link PropertyInspectorDrawer} ({@code PORT CONFIG}, {@code IP / LEASE}, {@code MAC / FDB}).</li>
 * </ol>
 *
 * <p>Uses self-contained view-model DTOs and a pluggable {@link Listener} callback interface so
 * this view compiles and tests independently of network payload classes. All labels, table cells,
 * and tooltip components are pre-cached outside {@link #render(GuiGraphicsExtractor, Font, int, int, float)}
 * (zero per-frame {@code String.format}, {@code Component.literal}, vanilla textures, or emojis).
 */
public final class NetworkDesktopAppView {
    public static final int SUB_TAB_TOPOLOGY = 0;
    public static final int SUB_TAB_DEVICES = 1;

    public static final int INSPECTOR_TAB_PORT = 0;
    public static final int INSPECTOR_TAB_IP = 1;
    public static final int INSPECTOR_TAB_FDB = 2;

    private static final int TOOLBAR_HEIGHT = 20;
    private static final int TOOLBAR_GAP = 3;
    private static final int TOOLBAR_BTN_H = 14;
    private static final int PANEL_GAP = 4;
    private static final int MIN_CANVAS_HEIGHT = 80;
    private static final int MIN_PORT_DOCK_HEIGHT = 48;
    private static final int MAX_PORT_DOCK_HEIGHT = 72;
    private static final int COMPACT_TOOLBAR_BREAKPOINT = 470;
    private static final int DEFAULT_INSPECTOR_WIDE_W = 192;
    private static final int DEFAULT_INSPECTOR_COMPACT_W = 154;
    private static final int MIN_DEVICES_TABLE_W = 180;
    private static final int PORT_CONFIG_SCROLL_MAX_EXTRA = 240;

    private static final int[] COMMON_VLANS = {1, 10, 20, 30, 40, 50, 100, 200};
    private static final String[] COMMON_VLAN_LABELS = {"1", "10", "20", "30", "40", "50", "100", "200"};
    private static final String[] LAG_LABELS = {
            "OFF", "LAG1", "LAG2", "LAG3", "LAG4", "LAG5", "LAG6", "LAG7", "LAG8"
    };
    private static final String[] VLAN_NUM_CACHE = buildVlanTable();
    private static final String[] PREFIX_NUM_CACHE = buildRangeTable(0, 32, "/");

    // Static toolbar and panel strings (zero render-time allocations).
    private static final String BTN_TOPO_FULL = "TOPOLOGY & PATCHING";
    private static final String BTN_TOPO_SHORT = "TOPO & PATCH";
    private static final String BTN_TOPO_ULTRA_SHORT = "TOPO";
    private static final String BTN_DEV_FULL = "DEVICES & PORTS";
    private static final String BTN_DEV_SHORT = "DEVICES";
    private static final String BTN_PATCH_FULL = "PATCH MODE";
    private static final String BTN_PATCH_SHORT = "PATCH";
    private static final String BTN_FIT_FULL = "FIT VIEW";
    private static final String BTN_FIT_SHORT = "FIT";
    private static final String BTN_VLAN_ALL_FULL = "VLAN: ALL";
    private static final String BTN_VLAN_ALL_SHORT = "V:ALL";
    private static final String BTN_AUTO_FULL = "AUTO-PATCH FREE SERVERS";
    private static final String BTN_AUTO_SHORT = "AUTO-PATCH";
    private static final String BTN_AUTO_ULTRA_SHORT = "AUTO";
    private static final String BTN_UNPATCH = "UNPATCH";
    private static final String BTN_DISCONNECT_PORT = "DISCONNECT PORT";

    private static final String LBL_NO_DEVICE = "Select a device";
    private static final String LBL_NO_PORT = "No ports available";
    private static final String LBL_ADMIN_UP = "ADMIN: UP";
    private static final String LBL_ADMIN_DOWN = "ADMIN: DOWN";
    private static final String LBL_MODE_ACCESS = "MODE: ACCESS";
    private static final String LBL_MODE_TRUNK = "MODE: TRUNK";
    private static final String LBL_VLAN_ACCESS = "ACCESS VLAN";
    private static final String LBL_VLAN_NATIVE = "NATIVE VLAN";
    private static final String LBL_ALLOWED_VLANS = "ALLOWED VLANS";
    private static final String LBL_ALL_VLANS = "ALL";
    private static final String LBL_LAG_GROUP = "LAG GROUP";
    private static final String LBL_POE_ON = "POE: ON";
    private static final String LBL_POE_OFF = "POE: OFF";
    private static final String LBL_POE_NA = "POE: N/A";
    private static final String LBL_MINUS = "-";
    private static final String LBL_PLUS = "+";
    private static final String LBL_PREV = "<";
    private static final String LBL_NEXT = ">";
    private static final String LBL_DHCP = "DHCP";
    private static final String LBL_STATIC = "STATIC IP";
    private static final String LBL_IP_ADDR = "IP ADDRESS";
    private static final String LBL_PREFIX = "PREFIX";
    private static final String LBL_GATEWAY = "GATEWAY";
    private static final String LBL_APPLY_STATIC = "SET STATIC IP";
    private static final String LBL_CLEAR_STATIC = "USE DHCP";
    private static final String LBL_CURRENT_LEASE = "ACTIVE LEASE";
    private static final String LBL_HINT_NO_PORT_SEL = "Select a port in Topology or use < / >";
    private static final String LBL_INVALID_IP = "Invalid IPv4 or prefix (1-30)";
    private static final String LBL_PORT_HEADER = "PORT";
    private static final String LBL_PEER_HEADER = "PEER";
    private static final String LBL_STATUS_HEADER = "STATE";
    private static final String LBL_SPEED_HEADER = "SPEED";
    private static final String LBL_STATIC_BADGE = "STATIC";
    private static final String LBL_DHCP_BADGE = "DHCP";
    private static final String LBL_DYNAMIC_BADGE = "DYN";
    private static final String LBL_STATIC_FDB_BADGE = "STAT";

    private static final List<String> INSPECTOR_TABS = List.of("PORT CONFIG", "IP / LEASE", "MAC / FDB");

    private static final List<EnterpriseDataTable.TableColumn> DEVICE_COLUMNS = List.of(
            new EnterpriseDataTable.TableColumn("name", "NAME", 3, 56, EnterpriseDataTable.Alignment.LEFT, true),
            new EnterpriseDataTable.TableColumn("role", "ROLE", 2, 38, EnterpriseDataTable.Alignment.CENTER, true),
            new EnterpriseDataTable.TableColumn("model", "MODEL", 2, 42, EnterpriseDataTable.Alignment.LEFT, true),
            new EnterpriseDataTable.TableColumn("ip", "IP / VLAN", 3, 58, EnterpriseDataTable.Alignment.LEFT, true),
            new EnterpriseDataTable.TableColumn("ports", "PORTS", 1, 30, EnterpriseDataTable.Alignment.CENTER, true),
            new EnterpriseDataTable.TableColumn("uplink", "UPLINK", 2, 38, EnterpriseDataTable.Alignment.LEFT, true),
            new EnterpriseDataTable.TableColumn("traffic", "TRAFFIC", 2, 42, EnterpriseDataTable.Alignment.RIGHT, true),
            new EnterpriseDataTable.TableColumn("hu", "HU", 1, 24, EnterpriseDataTable.Alignment.RIGHT, true),
            new EnterpriseDataTable.TableColumn("status", "STATUS", 2, 38, EnterpriseDataTable.Alignment.CENTER, true)
    );

    private static final List<EnterpriseDataTable.TableColumn> FDB_COLUMNS = List.of(
            new EnterpriseDataTable.TableColumn("mac", "MAC", 3, 54, EnterpriseDataTable.Alignment.LEFT, true),
            new EnterpriseDataTable.TableColumn("vlan", "VLAN", 1, 26, EnterpriseDataTable.Alignment.RIGHT, true),
            new EnterpriseDataTable.TableColumn("port", "PORT", 1, 26, EnterpriseDataTable.Alignment.CENTER, true),
            new EnterpriseDataTable.TableColumn("type", "TYPE", 1, 26, EnterpriseDataTable.Alignment.CENTER, true),
            new EnterpriseDataTable.TableColumn("age", "AGE", 1, 24, EnterpriseDataTable.Alignment.RIGHT, true)
    );

    // -------------------------------------------------------------------------
    // Self-contained View-Model DTOs & Pluggable Callback Listener
    // -------------------------------------------------------------------------

    public enum PortMode {
        ACCESS("ACCESS"),
        TRUNK("TRUNK");

        private final String label;

        PortMode(String label) {
            this.label = label;
        }

        public String label() {
            return this.label;
        }

        public PortMode toggled() {
            return this == ACCESS ? TRUNK : ACCESS;
        }
    }

    public record PortConfigView(
            int portIndex,
            String shortLabel,
            boolean isUplink,
            PortMatrixWidget.JackType jackType,
            PortMatrixWidget.PortState state,
            boolean adminUp,
            PortMode mode,
            int accessOrNativeVlan,
            boolean allowAllVlans,
            int[] allowedVlans,
            int lagGroup,
            boolean poeCapable,
            boolean poeEnabled,
            boolean poeActive,
            boolean poeExceeded,
            int poeWatts,
            long negotiatedMbps,
            long peerNodeId,
            int peerPortIndex,
            String peerSummary,
            String cachedTooltip
    ) {
        public PortConfigView {
            shortLabel = shortLabel == null ? "" : shortLabel;
            jackType = jackType == null ? PortMatrixWidget.JackType.RJ45 : jackType;
            state = state == null ? PortMatrixWidget.PortState.UNPATCHED : state;
            mode = mode == null ? PortMode.ACCESS : mode;
            allowedVlans = allowedVlans == null ? new int[0] : allowedVlans.clone();
            accessOrNativeVlan = clampInt(accessOrNativeVlan, 1, 4094);
            lagGroup = clampInt(lagGroup, 0, 8);
            peerSummary = peerSummary == null ? "" : peerSummary;
            cachedTooltip = cachedTooltip == null ? "" : cachedTooltip;
        }
    }

    public record DeviceView(
            long deviceNodeId,
            String name,
            String roleLabel,
            byte roleCode,
            int layerTier,
            String modelLabel,
            String ipAddress,
            int prefixLength,
            String gateway,
            boolean dhcpEnabled,
            int vlanId,
            String uplinkSummary,
            String trafficSummary,
            long trafficSortKey,
            int heatHu,
            boolean online,
            boolean poePowered,
            int accentColor,
            String cachedTooltip,
            List<PortConfigView> ports,
            int rackColumnIndex,
            long rackId,
            String rackGroupLabel,
            int displayBaseU
    ) {
        public DeviceView {
            name = name == null ? "" : name;
            roleLabel = roleLabel == null ? "" : roleLabel;
            modelLabel = modelLabel == null ? "" : modelLabel;
            ipAddress = ipAddress == null ? "" : ipAddress;
            prefixLength = clampInt(prefixLength, 0, 32);
            gateway = gateway == null ? "" : gateway;
            uplinkSummary = uplinkSummary == null ? "--" : uplinkSummary;
            trafficSummary = trafficSummary == null ? "0 Mbps" : trafficSummary;
            cachedTooltip = cachedTooltip == null ? "" : cachedTooltip;
            ports = ports == null ? List.of() : List.copyOf(ports);
            rackGroupLabel = (rackGroupLabel == null || rackGroupLabel.isBlank()) ? "PERIPHERALS" : rackGroupLabel;
        }

        public DeviceView(
                long deviceNodeId,
                String name,
                String roleLabel,
                byte roleCode,
                int layerTier,
                String modelLabel,
                String ipAddress,
                int prefixLength,
                String gateway,
                boolean dhcpEnabled,
                int vlanId,
                String uplinkSummary,
                String trafficSummary,
                long trafficSortKey,
                int heatHu,
                boolean online,
                boolean poePowered,
                int accentColor,
                String cachedTooltip,
                List<PortConfigView> ports,
                int rackColumnIndex,
                long rackId,
                String rackGroupLabel
        ) {
            this(deviceNodeId, name, roleLabel, roleCode, layerTier, modelLabel, ipAddress, prefixLength,
                    gateway, dhcpEnabled, vlanId, uplinkSummary, trafficSummary, trafficSortKey, heatHu,
                    online, poePowered, accentColor, cachedTooltip, ports, rackColumnIndex, rackId,
                    rackGroupLabel, -1);
        }

        public DeviceView(
                long deviceNodeId,
                String name,
                String roleLabel,
                byte roleCode,
                int layerTier,
                String modelLabel,
                String ipAddress,
                int prefixLength,
                String gateway,
                boolean dhcpEnabled,
                int vlanId,
                String uplinkSummary,
                String trafficSummary,
                long trafficSortKey,
                int heatHu,
                boolean online,
                boolean poePowered,
                int accentColor,
                String cachedTooltip,
                List<PortConfigView> ports
        ) {
            this(deviceNodeId, name, roleLabel, roleCode, layerTier, modelLabel, ipAddress, prefixLength,
                    gateway, dhcpEnabled, vlanId, uplinkSummary, trafficSummary, trafficSortKey, heatHu,
                    online, poePowered, accentColor, cachedTooltip, ports, -1, -1L, "PERIPHERALS", -1);
        }

        public int usedPortCount() {
            int used = 0;
            for (int i = 0; i < this.ports.size(); i++) {
                PortConfigView p = this.ports.get(i);
                if (p.peerNodeId() != -1L || !p.peerSummary().isEmpty()) {
                    used++;
                }
            }
            return used;
        }
    }

    public record LinkView(
            long linkId,
            long nodeA,
            int portA,
            long nodeB,
            int portB,
            long negotiatedMbps,
            int utilizationPct,
            boolean carriesPoe,
            boolean stpBlocked,
            boolean brokenL1,
            boolean lacpSuspended,
            int vlanId,
            String cachedLabel
    ) {
        public LinkView {
            cachedLabel = cachedLabel == null ? "" : cachedLabel;
        }
    }

    public record RackTrunkView(
            String rackGroupA,
            String rackGroupB,
            String cableLabel,
            long maxMbps,
            int usedStrands,
            int totalStrands,
            boolean optical,
            boolean copper,
            String cachedTooltip
    ) {
        public RackTrunkView {
            rackGroupA = rackGroupA == null ? "" : rackGroupA;
            rackGroupB = rackGroupB == null ? "" : rackGroupB;
            cableLabel = cableLabel == null ? "TRUNK" : cableLabel;
            cachedTooltip = cachedTooltip == null ? "" : cachedTooltip;
        }
    }

    public record MacFdbEntryView(
            long switchNodeId,
            String macAddress,
            int vlanId,
            int egressPortIndex,
            String egressPortLabel,
            boolean isStatic,
            int ageSeconds,
            String deviceHint
    ) {
        public MacFdbEntryView {
            macAddress = macAddress == null ? "" : macAddress;
            egressPortLabel = egressPortLabel == null ? "" : egressPortLabel;
            deviceHint = deviceHint == null ? "" : deviceHint;
        }
    }

    public record PortUpdateRequest(
            long deviceNodeId,
            int portIndex,
            boolean adminUp,
            PortMode mode,
            int accessOrNativeVlan,
            boolean allowAllVlans,
            int[] allowedVlans,
            int lagGroup,
            boolean poeEnabled
    ) {
        public PortUpdateRequest {
            mode = mode == null ? PortMode.ACCESS : mode;
            allowedVlans = allowedVlans == null ? new int[0] : allowedVlans.clone();
            accessOrNativeVlan = clampInt(accessOrNativeVlan, 1, 4094);
            lagGroup = clampInt(lagGroup, 0, 8);
        }
    }

    public record StaticIpRequest(
            long deviceNodeId,
            String ipAddress,
            int prefixLength,
            String gateway
    ) {
    }

    public record NetworkSnapshot(
            List<DeviceView> devices,
            List<LinkView> links,
            List<MacFdbEntryView> fdbEntries,
            List<RackTrunkView> rackTrunks
    ) {
        public NetworkSnapshot {
            devices = devices == null ? List.of() : List.copyOf(devices);
            links = links == null ? List.of() : List.copyOf(links);
            fdbEntries = fdbEntries == null ? List.of() : List.copyOf(fdbEntries);
            rackTrunks = rackTrunks == null ? List.of() : List.copyOf(rackTrunks);
        }

        public NetworkSnapshot(
                List<DeviceView> devices,
                List<LinkView> links,
                List<MacFdbEntryView> fdbEntries
        ) {
            this(devices, links, fdbEntries, List.of());
        }
    }

    public interface Listener {
        void onPatchPorts(long srcNodeId, int srcPort, long dstNodeId, int dstPort);

        void onUnpatchLink(long linkId);

        void onUnpatchPort(long nodeId, int portIndex);

        void onAutoPatchColumn(long selectedNodeId);

        void onUpdateSwitchPort(PortUpdateRequest update);

        void onSetStaticIp(StaticIpRequest request);

        void onClearStaticIp(long deviceNodeId);
    }

    // Minimal zero-alloc clickable flat button slot.
    private static final class FlatActionSlot {
        int x;
        int y;
        int w;
        int h;
        String label = "";
        boolean visible;
        boolean enabled = true;
        boolean active;
        int accentColor = BeyondDesktopTokens.BORDER_ACTIVE;
        int textColor = BeyondDesktopTokens.TEXT_PRIMARY;
        int fillColor = BeyondDesktopTokens.ELEVATED_BG;

        void set(int x, int y, int w, int h, String label, boolean visible, boolean enabled, boolean active, int accentColor) {
            this.x = x;
            this.y = y;
            this.w = Math.max(0, w);
            this.h = Math.max(0, h);
            this.label = label == null ? "" : label;
            this.visible = visible && this.w > 0 && this.h > 0;
            this.enabled = enabled;
            this.active = active;
            this.accentColor = accentColor;
            if (!this.enabled) {
                this.fillColor = BeyondDesktopTokens.INPUT_BG;
                this.textColor = BeyondDesktopTokens.TEXT_MUTED;
            } else if (this.active) {
                this.fillColor = BeyondDesktopTokens.withAlpha(accentColor, 0x36);
                this.textColor = BeyondDesktopTokens.TEXT_PRIMARY;
            } else {
                this.fillColor = BeyondDesktopTokens.ELEVATED_BG;
                this.textColor = BeyondDesktopTokens.TEXT_SECONDARY;
            }
        }

        boolean hit(double mx, double my) {
            return this.visible && this.enabled && mx >= this.x && mx < this.x + this.w && my >= this.y && my < this.y + this.h;
        }

        void render(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
            if (!this.visible) {
                return;
            }
            boolean hovered = this.enabled && mouseX >= this.x && mouseX < this.x + this.w && mouseY >= this.y && mouseY < this.y + this.h;
            int bg = this.fillColor;
            int border = this.active ? this.accentColor : (hovered ? BeyondDesktopTokens.BORDER_ACTIVE : BeyondDesktopTokens.BORDER);
            if (!this.enabled) {
                border = BeyondDesktopTokens.DIVIDER;
            } else if (hovered && !this.active) {
                bg = BeyondDesktopTokens.ROW_HOVER_BG;
            }
            g.fill(this.x, this.y, this.x + this.w, this.y + this.h, BeyondDesktopTokens.APP_CANVAS);
            g.fill(this.x, this.y, this.x + this.w, this.y + this.h, bg);
            g.outline(this.x, this.y, this.w, this.h, border);
            int lw = font.width(this.label);
            int tx = this.x + (this.w - lw) / 2;
            int ty = this.y + (this.h - 8) / 2;
            int tc = hovered && this.enabled ? BeyondDesktopTokens.TEXT_PRIMARY : this.textColor;
            g.text(font, this.label, tx, ty, tc, false);
        }
    }

    // -------------------------------------------------------------------------
    // Core sub-widgets
    // -------------------------------------------------------------------------

    private final InteractiveTopologyCanvas topologyCanvas = new InteractiveTopologyCanvas();
    private final PortMatrixWidget portMatrix = new PortMatrixWidget();
    private final EnterpriseDataTable devicesTable = new EnterpriseDataTable();
    private final EnterpriseDataTable fdbTable = new EnterpriseDataTable();
    private final PropertyInspectorDrawer inspector = new PropertyInspectorDrawer();

    // Bounds & tab state
    private DesktopViewportLayout.Rect bounds = new DesktopViewportLayout.Rect(0, 0, 0, 0);
    private DesktopViewportLayout.Rect toolbarRect = new DesktopViewportLayout.Rect(0, 0, 0, 0);
    private DesktopViewportLayout.Rect canvasRect = new DesktopViewportLayout.Rect(0, 0, 0, 0);
    private DesktopViewportLayout.Rect portDockRect = new DesktopViewportLayout.Rect(0, 0, 0, 0);
    private DesktopViewportLayout.Rect tableRect = new DesktopViewportLayout.Rect(0, 0, 0, 0);

    private int activeSubTab = SUB_TAB_TOPOLOGY;
    private boolean patchMode;
    private int inspectorScroll;
    private int inspectorContentHeight;

    // Model state
    private final List<DeviceView> devices = new ArrayList<>();
    private final Map<Long, DeviceView> deviceById = new HashMap<>();
    private final List<LinkView> links = new ArrayList<>();
    private final List<MacFdbEntryView> fdbEntries = new ArrayList<>();
    private final List<RackTrunkView> rackTrunks = new ArrayList<>();
    private final List<Integer> activeVlans = new ArrayList<>();
    private final List<String> activeVlanLabelsFull = new ArrayList<>();
    private final List<String> activeVlanLabelsShort = new ArrayList<>();
    private int selectedVlan;

    private long selectedDeviceId = -1L;
    private int selectedPortIndex = -1;
    private long selectedLinkId = -1L;
    private PortMatrixWidget.@Nullable PortSlot pendingPatchSource;
    private @Nullable Listener listener;

    // Pre-cached strings for zero-alloc rendering
    private String statusBannerText = "";
    private int statusBannerColor = BeyondDesktopTokens.TEXT_SECONDARY;
    private String cachedPendingPatchText = "";
    private String cachedDeviceSubtitle = LBL_NO_DEVICE;
    private String cachedPortTitle = LBL_NO_PORT;
    private String cachedPortPeerLine = "";
    private String cachedPortSpeedLine = "";
    private String cachedPortStateBadge = "";
    private int cachedPortStateColor = BeyondDesktopTokens.TEXT_MUTED;
    private String cachedVlanValue = "1";
    private String cachedLagValue = LAG_LABELS[0];
    private String cachedLeaseSummary = "";
    private String cachedLeaseModeBadge = LBL_DHCP_BADGE;
    private int cachedLeaseModeColor = BeyondDesktopTokens.STATUS_L3;
    private String cachedIpLine = "";
    private String cachedPrefixLine = "";
    private String cachedGwLine = "";
    private boolean syncIpBoxes;
    private boolean draftUseStatic;
    private @Nullable Font cachedFont;

    // Toolbar buttons (7)
    private final FlatActionSlot btnTopo = new FlatActionSlot();
    private final FlatActionSlot btnDevices = new FlatActionSlot();
    private final FlatActionSlot btnPatchMode = new FlatActionSlot();
    private final FlatActionSlot btnFitView = new FlatActionSlot();
    private final FlatActionSlot btnVlanFilter = new FlatActionSlot();
    private final FlatActionSlot btnAutoPatch = new FlatActionSlot();
    private final FlatActionSlot btnUnpatch = new FlatActionSlot();
    private final FlatActionSlot[] toolbarSlots = {
            this.btnTopo, this.btnDevices, this.btnPatchMode, this.btnFitView,
            this.btnVlanFilter, this.btnAutoPatch, this.btnUnpatch
    };

    // Inspector Port Config buttons
    private final FlatActionSlot btnPortPrev = new FlatActionSlot();
    private final FlatActionSlot btnPortNext = new FlatActionSlot();
    private final FlatActionSlot btnAdminToggle = new FlatActionSlot();
    private final FlatActionSlot btnModeToggle = new FlatActionSlot();
    private final FlatActionSlot btnVlanMinus = new FlatActionSlot();
    private final FlatActionSlot btnVlanPlus = new FlatActionSlot();
    private final FlatActionSlot btnAllVlansToggle = new FlatActionSlot();
    private final FlatActionSlot[] btnVlanChips = new FlatActionSlot[COMMON_VLANS.length];
    private final FlatActionSlot btnLagMinus = new FlatActionSlot();
    private final FlatActionSlot btnLagPlus = new FlatActionSlot();
    private final FlatActionSlot btnPoeToggle = new FlatActionSlot();
    private final FlatActionSlot btnPortUnpatch = new FlatActionSlot();

    // Inspector IP / Lease buttons + EditBoxes
    private final FlatActionSlot btnLeaseDhcp = new FlatActionSlot();
    private final FlatActionSlot btnLeaseStatic = new FlatActionSlot();
    private final FlatActionSlot btnApplyStatic = new FlatActionSlot();
    private final FlatActionSlot btnClearStatic = new FlatActionSlot();

    private @Nullable EditBox ipEditBox;
    private @Nullable EditBox prefixEditBox;
    private @Nullable EditBox gatewayEditBox;

    // Cached inspector draw Y coordinates (relative to inspector body top, before scroll)
    private int ipModeLabelY;
    private int ipLeaseCardY;
    private int ipFieldIpY;
    private int ipFieldPrefixY;
    private int ipFieldGwY;
    private int portCardY;
    private int portVlanLabelY;
    private int portAllowedLabelY;
    private int portLagLabelY;

    public NetworkDesktopAppView() {
        this.activeVlans.add(0);
        this.activeVlanLabelsFull.add(BTN_VLAN_ALL_FULL);
        this.activeVlanLabelsShort.add(BTN_VLAN_ALL_SHORT);

        for (int i = 0; i < COMMON_VLANS.length; i++) {
            this.btnVlanChips[i] = new FlatActionSlot();
        }

        this.devicesTable.setColumns(DEVICE_COLUMNS);
        this.devicesTable.setEmptyMessage("No network devices discovered");
        this.devicesTable.setOnRowClick(this::selectDevice);

        this.fdbTable.setColumns(FDB_COLUMNS);
        this.fdbTable.setRowHeight(14);
        this.fdbTable.setEmptyMessage("No learned MAC entries");

        this.inspector.setTabs(INSPECTOR_TABS);
        this.inspector.setShowCloseButton(false);
        this.inspector.setHeaderTitle("DEVICE INSPECTOR");
        this.inspector.setOnTabChanged(idx -> {
            this.inspectorScroll = 0;
            updateEditBoxVisibility();
            layoutInspectorControls();
        });

        this.topologyCanvas.setOnNodeSelected(node -> {
            this.selectedLinkId = -1L;
            selectDevice(node.deviceNodeId());
        });
        this.topologyCanvas.setOnLinkSelected(link -> {
            this.selectedLinkId = link.linkId();
            refreshToolbarStates();
        });
        this.topologyCanvas.setOnLinkUnpatchRequested(link -> {
            if (this.listener != null) {
                this.selectedLinkId = -1L;
                this.topologyCanvas.clearSelection();
                this.listener.onUnpatchLink(link.linkId());
                setStatusMessage("Link disconnected", BeyondDesktopTokens.STATUS_WARN);
                refreshToolbarStates();
            }
        });
        this.portMatrix.setOnPortUnpatchRequested(slot -> {
            if (this.listener != null) {
                this.selectedDeviceId = slot.deviceNodeId();
                this.selectedPortIndex = slot.portIndex();
                this.selectedLinkId = -1L;
                this.listener.onUnpatchPort(slot.deviceNodeId(), slot.portIndex());
                setStatusMessage("Port disconnected", BeyondDesktopTokens.STATUS_WARN);
                refreshToolbarStates();
            }
        });
    }

    /**
     * Initializes MC {@link EditBox} controls for the {@code IP / LEASE} tab. Call once from the
     * hosting screen's {@code init()}.
     */
    public void init(Font font) {
        this.cachedFont = font;
        this.ipEditBox = createStyledEditBox(font, 15, "10.0.10.2");
        this.prefixEditBox = createStyledEditBox(font, 2, "24");
        this.gatewayEditBox = createStyledEditBox(font, 15, "10.0.10.1");
        syncIpEditBoxesFromSelected();
        layoutInspectorControls();
        updateEditBoxVisibility();
    }

    private static EditBox createStyledEditBox(Font font, int maxLen, String hint) {
        EditBox box = new EditBox(font, 0, 0, 80, 12, Component.literal(hint));
        box.setMaxLength(maxLen);
        box.setBordered(false);
        box.setTextColor(BeyondDesktopTokens.TEXT_PRIMARY);
        box.setTextColorUneditable(BeyondDesktopTokens.TEXT_MUTED);
        box.setHint(Component.literal(hint).withColor(BeyondDesktopTokens.TEXT_MUTED));
        box.setVisible(false);
        return box;
    }

    public void setListener(@Nullable Listener listener) {
        this.listener = listener;
    }

    public void setBounds(DesktopViewportLayout.Rect rect) {
        DesktopViewportLayout.Rect safe = (rect != null) ? rect : new DesktopViewportLayout.Rect(0, 0, 0, 0);
        if (!this.bounds.equals(safe)) {
            this.bounds = safe;
            recomputeLayout();
        }
    }

    public void setBounds(int x, int y, int w, int h) {
        setBounds(new DesktopViewportLayout.Rect(x, y, w, h));
    }

    public int getActiveSubTab() {
        return this.activeSubTab;
    }

    public void setActiveSubTab(int subTab) {
        int clamped = (subTab == SUB_TAB_DEVICES) ? SUB_TAB_DEVICES : SUB_TAB_TOPOLOGY;
        if (this.activeSubTab != clamped) {
            this.activeSubTab = clamped;
            this.inspectorScroll = 0;
            recomputeLayout();
            updateEditBoxVisibility();
            refreshToolbarStates();
        }
    }

    public boolean isPatchMode() {
        return this.patchMode;
    }

    public void setPatchMode(boolean active) {
        this.patchMode = active;
        this.portMatrix.setPatchModeActive(active);
        if (!active) {
            clearPendingPatchSource();
        }
        refreshToolbarStates();
    }

    public void setPendingPatchSource(PortMatrixWidget.@Nullable PortSlot slot) {
        this.pendingPatchSource = slot;
        this.portMatrix.setPendingPatchSource(slot);
        if (slot == null) {
            this.topologyCanvas.clearPendingPatchSource();
            this.cachedPendingPatchText = "";
        } else {
            this.topologyCanvas.setPendingPatchSource(slot.deviceNodeId());
            DeviceView dev = this.deviceById.get(slot.deviceNodeId());
            String devName = (dev != null && !dev.name().isEmpty()) ? dev.name() : ("#" + slot.deviceNodeId());
            PortConfigView port = findPort(dev, slot.portIndex());
            String pLbl = (port != null && !port.shortLabel().isEmpty()) ? port.shortLabel() : ("P" + (slot.portIndex() + 1));
            this.cachedPendingPatchText = "SRC: " + devName + ":" + pLbl;
        }
        refreshToolbarStates();
    }

    public void clearPendingPatchSource() {
        setPendingPatchSource(null);
    }

    public void setStatusMessage(@Nullable String message, int color) {
        this.statusBannerText = message == null ? "" : message;
        this.statusBannerColor = color;
    }

    public long getSelectedDeviceId() {
        return this.selectedDeviceId;
    }

    public int getSelectedPortIndex() {
        return this.selectedPortIndex;
    }

    public boolean isTextInputFocused() {
        if (this.activeSubTab != SUB_TAB_DEVICES || this.inspector.getActiveTabIndex() != INSPECTOR_TAB_IP) {
            return false;
        }
        return (this.ipEditBox != null && this.ipEditBox.isFocused())
                || (this.prefixEditBox != null && this.prefixEditBox.isFocused())
                || (this.gatewayEditBox != null && this.gatewayEditBox.isFocused());
    }

    public void setData(NetworkSnapshot snapshot) {
        if (snapshot == null) {
            setData(Collections.emptyList(), Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
            return;
        }
        setData(snapshot.devices(), snapshot.links(), snapshot.fdbEntries(), snapshot.rackTrunks());
    }

    public void setData(
            List<DeviceView> newDevices,
            List<LinkView> newLinks,
            List<MacFdbEntryView> newFdbEntries
    ) {
        setData(newDevices, newLinks, newFdbEntries, List.of());
    }

    public void setData(
            List<DeviceView> newDevices,
            List<LinkView> newLinks,
            List<MacFdbEntryView> newFdbEntries,
            List<RackTrunkView> newRackTrunks
    ) {
        this.devices.clear();
        this.deviceById.clear();
        if (newDevices != null) {
            for (int i = 0; i < newDevices.size(); i++) {
                DeviceView d = newDevices.get(i);
                if (d != null && !this.deviceById.containsKey(d.deviceNodeId())) {
                    this.devices.add(d);
                    this.deviceById.put(d.deviceNodeId(), d);
                }
            }
        }
        this.links.clear();
        if (newLinks != null) {
            this.links.addAll(newLinks);
        }
        this.fdbEntries.clear();
        if (newFdbEntries != null) {
            this.fdbEntries.addAll(newFdbEntries);
        }
        this.rackTrunks.clear();
        if (newRackTrunks != null) {
            for (int i = 0; i < newRackTrunks.size(); i++) {
                RackTrunkView t = newRackTrunks.get(i);
                if (t != null) {
                    this.rackTrunks.add(t);
                }
            }
        }

        rebuildActiveVlans();

        // Preserve selection if still valid, otherwise select highest-priority device
        // (Core Router -> Spine -> Leaf -> first device).
        if (!this.deviceById.containsKey(this.selectedDeviceId)) {
            this.selectedDeviceId = pickDefaultDeviceId();
            this.selectedPortIndex = -1;
            this.syncIpBoxes = true;
        }

        if (this.pendingPatchSource != null && !this.deviceById.containsKey(this.pendingPatchSource.deviceNodeId())) {
            clearPendingPatchSource();
        }

        rebuildTopologyData();
        rebuildDeviceTableRows();
        refreshSelectedDeviceState();
        refreshToolbarStates();
    }

    public void selectDevice(long deviceNodeId) {
        boolean changed = (this.selectedDeviceId != deviceNodeId);
        this.selectedDeviceId = deviceNodeId;
        this.topologyCanvas.setSelectedNodeId(deviceNodeId);
        this.devicesTable.selectRow(deviceNodeId, true);
        if (changed) {
            this.selectedPortIndex = -1;
            this.inspectorScroll = 0;
            this.syncIpBoxes = true;
        }
        refreshSelectedDeviceState();
        refreshToolbarStates();
    }

    public void fitTopologyView() {
        if (!this.canvasRect.isEmpty()) {
            this.topologyCanvas.fitToView(
                    this.canvasRect.x(), this.canvasRect.y(), this.canvasRect.w(), this.canvasRect.h()
            );
        }
    }

    public void setEditBoxesVisible(boolean visible) {
        if (visible) {
            updateEditBoxVisibility();
        } else {
            if (this.ipEditBox != null) {
                this.ipEditBox.setVisible(false);
                this.ipEditBox.setFocused(false);
            }
            if (this.prefixEditBox != null) {
                this.prefixEditBox.setVisible(false);
                this.prefixEditBox.setFocused(false);
            }
            if (this.gatewayEditBox != null) {
                this.gatewayEditBox.setVisible(false);
                this.gatewayEditBox.setFocused(false);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Rendering (zero allocations / zero String.format / zero Component.literal)
    // -------------------------------------------------------------------------

    public void render(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        render(g, font, mouseX, mouseY, 0.0f);
    }

    public void render(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY, float partialTick) {
        if (this.bounds.isEmpty()) {
            return;
        }
        if (this.cachedFont != font) {
            this.cachedFont = font;
            recomputeLayout();
        }

        g.fill(this.bounds.x(), this.bounds.y(), this.bounds.right(), this.bounds.bottom(), BeyondDesktopTokens.APP_CANVAS);
        renderToolbar(g, font, mouseX, mouseY);

        if (this.activeSubTab == SUB_TAB_TOPOLOGY) {
            renderTopologyTab(g, font, mouseX, mouseY);
        } else {
            renderDevicesTab(g, font, mouseX, mouseY, partialTick);
        }
    }

    public void renderTooltips(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        if (this.activeSubTab != SUB_TAB_TOPOLOGY) {
            return;
        }
        if (this.portDockRect.contains(mouseX, mouseY)) {
            this.portMatrix.renderTooltip(g, font, mouseX, mouseY);
        } else if (this.canvasRect.contains(mouseX, mouseY)) {
            this.topologyCanvas.renderTooltip(g, font, mouseX, mouseY);
        }
    }

    private void renderToolbar(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        DesktopViewportLayout.Rect tb = this.toolbarRect;
        g.fill(tb.x(), tb.y(), tb.right(), tb.bottom(), BeyondDesktopTokens.TITLEBAR_BG);
        BeyondDesktopTokens.drawDividerH(g, tb.x(), tb.bottom() - 1, tb.w(), BeyondDesktopTokens.BORDER);

        for (int i = 0; i < this.toolbarSlots.length; i++) {
            this.toolbarSlots[i].render(g, font, mouseX, mouseY);
        }

        // Right-aligned live status or pending patch source badge if room allows.
        String info = !this.cachedPendingPatchText.isEmpty() ? this.cachedPendingPatchText : this.statusBannerText;
        if (!info.isEmpty()) {
            int infoColor = !this.cachedPendingPatchText.isEmpty()
                    ? BeyondDesktopTokens.STATUS_HIGH_SPEED
                    : this.statusBannerColor;
            int minX = this.btnUnpatch.x + this.btnUnpatch.w + 6;
            int availW = tb.right() - 4 - minX;
            if (availW >= 40) {
                int tw = font.width(info);
                if (tw <= availW) {
                    g.text(font, info, tb.right() - 4 - tw, tb.y() + (tb.h() - 8) / 2, infoColor, false);
                }
            }
        }
    }

    private void renderTopologyTab(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        if (!this.canvasRect.isEmpty()) {
            this.topologyCanvas.render(
                    g, font,
                    this.canvasRect.x(), this.canvasRect.y(), this.canvasRect.w(), this.canvasRect.h(),
                    mouseX, mouseY
            );
        }
        if (!this.portDockRect.isEmpty()) {
            this.portMatrix.render(g, font, mouseX, mouseY);
        }
    }

    private void renderDevicesTab(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY, float partialTick) {
        if (!this.tableRect.isEmpty()) {
            this.devicesTable.render(g, font, mouseX, mouseY);
        }
        if (!this.inspector.isVisible()) {
            return;
        }
        this.inspector.renderFrame(g, font, mouseX, mouseY);
        int tab = this.inspector.getActiveTabIndex();
        if (tab == INSPECTOR_TAB_FDB) {
            DesktopViewportLayout.Rect body = this.inspector.bodyRect();
            this.fdbTable.setBounds(body);
            this.fdbTable.render(g, font, mouseX, mouseY);
            return;
        }

        this.inspector.beginBodyScissor(g);
        try {
            if (tab == INSPECTOR_TAB_PORT) {
                renderPortConfigBody(g, font, mouseX, mouseY);
            } else {
                renderIpLeaseBody(g, font, mouseX, mouseY, partialTick);
            }
        } finally {
            this.inspector.endBodyScissor(g);
        }
    }

    private void renderPortConfigBody(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        DesktopViewportLayout.Rect body = this.inspector.bodyRect();
        if (body.isEmpty()) {
            return;
        }
        DeviceView dev = getSelectedDevice();
        if (dev == null) {
            g.text(font, LBL_NO_DEVICE, body.x(), body.y() + 4, BeyondDesktopTokens.TEXT_MUTED, false);
            return;
        }
        if (dev.ports().isEmpty()) {
            g.text(font, LBL_NO_PORT, body.x(), body.y() + 4, BeyondDesktopTokens.TEXT_MUTED, false);
            return;
        }

        int scrollY = this.inspectorScroll;
        int x = body.x();
        int w = body.w();

        // Port selector header bar
        this.btnPortPrev.render(g, font, mouseX, mouseY);
        this.btnPortNext.render(g, font, mouseX, mouseY);
        int titleX = this.btnPortPrev.x + this.btnPortPrev.w + 4;
        int titleY = body.y() - scrollY + 3;
        g.text(font, this.cachedPortTitle, titleX, titleY, BeyondDesktopTokens.TEXT_PRIMARY, false);

        // Selected port summary card
        int cardY = this.portCardY - scrollY;
        BeyondDesktopTokens.drawFlatPanel(g, x, cardY, w, 26, BeyondDesktopTokens.INPUT_BG, BeyondDesktopTokens.BORDER);
        g.text(font, this.cachedPortSpeedLine, x + 4, cardY + 4, BeyondDesktopTokens.TEXT_SECONDARY, false);
        BeyondDesktopTokens.drawBadgeRight(g, font, x + w - 3, cardY + 3, this.cachedPortStateBadge, this.cachedPortStateColor);
        g.text(font, this.cachedPortPeerLine, x + 4, cardY + 15, BeyondDesktopTokens.TEXT_MUTED, false);

        // Quick-access [DISCONNECT PORT] directly below the summary card (no scrolling needed).
        this.btnPortUnpatch.render(g, font, mouseX, mouseY);

        this.btnAdminToggle.render(g, font, mouseX, mouseY);
        this.btnModeToggle.render(g, font, mouseX, mouseY);

        // Access / Native VLAN stepper
        PortConfigView port = getSelectedPort();
        String vlanLabel = (port != null && port.mode() == PortMode.TRUNK) ? LBL_VLAN_NATIVE : LBL_VLAN_ACCESS;
        g.text(font, vlanLabel, x, this.portVlanLabelY - scrollY, BeyondDesktopTokens.TEXT_MUTED, false);
        this.btnVlanMinus.render(g, font, mouseX, mouseY);
        this.btnVlanPlus.render(g, font, mouseX, mouseY);
        int valBoxX = this.btnVlanMinus.x + this.btnVlanMinus.w + 2;
        int valBoxW = Math.max(12, this.btnVlanPlus.x - valBoxX - 2);
        int valBoxY = this.btnVlanMinus.y;
        BeyondDesktopTokens.drawFlatPanel(g, valBoxX, valBoxY, valBoxW, TOOLBAR_BTN_H, BeyondDesktopTokens.INPUT_BG, BeyondDesktopTokens.BORDER);
        int vw = font.width(this.cachedVlanValue);
        g.text(font, this.cachedVlanValue, valBoxX + (valBoxW - vw) / 2, valBoxY + 3, BeyondDesktopTokens.TEXT_PRIMARY, false);

        // Allowed VLANs (active in TRUNK mode)
        g.text(font, LBL_ALLOWED_VLANS, x, this.portAllowedLabelY - scrollY, BeyondDesktopTokens.TEXT_MUTED, false);
        this.btnAllVlansToggle.render(g, font, mouseX, mouseY);
        for (int i = 0; i < this.btnVlanChips.length; i++) {
            this.btnVlanChips[i].render(g, font, mouseX, mouseY);
        }

        // LAG Group stepper
        g.text(font, LBL_LAG_GROUP, x, this.portLagLabelY - scrollY, BeyondDesktopTokens.TEXT_MUTED, false);
        this.btnLagMinus.render(g, font, mouseX, mouseY);
        this.btnLagPlus.render(g, font, mouseX, mouseY);
        int lagBoxX = this.btnLagMinus.x + this.btnLagMinus.w + 2;
        int lagBoxW = Math.max(12, this.btnLagPlus.x - lagBoxX - 2);
        int lagBoxY = this.btnLagMinus.y;
        BeyondDesktopTokens.drawFlatPanel(g, lagBoxX, lagBoxY, lagBoxW, TOOLBAR_BTN_H, BeyondDesktopTokens.INPUT_BG, BeyondDesktopTokens.BORDER);
        int lagW = font.width(this.cachedLagValue);
        g.text(font, this.cachedLagValue, lagBoxX + (lagBoxW - lagW) / 2, lagBoxY + 3, BeyondDesktopTokens.TEXT_PRIMARY, false);

        this.btnPoeToggle.render(g, font, mouseX, mouseY);

        if (port == null) {
            g.text(font, LBL_HINT_NO_PORT_SEL, x, body.bottom() - 10, BeyondDesktopTokens.TEXT_MUTED, false);
        }
    }

    private void renderIpLeaseBody(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY, float partialTick) {
        DesktopViewportLayout.Rect body = this.inspector.bodyRect();
        if (body.isEmpty()) {
            return;
        }
        DeviceView dev = getSelectedDevice();
        if (dev == null) {
            g.text(font, LBL_NO_DEVICE, body.x(), body.y() + 4, BeyondDesktopTokens.TEXT_MUTED, false);
            return;
        }

        int scrollY = this.inspectorScroll;
        int x = body.x();
        int w = body.w();

        g.text(font, LBL_CURRENT_LEASE, x, this.ipModeLabelY - scrollY, BeyondDesktopTokens.TEXT_MUTED, false);
        BeyondDesktopTokens.drawBadgeRight(g, font, x + w, this.ipModeLabelY - scrollY - 1,
                this.cachedLeaseModeBadge, this.cachedLeaseModeColor);

        int cardY = this.ipLeaseCardY - scrollY;
        BeyondDesktopTokens.drawFlatPanel(g, x, cardY, w, 34, BeyondDesktopTokens.INPUT_BG, BeyondDesktopTokens.BORDER);
        g.text(font, this.cachedIpLine, x + 4, cardY + 4, BeyondDesktopTokens.TEXT_PRIMARY, false);
        g.text(font, this.cachedPrefixLine, x + 4, cardY + 14, BeyondDesktopTokens.TEXT_SECONDARY, false);
        g.text(font, this.cachedGwLine, x + 4, cardY + 24, BeyondDesktopTokens.TEXT_SECONDARY, false);

        this.btnLeaseDhcp.render(g, font, mouseX, mouseY);
        this.btnLeaseStatic.render(g, font, mouseX, mouseY);

        g.text(font, LBL_IP_ADDR, x, this.ipFieldIpY - scrollY - 9, BeyondDesktopTokens.TEXT_MUTED, false);
        drawEditBoxShell(g, this.ipEditBox, x, this.ipFieldIpY - scrollY, w, mouseX, mouseY, partialTick);

        g.text(font, LBL_PREFIX, x, this.ipFieldPrefixY - scrollY - 9, BeyondDesktopTokens.TEXT_MUTED, false);
        drawEditBoxShell(g, this.prefixEditBox, x, this.ipFieldPrefixY - scrollY, Math.min(46, w), mouseX, mouseY, partialTick);

        g.text(font, LBL_GATEWAY, x, this.ipFieldGwY - scrollY - 9, BeyondDesktopTokens.TEXT_MUTED, false);
        drawEditBoxShell(g, this.gatewayEditBox, x, this.ipFieldGwY - scrollY, w, mouseX, mouseY, partialTick);

        this.btnApplyStatic.render(g, font, mouseX, mouseY);
        this.btnClearStatic.render(g, font, mouseX, mouseY);

        if (!this.statusBannerText.isEmpty()) {
            g.text(font, this.statusBannerText, x, this.btnClearStatic.y + this.btnClearStatic.h + 5, this.statusBannerColor, false);
        }
    }

    private static void drawEditBoxShell(
            GuiGraphicsExtractor g,
            @Nullable EditBox box,
            int x,
            int y,
            int w,
            int mouseX,
            int mouseY,
            float partialTick
    ) {
        if (box == null) {
            return;
        }
        int border = box.isFocused() ? BeyondDesktopTokens.BORDER_ACTIVE : BeyondDesktopTokens.BORDER;
        BeyondDesktopTokens.drawFlatPanel(g, x, y, w, 14, BeyondDesktopTokens.INPUT_BG, border);
        box.setX(x + 3);
        box.setY(y + 3);
        box.setWidth(Math.max(8, w - 6));
        box.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    // -------------------------------------------------------------------------
    // Input handling
    // -------------------------------------------------------------------------

    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return mouseClicked(event.x(), event.y(), event.button(), event.hasShiftDown(), doubleClick);
    }

    public boolean mouseClicked(double mx, double my, int button, boolean shiftDown, boolean doubleClick) {
        if (!this.bounds.contains(mx, my)) {
            return false;
        }

        // Toolbar buttons (left click)
        if (button == 0 && this.toolbarRect.contains(mx, my)) {
            if (this.btnTopo.hit(mx, my)) {
                setActiveSubTab(SUB_TAB_TOPOLOGY);
                return true;
            }
            if (this.btnDevices.hit(mx, my)) {
                setActiveSubTab(SUB_TAB_DEVICES);
                return true;
            }
            if (this.btnPatchMode.hit(mx, my)) {
                setPatchMode(!this.patchMode);
                return true;
            }
            if (this.btnFitView.hit(mx, my)) {
                if (this.activeSubTab == SUB_TAB_TOPOLOGY) {
                    fitTopologyView();
                }
                return true;
            }
            if (this.btnVlanFilter.hit(mx, my)) {
                cycleVlanFilter();
                return true;
            }
            if (this.btnAutoPatch.hit(mx, my)) {
                if (this.listener != null) {
                    this.listener.onAutoPatchColumn(this.selectedDeviceId);
                }
                return true;
            }
            if (this.btnUnpatch.hit(mx, my)) {
                triggerUnpatch();
                return true;
            }
            return true;
        }

        if (this.activeSubTab == SUB_TAB_TOPOLOGY) {
            if (this.portDockRect.contains(mx, my)) {
                PortMatrixWidget.PortSlot clicked = this.portMatrix.mouseClicked(mx, my, button);
                if (clicked != null) {
                    handlePortMatrixClick(clicked);
                }
                return true;
            }
            if (this.canvasRect.contains(mx, my)) {
                return this.topologyCanvas.mouseClicked(mx, my, button);
            }
            return false;
        }

        // Sub-Tab 2: DEVICES & PORTS
        if (this.inspector.isVisible() && this.inspector.bounds().contains(mx, my)) {
            if (this.inspector.mouseClicked(mx, my)) {
                return true;
            }
            int tab = this.inspector.getActiveTabIndex();
            if (tab == INSPECTOR_TAB_FDB) {
                return this.fdbTable.mouseClicked(mx, my, button, shiftDown, doubleClick);
            }
            if (button == 0 && this.inspector.bodyRect().contains(mx, my)) {
                if (tab == INSPECTOR_TAB_PORT) {
                    return handlePortConfigClick(mx, my, shiftDown);
                }
                if (tab == INSPECTOR_TAB_IP) {
                    return handleIpLeaseClick(mx, my);
                }
            }
            return true;
        }

        if (this.tableRect.contains(mx, my)) {
            clearIpBoxFocus();
            return this.devicesTable.mouseClicked(mx, my, button, shiftDown, doubleClick);
        }
        return false;
    }

    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        return mouseDragged(event.x(), event.y(), event.button(), dragX, dragY);
    }

    public boolean mouseDragged(double mx, double my, int button, double dragX, double dragY) {
        if (this.activeSubTab == SUB_TAB_TOPOLOGY) {
            if (this.portMatrix.mouseDragged(mx, my, button, dragX, dragY)) {
                return true;
            }
            return this.topologyCanvas.mouseDragged(mx, my, button, dragX, dragY);
        }
        if (this.devicesTable.mouseDragged(my)) {
            return true;
        }
        return this.fdbTable.mouseDragged(my);
    }

    public boolean mouseReleased(MouseButtonEvent event) {
        return mouseReleased(event.x(), event.y(), event.button());
    }

    public boolean mouseReleased(double mx, double my, int button) {
        boolean handled = false;
        this.portMatrix.mouseReleased(mx, my, button);
        if (this.topologyCanvas.mouseReleased(mx, my, button)) {
            handled = true;
        }
        if (this.devicesTable.mouseReleased()) {
            handled = true;
        }
        if (this.fdbTable.mouseReleased()) {
            handled = true;
        }
        return handled;
    }

    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (!this.bounds.contains(mx, my)) {
            return false;
        }
        if (this.activeSubTab == SUB_TAB_TOPOLOGY) {
            if (this.portDockRect.contains(mx, my)) {
                return this.portMatrix.mouseScrolled(mx, my, scrollX, scrollY);
            }
            if (this.canvasRect.contains(mx, my)) {
                return this.topologyCanvas.mouseScrolled(mx, my, scrollY);
            }
            return false;
        }
        if (this.inspector.isVisible() && this.inspector.bounds().contains(mx, my)) {
            int tab = this.inspector.getActiveTabIndex();
            if (tab == INSPECTOR_TAB_FDB) {
                return this.fdbTable.mouseScrolled(mx, my, scrollX, scrollY);
            }
            DesktopViewportLayout.Rect body = this.inspector.bodyRect();
            int maxScroll = Math.max(0, Math.min(PORT_CONFIG_SCROLL_MAX_EXTRA, this.inspectorContentHeight - body.h()));
            if (maxScroll > 0 && scrollY != 0.0) {
                this.inspectorScroll = clampInt(this.inspectorScroll + (scrollY > 0.0 ? -16 : 16), 0, maxScroll);
                layoutInspectorControls();
                return true;
            }
            return false;
        }
        return this.devicesTable.mouseScrolled(mx, my, scrollX, scrollY);
    }

    public boolean keyPressed(KeyEvent event) {
        if (event.isEscape() && this.patchMode) {
            setPatchMode(false);
            return true;
        }
        if (this.activeSubTab == SUB_TAB_DEVICES && this.inspector.getActiveTabIndex() == INSPECTOR_TAB_IP) {
            EditBox focused = getFocusedEditBox();
            if (focused != null) {
                if (event.isEscape()) {
                    focused.setFocused(false);
                    return true;
                }
                if (event.isConfirmation()) {
                    submitStaticIpFromBoxes();
                    return true;
                }
                return focused.keyPressed(event) || focused.canConsumeInput();
            }
        }
        if (!isTextInputFocused() && (event.key() == 261 || event.key() == 259)) {
            if (this.selectedLinkId != -1L || isSelectedPortPatched()) {
                triggerUnpatch();
                return true;
            }
        }
        return false;
    }

    public boolean charTyped(CharacterEvent event) {
        if (this.activeSubTab == SUB_TAB_DEVICES && this.inspector.getActiveTabIndex() == INSPECTOR_TAB_IP) {
            EditBox focused = getFocusedEditBox();
            if (focused != null) {
                return focused.charTyped(event);
            }
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Action handlers
    // -------------------------------------------------------------------------

    private void handlePortMatrixClick(PortMatrixWidget.PortSlot clicked) {
        this.selectedDeviceId = clicked.deviceNodeId();
        this.selectedPortIndex = clicked.portIndex();
        this.selectedLinkId = -1L;

        if (!this.patchMode) {
            this.portMatrix.setSelectedPort(clicked);
            refreshSelectedPortStrings();
            refreshToolbarStates();
            return;
        }

        if (this.pendingPatchSource == null) {
            setPendingPatchSource(clicked);
            setStatusMessage("Select destination port to patch", BeyondDesktopTokens.STATUS_HIGH_SPEED);
            return;
        }

        if (this.pendingPatchSource.deviceNodeId() == clicked.deviceNodeId()
                && this.pendingPatchSource.portIndex() == clicked.portIndex()) {
            clearPendingPatchSource();
            setStatusMessage("Patch source cleared", BeyondDesktopTokens.TEXT_SECONDARY);
            return;
        }

        PortMatrixWidget.PortSlot src = this.pendingPatchSource;
        clearPendingPatchSource();
        if (this.listener != null) {
            this.listener.onPatchPorts(src.deviceNodeId(), src.portIndex(), clicked.deviceNodeId(), clicked.portIndex());
        }
        setStatusMessage("Patch request sent", BeyondDesktopTokens.STATUS_ONLINE);
    }

    private void triggerUnpatch() {
        if (this.listener == null) {
            return;
        }
        if (this.selectedLinkId != -1L) {
            long linkId = this.selectedLinkId;
            this.selectedLinkId = -1L;
            this.topologyCanvas.clearSelection();
            this.listener.onUnpatchLink(linkId);
            setStatusMessage("Unpatch link sent", BeyondDesktopTokens.STATUS_WARN);
            return;
        }
        if (this.selectedDeviceId != -1L && this.selectedPortIndex >= 0) {
            this.listener.onUnpatchPort(this.selectedDeviceId, this.selectedPortIndex);
            setStatusMessage("Unpatch port sent", BeyondDesktopTokens.STATUS_WARN);
        }
    }

    private boolean handlePortConfigClick(double mx, double my, boolean shiftDown) {
        DeviceView dev = getSelectedDevice();
        if (dev == null || dev.ports().isEmpty()) {
            return true;
        }
        if (this.btnPortPrev.hit(mx, my)) {
            cycleSelectedPort(-1);
            return true;
        }
        if (this.btnPortNext.hit(mx, my)) {
            cycleSelectedPort(1);
            return true;
        }
        PortConfigView port = getSelectedPort();
        if (port == null) {
            return true;
        }

        if (this.btnAdminToggle.hit(mx, my)) {
            emitPortUpdate(dev.deviceNodeId(), port, !port.adminUp(), port.mode(),
                    port.accessOrNativeVlan(), port.allowAllVlans(), port.allowedVlans(), port.lagGroup(), port.poeEnabled());
            return true;
        }
        if (this.btnModeToggle.hit(mx, my)) {
            emitPortUpdate(dev.deviceNodeId(), port, port.adminUp(), port.mode().toggled(),
                    port.accessOrNativeVlan(), port.allowAllVlans(), port.allowedVlans(), port.lagGroup(), port.poeEnabled());
            return true;
        }
        if (this.btnVlanMinus.hit(mx, my)) {
            int step = shiftDown ? 10 : 1;
            int nextVlan = clampInt(port.accessOrNativeVlan() - step, 1, 4094);
            emitPortUpdate(dev.deviceNodeId(), port, port.adminUp(), port.mode(),
                    nextVlan, port.allowAllVlans(), port.allowedVlans(), port.lagGroup(), port.poeEnabled());
            return true;
        }
        if (this.btnVlanPlus.hit(mx, my)) {
            int step = shiftDown ? 10 : 1;
            int nextVlan = clampInt(port.accessOrNativeVlan() + step, 1, 4094);
            emitPortUpdate(dev.deviceNodeId(), port, port.adminUp(), port.mode(),
                    nextVlan, port.allowAllVlans(), port.allowedVlans(), port.lagGroup(), port.poeEnabled());
            return true;
        }
        if (this.btnAllVlansToggle.hit(mx, my)) {
            emitPortUpdate(dev.deviceNodeId(), port, port.adminUp(), port.mode(),
                    port.accessOrNativeVlan(), !port.allowAllVlans(), port.allowedVlans(), port.lagGroup(), port.poeEnabled());
            return true;
        }
        for (int i = 0; i < this.btnVlanChips.length; i++) {
            if (this.btnVlanChips[i].hit(mx, my)) {
                int[] nextAllowed = toggleInt(port.allowedVlans(), COMMON_VLANS[i]);
                emitPortUpdate(dev.deviceNodeId(), port, port.adminUp(), port.mode(),
                        port.accessOrNativeVlan(), false, nextAllowed, port.lagGroup(), port.poeEnabled());
                return true;
            }
        }
        if (this.btnLagMinus.hit(mx, my)) {
            int nextLag = clampInt(port.lagGroup() - 1, 0, 8);
            emitPortUpdate(dev.deviceNodeId(), port, port.adminUp(), port.mode(),
                    port.accessOrNativeVlan(), port.allowAllVlans(), port.allowedVlans(), nextLag, port.poeEnabled());
            return true;
        }
        if (this.btnLagPlus.hit(mx, my)) {
            int nextLag = clampInt(port.lagGroup() + 1, 0, 8);
            emitPortUpdate(dev.deviceNodeId(), port, port.adminUp(), port.mode(),
                    port.accessOrNativeVlan(), port.allowAllVlans(), port.allowedVlans(), nextLag, port.poeEnabled());
            return true;
        }
        if (this.btnPoeToggle.hit(mx, my)) {
            emitPortUpdate(dev.deviceNodeId(), port, port.adminUp(), port.mode(),
                    port.accessOrNativeVlan(), port.allowAllVlans(), port.allowedVlans(), port.lagGroup(), !port.poeEnabled());
            return true;
        }
        if (this.btnPortUnpatch.hit(mx, my)) {
            if (this.listener != null) {
                this.listener.onUnpatchPort(dev.deviceNodeId(), port.portIndex());
            }
            return true;
        }
        return true;
    }

    private void emitPortUpdate(
            long deviceNodeId,
            PortConfigView current,
            boolean adminUp,
            PortMode mode,
            int accessOrNativeVlan,
            boolean allowAllVlans,
            int[] allowedVlans,
            int lagGroup,
            boolean poeEnabled
    ) {
        if (this.listener != null) {
            this.listener.onUpdateSwitchPort(new PortUpdateRequest(
                    deviceNodeId, current.portIndex(), adminUp, mode,
                    accessOrNativeVlan, allowAllVlans, allowedVlans, lagGroup, poeEnabled
            ));
        }
        // Optimistically reflect local edit so rapid clicking feels instantaneous.
        DeviceView dev = this.deviceById.get(deviceNodeId);
        if (dev != null) {
            List<PortConfigView> updatedPorts = new ArrayList<>(dev.ports().size());
            for (int i = 0; i < dev.ports().size(); i++) {
                PortConfigView p = dev.ports().get(i);
                if (p.portIndex() == current.portIndex()) {
                    PortMatrixWidget.PortState nextState = !adminUp ? PortMatrixWidget.PortState.ADMIN_DOWN : p.state();
                    updatedPorts.add(new PortConfigView(
                            p.portIndex(), p.shortLabel(), p.isUplink(), p.jackType(), nextState,
                            adminUp, mode, accessOrNativeVlan, allowAllVlans, allowedVlans,
                            lagGroup, p.poeCapable(), poeEnabled, p.poeActive() && poeEnabled,
                            p.poeExceeded(), p.poeWatts(), p.negotiatedMbps(),
                            p.peerNodeId(), p.peerPortIndex(), p.peerSummary(), p.cachedTooltip()
                    ));
                } else {
                    updatedPorts.add(p);
                }
            }
            DeviceView updatedDev = new DeviceView(
                    dev.deviceNodeId(), dev.name(), dev.roleLabel(), dev.roleCode(), dev.layerTier(),
                    dev.modelLabel(), dev.ipAddress(), dev.prefixLength(), dev.gateway(),
                    dev.dhcpEnabled(), dev.vlanId(), dev.uplinkSummary(), dev.trafficSummary(),
                    dev.trafficSortKey(), dev.heatHu(), dev.online(), dev.poePowered(),
                    dev.accentColor(), dev.cachedTooltip(), updatedPorts,
                    dev.rackColumnIndex(), dev.rackId(), dev.rackGroupLabel(), dev.displayBaseU()
            );
            this.deviceById.put(deviceNodeId, updatedDev);
            for (int i = 0; i < this.devices.size(); i++) {
                if (this.devices.get(i).deviceNodeId() == deviceNodeId) {
                    this.devices.set(i, updatedDev);
                    break;
                }
            }
            refreshSelectedDeviceState();
        }
    }

    private boolean handleIpLeaseClick(double mx, double my) {
        if (this.btnLeaseDhcp.hit(mx, my)) {
            this.draftUseStatic = false;
            clearIpBoxFocus();
            if (this.listener != null && this.selectedDeviceId != -1L) {
                this.listener.onClearStaticIp(this.selectedDeviceId);
            }
            setStatusMessage("DHCP requested", BeyondDesktopTokens.STATUS_L3);
            layoutInspectorControls();
            return true;
        }
        if (this.btnLeaseStatic.hit(mx, my)) {
            this.draftUseStatic = true;
            layoutInspectorControls();
            return true;
        }
        if (this.btnApplyStatic.hit(mx, my)) {
            submitStaticIpFromBoxes();
            return true;
        }
        if (this.btnClearStatic.hit(mx, my)) {
            this.draftUseStatic = false;
            if (this.listener != null && this.selectedDeviceId != -1L) {
                this.listener.onClearStaticIp(this.selectedDeviceId);
            }
            setStatusMessage("Switched to DHCP", BeyondDesktopTokens.STATUS_L3);
            layoutInspectorControls();
            return true;
        }

        // Hit-test the EditBoxes directly.
        if (this.ipEditBox != null && hitEditBox(this.ipEditBox, mx, my)) {
            focusOnly(this.ipEditBox);
            return true;
        }
        if (this.prefixEditBox != null && hitEditBox(this.prefixEditBox, mx, my)) {
            focusOnly(this.prefixEditBox);
            return true;
        }
        if (this.gatewayEditBox != null && hitEditBox(this.gatewayEditBox, mx, my)) {
            focusOnly(this.gatewayEditBox);
            return true;
        }
        clearIpBoxFocus();
        return true;
    }

    private void submitStaticIpFromBoxes() {
        DeviceView dev = getSelectedDevice();
        if (dev == null || this.ipEditBox == null || this.prefixEditBox == null || this.gatewayEditBox == null) {
            return;
        }
        String ip = this.ipEditBox.getValue().trim();
        String gw = this.gatewayEditBox.getValue().trim();
        int prefix;
        try {
            prefix = Integer.parseInt(this.prefixEditBox.getValue().trim());
        } catch (NumberFormatException ex) {
            setStatusMessage(LBL_INVALID_IP, BeyondDesktopTokens.STATUS_ERROR);
            return;
        }
        if (!isValidIpv4(ip) || prefix < 1 || prefix > 30 || (!gw.isEmpty() && !isValidIpv4(gw))) {
            setStatusMessage(LBL_INVALID_IP, BeyondDesktopTokens.STATUS_ERROR);
            return;
        }
        this.draftUseStatic = true;
        if (this.listener != null) {
            this.listener.onSetStaticIp(new StaticIpRequest(dev.deviceNodeId(), ip, prefix, gw));
        }
        setStatusMessage("Static IP applied", BeyondDesktopTokens.STATUS_ONLINE);
        layoutInspectorControls();
    }

    private static boolean isValidIpv4(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        int dots = 0;
        int part = 0;
        int digits = 0;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '.') {
                if (digits == 0 || part > 255) {
                    return false;
                }
                dots++;
                part = 0;
                digits = 0;
            } else if (c >= '0' && c <= '9') {
                part = (part * 10) + (c - '0');
                digits++;
                if (digits > 3 || part > 255) {
                    return false;
                }
            } else {
                return false;
            }
        }
        return dots == 3 && digits > 0 && part <= 255;
    }

    private static boolean hitEditBox(EditBox box, double mx, double my) {
        return box.visible && mx >= box.getX() - 3 && mx < box.getX() + box.getWidth() + 3
                && my >= box.getY() - 3 && my < box.getY() + 11;
    }

    private void focusOnly(EditBox target) {
        if (this.ipEditBox != null) {
            this.ipEditBox.setFocused(this.ipEditBox == target);
        }
        if (this.prefixEditBox != null) {
            this.prefixEditBox.setFocused(this.prefixEditBox == target);
        }
        if (this.gatewayEditBox != null) {
            this.gatewayEditBox.setFocused(this.gatewayEditBox == target);
        }
    }

    private void clearIpBoxFocus() {
        if (this.ipEditBox != null) {
            this.ipEditBox.setFocused(false);
        }
        if (this.prefixEditBox != null) {
            this.prefixEditBox.setFocused(false);
        }
        if (this.gatewayEditBox != null) {
            this.gatewayEditBox.setFocused(false);
        }
    }

    private @Nullable EditBox getFocusedEditBox() {
        if (this.ipEditBox != null && this.ipEditBox.isFocused()) {
            return this.ipEditBox;
        }
        if (this.prefixEditBox != null && this.prefixEditBox.isFocused()) {
            return this.prefixEditBox;
        }
        if (this.gatewayEditBox != null && this.gatewayEditBox.isFocused()) {
            return this.gatewayEditBox;
        }
        return null;
    }

    // -------------------------------------------------------------------------
    // Layout & cache rebuilds (outside render)
    // -------------------------------------------------------------------------

    private void recomputeLayout() {
        DesktopViewportLayout.Rect b = this.bounds;
        if (b.isEmpty()) {
            this.toolbarRect = new DesktopViewportLayout.Rect(0, 0, 0, 0);
            this.canvasRect = new DesktopViewportLayout.Rect(0, 0, 0, 0);
            this.portDockRect = new DesktopViewportLayout.Rect(0, 0, 0, 0);
            this.tableRect = new DesktopViewportLayout.Rect(0, 0, 0, 0);
            this.inspector.setBounds(0, 0, 0, 0);
            updateEditBoxVisibility();
            return;
        }

        int tbH = Math.min(TOOLBAR_HEIGHT, b.h());
        this.toolbarRect = new DesktopViewportLayout.Rect(b.x(), b.y(), b.w(), tbH);
        recomputeToolbarLayout();

        int bodyY = b.y() + tbH + PANEL_GAP;
        int bodyH = Math.max(0, b.bottom() - bodyY);

        if (this.activeSubTab == SUB_TAB_TOPOLOGY) {
            int preferredDock = clampInt(this.portMatrix.getPreferredHeight(), MIN_PORT_DOCK_HEIGHT, MAX_PORT_DOCK_HEIGHT);
            int maxDock = Math.max(0, bodyH - MIN_CANVAS_HEIGHT - PANEL_GAP);
            int dockH = Math.min(preferredDock, maxDock);
            if (dockH < 36 && bodyH >= 100) {
                dockH = Math.min(48, bodyH / 3);
            }
            int canvasH = Math.max(0, bodyH - dockH - (dockH > 0 ? PANEL_GAP : 0));

            this.canvasRect = new DesktopViewportLayout.Rect(b.x(), bodyY, b.w(), canvasH);
            this.portDockRect = new DesktopViewportLayout.Rect(b.x(), bodyY + canvasH + PANEL_GAP, b.w(), dockH);
            this.topologyCanvas.setBounds(this.canvasRect.x(), this.canvasRect.y(), this.canvasRect.w(), this.canvasRect.h());
            this.portMatrix.setBounds(this.portDockRect.x(), this.portDockRect.y(), this.portDockRect.w(), this.portDockRect.h());
        } else {
            int desiredInspectorW = b.w() >= 540 ? DEFAULT_INSPECTOR_WIDE_W : DEFAULT_INSPECTOR_COMPACT_W;
            int inspectorW = (b.w() - desiredInspectorW - PANEL_GAP >= MIN_DEVICES_TABLE_W) ? desiredInspectorW : 0;
            int tableW = Math.max(0, b.w() - inspectorW - (inspectorW > 0 ? PANEL_GAP : 0));
            this.tableRect = new DesktopViewportLayout.Rect(b.x(), bodyY, tableW, bodyH);
            this.devicesTable.setBounds(this.tableRect);
            if (inspectorW > 0) {
                this.inspector.setBounds(b.x() + tableW + PANEL_GAP, bodyY, inspectorW, bodyH);
            } else {
                this.inspector.setBounds(0, 0, 0, 0);
            }
            this.fdbTable.setBounds(this.inspector.bodyRect());
            layoutInspectorControls();
        }
        updateEditBoxVisibility();
    }

    private void recomputeToolbarLayout() {
        DesktopViewportLayout.Rect tb = this.toolbarRect;
        boolean compact = tb.w() < COMPACT_TOOLBAR_BREAKPOINT;
        boolean ultraCompact = tb.w() < 360;
        int gap = ultraCompact ? 2 : TOOLBAR_GAP;
        int padX = ultraCompact ? 6 : 10;
        int curX = tb.x() + 4;
        int by = tb.y() + (tb.h() - TOOLBAR_BTN_H) / 2;

        String topoLbl = ultraCompact ? BTN_TOPO_ULTRA_SHORT : (compact ? BTN_TOPO_SHORT : BTN_TOPO_FULL);
        String devLbl = compact ? BTN_DEV_SHORT : BTN_DEV_FULL;
        String patchLbl = compact ? BTN_PATCH_SHORT : BTN_PATCH_FULL;
        String fitLbl = compact ? BTN_FIT_SHORT : BTN_FIT_FULL;
        String vlanLbl = currentVlanFilterLabel(compact);
        String autoLbl = ultraCompact ? BTN_AUTO_ULTRA_SHORT : (tb.w() >= 600 ? BTN_AUTO_FULL : BTN_AUTO_SHORT);

        int wTopo = measureBtnW(topoLbl, ultraCompact ? 30 : (compact ? 52 : 94), padX);
        int wDev = measureBtnW(devLbl, compact ? 40 : 76, padX);
        int wPatch = measureBtnW(patchLbl, compact ? 32 : 58, padX);
        int wFit = measureBtnW(fitLbl, compact ? 22 : 44, padX);
        int wVlan = measureBtnW(vlanLbl, compact ? 32 : 54, padX);
        int wAuto = measureBtnW(autoLbl, ultraCompact ? 28 : (tb.w() >= 600 ? 112 : 54), padX);
        int wUnpatch = measureBtnW(BTN_UNPATCH, compact ? 38 : 42, padX);

        this.btnTopo.set(curX, by, wTopo, TOOLBAR_BTN_H, topoLbl, true, true,
                this.activeSubTab == SUB_TAB_TOPOLOGY, BeyondDesktopTokens.BORDER_ACTIVE);
        curX += wTopo + gap;

        this.btnDevices.set(curX, by, wDev, TOOLBAR_BTN_H, devLbl, true, true,
                this.activeSubTab == SUB_TAB_DEVICES, BeyondDesktopTokens.BORDER_ACTIVE);
        curX += wDev + gap + (ultraCompact ? 0 : 2);

        this.btnPatchMode.set(curX, by, wPatch, TOOLBAR_BTN_H, patchLbl, true, true,
                this.patchMode, BeyondDesktopTokens.STATUS_HIGH_SPEED);
        curX += wPatch + gap;

        boolean fitEnabled = (this.activeSubTab == SUB_TAB_TOPOLOGY);
        this.btnFitView.set(curX, by, wFit, TOOLBAR_BTN_H, fitLbl, true, fitEnabled,
                false, BeyondDesktopTokens.BORDER_ACTIVE);
        curX += wFit + gap;

        boolean vlanEnabled = (this.activeSubTab == SUB_TAB_TOPOLOGY) && this.activeVlans.size() > 1;
        boolean vlanActive = this.selectedVlan > 0;
        this.btnVlanFilter.set(curX, by, wVlan, TOOLBAR_BTN_H, vlanLbl, true, vlanEnabled,
                vlanActive, BeyondDesktopTokens.STATUS_L3);
        curX += wVlan + gap;

        this.btnAutoPatch.set(curX, by, wAuto, TOOLBAR_BTN_H, autoLbl, true, true,
                false, BeyondDesktopTokens.STATUS_ONLINE);
        curX += wAuto + gap;

        boolean canUnpatch = (this.selectedLinkId != -1L) || isSelectedPortPatched();
        this.btnUnpatch.set(curX, by, wUnpatch, TOOLBAR_BTN_H, BTN_UNPATCH, true, canUnpatch,
                false, BeyondDesktopTokens.STATUS_WARN);
    }

    private void rebuildActiveVlans() {
        this.activeVlans.clear();
        this.activeVlanLabelsFull.clear();
        this.activeVlanLabelsShort.clear();
        this.activeVlans.add(0);
        this.activeVlanLabelsFull.add(BTN_VLAN_ALL_FULL);
        this.activeVlanLabelsShort.add(BTN_VLAN_ALL_SHORT);

        List<Integer> discovered = new ArrayList<>();
        for (int i = 0, n = this.devices.size(); i < n; i++) {
            int v = this.devices.get(i).vlanId();
            if (v > 0 && !discovered.contains(v)) {
                discovered.add(v);
            }
        }
        for (int i = 0, n = this.links.size(); i < n; i++) {
            int v = this.links.get(i).vlanId();
            if (v > 0 && !discovered.contains(v)) {
                discovered.add(v);
            }
        }
        Collections.sort(discovered);
        for (int i = 0, n = discovered.size(); i < n; i++) {
            int v = discovered.get(i);
            String vs = vlanString(v);
            this.activeVlans.add(v);
            this.activeVlanLabelsFull.add("VLAN: " + vs);
            this.activeVlanLabelsShort.add("V:" + vs);
        }

        if (!this.activeVlans.contains(this.selectedVlan)) {
            this.selectedVlan = 0;
        }
        this.topologyCanvas.setHighlightedVlan(this.selectedVlan);
    }

    private void cycleVlanFilter() {
        if (this.activeVlans.isEmpty()) {
            this.selectedVlan = 0;
            this.topologyCanvas.setHighlightedVlan(0);
            return;
        }
        int idx = this.activeVlans.indexOf(this.selectedVlan);
        int nextIdx = (idx + 1) % this.activeVlans.size();
        this.selectedVlan = this.activeVlans.get(nextIdx);
        this.topologyCanvas.setHighlightedVlan(this.selectedVlan);
        refreshToolbarStates();
    }

    private String currentVlanFilterLabel(boolean compact) {
        int idx = this.activeVlans.indexOf(this.selectedVlan);
        if (idx < 0 || idx >= this.activeVlanLabelsFull.size()) {
            idx = 0;
        }
        return compact ? this.activeVlanLabelsShort.get(idx) : this.activeVlanLabelsFull.get(idx);
    }

    private void refreshToolbarStates() {
        recomputeToolbarLayout();
    }

    private int measureBtnW(String label, int fallback, int padX) {
        if (this.cachedFont == null) {
            return fallback;
        }
        return this.cachedFont.width(label) + padX;
    }

    private void layoutInspectorControls() {
        DesktopViewportLayout.Rect body = this.inspector.bodyRect();
        if (body.isEmpty()) {
            return;
        }
        int x = body.x();
        int w = body.w();
        int scroll = this.inspectorScroll;
        int curY = body.y();

        // Tab 0: PORT CONFIG
        DeviceView dev = getSelectedDevice();
        PortConfigView port = getSelectedPort();
        boolean hasPorts = dev != null && !dev.ports().isEmpty();
        boolean hasPort = port != null;
        boolean isTrunk = hasPort && port.mode() == PortMode.TRUNK;

        this.btnPortPrev.set(x, curY - scroll, 14, TOOLBAR_BTN_H, LBL_PREV, true, hasPorts, false, BeyondDesktopTokens.BORDER_ACTIVE);
        this.btnPortNext.set(x + w - 14, curY - scroll, 14, TOOLBAR_BTN_H, LBL_NEXT, true, hasPorts, false, BeyondDesktopTokens.BORDER_ACTIVE);
        curY += TOOLBAR_BTN_H + 4;

        this.portCardY = curY;
        curY += 30;

        boolean patched = hasPort && (port.peerNodeId() != -1L || !port.peerSummary().isEmpty());
        if (patched) {
            this.btnPortUnpatch.set(x, curY - scroll, w, TOOLBAR_BTN_H, BTN_DISCONNECT_PORT,
                    true, true, true, BeyondDesktopTokens.STATUS_ERROR);
            curY += TOOLBAR_BTN_H + 5;
        } else {
            this.btnPortUnpatch.set(x, curY - scroll, 0, 0, BTN_DISCONNECT_PORT,
                    false, false, false, BeyondDesktopTokens.STATUS_ERROR);
        }

        int halfW = Math.max(20, (w - 3) / 2);
        int rightX = x + halfW + 3;
        int rightW = w - halfW - 3;

        boolean adminUp = hasPort && port.adminUp();
        this.btnAdminToggle.set(x, curY - scroll, halfW, TOOLBAR_BTN_H,
                adminUp ? LBL_ADMIN_UP : LBL_ADMIN_DOWN, true, hasPort, adminUp,
                adminUp ? BeyondDesktopTokens.STATUS_ONLINE : BeyondDesktopTokens.STATUS_ERROR);
        this.btnModeToggle.set(rightX, curY - scroll, rightW, TOOLBAR_BTN_H,
                isTrunk ? LBL_MODE_TRUNK : LBL_MODE_ACCESS, true, hasPort, isTrunk, BeyondDesktopTokens.STATUS_L3);
        curY += TOOLBAR_BTN_H + 6;

        this.portVlanLabelY = curY;
        curY += 9;
        this.btnVlanMinus.set(x, curY - scroll, 18, TOOLBAR_BTN_H, LBL_MINUS, true, hasPort, false, BeyondDesktopTokens.BORDER_ACTIVE);
        this.btnVlanPlus.set(x + w - 18, curY - scroll, 18, TOOLBAR_BTN_H, LBL_PLUS, true, hasPort, false, BeyondDesktopTokens.BORDER_ACTIVE);
        curY += TOOLBAR_BTN_H + 6;

        this.portAllowedLabelY = curY;
        curY += 9;
        boolean allowAll = hasPort && port.allowAllVlans();
        this.btnAllVlansToggle.set(x, curY - scroll, 30, 12, LBL_ALL_VLANS, true, hasPort && isTrunk,
                allowAll, BeyondDesktopTokens.STATUS_HIGH_SPEED);
        int chipX = x + 33;
        int chipY = curY;
        for (int i = 0; i < COMMON_VLANS.length; i++) {
            int cw = 22;
            if (chipX + cw > x + w) {
                chipX = x;
                chipY += 14;
            }
            boolean selected = hasPort && !allowAll && containsInt(port.allowedVlans(), COMMON_VLANS[i]);
            this.btnVlanChips[i].set(chipX, chipY - scroll, cw, 12, COMMON_VLAN_LABELS[i], true,
                    hasPort && isTrunk, selected, BeyondDesktopTokens.STATUS_L3);
            chipX += cw + 2;
        }
        curY = chipY + 18;

        this.portLagLabelY = curY;
        curY += 9;
        this.btnLagMinus.set(x, curY - scroll, 18, TOOLBAR_BTN_H, LBL_MINUS, true, hasPort, false, BeyondDesktopTokens.BORDER_ACTIVE);
        this.btnLagPlus.set(x + w - 18, curY - scroll, 18, TOOLBAR_BTN_H, LBL_PLUS, true, hasPort, false, BeyondDesktopTokens.BORDER_ACTIVE);
        curY += TOOLBAR_BTN_H + 6;

        boolean poeCap = hasPort && port.poeCapable();
        boolean poeOn = poeCap && port.poeEnabled();
        String poeLabel = !poeCap ? LBL_POE_NA : (poeOn ? LBL_POE_ON : LBL_POE_OFF);
        this.btnPoeToggle.set(x, curY - scroll, w, TOOLBAR_BTN_H, poeLabel, true, poeCap, poeOn, BeyondDesktopTokens.STATUS_POE);
        curY += TOOLBAR_BTN_H + 6;

        int portContentH = curY - body.y();

        // Tab 1: IP / LEASE
        int ipY = body.y();
        this.ipModeLabelY = ipY;
        ipY += 12;
        this.ipLeaseCardY = ipY;
        ipY += 38;

        boolean hasDev = (dev != null);
        this.btnLeaseDhcp.set(x, ipY - scroll, halfW, TOOLBAR_BTN_H, LBL_DHCP, true, hasDev,
                !this.draftUseStatic, BeyondDesktopTokens.STATUS_L3);
        this.btnLeaseStatic.set(rightX, ipY - scroll, rightW, TOOLBAR_BTN_H, LBL_STATIC, true, hasDev,
                this.draftUseStatic, BeyondDesktopTokens.STATUS_ONLINE);
        ipY += TOOLBAR_BTN_H + 13;

        this.ipFieldIpY = ipY;
        ipY += 25;
        this.ipFieldPrefixY = ipY;
        ipY += 25;
        this.ipFieldGwY = ipY;
        ipY += 20;

        this.btnApplyStatic.set(x, ipY - scroll, halfW + 10, TOOLBAR_BTN_H, LBL_APPLY_STATIC, true, hasDev,
                false, BeyondDesktopTokens.STATUS_ONLINE);
        int clrX = x + halfW + 13;
        this.btnClearStatic.set(clrX, ipY - scroll, Math.max(20, x + w - clrX), TOOLBAR_BTN_H, LBL_CLEAR_STATIC, true, hasDev,
                false, BeyondDesktopTokens.STATUS_L3);
        ipY += TOOLBAR_BTN_H + 16;

        int ipContentH = ipY - body.y();
        this.inspectorContentHeight = (this.inspector.getActiveTabIndex() == INSPECTOR_TAB_IP) ? ipContentH : portContentH;
    }

    private void updateEditBoxVisibility() {
        boolean show = this.activeSubTab == SUB_TAB_DEVICES
                && this.inspector.isVisible()
                && this.inspector.getActiveTabIndex() == INSPECTOR_TAB_IP;
        if (this.ipEditBox != null) {
            this.ipEditBox.setVisible(show);
            if (!show) {
                this.ipEditBox.setFocused(false);
            }
        }
        if (this.prefixEditBox != null) {
            this.prefixEditBox.setVisible(show);
            if (!show) {
                this.prefixEditBox.setFocused(false);
            }
        }
        if (this.gatewayEditBox != null) {
            this.gatewayEditBox.setVisible(show);
            if (!show) {
                this.gatewayEditBox.setFocused(false);
            }
        }
    }

    private void rebuildTopologyData() {
        List<InteractiveTopologyCanvas.TopologyNodeView> nodeViews = new ArrayList<>(this.devices.size());
        for (int i = 0; i < this.devices.size(); i++) {
            DeviceView d = this.devices.get(i);
            nodeViews.add(new InteractiveTopologyCanvas.TopologyNodeView(
                    d.deviceNodeId(),
                    d.name(),
                    d.ipAddress().isEmpty() ? d.modelLabel() : d.ipAddress(),
                    d.roleCode(),
                    d.layerTier(),
                    d.vlanId(),
                    d.online(),
                    d.poePowered(),
                    d.usedPortCount(),
                    d.ports().size(),
                    d.accentColor(),
                    d.cachedTooltip(),
                    d.rackColumnIndex(),
                    d.rackId(),
                    d.rackGroupLabel(),
                    d.displayBaseU()
            ));
        }

        List<InteractiveTopologyCanvas.TopologyLinkView> linkViews = new ArrayList<>(this.links.size());
        for (int i = 0; i < this.links.size(); i++) {
            LinkView l = this.links.get(i);
            linkViews.add(new InteractiveTopologyCanvas.TopologyLinkView(
                    l.linkId(),
                    l.nodeA(),
                    l.portA(),
                    l.nodeB(),
                    l.portB(),
                    l.negotiatedMbps(),
                    l.utilizationPct(),
                    l.carriesPoe(),
                    l.stpBlocked(),
                    l.brokenL1(),
                    l.lacpSuspended(),
                    l.vlanId(),
                    l.cachedLabel()
            ));
        }

        List<InteractiveTopologyCanvas.TopologyTrunkView> trunkViews = new ArrayList<>(this.rackTrunks.size());
        for (int i = 0; i < this.rackTrunks.size(); i++) {
            RackTrunkView t = this.rackTrunks.get(i);
            trunkViews.add(new InteractiveTopologyCanvas.TopologyTrunkView(
                    t.rackGroupA(),
                    t.rackGroupB(),
                    t.cableLabel(),
                    t.maxMbps(),
                    t.usedStrands(),
                    t.totalStrands(),
                    t.optical(),
                    t.copper(),
                    t.cachedTooltip()
            ));
        }

        this.topologyCanvas.setData(nodeViews, linkViews, trunkViews, false);
        this.topologyCanvas.setSelectedNodeId(this.selectedDeviceId);
        this.topologyCanvas.setHighlightedVlan(this.selectedVlan);
    }

    private void rebuildDeviceTableRows() {
        List<EnterpriseDataTable.TableRow> rows = new ArrayList<>(this.devices.size());
        for (int i = 0; i < this.devices.size(); i++) {
            DeviceView d = this.devices.get(i);
            int used = d.usedPortCount();
            int total = d.ports().size();
            String ipVlan = d.ipAddress().isEmpty()
                    ? ("V" + d.vlanId())
                    : (d.ipAddress() + " V" + d.vlanId());
            int roleColor = switch (d.layerTier()) {
                case InteractiveTopologyCanvas.TIER_CORE_ROUTER -> BeyondDesktopTokens.STATUS_L3;
                case InteractiveTopologyCanvas.TIER_SPINE -> BeyondDesktopTokens.STATUS_HIGH_SPEED;
                case InteractiveTopologyCanvas.TIER_LEAF -> BeyondDesktopTokens.STATUS_ONLINE;
                default -> BeyondDesktopTokens.TEXT_SECONDARY;
            };
            String statusText = d.online() ? "UP" : "DOWN";
            int statusColor = d.online() ? BeyondDesktopTokens.STATUS_ONLINE : BeyondDesktopTokens.STATUS_ERROR;

            EnterpriseDataTable.TableCell[] cells = new EnterpriseDataTable.TableCell[]{
                    EnterpriseDataTable.TableCell.text(d.name(), BeyondDesktopTokens.TEXT_PRIMARY),
                    EnterpriseDataTable.TableCell.badge(d.roleLabel(), roleColor),
                    EnterpriseDataTable.TableCell.text(d.modelLabel(), BeyondDesktopTokens.TEXT_SECONDARY),
                    EnterpriseDataTable.TableCell.text(ipVlan, BeyondDesktopTokens.TEXT_SECONDARY),
                    EnterpriseDataTable.TableCell.text(used + "/" + total, BeyondDesktopTokens.TEXT_PRIMARY),
                    EnterpriseDataTable.TableCell.text(d.uplinkSummary(), BeyondDesktopTokens.TEXT_SECONDARY),
                    EnterpriseDataTable.TableCell.text(d.trafficSummary(), BeyondDesktopTokens.STATUS_HIGH_SPEED),
                    EnterpriseDataTable.TableCell.text(String.valueOf(d.heatHu()),
                            d.heatHu() >= 80 ? BeyondDesktopTokens.STATUS_WARN : BeyondDesktopTokens.TEXT_SECONDARY),
                    EnterpriseDataTable.TableCell.badge(statusText, statusColor)
            };
            long[] numericKeys = new long[]{
                    0L, d.layerTier(), 0L, d.vlanId(), used, 0L, d.trafficSortKey(), d.heatHu(), d.online() ? 1L : 0L
            };
            rows.add(new EnterpriseDataTable.TableRow(d.deviceNodeId(), cells, numericKeys));
        }
        this.devicesTable.setRows(rows);
        if (this.selectedDeviceId != -1L) {
            this.devicesTable.selectRow(this.selectedDeviceId, true);
        }
    }

    private void rebuildFdbTableRows() {
        List<EnterpriseDataTable.TableRow> rows = new ArrayList<>();
        for (int i = 0; i < this.fdbEntries.size(); i++) {
            MacFdbEntryView e = this.fdbEntries.get(i);
            if (e.switchNodeId() != this.selectedDeviceId) {
                continue;
            }
            EnterpriseDataTable.TableCell[] cells = new EnterpriseDataTable.TableCell[]{
                    EnterpriseDataTable.TableCell.text(e.macAddress(), BeyondDesktopTokens.TEXT_PRIMARY),
                    EnterpriseDataTable.TableCell.text(vlanString(e.vlanId()), BeyondDesktopTokens.STATUS_L3),
                    EnterpriseDataTable.TableCell.text(e.egressPortLabel(), BeyondDesktopTokens.TEXT_PRIMARY),
                    EnterpriseDataTable.TableCell.badge(
                            e.isStatic() ? LBL_STATIC_FDB_BADGE : LBL_DYNAMIC_BADGE,
                            e.isStatic() ? BeyondDesktopTokens.STATUS_WARN : BeyondDesktopTokens.STATUS_ONLINE
                    ),
                    EnterpriseDataTable.TableCell.text(e.ageSeconds() + "s", BeyondDesktopTokens.TEXT_SECONDARY)
            };
            long[] numericKeys = new long[]{0L, e.vlanId(), e.egressPortIndex(), e.isStatic() ? 1L : 0L, e.ageSeconds()};
            rows.add(new EnterpriseDataTable.TableRow((long) i, cells, numericKeys));
        }
        this.fdbTable.setRows(rows);
    }

    private void refreshSelectedDeviceState() {
        DeviceView dev = getSelectedDevice();
        if (dev == null) {
            this.cachedDeviceSubtitle = LBL_NO_DEVICE;
            this.inspector.setHeaderTitle("DEVICE INSPECTOR");
            this.portMatrix.setFaceplate(null);
            this.fdbTable.setRows(Collections.emptyList());
            refreshSelectedPortStrings();
            layoutInspectorControls();
            return;
        }

        this.cachedDeviceSubtitle = dev.name();
        this.inspector.setHeaderTitle(dev.name().isEmpty() ? dev.modelLabel() : dev.name());

        // Rebuild PortMatrixWidget faceplate model for the selected device.
        List<PortConfigView> ports = dev.ports();
        List<PortMatrixWidget.PortEntry> entries = new ArrayList<>(ports.size());
        for (int i = 0; i < ports.size(); i++) {
            PortConfigView p = ports.get(i);
            PortMatrixWidget.PortState effectiveState = !p.adminUp() ? PortMatrixWidget.PortState.ADMIN_DOWN : p.state();
            if (!p.cachedTooltip().isEmpty()) {
                entries.add(PortMatrixWidget.PortEntry.withCustomTooltip(
                        dev.deviceNodeId(), p.portIndex(), p.shortLabel(), p.isUplink(), p.jackType(),
                        effectiveState, p.negotiatedMbps(), p.poeActive(), p.poeExceeded(),
                        p.accessOrNativeVlan(), p.poeWatts(), p.peerSummary(),
                        Arrays.asList(p.cachedTooltip().split("\n"))
                ));
            } else {
                entries.add(PortMatrixWidget.PortEntry.of(
                        dev.deviceNodeId(), p.portIndex(), p.shortLabel(), p.isUplink(), p.jackType(),
                        effectiveState, p.negotiatedMbps(), p.poeActive(), p.poeExceeded(),
                        p.accessOrNativeVlan(), p.poeWatts(), p.peerSummary()
                ));
            }
        }
        SwitchLinkCatalog.SwitchLinkSpec swSpec = SwitchLinkCatalog.lookup(dev.modelLabel());
        String specLine = (swSpec != null)
                ? (swSpec.formatPortSplitSummary() + " | " + dev.usedPortCount() + "/" + ports.size() + " UP")
                : (dev.modelLabel() + " | " + dev.usedPortCount() + "/" + ports.size() + " PORTS");
        this.portMatrix.setPorts(dev.deviceNodeId(), dev.name(), specLine, entries);

        if (this.selectedPortIndex < 0 && !ports.isEmpty()) {
            this.selectedPortIndex = ports.get(0).portIndex();
        }
        if (this.selectedPortIndex >= 0) {
            this.portMatrix.setSelectedPort(new PortMatrixWidget.PortSlot(dev.deviceNodeId(), this.selectedPortIndex));
        }

        // Refresh lease strings
        this.cachedLeaseModeBadge = dev.dhcpEnabled() ? LBL_DHCP_BADGE : LBL_STATIC_BADGE;
        this.cachedLeaseModeColor = dev.dhcpEnabled() ? BeyondDesktopTokens.STATUS_L3 : BeyondDesktopTokens.STATUS_ONLINE;
        this.cachedIpLine = "IP: " + (dev.ipAddress().isEmpty() ? "UNASSIGNED" : dev.ipAddress());
        this.cachedPrefixLine = "PREFIX: " + prefixString(dev.prefixLength()) + "  VLAN " + vlanString(dev.vlanId());
        this.cachedGwLine = "GW: " + (dev.gateway().isEmpty() ? "--" : dev.gateway());
        if (this.syncIpBoxes) {
            this.draftUseStatic = !dev.dhcpEnabled();
            syncIpEditBoxesFromSelected();
            this.syncIpBoxes = false;
        }

        rebuildFdbTableRows();
        refreshSelectedPortStrings();
        layoutInspectorControls();
    }

    private void syncIpEditBoxesFromSelected() {
        DeviceView dev = getSelectedDevice();
        if (this.ipEditBox != null) {
            this.ipEditBox.setValue(dev != null ? dev.ipAddress() : "");
        }
        if (this.prefixEditBox != null) {
            this.prefixEditBox.setValue(dev != null && dev.prefixLength() > 0 ? String.valueOf(dev.prefixLength()) : "24");
        }
        if (this.gatewayEditBox != null) {
            this.gatewayEditBox.setValue(dev != null ? dev.gateway() : "");
        }
    }

    private void refreshSelectedPortStrings() {
        PortConfigView port = getSelectedPort();
        if (port == null) {
            this.cachedPortTitle = LBL_NO_PORT;
            this.cachedPortSpeedLine = "";
            this.cachedPortPeerLine = "";
            this.cachedPortStateBadge = "--";
            this.cachedPortStateColor = BeyondDesktopTokens.TEXT_MUTED;
            this.cachedVlanValue = "1";
            this.cachedLagValue = LAG_LABELS[0];
            return;
        }
        String label = port.shortLabel().isEmpty() ? ("P" + (port.portIndex() + 1)) : port.shortLabel();
        this.cachedPortTitle = (port.isUplink() ? "UPLINK " : "PORT ") + label + " (" + port.jackType().displayName() + ")";
        PortMatrixWidget.PortState eff = !port.adminUp() ? PortMatrixWidget.PortState.ADMIN_DOWN : port.state();
        this.cachedPortStateBadge = eff.displayName();
        this.cachedPortStateColor = PortMatrixWidget.resolveLedColor(eff, port.negotiatedMbps(), port.poeExceeded());
        this.cachedPortSpeedLine = LBL_SPEED_HEADER + ": " + PortMatrixWidget.formatSpeedBadge(port.negotiatedMbps());
        this.cachedPortPeerLine = port.peerSummary().isEmpty()
                ? (LBL_PEER_HEADER + ": UNPATCHED")
                : (LBL_PEER_HEADER + ": " + port.peerSummary());
        this.cachedVlanValue = vlanString(port.accessOrNativeVlan());
        this.cachedLagValue = LAG_LABELS[clampInt(port.lagGroup(), 0, 8)];
    }

    private void cycleSelectedPort(int delta) {
        DeviceView dev = getSelectedDevice();
        if (dev == null || dev.ports().isEmpty()) {
            return;
        }
        List<PortConfigView> ports = dev.ports();
        int idx = 0;
        for (int i = 0; i < ports.size(); i++) {
            if (ports.get(i).portIndex() == this.selectedPortIndex) {
                idx = i;
                break;
            }
        }
        int nextIdx = Math.floorMod(idx + delta, ports.size());
        this.selectedPortIndex = ports.get(nextIdx).portIndex();
        this.portMatrix.setSelectedPort(new PortMatrixWidget.PortSlot(dev.deviceNodeId(), this.selectedPortIndex));
        refreshSelectedPortStrings();
        layoutInspectorControls();
        refreshToolbarStates();
    }

    private long pickDefaultDeviceId() {
        if (this.devices.isEmpty()) {
            return -1L;
        }
        DeviceView best = this.devices.get(0);
        int bestTier = clampInt(best.layerTier(), InteractiveTopologyCanvas.TIER_CORE_ROUTER, InteractiveTopologyCanvas.TIER_ENDPOINT);
        for (int i = 1, n = this.devices.size(); i < n; i++) {
            DeviceView d = this.devices.get(i);
            int tier = clampInt(d.layerTier(), InteractiveTopologyCanvas.TIER_CORE_ROUTER, InteractiveTopologyCanvas.TIER_ENDPOINT);
            if (tier < bestTier) {
                best = d;
                bestTier = tier;
                if (bestTier == InteractiveTopologyCanvas.TIER_CORE_ROUTER) {
                    break;
                }
            }
        }
        return best.deviceNodeId();
    }

    private @Nullable DeviceView getSelectedDevice() {
        return this.deviceById.get(this.selectedDeviceId);
    }

    private @Nullable PortConfigView getSelectedPort() {
        return findPort(getSelectedDevice(), this.selectedPortIndex);
    }

    private boolean isSelectedPortPatched() {
        PortConfigView p = getSelectedPort();
        return p != null && (p.peerNodeId() != -1L || !p.peerSummary().isEmpty());
    }

    private static @Nullable PortConfigView findPort(@Nullable DeviceView dev, int portIndex) {
        if (dev == null || portIndex < 0) {
            return null;
        }
        List<PortConfigView> ports = dev.ports();
        for (int i = 0; i < ports.size(); i++) {
            PortConfigView p = ports.get(i);
            if (p.portIndex() == portIndex) {
                return p;
            }
        }
        return null;
    }

    private static boolean containsInt(int[] values, int target) {
        for (int i = 0; i < values.length; i++) {
            if (values[i] == target) {
                return true;
            }
        }
        return false;
    }

    private static int[] toggleInt(int[] values, int target) {
        int found = -1;
        for (int i = 0; i < values.length; i++) {
            if (values[i] == target) {
                found = i;
                break;
            }
        }
        if (found >= 0) {
            int[] next = new int[values.length - 1];
            System.arraycopy(values, 0, next, 0, found);
            System.arraycopy(values, found + 1, next, found, values.length - found - 1);
            return next;
        }
        int[] next = Arrays.copyOf(values, values.length + 1);
        next[values.length] = target;
        Arrays.sort(next);
        return next;
    }

    private static String vlanString(int vlanId) {
        if (vlanId >= 0 && vlanId < VLAN_NUM_CACHE.length) {
            return VLAN_NUM_CACHE[vlanId];
        }
        return String.valueOf(vlanId);
    }

    private static String prefixString(int prefix) {
        if (prefix >= 0 && prefix < PREFIX_NUM_CACHE.length) {
            return PREFIX_NUM_CACHE[prefix];
        }
        return "/" + prefix;
    }

    private static String[] buildVlanTable() {
        String[] table = new String[4095];
        for (int i = 0; i < table.length; i++) {
            table[i] = String.valueOf(i);
        }
        return table;
    }

    private static String[] buildRangeTable(int min, int max, String prefix) {
        String[] table = new String[max - min + 1];
        for (int i = 0; i < table.length; i++) {
            table[i] = prefix + (min + i);
        }
        return table;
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
}
