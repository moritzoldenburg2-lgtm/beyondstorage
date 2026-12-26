package de.mts.beyondstorage.neoforge.menu;

import de.mts.beyondstorage.neoforge.block.TopLoaderGeometry;
import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import de.mts.beyondstorage.neoforge.blockentity.TopLoaderDrawerBlockEntity;
import de.mts.beyondstorage.neoforge.hardware.DriveStackingLogic;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.network.TopLoaderActionPayload;
import de.mts.beyondstorage.neoforge.network.TopLoaderGridTelemetryPayload;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * Container menu for an extended 4U 60-bay top-loader storage drawer ({@code 12×5} grid).
 *
 * <p>Stateless proxy: all bay slots delegate straight into the parent {@link ServerRackBlockEntity}'s
 * {@code DriveRef} list with lossless {@code partitionId} preservation. The internal
 * {@link SimpleContainer} is strictly a transient mirror for vanilla container sync.
 */
public final class TopLoaderGridMenu extends AbstractContainerMenu {
    public static final int IMAGE_WIDTH = 248;
    public static final int IMAGE_HEIGHT = 216;
    public static final int BAY_GRID_LEFT_X = 16;
    public static final int BAY_GRID_TOP_Y = 28;
    public static final int BAY_SLOT_PITCH = 18;
    public static final int INV_LEFT_X = 44;
    public static final int INV_TOP_Y = 134;
    public static final int BAY_SLOT_COUNT = TopLoaderGeometry.BAY_COUNT;
    public static final int PLAYER_MAIN_END = BAY_SLOT_COUNT + 27;
    public static final int PLAYER_SLOT_END = BAY_SLOT_COUNT + 36;
    public static final int POLL_INTERVAL_TICKS = 5;

    private final BlockPos drawerPos;
    private final @Nullable TopLoaderDrawerBlockEntity drawerBe;
    private final @Nullable ServerRackBlockEntity rackBe;
    private final int baseU;
    private final ContainerLevelAccess access;
    private final Player player;
    private final SimpleContainer bayMirror = new SimpleContainer(BAY_SLOT_COUNT);

    private boolean syncingMirror;
    private int activePortCount;
    private int totalSasPorts;
    private int usedSasPorts;
    private int remainingSasPorts;
    private int totalControllerPorts;
    private int installedSataSasDrives;
    private int ticksSinceLastPoll;
    private boolean initialSent;
    private boolean forceSync;
    private @Nullable TopLoaderGridTelemetryPayload lastSentPayload;

    public TopLoaderGridMenu(
            int containerId,
            Inventory playerInventory,
            TopLoaderDrawerBlockEntity drawerBe,
            ServerRackBlockEntity rackBe
    ) {
        super(ModMenus.TOPLOADER_GRID.get(), containerId);
        this.drawerPos = drawerBe.getBlockPos();
        this.drawerBe = drawerBe;
        this.rackBe = rackBe;
        this.baseU = drawerBe.getBaseU();
        this.player = playerInventory.player;
        this.access = (drawerBe.getLevel() != null)
                ? ContainerLevelAccess.create(drawerBe.getLevel(), this.drawerPos)
                : ContainerLevelAccess.NULL;

        addBaySlots();
        addStandardInventorySlots(playerInventory, INV_LEFT_X, INV_TOP_Y);
        registerDataSlots();
        refreshMirrorFromRack();
    }

    public TopLoaderGridMenu(int containerId, Inventory playerInventory, RegistryFriendlyByteBuf extraData) {
        super(ModMenus.TOPLOADER_GRID.get(), containerId);
        this.drawerPos = BlockPos.STREAM_CODEC.decode(extraData);
        this.player = playerInventory.player;
        this.drawerBe = (playerInventory.player.level().getBlockEntity(this.drawerPos) instanceof TopLoaderDrawerBlockEntity be)
                ? be
                : null;
        this.baseU = (this.drawerBe != null) ? this.drawerBe.getBaseU() : 0;
        this.rackBe = (this.drawerBe != null) ? this.drawerBe.resolveParentRack(playerInventory.player.level()) : null;
        this.access = ContainerLevelAccess.NULL;

        addBaySlots();
        addStandardInventorySlots(playerInventory, INV_LEFT_X, INV_TOP_Y);
        registerDataSlots();
    }

