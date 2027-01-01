package de.mts.beyondstorage.neoforge.hardware;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.hardware.RiserCageSpec;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.neoforge.component.BladeHardwareComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareCategory;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongSupplier;

/**
 * Pure, FML-free hardware configurator engine backing {@code server_bench}.
 *
 * <p>Handles dynamic slot limits (standard motherboards, blade backplanes, standalone blade nodes,
 * and dual-slot GPU blocking), non-destructive unpack plans for assembled servers/blades, and
 * partition-preserving assembly &amp; validation.
 */
public final class ServerBenchEngine {
    public static final int SLOT_BASE = 0;
    public static final int SLOT_BOARD = 1;
    public static final int SLOT_CPU_START = 2;
    public static final int CPU_SLOT_COUNT = 4;
    public static final int SLOT_RAM_START = 6;
    public static final int RAM_SLOT_COUNT = 24;
    public static final int SLOT_EXP_START = 30;
    public static final int EXP_SLOT_COUNT = 8;
    public static final int SLOT_DRIVE_START = 38;
    public static final int DRIVE_SLOT_COUNT = 60;
    public static final int TOTAL_BENCH_SLOTS = 98;
    public static final int SLOT_BEZEL = 98;
    public static final int SLOT_FRONT_START = 99;
    public static final int FRONT_SLOT_COUNT = 4;
    public static final int TOTAL_PERSISTED_SLOTS = 103;

    public static final int DRIVES_PER_ROW = 10;
    public static final int DRIVE_ROWS_PER_PAGE = 2;
    public static final int DRIVES_PER_PAGE = DRIVES_PER_ROW * DRIVE_ROWS_PER_PAGE;
    public static final int DRIVE_PAGES = DRIVE_SLOT_COUNT / DRIVES_PER_PAGE;

    public static final Identifier SERVER_1U_ID = Identifier.fromNamespaceAndPath("beyondstorage", "server_1u");
    public static final Identifier SERVER_2U_ID = Identifier.fromNamespaceAndPath("beyondstorage", "server_2u");
    public static final Identifier SERVER_3U_ID = Identifier.fromNamespaceAndPath("beyondstorage", "server_3u");
    public static final Identifier SERVER_4U_ID = Identifier.fromNamespaceAndPath("beyondstorage", "server_4u");
    public static final Identifier AIR_ID = Identifier.fromNamespaceAndPath("minecraft", "air");

    private static final int DEFAULT_MAX_BLADES = 4;
    private static final int DEFAULT_BLADE_CPU_SOCKETS = 2;
    private static final int DEFAULT_BLADE_RAM_SLOTS = 8;
    private static final int DEFAULT_BLADE_BASE_FE = 20;
    private static final int DEFAULT_BLADE_BASE_HEAT = 15;
    private static final long[] EMPTY_LONG_ARRAY = new long[0];

    private ServerBenchEngine() {
    }

    public enum BenchMode {
        NONE,
        SERVER_MODE,
        BLADE_MODE
    }

    public record DriveSlotInput(Identifier itemId, long partitionId, int bayIndex) {
        public DriveSlotInput(Identifier itemId, long partitionId) {
            this(itemId, partitionId, -1);
        }

        public DriveSlotInput {
            Objects.requireNonNull(itemId, "itemId");
        }
    }

    public record BladeSlotInput(Identifier itemId, Optional<BladeHardwareComponent> bladeHardware) {
        public BladeSlotInput {
            Objects.requireNonNull(itemId, "itemId");
            bladeHardware = (bladeHardware == null) ? Optional.empty() : bladeHardware;
        }

        public static BladeSlotInput cpu(Identifier itemId) {
            return new BladeSlotInput(itemId, Optional.empty());
        }

        public static BladeSlotInput blade(Identifier itemId, BladeHardwareComponent bladeHardware) {
            return new BladeSlotInput(itemId, Optional.of(Objects.requireNonNull(bladeHardware, "bladeHardware")));
        }
    }

    public record BenchSnapshot(
            @Nullable Identifier baseId,
            @Nullable Identifier boardId,
            BladeSlotInput[] cpuOrBladeSlots,
            Identifier[] ramSlots,
            Identifier[] expansionSlots,
            DriveSlotInput[] driveSlots,
            Optional<Identifier> bezelId,
            Identifier[] frontSlots,
            int storagePriority,
            String customName
    ) {
        public BenchSnapshot(
                @Nullable Identifier baseId,
                @Nullable Identifier boardId,
                BladeSlotInput[] cpuOrBladeSlots,
                Identifier[] ramSlots,
                Identifier[] expansionSlots,
                DriveSlotInput[] driveSlots
        ) {
            this(baseId, boardId, cpuOrBladeSlots, ramSlots, expansionSlots, driveSlots,
                    Optional.empty(), new Identifier[FRONT_SLOT_COUNT], 0, "");
        }

        public BenchSnapshot(
                @Nullable Identifier baseId,
                @Nullable Identifier boardId,
                BladeSlotInput[] cpuOrBladeSlots,
                Identifier[] ramSlots,
                Identifier[] expansionSlots,
                DriveSlotInput[] driveSlots,
                Optional<Identifier> bezelId
        ) {
            this(baseId, boardId, cpuOrBladeSlots, ramSlots, expansionSlots, driveSlots,
                    bezelId, new Identifier[FRONT_SLOT_COUNT], 0, "");
        }

        public BenchSnapshot(
                @Nullable Identifier baseId,
                @Nullable Identifier boardId,
                BladeSlotInput[] cpuOrBladeSlots,
                Identifier[] ramSlots,
                Identifier[] expansionSlots,
                DriveSlotInput[] driveSlots,
                Optional<Identifier> bezelId,
                Identifier[] frontSlots,
                int storagePriority
        ) {
            this(baseId, boardId, cpuOrBladeSlots, ramSlots, expansionSlots, driveSlots,
                    bezelId, frontSlots, storagePriority, "");
        }

        public BenchSnapshot {
            cpuOrBladeSlots = copyFixed(cpuOrBladeSlots, CPU_SLOT_COUNT, BladeSlotInput[]::new);
            ramSlots = copyFixed(ramSlots, RAM_SLOT_COUNT, Identifier[]::new);
            expansionSlots = copyFixed(expansionSlots, EXP_SLOT_COUNT, Identifier[]::new);
            driveSlots = copyFixed(driveSlots, DRIVE_SLOT_COUNT, DriveSlotInput[]::new);
            bezelId = (bezelId == null) ? Optional.empty() : bezelId;
            frontSlots = copyFixed(frontSlots, FRONT_SLOT_COUNT, Identifier[]::new);
            storagePriority = Math.clamp(
                    storagePriority,
                    ServerHardwareComponent.MIN_STORAGE_PRIORITY,
                    ServerHardwareComponent.MAX_STORAGE_PRIORITY
            );
            customName = de.mts.beyondstorage.core.rack.ServerIdentity.sanitizeCustomName(customName);
        }

        public static BenchSnapshot empty() {
            return new BenchSnapshot(
                    null,
                    null,
                    new BladeSlotInput[CPU_SLOT_COUNT],
                    new Identifier[RAM_SLOT_COUNT],
                    new Identifier[EXP_SLOT_COUNT],
                    new DriveSlotInput[DRIVE_SLOT_COUNT],
                    Optional.empty(),
                    new Identifier[FRONT_SLOT_COUNT],
                    0,
                    ""
            );
        }

        @Override
        public BladeSlotInput[] cpuOrBladeSlots() {
            return this.cpuOrBladeSlots.clone();
        }

        @Override
        public Identifier[] ramSlots() {
            return this.ramSlots.clone();
        }

        @Override
        public Identifier[] expansionSlots() {
            return this.expansionSlots.clone();
        }

        @Override
        public DriveSlotInput[] driveSlots() {
            return this.driveSlots.clone();
        }

        @Override
        public Identifier[] frontSlots() {
            return this.frontSlots.clone();
        }
    }

