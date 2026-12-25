package de.mts.beyondstorage.neoforge.blockentity;

import com.mojang.serialization.Codec;
import de.mts.beyondstorage.neoforge.block.GateMode;
import de.mts.beyondstorage.neoforge.block.MachineGateBlock;
import de.mts.beyondstorage.neoforge.block.MachineGateStatus;
import de.mts.beyondstorage.neoforge.component.GateConfigComponent;
import de.mts.beyondstorage.neoforge.component.ManualProcessingPattern;
import de.mts.beyondstorage.neoforge.menu.MachineGateMenu;
import de.mts.beyondstorage.neoforge.registry.ModBlockEntities;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.GateFilterMatcher;
import de.mts.beyondstorage.neoforge.runtime.LoadedGateEndpoint;
import de.mts.beyondstorage.neoforge.runtime.ManagedNetwork;
import de.mts.beyondstorage.neoforge.runtime.NetworkTopologyService;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Passive BlockEntity for {@link MachineGateBlock} with <strong>zero {@code BlockEntityTicker}</strong>.
 * Loaded gates register centrally in {@link BeyondStorageRuntimeManager} for prioritized 4-tick
 * item/fluid transfers, {@code ExternalGateRegistry} chunk-load tracking, and subnet uplinks.
 */
public class MachineGateBlockEntity extends BlockEntity implements MenuProvider, LoadedGateEndpoint {
    public static final int FILTER_SLOT_COUNT = GateConfigComponent.MAX_FILTERS;
    private static final Codec<List<ManualProcessingPattern>> PROCESSING_PATTERNS_CODEC =
            ManualProcessingPattern.CODEC.listOf(0, GateConfigComponent.MAX_PROCESSING_PATTERNS);

    private long gateId;
    private byte mode = GateMode.IMPORTER;
    private byte filterMode = GateConfigComponent.FILTER_MODE_WHITELIST;
    private int priority;
    private final @Nullable Identifier[] filterSlots = new Identifier[FILTER_SLOT_COUNT];
    private List<ManualProcessingPattern> processingPatterns = List.of();
    private boolean feBridgeEnabled;
    private long maxFeBridgePerTick = 1_000L;

