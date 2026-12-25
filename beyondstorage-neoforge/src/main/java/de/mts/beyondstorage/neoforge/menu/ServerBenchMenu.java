package de.mts.beyondstorage.neoforge.menu;

import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.neoforge.blockentity.ServerBenchBlockEntity;
import de.mts.beyondstorage.neoforge.component.BladeHardwareComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareCategory;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.hardware.DriveStackingLogic;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine;
import net.minecraft.core.component.DataComponents;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.AssembledBladeResult;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.AssembledServerResult;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchLayout;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchMode;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchSnapshot;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BladeSlotInput;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BladeValidationSummary;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.DriveSlotInput;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.NewlyAllocatedDrive;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.UnpackedBladePlan;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.UnpackedServerPlan;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchPersistenceLogic;
import de.mts.beyondstorage.neoforge.network.ServerBenchActionPayload;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.registry.ModMenus;
import de.mts.beyondstorage.neoforge.registry.ModTags;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Container menu for {@code beyondstorage:server_bench} (98 dynamic component slots, 1 cosmetic
 * bezel slot {@code 98}, 3-page drive bay matrix, persistent {@link ServerBenchBlockEntity}
 * backing, atomic non-destructive unpack/save, and server-authoritative partition registration).
 */
public final class ServerBenchMenu extends AbstractContainerMenu {
    public static final int IMAGE_WIDTH = 388;
    public static final int IMAGE_HEIGHT = 252;

    public static final int BASE_SLOT_X = 17;
    public static final int BASE_SLOT_Y = 37;
    public static final int BOARD_SLOT_X = 17;
    public static final int BOARD_SLOT_Y = 73;
    public static final int BEZEL_SLOT_X = 17;
    public static final int BEZEL_SLOT_Y = 117;

    public static final int CPU_START_X = 51;
    public static final int CPU_START_Y = 37;
    public static final int EXP_START_X = 126;
    public static final int EXP_START_Y = 37;

    public static final int RAM_START_X = 52;
    public static final int RAM_START_Y = 69;
    public static final int RAM_COLS = 12;

    public static final int DRIVE_START_X = 52;
    public static final int DRIVE_START_Y = 117;

    public static final int INV_LEFT_X = 10;
    public static final int INV_TOP_Y = 171;

    public static final int BENCH_SLOT_COUNT = ServerBenchEngine.TOTAL_BENCH_SLOTS;
    public static final int PERSISTED_SLOT_COUNT = ServerBenchEngine.TOTAL_PERSISTED_SLOTS;
    public static final int PLAYER_MAIN_END = PERSISTED_SLOT_COUNT + 27;
    public static final int PLAYER_SLOT_END = PERSISTED_SLOT_COUNT + 36;

    /**
     * Persistent state bridge shared between {@link ServerBenchMenu} and
     * {@link ServerBenchBlockEntity}.
     */
    public interface BenchStateHost {
        boolean isEditingExistingServer();

        void setEditingExistingServer(boolean editingExistingServer);

        boolean isSuppressNextUnpack();

        void setSuppressNextUnpack(boolean suppressNextUnpack);

        default void addChangeListener(java.util.function.Consumer<Container> listener) {
        }

        default void removeChangeListener(java.util.function.Consumer<Container> listener) {
        }
    }

    private static final class LocalBenchStateHost implements BenchStateHost {
        private boolean editingExistingServer;
        private boolean suppressNextUnpack;

        @Override
        public boolean isEditingExistingServer() {
            return this.editingExistingServer;
        }

        @Override
        public void setEditingExistingServer(boolean editingExistingServer) {
            this.editingExistingServer = editingExistingServer;
        }

        @Override
        public boolean isSuppressNextUnpack() {
            return this.suppressNextUnpack;
        }

        @Override
        public void setSuppressNextUnpack(boolean suppressNextUnpack) {
            this.suppressNextUnpack = suppressNextUnpack;
        }
    }

    private final ContainerLevelAccess access;
    private final Player player;
    private final SimpleContainer benchContainer;
    private final BenchStateHost stateHost;
    private final java.util.function.Consumer<Container> benchListener;

    private @Nullable HardwareLookup cachedLookup;
    private boolean unpacking;
    private ItemStack lastAssembledStack = ItemStack.EMPTY;
    private int drivePage;