    public static void open(ServerPlayer player, TopLoaderDrawerBlockEntity drawerBe, ServerRackBlockEntity rackBe) {
        BlockPos pos = drawerBe.getBlockPos();
        player.openMenu(
                new SimpleMenuProvider(
                        (id, inv, p) -> new TopLoaderGridMenu(id, inv, drawerBe, rackBe),
                        Component.translatable("beyondstorage.ui.toploader.title")
                ),
                buf -> BlockPos.STREAM_CODEC.encode(buf, pos)
        );
    }

    private void addBaySlots() {
        for (int row = 0; row < TopLoaderGeometry.ROWS; row++) {
            for (int col = 0; col < TopLoaderGeometry.COLS; col++) {
                int bayIndex = row * TopLoaderGeometry.COLS + col;
                int x = BAY_GRID_LEFT_X + col * BAY_SLOT_PITCH;
                int y = BAY_GRID_TOP_Y + row * BAY_SLOT_PITCH;
                addSlot(new TopLoaderBaySlot(this.bayMirror, bayIndex, x, y));
            }
        }
    }

    private void registerDataSlots() {
        addDataSlot(new DataSlot() {
            @Override
            public int get() {
                return TopLoaderGridMenu.this.activePortCount;
            }

            @Override
            public void set(int value) {
                TopLoaderGridMenu.this.activePortCount = Math.clamp(value, 0, BAY_SLOT_COUNT);
            }
        });
        addDataSlot(new DataSlot() {
            @Override
            public int get() {
                return TopLoaderGridMenu.this.remainingSasPorts;
            }

            @Override
            public void set(int value) {
                TopLoaderGridMenu.this.remainingSasPorts = Math.max(0, value);
            }
        });
        addDataSlot(new DataSlot() {
            @Override
            public int get() {
                return TopLoaderGridMenu.this.totalSasPorts;
            }

            @Override
            public void set(int value) {
                TopLoaderGridMenu.this.totalSasPorts = Math.max(0, value);
            }
        });
        addDataSlot(new DataSlot() {
            @Override
            public int get() {
                return TopLoaderGridMenu.this.usedSasPorts;
            }

            @Override
            public void set(int value) {
                TopLoaderGridMenu.this.usedSasPorts = Math.max(0, value);
            }
        });
        addDataSlot(new DataSlot() {
            @Override
            public int get() {
                return TopLoaderGridMenu.this.totalControllerPorts;
            }

            @Override
            public void set(int value) {
                TopLoaderGridMenu.this.totalControllerPorts = Math.max(0, value);
            }
        });
        addDataSlot(new DataSlot() {
            @Override
            public int get() {
                return TopLoaderGridMenu.this.installedSataSasDrives;
            }

            @Override
            public void set(int value) {
                TopLoaderGridMenu.this.installedSataSasDrives = Math.max(0, value);
            }
        });
    }

    public BlockPos getDrawerPos() {
        return this.drawerPos;
    }

    public int getBaseU() {
        return this.baseU;
    }

    public int getActivePortCount() {
        return this.activePortCount;
    }

    public int getTotalSasPorts() {
        return this.totalSasPorts;
    }

    public int getUsedSasPorts() {
        return this.usedSasPorts;
    }

    public int getRemainingSasPorts() {
        return this.remainingSasPorts;
    }

    public int getTotalControllerPorts() {
        return this.totalControllerPorts;
    }

    public int getInstalledSataSasDrives() {
        return this.installedSataSasDrives;
    }

    @Override
    public boolean stillValid(Player player) {
        if (!AbstractContainerMenu.stillValid(this.access, player, ModBlocks.TOPLOADER_DRAWER.get())) {
            return false;
        }
        if (this.drawerBe == null || this.drawerBe.isServerRetracting()) {
            return false;
        }
        return this.drawerBe.resolveParentRack(player.level()) != null;
    }

    @Override
    public void sendAllDataToRemote() {
        refreshMirrorFromRack();
        super.sendAllDataToRemote();
        forcePushTelemetry();
    }

    @Override
    public void broadcastChanges() {
        if (this.player instanceof ServerPlayer serverPlayer
                && this.rackBe != null
                && this.rackBe.getLevel() instanceof ServerLevel serverLevel) {
            refreshMirrorFromRack();
            this.ticksSinceLastPoll++;
            if (!this.initialSent || this.forceSync || this.ticksSinceLastPoll >= POLL_INTERVAL_TICKS) {
                this.ticksSinceLastPoll = 0;
                this.forceSync = false;
                pushTelemetryIfChanged(serverPlayer, serverLevel);
            }
        }
        super.broadcastChanges();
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
        TopLoaderGridTelemetryPayload current =
                this.rackBe.buildTopLoaderGridTelemetry(serverLevel, this.drawerPos, this.baseU);
        if (current != null && (!this.initialSent || !Objects.equals(current, this.lastSentPayload))) {
            this.initialSent = true;
            this.lastSentPayload = current;
            PacketDistributor.sendToPlayer(serverPlayer, current);
        }
    }

