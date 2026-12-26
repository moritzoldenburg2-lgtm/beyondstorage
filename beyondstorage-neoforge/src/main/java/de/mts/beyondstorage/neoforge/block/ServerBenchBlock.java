package de.mts.beyondstorage.neoforge.block;

import com.mojang.serialization.MapCodec;
import de.mts.beyondstorage.neoforge.blockentity.ServerBenchBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * Tickless ESD hardware configurator workbench ({@code beyondstorage:server_bench}).
 * Backed by {@link ServerBenchBlockEntity} (99 persistent slots, zero tickers); stored items
 * are dropped in {@link ServerBenchBlockEntity#preRemoveSideEffects}.
 */
public class ServerBenchBlock extends Block implements EntityBlock {
    public static final MapCodec<ServerBenchBlock> CODEC = simpleCodec(ServerBenchBlock::new);
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    private static final Map<Direction, VoxelShape> SHAPES = buildShapes();

    public ServerBenchBlock(Properties properties) {
        super(properties);
        registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ServerBenchBlockEntity(pos, state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.getOrDefault(state.getValue(FACING), SHAPES.get(Direction.NORTH));
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (level.isClientSide() || oldState.is(this)) {
            return;
        }
        if (level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager runtime =
                    de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager.getActive();
            if (runtime != null) {
                de.mts.beyondstorage.neoforge.runtime.NodePos gPos =
                        de.mts.beyondstorage.neoforge.runtime.NodePos.of(serverLevel.dimension(), pos);
                runtime.runExclusiveBarrier(topo -> {
                    topo.upsertServerBench(gPos);
                    topo.onNodePlaced(gPos, false, null, runtime.getWorldAccess());
                });
            }
        }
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
        if (player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof ServerBenchBlockEntity benchBe) {
            serverPlayer.openMenu(benchBe);
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    private static Map<Direction, VoxelShape> buildShapes() {
        Map<Direction, VoxelShape> map = new EnumMap<>(Direction.class);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            VoxelShape table = Shapes.join(
                    rotBox(facing, 0, 0, 0, 16, 14, 16),
                    rotBox(facing, 2, 0, 0, 14, 10, 12),
                    BooleanOp.ONLY_FIRST
            );
            VoxelShape shelf = rotBox(facing, 0, 14, 13, 16, 16, 16);
            map.put(facing, Shapes.or(table, shelf));
        }
        return map;
    }

    private static VoxelShape rotBox(Direction facing, double x0, double y0, double z0, double x1, double y1, double z1) {
        double nx0, nz0, nx1, nz1;
        switch (facing) {
            case SOUTH -> {
                nx0 = 16.0 - x1;
                nz0 = 16.0 - z1;
                nx1 = 16.0 - x0;
                nz1 = 16.0 - z0;
            }
            case EAST -> {
                nx0 = 16.0 - z1;
                nz0 = x0;
                nx1 = 16.0 - z0;
                nz1 = x1;
            }
            case WEST -> {
                nx0 = z0;
                nz0 = 16.0 - x1;
                nx1 = z1;
                nz1 = 16.0 - x0;
            }
            default -> {
                nx0 = x0;
                nz0 = z0;
                nx1 = x1;
                nz1 = z1;
            }
        }
        return Block.box(nx0, y0, nz0, nx1, y1, nz1);
    }
}
