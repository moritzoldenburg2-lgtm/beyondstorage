package de.mts.beyondstorage.neoforge.blockentity;

import com.mojang.serialization.Codec;
import de.mts.beyondstorage.neoforge.block.GateMode;
import de.mts.beyondstorage.neoforge.block.MachineGateStatus;
import de.mts.beyondstorage.neoforge.component.GateConfigComponent;
import de.mts.beyondstorage.neoforge.component.ManualProcessingPattern;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.registry.ModItems;
import de.mts.beyondstorage.neoforge.runtime.GateFilterMatcher;
import de.mts.beyondstorage.neoforge.runtime.LoadedGateEndpoint;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Single directional {@code machine_gate} bus attachment mounted on one of the 6 faces of a
 * {@link NetworkCableBlockEntity}. Stores mode, filter, priority, and FE-bridge settings,
 * persists into the host cable's NBT, and implements {@link LoadedGateEndpoint}.
 */
public final class MachineGateAttachment implements LoadedGateEndpoint {
    public static final int FILTER_SLOT_COUNT = GateConfigComponent.MAX_FILTERS;
    private static final Codec<List<ManualProcessingPattern>> PROCESSING_PATTERNS_CODEC =
            ManualProcessingPattern.CODEC.listOf(0, GateConfigComponent.MAX_PROCESSING_PATTERNS);

    private final @Nullable NetworkCableBlockEntity host;
    private final Direction side;
    private long gateId;
    private byte mode = GateMode.IMPORTER;
    private byte filterMode = GateConfigComponent.FILTER_MODE_WHITELIST;
    private int priority;
    private final @Nullable Identifier[] filterSlots = new Identifier[FILTER_SLOT_COUNT];
    private List<ManualProcessingPattern> processingPatterns = List.of();
    private boolean feBridgeEnabled;
    private long maxFeBridgePerTick = 1_000L;
    private MachineGateStatus runtimeStatus = MachineGateStatus.OFFLINE;

    public MachineGateAttachment(@Nullable NetworkCableBlockEntity host, Direction side) {
        this.host = host;
        this.side = Objects.requireNonNull(side, "side");
    }

    public MachineGateAttachment(Direction side) {
        this(null, side);
    }

    /**
     * Pure status computation shared by live runtime refresh and headless unit tests.
     */
    public static MachineGateStatus computeExpectedStatus(
            boolean connected,
            boolean powered,
            boolean hasPortDeficit,
            boolean targetReady,
            byte mode,
            byte filterMode,
            @Nullable List<Identifier> activeFilters
    ) {
        if (!connected || !powered) {
            return MachineGateStatus.OFFLINE;
        }
        if (hasPortDeficit) {
            return MachineGateStatus.NO_PORT;
        }
        if (mode == GateMode.EXPORTER && GateFilterMatcher.isExporterPaused(filterMode, activeFilters)) {
            return MachineGateStatus.PAUSED;
        }
        if (!targetReady) {
            return MachineGateStatus.PAUSED;
        }
        return MachineGateStatus.ACTIVE;
    }

    @Override
    public long getGateId() {
        return this.gateId;
    }

    public void setGateId(long gateId) {
        this.gateId = gateId;
    }

    @Override
    public BlockPos getHostPos() {
        return (this.host != null) ? this.host.getBlockPos() : BlockPos.ZERO;
    }

    @Override
    public Direction getFacing() {
        return this.side;
    }

    @Override
    public byte getSideIndex() {
        return (byte) this.side.get3DDataValue();
    }

    @Override
    public @Nullable ServerLevel getServerLevel() {
        return (this.host != null && this.host.getLevel() instanceof ServerLevel serverLevel) ? serverLevel : null;
    }

