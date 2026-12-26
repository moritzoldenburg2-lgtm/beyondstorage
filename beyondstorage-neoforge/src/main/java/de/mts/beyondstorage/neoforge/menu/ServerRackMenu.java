package de.mts.beyondstorage.neoforge.menu;

import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import de.mts.beyondstorage.neoforge.network.RackActionPayload;
import de.mts.beyondstorage.neoforge.network.RackTelemetryPayload;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModMenus;
import de.mts.beyondstorage.neoforge.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
 * Container menu for {@code server_rack} (Screen 2).
 *
 * <p>Provides standard 36 player inventory slots plus 5-tick pull-delta telemetry sync sent strictly
 * while this menu is open and only when the payload changed since the last transmission.
 */
public final class ServerRackMenu extends AbstractContainerMenu {
    public static final int IMAGE_WIDTH = 340;
    public static final int IMAGE_HEIGHT = 236;
    public static final int INV_LEFT_X = 164;
    public static final int INV_TOP_Y = 153;
    public static final int PLAYER_SLOT_COUNT = 36;
    public static final int MAIN_INV_END = 27;
    public static final int POLL_INTERVAL_TICKS = 5;

    private final BlockPos rackPos;
    private final @Nullable ServerRackBlockEntity rackBe;
    private final ContainerLevelAccess access;
    private final Player player;

    private int ticksSinceLastPoll;
    private boolean initialSent;
    private boolean forceSync;
    private @Nullable RackTelemetryPayload lastSentPayload;

    public ServerRackMenu(int containerId, Inventory playerInventory, ServerRackBlockEntity rackBe) {
        super(ModMenus.SERVER_RACK.get(), containerId);
        this.rackBe = rackBe;
        this.rackPos = rackBe.getBlockPos();
        this.player = playerInventory.player;
        this.access = (rackBe.getLevel() != null)
                ? ContainerLevelAccess.create(rackBe.getLevel(), this.rackPos)
                : ContainerLevelAccess.NULL;
        addStandardInventorySlots(playerInventory, INV_LEFT_X, INV_TOP_Y);
    }

    public ServerRackMenu(int containerId, Inventory playerInventory, RegistryFriendlyByteBuf extraData) {
        super(ModMenus.SERVER_RACK.get(), containerId);
        this.rackPos = extraData.readBlockPos();
        this.player = playerInventory.player;
        this.rackBe = (playerInventory.player.level().getBlockEntity(this.rackPos) instanceof ServerRackBlockEntity be)
                ? be
                : null;
        this.access = ContainerLevelAccess.NULL;
        addStandardInventorySlots(playerInventory, INV_LEFT_X, INV_TOP_Y);
    }

    public BlockPos getRackPos() {
        return this.rackPos;
    }

    public @Nullable ServerRackBlockEntity getRackBlockEntity() {
        return this.rackBe;
    }