    private BenchSnapshot currentSnapshot = BenchSnapshot.empty();
    private BenchLayout currentLayout = BenchLayout.STANDBY;
    private @Nullable AssembledServerResult serverPreview;
    private @Nullable BladeValidationSummary bladePreview;
    private int previewRevision;

    public ServerBenchMenu(int containerId, Inventory playerInventory) {
        this(
                containerId,
                playerInventory,
                createClientBenchContainer(),
                ContainerLevelAccess.NULL,
                new LocalBenchStateHost(),
                true
        );
    }

    private static SimpleContainer createClientBenchContainer() {
        return new SimpleContainer(PERSISTED_SLOT_COUNT);
    }

    public ServerBenchMenu(int containerId, Inventory playerInventory, RegistryFriendlyByteBuf extraData) {
        this(containerId, playerInventory);
    }

    public ServerBenchMenu(int containerId, Inventory playerInventory, ServerBenchBlockEntity blockEntity) {
        this(
                containerId,
                playerInventory,
                blockEntity.getInventory(),
                (blockEntity.getLevel() != null)
                        ? ContainerLevelAccess.create(blockEntity.getLevel(), blockEntity.getBlockPos())
                        : ContainerLevelAccess.NULL,
                blockEntity,
                false
        );
    }

    private ServerBenchMenu(
            int containerId,
            Inventory playerInventory,
            SimpleContainer benchContainer,
            ContainerLevelAccess access,
            BenchStateHost stateHost,
            boolean localContainer
    ) {
        super(ModMenus.SERVER_BENCH.get(), containerId);
        this.access = access;
        this.player = playerInventory.player;
        this.stateHost = stateHost;
        if (localContainer) {
            this.benchContainer = new SimpleContainer(PERSISTED_SLOT_COUNT) {
                @Override
                public void setChanged() {
                    super.setChanged();
                    ServerBenchMenu.this.slotsChanged(this);
                }
            };
        } else {
            this.benchContainer = benchContainer;
        }

        // Snapshot already-assembled slot 0 when reopening with suppressNextUnpack persisted,
        // so unrelated slot updates do not falsely clear the guard and unpack the server.
        if (this.stateHost.isSuppressNextUnpack()) {
            ItemStack existingBase = this.benchContainer.getItem(ServerBenchEngine.SLOT_BASE);
            if (!existingBase.isEmpty()) {
                this.lastAssembledStack = existingBase.copy();
            }
        }

        this.benchListener = this::slotsChanged;
        if (!localContainer) {
            this.stateHost.addChangeListener(this.benchListener);
        }

        addBenchSlots();
        addStandardInventorySlots(playerInventory, INV_LEFT_X, INV_TOP_Y);
        registerDataSlots();
        recomputePreview();
    }

    private void registerDataSlots() {
        addDataSlot(new DataSlot() {
            @Override
            public int get() {
                return ServerBenchMenu.this.drivePage;
            }

            @Override
            public void set(int value) {
                ServerBenchMenu.this.drivePage = Math.clamp(value, 0, ServerBenchEngine.DRIVE_PAGES - 1);
                ServerBenchMenu.this.previewRevision++;
            }
        });
        addDataSlot(new DataSlot() {
            @Override
            public int get() {
                return ServerBenchMenu.this.stateHost.isEditingExistingServer() ? 1 : 0;
            }

            @Override
            public void set(int value) {
                ServerBenchMenu.this.stateHost.setEditingExistingServer(value != 0);
                ServerBenchMenu.this.previewRevision++;
            }
        });
    }

