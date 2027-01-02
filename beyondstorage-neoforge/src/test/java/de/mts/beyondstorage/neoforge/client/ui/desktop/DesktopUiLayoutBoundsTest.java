package de.mts.beyondstorage.neoforge.client.ui.desktop;

import de.mts.beyondstorage.neoforge.client.ui.desktop.DesktopViewportLayout.Rect;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Pure-Java headless audit verifying responsive bounds, slot anchors, app metadata,
 * and emoji-/Vanilla-GUI-free source hygiene for the BeyondOS desktop UI.
 */
final class DesktopUiLayoutBoundsTest {
    private record Viewport(String label, int fbW, int fbH, int guiScale, int guiW, int guiH) {
    }

    private static final List<Viewport> VIEWPORTS = List.of(
            new Viewport("854x480@2", 854, 480, 2, 427, 240),
            new Viewport("854x480@3", 854, 480, 3, 285, 160),
            new Viewport("854x480@4", 854, 480, 4, 214, 120),
            new Viewport("1920x1080@2", 1920, 1080, 2, 960, 540),
            new Viewport("1920x1080@3", 1920, 1080, 3, 640, 360),
            new Viewport("1920x1080@4", 1920, 1080, 4, 480, 270),
            new Viewport("2560x1440@2", 2560, 1440, 2, 1280, 720),
            new Viewport("2560x1440@3", 2560, 1440, 3, 854, 480),
            new Viewport("2560x1440@4", 2560, 1440, 4, 640, 360)
    );

    private static final Path UI_DESKTOP_DIR =
            Path.of("src/main/java/de/mts/beyondstorage/neoforge/client/ui/desktop");
    private static final Path SCREEN_DESKTOP_DIR =
            Path.of("src/main/java/de/mts/beyondstorage/neoforge/client/screen/desktop");
    private static final Path PATCH_TOOL_SCREEN =
            Path.of("src/main/java/de/mts/beyondstorage/neoforge/client/screen/PatchToolPopupScreen.java");

    @Test
    void allViewportsFitWithoutClippingOrOverlap() {
        for (Viewport vp : VIEWPORTS) {
            assertEquals(vp.guiW(), (int) Math.ceil((double) vp.fbW() / vp.guiScale()),
                    vp.label() + " expected Minecraft ceil-divided scaled width");
            assertEquals(vp.guiH(), (int) Math.ceil((double) vp.fbH() / vp.guiScale()),
                    vp.label() + " expected Minecraft ceil-divided scaled height");

            for (boolean withInspector : new boolean[]{false, true}) {
                String ctx = vp.label() + " (" + vp.guiW() + "x" + vp.guiH() + ", inspector=" + withInspector + ")";
                DesktopViewportLayout layout = DesktopViewportLayout.compute(vp.guiW(), vp.guiH(), withInspector);
                Rect screen = new Rect(0, 0, vp.guiW(), vp.guiH());

                assertInside(screen, layout.window(), ctx + " window");
                assertInside(screen, layout.titlebar(), ctx + " titlebar");
                assertInside(screen, layout.sidebar(), ctx + " sidebar");
                assertInside(screen, layout.content(), ctx + " content");
                assertInside(layout.window(), layout.titlebar(), ctx + " titlebar inside window");
                assertInside(layout.window(), layout.sidebar(), ctx + " sidebar inside window");
                assertInside(layout.window(), layout.content(), ctx + " content inside window");

                assertNoOverlap(layout.sidebar(), layout.content(), ctx + " sidebar vs content");
                assertNoOverlap(layout.titlebar(), layout.sidebar(), ctx + " titlebar vs sidebar");
                assertNoOverlap(layout.titlebar(), layout.content(), ctx + " titlebar vs content");

                if (layout.inspectorVisible()) {
                    assertInside(screen, layout.inspector(), ctx + " inspector");
                    assertInside(layout.window(), layout.inspector(), ctx + " inspector inside window");
                    assertNoOverlap(layout.titlebar(), layout.inspector(), ctx + " titlebar vs inspector");
                    assertNoOverlap(layout.sidebar(), layout.inspector(), ctx + " sidebar vs inspector");
                    assertNoOverlap(layout.content(), layout.inspector(), ctx + " content vs inspector");
                } else {
                    assertEquals(0, layout.inspector().w(), ctx + " hidden inspector width must be 0");
                }

                if (vp.guiW() >= 427 && vp.guiH() >= 240) {
                    Rect invGrid = new Rect(
                            layout.storageSlotAnchorX(),
                            layout.storageSlotAnchorY(),
                            DesktopViewportLayout.PLAYER_INV_W,
                            DesktopViewportLayout.PLAYER_INV_H
                    );
                    Rect craftGrid = new Rect(
                            layout.craftingGridAnchorX(),
                            layout.craftingGridAnchorY(),
                            DesktopViewportLayout.CRAFT_GRID_W,
                            DesktopViewportLayout.CRAFT_GRID_H
                    );
                    assertInside(layout.window(), invGrid, ctx + " storageSlotAnchor/invGrid");
                    assertInside(layout.window(), craftGrid, ctx + " craftingGridAnchor/craftGrid");
                    assertNoOverlap(invGrid, craftGrid, ctx + " invGrid vs craftGrid");
                }
            }
        }
    }

