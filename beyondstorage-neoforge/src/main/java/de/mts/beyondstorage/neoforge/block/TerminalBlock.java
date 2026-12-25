package de.mts.beyondstorage.neoforge.block;

import com.mojang.serialization.MapCodec;
import de.mts.beyondstorage.neoforge.blockentity.TerminalBlockEntity;
import de.mts.beyondstorage.neoforge.menu.TerminalAccessContext;
import de.mts.beyondstorage.neoforge.menu.TerminalMenu;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * 6-way mountable wired {@code terminal} monitor block ({@code 14x14x2} screen panel + {@code 4x4x4}
 * rear cable adapter). Consumes 1 Switch-Port and uses <strong>zero BlockEntity tickers</strong>.
 */
public class TerminalBlock extends Block implements EntityBlock {
    public static final MapCodec<TerminalBlock> CODEC = simpleCodec(TerminalBlock::new);
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
    public static final BooleanProperty ONLINE = BooleanProperty.create("online");

    private static final Map<Direction, VoxelShape> SHAPES = buildShapes();

    public TerminalBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(ONLINE, false));
    }

    private static Map<Direction, VoxelShape> buildShapes() {
        Map<Direction, VoxelShape> map = new EnumMap<>(Direction.class);
        // FACING points outward from the mounted wall/cable surface.
        map.put(Direction.NORTH, Shapes.or(
                Block.box(1, 1, 10, 15, 15, 12),
                Block.box(6, 6, 12, 10, 10, 16)
        ));
        map.put(Direction.SOUTH, Shapes.or(
                Block.box(1, 1, 4, 15, 15, 6),
                Block.box(6, 6, 0, 10, 10, 4)
        ));
        map.put(Direction.EAST, Shapes.or(
                Block.box(4, 1, 1, 6, 15, 15),
                Block.box(0, 6, 6, 4, 10, 10)
        ));
        map.put(Direction.WEST, Shapes.or(
                Block.box(10, 1, 1, 12, 15, 15),
                Block.box(12, 6, 6, 16, 10, 10)
        ));
        map.put(Direction.UP, Shapes.or(
                Block.box(1, 4, 1, 15, 6, 15),
                Block.box(6, 0, 6, 10, 4, 10)
        ));
        map.put(Direction.DOWN, Shapes.or(
                Block.box(1, 10, 1, 15, 12, 15),
                Block.box(6, 12, 6, 10, 16, 10)
        ));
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
                .setValue(FACING, context.getClickedFace())
                .setValue(ONLINE, false);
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
        builder.add(FACING, ONLINE);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TerminalBlockEntity(pos, state);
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
                runtime.runExclusiveBarrier(topo -> {
                    topo.upsertTerminal(gPos);
                    topo.onNodePlaced(gPos, false, null, runtime.getWorldAccess());
                });
            }
            if (serverLevel.getBlockEntity(pos) instanceof TerminalBlockEntity terminalBe) {
                terminalBe.syncToRuntime(serverLevel);
            }
        }
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
            if (serverLevel.getBlockEntity(pos) instanceof TerminalBlockEntity terminalBe) {
                terminalBe.syncToRuntime(serverLevel);
            }
            TerminalMenu.open(
                    serverPlayer,
                    TerminalAccessContext.terminalBlock(pos),
                    Component.translatable("block.beyondstorage.terminal")
            );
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
        if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
            if (serverLevel.getBlockEntity(pos) instanceof TerminalBlockEntity terminalBe) {
                terminalBe.syncToRuntime(serverLevel);
            }
            TerminalMenu.open(
                    serverPlayer,
                    TerminalAccessContext.terminalBlock(pos),
                    Component.translatable("block.beyondstorage.terminal")
            );
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }
}
