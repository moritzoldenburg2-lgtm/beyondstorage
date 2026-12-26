package de.mts.beyondstorage.neoforge.client.renderer;

import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.CompareOp;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.client.locator.ServerLocatorBeaconManager;
import de.mts.beyondstorage.neoforge.client.locator.ServerLocatorBeaconManager.BeaconTarget;
import de.mts.beyondstorage.neoforge.client.ui.SharpPanel;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.LayeringTransform;
import net.minecraft.client.renderer.rendertype.OutputTarget;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterRenderPipelinesEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.jspecify.annotations.Nullable;

/**
 * HP iLO Locator Beacon 3D world wireframe renderer + minimal HUD chip.
 *
 * <p>Emits <strong>0 render cost</strong> whenever {@link ServerLocatorBeaconManager#isActive()} is
 * {@code false}. Renders a smooth 1.5s pulsing cyan/sky-blue ({@code #22D3EE} ↔ {@code #7DD3FC})
 * 3D wireframe box with both a visible outer pass and a subtle depth-bypassed X-ray pass, plus a
 * zero-frame-formatting HUD chip updated strictly on target or player block-position delta.
 */
public final class ServerLocatorBeaconRenderer {
    private static final Identifier HUD_LAYER_ID =
            Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "locator_beacon_hud");
    private static final ContextKey<BeaconRenderData> RENDER_KEY =
            new ContextKey<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "locator_beacon_render"));

    public static final RenderPipeline LOCATOR_XRAY_LINES_PIPELINE =
            RenderPipeline.builder(RenderPipelines.LINES_SNIPPET)
                    .withLocation(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "pipeline/locator_xray_lines"))
                    .withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, false))
                    .build();

    private static final RenderType LOCATOR_XRAY_LINES = RenderType.create(
            "beyondstorage_locator_xray_lines",
            RenderSetup.builder(LOCATOR_XRAY_LINES_PIPELINE)
                    .setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING)
                    .setOutputTarget(OutputTarget.ITEM_ENTITY_TARGET)
                    .createRenderSetup()
    );

    private static final double PULSE_PERIOD_MS = 1_500.0;
    private static final int COLOR_CYAN = 0x0022D3EE;
    private static final int COLOR_SKY = 0x007DD3FC;

    // Zero-frame-formatting HUD cache (rebuilt strictly on target or player BlockPos change)
    private static @Nullable BeaconTarget cachedTarget;
    private static int cachedPlayerBlockX = Integer.MIN_VALUE;
    private static int cachedPlayerBlockY = Integer.MIN_VALUE;
    private static int cachedPlayerBlockZ = Integer.MIN_VALUE;
    private static String cachedHudLine = "";
    private static int cachedHudWidth = 120;

    private record BeaconRenderData(
            double minX, double minY, double minZ,
            double maxX, double maxY, double maxZ,
            Vec3 cameraPos,
            float lineWidth,
            int primaryColor,
            int xrayColor
    ) {
    }

    private ServerLocatorBeaconRenderer() {
    }

    public static void onRegisterRenderPipelines(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(LOCATOR_XRAY_LINES_PIPELINE);
    }

    public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, HUD_LAYER_ID, ServerLocatorBeaconRenderer::renderHud);
    }

    public static void onClientTickPost(ClientTickEvent.Post event) {
        ServerLocatorBeaconManager mgr = ServerLocatorBeaconManager.getInstance();
        if (!mgr.isActive()) {
            if (cachedTarget != null) {
                clearHudCache();
            }
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Identifier dimId = (mc.level != null && mc.player != null)
                ? mc.level.dimension().identifier()
                : null;
        mgr.onClientDimensionObserved(dimId);
        if (!mgr.isActive()) {
            clearHudCache();
        }
    }

    public static void onExtractLevelRenderState(ExtractLevelRenderStateEvent event) {
        ServerLocatorBeaconManager mgr = ServerLocatorBeaconManager.getInstance();
        if (!mgr.isActive()) {
            return;
        }
        Identifier currentDim = event.getLevel().dimension().identifier();
        mgr.onClientDimensionObserved(currentDim);
        BeaconTarget target = mgr.getActiveTarget();
        if (target == null) {
            clearHudCache();
            return;
        }

        AABB box = ServerLocatorBeaconManager.computeWorldBounds(target);
        Vec3 cam = event.getCamera().position();
        float baseLw = Minecraft.getInstance().gameRenderer.getGameRenderState().windowRenderState.appropriateLineWidth;
        float lw = Math.max(2.0f, baseLw * 1.25f);

        // Smooth sine pulse (~1.5 s period): color #22D3EE <-> #7DD3FC, alpha 0.35..1.0
        double phase = ((Util.getMillis() % 60_000L) / PULSE_PERIOD_MS) * (Math.PI * 2.0);
        double wave = 0.5 + 0.5 * Math.sin(phase);
        int rgb = lerpRgb(COLOR_CYAN, COLOR_SKY, wave);
        int primaryAlpha = (int) Math.round((0.35 + 0.65 * wave) * 255.0);
        int xrayAlpha = (int) Math.round((0.14 + 0.24 * wave) * 255.0);
        int primaryArgb = (Math.clamp(primaryAlpha, 0, 255) << 24) | rgb;
        int xrayArgb = (Math.clamp(xrayAlpha, 0, 255) << 24) | rgb;

        event.getRenderState().setRenderData(RENDER_KEY, new BeaconRenderData(
                box.minX, box.minY, box.minZ,
                box.maxX, box.maxY, box.maxZ,
                cam, lw, primaryArgb, xrayArgb
        ));
    }

    public static void onSubmitCustomGeometry(SubmitCustomGeometryEvent event) {
        LevelRenderState levelState = event.getLevelRenderState();
        BeaconRenderData data = levelState.getRenderData(RENDER_KEY);
        if (data == null) {
            return;
        }
        double cx = data.cameraPos().x;
        double cy = data.cameraPos().y;
        double cz = data.cameraPos().z;
        float x0 = (float) (data.minX() - cx);
        float y0 = (float) (data.minY() - cy);
        float z0 = (float) (data.minZ() - cz);
        float x1 = (float) (data.maxX() - cx);
        float y1 = (float) (data.maxY() - cy);
        float z1 = (float) (data.maxZ() - cz);
        float lw = data.lineWidth();

        // Subtle through-wall X-ray wireframe pass
        event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(), LOCATOR_XRAY_LINES,
                (pose, vc) -> drawWireBox(pose, vc, x0, y0, z0, x1, y1, z1, data.xrayColor(), Math.max(1.5f, lw * 0.85f)));

        // Crisp depth-tested visible outer wireframe pass
        event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(), RenderTypes.linesTranslucent(),
                (pose, vc) -> drawWireBox(pose, vc, x0, y0, z0, x1, y1, z1, data.primaryColor(), lw));
    }

    private static void renderHud(GuiGraphicsExtractor g, DeltaTracker deltaTracker) {
        ServerLocatorBeaconManager mgr = ServerLocatorBeaconManager.getInstance();
        if (!mgr.isActive()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            mgr.onClientDimensionObserved(null);
            clearHudCache();
            return;
        }
        mgr.onClientDimensionObserved(mc.level.dimension().identifier());
        BeaconTarget target = mgr.getActiveTarget();
        if (target == null) {
            clearHudCache();
            return;
        }

        BlockPos playerBlock = mc.player.blockPosition();
        int px = playerBlock.getX();
        int py = playerBlock.getY();
        int pz = playerBlock.getZ();
        Font font = mc.font;

        if (!target.equals(cachedTarget)
                || px != cachedPlayerBlockX
                || py != cachedPlayerBlockY
                || pz != cachedPlayerBlockZ) {
            rebuildHudCache(font, target, px, py, pz);
        }

        int chipW = cachedHudWidth;
        int chipH = 16;
        int x = (g.guiWidth() - chipW) / 2;
        int y = 6;

        SharpPanel.draw(g, x, y, chipW, chipH, UiTokens.BG_DEEP, UiTokens.ACCENT_CYAN, false);
        g.text(font, cachedHudLine, x + 5, y + 4, UiTokens.ACCENT_CYAN, false);
    }

    private static void rebuildHudCache(Font font, BeaconTarget target, int px, int py, int pz) {
        cachedTarget = target;
        cachedPlayerBlockX = px;
        cachedPlayerBlockY = py;
        cachedPlayerBlockZ = pz;

        BlockPos tp = target.rackPos();
        double dx = (tp.getX() + 0.5) - (px + 0.5);
        double dy = (tp.getY() + 0.5) - (py + 0.5);
        double dz = (tp.getZ() + 0.5) - (pz + 0.5);
        int distMeters = (int) Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz));

        String prefix = I18n.exists("beyondstorage.ui.locator.hud_prefix")
                ? I18n.get("beyondstorage.ui.locator.hud_prefix")
                : "LOCATOR";
        cachedHudLine = prefix + ": " + target.label()
                + " (" + tp.getX() + ", " + tp.getY() + ", " + tp.getZ()
                + " · " + distMeters + "m)";
        cachedHudWidth = Math.max(96, font.width(cachedHudLine) + 10);
    }

    private static void clearHudCache() {
        cachedTarget = null;
        cachedPlayerBlockX = Integer.MIN_VALUE;
        cachedPlayerBlockY = Integer.MIN_VALUE;
        cachedPlayerBlockZ = Integer.MIN_VALUE;
        cachedHudLine = "";
    }

    private static int lerpRgb(int rgbA, int rgbB, double t) {
        int rA = (rgbA >> 16) & 0xFF;
        int gA = (rgbA >> 8) & 0xFF;
        int bA = rgbA & 0xFF;
        int rB = (rgbB >> 16) & 0xFF;
        int gB = (rgbB >> 8) & 0xFF;
        int bB = rgbB & 0xFF;
        int r = Math.clamp((int) Math.round(rA + (rB - rA) * t), 0, 255);
        int g = Math.clamp((int) Math.round(gA + (gB - gA) * t), 0, 255);
        int b = Math.clamp((int) Math.round(bA + (bB - bA) * t), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    private static void drawWireBox(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            int argb,
            float lw
    ) {
        // Bottom ring
        drawLine(pose, vc, x0, y0, z0, x1, y0, z0, argb, lw);
        drawLine(pose, vc, x1, y0, z0, x1, y0, z1, argb, lw);
        drawLine(pose, vc, x1, y0, z1, x0, y0, z1, argb, lw);
        drawLine(pose, vc, x0, y0, z1, x0, y0, z0, argb, lw);
        // Top ring
        drawLine(pose, vc, x0, y1, z0, x1, y1, z0, argb, lw);
        drawLine(pose, vc, x1, y1, z0, x1, y1, z1, argb, lw);
        drawLine(pose, vc, x1, y1, z1, x0, y1, z1, argb, lw);
        drawLine(pose, vc, x0, y1, z1, x0, y1, z0, argb, lw);
        // Vertical pillars
        drawLine(pose, vc, x0, y0, z0, x0, y1, z0, argb, lw);
        drawLine(pose, vc, x1, y0, z0, x1, y1, z0, argb, lw);
        drawLine(pose, vc, x1, y0, z1, x1, y1, z1, argb, lw);
        drawLine(pose, vc, x0, y0, z1, x0, y1, z1, argb, lw);
    }

    private static void drawLine(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            int argb,
            float lineWidth
    ) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float nx = len > 0.0f ? dx / len : 0.0f;
        float ny = len > 0.0f ? dy / len : 1.0f;
        float nz = len > 0.0f ? dz / len : 0.0f;
        vc.addVertex(pose, x0, y0, z0).setColor(argb).setNormal(pose, nx, ny, nz).setLineWidth(lineWidth);
        vc.addVertex(pose, x1, y1, z1).setColor(argb).setNormal(pose, nx, ny, nz).setLineWidth(lineWidth);
    }
}
