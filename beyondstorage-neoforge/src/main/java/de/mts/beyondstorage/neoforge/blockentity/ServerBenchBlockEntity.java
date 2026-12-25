package de.mts.beyondstorage.neoforge.blockentity;

import de.mts.beyondstorage.neoforge.hardware.ServerBenchPersistenceLogic;
import de.mts.beyondstorage.neoforge.menu.ServerBenchMenu;
import de.mts.beyondstorage.neoforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Tickless BlockEntity for {@code beyondstorage:server_bench}: persists all 99 configurator slots
 * (including components such as {@code drive_partition}, {@code blade_hardware}, and
 * {@code server_hardware}) across menu close/reopen and chunk save/reload, with zero tickers.
 */
public class ServerBenchBlockEntity extends BlockEntity implements MenuProvider, ServerBenchMenu.BenchStateHost {
    public static final int SLOT_COUNT = ServerBenchPersistenceLogic.PERSISTED_SLOT_COUNT;

    private static final String KEY_EDITING_EXISTING_SERVER = "editing_existing_server";
    private static final String KEY_SUPPRESS_NEXT_UNPACK = "suppress_next_unpack";

    private boolean loading;
    private boolean editingExistingServer;
    private boolean suppressNextUnpack;

    private final java.util.List<java.util.function.Consumer<net.minecraft.world.Container>> changeListeners =
            new java.util.concurrent.CopyOnWriteArrayList<>();

    private final SimpleContainer inventory = new SimpleContainer(SLOT_COUNT) {
        @Override
        public void setChanged() {
            super.setChanged();
            if (!ServerBenchBlockEntity.this.loading) {
                ServerBenchBlockEntity.this.setChanged();
                for (java.util.function.Consumer<net.minecraft.world.Container> listener : ServerBenchBlockEntity.this.changeListeners) {
                    listener.accept(this);
                }
            }
        }
    };

    public ServerBenchBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SERVER_BENCH.get(), pos, state);
    }

    public SimpleContainer getInventory() {
        return this.inventory;
    }

    @Override
    public void addChangeListener(java.util.function.Consumer<net.minecraft.world.Container> listener) {
        this.changeListeners.add(listener);
    }

    @Override
    public void removeChangeListener(java.util.function.Consumer<net.minecraft.world.Container> listener) {
        this.changeListeners.remove(listener);
    }

    @Override
    public boolean isEditingExistingServer() {
        return this.editingExistingServer;
    }

    @Override
    public void setEditingExistingServer(boolean editingExistingServer) {
        if (this.editingExistingServer != editingExistingServer) {
            this.editingExistingServer = editingExistingServer;
            setChanged();
        }
    }

    @Override
    public boolean isSuppressNextUnpack() {
        return this.suppressNextUnpack;
    }

    @Override
    public void setSuppressNextUnpack(boolean suppressNextUnpack) {
        if (this.suppressNextUnpack != suppressNextUnpack) {
            this.suppressNextUnpack = suppressNextUnpack;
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
        output.putBoolean(KEY_EDITING_EXISTING_SERVER, this.editingExistingServer);
        output.putBoolean(KEY_SUPPRESS_NEXT_UNPACK, this.suppressNextUnpack);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        NonNullList<ItemStack> items = NonNullList.withSize(SLOT_COUNT, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(input, items);
        this.loading = true;
        try {
            for (int i = 0; i < SLOT_COUNT; i++) {
                this.inventory.setItem(i, items.get(i));
            }
        } finally {
            this.loading = false;
        }
        this.editingExistingServer = input.getBooleanOr(KEY_EDITING_EXISTING_SERVER, false);
        this.suppressNextUnpack = input.getBooleanOr(KEY_SUPPRESS_NEXT_UNPACK, false);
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
