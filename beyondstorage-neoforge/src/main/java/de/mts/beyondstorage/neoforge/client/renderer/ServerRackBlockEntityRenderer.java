package de.mts.beyondstorage.neoforge.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import de.mts.beyondstorage.neoforge.block.ServerRackBlock;
import de.mts.beyondstorage.neoforge.blockentity.RackRenderState;
import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import de.mts.beyondstorage.neoforge.client.model.ServerRackDynamicModel;
import de.mts.beyondstorage.neoforge.client.model.ServerRackModuleQuadBuilder;
import de.mts.beyondstorage.neoforge.runtime.KvmAnimationLogic;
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
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Lightweight insert/extract slide renderer (6 ticks) and 2-phase 3D KVM console renderer
 * ({@value KvmAnimationLogic#TOTAL_TICKS} ticks) for {@link ServerRackBlockEntity}.
 *
 * <p>Emits <strong>0 draw calls</strong> in steady state.
 */
public final class ServerRackBlockEntityRenderer
        implements BlockEntityRenderer<ServerRackBlockEntity, ServerRackBlockEntityRenderer.RackAnimRenderState> {
    private static final int[] EMPTY_TINTS = new int[0];
    private static final float SLIDE_DISTANCE = 6.0f / 16.0f;

    public ServerRackBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public RackAnimRenderState createRenderState() {
        return new RackAnimRenderState();
    }

    @Override
    public void extractRenderState(
            ServerRackBlockEntity rackBe,
            RackAnimRenderState state,
            float partialTick,
            Vec3 cameraPos,
            ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress
    ) {
        if (!rackBe.isClientAnimating()) {
            state.active = false;
            state.slot = null;
            return;
        }
        BlockEntityRenderState.extractBase(rackBe, state, breakProgress);
        state.active = true;
        state.facing = rackBe.getBlockState().getValue(ServerRackBlock.FACING);
        state.animMode = rackBe.getClientAnimMode();
        state.slot = rackBe.getClientAnimSlot();
        float duration = (rackBe.getClientAnimMode() == ServerRackBlockEntity.ANIM_KVM_DEPLOY
                || rackBe.getClientAnimMode() == ServerRackBlockEntity.ANIM_KVM_RETRACT)
                ? KvmAnimationLogic.TOTAL_TICKS
                : ServerRackBlockEntity.ANIM_DURATION_TICKS;
        float elapsed = (duration - rackBe.getClientAnimTicksRemaining()) + partialTick;
        state.elapsedTicks = Math.clamp(elapsed, 0.0f, duration);
        state.progress = Math.clamp(elapsed / duration, 0.0f, 1.0f);
    }

    @Override
    public void submit(
            RackAnimRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            CameraRenderState cameraState
    ) {
        if (!state.active || state.slot == null || state.animMode == ServerRackBlockEntity.ANIM_NONE) {
            return;
        }
        Material.Baked modulesMat = ServerRackDynamicModel.getBakedModulesMaterial();
        if (modulesMat == null) {
            return;
        }
        Material.Baked emissiveMat = ServerRackDynamicModel.getBakedEmissiveMaterial();

        if (state.animMode == ServerRackBlockEntity.ANIM_KVM_DEPLOY
                || state.animMode == ServerRackBlockEntity.ANIM_KVM_RETRACT) {
            boolean deploying = (state.animMode == ServerRackBlockEntity.ANIM_KVM_DEPLOY);
            KvmAnimationLogic.KvmPose pose = KvmAnimationLogic.evaluate(deploying, state.elapsedTicks);
            QuadCollection.Builder builder = new QuadCollection.Builder();
            ServerRackModuleQuadBuilder.appendKvmQuads(builder, modulesMat, emissiveMat, state.facing, state.slot, pose);
            BlockStateModelPart part = new SimpleModelWrapper(builder.build(), true, modulesMat);
            collector.submitBlockModel(
                    poseStack,
                    RenderTypes.cutoutMovingBlock(),
                    List.of(part),
                    EMPTY_TINTS,
                    state.lightCoords,
                    OverlayTexture.NO_OVERLAY,
                    0
            );
            return;
        }

        float t = state.progress;
        float inv = 1.0f - t;
        float eased = 1.0f - (inv * inv * inv); // cubic ease-out

        float outward = (state.animMode == ServerRackBlockEntity.ANIM_INSERT)
                ? (1.0f - eased) * SLIDE_DISTANCE
                : eased * SLIDE_DISTANCE;

        QuadCollection.Builder builder = new QuadCollection.Builder();
        ServerRackModuleQuadBuilder.appendModuleQuads(builder, modulesMat, emissiveMat, state.facing, state.slot);
        BlockStateModelPart part = new SimpleModelWrapper(builder.build(), true, modulesMat);

        poseStack.pushPose();
        poseStack.translate(
                state.facing.getStepX() * outward,
                0.0f,
                state.facing.getStepZ() * outward
        );
        collector.submitBlockModel(
                poseStack,
                RenderTypes.cutoutMovingBlock(),
                List.of(part),
                EMPTY_TINTS,
                state.lightCoords,
                OverlayTexture.NO_OVERLAY,
                0
        );
        poseStack.popPose();
    }

    public static final class RackAnimRenderState extends BlockEntityRenderState {
        public boolean active;
        public Direction facing = Direction.NORTH;
        public byte animMode = ServerRackBlockEntity.ANIM_NONE;
        public float elapsedTicks;
        public float progress;
        public RackRenderState.@Nullable SlotVisual slot;
    }
}
