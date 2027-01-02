package de.mts.beyondstorage.neoforge.client.ui.desktop;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * Self-contained zoom- and pan-capable 2D vector network topology canvas rendered strictly with
 * {@link GuiGraphicsExtractor} primitives (zero Vanilla textures, zero emojis, zero per-frame
 * string allocations).
 */
public final class InteractiveTopologyCanvas {
    public static final float MIN_ZOOM = 0.10f;
    public static final float MAX_ZOOM = 2.25f;
    public static final float DEFAULT_ZOOM = 1.0f;

    public static final int TIER_CORE_ROUTER = 0;
    public static final int TIER_SPINE = 1;
    public static final int TIER_LEAF = 2;
    public static final int TIER_ENDPOINT = 3;
    private static final int TIER_COUNT = 4;

    // Self-contained Enterprise Dark Navy ARGB palette (kept local for parallel compilation).
    private static final int COLOR_BG_CANVAS = 0xFF101622;
    private static final int COLOR_DOT_GRID = 0xFF1A2230;
    private static final int COLOR_DOT_GRID_MAJOR = 0xFF212B3D;
    private static final int COLOR_FRAME_BORDER = 0xFF283448;
    private static final int COLOR_RACK_FILL = 0x44131B28;
    private static final int COLOR_RACK_FILL_DIM = 0x220D121B;
    private static final int COLOR_RACK_HEADER_FILL = 0xCC172131;
    private static final int COLOR_RACK_HEADER_FILL_DIM = 0x66121A26;
    private static final int COLOR_RACK_BORDER = 0xFF2B3B52;
    private static final int COLOR_RACK_BORDER_DIM = 0xFF1B2433;
    private static final int COLOR_RACK_BORDER_FOCUS = 0xFF60A5FA;
    private static final int COLOR_RACK_U_TICK = 0xFF2A3649;
    private static final int COLOR_NODE_SHADOW = 0x5506090F;
    private static final int COLOR_NODE_FILL = 0xFF161E2E;
    private static final int COLOR_NODE_FILL_DIM = 0xFF111722;
    private static final int COLOR_NODE_FILL_HOVER = 0xFF1D273B;
    private static final int COLOR_NODE_FILL_SELECTED = 0xFF1F2D45;
    private static final int COLOR_NODE_FILL_OFFLINE = 0xFF121620;
    private static final int COLOR_NODE_HEADER = 0xFF1C2638;
    private static final int COLOR_NODE_BORDER = 0xFF2B384E;
    private static final int COLOR_NODE_BORDER_DIM = 0xFF1D2636;
    private static final int COLOR_NODE_BORDER_HOVER = 0xFF60A5FA;
    private static final int COLOR_NODE_BORDER_SELECTED = 0xFF3B82F6;
    private static final int COLOR_NODE_BORDER_PATCH = 0xFF22D3EE;
    private static final int COLOR_TEXT_PRIMARY = 0xFFE6ECF5;
    private static final int COLOR_TEXT_SECONDARY = 0xFF8B98AB;
    private static final int COLOR_TEXT_MUTED = 0xFF5D6B80;
    private static final int COLOR_TEXT_DIM = 0xFF424E61;
    private static final int COLOR_PORT_BAR_BG = 0xFF0E1420;
    private static final int COLOR_PILL_BG = 0xEE0C121D;
    private static final int COLOR_DISCONNECT_BG = 0xCC2A1215;
    private static final int COLOR_DISCONNECT_BG_HOVER = 0xEE4C1D24;
    private static final int COLOR_DISCONNECT_BORDER = 0xFFEF4444;

    private static final int COLOR_LINK_100G = 0xFF22D3EE;
    private static final int COLOR_LINK_10G = 0xFF22C55E;
    private static final int COLOR_LINK_1G = 0xFF3B82F6;
    private static final int COLOR_LINK_POE = 0xFFA855F7;
    private static final int COLOR_LINK_STP = 0xFFEAB308;
    private static final int COLOR_LINK_FAULT = 0xFFEF4444;
    private static final int COLOR_LINK_DOWN = 0xFF334155;
    private static final int COLOR_STATUS_ONLINE = 0xFF22C55E;
    private static final int COLOR_STATUS_OFFLINE = 0xFFEF4444;
    private static final int COLOR_PATCH_BACKING = 0x663B82F6;
    private static final int COLOR_PATCH_CORE = 0xFF22D3EE;

    // L1 inter-rack trunk conduit colors.
    private static final int COLOR_TRUNK_SHEATH = 0xFF0B111C;
    private static final int COLOR_TRUNK_OPTICAL = 0xFF06B6D4;
    private static final int COLOR_TRUNK_MPO = 0xFFD946EF;
    private static final int COLOR_TRUNK_COPPER = 0xFF38BDF8;
    private static final int COLOR_TRUNK_SATURATED = 0xFFF59E0B;
    private static final int COLOR_TRUNK_OVER_SAT = 0xFFEF4444;
    private static final int COLOR_TRUNK_FREE_TEXT = 0xFF94A3B8;

    private static final int[] VLAN_PALETTE = {
            0xFF38BDF8, 0xFF22C55E, 0xFFA855F7, 0xFFF59E0B,
            0xFFEC4899, 0xFF06B6D4, 0xFFFB7185, 0xFF84CC16
    };

    private static final int NODE_W = 124;
    private static final int NODE_H = 40;
    private static final int LAYER_H_GAP = 26;
    private static final int LAYER_V_GAP = 54;
    private static final int RACK_BAY_GAP = 54;
    private static final int RACK_AISLE_V_GAP = 64;
    private static final int RACK_PAD_X = 14;
    private static final int RACK_PAD_TOP = 24;
    private static final int RACK_PAD_BOTTOM = 12;
    private static final int RACK_NODE_V_GAP = 14;
    private static final int FIT_PADDING = 10;
    private static final float TRUNK_TOP_CLEARANCE = 34.0f;
    private static final float TRUNK_SIDE_CLEARANCE = 42.0f;
    private static final float WORLD_GRID_SPACING = 24.0f;
    private static final float ZOOM_STEP = 1.125f;
    private static final float UTIL_PILL_MIN_ZOOM = 0.9f;
    private static final float TRUNK_BADGE_MIN_ZOOM = 0.32f;
    private static final float SUB_DETAIL_MIN_ZOOM = 0.7f;
    private static final float LINK_HIT_DISTANCE = 5.0f;
    private static final float TRUNK_HIT_DISTANCE = 6.0f;
    private static final double DRAG_CLICK_SLOP = 3.0;

    private static final long SPEED_400G_MBPS = 400_000L;
    private static final long SPEED_100G_MBPS = 100_000L;
    private static final long SPEED_10G_MBPS = 10_000L;

    private static final String[] PCT_STRINGS = new String[101];
    private static final String[] ZOOM_PCT_STRINGS = new String[216]; // 10%..225%
    private static final String[] U_LABELS = new String[64];          // U00..U63
    private static final String[] TIER_LABELS = {"CORE L3", "SPINE", "LEAF", "EDGE"};
    private static final String[] TIER_SHORT_LABELS = {"CORE", "SPINE", "LEAF", "EDGE"};
    private static final String[] COMMON_VLAN_BADGES = new String[4095];
    private static final String LABEL_PATCH_MODE = "PATCH MODE";
    private static final String LABEL_DISCONNECT_LINK = "X DISCONNECT LINK";
    private static final String LABEL_PERIPHERALS = "PERIPHERALS";
    private static final String LABEL_EMPTY = "NO TOPOLOGY DATA";
    private static final String LABEL_OFFLINE = "OFF";
    private static final String LABEL_STP_MARK = "STP";
    private static final String LABEL_FAULT_MARK = "X";
    private static final String LABEL_HINT_FIT = "SCROLL:ZOOM  DRAG:PAN";

    private static final Comparator<CachedNode> NODE_ORDER_COMPARATOR = (a, b) -> {
        int c = Integer.compare(a.view.vlanId(), b.view.vlanId());
        if (c != 0) {
            return c;
        }
        c = Byte.compare(a.view.roleCode(), b.view.roleCode());
        if (c != 0) {
            return c;
        }
        c = String.CASE_INSENSITIVE_ORDER.compare(a.displayLabel, b.displayLabel);
        if (c != 0) {
            return c;
        }
        return Long.compare(a.view.deviceNodeId(), b.view.deviceNodeId());
    };

    static {
        for (int i = 0; i <= 100; i++) {
            PCT_STRINGS[i] = i + "%";
        }
        for (int i = 0; i < ZOOM_PCT_STRINGS.length; i++) {
            ZOOM_PCT_STRINGS[i] = (10 + i) + "%";
        }
        for (int i = 0; i < U_LABELS.length; i++) {
            U_LABELS[i] = (i < 10 ? "U0" : "U") + i;
        }
        for (int i = 0; i < COMMON_VLAN_BADGES.length; i++) {
            COMMON_VLAN_BADGES[i] = i > 0 ? ("V" + i) : "";
        }
    }

    /**
     * Immutable node projection consumed by the topology canvas.
     *
     * @param layerTier {@code 0} Core L3 Router, {@code 1} Spine, {@code 2} Leaf/Access Switch,
     *                  {@code 3} Server/AP/Terminal/Gate
     * @param displayBaseU rack elevation in U ({@code 0..63}) or {@code -1} if unplaced
     */
    public record TopologyNodeView(
            long deviceNodeId,
            String label,
            String subLabel,
            byte roleCode,
            int layerTier,
            int vlanId,
            boolean online,
            boolean poePowered,
            int usedPorts,
            int totalPorts,
            int accentColor,
            String cachedTooltip,
            int rackColumnIndex,
            long rackId,
            String rackGroupLabel,
            int displayBaseU
    ) {
        public TopologyNodeView {
            rackGroupLabel = (rackGroupLabel == null || rackGroupLabel.isBlank())
                    ? LABEL_PERIPHERALS
                    : rackGroupLabel;
        }

        public TopologyNodeView(
                long deviceNodeId,
                String label,
                String subLabel,
                byte roleCode,
                int layerTier,
                int vlanId,
                boolean online,
                boolean poePowered,
                int usedPorts,
                int totalPorts,
                int accentColor,
                String cachedTooltip,
                int rackColumnIndex,
                long rackId,
                String rackGroupLabel
        ) {
            this(deviceNodeId, label, subLabel, roleCode, layerTier, vlanId, online, poePowered,
                    usedPorts, totalPorts, accentColor, cachedTooltip, rackColumnIndex, rackId,
                    rackGroupLabel, -1);
        }

        public TopologyNodeView(
                long deviceNodeId,
                String label,
                String subLabel,
                byte roleCode,
                int layerTier,
                int vlanId,
                boolean online,
                boolean poePowered,
                int usedPorts,
                int totalPorts,
                int accentColor,
                String cachedTooltip
        ) {
            this(deviceNodeId, label, subLabel, roleCode, layerTier, vlanId, online, poePowered,
                    usedPorts, totalPorts, accentColor, cachedTooltip, -1, -1L, LABEL_PERIPHERALS, -1);
        }
    }

    /**
     * Immutable physical L1 inter-rack trunk cable projection consumed by the topology canvas.
     */
    public record TopologyTrunkView(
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
        public TopologyTrunkView {
            rackGroupA = rackGroupA == null ? "" : rackGroupA;
            rackGroupB = rackGroupB == null ? "" : rackGroupB;
            cableLabel = cableLabel == null ? "TRUNK" : cableLabel;
            cachedTooltip = cachedTooltip == null ? "" : cachedTooltip;
        }
    }

    private static final class CachedRackEnclosure {
        final String label;
        final float x;
        final float y;
        final float w;
        final float h;
        final boolean peripheral;
        final int rowIndex;
        final int colIndex;
        final float rowTopY;
        final float rowBottomY;
        final int dominantVlan;
        final String vlanBadge;
        final int vlanColor;
        final List<CachedNode> rackNodes;

        CachedRackEnclosure(
                String label,
                float x,
                float y,
                float w,
                float h,
                boolean peripheral,
                int rowIndex,
                int colIndex,
                float rowTopY,
                float rowBottomY,
                int dominantVlan,
                List<CachedNode> rackNodes
        ) {
            this.label = label;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.peripheral = peripheral;
            this.rowIndex = rowIndex;
            this.colIndex = colIndex;
            this.rowTopY = rowTopY;
            this.rowBottomY = rowBottomY;
            this.dominantVlan = dominantVlan;
            this.vlanBadge = vlanBadgeString(dominantVlan);
            this.vlanColor = resolveVlanColor(dominantVlan);
            this.rackNodes = rackNodes;
        }

        boolean containsVlan(int vlanId) {
            if (vlanId <= 0) {
                return true;
            }
            if (this.dominantVlan == vlanId) {
                return true;
            }
            for (int i = 0, n = this.rackNodes.size(); i < n; i++) {
                if (this.rackNodes.get(i).view.vlanId() == vlanId) {
                    return true;
                }
            }
            return false;
        }

