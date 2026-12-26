package de.mts.beyondstorage.neoforge.cabling;

import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.core.cabling.StrandDomain;
import de.mts.beyondstorage.neoforge.block.ActiveCoolingTowerBlock;
import de.mts.beyondstorage.neoforge.block.CoolingTowerBlock;
import de.mts.beyondstorage.neoforge.block.ServerRackBlock;
import de.mts.beyondstorage.neoforge.blockentity.NetworkCableBlockEntity;
import de.mts.beyondstorage.neoforge.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.capabilities.Capabilities;
import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * Freestanding 3D cable block placed by any of the 9 {@link CableStrandItem}s outside of a
 * {@link CableTrayBlock}. Automatically connects to same-domain standalone cables, docks cleanly
 * into {@link CableTrayBlock} external exits, and bridges power/data endpoints with zero ticks.
 */
public class StandaloneCableBlock extends Block implements EntityBlock {
    public static final BooleanProperty DOWN = BlockStateProperties.DOWN;
    public static final BooleanProperty UP = BlockStateProperties.UP;
    public static final BooleanProperty NORTH = BlockStateProperties.NORTH;
    public static final BooleanProperty SOUTH = BlockStateProperties.SOUTH;
    public static final BooleanProperty WEST = BlockStateProperties.WEST;
    public static final BooleanProperty EAST = BlockStateProperties.EAST;

    public static final Map<Direction, BooleanProperty> SIDE_PROPERTIES;
    private static final VoxelShape[] SHAPE_CACHE = new VoxelShape[64];

    static {
        EnumMap<Direction, BooleanProperty> props = new EnumMap<>(Direction.class);
        props.put(Direction.DOWN, DOWN);
        props.put(Direction.UP, UP);
        props.put(Direction.NORTH, NORTH);
        props.put(Direction.SOUTH, SOUTH);
        props.put(Direction.WEST, WEST);
        props.put(Direction.EAST, EAST);
        SIDE_PROPERTIES = Map.copyOf(props);

        // 3.0 x 3.0 px centered core & arms matching the real 3D cable cross-section envelope.
        VoxelShape core = Block.box(6.5, 6.5, 6.5, 9.5, 9.5, 9.5);
        VoxelShape downArm = Block.box(6.5, 0.0, 6.5, 9.5, 6.5, 9.5);
        VoxelShape upArm = Block.box(6.5, 9.5, 6.5, 9.5, 16.0, 9.5);
        VoxelShape northArm = Block.box(6.5, 6.5, 0.0, 9.5, 9.5, 6.5);
        VoxelShape southArm = Block.box(6.5, 6.5, 9.5, 9.5, 9.5, 16.0);
        VoxelShape westArm = Block.box(0.0, 6.5, 6.5, 6.5, 9.5, 9.5);
        VoxelShape eastArm = Block.box(9.5, 6.5, 6.5, 16.0, 9.5, 9.5);
        VoxelShape[] arms = {downArm, upArm, northArm, southArm, westArm, eastArm};

        for (int mask = 0; mask < 64; mask++) {
            VoxelShape shape = core;
            for (Direction dir : Direction.values()) {
                if ((mask & (1 << dir.get3DDataValue())) != 0) {
                    shape = Shapes.or(shape, arms[dir.get3DDataValue()]);
                }
            }
            SHAPE_CACHE[mask] = shape;
        }
    }

