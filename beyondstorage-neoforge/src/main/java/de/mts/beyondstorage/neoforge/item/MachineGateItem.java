package de.mts.beyondstorage.neoforge.item;

import de.mts.beyondstorage.neoforge.block.CablePartRaycast;
import de.mts.beyondstorage.neoforge.block.NetworkCableBlock;
import de.mts.beyondstorage.neoforge.blockentity.NetworkCableBlockEntity;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.component.GateConfigComponent;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Cable-bus {@code machine_gate} item. Standalone block placement is disabled; gates attach
 * directly onto any of the 6 sides of an existing {@link NetworkCableBlock} (including AE2-style
 * auto-snap when clicking a target machine face adjacent to a cable).
 */
public class MachineGateItem extends BlockItem {
    public MachineGateItem(Block block, Item.Properties properties) {
        super(block, properties);
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        return InteractionResult.FAIL;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos clickedPos = context.getClickedPos();
        Direction clickedFace = context.getClickedFace();
        Player player = context.getPlayer();
        ItemStack stack = context.getItemInHand();
        BlockState clickedState = level.getBlockState(clickedPos);

        // Case 1: Clicked directly on a network_cable block.
        if (clickedState.getBlock() instanceof NetworkCableBlock) {
            if (!(level.getBlockEntity(clickedPos) instanceof NetworkCableBlockEntity cableBe)) {
                return InteractionResult.FAIL;
            }
            int armMask = NetworkCableBlock.getArmMask(clickedState);
            int busMask = cableBe.getAttachedMask();
            int adjacentTargetMask = computeAdjacentTargetMask(level, clickedPos);
            Vec3 localHit = context.getClickLocation().subtract(
                    clickedPos.getX(), clickedPos.getY(), clickedPos.getZ()
            );
            Direction attachSide = CablePartRaycast.resolveAttachmentPlacementSide(
                    localHit, clickedFace, armMask, busMask, adjacentTargetMask
            );
            if (attachSide == null || cableBe.hasAttachment(attachSide)) {
                sendActionBar(player, "beyondstorage.ui.gate.msg_side_occupied", UiTokens.STATUS_AMBER);
                return InteractionResult.FAIL;
            }
            return tryAttachToCable(level, clickedPos, cableBe, attachSide, stack, player);
        }

        // Case 2: Clicked a non-cable block face -> auto-snap onto an adjacent cable if present.
        BlockPos cablePos = clickedPos.relative(clickedFace);
        if (level.getBlockState(cablePos).getBlock() instanceof NetworkCableBlock
                && level.getBlockEntity(cablePos) instanceof NetworkCableBlockEntity cableBe) {
            Direction attachSide = clickedFace.getOpposite();
            if (cableBe.hasAttachment(attachSide)) {
                sendActionBar(player, "beyondstorage.ui.gate.msg_side_occupied", UiTokens.STATUS_AMBER);
                return InteractionResult.FAIL;
            }
            return tryAttachToCable(level, cablePos, cableBe, attachSide, stack, player);
        }

        sendActionBar(player, "beyondstorage.ui.gate.msg_attach_to_cable", UiTokens.STATUS_AMBER);
        return InteractionResult.FAIL;
    }

    private static InteractionResult tryAttachToCable(
            Level level,
            BlockPos cablePos,
            NetworkCableBlockEntity cableBe,
            Direction attachSide,
            ItemStack stack,
            Player player
    ) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!(level instanceof ServerLevel serverLevel)) {
            return InteractionResult.FAIL;
        }
        GateConfigComponent config = stack.get(ModDataComponents.GATE_CONFIG.get());
        if (!cableBe.attachGate(attachSide, config, serverLevel)) {
            sendActionBar(player, "beyondstorage.ui.gate.msg_side_occupied", UiTokens.STATUS_AMBER);
            return InteractionResult.FAIL;
        }
        NetworkCableBlock.refreshConnections(serverLevel, cablePos);
        if (player != null && !player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        serverLevel.playSound(null, cablePos, SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 0.7f, 1.15f);
        return InteractionResult.SUCCESS;
    }

    private static int computeAdjacentTargetMask(Level level, BlockPos cablePos) {
        int mask = 0;
        for (Direction dir : Direction.values()) {
            BlockState neighbor = level.getBlockState(cablePos.relative(dir));
            if (!neighbor.isAir() && !(neighbor.getBlock() instanceof NetworkCableBlock)) {
                mask |= CablePartRaycast.bit(dir);
            }
        }
        return mask;
    }

    private static void sendActionBar(Player player, String translationKey, int color) {
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.sendOverlayMessage(Component.translatable(translationKey).withColor(color));
        }
    }
}
