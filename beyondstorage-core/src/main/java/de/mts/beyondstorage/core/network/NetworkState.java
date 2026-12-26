package de.mts.beyondstorage.core.network;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.compute.ComputePoolState;
import de.mts.beyondstorage.core.compute.ComputeProfile;
import de.mts.beyondstorage.core.concurrency.BridgeCommandRingBuffer;
import de.mts.beyondstorage.core.crafting.CraftingJobManager;
import de.mts.beyondstorage.core.crafting.ExternalGateRegistry;
import de.mts.beyondstorage.core.crafting.PinnedPlanCache;
import de.mts.beyondstorage.core.crafting.RecipeTable;
import de.mts.beyondstorage.core.fabric.FabricSnapshot;
import de.mts.beyondstorage.core.rack.CoolingMode;
import de.mts.beyondstorage.core.rack.RackModuleKind;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.research.ResearchManager;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.storage.StoragePool;

import java.util.Arrays;
import java.util.Objects;

/**
 * Central logical network aggregator coordinating storage, racks, thermals, cooling towers,
 * switch-port/bandwidth pooling, UPS power balance, 4-slot extractors, subnet router links,
 * compute/RAM/GPU pool, GPU research manager, and hybrid DAG crafting execution.
 *
 * <p>The {@link #tick(long, long)} hot path performs zero heap allocations in steady state.
 */
public final class NetworkState {
    private static final int INITIAL_ARRAY_CAPACITY = 8;

    private final long networkId;
    private long anchorRackId;

    private final StoragePool storagePool;
    private final PowerGridState powerGrid;
    private final BandwidthPool bandwidthPool;
    private final ComputePoolState computePool;
    private final ResearchManager researchManager;
    private final RecipeTable recipeTable;
    private final PinnedPlanCache pinnedPlanCache;
    private final ExternalGateRegistry externalGateRegistry;
    private final CraftingJobManager craftingJobManager;

    private RackState[] racks = new RackState[INITIAL_ARRAY_CAPACITY];
    private double[] lastConfiguredRackEff = new double[INITIAL_ARRAY_CAPACITY];
    private boolean lastConfiguredPowered;
    private int rackCount;

    private ExtractorNode[] extractors = new ExtractorNode[INITIAL_ARRAY_CAPACITY];
    private int extractorCount;

    private RouterLink[] routerLinks = new RouterLink[INITIAL_ARRAY_CAPACITY];
    private int routerLinkCount;

    private int rackLinkPorts;
    private int gateCount;
    private int terminalCount;
    private int accessPointCount;
    private int researchBayCount;
    private int externalAccessPointFePerTick;

    private long dielectricCoolantKey = ResourceKey.EMPTY;
    private FabricSnapshot activeFabricSnapshot = FabricSnapshot.EMPTY;

    private boolean topologyDirty = true;
    private long cachedSubTopologyHash = Long.MIN_VALUE;
    private long baseTopologyFeDemand;
    private long totalBwPerTick;
    private int totalPortsProvided;
    private int totalPortsUsed;
    private long totalUpsCapacityFe;
    private long totalUpsIoPerTick;
    private boolean hasCreativePower;

    private long revision;

    public NetworkState(long networkId) {
        this(networkId, new StoragePool());
    }

    public NetworkState(long networkId, StoragePool storagePool) {
        this.networkId = networkId;
        this.storagePool = Objects.requireNonNull(storagePool, "storagePool");
        this.powerGrid = new PowerGridState();
        this.bandwidthPool = new BandwidthPool();
        this.computePool = new ComputePoolState();
        this.researchManager = new ResearchManager();
        this.recipeTable = new RecipeTable();
        this.pinnedPlanCache = new PinnedPlanCache();
        this.externalGateRegistry = new ExternalGateRegistry();
        this.craftingJobManager = new CraftingJobManager(
                networkId, CraftingJobManager.DEFAULT_MAX_SLOTS, this.storagePool, this.computePool
        );
        Arrays.fill(this.lastConfiguredRackEff, -1.0);
    }

