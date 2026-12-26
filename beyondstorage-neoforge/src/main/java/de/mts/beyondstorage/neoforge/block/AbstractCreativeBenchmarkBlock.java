package de.mts.beyondstorage.neoforge.block;

import de.mts.beyondstorage.neoforge.blockentity.AbstractCreativeBenchmarkBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/**
 * Shared base block for Creative throughput benchmark blocks ({@code creative_item_pool} and
 * {@code creative_item_drain}).
 */
public abstract class AbstractCreativeBenchmarkBlock extends Block implements EntityBlock {
    protected AbstractCreativeBenchmarkBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (level.isClientSide() || oldState.is(this)) {
            return;
        }
        if (level instanceof ServerLevel serverLevel
                && serverLevel.getBlockEntity(pos) instanceof AbstractCreativeBenchmarkBlockEntity be) {
            be.syncToTopology(serverLevel);
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer
                && serverLevel.getBlockEntity(pos) instanceof AbstractCreativeBenchmarkBlockEntity be) {
            be.syncToTopology(serverLevel);
            serverPlayer.openMenu(be, buf -> buf.writeBlockPos(pos));
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    @Override
    protected InteractionResult useItemOn(
            ItemStack stack,
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hit
    ) {
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        return useWithoutItem(state, level, pos, player, hit);
    }

    protected <T extends BlockEntity> @Nullable BlockEntityTicker<T> createBenchmarkTicker(
            Level level,
            BlockEntityType<T> type,
            BlockEntityType<? extends AbstractCreativeBenchmarkBlockEntity> expectedType
    ) {
        if (level.isClientSide() || type != expectedType) {
            return null;
        }
        return (lvl, pos, st, be) -> {
            if (lvl instanceof ServerLevel serverLevel && be instanceof AbstractCreativeBenchmarkBlockEntity benchBe) {
                benchBe.serverTick(serverLevel);
            }
        };
    }
}
