package de.mts.beyondstorage.neoforge.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import de.mts.beyondstorage.neoforge.block.CoolingTowerBlock;
import de.mts.beyondstorage.neoforge.block.CoolingTowerMode;
import de.mts.beyondstorage.neoforge.blockentity.ActiveCoolingTowerBlockEntity;
import de.mts.beyondstorage.neoforge.client.model.NetworkCableDynamicModel;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.quad.MutableQuad;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Renders the animated 6-blade 3D rotor inside {@code beyondstorage:active_cooling_tower}.
 *
 * <p>Strictly distance-culled at {@value #VIEW_DISTANCE_BLOCKS} blocks and variable-speed driven
 * by {@link CoolingTowerMode}: {@code 0°/s} OFF, {@code 240°/s} AIR, {@code 540°/s} FLUID
 * (with emissive cyan hub ring).
 */
public final class ActiveCoolingTowerBlockEntityRenderer
        implements BlockEntityRenderer<ActiveCoolingTowerBlockEntity, ActiveCoolingTowerBlockEntityRenderer.RotorRenderState> {
    public static final int VIEW_DISTANCE_BLOCKS = 48;
    private static final double MAX_DIST_SQR = VIEW_DISTANCE_BLOCKS * VIEW_DISTANCE_BLOCKS;

    public static final float SPEED_OFF_DEG_PER_SEC = 0.0f;
    public static final float SPEED_AIR_DEG_PER_SEC = 240.0f;
    public static final float SPEED_FLUID_DEG_PER_SEC = 540.0f;

    private static final float PX = 1.0f / 16.0f;
    private static final float UV_MIN = 0.001f;
    private static final float UV_MAX = 0.999f;
    private static final int[] EMPTY_TINTS = new int[0];

    private static final int HUB_COLOR = 0xFF3B4454;
    private static final int NOSE_COLOR = 0xFF556175;
    private static final int BLADE_DARK = 0xFF232934;
    private static final int BLADE_EDGE = 0xFF94A3B8;
    private static final int FLUID_RING_COLOR = UiTokens.ACCENT_CYAN;

    private static final float ROTOR_CENTER_Z_PX = 11.2f;
    private static final float HUB_HALF_THICK_PX = 0.90f; // Hub Z in [10.3 .. 12.1], with 0.40 nose caps -> [9.9 .. 12.5]
    private static final float NOSE_LEN_PX = 0.40f;
    private static final float HUB_RADIUS_PX = 0.72f;
    private static final int BLADE_COUNT = 6;
    private static final float BLADE_PITCH_RAD = (float) Math.toRadians(28.0);
    private static final float BLADE_INNER_R_PX = 0.68f;
    private static final float BLADE_OUTER_R_PX = 2.35f;
    private static final float BLADE_HALF_CHORD_PX = 0.42f;
    private static final float BLADE_HALF_THICK_PX = 0.12f;

    // 2x2 axial fan centers in block-local pixel space (strictly clear of [0..2]/[14..16] walls and [7.5..8.5] cross).
    private static final float[][] FAN_CENTERS_PX = {
            {4.5f, 4.5f},
            {11.5f, 4.5f},
            {4.5f, 11.5f},
            {11.5f, 11.5f}
    };

    public ActiveCoolingTowerBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public int getViewDistance() {
        return VIEW_DISTANCE_BLOCKS;
    }

    @Override
    public boolean shouldRender(ActiveCoolingTowerBlockEntity be, Vec3 cameraPos) {
        return Vec3.atCenterOf(be.getBlockPos()).distanceToSqr(cameraPos) <= MAX_DIST_SQR;
    }

    @Override
    public RotorRenderState createRenderState() {
        return new RotorRenderState();
    }

    @Override
    public void extractRenderState(
            ActiveCoolingTowerBlockEntity be,
            RotorRenderState state,
            float partialTick,
            Vec3 cameraPos,
            ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress
    ) {
        if (Vec3.atCenterOf(be.getBlockPos()).distanceToSqr(cameraPos) > MAX_DIST_SQR) {
            state.visible = false;
            return;
        }
        BlockEntityRenderState.extractBase(be, state, breakProgress);
        CoolingTowerMode mode = be.getBlockState().getValue(CoolingTowerBlock.COOLING_MODE);
        Direction facing = be.getBlockState().getValue(CoolingTowerBlock.FACING);

        float speed = switch (mode) {
            case AIR -> SPEED_AIR_DEG_PER_SEC;
            case FLUID -> SPEED_FLUID_DEG_PER_SEC;
            default -> SPEED_OFF_DEG_PER_SEC;
        };

        long nowNanos = System.nanoTime();
        if (be.lastFrameNanos != 0L && speed > 0.0f) {
            float dtSec = Math.clamp((nowNanos - be.lastFrameNanos) * 1.0e-9f, 0.0f, 0.1f);
            float next = (be.clientAngleDeg + speed * dtSec) % 360.0f;
            if (next < 0.0f) {
                next += 360.0f;
            }
            be.clientAngleDeg = next;
        }
        be.lastFrameNanos = nowNanos;

        state.visible = true;
        state.facing = facing;
        state.mode = mode;
        state.angleDeg = be.clientAngleDeg;
    }

    @Override
    public void submit(
            RotorRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            CameraRenderState cameraState
    ) {
        if (!state.visible) {
            return;
        }
        Material.Baked whiteMat = NetworkCableDynamicModel.getBakedWhiteMaterial();
        if (whiteMat == null) {
            return;
        }

        QuadCollection.Builder builder = new QuadCollection.Builder();
        MutableQuad mq = new MutableQuad();
        float cosP = (float) Math.cos(BLADE_PITCH_RAD);
        float sinP = (float) Math.sin(BLADE_PITCH_RAD);

        for (int fanIdx = 0; fanIdx < FAN_CENTERS_PX.length; fanIdx++) {
            float cx = FAN_CENTERS_PX[fanIdx][0];
            float cy = FAN_CENTERS_PX[fanIdx][1];
            float spinSign = (fanIdx == 1 || fanIdx == 2) ? -1.0f : 1.0f;
            float angleRad = (float) Math.toRadians(state.angleDeg * spinSign + fanIdx * 15.0f);
            float cosRot = (float) Math.cos(angleRad);
            float sinRot = (float) Math.sin(angleRad);

            // Compact octagonal hub (Z = 10.3 .. 12.1 px) + front/rear nose caps (Z = 9.9 .. 12.5 px).
            addOctagonalCylinder(builder, mq, whiteMat, state.facing, cx, cy, cosRot, sinRot,
                    HUB_RADIUS_PX, ROTOR_CENTER_Z_PX - HUB_HALF_THICK_PX, ROTOR_CENTER_Z_PX + HUB_HALF_THICK_PX,
                    HUB_COLOR, false);
            addOctagonalCylinder(builder, mq, whiteMat, state.facing, cx, cy, cosRot, sinRot,
                    0.42f, ROTOR_CENTER_Z_PX - HUB_HALF_THICK_PX - NOSE_LEN_PX, ROTOR_CENTER_Z_PX - HUB_HALF_THICK_PX,
                    NOSE_COLOR, false);
            addOctagonalCylinder(builder, mq, whiteMat, state.facing, cx, cy, cosRot, sinRot,
                    0.42f, ROTOR_CENTER_Z_PX + HUB_HALF_THICK_PX, ROTOR_CENTER_Z_PX + HUB_HALF_THICK_PX + NOSE_LEN_PX,
                    NOSE_COLOR, false);

            // Emissive cyan hub ring in FLUID mode.
            if (state.mode == CoolingTowerMode.FLUID) {
                addHubRing(builder, mq, whiteMat, state.facing, cx, cy, cosRot, sinRot,
                        0.74f, 0.96f, ROTOR_CENTER_Z_PX - 0.45f, ROTOR_CENTER_Z_PX + 0.45f,
                        FLUID_RING_COLOR, true);
            }

            // 6 angled thick 3D blades evenly spaced at 60° intervals around this rotor's Z axis.
            for (int i = 0; i < BLADE_COUNT; i++) {
                float bladeAng = (float) (i * (Math.PI * 2.0 / BLADE_COUNT));
                float cosB = (float) Math.cos(bladeAng);
                float sinB = (float) Math.sin(bladeAng);
                addPitchedBlade(builder, mq, whiteMat, state.facing, cx, cy, cosRot, sinRot, cosB, sinB, cosP, sinP);
            }
        }

        BlockStateModelPart rotorPart = new SimpleModelWrapper(builder.build(), true, whiteMat);
        collector.submitBlockModel(
                poseStack,
                RenderTypes.cutoutMovingBlock(),
                List.of(rotorPart),
                EMPTY_TINTS,
                state.lightCoords,
                OverlayTexture.NO_OVERLAY,
                0
        );
    }

    private static void addPitchedBlade(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked mat,
            Direction facing,
            float cx, float cy,
            float cosRot, float sinRot,
            float cosB, float sinB,
            float cosP, float sinP
    ) {
        float u0 = BLADE_INNER_R_PX;
        float u1 = BLADE_OUTER_R_PX;
        float v0 = -BLADE_HALF_CHORD_PX;
        float v1 = BLADE_HALF_CHORD_PX;
        float w0 = -BLADE_HALF_THICK_PX;
        float w1 = BLADE_HALF_THICK_PX;

        float[] p000 = bladePoint(u0, v0, w0, cosB, sinB, cosP, sinP);
        float[] p010 = bladePoint(u0, v1, w0, cosB, sinB, cosP, sinP);
        float[] p110 = bladePoint(u1, v1, w0, cosB, sinB, cosP, sinP);
        float[] p100 = bladePoint(u1, v0, w0, cosB, sinB, cosP, sinP);

        float[] p001 = bladePoint(u0, v0, w1, cosB, sinB, cosP, sinP);
        float[] p011 = bladePoint(u0, v1, w1, cosB, sinB, cosP, sinP);
        float[] p111 = bladePoint(u1, v1, w1, cosB, sinB, cosP, sinP);
        float[] p101 = bladePoint(u1, v0, w1, cosB, sinB, cosP, sinP);

        // Front & back broad blade faces
        addRotorQuad(builder, mq, mat, facing, cx, cy, cosRot, sinRot, p000, p010, p110, p100, BLADE_DARK, false);
        addRotorQuad(builder, mq, mat, facing, cx, cy, cosRot, sinRot, p101, p111, p011, p001, BLADE_DARK, false);
        // Leading edge highlight (+v side)
        addRotorQuad(builder, mq, mat, facing, cx, cy, cosRot, sinRot, p010, p011, p111, p110, BLADE_EDGE, false);
        // Trailing edge (-v side)
        addRotorQuad(builder, mq, mat, facing, cx, cy, cosRot, sinRot, p100, p101, p001, p000, BLADE_DARK, false);
        // Outer tip (+u side)
        addRotorQuad(builder, mq, mat, facing, cx, cy, cosRot, sinRot, p100, p110, p111, p101, BLADE_EDGE, false);
        // Inner root (-u side)
        addRotorQuad(builder, mq, mat, facing, cx, cy, cosRot, sinRot, p001, p011, p010, p000, BLADE_DARK, false);
    }

    private static float[] bladePoint(
            float u, float v, float w,
            float cosB, float sinB,
            float cosP, float sinP
    ) {
        float pv = v * cosP - w * sinP;
        float pw = v * sinP + w * cosP;
        float rx = u * cosB - pv * sinB;
        float ry = u * sinB + pv * cosB;
        float rz = ROTOR_CENTER_Z_PX + pw;
        return new float[]{rx, ry, rz};
    }

    private static void addOctagonalCylinder(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked mat,
            Direction facing,
            float cxPx, float cyPx,
            float cosRot, float sinRot,
            float radiusPx, float z0Px, float z1Px,
            int argb,
            boolean emissive
    ) {
        int sides = 8;
        float[][] front = new float[sides][3];
        float[][] back = new float[sides][3];
        for (int i = 0; i < sides; i++) {
            float a = (float) (i * (Math.PI * 2.0 / sides) + Math.PI / 8.0);
            float cx = (float) Math.cos(a) * radiusPx;
            float cy = (float) Math.sin(a) * radiusPx;
            front[i] = new float[]{cx, cy, z0Px};
            back[i] = new float[]{cx, cy, z1Px};
        }
        for (int i = 0; i < sides; i++) {
            int j = (i + 1) % sides;
            addRotorQuad(builder, mq, mat, facing, cxPx, cyPx, cosRot, sinRot, front[i], front[j], back[j], back[i], argb, emissive);
        }
        // Caps built from quad fans (0,1,2,3), (0,3,4,5), (0,5,6,7)
        for (int i = 1; i + 2 < sides; i += 2) {
            addRotorQuad(builder, mq, mat, facing, cxPx, cyPx, cosRot, sinRot, front[0], front[i + 2], front[i + 1], front[i], argb, emissive);
            addRotorQuad(builder, mq, mat, facing, cxPx, cyPx, cosRot, sinRot, back[0], back[i], back[i + 1], back[i + 2], argb, emissive);
        }
    }

    private static void addHubRing(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked mat,
            Direction facing,
            float cxPx, float cyPx,
            float cosRot, float sinRot,
            float innerR, float outerR,
            float z0Px, float z1Px,
            int argb,
            boolean emissive
    ) {
        int sides = 8;
        for (int i = 0; i < sides; i++) {
            float a0 = (float) (i * (Math.PI * 2.0 / sides));
            float a1 = (float) ((i + 1) * (Math.PI * 2.0 / sides));
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);

            float[] o00 = {c0 * outerR, s0 * outerR, z0Px};
            float[] o10 = {c1 * outerR, s1 * outerR, z0Px};
            float[] o11 = {c1 * outerR, s1 * outerR, z1Px};
            float[] o01 = {c0 * outerR, s0 * outerR, z1Px};
            float[] i00 = {c0 * innerR, s0 * innerR, z0Px};
            float[] i10 = {c1 * innerR, s1 * innerR, z0Px};
            float[] i11 = {c1 * innerR, s1 * innerR, z1Px};
            float[] i01 = {c0 * innerR, s0 * innerR, z1Px};

            addRotorQuad(builder, mq, mat, facing, cxPx, cyPx, cosRot, sinRot, o00, o10, o11, o01, argb, emissive);
            addRotorQuad(builder, mq, mat, facing, cxPx, cyPx, cosRot, sinRot, i00, i10, o10, o00, argb, emissive);
            addRotorQuad(builder, mq, mat, facing, cxPx, cyPx, cosRot, sinRot, o01, o11, i11, i01, argb, emissive);
        }
    }

    private static void addRotorQuad(
            QuadCollection.Builder builder,
            MutableQuad mq,
            Material.Baked mat,
            Direction facing,
            float cxPx, float cyPx,
            float cosRot, float sinRot,
            float[] p0, float[] p1, float[] p2, float[] p3,
            int argb,
            boolean emissive
    ) {
        mq.reset()
                .setSprite(mat)
                .setColor(argb)
                .setShade(!emissive)
                .setAmbientOcclusion(false)
                .setLightEmission(emissive ? 15 : 0);
        setRotorPos(mq, 0, facing, cxPx, cyPx, cosRot, sinRot, p0);
        setRotorPos(mq, 1, facing, cxPx, cyPx, cosRot, sinRot, p1);
        setRotorPos(mq, 2, facing, cxPx, cyPx, cosRot, sinRot, p2);
        setRotorPos(mq, 3, facing, cxPx, cyPx, cosRot, sinRot, p3);
        mq.setUvFromSprite(0, UV_MIN, UV_MIN);
        mq.setUvFromSprite(1, UV_MIN, UV_MAX);
        mq.setUvFromSprite(2, UV_MAX, UV_MAX);
        mq.setUvFromSprite(3, UV_MAX, UV_MIN);
        mq.recomputeNormals(false);
        builder.addUnculledFace(mq.toBakedQuad());
    }

    private static void setRotorPos(
            MutableQuad mq, int idx, Direction facing, float cxPx, float cyPx, float cosRot, float sinRot, float[] p
    ) {
        // Rotate around local Z axis of this rotor centered at (cxPx, cyPx) in pixel space.
        float rx = (p[0] * cosRot - p[1] * sinRot) + (cxPx - 8.0f);
        float ry = (p[0] * sinRot + p[1] * cosRot) + (cyPx - 8.0f);
        float dz = p[2] - 8.0f;

        // Rotate horizontal offset around block center (8, 8, 8) to align local NORTH (-Z) with facing.
        float wx;
        float wz;
        switch (facing) {
            case SOUTH -> {
                wx = 8.0f - rx;
                wz = 8.0f - dz;
            }
            case EAST -> {
                wx = 8.0f - dz;
                wz = 8.0f + rx;
            }
            case WEST -> {
                wx = 8.0f + dz;
                wz = 8.0f - rx;
            }
            default -> {
                wx = 8.0f + rx;
                wz = 8.0f + dz;
            }
        }
        float wy = 8.0f + ry;
        mq.setPosition(idx, wx * PX, wy * PX, wz * PX);
    }

    public static final class RotorRenderState extends BlockEntityRenderState {
        public boolean visible;
        public Direction facing = Direction.NORTH;
        public CoolingTowerMode mode = CoolingTowerMode.OFF;
        public float angleDeg;
    }
}
