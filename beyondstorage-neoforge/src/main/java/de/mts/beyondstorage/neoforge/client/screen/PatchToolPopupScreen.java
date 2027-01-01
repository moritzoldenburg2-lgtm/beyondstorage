package de.mts.beyondstorage.neoforge.client.screen;

import de.mts.beyondstorage.neoforge.client.ui.desktop.BeyondDesktopTokens;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Enterprise Dark Navy modal screen opened when right-clicking a network device or rack module
 * with the {@code network_patch_tool}.
 *
 * <p>Uses pure {@link BeyondDesktopTokens} vector rendering (zero vanilla stone/container
 * textures, zero emojis, zero per-frame {@code String.format} or {@code Component.literal}).
 * Dispatches user actions through a static pluggable {@link Consumer} callback so networking
 * payloads can be wired cleanly without coupling this screen to payload classes.
 */
public final class PatchToolPopupScreen extends Screen {
    private static final int MAX_MODAL_W = 396;
    private static final int MAX_MODAL_H = 236;
    private static final int MIN_MODAL_W = 260;
    private static final int MIN_MODAL_H = 160;
    private static final int HEADER_H = 28;
    private static final int BANNER_H = 20;
    private static final int COL_HEADER_H = 15;
    private static final int FOOTER_H = 26;
    private static final int ROW_H = 22;
    private static final int SCROLLBAR_W = 5;
    private static final int PAD_X = 8;

    // Static pre-allocated labels (zero render-time allocations).
    private static final String TITLE_PREFIX = "PATCH TOOL";
    private static final String EMPTY_PORTS = "No patchable ports reported";
    private static final String NO_PENDING_SOURCE = "NO PENDING SOURCE  -  Select a port below to start patching";
    private static final String HDR_PORT = "PORT";
    private static final String HDR_LINK = "SPEED / MEDIA";
    private static final String HDR_STATE = "STATUS";
    private static final String HDR_PEER = "PEER";
    private static final String HDR_ACTION = "ACTION";
    private static final String BTN_PATCH = "PATCH TO PORT";
    private static final String BTN_SRC = "SELECT AS SOURCE";
    private static final String BTN_SRC_ACTIVE = "ACTIVE SOURCE";
    private static final String BTN_UNPATCH = "UNPATCH";
    private static final String BTN_CLEAR = "CLEAR";
    private static final String BTN_CLOSE = "CLOSE";
    private static final String BADGE_POE = "PoE";
    private static final String BADGE_POE_ERR = "PoE ERR";

    public enum ActionType {
        SELECT_SOURCE,
        PATCH_TO_PORT,
        UNPATCH_PORT,
        CLEAR_SOURCE,
        CLOSE
    }

    public record PopupAction(
            ActionType type,
            long devicePosLong,
            int rackSlotBaseU,
            long deviceNodeId,
            int portIndex,
            long pendingSrcPosLong,
            int pendingSrcRackBaseU,
            long pendingSrcNodeId,
            int pendingSrcPortIndex
    ) {
    }

    public record PortRow(
            int portIndex,
            String shortLabel,
            String jackLabel,
            String mediaLabel,
            String speedLabel,
            boolean poeCapable,
            boolean poeActive,
            boolean poeExceeded,
            String statusLabel,
            int statusColor,
            int speedColor,
            boolean patched,
            String peerLabel,
            int vlanId
    ) {
        public PortRow {
            shortLabel = shortLabel == null ? "" : shortLabel;
            jackLabel = jackLabel == null ? "" : jackLabel;
            mediaLabel = mediaLabel == null ? "" : mediaLabel;
            speedLabel = speedLabel == null ? "--" : speedLabel;
            statusLabel = statusLabel == null ? "UNPATCHED" : statusLabel;
            statusColor = statusColor == 0 ? BeyondDesktopTokens.TEXT_MUTED : statusColor;
            speedColor = speedColor == 0 ? BeyondDesktopTokens.TEXT_SECONDARY : speedColor;
            peerLabel = peerLabel == null ? "" : peerLabel;
        }
    }

    public record PendingSource(
            long devicePosLong,
            int rackSlotBaseU,
            long deviceNodeId,
            int portIndex,
            String deviceHostname,
            String portLabel,
            String speedLabel
    ) {
        public PendingSource {
            deviceHostname = deviceHostname == null ? "" : deviceHostname;
            portLabel = portLabel == null ? "" : portLabel;
            speedLabel = speedLabel == null ? "" : speedLabel;
        }
    }

    public record PopupData(
            long devicePosLong,
            int rackSlotBaseU,
            long deviceNodeId,
            String hostname,
            String modelLabel,
            String roleBadge,
            int roleColor,
            @Nullable PendingSource pendingSource,
            List<PortRow> ports
    ) {
        public PopupData {
            hostname = hostname == null ? "UNKNOWN" : hostname;
            modelLabel = modelLabel == null ? "" : modelLabel;
            roleBadge = roleBadge == null ? "NODE" : roleBadge;
            roleColor = roleColor == 0 ? BeyondDesktopTokens.STATUS_L3 : roleColor;
            ports = ports == null ? List.of() : List.copyOf(ports);
        }
    }

