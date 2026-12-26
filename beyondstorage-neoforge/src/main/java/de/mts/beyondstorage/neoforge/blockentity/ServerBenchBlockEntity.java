package de.mts.beyondstorage.neoforge.blockentity;

import de.mts.beyondstorage.neoforge.component.BladeHardwareComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.hardware.BezelCatalog;
import de.mts.beyondstorage.neoforge.hardware.DriveStackingLogic;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchPersistenceLogic;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchStateController;
import de.mts.beyondstorage.neoforge.menu.ServerBenchMenu;
import de.mts.beyondstorage.neoforge.registry.ModBlockEntities;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Tickless BlockEntity for {@code beyondstorage:server_bench}: persists all 103 configurator slots
 * (including components such as {@code drive_partition}, {@code blade_hardware}, and
 * {@code server_hardware}) plus {@code storage_priority} across menu close/reopen and chunk
 * save/reload, with zero tickers.
 *
 * <p>Owns the authoritative {@link ServerBenchStateController} so {@code suppressNextUnpack}
 * lifecycle, reentrancy-safe auto-unpack, and save/load sanitization behave identically regardless
 * of whether a menu is open or how items enter/leave Slot 0.
 */
public class ServerBenchBlockEntity extends BlockEntity implements MenuProvider, ServerBenchMenu.BenchStateHost {
    public static final int SLOT_COUNT = ServerBenchPersistenceLogic.PERSISTED_SLOT_COUNT;

    private static final String KEY_EDITING_EXISTING_SERVER = "editing_existing_server";
    private static final String KEY_SUPPRESS_NEXT_UNPACK = "suppress_next_unpack";
    private static final String KEY_STORAGE_PRIORITY = "storage_priority";

    public static final ServerBenchStateController.StackAdapter<ItemStack> ITEM_STACK_ADAPTER =
            new ServerBenchStateController.StackAdapter<>() {
                @Override
                public ItemStack empty() {
                    return ItemStack.EMPTY;
                }

                @Override
                public boolean isEmpty(ItemStack stack) {
                    return stack.isEmpty();
                }

                @Override
                public ItemStack copy(ItemStack stack) {
                    return stack.copy();
                }

                @Override
                public ItemStack copyWithCount(ItemStack stack, int count) {
                    return stack.copyWithCount(count);
                }

                @Override
                public boolean isSameItemSameComponents(ItemStack a, ItemStack b) {
                    return ItemStack.isSameItemSameComponents(a, b);
                }

                @Override
                public @Nullable Identifier itemIdOf(ItemStack stack) {
                    return stack.isEmpty() ? null : BuiltInRegistries.ITEM.getKey(stack.getItem());
                }

                @Override
                public ItemStack createStack(Identifier itemId) {
                    if (!BuiltInRegistries.ITEM.containsKey(itemId)) {
                        return ItemStack.EMPTY;
                    }
                    Item item = BuiltInRegistries.ITEM.getValue(itemId);
                    return (item == Items.AIR) ? ItemStack.EMPTY : new ItemStack(item, 1);
                }

                @Override
                public @Nullable ServerHardwareComponent getServerHardware(ItemStack stack) {
                    return stack.get(ModDataComponents.SERVER_HARDWARE.get());
                }

                @Override
                public ItemStack withServerHardware(ItemStack stack, ServerHardwareComponent component) {
                    ItemStack out = stack.copy();
                    out.set(ModDataComponents.SERVER_HARDWARE.get(), component);
                    return out;
                }

                @Override
                public @Nullable BladeHardwareComponent getBladeHardware(ItemStack stack) {
                    return stack.get(ModDataComponents.BLADE_HARDWARE.get());
                }

                @Override
                public ItemStack withBladeHardware(ItemStack stack, BladeHardwareComponent component) {
                    ItemStack out = stack.copy();
                    out.set(ModDataComponents.BLADE_HARDWARE.get(), component);
                    return out;
                }

                @Override
                public ItemStack withoutBladeHardware(ItemStack stack) {
                    ItemStack out = stack.copy();
                    out.remove(ModDataComponents.BLADE_HARDWARE.get());
                    return out;
                }

                @Override
                public long getDrivePartitionId(ItemStack stack) {
                    Long pid = stack.get(ModDataComponents.DRIVE_PARTITION.get());
                    return pid != null ? pid : 0L;
                }

                @Override
                public ItemStack withDrivePartition(ItemStack stack, long partitionId) {
                    ItemStack out = stack.copy();
                    if (partitionId > 0L) {
                        out.set(ModDataComponents.DRIVE_PARTITION.get(), partitionId);
                        out.set(DataComponents.MAX_STACK_SIZE, DriveStackingLogic.BOUND_DRIVE_MAX_STACK);
                    }
                    return out;
                }

                @Override
                public boolean isBezel(ItemStack stack) {
                    if (stack.isEmpty()) {
                        return false;
                    }
                    return stack.is(ModTags.Items.SERVER_BEZELS)
                            || BezelCatalog.isBezelItemId(itemIdOf(stack));
                }
            };