    private void addBenchSlots() {
        // Slot 0: Base (chassis, assembled server, or blade node)
        addSlot(new BenchSlot(this.benchContainer, ServerBenchEngine.SLOT_BASE, BASE_SLOT_X, BASE_SLOT_Y));

        // Slot 1: Motherboard
        addSlot(new BenchSlot(this.benchContainer, ServerBenchEngine.SLOT_BOARD, BOARD_SLOT_X, BOARD_SLOT_Y));

        // Slots 2..5: CPUs or Blades (4 slots)
        for (int i = 0; i < ServerBenchEngine.CPU_SLOT_COUNT; i++) {
            int slotIndex = ServerBenchEngine.SLOT_CPU_START + i;
            addSlot(new BenchSlot(this.benchContainer, slotIndex, CPU_START_X + i * 18, CPU_START_Y));
        }

        // Slots 6..29: RAM (24 slots in 12x2 grid)
        for (int i = 0; i < ServerBenchEngine.RAM_SLOT_COUNT; i++) {
            int slotIndex = ServerBenchEngine.SLOT_RAM_START + i;
            int col = i % RAM_COLS;
            int row = i / RAM_COLS;
            addSlot(new BenchSlot(this.benchContainer, slotIndex, RAM_START_X + col * 18, RAM_START_Y + row * 18));
        }

        // Slots 30..37: Expansion / GPU (8 slots)
        for (int i = 0; i < ServerBenchEngine.EXP_SLOT_COUNT; i++) {
            int slotIndex = ServerBenchEngine.SLOT_EXP_START + i;
            addSlot(new BenchSlot(this.benchContainer, slotIndex, EXP_START_X + i * 18, EXP_START_Y));
        }

        // Slots 38..97: Drives (60 slots across 3 pages of 10x2)
        for (int d = 0; d < ServerBenchEngine.DRIVE_SLOT_COUNT; d++) {
            int slotIndex = ServerBenchEngine.SLOT_DRIVE_START + d;
            int local = d % ServerBenchEngine.DRIVES_PER_PAGE;
            int col = local % ServerBenchEngine.DRIVES_PER_ROW;
            int row = local / ServerBenchEngine.DRIVES_PER_ROW;
            final int driveIndex = d;
            addSlot(new BenchSlot(this.benchContainer, slotIndex, DRIVE_START_X + col * 18, DRIVE_START_Y + row * 18) {
                @Override
                public boolean isActive() {
                    return driveIndex < ServerBenchMenu.this.currentLayout.activeDriveBays()
                            && (driveIndex / ServerBenchEngine.DRIVES_PER_PAGE) == ServerBenchMenu.this.drivePage;
                }
            });
        }

        // Slot 98: Cosmetic front bezel (active exclusively in SERVER_MODE)
        addSlot(new BenchSlot(this.benchContainer, ServerBenchEngine.SLOT_BEZEL, BEZEL_SLOT_X, BEZEL_SLOT_Y));
    }

    private class BenchSlot extends Slot {
        private final int benchIndex;

        BenchSlot(Container container, int index, int x, int y) {
            super(container, index, x, y);
            this.benchIndex = index;
        }

        @Override
        public int getMaxStackSize() {
            return DriveStackingLogic.BENCH_DRIVE_BAY_SLOT_MAX_STACK;
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            return DriveStackingLogic.benchSlotMaxStackSize(this.benchIndex, stack.getMaxStackSize());
        }

        @Override
        public boolean isActive() {
            if (this.benchIndex == ServerBenchEngine.SLOT_BASE) {
                return true;
            }
            return ServerBenchMenu.this.currentLayout.isBenchSlotActive(this.benchIndex);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return ServerBenchMenu.this.isPlacementAllowedForSlot(this.benchIndex, stack);
        }
    }

    public int getDrivePage() {
        return this.drivePage;
    }

    public void setDrivePageClient(int page) {
        this.drivePage = Math.clamp(page, 0, ServerBenchEngine.DRIVE_PAGES - 1);
        this.previewRevision++;
    }

    public boolean isEditingExistingServer() {
        return this.stateHost.isEditingExistingServer();
    }

    public BenchSnapshot getCurrentSnapshot() {
        return this.currentSnapshot;
    }

    public BenchLayout getCurrentLayout() {
        return this.currentLayout;
    }

    public @Nullable AssembledServerResult getServerPreview() {
        return this.serverPreview;
    }

    public @Nullable BladeValidationSummary getBladePreview() {
        return this.bladePreview;
    }

    public int getPreviewRevision() {
        return this.previewRevision;
    }

    public boolean canBuildCurrent() {
        return switch (this.currentLayout.mode()) {
            case SERVER_MODE -> this.serverPreview != null && this.serverPreview.valid();
            case BLADE_MODE -> this.bladePreview != null && this.bladePreview.valid();
            case NONE -> false;
        };
    }

    @Override
    public boolean stillValid(Player player) {
        return AbstractContainerMenu.stillValid(this.access, player, ModBlocks.SERVER_BENCH.get());
    }

    @Override
    public void slotsChanged(Container container) {
        super.slotsChanged(container);
        if (this.unpacking || container != this.benchContainer) {
            return;
        }
        if (!this.player.level().isClientSide()) {
            tryUnpackBaseSlot();
        }
        recomputePreview();
    }

