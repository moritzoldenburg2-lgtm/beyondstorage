package de.mts.beyondstorage.neoforge.block;

import de.mts.beyondstorage.core.cabling.StrandDomain;
import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import de.mts.beyondstorage.neoforge.cabling.CableTrayDockingProfile;
import de.mts.beyondstorage.neoforge.cabling.ICableTrayDockable;
import de.mts.beyondstorage.neoforge.cabling.IHighDensityCableEndpoint;
import de.mts.beyondstorage.neoforge.fabric.IRackColumnMember;
import de.mts.beyondstorage.neoforge.registry.ModTags;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.TriState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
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
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jspecify.annotations.Nullable;

/**
 * Hollow 16U physical {@code server_rack} block with vertical stacking visuals, exact front-face
 * raycast module insert/extract, and dynamic chunk-mesh slot rendering. Uses <strong>zero
 * BlockEntity ticks</strong> (no {@code getTicker} override).
 */
public class ServerRackBlock extends Block implements EntityBlock, IRackColumnMember, ICableTrayDockable, IHighDensityCableEndpoint {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<RackStackPart> STACK_PART = EnumProperty.create("stack_part", RackStackPart.class);

    public ServerRackBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(STACK_PART, RackStackPart.SINGLE));
    }

    /**
     * Ensures Shift+Right-Click reaches {@link #useItemOn} / {@link #useWithoutItem} even when the
     * player holds a rack module in the main hand or an item in the offhand (vanilla normally
     * bypasses block interaction during secondary use).
     */
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        Level level = event.getLevel();
        BlockState state = level.getBlockState(event.getPos());
        if (state.getBlock() instanceof TopLoaderDrawerBlock) {
            Player player = event.getEntity();
            if (player.isSecondaryUseActive()) {
                event.setUseBlock(TriState.TRUE);
                event.setUseItem(TriState.FALSE);
            }
            return;
        }
        if (!(state.getBlock() instanceof ServerRackBlock)) {
            return;
        }
        Player player = event.getEntity();
        ItemStack main = player.getMainHandItem();
        if (main.is(ModTags.Items.RACK_MODULES)) {
            event.setUseBlock(TriState.TRUE);
        } else if (main.isEmpty() && player.isSecondaryUseActive()) {
            event.setUseBlock(TriState.TRUE);
            event.setUseItem(TriState.FALSE);
        }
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
        return new ServerRackBlockEntity(pos, state);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing = context.getHorizontalDirection().getOpposite();
        RackStackPart part = computeStackPart(context.getLevel(), context.getClickedPos(), facing);
        return defaultBlockState()
                .setValue(FACING, facing)
                .setValue(STACK_PART, part);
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
        if (direction == Direction.UP || direction == Direction.DOWN) {
            return state.setValue(STACK_PART, computeStackPart(level, pos, state.getValue(FACING)));
        }
        return state;
    }

    @Override
    public Direction getRackColumnFacing(BlockState state) {
        return state.getValue(FACING);
    }

    @Override
    public boolean isSameRackColumnFacing(BlockState state, Direction expectedFacing) {
        return state.is(this) && state.getValue(FACING) == expectedFacing;
    }

    @Override
    public CableTrayDockingProfile dockingProfile(BlockState state) {
        return CableTrayDockingProfile.FULL_BLOCK;
    }

    @Override
    public Direction backDirection(BlockState state) {
        return state.getValue(FACING).getOpposite();
    }

    @Override
    public int getMaxExitsOnFace(Direction face, StrandDomain domain) {
        return 8;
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
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (level instanceof ServerLevel serverLevel
                && oldState.is(this)
                && oldState.getValue(FACING) != state.getValue(FACING)) {
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime != null) {
                runtime.onRackColumnChanged(serverLevel, pos);
            }
        }
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level instanceof ServerLevel serverLevel) {
            if (serverLevel.getBlockEntity(pos) instanceof ServerRackBlockEntity rackBe) {
                rackBe.registerWithRuntime(serverLevel);
            }
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime != null) {
                runtime.onRackColumnChanged(serverLevel, pos);
            }
            // Align any existing cooling_tower directly behind this rack to face the same direction.
            Direction facing = state.getValue(FACING);
            BlockPos backPos = pos.relative(facing.getOpposite());
            BlockState backState = serverLevel.getBlockState(backPos);
            if (backState.getBlock() instanceof CoolingTowerBlock && backState.getValue(CoolingTowerBlock.FACING) != facing) {
                serverLevel.setBlock(backPos, backState.setValue(CoolingTowerBlock.FACING, facing), Block.UPDATE_ALL);
            }
        }
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        // Idempotent fallback: in 26.1.2, LevelChunk#removeBlockEntity already ran before this hook.
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime != null) {
            NodePos gPos = NodePos.of(level.dimension(), pos);
            runtime.runExclusiveBarrier(topo -> topo.onRackRemoved(gPos, runtime.getWorldAccess()));
            runtime.onRackColumnChanged(level, pos);
        }
        // Reset any coupled cooling_tower behind this removed rack back to OFF.
        BlockPos backPos = pos.relative(state.getValue(FACING).getOpposite());
        if (level.isLoaded(backPos)) {
            BlockState backState = level.getBlockState(backPos);
            if (backState.getBlock() instanceof CoolingTowerBlock
                    && backState.getValue(CoolingTowerBlock.COOLING_MODE) != CoolingTowerMode.OFF) {
                level.setBlock(backPos, backState.setValue(CoolingTowerBlock.COOLING_MODE, CoolingTowerMode.OFF), Block.UPDATE_CLIENTS);
            }
        }
        // Idempotent fail-safe: remove any orphaned toploader_drawer proxy directly in front of this rack.
        BlockPos frontPos = pos.relative(state.getValue(FACING));
        if (level.isLoaded(frontPos)
                && level.getBlockState(frontPos).getBlock() instanceof TopLoaderDrawerBlock) {
            level.setBlock(frontPos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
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
        if (stack.is(ModTags.Items.SERVER_BEZELS)) {
            RackFaceRaycast.FrontHit fh = RackFaceRaycast.resolve(state.getValue(FACING), pos, hit);
            if (!fh.isFront() || fh.onRail()) {
                return InteractionResult.PASS;
            }
            if (!(level.getBlockEntity(pos) instanceof ServerRackBlockEntity rackBe)
                    || !rackBe.hasModuleAt(fh.targetU())) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide() && level instanceof ServerLevel serverLevel) {
                rackBe.tryMountBezel(serverLevel, player, stack, fh.targetU());
            }
            return InteractionResult.SUCCESS;
        }
        if (!stack.is(ModTags.Items.RACK_MODULES)) {
            return InteractionResult.PASS;
        }

        RackFaceRaycast.FrontHit fh = RackFaceRaycast.resolve(state.getValue(FACING), pos, hit);
        if (!fh.isFront() || fh.onRail()) {
            if (!level.isClientSide()
                    && level instanceof ServerLevel serverLevel
                    && serverLevel.getBlockEntity(pos) instanceof ServerRackBlockEntity rackBe) {
                player.openMenu(rackBe, pos);
            }
            return InteractionResult.SUCCESS;
        }

        // Case B: direct insertion (with or without Shift) at the aimed front-face U slot.
        if (!level.isClientSide()
                && level instanceof ServerLevel serverLevel
                && serverLevel.getBlockEntity(pos) instanceof ServerRackBlockEntity rackBe) {
            boolean inserted = rackBe.tryInsertModule(serverLevel, player, stack, fh.targetU());
            if (!inserted) {
                return InteractionResult.CONSUME;
            }
            serverLevel.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.5f, 1.25f);
        }
        return InteractionResult.SUCCESS;
    }

    private static java.util.function.@org.jspecify.annotations.Nullable BiConsumer<BlockPos, Integer> clientKvmDeployCallback;

    public static void setClientKvmDeployCallback(
            java.util.function.@org.jspecify.annotations.Nullable BiConsumer<BlockPos, Integer> callback
    ) {
        clientKvmDeployCallback = callback;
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
            if (!player.isSecondaryUseActive() && level.getBlockEntity(pos) instanceof ServerRackBlockEntity rackBe) {
                RackFaceRaycast.FrontHit fh = RackFaceRaycast.resolve(state.getValue(FACING), pos, hit);
                if (fh.isFront() && !fh.onRail()) {
                    de.mts.beyondstorage.neoforge.blockentity.RackRenderState.SlotVisual slot =
                            rackBe.getEffectiveClientRenderState().findSlotAtU(fh.targetU());
                    if (slot != null
                            && slot.moduleKind() == de.mts.beyondstorage.core.rack.RackModuleKind.TERMINAL
                            && !rackBe.isKvmDeployedAtBaseU(slot.baseU())) {
                        java.util.function.BiConsumer<BlockPos, Integer> cb = clientKvmDeployCallback;
                        if (cb != null) {
                            cb.accept(pos, slot.baseU());
                        }
                    }
                }
            }
            return InteractionResult.SUCCESS;
        }
        if (!(level instanceof ServerLevel serverLevel)
                || !(serverLevel.getBlockEntity(pos) instanceof ServerRackBlockEntity rackBe)) {
            return InteractionResult.PASS;
        }

        RackFaceRaycast.FrontHit fh = RackFaceRaycast.resolve(state.getValue(FACING), pos, hit);

        // Front-face slot interactions (deploy/open/fold KVM or Shift-extract any retracted module).
        if (fh.isFront() && !fh.onRail() && rackBe.hasModuleAt(fh.targetU())) {
            int baseU = rackBe.findBaseUAt(fh.targetU());
            byte kind = rackBe.isKvmModuleAt(fh.targetU())
                    ? de.mts.beyondstorage.core.rack.RackModuleKind.TERMINAL
                    : de.mts.beyondstorage.core.rack.RackModuleKind.SERVER;
            de.mts.beyondstorage.neoforge.runtime.RackDirectInteractionService.KvmInteractionAction action =
                    de.mts.beyondstorage.neoforge.runtime.RackDirectInteractionService.resolveFrontEmptyHandInteraction(
                            kind, baseU, rackBe.getKvmDeployedMask(), player.isSecondaryUseActive()
                    );
            switch (action) {
                case DEPLOY_AND_OPEN_TERMINAL -> {
                    rackBe.setKvmDeployed(serverLevel, baseU, true);
                    serverLevel.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.45f, 1.45f);
                    // Terminal GUI opens strictly when the client finishes the 26-tick deploy animation (KvmOpenTerminalPayload).
                    return InteractionResult.SUCCESS;
                }
                case OPEN_TERMINAL -> {
                    if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
                        de.mts.beyondstorage.neoforge.menu.TerminalMenu.open(
                                sp,
                                de.mts.beyondstorage.neoforge.menu.TerminalAccessSource.rackKvm(pos, baseU),
                                net.minecraft.network.chat.Component.translatable("beyondstorage.ui.terminal.title_kvm")
                        );
                    }
                    return InteractionResult.SUCCESS;
                }
                case FOLD_KVM -> {
                    rackBe.setKvmDeployed(serverLevel, baseU, false);
                    serverLevel.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.45f, 1.25f);
                    return InteractionResult.SUCCESS;
                }
                case EXTRACT_MODULE -> {
                    if (rackBe.isPulloutCapableAtBaseU(baseU)) {
                        rackBe.toggleTopLoaderDrawer(serverLevel, player, baseU);
                        return InteractionResult.SUCCESS;
                    }
                    ItemStack extracted = rackBe.tryExtractModuleToHand(serverLevel, player, fh.targetU());
                    if (!extracted.isEmpty()) {
                        serverLevel.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.45f, 1.35f);
                        return InteractionResult.SUCCESS;
                    }
                }
                default -> {
                }
            }
        }

        // Case C: normal empty-hand click on a CORE_L3 router slot opens its Router Overlay UI directly.
        if (fh.isFront() && !fh.onRail() && !player.isSecondaryUseActive()
                && rackBe.hasModuleAt(fh.targetU())
                && rackBe.isRouterModuleAt(fh.targetU())
                && player instanceof net.minecraft.server.level.ServerPlayer sp) {
            de.mts.beyondstorage.neoforge.menu.RouterConfigMenu.open(sp, rackBe, rackBe.findBaseUAt(fh.targetU()));
            return InteractionResult.SUCCESS;
        }

        // Case D: normal empty-hand click on non-KVM/non-router slot, empty slot, rails, or non-front face opens Rack GUI.
        player.openMenu(rackBe, pos);
        return InteractionResult.SUCCESS;
    }

    private RackStackPart computeStackPart(LevelReader level, BlockPos pos, Direction facing) {
        BlockState above = level.getBlockState(pos.above());
        BlockState below = level.getBlockState(pos.below());
        boolean sameAbove = above.is(this) && above.getValue(FACING) == facing;
        boolean sameBelow = below.is(this) && below.getValue(FACING) == facing;
        if (sameAbove && sameBelow) {
            return RackStackPart.MIDDLE;
        }
        if (sameAbove) {
            return RackStackPart.BOTTOM;
        }
        if (sameBelow) {
            return RackStackPart.TOP;
        }
        return RackStackPart.SINGLE;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, STACK_PART);
    }
}
