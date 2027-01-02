package de.mts.beyondstorage.neoforge.runtime;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.compute.ComputeProfile;
import de.mts.beyondstorage.core.concurrency.BridgeCommandRingBuffer;
import de.mts.beyondstorage.core.concurrency.BridgeOpCode;
import de.mts.beyondstorage.core.crafting.CompileStatus;
import de.mts.beyondstorage.core.crafting.CompiledCraftingPlan;
import de.mts.beyondstorage.core.crafting.CraftingGraphCompiler;
import de.mts.beyondstorage.core.crafting.CraftingJobManager;
import de.mts.beyondstorage.core.crafting.CraftingJobSlot;
import de.mts.beyondstorage.core.crafting.JobStatus;
import de.mts.beyondstorage.core.crafting.RecipeEntry;
import de.mts.beyondstorage.core.crafting.RecipeTable;
import de.mts.beyondstorage.core.network.BandwidthPool;
import de.mts.beyondstorage.core.network.ExtractorNode;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.network.PowerGridState;
import de.mts.beyondstorage.core.network.RouterLink;
import de.mts.beyondstorage.core.rack.CoolingMode;
import de.mts.beyondstorage.core.rack.RackModuleKind;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKeyInterner;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.block.CableStatus;
import de.mts.beyondstorage.neoforge.block.CoolingTowerBlock;
import de.mts.beyondstorage.neoforge.block.CoolingTowerMode;
import de.mts.beyondstorage.neoforge.block.GateMode;
import de.mts.beyondstorage.neoforge.block.MachineGateBlock;
import de.mts.beyondstorage.neoforge.block.MachineGateStatus;
import de.mts.beyondstorage.neoforge.block.ServerRackBlock;
import de.mts.beyondstorage.neoforge.blockentity.MachineGateAttachment;
import de.mts.beyondstorage.neoforge.blockentity.NetworkCableBlockEntity;
import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.component.ManualProcessingPattern;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.crafting.CraftingPlanCoordinator;
import de.mts.beyondstorage.neoforge.crafting.ExternalCraftingDispatchManager;
import de.mts.beyondstorage.neoforge.crafting.NetworkRecipeSyncService;
import de.mts.beyondstorage.neoforge.crafting.PlanRequestSnapshot;
import de.mts.beyondstorage.neoforge.crafting.SubnetAccessService;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.data.research.ResearchProfileDefinition;
import de.mts.beyondstorage.neoforge.fabric.FabricTopologyManager;
import de.mts.beyondstorage.neoforge.fabric.RackColumnManager;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.hardware.HardwareProfileValidator;
import de.mts.beyondstorage.neoforge.hardware.HardwareValidationResult;
import de.mts.beyondstorage.neoforge.hardware.ResolvedServerProfile;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.network.RackModuleUiEntry;
import de.mts.beyondstorage.neoforge.network.RackTelemetryPayload;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.registry.ModTags;
import de.mts.beyondstorage.neoforge.research.ResearchStationBridge;
import de.mts.beyondstorage.neoforge.research.exotic.ExoticCostAdapterRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongConsumer;

/**
 * Per-{@link MinecraftServer} off-thread simulation bridge managing:
 * <ul>
 *     <li>Overworld {@link BeyondStorageSavedData} loading and flushing</li>
 *     <li>Global {@link ResourceKeyInterner} and offloaded {@link StoragePartition} registry</li>
 *     <li>{@link NetworkTopologyService} merge/split/failover graph operations</li>
 *     <li>Central main-thread {@code machine_gate} transfer &amp; chunk-load dispatch loop</li>
 *     <li>Dedicated {@code BeyondStorage-Worker} daemon thread coupled via lock-free
 *         {@link BridgeCommandRingBuffer}s with zero {@code join()} during normal server ticks</li>
 * </ul>
 */
public final class BeyondStorageRuntimeManager {
    public static final int RING_BUFFER_CAPACITY = 4096;
    private static final int GATE_TRANSFER_INTERVAL_TICKS = 4;
    private static final int MAX_ITEM_TRANSFER_PER_PASS = 64;
    private static final int MAX_FLUID_TRANSFER_MB_PER_PASS = 4_000;
    private static final long BARRIER_TIMEOUT_MS = 2_000L;
    private static final long SHUTDOWN_JOIN_MS = 3_000L;
    private static final String COOLANT_CANONICAL_ID = "beyondstorage:dielectric_coolant";

    public record WirelessCheckResult(
            AccessPointRegistry.WirelessQueryResult query,
            long itemUsed,
            long itemCap,
            long fluidUsed,
            long fluidCap,
            long feDemand
    ) {
    }

    private static volatile @Nullable BeyondStorageRuntimeManager ACTIVE;

    private final MinecraftServer server;
    private final BeyondStorageSavedData savedData;
    private final ResourceKeyInterner interner = new ResourceKeyInterner();
    private final ResourceVariantRegistry variantRegistry = new ResourceVariantRegistry(this.interner);
    private final NetworkTopologyService topology = new NetworkTopologyService();
    private final RackColumnManager rackColumnManager = new RackColumnManager();
    private final FabricTopologyManager fabricTopologyManager = new FabricTopologyManager();
    private final de.mts.beyondstorage.neoforge.cabling.CablePowerNetworkManager cablePowerManager =
            new de.mts.beyondstorage.neoforge.cabling.CablePowerNetworkManager();
    private final Set<NodePos> knownCableConductors = new LinkedHashSet<>();
    private final de.mts.beyondstorage.neoforge.routing.RouterAclService routerAclService =
            new de.mts.beyondstorage.neoforge.routing.RouterAclService();
    private final de.mts.beyondstorage.neoforge.controlplane.NetworkControlPlaneManager controlPlaneManager =
            new de.mts.beyondstorage.neoforge.controlplane.NetworkControlPlaneManager();
    private record RackSlotKey(NodePos rackPos, int baseU) {}
    private final Map<RackSlotKey, Long> rackSlotControlPlaneIds = new LinkedHashMap<>();
    private volatile boolean useExplicitControlPlane = false;
    private final BridgeCommandRingBuffer mainToWorker = new BridgeCommandRingBuffer(RING_BUFFER_CAPACITY);
    private final BridgeCommandRingBuffer workerToMain = new BridgeCommandRingBuffer(RING_BUFFER_CAPACITY);
    private final ReentrantLock simulationLock = new ReentrantLock();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final ServerCableConductorAccess conductorAccess;
    private final ServerTopologyAccess worldAccess;
    private final Map<Long, LoadedGateEndpoint> loadedGates = new LinkedHashMap<>();
    private final Map<NodePos, Byte> lastCableStatusByPos = new LinkedHashMap<>();
    private final NetworkRecipeSyncService recipeSyncService = new NetworkRecipeSyncService();
    private final ExternalCraftingDispatchManager externalCraftingDispatchManager = new ExternalCraftingDispatchManager();
    private final CraftingPlanCoordinator craftingPlanCoordinator = new CraftingPlanCoordinator();
    private final CraftingGraphCompiler pinnedRestoreCompiler = new CraftingGraphCompiler();
    private final Set<Long> dirtyRecipeNetworks = new LinkedHashSet<>();
    private final Map<Long, List<BeyondStorageSavedData.PinnedPlanRecord>> pendingPinnedPlans = new LinkedHashMap<>();
    private final Map<java.util.UUID, de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint> serverBlueprintsById =
            new LinkedHashMap<>();
    private final AtomicBoolean acceptingNewRequests = new AtomicBoolean(true);
    private long[] exportScratchKeys = new long[256];

    private volatile boolean allRecipesDirty = true;
    private volatile NetworkRecipeSyncService.SyncStats lastRecipeSyncStats = NetworkRecipeSyncService.SyncStats.EMPTY;
    private volatile long serverTickCounter;
    private volatile long dielectricCoolantKey;
    private volatile @Nullable ManagedNetwork[] tickSnapshotNetworks = new ManagedNetwork[0];
    private volatile @Nullable LongConsumer researchStateChangedListener;
    private @Nullable Thread workerThread;

    public record ActiveCraftJobSummary(long jobId, String targetId, long done, long total, byte status) {
    }

    public void setResearchStateChangedListener(@Nullable LongConsumer listener) {
        this.researchStateChangedListener = listener;
    }

    private BeyondStorageRuntimeManager(MinecraftServer server, BeyondStorageSavedData savedData) {
        this.server = server;
        this.savedData = savedData;
        this.conductorAccess = new ServerCableConductorAccess(server);
        this.worldAccess = new ServerTopologyAccess(server, this.topology, this.conductorAccess, () -> this.useExplicitControlPlane);
        this.topology.setInterner(this.interner);
        this.topology.setRackBindingCallback(this::syncRackBlockEntityBinding);
        this.topology.setGateRemovedCallback(this::handleGateRemovedLocked);
        this.researchStateChangedListener = this::syncNetworkResearchBays;
        this.rackColumnManager.bindFabricTopologyManager(this.fabricTopologyManager);
        this.rackColumnManager.setConflictLedRefreshCallback(this::syncSingleRackRenderState);
        this.fabricTopologyManager.setNodeProvider(this.rackColumnManager::buildFabricNodes);
        de.mts.beyondstorage.neoforge.block.EnterpriseAccessPointBlock.registerBlockEntityType(
                de.mts.beyondstorage.core.controlplane.ApHardwareTier.WIFI6_1G,
                de.mts.beyondstorage.neoforge.registry.ModBlockEntities.AP_WIFI6_1G);
        de.mts.beyondstorage.neoforge.block.EnterpriseAccessPointBlock.registerBlockEntityType(
                de.mts.beyondstorage.core.controlplane.ApHardwareTier.WIFI7_10G,
                de.mts.beyondstorage.neoforge.registry.ModBlockEntities.AP_WIFI7_10G);
        de.mts.beyondstorage.neoforge.block.EnterpriseAccessPointBlock.registerBlockEntityType(
                de.mts.beyondstorage.core.controlplane.ApHardwareTier.ENTERPRISE_25G,
                de.mts.beyondstorage.neoforge.registry.ModBlockEntities.AP_ENTERPRISE_25G);
        de.mts.beyondstorage.neoforge.item.NetworkPatchToolItem.setSelectionComponentSupplier(
                ModDataComponents.PATCH_TOOL_SELECTION);
        de.mts.beyondstorage.neoforge.item.NetworkPatchToolItem.setBlockHandler(this::handlePatchToolBlockUse);
        de.mts.beyondstorage.neoforge.item.WirelessNetworkTerminalItem.setSessionComponentSupplier(
                ModDataComponents.WIRELESS_TERMINAL_SESSION);
    }

    private void syncNetworkResearchBays(long networkId) {
        if (!this.server.isSameThread()) {
            return;
        }
        List<NodePos> bayPositions = null;
        if (this.simulationLock.tryLock()) {
            try {
                ManagedNetwork net = this.topology.getNetwork(networkId);
                if (net != null) {
                    bayPositions = new ArrayList<>();
                    for (NodePos nodePos : net.getMemberNodes()) {
                        if (this.topology.getResearchBays().contains(nodePos)) {
                            bayPositions.add(nodePos);
                        }
                    }
                }
            } finally {
                this.simulationLock.unlock();
            }
        }
        if (bayPositions == null) {
            return;
        }
        for (NodePos bayPos : bayPositions) {
            ServerLevel level = this.server.getLevel(bayPos.toDimensionKey());
            if (level != null && level.isLoaded(bayPos.toBlockPos())
                    && level.getBlockEntity(bayPos.toBlockPos())
                    instanceof de.mts.beyondstorage.neoforge.blockentity.ResearchBayBlockEntity bayBe) {
                bayBe.refreshScanningStateFromRuntime(level);
            }
        }
    }

    @Nullable
    public static BeyondStorageRuntimeManager getActive() {
        return ACTIVE;
    }

    public static void onServerStarting(ServerStartingEvent event) {
        MinecraftServer server = event.getServer();
        BeyondStorageSavedData savedData = server.overworld()
                .getDataStorage()
                .computeIfAbsent(BeyondStorageSavedData.TYPE);

        BeyondStorageRuntimeManager manager = new BeyondStorageRuntimeManager(server, savedData);
        manager.setUseExplicitControlPlane(true);
        manager.loadFromSavedData();
        manager.startWorker();
        ACTIVE = manager;
        BeyondStorageMod.LOGGER.info(
                "Beyond Storage runtime started ({} network(s), {} partition(s), {} interned key(s)).",
                manager.topology.getAllNetworks().size(),
                manager.topology.getGlobalPartitions().size(),
                manager.interner.size()
        );
    }

    public static void onDatapackSync(OnDatapackSyncEvent event) {
        BeyondStorageRuntimeManager manager = ACTIVE;
        if (manager == null) {
            return;
        }
        manager.markAllNetworksRecipesDirty();
    }

    public static void onServerTickPost(ServerTickEvent.Post event) {
        BeyondStorageRuntimeManager manager = ACTIVE;
        if (manager == null) {
            return;
        }
        manager.tickMainThread();
    }

    public static void onLevelSave(LevelEvent.Save event) {
        BeyondStorageRuntimeManager manager = ACTIVE;
        if (manager == null) {
            return;
        }
        if (event.getLevel() == manager.server.overworld()) {
            manager.flushToSavedData();
        }
    }

    public static void onServerStopping(ServerStoppingEvent event) {
        BeyondStorageRuntimeManager manager = ACTIVE;
        if (manager == null) {
            return;
        }
        ACTIVE = null;
        manager.shutdown();
    }

    private void loadFromSavedData() {
        this.savedData.restoreInternerAndVariants(this.interner, this.variantRegistry, this.server.registryAccess());
        this.dielectricCoolantKey = this.variantRegistry.internPlainFluid(Identifier.parse(COOLANT_CANONICAL_ID));
        this.topology.setDielectricCoolantKey(this.dielectricCoolantKey);

        this.topology.restoreIdGenerators(
                this.savedData.getNextNetworkId(),
                this.savedData.getNextRackId(),
                this.savedData.getNextPartitionId(),
                this.savedData.getNextModuleId(),
                this.savedData.getNextGateId(),
                this.savedData.getNextExtractorId()
        );

        Map<Long, StoragePartition> restoredPartitions = this.savedData.restorePartitions();
        for (StoragePartition p : restoredPartitions.values()) {
            this.topology.registerPartition(p);
        }

        for (BeyondStorageSavedData.PersistedGateRecord gr : this.savedData.getGates()) {
            Direction facing = Direction.byName(gr.facingName());
            if (facing == null) {
                facing = Direction.NORTH;
            }
            this.topology.upsertGate(new NetworkTopologyService.GateNodeMeta(
                    gr.gateId(), gr.pos(), gr.mode(), gr.priority(),
                    gr.filterIds(), gr.feBridgeEnabled(), gr.maxFeBridgePerTick(),
                    facing, gr.filterMode(), gr.processingPatterns()
            ));
        }

        for (BeyondStorageSavedData.PersistedExtractorRecord er : this.savedData.getExtractors()) {
            ExtractorNode node = new ExtractorNode(er.nodeId());
            for (BeyondStorageSavedData.PersistedExtractorSlotRecord sr : er.slots()) {
                if (sr.unitOutputMb() > 0L) {
                    node.configureCadencedSlot(
                            sr.slot(), sr.outputKey(), sr.outputMbPerBatch(), sr.unitOutputMb(),
                            sr.in0Key(), sr.in0Amt(), sr.in1Key(), sr.in1Amt(), sr.in2Key(), sr.in2Amt(),
                            sr.fePerTick()
                    );
                    node.setPendingOutputMb(sr.slot(), sr.pendingOutputMb());
                } else {
                    node.configureSlot(
                            sr.slot(), sr.outputKey(), sr.outputMbPerBatch(),
                            sr.in0Key(), sr.in0Amt(), sr.in1Key(), sr.in1Amt(), sr.in2Key(), sr.in2Amt(),
                            sr.fePerTick()
                    );
                }
            }
            this.topology.registerRestoredExtractor(er.pos(), node);
        }

        for (BeyondStorageSavedData.PersistedAccessPointRecord apr : this.savedData.getAccessPoints()) {
            this.topology.upsertAccessPoint(apr.pos(), apr.rangeChunks(), apr.fePerTick());
        }

        for (NodePos tPos : this.savedData.getTerminals()) {
            this.topology.upsertTerminal(tPos);
        }

        this.topology.restoreResearchAndRoutingMetadata(this.savedData.getResearchAndRouting(), this.interner);

        this.serverBlueprintsById.clear();
        for (de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint bp : this.savedData.getServerBlueprints()) {
            this.serverBlueprintsById.put(bp.blueprintId(), bp);
        }

        this.pendingPinnedPlans.clear();
        for (BeyondStorageSavedData.NetworkRecord rec : this.savedData.getNetworks()) {
            ManagedNetwork restored = this.topology.restoreNetwork(rec);
            if (restored != null && !rec.pinnedPlans().isEmpty()) {
                this.pendingPinnedPlans.put(restored.getNetworkId(), new ArrayList<>(rec.pinnedPlans()));
            }
        }
        this.topology.finalizeRestoredPeripherals();
        this.controlPlaneManager.importSavedRecord(this.savedData.getControlPlane());
        this.controlPlaneManager.rebuildNow();
        synchronized (this.rackSlotControlPlaneIds) {
            this.rackSlotControlPlaneIds.clear();
            for (de.mts.beyondstorage.core.controlplane.ControlPlaneDevice dev : this.controlPlaneManager.getDevices()) {
                NodePos devPos = this.controlPlaneManager.getDevicePosition(dev.deviceNodeId());
                if (devPos != null && dev.baseU() >= 0 && dev.baseU() < CoreConstants.RACK_UNITS) {
                    this.rackSlotControlPlaneIds.put(new RackSlotKey(devPos, dev.baseU()), dev.deviceNodeId());
                }
            }
        }
        this.allRecipesDirty = true;
        rebuildTickSnapshot();
    }

    private void startWorker() {
        if (!this.running.compareAndSet(false, true)) {
            return;
        }
        Thread thread = new Thread(this::workerLoop, "BeyondStorage-Worker");
        thread.setDaemon(true);
        this.workerThread = thread;
        thread.start();
    }

    /**
     * Executes the strict Phase 3.0A safe-shutdown ordering:
     * <ol>
     *     <li>Stop accepting new external inputs / plan requests</li>
     *     <li>Shutdown {@link CraftingPlanCoordinator}</li>
     *     <li>Stop and join the worker thread</li>
     *     <li>Acquire {@code simulationLock}</li>
     *     <li>Drain remaining bridge commands</li>
     *     <li>Clear pending external dispatches</li>
     *     <li>Cancel all active crafting jobs (atomic escrow rollback)</li>
     *     <li>Flush state to {@link BeyondStorageSavedData}</li>
     * </ol>
     */
    public static void executeSafeShutdownSequence(
            Runnable stopAccepting,
            Runnable shutdownCoordinator,
            Runnable stopAndJoinWorker,
            ReentrantLock lock,
            Runnable drainBridge,
            Runnable clearExternalDispatches,
            Runnable cancelAllNetworkJobs,
            Runnable flushSavedData
    ) {
        stopAccepting.run();
        shutdownCoordinator.run();
        stopAndJoinWorker.run();
        lock.lock();
        try {
            drainBridge.run();
            clearExternalDispatches.run();
            cancelAllNetworkJobs.run();
            flushSavedData.run();
        } finally {
            lock.unlock();
        }
    }