    private static final int ICON_RJ45 = 0;
    private static final int ICON_SFP = 1;
    private static final int ICON_QSFP = 2;
    private static final int ICON_OSFP = 3;

    private static final int ICON_FRAME_COPPER = 0xFF6B533B;
    private static final int ICON_FRAME_SILVER = 0xFF7D92A8;
    private static final int ICON_CAVITY = 0xFF090D12;
    private static final int ICON_PIN_ACTIVE = 0xFFD4A74A;
    private static final int ICON_PIN_IDLE = 0xFF5A4930;
    private static final int ICON_FERRULE_IDLE = 0xFF64748B;
    private static final int ICON_LASER_TX = 0xFF22D3EE;
    private static final int ICON_LASER_RX = 0xFF22C55E;
    private static final int ICON_BAIL_ACTIVE = 0xFFCBD5E1;
    private static final int ICON_BAIL_IDLE = 0xFF94A3B8;
    private static final int ICON_HEATSINK = 0xFF334155;
    private static final int ICON_TAB_QSFP = 0xFF06B6D4;
    private static final int ICON_TAB_OSFP = 0xFFE11D48;

    private static final class CachedRow {
        final PortRow row;
        final String portTitle;
        final String peerText;
        final String vlanBadge;
        final boolean isPendingSource;
        final boolean hasOtherPendingSource;
        final String primaryBtnLabel;
        final int primaryBtnColor;
        final String poeBadge;
        final int poeColor;
        final int iconKind;
        final boolean isUp;

        CachedRow(PortRow row, @Nullable PendingSource pending, long thisPos, int thisBaseU, long thisNodeId) {
            this.row = row;
            this.portTitle = row.jackLabel().isEmpty()
                    ? row.shortLabel()
                    : (row.shortLabel() + " " + row.jackLabel());
            this.peerText = row.peerLabel().isEmpty()
                    ? (row.patched() ? "CONNECTED" : "UNPATCHED")
                    : row.peerLabel();
            this.vlanBadge = row.vlanId() > 0 ? ("V" + row.vlanId()) : "";

            boolean matchesPending = pending != null
                    && pending.deviceNodeId() == thisNodeId
                    && pending.devicePosLong() == thisPos
                    && pending.rackSlotBaseU() == thisBaseU
                    && pending.portIndex() == row.portIndex();
            this.isPendingSource = matchesPending;
            this.hasOtherPendingSource = (pending != null && !matchesPending);

            if (this.hasOtherPendingSource) {
                this.primaryBtnLabel = BTN_PATCH;
                this.primaryBtnColor = BeyondDesktopTokens.STATUS_HIGH_SPEED;
            } else if (this.isPendingSource) {
                this.primaryBtnLabel = BTN_SRC_ACTIVE;
                this.primaryBtnColor = BeyondDesktopTokens.STATUS_ONLINE;
            } else {
                this.primaryBtnLabel = BTN_SRC;
                this.primaryBtnColor = BeyondDesktopTokens.BORDER_ACTIVE;
            }

            if (row.poeExceeded()) {
                this.poeBadge = BADGE_POE_ERR;
                this.poeColor = BeyondDesktopTokens.STATUS_ERROR;
            } else if (row.poeActive()) {
                this.poeBadge = BADGE_POE;
                this.poeColor = BeyondDesktopTokens.STATUS_POE;
            } else {
                this.poeBadge = "";
                this.poeColor = 0;
            }
            this.iconKind = classifyIconKind(row.mediaLabel(), row.speedLabel());
            this.isUp = row.patched() && "UP".equals(row.statusLabel());
        }

        private static int classifyIconKind(String mediaLabel, String speedLabel) {
            String m = mediaLabel == null ? "" : mediaLabel.toUpperCase(java.util.Locale.ROOT);
            String s = speedLabel == null ? "" : speedLabel.toUpperCase(java.util.Locale.ROOT);
            if (m.contains("OSFP") || s.contains("800G")) {
                return ICON_OSFP;
            }
            if (m.contains("QSFP") || m.contains("MPO") || s.contains("400G") || s.contains("200G") || s.contains("100G") || s.contains("40G")) {
                return ICON_QSFP;
            }
            if (m.contains("SFP") || m.contains("OM4") || m.contains("OS2")
                    || m.contains("DAC") || m.contains("FIBER") || m.contains("OPT")) {
                return ICON_SFP;
            }
            return ICON_RJ45;
        }
    }

    private static @Nullable Consumer<PopupAction> actionHandler;

    public static void setActionHandler(@Nullable Consumer<PopupAction> handler) {
        actionHandler = handler;
    }

    public static @Nullable Consumer<PopupAction> getActionHandler() {
        return actionHandler;
    }

    private PopupData data;
    private final List<CachedRow> cachedRows = new ArrayList<>();
    private String cachedPendingBanner = NO_PENDING_SOURCE;
    private String cachedPortCountBadge = "0P";
    private String cachedHeaderSubtitle = "";

    private int modalX;
    private int modalY;
    private int modalW;
    private int modalH;
    private int listX;
    private int listY;
    private int listW;
    private int listH;

