package de.mts.beyondstorage.neoforge.client.screen;

import de.mts.beyondstorage.core.fabric.LinkStandard;
import de.mts.beyondstorage.core.routing.AclFilterMode;
import de.mts.beyondstorage.core.routing.RoutePermissions;
import de.mts.beyondstorage.core.routing.RouterAclRule;
import de.mts.beyondstorage.core.routing.SubnetPowerBridgeConfig;
import de.mts.beyondstorage.neoforge.client.network.ClientPayloadHandlers;
import de.mts.beyondstorage.neoforge.client.ui.FlatButton;
import de.mts.beyondstorage.neoforge.client.ui.SharpPanel;
import de.mts.beyondstorage.neoforge.client.ui.StatusBadge;
import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.menu.RouterConfigMenu;
import de.mts.beyondstorage.neoforge.network.RouterConfigActionPayload;
import de.mts.beyondstorage.neoforge.network.RouterConfigTelemetryPayload;
import de.mts.beyondstorage.neoforge.routing.RouterSlotConfig;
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
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Dark industrial L3-ACL & Router Overlay UI for {@code CORE_L3} routers ({@code router_module}
 * and {@code router_core_*}).
 *
 * <p>Uses cached pre-formatted strings (zero per-frame formatting) and sharp 0-px panel geometry
 * matching the Beyond Storage design system.</p>
 */
public final class RouterConfigScreen extends AbstractContainerScreen<RouterConfigMenu> {
    private static final int TOP_STRIP_X = 6;
    private static final int TOP_STRIP_Y = 22;
    private static final int TOP_STRIP_W = 372;
    private static final int TOP_STRIP_H = 17;

    private static final int TABLE_X = 6;
    private static final int TABLE_Y = 42;
    private static final int TABLE_W = 214;
    private static final int TABLE_H = 122;
    private static final int TABLE_HDR_H = 16;
    private static final int ROW_H = 14;
    private static final int VISIBLE_ROWS = 7;

    private static final int EDITOR_X = 224;
    private static final int EDITOR_Y = 42;
    private static final int EDITOR_W = 154;
    private static final int EDITOR_H = 122;

    private static final int INV_PANEL_X = 108;
    private static final int INV_PANEL_Y = 167;
    private static final int INV_PANEL_W = 168;
    private static final int INV_PANEL_H = 81;

    private static final int GHOST_X = EDITOR_X + 5;
    private static final int GHOST_Y = EDITOR_Y + 62;
    private static final int GHOST_W = 18;
    private static final int GHOST_H = 14;

    private static final int[] PERM_BITS = {
            RoutePermissions.VIEW_STOCK,
            RoutePermissions.ITEM_PULL,
            RoutePermissions.ITEM_PUSH,
            RoutePermissions.CRAFT_REQUEST,
            RoutePermissions.CRAFT_PROVIDE
    };
    private static final String[] PERM_SHORT = {"VIEW", "PULL", "PUSH", "CR-R", "CR-P"};
    private static final String[] PERM_CHIP = {"V", "PL", "PS", "CR", "CP"};

    private @Nullable RouterConfigTelemetryPayload telemetry;
    private List<RouterAclRule> rules = List.of();
    private int rulesScroll;
    private int selectedRuleId = -1;
    private boolean powerTabActive;

    // ACL editor draft
    private int draftRuleId;
    private int draftPriority = 10;
    private boolean draftEnabled = true;
    private int draftPermMask = RoutePermissions.VIEW_STOCK | RoutePermissions.ITEM_PUSH;
    private AclFilterMode draftMode = AclFilterMode.ALLOW_ALL;
    private final List<String> draftFilters = new ArrayList<>();
    private int filterScroll;

    // Power bridge draft
    private boolean draftPwrEnabled;
    private boolean syncEditBoxes;

    // Cached pre-formatted telemetry strings (recomputed only on applyTelemetry)
    private String headerText = "router_module · U0";
    private String statusBadge = "OFFLINE";
    private int statusColor = UiTokens.STATUS_CRIMSON;
    private String vlanPortsText = "VLANs: 1 | 0P";
    private String l3UtilText = "Active L3: 0.00 Gbit/s / 100 Gbit/s (0%)";
    private String countersText = "OK: 0  DENY: 0  PWR: 0 FE/t";
    private String ghostHint = "DROP";
    private String noRulesHint = "Default-Deny: no ACL rules";
    private String aclTabLabel = "ACL";
    private String pwrTabLabel = "PWR";
    private final List<String> cachedRuleLines = new ArrayList<>();
    private final List<String> cachedRuleCaps = new ArrayList<>();

