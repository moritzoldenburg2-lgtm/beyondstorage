package de.mts.beyondstorage.neoforge.block;

import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModTags;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 6-way connecting {@code network_cable} with precomputed VoxelShape lookup table (core 6..10
 * plus 4x4x6 arms). Refuses to link to the rear face of a {@link ServerRackBlock} when a
 * {@link CoolingTowerBlock} is coupled there.
 */
public class NetworkCableBlock extends Block {
    public static final BooleanProperty NORTH = BlockStateProperties.NORTH;
    public static final BooleanProperty SOUTH = BlockStateProperties.SOUTH;
    public static final BooleanProperty EAST = BlockStateProperties.EAST;
    public static final BooleanProperty WEST = BlockStateProperties.WEST;
    public static final BooleanProperty UP = BlockStateProperties.UP;
    public static final BooleanProperty DOWN = BlockStateProperties.DOWN;

    private static final VoxelShape CORE_SHAPE = Block.box(6, 6, 6, 10, 10, 10);
    private static final VoxelShape ARM_NORTH = Block.box(6, 6, 0, 10, 10, 6);
    private static final VoxelShape ARM_SOUTH = Block.box(6, 6, 10, 10, 10, 16);
    private static final VoxelShape ARM_WEST = Block.box(0, 6, 6, 6, 10, 10);
    private static final VoxelShape ARM_EAST = Block.box(10, 6, 6, 16, 10, 10);
    private static final VoxelShape ARM_DOWN = Block.box(6, 0, 6, 10, 6, 10);
    private static final VoxelShape ARM_UP = Block.box(6, 10, 6, 10, 16, 10);

    private static final VoxelShape[] SHAPE_CACHE = buildShapeCache();

    public NetworkCableBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(this.stateDefinition.any()
                .setValue(NORTH, false)
                .setValue(SOUTH, false)
                .setValue(EAST, false)
                .setValue(WEST, false)
                .setValue(UP, false)
                .setValue(DOWN, false));
    }

    private static VoxelShape[] buildShapeCache() {
        VoxelShape[] cache = new VoxelShape[64];
        for (int mask = 0; mask < 64; mask++) {
            VoxelShape shape = CORE_SHAPE;
            if ((mask & (1 << 0)) != 0) shape = Shapes.or(shape, ARM_DOWN);
            if ((mask & (1 << 1)) != 0) shape = Shapes.or(shape, ARM_UP);
            if ((mask & (1 << 2)) != 0) shape = Shapes.or(shape, ARM_NORTH);
            if ((mask & (1 << 3)) != 0) shape = Shapes.or(shape, ARM_SOUTH);
            if ((mask & (1 << 4)) != 0) shape = Shapes.or(shape, ARM_WEST);
            if ((mask & (1 << 5)) != 0) shape = Shapes.or(shape, ARM_EAST);
            cache[mask] = shape;
        }
        return cache;
    }

    public static BooleanProperty propertyFor(Direction dir) {
        return switch (dir) {
            case NORTH -> NORTH;
            case SOUTH -> SOUTH;
            case EAST -> EAST;
            case WEST -> WEST;
            case UP -> UP;
            case DOWN -> DOWN;
        };
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int mask = 0;
        if (state.getValue(DOWN)) mask |= (1 << 0);
        if (state.getValue(UP)) mask |= (1 << 1);
        if (state.getValue(NORTH)) mask |= (1 << 2);
        if (state.getValue(SOUTH)) mask |= (1 << 3);
        if (state.getValue(WEST)) mask |= (1 << 4);
        if (state.getValue(EAST)) mask |= (1 << 5);
        return SHAPE_CACHE[mask];
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        return defaultBlockState()
                .setValue(NORTH, canConnectTo(level, pos, Direction.NORTH))
                .setValue(SOUTH, canConnectTo(level, pos, Direction.SOUTH))
                .setValue(EAST, canConnectTo(level, pos, Direction.EAST))
                .setValue(WEST, canConnectTo(level, pos, Direction.WEST))
                .setValue(UP, canConnectTo(level, pos, Direction.UP))
                .setValue(DOWN, canConnectTo(level, pos, Direction.DOWN));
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
        return state.setValue(propertyFor(direction), canConnectTo(level, pos, direction));
    }

    public boolean canConnectTo(LevelReader level, BlockPos cablePos, Direction dir) {
        BlockPos neighborPos = cablePos.relative(dir);
        BlockState neighborState = level.getBlockState(neighborPos);
        if (!neighborState.is(ModTags.Blocks.NETWORK_NODES)) {
            return false;
        }
        if (neighborState.getBlock() instanceof ServerRackBlock) {
            Direction rackFacing = neighborState.getValue(ServerRackBlock.FACING);
            Direction rackBackDir = rackFacing.getOpposite();
            // dir.getOpposite() points from rack -> cable.
            if (dir.getOpposite() == rackBackDir) {
                BlockPos towerCheck = neighborPos.relative(rackBackDir);
                if (level.getBlockState(towerCheck).is(ModBlocks.COOLING_TOWER.get())) {
                    return false;
                }
            }
        }
        if (neighborState.getBlock() instanceof MachineGateBlock) {
            Direction gateFacing = neighborState.getValue(MachineGateBlock.FACING);
            // dir.getOpposite() points from gate -> cable.
            if (dir.getOpposite() == gateFacing) {
                return false;
            }
        }
        return true;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (level.isClientSide() || oldState.is(this)) {
            return;
        }
        if (level instanceof ServerLevel serverLevel) {
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime != null) {
                NodePos gPos = NodePos.of(serverLevel.dimension(), pos);
                runtime.runExclusiveBarrier(topo ->
                        topo.onNodePlaced(gPos, false, null, runtime.getWorldAccess()));
            }
        }
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime != null) {
            NodePos gPos = NodePos.of(level.dimension(), pos);
            runtime.runExclusiveBarrier(topo ->
                    topo.onNodeRemoved(gPos, runtime.getWorldAccess()));
        }
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, SOUTH, EAST, WEST, UP, DOWN);
    }
}