    @Override
    public boolean isEndpointValid() {
        return this.host != null
                && !this.host.isRemoved()
                && this.host.getAttachment(this.side) == this;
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
            notifyConfigChanged(level);
        }
    }

    @Override
    public void toggleFilterMode(ServerLevel level) {
        this.filterMode = (this.filterMode == GateConfigComponent.FILTER_MODE_BLACKLIST)
                ? GateConfigComponent.FILTER_MODE_WHITELIST
                : GateConfigComponent.FILTER_MODE_BLACKLIST;
        notifyConfigChanged(level);
    }

    @Override
    public void adjustPriority(int delta, ServerLevel level) {
        int next = GateFilterMatcher.clampPriority(this.priority + delta);
        if (this.priority != next) {
            this.priority = next;
            notifyConfigChanged(level);
        }
    }

    @Override
    public void setFilterSlot(int index, @Nullable Identifier id, ServerLevel level) {
        if (index < 0 || index >= FILTER_SLOT_COUNT) {
            return;
        }
        if (Objects.equals(this.filterSlots[index], id)) {
            return;
        }
        this.filterSlots[index] = id;
        notifyConfigChanged(level);
    }

    @Override
    public void toggleFeBridge(ServerLevel level) {
        this.feBridgeEnabled = !this.feBridgeEnabled;
        notifyConfigChanged(level);
    }

    @Override
    public MachineGateStatus getRuntimeStatus() {
        return this.runtimeStatus;
    }

    @Override
    public void setRuntimeStatus(ServerLevel level, MachineGateStatus status) {
        MachineGateStatus next = (status == null) ? MachineGateStatus.OFFLINE : status;
        if (this.runtimeStatus != next) {
            this.runtimeStatus = next;
            if (this.host != null) {
                this.host.onAttachmentVisualChanged();
            }
        }
    }

    /**
     * Updates cached client-side status without triggering server dirty/sync packets.
     */
    void setStatusSilent(MachineGateStatus status) {
        this.runtimeStatus = (status == null) ? MachineGateStatus.OFFLINE : status;
    }

    private void notifyConfigChanged(ServerLevel level) {
        if (this.host != null) {
            this.host.onAttachmentConfigChanged(this, level);
        }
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
        if (level != null) {
            notifyConfigChanged(level);
        } else if (this.host != null) {
            this.host.setChanged();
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

    public ItemStack createDroppedStack() {
        ItemStack stack = new ItemStack(ModItems.MACHINE_GATE.get());
        if (hasNonDefaultConfig()) {
            stack.set(ModDataComponents.GATE_CONFIG.get(), toGateConfigComponent());
        }
        return stack;
    }

    public void save(ValueOutput output) {
        String p = keyPrefix();
        output.putLong(p + "gate_id", this.gateId);
        output.putByte(p + "mode", this.mode);
        output.putByte(p + "filter_mode", this.filterMode);
        output.putInt(p + "priority", this.priority);
        output.putBoolean(p + "fe_bridge", this.feBridgeEnabled);
        output.putLong(p + "max_fe_bridge", this.maxFeBridgePerTick);
        output.putByte(p + "status", this.runtimeStatus.code());
        for (int i = 0; i < FILTER_SLOT_COUNT; i++) {
            Identifier id = this.filterSlots[i];
            if (id != null) {
                output.putString(p + "filter_" + i, id.toString());
            }
        }
        if (!this.processingPatterns.isEmpty()) {
            output.store(p + "processing_patterns", PROCESSING_PATTERNS_CODEC, this.processingPatterns);
        }
    }

    public void load(ValueInput input) {
        String p = keyPrefix();
        this.gateId = input.getLongOr(p + "gate_id", 0L);
        this.mode = GateMode.clamp(input.getByteOr(p + "mode", GateMode.IMPORTER));
        this.filterMode = GateFilterMatcher.clampFilterMode(
                input.getByteOr(p + "filter_mode", GateConfigComponent.FILTER_MODE_WHITELIST)
        );
        this.priority = GateFilterMatcher.clampPriority(input.getIntOr(p + "priority", 0));
        this.feBridgeEnabled = input.getBooleanOr(p + "fe_bridge", false);
        this.maxFeBridgePerTick = Math.max(0L, input.getLongOr(p + "max_fe_bridge", 1_000L));
        this.runtimeStatus = MachineGateStatus.fromCode(input.getByteOr(p + "status", MachineGateStatus.OFFLINE.code()));
        Arrays.fill(this.filterSlots, null);
        for (int i = 0; i < FILTER_SLOT_COUNT; i++) {
            String raw = input.getStringOr(p + "filter_" + i, "");
            if (!raw.isEmpty()) {
                this.filterSlots[i] = Identifier.tryParse(raw);
            }
        }
        this.processingPatterns = input.read(p + "processing_patterns", PROCESSING_PATTERNS_CODEC)
                .map(MachineGateAttachment::normalizeProcessingPatterns)
                .orElse(List.of());
    }

    private String keyPrefix() {
        return "bus_" + this.side.get3DDataValue() + "_";
    }
}
