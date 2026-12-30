package de.mts.beyondstorage.neoforge.menu;

import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.crafting.PlanRequestSnapshot;
import de.mts.beyondstorage.neoforge.crafting.TerminalCraftingHelper;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalActionPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalComputeDeltaPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalPlanPreviewPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalRecipesDeltaPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageDeltaPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalTopologyDeltaPayload;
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
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.transfer.fluid.FluidUtil;
import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.Optional;

/**
 * Unified 4-tab container menu shared by {@code terminal}, 1U {@code rack_terminal} KVM console,
 * and wireless {@code network_tablet} via {@link TerminalAccessSource}.
 *
 * <p>Holds 36 player inventory slots plus a 3×3 crafting matrix and output slot (46 total) active
 * exclusively on Tab 0 ({@code STORAGE}); Tabs 1–3 reclaim the full panel height. Sends pull-delta
 * telemetry strictly for the active tab every 5 ticks (0 traffic when closed or unchanged).
 */
public final class TerminalMenu extends AbstractContainerMenu {
    public static final int IMAGE_WIDTH = 384;
    public static final int IMAGE_HEIGHT = 240;

    public static final int TAB_STORAGE = 0;
    public static final int TAB_COMPUTE_JOBS = 1;
    public static final int TAB_TOPOLOGY = 2;
    public static final int TAB_RECIPES_KERNELS = 3;
    public static final int TAB_STORAGE_TREE = 4;
    public static final int TAB_COUNT = 5;

    public static final int INV_LEFT_X = 108;
    public static final int INV_TOP_Y = 156;
    public static final int CRAFT_GRID_X = 305;
    public static final int CRAFT_GRID_Y = 66;
    public static final int CRAFT_RESULT_X = 323;
    public static final int CRAFT_RESULT_Y = 140;

    public static final int PLAYER_INV_START = 0;
    public static final int PLAYER_MAIN_END = 27;
    public static final int PLAYER_INV_END = 36;
    public static final int CRAFT_GRID_START = 36;
    public static final int CRAFT_GRID_END = 45;
    public static final int CRAFT_RESULT_SLOT = 45;

    public static final int POLL_INTERVAL_TICKS = 5;
    private static final int TABLET_RANGE_CHECK_INTERVAL = 20;

    private final TerminalAccessSource accessSource;
    private final Player player;
    private final TransientCraftingContainer craftSlots = new TransientCraftingContainer(this, 3, 3);
    private final ResultContainer craftResult = new ResultContainer();
    private final DataSlot autoRefillDataSlot;
    private boolean autoRefillEnabled = true;
    private boolean suppressSlotsChanged;

    private int activeTab = TAB_STORAGE;
    private int ticksSinceLastPoll;
    private int ticksSinceTabletCheck;
    private boolean initialSent;
    private boolean forceSync;

    private int cachedApDistance = -1;
    private int cachedApRange;
    private boolean tabletStillConnected = true;

    private long activePlanRequestId;
    private @Nullable TerminalStorageDeltaPayload lastSentStorage;
    private @Nullable TerminalComputeDeltaPayload lastSentCompute;
    private @Nullable TerminalTopologyDeltaPayload lastSentTopology;
    private @Nullable TerminalRecipesDeltaPayload lastSentRecipes;
    private @Nullable TerminalPlanPreviewPayload lastSentPlanPreview;
    private de.mts.beyondstorage.neoforge.network.terminal.@Nullable TerminalStorageTreeDeltaPayload lastSentStorageTree;

