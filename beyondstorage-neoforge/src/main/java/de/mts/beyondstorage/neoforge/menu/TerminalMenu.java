package de.mts.beyondstorage.neoforge.menu;

import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import de.mts.beyondstorage.neoforge.network.TerminalActionPayload;
import de.mts.beyondstorage.neoforge.network.TerminalSnapshotPayload;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModMenus;
import de.mts.beyondstorage.neoforge.runtime.AccessPointRegistry;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.Optional;

/**
 * Unified 3-tab container menu shared by {@code terminal}, 1U {@code rack_terminal} KVM console,
 * and wireless {@code network_tablet}.
 *
 * <p>Slot layout:
 * <ul>
 *     <li>Slot {@code 0}: Crafting output ({@link ResultSlot}, active on Tab 2) with auto-refill</li>
 *     <li>Slots {@code 1..9}: {@code 3x3} crafting grid (active on Tab 2)</li>
 *     <li>Slots {@code 10..45}: 36 player inventory slots (active on Tabs 1 &amp; 2)</li>
 * </ul>
 */
public final class TerminalMenu extends AbstractContainerMenu {
    public static final int IMAGE_WIDTH = 360;
    public static final int IMAGE_HEIGHT = 244;

    public static final int TAB_STORAGE = 0;
    public static final int TAB_CRAFTING = 1;
    public static final int TAB_NETWORK_INFO = 2;

    public static final int CRAFT_GRID_X = 24;
    public static final int CRAFT_GRID_Y = 58;
    public static final int CRAFT_RESULT_X = 114;
    public static final int CRAFT_RESULT_Y = 76;
    public static final int INV_LEFT_X = 16;
    public static final int INV_TOP_Y = 162;

    public static final int RESULT_SLOT = 0;
    public static final int CRAFT_START = 1;
    public static final int CRAFT_END = 10;
    public static final int PLAYER_INV_START = 10;
    public static final int PLAYER_MAIN_END = 37;
    public static final int PLAYER_INV_END = 46;

    public static final int POLL_INTERVAL_TICKS = 5;
    private static final int TABLET_RANGE_CHECK_INTERVAL = 20;
    private static final double MAX_BLOCK_DISTANCE_SQR = 64.0;

    private final TerminalAccessContext accessContext;
    private final Player player;
    private final TransientCraftingContainer craftSlots = new TransientCraftingContainer(this, 3, 3);
    private final ResultContainer resultSlots = new ResultContainer();

    private int activeTab = TAB_STORAGE;
    private int ticksSinceLastPoll;
    private int ticksSinceTabletCheck;
    private boolean initialSent;
    private boolean forceSync;
    private int cachedApDistance = -1;
    private int cachedApRange;
    private boolean tabletStillConnected = true;
    private @Nullable TerminalSnapshotPayload lastSentPayload;

