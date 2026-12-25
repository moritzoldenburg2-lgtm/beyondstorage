package de.mts.beyondstorage.neoforge.menu;

import de.mts.beyondstorage.neoforge.blockentity.AccessPointBlockEntity;
import de.mts.beyondstorage.neoforge.component.TabletBindingComponent;
import de.mts.beyondstorage.neoforge.network.AccessPointTelemetryPayload;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.registry.ModMenus;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.ManagedNetwork;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * Container menu for {@code access_point} (Slot 0 transceiver, Slot 1 tablet pairing, Slots 2..37 player inventory).
 */
public final class AccessPointMenu extends AbstractContainerMenu {
    public static final int IMAGE_WIDTH = 224;
    public static final int IMAGE_HEIGHT = 186;
    public static final int TRANSCEIVER_SLOT_X = 14;
    public static final int TRANSCEIVER_SLOT_Y = 34;
    public static final int TABLET_SLOT_X = 14;
    public static final int TABLET_SLOT_Y = 66;
    public static final int INV_LEFT_X = 31;
    public static final int INV_TOP_Y = 104;
    public static final int SPECIAL_SLOT_COUNT = 2;
    public static final int PLAYER_SLOT_END = SPECIAL_SLOT_COUNT + 36;
    public static final int POLL_INTERVAL_TICKS = 5;

    private final BlockPos apPos;
    private final @Nullable AccessPointBlockEntity apBe;
    private final Container transceiverContainer;
    private final Container tabletContainer;
    private final ContainerLevelAccess access;
    private final Player player;

    private int ticksSinceLastPoll;
    private boolean initialSent;
    private @Nullable AccessPointTelemetryPayload lastSentPayload;

    public AccessPointMenu(int containerId, Inventory playerInventory, AccessPointBlockEntity be) {
        super(ModMenus.ACCESS_POINT.get(), containerId);
        this.apBe = be;
        this.apPos = be.getBlockPos();
        this.transceiverContainer = be.getTransceiverInventory();
        this.tabletContainer = be.getTabletInventory();
        this.player = playerInventory.player;
        this.access = (be.getLevel() != null)
                ? ContainerLevelAccess.create(be.getLevel(), this.apPos)
                : ContainerLevelAccess.NULL;
        addSpecialSlots();
        addStandardInventorySlots(playerInventory, INV_LEFT_X, INV_TOP_Y);
    }

    public AccessPointMenu(int containerId, Inventory playerInventory, RegistryFriendlyByteBuf extraData) {
        super(ModMenus.ACCESS_POINT.get(), containerId);
        this.apPos = extraData.readBlockPos();
        this.player = playerInventory.player;
        this.apBe = (playerInventory.player.level().getBlockEntity(this.apPos) instanceof AccessPointBlockEntity be)
                ? be
                : null;
        this.transceiverContainer = (this.apBe != null) ? this.apBe.getTransceiverInventory() : new SimpleContainer(1);
        this.tabletContainer = (this.apBe != null) ? this.apBe.getTabletInventory() : new SimpleContainer(1);
        this.access = ContainerLevelAccess.NULL;
        addSpecialSlots();
        addStandardInventorySlots(playerInventory, INV_LEFT_X, INV_TOP_Y);
    }

    private void addSpecialSlots() {
        addSlot(new Slot(this.transceiverContainer, 0, TRANSCEIVER_SLOT_X, TRANSCEIVER_SLOT_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return AccessPointBlockEntity.isValidTransceiverItem(stack);
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });
        addSlot(new Slot(this.tabletContainer, 0, TABLET_SLOT_X, TABLET_SLOT_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return AccessPointBlockEntity.isTabletItem(stack);
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });
    }

    public BlockPos getAccessPointPos() {
        return this.apPos;
    }

    @Override
    public boolean stillValid(Player player) {
        return AbstractContainerMenu.stillValid(this.access, player, ModBlocks.ACCESS_POINT.get());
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
                || this.apBe == null
                || !(this.apBe.getLevel() instanceof ServerLevel serverLevel)) {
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
                && this.apBe != null
                && this.apBe.getLevel() instanceof ServerLevel serverLevel) {
            this.ticksSinceLastPoll = 0;
            pushTelemetryIfChanged(serverPlayer, serverLevel);
        }
    }

    public void linkTablet() {
        if (this.apBe == null || !(this.apBe.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (this.apBe.tryLinkTablet(serverLevel)) {
            broadcastFullState();
            forcePushTelemetry();
        }
    }

    private void pushTelemetryIfChanged(ServerPlayer serverPlayer, ServerLevel serverLevel) {
        if (this.apBe == null) {
            return;
        }
        int[] stats = this.apBe.resolveRangeAndFe(serverLevel);
        long[] netStats = {0L, 0L, 0L}; // [networkId, powered, portDeficit]
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime != null) {
            NodePos gPos = NodePos.of(serverLevel.dimension(), this.apBe.getBlockPos());
            runtime.withExclusiveBarrier(topo -> {
                ManagedNetwork net = topo.getNetworkAt(gPos);
                if (net != null) {
                    netStats[0] = net.getNetworkId();
                    netStats[1] = net.getState().getPowerGrid().isPowered() ? 1L : 0L;
                    netStats[2] = net.getState().hasPortDeficit() ? 1L : 0L;
                }
                return Boolean.TRUE;
            });
        }
        ItemStack tablet = this.apBe.getTabletInventory().getItem(0);
        boolean tabletPresent = AccessPointBlockEntity.isTabletItem(tablet);
        TabletBindingComponent binding = tabletPresent ? tablet.get(ModDataComponents.TABLET_BINDING.get()) : null;
        AccessPointTelemetryPayload payload = new AccessPointTelemetryPayload(
                this.apBe.getBlockPos(),
                serverLevel.dimension().identifier(),
                netStats[0],
                netStats[1] != 0L,
                netStats[2] != 0L,
                stats[0],
                stats[1],
                tabletPresent,
                binding != null ? binding.networkId() : 0L
        );
        if (!this.initialSent || !Objects.equals(payload, this.lastSentPayload)) {
            this.initialSent = true;
            this.lastSentPayload = payload;
            PacketDistributor.sendToPlayer(serverPlayer, payload);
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

        if (index < SPECIAL_SLOT_COUNT) {
            if (!moveItemStackTo(stack, SPECIAL_SLOT_COUNT, PLAYER_SLOT_END, true)) {
                return ItemStack.EMPTY;
            }
        } else if (AccessPointBlockEntity.isValidTransceiverItem(stack)) {
            if (!moveItemStackTo(stack, 0, 1, false)) {
                return ItemStack.EMPTY;
            }
        } else if (AccessPointBlockEntity.isTabletItem(stack)) {
            if (!moveItemStackTo(stack, 1, 2, false)) {
                return ItemStack.EMPTY;
            }
        } else if (index < SPECIAL_SLOT_COUNT + 27) {
            if (!moveItemStackTo(stack, SPECIAL_SLOT_COUNT + 27, PLAYER_SLOT_END, false)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (!moveItemStackTo(stack, SPECIAL_SLOT_COUNT, SPECIAL_SLOT_COUNT + 27, false)) {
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
