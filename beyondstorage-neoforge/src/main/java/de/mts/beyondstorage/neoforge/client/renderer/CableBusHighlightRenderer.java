package de.mts.beyondstorage.neoforge.client.renderer;

import de.mts.beyondstorage.neoforge.block.CablePartRaycast;
import de.mts.beyondstorage.neoforge.block.NetworkCableBlock;
import de.mts.beyondstorage.neoforge.blockentity.CableRenderState;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShapeRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.event.ExtractBlockOutlineRenderStateEvent;

/**
 * Diegetic cyan sub-part selection outline for {@code machine_gate} buses attached to a
 * {@link NetworkCableBlock}, suppressing the vanilla composite outline when hovering a bus.
 */
public final class CableBusHighlightRenderer {
    private static final Direction[] DIRS = Direction.values();

    private CableBusHighlightRenderer() {
    }

    public static void onExtractBlockOutline(ExtractBlockOutlineRenderStateEvent event) {
        BlockState state = event.getBlockState();
        if (!(state.getBlock() instanceof NetworkCableBlock)) {
            return;
        }
        BlockPos pos = event.getBlockPos();
        CableRenderState rs = event.getLevel().getModelData(pos).get(CableRenderState.PROPERTY);
        if (rs == null || rs.attachedMask() == 0) {
            return;
        }

        int armMask = 0;
        for (Direction dir : DIRS) {
            if (state.getValue(NetworkCableBlock.propertyFor(dir))) {
                armMask |= CablePartRaycast.bit(dir);
            }
        }

        BlockHitResult hitResult = event.getHitResult();
        Vec3 localHit = hitResult.getLocation().subtract(pos.getX(), pos.getY(), pos.getZ());
        CablePartRaycast.CableHit hit = CablePartRaycast.resolveHit(
                localHit, hitResult.getDirection(), armMask, rs.attachedMask()
        );
        if (hit.kind() != CablePartRaycast.PartKind.MACHINE_GATE || hit.side() == null) {
            return;
        }

        final VoxelShape targetShape = CablePartRaycast.getBusShape(hit.side());
        final BlockPos immutablePos = pos.immutable();
        final int argbColor = UiTokens.ACCENT_CYAN;

        // Capture strictly immutable extracted geometry + position + color (never level/BlockEntity).
        event.addCustomRenderer((outlineState, buffer, poseStack, translucentPass, levelRenderState) -> {
            if (translucentPass) {
                return false;
            }
            Vec3 cam = levelRenderState.cameraRenderState.pos;
            float lineWidth = Minecraft.getInstance().gameRenderer.getGameRenderState().windowRenderState.appropriateLineWidth;
            ShapeRenderer.renderShape(
                    poseStack,
                    buffer.getBuffer(RenderTypes.lines()),
                    targetShape,
                    immutablePos.getX() - cam.x,
                    immutablePos.getY() - cam.y,
                    immutablePos.getZ() - cam.z,
                    argbColor,
                    lineWidth
            );
            return true;
        });
    }
}
