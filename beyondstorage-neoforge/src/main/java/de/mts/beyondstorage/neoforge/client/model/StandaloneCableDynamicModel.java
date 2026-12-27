package de.mts.beyondstorage.neoforge.client.model;

import com.mojang.serialization.MapCodec;
import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.cabling.StandaloneCableBlock;
import de.mts.beyondstorage.neoforge.cabling.StandaloneCableBlockEntity;
import de.mts.beyondstorage.neoforge.client.renderer.tray.TrayVoxelQuadBaker;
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
    public static final float COLLAR_EXTRA_HALF_PX = 0.50f;
    public static final float COLLAR_DEPTH_PX = 1.20f;
    private static final int MAX_CACHE_ENTRIES = 512;
    private static final Direction[] DIRS = Direction.values();

    public static final int MAT_SHEATH = TrayVoxelQuadBaker.MAT_CABLE;
    public static final int MAT_COLLAR = TrayVoxelQuadBaker.MAT_WHITE;

    private static final int ALL_FACES = 0x3F;
    private static final int BIT_DOWN = 1 << 0;  // Direction.DOWN.get3DDataValue()
    private static final int BIT_UP = 1 << 1;    // Direction.UP.get3DDataValue()
    private static final int BIT_NORTH = 1 << 2; // Direction.NORTH.get3DDataValue()
    private static final int BIT_SOUTH = 1 << 3; // Direction.SOUTH.get3DDataValue()
    private static final int BIT_WEST = 1 << 4;  // Direction.WEST.get3DDataValue()
    private static final int BIT_EAST = 1 << 5;  // Direction.EAST.get3DDataValue()

    private static final float SHADE_UP = 1.00f;
    private static final float SHADE_DOWN = 0.90f;
    private static final float SHADE_NS = 0.96f;
    private static final float SHADE_WE = 0.93f;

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
        final Material.Baked resolvedSheath = sheathMat;

        QuadCollection.Builder builder = new QuadCollection.Builder();
        MutableQuad mq = new MutableQuad();

        emitStandaloneQuads(spec.paletteId(), key.armMask(), key.collarMask(),
                (face, matKind, pid, argb, shade, emission,
                 x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3,
                 u0, v0, u1, v1, u2, v2, u3, v3) -> {
                    Material.Baked mat = (matKind == MAT_COLLAR) ? this.collarMat : resolvedSheath;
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

        return new SimpleModelWrapper(builder.build(), true, resolvedSheath);
    }

    /**
     * Pure-Java quad emitter for {@code beyondstorage:standalone_cable}, shared by chunk baking and
     * headless CCW winding / comb-artifact audit tests.
     */
    public static void emitStandaloneQuads(
            short paletteId,
            int armMask,
            int collarMask,
            TrayVoxelQuadBaker.EmittedQuadConsumer out
    ) {
        CableSpec spec = CablePalette.byPaletteId(paletteId);
        if (spec == null) {
            spec = CablePalette.CAT_6A_10G;
        }
        float r = standaloneHalfExtentPx(spec);
        float c0 = 8.0f - r;
        float c1 = 8.0f + r;
        float collarHalf = r + COLLAR_EXTRA_HALF_PX;
        int pid = spec.paletteId();

        // Check straight single-axis runs (0, 1, or 2 opposite arms along one axis) for 1 monolithic prism.
        int masked = armMask & ALL_FACES;
        int maskedCollar = collarMask & masked;
        boolean hasVert = (masked & (BIT_DOWN | BIT_UP)) != 0;
        boolean hasNs = (masked & (BIT_NORTH | BIT_SOUTH)) != 0;
        boolean hasWe = (masked & (BIT_WEST | BIT_EAST)) != 0;
        int activeAxes = (hasVert ? 1 : 0) + (hasNs ? 1 : 0) + (hasWe ? 1 : 0);

        if (activeAxes == 1) {
            if (hasVert) {
                boolean d = (masked & BIT_DOWN) != 0;
                boolean u = (masked & BIT_UP) != 0;
                boolean dc = (maskedCollar & BIT_DOWN) != 0;
                boolean uc = (maskedCollar & BIT_UP) != 0;
                float y0 = d ? (dc ? COLLAR_DEPTH_PX : 0.0f) : c0;
                float y1 = u ? (uc ? 16.0f - COLLAR_DEPTH_PX : 16.0f) : c1;
                addBox(out, MAT_SHEATH, pid, 0xFFFFFFFF, true, (byte) 1, ALL_FACES, c0, y0, c0, c1, y1, c1);
                if (dc) {
                    addCollar(out, pid, 1, collarHalf, 0.0f, COLLAR_DEPTH_PX);
                }
                if (uc) {
                    addCollar(out, pid, 1, collarHalf, 16.0f - COLLAR_DEPTH_PX, 16.0f);
                }
            } else if (hasNs) {
                boolean n = (masked & BIT_NORTH) != 0;
                boolean s = (masked & BIT_SOUTH) != 0;
                boolean nc = (maskedCollar & BIT_NORTH) != 0;
                boolean sc = (maskedCollar & BIT_SOUTH) != 0;
                float z0 = n ? (nc ? COLLAR_DEPTH_PX : 0.0f) : c0;
                float z1 = s ? (sc ? 16.0f - COLLAR_DEPTH_PX : 16.0f) : c1;
                addBox(out, MAT_SHEATH, pid, 0xFFFFFFFF, true, (byte) 2, ALL_FACES, c0, c0, z0, c1, c1, z1);
                if (nc) {
                    addCollar(out, pid, 2, collarHalf, 0.0f, COLLAR_DEPTH_PX);
                }
                if (sc) {
                    addCollar(out, pid, 2, collarHalf, 16.0f - COLLAR_DEPTH_PX, 16.0f);
                }
            } else {
                boolean w = (masked & BIT_WEST) != 0;
                boolean e = (masked & BIT_EAST) != 0;
                boolean wc = (maskedCollar & BIT_WEST) != 0;
                boolean ec = (maskedCollar & BIT_EAST) != 0;
                float x0 = w ? (wc ? COLLAR_DEPTH_PX : 0.0f) : c0;
                float x1 = e ? (ec ? 16.0f - COLLAR_DEPTH_PX : 16.0f) : c1;
                addBox(out, MAT_SHEATH, pid, 0xFFFFFFFF, true, (byte) 0, ALL_FACES, x0, c0, c0, x1, c1, c1);
                if (wc) {
                    addCollar(out, pid, 0, collarHalf, 0.0f, COLLAR_DEPTH_PX);
                }
                if (ec) {
                    addCollar(out, pid, 0, collarHalf, 16.0f - COLLAR_DEPTH_PX, 16.0f);
                }
            }
            return;
        }

        // Core hub cube (isolated 0-arm cable or multi-axis junction). Skip internal faces facing arms.
        byte coreAxis = hasNs ? (byte) 2 : (hasWe ? (byte) 0 : (byte) 1);
        int coreFaceMask = (~masked) & ALL_FACES;
        addBox(out, MAT_SHEATH, pid, 0xFFFFFFFF, true, coreAxis, coreFaceMask, c0, c0, c0, c1, c1, c1);

        for (Direction dir : DIRS) {
            int bit = 1 << dir.get3DDataValue();
            if ((masked & bit) == 0) {
                continue;
            }
            boolean hasCollar = (maskedCollar & bit) != 0;
            float collarInset = hasCollar ? COLLAR_DEPTH_PX : 0.0f;
            int oppBit = 1 << dir.getOpposite().get3DDataValue();
            int armFaces = ALL_FACES & ~oppBit;
            switch (dir) {
                case DOWN -> {
                    addBox(out, MAT_SHEATH, pid, 0xFFFFFFFF, true, (byte) 1, armFaces, c0, collarInset, c0, c1, c0, c1);
                    if (hasCollar) {
                        addCollar(out, pid, 1, collarHalf, 0.0f, COLLAR_DEPTH_PX);
                    }
                }
                case UP -> {
                    addBox(out, MAT_SHEATH, pid, 0xFFFFFFFF, true, (byte) 1, armFaces, c0, c1, c0, c1, 16.0f - collarInset, c1);
                    if (hasCollar) {
                        addCollar(out, pid, 1, collarHalf, 16.0f - COLLAR_DEPTH_PX, 16.0f);
                    }
                }
                case NORTH -> {
                    addBox(out, MAT_SHEATH, pid, 0xFFFFFFFF, true, (byte) 2, armFaces, c0, c0, collarInset, c1, c1, c0);
                    if (hasCollar) {
                        addCollar(out, pid, 2, collarHalf, 0.0f, COLLAR_DEPTH_PX);
                    }
                }
                case SOUTH -> {
                    addBox(out, MAT_SHEATH, pid, 0xFFFFFFFF, true, (byte) 2, armFaces, c0, c0, c1, c1, c1, 16.0f - collarInset);
                    if (hasCollar) {
                        addCollar(out, pid, 2, collarHalf, 16.0f - COLLAR_DEPTH_PX, 16.0f);
                    }
                }
                case WEST -> {
                    addBox(out, MAT_SHEATH, pid, 0xFFFFFFFF, true, (byte) 0, armFaces, collarInset, c0, c0, c0, c1, c1);
                    if (hasCollar) {
                        addCollar(out, pid, 0, collarHalf, 0.0f, COLLAR_DEPTH_PX);
                    }
                }
                case EAST -> {
                    addBox(out, MAT_SHEATH, pid, 0xFFFFFFFF, true, (byte) 0, armFaces, c1, c0, c0, 16.0f - collarInset, c1, c1);
                    if (hasCollar) {
                        addCollar(out, pid, 0, collarHalf, 16.0f - COLLAR_DEPTH_PX, 16.0f);
                    }
                }
            }
        }
    }

    /**
     * Exact uniform standalone cross-section half-extent in pixels:
     * {@code 2.50 px} data, {@code 3.00 px} power/DAC, {@code 3.50 px} MPO/OSFP trunks.
     */
    public static float standaloneHalfExtentPx(CableSpec spec) {
        if (spec.radiusPx() >= 0.85f) {
            return 1.75f; // 3.50 x 3.50 px MPO/OSFP trunks
        }
        if (spec.radiusPx() >= 0.70f) {
            return 1.50f; // 3.00 x 3.00 px Power / DAC
        }
        return 1.25f; // 2.50 x 2.50 px standard copper / fiber
    }

    private static void addCollar(
            TrayVoxelQuadBaker.EmittedQuadConsumer out,
            int pid,
            int axis,
            float collarHalf,
            float t0,
            float t1
    ) {
        float w0 = 8.0f - collarHalf;
        float w1 = 8.0f + collarHalf;
        if (axis == 0) {
            addBox(out, MAT_COLLAR, pid, 0xFFFFFFFF, false, (byte) 0, ALL_FACES, t0, w0, w0, t1, w1, w1);
        } else if (axis == 1) {
            addBox(out, MAT_COLLAR, pid, 0xFFFFFFFF, false, (byte) 1, ALL_FACES, w0, t0, w0, w1, t1, w1);
        } else {
            addBox(out, MAT_COLLAR, pid, 0xFFFFFFFF, false, (byte) 2, ALL_FACES, w0, w0, t0, w1, w1, t1);
        }
    }

    private static void addBox(
            TrayVoxelQuadBaker.EmittedQuadConsumer out,
            int matKind,
            int pid,
            int baseColor,
            boolean sheathUv,
            byte runAxis,
            int faceMask,
            float px0, float py0, float pz0,
            float px1, float py1, float pz1
    ) {
        float x0 = px0 * PX, y0 = py0 * PX, z0 = pz0 * PX;
        float x1 = px1 * PX, y1 = py1 * PX, z1 = pz1 * PX;
        int cUp = scaleRgb(baseColor, SHADE_UP);
        int cDown = scaleRgb(baseColor, SHADE_DOWN);
        int cNs = scaleRgb(baseColor, SHADE_NS);
        int cWe = scaleRgb(baseColor, SHADE_WE);

        // Strict outward OpenGL CCW winding order on all 6 cuboid faces:
        if ((faceMask & BIT_DOWN) != 0) {
            emitFace(out, Direction.DOWN, matKind, pid, cDown, sheathUv, runAxis, 1,
                    px0, py0, pz1, px0, py0, pz0, px1, py0, pz0, px1, py0, pz1,
                    x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1);
        }
        if ((faceMask & BIT_UP) != 0) {
            emitFace(out, Direction.UP, matKind, pid, cUp, sheathUv, runAxis, 1,
                    px0, py1, pz0, px0, py1, pz1, px1, py1, pz1, px1, py1, pz0,
                    x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
        }
        if ((faceMask & BIT_NORTH) != 0) {
            emitFace(out, Direction.NORTH, matKind, pid, cNs, sheathUv, runAxis, 2,
                    px1, py1, pz0, px1, py0, pz0, px0, py0, pz0, px0, py1, pz0,
                    x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0);
        }
        if ((faceMask & BIT_SOUTH) != 0) {
            emitFace(out, Direction.SOUTH, matKind, pid, cNs, sheathUv, runAxis, 2,
                    px0, py1, pz1, px0, py0, pz1, px1, py0, pz1, px1, py1, pz1,
                    x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1);
        }
        if ((faceMask & BIT_WEST) != 0) {
            emitFace(out, Direction.WEST, matKind, pid, cWe, sheathUv, runAxis, 0,
                    px0, py1, pz0, px0, py0, pz0, px0, py0, pz1, px0, py1, pz1,
                    x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1);
        }
        if ((faceMask & BIT_EAST) != 0) {
            emitFace(out, Direction.EAST, matKind, pid, cWe, sheathUv, runAxis, 0,
                    px1, py1, pz1, px1, py0, pz1, px1, py0, pz0, px1, py1, pz0,
                    x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0);
        }
    }

    private static void emitFace(
            TrayVoxelQuadBaker.EmittedQuadConsumer out,
            Direction face,
            int matKind,
            int pid,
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
        float u0, v0, u1, v1, u2, v2, u3, v3;
        if (sheathUv && faceNormalAxis != runAxis) {
            u0 = Math.clamp(runCoord(runAxis, px0, py0, pz0) * PX, UV_MIN, UV_MAX);
            u1 = Math.clamp(runCoord(runAxis, px1, py1, pz1) * PX, UV_MIN, UV_MAX);
            u2 = Math.clamp(runCoord(runAxis, px2, py2, pz2) * PX, UV_MIN, UV_MAX);
            u3 = Math.clamp(runCoord(runAxis, px3, py3, pz3) * PX, UV_MIN, UV_MAX);
            float c0 = crossCoord(runAxis, faceNormalAxis, px0, py0, pz0);
            float c1 = crossCoord(runAxis, faceNormalAxis, px1, py1, pz1);
            float c2 = crossCoord(runAxis, faceNormalAxis, px2, py2, pz2);
            float c3 = crossCoord(runAxis, faceNormalAxis, px3, py3, pz3);
            float cMin = Math.min(Math.min(c0, c1), Math.min(c2, c3));
            float span = Math.max(Math.max(c0, c1), Math.max(c2, c3)) - cMin;
            float inv = span > 1e-4f ? (1.0f / span) : 1.0f;
            v0 = Math.clamp((c0 - cMin) * inv, UV_MIN, UV_MAX);
            v1 = Math.clamp((c1 - cMin) * inv, UV_MIN, UV_MAX);
            v2 = Math.clamp((c2 - cMin) * inv, UV_MIN, UV_MAX);
            v3 = Math.clamp((c3 - cMin) * inv, UV_MIN, UV_MAX);
        } else if (sheathUv) {
            u0 = 0.25f; v0 = 0.25f;
            u1 = 0.25f; v1 = 0.75f;
            u2 = 0.75f; v2 = 0.75f;
            u3 = 0.75f; v3 = 0.25f;
        } else {
            u0 = UV_MIN; v0 = UV_MIN;
            u1 = UV_MIN; v1 = UV_MAX;
            u2 = UV_MAX; v2 = UV_MAX;
            u3 = UV_MAX; v3 = UV_MIN;
        }
        out.accept(face, matKind, pid, color, true, 0,
                x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3,
                u0, v0, u1, v1, u2, v2, u3, v3);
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
