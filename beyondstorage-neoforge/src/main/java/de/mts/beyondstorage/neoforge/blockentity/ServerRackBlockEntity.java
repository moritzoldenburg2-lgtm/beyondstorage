package de.mts.beyondstorage.neoforge.blockentity;

import com.mojang.serialization.Codec;
import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.rack.RackModuleKind;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.neoforge.block.CoolingTowerBlock;
import de.mts.beyondstorage.neoforge.block.ServerRackBlock;
import de.mts.beyondstorage.neoforge.component.RackContentsComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.hardware.BezelCatalog;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine;
import de.mts.beyondstorage.neoforge.menu.ServerRackMenu;
import de.mts.beyondstorage.neoforge.network.RackTelemetryPayload;
import de.mts.beyondstorage.neoforge.registry.ModBlockEntities;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.ManagedNetwork;
import de.mts.beyondstorage.neoforge.runtime.NetworkTopologyService;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import de.mts.beyondstorage.neoforge.runtime.RackBezelLogic;
import de.mts.beyondstorage.neoforge.runtime.RackDirectInteractionService;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.model.data.ModelData;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Passive BlockEntity for the hollow 16U {@link ServerRackBlock} with <strong>zero main-thread
 * ticks</strong> (no {@code getTicker}). Synchronizes {@link RackRenderState} to both {@code HOST}
 * and {@code FOLLOWER} clients via {@link ModelData} and triggers lightweight 6-tick insert/extract
 * animations purely on the client.
 */
public class ServerRackBlockEntity extends BlockEntity implements MenuProvider {
    private static final long MIN_ENERGY_INTAKE_BUFFER = 1_000_000L;

    public static final int ANIM_DURATION_TICKS = 6;
    public static final int KVM_ANIM_DURATION_TICKS = de.mts.beyondstorage.neoforge.runtime.KvmAnimationLogic.TOTAL_TICKS;
    public static final byte ANIM_NONE = 0;
    public static final byte ANIM_INSERT = 1;
    public static final byte ANIM_EXTRACT = 2;
    public static final byte ANIM_KVM_DEPLOY = 3;
    public static final byte ANIM_KVM_RETRACT = 4;

    private static volatile @Nullable Consumer<ServerRackBlockEntity> clientAnimationRegistrar;

    public interface LocalModuleAccessor {
        ItemStack getStackAtBaseU(int baseU);

        int getHeightAtBaseU(int baseU);
    }

    private long networkId;
    private long rackId;
    private boolean anchorHost;

    private final ItemStack[] modulesByBaseU = new ItemStack[CoreConstants.RACK_UNITS];
    private final int[] heightByBaseU = new int[CoreConstants.RACK_UNITS];
    private final long[] moduleIdsByBaseU = new long[CoreConstants.RACK_UNITS];
    private int occupiedMask;
    private int kvmDeployedMask;

    // Server & client synced chunk-mesh snapshot.
    private RackRenderState renderState = RackRenderState.EMPTY;

    // Transient server -> client animation event fields (included in getUpdateTag only, never persisted to disk).
    private int animNonce;
    private byte animMode = ANIM_NONE;
    private RackRenderState.@Nullable SlotVisual animSlot;

    // Client-only animation progress (driven by ClientRackAnimationTracker on ClientTickEvent.Post).
    private int lastSeenAnimNonce;
    private int clientAnimTicksRemaining;
    private byte clientAnimMode = ANIM_NONE;
    private RackRenderState.@Nullable SlotVisual clientAnimSlot;

    private final RackEnergyHandler energyHandler = new RackEnergyHandler();

