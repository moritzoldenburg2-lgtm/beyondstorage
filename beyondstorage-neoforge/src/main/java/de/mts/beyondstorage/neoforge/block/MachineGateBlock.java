package de.mts.beyondstorage.neoforge.block;

import com.mojang.serialization.MapCodec;
import de.mts.beyondstorage.neoforge.blockentity.MachineGateBlockEntity;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * 6-way clamp-on {@code machine_gate} connecting a target machine face ({@link #FACING}) to the
 * Beyond Storage network. Uses zero {@code BlockEntityTicker}s.
 */
public class MachineGateBlock extends Block implements EntityBlock {
    public static final MapCodec<MachineGateBlock> CODEC = simpleCodec(MachineGateBlock::new);
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final EnumProperty<MachineGateStatus> STATUS =
            EnumProperty.create("status", MachineGateStatus.class);

    private static final Map<Direction, VoxelShape> SHAPES = buildShapes();

    public MachineGateBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(STATUS, MachineGateStatus.OFFLINE));
    }

    private static Map<Direction, VoxelShape> buildShapes() {
        Map<Direction, VoxelShape> map = new EnumMap<>(Direction.class);
        // Base model faces NORTH (clamp plate flush with z=0..2, neck z=2..6).
        map.put(Direction.NORTH, Shapes.or(Block.box(3, 3, 0, 13, 13, 2), Block.box(6, 6, 2, 10, 10, 6)));
        map.put(Direction.SOUTH, Shapes.or(Block.box(3, 3, 14, 13, 13, 16), Block.box(6, 6, 10, 10, 10, 14)));
        map.put(Direction.WEST, Shapes.or(Block.box(0, 3, 3, 2, 13, 13), Block.box(2, 6, 6, 6, 10, 10)));
        map.put(Direction.EAST, Shapes.or(Block.box(14, 3, 3, 16, 13, 13), Block.box(10, 6, 6, 14, 10, 10)));
        map.put(Direction.DOWN, Shapes.or(Block.box(3, 0, 3, 13, 2, 13), Block.box(6, 2, 6, 10, 6, 10)));
        map.put(Direction.UP, Shapes.or(Block.box(3, 14, 3, 13, 16, 13), Block.box(6, 10, 6, 10, 14, 10)));
        return map;
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.getOrDefault(state.getValue(FACING), SHAPES.get(Direction.NORTH));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState()
                .setValue(FACING, context.getClickedFace().getOpposite())
                .setValue(STATUS, MachineGateStatus.OFFLINE);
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
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, STATUS);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new MachineGateBlockEntity(pos, state);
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
            if (serverLevel.getBlockEntity(pos) instanceof MachineGateBlockEntity gateBe) {
                gateBe.syncToRuntime(serverLevel);
            }
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer && level.getBlockEntity(pos) instanceof MachineGateBlockEntity gateBe) {
            serverPlayer.openMenu(gateBe, buf -> {
                buf.writeBlockPos(pos);
                buf.writeByte((byte) -1);
            });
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
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer && level.getBlockEntity(pos) instanceof MachineGateBlockEntity gateBe) {
            serverPlayer.openMenu(gateBe, buf -> {
                buf.writeBlockPos(pos);
                buf.writeByte((byte) -1);
            });
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }
}
