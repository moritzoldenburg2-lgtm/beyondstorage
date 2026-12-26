package de.mts.beyondstorage.neoforge.blockentity;

import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.neoforge.benchmark.BenchmarkBottleneck;
import de.mts.beyondstorage.neoforge.benchmark.BenchmarkCapabilityTracker;
import de.mts.beyondstorage.neoforge.benchmark.BenchmarkMode;
import de.mts.beyondstorage.neoforge.benchmark.CreativeBenchmarkEngine;
import de.mts.beyondstorage.neoforge.benchmark.ThroughputRingBuffer;
import de.mts.beyondstorage.neoforge.component.CreativeBenchmarkComponent;
import de.mts.beyondstorage.neoforge.menu.CreativeBenchmarkMenu;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

/**
 * Shared base BlockEntity for {@code creative_item_pool} and {@code creative_item_drain}.
 *
 * <p>Persists only {@link CreativeBenchmarkComponent} (never {@code networkId} or runtime
 * throughput stats). Uses a zero-allocation {@link ThroughputRingBuffer} and
 * {@link CreativeBenchmarkEngine}, plus a {@link BenchmarkCapabilityTracker} for transaction-safe
 * external pipe capabilities.
 */
public abstract class AbstractCreativeBenchmarkBlockEntity extends BlockEntity implements MenuProvider {
    private static final String TAG_CONFIG = "benchmark_config";

    private CreativeBenchmarkComponent config = CreativeBenchmarkComponent.DEFAULT;
    private ItemResource cachedFilterResource = ItemResource.EMPTY;
    private long cachedFilterKey = ResourceKey.EMPTY;
    private @Nullable Object cachedKeyOwner;

    private final ThroughputRingBuffer throughput = new ThroughputRingBuffer();
    protected final BenchmarkCapabilityTracker capabilityTracker = new BenchmarkCapabilityTracker(this.throughput);
    private final CreativeBenchmarkEngine engine = new CreativeBenchmarkEngine();

    private long cachedNetworkId;
    private byte bottleneckStatus = BenchmarkBottleneck.IDLE;

    protected AbstractCreativeBenchmarkBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public abstract byte getBenchmarkMode();

    public abstract ResourceHandler<ItemResource> getCapabilityItemHandler();

    public CreativeBenchmarkComponent getBenchmarkConfig() {
        return this.config;
    }

    public ItemResource getCachedFilterResource() {
        return this.cachedFilterResource;
    }

    public ThroughputRingBuffer getThroughput() {
        return this.throughput;
    }

    public long getCachedNetworkId() {
        return this.cachedNetworkId;
    }

    public byte getBottleneckStatus() {
        return this.bottleneckStatus;
    }

    public void setBenchmarkConfig(CreativeBenchmarkComponent nextConfig) {
        CreativeBenchmarkComponent safe = (nextConfig == null) ? CreativeBenchmarkComponent.DEFAULT : nextConfig;
        if (this.config.equals(safe)) {
            return;
        }
        this.config = safe;
        rebuildFilterCache();
        setChanged();
    }

    public void setFilterFromStack(ItemStack stack) {
        Optional<ItemStackTemplate> filter = CreativeBenchmarkComponent.fromStack(stack);
        setBenchmarkConfig(this.config.withFilterItem(filter));
    }

    public void clearFilter() {
        setBenchmarkConfig(this.config.withFilterItem(Optional.empty()));
    }

    public void toggleDirectCableTransfer() {
        setBenchmarkConfig(this.config.withDirectCableTransfer(!this.config.directCableTransfer()));
    }

    public void setMaxItemsPerTick(int maxItemsPerTick) {
        setBenchmarkConfig(this.config.withMaxItemsPerTick(maxItemsPerTick));
    }

    public void resetStats() {
        this.throughput.resetStats();
        this.bottleneckStatus = BenchmarkBottleneck.IDLE;
    }

    private void rebuildFilterCache() {
        Optional<ItemStackTemplate> filter = this.config.filterItem();
        if (filter.isEmpty()) {
            this.cachedFilterResource = ItemResource.EMPTY;
        } else {
            this.cachedFilterResource = ItemResource.of(filter.get());
        }
        this.cachedFilterKey = ResourceKey.EMPTY;
        this.cachedKeyOwner = null;
    }

    private long resolveFilterKey(BeyondStorageRuntimeManager runtime, HolderLookup.Provider registries) {
        if (this.cachedFilterResource.isEmpty()) {
            this.cachedFilterKey = ResourceKey.EMPTY;
            this.cachedKeyOwner = runtime;
            return ResourceKey.EMPTY;
        }
        if (this.cachedKeyOwner == runtime && this.cachedFilterKey != ResourceKey.EMPTY) {
            return this.cachedFilterKey;
        }
        long interned = runtime.internItemResource(this.cachedFilterResource, registries);
        this.cachedFilterKey = interned;
        this.cachedKeyOwner = runtime;
        return interned;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (this.level instanceof ServerLevel serverLevel) {
            syncToTopology(serverLevel);
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (this.level instanceof ServerLevel serverLevel) {
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime != null) {
                NodePos gPos = NodePos.of(serverLevel.dimension(), pos);
                runtime.runExclusiveBarrier(topo -> topo.onNodeRemoved(gPos, runtime.getWorldAccess()));
            }
        }
        super.preRemoveSideEffects(pos, state);
    }

