package de.mts.beyondstorage.neoforge.client.renderer.tray;

import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.neoforged.neoforge.client.model.quad.MutableQuad;

import org.jspecify.annotations.Nullable;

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
    private static final float SHADE_DOWN = 0.66f;
    private static final float SHADE_NORTH_SOUTH = 0.88f;
    private static final float SHADE_WEST_EAST = 0.78f;
    private static final float BRUSHED_UP_BOOST = 1.08f;

    private TrayVoxelQuadBaker() {
    }

    /**
     * Bakes {@code plan} using the given solid-white sprite material (legacy / fallback overload).
     */
    public static List<BlockStateModelPart> bake(TrayRenderPlan plan, Material.Baked whiteMat) {
        return bake(plan, whiteMat, null, null);
    }

    /**
     * Bakes {@code plan} using dedicated {@code cable_tray} metalwork and per-{@code paletteId}
     * {@code block/cable_<id>} sheath sprites with axis-aligned directional UVs.
     */
    public static List<BlockStateModelPart> bake(
            TrayRenderPlan plan,
            Material.Baked whiteMat,
            Material.@Nullable Baked trayMat,
            Material.@Nullable Baked @Nullable [] cableMatsByPaletteId
    ) {
        if (plan.boxCount() == 0) {
            return List.of();
        }
        QuadCollection.Builder builder = new QuadCollection.Builder();
        MutableQuad mq = new MutableQuad();

        int count = plan.boxCount();
        for (int i = 0; i < count; i++) {
            float px0 = plan.minX(i);
            float py0 = plan.minY(i);
            float pz0 = plan.minZ(i);
            float px1 = plan.maxX(i);
            float py1 = plan.maxY(i);
            float pz1 = plan.maxZ(i);
            float x0 = px0 * PX;
            float y0 = py0 * PX;
            float z0 = pz0 * PX;
            float x1 = px1 * PX;
            float y1 = py1 * PX;
            float z1 = pz1 * PX;
            int argb = plan.argb(i);
            byte flags = plan.flags(i);
            int pid = plan.paletteId(i) & 0xFF;
            byte runAxis = plan.axis(i);

            boolean shaded = (flags & TrayRenderPlan.FLAG_SHADED) != 0;
            boolean brushed = (flags & TrayRenderPlan.FLAG_BRUSHED_SHEATH) != 0;
            boolean emissive = (flags & TrayRenderPlan.FLAG_EMISSIVE) != 0;
            boolean isChannelStruct = (flags & (TrayRenderPlan.FLAG_CHANNEL | TrayRenderPlan.FLAG_RISER_LADDER)) != 0;
            int emission = emissive ? 15 : 0;

            Material.Baked cableSprite = (pid > 0 && cableMatsByPaletteId != null && pid < cableMatsByPaletteId.length)
                    ? cableMatsByPaletteId[pid]
                    : null;

            Material.Baked mat;
            int baseTint;
            int uvMode; // 0 = full white UV, 1 = cable sheath directional UV, 2 = structural world UV
            if (cableSprite != null) {
                mat = cableSprite;
                baseTint = 0xFFFFFFFF;
                uvMode = 1;
            } else if (isChannelStruct && trayMat != null) {
                mat = trayMat;
                // Blend theme tint mildly over the rich steel texture so galvanized/anthracite stay crisp
                baseTint = (argb == 0xFF677891 || argb == 0xFF8CA0BA || argb == 0xFF4A586D)
                        ? 0xFFDCE6F2
                        : brightenForTexture(argb);
                uvMode = 2;
            } else {
                mat = whiteMat;
                baseTint = argb;
                uvMode = 0;
            }

            int cUp = shaded ? scaleRgb(baseTint, brushed ? BRUSHED_UP_BOOST : SHADE_UP, 24, 28, 36) : baseTint;
            int cDown = shaded ? scaleRgb(baseTint, SHADE_DOWN, 22, 26, 34) : baseTint;
            int cNs = shaded ? scaleRgb(baseTint, SHADE_NORTH_SOUTH, 24, 28, 36) : baseTint;
            int cWe = shaded ? scaleRgb(baseTint, SHADE_WEST_EAST, 22, 26, 34) : baseTint;

            // UP (+Y): corners (x0,z0), (x0,z1), (x1,z1), (x1,z0)
            emitFace(builder, mq, mat, cUp, shaded, emission, uvMode, runAxis, 1,
                    px0, py1, pz0, px0, py1, pz1, px1, py1, pz1, px1, py1, pz0,
                    x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
            // DOWN (-Y)
            emitFace(builder, mq, mat, cDown, shaded, emission, uvMode, runAxis, 1,
                    px0, py0, pz1, px0, py0, pz0, px1, py0, pz0, px1, py0, pz1,
                    x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1);
            // NORTH (-Z)
            emitFace(builder, mq, mat, cNs, shaded, emission, uvMode, runAxis, 2,
                    px0, py0, pz0, px1, py0, pz0, px1, py1, pz0, px0, py1, pz0,
                    x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0);
            // SOUTH (+Z)
            emitFace(builder, mq, mat, cNs, shaded, emission, uvMode, runAxis, 2,
                    px1, py0, pz1, px0, py0, pz1, px0, py1, pz1, px1, py1, pz1,
                    x1, y0, z1, x0, y0, z1, x0, y1, z1, x1, y1, z1);
            // WEST (-X)
            emitFace(builder, mq, mat, cWe, shaded, emission, uvMode, runAxis, 0,
                    px0, py0, pz1, px0, py0, pz0, px0, py1, pz0, px0, py1, pz1,
                    x0, y0, z1, x0, y0, z0, x0, y1, z0, x0, y1, z1);
            // EAST (+X)
            emitFace(builder, mq, mat, cWe, shaded, emission, uvMode, runAxis, 0,
                    px1, py0, pz0, px1, py0, pz1, px1, py1, pz1, px1, py1, pz0,
                    x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0);
        }

        return List.of(new SimpleModelWrapper(builder.build(), true, trayMat != null ? trayMat : whiteMat));
    }

    private static void emitFace(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked mat,
            int argb,
            boolean shade,
            int lightEmission,
            int uvMode,
            byte runAxis,
            int faceNormalAxis,
            float px0, float py0, float pz0,
            float px1, float py1, float pz1,
            float px2, float py2, float pz2,
            float px3, float py3, float pz3,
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

        if (uvMode == 1) {
            // Map U along the cable runAxis (tiling proportionally) and V across [0..1] width.
            if (faceNormalAxis == runAxis) {
                mq.setUvFromSprite(0, 0.25f, 0.25f);
                mq.setUvFromSprite(1, 0.25f, 0.75f);
                mq.setUvFromSprite(2, 0.75f, 0.75f);
                mq.setUvFromSprite(3, 0.75f, 0.25f);
            } else {
                float u0 = clampUv(runCoord(runAxis, px0, py0, pz0) * PX);
                float u1 = clampUv(runCoord(runAxis, px1, py1, pz1) * PX);
                float u2 = clampUv(runCoord(runAxis, px2, py2, pz2) * PX);
                float u3 = clampUv(runCoord(runAxis, px3, py3, pz3) * PX);
                float vMinCoord = minCross(runAxis, faceNormalAxis, px0, py0, pz0, px1, py1, pz1, px2, py2, pz2, px3, py3, pz3);
                float vSpan = maxCross(runAxis, faceNormalAxis, px0, py0, pz0, px1, py1, pz1, px2, py2, pz2, px3, py3, pz3) - vMinCoord;
                float invSpan = (vSpan > 1e-4f) ? (1.0f / vSpan) : 1.0f;
                mq.setUvFromSprite(0, u0, clampUv((crossCoord(runAxis, faceNormalAxis, px0, py0, pz0) - vMinCoord) * invSpan));
                mq.setUvFromSprite(1, u1, clampUv((crossCoord(runAxis, faceNormalAxis, px1, py1, pz1) - vMinCoord) * invSpan));
                mq.setUvFromSprite(2, u2, clampUv((crossCoord(runAxis, faceNormalAxis, px2, py2, pz2) - vMinCoord) * invSpan));
                mq.setUvFromSprite(3, u3, clampUv((crossCoord(runAxis, faceNormalAxis, px3, py3, pz3) - vMinCoord) * invSpan));
            }
        } else if (uvMode == 2) {
            // World-space proportional UVs onto the 16x16 industrial steel tray texture.
            mq.setUvFromSprite(0, faceU(faceNormalAxis, px0, py0, pz0), faceV(faceNormalAxis, px0, py0, pz0));
            mq.setUvFromSprite(1, faceU(faceNormalAxis, px1, py1, pz1), faceV(faceNormalAxis, px1, py1, pz1));
            mq.setUvFromSprite(2, faceU(faceNormalAxis, px2, py2, pz2), faceV(faceNormalAxis, px2, py2, pz2));
            mq.setUvFromSprite(3, faceU(faceNormalAxis, px3, py3, pz3), faceV(faceNormalAxis, px3, py3, pz3));
        } else {
            mq.setUvFromSprite(0, UV_MIN, UV_MIN);
            mq.setUvFromSprite(1, UV_MIN, UV_MAX);
            mq.setUvFromSprite(2, UV_MAX, UV_MAX);
            mq.setUvFromSprite(3, UV_MAX, UV_MIN);
        }
        mq.recomputeNormals(false);
        builder.addUnculledFace(mq.toBakedQuad());
    }

    private static float runCoord(byte runAxis, float px, float py, float pz) {
        return runAxis == 0 ? px : (runAxis == 1 ? py : pz);
    }

    private static float crossCoord(byte runAxis, int faceNormalAxis, float px, float py, float pz) {
        int crossAxis = 3 - runAxis - faceNormalAxis;
        return crossAxis == 0 ? px : (crossAxis == 1 ? py : pz);
    }

    private static float minCross(
            byte runAxis, int faceNormalAxis,
            float x0, float y0, float z0, float x1, float y1, float z1,
            float x2, float y2, float z2, float x3, float y3, float z3
    ) {
        float c0 = crossCoord(runAxis, faceNormalAxis, x0, y0, z0);
        float c1 = crossCoord(runAxis, faceNormalAxis, x1, y1, z1);
        float c2 = crossCoord(runAxis, faceNormalAxis, x2, y2, z2);
        float c3 = crossCoord(runAxis, faceNormalAxis, x3, y3, z3);
        return Math.min(Math.min(c0, c1), Math.min(c2, c3));
    }

    private static float maxCross(
            byte runAxis, int faceNormalAxis,
            float x0, float y0, float z0, float x1, float y1, float z1,
            float x2, float y2, float z2, float x3, float y3, float z3
    ) {
        float c0 = crossCoord(runAxis, faceNormalAxis, x0, y0, z0);
        float c1 = crossCoord(runAxis, faceNormalAxis, x1, y1, z1);
        float c2 = crossCoord(runAxis, faceNormalAxis, x2, y2, z2);
        float c3 = crossCoord(runAxis, faceNormalAxis, x3, y3, z3);
        return Math.max(Math.max(c0, c1), Math.max(c2, c3));
    }

    private static float faceU(int faceNormalAxis, float px, float py, float pz) {
        return clampUv((faceNormalAxis == 0 ? pz : px) * PX);
    }

    private static float faceV(int faceNormalAxis, float px, float py, float pz) {
        return clampUv((faceNormalAxis == 1 ? pz : py) * PX);
    }

    private static float clampUv(float value) {
        return Math.clamp(value, UV_MIN, UV_MAX);
    }

    private static int brightenForTexture(int argb) {
        int a = argb & 0xFF000000;
        int r = Math.min(255, ((argb >> 16) & 0xFF) + 96);
        int g = Math.min(255, ((argb >> 8) & 0xFF) + 96);
        int b = Math.min(255, (argb & 0xFF) + 96);
        return a | (r << 16) | (g << 8) | b;
    }

    private static int scaleRgb(int argb, float factor, int minR, int minG, int minB) {
        int a = argb & 0xFF000000;
        int r = Math.clamp(Math.round(((argb >> 16) & 0xFF) * factor), minR, 255);
        int g = Math.clamp(Math.round(((argb >> 8) & 0xFF) * factor), minG, 255);
        int b = Math.clamp(Math.round((argb & 0xFF) * factor), minB, 255);
        return a | (r << 16) | (g << 8) | b;
    }
}