        boolean containsNodeId(long nodeId) {
            if (nodeId == -1L) {
                return false;
            }
            for (int i = 0, n = this.rackNodes.size(); i < n; i++) {
                if (this.rackNodes.get(i).view.deviceNodeId() == nodeId) {
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * Immutable link projection consumed by the topology canvas.
     */
    public record TopologyLinkView(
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
    }

    private static final class CachedNode {
        final TopologyNodeView view;
        final int tier;
        final String displayLabel;
        final String displaySubLabel;
        final String headerTag;
        final String vlanBadge;
        final String portBadge;
        final int accentColor;
        final List<Component> tooltipLines;
        final float portFillRatio;

        float worldX;
        float worldY;
        int orderInTier;
        CachedRackEnclosure rackEnclosure;

        CachedNode(TopologyNodeView view) {
            this.view = view;
            this.tier = clampInt(view.layerTier(), TIER_CORE_ROUTER, TIER_ENDPOINT);
            this.displayLabel = clipAscii(nonNull(view.label()), 20);
            int baseU = view.displayBaseU();
            if (baseU >= 0 && baseU < U_LABELS.length) {
                this.headerTag = TIER_SHORT_LABELS[this.tier] + " " + U_LABELS[baseU];
            } else {
                this.headerTag = TIER_LABELS[this.tier];
            }
            this.vlanBadge = vlanBadgeString(view.vlanId());
            this.portBadge = view.totalPorts() > 0 ? (view.usedPorts() + "/" + view.totalPorts()) : "";
            this.displaySubLabel = clipAscii(nonNull(view.subLabel()), this.portBadge.isEmpty() ? 22 : 16);
            this.accentColor = view.accentColor() != 0 ? view.accentColor() : defaultAccentForTier(this.tier);
            this.tooltipLines = buildTooltipLines(view.cachedTooltip());
            if (view.totalPorts() > 0) {
                this.portFillRatio = clampFloat((float) view.usedPorts() / (float) view.totalPorts(), 0.0f, 1.0f);
            } else {
                this.portFillRatio = 0.0f;
            }
        }
    }

    private static final class CachedLink {
        final TopologyLinkView view;
        final CachedNode nodeA;
        final CachedNode nodeB;
        final int color;
        final boolean faulted;
        final boolean dashed;
        final boolean thick;
        final String utilText;
        final String shortLabel;
        final List<Component> tooltipLines;

        // Pre-allocated orthogonal Manhattan polyline coordinates in world space.
        final float[] px = new float[8];
        final float[] py = new float[8];
        int pointCount;
        float labelWorldX;
        float labelWorldY;

        CachedLink(TopologyLinkView view, CachedNode nodeA, CachedNode nodeB) {
            this.view = view;
            this.nodeA = nodeA;
            this.nodeB = nodeB;
            this.faulted = view.brokenL1() || view.lacpSuspended();
            this.dashed = this.faulted || view.stpBlocked();
            this.color = resolveLinkColor(view);
            this.thick = this.faulted || view.negotiatedMbps() >= SPEED_100G_MBPS;
            this.utilText = PCT_STRINGS[clampInt(view.utilizationPct(), 0, 100)];
            this.shortLabel = view.cachedLabel() == null ? "" : view.cachedLabel();
            this.tooltipLines = buildTooltipLines(this.shortLabel);
        }
    }

    private static final class CachedTrunk {
        final TopologyTrunkView view;
        final int coreColor;
        final boolean free;
        final boolean saturated;
        final boolean overSaturated;
        final String badgeText;
        final List<Component> tooltipLines;

        int rackIdxA = -1;
        int rackIdxB = -1;

        // Pre-allocated orthogonal conduit polyline coordinates in world space.
        final float[] px = new float[6];
        final float[] py = new float[6];
        int pointCount;
        float labelWorldX;
        float labelWorldY;

        CachedTrunk(TopologyTrunkView view) {
            this.view = view;
            int total = Math.max(0, view.totalStrands());
            int used = Math.max(0, view.usedStrands());
            this.free = used == 0;
            this.saturated = total > 0 && used >= total;
            this.overSaturated = total > 0 && used > total;
            this.coreColor = resolveTrunkCoreColor(view);
            if (used == 0) {
                this.badgeText = view.cableLabel() + " 0/" + total + " FREE";
            } else {
                this.badgeText = view.cableLabel() + " " + used + "/" + total;
            }
            if (!view.cachedTooltip().isEmpty()) {
                this.tooltipLines = buildTooltipLines(view.cachedTooltip());
            } else {
                String fallback = view.rackGroupA() + " <-> " + view.rackGroupB()
                        + "\n" + this.badgeText;
                this.tooltipLines = buildTooltipLines(fallback);
            }
        }
    }

    private final List<CachedNode> nodes = new ArrayList<>();
    private final List<CachedLink> links = new ArrayList<>();
    private final List<CachedTrunk> trunks = new ArrayList<>();
    private final List<CachedRackEnclosure> rackEnclosures = new ArrayList<>();
    private final Map<Long, CachedNode> nodeById = new HashMap<>();
    private final Map<Long, CachedLink> linkById = new HashMap<>();
    private final List<List<CachedNode>> tierBuckets = new ArrayList<>(TIER_COUNT);

    // Scratch arrays reused during auto-layout & link routing (no render-time allocation).
    private final int[] edgeAnchorCursor = new int[8];
    private final float[] rubberPx = new float[4];
    private final float[] rubberPy = new float[4];

    private int viewX;
    private int viewY;
    private int viewW;
    private int viewH;
    private boolean boundsInitialized;
    private boolean pendingAutoFit = true;

    private float zoom = DEFAULT_ZOOM;
    private String cachedZoomLabel = ZOOM_PCT_STRINGS[90]; // 10 + 90 = 100%
    private float panX;
    private float panY;

    private int highlightedVlan;
    private long selectedNodeId = -1L;
    private long selectedLinkId = -1L;
    private long hoveredNodeId = -1L;
    private long hoveredLinkId = -1L;
    private int hoveredTrunkIndex = -1;
    private long pendingPatchSourceNodeId = -1L;

    private boolean disconnectPillVisible;
    private int disconnectPillX;
    private int disconnectPillY;
    private int disconnectPillW;
    private int disconnectPillH;

    private boolean panning;
    private int dragButton = -1;
    private double pressX;
    private double pressY;
    private boolean dragMoved;

    private Consumer<TopologyNodeView> onNodeSelected;
    private Consumer<TopologyLinkView> onLinkSelected;
    private Consumer<TopologyLinkView> onLinkUnpatchRequested;

    public InteractiveTopologyCanvas() {
        for (int i = 0; i < TIER_COUNT; i++) {
            this.tierBuckets.add(new ArrayList<>());
        }
    }

    public void setOnNodeSelected(Consumer<TopologyNodeView> onNodeSelected) {
        this.onNodeSelected = onNodeSelected;
    }

    public void setOnLinkSelected(Consumer<TopologyLinkView> onLinkSelected) {
        this.onLinkSelected = onLinkSelected;
    }

    public void setOnLinkUnpatchRequested(Consumer<TopologyLinkView> onLinkUnpatchRequested) {
        this.onLinkUnpatchRequested = onLinkUnpatchRequested;
    }

    public void setBounds(int x, int y, int w, int h) {
        this.viewX = x;
        this.viewY = y;
        this.viewW = Math.max(0, w);
        this.viewH = Math.max(0, h);
        this.boundsInitialized = true;
        if (this.pendingAutoFit && !this.nodes.isEmpty() && this.viewW > 0 && this.viewH > 0) {
            this.pendingAutoFit = false;
            fitToView(this.viewX, this.viewY, this.viewW, this.viewH);
        }
    }

    /**
     * Replaces displayed topology data, preserving node layout and camera if the node ID set
     * is unchanged (smooth live telemetry refresh).
     */
    public void setData(List<TopologyNodeView> nodeViews, List<TopologyLinkView> linkViews) {
        setData(nodeViews, linkViews, List.of(), false);
    }

    /**
     * Replaces displayed topology data and optionally forces hierarchical auto-layout.
     */
    public void setData(List<TopologyNodeView> nodeViews, List<TopologyLinkView> linkViews, boolean forceAutoLayout) {
        setData(nodeViews, linkViews, List.of(), forceAutoLayout);
    }

    /**
     * Replaces displayed topology nodes, logical links, and physical L1 inter-rack trunks.
     */
    public void setData(
            List<TopologyNodeView> nodeViews,
            List<TopologyLinkView> linkViews,
            List<TopologyTrunkView> trunkViews,
            boolean forceAutoLayout
    ) {
        boolean topologyChanged = forceAutoLayout || hasNodeSetChanged(nodeViews);
        Map<Long, Float> prevX = null;
        Map<Long, Float> prevY = null;
        Map<String, CachedRackEnclosure> prevRacks = null;
        if (!topologyChanged && !this.nodes.isEmpty()) {
            prevX = new HashMap<>(this.nodes.size());
            prevY = new HashMap<>(this.nodes.size());
            for (CachedNode cn : this.nodes) {
                prevX.put(cn.view.deviceNodeId(), cn.worldX);
                prevY.put(cn.view.deviceNodeId(), cn.worldY);
            }
            if (!this.rackEnclosures.isEmpty()) {
                prevRacks = new HashMap<>(this.rackEnclosures.size());
                for (CachedRackEnclosure re : this.rackEnclosures) {
                    prevRacks.put(re.label, re);
                }
            }
        }

        this.nodes.clear();
        this.links.clear();
        this.trunks.clear();
        this.nodeById.clear();
        this.linkById.clear();
        for (int i = 0; i < TIER_COUNT; i++) {
            this.tierBuckets.get(i).clear();
        }

        if (nodeViews != null) {
            for (TopologyNodeView nv : nodeViews) {
                if (nv == null || this.nodeById.containsKey(nv.deviceNodeId())) {
                    continue;
                }
                CachedNode cn = new CachedNode(nv);
                this.nodes.add(cn);
                this.nodeById.put(nv.deviceNodeId(), cn);
                this.tierBuckets.get(cn.tier).add(cn);
            }
        }

        if (linkViews != null) {
            for (TopologyLinkView lv : linkViews) {
                if (lv == null || this.linkById.containsKey(lv.linkId())) {
                    continue;
                }
                CachedNode a = this.nodeById.get(lv.nodeA());
                CachedNode b = this.nodeById.get(lv.nodeB());
                if (a == null || b == null) {
                    continue;
                }
                CachedLink cl = new CachedLink(lv, a, b);
                this.links.add(cl);
                this.linkById.put(lv.linkId(), cl);
            }
        }

        if (trunkViews != null) {
            for (int i = 0; i < trunkViews.size(); i++) {
                TopologyTrunkView tv = trunkViews.get(i);
                if (tv == null) {
                    continue;
                }
                this.trunks.add(new CachedTrunk(tv));
            }
        }

        if (this.nodes.isEmpty()) {
            this.rackEnclosures.clear();
        }
        if (!topologyChanged && prevX != null && prevY != null) {
            for (CachedNode cn : this.nodes) {
                Float x = prevX.get(cn.view.deviceNodeId());
                Float y = prevY.get(cn.view.deviceNodeId());
                if (x != null && y != null) {
                    cn.worldX = x;
                    cn.worldY = y;
                }
            }
            rebuildRackEnclosuresFromNodes(prevRacks);
            rebuildTrunkRoutes();
            rebuildLinkRoutes();
        } else {
            this.pendingAutoFit = true;
            autoLayout();
            if (this.pendingAutoFit && !this.nodes.isEmpty() && this.viewW > 0 && this.viewH > 0) {
                this.pendingAutoFit = false;
                fitToView(this.viewX, this.viewY, this.viewW, this.viewH);
            }
        }

        if (this.selectedNodeId != -1L && !this.nodeById.containsKey(this.selectedNodeId)) {
            this.selectedNodeId = -1L;
        }
        if (this.selectedLinkId != -1L && !this.linkById.containsKey(this.selectedLinkId)) {
            this.selectedLinkId = -1L;
        }
        if (this.hoveredTrunkIndex >= this.trunks.size()) {
            this.hoveredTrunkIndex = -1;
        }
        if (this.pendingPatchSourceNodeId != -1L && !this.nodeById.containsKey(this.pendingPatchSourceNodeId)) {
            this.pendingPatchSourceNodeId = -1L;
        }
    }

    /**
     * Auto-layout grouping devices into a Multi-Row Datacenter Aisle Grid of Rack Bay enclosures
     * when rack groups are present, otherwise falling back to a centered 4-tier hierarchy.
     */
    public void autoLayout() {
        this.rackEnclosures.clear();
        if (this.nodes.isEmpty()) {
            return;
        }

        Map<String, List<CachedNode>> groups = new LinkedHashMap<>();
        boolean hasNamedRack = false;
        for (int i = 0; i < this.nodes.size(); i++) {
            CachedNode cn = this.nodes.get(i);
            cn.rackEnclosure = null;
            String label = cn.view.rackGroupLabel();
            if (!LABEL_PERIPHERALS.equals(label)) {
                hasNamedRack = true;
            }
            groups.computeIfAbsent(label, k -> new ArrayList<>()).add(cn);
        }

        if (groups.size() >= 2 || hasNamedRack) {
            List<Map.Entry<String, List<CachedNode>>> namedGroups = new ArrayList<>();
            Map.Entry<String, List<CachedNode>> peripheralGroup = null;
            for (Map.Entry<String, List<CachedNode>> entry : groups.entrySet()) {
                if (LABEL_PERIPHERALS.equals(entry.getKey())) {
                    peripheralGroup = entry;
                } else {
                    namedGroups.add(entry);
                }
            }

            namedGroups.sort((a, b) -> {
                CachedNode firstA = a.getValue().get(0);
                CachedNode firstB = b.getValue().get(0);
                int colA = firstA.view.rackColumnIndex();
                int colB = firstB.view.rackColumnIndex();
                if (colA >= 0 && colB >= 0 && colA != colB) {
                    return Integer.compare(colA, colB);
                }
                if ((colA >= 0) != (colB >= 0)) {
                    return colA >= 0 ? -1 : 1;
                }
                long rA = firstA.view.rackId();
                long rB = firstB.view.rackId();
                if (rA > 0L && rB > 0L && rA != rB) {
                    return Long.compare(rA, rB);
                }
                return String.CASE_INSENSITIVE_ORDER.compare(a.getKey(), b.getKey());
            });

            int namedCount = namedGroups.size();
            int colsPerRow;
            if (namedCount <= 5) {
                colsPerRow = Math.max(1, namedCount);
            } else if (namedCount <= 10) {
                colsPerRow = 5;
            } else if (namedCount <= 18) {
                colsPerRow = 6;
            } else {
                colsPerRow = 5;
            }

            List<Map.Entry<String, List<CachedNode>>> orderedGroups = new ArrayList<>(namedGroups);
            if (peripheralGroup != null) {
                if (namedCount > 0 && namedCount < 5) {
                    // Place peripherals right beside a small row so they share the single aisle.
                    colsPerRow = namedCount + 1;
                }
                orderedGroups.add(peripheralGroup);
            }

            int totalCount = orderedGroups.size();
            int rowCount = (totalCount + colsPerRow - 1) / colsPerRow;
            int rackW = NODE_W + RACK_PAD_X * 2;
            float[] rowHeights = new float[rowCount];
            int[] rowCols = new int[rowCount];

            for (int gIdx = 0; gIdx < totalCount; gIdx++) {
                int r = gIdx / colsPerRow;
                rowCols[r]++;
                int nCount = orderedGroups.get(gIdx).getValue().size();
                float rh = RACK_PAD_TOP + nCount * NODE_H
                        + Math.max(0, nCount - 1) * RACK_NODE_V_GAP + RACK_PAD_BOTTOM;
                if (rh > rowHeights[r]) {
                    rowHeights[r] = rh;
                }
            }

            float totalH = Math.max(0, rowCount - 1) * RACK_AISLE_V_GAP;
            for (int r = 0; r < rowCount; r++) {
                totalH += rowHeights[r];
            }

            float[] rowTopYs = new float[rowCount];
            float cursorY = -totalH * 0.5f;
            for (int r = 0; r < rowCount; r++) {
                rowTopYs[r] = cursorY;
                cursorY += rowHeights[r] + RACK_AISLE_V_GAP;
            }

            for (int gIdx = 0; gIdx < totalCount; gIdx++) {
                int r = gIdx / colsPerRow;
                int c = gIdx % colsPerRow;
                int colsInThisRow = rowCols[r];
                float rowW = colsInThisRow * rackW + Math.max(0, colsInThisRow - 1) * RACK_BAY_GAP;
                float curX = -rowW * 0.5f + c * (rackW + RACK_BAY_GAP);
                float topY = rowTopYs[r];
                float rowBottomY = topY + rowHeights[r];

                Map.Entry<String, List<CachedNode>> entry = orderedGroups.get(gIdx);
                List<CachedNode> rackNodes = entry.getValue();
                rackNodes.sort((a, b) -> {
                    int uA = a.view.displayBaseU();
                    int uB = b.view.displayBaseU();
                    if (uA >= 0 && uB >= 0 && uA != uB) {
                        return Integer.compare(uB, uA);
                    }
                    int tc = Integer.compare(a.tier, b.tier);
                    if (tc != 0) {
                        return tc;
                    }
                    return NODE_ORDER_COMPARATOR.compare(a, b);
                });

                float nodeX = curX + RACK_PAD_X;
                float nodeY = topY + RACK_PAD_TOP;
                for (int i = 0; i < rackNodes.size(); i++) {
                    CachedNode cn = rackNodes.get(i);
                    cn.worldX = nodeX;
                    cn.worldY = nodeY;
                    cn.orderInTier = gIdx;
                    nodeY += NODE_H + RACK_NODE_V_GAP;
                }
                float rackH = RACK_PAD_TOP + rackNodes.size() * NODE_H
                        + Math.max(0, rackNodes.size() - 1) * RACK_NODE_V_GAP + RACK_PAD_BOTTOM;
                int dominantVlan = computeDominantVlan(rackNodes);
                CachedRackEnclosure enclosure = new CachedRackEnclosure(
                        entry.getKey(),
                        curX,
                        topY,
                        rackW,
                        rackH,
                        LABEL_PERIPHERALS.equals(entry.getKey()),
                        r,
                        c,
                        topY,
                        rowBottomY,
                        dominantVlan,
                        List.copyOf(rackNodes)
                );
                for (int i = 0; i < rackNodes.size(); i++) {
                    rackNodes.get(i).rackEnclosure = enclosure;
                }
                this.rackEnclosures.add(enclosure);
            }

            rebuildTrunkRoutes();
            rebuildLinkRoutes();
            return;
        }

        // Legacy flat hierarchical layout when no rack grouping metadata is present.
        int occupiedLayers = 0;
        for (int t = 0; t < TIER_COUNT; t++) {
            List<CachedNode> bucket = this.tierBuckets.get(t);
            bucket.sort(NODE_ORDER_COMPARATOR);
            if (!bucket.isEmpty()) {
                occupiedLayers++;
            }
        }
        if (occupiedLayers == 0) {
            return;
        }

        float totalHeight = (occupiedLayers * NODE_H) + ((occupiedLayers - 1) * LAYER_V_GAP);
        float layerY = -totalHeight * 0.5f;

        for (int t = 0; t < TIER_COUNT; t++) {
            List<CachedNode> bucket = this.tierBuckets.get(t);
            int count = bucket.size();
            if (count == 0) {
                continue;
            }
            if (t > 0) {
                sortByParentBarycenter(bucket);
            }
            float rowWidth = (count * NODE_W) + ((count - 1) * LAYER_H_GAP);
            float startX = -rowWidth * 0.5f;
            for (int i = 0; i < count; i++) {
                CachedNode cn = bucket.get(i);
                cn.worldX = startX + i * (NODE_W + LAYER_H_GAP);
                cn.worldY = layerY;
                cn.orderInTier = i;
            }
            layerY += NODE_H + LAYER_V_GAP;
        }

        rebuildTrunkRoutes();
        rebuildLinkRoutes();
    }

    private void rebuildRackEnclosuresFromNodes(Map<String, CachedRackEnclosure> prevRacks) {
        this.rackEnclosures.clear();
        if (this.nodes.isEmpty()) {
            return;
        }
        Map<String, List<CachedNode>> groups = new LinkedHashMap<>();
        boolean hasNamedRack = false;
        for (int i = 0; i < this.nodes.size(); i++) {
            CachedNode cn = this.nodes.get(i);
            cn.rackEnclosure = null;
            String label = cn.view.rackGroupLabel();
            if (!LABEL_PERIPHERALS.equals(label)) {
                hasNamedRack = true;
            }
            groups.computeIfAbsent(label, k -> new ArrayList<>()).add(cn);
        }
        if (groups.size() < 2 && !hasNamedRack) {
            return;
        }
        for (Map.Entry<String, List<CachedNode>> e : groups.entrySet()) {
            List<CachedNode> list = e.getValue();
            float minX = Float.POSITIVE_INFINITY;
            float minY = Float.POSITIVE_INFINITY;
            float maxX = Float.NEGATIVE_INFINITY;
            float maxY = Float.NEGATIVE_INFINITY;
            for (int i = 0; i < list.size(); i++) {
                CachedNode cn = list.get(i);
                minX = Math.min(minX, cn.worldX);
                minY = Math.min(minY, cn.worldY);
                maxX = Math.max(maxX, cn.worldX + NODE_W);
                maxY = Math.max(maxY, cn.worldY + NODE_H);
            }
            float rx = minX - RACK_PAD_X;
            float ry = minY - RACK_PAD_TOP;
            float rw = (maxX - minX) + RACK_PAD_X * 2;
            float rh = (maxY - minY) + RACK_PAD_TOP + RACK_PAD_BOTTOM;
            CachedRackEnclosure prev = prevRacks != null ? prevRacks.get(e.getKey()) : null;
            int rowIdx = prev != null ? prev.rowIndex : 0;
            int colIdx = prev != null ? prev.colIndex : this.rackEnclosures.size();
            float rowTopY = prev != null ? prev.rowTopY : ry;
            float rowBottomY = prev != null ? prev.rowBottomY : (ry + rh);
            CachedRackEnclosure re = new CachedRackEnclosure(
                    e.getKey(),
                    rx,
                    ry,
                    rw,
                    rh,
                    LABEL_PERIPHERALS.equals(e.getKey()),
                    rowIdx,
                    colIdx,
                    rowTopY,
                    rowBottomY,
                    computeDominantVlan(list),
                    List.copyOf(list)
            );
            for (int i = 0; i < list.size(); i++) {
                list.get(i).rackEnclosure = re;
            }
            this.rackEnclosures.add(re);
        }
    }

    /**
     * Fits and centers all nodes, rack enclosures, and trunk overhead corridors inside the given
     * canvas rectangle, clamping zoom to {@code [0.10, 2.25]}.
     */
    public void fitToView(int x, int y, int w, int h) {
        if (!this.nodes.isEmpty() && w > 0 && h > 0) {
            this.pendingAutoFit = false;
        }
        setBounds(x, y, w, h);
        if (this.nodes.isEmpty() || w <= 0 || h <= 0) {
            setZoomInternal(DEFAULT_ZOOM);
            this.panX = w * 0.5f;
            this.panY = h * 0.5f;
            return;
        }

        float minX = Float.POSITIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;
        for (CachedNode cn : this.nodes) {
            if (cn.worldX < minX) {
                minX = cn.worldX;
            }
            if (cn.worldY < minY) {
                minY = cn.worldY;
            }
            float right = cn.worldX + NODE_W;
            float bottom = cn.worldY + NODE_H;
            if (right > maxX) {
                maxX = right;
            }
            if (bottom > maxY) {
                maxY = bottom;
            }
        }
        for (int i = 0; i < this.rackEnclosures.size(); i++) {
            CachedRackEnclosure re = this.rackEnclosures.get(i);
            minX = Math.min(minX, re.x);
            minY = Math.min(minY, re.y);
            maxX = Math.max(maxX, re.x + re.w);
            maxY = Math.max(maxY, re.y + re.h);
        }
        boolean hasCrossRow = hasCrossRowTrunk() || hasCrossRowLink();
        if (!this.trunks.isEmpty() || hasCrossRow) {
            minY -= TRUNK_TOP_CLEARANCE;
            if (hasCrossRow) {
                minX -= TRUNK_SIDE_CLEARANCE;
                maxX += TRUNK_SIDE_CLEARANCE;
            }
        }

        float contentW = Math.max(NODE_W, maxX - minX);
        float contentH = Math.max(NODE_H, maxY - minY);
        float availW = Math.max(32.0f, w - FIT_PADDING * 2.0f);
        float availH = Math.max(32.0f, h - FIT_PADDING * 2.0f);
        float targetZoom = Math.min(availW / contentW, availH / contentH);
        setZoomInternal(targetZoom);

        float centerX = (minX + maxX) * 0.5f;
        float centerY = (minY + maxY) * 0.5f;
        this.panX = (w * 0.5f) - (centerX * this.zoom);
        this.panY = (h * 0.5f) - (centerY * this.zoom);
    }

    public void fitToView() {
        fitToView(this.viewX, this.viewY, this.viewW, this.viewH);
    }

    public void setHighlightedVlan(int vlanId) {
        this.highlightedVlan = Math.max(0, vlanId);
    }

    public int getHighlightedVlan() {
        return this.highlightedVlan;
    }

    public void setSelectedNodeId(long deviceNodeId) {
        this.selectedNodeId = deviceNodeId;
        if (deviceNodeId != -1L) {
            this.selectedLinkId = -1L;
        }
    }

    public long getSelectedNodeId() {
        return this.selectedNodeId;
    }

    public void setSelectedLinkId(long linkId) {
        this.selectedLinkId = linkId;
        if (linkId != -1L) {
            this.selectedNodeId = -1L;
        }
    }

    public long getSelectedLinkId() {
        return this.selectedLinkId;
    }

    public void clearSelection() {
        this.selectedNodeId = -1L;
        this.selectedLinkId = -1L;
    }

    public void setPendingPatchSource(long deviceNodeId) {
        this.pendingPatchSourceNodeId = deviceNodeId;
    }

    public void clearPendingPatchSource() {
        this.pendingPatchSourceNodeId = -1L;
    }

    public long getPendingPatchSourceNodeId() {
        return this.pendingPatchSourceNodeId;
    }

    public boolean isPatchMode() {
        return this.pendingPatchSourceNodeId != -1L && this.nodeById.containsKey(this.pendingPatchSourceNodeId);
    }

    public long getHoveredNodeId() {
        return this.hoveredNodeId;
    }

    public long getHoveredLinkId() {
        return this.hoveredLinkId;
    }

    public float getZoom() {
        return this.zoom;
    }

    public void setZoom(float zoom) {
        float prev = this.zoom;
        setZoomInternal(zoom);
        if (this.boundsInitialized && this.viewW > 0 && this.viewH > 0) {
            float cx = this.viewW * 0.5f;
            float cy = this.viewH * 0.5f;
            float wx = (cx - this.panX) / prev;
            float wy = (cy - this.panY) / prev;
            this.panX = cx - wx * this.zoom;
            this.panY = cy - wy * this.zoom;
        }
    }

    public float getPanX() {
        return this.panX;
    }

    public float getPanY() {
        return this.panY;
    }

    public void setPan(float panX, float panY) {
        this.panX = panX;
        this.panY = panY;
    }

    public TopologyNodeView getNode(long deviceNodeId) {
        CachedNode cn = this.nodeById.get(deviceNodeId);
        return cn == null ? null : cn.view;
    }

    public TopologyLinkView getLink(long linkId) {
        CachedLink cl = this.linkById.get(linkId);
        return cl == null ? null : cl.view;
    }

    public int getNodeCount() {
        return this.nodes.size();
    }

    public int getLinkCount() {
        return this.links.size();
    }

    public int getRackEnclosureCount() {
        return this.rackEnclosures.size();
    }

    public int getTrunkCount() {
        return this.trunks.size();
    }

    public boolean hasOverlappingRackEnclosures() {
        int n = this.rackEnclosures.size();
        for (int i = 0; i < n; i++) {
            CachedRackEnclosure a = this.rackEnclosures.get(i);
            for (int j = i + 1; j < n; j++) {
                CachedRackEnclosure b = this.rackEnclosures.get(j);
                boolean overlaps = a.x < b.x + b.w
                        && a.x + a.w > b.x
                        && a.y < b.y + b.h
                        && a.y + a.h > b.y;
                if (overlaps) {
                    return true;
                }
            }
        }
        return false;
    }

    public int getRackRowCount() {
        if (this.rackEnclosures.isEmpty()) {
            return 0;
        }
        int distinct = 0;
        for (int i = 0, n = this.rackEnclosures.size(); i < n; i++) {
            int row = this.rackEnclosures.get(i).rowIndex;
            boolean seen = false;
            for (int j = 0; j < i; j++) {
                if (this.rackEnclosures.get(j).rowIndex == row) {
                    seen = true;
                    break;
                }
            }
            if (!seen) {
                distinct++;
            }
        }
        return distinct;
    }

    public boolean areAllRackEnclosuresInsideViewport() {
        if (this.rackEnclosures.isEmpty() || this.viewW <= 0 || this.viewH <= 0) {
            return false;
        }
        int rightEdge = this.viewX + this.viewW;
        int bottomEdge = this.viewY + this.viewH;
        for (int i = 0, n = this.rackEnclosures.size(); i < n; i++) {
            CachedRackEnclosure re = this.rackEnclosures.get(i);
            int sx = toScreenX(re.x);
            int sy = toScreenY(re.y);
            int sRight = toScreenX(re.x + re.w);
            int sBottom = toScreenY(re.y + re.h);
            if (sx < this.viewX || sy < this.viewY || sRight > rightEdge || sBottom > bottomEdge) {
                return false;
            }
        }
        return true;
    }

    /**
     * Handles mouse press inside canvas. Left click selects a node/link or begins panning on
     * empty space; middle click always pans.
     */
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!isInsideViewport(mouseX, mouseY)) {
            return false;
        }
        if (button == 2) {
            this.panning = true;
            this.dragButton = 2;
            this.pressX = mouseX;
            this.pressY = mouseY;
            this.dragMoved = false;
            return true;
        }
        if (button == 1) {
            CachedLink hitLink = hitTestLink(mouseX, mouseY);
            if (hitLink != null) {
                if (this.onLinkUnpatchRequested != null) {
                    this.onLinkUnpatchRequested.accept(hitLink.view);
                }
                return true;
            }
            return false;
        }
        if (button == 0) {
            if (this.disconnectPillVisible && this.selectedLinkId != -1L
                    && mouseX >= this.disconnectPillX && mouseX < this.disconnectPillX + this.disconnectPillW
                    && mouseY >= this.disconnectPillY && mouseY < this.disconnectPillY + this.disconnectPillH) {
                CachedLink sel = this.linkById.get(this.selectedLinkId);
                if (sel != null && this.onLinkUnpatchRequested != null) {
                    this.onLinkUnpatchRequested.accept(sel.view);
                }
                return true;
            }
            CachedNode hitNode = hitTestNode(mouseX, mouseY);
            if (hitNode != null) {
                this.selectedNodeId = hitNode.view.deviceNodeId();
                this.selectedLinkId = -1L;
                if (this.onNodeSelected != null) {
                    this.onNodeSelected.accept(hitNode.view);
                }
                return true;
            }
            CachedLink hitLink = hitTestLink(mouseX, mouseY);
            if (hitLink != null) {
                this.selectedLinkId = hitLink.view.linkId();
                this.selectedNodeId = -1L;
                if (this.onLinkSelected != null) {
                    this.onLinkSelected.accept(hitLink.view);
                }
                return true;
            }
            this.panning = true;
            this.dragButton = 0;
            this.pressX = mouseX;
            this.pressY = mouseY;
            this.dragMoved = false;
            return true;
        }
        return false;
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (!this.panning || button != this.dragButton) {
            return false;
        }
        this.panX += (float) dragX;
        this.panY += (float) dragY;
        if (!this.dragMoved) {
            double dist = Math.abs(mouseX - this.pressX) + Math.abs(mouseY - this.pressY);
            if (dist >= DRAG_CLICK_SLOP) {
                this.dragMoved = true;
            }
        }
        return true;
    }

    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (!this.panning || button != this.dragButton) {
            return false;
        }
        boolean wasLeftClick = this.dragButton == 0 && !this.dragMoved;
        this.panning = false;
        this.dragButton = -1;
        this.dragMoved = false;
        if (wasLeftClick) {
            clearSelection();
        }
        return true;
    }

