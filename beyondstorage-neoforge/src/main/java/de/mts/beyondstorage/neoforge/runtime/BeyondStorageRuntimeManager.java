package de.mts.beyondstorage.neoforge.runtime;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.compute.ComputeProfile;
import de.mts.beyondstorage.core.concurrency.BridgeCommandRingBuffer;
import de.mts.beyondstorage.core.concurrency.BridgeOpCode;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.network.PowerGridState;
import de.mts.beyondstorage.core.rack.CoolingMode;
import de.mts.beyondstorage.core.rack.RackModuleKind;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.core.resource.ResourceKeyInterner;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.block.CoolingTowerBlock;
import de.mts.beyondstorage.neoforge.block.CoolingTowerMode;
import de.mts.beyondstorage.neoforge.block.ServerRackBlock;
import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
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
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Per-{@link MinecraftServer} off-thread simulation bridge managing:
 * <ul>
 *     <li>Overworld {@link BeyondStorageSavedData} loading and flushing</li>
 *     <li>Global {@link ResourceKeyInterner} and offloaded {@link StoragePartition} registry</li>
 *     <li>{@link NetworkTopologyService} merge/split/failover graph operations</li>
 *     <li>Dedicated {@code BeyondStorage-Worker} daemon thread coupled via lock-free
 *         {@link BridgeCommandRingBuffer}s with zero {@code join()} during normal server ticks</li>
 * </ul>
 */
public final class BeyondStorageRuntimeManager {
    public static final int RING_BUFFER_CAPACITY = 4096;
    private static final long BARRIER_TIMEOUT_MS = 2_000L;
    private static final long SHUTDOWN_JOIN_MS = 3_000L;
    private static final String COOLANT_CANONICAL_ID = "beyondstorage:dielectric_coolant";

    private static volatile @Nullable BeyondStorageRuntimeManager ACTIVE;

    private final MinecraftServer server;
    private final BeyondStorageSavedData savedData;
    private final ResourceKeyInterner interner = new ResourceKeyInterner();
    private final NetworkTopologyService topology = new NetworkTopologyService();
    private final BridgeCommandRingBuffer mainToWorker = new BridgeCommandRingBuffer(RING_BUFFER_CAPACITY);
    private final BridgeCommandRingBuffer workerToMain = new BridgeCommandRingBuffer(RING_BUFFER_CAPACITY);
    private final ReentrantLock simulationLock = new ReentrantLock();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final ServerTopologyAccess worldAccess;

    private volatile long serverTickCounter;
    private volatile long dielectricCoolantKey;
    private volatile @Nullable ManagedNetwork[] tickSnapshotNetworks = new ManagedNetwork[0];
    private @Nullable Thread workerThread;

