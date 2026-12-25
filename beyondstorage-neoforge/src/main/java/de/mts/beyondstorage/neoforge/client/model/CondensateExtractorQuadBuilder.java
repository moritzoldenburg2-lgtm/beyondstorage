package de.mts.beyondstorage.neoforge.client.model;

import de.mts.beyondstorage.neoforge.blockentity.ExtractorRenderState;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.client.model.quad.MutableQuad;

/**
 * Builds normalized {@link MutableQuad} geometry for the 4 vertical synthesis pillars inside
 * {@code condensate_extractor} ({@code 2x10x2} cylinders at {@code X = 2..4, 5..7, 9..11, 12..14},
 * {@code Y = 3..13}, {@code Z = 3..5} in NORTH-facing local space) plus 1 px tier accent collars.
 */
public final class CondensateExtractorQuadBuilder {
    private static final float PX = 1.0f / 16.0f;
    private static final float UV_MIN = 0.001f;
    private static final float UV_MAX = 0.999f;

    private static final float[] PILLAR_X0 = {2.0f, 5.0f, 9.0f, 12.0f};
    private static final int EMPTY_GLASS_ARGB = 0xFF1A1E26;
    private static final int COLLAR_DARK_ARGB = 0xFF232934;
    private static final Direction[] DIRS = Direction.values();

    private CondensateExtractorQuadBuilder() {
    }

    public static void appendPillars(
            QuadCollection.Builder builder,
            Material.Baked whiteMat,
            Direction facing,
            ExtractorRenderState state
    ) {
        MutableQuad mq = new MutableQuad();
        for (int i = 0; i < 4; i++) {
            float x0 = PILLAR_X0[i];
            float x1 = x0 + 2.0f;
            ExtractorRenderState.PillarVisual pillar = state.pillar(i);

            int baseColor = pillar.installed() ? pillar.tierAccentArgb() : COLLAR_DARK_ARGB;
            int colColor = pillar.installed() ? (pillar.active() ? pillar.fluidArgb() : dimArgb(pillar.fluidArgb())) : EMPTY_GLASS_ARGB;
            boolean emissive = pillar.installed() && pillar.active();

            // 1 px tier collar at base [x0, 2, 3] -> [x1, 3, 5]
            addLocalBox(builder, mq, whiteMat, facing, x0, 2.0f, 3.0f, x1, 3.0f, 5.0f, baseColor, pillar.installed() && pillar.active());
            // 10 px synthesis fluid cylinder [x0, 3, 3] -> [x1, 13, 5]
            addLocalBox(builder, mq, whiteMat, facing, x0, 3.0f, 3.0f, x1, 13.0f, 5.0f, colColor, emissive);
        }
    }

    private static int dimArgb(int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = ((argb >>> 16) & 0xFF) * 6 / 10;
        int g = ((argb >>> 8) & 0xFF) * 6 / 10;
        int b = (argb & 0xFF) * 6 / 10;
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static void addLocalBox(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked mat,
            Direction facing,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            int argb,
            boolean emissive
    ) {
        float wx0 = Float.POSITIVE_INFINITY;
        float wz0 = Float.POSITIVE_INFINITY;
        float wx1 = Float.NEGATIVE_INFINITY;
        float wz1 = Float.NEGATIVE_INFINITY;

        float[] xs = {x0, x1};
        float[] zs = {z0, z1};
        for (float lx : xs) {
            for (float lz : zs) {
                float dx = lx - 8.0f;
                float dz = lz - 8.0f;
                float rx = rotX(facing, dx, dz) + 8.0f;
                float rz = rotZ(facing, dx, dz) + 8.0f;
                wx0 = Math.min(wx0, rx);
                wz0 = Math.min(wz0, rz);
                wx1 = Math.max(wx1, rx);
                wz1 = Math.max(wz1, rz);
            }
        }

        for (Direction face : DIRS) {
            mq.reset()
                    .setSprite(mat)
                    .setCubeFace(face, wx0 * PX, y0 * PX, wz0 * PX, wx1 * PX, y1 * PX, wz1 * PX)
                    .setColor(argb)
                    .setShade(!emissive)
                    .setAmbientOcclusion(!emissive)
                    .setLightEmission(emissive ? 15 : 0);
            mq.setUvFromSprite(0, UV_MIN, UV_MIN);
            mq.setUvFromSprite(1, UV_MIN, UV_MAX);
            mq.setUvFromSprite(2, UV_MAX, UV_MAX);
            mq.setUvFromSprite(3, UV_MAX, UV_MIN);
            mq.recomputeNormals(false);
            builder.addUnculledFace(mq.toBakedQuad());
        }
    }

    private static float rotX(Direction facing, float dx, float dz) {
        return switch (facing) {
            case SOUTH -> -dx;
            case EAST -> -dz;
            case WEST -> dz;
            default -> dx;
        };
    }

    private static float rotZ(Direction facing, float dx, float dz) {
        return switch (facing) {
            case SOUTH -> -dz;
            case EAST -> dx;
            case WEST -> -dx;
            default -> dz;
        };
    }
}
