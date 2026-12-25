package de.mts.beyondstorage.neoforge.block;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * External 0U {@code cooling_tower} block coupled 1:1 to the back face of a {@link ServerRackBlock}.
 * Mirrors core cooling state ({@code OFF}, {@code AIR}, {@code FLUID}) via {@link #COOLING_MODE}
 * and blocks network cable connections to the rack's rear face.
 */
public class CoolingTowerBlock extends Block {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<RackStackPart> STACK_PART = EnumProperty.create("stack_part", RackStackPart.class);
    public static final EnumProperty<CoolingTowerMode> COOLING_MODE = EnumProperty.create("cooling_mode", CoolingTowerMode.class);

    public CoolingTowerBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(STACK_PART, RackStackPart.SINGLE)
                .setValue(COOLING_MODE, CoolingTowerMode.OFF));
    }

    public int getAirCoolingHu() {
        return CoreConstants.COOLING_TOWER_AIR_HU;
    }

    public int getFluidCoolingHu() {
        return CoreConstants.COOLING_TOWER_COOLANT_HU;
    }

    public int getCoolantBatchMb() {
        return CoreConstants.COOLING_TOWER_COOLANT_BATCH_MB;
    }

    public int getFePerTick() {
        return CoreConstants.COOLING_TOWER_FE_PER_TICK;
    }

    public boolean isActiveTower() {
        return false;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Direction facing = context.getHorizontalDirection();

        // Auto-snap facing to match any adjacent server_rack whose rear face points to this tower.
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos neighborPos = pos.relative(dir);
            BlockState neighbor = level.getBlockState(neighborPos);
            if (neighbor.getBlock() instanceof ServerRackBlock) {
                Direction rackFacing = neighbor.getValue(ServerRackBlock.FACING);
                if (neighborPos.relative(rackFacing.getOpposite()).equals(pos)) {
                    facing = rackFacing;
                    break;
                }
            }
        }

        RackStackPart part = computeStackPart(level, pos, facing);
        return defaultBlockState()
                .setValue(FACING, facing)
                .setValue(STACK_PART, part)
                .setValue(COOLING_MODE, CoolingTowerMode.OFF);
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
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (level.isClientSide() || oldState.is(this)) {
            return;
        }
        if (level instanceof ServerLevel serverLevel) {
            BlockPos rackPos = findCoupledRackPos(serverLevel, pos, state.getValue(FACING));
            if (rackPos != null) {
                BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
                if (runtime != null) {
                    NodePos gRackPos = NodePos.of(serverLevel.dimension(), rackPos);
                    runtime.runExclusiveBarrier(topo ->
                            topo.onCoolingTowerChanged(
                                    gRackPos, true,
                                    getAirCoolingHu(), getFluidCoolingHu(),
                                    getCoolantBatchMb(), getFePerTick(),
                                    runtime.getWorldAccess()
                            ));
                }
                serverLevel.updateNeighborsAt(rackPos, serverLevel.getBlockState(rackPos).getBlock());
            }
        }
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        BlockPos rackPos = findCoupledRackPos(level, pos, state.getValue(FACING));
        if (rackPos != null) {
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime != null) {
                NodePos gRackPos = NodePos.of(level.dimension(), rackPos);
                runtime.runExclusiveBarrier(topo ->
                        topo.onCoolingTowerChanged(
                                gRackPos, false,
                                getAirCoolingHu(), getFluidCoolingHu(),
                                getCoolantBatchMb(), getFePerTick(),
                                runtime.getWorldAccess()
                        ));
            }
            level.updateNeighborsAt(rackPos, level.getBlockState(rackPos).getBlock());
        }
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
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

    private static BlockPos findCoupledRackPos(Level level, BlockPos towerPos, Direction towerFacing) {
        BlockPos candidate = towerPos.relative(towerFacing);
        BlockState candidateState = level.getBlockState(candidate);
        if (candidateState.getBlock() instanceof ServerRackBlock) {
            Direction rackFacing = candidateState.getValue(ServerRackBlock.FACING);
            if (rackFacing == towerFacing || candidate.relative(rackFacing.getOpposite()).equals(towerPos)) {
                return candidate;
            }
        }
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos neighborPos = towerPos.relative(dir);
            BlockState neighborState = level.getBlockState(neighborPos);
            if (neighborState.getBlock() instanceof ServerRackBlock) {
                Direction rackFacing = neighborState.getValue(ServerRackBlock.FACING);
                if (neighborPos.relative(rackFacing.getOpposite()).equals(towerPos)) {
                    return neighborPos;
                }
            }
        }
        return null;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, STACK_PART, COOLING_MODE);
    }
}
