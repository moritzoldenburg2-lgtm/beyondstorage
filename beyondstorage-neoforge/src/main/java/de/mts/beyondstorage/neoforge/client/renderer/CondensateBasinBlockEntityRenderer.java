package de.mts.beyondstorage.neoforge.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import de.mts.beyondstorage.neoforge.blockentity.CondensateBasinBlockEntity;
import de.mts.beyondstorage.neoforge.client.model.NetworkCableDynamicModel;
import de.mts.beyondstorage.neoforge.process.DripArrayLogic;
import net.minecraft.client.Minecraft;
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
 * Lightweight renderer for {@code condensate_basin} emitting zero draw calls when empty.
 * Renders the fluid level inside {@code [2..14, 2..11, 2..14]} and the crystallized
 * {@code monosilicon_boule} prism when present.
 */
public final class CondensateBasinBlockEntityRenderer
        implements BlockEntityRenderer<CondensateBasinBlockEntity, CondensateBasinBlockEntityRenderer.BasinRenderState> {
    private static final float PX = 1.0f / 16.0f;
    private static final float UV_MIN = 0.001f;
    private static final float UV_MAX = 0.999f;
    private static final int[] EMPTY_TINTS = new int[0];
    private static final Direction[] DIRS = Direction.values();

    public CondensateBasinBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public BasinRenderState createRenderState() {
        return new BasinRenderState();
    }

    @Override
    public void extractRenderState(
            CondensateBasinBlockEntity be,
            BasinRenderState state,
            float partialTick,
            Vec3 cameraPos,
            ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress
    ) {
        int amt = be.getFluidAmount();
        boolean boule = be.hasBoule();
        if (amt <= 0 && !boule) {
            state.active = false;
            return;
        }
        BlockEntityRenderState.extractBase(be, state, breakProgress);
        state.active = true;
        state.fluidRatio = Math.clamp((float) amt / DripArrayLogic.BASIN_CAPACITY_MB, 0.0f, 1.0f);
        int baseColor = DripArrayLogic.fluidColorArgb(be.getFluidId());
        state.fluidArgb = (0xCC << 24) | (baseColor & 0x00FFFFFF);
        state.hasBoule = boule;
    }

    @Override
    public void submit(
            BasinRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            CameraRenderState cameraState
    ) {
        if (!state.active) {
            return;
        }
        Material.Baked whiteMat = getWhiteBakedMaterial();
        if (whiteMat == null) {
            return;
        }

        if (state.fluidRatio > 0.0f) {
            float topY = 2.0f + 9.0f * state.fluidRatio;
            QuadCollection.Builder fb = new QuadCollection.Builder();
            appendBox(fb, whiteMat, 2.05f, 2.02f, 2.05f, 13.95f, topY, 13.95f, state.fluidArgb);
            BlockStateModelPart fluidPart = new SimpleModelWrapper(fb.build(), true, whiteMat);
            collector.submitBlockModel(
                    poseStack,
                    RenderTypes.translucentMovingBlock(),
                    List.of(fluidPart),
                    EMPTY_TINTS,
                    state.lightCoords,
                    OverlayTexture.NO_OVERLAY,
                    0
            );
        }

        if (state.hasBoule) {
            QuadCollection.Builder bb = new QuadCollection.Builder();
            appendBox(bb, whiteMat, 5.0f, 2.02f, 5.0f, 11.0f, 8.0f, 11.0f, 0xFFCBD5E1);
            appendBox(bb, whiteMat, 6.0f, 8.0f, 6.0f, 10.0f, 9.0f, 10.0f, 0xFFE2E8F0);
            BlockStateModelPart boulePart = new SimpleModelWrapper(bb.build(), true, whiteMat);
            collector.submitBlockModel(
                    poseStack,
                    RenderTypes.cutoutMovingBlock(),
                    List.of(boulePart),
                    EMPTY_TINTS,
                    state.lightCoords,
                    OverlayTexture.NO_OVERLAY,
                    0
            );
        }
    }

    static Material.@Nullable Baked getWhiteBakedMaterial() {
        return NetworkCableDynamicModel.getBakedWhiteMaterial();
    }

    static void appendBox(
            QuadCollection.Builder builder,
            Material.Baked mat,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            int argb
    ) {
        MutableQuad mq = new MutableQuad();
        for (Direction face : DIRS) {
            mq.reset()
                    .setSprite(mat)
                    .setCubeFace(face, x0 * PX, y0 * PX, z0 * PX, x1 * PX, y1 * PX, z1 * PX)
                    .setColor(argb)
                    .setShade(true)
                    .setAmbientOcclusion(false)
                    .setLightEmission(0);
            mq.setUvFromSprite(0, UV_MIN, UV_MIN);
            mq.setUvFromSprite(1, UV_MIN, UV_MAX);
            mq.setUvFromSprite(2, UV_MAX, UV_MAX);
            mq.setUvFromSprite(3, UV_MAX, UV_MIN);
            mq.recomputeNormals(false);
            builder.addUnculledFace(mq.toBakedQuad());
        }
    }

    public static final class BasinRenderState extends BlockEntityRenderState {
        public boolean active;
        public float fluidRatio;
        public int fluidArgb = 0xCCCBD5E1;
        public boolean hasBoule;
    }
}
