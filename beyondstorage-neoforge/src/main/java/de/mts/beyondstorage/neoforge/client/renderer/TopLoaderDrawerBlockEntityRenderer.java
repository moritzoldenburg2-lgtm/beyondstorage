package de.mts.beyondstorage.neoforge.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import de.mts.beyondstorage.neoforge.block.TopLoaderDrawerBlock;
import de.mts.beyondstorage.neoforge.blockentity.TopLoaderDrawerBlockEntity;
import de.mts.beyondstorage.neoforge.blockentity.TopLoaderRenderState;
import de.mts.beyondstorage.neoforge.client.model.TopLoaderDrawerDynamicModel;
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
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Lightweight 8-tick ({@code 0.4 s}) cubic ease-out slide renderer for
 * {@link TopLoaderDrawerBlockEntity}.
 *
 * <p>Emits <strong>0 draw calls</strong> in steady state; resting drawers are baked 100% into the
 * chunk mesh by {@link TopLoaderDrawerDynamicModel}.
 */
public final class TopLoaderDrawerBlockEntityRenderer
        implements BlockEntityRenderer<TopLoaderDrawerBlockEntity, TopLoaderDrawerBlockEntityRenderer.DrawerAnimRenderState> {
    private static final int[] EMPTY_TINTS = new int[0];
    private static final float SLIDE_DISTANCE = 15.0f / 16.0f;

    private static final Set<TopLoaderDrawerBlockEntity> ACTIVE =
            Collections.newSetFromMap(new WeakHashMap<>());

    public TopLoaderDrawerBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
    }

    public static void trackAnimation(TopLoaderDrawerBlockEntity drawerBe) {
        ACTIVE.add(drawerBe);
    }

    public static void onClientTickPost(ClientTickEvent.Post event) {
        if (ACTIVE.isEmpty()) {
            return;
        }
        Iterator<TopLoaderDrawerBlockEntity> it = ACTIVE.iterator();
        while (it.hasNext()) {
            TopLoaderDrawerBlockEntity be = it.next();
            if (be.isRemoved() || !be.tickClientAnimation()) {
                it.remove();
            }
        }
    }

    @Override
    public DrawerAnimRenderState createRenderState() {
        return new DrawerAnimRenderState();
    }

    @Override
    public void extractRenderState(
            TopLoaderDrawerBlockEntity be,
            DrawerAnimRenderState state,
            float partialTick,
            Vec3 cameraPos,
            ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress
    ) {
        if (!be.isClientAnimating()) {
            state.active = false;
            state.renderState = null;
            return;
        }
        BlockEntityRenderState.extractBase(be, state, breakProgress);
        state.active = true;
        state.facing = be.getBlockState().getValue(TopLoaderDrawerBlock.FACING);
        state.renderState = be.getRenderState();
        float remaining = Math.max(0.0f, be.getClientAnimTicksRemaining() - Math.clamp(partialTick, 0.0f, 1.0f));
        float elapsed = Math.clamp(1.0f - (remaining / (float) TopLoaderDrawerBlockEntity.ANIM_DURATION_TICKS), 0.0f, 1.0f);
        float inv = 1.0f - elapsed;
        float eased = 1.0f - (inv * inv * inv); // cubic ease-out
        state.progress = be.isClientAnimRetracting() ? (1.0f - eased) : eased;
    }

    private static final int DRAWER_CACHE_SLOTS = 4;
    private static Material.@Nullable Baked cachedDrawerMat;
    private static Material.@Nullable Baked cachedFrontMat;
    private static final Direction[] cachedFacings = new Direction[DRAWER_CACHE_SLOTS];
    private static final TopLoaderRenderState[] cachedStates = new TopLoaderRenderState[DRAWER_CACHE_SLOTS];
    @SuppressWarnings("unchecked")
    private static final List<BlockStateModelPart>[] cachedDrawerParts = new List[DRAWER_CACHE_SLOTS];
    private static int drawerCacheCursor;

    @Override
    public void submit(
            DrawerAnimRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            CameraRenderState cameraState
    ) {
        if (!state.active || state.renderState == null) {
            return;
        }
        Material.Baked drawerMat = TopLoaderDrawerDynamicModel.getBakedDrawerMaterial();
        if (drawerMat == null) {
            return;
        }
        Material.Baked frontMat = TopLoaderDrawerDynamicModel.getBakedFrontModulesMaterial();
        List<BlockStateModelPart> parts = getOrBakeDrawerParts(drawerMat, frontMat, state.facing, state.renderState);

        // Slide smoothly along local +Z (facing.getOpposite()) <-> 0.
        float inwardOffset = (1.0f - state.progress) * SLIDE_DISTANCE;
        Direction backDir = state.facing.getOpposite();

        poseStack.pushPose();
        poseStack.translate(
                backDir.getStepX() * inwardOffset,
                0.0f,
                backDir.getStepZ() * inwardOffset
        );
        collector.submitBlockModel(
                poseStack,
                RenderTypes.cutoutMovingBlock(),
                parts,
                EMPTY_TINTS,
                state.lightCoords,
                OverlayTexture.NO_OVERLAY,
                0
        );
        poseStack.popPose();
    }

    private static List<BlockStateModelPart> getOrBakeDrawerParts(
            Material.Baked drawerMat,
            Material.@Nullable Baked frontMat,
            Direction facing,
            TopLoaderRenderState renderState
    ) {
        if (cachedDrawerMat != drawerMat || cachedFrontMat != frontMat) {
            for (int i = 0; i < DRAWER_CACHE_SLOTS; i++) {
                cachedFacings[i] = null;
                cachedStates[i] = null;
                cachedDrawerParts[i] = null;
            }
            drawerCacheCursor = 0;
            cachedDrawerMat = drawerMat;
            cachedFrontMat = frontMat;
        }
        for (int i = 0; i < DRAWER_CACHE_SLOTS; i++) {
            List<BlockStateModelPart> existing = cachedDrawerParts[i];
            if (existing != null && cachedFacings[i] == facing && renderState.equals(cachedStates[i])) {
                return existing;
            }
        }
        QuadCollection.Builder builder = new QuadCollection.Builder();
        TopLoaderDrawerDynamicModel.buildDrawerQuads(builder, drawerMat, frontMat, facing, renderState);
        List<BlockStateModelPart> baked = List.of(new SimpleModelWrapper(builder.build(), true, drawerMat));
        int slot = drawerCacheCursor;
        cachedFacings[slot] = facing;
        cachedStates[slot] = renderState;
        cachedDrawerParts[slot] = baked;
        drawerCacheCursor = (slot + 1) & (DRAWER_CACHE_SLOTS - 1);
        return baked;
    }

    public static final class DrawerAnimRenderState extends BlockEntityRenderState {
        public boolean active;
        public Direction facing = Direction.NORTH;
        public float progress;
        public @Nullable TopLoaderRenderState renderState;
    }
}
