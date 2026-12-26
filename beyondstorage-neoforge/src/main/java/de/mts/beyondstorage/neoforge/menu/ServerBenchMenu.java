package de.mts.beyondstorage.neoforge.menu;

import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.neoforge.blockentity.ServerBenchBlockEntity;
import de.mts.beyondstorage.neoforge.hardware.BezelCatalog;
import de.mts.beyondstorage.neoforge.hardware.DriveStackingLogic;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.AssembledServerResult;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchLayout;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchMode;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchSnapshot;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BladeValidationSummary;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.NewlyAllocatedDrive;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchPersistenceLogic;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchStateController;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchStateController.SlotRange;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchStateController.UnpackBlockState;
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
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Container menu for {@code beyondstorage:server_bench} (98 dynamic component slots, 1 cosmetic
 * bezel slot {@code 98}, 3-page drive bay matrix, persistent {@link ServerBenchBlockEntity}
 * backing, atomic non-destructive unpack/save, and server-authoritative partition registration).
 */
public final class ServerBenchMenu extends AbstractContainerMenu {
    public static final int IMAGE_WIDTH = de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.MAIN_W;
    public static final int IMAGE_HEIGHT = de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.MAIN_H;

    public static final int BASE_SLOT_X = de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.BASE_SLOT_X;
    public static final int BASE_SLOT_Y = de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.BASE_SLOT_Y;
    public static final int BOARD_SLOT_X = de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.BOARD_SLOT_X;
    public static final int BOARD_SLOT_Y = de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.BOARD_SLOT_Y;
    public static final int BEZEL_SLOT_X = de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.BEZEL_SLOT_X;
    public static final int BEZEL_SLOT_Y = de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.BEZEL_SLOT_Y;
    public static final int FRONT_START_X = de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.FRONT_START_X;
    public static final int FRONT_START_Y = de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.FRONT_START_Y;

    public static final int CPU_START_X = de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.CPU_START_X;
    public static final int CPU_START_Y = de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.CPU_START_Y;
    public static final int EXP_START_X = de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.EXP_START_X;
    public static final int EXP_START_Y = de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.EXP_START_Y;
    public static final int EXP_COLS = 4;

    public static final int RAM_START_X = de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.RAM_START_X;
    public static final int RAM_START_Y = de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.RAM_START_Y;
    public static final int RAM_COLS = de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.RAM_COLS;

    public static final int DRIVE_START_X = de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.DRIVE_START_X;
    public static final int DRIVE_START_Y = de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.DRIVE_START_Y;

    public static final int INV_LEFT_X = de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.INV_LEFT_X;
    public static final int INV_TOP_Y = de.mts.beyondstorage.neoforge.client.screen.ServerBenchLayoutCalculator.INV_TOP_Y;

    public static final int BENCH_SLOT_COUNT = ServerBenchEngine.TOTAL_BENCH_SLOTS;
    public static final int PERSISTED_SLOT_COUNT = ServerBenchEngine.TOTAL_PERSISTED_SLOTS;
    public static final int PLAYER_MAIN_END = PERSISTED_SLOT_COUNT + 27;
    public static final int PLAYER_SLOT_END = PERSISTED_SLOT_COUNT + 36;

    /**
     * Persistent state bridge shared between {@link ServerBenchMenu} and
     * {@link ServerBenchBlockEntity}.
     */
    public interface BenchStateHost {
        ServerBenchStateController<ItemStack> getController();

        boolean tryAutoUnpackIfEligible(@Nullable HardwareLookup lookup);

        void notifyBenchChanged();

        boolean isEditingExistingServer();

        void setEditingExistingServer(boolean editingExistingServer);

        boolean isSuppressNextUnpack();

        void setSuppressNextUnpack(boolean suppressNextUnpack);

        int getStoragePriority();

        void setStoragePriority(int priority);

        default String getCustomServerName() {
            return "";
        }

        default void setCustomServerName(String customServerName) {
        }

        default void addChangeListener(Consumer<Container> listener) {
        }

        default void removeChangeListener(Consumer<Container> listener) {
        }

        default net.minecraft.core.@Nullable BlockPos getBenchPos() {
            return null;
        }

        default boolean isAutoRefillEnabled() {
            return false;
        }

        default void setAutoRefillEnabled(boolean enabled) {
        }

        default java.util.@Nullable UUID getSelectedBlueprintId() {
            return null;
        }

        default void setSelectedBlueprintId(java.util.@Nullable UUID blueprintId) {
        }

        default boolean isPendingAutoRefillAfterTake() {
            return false;
        }

        default void setPendingAutoRefillAfterTake(boolean pending) {
        }
    }

    private static final class LocalBenchStateHost implements BenchStateHost {
        private final ServerBenchStateController<ItemStack> controller;
        private final Runnable changeNotifier;
        private boolean autoRefillEnabled;
        private java.util.@Nullable UUID selectedBlueprintId;
        private boolean pendingAutoRefillAfterTake;

