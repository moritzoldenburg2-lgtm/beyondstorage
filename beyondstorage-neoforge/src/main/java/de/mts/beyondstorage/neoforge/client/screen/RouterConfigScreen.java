package de.mts.beyondstorage.neoforge.client.screen;

import de.mts.beyondstorage.core.network.RouterCycleGuard;
import de.mts.beyondstorage.core.network.RouterPermission;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.neoforge.client.network.ClientPayloadHandlers;
import de.mts.beyondstorage.neoforge.client.ui.FlatButton;
import de.mts.beyondstorage.neoforge.client.ui.SharpPanel;
import de.mts.beyondstorage.neoforge.client.ui.StatusBadge;
import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.menu.RouterConfigMenu;
import de.mts.beyondstorage.neoforge.network.RouterConfigActionPayload;
import de.mts.beyondstorage.neoforge.network.RouterConfigTelemetryPayload;
import de.mts.beyondstorage.neoforge.network.RouterConfigTelemetryPayload.RuleUiEntry;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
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
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Design-Freeze Screen 4: Industrial subnet {@code router_module} configuration screen.
 *
 * <p>Features an FE bridge strip, side-by-side directional {@code INBOUND}/{@code OUTBOUND}
 * phantom rule tables with {@code [V][T][C]} permission toggles, and explicit dirty-state
 * draft protection against periodic pull-delta overwrites.
 */
public final class RouterConfigScreen extends AbstractContainerScreen<RouterConfigMenu> {
    private static final int STRIP_X = 6;
    private static final int STRIP_Y = 22;
    private static final int STRIP_W = 348;
    private static final int STRIP_H = 18;

    private static final int TABLE_Y = 42;
    private static final int TABLE_W = 171;
    private static final int TABLE_H = 106;
    private static final int INBOUND_X = 6;
    private static final int OUTBOUND_X = 183;
    private static final int TABLE_HEADER_H = 16;
    private static final int ROW_H = 11;
    private static final int VISIBLE_ROWS = 8;

    private static final int CHECK_SIZE = 10;
    private static final int CHECK_GAP = 1;
    private static final int CHECK_RIGHT_PAD = 3;
    private static final int CHECK_TOTAL_W = CHECK_SIZE * 3 + CHECK_GAP * 2 + CHECK_RIGHT_PAD;

    private static final int ACTION_Y = 150;
    private static final int ACTION_H = 12;

    private static final int INV_PANEL_X = 96;
    private static final int INV_PANEL_Y = 163;
    private static final int INV_PANEL_W = 168;
    private static final int INV_PANEL_H = 81;

    private static final int BACK_BTN_W = 60;
    private static final int BACK_BTN_H = 12;
    private static final int FE_BTN_W = 86;
    private static final int FE_BOX_W = 60;
    private static final int MODE_BTN_W = 58;
    private static final int APPLY_BTN_W = 84;

    private @Nullable RouterConfigTelemetryPayload telemetry;
    private long boundRouterModuleId = -1L;
    private boolean awaitingApplyAck;

    // Local editable draft (preserved across periodic telemetry unless identity changes or applied).
    private boolean draftFeBridgeEnabled;
    private long draftMaxFePerTick;
    private byte draftInboundMode = RouterPermission.MODE_WHITELIST;
    private byte draftOutboundMode = RouterPermission.MODE_WHITELIST;
    private final List<RuleUiEntry> draftInboundRules = new ArrayList<>();
    private final List<RuleUiEntry> draftOutboundRules = new ArrayList<>();
    private int inboundScroll;
    private int outboundScroll;
    private boolean dirty;
    private boolean suppressMaxFeResponder;

    // Pre-formatted telemetry strings (recomputed strictly in applyTelemetry).
    private String headerTitle = "";
    private String statusBadgeText = "";
    private int statusBadgeColor = UiTokens.STATUS_AMBER;
    private String hopBwText = "";
    private String maxFeLabel = "";
    private String inboundHeader = "";
    private String outboundHeader = "";
    private String emptySlotHint = "";
    private String unsavedText = "";
    private String controlsHint = "";

    private @Nullable FlatButton backButton;
    private @Nullable FlatButton feBridgeButton;
    private @Nullable EditBox maxFeBox;
    private @Nullable FlatButton inboundModeButton;
    private @Nullable FlatButton outboundModeButton;
    private @Nullable FlatButton applyButton;

