package de.mts.beyondstorage.neoforge.hardware;

import de.mts.beyondstorage.neoforge.component.BladeHardwareComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareCategory;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.AssembledBladeResult;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.AssembledServerResult;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchLayout;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchMode;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchSnapshot;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BladeSlotInput;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.DriveSlotInput;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.NewlyAllocatedDrive;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.UnpackedBladePlan;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.UnpackedServerPlan;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Shared, reentrancy-guarded 99-slot lifecycle controller for {@code beyondstorage:server_bench}.
 *
 * <p>Owns the {@code suppressNextUnpack} guard, {@code editingExistingServer} flag, automatic
 * unpack eligibility checks (for both {@code server_1u..4u} and populated {@code blade_node_*}),
 * save/load sanitization, assembly completion, and Shift-click target routing so
 * {@code ServerBenchBlockEntity}, {@code ServerBenchMenu}, and headless regression tests all
 * execute the exact same state machine.
 */
public final class ServerBenchStateController<S> {
    public enum UnpackBlockState {
        NONE,
        SERVER,
        BLADE
    }

    public record SlotRange(int startInclusive, int endExclusive) {
    }

    public interface SlotStore<S> {
        S getItem(int slot);

        void setItemRaw(int slot, S stack);
    }

    public interface StackAdapter<S> {
        S empty();

        boolean isEmpty(S stack);

        S copy(S stack);

        S copyWithCount(S stack, int count);

        boolean isSameItemSameComponents(S a, S b);

        @Nullable Identifier itemIdOf(S stack);

        S createStack(Identifier itemId);

        @Nullable ServerHardwareComponent getServerHardware(S stack);

        S withServerHardware(S stack, ServerHardwareComponent component);

        @Nullable BladeHardwareComponent getBladeHardware(S stack);

        S withBladeHardware(S stack, BladeHardwareComponent component);

        S withoutBladeHardware(S stack);

        long getDrivePartitionId(S stack);

        S withDrivePartition(S stack, long partitionId);

        boolean isBezel(S stack);
    }

    private final SlotStore<S> store;
    private final StackAdapter<S> adapter;

    private boolean loading;
    private boolean unpackingGuard;
    private boolean editingExistingServer;
    private boolean suppressNextUnpack;
    private int storagePriority;
    private String customServerName = "";
    private S guardedOutputSnapshot;

    public ServerBenchStateController(SlotStore<S> store, StackAdapter<S> adapter) {
        this.store = Objects.requireNonNull(store, "store");
        this.adapter = Objects.requireNonNull(adapter, "adapter");
        this.guardedOutputSnapshot = adapter.empty();
    }

    public boolean isLoading() {
        return this.loading;
    }

    public void setLoading(boolean loading) {
        this.loading = loading;
    }

    public boolean isUnpackingGuardActive() {
        return this.unpackingGuard;
    }

    public boolean isEditingExistingServer() {
        return this.editingExistingServer;
    }

    public void setEditingExistingServer(boolean editingExistingServer) {
        this.editingExistingServer = editingExistingServer;
    }

    public boolean isSuppressNextUnpack() {
        return this.suppressNextUnpack;
    }

    public int getStoragePriority() {
        return this.storagePriority;
    }

    public void setStoragePriority(int priority) {
        this.storagePriority = Math.clamp(
                priority,
                ServerHardwareComponent.MIN_STORAGE_PRIORITY,
                ServerHardwareComponent.MAX_STORAGE_PRIORITY
        );
    }

    public String getCustomServerName() {
        return this.customServerName;
    }

    public void setCustomServerName(String customServerName) {
        this.customServerName = de.mts.beyondstorage.core.rack.ServerIdentity.sanitizeCustomName(customServerName);
    }

    public void adjustStoragePriority(int delta) {
        setStoragePriority(this.storagePriority + delta);
    }

    /**
     * Direct setter used only for client-side {@code DataSlot} sync or local fallback mirrors.
     * Clears {@code guardedOutputSnapshot} when disabling suppression.
     */
    public void setSuppressNextUnpack(boolean suppressNextUnpack) {
        this.suppressNextUnpack = suppressNextUnpack;
        if (!suppressNextUnpack) {
            this.guardedOutputSnapshot = this.adapter.empty();
        }
    }

