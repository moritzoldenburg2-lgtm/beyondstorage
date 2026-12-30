package de.mts.beyondstorage.neoforge.client.screen.desktop;

import de.mts.beyondstorage.neoforge.client.ui.desktop.BeyondDesktopTokens;
import de.mts.beyondstorage.neoforge.client.ui.desktop.DesktopViewportLayout;
import de.mts.beyondstorage.neoforge.client.ui.desktop.EnterpriseDataTable;
import de.mts.beyondstorage.neoforge.client.ui.desktop.PropertyInspectorDrawer;
import java.util.ArrayList;
import java.util.Collections;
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
 * BeyondOS Routing & Firewall desktop application view rendered inside {@code AppWindowFrame}'s
 * content area using {@link BeyondDesktopTokens}, {@link EnterpriseDataTable}, and
 * {@link PropertyInspectorDrawer}.
 *
 * <p>Uses self-contained view-model DTOs and a pluggable {@link Listener} callback interface so
 * this view compiles and tests independently of network payload classes. All labels, summaries,
 * table cells, and trace strings are pre-cached on data, draft, or layout updates to avoid
 * per-frame allocations inside {@link #render(GuiGraphicsExtractor, Font, int, int, float)}.
 */
public final class RoutingDesktopAppView {
    // Permission flags matching core RoutePermissions bitmask values.
    public static final int PERM_VIEW = 1 << 0;
    public static final int PERM_PULL = 1 << 1;
    public static final int PERM_PUSH = 1 << 2;
    public static final int PERM_CRAFT_REQ = 1 << 3;
    public static final int PERM_CRAFT_PRV = 1 << 4;

    public static final String FILTER_ALLOW_ALL = "ALLOW_ALL";
    public static final String FILTER_WHITELIST = "WHITELIST";
    public static final String FILTER_BLACKLIST = "BLACKLIST";

    public static final String[] TRACE_OPERATIONS = {
            "ICMP_PING",
            "VIEW_STOCK",
            "ITEM_PULL",
            "ITEM_PUSH",
            "CRAFT_REQUEST"
    };

    private static final int[] PERM_BITS = {
            PERM_VIEW, PERM_PULL, PERM_PUSH, PERM_CRAFT_REQ, PERM_CRAFT_PRV
    };
    private static final String[] PERM_LABELS = {
            "VIEW", "PULL", "PUSH", "CR-REQ", "CR-PRV"
    };
    private static final String[] PERM_SHORT = {
            "V", "PL", "PS", "CR", "CP"
    };

    private static final long[] BW_CAP_PRESETS_MBPS = {
            0L, 1_000L, 10_000L, 25_000L, 40_000L, 100_000L, 400_000L
    };
    private static final String[] BW_CAP_LABELS = {
            "UNLIM", "1G", "10G", "25G", "40G", "100G", "400G"
    };

    private static final String[] SUBTAB_LABELS = {
            "SUBNETS & INTERFACES",
            "FIREWALL & ACLs",
            "DIAGNOSTICS / ROUTE TRACE"
    };
    private static final String[] SUBTAB_COMPACT_LABELS = {
            "SUBNETS",
            "FIREWALL",
            "DIAGNOSTICS"
    };
    private static final String[] SUBTAB_ULTRA_COMPACT_LABELS = {
            "SUBNETS",
            "FIREWALL",
            "TRACE"
    };

    private static final int SUBTAB_BAR_H = 18;
    private static final int ROUTER_BAR_H = 22;
    private static final int INSPECTOR_MIN_CONTENT_W = 190;
    private static final int INSPECTOR_WIDE_W = 166;
    private static final int INSPECTOR_NARROW_W = 144;
    private static final int BUTTON_H = 13;
    private static final int FIELD_H = 12;
    private static final int ROUTE_ROW_H = 14;
    private static final int CHIP_H = 11;
    private static final int CHIP_GAP = 2;

    private static final int GLFW_KEY_ENTER = 257;
    private static final int GLFW_KEY_KP_ENTER = 335;

    public enum SubTab {
        SUBNETS,
        FIREWALL,
        DIAGNOSTICS
    }

    // -------------------------------------------------------------------------
    // Self-contained view-model DTOs
    // -------------------------------------------------------------------------

    public record RouterPortView(
            int portIndex,
            String label,
            int boundVlanId,
            int boundSubnetId,
            String statusLabel,
            boolean online
    ) {
        public RouterPortView {
            label = safe(label);
            statusLabel = safe(statusLabel);
        }
    }

    public record RouterView(
            long routerNodeId,
            String name,
            String model,
            long l3ThroughputMbps,
            long activeTrafficMbps,
            int subnetCount,
            int portCount,
            boolean online,
            List<RouterPortView> ports
    ) {
        public RouterView {
            name = safe(name);
            model = safe(model);
            ports = (ports == null || ports.isEmpty()) ? List.of() : List.copyOf(ports);
        }
    }

    public record SubnetView(
            int subnetId,
            long routerNodeId,
            String name,
            int vlanId,
            String cidr,
            String gateway,
            boolean dhcpEnabled,
            String dhcpRange,
            int clientCount,
            long l3TrafficMbps,
            int boundPortIndex,
            String boundPortLabel
    ) {
        public SubnetView {
            name = safe(name);
            cidr = safe(cidr);
            gateway = safe(gateway);
            dhcpRange = safe(dhcpRange);
            boundPortLabel = safe(boundPortLabel);
        }
    }

    public record StaticRouteView(
            int routeId,
            long routerNodeId,
            String dstCidr,
            String nextHop,
            int metric,
            boolean enabled
    ) {
        public StaticRouteView {
            dstCidr = safe(dstCidr);
            nextHop = safe(nextHop);
        }
    }

    public record AclRuleView(
            int ruleId,
            long routerNodeId,
            int priority,
            boolean enabled,
            int srcVlanId,
            int dstVlanId,
            int permissionMask,
            String filterMode,
            List<String> filters,
            long bwCapMbps,
            long hitCount,
            long dropCount
    ) {
        public AclRuleView {
            filterMode = normalizeFilterMode(filterMode);
            filters = (filters == null || filters.isEmpty()) ? List.of() : List.copyOf(filters);
        }
    }

    public record PowerBridgeView(
            long routerNodeId,
            boolean enabled,
            int srcVlanId,
            int dstVlanId,
            long maxFePerTick,
            long activeFePerTick
    ) {
    }

    public record TraceDeviceView(
            long deviceNodeId,
            String label,
            String role,
            int vlanId,
            String ipAddress
    ) {
        public TraceDeviceView {
            label = safe(label);
            role = safe(role);
            ipAddress = safe(ipAddress);
        }
    }

    public record TraceHopView(
            int hopIndex,
            String deviceName,
            String portLabel,
            int vlanId,
            String action,
            String linkSpeedLabel,
            String code,
            boolean ok
    ) {
        public TraceHopView {
            deviceName = safe(deviceName);
            portLabel = safe(portLabel);
            action = safe(action);
            linkSpeedLabel = safe(linkSpeedLabel);
            code = safe(code);
        }
    }

    public record TraceResultView(
            boolean reachable,
            String finalCode,
            long bottleneckMbps,
            int simulatedRttUs,
            int matchedAclRuleId,
            int grantedPermissions,
            List<TraceHopView> hops
    ) {
        public TraceResultView {
            finalCode = safe(finalCode);
            hops = (hops == null || hops.isEmpty()) ? List.of() : List.copyOf(hops);
        }
    }

    public record Snapshot(
            List<RouterView> routers,
            List<SubnetView> subnets,
            List<StaticRouteView> staticRoutes,
            List<AclRuleView> aclRules,
            List<PowerBridgeView> powerBridges,
            List<TraceDeviceView> traceDevices,
            @Nullable TraceResultView lastTrace
    ) {
        public static final Snapshot EMPTY = new Snapshot(
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), null
        );

        public Snapshot {
            routers = (routers == null || routers.isEmpty()) ? List.of() : List.copyOf(routers);
            subnets = (subnets == null || subnets.isEmpty()) ? List.of() : List.copyOf(subnets);
            staticRoutes = (staticRoutes == null || staticRoutes.isEmpty()) ? List.of() : List.copyOf(staticRoutes);
            aclRules = (aclRules == null || aclRules.isEmpty()) ? List.of() : List.copyOf(aclRules);
            powerBridges = (powerBridges == null || powerBridges.isEmpty()) ? List.of() : List.copyOf(powerBridges);
            traceDevices = (traceDevices == null || traceDevices.isEmpty()) ? List.of() : List.copyOf(traceDevices);
        }
    }

    // -------------------------------------------------------------------------
    // Pluggable callback listener
    // -------------------------------------------------------------------------

    public interface Listener {
        default void onRouterSelected(long routerNodeId) {
        }

        default void onUpsertSubnet(
                long routerNodeId,
                int subnetId,
                String name,
                int vlanId,
                String cidr,
                String gateway,
                boolean dhcpEnabled,
                String dhcpRange
        ) {
        }

        default void onDeleteSubnet(long routerNodeId, int subnetId) {
        }

        default void onBindRouterInterface(long routerNodeId, int portIndex, int subnetId, int vlanId) {
        }

        default void onUpsertStaticRoute(
                long routerNodeId,
                int routeId,
                String dstCidr,
                String nextHop,
                int metric,
                boolean enabled
        ) {
        }

        default void onDeleteStaticRoute(long routerNodeId, int routeId) {
        }

        default void onToggleStaticRoute(long routerNodeId, int routeId, boolean enabled) {
        }

        default void onUpsertAclRule(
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
        }

        default void onDeleteAclRule(long routerNodeId, int ruleId) {
        }

        default void onReorderAclRule(long routerNodeId, int ruleId, boolean moveUp) {
        }

        default void onToggleAclRuleEnabled(long routerNodeId, int ruleId, boolean enabled) {
        }

        default void onSetPowerBridge(
                long routerNodeId,
                boolean enabled,
                int srcVlanId,
                int dstVlanId,
                long maxFePerTick
        ) {
        }

        default void onRunRouteTrace(long srcDeviceNodeId, long dstDeviceNodeId, String operation, String itemId) {
        }
    }

    // -------------------------------------------------------------------------
    // Mutable hit-test rectangle (pre-allocated to avoid per-frame garbage)
    // -------------------------------------------------------------------------

    private static final class ButtonBox {
        int x;
        int y;
        int w;
        int h;
        boolean visible;
        boolean active;
        int accentColor;
        String label = "";

        void set(int x, int y, int w, int h, String label, boolean visible, boolean active, int accentColor) {
            this.x = x;
            this.y = y;
            this.w = Math.max(0, w);
            this.h = Math.max(0, h);
            this.label = label;
            this.visible = visible && this.w > 0 && this.h > 0;
            this.active = active;
            this.accentColor = accentColor;
        }

        void hide() {
            this.visible = false;
            this.w = 0;
            this.h = 0;
        }

        boolean contains(double mx, double my) {
            return this.visible && mx >= this.x && mx < this.x + this.w && my >= this.y && my < this.y + this.h;
        }
    }

    // -------------------------------------------------------------------------
    // Table column specs
    // -------------------------------------------------------------------------

    private static final List<EnterpriseDataTable.TableColumn> SUBNET_COLUMNS = List.of(
            new EnterpriseDataTable.TableColumn("subnet", "SUBNET", 3, 46, EnterpriseDataTable.Alignment.LEFT, true),
            new EnterpriseDataTable.TableColumn("vlan", "VLAN", 1, 28, EnterpriseDataTable.Alignment.CENTER, true),
            new EnterpriseDataTable.TableColumn("cidr", "CIDR", 2, 52, EnterpriseDataTable.Alignment.LEFT, true),
            new EnterpriseDataTable.TableColumn("gw", "GATEWAY", 2, 48, EnterpriseDataTable.Alignment.LEFT, true),
            new EnterpriseDataTable.TableColumn("dhcp", "DHCP RANGE", 2, 44, EnterpriseDataTable.Alignment.LEFT, false),
            new EnterpriseDataTable.TableColumn("clients", "CLIENTS", 1, 26, EnterpriseDataTable.Alignment.RIGHT, true),
            new EnterpriseDataTable.TableColumn("traffic", "L3 TRAFFIC", 2, 42, EnterpriseDataTable.Alignment.RIGHT, true)
    );

    private static final List<EnterpriseDataTable.TableColumn> ACL_COLUMNS = List.of(
            new EnterpriseDataTable.TableColumn("prio", "#", 1, 18, EnterpriseDataTable.Alignment.CENTER, true),
            new EnterpriseDataTable.TableColumn("on", "ON", 1, 24, EnterpriseDataTable.Alignment.CENTER, true),
            new EnterpriseDataTable.TableColumn("flow", "SRC -> DST", 2, 46, EnterpriseDataTable.Alignment.CENTER, false),
            new EnterpriseDataTable.TableColumn("perms", "PERMISSIONS", 3, 62, EnterpriseDataTable.Alignment.LEFT, false),
            new EnterpriseDataTable.TableColumn("filter", "FILTER", 2, 42, EnterpriseDataTable.Alignment.CENTER, true),
            new EnterpriseDataTable.TableColumn("bw", "BW CAP", 1, 32, EnterpriseDataTable.Alignment.RIGHT, true),
            new EnterpriseDataTable.TableColumn("hits", "HITS/DROPS", 2, 44, EnterpriseDataTable.Alignment.RIGHT, true)
    );

    private static final List<EnterpriseDataTable.TableColumn> TRACE_HOP_COLUMNS = List.of(
            new EnterpriseDataTable.TableColumn("hop", "#", 1, 18, EnterpriseDataTable.Alignment.CENTER, false),
            new EnterpriseDataTable.TableColumn("node", "DEVICE:PORT", 3, 66, EnterpriseDataTable.Alignment.LEFT, false),
            new EnterpriseDataTable.TableColumn("vlan", "VLAN", 1, 26, EnterpriseDataTable.Alignment.CENTER, false),
            new EnterpriseDataTable.TableColumn("action", "ACTION", 3, 58, EnterpriseDataTable.Alignment.LEFT, false),
            new EnterpriseDataTable.TableColumn("speed", "SPEED", 1, 30, EnterpriseDataTable.Alignment.RIGHT, false),
            new EnterpriseDataTable.TableColumn("code", "STATUS", 2, 48, EnterpriseDataTable.Alignment.CENTER, false)
    );

    // -------------------------------------------------------------------------
    // State
    // -------------------------------------------------------------------------

    private @Nullable Font font;
    private @Nullable Listener listener;
    private Snapshot snapshot = Snapshot.EMPTY;
    private SubTab activeSubTab = SubTab.SUBNETS;

    private DesktopViewportLayout.Rect bounds = new DesktopViewportLayout.Rect(0, 0, 0, 0);
    private DesktopViewportLayout.Rect subTabBarRect = new DesktopViewportLayout.Rect(0, 0, 0, 0);
    private DesktopViewportLayout.Rect routerBarRect = new DesktopViewportLayout.Rect(0, 0, 0, 0);
    private DesktopViewportLayout.Rect mainAreaRect = new DesktopViewportLayout.Rect(0, 0, 0, 0);
    private DesktopViewportLayout.Rect traceControlsRect = new DesktopViewportLayout.Rect(0, 0, 0, 0);
    private DesktopViewportLayout.Rect traceSummaryRect = new DesktopViewportLayout.Rect(0, 0, 0, 0);
    private DesktopViewportLayout.Rect traceStripRect = new DesktopViewportLayout.Rect(0, 0, 0, 0);
    private boolean inspectorVisible;
    private boolean compactSubTabs;

    private final EnterpriseDataTable subnetsTable = new EnterpriseDataTable();
    private final EnterpriseDataTable aclTable = new EnterpriseDataTable();
    private final EnterpriseDataTable traceHopTable = new EnterpriseDataTable();
    private final PropertyInspectorDrawer subnetInspector = new PropertyInspectorDrawer();
    private final PropertyInspectorDrawer aclInspector = new PropertyInspectorDrawer();

    // Filtered per-router data caches
    private final List<SubnetView> filteredSubnets = new ArrayList<>();
    private final List<StaticRouteView> filteredRoutes = new ArrayList<>();
    private final List<AclRuleView> filteredAclRules = new ArrayList<>();
    private final List<Integer> availableVlans = new ArrayList<>();
    private final List<String> availableVlanLabels = new ArrayList<>();
    private long selectedRouterNodeId = -1L;
    private int routerScrollOffset;

    // Pre-allocated router pill geometry/labels
    private final List<ButtonBox> routerPillBoxes = new ArrayList<>();
    private final List<String> cachedRouterPillMeta = new ArrayList<>();
    private final ButtonBox routerPrevBtn = new ButtonBox();
    private final ButtonBox routerNextBtn = new ButtonBox();

    // Sub-tab 1 (Subnets & Static Routes) draft state
    private int selectedSubnetId = -1;
    private boolean subnetDraftNew;
    private boolean subnetDraftDhcpEnabled = true;
    private int subnetDraftPortCursor;
    private int selectedRouteId = -1;
    private boolean routeDraftNew;
    private boolean routeDraftEnabled = true;
    private int routeScrollOffset;
    private int routeVisibleCount;
    private int routeListX;
    private int routeListY;
    private int routeListW;
    private int routeListH;
    private final List<String> cachedRouteLines = new ArrayList<>();
    private final List<String> cachedRouteMetrics = new ArrayList<>();

    // Sub-tab 2 (Firewall & Power Bridge) draft state
    private int selectedAclRuleId = -1;
    private boolean aclDraftNew;
    private int aclDraftPriority = 10;
    private boolean aclDraftEnabled = true;
    private int aclDraftSrcVlanIndex;
    private int aclDraftDstVlanIndex;
    private int aclDraftPermMask = PERM_VIEW | PERM_PUSH;
    private String aclDraftFilterMode = FILTER_ALLOW_ALL;
    private final List<String> aclDraftFilters = new ArrayList<>();
    private int aclFilterScroll;
    private int aclDraftBwPresetIndex;
    private boolean pwrDraftEnabled;
    private int pwrDraftSrcVlanIndex;
    private int pwrDraftDstVlanIndex;
    private long pwrDraftActiveFe;
    private long pwrDraftMaxFe;
    private String cachedPwrUsageText = "0 / 0 FE/t";
    private double cachedPwrRatio;

    // Sub-tab 3 (Diagnostics / Route Trace) state
    private int traceSrcIndex;
    private int traceDstIndex;
    private int traceOpIndex;
    private int traceStripScrollX;
    private int traceMaxStripScrollX;
    private @Nullable TraceResultView activeTrace;
    private String cachedTraceCode = "IDLE";
    private int cachedTraceCodeColor = BeyondDesktopTokens.TEXT_MUTED;
    private String cachedTraceBottleneck = "BW: --";
    private String cachedTraceRtt = "RTT: --";
    private String cachedTraceAcl = "ACL: --";
    private String cachedTraceSrcLabel = "SRC: NONE";
    private String cachedTraceDstLabel = "DST: NONE";
    private String cachedTraceOpLabel = TRACE_OPERATIONS[0];
    private final List<String> cachedHopTitles = new ArrayList<>();
    private final List<String> cachedHopBadges = new ArrayList<>();
    private final List<String> cachedHopCodes = new ArrayList<>();
    private final List<Integer> cachedHopColors = new ArrayList<>();
    private final List<Integer> cachedHopWidths = new ArrayList<>();

    // Pre-allocated interactive buttons (updated in layout/data refresh, read in render)
    private final ButtonBox[] subTabButtons = {new ButtonBox(), new ButtonBox(), new ButtonBox()};

    // Subnet inspector buttons
    private final ButtonBox subnetAddBtn = new ButtonBox();
    private final ButtonBox subnetSaveBtn = new ButtonBox();
    private final ButtonBox subnetDelBtn = new ButtonBox();
    private final ButtonBox subnetDhcpBtn = new ButtonBox();
    private final ButtonBox subnetPortPrevBtn = new ButtonBox();
    private final ButtonBox subnetPortNextBtn = new ButtonBox();
    private final ButtonBox subnetBindBtn = new ButtonBox();
    private String cachedSubnetPortLabel = "NONE";
    private String cachedSubnetHeaderLabel = "EDIT SUBNET";

    // Route inspector buttons
    private final ButtonBox routeAddBtn = new ButtonBox();
    private final ButtonBox routeSaveBtn = new ButtonBox();
    private final ButtonBox routeToggleBtn = new ButtonBox();
    private final ButtonBox routeDelBtn = new ButtonBox();

    // ACL inspector buttons
    private final ButtonBox aclAddBtn = new ButtonBox();
    private final ButtonBox aclUpBtn = new ButtonBox();
    private final ButtonBox aclDownBtn = new ButtonBox();
    private final ButtonBox aclToggleBtn = new ButtonBox();
    private final ButtonBox aclDelBtn = new ButtonBox();
    private final ButtonBox aclSrcPrevBtn = new ButtonBox();
    private final ButtonBox aclSrcNextBtn = new ButtonBox();
    private final ButtonBox aclDstPrevBtn = new ButtonBox();
    private final ButtonBox aclDstNextBtn = new ButtonBox();
    private final ButtonBox[] aclPermBtns = {
            new ButtonBox(), new ButtonBox(), new ButtonBox(), new ButtonBox(), new ButtonBox()
    };
    private final ButtonBox aclModeBtn = new ButtonBox();
    private final ButtonBox aclAddFilterBtn = new ButtonBox();
    private final ButtonBox aclBwPrevBtn = new ButtonBox();
    private final ButtonBox aclBwNextBtn = new ButtonBox();
    private final ButtonBox aclSaveBtn = new ButtonBox();
    private final List<ButtonBox> aclFilterChipBoxes = new ArrayList<>();
    private String cachedAclSrcVlanText = "ANY";
    private String cachedAclDstVlanText = "ANY";
    private String cachedAclBwText = "UNLIM";
    private String cachedAclRuleHeader = "RULE #--";
    private int aclFilterAreaX;
    private int aclFilterAreaY;
    private int aclFilterAreaW;
    private int aclFilterAreaH;

    // Power Bridge buttons
    private final ButtonBox pwrToggleBtn = new ButtonBox();
    private final ButtonBox pwrSrcPrevBtn = new ButtonBox();
    private final ButtonBox pwrSrcNextBtn = new ButtonBox();
    private final ButtonBox pwrDstPrevBtn = new ButtonBox();
    private final ButtonBox pwrDstNextBtn = new ButtonBox();
    private final ButtonBox pwrApplyBtn = new ButtonBox();
    private String cachedPwrSrcText = "VLAN 1";
    private String cachedPwrDstText = "VLAN 20";

    // Trace control buttons
    private final ButtonBox traceSrcPrevBtn = new ButtonBox();
    private final ButtonBox traceSrcNextBtn = new ButtonBox();
    private final ButtonBox traceDstPrevBtn = new ButtonBox();
    private final ButtonBox traceDstNextBtn = new ButtonBox();
    private final ButtonBox traceOpPrevBtn = new ButtonBox();
    private final ButtonBox traceOpNextBtn = new ButtonBox();
    private final ButtonBox traceRunBtn = new ButtonBox();

    // Cached static field label positions (x, y, text) for zero-alloc rendering
    private final List<String> staticLabelText = new ArrayList<>();
    private final List<Integer> staticLabelX = new ArrayList<>();
    private final List<Integer> staticLabelY = new ArrayList<>();
    private final List<Integer> staticLabelColor = new ArrayList<>();

    // Cached value display boxes (non-editable labels)
    private int aclSrcBoxX, aclSrcBoxY, aclSrcBoxW;
    private int aclDstBoxX, aclDstBoxY, aclDstBoxW;
    private int aclBwBoxX, aclBwBoxY, aclBwBoxW;
    private int pwrSrcBoxX, pwrSrcBoxY, pwrSrcBoxW;
    private int pwrDstBoxX, pwrDstBoxY, pwrDstBoxW;
    private int pwrBarX, pwrBarY, pwrBarW;
    private int subnetPortBoxX, subnetPortBoxY, subnetPortBoxW;
    private int traceSrcBoxX, traceSrcBoxY, traceSrcBoxW;
    private int traceDstBoxX, traceDstBoxY, traceDstBoxW;
    private int traceOpBoxX, traceOpBoxY, traceOpBoxW;

    // Minecraft EditBox widgets (managed cleanly via init / updateLayout / visibility)
    private @Nullable EditBox subnetNameBox;
    private @Nullable EditBox subnetVlanBox;
    private @Nullable EditBox subnetCidrBox;
    private @Nullable EditBox subnetGatewayBox;
    private @Nullable EditBox subnetDhcpRangeBox;

    private @Nullable EditBox routeDstCidrBox;
    private @Nullable EditBox routeNextHopBox;
    private @Nullable EditBox routeMetricBox;

    private @Nullable EditBox aclFilterBox;
    private @Nullable EditBox pwrCapBox;
    private @Nullable EditBox traceItemBox;

    private EditBox[] allEditBoxes = new EditBox[0];

    public RoutingDesktopAppView() {
        this.subnetsTable.setColumns(SUBNET_COLUMNS);
        this.subnetsTable.setRowHeight(15);
        this.subnetsTable.setEmptyMessage("No subnets configured");
        this.subnetsTable.setOnRowClick(this::handleSubnetRowClick);

        this.aclTable.setColumns(ACL_COLUMNS);
        this.aclTable.setRowHeight(15);
        this.aclTable.setEmptyMessage("Default-Deny: no ACL rules");
        this.aclTable.setOnRowClick(this::handleAclRowClick);

        this.traceHopTable.setColumns(TRACE_HOP_COLUMNS);
        this.traceHopTable.setRowHeight(14);
        this.traceHopTable.setEmptyMessage("Select endpoints and click RUN TRACE");

        this.subnetInspector.setHeaderTitle("SUBNET INSPECTOR");
        this.subnetInspector.setTabs(List.of("SUBNET", "ROUTES"));
        this.subnetInspector.setOnTabChanged(idx -> {
            updateLayout();
            syncWidgetVisibility();
        });

        this.aclInspector.setHeaderTitle("FIREWALL INSPECTOR");
        this.aclInspector.setTabs(List.of("ACL RULE", "PWR BRIDGE"));
        this.aclInspector.setOnTabChanged(idx -> {
            updateLayout();
            syncWidgetVisibility();
        });
    }

    // -------------------------------------------------------------------------
    // Public API
    // -------------------------------------------------------------------------

    public void init(Font font) {
        this.font = font;
        if (this.subnetNameBox == null) {
            this.subnetNameBox = createTextBox(font, 28, "LAN");
            this.subnetVlanBox = createNumericBox(font, 4, "10");
            this.subnetCidrBox = createTextBox(font, 24, "10.0.10.0/24");
            this.subnetGatewayBox = createTextBox(font, 20, "10.0.10.1");
            this.subnetDhcpRangeBox = createTextBox(font, 36, "10.0.10.10-250");

            this.routeDstCidrBox = createTextBox(font, 24, "10.0.20.0/24");
            this.routeNextHopBox = createTextBox(font, 20, "10.0.1.2");
            this.routeMetricBox = createNumericBox(font, 5, "10");

            this.aclFilterBox = createTextBox(font, 64, "#tag / modid:*");
            this.pwrCapBox = createNumericBox(font, 12, "25000");
            this.traceItemBox = createTextBox(font, 64, "optional item id");

            this.allEditBoxes = new EditBox[]{
                    this.subnetNameBox,
                    this.subnetVlanBox,
                    this.subnetCidrBox,
                    this.subnetGatewayBox,
                    this.subnetDhcpRangeBox,
                    this.routeDstCidrBox,
                    this.routeNextHopBox,
                    this.routeMetricBox,
                    this.aclFilterBox,
                    this.pwrCapBox,
                    this.traceItemBox
            };
        }
        updateLayout();
        rebuildCachesForSnapshot();
        syncDraftToSubnetBoxes();
        syncDraftToRouteBoxes();
        syncDraftToPowerBridgeBox();
        syncWidgetVisibility();
    }

    public void setListener(@Nullable Listener listener) {
        this.listener = listener;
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
            updateLayout();
            syncWidgetVisibility();
        }
    }

    public DesktopViewportLayout.Rect getBounds() {
        return this.bounds;
    }

    public void setActiveSubTab(SubTab tab) {
        SubTab resolved = (tab != null) ? tab : SubTab.SUBNETS;
        if (this.activeSubTab != resolved) {
            this.activeSubTab = resolved;
            clearEditBoxFocus();
            updateLayout();
            syncWidgetVisibility();
        }
    }

    public SubTab getActiveSubTab() {
        return this.activeSubTab;
    }

    public long getSelectedRouterNodeId() {
        return this.selectedRouterNodeId;
    }

    public void selectRouter(long routerNodeId) {
        if (this.selectedRouterNodeId != routerNodeId) {
            this.selectedRouterNodeId = routerNodeId;
            this.selectedSubnetId = -1;
            this.selectedRouteId = -1;
            this.selectedAclRuleId = -1;
            this.subnetDraftNew = false;
            this.routeDraftNew = false;
            this.aclDraftNew = false;
            this.routeScrollOffset = 0;
            this.aclFilterScroll = 0;
            rebuildPerRouterData();
            updateLayout();
            if (this.listener != null) {
                this.listener.onRouterSelected(routerNodeId);
            }
        }
    }

    public void setSnapshot(Snapshot snapshot) {
        this.snapshot = (snapshot != null) ? snapshot : Snapshot.EMPTY;
        if (this.snapshot.lastTrace() != null) {
            this.activeTrace = this.snapshot.lastTrace();
        }
        rebuildCachesForSnapshot();
        updateLayout();
        syncWidgetVisibility();
    }

    public Snapshot getSnapshot() {
        return this.snapshot;
    }

    public void setTraceResult(@Nullable TraceResultView result) {
        this.activeTrace = result;
        this.traceStripScrollX = 0;
        rebuildTraceCaches();
        updateLayout();
    }

    public @Nullable TraceResultView getActiveTrace() {
        return this.activeTrace;
    }

    public boolean hasFocusedEditBox() {
        return findFocusedBox() != null;
    }

    public void clearEditBoxFocus() {
        for (int i = 0; i < this.allEditBoxes.length; i++) {
            EditBox box = this.allEditBoxes[i];
            if (box != null && box.isFocused()) {
                box.setFocused(false);
            }
        }
    }

    public void tick() {
        // EditBox cursor blink is driven by MC render ticks; no work needed here.
    }

    // -------------------------------------------------------------------------
    // Rendering (zero per-frame string formatting / Component allocation)
    // -------------------------------------------------------------------------

    public void render(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY, float partialTick) {
        if (this.bounds.w() < 40 || this.bounds.h() < 40) {
            return;
        }
        if (this.font != font) {
            init(font);
        }

        // Fill base canvas inside AppWindowFrame content rect.
        g.fill(this.bounds.x(), this.bounds.y(), this.bounds.right(), this.bounds.bottom(), BeyondDesktopTokens.APP_CANVAS);

        renderSubTabBar(g, font, mouseX, mouseY);

        switch (this.activeSubTab) {
            case SUBNETS -> renderSubnetsTab(g, font, mouseX, mouseY, partialTick);
            case FIREWALL -> renderFirewallTab(g, font, mouseX, mouseY, partialTick);
            case DIAGNOSTICS -> renderDiagnosticsTab(g, font, mouseX, mouseY, partialTick);
        }
    }

    private void renderSubTabBar(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        DesktopViewportLayout.Rect r = this.subTabBarRect;
        g.fill(r.x(), r.y(), r.right(), r.bottom(), BeyondDesktopTokens.SIDEBAR_BG);
        BeyondDesktopTokens.drawDividerH(g, r.x(), r.bottom() - 1, r.w(), BeyondDesktopTokens.BORDER);

        SubTab[] tabs = SubTab.values();
        for (int i = 0; i < tabs.length; i++) {
            ButtonBox btn = this.subTabButtons[i];
            if (!btn.visible) {
                continue;
            }
            boolean active = (tabs[i] == this.activeSubTab);
            boolean hovered = !active && btn.contains(mouseX, mouseY);
            if (active) {
                g.fill(btn.x, btn.y, btn.x + btn.w, btn.y + btn.h - 1, BeyondDesktopTokens.PANEL_BG);
                g.fill(btn.x, btn.y + btn.h - 2, btn.x + btn.w, btn.y + btn.h, BeyondDesktopTokens.BORDER_ACTIVE);
            } else if (hovered) {
                g.fill(btn.x, btn.y, btn.x + btn.w, btn.y + btn.h - 1, BeyondDesktopTokens.ROW_HOVER_BG);
            }
            int color = active
                    ? BeyondDesktopTokens.TEXT_PRIMARY
                    : (hovered ? BeyondDesktopTokens.TEXT_PRIMARY : BeyondDesktopTokens.TEXT_SECONDARY);
            drawCenteredText(g, font, btn.label, btn.x, btn.y, btn.w, btn.h - 1, color);
            if (i < tabs.length - 1) {
                BeyondDesktopTokens.drawDividerV(g, btn.x + btn.w - 1, btn.y + 3, Math.max(0, btn.h - 6), BeyondDesktopTokens.DIVIDER);
            }
        }
    }

    private void renderRouterBar(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        DesktopViewportLayout.Rect r = this.routerBarRect;
        g.fill(r.x(), r.y(), r.right(), r.bottom(), BeyondDesktopTokens.PANEL_BG);
        BeyondDesktopTokens.drawDividerH(g, r.x(), r.bottom() - 1, r.w(), BeyondDesktopTokens.BORDER);

        if (this.snapshot.routers().isEmpty()) {
            g.text(font, "No L3 core routers detected", r.x() + 6, r.y() + 7, BeyondDesktopTokens.TEXT_MUTED, false);
            return;
        }

        drawFlatBtn(g, font, this.routerPrevBtn, mouseX, mouseY);
        drawFlatBtn(g, font, this.routerNextBtn, mouseX, mouseY);

        for (int i = 0; i < this.routerPillBoxes.size(); i++) {
            ButtonBox pill = this.routerPillBoxes.get(i);
            if (!pill.visible) {
                continue;
            }
            boolean hovered = !pill.active && pill.contains(mouseX, mouseY);
            int bg = pill.active
                    ? BeyondDesktopTokens.ROW_SELECTED_BG
                    : (hovered ? BeyondDesktopTokens.ROW_HOVER_BG : BeyondDesktopTokens.ELEVATED_BG);
            int border = pill.active
                    ? BeyondDesktopTokens.BORDER_ACTIVE
                    : (hovered ? BeyondDesktopTokens.TEXT_SECONDARY : BeyondDesktopTokens.BORDER);
            g.fill(pill.x, pill.y, pill.x + pill.w, pill.y + pill.h, bg);
            g.outline(pill.x, pill.y, pill.w, pill.h, border);

            int dotColor = (i < this.snapshot.routers().size() && this.snapshot.routers().get(i).online())
                    ? BeyondDesktopTokens.STATUS_ONLINE
                    : BeyondDesktopTokens.STATUS_ERROR;
            g.fill(pill.x + 3, pill.y + (pill.h - 4) / 2, pill.x + 7, pill.y + (pill.h + 4) / 2, dotColor);

            int textColor = pill.active ? BeyondDesktopTokens.TEXT_PRIMARY : BeyondDesktopTokens.TEXT_SECONDARY;
            g.text(font, pill.label, pill.x + 10, pill.y + 4, textColor, false);
            if (i < this.cachedRouterPillMeta.size()) {
                String meta = this.cachedRouterPillMeta.get(i);
                int mw = font.width(meta);
                int mx = pill.x + pill.w - 4 - mw;
                if (mx > pill.x + 12 + font.width(pill.label)) {
                    g.text(font, meta, mx, pill.y + 4, BeyondDesktopTokens.STATUS_HIGH_SPEED, false);
                }
            }
        }
    }

    private void renderSubnetsTab(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY, float partialTick) {
        renderRouterBar(g, font, mouseX, mouseY);
        this.subnetsTable.render(g, font, mouseX, mouseY);

        if (!this.inspectorVisible) {
            return;
        }
        this.subnetInspector.renderFrame(g, font, mouseX, mouseY);
        int tab = this.subnetInspector.getActiveTabIndex();
        if (tab == 0) {
            renderStaticLabels(g, font);
            int hdrX = this.subnetInspector.bodyRect().x();
            int hdrMaxW = this.subnetAddBtn.visible
                    ? Math.max(12, this.subnetAddBtn.x - hdrX - 4)
                    : Math.max(12, this.subnetInspector.bodyRect().w() - 4);
            String hdr = (font.width(this.cachedSubnetHeaderLabel) <= hdrMaxW)
                    ? this.cachedSubnetHeaderLabel
                    : font.plainSubstrByWidth(this.cachedSubnetHeaderLabel, hdrMaxW);
            g.text(font, hdr, hdrX, this.subnetInspector.bodyRect().y(),
                    BeyondDesktopTokens.BORDER_ACTIVE, false);

            drawFlatBtn(g, font, this.subnetAddBtn, mouseX, mouseY);
            drawFlatBtn(g, font, this.subnetDhcpBtn, mouseX, mouseY);
            drawFlatBtn(g, font, this.subnetSaveBtn, mouseX, mouseY);
            drawFlatBtn(g, font, this.subnetDelBtn, mouseX, mouseY);

            drawValueBox(g, font, this.subnetPortBoxX, this.subnetPortBoxY, this.subnetPortBoxW, FIELD_H,
                    this.cachedSubnetPortLabel, BeyondDesktopTokens.TEXT_PRIMARY);
            drawFlatBtn(g, font, this.subnetPortPrevBtn, mouseX, mouseY);
            drawFlatBtn(g, font, this.subnetPortNextBtn, mouseX, mouseY);
            drawFlatBtn(g, font, this.subnetBindBtn, mouseX, mouseY);

            renderVisibleEditBox(this.subnetNameBox, g, mouseX, mouseY, partialTick);
            renderVisibleEditBox(this.subnetVlanBox, g, mouseX, mouseY, partialTick);
            renderVisibleEditBox(this.subnetCidrBox, g, mouseX, mouseY, partialTick);
            renderVisibleEditBox(this.subnetGatewayBox, g, mouseX, mouseY, partialTick);
            renderVisibleEditBox(this.subnetDhcpRangeBox, g, mouseX, mouseY, partialTick);
        } else {
            renderStaticLabels(g, font);
            drawFlatBtn(g, font, this.routeAddBtn, mouseX, mouseY);
            drawFlatBtn(g, font, this.routeDelBtn, mouseX, mouseY);
            drawFlatBtn(g, font, this.routeToggleBtn, mouseX, mouseY);
            drawFlatBtn(g, font, this.routeSaveBtn, mouseX, mouseY);

            renderStaticRoutesList(g, font, mouseX, mouseY);

            renderVisibleEditBox(this.routeDstCidrBox, g, mouseX, mouseY, partialTick);
            renderVisibleEditBox(this.routeNextHopBox, g, mouseX, mouseY, partialTick);
            renderVisibleEditBox(this.routeMetricBox, g, mouseX, mouseY, partialTick);
        }
    }

    private void renderStaticRoutesList(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        if (this.routeListW <= 4 || this.routeListH <= 8) {
            return;
        }
        BeyondDesktopTokens.drawFlatPanel(g, this.routeListX, this.routeListY, this.routeListW, this.routeListH,
                BeyondDesktopTokens.INPUT_BG, BeyondDesktopTokens.BORDER);

        if (this.filteredRoutes.isEmpty()) {
            drawCenteredText(g, font, "No static routes", this.routeListX, this.routeListY,
                    this.routeListW, this.routeListH, BeyondDesktopTokens.TEXT_MUTED);
            return;
        }

        int rx = this.routeListX + 1;
        int rw = this.routeListW - 2;
        int maxRows = Math.max(1, (this.routeListH - 2) / ROUTE_ROW_H);
        int end = Math.min(this.filteredRoutes.size(), this.routeScrollOffset + maxRows);

        g.enableScissor(rx, this.routeListY + 1, rx + rw, this.routeListY + this.routeListH - 1);
        for (int i = this.routeScrollOffset; i < end; i++) {
            StaticRouteView route = this.filteredRoutes.get(i);
            int ry = this.routeListY + 1 + (i - this.routeScrollOffset) * ROUTE_ROW_H;
            boolean selected = !this.routeDraftNew && route.routeId() == this.selectedRouteId;
            boolean hovered = !selected && mouseX >= rx && mouseX < rx + rw && mouseY >= ry && mouseY < ry + ROUTE_ROW_H;

            int bg = selected
                    ? BeyondDesktopTokens.ROW_SELECTED_BG
                    : (hovered ? BeyondDesktopTokens.ROW_HOVER_BG : ((i & 1) == 1 ? BeyondDesktopTokens.ROW_ALT_BG : BeyondDesktopTokens.INPUT_BG));
            g.fill(rx, ry, rx + rw, ry + ROUTE_ROW_H, bg);
            if (selected) {
                g.fill(rx, ry, rx + 2, ry + ROUTE_ROW_H, BeyondDesktopTokens.BORDER_ACTIVE);
            }
            BeyondDesktopTokens.drawDividerH(g, rx, ry + ROUTE_ROW_H - 1, rw, BeyondDesktopTokens.DIVIDER);

            int stateColor = route.enabled() ? BeyondDesktopTokens.STATUS_ONLINE : BeyondDesktopTokens.TEXT_MUTED;
            g.fill(rx + 4, ry + 5, rx + 7, ry + 8, stateColor);
            if (i < this.cachedRouteLines.size()) {
                g.text(font, this.cachedRouteLines.get(i), rx + 10, ry + 3,
                        route.enabled() ? BeyondDesktopTokens.TEXT_PRIMARY : BeyondDesktopTokens.TEXT_MUTED, false);
            }
            if (i < this.cachedRouteMetrics.size()) {
                String m = this.cachedRouteMetrics.get(i);
                int mw = font.width(m);
                g.text(font, m, rx + rw - 3 - mw, ry + 3, BeyondDesktopTokens.TEXT_SECONDARY, false);
            }
        }
        g.disableScissor();
    }

    private void renderFirewallTab(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY, float partialTick) {
        renderRouterBar(g, font, mouseX, mouseY);
        this.aclTable.render(g, font, mouseX, mouseY);

        if (!this.inspectorVisible) {
            return;
        }
        this.aclInspector.renderFrame(g, font, mouseX, mouseY);
        int tab = this.aclInspector.getActiveTabIndex();
        if (tab == 0) {
            renderStaticLabels(g, font);
            int hdrX = this.aclInspector.bodyRect().x();
            int hdrMaxW = this.aclAddBtn.visible
                    ? Math.max(12, this.aclAddBtn.x - hdrX - 4)
                    : Math.max(12, this.aclInspector.bodyRect().w() - 4);
            String hdr = (font.width(this.cachedAclRuleHeader) <= hdrMaxW)
                    ? this.cachedAclRuleHeader
                    : font.plainSubstrByWidth(this.cachedAclRuleHeader, hdrMaxW);
            g.text(font, hdr, hdrX, this.aclInspector.bodyRect().y(),
                    BeyondDesktopTokens.BORDER_ACTIVE, false);

            drawFlatBtn(g, font, this.aclAddBtn, mouseX, mouseY);
            drawFlatBtn(g, font, this.aclUpBtn, mouseX, mouseY);
            drawFlatBtn(g, font, this.aclDownBtn, mouseX, mouseY);
            drawFlatBtn(g, font, this.aclToggleBtn, mouseX, mouseY);
            drawFlatBtn(g, font, this.aclDelBtn, mouseX, mouseY);

            drawValueBox(g, font, this.aclSrcBoxX, this.aclSrcBoxY, this.aclSrcBoxW, FIELD_H,
                    this.cachedAclSrcVlanText, BeyondDesktopTokens.TEXT_PRIMARY);
            drawFlatBtn(g, font, this.aclSrcPrevBtn, mouseX, mouseY);
            drawFlatBtn(g, font, this.aclSrcNextBtn, mouseX, mouseY);

            drawValueBox(g, font, this.aclDstBoxX, this.aclDstBoxY, this.aclDstBoxW, FIELD_H,
                    this.cachedAclDstVlanText, BeyondDesktopTokens.TEXT_PRIMARY);
            drawFlatBtn(g, font, this.aclDstPrevBtn, mouseX, mouseY);
            drawFlatBtn(g, font, this.aclDstNextBtn, mouseX, mouseY);

            for (int i = 0; i < this.aclPermBtns.length; i++) {
                drawFlatBtn(g, font, this.aclPermBtns[i], mouseX, mouseY);
            }

            drawFlatBtn(g, font, this.aclModeBtn, mouseX, mouseY);
            drawFlatBtn(g, font, this.aclAddFilterBtn, mouseX, mouseY);
            renderVisibleEditBox(this.aclFilterBox, g, mouseX, mouseY, partialTick);

            renderAclFilterChips(g, font, mouseX, mouseY);

            drawValueBox(g, font, this.aclBwBoxX, this.aclBwBoxY, this.aclBwBoxW, FIELD_H,
                    this.cachedAclBwText, BeyondDesktopTokens.STATUS_HIGH_SPEED);
            drawFlatBtn(g, font, this.aclBwPrevBtn, mouseX, mouseY);
            drawFlatBtn(g, font, this.aclBwNextBtn, mouseX, mouseY);
            drawFlatBtn(g, font, this.aclSaveBtn, mouseX, mouseY);
        } else {
            renderStaticLabels(g, font);
            drawFlatBtn(g, font, this.pwrToggleBtn, mouseX, mouseY);

            drawValueBox(g, font, this.pwrSrcBoxX, this.pwrSrcBoxY, this.pwrSrcBoxW, FIELD_H,
                    this.cachedPwrSrcText, BeyondDesktopTokens.STATUS_POE);
            drawFlatBtn(g, font, this.pwrSrcPrevBtn, mouseX, mouseY);
            drawFlatBtn(g, font, this.pwrSrcNextBtn, mouseX, mouseY);

            drawValueBox(g, font, this.pwrDstBoxX, this.pwrDstBoxY, this.pwrDstBoxW, FIELD_H,
                    this.cachedPwrDstText, BeyondDesktopTokens.STATUS_POE);
            drawFlatBtn(g, font, this.pwrDstPrevBtn, mouseX, mouseY);
            drawFlatBtn(g, font, this.pwrDstNextBtn, mouseX, mouseY);

            renderVisibleEditBox(this.pwrCapBox, g, mouseX, mouseY, partialTick);

            if (this.pwrBarW > 4) {
                int fillColor = this.cachedPwrRatio > 0.90
                        ? BeyondDesktopTokens.STATUS_ERROR
                        : (this.cachedPwrRatio > 0.70 ? BeyondDesktopTokens.STATUS_WARN : BeyondDesktopTokens.STATUS_POE);
                BeyondDesktopTokens.drawProgressBar(g, this.pwrBarX, this.pwrBarY, this.pwrBarW, 7,
                        this.cachedPwrRatio, fillColor);
                g.text(font, this.cachedPwrUsageText, this.pwrBarX, this.pwrBarY + 10,
                        BeyondDesktopTokens.TEXT_SECONDARY, false);
            }
            drawFlatBtn(g, font, this.pwrApplyBtn, mouseX, mouseY);
        }
    }

    private void renderAclFilterChips(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        if (this.aclFilterAreaW <= 4 || this.aclFilterAreaH <= 8) {
            return;
        }
        BeyondDesktopTokens.drawFlatPanel(g, this.aclFilterAreaX, this.aclFilterAreaY,
                this.aclFilterAreaW, this.aclFilterAreaH, BeyondDesktopTokens.INPUT_BG, BeyondDesktopTokens.BORDER);

        if (this.aclDraftFilters.isEmpty()) {
            g.text(font, "No pattern filters", this.aclFilterAreaX + 4, this.aclFilterAreaY + 4,
                    BeyondDesktopTokens.TEXT_MUTED, false);
            return;
        }

        g.enableScissor(this.aclFilterAreaX + 1, this.aclFilterAreaY + 1,
                this.aclFilterAreaX + this.aclFilterAreaW - 1, this.aclFilterAreaY + this.aclFilterAreaH - 1);
        for (int i = 0; i < this.aclFilterChipBoxes.size(); i++) {
            ButtonBox chip = this.aclFilterChipBoxes.get(i);
            if (!chip.visible) {
                continue;
            }
            boolean hovered = chip.contains(mouseX, mouseY);
            g.fill(chip.x, chip.y, chip.x + chip.w, chip.y + chip.h,
                    hovered ? BeyondDesktopTokens.ROW_HOVER_BG : BeyondDesktopTokens.ELEVATED_BG);
            g.outline(chip.x, chip.y, chip.w, chip.h,
                    hovered ? BeyondDesktopTokens.STATUS_ERROR : BeyondDesktopTokens.BORDER);
            g.text(font, chip.label, chip.x + 3, chip.y + 2, BeyondDesktopTokens.TEXT_PRIMARY, false);
            g.text(font, "x", chip.x + chip.w - 8, chip.y + 2,
                    hovered ? BeyondDesktopTokens.STATUS_ERROR : BeyondDesktopTokens.TEXT_MUTED, false);
        }
        g.disableScissor();
    }

    private void renderDiagnosticsTab(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY, float partialTick) {
        // Control bar
        DesktopViewportLayout.Rect ctrl = this.traceControlsRect;
        BeyondDesktopTokens.drawFlatPanel(g, ctrl.x(), ctrl.y(), ctrl.w(), ctrl.h(),
                BeyondDesktopTokens.PANEL_BG, BeyondDesktopTokens.BORDER);
        renderStaticLabels(g, font);

        drawValueBox(g, font, this.traceSrcBoxX, this.traceSrcBoxY, this.traceSrcBoxW, FIELD_H,
                this.cachedTraceSrcLabel, BeyondDesktopTokens.TEXT_PRIMARY);
        drawFlatBtn(g, font, this.traceSrcPrevBtn, mouseX, mouseY);
        drawFlatBtn(g, font, this.traceSrcNextBtn, mouseX, mouseY);

        drawValueBox(g, font, this.traceDstBoxX, this.traceDstBoxY, this.traceDstBoxW, FIELD_H,
                this.cachedTraceDstLabel, BeyondDesktopTokens.TEXT_PRIMARY);
        drawFlatBtn(g, font, this.traceDstPrevBtn, mouseX, mouseY);
        drawFlatBtn(g, font, this.traceDstNextBtn, mouseX, mouseY);

        drawValueBox(g, font, this.traceOpBoxX, this.traceOpBoxY, this.traceOpBoxW, FIELD_H,
                this.cachedTraceOpLabel, BeyondDesktopTokens.STATUS_HIGH_SPEED);
        drawFlatBtn(g, font, this.traceOpPrevBtn, mouseX, mouseY);
        drawFlatBtn(g, font, this.traceOpNextBtn, mouseX, mouseY);

        renderVisibleEditBox(this.traceItemBox, g, mouseX, mouseY, partialTick);
        drawFlatBtn(g, font, this.traceRunBtn, mouseX, mouseY);

        // Summary KPI strip
        DesktopViewportLayout.Rect sum = this.traceSummaryRect;
        BeyondDesktopTokens.drawFlatPanel(g, sum.x(), sum.y(), sum.w(), sum.h(),
                BeyondDesktopTokens.ELEVATED_BG, BeyondDesktopTokens.BORDER);
        int badgeY = sum.y() + (sum.h() - BeyondDesktopTokens.BADGE_HEIGHT) / 2;
        int nextX = sum.x() + 6 + BeyondDesktopTokens.drawBadge(g, font, sum.x() + 6, badgeY,
                this.cachedTraceCode, this.cachedTraceCodeColor) + 10;
        int textY = sum.y() + (sum.h() - 8) / 2;
        if (nextX + font.width(this.cachedTraceBottleneck) < sum.right() - 4) {
            g.text(font, this.cachedTraceBottleneck, nextX, textY, BeyondDesktopTokens.STATUS_HIGH_SPEED, false);
            nextX += font.width(this.cachedTraceBottleneck) + 10;
        }
        if (nextX + font.width(this.cachedTraceRtt) < sum.right() - 4) {
            g.text(font, this.cachedTraceRtt, nextX, textY, BeyondDesktopTokens.TEXT_PRIMARY, false);
            nextX += font.width(this.cachedTraceRtt) + 10;
        }
        if (nextX + font.width(this.cachedTraceAcl) < sum.right() - 4) {
            g.text(font, this.cachedTraceAcl, nextX, textY, BeyondDesktopTokens.TEXT_SECONDARY, false);
        }

        // Visual hop-by-hop trace strip
        renderTraceStrip(g, font);

        // Detailed hop table
        this.traceHopTable.render(g, font, mouseX, mouseY);
    }

    private void renderTraceStrip(GuiGraphicsExtractor g, Font font) {
        DesktopViewportLayout.Rect r = this.traceStripRect;
        if (r.w() < 20 || r.h() < 20) {
            return;
        }
        BeyondDesktopTokens.drawFlatPanel(g, r.x(), r.y(), r.w(), r.h(),
                BeyondDesktopTokens.INPUT_BG, BeyondDesktopTokens.BORDER);

        int count = this.cachedHopTitles.size();
        if (count == 0) {
            drawCenteredText(g, font, "No route trace data. Run a diagnostic trace above.",
                    r.x(), r.y(), r.w(), r.h(), BeyondDesktopTokens.TEXT_MUTED);
            return;
        }

        g.enableScissor(r.x() + 1, r.y() + 1, r.right() - 1, r.bottom() - 1);
        int cardH = Math.min(38, Math.max(28, r.h() - 8));
        int cardY = r.y() + (r.h() - cardH) / 2;
        int curX = r.x() + 6 - this.traceStripScrollX;
        int arrowGap = 14;

        for (int i = 0; i < count; i++) {
            int cw = this.cachedHopWidths.get(i);
            int color = this.cachedHopColors.get(i);
            if (curX + cw >= r.x() && curX <= r.right()) {
                BeyondDesktopTokens.drawChamferedBox(g, curX, cardY, cw, cardH,
                        BeyondDesktopTokens.PANEL_BG, color);
                g.fill(curX + 1, cardY + 1, curX + cw - 1, cardY + 3, color);
                g.text(font, this.cachedHopTitles.get(i), curX + 5, cardY + 6, BeyondDesktopTokens.TEXT_PRIMARY, false);
                g.text(font, this.cachedHopBadges.get(i), curX + 5, cardY + 16, BeyondDesktopTokens.TEXT_SECONDARY, false);
                if (cardH >= 34) {
                    g.text(font, this.cachedHopCodes.get(i), curX + 5, cardY + 26, color, false);
                }
            }
            curX += cw;
            if (i < count - 1) {
                int ax = curX + 2;
                int ay = cardY + cardH / 2;
                int arrowColor = this.cachedHopColors.get(i + 1);
                g.fill(ax, ay, ax + arrowGap - 6, ay + 1, arrowColor);
                // Crisp geometric arrowhead (zero Unicode characters)
                g.fill(ax + arrowGap - 6, ay - 2, ax + arrowGap - 5, ay + 3, arrowColor);
                g.fill(ax + arrowGap - 5, ay - 1, ax + arrowGap - 4, ay + 2, arrowColor);
                g.fill(ax + arrowGap - 4, ay, ax + arrowGap - 3, ay + 1, arrowColor);
                curX += arrowGap;
            }
        }
        g.disableScissor();
    }

    private void renderStaticLabels(GuiGraphicsExtractor g, Font font) {
        for (int i = 0; i < this.staticLabelText.size(); i++) {
            g.text(font, this.staticLabelText.get(i),
                    this.staticLabelX.get(i), this.staticLabelY.get(i),
                    this.staticLabelColor.get(i), false);
        }
    }

    private static void renderVisibleEditBox(
            @Nullable EditBox box,
            GuiGraphicsExtractor g,
            int mouseX,
            int mouseY,
            float partialTick
    ) {
        if (box != null && box.visible) {
            box.extractRenderState(g, mouseX, mouseY, partialTick);
        }
    }

    private static void drawFlatBtn(GuiGraphicsExtractor g, Font font, ButtonBox btn, int mouseX, int mouseY) {
        if (!btn.visible) {
            return;
        }
        boolean hovered = btn.contains(mouseX, mouseY);
        int bg;
        int border;
        int textColor;
        if (btn.active) {
            int accent = (btn.accentColor != 0) ? btn.accentColor : BeyondDesktopTokens.BORDER_ACTIVE;
            bg = BeyondDesktopTokens.withAlpha(accent, hovered ? 0x55 : 0x38);
            g.fill(btn.x, btn.y, btn.x + btn.w, btn.y + btn.h, BeyondDesktopTokens.APP_CANVAS);
            border = accent;
            textColor = BeyondDesktopTokens.TEXT_PRIMARY;
        } else {
            bg = hovered ? BeyondDesktopTokens.ROW_HOVER_BG : BeyondDesktopTokens.ELEVATED_BG;
            border = hovered ? (btn.accentColor != 0 ? btn.accentColor : BeyondDesktopTokens.BORDER_ACTIVE) : BeyondDesktopTokens.BORDER;
            textColor = hovered ? BeyondDesktopTokens.TEXT_PRIMARY : BeyondDesktopTokens.TEXT_SECONDARY;
        }
        g.fill(btn.x, btn.y, btn.x + btn.w, btn.y + btn.h, bg);
        g.outline(btn.x, btn.y, btn.w, btn.h, border);
        drawCenteredText(g, font, btn.label, btn.x, btn.y, btn.w, btn.h, textColor);
    }

    private static void drawValueBox(
            GuiGraphicsExtractor g,
            Font font,
            int x,
            int y,
            int w,
            int h,
            String value,
            int textColor
    ) {
        if (w <= 4 || h <= 4) {
            return;
        }
        g.fill(x, y, x + w, y + h, BeyondDesktopTokens.INPUT_BG);
        g.outline(x, y, w, h, BeyondDesktopTokens.BORDER);
        drawCenteredText(g, font, value, x + 2, y, Math.max(0, w - 4), h, textColor);
    }

    private static void drawCenteredText(
            GuiGraphicsExtractor g,
            Font font,
            String text,
            int x,
            int y,
            int w,
            int h,
            int color
    ) {
        if (w <= 2 || text.isEmpty()) {
            return;
        }
        int maxW = Math.max(0, w - 2);
        String shown = (font.width(text) <= maxW) ? text : font.plainSubstrByWidth(text, maxW);
        int tw = font.width(shown);
        int tx = x + Math.max(1, (w - tw) / 2);
        int ty = y + (h - 8) / 2;
        g.text(font, shown, tx, ty, color, false);
    }

    // -------------------------------------------------------------------------
    // Input handling
    // -------------------------------------------------------------------------

    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        if (!this.bounds.contains(mx, my)) {
            clearEditBoxFocus();
            return false;
        }

        // Sub-tab bar
        SubTab[] tabs = SubTab.values();
        for (int i = 0; i < tabs.length; i++) {
            if (this.subTabButtons[i].contains(mx, my)) {
                setActiveSubTab(tabs[i]);
                return true;
            }
        }

        // EditBox focus handling first
        boolean hitAnyBox = false;
        for (int i = 0; i < this.allEditBoxes.length; i++) {
            EditBox box = this.allEditBoxes[i];
            if (box != null && box.visible) {
                boolean inside = mx >= box.getX() && mx < box.getX() + box.getWidth()
                        && my >= box.getY() && my < box.getY() + box.getHeight();
                if (inside) {
                    focusOnly(box);
                    box.mouseClicked(event, doubleClick);
                    hitAnyBox = true;
                    break;
                }
            }
        }
        if (hitAnyBox) {
            return true;
        }
        clearEditBoxFocus();

        if (event.button() != 0) {
            return true;
        }

        return switch (this.activeSubTab) {
            case SUBNETS -> handleSubnetsClick(event, doubleClick);
            case FIREWALL -> handleFirewallClick(event, doubleClick);
            case DIAGNOSTICS -> handleDiagnosticsClick(mx, my);
        };
    }

    private boolean handleRouterBarClick(double mx, double my) {
        if (this.routerPrevBtn.contains(mx, my)) {
            if (this.routerScrollOffset > 0) {
                this.routerScrollOffset--;
                updateRouterBarLayout();
            }
            return true;
        }
        if (this.routerNextBtn.contains(mx, my)) {
            int max = Math.max(0, this.snapshot.routers().size() - 1);
            if (this.routerScrollOffset < max) {
                this.routerScrollOffset++;
                updateRouterBarLayout();
            }
            return true;
        }
        for (int i = 0; i < this.routerPillBoxes.size(); i++) {
            if (this.routerPillBoxes.get(i).contains(mx, my) && i < this.snapshot.routers().size()) {
                selectRouter(this.snapshot.routers().get(i).routerNodeId());
                return true;
            }
        }
        return false;
    }

    private boolean handleSubnetsClick(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        if (handleRouterBarClick(mx, my)) {
            return true;
        }
        if (this.subnetsTable.mouseClicked(event, doubleClick)) {
            return true;
        }
        if (!this.inspectorVisible) {
            return false;
        }
        if (this.subnetInspector.mouseClicked(event)) {
            return true;
        }
        int tab = this.subnetInspector.getActiveTabIndex();
        if (tab == 0) {
            if (this.subnetAddBtn.contains(mx, my)) {
                startNewSubnetDraft();
                return true;
            }
            if (this.subnetDhcpBtn.contains(mx, my)) {
                this.subnetDraftDhcpEnabled = !this.subnetDraftDhcpEnabled;
                refreshSubnetButtonStates();
                return true;
            }
            if (this.subnetSaveBtn.contains(mx, my)) {
                submitSubnetSave();
                return true;
            }
            if (this.subnetDelBtn.contains(mx, my)) {
                submitSubnetDelete();
                return true;
            }
            if (this.subnetPortPrevBtn.contains(mx, my)) {
                cycleRouterPort(-1);
                return true;
            }
            if (this.subnetPortNextBtn.contains(mx, my)) {
                cycleRouterPort(1);
                return true;
            }
            if (this.subnetBindBtn.contains(mx, my)) {
                submitBindRouterInterface();
                return true;
            }
        } else {
            if (this.routeAddBtn.contains(mx, my)) {
                startNewRouteDraft();
                return true;
            }
            if (this.routeDelBtn.contains(mx, my)) {
                submitRouteDelete();
                return true;
            }
            if (this.routeToggleBtn.contains(mx, my)) {
                this.routeDraftEnabled = !this.routeDraftEnabled;
                if (!this.routeDraftNew && this.selectedRouteId > 0 && this.listener != null) {
                    this.listener.onToggleStaticRoute(this.selectedRouterNodeId, this.selectedRouteId, this.routeDraftEnabled);
                }
                refreshRouteButtonStates();
                return true;
            }
            if (this.routeSaveBtn.contains(mx, my)) {
                submitRouteSave();
                return true;
            }
            if (mx >= this.routeListX && mx < this.routeListX + this.routeListW
                    && my >= this.routeListY && my < this.routeListY + this.routeListH) {
                int relY = (int) Math.floor(my) - (this.routeListY + 1);
                int idx = this.routeScrollOffset + (relY / ROUTE_ROW_H);
                if (idx >= 0 && idx < this.filteredRoutes.size()) {
                    StaticRouteView route = this.filteredRoutes.get(idx);
                    this.selectedRouteId = route.routeId();
                    this.routeDraftNew = false;
                    this.routeDraftEnabled = route.enabled();
                    syncDraftToRouteBoxes();
                    refreshRouteButtonStates();
                }
                return true;
            }
        }
        return false;
    }

    private boolean handleFirewallClick(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        if (handleRouterBarClick(mx, my)) {
            return true;
        }
        if (this.aclTable.mouseClicked(event, doubleClick)) {
            return true;
        }
        if (!this.inspectorVisible) {
            return false;
        }
        if (this.aclInspector.mouseClicked(event)) {
            return true;
        }
        int tab = this.aclInspector.getActiveTabIndex();
        if (tab == 0) {
            if (this.aclAddBtn.contains(mx, my)) {
                startNewAclDraft();
                return true;
            }
            if (this.aclUpBtn.contains(mx, my)) {
                if (!this.aclDraftNew && this.selectedAclRuleId > 0 && this.listener != null) {
                    this.listener.onReorderAclRule(this.selectedRouterNodeId, this.selectedAclRuleId, true);
                }
                return true;
            }
            if (this.aclDownBtn.contains(mx, my)) {
                if (!this.aclDraftNew && this.selectedAclRuleId > 0 && this.listener != null) {
                    this.listener.onReorderAclRule(this.selectedRouterNodeId, this.selectedAclRuleId, false);
                }
                return true;
            }
            if (this.aclToggleBtn.contains(mx, my)) {
                this.aclDraftEnabled = !this.aclDraftEnabled;
                if (!this.aclDraftNew && this.selectedAclRuleId > 0 && this.listener != null) {
                    this.listener.onToggleAclRuleEnabled(this.selectedRouterNodeId, this.selectedAclRuleId, this.aclDraftEnabled);
                }
                refreshAclButtonStates();
                return true;
            }
            if (this.aclDelBtn.contains(mx, my)) {
                if (!this.aclDraftNew && this.selectedAclRuleId > 0 && this.listener != null) {
                    this.listener.onDeleteAclRule(this.selectedRouterNodeId, this.selectedAclRuleId);
                }
                return true;
            }
            if (this.aclSrcPrevBtn.contains(mx, my)) {
                this.aclDraftSrcVlanIndex = wrapIndex(this.aclDraftSrcVlanIndex - 1, this.availableVlans.size());
                refreshAclButtonStates();
                return true;
            }
            if (this.aclSrcNextBtn.contains(mx, my)) {
                this.aclDraftSrcVlanIndex = wrapIndex(this.aclDraftSrcVlanIndex + 1, this.availableVlans.size());
                refreshAclButtonStates();
                return true;
            }
            if (this.aclDstPrevBtn.contains(mx, my)) {
                this.aclDraftDstVlanIndex = wrapIndex(this.aclDraftDstVlanIndex - 1, this.availableVlans.size());
                refreshAclButtonStates();
                return true;
            }
            if (this.aclDstNextBtn.contains(mx, my)) {
                this.aclDraftDstVlanIndex = wrapIndex(this.aclDraftDstVlanIndex + 1, this.availableVlans.size());
                refreshAclButtonStates();
                return true;
            }
            for (int i = 0; i < this.aclPermBtns.length; i++) {
                if (this.aclPermBtns[i].contains(mx, my)) {
                    this.aclDraftPermMask ^= PERM_BITS[i];
                    refreshAclButtonStates();
                    return true;
                }
            }
            if (this.aclModeBtn.contains(mx, my)) {
                this.aclDraftFilterMode = nextFilterMode(this.aclDraftFilterMode);
                refreshAclButtonStates();
                return true;
            }
            if (this.aclAddFilterBtn.contains(mx, my)) {
                addAclFilterFromBox();
                return true;
            }
            if (this.aclBwPrevBtn.contains(mx, my)) {
                this.aclDraftBwPresetIndex = wrapIndex(this.aclDraftBwPresetIndex - 1, BW_CAP_PRESETS_MBPS.length);
                refreshAclButtonStates();
                return true;
            }
            if (this.aclBwNextBtn.contains(mx, my)) {
                this.aclDraftBwPresetIndex = wrapIndex(this.aclDraftBwPresetIndex + 1, BW_CAP_PRESETS_MBPS.length);
                refreshAclButtonStates();
                return true;
            }
            if (this.aclSaveBtn.contains(mx, my)) {
                submitAclSave();
                return true;
            }
            for (int i = 0; i < this.aclFilterChipBoxes.size(); i++) {
                if (this.aclFilterChipBoxes.get(i).contains(mx, my)) {
                    int idx = this.aclFilterScroll + i;
                    if (idx >= 0 && idx < this.aclDraftFilters.size()) {
                        this.aclDraftFilters.remove(idx);
                        this.aclFilterScroll = Math.max(0, Math.min(this.aclFilterScroll, Math.max(0, this.aclDraftFilters.size() - 1)));
                        rebuildAclFilterChips();
                    }
                    return true;
                }
            }
        } else {
            if (this.pwrToggleBtn.contains(mx, my)) {
                this.pwrDraftEnabled = !this.pwrDraftEnabled;
                refreshPowerBridgeButtonStates();
                return true;
            }
            if (this.pwrSrcPrevBtn.contains(mx, my)) {
                this.pwrDraftSrcVlanIndex = wrapIndex(this.pwrDraftSrcVlanIndex - 1, this.availableVlans.size());
                refreshPowerBridgeButtonStates();
                return true;
            }
            if (this.pwrSrcNextBtn.contains(mx, my)) {
                this.pwrDraftSrcVlanIndex = wrapIndex(this.pwrDraftSrcVlanIndex + 1, this.availableVlans.size());
                refreshPowerBridgeButtonStates();
                return true;
            }
            if (this.pwrDstPrevBtn.contains(mx, my)) {
                this.pwrDraftDstVlanIndex = wrapIndex(this.pwrDraftDstVlanIndex - 1, this.availableVlans.size());
                refreshPowerBridgeButtonStates();
                return true;
            }
            if (this.pwrDstNextBtn.contains(mx, my)) {
                this.pwrDraftDstVlanIndex = wrapIndex(this.pwrDraftDstVlanIndex + 1, this.availableVlans.size());
                refreshPowerBridgeButtonStates();
                return true;
            }
            if (this.pwrApplyBtn.contains(mx, my)) {
                submitPowerBridgeApply();
                return true;
            }
        }
        return false;
    }

    private boolean handleDiagnosticsClick(double mx, double my) {
        int deviceCount = this.snapshot.traceDevices().size();
        if (this.traceSrcPrevBtn.contains(mx, my) && deviceCount > 0) {
            this.traceSrcIndex = wrapIndex(this.traceSrcIndex - 1, deviceCount);
            refreshTraceSelectorLabels();
            return true;
        }
        if (this.traceSrcNextBtn.contains(mx, my) && deviceCount > 0) {
            this.traceSrcIndex = wrapIndex(this.traceSrcIndex + 1, deviceCount);
            refreshTraceSelectorLabels();
            return true;
        }
        if (this.traceDstPrevBtn.contains(mx, my) && deviceCount > 0) {
            this.traceDstIndex = wrapIndex(this.traceDstIndex - 1, deviceCount);
            refreshTraceSelectorLabels();
            return true;
        }
        if (this.traceDstNextBtn.contains(mx, my) && deviceCount > 0) {
            this.traceDstIndex = wrapIndex(this.traceDstIndex + 1, deviceCount);
            refreshTraceSelectorLabels();
            return true;
        }
        if (this.traceOpPrevBtn.contains(mx, my)) {
            this.traceOpIndex = wrapIndex(this.traceOpIndex - 1, TRACE_OPERATIONS.length);
            refreshTraceSelectorLabels();
            return true;
        }
        if (this.traceOpNextBtn.contains(mx, my)) {
            this.traceOpIndex = wrapIndex(this.traceOpIndex + 1, TRACE_OPERATIONS.length);
            refreshTraceSelectorLabels();
            return true;
        }
        if (this.traceRunBtn.contains(mx, my)) {
            submitRunTrace();
            return true;
        }
        return false;
    }

    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        return switch (this.activeSubTab) {
            case SUBNETS -> this.subnetsTable.mouseDragged(event, dragX, dragY);
            case FIREWALL -> this.aclTable.mouseDragged(event, dragX, dragY);
            case DIAGNOSTICS -> this.traceHopTable.mouseDragged(event, dragX, dragY);
        };
    }

    public boolean mouseReleased(MouseButtonEvent event) {
        boolean handled = this.subnetsTable.mouseReleased(event);
        handled |= this.aclTable.mouseReleased(event);
        handled |= this.traceHopTable.mouseReleased(event);
        return handled;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!this.bounds.contains(mouseX, mouseY) || scrollY == 0.0) {
            return false;
        }
        int delta = (scrollY > 0.0) ? -1 : 1;
        switch (this.activeSubTab) {
            case SUBNETS -> {
                if (this.subnetsTable.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
                    return true;
                }
                if (this.inspectorVisible && this.subnetInspector.getActiveTabIndex() == 1
                        && mouseX >= this.routeListX && mouseX < this.routeListX + this.routeListW
                        && mouseY >= this.routeListY && mouseY < this.routeListY + this.routeListH) {
                    int maxScroll = Math.max(0, this.filteredRoutes.size() - Math.max(1, this.routeVisibleCount));
                    this.routeScrollOffset = clampInt(this.routeScrollOffset + delta, 0, maxScroll);
                    return true;
                }
            }
            case FIREWALL -> {
                if (this.aclTable.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
                    return true;
                }
                if (this.inspectorVisible && this.aclInspector.getActiveTabIndex() == 0
                        && mouseX >= this.aclFilterAreaX && mouseX < this.aclFilterAreaX + this.aclFilterAreaW
                        && mouseY >= this.aclFilterAreaY && mouseY < this.aclFilterAreaY + this.aclFilterAreaH) {
                    this.aclFilterScroll = clampInt(this.aclFilterScroll + delta, 0, Math.max(0, this.aclDraftFilters.size() - 1));
                    rebuildAclFilterChips();
                    return true;
                }
            }
            case DIAGNOSTICS -> {
                if (this.traceStripRect.contains(mouseX, mouseY) && this.traceMaxStripScrollX > 0) {
                    this.traceStripScrollX = clampInt(this.traceStripScrollX + delta * 36, 0, this.traceMaxStripScrollX);
                    return true;
                }
                if (this.traceHopTable.mouseScrolled(mouseX, mouseY, scrollX, scrollY)) {
                    return true;
                }
            }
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
        if (event.key() == GLFW_KEY_ENTER || event.key() == GLFW_KEY_KP_ENTER) {
            if (focused == this.aclFilterBox) {
                addAclFilterFromBox();
                return true;
            }
            if (focused == this.traceItemBox) {
                submitRunTrace();
                return true;
            }
        }
        focused.keyPressed(event);
        return true;
    }

    public boolean charTyped(CharacterEvent event) {
        EditBox focused = findFocusedBox();
        if (focused == null) {
            return false;
        }
        focused.charTyped(event);
        return true;
    }

    // -------------------------------------------------------------------------
    // Action dispatch helpers
    // -------------------------------------------------------------------------

    private void handleSubnetRowClick(long rowId) {
        this.selectedSubnetId = (int) rowId;
        this.subnetDraftNew = false;
        SubnetView view = findSelectedSubnet();
        if (view != null) {
            this.subnetDraftDhcpEnabled = view.dhcpEnabled();
            selectPortCursorForSubnet(view);
        }
        syncDraftToSubnetBoxes();
        refreshSubnetButtonStates();
    }

    private void handleAclRowClick(long rowId) {
        this.selectedAclRuleId = (int) rowId;
        this.aclDraftNew = false;
        AclRuleView rule = findSelectedAclRule();
        if (rule != null) {
            loadAclRuleIntoDraft(rule);
        }
        refreshAclButtonStates();
        rebuildAclFilterChips();
    }

    private void startNewSubnetDraft() {
        this.subnetDraftNew = true;
        this.selectedSubnetId = -1;
        this.subnetDraftDhcpEnabled = true;
        if (this.subnetNameBox != null) {
            this.subnetNameBox.setValue("NEW-LAN");
        }
        if (this.subnetVlanBox != null) {
            this.subnetVlanBox.setValue("30");
        }
        if (this.subnetCidrBox != null) {
            this.subnetCidrBox.setValue("10.0.30.0/24");
        }
        if (this.subnetGatewayBox != null) {
            this.subnetGatewayBox.setValue("10.0.30.1");
        }
        if (this.subnetDhcpRangeBox != null) {
            this.subnetDhcpRangeBox.setValue("10.0.30.10-250");
        }
        refreshSubnetButtonStates();
    }

    private void submitSubnetSave() {
        if (this.listener == null || this.selectedRouterNodeId < 0L) {
            return;
        }
        int id = this.subnetDraftNew ? 0 : Math.max(0, this.selectedSubnetId);
        String name = getBoxText(this.subnetNameBox, "LAN").trim();
        int vlan = clampInt(parseInt(this.subnetVlanBox, 10), 1, 4094);
        String cidr = getBoxText(this.subnetCidrBox, "10.0.10.0/24").trim();
        String gw = getBoxText(this.subnetGatewayBox, "10.0.10.1").trim();
        String dhcpRange = getBoxText(this.subnetDhcpRangeBox, "").trim();
        this.listener.onUpsertSubnet(this.selectedRouterNodeId, id, name, vlan, cidr, gw, this.subnetDraftDhcpEnabled, dhcpRange);
    }

    private void submitSubnetDelete() {
        if (this.listener != null && !this.subnetDraftNew && this.selectedSubnetId > 0) {
            this.listener.onDeleteSubnet(this.selectedRouterNodeId, this.selectedSubnetId);
        }
    }

    private void cycleRouterPort(int delta) {
        RouterView router = findSelectedRouter();
        if (router == null || router.ports().isEmpty()) {
            this.subnetDraftPortCursor = 0;
            refreshSubnetButtonStates();
            return;
        }
        this.subnetDraftPortCursor = wrapIndex(this.subnetDraftPortCursor + delta, router.ports().size());
        refreshSubnetButtonStates();
    }

    private void submitBindRouterInterface() {
        if (this.listener == null) {
            return;
        }
        RouterView router = findSelectedRouter();
        SubnetView subnet = findSelectedSubnet();
        if (router == null || subnet == null || router.ports().isEmpty()) {
            return;
        }
        int idx = clampInt(this.subnetDraftPortCursor, 0, router.ports().size() - 1);
        RouterPortView port = router.ports().get(idx);
        this.listener.onBindRouterInterface(router.routerNodeId(), port.portIndex(), subnet.subnetId(), subnet.vlanId());
    }

    private void startNewRouteDraft() {
        this.routeDraftNew = true;
        this.selectedRouteId = -1;
        this.routeDraftEnabled = true;
        if (this.routeDstCidrBox != null) {
            this.routeDstCidrBox.setValue("10.0.99.0/24");
        }
        if (this.routeNextHopBox != null) {
            this.routeNextHopBox.setValue("10.0.1.2");
        }
        if (this.routeMetricBox != null) {
            this.routeMetricBox.setValue("10");
        }
        refreshRouteButtonStates();
    }

    private void submitRouteSave() {
        if (this.listener == null || this.selectedRouterNodeId < 0L) {
            return;
        }
        int id = this.routeDraftNew ? 0 : Math.max(0, this.selectedRouteId);
        String dst = getBoxText(this.routeDstCidrBox, "10.0.20.0/24").trim();
        String nh = getBoxText(this.routeNextHopBox, "10.0.1.2").trim();
        int metric = clampInt(parseInt(this.routeMetricBox, 10), 0, 65535);
        this.listener.onUpsertStaticRoute(this.selectedRouterNodeId, id, dst, nh, metric, this.routeDraftEnabled);
    }

    private void submitRouteDelete() {
        if (this.listener != null && !this.routeDraftNew && this.selectedRouteId > 0) {
            this.listener.onDeleteStaticRoute(this.selectedRouterNodeId, this.selectedRouteId);
        }
    }

    private void startNewAclDraft() {
        this.aclDraftNew = true;
        this.selectedAclRuleId = -1;
        this.aclDraftPriority = (this.filteredAclRules.size() + 1) * 10;
        this.aclDraftEnabled = true;
        this.aclDraftSrcVlanIndex = 0;
        this.aclDraftDstVlanIndex = (this.availableVlans.size() > 1) ? 1 : 0;
        this.aclDraftPermMask = PERM_VIEW | PERM_PUSH;
        this.aclDraftFilterMode = FILTER_ALLOW_ALL;
        this.aclDraftFilters.clear();
        this.aclFilterScroll = 0;
        this.aclDraftBwPresetIndex = 0;
        if (this.aclFilterBox != null) {
            this.aclFilterBox.setValue("");
        }
        refreshAclButtonStates();
        rebuildAclFilterChips();
    }

    private void addAclFilterFromBox() {
        if (this.aclFilterBox == null) {
            return;
        }
        String pattern = this.aclFilterBox.getValue().trim();
        if (!pattern.isEmpty() && !this.aclDraftFilters.contains(pattern)) {
            this.aclDraftFilters.add(pattern);
            rebuildAclFilterChips();
        }
        this.aclFilterBox.setValue("");
    }

    private void submitAclSave() {
        if (this.listener == null || this.selectedRouterNodeId < 0L) {
            return;
        }
        int id = this.aclDraftNew ? 0 : Math.max(0, this.selectedAclRuleId);
        int srcVlan = vlanAt(this.aclDraftSrcVlanIndex);
        int dstVlan = vlanAt(this.aclDraftDstVlanIndex);
        long bwCap = BW_CAP_PRESETS_MBPS[clampInt(this.aclDraftBwPresetIndex, 0, BW_CAP_PRESETS_MBPS.length - 1)];
        this.listener.onUpsertAclRule(
                this.selectedRouterNodeId,
                id,
                this.aclDraftPriority,
                this.aclDraftEnabled,
                srcVlan,
                dstVlan,
                this.aclDraftPermMask,
                this.aclDraftFilterMode,
                List.copyOf(this.aclDraftFilters),
                bwCap
        );
    }

    private void submitPowerBridgeApply() {
        if (this.listener == null || this.selectedRouterNodeId < 0L) {
            return;
        }
        int srcVlan = vlanAt(this.pwrDraftSrcVlanIndex);
        int dstVlan = vlanAt(this.pwrDraftDstVlanIndex);
        long capFe = Math.max(0L, parseLong(this.pwrCapBox, 25_000L));
        this.listener.onSetPowerBridge(this.selectedRouterNodeId, this.pwrDraftEnabled, srcVlan, dstVlan, capFe);
    }

    private void submitRunTrace() {
        if (this.listener == null || this.snapshot.traceDevices().isEmpty()) {
            return;
        }
        TraceDeviceView src = this.snapshot.traceDevices().get(clampInt(this.traceSrcIndex, 0, this.snapshot.traceDevices().size() - 1));
        TraceDeviceView dst = this.snapshot.traceDevices().get(clampInt(this.traceDstIndex, 0, this.snapshot.traceDevices().size() - 1));
        String op = TRACE_OPERATIONS[clampInt(this.traceOpIndex, 0, TRACE_OPERATIONS.length - 1)];
        String itemId = getBoxText(this.traceItemBox, "").trim();
        this.listener.onRunRouteTrace(src.deviceNodeId(), dst.deviceNodeId(), op, itemId);
    }

    // -------------------------------------------------------------------------
    // Layout calculation (no allocations during render)
    // -------------------------------------------------------------------------

    private void updateLayout() {
        DesktopViewportLayout.Rect b = this.bounds;
        if (b.isEmpty()) {
            hideAllWidgets();
            return;
        }

        int tabBarH = Math.min(SUBTAB_BAR_H, b.h());
        this.subTabBarRect = new DesktopViewportLayout.Rect(b.x(), b.y(), b.w(), tabBarH);
        int baseTabW = b.w() / 3;
        int remTabW = b.w() - (baseTabW * 3);
        boolean needsCompact = b.w() < 460;
        if (!needsCompact && this.font != null) {
            for (int i = 0; i < 3; i++) {
                int cellW = baseTabW + (i < remTabW ? 1 : 0);
                if (this.font.width(SUBTAB_LABELS[i]) + 10 > cellW) {
                    needsCompact = true;
                    break;
                }
            }
        }
        this.compactSubTabs = needsCompact;
        int curTabX = b.x();
        for (int i = 0; i < 3; i++) {
            int tw = baseTabW + (i < remTabW ? 1 : 0);
            String label = this.compactSubTabs ? SUBTAB_COMPACT_LABELS[i] : SUBTAB_LABELS[i];
            int maxLabelW = Math.max(8, tw - 8);
            if (this.compactSubTabs && this.font != null && this.font.width(label) > maxLabelW) {
                label = SUBTAB_ULTRA_COMPACT_LABELS[i];
            }
            label = clipText(label, maxLabelW);
            this.subTabButtons[i].set(curTabX, b.y(), tw, tabBarH, label, true, this.activeSubTab.ordinal() == i,
                    BeyondDesktopTokens.BORDER_ACTIVE);
            curTabX += tw;
        }

        int bodyY = b.y() + tabBarH;
        int bodyH = Math.max(0, b.h() - tabBarH);
        this.mainAreaRect = new DesktopViewportLayout.Rect(b.x(), bodyY, b.w(), bodyH);

        this.staticLabelText.clear();
        this.staticLabelX.clear();
        this.staticLabelY.clear();
        this.staticLabelColor.clear();
        hideAllButtonsExceptSubTabs();

        switch (this.activeSubTab) {
            case SUBNETS -> layoutSubnetsTab(bodyY, bodyH);
            case FIREWALL -> layoutFirewallTab(bodyY, bodyH);
            case DIAGNOSTICS -> layoutDiagnosticsTab(bodyY, bodyH);
        }
    }

    private void layoutSubnetsTab(int bodyY, int bodyH) {
        DesktopViewportLayout.Rect b = this.bounds;
        int barH = Math.min(ROUTER_BAR_H, bodyH);
        this.routerBarRect = new DesktopViewportLayout.Rect(b.x(), bodyY, b.w(), barH);
        updateRouterBarLayout();

        int contentY = bodyY + barH;
        int contentH = Math.max(0, bodyH - barH);
        int inspW = computeInspectorWidth(b.w());
        this.inspectorVisible = inspW > 0;
        int tableW = b.w() - inspW;
        this.subnetsTable.setBounds(b.x(), contentY, tableW, contentH);
        this.subnetInspector.setBounds(b.x() + tableW, contentY, inspW, contentH);

        if (!this.inspectorVisible) {
            return;
        }
        DesktopViewportLayout.Rect ir = this.subnetInspector.bodyRect();
        if (ir.w() < 60 || ir.h() < 40) {
            return;
        }

        int tab = this.subnetInspector.getActiveTabIndex();
        if (tab == 0) {
            int x = ir.x();
            int y = ir.y();
            int w = ir.w();
            this.subnetAddBtn.set(x + w - 54, y - 2, 54, 11, "+ SUBNET", true, this.subnetDraftNew, BeyondDesktopTokens.STATUS_ONLINE);

            int curY = y + 11;
            addStaticLabel("NAME", x, curY, BeyondDesktopTokens.TEXT_MUTED);
            addStaticLabel("VLAN", x + w - 34, curY, BeyondDesktopTokens.TEXT_MUTED);
            curY += 8;
            int vlanW = 34;
            int nameW = Math.max(30, w - vlanW - 4);
            placeBox(this.subnetNameBox, x, curY, nameW, FIELD_H);
            placeBox(this.subnetVlanBox, x + nameW + 4, curY, vlanW, FIELD_H);
            curY += FIELD_H + 2;

            addStaticLabel("CIDR", x, curY, BeyondDesktopTokens.TEXT_MUTED);
            curY += 8;
            placeBox(this.subnetCidrBox, x, curY, w, FIELD_H);
            curY += FIELD_H + 2;

            addStaticLabel("GATEWAY", x, curY, BeyondDesktopTokens.TEXT_MUTED);
            curY += 8;
            placeBox(this.subnetGatewayBox, x, curY, w, FIELD_H);
            curY += FIELD_H + 2;

            int dhcpBtnW = 56;
            this.subnetDhcpBtn.set(x, curY, dhcpBtnW, FIELD_H,
                    this.subnetDraftDhcpEnabled ? "DHCP: ON" : "DHCP: OFF",
                    true, this.subnetDraftDhcpEnabled, BeyondDesktopTokens.STATUS_ONLINE);
            placeBox(this.subnetDhcpRangeBox, x + dhcpBtnW + 3, curY, Math.max(24, w - dhcpBtnW - 3), FIELD_H);
            curY += FIELD_H + 3;

            int halfW = (w - 3) / 2;
            this.subnetSaveBtn.set(x, curY, halfW, BUTTON_H, this.subnetDraftNew ? "CREATE" : "SAVE",
                    true, true, BeyondDesktopTokens.BORDER_ACTIVE);
            this.subnetDelBtn.set(x + halfW + 3, curY, w - halfW - 3, BUTTON_H, "DELETE",
                    !this.subnetDraftNew && this.selectedSubnetId > 0, false, BeyondDesktopTokens.STATUS_ERROR);
            curY += BUTTON_H + 4;

            if (curY + 21 <= ir.bottom()) {
                addStaticLabel("PORT / SVI BIND", x, curY, BeyondDesktopTokens.TEXT_MUTED);
                curY += 9;
                int arrowW = 12;
                int bindW = 34;
                this.subnetPortPrevBtn.set(x, curY, arrowW, FIELD_H, "<", true, false, 0);
                this.subnetPortBoxX = x + arrowW + 2;
                this.subnetPortBoxY = curY;
                this.subnetPortBoxW = Math.max(20, w - (arrowW * 2) - bindW - 8);
                this.subnetPortNextBtn.set(this.subnetPortBoxX + this.subnetPortBoxW + 2, curY, arrowW, FIELD_H, ">", true, false, 0);
                this.subnetBindBtn.set(x + w - bindW, curY, bindW, FIELD_H, "BIND", true, false, BeyondDesktopTokens.STATUS_L3);
            }
            refreshSubnetButtonStates();
        } else {
            int x = ir.x();
            int y = ir.y();
            int w = ir.w();
            addStaticLabel("STATIC ROUTES", x, y + 1, BeyondDesktopTokens.BORDER_ACTIVE);
            this.routeAddBtn.set(x + w - 50, y - 2, 50, 11, "+ ROUTE", true, this.routeDraftNew, BeyondDesktopTokens.STATUS_ONLINE);

            int formH = 62;
            int listY = y + 11;
            int listH = Math.max(28, ir.h() - 11 - formH);
            this.routeListX = x;
            this.routeListY = listY;
            this.routeListW = w;
            this.routeListH = listH;
            this.routeVisibleCount = Math.max(1, (listH - 2) / ROUTE_ROW_H);

            int fy = listY + listH + 4;
            addStaticLabel("DST CIDR", x, fy, BeyondDesktopTokens.TEXT_MUTED);
            fy += 9;
            placeBox(this.routeDstCidrBox, x, fy, w, FIELD_H);
            fy += FIELD_H + 3;

            int metricW = 34;
            int nhW = Math.max(30, w - metricW - 4);
            placeBox(this.routeNextHopBox, x, fy, nhW, FIELD_H);
            placeBox(this.routeMetricBox, x + nhW + 4, fy, metricW, FIELD_H);
            fy += FIELD_H + 4;

            int btnW = (w - 6) / 3;
            this.routeToggleBtn.set(x, fy, btnW, BUTTON_H, this.routeDraftEnabled ? "ON" : "OFF",
                    true, this.routeDraftEnabled, BeyondDesktopTokens.STATUS_ONLINE);
            this.routeSaveBtn.set(x + btnW + 3, fy, btnW, BUTTON_H, this.routeDraftNew ? "ADD" : "SAVE",
                    true, true, BeyondDesktopTokens.BORDER_ACTIVE);
            this.routeDelBtn.set(x + (btnW * 2) + 6, fy, w - (btnW * 2) - 6, BUTTON_H, "DEL",
                    !this.routeDraftNew && this.selectedRouteId > 0, false, BeyondDesktopTokens.STATUS_ERROR);
            refreshRouteButtonStates();
        }
    }

    private void layoutFirewallTab(int bodyY, int bodyH) {
        DesktopViewportLayout.Rect b = this.bounds;
        int barH = Math.min(ROUTER_BAR_H, bodyH);
        this.routerBarRect = new DesktopViewportLayout.Rect(b.x(), bodyY, b.w(), barH);
        updateRouterBarLayout();

        int contentY = bodyY + barH;
        int contentH = Math.max(0, bodyH - barH);
        int inspW = computeInspectorWidth(b.w());
        this.inspectorVisible = inspW > 0;
        int tableW = b.w() - inspW;
        this.aclTable.setBounds(b.x(), contentY, tableW, contentH);
        this.aclInspector.setBounds(b.x() + tableW, contentY, inspW, contentH);

        if (!this.inspectorVisible) {
            return;
        }
        DesktopViewportLayout.Rect ir = this.aclInspector.bodyRect();
        if (ir.w() < 60 || ir.h() < 40) {
            return;
        }

        int tab = this.aclInspector.getActiveTabIndex();
        if (tab == 0) {
            int x = ir.x();
            int y = ir.y();
            int w = ir.w();
            int btnY = y - 1;
            this.aclAddBtn.set(x + w - 40, btnY, 40, 11, "+RULE", true, this.aclDraftNew, BeyondDesktopTokens.STATUS_ONLINE);

            int curY = y + 11;
            int actionW = (w - 9) / 4;
            this.aclUpBtn.set(x, curY, actionW, BUTTON_H - 1, "UP", !this.aclDraftNew && this.selectedAclRuleId > 0, false, 0);
            this.aclDownBtn.set(x + actionW + 3, curY, actionW, BUTTON_H - 1, "DN", !this.aclDraftNew && this.selectedAclRuleId > 0, false, 0);
            this.aclToggleBtn.set(x + (actionW * 2) + 6, curY, actionW, BUTTON_H - 1,
                    this.aclDraftEnabled ? "ON" : "OFF", true, this.aclDraftEnabled, BeyondDesktopTokens.STATUS_ONLINE);
            this.aclDelBtn.set(x + (actionW * 3) + 9, curY, w - (actionW * 3) - 9, BUTTON_H - 1,
                    "DEL", !this.aclDraftNew && this.selectedAclRuleId > 0, false, BeyondDesktopTokens.STATUS_ERROR);
            curY += BUTTON_H + 2;

            addStaticLabel("SRC VLAN", x, curY, BeyondDesktopTokens.TEXT_MUTED);
            int rightHalfX = x + (w / 2) + 2;
            addStaticLabel("DST VLAN", rightHalfX, curY, BeyondDesktopTokens.TEXT_MUTED);
            curY += 8;

            int selW = (w - 4) / 2;
            int ar = 11;
            this.aclSrcPrevBtn.set(x, curY, ar, FIELD_H, "<", true, false, 0);
            this.aclSrcBoxX = x + ar + 1;
            this.aclSrcBoxY = curY;
            this.aclSrcBoxW = Math.max(16, selW - (ar * 2) - 2);
            this.aclSrcNextBtn.set(this.aclSrcBoxX + this.aclSrcBoxW + 1, curY, ar, FIELD_H, ">", true, false, 0);

            int dx = x + selW + 4;
            int dw = w - selW - 4;
            this.aclDstPrevBtn.set(dx, curY, ar, FIELD_H, "<", true, false, 0);
            this.aclDstBoxX = dx + ar + 1;
            this.aclDstBoxY = curY;
            this.aclDstBoxW = Math.max(16, dw - (ar * 2) - 2);
            this.aclDstNextBtn.set(this.aclDstBoxX + this.aclDstBoxW + 1, curY, ar, FIELD_H, ">", true, false, 0);
            curY += FIELD_H + 3;

            // Permission toggle chips arranged in 2 readable rows (VIEW/PULL/PUSH and CR-REQ/CR-PRV).
            int row1ChipW = (w - 4) / 3;
            int px = x;
            for (int i = 0; i < 3; i++) {
                int cw = (i == 2) ? (x + w - px) : row1ChipW;
                boolean on = (this.aclDraftPermMask & PERM_BITS[i]) != 0;
                this.aclPermBtns[i].set(px, curY, cw, 11, PERM_LABELS[i], true, on, BeyondDesktopTokens.STATUS_ONLINE);
                px += cw + 2;
            }
            curY += 13;
            int row2ChipW = (w - 2) / 2;
            for (int i = 0; i < 2; i++) {
                int permIdx = 3 + i;
                int rx = (i == 0) ? x : (x + row2ChipW + 2);
                int cw = (i == 0) ? row2ChipW : (w - row2ChipW - 2);
                boolean on = (this.aclDraftPermMask & PERM_BITS[permIdx]) != 0;
                this.aclPermBtns[permIdx].set(rx, curY, cw, 11, PERM_LABELS[permIdx], true, on, BeyondDesktopTokens.STATUS_ONLINE);
            }
            curY += 13;

            // Filter mode + pattern EditBox + add button
            int modeW = Math.min(62, Math.max(46, w / 2 - 4));
            this.aclModeBtn.set(x, curY, modeW, FIELD_H, this.aclDraftFilterMode,
                    true, !FILTER_ALLOW_ALL.equals(this.aclDraftFilterMode), BeyondDesktopTokens.STATUS_WARN);
            int addW = 14;
            int boxX = x + modeW + 2;
            int boxW = Math.max(24, w - modeW - addW - 4);
            placeBox(this.aclFilterBox, boxX, curY, boxW, FIELD_H);
            this.aclAddFilterBtn.set(x + w - addW, curY, addW, FIELD_H, "+", true, false, BeyondDesktopTokens.STATUS_ONLINE);
            curY += FIELD_H + 3;

            // Bottom row anchored: BW cap selector + SAVE
            int bottomY = ir.bottom() - BUTTON_H;
            int saveW = 44;
            int bwTotalW = Math.max(40, w - saveW - 4);
            this.aclBwPrevBtn.set(x, bottomY, ar, BUTTON_H, "<", true, false, 0);
            this.aclBwBoxX = x + ar + 1;
            this.aclBwBoxY = bottomY;
            this.aclBwBoxW = Math.max(20, bwTotalW - (ar * 2) - 2);
            this.aclBwNextBtn.set(this.aclBwBoxX + this.aclBwBoxW + 1, bottomY, ar, BUTTON_H, ">", true, false, 0);
            this.aclSaveBtn.set(x + w - saveW, bottomY, saveW, BUTTON_H, "SAVE",
                    true, true, BeyondDesktopTokens.BORDER_ACTIVE);

            // Filter chip area fills remaining middle space
            this.aclFilterAreaX = x;
            this.aclFilterAreaY = curY;
            this.aclFilterAreaW = w;
            this.aclFilterAreaH = Math.max(14, bottomY - 3 - curY);
            rebuildAclFilterChips();
            refreshAclButtonStates();
        } else {
            int x = ir.x();
            int y = ir.y();
            int w = ir.w();
            addStaticLabel("INTER-SUBNET POWER BRIDGE", x, y, BeyondDesktopTokens.STATUS_POE);
            int curY = y + 12;
            this.pwrToggleBtn.set(x, curY, w, BUTTON_H,
                    this.pwrDraftEnabled ? "BRIDGE: ENABLED" : "BRIDGE: DISABLED",
                    true, this.pwrDraftEnabled, BeyondDesktopTokens.STATUS_POE);
            curY += BUTTON_H + 6;

            int ar = 12;
            addStaticLabel("SRC SUBNET VLAN", x, curY, BeyondDesktopTokens.TEXT_MUTED);
            curY += 9;
            this.pwrSrcPrevBtn.set(x, curY, ar, FIELD_H, "<", true, false, 0);
            this.pwrSrcBoxX = x + ar + 2;
            this.pwrSrcBoxY = curY;
            this.pwrSrcBoxW = Math.max(20, w - (ar * 2) - 4);
            this.pwrSrcNextBtn.set(this.pwrSrcBoxX + this.pwrSrcBoxW + 2, curY, ar, FIELD_H, ">", true, false, 0);
            curY += FIELD_H + 5;

            addStaticLabel("DST SUBNET VLAN", x, curY, BeyondDesktopTokens.TEXT_MUTED);
            curY += 9;
            this.pwrDstPrevBtn.set(x, curY, ar, FIELD_H, "<", true, false, 0);
            this.pwrDstBoxX = x + ar + 2;
            this.pwrDstBoxY = curY;
            this.pwrDstBoxW = Math.max(20, w - (ar * 2) - 4);
            this.pwrDstNextBtn.set(this.pwrDstBoxX + this.pwrDstBoxW + 2, curY, ar, FIELD_H, ">", true, false, 0);
            curY += FIELD_H + 5;

            addStaticLabel("POWER CAP (FE/t)", x, curY, BeyondDesktopTokens.TEXT_MUTED);
            curY += 9;
            placeBox(this.pwrCapBox, x, curY, w, FIELD_H);
            curY += FIELD_H + 6;

            this.pwrBarX = x;
            this.pwrBarY = curY;
            this.pwrBarW = w;
            curY += 22;

            this.pwrApplyBtn.set(x, curY, w, BUTTON_H + 1, "APPLY POWER BRIDGE",
                    true, true, BeyondDesktopTokens.STATUS_POE);
            refreshPowerBridgeButtonStates();
        }
    }

    private void layoutDiagnosticsTab(int bodyY, int bodyH) {
        DesktopViewportLayout.Rect b = this.bounds;
        this.inspectorVisible = false;
        int pad = 4;
        int ctrlH = Math.min(44, Math.max(36, bodyH / 4));
        this.traceControlsRect = new DesktopViewportLayout.Rect(b.x() + pad, bodyY + pad, Math.max(0, b.w() - pad * 2), ctrlH);
        DesktopViewportLayout.Rect c = this.traceControlsRect;

        int innerX = c.x() + 5;
        int innerW = Math.max(40, c.w() - 10);
        int halfW = (innerW - 8) / 2;
        int ar = 12;

        // Row 1: SRC & DST device selectors
        int row1Y = c.y() + 6;
        addStaticLabel("SRC", innerX, row1Y + 2, BeyondDesktopTokens.TEXT_MUTED);
        int srcStartX = innerX + 22;
        int srcSelW = Math.max(40, halfW - 22);
        this.traceSrcPrevBtn.set(srcStartX, row1Y, ar, FIELD_H, "<", true, false, 0);
        this.traceSrcBoxX = srcStartX + ar + 1;
        this.traceSrcBoxY = row1Y;
        this.traceSrcBoxW = Math.max(16, srcSelW - (ar * 2) - 2);
        this.traceSrcNextBtn.set(this.traceSrcBoxX + this.traceSrcBoxW + 1, row1Y, ar, FIELD_H, ">", true, false, 0);

        int dstLabelX = innerX + halfW + 8;
        addStaticLabel("DST", dstLabelX, row1Y + 2, BeyondDesktopTokens.TEXT_MUTED);
        int dstStartX = dstLabelX + 22;
        int dstSelW = Math.max(40, innerX + innerW - dstStartX);
        this.traceDstPrevBtn.set(dstStartX, row1Y, ar, FIELD_H, "<", true, false, 0);
        this.traceDstBoxX = dstStartX + ar + 1;
        this.traceDstBoxY = row1Y;
        this.traceDstBoxW = Math.max(16, dstSelW - (ar * 2) - 2);
        this.traceDstNextBtn.set(this.traceDstBoxX + this.traceDstBoxW + 1, row1Y, ar, FIELD_H, ">", true, false, 0);

        // Row 2: OP selector, optional item ID EditBox, RUN TRACE button
        int row2Y = row1Y + FIELD_H + 5;
        addStaticLabel("OP", innerX, row2Y + 2, BeyondDesktopTokens.TEXT_MUTED);
        int opStartX = innerX + 16;
        int opSelW = Math.min(118, Math.max(68, innerW / 3));
        this.traceOpPrevBtn.set(opStartX, row2Y, ar, FIELD_H, "<", true, false, 0);
        this.traceOpBoxX = opStartX + ar + 1;
        this.traceOpBoxY = row2Y;
        this.traceOpBoxW = Math.max(24, opSelW - (ar * 2) - 2);
        this.traceOpNextBtn.set(this.traceOpBoxX + this.traceOpBoxW + 1, row2Y, ar, FIELD_H, ">", true, false, 0);

        int runW = 66;
        int runX = innerX + innerW - runW;
        int itemX = opStartX + opSelW + 6;
        int itemW = Math.max(0, runX - itemX - 6);
        if (itemW >= 32) {
            placeBox(this.traceItemBox, itemX, row2Y, itemW, FIELD_H);
        }
        this.traceRunBtn.set(runX, row2Y, runW, FIELD_H, "RUN TRACE", true, true, BeyondDesktopTokens.BORDER_ACTIVE);

        // Summary KPI strip
        int sumY = c.bottom() + 4;
        int sumH = 21;
        this.traceSummaryRect = new DesktopViewportLayout.Rect(b.x() + pad, sumY, Math.max(0, b.w() - pad * 2), sumH);

        // Visual hop strip
        int stripY = this.traceSummaryRect.bottom() + 4;
        int remainingH = Math.max(0, b.bottom() - pad - stripY);
        int stripH = Math.min(48, Math.max(36, remainingH / 3));
        this.traceStripRect = new DesktopViewportLayout.Rect(b.x() + pad, stripY, Math.max(0, b.w() - pad * 2), stripH);

        // Hop detail table
        int tableY = this.traceStripRect.bottom() + 4;
        int tableH = Math.max(0, b.bottom() - pad - tableY);
        this.traceHopTable.setBounds(b.x() + pad, tableY, Math.max(0, b.w() - pad * 2), tableH);

        refreshTraceSelectorLabels();
        recomputeTraceStripScrollLimit();
    }

    private void updateRouterBarLayout() {
        DesktopViewportLayout.Rect r = this.routerBarRect;
        List<RouterView> routers = this.snapshot.routers();
        this.routerPillBoxes.clear();
        this.cachedRouterPillMeta.clear();
        this.routerPrevBtn.hide();
        this.routerNextBtn.hide();

        if (routers.isEmpty() || r.w() < 40) {
            return;
        }
        int navW = 14;
        int pillH = Math.max(12, r.h() - 6);
        int pillY = r.y() + (r.h() - pillH) / 2;
        int startX = r.x() + 4;
        int endX = r.right() - 4;
        if (routers.size() > 2) {
            this.routerPrevBtn.set(startX, pillY, navW, pillH, "<", true, false, 0);
            this.routerNextBtn.set(endX - navW, pillY, navW, pillH, ">", true, false, 0);
            startX += navW + 3;
            endX -= navW + 3;
        }

        int curX = startX;
        this.routerScrollOffset = clampInt(this.routerScrollOffset, 0, Math.max(0, routers.size() - 1));
        for (int i = 0; i < routers.size(); i++) {
            RouterView router = routers.get(i);
            String label = router.name().isEmpty() ? router.model() : router.name();
            String meta = formatSpeedShort(router.l3ThroughputMbps()) + " | " + router.subnetCount() + "S";
            this.cachedRouterPillMeta.add(meta);

            ButtonBox box = new ButtonBox();
            if (i < this.routerScrollOffset) {
                box.hide();
                this.routerPillBoxes.add(box);
                continue;
            }
            int estLabelW = (this.font != null) ? this.font.width(label) : label.length() * 6;
            int estMetaW = (this.font != null) ? this.font.width(meta) : meta.length() * 6;
            int pillW = Math.min(Math.max(82, estLabelW + estMetaW + 26), Math.max(60, endX - curX));
            if (curX + 54 > endX) {
                box.hide();
            } else {
                box.set(curX, pillY, Math.min(pillW, endX - curX), pillH,
                        clipText(label, Math.max(20, pillW - estMetaW - 22)),
                        true, router.routerNodeId() == this.selectedRouterNodeId, BeyondDesktopTokens.BORDER_ACTIVE);
                curX += box.w + 3;
            }
            this.routerPillBoxes.add(box);
        }
    }

    private int computeInspectorWidth(int contentWidth) {
        if (contentWidth - INSPECTOR_WIDE_W >= INSPECTOR_MIN_CONTENT_W) {
            return INSPECTOR_WIDE_W;
        }
        if (contentWidth - INSPECTOR_NARROW_W >= 150) {
            return INSPECTOR_NARROW_W;
        }
        return 0;
    }

    // -------------------------------------------------------------------------
    // Data cache rebuilds (strictly outside render)
    // -------------------------------------------------------------------------

    private void rebuildCachesForSnapshot() {
        List<RouterView> routers = this.snapshot.routers();
        boolean foundRouter = false;
        for (int i = 0; i < routers.size(); i++) {
            if (routers.get(i).routerNodeId() == this.selectedRouterNodeId) {
                foundRouter = true;
                break;
            }
        }
        if (!foundRouter) {
            this.selectedRouterNodeId = routers.isEmpty() ? -1L : routers.get(0).routerNodeId();
        }
        int devCount = this.snapshot.traceDevices().size();
        if (devCount == 0) {
            this.traceSrcIndex = 0;
            this.traceDstIndex = 0;
        } else {
            this.traceSrcIndex = clampInt(this.traceSrcIndex, 0, devCount - 1);
            this.traceDstIndex = (devCount > 1 && this.traceDstIndex == 0 && this.traceSrcIndex == 0)
                    ? 1 : clampInt(this.traceDstIndex, 0, devCount - 1);
        }
        rebuildPerRouterData();
        rebuildTraceCaches();
    }

    private void rebuildPerRouterData() {
        this.filteredSubnets.clear();
        this.filteredRoutes.clear();
        this.filteredAclRules.clear();
        this.availableVlans.clear();
        this.availableVlanLabels.clear();

        // Index 0 in availableVlans is ANY (0) for ACL rules; power bridge skips 0 if subnets exist.
        this.availableVlans.add(0);
        this.availableVlanLabels.add("ANY");

        for (int i = 0; i < this.snapshot.subnets().size(); i++) {
            SubnetView s = this.snapshot.subnets().get(i);
            if (this.selectedRouterNodeId < 0L || s.routerNodeId() == this.selectedRouterNodeId) {
                this.filteredSubnets.add(s);
            }
            if (s.vlanId() > 0 && !this.availableVlans.contains(s.vlanId())) {
                this.availableVlans.add(s.vlanId());
                this.availableVlanLabels.add("VLAN " + s.vlanId());
            }
        }
        for (int i = 0; i < this.snapshot.staticRoutes().size(); i++) {
            StaticRouteView r = this.snapshot.staticRoutes().get(i);
            if (this.selectedRouterNodeId < 0L || r.routerNodeId() == this.selectedRouterNodeId) {
                this.filteredRoutes.add(r);
            }
        }
        for (int i = 0; i < this.snapshot.aclRules().size(); i++) {
            AclRuleView rule = this.snapshot.aclRules().get(i);
            if (this.selectedRouterNodeId < 0L || rule.routerNodeId() == this.selectedRouterNodeId) {
                this.filteredAclRules.add(rule);
            }
        }

        rebuildSubnetsTableRows();
        rebuildRouteListCaches();
        rebuildAclTableRows();
        loadPowerBridgeForSelectedRouter();

        if (!this.subnetDraftNew && findSelectedSubnet() == null && !this.filteredSubnets.isEmpty()) {
            this.selectedSubnetId = this.filteredSubnets.get(0).subnetId();
            this.subnetsTable.selectRow(this.selectedSubnetId, true);
            this.subnetDraftDhcpEnabled = this.filteredSubnets.get(0).dhcpEnabled();
            selectPortCursorForSubnet(this.filteredSubnets.get(0));
            syncDraftToSubnetBoxes();
        }
        if (!this.routeDraftNew && findSelectedRoute() == null && !this.filteredRoutes.isEmpty()) {
            this.selectedRouteId = this.filteredRoutes.get(0).routeId();
            this.routeDraftEnabled = this.filteredRoutes.get(0).enabled();
            syncDraftToRouteBoxes();
        }
        if (!this.aclDraftNew && findSelectedAclRule() == null && !this.filteredAclRules.isEmpty()) {
            this.selectedAclRuleId = this.filteredAclRules.get(0).ruleId();
            this.aclTable.selectRow(this.selectedAclRuleId, true);
            loadAclRuleIntoDraft(this.filteredAclRules.get(0));
        }

        refreshSubnetButtonStates();
        refreshRouteButtonStates();
        refreshAclButtonStates();
        refreshPowerBridgeButtonStates();
        rebuildAclFilterChips();
        updateRouterBarLayout();
    }

    private void rebuildSubnetsTableRows() {
        List<EnterpriseDataTable.TableRow> rows = new ArrayList<>(this.filteredSubnets.size());
        for (int i = 0; i < this.filteredSubnets.size(); i++) {
            SubnetView s = this.filteredSubnets.get(i);
            EnterpriseDataTable.TableCell[] cells = new EnterpriseDataTable.TableCell[]{
                    EnterpriseDataTable.TableCell.text(s.name(), BeyondDesktopTokens.TEXT_PRIMARY),
                    EnterpriseDataTable.TableCell.badge(Integer.toString(s.vlanId()), BeyondDesktopTokens.STATUS_L3),
                    EnterpriseDataTable.TableCell.text(s.cidr(), BeyondDesktopTokens.TEXT_SECONDARY),
                    EnterpriseDataTable.TableCell.text(s.gateway(), BeyondDesktopTokens.TEXT_PRIMARY),
                    EnterpriseDataTable.TableCell.text(s.dhcpEnabled() ? s.dhcpRange() : "STATIC",
                            s.dhcpEnabled() ? BeyondDesktopTokens.STATUS_ONLINE : BeyondDesktopTokens.TEXT_MUTED),
                    EnterpriseDataTable.TableCell.text(Integer.toString(s.clientCount()), BeyondDesktopTokens.TEXT_PRIMARY),
                    EnterpriseDataTable.TableCell.text(formatSpeedShort(s.l3TrafficMbps()), BeyondDesktopTokens.STATUS_HIGH_SPEED)
            };
            long[] sortKeys = new long[]{0L, s.vlanId(), 0L, 0L, 0L, s.clientCount(), s.l3TrafficMbps()};
            rows.add(new EnterpriseDataTable.TableRow(s.subnetId(), cells, sortKeys));
        }
        this.subnetsTable.setRows(rows);
    }

    private void rebuildRouteListCaches() {
        this.cachedRouteLines.clear();
        this.cachedRouteMetrics.clear();
        int maxLineW = Math.max(40, this.routeListW - 36);
        for (int i = 0; i < this.filteredRoutes.size(); i++) {
            StaticRouteView r = this.filteredRoutes.get(i);
            this.cachedRouteLines.add(clipText(r.dstCidr() + " -> " + r.nextHop(), maxLineW));
            this.cachedRouteMetrics.add("M" + r.metric());
        }
        int maxScroll = Math.max(0, this.filteredRoutes.size() - Math.max(1, this.routeVisibleCount));
        this.routeScrollOffset = clampInt(this.routeScrollOffset, 0, maxScroll);
    }

    private void rebuildAclTableRows() {
        List<EnterpriseDataTable.TableRow> rows = new ArrayList<>(this.filteredAclRules.size());
        for (int i = 0; i < this.filteredAclRules.size(); i++) {
            AclRuleView rule = this.filteredAclRules.get(i);
            String flow = formatVlanShort(rule.srcVlanId()) + " -> " + formatVlanShort(rule.dstVlanId());
            String perms = formatPermissionsShort(rule.permissionMask());
            int filterColor = switch (rule.filterMode()) {
                case FILTER_WHITELIST -> BeyondDesktopTokens.STATUS_ONLINE;
                case FILTER_BLACKLIST -> BeyondDesktopTokens.STATUS_ERROR;
                default -> BeyondDesktopTokens.TEXT_SECONDARY;
            };
            String hitsDrops = formatCountShort(rule.hitCount()) + "/" + formatCountShort(rule.dropCount());
            EnterpriseDataTable.TableCell[] cells = new EnterpriseDataTable.TableCell[]{
                    EnterpriseDataTable.TableCell.text(Integer.toString(rule.priority()), BeyondDesktopTokens.TEXT_SECONDARY),
                    EnterpriseDataTable.TableCell.badge(rule.enabled() ? "ON" : "OFF",
                            rule.enabled() ? BeyondDesktopTokens.STATUS_ONLINE : BeyondDesktopTokens.TEXT_MUTED),
                    EnterpriseDataTable.TableCell.text(flow, BeyondDesktopTokens.TEXT_PRIMARY),
                    EnterpriseDataTable.TableCell.text(perms, BeyondDesktopTokens.STATUS_HIGH_SPEED),
                    EnterpriseDataTable.TableCell.badge(shortFilterMode(rule.filterMode()), filterColor),
                    EnterpriseDataTable.TableCell.text(formatSpeedShort(rule.bwCapMbps()), BeyondDesktopTokens.TEXT_PRIMARY),
                    EnterpriseDataTable.TableCell.text(hitsDrops, rule.dropCount() > 0 ? BeyondDesktopTokens.STATUS_WARN : BeyondDesktopTokens.TEXT_SECONDARY)
            };
            long[] sortKeys = new long[]{rule.priority(), rule.enabled() ? 1L : 0L, 0L, 0L, 0L, rule.bwCapMbps(), rule.hitCount() + rule.dropCount()};
            rows.add(new EnterpriseDataTable.TableRow(rule.ruleId(), cells, sortKeys));
        }
        this.aclTable.setRows(rows);
    }

    private void rebuildAclFilterChips() {
        this.aclFilterChipBoxes.clear();
        if (this.aclFilterAreaW <= 10 || this.aclFilterAreaH <= 10 || this.aclDraftFilters.isEmpty()) {
            return;
        }
        int curX = this.aclFilterAreaX + 3;
        int curY = this.aclFilterAreaY + 3;
        int maxRight = this.aclFilterAreaX + this.aclFilterAreaW - 3;
        int maxBottom = this.aclFilterAreaY + this.aclFilterAreaH - 2;
        this.aclFilterScroll = clampInt(this.aclFilterScroll, 0, Math.max(0, this.aclDraftFilters.size() - 1));

        for (int i = this.aclFilterScroll; i < this.aclDraftFilters.size(); i++) {
            String raw = this.aclDraftFilters.get(i);
            int maxLabelW = Math.max(20, (maxRight - this.aclFilterAreaX - 3) - 16);
            String label = clipText(raw, maxLabelW);
            int tw = (this.font != null) ? this.font.width(label) : label.length() * 6;
            int chipW = Math.min(maxRight - this.aclFilterAreaX - 3, tw + 15);
            if (curX + chipW > maxRight && curX > this.aclFilterAreaX + 3) {
                curX = this.aclFilterAreaX + 3;
                curY += CHIP_H + CHIP_GAP;
            }
            if (curY + CHIP_H > maxBottom) {
                break;
            }
            ButtonBox box = new ButtonBox();
            box.set(curX, curY, chipW, CHIP_H, label, true, false, 0);
            this.aclFilterChipBoxes.add(box);
            curX += chipW + CHIP_GAP;
        }
    }

    private void rebuildTraceCaches() {
        refreshTraceSelectorLabels();
        this.cachedHopTitles.clear();
        this.cachedHopBadges.clear();
        this.cachedHopCodes.clear();
        this.cachedHopColors.clear();
        this.cachedHopWidths.clear();

        TraceResultView tr = this.activeTrace;
        if (tr == null) {
            this.cachedTraceCode = "IDLE";
            this.cachedTraceCodeColor = BeyondDesktopTokens.TEXT_MUTED;
            this.cachedTraceBottleneck = "BW: --";
            this.cachedTraceRtt = "RTT: --";
            this.cachedTraceAcl = "ACL: --";
            this.traceHopTable.setRows(Collections.emptyList());
            this.traceMaxStripScrollX = 0;
            return;
        }

        this.cachedTraceCode = tr.finalCode();
        this.cachedTraceCodeColor = colorForDiagnosticCode(tr.finalCode(), tr.reachable());
        this.cachedTraceBottleneck = "BW: " + formatThroughputFull(tr.bottleneckMbps());
        this.cachedTraceRtt = "RTT: " + tr.simulatedRttUs() + " us";
        this.cachedTraceAcl = (tr.matchedAclRuleId() > 0)
                ? ("ACL #" + tr.matchedAclRuleId() + " | " + formatPermissionsShort(tr.grantedPermissions()))
                : ("PERMS: " + formatPermissionsShort(tr.grantedPermissions()));

        List<TraceHopView> hops = tr.hops();
        List<EnterpriseDataTable.TableRow> rows = new ArrayList<>(hops.size());
        for (int i = 0; i < hops.size(); i++) {
            TraceHopView hop = hops.get(i);
            int color = colorForDiagnosticCode(hop.code(), hop.ok());
            String nodePort = hop.portLabel().isEmpty() ? hop.deviceName() : (hop.deviceName() + ":" + hop.portLabel());
            String title = nodePort + (hop.vlanId() > 0 ? (" [VLAN " + hop.vlanId() + "]") : "");
            String badge = hop.action().isEmpty() ? hop.linkSpeedLabel()
                    : (hop.linkSpeedLabel().isEmpty() ? hop.action() : (hop.action() + " | " + hop.linkSpeedLabel()));
            int tw = (this.font != null)
                    ? Math.max(this.font.width(title), Math.max(this.font.width(badge), this.font.width(hop.code())))
                    : Math.max(title.length(), badge.length()) * 6;
            int cardW = Math.max(82, tw + 12);

            this.cachedHopTitles.add(title);
            this.cachedHopBadges.add(badge);
            this.cachedHopCodes.add(hop.code());
            this.cachedHopColors.add(color);
            this.cachedHopWidths.add(cardW);

            EnterpriseDataTable.TableCell[] cells = new EnterpriseDataTable.TableCell[]{
                    EnterpriseDataTable.TableCell.text(Integer.toString(hop.hopIndex() + 1), BeyondDesktopTokens.TEXT_SECONDARY),
                    EnterpriseDataTable.TableCell.text(nodePort, BeyondDesktopTokens.TEXT_PRIMARY),
                    EnterpriseDataTable.TableCell.text(hop.vlanId() > 0 ? Integer.toString(hop.vlanId()) : "-", BeyondDesktopTokens.STATUS_L3),
                    EnterpriseDataTable.TableCell.text(hop.action(), BeyondDesktopTokens.TEXT_SECONDARY),
                    EnterpriseDataTable.TableCell.text(hop.linkSpeedLabel(), BeyondDesktopTokens.STATUS_HIGH_SPEED),
                    EnterpriseDataTable.TableCell.badge(hop.code(), color)
            };
            rows.add(new EnterpriseDataTable.TableRow(hop.hopIndex(), cells));
        }
        this.traceHopTable.setRows(rows);
        recomputeTraceStripScrollLimit();
    }

    private void recomputeTraceStripScrollLimit() {
        int totalW = 12;
        for (int i = 0; i < this.cachedHopWidths.size(); i++) {
            totalW += this.cachedHopWidths.get(i);
            if (i < this.cachedHopWidths.size() - 1) {
                totalW += 14;
            }
        }
        this.traceMaxStripScrollX = Math.max(0, totalW - this.traceStripRect.w());
        this.traceStripScrollX = clampInt(this.traceStripScrollX, 0, this.traceMaxStripScrollX);
    }

    private void refreshSubnetButtonStates() {
        this.cachedSubnetHeaderLabel = this.subnetDraftNew ? "NEW SUBNET" : (this.selectedSubnetId > 0 ? ("SUBNET #" + this.selectedSubnetId) : "SELECT SUBNET");
        this.subnetAddBtn.active = this.subnetDraftNew;
        this.subnetDhcpBtn.label = this.subnetDraftDhcpEnabled ? "DHCP: ON" : "DHCP: OFF";
        this.subnetDhcpBtn.active = this.subnetDraftDhcpEnabled;
        this.subnetSaveBtn.label = this.subnetDraftNew ? "CREATE" : "SAVE";
        this.subnetDelBtn.visible = this.inspectorVisible && this.activeSubTab == SubTab.SUBNETS
                && this.subnetInspector.getActiveTabIndex() == 0 && !this.subnetDraftNew && this.selectedSubnetId > 0;

        RouterView router = findSelectedRouter();
        if (router == null || router.ports().isEmpty()) {
            this.cachedSubnetPortLabel = "NO PORTS";
        } else {
            int idx = clampInt(this.subnetDraftPortCursor, 0, router.ports().size() - 1);
            RouterPortView port = router.ports().get(idx);
            String label = port.label() + (port.boundVlanId() > 0 ? (" [V" + port.boundVlanId() + "]") : " [FREE]");
            this.cachedSubnetPortLabel = clipText(label, Math.max(20, this.subnetPortBoxW - 4));
        }
    }

    private void refreshRouteButtonStates() {
        this.routeAddBtn.active = this.routeDraftNew;
        this.routeToggleBtn.label = this.routeDraftEnabled ? "ON" : "OFF";
        this.routeToggleBtn.active = this.routeDraftEnabled;
        this.routeSaveBtn.label = this.routeDraftNew ? "ADD" : "SAVE";
        this.routeDelBtn.visible = this.inspectorVisible && this.activeSubTab == SubTab.SUBNETS
                && this.subnetInspector.getActiveTabIndex() == 1 && !this.routeDraftNew && this.selectedRouteId > 0;
    }

    private void refreshAclButtonStates() {
        this.cachedAclRuleHeader = this.aclDraftNew ? "NEW RULE" : (this.selectedAclRuleId > 0 ? ("RULE #" + this.selectedAclRuleId) : "SELECT RULE");
        this.aclAddBtn.active = this.aclDraftNew;
        this.aclToggleBtn.label = this.aclDraftEnabled ? "ON" : "OFF";
        this.aclToggleBtn.active = this.aclDraftEnabled;
        this.cachedAclSrcVlanText = vlanLabelAt(this.aclDraftSrcVlanIndex);
        this.cachedAclDstVlanText = vlanLabelAt(this.aclDraftDstVlanIndex);
        this.cachedAclBwText = BW_CAP_LABELS[clampInt(this.aclDraftBwPresetIndex, 0, BW_CAP_LABELS.length - 1)];
        this.aclModeBtn.label = (this.aclModeBtn.w >= 56)
                ? this.aclDraftFilterMode
                : shortFilterMode(this.aclDraftFilterMode);
        this.aclModeBtn.active = !FILTER_ALLOW_ALL.equals(this.aclDraftFilterMode);
        for (int i = 0; i < this.aclPermBtns.length; i++) {
            this.aclPermBtns[i].active = (this.aclDraftPermMask & PERM_BITS[i]) != 0;
        }
    }

    private void refreshPowerBridgeButtonStates() {
        this.pwrToggleBtn.label = this.pwrDraftEnabled ? "BRIDGE: ENABLED" : "BRIDGE: DISABLED";
        this.pwrToggleBtn.active = this.pwrDraftEnabled;
        this.cachedPwrSrcText = vlanLabelAt(this.pwrDraftSrcVlanIndex);
        this.cachedPwrDstText = vlanLabelAt(this.pwrDraftDstVlanIndex);
        this.cachedPwrRatio = (this.pwrDraftMaxFe > 0L)
                ? Math.min(1.0, (double) this.pwrDraftActiveFe / (double) this.pwrDraftMaxFe)
                : 0.0;
        this.cachedPwrUsageText = formatCountShort(this.pwrDraftActiveFe) + " / " + formatCountShort(this.pwrDraftMaxFe) + " FE/t";
    }

    private void refreshTraceSelectorLabels() {
        List<TraceDeviceView> devs = this.snapshot.traceDevices();
        if (devs.isEmpty()) {
            this.cachedTraceSrcLabel = "NO DEVICES";
            this.cachedTraceDstLabel = "NO DEVICES";
        } else {
            TraceDeviceView src = devs.get(clampInt(this.traceSrcIndex, 0, devs.size() - 1));
            TraceDeviceView dst = devs.get(clampInt(this.traceDstIndex, 0, devs.size() - 1));
            String sText = src.label() + (src.vlanId() > 0 ? (" [V" + src.vlanId() + "]") : "");
            String dText = dst.label() + (dst.vlanId() > 0 ? (" [V" + dst.vlanId() + "]") : "");
            this.cachedTraceSrcLabel = clipText(sText, Math.max(20, this.traceSrcBoxW - 6));
            this.cachedTraceDstLabel = clipText(dText, Math.max(20, this.traceDstBoxW - 6));
        }
        this.cachedTraceOpLabel = TRACE_OPERATIONS[clampInt(this.traceOpIndex, 0, TRACE_OPERATIONS.length - 1)];
    }

    private void syncDraftToSubnetBoxes() {
        SubnetView s = findSelectedSubnet();
        if (s == null) {
            return;
        }
        if (this.subnetNameBox != null) {
            this.subnetNameBox.setValue(s.name());
        }
        if (this.subnetVlanBox != null) {
            this.subnetVlanBox.setValue(Integer.toString(s.vlanId()));
        }
        if (this.subnetCidrBox != null) {
            this.subnetCidrBox.setValue(s.cidr());
        }
        if (this.subnetGatewayBox != null) {
            this.subnetGatewayBox.setValue(s.gateway());
        }
        if (this.subnetDhcpRangeBox != null) {
            this.subnetDhcpRangeBox.setValue(s.dhcpRange());
        }
    }

    private void syncDraftToRouteBoxes() {
        StaticRouteView r = findSelectedRoute();
        if (r == null) {
            return;
        }
        if (this.routeDstCidrBox != null) {
            this.routeDstCidrBox.setValue(r.dstCidr());
        }
        if (this.routeNextHopBox != null) {
            this.routeNextHopBox.setValue(r.nextHop());
        }
        if (this.routeMetricBox != null) {
            this.routeMetricBox.setValue(Integer.toString(r.metric()));
        }
    }

    private void loadAclRuleIntoDraft(AclRuleView rule) {
        this.aclDraftPriority = rule.priority();
        this.aclDraftEnabled = rule.enabled();
        this.aclDraftSrcVlanIndex = indexOfVlan(rule.srcVlanId());
        this.aclDraftDstVlanIndex = indexOfVlan(rule.dstVlanId());
        this.aclDraftPermMask = rule.permissionMask();
        this.aclDraftFilterMode = normalizeFilterMode(rule.filterMode());
        this.aclDraftFilters.clear();
        this.aclDraftFilters.addAll(rule.filters());
        this.aclFilterScroll = 0;
        this.aclDraftBwPresetIndex = nearestBwPreset(rule.bwCapMbps());
    }

    private void loadPowerBridgeForSelectedRouter() {
        PowerBridgeView match = null;
        for (int i = 0; i < this.snapshot.powerBridges().size(); i++) {
            PowerBridgeView pb = this.snapshot.powerBridges().get(i);
            if (pb.routerNodeId() == this.selectedRouterNodeId) {
                match = pb;
                break;
            }
        }
        if (match != null) {
            this.pwrDraftEnabled = match.enabled();
            this.pwrDraftSrcVlanIndex = indexOfVlan(match.srcVlanId());
            this.pwrDraftDstVlanIndex = indexOfVlan(match.dstVlanId());
            this.pwrDraftMaxFe = match.maxFePerTick();
            this.pwrDraftActiveFe = match.activeFePerTick();
        } else {
            this.pwrDraftEnabled = false;
            this.pwrDraftSrcVlanIndex = (this.availableVlans.size() > 1) ? 1 : 0;
            this.pwrDraftDstVlanIndex = (this.availableVlans.size() > 2) ? 2 : this.pwrDraftSrcVlanIndex;
            this.pwrDraftMaxFe = 25_000L;
            this.pwrDraftActiveFe = 0L;
        }
        syncDraftToPowerBridgeBox();
    }

    private void syncDraftToPowerBridgeBox() {
        if (this.pwrCapBox != null) {
            this.pwrCapBox.setValue(Long.toString(this.pwrDraftMaxFe));
        }
    }

    // -------------------------------------------------------------------------
    // EditBox helpers
    // -------------------------------------------------------------------------

    private EditBox createTextBox(Font font, int maxLen, String hint) {
        EditBox box = new EditBox(font, 0, 0, 60, FIELD_H, Component.empty());
        box.setMaxLength(maxLen);
        box.setBordered(true);
        box.setTextColor(BeyondDesktopTokens.TEXT_PRIMARY);
        box.setHint(Component.literal(hint).withColor(BeyondDesktopTokens.TEXT_MUTED));
        box.setVisible(false);
        return box;
    }

    private EditBox createNumericBox(Font font, int maxLen, String initial) {
        EditBox box = new EditBox(font, 0, 0, 40, FIELD_H, Component.empty()) {
            @Override
            public void insertText(String text) {
                super.insertText(filterDigits(text));
            }
        };
        box.setMaxLength(maxLen);
        box.setBordered(true);
        box.setTextColor(BeyondDesktopTokens.TEXT_PRIMARY);
        box.setValue(initial);
        box.setVisible(false);
        return box;
    }

    private static void placeBox(@Nullable EditBox box, int x, int y, int w, int h) {
        if (box == null) {
            return;
        }
        box.setX(x);
        box.setY(y);
        box.setWidth(Math.max(10, w));
        box.setHeight(Math.max(10, h));
    }

    private void syncWidgetVisibility() {
        setBoxVis(this.subnetNameBox, false);
        setBoxVis(this.subnetVlanBox, false);
        setBoxVis(this.subnetCidrBox, false);
        setBoxVis(this.subnetGatewayBox, false);
        setBoxVis(this.subnetDhcpRangeBox, false);
        setBoxVis(this.routeDstCidrBox, false);
        setBoxVis(this.routeNextHopBox, false);
        setBoxVis(this.routeMetricBox, false);
        setBoxVis(this.aclFilterBox, false);
        setBoxVis(this.pwrCapBox, false);
        setBoxVis(this.traceItemBox, false);

        if (this.bounds.isEmpty()) {
            return;
        }
        switch (this.activeSubTab) {
            case SUBNETS -> {
                if (this.inspectorVisible) {
                    boolean isSubnet = this.subnetInspector.getActiveTabIndex() == 0;
                    setBoxVis(this.subnetNameBox, isSubnet);
                    setBoxVis(this.subnetVlanBox, isSubnet);
                    setBoxVis(this.subnetCidrBox, isSubnet);
                    setBoxVis(this.subnetGatewayBox, isSubnet);
                    setBoxVis(this.subnetDhcpRangeBox, isSubnet);
                    setBoxVis(this.routeDstCidrBox, !isSubnet);
                    setBoxVis(this.routeNextHopBox, !isSubnet);
                    setBoxVis(this.routeMetricBox, !isSubnet);
                }
            }
            case FIREWALL -> {
                if (this.inspectorVisible) {
                    boolean isAcl = this.aclInspector.getActiveTabIndex() == 0;
                    setBoxVis(this.aclFilterBox, isAcl);
                    setBoxVis(this.pwrCapBox, !isAcl);
                }
            }
            case DIAGNOSTICS -> {
                boolean roomForItem = this.traceRunBtn.visible
                        && (this.traceRunBtn.x - (this.traceOpNextBtn.x + this.traceOpNextBtn.w + 12)) >= 32;
                setBoxVis(this.traceItemBox, roomForItem);
            }
        }
    }

    private static void setBoxVis(@Nullable EditBox box, boolean visible) {
        if (box != null) {
            box.setVisible(visible);
            if (!visible) {
                box.setFocused(false);
            }
        }
    }

    private void focusOnly(EditBox target) {
        for (int i = 0; i < this.allEditBoxes.length; i++) {
            EditBox box = this.allEditBoxes[i];
            if (box != null) {
                box.setFocused(box == target);
            }
        }
    }

    private @Nullable EditBox findFocusedBox() {
        for (int i = 0; i < this.allEditBoxes.length; i++) {
            EditBox box = this.allEditBoxes[i];
            if (box != null && box.visible && box.isFocused()) {
                return box;
            }
        }
        return null;
    }

    private void hideAllWidgets() {
        for (int i = 0; i < this.subTabButtons.length; i++) {
            this.subTabButtons[i].hide();
        }
        hideAllButtonsExceptSubTabs();
        syncWidgetVisibility();
    }

    private void hideAllButtonsExceptSubTabs() {
        this.routerPrevBtn.hide();
        this.routerNextBtn.hide();
        this.subnetAddBtn.hide();
        this.subnetSaveBtn.hide();
        this.subnetDelBtn.hide();
        this.subnetDhcpBtn.hide();
        this.subnetPortPrevBtn.hide();
        this.subnetPortNextBtn.hide();
        this.subnetBindBtn.hide();
        this.routeAddBtn.hide();
        this.routeSaveBtn.hide();
        this.routeToggleBtn.hide();
        this.routeDelBtn.hide();
        this.aclAddBtn.hide();
        this.aclUpBtn.hide();
        this.aclDownBtn.hide();
        this.aclToggleBtn.hide();
        this.aclDelBtn.hide();
        this.aclSrcPrevBtn.hide();
        this.aclSrcNextBtn.hide();
        this.aclDstPrevBtn.hide();
        this.aclDstNextBtn.hide();
        for (int i = 0; i < this.aclPermBtns.length; i++) {
            this.aclPermBtns[i].hide();
        }
        this.aclModeBtn.hide();
        this.aclAddFilterBtn.hide();
        this.aclBwPrevBtn.hide();
        this.aclBwNextBtn.hide();
        this.aclSaveBtn.hide();
        this.pwrToggleBtn.hide();
        this.pwrSrcPrevBtn.hide();
        this.pwrSrcNextBtn.hide();
        this.pwrDstPrevBtn.hide();
        this.pwrDstNextBtn.hide();
        this.pwrApplyBtn.hide();
        this.traceSrcPrevBtn.hide();
        this.traceSrcNextBtn.hide();
        this.traceDstPrevBtn.hide();
        this.traceDstNextBtn.hide();
        this.traceOpPrevBtn.hide();
        this.traceOpNextBtn.hide();
        this.traceRunBtn.hide();
    }

    // -------------------------------------------------------------------------
    // Lookup & formatting helpers (called only on data/state updates)
    // -------------------------------------------------------------------------

    private void addStaticLabel(String text, int x, int y, int color) {
        this.staticLabelText.add(text);
        this.staticLabelX.add(x);
        this.staticLabelY.add(y);
        this.staticLabelColor.add(color);
    }

    private @Nullable RouterView findSelectedRouter() {
        for (int i = 0; i < this.snapshot.routers().size(); i++) {
            RouterView r = this.snapshot.routers().get(i);
            if (r.routerNodeId() == this.selectedRouterNodeId) {
                return r;
            }
        }
        return null;
    }

    private @Nullable SubnetView findSelectedSubnet() {
        for (int i = 0; i < this.filteredSubnets.size(); i++) {
            SubnetView s = this.filteredSubnets.get(i);
            if (s.subnetId() == this.selectedSubnetId) {
                return s;
            }
        }
        return null;
    }

    private @Nullable StaticRouteView findSelectedRoute() {
        for (int i = 0; i < this.filteredRoutes.size(); i++) {
            StaticRouteView r = this.filteredRoutes.get(i);
            if (r.routeId() == this.selectedRouteId) {
                return r;
            }
        }
        return null;
    }

    private @Nullable AclRuleView findSelectedAclRule() {
        for (int i = 0; i < this.filteredAclRules.size(); i++) {
            AclRuleView rule = this.filteredAclRules.get(i);
            if (rule.ruleId() == this.selectedAclRuleId) {
                return rule;
            }
        }
        return null;
    }

    private void selectPortCursorForSubnet(SubnetView view) {
        RouterView router = findSelectedRouter();
        if (router == null || router.ports().isEmpty()) {
            this.subnetDraftPortCursor = 0;
            return;
        }
        for (int i = 0; i < router.ports().size(); i++) {
            if (router.ports().get(i).portIndex() == view.boundPortIndex()) {
                this.subnetDraftPortCursor = i;
                return;
            }
        }
        this.subnetDraftPortCursor = 0;
    }

    private int indexOfVlan(int vlanId) {
        for (int i = 0; i < this.availableVlans.size(); i++) {
            if (this.availableVlans.get(i) == vlanId) {
                return i;
            }
        }
        return 0;
    }

    private int vlanAt(int index) {
        if (this.availableVlans.isEmpty()) {
            return 0;
        }
        return this.availableVlans.get(clampInt(index, 0, this.availableVlans.size() - 1));
    }

    private String vlanLabelAt(int index) {
        if (this.availableVlanLabels.isEmpty()) {
            return "ANY";
        }
        return this.availableVlanLabels.get(clampInt(index, 0, this.availableVlanLabels.size() - 1));
    }

    private String clipText(String text, int maxW) {
        if (this.font == null || maxW <= 4 || this.font.width(text) <= maxW) {
            return text;
        }
        return this.font.plainSubstrByWidth(text, maxW);
    }

    private static int colorForDiagnosticCode(String code, boolean reachable) {
        if (code == null || code.isEmpty()) {
            return reachable ? BeyondDesktopTokens.STATUS_ONLINE : BeyondDesktopTokens.TEXT_MUTED;
        }
        return switch (code) {
            case "OK", "OK_L2_LOCAL", "OK_WIRELESS_L2" -> BeyondDesktopTokens.STATUS_ONLINE;
            case "OK_L3_ROUTED", "OK_WIRELESS_ROUTED" -> BeyondDesktopTokens.STATUS_L3;
            case "STP_BLOCKED", "NATIVE_VLAN_MISMATCH", "LACP_SUSPENDED", "ADMIN_DOWN", "SSID_DISABLED" ->
                    BeyondDesktopTokens.STATUS_WARN;
            default -> reachable ? BeyondDesktopTokens.STATUS_ONLINE : BeyondDesktopTokens.STATUS_ERROR;
        };
    }

    private static String normalizeFilterMode(@Nullable String mode) {
        if (FILTER_WHITELIST.equalsIgnoreCase(mode)) {
            return FILTER_WHITELIST;
        }
        if (FILTER_BLACKLIST.equalsIgnoreCase(mode)) {
            return FILTER_BLACKLIST;
        }
        return FILTER_ALLOW_ALL;
    }

    private static String shortFilterMode(String mode) {
        return switch (mode) {
            case FILTER_WHITELIST -> "WHITE";
            case FILTER_BLACKLIST -> "BLACK";
            default -> "ALLOW_ALL";
        };
    }

    private static String nextFilterMode(String current) {
        return switch (current) {
            case FILTER_ALLOW_ALL -> FILTER_WHITELIST;
            case FILTER_WHITELIST -> FILTER_BLACKLIST;
            default -> FILTER_ALLOW_ALL;
        };
    }

    private static String formatVlanShort(int vlanId) {
        return (vlanId <= 0) ? "ANY" : ("V" + vlanId);
    }

    private static String formatPermissionsShort(int mask) {
        if (mask == 0) {
            return "NONE";
        }
        StringBuilder sb = new StringBuilder(18);
        for (int i = 0; i < PERM_BITS.length; i++) {
            if ((mask & PERM_BITS[i]) != 0) {
                if (!sb.isEmpty()) {
                    sb.append(' ');
                }
                sb.append(PERM_SHORT[i]);
            }
        }
        return sb.toString();
    }

    private static String formatSpeedShort(long mbps) {
        if (mbps <= 0L) {
            return "UNLIM";
        }
        if (mbps >= 1_000_000L) {
            return (mbps / 1_000_000L) + "T";
        }
        if (mbps >= 1_000L) {
            return (mbps / 1_000L) + "G";
        }
        return mbps + "M";
    }

    private static String formatThroughputFull(long mbps) {
        if (mbps <= 0L) {
            return "0 Mbps";
        }
        if (mbps >= 1_000L && (mbps % 1_000L) == 0L) {
            return (mbps / 1_000L) + " Gbps";
        }
        return mbps + " Mbps";
    }

    private static String formatCountShort(long value) {
        if (value >= 1_000_000L) {
            return (value / 1_000_000L) + "M";
        }
        if (value >= 1_000L) {
            return (value / 1_000L) + "k";
        }
        return Long.toString(value);
    }

    private static int nearestBwPreset(long mbps) {
        if (mbps <= 0L) {
            return 0;
        }
        for (int i = 1; i < BW_CAP_PRESETS_MBPS.length; i++) {
            if (BW_CAP_PRESETS_MBPS[i] == mbps) {
                return i;
            }
        }
        int best = 0;
        long bestDiff = Long.MAX_VALUE;
        for (int i = 1; i < BW_CAP_PRESETS_MBPS.length; i++) {
            long diff = Math.abs(BW_CAP_PRESETS_MBPS[i] - mbps);
            if (diff < bestDiff) {
                bestDiff = diff;
                best = i;
            }
        }
        return best;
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

    private static String getBoxText(@Nullable EditBox box, String fallback) {
        return (box != null) ? box.getValue() : fallback;
    }

    private static int parseInt(@Nullable EditBox box, int fallback) {
        if (box == null || box.getValue().isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(box.getValue().trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static long parseLong(@Nullable EditBox box, long fallback) {
        if (box == null || box.getValue().isBlank()) {
            return fallback;
        }
        try {
            return Long.parseLong(box.getValue().trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static String safe(@Nullable String value) {
        return (value != null) ? value : "";
    }

    private static int wrapIndex(int index, int size) {
        if (size <= 0) {
            return 0;
        }
        int mod = index % size;
        return (mod < 0) ? mod + size : mod;
    }

    private static int clampInt(int value, int min, int max) {
        if (max < min) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
