package de.mts.beyondstorage.neoforge.cabling;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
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
 * 8-lane (2x4) structured industrial cable tray block supporting floor ({@code y = 2.0..7.4 px})
 * and ceiling ({@code y = 8.6..14.0 px}) mounts, 3 visual finishes, and zero server ticks.
 */
public class CableTrayBlock extends Block implements EntityBlock {
    public static final EnumProperty<TrayMountPosition> MOUNT_POSITION =
            EnumProperty.create("mount", TrayMountPosition.class);
    public static final EnumProperty<TrayVisualTheme> THEME =
            EnumProperty.create("theme", TrayVisualTheme.class);

    public static final BooleanProperty DOWN = BlockStateProperties.DOWN;
    public static final BooleanProperty UP = BlockStateProperties.UP;
    public static final BooleanProperty NORTH = BlockStateProperties.NORTH;
    public static final BooleanProperty SOUTH = BlockStateProperties.SOUTH;
    public static final BooleanProperty WEST = BlockStateProperties.WEST;
    public static final BooleanProperty EAST = BlockStateProperties.EAST;

    public static final Map<Direction, BooleanProperty> SIDE_PROPERTIES;

    private static final VoxelShape[][] SHAPE_CACHE = new VoxelShape[2][64];

    static {
        EnumMap<Direction, BooleanProperty> props = new EnumMap<>(Direction.class);
        props.put(Direction.DOWN, DOWN);
        props.put(Direction.UP, UP);
        props.put(Direction.NORTH, NORTH);
        props.put(Direction.SOUTH, SOUTH);
        props.put(Direction.WEST, WEST);
        props.put(Direction.EAST, EAST);
        SIDE_PROPERTIES = Map.copyOf(props);

        for (TrayMountPosition mount : TrayMountPosition.values()) {
            double y0 = mount.minYPx();
            double y1 = mount.maxYPx();
            VoxelShape core = Block.box(2.0, y0, 2.0, 14.0, y1, 14.0);
            VoxelShape downArm = Block.box(2.0, 0.0, 2.0, 14.0, y0, 14.0);
            VoxelShape upArm = Block.box(2.0, y1, 2.0, 14.0, 16.0, 14.0);
            VoxelShape northArm = Block.box(2.0, y0, 0.0, 14.0, y1, 2.0);
            VoxelShape southArm = Block.box(2.0, y0, 14.0, 14.0, y1, 16.0);
            VoxelShape westArm = Block.box(0.0, y0, 2.0, 2.0, y1, 14.0);
            VoxelShape eastArm = Block.box(14.0, y0, 2.0, 16.0, y1, 14.0);
            VoxelShape[] arms = {downArm, upArm, northArm, southArm, westArm, eastArm};

            for (int mask = 0; mask < 64; mask++) {
                VoxelShape shape = core;
                for (Direction dir : Direction.values()) {
                    if ((mask & (1 << dir.get3DDataValue())) != 0) {
                        shape = Shapes.or(shape, arms[dir.get3DDataValue()]);
                    }
                }
                SHAPE_CACHE[mount.ordinal()][mask] = shape;
            }
        }
    }