    private void shutdown() {
        executeSafeShutdownSequence(
                () -> this.acceptingNewRequests.set(false),
                this.craftingPlanCoordinator::shutdown,
                () -> {
                    this.running.set(false);
                    Thread worker = this.workerThread;
                    if (worker != null) {
                        LockSupport.unpark(worker);
                        try {
                            worker.join(SHUTDOWN_JOIN_MS);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }
                },
                this.simulationLock,
                this::drainInboundCommandsOnWorker,
                this.externalCraftingDispatchManager::clearAll,
                () -> {
                    for (ManagedNetwork managed : this.topology.getAllNetworks()) {
                        NetworkState state = managed.getState();
                        state.getCraftingJobManager().cancelAllJobs(state.getStoragePool(), state.getComputePool());
                        managed.getFabricTopology().reset();
                    }
                    this.rackColumnManager.clear();
                    this.fabricTopologyManager.reset();
                    de.mts.beyondstorage.neoforge.fabric.CableTrayFabricBridge.reset();
                },
                this::flushToSavedDataLocked
        );
        this.workerThread = null;
        BeyondStorageMod.LOGGER.info("Beyond Storage runtime stopped and flushed.");
    }

    /**
     * Non-blocking main-thread tick bridge: enqueues light FE/tick signals, wakes the worker,
     * and drains ready outbound events without ever waiting/joining on the worker thread.
     */
    private void tickMainThread() {
        long tick = ++this.serverTickCounter;

        // O(1) clean fast-path: returns in 1 boolean check when fabric topology is unchanged.
        this.fabricTopologyManager.tick(tick);

        // Event-driven power graph compile (0 scans when !dirty) + zero-allocation FE distribution.
        if (this.cablePowerManager.isDirty() && this.simulationLock.tryLock()) {
            try {
                this.cablePowerManager.rebuildIfDirty(
                        this.topology, this.worldAccess, this.conductorAccess, this.knownCableConductors
                );
            } finally {
                this.simulationLock.unlock();
            }
        }
        this.cablePowerManager.tick();

        // Event-driven control plane compile (O(1), 0 allocations and 0 locks when !dirty).
        boolean controlPlaneWasDirty = this.controlPlaneManager.isDirty();
        this.controlPlaneManager.tick();
        if (controlPlaneWasDirty && !this.controlPlaneManager.isDirty()) {
            syncLoadedEnterpriseAccessPointsPoeState();
        }

        if (this.acceptingNewRequests.get() && (this.allRecipesDirty || !this.dirtyRecipeNetworks.isEmpty())) {
            syncDirtyRecipesOnMainThread();
        }

        ManagedNetwork[] snapshot = this.tickSnapshotNetworks;
        boolean offeredAny = false;
        for (ManagedNetwork net : snapshot) {
            net.getFabricTopology().tick(tick);
            long pulse = net.harvestPendingExternalFe();
            long rate = net.getDebugFeRatePerTick();
            long sum = pulse + rate;
            long totalFe = (sum < 0L) ? Long.MAX_VALUE : sum;
            if (this.mainToWorker.tryOffer(BridgeOpCode.SET_POWER_INPUT, net.getNetworkId(), totalFe, tick, 0L, 1)) {
                offeredAny = true;
            } else {
                // Preserve only the one-shot pulse FE if ring buffer is momentarily full.
                net.addPendingExternalFe(pulse);
            }
        }
        if (offeredAny) {
            Thread worker = this.workerThread;
            if (worker != null) {
                LockSupport.unpark(worker);
            }
        }

        this.workerToMain.drain(this::handleOutboundEvent, 256);

        tickRouterFeBridge();

        this.craftingPlanCoordinator.tickEviction(tick);

        if (this.acceptingNewRequests.get()) {
            this.externalCraftingDispatchManager.tick(
                    tick,
                    gateId -> ExternalCraftingDispatchManager.LiveMachineIoTarget.fromEndpoint(
                            this.loadedGates.get(gateId), this.variantRegistry
                    ),
                    this::getStoragePoolForNetworkVolatile,
                    this::emitExternalNodeResult
            );
        }

        if (tick % GATE_TRANSFER_INTERVAL_TICKS == 0L && !this.loadedGates.isEmpty()) {
            tickLoadedGates();
        }
    }

    private void tickRouterFeBridge() {
        if (!this.simulationLock.tryLock()) {
            return;
        }
        try {
            if (this.topology.getAllRouterLinks().isEmpty()) {
                return;
            }
            ManagedNetwork[] snapshot = this.tickSnapshotNetworks;
            for (ManagedNetwork mainNet : snapshot) {
                NetworkState mainState = mainNet.getState();
                int linkCount = mainState.getRouterLinkCount();
                if (linkCount <= 0) {
                    continue;
                }
                long mainStored = mainState.getPowerGrid().getStoredFe();
                if (mainStored <= 0L) {
                    continue;
                }
                for (int i = 0; i < linkCount && mainStored > 0L; i++) {
                    RouterLink link = mainState.getRouterLinkAt(i);
                    de.mts.beyondstorage.neoforge.routing.RouterSlotConfig slotCfg =
                            this.routerAclService.getConfig(link.getRouterId());
                    de.mts.beyondstorage.core.routing.SubnetPowerBridgeConfig pwrBridge = slotCfg.powerBridge();
                    boolean usePwrBridge = pwrBridge.isActive();
                    if (!link.isFeBridgeEnabled() && !usePwrBridge) {
                        continue;
                    }
                    ManagedNetwork subNet = this.topology.getNetwork(link.getSubNetworkId());
                    if (subNet == null || subNet.getNetworkId() == mainNet.getNetworkId()) {
                        continue;
                    }
                    NetworkTopologyService.RouterUplinkStatus status =
                            this.topology.inspectRouterStatus(link.getRouterId(), subNet.getNetworkId());
                    if (status == null || !status.uplinkConnected() || status.cycleBlocked()) {
                        continue;
                    }
                    long subFeDemand = Math.max(0L, subNet.getState().getTotalFeDemand());
                    long transfer;
                    if (usePwrBridge) {
                        transfer = de.mts.beyondstorage.core.routing.SubnetPowerBridge.transferTick(
                                mainState.getPowerGrid(),
                                subNet.getState().getPowerGrid(),
                                subFeDemand,
                                pwrBridge
                        );
                        mainStored = mainState.getPowerGrid().getStoredFe();
                    } else {
                        long allowed = link.computeAllowedFeTransfer(subFeDemand);
                        transfer = Math.min(mainStored, allowed);
                        if (transfer > 0L) {
                            mainStored -= transfer;
                            mainState.getPowerGrid().setStoredFe(mainStored);
                        }
                    }
                    if (transfer > 0L) {
                        subNet.addPendingExternalFe(transfer);
                        this.routerAclService.getTelemetry(link.getRouterId()).setLastPowerBridgeFePerTick(transfer);
                    }
                }
            }
        } finally {
            this.simulationLock.unlock();
        }
    }

    private void handleOutboundEvent(byte opCode, long networkId, long arg0, long arg1, long arg2, int flags) {
        if (opCode == BridgeOpCode.NETWORK_SNAPSHOT_DIRTY) {
            this.savedData.setDirty();
            if (flags == 1) {
                updateCoolingTowerBlockState(arg0, (byte) arg1);
            }
            syncNetworkRackRenderStates(networkId);
        } else if (opCode == BridgeOpCode.DISPATCH_EXTERNAL_NODE) {
            handleExternalNodeDispatch(networkId, arg0, arg1, arg2, flags);
        } else if (opCode == BridgeOpCode.RESEARCH_STATE_CHANGED) {
            LongConsumer listener = this.researchStateChangedListener;
            if (listener != null) {
                listener.accept(networkId);
            }
        }
    }

    public void registerLoadedGate(LoadedGateEndpoint endpoint) {
        long gateId = endpoint.getGateId();
        if (gateId <= 0L) {
            return;
        }
        this.loadedGates.put(gateId, endpoint);
        runExclusiveBarrier(topo -> topo.setGateChunkLoaded(gateId, true));
    }

    public void unregisterLoadedGate(long gateId) {
        if (gateId <= 0L) {
            return;
        }
        this.loadedGates.remove(gateId);
        runExclusiveBarrier(topo -> topo.setGateChunkLoaded(gateId, false));
    }

    public byte resolveCableStatusAt(NodePos pos) {
        Byte status = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(pos);
            return (net == null) ? CableStatus.OFFLINE : CableStatus.fromNetworkState(net.getState());
        });
        return (status == null) ? CableStatus.OFFLINE : status;
    }

    /**
     * Immediately recomputes and applies the visual {@link MachineGateStatus} of a single gate
     * endpoint (used after GUI actions so badges/LEDs update without waiting for the 4-tick loop).
     */
    public void refreshEndpointStatus(ServerLevel level, LoadedGateEndpoint endpoint) {
        if (!endpoint.isEndpointValid()) {
            return;
        }
        BlockPos hostPos = endpoint.getHostPos();
        if (!level.isLoaded(hostPos)) {
            return;
        }
        MachineGateStatus computed = withExclusiveBarrier(topo -> computeEndpointStatusLocked(topo, level, endpoint));
        if (computed != null) {
            endpoint.setRuntimeStatus(level, computed);
        }
    }

    private MachineGateStatus computeEndpointStatusLocked(
            NetworkTopologyService topo,
            ServerLevel level,
            LoadedGateEndpoint endpoint
    ) {
        BlockPos hostPos = endpoint.getHostPos();
        NodePos gPos = NodePos.of(level.dimension(), hostPos);
        ManagedNetwork managed = topo.getNetworkAt(gPos);
        if (managed == null) {
            return MachineGateStatus.OFFLINE;
        }
        NetworkState state = managed.getState();
        boolean powered = state.getPowerGrid().isPowered();
        boolean hasPortDeficit = state.hasPortDeficit();
        byte mode = endpoint.getMode();
        byte filterMode = endpoint.getFilterMode();
        List<Identifier> filters = endpoint.getActiveFilterIds();
        boolean targetReady = isEndpointTargetReady(topo, level, gPos, endpoint, managed, mode);
        return MachineGateAttachment.computeExpectedStatus(
                true, powered, hasPortDeficit, targetReady, mode, filterMode, filters
        );
    }

    private boolean isEndpointTargetReady(
            NetworkTopologyService topo,
            ServerLevel level,
            NodePos gPos,
            LoadedGateEndpoint endpoint,
            ManagedNetwork managed,
            byte mode
    ) {
        Direction facing = endpoint.getFacing();
        if (mode == GateMode.SUBNET_UPLINK) {
            NetworkTopologyService.GateNodeMeta meta = topo.getGateMetaAt(gPos, facing);
            if (meta == null) {
                return false;
            }
            return topo.syncSubnetUplink(meta, managed) != null;
        }
        BlockPos targetPos = endpoint.getHostPos().relative(facing);
        if (!level.isLoaded(targetPos)) {
            return false;
        }
        Direction accessSide = facing.getOpposite();
        return level.getCapability(Capabilities.Item.BLOCK, targetPos, accessSide) != null
                || level.getCapability(Capabilities.Fluid.BLOCK, targetPos, accessSide) != null;
    }

    private void handleExternalNodeDispatch(long networkId, long jobId, long gateId, long recipeId, int batches) {
        if (!this.acceptingNewRequests.get() || jobId <= 0L || gateId <= 0L || batches <= 0) {
            return;
        }
        LoadedGateEndpoint endpoint = this.loadedGates.get(gateId);
        if (endpoint == null || !endpoint.isEndpointValid() || endpoint.getMode() != GateMode.CRAFTING_PROVIDER) {
            return;
        }
        boolean locked = false;
        try {
            locked = this.simulationLock.tryLock(BARRIER_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        if (!locked) {
            return;
        }
        int nodeIndex;
        boolean finalRootNode;
        RecipeEntry entry;
        CompiledCraftingPlan plan;
        try {
            ManagedNetwork managed = this.topology.getNetwork(networkId);
            if (managed == null) {
                return;
            }
            NetworkState netState = managed.getState();
            CraftingJobSlot slot = netState.getCraftingJobManager().getSlotByJobId(jobId);
            entry = netState.getRecipeTable().getRecipeById((int) recipeId);
            if (slot == null || entry == null) {
                return;
            }
            plan = slot.getPlan();
            nodeIndex = slot.getCurrentNodeIndex();
            finalRootNode = (plan != null && nodeIndex == plan.getNodeCount() - 1);
        } finally {
            this.simulationLock.unlock();
        }
        this.externalCraftingDispatchManager.enqueueDispatch(
                networkId, jobId, gateId, (int) recipeId, batches, nodeIndex, finalRootNode, entry, plan
        );
    }

    private boolean emitExternalNodeResult(
            long networkId,
            long jobId,
            long completedBatches,
            boolean outputAlreadyDeposited
    ) {
        int flags = ExternalCraftingDispatchManager.encodeResultFlags(outputAlreadyDeposited);
        boolean offered = this.mainToWorker.tryOffer(
                BridgeOpCode.EXTERNAL_NODE_RESULT, networkId, jobId, completedBatches, 0L, flags
        );
        if (offered) {
            Thread worker = this.workerThread;
            if (worker != null) {
                LockSupport.unpark(worker);
            }
        }
        return offered;
    }

    private void handleGateRemovedLocked(long networkId, long gateId, ManagedNetwork net) {
        this.externalCraftingDispatchManager.onGateRemoved(
                networkId,
                gateId,
                (nId, jobId) -> net.getState().getCraftingJobManager().onExternalNodeFailed(
                        jobId, net.getState().getStoragePool(), net.getState().getComputePool()
                )
        );
        markNetworkRecipesDirty(networkId);
    }

    private @Nullable StoragePool getStoragePoolForNetworkVolatile(long networkId) {
        ManagedNetwork managed = findNetworkVolatile(networkId);
        return (managed == null) ? null : managed.getState().getStoragePool();
    }

    private void tickLoadedGates() {
        if (!this.simulationLock.tryLock()) {
            return;
        }
        try {
            List<LoadedGateEndpoint> gates = new ArrayList<>(this.loadedGates.values());
            gates.sort(Comparator.comparingInt(LoadedGateEndpoint::getPriority).reversed()
                    .thenComparingLong(LoadedGateEndpoint::getGateId));

            for (LoadedGateEndpoint gate : gates) {
                if (!gate.isEndpointValid()) {
                    continue;
                }
                ServerLevel level = gate.getServerLevel();
                if (level == null) {
                    continue;
                }
                BlockPos gatePos = gate.getHostPos();
                if (!level.isLoaded(gatePos)) {
                    continue;
                }
                NodePos gPos = NodePos.of(level.dimension(), gatePos);
                ManagedNetwork managed = this.topology.getNetworkAt(gPos);
                if (managed == null) {
                    gate.setRuntimeStatus(level, MachineGateStatus.OFFLINE);
                    continue;
                }
                NetworkState state = managed.getState();
                if (state.hasPortDeficit()) {
                    gate.setRuntimeStatus(level, MachineGateStatus.NO_PORT);
                    continue;
                }
                if (!state.getPowerGrid().isPowered()) {
                    gate.setRuntimeStatus(level, MachineGateStatus.OFFLINE);
                    continue;
                }

                byte mode = gate.getMode();
                byte filterMode = gate.getFilterMode();
                Direction facing = gate.getFacing();
                if (mode == GateMode.SUBNET_UPLINK) {
                    NetworkTopologyService.GateNodeMeta meta = this.topology.getGateMetaAt(gPos, facing);
                    if (meta == null) {
                        gate.setRuntimeStatus(level, MachineGateStatus.PAUSED);
                        continue;
                    }
                    RouterLink link = this.topology.syncSubnetUplink(meta, managed);
                    if (link == null) {
                        gate.setRuntimeStatus(level, MachineGateStatus.PAUSED);
                        continue;
                    }
                    boolean transferred = executeSubnetUplink(link, managed, filterMode, gate.getActiveFilterIds());
                    gate.setRuntimeStatus(level, transferred ? MachineGateStatus.ACTIVE : MachineGateStatus.PAUSED);
                    continue;
                }

                BlockPos targetPos = gatePos.relative(facing);
                if (!level.isLoaded(targetPos)) {
                    gate.setRuntimeStatus(level, MachineGateStatus.PAUSED);
                    continue;
                }
                Direction accessSide = facing.getOpposite();
                if (mode == GateMode.CRAFTING_PROVIDER) {
                    boolean hasCap = level.getCapability(Capabilities.Item.BLOCK, targetPos, accessSide) != null
                            || level.getCapability(Capabilities.Fluid.BLOCK, targetPos, accessSide) != null;
                    gate.setRuntimeStatus(level, hasCap ? MachineGateStatus.ACTIVE : MachineGateStatus.PAUSED);
                    continue;
                }

                List<Identifier> filters = gate.getActiveFilterIds();
                if (mode == GateMode.EXPORTER && GateFilterMatcher.isExporterPaused(filterMode, filters)) {
                    gate.setRuntimeStatus(level, MachineGateStatus.PAUSED);
                    continue;
                }

                ResourceHandler<ItemResource> itemHandler = level.getCapability(Capabilities.Item.BLOCK, targetPos, accessSide);
                ResourceHandler<FluidResource> fluidHandler = level.getCapability(Capabilities.Fluid.BLOCK, targetPos, accessSide);
                if (itemHandler == null && fluidHandler == null) {
                    gate.setRuntimeStatus(level, MachineGateStatus.PAUSED);
                    continue;
                }

                boolean didTransfer = (mode == GateMode.IMPORTER)
                        ? executeGateImport(state, level.registryAccess(), itemHandler, fluidHandler, filterMode, filters)
                        : executeGateExport(state, itemHandler, fluidHandler, filterMode, filters);
                if (didTransfer) {
                    this.savedData.setDirty();
                }
                gate.setRuntimeStatus(level, MachineGateStatus.ACTIVE);
            }
        } finally {
            this.simulationLock.unlock();
        }
    }

    private int collectDistinctPoolKeys(StoragePool pool, byte kind) {
        final int[] count = {0};
        pool.forEachEntry(kind, (key, amount) -> {
            if (amount <= 0L) {
                return;
            }
            int n = count[0];
            for (int i = 0; i < n; i++) {
                if (this.exportScratchKeys[i] == key) {
                    return;
                }
            }
            if (n == this.exportScratchKeys.length) {
                this.exportScratchKeys = Arrays.copyOf(this.exportScratchKeys, n << 1);
            }
            this.exportScratchKeys[n] = key;
            count[0] = n + 1;
        });
        return count[0];
    }

    private boolean executeGateImport(
            NetworkState state,
            net.minecraft.core.HolderLookup.Provider registries,
            @Nullable ResourceHandler<ItemResource> itemHandler,
            @Nullable ResourceHandler<FluidResource> fluidHandler,
            byte filterMode,
            List<Identifier> filters
    ) {
        StoragePool pool = state.getStoragePool();
        BandwidthPool bw = state.getBandwidthPool();
        boolean movedAny = false;

        if (itemHandler != null && bw.getRemainingSubUnits() >= CoreConstants.ITEM_BANDWIDTH_UNITS) {
            int remainingItems = MAX_ITEM_TRANSFER_PER_PASS;
            for (int i = 0; i < itemHandler.size() && remainingItems > 0; i++) {
                ItemResource res = itemHandler.getResource(i);
                if (res.isEmpty()) {
                    continue;
                }
                Identifier itemId = BuiltInRegistries.ITEM.getKey(res.getItem());
                if (!GateFilterMatcher.matchesImporter(filterMode, filters, itemId)) {
                    continue;
                }
                long bwAllowed = bw.getRemainingSubUnits() / (long) CoreConstants.ITEM_BANDWIDTH_UNITS;
                int maxAttempt = (int) Math.min(remainingItems, Math.min(bwAllowed, itemHandler.getAmountAsLong(i)));
                if (maxAttempt <= 0) {
                    break;
                }
                long key = this.variantRegistry.internItemResource(res, registries);
                long storageSpace = pool.insertThrottled(key, maxAttempt, true);
                int toPull = (int) Math.min(maxAttempt, storageSpace);
                if (toPull <= 0) {
                    continue;
                }
                try (Transaction tx = Transaction.openRoot()) {
                    int extracted = itemHandler.extract(i, res, toPull, tx);
                    if (extracted > 0) {
                        long inserted = pool.insertThrottled(key, extracted, false);
                        if (inserted == extracted && bw.tryConsumeExact(extracted * (long) CoreConstants.ITEM_BANDWIDTH_UNITS, BandwidthPool.DIR_INGRESS)) {
                            tx.commit();
                            remainingItems -= extracted;
                            movedAny = true;
                        } else if (inserted > 0L) {
                            pool.extract(key, inserted, false);
                        }
                    }
                }
            }
        }

        if (fluidHandler != null && bw.getRemainingSubUnits() >= CoreConstants.FLUID_MB_BANDWIDTH_UNITS) {
            int remainingMb = MAX_FLUID_TRANSFER_MB_PER_PASS;
            for (int i = 0; i < fluidHandler.size() && remainingMb > 0; i++) {
                FluidResource res = fluidHandler.getResource(i);
                if (res.isEmpty()) {
                    continue;
                }
                Identifier fluidId = BuiltInRegistries.FLUID.getKey(res.getFluid());
                if (!GateFilterMatcher.matchesImporter(filterMode, filters, fluidId)) {
                    continue;
                }
                long bwAllowed = bw.getRemainingSubUnits();
                int maxAttempt = (int) Math.min(remainingMb, Math.min(bwAllowed, fluidHandler.getAmountAsLong(i)));
                if (maxAttempt <= 0) {
                    break;
                }
                long key = this.variantRegistry.internFluidResource(res, registries);
                long storageSpace = pool.insertThrottled(key, maxAttempt, true);
                int toPull = (int) Math.min(maxAttempt, storageSpace);
                if (toPull <= 0) {
                    continue;
                }
                try (Transaction tx = Transaction.openRoot()) {
                    int extracted = fluidHandler.extract(i, res, toPull, tx);
                    if (extracted > 0) {
                        long inserted = pool.insertThrottled(key, extracted, false);
                        if (inserted == extracted && bw.tryConsumeExact(extracted, BandwidthPool.DIR_INGRESS)) {
                            tx.commit();
                            remainingMb -= extracted;
                            movedAny = true;
                        } else if (inserted > 0L) {
                            pool.extract(key, inserted, false);
                        }
                    }
                }
            }
        }
        return movedAny;
    }

    private boolean executeGateExport(
            NetworkState state,
            @Nullable ResourceHandler<ItemResource> itemHandler,
            @Nullable ResourceHandler<FluidResource> fluidHandler,
            byte filterMode,
            List<Identifier> filters
    ) {
        if (GateFilterMatcher.isExporterPaused(filterMode, filters)) {
            return false;
        }
        StoragePool pool = state.getStoragePool();
        BandwidthPool bw = state.getBandwidthPool();
        boolean movedAny = false;
        int remainingItems = MAX_ITEM_TRANSFER_PER_PASS;
        int remainingMb = MAX_FLUID_TRANSFER_MB_PER_PASS;

        if (itemHandler != null && remainingItems > 0 && bw.getRemainingSubUnits() >= CoreConstants.ITEM_BANDWIDTH_UNITS) {
            int itemKeyCount = collectDistinctPoolKeys(pool, ResourceKind.ITEM);
            for (int i = 0; i < itemKeyCount && remainingItems > 0; i++) {
                long key = this.exportScratchKeys[i];
                Identifier regId = this.variantRegistry.getRegistryId(key);
                if (!GateFilterMatcher.matchesExporter(filterMode, filters, regId)) {
                    continue;
                }
                ItemResource res = this.variantRegistry.getItemResource(key);
                if (res == null || res.isEmpty()) {
                    continue;
                }
                long bwAllowed = bw.getRemainingSubUnits() / (long) CoreConstants.ITEM_BANDWIDTH_UNITS;
                if (bwAllowed <= 0L) {
                    break;
                }
                long avail = pool.extractThrottled(key, Math.min(remainingItems, bwAllowed), true);
                int toPush = (int) Math.min(remainingItems, avail);
                if (toPush <= 0) {
                    continue;
                }
                try (Transaction tx = Transaction.openRoot()) {
                    int accepted = itemHandler.insert(res, toPush, tx);
                    if (accepted > 0 && bw.tryConsumeExact(accepted * (long) CoreConstants.ITEM_BANDWIDTH_UNITS, BandwidthPool.DIR_EGRESS)) {
                        pool.extractThrottled(key, accepted, false);
                        tx.commit();
                        remainingItems -= accepted;
                        movedAny = true;
                    }
                }
            }
        }

        if (fluidHandler != null && remainingMb > 0 && bw.getRemainingSubUnits() >= CoreConstants.FLUID_MB_BANDWIDTH_UNITS) {
            int fluidKeyCount = collectDistinctPoolKeys(pool, ResourceKind.FLUID);
            for (int i = 0; i < fluidKeyCount && remainingMb > 0; i++) {
                long key = this.exportScratchKeys[i];
                Identifier regId = this.variantRegistry.getRegistryId(key);
                if (!GateFilterMatcher.matchesExporter(filterMode, filters, regId)) {
                    continue;
                }
                FluidResource res = this.variantRegistry.getFluidResource(key);
                if (res == null || res.isEmpty()) {
                    continue;
                }
                long bwAllowed = bw.getRemainingSubUnits();
                if (bwAllowed <= 0L) {
                    break;
                }
                long avail = pool.extractThrottled(key, Math.min(remainingMb, bwAllowed), true);
                int toPush = (int) Math.min(remainingMb, avail);
                if (toPush <= 0) {
                    continue;
                }
                try (Transaction tx = Transaction.openRoot()) {
                    int accepted = fluidHandler.insert(res, toPush, tx);
                    if (accepted > 0 && bw.tryConsumeExact(accepted, BandwidthPool.DIR_EGRESS)) {
                        pool.extractThrottled(key, accepted, false);
                        tx.commit();
                        remainingMb -= accepted;
                        movedAny = true;
                    }
                }
            }
        }
        return movedAny;
    }

    private boolean executeSubnetUplink(RouterLink link, ManagedNetwork mainNet, byte filterMode, List<Identifier> filters) {
        ManagedNetwork subNet = this.topology.getNetwork(link.getSubNetworkId());
        if (subNet == null) {
            return false;
        }
        boolean didAny = false;
        if (link.isFeBridgeEnabled() && mainNet.getState().getPowerGrid().getStoredFe() > 0L) {
            long transferFe = link.computeAllowedFeTransfer(
                    Math.min(mainNet.getState().getPowerGrid().getStoredFe(), 1_000L * GATE_TRANSFER_INTERVAL_TICKS)
            );
            if (transferFe > 0L) {
                long before = mainNet.getState().getPowerGrid().getStoredFe();
                mainNet.getState().getPowerGrid().setStoredFe(before - transferFe);
                subNet.addPendingExternalFe(transferFe);
                didAny = true;
            }
        }
        long effBw = link.computeEffectiveBandwidthSubUnits(
                mainNet.getState().getBandwidthPool().getRemainingSubUnits(),
                subNet.getState().getBandwidthPool().getRemainingSubUnits()
        );
        long movedUnits = 0L;

        // MAIN -> SUB governed by inboundRules
        if (effBw > 0L) {
            long movedIn = transferAcrossRouter(
                    mainNet, subNet, link.getInboundRules(), effBw, filterMode, filters
            );
            effBw -= movedIn;
            movedUnits += movedIn;
            if (movedIn > 0L) {
                didAny = true;
            }
        }
        // SUB -> MAIN governed by outboundRules
        if (effBw > 0L) {
            long movedOut = transferAcrossRouter(
                    subNet, mainNet, link.getOutboundRules(), effBw, filterMode, filters
            );
            movedUnits += movedOut;
            if (movedOut > 0L) {
                didAny = true;
            }
        }
        link.setLastTransferredSubUnits(movedUnits);
        return didAny;
    }

    private long transferAcrossRouter(
            ManagedNetwork srcNet,
            ManagedNetwork dstNet,
            de.mts.beyondstorage.core.network.RouterRuleSet rules,
            long maxBwSubUnits,
            byte filterMode,
            List<Identifier> filters
    ) {
        StoragePool src = srcNet.getState().getStoragePool();
        StoragePool dst = dstNet.getState().getStoragePool();
        BandwidthPool srcBw = srcNet.getState().getBandwidthPool();
        BandwidthPool dstBw = dstNet.getState().getBandwidthPool();
        long effBw = maxBwSubUnits;
        long movedUnits = 0L;

        int itemKeyCount = collectDistinctPoolKeys(src, ResourceKind.ITEM);
        for (int i = 0; i < itemKeyCount && effBw >= CoreConstants.ITEM_BANDWIDTH_UNITS; i++) {
            long key = this.exportScratchKeys[i];
            if (!rules.isTransferAllowed(key)) {
                continue;
            }
            if (!filters.isEmpty()) {
                Identifier regId = this.variantRegistry.getRegistryId(key);
                if (!GateFilterMatcher.matchesSubnetBridge(filterMode, filters, regId)) {
                    continue;
                }
            }
            long maxItems = effBw / (long) CoreConstants.ITEM_BANDWIDTH_UNITS;
            long avail = src.extract(key, Math.min(MAX_ITEM_TRANSFER_PER_PASS, maxItems), true);
            long space = dst.insert(key, avail, true);
            if (space > 0L) {
                long cost = space * (long) CoreConstants.ITEM_BANDWIDTH_UNITS;
                if (srcBw.tryConsumeExact(cost, BandwidthPool.DIR_EGRESS)
                        && dstBw.tryConsumeExact(cost, BandwidthPool.DIR_INGRESS)) {
                    src.extract(key, space, false);
                    dst.insert(key, space, false);
                    effBw -= cost;
                    movedUnits += cost;
                }
            }
        }

        int fluidKeyCount = collectDistinctPoolKeys(src, ResourceKind.FLUID);
        for (int i = 0; i < fluidKeyCount && effBw > 0L; i++) {
            long key = this.exportScratchKeys[i];
            if (!rules.isTransferAllowed(key)) {
                continue;
            }
            if (!filters.isEmpty()) {
                Identifier regId = this.variantRegistry.getRegistryId(key);
                if (!GateFilterMatcher.matchesSubnetBridge(filterMode, filters, regId)) {
                    continue;
                }
            }
            long avail = src.extract(key, Math.min(MAX_FLUID_TRANSFER_MB_PER_PASS, effBw), true);
            long space = dst.insert(key, avail, true);
            if (space > 0L
                    && srcBw.tryConsumeExact(space, BandwidthPool.DIR_EGRESS)
                    && dstBw.tryConsumeExact(space, BandwidthPool.DIR_INGRESS)) {
                src.extract(key, space, false);
                dst.insert(key, space, false);
                effBw -= space;
                movedUnits += space;
            }
        }
        return movedUnits;
    }

    public WirelessCheckResult checkWirelessAccess(long networkId, String playerDimension, int playerChunkX, int playerChunkZ) {
        Identifier dimId = Identifier.tryParse(playerDimension);
        return checkWirelessAccess(networkId, dimId, true, playerDimension, playerChunkX, playerChunkZ);
    }

    public WirelessCheckResult checkWirelessAccess(
            long networkId,
            @Nullable Identifier boundDimensionId,
            boolean hasMatchingTablet,
            String playerDimension,
            int playerChunkX,
            int playerChunkZ
    ) {
        WirelessCheckResult res = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetwork(networkId);
            boolean exists = (net != null);
            boolean powered = false;
            boolean portDeficit = false;
            long itemUsed = 0L;
            long itemCap = 0L;
            long fluidUsed = 0L;
            long fluidCap = 0L;
            long feDemand = 0L;
            if (net != null) {
                NetworkState state = net.getState();
                state.forceRefreshTopology();
                powered = state.getPowerGrid().isPowered();
                portDeficit = state.hasPortDeficit();
                StoragePool pool = state.getStoragePool();
                itemUsed = pool.getTotalUsed(ResourceKind.ITEM);
                itemCap = pool.getTotalCapacity(ResourceKind.ITEM);
                fluidUsed = pool.getTotalUsed(ResourceKind.FLUID);
                fluidCap = pool.getTotalCapacity(ResourceKind.FLUID);
                feDemand = state.getTotalFeDemand();
            }
            AccessPointRegistry.WirelessQueryResult q = de.mts.beyondstorage.neoforge.menu.TerminalAccessSource
                    .evaluateWirelessRoaming(
                            topo.getAccessPointRegistry(),
                            networkId,
                            boundDimensionId,
                            hasMatchingTablet,
                            exists,
                            powered,
                            portDeficit,
                            playerDimension,
                            playerChunkX,
                            playerChunkZ
                    );
            return new WirelessCheckResult(q, itemUsed, itemCap, fluidUsed, fluidCap, feDemand);
        });
        return (res != null)
                ? res
                : new WirelessCheckResult(
                new AccessPointRegistry.WirelessQueryResult(AccessPointRegistry.WirelessStatus.NETWORK_OFFLINE, null, -1, 0),
                0L, 0L, 0L, 0L, 0L
        );
    }

    private void syncNetworkRackRenderStates(long networkId) {
        if (!this.simulationLock.tryLock()) {
            return;
        }
        try {
            ManagedNetwork managed = this.topology.getNetwork(networkId);
            if (managed == null) {
                return;
            }
            List<NodePos> rackPositions = new ArrayList<>(managed.getMemberRacks());
            for (NodePos rPos : rackPositions) {
                ServerLevel level = this.server.getLevel(rPos.toDimensionKey());
                if (level == null || !level.isLoaded(rPos.toBlockPos())) {
                    continue;
                }
                if (!(level.getBlockEntity(rPos.toBlockPos()) instanceof ServerRackBlockEntity rackBe)) {
                    continue;
                }
                long rId = rackBe.getRackId();
                RackState rack = managed.getState().getRack(rId);
                if (rack == null) {
                    continue;
                }
                de.mts.beyondstorage.neoforge.blockentity.RackRenderState nextState =
                        RackDirectInteractionService.buildRackRenderState(
                                managed, rack, rackBe.exportModuleDataArray(), rackBe.exportHeightsByBaseU(),
                                rackBe.getKvmDeployedMask()
                        );
                rackBe.setRenderStateFromRuntime(nextState);
            }
            boolean online = managed.getState().getPowerGrid().isPowered() && !managed.getState().hasPortDeficit();
            for (NodePos nodePos : managed.getMemberNodes()) {
                if (!this.topology.getTerminals().contains(nodePos)) {
                    continue;
                }
                ServerLevel level = this.server.getLevel(nodePos.toDimensionKey());
                if (level == null || !level.isLoaded(nodePos.toBlockPos())) {
                    continue;
                }
                BlockState bState = level.getBlockState(nodePos.toBlockPos());
                if (bState.getBlock() instanceof de.mts.beyondstorage.neoforge.block.TerminalBlock
                        && bState.getValue(de.mts.beyondstorage.neoforge.block.TerminalBlock.ONLINE) != online) {
                    level.setBlock(
                            nodePos.toBlockPos(),
                            bState.setValue(de.mts.beyondstorage.neoforge.block.TerminalBlock.ONLINE, online),
                            Block.UPDATE_CLIENTS
                    );
                }
            }
            syncNetworkCableStatuses(managed);
        } finally {
            this.simulationLock.unlock();
        }
    }

    private void syncNetworkCableStatuses(ManagedNetwork managed) {
        byte cableStatus = CableStatus.fromNetworkState(managed.getState());
        for (NodePos nodePos : managed.getMemberNodes()) {
            ServerLevel level = this.server.getLevel(nodePos.toDimensionKey());
            if (level == null || !level.isLoaded(nodePos.toBlockPos())) {
                continue;
            }
            if (level.getBlockEntity(nodePos.toBlockPos()) instanceof NetworkCableBlockEntity cableBe) {
                cableBe.updateCableStatusFromRuntime(cableStatus);
            } else if (level.getBlockEntity(nodePos.toBlockPos()) instanceof de.mts.beyondstorage.neoforge.blockentity.CondensateExtractorBlockEntity extBe) {
                boolean netOnline = managed.getState().getPowerGrid().isPowered() && !managed.getState().hasPortDeficit();
                ExtractorNode extNode = this.topology.getExtractorAt(nodePos);
                extBe.setRenderStateFromRuntime(extBe.buildRenderState(extNode, netOnline));
            }
        }
    }

    private void updateCoolingTowerBlockState(long rackId, byte coreCoolingMode) {
        NodePos rackPos = this.topology.getRackPos(rackId);
        if (rackPos == null) {
            return;
        }
        ServerLevel level = this.server.getLevel(rackPos.toDimensionKey());
        if (level == null || !level.isLoaded(rackPos.toBlockPos())) {
            return;
        }
        BlockState rackState = level.getBlockState(rackPos.toBlockPos());
        if (!(rackState.getBlock() instanceof ServerRackBlock)) {
            return;
        }
        Direction facing = rackState.getValue(ServerRackBlock.FACING);
        BlockPos towerPos = rackPos.toBlockPos().relative(facing.getOpposite());
        if (!level.isLoaded(towerPos)) {
            return;
        }
        BlockState towerState = level.getBlockState(towerPos);
        if (!(towerState.getBlock() instanceof CoolingTowerBlock)) {
            return;
        }
        CoolingTowerMode desired = CoolingTowerMode.fromCoreMode(coreCoolingMode);
        if (towerState.getValue(CoolingTowerBlock.COOLING_MODE) != desired) {
            level.setBlock(towerPos, towerState.setValue(CoolingTowerBlock.COOLING_MODE, desired), Block.UPDATE_CLIENTS);
        }
    }

    private void workerLoop() {
        while (this.running.get() || !this.mainToWorker.isEmpty()) {
            if (this.mainToWorker.isEmpty()) {
                LockSupport.parkNanos(10_000_000L);
                continue;
            }
            if (!this.simulationLock.tryLock()) {
                LockSupport.parkNanos(250_000L);
                continue;
            }
            try {
                drainInboundCommandsOnWorker();
            } catch (Throwable t) {
                BeyondStorageMod.LOGGER.error("Error in BeyondStorage-Worker tick loop", t);
            } finally {
                this.simulationLock.unlock();
            }
        }
    }

    private void drainInboundCommandsOnWorker() {
        this.mainToWorker.drain(this::executeWorkerCommand, 512);
    }

    private void executeWorkerCommand(byte opCode, long networkId, long arg0, long arg1, long arg2, int flags) {
        ManagedNetwork managed = this.topology.getNetwork(networkId);
        if (managed == null) {
            return;
        }
        if (opCode == BridgeOpCode.EXTERNAL_NODE_RESULT) {
            NetworkState netState = managed.getState();
            boolean outputAlreadyDeposited = ExternalCraftingDispatchManager.decodeOutputAlreadyDeposited(flags);
            netState.getCraftingJobManager().onExternalNodeCompleted(
                    arg0,
                    arg1,
                    netState.getStoragePool(),
                    netState.getComputePool(),
                    outputAlreadyDeposited
            );
            return;
        }
        if (opCode != BridgeOpCode.SET_POWER_INPUT || flags != 1) {
            return;
        }
        NetworkState state = managed.getState();
        int rCount = state.getRackCount();
        if (managed.prevCoolingModes.length < rCount) {
            managed.prevCoolingModes = Arrays.copyOf(managed.prevCoolingModes, Math.max(8, rCount * 2));
        }
        byte[] prevModes = managed.prevCoolingModes;
        for (int i = 0; i < rCount; i++) {
            prevModes[i] = state.getRackAt(i).getActiveCoolingMode();
        }

        long prevRev = state.getRevision();
        boolean wasResearchActive = state.getResearchManager().getActiveJob().isActive();
        de.mts.beyondstorage.core.fabric.FabricSnapshot fabricSnap = managed.getFabricTopology().getActiveSnapshot();
        if (fabricSnap == de.mts.beyondstorage.core.fabric.FabricSnapshot.EMPTY) {
            fabricSnap = this.fabricTopologyManager.getActiveSnapshot();
        }
        state.setActiveFabricSnapshot(fabricSnap);
        state.tick(arg0, arg1, this.workerToMain);
        managed.refreshCachedPowerHints();
        boolean nowResearchActive = state.getResearchManager().getActiveJob().isActive();
        if (wasResearchActive && !nowResearchActive) {
            this.workerToMain.tryOffer(BridgeOpCode.RESEARCH_STATE_CHANGED, networkId, 0L, 0L, 0L, 0);
        }

        boolean anyCoolingChange = false;
        for (int i = 0; i < rCount; i++) {
            RackState rack = state.getRackAt(i);
            byte nowMode = rack.getActiveCoolingMode();
            if (nowMode != prevModes[i]) {
                anyCoolingChange = true;
                this.workerToMain.tryOffer(
                        BridgeOpCode.NETWORK_SNAPSHOT_DIRTY,
                        networkId,
                        rack.getRackId(),
                        nowMode,
                        0L,
                        1
                );
            }
        }
        if (!anyCoolingChange && state.getRevision() != prevRev) {
            this.workerToMain.tryOffer(BridgeOpCode.NETWORK_SNAPSHOT_DIRTY, networkId, 0L, 0L, 0L, 0);
        }
    }

    public <T> @Nullable T withExclusiveBarrier(Function<NetworkTopologyService, T> action) {
        boolean locked = false;
        try {
            locked = this.simulationLock.tryLock(BARRIER_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            BeyondStorageMod.LOGGER.warn("Interrupted waiting for BeyondStorage simulation barrier");
            return null;
        }
        if (!locked) {
            BeyondStorageMod.LOGGER.warn("Timed out after {} ms waiting for BeyondStorage simulation barrier", BARRIER_TIMEOUT_MS);
            return null;
        }
        T result;
        Map<NodePos, Byte> cableStatusUpdates = null;
        try {
            drainInboundCommandsOnWorker();
            result = action.apply(this.topology);
            rebuildTickSnapshot();
            this.savedData.setDirty();
            ManagedNetwork[] snap = this.tickSnapshotNetworks;
            if (snap.length > 0 || !this.lastCableStatusByPos.isEmpty()) {
                Map<NodePos, Byte> current = new LinkedHashMap<>();
                for (ManagedNetwork net : snap) {
                    byte status = CableStatus.fromNetworkState(net.getState());
                    for (NodePos nodePos : net.getMemberNodes()) {
                        current.put(nodePos, status);
                        Byte prev = this.lastCableStatusByPos.get(nodePos);
                        if (prev == null || prev != status) {
                            if (cableStatusUpdates == null) {
                                cableStatusUpdates = new LinkedHashMap<>();
                            }
                            cableStatusUpdates.put(nodePos, status);
                        }
                    }
                }
                for (NodePos prevPos : this.lastCableStatusByPos.keySet()) {
                    if (!current.containsKey(prevPos)) {
                        if (cableStatusUpdates == null) {
                            cableStatusUpdates = new LinkedHashMap<>();
                        }
                        cableStatusUpdates.put(prevPos, CableStatus.OFFLINE);
                    }
                }
                this.lastCableStatusByPos.clear();
                this.lastCableStatusByPos.putAll(current);
            }
        } finally {
            this.simulationLock.unlock();
        }
        if (cableStatusUpdates != null && this.server.isSameThread()) {
            for (Map.Entry<NodePos, Byte> entry : cableStatusUpdates.entrySet()) {
                NodePos nodePos = entry.getKey();
                ServerLevel level = this.server.getLevel(nodePos.toDimensionKey());
                if (level != null && level.isLoaded(nodePos.toBlockPos())
                        && level.getBlockEntity(nodePos.toBlockPos()) instanceof NetworkCableBlockEntity cableBe) {
                    cableBe.updateCableStatusFromRuntime(entry.getValue());
                }
            }
        }
        return result;
    }

    public void runExclusiveBarrier(Consumer<NetworkTopologyService> action) {
        withExclusiveBarrier(topo -> {
            action.accept(topo);
            return Boolean.TRUE;
        });
    }

    public void addExternalFe(long networkId, long amountFe) {
        if (networkId <= 0L || amountFe <= 0L) {
            return;
        }
        ManagedNetwork managed = findNetworkVolatile(networkId);
        if (managed != null) {
            managed.addPendingExternalFe(amountFe);
        }
    }

    public long getCachedStoredFe(long networkId) {
        ManagedNetwork managed = findNetworkVolatile(networkId);
        return (managed == null) ? 0L : managed.getCachedStoredFe();
    }

    public long getCachedUpsCapacityFe(long networkId) {
        ManagedNetwork managed = findNetworkVolatile(networkId);
        return (managed == null) ? 0L : managed.getCachedUpsCapacityFe();
    }

    @Nullable
    private ManagedNetwork findNetworkVolatile(long networkId) {
        for (ManagedNetwork net : this.tickSnapshotNetworks) {
            if (net.getNetworkId() == networkId) {
                return net;
            }
        }
        return null;
    }

    public long getDielectricCoolantKey() {
        return this.dielectricCoolantKey;
    }

    public ResourceKeyInterner getInterner() {
        return this.interner;
    }

    public ResourceVariantRegistry getVariantRegistry() {
        return this.variantRegistry;
    }

    public ServerTopologyAccess getWorldAccess() {
        return this.worldAccess;
    }

    public ServerCableConductorAccess getConductorAccess() {
        return this.conductorAccess;
    }

    public RackColumnManager getRackColumnManager() {
        return this.rackColumnManager;
    }

    public FabricTopologyManager getFabricTopologyManager() {
        return this.fabricTopologyManager;
    }

    public de.mts.beyondstorage.neoforge.routing.RouterAclService getRouterAclService() {
        return this.routerAclService;
    }

    public de.mts.beyondstorage.neoforge.controlplane.NetworkControlPlaneManager getControlPlaneManager() {
        return this.controlPlaneManager;
    }

    public boolean isUseExplicitControlPlane() {
        return this.useExplicitControlPlane;
    }

    public void setUseExplicitControlPlane(boolean useExplicitControlPlane) {
        this.useExplicitControlPlane = useExplicitControlPlane;
    }

    public boolean canEndpointReachStorage(
            long srcDeviceNodeId,
            long dstStorageDeviceNodeId,
            int requiredPermissionBit,
            int keyIndex
    ) {
        if (!this.useExplicitControlPlane) {
            return true;
        }
        return this.controlPlaneManager.canReachStorage(
                srcDeviceNodeId, dstStorageDeviceNodeId, requiredPermissionBit, keyIndex
        );
    }

    public byte getReachabilityKind(long srcDeviceNodeId, long dstStorageDeviceNodeId) {
        if (!this.useExplicitControlPlane) {
            return de.mts.beyondstorage.core.controlplane.CompiledControlPlaneSnapshot.REACH_LOCAL;
        }
        return this.controlPlaneManager.getReachabilityKind(srcDeviceNodeId, dstStorageDeviceNodeId);
    }

    public long syncEnterpriseAccessPoint(
            ServerLevel level,
            BlockPos pos,
            de.mts.beyondstorage.neoforge.blockentity.EnterpriseAccessPointBlockEntity apBe
    ) {
        de.mts.beyondstorage.core.controlplane.ApHardwareTier tier = apBe.getTier();
        long nodeId = apBe.getDeviceNodeId();
        if (nodeId <= 0L) {
            nodeId = this.controlPlaneManager.allocateDeviceNodeId();
            apBe.setDeviceNodeId(nodeId);
        }
        NodePos gPos = NodePos.of(level.dimension(), pos);
        de.mts.beyondstorage.neoforge.controlplane.DevicePortIntrospector.DeviceIntrospection intro =
                de.mts.beyondstorage.neoforge.controlplane.DevicePortIntrospector.introspectAccessPoint(nodeId, tier);
        de.mts.beyondstorage.core.controlplane.ControlPlaneDevice device = intro.toDevice(
                nodeId,
                apBe.getDisplayLabel(),
                tier.itemId(),
                -1,
                0L,
                0,
                true,
                0,
                0,
                0
        );
        this.controlPlaneManager.setAccessPointTier(nodeId, tier);
        this.controlPlaneManager.registerDevice(device, gPos);

        int rangeChunks = Math.max(1, (tier.rangeBlocks() + 15) / 16);
        int fePerTick = (int) Math.min(Integer.MAX_VALUE, Math.max(0L, tier.poeDrawFePerTick()));
        runExclusiveBarrier(topo -> topo.upsertAccessPoint(gPos, rangeChunks, fePerTick));

        de.mts.beyondstorage.core.controlplane.CompiledControlPlaneSnapshot snap =
                this.controlPlaneManager.getActiveSnapshot();
        apBe.setPoePowered(snap.isDeviceOnline(nodeId));
        return nodeId;
    }

    public void removeEnterpriseAccessPoint(
            ServerLevel level,
            BlockPos pos,
            de.mts.beyondstorage.neoforge.blockentity.@Nullable EnterpriseAccessPointBlockEntity apBe
    ) {
        NodePos gPos = NodePos.of(level.dimension(), pos);
        long nodeId = (apBe != null) ? apBe.getDeviceNodeId() : 0L;
        if (nodeId > 0L) {
            this.controlPlaneManager.removeDevice(nodeId);
        } else {
            List<Long> toRemove = new ArrayList<>();
            for (de.mts.beyondstorage.core.controlplane.ControlPlaneDevice dev : this.controlPlaneManager.getDevices()) {
                if (dev.role() == de.mts.beyondstorage.core.controlplane.DeviceRole.ACCESS_POINT
                        && gPos.equals(this.controlPlaneManager.getDevicePosition(dev.deviceNodeId()))) {
                    toRemove.add(dev.deviceNodeId());
                }
            }
            for (Long id : toRemove) {
                this.controlPlaneManager.removeDevice(id);
            }
        }
        runExclusiveBarrier(topo -> topo.onNodeRemoved(gPos, this.worldAccess));
    }

    public long autoRegisterDeviceForRackOrBlock(
            NodePos worldPos,
            String modelId,
            @Nullable String hostname,
            de.mts.beyondstorage.core.controlplane.DeviceRole role,
            int rackColumnIndex,
            long rackId,
            int baseU,
            boolean devicePowered,
            @Nullable ServerHardwareComponent serverHardware,
            @Nullable HardwareLookup hardwareLookup
    ) {
        long nodeId = this.controlPlaneManager.allocateDeviceNodeId();
        de.mts.beyondstorage.neoforge.controlplane.DevicePortIntrospector.DeviceIntrospection intro = null;
        de.mts.beyondstorage.core.controlplane.ApHardwareTier apTier =
                (modelId != null) ? de.mts.beyondstorage.core.controlplane.ApHardwareTier.byItemId(modelId) : null;
        if (apTier != null || role == de.mts.beyondstorage.core.controlplane.DeviceRole.ACCESS_POINT) {
            de.mts.beyondstorage.core.controlplane.ApHardwareTier effectiveTier =
                    (apTier != null) ? apTier : de.mts.beyondstorage.core.controlplane.ApHardwareTier.WIFI6_1G;
            intro = de.mts.beyondstorage.neoforge.controlplane.DevicePortIntrospector.introspectAccessPoint(nodeId, effectiveTier);
            this.controlPlaneManager.setAccessPointTier(nodeId, effectiveTier);
        } else if (role == de.mts.beyondstorage.core.controlplane.DeviceRole.SWITCH
                || role == de.mts.beyondstorage.core.controlplane.DeviceRole.L3_ROUTER) {
            intro = de.mts.beyondstorage.neoforge.controlplane.DevicePortIntrospector.introspectSwitchOrRouter(nodeId, modelId);
        } else if (role == de.mts.beyondstorage.core.controlplane.DeviceRole.SERVER) {
            intro = de.mts.beyondstorage.neoforge.controlplane.DevicePortIntrospector.introspectServer(
                    nodeId, serverHardware, hardwareLookup
            );
        } else if (role == de.mts.beyondstorage.core.controlplane.DeviceRole.TERMINAL) {
            intro = de.mts.beyondstorage.neoforge.controlplane.DevicePortIntrospector.introspectTerminal(nodeId);
        } else if (role == de.mts.beyondstorage.core.controlplane.DeviceRole.PERIPHERAL_GATE) {
            intro = de.mts.beyondstorage.neoforge.controlplane.DevicePortIntrospector.introspectPeripheralGate(nodeId);
        }
        if (intro == null) {
            intro = de.mts.beyondstorage.neoforge.controlplane.DevicePortIntrospector.introspectPeripheralGate(nodeId);
        }
        String safeModel = (modelId == null) ? "" : modelId;
        String safeHost = (hostname == null || hostname.isBlank()) ? (safeModel.isEmpty() ? ("node-" + nodeId) : safeModel) : hostname;
        de.mts.beyondstorage.core.controlplane.ControlPlaneDevice device = intro.toDevice(
                nodeId, safeHost, safeModel, rackColumnIndex, rackId, baseU, devicePowered, 0, 0, 0
        );
        this.controlPlaneManager.registerDevice(device, worldPos);
        if (device.role() == de.mts.beyondstorage.core.controlplane.DeviceRole.L3_ROUTER) {
            this.controlPlaneManager.autoSeedDefaultSubnetIfFirstRouter(nodeId, 0);
        }
        return nodeId;
    }

    public void syncRackControlPlaneDevices(
            ServerLevel level,
            BlockPos pos,
            ServerRackBlockEntity rackBe
    ) {
        if (ACTIVE != this || level == null || pos == null || rackBe == null) {
            return;
        }
        NodePos gPos = NodePos.of(level.dimension(), pos);
        long packedPos = RackColumnManager.packPos(pos);
        de.mts.beyondstorage.core.rack.column.RackColumnTopology col =
                this.rackColumnManager.getColumnForRack(gPos.dimension(), packedPos);
        if (col == null) {
            this.rackColumnManager.rebuildColumnAt(level, pos);
            col = this.rackColumnManager.getColumnForRack(gPos.dimension(), packedPos);
        }
        int colIndex = this.rackColumnManager.resolveColumnGroupIdForRack(gPos.dimension(), packedPos);
        HardwareLookup lookup = HardwareLookup.fromRegistry(level.registryAccess());
        syncSingleRackBlockControlPlaneDevices(level, pos, rackBe, colIndex, lookup);

        if (col != null && col.segmentPosLongs().size() > 1) {
            for (long segPosLong : col.segmentPosLongs()) {
                if (segPosLong == packedPos) {
                    continue;
                }
                BlockPos siblingPos = new BlockPos(
                        de.mts.beyondstorage.core.rack.column.RackColumnId.unpackX(segPosLong),
                        de.mts.beyondstorage.core.rack.column.RackColumnId.unpackY(segPosLong),
                        de.mts.beyondstorage.core.rack.column.RackColumnId.unpackZ(segPosLong)
                );
                if (!level.isLoaded(siblingPos)) {
                    continue;
                }
                if (!(level.getBlockEntity(siblingPos) instanceof ServerRackBlockEntity siblingBe)) {
                    continue;
                }
                NodePos siblingNodePos = NodePos.of(level.dimension(), siblingPos);
                boolean needsResync = false;
                synchronized (this.rackSlotControlPlaneIds) {
                    for (Map.Entry<RackSlotKey, Long> entry : this.rackSlotControlPlaneIds.entrySet()) {
                        if (entry.getKey().rackPos().equals(siblingNodePos)) {
                            de.mts.beyondstorage.core.controlplane.ControlPlaneDevice dev =
                                    this.controlPlaneManager.getDevice(entry.getValue());
                            if (dev != null && dev.rackColumnIndex() != colIndex) {
                                needsResync = true;
                                break;
                            }
                        }
                    }
                }
                if (needsResync) {
                    syncSingleRackBlockControlPlaneDevices(level, siblingPos, siblingBe, colIndex, lookup);
                }
            }
        }
    }

    private void syncSingleRackBlockControlPlaneDevices(
            ServerLevel level,
            BlockPos pos,
            ServerRackBlockEntity rackBe,
            int colIndex,
            HardwareLookup lookup
    ) {
        NodePos gPos = NodePos.of(level.dimension(), pos);
        long rackId = rackBe.getRackId();
        Set<Integer> activeBaseUs = new LinkedHashSet<>();

        synchronized (this.rackSlotControlPlaneIds) {
            for (int baseU = 0; baseU < CoreConstants.RACK_UNITS; baseU++) {
                ItemStack stack = rackBe.getModuleStackAtBaseU(baseU);
                int heightU = rackBe.getModuleHeightAtBaseU(baseU);
                if (stack.isEmpty() || heightU <= 0) {
                    continue;
                }
                Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
                if (itemId == null) {
                    continue;
                }
                String modelId = itemId.getPath();
                de.mts.beyondstorage.neoforge.fabric.SwitchLinkCatalog.SwitchLinkSpec swSpec =
                        de.mts.beyondstorage.neoforge.fabric.SwitchLinkCatalog.lookup(itemId.toString());
                boolean isKvmTerminal = stack.is(de.mts.beyondstorage.neoforge.registry.ModItems.RACK_TERMINAL.get());
                ServerHardwareComponent hw = stack.get(ModDataComponents.SERVER_HARDWARE.get());
                boolean isServer = de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.isAssembledServerItemId(itemId)
                        || hw != null;
                if (!isKvmTerminal && swSpec == null && !isServer) {
                    continue;
                }

                activeBaseUs.add(baseU);
                RackSlotKey key = new RackSlotKey(gPos, baseU);
                Long existingIdObj = this.rackSlotControlPlaneIds.get(key);
                boolean isNew = (existingIdObj == null || existingIdObj <= 0L);
                long nodeId = isNew ? this.controlPlaneManager.allocateDeviceNodeId() : existingIdObj;
                if (isNew) {
                    this.rackSlotControlPlaneIds.put(key, nodeId);
                }

                de.mts.beyondstorage.core.controlplane.ControlPlaneDevice existing =
                        this.controlPlaneManager.getDevice(nodeId);
                int staticIp = (existing != null) ? existing.staticIpv4() : 0;
                int staticPrefix = (existing != null) ? existing.staticPrefixLen() : 0;
                int staticGw = (existing != null) ? existing.staticGatewayIpv4() : 0;

                de.mts.beyondstorage.neoforge.controlplane.DevicePortIntrospector.DeviceIntrospection intro;
                String defaultHost;
                if (isKvmTerminal) {
                    intro = de.mts.beyondstorage.neoforge.controlplane.DevicePortIntrospector.introspectTerminal(nodeId);
                    defaultHost = (existing != null && !existing.hostname().isBlank())
                            ? existing.hostname()
                            : ("KVM-" + pos.getX() + "-" + pos.getZ() + "-U" + baseU);
                } else if (swSpec != null) {
                    intro = swSpec.isL3Router()
                            ? de.mts.beyondstorage.neoforge.controlplane.DevicePortIntrospector.introspectRouter(nodeId, swSpec)
                            : de.mts.beyondstorage.neoforge.controlplane.DevicePortIntrospector.introspectSwitch(nodeId, swSpec);
                    String prefix = swSpec.isL3Router() ? "Router-" : "Switch-";
                    defaultHost = (existing != null && !existing.hostname().isBlank())
                            ? existing.hostname()
                            : (prefix + "R" + rackId + "-U" + baseU);
                } else {
                    intro = de.mts.beyondstorage.neoforge.controlplane.DevicePortIntrospector.introspectServer(
                            nodeId, hw, lookup
                    );
                    if (hw != null && !hw.customName().isBlank()) {
                        defaultHost = hw.customName();
                    } else if (existing != null && !existing.hostname().isBlank()) {
                        defaultHost = existing.hostname();
                    } else {
                        defaultHost = "Server-R" + rackId + "-U" + baseU;
                    }
                }

                de.mts.beyondstorage.core.controlplane.ControlPlaneDevice device = intro.toDevice(
                        nodeId,
                        defaultHost,
                        modelId,
                        colIndex,
                        rackId,
                        baseU,
                        true,
                        staticIp,
                        staticPrefix,
                        staticGw
                );
                this.controlPlaneManager.registerDevice(device, gPos);
                if (isNew && device.role() == de.mts.beyondstorage.core.controlplane.DeviceRole.L3_ROUTER) {
                    this.controlPlaneManager.autoSeedDefaultSubnetIfFirstRouter(nodeId, 0);
                }
            }

            List<RackSlotKey> staleKeys = new ArrayList<>();
            for (RackSlotKey key : this.rackSlotControlPlaneIds.keySet()) {
                if (key.rackPos().equals(gPos) && !activeBaseUs.contains(key.baseU())) {
                    staleKeys.add(key);
                }
            }
            for (RackSlotKey staleKey : staleKeys) {
                Long staleId = this.rackSlotControlPlaneIds.remove(staleKey);
                if (staleId != null && staleId > 0L) {
                    this.controlPlaneManager.removeDevice(staleId);
                }
            }
        }
    }

    public void removeRackControlPlaneDevices(NodePos rackPos) {
        if (rackPos == null) {
            return;
        }
        synchronized (this.rackSlotControlPlaneIds) {
            List<RackSlotKey> toRemove = new ArrayList<>();
            for (RackSlotKey key : this.rackSlotControlPlaneIds.keySet()) {
                if (key.rackPos().equals(rackPos)) {
                    toRemove.add(key);
                }
            }
            for (RackSlotKey key : toRemove) {
                Long staleId = this.rackSlotControlPlaneIds.remove(key);
                if (staleId != null && staleId > 0L) {
                    this.controlPlaneManager.removeDevice(staleId);
                }
            }
        }
    }

    private net.minecraft.world.InteractionResult handlePatchToolBlockUse(
            net.minecraft.world.item.context.UseOnContext context,
            net.minecraft.server.level.ServerPlayer player,
            BlockPos pos,
            BlockState state,
            ItemStack stack
    ) {
        if (ACTIVE != this || !(context.getLevel() instanceof ServerLevel serverLevel)) {
            player.sendOverlayMessage(
                    net.minecraft.network.chat.Component.literal("Patch tool offline: runtime unavailable")
                            .withColor(UiTokens.STATUS_AMBER)
            );
            return net.minecraft.world.InteractionResult.CONSUME;
        }
        NodePos targetPos = NodePos.of(serverLevel.dimension(), pos);
        long deviceNodeId = 0L;
        Block block = state.getBlock();
        if (block instanceof ServerRackBlock
                && serverLevel.getBlockEntity(pos) instanceof ServerRackBlockEntity rackBe) {
            syncRackControlPlaneDevices(serverLevel, pos, rackBe);
            int hitU = (int) Math.clamp(Math.floor((context.getClickLocation().y - pos.getY()) * 16.0), 0, 15);
            long fallbackId = 0L;
            for (de.mts.beyondstorage.core.controlplane.ControlPlaneDevice dev : this.controlPlaneManager.getDevices()) {
                NodePos devPos = this.controlPlaneManager.getDevicePosition(dev.deviceNodeId());
                if (!targetPos.equals(devPos)) {
                    continue;
                }
                if (fallbackId <= 0L) {
                    fallbackId = dev.deviceNodeId();
                }
                int baseU = dev.baseU();
                if (baseU >= 0 && baseU < CoreConstants.RACK_UNITS) {
                    int span = Math.max(1, rackBe.getModuleHeightAtBaseU(baseU));
                    if (hitU >= baseU && hitU < baseU + span) {
                        deviceNodeId = dev.deviceNodeId();
                        break;
                    }
                }
            }
            if (deviceNodeId <= 0L) {
                deviceNodeId = fallbackId;
            }
        } else if (block instanceof de.mts.beyondstorage.neoforge.block.EnterpriseAccessPointBlock
                && serverLevel.getBlockEntity(pos) instanceof de.mts.beyondstorage.neoforge.blockentity.EnterpriseAccessPointBlockEntity apBe) {
            syncEnterpriseAccessPoint(serverLevel, pos, apBe);
            deviceNodeId = apBe.getDeviceNodeId();
        } else if (block instanceof de.mts.beyondstorage.neoforge.block.TerminalBlock) {
            for (de.mts.beyondstorage.core.controlplane.ControlPlaneDevice dev : this.controlPlaneManager.getDevices()) {
                if (dev.role() == de.mts.beyondstorage.core.controlplane.DeviceRole.TERMINAL
                        && targetPos.equals(this.controlPlaneManager.getDevicePosition(dev.deviceNodeId()))) {
                    deviceNodeId = dev.deviceNodeId();
                    break;
                }
            }
            if (deviceNodeId <= 0L) {
                deviceNodeId = autoRegisterDeviceForRackOrBlock(
                        targetPos,
                        "terminal",
                        "Terminal-" + pos.getX() + "-" + pos.getZ(),
                        de.mts.beyondstorage.core.controlplane.DeviceRole.TERMINAL,
                        -1,
                        0L,
                        0,
                        true,
                        null,
                        null
                );
            }
        } else {
            for (de.mts.beyondstorage.core.controlplane.ControlPlaneDevice dev : this.controlPlaneManager.getDevices()) {
                if (targetPos.equals(this.controlPlaneManager.getDevicePosition(dev.deviceNodeId()))) {
                    deviceNodeId = dev.deviceNodeId();
                    break;
                }
            }
        }

        if (deviceNodeId <= 0L) {
            player.sendOverlayMessage(
                    net.minecraft.network.chat.Component.literal("No control-plane ports registered at target")
                            .withColor(UiTokens.STATUS_AMBER)
            );
            return net.minecraft.world.InteractionResult.CONSUME;
        }
        de.mts.beyondstorage.neoforge.network.controlplane.PatchToolPopupOpenPayload popup =
                de.mts.beyondstorage.neoforge.network.controlplane.PatchToolPopupOpenPayload.fromDevice(
                        this.controlPlaneManager,
                        deviceNodeId,
                        de.mts.beyondstorage.neoforge.item.NetworkPatchToolItem.getSelection(stack)
                );
        if (popup != null) {
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, popup);
        }
        return net.minecraft.world.InteractionResult.CONSUME;
    }

    private void syncLoadedEnterpriseAccessPointsPoeState() {
        de.mts.beyondstorage.core.controlplane.CompiledControlPlaneSnapshot snap =
                this.controlPlaneManager.getActiveSnapshot();
        for (de.mts.beyondstorage.core.controlplane.ControlPlaneDevice dev : this.controlPlaneManager.getDevices()) {
            if (dev.role() != de.mts.beyondstorage.core.controlplane.DeviceRole.ACCESS_POINT) {
                continue;
            }
            NodePos pos = this.controlPlaneManager.getDevicePosition(dev.deviceNodeId());
            if (pos == null) {
                continue;
            }
            ServerLevel level = this.server.getLevel(pos.toDimensionKey());
            if (level == null || !level.isLoaded(pos.toBlockPos())) {
                continue;
            }
            if (level.getBlockEntity(pos.toBlockPos())
                    instanceof de.mts.beyondstorage.neoforge.blockentity.EnterpriseAccessPointBlockEntity apBe) {
                apBe.setPoePowered(snap.isDeviceOnline(dev.deviceNodeId()));
            }
        }
    }

    public void markFabricDirty() {
        this.fabricTopologyManager.markDirty();
        this.cablePowerManager.markDirty();
    }

    public int injectExternalCircuitFe(NodePos pos, int amount) {
        return this.cablePowerManager.injectExternalFe(pos, amount);
    }

    public void onCableConductorMutated(ServerLevel level, BlockPos pos) {
        NodePos gPos = NodePos.of(level.dimension(), pos);
        runExclusiveBarrier(topo -> {
            if (this.conductorAccess.isConductor(gPos)) {
                this.knownCableConductors.add(gPos);
            } else {
                this.knownCableConductors.remove(gPos);
            }
            for (Direction dir : Direction.values()) {
                NodePos nb = gPos.relative(dir);
                if (this.conductorAccess.isConductor(nb)) {
                    this.knownCableConductors.add(nb);
                }
            }
            Set<NodePos> endpoints = new LinkedHashSet<>();
            for (Direction dir : Direction.values()) {
                NodePos nb = gPos.relative(dir);
                if (this.worldAccess.isNetworkNode(nb)) {
                    endpoints.add(nb);
                }
            }
            de.mts.beyondstorage.neoforge.cabling.CableNetworkBridgeTracer.collectNearbyNetworkEndpoints(
                    gPos, this.worldAccess, this.conductorAccess, endpoints
            );
            topo.onConductorBridgeChanged(endpoints, this.worldAccess);
            this.cablePowerManager.markDirty();
            this.fabricTopologyManager.markDirty();
            rebuildTickSnapshot();
        });
    }

    /**
     * Event-driven recompilation invoked when a {@code CORE_L3} router's ACL rules or
     * {@code SubnetPowerBridgeConfig} change. Updates {@link RackColumnManager}, pushes the merged
     * snapshot to active {@link de.mts.beyondstorage.core.storage.hsm.HsmTieringEngine} instances,
     * and marks {@link FabricTopologyManager} dirty.
     */
    public void onRouterSlotConfigChanged(
            ServerLevel level,
            ServerRackBlockEntity rackBe,
            int baseU,
            long routerModuleId,
            de.mts.beyondstorage.neoforge.routing.RouterSlotConfig config
    ) {
        if (!this.acceptingNewRequests.get() || routerModuleId <= 0L) {
            return;
        }
        String itemId = rackBe.getRouterItemIdAt(baseU);
        long l3Mbps = de.mts.beyondstorage.neoforge.routing.RouterAclService.resolveRouterL3ThroughputMbps(itemId);
        Set<Integer> activeVlans = new LinkedHashSet<>();
        activeVlans.add(1);
        for (de.mts.beyondstorage.core.routing.RouterAclRule r : config.rules()) {
            if (r.sourceVlanId() > 0) {
                activeVlans.add(r.sourceVlanId());
            }
            if (r.targetVlanId() > 0) {
                activeVlans.add(r.targetVlanId());
            }
        }
        withExclusiveBarrier(topo -> {
            for (ManagedNetwork net : topo.getAllNetworks()) {
                StoragePool pool = net.getState().getStoragePool();
                for (int i = 0; i < pool.getPartitionCount(); i++) {
                    int v = pool.getPartitionAt(i).getVlanId();
                    if (v >= 1 && v <= 4094) {
                        activeVlans.add(v);
                    }
                }
            }
            return null;
        });

        Set<String> tagFilters = de.mts.beyondstorage.neoforge.routing.RouterAclService.collectTagFilters(config);
        var keyEntries = de.mts.beyondstorage.neoforge.routing.RouterAclService.buildKeyEntries(
                this.interner, tagFilters.isEmpty() ? null : ITEM_TAG_RESOLVER, tagFilters
        );
        de.mts.beyondstorage.core.routing.CompiledAclSnapshot compiled = this.routerAclService.updateRouterConfig(
                routerModuleId, config, l3Mbps, activeVlans, keyEntries
        );
        long packedPos = RackColumnManager.packPos(rackBe.getBlockPos());
        this.rackColumnManager.setRouterCompiledAcl(packedPos, baseU, compiled, l3Mbps);

        de.mts.beyondstorage.core.routing.CompiledAclSnapshot merged = this.routerAclService.getMergedSnapshot();
        runExclusiveBarrier(topo -> {
            for (ManagedNetwork net : topo.getAllNetworks()) {
                net.getState().getStoragePool().getHsmEngine().setAclSnapshot(merged);
            }
        });
        this.fabricTopologyManager.markDirty();
        this.savedData.setDirty();
    }

    /**
     * Locates a loaded {@code CORE_L3} router by its {@code routerModuleId} and opens its Router
     * Overlay UI for {@code player} (invoked when clicking a router row in Terminal Tab 2).
     */
    public boolean openRouterOverlayFromTerminal(
            net.minecraft.server.level.ServerPlayer player,
            ServerLevel level,
            long routerModuleId
    ) {
        if (routerModuleId <= 0L) {
            return false;
        }
        NodePos foundPos = withExclusiveBarrier(topo -> {
            for (ManagedNetwork net : topo.getAllNetworks()) {
                NetworkState state = net.getState();
                for (int ri = 0; ri < state.getRackCount(); ri++) {
                    RackState rack = state.getRackAt(ri);
                    for (int u = 0; u < CoreConstants.RACK_UNITS; u++) {
                        RackModuleSpec mod = rack.getModuleAtBaseU(u);
                        if (mod != null && mod.getModuleId() == routerModuleId) {
                            return topo.getRackPos(rack.getRackId());
                        }
                    }
                }
            }
            return null;
        });
        if (foundPos == null) {
            return false;
        }
        BlockPos bp = foundPos.toBlockPos();
        if (!level.isLoaded(bp)) {
            return false;
        }
        if (level.getBlockEntity(bp) instanceof ServerRackBlockEntity rackBe) {
            for (int u = 0; u < CoreConstants.RACK_UNITS; u++) {
                if (rackBe.getModuleIdAt(u) == routerModuleId && rackBe.isRouterModuleAt(u)) {
                    de.mts.beyondstorage.neoforge.menu.RouterConfigMenu.open(player, rackBe, u);
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Event-driven vertical 64U rack column rebuild and fabric dirty notification.
     * Must be invoked outside {@code simulationLock} on the server thread.
     */
    public void onRackColumnChanged(ServerLevel level, BlockPos pos) {
        if (!this.acceptingNewRequests.get()) {
            return;
        }
        this.rackColumnManager.rebuildColumnAt(level, pos);
        NodePos gPos = NodePos.of(level.dimension(), pos);
        ManagedNetwork net = findNetworkVolatile(getNetworkIdAtVolatile(gPos));
        if (net != null) {
            net.markFabricDirty();
            if (this.simulationLock.tryLock()) {
                try {
                    syncNetworkHsmColumnIndices(net);
                } finally {
                    this.simulationLock.unlock();
                }
            }
        }
    }

    private long getNetworkIdAtVolatile(NodePos gPos) {
        if (!this.simulationLock.tryLock()) {
            return 0L;
        }
        try {
            ManagedNetwork net = this.topology.getNetworkAt(gPos);
            return (net == null) ? 0L : net.getNetworkId();
        } finally {
            this.simulationLock.unlock();
        }
    }

    /**
     * Rebuilds and syncs a single rack's {@code RackRenderState} from live runtime state so
     * switches entering or leaving {@code CONFLICT_STANDBY} update their amber LED accurately.
     */
    public void syncSingleRackRenderState(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof ServerRackBlockEntity rackBe)) {
            return;
        }
        if (!this.simulationLock.tryLock()) {
            return;
        }
        de.mts.beyondstorage.neoforge.blockentity.RackRenderState nextState = null;
        try {
            NodePos gPos = NodePos.of(level.dimension(), pos);
            ManagedNetwork managed = this.topology.getNetworkAt(gPos);
            if (managed != null) {
                RackState rack = managed.getState().getRack(rackBe.getRackId());
                if (rack != null) {
                    nextState = RackDirectInteractionService.buildRackRenderState(
                            managed, rack, rackBe.exportModuleDataArray(), rackBe.exportHeightsByBaseU(),
                            rackBe.getKvmDeployedMask()
                    );
                }
            }
        } finally {
            this.simulationLock.unlock();
        }
        if (nextState != null) {
            rackBe.setRenderStateFromRuntime(nextState);
        }
    }

    public long allocatePartitionId() {
        Long id = withExclusiveBarrier(NetworkTopologyService::allocatePartitionId);
        return (id == null) ? 0L : id;
    }

    public long allocateModuleId() {
        Long id = withExclusiveBarrier(NetworkTopologyService::allocateModuleId);
        return (id == null) ? 0L : id;
    }

    public void flushToSavedData() {
        boolean locked = false;
        try {
            locked = this.simulationLock.tryLock(BARRIER_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            BeyondStorageMod.LOGGER.warn("Interrupted during BeyondStorage flushToSavedData");
            return;
        }
        if (!locked) {
            BeyondStorageMod.LOGGER.warn("Timed out during BeyondStorage flushToSavedData");
            return;
        }
        try {
            drainInboundCommandsOnWorker();
            flushToSavedDataLocked();
        } finally {
            this.simulationLock.unlock();
        }
    }

    private void flushToSavedDataLocked() {
        List<BeyondStorageSavedData.InternedKeyRecord> keys = BeyondStorageSavedData.exportInterner(this.interner);
        List<BeyondStorageSavedData.PartitionRecord> partitions =
                BeyondStorageSavedData.exportPartitions(this.topology.getGlobalPartitions());

        List<ManagedNetwork> sortedNets = new ArrayList<>(this.topology.getAllNetworks());
        sortedNets.sort(Comparator.comparingLong(ManagedNetwork::getNetworkId));

        List<BeyondStorageSavedData.NetworkRecord> netRecords = new ArrayList<>(sortedNets.size());
        for (ManagedNetwork managed : sortedNets) {
            NetworkState state = managed.getState();
            if (state.getRackCount() == 0) {
                continue;
            }
            List<BeyondStorageSavedData.PersistedRackRecord> racks = new ArrayList<>(state.getRackCount());
            for (int i = 0; i < state.getRackCount(); i++) {
                RackState rack = state.getRackAt(i);
                NodePos pos = this.topology.getRackPos(rack.getRackId());
                if (pos != null) {
                    racks.add(BeyondStorageSavedData.exportRack(rack, pos));
                }
            }
            List<BeyondStorageSavedData.KernelProgressRecord> research = new ArrayList<>();
            state.getResearchManager().exportKernelStates((kernelId, researched, status, unlockedRecipes) -> {
                List<Integer> list = new ArrayList<>(unlockedRecipes.length);
                for (int rid : unlockedRecipes) {
                    list.add(rid);
                }
                research.add(new BeyondStorageSavedData.KernelProgressRecord(kernelId, researched, status, list));
            });

            List<BeyondStorageSavedData.PinnedPlanRecord> pinned = BeyondStorageSavedData.exportPinnedPlans(state);
            if (pinned.isEmpty()) {
                List<BeyondStorageSavedData.PinnedPlanRecord> pending = this.pendingPinnedPlans.get(state.getNetworkId());
                if (pending != null && !pending.isEmpty()) {
                    pinned = List.copyOf(pending);
                }
            }

            netRecords.add(new BeyondStorageSavedData.NetworkRecord(
                    state.getNetworkId(),
                    state.getAnchorRackId(),
                    state.getPowerGrid().getStoredFe(),
                    managed.getMemberRacks(),
                    managed.getMemberNodes(),
                    racks,
                    research,
                    pinned,
                    managed.getHsmController().exportSavedRecord()
            ));
        }

        List<BeyondStorageSavedData.PersistedGateRecord> gateRecords = new ArrayList<>();
        for (NetworkTopologyService.GateNodeMeta gm : this.topology.getAllGates()) {
            List<ManualProcessingPattern> patterns = gm.processingPatterns();
            if (patterns.isEmpty()) {
                LoadedGateEndpoint loaded = this.loadedGates.get(gm.gateId());
                if (loaded != null && loaded.isEndpointValid()) {
                    patterns = loaded.getProcessingPatterns();
                }
            }
            gateRecords.add(new BeyondStorageSavedData.PersistedGateRecord(
                    gm.gateId(), gm.pos(), gm.mode(), gm.priority(),
                    gm.filterIds(), gm.feBridgeEnabled(), gm.maxFeBridgePerTick(),
                    gm.facing().getName(), gm.filterMode(), patterns
            ));
        }

        List<BeyondStorageSavedData.PersistedExtractorRecord> extractorRecords = new ArrayList<>();
        for (Map.Entry<NodePos, ExtractorNode> e : this.topology.getExtractorsByPos().entrySet()) {
            ExtractorNode ext = e.getValue();
            List<BeyondStorageSavedData.PersistedExtractorSlotRecord> slotRecords = new ArrayList<>();
            for (int s = 0; s < ExtractorNode.SLOT_COUNT; s++) {
                if (!ext.isSlotInstalled(s)) {
                    continue;
                }
                slotRecords.add(new BeyondStorageSavedData.PersistedExtractorSlotRecord(
                        s,
                        ext.getOutputResourceKey(s),
                        ext.getOutputMbPerBatch(s),
                        ext.getUnitOutputMb(s),
                        ext.getPendingOutputMb(s),
                        ext.getInputResourceKey(s, 0),
                        ext.getInputAmountPerBatch(s, 0),
                        ext.getInputResourceKey(s, 1),
                        ext.getInputAmountPerBatch(s, 1),
                        ext.getInputResourceKey(s, 2),
                        ext.getInputAmountPerBatch(s, 2),
                        ext.getSlotFePerTick(s)
                ));
            }
            extractorRecords.add(new BeyondStorageSavedData.PersistedExtractorRecord(
                    ext.getNodeId(), e.getKey(), slotRecords
            ));
        }

        List<BeyondStorageSavedData.PersistedAccessPointRecord> apRecords = new ArrayList<>();
        for (AccessPointRegistry.AccessPointEntry ap : this.topology.getAccessPointRegistry().getAll()) {
            apRecords.add(new BeyondStorageSavedData.PersistedAccessPointRecord(
                    ap.pos(), ap.rangeChunks(), ap.fePerTick()
            ));
        }

        List<NodePos> terminalList = new ArrayList<>(this.topology.getTerminals());
        BeyondStorageSavedData.ResearchAndRouterSavedRecord researchAndRouting =
                this.topology.exportResearchAndRoutingMetadata(this.interner);

        List<de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint> blueprintList;
        synchronized (this.serverBlueprintsById) {
            blueprintList = new ArrayList<>(this.serverBlueprintsById.values());
        }

        this.savedData.replaceSnapshot(
                this.topology.getNextNetworkId(),
                this.topology.getNextRackId(),
                this.topology.getNextPartitionId(),
                this.topology.getNextModuleId(),
                this.topology.getNextGateId(),
                this.topology.getNextExtractorId(),
                keys,
                partitions,
                netRecords,
                gateRecords,
                extractorRecords,
                apRecords,
                terminalList,
                researchAndRouting,
                blueprintList,
                this.controlPlaneManager.exportSavedRecord()
        );
    }

    public List<de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint> listServerBlueprints() {
        synchronized (this.serverBlueprintsById) {
            return List.copyOf(this.serverBlueprintsById.values());
        }
    }

    public de.mts.beyondstorage.neoforge.hardware.blueprint.@Nullable ServerBlueprint getServerBlueprint(java.util.UUID blueprintId) {
        if (blueprintId == null) {
            return null;
        }
        synchronized (this.serverBlueprintsById) {
            return this.serverBlueprintsById.get(blueprintId);
        }
    }

    public boolean saveServerBlueprint(de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint blueprint) {
        if (blueprint == null) {
            return false;
        }
        synchronized (this.serverBlueprintsById) {
            if (!this.serverBlueprintsById.containsKey(blueprint.blueprintId())
                    && this.serverBlueprintsById.size() >= de.mts.beyondstorage.neoforge.hardware.blueprint.ServerBlueprint.MAX_BLUEPRINTS) {
                return false;
            }
            this.serverBlueprintsById.put(blueprint.blueprintId(), blueprint);
        }
        this.savedData.setDirty();
        return true;
    }

    public boolean deleteServerBlueprint(java.util.UUID blueprintId) {
        if (blueprintId == null) {
            return false;
        }
        boolean removed;
        synchronized (this.serverBlueprintsById) {
            removed = this.serverBlueprintsById.remove(blueprintId) != null;
        }
        if (removed) {
            this.savedData.setDirty();
        }
        return removed;
    }

    public record BenchNetworkQueryResult(
            long networkId,
            boolean online,
            boolean powered,
            boolean hasPortDeficit,
            long remainingBwSubUnits,
            Map<Identifier, Long> visibleCounts,
            Set<Identifier> craftableIds
    ) {
        public static final BenchNetworkQueryResult OFFLINE =
                new BenchNetworkQueryResult(0L, false, false, false, 0L, Map.of(), Set.of());
    }

    /**
     * Queries the network status, visible blank item counts (including directional {@code VISIBLE}
     * subnets), remaining bandwidth sub-units, and craftable item set for {@code benchPos}.
     */
    public BenchNetworkQueryResult queryBenchNetwork(NodePos benchPos, Set<Identifier> itemIds) {
        BenchNetworkQueryResult res = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(benchPos);
            if (net == null) {
                return BenchNetworkQueryResult.OFFLINE;
            }
            NetworkState state = net.getState();
            boolean powered = state.getPowerGrid().isPowered();
            boolean portDeficit = state.hasPortDeficit();
            boolean online = powered && !portDeficit;
            long remainingBw = state.getBandwidthPool().getRemainingSubUnits();
            if (itemIds == null || itemIds.isEmpty()) {
                return new BenchNetworkQueryResult(
                        net.getNetworkId(), online, powered, portDeficit, remainingBw, Map.of(), Set.of()
                );
            }
            Map<Identifier, Long> counts = new LinkedHashMap<>(itemIds.size());
            Set<Identifier> craftable = new LinkedHashSet<>();
            StoragePool pool = state.getStoragePool();
            RecipeTable recipeTable = state.getRecipeTable();
            SubnetAccessService subnetService = topo.getAllRouterLinks().isEmpty()
                    ? null
                    : buildSubnetAccessServiceLocked(topo);
            for (Identifier id : itemIds) {
                long key = this.interner.getKey(ResourceKind.ITEM, id.toString());
                if (key == ResourceKey.EMPTY) {
                    counts.put(id, 0L);
                    continue;
                }
                if (recipeTable.getRecipeCountForOutput(key) > 0) {
                    craftable.add(id);
                }
                if (online) {
                    long amount = (subnetService != null)
                            ? subnetService.getVisibleAmount(
                                    net.getNetworkId(),
                                    key,
                                    de.mts.beyondstorage.core.network.RouterCycleGuard.DEFAULT_MAX_HOPS
                            )
                            : pool.getAmount(key);
                    counts.put(id, Math.max(0L, amount));
                } else {
                    counts.put(id, 0L);
                }
            }
            return new BenchNetworkQueryResult(
                    net.getNetworkId(), online, powered, portDeficit, remainingBw, counts, craftable
            );
        });
        return (res == null) ? BenchNetworkQueryResult.OFFLINE : res;
    }

    /**
     * Collects all visible plain blank server-hardware items from the network connected to
     * {@code benchPos} for the Server Bench left component drawer.
     */
    public List<de.mts.beyondstorage.neoforge.network.ServerBenchTelemetryPayload.NetworkComponentEntry> queryBenchHardwareStock(
            NodePos benchPos,
            java.util.function.Predicate<Identifier> hardwarePredicate
    ) {
        if (hardwarePredicate == null) {
            return List.of();
        }
        List<de.mts.beyondstorage.neoforge.network.ServerBenchTelemetryPayload.NetworkComponentEntry> res =
                withExclusiveBarrier(topo -> {
                    ManagedNetwork net = topo.getNetworkAt(benchPos);
                    if (net == null) {
                        return List.of();
                    }
                    NetworkState state = net.getState();
                    if (!state.getPowerGrid().isPowered() || state.hasPortDeficit()) {
                        return List.of();
                    }
                    Map<Identifier, Long> aggregated = new LinkedHashMap<>();
                    StoragePool pool = state.getStoragePool();
                    pool.forEachEntry(ResourceKind.ITEM, (key, amount) -> {
                        if (amount <= 0L) {
                            return;
                        }
                        String canonical = this.interner.getCanonicalId(key);
                        if (canonical == null || canonical.isEmpty() || canonical.indexOf('|') >= 0) {
                            return;
                        }
                        Identifier itemId = Identifier.tryParse(canonical);
                        if (itemId == null || !hardwarePredicate.test(itemId)) {
                            return;
                        }
                        aggregated.merge(itemId, amount, Long::sum);
                    });
                    if (aggregated.isEmpty()) {
                        return List.of();
                    }
                    List<de.mts.beyondstorage.neoforge.network.ServerBenchTelemetryPayload.NetworkComponentEntry> out =
                            new ArrayList<>(aggregated.size());
                    for (Map.Entry<Identifier, Long> e : aggregated.entrySet()) {
                        out.add(new de.mts.beyondstorage.neoforge.network.ServerBenchTelemetryPayload.NetworkComponentEntry(
                                e.getKey(), e.getValue()
                        ));
                    }
                    out.sort(Comparator.comparing(e -> e.itemId().toString()));
                    int cap = de.mts.beyondstorage.neoforge.network.ServerBenchTelemetryPayload.MAX_DRAWER_ENTRIES;
                    return (out.size() > cap) ? out.subList(0, cap) : out;
                });
        return (res == null) ? List.of() : res;
    }

    /**
     * Checks how many plain items of {@code itemId} can currently be inserted into {@code networkId}'s
     * storage pool (simulated against both {@code StoragePool} free space and {@code BandwidthPool}).
     */
    public int simulateInsertPlainItemForBench(long networkId, Identifier itemId, int amount) {
        if (networkId <= 0L || itemId == null || amount <= 0) {
            return 0;
        }
        long key = this.interner.getKey(ResourceKind.ITEM, itemId.toString());
        if (key == ResourceKey.EMPTY) {
            Item item = BuiltInRegistries.ITEM.getValue(itemId);
            if (item == Items.AIR) {
                return 0;
            }
            key = this.variantRegistry.internPlainItem(itemId);
        }
        final long finalKey = key;
        Integer fit = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetwork(networkId);
            if (net == null) {
                return 0;
            }
            NetworkState state = net.getState();
            if (!state.getPowerGrid().isPowered() || state.hasPortDeficit()) {
                return 0;
            }
            long maxByBw = state.getBandwidthPool().getRemainingSubUnits() / (long) CoreConstants.ITEM_BANDWIDTH_UNITS;
            long want = Math.min(amount, maxByBw);
            if (want <= 0L) {
                return 0;
            }
            return (int) Math.min(Integer.MAX_VALUE, state.getStoragePool().insertThrottled(finalKey, want, true));
        });
        return (fit == null) ? 0 : fit;
    }

    /**
     * Inserts plain blank items into {@code networkId} respecting {@code BandwidthPool} ({@code 250} sub-units/item).
     */
    public int insertPlainItemForBench(long networkId, Identifier itemId, int amount) {
        if (networkId <= 0L || itemId == null || amount <= 0) {
            return 0;
        }
        long key = this.variantRegistry.internPlainItem(itemId);
        if (key == ResourceKey.EMPTY) {
            return 0;
        }
        Integer inserted = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetwork(networkId);
            if (net == null) {
                return 0;
            }
            NetworkState state = net.getState();
            if (!state.getPowerGrid().isPowered() || state.hasPortDeficit()) {
                return 0;
            }
            BandwidthPool bw = state.getBandwidthPool();
            long maxByBw = bw.getRemainingSubUnits() / (long) CoreConstants.ITEM_BANDWIDTH_UNITS;
            long want = Math.min(amount, maxByBw);
            if (want <= 0L) {
                return 0;
            }
            long fit = state.getStoragePool().insertThrottled(key, want, true);
            if (fit <= 0L) {
                return 0;
            }
            if (!bw.tryConsumeExact(fit * (long) CoreConstants.ITEM_BANDWIDTH_UNITS, BandwidthPool.DIR_INGRESS)) {
                return 0;
            }
            long actual = state.getStoragePool().insertThrottled(key, fit, false);
            if (actual > 0L) {
                this.savedData.setDirty();
            }
            return (int) Math.min(Integer.MAX_VALUE, actual);
        });
        return (inserted == null) ? 0 : inserted;
    }

    /**
     * Extracts plain blank items from {@code networkId} (or directional {@code TRANSFER} subnets),
     * enforcing {@code BandwidthPool} ({@code 250} sub-units/item).
     */
    public int extractPlainItemForBench(long networkId, Identifier itemId, int requestedAmount) {
        if (networkId <= 0L || itemId == null || requestedAmount <= 0) {
            return 0;
        }
        long key = this.interner.getKey(ResourceKind.ITEM, itemId.toString());
        if (key == ResourceKey.EMPTY) {
            return 0;
        }
        ItemStack extracted = terminalExtractItem(networkId, key, requestedAmount);
        if (!extracted.isEmpty()) {
            this.savedData.setDirty();
            return extracted.getCount();
        }
        return 0;
    }

    public int countAvailablePlainItemForBench(long networkId, Identifier itemId) {
        if (networkId <= 0L || itemId == null) {
            return 0;
        }
        long key = this.interner.getKey(ResourceKind.ITEM, itemId.toString());
        if (key == ResourceKey.EMPTY) {
            return 0;
        }
        Integer avail = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetwork(networkId);
            if (net == null) {
                return 0;
            }
            NetworkState state = net.getState();
            if (!state.getPowerGrid().isPowered() || state.hasPortDeficit()) {
                return 0;
            }
            long maxByBw = state.getBandwidthPool().getRemainingSubUnits() / (long) CoreConstants.ITEM_BANDWIDTH_UNITS;
            if (maxByBw <= 0L) {
                return 0;
            }
            long total = topo.getAllRouterLinks().isEmpty()
                    ? state.getStoragePool().getAmount(key)
                    : buildSubnetAccessServiceLocked(topo).getVisibleAmount(
                            networkId, key, de.mts.beyondstorage.core.network.RouterCycleGuard.DEFAULT_MAX_HOPS
                    );
            return (int) Math.min(Integer.MAX_VALUE, Math.min(total, maxByBw));
        });
        return (avail == null) ? 0 : avail;
    }

    @Nullable
    public NetworkTelemetrySnapshot snapshotNetworkAt(NodePos pos) {
        return withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(pos);
            return (net == null) ? null : buildTelemetrySnapshot(topo, net);
        });
    }

    @Nullable
    public NetworkTelemetrySnapshot snapshotNetworkById(long networkId) {
        return withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetwork(networkId);
            return (net == null) ? null : buildTelemetrySnapshot(topo, net);
        });
    }

    public List<NetworkTelemetrySnapshot> snapshotAllNetworks() {
        List<NetworkTelemetrySnapshot> result = withExclusiveBarrier(topo -> {
            List<ManagedNetwork> sorted = new ArrayList<>(topo.getAllNetworks());
            sorted.sort(Comparator.comparingLong(ManagedNetwork::getNetworkId));
            List<NetworkTelemetrySnapshot> out = new ArrayList<>(sorted.size());
            for (ManagedNetwork net : sorted) {
                out.add(buildTelemetrySnapshot(topo, net));
            }
            return out;
        });
        return (result == null) ? List.of() : result;
    }

    private static NetworkTelemetrySnapshot buildTelemetrySnapshot(NetworkTopologyService topo, ManagedNetwork managed) {
        NetworkState state = managed.getState();
        state.forceRefreshTopology();
        StoragePool pool = state.getStoragePool();
        boolean powered = state.getPowerGrid().isPowered();

        List<RackTelemetrySnapshot> rackSnapshots = new ArrayList<>(state.getRackCount());
        for (int i = 0; i < state.getRackCount(); i++) {
            RackState rack = state.getRackAt(i);
            NodePos pos = topo.getRackPos(rack.getRackId());
            int idleHeat = rack.getIdleHeatHu(pool);
            int maxHeat = rack.getMaxHeatHu(pool);
            int currentHeat = rack.getCurrentHeatHu(pool, rack.getExtraComputeHeatHu());
            int coolingCap = rack.getTotalCoolingCapacityHu(powered);
            double efficiency = rack.getThermalEfficiency(powered, currentHeat);
            int occupiedMask = rack.getOccupiedMask();
            rackSnapshots.add(new RackTelemetrySnapshot(
                    rack.getRackId(),
                    pos,
                    rack.getRackId() == state.getAnchorRackId(),
                    occupiedMask,
                    Integer.bitCount(occupiedMask),
                    rack.getModuleCount(),
                    idleHeat,
                    currentHeat,
                    maxHeat,
                    coolingCap,
                    efficiency,
                    rack.getActiveCoolingMode(),
                    rack.hasCoolingTower()
            ));
        }

        return new NetworkTelemetrySnapshot(
                state.getNetworkId(),
                state.getAnchorRackId(),
                state.getRackCount(),
                managed.getMemberNodes().size(),
                state.getTotalPortsUsed(),
                state.getTotalPortsProvided(),
                state.getTotalBwPerTick(),
                state.getTotalFeDemand(),
                state.getPowerGrid().getStoredFe(),
                state.getTotalUpsCapacityFe(),
                powered,
                pool.getTotalUsed(ResourceKind.ITEM),
                pool.getTotalCapacity(ResourceKind.ITEM),
                pool.getTotalUsed(ResourceKind.FLUID),
                pool.getTotalCapacity(ResourceKind.FLUID),
                rackSnapshots
        );
    }

    public RackTelemetryPayload buildRackTelemetryPayload(
            NodePos gPos,
            long localRackId,
            BlockPos blockPos,
            ServerRackBlockEntity.LocalModuleAccessor localModules,
            HardwareLookup lookup,
            ScalingSnapshot scaling
    ) {
        RackTelemetryPayload payload = withExclusiveBarrier(topo -> {
            ManagedNetwork managed = topo.getNetworkAt(gPos);
            Long rId = topo.getRackIdAt(gPos);
            if (managed == null || rId == null) {
                return buildOfflineRackPayload(blockPos, localRackId, localModules);
            }
            NetworkState state = managed.getState();
            state.forceRefreshTopology();
            RackState rack = state.getRack(rId);
            if (rack == null) {
                return buildOfflineRackPayload(blockPos, rId, localModules);
            }

            StoragePool pool = state.getStoragePool();
            PowerGridState power = state.getPowerGrid();
            boolean powered = power.isPowered();

            int occupiedMask = rack.getOccupiedMask();
            NetworkTopologyService.PortBreakdown portBreakdown = topo.computePortBreakdown(managed);
            int totalPortsUsed = portBreakdown.portsUsed();
            int totalPortsProvided = portBreakdown.portsProvided();
            boolean hasPortDeficit = totalPortsUsed > totalPortsProvided;

            int rackLinkPorts = portBreakdown.rackLinkPorts();
            int serverPorts = portBreakdown.serverPorts();
            int externalNodePorts = portBreakdown.gateCount()
                    + portBreakdown.terminalCount()
                    + portBreakdown.accessPointCount()
                    + portBreakdown.extractorCount()
                    + portBreakdown.researchBayCount()
                    + portBreakdown.serverBenchCount();

            int idleHeat = rack.getIdleHeatHu(pool);
            int maxHeat = rack.getMaxHeatHu(pool);
            int currentHeat = rack.getCurrentHeatHu(pool, rack.getExtraComputeHeatHu());
            int totalCooling = rack.getTotalCoolingCapacityHu(powered);
            int externalCooling = (powered && rack.hasCoolingTower())
                    ? Math.max(0, rack.getActiveExternalCoolingHu())
                    : 0;
            int internalCooling = Math.max(0, totalCooling - externalCooling);
            double efficiency = rack.getThermalEfficiency(powered, currentHeat);
            int efficiencyPercent = (int) Math.clamp(Math.round(efficiency * 100.0), 10L, 100L);
            boolean throttled = currentHeat > totalCooling && currentHeat > 0;

            long totalUpsCap = state.getTotalUpsCapacityFe();
            long totalUpsStored = power.getStoredFe();
            long feDemand = state.getTotalFeDemand();

            List<RackModuleUiEntry> modules = new ArrayList<>(rack.getModuleCount());
            for (int baseU = 0; baseU < CoreConstants.RACK_UNITS; baseU++) {
                RackModuleSpec spec = rack.getModuleAtBaseU(baseU);
                if (spec == null) {
                    continue;
                }
                ItemStack stack = localModules.getStackAtBaseU(baseU);
                modules.add(buildModuleUiEntry(
                        baseU, spec, stack, pool, powered, throttled, hasPortDeficit,
                        power.isDischargingUps(), totalUpsStored, totalUpsCap, lookup, scaling
                ));
            }

            return new RackTelemetryPayload(
                    blockPos,
                    state.getNetworkId(),
                    rId,
                    rId == state.getAnchorRackId(),
                    occupiedMask,
                    powered,
                    hasPortDeficit,
                    idleHeat,
                    currentHeat,
                    maxHeat,
                    internalCooling,
                    externalCooling,
                    rack.hasCoolingTower(),
                    rack.getActiveCoolingMode(),
                    efficiencyPercent,
                    modules,
                    state.getRackCount(),
                    totalPortsUsed,
                    totalPortsProvided,
                    rackLinkPorts,
                    serverPorts,
                    externalNodePorts,
                    state.getTotalBwPerTick(),
                    state.getBandwidthPool().getEffectiveDisplayedSubUnits(),
                    feDemand,
                    power.getLastNetDeltaFe(),
                    totalUpsStored,
                    totalUpsCap,
                    power.isDischargingUps(),
                    power.getAutonomyTicks(feDemand),
                    pool.getTotalUsed(ResourceKind.ITEM),
                    pool.getTotalCapacity(ResourceKind.ITEM),
                    pool.getTotalUsed(ResourceKind.FLUID),
                    pool.getTotalCapacity(ResourceKind.FLUID),
                    rack.hasCoolingTower() && rack.getExternalAirCoolingHu() > CoreConstants.COOLING_TOWER_AIR_HU,
                    0,
                    -1,
                    power.isCreativePowered()
            );
        });
        return (payload != null) ? payload : buildOfflineRackPayload(blockPos, localRackId, localModules);
    }

    public long resolveNetworkIdAt(NodePos pos) {
        Long id = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetworkAt(pos);
            return (net == null) ? 0L : net.getNetworkId();
        });
        return (id == null) ? 0L : id;
    }

    public long internItemResource(
            net.neoforged.neoforge.transfer.item.ItemResource resource,
            net.minecraft.core.HolderLookup.Provider registries
    ) {
        return this.variantRegistry.internItemResource(resource, registries);
    }

    /**
     * Executes one non-blocking direct-cable benchmark step while holding {@code simulationLock}.
     *
     * @return {@code -1L} when the lock is contended, {@code 0L} when standalone, or the attached
     *         {@code networkId > 0L}.
     */
    public long tryRunBenchmarkStep(
            NodePos pos,
            byte mode,
            long filterKey,
            int maxItemsPerTick,
            de.mts.beyondstorage.neoforge.benchmark.CreativeBenchmarkEngine engine
    ) {
        if (!this.simulationLock.tryLock()) {
            return -1L;
        }
        try {
            ManagedNetwork net = this.topology.getNetworkAt(pos);
            if (net == null) {
                engine.executeDirectPoolPush(null, filterKey, maxItemsPerTick);
                return 0L;
            }
            NetworkState state = net.getState();
            long transferred = (mode == de.mts.beyondstorage.neoforge.benchmark.BenchmarkMode.DRAIN_SINK)
                    ? engine.executeDirectDrainPull(state, filterKey, maxItemsPerTick)
                    : engine.executeDirectPoolPush(state, filterKey, maxItemsPerTick);
            if (transferred > 0L) {
                this.savedData.setDirty();
            }
            return net.getNetworkId();
        } finally {
            this.simulationLock.unlock();
        }
    }

    /**
     * Non-blocking lookup of the network ID attached to {@code pos}.
     *
     * @return {@code -1L} when contended, {@code 0L} when standalone, or {@code networkId > 0L}.
     */
    public long tryLookupBenchmarkNetworkId(NodePos pos) {
        if (!this.simulationLock.tryLock()) {
            return -1L;
        }
        try {
            ManagedNetwork net = this.topology.getNetworkAt(pos);
            return (net == null) ? 0L : net.getNetworkId();
        } finally {
            this.simulationLock.unlock();
        }
    }

    public long insertItemIntoNetwork(long networkId, ItemStack stack, net.minecraft.core.HolderLookup.Provider registries) {
        if (networkId <= 0L || stack.isEmpty()) {
            return 0L;
        }
        long key = this.variantRegistry.internItemStack(stack, registries);
        if (key == ResourceKey.EMPTY) {
            return 0L;
        }
        Long inserted = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetwork(networkId);
            if (net == null) {
                return 0L;
            }
            NetworkState state = net.getState();
            if (!state.getPowerGrid().isPowered() || state.hasPortDeficit()) {
                return 0L;
            }
            net.getHsmController().bindKeyToActiveTagPolicies(
                    key, this.interner.getCanonicalId(key), state.getStoragePool().getHsmEngine(), ITEM_TAG_RESOLVER);
            long remaining = stack.getCount();
            long totalInserted = state.getStoragePool().insert(key, remaining, false);
            remaining -= totalInserted;
            if (remaining > 0L && this.useExplicitControlPlane) {
                List<ReachableNetworkInfo> reachable = collectControlPlaneReachableNetworksLocked(
                        topo, net, de.mts.beyondstorage.core.routing.RoutePermissions.ITEM_PUSH
                );
                if (reachable.size() > 1) {
                    List<ReachableNetworkInfo> secondaries = new ArrayList<>(reachable.subList(1, reachable.size()));
                    secondaries.sort(Comparator.comparingInt(info -> highestTierRank(info.network())));
                    for (ReachableNetworkInfo info : secondaries) {
                        if (remaining <= 0L) {
                            break;
                        }
                        ManagedNetwork target = info.network();
                        NetworkState targetState = target.getState();
                        if (!targetState.getPowerGrid().isPowered() || targetState.hasPortDeficit()) {
                            continue;
                        }
                        target.getHsmController().bindKeyToActiveTagPolicies(
                                key, this.interner.getCanonicalId(key), targetState.getStoragePool().getHsmEngine(), ITEM_TAG_RESOLVER);
                        long moved = targetState.getStoragePool().insert(key, remaining, false);
                        totalInserted += moved;
                        remaining -= moved;
                    }
                }
            }
            return totalInserted;
        });
        return (inserted == null) ? 0L : inserted;
    }

    /**
     * Bandwidth-enforced item insert for Terminal UI interactions.
     */
    public long terminalInsertItem(long networkId, ItemStack stack, net.minecraft.core.HolderLookup.Provider registries) {
        if (networkId <= 0L || stack.isEmpty()) {
            return 0L;
        }
        long key = this.variantRegistry.internItemStack(stack, registries);
        if (key == ResourceKey.EMPTY) {
            return 0L;
        }
        Long inserted = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetwork(networkId);
            if (net == null) {
                return 0L;
            }
            NetworkState state = net.getState();
            if (!state.getPowerGrid().isPowered() || state.hasPortDeficit()) {
                return 0L;
            }
            net.getHsmController().bindKeyToActiveTagPolicies(
                    key, this.interner.getCanonicalId(key), state.getStoragePool().getHsmEngine(), ITEM_TAG_RESOLVER);
            BandwidthPool bw = state.getBandwidthPool();
            long bwAllowed = bw.getRemainingSubUnits() / (long) CoreConstants.ITEM_BANDWIDTH_UNITS;
            long maxAttempt = Math.min(stack.getCount(), bwAllowed);
            if (maxAttempt <= 0L) {
                return 0L;
            }
            long fit = state.getStoragePool().insertThrottled(key, maxAttempt, true);
            if (fit <= 0L) {
                return 0L;
            }
            long cost = fit * (long) CoreConstants.ITEM_BANDWIDTH_UNITS;
            if (!bw.tryConsumeExact(cost, BandwidthPool.DIR_INGRESS)) {
                return 0L;
            }
            return state.getStoragePool().insertThrottled(key, fit, false);
        });
        return (inserted == null) ? 0L : inserted;
    }

    /**
     * Bandwidth-enforced fluid insert (in mB) for Terminal UI bucket interactions.
     */
    public long terminalInsertFluid(
            long networkId,
            net.neoforged.neoforge.fluids.FluidStack fluidStack,
            net.minecraft.core.HolderLookup.Provider registries
    ) {
        if (networkId <= 0L || fluidStack.isEmpty()) {
            return 0L;
        }
        long key = this.variantRegistry.internFluidStack(fluidStack, registries);
        if (key == ResourceKey.EMPTY) {
            return 0L;
        }
        Long inserted = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetwork(networkId);
            if (net == null) {
                return 0L;
            }
            NetworkState state = net.getState();
            if (!state.getPowerGrid().isPowered() || state.hasPortDeficit()) {
                return 0L;
            }
            BandwidthPool bw = state.getBandwidthPool();
            long maxAttempt = Math.min(fluidStack.getAmount(), bw.getRemainingSubUnits());
            if (maxAttempt < fluidStack.getAmount()) {
                return 0L;
            }
            long fit = state.getStoragePool().insertThrottled(key, fluidStack.getAmount(), true);
            if (fit < fluidStack.getAmount()) {
                return 0L;
            }
            if (!bw.tryConsumeExact(fit, BandwidthPool.DIR_INGRESS)) {
                return 0L;
            }
            return state.getStoragePool().insertThrottled(key, fit, false);
        });
        return (inserted == null) ? 0L : inserted;
    }

    public ItemStack extractItemFromNetwork(long networkId, long resourceKey, int requestedAmount) {
        if (networkId <= 0L || requestedAmount <= 0 || resourceKey == ResourceKey.EMPTY
                || ResourceKey.kindOf(resourceKey) != ResourceKind.ITEM) {
            return ItemStack.EMPTY;
        }
        Long extracted = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetwork(networkId);
            if (net == null) {
                return 0L;
            }
            NetworkState state = net.getState();
            if (!state.getPowerGrid().isPowered() || state.hasPortDeficit()) {
                return 0L;
            }
            long remaining = requestedAmount;
            long totalExtracted = state.getStoragePool().extract(resourceKey, remaining, false);
            remaining -= totalExtracted;
            if (remaining > 0L && this.useExplicitControlPlane) {
                List<ReachableNetworkInfo> reachable = collectControlPlaneReachableNetworksLocked(
                        topo, net, de.mts.beyondstorage.core.routing.RoutePermissions.ITEM_PULL
                );
                if (reachable.size() > 1) {
                    List<ReachableNetworkInfo> secondaries = new ArrayList<>(reachable.subList(1, reachable.size()));
                    secondaries.sort(Comparator.comparingInt(info -> highestTierRank(info.network())));
                    for (ReachableNetworkInfo info : secondaries) {
                        if (remaining <= 0L) {
                            break;
                        }
                        ManagedNetwork target = info.network();
                        NetworkState targetState = target.getState();
                        if (!targetState.getPowerGrid().isPowered() || targetState.hasPortDeficit()) {
                            continue;
                        }
                        long taken = targetState.getStoragePool().extract(resourceKey, remaining, false);
                        totalExtracted += taken;
                        remaining -= taken;
                    }
                }
            }
            return totalExtracted;
        });
        if (extracted == null || extracted <= 0L) {
            return ItemStack.EMPTY;
        }
        return this.variantRegistry.createItemStack(resourceKey, (int) Math.min(Integer.MAX_VALUE, extracted));
    }

    /**
     * Bandwidth-enforced and cross-subnet-aware item extraction for Terminal UI interactions.
     */
    public ItemStack terminalExtractItem(long networkId, long resourceKey, int requestedAmount) {
        if (networkId <= 0L || requestedAmount <= 0 || resourceKey == ResourceKey.EMPTY
                || ResourceKey.kindOf(resourceKey) != ResourceKind.ITEM) {
            return ItemStack.EMPTY;
        }
        Long extracted = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetwork(networkId);
            if (net == null) {
                return 0L;
            }
            NetworkState state = net.getState();
            if (!state.getPowerGrid().isPowered() || state.hasPortDeficit()) {
                return 0L;
            }
            BandwidthPool bw = state.getBandwidthPool();
            StoragePool pool = state.getStoragePool();
            long bwAllowed = bw.getRemainingSubUnits() / (long) CoreConstants.ITEM_BANDWIDTH_UNITS;
            long want = Math.min(requestedAmount, bwAllowed);
            if (want <= 0L) {
                return 0L;
            }
            long localTaken = pool.extractThrottled(resourceKey, want, true);
            long totalTaken = 0L;
            if (localTaken > 0L) {
                long cost = localTaken * (long) CoreConstants.ITEM_BANDWIDTH_UNITS;
                if (bw.tryConsumeExact(cost, BandwidthPool.DIR_EGRESS)) {
                    totalTaken = pool.extractThrottled(resourceKey, localTaken, false);
                }
            }
            long shortfall = want - totalTaken;
            if (shortfall > 0L && !topo.getAllRouterLinks().isEmpty()) {
                SubnetAccessService subnetService = buildSubnetAccessServiceLocked(topo);
                for (ManagedNetwork candidate : topo.getAllNetworks()) {
                    if (shortfall <= 0L || candidate.getNetworkId() == networkId) {
                        continue;
                    }
                    long moved = subnetService.transferAcrossSubnets(
                            candidate.getNetworkId(),
                            networkId,
                            resourceKey,
                            shortfall,
                            de.mts.beyondstorage.core.network.RouterCycleGuard.DEFAULT_MAX_HOPS
                    );
                    if (moved > 0L) {
                        long pulled = pool.extract(resourceKey, moved, false);
                        totalTaken += pulled;
                        shortfall -= pulled;
                    }
                }
            }
            return totalTaken;
        });
        if (extracted == null || extracted <= 0L) {
            return ItemStack.EMPTY;
        }
        return this.variantRegistry.createItemStack(resourceKey, (int) Math.min(Integer.MAX_VALUE, extracted));
    }

    /**
     * Bandwidth-enforced extraction of 1000 mB fluid into a filled bucket ItemStack for Terminal UI.
     */
    public ItemStack terminalExtractFluidBucket(long networkId, long resourceKey) {
        if (networkId <= 0L || resourceKey == ResourceKey.EMPTY
                || ResourceKey.kindOf(resourceKey) != ResourceKind.FLUID) {
            return ItemStack.EMPTY;
        }
        FluidResource fr = this.variantRegistry.getFluidResource(resourceKey);
        if (fr == null || fr.isEmpty()) {
            return ItemStack.EMPTY;
        }
        Item bucketItem = fr.getFluid().getBucket();
        if (bucketItem == Items.AIR) {
            return ItemStack.EMPTY;
        }
        Boolean ok = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetwork(networkId);
            if (net == null) {
                return Boolean.FALSE;
            }
            NetworkState state = net.getState();
            if (!state.getPowerGrid().isPowered() || state.hasPortDeficit()) {
                return Boolean.FALSE;
            }
            StoragePool pool = state.getStoragePool();
            BandwidthPool bw = state.getBandwidthPool();
            long avail = pool.getAmount(resourceKey);
            if (avail < 1_000L && !topo.getAllRouterLinks().isEmpty()) {
                SubnetAccessService subnetService = buildSubnetAccessServiceLocked(topo);
                long shortfall = 1_000L - avail;
                for (ManagedNetwork candidate : topo.getAllNetworks()) {
                    if (shortfall <= 0L || candidate.getNetworkId() == networkId) {
                        continue;
                    }
                    long moved = subnetService.transferAcrossSubnets(
                            candidate.getNetworkId(),
                            networkId,
                            resourceKey,
                            shortfall,
                            de.mts.beyondstorage.core.network.RouterCycleGuard.DEFAULT_MAX_HOPS
                    );
                    shortfall -= moved;
                }
            }
            if (pool.extractThrottled(resourceKey, 1_000L, true) < 1_000L) {
                return Boolean.FALSE;
            }
            if (!bw.tryConsumeExact(1_000L, BandwidthPool.DIR_EGRESS)) {
                return Boolean.FALSE;
            }
            return pool.extractThrottled(resourceKey, 1_000L, false) == 1_000L;
        });
        return Boolean.TRUE.equals(ok) ? new ItemStack(bucketItem) : ItemStack.EMPTY;
    }

    public PlanRequestSnapshot terminalRequestCraftPlanAsync(long networkId, long targetKey, long amount) {
        if (!this.acceptingNewRequests.get() || networkId <= 0L || amount <= 0L || !ResourceKey.isValid(targetKey)) {
            return PlanRequestSnapshot.failed(
                    0L, networkId, targetKey, amount,
                    CompileStatus.INVALID_AMOUNT, 0L, this.serverTickCounter, "Invalid craft request"
            );
        }
        if (this.allRecipesDirty || isNetworkRecipesDirty(networkId)) {
            triggerRecipeSync(networkId);
        }
        PlanRequestSnapshot req = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetwork(networkId);
            if (net == null) {
                return PlanRequestSnapshot.failed(
                        0L, networkId, targetKey, amount,
                        CompileStatus.UNKNOWN_TARGET, 0L, this.serverTickCounter, "Network not found"
                );
            }
            return this.craftingPlanCoordinator.requestPlan(
                    networkId, targetKey, amount, this.serverTickCounter, net.getState()
            );
        });
        return (req != null) ? req : PlanRequestSnapshot.failed(
                0L, networkId, targetKey, amount,
                CompileStatus.NO_GPU_AVAILABLE, 0L, this.serverTickCounter, "Simulation barrier timed out"
        );
    }

    public long terminalConfirmCraftPlan(long networkId, long requestId, boolean pinInRam) {
        if (!this.acceptingNewRequests.get() || networkId <= 0L || requestId <= 0L) {
            return 0L;
        }
        PlanRequestSnapshot snap = this.craftingPlanCoordinator.getSnapshot(requestId);
        Long jobId = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetwork(networkId);
            if (net == null) {
                return 0L;
            }
            long id = this.craftingPlanCoordinator.confirmAndStartPlan(requestId, pinInRam, net.getState());
            if (id > 0L && snap != null) {
                net.recordRecentJob(id, snap.targetKey(), JobStatus.RUNNING, 0);
            }
            return id;
        });
        return (jobId == null) ? 0L : jobId;
    }

    public boolean terminalPinCraftPlan(long networkId, long requestId) {
        if (!this.acceptingNewRequests.get() || networkId <= 0L || requestId <= 0L) {
            return false;
        }
        Boolean pinned = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetwork(networkId);
            if (net == null) {
                return Boolean.FALSE;
            }
            boolean ok = this.craftingPlanCoordinator.pinPlanOnly(requestId, net.getState());
            if (ok) {
                this.savedData.setDirty();
            }
            return ok;
        });
        return Boolean.TRUE.equals(pinned);
    }

    public void terminalCancelPlanRequest(long requestId) {
        if (requestId > 0L) {
            this.craftingPlanCoordinator.removeRequest(requestId);
        }
    }

    public long terminalStartPinnedPlan(long networkId, long planId) {
        if (!this.acceptingNewRequests.get() || networkId <= 0L || planId <= 0L) {
            return 0L;
        }
        Long jobId = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetwork(networkId);
            if (net == null) {
                return 0L;
            }
            CompiledCraftingPlan pinned = net.getState().getPinnedPlanCache().getPinnedPlan(planId);
            long id = this.craftingPlanCoordinator.startPinnedPlan(planId, net.getState());
            if (id > 0L && pinned != null) {
                net.recordRecentJob(id, pinned.getTargetKey(), JobStatus.RUNNING, 0);
            }
            return id;
        });
        return (jobId == null) ? 0L : jobId;
    }

    public boolean terminalUnpinPlan(long networkId, long planId) {
        if (networkId <= 0L || planId <= 0L) {
            return false;
        }
        Boolean ok = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetwork(networkId);
            if (net == null) {
                return Boolean.FALSE;
            }
            return this.craftingPlanCoordinator.unpinPlan(
                    planId, net.getState().getPinnedPlanCache(), net.getState().getComputePool()
            );
        });
        return Boolean.TRUE.equals(ok);
    }

    public boolean cancelCraftingJob(long networkId, long jobId) {
        Boolean ok = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetwork(networkId);
            if (net == null) {
                return Boolean.FALSE;
            }
            CraftingJobSlot existing = net.getState().getCraftingJobManager().getSlotByJobId(jobId);
            long targetKey = (existing != null && existing.getPlan() != null)
                    ? existing.getPlan().getTargetKey()
                    : ResourceKey.EMPTY;
            boolean cancelled = this.craftingPlanCoordinator.cancelJob(
                    networkId, jobId, net.getState(), this.externalCraftingDispatchManager
            );
            if (cancelled && targetKey != ResourceKey.EMPTY) {
                net.recordRecentJob(jobId, targetKey, JobStatus.CANCELLED, 0);
            }
            return cancelled;
        });
        return Boolean.TRUE.equals(ok);
    }

    public void markAllNetworksRecipesDirty() {
        this.allRecipesDirty = true;
    }

    public void markNetworkRecipesDirty(long networkId) {
        if (networkId <= 0L) {
            return;
        }
        synchronized (this.dirtyRecipeNetworks) {
            this.dirtyRecipeNetworks.add(networkId);
        }
    }

    public NetworkRecipeSyncService.SyncStats getRecipeSyncStats() {
        return this.lastRecipeSyncStats;
    }

    public ExternalCraftingDispatchManager getExternalCraftingDispatchManager() {
        return this.externalCraftingDispatchManager;
    }

    public CraftingPlanCoordinator getCraftingPlanCoordinator() {
        return this.craftingPlanCoordinator;
    }

    public SubnetAccessService createSubnetAccessService() {
        List<RouterLink> linksSnapshot;
        Map<Long, NetworkState> statesSnapshot = new LinkedHashMap<>();
        Boolean lockedOk = withExclusiveBarrier(topo -> {
            for (ManagedNetwork net : topo.getAllNetworks()) {
                statesSnapshot.put(net.getNetworkId(), net.getState());
            }
            return Boolean.TRUE;
        });
        if (!Boolean.TRUE.equals(lockedOk)) {
            return new SubnetAccessService(Map.of(), List.of());
        }
        linksSnapshot = new ArrayList<>(this.topology.getAllRouterLinks());
        return new SubnetAccessService(statesSnapshot, linksSnapshot, this.topology.getRouterCycleGuard());
    }

    public NetworkRecipeSyncService.SyncStats triggerRecipeSync(long networkId) {
        if (!this.server.isSameThread()) {
            return this.lastRecipeSyncStats;
        }
        ServerLevel overworld = this.server.overworld();
        if (overworld == null) {
            return this.lastRecipeSyncStats;
        }
        return syncNetworkRecipesLocked(overworld, networkId);
    }

    private void syncDirtyRecipesOnMainThread() {
        if (!this.server.isSameThread()) {
            return;
        }
        ServerLevel overworld = this.server.overworld();
        if (overworld == null) {
            return;
        }
        boolean syncAll = this.allRecipesDirty;
        this.allRecipesDirty = false;
        List<Long> targetIds;
        synchronized (this.dirtyRecipeNetworks) {
            if (syncAll) {
                this.dirtyRecipeNetworks.clear();
                ManagedNetwork[] snap = this.tickSnapshotNetworks;
                targetIds = new ArrayList<>(snap.length);
                for (ManagedNetwork net : snap) {
                    targetIds.add(net.getNetworkId());
                }
            } else if (!this.dirtyRecipeNetworks.isEmpty()) {
                targetIds = new ArrayList<>(this.dirtyRecipeNetworks);
                this.dirtyRecipeNetworks.clear();
            } else {
                return;
            }
        }
        for (long netId : targetIds) {
            syncNetworkRecipesLocked(overworld, netId);
        }
    }

    private NetworkRecipeSyncService.SyncStats syncNetworkRecipesLocked(ServerLevel overworld, long networkId) {
        List<ResearchProfileDefinition> profiles = ResearchStationBridge.loadProfiles(overworld);
        ScalingSnapshot scaling = ScalingSnapshot.fromServerConfig();
        NetworkRecipeSyncService.SyncStats stats = withExclusiveBarrier(topo -> {
            ManagedNetwork managed = topo.getNetwork(networkId);
            if (managed == null) {
                return null;
            }
            List<LoadedGateEndpoint> netGates = new ArrayList<>();
            for (LoadedGateEndpoint endpoint : this.loadedGates.values()) {
                if (!endpoint.isEndpointValid()) {
                    continue;
                }
                ServerLevel gLevel = endpoint.getServerLevel();
                if (gLevel == null) {
                    continue;
                }
                ManagedNetwork gNet = topo.getNetworkAt(NodePos.of(gLevel.dimension(), endpoint.getHostPos()));
                if (gNet != null && gNet.getNetworkId() == networkId) {
                    netGates.add(endpoint);
                }
            }
            NetworkState state = managed.getState();
            NetworkRecipeSyncService.SyncStats res = this.recipeSyncService.syncNetwork(
                    overworld,
                    state,
                    this.variantRegistry,
                    topo,
                    profiles,
                    netGates,
                    ExoticCostAdapterRegistry.SHARED,
                    scaling
            );
            restorePendingPinnedPlansLocked(networkId, state);
            return res;
        });
        if (stats != null) {
            this.lastRecipeSyncStats = stats;
            return stats;
        }
        return this.lastRecipeSyncStats;
    }

    private void restorePendingPinnedPlansLocked(long networkId, NetworkState state) {
        List<BeyondStorageSavedData.PinnedPlanRecord> pending = this.pendingPinnedPlans.remove(networkId);
        if (pending == null || pending.isEmpty()) {
            return;
        }
        RecipeTable recipeTable = state.getRecipeTable();
        for (BeyondStorageSavedData.PinnedPlanRecord rec : pending) {
            if (rec.targetAmount() <= 0L || !ResourceKey.isValid(rec.targetKey())) {
                continue;
            }
            boolean allRecipesValid = true;
            for (int rid : rec.recipeIds()) {
                if (recipeTable.getRecipeById(rid) == null) {
                    allRecipesValid = false;
                    break;
                }
            }
            if (!allRecipesValid) {
                continue;
            }
            try {
                CompiledCraftingPlan recompiled = this.pinnedRestoreCompiler.compile(
                        rec.planId() > 0L ? rec.planId() : 1L,
                        rec.targetKey(),
                        rec.targetAmount(),
                        recipeTable,
                        state.getStoragePool(),
                        state.getComputePool(),
                        state.getResearchManager(),
                        false
                );
                if (recompiled.getCompileStatus() == CompileStatus.OK) {
                    state.getPinnedPlanCache().pin(recompiled, state.getComputePool());
                }
            } catch (Exception ex) {
                BeyondStorageMod.LOGGER.debug(
                        "Skipping invalid pinned plan {} for network {}: {}",
                        rec.planId(), networkId, ex.getMessage()
                );
            }
        }
    }

    public PlanRequestSnapshot requestCraftPlan(long networkId, Identifier itemId, long amount) {
        if (!this.acceptingNewRequests.get() || networkId <= 0L || amount <= 0L) {
            return PlanRequestSnapshot.failed(
                    0L, networkId, ResourceKey.EMPTY, amount,
                    CompileStatus.UNKNOWN_TARGET, 0L, this.serverTickCounter, "Runtime not accepting craft requests"
            );
        }
        long targetKey = this.variantRegistry.internPlainItem(itemId);
        if (!ResourceKey.isValid(targetKey)) {
            return PlanRequestSnapshot.failed(
                    0L, networkId, ResourceKey.EMPTY, amount,
                    CompileStatus.UNKNOWN_TARGET, 0L, this.serverTickCounter, "Unknown item: " + itemId
            );
        }
        if (this.allRecipesDirty || isNetworkRecipesDirty(networkId)) {
            triggerRecipeSync(networkId);
        }
        PlanRequestSnapshot req = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetwork(networkId);
            if (net == null) {
                return PlanRequestSnapshot.failed(
                        0L, networkId, targetKey, amount,
                        CompileStatus.UNKNOWN_TARGET, 0L, this.serverTickCounter, "Network not found"
                );
            }
            return this.craftingPlanCoordinator.requestPlan(
                    networkId, targetKey, amount, this.serverTickCounter, net.getState()
            );
        });
        if (req == null) {
            return PlanRequestSnapshot.failed(
                    0L, networkId, targetKey, amount,
                    CompileStatus.NO_GPU_AVAILABLE, 0L, this.serverTickCounter, "Simulation barrier timed out"
            );
        }
        if (!req.ready() && !req.failed()) {
            PlanRequestSnapshot completed = this.craftingPlanCoordinator.awaitPlan(req.requestId(), 2_000L);
            if (completed != null) {
                return completed;
            }
        }
        return req;
    }

    public long startCraftJob(long networkId, Identifier itemId, long amount, boolean pinInRam) {
        PlanRequestSnapshot snap = requestCraftPlan(networkId, itemId, amount);
        if (!snap.canStart()) {
            return 0L;
        }
        Long startedJobId = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetwork(networkId);
            if (net == null) {
                return 0L;
            }
            return this.craftingPlanCoordinator.confirmAndStartPlan(snap.requestId(), pinInRam, net.getState());
        });
        return (startedJobId == null) ? 0L : startedJobId;
    }

    public List<ActiveCraftJobSummary> getActiveCraftJobsSummary(long networkId) {
        List<ActiveCraftJobSummary> res = withExclusiveBarrier(topo -> {
            ManagedNetwork net = topo.getNetwork(networkId);
            if (net == null) {
                return List.of();
            }
            CraftingJobManager jobsMgr = net.getState().getCraftingJobManager();
            List<ActiveCraftJobSummary> list = new ArrayList<>();
            for (int i = 0; i < jobsMgr.getMaxSlots(); i++) {
                CraftingJobSlot slot = jobsMgr.getSlotAt(i);
                byte s = slot.getStatus();
                if (s == JobStatus.IDLE || s == JobStatus.COMPLETED || s == JobStatus.CANCELLED) {
                    continue;
                }
                CompiledCraftingPlan plan = slot.getPlan();
                long totalAmt = (plan != null) ? plan.getTargetAmount() : 0L;
                long doneAmt = 0L;
                String targetName = "#" + slot.getJobId();
                if (plan != null) {
                    Identifier targetId = this.variantRegistry.getRegistryId(plan.getTargetKey());
                    if (targetId != null) {
                        targetName = targetId.toString();
                    }
                    int nodeCount = plan.getNodeCount();
                    if (nodeCount > 0) {
                        doneAmt = (totalAmt * Math.min(slot.getCurrentNodeIndex(), nodeCount)) / nodeCount;
                    }
                }
                list.add(new ActiveCraftJobSummary(slot.getJobId(), targetName, doneAmt, totalAmt, s));
            }
            return list;
        });
        return (res == null) ? List.of() : res;
    }

    private boolean isNetworkRecipesDirty(long networkId) {
        synchronized (this.dirtyRecipeNetworks) {
            return this.dirtyRecipeNetworks.contains(networkId);
        }
    }

    private SubnetAccessService buildSubnetAccessServiceLocked(NetworkTopologyService topo) {
        Map<Long, NetworkState> statesSnapshot = new LinkedHashMap<>();
        for (ManagedNetwork net : topo.getAllNetworks()) {
            statesSnapshot.put(net.getNetworkId(), net.getState());
        }
        List<RouterLink> linksSnapshot = new ArrayList<>(topo.getAllRouterLinks());
        return new SubnetAccessService(
                statesSnapshot::get,
                linksSnapshot,
                topo.getRouterCycleGuard(),
                this.routerAclService,
                null
        );
    }

    private record ReachableNetworkInfo(ManagedNetwork network, boolean localReach, int vlanId) {
    }

    private List<ReachableNetworkInfo> collectControlPlaneReachableNetworksLocked(
            NetworkTopologyService topo,
            ManagedNetwork primary,
            int requiredPermBit
    ) {
        List<ReachableNetworkInfo> result = new ArrayList<>();
        result.add(new ReachableNetworkInfo(primary, true, 0));
        if (!this.useExplicitControlPlane) {
            return result;
        }
        de.mts.beyondstorage.core.controlplane.CompiledControlPlaneSnapshot snap =
                this.controlPlaneManager.getActiveSnapshot();
        if (snap == null) {
            return result;
        }

        Set<NodePos> primaryMembers = primary.getMemberNodes();
        List<Long> sourceIds = new ArrayList<>();
        java.util.Collection<de.mts.beyondstorage.core.controlplane.ControlPlaneDevice> allDevices =
                this.controlPlaneManager.getDevices();
        for (de.mts.beyondstorage.core.controlplane.ControlPlaneDevice dev : allDevices) {
            NodePos devPos = this.controlPlaneManager.getDevicePosition(dev.deviceNodeId());
            if (devPos == null) {
                continue;
            }
            if (topo.getNetworkAt(devPos) == primary) {
                sourceIds.add(dev.deviceNodeId());
            } else if (dev.role() == de.mts.beyondstorage.core.controlplane.DeviceRole.TERMINAL
                    || dev.role() == de.mts.beyondstorage.core.controlplane.DeviceRole.ACCESS_POINT) {
                for (Direction dir : Direction.values()) {
                    if (primaryMembers.contains(devPos.relative(dir))) {
                        sourceIds.add(dev.deviceNodeId());
                        break;
                    }
                }
            }
        }
        if (sourceIds.isEmpty()) {
            return result;
        }

        Map<Long, Integer> leaseVlanByDevice = new java.util.HashMap<>();
        for (de.mts.beyondstorage.core.controlplane.CompiledIpLease lease : snap.getIpLeases()) {
            if (lease.vlanId() > 0) {
                leaseVlanByDevice.putIfAbsent(lease.deviceNodeId(), lease.vlanId());
            }
        }

        long primaryId = primary.getNetworkId();
        Map<Long, ReachableNetworkInfo> discovered = new LinkedHashMap<>();
        for (de.mts.beyondstorage.core.controlplane.ControlPlaneDevice srvDev : allDevices) {
            if (srvDev.role() != de.mts.beyondstorage.core.controlplane.DeviceRole.SERVER) {
                continue;
            }
            NodePos srvPos = this.controlPlaneManager.getDevicePosition(srvDev.deviceNodeId());
            ManagedNetwork targetNet = (srvPos != null) ? topo.getNetworkAt(srvPos) : null;
            if (targetNet == null || targetNet.getNetworkId() == primaryId) {
                continue;
            }
            boolean reachable = false;
            boolean local = false;
            for (long srcId : sourceIds) {
                if (snap.canReachStorage(srcId, srvDev.deviceNodeId(), requiredPermBit, 0)) {
                    reachable = true;
                    if (snap.getReachabilityKind(srcId, srvDev.deviceNodeId())
                            == de.mts.beyondstorage.core.controlplane.CompiledControlPlaneSnapshot.REACH_LOCAL) {
                        local = true;
                        break;
                    }
                }
            }
            if (!reachable) {
                continue;
            }
            int dstVlan = leaseVlanByDevice.getOrDefault(srvDev.deviceNodeId(), 1);
            long targetId = targetNet.getNetworkId();
            ReachableNetworkInfo prev = discovered.get(targetId);
            if (prev == null) {
                discovered.put(targetId, new ReachableNetworkInfo(targetNet, local, dstVlan));
            } else if (local && !prev.localReach()) {
                discovered.put(targetId, new ReachableNetworkInfo(targetNet, true, prev.vlanId()));
            }
        }
        result.addAll(discovered.values());
        return result;
    }

    private static int highestTierRank(ManagedNetwork net) {
        StoragePool pool = net.getState().getStoragePool();
        int best = 3;
        int partCount = pool.getPartitionCount();
        for (int i = 0; i < partCount; i++) {
            byte code = pool.getPartitionAt(i).getLayerRoleCode();
            if (code >= 0 && code < best) {
                best = code;
                if (best == 0) {
                    return 0;
                }
            }
        }
        return best;
    }

    private static int computeFillPct(long used, long cap) {
        if (cap <= 0L) {
            return 0;
        }
        return (int) Math.clamp(Math.round((used * 100.0) / cap), 0L, 100L);
    }

    private static de.mts.beyondstorage.neoforge.network.terminal.TerminalHeaderSnapshot buildTerminalHeader(
            @Nullable ManagedNetwork managed,
            boolean wireless,
            int apDist,
            int apRange
    ) {
        if (managed == null) {
            return new de.mts.beyondstorage.neoforge.network.terminal.TerminalHeaderSnapshot(
                    0L, false, false, false, false, wireless, apDist, apRange, 0L
            );
        }
        NetworkState state = managed.getState();
        state.forceRefreshTopology();
        boolean powered = state.getPowerGrid().isPowered();
        boolean portDeficit = state.hasPortDeficit();
        boolean ramOvercommit = state.getComputePool().isRamOvercommitted();
        boolean hasThrottled = false;
        StoragePool pool = state.getStoragePool();
        for (int i = 0; i < state.getRackCount(); i++) {
            RackState rack = state.getRackAt(i);
            int curHeat = rack.getCurrentHeatHu(pool, rack.getExtraComputeHeatHu());
            int coolCap = rack.getTotalCoolingCapacityHu(powered);
            if (curHeat > coolCap && curHeat > 0) {
                hasThrottled = true;
                break;
            }
        }
        return new de.mts.beyondstorage.neoforge.network.terminal.TerminalHeaderSnapshot(
                state.getNetworkId(),
                powered,
                portDeficit,
                ramOvercommit,
                hasThrottled,
                wireless,
                apDist,
                apRange,
                state.getRevision()
        );
    }

    private Identifier resolveResourceIdentifier(long resourceKey) {
        Identifier id = this.variantRegistry.getRegistryId(resourceKey);
        return (id != null) ? id : Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "unknown");
    }

    private static int computeJobProgressPercent(CraftingJobSlot slot) {
        CompiledCraftingPlan plan = slot.getPlan();
        if (plan == null || plan.getNodeCount() <= 0) {
            return 0;
        }
        int totalNodes = plan.getNodeCount();
        int doneNodes = Math.clamp(slot.getCurrentNodeIndex(), 0, totalNodes);
        long batchesTotal = Math.max(1L, plan.getNodeCraftBatches(Math.min(doneNodes, totalNodes - 1)));
        long batchesRem = Math.clamp(slot.getRemainingBatchesInNode(), 0L, batchesTotal);
        double nodeFrac = (doneNodes < totalNodes) ? (1.0 - (double) batchesRem / (double) batchesTotal) : 0.0;
        double progress = (doneNodes + nodeFrac) / (double) totalNodes;
        return (int) Math.clamp(Math.round(progress * 100.0), 0L, 100L);
    }

    private static long computeJobEtaTicks(CraftingJobSlot slot) {
        CompiledCraftingPlan plan = slot.getPlan();
        if (plan == null || plan.getNodeCount() <= 0) {
            return 0L;
        }
        int cur = Math.clamp(slot.getCurrentNodeIndex(), 0, plan.getNodeCount());
        if (cur >= plan.getNodeCount()) {
            return 0L;
        }
        long eta = Math.max(0L, slot.getCurrentStepTicksRemaining());
        long remBatches = Math.max(0L, slot.getRemainingBatchesInNode() - 1L);
        eta += remBatches * (long) Math.max(0, plan.getNodeStepTicks(cur));
        for (int n = cur + 1; n < plan.getNodeCount(); n++) {
            eta += Math.max(0L, plan.getNodeCraftBatches(n)) * (long) Math.max(0, plan.getNodeStepTicks(n));
        }
        return eta;
    }

    private static void syncActiveJobsIntoRecentHistory(ManagedNetwork managed) {
        CraftingJobManager jobsMgr = managed.getState().getCraftingJobManager();
        for (int i = 0; i < jobsMgr.getMaxSlots(); i++) {
            CraftingJobSlot slot = jobsMgr.getSlotAt(i);
            byte s = slot.getStatus();
            if (s == JobStatus.IDLE) {
                continue;
            }
            CompiledCraftingPlan plan = slot.getPlan();
            long targetKey = (plan != null) ? plan.getTargetKey() : ResourceKey.EMPTY;
            if (targetKey != ResourceKey.EMPTY) {
                managed.recordRecentJob(slot.getJobId(), targetKey, s, computeJobProgressPercent(slot));
            }
        }
    }

    public de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageDeltaPayload buildTerminalStorageDelta(
            long networkId,
            boolean wireless,
            int apDist,
            int apRange
    ) {
        if (networkId > 0L && (this.allRecipesDirty || isNetworkRecipesDirty(networkId))) {
            triggerRecipeSync(networkId);
        }
        var payload = withExclusiveBarrier(topo -> {
            ManagedNetwork managed = (networkId > 0L) ? topo.getNetwork(networkId) : null;
            var header = buildTerminalHeader(managed, wireless, apDist, apRange);
            if (managed == null) {
                return new de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageDeltaPayload(
                        header, List.of(), 0L, 0L, 0L, 0L, 0L, 0L, List.of()
                );
            }
            NetworkState state = managed.getState();
            StoragePool pool = state.getStoragePool();
            RecipeTable recipeTable = state.getRecipeTable();

            Map<Long, Long> localAmounts = new LinkedHashMap<>();
            Map<Long, Integer> routedVlanByKey = new LinkedHashMap<>();
            final int localVlan = 1;
            de.mts.beyondstorage.core.routing.CompiledAclSnapshot mergedAcl = this.routerAclService.getMergedSnapshot();
            boolean multiVlanPool = false;
            int partCount = pool.getPartitionCount();
            for (int pi = 0; pi < partCount; pi++) {
                if (pool.getPartitionAt(pi).getVlanId() != localVlan) {
                    multiVlanPool = true;
                    break;
                }
            }
            if (!multiVlanPool) {
                pool.forEachEntry((byte) 0, (key, amount) -> {
                    if (amount > 0L) {
                        localAmounts.merge(key, amount, Long::sum);
                    }
                });
            } else {
                for (int pi = 0; pi < partCount; pi++) {
                    StoragePartition part = pool.getPartitionAt(pi);
                    int pVlan = part.getVlanId();
                    part.forEach((key, amount) -> {
                        if (amount <= 0L) {
                            return;
                        }
                        if (pVlan == localVlan) {
                            localAmounts.merge(key, amount, Long::sum);
                        } else if (mergedAcl.hasPermission(
                                localVlan, pVlan,
                                de.mts.beyondstorage.core.routing.CompiledAclSnapshot.keyIndexOf(key),
                                de.mts.beyondstorage.core.routing.RoutePermissions.VIEW_STOCK)) {
                            localAmounts.merge(key, amount, Long::sum);
                            routedVlanByKey.putIfAbsent(key, pVlan);
                        }
                    });
                }
            }

            long aggItemUsed = pool.getTotalUsed(ResourceKind.ITEM);
            long aggItemCap = pool.getTotalCapacity(ResourceKind.ITEM);
            long aggFluidUsed = pool.getTotalUsed(ResourceKind.FLUID);
            long aggFluidCap = pool.getTotalCapacity(ResourceKind.FLUID);
            if (this.useExplicitControlPlane) {
                List<ReachableNetworkInfo> reachableNets = collectControlPlaneReachableNetworksLocked(
                        topo, managed, de.mts.beyondstorage.core.routing.RoutePermissions.VIEW_STOCK
                );
                for (int ri = 1; ri < reachableNets.size(); ri++) {
                    ReachableNetworkInfo rInfo = reachableNets.get(ri);
                    StoragePool targetPool = rInfo.network().getState().getStoragePool();
                    aggItemUsed += targetPool.getTotalUsed(ResourceKind.ITEM);
                    aggItemCap += targetPool.getTotalCapacity(ResourceKind.ITEM);
                    aggFluidUsed += targetPool.getTotalUsed(ResourceKind.FLUID);
                    aggFluidCap += targetPool.getTotalCapacity(ResourceKind.FLUID);
                    if (rInfo.localReach()) {
                        targetPool.forEachEntry((byte) 0, (key, amount) -> {
                            if (amount > 0L) {
                                localAmounts.merge(key, amount, Long::sum);
                            }
                        });
                    } else {
                        int dstVlan = rInfo.vlanId();
                        targetPool.forEachEntry((byte) 0, (key, amount) -> {
                            if (amount > 0L) {
                                localAmounts.merge(key, amount, Long::sum);
                                routedVlanByKey.putIfAbsent(key, dstVlan);
                            }
                        });
                    }
                }
            }

            // Collect keys from local stock, visible subnets, and craftable recipe outputs.
            Set<Long> allKeys = new LinkedHashSet<>(localAmounts.keySet());
            Map<Long, Long> subnetVisibleTotal = new LinkedHashMap<>();
            if (!topo.getAllRouterLinks().isEmpty()) {
                SubnetAccessService subnetService = buildSubnetAccessServiceLocked(topo);
                Set<Long> candidateSubnetKeys = new LinkedHashSet<>();
                for (ManagedNetwork other : topo.getAllNetworks()) {
                    if (other.getNetworkId() == networkId) {
                        continue;
                    }
                    other.getState().getStoragePool().forEachEntry((byte) 0, (key, amount) -> {
                        if (amount > 0L && candidateSubnetKeys.size() < 2_048) {
                            candidateSubnetKeys.add(key);
                        }
                    });
                }
                int maxHops = de.mts.beyondstorage.core.network.RouterCycleGuard.DEFAULT_MAX_HOPS;
                for (long key : candidateSubnetKeys) {
                    long vis = subnetService.getVisibleAmount(networkId, key, maxHops);
                    long local = localAmounts.getOrDefault(key, 0L);
                    if (vis > local) {
                        subnetVisibleTotal.put(key, vis);
                        allKeys.add(key);
                    }
                }
            }

            recipeTable.forEachRecipe(entry -> {
                long outKey = entry.getOutputKey();
                if (ResourceKey.isValid(outKey)) {
                    allKeys.add(outKey);
                }
            });

            int maxEntries = de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageDeltaPayload.MAX_ENTRIES;
            List<de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageDeltaPayload.StorageEntryView> entries =
                    new ArrayList<>(Math.min(allKeys.size(), maxEntries));
            for (long key : allKeys) {
                if (entries.size() >= maxEntries) {
                    break;
                }
                byte kind = ResourceKey.kindOf(key);
                long localAmt = localAmounts.getOrDefault(key, 0L);
                long totalAmt = subnetVisibleTotal.getOrDefault(key, localAmt);
                int routedVlan = routedVlanByKey.getOrDefault(key, 0);
                boolean fromSubnet = totalAmt > localAmt || routedVlan > 0;
                boolean craftable = recipeTable.getRecipeCountForOutput(key) > 0;
                Identifier regId = resolveResourceIdentifier(key);

                // Omit ItemStackTemplate for plain unpatched items to minimize wire size.
                java.util.Optional<net.minecraft.world.item.ItemStackTemplate> tmpl = java.util.Optional.empty();
                if (kind == ResourceKind.ITEM) {
                    ItemResource ir = this.variantRegistry.getItemResource(key);
                    if (ir != null && !ir.isEmpty() && !ir.getComponentsPatch().isEmpty()) {
                        ItemStack stack = ir.toStack(1);
                        tmpl = java.util.Optional.of(net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(stack));
                    }
                }
                entries.add(new de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageDeltaPayload.StorageEntryView(
                        key, kind, regId, tmpl, totalAmt, craftable, fromSubnet, routedVlan
                ));
            }
            entries.sort(Comparator.comparingLong(
                    de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageDeltaPayload.StorageEntryView::amount
            ).reversed().thenComparing(e -> e.resourceId().toString()));

            syncActiveJobsIntoRecentHistory(managed);
            List<ManagedNetwork.RecentJobEntry> hist = managed.snapshotRecentJobs();
            List<de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageDeltaPayload.RecentJobSummary> recent =
                    new ArrayList<>(hist.size());
            for (ManagedNetwork.RecentJobEntry r : hist) {
                recent.add(new de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageDeltaPayload.RecentJobSummary(
                        r.jobId(),
                        resolveResourceIdentifier(r.targetKey()),
                        ResourceKey.kindOf(r.targetKey()),
                        r.status(),
                        r.progressPercent()
                ));
            }

            CraftingJobManager jobsMgr = state.getCraftingJobManager();
            int maxMiniJobs = de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageDeltaPayload.MAX_MINI_JOBS;
            List<de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageDeltaPayload.MiniJobEntry> miniJobs =
                    new ArrayList<>(maxMiniJobs);
            for (int i = 0; i < jobsMgr.getMaxSlots() && miniJobs.size() < maxMiniJobs; i++) {
                CraftingJobSlot slot = jobsMgr.getSlotAt(i);
                byte s = slot.getStatus();
                if (s == JobStatus.IDLE || s == JobStatus.COMPLETED || s == JobStatus.CANCELLED) {
                    continue;
                }
                CompiledCraftingPlan plan = slot.getPlan();
                long targetKey = (plan != null) ? plan.getTargetKey() : ResourceKey.EMPTY;
                long targetAmt = (plan != null) ? plan.getTargetAmount() : 0L;
                String rawPath = resolveResourceIdentifier(targetKey).getPath().replace('_', ' ');
                String shortLabel = (rawPath.length() > 24) ? rawPath.substring(0, 21) + "..." : rawPath;
                miniJobs.add(new de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageDeltaPayload.MiniJobEntry(
                        slot.getJobId(),
                        shortLabel,
                        targetAmt,
                        computeJobProgressPercent(slot)
                ));
            }

            BandwidthPool bwPool = state.getBandwidthPool();
            long effTotalBw = bwPool.getEffectiveDisplayedSubUnits();
            long effInBw = bwPool.getEffectiveDisplayedIngressSubUnits();
            long effOutBw = bwPool.getEffectiveDisplayedEgressSubUnits();
            long maxBwCap = bwPool.getCapacitySubUnits();
            long driveBwUsed = pool.getTotalDriveBwEffectiveSubUnitsPerTick();
            long driveBwCap = pool.getTotalDriveBwCapacitySubUnits();

            return new de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageDeltaPayload(
                    header,
                    entries,
                    aggItemUsed,
                    aggItemCap,
                    aggFluidUsed,
                    aggFluidCap,
                    effTotalBw,
                    maxBwCap,
                    recent,
                    miniJobs,
                    effInBw,
                    effOutBw,
                    effTotalBw,
                    maxBwCap,
                    driveBwUsed,
                    driveBwCap
            );
        });
        return (payload != null) ? payload : new de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageDeltaPayload(
                new de.mts.beyondstorage.neoforge.network.terminal.TerminalHeaderSnapshot(0L, false, false, false, false, wireless, apDist, apRange, 0L),
                List.of(), 0L, 0L, 0L, 0L, 0L, 0L, List.of()
        );
    }

    public de.mts.beyondstorage.neoforge.network.terminal.TerminalComputeDeltaPayload buildTerminalComputeDelta(
            long networkId,
            boolean wireless,
            int apDist,
            int apRange
    ) {
        var payload = withExclusiveBarrier(topo -> {
            ManagedNetwork managed = (networkId > 0L) ? topo.getNetwork(networkId) : null;
            var header = buildTerminalHeader(managed, wireless, apDist, apRange);
            if (managed == null) {
                return new de.mts.beyondstorage.neoforge.network.terminal.TerminalComputeDeltaPayload(
                        header, 0, 0, 0, 0, 0, 0, 0L, 0L, 0L, 0L, false, 0, 1, 0L, 0L, 0L, List.of(), List.of(), List.of()
                );
            }
            NetworkState state = managed.getState();
            var compute = state.getComputePool();
            CraftingJobManager jobsMgr = state.getCraftingJobManager();
            syncActiveJobsIntoRecentHistory(managed);

            List<de.mts.beyondstorage.neoforge.network.terminal.TerminalComputeDeltaPayload.ActiveJobView> activeJobs =
                    new ArrayList<>();
            for (int i = 0; i < jobsMgr.getMaxSlots(); i++) {
                CraftingJobSlot slot = jobsMgr.getSlotAt(i);
                byte s = slot.getStatus();
                if (s == JobStatus.IDLE || s == JobStatus.COMPLETED || s == JobStatus.CANCELLED) {
                    continue;
                }
                CompiledCraftingPlan plan = slot.getPlan();
                long targetKey = (plan != null) ? plan.getTargetKey() : ResourceKey.EMPTY;
                long targetAmt = (plan != null) ? plan.getTargetAmount() : 0L;
                int vNodes = (plan != null) ? plan.getVirtualNodeCount() : 0;
                int eNodes = (plan != null) ? plan.getExternalNodeCount() : 0;
                float progress = computeJobProgressPercent(slot) / 100.0f;
                long eta = jobsMgr.estimateRemainingTicks(i, compute);
                activeJobs.add(new de.mts.beyondstorage.neoforge.network.terminal.TerminalComputeDeltaPayload.ActiveJobView(
                        slot.getJobId(),
                        resolveResourceIdentifier(targetKey),
                        ResourceKey.kindOf(targetKey),
                        targetAmt,
                        s,
                        progress,
                        eta,
                        vNodes,
                        eNodes,
                        Math.max(1, slot.getActiveWorkers()),
                        slot.getReservedRamMb()
                ));
            }

            var pinnedCache = state.getPinnedPlanCache();
            int pinCount = pinnedCache.getPinnedCount();
            List<de.mts.beyondstorage.neoforge.network.terminal.TerminalComputeDeltaPayload.PinnedPlanView> pinnedViews =
                    new ArrayList<>(pinCount);
            for (int i = 0; i < pinCount; i++) {
                CompiledCraftingPlan plan = pinnedCache.getPinnedAt(i);
                byte validity = de.mts.beyondstorage.core.crafting.PinnedPlanCache.validate(
                        plan, state.getRecipeTable(), state.getResearchManager()
                );
                pinnedViews.add(new de.mts.beyondstorage.neoforge.network.terminal.TerminalComputeDeltaPayload.PinnedPlanView(
                        plan.getPlanId(),
                        resolveResourceIdentifier(plan.getTargetKey()),
                        ResourceKey.kindOf(plan.getTargetKey()),
                        plan.getTargetAmount(),
                        plan.getTotalRamMb(),
                        validity
                ));
            }

            int recentCount = Math.min(
                    jobsMgr.getRecentJobCount(),
                    de.mts.beyondstorage.neoforge.network.terminal.TerminalComputeDeltaPayload.MAX_RECENT_JOBS
            );
            List<de.mts.beyondstorage.neoforge.network.terminal.TerminalComputeDeltaPayload.RecentJobView> recentViews =
                    new ArrayList<>(recentCount);
            for (int i = 0; i < recentCount; i++) {
                long targetKey = jobsMgr.getRecentTargetKeyAt(i);
                recentViews.add(new de.mts.beyondstorage.neoforge.network.terminal.TerminalComputeDeltaPayload.RecentJobView(
                        jobsMgr.getRecentJobIdAt(i),
                        resolveResourceIdentifier(targetKey),
                        ResourceKey.kindOf(targetKey),
                        jobsMgr.getRecentTargetAmountAt(i),
                        jobsMgr.getRecentFinalStatusAt(i),
                        jobsMgr.getRecentElapsedTicksAt(i)
                ));
            }

            return new de.mts.beyondstorage.neoforge.network.terminal.TerminalComputeDeltaPayload(
                    header,
                    compute.getAllocatedHighClockCores(),
                    compute.getTotalHighClockCores(),
                    compute.getBestHighClockStepTicks(),
                    compute.getAllocatedManyCoreCores(),
                    compute.getTotalManyCoreCores(),
                    compute.getBestManyCoreStepTicks(),
                    compute.getTotalRamMb(),
                    compute.getActivePlanRamMb(),
                    compute.getPinnedPlanRamMb(),
                    compute.getLoadedKernelRamMb(),
                    compute.isRamOvercommitted(),
                    this.craftingPlanCoordinator.getActiveCompileCountForNetwork(networkId),
                    compute.getEffectiveBatchMultiplier(),
                    compute.getEffectiveGcuPerSec(),
                    compute.getTotalGpuGcuPerSec(),
                    compute.getTotalGpuMaxGraphNodes(),
                    activeJobs,
                    pinnedViews,
                    recentViews
            );
        });
        return (payload != null) ? payload : new de.mts.beyondstorage.neoforge.network.terminal.TerminalComputeDeltaPayload(
                new de.mts.beyondstorage.neoforge.network.terminal.TerminalHeaderSnapshot(0L, false, false, false, false, wireless, apDist, apRange, 0L),
                0, 0, 0, 0, 0, 0, 0L, 0L, 0L, 0L, false, 0, 1, 0L, 0L, 0L, List.of(), List.of(), List.of()
        );
    }

    public static String formatServerUtilizationLabel(byte frontVariant, int heightU, boolean pulloutCapable) {
        if (pulloutCapable) {
            return heightU + "U Storage Cluster";
        }
        return switch (frontVariant) {
            case ServerFrontVariant.STORAGE -> heightU + "U Storage Server";
            case ServerFrontVariant.COMPUTE -> heightU + "U Compute Server";
            case ServerFrontVariant.GPU -> heightU + "U GPU Server";
            case ServerFrontVariant.SXM -> heightU + "U SXM GPU Server";
            case ServerFrontVariant.BLADE -> heightU + "U Blade Chassis";
            default -> heightU + "U Server";
        };
    }

    public static String formatUnboundMachineSourceLabel(@Nullable Identifier stationId, short kernelId) {
        if (stationId != null) {
            return ResearchStationBridge.formatDisplayName(stationId) + " (No Gate)";
        }
        if (kernelId > 0) {
            return "Kernel #" + kernelId + " (No Gate)";
        }
        return "No Gate";
    }

    public de.mts.beyondstorage.neoforge.network.terminal.TerminalTopologyDeltaPayload buildTerminalTopologyDelta(
            long networkId,
            boolean wireless,
            int apDist,
            int apRange
    ) {
        var payload = withExclusiveBarrier(topo -> {
            ManagedNetwork managed = (networkId > 0L) ? topo.getNetwork(networkId) : null;
            var header = buildTerminalHeader(managed, wireless, apDist, apRange);
            if (managed == null) {
                return new de.mts.beyondstorage.neoforge.network.terminal.TerminalTopologyDeltaPayload(
                        header, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0L, 0L, 0L, 0L, 0L, false, 0L, List.of(), List.of()
                );
            }
            NetworkState state = managed.getState();
            StoragePool pool = state.getStoragePool();
            PowerGridState power = state.getPowerGrid();
            boolean powered = power.isPowered();

            NetworkTopologyService.PortBreakdown pb = topo.computePortBreakdown(managed);
            long feDemand = state.getTotalFeDemand();

            // Single O(P) pass aggregating used/capacity for all registered servers (replaces S * 2 * O(P) scans).
            int registeredServerCount = pool.getServerCount();
            long[] aggUsedBySrv = (registeredServerCount > 0) ? new long[registeredServerCount] : null;
            long[] aggCapBySrv = (registeredServerCount > 0) ? new long[registeredServerCount] : null;
            if (registeredServerCount > 0) {
                pool.aggregateAllServerStorage(aggUsedBySrv, aggCapBySrv);
            }

            List<de.mts.beyondstorage.neoforge.network.terminal.TerminalTopologyDeltaPayload.RackHealthView> racks =
                    new ArrayList<>(state.getRackCount());
            List<de.mts.beyondstorage.neoforge.network.terminal.TerminalTopologyDeltaPayload.ServerUtilizationView> servers =
                    new ArrayList<>();

            for (int i = 0; i < state.getRackCount(); i++) {
                RackState rack = state.getRackAt(i);
                NodePos rPos = topo.getRackPos(rack.getRackId());
                BlockPos bp = (rPos != null) ? rPos.toBlockPos() : BlockPos.ZERO;
                Direction rackFacing = (rPos != null) ? this.worldAccess.getRackFacing(rPos) : null;
                if (rackFacing == null) {
                    rackFacing = Direction.NORTH;
                }

                ServerRackBlockEntity loadedRackBe = null;
                if (rPos != null && this.server.isSameThread()) {
                    ServerLevel rLevel = this.server.getLevel(rPos.toDimensionKey());
                    if (rLevel != null && rLevel.isLoaded(bp)
                            && rLevel.getBlockEntity(bp) instanceof ServerRackBlockEntity rbe) {
                        loadedRackBe = rbe;
                    }
                }

                int idleHeat = rack.getIdleHeatHu(pool);
                int maxHeat = rack.getMaxHeatHu(pool);
                int currentHeat = rack.getCurrentHeatHu(pool, rack.getExtraComputeHeatHu());
                int coolingCap = rack.getTotalCoolingCapacityHu(powered);
                double eff = rack.getThermalEfficiency(powered, currentHeat);
                boolean activeTower = rack.hasCoolingTower()
                        && rack.getExternalAirCoolingHu() > CoreConstants.COOLING_TOWER_AIR_HU;
                racks.add(new de.mts.beyondstorage.neoforge.network.terminal.TerminalTopologyDeltaPayload.RackHealthView(
                        rack.getRackId(),
                        bp,
                        rack.getRackId() == state.getAnchorRackId(),
                        Integer.bitCount(rack.getOccupiedMask()),
                        currentHeat,
                        idleHeat,
                        maxHeat,
                        coolingCap,
                        eff,
                        rack.getActiveCoolingMode(),
                        rack.hasCoolingTower(),
                        activeTower
                ));

                for (int baseU = 0; baseU < CoreConstants.RACK_UNITS; baseU++) {
                    RackModuleSpec mod = rack.getModuleAtBaseU(baseU);
                    if (mod == null || mod.getKind() != RackModuleKind.SERVER) {
                        continue;
                    }
                    long moduleId = mod.getModuleId();
                    long srvBwUsed = pool.getServerDriveBwEffectiveSubUnitsPerTick(moduleId);
                    long srvBwCap = pool.getServerDriveBwCapacitySubUnits(moduleId);
                    if (srvBwCap <= 0L && mod.getMaxStorageBwUnitsPerTick() > 0L) {
                        srvBwCap = !powered ? 0L : (long) Math.floor((double) mod.getMaxStorageBwUnitsPerTick() * eff);
                    }
                    int srvIdx = pool.getServerIndex(moduleId);
                    long srvStorageUsed;
                    long srvStorageCap;
                    if (srvIdx >= 0 && aggUsedBySrv != null) {
                        srvStorageUsed = aggUsedBySrv[srvIdx];
                        srvStorageCap = aggCapBySrv[srvIdx];
                    } else {
                        srvStorageUsed = (mod.getPartitionIds().length > 0) ? pool.getServerStorageUsed(moduleId) : 0L;
                        srvStorageCap = (mod.getPartitionIds().length > 0) ? pool.getServerStorageCapacity(moduleId) : 0L;
                    }

                    int srvCurHeat = powered ? mod.getIdleHeatHu() : 0;
                    int srvMaxHeat = mod.getMaxHeatHu();
                    for (long pid : mod.getPartitionIds()) {
                        StoragePartition part = pool.getPartition(pid);
                        if (part != null) {
                            if (powered) {
                                srvCurHeat += part.getCurrentHeatHu();
                            }
                            srvMaxHeat += part.getMaxHeatHu();
                        }
                    }

                    String label = null;
                    if (loadedRackBe != null) {
                        ItemStack modStack = loadedRackBe.peekModuleAt(baseU);
                        if (!modStack.isEmpty()) {
                            label = trimText(modStack.getHoverName().getString(), 28);
                        }
                    }
                    if (label == null || label.isEmpty()) {
                        label = formatServerUtilizationLabel(mod.getFrontVariant(), mod.getHeightU(), mod.isPulloutCapable());
                    }

                    servers.add(new de.mts.beyondstorage.neoforge.network.terminal.TerminalTopologyDeltaPayload.ServerUtilizationView(
                            moduleId,
                            rack.getRackId(),
                            bp,
                            rackFacing,
                            (byte) baseU,
                            (byte) mod.getHeightU(),
                            label,
                            mod.getFrontVariant(),
                            srvBwUsed,
                            srvBwCap,
                            srvStorageUsed,
                            srvStorageCap,
                            srvCurHeat,
                            srvMaxHeat
                    ));
                }
            }
            racks = de.mts.beyondstorage.neoforge.network.terminal.TerminalTopologyDeltaPayload.sortByUrgency(racks, powered);
            List<de.mts.beyondstorage.neoforge.network.terminal.TerminalTopologyDeltaPayload.ServerUtilizationView> sortedServers =
                    de.mts.beyondstorage.neoforge.network.terminal.TerminalTopologyDeltaPayload.sortServersByUtilization(servers);

            List<de.mts.beyondstorage.neoforge.network.terminal.TerminalTopologyDeltaPayload.SubnetView> subnets =
                    new ArrayList<>(state.getRouterLinkCount() + 4);
            Set<Long> seenRouters = new LinkedHashSet<>();
            for (int i = 0; i < state.getRouterLinkCount(); i++) {
                RouterLink link = state.getRouterLinkAt(i);
                seenRouters.add(link.getRouterId());
                NetworkTopologyService.RouterUplinkStatus status =
                        topo.inspectRouterStatus(link.getRouterId(), link.getSubNetworkId());
                boolean cycleBlocked = (status != null) && status.cycleBlocked();
                int hopDepth = (status != null) ? status.hopDepth() : 1;
                de.mts.beyondstorage.neoforge.routing.RouterSlotConfig slotCfg =
                        this.routerAclService.getConfig(link.getRouterId());
                int aclCount = slotCfg.rules().size();
                boolean feOn = link.isFeBridgeEnabled() || slotCfg.powerBridge().isActive();
                long maxFe = slotCfg.powerBridge().isActive()
                        ? slotCfg.powerBridge().maxTransferFePerTick()
                        : link.getMaxFeBridgePerTick();
                subnets.add(new de.mts.beyondstorage.neoforge.network.terminal.TerminalTopologyDeltaPayload.SubnetView(
                        link.getRouterId(),
                        link.getMainNetworkId(),
                        link.getSubNetworkId(),
                        cycleBlocked,
                        hopDepth,
                        feOn,
                        maxFe,
                        link.getLastTransferredSubUnits(),
                        aclCount > 0 ? aclCount : link.getInboundRules().getRuleCount(),
                        link.getOutboundRules().getRuleCount()
                ));
            }
            for (int ri = 0; ri < state.getRackCount(); ri++) {
                RackState rack = state.getRackAt(ri);
                for (int u = 0; u < CoreConstants.RACK_UNITS; u++) {
                    RackModuleSpec mod = rack.getModuleAtBaseU(u);
                    if (mod == null || mod.getKind() != RackModuleKind.ROUTER) {
                        continue;
                    }
                    long rId = mod.getModuleId();
                    if (rId <= 0L || !seenRouters.add(rId)) {
                        continue;
                    }
                    de.mts.beyondstorage.neoforge.routing.RouterSlotConfig slotCfg =
                            this.routerAclService.getConfig(rId);
                    de.mts.beyondstorage.neoforge.routing.RouterAclService.RouterTelemetry tel =
                            this.routerAclService.getTelemetry(rId);
                    subnets.add(new de.mts.beyondstorage.neoforge.network.terminal.TerminalTopologyDeltaPayload.SubnetView(
                            rId,
                            networkId,
                            0L,
                            false,
                            0,
                            slotCfg.powerBridge().isActive(),
                            slotCfg.powerBridge().maxTransferFePerTick(),
                            tel.getActiveL3Mbps(),
                            slotCfg.rules().size(),
                            0
                    ));
                }
            }

            BandwidthPool bwPool = state.getBandwidthPool();
            long effTotalBw = bwPool.getEffectiveDisplayedSubUnits();
            long effInBw = bwPool.getEffectiveDisplayedIngressSubUnits();
            long effOutBw = bwPool.getEffectiveDisplayedEgressSubUnits();
            long maxBwCap = bwPool.getCapacitySubUnits();
            long driveBwUsed = pool.getTotalDriveBwEffectiveSubUnitsPerTick();
            long driveBwCap = pool.getTotalDriveBwCapacitySubUnits();

            return new de.mts.beyondstorage.neoforge.network.terminal.TerminalTopologyDeltaPayload(
                    header,
                    pb.portsUsed(),
                    pb.portsProvided(),
                    pb.rackLinkPorts(),
                    pb.serverPorts(),
                    pb.gateCount(),
                    pb.terminalCount(),
                    pb.accessPointCount(),
                    pb.extractorCount(),
                    pb.researchBayCount(),
                    pb.serverBenchCount(),
                    effTotalBw,
                    maxBwCap,
                    feDemand,
                    power.getStoredFe(),
                    state.getTotalUpsCapacityFe(),
                    power.isDischargingUps(),
                    power.getAutonomyTicks(feDemand),
                    racks,
                    subnets,
                    power.isCreativePowered(),
                    effInBw,
                    effOutBw,
                    effTotalBw,
                    maxBwCap,
                    driveBwUsed,
                    driveBwCap,
                    sortedServers
            );
        });
        return (payload != null) ? payload : new de.mts.beyondstorage.neoforge.network.terminal.TerminalTopologyDeltaPayload(
                new de.mts.beyondstorage.neoforge.network.terminal.TerminalHeaderSnapshot(0L, false, false, false, false, wireless, apDist, apRange, 0L),
                0, 0, 0, 0, 0, 0, 0, 0, 0, 0L, 0L, 0L, 0L, 0L, false, 0L, List.of(), List.of()
        );
    }

    private static final de.mts.beyondstorage.neoforge.hsm.HsmNetworkController.TagMembershipResolver ITEM_TAG_RESOLVER =
            (canonicalItemId, normalizedTag) -> {
                if (canonicalItemId == null || normalizedTag == null || normalizedTag.isEmpty()) {
                    return false;
                }
                int pipeIdx = canonicalItemId.indexOf('|');
                String baseId = (pipeIdx >= 0) ? canonicalItemId.substring(0, pipeIdx) : canonicalItemId;
                Identifier itemId = Identifier.tryParse(baseId);
                String tagStr = normalizedTag.contains(":") ? normalizedTag : ("minecraft:" + normalizedTag);
                Identifier tagId = Identifier.tryParse(tagStr);
                if (itemId == null || tagId == null) {
                    return false;
                }
                var optHolder = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(itemId);
                if (optHolder.isEmpty()) {
                    return false;
                }
                return optHolder.get().is(net.minecraft.tags.TagKey.create(
                        net.minecraft.core.registries.Registries.ITEM, tagId));
            };

    private void syncNetworkHsmColumnIndices(ManagedNetwork managed) {
        if (managed == null) {
            return;
        }
        NetworkState state = managed.getState();
        StoragePool pool = state.getStoragePool();
        for (int i = 0; i < state.getRackCount(); i++) {
            RackState rack = state.getRackAt(i);
            NodePos rPos = this.topology.getRackPos(rack.getRackId());
            if (rPos == null) {
                continue;
            }
            int colNodeId = this.rackColumnManager.resolvePrimaryNodeIdForRack(
                    rPos.dimension(), rPos.toBlockPos().asLong());
            for (int u = 0; u < CoreConstants.RACK_UNITS; u++) {
                RackModuleSpec mod = rack.getModuleAtBaseU(u);
                if (mod == null || mod.getKind() != RackModuleKind.SERVER) {
                    continue;
                }
                for (long partId : mod.getPartitionIds()) {
                    StoragePartition part = pool.getPartition(partId);
                    if (part != null) {
                        part.setRackColumnIndex(colNodeId);
                    }
                }
            }
        }
    }

    public de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload buildTerminalStorageTreeDelta(
            long networkId,
            boolean wireless,
            int apDist,
            int apRange
    ) {
        var payload = withExclusiveBarrier(topo -> {
            ManagedNetwork managed = (networkId > 0L) ? topo.getNetwork(networkId) : null;
            var header = buildTerminalHeader(managed, wireless, apDist, apRange);
            if (managed == null) {
                return new de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload(
                        header, List.of(), List.of()
                );
            }
            List<ReachableNetworkInfo> reachableNets = this.useExplicitControlPlane
                    ? collectControlPlaneReachableNetworksLocked(
                            topo, managed, de.mts.beyondstorage.core.routing.RoutePermissions.VIEW_STOCK)
                    : List.of(new ReachableNetworkInfo(managed, true, 0));

            final class MergedVolume {
                final int volumeId;
                String name;
                byte status;
                int cacheHitRatePct;
                long tier0Used;
                long tier0Cap;
                long tier1Used;
                long tier1Cap;
                long tier2Used;
                long tier2Cap;
                long destagingItemsPerSec;
                long promotionsPerSec;
                long bypassItemsPerSec;
                int tier0HighPct;
                int tier0LowPct;
                int tier1HighPct;
                int tier1LowPct;
                int promotionHeatThreshold;
                int decayIntervalTicks;
                final List<de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload.ServerNodeView> servers =
                        new ArrayList<>();

                MergedVolume(de.mts.beyondstorage.neoforge.hsm.HsmNetworkController.HsmVolumeSnapshot vs) {
                    this.volumeId = vs.volumeId();
                    this.name = vs.name();
                    this.status = vs.status();
                    this.cacheHitRatePct = vs.cacheHitRatePct();
                    this.tier0Used = vs.tier0Used();
                    this.tier0Cap = vs.tier0Cap();
                    this.tier1Used = vs.tier1Used();
                    this.tier1Cap = vs.tier1Cap();
                    this.tier2Used = vs.tier2Used();
                    this.tier2Cap = vs.tier2Cap();
                    this.destagingItemsPerSec = vs.destagingItemsPerSec();
                    this.promotionsPerSec = vs.promotionsPerSec();
                    this.bypassItemsPerSec = vs.bypassItemsPerSec();
                    this.tier0HighPct = vs.tier0HighPct();
                    this.tier0LowPct = vs.tier0LowPct();
                    this.tier1HighPct = vs.tier1HighPct();
                    this.tier1LowPct = vs.tier1LowPct();
                    this.promotionHeatThreshold = vs.promotionHeatThreshold();
                    this.decayIntervalTicks = vs.decayIntervalTicks();
                }

                void merge(de.mts.beyondstorage.neoforge.hsm.HsmNetworkController.HsmVolumeSnapshot vs) {
                    if ((this.name == null || this.name.isBlank()) && vs.name() != null && !vs.name().isBlank()) {
                        this.name = vs.name();
                    }
                    if (vs.status() > this.status) {
                        this.status = vs.status();
                    }
                    this.tier0Used += vs.tier0Used();
                    this.tier0Cap += vs.tier0Cap();
                    this.tier1Used += vs.tier1Used();
                    this.tier1Cap += vs.tier1Cap();
                    this.tier2Used += vs.tier2Used();
                    this.tier2Cap += vs.tier2Cap();
                    this.destagingItemsPerSec += vs.destagingItemsPerSec();
                    this.promotionsPerSec += vs.promotionsPerSec();
                    this.bypassItemsPerSec += vs.bypassItemsPerSec();
                }
            }

            Map<Integer, MergedVolume> mergedVolumes = new LinkedHashMap<>();
            for (ReachableNetworkInfo rInfo : reachableNets) {
                ManagedNetwork targetNet = rInfo.network();
                syncNetworkHsmColumnIndices(targetNet);
                NetworkState targetState = targetNet.getState();
                var targetHsmCtrl = targetNet.getHsmController();
                targetHsmCtrl.syncToNetwork(targetState, this.interner, ITEM_TAG_RESOLVER);

                var volSnaps = targetHsmCtrl.buildVolumeSnapshots(targetState);
                for (var vs : volSnaps) {
                    MergedVolume mv = mergedVolumes.get(vs.volumeId());
                    if (mv == null) {
                        mv = new MergedVolume(vs);
                        mergedVolumes.put(vs.volumeId(), mv);
                    } else {
                        mv.merge(vs);
                    }
                    for (var sn : vs.servers()) {
                        mv.servers.add(buildTreeServerNodeView(topo, targetState, sn));
                    }
                }
            }

            List<de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload.VolumeView> vols =
                    new ArrayList<>(mergedVolumes.size());
            for (MergedVolume mv : mergedVolumes.values()) {
                vols.add(new de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload.VolumeView(
                        mv.volumeId,
                        mv.name,
                        mv.status,
                        mv.cacheHitRatePct,
                        computeFillPct(mv.tier0Used, mv.tier0Cap),
                        computeFillPct(mv.tier1Used, mv.tier1Cap),
                        computeFillPct(mv.tier2Used, mv.tier2Cap),
                        mv.tier0Used,
                        mv.tier0Cap,
                        mv.tier1Used,
                        mv.tier1Cap,
                        mv.tier2Used,
                        mv.tier2Cap,
                        mv.destagingItemsPerSec,
                        mv.promotionsPerSec,
                        mv.bypassItemsPerSec,
                        mv.tier0HighPct,
                        mv.tier0LowPct,
                        mv.tier1HighPct,
                        mv.tier1LowPct,
                        mv.promotionHeatThreshold,
                        mv.decayIntervalTicks,
                        mv.servers
                ));
            }
            var rawPolicies = managed.getHsmController().listPolicies();
            List<de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload.PolicyView> pols =
                    new ArrayList<>(rawPolicies.size());
            for (var p : rawPolicies) {
                pols.add(new de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload.PolicyView(
                        p.volumeId(), p.isTag(), p.targetId(), p.policyCode()));
            }
            return new de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload(header, vols, pols);
        });
        return (payload != null) ? payload : new de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload(
                new de.mts.beyondstorage.neoforge.network.terminal.TerminalHeaderSnapshot(0L, false, false, false, false, wireless, apDist, apRange, 0L),
                List.of(), List.of()
        );
    }

    private de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload.ServerNodeView buildTreeServerNodeView(
            NetworkTopologyService topo,
            NetworkState state,
            de.mts.beyondstorage.neoforge.hsm.HsmNetworkController.HsmServerNode sn
    ) {
        NodePos rPos = topo.getRackPos(sn.rackId());
        BlockPos bp = (rPos != null) ? rPos.toBlockPos() : BlockPos.ZERO;
        Direction facing = (rPos != null) ? this.worldAccess.getRackFacing(rPos) : null;
        if (facing == null) {
            facing = Direction.NORTH;
        }
        RackState rack = state.getRack(sn.rackId());
        RackModuleSpec mod = (rack != null) ? rack.getModuleAtBaseU(sn.baseU()) : null;
        int heightU = (mod != null) ? mod.getHeightU() : sn.heightU();
        String customName = (mod != null) ? mod.getCustomName() : sn.customName();
        byte mediaCode = sn.mediaCode();
        String mediaSummary = sn.mediaSummary();
        String mediaDetail = sn.mediaDetail();
        String label = null;
        if (rPos != null && this.server.isSameThread()) {
            ServerLevel rLevel = this.server.getLevel(rPos.toDimensionKey());
            if (rLevel != null && rLevel.isLoaded(bp)
                    && rLevel.getBlockEntity(bp) instanceof ServerRackBlockEntity rbe) {
                ItemStack modStack = rbe.peekModuleAt(sn.baseU());
                if (!modStack.isEmpty()) {
                    ServerHardwareComponent hw = modStack.get(ModDataComponents.SERVER_HARDWARE.get());
                    if (hw != null) {
                        if (!hw.customName().isEmpty()) {
                            customName = hw.customName();
                        }
                        HardwareLookup hwLookup = HardwareLookup.fromRegistry(rLevel.registryAccess());
                        int nvme = 0, sas = 0, sata = 0, hdd = 0;
                        for (ServerHardwareComponent.DriveRef ref : hw.drives()) {
                            var dDef = hwLookup.findByItem(ref.driveItemId()).orElse(null);
                            String ff = dDef != null ? dDef.compatibility().formFactor().orElse("") : "";
                            String iface = dDef != null ? dDef.compatibility().storageInterface().orElse("") : "";
                            byte m = de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.classifyDriveKey(
                                    ref.driveItemId().getPath(), ff, iface);
                            switch (m) {
                                case de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.MEDIA_NVME -> nvme++;
                                case de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.MEDIA_SAS -> sas++;
                                case de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.MEDIA_SATA -> sata++;
                                default -> hdd++;
                            }
                        }
                        var summary = de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.summarize(nvme, sas, sata, hdd);
                        mediaCode = summary.mediaCode();
                        mediaSummary = summary.badgeText();
                        mediaDetail = summary.detailText();
                    }
                    label = trimText(!customName.isEmpty() ? customName : modStack.getHoverName().getString(), 28);
                }
            }
        }
        if (label == null || label.isEmpty()) {
            if (!customName.isEmpty()) {
                label = trimText(customName, 28);
            } else {
                label = (mod != null)
                        ? formatServerUtilizationLabel(mod.getFrontVariant(), heightU, mod.isPulloutCapable())
                        : ("SRV #" + sn.serverModuleId());
            }
        }
        return new de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageTreeDeltaPayload.ServerNodeView(
                sn.serverModuleId(),
                sn.rackId(),
                bp,
                (byte) facing.get3DDataValue(),
                sn.baseU(),
                heightU,
                sn.volumeId(),
                sn.roleCode(),
                sn.manualOverride(),
                sn.used(),
                sn.capacity(),
                sn.partitionCount(),
                label,
                customName,
                sn.shortId(),
                mediaCode,
                mediaSummary,
                mediaDetail,
                sn.storageBwPerTick(),
                sn.currentHeatHu(),
                sn.maxHeatHu()
        );
    }

    public boolean handleTerminalHsmAction(
            long networkId,
            de.mts.beyondstorage.neoforge.network.terminal.TerminalHsmActionPayload payload
    ) {
        if (networkId <= 0L || payload == null) {
            return false;
        }
        Boolean changed = withExclusiveBarrier(topo -> {
            ManagedNetwork managed = topo.getNetwork(networkId);
            if (managed == null) {
                return false;
            }
            syncNetworkHsmColumnIndices(managed);
            boolean didChange = managed.getHsmController().handleAction(
                    payload.action(),
                    payload.volumeId(),
                    payload.serverModuleId(),
                    payload.roleOrFieldCode(),
                    payload.paramA(),
                    payload.paramB(),
                    payload.text(),
                    managed.getState(),
                    this.interner,
                    ITEM_TAG_RESOLVER
            );
            if (didChange) {
                this.savedData.setDirty();
            }
            return didChange;
        });
        return Boolean.TRUE.equals(changed);
    }

    public int handleTerminalBulkHsmAssign(
            long networkId,
            de.mts.beyondstorage.neoforge.network.terminal.BulkAssignStorageTierPayload payload
    ) {
        if (networkId <= 0L || payload == null) {
            return 0;
        }
        Integer changed = withExclusiveBarrier(topo -> {
            ManagedNetwork managed = topo.getNetwork(networkId);
            if (managed == null) {
                return 0;
            }
            syncNetworkHsmColumnIndices(managed);
            int count = managed.getHsmController().bulkAssignServers(
                    payload.serverModuleIds(),
                    payload.appliesRole(),
                    payload.roleCode(),
                    payload.appliesVolume(),
                    payload.targetVolumeId(),
                    managed.getState(),
                    this.interner,
                    ITEM_TAG_RESOLVER
            );
            if (count > 0) {
                this.savedData.setDirty();
            }
            return count;
        });
        return (changed != null) ? changed : 0;
    }

    public de.mts.beyondstorage.neoforge.network.terminal.TerminalRecipesDeltaPayload buildTerminalRecipesDelta(
            long networkId,
            boolean wireless,
            int apDist,
            int apRange
    ) {
        if (networkId > 0L && (this.allRecipesDirty || isNetworkRecipesDirty(networkId))) {
            triggerRecipeSync(networkId);
        }
        var payload = withExclusiveBarrier(topo -> {
            ManagedNetwork managed = (networkId > 0L) ? topo.getNetwork(networkId) : null;
            var header = buildTerminalHeader(managed, wireless, apDist, apRange);
            if (managed == null) {
                return new de.mts.beyondstorage.neoforge.network.terminal.TerminalRecipesDeltaPayload(header, List.of());
            }
            NetworkState state = managed.getState();
            var research = state.getResearchManager();
            int maxRecipes = de.mts.beyondstorage.neoforge.network.terminal.TerminalRecipesDeltaPayload.MAX_RECIPES;
            List<de.mts.beyondstorage.neoforge.network.terminal.TerminalRecipesDeltaPayload.RecipeView> views =
                    new ArrayList<>();
            state.getRecipeTable().forEachRecipe(entry -> {
                if (views.size() >= maxRecipes) {
                    return;
                }
                long outKey = entry.getOutputKey();
                Identifier outId = resolveResourceIdentifier(outKey);
                byte outKind = ResourceKey.kindOf(outKey);
                byte execKind;
                int stage = 0;
                int baseCores = entry.getBaseCores();
                int coresReq = baseCores;
                long effFe = entry.getBaseFeCost();
                String sourceLabel;

                if (entry.getKernelId() == 0 && entry.getExternalGateId() == 0L) {
                    execKind = de.mts.beyondstorage.core.crafting.NodeExecutionKind.VIRTUAL_SYSTEMIC;
                    sourceLabel = "Systemic";
                } else if (entry.getKernelId() > 0 && research.isRecipeVirtualizableNow(entry.getKernelId(), entry.getRecipeId())) {
                    execKind = de.mts.beyondstorage.core.crafting.NodeExecutionKind.VIRTUAL_EMULATED;
                    var kernel = research.getKernelSpec(entry.getKernelId());
                    if (kernel != null) {
                        stage = kernel.getResearchTier();
                        coresReq = de.mts.beyondstorage.core.research.ComplexityCalculator.calculateExponentialCpuCores(
                                baseCores, kernel.getAbstractComplexityLevel(), kernel.cpuCoreExponentBps()
                        );
                        effFe = de.mts.beyondstorage.core.research.ComplexityCalculator.calculateVirtualizedFeCost(
                                entry.getBaseFeCost(), kernel.getFeMultiplierBps()
                        );
                    }
                    Identifier stId = topo.getStationIdForKernel(entry.getKernelId());
                    sourceLabel = (stId != null) ? ResearchStationBridge.formatDisplayName(stId) : ("Kernel #" + entry.getKernelId());
                } else {
                    execKind = de.mts.beyondstorage.core.crafting.NodeExecutionKind.EXTERNAL_GATE;
                    if (entry.getKernelId() > 0) {
                        var kernel = research.getKernelSpec(entry.getKernelId());
                        stage = (kernel != null) ? kernel.getResearchTier() : 0;
                    }
                    long gateId = entry.getExternalGateId();
                    NodePos gPos = (gateId > 0L) ? topo.getGatePos(gateId) : null;
                    if (gPos != null) {
                        sourceLabel = (entry.getKernelId() == 0 ? "Pattern " : "Gate ")
                                + gPos.x() + "," + gPos.y() + "," + gPos.z();
                    } else if (gateId > 0L) {
                        sourceLabel = "Gate #" + gateId;
                    } else {
                        Identifier stId = (entry.getKernelId() > 0)
                                ? topo.getStationIdForKernel(entry.getKernelId())
                                : null;
                        sourceLabel = formatUnboundMachineSourceLabel(stId, entry.getKernelId());
                    }
                }
                views.add(new de.mts.beyondstorage.neoforge.network.terminal.TerminalRecipesDeltaPayload.RecipeView(
                        entry.getRecipeId(),
                        outKey,
                        outId,
                        outKind,
                        entry.getOutputAmount(),
                        execKind,
                        stage,
                        coresReq,
                        baseCores,
                        effFe,
                        sourceLabel
                ));
            });
            views.sort(Comparator.comparing((de.mts.beyondstorage.neoforge.network.terminal.TerminalRecipesDeltaPayload.RecipeView r) ->
                    r.outputId().toString()).thenComparingInt(
                    de.mts.beyondstorage.neoforge.network.terminal.TerminalRecipesDeltaPayload.RecipeView::recipeId));
            return new de.mts.beyondstorage.neoforge.network.terminal.TerminalRecipesDeltaPayload(header, views);
        });
        return (payload != null) ? payload : new de.mts.beyondstorage.neoforge.network.terminal.TerminalRecipesDeltaPayload(
                new de.mts.beyondstorage.neoforge.network.terminal.TerminalHeaderSnapshot(0L, false, false, false, false, wireless, apDist, apRange, 0L),
                List.of()
        );
    }

    public de.mts.beyondstorage.neoforge.network.terminal.@Nullable TerminalPlanPreviewPayload buildTerminalPlanPreview(
            long networkId,
            long requestId
    ) {
        if (requestId <= 0L) {
            return null;
        }
        PlanRequestSnapshot snap = this.craftingPlanCoordinator.getSnapshot(requestId);
        if (snap == null) {
            return null;
        }
        return withExclusiveBarrier(topo -> {
            ManagedNetwork managed = topo.getNetwork(networkId);
            boolean powered = managed != null && managed.getState().getPowerGrid().isPowered();
            long freeRamMb = managed != null ? managed.getState().getComputePool().getFreeRamMb() : 0L;

            byte stateCode;
            if (!snap.ready() && !snap.failed()) {
                stateCode = de.mts.beyondstorage.neoforge.network.terminal.TerminalPlanPreviewPayload.STATE_COMPILING;
            } else if (snap.failed()) {
                stateCode = de.mts.beyondstorage.neoforge.network.terminal.TerminalPlanPreviewPayload.STATE_FAILED;
            } else {
                stateCode = de.mts.beyondstorage.neoforge.network.terminal.TerminalPlanPreviewPayload.STATE_READY;
            }

            CompiledCraftingPlan plan = snap.plan();
            byte validity = de.mts.beyondstorage.core.crafting.PlanValidity.VALID;
            List<de.mts.beyondstorage.neoforge.network.terminal.TerminalPlanPreviewPayload.PlanMaterialLine> mats =
                    new ArrayList<>();
            if (plan != null) {
                if (managed != null && plan.getCompileStatus() == CompileStatus.OK) {
                    validity = de.mts.beyondstorage.core.crafting.PinnedPlanCache.validate(
                            plan, managed.getState().getRecipeTable(), managed.getState().getResearchManager()
                    );
                }
                int rawCount = plan.getRawInputCount();
                for (int i = 0; i < rawCount; i++) {
                    long key = plan.getRawInputKey(i);
                    long req = plan.getRawInputRequired(i);
                    long miss = plan.getRawInputMissing(i);
                    long avail = Math.max(0L, req - miss);
                    mats.add(new de.mts.beyondstorage.neoforge.network.terminal.TerminalPlanPreviewPayload.PlanMaterialLine(
                            resolveResourceIdentifier(key),
                            ResourceKey.kindOf(key),
                            req,
                            avail,
                            miss
                    ));
                }
                mats.sort(Comparator.comparing((de.mts.beyondstorage.neoforge.network.terminal.TerminalPlanPreviewPayload.PlanMaterialLine m) ->
                        m.missing() > 0L ? 0 : 1)
                        .thenComparing(Comparator.comparingLong(
                                de.mts.beyondstorage.neoforge.network.terminal.TerminalPlanPreviewPayload.PlanMaterialLine::missing).reversed())
                        .thenComparing(m -> m.resourceId().toString()));
            }

            return new de.mts.beyondstorage.neoforge.network.terminal.TerminalPlanPreviewPayload(
                    snap.requestId(),
                    stateCode,
                    snap.totalNodeCount(),
                    Math.max(1, snap.totalNodeCount()),
                    snap.compiledFromPin(),
                    snap.compileStatus(),
                    validity,
                    snap.targetKey(),
                    resolveResourceIdentifier(snap.targetKey()),
                    ResourceKey.kindOf(snap.targetKey()),
                    snap.targetAmount(),
                    snap.totalRamMb(),
                    freeRamMb,
                    powered,
                    snap.peakCoresRequired(),
                    snap.totalFeCost(),
                    snap.estimatedTotalTicks(),
                    snap.virtualNodeCount(),
                    snap.externalNodeCount(),
                    mats
            );
        });
    }

    private static RackTelemetryPayload buildOfflineRackPayload(
            BlockPos blockPos,
            long localRackId,
            ServerRackBlockEntity.LocalModuleAccessor localModules
    ) {
        List<RackModuleUiEntry> modules = new ArrayList<>();
        int mask = 0;
        for (int baseU = 0; baseU < CoreConstants.RACK_UNITS; baseU++) {
            ItemStack stack = localModules.getStackAtBaseU(baseU);
            int height = localModules.getHeightAtBaseU(baseU);
            if (!stack.isEmpty() && height > 0) {
                mask |= RackState.spanMask(baseU, height);
                ServerHardwareComponent hw = stack.get(ModDataComponents.SERVER_HARDWARE.get());
                String name = (hw != null && !hw.customName().isEmpty())
                        ? hw.customName()
                        : stack.getHoverName().getString();
                modules.add(new RackModuleUiEntry(
                        baseU, height, RackModuleKind.SERVER, ServerFrontVariant.NONE,
                        UiTokens.STATUS_CODE_OFF, "MOD", trimText(name, 28), height + "U",
                        0, 0, 0, 0, 0, 0, 0, 0, 0, 0L, 0, 0L, 0, 0, 0, 0L, 0L, 0L, 0L, 0L
                ));
            }
        }
        return new RackTelemetryPayload(
                blockPos, 0L, localRackId, false, mask, false, false,
                0, 0, 0, 0, 0, false, CoolingMode.OFF, 100, modules,
                0, 0, 0, 0, 0, 0, 0L, 0L, 0L, 0L, 0L, 0L, false, 0L, 0L, 0L, 0L, 0L
        );
    }

    private static RackModuleUiEntry buildModuleUiEntry(
            int baseU,
            RackModuleSpec spec,
            ItemStack stack,
            StoragePool pool,
            boolean powered,
            boolean throttled,
            boolean hasPortDeficit,
            boolean upsDischarging,
            long netUpsStoredFe,
            long netUpsCapFe,
            HardwareLookup lookup,
            ScalingSnapshot scaling
    ) {
        byte kind = spec.getKind();
        byte frontVariant = spec.getFrontVariant();
        ServerHardwareComponent hwForName = !stack.isEmpty()
                ? stack.get(ModDataComponents.SERVER_HARDWARE.get())
                : null;
        String displayName;
        if (hwForName != null && !hwForName.customName().isEmpty()) {
            displayName = trimText(hwForName.customName(), 28);
        } else if (!spec.getCustomName().isEmpty()) {
            displayName = trimText(spec.getCustomName(), 28);
        } else if (!stack.isEmpty()) {
            displayName = trimText(stack.getHoverName().getString(), 28);
        } else {
            displayName = defaultNameForKind(kind, spec.getHeightU());
        }

        int currentHeat = spec.getIdleHeatHu();
        int maxHeat = spec.getMaxHeatHu();
        int coolingCap = spec.getCoolingCapacityHu();
        int portsProvided = spec.getPortsProvided();
        int portsUsedOrConsumed = spec.getPortsConsumed();
        int bw = spec.getBandwidthPerTick();

        ComputeProfile cp = spec.getComputeProfile();
        int cores = cp.getHighClockCores() + cp.getManyCoreCores();
        int clockMhz = 0;
        long ramMb = cp.getRamMb();
        int gpuBatch = cp.getGpuBatchFactor();
        long gpuGcu = cp.getGpuGcuPerSec();

        int activeDriveBays = 0;
        int maxDriveBays = 0;
        long driveUsed = 0L;
        long driveCap = 0L;

        long upsStored = 0L;
        long upsCap = spec.getEnergyCapacityFe();
        long upsIo = spec.getEnergyIoPerTick();

        if (kind == RackModuleKind.SERVER) {
            long[] partIds = spec.getPartitionIds();
            activeDriveBays = partIds.length;
            maxDriveBays = partIds.length;
            for (long pid : partIds) {
                StoragePartition part = pool.getPartition(pid);
                if (part != null) {
                    currentHeat += part.getCurrentHeatHu();
                    maxHeat += part.getMaxHeatHu();
                    driveUsed += part.getUsedAmount();
                    driveCap += part.getCapacity();
                }
            }
            if (!stack.isEmpty()) {
                ServerHardwareComponent hw = stack.get(ModDataComponents.SERVER_HARDWARE.get());
                if (hw != null) {
                    HardwareValidationResult res = HardwareProfileValidator.validate(hw, lookup, scaling);
                    if (res.valid()) {
                        ResolvedServerProfile prof = res.profile().orElseThrow();
                        maxDriveBays = prof.effectiveDriveBays();
                        activeDriveBays = prof.usedDriveBays();
                    }
                    clockMhz = resolveBestClockMhz(hw, lookup);
                }
            }
            if (clockMhz == 0) {
                int step = cp.getHighClockStepTicks() > 0 ? cp.getHighClockStepTicks() : cp.getManyCoreStepTicks();
                if (step > 0) {
                    clockMhz = Math.max(100, CoreConstants.STEP_COST_MHZ_TICKS / step);
                }
            }
        } else if (kind == RackModuleKind.POWER && upsCap > 0L) {
            if (netUpsCapFe > 0L) {
                upsStored = (long) Math.min(upsCap, Math.floor((double) netUpsStoredFe * ((double) upsCap / (double) netUpsCapFe)));
            } else if (!stack.isEmpty()) {
                Long saved = stack.get(ModDataComponents.ENERGY_STORED.get());
                upsStored = (saved == null) ? 0L : Math.min(upsCap, Math.max(0L, saved));
            }
        }

        int driveFillPercent = (driveCap > 0L)
                ? (int) Math.clamp(Math.round(((double) driveUsed / (double) driveCap) * 100.0), 0L, 100L)
                : 0;

        boolean creativePower = (kind == RackModuleKind.POWER && spec.isCreativePower());
        String typeTag = resolveTypeTag(kind, stack);
        byte statusColor = creativePower
                ? UiTokens.STATUS_CODE_VIOLET
                : resolveModuleStatus(kind, powered, throttled, hasPortDeficit, upsDischarging, coolingCap, upsStored);
        String shortMetric = creativePower
                ? "∞ FE/t"
                : formatShortMetric(
                        kind, spec.getHeightU(), cores, ramMb, driveFillPercent, activeDriveBays,
                        portsProvided, bw, coolingCap, powered, upsStored, upsCap
                );

        return new RackModuleUiEntry(
                baseU,
                spec.getHeightU(),
                kind,
                frontVariant,
                statusColor,
                typeTag,
                displayName,
                shortMetric,
                spec.getFePerTick(),
                currentHeat,
                maxHeat,
                coolingCap,
                portsProvided,
                portsUsedOrConsumed,
                bw,
                cores,
                clockMhz,
                ramMb,
                gpuBatch,
                gpuGcu,
                activeDriveBays,
                maxDriveBays,
                driveFillPercent,
                driveUsed,
                driveCap,
                upsStored,
                upsCap,
                upsIo,
                creativePower
        );
    }

    private static int resolveBestClockMhz(ServerHardwareComponent hw, HardwareLookup lookup) {
        int best = 0;
        for (ServerHardwareComponent.InstalledBlade entry : hw.cpuOrBladeIds()) {
            if (entry.bladeHardware().isPresent()) {
                for (Identifier cpuId : entry.bladeHardware().get().cpuIds()) {
                    best = Math.max(best, lookupClockMhz(cpuId, lookup));
                }
            } else {
                best = Math.max(best, lookupClockMhz(entry.itemId(), lookup));
            }
        }
        return best;
    }

    private static int lookupClockMhz(Identifier cpuId, HardwareLookup lookup) {
        return lookup.findByItem(cpuId)
                .map(HardwareDefinition::stats)
                .map(HardwareDefinition.Stats::clockMhz)
                .orElse(0);
    }

    private static String resolveTypeTag(byte kind, ItemStack stack) {
        return switch (kind) {
            case RackModuleKind.SERVER -> "SRV";
            case RackModuleKind.SWITCH -> {
                if (!stack.isEmpty()) {
                    String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
                    if (path.startsWith("switch_b")) {
                        yield "SW-B";
                    }
                }
                yield "SW-A";
            }
            case RackModuleKind.ROUTER -> "RTR";
            case RackModuleKind.TERMINAL -> "KVM";
            case RackModuleKind.COOLING -> "CLG";
            case RackModuleKind.POWER -> "UPS";
            default -> "MOD";
        };
    }

    private static byte resolveModuleStatus(
            byte kind,
            boolean powered,
            boolean throttled,
            boolean hasPortDeficit,
            boolean upsDischarging,
            int coolingCap,
            long upsStored
    ) {
        if (!powered) {
            return (kind == RackModuleKind.POWER && upsStored > 0L)
                    ? UiTokens.STATUS_CODE_AMBER
                    : UiTokens.STATUS_CODE_CRIMSON;
        }
        if (throttled && kind == RackModuleKind.SERVER) {
            return UiTokens.STATUS_CODE_CRIMSON;
        }
        if (kind == RackModuleKind.SWITCH && hasPortDeficit) {
            return UiTokens.STATUS_CODE_CRIMSON;
        }
        if (kind == RackModuleKind.POWER) {
            return upsDischarging ? UiTokens.STATUS_CODE_AMBER : UiTokens.STATUS_CODE_EMERALD;
        }
        if (kind == RackModuleKind.COOLING) {
            return (coolingCap > 0) ? UiTokens.STATUS_CODE_CYAN : UiTokens.STATUS_CODE_OFF;
        }
        if (kind == RackModuleKind.ROUTER) {
            return UiTokens.STATUS_CODE_EMERALD;
        }
        if (kind == RackModuleKind.TERMINAL) {
            return hasPortDeficit ? UiTokens.STATUS_CODE_CRIMSON : UiTokens.STATUS_CODE_CYAN;
        }
        return UiTokens.STATUS_CODE_CYAN;
    }

    private static String formatShortMetric(
            byte kind,
            int heightU,
            int cores,
            long ramMb,
            int driveFillPercent,
            int activeDriveBays,
            int portsProvided,
            int bw,
            int coolingCap,
            boolean powered,
            long upsStored,
            long upsCap
    ) {
        return switch (kind) {
            case RackModuleKind.SERVER -> {
                if (heightU == 1 && activeDriveBays > 0 && cores == 0) {
                    yield "1U · " + activeDriveBays + "D " + driveFillPercent + "%";
                }
                StringBuilder sb = new StringBuilder();
                sb.append(heightU).append('U');
                if (cores > 0) {
                    sb.append(" · ").append(cores).append('C');
                }
                if (ramMb > 0L) {
                    sb.append(" · ").append(UiNumberFormatter.formatRamMb(ramMb));
                }
                yield sb.toString();
            }
            case RackModuleKind.SWITCH -> portsProvided + "P · " + UiNumberFormatter.formatCompact(bw) + " BW/t";
            case RackModuleKind.COOLING -> powered ? "-" + coolingCap + " HU" : "0 HU";
            case RackModuleKind.POWER -> UiNumberFormatter.formatFeShortPair(upsStored, upsCap);
            case RackModuleKind.ROUTER -> "SUBNET";
            case RackModuleKind.TERMINAL -> "1P · KVM";
            default -> heightU + "U";
        };
    }

    private static String defaultNameForKind(byte kind, int heightU) {
        return switch (kind) {
            case RackModuleKind.SERVER -> "Server " + heightU + "U";
            case RackModuleKind.SWITCH -> "Switch";
            case RackModuleKind.ROUTER -> "Router Module";
            case RackModuleKind.TERMINAL -> "Rack KVM Terminal";
            case RackModuleKind.COOLING -> "Cooling " + heightU + "U";
            case RackModuleKind.POWER -> "UPS " + heightU + "U";
            default -> "Module " + heightU + "U";
        };
    }

    private static String trimText(String text, int maxLen) {
        return (text.length() <= maxLen) ? text : text.substring(0, maxLen - 1) + "…";
    }

    private void rebuildTickSnapshot() {
        List<ManagedNetwork> list = new ArrayList<>(this.topology.getAllNetworks());
        list.sort(Comparator.comparingLong(ManagedNetwork::getNetworkId));
        this.tickSnapshotNetworks = list.toArray(new ManagedNetwork[0]);
    }

    private void syncRackBlockEntityBinding(NodePos pos, long rackId, long networkId, boolean anchorHost) {
        if (rackId == 0L && networkId == 0L) {
            removeRackControlPlaneDevices(pos);
        }
        ServerLevel level = this.server.getLevel(pos.toDimensionKey());
        if (level == null || !level.isLoaded(pos.toBlockPos())) {
            return;
        }
        BlockEntity be = level.getBlockEntity(pos.toBlockPos());
        if (be instanceof ServerRackBlockEntity rackBe) {
            rackBe.applyNetworkBinding(networkId, rackId, anchorHost);
        }
    }

    /**
     * {@link TopologyGraphAccess} backed by live {@link ServerLevel} chunks with seamless fallback
     * to persisted {@link NetworkTopologyService} state for unloaded chunks.
     */
    public static final class ServerCableConductorAccess
            implements de.mts.beyondstorage.neoforge.cabling.CableConductorGraphAccess {
        private final MinecraftServer server;

        ServerCableConductorAccess(MinecraftServer server) {
            this.server = server;
        }

        @Override
        public de.mts.beyondstorage.core.cabling.@Nullable CableBundleNode getTrayBundleAt(NodePos pos) {
            ServerLevel level = this.server.getLevel(pos.toDimensionKey());
            if (level == null || !level.isLoaded(pos.toBlockPos())) {
                return null;
            }
            return level.getBlockEntity(pos.toBlockPos())
                    instanceof de.mts.beyondstorage.neoforge.cabling.CableTrayBlockEntity tray
                    ? tray.getBundleNode()
                    : null;
        }

        @Override
        public boolean isTraySideDisconnected(NodePos pos, int dir) {
            ServerLevel level = this.server.getLevel(pos.toDimensionKey());
            if (level == null || !level.isLoaded(pos.toBlockPos())) {
                return true;
            }
            return level.getBlockEntity(pos.toBlockPos())
                    instanceof de.mts.beyondstorage.neoforge.cabling.CableTrayBlockEntity tray
                    && tray.isSideDisconnected(Direction.from3DDataValue(dir));
        }

        @Override
        public short getStandaloneCablePaletteAt(NodePos pos) {
            ServerLevel level = this.server.getLevel(pos.toDimensionKey());
            if (level == null || !level.isLoaded(pos.toBlockPos())) {
                return de.mts.beyondstorage.core.cabling.CablePalette.EMPTY_PALETTE_ID;
            }
            return level.getBlockEntity(pos.toBlockPos())
                    instanceof de.mts.beyondstorage.neoforge.cabling.StandaloneCableBlockEntity sc
                    ? sc.getPaletteId()
                    : de.mts.beyondstorage.core.cabling.CablePalette.EMPTY_PALETTE_ID;
        }

        @Override
        public boolean isStandaloneSideDisconnected(NodePos pos, int dir) {
            ServerLevel level = this.server.getLevel(pos.toDimensionKey());
            if (level == null || !level.isLoaded(pos.toBlockPos())) {
                return true;
            }
            return level.getBlockEntity(pos.toBlockPos())
                    instanceof de.mts.beyondstorage.neoforge.cabling.StandaloneCableBlockEntity sc
                    && sc.isSideDisconnected(Direction.from3DDataValue(dir));
        }

        @Override
        public @Nullable NodePos getCoolingTowerCoupledRackPos(NodePos towerPos) {
            ServerLevel level = this.server.getLevel(towerPos.toDimensionKey());
            if (level == null || !level.isLoaded(towerPos.toBlockPos())) {
                return null;
            }
            BlockPos bp = towerPos.toBlockPos();
            BlockState state = level.getBlockState(bp);
            if (!(state.getBlock() instanceof CoolingTowerBlock)) {
                return null;
            }
            Direction facing = state.getValue(CoolingTowerBlock.FACING);
            BlockPos candidate = bp.relative(facing);
            if (level.isLoaded(candidate) && level.getBlockState(candidate).getBlock() instanceof ServerRackBlock) {
                return NodePos.of(level.dimension(), candidate);
            }
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos nb = bp.relative(dir);
                if (level.isLoaded(nb)) {
                    BlockState nbState = level.getBlockState(nb);
                    if (nbState.getBlock() instanceof ServerRackBlock
                            && nb.relative(nbState.getValue(ServerRackBlock.FACING).getOpposite()).equals(bp)) {
                        return NodePos.of(level.dimension(), nb);
                    }
                }
            }
            return null;
        }
    }

    public static final class ServerTopologyAccess implements TopologyGraphAccess {
        private final MinecraftServer server;
        private final NetworkTopologyService topology;
        private final de.mts.beyondstorage.neoforge.cabling.@Nullable CableConductorGraphAccess conductors;
        private final java.util.function.@Nullable BooleanSupplier explicitControlPlaneMode;

        ServerTopologyAccess(MinecraftServer server, NetworkTopologyService topology) {
            this(server, topology, null, null);
        }

        ServerTopologyAccess(
                MinecraftServer server,
                NetworkTopologyService topology,
                de.mts.beyondstorage.neoforge.cabling.@Nullable CableConductorGraphAccess conductors
        ) {
            this(server, topology, conductors, null);
        }

        ServerTopologyAccess(
                MinecraftServer server,
                NetworkTopologyService topology,
                de.mts.beyondstorage.neoforge.cabling.@Nullable CableConductorGraphAccess conductors,
                java.util.function.@Nullable BooleanSupplier explicitControlPlaneMode
        ) {
            this.server = server;
            this.topology = topology;
            this.conductors = conductors;
            this.explicitControlPlaneMode = explicitControlPlaneMode;
        }

        @Override
        public boolean isNetworkNode(NodePos pos) {
            ServerLevel level = this.server.getLevel(pos.toDimensionKey());
            if (level == null || !level.isLoaded(pos.toBlockPos())) {
                return this.topology.getNetworkAt(pos) != null;
            }
            return level.getBlockState(pos.toBlockPos()).is(ModTags.Blocks.NETWORK_NODES);
        }

        @Override
        public boolean isServerRack(NodePos pos) {
            ServerLevel level = this.server.getLevel(pos.toDimensionKey());
            if (level == null || !level.isLoaded(pos.toBlockPos())) {
                return this.topology.getRackIdAt(pos) != null;
            }
            return level.getBlockState(pos.toBlockPos()).is(ModBlocks.SERVER_RACK.get());
        }

        @Override
        public @Nullable Direction getRackFacing(NodePos pos) {
            ServerLevel level = this.server.getLevel(pos.toDimensionKey());
            if (level == null || !level.isLoaded(pos.toBlockPos())) {
                return null;
            }
            BlockState state = level.getBlockState(pos.toBlockPos());
            return (state.getBlock() instanceof ServerRackBlock) ? state.getValue(ServerRackBlock.FACING) : null;
        }

        @Override
        public boolean rackHasCoolingTower(NodePos pos) {
            ServerLevel level = this.server.getLevel(pos.toDimensionKey());
            if (level != null && level.isLoaded(pos.toBlockPos())) {
                BlockState rackState = level.getBlockState(pos.toBlockPos());
                if (rackState.getBlock() instanceof ServerRackBlock) {
                    Direction backDir = rackState.getValue(ServerRackBlock.FACING).getOpposite();
                    BlockPos backPos = pos.toBlockPos().relative(backDir);
                    if (level.isLoaded(backPos)) {
                        BlockState backState = level.getBlockState(backPos);
                        if (backState.getBlock() instanceof de.mts.beyondstorage.neoforge.block.CoolingTowerBlock) {
                            return true;
                        }
                        return false;
                    }
                }
            }
            ManagedNetwork net = this.topology.getNetworkAt(pos);
            Long rackId = this.topology.getRackIdAt(pos);
            if (net != null && rackId != null) {
                RackState rack = net.getState().getRack(rackId);
                return rack != null && rack.hasCoolingTower();
            }
            return false;
        }

        @Override
        public @Nullable Direction getGateFacing(NodePos pos) {
            ServerLevel level = this.server.getLevel(pos.toDimensionKey());
            if (level != null && level.isLoaded(pos.toBlockPos())) {
                BlockState state = level.getBlockState(pos.toBlockPos());
                return (state.getBlock() instanceof MachineGateBlock) ? state.getValue(MachineGateBlock.FACING) : null;
            }
            NetworkTopologyService.GateNodeMeta meta = this.topology.getGateMetaAt(pos);
            return (meta != null) ? meta.facing() : null;
        }

        @Override
        public boolean hasGateOnSide(NodePos pos, Direction side) {
            ServerLevel level = this.server.getLevel(pos.toDimensionKey());
            if (level != null && level.isLoaded(pos.toBlockPos())) {
                BlockEntity be = level.getBlockEntity(pos.toBlockPos());
                if (be instanceof NetworkCableBlockEntity cableBe) {
                    return cableBe.hasAttachment(side);
                }
                BlockState state = level.getBlockState(pos.toBlockPos());
                if (state.getBlock() instanceof MachineGateBlock) {
                    return state.getValue(MachineGateBlock.FACING) == side;
                }
                return false;
            }
            return this.topology.getGateMetaAt(pos, side) != null;
        }

        @Override
        public void forEachBridgedNetworkNeighbor(NodePos pos, Consumer<NodePos> consumer) {
            if (this.explicitControlPlaneMode != null && this.explicitControlPlaneMode.getAsBoolean()) {
                return;
            }
            if (this.conductors != null) {
                de.mts.beyondstorage.neoforge.cabling.CableNetworkBridgeTracer
                        .traceBridgedNetworkNeighbors(pos, this, this.conductors, consumer);
            }
        }
    }
}
