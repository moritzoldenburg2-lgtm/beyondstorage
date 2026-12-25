package de.mts.beyondstorage.neoforge.client.screen;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.crafting.JobStatus;
import de.mts.beyondstorage.core.rack.CoolingMode;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.neoforge.client.network.ClientPayloadHandlers;
import de.mts.beyondstorage.neoforge.client.ui.FlatButton;
import de.mts.beyondstorage.neoforge.client.ui.SharpPanel;
import de.mts.beyondstorage.neoforge.client.ui.StatusBadge;
import de.mts.beyondstorage.neoforge.client.ui.TelemetryBar;
import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.menu.TerminalAccessContext;
import de.mts.beyondstorage.neoforge.menu.TerminalMenu;
import de.mts.beyondstorage.neoforge.network.TerminalActionPayload;
import de.mts.beyondstorage.neoforge.network.TerminalSnapshotPayload;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Unified 3-tab industrial screen for {@code terminal}, 1U {@code rack_terminal} KVM console,
 * and wireless {@code network_tablet} ({@code STORAGE}, {@code CRAFTING}, {@code NETWORK INFO}).
 */
public final class TerminalScreen extends AbstractContainerScreen<TerminalMenu> {
    private static final int TAB_Y = 23;
    private static final int TAB_H = 14;
    private static final int GRID_X = 16;
    private static final int GRID_Y = 58;
    private static final int GRID_COLS = 9;
    private static final int GRID_ROWS = 5;
    private static final int CELL_SIZE = 18;
    private static final int SIDEBAR_X = 188;
    private static final int SIDEBAR_Y = 40;
    private static final int SIDEBAR_W = 164;

    private static final int FILTER_ALL = 0;
    private static final int FILTER_ITEMS = 1;
    private static final int FILTER_FLUIDS = 2;

    private @Nullable TerminalSnapshotPayload snapshot;
    private final List<CachedStockItem> filteredStock = new ArrayList<>();
    private int scrollRow;
    private int rackScrollRow;
    private int filterKind = FILTER_ALL;
    private boolean sortByName;
    private String lastSearch = "";

    private final FlatButton[] tabButtons = new FlatButton[3];
    private @Nullable EditBox searchBox;
    private @Nullable FlatButton filterButton;
    private @Nullable FlatButton sortButton;
    private @Nullable FlatButton clearCraftButton;