    public record BenchLayout(
            BenchMode mode,
            boolean boardActive,
            boolean bladeBackplane,
            int activeCpuOrBladeSlots,
            int activeRamSlots,
            int activeExpansionSlots,
            int activeDriveBays,
            boolean[] expansionBlockedByDualGpu,
            int dualGpuLockedMask,
            int activeFrontSlots
    ) {
        public static final BenchLayout STANDBY = new BenchLayout(
                BenchMode.NONE,
                false,
                false,
                0,
                0,
                0,
                0,
                new boolean[EXP_SLOT_COUNT],
                0,
                0
        );

        public BenchLayout(
                BenchMode mode,
                boolean boardActive,
                boolean bladeBackplane,
                int activeCpuOrBladeSlots,
                int activeRamSlots,
                int activeExpansionSlots,
                int activeDriveBays,
                boolean[] expansionBlockedByDualGpu,
                int dualGpuLockedMask
        ) {
            this(mode, boardActive, bladeBackplane, activeCpuOrBladeSlots, activeRamSlots,
                    activeExpansionSlots, activeDriveBays, expansionBlockedByDualGpu, dualGpuLockedMask, 0);
        }

        public BenchLayout {
            Objects.requireNonNull(mode, "mode");
            boolean[] copy = new boolean[EXP_SLOT_COUNT];
            if (expansionBlockedByDualGpu != null) {
                System.arraycopy(expansionBlockedByDualGpu, 0, copy, 0, Math.min(EXP_SLOT_COUNT, expansionBlockedByDualGpu.length));
            }
            expansionBlockedByDualGpu = copy;
            activeFrontSlots = Math.clamp(activeFrontSlots, 0, FRONT_SLOT_COUNT);
        }

        @Override
        public boolean[] expansionBlockedByDualGpu() {
            return this.expansionBlockedByDualGpu.clone();
        }

        public boolean isExpansionSlotBlockedByDualGpu(int expIndex) {
            return expIndex >= 0 && expIndex < EXP_SLOT_COUNT && this.expansionBlockedByDualGpu[expIndex];
        }

        public boolean isCpuOrBladeSlotActive(int cpuIndex) {
            return cpuIndex >= 0 && cpuIndex < this.activeCpuOrBladeSlots;
        }

        public boolean isRamSlotActive(int ramIndex) {
            return ramIndex >= 0 && ramIndex < this.activeRamSlots;
        }

        public boolean isExpansionSlotActive(int expIndex) {
            return expIndex >= 0
                    && expIndex < this.activeExpansionSlots
                    && !this.expansionBlockedByDualGpu[expIndex];
        }

        public boolean isDriveSlotActive(int driveIndex) {
            return driveIndex >= 0 && driveIndex < this.activeDriveBays;
        }

        public boolean isFrontSlotActive(int frontIndex) {
            return this.mode == BenchMode.SERVER_MODE
                    && frontIndex >= 0
                    && frontIndex < this.activeFrontSlots;
        }

        public boolean isBenchSlotActive(int slotIndex) {
            if (slotIndex == SLOT_BASE) {
                return true;
            }
            if (slotIndex == SLOT_BOARD) {
                return this.boardActive;
            }
            if (slotIndex >= SLOT_CPU_START && slotIndex < SLOT_RAM_START) {
                return isCpuOrBladeSlotActive(slotIndex - SLOT_CPU_START);
            }
            if (slotIndex >= SLOT_RAM_START && slotIndex < SLOT_EXP_START) {
                return isRamSlotActive(slotIndex - SLOT_RAM_START);
            }
            if (slotIndex >= SLOT_EXP_START && slotIndex < SLOT_DRIVE_START) {
                return isExpansionSlotActive(slotIndex - SLOT_EXP_START);
            }
            if (slotIndex >= SLOT_DRIVE_START && slotIndex < TOTAL_BENCH_SLOTS) {
                return isDriveSlotActive(slotIndex - SLOT_DRIVE_START);
            }
            if (slotIndex == SLOT_BEZEL) {
                return this.mode == BenchMode.SERVER_MODE;
            }
            if (slotIndex >= SLOT_FRONT_START && slotIndex < TOTAL_PERSISTED_SLOTS) {
                return isFrontSlotActive(slotIndex - SLOT_FRONT_START);
            }
            return false;
        }
    }

    public record BladeValidationSummary(
            boolean valid,
            List<ValidationIssue> issues,
            int highClockCores,
            int bestHighClockStepTicks,
            int manyCoreCores,
            int bestManyCoreStepTicks,
            long totalRamMb,
            int fePerTick,
            int idleHeatHu,
            int maxHeatHu,
            @Nullable BladeHardwareComponent component
    ) {
        public BladeValidationSummary {
            issues = (issues == null) ? List.of() : List.copyOf(issues);
        }

        public boolean hasIssueKey(String translationKey) {
            for (ValidationIssue issue : this.issues) {
                if (issue.translationKey().equals(translationKey)) {
                    return true;
                }
            }
            return false;
        }
    }

    public record NewlyAllocatedDrive(
            long partitionId,
            Identifier driveItemId,
            byte resourceKind,
            long scaledCapacity,
            int idleHeatHu,
            int maxHeatHu
    ) {
        public NewlyAllocatedDrive {
            Objects.requireNonNull(driveItemId, "driveItemId");
        }
    }

    public record AssembledServerResult(
            boolean valid,
            @Nullable Identifier targetItemId,
            @Nullable ServerHardwareComponent component,
            HardwareValidationResult validation,
            long[] newlyAllocatedPartitionIds,
            List<NewlyAllocatedDrive> newlyAllocatedDrives,
            long totalItemCapacity,
            long totalFluidCapacityMb
    ) {
        public AssembledServerResult {
            Objects.requireNonNull(validation, "validation");
            newlyAllocatedPartitionIds = (newlyAllocatedPartitionIds == null || newlyAllocatedPartitionIds.length == 0)
                    ? EMPTY_LONG_ARRAY
                    : newlyAllocatedPartitionIds.clone();
            newlyAllocatedDrives = (newlyAllocatedDrives == null) ? List.of() : List.copyOf(newlyAllocatedDrives);
        }

        @Override
        public long[] newlyAllocatedPartitionIds() {
            return (this.newlyAllocatedPartitionIds.length == 0) ? EMPTY_LONG_ARRAY : this.newlyAllocatedPartitionIds.clone();
        }
    }

    public record AssembledBladeResult(
            boolean valid,
            @Nullable Identifier targetBladeId,
            @Nullable BladeHardwareComponent component,
            BladeValidationSummary summary
    ) {
        public AssembledBladeResult {
            Objects.requireNonNull(summary, "summary");
        }
    }

    public record UnpackedServerPlan(
            Identifier chassisId,
            @Nullable Identifier boardId,
            BladeSlotInput[] cpuOrBladeSlots,
            Identifier[] ramSlots,
            Identifier[] expansionSlots,
            DriveSlotInput[] driveSlots,
            Identifier[] frontSlots,
            int storagePriority,
            String customName
    ) {
        public UnpackedServerPlan(
                Identifier chassisId,
                @Nullable Identifier boardId,
                BladeSlotInput[] cpuOrBladeSlots,
                Identifier[] ramSlots,
                Identifier[] expansionSlots,
                DriveSlotInput[] driveSlots
        ) {
            this(chassisId, boardId, cpuOrBladeSlots, ramSlots, expansionSlots, driveSlots,
                    new Identifier[FRONT_SLOT_COUNT], 0, "");
        }

        public UnpackedServerPlan(
                Identifier chassisId,
                @Nullable Identifier boardId,
                BladeSlotInput[] cpuOrBladeSlots,
                Identifier[] ramSlots,
                Identifier[] expansionSlots,
                DriveSlotInput[] driveSlots,
                Identifier[] frontSlots,
                int storagePriority
        ) {
            this(chassisId, boardId, cpuOrBladeSlots, ramSlots, expansionSlots, driveSlots,
                    frontSlots, storagePriority, "");
        }

        public UnpackedServerPlan {
            Objects.requireNonNull(chassisId, "chassisId");
            cpuOrBladeSlots = copyFixed(cpuOrBladeSlots, CPU_SLOT_COUNT, BladeSlotInput[]::new);
            ramSlots = copyFixed(ramSlots, RAM_SLOT_COUNT, Identifier[]::new);
            expansionSlots = copyFixed(expansionSlots, EXP_SLOT_COUNT, Identifier[]::new);
            driveSlots = copyFixed(driveSlots, DRIVE_SLOT_COUNT, DriveSlotInput[]::new);
            frontSlots = copyFixed(frontSlots, FRONT_SLOT_COUNT, Identifier[]::new);
            storagePriority = Math.clamp(
                    storagePriority,
                    ServerHardwareComponent.MIN_STORAGE_PRIORITY,
                    ServerHardwareComponent.MAX_STORAGE_PRIORITY
            );
            customName = de.mts.beyondstorage.core.rack.ServerIdentity.sanitizeCustomName(customName);
        }

        @Override
        public BladeSlotInput[] cpuOrBladeSlots() {
            return this.cpuOrBladeSlots.clone();
        }

        @Override
        public Identifier[] ramSlots() {
            return this.ramSlots.clone();
        }

        @Override
        public Identifier[] expansionSlots() {
            return this.expansionSlots.clone();
        }

        @Override
        public DriveSlotInput[] driveSlots() {
            return this.driveSlots.clone();
        }

        @Override
        public Identifier[] frontSlots() {
            return this.frontSlots.clone();
        }
    }

