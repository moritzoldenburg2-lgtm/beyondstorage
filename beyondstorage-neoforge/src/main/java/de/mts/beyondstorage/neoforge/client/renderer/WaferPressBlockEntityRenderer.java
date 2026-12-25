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

        QuadCollection.Builder solid = new QuadCollection.Builder();
        // Plunger head [5, 10 - d, 4] -> [11, 13 - d, 10] + guide shaft [7, 10 - d, 6] -> [9, 13, 8]
        float py0 = 10.0f - state.descentPx;
        float py1 = 13.0f - state.descentPx;
        addRotatedBox(solid, whiteMat, state.facing, 5.0f, py0, 4.0f, 11.0f, py1, 10.0f, 0xFF556175);
        addRotatedBox(solid, whiteMat, state.facing, 7.0f, py1, 6.0f, 9.0f, 13.0f, 8.0f, 0xFF3B4454);
        // Active die plate stripe underneath plunger
        addRotatedBox(solid, whiteMat, state.facing, 5.5f, py0 - 0.15f, 4.5f, 10.5f, py0, 9.5f,
                state.working ? 0xFF22D3EE : 0xFF1A1E26);

        if (state.hasWorkpiece) {
            addRotatedBox(solid, whiteMat, state.facing, 5.5f, 5.05f, 4.5f, 10.5f, 5.45f, 9.5f, 0xFFCBD5E1);
        }

        BlockStateModelPart solidPart = new SimpleModelWrapper(solid.build(), true, whiteMat);
        collector.submitBlockModel(
                poseStack,
                RenderTypes.cutoutMovingBlock(),
                List.of(solidPart),
                EMPTY_TINTS,
                state.lightCoords,
                OverlayTexture.NO_OVERLAY,
                0
        );

        if (state.fluidRatio > 0.0f) {
            QuadCollection.Builder fluid = new QuadCollection.Builder();
            float fy1 = 5.0f + 7.0f * state.fluidRatio;
            addRotatedBox(fluid, whiteMat, state.facing, 15.05f, 5.0f, 5.0f, 15.95f, fy1, 11.0f, state.fluidArgb);
            BlockStateModelPart fluidPart = new SimpleModelWrapper(fluid.build(), true, whiteMat);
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
    }

    private static void addRotatedBox(
            QuadCollection.Builder builder,
            Material.Baked mat,
            Direction facing,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            int argb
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
                float rx = (switch (facing) {
                    case SOUTH -> -dx;
                    case EAST -> -dz;
                    case WEST -> dz;
                    default -> dx;
                }) + 8.0f;
                float rz = (switch (facing) {
                    case SOUTH -> -dz;
                    case EAST -> dx;
                    case WEST -> -dx;
                    default -> dz;
                }) + 8.0f;
                wx0 = Math.min(wx0, rx);
                wz0 = Math.min(wz0, rz);
                wx1 = Math.max(wx1, rx);
                wz1 = Math.max(wz1, rz);
            }
        }
        CondensateBasinBlockEntityRenderer.appendBox(builder, mat, wx0, y0, wz0, wx1, y1, wz1, argb);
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