    public TerminalScreen(TerminalMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title, TerminalMenu.IMAGE_WIDTH, TerminalMenu.IMAGE_HEIGHT);
    }

    @Override
    protected void init() {
        super.init();
        int x = this.leftPos;
        int y = this.topPos;

        String[] tabLabels = {
                I18n.get("beyondstorage.ui.terminal.tab_storage"),
                I18n.get("beyondstorage.ui.terminal.tab_crafting"),
                I18n.get("beyondstorage.ui.terminal.tab_network")
        };
        for (int i = 0; i < 3; i++) {
            final int tabIdx = i;
            this.tabButtons[i] = addRenderableWidget(new FlatButton(
                    x + 8 + i * 78,
                    y + TAB_Y,
                    75,
                    TAB_H,
                    Component.literal(tabLabels[i]),
                    () -> selectTab(tabIdx)
            ));
        }

        // Tab 1 toolbar widgets
        this.searchBox = addRenderableWidget(new EditBox(
                this.font, x + 13, y + 42, 104, 12,
                Component.translatable("beyondstorage.ui.terminal.search_hint")
        ));
        this.searchBox.setMaxLength(64);
        this.searchBox.setBordered(true);
        this.searchBox.setTextColor(UiTokens.TEXT_PRIMARY);
        this.searchBox.setHint(Component.translatable("beyondstorage.ui.terminal.search_hint").withColor(UiTokens.TEXT_SECONDARY));
        this.searchBox.setValue(this.lastSearch);
        this.searchBox.setResponder(text -> {
            this.lastSearch = text;
            this.scrollRow = 0;
            rebuildFilteredStock();
        });

        this.filterButton = addRenderableWidget(new FlatButton(
                x + 119, y + 42, 29, 12,
                Component.literal(filterLabel()),
                () -> {
                    this.filterKind = (this.filterKind + 1) % 3;
                    this.scrollRow = 0;
                    if (this.filterButton != null) {
                        this.filterButton.setMessage(Component.literal(filterLabel()));
                    }
                    rebuildFilteredStock();
                }
        ));

        this.sortButton = addRenderableWidget(new FlatButton(
                x + 150, y + 42, 29, 12,
                Component.literal(sortLabel()),
                () -> {
                    this.sortByName = !this.sortByName;
                    if (this.sortButton != null) {
                        this.sortButton.setMessage(Component.literal(sortLabel()));
                    }
                    rebuildFilteredStock();
                }
        ));

        // Tab 2 [CLEAR] button
        this.clearCraftButton = addRenderableWidget(new FlatButton(
                x + TerminalMenu.CRAFT_GRID_X,
                y + TerminalMenu.CRAFT_GRID_Y + 58,
                54,
                12,
                Component.literal(I18n.get("beyondstorage.ui.terminal.btn_clear")),
                () -> ClientPacketDistributor.sendToServer(new TerminalActionPayload(
                        TerminalActionPayload.ACTION_CLEAR_CRAFT_GRID, 0L, (byte) 0))
        ));

        TerminalSnapshotPayload cached = ClientPayloadHandlers.consumeCachedTerminalSnapshot();
        if (cached != null) {
            applySnapshot(cached);
        }
        refreshTabWidgetVisibility();
    }

    @Override
    public void removed() {
        ClientPayloadHandlers.clearTerminalCache();
        super.removed();
    }

    public void applySnapshot(TerminalSnapshotPayload payload) {
        this.snapshot = payload;
        rebuildFilteredStock();
    }

    private void selectTab(int tabIdx) {
        this.menu.setActiveTabClient(tabIdx);
        ClientPacketDistributor.sendToServer(new TerminalActionPayload(
                TerminalActionPayload.ACTION_SET_TAB, tabIdx, (byte) 0
        ));
        refreshTabWidgetVisibility();
    }

    private void refreshTabWidgetVisibility() {
        int tab = this.menu.getActiveTab();
        for (int i = 0; i < 3; i++) {
            if (this.tabButtons[i] != null) {
                this.tabButtons[i].setToggled(tab == i);
            }
        }
        boolean isStorage = (tab == TerminalMenu.TAB_STORAGE);
        boolean isCrafting = (tab == TerminalMenu.TAB_CRAFTING);
        if (this.searchBox != null) {
            this.searchBox.visible = isStorage;
            this.searchBox.active = isStorage;
            if (!isStorage) {
                this.searchBox.setFocused(false);
            }
        }
        if (this.filterButton != null) {
            this.filterButton.visible = isStorage;
            this.filterButton.active = isStorage;
        }
        if (this.sortButton != null) {
            this.sortButton.visible = isStorage;
            this.sortButton.active = isStorage;
        }
        if (this.clearCraftButton != null) {
            this.clearCraftButton.visible = isCrafting;
            this.clearCraftButton.active = isCrafting;
        }
    }

    private String filterLabel() {
        return switch (this.filterKind) {
            case FILTER_ITEMS -> I18n.get("beyondstorage.ui.terminal.filter_items");
            case FILTER_FLUIDS -> I18n.get("beyondstorage.ui.terminal.filter_fluids");
            default -> I18n.get("beyondstorage.ui.terminal.filter_all");
        };
    }

    private String sortLabel() {
        return I18n.get(this.sortByName
                ? "beyondstorage.ui.terminal.sort_name"
                : "beyondstorage.ui.terminal.sort_amount");
    }

    private void rebuildFilteredStock() {
        this.filteredStock.clear();
        if (this.snapshot == null) {
            return;
        }
        String query = (this.lastSearch == null) ? "" : this.lastSearch.trim().toLowerCase(Locale.ROOT);
        String modFilter = query.startsWith("@") ? query.substring(1) : null;

        for (TerminalSnapshotPayload.TerminalStockEntry entry : this.snapshot.stockEntries()) {
            if (this.filterKind == FILTER_ITEMS && entry.resourceKind() != ResourceKind.ITEM) {
                continue;
            }
            if (this.filterKind == FILTER_FLUIDS && entry.resourceKind() != ResourceKind.FLUID) {
                continue;
            }
            ItemStack renderStack = ItemStack.EMPTY;
            if (entry.itemTemplate().isPresent()) {
                renderStack = entry.itemTemplate().get().create();
            } else if (entry.resourceKind() == ResourceKind.FLUID && BuiltInRegistries.FLUID.containsKey(entry.registryId())) {
                Fluid fluid = BuiltInRegistries.FLUID.getValue(entry.registryId());
                Item bucket = fluid.getBucket();
                if (bucket != Items.AIR) {
                    renderStack = new ItemStack(bucket);
                }
            }
            if (!query.isEmpty()) {
                if (modFilter != null) {
                    if (!entry.registryId().getNamespace().toLowerCase(Locale.ROOT).contains(modFilter)) {
                        continue;
                    }
                } else {
                    String nameLower = entry.displayName().toLowerCase(Locale.ROOT);
                    String pathLower = entry.registryId().getPath().toLowerCase(Locale.ROOT);
                    String hoverLower = renderStack.isEmpty() ? "" : renderStack.getHoverName().getString().toLowerCase(Locale.ROOT);
                    if (!nameLower.contains(query) && !pathLower.contains(query) && !hoverLower.contains(query)) {
                        continue;
                    }
                }
            }
            String countLabel = (entry.resourceKind() == ResourceKind.FLUID)
                    ? formatShortFluid(entry.amount())
                    : UiNumberFormatter.formatCompact(entry.amount());
            this.filteredStock.add(new CachedStockItem(entry, renderStack, countLabel));
        }

        if (this.sortByName) {
            this.filteredStock.sort(Comparator.comparing(c -> c.entry.displayName().toLowerCase(Locale.ROOT)));
        } else {
            this.filteredStock.sort(Comparator.comparingLong((CachedStockItem c) -> c.entry.amount()).reversed()
                    .thenComparing(c -> c.entry.displayName().toLowerCase(Locale.ROOT)));
        }
        int maxScroll = Math.max(0, (this.filteredStock.size() + GRID_COLS - 1) / GRID_COLS - GRID_ROWS);
        this.scrollRow = Math.clamp(this.scrollRow, 0, maxScroll);
    }

    private static String formatShortFluid(long mb) {
        if (mb >= 1_000_000L) {
            return String.format(Locale.ROOT, "%.1fK B", mb / 1_000_000.0);
        }
        if (mb >= 1_000L) {
            return String.format(Locale.ROOT, "%.0fB", mb / 1_000.0);
        }
        return mb + "mB";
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

        TerminalAccessContext ctx = this.menu.getAccessContext();
        String title = switch (ctx.accessMode()) {
            case TerminalAccessContext.MODE_RACK_TERMINAL -> I18n.get("beyondstorage.ui.terminal.title_kvm");
            case TerminalAccessContext.MODE_TABLET -> I18n.get("beyondstorage.ui.terminal.title_tablet");
            default -> I18n.get("beyondstorage.ui.terminal.title");
        };
        g.text(this.font, title, x + 8, y + 6, UiTokens.TEXT_PRIMARY, false);

        long netId = (this.snapshot != null) ? this.snapshot.networkId() : 0L;
        String netLabel = (netId > 0L) ? " · NET #" + netId : " · OFFLINE";
        g.text(this.font, netLabel, x + 8 + this.font.width(title), y + 6,
                netId > 0L ? UiTokens.ACCENT_CYAN : UiTokens.STATUS_CRIMSON, false);

        // Right header badges
        int rightEdge = x + this.imageWidth - 6;
        if (this.snapshot != null) {
            if (this.snapshot.accessMode() == TerminalAccessContext.MODE_TABLET && this.snapshot.apRangeChunks() > 0) {
                String apBadge = "AP: " + this.snapshot.apDistanceChunks() + "/" + this.snapshot.apRangeChunks() + " CH";
                rightEdge -= StatusBadge.drawRight(g, this.font, rightEdge, y + 4, apBadge, UiTokens.ACCENT_CYAN) + 4;
            }
            if (!this.snapshot.powered() || netId <= 0L) {
                StatusBadge.drawRight(g, this.font, rightEdge, y + 4,
                        I18n.get("beyondstorage.ui.rack.badge_unpowered"), UiTokens.STATUS_CRIMSON);
            } else if (this.snapshot.hasPortDeficit()) {
                StatusBadge.drawRight(g, this.font, rightEdge, y + 4,
                        I18n.get("beyondstorage.ui.rack.badge_port_deficit"), UiTokens.STATUS_CRIMSON);
            } else {
                StatusBadge.drawRight(g, this.font, rightEdge, y + 4,
                        I18n.get("beyondstorage.ui.ap.status_online"), UiTokens.STATUS_EMERALD);
            }
        }

        int tab = this.menu.getActiveTab();
        if (tab == TerminalMenu.TAB_STORAGE) {
            drawStorageTab(g, x, y, mouseX, mouseY);
        } else if (tab == TerminalMenu.TAB_CRAFTING) {
            drawCraftingTab(g, x, y, mouseX, mouseY);
        } else {
            drawNetworkInfoTab(g, x, y);
        }

        // Player inventory panel (Tabs 1 & 2)
        if (tab != TerminalMenu.TAB_NETWORK_INFO) {
            SharpPanel.drawPanel(g, x + 11, y + 157, 170, 81);
            for (Slot slot : this.menu.slots) {
                if (slot.isActive() && slot.index >= TerminalMenu.PLAYER_INV_START) {
                    SharpPanel.drawSlotFrame(g, x + slot.x, y + slot.y);
                }
            }
        }
    }

    private void drawStorageTab(GuiGraphicsExtractor g, int x, int y, int mouseX, int mouseY) {
        // Stock 9x5 grid panel
        SharpPanel.drawPanel(g, x + 11, y + 40, 170, 113);
        int hoveredCell = hoveredStockCell(mouseX, mouseY);
        int startIndex = this.scrollRow * GRID_COLS;

        for (int row = 0; row < GRID_ROWS; row++) {
            for (int col = 0; col < GRID_COLS; col++) {
                int cx = x + GRID_X + col * CELL_SIZE;
                int cy = y + GRID_Y + row * CELL_SIZE;
                int idx = startIndex + row * GRID_COLS + col;
                SharpPanel.drawSlotFrame(g, cx + 1, cy + 1);
                if (idx == hoveredCell) {
                    g.outline(cx, cy, CELL_SIZE, CELL_SIZE, UiTokens.ACCENT_CYAN);
                }
                if (idx < this.filteredStock.size()) {
                    CachedStockItem item = this.filteredStock.get(idx);
                    if (!item.renderStack.isEmpty()) {
                        g.fakeItem(item.renderStack, cx + 1, cy + 1);
                    } else {
                        g.fill(cx + 3, cy + 3, cx + 15, cy + 15, UiTokens.BORDER_LINE);
                    }
                    // Compact right-aligned count overlay (half-scale visual readability)
                    int w = this.font.width(item.countLabel);
                    g.text(this.font, item.countLabel, cx + 17 - Math.min(w, 16), cy + 10,
                            item.entry.resourceKind() == ResourceKind.FLUID ? UiTokens.ACCENT_CYAN : UiTokens.TEXT_PRIMARY,
                            true);
                }
            }
        }

        // Right sidebar: storage bars & bandwidth
        SharpPanel.drawPanel(g, x + SIDEBAR_X, y + SIDEBAR_Y, SIDEBAR_W, 198);
        g.text(this.font, I18n.get("beyondstorage.ui.terminal.storage_stats"),
                x + SIDEBAR_X + 6, y + SIDEBAR_Y + 6, UiTokens.ACCENT_CYAN, false);

        if (this.snapshot != null) {
            long iUsed = this.snapshot.itemUsed();
            long iCap = Math.max(1L, this.snapshot.itemCapacity());
            double iRatio = (this.snapshot.itemCapacity() > 0L) ? (double) iUsed / iCap : 0.0;
            g.text(this.font, "ITEMS", x + SIDEBAR_X + 6, y + SIDEBAR_Y + 22, UiTokens.TEXT_SECONDARY, false);
            String iText = UiNumberFormatter.formatCompact(iUsed) + " / " + UiNumberFormatter.formatCompact(this.snapshot.itemCapacity());
            g.text(this.font, iText, x + SIDEBAR_X + SIDEBAR_W - 6 - this.font.width(iText),
                    y + SIDEBAR_Y + 22, UiTokens.TEXT_PRIMARY, false);
            TelemetryBar.drawSimple(g, x + SIDEBAR_X + 6, y + SIDEBAR_Y + 32, SIDEBAR_W - 12, 8, iRatio,
                    iRatio > 0.9 ? UiTokens.STATUS_CRIMSON : (iRatio > 0.8 ? UiTokens.STATUS_AMBER : UiTokens.ACCENT_CYAN));

            long fUsed = this.snapshot.fluidUsed();
            long fCap = Math.max(1L, this.snapshot.fluidCapacity());
            double fRatio = (this.snapshot.fluidCapacity() > 0L) ? (double) fUsed / fCap : 0.0;
            g.text(this.font, "FLUIDS", x + SIDEBAR_X + 6, y + SIDEBAR_Y + 48, UiTokens.TEXT_SECONDARY, false);
            String fText = UiNumberFormatter.formatBucketsFromMb(fUsed) + " / " + UiNumberFormatter.formatBucketsFromMb(this.snapshot.fluidCapacity());
            g.text(this.font, fText, x + SIDEBAR_X + SIDEBAR_W - 6 - this.font.width(fText),
                    y + SIDEBAR_Y + 48, UiTokens.TEXT_PRIMARY, false);
            TelemetryBar.drawSimple(g, x + SIDEBAR_X + 6, y + SIDEBAR_Y + 58, SIDEBAR_W - 12, 8, fRatio,
                    fRatio > 0.9 ? UiTokens.STATUS_CRIMSON : (fRatio > 0.8 ? UiTokens.STATUS_AMBER : UiTokens.STATUS_EMERALD));

            long bwUsed = this.snapshot.usedBwSubUnits() / CoreConstants.SUB_UNITS_PER_BW;
            g.text(this.font, "BANDWIDTH", x + SIDEBAR_X + 6, y + SIDEBAR_Y + 76, UiTokens.TEXT_SECONDARY, false);
            String bwText = UiNumberFormatter.formatCompact(bwUsed) + " / " + UiNumberFormatter.formatCompact(this.snapshot.totalBwPerTick()) + " BW/t";
            g.text(this.font, bwText, x + SIDEBAR_X + SIDEBAR_W - 6 - this.font.width(bwText),
                    y + SIDEBAR_Y + 76, UiTokens.ACCENT_CYAN, false);

            g.text(this.font, "DRIVES", x + SIDEBAR_X + 6, y + SIDEBAR_Y + 90, UiTokens.TEXT_SECONDARY, false);
            String drvText = String.valueOf(this.snapshot.mountedDriveCount());
            g.text(this.font, drvText, x + SIDEBAR_X + SIDEBAR_W - 6 - this.font.width(drvText),
                    y + SIDEBAR_Y + 90, UiTokens.TEXT_PRIMARY, false);

            g.text(this.font, "ENTRIES", x + SIDEBAR_X + 6, y + SIDEBAR_Y + 104, UiTokens.TEXT_SECONDARY, false);
            String entText = String.valueOf(this.filteredStock.size());
            g.text(this.font, entText, x + SIDEBAR_X + SIDEBAR_W - 6 - this.font.width(entText),
                    y + SIDEBAR_Y + 104, UiTokens.TEXT_PRIMARY, false);

            if (!this.snapshot.online()) {
                g.text(this.font, I18n.get("beyondstorage.ui.terminal.warning_offline"),
                        x + SIDEBAR_X + 6, y + SIDEBAR_Y + 128, UiTokens.STATUS_CRIMSON, false);
            } else if (iRatio >= 1.0 && this.snapshot.itemCapacity() > 0L) {
                g.text(this.font, I18n.get("beyondstorage.ui.terminal.warning_full"),
                        x + SIDEBAR_X + 6, y + SIDEBAR_Y + 128, UiTokens.STATUS_AMBER, false);
            }
        }
        g.text(this.font, I18n.get("beyondstorage.ui.terminal.hint_lmb"),
                x + SIDEBAR_X + 6, y + SIDEBAR_Y + 168, UiTokens.TEXT_SECONDARY, false);
        g.text(this.font, I18n.get("beyondstorage.ui.terminal.hint_rmb"),
                x + SIDEBAR_X + 6, y + SIDEBAR_Y + 180, UiTokens.TEXT_SECONDARY, false);
    }

    private void drawCraftingTab(GuiGraphicsExtractor g, int x, int y, int mouseX, int mouseY) {
        SharpPanel.drawPanel(g, x + 11, y + 40, 170, 113);
        g.text(this.font, I18n.get("beyondstorage.ui.terminal.crafting_grid"),
                x + 24, y + 45, UiTokens.ACCENT_CYAN, false);

        for (Slot slot : this.menu.slots) {
            if (slot.isActive() && slot.index < TerminalMenu.PLAYER_INV_START) {
                SharpPanel.drawSlotFrame(g, x + slot.x, y + slot.y);
            }
        }
        g.text(this.font, "→", x + 88, y + TerminalMenu.CRAFT_RESULT_Y + 4, UiTokens.ACCENT_CYAN, false);

        // Right sidebar: Compute bars + Active jobs
        SharpPanel.drawPanel(g, x + SIDEBAR_X, y + SIDEBAR_Y, SIDEBAR_W, 198);
        g.text(this.font, I18n.get("beyondstorage.ui.terminal.compute_pool"),
                x + SIDEBAR_X + 6, y + SIDEBAR_Y + 6, UiTokens.ACCENT_CYAN, false);

        if (this.snapshot != null) {
            int allocCpu = this.snapshot.allocatedHcCores() + this.snapshot.allocatedMcCores();
            int totalCpu = this.snapshot.totalHcCores() + this.snapshot.totalMcCores();
            String cpuText = allocCpu + "/" + totalCpu + " (" + this.snapshot.totalHcCores() + "H/" + this.snapshot.totalMcCores() + "M)";
            g.text(this.font, "CPU", x + SIDEBAR_X + 6, y + SIDEBAR_Y + 20, UiTokens.TEXT_SECONDARY, false);
            g.text(this.font, cpuText, x + SIDEBAR_X + SIDEBAR_W - 6 - this.font.width(cpuText),
                    y + SIDEBAR_Y + 20, UiTokens.TEXT_PRIMARY, false);
            TelemetryBar.drawSimple(g, x + SIDEBAR_X + 6, y + SIDEBAR_Y + 30, SIDEBAR_W - 12, 7,
                    totalCpu > 0 ? (double) allocCpu / totalCpu : 0.0, UiTokens.ACCENT_CYAN);

            long usedRam = this.snapshot.activePlanRamMb() + this.snapshot.pinnedPlanRamMb() + this.snapshot.loadedKernelRamMb();
            long totalRam = this.snapshot.totalRamMb();
            String ramText = UiNumberFormatter.formatRamMb(usedRam) + " / " + UiNumberFormatter.formatRamMb(totalRam);
            g.text(this.font, "RAM", x + SIDEBAR_X + 6, y + SIDEBAR_Y + 43, UiTokens.TEXT_SECONDARY, false);
            g.text(this.font, ramText, x + SIDEBAR_X + SIDEBAR_W - 6 - this.font.width(ramText),
                    y + SIDEBAR_Y + 43, UiTokens.TEXT_PRIMARY, false);
            TelemetryBar.drawSimple(g, x + SIDEBAR_X + 6, y + SIDEBAR_Y + 53, SIDEBAR_W - 12, 7,
                    totalRam > 0 ? (double) usedRam / totalRam : 0.0, UiTokens.STATUS_EMERALD);

            String gpuText = "×" + this.snapshot.gpuBatchMultiplier() + " · " + UiNumberFormatter.formatCompact(this.snapshot.effectiveGcuPerSec()) + " GCU/s";
            g.text(this.font, "GPU", x + SIDEBAR_X + 6, y + SIDEBAR_Y + 66, UiTokens.TEXT_SECONDARY, false);
            g.text(this.font, gpuText, x + SIDEBAR_X + SIDEBAR_W - 6 - this.font.width(gpuText),
                    y + SIDEBAR_Y + 66, UiTokens.ACCENT_CYAN, false);

            g.text(this.font, "PINNED", x + SIDEBAR_X + 6, y + SIDEBAR_Y + 79, UiTokens.TEXT_SECONDARY, false);
            String pinText = String.valueOf(this.snapshot.pinnedPlanCount());
            g.text(this.font, pinText, x + SIDEBAR_X + SIDEBAR_W - 6 - this.font.width(pinText),
                    y + SIDEBAR_Y + 79, UiTokens.TEXT_PRIMARY, false);

            g.horizontalLine(x + SIDEBAR_X + 4, x + SIDEBAR_X + SIDEBAR_W - 5, y + SIDEBAR_Y + 92, UiTokens.BORDER_LINE);
            g.text(this.font, I18n.get("beyondstorage.ui.terminal.active_jobs"),
                    x + SIDEBAR_X + 6, y + SIDEBAR_Y + 97, UiTokens.TEXT_SECONDARY, false);

            int jy = y + SIDEBAR_Y + 110;
            for (int i = 0; i < Math.min(4, this.snapshot.activeJobs().size()); i++) {
                TerminalSnapshotPayload.TerminalJobEntry job = this.snapshot.activeJobs().get(i);
                int sColor = switch (job.jobStatus()) {
                    case JobStatus.CHUNK_PAUSED, JobStatus.POWER_PAUSED -> UiTokens.STATUS_AMBER;
                    default -> UiTokens.ACCENT_CYAN;
                };
                String jName = clip(job.targetName(), 86);
                g.text(this.font, jName, x + SIDEBAR_X + 6, jy, UiTokens.TEXT_PRIMARY, false);
                g.text(this.font, job.completedAmount() + "/" + job.totalAmount(),
                        x + SIDEBAR_X + 6, jy + 9, sColor, false);
                int cancelX = x + SIDEBAR_X + SIDEBAR_W - 22;
                boolean hov = mouseX >= cancelX && mouseX < cancelX + 16 && mouseY >= jy && mouseY < jy + 12;
                g.fill(cancelX, jy, cancelX + 16, jy + 12, hov ? UiTokens.STATUS_CRIMSON : UiTokens.SLOT_SURFACE);
                g.outline(cancelX, jy, 16, 12, UiTokens.STATUS_CRIMSON);
                g.text(this.font, "X", cancelX + 5, jy + 2, hov ? UiTokens.TEXT_PRIMARY : UiTokens.STATUS_CRIMSON, false);
                jy += 21;
            }
            if (this.snapshot.activeJobs().isEmpty()) {
                g.text(this.font, I18n.get("beyondstorage.ui.terminal.no_jobs"),
                        x + SIDEBAR_X + 6, jy, UiTokens.TEXT_SECONDARY, false);
            }
        }
    }

    private void drawNetworkInfoTab(GuiGraphicsExtractor g, int x, int y) {
        // Left column: 4 sharp telemetry cards
        int cardX = x + 11;
        int cardW = 166;
        SharpPanel.drawPanel(g, cardX, y + 40, cardW, 48);
        SharpPanel.drawPanel(g, cardX, y + 92, cardW, 38);
        SharpPanel.drawPanel(g, cardX, y + 134, cardW, 56);
        SharpPanel.drawPanel(g, cardX, y + 194, cardW, 44);

        // Right column: Rack Health (scrollable, critical-first) + Subnets
        SharpPanel.drawPanel(g, x + 182, y + 40, 170, 134);
        SharpPanel.drawPanel(g, x + 182, y + 178, 170, 60);

        if (this.snapshot == null) {
            return;
        }

        // Card 1: Ports
        g.text(this.font, "PORTS", cardX + 6, y + 45, UiTokens.ACCENT_CYAN, false);
        String pVal = this.snapshot.totalPortsUsed() + " / " + this.snapshot.totalPortsProvided();
        g.text(this.font, pVal, cardX + cardW - 6 - this.font.width(pVal), y + 45,
                this.snapshot.hasPortDeficit() ? UiTokens.STATUS_CRIMSON : UiTokens.STATUS_EMERALD, false);
        g.text(this.font, "Racks " + this.snapshot.rackCount() + " · Link " + this.snapshot.rackLinkPorts()
                        + " · Srv " + this.snapshot.serverPorts(),
                cardX + 6, y + 58, UiTokens.TEXT_SECONDARY, false);
        g.text(this.font, "Gate " + this.snapshot.gateCount() + " · Term " + this.snapshot.terminalCount()
                        + " · AP " + this.snapshot.apCount() + " · Ext " + this.snapshot.extractorCount(),
                cardX + 6, y + 70, UiTokens.TEXT_SECONDARY, false);

        // Card 2: Bandwidth
        long bwUsed = this.snapshot.usedBwSubUnits() / CoreConstants.SUB_UNITS_PER_BW;
        g.text(this.font, "BANDWIDTH", cardX + 6, y + 97, UiTokens.ACCENT_CYAN, false);
        String bwVal = UiNumberFormatter.formatCompact(bwUsed) + " / " + UiNumberFormatter.formatCompact(this.snapshot.totalBwPerTick()) + " BW/t";
        g.text(this.font, bwVal, cardX + cardW - 6 - this.font.width(bwVal), y + 97, UiTokens.TEXT_PRIMARY, false);
        TelemetryBar.drawSimple(g, cardX + 6, y + 111, cardW - 12, 8,
                this.snapshot.totalBwPerTick() > 0L ? (double) bwUsed / this.snapshot.totalBwPerTick() : 0.0, UiTokens.ACCENT_CYAN);

        // Card 3: Power & UPS
        g.text(this.font, "POWER & UPS", cardX + 6, y + 139, UiTokens.ACCENT_CYAN, false);
        String feStatus = !this.snapshot.powered() ? "UNPOWERED" : (this.snapshot.upsDischarging() ? "UPS DRAIN" : "POWERED");
        int feColor = !this.snapshot.powered() ? UiTokens.STATUS_CRIMSON : (this.snapshot.upsDischarging() ? UiTokens.STATUS_AMBER : UiTokens.STATUS_EMERALD);
        g.text(this.font, feStatus, cardX + cardW - 6 - this.font.width(feStatus), y + 139, feColor, false);
        g.text(this.font, "Demand: " + UiNumberFormatter.formatCompact(this.snapshot.feDemand()) + " FE/t",
                cardX + 6, y + 152, UiTokens.TEXT_PRIMARY, false);
        g.text(this.font, "UPS: " + UiNumberFormatter.formatFePair(this.snapshot.upsStoredFe(), this.snapshot.upsCapacityFe()),
                cardX + 6, y + 163, UiTokens.TEXT_SECONDARY, false);
        g.text(this.font, "Autonomy: " + UiNumberFormatter.formatDurationTicks(this.snapshot.autonomyTicks()),
                cardX + 6, y + 174, UiTokens.ACCENT_CYAN, false);

        // Card 4: Storage
        g.text(this.font, "STORAGE (" + this.snapshot.mountedDriveCount() + " DRV)", cardX + 6, y + 199, UiTokens.ACCENT_CYAN, false);
        g.text(this.font, "Items: " + UiNumberFormatter.formatCompact(this.snapshot.itemUsed()) + " / " + UiNumberFormatter.formatCompact(this.snapshot.itemCapacity()),
                cardX + 6, y + 212, UiTokens.TEXT_PRIMARY, false);
        g.text(this.font, "Fluid: " + UiNumberFormatter.formatBucketsFromMb(this.snapshot.fluidUsed()) + " / " + UiNumberFormatter.formatBucketsFromMb(this.snapshot.fluidCapacity()),
                cardX + 6, y + 223, UiTokens.TEXT_SECONDARY, false);

        // Right top: Rack Health (sorted critical-first)
        g.text(this.font, I18n.get("beyondstorage.ui.terminal.rack_health"),
                x + 188, y + 45, UiTokens.ACCENT_CYAN, false);
        int ry = y + 58;
        List<TerminalSnapshotPayload.TerminalRackHealthEntry> racks = this.snapshot.rackHealth();
        int maxShown = 6;
        for (int i = this.rackScrollRow; i < Math.min(racks.size(), this.rackScrollRow + maxShown); i++) {
            TerminalSnapshotPayload.TerminalRackHealthEntry r = racks.get(i);
            int rColor = r.efficiencyPercent() < 100
                    ? UiTokens.STATUS_CRIMSON
                    : (r.coolingCapHu() > 0 && (long) r.currentHeatHu() * 100L > (long) r.coolingCapHu() * 80L
                    ? UiTokens.STATUS_AMBER
                    : UiTokens.STATUS_EMERALD);
            String cMode = switch (r.coolingMode()) {
                case CoolingMode.FLUID -> "FLUID";
                case CoolingMode.AIR -> "AIR";
                default -> "OFF";
            };
            String line1 = (r.anchorHost() ? "[HOST] " : "[FLW] ")
                    + "(" + r.pos().getX() + "," + r.pos().getY() + "," + r.pos().getZ() + ") "
                    + r.usedU() + "/16U";
            g.text(this.font, clip(line1, 158), x + 188, ry, UiTokens.TEXT_PRIMARY, false);
            String line2 = r.currentHeatHu() + "/" + r.coolingCapHu() + " HU · " + r.efficiencyPercent() + "% · " + cMode;
            g.text(this.font, clip(line2, 158), x + 188, ry + 9, rColor, false);
            ry += 19;
        }

        // Right bottom: Subnets
        g.text(this.font, I18n.get("beyondstorage.ui.terminal.subnets"),
                x + 188, y + 183, UiTokens.ACCENT_CYAN, false);
        int sy = y + 196;
        if (this.snapshot.subnets().isEmpty()) {
            g.text(this.font, I18n.get("beyondstorage.ui.terminal.no_subnets"),
                    x + 188, sy, UiTokens.TEXT_SECONDARY, false);
        } else {
            for (int i = 0; i < Math.min(4, this.snapshot.subnets().size()); i++) {
                TerminalSnapshotPayload.TerminalSubnetEntry s = this.snapshot.subnets().get(i);
                long bw = s.lastTransferredSubUnits() / CoreConstants.SUB_UNITS_PER_BW;
                String line = "NET #" + s.subNetworkId() + (s.feBridge() ? " [FE]" : "") + " · " + bw + " BW/t";
                g.text(this.font, clip(line, 158), x + 188, sy, UiTokens.TEXT_PRIMARY, false);
                sy += 10;
            }
        }
    }

    private int hoveredStockCell(double mouseX, double mouseY) {
        if (this.menu.getActiveTab() != TerminalMenu.TAB_STORAGE) {
            return -1;
        }
        int gx = this.leftPos + GRID_X;
        int gy = this.topPos + GRID_Y;
        if (mouseX < gx || mouseX >= gx + GRID_COLS * CELL_SIZE || mouseY < gy || mouseY >= gy + GRID_ROWS * CELL_SIZE) {
            return -1;
        }
        int col = (int) ((mouseX - gx) / CELL_SIZE);
        int row = (int) ((mouseY - gy) / CELL_SIZE);
        return (this.scrollRow + row) * GRID_COLS + col;
    }

    @Override
    protected void extractTooltip(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int idx = hoveredStockCell(mouseX, mouseY);
        if (idx >= 0 && idx < this.filteredStock.size()) {
            CachedStockItem item = this.filteredStock.get(idx);
            List<Component> lines = new ArrayList<>();
            if (!item.renderStack.isEmpty() && this.minecraft != null) {
                lines.addAll(Screen.getTooltipFromItem(this.minecraft, item.renderStack));
            } else {
                lines.add(Component.literal(item.entry.displayName()).withColor(UiTokens.TEXT_PRIMARY));
            }
            String storedLine = (item.entry.resourceKind() == ResourceKind.FLUID)
                    ? "Stored: " + UiNumberFormatter.formatThousands(item.entry.amount()) + " mB"
                    : "Stored: " + UiNumberFormatter.formatThousands(item.entry.amount());
            lines.add(Component.literal(storedLine).withColor(UiTokens.ACCENT_CYAN));
            lines.add(Component.literal(item.entry.registryId().toString()).withColor(UiTokens.TEXT_SECONDARY));
            g.setComponentTooltipForNextFrame(this.font, lines, mouseX, mouseY);
            return;
        }
        super.extractTooltip(g, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int tab = this.menu.getActiveTab();
        if (tab == TerminalMenu.TAB_STORAGE) {
            int gx = this.leftPos + GRID_X;
            int gy = this.topPos + GRID_Y;
            boolean insideGrid = event.x() >= gx && event.x() < gx + GRID_COLS * CELL_SIZE
                    && event.y() >= gy && event.y() < gy + GRID_ROWS * CELL_SIZE;
            if (insideGrid) {
                if (!this.menu.getCarried().isEmpty()) {
                    byte insertKind = (event.button() == 1)
                            ? TerminalActionPayload.INSERT_SINGLE
                            : TerminalActionPayload.INSERT_ALL;
                    ClientPacketDistributor.sendToServer(new TerminalActionPayload(
                            TerminalActionPayload.ACTION_INSERT_CARRIED, 0L, insertKind
                    ));
                    return true;
                }
                int idx = hoveredStockCell(event.x(), event.y());
                if (idx >= 0 && idx < this.filteredStock.size()) {
                    CachedStockItem item = this.filteredStock.get(idx);
                    if (item.entry.resourceKind() == ResourceKind.ITEM) {
                        byte clickKind;
                        if (event.button() == 0 && event.hasShiftDown()) {
                            clickKind = TerminalActionPayload.CLICK_SHIFT_TO_INVENTORY;
                        } else if (event.button() == 1) {
                            clickKind = TerminalActionPayload.CLICK_ONE_OR_HALF_TO_CURSOR;
                        } else {
                            clickKind = TerminalActionPayload.CLICK_FULL_STACK_TO_CURSOR;
                        }
                        ClientPacketDistributor.sendToServer(new TerminalActionPayload(
                                TerminalActionPayload.ACTION_EXTRACT_RESOURCE, item.entry.resourceKey(), clickKind
                        ));
                    }
                    return true;
                }
            }
        } else if (tab == TerminalMenu.TAB_CRAFTING && this.snapshot != null) {
            int jy = this.topPos + SIDEBAR_Y + 110;
            for (int i = 0; i < Math.min(4, this.snapshot.activeJobs().size()); i++) {
                int cancelX = this.leftPos + SIDEBAR_X + SIDEBAR_W - 22;
                if (event.x() >= cancelX && event.x() < cancelX + 16 && event.y() >= jy && event.y() < jy + 12) {
                    long jobId = this.snapshot.activeJobs().get(i).jobId();
                    ClientPacketDistributor.sendToServer(new TerminalActionPayload(
                            TerminalActionPayload.ACTION_CANCEL_CRAFT_JOB, jobId, (byte) 0
                    ));
                    return true;
                }
                jy += 21;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (this.menu.getActiveTab() == TerminalMenu.TAB_STORAGE) {
            int maxScroll = Math.max(0, (this.filteredStock.size() + GRID_COLS - 1) / GRID_COLS - GRID_ROWS);
            int delta = scrollY > 0 ? -1 : 1;
            this.scrollRow = Math.clamp(this.scrollRow + delta, 0, maxScroll);
            return true;
        }
        if (this.menu.getActiveTab() == TerminalMenu.TAB_NETWORK_INFO && this.snapshot != null) {
            int maxScroll = Math.max(0, this.snapshot.rackHealth().size() - 6);
            int delta = scrollY > 0 ? -1 : 1;
            this.rackScrollRow = Math.clamp(this.rackScrollRow + delta, 0, maxScroll);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (this.searchBox != null && this.searchBox.isFocused()) {
            if (event.isEscape()) {
                this.searchBox.setFocused(false);
                return true;
            }
            if (this.searchBox.keyPressed(event) || this.searchBox.canConsumeInput()) {
                return true;
            }
        }
        return super.keyPressed(event);
    }

    private String clip(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String ell = "…";
        int ew = this.font.width(ell);
        int end = text.length();
        while (end > 0 && this.font.width(text.substring(0, end)) + ew > maxWidth) {
            end--;
        }
        return (end == 0) ? ell : text.substring(0, end) + ell;
    }

    private record CachedStockItem(
            TerminalSnapshotPayload.TerminalStockEntry entry,
            ItemStack renderStack,
            String countLabel
    ) {
    }
}