    /**
     * Must be invoked whenever a stack is explicitly written to {@code slot} on the underlying
     * container outside loading and atomic unpack/build operations.
     */
    public void onSlotSet(int slot, S stack) {
        if (this.loading || this.unpackingGuard) {
            return;
        }
        if (slot == ServerBenchEngine.SLOT_BASE) {
            // Any explicit placement/swap into Slot 0 (even an identical server copy) ends the
            // suppression attached to the previous freshly built output.
            this.suppressNextUnpack = false;
            this.guardedOutputSnapshot = this.adapter.empty();
            if (this.adapter.isEmpty(stack)) {
                this.editingExistingServer = false;
            }
        }
    }

    /**
     * Must be invoked whenever an item is removed from {@code slot} outside loading/unpacking.
     */
    public void onSlotRemoved(int slot) {
        if (this.loading || this.unpackingGuard) {
            return;
        }
        if (slot == ServerBenchEngine.SLOT_BASE && this.adapter.isEmpty(this.store.getItem(ServerBenchEngine.SLOT_BASE))) {
            clearSuppressionAndEditState();
        }
    }

    /**
     * Must be invoked when the entire container is cleared outside loading/unpacking.
     */
    public void onCleared() {
        if (this.loading || this.unpackingGuard) {
            return;
        }
        clearSuppressionAndEditState();
    }

    /**
     * Reconciles {@code suppressNextUnpack} and {@code editingExistingServer} against the live
     * contents of Slot 0 (catching in-place {@code setCount(0)} / {@code shrink()} mutations).
     *
     * @return {@code true} if any persisted flag changed.
     */
    public boolean sanitizeSuppressAgainstBaseSlot() {
        S base = this.store.getItem(ServerBenchEngine.SLOT_BASE);
        if (this.adapter.isEmpty(base)) {
            boolean changed = this.suppressNextUnpack || this.editingExistingServer || !this.adapter.isEmpty(this.guardedOutputSnapshot);
            clearSuppressionAndEditState();
            return changed;
        }
        if (this.suppressNextUnpack) {
            if (this.adapter.isEmpty(this.guardedOutputSnapshot)
                    || !this.adapter.isSameItemSameComponents(base, this.guardedOutputSnapshot)) {
                this.suppressNextUnpack = false;
                this.guardedOutputSnapshot = this.adapter.empty();
                return true;
            }
        }
        return false;
    }

    /**
     * Restores persisted flags after {@code loadAdditional} and enforces Invariant 1:
     * {@code suppressNextUnpack} is kept {@code true} only if Slot 0 still holds an unpackable
     * assembled server or populated blade node.
     */
    public void onLoadSanitize(boolean loadedEditing, boolean loadedSuppress, @Nullable HardwareLookup lookup) {
        this.editingExistingServer = loadedEditing;
        S base = this.store.getItem(ServerBenchEngine.SLOT_BASE);
        if (this.adapter.isEmpty(base)) {
            clearSuppressionAndEditState();
            return;
        }
        boolean eligible = isUnpackableServerStack(base) || isUnpackableBladeStack(base, lookup);
        if (!loadedSuppress || !eligible) {
            this.suppressNextUnpack = false;
            this.guardedOutputSnapshot = this.adapter.empty();
        } else {
            this.suppressNextUnpack = true;
            this.guardedOutputSnapshot = this.adapter.copy(base);
        }
    }

    /**
     * Checks whether all matrix slots {@code 1..98} (board, CPUs/blades, RAM, expansion, drives,
     * and cosmetic bezel slot {@code 98}) are completely empty.
     */
    public boolean areMatrixSlotsEmpty() {
        for (int i = 1; i < ServerBenchEngine.TOTAL_PERSISTED_SLOTS; i++) {
            if (!this.adapter.isEmpty(this.store.getItem(i))) {
                return false;
            }
        }
        return true;
    }