    public boolean addRack(RackState rack) {
        Objects.requireNonNull(rack, "rack");
        if (getRack(rack.getRackId()) != null) {
            return false;
        }
        if (this.rackCount == this.racks.length) {
            int newLen = this.racks.length << 1;
            this.racks = Arrays.copyOf(this.racks, newLen);
            int oldLen = this.lastConfiguredRackEff.length;
            this.lastConfiguredRackEff = Arrays.copyOf(this.lastConfiguredRackEff, newLen);
            Arrays.fill(this.lastConfiguredRackEff, oldLen, newLen, -1.0);
        }
        this.lastConfiguredRackEff[this.rackCount] = -1.0;
        this.racks[this.rackCount++] = rack;
        if (this.anchorRackId == 0L) {
            this.anchorRackId = rack.getRackId();
        }
        this.topologyDirty = true;
        this.revision++;
        return true;
    }

    /**
     * Removes the given rack and atomically fails over {@link #getAnchorRackId()} to the next
     * remaining rack if the removed rack was the anchor (or {@code 0L} when no racks remain).
     *
     * @return the updated {@code anchorRackId}
     */
    public long removeRack(long rackId) {
        final RackState[] arr = this.racks;
        final double[] effArr = this.lastConfiguredRackEff;
        final int n = this.rackCount;
        for (int i = 0; i < n; i++) {
            if (arr[i].getRackId() == rackId) {
                int moved = n - i - 1;
                if (moved > 0) {
                    System.arraycopy(arr, i + 1, arr, i, moved);
                    System.arraycopy(effArr, i + 1, effArr, i, moved);
                }
                int last = --this.rackCount;
                arr[last] = null;
                effArr[last] = -1.0;
                if (this.anchorRackId == rackId) {
                    if (this.rackCount == 0) {
                        this.anchorRackId = 0L;
                    } else if (i < this.rackCount) {
                        this.anchorRackId = arr[i].getRackId();
                    } else {
                        this.anchorRackId = arr[0].getRackId();
                    }
                }
                this.topologyDirty = true;
                this.revision++;
                return this.anchorRackId;
            }
        }
        return this.anchorRackId;
    }

    public RackState getRack(long rackId) {
        final RackState[] arr = this.racks;
        final int n = this.rackCount;
        for (int i = 0; i < n; i++) {
            if (arr[i].getRackId() == rackId) {
                return arr[i];
            }
        }
        return null;
    }

    public RackState getRackAt(int index) {
        if (index < 0 || index >= this.rackCount) {
            throw new IndexOutOfBoundsException("Index " + index + " out of bounds for length " + this.rackCount);
        }
        return this.racks[index];
    }

    public boolean addExtractor(ExtractorNode extractor) {
        Objects.requireNonNull(extractor, "extractor");
        if (getExtractor(extractor.getNodeId()) != null) {
            return false;
        }
        if (this.extractorCount == this.extractors.length) {
            this.extractors = Arrays.copyOf(this.extractors, this.extractors.length << 1);
        }
        this.extractors[this.extractorCount++] = extractor;
        this.topologyDirty = true;
        this.revision++;
        return true;
    }

    public ExtractorNode removeExtractor(long nodeId) {
        final ExtractorNode[] arr = this.extractors;
        final int n = this.extractorCount;
        for (int i = 0; i < n; i++) {
            ExtractorNode node = arr[i];
            if (node.getNodeId() == nodeId) {
                int moved = n - i - 1;
                if (moved > 0) {
                    System.arraycopy(arr, i + 1, arr, i, moved);
                }
                arr[--this.extractorCount] = null;
                this.topologyDirty = true;
                this.revision++;
                return node;
            }
        }
        return null;
    }

    public ExtractorNode getExtractor(long nodeId) {
        final ExtractorNode[] arr = this.extractors;
        final int n = this.extractorCount;
        for (int i = 0; i < n; i++) {
            if (arr[i].getNodeId() == nodeId) {
                return arr[i];
            }
        }
        return null;
    }

    public boolean addRouterLink(RouterLink link) {
        Objects.requireNonNull(link, "link");
        if (getRouterLink(link.getRouterId()) != null) {
            return false;
        }
        if (this.routerLinkCount == this.routerLinks.length) {
            this.routerLinks = Arrays.copyOf(this.routerLinks, this.routerLinks.length << 1);
        }
        this.routerLinks[this.routerLinkCount++] = link;
        this.revision++;
        return true;
    }