    /**
     * Mouse wheel zoom anchored around the cursor position, clamped to {@code [0.10, 2.25]}.
     */
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        if (scrollY == 0.0 || !isInsideViewport(mouseX, mouseY)) {
            return false;
        }
        float oldZoom = this.zoom;
        float factor = scrollY > 0.0 ? ZOOM_STEP : (1.0f / ZOOM_STEP);
        setZoomInternal(oldZoom * factor);
        float newZoom = this.zoom;
        if (newZoom == oldZoom) {
            return true;
        }
        float localX = (float) (mouseX - this.viewX);
        float localY = (float) (mouseY - this.viewY);
        float worldUnderMouseX = (localX - this.panX) / oldZoom;
        float worldUnderMouseY = (localY - this.panY) / oldZoom;
        this.panX = localX - worldUnderMouseX * newZoom;
        this.panY = localY - worldUnderMouseY * newZoom;
        return true;
    }

    /**
     * Renders the clipped topology canvas, dot-grid background, rack enclosures, physical L1
     * trunks, orthogonal logical links, node cards, trunk badges, optional PATCH MODE rubber-band
     * preview, and compact corner chrome.
     */
    public void render(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, int mouseX, int mouseY) {
        if (w <= 2 || h <= 2) {
            return;
        }
        setBounds(x, y, w, h);
        if (this.pendingAutoFit && !this.nodes.isEmpty()) {
            this.pendingAutoFit = false;
            fitToView(x, y, w, h);
        }

        updateHoverState(mouseX, mouseY);

        g.fill(x, y, x + w, y + h, COLOR_BG_CANVAS);
        g.outline(x, y, w, h, COLOR_FRAME_BORDER);

        g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
        try {
            drawDotGrid(g, x, y, w, h);

            if (this.nodes.isEmpty()) {
                int lw = font.width(LABEL_EMPTY);
                g.text(font, LABEL_EMPTY, x + (w - lw) / 2, y + (h - 8) / 2, COLOR_TEXT_MUTED, false);
            } else {
                boolean focusActive = isFocusDimmingActive();

                if (!this.rackEnclosures.isEmpty()) {
                    drawRackEnclosures(g, font, focusActive);
                }

                // Pass 1: dimmed/background trunks and logical links.
                if (!this.trunks.isEmpty()) {
                    drawTrunksPass(g, false, focusActive);
                }
                drawLinksPass(g, font, false, focusActive);

                // Pass 2: focused/selected/hovered trunks and logical links on top.
                if (!this.trunks.isEmpty()) {
                    drawTrunksPass(g, true, focusActive);
                }
                drawLinksPass(g, font, true, focusActive);

                // Node cards sit above wires; trunk badges sit above corridor wires.
                drawNodes(g, font, focusActive);

                if (!this.trunks.isEmpty()) {
                    drawTrunkBadges(g, font, focusActive);
                }

                if (isPatchMode()) {
                    drawPatchRubberBand(g, mouseX, mouseY);
                }
            }

            drawOverlayChrome(g, font, x, y, w, h, mouseX, mouseY);
        } finally {
            g.disableScissor();
        }
    }

