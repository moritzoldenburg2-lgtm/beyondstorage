package de.mts.beyondstorage.neoforge.client.renderer.tray;

import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.client.model.quad.MutableQuad;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Bakes an immutable flat-primitive {@link TrayRenderPlan} ONCE into a pre-baked
 * {@code List<BlockStateModelPart>} for zero-allocation frame submission in MC 26.1.2.
 *
 * <p>All 6 cuboid faces are emitted in strict outward OpenGL Counter-Clockwise (CCW) winding order
 * with matching {@link Direction} and outward normals so backface culling never exposes hollow
 * interiors.</p>
 */
public final class TrayVoxelQuadBaker {
    private static final float PX = 1.0f / 16.0f;
    private static final float UV_MIN = 0.001f;
    private static final float UV_MAX = 0.999f;

    // Gentle industrial shading multipliers (Minecraft applies additional directional diffuse shading).
    private static final float SHADE_UP = 1.00f;
    private static final float SHADE_DOWN = 0.90f;
    private static final float SHADE_NORTH_SOUTH = 0.96f;
    private static final float SHADE_WEST_EAST = 0.93f;
    private static final float BRUSHED_UP_BOOST = 1.04f;

    // Material tint buckets matching emitQuads -> bake sprite binding.
    public static final int MAT_WHITE = 0;
    public static final int MAT_TRAY = 1;
    public static final int MAT_CABLE = 2;

    /**
     * Pure-Java quad sink used by both {@link #bake} and headless CCW winding verification tests.
     */
    @FunctionalInterface
    public interface EmittedQuadConsumer {
        void accept(
                Direction face,
                int matKind,
                int paletteId,
                int argb,
                boolean shade,
                int lightEmission,
                float x0, float y0, float z0,
                float x1, float y1, float z1,
                float x2, float y2, float z2,
                float x3, float y3, float z3,
                float u0, float v0,
                float u1, float v1,
                float u2, float v2,
                float u3, float v3
        );
    }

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

        emitQuads(plan, trayMat != null, cableMatsByPaletteId != null,
                (face, matKind, pid, argb, shade, emission,
                 x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3,
                 u0, v0, u1, v1, u2, v2, u3, v3) -> {
                    Material.Baked mat = whiteMat;
                    if (matKind == MAT_CABLE && cableMatsByPaletteId != null
                            && pid > 0 && pid < cableMatsByPaletteId.length
                            && cableMatsByPaletteId[pid] != null) {
                        mat = cableMatsByPaletteId[pid];
                    } else if (matKind == MAT_TRAY && trayMat != null) {
                        mat = trayMat;
                    }
                    float nx = face.getStepX();
                    float ny = face.getStepY();
                    float nz = face.getStepZ();
                    mq.reset()
                            .setSprite(mat)
                            .setDirection(face)
                            .setColor(argb)
                            .setShade(shade)
                            .setAmbientOcclusion(false)
                            .setLightEmission(emission);
                    mq.setPosition(0, x0, y0, z0);
                    mq.setPosition(1, x1, y1, z1);
                    mq.setPosition(2, x2, y2, z2);
                    mq.setPosition(3, x3, y3, z3);
                    mq.setNormal(0, nx, ny, nz);
                    mq.setNormal(1, nx, ny, nz);
                    mq.setNormal(2, nx, ny, nz);
                    mq.setNormal(3, nx, ny, nz);
                    mq.setUvFromSprite(0, u0, v0);
                    mq.setUvFromSprite(1, u1, v1);
                    mq.setUvFromSprite(2, u2, v2);
                    mq.setUvFromSprite(3, u3, v3);
                    builder.addUnculledFace(mq.toBakedQuad());
                });

