package de.mts.beyondstorage.neoforge.block;

import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import de.mts.beyondstorage.neoforge.registry.ModTags;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/**
 * 16U physical {@code server_rack} block with vertical stacking visuals, exact front-face
 * raycast module insert/extract, and live telemetry readout. Uses <strong>zero BlockEntity ticks</strong>
 * (no {@code getTicker} override).
 *
 * <p>On real block removal in Minecraft {@code 26.1.2}, {@code LevelChunk#setBlockState} invokes
 * {@code BlockEntity#preRemoveSideEffects} before removing the BlockEntity from the chunk, and
 * then {@link #affectNeighborsAfterRemoval} (when {@code level.getBlockEntity(pos)} is already
 * {@code null}). This block runs an idempotent topology removal fallback in
 * {@link #affectNeighborsAfterRemoval} and resets any coupled {@link CoolingTowerBlock} to
 * {@link CoolingTowerMode#OFF}.
 */
public class ServerRackBlock extends Block implements EntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<RackStackPart> STACK_PART = EnumProperty.create("stack_part", RackStackPart.class);

    public ServerRackBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(STACK_PART, RackStackPart.SINGLE));
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ServerRackBlockEntity(pos, state);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing = context.getHorizontalDirection().getOpposite();
        RackStackPart part = computeStackPart(context.getLevel(), context.getClickedPos(), facing);
        return defaultBlockState()
                .setValue(FACING, facing)
                .setValue(STACK_PART, part);
    }

    @Override
    protected BlockState updateShape(
            BlockState state,
            LevelReader level,
            ScheduledTickAccess scheduledTickAccess,
            BlockPos pos,
            Direction direction,
            BlockPos neighborPos,
            BlockState neighborState,
            RandomSource random
    ) {
        if (direction == Direction.UP || direction == Direction.DOWN) {
            return state.setValue(STACK_PART, computeStackPart(level, pos, state.getValue(FACING)));
        }
        return state;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level instanceof ServerLevel serverLevel) {
            if (serverLevel.getBlockEntity(pos) instanceof ServerRackBlockEntity rackBe) {
                rackBe.registerWithRuntime(serverLevel);
            }
            // Align any existing cooling_tower directly behind this rack to face the same direction.
            Direction facing = state.getValue(FACING);
            BlockPos backPos = pos.relative(facing.getOpposite());
            BlockState backState = serverLevel.getBlockState(backPos);
            if (backState.getBlock() instanceof CoolingTowerBlock && backState.getValue(CoolingTowerBlock.FACING) != facing) {
                serverLevel.setBlock(backPos, backState.setValue(CoolingTowerBlock.FACING, facing), Block.UPDATE_ALL);
            }
        }
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        // Idempotent fallback: in 26.1.2, LevelChunk#removeBlockEntity already ran before this hook.
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime != null) {
            NodePos gPos = NodePos.of(level.dimension(), pos);
            runtime.runExclusiveBarrier(topo -> topo.onRackRemoved(gPos, runtime.getWorldAccess()));
        }
        // Reset any coupled cooling_tower behind this removed rack back to OFF.
        BlockPos backPos = pos.relative(state.getValue(FACING).getOpposite());
        if (level.isLoaded(backPos)) {
            BlockState backState = level.getBlockState(backPos);
            if (backState.getBlock() instanceof CoolingTowerBlock
                    && backState.getValue(CoolingTowerBlock.COOLING_MODE) != CoolingTowerMode.OFF) {
                level.setBlock(backPos, backState.setValue(CoolingTowerBlock.COOLING_MODE, CoolingTowerMode.OFF), Block.UPDATE_CLIENTS);
            }
        }
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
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
        if (stack.isEmpty()) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        if (!stack.is(ModTags.Items.RACK_MODULES)) {
            return InteractionResult.PASS;
        }

        RackRaycastHelper.RaycastHit rh = RackRaycastHelper.compute(state.getValue(FACING), pos, hit);
        if (!rh.frontFace() || rh.isRail()) {
            if (!level.isClientSide()
                    && level instanceof ServerLevel serverLevel
                    && serverLevel.getBlockEntity(pos) instanceof ServerRackBlockEntity rackBe) {
                rackBe.sendTelemetryToPlayer(serverLevel, player);
            }
            return InteractionResult.SUCCESS;
        }

        if (!level.isClientSide()
                && level instanceof ServerLevel serverLevel
                && serverLevel.getBlockEntity(pos) instanceof ServerRackBlockEntity rackBe) {
            rackBe.tryInsertModule(serverLevel, player, stack, rh.targetU());
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hit
    ) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!(level instanceof ServerLevel serverLevel)
                || !(serverLevel.getBlockEntity(pos) instanceof ServerRackBlockEntity rackBe)) {
            return InteractionResult.PASS;
        }

        RackRaycastHelper.RaycastHit rh = RackRaycastHelper.compute(state.getValue(FACING), pos, hit);
        if (player.isShiftKeyDown() && rh.frontFace() && !rh.isRail() && rackBe.hasModuleAt(rh.targetU())) {
            rackBe.tryExtractModuleAt(serverLevel, player, rh.targetU());
            return InteractionResult.SUCCESS;
        }

        rackBe.sendTelemetryToPlayer(serverLevel, player);
        return InteractionResult.SUCCESS;
    }

    private RackStackPart computeStackPart(LevelReader level, BlockPos pos, Direction facing) {
        BlockState above = level.getBlockState(pos.above());
        BlockState below = level.getBlockState(pos.below());
        boolean sameAbove = above.is(this) && above.getValue(FACING) == facing;
        boolean sameBelow = below.is(this) && below.getValue(FACING) == facing;
        if (sameAbove && sameBelow) {
            return RackStackPart.MIDDLE;
        }
        if (sameAbove) {
            return RackStackPart.BOTTOM;
        }
        if (sameBelow) {
            return RackStackPart.TOP;
        }
        return RackStackPart.SINGLE;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, STACK_PART);
    }
}
