package de.mts.beyondstorage.neoforge.block;

import com.mojang.serialization.MapCodec;
import de.mts.beyondstorage.core.controlplane.ApHardwareTier;
import de.mts.beyondstorage.neoforge.blockentity.EnterpriseAccessPointBlockEntity;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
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
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * 6-way mountable slim square enterprise Access Point block ({@code 11x2.2x11 px},
 * {@link EntityBlock}, <strong>zero server tickers</strong>) parameterized by {@link ApHardwareTier}.
 */
public class EnterpriseAccessPointBlock extends Block implements EntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;

    private static final Map<Direction, VoxelShape> SHAPES = buildShapes();
    private static final Map<ApHardwareTier, Supplier<BlockEntityType<EnterpriseAccessPointBlockEntity>>>
            BLOCK_ENTITY_TYPES = new EnumMap<>(ApHardwareTier.class);

    private static volatile @Nullable OpenHandler openHandler;
    private static volatile @Nullable Runnable clientPreOpenHook;

    private final ApHardwareTier tier;
    private final MapCodec<EnterpriseAccessPointBlock> codec;

    public EnterpriseAccessPointBlock(BlockBehaviour.Properties properties, ApHardwareTier tier) {
        super(properties);
        this.tier = Objects.requireNonNull(tier, "tier");
        this.codec = simpleCodec(props -> new EnterpriseAccessPointBlock(props, this.tier));
        registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.UP));
    }

    /**
     * Registers the {@link BlockEntityType} supplier for a specific {@link ApHardwareTier}
     * (wired during Wave 2B registry initialization).
     */
    public static void registerBlockEntityType(
            ApHardwareTier tier,
            Supplier<BlockEntityType<EnterpriseAccessPointBlockEntity>> typeSupplier
    ) {
        Objects.requireNonNull(tier, "tier");
        Objects.requireNonNull(typeSupplier, "typeSupplier");
        BLOCK_ENTITY_TYPES.put(tier, typeSupplier);
    }

    /**
     * Installs the pluggable right-click opener hook (e.g., open BeyondOS focused on WIRELESS).
     */
    public static void setOpenHandler(@Nullable OpenHandler handler) {
        openHandler = handler;
    }

    public static @Nullable OpenHandler getOpenHandler() {
        return openHandler;
    }

    /**
     * Installs an optional client-side pre-open hook (e.g., request initial BeyondOS desktop app).
     */
    public static void setClientPreOpenHook(@Nullable Runnable hook) {
        clientPreOpenHook = hook;
    }

    public ApHardwareTier getTier() {
        return this.tier;
    }

    private static Map<Direction, VoxelShape> buildShapes() {
        Map<Direction, VoxelShape> map = new EnumMap<>(Direction.class);
        // FACING points outward from the mounted surface (11x2.2x11 px profile).
        map.put(Direction.UP, Block.box(2.5, 0.0, 2.5, 13.5, 2.2, 13.5));
        map.put(Direction.DOWN, Block.box(2.5, 13.8, 2.5, 13.5, 16.0, 13.5));
        map.put(Direction.SOUTH, Block.box(2.5, 2.5, 0.0, 13.5, 13.5, 2.2));
        map.put(Direction.NORTH, Block.box(2.5, 2.5, 13.8, 13.5, 13.5, 16.0));
        map.put(Direction.EAST, Block.box(0.0, 2.5, 2.5, 2.2, 13.5, 13.5));
        map.put(Direction.WEST, Block.box(13.8, 2.5, 2.5, 16.0, 13.5, 13.5));
        return map;
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return this.codec;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.getOrDefault(state.getValue(FACING), SHAPES.get(Direction.UP));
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
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace());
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
        builder.add(FACING);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        Supplier<BlockEntityType<EnterpriseAccessPointBlockEntity>> supplier = BLOCK_ENTITY_TYPES.get(this.tier);
        if (supplier == null) {
            return null;
        }
        return EnterpriseAccessPointBlockEntity.create(supplier.get(), pos, state, this.tier);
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
            if (serverLevel.getBlockEntity(pos) instanceof EnterpriseAccessPointBlockEntity apBe) {
                apBe.syncToRuntime(serverLevel);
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
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return handleInteraction(state, level, pos, player);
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
        return handleInteraction(state, level, pos, player);
    }

    private InteractionResult handleInteraction(BlockState state, Level level, BlockPos pos, Player player) {
        if (level.isClientSide()) {
            Runnable preOpen = clientPreOpenHook;
            if (preOpen != null) {
                preOpen.run();
            }
            return InteractionResult.SUCCESS;
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.PASS;
        }
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            serverPlayer.sendOverlayMessage(
                    Component.literal("AP offline: runtime unavailable").withColor(UiTokens.STATUS_CRIMSON)
            );
            return InteractionResult.FAIL;
        }
        if (!(level.getBlockEntity(pos) instanceof EnterpriseAccessPointBlockEntity apBe)) {
            return InteractionResult.PASS;
        }
        OpenHandler handler = openHandler;
        if (handler != null) {
            return handler.open(serverPlayer, pos, state, apBe);
        }
        de.mts.beyondstorage.neoforge.menu.TerminalMenu.open(
                serverPlayer,
                de.mts.beyondstorage.neoforge.menu.TerminalAccessSource.blockTerminal(pos),
                Component.literal(apBe.getDisplayLabel())
        );
        de.mts.beyondstorage.neoforge.network.controlplane.ControlPlaneDeltaPayload.sendToPlayer(
                serverPlayer,
                runtime.getControlPlaneManager(),
                null
        );
        return InteractionResult.CONSUME;
    }

    @FunctionalInterface
    public interface OpenHandler {
        InteractionResult open(
                ServerPlayer player,
                BlockPos pos,
                BlockState state,
                EnterpriseAccessPointBlockEntity blockEntity
        );
    }
}