    public TerminalMenu(int containerId, Inventory playerInventory, TerminalAccessSource accessSource) {
        super(ModMenus.TERMINAL.get(), containerId);
        this.accessSource = accessSource;
        this.player = playerInventory.player;

        // Slots 0..26: Player main inventory (3×9)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new StorageTabSlot(playerInventory, col + row * 9 + 9,
                        INV_LEFT_X + col * 18, INV_TOP_Y + row * 18));
            }
        }
        // Slots 27..35: Player hotbar (1×9)
        for (int col = 0; col < 9; col++) {
            addSlot(new StorageTabSlot(playerInventory, col,
                    INV_LEFT_X + col * 18, INV_TOP_Y + 58));
        }
        // Slots 36..44: 3×3 crafting matrix
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                addSlot(new StorageTabSlot(this.craftSlots, col + row * 3,
                        CRAFT_GRID_X + col * 18, CRAFT_GRID_Y + row * 18));
            }
        }
        // Slot 45: Crafting result output slot
        addSlot(new StorageCraftResultSlot(this.player, this.craftSlots, this.craftResult, 0,
                CRAFT_RESULT_X, CRAFT_RESULT_Y));

        this.autoRefillDataSlot = addDataSlot(new DataSlot() {
            @Override
            public int get() {
                return TerminalMenu.this.autoRefillEnabled ? 1 : 0;
            }

            @Override
            public void set(int value) {
                TerminalMenu.this.autoRefillEnabled = (value != 0);
            }
        });
    }

    public TerminalMenu(int containerId, Inventory playerInventory, RegistryFriendlyByteBuf extraData) {
        this(containerId, playerInventory, TerminalAccessSource.STREAM_CODEC.decode(extraData));
    }

    public boolean isAutoRefillEnabled() {
        return this.autoRefillEnabled;
    }

    public TransientCraftingContainer getCraftSlots() {
        return this.craftSlots;
    }

    public ResultContainer getCraftResult() {
        return this.craftResult;
    }

    public static void open(ServerPlayer player, TerminalAccessSource source, Component title) {
        player.openMenu(
                new SimpleMenuProvider((id, inv, p) -> new TerminalMenu(id, inv, source), title),
                buf -> TerminalAccessSource.STREAM_CODEC.encode(buf, source)
        );
    }

    public TerminalAccessSource getAccessSource() {
        return this.accessSource;
    }

    public int getActiveTab() {
        return this.activeTab;
    }

    public void setActiveTabClient(int tab) {
        this.activeTab = Math.clamp(tab, TAB_STORAGE, TAB_STORAGE_TREE);
    }

    public boolean isStorageSlotActive() {
        return this.activeTab == TAB_STORAGE;
    }

    @Override
    public boolean stillValid(Player player) {
        if (this.accessSource.isWirelessTerminal()) {
            return this.accessSource.playerStillHasWirelessTerminal(player);
        }
        if (!this.accessSource.isWireless()) {
            if (this.accessSource.isBlockTerminal()
                    && player.level().getBlockState(this.accessSource.blockPos()).getBlock()
                    instanceof de.mts.beyondstorage.neoforge.block.EnterpriseAccessPointBlock) {
                return player.distanceToSqr(this.accessSource.blockPos().getCenter())
                        <= TerminalAccessSource.MAX_BLOCK_DISTANCE_SQR;
            }
            return this.accessSource.isPhysicalBlockValid(player);
        }
        return this.tabletStillConnected;
    }

    private long resolveNetworkId(ServerLevel serverLevel) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return 0L;
        }
        if (this.accessSource.isWirelessTerminal()) {
            long apNodeId = this.accessSource.boundNetworkId();
            if (apNodeId > 0L) {
                NodePos apPos = runtime.getControlPlaneManager().getDevicePosition(apNodeId);
                if (apPos != null) {
                    return runtime.resolveNetworkIdAt(apPos);
                }
            }
            return 0L;
        }
        if (this.accessSource.isWireless()) {
            return this.accessSource.boundNetworkId();
        }
        return runtime.resolveNetworkIdAt(NodePos.of(serverLevel.dimension(), this.accessSource.blockPos()));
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
        if (this.accessSource.isWireless()) {
            this.ticksSinceTabletCheck++;
            if (!this.initialSent || this.ticksSinceTabletCheck >= TABLET_RANGE_CHECK_INTERVAL) {
                this.ticksSinceTabletCheck = 0;
                checkTabletSignalAndDisconnectIfLost(serverPlayer);
                if (!this.tabletStillConnected) {
                    return;
                }
            }
        }

        // Poll compiling modal preview every 2 ticks while active and non-terminal.
        if (this.activePlanRequestId > 0L) {
            boolean compiling = this.lastSentPlanPreview != null
                    && (this.lastSentPlanPreview.state() == TerminalPlanPreviewPayload.STATE_QUEUED
                    || this.lastSentPlanPreview.state() == TerminalPlanPreviewPayload.STATE_COMPILING);
            if (compiling && (this.ticksSinceLastPoll % 2 == 1)) {
                pushPlanPreviewIfChanged(serverPlayer, serverLevel);
            }
        }

        this.ticksSinceLastPoll++;
        if (!this.initialSent || this.forceSync || this.ticksSinceLastPoll >= POLL_INTERVAL_TICKS) {
            this.ticksSinceLastPoll = 0;
            this.forceSync = false;
            pushActiveTabTelemetryIfChanged(serverPlayer, serverLevel, false);
            pushPlanPreviewIfChanged(serverPlayer, serverLevel);
        }
    }

    private void checkTabletSignalAndDisconnectIfLost(ServerPlayer serverPlayer) {
        if (this.accessSource.isWirelessTerminal()) {
            this.tabletStillConnected = this.accessSource.playerStillHasWirelessTerminal(serverPlayer);
            if (!this.tabletStillConnected) {
                serverPlayer.closeContainer();
            }
            return;
        }
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            this.tabletStillConnected = false;
            serverPlayer.sendOverlayMessage(
                    Component.translatable("beyondstorage.ui.terminal.tablet.runtime_offline").withColor(UiTokens.STATUS_CRIMSON)
            );
            serverPlayer.closeContainer();
            return;
        }
        boolean hasTablet = this.accessSource.playerStillHasBoundTablet(serverPlayer);
        int cx = serverPlayer.blockPosition().getX() >> 4;
        int cz = serverPlayer.blockPosition().getZ() >> 4;
        String dim = serverPlayer.level().dimension().identifier().toString();
        BeyondStorageRuntimeManager.WirelessCheckResult res = runtime.checkWirelessAccess(
                this.accessSource.boundNetworkId(),
                this.accessSource.boundDimensionId(),
                hasTablet,
                dim,
                cx,
                cz
        );
        AccessPointRegistry.WirelessQueryResult q = res.query();
        this.cachedApDistance = q.chebyshevDistance();
        this.cachedApRange = q.nearestRangeChunks();
        this.tabletStillConnected = (q.status() == AccessPointRegistry.WirelessStatus.CONNECTED);

        if (!this.tabletStillConnected) {
            Component msg = switch (q.status()) {
                case UNBOUND -> Component.translatable("beyondstorage.ui.terminal.tablet.lost_item")
                        .withColor(UiTokens.STATUS_AMBER);
                case OUT_OF_RANGE -> Component.translatable("beyondstorage.ui.terminal.tablet.out_of_range",
                                q.chebyshevDistance(), q.nearestRangeChunks())
                        .withColor(UiTokens.STATUS_AMBER);
                case WRONG_DIMENSION -> Component.translatable("beyondstorage.ui.terminal.tablet.wrong_dimension",
                                this.accessSource.boundNetworkId(), dim)
                        .withColor(UiTokens.STATUS_CRIMSON);
                case NO_ACCESS_POINT -> Component.translatable("beyondstorage.ui.terminal.tablet.no_ap",
                                this.accessSource.boundNetworkId())
                        .withColor(UiTokens.STATUS_CRIMSON);
                case PORT_DEFICIT -> Component.translatable("beyondstorage.ui.terminal.tablet.port_deficit",
                                this.accessSource.boundNetworkId())
                        .withColor(UiTokens.STATUS_CRIMSON);
                case UNPOWERED -> Component.translatable("beyondstorage.ui.terminal.tablet.unpowered",
                                this.accessSource.boundNetworkId())
                        .withColor(UiTokens.STATUS_CRIMSON);
                default -> Component.translatable("beyondstorage.ui.terminal.tablet.offline",
                                this.accessSource.boundNetworkId())
                        .withColor(UiTokens.STATUS_CRIMSON);
            };
            serverPlayer.sendOverlayMessage(msg);
            serverPlayer.closeContainer();
        }
    }

    public void forcePushTelemetry() {
        this.forceSync = true;
        if (this.player instanceof ServerPlayer serverPlayer
                && serverPlayer.level() instanceof ServerLevel serverLevel) {
            if (this.accessSource.isWireless()) {
                checkTabletSignalAndDisconnectIfLost(serverPlayer);
                if (!this.tabletStillConnected) {
                    return;
                }
            }
            this.ticksSinceLastPoll = 0;
            this.forceSync = false;
            pushActiveTabTelemetryIfChanged(serverPlayer, serverLevel, true);
            pushPlanPreviewIfChanged(serverPlayer, serverLevel);
        }
    }

    private void pushActiveTabTelemetryIfChanged(ServerPlayer serverPlayer, ServerLevel serverLevel, boolean force) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return;
        }
        long netId = resolveNetworkId(serverLevel);
        boolean wireless = this.accessSource.isWireless();
        this.initialSent = true;

        switch (this.activeTab) {
            case TAB_STORAGE -> {
                TerminalStorageDeltaPayload payload = runtime.buildTerminalStorageDelta(
                        netId, wireless, this.cachedApDistance, this.cachedApRange);
                if (force || !Objects.equals(payload, this.lastSentStorage)) {
                    this.lastSentStorage = payload;
                    PacketDistributor.sendToPlayer(serverPlayer, payload);
                }
            }
            case TAB_COMPUTE_JOBS -> {
                TerminalComputeDeltaPayload payload = runtime.buildTerminalComputeDelta(
                        netId, wireless, this.cachedApDistance, this.cachedApRange);
                if (force || !Objects.equals(payload, this.lastSentCompute)) {
                    this.lastSentCompute = payload;
                    PacketDistributor.sendToPlayer(serverPlayer, payload);
                }
            }
            case TAB_TOPOLOGY -> {
                TerminalTopologyDeltaPayload payload = runtime.buildTerminalTopologyDelta(
                        netId, wireless, this.cachedApDistance, this.cachedApRange);
                if (force || !Objects.equals(payload, this.lastSentTopology)) {
                    this.lastSentTopology = payload;
                    PacketDistributor.sendToPlayer(serverPlayer, payload);
                }
            }
            case TAB_RECIPES_KERNELS -> {
                TerminalRecipesDeltaPayload payload = runtime.buildTerminalRecipesDelta(
                        netId, wireless, this.cachedApDistance, this.cachedApRange);
                if (force || !Objects.equals(payload, this.lastSentRecipes)) {
                    this.lastSentRecipes = payload;
                    PacketDistributor.sendToPlayer(serverPlayer, payload);
                }
            }
            case TAB_STORAGE_TREE -> {
                de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload payload =
                        runtime.buildTerminalStorageTreeDelta(netId, wireless, this.cachedApDistance, this.cachedApRange);
                if (force || !Objects.equals(payload, this.lastSentStorageTree)) {
                    this.lastSentStorageTree = payload;
                    PacketDistributor.sendToPlayer(serverPlayer, payload);
                }
            }
            default -> {
            }
        }
    }

    private void pushPlanPreviewIfChanged(ServerPlayer serverPlayer, ServerLevel serverLevel) {
        if (this.activePlanRequestId <= 0L) {
            return;
        }
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return;
        }
        long netId = resolveNetworkId(serverLevel);
        TerminalPlanPreviewPayload preview = runtime.buildTerminalPlanPreview(netId, this.activePlanRequestId);
        if (preview != null && !Objects.equals(preview, this.lastSentPlanPreview)) {
            this.lastSentPlanPreview = preview;
            PacketDistributor.sendToPlayer(serverPlayer, preview);
        }
    }

    public void handleAction(ServerPlayer serverPlayer, TerminalActionPayload payload) {
        if (!(serverPlayer.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        long netId = resolveNetworkId(serverLevel);

        switch (payload.action()) {
            case TerminalActionPayload.SWITCH_TAB -> {
                int nextTab = Math.clamp(payload.intArg(), TAB_STORAGE, TAB_STORAGE_TREE);
                this.activeTab = nextTab;
                this.ticksSinceLastPoll = 0;
                pushActiveTabTelemetryIfChanged(serverPlayer, serverLevel, true);
            }
            case TerminalActionPayload.STORAGE_INSERT_CARRIED -> {
                if (runtime == null || netId <= 0L) {
                    return;
                }
                handleInsertCarried(runtime, serverLevel, netId, payload.boolArg());
            }
            case TerminalActionPayload.STORAGE_EXTRACT -> {
                if (runtime == null || netId <= 0L || payload.primaryId() == ResourceKey.EMPTY) {
                    return;
                }
                handleExtractResource(runtime, serverPlayer, serverLevel, netId, payload.primaryId(), payload.intArg());
            }
            case TerminalActionPayload.REQUEST_CRAFT_PLAN -> {
                if (runtime == null || netId <= 0L || payload.secondaryAmount() <= 0L) {
                    return;
                }
                if (this.activePlanRequestId > 0L) {
                    runtime.terminalCancelPlanRequest(this.activePlanRequestId);
                    this.activePlanRequestId = 0L;
                    this.lastSentPlanPreview = null;
                }
                PlanRequestSnapshot snap = runtime.terminalRequestCraftPlanAsync(
                        netId, payload.primaryId(), payload.secondaryAmount());
                if (snap.requestId() > 0L) {
                    this.activePlanRequestId = snap.requestId();
                    pushPlanPreviewIfChanged(serverPlayer, serverLevel);
                }
            }
            case TerminalActionPayload.CONFIRM_CRAFT_PLAN -> {
                if (runtime == null || netId <= 0L) {
                    return;
                }
                long reqId = payload.primaryId();
                if (reqId > 0L && reqId == this.activePlanRequestId) {
                    long jobId = runtime.terminalConfirmCraftPlan(netId, reqId, payload.boolArg());
                    if (jobId > 0L) {
                        this.activePlanRequestId = 0L;
                        this.lastSentPlanPreview = null;
                        forcePushTelemetry();
                    } else {
                        pushPlanPreviewIfChanged(serverPlayer, serverLevel);
                    }
                }
            }
            case TerminalActionPayload.CANCEL_CRAFT_PLAN_REQUEST -> {
                long reqId = payload.primaryId();
                if (runtime != null && reqId > 0L) {
                    runtime.terminalCancelPlanRequest(reqId);
                }
                if (reqId == 0L || reqId == this.activePlanRequestId) {
                    this.activePlanRequestId = 0L;
                    this.lastSentPlanPreview = null;
                }
            }
            case TerminalActionPayload.START_PINNED_PLAN -> {
                if (runtime != null && netId > 0L && payload.primaryId() > 0L) {
                    if (runtime.terminalStartPinnedPlan(netId, payload.primaryId()) > 0L) {
                        forcePushTelemetry();
                    }
                }
            }
            case TerminalActionPayload.UNPIN_PLAN -> {
                if (runtime != null && netId > 0L && payload.primaryId() > 0L) {
                    if (runtime.terminalUnpinPlan(netId, payload.primaryId())) {
                        forcePushTelemetry();
                    }
                }
            }
            case TerminalActionPayload.ACTION_PIN_CRAFT_PLAN -> {
                if (runtime == null || netId <= 0L) {
                    return;
                }
                long reqId = payload.primaryId();
                if (reqId > 0L && reqId == this.activePlanRequestId) {
                    if (runtime.terminalPinCraftPlan(netId, reqId)) {
                        pushPlanPreviewIfChanged(serverPlayer, serverLevel);
                        forcePushTelemetry();
                    }
                }
            }
            case TerminalActionPayload.CANCEL_JOB -> {
                if (runtime != null && netId > 0L && payload.primaryId() > 0L) {
                    if (runtime.cancelCraftingJob(netId, payload.primaryId())) {
                        forcePushTelemetry();
                    }
                }
            }
            case TerminalActionPayload.ACTION_CLEAR_CRAFTING_GRID -> {
                evacuateCraftingGrid(serverPlayer, serverLevel);
                broadcastFullState();
                forcePushTelemetry();
            }
            case TerminalActionPayload.ACTION_TOGGLE_CRAFT_REFILL -> {
                this.autoRefillEnabled = payload.boolArg();
                this.autoRefillDataSlot.set(this.autoRefillEnabled ? 1 : 0);
            }
            case TerminalActionPayload.ACTION_OPEN_ROUTER_OVERLAY -> {
                if (runtime != null && payload.primaryId() > 0L) {
                    runtime.openRouterOverlayFromTerminal(serverPlayer, serverLevel, payload.primaryId());
                }
            }
            default -> {
            }
        }
    }

    public void handleHsmAction(
            ServerPlayer serverPlayer,
            de.mts.beyondstorage.neoforge.network.terminal.TerminalHsmActionPayload payload
    ) {
        if (!(serverPlayer.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        long netId = resolveNetworkId(serverLevel);
        if (runtime == null || netId <= 0L) {
            return;
        }
        if (runtime.handleTerminalHsmAction(netId, payload)) {
            this.lastSentStorageTree = null;
            forcePushTelemetry();
        }
    }

    public void handleBulkHsmAssign(
            ServerPlayer serverPlayer,
            de.mts.beyondstorage.neoforge.network.terminal.BulkAssignStorageTierPayload payload
    ) {
        if (!(serverPlayer.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        long netId = resolveNetworkId(serverLevel);
        if (runtime == null || netId <= 0L) {
            return;
        }
        if (runtime.handleTerminalBulkHsmAssign(netId, payload) > 0) {
            this.lastSentStorageTree = null;
            forcePushTelemetry();
        }
    }

    private void handleInsertCarried(
            BeyondStorageRuntimeManager runtime,
            ServerLevel serverLevel,
            long netId,
            boolean singleItem
    ) {
        ItemStack carried = getCarried();
        if (carried.isEmpty()) {
            return;
        }
        // Handle single filled fluid bucket -> fluid storage + empty bucket.
        FluidStack contained = FluidUtil.getFirstStackContained(carried);
        if (!contained.isEmpty() && carried.getCount() == 1) {
            long insertedMb = runtime.terminalInsertFluid(netId, contained, serverLevel.registryAccess());
            if (insertedMb == contained.getAmount()) {
                setCarried(new ItemStack(Items.BUCKET));
                broadcastFullState();
                forcePushTelemetry();
                return;
            }
        }
        ItemStack toInsert = singleItem ? carried.copyWithCount(1) : carried.copy();
        long inserted = runtime.terminalInsertItem(netId, toInsert, serverLevel.registryAccess());
        if (inserted > 0L) {
            carried.shrink((int) inserted);
            if (carried.isEmpty()) {
                setCarried(ItemStack.EMPTY);
            }
            broadcastFullState();
            forcePushTelemetry();
        }
    }

    private void handleExtractResource(
            BeyondStorageRuntimeManager runtime,
            ServerPlayer serverPlayer,
            ServerLevel serverLevel,
            long netId,
            long resourceKey,
            int mode
    ) {
        byte kind = ResourceKey.kindOf(resourceKey);
        if (kind == ResourceKind.FLUID) {
            ItemStack carried = getCarried();
            if (carried.isEmpty() || !carried.is(Items.BUCKET)) {
                return;
            }
            ItemStack filled = runtime.terminalExtractFluidBucket(netId, resourceKey);
            if (!filled.isEmpty()) {
                if (carried.getCount() == 1) {
                    setCarried(filled);
                } else {
                    carried.shrink(1);
                    if (!serverPlayer.getInventory().add(filled)) {
                        serverPlayer.drop(filled, false);
                    }
                }
                broadcastFullState();
                forcePushTelemetry();
            }
            return;
        }

        if (kind != ResourceKind.ITEM) {
            return;
        }
        ItemStack preview = runtime.getVariantRegistry().createItemStack(resourceKey, 1);
        if (preview.isEmpty()) {
            return;
        }
        if (mode == TerminalActionPayload.EXTRACT_TO_INVENTORY) {
            ItemStack extracted = runtime.terminalExtractItem(netId, resourceKey, preview.getMaxStackSize());
            if (!extracted.isEmpty()) {
                if (!serverPlayer.getInventory().add(extracted)) {
                    runtime.insertItemIntoNetwork(netId, extracted, serverLevel.registryAccess());
                }
                broadcastFullState();
                forcePushTelemetry();
            }
            return;
        }
        ItemStack carried = getCarried();
        if (!carried.isEmpty() && !ItemStack.isSameItemSameComponents(carried, preview)) {
            return;
        }
        int maxSpace = preview.getMaxStackSize() - (carried.isEmpty() ? 0 : carried.getCount());
        if (maxSpace <= 0) {
            return;
        }
        int want = switch (mode) {
            case TerminalActionPayload.EXTRACT_SINGLE -> 1;
            case TerminalActionPayload.EXTRACT_HALF_STACK -> Math.max(1, preview.getMaxStackSize() / 2);
            default -> maxSpace;
        };
        ItemStack extracted = runtime.terminalExtractItem(netId, resourceKey, Math.min(want, maxSpace));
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

    @Override
    public void slotsChanged(Container container) {
        super.slotsChanged(container);
        if (this.suppressSlotsChanged || container != this.craftSlots) {
            return;
        }
        if (this.player instanceof ServerPlayer serverPlayer && serverPlayer.level() instanceof ServerLevel serverLevel) {
            updateCraftResult(serverLevel);
        }
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.container != this.craftResult && super.canTakeItemForPickAll(stack, slot);
    }

    private void updateCraftResult(ServerLevel serverLevel) {
        Optional<RecipeHolder<CraftingRecipe>> match =
                TerminalCraftingHelper.LiveAdapter.findRecipe(this.craftSlots, serverLevel);
        if (match.isPresent()) {
            RecipeHolder<CraftingRecipe> holder = match.get();
            CraftingInput input = this.craftSlots.asCraftInput();
            ItemStack assembled = holder.value().assemble(input);
            this.craftResult.setRecipeUsed(holder);
            this.craftResult.setItem(0, assembled);
        } else {
            this.craftResult.setRecipeUsed(null);
            this.craftResult.setItem(0, ItemStack.EMPTY);
        }
    }

    private void handleSingleCraftTake(ServerPlayer serverPlayer, ServerLevel serverLevel) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        long netId = (runtime != null) ? resolveNetworkId(serverLevel) : 0L;
        TerminalCraftingHelper.SingleCraftResult res;
        this.suppressSlotsChanged = true;
        try {
            res = TerminalCraftingHelper.LiveAdapter.executeSingleCraft(
                    this.craftSlots,
                    serverPlayer,
                    serverLevel,
                    runtime,
                    netId,
                    this.autoRefillEnabled
            );
        } finally {
            this.suppressSlotsChanged = false;
        }
        updateCraftResult(serverLevel);
        if (res.refilledSlots() > 0) {
            forcePushTelemetry();
        }
    }

    private void handleBatchCraftTake(ServerPlayer serverPlayer, ServerLevel serverLevel) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        long netId = (runtime != null) ? resolveNetworkId(serverLevel) : 0L;
        TerminalCraftingHelper.BatchCraftResult res;
        this.suppressSlotsChanged = true;
        try {
            res = TerminalCraftingHelper.LiveAdapter.executeBatchCraft(
                    this.craftSlots,
                    serverPlayer,
                    serverLevel,
                    runtime,
                    netId,
                    this.autoRefillEnabled
            );
        } finally {
            this.suppressSlotsChanged = false;
        }
        updateCraftResult(serverLevel);
        if (res.operationsCrafted() > 0) {
            broadcastFullState();
            if (res.refilledSlots() > 0) {
                forcePushTelemetry();
            }
        }
    }

    private void evacuateCraftingGrid(ServerPlayer serverPlayer, ServerLevel serverLevel) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        long netId = (runtime != null) ? resolveNetworkId(serverLevel) : 0L;
        this.suppressSlotsChanged = true;
        try {
            TerminalCraftingHelper.LiveAdapter.evacuateGrid(
                    this.craftSlots,
                    serverPlayer,
                    serverLevel,
                    runtime,
                    netId
            );
        } finally {
            this.suppressSlotsChanged = false;
        }
        updateCraftResult(serverLevel);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (this.activePlanRequestId > 0L) {
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime != null) {
                runtime.terminalCancelPlanRequest(this.activePlanRequestId);
            }
            this.activePlanRequestId = 0L;
            this.lastSentPlanPreview = null;
        }
        if (player instanceof ServerPlayer serverPlayer && serverPlayer.level() instanceof ServerLevel serverLevel) {
            evacuateCraftingGrid(serverPlayer, serverLevel);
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

        // Shift-click on crafting output slot (45): bounded batch craft up to 64 operations.
        if (index == CRAFT_RESULT_SLOT) {
            if (this.activeTab != TAB_STORAGE) {
                return ItemStack.EMPTY;
            }
            if (player instanceof ServerPlayer serverPlayer && serverPlayer.level() instanceof ServerLevel serverLevel) {
                handleBatchCraftTake(serverPlayer, serverLevel);
            }
            return ItemStack.EMPTY;
        }

        ItemStack stack = slot.getItem();

        // Shift-click from crafting grid (36..44): move back to player inventory.
        if (index >= CRAFT_GRID_START && index < CRAFT_GRID_END) {
            if (this.activeTab != TAB_STORAGE) {
                return ItemStack.EMPTY;
            }
            ItemStack copy = stack.copy();
            if (!moveItemStackTo(stack, PLAYER_INV_START, PLAYER_INV_END, false)) {
                return ItemStack.EMPTY;
            }
            if (stack.isEmpty()) {
                slot.setByPlayer(ItemStack.EMPTY);
            } else {
                slot.setChanged();
            }
            if (player.level() instanceof ServerLevel serverLevel) {
                updateCraftResult(serverLevel);
            }
            return copy;
        }

        if (this.activeTab == TAB_STORAGE) {
            if (player.level() instanceof ServerLevel serverLevel) {
                BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
                long netId = resolveNetworkId(serverLevel);
                if (runtime != null && netId > 0L) {
                    ItemStack before = stack.copy();
                    long inserted = runtime.terminalInsertItem(netId, stack, serverLevel.registryAccess());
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

        ItemStack copy = stack.copy();
        if (index < PLAYER_MAIN_END) {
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

    private final class StorageTabSlot extends Slot {
        StorageTabSlot(Container container, int index, int x, int y) {
            super(container, index, x, y);
        }

        @Override
        public boolean isActive() {
            return TerminalMenu.this.isStorageSlotActive();
        }
    }

    private final class StorageCraftResultSlot extends ResultSlot {
        StorageCraftResultSlot(
                Player player,
                TransientCraftingContainer craftSlots,
                Container container,
                int slot,
                int xPosition,
                int yPosition
        ) {
            super(player, craftSlots, container, slot, xPosition, yPosition);
        }

        @Override
        public boolean isActive() {
            return TerminalMenu.this.isStorageSlotActive();
        }

        @Override
        public void onTake(Player player, ItemStack stack) {
            this.checkTakeAchievements(stack);
            if (player instanceof ServerPlayer serverPlayer && serverPlayer.level() instanceof ServerLevel serverLevel) {
                TerminalMenu.this.handleSingleCraftTake(serverPlayer, serverLevel);
            } else {
                TerminalMenu.this.craftSlots.setChanged();
            }
        }
    }
}
