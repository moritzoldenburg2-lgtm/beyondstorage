package de.mts.beyondstorage.neoforge.client.screen;

import de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.BenchScreenLayout;
import de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.Rect;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine;
import de.mts.beyondstorage.neoforge.menu.ServerBenchMenu;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies responsive bounds for {@code ServerBenchScreen} and {@code ServerBenchMenu} across
 * standard Minecraft resolutions and GUI scales: zero screen-edge overflow, in-place
 * {@code BLUEPRINTS} panel identity ({@code blueprintsBounds.equals(rightPanelBounds)}),
 * zero drawer/main overlap, and zero slot-to-slot overlap on the same drive page.
 */
final class ServerBenchLayoutBoundsTest {
    private record Viewport(String label, int fbW, int fbH, int guiScale, int expectedCols) {
    }

    private static final List<Viewport> VIEWPORTS = List.of(
            new Viewport("854x480@2", 854, 480, 2, ServerBenchLayoutCalculator.DRAWER_COLS_COMPACT),
            new Viewport("1920x1080@3", 1920, 1080, 3, ServerBenchLayoutCalculator.DRAWER_COLS_WIDE),
            new Viewport("1920x1080@4", 1920, 1080, 4, ServerBenchLayoutCalculator.DRAWER_COLS_WIDE),
            new Viewport("2560x1440@3", 2560, 1440, 3, ServerBenchLayoutCalculator.DRAWER_COLS_WIDE),
            new Viewport("2560x1440@4", 2560, 1440, 4, ServerBenchLayoutCalculator.DRAWER_COLS_WIDE)
    );

    @Test
    void allViewportsFitWithoutOverflowAndReplaceRightPanelInPlace() {
        for (Viewport vp : VIEWPORTS) {
            int guiW = ServerBenchLayoutCalculator.guiScaledWidth(vp.fbW(), vp.guiScale());
            int guiH = ServerBenchLayoutCalculator.guiScaledHeight(vp.fbH(), vp.guiScale());
            BenchScreenLayout layout = ServerBenchLayoutCalculator.compute(guiW, guiH);

            assertEquals(vp.expectedCols(), layout.drawerCols(), vp.label() + " drawerCols");
            assertEquals(8, layout.drawerRows(), vp.label() + " drawerRows");
            assertTrue(layout.drawerBounds().x() >= 0, vp.label() + " drawer left >= 0");
            assertTrue(layout.drawerBounds().y() >= 0, vp.label() + " drawer top >= 0");
            assertTrue(layout.drawerBounds().bottom() <= guiH, vp.label() + " drawer bottom <= guiH");

            assertTrue(layout.mainBounds().x() >= 0, vp.label() + " main left >= 0");
            assertTrue(layout.mainBounds().y() >= 0, vp.label() + " main top >= 0");
            assertTrue(layout.mainBounds().right() <= guiW,
                    vp.label() + " main right " + layout.mainBounds().right() + " <= " + guiW);
            assertTrue(layout.mainBounds().bottom() <= guiH,
                    vp.label() + " main bottom " + layout.mainBounds().bottom() + " <= " + guiH);

            // FIX 3 invariant: BLUEPRINTS replaces rightPanelBounds 1:1 in place.
            assertEquals(layout.rightPanelBounds(), layout.blueprintsBounds(),
                    vp.label() + " blueprintsBounds must equal rightPanelBounds");
            assertTrue(layout.blueprintsBounds().right() <= guiW, vp.label() + " blueprints right <= guiW");
            assertTrue(layout.blueprintsBounds().bottom() <= guiH, vp.label() + " blueprints bottom <= guiH");

            // Zero overlap between left drawer and main bench shell.
            assertFalse(layout.drawerBounds().intersects(layout.mainBounds()),
                    vp.label() + " drawer must not overlap main");

            // All inner panels lie strictly inside mainBounds.
            assertInside(layout.mainBounds(), layout.leftPanelBounds(), vp.label() + " leftPanel");
            assertInside(layout.mainBounds(), layout.centerPanelBounds(), vp.label() + " centerPanel");
            assertInside(layout.mainBounds(), layout.invPanelBounds(), vp.label() + " invPanel");
            assertInside(layout.mainBounds(), layout.statusPanelBounds(), vp.label() + " statusPanel");
            assertInside(layout.mainBounds(), layout.rightPanelBounds(), vp.label() + " rightPanel");

            // Drawer grid fits inside drawerBounds.
            Rect grid = new Rect(
                    layout.drawerGridX(),
                    layout.drawerGridY(),
                    layout.drawerGridWidth(),
                    layout.drawerGridHeight()
            );
            assertInside(layout.drawerBounds(), grid, vp.label() + " drawerGrid");
        }
    }

