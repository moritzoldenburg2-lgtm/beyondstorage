package de.mts.beyondstorage.neoforge.client.screen;

import de.mts.beyondstorage.neoforge.block.GateMode;
import de.mts.beyondstorage.neoforge.block.MachineGateStatus;
import de.mts.beyondstorage.neoforge.client.network.ClientPayloadHandlers;
import de.mts.beyondstorage.neoforge.client.ui.FlatButton;
import de.mts.beyondstorage.neoforge.client.ui.SharpPanel;
import de.mts.beyondstorage.neoforge.client.ui.StatusBadge;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.component.GateConfigComponent;
import de.mts.beyondstorage.neoforge.menu.MachineGateMenu;
import de.mts.beyondstorage.neoforge.network.MachineGateActionPayload;
import de.mts.beyondstorage.neoforge.network.MachineGateTelemetryPayload;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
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
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * Sharp industrial side-screen for {@code machine_gate}.
 */
public final class MachineGateScreen extends AbstractContainerScreen<MachineGateMenu> {
    private static final int MODE_BTN_Y = 24;
    private static final int MODE_BTN_H = 14;
    private static final int FILTER_PANEL_X = 6;
    private static final int FILTER_PANEL_Y = 42;
    private static final int FILTER_PANEL_W = 66;
    private static final int FILTER_PANEL_H = 72;
    private static final int FILTER_GRID_X = 12;
    private static final int FILTER_GRID_Y = 55;
    private static final int INFO_PANEL_X = 76;
    private static final int INFO_PANEL_Y = 42;
    private static final int INFO_PANEL_W = 142;
    private static final int INFO_PANEL_H = 72;

    private @Nullable MachineGateTelemetryPayload telemetry;
    private final FlatButton[] modeButtons = new FlatButton[4];
    private @Nullable FlatButton filterModeButton;
    private @Nullable FlatButton feBridgeButton;