    private void tryUnpackBaseSlot() {
        ItemStack baseStack = this.benchContainer.getItem(ServerBenchEngine.SLOT_BASE);
        if (baseStack.isEmpty()) {
            this.stateHost.setSuppressNextUnpack(false);
            this.lastAssembledStack = ItemStack.EMPTY;
            this.stateHost.setEditingExistingServer(false);
            return;
        }

        if (this.stateHost.isSuppressNextUnpack()) {
            if (ItemStack.isSameItemSameComponents(baseStack, this.lastAssembledStack)) {
                return;
            }
            this.stateHost.setSuppressNextUnpack(false);
            this.lastAssembledStack = ItemStack.EMPTY;
        }

        if (!areComponentSlotsEmpty()) {
            return;
        }

        HardwareLookup lookup = getLookup();
        Identifier baseId = itemIdOf(baseStack);

        // 1. Assembled server (server_1u..4u + SERVER_HARDWARE)
        ServerHardwareComponent serverHw = baseStack.get(ModDataComponents.SERVER_HARDWARE.get());
        if (serverHw != null && ServerBenchEngine.isAssembledServerItemId(baseId)) {
            UnpackedServerPlan plan = ServerBenchEngine.unpackServer(serverHw, lookup);
            this.unpacking = true;
            try {
                this.benchContainer.setItem(ServerBenchEngine.SLOT_BASE, stackOf(plan.chassisId()));
                if (plan.boardId() != null) {
                    this.benchContainer.setItem(ServerBenchEngine.SLOT_BOARD, stackOf(plan.boardId()));
                }
                BladeSlotInput[] cpusOrBlades = plan.cpuOrBladeSlots();
                for (int i = 0; i < cpusOrBlades.length; i++) {
                    BladeSlotInput entry = cpusOrBlades[i];
                    if (entry == null) {
                        continue;
                    }
                    ItemStack st = stackOf(entry.itemId());
                    if (!st.isEmpty()) {
                        entry.bladeHardware().ifPresent(hw -> st.set(ModDataComponents.BLADE_HARDWARE.get(), hw));
                        this.benchContainer.setItem(ServerBenchEngine.SLOT_CPU_START + i, st);
                    }
                }
                Identifier[] rams = plan.ramSlots();
                for (int i = 0; i < rams.length; i++) {
                    if (rams[i] != null) {
                        this.benchContainer.setItem(ServerBenchEngine.SLOT_RAM_START + i, stackOf(rams[i]));
                    }
                }
                Identifier[] exps = plan.expansionSlots();
                for (int i = 0; i < exps.length; i++) {
                    if (exps[i] != null) {
                        this.benchContainer.setItem(ServerBenchEngine.SLOT_EXP_START + i, stackOf(exps[i]));
                    }
                }
                DriveSlotInput[] drives = plan.driveSlots();
                for (int i = 0; i < drives.length; i++) {
                    DriveSlotInput drive = drives[i];
                    if (drive == null) {
                        continue;
                    }
                    ItemStack st = stackOf(drive.itemId());
                    if (!st.isEmpty()) {
                        if (drive.partitionId() > 0L) {
                            st.set(ModDataComponents.DRIVE_PARTITION.get(), drive.partitionId());
                            st.set(DataComponents.MAX_STACK_SIZE, DriveStackingLogic.BOUND_DRIVE_MAX_STACK);
                        }
                        this.benchContainer.setItem(ServerBenchEngine.SLOT_DRIVE_START + i, st);
                    }
                }
                ServerBenchEngine.bezelToMaterialize(serverHw).ifPresent(bezelId -> {
                    ItemStack bezelStack = stackOf(bezelId);
                    if (!bezelStack.isEmpty()) {
                        this.benchContainer.setItem(ServerBenchEngine.SLOT_BEZEL, bezelStack);
                    }
                });
                this.stateHost.setEditingExistingServer(true);
            } finally {
                this.unpacking = false;
            }
            broadcastChanges();
            return;
        }

        // 2. Assembled blade node (blade_node_* + non-empty BLADE_HARDWARE)
        BladeHardwareComponent bladeHw = baseStack.get(ModDataComponents.BLADE_HARDWARE.get());
        boolean nonEmptyBlade = bladeHw != null && (!bladeHw.cpuIds().isEmpty() || !bladeHw.ramIds().isEmpty());
        if (nonEmptyBlade && isBladeItem(baseId, lookup)) {
            UnpackedBladePlan plan = ServerBenchEngine.unpackBlade(baseId, bladeHw);
            this.unpacking = true;
            try {
                ItemStack strippedBlade = baseStack.copyWithCount(1);
                strippedBlade.remove(ModDataComponents.BLADE_HARDWARE.get());
                this.benchContainer.setItem(ServerBenchEngine.SLOT_BASE, strippedBlade);

                Identifier[] cpus = plan.cpuSlots();
                for (int i = 0; i < cpus.length; i++) {
                    if (cpus[i] != null) {
                        this.benchContainer.setItem(ServerBenchEngine.SLOT_CPU_START + i, stackOf(cpus[i]));
                    }
                }
                Identifier[] rams = plan.ramSlots();
                for (int i = 0; i < rams.length; i++) {
                    if (rams[i] != null) {
                        this.benchContainer.setItem(ServerBenchEngine.SLOT_RAM_START + i, stackOf(rams[i]));
                    }
                }
                this.stateHost.setEditingExistingServer(true);
            } finally {
                this.unpacking = false;
            }
            broadcastChanges();
        }
    }

