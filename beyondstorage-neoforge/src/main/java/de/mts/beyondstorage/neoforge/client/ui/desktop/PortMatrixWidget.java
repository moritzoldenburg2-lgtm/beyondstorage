package de.mts.beyondstorage.neoforge.client.ui.desktop;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Self-contained enterprise hardware faceplate widget for switches, core L3 routers,
 * servers, access points, and terminals.
 *
 * <p>Uses pure MC 26.1.2 {@link GuiGraphicsExtractor} primitives with zero vanilla textures,
 * zero emojis, and zero per-frame string formatting or heap allocations in {@link #render}.
 * Local ARGB constants intentionally match {@code BeyondDesktopTokens} so this widget compiles
 * independently of other desktop toolkit classes.
 */
public final class PortMatrixWidget {
    // Enterprise Dark Navy / Slate tokens (matching BeyondDesktopTokens).
    public static final int APP_CANVAS = 0xFF0D1117;
    public static final int SIDEBAR_BG = 0xFF11161F;
    public static final int PANEL_BG = 0xFF161D27;
    public static final int ELEVATED_BG = 0xFF1C2533;
    public static final int INPUT_BG = 0xFF0F151E;
    public static final int BORDER = 0xFF283344;
    public static final int BORDER_ACTIVE = 0xFF3B82F6;
    public static final int TEXT_PRIMARY = 0xFFE6EDF3;
    public static final int TEXT_SECONDARY = 0xFF9AA5B4;
    public static final int TEXT_MUTED = 0xFF627084;

    // Faceplate metal & silhouette colors.
    private static final int CHASSIS_TOP_BEVEL = 0xFF243041;
    private static final int CHASSIS_BOTTOM_SHADE = 0xFF0A0E14;
    private static final int EAR_BG = 0xFF121821;
    private static final int EAR_SCREW_RING = 0xFF334155;
    private static final int JACK_FRAME_COPPER = 0xFF6B533B;
    private static final int JACK_FRAME_FIBER = 0xFF7D92A8;
    private static final int JACK_FRAME_FIBER_INNER = 0xFF47586B;
    private static final int JACK_FRAME_HOVER = 0xFF60A5FA;
    private static final int JACK_CAVITY = 0xFF090D12;
    private static final int JACK_PIN_ACTIVE = 0xFFD4A74A;
    private static final int JACK_PIN_IDLE = 0xFF5A4930;
    private static final int JACK_FERRULE_IDLE = 0xFF64748B;
    private static final int JACK_LASER_TX = 0xFF22D3EE;
    private static final int JACK_LASER_RX = 0xFF22C55E;
    private static final int JACK_BAIL_ACTIVE = 0xFFCBD5E1;
    private static final int JACK_BAIL_IDLE = 0xFF94A3B8;
    private static final int JACK_HEATSINK_DARK = 0xFF334155;
    private static final int JACK_TAB_QSFP = 0xFF06B6D4;
    private static final int JACK_TAB_OSFP = 0xFFE11D48;
    private static final int JACK_LATCH_IDLE = 0xFF334155;
    private static final int SELECTED_WASH = 0x223B82F6;
    private static final int PATCH_WASH = 0x2822D3EE;
    private static final int DISCONNECT_BG = 0x38EF4444;
    private static final int DISCONNECT_BG_HOVER = 0x66EF4444;
    private static final int DISCONNECT_BORDER = 0xFFEF4444;
    private static final int SCROLL_TRACK_BG = 0xFF0F151E;
    private static final int SCROLL_THUMB_BG = 0xFF3B4B63;
    private static final int SCROLL_THUMB_ACTIVE = 0xFF3B82F6;
    private static final int BANK_LINE_COLOR = 0xFF222C3B;

    // Status LED colors per speed / operational state.
    public static final int LED_SPEED_100G_PLUS = 0xFF22D3EE; // Bright cyan: 100G / 400G / 800G
    public static final int LED_SPEED_10G_25G = 0xFF22C55E;   // Emerald: 10G / 25G
    public static final int LED_SPEED_1G = 0xFF3B82F6;        // Blue: 1G
    public static final int LED_STP_BLOCKING = 0xFFEAB308;    // Amber: STP alternate blocking
    public static final int LED_POE_ACTIVE = 0xFFA855F7;      // Purple micro-dot: PoE active
    public static final int LED_ERROR = 0xFFEF4444;           // Crimson: LACP suspended / L1 broken / PoE exceeded
    public static final int LED_OFF = 0xFF283344;             // Dark slate: admin down / unpatched
    public static final int LED_UNPOWERED = 0xFF1C2533;       // Deep slate: unpowered

    // Layout constants.
    private static final int EAR_WIDTH = 6;
    private static final int EAR_MIN_WIDGET_WIDTH = 160;
    private static final int HEADER_HEIGHT = 13;
    private static final int HEADER_MIN_WIDGET_HEIGHT = 42;
    private static final int BAY_PAD_X = 6;
    private static final int BAY_PAD_Y = 3;
    private static final int SCROLLBAR_STRIP_H = 6;
    private static final int SCROLLBAR_TRACK_H = 3;
    private static final int SCROLL_STEP_PX = 26;
    private static final int DIVIDER_PAD_X = 5;
    private static final int ROW_GAP_2ROW = 3;
    private static final int GROUP_GAP_SWITCH = 3;
    private static final int BANK24_EXTRA_GAP = 3;
    private static final int GROUP_GAP_ROUTER = 4;

    // Pre-allocated static strings (0 allocations during render).
    private static final String EMPTY_LABEL = "NO PORTS";
    private static final String UPLINK_FULL = "UPLINK";
    private static final String UPLINK_SHORT = "UP";
    private static final String LEGEND_100G = "100G+";
    private static final String LEGEND_10G = "10G";
    private static final String LEGEND_1G = "1G";
    private static final String LEGEND_STP = "STP";
    private static final String LEGEND_ERR = "ERR";
    private static final String LEGEND_POE = "PoE";
    private static final String DISCONNECT_BTN_LABEL = "DISCONNECT";
    private static final int DISCONNECT_BTN_H = 10;

    private static final String[] LEGEND_LABELS = {
            LEGEND_100G, LEGEND_10G, LEGEND_1G, LEGEND_STP, LEGEND_ERR, LEGEND_POE
    };
    private static final int[] LEGEND_COLORS = {
            LED_SPEED_100G_PLUS, LED_SPEED_10G_25G, LED_SPEED_1G, LED_STP_BLOCKING, LED_ERROR, LED_POE_ACTIVE
    };

    private static final int MAX_STATIC_NUM = 96;
    private static final String[] STATIC_NUMS = buildNumberTable(MAX_STATIC_NUM);
    private static final String[] STATIC_P_LABELS = buildPrefixedTable("P", 96);
    private static final String[] STATIC_U_LABELS = buildPrefixedTable("U", 32);

    private static final int[] EMPTY_INT_ARRAY = new int[0];
    private static final String[] EMPTY_STRING_ARRAY = new String[0];

    public enum JackType {
        RJ45("RJ45"),
        SFP("SFP"),
        SFP_PLUS("SFP+"),
        QSFP("QSFP"),
        OSFP("OSFP");

        private final String displayName;

        JackType(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return this.displayName;
        }

        public boolean isWideDualBay() {
            return this == QSFP || this == OSFP;
        }

        public boolean isFiberCage() {
            return this != RJ45;
        }
    }

    public enum PortState {
        UP("UP"),
        ADMIN_DOWN("ADMIN DOWN"),
        UNPATCHED("UNPATCHED"),
        UNPOWERED("UNPOWERED"),
        STP_BLOCKING("STP ALT BLK"),
        LACP_SUSPENDED("LACP SUSP"),
        L1_BROKEN("L1 BROKEN"),
        POE_EXCEEDED("POE EXCEEDED");

        private final String displayName;

        PortState(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return this.displayName;
        }

        public boolean isFault() {
            return this == LACP_SUSPENDED || this == L1_BROKEN || this == POE_EXCEEDED;
        }
    }

    public enum FaceplateKind {
        SINGLE_PORT,
        SERVER_NIC,
        ROUTER,
        SWITCH
    }

    public record PortSlot(long deviceNodeId, int portIndex) {
    }

    public record PortEntry(
            long deviceNodeId,
            int portIndex,
            String shortLabel,
            boolean isUplink,
            JackType jackType,
            PortState state,
            long negotiatedMbps,
            boolean poeActive,
            boolean poeExceeded,
            int vlanId,
            int poeWatts,
            String peerSummary,
            String cachedSummaryLine,
            List<String> cachedTooltipLines,
            List<Component> cachedTooltipComponents
    ) {
        public PortEntry {
            shortLabel = shortLabel == null ? "" : shortLabel;
            jackType = jackType == null ? JackType.RJ45 : jackType;
            state = state == null ? PortState.UNPATCHED : state;
            peerSummary = peerSummary == null ? "" : peerSummary;
            cachedSummaryLine = cachedSummaryLine == null ? "" : cachedSummaryLine;
            cachedTooltipLines = cachedTooltipLines == null ? List.of() : List.copyOf(cachedTooltipLines);
            cachedTooltipComponents = cachedTooltipComponents == null ? List.of() : List.copyOf(cachedTooltipComponents);
        }

        public PortSlot slot() {
            return new PortSlot(this.deviceNodeId, this.portIndex);
        }

        public int ledColor() {
            return resolveLedColor(this.state, this.negotiatedMbps, this.poeExceeded);
        }

        public boolean isPatched() {
            return !this.peerSummary.isEmpty()
                    || this.state == PortState.UP
                    || this.state == PortState.L1_BROKEN
                    || this.state == PortState.STP_BLOCKING;
        }

        /**
         * Builds a {@link PortEntry} with all summary strings and tooltip {@link Component}s
         * pre-cached once at model update time (zero allocations during render).
         */
        public static PortEntry of(
                long deviceNodeId,
                int portIndex,
                String shortLabel,
                boolean isUplink,
                JackType jackType,
                PortState state,
                long negotiatedMbps,
                boolean poeActive,
                boolean poeExceeded,
                int vlanId,
                int poeWatts,
                @Nullable String peerSummary
        ) {
            JackType safeJack = jackType == null ? JackType.RJ45 : jackType;
            PortState safeState = state == null ? PortState.UNPATCHED : state;
            String safeLabel = (shortLabel == null || shortLabel.isEmpty())
                    ? defaultPortLabel(portIndex, isUplink)
                    : shortLabel;
            String safePeer = peerSummary == null ? "" : peerSummary.trim();

            String summary = buildSummaryLine(
                    portIndex, safeLabel, isUplink, safeState, negotiatedMbps, poeActive, poeExceeded, vlanId, poeWatts, safePeer
            );
            String detailLine = buildDetailLine(safeJack, negotiatedMbps, safeState, poeActive, poeExceeded, poeWatts);

            List<String> lines = new ArrayList<>(3);
            lines.add(summary);
            lines.add(detailLine);
            if (!safePeer.isEmpty()) {
                lines.add("Peer: " + safePeer);
            } else if (safeState == PortState.UNPATCHED) {
                lines.add("Unpatched - use Patch Mode to connect");
            } else if (safeState == PortState.ADMIN_DOWN) {
                lines.add("Administratively disabled");
            }

            int statusColor = resolveLedColor(safeState, negotiatedMbps, poeExceeded);
            int headerColor = (statusColor == LED_OFF || statusColor == LED_UNPOWERED) ? TEXT_PRIMARY : statusColor;
            List<Component> components = new ArrayList<>(lines.size());
            components.add(Component.literal(lines.get(0)).withColor(headerColor));
            components.add(Component.literal(lines.get(1)).withColor(TEXT_SECONDARY));
            if (lines.size() > 2) {
                int thirdColor = safePeer.isEmpty() ? TEXT_MUTED : TEXT_PRIMARY;
                components.add(Component.literal(lines.get(2)).withColor(thirdColor));
            }

            return new PortEntry(
                    deviceNodeId,
                    portIndex,
                    safeLabel,
                    isUplink,
                    safeJack,
                    safeState,
                    negotiatedMbps,
                    poeActive,
                    poeExceeded,
                    vlanId,
                    poeWatts,
                    safePeer,
                    summary,
                    lines,
                    components
            );
        }

        /**
         * Creates a {@link PortEntry} with custom pre-built tooltip lines (converted once to {@link Component}s).
         */
        public static PortEntry withCustomTooltip(
                long deviceNodeId,
                int portIndex,
                String shortLabel,
                boolean isUplink,
                JackType jackType,
                PortState state,
                long negotiatedMbps,
                boolean poeActive,
                boolean poeExceeded,
                int vlanId,
                int poeWatts,
                @Nullable String peerSummary,
                List<String> tooltipLines
        ) {
            JackType safeJack = jackType == null ? JackType.RJ45 : jackType;
            PortState safeState = state == null ? PortState.UNPATCHED : state;
            String safeLabel = (shortLabel == null || shortLabel.isEmpty())
                    ? defaultPortLabel(portIndex, isUplink)
                    : shortLabel;
            String safePeer = peerSummary == null ? "" : peerSummary.trim();
            List<String> safeLines = tooltipLines == null ? List.of() : List.copyOf(tooltipLines);
            String summary = safeLines.isEmpty()
                    ? buildSummaryLine(portIndex, safeLabel, isUplink, safeState, negotiatedMbps, poeActive, poeExceeded, vlanId, poeWatts, safePeer)
                    : safeLines.get(0);

            int statusColor = resolveLedColor(safeState, negotiatedMbps, poeExceeded);
            int headerColor = (statusColor == LED_OFF || statusColor == LED_UNPOWERED) ? TEXT_PRIMARY : statusColor;
            List<Component> components = new ArrayList<>(safeLines.size());
            for (int i = 0; i < safeLines.size(); i++) {
                int color = i == 0 ? headerColor : (i == 1 ? TEXT_SECONDARY : TEXT_MUTED);
                components.add(Component.literal(safeLines.get(i)).withColor(color));
            }
            return new PortEntry(
                    deviceNodeId,
                    portIndex,
                    safeLabel,
                    isUplink,
                    safeJack,
                    safeState,
                    negotiatedMbps,
                    poeActive,
                    poeExceeded,
                    vlanId,
                    poeWatts,
                    safePeer,
                    summary,
                    safeLines,
                    components
            );
        }
    }

    public record FaceplateModel(
            long deviceNodeId,
            String chassisLabel,
            String specLine,
            FaceplateKind kind,
            List<PortEntry> downlinks,
            List<PortEntry> uplinks
    ) {
        public FaceplateModel {
            chassisLabel = chassisLabel == null ? "" : chassisLabel;
            specLine = specLine == null ? "" : specLine;
            downlinks = downlinks == null ? List.of() : List.copyOf(downlinks);
            uplinks = uplinks == null ? List.of() : List.copyOf(uplinks);
            kind = kind == null ? inferFaceplateKind(downlinks.size(), uplinks.size()) : kind;
        }

        public static FaceplateModel fromPorts(
                long deviceNodeId,
                String chassisLabel,
                String specLine,
                List<PortEntry> allPorts
        ) {
            List<PortEntry> down = new ArrayList<>();
            List<PortEntry> up = new ArrayList<>();
            if (allPorts != null) {
                for (int i = 0; i < allPorts.size(); i++) {
                    PortEntry p = allPorts.get(i);
                    if (p == null) {
                        continue;
                    }
                    if (p.isUplink()) {
                        up.add(p);
                    } else {
                        down.add(p);
                    }
                }
            }
            return new FaceplateModel(
                    deviceNodeId,
                    chassisLabel,
                    specLine,
                    inferFaceplateKind(down.size(), up.size()),
                    down,
                    up
            );
        }

        public int totalPorts() {
            return this.downlinks.size() + this.uplinks.size();
        }
    }

    // Bounds and display options.
    private int x;
    private int y;
    private int width;
    private int height;
    private boolean showHeader = true;
    private boolean showLegend = true;
    private boolean showRackEars = true;
    private boolean autoSelectOnClick = true;

    // Active faceplate state.
    @Nullable
    private FaceplateModel model;
    @Nullable
    private PortSlot selectedPort;
    @Nullable
    private PortSlot pendingPatchSource;
    private boolean patchModeActive;

    // Precomputed layout arrays (rebuilt only on data/bounds changes, zero alloc in render).
    private PortEntry[] layoutEntries = new PortEntry[0];
    private int[] slotRelX = EMPTY_INT_ARRAY;
    private int[] slotRelY = EMPTY_INT_ARRAY;
    private int[] slotW = EMPTY_INT_ARRAY;
    private int[] slotH = EMPTY_INT_ARRAY;
    private boolean[] slotHero = new boolean[0];
    private int[] labelRelY = EMPTY_INT_ARRAY;
    private boolean[] drawSlotLabel = new boolean[0];

    private int[] rulerRelX = EMPTY_INT_ARRAY;
    private int[] rulerRelY = EMPTY_INT_ARRAY;
    private String[] rulerText = EMPTY_STRING_ARRAY;

    private int[] bankLineRelX = EMPTY_INT_ARRAY;
    private int bankLineTopRelY;
    private int bankLineBottomRelY;

    private boolean hasUplinkDivider;
    private int dividerRelX;
    private int dividerTopRelY;
    private int dividerBottomRelY;
    private int uplinkHeaderRelX;
    private int uplinkHeaderRelY;
    @Nullable
    private String uplinkHeaderText;
    private int uplinkHeaderColor = TEXT_MUTED;

    private boolean twoRowMode;
    private int totalContentWidth;
    private int totalContentHeight;
    private int contentOriginOffsetX;
    private int contentOriginOffsetY;

    // Computed viewport metrics.
    private int bayX;
    private int bayY;
    private int bayW;
    private int bayH;
    private int headerH;
    private int earW;
    private boolean scrollbarVisible;
    private int scrollOffset;
    private int maxScroll;
    private boolean draggingScrollbar;
    private int scrollDragStartMouseX;
    private int scrollDragStartOffset;

    // Cached hover state (index into layoutEntries, or -1).
    private int hoveredIndex = -1;

    // Unpatch callback and pre-cached header disconnect state (zero alloc in render).
    @Nullable
    private Consumer<PortSlot> onPortUnpatchRequested;
    @Nullable
    private PortEntry cachedSelectedPatchedEntry;
    private String cachedHeaderPeerLine = "";
    private boolean disconnectBtnVisible;
    private int disconnectBtnX;
    private int disconnectBtnY;
    private int disconnectBtnW;

    public PortMatrixWidget() {
        this(0, 0, 0, 0);
    }

    public PortMatrixWidget(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = Math.max(0, width);
        this.height = Math.max(0, height);
        recomputeLayout();
    }

    public void setOnPortUnpatchRequested(@Nullable Consumer<PortSlot> callback) {
        this.onPortUnpatchRequested = callback;
    }

    public void setBounds(int x, int y, int width, int height) {
        int safeW = Math.max(0, width);
        int safeH = Math.max(0, height);
        boolean sizeChanged = (safeW != this.width || safeH != this.height);
        this.x = x;
        this.y = y;
        this.width = safeW;
        this.height = safeH;
        if (sizeChanged) {
            recomputeLayout();
        } else {
            recomputeViewportMetrics();
        }
    }

    public void setShowHeader(boolean showHeader) {
        if (this.showHeader != showHeader) {
            this.showHeader = showHeader;
            recomputeLayout();
        }
    }

    public void setShowLegend(boolean showLegend) {
        this.showLegend = showLegend;
    }

    public void setShowRackEars(boolean showRackEars) {
        if (this.showRackEars != showRackEars) {
            this.showRackEars = showRackEars;
            recomputeLayout();
        }
    }

    public void setAutoSelectOnClick(boolean autoSelectOnClick) {
        this.autoSelectOnClick = autoSelectOnClick;
    }

    public void setFaceplate(@Nullable FaceplateModel model) {
        this.model = model;
        this.hoveredIndex = -1;
        this.scrollOffset = 0;
        recomputeLayout();
        refreshHeaderDisconnectCache();
    }

    public void setPorts(long deviceNodeId, String chassisLabel, String specLine, List<PortEntry> ports) {
        setFaceplate(FaceplateModel.fromPorts(deviceNodeId, chassisLabel, specLine, ports));
    }

    public void setSelectedPort(@Nullable PortSlot slot) {
        this.selectedPort = slot;
        refreshHeaderDisconnectCache();
    }

    @Nullable
    public PortSlot getSelectedPort() {
        return this.selectedPort;
    }

    public void clearSelection() {
        this.selectedPort = null;
        refreshHeaderDisconnectCache();
    }

    public void setPendingPatchSource(@Nullable PortSlot slot) {
        this.pendingPatchSource = slot;
    }

    @Nullable
    public PortSlot getPendingPatchSource() {
        return this.pendingPatchSource;
    }

    public void clearPendingPatchSource() {
        this.pendingPatchSource = null;
    }

    public void setPatchModeActive(boolean active) {
        this.patchModeActive = active;
    }

    public boolean isPatchModeActive() {
        return this.patchModeActive;
    }

    @Nullable
    public FaceplateModel getModel() {
        return this.model;
    }

    public int getPortCount() {
        return this.layoutEntries.length;
    }

    public int getX() {
        return this.x;
    }

    public int getY() {
        return this.y;
    }

    public int getWidth() {
        return this.width;
    }

    public int getHeight() {
        return this.height;
    }

    public int getTotalContentWidth() {
        return this.totalContentWidth;
    }

    public int getScrollOffset() {
        return this.scrollOffset;
    }

    public int getMaxScroll() {
        return this.maxScroll;
    }

    public void setScrollOffset(int offset) {
        this.scrollOffset = clamp(offset, 0, this.maxScroll);
    }

    public int getPreferredHeight() {
        FaceplateModel m = this.model;
        if (m == null || m.totalPorts() == 0) {
            return 44;
        }
        return switch (m.kind()) {
            case SINGLE_PORT -> 54;
            case SERVER_NIC, ROUTER -> 52;
            case SWITCH -> 66;
        };
    }

    public void ensurePortVisible(@Nullable PortSlot slot) {
        if (slot == null || this.maxScroll <= 0) {
            return;
        }
        for (int i = 0; i < this.layoutEntries.length; i++) {
            PortEntry entry = this.layoutEntries[i];
            if (entry.deviceNodeId() == slot.deviceNodeId() && entry.portIndex() == slot.portIndex()) {
                int left = this.slotRelX[i] - 4;
                int right = this.slotRelX[i] + this.slotW[i] + 4;
                if (left < this.scrollOffset) {
                    setScrollOffset(left);
                } else if (right > this.scrollOffset + this.bayW) {
                    setScrollOffset(right - this.bayW);
                }
                return;
            }
        }
    }

    @Nullable
    public PortEntry getHoveredEntry() {
        if (this.hoveredIndex >= 0 && this.hoveredIndex < this.layoutEntries.length) {
            return this.layoutEntries[this.hoveredIndex];
        }
        return null;
    }

    @Nullable
    public PortSlot getHoveredPort() {
        PortEntry entry = getHoveredEntry();
        return entry == null ? null : entry.slot();
    }

    public List<String> getHoveredTooltipLines() {
        PortEntry entry = getHoveredEntry();
        return entry == null ? List.of() : entry.cachedTooltipLines();
    }

    public List<Component> getHoveredTooltipComponents() {
        PortEntry entry = getHoveredEntry();
        return entry == null ? List.of() : entry.cachedTooltipComponents();
    }

    public boolean isMouseOver(double mouseX, double mouseY) {
        return mouseX >= this.x && mouseX < this.x + this.width
                && mouseY >= this.y && mouseY < this.y + this.height;
    }

    public void updateHover(double mouseX, double mouseY) {
        this.hoveredIndex = hitTestIndex(mouseX, mouseY);
    }

    /**
     * Renders the complete hardware faceplate with zero heap allocations and zero string formatting.
     */
    public void render(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        if (this.width <= 2 || this.height <= 2) {
            this.hoveredIndex = -1;
            return;
        }

        // Update hover index against current viewport.
        this.hoveredIndex = hitTestIndex(mouseX, mouseY);

        // Outer chassis metal housing.
        g.fill(this.x, this.y, this.x + this.width, this.y + this.height, PANEL_BG);
        g.fill(this.x + 1, this.y + 1, this.x + this.width - 1, this.y + 2, CHASSIS_TOP_BEVEL);
        g.fill(this.x + 1, this.y + this.height - 2, this.x + this.width - 1, this.y + this.height - 1, CHASSIS_BOTTOM_SHADE);
        g.outline(this.x, this.y, this.width, this.height, this.patchModeActive ? LED_SPEED_100G_PLUS : BORDER);

        // Side rack ears with slotted mounting screw holes.
        if (this.earW > 0) {
            drawRackEar(g, this.x + 1, this.y + 1, this.earW - 1, this.height - 2, true);
            drawRackEar(g, this.x + this.width - this.earW, this.y + 1, this.earW - 1, this.height - 2, false);
        }

        // Top faceplate header bar.
        if (this.headerH > 0) {
            drawHeader(g, font, mouseX, mouseY);
        }

        // Recessed port bay frame.
        if (this.bayW <= 0 || this.bayH <= 0) {
            return;
        }
        g.fill(this.bayX, this.bayY, this.bayX + this.bayW, this.bayY + this.bayH, SIDEBAR_BG);

        if (this.layoutEntries.length == 0) {
            int labelW = font.width(EMPTY_LABEL);
            int tx = this.bayX + (this.bayW - labelW) / 2;
            int ty = this.bayY + (this.bayH - 8) / 2;
            g.text(font, EMPTY_LABEL, tx, ty, TEXT_MUTED, false);
            return;
        }

        int drawOriginX = this.bayX + this.contentOriginOffsetX - this.scrollOffset;
        int drawOriginY = this.bayY + this.contentOriginOffsetY;

        g.enableScissor(this.bayX, this.bayY, this.bayX + this.bayW, this.bayY + this.bayH);
        try {
            // Subtle 24-port bank separator lines on dense 2-row switch plates.
            for (int i = 0; i < this.bankLineRelX.length; i++) {
                int lx = drawOriginX + this.bankLineRelX[i];
                if (lx >= this.bayX && lx < this.bayX + this.bayW) {
                    g.fill(lx, drawOriginY + this.bankLineTopRelY, lx + 1, drawOriginY + this.bankLineBottomRelY, BANK_LINE_COLOR);
                }
            }

            // 1 px vertical divider between downlinks and right-side uplink block.
            if (this.hasUplinkDivider) {
                int dx = drawOriginX + this.dividerRelX;
                if (dx >= this.bayX && dx < this.bayX + this.bayW) {
                    g.fill(dx, drawOriginY + this.dividerTopRelY, dx + 1, drawOriginY + this.dividerBottomRelY, BORDER);
                }
            }

            // Optional uplink micro-header.
            if (this.uplinkHeaderText != null && drawOriginY + this.uplinkHeaderRelY >= this.bayY) {
                g.text(font, this.uplinkHeaderText,
                        drawOriginX + this.uplinkHeaderRelX,
                        drawOriginY + this.uplinkHeaderRelY,
                        this.uplinkHeaderColor,
                        false);
            }

            // Compact bank ruler numbers (1, 9, 17, 25, ...).
            for (int i = 0; i < this.rulerText.length; i++) {
                int rx = drawOriginX + this.rulerRelX[i];
                int ry = drawOriginY + this.rulerRelY[i];
                if (ry >= this.bayY && ry + 7 <= this.bayY + this.bayH
                        && rx + 18 >= this.bayX && rx < this.bayX + this.bayW) {
                    g.text(font, this.rulerText[i], rx, ry, TEXT_MUTED, false);
                }
            }

            // Render every port jack visible in the scissor viewport.
            int visLeft = this.bayX - 4;
            int visRight = this.bayX + this.bayW + 4;
            for (int i = 0; i < this.layoutEntries.length; i++) {
                int px = drawOriginX + this.slotRelX[i];
                int pw = this.slotW[i];
                if (px + pw < visLeft || px > visRight) {
                    continue;
                }
                int py = drawOriginY + this.slotRelY[i];
                int ph = this.slotH[i];
                PortEntry entry = this.layoutEntries[i];

                boolean hovered = (i == this.hoveredIndex);
                boolean selected = matchesSlot(entry, this.selectedPort);
                boolean patchSource = matchesSlot(entry, this.pendingPatchSource);

                drawPortSlot(g, entry, px, py, pw, ph, this.slotHero[i], hovered, selected, patchSource);

                if (this.drawSlotLabel[i]) {
                    String lbl = entry.shortLabel();
                    int lw = font.width(lbl);
                    int lx = px + (pw - lw) / 2;
                    int ly = drawOriginY + this.labelRelY[i];
                    if (ly >= this.bayY && ly + 7 <= this.bayY + this.bayH) {
                        int textColor = patchSource ? LED_SPEED_100G_PLUS
                                : (selected || hovered ? TEXT_PRIMARY : TEXT_SECONDARY);
                        g.text(font, lbl, lx, ly, textColor, false);
                    }
                }
            }
        } finally {
            g.disableScissor();
        }

        // Slim horizontal scrollbar when content overflows bay width.
        if (this.scrollbarVisible) {
            drawScrollbar(g, mouseX, mouseY);
        }
    }

    /**
     * Submits the pre-cached tooltip {@link Component} list for the currently hovered port.
     * Performs zero string formatting or list allocations per frame.
     */
    public void renderTooltip(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        PortEntry hovered = getHoveredEntry();
        if (hovered != null && !hovered.cachedTooltipComponents().isEmpty()) {
            g.setComponentTooltipForNextFrame(font, hovered.cachedTooltipComponents(), mouseX, mouseY);
        }
    }

    /**
     * Handles click interaction: grabs scrollbar thumb when applicable, or selects & returns
     * the clicked {@link PortSlot}.
     */
    @Nullable
    public PortSlot mouseClicked(double mouseX, double mouseY, int button) {
        if (!isMouseOver(mouseX, mouseY)) {
            return null;
        }
        if (button == 0 && this.disconnectBtnVisible && this.cachedSelectedPatchedEntry != null
                && mouseX >= this.disconnectBtnX && mouseX < this.disconnectBtnX + this.disconnectBtnW
                && mouseY >= this.disconnectBtnY && mouseY < this.disconnectBtnY + DISCONNECT_BTN_H) {
            if (this.onPortUnpatchRequested != null) {
                this.onPortUnpatchRequested.accept(this.cachedSelectedPatchedEntry.slot());
            }
            return null;
        }
        if (button == 0 && this.scrollbarVisible && isMouseOverScrollbar(mouseX, mouseY)) {
            int trackX = this.bayX;
            int trackW = this.bayW;
            int thumbW = computeThumbWidth(trackW);
            int thumbX = computeThumbX(trackX, trackW, thumbW);
            if (mouseX >= thumbX && mouseX <= thumbX + thumbW) {
                this.draggingScrollbar = true;
                this.scrollDragStartMouseX = (int) Math.round(mouseX);
                this.scrollDragStartOffset = this.scrollOffset;
            } else {
                // Jump thumb center directly to click coordinate.
                int targetThumbX = (int) Math.round(mouseX) - thumbW / 2;
                int scrollablePx = Math.max(1, trackW - thumbW);
                float ratio = clamp((targetThumbX - trackX) / (float) scrollablePx, 0.0f, 1.0f);
                setScrollOffset(Math.round(ratio * this.maxScroll));
                this.draggingScrollbar = true;
                this.scrollDragStartMouseX = (int) Math.round(mouseX);
                this.scrollDragStartOffset = this.scrollOffset;
            }
            return null;
        }

        int hit = hitTestIndex(mouseX, mouseY);
        if (hit >= 0) {
            PortEntry entry = this.layoutEntries[hit];
            PortSlot clicked = entry.slot();
            if (button == 1) {
                if (entry.isPatched() && this.onPortUnpatchRequested != null) {
                    this.onPortUnpatchRequested.accept(clicked);
                }
                return null;
            }
            if (this.autoSelectOnClick) {
                this.selectedPort = clicked;
                refreshHeaderDisconnectCache();
            }
            return clicked;
        }
        return null;
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (!this.draggingScrollbar || !this.scrollbarVisible || button != 0) {
            return false;
        }
        int trackW = this.bayW;
        int thumbW = computeThumbWidth(trackW);
        int scrollablePx = Math.max(1, trackW - thumbW);
        int dx = (int) Math.round(mouseX) - this.scrollDragStartMouseX;
        int newOffset = this.scrollDragStartOffset + Math.round((dx / (float) scrollablePx) * this.maxScroll);
        setScrollOffset(newOffset);
        return true;
    }

    public void mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) {
            this.draggingScrollbar = false;
        }
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!isMouseOver(mouseX, mouseY) || this.maxScroll <= 0) {
            return false;
        }
        int delta = 0;
        if (scrollX != 0.0) {
            delta += (int) Math.round(-scrollX * SCROLL_STEP_PX);
        }
        if (scrollY != 0.0) {
            delta += (int) Math.round(-scrollY * SCROLL_STEP_PX);
        }
        if (delta == 0) {
            return false;
        }
        int prev = this.scrollOffset;
        setScrollOffset(this.scrollOffset + delta);
        return this.scrollOffset != prev;
    }

    public static FaceplateKind inferFaceplateKind(int downlinkCount, int uplinkCount) {
        int total = downlinkCount + uplinkCount;
        if (total <= 1) {
            return FaceplateKind.SINGLE_PORT;
        }
        if (downlinkCount > 16 || total > 20) {
            return FaceplateKind.SWITCH;
        }
        if (downlinkCount <= 4 && uplinkCount <= 2) {
            return FaceplateKind.SERVER_NIC;
        }
        return FaceplateKind.ROUTER;
    }

    public static int resolveLedColor(PortState state, long negotiatedMbps, boolean poeExceeded) {
        if (poeExceeded) {
            return LED_ERROR;
        }
        if (state == null) {
            return LED_OFF;
        }
        return switch (state) {
            case LACP_SUSPENDED, L1_BROKEN, POE_EXCEEDED -> LED_ERROR;
            case STP_BLOCKING -> LED_STP_BLOCKING;
            case ADMIN_DOWN, UNPATCHED -> LED_OFF;
            case UNPOWERED -> LED_UNPOWERED;
            case UP -> {
                if (negotiatedMbps >= 100_000L) {
                    yield LED_SPEED_100G_PLUS;
                }
                if (negotiatedMbps >= 10_000L) {
                    yield LED_SPEED_10G_25G;
                }
                if (negotiatedMbps > 0L) {
                    yield LED_SPEED_1G;
                }
                yield LED_OFF;
            }
        };
    }

    /**
     * Formats negotiated link speed for pre-cached tooltip / summary strings only.
     * Never call from {@link #render}.
     */
    public static String formatSpeedBadge(long negotiatedMbps) {
        if (negotiatedMbps <= 0L) {
            return "NO LINK";
        }
        if (negotiatedMbps >= 1_000L && (negotiatedMbps % 1_000L) == 0L) {
            return (negotiatedMbps / 1_000L) + "G";
        }
        if (negotiatedMbps >= 1_000L) {
            long gbps = negotiatedMbps / 1_000L;
            long tenths = (negotiatedMbps % 1_000L) / 100L;
            return gbps + "." + tenths + "G";
        }
        return negotiatedMbps + "M";
    }

    public static String defaultPortLabel(int portIndex, boolean isUplink) {
        if (isUplink) {
            if (portIndex >= 1 && portIndex < STATIC_U_LABELS.length) {
                return STATIC_U_LABELS[portIndex];
            }
            return "U" + portIndex;
        }
        if (portIndex >= 1 && portIndex < STATIC_P_LABELS.length) {
            return STATIC_P_LABELS[portIndex];
        }
        return "P" + portIndex;
    }

    private void refreshHeaderDisconnectCache() {
        this.cachedSelectedPatchedEntry = null;
        this.cachedHeaderPeerLine = "";
        PortSlot sel = this.selectedPort;
        if (sel != null) {
            for (int i = 0; i < this.layoutEntries.length; i++) {
                PortEntry e = this.layoutEntries[i];
                if (e.deviceNodeId() == sel.deviceNodeId() && e.portIndex() == sel.portIndex()) {
                    if (e.isPatched()) {
                        this.cachedSelectedPatchedEntry = e;
                        this.cachedHeaderPeerLine = e.peerSummary().isEmpty()
                                ? "Peer: CONNECTED"
                                : ("Peer: " + e.peerSummary());
                    }
                    break;
                }
            }
        }
    }

    private void drawHeader(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        int hx = this.x + this.earW;
        int hy = this.y + 1;
        int hw = Math.max(0, this.width - this.earW * 2);
        this.disconnectBtnVisible = false;
        if (hw <= 4) {
            return;
        }
        g.fill(hx, hy, hx + hw, hy + this.headerH - 1, ELEVATED_BG);
        g.fill(hx, hy + this.headerH - 1, hx + hw, hy + this.headerH, BORDER);

        FaceplateModel m = this.model;
        String title = (m != null && !m.chassisLabel().isEmpty()) ? m.chassisLabel() : "PORT MATRIX";
        int titleX = hx + 5;
        int textY = hy + 2;
        int titleW = font.width(title);
        int rightLimit = hx + hw - 5;
        int freeW = rightLimit - (titleX + titleW + 8);

        g.enableScissor(hx, hy, hx + hw, hy + this.headerH - 1);
        try {
            g.text(font, title, titleX, textY, TEXT_PRIMARY, false);

            // When selected port is patched, show "Peer: <peer>" and clickable [DISCONNECT] button.
            if (this.cachedSelectedPatchedEntry != null && freeW > 20) {
                int btnW = font.width(DISCONNECT_BTN_LABEL) + 8;
                int btnX = rightLimit - btnW;
                int btnY = hy + 1;
                if (btnX > titleX + titleW + 6) {
                    this.disconnectBtnVisible = true;
                    this.disconnectBtnX = btnX;
                    this.disconnectBtnY = btnY;
                    this.disconnectBtnW = btnW;

                    boolean hoverBtn = mouseX >= btnX && mouseX < btnX + btnW
                            && mouseY >= btnY && mouseY < btnY + DISCONNECT_BTN_H;
                    g.fill(btnX, btnY, btnX + btnW, btnY + DISCONNECT_BTN_H,
                            hoverBtn ? DISCONNECT_BG_HOVER : DISCONNECT_BG);
                    g.outline(btnX, btnY, btnW, DISCONNECT_BTN_H, DISCONNECT_BORDER);
                    g.text(font, DISCONNECT_BTN_LABEL, btnX + 4, btnY + 1, TEXT_PRIMARY, false);

                    int peerRight = btnX - 6;
                    int peerAvail = peerRight - (titleX + titleW + 8);
                    if (peerAvail > 24 && !this.cachedHeaderPeerLine.isEmpty()) {
                        int peerW = font.width(this.cachedHeaderPeerLine);
                        if (peerW <= peerAvail) {
                            g.text(font, this.cachedHeaderPeerLine, peerRight - peerW, textY, TEXT_SECONDARY, false);
                        }
                    }
                    return;
                }
            }

            if (this.showLegend && freeW > 0) {
                int legendW = measureLegendWidth(font);
                if (freeW >= legendW) {
                    drawLegend(g, font, rightLimit, textY);
                    return;
                }
            }
            if (m != null && !m.specLine().isEmpty() && freeW > 20) {
                String spec = m.specLine();
                int specW = font.width(spec);
                if (specW <= freeW) {
                    g.text(font, spec, rightLimit - specW, textY, TEXT_SECONDARY, false);
                }
            }
        } finally {
            g.disableScissor();
        }
    }

    private static int measureLegendWidth(Font font) {
        int total = 0;
        for (int i = 0; i < LEGEND_LABELS.length; i++) {
            total += font.width(LEGEND_LABELS[i]) + 5;
            if (i > 0) {
                total += 6;
            }
        }
        return total;
    }

    private void drawLegend(GuiGraphicsExtractor g, Font font, int rightEdge, int textY) {
        int cursor = rightEdge;
        for (int i = LEGEND_LABELS.length - 1; i >= 0; i--) {
            String lbl = LEGEND_LABELS[i];
            int lw = font.width(lbl);
            cursor -= lw;
            g.text(font, lbl, cursor, textY, TEXT_MUTED, false);
            cursor -= 5;
            g.fill(cursor, textY + 2, cursor + 3, textY + 5, LEGEND_COLORS[i]);
            cursor -= 6;
        }
    }

    private void drawRackEar(GuiGraphicsExtractor g, int ex, int ey, int ew, int eh, boolean leftSide) {
        if (ew <= 1 || eh <= 4) {
            return;
        }
        g.fill(ex, ey, ex + ew, ey + eh, EAR_BG);
        int edgeX = leftSide ? (ex + ew - 1) : ex;
        g.fill(edgeX, ey, edgeX + 1, ey + eh, BORDER);

        // Two crisp mounting screw slots top & bottom.
        int sx = ex + Math.max(1, (ew - 3) / 2);
        int topSy = ey + 5;
        int botSy = ey + eh - 8;
        if (botSy > topSy + 6) {
            g.fill(sx, topSy, sx + 2, topSy + 3, EAR_SCREW_RING);
            g.fill(sx, topSy + 1, sx + 2, topSy + 2, APP_CANVAS);
            g.fill(sx, botSy, sx + 2, botSy + 3, EAR_SCREW_RING);
            g.fill(sx, botSy + 1, sx + 2, botSy + 2, APP_CANVAS);
        }
    }

    private void drawScrollbar(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int trackX = this.bayX;
        int trackY = this.bayY + this.bayH + 1;
        int trackW = this.bayW;
        if (trackW <= 8) {
            return;
        }
        g.fill(trackX, trackY, trackX + trackW, trackY + SCROLLBAR_TRACK_H, SCROLL_TRACK_BG);
        int thumbW = computeThumbWidth(trackW);
        int thumbX = computeThumbX(trackX, trackW, thumbW);
        boolean active = this.draggingScrollbar || isMouseOverScrollbar(mouseX, mouseY);
        g.fill(thumbX, trackY, thumbX + thumbW, trackY + SCROLLBAR_TRACK_H,
                active ? SCROLL_THUMB_ACTIVE : SCROLL_THUMB_BG);
    }

    private void drawPortSlot(
            GuiGraphicsExtractor g,
            PortEntry entry,
            int px,
            int py,
            int pw,
            int ph,
            boolean hero,
            boolean hovered,
            boolean selected,
            boolean patchSource
    ) {
        // Subtle backing wash and crisp outer selection / patch-source frames.
        if (patchSource) {
            g.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, PATCH_WASH);
            g.outline(px - 1, py - 1, pw + 2, ph + 2, LED_SPEED_100G_PLUS);
            // Bright cyan corner ticks distinguish pending patch source immediately.
            g.fill(px - 1, py - 1, px + 1, py, LED_SPEED_100G_PLUS);
            g.fill(px + pw - 1, py - 1, px + pw + 1, py, LED_SPEED_100G_PLUS);
            g.fill(px - 1, py + ph, px + 1, py + ph + 1, LED_SPEED_100G_PLUS);
            g.fill(px + pw - 1, py + ph, px + pw + 1, py + ph + 1, LED_SPEED_100G_PLUS);
        } else if (selected) {
            g.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, SELECTED_WASH);
            g.outline(px - 1, py - 1, pw + 2, ph + 2, BORDER_ACTIVE);
        } else if (hovered) {
            g.outline(px - 1, py - 1, pw + 2, ph + 2, JACK_FRAME_HOVER);
        }

        int ledColor = entry.ledColor();
        boolean isUp = (entry.state() == PortState.UP && entry.negotiatedMbps() > 0L);

        // Status LED bar centered above jack body.
        int ledW = hero ? (entry.jackType().isWideDualBay() ? 6 : 4) : (entry.jackType().isWideDualBay() ? 4 : 3);
        int ledX = px + (pw - ledW) / 2;
        g.fill(ledX, py, ledX + ledW, py + 2, ledColor);

        // Jack silhouette.
        int jx = px + 1;
        int jy = py + 3;
        int jw = pw - 2;
        int jh = ph - 3;
        int frameColor = hovered ? JACK_FRAME_HOVER
                : (entry.jackType().isFiberCage() ? JACK_FRAME_FIBER : JACK_FRAME_COPPER);

        switch (entry.jackType()) {
            case RJ45 -> drawRj45Jack(g, jx, jy, jw, jh, hovered ? JACK_FRAME_HOVER : JACK_FRAME_COPPER, isUp, hero);
            case SFP, SFP_PLUS -> drawSfpCage(g, jx, jy, jw, jh, hovered ? JACK_FRAME_HOVER : JACK_FRAME_FIBER, isUp, hero);
            case QSFP -> drawQsfpCage(g, jx, jy, jw, jh, hovered ? JACK_FRAME_HOVER : JACK_FRAME_FIBER, isUp, false, hero);
            case OSFP -> drawQsfpCage(g, jx, jy, jw, jh, hovered ? JACK_FRAME_HOVER : JACK_FRAME_FIBER, isUp, true, hero);
        }

        // Bottom-right PoE micro-dot (purple active, crimson exceeded).
        if (entry.poeExceeded()) {
            g.fill(px + pw - 2, py + ph - 2, px + pw, py + ph, LED_ERROR);
        } else if (entry.poeActive()) {
            g.fill(px + pw - 2, py + ph - 2, px + pw, py + ph, LED_POE_ACTIVE);
        }
    }

    private static void drawRj45Jack(
            GuiGraphicsExtractor g,
            int x,
            int y,
            int w,
            int h,
            int frameColor,
            boolean isUp,
            boolean hero
    ) {
        // Copper-tinted outer frame and single dark cavity.
        g.fill(x, y, x + w, y + h, frameColor);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, JACK_CAVITY);

        // Stepped top T-latch notch characteristic of an RJ45 copper jack.
        int notchW = hero ? 6 : 3;
        int notchH = hero ? 2 : 1;
        int notchX = x + (w - notchW) / 2;
        g.fill(notchX, y, notchX + notchW, y + notchH, JACK_CAVITY);
        if (hero) {
            g.fill(notchX + 1, y + notchH, notchX + notchW - 1, y + notchH + 1, JACK_CAVITY);
        } else if (w >= 7) {
            g.fill(notchX + 1, y + notchH, notchX + notchW - 1, y + notchH + 1, JACK_CAVITY);
        }

        // Vertical gold 8P8C contact pins along inner bottom edge.
        int pinColor = isUp ? JACK_PIN_ACTIVE : JACK_PIN_IDLE;
        int pinH = hero ? 3 : 2;
        int pinY = y + h - 1 - pinH;
        int pinCount = hero ? 6 : 3;
        int step = 2;
        int startX = x + (w - (pinCount * step - 1)) / 2;
        for (int i = 0; i < pinCount; i++) {
            int px = startX + i * step;
            if (px >= x + 1 && px < x + w - 1) {
                g.fill(px, pinY, px + 1, pinY + pinH, pinColor);
            }
        }
    }

    private static void drawSfpCage(
            GuiGraphicsExtractor g,
            int x,
            int y,
            int w,
            int h,
            int frameColor,
            boolean isUp,
            boolean hero
    ) {
        // Bright brushed steel/silver outer bezel (NO top T-notch!).
        g.fill(x, y, x + w, y + h, frameColor);
        if (hero) {
            g.fill(x + 1, y + 1, x + w - 1, y + h - 1, JACK_FRAME_FIBER_INNER);
        }

        // Two distinct side-by-side square LC Duplex optical ferrule bores separated by metal center bridge.
        int innerX = x + (hero ? 2 : 1);
        int innerRight = x + w - (hero ? 2 : 1);
        int boreTop = y + (hero ? 2 : 1);
        int boreBottom = y + h - (hero ? 3 : 2);
        int mid = x + (w / 2);
        int bridgeHalf = hero ? 1 : 0;
        int leftEnd = mid - bridgeHalf;
        int rightStart = mid + (hero ? 1 : 1);

        // Left TX bore & Right RX bore dark optical cavities.
        if (leftEnd > innerX && boreBottom > boreTop) {
            g.fill(innerX, boreTop, leftEnd, boreBottom, JACK_CAVITY);
        }
        if (innerRight > rightStart && boreBottom > boreTop) {
            g.fill(rightStart, boreTop, innerRight, boreBottom, JACK_CAVITY);
        }
        // Vertical metal center bridge between TX and RX bores.
        g.fill(leftEnd, boreTop, rightStart, boreBottom, frameColor);

        // Ceramic ferrule rims (slate when idle) and cyan TX / emerald RX laser cores when UP.
        int leftCoreColor = isUp ? JACK_LASER_TX : JACK_FERRULE_IDLE;
        int rightCoreColor = isUp ? JACK_LASER_RX : JACK_FERRULE_IDLE;
        int leftW = Math.max(0, leftEnd - innerX);
        int rightW = Math.max(0, innerRight - rightStart);
        int boreH = Math.max(0, boreBottom - boreTop);
        if (hero && leftW >= 4 && rightW >= 4 && boreH >= 4) {
            int lcx = innerX + (leftW - 2) / 2;
            int rcx = rightStart + (rightW - 2) / 2;
            int cy = boreTop + (boreH - 2) / 2;
            g.fill(lcx - 1, cy - 1, lcx + 3, cy + 3, JACK_FERRULE_IDLE);
            g.fill(lcx, cy, lcx + 2, cy + 2, leftCoreColor);
            g.fill(rcx - 1, cy - 1, rcx + 3, cy + 3, JACK_FERRULE_IDLE);
            g.fill(rcx, cy, rcx + 2, cy + 2, rightCoreColor);
        } else if (leftW >= 1 && rightW >= 1 && boreH >= 2) {
            int lcx = innerX + leftW / 2;
            int rcx = rightStart + rightW / 2;
            int cy = boreTop + boreH / 2;
            g.fill(lcx, cy, lcx + 1, cy + 1, leftCoreColor);
            g.fill(rcx, cy, rcx + 1, cy + 1, rightCoreColor);
        }

        // Silver horizontal bottom wire bail-clasp bar.
        int bailColor = isUp ? JACK_BAIL_ACTIVE : JACK_BAIL_IDLE;
        int bailInset = hero ? 2 : 1;
        g.fill(x + bailInset, y + h - 1, x + w - bailInset, y + h, bailColor);
    }

    private static void drawQsfpCage(
            GuiGraphicsExtractor g,
            int x,
            int y,
            int w,
            int h,
            int frameColor,
            boolean isUp,
            boolean osfp,
            boolean hero
    ) {
        // Wide heatsink cage outer bezel.
        g.fill(x, y, x + w, y + h, frameColor);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, JACK_HEATSINK_DARK);

        // Top heatsink micro-fins.
        for (int fx = x + 2; fx < x + w - 2; fx += 2) {
            g.fill(fx, y, fx + 1, y + 1, JACK_CAVITY);
        }

        // Wide horizontal MPO ribbon ferrule slot across the middle containing 4 glowing optical lane dots.
        int slotTop = y + (hero ? 4 : 2);
        int slotBottom = y + h - (hero ? 5 : 3);
        int slotLeft = x + 1;
        int slotRight = x + w - 1;
        if (slotBottom > slotTop) {
            g.fill(slotLeft, slotTop, slotRight, slotBottom, JACK_CAVITY);
        }

        int slotW = slotRight - slotLeft;
        int dotSize = hero ? 2 : 1;
        int dotY = slotTop + Math.max(0, (slotBottom - slotTop - dotSize) / 2);
        if (slotW >= 8 && slotBottom > slotTop) {
            int totalDotsW = 4 * dotSize;
            int gapSpace = Math.max(0, slotW - 2 - totalDotsW);
            int step = Math.max(dotSize + 1, (gapSpace + totalDotsW) / 4);
            int startX = slotLeft + 1 + Math.max(0, (slotW - 2 - (3 * step + dotSize)) / 2);
            for (int lane = 0; lane < 4; lane++) {
                int dx = startX + lane * step;
                if (dx + dotSize <= slotRight) {
                    int laneColor = !isUp
                            ? JACK_FERRULE_IDLE
                            : ((lane & 1) == 0 ? JACK_LASER_TX : JACK_LASER_RX);
                    g.fill(dx, dotY, dx + dotSize, dotY + dotSize, laneColor);
                }
            }
        }

        // Colored pull-tab at bottom edge (cyan for QSFP, rose-magenta for OSFP).
        int tabColor = osfp ? JACK_TAB_OSFP : JACK_TAB_QSFP;
        int tabW = hero ? Math.max(8, w - 8) : Math.max(5, w - 4);
        int tabX = x + (w - tabW) / 2;
        int tabH = hero ? 2 : 1;
        g.fill(tabX, y + h - tabH, tabX + tabW, y + h, tabColor);
    }

    private void recomputeViewportMetrics() {
        this.earW = (this.showRackEars && this.width >= EAR_MIN_WIDGET_WIDTH) ? EAR_WIDTH : 0;
        this.headerH = (this.showHeader && this.height >= HEADER_MIN_WIDGET_HEIGHT) ? HEADER_HEIGHT : 0;

        this.bayX = this.x + this.earW + BAY_PAD_X;
        this.bayY = this.y + 1 + this.headerH + BAY_PAD_Y;
        this.bayW = Math.max(0, this.width - this.earW * 2 - BAY_PAD_X * 2);

        int rawBayH = Math.max(0, this.height - 2 - this.headerH - BAY_PAD_Y * 2);
        this.scrollbarVisible = (this.totalContentWidth > this.bayW && this.bayW > 8 && rawBayH > SCROLLBAR_STRIP_H + 12);
        this.bayH = this.scrollbarVisible ? Math.max(0, rawBayH - SCROLLBAR_STRIP_H) : rawBayH;

        this.maxScroll = Math.max(0, this.totalContentWidth - this.bayW);
        this.scrollOffset = clamp(this.scrollOffset, 0, this.maxScroll);

        this.contentOriginOffsetX = this.totalContentWidth < this.bayW
                ? (this.bayW - this.totalContentWidth) / 2
                : 0;
        this.contentOriginOffsetY = this.totalContentHeight < this.bayH
                ? (this.bayH - this.totalContentHeight) / 2
                : 0;
    }

    private void recomputeLayout() {
        FaceplateModel m = this.model;
        if (m == null || m.totalPorts() == 0) {
            this.layoutEntries = new PortEntry[0];
            this.slotRelX = EMPTY_INT_ARRAY;
            this.slotRelY = EMPTY_INT_ARRAY;
            this.slotW = EMPTY_INT_ARRAY;
            this.slotH = EMPTY_INT_ARRAY;
            this.slotHero = new boolean[0];
            this.labelRelY = EMPTY_INT_ARRAY;
            this.drawSlotLabel = new boolean[0];
            this.rulerRelX = EMPTY_INT_ARRAY;
            this.rulerRelY = EMPTY_INT_ARRAY;
            this.rulerText = EMPTY_STRING_ARRAY;
            this.bankLineRelX = EMPTY_INT_ARRAY;
            this.hasUplinkDivider = false;
            this.uplinkHeaderText = null;
            this.twoRowMode = false;
            this.totalContentWidth = 0;
            this.totalContentHeight = 0;
            recomputeViewportMetrics();
            return;
        }

        this.earW = (this.showRackEars && this.width >= EAR_MIN_WIDGET_WIDTH) ? EAR_WIDTH : 0;
        this.headerH = (this.showHeader && this.height >= HEADER_MIN_WIDGET_HEIGHT) ? HEADER_HEIGHT : 0;

        List<PortEntry> down = m.downlinks();
        List<PortEntry> up = m.uplinks();
        int total = down.size() + up.size();
        this.layoutEntries = new PortEntry[total];
        this.slotRelX = new int[total];
        this.slotRelY = new int[total];
        this.slotW = new int[total];
        this.slotH = new int[total];
        this.slotHero = new boolean[total];
        this.labelRelY = new int[total];
        this.drawSlotLabel = new boolean[total];

        FaceplateKind kind = m.kind();
        boolean isHero = (kind == FaceplateKind.SINGLE_PORT && total == 1);
        this.twoRowMode = (kind == FaceplateKind.SWITCH && down.size() > 12);

        List<Integer> bankLines = new ArrayList<>();
        List<Integer> rX = new ArrayList<>();
        List<Integer> rY = new ArrayList<>();
        List<String> rTxt = new ArrayList<>();

        int cursorX = 0;
        int idx = 0;
        this.hasUplinkDivider = false;
        this.uplinkHeaderText = null;

        int availBayH = Math.max(0, this.height - 2 - this.headerH - BAY_PAD_Y * 2 - SCROLLBAR_STRIP_H);
        boolean showRuler = this.twoRowMode && (this.height >= 58 || availBayH >= 32);
        boolean showSingleRowLabels = !this.twoRowMode && (this.height >= 44 || availBayH >= 20);
        int topRulerPad = showRuler ? 9 : 0;

        if (this.twoRowMode) {
            int row0H = 11;
            int row1H = 11;
            for (int i = 0; i < down.size(); i++) {
                int h = slotHeightFor(down.get(i).jackType(), false);
                if ((i & 1) == 0) {
                    row0H = Math.max(row0H, h);
                } else {
                    row1H = Math.max(row1H, h);
                }
            }
            int row0Y = topRulerPad;
            int row1Y = row0Y + row0H + ROW_GAP_2ROW;
            int cols = (down.size() + 1) / 2;

            for (int c = 0; c < cols; c++) {
                if (c > 0) {
                    cursorX += 2;
                    if (c % 4 == 0) {
                        cursorX += GROUP_GAP_SWITCH;
                    }
                    if (c % 12 == 0) {
                        bankLines.add(cursorX + 1);
                        cursorX += BANK24_EXTRA_GAP;
                    }
                }
                int topIdx = c * 2;
                int botIdx = topIdx + 1;
                int colW = slotWidthFor(down.get(topIdx).jackType(), false);
                if (botIdx < down.size()) {
                    colW = Math.max(colW, slotWidthFor(down.get(botIdx).jackType(), false));
                }

                // Bank ruler label every 4 columns (ports 1, 9, 17, 25, ...).
                if (showRuler && c % 4 == 0) {
                    int portNum = topIdx + 1;
                    rX.add(cursorX + 1);
                    rY.add(0);
                    rTxt.add(numberString(portNum));
                }

                PortEntry top = down.get(topIdx);
                int tw = slotWidthFor(top.jackType(), false);
                int th = slotHeightFor(top.jackType(), false);
                this.layoutEntries[idx] = top;
                this.slotRelX[idx] = cursorX + (colW - tw) / 2;
                this.slotRelY[idx] = row0Y + (row0H - th);
                this.slotW[idx] = tw;
                this.slotH[idx] = th;
                this.slotHero[idx] = false;
                this.drawSlotLabel[idx] = false;
                idx++;

                if (botIdx < down.size()) {
                    PortEntry bot = down.get(botIdx);
                    int bw = slotWidthFor(bot.jackType(), false);
                    int bh = slotHeightFor(bot.jackType(), false);
                    this.layoutEntries[idx] = bot;
                    this.slotRelX[idx] = cursorX + (colW - bw) / 2;
                    this.slotRelY[idx] = row1Y;
                    this.slotW[idx] = bw;
                    this.slotH[idx] = bh;
                    this.slotHero[idx] = false;
                    this.drawSlotLabel[idx] = false;
                    idx++;
                }

                cursorX += colW;
            }

            int blockBottomY = row1Y + row1H;
            this.bankLineTopRelY = row0Y;
            this.bankLineBottomRelY = blockBottomY;

            if (!up.isEmpty()) {
                this.hasUplinkDivider = true;
                cursorX += DIVIDER_PAD_X;
                this.dividerRelX = cursorX;
                this.dividerTopRelY = Math.max(0, row0Y - (showRuler ? 6 : 0));
                this.dividerBottomRelY = blockBottomY;
                cursorX += 1 + DIVIDER_PAD_X;

                int uplinkStartX = cursorX;
                int upCols = up.size() == 1 ? 1 : (up.size() + 1) / 2;
                int upBlockH = row1Y + row1H - row0Y;

                for (int c = 0; c < upCols; c++) {
                    if (c > 0) {
                        cursorX += 3;
                    }
                    int topUp = up.size() == 1 ? 0 : c * 2;
                    int botUp = up.size() == 1 ? -1 : topUp + 1;

                    PortEntry first = up.get(topUp);
                    int colW = slotWidthFor(first.jackType(), false);
                    if (botUp >= 0 && botUp < up.size()) {
                        colW = Math.max(colW, slotWidthFor(up.get(botUp).jackType(), false));
                    }

                    if (up.size() == 1) {
                        int fw = slotWidthFor(first.jackType(), false);
                        int fh = slotHeightFor(first.jackType(), false);
                        this.layoutEntries[idx] = first;
                        this.slotRelX[idx] = cursorX + (colW - fw) / 2;
                        this.slotRelY[idx] = row0Y + (upBlockH - fh) / 2;
                        this.slotW[idx] = fw;
                        this.slotH[idx] = fh;
                        this.slotHero[idx] = false;
                        this.drawSlotLabel[idx] = false;
                        idx++;
                    } else {
                        int fw = slotWidthFor(first.jackType(), false);
                        int fh = slotHeightFor(first.jackType(), false);
                        this.layoutEntries[idx] = first;
                        this.slotRelX[idx] = cursorX + (colW - fw) / 2;
                        this.slotRelY[idx] = row0Y + (row0H - fh);
                        this.slotW[idx] = fw;
                        this.slotH[idx] = fh;
                        this.slotHero[idx] = false;
                        this.drawSlotLabel[idx] = false;
                        idx++;

                        if (botUp < up.size()) {
                            PortEntry second = up.get(botUp);
                            int sw = slotWidthFor(second.jackType(), false);
                            int sh = slotHeightFor(second.jackType(), false);
                            this.layoutEntries[idx] = second;
                            this.slotRelX[idx] = cursorX + (colW - sw) / 2;
                            this.slotRelY[idx] = row1Y;
                            this.slotW[idx] = sw;
                            this.slotH[idx] = sh;
                            this.slotHero[idx] = false;
                            this.drawSlotLabel[idx] = false;
                            idx++;
                        }
                    }
                    cursorX += colW;
                }

                if (showRuler) {
                    int upW = cursorX - uplinkStartX;
                    PortEntry firstUp = up.get(0);
                    String jackLabel = firstUp.jackType().displayName();
                    if (upW >= 32 && firstUp.negotiatedMbps() > 0L) {
                        this.uplinkHeaderText = formatSpeedBadge(firstUp.negotiatedMbps()) + " " + jackLabel;
                    } else if (upW >= 18) {
                        this.uplinkHeaderText = jackLabel;
                    } else {
                        this.uplinkHeaderText = upW >= 34 ? UPLINK_FULL : UPLINK_SHORT;
                    }
                    this.uplinkHeaderColor = firstUp.negotiatedMbps() >= 100_000L
                            ? LED_SPEED_100G_PLUS
                            : (firstUp.negotiatedMbps() >= 10_000L ? LED_SPEED_10G_25G : TEXT_SECONDARY);
                    this.uplinkHeaderRelX = uplinkStartX;
                    this.uplinkHeaderRelY = 0;
                }
            }

            this.totalContentWidth = cursorX;
            this.totalContentHeight = blockBottomY;
        } else {
            // Single-row mode (1-port AP/Terminal, Server NIC 1..4, Core L3 Router 4..16 + uplinks).
            int maxSlotH = 0;
            for (int i = 0; i < down.size(); i++) {
                maxSlotH = Math.max(maxSlotH, slotHeightFor(down.get(i).jackType(), isHero));
            }
            for (int i = 0; i < up.size(); i++) {
                maxSlotH = Math.max(maxSlotH, slotHeightFor(up.get(i).jackType(), isHero));
            }

            int colGap = switch (kind) {
                case SERVER_NIC -> 10;
                case ROUTER -> 5;
                default -> 4;
            };
            int labelRowY = maxSlotH + 3;
            int labelStrideCheck = 0;

            for (int i = 0; i < down.size(); i++) {
                if (i > 0) {
                    cursorX += colGap;
                    if (kind == FaceplateKind.ROUTER && i % 4 == 0) {
                        cursorX += GROUP_GAP_ROUTER;
                    }
                }
                PortEntry p = down.get(i);
                int pw = slotWidthFor(p.jackType(), isHero);
                int ph = slotHeightFor(p.jackType(), isHero);
                this.layoutEntries[idx] = p;
                this.slotRelX[idx] = cursorX;
                this.slotRelY[idx] = maxSlotH - ph;
                this.slotW[idx] = pw;
                this.slotH[idx] = ph;
                this.slotHero[idx] = isHero;

                boolean allowLabel = showSingleRowLabels
                        && (isHero || kind == FaceplateKind.SERVER_NIC || (pw + colGap) >= 16 || (i & 1) == 0);
                if (allowLabel && labelStrideCheck <= cursorX) {
                    this.drawSlotLabel[idx] = true;
                    this.labelRelY[idx] = labelRowY;
                    labelStrideCheck = cursorX + Math.max(pw, p.shortLabel().length() * 5);
                } else {
                    this.drawSlotLabel[idx] = false;
                }
                cursorX += pw;
                idx++;
            }

            if (!up.isEmpty()) {
                if (!down.isEmpty()) {
                    this.hasUplinkDivider = true;
                    cursorX += DIVIDER_PAD_X;
                    this.dividerRelX = cursorX;
                    this.dividerTopRelY = 0;
                    this.dividerBottomRelY = maxSlotH + (showSingleRowLabels ? 9 : 0);
                    cursorX += 1 + DIVIDER_PAD_X;
                }
                int upGap = Math.max(colGap, 4);
                for (int i = 0; i < up.size(); i++) {
                    if (i > 0) {
                        cursorX += upGap;
                    }
                    PortEntry p = up.get(i);
                    int pw = slotWidthFor(p.jackType(), isHero);
                    int ph = slotHeightFor(p.jackType(), isHero);
                    this.layoutEntries[idx] = p;
                    this.slotRelX[idx] = cursorX;
                    this.slotRelY[idx] = maxSlotH - ph;
                    this.slotW[idx] = pw;
                    this.slotH[idx] = ph;
                    this.slotHero[idx] = isHero;
                    this.drawSlotLabel[idx] = showSingleRowLabels;
                    this.labelRelY[idx] = labelRowY;
                    cursorX += pw;
                    idx++;
                }
            }

            this.totalContentWidth = cursorX;
            this.totalContentHeight = maxSlotH + (showSingleRowLabels ? 10 : 0);
        }

        this.bankLineRelX = toIntArray(bankLines);
        this.rulerRelX = toIntArray(rX);
        this.rulerRelY = toIntArray(rY);
        this.rulerText = rTxt.isEmpty() ? EMPTY_STRING_ARRAY : rTxt.toArray(new String[0]);

        recomputeViewportMetrics();
    }

    private int hitTestIndex(double mouseX, double mouseY) {
        if (this.layoutEntries.length == 0) {
            return -1;
        }
        if (mouseX < this.bayX || mouseX >= this.bayX + this.bayW
                || mouseY < this.bayY || mouseY >= this.bayY + this.bayH) {
            return -1;
        }
        int originX = this.bayX + this.contentOriginOffsetX - this.scrollOffset;
        int originY = this.bayY + this.contentOriginOffsetY;
        double localX = mouseX - originX;
        double localY = mouseY - originY;
        for (int i = 0; i < this.layoutEntries.length; i++) {
            int sx = this.slotRelX[i];
            int sy = this.slotRelY[i];
            if (localX >= sx - 1 && localX < sx + this.slotW[i] + 1
                    && localY >= sy - 1 && localY < sy + this.slotH[i] + 1) {
                return i;
            }
        }
        return -1;
    }

    private boolean isMouseOverScrollbar(double mouseX, double mouseY) {
        int trackY = this.bayY + this.bayH;
        return mouseX >= this.bayX && mouseX < this.bayX + this.bayW
                && mouseY >= trackY && mouseY < trackY + SCROLLBAR_STRIP_H;
    }

    private int computeThumbWidth(int trackW) {
        if (this.totalContentWidth <= 0) {
            return trackW;
        }
        return clamp((trackW * this.bayW) / this.totalContentWidth, 16, trackW);
    }

    private int computeThumbX(int trackX, int trackW, int thumbW) {
        if (this.maxScroll <= 0) {
            return trackX;
        }
        int scrollablePx = Math.max(0, trackW - thumbW);
        return trackX + Math.round((this.scrollOffset / (float) this.maxScroll) * scrollablePx);
    }

    private static boolean matchesSlot(PortEntry entry, @Nullable PortSlot slot) {
        return slot != null
                && entry.deviceNodeId() == slot.deviceNodeId()
                && entry.portIndex() == slot.portIndex();
    }

    private static int slotWidthFor(JackType type, boolean hero) {
        if (hero) {
            return switch (type) {
                case QSFP, OSFP -> 26;
                case SFP, SFP_PLUS -> 20;
                case RJ45 -> 16;
            };
        }
        return switch (type) {
            case QSFP, OSFP -> 16;
            case SFP, SFP_PLUS -> 12;
            case RJ45 -> 9;
        };
    }

    private static int slotHeightFor(JackType type, boolean hero) {
        if (hero) {
            return 18;
        }
        return type.isWideDualBay() ? 12 : 11;
    }

    private static String buildSummaryLine(
            int portIndex,
            String shortLabel,
            boolean isUplink,
            PortState state,
            long negotiatedMbps,
            boolean poeActive,
            boolean poeExceeded,
            int vlanId,
            int poeWatts,
            String peerSummary
    ) {
        StringBuilder sb = new StringBuilder(64);
        if (isUplink) {
            sb.append("Uplink ").append(shortLabel);
        } else {
            sb.append("Port ").append(portIndex);
        }
        sb.append(" | ");
        if (state == PortState.UP && negotiatedMbps > 0L) {
            sb.append(formatSpeedBadge(negotiatedMbps)).append(" UP");
        } else {
            sb.append(state.displayName());
        }
        if (vlanId > 0) {
            sb.append(" | VLAN ").append(vlanId);
        }
        if (poeExceeded) {
            sb.append(" | PoE OVER");
            if (poeWatts > 0) {
                sb.append(' ').append(poeWatts).append('W');
            }
        } else if (poeActive || poeWatts > 0) {
            sb.append(" | PoE ").append(poeWatts).append('W');
        }
        if (!peerSummary.isEmpty()) {
            sb.append(" | -> ").append(peerSummary);
        }
        return sb.toString();
    }

    private static String buildDetailLine(
            JackType jackType,
            long negotiatedMbps,
            PortState state,
            boolean poeActive,
            boolean poeExceeded,
            int poeWatts
    ) {
        StringBuilder sb = new StringBuilder(48);
        sb.append(jackType.displayName());
        sb.append(" | ").append(state.displayName());
        if (negotiatedMbps > 0L) {
            sb.append(" | ").append(negotiatedMbps).append(" Mbps");
        }
        if (poeExceeded) {
            sb.append(" | PoE Exceeded");
        } else if (poeActive && poeWatts > 0) {
            sb.append(" | PoE Delivery ").append(poeWatts).append('W');
        }
        return sb.toString();
    }

    private static String numberString(int n) {
        if (n >= 0 && n < STATIC_NUMS.length) {
            return STATIC_NUMS[n];
        }
        return Integer.toString(n);
    }

    private static String[] buildNumberTable(int max) {
        String[] table = new String[max + 1];
        for (int i = 0; i <= max; i++) {
            table[i] = Integer.toString(i);
        }
        return table;
    }

    private static String[] buildPrefixedTable(String prefix, int max) {
        String[] table = new String[max + 1];
        table[0] = prefix + "0";
        for (int i = 1; i <= max; i++) {
            table[i] = prefix + i;
        }
        return table;
    }

    private static int[] toIntArray(List<Integer> list) {
        if (list.isEmpty()) {
            return EMPTY_INT_ARRAY;
        }
        int[] out = new int[list.size()];
        for (int i = 0; i < list.size(); i++) {
            out[i] = list.get(i);
        }
        return out;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
