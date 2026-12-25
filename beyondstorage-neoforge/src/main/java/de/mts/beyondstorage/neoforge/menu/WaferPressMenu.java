package de.mts.beyondstorage.neoforge.menu;

import de.mts.beyondstorage.neoforge.blockentity.WaferPressBlockEntity;
import de.mts.beyondstorage.neoforge.network.WaferPressTelemetryPayload;
import de.mts.beyondstorage.neoforge.process.WaferPressLogic;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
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
 * Container menu for {@code beyondstorage:wafer_press} (mask slot, primary & secondary inputs,
 * output slot, 36 player inventory slots, and 5-tick pull-delta telemetry sync).
 */
public final class WaferPressMenu extends AbstractContainerMenu {
    public static final int IMAGE_WIDTH = 228;
    public static final int IMAGE_HEIGHT = 196;

    public static final int MASK_SLOT_X = 44;
    public static final int MASK_SLOT_Y = 34;
    public static final int PRIMARY_SLOT_X = 44;
    public static final int PRIMARY_SLOT_Y = 62;
    public static final int SECONDARY_SLOT_X = 66;
    public static final int SECONDARY_SLOT_Y = 62;
    public static final int OUTPUT_SLOT_X = 186;
    public static final int OUTPUT_SLOT_Y = 48;

    public static final int INV_LEFT_X = 33;
    public static final int INV_TOP_Y = 114;

    public static final int POLL_INTERVAL_TICKS = 5;
    public static final int MACHINE_SLOT_COUNT = WaferPressLogic.SLOT_COUNT;
    public static final int PLAYER_SLOT_END = MACHINE_SLOT_COUNT + 36;

    private final BlockPos pressPos;
    private final @Nullable WaferPressBlockEntity pressBe;
    private final Container container;
    private final ContainerLevelAccess access;
    private final Player player;

    private int ticksSinceLastPoll;
    private boolean initialSent;
    private @Nullable WaferPressTelemetryPayload lastSentPayload;

    public WaferPressMenu(int containerId, Inventory playerInventory, WaferPressBlockEntity be) {
        super(ModMenus.WAFER_PRESS.get(), containerId);
        this.pressBe = be;
        this.pressPos = be.getBlockPos();
        this.container = be.getInventory();
        this.player = playerInventory.player;
        this.access = (be.getLevel() != null)
                ? ContainerLevelAccess.create(be.getLevel(), this.pressPos)
                : ContainerLevelAccess.NULL;
        addPressSlots();
        addStandardInventorySlots(playerInventory, INV_LEFT_X, INV_TOP_Y);
    }

    public WaferPressMenu(int containerId, Inventory playerInventory, RegistryFriendlyByteBuf extraData) {
        super(ModMenus.WAFER_PRESS.get(), containerId);
        this.pressPos = extraData.readBlockPos();
        this.player = playerInventory.player;
        this.pressBe = (playerInventory.player.level().getBlockEntity(this.pressPos) instanceof WaferPressBlockEntity be)
                ? be
                : null;
        this.container = (this.pressBe != null) ? this.pressBe.getInventory() : new SimpleContainer(MACHINE_SLOT_COUNT);
        this.access = ContainerLevelAccess.NULL;
        addPressSlots();
        addStandardInventorySlots(playerInventory, INV_LEFT_X, INV_TOP_Y);
    }

    private void addPressSlots() {
        // Slot 0: Reusable catalyst die mask
        addSlot(new Slot(this.container, WaferPressLogic.SLOT_MASK, MASK_SLOT_X, MASK_SLOT_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return WaferPressBlockEntity.isValidMaskItem(stack);
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });
        // Slot 1: Primary input
        addSlot(new Slot(this.container, WaferPressLogic.SLOT_PRIMARY, PRIMARY_SLOT_X, PRIMARY_SLOT_Y));
        // Slot 2: Secondary input
        addSlot(new Slot(this.container, WaferPressLogic.SLOT_SECONDARY, SECONDARY_SLOT_X, SECONDARY_SLOT_Y));
        // Slot 3: Output (take-only)
        addSlot(new Slot(this.container, WaferPressLogic.SLOT_OUTPUT, OUTPUT_SLOT_X, OUTPUT_SLOT_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }
        });
    }

    public BlockPos getPressPos() {
        return this.pressPos;
    }

    @Override
    public boolean stillValid(Player player) {
        return AbstractContainerMenu.stillValid(this.access, player, ModBlocks.WAFER_PRESS.get());
    }

    @Override
    public void sendAllDataToRemote() {
        super.sendAllDataToRemote();
        forcePushTelemetry();
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (!(this.player instanceof ServerPlayer serverPlayer) || this.pressBe == null) {
            return;
        }
        this.ticksSinceLastPoll++;
        if (!this.initialSent || this.ticksSinceLastPoll >= POLL_INTERVAL_TICKS) {
            this.ticksSinceLastPoll = 0;
            pushTelemetryIfChanged(serverPlayer);
        }
    }

    public void forcePushTelemetry() {
        if (this.player instanceof ServerPlayer serverPlayer && this.pressBe != null) {
            this.ticksSinceLastPoll = 0;
            pushTelemetryIfChanged(serverPlayer);
        }
    }

    private void pushTelemetryIfChanged(ServerPlayer serverPlayer) {
        if (this.pressBe == null) {
            return;
        }
        Identifier fluidId = this.pressBe.getFluidId();
        WaferPressTelemetryPayload payload = new WaferPressTelemetryPayload(
                this.pressPos,
                this.pressBe.getStatus(),
                this.pressBe.getProgress(),
                this.pressBe.getMaxProgress(),
                this.pressBe.getStoredFe(),
                WaferPressLogic.ENERGY_CAPACITY_FE,
                this.pressBe.getCurrentFePerTick(),
                fluidId != null ? fluidId.toString() : "",
                this.pressBe.getFluidAmount(),
                WaferPressLogic.FLUID_CAPACITY_MB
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

        if (index < MACHINE_SLOT_COUNT) {
            if (!moveItemStackTo(stack, MACHINE_SLOT_COUNT, PLAYER_SLOT_END, true)) {
                return ItemStack.EMPTY;
            }
        } else if (WaferPressBlockEntity.isValidMaskItem(stack)) {
            if (!moveItemStackTo(stack, WaferPressLogic.SLOT_MASK, WaferPressLogic.SLOT_MASK + 1, false)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (!moveItemStackTo(stack, WaferPressLogic.SLOT_PRIMARY, WaferPressLogic.SLOT_SECONDARY + 1, false)) {
                if (index < MACHINE_SLOT_COUNT + 27) {
                    if (!moveItemStackTo(stack, MACHINE_SLOT_COUNT + 27, PLAYER_SLOT_END, false)) {
                        return ItemStack.EMPTY;
                    }
                } else {
                    if (!moveItemStackTo(stack, MACHINE_SLOT_COUNT, MACHINE_SLOT_COUNT + 27, false)) {
                        return ItemStack.EMPTY;
                    }
                }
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