    @Test
    void allBenchAndInventorySlotsFitInsideMainBoundsWithoutOverlap() {
        BenchScreenLayout layout = ServerBenchLayoutCalculator.compute(427, 240);
        int mx = layout.mainBounds().x();
        int my = layout.mainBounds().y();

        for (int page = 0; page < ServerBenchEngine.DRIVE_PAGES; page++) {
            List<Rect> rects = new ArrayList<>();
            List<String> names = new ArrayList<>();

            // Base, Board, Bezel
            addSlot(rects, names, "BASE", mx + ServerBenchMenu.BASE_SLOT_X, my + ServerBenchMenu.BASE_SLOT_Y);
            addSlot(rects, names, "BOARD", mx + ServerBenchMenu.BOARD_SLOT_X, my + ServerBenchMenu.BOARD_SLOT_Y);
            addSlot(rects, names, "BEZEL", mx + ServerBenchMenu.BEZEL_SLOT_X, my + ServerBenchMenu.BEZEL_SLOT_Y);

            // Front 2x2
            for (int f = 0; f < ServerBenchEngine.FRONT_SLOT_COUNT; f++) {
                addSlot(rects, names, "FRONT_" + f,
                        mx + ServerBenchMenu.FRONT_START_X + (f % 2) * 18,
                        my + ServerBenchMenu.FRONT_START_Y + (f / 2) * 18);
            }

            // CPU 4
            for (int c = 0; c < ServerBenchEngine.CPU_SLOT_COUNT; c++) {
                addSlot(rects, names, "CPU_" + c,
                        mx + ServerBenchMenu.CPU_START_X + c * 18,
                        my + ServerBenchMenu.CPU_START_Y);
            }

            // EXP 4x2
            for (int e = 0; e < ServerBenchEngine.EXP_SLOT_COUNT; e++) {
                addSlot(rects, names, "EXP_" + e,
                        mx + ServerBenchMenu.EXP_START_X + (e % ServerBenchMenu.EXP_COLS) * 18,
                        my + ServerBenchMenu.EXP_START_Y + (e / ServerBenchMenu.EXP_COLS) * 18);
            }

            // RAM 12x2
            for (int r = 0; r < ServerBenchEngine.RAM_SLOT_COUNT; r++) {
                addSlot(rects, names, "RAM_" + r,
                        mx + ServerBenchMenu.RAM_START_X + (r % ServerBenchMenu.RAM_COLS) * 18,
                        my + ServerBenchMenu.RAM_START_Y + (r / ServerBenchMenu.RAM_COLS) * 18);
            }

            // Drives on current page (10x2)
            for (int d = 0; d < ServerBenchEngine.DRIVES_PER_PAGE; d++) {
                int col = d % ServerBenchEngine.DRIVES_PER_ROW;
                int row = d / ServerBenchEngine.DRIVES_PER_ROW;
                addSlot(rects, names, "DRV_P" + page + "_" + d,
                        mx + ServerBenchMenu.DRIVE_START_X + col * 18,
                        my + ServerBenchMenu.DRIVE_START_Y + row * 18);
            }

            // Player inventory 9x3 + hotbar
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 9; col++) {
                    addSlot(rects, names, "INV_" + row + "_" + col,
                            mx + ServerBenchMenu.INV_LEFT_X + col * 18,
                            my + ServerBenchMenu.INV_TOP_Y + row * 18);
                }
            }
            for (int col = 0; col < 9; col++) {
                addSlot(rects, names, "HOTBAR_" + col,
                        mx + ServerBenchMenu.INV_LEFT_X + col * 18,
                        my + ServerBenchMenu.INV_TOP_Y + 58);
            }

            for (int i = 0; i < rects.size(); i++) {
                assertInside(layout.mainBounds(), rects.get(i), names.get(i));
                for (int j = i + 1; j < rects.size(); j++) {
                    assertFalse(rects.get(i).intersects(rects.get(j)),
                            "Slot overlap between " + names.get(i) + " and " + names.get(j));
                }
            }

            // Drive pager buttons must not overlap drive slots.
            Rect pager = new Rect(
                    mx + ServerBenchLayoutCalculator.PAGER_X,
                    my + ServerBenchLayoutCalculator.PAGER_Y,
                    ServerBenchLayoutCalculator.PAGER_BTN_W * 2 + 2,
                    ServerBenchLayoutCalculator.PAGER_BTN_H
            );
            assertInside(layout.centerPanelBounds(), pager, "DRIVE_PAGER");
            for (int i = 0; i < rects.size(); i++) {
                assertFalse(pager.intersects(rects.get(i)), "Pager overlaps " + names.get(i));
            }
        }
    }

    private static void addSlot(List<Rect> rects, List<String> names, String name, int x, int y) {
        rects.add(new Rect(x, y, 16, 16));
        names.add(name);
    }

    private static void assertInside(Rect outer, Rect inner, String label) {
        assertTrue(inner.x() >= outer.x() && inner.y() >= outer.y()
                        && inner.right() <= outer.right() && inner.bottom() <= outer.bottom(),
                label + " " + inner + " must lie inside " + outer);
    }
}