        LocalBenchStateHost(SimpleContainer container, Runnable changeNotifier) {
            this.changeNotifier = changeNotifier;
            this.controller = new ServerBenchStateController<>(
                    new ServerBenchStateController.SlotStore<>() {
                        @Override
                        public ItemStack getItem(int slot) {
                            return container.getItem(slot);
                        }

                        @Override
                        public void setItemRaw(int slot, ItemStack stack) {
                            container.getItems().set(slot, stack);
                            stack.limitSize(container.getMaxStackSize(stack));
                        }
                    },
                    ServerBenchBlockEntity.ITEM_STACK_ADAPTER
            );
        }

        @Override
        public ServerBenchStateController<ItemStack> getController() {
            return this.controller;
        }

        @Override
        public boolean tryAutoUnpackIfEligible(@Nullable HardwareLookup lookup) {
            boolean unpacked = this.controller.tryAutoUnpackIfEligible(lookup);
            if (unpacked) {
                this.changeNotifier.run();
            }
            return unpacked;
        }

        @Override
        public void notifyBenchChanged() {
            this.changeNotifier.run();
        }

        @Override
        public boolean isEditingExistingServer() {
            return this.controller.isEditingExistingServer();
        }

        @Override
        public void setEditingExistingServer(boolean editingExistingServer) {
            this.controller.setEditingExistingServer(editingExistingServer);
        }

        @Override
        public boolean isSuppressNextUnpack() {
            return this.controller.isSuppressNextUnpack();
        }

        @Override
        public void setSuppressNextUnpack(boolean suppressNextUnpack) {
            this.controller.setSuppressNextUnpack(suppressNextUnpack);
        }

        @Override
        public int getStoragePriority() {
            return this.controller.getStoragePriority();
        }

        @Override
        public void setStoragePriority(int priority) {
            this.controller.setStoragePriority(priority);
        }

        @Override
        public String getCustomServerName() {
            return this.controller.getCustomServerName();
        }

        @Override
        public void setCustomServerName(String customServerName) {
            this.controller.setCustomServerName(customServerName);
        }

        @Override
        public boolean isAutoRefillEnabled() {
            return this.autoRefillEnabled;
        }

        @Override
        public void setAutoRefillEnabled(boolean enabled) {
            this.autoRefillEnabled = enabled;
        }

        @Override
        public java.util.@Nullable UUID getSelectedBlueprintId() {
            return this.selectedBlueprintId;
        }

        @Override
        public void setSelectedBlueprintId(java.util.@Nullable UUID blueprintId) {
            this.selectedBlueprintId = blueprintId;
        }

        @Override
        public boolean isPendingAutoRefillAfterTake() {
            return this.pendingAutoRefillAfterTake;
        }

        @Override
        public void setPendingAutoRefillAfterTake(boolean pending) {
            this.pendingAutoRefillAfterTake = pending;
        }
    }

    private final ContainerLevelAccess access;
    private final Player player;
    private final SimpleContainer benchContainer;
    private final BenchStateHost stateHost;
    private final boolean localContainer;
    private final Consumer<Container> benchListener;

    private @Nullable HardwareLookup cachedLookup;
    private int drivePage;
    private int batchMultiplier = 1;
    private String lastStatusCode = "";
    private int telemetryTickCounter;
    private boolean initialTelemetrySent;
    private boolean autoRefillGuard;
    private de.mts.beyondstorage.neoforge.network.@Nullable ServerBenchTelemetryPayload lastSentTelemetry;

    private BenchSnapshot currentSnapshot = BenchSnapshot.empty();
    private BenchLayout currentLayout = BenchLayout.STANDBY;
    private @Nullable AssembledServerResult serverPreview;
    private @Nullable BladeValidationSummary bladePreview;
    private UnpackBlockState unpackBlockState = UnpackBlockState.NONE;
    private int previewRevision;