    public boolean isUnpackableServerStack(S stack) {
        if (this.adapter.isEmpty(stack)) {
            return false;
        }
        Identifier id = this.adapter.itemIdOf(stack);
        return ServerBenchEngine.isAssembledServerItemId(id)
                && this.adapter.getServerHardware(stack) != null;
    }

    public boolean isUnpackableBladeStack(S stack, @Nullable HardwareLookup lookup) {
        if (this.adapter.isEmpty(stack)) {
            return false;
        }
        BladeHardwareComponent bladeHw = this.adapter.getBladeHardware(stack);
        if (bladeHw == null || (bladeHw.cpuIds().isEmpty() && bladeHw.ramIds().isEmpty())) {
            return false;
        }
        return isBladeItemId(this.adapter.itemIdOf(stack), lookup);
    }

    /**
     * Returns whether Slot 0 holds an unpackable server or populated blade that is currently
     * prevented from unpacking solely because at least one slot in {@code 1..98} is occupied.
     */
    public UnpackBlockState getUnpackBlockState(@Nullable HardwareLookup lookup) {
        if (this.suppressNextUnpack || areMatrixSlotsEmpty()) {
            return UnpackBlockState.NONE;
        }
        S base = this.store.getItem(ServerBenchEngine.SLOT_BASE);
        if (isUnpackableServerStack(base)) {
            return UnpackBlockState.SERVER;
        }
        if (isUnpackableBladeStack(base, lookup)) {
            return UnpackBlockState.BLADE;
        }
        return UnpackBlockState.NONE;
    }