    @Override
    public boolean stillValid(Player player) {
        return AbstractContainerMenu.stillValid(this.access, player, ModBlocks.SERVER_RACK.get());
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
                || this.rackBe == null
                || !(this.rackBe.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        this.ticksSinceLastPoll++;
        if (!this.initialSent || this.forceSync || this.ticksSinceLastPoll >= POLL_INTERVAL_TICKS) {
            this.ticksSinceLastPoll = 0;
            this.forceSync = false;
            pushTelemetryIfChanged(serverPlayer, serverLevel);
        }
    }

    public void forcePushTelemetry() {
        this.forceSync = true;
        if (this.player instanceof ServerPlayer serverPlayer
                && this.rackBe != null
                && this.rackBe.getLevel() instanceof ServerLevel serverLevel) {
            this.ticksSinceLastPoll = 0;
            this.forceSync = false;
            pushTelemetryIfChanged(serverPlayer, serverLevel);
        }
    }

    private void pushTelemetryIfChanged(ServerPlayer serverPlayer, ServerLevel serverLevel) {
        if (this.rackBe == null) {
            return;
        }
        RackTelemetryPayload current = this.rackBe.buildUiTelemetryPayload(serverLevel);
        if (!this.initialSent || !Objects.equals(current, this.lastSentPayload)) {
            this.initialSent = true;
            this.lastSentPayload = current;
            PacketDistributor.sendToPlayer(serverPlayer, current);
        }
    }

    public void handleRackAction(ServerPlayer serverPlayer, byte action, int targetU, boolean toCursor) {
        if (this.rackBe == null || !(this.rackBe.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (action == RackActionPayload.ACTION_PLACE_FROM_CARRIED) {
            ItemStack carried = getCarried();
            if (!carried.isEmpty() && carried.is(ModTags.Items.RACK_MODULES)) {
                boolean placed = this.rackBe.tryInsertModuleFromMenu(
                        serverLevel, serverPlayer, carried, targetU, false, true, false
                );
                if (placed) {
                    if (carried.isEmpty()) {
                        setCarried(ItemStack.EMPTY);
                    }
                    broadcastFullState();
                    forcePushTelemetry();
                }
            }
        } else if (action == RackActionPayload.ACTION_EXTRACT_AT_U) {
            if (toCursor) {
                if (!getCarried().isEmpty()) {
                    return;
                }
                ItemStack extracted = this.rackBe.extractModuleStackAt(serverLevel, targetU);
                if (!extracted.isEmpty()) {
                    setCarried(extracted);
                    broadcastFullState();
                    forcePushTelemetry();
                }
            } else {
                ItemStack preview = this.rackBe.peekModuleAt(targetU);
                if (preview.isEmpty() || !canFitInInventory(serverPlayer.getInventory(), preview)) {
                    return;
                }
                ItemStack extracted = this.rackBe.extractModuleStackAt(serverLevel, targetU);
                if (!extracted.isEmpty()) {
                    serverPlayer.getInventory().add(extracted);
                    broadcastFullState();
                    forcePushTelemetry();
                }
            }
        } else if (action == RackActionPayload.ACTION_OPEN_RACK_TERMINAL) {
            if (this.rackBe.isKvmModuleAt(targetU)) {
                int baseU = this.rackBe.findBaseUAt(targetU);
                if (this.rackBe.isKvmDeployedAtBaseU(baseU)) {
                    TerminalMenu.open(
                            serverPlayer,
                            TerminalAccessSource.rackKvm(this.rackPos, baseU),
                            net.minecraft.network.chat.Component.translatable("beyondstorage.ui.terminal.title_kvm")
                    );
                } else {
                    this.rackBe.setKvmDeployed(serverLevel, baseU, true);
                    serverLevel.playSound(null, this.rackPos, net.minecraft.sounds.SoundEvents.IRON_TRAPDOOR_OPEN,
                            net.minecraft.sounds.SoundSource.BLOCKS, 0.45f, 1.45f);
                    serverPlayer.closeContainer();
                }
            }
        } else if (action == RackActionPayload.ACTION_OPEN_ROUTER_CONFIG) {
            if (this.rackBe.isRouterModuleAt(targetU)) {
                RouterConfigMenu.open(serverPlayer, this.rackBe, this.rackBe.findBaseUAt(targetU));
            }
        } else if (action == RackActionPayload.ACTION_TOGGLE_DRAWER) {
            if (this.rackBe.isPulloutCapableAtBaseU(targetU)) {
                this.rackBe.toggleTopLoaderDrawer(serverLevel, serverPlayer, targetU);
                forcePushTelemetry();
            }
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

        if (stack.is(ModTags.Items.RACK_MODULES)) {
            if (player instanceof ServerPlayer serverPlayer
                    && this.rackBe != null
                    && this.rackBe.getLevel() instanceof ServerLevel serverLevel) {
                ItemStack before = stack.copy();
                boolean inserted = this.rackBe.tryInsertModuleFromMenu(
                        serverLevel, serverPlayer, stack, 0, true, true, false
                );
                if (!inserted) {
                    return ItemStack.EMPTY;
                }
                slot.setByPlayer(stack);
                slot.setChanged();
                forcePushTelemetry();
                return before;
            }
            return ItemStack.EMPTY;
        }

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

    private static boolean canFitInInventory(Inventory inventory, ItemStack stack) {
        int remaining = stack.getCount();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack existing = inventory.getItem(i);
            if (i >= PLAYER_SLOT_COUNT) {
                // Skip armor/offhand slots when checking main inventory space.
                break;
            }
            if (existing.isEmpty()) {
                return true;
            }
            if (ItemStack.isSameItemSameComponents(existing, stack)) {
                int space = existing.getMaxStackSize() - existing.getCount();
                if (space > 0) {
                    remaining -= space;
                    if (remaining <= 0) {
                        return true;
                    }
                }
            }
        }
        return remaining <= 0;
    }
}