    public record UnpackedBladePlan(
            Identifier bladeId,
            Identifier[] cpuSlots,
            Identifier[] ramSlots
    ) {
        public UnpackedBladePlan {
            Objects.requireNonNull(bladeId, "bladeId");
            cpuSlots = copyFixed(cpuSlots, CPU_SLOT_COUNT, Identifier[]::new);
            ramSlots = copyFixed(ramSlots, RAM_SLOT_COUNT, Identifier[]::new);
        }

        @Override
        public Identifier[] cpuSlots() {
            return this.cpuSlots.clone();
        }

        @Override
        public Identifier[] ramSlots() {
            return this.ramSlots.clone();
        }
    }

    public static BenchMode detectMode(@Nullable Identifier baseItemId, HardwareLookup lookup) {
        Objects.requireNonNull(lookup, "lookup");
        if (baseItemId == null) {
            return BenchMode.NONE;
        }
        Optional<HardwareDefinition> defOpt = lookup.findByItem(baseItemId);
        if (defOpt.isEmpty()) {
            return BenchMode.NONE;
        }
        HardwareCategory category = defOpt.get().parsedCategory().orElse(null);
        if (category == HardwareCategory.CHASSIS) {
            return BenchMode.SERVER_MODE;
        }
        if (category == HardwareCategory.BLADE) {
            return BenchMode.BLADE_MODE;
        }
        return BenchMode.NONE;
    }

    public static boolean isBladeBackplane(@Nullable HardwareDefinition boardDef) {
        if (boardDef == null || boardDef.parsedCategory().orElse(null) != HardwareCategory.BOARD) {
            return false;
        }
        if (boardDef.item().getPath().equals("board_blade_backplane")) {
            return true;
        }
        if (boardDef.compatibility().effectiveSocketIds().contains("blade_bay")) {
            return true;
        }
        return boardDef.compatibility().slotType().map(ServerBenchEngine::norm).orElse("").equals("blade_bay");
    }

    public static boolean isAssembledServerItemId(@Nullable Identifier itemId) {
        if (itemId == null || !itemId.getNamespace().equals("beyondstorage")) {
            return false;
        }
        return switch (itemId.getPath()) {
            case "server_1u", "server_2u", "server_3u", "server_4u" -> true;
            default -> false;
        };
    }

    public static Identifier serverItemIdForHeightU(int heightU) {
        return switch (Math.max(1, Math.min(4, heightU))) {
            case 1 -> SERVER_1U_ID;
            case 2 -> SERVER_2U_ID;
            case 3 -> SERVER_3U_ID;
            default -> SERVER_4U_ID;
        };
    }

    public static BenchLayout computeLayout(BenchSnapshot snapshot, HardwareLookup lookup) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(lookup, "lookup");

        BenchMode mode = detectMode(snapshot.baseId, lookup);
        if (mode == BenchMode.NONE) {
            return BenchLayout.STANDBY;
        }

        if (mode == BenchMode.BLADE_MODE) {
            HardwareDefinition bladeDef = lookup.findByItem(snapshot.baseId).orElse(null);
            int maxCpus = (bladeDef != null && bladeDef.slots().cpuSockets() > 0)
                    ? Math.min(CPU_SLOT_COUNT, bladeDef.slots().cpuSockets())
                    : DEFAULT_BLADE_CPU_SOCKETS;
            int maxRam = (bladeDef != null && bladeDef.slots().ramSlots() > 0)
                    ? Math.min(RAM_SLOT_COUNT, bladeDef.slots().ramSlots())
                    : DEFAULT_BLADE_RAM_SLOTS;
            return new BenchLayout(
                    BenchMode.BLADE_MODE,
                    false,
                    false,
                    maxCpus,
                    maxRam,
                    0,
                    0,
                    new boolean[EXP_SLOT_COUNT],
                    0
            );
        }

        // SERVER_MODE
        HardwareDefinition chassisDef = lookup.findByItem(snapshot.baseId).orElse(null);
        int activeFrontSlots = (chassisDef != null)
                ? Math.max(0, Math.min(FRONT_SLOT_COUNT, chassisDef.slots().frontSlots()))
                : 0;
        HardwareDefinition boardDef = (snapshot.boardId != null)
                ? lookup.findByItem(snapshot.boardId).orElse(null)
                : null;
        if (chassisDef == null || boardDef == null || boardDef.parsedCategory().orElse(null) != HardwareCategory.BOARD) {
            return new BenchLayout(
                    BenchMode.SERVER_MODE,
                    true,
                    false,
                    0,
                    0,
                    0,
                    0,
                    new boolean[EXP_SLOT_COUNT],
                    0,
                    activeFrontSlots
            );
        }

        if (isBladeBackplane(boardDef)) {
            int maxBlades = boardDef.slots().cpuSockets() > 0
                    ? Math.min(DEFAULT_MAX_BLADES, boardDef.slots().cpuSockets())
                    : (boardDef.slots().expansionSlots() > 0
                    ? Math.min(DEFAULT_MAX_BLADES, boardDef.slots().expansionSlots())
                    : DEFAULT_MAX_BLADES);
            int bladeNicSlots = boardDef.slots().pcieLanes() > 0
                    ? Math.min(2, EXP_SLOT_COUNT)
                    : 0;
            return new BenchLayout(
                    BenchMode.SERVER_MODE,
                    true,
                    true,
                    Math.min(CPU_SLOT_COUNT, maxBlades),
                    0,
                    bladeNicSlots,
                    0,
                    new boolean[EXP_SLOT_COUNT],
                    0,
                    activeFrontSlots
            );
        }

        int activeCpus = Math.max(0, Math.min(CPU_SLOT_COUNT, boardDef.slots().cpuSockets()));
        int activeRam = Math.max(0, Math.min(RAM_SLOT_COUNT, boardDef.slots().ramSlots()));
        int activeExp = Math.max(0, Math.min(
                EXP_SLOT_COUNT,
                Math.min(chassisDef.slots().maxExpansionSlots(), boardDef.slots().expansionSlots())
        ));
        RiserCageSpec activeRiser = findInstalledRiser(snapshot.expansionSlots, lookup);
        if (activeRiser != null) {
            activeExp = Math.min(EXP_SLOT_COUNT, 1 + activeRiser.slots().size());
        }

        boolean[] blocked = new boolean[EXP_SLOT_COUNT];
        int lockedMask = 0;
        int hbaDriveBays = 0;
        int expanderDriveBays = 0;
        int addSataPorts = 0;
        int addSasPorts = 0;
        int addNvmeLanes = 0;
        int addInternalNvmeBays = 0;

        for (int k = 0; k < EXP_SLOT_COUNT; k++) {
            if (blocked[k]) {
                continue;
            }
            Identifier expId = snapshot.expansionSlots[k];
            if (expId == null) {
                continue;
            }
            HardwareDefinition expDef = lookup.findByItem(expId).orElse(null);
            if (expDef == null) {
                continue;
            }
            HardwareCategory cat = expDef.parsedCategory().orElse(null);
            if (activeRiser == null && cat == HardwareCategory.GPU && expDef.compatibility().slotWidth() >= 2 && k + 1 < EXP_SLOT_COUNT) {
                blocked[k + 1] = true;
                lockedMask |= (1 << (k + 1));
            }
            if (cat == HardwareCategory.EXPANSION_CARD && k < activeExp) {
                HardwareDefinition.Modifiers mod = expDef.modifiers();
                int add = Math.max(0, mod.addDriveBays());
                if (expDef.compatibility().requiresStorageController()) {
                    expanderDriveBays += add;
                } else {
                    hbaDriveBays += add;
                }
                addSataPorts += Math.max(0, mod.addSataPorts());
                addSasPorts += Math.max(0, mod.addSasPorts());
                addNvmeLanes += Math.max(0, mod.addNvmeLanes());
                addInternalNvmeBays += Math.max(0, mod.addInternalNvmeBays());
            }
        }

        int frontLffBays = 0;
        int frontSffBays = 0;
        int frontNvmeBays = 0;
        for (int f = 0; f < activeFrontSlots; f++) {
            Identifier frontId = snapshot.frontSlots[f];
            if (frontId == null || HardwareProfileValidator.isBlankFrontModule(frontId)) {
                continue;
            }
            HardwareDefinition frontDef = lookup.findByItem(frontId).orElse(null);
            if (frontDef != null && frontDef.parsedCategory().orElse(null) == HardwareCategory.FRONT_MODULE) {
                frontLffBays += Math.max(0, frontDef.slots().frontLffBays());
                frontSffBays += Math.max(0, frontDef.slots().frontSffBays());
                frontNvmeBays += Math.max(0, frontDef.slots().frontNvmeBays());
            }
        }