    public RouterLink removeRouterLink(long routerId) {
        final RouterLink[] arr = this.routerLinks;
        final int n = this.routerLinkCount;
        for (int i = 0; i < n; i++) {
            RouterLink link = arr[i];
            if (link.getRouterId() == routerId) {
                int moved = n - i - 1;
                if (moved > 0) {
                    System.arraycopy(arr, i + 1, arr, i, moved);
                }
                arr[--this.routerLinkCount] = null;
                this.revision++;
                return link;
            }
        }
        return null;
    }

    public RouterLink getRouterLink(long routerId) {
        final RouterLink[] arr = this.routerLinks;
        final int n = this.routerLinkCount;
        for (int i = 0; i < n; i++) {
            if (arr[i].getRouterId() == routerId) {
                return arr[i];
            }
        }
        return null;
    }

    public RouterLink getRouterLinkAt(int index) {
        if (index < 0 || index >= this.routerLinkCount) {
            throw new IndexOutOfBoundsException("Index " + index + " out of bounds for length " + this.routerLinkCount);
        }
        return this.routerLinks[index];
    }

    public void setRackLinkPorts(int rackLinkPorts) {
        int clamped = Math.max(0, rackLinkPorts);
        if (this.rackLinkPorts != clamped) {
            this.rackLinkPorts = clamped;
            this.topologyDirty = true;
            this.revision++;
        }
    }

    public void setGateCount(int gateCount) {
        int clamped = Math.max(0, gateCount);
        if (this.gateCount != clamped) {
            this.gateCount = clamped;
            this.topologyDirty = true;
            this.revision++;
        }
    }

    public void setTerminalCount(int terminalCount) {
        int clamped = Math.max(0, terminalCount);
        if (this.terminalCount != clamped) {
            this.terminalCount = clamped;
            this.topologyDirty = true;
            this.revision++;
        }
    }

    public void setAccessPointCount(int accessPointCount) {
        int clamped = Math.max(0, accessPointCount);
        if (this.accessPointCount != clamped) {
            this.accessPointCount = clamped;
            this.topologyDirty = true;
            this.revision++;
        }
    }

    public void setResearchBayCount(int researchBayCount) {
        int clamped = Math.max(0, researchBayCount);
        if (this.researchBayCount != clamped) {
            this.researchBayCount = clamped;
            this.topologyDirty = true;
            this.revision++;
        }
    }

    public void setExternalAccessPointFePerTick(int externalAccessPointFePerTick) {
        int clamped = Math.max(0, externalAccessPointFePerTick);
        if (this.externalAccessPointFePerTick != clamped) {
            this.externalAccessPointFePerTick = clamped;
            this.topologyDirty = true;
            this.revision++;
        }
    }

    public void setDielectricCoolantKey(long dielectricCoolantKey) {
        if (this.dielectricCoolantKey != dielectricCoolantKey) {
            this.dielectricCoolantKey = dielectricCoolantKey;
            this.revision++;
        }
    }

    public void markTopologyDirty() {
        this.topologyDirty = true;
    }

    /**
     * Deterministic zero-allocation simulation tick for the entire network.
     */
    public void tick(long externalFeInput, long currentTick) {
        tick(externalFeInput, currentTick, null);
    }