    private @Nullable FlatButton backBtn;
    private @Nullable FlatButton addRuleBtn;
    private @Nullable FlatButton upRuleBtn;
    private @Nullable FlatButton dnRuleBtn;
    private @Nullable FlatButton delRuleBtn;

    private @Nullable FlatButton aclTabBtn;
    private @Nullable FlatButton pwrTabBtn;

    // ACL Editor widgets
    private @Nullable EditBox srcVlanBox;
    private @Nullable EditBox dstVlanBox;
    private @Nullable EditBox bwCapBox;
    private @Nullable EditBox filterBox;
    private @Nullable FlatButton addFilterBtn;
    private @Nullable FlatButton modeBtn;
    private @Nullable FlatButton saveRuleBtn;
    private final FlatButton[] permBtns = new FlatButton[5];

    // Power Bridge widgets
    private @Nullable FlatButton pwrToggleBtn;
    private @Nullable EditBox pwrSrcVlanBox;
    private @Nullable EditBox pwrDstVlanBox;
    private @Nullable EditBox pwrCapBox;
    private @Nullable FlatButton pwrApplyBtn;

    public RouterConfigScreen(RouterConfigMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title, RouterConfigMenu.IMAGE_WIDTH, RouterConfigMenu.IMAGE_HEIGHT);
        refreshStaticLabels();
    }

    private void refreshStaticLabels() {
        this.ghostHint = I18n.get("beyondstorage.ui.router.acl_ghost_hint");
        this.noRulesHint = I18n.get("beyondstorage.ui.router.acl_no_rules");
        this.aclTabLabel = I18n.get("beyondstorage.ui.router.acl_tab_rules");
        this.pwrTabLabel = I18n.get("beyondstorage.ui.router.acl_tab_power");
    }

    @Override
    protected void init() {
        super.init();
        refreshStaticLabels();
        int x = this.leftPos;
        int y = this.topPos;

        this.backBtn = addRenderableWidget(new FlatButton(
                x + this.imageWidth - 52, y + 4, 46, 12,
                Component.literal(I18n.get("beyondstorage.ui.router.btn_back")),
                () -> ClientPacketDistributor.sendToServer(
                        RouterConfigActionPayload.backToRack(this.menu.getRackPos(), this.menu.getRouterBaseU()))
        ));

        // Rule table header buttons
        this.addRuleBtn = addRenderableWidget(new FlatButton(
                x + TABLE_X + TABLE_W - 114, y + TABLE_Y + 2, 34, 12,
                Component.literal("+RULE"), this::startNewRuleDraft
        ));
        this.upRuleBtn = addRenderableWidget(new FlatButton(
                x + TABLE_X + TABLE_W - 78, y + TABLE_Y + 2, 22, 12,
                Component.literal("UP"), () -> sendReorder(true)
        ));
        this.dnRuleBtn = addRenderableWidget(new FlatButton(
                x + TABLE_X + TABLE_W - 54, y + TABLE_Y + 2, 22, 12,
                Component.literal("DN"), () -> sendReorder(false)
        ));
        this.delRuleBtn = addRenderableWidget(new FlatButton(
                x + TABLE_X + TABLE_W - 30, y + TABLE_Y + 2, 26, 12,
                Component.literal("DEL"), this::sendDeleteSelected
        ));

        // Editor sub-tab buttons
        this.aclTabBtn = addRenderableWidget(new FlatButton(
                x + EDITOR_X + 3, y + EDITOR_Y + 2, 72, 12,
                Component.literal(this.aclTabLabel), () -> {
                    this.powerTabActive = false;
                    updateEditorVisibility();
                }
        ));
        this.pwrTabBtn = addRenderableWidget(new FlatButton(
                x + EDITOR_X + 79, y + EDITOR_Y + 2, 72, 12,
                Component.literal(this.pwrTabLabel), () -> {
                    this.powerTabActive = true;
                    updateEditorVisibility();
                }
        ));

        // ACL editor boxes
        this.srcVlanBox = createNumericBox(x + EDITOR_X + 5, y + EDITOR_Y + 25, 36, 4, "10");
        this.dstVlanBox = createNumericBox(x + EDITOR_X + 49, y + EDITOR_Y + 25, 36, 4, "20");
        this.bwCapBox = createNumericBox(x + EDITOR_X + 91, y + EDITOR_Y + 25, 58, 10, "0");

        int permX = x + EDITOR_X + 5;
        int permY = y + EDITOR_Y + 41;
        for (int i = 0; i < 5; i++) {
            final int bit = PERM_BITS[i];
            int w = (i < 3) ? 28 : 28;
            this.permBtns[i] = addRenderableWidget(new FlatButton(
                    permX, permY, w, 12, Component.literal(PERM_SHORT[i]), () -> {
                        this.draftPermMask ^= bit;
                        refreshEditorButtons();
                    }
            ));
            permX += w + 1;
        }

        this.filterBox = addRenderableWidget(new EditBox(
                this.font, x + GHOST_X - x + GHOST_W + 3, y + EDITOR_Y + 62, 100, 14,
                Component.literal("#tag / modid:*")
        ));
        this.filterBox.setMaxLength(RouterSlotConfig.MAX_FILTER_LEN);
        this.filterBox.setBordered(true);
        this.filterBox.setTextColor(UiTokens.TEXT_PRIMARY);
        this.filterBox.setHint(Component.literal("#tag / modid:*").withColor(UiTokens.TEXT_SECONDARY));

        this.addFilterBtn = addRenderableWidget(new FlatButton(
                x + EDITOR_X + EDITOR_W - 22, y + EDITOR_Y + 62, 17, 14,
                Component.literal("+"), this::addFilterFromBox
        ));

        this.modeBtn = addRenderableWidget(new FlatButton(
                x + EDITOR_X + 5, y + EDITOR_Y + 106, 62, 12,
                Component.literal("ALL"), () -> {
                    this.draftMode = nextMode(this.draftMode);
                    refreshEditorButtons();
                }
        ));
        this.saveRuleBtn = addRenderableWidget(new FlatButton(
                x + EDITOR_X + 71, y + EDITOR_Y + 106, 78, 12,
                Component.literal(I18n.get("beyondstorage.ui.router.acl_btn_save")),
                this::sendUpsertRule
        ));

        // Power Bridge editor widgets
        this.pwrToggleBtn = addRenderableWidget(new FlatButton(
                x + EDITOR_X + 5, y + EDITOR_Y + 24, 144, 14,
                Component.literal("BRIDGE: OFF"), () -> {
                    this.draftPwrEnabled = !this.draftPwrEnabled;
                    refreshEditorButtons();
                }
        ));
        this.pwrSrcVlanBox = createNumericBox(x + EDITOR_X + 5, y + EDITOR_Y + 52, 66, 4, "1");
        this.pwrDstVlanBox = createNumericBox(x + EDITOR_X + 83, y + EDITOR_Y + 52, 66, 4, "20");
        this.pwrCapBox = createNumericBox(x + EDITOR_X + 5, y + EDITOR_Y + 80, 144, 12, "25000");
        this.pwrApplyBtn = addRenderableWidget(new FlatButton(
                x + EDITOR_X + 5, y + EDITOR_Y + 104, 144, 14,
                Component.literal(I18n.get("beyondstorage.ui.router.acl_btn_apply_pwr")),
                this::sendUpdatePowerBridge
        ));

        RouterConfigTelemetryPayload cached = ClientPayloadHandlers.consumeCachedRouterTelemetry(
                this.menu.getRackPos(), this.menu.getRouterBaseU());
        if (cached != null) {
            applyTelemetry(cached);
        } else {
            refreshEditorButtons();
        }
        updateEditorVisibility();
    }

    private EditBox createNumericBox(int bx, int by, int bw, int maxLen, String initial) {
        EditBox box = addRenderableWidget(new EditBox(this.font, bx, by, bw, 12, Component.empty()) {
            @Override
            public void insertText(String textToWrite) {
                String digits = filterDigits(textToWrite);
                if (!digits.isEmpty()) {
                    super.insertText(digits);
                }
            }
        });
        box.setMaxLength(maxLen);
        box.setBordered(true);
        box.setTextColor(UiTokens.TEXT_PRIMARY);
        box.setValue(initial);
        return box;
    }

    private void updateEditorVisibility() {
        boolean acl = !this.powerTabActive;
        setVisible(this.srcVlanBox, acl);
        setVisible(this.dstVlanBox, acl);
        setVisible(this.bwCapBox, acl);
        setVisible(this.filterBox, acl);
        setVisible(this.addFilterBtn, acl);
        setVisible(this.modeBtn, acl);
        setVisible(this.saveRuleBtn, acl);
        for (FlatButton b : this.permBtns) {
            if (b != null) {
                b.visible = acl;
                b.active = acl;
            }
        }
        setVisible(this.pwrToggleBtn, !acl);
        setVisible(this.pwrSrcVlanBox, !acl);
        setVisible(this.pwrDstVlanBox, !acl);
        setVisible(this.pwrCapBox, !acl);
        setVisible(this.pwrApplyBtn, !acl);
        if (this.aclTabBtn != null) {
            this.aclTabBtn.setToggled(acl);
        }
        if (this.pwrTabBtn != null) {
            this.pwrTabBtn.setToggled(!acl);
        }
        refreshEditorButtons();
    }

    private static void setVisible(@Nullable EditBox box, boolean vis) {
        if (box != null) {
            box.visible = vis;
            box.active = vis;
        }
    }

    private static void setVisible(@Nullable FlatButton btn, boolean vis) {
        if (btn != null) {
            btn.visible = vis;
            btn.active = vis;
        }
    }

    @Override
    public void removed() {
        ClientPayloadHandlers.clearRouterCache(this.menu.getRackPos(), this.menu.getRouterBaseU());
        super.removed();
    }

    public void applyTelemetry(RouterConfigTelemetryPayload payload) {
        boolean firstLoad = (this.telemetry == null);
        this.telemetry = payload;
        this.rules = payload.slotConfig().rules();
        this.rulesScroll = Math.clamp(this.rulesScroll, 0, Math.max(0, this.rules.size() - VISIBLE_ROWS));

        this.headerText = payload.routerModelId() + " | U" + this.menu.getRouterBaseU();
        if (payload.cycleBlocked()) {
            this.statusBadge = I18n.get("beyondstorage.ui.router.badge_cycle_blocked");
            this.statusColor = UiTokens.STATUS_CRIMSON;
        } else if (payload.routerOnline()) {
            this.statusBadge = I18n.get("beyondstorage.ui.router.acl_status_online");
            this.statusColor = UiTokens.STATUS_EMERALD;
        } else {
            this.statusBadge = I18n.get("beyondstorage.ui.router.acl_status_offline");
            this.statusColor = UiTokens.STATUS_CRIMSON;
        }

        StringBuilder vlansSb = new StringBuilder("VLANs: ");
        List<Integer> vlans = payload.connectedVlans();
        if (vlans.isEmpty()) {
            vlansSb.append("1");
        } else {
            int show = Math.min(vlans.size(), 5);
            for (int i = 0; i < show; i++) {
                if (i > 0) {
                    vlansSb.append(',');
                }
                vlansSb.append(vlans.get(i));
            }
            if (vlans.size() > show) {
                vlansSb.append("...");
            }
        }
        vlansSb.append(" | ").append(payload.totalPorts()).append('P');
        this.vlanPortsText = vlansSb.toString();

        double activeG = payload.activeL3Mbps() / 1_000.0;
        long maxG = Math.max(1L, payload.routerMaxL3Mbps() / 1_000L);
        int pct = (payload.routerMaxL3Mbps() > 0L)
                ? (int) Math.min(100L, (payload.activeL3Mbps() * 100L) / payload.routerMaxL3Mbps())
                : 0;
        long itemsPerSec = LinkStandard.toItemsPerTick(payload.activeL3Mbps()) * 20L;
        this.l3UtilText = String.format("L3: %.2f/%dG (%d%%) %s/s",
                activeG, maxG, pct, UiNumberFormatter.formatCompact(itemsPerSec));
        this.countersText = "OK:" + UiNumberFormatter.formatCompact(payload.routedOkCount())
                + " DENY:" + UiNumberFormatter.formatCompact(payload.aclDeniedCount())
                + " PWR:" + UiNumberFormatter.formatCompact(payload.activePowerBridgeFePerTick()) + "FE/t";

        rebuildRuleCaches();

        if (firstLoad) {
            SubnetPowerBridgeConfig pwr = payload.slotConfig().powerBridge();
            this.draftPwrEnabled = pwr.enabled();
            if (this.pwrSrcVlanBox != null) {
                this.pwrSrcVlanBox.setValue(Integer.toString(Math.max(1, pwr.sourceVlanId())));
            }
            if (this.pwrDstVlanBox != null) {
                this.pwrDstVlanBox.setValue(Integer.toString(Math.max(1, pwr.targetVlanId())));
            }
            if (this.pwrCapBox != null) {
                this.pwrCapBox.setValue(Long.toString(pwr.maxTransferFePerTick()));
            }
            if (!this.rules.isEmpty()) {
                loadRuleIntoDraft(this.rules.get(0));
            }
        } else if (this.selectedRuleId > 0 && findRuleById(this.selectedRuleId) == null) {
            this.selectedRuleId = -1;
        }
        refreshEditorButtons();
    }

    private void rebuildRuleCaches() {
        this.cachedRuleLines.clear();
        this.cachedRuleCaps.clear();
        for (RouterAclRule r : this.rules) {
            String src = (r.sourceVlanId() == 0) ? "ANY" : Integer.toString(r.sourceVlanId());
            String dst = (r.targetVlanId() == 0) ? "ANY" : Integer.toString(r.targetVlanId());
            String mode = switch (r.filterMode()) {
                case ALLOW_ALL -> "ALL";
                case WHITELIST -> "WHT";
                case BLACKLIST -> "BLK";
            };
            this.cachedRuleLines.add("#" + r.priority() + " " + src + "->" + dst + " " + mode);
            if (r.bandwidthCapMbps() <= 0L) {
                this.cachedRuleCaps.add("UNLIM");
            } else if (r.bandwidthCapMbps() >= 1_000L) {
                this.cachedRuleCaps.add((r.bandwidthCapMbps() / 1_000L) + "G");
            } else {
                this.cachedRuleCaps.add(r.bandwidthCapMbps() + "M");
            }
        }
    }

    private void startNewRuleDraft() {
        this.selectedRuleId = -1;
        this.draftRuleId = 0;
        this.draftPriority = (this.rules.size() + 1) * 10;
        this.draftEnabled = true;
        this.draftPermMask = RoutePermissions.VIEW_STOCK | RoutePermissions.ITEM_PUSH;
        this.draftMode = AclFilterMode.ALLOW_ALL;
        this.draftFilters.clear();
        this.filterScroll = 0;
        if (this.srcVlanBox != null) {
            this.srcVlanBox.setValue("10");
        }
        if (this.dstVlanBox != null) {
            this.dstVlanBox.setValue("20");
        }
        if (this.bwCapBox != null) {
            this.bwCapBox.setValue("0");
        }
        this.powerTabActive = false;
        updateEditorVisibility();
    }

    private void loadRuleIntoDraft(RouterAclRule r) {
        this.selectedRuleId = r.ruleId();
        this.draftRuleId = r.ruleId();
        this.draftPriority = r.priority();
        this.draftEnabled = r.enabled();
        this.draftPermMask = r.permissionMask();
        this.draftMode = r.filterMode();
        this.draftFilters.clear();
        this.draftFilters.addAll(r.itemFilterIds());
        this.filterScroll = 0;
        this.syncEditBoxes = true;
        if (this.srcVlanBox != null) {
            this.srcVlanBox.setValue(Integer.toString(r.sourceVlanId()));
        }
        if (this.dstVlanBox != null) {
            this.dstVlanBox.setValue(Integer.toString(r.targetVlanId()));
        }
        if (this.bwCapBox != null) {
            this.bwCapBox.setValue(Long.toString(r.bandwidthCapMbps()));
        }
        this.syncEditBoxes = false;
        refreshEditorButtons();
    }

    private void refreshEditorButtons() {
        for (int i = 0; i < 5; i++) {
            FlatButton b = this.permBtns[i];
            if (b != null) {
                b.setToggled((this.draftPermMask & PERM_BITS[i]) != 0);
            }
        }
        if (this.modeBtn != null) {
            this.modeBtn.setMessage(Component.literal(switch (this.draftMode) {
                case ALLOW_ALL -> "MODE: ALL";
                case WHITELIST -> "MODE: WHT";
                case BLACKLIST -> "MODE: BLK";
            }));
        }
        if (this.pwrToggleBtn != null) {
            this.pwrToggleBtn.setMessage(Component.literal(this.draftPwrEnabled ? "BRIDGE: ON" : "BRIDGE: OFF"));
            this.pwrToggleBtn.setToggled(this.draftPwrEnabled);
        }
    }

    private void addFilterFromBox() {
        if (this.filterBox == null) {
            return;
        }
        String raw = this.filterBox.getValue().trim();
        if (raw.isEmpty() || this.draftFilters.size() >= RouterSlotConfig.MAX_FILTERS_PER_RULE) {
            return;
        }
        if (!this.draftFilters.contains(raw)) {
            this.draftFilters.add(raw);
            if (this.draftMode == AclFilterMode.ALLOW_ALL) {
                this.draftMode = AclFilterMode.WHITELIST;
                refreshEditorButtons();
            }
        }
        this.filterBox.setValue("");
    }

    private void addFilterFromStack(ItemStack stack) {
        if (stack.isEmpty() || this.draftFilters.size() >= RouterSlotConfig.MAX_FILTERS_PER_RULE) {
            return;
        }
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id == null) {
            return;
        }
        String token = id.toString();
        if (!this.draftFilters.contains(token)) {
            this.draftFilters.add(token);
            if (this.draftMode == AclFilterMode.ALLOW_ALL) {
                this.draftMode = AclFilterMode.WHITELIST;
                refreshEditorButtons();
            }
        }
    }

    private void sendUpsertRule() {
        int srcVlan = RouterSlotConfig.clampVlan(parseInt(this.srcVlanBox, 0));
        int dstVlan = RouterSlotConfig.clampVlan(parseInt(this.dstVlanBox, 0));
        long bwCap = Math.max(0L, parseLong(this.bwCapBox, 0L));
        RouterAclRule rule = new RouterAclRule(
                this.draftRuleId,
                this.draftPriority > 0 ? this.draftPriority : (this.rules.size() + 1) * 10,
                this.draftEnabled,
                srcVlan,
                dstVlan,
                this.draftPermMask,
                this.draftMode,
                this.draftFilters,
                bwCap
        );
        ClientPacketDistributor.sendToServer(RouterConfigActionPayload.upsertAclRule(
                this.menu.getRackPos(), this.menu.getRouterBaseU(), rule
        ));
    }

    private void sendDeleteSelected() {
        if (this.selectedRuleId <= 0) {
            return;
        }
        ClientPacketDistributor.sendToServer(RouterConfigActionPayload.deleteAclRule(
                this.menu.getRackPos(), this.menu.getRouterBaseU(), this.selectedRuleId
        ));
    }

    private void sendReorder(boolean moveUp) {
        if (this.selectedRuleId <= 0) {
            return;
        }
        ClientPacketDistributor.sendToServer(RouterConfigActionPayload.reorderAclRule(
                this.menu.getRackPos(), this.menu.getRouterBaseU(), this.selectedRuleId, moveUp
        ));
    }

    private void sendUpdatePowerBridge() {
        int src = RouterSlotConfig.clampVlan(parseInt(this.pwrSrcVlanBox, 1));
        int dst = RouterSlotConfig.clampVlan(parseInt(this.pwrDstVlanBox, 20));
        long cap = Math.max(0L, parseLong(this.pwrCapBox, 0L));
        SubnetPowerBridgeConfig cfg = new SubnetPowerBridgeConfig(this.draftPwrEnabled, src, dst, cap);
        ClientPacketDistributor.sendToServer(RouterConfigActionPayload.updatePowerBridge(
                this.menu.getRackPos(), this.menu.getRouterBaseU(), cfg
        ));
    }

    private @Nullable RouterAclRule findRuleById(int ruleId) {
        for (RouterAclRule r : this.rules) {
            if (r.ruleId() == ruleId) {
                return r;
            }
        }
        return null;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(g, mouseX, mouseY, partialTick);
        int x = this.leftPos;
        int y = this.topPos;

        // Outer frame & header
        SharpPanel.draw(g, x, y, this.imageWidth, this.imageHeight, UiTokens.BG_DEEP, UiTokens.BORDER_LINE, false);
        SharpPanel.draw(g, x, y, this.imageWidth, UiTokens.HEADER_HEIGHT, UiTokens.PANEL_SURFACE, UiTokens.BORDER_LINE, false);
        g.text(this.font, this.headerText, x + 7, y + 6, UiTokens.TEXT_PRIMARY, false);
        int badgeX = x + 138;
        StatusBadge.draw(g, this.font, badgeX, y + 4, this.statusBadge, this.statusColor);
        g.text(this.font, this.vlanPortsText, badgeX + this.font.width(this.statusBadge) + 12, y + 6, UiTokens.TEXT_SECONDARY, false);

        // Live L3 telemetry strip
        SharpPanel.drawPanel(g, x + TOP_STRIP_X, y + TOP_STRIP_Y, TOP_STRIP_W, TOP_STRIP_H);
        g.text(this.font, this.l3UtilText, x + TOP_STRIP_X + 5, y + TOP_STRIP_Y + 5, UiTokens.ACCENT_CYAN, false);
        int cw = this.font.width(this.countersText);
        g.text(this.font, this.countersText, x + TOP_STRIP_X + TOP_STRIP_W - cw - 5, y + TOP_STRIP_Y + 5, UiTokens.TEXT_PRIMARY, false);

        // Center Rule Table
        SharpPanel.drawPanel(g, x + TABLE_X, y + TABLE_Y, TABLE_W, TABLE_H);
        g.text(this.font, "ACL RULES", x + TABLE_X + 5, y + TABLE_Y + 4, UiTokens.ACCENT_CYAN, false);
        g.horizontalLine(x + TABLE_X + 1, x + TABLE_X + TABLE_W - 2, y + TABLE_Y + TABLE_HDR_H, UiTokens.BORDER_LINE);

        int ry = y + TABLE_Y + TABLE_HDR_H + 2;
        if (this.rules.isEmpty()) {
            g.text(this.font, this.noRulesHint, x + TABLE_X + 6, ry + 6, UiTokens.TEXT_SECONDARY, false);
        } else {
            int end = Math.min(this.rules.size(), this.rulesScroll + VISIBLE_ROWS);
            for (int i = this.rulesScroll; i < end; i++) {
                RouterAclRule r = this.rules.get(i);
                boolean selected = (r.ruleId() == this.selectedRuleId);
                if (selected) {
                    g.fill(x + TABLE_X + 2, ry, x + TABLE_X + TABLE_W - 2, ry + ROW_H - 1, 0xFF1F2B38);
                }
                // Active toggle chip
                int toggleColor = r.enabled() ? UiTokens.STATUS_EMERALD : UiTokens.STATUS_CRIMSON;
                g.fill(x + TABLE_X + 3, ry + 1, x + TABLE_X + 21, ry + ROW_H - 2, UiTokens.SLOT_SURFACE);
                g.text(this.font, r.enabled() ? "ON" : "OF", x + TABLE_X + 6, ry + 3, toggleColor, false);

                g.text(this.font, this.cachedRuleLines.get(i), x + TABLE_X + 24, ry + 3,
                        r.enabled() ? UiTokens.TEXT_PRIMARY : UiTokens.TEXT_SECONDARY, false);

                // Compact permission chips
                int cx = x + TABLE_X + 114;
                for (int b = 0; b < 5; b++) {
                    boolean on = (r.permissionMask() & PERM_BITS[b]) != 0;
                    int bg = on ? 0xFF153844 : UiTokens.LED_OFF;
                    int fg = on ? UiTokens.ACCENT_CYAN : UiTokens.TEXT_SECONDARY;
                    g.fill(cx, ry + 1, cx + 12, ry + ROW_H - 2, bg);
                    g.text(this.font, PERM_CHIP[b], cx + (PERM_CHIP[b].length() == 1 ? 3 : 1), ry + 3, fg, false);
                    cx += 13;
                }

                String cap = this.cachedRuleCaps.get(i);
                int capW = this.font.width(cap);
                g.text(this.font, cap, x + TABLE_X + TABLE_W - capW - 4, ry + 3, UiTokens.TEXT_SECONDARY, false);
                g.horizontalLine(x + TABLE_X + 2, x + TABLE_X + TABLE_W - 3, ry + ROW_H - 1, UiTokens.GRID_LINE_SUBTLE);
                ry += ROW_H;
            }
        }

        // Right Editor panel
        SharpPanel.drawPanel(g, x + EDITOR_X, y + EDITOR_Y, EDITOR_W, EDITOR_H);
        g.horizontalLine(x + EDITOR_X + 1, x + EDITOR_X + EDITOR_W - 2, y + EDITOR_Y + 15, UiTokens.BORDER_LINE);
        if (!this.powerTabActive) {
            g.text(this.font, "SRC", x + EDITOR_X + 5, y + EDITOR_Y + 17, UiTokens.TEXT_SECONDARY, false);
            g.text(this.font, "DST", x + EDITOR_X + 49, y + EDITOR_Y + 17, UiTokens.TEXT_SECONDARY, false);
            g.text(this.font, "CAP Mbps", x + EDITOR_X + 91, y + EDITOR_Y + 17, UiTokens.TEXT_SECONDARY, false);

            // Ghost drop box
            SharpPanel.draw(g, x + GHOST_X - x, y + GHOST_Y - y, GHOST_W, GHOST_H, UiTokens.SLOT_SURFACE, UiTokens.ACCENT_CYAN, false);
            g.text(this.font, "+", x + GHOST_X - x + 6, y + GHOST_Y - y + 3, UiTokens.ACCENT_CYAN, false);

            // Active filter chips (up to 2 rows x 2 lines readable)
            int fy = y + EDITOR_Y + 79;
            int shown = Math.min(2, Math.max(0, this.draftFilters.size() - this.filterScroll));
            if (shown == 0) {
                g.text(this.font, this.ghostHint, x + EDITOR_X + 5, fy + 2, UiTokens.TEXT_SECONDARY, false);
            } else {
                for (int i = 0; i < shown; i++) {
                    String token = this.draftFilters.get(this.filterScroll + i);
                    String disp = (token.length() > 22) ? token.substring(0, 20) + ".." : token;
                    g.fill(x + EDITOR_X + 5, fy, x + EDITOR_X + EDITOR_W - 5, fy + 11, UiTokens.SLOT_SURFACE);
                    g.text(this.font, "x " + disp, x + EDITOR_X + 8, fy + 2, UiTokens.TEXT_PRIMARY, false);
                    fy += 12;
                }
            }
        } else {
            g.text(this.font, "SRC VLAN", x + EDITOR_X + 5, y + EDITOR_Y + 43, UiTokens.TEXT_SECONDARY, false);
            g.text(this.font, "DST VLAN", x + EDITOR_X + 83, y + EDITOR_Y + 43, UiTokens.TEXT_SECONDARY, false);
            g.text(this.font, "MAX TRANSFER (FE/t)", x + EDITOR_X + 5, y + EDITOR_Y + 71, UiTokens.TEXT_SECONDARY, false);
        }

        // Player inventory panel
        SharpPanel.drawPanel(g, x + INV_PANEL_X, y + INV_PANEL_Y, INV_PANEL_W, INV_PANEL_H);
        for (Slot slot : this.menu.slots) {
            int sx = x + slot.x - 1;
            int sy = y + slot.y - 1;
            g.fill(sx, sy, sx + 18, sy + 18, UiTokens.BORDER_LINE);
            g.fill(sx + 1, sy + 1, sx + 17, sy + 17, UiTokens.SLOT_SURFACE);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        // Rendered directly in extractBackground for exact industrial alignment.
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        int x = this.leftPos;
        int y = this.topPos;

        // Rule table row click / toggle
        int ry = y + TABLE_Y + TABLE_HDR_H + 2;
        int end = Math.min(this.rules.size(), this.rulesScroll + VISIBLE_ROWS);
        for (int i = this.rulesScroll; i < end; i++) {
            if (mx >= x + TABLE_X + 2 && mx <= x + TABLE_X + TABLE_W - 2 && my >= ry && my < ry + ROW_H) {
                RouterAclRule r = this.rules.get(i);
                if (mx <= x + TABLE_X + 22) {
                    ClientPacketDistributor.sendToServer(RouterConfigActionPayload.toggleAclRule(
                            this.menu.getRackPos(), this.menu.getRouterBaseU(), r.ruleId()
                    ));
                } else {
                    loadRuleIntoDraft(r);
                }
                return true;
            }
            ry += ROW_H;
        }

        if (!this.powerTabActive) {
            // Ghost drop box: click with carried item adds filter without consuming stack
            if (mx >= x + (GHOST_X - x) && mx < x + (GHOST_X - x) + GHOST_W
                    && my >= y + (GHOST_Y - y) && my < y + (GHOST_Y - y) + GHOST_H) {
                ItemStack carried = this.menu.getCarried();
                if (!carried.isEmpty()) {
                    addFilterFromStack(carried);
                    return true;
                }
            }
            // Shift-click inventory item adds filter without moving the item
            if (event.hasShiftDown()) {
                Slot hovered = getSlotUnderMouse();
                if (hovered != null && hovered.hasItem()) {
                    addFilterFromStack(hovered.getItem());
                    return true;
                }
            }
            // Click filter chip to remove
            int fy = y + EDITOR_Y + 79;
            int shown = Math.min(2, Math.max(0, this.draftFilters.size() - this.filterScroll));
            for (int i = 0; i < shown; i++) {
                if (mx >= x + EDITOR_X + 5 && mx <= x + EDITOR_X + EDITOR_W - 5 && my >= fy && my < fy + 11) {
                    this.draftFilters.remove(this.filterScroll + i);
                    this.filterScroll = Math.clamp(this.filterScroll, 0, Math.max(0, this.draftFilters.size() - 2));
                    return true;
                }
                fy += 12;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int delta = (scrollY > 0) ? -1 : 1;
        if (mouseX >= this.leftPos + TABLE_X && mouseX <= this.leftPos + TABLE_X + TABLE_W
                && mouseY >= this.topPos + TABLE_Y && mouseY <= this.topPos + TABLE_Y + TABLE_H) {
            this.rulesScroll = Math.clamp(this.rulesScroll + delta, 0, Math.max(0, this.rules.size() - VISIBLE_ROWS));
            return true;
        }
        if (!this.powerTabActive
                && mouseX >= this.leftPos + EDITOR_X && mouseX <= this.leftPos + EDITOR_X + EDITOR_W
                && mouseY >= this.topPos + EDITOR_Y + 76 && mouseY <= this.topPos + EDITOR_Y + 104) {
            this.filterScroll = Math.clamp(this.filterScroll + delta, 0, Math.max(0, this.draftFilters.size() - 2));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        EditBox focused = findFocusedBox();
        if (focused != null) {
            if (event.isEscape()) {
                focused.setFocused(false);
                return true;
            }
            if (focused == this.filterBox && (event.key() == 257 || event.key() == 335)) {
                addFilterFromBox();
                return true;
            }
            if (focused.keyPressed(event)) {
                return true;
            }
            return true;
        }
        return super.keyPressed(event);
    }

    private @Nullable EditBox findFocusedBox() {
        for (EditBox b : new EditBox[]{
                this.srcVlanBox, this.dstVlanBox, this.bwCapBox, this.filterBox,
                this.pwrSrcVlanBox, this.pwrDstVlanBox, this.pwrCapBox
        }) {
            if (b != null && b.visible && b.isFocused()) {
                return b;
            }
        }
        return null;
    }

    private static AclFilterMode nextMode(AclFilterMode m) {
        return switch (m) {
            case ALLOW_ALL -> AclFilterMode.WHITELIST;
            case WHITELIST -> AclFilterMode.BLACKLIST;
            case BLACKLIST -> AclFilterMode.ALLOW_ALL;
        };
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
}
