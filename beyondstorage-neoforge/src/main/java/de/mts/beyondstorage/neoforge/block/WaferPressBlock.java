package de.mts.beyondstorage.neoforge.block;

import com.mojang.serialization.MapCodec;
import de.mts.beyondstorage.neoforge.blockentity.WaferPressBlockEntity;
import de.mts.beyondstorage.neoforge.registry.ModBlockEntities;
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
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * Industrial lithography press ({@code beyondstorage:wafer_press}) with open front chamber,
 * horizontal {@link #FACING}, and active {@link #WORKING} state.
 */
public class WaferPressBlock extends Block implements EntityBlock {
    public static final MapCodec<WaferPressBlock> CODEC = simpleCodec(WaferPressBlock::new);
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty WORKING = BooleanProperty.create("working");

    private static final Map<Direction, VoxelShape> SHAPES = buildShapes();

    public WaferPressBlock(Properties properties) {
        super(properties);
        registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(WORKING, false));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, WORKING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState()
                .setValue(FACING, context.getHorizontalDirection().getOpposite())
                .setValue(WORKING, false);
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
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WaferPressBlockEntity(pos, state);
    }

    @Override
    public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level,
            BlockState state,
            BlockEntityType<T> type
    ) {
        if (level.isClientSide() || type != ModBlockEntities.WAFER_PRESS.get()) {
            return null;
        }
        return (lvl, pos, st, be) -> ((WaferPressBlockEntity) be).serverTick((ServerLevel) lvl, st);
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
        if (!(level.getBlockEntity(pos) instanceof WaferPressBlockEntity press)) {
            return InteractionResult.PASS;
        }
        if (!stack.isEmpty() && !level.isClientSide()) {
            if (FluidUtil.interactWithFluidHandler(player, hand, pos, press.getFluidHandler())) {
                return InteractionResult.SUCCESS;
            }
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            serverPlayer.openMenu(press, pos);
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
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
        if (player instanceof ServerPlayer serverPlayer && level.getBlockEntity(pos) instanceof WaferPressBlockEntity press) {
            serverPlayer.openMenu(press, pos);
            return InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    private static Map<Direction, VoxelShape> buildShapes() {
        Map<Direction, VoxelShape> map = new EnumMap<>(Direction.class);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            VoxelShape shape = Shapes.or(
                    rotBox(facing, 0, 0, 0, 16, 5, 16),   // Base
                    rotBox(facing, 0, 5, 0, 3, 13, 16),   // Left pillar
                    rotBox(facing, 13, 5, 0, 16, 13, 16), // Right pillar
                    rotBox(facing, 3, 5, 12, 13, 13, 16), // Back wall
                    rotBox(facing, 0, 13, 0, 16, 16, 16)  // Top bridge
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
}