    public CableTrayBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(this.stateDefinition.any()
                .setValue(MOUNT_POSITION, TrayMountPosition.FLOOR)
                .setValue(THEME, TrayVisualTheme.INDUSTRIAL_GALVANIZED)
                .setValue(DOWN, false)
                .setValue(UP, false)
                .setValue(NORTH, false)
                .setValue(SOUTH, false)
                .setValue(WEST, false)
                .setValue(EAST, false));
    }

    public static BooleanProperty propertyFor(Direction dir) {
        return SIDE_PROPERTIES.get(dir);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(MOUNT_POSITION, THEME, DOWN, UP, NORTH, SOUTH, WEST, EAST);
    }

    @Override
    protected boolean useShapeForLightOcclusion(BlockState state) {
        return false;
    }

    @Override
    protected int getLightDampening(BlockState state) {
        return 0;
    }

    @Override
    protected boolean propagatesSkylightDown(BlockState state) {
        return true;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        TrayMountPosition mount = state.getValue(MOUNT_POSITION);
        int mask = 0;
        for (Direction dir : Direction.values()) {
            if (state.getValue(SIDE_PROPERTIES.get(dir))) {
                mask |= (1 << dir.get3DDataValue());
            }
        }
        return SHAPE_CACHE[mount.ordinal()][mask];
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        TrayMountPosition mount = context.getClickedFace() == Direction.DOWN
                ? TrayMountPosition.CEILING
                : TrayMountPosition.FLOOR;
        BlockState base = defaultBlockState()
                .setValue(MOUNT_POSITION, mount)
                .setValue(THEME, TrayVisualTheme.INDUSTRIAL_GALVANIZED);
        return computeConnections(base, context.getLevel(), context.getClickedPos());
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (level.isClientSide() || oldState.is(this)) {
            return;
        }
        BlockState refreshed = computeConnections(state, level, pos);
        if (refreshed != state) {
            level.setBlock(pos, refreshed, Block.UPDATE_ALL);
        }
        CableTrayBlockEntity.notifyTopologyChanged(level, pos);
    }

    @Override
    protected BlockState updateShape(
            BlockState state,
            LevelReader level,
            ScheduledTickAccess ticks,
            BlockPos pos,
            Direction direction,
            BlockPos neighborPos,
            BlockState neighborState,
            RandomSource random
    ) {
        if (level instanceof ServerLevel serverLevel
                && serverLevel.getBlockEntity(pos) instanceof CableTrayBlockEntity selfTray) {
            selfTray.tryAutoDockAdjacentEndpoints();
        }
        boolean connect = canConnectSide(level, pos, direction);
        BooleanProperty prop = SIDE_PROPERTIES.get(direction);
        return state.getValue(prop) != connect ? state.setValue(prop, connect) : state;
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        CableTrayBlockEntity.notifyTopologyChanged(level, pos);
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
    }

    public BlockState computeConnections(BlockState base, LevelReader level, BlockPos pos) {
        BlockState cur = base;
        for (Direction dir : Direction.values()) {
            BooleanProperty prop = SIDE_PROPERTIES.get(dir);
            boolean connect = canConnectSide(level, pos, dir);
            if (cur.getValue(prop) != connect) {
                cur = cur.setValue(prop, connect);
            }
        }
        return cur;
    }

    public boolean canConnectSide(LevelReader levelReader, BlockPos pos, Direction dir) {
        if (levelReader.getBlockEntity(pos) instanceof CableTrayBlockEntity selfBe && selfBe.isSideDisconnected(dir)) {
            return false;
        }
        BlockPos neighborPos = pos.relative(dir);
        BlockState neighborState = levelReader.getBlockState(neighborPos);
        if (neighborState.getBlock() instanceof CableTrayBlock) {
            if (levelReader.getBlockEntity(neighborPos) instanceof CableTrayBlockEntity nbTray
                    && nbTray.isSideDisconnected(dir.getOpposite())) {
                return false;
            }
            return true;
        }
        if (levelReader.getBlockEntity(pos) instanceof CableTrayBlockEntity selfBe
                && selfBe.hasAnyExternalExitOnFace(dir)) {
            return !neighborState.isAir();
        }
        return false;
    }

    /**
     * Cycles the visual metalwork theme on the tray at {@code pos} and invalidates its render cache.
     */
    public static TrayVisualTheme cycleTheme(Level level, BlockPos pos, BlockState state) {
        TrayVisualTheme current = state.hasProperty(THEME) ? state.getValue(THEME) : TrayVisualTheme.INDUSTRIAL_GALVANIZED;
        TrayVisualTheme next = current.next();
        if (!level.isClientSide()) {
            if (level.getBlockEntity(pos) instanceof CableTrayBlockEntity trayBe) {
                trayBe.setTheme(next);
            } else {
                level.setBlock(pos, state.setValue(THEME, next), Block.UPDATE_ALL);
            }
        }
        return next;
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        if (!level.isClientSide() && level.getBlockEntity(pos) instanceof CableTrayBlockEntity trayBe) {
            if (player.isShiftKeyDown()) {
                ItemStack removed = trayBe.removeLastStrandWithItem();
                if (!removed.isEmpty()) {
                    if (!player.getAbilities().instabuild && !player.getInventory().add(removed)) {
                        Block.popResource(level, pos, removed);
                    }
                    level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.6f, 1.1f);
                }
            }
            player.sendOverlayMessage(Component.literal(
                    "Cable Tray: " + trayBe.countOccupiedStrands() + "/8 lanes"
                            + " | EMI hazards: " + trayBe.countEmiHazards()
                            + " | Theme: " + trayBe.getTheme().getSerializedName()
            ));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        BlockEntityType<CableTrayBlockEntity> type = CableTrayBlockEntity.getRegisteredType();
        if (type == null) {
            return null;
        }
        return new CableTrayBlockEntity(type, pos, state);
    }
}