    private void drawRackEnclosures(GuiGraphicsExtractor g, Font font, boolean focusActive) {
        int hdrH = Math.max(4, Math.round(16 * this.zoom));
        float labelScale = clampFloat(this.zoom, 0.45f, 1.0f) * 0.85f;
        float badgeScale = clampFloat(this.zoom, 0.42f, 0.90f) * 0.78f;
        int tickStep = Math.max(3, Math.round(5 * this.zoom));
        int tickW = Math.max(1, Math.round(2 * this.zoom));

        for (int i = 0, n = this.rackEnclosures.size(); i < n; i++) {
            CachedRackEnclosure re = this.rackEnclosures.get(i);
            int rx = toScreenX(re.x);
            int ry = toScreenY(re.y);
            int sRight = toScreenX(re.x + re.w);
            int sBottom = toScreenY(re.y + re.h);
            int rw = sRight - rx;
            int rh = sBottom - ry;
            if (rw < 4 || rh < 4 || sRight < this.viewX || rx > this.viewX + this.viewW
                    || sBottom < this.viewY || ry > this.viewY + this.viewH) {
                continue;
            }

            boolean endpointActive = isRackEndpointActive(re, i);
            boolean focused = !focusActive || isRackFocused(re, i);

            int fillColor = focused ? COLOR_RACK_FILL : COLOR_RACK_FILL_DIM;
            int hdrFill = focused ? COLOR_RACK_HEADER_FILL : COLOR_RACK_HEADER_FILL_DIM;
            int borderColor;
            if (endpointActive) {
                borderColor = COLOR_RACK_BORDER_FOCUS;
            } else if (!focused) {
                borderColor = COLOR_RACK_BORDER_DIM;
            } else if (re.dominantVlan > 0 && !re.peripheral) {
                borderColor = blendColor(COLOR_RACK_BORDER, re.vlanColor, 0.45f);
            } else {
                borderColor = COLOR_RACK_BORDER;
            }
            int accentColor = focused ? re.vlanColor : blendColor(COLOR_BG_CANVAS, re.vlanColor, 0.25f);

            g.fill(rx, ry, sRight, sBottom, fillColor);
            int effHdrH = Math.min(hdrH, rh - 1);
            g.fill(rx + 1, ry + 1, sRight - 1, ry + effHdrH, hdrFill);

            // Double-line cabinet header accents.
            if (rw >= 8 && effHdrH >= 3) {
                g.fill(rx + 1, ry + 1, sRight - 1, ry + 2, withAlpha(accentColor, focused ? 0xCC : 0x44));
            }
            if (hdrH < rh - 2) {
                g.fill(rx + 1, ry + hdrH, sRight - 1, ry + hdrH + 1, borderColor);
                if (hdrH >= 11) {
                    g.fill(rx + 1, ry + hdrH - 2, sRight - 1, ry + hdrH - 1, withAlpha(accentColor, focused ? 0x55 : 0x22));
                }
            }

            g.outline(rx, ry, rw, rh, borderColor);

            // Subtle 1U mounting tick marks along the left rail inside the cabinet.
            if (rw >= 24 && rh >= hdrH + 8) {
                int tickColor = focused ? COLOR_RACK_U_TICK : COLOR_RACK_BORDER_DIM;
                int tx1 = rx + 2;
                int tx2 = tx1 + tickW;
                int maxTickY = sBottom - 3;
                for (int ty = ry + hdrH + 3; ty < maxTickY; ty += tickStep) {
                    g.fill(tx1, ty, tx2, ty + 1, tickColor);
                }
            }

            // Header title (left) and dominant VLAN badge (right).
            if (rw >= 28 && hdrH >= 8) {
                int pad = Math.max(2, Math.round(5 * this.zoom));
                int tx = rx + pad;
                int ty = ry + Math.max(2, (effHdrH - Math.round(7 * labelScale)) / 2 + 1);
                int titleColor = !focused
                        ? COLOR_TEXT_DIM
                        : (re.peripheral ? COLOR_TEXT_MUTED : COLOR_TEXT_PRIMARY);
                drawScaledText(g, font, re.label, tx, ty, labelScale, titleColor);

                if (!re.vlanBadge.isEmpty() && rw >= 48) {
                    int vw = Math.round(font.width(re.vlanBadge) * badgeScale);
                    int lw = Math.round(font.width(re.label) * labelScale);
                    int bx = sRight - pad - vw;
                    if (bx > tx + lw + 3) {
                        int by = ry + Math.max(2, (effHdrH - Math.round(7 * badgeScale)) / 2 + 1);
                        drawScaledText(g, font, re.vlanBadge, bx, by, badgeScale, accentColor);
                    }
                }
            }
        }
    }

    private void drawTrunksPass(GuiGraphicsExtractor g, boolean focusedPass, boolean focusActive) {
        int baseSheath = this.zoom >= 0.7f ? 4 : (this.zoom >= 0.25f ? 3 : 2);
        for (int i = 0, n = this.trunks.size(); i < n; i++) {
            CachedTrunk ct = this.trunks.get(i);
            if (ct.pointCount < 2) {
                continue;
            }
            boolean isHovered = (i == this.hoveredTrunkIndex);
            boolean focused = isHovered || !focusActive || isTrunkFocused(ct, i);
            boolean highPass = isHovered || (focusActive && focused);
            if (highPass != focusedPass) {
                continue;
            }

            int sheathT = isHovered ? (baseSheath + 1) : baseSheath;
            int coreT = sheathT >= 4 ? 2 : 1;
            int coreColor = focused ? ct.coreColor : blendColor(COLOR_BG_CANVAS, ct.coreColor, 0.25f);
            int borderHighlight = 0;
            if (ct.overSaturated) {
                borderHighlight = focused ? COLOR_TRUNK_OVER_SAT : blendColor(COLOR_BG_CANVAS, COLOR_TRUNK_OVER_SAT, 0.4f);
            } else if (ct.saturated) {
                borderHighlight = focused ? COLOR_TRUNK_SATURATED : blendColor(COLOR_BG_CANVAS, COLOR_TRUNK_SATURATED, 0.4f);
            } else if (isHovered) {
                borderHighlight = withAlpha(ct.coreColor, 0x77);
            }

            if (borderHighlight != 0) {
                for (int s = 0; s < ct.pointCount - 1; s++) {
                    drawOrthoSegment(g,
                            toScreenX(ct.px[s]), toScreenY(ct.py[s]),
                            toScreenX(ct.px[s + 1]), toScreenY(ct.py[s + 1]),
                            sheathT + 2, borderHighlight, false);
                }
            }

            for (int s = 0; s < ct.pointCount - 1; s++) {
                int sx1 = toScreenX(ct.px[s]);
                int sy1 = toScreenY(ct.py[s]);
                int sx2 = toScreenX(ct.px[s + 1]);
                int sy2 = toScreenY(ct.py[s + 1]);
                drawOrthoSegment(g, sx1, sy1, sx2, sy2, sheathT, COLOR_TRUNK_SHEATH, false);
                drawOrthoSegment(g, sx1, sy1, sx2, sy2, coreT, coreColor, ct.free);
            }

            // Gland anchor caps at both cabinet roofs.
            drawEndpointDot(g, toScreenX(ct.px[0]), toScreenY(ct.py[0]), borderHighlight != 0 ? borderHighlight : coreColor);
            drawEndpointDot(g, toScreenX(ct.px[ct.pointCount - 1]), toScreenY(ct.py[ct.pointCount - 1]),
                    borderHighlight != 0 ? borderHighlight : coreColor);
        }
    }

    private void drawTrunkBadges(GuiGraphicsExtractor g, Font font, boolean focusActive) {
        boolean zoomAllows = this.zoom >= TRUNK_BADGE_MIN_ZOOM;
        float badgeScale = clampFloat(this.zoom * 0.9f, 0.50f, 0.72f);

        for (int i = 0, n = this.trunks.size(); i < n; i++) {
            CachedTrunk ct = this.trunks.get(i);
            if (ct.pointCount < 2) {
                continue;
            }
            boolean isHovered = (i == this.hoveredTrunkIndex);
            boolean endpointActive = isTrunkEndpointActive(ct);
            if (!zoomAllows && !isHovered && !endpointActive) {
                continue;
            }
            if (focusActive && !isHovered && !endpointActive && !isTrunkFocused(ct, i)) {
                continue;
            }
            int mx = toScreenX(ct.labelWorldX);
            int my = toScreenY(ct.labelWorldY);
            if (mx < this.viewX - 60 || mx > this.viewX + this.viewW + 60
                    || my < this.viewY - 20 || my > this.viewY + this.viewH + 20) {
                continue;
            }
            int borderColor = ct.overSaturated
                    ? COLOR_TRUNK_OVER_SAT
                    : (ct.saturated ? COLOR_TRUNK_SATURATED : ct.coreColor);
            int textColor = ct.free ? COLOR_TRUNK_FREE_TEXT : COLOR_TEXT_PRIMARY;
            drawBadgePill(g, font, mx, my, ct.badgeText, borderColor, textColor, badgeScale);
        }
    }

    /**
     * Emits the pre-cached hover tooltip for the currently hovered node, link, or trunk conduit.
     */
    public void renderTooltip(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        List<Component> tip = getHoveredTooltip();
        if (!tip.isEmpty()) {
            g.setComponentTooltipForNextFrame(font, tip, mouseX, mouseY);
        }
    }

