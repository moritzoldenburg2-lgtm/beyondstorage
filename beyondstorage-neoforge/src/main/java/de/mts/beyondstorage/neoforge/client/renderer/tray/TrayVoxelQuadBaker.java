package de.mts.beyondstorage.neoforge.client.renderer.tray;

import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.neoforged.neoforge.client.model.quad.MutableQuad;

import java.util.List;

/**
 * Bakes an immutable flat-primitive {@link TrayRenderPlan} ONCE into a pre-baked
 * {@code List<BlockStateModelPart>} for zero-allocation frame submission in MC 26.1.2.
 */
public final class TrayVoxelQuadBaker {
    private static final float PX = 1.0f / 16.0f;
    private static final float UV_MIN = 0.001f;
    private static final float UV_MAX = 0.999f;

    // Cool industrial JAPPA directional shading multipliers (never collapses to #000000).
    private static final float SHADE_UP = 1.00f;
    private static final float SHADE_DOWN = 0.62f;
    private static final float SHADE_NORTH_SOUTH = 0.86f;
    private static final float SHADE_WEST_EAST = 0.74f;
    private static final float BRUSHED_UP_BOOST = 1.12f;

    private TrayVoxelQuadBaker() {
    }

    /**
     * Bakes {@code plan} using the given solid-white sprite material.
     * Returns an immutable singleton {@link List} holding the baked {@link BlockStateModelPart}.
     */
    public static List<BlockStateModelPart> bake(TrayRenderPlan plan, Material.Baked whiteMat) {
        if (plan.boxCount() == 0) {
            return List.of();
        }
        QuadCollection.Builder builder = new QuadCollection.Builder();
        MutableQuad mq = new MutableQuad();

        int count = plan.boxCount();
        for (int i = 0; i < count; i++) {
            float x0 = plan.minX(i) * PX;
            float y0 = plan.minY(i) * PX;
            float z0 = plan.minZ(i) * PX;
            float x1 = plan.maxX(i) * PX;
            float y1 = plan.maxY(i) * PX;
            float z1 = plan.maxZ(i) * PX;
            int argb = plan.argb(i);
            byte flags = plan.flags(i);

            boolean shaded = (flags & TrayRenderPlan.FLAG_SHADED) != 0;
            boolean brushed = (flags & TrayRenderPlan.FLAG_BRUSHED_SHEATH) != 0;
            boolean emissive = (flags & TrayRenderPlan.FLAG_EMISSIVE) != 0;
            int emission = emissive ? 15 : 0;

            int cUp = shaded ? scaleRgb(argb, brushed ? BRUSHED_UP_BOOST : SHADE_UP, 20, 24, 32) : argb;
            int cDown = shaded ? scaleRgb(argb, SHADE_DOWN, 20, 24, 32) : argb;
            int cNs = shaded ? scaleRgb(argb, SHADE_NORTH_SOUTH, 22, 26, 34) : argb;
            int cWe = shaded ? scaleRgb(argb, SHADE_WEST_EAST, 21, 25, 33) : argb;

            // UP (+Y)
            emitQuad(builder, mq, whiteMat, cUp, shaded, emission,
                    x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
            // DOWN (-Y)
            emitQuad(builder, mq, whiteMat, cDown, shaded, emission,
                    x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1);
            // NORTH (-Z)
            emitQuad(builder, mq, whiteMat, cNs, shaded, emission,
                    x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0);
            // SOUTH (+Z)
            emitQuad(builder, mq, whiteMat, cNs, shaded, emission,
                    x1, y0, z1, x0, y0, z1, x0, y1, z1, x1, y1, z1);
            // WEST (-X)
            emitQuad(builder, mq, whiteMat, cWe, shaded, emission,
                    x0, y0, z1, x0, y0, z0, x0, y1, z0, x0, y1, z1);
            // EAST (+X)
            emitQuad(builder, mq, whiteMat, cWe, shaded, emission,
                    x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0);
        }

        return List.of(new SimpleModelWrapper(builder.build(), true, whiteMat));
    }

    private static void emitQuad(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked mat,
            int argb,
            boolean shade,
            int lightEmission,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3
    ) {
        mq.reset()
                .setSprite(mat)
                .setColor(argb)
                .setShade(shade)
                .setAmbientOcclusion(false)
                .setLightEmission(lightEmission);
        mq.setPosition(0, x0, y0, z0);
        mq.setPosition(1, x1, y1, z1);
        mq.setPosition(2, x2, y2, z2);
        mq.setPosition(3, x3, y3, z3);
        mq.setUvFromSprite(0, UV_MIN, UV_MIN);
        mq.setUvFromSprite(1, UV_MIN, UV_MAX);
        mq.setUvFromSprite(2, UV_MAX, UV_MAX);
        mq.setUvFromSprite(3, UV_MAX, UV_MIN);
        mq.recomputeNormals(false);
        builder.addUnculledFace(mq.toBakedQuad());
    }

    private static int scaleRgb(int argb, float factor, int minR, int minG, int minB) {
        int a = argb & 0xFF000000;
        int r = Math.clamp(Math.round(((argb >> 16) & 0xFF) * factor), minR, 255);
        int g = Math.clamp(Math.round(((argb >> 8) & 0xFF) * factor), minG, 255);
        int b = Math.clamp(Math.round((argb & 0xFF) * factor), minB, 255);
        return a | (r << 16) | (g << 8) | b;
    }
}