    public ServerBenchMenu(int containerId, Inventory playerInventory) {
        this(
                containerId,
                playerInventory,
                null,
                ContainerLevelAccess.NULL,
                null,
                true
        );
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
            @Nullable SimpleContainer providedContainer,
            ContainerLevelAccess access,
            @Nullable BenchStateHost providedHost,
            boolean localContainer
    ) {
        super(ModMenus.SERVER_BENCH.get(), containerId);
        this.access = access;
        this.player = playerInventory.player;
        this.localContainer = localContainer;

        if (localContainer || providedContainer == null || providedHost == null) {
            LocalBenchStateHost[] hostRef = new LocalBenchStateHost[1];
            this.benchContainer = new SimpleContainer(PERSISTED_SLOT_COUNT) {
                @Override
                public void setItem(int slot, ItemStack stack) {
                    if (hostRef[0] != null) {
                        hostRef[0].getController().onSlotSet(slot, stack);
                    }
                    super.setItem(slot, stack);
                }

                @Override
                public ItemStack removeItem(int slot, int amount) {
                    ItemStack removed = super.removeItem(slot, amount);
                    if (!removed.isEmpty() && hostRef[0] != null) {
                        hostRef[0].getController().onSlotRemoved(slot);
                    }
                    return removed;
                }

                @Override
                public void clearContent() {
                    if (hostRef[0] != null) {
                        hostRef[0].getController().onCleared();
                    }
                    super.clearContent();
                }

                @Override
                public void setChanged() {
                    super.setChanged();
                    ServerBenchMenu.this.slotsChanged(this);
                }
            };
            LocalBenchStateHost localHost = new LocalBenchStateHost(
                    this.benchContainer,
                    () -> ServerBenchMenu.this.slotsChanged(this.benchContainer)
            );
            hostRef[0] = localHost;
            this.stateHost = localHost;
        } else {
            this.benchContainer = providedContainer;
            this.stateHost = providedHost;
        }

        addBenchSlots();
        addStandardInventorySlots(playerInventory, INV_LEFT_X, INV_TOP_Y);
        registerDataSlots();

        this.benchListener = this::slotsChanged;
        if (!this.localContainer) {
            this.stateHost.addChangeListener(this.benchListener);
            if (!this.player.level().isClientSide()) {
                this.stateHost.tryAutoUnpackIfEligible(getLookup());
            }
        }
        recomputeValidation();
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
        addDataSlot(new DataSlot() {
            @Override
            public int get() {
                return ServerBenchMenu.this.stateHost.isSuppressNextUnpack() ? 1 : 0;
            }

            @Override
            public void set(int value) {
                ServerBenchMenu.this.stateHost.setSuppressNextUnpack(value != 0);
                ServerBenchMenu.this.recomputeValidation();
            }
        });
        addDataSlot(new DataSlot() {
            @Override
            public int get() {
                return ServerBenchMenu.this.stateHost.getStoragePriority();
            }

            @Override
            public void set(int value) {
                ServerBenchMenu.this.stateHost.setStoragePriority(value);
                ServerBenchMenu.this.recomputeValidation();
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

        // Slots 30..37: Expansion / GPU (8 slots in 4x2 grid)
        for (int i = 0; i < ServerBenchEngine.EXP_SLOT_COUNT; i++) {
            int slotIndex = ServerBenchEngine.SLOT_EXP_START + i;
            int col = i % EXP_COLS;
            int row = i / EXP_COLS;
            addSlot(new BenchSlot(this.benchContainer, slotIndex, EXP_START_X + col * 18, EXP_START_Y + row * 18));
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
                    // Always keep occupied drive bays visible/removable on their page even when layout shrinks.
                    return (driveIndex < ServerBenchMenu.this.currentLayout.activeDriveBays() || this.hasItem())
                            && (driveIndex / ServerBenchEngine.DRIVES_PER_PAGE) == ServerBenchMenu.this.drivePage;
                }
            });
        }

        // Slot 98: Cosmetic front bezel (active in SERVER_MODE, or removable whenever occupied)
        addSlot(new BenchSlot(this.benchContainer, ServerBenchEngine.SLOT_BEZEL, BEZEL_SLOT_X, BEZEL_SLOT_Y));

        // Slots 99..102: Front modules (2x2 grid, active in SERVER_MODE up to chassis frontSlots)
        for (int f = 0; f < ServerBenchEngine.FRONT_SLOT_COUNT; f++) {
            int slotIndex = ServerBenchEngine.SLOT_FRONT_START + f;
            int col = f % 2;
            int row = f / 2;
            addSlot(new BenchSlot(this.benchContainer, slotIndex, FRONT_START_X + col * 18, FRONT_START_Y + row * 18));
        }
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
            // Never trap leftover items in an invisible, unclickable slot when layout shrinks to STANDBY.
            return ServerBenchMenu.this.currentLayout.isBenchSlotActive(this.benchIndex) || this.hasItem();
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return ServerBenchMenu.this.isPlacementAllowedForSlot(this.benchIndex, stack);
        }

