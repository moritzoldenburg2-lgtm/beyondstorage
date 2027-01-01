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
 * Interactive Dark-Navy speed/role/brand filter bar overlaid on the vanilla Creative Inventory
 * strictly while {@link ModCreativeTabs#NETWORKING_TAB} is selected.
 *
 * <p>Uses guarded reflection for {@code CreativeModeInventoryScreen} internal fields and restores
 * unfiltered tab items immediately when switching tabs or closing the screen. Zero emojis, zero
 * vanilla GUI textures, and zero per-frame string allocations during render.
 */
@EventBusSubscriber(modid = BeyondStorageMod.MOD_ID, value = Dist.CLIENT)
public final class NetworkingCreativeTabFilterOverlay {
    private static final int CHIP_ALL = 0;
    private static final int CHIP_1G_2G5 = 1;
    private static final int CHIP_10G = 2;
    private static final int CHIP_25G_40G = 3;
    private static final int CHIP_100G = 4;
    private static final int CHIP_400G_800G = 5;
    private static final int CHIP_RTR = 6;
    private static final int CHIP_POE = 7;
    private static final int CHIP_INFRA = 8;
    private static final int CHIP_BRAND = 9;
    private static final int CHIP_COUNT = 10;

    private static final int BAR_H = 18;
    private static final int CHIP_H = 14;
    private static final int CHIP_GAP = 2;
    private static final int BAR_PAD = 3;

    // Exact brand cycle order requested for the Creative tab filter.
    private static final String[] BRAND_LABELS = {
            "BRAND: ALL",
            "BRAND: UniFlux",
            "BRAND: Arubix",
            "BRAND: HPEon",
            "BRAND: NetVear",
            "BRAND: Ciscore",
            "BRAND: Aristix",
            "BRAND: Junipex",
            "BRAND: Generic",
            "BRAND: Legacy"
    };
    private static final SwitchLinkCatalog.@Nullable SwitchBrand[] BRAND_VALUES = {
            null,
            SwitchLinkCatalog.SwitchBrand.UNIFLUX,
            SwitchLinkCatalog.SwitchBrand.ARUBIX,
            SwitchLinkCatalog.SwitchBrand.HPEON,
            SwitchLinkCatalog.SwitchBrand.NETVEAR,
            SwitchLinkCatalog.SwitchBrand.CISCORE,
            SwitchLinkCatalog.SwitchBrand.ARISTIX,
            SwitchLinkCatalog.SwitchBrand.JUNIPEX,
            SwitchLinkCatalog.SwitchBrand.GENERIC,
            SwitchLinkCatalog.SwitchBrand.LEGACY
    };

    private static final String[] CHIP_OFF_LABELS = {
            "[ ] ALL",
            "[ ] 1G/2.5G",
            "[ ] 10G",
            "[ ] 25G/40G",
            "[ ] 100G",
            "[ ] 400G/800G",
            "[ ] RTR",
            "[ ] PoE",
            "[ ] INFRA",
            BRAND_LABELS[0]
    };
    private static final String[] CHIP_ON_LABELS = {
            "[x] ALL",
            "[x] 1G/2.5G",
            "[x] 10G",
            "[x] 25G/40G",
            "[x] 100G",
            "[x] 400G/800G",
            "[x] RTR",
            "[x] PoE",
            "[x] INFRA",
            BRAND_LABELS[0]
    };

    private static final int[] CHIP_ACCENTS = {
            BeyondDesktopTokens.BORDER_ACTIVE,
            BeyondDesktopTokens.STATUS_L3,
            BeyondDesktopTokens.STATUS_ONLINE,
            BeyondDesktopTokens.STATUS_ONLINE,
            BeyondDesktopTokens.STATUS_HIGH_SPEED,
            BeyondDesktopTokens.STATUS_HIGH_SPEED,
            BeyondDesktopTokens.STATUS_L3,
            BeyondDesktopTokens.STATUS_POE,
            BeyondDesktopTokens.TEXT_SECONDARY,
            BeyondDesktopTokens.STATUS_WARN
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
    private static boolean filterRtr;
    private static boolean filterPoe;
    private static boolean filterInfra;
    private static int brandIndex;

    // Tab tracking & unfiltered snapshot.
    private static boolean wasNetworkingTabActive;
    private static List<ItemStack> unfilteredItems = List.of();
    private static String lastSearchQuery = "";

    // Precomputed overlay & chip rectangles (updated only on init/resize/layout change).
    private static int barX;
    private static int barY;
    private static int barW;
    private static int barH;
    private static final int[] chipX = new int[CHIP_COUNT];
    private static final int[] chipY = new int[CHIP_COUNT];
    private static final int[] chipW = new int[CHIP_COUNT];
    private static final int[] chipH = new int[CHIP_COUNT];
    private static int cachedScreenW = -1;
    private static int cachedScreenH = -1;
    private static int cachedLeftPos = -1;
    private static int cachedTopPos = -1;
    private static int cachedBrandWidthIndex = -1;

    private NetworkingCreativeTabFilterOverlay() {
    }

    @SubscribeEvent
    public static void onScreenInitPost(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof CreativeModeInventoryScreen screen) || !REFLECTION_READY) {
            return;
        }
        cachedScreenW = -1;
        cachedTopPos = -1;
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
                || brandIndex != cachedBrandWidthIndex) {
            recomputeLayout(screen, font);
        }

        GuiGraphicsExtractor g = event.getGuiGraphics();
        int mouseX = event.getMouseX();
        int mouseY = event.getMouseY();

        g.fill(barX, barY, barX + barW, barY + barH, BeyondDesktopTokens.TITLEBAR_BG);
        g.outline(barX, barY, barW, barH, BeyondDesktopTokens.BORDER);

        for (int i = 0; i < CHIP_COUNT; i++) {
            boolean checked = isChipActive(i);
            String label = (i == CHIP_BRAND)
                    ? BRAND_LABELS[brandIndex]
                    : (checked ? CHIP_ON_LABELS[i] : CHIP_OFF_LABELS[i]);
            int x = chipX[i];
            int y = chipY[i];
            int w = chipW[i];
            int h = chipH[i];
            boolean hovered = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
            int accent = CHIP_ACCENTS[i];
            int fill = checked
                    ? BeyondDesktopTokens.withAlpha(accent, 0x38)
                    : (hovered ? BeyondDesktopTokens.ROW_HOVER_BG : BeyondDesktopTokens.ELEVATED_BG);
            int border = checked ? accent : (hovered ? BeyondDesktopTokens.BORDER_ACTIVE : BeyondDesktopTokens.BORDER);
            int textCol = checked ? BeyondDesktopTokens.TEXT_PRIMARY
                    : (hovered ? BeyondDesktopTokens.TEXT_PRIMARY : BeyondDesktopTokens.TEXT_SECONDARY);

            g.fill(x, y, x + w, y + h, BeyondDesktopTokens.APP_CANVAS);
            g.fill(x, y, x + w, y + h, fill);
            g.outline(x, y, w, h, border);
            int tw = font.width(label);
            g.text(font, label, x + (w - tw) / 2, y + (h - 8) / 2, textCol, false);
        }
    }

    @SubscribeEvent
    public static void onMouseButtonPressedPre(ScreenEvent.MouseButtonPressed.Pre event) {
        if (!(event.getScreen() instanceof CreativeModeInventoryScreen screen) || !REFLECTION_READY) {
            return;
        }
        if (event.getButton() != 0 || !isNetworkingTabSelected()) {
            return;
        }
        double mx = event.getMouseX();
        double my = event.getMouseY();
        if (mx < barX || mx >= barX + barW || my < barY || my >= barY + barH) {
            return;
        }

        for (int i = 0; i < CHIP_COUNT; i++) {
            if (mx >= chipX[i] && mx < chipX[i] + chipW[i]
                    && my >= chipY[i] && my < chipY[i] + chipH[i]) {
                handleChipClick(i, screen);
                event.setCanceled(true);
                return;
            }
        }
        // Absorb clicks on bar background so vanilla tab slots underneath aren't disturbed.
        event.setCanceled(true);
    }

    private static void handleChipClick(int chipIndex, CreativeModeInventoryScreen screen) {
        captureSnapshotIfNeeded();
        switch (chipIndex) {
            case CHIP_ALL -> {
                filter1g2g5 = false;
                filter10g = false;
                filter25g40g = false;
                filter100g = false;
                filter400g800g = false;
                filterRtr = false;
                filterPoe = false;
                filterInfra = false;
            }
            case CHIP_1G_2G5 -> filter1g2g5 = !filter1g2g5;
            case CHIP_10G -> filter10g = !filter10g;
            case CHIP_25G_40G -> filter25g40g = !filter25g40g;
            case CHIP_100G -> filter100g = !filter100g;
            case CHIP_400G_800G -> filter400g800g = !filter400g800g;
            case CHIP_RTR -> filterRtr = !filterRtr;
            case CHIP_POE -> filterPoe = !filterPoe;
            case CHIP_INFRA -> filterInfra = !filterInfra;
            case CHIP_BRAND -> {
                brandIndex = (brandIndex + 1) % BRAND_LABELS.length;
                cachedBrandWidthIndex = -1;
            }
            default -> {
            }
        }
        lastSearchQuery = readSearchQuery(screen);
        applyFilter(screen);
    }

    private static boolean isChipActive(int chipIndex) {
        return switch (chipIndex) {
            case CHIP_ALL -> !hasSpeedFilter() && !hasRoleFilter();
            case CHIP_1G_2G5 -> filter1g2g5;
            case CHIP_10G -> filter10g;
            case CHIP_25G_40G -> filter25g40g;
            case CHIP_100G -> filter100g;
            case CHIP_400G_800G -> filter400g800g;
            case CHIP_RTR -> filterRtr;
            case CHIP_POE -> filterPoe;
            case CHIP_INFRA -> filterInfra;
            case CHIP_BRAND -> brandIndex != 0;
            default -> false;
        };
    }

    private static boolean hasSpeedFilter() {
        return filter1g2g5 || filter10g || filter25g40g || filter100g || filter400g800g;
    }

    private static boolean hasRoleFilter() {
        return filterRtr || filterPoe || filterInfra;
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
    }

    private static void restoreUnfiltered(CreativeModeInventoryScreen screen) {
        if (unfilteredItems.isEmpty()) {
            return;
        }
        CreativeModeInventoryScreen.ItemPickerMenu menu = screen.getMenu();
        menu.items.clear();
        menu.items.addAll(unfilteredItems);
        resetScroll(screen);
    }

    private static void applyFilter(CreativeModeInventoryScreen screen) {
        captureSnapshotIfNeeded();
        String query = readSearchQuery(screen).trim().toLowerCase(Locale.ROOT);
        boolean anySpeed = hasSpeedFilter();
        boolean anyRole = hasRoleFilter();
        SwitchLinkCatalog.SwitchBrand requiredBrand = BRAND_VALUES[brandIndex];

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
            boolean isRouter = (spec != null && spec.isL3Router()) || path.startsWith("router_");
            boolean isPoe = spec != null && spec.isPoeSwitch();
            boolean isInfra = spec == null;
            boolean roleOk = (filterRtr && isRouter)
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

    private static void recomputeLayout(CreativeModeInventoryScreen screen, Font font) {
        int leftPos = readInt(LEFT_POS_FIELD, screen, 0);
        int topPos = readInt(TOP_POS_FIELD, screen, 0);
        int imageW = readInt(IMAGE_WIDTH_FIELD, screen, 195);
        int imageH = readInt(IMAGE_HEIGHT_FIELD, screen, 136);

        cachedScreenW = screen.width;
        cachedScreenH = screen.height;
        cachedLeftPos = leftPos;
        cachedTopPos = topPos;
        cachedBrandWidthIndex = brandIndex;

        int maxChipW = 0;
        for (int i = 0; i < CHIP_COUNT; i++) {
            String text = (i == CHIP_BRAND) ? BRAND_LABELS[brandIndex] : CHIP_ON_LABELS[i];
            int w = font.width(text) + 8;
            chipW[i] = w;
            chipH[i] = CHIP_H;
            if (w > maxChipW) {
                maxChipW = w;
            }
        }

        if (topPos >= 24) {
            // Horizontal bar cleanly positioned above the Creative Inventory (wraps to 2 rows if narrow).
            int totalSingleRowW = BAR_PAD * 2 + (CHIP_COUNT - 1) * CHIP_GAP;
            for (int i = 0; i < CHIP_COUNT; i++) {
                totalSingleRowW += chipW[i];
            }
            int availW = Math.max(120, screen.width - 8);
            if (totalSingleRowW <= availW) {
                barW = totalSingleRowW;
                barH = BAR_H;
                barX = Math.max(4, Math.min(screen.width - barW - 4, leftPos + (imageW - barW) / 2));
                barY = Math.max(2, topPos - 22);
                int cx = barX + BAR_PAD;
                int cy = barY + (BAR_H - CHIP_H) / 2;
                for (int i = 0; i < CHIP_COUNT; i++) {
                    chipX[i] = cx;
                    chipY[i] = cy;
                    cx += chipW[i] + CHIP_GAP;
                }
            } else {
                // Two compact rows above Creative Inventory when viewport width is narrow.
                int rowW1 = BAR_PAD * 2;
                int rowW2 = BAR_PAD * 2;
                int split = 6;
                for (int i = 0; i < split; i++) {
                    rowW1 += chipW[i] + (i > 0 ? CHIP_GAP : 0);
                }
                for (int i = split; i < CHIP_COUNT; i++) {
                    rowW2 += chipW[i] + (i > split ? CHIP_GAP : 0);
                }
                barW = Math.min(availW, Math.max(rowW1, rowW2));
                barH = CHIP_H * 2 + CHIP_GAP + BAR_PAD * 2;
                barX = Math.max(4, Math.min(screen.width - barW - 4, leftPos + (imageW - barW) / 2));
                barY = Math.max(2, topPos - barH - 2);
                int cx = barX + BAR_PAD;
                int cy = barY + BAR_PAD;
                for (int i = 0; i < split; i++) {
                    chipX[i] = cx;
                    chipY[i] = cy;
                    cx += chipW[i] + CHIP_GAP;
                }
                cx = barX + BAR_PAD;
                cy += CHIP_H + CHIP_GAP;
                for (int i = split; i < CHIP_COUNT; i++) {
                    chipX[i] = cx;
                    chipY[i] = cy;
                    cx += chipW[i] + CHIP_GAP;
                }
            }
        } else {
            // Tight screen height: compact left-side vertical panel.
            barW = maxChipW + BAR_PAD * 2;
            barH = CHIP_COUNT * CHIP_H + (CHIP_COUNT - 1) * CHIP_GAP + BAR_PAD * 2;
            barX = Math.max(2, leftPos - barW - 4);
            barY = Math.max(2, Math.min(screen.height - barH - 2, topPos + Math.max(0, (imageH - barH) / 2)));
            int cx = barX + BAR_PAD;
            int cy = barY + BAR_PAD;
            for (int i = 0; i < CHIP_COUNT; i++) {
                chipX[i] = cx;
                chipY[i] = cy;
                chipW[i] = maxChipW;
                cy += CHIP_H + CHIP_GAP;
            }
        }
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
