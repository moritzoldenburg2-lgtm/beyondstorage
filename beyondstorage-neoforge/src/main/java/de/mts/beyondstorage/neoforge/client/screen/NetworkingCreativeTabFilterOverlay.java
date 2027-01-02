package de.mts.beyondstorage.neoforge.client.screen;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.client.ui.desktop.BeyondDesktopTokens;
import de.mts.beyondstorage.neoforge.fabric.SwitchLinkCatalog;
import de.mts.beyondstorage.neoforge.registry.ModCreativeTabs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Side-docked BeyondOS Dark-Navy filter panel for the vanilla Creative Inventory, visible strictly
 * while {@link ModCreativeTabs#NETWORKING_TAB} is selected.
 *
 * <p>Always docked strictly to the left (or right on narrow screens) of the Creative GUI so it
 * never overlaps vanilla top/bottom Creative tab icons. Uses guarded reflection for
 * {@code CreativeModeInventoryScreen} internals, restores unfiltered items immediately when leaving
 * the tab or closing the screen, and performs zero heap allocations during render.</p>
 */
@EventBusSubscriber(modid = BeyondStorageMod.MOD_ID, value = Dist.CLIENT)
public final class NetworkingCreativeTabFilterOverlay {
    // Speed pill indices (2 cols x 3 rows).
    private static final int SPEED_ALL = 0;
    private static final int SPEED_1G_2G5 = 1;
    private static final int SPEED_10G = 2;
    private static final int SPEED_25G_40G = 3;
    private static final int SPEED_100G_200G = 4;
    private static final int SPEED_400G_800G = 5;
    private static final int SPEED_COUNT = 6;

    // Role pill indices (2 cols x 2 rows).
    private static final int ROLE_SWITCH = 0;
    private static final int ROLE_ROUTER = 1;
    private static final int ROLE_POE = 2;
    private static final int ROLE_INFRA = 3;
    private static final int ROLE_COUNT = 4;

    // Vendor pill indices (2 cols x 5 rows in full mode, stepper in compact height mode).
    private static final int VENDOR_COUNT = 10;

    // Layout constants.
    private static final int HEADER_H = 16;
    private static final int FOOTER_H = 14;
    private static final int PANEL_PAD_X = 4;
    private static final int COL_GAP = 2;
    private static final int COMPACT_HEIGHT_THRESHOLD = 196;
    private static final int MID_HEIGHT_THRESHOLD = 216;
    private static final int FULL_HEIGHT_THRESHOLD = 236;
    private static final int LEFT_DOCK_MIN_SPACE = 96;
    private static final int SIDE_GAP = 6;
    private static final int MIN_EDGE_MARGIN = 6;

    // Header / section / footer labels (all static to avoid per-frame allocations).
    private static final String HEADER_FULL = "NETWORK FILTER";
    private static final String HEADER_MED = "NET FILTER";
    private static final String HEADER_SHORT = "FILTER";
    private static final String SECTION_SPEED = "PORT SPEED";
    private static final String SECTION_ROLE = "ROLE";
    private static final String SECTION_VENDOR = "VENDOR";
    private static final String FOOTER_FULL = "[RESET FILTERS]";
    private static final String FOOTER_SHORT = "[RESET]";

    // Speed labels (full + compact fallbacks).
    private static final String[] SPEED_LABELS = {
            "ALL",
            "1G / 2.5G",
            "10G",
            "25G / 40G",
            "100/200G",
            "400/800G"
    };
    private static final String[] SPEED_SHORT_LABELS = {
            "ALL",
            "1/2.5G",
            "10G",
            "25/40G",
            "100/200",
            "400/800"
    };
    private static final int[] SPEED_ACCENTS = {
            BeyondDesktopTokens.BORDER_ACTIVE,
            BeyondDesktopTokens.STATUS_L3,
            BeyondDesktopTokens.STATUS_ONLINE,
            BeyondDesktopTokens.STATUS_ONLINE,
            BeyondDesktopTokens.STATUS_HIGH_SPEED,
            BeyondDesktopTokens.STATUS_HIGH_SPEED
    };

    // Role labels (full + compact fallbacks).
    private static final String[] ROLE_LABELS = {
            "SWITCHES",
            "ROUTERS",
            "PoE PSE",
            "CABLE / AP"
    };
    private static final String[] ROLE_SHORT_LABELS = {
            "SWITCH",
            "ROUTER",
            "PoE PSE",
            "CBL/AP"
    };
    private static final int[] ROLE_ACCENTS = {
            BeyondDesktopTokens.STATUS_ONLINE,
            BeyondDesktopTokens.STATUS_L3,
            BeyondDesktopTokens.STATUS_POE,
            BeyondDesktopTokens.TEXT_SECONDARY
    };

    // Vendor direct-click pills (2 cols x 5 rows) and compact stepper labels.
    private static final String[] VENDOR_LABELS = {
            "ALL",
            "Arubix",
            "UniFlux",
            "HPEon",
            "NetVear",
            "Ciscore",
            "Aristix",
            "Junipex",
            "Generic",
            "Legacy"
    };
    private static final String[] VENDOR_STEPPER_LABELS = {
            "BRAND: ALL",
            "BRAND: Arubix",
            "BRAND: UniFlux",
            "BRAND: HPEon",
            "BRAND: NetVear",
            "BRAND: Ciscore",
            "BRAND: Aristix",
            "BRAND: Junipex",
            "BRAND: Generic",
            "BRAND: Legacy"
    };
    private static final SwitchLinkCatalog.@Nullable SwitchBrand[] VENDOR_VALUES = {
            null,
            SwitchLinkCatalog.SwitchBrand.ARUBIX,
            SwitchLinkCatalog.SwitchBrand.UNIFLUX,
            SwitchLinkCatalog.SwitchBrand.HPEON,
            SwitchLinkCatalog.SwitchBrand.NETVEAR,
            SwitchLinkCatalog.SwitchBrand.CISCORE,
            SwitchLinkCatalog.SwitchBrand.ARISTIX,
            SwitchLinkCatalog.SwitchBrand.JUNIPEX,
            SwitchLinkCatalog.SwitchBrand.GENERIC,
            SwitchLinkCatalog.SwitchBrand.LEGACY
    };

    // Reflection handles (null-safe if unavailable).
    private static final @Nullable Field SELECTED_TAB_FIELD;
    private static final @Nullable Field SEARCH_BOX_FIELD;
    private static final @Nullable Field SCROLL_OFFS_FIELD;
    private static final @Nullable Field LEFT_POS_FIELD;
    private static final @Nullable Field TOP_POS_FIELD;
    private static final @Nullable Field IMAGE_WIDTH_FIELD;
    private static final @Nullable Field IMAGE_HEIGHT_FIELD;
    private static final boolean REFLECTION_READY;

    static {
        Field selectedTab = null;
        Field searchBox = null;
        Field scrollOffs = null;
        Field leftPos = null;
        Field topPos = null;
        Field imageW = null;
        Field imageH = null;
        boolean ok = false;
        try {
            selectedTab = CreativeModeInventoryScreen.class.getDeclaredField("selectedTab");
            selectedTab.setAccessible(true);
            searchBox = CreativeModeInventoryScreen.class.getDeclaredField("searchBox");
            searchBox.setAccessible(true);
            scrollOffs = CreativeModeInventoryScreen.class.getDeclaredField("scrollOffs");
            scrollOffs.setAccessible(true);
            leftPos = AbstractContainerScreen.class.getDeclaredField("leftPos");
            leftPos.setAccessible(true);
            topPos = AbstractContainerScreen.class.getDeclaredField("topPos");
            topPos.setAccessible(true);
            imageW = AbstractContainerScreen.class.getDeclaredField("imageWidth");
            imageW.setAccessible(true);
            imageH = AbstractContainerScreen.class.getDeclaredField("imageHeight");
            imageH.setAccessible(true);
            ok = true;
        } catch (Throwable ignored) {
            // Degrade gracefully without crashing client if field layout differs.
        }
        SELECTED_TAB_FIELD = selectedTab;
        SEARCH_BOX_FIELD = searchBox;
        SCROLL_OFFS_FIELD = scrollOffs;
        LEFT_POS_FIELD = leftPos;
        TOP_POS_FIELD = topPos;
        IMAGE_WIDTH_FIELD = imageW;
        IMAGE_HEIGHT_FIELD = imageH;
        REFLECTION_READY = ok;
    }

    // Active filter state.
    private static boolean filter1g2g5;
    private static boolean filter10g;
    private static boolean filter25g40g;
    private static boolean filter100g;
    private static boolean filter400g800g;
    private static boolean filterSwitch;
    private static boolean filterRtr;
    private static boolean filterPoe;
    private static boolean filterInfra;
    private static int brandIndex;

    // Tab tracking, unfiltered snapshot, and pre-cached item count badge.
    private static boolean wasNetworkingTabActive;
    private static List<ItemStack> unfilteredItems = List.of();
    private static String lastSearchQuery = "";
    private static String cachedCountBadge = "0/0";

    // Precomputed panel and widget rectangles (updated strictly outside steady-state render).
    private static int panelX;
    private static int panelY;
    private static int panelW;
    private static int panelH;
    private static boolean compactVendorStepper;

    private static int speedHeaderY;
    private static int roleDividerY;
    private static int roleHeaderY;
    private static int vendorDividerY;
    private static int vendorHeaderY;
    private static int footerDividerY;

    private static final int[] speedX = new int[SPEED_COUNT];
    private static final int[] speedY = new int[SPEED_COUNT];
    private static final int[] speedW = new int[SPEED_COUNT];
    private static final int[] speedH = new int[SPEED_COUNT];
    private static final String[] speedActiveLabels = new String[SPEED_COUNT];

    private static final int[] roleX = new int[ROLE_COUNT];
    private static final int[] roleY = new int[ROLE_COUNT];
    private static final int[] roleW = new int[ROLE_COUNT];
    private static final int[] roleH = new int[ROLE_COUNT];
    private static final String[] roleActiveLabels = new String[ROLE_COUNT];

    private static final int[] vendorX = new int[VENDOR_COUNT];
    private static final int[] vendorY = new int[VENDOR_COUNT];
    private static final int[] vendorW = new int[VENDOR_COUNT];
    private static final int[] vendorH = new int[VENDOR_COUNT];

    private static int vendorStepperX;
    private static int vendorStepperY;
    private static int vendorStepperW;
    private static int vendorStepperH;
    private static boolean stepperUseShortLabel;

    private static int footerX;
    private static int footerY;
    private static int footerW;
    private static int footerH;

    private static String cachedHeaderLabel = HEADER_FULL;
    private static String cachedFooterLabel = FOOTER_FULL;

    private static int cachedScreenW = -1;
    private static int cachedScreenH = -1;
    private static int cachedLeftPos = -1;
    private static int cachedTopPos = -1;
    private static String cachedBadgeForLayout = "";

    private NetworkingCreativeTabFilterOverlay() {
    }

    @SubscribeEvent
    public static void onScreenInitPost(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof CreativeModeInventoryScreen screen) || !REFLECTION_READY) {
            return;
        }
        invalidateLayout();
        if (isNetworkingTabSelected()) {
            captureSnapshotIfNeeded();
            recomputeLayout(screen, Minecraft.getInstance().font);
            if (hasActiveFilter()) {
                applyFilter(screen);
            }
            wasNetworkingTabActive = true;
        } else if (wasNetworkingTabActive) {
            restoreUnfiltered(screen);
            wasNetworkingTabActive = false;
        }
    }

    @SubscribeEvent
    public static void onScreenClosing(ScreenEvent.Closing event) {
        if (!(event.getScreen() instanceof CreativeModeInventoryScreen screen) || !REFLECTION_READY) {
            return;
        }
        if (wasNetworkingTabActive) {
            restoreUnfiltered(screen);
            wasNetworkingTabActive = false;
        }
    }

    @SubscribeEvent
    public static void onClientTickPost(ClientTickEvent.Post event) {
        if (!REFLECTION_READY) {
            return;
        }
        Screen current = Minecraft.getInstance().screen;
        if (!(current instanceof CreativeModeInventoryScreen screen)) {
            wasNetworkingTabActive = false;
            return;
        }
        boolean active = isNetworkingTabSelected();
        if (active && !wasNetworkingTabActive) {
            captureSnapshotIfNeeded();
            lastSearchQuery = readSearchQuery(screen);
            if (hasActiveFilter()) {
                applyFilter(screen);
            } else {
                resetCountBadgeToFull();
            }
            wasNetworkingTabActive = true;
        } else if (!active && wasNetworkingTabActive) {
            restoreUnfiltered(screen);
            wasNetworkingTabActive = false;
        } else if (active) {
            String query = readSearchQuery(screen);
            if (!query.equals(lastSearchQuery)) {
                lastSearchQuery = query;
                if (hasActiveFilter()) {
                    applyFilter(screen);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onScreenRenderPost(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof CreativeModeInventoryScreen screen) || !REFLECTION_READY) {
            return;
        }
        if (!isNetworkingTabSelected()) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        int leftPos = readInt(LEFT_POS_FIELD, screen, 0);
        int topPos = readInt(TOP_POS_FIELD, screen, 0);
        if (screen.width != cachedScreenW || screen.height != cachedScreenH
                || leftPos != cachedLeftPos || topPos != cachedTopPos
                || cachedBadgeForLayout != cachedCountBadge) {
            recomputeLayout(screen, font);
        }

        GuiGraphicsExtractor g = event.getGuiGraphics();
        int mouseX = event.getMouseX();
        int mouseY = event.getMouseY();
        boolean anyFilter = hasActiveFilter();

        // Outer Dark-Navy panel with sharp 0-px border.
        BeyondDesktopTokens.drawFlatPanel(
                g, panelX, panelY, panelW, panelH,
                BeyondDesktopTokens.PANEL_BG, BeyondDesktopTokens.BORDER
        );

        // 1. Title header (16 px) + pre-cached count badge.
        g.fill(panelX + 1, panelY + 1, panelX + panelW - 1, panelY + HEADER_H, BeyondDesktopTokens.TITLEBAR_BG);
        BeyondDesktopTokens.drawDividerH(g, panelX + 1, panelY + HEADER_H, panelW - 2, BeyondDesktopTokens.BORDER);
        g.text(font, cachedHeaderLabel, panelX + PANEL_PAD_X, panelY + 4, BeyondDesktopTokens.TEXT_PRIMARY, false);
        int badgeColor = anyFilter ? BeyondDesktopTokens.STATUS_HIGH_SPEED : BeyondDesktopTokens.TEXT_SECONDARY;
        BeyondDesktopTokens.drawBadgeRight(
                g, font, panelX + panelW - PANEL_PAD_X + 1, panelY + 3, cachedCountBadge, badgeColor
        );

        // 2. PORT SPEED section (2 cols x 3 rows).
        g.text(font, SECTION_SPEED, panelX + PANEL_PAD_X, speedHeaderY, BeyondDesktopTokens.TEXT_MUTED, false);
        for (int i = 0; i < SPEED_COUNT; i++) {
            drawPill(
                    g, font,
                    speedX[i], speedY[i], speedW[i], speedH[i],
                    speedActiveLabels[i],
                    isSpeedPillActive(i),
                    SPEED_ACCENTS[i],
                    mouseX, mouseY
            );
        }

        // 3. ROLE section (2 cols x 2 rows).
        BeyondDesktopTokens.drawDividerH(g, panelX + 3, roleDividerY, panelW - 6, BeyondDesktopTokens.DIVIDER);
        g.text(font, SECTION_ROLE, panelX + PANEL_PAD_X, roleHeaderY, BeyondDesktopTokens.TEXT_MUTED, false);
        for (int i = 0; i < ROLE_COUNT; i++) {
            drawPill(
                    g, font,
                    roleX[i], roleY[i], roleW[i], roleH[i],
                    roleActiveLabels[i],
                    isRolePillActive(i),
                    ROLE_ACCENTS[i],
                    mouseX, mouseY
            );
        }

        // 4. VENDOR section (2 cols x 5 rows in full mode, stepper pill on compact height).
        BeyondDesktopTokens.drawDividerH(g, panelX + 3, vendorDividerY, panelW - 6, BeyondDesktopTokens.DIVIDER);
        g.text(font, SECTION_VENDOR, panelX + PANEL_PAD_X, vendorHeaderY, BeyondDesktopTokens.TEXT_MUTED, false);
        if (compactVendorStepper) {
            String stepperLabel = stepperUseShortLabel ? VENDOR_LABELS[brandIndex] : VENDOR_STEPPER_LABELS[brandIndex];
            int accent = (brandIndex == 0) ? BeyondDesktopTokens.BORDER_ACTIVE : BeyondDesktopTokens.STATUS_WARN;
            drawPill(
                    g, font,
                    vendorStepperX, vendorStepperY, vendorStepperW, vendorStepperH,
                    stepperLabel,
                    brandIndex != 0,
                    accent,
                    mouseX, mouseY
            );
        } else {
            for (int i = 0; i < VENDOR_COUNT; i++) {
                boolean active = (brandIndex == i);
                int accent = (i == 0) ? BeyondDesktopTokens.BORDER_ACTIVE : BeyondDesktopTokens.STATUS_WARN;
                drawPill(
                        g, font,
                        vendorX[i], vendorY[i], vendorW[i], vendorH[i],
                        VENDOR_LABELS[i],
                        active,
                        accent,
                        mouseX, mouseY
                );
            }
        }

        // 5. Footer [RESET FILTERS] button.
        BeyondDesktopTokens.drawDividerH(g, panelX + 3, footerDividerY, panelW - 6, BeyondDesktopTokens.DIVIDER);
        drawFooterButton(g, font, anyFilter, mouseX, mouseY);
    }

    @SubscribeEvent
    public static void onMouseButtonPressedPre(ScreenEvent.MouseButtonPressed.Pre event) {
        if (!(event.getScreen() instanceof CreativeModeInventoryScreen screen) || !REFLECTION_READY) {
            return;
        }
        int button = event.getButton();
        if ((button != 0 && button != 1) || !isNetworkingTabSelected()) {
            return;
        }
        double mx = event.getMouseX();
        double my = event.getMouseY();
        if (!isInsidePanel(mx, my)) {
            return;
        }

        boolean rightClick = (button == 1);
        captureSnapshotIfNeeded();

        // Speed pills.
        for (int i = 0; i < SPEED_COUNT; i++) {
            if (isInside(mx, my, speedX[i], speedY[i], speedW[i], speedH[i])) {
                handleSpeedClick(i, rightClick);
                finalizeFilterChange(screen);
                event.setCanceled(true);
                return;
            }
        }

        // Role pills.
        for (int i = 0; i < ROLE_COUNT; i++) {
            if (isInside(mx, my, roleX[i], roleY[i], roleW[i], roleH[i])) {
                handleRoleClick(i, rightClick);
                finalizeFilterChange(screen);
                event.setCanceled(true);
                return;
            }
        }

        // Vendor pills / stepper.
        if (compactVendorStepper) {
            if (isInside(mx, my, vendorStepperX, vendorStepperY, vendorStepperW, vendorStepperH)) {
                if (rightClick) {
                    brandIndex = 0;
                } else {
                    brandIndex = (brandIndex + 1) % VENDOR_VALUES.length;
                }
                finalizeFilterChange(screen);
                event.setCanceled(true);
                return;
            }
        } else {
            for (int i = 0; i < VENDOR_COUNT; i++) {
                if (isInside(mx, my, vendorX[i], vendorY[i], vendorW[i], vendorH[i])) {
                    if (rightClick || i == 0 || brandIndex == i) {
                        brandIndex = 0;
                    } else {
                        brandIndex = i;
                    }
                    finalizeFilterChange(screen);
                    event.setCanceled(true);
                    return;
                }
            }
        }

        // Footer reset button.
        if (isInside(mx, my, footerX, footerY, footerW, footerH)) {
            clearSpeedFilters();
            clearRoleFilters();
            brandIndex = 0;
            finalizeFilterChange(screen);
            event.setCanceled(true);
            return;
        }

        // Absorb stray clicks on the sidebar background.
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onMouseScrolledPre(ScreenEvent.MouseScrolled.Pre event) {
        if (!(event.getScreen() instanceof CreativeModeInventoryScreen) || !REFLECTION_READY) {
            return;
        }
        if (!isNetworkingTabSelected()) {
            return;
        }
        if (isInsidePanel(event.getMouseX(), event.getMouseY())) {
            event.setCanceled(true);
        }
    }

    private static void drawPill(
            GuiGraphicsExtractor g,
            Font font,
            int x,
            int y,
            int w,
            int h,
            String label,
            boolean active,
            int accent,
            int mouseX,
            int mouseY
    ) {
        boolean hovered = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        int border = active ? accent : (hovered ? BeyondDesktopTokens.BORDER_ACTIVE : BeyondDesktopTokens.BORDER);
        int textCol = active || hovered ? BeyondDesktopTokens.TEXT_PRIMARY : BeyondDesktopTokens.TEXT_SECONDARY;

        g.fill(x, y, x + w, y + h, BeyondDesktopTokens.INPUT_BG);
        if (active) {
            g.fill(x, y, x + w, y + h, BeyondDesktopTokens.withAlpha(accent, hovered ? 0x48 : 0x30));
        } else {
            g.fill(x, y, x + w, y + h, hovered ? BeyondDesktopTokens.ROW_HOVER_BG : BeyondDesktopTokens.ELEVATED_BG);
        }
        g.outline(x, y, w, h, border);
        if (active && w >= 6 && h >= 4) {
            g.fill(x + 1, y + 1, x + 3, y + h - 1, accent);
        }

        int tw = font.width(label);
        int textX = active ? (x + 2 + (w - 2 - tw) / 2) : (x + (w - tw) / 2);
        int textY = y + (h - 7) / 2;
        g.text(font, label, textX, textY, textCol, false);
    }

    private static void drawFooterButton(
            GuiGraphicsExtractor g,
            Font font,
            boolean anyFilter,
            int mouseX,
            int mouseY
    ) {
        boolean hovered = mouseX >= footerX && mouseX < footerX + footerW
                && mouseY >= footerY && mouseY < footerY + footerH;
        g.fill(footerX, footerY, footerX + footerW, footerY + footerH, BeyondDesktopTokens.INPUT_BG);
        int border;
        int textCol;
        if (anyFilter) {
            int alpha = hovered ? 0x48 : 0x2E;
            g.fill(
                    footerX, footerY, footerX + footerW, footerY + footerH,
                    BeyondDesktopTokens.withAlpha(BeyondDesktopTokens.STATUS_WARN, alpha)
            );
            border = BeyondDesktopTokens.STATUS_WARN;
            textCol = hovered ? BeyondDesktopTokens.TEXT_PRIMARY : BeyondDesktopTokens.STATUS_WARN;
        } else {
            g.fill(
                    footerX, footerY, footerX + footerW, footerY + footerH,
                    hovered ? BeyondDesktopTokens.ROW_HOVER_BG : BeyondDesktopTokens.ELEVATED_BG
            );
            border = hovered ? BeyondDesktopTokens.BORDER_ACTIVE : BeyondDesktopTokens.BORDER;
            textCol = hovered ? BeyondDesktopTokens.TEXT_SECONDARY : BeyondDesktopTokens.TEXT_MUTED;
        }
        g.outline(footerX, footerY, footerW, footerH, border);
        int tw = font.width(cachedFooterLabel);
        g.text(
                font,
                cachedFooterLabel,
                footerX + (footerW - tw) / 2,
                footerY + (footerH - 7) / 2,
                textCol,
                false
        );
    }

    private static void handleSpeedClick(int index, boolean rightClick) {
        if (rightClick || index == SPEED_ALL) {
            clearSpeedFilters();
            return;
        }
        switch (index) {
            case SPEED_1G_2G5 -> filter1g2g5 = !filter1g2g5;
            case SPEED_10G -> filter10g = !filter10g;
            case SPEED_25G_40G -> filter25g40g = !filter25g40g;
            case SPEED_100G_200G -> filter100g = !filter100g;
            case SPEED_400G_800G -> filter400g800g = !filter400g800g;
            default -> {
            }
        }
    }

    private static void handleRoleClick(int index, boolean rightClick) {
        if (rightClick) {
            clearRoleFilters();
            return;
        }
        switch (index) {
            case ROLE_SWITCH -> filterSwitch = !filterSwitch;
            case ROLE_ROUTER -> filterRtr = !filterRtr;
            case ROLE_POE -> filterPoe = !filterPoe;
            case ROLE_INFRA -> filterInfra = !filterInfra;
            default -> {
            }
        }
    }

    private static void clearSpeedFilters() {
        filter1g2g5 = false;
        filter10g = false;
        filter25g40g = false;
        filter100g = false;
        filter400g800g = false;
    }

    private static void clearRoleFilters() {
        filterSwitch = false;
        filterRtr = false;
        filterPoe = false;
        filterInfra = false;
    }

    private static void finalizeFilterChange(CreativeModeInventoryScreen screen) {
        lastSearchQuery = readSearchQuery(screen);
        applyFilter(screen);
    }

    private static boolean isSpeedPillActive(int index) {
        return switch (index) {
            case SPEED_ALL -> !hasSpeedFilter();
            case SPEED_1G_2G5 -> filter1g2g5;
            case SPEED_10G -> filter10g;
            case SPEED_25G_40G -> filter25g40g;
            case SPEED_100G_200G -> filter100g;
            case SPEED_400G_800G -> filter400g800g;
            default -> false;
        };
    }

    private static boolean isRolePillActive(int index) {
        return switch (index) {
            case ROLE_SWITCH -> filterSwitch;
            case ROLE_ROUTER -> filterRtr;
            case ROLE_POE -> filterPoe;
            case ROLE_INFRA -> filterInfra;
            default -> false;
        };
    }

    private static boolean hasSpeedFilter() {
        return filter1g2g5 || filter10g || filter25g40g || filter100g || filter400g800g;
    }

    private static boolean hasRoleFilter() {
        return filterSwitch || filterRtr || filterPoe || filterInfra;
    }

    private static boolean hasActiveFilter() {
        return hasSpeedFilter() || hasRoleFilter() || brandIndex != 0;
    }

    private static void captureSnapshotIfNeeded() {
        if (!unfilteredItems.isEmpty()) {
            return;
        }
        CreativeModeTab netTab = ModCreativeTabs.NETWORKING_TAB.get();
        unfilteredItems = List.copyOf(netTab.getDisplayItems());
        resetCountBadgeToFull();
    }

    private static void resetCountBadgeToFull() {
        int total = unfilteredItems.size();
        cachedCountBadge = total + "/" + total;
    }

    private static void restoreUnfiltered(CreativeModeInventoryScreen screen) {
        if (unfilteredItems.isEmpty()) {
            return;
        }
        CreativeModeInventoryScreen.ItemPickerMenu menu = screen.getMenu();
        menu.items.clear();
        menu.items.addAll(unfilteredItems);
        resetCountBadgeToFull();
        resetScroll(screen);
    }

    private static void applyFilter(CreativeModeInventoryScreen screen) {
        captureSnapshotIfNeeded();
        String query = readSearchQuery(screen).trim().toLowerCase(Locale.ROOT);
        boolean anySpeed = hasSpeedFilter();
        boolean anyRole = hasRoleFilter();
        SwitchLinkCatalog.SwitchBrand requiredBrand = VENDOR_VALUES[brandIndex];

        List<ItemStack> filtered = new ArrayList<>(unfilteredItems.size());
        for (int i = 0; i < unfilteredItems.size(); i++) {
            ItemStack stack = unfilteredItems.get(i);
            if (matchesFilters(stack, anySpeed, anyRole, requiredBrand, query)) {
                filtered.add(stack);
            }
        }

        CreativeModeInventoryScreen.ItemPickerMenu menu = screen.getMenu();
        menu.items.clear();
        menu.items.addAll(filtered);
        cachedCountBadge = filtered.size() + "/" + unfilteredItems.size();
        resetScroll(screen);
    }

    private static boolean matchesFilters(
            ItemStack stack,
            boolean anySpeed,
            boolean anyRole,
            SwitchLinkCatalog.@Nullable SwitchBrand requiredBrand,
            String query
    ) {
        if (!query.isEmpty()) {
            String hoverName = stack.getHoverName().getString().toLowerCase(Locale.ROOT);
            Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (!hoverName.contains(query) && !id.toString().contains(query)) {
                return false;
            }
        }

        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        String path = id.getPath();
        SwitchLinkCatalog.SwitchLinkSpec spec = SwitchLinkCatalog.lookup(path);

        if (requiredBrand != null) {
            if (spec == null || spec.brand() != requiredBrand) {
                return false;
            }
        }

        if (anySpeed) {
            if (spec == null) {
                return false;
            }
            int primaryMbps = spec.primaryPortMbps();
            boolean speedOk = (filter1g2g5 && primaryMbps <= 2_500)
                    || (filter10g && primaryMbps == 10_000)
                    || (filter25g40g && (primaryMbps == 25_000 || primaryMbps == 40_000))
                    || (filter100g && primaryMbps >= 100_000 && primaryMbps <= 200_000)
                    || (filter400g800g && primaryMbps >= 400_000);
            if (!speedOk) {
                return false;
            }
        }

        if (anyRole) {
            boolean isSwitch = spec != null && !spec.isL3Router();
            boolean isRouter = (spec != null && spec.isL3Router()) || path.startsWith("router_");
            boolean isPoe = spec != null && spec.isPoeSwitch();
            boolean isInfra = spec == null;
            boolean roleOk = (filterSwitch && isSwitch)
                    || (filterRtr && isRouter)
                    || (filterPoe && isPoe)
                    || (filterInfra && isInfra);
            if (!roleOk) {
                return false;
            }
        }

        return true;
    }

    private static void resetScroll(CreativeModeInventoryScreen screen) {
        screen.getMenu().scrollTo(0.0f);
        if (SCROLL_OFFS_FIELD != null) {
            try {
                SCROLL_OFFS_FIELD.setFloat(screen, 0.0f);
            } catch (IllegalAccessException ignored) {
            }
        }
    }

    private static void invalidateLayout() {
        cachedScreenW = -1;
        cachedScreenH = -1;
        cachedLeftPos = -1;
        cachedTopPos = -1;
        cachedBadgeForLayout = "";
    }

    private static void recomputeLayout(CreativeModeInventoryScreen screen, Font font) {
        int leftPos = readInt(LEFT_POS_FIELD, screen, 0);
        int topPos = readInt(TOP_POS_FIELD, screen, 0);
        int imageW = readInt(IMAGE_WIDTH_FIELD, screen, 195);
        int imageH = readInt(IMAGE_HEIGHT_FIELD, screen, 136);

        cachedScreenW = screen.width;
        cachedScreenH = screen.height;
        cachedLeftPos = leftPos;
        cachedTopPos = topPos;
        cachedBadgeForLayout = cachedCountBadge;

        // Dock strictly to the LEFT when space allows, otherwise RIGHT - never above or below.
        if (leftPos >= LEFT_DOCK_MIN_SPACE) {
            panelW = Math.clamp(leftPos - 12, 92, 138);
            panelX = leftPos - panelW - SIDE_GAP;
            if (panelX < 2) {
                panelX = 2;
                panelW = Math.min(panelW, leftPos - panelX - SIDE_GAP);
            }
        } else {
            panelX = leftPos + imageW + SIDE_GAP;
            panelW = Math.clamp(screen.width - panelX - SIDE_GAP, 88, 138);
        }

        compactVendorStepper = screen.height < COMPACT_HEIGHT_THRESHOLD;

        int pillH;
        int rowGap;
        int secHeaderH;
        int divPadTop;
        int divPadBot;
        int bottomPad;
        if (compactVendorStepper) {
            pillH = 13;
            rowGap = 2;
            secHeaderH = 9;
            divPadTop = 2;
            divPadBot = 2;
            bottomPad = 3;
        } else if (screen.height < MID_HEIGHT_THRESHOLD) {
            // Guarantees full 2x5 vendor grid fits comfortably inside height 196..215.
            pillH = 11;
            rowGap = 1;
            secHeaderH = 8;
            divPadTop = 1;
            divPadBot = 1;
            bottomPad = 2;
        } else if (screen.height < FULL_HEIGHT_THRESHOLD) {
            pillH = 12;
            rowGap = 1;
            secHeaderH = 8;
            divPadTop = 1;
            divPadBot = 2;
            bottomPad = 2;
        } else {
            pillH = 13;
            rowGap = 2;
            secHeaderH = 9;
            divPadTop = 2;
            divPadBot = 2;
            bottomPad = 3;
        }

        int speedGridH = 3 * pillH + 2 * rowGap;
        int roleGridH = 2 * pillH + rowGap;
        int vendorGridH = compactVendorStepper ? pillH : (5 * pillH + 4 * rowGap);

        panelH = HEADER_H + 1 + divPadBot
                + secHeaderH + speedGridH
                + divPadTop + 1 + divPadBot
                + secHeaderH + roleGridH
                + divPadTop + 1 + divPadBot
                + secHeaderH + vendorGridH
                + divPadTop + 1 + divPadBot
                + FOOTER_H + bottomPad;

        int centeredY = topPos + (imageH - panelH) / 2;
        panelY = Math.clamp(centeredY, MIN_EDGE_MARGIN, Math.max(MIN_EDGE_MARGIN, screen.height - panelH - MIN_EDGE_MARGIN));

        int innerX = panelX + PANEL_PAD_X;
        int innerW = panelW - PANEL_PAD_X * 2;
        int colW = (innerW - COL_GAP) / 2;
        int col1X = innerX;
        int col2X = innerX + colW + COL_GAP;
        int col2W = innerW - colW - COL_GAP;

        // Pre-select header title and footer button text that fit cleanly without overlap.
        int badgeW = BeyondDesktopTokens.measureBadgeWidth(font, cachedCountBadge);
        int headerAvail = innerW - badgeW - 4;
        if (font.width(HEADER_FULL) <= headerAvail) {
            cachedHeaderLabel = HEADER_FULL;
        } else if (font.width(HEADER_MED) <= headerAvail) {
            cachedHeaderLabel = HEADER_MED;
        } else {
            cachedHeaderLabel = HEADER_SHORT;
        }
        cachedFooterLabel = (font.width(FOOTER_FULL) <= innerW - 6) ? FOOTER_FULL : FOOTER_SHORT;

        // Pre-select speed/role pill labels matching the active column width.
        for (int i = 0; i < SPEED_COUNT; i++) {
            int avail = ((i & 1) == 0 ? colW : col2W) - 5;
            speedActiveLabels[i] = (font.width(SPEED_LABELS[i]) <= avail) ? SPEED_LABELS[i] : SPEED_SHORT_LABELS[i];
        }
        for (int i = 0; i < ROLE_COUNT; i++) {
            int avail = ((i & 1) == 0 ? colW : col2W) - 5;
            roleActiveLabels[i] = (font.width(ROLE_LABELS[i]) <= avail) ? ROLE_LABELS[i] : ROLE_SHORT_LABELS[i];
        }

        // Populate vertical section coordinates and pill rectangles.
        int curY = panelY + HEADER_H + 1 + divPadBot;

        speedHeaderY = curY;
        curY += secHeaderH;
        for (int i = 0; i < SPEED_COUNT; i++) {
            int col = i & 1;
            int row = i >> 1;
            speedX[i] = (col == 0) ? col1X : col2X;
            speedY[i] = curY + row * (pillH + rowGap);
            speedW[i] = (col == 0) ? colW : col2W;
            speedH[i] = pillH;
        }
        curY += speedGridH + divPadTop;

        roleDividerY = curY;
        curY += 1 + divPadBot;
        roleHeaderY = curY;
        curY += secHeaderH;
        for (int i = 0; i < ROLE_COUNT; i++) {
            int col = i & 1;
            int row = i >> 1;
            roleX[i] = (col == 0) ? col1X : col2X;
            roleY[i] = curY + row * (pillH + rowGap);
            roleW[i] = (col == 0) ? colW : col2W;
            roleH[i] = pillH;
        }
        curY += roleGridH + divPadTop;

        vendorDividerY = curY;
        curY += 1 + divPadBot;
        vendorHeaderY = curY;
        curY += secHeaderH;
        if (compactVendorStepper) {
            vendorStepperX = innerX;
            vendorStepperY = curY;
            vendorStepperW = innerW;
            vendorStepperH = pillH;
            int maxStepperW = 0;
            for (int i = 0; i < VENDOR_STEPPER_LABELS.length; i++) {
                int w = font.width(VENDOR_STEPPER_LABELS[i]);
                if (w > maxStepperW) {
                    maxStepperW = w;
                }
            }
            stepperUseShortLabel = maxStepperW > (innerW - 8);
        } else {
            for (int i = 0; i < VENDOR_COUNT; i++) {
                int col = i & 1;
                int row = i >> 1;
                vendorX[i] = (col == 0) ? col1X : col2X;
                vendorY[i] = curY + row * (pillH + rowGap);
                vendorW[i] = (col == 0) ? colW : col2W;
                vendorH[i] = pillH;
            }
        }
        curY += vendorGridH + divPadTop;

        footerDividerY = curY;
        curY += 1 + divPadBot;
        footerX = innerX;
        footerY = curY;
        footerW = innerW;
        footerH = FOOTER_H;
    }

    private static boolean isInsidePanel(double mx, double my) {
        return isInside(mx, my, panelX, panelY, panelW, panelH);
    }

    private static boolean isInside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static boolean isNetworkingTabSelected() {
        if (SELECTED_TAB_FIELD == null) {
            return false;
        }
        try {
            Object selected = SELECTED_TAB_FIELD.get(null);
            return selected == ModCreativeTabs.NETWORKING_TAB.get();
        } catch (IllegalAccessException ex) {
            return false;
        }
    }

    private static String readSearchQuery(CreativeModeInventoryScreen screen) {
        if (SEARCH_BOX_FIELD == null) {
            return "";
        }
        try {
            Object box = SEARCH_BOX_FIELD.get(screen);
            if (box instanceof EditBox editBox) {
                String value = editBox.getValue();
                return value == null ? "" : value;
            }
        } catch (IllegalAccessException ignored) {
        }
        return "";
    }

    private static int readInt(@Nullable Field field, Object target, int fallback) {
        if (field == null) {
            return fallback;
        }
        try {
            return field.getInt(target);
        } catch (IllegalAccessException ex) {
            return fallback;
        }
    }
}
