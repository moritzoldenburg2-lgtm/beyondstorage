package de.mts.beyondstorage.neoforge.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import de.mts.beyondstorage.neoforge.blockentity.ResearchBayBlockEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Renders the rotating preview station inside {@code beyondstorage:research_bay} and the
 * oscillating cyan optical laser plane while {@code scanning = true}.
 */
public final class ResearchBayBlockEntityRenderer
        implements BlockEntityRenderer<ResearchBayBlockEntity, ResearchBayBlockEntityRenderer.BayRenderState> {
    private static final int[] EMPTY_TINTS = new int[0];
    private static final int LASER_PLANE_ARGB = 0xAA22D3EE;
    private static final int LASER_CORE_ARGB = 0xFF22D3EE;

    private static final float PX = 1.0f / 16.0f;
    private static Material.@Nullable Baked cachedWhiteMat;
    private static @Nullable List<BlockStateModelPart> cachedLaserParts;

    private final ItemModelResolver itemModelResolver;

    public ResearchBayBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
        this.itemModelResolver = context.itemModelResolver();
    }

    @Override
    public BayRenderState createRenderState() {
        return new BayRenderState();
    }

    @Override
    public void extractRenderState(
            ResearchBayBlockEntity be,
            BayRenderState state,
            float partialTick,
            Vec3 cameraPos,
            ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress
    ) {
        ItemStack preview = be.getClientPreviewStack();
        boolean scanning = be.isClientScanning();
        if (preview.isEmpty() && !scanning) {
            state.active = false;
            state.previewState.clear();
            return;
        }
        BlockEntityRenderState.extractBase(be, state, breakProgress);
        state.active = true;
        state.scanning = scanning;
        float time = (be.getLevel() != null) ? (be.getLevel().getGameTime() + partialTick) : 0.0f;
        state.spinDeg = (time * 2.5f) % 360.0f;
        float wave = 0.5f + 0.5f * Mth.sin(time * 0.28f);
        state.laserYPx = 4.5f + wave * 7.0f;

        if (!preview.isEmpty()) {
            this.itemModelResolver.updateForTopItem(
                    state.previewState,
                    preview,
                    ItemDisplayContext.FIXED,
                    be.getLevel(),
                    null,
                    0
            );
        } else {
            state.previewState.clear();
        }
    }

    @Override
    public void submit(
            BayRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            CameraRenderState cameraState
    ) {
        if (!state.active) {
            return;
        }

        if (!state.previewState.isEmpty()) {
            poseStack.pushPose();
            poseStack.translate(0.5, 0.48, 0.5);
            poseStack.mulPose(Axis.YP.rotationDegrees(state.spinDeg));
            poseStack.scale(0.45f, 0.45f, 0.45f);
            state.previewState.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            poseStack.popPose();
        }

        if (state.scanning) {
            Material.Baked whiteMat = CondensateBasinBlockEntityRenderer.getWhiteBakedMaterial();
            if (whiteMat != null) {
                List<BlockStateModelPart> laserParts = getOrBakeLaser(whiteMat);
                poseStack.pushPose();
                poseStack.translate(0.0f, state.laserYPx * PX, 0.0f);
                collector.submitBlockModel(
                        poseStack,
                        RenderTypes.translucentMovingBlock(),
                        laserParts,
                        EMPTY_TINTS,
                        0x00F000F0,
                        OverlayTexture.NO_OVERLAY,
                        0
                );
                poseStack.popPose();
            }
        }
    }

    private static List<BlockStateModelPart> getOrBakeLaser(Material.Baked whiteMat) {
        if (cachedWhiteMat != whiteMat || cachedLaserParts == null) {
            QuadCollection.Builder laser = new QuadCollection.Builder();
            // Wide translucent cyan optical sweep plane centered at y = 0
            CondensateBasinBlockEntityRenderer.appendBox(laser, whiteMat,
                    2.5f, -0.15f, 2.5f, 13.5f, 0.15f, 13.5f, LASER_PLANE_ARGB);
            // Bright central scan core band centered at y = 0
            CondensateBasinBlockEntityRenderer.appendBox(laser, whiteMat,
                    2.5f, -0.06f, 7.6f, 13.5f, 0.06f, 8.4f, LASER_CORE_ARGB);
            cachedLaserParts = List.of(new SimpleModelWrapper(laser.build(), true, whiteMat));
            cachedWhiteMat = whiteMat;
        }
        return cachedLaserParts;
    }

    public static final class BayRenderState extends BlockEntityRenderState {
        public boolean active;
        public boolean scanning;
        public float spinDeg;
        public float laserYPx = 8.0f;
        public final ItemStackRenderState previewState = new ItemStackRenderState();
    }
}
