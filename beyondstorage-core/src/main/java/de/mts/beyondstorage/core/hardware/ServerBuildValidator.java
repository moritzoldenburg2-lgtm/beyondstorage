package de.mts.beyondstorage.core.hardware;

import de.mts.beyondstorage.core.hardware.ServerBuildValidationResult.BuildError;
import de.mts.beyondstorage.core.hardware.ServerBuildValidationResult.BuildErrorCode;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Deterministic event-driven validator for server chassis, mainboard, riser cage, CPU, RAM,
 * PCIe expansion card, drive-port, thermal density surcharge, and NIC downlink compatibility.
 *
 * <p>Intended for assembly/bench mutation events (zero tick-loop allocations).</p>
 */
public final class ServerBuildValidator {
    /**
     * Combined CPU TDP threshold (in HU) above which dual-socket 1U servers incur a thermal density surcharge.
     */
    public static final int ONE_U_DUAL_CPU_TDP_THRESHOLD_HU = 180;

    /**
     * Divisor applied to excess dual-socket 1U CPU TDP HU above {@link #ONE_U_DUAL_CPU_TDP_THRESHOLD_HU}.
     */
    public static final int ONE_U_DUAL_CPU_SURCHARGE_DIVISOR = 4;

    /**
     * Upper bound on the deterministic 1U dual-socket thermal density surcharge (in HU).
     */
    public static final int MAX_ONE_U_THERMAL_SURCHARGE_HU = 400;

    /**
     * Default maximum chassis height (in rack units) for {@link MainboardInput} convenience overloads.
     */
    public static final int DEFAULT_MAX_CHASSIS_U = 4;

    private static final Comparator<PcieCardInput> CARD_PLACEMENT_ORDER = Comparator
            .comparingInt(ServerBuildValidator::placementPriority)
            .thenComparing(Comparator.comparingInt(ServerBuildValidator::effectivePcieLanes).reversed())
            .thenComparing(PcieCardInput::cardId);

    private ServerBuildValidator() {
    }

    /**
     * Chassis specification input for build validation.
     */
    public record ChassisInput(
            String id,
            int heightU,
            List<PcieSlotSpec> defaultSlots,
            boolean supportsSxm
    ) {
        public ChassisInput {
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException("ChassisInput id must not be null or blank");
            }
            if (heightU < 1) {
                throw new IllegalArgumentException("ChassisInput heightU must be >= 1: " + heightU);
            }
            Objects.requireNonNull(defaultSlots, "defaultSlots");
            defaultSlots = List.copyOf(defaultSlots);
        }