    /**
     * Reentrancy-safe central unpack trigger. Atomically expands an assembled {@code server_1u..4u}
     * or populated {@code blade_node_*} in Slot 0 whenever {@code !suppressNextUnpack} and all
     * matrix slots {@code 1..98} are empty.
     *
     * @return {@code true} if an unpack was executed.
     */
    public boolean tryAutoUnpackIfEligible(@Nullable HardwareLookup lookup) {
        if (this.loading || this.unpackingGuard || lookup == null) {
            return false;
        }

        S base = this.store.getItem(ServerBenchEngine.SLOT_BASE);
        if (this.adapter.isEmpty(base)) {
            clearSuppressionAndEditState();
            return false;
        }

        if (this.suppressNextUnpack) {
            if (!this.adapter.isEmpty(this.guardedOutputSnapshot)
                    && this.adapter.isSameItemSameComponents(base, this.guardedOutputSnapshot)) {
                return false;
            }
            this.suppressNextUnpack = false;
            this.guardedOutputSnapshot = this.adapter.empty();
        }

        if (!areMatrixSlotsEmpty()) {
            return false;
        }

        // 1. Assembled server (server_1u..4u + SERVER_HARDWARE)
        if (isUnpackableServerStack(base)) {
            ServerHardwareComponent serverHw = this.adapter.getServerHardware(base);
            if (serverHw == null) {
                return false;
            }
            UnpackedServerPlan plan = ServerBenchEngine.unpackServer(serverHw, lookup);
            S chassisStack = this.adapter.createStack(plan.chassisId());
            if (this.adapter.isEmpty(chassisStack)) {
                return false;
            }

            this.unpackingGuard = true;
            try {
                this.store.setItemRaw(ServerBenchEngine.SLOT_BASE, chassisStack);
                if (plan.boardId() != null) {
                    S boardStack = this.adapter.createStack(plan.boardId());
                    if (!this.adapter.isEmpty(boardStack)) {
                        this.store.setItemRaw(ServerBenchEngine.SLOT_BOARD, boardStack);
                    }
                }
                BladeSlotInput[] cpusOrBlades = plan.cpuOrBladeSlots();
                for (int i = 0; i < cpusOrBlades.length; i++) {
                    BladeSlotInput entry = cpusOrBlades[i];
                    if (entry == null) {
                        continue;
                    }
                    S st = this.adapter.createStack(entry.itemId());
                    if (!this.adapter.isEmpty(st)) {
                        if (entry.bladeHardware().isPresent()) {
                            st = this.adapter.withBladeHardware(st, entry.bladeHardware().get());
                        }
                        this.store.setItemRaw(ServerBenchEngine.SLOT_CPU_START + i, st);
                    }
                }
                Identifier[] rams = plan.ramSlots();
                for (int i = 0; i < rams.length; i++) {
                    if (rams[i] != null) {
                        S st = this.adapter.createStack(rams[i]);
                        if (!this.adapter.isEmpty(st)) {
                            this.store.setItemRaw(ServerBenchEngine.SLOT_RAM_START + i, st);
                        }
                    }
                }
                Identifier[] exps = plan.expansionSlots();
                for (int i = 0; i < exps.length; i++) {
                    if (exps[i] != null) {
                        S st = this.adapter.createStack(exps[i]);
                        if (!this.adapter.isEmpty(st)) {
                            this.store.setItemRaw(ServerBenchEngine.SLOT_EXP_START + i, st);
                        }
                    }
                }
                DriveSlotInput[] drives = plan.driveSlots();
                for (int i = 0; i < drives.length; i++) {
                    DriveSlotInput drive = drives[i];
                    if (drive == null) {
                        continue;
                    }
                    S st = this.adapter.createStack(drive.itemId());
                    if (!this.adapter.isEmpty(st)) {
                        if (drive.partitionId() > 0L) {
                            st = this.adapter.withDrivePartition(st, drive.partitionId());
                        }
                        this.store.setItemRaw(ServerBenchEngine.SLOT_DRIVE_START + i, st);
                    }
                }
                Optional<Identifier> bezelId = ServerBenchEngine.bezelToMaterialize(serverHw);
                if (bezelId.isPresent()) {
                    S bezelStack = this.adapter.createStack(bezelId.get());
                    if (!this.adapter.isEmpty(bezelStack)) {
                        this.store.setItemRaw(ServerBenchEngine.SLOT_BEZEL, bezelStack);
                    }
                }
                Identifier[] fronts = plan.frontSlots();
                for (int i = 0; i < fronts.length; i++) {
                    if (fronts[i] != null && !HardwareProfileValidator.isBlankFrontModule(fronts[i])) {
                        S frontStack = this.adapter.createStack(fronts[i]);
                        if (!this.adapter.isEmpty(frontStack)) {
                            this.store.setItemRaw(ServerBenchEngine.SLOT_FRONT_START + i, frontStack);
                        }
                    }
                }
                this.storagePriority = plan.storagePriority();
                this.customServerName = plan.customName();
                this.editingExistingServer = true;
                this.suppressNextUnpack = false;
                this.guardedOutputSnapshot = this.adapter.empty();
            } finally {
                this.unpackingGuard = false;
            }
            return true;
        }

        // 2. Populated blade node (blade_node_* + non-empty BLADE_HARDWARE)
        if (isUnpackableBladeStack(base, lookup)) {
            Identifier baseId = this.adapter.itemIdOf(base);
            BladeHardwareComponent bladeHw = this.adapter.getBladeHardware(base);
            if (baseId == null || bladeHw == null) {
                return false;
            }
            UnpackedBladePlan plan = ServerBenchEngine.unpackBlade(baseId, bladeHw);

            this.unpackingGuard = true;
            try {
                S strippedBlade = this.adapter.withoutBladeHardware(this.adapter.copyWithCount(base, 1));
                this.store.setItemRaw(ServerBenchEngine.SLOT_BASE, strippedBlade);

                Identifier[] cpus = plan.cpuSlots();
                for (int i = 0; i < cpus.length; i++) {
                    if (cpus[i] != null) {
                        S st = this.adapter.createStack(cpus[i]);
                        if (!this.adapter.isEmpty(st)) {
                            this.store.setItemRaw(ServerBenchEngine.SLOT_CPU_START + i, st);
                        }
                    }
                }
                Identifier[] rams = plan.ramSlots();
                for (int i = 0; i < rams.length; i++) {
                    if (rams[i] != null) {
                        S st = this.adapter.createStack(rams[i]);
                        if (!this.adapter.isEmpty(st)) {
                            this.store.setItemRaw(ServerBenchEngine.SLOT_RAM_START + i, st);
                        }
                    }
                }
                this.editingExistingServer = true;
                this.suppressNextUnpack = false;
                this.guardedOutputSnapshot = this.adapter.empty();
            } finally {
                this.unpackingGuard = false;
            }
            return true;
        }

        return false;
    }