    /**
     * Deterministic zero-allocation simulation tick for the entire network, optionally dispatching
     * external {@code machine_gate} crafting steps into {@code outboundToMain}.
     */
    public void tick(long externalFeInput, long currentTick, BridgeCommandRingBuffer outboundToMain) {
        boolean changed = refreshTopologyIfNeeded();

        boolean prevPowered = this.powerGrid.isPowered();
        boolean prevCreative = this.powerGrid.isCreativePowered();
        long prevStoredFe = this.powerGrid.getStoredFe();
        long prevNetDeltaFe = this.powerGrid.getLastNetDeltaFe();

        long activeFeDemand = saturatingAdd(this.baseTopologyFeDemand, this.researchManager.getActiveResearchFePerTick());
        boolean powered = this.powerGrid.stepTick(externalFeInput, activeFeDemand, this.hasCreativePower);
        if (powered != prevPowered
                || this.powerGrid.isCreativePowered() != prevCreative
                || this.powerGrid.getStoredFe() != prevStoredFe
                || this.powerGrid.getLastNetDeltaFe() != prevNetDeltaFe) {
            changed = true;
        }

        this.bandwidthPool.resetTick();

        boolean isBatchTick = (currentTick % CoreConstants.TICKS_PER_SECOND == 0L);

        // External cooling_tower evaluation (coolant extraction is strictly bandwidth-free).
        final RackState[] rackArr = this.racks;
        final int rCount = this.rackCount;
        final long coolantKey = this.dielectricCoolantKey;
        for (int i = 0; i < rCount; i++) {
            RackState rack = rackArr[i];
            boolean rackPowered = powered && !rack.isPowerIsolated();
            boolean towerPowered = rackPowered || rack.isTowerExternallyPowered();
            if (!rack.hasCoolingTower() || !towerPowered) {
                changed |= rack.updateExternalCoolingState(CoolingMode.OFF, 0);
            } else if (isBatchTick) {
                int batchMb = rack.getExternalCoolantBatchMb();
                if (rack.isCoolantModeRequested()
                        && coolantKey != ResourceKey.EMPTY
                        && this.storagePool.getAmount(coolantKey) >= batchMb) {
                    this.storagePool.extract(coolantKey, batchMb, false);
                    changed = true;
                    changed |= rack.updateExternalCoolingState(CoolingMode.FLUID, rack.getExternalFluidCoolingHu());
                } else {
                    changed |= rack.updateExternalCoolingState(CoolingMode.AIR, rack.getExternalAirCoolingHu());
                }
            } else if (rack.getActiveCoolingMode() == CoolingMode.OFF) {
                changed |= rack.updateExternalCoolingState(CoolingMode.AIR, rack.getExternalAirCoolingHu());
            }
        }

        // Distribute active crafting heat deterministically across compute/GPU racks.
        int totalCraftingHeat = powered ? this.craftingJobManager.getTotalActiveHeatHu() : 0;
        int computeRackCount = 0;
        for (int i = 0; i < rCount; i++) {
            if (rackArr[i].hasComputeOrGpuModules()) {
                computeRackCount++;
            }
        }
        int heatTargets = (computeRackCount > 0) ? computeRackCount : rCount;
        int heatPerRack = (heatTargets > 0 && totalCraftingHeat > 0) ? (totalCraftingHeat / heatTargets) : 0;
        int heatRemainder = (heatTargets > 0 && totalCraftingHeat > 0) ? (totalCraftingHeat % heatTargets) : 0;

        // Per-rack thermal snapshot update + compute/GPU thermal efficiency aggregation.
        double effSum = 0.0;
        int targetSeen = 0;
        for (int i = 0; i < rCount; i++) {
            RackState rack = rackArr[i];
            boolean rackPowered = powered && !rack.isPowerIsolated();
            boolean towerPowered = rackPowered || rack.isTowerExternallyPowered();
            int craftHeatShare = 0;
            if (totalCraftingHeat > 0 && (computeRackCount == 0 || rack.hasComputeOrGpuModules())) {
                craftHeatShare = heatPerRack + (targetSeen < heatRemainder ? 1 : 0);
                targetSeen++;
            }
            int extraHeat = saturatingAddInt(rack.getExtraComputeHeatHu(), craftHeatShare);
            changed |= rack.updateThermalSnapshot(this.storagePool, rackPowered || (towerPowered && rack.getActiveExternalCoolingHu() > 0 && !rack.isPowerIsolated()), extraHeat);
            if (rack.hasComputeOrGpuModules()) {
                effSum += rack.getLastEfficiency();
            }
        }

        // Update per-server storage bandwidth budgets only for racks whose power or thermal efficiency changed.
        this.storagePool.resetServerBandwidthTick();
        boolean powerChanged = (powered != this.lastConfiguredPowered);
        final double[] lastEffArr = this.lastConfiguredRackEff;
        for (int i = 0; i < rCount; i++) {
            RackState rack = rackArr[i];
            boolean rackPowered = powered && !rack.isPowerIsolated();
            double rackEff = rack.getLastEfficiency();
            if (powerChanged || Double.compare(rackEff, lastEffArr[i]) != 0) {
                lastEffArr[i] = rackEff;
                for (int u = 0; u < CoreConstants.RACK_UNITS; u++) {
                    RackModuleSpec mod = rack.getModuleAtBaseU(u);
                    if (mod != null && mod.getKind() == RackModuleKind.SERVER) {
                        long maxBw = mod.getMaxStorageBwUnitsPerTick();
                        if (maxBw > 0L) {
                            long effectiveBw = !rackPowered ? 0L : (long) Math.floor((double) maxBw * rackEff);
                            this.storagePool.configureServerBandwidth(mod.getModuleId(), effectiveBw);
                        }
                    }
                }
            }
        }
        this.lastConfiguredPowered = powered;

        double effectiveScale = !powered
                ? 0.0
                : (computeRackCount > 0 ? effSum / computeRackCount : 1.0);
        changed |= this.computePool.setEffectiveComputeScale(effectiveScale);

        // GPU research tick (0 allocations; pauses cleanly when unpowered).
        long prevResRev = this.researchManager.getRevision();
        boolean researchCompleted = this.researchManager.tick(this.computePool, powered);
        if (researchCompleted || this.researchManager.getRevision() != prevResRev) {
            changed = true;
        }

        // Hybrid DAG crafting job execution tick (0 allocations).
        long prevCraftRev = this.craftingJobManager.getRevision();
        int completedJobs = this.craftingJobManager.tick(
                this.storagePool, this.computePool, this.externalGateRegistry, outboundToMain, powered
        );
        if (completedJobs > 0 || this.craftingJobManager.getRevision() != prevCraftRev) {
            changed = true;
        }

        // 3-layer HSM tick (zero allocations when idle or active).
        if (powered && this.storagePool.hasHsmAssignedPartitions()) {
            this.storagePool.getHsmEngine().tick(currentTick, this.activeFabricSnapshot);
        }

        // 20-tick extractor batches.
        if (isBatchTick) {
            final ExtractorNode[] extArr = this.extractors;
            final int eCount = this.extractorCount;
            for (int i = 0; i < eCount; i++) {
                ExtractorNode ext = extArr[i];
                ext.executeBatch(this.storagePool, this.bandwidthPool, powered);
                changed |= ext.wasLastBatchMutated();
            }
        }

        if (changed) {
            this.revision++;
        }
    }