    public List<Component> getHoveredTooltip() {
        if (this.hoveredNodeId != -1L) {
            CachedNode cn = this.nodeById.get(this.hoveredNodeId);
            if (cn != null && !cn.tooltipLines.isEmpty()) {
                return cn.tooltipLines;
            }
        }
        if (this.hoveredLinkId != -1L) {
            CachedLink cl = this.linkById.get(this.hoveredLinkId);
            if (cl != null && !cl.tooltipLines.isEmpty()) {
                return cl.tooltipLines;
            }
        }
        if (this.hoveredTrunkIndex >= 0 && this.hoveredTrunkIndex < this.trunks.size()) {
            CachedTrunk ct = this.trunks.get(this.hoveredTrunkIndex);
            if (ct != null && !ct.tooltipLines.isEmpty()) {
                return ct.tooltipLines;
            }
        }
        return List.of();
    }

    private void drawDotGrid(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        float spacing = WORLD_GRID_SPACING * this.zoom;
        int majorEvery = 4;
        while (spacing < 10.0f) {
            spacing *= 2.0f;
            majorEvery = Math.max(2, majorEvery / 2);
        }

        float originX = this.panX;
        float originY = this.panY;
        int startIx = (int) Math.floor(-originX / spacing);
        int startIy = (int) Math.floor(-originY / spacing);
        float firstSx = x + originX + startIx * spacing;
        float firstSy = y + originY + startIy * spacing;
        int maxX = x + w - 1;
        int maxY = y + h - 1;

        int iy = startIy;
        for (float sy = firstSy; sy < maxY; sy += spacing, iy++) {
            int dy = Math.round(sy);
            if (dy <= y || dy >= maxY) {
                continue;
            }
            boolean majorRow = (Math.floorMod(iy, majorEvery) == 0);
            int ix = startIx;
            for (float sx = firstSx; sx < maxX; sx += spacing, ix++) {
                int dx = Math.round(sx);
                if (dx <= x || dx >= maxX) {
                    continue;
                }
                int dotColor = (majorRow && Math.floorMod(ix, majorEvery) == 0)
                        ? COLOR_DOT_GRID_MAJOR
                        : COLOR_DOT_GRID;
                g.fill(dx, dy, dx + 1, dy + 1, dotColor);
            }
        }
    }

    private void drawLinksPass(GuiGraphicsExtractor g, Font font, boolean highlightedPass, boolean focusActive) {
        boolean showUtilPills = this.zoom >= UTIL_PILL_MIN_ZOOM;
        for (int i = 0, n = this.links.size(); i < n; i++) {
            CachedLink cl = this.links.get(i);
            long id = cl.view.linkId();
            boolean isSelected = (id == this.selectedLinkId);
            boolean isHovered = (id == this.hoveredLinkId);
            boolean directHighlight = isSelected || isHovered;
            boolean focused = directHighlight || !focusActive || isLinkFocused(cl);
            boolean highPass = directHighlight || (focusActive && focused);
            if (highPass != highlightedPass) {
                continue;
            }

            int thickness;
            if (directHighlight) {
                thickness = 2;
            } else if (this.zoom < 0.35f) {
                thickness = 1;
            } else {
                thickness = (cl.thick || this.zoom >= 1.6f) ? 2 : 1;
            }
            int lineColor = focused ? cl.color : blendColor(COLOR_BG_CANVAS, cl.color, 0.18f);
            if (directHighlight) {
                int haloColor = isSelected ? withAlpha(COLOR_NODE_BORDER_SELECTED, 0x66) : withAlpha(cl.color, 0x55);
                for (int s = 0; s < cl.pointCount - 1; s++) {
                    drawOrthoSegment(g,
                            toScreenX(cl.px[s]), toScreenY(cl.py[s]),
                            toScreenX(cl.px[s + 1]), toScreenY(cl.py[s + 1]),
                            thickness + 2, haloColor, false);
                }
            }

            for (int s = 0; s < cl.pointCount - 1; s++) {
                int sx1 = toScreenX(cl.px[s]);
                int sy1 = toScreenY(cl.py[s]);
                int sx2 = toScreenX(cl.px[s + 1]);
                int sy2 = toScreenY(cl.py[s + 1]);
                drawOrthoSegment(g, sx1, sy1, sx2, sy2, thickness, lineColor, cl.dashed);
                if (focused && cl.view.carriesPoe() && !cl.faulted) {
                    drawPoeDotMarkers(g, sx1, sy1, sx2, sy2);
                }
            }

            if (cl.pointCount >= 2 && focused) {
                drawEndpointDot(g, toScreenX(cl.px[0]), toScreenY(cl.py[0]), lineColor);
                drawEndpointDot(g, toScreenX(cl.px[cl.pointCount - 1]), toScreenY(cl.py[cl.pointCount - 1]), lineColor);
            }

            if (!focused) {
                continue;
            }
            int mx = toScreenX(cl.labelWorldX);
            int my = toScreenY(cl.labelWorldY);
            if (cl.faulted) {
                drawBadgePill(g, font, mx, my, LABEL_FAULT_MARK, COLOR_LINK_FAULT, COLOR_LINK_FAULT, 0.75f);
            } else if (cl.view.stpBlocked()) {
                drawBadgePill(g, font, mx, my, LABEL_STP_MARK, COLOR_LINK_STP, COLOR_LINK_STP, 0.75f);
            } else if (showUtilPills) {
                int pillBorder = cl.view.utilizationPct() >= 90
                        ? COLOR_LINK_FAULT
                        : (cl.view.utilizationPct() >= 75 ? COLOR_LINK_STP : lineColor);
                int pillW = drawBadgePill(g, font, mx, my, cl.utilText, pillBorder, COLOR_TEXT_PRIMARY, 0.75f);
                if (cl.view.carriesPoe()) {
                    int dotX = mx + pillW / 2 - 1;
                    g.fill(dotX, my - 5, dotX + 3, my - 2, COLOR_LINK_POE);
                }
            }
        }
    }

    private void drawNodes(GuiGraphicsExtractor g, Font font, boolean focusActive) {
        boolean showSubDetail = this.zoom >= SUB_DETAIL_MIN_ZOOM;
        float textScale = clampFloat(this.zoom, 0.50f, 1.0f);
        float subScale = textScale * 0.75f;

        for (int i = 0, n = this.nodes.size(); i < n; i++) {
            CachedNode cn = this.nodes.get(i);
            long id = cn.view.deviceNodeId();
            int sx = toScreenX(cn.worldX);
            int sy = toScreenY(cn.worldY);
            int sRight = toScreenX(cn.worldX + NODE_W);
            int sBottom = toScreenY(cn.worldY + NODE_H);
            int sw = Math.max(8, sRight - sx);
            int sh = Math.max(4, sBottom - sy);

            if (sx + sw < this.viewX || sx > this.viewX + this.viewW
                    || sy + sh < this.viewY || sy > this.viewY + this.viewH) {
                continue;
            }

            boolean isSelected = (id == this.selectedNodeId);
            boolean isHovered = (id == this.hoveredNodeId);
            boolean isPatchSrc = (id == this.pendingPatchSourceNodeId);
            boolean online = cn.view.online();
            boolean focused = isSelected || isHovered || isPatchSrc || !focusActive || isNodeFocused(cn);

            // Subtle drop shadow.
            if (focused) {
                g.fill(sx + 2, sy + 2, sx + sw + 2, sy + sh + 2, COLOR_NODE_SHADOW);
            }

            int fill;
            if (!focused) {
                fill = COLOR_NODE_FILL_DIM;
            } else if (!online) {
                fill = COLOR_NODE_FILL_OFFLINE;
            } else if (isSelected) {
                fill = COLOR_NODE_FILL_SELECTED;
            } else if (isHovered) {
                fill = COLOR_NODE_FILL_HOVER;
            } else {
                fill = COLOR_NODE_FILL;
            }
            g.fill(sx, sy, sx + sw, sy + sh, fill);

            // Header band.
            int headerH = Math.max(4, Math.round(13 * this.zoom));
            if (focused && online && headerH + 2 < sh) {
                g.fill(sx + 1, sy + 1, sx + sw - 1, sy + headerH, COLOR_NODE_HEADER);
            }

            // Top accent bar.
            int accent = !focused
                    ? blendColor(COLOR_BG_CANVAS, cn.accentColor, 0.28f)
                    : (online ? cn.accentColor : withAlpha(cn.accentColor, 0x66));
            int accentH = Math.max(1, Math.round(2 * this.zoom));
            g.fill(sx, sy, sx + sw, sy + accentH, accent);

            // Card border + active selection/patch outline.
            int border;
            if (isPatchSrc) {
                border = COLOR_NODE_BORDER_PATCH;
            } else if (isSelected) {
                border = COLOR_NODE_BORDER_SELECTED;
            } else if (isHovered) {
                border = COLOR_NODE_BORDER_HOVER;
            } else if (!focused) {
                border = COLOR_NODE_BORDER_DIM;
            } else {
                border = COLOR_NODE_BORDER;
            }
            g.outline(sx, sy, sw, sh, border);
            if (isSelected || isPatchSrc) {
                g.outline(sx - 1, sy - 1, sw + 2, sh + 2,
                        isPatchSrc ? COLOR_NODE_BORDER_PATCH : withAlpha(COLOR_NODE_BORDER_SELECTED, 0x99));
            }

            // Status LED dot.
            int ledSize = Math.max(1, Math.round(3 * this.zoom));
            int ledX = sx + Math.max(2, Math.round(4 * this.zoom));
            int ledY = sy + Math.max(2, Math.round(5 * this.zoom));
            int ledColor = !focused
                    ? COLOR_TEXT_DIM
                    : (online ? COLOR_STATUS_ONLINE : COLOR_STATUS_OFFLINE);
            g.fill(ledX, ledY, ledX + ledSize, ledY + ledSize, ledColor);

            // Header tier + Uxx elevation tag & VLAN/PoE indicators.
            if (showSubDetail && sw >= 60) {
                int tagX = ledX + ledSize + Math.max(2, Math.round(3 * this.zoom));
                int tagY = sy + Math.max(3, Math.round(4 * this.zoom));
                drawScaledText(g, font, cn.headerTag, tagX, tagY, subScale,
                        focused ? COLOR_TEXT_MUTED : COLOR_TEXT_DIM);

                int rightEdge = sx + sw - Math.max(3, Math.round(4 * this.zoom));
                if (!online) {
                    int ow = Math.round(font.width(LABEL_OFFLINE) * subScale);
                    drawScaledText(g, font, LABEL_OFFLINE, rightEdge - ow, tagY, subScale,
                            focused ? COLOR_STATUS_OFFLINE : COLOR_TEXT_DIM);
                } else if (!cn.vlanBadge.isEmpty()) {
                    int vw = Math.round(font.width(cn.vlanBadge) * subScale);
                    drawScaledText(g, font, cn.vlanBadge, rightEdge - vw, tagY, subScale, accent);
                    rightEdge -= (vw + 3);
                }
                if (focused && cn.view.poePowered() && online) {
                    int pip = Math.max(2, Math.round(3 * this.zoom));
                    g.fill(rightEdge - pip, ledY, rightEdge, ledY + pip, COLOR_LINK_POE);
                }
            }

            // Primary node label (clipped up to 20 chars).
            if (sw >= 28 && sh >= 12) {
                int textX = sx + Math.max(2, Math.round(5 * this.zoom));
                int labelY = sy + Math.max(headerH + 1, Math.round(15 * this.zoom));
                int labelColor = !focused
                        ? COLOR_TEXT_DIM
                        : (online ? COLOR_TEXT_PRIMARY : COLOR_TEXT_SECONDARY);
                drawScaledText(g, font, cn.displayLabel, textX, labelY, textScale * 0.82f, labelColor);
            }

            // Secondary label & port usage.
            if (showSubDetail && sh >= 26) {
                int textX = sx + Math.max(3, Math.round(5 * this.zoom));
                int subY = sy + Math.round(26 * this.zoom);
                if (!cn.displaySubLabel.isEmpty()) {
                    drawScaledText(g, font, cn.displaySubLabel, textX, subY, subScale,
                            focused ? COLOR_TEXT_SECONDARY : COLOR_TEXT_DIM);
                }
                if (!cn.portBadge.isEmpty()) {
                    int pw = Math.round(font.width(cn.portBadge) * subScale);
                    int px = sx + sw - Math.max(3, Math.round(4 * this.zoom)) - pw;
                    drawScaledText(g, font, cn.portBadge, px, subY, subScale,
                            focused ? COLOR_TEXT_MUTED : COLOR_TEXT_DIM);
                }
            }

            // Bottom port utilization micro-bar.
            if (cn.view.totalPorts() > 0 && sh >= 16) {
                int barX = sx + 2;
                int barW = sw - 4;
                int barH = Math.max(1, Math.round(2 * this.zoom));
                int barY = sy + sh - barH - 2;
                g.fill(barX, barY, barX + barW, barY + barH, COLOR_PORT_BAR_BG);
                int fillW = Math.round(barW * cn.portFillRatio);
                if (fillW > 0) {
                    g.fill(barX, barY, barX + fillW, barY + barH, online ? accent : COLOR_LINK_DOWN);
                }
            }
        }
    }

    private void drawPatchRubberBand(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        CachedNode src = this.nodeById.get(this.pendingPatchSourceNodeId);
        if (src == null) {
            return;
        }
        int srcLeft = toScreenX(src.worldX);
        int srcTop = toScreenY(src.worldY);
        int srcW = Math.round(NODE_W * this.zoom);
        int srcH = Math.round(NODE_H * this.zoom);
        float srcCx = srcLeft + srcW * 0.5f;
        float srcCy = srcTop + srcH * 0.5f;

        float targetX = mouseX;
        float targetY = mouseY;
        if (this.hoveredNodeId != -1L && this.hoveredNodeId != this.pendingPatchSourceNodeId) {
            CachedNode dst = this.nodeById.get(this.hoveredNodeId);
            if (dst != null) {
                int dl = toScreenX(dst.worldX);
                int dt = toScreenY(dst.worldY);
                int dw = Math.round(NODE_W * this.zoom);
                int dh = Math.round(NODE_H * this.zoom);
                targetX = dl + dw * 0.5f;
                targetY = dt + dh * 0.5f;
            }
        }

        float dx = targetX - srcCx;
        float dy = targetY - srcCy;
        boolean verticalDominant = Math.abs(dy) >= Math.abs(dx);
        if (verticalDominant) {
            float sy = dy >= 0 ? (srcTop + srcH) : srcTop;
            float midY = (sy + targetY) * 0.5f;
            this.rubberPx[0] = srcCx;
            this.rubberPy[0] = sy;
            this.rubberPx[1] = srcCx;
            this.rubberPy[1] = midY;
            this.rubberPx[2] = targetX;
            this.rubberPy[2] = midY;
            this.rubberPx[3] = targetX;
            this.rubberPy[3] = targetY;
        } else {
            float sx = dx >= 0 ? (srcLeft + srcW) : srcLeft;
            float midX = (sx + targetX) * 0.5f;
            this.rubberPx[0] = sx;
            this.rubberPy[0] = srcCy;
            this.rubberPx[1] = midX;
            this.rubberPy[1] = srcCy;
            this.rubberPx[2] = midX;
            this.rubberPy[2] = targetY;
            this.rubberPx[3] = targetX;
            this.rubberPy[3] = targetY;
        }

        for (int s = 0; s < 3; s++) {
            int x1 = Math.round(this.rubberPx[s]);
            int y1 = Math.round(this.rubberPy[s]);
            int x2 = Math.round(this.rubberPx[s + 1]);
            int y2 = Math.round(this.rubberPy[s + 1]);
            drawOrthoSegment(g, x1, y1, x2, y2, 3, COLOR_PATCH_BACKING, false);
            drawOrthoSegment(g, x1, y1, x2, y2, 1, COLOR_PATCH_CORE, true);
        }

        int tx = Math.round(targetX);
        int ty = Math.round(targetY);
        g.outline(tx - 3, ty - 3, 7, 7, COLOR_PATCH_CORE);
        g.fill(tx, ty, tx + 1, ty + 1, COLOR_TEXT_PRIMARY);
    }