    /**
     * Atomically clears consumed slots, stores the newly assembled server/blade into Slot 0,
     * and engages {@code suppressNextUnpack = true} exclusively for that output stack.
     */
    public void installAssembledOutput(S resultStack, Runnable clearConsumedSlots) {
        this.unpackingGuard = true;
        try {
            clearConsumedSlots.run();
            this.suppressNextUnpack = true;
            this.guardedOutputSnapshot = this.adapter.copy(resultStack);
            this.editingExistingServer = false;
            this.store.setItemRaw(ServerBenchEngine.SLOT_BASE, resultStack);
        } finally {
            this.unpackingGuard = false;
        }
    }

    /**
     * Builds a pure {@link BenchSnapshot} from the current container slots {@code 0..102}.
     */
    public BenchSnapshot buildSnapshot() {
        Identifier baseId = this.adapter.itemIdOf(this.store.getItem(ServerBenchEngine.SLOT_BASE));
        Identifier boardId = this.adapter.itemIdOf(this.store.getItem(ServerBenchEngine.SLOT_BOARD));

        BladeSlotInput[] cpusOrBlades = new BladeSlotInput[ServerBenchEngine.CPU_SLOT_COUNT];
        for (int i = 0; i < ServerBenchEngine.CPU_SLOT_COUNT; i++) {
            S st = this.store.getItem(ServerBenchEngine.SLOT_CPU_START + i);
            if (!this.adapter.isEmpty(st)) {
                Identifier id = this.adapter.itemIdOf(st);
                if (id != null) {
                    cpusOrBlades[i] = new BladeSlotInput(id, Optional.ofNullable(this.adapter.getBladeHardware(st)));
                }
            }
        }

        Identifier[] rams = new Identifier[ServerBenchEngine.RAM_SLOT_COUNT];
        for (int i = 0; i < ServerBenchEngine.RAM_SLOT_COUNT; i++) {
            rams[i] = this.adapter.itemIdOf(this.store.getItem(ServerBenchEngine.SLOT_RAM_START + i));
        }

        Identifier[] exps = new Identifier[ServerBenchEngine.EXP_SLOT_COUNT];
        for (int i = 0; i < ServerBenchEngine.EXP_SLOT_COUNT; i++) {
            exps[i] = this.adapter.itemIdOf(this.store.getItem(ServerBenchEngine.SLOT_EXP_START + i));
        }

        DriveSlotInput[] drives = new DriveSlotInput[ServerBenchEngine.DRIVE_SLOT_COUNT];
        for (int i = 0; i < ServerBenchEngine.DRIVE_SLOT_COUNT; i++) {
            S st = this.store.getItem(ServerBenchEngine.SLOT_DRIVE_START + i);
            if (!this.adapter.isEmpty(st)) {
                Identifier id = this.adapter.itemIdOf(st);
                if (id != null) {
                    drives[i] = new DriveSlotInput(id, this.adapter.getDrivePartitionId(st), i);
                }
            }
        }

        S bezelStack = this.store.getItem(ServerBenchEngine.SLOT_BEZEL);
        Optional<Identifier> bezelId = (!this.adapter.isEmpty(bezelStack) && this.adapter.isBezel(bezelStack))
                ? Optional.ofNullable(this.adapter.itemIdOf(bezelStack))
                : Optional.empty();

        Identifier[] fronts = new Identifier[ServerBenchEngine.FRONT_SLOT_COUNT];
        for (int i = 0; i < ServerBenchEngine.FRONT_SLOT_COUNT; i++) {
            S st = this.store.getItem(ServerBenchEngine.SLOT_FRONT_START + i);
            if (!this.adapter.isEmpty(st)) {
                fronts[i] = this.adapter.itemIdOf(st);
            }
        }

        return new BenchSnapshot(baseId, boardId, cpusOrBlades, rams, exps, drives, bezelId, fronts, this.storagePriority, this.customServerName);
    }