    private int scrollOffset;
    private int selectedIndex = -1;
    private boolean draggingScrollbar;
    private int dragStartY;
    private int dragStartScroll;

    // Precomputed footer button bounds
    private int btnCloseX;
    private int btnCloseY;
    private int btnCloseW;
    private int btnCloseH = 15;
    private int btnClearX;
    private int btnClearY;
    private int btnClearW;
    private int btnClearH = 15;
    private int btnFootPrimaryX;
    private int btnFootPrimaryY;
    private int btnFootPrimaryW;
    private int btnFootPrimaryH = 15;
    private int btnFootUnpatchX;
    private int btnFootUnpatchY;
    private int btnFootUnpatchW;
    private int btnFootUnpatchH = 15;
    private int headerCloseX;
    private int headerCloseY;
    private static final int HEADER_CLOSE_SIZE = 12;

    public PatchToolPopupScreen(PopupData data) {
        super(Component.literal(TITLE_PREFIX));
        this.data = data;
        rebuildCache();
    }

    public PopupData getData() {
        return this.data;
    }

    public void updateData(PopupData newData) {
        if (newData == null) {
            return;
        }
        this.data = newData;
        rebuildCache();
        clampScroll();
        if (this.selectedIndex >= this.cachedRows.size()) {
            this.selectedIndex = this.cachedRows.isEmpty() ? -1 : 0;
        }
    }

    private void rebuildCache() {
        this.cachedRows.clear();
        PendingSource pending = this.data.pendingSource();
        List<PortRow> ports = this.data.ports();
        for (int i = 0; i < ports.size(); i++) {
            this.cachedRows.add(new CachedRow(
                    ports.get(i),
                    pending,
                    this.data.devicePosLong(),
                    this.data.rackSlotBaseU(),
                    this.data.deviceNodeId()
            ));
        }
        if (this.selectedIndex < 0 && !this.cachedRows.isEmpty()) {
            this.selectedIndex = 0;
        }

        if (pending == null) {
            this.cachedPendingBanner = NO_PENDING_SOURCE;
        } else {
            String host = pending.deviceHostname().isEmpty() ? ("#" + pending.deviceNodeId()) : pending.deviceHostname();
            String port = pending.portLabel().isEmpty() ? ("P" + (pending.portIndex() + 1)) : pending.portLabel();
            String spd = pending.speedLabel().isEmpty() ? "" : (" [" + pending.speedLabel() + "]");
            this.cachedPendingBanner = "PENDING SOURCE: " + host + " : " + port + spd;
        }

        this.cachedPortCountBadge = ports.size() + " PORTS";
        this.cachedHeaderSubtitle = this.data.modelLabel().isEmpty()
                ? TITLE_PREFIX
                : (TITLE_PREFIX + "  |  " + this.data.modelLabel());
    }