    private boolean notifying;
    private final List<Consumer<Container>> changeListeners = new CopyOnWriteArrayList<>();

    private final SimpleContainer inventory = new SimpleContainer(SLOT_COUNT) {
        @Override
        public void setItem(int slot, ItemStack stack) {
            ServerBenchBlockEntity.this.controller.onSlotSet(slot, stack);
            super.setItem(slot, stack);
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            ItemStack removed = super.removeItem(slot, amount);
            if (!removed.isEmpty()) {
                ServerBenchBlockEntity.this.controller.onSlotRemoved(slot);
            }
            return removed;
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            ItemStack removed = super.removeItemNoUpdate(slot);
            if (!removed.isEmpty()) {
                ServerBenchBlockEntity.this.controller.onSlotRemoved(slot);
                ServerBenchBlockEntity.this.setChanged();
            }
            return removed;
        }

        @Override
        public void clearContent() {
            ServerBenchBlockEntity.this.controller.onCleared();
            super.clearContent();
        }

        @Override
        public void setChanged() {
            super.setChanged();
            ServerBenchBlockEntity.this.handleInventoryChanged();
        }
    };

    private final ServerBenchStateController<ItemStack> controller = new ServerBenchStateController<>(
            new ServerBenchStateController.SlotStore<>() {
                @Override
                public ItemStack getItem(int slot) {
                    return ServerBenchBlockEntity.this.inventory.getItem(slot);
                }

                @Override
                public void setItemRaw(int slot, ItemStack stack) {
                    ServerBenchBlockEntity.this.inventory.getItems().set(slot, stack);
                    stack.limitSize(ServerBenchBlockEntity.this.inventory.getMaxStackSize(stack));
                }
            },
            ITEM_STACK_ADAPTER
    );