    /**
     * Executes {@code [BUILD SERVER]} / {@code [SAVE SERVER]} / {@code [SAVE BLADE]} atomically.
     *
     * @return {@code true} if an assembled output was produced and installed in Slot 0.
     */
    public boolean buildOrSave(
            HardwareLookup lookup,
            ScalingSnapshot scaling,
            LongSupplier partitionAllocator,
            Consumer<List<NewlyAllocatedDrive>> onNewDrivesAllocated
    ) {
        Objects.requireNonNull(lookup, "lookup");
        Objects.requireNonNull(partitionAllocator, "partitionAllocator");
        Objects.requireNonNull(onNewDrivesAllocated, "onNewDrivesAllocated");

        if (getUnpackBlockState(lookup) != UnpackBlockState.NONE) {
            return false;
        }

        BenchSnapshot snapshot = buildSnapshot();
        BenchMode mode = ServerBenchEngine.detectMode(snapshot.baseId(), lookup);

        if (mode == BenchMode.SERVER_MODE) {
            AssembledServerResult dryRun = ServerBenchEngine.previewServer(snapshot, lookup, scaling);
            if (!dryRun.valid()) {
                return false;
            }
            AssembledServerResult assembled = ServerBenchEngine.assembleServer(
                    snapshot, lookup, scaling, partitionAllocator
            );
            if (!assembled.valid() || assembled.targetItemId() == null || assembled.component() == null) {
                return false;
            }
            S targetStack = this.adapter.createStack(assembled.targetItemId());
            if (this.adapter.isEmpty(targetStack)) {
                return false;
            }
            List<NewlyAllocatedDrive> newDrives = assembled.newlyAllocatedDrives();
            if (!newDrives.isEmpty()) {
                onNewDrivesAllocated.accept(newDrives);
            }

            S bezelStack = this.store.getItem(ServerBenchEngine.SLOT_BEZEL);
            Identifier bezelItemId = (!this.adapter.isEmpty(bezelStack) && this.adapter.isBezel(bezelStack))
                    ? this.adapter.itemIdOf(bezelStack)
                    : null;
            ServerHardwareComponent finalComponent = ServerBenchEngine.attachBezel(assembled.component(), bezelItemId);
            boolean bezelConsumed = finalComponent.bezelId().isPresent();
            S resultStack = this.adapter.withServerHardware(targetStack, finalComponent);

            installAssembledOutput(resultStack, () -> {
                for (int i = 0; i < ServerBenchEngine.TOTAL_BENCH_SLOTS; i++) {
                    this.store.setItemRaw(i, this.adapter.empty());
                }
                if (bezelConsumed) {
                    this.store.setItemRaw(ServerBenchEngine.SLOT_BEZEL, this.adapter.empty());
                }
                for (int i = ServerBenchEngine.SLOT_FRONT_START; i < ServerBenchEngine.TOTAL_PERSISTED_SLOTS; i++) {
                    this.store.setItemRaw(i, this.adapter.empty());
                }
                this.storagePriority = 0;
                this.customServerName = "";
            });
            return true;
        }

        if (mode == BenchMode.BLADE_MODE) {
            AssembledBladeResult assembled = ServerBenchEngine.assembleBlade(snapshot, lookup, scaling);
            if (!assembled.valid() || assembled.targetBladeId() == null || assembled.component() == null) {
                return false;
            }
            S targetBlade = this.adapter.createStack(assembled.targetBladeId());
            if (this.adapter.isEmpty(targetBlade)) {
                return false;
            }
            S resultStack = this.adapter.withBladeHardware(targetBlade, assembled.component());

            installAssembledOutput(resultStack, () -> {
                // Consume only blade-relevant slots; leave any stray inactive slots (incl. bezel & front) intact.
                this.store.setItemRaw(ServerBenchEngine.SLOT_BASE, this.adapter.empty());
                for (int i = ServerBenchEngine.SLOT_CPU_START; i < ServerBenchEngine.SLOT_RAM_START; i++) {
                    this.store.setItemRaw(i, this.adapter.empty());
                }
                for (int i = ServerBenchEngine.SLOT_RAM_START; i < ServerBenchEngine.SLOT_EXP_START; i++) {
                    this.store.setItemRaw(i, this.adapter.empty());
                }
            });
            return true;
        }

        return false;
    }