    public RouterConfigScreen(RouterConfigMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title, RouterConfigMenu.IMAGE_WIDTH, RouterConfigMenu.IMAGE_HEIGHT);
        refreshStaticLabels();
    }

    private void refreshStaticLabels() {
        this.headerTitle = I18n.get("beyondstorage.ui.router.title") + " · U" + this.menu.getRouterBaseU();
        this.maxFeLabel = I18n.get("beyondstorage.ui.router.max_fe_label");
        this.inboundHeader = I18n.get("beyondstorage.ui.router.col_inbound");
        this.outboundHeader = I18n.get("beyondstorage.ui.router.col_outbound");
        this.emptySlotHint = I18n.get("beyondstorage.ui.router.empty_slot_hint");
        this.unsavedText = I18n.get("beyondstorage.ui.router.unsaved");
        this.controlsHint = I18n.get("beyondstorage.ui.router.hint_controls");
    }

    @Override
    protected void init() {
        super.init();
        refreshStaticLabels();
        int x = this.leftPos;
        int y = this.topPos;

        this.backButton = addRenderableWidget(new FlatButton(
                x + this.imageWidth - BACK_BTN_W - 6,
                y + 4,
                BACK_BTN_W,
                BACK_BTN_H,
                Component.literal(I18n.get("beyondstorage.ui.router.btn_back")),
                () -> ClientPacketDistributor.sendToServer(
                        RouterConfigActionPayload.backToRack(this.menu.getRackPos(), this.menu.getRouterBaseU()))
        ));

        this.feBridgeButton = addRenderableWidget(new FlatButton(
                x + STRIP_X + 3,
                y + STRIP_Y + 3,
                FE_BTN_W,
                12,
                Component.literal(I18n.get("beyondstorage.ui.router.fe_bridge_off")),
                () -> {
                    this.draftFeBridgeEnabled = !this.draftFeBridgeEnabled;
                    refreshDraftWidgets();
                    refreshDirtyState();
                }
        ));

        int boxX = x + STRIP_X + 3 + FE_BTN_W + 6 + this.font.width(this.maxFeLabel) + 4;
        this.maxFeBox = addRenderableWidget(new EditBox(
                this.font,
                boxX,
                y + STRIP_Y + 3,
                FE_BOX_W,
                12,
                Component.translatable("beyondstorage.ui.router.max_fe_hint")
        ) {
            @Override
            public void insertText(String textToWrite) {
                String digits = filterDigits(textToWrite);
                if (!digits.isEmpty()) {
                    super.insertText(digits);
                }
            }
        });
        this.maxFeBox.setMaxLength(12);
        this.maxFeBox.setBordered(true);
        this.maxFeBox.setTextColor(UiTokens.TEXT_PRIMARY);
        this.maxFeBox.setHint(Component.translatable("beyondstorage.ui.router.max_fe_hint").withColor(UiTokens.TEXT_SECONDARY));
        this.maxFeBox.setResponder(this::onMaxFeChanged);

        this.inboundModeButton = addRenderableWidget(new FlatButton(
                x + INBOUND_X + TABLE_W - MODE_BTN_W - 2,
                y + TABLE_Y + 2,
                MODE_BTN_W,
                12,
                Component.literal(I18n.get("beyondstorage.ui.router.mode_whitelist")),
                () -> {
                    this.draftInboundMode = toggleMode(this.draftInboundMode);
                    refreshDraftWidgets();
                    refreshDirtyState();
                }
        ));

        this.outboundModeButton = addRenderableWidget(new FlatButton(
                x + OUTBOUND_X + TABLE_W - MODE_BTN_W - 2,
                y + TABLE_Y + 2,
                MODE_BTN_W,
                12,
                Component.literal(I18n.get("beyondstorage.ui.router.mode_whitelist")),
                () -> {
                    this.draftOutboundMode = toggleMode(this.draftOutboundMode);
                    refreshDraftWidgets();
                    refreshDirtyState();
                }
        ));

        this.applyButton = addRenderableWidget(new FlatButton(
                x + this.imageWidth - 6 - APPLY_BTN_W,
                y + ACTION_Y,
                APPLY_BTN_W,
                ACTION_H,
                Component.literal(I18n.get("beyondstorage.ui.router.btn_apply")),
                this::sendApplyConfig
        ));

        RouterConfigTelemetryPayload cached = ClientPayloadHandlers.consumeCachedRouterTelemetry(
                this.menu.getRackPos(), this.menu.getRouterBaseU());
        if (cached != null) {
            applyTelemetry(cached);
        } else {
            this.statusBadgeText = I18n.get("beyondstorage.ui.router.badge_standby");
            this.statusBadgeColor = UiTokens.STATUS_AMBER;
            this.hopBwText = I18n.get("beyondstorage.ui.router.hop_bw", 0, RouterCycleGuard.DEFAULT_MAX_HOPS, "0");
            refreshDraftWidgets();
            refreshDirtyState();
        }
    }

    @Override
    public void removed() {
        ClientPayloadHandlers.clearRouterCache(this.menu.getRackPos(), this.menu.getRouterBaseU());
        super.removed();
    }

    public void applyTelemetry(RouterConfigTelemetryPayload payload) {
        boolean firstLoad = (this.telemetry == null);
        boolean identityChanged = (payload.routerModuleId() != this.boundRouterModuleId);
        this.telemetry = payload;
        this.boundRouterModuleId = payload.routerModuleId();
        refreshStaticLabels();

        if (payload.cycleBlocked()) {
            this.statusBadgeText = I18n.get("beyondstorage.ui.router.badge_cycle_blocked");
            this.statusBadgeColor = UiTokens.STATUS_CRIMSON;
        } else if (payload.uplinkConnected()) {
            this.statusBadgeText = I18n.get(
                    "beyondstorage.ui.router.badge_linked",
                    payload.mainNetworkId(),
                    payload.subNetworkId()
            );
            this.statusBadgeColor = UiTokens.STATUS_EMERALD;
        } else {
            this.statusBadgeText = I18n.get("beyondstorage.ui.router.badge_standby");
            this.statusBadgeColor = UiTokens.STATUS_AMBER;
        }

        this.hopBwText = I18n.get(
                "beyondstorage.ui.router.hop_bw",
                payload.hopDepth(),
                RouterCycleGuard.DEFAULT_MAX_HOPS,
                UiNumberFormatter.formatCompact(payload.effectiveBwPerTick())
        );

        // Preserve unsaved local draft across periodic telemetry unless router changed or apply ack arrived.
        if (firstLoad || identityChanged || this.awaitingApplyAck || !this.dirty) {
            this.awaitingApplyAck = false;
            this.draftFeBridgeEnabled = payload.feBridgeEnabled();
            this.draftMaxFePerTick = payload.maxFeBridgePerTick();
            this.draftInboundMode = payload.inboundMode();
            this.draftOutboundMode = payload.outboundMode();
            this.draftInboundRules.clear();
            this.draftInboundRules.addAll(payload.inboundRules());
            this.draftOutboundRules.clear();
            this.draftOutboundRules.addAll(payload.outboundRules());
            this.inboundScroll = Math.clamp(this.inboundScroll, 0, maxScrollFor(this.draftInboundRules));
            this.outboundScroll = Math.clamp(this.outboundScroll, 0, maxScrollFor(this.draftOutboundRules));
            refreshDraftWidgets();
        }
        refreshDirtyState();
    }

    private void onMaxFeChanged(String raw) {
        if (this.suppressMaxFeResponder) {
            return;
        }
        String digits = filterDigits(raw);
        if (!digits.equals(raw) && this.maxFeBox != null) {
            this.suppressMaxFeResponder = true;
            this.maxFeBox.setValue(digits);
            this.suppressMaxFeResponder = false;
        }
        this.draftMaxFePerTick = parseNonNegativeLong(digits);
        refreshDirtyState();
    }

    private void refreshDraftWidgets() {
        if (this.feBridgeButton != null) {
            this.feBridgeButton.setToggled(this.draftFeBridgeEnabled);
            this.feBridgeButton.setAccentColor(this.draftFeBridgeEnabled ? UiTokens.STATUS_EMERALD : UiTokens.BORDER_LINE);
            this.feBridgeButton.setMessage(Component.literal(I18n.get(
                    this.draftFeBridgeEnabled
                            ? "beyondstorage.ui.router.fe_bridge_on"
                            : "beyondstorage.ui.router.fe_bridge_off"
            )));
        }
        if (this.maxFeBox != null) {
            String desired = (this.draftMaxFePerTick > 0L) ? Long.toString(this.draftMaxFePerTick) : "";
            if (!desired.equals(this.maxFeBox.getValue())) {
                this.suppressMaxFeResponder = true;
                this.maxFeBox.setValue(desired);
                this.suppressMaxFeResponder = false;
            }
        }
        updateModeButton(this.inboundModeButton, this.draftInboundMode);
        updateModeButton(this.outboundModeButton, this.draftOutboundMode);
    }

    private static void updateModeButton(@Nullable FlatButton button, byte mode) {
        if (button == null) {
            return;
        }
        boolean blacklist = (mode == RouterPermission.MODE_BLACKLIST);
        button.setToggled(true);
        button.setAccentColor(blacklist ? UiTokens.STATUS_AMBER : UiTokens.ACCENT_CYAN);
        button.setMessage(Component.literal(I18n.get(
                blacklist ? "beyondstorage.ui.router.mode_blacklist" : "beyondstorage.ui.router.mode_whitelist"
        )));
    }

    private void refreshDirtyState() {
        this.dirty = computeDirty();
        if (this.applyButton != null) {
            this.applyButton.active = (this.telemetry != null);
            this.applyButton.setToggled(this.dirty);
            this.applyButton.setAccentColor(this.dirty ? UiTokens.ACCENT_CYAN : UiTokens.BORDER_LINE);
        }
    }

    private boolean computeDirty() {
        if (this.telemetry == null) {
            return false;
        }
        if (this.draftFeBridgeEnabled != this.telemetry.feBridgeEnabled()
                || this.draftMaxFePerTick != this.telemetry.maxFeBridgePerTick()
                || this.draftInboundMode != this.telemetry.inboundMode()
                || this.draftOutboundMode != this.telemetry.outboundMode()) {
            return true;
        }
        return !sortedRules(this.draftInboundRules).equals(sortedRules(this.telemetry.inboundRules()))
                || !sortedRules(this.draftOutboundRules).equals(sortedRules(this.telemetry.outboundRules()));
    }

    private static List<RuleUiEntry> sortedRules(List<RuleUiEntry> rules) {
        List<RuleUiEntry> copy = new ArrayList<>(rules);
        copy.sort(Comparator
                .comparingInt((RuleUiEntry e) -> e.resourceKind() & 0xFF)
                .thenComparing(e -> e.resourceId().toString()));
        return copy;
    }

    private void sendApplyConfig() {
        if (this.telemetry == null) {
            return;
        }
        this.awaitingApplyAck = true;
        ClientPacketDistributor.sendToServer(new RouterConfigActionPayload(
                this.menu.getRackPos(),
                this.menu.getRouterBaseU(),
                RouterConfigActionPayload.ACTION_APPLY_CONFIG,
                this.draftFeBridgeEnabled,
                Math.max(0L, this.draftMaxFePerTick),
                this.draftInboundMode,
                this.draftOutboundMode,
                List.copyOf(this.draftInboundRules),
                List.copyOf(this.draftOutboundRules)
        ));
    }

    private static byte toggleMode(byte mode) {
        return (mode == RouterPermission.MODE_BLACKLIST)
                ? RouterPermission.MODE_WHITELIST
                : RouterPermission.MODE_BLACKLIST;
    }

    private static int maxScrollFor(List<RuleUiEntry> rules) {
        int totalRows = Math.min(RouterConfigTelemetryPayload.MAX_RULES_PER_SIDE, rules.size() + 1);
        return Math.max(0, totalRows - VISIBLE_ROWS);
    }

    private static String filterDigits(String input) {
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c >= '0' && c <= '9') {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static long parseNonNegativeLong(String digits) {
        if (digits.isEmpty()) {
            return 0L;
        }
        try {
            return Math.max(0L, Long.parseLong(digits));
        } catch (NumberFormatException ignored) {
            return Long.MAX_VALUE;
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(g, mouseX, mouseY, partialTick);
        int x = this.leftPos;
        int y = this.topPos;

        SharpPanel.drawDeepWindow(g, x, y, this.imageWidth, this.imageHeight);

        // Header bar (20 px)
        g.fill(x + 1, y + 1, x + this.imageWidth - 1, y + UiTokens.HEADER_HEIGHT, UiTokens.PANEL_SURFACE);
        g.horizontalLine(x + 1, x + this.imageWidth - 2, y + UiTokens.HEADER_HEIGHT - 1, UiTokens.BORDER_LINE);
        g.text(this.font, this.headerTitle, x + 6, y + 6, UiTokens.TEXT_PRIMARY, false);

        int badgeRight = x + this.imageWidth - BACK_BTN_W - 10;
        StatusBadge.drawRight(g, this.font, badgeRight, y + 4, this.statusBadgeText, this.statusBadgeColor);

        // Energy-Bridge Strip
        SharpPanel.drawPanel(g, x + STRIP_X, y + STRIP_Y, STRIP_W, STRIP_H);
        int maxLabelX = x + STRIP_X + 3 + FE_BTN_W + 6;
        g.text(this.font, this.maxFeLabel, maxLabelX, y + STRIP_Y + 5, UiTokens.TEXT_SECONDARY, false);
        int hw = this.font.width(this.hopBwText);
        g.text(this.font, this.hopBwText, x + STRIP_X + STRIP_W - 4 - hw, y + STRIP_Y + 5, UiTokens.ACCENT_CYAN, false);

        // Directional Rule Tables
        drawRuleTable(g, x + INBOUND_X, y + TABLE_Y, this.inboundHeader,
                this.draftInboundRules, this.inboundScroll, mouseX, mouseY);
        drawRuleTable(g, x + OUTBOUND_X, y + TABLE_Y, this.outboundHeader,
                this.draftOutboundRules, this.outboundScroll, mouseX, mouseY);

        // Action bar hints & dirty indicator
        g.text(this.font, this.controlsHint, x + 8, y + ACTION_Y + 2, UiTokens.TEXT_SECONDARY, false);
        if (this.dirty) {
            StatusBadge.drawRight(g, this.font, x + this.imageWidth - 10 - APPLY_BTN_W, y + ACTION_Y,
                    this.unsavedText, UiTokens.STATUS_AMBER);
        }

        // Player Inventory panel + 36 sharp slot frames
        SharpPanel.drawPanel(g, x + INV_PANEL_X, y + INV_PANEL_Y, INV_PANEL_W, INV_PANEL_H);
        for (Slot slot : this.menu.slots) {
            SharpPanel.drawSlotFrame(g, x + slot.x, y + slot.y);
        }
    }

    private void drawRuleTable(
            GuiGraphicsExtractor g,
            int px,
            int py,
            String headerText,
            List<RuleUiEntry> rules,
            int scroll,
            int mouseX,
            int mouseY
    ) {
        SharpPanel.drawPanel(g, px, py, TABLE_W, TABLE_H);
        int maxHeaderW = TABLE_W - MODE_BTN_W - 8;
        g.text(this.font, clipToWidth(headerText, maxHeaderW), px + 4, py + 4, UiTokens.TEXT_SECONDARY, false);
        g.horizontalLine(px + 1, px + TABLE_W - 2, py + TABLE_HEADER_H - 1, UiTokens.BORDER_LINE);

        int maxScroll = maxScrollFor(rules);
        boolean showScrollBar = (maxScroll > 0);
        int rowRightPad = showScrollBar ? 4 : 1;

        for (int vis = 0; vis < VISIBLE_ROWS; vis++) {
            int idx = scroll + vis;
            int ry = py + TABLE_HEADER_H + 1 + vis * ROW_H;
            int rowW = TABLE_W - 2 - rowRightPad;
            int rx = px + 1;

            boolean rowHovered = mouseX >= rx && mouseX < rx + rowW && mouseY >= ry && mouseY < ry + ROW_H;
            g.fill(rx, ry, rx + rowW, ry + ROW_H, rowHovered ? UiTokens.SLOT_SURFACE_HOVER : UiTokens.SLOT_SURFACE);
            if (vis > 0) {
                g.horizontalLine(rx, rx + rowW - 1, ry - 1, UiTokens.GRID_LINE_SUBTLE);
            }

            if (idx >= rules.size()) {
                if (idx < RouterConfigTelemetryPayload.MAX_RULES_PER_SIDE) {
                    int hintColor = (rowHovered && !this.menu.getCarried().isEmpty())
                            ? UiTokens.ACCENT_CYAN
                            : UiTokens.TEXT_SECONDARY;
                    g.text(this.font, this.emptySlotHint, rx + 4, ry + 2, hintColor, false);
                }
                continue;
            }

            RuleUiEntry rule = rules.get(idx);
            renderMiniIcon(g, rule, rx + 2, ry + 1);

            int checkStartX = rx + rowW - CHECK_TOTAL_W;
            int maxNameW = Math.max(12, checkStartX - (rx + 14) - 2);
            String label = shortResourceName(rule.resourceId());
            if (rule.resourceKind() == ResourceKind.FLUID) {
                label = label + " (F)";
            }
            g.text(this.font, clipToWidth(label, maxNameW), rx + 14, ry + 2, UiTokens.TEXT_PRIMARY, false);

            drawPermCheckbox(g, checkStartX, ry, "V", (rule.permissions() & RouterPermission.VISIBLE) != 0, mouseX, mouseY);
            drawPermCheckbox(g, checkStartX + CHECK_SIZE + CHECK_GAP, ry, "T", (rule.permissions() & RouterPermission.TRANSFER) != 0, mouseX, mouseY);
            drawPermCheckbox(g, checkStartX + (CHECK_SIZE + CHECK_GAP) * 2, ry, "C", (rule.permissions() & RouterPermission.CRAFTING) != 0, mouseX, mouseY);
        }

        if (showScrollBar) {
            int trackX = px + TABLE_W - 4;
            int trackY = py + TABLE_HEADER_H + 1;
            int trackH = VISIBLE_ROWS * ROW_H - 1;
            g.fill(trackX, trackY, trackX + 2, trackY + trackH, UiTokens.BG_DEEP);
            int thumbH = Math.max(10, trackH * VISIBLE_ROWS / (VISIBLE_ROWS + maxScroll));
            int thumbY = trackY + (trackH - thumbH) * scroll / maxScroll;
            g.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, UiTokens.ACCENT_CYAN);
        }
    }

    private void drawPermCheckbox(
            GuiGraphicsExtractor g,
            int bx,
            int by,
            String letter,
            boolean active,
            int mouseX,
            int mouseY
    ) {
        boolean hovered = mouseX >= bx && mouseX < bx + CHECK_SIZE && mouseY >= by && mouseY < by + CHECK_SIZE;
        int bg = active ? UiTokens.withAlpha(UiTokens.ACCENT_CYAN, 0x33) : UiTokens.BG_DEEP;
        int border = active ? UiTokens.ACCENT_CYAN : (hovered ? UiTokens.TEXT_SECONDARY : UiTokens.BORDER_LINE);
        int textColor = active ? UiTokens.ACCENT_CYAN : UiTokens.TEXT_SECONDARY;
        g.fill(bx, by, bx + CHECK_SIZE, by + CHECK_SIZE, bg);
        g.outline(bx, by, CHECK_SIZE, CHECK_SIZE, border);
        int lw = this.font.width(letter);
        g.text(this.font, letter, bx + (CHECK_SIZE - lw) / 2, by + 1, textColor, false);
    }

    private void renderMiniIcon(GuiGraphicsExtractor g, RuleUiEntry rule, int x, int y) {
        ItemStack iconStack = resolveIconStack(rule);
        if (!iconStack.isEmpty()) {
            g.pose().pushMatrix();
            g.pose().translate(x, y);
            g.pose().scale(0.5625f, 0.5625f);
            g.fakeItem(iconStack, 0, 0);
            g.pose().popMatrix();
            if (rule.resourceKind() == ResourceKind.FLUID) {
                g.fill(x + 7, y + 7, x + 9, y + 9, UiTokens.ACCENT_CYAN);
            }
            return;
        }
        int fill = (rule.resourceKind() == ResourceKind.FLUID) ? UiTokens.ACCENT_CYAN : UiTokens.BORDER_LINE;
        g.fill(x + 1, y + 1, x + 8, y + 8, fill);
    }

    private static ItemStack resolveIconStack(RuleUiEntry rule) {
        Identifier id = rule.resourceId();
        if (rule.resourceKind() == ResourceKind.FLUID) {
            if (BuiltInRegistries.FLUID.containsKey(id)) {
                Fluid fluid = BuiltInRegistries.FLUID.getValue(id);
                Item bucket = fluid.getBucket();
                if (bucket != Items.AIR) {
                    return new ItemStack(bucket);
                }
            }
            return ItemStack.EMPTY;
        }
        if (BuiltInRegistries.ITEM.containsKey(id)) {
            Item item = BuiltInRegistries.ITEM.getValue(id);
            if (item != Items.AIR) {
                return new ItemStack(item);
            }
        }
        return ItemStack.EMPTY;
    }

    private static String shortResourceName(Identifier id) {
        String path = id.getPath();
        return path.replace('_', ' ');
    }

    @Override
    protected void extractTooltip(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (tooltipForTable(g, this.leftPos + INBOUND_X, this.topPos + TABLE_Y,
                this.draftInboundRules, this.inboundScroll, mouseX, mouseY)) {
            return;
        }
        if (tooltipForTable(g, this.leftPos + OUTBOUND_X, this.topPos + TABLE_Y,
                this.draftOutboundRules, this.outboundScroll, mouseX, mouseY)) {
            return;
        }
        super.extractTooltip(g, mouseX, mouseY);
    }

    private boolean tooltipForTable(
            GuiGraphicsExtractor g,
            int px,
            int py,
            List<RuleUiEntry> rules,
            int scroll,
            int mouseX,
            int mouseY
    ) {
        HitRow hit = hitTestTable(px, py, rules, scroll, mouseX, mouseY);
        if (hit == null || hit.ruleIndex >= rules.size()) {
            return false;
        }
        RuleUiEntry rule = rules.get(hit.ruleIndex);
        if (hit.permBit != 0) {
            String key = switch (hit.permBit) {
                case RouterPermission.VISIBLE -> "beyondstorage.ui.router.tooltip_perm_v";
                case RouterPermission.TRANSFER -> "beyondstorage.ui.router.tooltip_perm_t";
                default -> "beyondstorage.ui.router.tooltip_perm_c";
            };
            g.setComponentTooltipForNextFrame(this.font, List.of(Component.translatable(key).withColor(UiTokens.ACCENT_CYAN)), mouseX, mouseY);
            return true;
        }
        g.setComponentTooltipForNextFrame(this.font, List.of(
                Component.literal(rule.resourceId().toString()).withColor(UiTokens.ACCENT_CYAN),
                Component.literal(rule.resourceKind() == ResourceKind.FLUID ? "FLUID" : "ITEM").withColor(UiTokens.TEXT_SECONDARY)
        ), mouseX, mouseY);
        return true;
    }

    private @Nullable HitRow hitTestTable(int px, int py, List<RuleUiEntry> rules, int scroll, double mouseX, double mouseY) {
        int maxScroll = maxScrollFor(rules);
        int rowRightPad = (maxScroll > 0) ? 4 : 1;
        int rx = px + 1;
        int rowW = TABLE_W - 2 - rowRightPad;
        int topY = py + TABLE_HEADER_H + 1;
        if (mouseX < rx || mouseX >= rx + rowW || mouseY < topY || mouseY >= topY + VISIBLE_ROWS * ROW_H) {
            return null;
        }
        int vis = (int) ((mouseY - topY) / ROW_H);
        int idx = scroll + vis;
        int ry = topY + vis * ROW_H;
        byte permBit = 0;
        if (idx < rules.size() && mouseY >= ry && mouseY < ry + CHECK_SIZE) {
            int checkStartX = rx + rowW - CHECK_TOTAL_W;
            if (mouseX >= checkStartX && mouseX < checkStartX + CHECK_SIZE) {
                permBit = RouterPermission.VISIBLE;
            } else if (mouseX >= checkStartX + CHECK_SIZE + CHECK_GAP
                    && mouseX < checkStartX + CHECK_SIZE * 2 + CHECK_GAP) {
                permBit = RouterPermission.TRANSFER;
            } else if (mouseX >= checkStartX + (CHECK_SIZE + CHECK_GAP) * 2
                    && mouseX < checkStartX + CHECK_SIZE * 3 + CHECK_GAP * 2) {
                permBit = RouterPermission.CRAFTING;
            }
        }
        return new HitRow(idx, permBit);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (handleTableClick(this.leftPos + INBOUND_X, this.topPos + TABLE_Y, this.draftInboundRules, true, event)) {
            return true;
        }
        if (handleTableClick(this.leftPos + OUTBOUND_X, this.topPos + TABLE_Y, this.draftOutboundRules, false, event)) {
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private boolean handleTableClick(int px, int py, List<RuleUiEntry> rules, boolean inbound, MouseButtonEvent event) {
        int scroll = inbound ? this.inboundScroll : this.outboundScroll;
        HitRow hit = hitTestTable(px, py, rules, scroll, event.x(), event.y());
        if (hit == null) {
            return false;
        }
        if (event.button() == 1) {
            if (hit.ruleIndex < rules.size()) {
                rules.remove(hit.ruleIndex);
                clampScroll(rules, inbound);
                refreshDirtyState();
            }
            return true;
        }
        if (event.button() == 0) {
            if (hit.ruleIndex < rules.size()) {
                if (hit.permBit != 0) {
                    RuleUiEntry old = rules.get(hit.ruleIndex);
                    byte nextPerms = (byte) ((old.permissions() ^ hit.permBit) & RouterPermission.ALL);
                    rules.set(hit.ruleIndex, new RuleUiEntry(old.resourceKind(), old.resourceId(), nextPerms));
                    refreshDirtyState();
                }
                return true;
            }
            if (rules.size() < RouterConfigTelemetryPayload.MAX_RULES_PER_SIDE) {
                ItemStack carried = this.menu.getCarried();
                if (!carried.isEmpty()) {
                    FluidStack fluid = FluidUtil.getFirstStackContained(carried);
                    byte kind = !fluid.isEmpty() ? ResourceKind.FLUID : ResourceKind.ITEM;
                    Identifier id = !fluid.isEmpty()
                            ? BuiltInRegistries.FLUID.getKey(fluid.getFluid())
                            : BuiltInRegistries.ITEM.getKey(carried.getItem());
                    if (id != null && !containsRule(rules, kind, id)) {
                        rules.add(new RuleUiEntry(kind, id, RouterPermission.ALL));
                        clampScroll(rules, inbound);
                        refreshDirtyState();
                    }
                }
            }
            return true;
        }
        return false;
    }

    private void clampScroll(List<RuleUiEntry> rules, boolean inbound) {
        int max = maxScrollFor(rules);
        if (inbound) {
            this.inboundScroll = Math.clamp(this.inboundScroll, 0, max);
        } else {
            this.outboundScroll = Math.clamp(this.outboundScroll, 0, max);
        }
    }

    private static boolean containsRule(List<RuleUiEntry> rules, byte kind, Identifier id) {
        for (RuleUiEntry entry : rules) {
            if (entry.resourceKind() == kind && Objects.equals(entry.resourceId(), id)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int delta = (scrollY > 0) ? -1 : 1;
        if (isInsidePanel(mouseX, mouseY, this.leftPos + INBOUND_X, this.topPos + TABLE_Y)) {
            this.inboundScroll = Math.clamp(this.inboundScroll + delta, 0, maxScrollFor(this.draftInboundRules));
            return true;
        }
        if (isInsidePanel(mouseX, mouseY, this.leftPos + OUTBOUND_X, this.topPos + TABLE_Y)) {
            this.outboundScroll = Math.clamp(this.outboundScroll + delta, 0, maxScrollFor(this.draftOutboundRules));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private static boolean isInsidePanel(double mouseX, double mouseY, int px, int py) {
        return mouseX >= px && mouseX < px + TABLE_W && mouseY >= py && mouseY < py + TABLE_H;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.maxFeBox != null && this.maxFeBox.isFocused()) {
            if (event.isEscape()) {
                this.maxFeBox.setFocused(false);
                return true;
            }
            if (this.maxFeBox.keyPressed(event) || this.maxFeBox.canConsumeInput()) {
                return true;
            }
        }
        return super.keyPressed(event);
    }

    private String clipToWidth(String text, int maxWidth) {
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

    private record HitRow(int ruleIndex, byte permBit) {
    }
}
