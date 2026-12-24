package de.mts.beyondstorage.neoforge.blockentity;

import com.mojang.serialization.Codec;
import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.rack.RackModuleKind;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.neoforge.block.CoolingTowerBlock;
import de.mts.beyondstorage.neoforge.block.ServerRackBlock;
import de.mts.beyondstorage.neoforge.component.RackContentsComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareCategory;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.hardware.HardwareProfileValidator;
import de.mts.beyondstorage.neoforge.hardware.HardwareValidationResult;
import de.mts.beyondstorage.neoforge.hardware.ResolvedServerProfile;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.hardware.ServerProfileBuilder;
import de.mts.beyondstorage.neoforge.menu.ServerRackMenu;
import de.mts.beyondstorage.neoforge.network.RackTelemetryPayload;
import de.mts.beyondstorage.neoforge.registry.ModBlockEntities;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.ManagedNetwork;
import de.mts.beyondstorage.neoforge.runtime.NetworkTopologyService;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Passive BlockEntity for {@link ServerRackBlock} with <strong>zero main-thread ticks</strong>
 * (no {@code getTicker}). Mirrors 16U physical module contents for client rendering and lossless
 * break/replace via {@code beyondstorage:rack_contents}, while all simulation lives off-thread in
 * {@link BeyondStorageRuntimeManager}.
 */
public class ServerRackBlockEntity extends BlockEntity implements MenuProvider {
    private static final long MIN_ENERGY_INTAKE_BUFFER = 1_000_000L;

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

    private final RackEnergyHandler energyHandler = new RackEnergyHandler();