    /**
     * Resolves the target bench slot range for Shift-clicking {@code stack} from the player inventory.
     */
    public @Nullable SlotRange quickMoveTargetRange(S stack, BenchLayout layout, HardwareLookup lookup) {
        if (this.adapter.isEmpty(stack)) {
            return null;
        }
        if (this.adapter.isBezel(stack)) {
            if (!ServerBenchPersistenceLogic.isBezelSlotActive(layout.mode())) {
                return null;
            }
            return new SlotRange(ServerBenchEngine.SLOT_BEZEL, ServerBenchEngine.SLOT_BEZEL + 1);
        }
        Identifier id = this.adapter.itemIdOf(stack);
        if (id == null) {
            return null;
        }
        // Assembled server always targets Slot 0.
        if (isUnpackableServerStack(stack)) {
            return new SlotRange(ServerBenchEngine.SLOT_BASE, ServerBenchEngine.SLOT_BASE + 1);
        }
        HardwareCategory cat = lookup.findByItem(id)
                .flatMap(HardwareDefinition::parsedCategory)
                .orElse(null);
        if (cat == null) {
            return null;
        }
        return switch (cat) {
            case CHASSIS -> new SlotRange(ServerBenchEngine.SLOT_BASE, ServerBenchEngine.SLOT_BASE + 1);
            case BLADE -> {
                if (layout.mode() == BenchMode.SERVER_MODE && layout.bladeBackplane()) {
                    yield new SlotRange(ServerBenchEngine.SLOT_CPU_START, ServerBenchEngine.SLOT_RAM_START);
                }
                yield new SlotRange(ServerBenchEngine.SLOT_BASE, ServerBenchEngine.SLOT_BASE + 1);
            }
            case BOARD -> new SlotRange(ServerBenchEngine.SLOT_BOARD, ServerBenchEngine.SLOT_BOARD + 1);
            case CPU -> new SlotRange(ServerBenchEngine.SLOT_CPU_START, ServerBenchEngine.SLOT_RAM_START);
            case RAM -> new SlotRange(ServerBenchEngine.SLOT_RAM_START, ServerBenchEngine.SLOT_EXP_START);
            case GPU, EXPANSION_CARD -> new SlotRange(ServerBenchEngine.SLOT_EXP_START, ServerBenchEngine.SLOT_DRIVE_START);
            case DRIVE -> new SlotRange(ServerBenchEngine.SLOT_DRIVE_START, ServerBenchEngine.TOTAL_BENCH_SLOTS);
            case FRONT_MODULE -> layout.activeFrontSlots() > 0
                    ? new SlotRange(ServerBenchEngine.SLOT_FRONT_START, ServerBenchEngine.SLOT_FRONT_START + layout.activeFrontSlots())
                    : null;
            default -> null;
        };
    }

    public static boolean isBladeItemId(@Nullable Identifier itemId, @Nullable HardwareLookup lookup) {
        if (itemId == null) {
            return false;
        }
        if (lookup != null) {
            Optional<HardwareCategory> cat = lookup.findByItem(itemId).flatMap(HardwareDefinition::parsedCategory);
            if (cat.isPresent()) {
                return cat.get() == HardwareCategory.BLADE;
            }
        }
        return itemId.getNamespace().equals("beyondstorage") && itemId.getPath().startsWith("blade_node_");
    }

    private void clearSuppressionAndEditState() {
        this.suppressNextUnpack = false;
        this.guardedOutputSnapshot = this.adapter.empty();
        this.editingExistingServer = false;
        this.storagePriority = 0;
        this.customServerName = "";
    }
}
