package de.mts.beyondstorage.neoforge.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import de.mts.beyondstorage.neoforge.block.WaferPressBlock;
import de.mts.beyondstorage.neoforge.blockentity.WaferPressBlockEntity;
import de.mts.beyondstorage.neoforge.process.DripArrayLogic;
import de.mts.beyondstorage.neoforge.process.WaferPressLogic;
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
 * Renders the animated 4-stage lithography plunger, bed workpiece, and right-side fluid
 * sight window for {@code beyondstorage:wafer_press}.
 */
public final class WaferPressBlockEntityRenderer
        implements BlockEntityRenderer<WaferPressBlockEntity, WaferPressBlockEntityRenderer.PressAnimRenderState> {
    private static final int[] EMPTY_TINTS = new int[0];

    private static final float PX = 1.0f / 16.0f;
    private static final int FLUID_CACHE_SLOTS = 4;

    private static Material.@Nullable Baked cachedWhiteMat;
    private static @Nullable List<BlockStateModelPart> cachedPlungerIdle;
    private static @Nullable List<BlockStateModelPart> cachedPlungerWorking;
    private static @Nullable List<BlockStateModelPart> cachedUnitShaft;
    private static @Nullable List<BlockStateModelPart> cachedWorkpiece;

    private static final int[] cachedFluidColors = new int[FLUID_CACHE_SLOTS];
    @SuppressWarnings("unchecked")
    private static final List<BlockStateModelPart>[] cachedFluidParts = new List[FLUID_CACHE_SLOTS];
    private static int fluidCacheCursor;

    public WaferPressBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public PressAnimRenderState createRenderState() {
        return new PressAnimRenderState();
    }

    @Override
    public void extractRenderState(
            WaferPressBlockEntity be,
            PressAnimRenderState state,
            float partialTick,
            Vec3 cameraPos,
            ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress
    ) {
        BlockEntityRenderState.extractBase(be, state, breakProgress);
        state.facing = be.getBlockState().getValue(WaferPressBlock.FACING);
        state.working = be.isClientWorking() || be.getBlockState().getValue(WaferPressBlock.WORKING);
        int maxP = be.getMaxProgress();
        float norm = (maxP > 0) ? Math.clamp((be.getProgress() + (state.working ? partialTick : 0.0f)) / maxP, 0.0f, 1.0f) : 0.0f;
        state.descentPx = state.working ? 4.4f * WaferPressLogic.computePlungerDescentProgress(norm) : 0.0f;
        state.hasWorkpiece = be.hasWorkpiece();
        int amt = be.getFluidAmount();
        state.fluidRatio = Math.clamp((float) amt / WaferPressLogic.FLUID_CAPACITY_MB, 0.0f, 1.0f);
        int baseColor = DripArrayLogic.fluidColorArgb(be.getFluidId());
        state.fluidArgb = (0xCC << 24) | (baseColor & 0x00FFFFFF);
    }

    @Override
    public void submit(
            PressAnimRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            CameraRenderState cameraState
    ) {
        Material.Baked whiteMat = CondensateBasinBlockEntityRenderer.getWhiteBakedMaterial();
        if (whiteMat == null) {
            return;
        }
        ensureStaticPartsBaked(whiteMat);

        poseStack.pushPose();
        if (state.facing != Direction.NORTH) {
            poseStack.translate(0.5f, 0.5f, 0.5f);
            poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(
                    ActiveCoolingTowerBlockEntityRenderer.facingYawDeg(state.facing)
            ));
            poseStack.translate(-0.5f, -0.5f, -0.5f);
        }

        // Plunger head + die stripe translated downward by descentPx.
        poseStack.pushPose();
        if (state.descentPx != 0.0f) {
            poseStack.translate(0.0f, -state.descentPx * PX, 0.0f);
        }
        collector.submitBlockModel(
                poseStack,
                RenderTypes.cutoutMovingBlock(),
                state.working ? cachedPlungerWorking : cachedPlungerIdle,
                EMPTY_TINTS,
                state.lightCoords,
                OverlayTexture.NO_OVERLAY,
                0
        );
        poseStack.popPose();

        // Guide shaft [7, 13 - descentPx, 6] -> [9, 13, 8] scaled from 1 px unit shaft [-1..0].
        if (state.descentPx > 0.001f) {
            poseStack.pushPose();
            poseStack.translate(0.0f, 13.0f * PX, 0.0f);
            poseStack.scale(1.0f, state.descentPx, 1.0f);
            collector.submitBlockModel(
                    poseStack,
                    RenderTypes.cutoutMovingBlock(),
                    cachedUnitShaft,
                    EMPTY_TINTS,
                    state.lightCoords,
                    OverlayTexture.NO_OVERLAY,
                    0
            );
            poseStack.popPose();
        }

        if (state.hasWorkpiece) {
            collector.submitBlockModel(
                    poseStack,
                    RenderTypes.cutoutMovingBlock(),
                    cachedWorkpiece,
                    EMPTY_TINTS,
                    state.lightCoords,
                    OverlayTexture.NO_OVERLAY,
                    0
            );
        }

        if (state.fluidRatio > 0.0f) {
            List<BlockStateModelPart> fluidParts = getOrBakeFluidSight(whiteMat, state.fluidArgb);
            poseStack.pushPose();
            poseStack.translate(0.0f, 5.0f * PX, 0.0f);
            poseStack.scale(1.0f, state.fluidRatio, 1.0f);
            collector.submitBlockModel(
                    poseStack,
                    RenderTypes.translucentMovingBlock(),
                    fluidParts,
                    EMPTY_TINTS,
                    state.lightCoords,
                    OverlayTexture.NO_OVERLAY,
                    0
            );
            poseStack.popPose();
        }

        poseStack.popPose();
    }

    private static void ensureStaticPartsBaked(Material.Baked whiteMat) {
        if (cachedWhiteMat == whiteMat
                && cachedPlungerIdle != null
                && cachedPlungerWorking != null
                && cachedUnitShaft != null
                && cachedWorkpiece != null) {
            return;
        }
        cachedPlungerIdle = List.of(bakePlunger(whiteMat, 0xFF1A1E26));
        cachedPlungerWorking = List.of(bakePlunger(whiteMat, 0xFF22D3EE));

        QuadCollection.Builder shaft = new QuadCollection.Builder();
        CondensateBasinBlockEntityRenderer.appendBox(shaft, whiteMat, 7.0f, -1.0f, 6.0f, 9.0f, 0.0f, 8.0f, 0xFF3B4454);
        cachedUnitShaft = List.of(new SimpleModelWrapper(shaft.build(), true, whiteMat));

        QuadCollection.Builder wp = new QuadCollection.Builder();
        CondensateBasinBlockEntityRenderer.appendBox(wp, whiteMat, 5.5f, 5.05f, 4.5f, 10.5f, 5.45f, 9.5f, 0xFFCBD5E1);
        cachedWorkpiece = List.of(new SimpleModelWrapper(wp.build(), true, whiteMat));

        for (int i = 0; i < FLUID_CACHE_SLOTS; i++) {
            cachedFluidColors[i] = 0;
            cachedFluidParts[i] = null;
        }
        fluidCacheCursor = 0;
        cachedWhiteMat = whiteMat;
    }

    private static BlockStateModelPart bakePlunger(Material.Baked whiteMat, int stripeArgb) {
        QuadCollection.Builder b = new QuadCollection.Builder();
        CondensateBasinBlockEntityRenderer.appendBox(b, whiteMat, 5.0f, 10.0f, 4.0f, 11.0f, 13.0f, 10.0f, 0xFF556175);
        CondensateBasinBlockEntityRenderer.appendBox(b, whiteMat, 5.5f, 9.85f, 4.5f, 10.5f, 10.0f, 9.5f, stripeArgb);
        return new SimpleModelWrapper(b.build(), true, whiteMat);
    }

    private static List<BlockStateModelPart> getOrBakeFluidSight(Material.Baked whiteMat, int fluidArgb) {
        for (int i = 0; i < FLUID_CACHE_SLOTS; i++) {
            List<BlockStateModelPart> existing = cachedFluidParts[i];
            if (existing != null && cachedFluidColors[i] == fluidArgb) {
                return existing;
            }
        }
        QuadCollection.Builder fluid = new QuadCollection.Builder();
        CondensateBasinBlockEntityRenderer.appendBox(fluid, whiteMat, 15.05f, 0.0f, 5.0f, 15.95f, 7.0f, 11.0f, fluidArgb);
        List<BlockStateModelPart> baked = List.of(new SimpleModelWrapper(fluid.build(), true, whiteMat));
        int slot = fluidCacheCursor;
        cachedFluidColors[slot] = fluidArgb;
        cachedFluidParts[slot] = baked;
        fluidCacheCursor = (slot + 1) & (FLUID_CACHE_SLOTS - 1);
        return baked;
    }

    public static final class PressAnimRenderState extends BlockEntityRenderState {
        public Direction facing = Direction.NORTH;
        public boolean working;
        public float descentPx;
        public boolean hasWorkpiece;
        public float fluidRatio;
        public int fluidArgb = 0xCCCBD5E1;
    }
}