    public ServerRackBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SERVER_RACK.get(), pos, state);
        Arrays.fill(this.modulesByBaseU, ItemStack.EMPTY);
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

    public void applyNetworkBinding(long networkId, long rackId, boolean anchorHost) {
        if (this.networkId == networkId && this.rackId == rackId && this.anchorHost == anchorHost) {
            return;
        }
        this.networkId = networkId;
        this.rackId = rackId;
        this.anchorHost = anchorHost;
        setChanged();
        syncToClients();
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
        boolean hasTower = serverLevel.getBlockState(this.worldPosition.relative(facing.getOpposite()))
                .getBlock() instanceof CoolingTowerBlock;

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
                    this.networkId = existingNet.getNetworkId();
                    this.rackId = existingRackId;
                    this.anchorHost = (existingRackId == existingNet.getState().getAnchorRackId());
                }
                return;
            }
            long assignedRackId = (this.rackId > 0L) ? this.rackId : topo.allocateRackId();
            RackState rackState = new RackState(assignedRackId);
            rackState.setHasCoolingTower(hasTower);
            rackState.setCoolantModeRequested(hasTower);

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
        });
        setChanged();
        syncToClients();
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

            RackModuleSpec spec = buildSpecAndEnsurePartitions(
                    stack, moduleId, lookup, scaling, topo, claimedInCurrentRack, null
            );
            if (spec != null) {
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
     * Attempts to install a {@code #beyondstorage:rack_modules} item at {@code targetU} (falling
     * back to first-fit when {@code targetU} collides), showing a single-line actionbar result.
     */
    public boolean tryInsertModule(ServerLevel serverLevel, Player player, ItemStack heldStack, int targetU) {
        return tryInsertModuleFromMenu(
                serverLevel, player, heldStack, targetU, true, !player.getAbilities().instabuild, true
        );
    }

    /**
     * Shared module insert implementation for both diegetic world clicks and {@link ServerRackMenu}.
     */
    public boolean tryInsertModuleFromMenu(
            ServerLevel serverLevel,
            Player player,
            ItemStack sourceStack,
            int targetU,
            boolean allowFirstFitFallback,
            boolean consumeOne,
            boolean sendOverlayFeedback
    ) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null || sourceStack.isEmpty()) {
            return false;
        }
        Identifier itemId = BuiltInRegistries.ITEM.getKey(sourceStack.getItem());
        HardwareLookup lookup = HardwareLookup.fromRegistry(serverLevel.registryAccess());
        ScalingSnapshot scaling = ScalingSnapshot.fromServerConfig();

        Optional<HardwareDefinition> defOpt = lookup.findByItem(itemId);
        int expectedHeight;
        if (defOpt.isPresent()) {
            expectedHeight = Math.max(1, defOpt.get().stats().heightU());
        } else {
            ServerHardwareComponent hw = sourceStack.get(ModDataComponents.SERVER_HARDWARE.get());
            if (hw == null) {
                if (sendOverlayFeedback) {
                    player.sendOverlayMessage(Component.translatable(
                            "beyondstorage.validation.missing_chassis", itemId.toString()).withStyle(ChatFormatting.RED));
                }
                return false;
            }
            HardwareValidationResult preview = HardwareProfileValidator.validate(hw, lookup, scaling);
            if (!preview.valid()) {
                if (sendOverlayFeedback) {
                    player.sendOverlayMessage(Component.translatable(preview.issues().getFirst().translationKey())
                            .withStyle(ChatFormatting.RED));
                }
                return false;
            }
            expectedHeight = preview.profile().orElseThrow().heightU();
        }

        ItemStack moduleCopy = sourceStack.copyWithCount(1);
        final int finalHeight = expectedHeight;
        final Component[] failMessage = new Component[1];
        final int[] placedAtU = {-1};

        NodePos gPos = NodePos.of(serverLevel.dimension(), this.worldPosition);
        Boolean success = runtime.withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(gPos);
            Long rId = topo.getRackIdAt(gPos);
            if (net == null || rId == null) {
                failMessage[0] = Component.translatable("beyondstorage.ui.rack.msg_offline");
                return false;
            }
            RackState rack = net.getState().getRack(rId);
            if (rack == null) {
                failMessage[0] = Component.translatable("beyondstorage.ui.rack.msg_offline");
                return false;
            }

            int baseU;
            if (rack.canPlace(targetU, finalHeight)) {
                baseU = targetU;
            } else if (allowFirstFitFallback) {
                baseU = rack.findFirstFit(finalHeight);
            } else {
                baseU = -1;
            }
            if (baseU < 0) {
                failMessage[0] = Component.translatable("beyondstorage.ui.rack.msg_no_space", finalHeight);
                return false;
            }

            long moduleId = topo.allocateModuleId();
            String[] specFail = new String[1];
            RackModuleSpec spec = buildSpecAndEnsurePartitions(
                    moduleCopy, moduleId, lookup, scaling, topo, new HashSet<>(), specFail
            );
            if (spec == null) {
                failMessage[0] = Component.literal(specFail[0] != null ? specFail[0] : "Invalid module");
                return false;
            }
            if (!rack.place(baseU, spec)) {
                failMessage[0] = Component.translatable("beyondstorage.ui.rack.msg_no_space", finalHeight);
                return false;
            }

            topo.mountRackPartitions(rack, net.getState().getStoragePool());
            if (spec.getKind() == RackModuleKind.POWER) {
                Long stored = moduleCopy.get(ModDataComponents.ENERGY_STORED.get());
                if (stored != null && stored > 0L) {
                    long prev = net.getState().getPowerGrid().getStoredFe();
                    net.getState().forceRefreshTopology();
                    net.getState().getPowerGrid().setStoredFe(prev + Math.min(stored, spec.getEnergyCapacityFe()));
                }
            }
            topo.recomputeLinkPortsAndNotify(net);

            this.modulesByBaseU[baseU] = moduleCopy;
            this.heightByBaseU[baseU] = spec.getHeightU();
            this.moduleIdsByBaseU[baseU] = moduleId;
            rebuildOccupiedMask();
            placedAtU[0] = baseU;
            return true;
        });

        if (!Boolean.TRUE.equals(success)) {
            if (sendOverlayFeedback && failMessage[0] != null) {
                player.sendOverlayMessage(failMessage[0].copy().withStyle(ChatFormatting.RED));
            }
            return false;
        }

        if (consumeOne) {
            sourceStack.shrink(1);
        }
        setChanged();
        syncToClients();
        if (sendOverlayFeedback) {
            String span = finalHeight > 1
                    ? "U" + placedAtU[0] + "–U" + (placedAtU[0] + finalHeight - 1)
                    : "U" + placedAtU[0];
            player.sendOverlayMessage(Component.translatable(
                    "beyondstorage.ui.rack.msg_installed",
                    moduleCopy.getHoverName(),
                    span
            ).withStyle(ChatFormatting.GREEN));
        }
        return true;
    }

    /**
     * Extracts the module occupying {@code targetU} for {@link ServerRackMenu} without touching
     * player inventory or sending actionbar text.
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
        ItemStack extracted = runtime.withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(gPos);
            Long rId = topo.getRackIdAt(gPos);
            if (net == null || rId == null) {
                return ItemStack.EMPTY;
            }
            RackState rack = net.getState().getRack(rId);
            if (rack == null) {
                return ItemStack.EMPTY;
            }
            RackModuleSpec spec = rack.getModuleAt(targetU);
            if (spec == null) {
                return ItemStack.EMPTY;
            }

            long shareFe = 0L;
            if (spec.getKind() == RackModuleKind.POWER && spec.getEnergyCapacityFe() > 0L) {
                net.getState().forceRefreshTopology();
                long totalCap = net.getState().getTotalUpsCapacityFe();
                long totalStored = net.getState().getPowerGrid().getStoredFe();
                if (totalCap > 0L && totalStored > 0L) {
                    shareFe = (long) Math.min(totalStored,
                            Math.min(spec.getEnergyCapacityFe(),
                                    Math.floor((double) totalStored * ((double) spec.getEnergyCapacityFe() / (double) totalCap))));
                    net.getState().getPowerGrid().setStoredFe(totalStored - shareFe);
                }
            }

            int baseU = rack.getBaseUAt(targetU);
            RackModuleSpec removed = rack.removeAt(targetU);
            if (removed == null) {
                return ItemStack.EMPTY;
            }

            // Unmount partitions without deleting their offloaded data from globalPartitions.
            for (long partId : removed.getPartitionIds()) {
                net.getState().getStoragePool().unmount(partId);
            }
            topo.recomputeLinkPortsAndNotify(net);

            ItemStack stack = this.modulesByBaseU[baseU].copy();
            if (removed.getKind() == RackModuleKind.POWER) {
                stack.set(ModDataComponents.ENERGY_STORED.get(), shareFe);
            }
            this.modulesByBaseU[baseU] = ItemStack.EMPTY;
            this.heightByBaseU[baseU] = 0;
            this.moduleIdsByBaseU[baseU] = 0L;
            rebuildOccupiedMask();
            return stack;
        });

        if (extracted == null || extracted.isEmpty()) {
            return ItemStack.EMPTY;
        }
        setChanged();
        syncToClients();
        return extracted;
    }

    /**
     * Diegetic world extraction (Shift+Right-Click with empty hand), giving the module to the
     * player and showing a single-line actionbar confirmation.
     */
    public ItemStack tryExtractModuleAt(ServerLevel serverLevel, Player player, int targetU) {
        ItemStack extracted = extractModuleStackAt(serverLevel, targetU);
        if (extracted.isEmpty()) {
            return ItemStack.EMPTY;
        }
        if (!player.getInventory().add(extracted.copy())) {
            player.drop(extracted.copy(), false);
        }
        player.sendOverlayMessage(Component.translatable(
                "beyondstorage.ui.rack.msg_extracted",
                extracted.getHoverName()
        ).withStyle(ChatFormatting.YELLOW));
        return extracted;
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

    private RackModuleSpec buildSpecAndEnsurePartitions(
            ItemStack moduleStack,
            long moduleId,
            HardwareLookup lookup,
            ScalingSnapshot scaling,
            NetworkTopologyService topo,
            Set<Long> claimedInCurrentRack,
            String @Nullable [] failMessageOut
    ) {
        Identifier itemId = BuiltInRegistries.ITEM.getKey(moduleStack.getItem());
        ServerHardwareComponent hw = moduleStack.get(ModDataComponents.SERVER_HARDWARE.get());
        if (hw != null) {
            // Allocate persistent partition IDs for new drives or Creative-cloned duplicate IDs.
            boolean updatedDrives = false;
            List<ServerHardwareComponent.DriveRef> nextDrives = new ArrayList<>(hw.drives().size());
            for (ServerHardwareComponent.DriveRef ref : hw.drives()) {
                long pid = ref.partitionId();
                boolean needsNew = (pid <= 0L)
                        || topo.isPartitionAssignedToAnyRack(pid)
                        || claimedInCurrentRack.contains(pid);
                if (needsNew) {
                    pid = topo.allocatePartitionId();
                    updatedDrives = true;
                }
                claimedInCurrentRack.add(pid);
                if (topo.getPartition(pid) == null) {
                    HardwareDefinition driveDef = lookup.findByItem(ref.driveItemId()).orElse(null);
                    byte kind = ResourceKind.ITEM;
                    long cap = 4_000L;
                    int idleHu = 1;
                    int maxHu = 2;
                    if (driveDef != null && driveDef.parsedCategory().orElse(null) == HardwareCategory.DRIVE) {
                        kind = "fluid".equals(driveDef.stats().driveKind().orElse("item"))
                                ? ResourceKind.FLUID
                                : ResourceKind.ITEM;
                        cap = Math.max(1L, Math.round((double) driveDef.stats().driveCapacity() * scaling.driveCapacityMultiplier()));
                        idleHu = Math.max(0, (int) Math.round((double) driveDef.stats().idleHeatHu() * scaling.heatGenerationMultiplier()));
                        maxHu = Math.max(idleHu, (int) Math.round((double) driveDef.stats().loadHeatHu() * scaling.heatGenerationMultiplier()));
                    }
                    topo.registerPartition(new StoragePartition(pid, kind, cap, idleHu, maxHu));
                }
                nextDrives.add(new ServerHardwareComponent.DriveRef(ref.driveItemId(), pid));
            }
            if (updatedDrives) {
                hw = new ServerHardwareComponent(
                        hw.chassisId(), hw.boardId(), hw.cpuOrBladeIds(),
                        hw.ramIds(), hw.gpuIds(), hw.cardIds(), nextDrives
                );
                moduleStack.set(ModDataComponents.SERVER_HARDWARE.get(), hw);
            }
            HardwareValidationResult res = HardwareProfileValidator.validate(hw, lookup, scaling);
            if (!res.valid()) {
                if (failMessageOut != null) {
                    failMessageOut[0] = "Ungültiger Server: " + res.issues().getFirst().translationKey();
                }
                return null;
            }
            ResolvedServerProfile profile = res.profile().orElseThrow();
            return profile.toRackModuleSpec(moduleId);
        }

        Optional<RackModuleSpec> simple = ServerProfileBuilder.buildSimpleRackModuleSpec(moduleId, itemId, lookup, scaling);
        if (simple.isEmpty() && failMessageOut != null) {
            failMessageOut[0] = "Keine Hardware-Definition für " + itemId;
        }
        return simple.orElse(null);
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
        output.store("rack_contents", RackContentsComponent.CODEC, buildRackContentsComponent());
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
        Arrays.fill(this.moduleIdsByBaseU, 0L);
        input.read("module_ids", Codec.LONG.listOf()).ifPresent(list -> {
            int n = Math.min(list.size(), CoreConstants.RACK_UNITS);
            for (int i = 0; i < n; i++) {
                this.moduleIdsByBaseU[i] = list.get(i);
            }
        });
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    private void syncToClients() {
        if (this.level != null && !this.level.isClientSide()) {
            BlockState state = getBlockState();
            this.level.sendBlockUpdated(this.worldPosition, state, state, Block.UPDATE_CLIENTS);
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