    @Override
    protected void init() {
        super.init();
        recomputeLayout();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void recomputeLayout() {
        int availW = Math.max(MIN_MODAL_W, Math.min(MAX_MODAL_W, this.width - 20));
        int availH = Math.max(MIN_MODAL_H, Math.min(MAX_MODAL_H, this.height - 20));
        this.modalW = Math.min(this.width - 8, availW);
        this.modalH = Math.min(this.height - 8, availH);
        if (this.modalW < 120) {
            this.modalW = Math.max(0, this.width);
        }
        if (this.modalH < 100) {
            this.modalH = Math.max(0, this.height);
        }
        this.modalX = (this.width - this.modalW) / 2;
        this.modalY = (this.height - this.modalH) / 2;

        this.headerCloseX = this.modalX + this.modalW - HEADER_CLOSE_SIZE - 7;
        this.headerCloseY = this.modalY + (HEADER_H - HEADER_CLOSE_SIZE) / 2;

        this.listX = this.modalX + PAD_X;
        this.listY = this.modalY + HEADER_H + BANNER_H + COL_HEADER_H + 2;
        this.listW = Math.max(0, this.modalW - (PAD_X * 2));
        this.listH = Math.max(0, this.modalY + this.modalH - FOOTER_H - this.listY - 4);

        int fy = this.modalY + this.modalH - FOOTER_H + (FOOTER_H - this.btnCloseH) / 2;
        this.btnCloseW = 46;
        this.btnCloseX = this.modalX + this.modalW - PAD_X - this.btnCloseW;
        this.btnCloseY = fy;

        this.btnClearW = 46;
        this.btnClearX = this.btnCloseX - 4 - this.btnClearW;
        this.btnClearY = fy;

        this.btnFootPrimaryW = 88;
        this.btnFootPrimaryX = this.modalX + PAD_X;
        this.btnFootPrimaryY = fy;

        this.btnFootUnpatchW = 54;
        this.btnFootUnpatchX = this.btnFootPrimaryX + this.btnFootPrimaryW + 4;
        this.btnFootUnpatchY = fy;

        clampScroll();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        // Pure dark translucent scrim - zero vanilla dirt/blur/container textures.
        g.fill(0, 0, this.width, this.height, BeyondDesktopTokens.BACKDROP_DIM);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int mx = this.modalX;
        int my = this.modalY;
        int mw = this.modalW;
        int mh = this.modalH;

        // Outer drop shadow + chamfered Enterprise Dark Navy frame
        g.fill(mx + 2, my + 2, mx + mw + 2, my + mh + 2, 0x8804060A);
        BeyondDesktopTokens.drawChamferedBox(g, mx, my, mw, mh, BeyondDesktopTokens.APP_CANVAS, BeyondDesktopTokens.BORDER);

        // Header bar
        g.fill(mx + 1, my + 1, mx + mw - 1, my + HEADER_H, BeyondDesktopTokens.TITLEBAR_BG);
        BeyondDesktopTokens.drawDividerH(g, mx + 1, my + HEADER_H, mw - 2, BeyondDesktopTokens.BORDER);

        // Hostname + role badge + model subtitle
        int nextX = mx + PAD_X;
        g.text(this.font, this.data.hostname(), nextX, my + 5, BeyondDesktopTokens.TEXT_PRIMARY, false);
        int roleRight = this.headerCloseX - 6;
        roleRight = BeyondDesktopTokens.drawBadgeRight(g, this.font, roleRight, my + 5, this.data.roleBadge(), this.data.roleColor());
        BeyondDesktopTokens.drawBadgeRight(g, this.font, roleRight, my + 5, this.cachedPortCountBadge, BeyondDesktopTokens.TEXT_SECONDARY);
        g.text(this.font, this.cachedHeaderSubtitle, nextX, my + 16, BeyondDesktopTokens.TEXT_MUTED, false);

        // Header close pixel-X button
        boolean closeHdrHover = hitRect(mouseX, mouseY, this.headerCloseX, this.headerCloseY, HEADER_CLOSE_SIZE, HEADER_CLOSE_SIZE);
        g.fill(this.headerCloseX, this.headerCloseY, this.headerCloseX + HEADER_CLOSE_SIZE, this.headerCloseY + HEADER_CLOSE_SIZE,
                closeHdrHover ? BeyondDesktopTokens.ROW_HOVER_BG : BeyondDesktopTokens.INPUT_BG);
        g.outline(this.headerCloseX, this.headerCloseY, HEADER_CLOSE_SIZE, HEADER_CLOSE_SIZE,
                closeHdrHover ? BeyondDesktopTokens.STATUS_ERROR : BeyondDesktopTokens.BORDER);
        int xc = closeHdrHover ? BeyondDesktopTokens.STATUS_ERROR : BeyondDesktopTokens.TEXT_SECONDARY;
        for (int i = 0; i < 6; i++) {
            g.fill(this.headerCloseX + 3 + i, this.headerCloseY + 3 + i, this.headerCloseX + 4 + i, this.headerCloseY + 4 + i, xc);
            g.fill(this.headerCloseX + 8 - i, this.headerCloseY + 3 + i, this.headerCloseX + 9 - i, this.headerCloseY + 4 + i, xc);
        }

        // Pending source banner
        boolean hasPending = this.data.pendingSource() != null;
        int bannerY = my + HEADER_H + 1;
        int bannerFill = hasPending
                ? BeyondDesktopTokens.withAlpha(BeyondDesktopTokens.STATUS_HIGH_SPEED, 0x22)
                : BeyondDesktopTokens.SIDEBAR_BG;
        int bannerAccent = hasPending ? BeyondDesktopTokens.STATUS_HIGH_SPEED : BeyondDesktopTokens.DIVIDER;
        g.fill(mx + 1, bannerY, mx + mw - 1, bannerY + BANNER_H - 1, bannerFill);
        g.fill(mx + 1, bannerY, mx + 3, bannerY + BANNER_H - 1, bannerAccent);
        BeyondDesktopTokens.drawDividerH(g, mx + 1, bannerY + BANNER_H - 1, mw - 2, BeyondDesktopTokens.BORDER);
        g.text(this.font, this.cachedPendingBanner, mx + PAD_X, bannerY + (BANNER_H - 8) / 2,
                hasPending ? BeyondDesktopTokens.STATUS_HIGH_SPEED : BeyondDesktopTokens.TEXT_MUTED, false);

        // Column header strip
        int colHdrY = bannerY + BANNER_H;
        g.fill(this.listX, colHdrY, this.listX + this.listW, colHdrY + COL_HEADER_H, BeyondDesktopTokens.ELEVATED_BG);
        g.outline(this.listX, colHdrY, this.listW, COL_HEADER_H, BeyondDesktopTokens.BORDER);
        int textY = colHdrY + 4;
        g.text(this.font, HDR_PORT, this.listX + 5, textY, BeyondDesktopTokens.TEXT_SECONDARY, false);
        int colLinkX = this.listX + 70;
        int colStateX = this.listX + 138;
        int colPeerX = this.listX + 196;
        int colActionRight = this.listX + this.listW - (needsScrollbar() ? SCROLLBAR_W + 4 : 4);
        g.text(this.font, HDR_LINK, colLinkX, textY, BeyondDesktopTokens.TEXT_SECONDARY, false);
        g.text(this.font, HDR_STATE, colStateX, textY, BeyondDesktopTokens.TEXT_SECONDARY, false);
        if (colActionRight - colPeerX > 78) {
            g.text(this.font, HDR_PEER, colPeerX, textY, BeyondDesktopTokens.TEXT_SECONDARY, false);
        }
        int actW = this.font.width(HDR_ACTION);
        g.text(this.font, HDR_ACTION, colActionRight - actW, textY, BeyondDesktopTokens.TEXT_SECONDARY, false);

        // Port list body (scissor-clipped)
        renderPortList(g, mouseX, mouseY, colLinkX, colStateX, colPeerX);

        // Footer bar
        int footerY = my + mh - FOOTER_H;
        g.fill(mx + 1, footerY, mx + mw - 1, my + mh - 1, BeyondDesktopTokens.TITLEBAR_BG);
        BeyondDesktopTokens.drawDividerH(g, mx + 1, footerY, mw - 2, BeyondDesktopTokens.BORDER);

        CachedRow sel = getSelectedRow();
        boolean hasSel = (sel != null);
        String footPrimaryLabel = hasSel ? sel.primaryBtnLabel : BTN_SRC;
        int footPrimaryColor = hasSel ? sel.primaryBtnColor : BeyondDesktopTokens.TEXT_MUTED;
        drawActionButton(g, this.btnFootPrimaryX, this.btnFootPrimaryY, this.btnFootPrimaryW, this.btnFootPrimaryH,
                footPrimaryLabel, footPrimaryColor, hasSel, mouseX, mouseY);

        boolean canUnpatchSel = hasSel && sel.row.patched();
        drawActionButton(g, this.btnFootUnpatchX, this.btnFootUnpatchY, this.btnFootUnpatchW, this.btnFootUnpatchH,
                BTN_UNPATCH, BeyondDesktopTokens.STATUS_WARN, canUnpatchSel, mouseX, mouseY);

        drawActionButton(g, this.btnClearX, this.btnClearY, this.btnClearW, this.btnClearH,
                BTN_CLEAR, BeyondDesktopTokens.TEXT_SECONDARY, hasPending, mouseX, mouseY);
        drawActionButton(g, this.btnCloseX, this.btnCloseY, this.btnCloseW, this.btnCloseH,
                BTN_CLOSE, BeyondDesktopTokens.STATUS_ERROR, true, mouseX, mouseY);
    }

    private void renderPortList(
            GuiGraphicsExtractor g,
            int mouseX,
            int mouseY,
            int colLinkX,
            int colStateX,
            int colPeerX
    ) {
        BeyondDesktopTokens.drawFlatPanel(g, this.listX, this.listY, this.listW, this.listH,
                BeyondDesktopTokens.PANEL_BG, BeyondDesktopTokens.BORDER);

        int count = this.cachedRows.size();
        if (count == 0) {
            int ew = this.font.width(EMPTY_PORTS);
            g.text(this.font, EMPTY_PORTS, this.listX + (this.listW - ew) / 2, this.listY + (this.listH - 8) / 2,
                    BeyondDesktopTokens.TEXT_MUTED, false);
            return;
        }

        boolean showScroll = needsScrollbar();
        int areaX = this.listX + 1;
        int areaY = this.listY + 1;
        int areaW = Math.max(0, this.listW - 2 - (showScroll ? SCROLLBAR_W : 0));
        int areaH = Math.max(0, this.listH - 2);
        int areaRight = areaX + areaW;

        g.enableScissor(areaX, areaY, areaRight, areaY + areaH);
        try {
            int first = this.scrollOffset / ROW_H;
            int offsetY = -(this.scrollOffset % ROW_H);
            int maxVis = (areaH / ROW_H) + 2;
            int end = Math.min(count, first + maxVis);

            for (int i = first; i < end; i++) {
                CachedRow cr = this.cachedRows.get(i);
                int ry = areaY + (i - first) * ROW_H + offsetY;
                if (ry >= areaY + areaH) {
                    break;
                }
                boolean selected = (i == this.selectedIndex);
                boolean hovered = mouseX >= areaX && mouseX < areaRight
                        && mouseY >= Math.max(ry, areaY) && mouseY < Math.min(ry + ROW_H, areaY + areaH);

                int bg = selected ? BeyondDesktopTokens.ROW_SELECTED_BG
                        : (hovered ? BeyondDesktopTokens.ROW_HOVER_BG
                        : ((i & 1) == 1 ? BeyondDesktopTokens.ROW_ALT_BG : BeyondDesktopTokens.PANEL_BG));
                g.fill(areaX, ry, areaRight, ry + ROW_H, bg);
                if (cr.isPendingSource) {
                    g.fill(areaX, ry, areaX + 2, ry + ROW_H, BeyondDesktopTokens.STATUS_HIGH_SPEED);
                } else if (selected) {
                    g.fill(areaX, ry, areaX + 2, ry + ROW_H, BeyondDesktopTokens.BORDER_ACTIVE);
                }
                BeyondDesktopTokens.drawDividerH(g, areaX, ry + ROW_H - 1, areaW, BeyondDesktopTokens.DIVIDER);

                // Mini 12x10 vector port icon + port label / jack type
                drawMiniPortIcon(g, areaX + 4, ry + (ROW_H - 10) / 2, cr.iconKind, cr.isUp);
                g.text(this.font, cr.portTitle, areaX + 19, ry + 7, BeyondDesktopTokens.TEXT_PRIMARY, false);

                // Speed + media badges (+ optional PoE badge)
                int badgeY = ry + (ROW_H - BeyondDesktopTokens.BADGE_HEIGHT) / 2;
                int bx = colLinkX;
                bx += BeyondDesktopTokens.drawBadge(g, this.font, bx, badgeY, cr.row.speedLabel(), cr.row.speedColor()) + 2;
                if (!cr.row.mediaLabel().isEmpty()) {
                    bx += BeyondDesktopTokens.drawBadge(g, this.font, bx, badgeY, cr.row.mediaLabel(), BeyondDesktopTokens.TEXT_SECONDARY) + 2;
                }
                if (!cr.poeBadge.isEmpty()) {
                    BeyondDesktopTokens.drawBadge(g, this.font, bx, badgeY, cr.poeBadge, cr.poeColor);
                }

                // Status badge
                BeyondDesktopTokens.drawBadge(g, this.font, colStateX, badgeY, cr.row.statusLabel(), cr.row.statusColor());

                // Right-aligned row action button(s)
                int rowBtnH = 13;
                int rowBtnY = ry + (ROW_H - rowBtnH) / 2;
                int rightEdge = areaRight - 3;

                int primaryW = cr.hasOtherPendingSource ? 58 : (cr.isPendingSource ? 46 : 44);
                int primaryX = rightEdge - primaryW;
                String shortActLabel = cr.hasOtherPendingSource ? "PATCH" : (cr.isPendingSource ? "SOURCE" : "SELECT");
                drawActionButton(g, primaryX, rowBtnY, primaryW, rowBtnH, shortActLabel, cr.primaryBtnColor, true, mouseX, mouseY);
                rightEdge = primaryX - 3;

                if (cr.row.patched()) {
                    int unpW = 36;
                    int unpX = rightEdge - unpW;
                    drawActionButton(g, unpX, rowBtnY, unpW, rowBtnH, "UNP", BeyondDesktopTokens.STATUS_WARN, true, mouseX, mouseY);
                    rightEdge = unpX - 4;
                }

                // Peer text (clipped safely to remaining space)
                int maxPeerW = rightEdge - colPeerX - 2;
                if (maxPeerW >= 24) {
                    int peerColor = cr.row.patched() ? BeyondDesktopTokens.TEXT_PRIMARY : BeyondDesktopTokens.TEXT_MUTED;
                    g.text(this.font, cr.peerText, colPeerX, ry + 7, peerColor, false);
                }
            }
        } finally {
            g.disableScissor();
        }

        if (showScroll) {
            renderScrollbar(g, areaRight, areaY, SCROLLBAR_W, areaH);
        }
    }

    private static void drawMiniPortIcon(GuiGraphicsExtractor g, int x, int y, int iconKind, boolean isUp) {
        if (iconKind == ICON_RJ45) {
            // Copper RJ45 jack with top stepped T-notch and bottom gold pins (centered 10x10 inside 12x10).
            int ix = x + 1;
            g.fill(ix, y, ix + 10, y + 10, ICON_FRAME_COPPER);
            g.fill(ix + 1, y + 1, ix + 9, y + 9, ICON_CAVITY);
            g.fill(ix + 3, y, ix + 7, y + 1, ICON_CAVITY);
            g.fill(ix + 4, y + 1, ix + 6, y + 2, ICON_CAVITY);
            int pinCol = isUp ? ICON_PIN_ACTIVE : ICON_PIN_IDLE;
            g.fill(ix + 2, y + 7, ix + 3, y + 9, pinCol);
            g.fill(ix + 4, y + 7, ix + 5, y + 9, pinCol);
            g.fill(ix + 6, y + 7, ix + 7, y + 9, pinCol);
            g.fill(ix + 8, y + 7, ix + 9, y + 9, pinCol);
        } else if (iconKind == ICON_SFP) {
            // Silver dual-bore LC Duplex optical cage (12x10, NO top notch, TX+RX bores, bottom bail bar).
            g.fill(x, y, x + 12, y + 10, ICON_FRAME_SILVER);
            g.fill(x + 1, y + 1, x + 5, y + 8, ICON_CAVITY);
            g.fill(x + 7, y + 1, x + 11, y + 8, ICON_CAVITY);
            g.fill(x + 5, y + 1, x + 7, y + 8, ICON_FRAME_SILVER);
            g.fill(x + 2, y + 4, x + 4, y + 6, isUp ? ICON_LASER_TX : ICON_FERRULE_IDLE);
            g.fill(x + 8, y + 4, x + 10, y + 6, isUp ? ICON_LASER_RX : ICON_FERRULE_IDLE);
            g.fill(x + 2, y + 9, x + 10, y + 10, isUp ? ICON_BAIL_ACTIVE : ICON_BAIL_IDLE);
        } else {
            // Wide QSFP/OSFP 4-lane MPO ribbon cage with heatsink top micro-fins and colored pull-tab.
            g.fill(x, y, x + 12, y + 10, ICON_FRAME_SILVER);
            g.fill(x + 1, y + 1, x + 11, y + 9, ICON_HEATSINK);
            for (int fx = x + 2; fx < x + 10; fx += 2) {
                g.fill(fx, y, fx + 1, y + 1, ICON_CAVITY);
            }
            g.fill(x + 1, y + 3, x + 11, y + 7, ICON_CAVITY);
            for (int lane = 0; lane < 4; lane++) {
                int dx = x + 2 + lane * 2;
                int col = !isUp ? ICON_FERRULE_IDLE : ((lane & 1) == 0 ? ICON_LASER_TX : ICON_LASER_RX);
                g.fill(dx, y + 4, dx + 1, y + 6, col);
            }
            g.fill(x + 2, y + 8, x + 10, y + 10, iconKind == ICON_OSFP ? ICON_TAB_OSFP : ICON_TAB_QSFP);
        }
    }

    private void renderScrollbar(GuiGraphicsExtractor g, int sx, int sy, int sw, int sh) {
        g.fill(sx, sy, sx + sw, sy + sh, BeyondDesktopTokens.INPUT_BG);
        int totalH = this.cachedRows.size() * ROW_H;
        int maxScroll = Math.max(1, totalH - sh);
        int thumbH = Math.max(14, (int) Math.round((double) sh * sh / Math.max(1, totalH)));
        if (thumbH > sh) {
            thumbH = sh;
        }
        int range = Math.max(0, sh - thumbH);
        int thumbY = sy + (int) Math.round((double) this.scrollOffset * range / maxScroll);
        g.fill(sx + 1, thumbY, sx + sw - 1, thumbY + thumbH,
                this.draggingScrollbar ? BeyondDesktopTokens.BORDER_ACTIVE : BeyondDesktopTokens.BORDER);
    }

    private void drawActionButton(
            GuiGraphicsExtractor g,
            int x,
            int y,
            int w,
            int h,
            String label,
            int accentColor,
            boolean enabled,
            int mouseX,
            int mouseY
    ) {
        boolean hovered = enabled && hitRect(mouseX, mouseY, x, y, w, h);
        int fill;
        int border;
        int textColor;
        if (!enabled) {
            fill = BeyondDesktopTokens.INPUT_BG;
            border = BeyondDesktopTokens.DIVIDER;
            textColor = BeyondDesktopTokens.TEXT_MUTED;
        } else if (hovered) {
            fill = BeyondDesktopTokens.withAlpha(accentColor, 0x38);
            border = accentColor;
            textColor = BeyondDesktopTokens.TEXT_PRIMARY;
        } else {
            fill = BeyondDesktopTokens.ELEVATED_BG;
            border = BeyondDesktopTokens.withAlpha(accentColor, 0x99);
            textColor = BeyondDesktopTokens.TEXT_PRIMARY;
        }
        g.fill(x, y, x + w, y + h, BeyondDesktopTokens.APP_CANVAS);
        g.fill(x, y, x + w, y + h, fill);
        g.outline(x, y, w, h, border);
        int lw = this.font.width(label);
        g.text(this.font, label, x + (w - lw) / 2, y + (h - 8) / 2, textColor, false);
    }

    // -------------------------------------------------------------------------
    // Input handling
    // -------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != 0) {
            return super.mouseClicked(event, doubleClick);
        }
        double mx = event.x();
        double my = event.y();

