package de.mts.beyondstorage.neoforge.fabric;

import de.mts.beyondstorage.core.fabric.AggregatedLinkEdge;
import de.mts.beyondstorage.core.fabric.EcmpFabricSolver;
import de.mts.beyondstorage.core.fabric.FabricFlowDemand;
import de.mts.beyondstorage.core.fabric.FabricNode;
import de.mts.beyondstorage.core.fabric.FabricSnapshot;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

/**
 * Pure-Java (FML-free), debounced fabric topology solver host publishing immutable
 * {@link FabricSnapshot} instances from {@link EcmpFabricSolver}.
 *
 * <p>When clean ({@code !dirty}), {@link #tick(long)} and {@link #tickDebounced()} exit in a
 * single boolean check with zero allocations and zero world scanning.</p>
 */
public final class FabricTopologyManager {
    public static final int DEBOUNCE_TICKS = 20;

    /**
     * Immutable graph input bundle consumed by {@link EcmpFabricSolver#solve}.
     */
    public record FabricGraphInput(
            List<FabricNode> nodes,
            List<AggregatedLinkEdge> edges,
            List<FabricFlowDemand> demands
    ) {
        public FabricGraphInput {
            nodes = nodes == null ? List.of() : List.copyOf(nodes);
            edges = edges == null ? List.of() : List.copyOf(edges);
            demands = demands == null ? List.of() : List.copyOf(demands);
        }

        public static final FabricGraphInput EMPTY = new FabricGraphInput(List.of(), List.of(), List.of());
    }

    /**
     * Hook allowing Wave 2B ({@code datagen-wiring}) cable-tray systems to contribute compressed
     * {@link AggregatedLinkEdge} strands without coupling this class to block entities.
     */
    @FunctionalInterface
    public interface ExternalEdgeProvider {
        void collectEdges(List<AggregatedLinkEdge> outEdges);
    }

    private volatile boolean dirty;
    private int ticksSinceLastRebuild;
    private volatile FabricSnapshot activeSnapshot = FabricSnapshot.EMPTY;
    private int rebuildCount;
    private long lastRebuildGameTime = -1L;

    private volatile @Nullable Supplier<List<FabricNode>> nodeProvider;
    private volatile @Nullable Supplier<List<FabricFlowDemand>> demandProvider;
    private final CopyOnWriteArrayList<ExternalEdgeProvider> externalEdgeProviders = new CopyOnWriteArrayList<>();
    private final Map<Object, List<AggregatedLinkEdge>> physicalLagEdgesBySource = new LinkedHashMap<>();

    /**
     * Marks the fabric topology dirty in O(1) with zero allocations.
     */
    public void markDirty() {
        this.dirty = true;
    }

    public boolean isDirty() {
        return this.dirty;
    }

    public int getTicksSinceLastRebuild() {
        return this.ticksSinceLastRebuild;
    }

    public FabricSnapshot getActiveSnapshot() {
        return this.activeSnapshot;
    }

    public int getRebuildCount() {
        return this.rebuildCount;
    }

    public long getLastRebuildGameTime() {
        return this.lastRebuildGameTime;
    }

    public void setNodeProvider(@Nullable Supplier<List<FabricNode>> nodeProvider) {
        this.nodeProvider = nodeProvider;
    }

    public void setDemandProvider(@Nullable Supplier<List<FabricFlowDemand>> demandProvider) {
        this.demandProvider = demandProvider;
    }

    public void addExternalEdgeProvider(ExternalEdgeProvider provider) {
        Objects.requireNonNull(provider, "provider");
        this.externalEdgeProviders.addIfAbsent(provider);
        markDirty();
    }

    public void removeExternalEdgeProvider(ExternalEdgeProvider provider) {
        if (this.externalEdgeProviders.remove(provider)) {
            markDirty();
        }
    }

    public void clearExternalEdgeProviders() {
        if (!this.externalEdgeProviders.isEmpty()) {
            this.externalEdgeProviders.clear();
            markDirty();
        }
    }

    /**
     * Registers or replaces compressed physical LAG edges produced by a cable-tray source key.
     */
    public synchronized void registerPhysicalLagEdges(Object sourceKey, List<AggregatedLinkEdge> edges) {
        Objects.requireNonNull(sourceKey, "sourceKey");
        if (edges == null || edges.isEmpty()) {
            if (this.physicalLagEdgesBySource.remove(sourceKey) != null) {
                markDirty();
            }
            return;
        }
        this.physicalLagEdgesBySource.put(sourceKey, List.copyOf(edges));
        markDirty();
    }