    @Test
    void allSevenDesktopAppsHaveNonBlankEmojiFreeLabels() {
        assertEquals(7, DesktopAppId.count(), "Expected exactly 7 DesktopAppId entries");
        assertEquals(7, DesktopAppId.VALUES.length, "Expected 7 entries in DesktopAppId.VALUES");

        for (DesktopAppId app : DesktopAppId.VALUES) {
            assertNotNull(app, "DesktopAppId entry must not be null");
            assertCleanLabel(app.name() + ".sidebarLabel", app.sidebarLabel());
            assertCleanLabel(app.name() + ".compactLabel", app.compactLabel());
            assertCleanLabel(app.name() + ".subtitle", app.subtitle());
            assertEquals(app.sidebarLabel(), app.label(false), app.name() + " label(false)");
            assertEquals(app.compactLabel(), app.label(true), app.name() + " label(true)");
            assertEquals(app, DesktopAppId.fromOrdinal(app.ordinal()), app.name() + " fromOrdinal roundtrip");
        }
    }

    @Test
    void desktopUiAndPatchToolSourcesContainNoEmojisOrVanillaGuiTextures() throws IOException {
        List<Path> files = new ArrayList<>();
        collectJavaFiles(UI_DESKTOP_DIR, files);
        collectJavaFiles(SCREEN_DESKTOP_DIR, files);
        assertTrue(Files.isRegularFile(PATCH_TOOL_SCREEN), "Missing PatchToolPopupScreen.java: " + PATCH_TOOL_SCREEN);
        files.add(PATCH_TOOL_SCREEN);
        assertFalse(files.isEmpty(), "Expected desktop UI Java source files");

        List<String> violations = new ArrayList<>();
        for (Path file : files) {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            for (int i = 0; i < text.length(); ) {
                int cp = text.codePointAt(i);
                if (Character.isSupplementaryCodePoint(cp)) {
                    violations.add(file + ": supplementary/emoji codepoint U+" + Integer.toHexString(cp));
                    break;
                }
                i += Character.charCount(cp);
            }
            if (text.contains("textures/gui")) {
                violations.add(file + ": forbidden Vanilla 'textures/gui' reference");
            }
        }
        if (!violations.isEmpty()) {
            fail("Desktop UI source hygiene violations:\n" + String.join("\n", violations));
        }
    }