        // Header close button
        if (hitRect(mx, my, this.headerCloseX, this.headerCloseY, HEADER_CLOSE_SIZE, HEADER_CLOSE_SIZE)) {
            emitAction(ActionType.CLOSE, -1);
            onClose();
            return true;
        }

        // Footer buttons
        if (hitRect(mx, my, this.btnCloseX, this.btnCloseY, this.btnCloseW, this.btnCloseH)) {
            emitAction(ActionType.CLOSE, -1);
            onClose();
            return true;
        }
        if (this.data.pendingSource() != null
                && hitRect(mx, my, this.btnClearX, this.btnClearY, this.btnClearW, this.btnClearH)) {
            emitAction(ActionType.CLEAR_SOURCE, -1);
            return true;
        }
        CachedRow sel = getSelectedRow();
        if (sel != null && hitRect(mx, my, this.btnFootPrimaryX, this.btnFootPrimaryY, this.btnFootPrimaryW, this.btnFootPrimaryH)) {
            emitPrimaryForRow(sel);
            return true;
        }
        if (sel != null && sel.row.patched()
                && hitRect(mx, my, this.btnFootUnpatchX, this.btnFootUnpatchY, this.btnFootUnpatchW, this.btnFootUnpatchH)) {
            emitAction(ActionType.UNPATCH_PORT, sel.row.portIndex());
            return true;
        }