    public synchronized void unregisterPhysicalLagEdges(Object sourceKey) {
        if (this.physicalLagEdgesBySource.remove(sourceKey) != null) {
            markDirty();
        }
    }

    public synchronized void clearPhysicalLagEdges() {
        if (!this.physicalLagEdgesBySource.isEmpty()) {
            this.physicalLagEdgesBySource.clear();
            markDirty();
        }
    }

    /**
     * O(1) tick hook called once per server tick. Returns immediately in one boolean check when
     * clean. Rebuilds at most once every {@link #DEBOUNCE_TICKS} ticks while dirty.
     */
    public boolean tick(long gameTime) {
        if (!this.dirty) {
            return false;
        }
        this.ticksSinceLastRebuild++;
        if (this.ticksSinceLastRebuild < DEBOUNCE_TICKS) {
            return false;
        }
        rebuildInternal(collectRegisteredInput(), gameTime);
        return true;
    }

    /**
     * Debounced tick using registered node, edge, and demand providers.
     */
    public boolean tickDebounced() {
        if (!this.dirty) {
            return false;
        }
        this.ticksSinceLastRebuild++;
        if (this.ticksSinceLastRebuild < DEBOUNCE_TICKS) {
            return false;
        }
        rebuildInternal(collectRegisteredInput(), this.lastRebuildGameTime);
        return true;
    }

    /**
     * Debounced tick using an explicit lazy input supplier (invoked only when a rebuild fires).
     */
    public boolean tickDebounced(Supplier<FabricGraphInput> inputSupplier) {
        if (!this.dirty) {
            return false;
        }
        this.ticksSinceLastRebuild++;
        if (this.ticksSinceLastRebuild < DEBOUNCE_TICKS) {
            return false;
        }
        Objects.requireNonNull(inputSupplier, "inputSupplier");
        FabricGraphInput input = inputSupplier.get();
        rebuildInternal(input == null ? FabricGraphInput.EMPTY : input, this.lastRebuildGameTime);
        return true;
    }

    /**
     * Immediately solves the currently registered fabric graph and publishes the new snapshot.
     */
    public FabricSnapshot rebuildNow() {
        return rebuildInternal(collectRegisteredInput(), this.lastRebuildGameTime);
    }

    /**
     * Immediately solves the supplied fabric graph and publishes the new snapshot.
     */
    public FabricSnapshot rebuildNow(FabricGraphInput input) {
        Objects.requireNonNull(input, "input");
        return rebuildInternal(input, this.lastRebuildGameTime);
    }

    private FabricSnapshot rebuildInternal(FabricGraphInput input, long gameTime) {
        FabricSnapshot solved = EcmpFabricSolver.solve(input.nodes(), input.edges(), input.demands());
        this.activeSnapshot = solved;
        this.dirty = false;
        this.ticksSinceLastRebuild = 0;
        this.rebuildCount++;
        this.lastRebuildGameTime = gameTime;
        return solved;
    }

    private FabricGraphInput collectRegisteredInput() {
        Supplier<List<FabricNode>> np = this.nodeProvider;
        List<FabricNode> nodes = (np == null) ? List.of() : np.get();
        if (nodes == null) {
            nodes = List.of();
        }

        List<AggregatedLinkEdge> edges = new ArrayList<>();
        synchronized (this) {
            for (List<AggregatedLinkEdge> sourceEdges : this.physicalLagEdgesBySource.values()) {
                edges.addAll(sourceEdges);
            }
        }
        for (ExternalEdgeProvider provider : this.externalEdgeProviders) {
            provider.collectEdges(edges);
        }

        Supplier<List<FabricFlowDemand>> dp = this.demandProvider;
        List<FabricFlowDemand> demands = (dp == null) ? List.of() : dp.get();
        if (demands == null) {
            demands = List.of();
        }

        return new FabricGraphInput(nodes, edges, demands);
    }

    /**
     * Resets cached snapshot, dirty state, counters, and registered edges cleanly on server stop.
     */
    public synchronized void reset() {
        this.dirty = false;
        this.ticksSinceLastRebuild = 0;
        this.activeSnapshot = FabricSnapshot.EMPTY;
        this.rebuildCount = 0;
        this.lastRebuildGameTime = -1L;
        this.nodeProvider = null;
        this.demandProvider = null;
        this.externalEdgeProviders.clear();
        this.physicalLagEdgesBySource.clear();
    }
}
