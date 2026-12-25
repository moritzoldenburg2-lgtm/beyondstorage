package de.mts.beyondstorage.neoforge.block;

import de.mts.beyondstorage.neoforge.blockentity.NetworkCableBlockEntity;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModItems;
import de.mts.beyondstorage.neoforge.registry.ModTags;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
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
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * 6-way connecting {@code network_cable} with composite cable-bus VoxelShapes hosting up to 6
 * directional {@code machine_gate} attachments via a tickless {@link NetworkCableBlockEntity}.
 * Refuses to link to the rear face of a {@link ServerRackBlock} when a {@link CoolingTowerBlock}
 * is coupled there, and refuses to link across faces holding a {@code machine_gate} clamp plate.
 */
public class NetworkCableBlock extends Block implements EntityBlock {
    public static final BooleanProperty NORTH = BlockStateProperties.NORTH;
    public static final BooleanProperty SOUTH = BlockStateProperties.SOUTH;
    public static final BooleanProperty EAST = BlockStateProperties.EAST;
    public static final BooleanProperty WEST = BlockStateProperties.WEST;
    public static final BooleanProperty UP = BlockStateProperties.UP;
    public static final BooleanProperty DOWN = BlockStateProperties.DOWN;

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

    public static int getArmMask(BlockState state) {
        int mask = 0;
        for (Direction dir : Direction.values()) {
            if (state.getValue(propertyFor(dir))) {
                mask |= CablePartRaycast.bit(dir);
            }
        }
        return mask;
    }

    public static void refreshConnections(ServerLevel level, BlockPos cablePos) {
        BlockState state = level.getBlockState(cablePos);
        if (state.getBlock() instanceof NetworkCableBlock cableBlock) {
            BlockState updated = state
                    .setValue(NORTH, cableBlock.canConnectTo(level, cablePos, Direction.NORTH))
                    .setValue(SOUTH, cableBlock.canConnectTo(level, cablePos, Direction.SOUTH))
                    .setValue(EAST, cableBlock.canConnectTo(level, cablePos, Direction.EAST))
                    .setValue(WEST, cableBlock.canConnectTo(level, cablePos, Direction.WEST))
                    .setValue(UP, cableBlock.canConnectTo(level, cablePos, Direction.UP))
                    .setValue(DOWN, cableBlock.canConnectTo(level, cablePos, Direction.DOWN));
            if (updated != state) {
                level.setBlock(cablePos, updated, Block.UPDATE_ALL);
            } else {
                level.updateNeighborsAt(cablePos, cableBlock);
            }
            level.sendBlockUpdated(cablePos, updated, updated, Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
        }
        for (Direction dir : Direction.values()) {
            BlockPos neighborPos = cablePos.relative(dir);
            BlockState neighborState = level.getBlockState(neighborPos);
            if (neighborState.getBlock() instanceof NetworkCableBlock neighborCable) {
                boolean shouldConnect = neighborCable.canConnectTo(level, neighborPos, dir.getOpposite());
                BooleanProperty prop = propertyFor(dir.getOpposite());
                if (neighborState.getValue(prop) != shouldConnect) {
                    level.setBlock(neighborPos, neighborState.setValue(prop, shouldConnect), Block.UPDATE_ALL);
                }
            }
        }
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new NetworkCableBlockEntity(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int armMask = getArmMask(state);
        int busMask = (level.getBlockEntity(pos) instanceof NetworkCableBlockEntity cableBe)
                ? cableBe.getAttachedMask()
                : 0;
        return CablePartRaycast.buildCompositeShape(armMask, busMask);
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
        if (level.getBlockEntity(cablePos) instanceof NetworkCableBlockEntity selfBe && selfBe.hasAttachment(dir)) {
            return false;
        }
        BlockPos neighborPos = cablePos.relative(dir);
        BlockState neighborState = level.getBlockState(neighborPos);
        if (!neighborState.is(ModTags.Blocks.NETWORK_NODES)) {
            return false;
        }
        if (neighborState.getBlock() instanceof NetworkCableBlock
                && level.getBlockEntity(neighborPos) instanceof NetworkCableBlockEntity neighborBe
                && neighborBe.hasAttachment(dir.getOpposite())) {
            return false;
        }
        if (neighborState.getBlock() instanceof ServerRackBlock) {
            Direction rackFacing = neighborState.getValue(ServerRackBlock.FACING);
            Direction rackBackDir = rackFacing.getOpposite();
            // dir.getOpposite() points from rack -> cable.
            if (dir.getOpposite() == rackBackDir) {
                BlockPos towerCheck = neighborPos.relative(rackBackDir);
                if (level.getBlockState(towerCheck).getBlock() instanceof CoolingTowerBlock) {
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
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return handleBusInteraction(state, level, pos, player, hit, true);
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
        if (stack.is(ModItems.MACHINE_GATE.get())) {
            return InteractionResult.PASS;
        }
        return handleBusInteraction(state, level, pos, player, hit, stack.isEmpty());
    }

    private InteractionResult handleBusInteraction(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hit,
            boolean emptyHand
    ) {
        if (!(level.getBlockEntity(pos) instanceof NetworkCableBlockEntity cableBe) || cableBe.getAttachmentCount() == 0) {
            return InteractionResult.PASS;
        }
        Vec3 localHit = hit.getLocation().subtract(pos.getX(), pos.getY(), pos.getZ());
        CablePartRaycast.CableHit part = CablePartRaycast.resolveHit(
                localHit, hit.getDirection(), getArmMask(state), cableBe.getAttachedMask()
        );
        if (part.kind() != CablePartRaycast.PartKind.MACHINE_GATE || part.side() == null) {
            return InteractionResult.PASS;
        }
        Direction side = part.side();
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.PASS;
        }
        if (player.isShiftKeyDown() && emptyHand) {
            ItemStack dropped = cableBe.detachGate(side, serverLevel);
            if (!dropped.isEmpty()) {
                if (!player.getAbilities().instabuild && !player.getInventory().add(dropped)) {
                    Block.popResource(serverLevel, pos, dropped);
                } else if (player.getAbilities().instabuild && !player.getInventory().contains(dropped)) {
                    player.getInventory().add(dropped);
                }
                refreshConnections(serverLevel, pos);
                serverLevel.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 0.7f, 1.0f);
                return InteractionResult.CONSUME;
            }
            return InteractionResult.PASS;
        }
        MenuProvider provider = cableBe.createGateMenuProvider(side);
        if (provider == null) {
            return InteractionResult.PASS;
        }
        serverPlayer.openMenu(provider, buf -> {
            buf.writeBlockPos(pos);
            buf.writeByte(side.get3DDataValue());
        });
        return InteractionResult.CONSUME;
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
                if (serverLevel.getBlockEntity(pos) instanceof NetworkCableBlockEntity cableBe) {
                    cableBe.updateCableStatusFromRuntime(runtime.resolveCableStatusAt(gPos));
                }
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