    public void handleAction(ServerPlayer serverPlayer, byte action, int value) {
        if (action == ServerBenchActionPayload.ACTION_SET_DRIVE_PAGE) {
            this.drivePage = Math.clamp(value, 0, ServerBenchEngine.DRIVE_PAGES - 1);
            this.previewRevision++;
            broadcastChanges();
            return;
        }
        if (action != ServerBenchActionPayload.ACTION_BUILD_OR_SAVE) {
            return;
        }

        if (!(serverPlayer.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        HardwareLookup lookup = buildStrictRegistryLookup(serverLevel);
        ScalingSnapshot scaling = ScalingSnapshot.fromServerConfig();
        BenchSnapshot snapshot = buildSnapshotFromContainer();
        BenchMode mode = ServerBenchEngine.detectMode(snapshot.baseId(), lookup);

        if (mode == BenchMode.SERVER_MODE) {
            AssembledServerResult dryRun = ServerBenchEngine.previewServer(snapshot, lookup, scaling);
            if (!dryRun.valid()) {
                recomputePreview();
                return;
            }
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime == null) {
                return;
            }
            AssembledServerResult assembled = ServerBenchEngine.assembleServer(
                    snapshot, lookup, scaling, runtime::allocatePartitionId
            );
            if (!assembled.valid() || assembled.targetItemId() == null || assembled.component() == null) {
                recomputePreview();
                return;
            }
            Item targetItem = itemById(assembled.targetItemId());
            if (targetItem == Items.AIR) {
                return;
            }

            List<NewlyAllocatedDrive> newDrives = assembled.newlyAllocatedDrives();
            if (!newDrives.isEmpty()) {
                runtime.runExclusiveBarrier(topo -> {
                    for (NewlyAllocatedDrive nd : newDrives) {
                        topo.registerPartition(new StoragePartition(
                                nd.partitionId(),
                                nd.resourceKind(),
                                nd.scaledCapacity(),
                                nd.idleHeatHu(),
                                nd.maxHeatHu()
                        ));
                    }
                });
            }

            ItemStack bezelStack = this.benchContainer.getItem(ServerBenchEngine.SLOT_BEZEL);
            Identifier bezelItemId = (!bezelStack.isEmpty() && bezelStack.is(ModTags.Items.SERVER_BEZELS))
                    ? itemIdOf(bezelStack)
                    : null;
            ServerHardwareComponent finalComponent = ServerBenchEngine.attachBezel(assembled.component(), bezelItemId);
            boolean bezelConsumed = finalComponent.bezelId().isPresent();

            ItemStack resultStack = new ItemStack(targetItem, 1);
            resultStack.set(ModDataComponents.SERVER_HARDWARE.get(), finalComponent);

            this.unpacking = true;
            try {
                for (int i = 0; i < BENCH_SLOT_COUNT; i++) {
                    this.benchContainer.setItem(i, ItemStack.EMPTY);
                }
                if (bezelConsumed) {
                    this.benchContainer.setItem(ServerBenchEngine.SLOT_BEZEL, ItemStack.EMPTY);
                }
                this.stateHost.setSuppressNextUnpack(true);
                this.lastAssembledStack = resultStack.copy();
                this.stateHost.setEditingExistingServer(false);
                this.benchContainer.setItem(ServerBenchEngine.SLOT_BASE, resultStack);
            } finally {
                this.unpacking = false;
            }
            recomputePreview();
            broadcastChanges();
            return;
        }

        if (mode == BenchMode.BLADE_MODE) {
            AssembledBladeResult assembled = ServerBenchEngine.assembleBlade(snapshot, lookup, scaling);
            if (!assembled.valid() || assembled.targetBladeId() == null || assembled.component() == null) {
                recomputePreview();
                return;
            }
            Item targetBlade = itemById(assembled.targetBladeId());
            if (targetBlade == Items.AIR) {
                return;
            }

            ItemStack resultStack = new ItemStack(targetBlade, 1);
            resultStack.set(ModDataComponents.BLADE_HARDWARE.get(), assembled.component());

            this.unpacking = true;
            try {
                // Consume only blade-relevant slots; leave any stray inactive slots (incl. bezel) intact to prevent item loss.
                this.benchContainer.setItem(ServerBenchEngine.SLOT_BASE, ItemStack.EMPTY);
                for (int i = ServerBenchEngine.SLOT_CPU_START; i < ServerBenchEngine.SLOT_RAM_START; i++) {
                    this.benchContainer.setItem(i, ItemStack.EMPTY);
                }
                for (int i = ServerBenchEngine.SLOT_RAM_START; i < ServerBenchEngine.SLOT_EXP_START; i++) {
                    this.benchContainer.setItem(i, ItemStack.EMPTY);
                }
                this.stateHost.setSuppressNextUnpack(true);
                this.lastAssembledStack = resultStack.copy();
                this.stateHost.setEditingExistingServer(false);
                this.benchContainer.setItem(ServerBenchEngine.SLOT_BASE, resultStack);
            } finally {
                this.unpacking = false;
            }
            recomputePreview();
            broadcastChanges();
        }
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        this.stateHost.removeChangeListener(this.benchListener);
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

        if (index < PERSISTED_SLOT_COUNT) {
            if (!moveItemStackTo(stack, PERSISTED_SLOT_COUNT, PLAYER_SLOT_END, true)) {
                return ItemStack.EMPTY;
            }
        } else {
            boolean moved = quickMoveIntoBench(stack);
            if (!moved) {
                if (index < PLAYER_MAIN_END) {
                    if (!moveItemStackTo(stack, PLAYER_MAIN_END, PLAYER_SLOT_END, false)) {
                        return ItemStack.EMPTY;
                    }
                } else if (!moveItemStackTo(stack, PERSISTED_SLOT_COUNT, PLAYER_MAIN_END, false)) {
                    return ItemStack.EMPTY;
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

    private boolean quickMoveIntoBench(ItemStack stack) {
        if (stack.is(ModTags.Items.SERVER_BEZELS)) {
            if (!ServerBenchPersistenceLogic.isBezelSlotActive(this.currentLayout.mode())) {
                return false;
            }
            return moveSingleToFirstEmpty(stack, ServerBenchEngine.SLOT_BEZEL, ServerBenchEngine.SLOT_BEZEL + 1);
        }

        HardwareLookup lookup = getLookup();
        Identifier id = itemIdOf(stack);
        if (id == null) {
            return false;
        }

        // Assembled server always targets slot 0.
        if (stack.has(ModDataComponents.SERVER_HARDWARE.get()) && ServerBenchEngine.isAssembledServerItemId(id)) {
            return moveSingleToFirstEmpty(stack, ServerBenchEngine.SLOT_BASE, ServerBenchEngine.SLOT_BASE + 1);
        }

        HardwareCategory cat = lookup.findByItem(id)
                .flatMap(HardwareDefinition::parsedCategory)
                .orElse(null);
        if (cat == null) {
            return false;
        }

        return switch (cat) {
            case CHASSIS -> moveSingleToFirstEmpty(stack, ServerBenchEngine.SLOT_BASE, ServerBenchEngine.SLOT_BASE + 1);
            case BLADE -> {
                if (this.currentLayout.mode() == BenchMode.SERVER_MODE && this.currentLayout.bladeBackplane()) {
                    yield moveSingleToFirstEmpty(stack, ServerBenchEngine.SLOT_CPU_START, ServerBenchEngine.SLOT_RAM_START);
                }
                yield moveSingleToFirstEmpty(stack, ServerBenchEngine.SLOT_BASE, ServerBenchEngine.SLOT_BASE + 1);
            }
            case BOARD -> moveSingleToFirstEmpty(stack, ServerBenchEngine.SLOT_BOARD, ServerBenchEngine.SLOT_BOARD + 1);
            case CPU -> moveSingleToFirstEmpty(stack, ServerBenchEngine.SLOT_CPU_START, ServerBenchEngine.SLOT_RAM_START);
            case RAM -> moveSingleToFirstEmpty(stack, ServerBenchEngine.SLOT_RAM_START, ServerBenchEngine.SLOT_EXP_START);
            case GPU, EXPANSION_CARD -> moveSingleToFirstEmpty(stack, ServerBenchEngine.SLOT_EXP_START, ServerBenchEngine.SLOT_DRIVE_START);
            case DRIVE -> moveSingleToFirstEmpty(stack, ServerBenchEngine.SLOT_DRIVE_START, BENCH_SLOT_COUNT);
            default -> false;
        };
    }

    /**
     * Inserts exactly one item into the first empty slot in {@code [start, end)} that passes
     * {@link Slot#mayPlace(ItemStack)}, intentionally ignoring {@link Slot#isActive()} so drives
     * populate pages 1 and 2 seamlessly while viewing page 0.
     */
    private boolean moveSingleToFirstEmpty(ItemStack source, int start, int end) {
        if (source.isEmpty()) {
            return false;
        }
        for (int i = start; i < end; i++) {
            Slot target = this.slots.get(i);
            if (!target.hasItem() && target.mayPlace(source)) {
                ItemStack single = source.split(1);
                target.setByPlayer(single);
                return true;
            }
        }
        return false;
    }

    private boolean isPlacementAllowedForSlot(int slotIndex, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (slotIndex == ServerBenchEngine.SLOT_BEZEL) {
            recomputePreviewIfNeeded();
            return ServerBenchPersistenceLogic.isBezelSlotActive(this.currentLayout.mode())
                    && stack.is(ModTags.Items.SERVER_BEZELS);
        }
        Identifier id = itemIdOf(stack);
        if (id == null) {
            return false;
        }
        if (slotIndex == ServerBenchEngine.SLOT_BASE) {
            if (stack.has(ModDataComponents.SERVER_HARDWARE.get()) && ServerBenchEngine.isAssembledServerItemId(id)) {
                return true;
            }
            HardwareLookup lookup = getLookup();
            HardwareCategory cat = lookup.findByItem(id).flatMap(HardwareDefinition::parsedCategory).orElse(null);
            return cat == HardwareCategory.CHASSIS || cat == HardwareCategory.BLADE;
        }
        recomputePreviewIfNeeded();
        return ServerBenchEngine.isSlotPlacementAllowed(
                slotIndex, id, this.currentSnapshot, this.currentLayout, getLookup()
        );
    }

    private void recomputePreviewIfNeeded() {
        if (this.currentLayout == null || this.currentSnapshot == null) {
            recomputePreview();
        }
    }

    private void recomputePreview() {
        HardwareLookup lookup = getLookup();
        ScalingSnapshot scaling = ScalingSnapshot.fromServerConfig();
        this.currentSnapshot = buildSnapshotFromContainer();
        this.currentLayout = ServerBenchEngine.computeLayout(this.currentSnapshot, lookup);
        if (this.currentLayout.mode() == BenchMode.SERVER_MODE) {
            this.serverPreview = ServerBenchEngine.previewServer(this.currentSnapshot, lookup, scaling);
            this.bladePreview = null;
        } else if (this.currentLayout.mode() == BenchMode.BLADE_MODE) {
            this.serverPreview = null;
            this.bladePreview = ServerBenchEngine.validateBlade(this.currentSnapshot, lookup, scaling);
        } else {
            this.serverPreview = null;
            this.bladePreview = null;
        }
        this.previewRevision++;
    }

    private BenchSnapshot buildSnapshotFromContainer() {
        Identifier baseId = itemIdOf(this.benchContainer.getItem(ServerBenchEngine.SLOT_BASE));
        Identifier boardId = itemIdOf(this.benchContainer.getItem(ServerBenchEngine.SLOT_BOARD));

        BladeSlotInput[] cpusOrBlades = new BladeSlotInput[ServerBenchEngine.CPU_SLOT_COUNT];
        for (int i = 0; i < ServerBenchEngine.CPU_SLOT_COUNT; i++) {
            ItemStack st = this.benchContainer.getItem(ServerBenchEngine.SLOT_CPU_START + i);
            if (!st.isEmpty()) {
                Identifier id = itemIdOf(st);
                if (id != null) {
                    BladeHardwareComponent bladeHw = st.get(ModDataComponents.BLADE_HARDWARE.get());
                    cpusOrBlades[i] = new BladeSlotInput(id, Optional.ofNullable(bladeHw));
                }
            }
        }

        Identifier[] rams = new Identifier[ServerBenchEngine.RAM_SLOT_COUNT];
        for (int i = 0; i < ServerBenchEngine.RAM_SLOT_COUNT; i++) {
            rams[i] = itemIdOf(this.benchContainer.getItem(ServerBenchEngine.SLOT_RAM_START + i));
        }

        Identifier[] exps = new Identifier[ServerBenchEngine.EXP_SLOT_COUNT];
        for (int i = 0; i < ServerBenchEngine.EXP_SLOT_COUNT; i++) {
            exps[i] = itemIdOf(this.benchContainer.getItem(ServerBenchEngine.SLOT_EXP_START + i));
        }

        DriveSlotInput[] drives = new DriveSlotInput[ServerBenchEngine.DRIVE_SLOT_COUNT];
        for (int i = 0; i < ServerBenchEngine.DRIVE_SLOT_COUNT; i++) {
            ItemStack st = this.benchContainer.getItem(ServerBenchEngine.SLOT_DRIVE_START + i);
            if (!st.isEmpty()) {
                Identifier id = itemIdOf(st);
                if (id != null) {
                    Long pid = st.get(ModDataComponents.DRIVE_PARTITION.get());
                    drives[i] = new DriveSlotInput(id, pid != null ? pid : 0L);
                }
            }
        }

        ItemStack bezelStack = this.benchContainer.getItem(ServerBenchEngine.SLOT_BEZEL);
        Optional<Identifier> bezelId = (!bezelStack.isEmpty() && bezelStack.is(ModTags.Items.SERVER_BEZELS))
                ? Optional.ofNullable(itemIdOf(bezelStack))
                : Optional.empty();

        return new BenchSnapshot(baseId, boardId, cpusOrBlades, rams, exps, drives, bezelId);
    }

    private boolean areComponentSlotsEmpty() {
        for (int i = 1; i < PERSISTED_SLOT_COUNT; i++) {
            if (!this.benchContainer.getItem(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    public HardwareLookup getHardwareLookup() {
        return getLookup();
    }

    private HardwareLookup getLookup() {
        if (this.cachedLookup == null) {
            this.cachedLookup = HardwareLookup.fromRegistry(this.player.level().registryAccess());
        }
        return this.cachedLookup;
    }

    private static HardwareLookup buildStrictRegistryLookup(ServerLevel serverLevel) {
        Registry<HardwareDefinition> registry =
                serverLevel.registryAccess().lookupOrThrow(HardwareDefinition.HARDWARE_REGISTRY_KEY);
        Map<Identifier, HardwareDefinition> map = new HashMap<>();
        for (HardwareDefinition def : registry) {
            map.put(def.item(), def);
        }
        return HardwareLookup.ofMap(map);
    }

    private static @Nullable Identifier itemIdOf(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        return BuiltInRegistries.ITEM.getKey(stack.getItem());
    }

    private static Item itemById(Identifier itemId) {
        if (!BuiltInRegistries.ITEM.containsKey(itemId)) {
            return Items.AIR;
        }
        return BuiltInRegistries.ITEM.getValue(itemId);
    }

    private static ItemStack stackOf(Identifier itemId) {
        Item item = itemById(itemId);
        return (item == Items.AIR) ? ItemStack.EMPTY : new ItemStack(item, 1);
    }

    private static boolean isBladeItem(@Nullable Identifier itemId, HardwareLookup lookup) {
        if (itemId == null) {
            return false;
        }
        Optional<HardwareCategory> cat = lookup.findByItem(itemId).flatMap(HardwareDefinition::parsedCategory);
        if (cat.isPresent()) {
            return cat.get() == HardwareCategory.BLADE;
        }
        return itemId.getNamespace().equals("beyondstorage") && itemId.getPath().startsWith("blade_node_");
    }
}