    public ServerRackBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SERVER_RACK.get(), pos, state);
        Arrays.fill(this.modulesByBaseU, ItemStack.EMPTY);
    }

    public static void setClientAnimationRegistrar(@Nullable Consumer<ServerRackBlockEntity> registrar) {
        clientAnimationRegistrar = registrar;
    }

    public EnergyHandler getEnergyHandler(@Nullable Direction side) {
        return this.energyHandler;
    }

    public long getNetworkId() {
        return this.networkId;
    }

    public long getRackId() {
        return this.rackId;
    }

    public boolean isAnchorHost() {
        return this.anchorHost;
    }

    public int getOccupiedMask() {
        return this.occupiedMask;
    }

    public RackRenderState getRenderState() {
        return this.renderState;
    }

    public RackRenderState getEffectiveClientRenderState() {
        if (this.clientAnimTicksRemaining > 0 && this.clientAnimSlot != null) {
            return this.renderState.withAnimatingBaseU(this.clientAnimSlot.baseU());
        }
        return this.renderState.withoutAnimating();
    }

    public boolean isClientAnimating() {
        return this.clientAnimTicksRemaining > 0 && this.clientAnimSlot != null && this.clientAnimMode != ANIM_NONE;
    }

    public int getClientAnimTicksRemaining() {
        return this.clientAnimTicksRemaining;
    }

    public byte getClientAnimMode() {
        return this.clientAnimMode;
    }

    public RackRenderState.@Nullable SlotVisual getClientAnimSlot() {
        return this.clientAnimSlot;
    }

    /**
     * Advances the active client-side 6-tick slide animation by one tick.
     *
     * @return {@code true} while still animating, {@code false} when completed and remesh triggered.
     */
    public boolean tickClientAnimation() {
        if (this.clientAnimTicksRemaining <= 0) {
            return false;
        }
        this.clientAnimTicksRemaining--;
        if (this.clientAnimTicksRemaining <= 0) {
            this.clientAnimMode = ANIM_NONE;
            this.clientAnimSlot = null;
            this.animMode = ANIM_NONE;
            this.animSlot = null;
            if (this.level != null && this.level.isClientSide()) {
                requestModelDataUpdate();
                BlockState state = getBlockState();
                this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
            }
            return false;
        }
        return true;
    }

    @Override
    public ModelData getModelData() {
        return ModelData.of(RackRenderState.PROPERTY, getEffectiveClientRenderState());
    }

    public void applyNetworkBinding(long networkId, long rackId, boolean anchorHost) {
        if (this.networkId == networkId && this.rackId == rackId && this.anchorHost == anchorHost) {
            return;
        }
        this.networkId = networkId;
        this.rackId = rackId;
        this.anchorHost = anchorHost;
        setChanged();
        syncToClients(Block.UPDATE_ALL);
    }

    private byte[] computeBezelKindsByBaseU() {
        byte[] kinds = new byte[CoreConstants.RACK_UNITS];
        for (int baseU = 0; baseU < CoreConstants.RACK_UNITS; baseU++) {
            ItemStack stack = this.modulesByBaseU[baseU];
            if (!stack.isEmpty()) {
                ServerHardwareComponent hw = stack.get(ModDataComponents.SERVER_HARDWARE.get());
                if (hw != null) {
                    kinds[baseU] = BezelCatalog.kindOf(hw.bezelId());
                }
            }
        }
        return kinds;
    }

    private RackRenderState decorateWithBezels(RackRenderState rs) {
        return (rs == null) ? RackRenderState.EMPTY : rs.withBezelKinds(computeBezelKindsByBaseU());
    }

    /**
     * Updates the visual {@link RackRenderState} from runtime telemetry (both {@code HOST} and
     * {@code FOLLOWER} racks) and pushes a client chunk-mesh rebuild only on real visible changes.
     */
    public void setRenderStateFromRuntime(RackRenderState nextState) {
        RackRenderState normalized = decorateWithBezels(
                (nextState == null) ? RackRenderState.EMPTY : nextState.withoutAnimating()
        );
        if (Objects.equals(this.renderState, normalized)) {
            return;
        }
        this.renderState = normalized;
        this.animMode = ANIM_NONE;
        this.animSlot = null;
        setChanged();
        syncToClients(Block.UPDATE_ALL);
    }

    private void commitRenderStateWithAnimation(
            RackRenderState nextState,
            byte mode,
            RackRenderState.@Nullable SlotVisual slotVisual
    ) {
        byte[] bezelKinds = computeBezelKindsByBaseU();
        RackRenderState base = (nextState == null) ? RackRenderState.EMPTY : nextState.withoutAnimating();
        this.renderState = base.withBezelKinds(bezelKinds);
        if (mode != ANIM_NONE && slotVisual != null) {
            int bU = slotVisual.baseU();
            byte bezelKind = (mode == ANIM_EXTRACT)
                    ? slotVisual.bezelKind()
                    : ((bU >= 0 && bU < bezelKinds.length) ? bezelKinds[bU] : BezelCatalog.NONE);
            this.animNonce++;
            this.animMode = mode;
            this.animSlot = slotVisual.withBezelKind(bezelKind);
        } else {
            this.animMode = ANIM_NONE;
            this.animSlot = null;
        }
        setChanged();
        syncToClients(Block.UPDATE_ALL);
    }

    public int findBaseUAt(int targetU) {
        if (targetU < 0 || targetU >= CoreConstants.RACK_UNITS) {
            return -1;
        }
        for (int baseU = 0; baseU < CoreConstants.RACK_UNITS; baseU++) {
            int h = this.heightByBaseU[baseU];
            if (h > 0 && targetU >= baseU && targetU < baseU + h) {
                return baseU;
            }
        }
        return -1;
    }

    public boolean hasModuleAt(int targetU) {
        return findBaseUAt(targetU) >= 0;
    }

    public int getKvmDeployedMask() {
        return this.kvmDeployedMask;
    }

    public boolean isKvmModuleAt(int targetU) {
        int baseU = findBaseUAt(targetU);
        if (baseU < 0) {
            return false;
        }
        ItemStack stack = this.modulesByBaseU[baseU];
        if (!stack.isEmpty() && stack.is(de.mts.beyondstorage.neoforge.registry.ModItems.RACK_TERMINAL.get())) {
            return true;
        }
        for (RackRenderState.SlotVisual slot : this.renderState.slots()) {
            if (slot.baseU() == baseU && slot.moduleKind() == RackModuleKind.TERMINAL) {
                return true;
            }
        }
        return false;
    }

    public boolean isRouterModuleAt(int targetU) {
        int baseU = findBaseUAt(targetU);
        if (baseU < 0) {
            return false;
        }
        ItemStack stack = this.modulesByBaseU[baseU];
        if (!stack.isEmpty() && stack.is(de.mts.beyondstorage.neoforge.registry.ModItems.ROUTER_MODULE.get())) {
            return true;
        }
        for (RackRenderState.SlotVisual slot : this.renderState.slots()) {
            if (slot.baseU() == baseU && slot.moduleKind() == RackModuleKind.ROUTER) {
                return true;
            }
        }
        return false;
    }

    public long getModuleIdAt(int targetU) {
        int baseU = findBaseUAt(targetU);
        if (baseU < 0) {
            return 0L;
        }
        long existing = this.moduleIdsByBaseU[baseU];
        if (existing > 0L) {
            return existing;
        }
        if (this.level != null && !this.level.isClientSide()) {
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime != null) {
                long allocated = runtime.allocateModuleId();
                if (allocated > 0L) {
                    this.moduleIdsByBaseU[baseU] = allocated;
                    setChanged();
                    return allocated;
                }
            }
        }
        return 0L;
    }

    public boolean isKvmDeployedAtBaseU(int baseU) {
        return baseU >= 0 && baseU < CoreConstants.RACK_UNITS && (this.kvmDeployedMask & (1 << baseU)) != 0;
    }

    public void setKvmDeployed(ServerLevel serverLevel, int baseU, boolean deployed) {
        if (baseU < 0 || baseU >= CoreConstants.RACK_UNITS || !isKvmModuleAt(baseU)) {
            return;
        }
        int nextMask = deployed ? (this.kvmDeployedMask | (1 << baseU)) : (this.kvmDeployedMask & ~(1 << baseU));
        if (nextMask == this.kvmDeployedMask) {
            return;
        }
        this.kvmDeployedMask = nextMask;
        RackRenderState.SlotVisual slotVisual = this.renderState.findSlotAtU(baseU);
        if (slotVisual == null) {
            slotVisual = new RackRenderState.SlotVisual(
                    baseU, 1, RackModuleKind.TERMINAL, de.mts.beyondstorage.core.rack.ServerFrontVariant.NONE,
                    RackRenderState.SWITCH_NONE, 0xFF06B6D4,
                    this.renderState.powered() ? RackRenderState.LED_CYAN : RackRenderState.LED_OFF,
                    0.0f
            );
        }
        RackRenderState nextState = this.renderState.withKvmDeployedMask(nextMask);
        commitRenderStateWithAnimation(nextState, deployed ? ANIM_KVM_DEPLOY : ANIM_KVM_RETRACT, slotVisual);
    }

    public Identifier[] exportItemIdsByBaseU() {
        Identifier[] ids = new Identifier[CoreConstants.RACK_UNITS];
        for (int baseU = 0; baseU < CoreConstants.RACK_UNITS; baseU++) {
            ItemStack s = this.modulesByBaseU[baseU];
            if (!s.isEmpty()) {
                ids[baseU] = BuiltInRegistries.ITEM.getKey(s.getItem());
            }
        }
        return ids;
    }

    public int[] exportHeightsByBaseU() {
        return this.heightByBaseU.clone();
    }

    public RackDirectInteractionService.@Nullable ModuleData[] exportModuleDataArray() {
        RackDirectInteractionService.ModuleData[] arr =
                new RackDirectInteractionService.ModuleData[CoreConstants.RACK_UNITS];
        for (int baseU = 0; baseU < CoreConstants.RACK_UNITS; baseU++) {
            ItemStack s = this.modulesByBaseU[baseU];
            if (!s.isEmpty()) {
                arr[baseU] = toModuleData(s);
            }
        }
        return arr;
    }

    private static RackDirectInteractionService.ModuleData toModuleData(ItemStack stack) {
        Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        ServerHardwareComponent hw = stack.get(ModDataComponents.SERVER_HARDWARE.get());
        Long stored = stack.get(ModDataComponents.ENERGY_STORED.get());
        return new RackDirectInteractionService.ModuleData(itemId, hw, stored == null ? 0L : Math.max(0L, stored));
    }

    private static ItemStack applyModuleData(ItemStack baseCopy, RackDirectInteractionService.ModuleData data) {
        if (data.serverHardware() != null) {
            baseCopy.set(ModDataComponents.SERVER_HARDWARE.get(), data.serverHardware());
        }
        if (data.energyStoredFe() > 0L || baseCopy.has(ModDataComponents.ENERGY_STORED.get())) {
            baseCopy.set(ModDataComponents.ENERGY_STORED.get(), Math.max(0L, data.energyStoredFe()));
        }
        return baseCopy;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (this.level instanceof ServerLevel serverLevel) {
            registerWithRuntime(serverLevel);
        }
    }

    /**
     * Registers this rack (and any modules restored from {@code rack_contents}) with the active
     * {@link BeyondStorageRuntimeManager}. Handles both chunk reloads ({@code onLoad}) and
     * pre-filled placements where {@code onLoad} runs before {@code applyImplicitComponents}.
     */
    public void registerWithRuntime(ServerLevel serverLevel) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return;
        }
        NodePos gPos = NodePos.of(serverLevel.dimension(), this.worldPosition);
        HardwareLookup lookup = HardwareLookup.fromRegistry(serverLevel.registryAccess());
        ScalingSnapshot scaling = ScalingSnapshot.fromServerConfig();
        Direction facing = getBlockState().getValue(ServerRackBlock.FACING);
        net.minecraft.world.level.block.Block backBlock = serverLevel.getBlockState(this.worldPosition.relative(facing.getOpposite())).getBlock();
        CoolingTowerBlock tower = (backBlock instanceof CoolingTowerBlock ctb) ? ctb : null;

        RackRenderState[] updatedRenderState = {RackRenderState.EMPTY};
        runtime.runExclusiveBarrier(topo -> {
            Long existingRackId = topo.getRackIdAt(gPos);
            if (existingRackId != null) {
                ManagedNetwork existingNet = topo.getNetworkAt(gPos);
                if (existingNet != null) {
                    RackState existingRack = existingNet.getState().getRack(existingRackId);
                    if (existingRack != null && existingRack.getOccupiedMask() == 0 && this.occupiedMask != 0) {
                        long restoredUpsFe = populateRackStateFromLocal(existingRack, lookup, scaling, topo);
                        topo.mountRackPartitions(existingRack, existingNet.getState().getStoragePool());
                        if (restoredUpsFe > 0L) {
                            long prev = existingNet.getState().getPowerGrid().getStoredFe();
                            existingNet.getState().forceRefreshTopology();
                            existingNet.getState().getPowerGrid().setStoredFe(prev + restoredUpsFe);
                        }
                        topo.recomputeLinkPortsAndNotify(existingNet);
                    }
                    if (existingRack != null && tower != null) {
                        existingRack.setCoolingTowerProfile(
                                true, true,
                                tower.getAirCoolingHu(), tower.getFluidCoolingHu(),
                                tower.getCoolantBatchMb(), tower.getFePerTick()
                        );
                    }
                    this.networkId = existingNet.getNetworkId();
                    this.rackId = existingRackId;
                    this.anchorHost = (existingRackId == existingNet.getState().getAnchorRackId());
                    updatedRenderState[0] = RackDirectInteractionService.buildRackRenderState(
                            existingNet, existingRack, exportModuleDataArray(), this.heightByBaseU, this.kvmDeployedMask
                    );
                }
                return;
            }
            long assignedRackId = (this.rackId > 0L) ? this.rackId : topo.allocateRackId();
            RackState rackState = new RackState(assignedRackId);
            if (tower != null) {
                rackState.setCoolingTowerProfile(
                        true, true,
                        tower.getAirCoolingHu(), tower.getFluidCoolingHu(),
                        tower.getCoolantBatchMb(), tower.getFePerTick()
                );
            } else {
                rackState.setHasCoolingTower(false);
                rackState.setCoolantModeRequested(false);
            }

            long restoredUpsFe = populateRackStateFromLocal(rackState, lookup, scaling, topo);
            rebuildOccupiedMask();
            this.rackId = assignedRackId;
            ManagedNetwork net = topo.onNodePlaced(gPos, true, rackState, runtime.getWorldAccess());
            if (restoredUpsFe > 0L) {
                long prev = net.getState().getPowerGrid().getStoredFe();
                net.getState().forceRefreshTopology();
                net.getState().getPowerGrid().setStoredFe(prev + restoredUpsFe);
                net.refreshCachedPowerHints();
            }
            updatedRenderState[0] = RackDirectInteractionService.buildRackRenderState(
                    net, rackState, exportModuleDataArray(), this.heightByBaseU, this.kvmDeployedMask
            );
        });
        this.renderState = decorateWithBezels(updatedRenderState[0]);
        this.animMode = ANIM_NONE;
        this.animSlot = null;
        setChanged();
        syncToClients(Block.UPDATE_ALL);
    }

    private long populateRackStateFromLocal(
            RackState rackState,
            HardwareLookup lookup,
            ScalingSnapshot scaling,
            NetworkTopologyService topo
    ) {
        long restoredUpsFe = 0L;
        Set<Long> claimedInCurrentRack = new HashSet<>();
        for (int baseU = 0; baseU < CoreConstants.RACK_UNITS; baseU++) {
            ItemStack stack = this.modulesByBaseU[baseU];
            if (stack.isEmpty()) {
                continue;
            }
            long moduleId = (this.moduleIdsByBaseU[baseU] > 0L)
                    ? this.moduleIdsByBaseU[baseU]
                    : topo.allocateModuleId();
            this.moduleIdsByBaseU[baseU] = moduleId;

            RackDirectInteractionService.ModuleData[] storedOut = new RackDirectInteractionService.ModuleData[1];
            RackModuleSpec spec = RackDirectInteractionService.buildSpecAndEnsurePartitions(
                    toModuleData(stack), moduleId, lookup, scaling, topo, claimedInCurrentRack, storedOut, null
            );
            if (spec != null) {
                if (storedOut[0] != null) {
                    applyModuleData(stack, storedOut[0]);
                }
                rackState.place(baseU, spec);
                this.heightByBaseU[baseU] = spec.getHeightU();
                if (spec.getKind() == RackModuleKind.POWER) {
                    Long stored = stack.get(ModDataComponents.ENERGY_STORED.get());
                    if (stored != null && stored > 0L) {
                        restoredUpsFe += Math.min(stored, spec.getEnergyCapacityFe());
                    }
                }
            }
        }
        rebuildOccupiedMask();
        return restoredUpsFe;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.beyondstorage.server_rack");
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new ServerRackMenu(containerId, playerInventory, this);
    }

    public ItemStack peekModuleAt(int targetU) {
        int baseU = findBaseUAt(targetU);
        if (baseU < 0) {
            return ItemStack.EMPTY;
        }
        return this.modulesByBaseU[baseU].copy();
    }

    public RackTelemetryPayload buildUiTelemetryPayload(ServerLevel serverLevel) {
        HardwareLookup lookup = HardwareLookup.fromRegistry(serverLevel.registryAccess());
        ScalingSnapshot scaling = ScalingSnapshot.fromServerConfig();
        LocalModuleAccessor accessor = new LocalModuleAccessor() {
            @Override
            public ItemStack getStackAtBaseU(int baseU) {
                return (baseU >= 0 && baseU < CoreConstants.RACK_UNITS)
                        ? ServerRackBlockEntity.this.modulesByBaseU[baseU]
                        : ItemStack.EMPTY;
            }

            @Override
            public int getHeightAtBaseU(int baseU) {
                return (baseU >= 0 && baseU < CoreConstants.RACK_UNITS)
                        ? ServerRackBlockEntity.this.heightByBaseU[baseU]
                        : 0;
            }
        };
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return new RackTelemetryPayload(
                    this.worldPosition, 0L, this.rackId, false, this.occupiedMask, false, false,
                    0, 0, 0, 0, 0, false, (byte) 0, 100, List.of(),
                    0, 0, 0, 0, 0, 0, 0L, 0L, 0L, 0L, 0L, 0L, false, 0L, 0L, 0L, 0L, 0L
            );
        }
        return runtime.buildRackTelemetryPayload(
                NodePos.of(serverLevel.dimension(), this.worldPosition),
                this.rackId,
                this.worldPosition,
                accessor,
                lookup,
                scaling
        );
    }

    /**
     * Direct front-face insertion using nearest-fit around {@code targetU}.
     *
     * <p>Creative mode rule: {@code heldStack} is not decremented; instead a single copy is inserted
     * and any already-assigned server {@code partitionId} is cloned to a fresh empty partition so
     * two racks can never alias the same {@code StoragePartition}.
     */
    public boolean tryInsertModule(ServerLevel serverLevel, Player player, ItemStack heldStack, int targetU) {
        return tryInsertModuleFromMenu(
                serverLevel, player, heldStack, targetU, true, !player.getAbilities().instabuild, true
        );
    }

    public boolean tryInsertModuleFromMenu(
            ServerLevel serverLevel,
            Player player,
            ItemStack sourceStack,
            int targetU,
            boolean useNearestFit,
            boolean consumeOne,
            boolean sendOverlayFeedback
    ) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null || sourceStack.isEmpty()) {
            return false;
        }
        HardwareLookup lookup = HardwareLookup.fromRegistry(serverLevel.registryAccess());
        ScalingSnapshot scaling = ScalingSnapshot.fromServerConfig();
        ItemStack moduleCopy = sourceStack.copyWithCount(1);
        RackDirectInteractionService.ModuleData incoming = toModuleData(moduleCopy);
        NodePos gPos = NodePos.of(serverLevel.dimension(), this.worldPosition);

        RackDirectInteractionService.InsertOutcome[] outHolder = new RackDirectInteractionService.InsertOutcome[1];
        RackRenderState[] nextRenderHolder = new RackRenderState[1];

        runtime.runExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(gPos);
            Long rId = topo.getRackIdAt(gPos);
            if (net == null || rId == null) {
                outHolder[0] = RackDirectInteractionService.InsertOutcome.fail("beyondstorage.ui.rack.msg_offline", 0);
                return;
            }
            RackState rack = net.getState().getRack(rId);
            if (rack == null) {
                outHolder[0] = RackDirectInteractionService.InsertOutcome.fail("beyondstorage.ui.rack.msg_offline", 0);
                return;
            }

            RackDirectInteractionService.ModuleData[] localData = exportModuleDataArray();
            RackDirectInteractionService.InsertOutcome outcome = RackDirectInteractionService.insertModule(
                    topo, net, rack, incoming, targetU, useNearestFit,
                    lookup, scaling, localData, this.heightByBaseU, this.moduleIdsByBaseU
            );
            outHolder[0] = outcome;
            if (outcome.success() && outcome.storedModuleData() != null) {
                this.modulesByBaseU[outcome.placedBaseU()] = applyModuleData(moduleCopy, outcome.storedModuleData());
                this.kvmDeployedMask &= ~(1 << outcome.placedBaseU());
                rebuildOccupiedMask();
                nextRenderHolder[0] = RackDirectInteractionService.buildRackRenderState(
                        net, rack, exportModuleDataArray(), this.heightByBaseU, this.kvmDeployedMask
                );
            }
        });

        RackDirectInteractionService.InsertOutcome outcome = outHolder[0];
        if (outcome == null || !outcome.success()) {
            if (sendOverlayFeedback && outcome != null && outcome.errorKey() != null) {
                Component msg = outcome.errorHeightArg() > 0
                        ? Component.translatable(outcome.errorKey(), outcome.errorHeightArg())
                        : Component.translatable(outcome.errorKey(), incoming.itemId().toString());
                player.sendOverlayMessage(msg.copy().withStyle(ChatFormatting.RED));
            }
            return false;
        }

        if (consumeOne) {
            sourceStack.shrink(1);
        }
        commitRenderStateWithAnimation(nextRenderHolder[0], ANIM_INSERT, outcome.visual());
        if (sendOverlayFeedback) {
            String span = outcome.heightU() > 1
                    ? "U" + outcome.placedBaseU() + "–U" + (outcome.placedBaseU() + outcome.heightU() - 1)
                    : "U" + outcome.placedBaseU();
            player.sendOverlayMessage(Component.translatable(
                    "beyondstorage.ui.rack.msg_installed",
                    moduleCopy.getHoverName(),
                    span
            ).withStyle(ChatFormatting.GREEN));
        }
        return true;
    }

    /**
     * Extracts the module occupying any U row of {@code targetU} for {@link ServerRackMenu}
     * without touching player inventory or sending actionbar text.
     */
    public ItemStack extractModuleStackAt(ServerLevel serverLevel, int targetU) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return ItemStack.EMPTY;
        }
        int localBase = findBaseUAt(targetU);
        if (localBase < 0) {
            return ItemStack.EMPTY;
        }

        NodePos gPos = NodePos.of(serverLevel.dimension(), this.worldPosition);
        RackDirectInteractionService.ExtractOutcome[] outHolder = new RackDirectInteractionService.ExtractOutcome[1];
        ItemStack[] stackHolder = {ItemStack.EMPTY};
        RackRenderState[] nextRenderHolder = new RackRenderState[1];

        runtime.runExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(gPos);
            Long rId = topo.getRackIdAt(gPos);
            if (net == null || rId == null) {
                return;
            }
            RackState rack = net.getState().getRack(rId);
            if (rack == null) {
                return;
            }

            RackDirectInteractionService.ModuleData[] localData = exportModuleDataArray();
            ItemStack prevStack = this.modulesByBaseU[localBase].copy();
            RackDirectInteractionService.ExtractOutcome outcome = RackDirectInteractionService.extractModuleAt(
                    topo, net, rack, targetU, localData, this.heightByBaseU, this.moduleIdsByBaseU
            );
            outHolder[0] = outcome;
            if (outcome.success() && outcome.extractedModuleData() != null) {
                this.modulesByBaseU[outcome.removedBaseU()] = ItemStack.EMPTY;
                this.kvmDeployedMask &= ~(1 << outcome.removedBaseU());
                rebuildOccupiedMask();
                stackHolder[0] = applyModuleData(prevStack, outcome.extractedModuleData());
                nextRenderHolder[0] = RackDirectInteractionService.buildRackRenderState(
                        net, rack, exportModuleDataArray(), this.heightByBaseU, this.kvmDeployedMask
                );
            }
        });

        RackDirectInteractionService.ExtractOutcome outcome = outHolder[0];
        if (outcome == null || !outcome.success() || stackHolder[0].isEmpty()) {
            return ItemStack.EMPTY;
        }
        RackRenderState.SlotVisual animVisual = outcome.removedVisual();
        if (animVisual != null
                && outcome.extractedModuleData() != null
                && outcome.extractedModuleData().serverHardware() != null) {
            animVisual = animVisual.withBezelKind(
                    BezelCatalog.kindOf(outcome.extractedModuleData().serverHardware().bezelId())
            );
        }
        commitRenderStateWithAnimation(nextRenderHolder[0], ANIM_EXTRACT, animVisual);
        return stackHolder[0];
    }

    /**
     * Diegetic front-face cosmetic bezel mounting/swapping on an installed server.
     */
    public boolean tryMountBezel(ServerLevel serverLevel, Player player, ItemStack heldStack, int targetU) {
        int baseU = findBaseUAt(targetU);
        if (baseU < 0) {
            return false;
        }
        ItemStack targetStack = this.modulesByBaseU[baseU];
        if (targetStack.isEmpty()) {
            return false;
        }
        Identifier targetId = BuiltInRegistries.ITEM.getKey(targetStack.getItem());
        ServerHardwareComponent hw = targetStack.get(ModDataComponents.SERVER_HARDWARE.get());
        boolean isServer = ServerBenchEngine.isAssembledServerItemId(targetId) && hw != null;
        Identifier heldId = BuiltInRegistries.ITEM.getKey(heldStack.getItem());
        boolean creative = player.getAbilities().instabuild;

        RackBezelLogic.Result result = RackBezelLogic.evaluate(
                isServer,
                isServer ? hw.bezelId().orElse(null) : null,
                heldId,
                creative
        );

        switch (result.outcome()) {
            case NOT_A_SERVER -> {
                player.sendOverlayMessage(
                        Component.translatable("beyondstorage.ui.rack.msg_bezel_not_server")
                                .withStyle(ChatFormatting.RED)
                );
                return false;
            }
            case NO_OP_IDENTICAL -> {
                player.sendOverlayMessage(
                        Component.translatable("beyondstorage.ui.rack.msg_bezel_identical")
                                .withStyle(ChatFormatting.YELLOW)
                );
                return false;
            }
            case MOUNTED, SWAPPED -> {
                if (hw == null || result.newBezel() == null) {
                    return false;
                }
                Component heldName = heldStack.getHoverName().copy();
                targetStack.set(
                        ModDataComponents.SERVER_HARDWARE.get(),
                        hw.withBezel(Optional.of(result.newBezel()))
                );
                if (result.consumeHeld()) {
                    heldStack.shrink(1);
                }

                Component oldName = null;
                if (result.returnedBezel() != null) {
                    oldName = Component.literal(result.returnedBezel().getPath());
                    Item oldItem = BuiltInRegistries.ITEM.getValue(result.returnedBezel());
                    if (oldItem != null && oldItem != Items.AIR) {
                        ItemStack oldStack = new ItemStack(oldItem);
                        oldName = oldStack.getHoverName().copy();
                        if (!creative && !player.getInventory().add(oldStack)) {
                            Direction facing = getBlockState().getValue(ServerRackBlock.FACING);
                            BlockPos front = this.worldPosition.relative(facing);
                            Block.popResource(serverLevel, front, oldStack);
                        }
                    }
                }

                int heightU = Math.max(1, this.heightByBaseU[baseU]);
                String span = heightU > 1
                        ? "U" + baseU + "–U" + (baseU + heightU - 1)
                        : "U" + baseU;
                if (result.outcome() == RackBezelLogic.Outcome.MOUNTED) {
                    player.sendOverlayMessage(
                            Component.translatable("beyondstorage.ui.rack.msg_bezel_mounted", heldName, span)
                                    .withStyle(ChatFormatting.GREEN)
                    );
                } else {
                    player.sendOverlayMessage(
                            Component.translatable(
                                            "beyondstorage.ui.rack.msg_bezel_swapped",
                                            oldName != null ? oldName : Component.empty(),
                                            heldName
                                    )
                                    .withStyle(ChatFormatting.AQUA)
                    );
                }

                serverLevel.playSound(
                        null,
                        this.worldPosition,
                        SoundEvents.IRON_TRAPDOOR_CLOSE,
                        SoundSource.BLOCKS,
                        0.4f,
                        1.35f
                );
                this.renderState = decorateWithBezels(this.renderState);
                this.animMode = ANIM_NONE;
                this.animSlot = null;
                setChanged();
                syncToClients(Block.UPDATE_ALL);
                return true;
            }
        }
        return false;
    }

    /**
     * Diegetic Shift+Right-Click extraction: places the extracted module directly into the
     * player's empty main hand (falling back to inventory, then dropping in front of the rack).
     */
    public ItemStack tryExtractModuleToHand(ServerLevel serverLevel, Player player, int targetU) {
        ItemStack extracted = extractModuleStackAt(serverLevel, targetU);
        if (extracted.isEmpty()) {
            return ItemStack.EMPTY;
        }
        if (player.getMainHandItem().isEmpty()) {
            player.setItemInHand(InteractionHand.MAIN_HAND, extracted.copy());
        } else if (!player.getInventory().add(extracted.copy())) {
            Direction facing = getBlockState().getValue(ServerRackBlock.FACING);
            BlockPos front = this.worldPosition.relative(facing);
            Block.popResource(serverLevel, front, extracted.copy());
        }
        player.sendOverlayMessage(Component.translatable(
                "beyondstorage.ui.rack.msg_extracted",
                extracted.getHoverName()
        ).withStyle(ChatFormatting.YELLOW));
        return extracted;
    }

    /**
     * Legacy helper delegating to {@link #tryExtractModuleToHand}.
     */
    public ItemStack tryExtractModuleAt(ServerLevel serverLevel, Player player, int targetU) {
        return tryExtractModuleToHand(serverLevel, player, targetU);
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (this.level instanceof ServerLevel serverLevel) {
            prepareForBlockBreak(serverLevel);
        }
    }

    /**
     * Snapshots proportional UPS charge onto installed {@code power_module_*} stacks (while leaving
     * {@link #modulesByBaseU} intact for {@link #collectImplicitComponents}) and detaches the rack
     * from {@link BeyondStorageRuntimeManager} (triggering unmount + anchor failover + split).
     */
    public void prepareForBlockBreak(ServerLevel serverLevel) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return;
        }
        NodePos gPos = NodePos.of(serverLevel.dimension(), this.worldPosition);
        runtime.runExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(gPos);
            Long rId = topo.getRackIdAt(gPos);
            if (net != null && rId != null) {
                RackState rack = net.getState().getRack(rId);
                if (rack != null) {
                    net.getState().forceRefreshTopology();
                    long totalCap = net.getState().getTotalUpsCapacityFe();
                    long remainingStored = net.getState().getPowerGrid().getStoredFe();
                    if (totalCap > 0L && remainingStored > 0L) {
                        for (int baseU = 0; baseU < CoreConstants.RACK_UNITS; baseU++) {
                            RackModuleSpec spec = rack.getModuleAtBaseU(baseU);
                            if (spec != null && spec.getKind() == RackModuleKind.POWER
                                    && spec.getEnergyCapacityFe() > 0L
                                    && !this.modulesByBaseU[baseU].isEmpty()) {
                                long share = Math.min(remainingStored, Math.min(
                                        spec.getEnergyCapacityFe(),
                                        (long) Math.floor((double) remainingStored
                                                * ((double) spec.getEnergyCapacityFe() / (double) totalCap))
                                ));
                                this.modulesByBaseU[baseU].set(ModDataComponents.ENERGY_STORED.get(), share);
                                remainingStored -= share;
                                totalCap -= spec.getEnergyCapacityFe();
                            }
                        }
                        net.getState().getPowerGrid().setStoredFe(remainingStored);
                    }
                }
            }
            topo.onRackRemoved(gPos, runtime.getWorldAccess());
        });
    }

    public RackContentsComponent buildRackContentsComponent() {
        List<RackContentsComponent.RackSlotEntry> entries = new ArrayList<>();
        for (int baseU = 0; baseU < CoreConstants.RACK_UNITS; baseU++) {
            ItemStack stack = this.modulesByBaseU[baseU];
            int height = this.heightByBaseU[baseU];
            if (!stack.isEmpty() && height > 0) {
                entries.add(new RackContentsComponent.RackSlotEntry(
                        baseU, height, ItemStackTemplate.fromNonEmptyStack(stack)
                ));
            }
        }
        return entries.isEmpty() ? RackContentsComponent.EMPTY : new RackContentsComponent(entries);
    }

    private void applyRackContents(RackContentsComponent contents) {
        Arrays.fill(this.modulesByBaseU, ItemStack.EMPTY);
        Arrays.fill(this.heightByBaseU, 0);
        this.kvmDeployedMask = 0;
        if (contents != null) {
            for (RackContentsComponent.RackSlotEntry entry : contents.entries()) {
                this.modulesByBaseU[entry.baseU()] = entry.moduleItem().create();
                this.heightByBaseU[entry.baseU()] = entry.heightU();
            }
        }
        rebuildOccupiedMask();
    }

    private void rebuildOccupiedMask() {
        int mask = 0;
        for (int baseU = 0; baseU < CoreConstants.RACK_UNITS; baseU++) {
            int h = this.heightByBaseU[baseU];
            if (h > 0 && !this.modulesByBaseU[baseU].isEmpty()) {
                mask |= RackState.spanMask(baseU, h);
            }
        }
        this.occupiedMask = mask;
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        RackContentsComponent contents = buildRackContentsComponent();
        if (!contents.entries().isEmpty()) {
            components.set(ModDataComponents.RACK_CONTENTS.get(), contents);
        }
    }

    @Override
    protected void applyImplicitComponents(DataComponentGetter componentInput) {
        super.applyImplicitComponents(componentInput);
        RackContentsComponent contents = componentInput.get(ModDataComponents.RACK_CONTENTS.get());
        if (contents != null) {
            applyRackContents(contents);
        }
    }

    @Override
    @Deprecated
    public void removeComponentsFromTag(ValueOutput output) {
        super.removeComponentsFromTag(output);
        output.discard("rack_contents");
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putLong("network_id", this.networkId);
        output.putLong("rack_id", this.rackId);
        output.putBoolean("anchor_host", this.anchorHost);
        output.putInt("kvm_deployed_mask", this.kvmDeployedMask);
        output.store("rack_contents", RackContentsComponent.CODEC, buildRackContentsComponent());
        output.store("render_state", RackRenderState.CODEC, this.renderState.withoutAnimating());
        List<Long> ids = new ArrayList<>(CoreConstants.RACK_UNITS);
        for (long id : this.moduleIdsByBaseU) {
            ids.add(id);
        }
        output.store("module_ids", Codec.LONG.listOf(), ids);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.networkId = input.getLongOr("network_id", 0L);
        this.rackId = input.getLongOr("rack_id", 0L);
        this.anchorHost = input.getBooleanOr("anchor_host", false);
        input.read("rack_contents", RackContentsComponent.CODEC).ifPresent(this::applyRackContents);
        this.kvmDeployedMask = input.getIntOr("kvm_deployed_mask", 0);
        input.read("render_state", RackRenderState.CODEC).ifPresent(rs -> this.renderState = rs.withoutAnimating());
        Arrays.fill(this.moduleIdsByBaseU, 0L);
        input.read("module_ids", Codec.LONG.listOf()).ifPresent(list -> {
            int n = Math.min(list.size(), CoreConstants.RACK_UNITS);
            for (int i = 0; i < n; i++) {
                this.moduleIdsByBaseU[i] = list.get(i);
            }
        });
        // Transient animation payload (present in network update packets only).
        this.animNonce = input.getIntOr("anim_nonce", this.animNonce);
        this.animMode = input.getByteOr("anim_mode", ANIM_NONE);
        this.animSlot = input.read("anim_slot", RackRenderState.SlotVisual.CODEC).orElse(null);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = saveCustomOnly(registries);
        if (this.animMode != ANIM_NONE && this.animSlot != null) {
            tag.putInt("anim_nonce", this.animNonce);
            tag.putByte("anim_mode", this.animMode);
            RackRenderState.SlotVisual.CODEC.encodeStart(NbtOps.INSTANCE, this.animSlot)
                    .result()
                    .ifPresent(nbt -> tag.put("anim_slot", nbt));
        }
        return tag;
    }

    @Override
    public void handleUpdateTag(ValueInput input) {
        loadAdditional(input);
        onClientSyncReceived();
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection net, ValueInput valueInput) {
        loadAdditional(valueInput);
        onClientSyncReceived();
    }

    private void onClientSyncReceived() {
        if (this.level == null || !this.level.isClientSide()) {
            return;
        }
        if (this.animNonce != this.lastSeenAnimNonce && this.animMode != ANIM_NONE && this.animSlot != null) {
            this.lastSeenAnimNonce = this.animNonce;
            this.clientAnimMode = this.animMode;
            this.clientAnimSlot = this.animSlot;
            this.clientAnimTicksRemaining = (this.animMode == ANIM_KVM_DEPLOY || this.animMode == ANIM_KVM_RETRACT)
                    ? KVM_ANIM_DURATION_TICKS
                    : ANIM_DURATION_TICKS;
            Consumer<ServerRackBlockEntity> registrar = clientAnimationRegistrar;
            if (registrar != null) {
                registrar.accept(this);
            }
        }
        requestModelDataUpdate();
        BlockState state = getBlockState();
        this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
    }

    private void syncToClients(int flags) {
        if (this.level != null && !this.level.isClientSide()) {
            BlockState state = getBlockState();
            this.level.sendBlockUpdated(this.worldPosition, state, state, flags);
        }
    }

    /**
     * NeoForge {@code 26.1.2} transactional {@link EnergyHandler} feeding external FE into the
     * network's atomic input buffer on root transaction commit only.
     */
    private final class RackEnergyHandler implements EnergyHandler {
        private int stagedInsert;
        private final InsertJournal journal = new InsertJournal();

        @Override
        public long getAmountAsLong() {
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime == null || ServerRackBlockEntity.this.networkId <= 0L) {
                return 0L;
            }
            return runtime.getCachedStoredFe(ServerRackBlockEntity.this.networkId);
        }

        @Override
        public long getCapacityAsLong() {
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime == null || ServerRackBlockEntity.this.networkId <= 0L) {
                return MIN_ENERGY_INTAKE_BUFFER;
            }
            long upsCap = runtime.getCachedUpsCapacityFe(ServerRackBlockEntity.this.networkId);
            return Math.max(MIN_ENERGY_INTAKE_BUFFER, upsCap);
        }

        @Override
        public int insert(int amount, TransactionContext transaction) {
            TransferPreconditions.checkNonNegative(amount);
            if (amount == 0 || ServerRackBlockEntity.this.networkId <= 0L) {
                return 0;
            }
            this.journal.updateSnapshots(transaction);
            long sum = (long) this.stagedInsert + (long) amount;
            this.stagedInsert = (sum > Integer.MAX_VALUE) ? Integer.MAX_VALUE : (int) sum;
            return amount;
        }

        @Override
        public int extract(int amount, TransactionContext transaction) {
            TransferPreconditions.checkNonNegative(amount);
            return 0;
        }

        private final class InsertJournal extends SnapshotJournal<Integer> {
            @Override
            protected Integer createSnapshot() {
                return RackEnergyHandler.this.stagedInsert;
            }

            @Override
            protected void revertToSnapshot(Integer snapshot) {
                RackEnergyHandler.this.stagedInsert = snapshot;
            }

            @Override
            protected void onRootCommit(Integer originalState) {
                int accepted = RackEnergyHandler.this.stagedInsert;
                RackEnergyHandler.this.stagedInsert = 0;
                if (accepted > 0) {
                    BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
                    if (runtime != null && ServerRackBlockEntity.this.networkId > 0L) {
                        runtime.addExternalFe(ServerRackBlockEntity.this.networkId, accepted);
                    }
                }
            }
        }
    }
}