    public MachineGateBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.MACHINE_GATE.get(), pos, state);
    }

    @Override
    public long getGateId() {
        return this.gateId;
    }

    @Override
    public BlockPos getHostPos() {
        return this.worldPosition;
    }

    @Override
    public byte getSideIndex() {
        return -1;
    }

    @Override
    public @Nullable ServerLevel getServerLevel() {
        return (this.level instanceof ServerLevel serverLevel) ? serverLevel : null;
    }

    @Override
    public boolean isEndpointValid() {
        return !isRemoved();
    }

    @Override
    public byte getMode() {
        return this.mode;
    }

    @Override
    public byte getFilterMode() {
        return this.filterMode;
    }

    @Override
    public int getPriority() {
        return this.priority;
    }

    @Override
    public boolean isFeBridgeEnabled() {
        return this.feBridgeEnabled;
    }

    @Override
    public long getMaxFeBridgePerTick() {
        return this.maxFeBridgePerTick;
    }

    @Override
    public Direction getFacing() {
        BlockState state = getBlockState();
        return state.hasProperty(MachineGateBlock.FACING) ? state.getValue(MachineGateBlock.FACING) : Direction.NORTH;
    }

    @Override
    public @Nullable Identifier getFilterSlot(int index) {
        return (index >= 0 && index < FILTER_SLOT_COUNT) ? this.filterSlots[index] : null;
    }

    @Override
    public List<Optional<Identifier>> exportOptionalFilters() {
        List<Optional<Identifier>> out = new ArrayList<>(FILTER_SLOT_COUNT);
        for (int i = 0; i < FILTER_SLOT_COUNT; i++) {
            out.add(Optional.ofNullable(this.filterSlots[i]));
        }
        return out;
    }

    @Override
    public List<Identifier> getActiveFilterIds() {
        List<Identifier> out = new ArrayList<>(FILTER_SLOT_COUNT);
        for (int i = 0; i < FILTER_SLOT_COUNT; i++) {
            if (this.filterSlots[i] != null) {
                out.add(this.filterSlots[i]);
            }
        }
        return out;
    }

    @Override
    public List<String> getActiveFilterStrings() {
        List<String> out = new ArrayList<>(FILTER_SLOT_COUNT);
        for (int i = 0; i < FILTER_SLOT_COUNT; i++) {
            if (this.filterSlots[i] != null) {
                out.add(this.filterSlots[i].toString());
            }
        }
        return out;
    }

    @Override
    public void setMode(byte mode, ServerLevel level) {
        byte clamped = GateMode.clamp(mode);
        if (this.mode != clamped) {
            this.mode = clamped;
            setChanged();
            syncToRuntime(level);
            refreshStatus(level);
        }
    }

    @Override
    public void toggleFilterMode(ServerLevel level) {
        this.filterMode = (this.filterMode == GateConfigComponent.FILTER_MODE_BLACKLIST)
                ? GateConfigComponent.FILTER_MODE_WHITELIST
                : GateConfigComponent.FILTER_MODE_BLACKLIST;
        setChanged();
        syncToRuntime(level);
        refreshStatus(level);
    }

    @Override
    public void adjustPriority(int delta, ServerLevel level) {
        int next = GateFilterMatcher.clampPriority(this.priority + delta);
        if (this.priority != next) {
            this.priority = next;
            setChanged();
            syncToRuntime(level);
            refreshStatus(level);
        }
    }

    @Override
    public void setFilterSlot(int index, @Nullable Identifier id, ServerLevel level) {
        if (index < 0 || index >= FILTER_SLOT_COUNT) {
            return;
        }
        if ((this.filterSlots[index] == null && id == null)
                || (this.filterSlots[index] != null && this.filterSlots[index].equals(id))) {
            return;
        }
        this.filterSlots[index] = id;
        setChanged();
        syncToRuntime(level);
        refreshStatus(level);
    }

    @Override
    public void toggleFeBridge(ServerLevel level) {
        this.feBridgeEnabled = !this.feBridgeEnabled;
        setChanged();
        syncToRuntime(level);
        refreshStatus(level);
    }

    private void refreshStatus(ServerLevel level) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime != null) {
            runtime.refreshEndpointStatus(level, this);
        }
    }

    @Override
    public MachineGateStatus getRuntimeStatus() {
        BlockState state = getBlockState();
        return state.hasProperty(MachineGateBlock.STATUS)
                ? state.getValue(MachineGateBlock.STATUS)
                : MachineGateStatus.OFFLINE;
    }

    @Override
    public void setRuntimeStatus(ServerLevel level, MachineGateStatus status) {
        setStatusState(level, status);
    }

    public void setStatusState(ServerLevel level, MachineGateStatus status) {
        BlockState state = getBlockState();
        if (state.is(getBlockState().getBlock())
                && state.hasProperty(MachineGateBlock.STATUS)
                && state.getValue(MachineGateBlock.STATUS) != status) {
            level.setBlock(this.worldPosition, state.setValue(MachineGateBlock.STATUS, status), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (this.level instanceof ServerLevel serverLevel) {
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime != null) {
                ensureGateId(runtime);
                syncToRuntime(serverLevel);
                runtime.registerLoadedGate(this);
            }
        }
    }

    @Override
    public void onChunkUnloaded() {
        if (this.level instanceof ServerLevel) {
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime != null && this.gateId > 0L) {
                runtime.unregisterLoadedGate(this.gateId);
            }
        }
        super.onChunkUnloaded();
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (this.level instanceof ServerLevel serverLevel) {
            BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
            if (runtime != null) {
                if (this.gateId > 0L) {
                    runtime.unregisterLoadedGate(this.gateId);
                }
                NodePos gPos = NodePos.of(serverLevel.dimension(), pos);
                runtime.runExclusiveBarrier(topo ->
                        topo.onNodeRemoved(gPos, runtime.getWorldAccess()));
            }
        }
        super.preRemoveSideEffects(pos, state);
    }

    private void ensureGateId(BeyondStorageRuntimeManager runtime) {
        if (this.gateId <= 0L) {
            Long allocated = runtime.withExclusiveBarrier(NetworkTopologyService::allocateGateId);
            if (allocated != null && allocated > 0L) {
                this.gateId = allocated;
                setChanged();
            }
        }
    }

    public void syncToRuntime(ServerLevel serverLevel) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            return;
        }
        ensureGateId(runtime);
        if (this.gateId <= 0L) {
            return;
        }
        NodePos gPos = NodePos.of(serverLevel.dimension(), this.worldPosition);
        NetworkTopologyService.GateNodeMeta meta = new NetworkTopologyService.GateNodeMeta(
                this.gateId,
                gPos,
                this.mode,
                this.priority,
                getActiveFilterStrings(),
                this.feBridgeEnabled,
                this.maxFeBridgePerTick,
                getFacing(),
                this.filterMode
        );
        runtime.runExclusiveBarrier(topo -> {
            topo.upsertGate(meta);
            topo.setGateChunkLoaded(this.gateId, true);
            ManagedNetwork net = topo.getNetworkAt(gPos);
            if (net != null) {
                topo.syncSubnetUplink(meta, net);
            }
        });
    }

    @Override
    public List<ManualProcessingPattern> getProcessingPatterns() {
        return this.processingPatterns;
    }

    public void setProcessingPatterns(@Nullable List<ManualProcessingPattern> patterns) {
        setProcessingPatterns(patterns, getServerLevel());
    }

    public void setProcessingPatterns(@Nullable List<ManualProcessingPattern> patterns, @Nullable ServerLevel level) {
        List<ManualProcessingPattern> next = normalizeProcessingPatterns(patterns);
        if (this.processingPatterns.equals(next)) {
            return;
        }
        this.processingPatterns = next;
        setChanged();
        if (level != null) {
            syncToRuntime(level);
            refreshStatus(level);
        }
    }

    private static List<ManualProcessingPattern> normalizeProcessingPatterns(
            @Nullable List<ManualProcessingPattern> patterns
    ) {
        if (patterns == null || patterns.isEmpty()) {
            return List.of();
        }
        if (patterns.size() > GateConfigComponent.MAX_PROCESSING_PATTERNS) {
            return List.copyOf(patterns.subList(0, GateConfigComponent.MAX_PROCESSING_PATTERNS));
        }
        return List.copyOf(patterns);
    }

    public boolean hasNonDefaultConfig() {
        if (this.mode != GateMode.IMPORTER
                || this.filterMode != GateConfigComponent.FILTER_MODE_WHITELIST
                || this.priority != 0
                || !this.processingPatterns.isEmpty()) {
            return true;
        }
        for (int i = 0; i < FILTER_SLOT_COUNT; i++) {
            if (this.filterSlots[i] != null) {
                return true;
            }
        }
        return false;
    }

    public GateConfigComponent toGateConfigComponent() {
        return new GateConfigComponent(
                this.mode,
                this.priority,
                getActiveFilterIds(),
                this.filterMode,
                this.processingPatterns
        );
    }

    public void applyGateConfigComponent(@Nullable GateConfigComponent cfg) {
        if (cfg == null) {
            return;
        }
        this.mode = GateMode.clamp(cfg.mode());
        this.filterMode = GateFilterMatcher.clampFilterMode(cfg.filterMode());
        this.priority = GateFilterMatcher.clampPriority(cfg.priority());
        Arrays.fill(this.filterSlots, null);
        List<Identifier> ids = cfg.filterIds();
        for (int i = 0; i < Math.min(FILTER_SLOT_COUNT, ids.size()); i++) {
            this.filterSlots[i] = ids.get(i);
        }
        this.processingPatterns = normalizeProcessingPatterns(cfg.processingPatterns());
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putLong("gate_id", this.gateId);
        output.putByte("mode", this.mode);
        output.putByte("filter_mode", this.filterMode);
        output.putInt("priority", this.priority);
        output.putBoolean("fe_bridge", this.feBridgeEnabled);
        output.putLong("max_fe_bridge", this.maxFeBridgePerTick);
        for (int i = 0; i < FILTER_SLOT_COUNT; i++) {
            Identifier id = this.filterSlots[i];
            if (id != null) {
                output.putString("filter_" + i, id.toString());
            }
        }
        if (!this.processingPatterns.isEmpty()) {
            output.store("processing_patterns", PROCESSING_PATTERNS_CODEC, this.processingPatterns);
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.gateId = input.getLongOr("gate_id", 0L);
        this.mode = GateMode.clamp(input.getByteOr("mode", GateMode.IMPORTER));
        this.filterMode = GateFilterMatcher.clampFilterMode(
                input.getByteOr("filter_mode", GateConfigComponent.FILTER_MODE_WHITELIST)
        );
        this.priority = GateFilterMatcher.clampPriority(input.getIntOr("priority", 0));
        this.feBridgeEnabled = input.getBooleanOr("fe_bridge", false);
        this.maxFeBridgePerTick = Math.max(0L, input.getLongOr("max_fe_bridge", 1_000L));
        Arrays.fill(this.filterSlots, null);
        for (int i = 0; i < FILTER_SLOT_COUNT; i++) {
            String raw = input.getStringOr("filter_" + i, "");
            if (!raw.isEmpty()) {
                this.filterSlots[i] = Identifier.tryParse(raw);
            }
        }
        this.processingPatterns = input.read("processing_patterns", PROCESSING_PATTERNS_CODEC)
                .map(MachineGateBlockEntity::normalizeProcessingPatterns)
                .orElse(List.of());
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (hasNonDefaultConfig()) {
            components.set(ModDataComponents.GATE_CONFIG.get(), toGateConfigComponent());
        }
    }

    @Override
    protected void applyImplicitComponents(DataComponentGetter components) {
        super.applyImplicitComponents(components);
        applyGateConfigComponent(components.get(ModDataComponents.GATE_CONFIG.get()));
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.beyondstorage.machine_gate");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new MachineGateMenu(containerId, playerInventory, this);
    }
}