    public StandaloneCableBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(this.stateDefinition.any()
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
        builder.add(DOWN, UP, NORTH, SOUTH, WEST, EAST);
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
        int mask = 0;
        for (Direction dir : Direction.values()) {
            if (state.getValue(SIDE_PROPERTIES.get(dir))) {
                mask |= (1 << dir.get3DDataValue());
            }
        }
        return SHAPE_CACHE[mask];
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
        boolean connect = canConnectSide(level, pos, direction);
        BooleanProperty prop = SIDE_PROPERTIES.get(direction);
        return state.getValue(prop) != connect ? state.setValue(prop, connect) : state;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (level.isClientSide() || oldState.is(this)) {
            return;
        }
        refreshConnectionsAndDockTrays(level, pos);
        StandaloneCableBlockEntity.notifyTopologyChanged(level, pos);
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide() && !player.getAbilities().instabuild
                && level instanceof ServerLevel serverLevel
                && level.getBlockEntity(pos) instanceof StandaloneCableBlockEntity cableBe) {
            ItemStack drop = CableTrayBlockEntity.createCableStack(cableBe.getPaletteId(), 1);
            if (!drop.isEmpty()) {
                Containers.dropItemStack(serverLevel, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, drop);
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        StandaloneCableBlockEntity.notifyTopologyChanged(level, pos);
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
        if (level.getBlockEntity(pos) instanceof StandaloneCableBlockEntity cableBe) {
            ItemStack stack = CableTrayBlockEntity.createCableStack(cableBe.getPaletteId(), 1);
            if (!stack.isEmpty()) {
                return stack;
            }
        }
        return super.getCloneItemStack(level, pos, state, includeData);
    }

    /**
     * Recomputes 6-way connections and attempts to auto-bind any adjacent {@link CableTrayBlockEntity}
     * lanes of matching domain category (power<->power, data<->data).
     */
    public void refreshConnectionsAndDockTrays(Level level, BlockPos pos) {
        if (level.isClientSide()) {
            return;
        }
        if (!(level.getBlockEntity(pos) instanceof StandaloneCableBlockEntity selfBe)) {
            return;
        }
        short pid = selfBe.getPaletteId();
        CableSpec spec = CablePalette.byPaletteId(pid);
        if (spec != null) {
            for (Direction dir : Direction.values()) {
                if (selfBe.isSideDisconnected(dir)) {
                    continue;
                }
                BlockPos nbPos = pos.relative(dir);
                if (level.isLoaded(nbPos) && level.getBlockEntity(nbPos) instanceof CableTrayBlockEntity trayBe) {
                    trayBe.autoBindOrMatchExternalCable(dir.getOpposite(), pid);
                }
            }
        }
        BlockState state = level.getBlockState(pos);
        if (state.is(this)) {
            BlockState updated = computeConnections(state, level, pos);
            if (updated != state) {
                level.setBlock(pos, updated, Block.UPDATE_ALL);
            }
        }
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
        if (!(levelReader.getBlockEntity(pos) instanceof StandaloneCableBlockEntity selfBe)) {
            return false;
        }
        if (selfBe.isSideDisconnected(dir)) {
            return false;
        }
        CableSpec spec = selfBe.getSpec();
        if (spec == null) {
            return false;
        }
        boolean selfPower = spec.domain().isPower();

        BlockPos nbPos = pos.relative(dir);
        BlockState nbState = levelReader.getBlockState(nbPos);
        BlockEntity nbBe = levelReader.getBlockEntity(nbPos);

        // 1. Same-domain standalone cables (never short power <-> data)
        if (nbBe instanceof StandaloneCableBlockEntity otherCable) {
            if (otherCable.isSideDisconnected(dir.getOpposite())) {
                return false;
            }
            return otherCable.isPowerCable() == selfPower;
        }

        // 2. Adjacent cable tray: connect when tray exposes a matching-domain external exit
        if (nbBe instanceof CableTrayBlockEntity trayBe) {
            if (trayBe.isSideDisconnected(dir.getOpposite())) {
                return false;
            }
            return trayBe.hasExternalExitOfCategory(dir.getOpposite(), selfPower);
        }

        // 3. Power domain connections: Racks, Active Cooling Towers, and FE Capabilities
        if (selfPower) {
            if (nbState.getBlock() instanceof ServerRackBlock) {
                return true;
            }
            if (nbState.getBlock() instanceof ActiveCoolingTowerBlock) {
                return true;
            }
            if (levelReader instanceof Level level && level.isLoaded(nbPos)) {
                return level.getCapability(Capabilities.Energy.BLOCK, nbPos, dir.getOpposite()) != null;
            }
            return false;
        }

        // 4. Data domain connections: Racks (respecting CoolingTower back-face blockade) & #network_nodes
        if (nbState.getBlock() instanceof ServerRackBlock) {
            Direction rackFacing = nbState.getValue(ServerRackBlock.FACING);
            if (dir.getOpposite() == rackFacing.getOpposite()) {
                BlockPos behind = nbPos.relative(rackFacing.getOpposite());
                if (levelReader.getBlockState(behind).getBlock() instanceof CoolingTowerBlock) {
                    return false;
                }
            }
            return true;
        }
        if (nbState.is(ModTags.Blocks.NETWORK_NODES)) {
            if (nbBe instanceof NetworkCableBlockEntity netCable && netCable.hasAttachment(dir.getOpposite())) {
                return false;
            }
            return true;
        }
        return false;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        BlockEntityType<StandaloneCableBlockEntity> type = StandaloneCableBlockEntity.getRegisteredType();
        if (type == null) {
            return null;
        }
        return new StandaloneCableBlockEntity(type, pos, state);
    }
}
