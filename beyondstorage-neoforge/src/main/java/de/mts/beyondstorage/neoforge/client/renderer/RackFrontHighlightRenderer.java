package de.mts.beyondstorage.neoforge.client.renderer;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.neoforge.block.RackFaceRaycast;
import de.mts.beyondstorage.neoforge.block.ServerRackBlock;
import de.mts.beyondstorage.neoforge.blockentity.RackRenderState;
import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.hardware.HardwareProfileValidator;
import de.mts.beyondstorage.neoforge.hardware.HardwareValidationResult;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.registry.ModTags;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ShapeRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.event.ExtractBlockOutlineRenderStateEvent;

import java.util.Optional;

/**
 * Diegetic 3D front-face target wireframe rendered via Minecraft {@code 26.1.2}'s
 * {@link ExtractBlockOutlineRenderStateEvent}.
 *
 * <ul>
 *     <li>Holding a {@code #beyondstorage:rack_modules} item: emerald box if placeable, crimson on collision.</li>
 *     <li>Empty main hand over an occupied front slot: cyan outline spanning the exact multi-U module.</li>
 * </ul>
 */
public final class RackFrontHighlightRenderer {
    private RackFrontHighlightRenderer() {
    }

    public static void onExtractBlockOutline(ExtractBlockOutlineRenderStateEvent event) {
        BlockState state = event.getBlockState();
        if (!(state.getBlock() instanceof ServerRackBlock)) {
            return;
        }
        Direction facing = state.getValue(ServerRackBlock.FACING);
        BlockPos pos = event.getBlockPos();
        RackFaceRaycast.FrontHit fh = RackFaceRaycast.resolve(facing, pos, event.getHitResult());
        if (!fh.isFront() || fh.onRail()) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        ClientLevel level = event.getLevel();
        if (!(level.getBlockEntity(pos) instanceof ServerRackBlockEntity rackBe)) {
            return;
        }

        RackRenderState renderState = rackBe.getEffectiveClientRenderState();
        ItemStack held = player.getMainHandItem();

        final VoxelShape targetShape;
        final int argbColor;

        if (held.is(ModTags.Items.RACK_MODULES)) {
            HardwareLookup lookup = HardwareLookup.fromRegistry(level.registryAccess());
            int heightU = resolveClientModuleHeight(held, lookup);
            boolean validHw = heightU > 0;
            int drawHeight = validHw ? heightU : 1;
            int placeBaseU = validHw
                    ? RackFaceRaycast.resolvePlacementBaseU(renderState.occupiedMask(), fh.targetU(), drawHeight)
                    : -1;
            int displayBaseU = (placeBaseU >= 0)
                    ? placeBaseU
                    : Math.clamp(fh.targetU(), 0, CoreConstants.RACK_UNITS - drawHeight);

            targetShape = RackFaceRaycast.rotateLocalBoxToWorldShape(
                    facing,
                    1.0, displayBaseU, 0.5,
                    15.0, displayBaseU + drawHeight, 1.5
            );
            argbColor = (placeBaseU >= 0) ? UiTokens.STATUS_EMERALD : UiTokens.STATUS_CRIMSON;
        } else if (held.isEmpty()) {
            RackRenderState.SlotVisual hovered = renderState.findSlotAtU(fh.targetU());
            if (hovered == null) {
                return;
            }
            targetShape = RackFaceRaycast.rotateLocalBoxToWorldShape(
                    facing,
                    1.0, hovered.baseU(), 0.5,
                    15.0, hovered.baseU() + hovered.heightU(), 1.5
            );
            argbColor = UiTokens.ACCENT_CYAN;
        } else {
            return;
        }

        // Capture strictly immutable extracted geometry + color (never level/BlockEntity).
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
                    pos.getX() - cam.x,
                    pos.getY() - cam.y,
                    pos.getZ() - cam.z,
                    argbColor,
                    lineWidth
            );
            return false;
        });
    }

    private static int resolveClientModuleHeight(ItemStack stack, HardwareLookup lookup) {
        Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        Optional<HardwareDefinition> defOpt = lookup.findByItem(itemId);
        if (defOpt.isPresent()) {
            return Math.max(1, Math.min(CoreConstants.RACK_UNITS, defOpt.get().stats().heightU()));
        }
        ServerHardwareComponent hw = stack.get(ModDataComponents.SERVER_HARDWARE.get());
        if (hw == null) {
            return -1;
        }
        HardwareValidationResult res = HardwareProfileValidator.validate(hw, lookup, ScalingSnapshot.DEFAULT);
        return res.valid() ? res.profile().orElseThrow().heightU() : -1;
    }
}