        int lffBays = frontLffBays + Math.max(0, chassisDef.slots().internalSataSasBays());
        int sataPorts = Math.max(0, boardDef.slots().onboardDrivePorts()) + addSataPorts + hbaDriveBays;
        int sasPorts = Math.max(0, boardDef.slots().onboardSataSasPorts()) + addSasPorts;
        boolean usesModernLayout = (lffBays + frontSffBays + frontNvmeBays + addInternalNvmeBays
                + chassisDef.slots().frontSlots() + boardDef.slots().onboardSataSasPorts()
                + addSataPorts + addSasPorts + addNvmeLanes) > 0;

        int activeDrives;
        if (usesModernLayout) {
            int maxFromBaysAndPorts = Math.min(lffBays + frontSffBays, sataPorts + sasPorts)
                    + addInternalNvmeBays
                    + Math.min(frontNvmeBays, addNvmeLanes);
            int cap = chassisDef.slots().maxDriveBays() > 0
                    ? Math.min(chassisDef.slots().maxDriveBays(), maxFromBaysAndPorts)
                    : maxFromBaysAndPorts;
            activeDrives = Math.max(0, Math.min(DRIVE_SLOT_COUNT, cap));
        } else {
            boolean hasStorageController = boardDef.slots().onboardDrivePorts() > 0 || hbaDriveBays > 0;
            int bonusDriveBays = hbaDriveBays + (hasStorageController ? expanderDriveBays : 0);
            activeDrives = Math.max(0, Math.min(
                    DRIVE_SLOT_COUNT,
                    Math.min(chassisDef.slots().maxDriveBays(), boardDef.slots().onboardDrivePorts() + bonusDriveBays)
            ));
        }