    private void drawOverlayChrome(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, int mouseX, int mouseY) {
        if (isPatchMode()) {
            int pw = font.width(LABEL_PATCH_MODE) + 10;
            int px = x + 6;
            int py = y + 6;
            g.fill(px, py, px + pw, py + 13, COLOR_PILL_BG);
            g.outline(px, py, pw, 13, COLOR_PATCH_CORE);
            g.text(font, LABEL_PATCH_MODE, px + 5, py + 3, COLOR_PATCH_CORE, false);
        }

        // Top-right clickable [X DISCONNECT LINK] pill when a link is selected (avoids zoom badge & hints).
        this.disconnectPillVisible = false;
        if (this.selectedLinkId != -1L && this.linkById.containsKey(this.selectedLinkId) && w >= 120 && h >= 40) {
            int bw = font.width(LABEL_DISCONNECT_LINK) + 10;
            int bh = 13;
            int bx = x + w - bw - 6;
            int by = y + 6;
            this.disconnectPillVisible = true;
            this.disconnectPillX = bx;
            this.disconnectPillY = by;
            this.disconnectPillW = bw;
            this.disconnectPillH = bh;
            boolean hovered = mouseX >= bx && mouseX < bx + bw && mouseY >= by && mouseY < by + bh;
            g.fill(bx, by, bx + bw, by + bh, hovered ? COLOR_DISCONNECT_BG_HOVER : COLOR_DISCONNECT_BG);
            g.outline(bx, by, bw, bh, COLOR_DISCONNECT_BORDER);
            g.text(font, LABEL_DISCONNECT_LINK, bx + 5, by + 3, COLOR_TEXT_PRIMARY, false);
        }

        // Bottom-left control hint (subtle).
        if (w >= 200 && h >= 80) {
            drawScaledText(g, font, LABEL_HINT_FIT, x + 6, y + h - 10, 0.75f, COLOR_TEXT_MUTED);
        }

        // Bottom-right zoom readout (pre-cached String).
        int zw = font.width(this.cachedZoomLabel) + 8;
        int zx = x + w - zw - 6;
        int zy = y + h - 16;
        g.fill(zx, zy, zx + zw, zy + 11, COLOR_PILL_BG);
        g.outline(zx, zy, zw, 11, COLOR_FRAME_BORDER);
        g.text(font, this.cachedZoomLabel, zx + 4, zy + 2, COLOR_TEXT_SECONDARY, false);
    }

    private int drawBadgePill(
            GuiGraphicsExtractor g,
            Font font,
            int centerX,
            int centerY,
            String text,
            int borderColor,
            int textColor,
            float scale
    ) {
        int tw = Math.round(font.width(text) * scale);
        int pw = tw + 6;
        int ph = Math.round(8 * scale) + 4;
        int px = centerX - pw / 2;
        int py = centerY - ph / 2;
        g.fill(px, py, px + pw, py + ph, COLOR_PILL_BG);
        g.outline(px, py, pw, ph, borderColor);
        drawScaledText(g, font, text, px + 3, py + 2, scale, textColor);
        return pw;
    }

    private static void drawScaledText(
            GuiGraphicsExtractor g,
            Font font,
            String text,
            int x,
            int y,
            float scale,
            int color
    ) {
        if (text == null || text.isEmpty()) {
            return;
        }
        if (Math.abs(scale - 1.0f) < 0.01f) {
            g.text(font, text, x, y, color, false);
            return;
        }
        g.pose().pushMatrix();
        g.pose().translate((float) x, (float) y);
        g.pose().scale(scale, scale);
        g.text(font, text, 0, 0, color, false);
        g.pose().popMatrix();
    }

    private static void drawOrthoSegment(
            GuiGraphicsExtractor g,
            int x1,
            int y1,
            int x2,
            int y2,
            int thickness,
            int color,
            boolean dashed
    ) {
        if (x1 == x2 && y1 == y2) {
            return;
        }
        int half = thickness / 2;
        if (y1 == y2) {
            int minX = Math.min(x1, x2);
            int maxX = Math.max(x1, x2);
            if (!dashed) {
                g.fill(minX, y1 - half, maxX + 1, y1 - half + thickness, color);
            } else {
                for (int px = minX; px <= maxX; px += 6) {
                    int end = Math.min(maxX + 1, px + 3);
                    g.fill(px, y1 - half, end, y1 - half + thickness, color);
                }
            }
        } else if (x1 == x2) {
            int minY = Math.min(y1, y2);
            int maxY = Math.max(y1, y2);
            if (!dashed) {
                g.fill(x1 - half, minY, x1 - half + thickness, maxY + 1, color);
            } else {
                for (int py = minY; py <= maxY; py += 6) {
                    int end = Math.min(maxY + 1, py + 3);
                    g.fill(x1 - half, py, x1 - half + thickness, end, color);
                }
            }
        }
    }

    private static void drawPoeDotMarkers(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2) {
        if (y1 == y2) {
            int minX = Math.min(x1, x2);
            int maxX = Math.max(x1, x2);
            for (int px = minX + 4; px < maxX - 3; px += 9) {
                g.fill(px, y1 - 1, px + 2, y1 + 1, COLOR_LINK_POE);
            }
        } else if (x1 == x2) {
            int minY = Math.min(y1, y2);
            int maxY = Math.max(y1, y2);
            for (int py = minY + 4; py < maxY - 3; py += 9) {
                g.fill(x1 - 1, py, x1 + 1, py + 2, COLOR_LINK_POE);
            }
        }
    }

    private static void drawEndpointDot(GuiGraphicsExtractor g, int x, int y, int color) {
        g.fill(x - 1, y - 1, x + 2, y + 2, color);
    }

    private void rebuildTrunkRoutes() {
        int trunkCount = this.trunks.size();
        if (trunkCount == 0 || this.rackEnclosures.isEmpty()) {
            for (int i = 0; i < trunkCount; i++) {
                this.trunks.get(i).pointCount = 0;
            }
            return;
        }

        int rackCount = this.rackEnclosures.size();
        Map<String, Integer> rackIdxByLabel = new HashMap<>(rackCount * 2);
        float gridMinX = Float.POSITIVE_INFINITY;
        float gridMaxX = Float.NEGATIVE_INFINITY;
        int maxRow = 0;
        for (int i = 0; i < rackCount; i++) {
            CachedRackEnclosure re = this.rackEnclosures.get(i);
            rackIdxByLabel.put(re.label.trim().toUpperCase(java.util.Locale.ROOT), i);
            gridMinX = Math.min(gridMinX, re.x);
            gridMaxX = Math.max(gridMaxX, re.x + re.w);
            if (re.rowIndex > maxRow) {
                maxRow = re.rowIndex;
            }
        }
        float gridMidX = (gridMinX + gridMaxX) * 0.5f;

        int[] rackAnchorCount = new int[rackCount];
        int[] rackAnchorCursor = new int[rackCount];
        for (int i = 0; i < trunkCount; i++) {
            CachedTrunk ct = this.trunks.get(i);
            Integer idxA = rackIdxByLabel.get(ct.view.rackGroupA().trim().toUpperCase(java.util.Locale.ROOT));
            Integer idxB = rackIdxByLabel.get(ct.view.rackGroupB().trim().toUpperCase(java.util.Locale.ROOT));
            ct.rackIdxA = idxA != null ? idxA : -1;
            ct.rackIdxB = idxB != null ? idxB : -1;
            if (ct.rackIdxA >= 0 && ct.rackIdxB >= 0 && ct.rackIdxA != ct.rackIdxB) {
                rackAnchorCount[ct.rackIdxA]++;
                rackAnchorCount[ct.rackIdxB]++;
            }
        }

        int[] rowOverheadLane = new int[maxRow + 1];
        int leftRiserLane = 0;
        int rightRiserLane = 0;

        for (int i = 0; i < trunkCount; i++) {
            CachedTrunk ct = this.trunks.get(i);
            if (ct.rackIdxA < 0 || ct.rackIdxB < 0 || ct.rackIdxA == ct.rackIdxB) {
                ct.pointCount = 0;
                continue;
            }
            CachedRackEnclosure reA = this.rackEnclosures.get(ct.rackIdxA);
            CachedRackEnclosure reB = this.rackEnclosures.get(ct.rackIdxB);

            float ax = distributedRackGlandX(reA, rackAnchorCursor[ct.rackIdxA]++, rackAnchorCount[ct.rackIdxA]);
            float bx = distributedRackGlandX(reB, rackAnchorCursor[ct.rackIdxB]++, rackAnchorCount[ct.rackIdxB]);

            if (reA.rowIndex == reB.rowIndex) {
                int lane = rowOverheadLane[reA.rowIndex]++;
                float corridorY = reA.rowTopY - 16.0f - (lane % 4) * 7.0f;
                ct.px[0] = ax;
                ct.py[0] = reA.y;
                ct.px[1] = ax;
                ct.py[1] = corridorY;
                ct.px[2] = bx;
                ct.py[2] = corridorY;
                ct.px[3] = bx;
                ct.py[3] = reB.y;
                ct.pointCount = 4;
                ct.labelWorldX = (ax + bx) * 0.5f;
                ct.labelWorldY = corridorY;
            } else {
                int laneA = rowOverheadLane[reA.rowIndex]++;
                int laneB = rowOverheadLane[reB.rowIndex]++;
                float corridorAY = reA.rowTopY - 16.0f - (laneA % 4) * 7.0f;
                float corridorBY = reB.rowTopY - 16.0f - (laneB % 4) * 7.0f;
                boolean useLeft = ((ax + bx) * 0.5f) < gridMidX;
                float riserX;
                if (useLeft) {
                    riserX = gridMinX - 20.0f - (leftRiserLane++ % 4) * 8.0f;
                } else {
                    riserX = gridMaxX + 20.0f + (rightRiserLane++ % 4) * 8.0f;
                }
                ct.px[0] = ax;
                ct.py[0] = reA.y;
                ct.px[1] = ax;
                ct.py[1] = corridorAY;
                ct.px[2] = riserX;
                ct.py[2] = corridorAY;
                ct.px[3] = riserX;
                ct.py[3] = corridorBY;
                ct.px[4] = bx;
                ct.py[4] = corridorBY;
                ct.px[5] = bx;
                ct.py[5] = reB.y;
                ct.pointCount = 6;
                ct.labelWorldX = riserX;
                ct.labelWorldY = (corridorAY + corridorBY) * 0.5f;
            }
        }
    }

    private static float distributedRackGlandX(CachedRackEnclosure re, int index, int total) {
        if (total <= 1) {
            return re.x + re.w * 0.5f;
        }
        float margin = 20.0f;
        float usableW = Math.max(8.0f, re.w - margin * 2.0f);
        float frac = (float) index / (float) (total - 1);
        return re.x + margin + usableW * frac;
    }

