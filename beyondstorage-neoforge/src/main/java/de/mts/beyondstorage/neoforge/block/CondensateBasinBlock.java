package de.mts.beyondstorage.neoforge.block;

import de.mts.beyondstorage.neoforge.blockentity.CondensateBasinBlockEntity;
import de.mts.beyondstorage.neoforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import org.jspecify.annotations.Nullable;

/**
 * Hollow {@code 4,000 mB} industrial condensate basin for the early-game drip array.
 */
public class CondensateBasinBlock extends Block implements EntityBlock {
    private static final VoxelShape SHAPE = Shapes.or(
            // 4 corner feet (2x1x2)
            Block.box(0.0, 0.0, 0.0, 2.0, 1.0, 2.0),
            Block.box(14.0, 0.0, 0.0, 16.0, 1.0, 2.0),
            Block.box(0.0, 0.0, 14.0, 2.0, 1.0, 16.0),
            Block.box(14.0, 0.0, 14.0, 16.0, 1.0, 16.0),
            // Floor [0,1,0] -> [16,2,16]
            Block.box(0.0, 1.0, 0.0, 16.0, 2.0, 16.0),
            // Outer 2px walls up to Y=12 leaving [2,2,2] -> [14,12,14] hollow
            Block.box(0.0, 2.0, 0.0, 16.0, 12.0, 2.0),
            Block.box(0.0, 2.0, 14.0, 16.0, 12.0, 16.0),
            Block.box(0.0, 2.0, 2.0, 2.0, 12.0, 14.0),
            Block.box(14.0, 2.0, 2.0, 16.0, 12.0, 14.0)
    );

    public CondensateBasinBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CondensateBasinBlockEntity(pos, state);
    }

    @Override
    public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level,
            BlockState state,
            BlockEntityType<T> type
    ) {
        if (level.isClientSide() || type != ModBlockEntities.CONDENSATE_BASIN.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> ((CondensateBasinBlockEntity) be).serverTick((ServerLevel) lvl);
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
        if (!(level.getBlockEntity(pos) instanceof CondensateBasinBlockEntity basin)) {
            return InteractionResult.PASS;
        }
        if (!stack.isEmpty()) {
            if (!level.isClientSide()) {
                if (FluidUtil.interactWithFluidHandler(player, hand, pos, basin.getFluidHandler())) {
                    return InteractionResult.SUCCESS;
                }
                if (basin.hasBoule()) {
                    basin.harvestBouleToPlayer(player);
                    return InteractionResult.SUCCESS;
                }
            } else if (basin.hasBoule()) {
                return InteractionResult.SUCCESS;
            }
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hit
    ) {
        if (level.getBlockEntity(pos) instanceof CondensateBasinBlockEntity basin && basin.hasBoule()) {
            if (!level.isClientSide()) {
                basin.harvestBouleToPlayer(player);
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }
}
