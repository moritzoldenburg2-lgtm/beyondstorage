package de.mts.beyondstorage.neoforge.block;

import com.mojang.serialization.MapCodec;
import de.mts.beyondstorage.neoforge.blockentity.ResearchBayBlockEntity;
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
 * Tickless GPU analysis chamber ({@code beyondstorage:research_bay}) for destructive hardware
 * scanning, Stage-2 recipe analysis, and resident emulation-kernel RAM management.
 *
 * <p>Uses zero server {@code BlockEntityTicker}s; research progress advances strictly on the
 * {@code BeyondStorage-Worker} thread.
 */
public class ResearchBayBlock extends Block implements EntityBlock {
    public static final MapCodec<ResearchBayBlock> CODEC = simpleCodec(ResearchBayBlock::new);
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty SCANNING = BooleanProperty.create("scanning");

    private static final Map<Direction, VoxelShape> SHAPES = buildShapes();

    public ResearchBayBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(SCANNING, false));
    }

    private static Map<Direction, VoxelShape> buildShapes() {
        Map<Direction, VoxelShape> map = new EnumMap<>(Direction.class);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            VoxelShape shape = Shapes.or(
                    rotBox(facing, 0, 0, 0, 16, 4, 16),   // Heavy pedestal base
                    rotBox(facing, 1, 4, 1, 3, 13, 3),    // Front-left gantry post
                    rotBox(facing, 13, 4, 1, 15, 13, 3),  // Front-right gantry post
                    rotBox(facing, 1, 4, 13, 3, 13, 15),  // Rear-left gantry post
                    rotBox(facing, 13, 4, 13, 15, 13, 15),// Rear-right gantry post
                    rotBox(facing, 0, 13, 0, 16, 16, 16)  // Top optical bridge
            );
            map.put(facing, shape);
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
                .setValue(FACING, context.getHorizontalDirection().getOpposite())
                .setValue(SCANNING, false);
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
        builder.add(FACING, SCANNING);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ResearchBayBlockEntity(pos, state);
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
                    topo.upsertResearchBay(gPos);
                    topo.onNodePlaced(gPos, false, null, runtime.getWorldAccess());
                });
            }
            if (serverLevel.getBlockEntity(pos) instanceof ResearchBayBlockEntity bayBe) {
                bayBe.refreshScanningStateFromRuntime(serverLevel);
            }
        }
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        // Preview item drop, owned research job abort, and topology teardown execute in
        // ResearchBayBlockEntity#preRemoveSideEffects before the BlockEntity is discarded.
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer
                && serverLevel.getBlockEntity(pos) instanceof ResearchBayBlockEntity bayBe) {
            bayBe.refreshScanningStateFromRuntime(serverLevel);
            serverPlayer.openMenu(bayBe, pos);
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
        if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer
                && serverLevel.getBlockEntity(pos) instanceof ResearchBayBlockEntity bayBe) {
            bayBe.refreshScanningStateFromRuntime(serverLevel);
            serverPlayer.openMenu(bayBe, pos);
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }
}
