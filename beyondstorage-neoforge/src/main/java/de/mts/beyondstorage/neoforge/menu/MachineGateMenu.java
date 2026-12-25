package de.mts.beyondstorage.neoforge.menu;

import de.mts.beyondstorage.neoforge.block.GateMode;
import de.mts.beyondstorage.neoforge.blockentity.MachineGateBlockEntity;
import de.mts.beyondstorage.neoforge.blockentity.NetworkCableBlockEntity;
import de.mts.beyondstorage.neoforge.network.MachineGateActionPayload;
import de.mts.beyondstorage.neoforge.network.MachineGateTelemetryPayload;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModMenus;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.LoadedGateEndpoint;
import de.mts.beyondstorage.neoforge.runtime.ManagedNetwork;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * Container menu for both cable-bus {@code machine_gate} attachments ({@code sideIndex 0..5}) and
 * legacy standalone {@code machine_gate} blocks ({@code sideIndex -1}). Provides 36 player inventory
 * slots, 5-tick pull-delta telemetry sync, mode/priority controls, and 9 phantom filter slots.
 */
public final class MachineGateMenu extends AbstractContainerMenu {
    public static final int IMAGE_WIDTH = 224;
    public static final int IMAGE_HEIGHT = 202;
    public static final int INV_LEFT_X = 31;
    public static final int INV_TOP_Y = 120;
    public static final int PLAYER_SLOT_COUNT = 36;
    public static final int MAIN_INV_END = 27;
    public static final int POLL_INTERVAL_TICKS = 5;

    private final BlockPos gatePos;
    private final byte sideIndex;
    private final @Nullable LoadedGateEndpoint endpoint;
    private final ContainerLevelAccess access;
    private final Player player;

    private int ticksSinceLastPoll;
    private boolean initialSent;
    private @Nullable MachineGateTelemetryPayload lastSentPayload;

    public MachineGateMenu(int containerId, Inventory playerInventory, LoadedGateEndpoint endpoint) {
        super(ModMenus.MACHINE_GATE.get(), containerId);
        this.endpoint = endpoint;
        this.gatePos = endpoint.getHostPos();
        this.sideIndex = endpoint.getSideIndex();
        this.player = playerInventory.player;
        ServerLevel sl = endpoint.getServerLevel();
        this.access = (sl != null)
                ? ContainerLevelAccess.create(sl, this.gatePos)
                : ContainerLevelAccess.NULL;
        addStandardInventorySlots(playerInventory, INV_LEFT_X, INV_TOP_Y);
    }

    public MachineGateMenu(int containerId, Inventory playerInventory, RegistryFriendlyByteBuf extraData) {
        super(ModMenus.MACHINE_GATE.get(), containerId);
        this.gatePos = extraData.readBlockPos();
        this.sideIndex = extraData.readByte();
        this.player = playerInventory.player;
        BlockEntity be = playerInventory.player.level().getBlockEntity(this.gatePos);
        if (this.sideIndex >= 0 && this.sideIndex < 6 && be instanceof NetworkCableBlockEntity cableBe) {
            this.endpoint = cableBe.getAttachment(Direction.from3DDataValue(this.sideIndex));
        } else if (be instanceof MachineGateBlockEntity gateBe) {
            this.endpoint = gateBe;
        } else {
            this.endpoint = null;
        }
        this.access = ContainerLevelAccess.NULL;
        addStandardInventorySlots(playerInventory, INV_LEFT_X, INV_TOP_Y);
    }

    public BlockPos getGatePos() {
        return this.gatePos;
    }

    public byte getSideIndex() {
        return this.sideIndex;
    }

    @Override
    public boolean stillValid(Player player) {
        if (this.endpoint != null && !this.endpoint.isEndpointValid()) {
            return false;
        }
        if (this.sideIndex >= 0 && this.sideIndex < 6) {
            return AbstractContainerMenu.stillValid(this.access, player, ModBlocks.NETWORK_CABLE.get());
        }
        return AbstractContainerMenu.stillValid(this.access, player, ModBlocks.MACHINE_GATE.get());
    }

    @Override
    public void sendAllDataToRemote() {
        super.sendAllDataToRemote();
        forcePushTelemetry();
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (!(this.player instanceof ServerPlayer serverPlayer)
                || this.endpoint == null
                || !this.endpoint.isEndpointValid()) {
            return;
        }
        ServerLevel serverLevel = this.endpoint.getServerLevel();
        if (serverLevel == null) {
            return;
        }
        this.ticksSinceLastPoll++;
        if (!this.initialSent || this.ticksSinceLastPoll >= POLL_INTERVAL_TICKS) {
            this.ticksSinceLastPoll = 0;
            pushTelemetryIfChanged(serverPlayer, serverLevel);
        }
    }