        return new BenchLayout(
                BenchMode.SERVER_MODE,
                true,
                false,
                activeCpus,
                activeRam,
                activeExp,
                activeDrives,
                blocked,
                lockedMask,
                activeFrontSlots
        );
    }

    /**
     * Checks whether placing {@code itemId} into bench slot {@code slotIndex} is permitted under
     * {@code layout}. For drive slots, paging is intentionally ignored so automation/shift-click
     * can populate pages 1 and 2 while viewing page 0.
     */
    public static boolean isSlotPlacementAllowed(
            int slotIndex,
            @Nullable Identifier itemId,
            BenchSnapshot currentSnapshot,
            BenchLayout layout,
            HardwareLookup lookup
    ) {
        if (itemId == null) {
            return false;
        }
        if (slotIndex == SLOT_BASE) {
            if (isAssembledServerItemId(itemId)) {
                return true;
            }
            HardwareCategory cat = categoryOf(itemId, lookup);
            return cat == HardwareCategory.CHASSIS || cat == HardwareCategory.BLADE;
        }

        HardwareCategory cat = categoryOf(itemId, lookup);
        if (cat == null) {
            return false;
        }

        if (slotIndex == SLOT_BOARD) {
            return layout.boardActive() && cat == HardwareCategory.BOARD;
        }
        if (slotIndex >= SLOT_CPU_START && slotIndex < SLOT_RAM_START) {
            int idx = slotIndex - SLOT_CPU_START;
            if (!layout.isCpuOrBladeSlotActive(idx)) {
                return false;
            }
            return layout.bladeBackplane() ? (cat == HardwareCategory.BLADE) : (cat == HardwareCategory.CPU);
        }
        if (slotIndex >= SLOT_RAM_START && slotIndex < SLOT_EXP_START) {
            int idx = slotIndex - SLOT_RAM_START;
            return layout.isRamSlotActive(idx) && cat == HardwareCategory.RAM;
        }
        if (slotIndex >= SLOT_EXP_START && slotIndex < SLOT_DRIVE_START) {
            int idx = slotIndex - SLOT_EXP_START;
            if (!layout.isExpansionSlotActive(idx)) {
                return false;
            }
            if (layout.bladeBackplane()) {
                if (cat != HardwareCategory.EXPANSION_CARD) {
                    return false;
                }
                HardwareDefinition cardDef = lookup.findByItem(itemId).orElse(null);
                return cardDef != null && cardDef.stats().nicPorts() > 0;
            }
            if (cat != HardwareCategory.GPU && cat != HardwareCategory.EXPANSION_CARD) {
                return false;
            }
            if (cat == HardwareCategory.GPU) {
                HardwareDefinition gpuDef = lookup.findByItem(itemId).orElse(null);
                if (gpuDef != null
                        && gpuDef.compatibility().slotWidth() >= 2
                        && findInstalledRiser(currentSnapshot.expansionSlots, lookup) == null) {
                    if (idx + 1 >= layout.activeExpansionSlots()) {
                        return false;
                    }
                    if (currentSnapshot.expansionSlots[idx + 1] != null) {
                        return false;
                    }
                }
            }
            return true;
        }
        if (slotIndex >= SLOT_DRIVE_START && slotIndex < TOTAL_BENCH_SLOTS) {
            int idx = slotIndex - SLOT_DRIVE_START;
            return layout.isDriveSlotActive(idx) && cat == HardwareCategory.DRIVE;
        }
        if (slotIndex >= SLOT_FRONT_START && slotIndex < TOTAL_PERSISTED_SLOTS) {
            int idx = slotIndex - SLOT_FRONT_START;
            if (!layout.isFrontSlotActive(idx) || cat != HardwareCategory.FRONT_MODULE) {
                return false;
            }
            if (currentSnapshot.baseId() != null) {
                HardwareDefinition chassisDef = lookup.findByItem(currentSnapshot.baseId()).orElse(null);
                if (chassisDef != null
                        && !HardwareProfileValidator.isAllowedFrontModule(chassisDef.compatibility().allowedFrontModules(), itemId)) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    public static UnpackedServerPlan unpackServer(ServerHardwareComponent hw, HardwareLookup lookup) {
        Objects.requireNonNull(hw, "hw");
        Objects.requireNonNull(lookup, "lookup");

        BladeSlotInput[] cpuOrBladeSlots = new BladeSlotInput[CPU_SLOT_COUNT];
        List<ServerHardwareComponent.InstalledBlade> installed = hw.cpuOrBladeIds();
        for (int i = 0; i < Math.min(CPU_SLOT_COUNT, installed.size()); i++) {
            ServerHardwareComponent.InstalledBlade entry = installed.get(i);
            cpuOrBladeSlots[i] = new BladeSlotInput(entry.itemId(), entry.bladeHardware());
        }

        Identifier[] ramSlots = new Identifier[RAM_SLOT_COUNT];
        List<Identifier> ramIds = hw.ramIds();
        for (int i = 0; i < Math.min(RAM_SLOT_COUNT, ramIds.size()); i++) {
            ramSlots[i] = ramIds.get(i);
        }

        Identifier[] expansionSlots = new Identifier[EXP_SLOT_COUNT];
        int cursor = 0;
        for (Identifier gpuId : hw.gpuIds()) {
            if (cursor >= EXP_SLOT_COUNT) {
                break;
            }
            expansionSlots[cursor] = gpuId;
            int width = lookup.findByItem(gpuId)
                    .map(def -> Math.max(1, def.compatibility().slotWidth()))
                    .orElse(1);
            cursor += width;
        }
        for (Identifier cardId : hw.cardIds()) {
            if (cursor >= EXP_SLOT_COUNT) {
                break;
            }
            expansionSlots[cursor] = cardId;
            int width = lookup.findByItem(cardId)
                    .map(def -> Math.max(1, def.compatibility().slotWidth()))
                    .orElse(1);
            cursor += width;
        }

        DriveSlotInput[] driveSlots = new DriveSlotInput[DRIVE_SLOT_COUNT];
        List<ServerHardwareComponent.DriveRef> drives = hw.drives();
        int fallbackCursor = 0;
        for (ServerHardwareComponent.DriveRef ref : drives) {
            int bay = ref.bayIndex();
            if (bay >= 0 && bay < DRIVE_SLOT_COUNT && driveSlots[bay] == null) {
                driveSlots[bay] = new DriveSlotInput(ref.driveItemId(), ref.partitionId(), bay);
            } else {
                while (fallbackCursor < DRIVE_SLOT_COUNT && driveSlots[fallbackCursor] != null) {
                    fallbackCursor++;
                }
                if (fallbackCursor < DRIVE_SLOT_COUNT) {
                    driveSlots[fallbackCursor] = new DriveSlotInput(ref.driveItemId(), ref.partitionId(), fallbackCursor);
                    fallbackCursor++;
                }
            }
        }

        Identifier[] frontSlots = new Identifier[FRONT_SLOT_COUNT];
        List<Identifier> frontModules = hw.frontModules();
        for (int i = 0; i < Math.min(FRONT_SLOT_COUNT, frontModules.size()); i++) {
            Identifier fid = frontModules.get(i);
            // Leave blank air/empty slots null so unpacking never materializes free front_blank items.
            if (fid != null && !HardwareProfileValidator.isBlankFrontModule(fid)) {
                frontSlots[i] = fid;
            }
        }

        return new UnpackedServerPlan(
                hw.chassisId(),
                hw.boardId(),
                cpuOrBladeSlots,
                ramSlots,
                expansionSlots,
                driveSlots,
                frontSlots,
                hw.storagePriority(),
                hw.customName()
        );
    }

    /**
     * Attaches a cosmetic front bezel item ID to {@code component} only if {@link BezelCatalog#isBezelItemId}
     * recognizes it; otherwise clears the bezel to {@link Optional#empty()}.
     */
    public static ServerHardwareComponent attachBezel(ServerHardwareComponent component, @Nullable Identifier bezelItemId) {
        Objects.requireNonNull(component, "component");
        Optional<Identifier> normalized = (bezelItemId != null && BezelCatalog.isBezelItemId(bezelItemId))
                ? Optional.of(bezelItemId)
                : Optional.empty();
        return component.withBezel(normalized);
    }

    /**
     * Returns the bezel item ID to materialize into {@link #SLOT_BEZEL} when unpacking a server,
     * if present and recognized by {@link BezelCatalog#isBezelItemId}.
     */
    public static Optional<Identifier> bezelToMaterialize(ServerHardwareComponent component) {
        Objects.requireNonNull(component, "component");
        Optional<Identifier> bezelId = component.bezelId();
        if (bezelId.isPresent() && BezelCatalog.isBezelItemId(bezelId.get())) {
            return bezelId;
        }
        return Optional.empty();
    }

    public static UnpackedBladePlan unpackBlade(Identifier bladeId, BladeHardwareComponent bladeHw) {
        Objects.requireNonNull(bladeId, "bladeId");
        Objects.requireNonNull(bladeHw, "bladeHw");

        Identifier[] cpuSlots = new Identifier[CPU_SLOT_COUNT];
        List<Identifier> cpuIds = bladeHw.cpuIds();
        for (int i = 0; i < Math.min(CPU_SLOT_COUNT, cpuIds.size()); i++) {
            cpuSlots[i] = cpuIds.get(i);
        }

        Identifier[] ramSlots = new Identifier[RAM_SLOT_COUNT];
        List<Identifier> ramIds = bladeHw.ramIds();
        for (int i = 0; i < Math.min(RAM_SLOT_COUNT, ramIds.size()); i++) {
            ramSlots[i] = ramIds.get(i);
        }

        return new UnpackedBladePlan(bladeId, cpuSlots, ramSlots);
    }

    /**
     * Read-only validation and telemetry preview for {@code SERVER_MODE} (allocates no partitions).
     */
    public static AssembledServerResult previewServer(
            BenchSnapshot snapshot,
            HardwareLookup lookup,
            ScalingSnapshot scaling
    ) {
        return evaluateServer(snapshot, lookup, scaling, null);
    }

    /**
     * Validates and assembles a {@code SERVER_MODE} configuration, preserving existing
     * {@code partitionId > 0L} values and calling {@code partitionAllocator} ONLY for brand-new
     * drives after validation succeeds.
     */
    public static AssembledServerResult assembleServer(
            BenchSnapshot snapshot,
            HardwareLookup lookup,
            ScalingSnapshot scaling,
            LongSupplier partitionAllocator
    ) {
        Objects.requireNonNull(partitionAllocator, "partitionAllocator");
        return evaluateServer(snapshot, lookup, scaling, partitionAllocator);
    }

    private static AssembledServerResult evaluateServer(
            BenchSnapshot snapshot,
            HardwareLookup lookup,
            ScalingSnapshot scaling,
            @Nullable LongSupplier partitionAllocator
    ) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(lookup, "lookup");
        ScalingSnapshot effectiveScaling = (scaling == null) ? ScalingSnapshot.DEFAULT : scaling;

        List<ValidationIssue> preIssues = new ArrayList<>();
        if (snapshot.baseId == null) {
            preIssues.add(ValidationIssue.of("beyondstorage.validation.missing_chassis", "none"));
        }
        if (snapshot.boardId == null) {
            preIssues.add(ValidationIssue.of("beyondstorage.validation.missing_board", "none"));
        }
        if (!preIssues.isEmpty()) {
            return new AssembledServerResult(
                    false, null, null, HardwareValidationResult.failed(preIssues), EMPTY_LONG_ARRAY, List.of(), 0L, 0L
            );
        }

        BenchLayout layout = computeLayout(snapshot, lookup);

        List<ServerHardwareComponent.InstalledBlade> cpuOrBladeList = new ArrayList<>(CPU_SLOT_COUNT);
        for (BladeSlotInput entry : snapshot.cpuOrBladeSlots) {
            if (entry != null) {
                cpuOrBladeList.add(new ServerHardwareComponent.InstalledBlade(entry.itemId(), entry.bladeHardware()));
            }
        }

        List<Identifier> ramList = new ArrayList<>(RAM_SLOT_COUNT);
        for (Identifier ramId : snapshot.ramSlots) {
            if (ramId != null) {
                ramList.add(ramId);
            }
        }

        List<Identifier> gpuList = new ArrayList<>(EXP_SLOT_COUNT);
        List<Identifier> cardList = new ArrayList<>(EXP_SLOT_COUNT);
        boolean dualSlotCollision = false;
        for (int k = 0; k < EXP_SLOT_COUNT; k++) {
            Identifier expId = snapshot.expansionSlots[k];
            if (expId == null) {
                continue;
            }
            if (layout.isExpansionSlotBlockedByDualGpu(k)) {
                dualSlotCollision = true;
            }
            HardwareCategory cat = categoryOf(expId, lookup);
            if (cat == HardwareCategory.GPU) {
                gpuList.add(expId);
            } else {
                cardList.add(expId);
            }
        }

        List<DriveSlotInput> presentDrives = new ArrayList<>(DRIVE_SLOT_COUNT);
        List<ServerHardwareComponent.DriveRef> dryRunDriveRefs = new ArrayList<>(DRIVE_SLOT_COUNT);
        long totalItemCap = 0L;
        long totalFluidCap = 0L;

        for (int slotIdx = 0; slotIdx < snapshot.driveSlots.length; slotIdx++) {
            DriveSlotInput d = snapshot.driveSlots[slotIdx];
            if (d == null) {
                continue;
            }
            int bay = d.bayIndex() >= 0 ? d.bayIndex() : slotIdx;
            DriveSlotInput indexed = (d.bayIndex() == bay) ? d : new DriveSlotInput(d.itemId(), d.partitionId(), bay);
            presentDrives.add(indexed);
            dryRunDriveRefs.add(new ServerHardwareComponent.DriveRef(d.itemId(), d.partitionId() > 0L ? d.partitionId() : 0L, bay));
            HardwareDefinition driveDef = lookup.findByItem(d.itemId()).orElse(null);
            if (driveDef != null && driveDef.parsedCategory().orElse(null) == HardwareCategory.DRIVE) {
                long cap = scaleDriveCapacity(driveDef, effectiveScaling);
                if (isFluidDrive(driveDef)) {
                    totalFluidCap += cap;
                } else {
                    totalItemCap += cap;
                }
            }
        }

        int lastFront = -1;
        for (int f = 0; f < snapshot.frontSlots.length; f++) {
            if (snapshot.frontSlots[f] != null) {
                lastFront = f;
            }
        }
        List<Identifier> frontModuleList = new ArrayList<>(Math.max(0, lastFront + 1));
        for (int f = 0; f <= lastFront; f++) {
            Identifier fid = snapshot.frontSlots[f];
            frontModuleList.add((fid != null) ? fid : AIR_ID);
        }

        Optional<Identifier> normalizedBezel = (snapshot.bezelId() != null
                && snapshot.bezelId().isPresent()
                && BezelCatalog.isBezelItemId(snapshot.bezelId().get()))
                ? snapshot.bezelId()
                : Optional.empty();

        ServerHardwareComponent dryRunComponent = new ServerHardwareComponent(
                snapshot.baseId,
                snapshot.boardId,
                cpuOrBladeList,
                ramList,
                gpuList,
                cardList,
                dryRunDriveRefs,
                normalizedBezel,
                frontModuleList,
                snapshot.storagePriority(),
                snapshot.customName()
        );

        HardwareValidationResult dryResult = HardwareProfileValidator.validate(dryRunComponent, lookup, effectiveScaling);
        if (!dryResult.valid() || dualSlotCollision) {
            List<ValidationIssue> issues = new ArrayList<>(dryResult.issues());
            if (dualSlotCollision && !dryResult.hasIssueKey("beyondstorage.validation.expansion_slots_exceeded")) {
                issues.add(ValidationIssue.of(
                        "beyondstorage.validation.expansion_slots_exceeded",
                        layout.activeExpansionSlots() + 1,
                        layout.activeExpansionSlots()
                ));
            }
            return new AssembledServerResult(
                    false,
                    null,
                    null,
                    HardwareValidationResult.failed(issues),
                    EMPTY_LONG_ARRAY,
                    List.of(),
                    totalItemCap,
                    totalFluidCap
            );
        }

        ResolvedServerProfile dryProfile = dryResult.profile().orElseThrow();
        Identifier targetItemId = serverItemIdForHeightU(dryProfile.heightU());

        if (partitionAllocator == null) {
            return new AssembledServerResult(
                    true,
                    targetItemId,
                    dryRunComponent,
                    dryResult,
                    EMPTY_LONG_ARRAY,
                    List.of(),
                    totalItemCap,
                    totalFluidCap
            );
        }

        List<ServerHardwareComponent.DriveRef> finalDriveRefs = new ArrayList<>(presentDrives.size());
        List<NewlyAllocatedDrive> newDrives = new ArrayList<>();
        for (DriveSlotInput d : presentDrives) {
            if (d.partitionId() > 0L) {
                finalDriveRefs.add(new ServerHardwareComponent.DriveRef(d.itemId(), d.partitionId(), d.bayIndex()));
            } else {
                long newPid = partitionAllocator.getAsLong();
                if (newPid <= 0L) {
                    throw new IllegalStateException("partitionAllocator returned invalid id: " + newPid);
                }
                finalDriveRefs.add(new ServerHardwareComponent.DriveRef(d.itemId(), newPid, d.bayIndex()));
                HardwareDefinition driveDef = lookup.findByItem(d.itemId()).orElseThrow();
                int idleHeat = Math.max(0, (int) Math.round(
                        (double) driveDef.stats().idleHeatHu() * effectiveScaling.heatGenerationMultiplier()
                ));
                int loadHeat = Math.max(idleHeat, (int) Math.round(
                        (double) driveDef.stats().loadHeatHu() * effectiveScaling.heatGenerationMultiplier()
                ));
                byte kind = isFluidDrive(driveDef) ? ResourceKind.FLUID : ResourceKind.ITEM;
                newDrives.add(new NewlyAllocatedDrive(
                        newPid,
                        d.itemId(),
                        kind,
                        scaleDriveCapacity(driveDef, effectiveScaling),
                        idleHeat,
                        loadHeat
                ));
            }
        }

        ServerHardwareComponent finalComponent = new ServerHardwareComponent(
                snapshot.baseId,
                snapshot.boardId,
                cpuOrBladeList,
                ramList,
                gpuList,
                cardList,
                finalDriveRefs,
                normalizedBezel,
                frontModuleList,
                snapshot.storagePriority(),
                snapshot.customName()
        );
        HardwareValidationResult finalResult = newDrives.isEmpty()
                ? dryResult
                : HardwareProfileValidator.validate(finalComponent, lookup, effectiveScaling);

        long[] newIds = new long[newDrives.size()];
        for (int i = 0; i < newDrives.size(); i++) {
            newIds[i] = newDrives.get(i).partitionId();
        }

        return new AssembledServerResult(
                finalResult.valid(),
                finalResult.valid() ? targetItemId : null,
                finalResult.valid() ? finalComponent : null,
                finalResult,
                newIds,
                newDrives,
                totalItemCap,
                totalFluidCap
        );
    }

    public static AssembledBladeResult assembleBlade(
            BenchSnapshot snapshot,
            HardwareLookup lookup,
            ScalingSnapshot scaling
    ) {
        BladeValidationSummary summary = validateBlade(snapshot, lookup, scaling);
        return new AssembledBladeResult(
                summary.valid(),
                summary.valid() ? snapshot.baseId : null,
                summary.valid() ? summary.component() : null,
                summary
        );
    }

    public static BladeValidationSummary validateBlade(
            BenchSnapshot snapshot,
            HardwareLookup lookup,
            ScalingSnapshot scaling
    ) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(lookup, "lookup");
        ScalingSnapshot effectiveScaling = (scaling == null) ? ScalingSnapshot.DEFAULT : scaling;

        List<ValidationIssue> issues = new ArrayList<>();
        if (snapshot.baseId == null) {
            issues.add(ValidationIssue.of("beyondstorage.validation.invalid_blade_category", "none"));
            return new BladeValidationSummary(false, issues, 0, 0, 0, 0, 0L, 0, 0, 0, null);
        }

        HardwareDefinition bladeDef = lookup.findByItem(snapshot.baseId).orElse(null);
        if (bladeDef == null) {
            issues.add(ValidationIssue.of("beyondstorage.validation.unknown_component", snapshot.baseId.toString()));
            return new BladeValidationSummary(false, issues, 0, 0, 0, 0, 0L, 0, 0, 0, null);
        }
        if (bladeDef.parsedCategory().orElse(null) != HardwareCategory.BLADE) {
            issues.add(ValidationIssue.of("beyondstorage.validation.invalid_blade_category", snapshot.baseId.toString()));
            return new BladeValidationSummary(false, issues, 0, 0, 0, 0, 0L, 0, 0, 0, null);
        }

        int maxBladeCpus = bladeDef.slots().cpuSockets() > 0 ? bladeDef.slots().cpuSockets() : DEFAULT_BLADE_CPU_SOCKETS;
        int maxBladeRam = bladeDef.slots().ramSlots() > 0 ? bladeDef.slots().ramSlots() : DEFAULT_BLADE_RAM_SLOTS;
        Set<String> bladeSockets = bladeDef.compatibility().effectiveSocketIds();
        String bladeMemType = bladeDef.compatibility().memoryType().map(ServerBenchEngine::norm).orElse("ddr5");

        Map<Identifier, Integer> itemCounts = new HashMap<>();
        itemCounts.merge(bladeDef.item(), 1, Integer::sum);

        List<Identifier> cpuIds = new ArrayList<>(CPU_SLOT_COUNT);
        int highClockCores = 0;
        int bestHighClockStepTicks = 0;
        int manyCoreCores = 0;
        int bestManyCoreStepTicks = 0;
        double cpuFeSum = 0.0;
        double cpuIdleHeatSum = 0.0;
        double cpuLoadDeltaSum = 0.0;

        for (BladeSlotInput entry : snapshot.cpuOrBladeSlots) {
            if (entry == null) {
                continue;
            }
            cpuIds.add(entry.itemId());
            HardwareDefinition cpuDef = lookup.findByItem(entry.itemId()).orElse(null);
            if (cpuDef == null) {
                issues.add(ValidationIssue.of("beyondstorage.validation.unknown_component", entry.itemId().toString()));
                continue;
            }
            if (cpuDef.parsedCategory().orElse(null) != HardwareCategory.CPU) {
                issues.add(ValidationIssue.of("beyondstorage.validation.invalid_cpu_category", entry.itemId().toString()));
                continue;
            }
            itemCounts.merge(cpuDef.item(), 1, Integer::sum);
            Set<String> cpuSockets = cpuDef.compatibility().effectiveSocketIds();
            boolean socketMatch = false;
            for (String socket : cpuSockets) {
                if (bladeSockets.contains(socket)) {
                    socketMatch = true;
                    break;
                }
            }
            if (!socketMatch) {
                issues.add(ValidationIssue.of(
                        "beyondstorage.validation.incompatible_cpu_socket",
                        entry.itemId().toString(),
                        cpuSockets,
                        bladeSockets
                ));
            }

            int stepTicks = CoreConstants.stepTicksForClockMhz(Math.max(1, cpuDef.stats().clockMhz()));
            if (cpuDef.stats().highClock()) {
                highClockCores += Math.max(0, cpuDef.stats().cores());
                bestHighClockStepTicks = (bestHighClockStepTicks == 0)
                        ? stepTicks
                        : Math.min(bestHighClockStepTicks, stepTicks);
            } else {
                manyCoreCores += Math.max(0, cpuDef.stats().cores());
                bestManyCoreStepTicks = (bestManyCoreStepTicks == 0)
                        ? stepTicks
                        : Math.min(bestManyCoreStepTicks, stepTicks);
            }
            cpuFeSum += cpuDef.stats().fePerTick();
            cpuIdleHeatSum += cpuDef.stats().idleHeatHu();
            cpuLoadDeltaSum += Math.max(0, cpuDef.stats().loadHeatHu() - cpuDef.stats().idleHeatHu());
        }

        if (cpuIds.isEmpty()) {
            issues.add(ValidationIssue.of("beyondstorage.validation.missing_cpu", bladeDef.item().toString()));
        } else if (cpuIds.size() > maxBladeCpus) {
            issues.add(ValidationIssue.of("beyondstorage.validation.too_many_cpus", cpuIds.size(), maxBladeCpus));
        }

        List<Identifier> ramIds = new ArrayList<>(RAM_SLOT_COUNT);
        long totalRamMb = 0L;
        for (Identifier ramId : snapshot.ramSlots) {
            if (ramId == null) {
                continue;
            }
            ramIds.add(ramId);
            HardwareDefinition ramDef = lookup.findByItem(ramId).orElse(null);
            if (ramDef == null) {
                issues.add(ValidationIssue.of("beyondstorage.validation.unknown_component", ramId.toString()));
                continue;
            }
            if (ramDef.parsedCategory().orElse(null) != HardwareCategory.RAM) {
                issues.add(ValidationIssue.of("beyondstorage.validation.invalid_ram_category", ramId.toString()));
                continue;
            }
            itemCounts.merge(ramDef.item(), 1, Integer::sum);
            String ramType = ramDef.compatibility().memoryType().map(ServerBenchEngine::norm).orElse("");
            if (!bladeMemType.isEmpty() && !bladeMemType.equals(ramType)) {
                issues.add(ValidationIssue.of(
                        "beyondstorage.validation.incompatible_memory_type",
                        ramId.toString(),
                        ramType,
                        bladeMemType
                ));
            }
            totalRamMb += Math.max(0L, ramDef.stats().ramMb());
        }

        if (ramIds.size() > maxBladeRam) {
            issues.add(ValidationIssue.of("beyondstorage.validation.too_many_ram_sticks", ramIds.size(), maxBladeRam));
        }

        for (Map.Entry<Identifier, Integer> entry : itemCounts.entrySet()) {
            HardwareDefinition def = lookup.findByItem(entry.getKey()).orElse(null);
            if (def != null && def.compatibility().maxPerServer() > 0 && entry.getValue() > def.compatibility().maxPerServer()) {
                issues.add(ValidationIssue.of(
                        "beyondstorage.validation.max_per_server_exceeded",
                        entry.getKey().toString(),
                        entry.getValue(),
                        def.compatibility().maxPerServer()
                ));
            }
        }

        if (!issues.isEmpty()) {
            return new BladeValidationSummary(
                    false, issues, highClockCores, bestHighClockStepTicks, manyCoreCores, bestManyCoreStepTicks, totalRamMb, 0, 0, 0, null
            );
        }

        int baseFe = bladeDef.stats().fePerTick() > 0 ? bladeDef.stats().fePerTick() : DEFAULT_BLADE_BASE_FE;
        int baseHeat = bladeDef.stats().idleHeatHu() > 0 ? bladeDef.stats().idleHeatHu() : DEFAULT_BLADE_BASE_HEAT;
        int finalFe = Math.max(0, (int) Math.round((baseFe + cpuFeSum) * effectiveScaling.feConsumptionMultiplier()));
        int finalIdleHeat = Math.max(0, (int) Math.round((baseHeat + cpuIdleHeatSum) * effectiveScaling.heatGenerationMultiplier()));
        int finalLoadDelta = Math.max(0, (int) Math.round(cpuLoadDeltaSum * effectiveScaling.heatGenerationMultiplier()));
        int finalMaxHeat = Math.max(finalIdleHeat, finalIdleHeat + finalLoadDelta);

        return new BladeValidationSummary(
                true,
                List.of(),
                highClockCores,
                bestHighClockStepTicks,
                manyCoreCores,
                bestManyCoreStepTicks,
                totalRamMb,
                finalFe,
                finalIdleHeat,
                finalMaxHeat,
                new BladeHardwareComponent(cpuIds, ramIds)
        );
    }

    public static long scaleDriveCapacity(HardwareDefinition driveDef, ScalingSnapshot scaling) {
        return Math.max(0L, Math.round((double) driveDef.stats().driveCapacity() * scaling.driveCapacityMultiplier()));
    }

    public static boolean isFluidDrive(HardwareDefinition driveDef) {
        return driveDef.stats().driveKind()
                .map(s -> s.trim().equalsIgnoreCase("fluid"))
                .orElse(false);
    }

    private static @Nullable RiserCageSpec findInstalledRiser(@Nullable Identifier[] expansionSlots, HardwareLookup lookup) {
        if (expansionSlots == null) {
            return null;
        }
        for (Identifier expId : expansionSlots) {
            if (expId == null) {
                continue;
            }
            HardwareDefinition expDef = lookup.findByItem(expId).orElse(null);
            if (expDef == null || expDef.parsedCategory().orElse(null) != HardwareCategory.EXPANSION_CARD) {
                continue;
            }
            RiserCageSpec riser = HardwareProfileValidator.resolveRiserCage(expDef);
            if (riser != null) {
                return riser;
            }
        }
        return null;
    }

    private static @Nullable HardwareCategory categoryOf(Identifier itemId, HardwareLookup lookup) {
        return lookup.findByItem(itemId)
                .flatMap(HardwareDefinition::parsedCategory)
                .orElse(null);
    }

    private static String norm(String raw) {
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    private static <T> T[] copyFixed(@Nullable T[] src, int length, java.util.function.IntFunction<T[]> factory) {
        T[] out = factory.apply(length);
        if (src != null) {
            System.arraycopy(src, 0, out, 0, Math.min(length, src.length));
        }
        return out;
    }

    /**
     * Convenience helper for tests/UI to count non-null entries in a fixed array.
     */
    public static int countOccupied(Object[] slots) {
        int count = 0;
        for (Object slot : slots) {
            if (slot != null) {
                count++;
            }
        }
        return count;
    }

    /**
     * Convenience helper returning the highest step frequency in MHz from a list of CPUs/blades
     * matching {@link CoreConstants#stepTicksForClockMhz(int)} display rounding.
     */
    public static int estimateDisplayClockMhz(int stepTicks) {
        if (stepTicks <= 0) {
            return 0;
        }
        if (stepTicks <= 1) {
            return 5_000;
        }
        return Math.max(100, 10_000 / stepTicks);
    }

    /**
     * Generates an automatic placeholder server name (for example {@code 1U-NVMe-Server} or
     * {@code 4U-HDD-Server}) based on chassis height and installed drives/role.
     */
    public static String suggestServerPlaceholderName(BenchSnapshot snapshot, HardwareLookup lookup) {
        if (snapshot == null || snapshot.baseId() == null) {
            return "1U-Server";
        }
        int heightU = lookup.findByItem(snapshot.baseId())
                .map(def -> Math.max(1, def.stats().heightU()))
                .orElse(1);

        int nvme = 0;
        int sas = 0;
        int sata = 0;
        int hdd = 0;
        for (DriveSlotInput d : snapshot.driveSlots()) {
            if (d == null) {
                continue;
            }
            HardwareDefinition def = lookup.findByItem(d.itemId()).orElse(null);
            String ff = def != null ? def.compatibility().formFactor().orElse("") : "";
            String iface = def != null ? def.compatibility().storageInterface().orElse("") : "";
            byte media = de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.classifyDriveKey(
                    d.itemId().getPath(), ff, iface);
            switch (media) {
                case de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.MEDIA_NVME -> nvme++;
                case de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.MEDIA_SAS -> sas++;
                case de.mts.beyondstorage.core.storage.hsm.DriveMediaSummary.MEDIA_SATA -> sata++;
                default -> hdd++;
            }
        }
        if (nvme + sas + sata + hdd > 0) {
            String role = (nvme >= Math.max(sas, Math.max(sata, hdd))) ? "NVMe"
                    : (sas >= Math.max(sata, hdd) ? "SAS" : (sata >= hdd ? "SATA" : "HDD"));
            return de.mts.beyondstorage.core.rack.ServerIdentity.suggestPlaceholderName(heightU, role);
        }
        if (snapshot.boardId() != null) {
            HardwareDefinition boardDef = lookup.findByItem(snapshot.boardId()).orElse(null);
            if (boardDef != null && isBladeBackplane(boardDef)) {
                return de.mts.beyondstorage.core.rack.ServerIdentity.suggestPlaceholderName(heightU, "Blade");
            }
        }
        for (Identifier expId : snapshot.expansionSlots()) {
            if (expId != null && categoryOf(expId, lookup) == HardwareCategory.GPU) {
                return de.mts.beyondstorage.core.rack.ServerIdentity.suggestPlaceholderName(heightU, "GPU");
            }
        }
        return de.mts.beyondstorage.core.rack.ServerIdentity.suggestPlaceholderName(heightU, "Compute");
    }

    /**
     * Computes a detailed NIC port and speed summary matching {@code DevicePortIntrospector.introspectServer}
     * from a live {@code server_bench} snapshot. Falls back to {@code 1x 1G RJ45 (Onboard LOM)}.
     */
    public static ResolvedServerProfile.ServerNicSummary computeServerNicSummary(
            @Nullable BenchSnapshot snapshot,
            @Nullable HardwareLookup lookup
    ) {
        if (snapshot == null || lookup == null) {
            return ResolvedServerProfile.ServerNicSummary.FALLBACK_LOM;
        }
        List<Identifier> cards = new ArrayList<>(EXP_SLOT_COUNT);
        for (Identifier expId : snapshot.expansionSlots()) {
            if (expId != null) {
                cards.add(expId);
            }
        }
        return buildServerNicSummary(snapshot.boardId(), cards, lookup);
    }

    /**
     * Computes a detailed NIC port and speed summary matching {@code DevicePortIntrospector.introspectServer}
     * from an assembled {@link ServerHardwareComponent}. Falls back to {@code 1x 1G RJ45 (Onboard LOM)}.
     */
    public static ResolvedServerProfile.ServerNicSummary computeServerNicSummary(
            @Nullable ServerHardwareComponent hardware,
            @Nullable HardwareLookup lookup
    ) {
        if (hardware == null || lookup == null) {
            return ResolvedServerProfile.ServerNicSummary.FALLBACK_LOM;
        }
        return buildServerNicSummary(hardware.boardId(), hardware.cardIds(), lookup);
    }

    /**
     * Returns the highest single-port NIC speed in Mbps across onboard and installed PCIe NICs
     * (or {@code 1_000L} for the onboard LOM fallback).
     */
    public static long maxNicPortMbps(@Nullable BenchSnapshot snapshot, @Nullable HardwareLookup lookup) {
        if (snapshot == null || lookup == null) {
            return 1_000L;
        }
        long max = 0L;
        if (snapshot.boardId() != null) {
            HardwareDefinition boardDef = lookup.findByItem(snapshot.boardId()).orElse(null);
            if (boardDef != null && boardDef.stats().nicPorts() > 0) {
                max = Math.max(max, boardDef.stats().nicPortMbps() > 0 ? boardDef.stats().nicPortMbps() : 1_000L);
            }
        }
        for (Identifier expId : snapshot.expansionSlots()) {
            if (expId == null) {
                continue;
            }
            HardwareDefinition cardDef = lookup.findByItem(expId).orElse(null);
            if (cardDef != null && cardDef.stats().nicPorts() > 0) {
                max = Math.max(max, cardDef.stats().nicPortMbps() > 0 ? cardDef.stats().nicPortMbps() : 1_000L);
            }
        }
        return max > 0L ? max : 1_000L;
    }

    private static ResolvedServerProfile.ServerNicSummary buildServerNicSummary(
            @Nullable Identifier boardId,
            List<Identifier> cardIds,
            HardwareLookup lookup
    ) {
        List<String> portLines = new ArrayList<>();
        Map<String, ResolvedServerProfile.NicPortGroup> groups = new java.util.LinkedHashMap<>();
        int ethCounter = 0;
        int sfpCounter = 0;
        int qsfpCounter = 0;
        int totalPorts = 0;
        long aggregateMbps = 0L;

        if (boardId != null) {
            HardwareDefinition boardDef = lookup.findByItem(boardId).orElse(null);
            if (boardDef != null && boardDef.stats().nicPorts() > 0) {
                int count = boardDef.stats().nicPorts();
                long mbps = boardDef.stats().nicPortMbps() > 0 ? boardDef.stats().nicPortMbps() : 1_000L;
                String media = inferNicMediaLabel(boardId.getPath(), mbps);
                String speedText = formatNicSpeed(mbps);
                for (int i = 0; i < count; i++) {
                    String iface;
                    if ("RJ45".equals(media)) {
                        iface = "eth" + ethCounter++;
                    } else if (media.startsWith("QSFP") || "OSFP".equals(media)) {
                        iface = "qsfp" + qsfpCounter++;
                    } else {
                        iface = "sfp" + sfpCounter++;
                    }
                    portLines.add(iface + ": " + speedText + " " + media + " [" + boardId.getPath() + "]");
                }
                String key = mbps + "|" + media;
                ResolvedServerProfile.NicPortGroup prev = groups.get(key);
                groups.put(key, new ResolvedServerProfile.NicPortGroup((prev == null ? 0 : prev.count()) + count, mbps, media));
                totalPorts += count;
                aggregateMbps += (long) count * mbps;
            }
        }

        for (Identifier cardId : cardIds) {
            if (cardId == null) {
                continue;
            }
            HardwareDefinition cardDef = lookup.findByItem(cardId).orElse(null);
            if (cardDef == null || cardDef.stats().nicPorts() <= 0) {
                continue;
            }
            int count = cardDef.stats().nicPorts();
            long mbps = cardDef.stats().nicPortMbps() > 0 ? cardDef.stats().nicPortMbps() : 1_000L;
            String media = inferNicMediaLabel(cardId.getPath(), mbps);
            String speedText = formatNicSpeed(mbps);
            for (int i = 0; i < count; i++) {
                String iface;
                if ("RJ45".equals(media)) {
                    iface = "eth" + ethCounter++;
                } else if (media.startsWith("QSFP") || "OSFP".equals(media)) {
                    iface = "qsfp" + qsfpCounter++;
                } else {
                    iface = "sfp" + sfpCounter++;
                }
                portLines.add(iface + ": " + speedText + " " + media + " [" + cardId.getPath() + "]");
            }
            String key = mbps + "|" + media;
            ResolvedServerProfile.NicPortGroup prev = groups.get(key);
            groups.put(key, new ResolvedServerProfile.NicPortGroup((prev == null ? 0 : prev.count()) + count, mbps, media));
            totalPorts += count;
            aggregateMbps += (long) count * mbps;
        }

        if (totalPorts <= 0) {
            return ResolvedServerProfile.ServerNicSummary.FALLBACK_LOM;
        }

        String compactLabel;
        if (groups.size() == 1) {
            ResolvedServerProfile.NicPortGroup g = groups.values().iterator().next();
            compactLabel = g.count() + "x " + formatNicSpeed(g.portMbps()) + " " + g.mediaLabel();
        } else {
            compactLabel = totalPorts + "P (" + formatNicSpeed(aggregateMbps) + ")";
        }

        return new ResolvedServerProfile.ServerNicSummary(
                totalPorts,
                aggregateMbps,
                false,
                compactLabel,
                portLines
        );
    }

    /**
     * Infers the physical NIC connector label from item registry path and per-port link speed.
     */
    public static String inferNicMediaLabel(@Nullable String itemPath, long mbps) {
        String lower = (itemPath == null) ? "" : itemPath.toLowerCase(Locale.ROOT);
        if (lower.contains("osfp")) {
            return "OSFP";
        }
        if (lower.contains("qsfp_dd") || lower.contains("qsfp-dd")) {
            return "QSFP-DD";
        }
        if (lower.contains("qsfp56")) {
            return "QSFP56";
        }
        if (lower.contains("qsfp28")) {
            return "QSFP28";
        }
        if (lower.contains("qsfp")) {
            return "QSFP+";
        }
        if (lower.contains("sfp56")) {
            return "SFP56";
        }
        if (lower.contains("sfp28")) {
            return "SFP28";
        }
        if (lower.contains("sfp")) {
            if (mbps >= 50_000L) {
                return "SFP56";
            }
            if (mbps >= 25_000L) {
                return "SFP28";
            }
            return "SFP+";
        }
        if (lower.contains("rj45")) {
            return "RJ45";
        }
        if (mbps >= 800_000L) {
            return "OSFP";
        }
        if (mbps >= 400_000L) {
            return "QSFP-DD";
        }
        if (mbps >= 200_000L) {
            return "QSFP56";
        }
        if (mbps >= 100_000L) {
            return "QSFP28";
        }
        if (mbps >= 40_000L) {
            return "QSFP+";
        }
        if (mbps >= 25_000L) {
            return "SFP28";
        }
        if (mbps >= 10_000L) {
            return "SFP+";
        }
        return "RJ45";
    }

    /**
     * Formats link speed in Mbps into a compact label ({@code 1G}, {@code 2.5G}, {@code 25G}, {@code 100G}, etc.).
     */
    public static String formatNicSpeed(long mbps) {
        if (mbps >= 1_000L && mbps % 1_000L == 0L) {
            return (mbps / 1_000L) + "G";
        }
        if (mbps >= 1_000L) {
            return String.format(Locale.ROOT, "%.1fG", mbps / 1000.0);
        }
        return Math.max(0L, mbps) + "M";
    }

    /**
     * Formats aggregate throughput in Mbps with unit suffix ({@code 50 Gbps}, {@code 2.5 Gbps}, {@code 100 Mbps}).
     */
    public static String formatAggregateGbps(long mbps) {
        if (mbps >= 1_000L && mbps % 1_000L == 0L) {
            return (mbps / 1_000L) + " Gbps";
        }
        if (mbps >= 1_000L) {
            return String.format(Locale.ROOT, "%.1f Gbps", mbps / 1000.0);
        }
        return Math.max(0L, mbps) + " Mbps";
    }

    /**
     * Returns a copy of {@code slots} with all indices cleared (used for testing).
     */
    public static void clearArray(Object[] slots) {
        Arrays.fill(slots, null);
    }
}
