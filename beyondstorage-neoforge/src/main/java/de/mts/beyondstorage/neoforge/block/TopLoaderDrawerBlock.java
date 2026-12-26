package de.mts.beyondstorage.neoforge.block;

import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import de.mts.beyondstorage.neoforge.blockentity.TopLoaderDrawerBlockEntity;
import de.mts.beyondstorage.neoforge.menu.TopLoaderGridMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Technical proxy block occupying the aisle voxel directly in front of a {@code server_rack}
 * when a {@code pulloutCapable} 4U storage cluster drawer is extended.
 *
 * <p>Has <strong>zero</strong> {@code BlockItem}, <strong>zero</strong> loot table, and
 * <strong>zero</strong> BlockEntity ticks. All drive operations delegate directly to the owning
 * {@link ServerRackBlockEntity}.
 */
public class TopLoaderDrawerBlock extends Block implements EntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final IntegerProperty BASE_U = IntegerProperty.create(
            "base_u",
            TopLoaderGeometry.MIN_BASE_U,
            TopLoaderGeometry.MAX_BASE_U
    );

    public TopLoaderDrawerBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(BASE_U, 0));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return TopLoaderGeometry.buildShape(state.getValue(FACING), state.getValue(BASE_U));
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return TopLoaderGeometry.buildShape(state.getValue(FACING), state.getValue(BASE_U));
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
    protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return 1.0f;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TopLoaderDrawerBlockEntity(pos, state);
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        // Idempotent fail-safe: LevelChunk#removeBlockEntity already ran before this hook in 26.1.2.
        Direction facing = state.getValue(FACING);
        int baseU = state.getValue(BASE_U);
        BlockPos parentPos = pos.relative(facing.getOpposite());
        if (level.isLoaded(parentPos)
                && level.getBlockEntity(parentPos) instanceof ServerRackBlockEntity rackBe) {
            rackBe.onDrawerClosedOrDestroyed(level, baseU);
        }
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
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
        if (stack.isEmpty()) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        return handleInteraction(state, level, pos, player, hand, hit);
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hit
    ) {
        return handleInteraction(state, level, pos, player, InteractionHand.MAIN_HAND, hit);
    }

    private InteractionResult handleInteraction(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hit
    ) {
        Direction facing = state.getValue(FACING);
        int baseU = state.getValue(BASE_U);
        Direction hitFace = hit.getDirection();

        if (TopLoaderGeometry.isFrontPlateHit(facing, hitFace)) {
            if (!level.isClientSide() && level instanceof ServerLevel serverLevel) {
                if (!(serverLevel.getBlockEntity(pos) instanceof TopLoaderDrawerBlockEntity drawerBe)) {
                    return InteractionResult.PASS;
                }
                if (drawerBe.isServerRetracting()) {
                    return InteractionResult.CONSUME;
                }
                ServerRackBlockEntity rackBe = drawerBe.resolveParentRack(serverLevel);
                if (rackBe == null) {
                    return InteractionResult.CONSUME;
                }
                if (player.isSecondaryUseActive()) {
                    rackBe.retractDrawer(serverLevel, player);
                } else if (player instanceof ServerPlayer serverPlayer) {
                    TopLoaderGridMenu.open(serverPlayer, drawerBe, rackBe);
                }
            }
            return InteractionResult.SUCCESS;
        }

        if (hitFace == Direction.UP) {
            Vec3 loc = hit.getLocation();
            int slotIndex = TopLoaderGeometry.raycastBay(
                    facing,
                    baseU,
                    loc.x - pos.getX(),
                    loc.y - pos.getY(),
                    loc.z - pos.getZ(),
                    hitFace
            );
            if (slotIndex < 0) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide() && level instanceof ServerLevel serverLevel) {
                if (!(serverLevel.getBlockEntity(pos) instanceof TopLoaderDrawerBlockEntity drawerBe)) {
                    return InteractionResult.PASS;
                }
                if (drawerBe.isServerRetracting()) {
                    return InteractionResult.CONSUME;
                }
                ServerRackBlockEntity rackBe = drawerBe.resolveParentRack(serverLevel);
                if (rackBe == null) {
                    return InteractionResult.CONSUME;
                }
                if (player instanceof ServerPlayer serverPlayer) {
                    rackBe.handleTopLoaderBayClick(serverLevel, serverPlayer, drawerBe.getBaseU(), slotIndex, hand);
                }
            }
            return InteractionResult.SUCCESS;
        }

        return InteractionResult.PASS;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, BASE_U);
    }
}