    public boolean hasPortDeficit() {
        refreshTopologyIfNeeded();
        return this.totalPortsUsed > this.totalPortsProvided;
    }

    public long getNetworkId() {
        return this.networkId;
    }

    public long getAnchorRackId() {
        return this.anchorRackId;
    }

    /**
     * Restores or explicitly sets the anchor rack ID if the rack is present (or {@code 0L} when empty).
     */
    public boolean setAnchorRackId(long rackId) {
        if (rackId == 0L && this.rackCount == 0) {
            if (this.anchorRackId != 0L) {
                this.anchorRackId = 0L;
                this.revision++;
            }
            return true;
        }
        if (rackId != 0L && getRack(rackId) != null) {
            if (this.anchorRackId != rackId) {
                this.anchorRackId = rackId;
                this.revision++;
            }
            return true;
        }
        return false;
    }

    /**
     * Immediately recomputes topology aggregates (UPS capacity, bandwidth, ports, compute/RAM pool)
     * outside the tick loop, e.g. prior to restoring persisted UPS charge or loaded kernels.
     */
    public void forceRefreshTopology() {
        refreshTopologyIfNeeded();
    }

    public StoragePool getStoragePool() {
        return this.storagePool;
    }

    public PowerGridState getPowerGrid() {
        return this.powerGrid;
    }

    public BandwidthPool getBandwidthPool() {
        return this.bandwidthPool;
    }

    public ComputePoolState getComputePool() {
        return this.computePool;
    }

    public ResearchManager getResearchManager() {
        return this.researchManager;
    }

    public RecipeTable getRecipeTable() {
        return this.recipeTable;
    }

    public PinnedPlanCache getPinnedPlanCache() {
        return this.pinnedPlanCache;
    }

    public ExternalGateRegistry getExternalGateRegistry() {
        return this.externalGateRegistry;
    }