    private void rebuildLinkRoutes() {
        int linkCount = this.links.size();
        if (linkCount == 0) {
            return;
        }
        Map<Long, Integer> topCount = new HashMap<>();
        Map<Long, Integer> bottomCount = new HashMap<>();
        Map<Long, Integer> topSeen = new HashMap<>();
        Map<Long, Integer> bottomSeen = new HashMap<>();
        Map<String, Integer> intraRackCursor = new HashMap<>();
        Arrays.fill(this.edgeAnchorCursor, 0);

        for (int i = 0; i < linkCount; i++) {
            CachedLink cl = this.links.get(i);
            if (cl.nodeA == cl.nodeB) {
                continue;
            }
            if (cl.nodeA.worldY < cl.nodeB.worldY - 1.0f) {
                bottomCount.merge(cl.nodeA.view.deviceNodeId(), 1, Integer::sum);
                topCount.merge(cl.nodeB.view.deviceNodeId(), 1, Integer::sum);
            } else if (cl.nodeB.worldY < cl.nodeA.worldY - 1.0f) {
                bottomCount.merge(cl.nodeB.view.deviceNodeId(), 1, Integer::sum);
                topCount.merge(cl.nodeA.view.deviceNodeId(), 1, Integer::sum);
            }
        }

        float gridMinX = Float.POSITIVE_INFINITY;
        float gridMaxX = Float.NEGATIVE_INFINITY;
        for (int i = 0, n = this.rackEnclosures.size(); i < n; i++) {
            CachedRackEnclosure re = this.rackEnclosures.get(i);
            gridMinX = Math.min(gridMinX, re.x);
            gridMaxX = Math.max(gridMaxX, re.x + re.w);
        }
        float gridMidX = (gridMinX + gridMaxX) * 0.5f;
        int leftLinkRiserLane = 0;
        int rightLinkRiserLane = 0;

        int peerChannelIdx = 0;
        for (int i = 0; i < linkCount; i++) {
            CachedLink cl = this.links.get(i);
            CachedNode a = cl.nodeA;
            CachedNode b = cl.nodeB;

            // Self-loop fallback (orthogonal side loop).
            if (a == b) {
                float sx = a.worldX + NODE_W;
                float sy1 = a.worldY + 12.0f;
                float sy2 = a.worldY + NODE_H - 12.0f;
                float ox = sx + 14.0f;
                cl.px[0] = sx;
                cl.py[0] = sy1;
                cl.px[1] = ox;
                cl.py[1] = sy1;
                cl.px[2] = ox;
                cl.py[2] = sy2;
                cl.px[3] = sx;
                cl.py[3] = sy2;
                cl.pointCount = 4;
                cl.labelWorldX = ox;
                cl.labelWorldY = (sy1 + sy2) * 0.5f;
                continue;
            }

            if (!this.rackEnclosures.isEmpty() && a.rackEnclosure != null && b.rackEnclosure != null) {
                if (a.rackEnclosure == b.rackEnclosure) {
                    // Intra-rack links always ride the left-side patch rail inside the rack cabinet.
                    CachedNode upper = a.worldY <= b.worldY ? a : b;
                    CachedNode lower = a.worldY <= b.worldY ? b : a;
                    int lane = intraRackCursor.merge(a.rackEnclosure.label, 1, Integer::sum) - 1;
                    float railX = upper.worldX - 5.0f - (lane % 3) * 3.0f;
                    float yOff = ((lane % 3) - 1) * 4.0f;
                    float y1 = upper.worldY + NODE_H * 0.5f + yOff;
                    float y2 = lower.worldY + NODE_H * 0.5f + yOff;
                    cl.px[0] = upper.worldX;
                    cl.py[0] = y1;
                    cl.px[1] = railX;
                    cl.py[1] = y1;
                    cl.px[2] = railX;
                    cl.py[2] = y2;
                    cl.px[3] = lower.worldX;
                    cl.py[3] = y2;
                    cl.pointCount = 4;
                    cl.labelWorldX = railX;
                    cl.labelWorldY = (y1 + y2) * 0.5f;
                    continue;
                }

                CachedRackEnclosure reA = a.rackEnclosure;
                CachedRackEnclosure reB = b.rackEnclosure;
                int lane = peerChannelIdx++;
                if (reA.rowIndex == reB.rowIndex) {
                    if (Math.abs(reA.colIndex - reB.colIndex) == 1) {
                        CachedNode left = a.worldX < b.worldX ? a : b;
                        CachedNode right = a.worldX < b.worldX ? b : a;
                        float x1 = left.worldX + NODE_W;
                        float x2 = right.worldX;
                        float yOff = ((lane % 3) - 1) * 5.0f;
                        float y1 = left.worldY + NODE_H * 0.5f + yOff;
                        float y2 = right.worldY + NODE_H * 0.5f + yOff;
                        float spanX = x2 - x1;
                        float offsetX = ((lane % 5) - 2) * 4.0f;
                        float midX = x1 + clampFloat(spanX * 0.5f + offsetX, 18.0f, Math.max(18.0f, spanX - 18.0f));
                        if (Math.abs(y1 - y2) < 1.5f) {
                            cl.px[0] = x1;
                            cl.py[0] = y1;
                            cl.px[1] = x2;
                            cl.py[1] = y1;
                            cl.pointCount = 2;
                            cl.labelWorldX = midX;
                            cl.labelWorldY = y1;
                        } else {
                            cl.px[0] = x1;
                            cl.py[0] = y1;
                            cl.px[1] = midX;
                            cl.py[1] = y1;
                            cl.px[2] = midX;
                            cl.py[2] = y2;
                            cl.px[3] = x2;
                            cl.py[3] = y2;
                            cl.pointCount = 4;
                            cl.labelWorldX = midX;
                            cl.labelWorldY = (y1 + y2) * 0.5f;
                        }
                    } else {
                        // Non-adjacent racks in same row route through the overhead aisle corridor.
                        float yOff = ((lane % 3) - 1) * 4.0f;
                        boolean goRightA = a.worldX < b.worldX;
                        float anchorXA = goRightA ? (a.worldX + NODE_W) : a.worldX;
                        float anchorXB = goRightA ? b.worldX : (b.worldX + NODE_W);
                        float gapXA = goRightA ? (reA.x + reA.w + 8.0f + (lane % 3) * 4.0f) : (reA.x - 8.0f - (lane % 3) * 4.0f);
                        float gapXB = goRightA ? (reB.x - 8.0f - (lane % 3) * 4.0f) : (reB.x + reB.w + 8.0f + (lane % 3) * 4.0f);
                        float channelY = reA.rowTopY - 8.0f - (lane % 5) * 5.0f;
                        float y1 = a.worldY + NODE_H * 0.5f + yOff;
                        float y2 = b.worldY + NODE_H * 0.5f + yOff;
                        cl.px[0] = anchorXA;
                        cl.py[0] = y1;
                        cl.px[1] = gapXA;
                        cl.py[1] = y1;
                        cl.px[2] = gapXA;
                        cl.py[2] = channelY;
                        cl.px[3] = gapXB;
                        cl.py[3] = channelY;
                        cl.px[4] = gapXB;
                        cl.py[4] = y2;
                        cl.px[5] = anchorXB;
                        cl.py[5] = y2;
                        cl.pointCount = 6;
                        cl.labelWorldX = (gapXA + gapXB) * 0.5f;
                        cl.labelWorldY = channelY;
                    }
                    continue;
                }

                // Cross-row link: route through the overhead horizontal aisle corridor above each
                // endpoint's row and the nearest left/right side riser corridor outside the grid,
                // keeping links completely clear of intermediate rack enclosures.
                float yOff = ((lane % 3) - 1) * 4.0f;
                float y1 = a.worldY + NODE_H * 0.5f + yOff;
                float y2 = b.worldY + NODE_H * 0.5f + yOff;
                float sideOff = 8.0f + (lane % 3) * 4.0f;
                boolean useLeft = (((a.worldX + b.worldX) * 0.5f) + NODE_W * 0.5f) < gridMidX;
                float anchorXA = useLeft ? a.worldX : (a.worldX + NODE_W);
                float gapXA = useLeft ? (reA.x - sideOff) : (reA.x + reA.w + sideOff);
                float anchorXB = useLeft ? b.worldX : (b.worldX + NODE_W);
                float gapXB = useLeft ? (reB.x - sideOff) : (reB.x + reB.w + sideOff);
                float corridorAY = reA.rowTopY - 8.0f - (lane % 4) * 5.0f;
                float corridorBY = reB.rowTopY - 8.0f - (lane % 4) * 5.0f;
                float riserX = useLeft
                        ? (gridMinX - 16.0f - (leftLinkRiserLane++ % 4) * 6.0f)
                        : (gridMaxX + 16.0f + (rightLinkRiserLane++ % 4) * 6.0f);

                cl.px[0] = anchorXA;
                cl.py[0] = y1;
                cl.px[1] = gapXA;
                cl.py[1] = y1;
                cl.px[2] = gapXA;
                cl.py[2] = corridorAY;
                cl.px[3] = riserX;
                cl.py[3] = corridorAY;
                cl.px[4] = riserX;
                cl.py[4] = corridorBY;
                cl.px[5] = gapXB;
                cl.py[5] = corridorBY;
                cl.px[6] = gapXB;
                cl.py[6] = y2;
                cl.px[7] = anchorXB;
                cl.py[7] = y2;
                cl.pointCount = 8;
                cl.labelWorldX = riserX;
                cl.labelWorldY = (corridorAY + corridorBY) * 0.5f;
                continue;
            }

            if (Math.abs(a.worldY - b.worldY) <= 1.0f) {
                // Same-layer peer / MLAG link.
                CachedNode left = a.worldX <= b.worldX ? a : b;
                CachedNode right = a.worldX <= b.worldX ? b : a;
                float gap = right.worldX - (left.worldX + NODE_W);
                boolean adjacent = (right.orderInTier - left.orderInTier == 1) && gap > 0.0f;
                if (adjacent) {
                    float yOff = 14.0f + ((peerChannelIdx % 3) * 5.0f);
                    float yLine = left.worldY + yOff;
                    cl.px[0] = left.worldX + NODE_W;
                    cl.py[0] = yLine;
                    cl.px[1] = right.worldX;
                    cl.py[1] = yLine;
                    cl.pointCount = 2;
                    cl.labelWorldX = (cl.px[0] + cl.px[1]) * 0.5f;
                    cl.labelWorldY = yLine;
                } else {
                    float channelY = left.worldY + NODE_H + 10.0f + ((peerChannelIdx % 4) * 5.0f);
                    float x1 = left.worldX + NODE_W * 0.5f + ((peerChannelIdx % 3) - 1) * 8.0f;
                    float x2 = right.worldX + NODE_W * 0.5f + ((peerChannelIdx % 3) - 1) * 8.0f;
                    cl.px[0] = x1;
                    cl.py[0] = left.worldY + NODE_H;
                    cl.px[1] = x1;
                    cl.py[1] = channelY;
                    cl.px[2] = x2;
                    cl.py[2] = channelY;
                    cl.px[3] = x2;
                    cl.py[3] = right.worldY + NODE_H;
                    cl.pointCount = 4;
                    cl.labelWorldX = (x1 + x2) * 0.5f;
                    cl.labelWorldY = channelY;
                }
                peerChannelIdx++;
            } else {
                // Cross-layer hierarchical link routed via horizontal Manhattan channel.
                CachedNode upper = a.worldY < b.worldY ? a : b;
                CachedNode lower = a.worldY < b.worldY ? b : a;
                long upperId = upper.view.deviceNodeId();
                long lowerId = lower.view.deviceNodeId();

                int uIdx = bottomSeen.getOrDefault(upperId, 0);
                bottomSeen.put(upperId, uIdx + 1);
                int uTot = bottomCount.getOrDefault(upperId, 1);

                int lIdx = topSeen.getOrDefault(lowerId, 0);
                topSeen.put(lowerId, lIdx + 1);
                int lTot = topCount.getOrDefault(lowerId, 1);

                float x1 = distributedAnchorX(upper.worldX, uIdx, uTot);
                float x2 = distributedAnchorX(lower.worldX, lIdx, lTot);
                float y1 = upper.worldY + NODE_H;
                float y2 = lower.worldY;
                float span = y2 - y1;
                int band = this.edgeAnchorCursor[upper.tier & 7]++;
                float offset = ((band % 5) - 2) * 4.5f;
                float channelY = y1 + clampFloat(span * 0.5f + offset, 8.0f, Math.max(8.0f, span - 8.0f));

                if (Math.abs(x1 - x2) < 1.5f) {
                    cl.px[0] = x1;
                    cl.py[0] = y1;
                    cl.px[1] = x1;
                    cl.py[1] = y2;
                    cl.pointCount = 2;
                    cl.labelWorldX = x1;
                    cl.labelWorldY = y1 + span * 0.5f;
                } else {
                    cl.px[0] = x1;
                    cl.py[0] = y1;
                    cl.px[1] = x1;
                    cl.py[1] = channelY;
                    cl.px[2] = x2;
                    cl.py[2] = channelY;
                    cl.px[3] = x2;
                    cl.py[3] = y2;
                    cl.pointCount = 4;
                    cl.labelWorldX = (x1 + x2) * 0.5f;
                    cl.labelWorldY = channelY;
                }
            }
        }
    }

    private void sortByParentBarycenter(List<CachedNode> bucket) {
        Map<Long, Float> scores = new HashMap<>(bucket.size());
        for (CachedNode cn : bucket) {
            long id = cn.view.deviceNodeId();
            float sum = 0.0f;
            int count = 0;
            for (int i = 0, n = this.links.size(); i < n; i++) {
                CachedLink cl = this.links.get(i);
                CachedNode other = null;
                if (cl.nodeA.view.deviceNodeId() == id && cl.nodeB.tier < cn.tier) {
                    other = cl.nodeB;
                } else if (cl.nodeB.view.deviceNodeId() == id && cl.nodeA.tier < cn.tier) {
                    other = cl.nodeA;
                }
                if (other != null) {
                    sum += other.worldX + NODE_W * 0.5f;
                    count++;
                }
            }
            scores.put(id, count > 0 ? (sum / count) : Float.POSITIVE_INFINITY);
        }
        bucket.sort((a, b) -> {
            int c = Float.compare(scores.get(a.view.deviceNodeId()), scores.get(b.view.deviceNodeId()));
            if (c != 0) {
                return c;
            }
            return NODE_ORDER_COMPARATOR.compare(a, b);
        });
    }

    private static float distributedAnchorX(float nodeX, int index, int total) {
        if (total <= 1) {
            return nodeX + NODE_W * 0.5f;
        }
        float usableW = NODE_W - 20.0f;
        float frac = (float) index / (float) (total - 1);
        return nodeX + 10.0f + usableW * frac;
    }

    private void updateHoverState(int mouseX, int mouseY) {
        if (!isInsideViewport(mouseX, mouseY)) {
            this.hoveredNodeId = -1L;
            this.hoveredLinkId = -1L;
            this.hoveredTrunkIndex = -1;
            return;
        }
        CachedNode node = hitTestNode(mouseX, mouseY);
        if (node != null) {
            this.hoveredNodeId = node.view.deviceNodeId();
            this.hoveredLinkId = -1L;
            this.hoveredTrunkIndex = -1;
            return;
        }
        this.hoveredNodeId = -1L;
        CachedLink link = hitTestLink(mouseX, mouseY);
        if (link != null) {
            this.hoveredLinkId = link.view.linkId();
            this.hoveredTrunkIndex = -1;
            return;
        }
        this.hoveredLinkId = -1L;
        this.hoveredTrunkIndex = hitTestTrunk(mouseX, mouseY);
    }

    private CachedNode hitTestNode(double mouseX, double mouseY) {
        for (int i = this.nodes.size() - 1; i >= 0; i--) {
            CachedNode cn = this.nodes.get(i);
            int sx = toScreenX(cn.worldX);
            int sy = toScreenY(cn.worldY);
            int sRight = toScreenX(cn.worldX + NODE_W);
            int sBottom = toScreenY(cn.worldY + NODE_H);
            int sw = Math.max(8, sRight - sx);
            int sh = Math.max(4, sBottom - sy);
            if (mouseX >= sx && mouseX < sx + sw && mouseY >= sy && mouseY < sy + sh) {
                return cn;
            }
        }
        return null;
    }

    private CachedLink hitTestLink(double mouseX, double mouseY) {
        CachedLink best = null;
        double bestDist = LINK_HIT_DISTANCE;
        for (int i = 0, n = this.links.size(); i < n; i++) {
            CachedLink cl = this.links.get(i);
            for (int s = 0; s < cl.pointCount - 1; s++) {
                double d = pointToOrthoSegmentDist(
                        mouseX, mouseY,
                        toScreenX(cl.px[s]), toScreenY(cl.py[s]),
                        toScreenX(cl.px[s + 1]), toScreenY(cl.py[s + 1]));
                if (d < bestDist) {
                    bestDist = d;
                    best = cl;
                }
            }
        }
        return best;
    }