        @Override
        public void onTake(Player takingPlayer, ItemStack stack) {
            super.onTake(takingPlayer, stack);
            if (this.benchIndex == ServerBenchEngine.SLOT_BASE
                    && takingPlayer instanceof ServerPlayer sp
                    && !this.hasItem()) {
                ServerBenchMenu.this.triggerPendingAutoRefillIfNeeded(sp);
            }
        }
    }

    public net.minecraft.core.@Nullable BlockPos getBenchPos() {
        return this.stateHost.getBenchPos();
    }

    public int getDrivePage() {
        return this.drivePage;
    }

    public void setDrivePageClient(int page) {
        this.drivePage = Math.clamp(page, 0, ServerBenchEngine.DRIVE_PAGES - 1);
        this.previewRevision++;
    }

    public int getStoragePriority() {
        return this.stateHost.getStoragePriority();
    }

    public void adjustStoragePriorityClient(int delta) {
        int clamped = Math.clamp(
                this.stateHost.getStoragePriority() + delta,
                de.mts.beyondstorage.neoforge.component.ServerHardwareComponent.MIN_STORAGE_PRIORITY,
                de.mts.beyondstorage.neoforge.component.ServerHardwareComponent.MAX_STORAGE_PRIORITY
        );
        this.stateHost.setStoragePriority(clamped);
        this.recomputeValidation();
    }

    public String getCustomServerName() {
        return this.stateHost.getCustomServerName();
    }

    public void setCustomServerNameClient(String name) {
        this.stateHost.setCustomServerName(de.mts.beyondstorage.core.rack.ServerIdentity.sanitizeCustomName(name));
    }

    public boolean isEditingExistingServer() {
        return this.stateHost.isEditingExistingServer();
    }

    public boolean isUnpackBlockedByOccupiedSlots() {
        return this.unpackBlockState != UnpackBlockState.NONE;
    }

    public UnpackBlockState getUnpackBlockState() {
        return this.unpackBlockState;
    }

    public boolean hasOccupiedDriveOutsideCurrentPage() {
        for (int d = 0; d < ServerBenchEngine.DRIVE_SLOT_COUNT; d++) {
            if ((d / ServerBenchEngine.DRIVES_PER_PAGE) == this.drivePage) {
                continue;
            }
            if (!this.benchContainer.getItem(ServerBenchEngine.SLOT_DRIVE_START + d).isEmpty()) {
                return true;
            }
        }
        return false;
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
        if (this.unpackBlockState != UnpackBlockState.NONE) {
            return false;
        }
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
        if (container != this.benchContainer) {
            super.slotsChanged(container);
            return;
        }
        ServerBenchStateController<ItemStack> controller = this.stateHost.getController();
        if (controller.isUnpackingGuardActive() || controller.isLoading()) {
            return;
        }
        if (this.localContainer && !this.player.level().isClientSide()) {
            controller.sanitizeSuppressAgainstBaseSlot();
            controller.tryAutoUnpackIfEligible(getLookup());
        }
        recomputeValidation();
        broadcastChanges();
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (this.player instanceof ServerPlayer serverPlayer && !serverPlayer.level().isClientSide()) {
            if (!this.initialTelemetrySent || (++this.telemetryTickCounter >= 5)) {
                this.telemetryTickCounter = 0;
                pushTelemetryIfChanged(serverPlayer, false);
            }
        }
    }

    public void handleAction(ServerPlayer serverPlayer, byte action, int value) {
        handleAction(serverPlayer, action, value, "");
    }

    public void handleAction(ServerPlayer serverPlayer, byte action, int value, String text) {
        if (action == ServerBenchActionPayload.ACTION_SET_DRIVE_PAGE) {
            this.drivePage = Math.clamp(value, 0, ServerBenchEngine.DRIVE_PAGES - 1);
            this.previewRevision++;
            broadcastChanges();
            return;
        }
        if (action == ServerBenchActionPayload.ACTION_ADJUST_PRIORITY) {
            int next = Math.clamp(
                    this.stateHost.getStoragePriority() + value,
                    de.mts.beyondstorage.neoforge.component.ServerHardwareComponent.MIN_STORAGE_PRIORITY,
                    de.mts.beyondstorage.neoforge.component.ServerHardwareComponent.MAX_STORAGE_PRIORITY
            );
            this.stateHost.setStoragePriority(next);
            this.stateHost.notifyBenchChanged();
            recomputeValidation();
            broadcastChanges();
            return;
        }
        if (action == ServerBenchActionPayload.ACTION_SET_BATCH_MULTIPLIER) {
            this.batchMultiplier = de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBenchBlueprintService
                    .normalizeBatchMultiplier(value);
            pushTelemetryIfChanged(serverPlayer, true);
            return;
        }
        if (action == ServerBenchActionPayload.ACTION_TOGGLE_AUTO_REFILL) {
            this.stateHost.setAutoRefillEnabled(!this.stateHost.isAutoRefillEnabled());
            this.stateHost.notifyBenchChanged();
            pushTelemetryIfChanged(serverPlayer, true);
            return;
        }
        if (action == ServerBenchActionPayload.ACTION_SET_SERVER_NAME) {
            String sanitized = de.mts.beyondstorage.core.rack.ServerIdentity.sanitizeCustomName(text);
            this.stateHost.setCustomServerName(sanitized);
            this.stateHost.notifyBenchChanged();
            recomputeValidation();
            broadcastChanges();
            pushTelemetryIfChanged(serverPlayer, true);
            return;
        }

        if (!(serverPlayer.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            if (action != ServerBenchActionPayload.ACTION_BUILD_OR_SAVE) {
                this.lastStatusCode = de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBenchBlueprintService.STATUS_OFFLINE;
                pushTelemetryIfChanged(serverPlayer, true);
            }
            return;
        }

        switch (action) {
            case ServerBenchActionPayload.ACTION_BUILD_OR_SAVE -> {
                boolean wasEditing = this.stateHost.isEditingExistingServer();
                BenchMode modeBefore = this.currentLayout.mode();
                HardwareLookup lookup = buildStrictRegistryLookup(serverLevel);
                ScalingSnapshot scaling = ScalingSnapshot.fromServerConfig();
                boolean built = this.stateHost.getController().buildOrSave(
                        lookup,
                        scaling,
                        runtime::allocatePartitionId,
                        newDrives -> registerNewPartitions(runtime, newDrives)
                );
                if (built) {
                    boolean armAutoRefill = !wasEditing
                            && modeBefore == BenchMode.SERVER_MODE
                            && this.stateHost.isAutoRefillEnabled()
                            && this.stateHost.getSelectedBlueprintId() != null;
                    this.stateHost.setPendingAutoRefillAfterTake(armAutoRefill);
                    this.stateHost.notifyBenchChanged();
                }
                recomputeValidation();
                broadcastChanges();
                pushTelemetryIfChanged(serverPlayer, true);
            }
            case ServerBenchActionPayload.ACTION_SAVE_BLUEPRINT -> {
                handleSaveBlueprint(serverLevel, runtime, text);
                pushTelemetryIfChanged(serverPlayer, true);
            }
            case ServerBenchActionPayload.ACTION_DELETE_BLUEPRINT -> {
                java.util.UUID id = parseUuidOrNull(text);
                if (id != null && runtime.deleteServerBlueprint(id)) {
                    if (id.equals(this.stateHost.getSelectedBlueprintId())) {
                        this.stateHost.setSelectedBlueprintId(null);
                        this.stateHost.setPendingAutoRefillAfterTake(false);
                    }
                    this.lastStatusCode = de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBenchBlueprintService.STATUS_DELETED;
                }
                pushTelemetryIfChanged(serverPlayer, true);
            }
            case ServerBenchActionPayload.ACTION_SELECT_BLUEPRINT -> {
                java.util.UUID id = parseUuidOrNull(text);
                this.stateHost.setSelectedBlueprintId(id);
                this.stateHost.setPendingAutoRefillAfterTake(false);
                this.stateHost.notifyBenchChanged();
                pushTelemetryIfChanged(serverPlayer, true);
            }
            case ServerBenchActionPayload.ACTION_AUTO_FILL_BLUEPRINT -> {
                java.util.UUID id = parseUuidOrNull(text);
                if (id == null) {
                    id = this.stateHost.getSelectedBlueprintId();
                }
                if (id == null) {
                    this.lastStatusCode = de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBenchBlueprintService.STATUS_NO_BLUEPRINT;
                } else {
                    this.stateHost.setSelectedBlueprintId(id);
                    runAutoFillForBlueprint(serverPlayer, serverLevel, runtime, id);
                }
                recomputeValidation();
                broadcastChanges();
                pushTelemetryIfChanged(serverPlayer, true);
            }
            case ServerBenchActionPayload.ACTION_CRAFT_MISSING -> {
                java.util.UUID id = parseUuidOrNull(text);
                if (id == null) {
                    id = this.stateHost.getSelectedBlueprintId();
                }
                de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint bp =
                        (id != null) ? runtime.getServerBlueprint(id) : null;
                net.minecraft.core.BlockPos pos = getBenchPos();
                if (bp == null || pos == null) {
                    this.lastStatusCode = de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBenchBlueprintService.STATUS_NO_BLUEPRINT;
                } else {
                    de.mts.beyondstorage.neoforge.runtime.NodePos benchPos =
                            de.mts.beyondstorage.neoforge.runtime.NodePos.of(serverLevel.dimension(), pos);
                    var res = de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBenchBlueprintService
                            .craftMissingComponents(serverPlayer, benchPos, bp, this.batchMultiplier, runtime);
                    this.lastStatusCode = res.statusCode();
                }
                pushTelemetryIfChanged(serverPlayer, true);
            }
            case ServerBenchActionPayload.ACTION_DRAWER_PICKUP -> {
                handleDrawerPickup(serverPlayer, serverLevel, runtime, text, value);
                broadcastChanges();
                pushTelemetryIfChanged(serverPlayer, true);
            }
            case ServerBenchActionPayload.ACTION_DRAWER_QUICK_INSERT_BENCH -> {
                handleDrawerQuickInsert(serverPlayer, serverLevel, runtime, text);
                recomputeValidation();
                broadcastChanges();
                pushTelemetryIfChanged(serverPlayer, true);
            }
            case ServerBenchActionPayload.ACTION_DRAWER_RETURN_CARRIED -> {
                handleDrawerReturnCarried(serverPlayer, serverLevel, runtime);
                broadcastChanges();
                pushTelemetryIfChanged(serverPlayer, true);
            }
            default -> {
            }
        }
    }

    private void handleDrawerPickup(
            ServerPlayer serverPlayer,
            ServerLevel serverLevel,
            BeyondStorageRuntimeManager runtime,
            String rawItemId,
            int requestedAmount
    ) {
        net.minecraft.core.BlockPos pos = getBenchPos();
        Identifier itemId = Identifier.tryParse(rawItemId);
        if (pos == null || itemId == null) {
            return;
        }
        HardwareLookup lookup = buildStrictRegistryLookup(serverLevel);
        if (!de.mts.beyondstorage.neoforge.hardware.ServerBenchSmartFilterBridge
                .hardwareItemPredicate(lookup).test(itemId)) {
            return;
        }
        net.minecraft.world.item.Item item = BuiltInRegistries.ITEM.getValue(itemId);
        if (item == net.minecraft.world.item.Items.AIR) {
            return;
        }
        ItemStack carried = getCarried();
        int maxStack = Math.max(1, item.getDefaultInstance().getMaxStackSize());
        int room;
        if (carried.isEmpty()) {
            room = maxStack;
        } else if (carried.is(item) && carried.isComponentsPatchEmpty()) {
            room = Math.max(0, carried.getMaxStackSize() - carried.getCount());
        } else {
            return;
        }
        int want = Math.min(room, Math.max(1, requestedAmount <= 1 ? 1 : maxStack));
        if (want <= 0) {
            return;
        }
        de.mts.beyondstorage.neoforge.runtime.NodePos benchPos =
                de.mts.beyondstorage.neoforge.runtime.NodePos.of(serverLevel.dimension(), pos);
        BeyondStorageRuntimeManager.BenchNetworkQueryResult netQuery = runtime.queryBenchNetwork(benchPos, java.util.Set.of());
        if (!netQuery.online() || !netQuery.powered() || netQuery.hasPortDeficit() || netQuery.networkId() <= 0L) {
            return;
        }
        int extracted = runtime.extractPlainItemForBench(netQuery.networkId(), itemId, want);
        if (extracted <= 0) {
            return;
        }
        if (carried.isEmpty()) {
            setCarried(new ItemStack(item, extracted));
        } else {
            carried.grow(extracted);
            setCarried(carried);
        }
    }

    private void handleDrawerQuickInsert(
            ServerPlayer serverPlayer,
            ServerLevel serverLevel,
            BeyondStorageRuntimeManager runtime,
            String rawItemId
    ) {
        net.minecraft.core.BlockPos pos = getBenchPos();
        Identifier itemId = Identifier.tryParse(rawItemId);
        if (pos == null || itemId == null) {
            return;
        }
        HardwareLookup lookup = buildStrictRegistryLookup(serverLevel);
        if (!de.mts.beyondstorage.neoforge.hardware.ServerBenchSmartFilterBridge
                .hardwareItemPredicate(lookup).test(itemId)) {
            return;
        }
        net.minecraft.world.item.Item item = BuiltInRegistries.ITEM.getValue(itemId);
        if (item == net.minecraft.world.item.Items.AIR) {
            return;
        }
        ItemStack probe = new ItemStack(item, 1);
        SlotRange range = this.stateHost.getController().quickMoveTargetRange(probe, this.currentLayout, lookup);
        if (range == null) {
            return;
        }
        Slot targetSlot = null;
        for (int i = range.startInclusive(); i < range.endExclusive(); i++) {
            Slot s = this.slots.get(i);
            if (!s.hasItem() && s.mayPlace(probe)) {
                targetSlot = s;
                break;
            }
        }
        if (targetSlot == null) {
            return;
        }
        de.mts.beyondstorage.neoforge.runtime.NodePos benchPos =
                de.mts.beyondstorage.neoforge.runtime.NodePos.of(serverLevel.dimension(), pos);
        BeyondStorageRuntimeManager.BenchNetworkQueryResult netQuery = runtime.queryBenchNetwork(benchPos, java.util.Set.of());
        if (!netQuery.online() || !netQuery.powered() || netQuery.hasPortDeficit() || netQuery.networkId() <= 0L) {
            return;
        }
        int extracted = runtime.extractPlainItemForBench(netQuery.networkId(), itemId, 1);
        if (extracted > 0) {
            targetSlot.setByPlayer(new ItemStack(item, 1));
            this.stateHost.notifyBenchChanged();
        }
    }

    private void handleDrawerReturnCarried(
            ServerPlayer serverPlayer,
            ServerLevel serverLevel,
            BeyondStorageRuntimeManager runtime
    ) {
        ItemStack carried = getCarried();
        net.minecraft.core.BlockPos pos = getBenchPos();
        if (carried.isEmpty() || pos == null || !carried.isComponentsPatchEmpty()) {
            return;
        }
        Identifier itemId = itemIdOf(carried);
        if (itemId == null) {
            return;
        }
        de.mts.beyondstorage.neoforge.runtime.NodePos benchPos =
                de.mts.beyondstorage.neoforge.runtime.NodePos.of(serverLevel.dimension(), pos);
        BeyondStorageRuntimeManager.BenchNetworkQueryResult netQuery = runtime.queryBenchNetwork(benchPos, java.util.Set.of());
        if (!netQuery.online() || !netQuery.powered() || netQuery.hasPortDeficit() || netQuery.networkId() <= 0L) {
            return;
        }
        int inserted = runtime.insertPlainItemForBench(netQuery.networkId(), itemId, carried.getCount());
        if (inserted > 0) {
            carried.shrink(inserted);
            setCarried(carried.isEmpty() ? ItemStack.EMPTY : carried);
        }
    }

    private void handleSaveBlueprint(ServerLevel serverLevel, BeyondStorageRuntimeManager runtime, String rawName) {
        de.mts.beyondstorage.neoforge.component.ServerHardwareComponent hw = null;
        ItemStack base = this.benchContainer.getItem(ServerBenchEngine.SLOT_BASE);
        if (!base.isEmpty()) {
            hw = base.get(ModDataComponents.SERVER_HARDWARE.get());
        }
        if (hw == null) {
            recomputeValidation();
            if (this.currentLayout.mode() == BenchMode.SERVER_MODE
                    && this.serverPreview != null
                    && this.serverPreview.valid()) {
                HardwareLookup lookup = buildStrictRegistryLookup(serverLevel);
                ScalingSnapshot scaling = ScalingSnapshot.fromServerConfig();
                // Preview-only conversion without allocating any real storage partitions!
                long[] syntheticCounter = {0L};
                AssembledServerResult simulated = ServerBenchEngine.assembleServer(
                        this.currentSnapshot,
                        lookup,
                        scaling,
                        () -> ++syntheticCounter[0]
                );
                if (simulated.valid() && simulated.component() != null) {
                    hw = simulated.component();
                }
            }
        }
        if (hw == null) {
            this.lastStatusCode = de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBenchBlueprintService.STATUS_SAVE_INVALID;
            return;
        }
        java.util.UUID newId = java.util.UUID.randomUUID();
        String name = de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint.sanitizeName(rawName);
        de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint bp =
                de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint.fromHardwareComponent(newId, name, hw);
        if (runtime.saveServerBlueprint(bp)) {
            this.stateHost.setSelectedBlueprintId(bp.blueprintId());
            this.lastStatusCode = de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBenchBlueprintService.STATUS_SAVED;
        } else {
            this.lastStatusCode = de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBenchBlueprintService.STATUS_SAVE_LIMIT;
        }
    }

    private void runAutoFillForBlueprint(
            ServerPlayer serverPlayer,
            ServerLevel serverLevel,
            BeyondStorageRuntimeManager runtime,
            java.util.UUID blueprintId
    ) {
        net.minecraft.core.BlockPos pos = getBenchPos();
        de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint bp = runtime.getServerBlueprint(blueprintId);
        if (bp == null || pos == null) {
            this.lastStatusCode = de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBenchBlueprintService.STATUS_NO_BLUEPRINT;
            return;
        }
        this.stateHost.setPendingAutoRefillAfterTake(false);
        de.mts.beyondstorage.neoforge.runtime.NodePos benchPos =
                de.mts.beyondstorage.neoforge.runtime.NodePos.of(serverLevel.dimension(), pos);
        HardwareLookup lookup = buildStrictRegistryLookup(serverLevel);
        var result = de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBenchBlueprintService.autoFillBlueprint(
                serverPlayer,
                benchPos,
                this.benchContainer,
                this.stateHost.getController(),
                bp,
                lookup,
                runtime
        );
        this.lastStatusCode = result.statusCode();
        this.stateHost.notifyBenchChanged();
    }

    private void triggerPendingAutoRefillIfNeeded(ServerPlayer serverPlayer) {
        if (this.autoRefillGuard || !this.stateHost.isPendingAutoRefillAfterTake()) {
            return;
        }
        this.stateHost.setPendingAutoRefillAfterTake(false);
        if (!this.stateHost.isAutoRefillEnabled()) {
            return;
        }
        java.util.UUID selectedId = this.stateHost.getSelectedBlueprintId();
        if (selectedId == null || !(serverPlayer.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return;
        }
        this.autoRefillGuard = true;
        try {
            runAutoFillForBlueprint(serverPlayer, serverLevel, runtime, selectedId);
            recomputeValidation();
            broadcastChanges();
            pushTelemetryIfChanged(serverPlayer, true);
        } finally {
            this.autoRefillGuard = false;
        }
    }

    private void pushTelemetryIfChanged(ServerPlayer serverPlayer, boolean force) {
        if (!(serverPlayer.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        de.mts.beyondstorage.neoforge.network.ServerBenchTelemetryPayload payload =
                buildTelemetry(serverPlayer, serverLevel);
        if (force || !this.initialTelemetrySent || !java.util.Objects.equals(payload, this.lastSentTelemetry)) {
            this.initialTelemetrySent = true;
            this.lastSentTelemetry = payload;
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(serverPlayer, payload);
        }
    }

    private de.mts.beyondstorage.neoforge.network.ServerBenchTelemetryPayload buildTelemetry(
            ServerPlayer serverPlayer,
            ServerLevel serverLevel
    ) {
        net.minecraft.core.BlockPos pos = getBenchPos();
        if (pos == null) {
            pos = serverPlayer.blockPosition();
        }
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        List<de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint> blueprints =
                (runtime != null) ? runtime.listServerBlueprints() : List.of();
        java.util.Set<Identifier> allReqIds =
                de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBenchBlueprintService.collectItemIds(blueprints);
        de.mts.beyondstorage.neoforge.runtime.NodePos benchPos =
                de.mts.beyondstorage.neoforge.runtime.NodePos.of(serverLevel.dimension(), pos);
        BeyondStorageRuntimeManager.BenchNetworkQueryResult netQuery =
                (runtime != null)
                        ? runtime.queryBenchNetwork(benchPos, allReqIds)
                        : BeyondStorageRuntimeManager.BenchNetworkQueryResult.OFFLINE;
        Map<Identifier, Integer> invCounts =
                de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBenchBlueprintService
                        .countBlankItemsInInventory(serverPlayer.getInventory());

        java.util.UUID selectedId = this.stateHost.getSelectedBlueprintId();
        List<de.mts.beyondstorage.neoforge.network.ServerBenchTelemetryPayload.BlueprintSummaryEntry> summaries =
                new java.util.ArrayList<>(blueprints.size());
        List<de.mts.beyondstorage.neoforge.network.ServerBenchTelemetryPayload.BomEntry> bomEntries = List.of();

        for (de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint bp : blueprints) {
            var avail = de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBenchBlueprintService
                    .computeAvailability(bp, netQuery.visibleCounts(), invCounts, netQuery.craftableIds(), this.batchMultiplier);
            summaries.add(new de.mts.beyondstorage.neoforge.network.ServerBenchTelemetryPayload.BlueprintSummaryEntry(
                    bp.blueprintId(), bp.name(), bp.inferHeightLabel(), avail.totalMissingTypes(), avail.ready()
            ));
            if (selectedId != null && selectedId.equals(bp.blueprintId())) {
                bomEntries = new java.util.ArrayList<>(avail.entries().size());
                for (var e : avail.entries()) {
                    bomEntries.add(new de.mts.beyondstorage.neoforge.network.ServerBenchTelemetryPayload.BomEntry(
                            e.itemId(), e.requiredPerUnit(), e.inNetwork(), e.inInventory(), e.missing(), e.craftable()
                    ));
                }
            }
        }

        HardwareLookup lookup = buildStrictRegistryLookup(serverLevel);
        List<de.mts.beyondstorage.neoforge.network.ServerBenchTelemetryPayload.NetworkComponentEntry> drawerStock =
                (runtime != null && netQuery.online() && netQuery.powered() && !netQuery.hasPortDeficit())
                        ? runtime.queryBenchHardwareStock(
                                benchPos,
                                de.mts.beyondstorage.neoforge.hardware.ServerBenchSmartFilterBridge.hardwareItemPredicate(lookup)
                        )
                        : List.of();

        return new de.mts.beyondstorage.neoforge.network.ServerBenchTelemetryPayload(
                pos,
                netQuery.networkId(),
                netQuery.online(),
                netQuery.powered(),
                netQuery.hasPortDeficit(),
                this.stateHost.isAutoRefillEnabled(),
                selectedId != null ? selectedId.toString() : "",
                this.batchMultiplier,
                this.lastStatusCode,
                summaries,
                bomEntries,
                this.stateHost.getCustomServerName(),
                drawerStock
        );
    }

    private static java.util.@Nullable UUID parseUuidOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return java.util.UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static void registerNewPartitions(BeyondStorageRuntimeManager runtime, List<NewlyAllocatedDrive> newDrives) {
        if (newDrives.isEmpty()) {
            return;
        }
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

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!this.localContainer) {
            this.stateHost.removeChangeListener(this.benchListener);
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
        if (index == ServerBenchEngine.SLOT_BASE
                && !slot.hasItem()
                && player instanceof ServerPlayer serverPlayer) {
            triggerPendingAutoRefillIfNeeded(serverPlayer);
        }
        return copy;
    }

    private boolean quickMoveIntoBench(ItemStack stack) {
        SlotRange range = this.stateHost.getController()
                .quickMoveTargetRange(stack, this.currentLayout, getLookup());
        if (range == null) {
            return false;
        }
        return moveSingleToFirstEmpty(stack, range.startInclusive(), range.endExclusive());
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
            recomputeValidationIfNeeded();
            return ServerBenchPersistenceLogic.isBezelSlotActive(this.currentLayout.mode())
                    && (stack.is(ModTags.Items.SERVER_BEZELS) || BezelCatalog.isBezelItemId(itemIdOf(stack)));
        }
        Identifier id = itemIdOf(stack);
        if (id == null) {
            return false;
        }
        if (slotIndex == ServerBenchEngine.SLOT_BASE) {
            if (stack.has(ModDataComponents.SERVER_HARDWARE.get()) && ServerBenchEngine.isAssembledServerItemId(id)) {
                return true;
            }
            return ServerBenchEngine.isSlotPlacementAllowed(
                    slotIndex, id, this.currentSnapshot, this.currentLayout, getLookup()
            );
        }
        recomputeValidationIfNeeded();
        return ServerBenchEngine.isSlotPlacementAllowed(
                slotIndex, id, this.currentSnapshot, this.currentLayout, getLookup()
        );
    }

    private void recomputeValidationIfNeeded() {
        if (this.currentLayout == null || this.currentSnapshot == null) {
            recomputeValidation();
        }
    }

    public void recomputeValidation() {
        HardwareLookup lookup = getLookup();
        ScalingSnapshot scaling = ScalingSnapshot.fromServerConfig();
        ServerBenchStateController<ItemStack> controller = this.stateHost.getController();
        this.currentSnapshot = controller.buildSnapshot();
        this.currentLayout = ServerBenchEngine.computeLayout(this.currentSnapshot, lookup);
        this.unpackBlockState = controller.getUnpackBlockState(lookup);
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
        Registry<de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition> registry =
                serverLevel.registryAccess().lookupOrThrow(de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition.HARDWARE_REGISTRY_KEY);
        Map<Identifier, de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition> map = new HashMap<>();
        for (de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition def : registry) {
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
}