    public CraftingJobManager getCraftingJobManager() {
        return this.craftingJobManager;
    }

    public int getRackCount() {
        return this.rackCount;
    }

    public int getExtractorCount() {
        return this.extractorCount;
    }

    public int getRouterLinkCount() {
        return this.routerLinkCount;
    }

    public int getRackLinkPorts() {
        return this.rackLinkPorts;
    }

    public int getGateCount() {
        return this.gateCount;
    }

    public int getTerminalCount() {
        return this.terminalCount;
    }

    public int getAccessPointCount() {
        return this.accessPointCount;
    }

    public int getResearchBayCount() {
        return this.researchBayCount;
    }

    public int getExternalAccessPointFePerTick() {
        return this.externalAccessPointFePerTick;
    }

    public long getDielectricCoolantKey() {
        return this.dielectricCoolantKey;
    }

    public FabricSnapshot getActiveFabricSnapshot() {
        return this.activeFabricSnapshot;
    }

    public void setActiveFabricSnapshot(FabricSnapshot activeFabricSnapshot) {
        this.activeFabricSnapshot = (activeFabricSnapshot == null) ? FabricSnapshot.EMPTY : activeFabricSnapshot;
    }

    public long getTotalFeDemand() {
        refreshTopologyIfNeeded();
        return saturatingAdd(this.baseTopologyFeDemand, this.researchManager.getActiveResearchFePerTick());
    }

    public long getTotalBwPerTick() {
        refreshTopologyIfNeeded();
        return this.totalBwPerTick;
    }

    public int getTotalPortsProvided() {
        refreshTopologyIfNeeded();
        return this.totalPortsProvided;
    }

    public int getTotalPortsUsed() {
        refreshTopologyIfNeeded();
        return this.totalPortsUsed;
    }

    public long getTotalUpsCapacityFe() {
        refreshTopologyIfNeeded();
        return this.totalUpsCapacityFe;
    }

    public long getTotalUpsIoPerTick() {
        refreshTopologyIfNeeded();
        return this.totalUpsIoPerTick;
    }

    public boolean hasCreativePower() {
        refreshTopologyIfNeeded();
        return this.hasCreativePower;
    }

    public boolean isRackPowered(RackState rack) {
        return rack != null && rack.isEffectivelyPowered(this.powerGrid.isPowered());
    }

    public long getRevision() {
        return this.revision;
    }