    public void syncToTopology(ServerLevel serverLevel) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return;
        }
        NodePos gPos = NodePos.of(serverLevel.dimension(), this.worldPosition);
        Long netId = runtime.withExclusiveBarrier(topo -> {
            topo.onNodePlaced(gPos, false, null, runtime.getWorldAccess());
            var net = topo.getNetworkAt(gPos);
            return (net == null) ? 0L : net.getNetworkId();
        });
        if (netId != null) {
            this.cachedNetworkId = netId;
        }
    }

    public void serverTick(ServerLevel serverLevel) {
        int capTransferred = this.capabilityTracker.consumeCommittedThisTickAndReset();

        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            if (capTransferred > 0) {
                int cap = this.config.maxItemsPerTick();
                this.bottleneckStatus = (cap > 0 && capTransferred >= cap)
                        ? BenchmarkBottleneck.RATE_CAPPED
                        : BenchmarkBottleneck.CAPABILITY_ACTIVE;
            } else {
                this.bottleneckStatus = BenchmarkBottleneck.IDLE;
            }
            this.throughput.advanceTick();
            return;
        }

        NodePos nodePos = NodePos.of(serverLevel.dimension(), this.worldPosition);
        boolean direct = this.config.directCableTransfer();
        byte mode = getBenchmarkMode();
        boolean canRunDirect = direct && (mode == BenchmarkMode.DRAIN_SINK || !this.cachedFilterResource.isEmpty());

        if (canRunDirect) {
            long filterKey = resolveFilterKey(runtime, serverLevel.registryAccess());
            int cap = this.config.maxItemsPerTick();
            int remainingCap = (cap > 0) ? Math.max(0, cap - capTransferred) : 0;
            if (cap > 0 && remainingCap == 0) {
                long lookedUp = runtime.tryLookupBenchmarkNetworkId(nodePos);
                if (lookedUp >= 0L) {
                    this.cachedNetworkId = lookedUp;
                }
                this.bottleneckStatus = BenchmarkBottleneck.RATE_CAPPED;
            } else {
                int effectiveCap = (cap > 0) ? remainingCap : 0;
                long resultNetId = runtime.tryRunBenchmarkStep(nodePos, mode, filterKey, effectiveCap, this.engine);
                if (resultNetId >= 0L) {
                    this.cachedNetworkId = resultNetId;
                    long moved = this.engine.getLastTransferred();
                    if (moved > 0L) {
                        this.throughput.recordTransfer(moved);
                    }
                    byte engineStatus = this.engine.getLastBottleneck();
                    if (moved == 0L && capTransferred > 0) {
                        this.bottleneckStatus = BenchmarkBottleneck.CAPABILITY_ACTIVE;
                    } else if (cap > 0 && moved + capTransferred >= cap) {
                        this.bottleneckStatus = BenchmarkBottleneck.RATE_CAPPED;
                    } else {
                        this.bottleneckStatus = engineStatus;
                    }
                }
            }
        } else {
            long lookedUp = runtime.tryLookupBenchmarkNetworkId(nodePos);
            if (lookedUp >= 0L) {
                this.cachedNetworkId = lookedUp;
            }
            if (capTransferred > 0) {
                int cap = this.config.maxItemsPerTick();
                this.bottleneckStatus = (cap > 0 && capTransferred >= cap)
                        ? BenchmarkBottleneck.RATE_CAPPED
                        : BenchmarkBottleneck.CAPABILITY_ACTIVE;
            } else {
                this.bottleneckStatus = BenchmarkBottleneck.IDLE;
            }
        }

        this.throughput.advanceTick();
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (!this.config.isDefault()) {
            output.store(TAG_CONFIG, CreativeBenchmarkComponent.CODEC, this.config);
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.config = input.read(TAG_CONFIG, CreativeBenchmarkComponent.CODEC)
                .orElse(CreativeBenchmarkComponent.DEFAULT);
        rebuildFilterCache();
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (!this.config.isDefault()) {
            components.set(ModDataComponents.CREATIVE_BENCHMARK_CONFIG.get(), this.config);
        }
    }

    @Override
    protected void applyImplicitComponents(DataComponentGetter components) {
        super.applyImplicitComponents(components);
        CreativeBenchmarkComponent comp = components.get(ModDataComponents.CREATIVE_BENCHMARK_CONFIG.get());
        if (comp != null) {
            this.config = comp;
            rebuildFilterCache();
        }
    }

    @Override
    @Deprecated
    public void removeComponentsFromTag(ValueOutput output) {
        super.removeComponentsFromTag(output);
        output.discard(TAG_CONFIG);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable(getBlockState().getBlock().getDescriptionId());
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new CreativeBenchmarkMenu(containerId, playerInventory, this);
    }
}