        return List.of(new SimpleModelWrapper(builder.build(), true, trayMat != null ? trayMat : whiteMat));
    }

    /**
     * Emits all 6 outward-facing CCW quads per box in {@code plan} without requiring a baked atlas.
     */
    public static void emitQuads(
            TrayRenderPlan plan,
            boolean useTrayTexture,
            boolean useCableTextures,
            EmittedQuadConsumer out
    ) {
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

            int matKind;
            int baseTint;
            int uvMode; // 0 = full white UV, 1 = cable sheath directional UV, 2 = structural world UV
            if (pid > 0 && useCableTextures) {
                matKind = MAT_CABLE;
                baseTint = 0xFFFFFFFF;
                uvMode = 1;
            } else if (isChannelStruct && useTrayTexture) {
                matKind = MAT_TRAY;
                baseTint = tintForTrayTexture(argb);
                uvMode = 2;
            } else {
                matKind = MAT_WHITE;
                baseTint = argb;
                uvMode = 0;
            }

            int cUp = shaded ? scaleRgb(baseTint, brushed ? BRUSHED_UP_BOOST : SHADE_UP, 24, 28, 36) : baseTint;
            int cDown = shaded ? scaleRgb(baseTint, SHADE_DOWN, 22, 26, 34) : baseTint;
            int cNs = shaded ? scaleRgb(baseTint, SHADE_NORTH_SOUTH, 24, 28, 36) : baseTint;
            int cWe = shaded ? scaleRgb(baseTint, SHADE_WEST_EAST, 22, 26, 34) : baseTint;

            // Strict outward CCW winding when looking from outside each face onto the cuboid:
            // DOWN  (0, -1, 0): (x0,y0,z1) -> (x0,y0,z0) -> (x1,y0,z0) -> (x1,y0,z1)
            emitFace(out, Direction.DOWN, matKind, pid, cDown, shaded, emission, uvMode, runAxis, 1,
                    px0, py0, pz1, px0, py0, pz0, px1, py0, pz0, px1, py0, pz1,
                    x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1);
            // UP    (0, +1, 0): (x0,y1,z0) -> (x0,y1,z1) -> (x1,y1,z1) -> (x1,y1,z0)
            emitFace(out, Direction.UP, matKind, pid, cUp, shaded, emission, uvMode, runAxis, 1,
                    px0, py1, pz0, px0, py1, pz1, px1, py1, pz1, px1, py1, pz0,
                    x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
            // NORTH (0, 0, -1): (x1,y1,z0) -> (x1,y0,z0) -> (x0,y0,z0) -> (x0,y1,z0)
            emitFace(out, Direction.NORTH, matKind, pid, cNs, shaded, emission, uvMode, runAxis, 2,
                    px1, py1, pz0, px1, py0, pz0, px0, py0, pz0, px0, py1, pz0,
                    x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0);
            // SOUTH (0, 0, +1): (x0,y1,z1) -> (x0,y0,z1) -> (x1,y0,z1) -> (x1,y1,z1)
            emitFace(out, Direction.SOUTH, matKind, pid, cNs, shaded, emission, uvMode, runAxis, 2,
                    px0, py1, pz1, px0, py0, pz1, px1, py0, pz1, px1, py1, pz1,
                    x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1);
            // WEST  (-1, 0, 0): (x0,y1,z0) -> (x0,y0,z0) -> (x0,y0,z1) -> (x0,y1,z1)
            emitFace(out, Direction.WEST, matKind, pid, cWe, shaded, emission, uvMode, runAxis, 0,
                    px0, py1, pz0, px0, py0, pz0, px0, py0, pz1, px0, py1, pz1,
                    x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1);
            // EAST  (+1, 0, 0): (x1,y1,z1) -> (x1,y0,z1) -> (x1,y0,z0) -> (x1,y1,z0)
            emitFace(out, Direction.EAST, matKind, pid, cWe, shaded, emission, uvMode, runAxis, 0,
                    px1, py1, pz1, px1, py0, pz1, px1, py0, pz0, px1, py1, pz0,
                    x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0);
        }
    }

    private static void emitFace(
            EmittedQuadConsumer out,
            Direction face,
            int matKind,
            int pid,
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
        float u0, v0, u1, v1, u2, v2, u3, v3;
        if (uvMode == 1) {
            if (faceNormalAxis == runAxis) {
                u0 = 0.25f; v0 = 0.25f;
                u1 = 0.25f; v1 = 0.75f;
                u2 = 0.75f; v2 = 0.75f;
                u3 = 0.75f; v3 = 0.25f;
            } else {
                u0 = clampUv(runCoord(runAxis, px0, py0, pz0) * PX);
                u1 = clampUv(runCoord(runAxis, px1, py1, pz1) * PX);
                u2 = clampUv(runCoord(runAxis, px2, py2, pz2) * PX);
                u3 = clampUv(runCoord(runAxis, px3, py3, pz3) * PX);
                float vMinCoord = minCross(runAxis, faceNormalAxis, px0, py0, pz0, px1, py1, pz1, px2, py2, pz2, px3, py3, pz3);
                float vSpan = maxCross(runAxis, faceNormalAxis, px0, py0, pz0, px1, py1, pz1, px2, py2, pz2, px3, py3, pz3) - vMinCoord;
                float invSpan = (vSpan > 1e-4f) ? (1.0f / vSpan) : 1.0f;
                v0 = clampUv((crossCoord(runAxis, faceNormalAxis, px0, py0, pz0) - vMinCoord) * invSpan);
                v1 = clampUv((crossCoord(runAxis, faceNormalAxis, px1, py1, pz1) - vMinCoord) * invSpan);
                v2 = clampUv((crossCoord(runAxis, faceNormalAxis, px2, py2, pz2) - vMinCoord) * invSpan);
                v3 = clampUv((crossCoord(runAxis, faceNormalAxis, px3, py3, pz3) - vMinCoord) * invSpan);
            }
        } else if (uvMode == 2) {
            u0 = faceU(faceNormalAxis, px0, py0, pz0);
            v0 = faceV(faceNormalAxis, px0, py0, pz0);
            u1 = faceU(faceNormalAxis, px1, py1, pz1);
            v1 = faceV(faceNormalAxis, px1, py1, pz1);
            u2 = faceU(faceNormalAxis, px2, py2, pz2);
            v2 = faceV(faceNormalAxis, px2, py2, pz2);
            u3 = faceU(faceNormalAxis, px3, py3, pz3);
            v3 = faceV(faceNormalAxis, px3, py3, pz3);
        } else {
            u0 = UV_MIN; v0 = UV_MIN;
            u1 = UV_MIN; v1 = UV_MAX;
            u2 = UV_MAX; v2 = UV_MAX;
            u3 = UV_MAX; v3 = UV_MIN;
        }
        out.accept(face, matKind, pid, argb, shade, lightEmission,
                x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3,
                u0, v0, u1, v1, u2, v2, u3, v3);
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

    private static int tintForTrayTexture(int argb) {
        // Bright galvanized brushed-steel texture (~#AEB6BE..#C2CAD2, avg ~#B8C0C8).
        return switch (argb) {
            case 0xFF8CA0BA, 0xFFC6CED6 -> 0xFFFFFFFF; // bright galvanized top flange
            case 0xFF677891, 0xFFB0B8C0 -> 0xFFF4F6F8; // primary galvanized steel walls/floor
            case 0xFF4A586D, 0xFF8A929B -> 0xFFBEC3C9; // recessed interior / ladder rungs
            default -> brightenForTexture(argb);
        };
    }

    private static int brightenForTexture(int argb) {
        int a = argb & 0xFF000000;
        int r = Math.min(255, ((argb >> 16) & 0xFF) + 72);
        int g = Math.min(255, ((argb >> 8) & 0xFF) + 72);
        int b = Math.min(255, (argb & 0xFF) + 72);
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