    private void refreshMirrorFromRack() {
        if (this.rackBe == null || !(this.rackBe.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        this.syncingMirror = true;
        try {
            ServerRackBlockEntity.TopLoaderPortBudget budget =
                    this.rackBe.getTopLoaderPortBudget(serverLevel, this.baseU);
            this.activePortCount = budget.activeSataSasPorts();
            this.totalSasPorts = budget.totalSasPorts();
            this.usedSasPorts = budget.usedSasPorts();
            this.remainingSasPorts = budget.remainingSasPorts();
            this.totalControllerPorts = budget.totalControllerPorts();
            this.installedSataSasDrives = budget.installedSataSasDrives();

            ItemStack[] snapshot = this.rackBe.snapshotTopLoaderBayStacks(serverLevel, this.baseU);
            for (int i = 0; i < BAY_SLOT_COUNT; i++) {
                ItemStack current = this.bayMirror.getItem(i);
                ItemStack target = snapshot[i];
                if (!ItemStack.isSameItemSameComponents(current, target) || current.getCount() != target.getCount()) {
                    this.bayMirror.setItem(i, target);
                }
            }
        } finally {
            this.syncingMirror = false;
        }
    }

    public void handleAction(ServerPlayer serverPlayer, byte action) {
        if (action == TopLoaderActionPayload.ACTION_RETRACT
                && this.rackBe != null
                && this.rackBe.getLevel() instanceof ServerLevel serverLevel) {
            this.rackBe.retractDrawer(serverLevel, serverPlayer);
            serverPlayer.closeContainer();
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

        // Shift-click FROM top-loader bay -> player inventory
        if (index < BAY_SLOT_COUNT) {
            if (this.rackBe == null || !(this.rackBe.getLevel() instanceof ServerLevel serverLevel)) {
                return ItemStack.EMPTY;
            }
            ItemStack preview = slot.getItem().copy();
            if (!canFitSingleInPlayerInventory(player.getInventory(), preview)) {
                return ItemStack.EMPTY;
            }
            ItemStack extracted = this.rackBe.tryExtractDriveFromBay(serverLevel, this.baseU, index);
            if (extracted.isEmpty()) {
                return ItemStack.EMPTY;
            }
            moveItemStackTo(extracted, BAY_SLOT_COUNT, PLAYER_SLOT_END, true);
            if (!extracted.isEmpty()) {
                player.getInventory().placeItemBackInInventory(extracted);
            }
            refreshMirrorFromRack();
            forcePushTelemetry();
            return preview;
        }

        // Shift-click FROM player inventory -> first free addressed bay
        ItemStack stack = slot.getItem();
        if (this.rackBe != null && this.rackBe.getLevel() instanceof ServerLevel serverLevel) {
            Identifier driveId = BuiltInRegistries.ITEM.getKey(stack.getItem());
            HardwareLookup lookup = HardwareLookup.fromRegistry(serverLevel.registryAccess());
            if (ServerRackBlockEntity.isAllowedTopLoaderDrive(driveId, lookup)) {
                ServerRackBlockEntity.TopLoaderPortBudget budget =
                        this.rackBe.getTopLoaderPortBudget(serverLevel, this.baseU);
                int targetBay = findFirstFreeValidBay(budget, driveId, lookup);
                if (targetBay >= 0) {
                    ItemStack before = stack.copy();
                    boolean inserted = this.rackBe.tryInsertDriveIntoBay(
                            serverLevel, player, this.baseU, targetBay, stack, true
                    );
                    if (inserted) {
                        slot.setByPlayer(stack);
                        slot.setChanged();
                        refreshMirrorFromRack();
                        forcePushTelemetry();
                        return before;
                    }
                }
                return ItemStack.EMPTY;
            }
        }

        // Otherwise standard main inventory <-> hotbar move
        ItemStack copy = stack.copy();
        if (index < PLAYER_MAIN_END) {
            if (!moveItemStackTo(stack, PLAYER_MAIN_END, PLAYER_SLOT_END, false)) {
                return ItemStack.EMPTY;
            }
        } else if (!moveItemStackTo(stack, BAY_SLOT_COUNT, PLAYER_MAIN_END, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    private int findFirstFreeValidBay(
            ServerRackBlockEntity.TopLoaderPortBudget budget,
            Identifier driveId,
            HardwareLookup lookup
    ) {
        int limit = Math.min(BAY_SLOT_COUNT, budget.activeSataSasPorts());
        for (int i = 0; i < limit; i++) {
            if (!this.bayMirror.getItem(i).isEmpty()) {
                continue;
            }
            if (ServerRackBlockEntity.validateTopLoaderDriveInsert(budget, i, driveId, lookup) == null) {
                return i;
            }
        }
        return -1;
    }

    private static boolean canFitSingleInPlayerInventory(Inventory inv, ItemStack stack) {
        for (int i = 0; i < 36; i++) {
            ItemStack existing = inv.getItem(i);
            if (existing.isEmpty()) {
                return true;
            }
            if (ItemStack.isSameItemSameComponents(existing, stack)
                    && existing.getCount() < existing.getMaxStackSize()) {
                return true;
            }
        }
        return false;
    }

    private final class TopLoaderBaySlot extends Slot {
        private final int bayIndex;

        TopLoaderBaySlot(Container container, int bayIndex, int x, int y) {
            super(container, bayIndex, x, y);
            this.bayIndex = bayIndex;
        }

        @Override
        public int getMaxStackSize() {
            return DriveStackingLogic.BOUND_DRIVE_MAX_STACK;
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            return DriveStackingLogic.BOUND_DRIVE_MAX_STACK;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            if (stack.isEmpty()) {
                return false;
            }
            if (TopLoaderGridMenu.this.rackBe != null
                    && TopLoaderGridMenu.this.rackBe.getLevel() instanceof ServerLevel serverLevel) {
                ServerRackBlockEntity.TopLoaderPortBudget budget =
                        TopLoaderGridMenu.this.rackBe.getTopLoaderPortBudget(serverLevel, TopLoaderGridMenu.this.baseU);
                Identifier driveId = BuiltInRegistries.ITEM.getKey(stack.getItem());
                HardwareLookup lookup = HardwareLookup.fromRegistry(serverLevel.registryAccess());
                return ServerRackBlockEntity.validateTopLoaderDriveInsert(budget, this.bayIndex, driveId, lookup) == null;
            }
            if (this.bayIndex >= TopLoaderGridMenu.this.activePortCount) {
                return false;
            }
            Identifier driveId = BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (!ServerRackBlockEntity.isAllowedTopLoaderDrive(driveId, null)) {
                return false;
            }
            return !ServerRackBlockEntity.isSasDrive(driveId, null) || TopLoaderGridMenu.this.remainingSasPorts > 0;
        }

        @Override
        public void setByPlayer(ItemStack newStack, ItemStack oldStack) {
            if (TopLoaderGridMenu.this.syncingMirror
                    || TopLoaderGridMenu.this.rackBe == null
                    || !(TopLoaderGridMenu.this.rackBe.getLevel() instanceof ServerLevel serverLevel)) {
                super.setByPlayer(newStack, oldStack);
                return;
            }
            if (newStack.isEmpty()) {
                super.setByPlayer(ItemStack.EMPTY, oldStack);
                return;
            }
            ItemStack single = newStack.copyWithCount(1);
            boolean inserted = TopLoaderGridMenu.this.rackBe.tryInsertDriveIntoBay(
                    serverLevel,
                    TopLoaderGridMenu.this.player,
                    TopLoaderGridMenu.this.baseU,
                    this.bayIndex,
                    single,
                    false
            );
            if (inserted) {
                refreshMirrorFromRack();
                forcePushTelemetry();
            } else {
                // Prevent item loss on unexpected validation failure during placement.
                TopLoaderGridMenu.this.player.getInventory().placeItemBackInInventory(single);
                refreshMirrorFromRack();
            }
        }

        @Override
        public ItemStack remove(int amount) {
            if (amount <= 0) {
                return ItemStack.EMPTY;
            }
            if (TopLoaderGridMenu.this.syncingMirror
                    || TopLoaderGridMenu.this.rackBe == null
                    || !(TopLoaderGridMenu.this.rackBe.getLevel() instanceof ServerLevel serverLevel)) {
                return super.remove(amount);
            }
            ItemStack extracted = TopLoaderGridMenu.this.rackBe.tryExtractDriveFromBay(
                    serverLevel,
                    TopLoaderGridMenu.this.baseU,
                    this.bayIndex
            );
            refreshMirrorFromRack();
            forcePushTelemetry();
            return extracted;
        }
    }
}