    public ServerBenchBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SERVER_BENCH.get(), pos, state);
    }

    public SimpleContainer getInventory() {
        return this.inventory;
    }

    @Override
    public ServerBenchStateController<ItemStack> getController() {
        return this.controller;
    }

    private void handleInventoryChanged() {
        if (this.controller.isLoading() || this.controller.isUnpackingGuardActive() || this.notifying) {
            return;
        }
        this.notifying = true;
        try {
            this.controller.sanitizeSuppressAgainstBaseSlot();
            if (this.level != null && !this.level.isClientSide()) {
                HardwareLookup lookup = resolveServerLookupOrNull();
                this.controller.tryAutoUnpackIfEligible(lookup);
            }
            setChanged();
            for (Consumer<Container> listener : this.changeListeners) {
                listener.accept(this.inventory);
            }
        } finally {
            this.notifying = false;
        }
    }

    /**
     * Reentrancy-safe server-side unpack trigger for Slot 0. Immediately notifies any open
     * {@link ServerBenchMenu} listeners when an unpack occurs.
     */
    @Override
    public boolean tryAutoUnpackIfEligible(@Nullable HardwareLookup lookup) {
        if (this.level != null && this.level.isClientSide()) {
            return false;
        }
        HardwareLookup effectiveLookup = (lookup != null) ? lookup : resolveServerLookupOrNull();
        boolean unpacked = this.controller.tryAutoUnpackIfEligible(effectiveLookup);
        if (unpacked) {
            setChanged();
            if (!this.notifying) {
                this.notifying = true;
                try {
                    for (Consumer<Container> listener : this.changeListeners) {
                        listener.accept(this.inventory);
                    }
                } finally {
                    this.notifying = false;
                }
            }
        }
        return unpacked;
    }

    @Override
    public void notifyBenchChanged() {
        setChanged();
        if (this.notifying) {
            return;
        }
        this.notifying = true;
        try {
            for (Consumer<Container> listener : this.changeListeners) {
                listener.accept(this.inventory);
            }
        } finally {
            this.notifying = false;
        }
    }

    private @Nullable HardwareLookup resolveServerLookupOrNull() {
        if (this.level == null || this.level.isClientSide()) {
            return null;
        }
        return HardwareLookup.fromRegistry(this.level.registryAccess());
    }

    @Override
    public void addChangeListener(Consumer<Container> listener) {
        this.changeListeners.add(listener);
    }

    @Override
    public void removeChangeListener(Consumer<Container> listener) {
        this.changeListeners.remove(listener);
    }

    @Override
    public boolean isEditingExistingServer() {
        return this.controller.isEditingExistingServer();
    }

    @Override
    public void setEditingExistingServer(boolean editingExistingServer) {
        if (this.controller.isEditingExistingServer() != editingExistingServer) {
            this.controller.setEditingExistingServer(editingExistingServer);
            setChanged();
        }
    }

    @Override
    public boolean isSuppressNextUnpack() {
        return this.controller.isSuppressNextUnpack();
    }

    @Override
    public void setSuppressNextUnpack(boolean suppressNextUnpack) {
        if (this.controller.isSuppressNextUnpack() != suppressNextUnpack) {
            this.controller.setSuppressNextUnpack(suppressNextUnpack);
            setChanged();
        }
    }

    @Override
    public int getStoragePriority() {
        return this.controller.getStoragePriority();
    }

    @Override
    public void setStoragePriority(int priority) {
        int clamped = Math.clamp(
                priority,
                ServerHardwareComponent.MIN_STORAGE_PRIORITY,
                ServerHardwareComponent.MAX_STORAGE_PRIORITY
        );
        if (this.controller.getStoragePriority() != clamped) {
            this.controller.setStoragePriority(clamped);
            setChanged();
        }
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        NonNullList<ItemStack> items = NonNullList.withSize(SLOT_COUNT, ItemStack.EMPTY);
        for (int i = 0; i < SLOT_COUNT; i++) {
            items.set(i, this.inventory.getItem(i));
        }
        ContainerHelper.saveAllItems(output, items);
        output.putBoolean(KEY_EDITING_EXISTING_SERVER, this.controller.isEditingExistingServer());
        output.putBoolean(KEY_SUPPRESS_NEXT_UNPACK, this.controller.isSuppressNextUnpack());
        output.putInt(KEY_STORAGE_PRIORITY, this.controller.getStoragePriority());
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        NonNullList<ItemStack> items = NonNullList.withSize(SLOT_COUNT, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(input, items);
        this.controller.setLoading(true);
        try {
            for (int i = 0; i < SLOT_COUNT; i++) {
                this.inventory.setItem(i, items.get(i));
            }
        } finally {
            this.controller.setLoading(false);
        }
        boolean loadedEditing = input.getBooleanOr(KEY_EDITING_EXISTING_SERVER, false);
        boolean loadedSuppress = input.getBooleanOr(KEY_SUPPRESS_NEXT_UNPACK, false);
        int loadedPriority = input.getIntOr(KEY_STORAGE_PRIORITY, 0);
        this.controller.setStoragePriority(loadedPriority);
        this.controller.onLoadSanitize(loadedEditing, loadedSuppress, resolveServerLookupOrNull());
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (this.level instanceof ServerLevel serverLevel) {
            List<ItemStack> snapshot = new ArrayList<>(SLOT_COUNT);
            for (int i = 0; i < SLOT_COUNT; i++) {
                snapshot.add(this.inventory.getItem(i));
            }
            for (ItemStack stack : ServerBenchPersistenceLogic.collectDrops(snapshot, ItemStack::isEmpty)) {
                Containers.dropItemStack(
                        serverLevel,
                        pos.getX() + 0.5,
                        pos.getY() + 0.5,
                        pos.getZ() + 0.5,
                        stack.copy()
                );
            }
            this.controller.onCleared();
            this.inventory.clearContent();
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.beyondstorage.server_bench");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new ServerBenchMenu(containerId, playerInventory, this);
    }
}