        public ChassisInput(String id, int heightU, List<PcieSlotSpec> defaultSlots) {
            this(id, heightU, defaultSlots, false);
        }
    }

    /**
     * Mainboard specification input for build validation.
     */
    public record MainboardInput(
            String id,
            int formFactorMinU,
            int maxChassisU,
            int cpuSockets,
            Set<String> acceptedSockets,
            Set<String> acceptedDdrGenerations,
            int ramSlots,
            int basePcieLanes,
            int onboardDrivePorts,
            boolean isSxmBaseboard
    ) {
        public MainboardInput {
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException("MainboardInput id must not be null or blank");
            }
            if (formFactorMinU < 1) {
                throw new IllegalArgumentException("formFactorMinU must be >= 1: " + formFactorMinU);
            }
            if (maxChassisU < formFactorMinU) {
                throw new IllegalArgumentException(
                        "maxChassisU (" + maxChassisU + ") must be >= formFactorMinU (" + formFactorMinU + ")");
            }
            if (cpuSockets < 1) {
                throw new IllegalArgumentException("cpuSockets must be >= 1: " + cpuSockets);
            }
            Objects.requireNonNull(acceptedSockets, "acceptedSockets");
            Objects.requireNonNull(acceptedDdrGenerations, "acceptedDdrGenerations");
            acceptedSockets = Set.copyOf(acceptedSockets);
            acceptedDdrGenerations = Set.copyOf(acceptedDdrGenerations);
            if (ramSlots < 0) {
                throw new IllegalArgumentException("ramSlots must be >= 0: " + ramSlots);
            }
            if (basePcieLanes < 0) {
                throw new IllegalArgumentException("basePcieLanes must be >= 0: " + basePcieLanes);
            }
            if (onboardDrivePorts < 0) {
                throw new IllegalArgumentException("onboardDrivePorts must be >= 0: " + onboardDrivePorts);
            }
        }

        public MainboardInput(
                String id,
                int formFactorMinU,
                int cpuSockets,
                Set<String> acceptedSockets,
                Set<String> acceptedDdrGenerations,
                int ramSlots,
                int basePcieLanes,
                int onboardDrivePorts,
                boolean isSxmBaseboard
        ) {
            this(
                    id,
                    formFactorMinU,
                    Math.max(DEFAULT_MAX_CHASSIS_U, formFactorMinU),
                    cpuSockets,
                    acceptedSockets,
                    acceptedDdrGenerations,
                    ramSlots,
                    basePcieLanes,
                    onboardDrivePorts,
                    isSxmBaseboard
            );
        }

        public MainboardInput(
                String id,
                int formFactorMinU,
                int cpuSockets,
                Set<String> acceptedSockets,
                Set<String> acceptedDdrGenerations,
                int ramSlots,
                int basePcieLanes,
                int onboardDrivePorts
        ) {
            this(
                    id,
                    formFactorMinU,
                    Math.max(DEFAULT_MAX_CHASSIS_U, formFactorMinU),
                    cpuSockets,
                    acceptedSockets,
                    acceptedDdrGenerations,
                    ramSlots,
                    basePcieLanes,
                    onboardDrivePorts,
                    false
            );
        }
    }

    /**
     * Installed CPU input for build validation.
     */
    public record CpuInput(
            String modelId,
            String socketId,
            int cores,
            int clockMhz,
            int pcieLanes,
            int tdpHeatHu
    ) {
        public CpuInput {
            if (modelId == null || modelId.isBlank()) {
                throw new IllegalArgumentException("CpuInput modelId must not be null or blank");
            }
            if (socketId == null || socketId.isBlank()) {
                throw new IllegalArgumentException("CpuInput socketId must not be null or blank");
            }
            if (cores < 0) {
                throw new IllegalArgumentException("cores must be >= 0: " + cores);
            }
            if (clockMhz < 0) {
                throw new IllegalArgumentException("clockMhz must be >= 0: " + clockMhz);
            }
            if (pcieLanes < 0) {
                throw new IllegalArgumentException("pcieLanes must be >= 0: " + pcieLanes);
            }
            if (tdpHeatHu < 0) {
                throw new IllegalArgumentException("tdpHeatHu must be >= 0: " + tdpHeatHu);
            }
        }
    }

    /**
     * Installed RAM module input for build validation.
     */
    public record RamInput(
            String ddrGeneration,
            long capacityMb
    ) {
        public RamInput {
            if (ddrGeneration == null || ddrGeneration.isBlank()) {
                throw new IllegalArgumentException("RamInput ddrGeneration must not be null or blank");
            }
            if (capacityMb < 0L) {
                throw new IllegalArgumentException("capacityMb must be >= 0: " + capacityMb);
            }
        }
    }

    /**
     * Installed PCIe (or SXM mezzanine) expansion card input for build validation.
     */
    public record PcieCardInput(
            String cardId,
            PcieCardCategory category,
            PcieCardHeight height,
            PcieSlotWidth width,
            int pcieLanes,
            int drivePorts,
            int nicPorts,
            long nicPerPortMbps
    ) {
        public PcieCardInput {
            if (cardId == null || cardId.isBlank()) {
                throw new IllegalArgumentException("PcieCardInput cardId must not be null or blank");
            }
            Objects.requireNonNull(category, "category");
            Objects.requireNonNull(height, "height");
            Objects.requireNonNull(width, "width");
            if (pcieLanes < 0) {
                throw new IllegalArgumentException("pcieLanes must be >= 0: " + pcieLanes);
            }
            if (drivePorts < 0) {
                throw new IllegalArgumentException("drivePorts must be >= 0: " + drivePorts);
            }
            if (nicPorts < 0) {
                throw new IllegalArgumentException("nicPorts must be >= 0: " + nicPorts);
            }
            if (nicPerPortMbps < 0L) {
                throw new IllegalArgumentException("nicPerPortMbps must be >= 0: " + nicPerPortMbps);
            }
        }
    }

    /**
     * Validates a complete server hardware configuration and returns a structured result with diagnostics
     * and derived lane, RAM-slot, drive-port, thermal surcharge, and NIC downlink totals.
     *
     * <p>When {@code riserCage} is non-null, its {@link RiserCageSpec#requiredChassisU()} must strictly
     * match {@code chassis.heightU()} (e.g. a 2U riser cannot be installed in a 1U or 4U chassis).</p>
     */
    public static ServerBuildValidationResult validate(
            ChassisInput chassis,
            MainboardInput board,
            RiserCageSpec riserCage,
            List<CpuInput> installedCpus,
            List<RamInput> installedRam,
            List<PcieCardInput> installedCards,
            int installedDriveCount
    ) {
        Objects.requireNonNull(chassis, "chassis");
        Objects.requireNonNull(board, "board");
        Objects.requireNonNull(installedCpus, "installedCpus");
        Objects.requireNonNull(installedRam, "installedRam");
        Objects.requireNonNull(installedCards, "installedCards");
        if (installedDriveCount < 0) {
            throw new IllegalArgumentException("installedDriveCount must be >= 0: " + installedDriveCount);
        }

        List<BuildError> errors = new ArrayList<>();

        // 1. Chassis <-> Mainboard compatibility
        if (board.formFactorMinU() > chassis.heightU() || chassis.heightU() > board.maxChassisU()) {
            errors.add(new BuildError(
                    BuildErrorCode.CHASSIS_BOARD_MISMATCH,
                    board.id(),
                    "Mainboard " + board.id() + " (min " + board.formFactorMinU()
                            + "U, max " + board.maxChassisU() + "U) does not fit chassis "
                            + chassis.id() + " (" + chassis.heightU() + "U)"));
        }
        if (board.isSxmBaseboard() && !chassis.supportsSxm()) {
            errors.add(new BuildError(
                    BuildErrorCode.CHASSIS_BOARD_MISMATCH,
                    board.id(),
                    "SXM baseboard " + board.id() + " requires an SXM-capable chassis, got " + chassis.id()));
        }

        // 2. Riser <-> Chassis compatibility (strict requiredChassisU match)
        if (riserCage != null && riserCage.requiredChassisU() != chassis.heightU()) {
            errors.add(new BuildError(
                    BuildErrorCode.RISER_CHASSIS_MISMATCH,
                    riserCage.id(),
                    "Riser cage " + riserCage.id() + " requires " + riserCage.requiredChassisU()
                            + "U chassis, got " + chassis.id() + " (" + chassis.heightU() + "U)"));
        }

        List<PcieSlotSpec> activeSlots = riserCage != null ? riserCage.slots() : chassis.defaultSlots();

        // 3. CPU <-> Socket & Multi-Socket validation
        int cpuCount = installedCpus.size();
        if (cpuCount == 0) {
            errors.add(new BuildError(
                    BuildErrorCode.MISSING_CPU,
                    board.id(),
                    "Mainboard " + board.id() + " requires at least 1 CPU"));
        } else if (cpuCount > board.cpuSockets()) {
            errors.add(new BuildError(
                    BuildErrorCode.TOO_MANY_CPUS,
                    board.id(),
                    "Installed " + cpuCount + " CPUs on " + board.cpuSockets() + "-socket board " + board.id()));
        }

        int totalCpuPcieLanes = 0;
        int totalCpuTdpHu = 0;
        String referenceCpuModel = null;
        boolean mismatchEmitted = false;
        for (CpuInput cpu : installedCpus) {
            Objects.requireNonNull(cpu, "cpu");
            totalCpuPcieLanes += cpu.pcieLanes();
            totalCpuTdpHu += cpu.tdpHeatHu();

            if (!board.acceptedSockets().contains(cpu.socketId())) {
                errors.add(new BuildError(
                        BuildErrorCode.CPU_SOCKET_MISMATCH,
                        cpu.modelId(),
                        "CPU " + cpu.modelId() + " uses socket " + cpu.socketId()
                                + " which is not accepted by board " + board.id()));
            }
            if (board.cpuSockets() > 1) {
                if (referenceCpuModel == null) {
                    referenceCpuModel = cpu.modelId();
                } else if (!mismatchEmitted && !referenceCpuModel.equals(cpu.modelId())) {
                    mismatchEmitted = true;
                    errors.add(new BuildError(
                            BuildErrorCode.CPU_MODEL_MISMATCH_MULTI_SOCKET,
                            cpu.modelId(),
                            "Multi-socket board " + board.id() + " requires identical CPU models (found "
                                    + referenceCpuModel + " and " + cpu.modelId() + ")"));
                }
            }
        }

        int availablePcieLanes = (cpuCount > 0 && totalCpuPcieLanes > 0)
                ? totalCpuPcieLanes
                : board.basePcieLanes();

        int availableRamSlots;
        if (cpuCount == 0) {
            availableRamSlots = 0;
        } else if (board.cpuSockets() > 1) {
            int effectiveCpus = Math.min(cpuCount, board.cpuSockets());
            availableRamSlots = board.ramSlots() == 0
                    ? 0
                    : Math.max(1, (board.ramSlots() * effectiveCpus) / board.cpuSockets());
        } else {
            availableRamSlots = board.ramSlots();
        }

        // 4. RAM <-> DDR generation & active channel limit
        for (RamInput ram : installedRam) {
            Objects.requireNonNull(ram, "ram");
            if (!board.acceptedDdrGenerations().contains(ram.ddrGeneration())) {
                errors.add(new BuildError(
                        BuildErrorCode.RAM_GENERATION_MISMATCH,
                        ram.ddrGeneration(),
                        "RAM generation " + ram.ddrGeneration()
                                + " is not accepted by board " + board.id()));
            }
        }
        if (installedRam.size() > availableRamSlots) {
            errors.add(new BuildError(
                    BuildErrorCode.RAM_CHANNEL_LIMIT_EXCEEDED,
                    board.id(),
                    "Installed " + installedRam.size() + " DIMMs exceeds "
                            + availableRamSlots + " active RAM slots on board " + board.id()));
        }

        // 5. PCIe Geometry & Riser-Cage optimal deterministic slot matching
        List<PcieCardInput> sortedCards = new ArrayList<>(installedCards.size());
        for (PcieCardInput card : installedCards) {
            sortedCards.add(Objects.requireNonNull(card, "card"));
        }
        sortedCards.sort(CARD_PLACEMENT_ORDER);

        boolean[] slotOccupied = new boolean[activeSlots.size()];
        for (PcieCardInput card : sortedCards) {
            boolean anyPhysicallyCompatible = false;
            for (PcieSlotSpec slot : activeSlots) {
                if (slot.physicallyFits(card.height(), card.width())) {
                    anyPhysicallyCompatible = true;
                    break;
                }
            }
            if (!anyPhysicallyCompatible) {
                errors.add(new BuildError(
                        BuildErrorCode.HEIGHT_OR_WIDTH_EXCEEDED,
                        card.cardId(),
                        "Card " + card.cardId() + " (" + card.height().id() + ", " + card.width().id()
                                + ") does not physically fit any slot in chassis " + chassis.id()
                                + (riserCage != null ? " with riser " + riserCage.id() : "")));
                continue;
            }

            int cardLanes = effectivePcieLanes(card);
            int bestSlotIdx = findTightestFreeSlot(activeSlots, slotOccupied, card, cardLanes);
            if (bestSlotIdx >= 0) {
                slotOccupied[bestSlotIdx] = true;
            } else {
                errors.add(new BuildError(
                        BuildErrorCode.RISER_SLOT_CAPACITY_EXCEEDED,
                        card.cardId(),
                        "No free compatible slot available for card " + card.cardId()
                                + " (" + card.height().id() + ", " + card.width().id()
                                + ", x" + cardLanes + ")"));
            }
        }

        // 6. PCIe-Lane-Budget (SAS_EXPANDER consumes 0 CPU lanes), HBA dependency, Drive ports, NIC summary
        int usedPcieLanes = 0;
        boolean hasHba = false;
        int totalDrivePorts = board.onboardDrivePorts();
        int totalNicPorts = 0;
        long aggregateNicMbps = 0L;

        for (PcieCardInput card : sortedCards) {
            usedPcieLanes += effectivePcieLanes(card);
            if (card.category() == PcieCardCategory.STORAGE_HBA) {
                hasHba = true;
            }
            if (card.category() == PcieCardCategory.STORAGE_HBA
                    || card.category() == PcieCardCategory.SAS_EXPANDER
                    || card.category() == PcieCardCategory.NVME_CARRIER_CARD) {
                totalDrivePorts += card.drivePorts();
            }
            if (card.nicPorts() > 0) {
                totalNicPorts += card.nicPorts();
                aggregateNicMbps += (long) card.nicPorts() * card.nicPerPortMbps();
            }
        }

        if (usedPcieLanes > availablePcieLanes) {
            errors.add(new BuildError(
                    BuildErrorCode.PCIE_LANE_BUDGET_EXCEEDED,
                    board.id(),
                    "PCIe lane usage " + usedPcieLanes + " exceeds available " + availablePcieLanes + " lanes"));
        }

        // 7. SAS Expander requires at least 1 STORAGE_HBA
        if (!hasHba) {
            for (PcieCardInput card : sortedCards) {
                if (card.category() == PcieCardCategory.SAS_EXPANDER) {
                    errors.add(new BuildError(
                            BuildErrorCode.EXPANDER_WITHOUT_HBA,
                            card.cardId(),
                            "SAS expander " + card.cardId() + " requires at least one STORAGE_HBA"));
                }
            }
        }

        // 8. Drive-Port-Budget
        if (installedDriveCount > totalDrivePorts) {
            errors.add(new BuildError(
                    BuildErrorCode.DRIVE_PORT_BUDGET_EXCEEDED,
                    board.id(),
                    "Installed " + installedDriveCount + " drives exceeds " + totalDrivePorts + " available drive ports"));
        }

        // 9. 1U Dual-Socket thermal density surcharge
        int thermalDensitySurchargeHu = 0;
        if (chassis.heightU() == 1 && cpuCount >= 2) {
            int raw = Math.max(0, (totalCpuTdpHu - ONE_U_DUAL_CPU_TDP_THRESHOLD_HU) / ONE_U_DUAL_CPU_SURCHARGE_DIVISOR);
            thermalDensitySurchargeHu = Math.min(MAX_ONE_U_THERMAL_SURCHARGE_HU, raw);
        }

        // 10. NIC downlink summary
        boolean mlagCapable = totalNicPorts >= 2;

        return new ServerBuildValidationResult(
                errors.isEmpty(),
                errors,
                usedPcieLanes,
                availablePcieLanes,
                availableRamSlots,
                totalDrivePorts,
                installedDriveCount,
                thermalDensitySurchargeHu,
                totalNicPorts,
                aggregateNicMbps,
                mlagCapable
        );
    }

    /**
     * Effective CPU PCIe lanes consumed by {@code card}. {@link PcieCardCategory#SAS_EXPANDER} consumes {@code 0}.
     */
    public static int effectivePcieLanes(PcieCardInput card) {
        Objects.requireNonNull(card, "card");
        return card.category() == PcieCardCategory.SAS_EXPANDER ? 0 : card.pcieLanes();
    }

    private static int placementPriority(PcieCardInput card) {
        if (card.height() == PcieCardHeight.SXM_MEZZANINE) {
            return 0;
        }
        if (card.height() == PcieCardHeight.FULL_HEIGHT) {
            return card.width() == PcieSlotWidth.DOUBLE_SLOT ? 1 : 2;
        }
        return card.width() == PcieSlotWidth.DOUBLE_SLOT ? 3 : 4;
    }

    private static int findTightestFreeSlot(
            List<PcieSlotSpec> slots,
            boolean[] slotOccupied,
            PcieCardInput card,
            int cardLanes
    ) {
        int bestIdx = -1;
        int bestHeightRank = Integer.MAX_VALUE;
        int bestWidthRank = Integer.MAX_VALUE;
        int bestMaxLanes = Integer.MAX_VALUE;

        for (int i = 0; i < slots.size(); i++) {
            if (slotOccupied[i]) {
                continue;
            }
            PcieSlotSpec slot = slots.get(i);
            if (!slot.canFit(card.height(), card.width(), cardLanes)) {
                continue;
            }
            int heightRank = slotHeightRank(slot.maxHeight());
            int widthRank = slot.maxWidth().slotsConsumed();
            int maxLanes = slot.maxLanes();
            if (heightRank < bestHeightRank
                    || (heightRank == bestHeightRank && widthRank < bestWidthRank)
                    || (heightRank == bestHeightRank && widthRank == bestWidthRank && maxLanes < bestMaxLanes)) {
                bestIdx = i;
                bestHeightRank = heightRank;
                bestWidthRank = widthRank;
                bestMaxLanes = maxLanes;
            }
        }
        return bestIdx;
    }

    private static int slotHeightRank(PcieCardHeight height) {
        return switch (height) {
            case LOW_PROFILE -> 1;
            case FULL_HEIGHT -> 2;
            case SXM_MEZZANINE -> 3;
        };
    }
}
