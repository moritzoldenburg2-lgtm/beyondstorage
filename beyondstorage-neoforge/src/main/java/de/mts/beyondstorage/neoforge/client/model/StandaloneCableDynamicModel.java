package de.mts.beyondstorage.neoforge.client.model;

import com.mojang.serialization.MapCodec;
import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.cabling.StandaloneCableBlock;
import de.mts.beyondstorage.neoforge.cabling.StandaloneCableBlockEntity;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelDebugName;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.DynamicBlockStateModel;
import net.neoforged.neoforge.client.model.block.CustomUnbakedBlockStateModel;
import net.neoforged.neoforge.client.model.quad.MutableQuad;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dynamic chunk-mesh {@link BlockStateModel} for {@code beyondstorage:standalone_cable}.
 *
 * <p>Bakes and publishes {@link CableMaterialAtlasHolder} ({@code block/cable_tray} and all 9
 * {@code block/cable_<id>} sheath sprites) into the MC 26.1.2 block atlas so both standalone
 * cables and {@code CableTrayBlockEntityRenderer} share crisp directional textures with zero
 * runtime BER cost for freestanding runs.</p>
 */
public final class StandaloneCableDynamicModel implements DynamicBlockStateModel {
    public static final Identifier MODEL_ID =
            Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "standalone_cable");

    private static final float PX = 1.0f / 16.0f;
    private static final float UV_MIN = 0.001f;
    private static final float UV_MAX = 0.999f;
    private static final float COLLAR_HALF_WIDTH_PX = 1.90f; // 3.80 px wide collar
    private static final float COLLAR_DEPTH_PX = 1.40f;
    private static final int MAX_CACHE_ENTRIES = 512;
    private static final Direction[] DIRS = Direction.values();

    private static final float SHADE_UP = 1.00f;
    private static final float SHADE_DOWN = 0.66f;
    private static final float SHADE_NS = 0.88f;
    private static final float SHADE_WE = 0.78f;

    private final Material.Baked trayMat;
    private final Material.Baked collarMat;
    private final Material.Baked[] cableMats;
    private final BlockStateModelPart defaultCorePart;
    private final Map<GeometryKey, BlockStateModelPart> partCache = new ConcurrentHashMap<>();

    public StandaloneCableDynamicModel(
            Material.Baked trayMat,
            Material.Baked collarMat,
            Material.Baked[] cableMats
    ) {
        this.trayMat = trayMat;
        this.collarMat = collarMat;
        this.cableMats = cableMats;
        CableMaterialAtlasHolder.publish(trayMat, cableMats);

        this.defaultCorePart = bakePart(new GeometryKey(0, 0, CablePalette.CAT_6A_10G.paletteId()));
    }

    @Override
    public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        short pid = resolvePaletteId(level, pos);
        int armMask = readArmMask(state);
        int collarMask = computeCollarMask(level, pos, armMask);
        return new GeometryKey(armMask, collarMask, pid);
    }

    @Override
    public void collectParts(
            BlockAndTintGetter level,
            BlockPos pos,
            BlockState state,
            RandomSource random,
            List<BlockStateModelPart> parts
    ) {
        short pid = resolvePaletteId(level, pos);
        int armMask = readArmMask(state);
        int collarMask = computeCollarMask(level, pos, armMask);
        GeometryKey key = new GeometryKey(armMask, collarMask, pid);
        BlockStateModelPart cached = this.partCache.get(key);
        if (cached == null) {
            cached = bakePart(key);
            if (this.partCache.size() > MAX_CACHE_ENTRIES) {
                this.partCache.clear();
            }
            this.partCache.put(key, cached);
        }
        parts.add(cached);
    }

    @Override
    public Material.Baked particleMaterial() {
        Material.Baked mat = this.cableMats[CablePalette.CAT_6A_10G.paletteId()];
        return mat != null ? mat : this.trayMat;
    }

    @Override
    public int materialFlags() {
        return this.defaultCorePart.materialFlags();
    }

    private BlockStateModelPart bakePart(GeometryKey key) {
        CableSpec spec = CablePalette.byPaletteId(key.paletteId());
        if (spec == null) {
            spec = CablePalette.CAT_6A_10G;
        }
        Material.Baked sheathMat = this.cableMats[spec.paletteId()];
        if (sheathMat == null) {
            sheathMat = this.trayMat;
        }

        // Real 3D standalone cross-section: 2.25 px data, 2.50 px power/DAC, 2.75 px MPO/OSFP trunks.
        float r = standaloneHalfExtentPx(spec);
        float c0 = 8.0f - r;
        float c1 = 8.0f + r;

        QuadCollection.Builder builder = new QuadCollection.Builder();
        MutableQuad mq = new MutableQuad();

        // Central orthogonal hub cube (2r x 2r x 2r)
        addBox(builder, mq, sheathMat, 0xFFFFFFFF, true, (byte) 2, c0, c0, c0, c1, c1, c1);

        int armMask = key.armMask();
        int collarMask = key.collarMask();
        for (Direction dir : DIRS) {
            int bit = 1 << dir.get3DDataValue();
            if ((armMask & bit) == 0) {
                continue;
            }
            boolean hasCollar = (collarMask & bit) != 0;
            float collarInset = hasCollar ? COLLAR_DEPTH_PX : 0.0f;
            switch (dir) {
                case DOWN -> {
                    addBox(builder, mq, sheathMat, 0xFFFFFFFF, true, (byte) 1, c0, collarInset, c0, c1, c0, c1);
                    if (hasCollar) {
                        addCollar(builder, mq, this.collarMat, 1, 0.0f, COLLAR_DEPTH_PX);
                    }
                }
                case UP -> {
                    addBox(builder, mq, sheathMat, 0xFFFFFFFF, true, (byte) 1, c0, c1, c0, c1, 16.0f - collarInset, c1);
                    if (hasCollar) {
                        addCollar(builder, mq, this.collarMat, 1, 16.0f - COLLAR_DEPTH_PX, 16.0f);
                    }
                }
                case NORTH -> {
                    addBox(builder, mq, sheathMat, 0xFFFFFFFF, true, (byte) 2, c0, c0, collarInset, c1, c1, c0);
                    if (hasCollar) {
                        addCollar(builder, mq, this.collarMat, 2, 0.0f, COLLAR_DEPTH_PX);
                    }
                }
                case SOUTH -> {
                    addBox(builder, mq, sheathMat, 0xFFFFFFFF, true, (byte) 2, c0, c0, c1, c1, c1, 16.0f - collarInset);
                    if (hasCollar) {
                        addCollar(builder, mq, this.collarMat, 2, 16.0f - COLLAR_DEPTH_PX, 16.0f);
                    }
                }
                case WEST -> {
                    addBox(builder, mq, sheathMat, 0xFFFFFFFF, true, (byte) 0, collarInset, c0, c0, c0, c1, c1);
                    if (hasCollar) {
                        addCollar(builder, mq, this.collarMat, 0, 0.0f, COLLAR_DEPTH_PX);
                    }
                }
                case EAST -> {
                    addBox(builder, mq, sheathMat, 0xFFFFFFFF, true, (byte) 0, c1, c0, c0, 16.0f - collarInset, c1, c1);
                    if (hasCollar) {
                        addCollar(builder, mq, this.collarMat, 0, 16.0f - COLLAR_DEPTH_PX, 16.0f);
                    }
                }
            }
        }
        return new SimpleModelWrapper(builder.build(), true, sheathMat);
    }

    public static float standaloneHalfExtentPx(CableSpec spec) {
        if (spec.radiusPx() >= 0.85f) {
            return 1.375f; // 2.75 x 2.75 px MPO/OSFP trunks
        }
        if (spec.radiusPx() >= 0.70f) {
            return 1.25f; // 2.50 x 2.50 px Power / DAC
        }
        return 1.125f; // 2.25 x 2.25 px standard copper / fiber
    }

    private static void addCollar(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked collarMat,
            int axis,
            float t0,
            float t1
    ) {
        float w0 = 8.0f - COLLAR_HALF_WIDTH_PX;
        float w1 = 8.0f + COLLAR_HALF_WIDTH_PX;
        if (axis == 0) {
            addBox(builder, mq, collarMat, 0xFFFFFFFF, false, (byte) 0, t0, w0, w0, t1, w1, w1);
        } else if (axis == 1) {
            addBox(builder, mq, collarMat, 0xFFFFFFFF, false, (byte) 1, w0, t0, w0, w1, t1, w1);
        } else {
            addBox(builder, mq, collarMat, 0xFFFFFFFF, false, (byte) 2, w0, w0, t0, w1, w1, t1);
        }
    }

    private static void addBox(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked mat,
            int baseColor,
            boolean sheathUv,
            byte runAxis,
            float px0, float py0, float pz0,
            float px1, float py1, float pz1
    ) {
        float x0 = px0 * PX, y0 = py0 * PX, z0 = pz0 * PX;
        float x1 = px1 * PX, y1 = py1 * PX, z1 = pz1 * PX;
        int cUp = scaleRgb(baseColor, SHADE_UP);
        int cDown = scaleRgb(baseColor, SHADE_DOWN);
        int cNs = scaleRgb(baseColor, SHADE_NS);
        int cWe = scaleRgb(baseColor, SHADE_WE);

        emitFace(builder, mq, mat, cUp, sheathUv, runAxis, 1,
                px0, py1, pz0, px0, py1, pz1, px1, py1, pz1, px1, py1, pz0,
                x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
        emitFace(builder, mq, mat, cDown, sheathUv, runAxis, 1,
                px0, py0, pz1, px0, py0, pz0, px1, py0, pz0, px1, py0, pz1,
                x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1);
        emitFace(builder, mq, mat, cNs, sheathUv, runAxis, 2,
                px0, py0, pz0, px1, py0, pz0, px1, py1, pz0, px0, py1, pz0,
                x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0);
        emitFace(builder, mq, mat, cNs, sheathUv, runAxis, 2,
                px1, py0, pz1, px0, py0, pz1, px0, py1, pz1, px1, py1, pz1,
                x1, y0, z1, x0, y0, z1, x0, y1, z1, x1, y1, z1);
        emitFace(builder, mq, mat, cWe, sheathUv, runAxis, 0,
                px0, py0, pz1, px0, py0, pz0, px0, py1, pz0, px0, py1, pz1,
                x0, y0, z1, x0, y0, z0, x0, y1, z0, x0, y1, z1);
        emitFace(builder, mq, mat, cWe, sheathUv, runAxis, 0,
                px1, py0, pz0, px1, py0, pz1, px1, py1, pz1, px1, py1, pz0,
                x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0);
    }

    private static void emitFace(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked mat,
            int color,
            boolean sheathUv,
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
                .setColor(color)
                .setShade(true)
                .setAmbientOcclusion(false)
                .setLightEmission(0);
        mq.setPosition(0, x0, y0, z0);
        mq.setPosition(1, x1, y1, z1);
        mq.setPosition(2, x2, y2, z2);
        mq.setPosition(3, x3, y3, z3);
        if (sheathUv && faceNormalAxis != runAxis) {
            float u0 = Math.clamp(runCoord(runAxis, px0, py0, pz0) * PX, UV_MIN, UV_MAX);
            float u1 = Math.clamp(runCoord(runAxis, px1, py1, pz1) * PX, UV_MIN, UV_MAX);
            float u2 = Math.clamp(runCoord(runAxis, px2, py2, pz2) * PX, UV_MIN, UV_MAX);
            float u3 = Math.clamp(runCoord(runAxis, px3, py3, pz3) * PX, UV_MIN, UV_MAX);
            float c0 = crossCoord(runAxis, faceNormalAxis, px0, py0, pz0);
            float c1 = crossCoord(runAxis, faceNormalAxis, px1, py1, pz1);
            float c2 = crossCoord(runAxis, faceNormalAxis, px2, py2, pz2);
            float c3 = crossCoord(runAxis, faceNormalAxis, px3, py3, pz3);
            float cMin = Math.min(Math.min(c0, c1), Math.min(c2, c3));
            float span = Math.max(Math.max(c0, c1), Math.max(c2, c3)) - cMin;
            float inv = span > 1e-4f ? (1.0f / span) : 1.0f;
            mq.setUvFromSprite(0, u0, Math.clamp((c0 - cMin) * inv, UV_MIN, UV_MAX));
            mq.setUvFromSprite(1, u1, Math.clamp((c1 - cMin) * inv, UV_MIN, UV_MAX));
            mq.setUvFromSprite(2, u2, Math.clamp((c2 - cMin) * inv, UV_MIN, UV_MAX));
            mq.setUvFromSprite(3, u3, Math.clamp((c3 - cMin) * inv, UV_MIN, UV_MAX));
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
        int cross = 3 - runAxis - faceNormalAxis;
        return cross == 0 ? px : (cross == 1 ? py : pz);
    }

    private static int scaleRgb(int argb, float factor) {
        int a = argb & 0xFF000000;
        int r = Math.clamp(Math.round(((argb >> 16) & 0xFF) * factor), 20, 255);
        int g = Math.clamp(Math.round(((argb >> 8) & 0xFF) * factor), 22, 255);
        int b = Math.clamp(Math.round((argb & 0xFF) * factor), 26, 255);
        return a | (r << 16) | (g << 8) | b;
    }

    private static short resolvePaletteId(BlockAndTintGetter level, BlockPos pos) {
        StandaloneCableBlockEntity.RenderData data = level.getModelData(pos).get(StandaloneCableBlockEntity.RenderData.PROPERTY);
        return data != null ? data.paletteId() : CablePalette.CAT_6A_10G.paletteId();
    }

    private static int readArmMask(BlockState state) {
        int mask = 0;
        for (Direction dir : DIRS) {
            if (state.getValue(StandaloneCableBlock.propertyFor(dir))) {
                mask |= (1 << dir.get3DDataValue());
            }
        }
        return mask;
    }

    private static int computeCollarMask(BlockAndTintGetter level, BlockPos pos, int armMask) {
        int collarMask = 0;
        for (Direction dir : DIRS) {
            int bit = 1 << dir.get3DDataValue();
            if ((armMask & bit) == 0) {
                continue;
            }
            if (!(level.getBlockState(pos.relative(dir)).getBlock() instanceof StandaloneCableBlock)) {
                collarMask |= bit;
            }
        }
        return collarMask;
    }

    private record GeometryKey(int armMask, int collarMask, short paletteId) {
    }

    public static final class Unbaked implements CustomUnbakedBlockStateModel {
        public static final MapCodec<Unbaked> MAP_CODEC = MapCodec.unit(Unbaked::new);

        @Override
        public BlockStateModel bake(ModelBaker baker) {
            ModelDebugName debugName = () -> "beyondstorage:standalone_cable";
            Material.Baked trayMat = baker.materials().get(CableMaterialAtlasHolder.TRAY_MATERIAL, debugName);
            Material.Baked collarMat = baker.materials().get(NetworkCableDynamicModel.COLLAR_MATERIAL, debugName);
            Material.Baked[] cableMats = new Material.Baked[CablePalette.MAX_PALETTE_ID + 1];
            for (CableSpec spec : CablePalette.allSpecs()) {
                Material mat = CableMaterialAtlasHolder.CABLE_MATERIALS[spec.paletteId()];
                cableMats[spec.paletteId()] = baker.materials().get(mat, debugName);
            }
            return new StandaloneCableDynamicModel(trayMat, collarMat, cableMats);
        }

        @Override
        public void resolveDependencies(Resolver resolver) {
        }

        @Override
        public MapCodec<? extends CustomUnbakedBlockStateModel> codec() {
            return MAP_CODEC;
        }
    }
}