    private BeyondStorageRuntimeManager(MinecraftServer server, BeyondStorageSavedData savedData) {
        this.server = server;
        this.savedData = savedData;
        this.worldAccess = new ServerTopologyAccess(server, this.topology);
        this.topology.setRackBindingCallback(this::syncRackBlockEntityBinding);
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
        this.savedData.restoreInterner(this.interner);
        this.dielectricCoolantKey = this.interner.intern(ResourceKind.FLUID, COOLANT_CANONICAL_ID);
        this.topology.setDielectricCoolantKey(this.dielectricCoolantKey);

        this.topology.restoreIdGenerators(
                this.savedData.getNextNetworkId(),
                this.savedData.getNextRackId(),
                this.savedData.getNextPartitionId(),
                this.savedData.getNextModuleId()
        );

        Map<Long, StoragePartition> restoredPartitions = this.savedData.restorePartitions();
        for (StoragePartition p : restoredPartitions.values()) {
            this.topology.registerPartition(p);
        }

        for (BeyondStorageSavedData.NetworkRecord rec : this.savedData.getNetworks()) {
            this.topology.restoreNetwork(rec);
        }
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

    private void shutdown() {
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
        flushToSavedData();
        this.workerThread = null;
        BeyondStorageMod.LOGGER.info("Beyond Storage runtime stopped and flushed.");
    }

    /**
     * Non-blocking main-thread tick bridge: enqueues light FE/tick signals, wakes the worker,
     * and drains ready outbound events without ever waiting/joining on the worker thread.
     */
    private void tickMainThread() {
        long tick = ++this.serverTickCounter;
        ManagedNetwork[] snapshot = this.tickSnapshotNetworks;
        boolean offeredAny = false;
        for (ManagedNetwork net : snapshot) {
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
    }

    private void handleOutboundEvent(byte opCode, long networkId, long arg0, long arg1, long arg2, int flags) {
        if (opCode == BridgeOpCode.NETWORK_SNAPSHOT_DIRTY) {
            this.savedData.setDirty();
            if (flags == 1) {
                updateCoolingTowerBlockState(arg0, (byte) arg1);
            }
            syncNetworkRackRenderStates(networkId);
        }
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
                                managed, rack, rackBe.exportItemIdsByBaseU(), rackBe.exportHeightsByBaseU()
                        );
                rackBe.setRenderStateFromRuntime(nextState);
            }
        } finally {
            this.simulationLock.unlock();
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
        if (opCode != BridgeOpCode.SET_POWER_INPUT || flags != 1) {
            return;
        }
        ManagedNetwork managed = this.topology.getNetwork(networkId);
        if (managed == null) {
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
        state.tick(arg0, arg1, this.workerToMain);
        managed.refreshCachedPowerHints();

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
        try {
            drainInboundCommandsOnWorker();
            T result = action.apply(this.topology);
            rebuildTickSnapshot();
            this.savedData.setDirty();
            return result;
        } finally {
            this.simulationLock.unlock();
        }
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

    public ServerTopologyAccess getWorldAccess() {
        return this.worldAccess;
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
            List<BeyondStorageSavedData.InternedKeyRecord> keys = BeyondStorageSavedData.exportInterner(this.interner);
            List<BeyondStorageSavedData.PartitionRecord> partitions =
                    BeyondStorageSavedData.exportPartitions(this.topology.getGlobalPartitions());

            List<ManagedNetwork> sortedNets = new ArrayList<>(this.topology.getAllNetworks());
            sortedNets.sort(Comparator.comparingLong(ManagedNetwork::getNetworkId));

            List<BeyondStorageSavedData.NetworkRecord> netRecords = new ArrayList<>(sortedNets.size());
            for (ManagedNetwork managed : sortedNets) {
                NetworkState state = managed.getState();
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

                netRecords.add(new BeyondStorageSavedData.NetworkRecord(
                        state.getNetworkId(),
                        state.getAnchorRackId(),
                        state.getPowerGrid().getStoredFe(),
                        managed.getMemberRacks(),
                        managed.getMemberNodes(),
                        racks,
                        research
                ));
            }

            this.savedData.replaceSnapshot(
                    this.topology.getNextNetworkId(),
                    this.topology.getNextRackId(),
                    this.topology.getNextPartitionId(),
                    this.topology.getNextModuleId(),
                    keys,
                    partitions,
                    netRecords
            );
        } finally {
            this.simulationLock.unlock();
        }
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
            int totalPortsUsed = state.getTotalPortsUsed();
            int totalPortsProvided = state.getTotalPortsProvided();
            boolean hasPortDeficit = totalPortsUsed > totalPortsProvided;

            int rackLinkPorts = state.getRackLinkPorts();
            int externalNodePorts = state.getGateCount()
                    + state.getTerminalCount()
                    + state.getAccessPointCount()
                    + state.getExtractorCount();
            int serverPorts = Math.max(0, totalPortsUsed - rackLinkPorts - externalNodePorts);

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
                    state.getBandwidthPool().getUsedSubUnits(),
                    feDemand,
                    power.getLastNetDeltaFe(),
                    totalUpsStored,
                    totalUpsCap,
                    power.isDischargingUps(),
                    power.getAutonomyTicks(feDemand),
                    pool.getTotalUsed(ResourceKind.ITEM),
                    pool.getTotalCapacity(ResourceKind.ITEM),
                    pool.getTotalUsed(ResourceKind.FLUID),
                    pool.getTotalCapacity(ResourceKind.FLUID)
            );
        });
        return (payload != null) ? payload : buildOfflineRackPayload(blockPos, localRackId, localModules);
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
                String name = stack.getHoverName().getString();
                modules.add(new RackModuleUiEntry(
                        baseU, height, RackModuleKind.SERVER, ServerFrontVariant.NONE,
                        UiTokens.STATUS_CODE_OFF, "MOD", trimText(name, 22), height + "U",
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
        String displayName = !stack.isEmpty()
                ? trimText(stack.getHoverName().getString(), 24)
                : defaultNameForKind(kind, spec.getHeightU());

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

        String typeTag = resolveTypeTag(kind, stack);
        byte statusColor = resolveModuleStatus(kind, powered, throttled, hasPortDeficit, upsDischarging, coolingCap, upsStored);
        String shortMetric = formatShortMetric(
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
                upsIo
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
            default -> heightU + "U";
        };
    }

    private static String defaultNameForKind(byte kind, int heightU) {
        return switch (kind) {
            case RackModuleKind.SERVER -> "Server " + heightU + "U";
            case RackModuleKind.SWITCH -> "Switch";
            case RackModuleKind.ROUTER -> "Router Module";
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
    public static final class ServerTopologyAccess implements TopologyGraphAccess {
        private final MinecraftServer server;
        private final NetworkTopologyService topology;

        ServerTopologyAccess(MinecraftServer server, NetworkTopologyService topology) {
            this.server = server;
            this.topology = topology;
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
                        if (backState.is(ModBlocks.COOLING_TOWER.get())) {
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
    }
}