    public TerminalMenu(int containerId, Inventory playerInventory, TerminalAccessContext accessContext) {
        super(ModMenus.TERMINAL.get(), containerId);
        this.accessContext = accessContext;
        this.player = playerInventory.player;

        addSlot(new AutoRefillResultSlot(playerInventory.player, this.craftSlots, this.resultSlots, 0,
                CRAFT_RESULT_X, CRAFT_RESULT_Y));

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                addSlot(new TabAwareSlot(this.craftSlots, col + row * 3,
                        CRAFT_GRID_X + col * 18, CRAFT_GRID_Y + row * 18, TAB_CRAFTING));
            }
        }

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new InvTabSlot(playerInventory, col + row * 9 + 9,
                        INV_LEFT_X + col * 18, INV_TOP_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new InvTabSlot(playerInventory, col,
                    INV_LEFT_X + col * 18, INV_TOP_Y + 58));
        }
    }

    public TerminalMenu(int containerId, Inventory playerInventory, RegistryFriendlyByteBuf extraData) {
        this(containerId, playerInventory, TerminalAccessContext.STREAM_CODEC.decode(extraData));
    }

    public static void open(ServerPlayer player, TerminalAccessContext context, Component title) {
        player.openMenu(
                new SimpleMenuProvider((id, inv, p) -> new TerminalMenu(id, inv, context), title),
                buf -> TerminalAccessContext.STREAM_CODEC.encode(buf, context)
        );
    }

    public TerminalAccessContext getAccessContext() {
        return this.accessContext;
    }

    public int getActiveTab() {
        return this.activeTab;
    }

    public void setActiveTabClient(int tab) {
        this.activeTab = Math.clamp(tab, TAB_STORAGE, TAB_NETWORK_INFO);
    }

    @Override
    public boolean stillValid(Player player) {
        if (this.accessContext.accessMode() == TerminalAccessContext.MODE_TERMINAL_BLOCK) {
            if (!player.level().getBlockState(this.accessContext.blockPos()).is(ModBlocks.TERMINAL.get())) {
                return false;
            }
            return player.distanceToSqr(this.accessContext.blockPos().getCenter()) <= MAX_BLOCK_DISTANCE_SQR;
        }
        if (this.accessContext.accessMode() == TerminalAccessContext.MODE_RACK_TERMINAL) {
            if (!(player.level().getBlockEntity(this.accessContext.blockPos()) instanceof ServerRackBlockEntity rackBe)) {
                return false;
            }
            if (!rackBe.isKvmModuleAt(this.accessContext.rackBaseU())) {
                return false;
            }
            return player.distanceToSqr(this.accessContext.blockPos().getCenter()) <= MAX_BLOCK_DISTANCE_SQR;
        }
        // MODE_TABLET: server validates AP roaming every 20 ticks inside broadcastChanges().
        return this.tabletStillConnected;
    }

    private long resolveNetworkId(ServerLevel serverLevel) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return 0L;
        }
        if (this.accessContext.accessMode() == TerminalAccessContext.MODE_TABLET) {
            return this.accessContext.boundNetworkId();
        }
        return runtime.resolveNetworkIdAt(NodePos.of(serverLevel.dimension(), this.accessContext.blockPos()));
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
                || !(serverPlayer.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (this.accessContext.accessMode() == TerminalAccessContext.MODE_TABLET) {
            this.ticksSinceTabletCheck++;
            if (!this.initialSent || this.ticksSinceTabletCheck >= TABLET_RANGE_CHECK_INTERVAL) {
                this.ticksSinceTabletCheck = 0;
                checkTabletSignal(serverPlayer);
                if (!this.tabletStillConnected) {
                    serverPlayer.closeContainer();
                    return;
                }
            }
        }
        this.ticksSinceLastPoll++;
        if (!this.initialSent || this.forceSync || this.ticksSinceLastPoll >= POLL_INTERVAL_TICKS) {
            this.ticksSinceLastPoll = 0;
            this.forceSync = false;
            pushTelemetryIfChanged(serverPlayer, serverLevel);
        }
    }

    private void checkTabletSignal(ServerPlayer serverPlayer) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            this.tabletStillConnected = false;
            return;
        }
        int cx = serverPlayer.blockPosition().getX() >> 4;
        int cz = serverPlayer.blockPosition().getZ() >> 4;
        String dim = serverPlayer.level().dimension().identifier().toString();
        BeyondStorageRuntimeManager.WirelessCheckResult res =
                runtime.checkWirelessAccess(this.accessContext.boundNetworkId(), dim, cx, cz);
        AccessPointRegistry.WirelessQueryResult q = res.query();
        this.cachedApDistance = q.chebyshevDistance();
        this.cachedApRange = q.nearestRangeChunks();
        this.tabletStillConnected = (q.status() == AccessPointRegistry.WirelessStatus.CONNECTED);
    }

    public void forcePushTelemetry() {
        this.forceSync = true;
        if (this.player instanceof ServerPlayer serverPlayer
                && serverPlayer.level() instanceof ServerLevel serverLevel) {
            if (this.accessContext.accessMode() == TerminalAccessContext.MODE_TABLET) {
                checkTabletSignal(serverPlayer);
            }
            this.ticksSinceLastPoll = 0;
            this.forceSync = false;
            pushTelemetryIfChanged(serverPlayer, serverLevel);
        }
    }

    private void pushTelemetryIfChanged(ServerPlayer serverPlayer, ServerLevel serverLevel) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return;
        }
        long netId = resolveNetworkId(serverLevel);
        TerminalSnapshotPayload current = runtime.buildTerminalSnapshotPayload(
                this.accessContext.accessMode(), netId, this.cachedApDistance, this.cachedApRange
        );
        if (!this.initialSent || !Objects.equals(current, this.lastSentPayload)) {
            this.initialSent = true;
            this.lastSentPayload = current;
            PacketDistributor.sendToPlayer(serverPlayer, current);
        }
    }

    @Override
    public void slotsChanged(Container container) {
        super.slotsChanged(container);
        if (container == this.craftSlots && this.player.level() instanceof ServerLevel serverLevel) {
            updateCraftingResult(serverLevel);
        }
    }

    private void updateCraftingResult(ServerLevel serverLevel) {
        CraftingInput input = CraftingInput.of(3, 3, this.craftSlots.getItems());
        ItemStack result = ItemStack.EMPTY;
        Optional<RecipeHolder<CraftingRecipe>> match = serverLevel.getServer()
                .getRecipeManager()
                .getRecipeFor(RecipeType.CRAFTING, input, serverLevel);
        if (match.isPresent()) {
            RecipeHolder<CraftingRecipe> holder = match.get();
            if (this.player instanceof ServerPlayer sp && this.resultSlots.setRecipeUsed(sp, holder)) {
                ItemStack assembled = holder.value().assemble(input);
                if (assembled.isItemEnabled(serverLevel.enabledFeatures())) {
                    result = assembled;
                }
            }
        }
        this.resultSlots.setItem(0, result);
        broadcastChanges();
    }

    public void handleAction(ServerPlayer serverPlayer, byte action, long targetId, byte clickKind) {
        if (!(serverPlayer.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        long netId = resolveNetworkId(serverLevel);

        switch (action) {
            case TerminalActionPayload.ACTION_SET_TAB -> {
                this.activeTab = Math.clamp((int) targetId, TAB_STORAGE, TAB_NETWORK_INFO);
                broadcastChanges();
            }
            case TerminalActionPayload.ACTION_INSERT_CARRIED -> {
                if (runtime == null || netId <= 0L) {
                    return;
                }
                ItemStack carried = getCarried();
                if (carried.isEmpty()) {
                    return;
                }
                ItemStack toInsert = (clickKind == TerminalActionPayload.INSERT_SINGLE)
                        ? carried.copyWithCount(1)
                        : carried.copy();
                long inserted = runtime.insertItemIntoNetwork(netId, toInsert, serverLevel.registryAccess());
                if (inserted > 0L) {
                    carried.shrink((int) inserted);
                    if (carried.isEmpty()) {
                        setCarried(ItemStack.EMPTY);
                    }
                    broadcastFullState();
                    forcePushTelemetry();
                }
            }
            case TerminalActionPayload.ACTION_EXTRACT_RESOURCE -> {
                if (runtime == null || netId <= 0L || targetId == ResourceKey.EMPTY) {
                    return;
                }
                ItemStack preview = runtime.getVariantRegistry().createItemStack(targetId, 1);
                if (preview.isEmpty()) {
                    return;
                }
                if (clickKind == TerminalActionPayload.CLICK_SHIFT_TO_INVENTORY) {
                    ItemStack extracted = runtime.extractItemFromNetwork(netId, targetId, preview.getMaxStackSize());
                    if (!extracted.isEmpty()) {
                        if (!serverPlayer.getInventory().add(extracted)) {
                            // Refund remainder losslessly to the network.
                            runtime.insertItemIntoNetwork(netId, extracted, serverLevel.registryAccess());
                        }
                        broadcastFullState();
                        forcePushTelemetry();
                    }
                } else {
                    ItemStack carried = getCarried();
                    if (!carried.isEmpty() && !ItemStack.isSameItemSameComponents(carried, preview)) {
                        return;
                    }
                    int maxSpace = preview.getMaxStackSize() - (carried.isEmpty() ? 0 : carried.getCount());
                    if (maxSpace <= 0) {
                        return;
                    }
                    int want = (clickKind == TerminalActionPayload.CLICK_ONE_OR_HALF_TO_CURSOR)
                            ? 1
                            : maxSpace;
                    ItemStack extracted = runtime.extractItemFromNetwork(netId, targetId, Math.min(want, maxSpace));
                    if (!extracted.isEmpty()) {
                        if (carried.isEmpty()) {
                            setCarried(extracted);
                        } else {
                            carried.grow(extracted.getCount());
                        }
                        broadcastFullState();
                        forcePushTelemetry();
                    }
                }
            }
            case TerminalActionPayload.ACTION_CLEAR_CRAFT_GRID -> {
                returnCraftGridToNetwork(serverPlayer, serverLevel);
                updateCraftingResult(serverLevel);
                broadcastFullState();
                forcePushTelemetry();
            }
            case TerminalActionPayload.ACTION_CANCEL_CRAFT_JOB -> {
                if (runtime != null && netId > 0L) {
                    if (runtime.cancelCraftingJob(netId, targetId)) {
                        forcePushTelemetry();
                    }
                }
            }
            default -> {
            }
        }
    }

    private void returnCraftGridToNetwork(Player targetPlayer, ServerLevel serverLevel) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        long netId = resolveNetworkId(serverLevel);
        for (int i = 0; i < this.craftSlots.getContainerSize(); i++) {
            ItemStack stack = this.craftSlots.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (runtime != null && netId > 0L) {
                long inserted = runtime.insertItemIntoNetwork(netId, stack, serverLevel.registryAccess());
                if (inserted > 0L) {
                    stack.shrink((int) inserted);
                }
            }
            if (!stack.isEmpty()) {
                targetPlayer.getInventory().placeItemBackInInventory(stack.copy());
            }
            this.craftSlots.setItem(i, ItemStack.EMPTY);
        }
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (player.level() instanceof ServerLevel serverLevel) {
            returnCraftGridToNetwork(player, serverLevel);
        } else {
            clearContainer(player, this.craftSlots);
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

        if (this.activeTab == TAB_STORAGE && index >= PLAYER_INV_START) {
            if (player.level() instanceof ServerLevel serverLevel) {
                BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
                long netId = resolveNetworkId(serverLevel);
                if (runtime != null && netId > 0L) {
                    ItemStack before = stack.copy();
                    long inserted = runtime.insertItemIntoNetwork(netId, stack, serverLevel.registryAccess());
                    if (inserted <= 0L) {
                        return ItemStack.EMPTY;
                    }
                    stack.shrink((int) inserted);
                    slot.setByPlayer(stack.isEmpty() ? ItemStack.EMPTY : stack);
                    slot.setChanged();
                    forcePushTelemetry();
                    return before;
                }
            }
            return ItemStack.EMPTY;
        }

        if (index == RESULT_SLOT) {
            ItemStack copy = stack.copy();
            int craftedCount = 0;
            int maxCraft = Math.max(1, stack.getMaxStackSize());
            while (craftedCount < maxCraft && slot.hasItem()) {
                ItemStack current = slot.getItem();
                if (!moveItemStackTo(current.copy(), PLAYER_INV_START, PLAYER_INV_END, true)) {
                    break;
                }
                int takeAmt = current.getCount();
                slot.onTake(player, current);
                craftedCount += takeAmt;
                if (current.isEmpty() && !slot.hasItem()) {
                    break;
                }
                // Guard against partial move loops.
                if (takeAmt <= 0) {
                    break;
                }
            }
            return craftedCount > 0 ? copy : ItemStack.EMPTY;
        }

        ItemStack copy = stack.copy();
        if (index >= CRAFT_START && index < CRAFT_END) {
            if (!moveItemStackTo(stack, PLAYER_INV_START, PLAYER_INV_END, true)) {
                return ItemStack.EMPTY;
            }
        } else if (index >= PLAYER_INV_START && index < PLAYER_MAIN_END) {
            if (!moveItemStackTo(stack, PLAYER_MAIN_END, PLAYER_INV_END, false)) {
                return ItemStack.EMPTY;
            }
        } else if (!moveItemStackTo(stack, PLAYER_INV_START, PLAYER_MAIN_END, false)) {
            return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.container != this.resultSlots && super.canTakeItemForPickAll(stack, slot);
    }

    private final class TabAwareSlot extends Slot {
        private final int visibleTab;

        TabAwareSlot(Container container, int index, int x, int y, int visibleTab) {
            super(container, index, x, y);
            this.visibleTab = visibleTab;
        }

        @Override
        public boolean isActive() {
            return TerminalMenu.this.activeTab == this.visibleTab;
        }
    }

    private final class InvTabSlot extends Slot {
        InvTabSlot(Container container, int index, int x, int y) {
            super(container, index, x, y);
        }

        @Override
        public boolean isActive() {
            return TerminalMenu.this.activeTab != TAB_NETWORK_INFO;
        }
    }

    private final class AutoRefillResultSlot extends ResultSlot {
        AutoRefillResultSlot(Player player, CraftingContainer craftSlots, Container resultContainer, int slot, int x, int y) {
            super(player, craftSlots, resultContainer, slot, x, y);
        }

        @Override
        public boolean isActive() {
            return TerminalMenu.this.activeTab == TAB_CRAFTING;
        }

        @Override
        public void onTake(Player player, ItemStack stack) {
            ItemResource[] before = new ItemResource[9];
            for (int i = 0; i < 9; i++) {
                ItemStack s = TerminalMenu.this.craftSlots.getItem(i);
                before[i] = s.isEmpty() ? ItemResource.EMPTY : ItemResource.of(s);
            }
            super.onTake(player, stack);

            if (player.level() instanceof ServerLevel serverLevel) {
                BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
                long netId = resolveNetworkId(serverLevel);
                if (runtime != null && netId > 0L) {
                    boolean refilledAny = false;
                    for (int i = 0; i < 9; i++) {
                        if (!before[i].isEmpty() && TerminalMenu.this.craftSlots.getItem(i).isEmpty()) {
                            long key = runtime.getVariantRegistry().internItemResource(before[i], serverLevel.registryAccess());
                            ItemStack replacement = runtime.extractItemFromNetwork(netId, key, 1);
                            if (!replacement.isEmpty()) {
                                TerminalMenu.this.craftSlots.setItem(i, replacement);
                                refilledAny = true;
                            }
                        }
                    }
                    if (refilledAny) {
                        forcePushTelemetry();
                    }
                }
                updateCraftingResult(serverLevel);
            }
        }
    }
}