        // Port list & scrollbar
        if (hitRect(mx, my, this.listX, this.listY, this.listW, this.listH)) {
            boolean showScroll = needsScrollbar();
            int areaX = this.listX + 1;
            int areaY = this.listY + 1;
            int areaW = Math.max(0, this.listW - 2 - (showScroll ? SCROLLBAR_W : 0));
            int areaH = Math.max(0, this.listH - 2);
            int areaRight = areaX + areaW;

            if (showScroll && mx >= areaRight) {
                this.draggingScrollbar = true;
                this.dragStartY = (int) Math.round(my);
                this.dragStartScroll = this.scrollOffset;
                int totalH = this.cachedRows.size() * ROW_H;
                int maxScroll = Math.max(1, totalH - areaH);
                double ratio = Math.max(0.0, Math.min(1.0, (my - areaY) / Math.max(1, areaH)));
                this.scrollOffset = clampInt((int) Math.round(ratio * maxScroll), 0, maxScroll);
                return true;
            }

            int relY = (int) Math.floor(my) - areaY + this.scrollOffset;
            int idx = relY / ROW_H;
            if (idx >= 0 && idx < this.cachedRows.size()) {
                this.selectedIndex = idx;
                CachedRow cr = this.cachedRows.get(idx);
                int rowTop = areaY + (idx * ROW_H) - this.scrollOffset;
                int rowBtnH = 13;
                int rowBtnY = rowTop + (ROW_H - rowBtnH) / 2;
                int rightEdge = areaRight - 3;
                int primaryW = cr.hasOtherPendingSource ? 58 : (cr.isPendingSource ? 46 : 44);
                int primaryX = rightEdge - primaryW;
                if (hitRect(mx, my, primaryX, rowBtnY, primaryW, rowBtnH)) {
                    emitPrimaryForRow(cr);
                    return true;
                }
                rightEdge = primaryX - 3;
                if (cr.row.patched()) {
                    int unpW = 36;
                    int unpX = rightEdge - unpW;
                    if (hitRect(mx, my, unpX, rowBtnY, unpW, rowBtnH)) {
                        emitAction(ActionType.UNPATCH_PORT, cr.row.portIndex());
                        return true;
                    }
                }
                if (doubleClick) {
                    emitPrimaryForRow(cr);
                }
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (this.draggingScrollbar && needsScrollbar()) {
            int areaH = Math.max(1, this.listH - 2);
            int totalH = this.cachedRows.size() * ROW_H;
            int maxScroll = Math.max(1, totalH - areaH);
            int thumbH = Math.max(14, (int) Math.round((double) areaH * areaH / Math.max(1, totalH)));
            int range = Math.max(1, areaH - thumbH);
            int dy = (int) Math.round(event.y()) - this.dragStartY;
            this.scrollOffset = clampInt(this.dragStartScroll + (int) Math.round((double) dy * maxScroll / range), 0, maxScroll);
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (this.draggingScrollbar) {
            this.draggingScrollbar = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0.0 && needsScrollbar() && hitRect(mouseX, mouseY, this.listX, this.listY, this.listW, this.listH)) {
            this.scrollOffset += (scrollY > 0.0) ? -ROW_H : ROW_H;
            clampScroll();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isEscape()) {
            emitAction(ActionType.CLOSE, -1);
            onClose();
            return true;
        }
        if (event.isConfirmation()) {
            CachedRow sel = getSelectedRow();
            if (sel != null) {
                emitPrimaryForRow(sel);
                return true;
            }
        }
        return super.keyPressed(event);
    }

    private void emitPrimaryForRow(CachedRow cr) {
        if (cr.hasOtherPendingSource) {
            emitAction(ActionType.PATCH_TO_PORT, cr.row.portIndex());
        } else if (cr.isPendingSource) {
            emitAction(ActionType.CLEAR_SOURCE, cr.row.portIndex());
        } else {
            emitAction(ActionType.SELECT_SOURCE, cr.row.portIndex());
        }
    }

    private void emitAction(ActionType type, int portIndex) {
        Consumer<PopupAction> handler = actionHandler;
        if (handler == null) {
            return;
        }
        PendingSource pending = this.data.pendingSource();
        long srcPos = pending != null ? pending.devicePosLong() : 0L;
        int srcBaseU = pending != null ? pending.rackSlotBaseU() : -1;
        long srcNode = pending != null ? pending.deviceNodeId() : -1L;
        int srcPort = pending != null ? pending.portIndex() : -1;
        handler.accept(new PopupAction(
                type,
                this.data.devicePosLong(),
                this.data.rackSlotBaseU(),
                this.data.deviceNodeId(),
                portIndex,
                srcPos,
                srcBaseU,
                srcNode,
                srcPort
        ));
    }

    private @Nullable CachedRow getSelectedRow() {
        if (this.selectedIndex >= 0 && this.selectedIndex < this.cachedRows.size()) {
            return this.cachedRows.get(this.selectedIndex);
        }
        return null;
    }

    private boolean needsScrollbar() {
        int areaH = Math.max(0, this.listH - 2);
        return (this.cachedRows.size() * ROW_H) > areaH;
    }

    private void clampScroll() {
        int areaH = Math.max(0, this.listH - 2);
        int maxScroll = Math.max(0, (this.cachedRows.size() * ROW_H) - areaH);
        this.scrollOffset = clampInt(this.scrollOffset, 0, maxScroll);
    }

    private static boolean hitRect(double mx, double my, int x, int y, int w, int h) {
        return w > 0 && h > 0 && mx >= x && mx < x + w && my >= y && my < y + h;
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