    public void forcePushTelemetry() {
        if (this.player instanceof ServerPlayer serverPlayer
                && this.endpoint != null
                && this.endpoint.isEndpointValid()) {
            ServerLevel serverLevel = this.endpoint.getServerLevel();
            if (serverLevel != null) {
                this.ticksSinceLastPoll = 0;
                pushTelemetryIfChanged(serverPlayer, serverLevel);
            }
        }
    }

    private void pushTelemetryIfChanged(ServerPlayer serverPlayer, ServerLevel serverLevel) {
        if (this.endpoint == null) {
            return;
        }
        MachineGateTelemetryPayload payload = buildTelemetry(serverLevel, this.endpoint);
        if (!this.initialSent || !Objects.equals(payload, this.lastSentPayload)) {
            this.initialSent = true;
            this.lastSentPayload = payload;
            PacketDistributor.sendToPlayer(serverPlayer, payload);
        }
    }

    private static MachineGateTelemetryPayload buildTelemetry(ServerLevel level, LoadedGateEndpoint ep) {
        Direction facing = ep.getFacing();
        BlockPos hostPos = ep.getHostPos();
        BlockPos targetPos = hostPos.relative(facing);
        BlockState targetState = level.getBlockState(targetPos);
        String targetName = targetState.isAir()
                ? "AIR"
                : targetState.getBlock().getName().getString();
        byte status = ep.getRuntimeStatus().code();

        long[] stats = {0L, 0L, 0L}; // [networkId, linkedSubnetId, routerPresent]
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime != null) {
            NodePos gPos = NodePos.of(level.dimension(), hostPos);
            NodePos tPos = NodePos.of(level.dimension(), targetPos);
            runtime.withExclusiveBarrier(topo -> {
                ManagedNetwork net = topo.getNetworkAt(gPos);
                if (net != null) {
                    stats[0] = net.getNetworkId();
                }
                if (ep.getMode() == GateMode.SUBNET_UPLINK) {
                    ManagedNetwork sub = topo.getNetworkAt(tPos);
                    if (sub != null && sub.getNetworkId() != stats[0]) {
                        stats[1] = sub.getNetworkId();
                        stats[2] = topo.networkHasRouter(sub) ? 1L : 0L;
                    }
                }
                return Boolean.TRUE;
            });
        }

        return new MachineGateTelemetryPayload(
                hostPos,
                ep.getSideIndex(),
                stats[0],
                ep.getGateId(),
                ep.getMode(),
                ep.getFilterMode(),
                ep.getPriority(),
                ep.exportOptionalFilters(),
                status,
                targetName,
                facing.getName().toUpperCase(),
                ep.isFeBridgeEnabled(),
                ep.getMaxFeBridgePerTick(),
                stats[1],
                stats[2] != 0L
        );
    }

    public void handleAction(ServerPlayer player, byte action, int value, boolean clearFilter) {
        if (this.endpoint == null || !this.endpoint.isEndpointValid()) {
            return;
        }
        ServerLevel serverLevel = this.endpoint.getServerLevel();
        if (serverLevel == null) {
            return;
        }
        boolean handled = true;
        switch (action) {
            case MachineGateActionPayload.ACTION_SET_MODE -> this.endpoint.setMode((byte) value, serverLevel);
            case MachineGateActionPayload.ACTION_TOGGLE_FILTER_MODE -> this.endpoint.toggleFilterMode(serverLevel);
            case MachineGateActionPayload.ACTION_ADJUST_PRIORITY -> this.endpoint.adjustPriority(value, serverLevel);
            case MachineGateActionPayload.ACTION_TOGGLE_FE_BRIDGE -> this.endpoint.toggleFeBridge(serverLevel);
            case MachineGateActionPayload.ACTION_CLICK_FILTER_SLOT -> {
                if (clearFilter) {
                    this.endpoint.setFilterSlot(value, null, serverLevel);
                } else {
                    ItemStack carried = getCarried();
                    if (carried.isEmpty()) {
                        this.endpoint.setFilterSlot(value, null, serverLevel);
                    } else {
                        FluidStack fluid = FluidUtil.getFirstStackContained(carried);
                        Identifier id = !fluid.isEmpty()
                                ? BuiltInRegistries.FLUID.getKey(fluid.getFluid())
                                : BuiltInRegistries.ITEM.getKey(carried.getItem());
                        this.endpoint.setFilterSlot(value, id, serverLevel);
                    }
                }
            }
            default -> handled = false;
        }
        if (handled) {
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime != null) {
                runtime.refreshEndpointStatus(serverLevel, this.endpoint);
            }
            forcePushTelemetry();
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= this.slots.size()) {
            return ItemStack.EMPTY;
        }
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        if (index < MAIN_INV_END) {
            if (!moveItemStackTo(stack, MAIN_INV_END, PLAYER_SLOT_COUNT, false)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (!moveItemStackTo(stack, 0, MAIN_INV_END, false)) {
                return ItemStack.EMPTY;
            }
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }
}