    @Test
    void twentyRackFloorplanAutoLayoutAndFitToView() {
        int[] vlans = {10, 20, 30, 40, 50};
        List<InteractiveTopologyCanvas.TopologyNodeView> nodes = new ArrayList<>(60);
        List<InteractiveTopologyCanvas.TopologyLinkView> links = new ArrayList<>(40);
        List<InteractiveTopologyCanvas.TopologyTrunkView> trunks = new ArrayList<>(25);

        long nodeId = 1L;
        long linkId = 1L;
        for (int r = 0; r < 20; r++) {
            String rackLabel = (r + 1 < 10 ? "RACK 0" : "RACK ") + (r + 1);
            int vlan = vlans[r % vlans.length];
            long rackId = 100L + r;

            long swId = nodeId++;
            long srv1Id = nodeId++;
            long srv2Id = nodeId++;

            nodes.add(new InteractiveTopologyCanvas.TopologyNodeView(
                    swId, "sw-" + (r + 1) + "-leaf", "10.0." + vlan + ".1",
                    (byte) 2, InteractiveTopologyCanvas.TIER_LEAF, vlan, true, false,
                    2, 24, 0, "Leaf Switch " + rackLabel, r, rackId, rackLabel, 31));
            nodes.add(new InteractiveTopologyCanvas.TopologyNodeView(
                    srv1Id, "srv-" + (r + 1) + "a", "10.0." + vlan + ".11",
                    (byte) 3, InteractiveTopologyCanvas.TIER_ENDPOINT, vlan, true, false,
                    1, 2, 0, "Server A " + rackLabel, r, rackId, rackLabel, 12));
            nodes.add(new InteractiveTopologyCanvas.TopologyNodeView(
                    srv2Id, "srv-" + (r + 1) + "b", "10.0." + vlan + ".12",
                    (byte) 3, InteractiveTopologyCanvas.TIER_ENDPOINT, vlan, true, false,
                    1, 2, 0, "Server B " + rackLabel, r, rackId, rackLabel, 4));

            links.add(new InteractiveTopologyCanvas.TopologyLinkView(
                    linkId++, swId, 0, srv1Id, 0, 10_000L, 42, false, false, false, false, vlan, "10G"));
            links.add(new InteractiveTopologyCanvas.TopologyLinkView(
                    linkId++, swId, 1, srv2Id, 0, 10_000L, 18, false, false, false, false, vlan, "10G"));
        }

        // 16 same-row trunks (4 per row across 5-column rows) + 9 cross-row vertical riser trunks = 25 total.
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 4; col++) {
                int a = row * 5 + col + 1;
                int b = a + 1;
                String labelA = (a < 10 ? "RACK 0" : "RACK ") + a;
                String labelB = (b < 10 ? "RACK 0" : "RACK ") + b;
                boolean mpo = (col == 0);
                boolean copper = (col == 3);
                String cable = mpo ? "MPO 400G" : (copper ? "CAT6A 10G" : "OM4 100G");
                long mbps = mpo ? 400_000L : (copper ? 10_000L : 100_000L);
                int used = (col == 2) ? 0 : (col == 1 ? 2 : 1);
                int total = (col == 1) ? 2 : 1;
                trunks.add(new InteractiveTopologyCanvas.TopologyTrunkView(
                        labelA, labelB, cable, mbps, used, total, !copper, copper, cable + " " + used + "/" + total));
            }
        }
        for (int i = 0; i < 9; i++) {
            int a = (i % 15) + 1;
            int b = a + 5;
            String labelA = (a < 10 ? "RACK 0" : "RACK ") + a;
            String labelB = (b < 10 ? "RACK 0" : "RACK ") + b;
            trunks.add(new InteractiveTopologyCanvas.TopologyTrunkView(
                    labelA, labelB, "OS2 100G", 100_000L, 1, 2, true, false, "OS2 100G 1/2"));
        }

        assertEquals(60, nodes.size());
        assertEquals(25, trunks.size());

        assertEquals(0.10f, InteractiveTopologyCanvas.MIN_ZOOM, 0.0001f);

        InteractiveTopologyCanvas canvas = new InteractiveTopologyCanvas();
        canvas.setData(nodes, links, trunks, true);

        // Standard wide viewport (960x540 class canvas).
        canvas.fitToView(10, 20, 820, 440);
        assertEquals(4, canvas.getRackRowCount(), "20 racks should lay out into a 4x5 datacenter grid");
        assertEquals(20, canvas.getRackEnclosureCount(), "Expected 20 distinct rack enclosures");
        assertEquals(25, canvas.getTrunkCount(), "Expected all 25 physical trunks registered");
        assertFalse(canvas.hasOverlappingRackEnclosures(), "Rack enclosures must not overlap");
        assertTrue(canvas.getZoom() >= InteractiveTopologyCanvas.MIN_ZOOM
                        && canvas.getZoom() <= InteractiveTopologyCanvas.MAX_ZOOM,
                "Zoom must stay clamped within [MIN_ZOOM, MAX_ZOOM], got " + canvas.getZoom());
        assertTrue(canvas.areAllRackEnclosuresInsideViewport(),
                "All 20 rack enclosures must fit inside 820x440 viewport after fitToView");

        // Tight 854x480 GUI scale 2 (427x240) desktop content canvas.
        canvas.fitToView(84, 38, 335, 130);
        assertTrue(canvas.getZoom() >= InteractiveTopologyCanvas.MIN_ZOOM
                        && canvas.getZoom() <= InteractiveTopologyCanvas.MAX_ZOOM,
                "Tight viewport zoom must stay clamped within [MIN_ZOOM, MAX_ZOOM], got " + canvas.getZoom());
        assertTrue(canvas.areAllRackEnclosuresInsideViewport(),
                "All 20 rack enclosures must fit inside tight 335x130 viewport (854x480@2) at zoom=" + canvas.getZoom());

        canvas.setHighlightedVlan(20);
        assertEquals(20, canvas.getHighlightedVlan());
        canvas.setHighlightedVlan(0);
        assertEquals(0, canvas.getHighlightedVlan());
    }

    private static void collectJavaFiles(Path dir, List<Path> out) throws IOException {
        assertTrue(Files.isDirectory(dir), "Expected directory to exist: " + dir.toAbsolutePath());
        try (Stream<Path> stream = Files.list(dir)) {
            List<Path> found = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".java"))
                    .sorted()
                    .toList();
            assertFalse(found.isEmpty(), "Expected .java files in " + dir);
            out.addAll(found);
        }
    }

    private static void assertCleanLabel(String label, String value) {
        assertNotNull(value, label + " must not be null");
        assertFalse(value.isBlank(), label + " must not be blank");
        for (int i = 0; i < value.length(); ) {
            int cp = value.codePointAt(i);
            if (Character.isSupplementaryCodePoint(cp)) {
                fail("Supplementary/emoji codepoint U+" + Integer.toHexString(cp) + " in " + label + ": " + value);
            }
            i += Character.charCount(cp);
        }
    }

    private static void assertInside(Rect outer, Rect inner, String label) {
        assertTrue(inner.w() >= 0 && inner.h() >= 0, label + " must have non-negative dimensions: " + inner);
        assertTrue(inner.x() >= outer.x()
                        && inner.y() >= outer.y()
                        && inner.right() <= outer.right()
                        && inner.bottom() <= outer.bottom(),
                label + " " + inner + " must lie strictly inside " + outer);
    }

    private static void assertNoOverlap(Rect a, Rect b, String label) {
        if (a.isEmpty() || b.isEmpty()) {
            return;
        }
        boolean overlaps = a.x() < b.right() && a.right() > b.x() && a.y() < b.bottom() && a.bottom() > b.y();
        assertFalse(overlaps, label + " overlap between " + a + " and " + b);
    }
}