    private int hitTestTrunk(double mouseX, double mouseY) {
        int best = -1;
        double bestDist = TRUNK_HIT_DISTANCE;
        for (int i = 0, n = this.trunks.size(); i < n; i++) {
            CachedTrunk ct = this.trunks.get(i);
            for (int s = 0; s < ct.pointCount - 1; s++) {
                double d = pointToOrthoSegmentDist(
                        mouseX, mouseY,
                        toScreenX(ct.px[s]), toScreenY(ct.py[s]),
                        toScreenX(ct.px[s + 1]), toScreenY(ct.py[s + 1]));
                if (d < bestDist) {
                    bestDist = d;
                    best = i;
                }
            }
        }
        return best;
    }

    private boolean isFocusDimmingActive() {
        return this.highlightedVlan > 0
                || this.hoveredNodeId != -1L
                || this.hoveredLinkId != -1L
                || this.selectedLinkId != -1L
                || this.hoveredTrunkIndex != -1;
    }

    private boolean isNodeFocused(CachedNode cn) {
        if (this.highlightedVlan > 0 && cn.view.vlanId() != this.highlightedVlan) {
            return false;
        }
        if (this.hoveredNodeId != -1L) {
            long id = cn.view.deviceNodeId();
            return id == this.hoveredNodeId || areNodesDirectlyLinked(id, this.hoveredNodeId);
        }
        long focusLinkId = this.hoveredLinkId != -1L ? this.hoveredLinkId : this.selectedLinkId;
        if (focusLinkId != -1L) {
            CachedLink cl = this.linkById.get(focusLinkId);
            return cl != null && (cl.nodeA == cn || cl.nodeB == cn);
        }
        if (this.hoveredTrunkIndex >= 0 && this.hoveredTrunkIndex < this.trunks.size()) {
            CachedTrunk ct = this.trunks.get(this.hoveredTrunkIndex);
            if (cn.rackEnclosure != null) {
                int idx = this.rackEnclosures.indexOf(cn.rackEnclosure);
                return idx == ct.rackIdxA || idx == ct.rackIdxB;
            }
            return false;
        }
        return true;
    }

    private boolean isLinkFocused(CachedLink cl) {
        if (this.highlightedVlan > 0
                && cl.view.vlanId() != this.highlightedVlan
                && cl.nodeA.view.vlanId() != this.highlightedVlan
                && cl.nodeB.view.vlanId() != this.highlightedVlan) {
            return false;
        }
        if (this.hoveredNodeId != -1L) {
            return cl.nodeA.view.deviceNodeId() == this.hoveredNodeId
                    || cl.nodeB.view.deviceNodeId() == this.hoveredNodeId;
        }
        long focusLinkId = this.hoveredLinkId != -1L ? this.hoveredLinkId : this.selectedLinkId;
        if (focusLinkId != -1L) {
            return cl.view.linkId() == focusLinkId;
        }
        if (this.hoveredTrunkIndex != -1) {
            return false;
        }
        return true;
    }

    private boolean isTrunkFocused(CachedTrunk ct, int trunkIndex) {
        if (this.hoveredTrunkIndex == trunkIndex) {
            return true;
        }
        if (this.highlightedVlan > 0) {
            boolean matchA = ct.rackIdxA >= 0 && this.rackEnclosures.get(ct.rackIdxA).containsVlan(this.highlightedVlan);
            boolean matchB = ct.rackIdxB >= 0 && this.rackEnclosures.get(ct.rackIdxB).containsVlan(this.highlightedVlan);
            if (!matchA && !matchB) {
                return false;
            }
        }
        if (this.hoveredNodeId != -1L) {
            return (ct.rackIdxA >= 0 && this.rackEnclosures.get(ct.rackIdxA).containsNodeId(this.hoveredNodeId))
                    || (ct.rackIdxB >= 0 && this.rackEnclosures.get(ct.rackIdxB).containsNodeId(this.hoveredNodeId));
        }
        if (this.hoveredLinkId != -1L || this.selectedLinkId != -1L || this.hoveredTrunkIndex != -1) {
            return false;
        }
        return true;
    }

    private boolean isTrunkEndpointActive(CachedTrunk ct) {
        if (ct.rackIdxA >= 0) {
            CachedRackEnclosure reA = this.rackEnclosures.get(ct.rackIdxA);
            if (reA.containsNodeId(this.selectedNodeId) || reA.containsNodeId(this.hoveredNodeId)) {
                return true;
            }
        }
        if (ct.rackIdxB >= 0) {
            CachedRackEnclosure reB = this.rackEnclosures.get(ct.rackIdxB);
            if (reB.containsNodeId(this.selectedNodeId) || reB.containsNodeId(this.hoveredNodeId)) {
                return true;
            }
        }
        return false;
    }

    private boolean isRackEndpointActive(CachedRackEnclosure re, int rackIndex) {
        if (re.containsNodeId(this.selectedNodeId) || re.containsNodeId(this.hoveredNodeId)) {
            return true;
        }
        if (this.hoveredTrunkIndex >= 0 && this.hoveredTrunkIndex < this.trunks.size()) {
            CachedTrunk ct = this.trunks.get(this.hoveredTrunkIndex);
            return ct.rackIdxA == rackIndex || ct.rackIdxB == rackIndex;
        }
        return false;
    }

    private boolean isRackFocused(CachedRackEnclosure re, int rackIndex) {
        if (this.highlightedVlan > 0 && !re.containsVlan(this.highlightedVlan)) {
            return false;
        }
        if (this.hoveredNodeId != -1L) {
            if (re.containsNodeId(this.hoveredNodeId)) {
                return true;
            }
            for (int i = 0, n = re.rackNodes.size(); i < n; i++) {
                if (areNodesDirectlyLinked(re.rackNodes.get(i).view.deviceNodeId(), this.hoveredNodeId)) {
                    return true;
                }
            }
            return false;
        }
        long focusLinkId = this.hoveredLinkId != -1L ? this.hoveredLinkId : this.selectedLinkId;
        if (focusLinkId != -1L) {
            CachedLink cl = this.linkById.get(focusLinkId);
            return cl != null && (cl.nodeA.rackEnclosure == re || cl.nodeB.rackEnclosure == re);
        }
        if (this.hoveredTrunkIndex >= 0 && this.hoveredTrunkIndex < this.trunks.size()) {
            CachedTrunk ct = this.trunks.get(this.hoveredTrunkIndex);
            return ct.rackIdxA == rackIndex || ct.rackIdxB == rackIndex;
        }
        return true;
    }

    private boolean areNodesDirectlyLinked(long idA, long idB) {
        for (int i = 0, n = this.links.size(); i < n; i++) {
            CachedLink cl = this.links.get(i);
            long a = cl.nodeA.view.deviceNodeId();
            long b = cl.nodeB.view.deviceNodeId();
            if ((a == idA && b == idB) || (a == idB && b == idA)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasCrossRowTrunk() {
        for (int i = 0, n = this.trunks.size(); i < n; i++) {
            CachedTrunk ct = this.trunks.get(i);
            if (ct.rackIdxA >= 0 && ct.rackIdxB >= 0
                    && this.rackEnclosures.get(ct.rackIdxA).rowIndex
                    != this.rackEnclosures.get(ct.rackIdxB).rowIndex) {
                return true;
            }
        }
        return false;
    }

    private boolean hasCrossRowLink() {
        for (int i = 0, n = this.links.size(); i < n; i++) {
            CachedLink cl = this.links.get(i);
            if (cl.nodeA.rackEnclosure != null && cl.nodeB.rackEnclosure != null
                    && cl.nodeA.rackEnclosure.rowIndex != cl.nodeB.rackEnclosure.rowIndex) {
                return true;
            }
        }
        return false;
    }

    private static double pointToOrthoSegmentDist(
            double mx,
            double my,
            double x1,
            double y1,
            double x2,
            double y2
    ) {
        double minX = Math.min(x1, x2);
        double maxX = Math.max(x1, x2);
        double minY = Math.min(y1, y2);
        double maxY = Math.max(y1, y2);
        double clampedX = Math.max(minX, Math.min(maxX, mx));
        double clampedY = Math.max(minY, Math.min(maxY, my));
        double dx = mx - clampedX;
        double dy = my - clampedY;
        return Math.sqrt(dx * dx + dy * dy);
    }

    private boolean hasNodeSetChanged(List<TopologyNodeView> nodeViews) {
        int incomingCount = nodeViews == null ? 0 : nodeViews.size();
        if (incomingCount != this.nodes.size()) {
            return true;
        }
        if (nodeViews == null) {
            return false;
        }
        for (int i = 0; i < incomingCount; i++) {
            TopologyNodeView nv = nodeViews.get(i);
            if (nv == null || !this.nodeById.containsKey(nv.deviceNodeId())) {
                return true;
            }
        }
        return false;
    }

    private boolean isInsideViewport(double mouseX, double mouseY) {
        return mouseX >= this.viewX && mouseX < this.viewX + this.viewW
                && mouseY >= this.viewY && mouseY < this.viewY + this.viewH;
    }

    private int toScreenX(float worldX) {
        return this.viewX + Math.round(this.panX + worldX * this.zoom);
    }

    private int toScreenY(float worldY) {
        return this.viewY + Math.round(this.panY + worldY * this.zoom);
    }

    private void setZoomInternal(float targetZoom) {
        float clamped = clampFloat(targetZoom, MIN_ZOOM, MAX_ZOOM);
        this.zoom = clamped;
        int pct = clampInt(Math.round(clamped * 100.0f) - 10, 0, ZOOM_PCT_STRINGS.length - 1);
        this.cachedZoomLabel = ZOOM_PCT_STRINGS[pct];
    }

    private static int resolveLinkColor(TopologyLinkView lv) {
        if (lv.brokenL1() || lv.lacpSuspended()) {
            return COLOR_LINK_FAULT;
        }
        if (lv.stpBlocked()) {
            return COLOR_LINK_STP;
        }
        if (lv.negotiatedMbps() >= SPEED_100G_MBPS) {
            return COLOR_LINK_100G;
        }
        if (lv.negotiatedMbps() >= SPEED_10G_MBPS) {
            return COLOR_LINK_10G;
        }
        if (lv.negotiatedMbps() > 0L) {
            return COLOR_LINK_1G;
        }
        return COLOR_LINK_DOWN;
    }

    private static int resolveTrunkCoreColor(TopologyTrunkView tv) {
        String upper = tv.cableLabel().toUpperCase(java.util.Locale.ROOT);
        if (tv.maxMbps() >= SPEED_400G_MBPS
                || upper.contains("MPO")
                || upper.contains("400G")
                || upper.contains("800G")
                || upper.contains("OSFP")
                || upper.contains("QSFP-DD")) {
            return COLOR_TRUNK_MPO;
        }
        if (tv.optical()
                || upper.contains("OM")
                || upper.contains("OS2")
                || upper.contains("OS1")
                || upper.contains("FIBER")
                || upper.contains("OPT")) {
            return COLOR_TRUNK_OPTICAL;
        }
        return COLOR_TRUNK_COPPER;
    }

    private static int computeDominantVlan(List<CachedNode> rackNodes) {
        if (rackNodes == null || rackNodes.isEmpty()) {
            return 0;
        }
        int bestVlan = 0;
        int bestCount = 0;
        for (int i = 0, n = rackNodes.size(); i < n; i++) {
            int v = rackNodes.get(i).view.vlanId();
            if (v <= 0) {
                continue;
            }
            int count = 0;
            for (int j = 0; j < n; j++) {
                if (rackNodes.get(j).view.vlanId() == v) {
                    count++;
                }
            }
            if (count > bestCount || (count == bestCount && (bestVlan == 0 || v < bestVlan))) {
                bestCount = count;
                bestVlan = v;
            }
        }
        return bestVlan;
    }

    private static String vlanBadgeString(int vlanId) {
        if (vlanId > 0 && vlanId < COMMON_VLAN_BADGES.length) {
            return COMMON_VLAN_BADGES[vlanId];
        }
        return vlanId > 0 ? ("V" + vlanId) : "";
    }

    private static int resolveVlanColor(int vlanId) {
        if (vlanId <= 0) {
            return COLOR_TEXT_SECONDARY;
        }
        return switch (vlanId) {
            case 1 -> 0xFF64748B;
            case 10 -> 0xFF38BDF8;
            case 20 -> 0xFF22C55E;
            case 30 -> 0xFFA855F7;
            case 40 -> 0xFFF59E0B;
            case 50 -> 0xFFEC4899;
            case 100 -> 0xFF06B6D4;
            case 200 -> 0xFFFB7185;
            default -> VLAN_PALETTE[Math.floorMod(vlanId, VLAN_PALETTE.length)];
        };
    }

    private static int defaultAccentForTier(int tier) {
        return switch (tier) {
            case TIER_CORE_ROUTER -> COLOR_LINK_100G;
            case TIER_SPINE -> COLOR_LINK_10G;
            case TIER_LEAF -> COLOR_LINK_1G;
            default -> COLOR_TEXT_SECONDARY;
        };
    }

    private static List<Component> buildTooltipLines(String raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        String[] parts = raw.split("\\n");
        List<Component> lines = new ArrayList<>(parts.length);
        for (String p : parts) {
            if (!p.isEmpty()) {
                lines.add(Component.literal(p));
            }
        }
        return lines.isEmpty() ? List.of() : List.copyOf(lines);
    }

    private static String nonNull(String s) {
        return s == null ? "" : s;
    }

    private static String clipAscii(String s, int maxLen) {
        if (s.length() <= maxLen) {
            return s;
        }
        return s.substring(0, Math.max(1, maxLen - 2)) + "..";
    }

    private static int clampInt(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static float clampFloat(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    private static int withAlpha(int argb, int alpha) {
        return ((alpha & 0xFF) << 24) | (argb & 0x00FFFFFF);
    }

    private static int blendColor(int bg, int fg, float fgWeight) {
        float w = clampFloat(fgWeight, 0.0f, 1.0f);
        float inv = 1.0f - w;
        int br = (bg >>> 16) & 0xFF;
        int bgc = (bg >>> 8) & 0xFF;
        int bb = bg & 0xFF;
        int fr = (fg >>> 16) & 0xFF;
        int fgc = (fg >>> 8) & 0xFF;
        int fb = fg & 0xFF;
        int r = Math.round(br * inv + fr * w);
        int g = Math.round(bgc * inv + fgc * w);
        int b = Math.round(bb * inv + fb * w);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