    private boolean refreshTopologyIfNeeded() {
        long subHash = 17L;
        final RackState[] rackArr = this.racks;
        final int rCount = this.rackCount;
        for (int i = 0; i < rCount; i++) {
            subHash = subHash * 31L + rackArr[i].getTopologyRevision();
        }
        final ExtractorNode[] extArr = this.extractors;
        final int eCount = this.extractorCount;
        for (int i = 0; i < eCount; i++) {
            subHash = subHash * 31L + extArr[i].getTopologyRevision();
        }

        if (!this.topologyDirty && subHash == this.cachedSubTopologyHash) {
            return false;
        }

        long feDemand = this.externalAccessPointFePerTick;
        long bwPerTick = 0L;
        int portsProvided = 0;
        int portsUsed = this.rackLinkPorts + this.gateCount + this.terminalCount + this.accessPointCount + this.researchBayCount + eCount;
        long upsCap = 0L;
        long upsIo = 0L;
        boolean creativePower = false;

        int highClockCores = 0;
        int bestHighClockStep = 0;
        int manyCoreCores = 0;
        int bestManyCoreStep = 0;
        long totalRamMb = 0L;
        int totalGpuBatchFactor = 0;
        long totalGpuGcuPerSec = 0L;
        long totalGpuMaxGraphNodes = 0L;
        int researchBonusBps = 0;

        this.storagePool.clearServerBandwidths();
        if (rCount > 0) {
            Arrays.fill(this.lastConfiguredRackEff, 0, rCount, -1.0);
        }

        for (int i = 0; i < rCount; i++) {
            RackState rack = rackArr[i];
            boolean isolated = rack.isPowerIsolated();
            if (!isolated && rack.hasCoolingTower() && !rack.isTowerExternallyPowered()) {
                feDemand = saturatingAdd(feDemand, rack.getExternalTowerFePerTick());
            }
            for (int u = 0; u < CoreConstants.RACK_UNITS; u++) {
                RackModuleSpec mod = rack.getModuleAtBaseU(u);
                if (mod == null) {
                    continue;
                }
                if (!isolated) {
                    feDemand = saturatingAdd(feDemand, mod.getFePerTick());
                }
                portsUsed = saturatingAddInt(portsUsed, mod.getPortsConsumed());
                byte kind = mod.getKind();
                if (kind == RackModuleKind.SWITCH) {
                    portsProvided = saturatingAddInt(portsProvided, mod.getPortsProvided());
                    bwPerTick = saturatingAdd(bwPerTick, mod.getBandwidthPerTick());
                } else if (kind == RackModuleKind.POWER && !isolated) {
                    upsCap = saturatingAdd(upsCap, mod.getEnergyCapacityFe());
                    upsIo = saturatingAdd(upsIo, mod.getEnergyIoPerTick());
                    if (mod.isCreativePower()) {
                        creativePower = true;
                    }
                } else if (kind == RackModuleKind.SERVER && mod.getMaxStorageBwUnitsPerTick() > 0L) {
                    this.storagePool.configureServerBandwidth(mod.getModuleId(), mod.getMaxStorageBwUnitsPerTick());
                }

                ComputeProfile cp = mod.getComputeProfile();
                if (cp != ComputeProfile.NONE) {
                    if (cp.getHighClockCores() > 0) {
                        highClockCores = saturatingAddInt(highClockCores, cp.getHighClockCores());
                        int step = cp.getHighClockStepTicks();
                        if (step > 0 && (bestHighClockStep == 0 || step < bestHighClockStep)) {
                            bestHighClockStep = step;
                        }
                    }
                    if (cp.getManyCoreCores() > 0) {
                        manyCoreCores = saturatingAddInt(manyCoreCores, cp.getManyCoreCores());
                        int step = cp.getManyCoreStepTicks();
                        if (step > 0 && (bestManyCoreStep == 0 || step < bestManyCoreStep)) {
                            bestManyCoreStep = step;
                        }
                    }
                    totalRamMb = saturatingAdd(totalRamMb, cp.getRamMb());
                    totalGpuBatchFactor = saturatingAddInt(totalGpuBatchFactor, cp.getGpuBatchFactor());
                    totalGpuGcuPerSec = saturatingAdd(totalGpuGcuPerSec, cp.getGpuGcuPerSec());
                    totalGpuMaxGraphNodes = saturatingAdd(totalGpuMaxGraphNodes, cp.getGpuMaxGraphNodes());
                    researchBonusBps = saturatingAddInt(researchBonusBps, cp.getResearchSpeedBonusBps());
                }
            }
        }

        for (int i = 0; i < eCount; i++) {
            feDemand = saturatingAdd(feDemand, extArr[i].getTotalFePerTick());
        }

        this.baseTopologyFeDemand = feDemand;
        this.totalBwPerTick = bwPerTick;
        this.totalPortsProvided = portsProvided;
        this.totalPortsUsed = portsUsed;
        this.totalUpsCapacityFe = upsCap;
        this.totalUpsIoPerTick = upsIo;
        this.hasCreativePower = creativePower;
        this.powerGrid.configureUps(upsCap, upsIo);
        this.bandwidthPool.configureTotalBwPerTick(bwPerTick);
        this.computePool.reconfigureTotals(
                highClockCores,
                bestHighClockStep,
                manyCoreCores,
                bestManyCoreStep,
                totalRamMb,
                totalGpuBatchFactor,
                totalGpuGcuPerSec,
                totalGpuMaxGraphNodes,
                researchBonusBps
        );

        this.cachedSubTopologyHash = subHash;
        this.topologyDirty = false;
        return true;
    }

    private static long saturatingAdd(long a, long b) {
        long sum = a + b;
        return (sum < 0L) ? Long.MAX_VALUE : sum;
    }

    private static int saturatingAddInt(int a, int b) {
        long sum = (long) a + (long) b;
        return (sum > Integer.MAX_VALUE) ? Integer.MAX_VALUE : (int) sum;
    }
}
