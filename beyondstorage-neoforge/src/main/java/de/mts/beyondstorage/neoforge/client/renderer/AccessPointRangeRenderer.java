package de.mts.beyondstorage.neoforge.client.renderer;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

/**
 * Renders a temporary 15-second cyan ({@code #22D3EE}) Chebyshev chunk-boundary wireframe around an
 * {@code access_point} when the player clicks {@code [SHOW RANGE]} inside {@code AccessPointScreen}.
 * Uses Minecraft {@code 26.1.2}'s {@link ExtractLevelRenderStateEvent} + {@link SubmitCustomGeometryEvent}.
 */
public final class AccessPointRangeRenderer {
    public static final long PREVIEW_DURATION_MS = 15_000L;

    private static final ContextKey<PreviewRenderData> PREVIEW_KEY =
            new ContextKey<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "ap_range_preview"));

    private static volatile @Nullable ActivePreview activePreview;

    private record ActivePreview(Identifier dimensionId, int centerChunkX, int centerChunkZ, int rangeChunks, long expiresAtMs) {
    }

    private record PreviewRenderData(
            int minX, int maxX,
            int minZ, int maxZ,
            int baseY, int topY,
            Vec3 cameraPos,
            float lineWidth
    ) {
    }

    private AccessPointRangeRenderer() {
    }

    public static void showPreview(Identifier dimensionId, BlockPos apPos, int rangeChunks) {
        long expires = System.currentTimeMillis() + PREVIEW_DURATION_MS;
        activePreview = new ActivePreview(dimensionId, apPos.getX() >> 4, apPos.getZ() >> 4, Math.max(1, rangeChunks), expires);
    }

    public static void clearPreview() {
        activePreview = null;
    }

    public static boolean isPreviewActive() {
        ActivePreview p = activePreview;
        return p != null && System.currentTimeMillis() < p.expiresAtMs();
    }

    public static void onExtractLevelRenderState(ExtractLevelRenderStateEvent event) {
        ActivePreview p = activePreview;
        if (p == null) {
            return;
        }
        if (System.currentTimeMillis() >= p.expiresAtMs()) {
            activePreview = null;
            return;
        }
        if (!event.getLevel().dimension().identifier().equals(p.dimensionId())) {
            return;
        }
        int minX = (p.centerChunkX() - p.rangeChunks()) << 4;
        int maxX = ((p.centerChunkX() + p.rangeChunks() + 1) << 4);
        int minZ = (p.centerChunkZ() - p.rangeChunks()) << 4;
        int maxZ = ((p.centerChunkZ() + p.rangeChunks() + 1) << 4);
        Vec3 cam = event.getCamera().position();
        int baseY = Math.max(event.getLevel().getMinY(), (int) Math.floor(cam.y) - 16);
        int topY = Math.min(event.getLevel().getMaxY(), (int) Math.floor(cam.y) + 32);
        float lineWidth = Minecraft.getInstance().gameRenderer.getGameRenderState().windowRenderState.appropriateLineWidth;

        event.getRenderState().setRenderData(PREVIEW_KEY, new PreviewRenderData(
                minX, maxX, minZ, maxZ, baseY, topY, cam, Math.max(1.5f, lineWidth)
        ));
    }

    public static void onSubmitCustomGeometry(SubmitCustomGeometryEvent event) {
        LevelRenderState levelState = event.getLevelRenderState();
        PreviewRenderData data = levelState.getRenderData(PREVIEW_KEY);
        if (data == null) {
            return;
        }
        event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(), RenderTypes.lines(), (pose, vc) -> {
            double cx = data.cameraPos().x;
            double cy = data.cameraPos().y;
            double cz = data.cameraPos().z;
            float x0 = (float) (data.minX() - cx);
            float x1 = (float) (data.maxX() - cx);
            float z0 = (float) (data.minZ() - cz);
            float z1 = (float) (data.maxZ() - cz);
            float y0 = (float) (data.baseY() - cy);
            float y1 = (float) (data.topY() - cy);
            float lw = data.lineWidth();
            int color = UiTokens.ACCENT_CYAN;

            // Corner vertical pillars
            drawLine(pose, vc, x0, y0, z0, x0, y1, z0, color, lw);
            drawLine(pose, vc, x1, y0, z0, x1, y1, z0, color, lw);
            drawLine(pose, vc, x1, y0, z1, x1, y1, z1, color, lw);
            drawLine(pose, vc, x0, y0, z1, x0, y1, z1, color, lw);

            // Horizontal rings every 8 blocks for crisp spatial depth perception
            for (int y = data.baseY(); y <= data.topY(); y += 8) {
                float yf = (float) (y - cy);
                drawLine(pose, vc, x0, yf, z0, x1, yf, z0, color, lw);
                drawLine(pose, vc, x1, yf, z0, x1, yf, z1, color, lw);
                drawLine(pose, vc, x1, yf, z1, x0, yf, z1, color, lw);
                drawLine(pose, vc, x0, yf, z1, x0, yf, z0, color, lw);
            }
            // Top cap ring
            drawLine(pose, vc, x0, y1, z0, x1, y1, z0, color, lw);
            drawLine(pose, vc, x1, y1, z0, x1, y1, z1, color, lw);
            drawLine(pose, vc, x1, y1, z1, x0, y1, z1, color, lw);
            drawLine(pose, vc, x0, y1, z1, x0, y1, z0, color, lw);
        });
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