    public MachineGateScreen(MachineGateMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title, MachineGateMenu.IMAGE_WIDTH, MachineGateMenu.IMAGE_HEIGHT);
    }

    @Override
    protected void init() {
        super.init();
        int btnW = 51;
        int startX = this.leftPos + 6;
        String[] labels = {
                I18n.get("beyondstorage.ui.gate.mode_importer"),
                I18n.get("beyondstorage.ui.gate.mode_exporter"),
                I18n.get("beyondstorage.ui.gate.mode_crafting"),
                I18n.get("beyondstorage.ui.gate.mode_subnet")
        };
        for (int i = 0; i < 4; i++) {
            final byte mode = (byte) i;
            this.modeButtons[i] = addRenderableWidget(new FlatButton(
                    startX + i * (btnW + 2),
                    this.topPos + MODE_BTN_Y,
                    btnW,
                    MODE_BTN_H,
                    Component.literal(labels[i]),
                    () -> sendAction(MachineGateActionPayload.ACTION_SET_MODE, mode, false)
            ));
        }

        // Filter mode toggle button (WHITELIST / BLACKLIST (ALL)) in right info panel top row
        this.filterModeButton = addRenderableWidget(new FlatButton(
                this.leftPos + INFO_PANEL_X + 60,
                this.topPos + INFO_PANEL_Y + 3,
                76,
                12,
                Component.literal(I18n.get("beyondstorage.ui.gate.filter_whitelist")),
                () -> sendAction(MachineGateActionPayload.ACTION_TOGGLE_FILTER_MODE, 0, false)
        ));

        // Priority adjustment buttons (-10, -1, +1, +10)
        int py = this.topPos + INFO_PANEL_Y + 18;
        int px = this.leftPos + INFO_PANEL_X + 6;
        addRenderableWidget(new FlatButton(px, py, 24, 13, Component.literal("-10"),
                () -> sendAction(MachineGateActionPayload.ACTION_ADJUST_PRIORITY, -10, false)));
        addRenderableWidget(new FlatButton(px + 26, py, 20, 13, Component.literal("-1"),
                () -> sendAction(MachineGateActionPayload.ACTION_ADJUST_PRIORITY, -1, false)));
        addRenderableWidget(new FlatButton(px + 84, py, 20, 13, Component.literal("+1"),
                () -> sendAction(MachineGateActionPayload.ACTION_ADJUST_PRIORITY, 1, false)));
        addRenderableWidget(new FlatButton(px + 106, py, 24, 13, Component.literal("+10"),
                () -> sendAction(MachineGateActionPayload.ACTION_ADJUST_PRIORITY, 10, false)));

        this.feBridgeButton = addRenderableWidget(new FlatButton(
                this.leftPos + INFO_PANEL_X + 6,
                this.topPos + INFO_PANEL_Y + 54,
                INFO_PANEL_W - 12,
                13,
                Component.literal(I18n.get("beyondstorage.ui.gate.fe_bridge_off")),
                () -> sendAction(MachineGateActionPayload.ACTION_TOGGLE_FE_BRIDGE, 0, false)
        ));

        MachineGateTelemetryPayload cached = ClientPayloadHandlers.consumeCachedGateTelemetry(
                this.menu.getGatePos(), this.menu.getSideIndex()
        );
        if (cached != null) {
            applyTelemetry(cached);
        } else {
            refreshButtons();
        }
    }

    @Override
    public void removed() {
        ClientPayloadHandlers.clearGateCache(this.menu.getGatePos(), this.menu.getSideIndex());
        super.removed();
    }

    public void applyTelemetry(MachineGateTelemetryPayload payload) {
        this.telemetry = payload;
        refreshButtons();
    }

    private void refreshButtons() {
        byte mode = (this.telemetry != null) ? this.telemetry.mode() : GateMode.IMPORTER;
        byte filterMode = (this.telemetry != null) ? this.telemetry.filterMode() : GateConfigComponent.FILTER_MODE_WHITELIST;
        for (int i = 0; i < 4; i++) {
            if (this.modeButtons[i] != null) {
                this.modeButtons[i].setToggled(mode == i);
            }
        }
        if (this.filterModeButton != null) {
            boolean blacklist = (filterMode == GateConfigComponent.FILTER_MODE_BLACKLIST);
            this.filterModeButton.setToggled(true);
            this.filterModeButton.setAccentColor(blacklist ? UiTokens.STATUS_AMBER : UiTokens.ACCENT_CYAN);
            this.filterModeButton.setMessage(Component.literal(I18n.get(
                    blacklist ? "beyondstorage.ui.gate.filter_blacklist" : "beyondstorage.ui.gate.filter_whitelist"
            )));
        }
        if (this.feBridgeButton != null) {
            boolean showSubnet = (mode == GateMode.SUBNET_UPLINK);
            this.feBridgeButton.visible = showSubnet;
            this.feBridgeButton.active = showSubnet;
            if (showSubnet && this.telemetry != null) {
                this.feBridgeButton.setToggled(this.telemetry.feBridgeEnabled());
                this.feBridgeButton.setMessage(Component.literal(
                        I18n.get(this.telemetry.feBridgeEnabled()
                                ? "beyondstorage.ui.gate.fe_bridge_on"
                                : "beyondstorage.ui.gate.fe_bridge_off")
                ));
            }
        }
    }

    private void sendAction(byte action, int value, boolean clear) {
        ClientPacketDistributor.sendToServer(new MachineGateActionPayload(
                this.menu.getGatePos(), this.menu.getSideIndex(), action, value, clear
        ));
    }

    private int hoveredFilterSlot(double mouseX, double mouseY) {
        for (int i = 0; i < GateConfigComponent.MAX_FILTERS; i++) {
            int col = i % 3;
            int row = i / 3;
            int sx = this.leftPos + FILTER_GRID_X + col * 18;
            int sy = this.topPos + FILTER_GRID_Y + row * 18;
            if (mouseX >= sx && mouseX < sx + 18 && mouseY >= sy && mouseY < sy + 18) {
                return i;
            }
        }
        return -1;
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
        String title = I18n.get("beyondstorage.ui.gate.title");
        g.text(this.font, title, x + 6, y + 6, UiTokens.TEXT_PRIMARY, false);
        long netId = (this.telemetry != null) ? this.telemetry.networkId() : 0L;
        if (netId > 0L) {
            g.text(this.font, " · #" + netId, x + 6 + this.font.width(title), y + 6, UiTokens.ACCENT_CYAN, false);
        }

        // Status Badge
        byte status = (this.telemetry != null) ? this.telemetry.gateStatus() : MachineGateStatus.OFFLINE.code();
        String badgeText;
        int badgeColor;
        if (netId <= 0L) {
            badgeText = I18n.get("beyondstorage.ui.gate.badge_offline");
            badgeColor = UiTokens.STATUS_CRIMSON;
        } else if (status == MachineGateStatus.NO_PORT.code()) {
            badgeText = I18n.get("beyondstorage.ui.gate.badge_no_port");
            badgeColor = UiTokens.STATUS_CRIMSON;
        } else if (status == MachineGateStatus.PAUSED.code()) {
            badgeText = I18n.get("beyondstorage.ui.gate.badge_paused");
            badgeColor = UiTokens.STATUS_AMBER;
        } else {
            badgeText = I18n.get("beyondstorage.ui.gate.badge_loaded");
            badgeColor = UiTokens.STATUS_EMERALD;
        }
        StatusBadge.drawRight(g, this.font, x + this.imageWidth - 6, y + 4, badgeText, badgeColor);

        // Left: 3x3 Phantom Filter Panel
        SharpPanel.drawPanel(g, x + FILTER_PANEL_X, y + FILTER_PANEL_Y, FILTER_PANEL_W, FILTER_PANEL_H);
        g.text(this.font, I18n.get("beyondstorage.ui.gate.section_filter"),
                x + FILTER_PANEL_X + 5, y + FILTER_PANEL_Y + 3, UiTokens.TEXT_SECONDARY, false);

        int hoveredFilter = hoveredFilterSlot(mouseX, mouseY);
        for (int i = 0; i < GateConfigComponent.MAX_FILTERS; i++) {
            int col = i % 3;
            int row = i / 3;
            int sx = x + FILTER_GRID_X + col * 18;
            int sy = y + FILTER_GRID_Y + row * 18;
            SharpPanel.drawSlotFrame(g, sx + 1, sy + 1);
            if (i == hoveredFilter) {
                g.outline(sx, sy, 18, 18, UiTokens.ACCENT_CYAN);
            }
            if (this.telemetry != null) {
                Optional<Identifier> opt = this.telemetry.filterSlots().get(i);
                if (opt.isPresent()) {
                    renderFilterIcon(g, opt.get(), sx + 1, sy + 1);
                }
            }
        }

        // Right: Priority & Target Info Panel
        SharpPanel.drawPanel(g, x + INFO_PANEL_X, y + INFO_PANEL_Y, INFO_PANEL_W, INFO_PANEL_H);
        g.text(this.font, I18n.get("beyondstorage.ui.gate.section_priority"),
                x + INFO_PANEL_X + 6, y + INFO_PANEL_Y + 6, UiTokens.TEXT_SECONDARY, false);

        int prio = (this.telemetry != null) ? this.telemetry.priority() : 0;
        String prioStr = (prio > 0 ? "+" : "") + prio;
        int prioBoxX = x + INFO_PANEL_X + 54;
        int prioBoxY = y + INFO_PANEL_Y + 18;
        g.fill(prioBoxX, prioBoxY, prioBoxX + 34, prioBoxY + 13, UiTokens.SLOT_SURFACE);
        g.outline(prioBoxX, prioBoxY, 34, 13, UiTokens.BORDER_LINE);
        int pw = this.font.width(prioStr);
        g.text(this.font, prioStr, prioBoxX + (34 - pw) / 2, prioBoxY + 3, UiTokens.ACCENT_CYAN, false);

        String targetLine = I18n.get("beyondstorage.ui.gate.target_face",
                this.telemetry != null ? this.telemetry.targetFaceName() : "NORTH");
        g.text(this.font, targetLine, x + INFO_PANEL_X + 6, y + INFO_PANEL_Y + 35, UiTokens.TEXT_SECONDARY, false);
        String targetName = (this.telemetry != null) ? this.telemetry.targetBlockName() : "—";
        g.text(this.font, clipToWidth(targetName, INFO_PANEL_W - 12),
                x + INFO_PANEL_X + 6, y + INFO_PANEL_Y + 45, UiTokens.TEXT_PRIMARY, false);

        if (this.telemetry != null && this.telemetry.mode() == GateMode.SUBNET_UPLINK && this.telemetry.linkedSubnetId() > 0L) {
            String linkText = "SUBNET #" + this.telemetry.linkedSubnetId()
                    + (this.telemetry.routerPresent() ? " [RTR]" : " [NO RTR]");
            int lw = this.font.width(linkText);
            g.text(this.font, linkText, x + INFO_PANEL_X + INFO_PANEL_W - 6 - lw, y + INFO_PANEL_Y + 35,
                    this.telemetry.routerPresent() ? UiTokens.STATUS_EMERALD : UiTokens.STATUS_AMBER, false);
        }

        // Player Inventory panel + 36 sharp slots
        SharpPanel.drawPanel(g, x + 21, y + 117, 182, 79);
        for (Slot slot : this.menu.slots) {
            SharpPanel.drawSlotFrame(g, x + slot.x, y + slot.y);
        }
    }

    private void renderFilterIcon(GuiGraphicsExtractor g, Identifier id, int x, int y) {
        if (BuiltInRegistries.ITEM.containsKey(id)) {
            Item item = BuiltInRegistries.ITEM.getValue(id);
            if (item != Items.AIR) {
                g.fakeItem(new ItemStack(item), x, y);
                return;
            }
        }
        if (BuiltInRegistries.FLUID.containsKey(id)) {
            Fluid fluid = BuiltInRegistries.FLUID.getValue(id);
            Item bucket = fluid.getBucket();
            if (bucket != Items.AIR) {
                g.fakeItem(new ItemStack(bucket), x, y);
                g.text(this.font, "mB", x + 1, y + 9, UiTokens.ACCENT_CYAN, false);
                return;
            }
        }
        g.fill(x + 2, y + 2, x + 14, y + 14, UiTokens.BORDER_LINE);
    }

    @Override
    protected void extractTooltip(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (this.filterModeButton != null && this.filterModeButton.isHovered()) {
            byte filterMode = (this.telemetry != null)
                    ? this.telemetry.filterMode()
                    : GateConfigComponent.FILTER_MODE_WHITELIST;
            boolean blacklist = (filterMode == GateConfigComponent.FILTER_MODE_BLACKLIST);
            g.setComponentTooltipForNextFrame(this.font, List.of(
                    Component.translatable(blacklist
                            ? "beyondstorage.ui.gate.filter_blacklist_tooltip"
                            : "beyondstorage.ui.gate.filter_whitelist_tooltip")
                            .withColor(blacklist ? UiTokens.STATUS_AMBER : UiTokens.ACCENT_CYAN)
            ), mouseX, mouseY);
            return;
        }
        int hoveredFilter = hoveredFilterSlot(mouseX, mouseY);
        if (hoveredFilter >= 0 && this.telemetry != null) {
            Optional<Identifier> opt = this.telemetry.filterSlots().get(hoveredFilter);
            if (opt.isPresent()) {
                g.setComponentTooltipForNextFrame(this.font, List.of(
                        Component.literal(opt.get().toString()).withColor(UiTokens.ACCENT_CYAN),
                        Component.translatable("beyondstorage.ui.gate.filter_clear_hint").withColor(UiTokens.TEXT_SECONDARY)
                ), mouseX, mouseY);
                return;
            }
            g.setComponentTooltipForNextFrame(this.font, List.of(
                    Component.translatable("beyondstorage.ui.gate.filter_set_hint").withColor(UiTokens.TEXT_SECONDARY)
            ), mouseX, mouseY);
            return;
        }
        super.extractTooltip(g, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int filterIdx = hoveredFilterSlot(event.x(), event.y());
        if (filterIdx >= 0) {
            boolean clear = (event.button() == 1);
            sendAction(MachineGateActionPayload.ACTION_CLICK_FILTER_SLOT, filterIdx, clear);
            return true;
        }
        return super.mouseClicked(event, doubleClick);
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
}
