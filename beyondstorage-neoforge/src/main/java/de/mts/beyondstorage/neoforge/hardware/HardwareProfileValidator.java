package de.mts.beyondstorage.neoforge.hardware;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.compute.ComputeProfile;
import de.mts.beyondstorage.core.hardware.PcieCardHeight;
import de.mts.beyondstorage.core.hardware.PcieSlotSpec;
import de.mts.beyondstorage.core.hardware.PcieSlotWidth;
import de.mts.beyondstorage.core.hardware.RiserCageSpec;
import de.mts.beyondstorage.core.hardware.ServerBuildValidator;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.neoforge.component.BladeHardwareComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareCategory;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Pure validation & stat aggregation engine shared between {@code server_bench} live preview and
 * rack insertion. Evaluates all Design-Freeze v1.0 compatibility rules without requiring a running
 * Minecraft server.
 */
public final class HardwareProfileValidator {
    private static final int DEFAULT_BLADE_BASE_FE = 20;
    private static final int DEFAULT_BLADE_BASE_HEAT = 15;
    private static final int DEFAULT_MAX_BLADES = 4;
    private static final int DEFAULT_BLADE_CPU_SOCKETS = 2;
    private static final int DEFAULT_BLADE_RAM_SLOTS = 8;

    private HardwareProfileValidator() {
    }

    public static HardwareValidationResult validate(
            ServerHardwareComponent server,
            HardwareLookup lookup,
            ScalingSnapshot scaling
    ) {
        Objects.requireNonNull(server, "server");
        Objects.requireNonNull(lookup, "lookup");
        ScalingSnapshot effectiveScaling = (scaling == null) ? ScalingSnapshot.DEFAULT : scaling;

        List<ValidationIssue> issues = new ArrayList<>();
        Map<Identifier, Integer> itemCounts = new HashMap<>();

        // 1. Chassis
        HardwareDefinition chassis = requireCategory(
                server.chassisId(), HardwareCategory.CHASSIS, lookup, issues,
                "beyondstorage.validation.missing_chassis", "beyondstorage.validation.invalid_chassis_category"
        );
        // 2. Board
        HardwareDefinition board = requireCategory(
                server.boardId(), HardwareCategory.BOARD, lookup, issues,
                "beyondstorage.validation.missing_board", "beyondstorage.validation.invalid_board_category"
        );

        if (chassis == null || board == null) {
            return HardwareValidationResult.failed(issues);
        }

        incrementCount(itemCounts, chassis.item());
        incrementCount(itemCounts, board.item());

        int chassisHeightU = Math.max(1, chassis.stats().heightU());
        String chassisTag = chassis.compatibility().chassisTag().orElse(null);

        checkChassisRequirements(board, chassisHeightU, chassisTag, issues, "board");

        Set<String> boardSockets = board.compatibility().effectiveSocketIds();
        String boardSlotType = board.compatibility().slotType().map(HardwareProfileValidator::norm).orElse("");
        boolean isBladeBoard = boardSockets.contains("blade_bay") || boardSlotType.equals("blade_bay");
        boolean isSxmBoard = boardSlotType.equals("sxm2") || boardSlotType.equals("sxm5");

        // 3. CPUs / Blades & RAM
        List<HardwareDefinition> resolvedCpus = new ArrayList<>();
        long totalRamMb = 0L;
        int bladeBaseFe = 0;
        int bladeBaseHeat = 0;
        int installedBladeCount = 0;
        int usedPcieLanes = 0;

        if (isBladeBoard) {
            int maxBlades = board.slots().cpuSockets() > 0
                    ? Math.min(DEFAULT_MAX_BLADES, board.slots().cpuSockets())
                    : (board.slots().expansionSlots() > 0 && boardSlotType.equals("blade_bay")
                    ? Math.min(DEFAULT_MAX_BLADES, board.slots().expansionSlots())
                    : DEFAULT_MAX_BLADES);
            if (!server.ramIds().isEmpty()) {
                issues.add(ValidationIssue.of("beyondstorage.validation.blade_board_rejects_direct_ram", board.item().toString()));
            }
            if (server.cpuOrBladeIds().isEmpty()) {
                issues.add(ValidationIssue.of("beyondstorage.validation.blade_enclosure_empty"));
            } else if (server.cpuOrBladeIds().size() > maxBlades) {
                issues.add(ValidationIssue.of("beyondstorage.validation.too_many_blades", server.cpuOrBladeIds().size(), maxBlades));
            }

            for (ServerHardwareComponent.InstalledBlade entry : server.cpuOrBladeIds()) {
                HardwareDefinition bladeDef = lookup.findByItem(entry.itemId()).orElse(null);
                if (bladeDef == null) {
                    issues.add(ValidationIssue.of("beyondstorage.validation.unknown_component", entry.itemId().toString()));
                    continue;
                }
                if (bladeDef.parsedCategory().orElse(null) != HardwareCategory.BLADE) {
                    issues.add(ValidationIssue.of("beyondstorage.validation.invalid_blade_category", entry.itemId().toString()));
                    continue;
                }
                incrementCount(itemCounts, bladeDef.item());
                installedBladeCount++;
                usedPcieLanes += Math.max(0, bladeDef.compatibility().lanesRequired());
                checkChassisRequirements(bladeDef, chassisHeightU, chassisTag, issues, "blade");

                BladeHardwareComponent bladeHw = entry.bladeHardware().orElse(BladeHardwareComponent.EMPTY);
                int maxBladeCpus = bladeDef.slots().cpuSockets() > 0 ? bladeDef.slots().cpuSockets() : DEFAULT_BLADE_CPU_SOCKETS;
                int maxBladeRam = bladeDef.slots().ramSlots() > 0 ? bladeDef.slots().ramSlots() : DEFAULT_BLADE_RAM_SLOTS;
                Set<String> bladeSockets = bladeDef.compatibility().effectiveSocketIds();
                Set<String> bladeMemTypes = bladeDef.compatibility().effectiveMemoryTypes();
                if (bladeMemTypes.isEmpty()) {
                    bladeMemTypes = Set.of("ddr5");
                }

                if (bladeHw.cpuIds().isEmpty()) {
                    issues.add(ValidationIssue.of("beyondstorage.validation.missing_cpu", bladeDef.item().toString()));
                } else if (bladeHw.cpuIds().size() > maxBladeCpus) {
                    issues.add(ValidationIssue.of("beyondstorage.validation.too_many_cpus", bladeHw.cpuIds().size(), maxBladeCpus));
                }

                for (Identifier cpuId : bladeHw.cpuIds()) {
                    HardwareDefinition cpuDef = resolveCpu(cpuId, bladeSockets, lookup, itemCounts, issues);
                    if (cpuDef != null) {
                        resolvedCpus.add(cpuDef);
                    }
                }

                if (bladeHw.ramIds().size() > maxBladeRam) {
                    issues.add(ValidationIssue.of("beyondstorage.validation.too_many_ram_sticks", bladeHw.ramIds().size(), maxBladeRam));
                }
                for (Identifier ramId : bladeHw.ramIds()) {
                    totalRamMb += resolveRam(ramId, bladeMemTypes, lookup, itemCounts, issues);
                }

                bladeBaseFe += bladeDef.stats().fePerTick() > 0 ? bladeDef.stats().fePerTick() : DEFAULT_BLADE_BASE_FE;
                bladeBaseHeat += bladeDef.stats().idleHeatHu() > 0 ? bladeDef.stats().idleHeatHu() : DEFAULT_BLADE_BASE_HEAT;
            }
        } else {
            int maxCpus = board.slots().cpuSockets();
            if (server.cpuOrBladeIds().isEmpty()) {
                issues.add(ValidationIssue.of("beyondstorage.validation.missing_cpu", board.item().toString()));
            } else if (server.cpuOrBladeIds().size() > maxCpus) {
                issues.add(ValidationIssue.of("beyondstorage.validation.too_many_cpus", server.cpuOrBladeIds().size(), maxCpus));
            }
            for (ServerHardwareComponent.InstalledBlade entry : server.cpuOrBladeIds()) {
                if (entry.bladeHardware().isPresent()) {
                    issues.add(ValidationIssue.of("beyondstorage.validation.blade_not_allowed_on_board", entry.itemId().toString()));
                    continue;
                }
                HardwareDefinition cpuDef = resolveCpu(entry.itemId(), boardSockets, lookup, itemCounts, issues);
                if (cpuDef != null) {
                    resolvedCpus.add(cpuDef);
                }
            }

            if (resolvedCpus.size() >= 2) {
                Identifier firstCpuId = resolvedCpus.getFirst().item();
                for (int i = 1; i < resolvedCpus.size(); i++) {
                    Identifier otherCpuId = resolvedCpus.get(i).item();
                    if (!firstCpuId.equals(otherCpuId)) {
                        issues.add(ValidationIssue.of(
                                "beyondstorage.validation.mismatched_multi_socket_cpus",
                                firstCpuId.toString(),
                                otherCpuId.toString()
                        ));
                        break;
                    }
                }
            }

            int maxRam = board.slots().ramSlots();
            Set<String> boardMemTypes = board.compatibility().effectiveMemoryTypes();
            if (server.ramIds().size() > maxRam) {
                issues.add(ValidationIssue.of("beyondstorage.validation.too_many_ram_sticks", server.ramIds().size(), maxRam));
            }
            for (Identifier ramId : server.ramIds()) {
                totalRamMb += resolveRam(ramId, boardMemTypes, lookup, itemCounts, issues);
            }
        }

        // 3b. Detect installed riser cage(s) inside cardIds before matching GPUs & expansion cards
        RiserCageSpec activeRiser = null;
        int riserCount = 0;
        if (!isBladeBoard) {
            for (Identifier cardId : server.cardIds()) {
                HardwareDefinition card = lookup.findByItem(cardId).orElse(null);
                if (card == null || card.parsedCategory().orElse(null) != HardwareCategory.EXPANSION_CARD) {
                    continue;
                }
                RiserCageSpec riser = resolveRiserCage(card);
                if (riser != null) {
                    riserCount++;
                    if (activeRiser == null) {
                        activeRiser = riser;
                        if (riser.requiredChassisU() != chassisHeightU) {
                            issues.add(ValidationIssue.of(
                                    "beyondstorage.validation.riser_chassis_mismatch",
                                    card.item().toString(),
                                    riser.requiredChassisU(),
                                    chassisHeightU
                            ));
                        }
                    } else {
                        issues.add(ValidationIssue.of(
                                "beyondstorage.validation.max_per_server_exceeded",
                                card.item().toString(),
                                riserCount,
                                1
                        ));
                    }
                }
            }
        }

        // 4. GPUs
        List<HardwareDefinition> resolvedGpus = new ArrayList<>();
        List<PcieCardCandidate> riserCandidates = new ArrayList<>();
        int usedExpansionSlots = 0;
        Map<Identifier, Integer> gpuItemCounts = new HashMap<>();

        int maxGpus = resolveEffectiveMaxGpus(chassis, board);
        if (maxGpus > 0 && server.gpuIds().size() > maxGpus) {
            issues.add(ValidationIssue.of("beyondstorage.validation.too_many_gpus", server.gpuIds().size(), maxGpus));
        }

        for (Identifier gpuId : server.gpuIds()) {
            HardwareDefinition gpu = lookup.findByItem(gpuId).orElse(null);
            if (gpu == null) {
                issues.add(ValidationIssue.of("beyondstorage.validation.unknown_component", gpuId.toString()));
                continue;
            }
            if (gpu.parsedCategory().orElse(null) != HardwareCategory.GPU) {
                issues.add(ValidationIssue.of("beyondstorage.validation.invalid_gpu_category", gpuId.toString()));
                continue;
            }
            incrementCount(itemCounts, gpu.item());
            incrementCount(gpuItemCounts, gpu.item());
            checkChassisRequirements(gpu, chassisHeightU, chassisTag, issues, "gpu");

            String gpuSlot = gpu.compatibility().slotType().map(HardwareProfileValidator::norm).orElse("");
            PcieCardHeight gpuHeight = toCardHeight(gpuSlot);
            PcieSlotWidth gpuWidth = toSlotWidth(gpu.compatibility().slotWidth());
            boolean isSxmGpu = gpuHeight == PcieCardHeight.SXM_MEZZANINE;
            int gpuLanes = Math.max(0, gpu.compatibility().lanesRequired());

            if (activeRiser != null && !isSxmGpu) {
                riserCandidates.add(new PcieCardCandidate(gpu, gpuHeight, gpuWidth, gpuLanes));
            } else {
                if (!isSlotCompatible(boardSlotType, gpuSlot, true)) {
                    issues.add(ValidationIssue.of("beyondstorage.validation.incompatible_gpu_slot", gpu.item().toString(), gpuSlot, boardSlotType));
                }
                if (chassisHeightU == 1
                        && gpuHeight == PcieCardHeight.FULL_HEIGHT
                        && gpuWidth == PcieSlotWidth.DOUBLE_SLOT) {
                    issues.add(ValidationIssue.of(
                            "beyondstorage.validation.height_or_width_exceeded",
                            gpu.item().toString(),
                            PcieCardHeight.FULL_HEIGHT.id(),
                            PcieSlotWidth.DOUBLE_SLOT.id(),
                            "chassis_1u"
                    ));
                }
                usedExpansionSlots += Math.max(1, gpu.compatibility().slotWidth());
            }
            usedPcieLanes += gpuLanes;
            resolvedGpus.add(gpu);
        }

        // 5. Expansion Cards
        List<HardwareDefinition> resolvedCards = new ArrayList<>();
        List<HardwareDefinition> expanderCards = new ArrayList<>();
        boolean hasHbaController = false;
        int addDriveBays = 0;
        int addSataPorts = 0;
        int addSasPorts = 0;
        int addNvmeLanes = 0;
        int addInternalNvmeBays = 0;
        int bonusBandwidthPerTick = 0;
        double clockMultiplier = 1.0;
        double cpuFeMultiplier = 1.0;
        double cpuHeatMultiplier = 1.0;
        double cardGcuMultiplier = 1.0;
        int researchSpeedBonusBps = 0;
        double idlePowerMultiplier = 1.0;
        double idleHeatMultiplier = 1.0;

        for (Identifier cardId : server.cardIds()) {
            HardwareDefinition card = lookup.findByItem(cardId).orElse(null);
            if (card == null) {
                issues.add(ValidationIssue.of("beyondstorage.validation.unknown_component", cardId.toString()));
                continue;
            }
            if (card.parsedCategory().orElse(null) != HardwareCategory.EXPANSION_CARD) {
                issues.add(ValidationIssue.of("beyondstorage.validation.invalid_card_category", cardId.toString()));
                continue;
            }
            incrementCount(itemCounts, card.item());

            // Riser cages provide the chassis expansion slots rather than consuming one.
            if (!isBladeBoard && resolveRiserCage(card) != null) {
                resolvedCards.add(card);
                continue;
            }

            checkChassisRequirements(card, chassisHeightU, chassisTag, issues, "card");

            String cardSlot = card.compatibility().slotType().map(HardwareProfileValidator::norm).orElse("");
            PcieCardHeight cardHeight = toCardHeight(cardSlot);
            PcieSlotWidth cardWidth = toSlotWidth(card.compatibility().slotWidth());
            int cardLanes = Math.max(0, card.compatibility().lanesRequired());
            boolean isNicCard = card.stats().nicPorts() > 0;

            if (isBladeBoard && !isNicCard) {
                issues.add(ValidationIssue.of("beyondstorage.validation.incompatible_card_slot", card.item().toString(), cardSlot, boardSlotType));
                usedExpansionSlots += Math.max(1, card.compatibility().slotWidth());
            } else if (activeRiser != null) {
                int effectiveLanes = card.compatibility().requiresStorageController() ? 0 : cardLanes;
                riserCandidates.add(new PcieCardCandidate(card, cardHeight, cardWidth, effectiveLanes));
            } else {
                String effectiveCardBoardSlot = (isSxmBoard || (isBladeBoard && isNicCard))
                        ? (chassisHeightU >= 2 ? "pcie_fh" : "pcie_lp")
                        : boardSlotType;
                if (!isSlotCompatible(effectiveCardBoardSlot, cardSlot, false)) {
                    issues.add(ValidationIssue.of("beyondstorage.validation.incompatible_card_slot", card.item().toString(), cardSlot, effectiveCardBoardSlot));
                }
                usedExpansionSlots += Math.max(1, card.compatibility().slotWidth());
            }
            if (!(isBladeBoard && isNicCard)) {
                usedPcieLanes += cardLanes;
            }
            resolvedCards.add(card);

            HardwareDefinition.Modifiers mod = card.modifiers();
            if (card.compatibility().requiresStorageController()) {
                expanderCards.add(card);
            } else if (mod.addDriveBays() > 0 || mod.addSataPorts() > 0 || mod.addSasPorts() > 0) {
                hasHbaController = true;
            }
            addDriveBays += Math.max(0, mod.addDriveBays());
            addSataPorts += Math.max(0, mod.addSataPorts());
            addSasPorts += Math.max(0, mod.addSasPorts());
            addNvmeLanes += Math.max(0, mod.addNvmeLanes());
            addInternalNvmeBays += Math.max(0, mod.addInternalNvmeBays());
            bonusBandwidthPerTick += Math.max(0, mod.addBandwidthPerTick());
            clockMultiplier += (mod.clockMultiplier() - 1.0);
            cpuFeMultiplier += (mod.cpuFeMultiplier() - 1.0);
            cpuHeatMultiplier += (mod.cpuHeatMultiplier() - 1.0);
            cardGcuMultiplier *= mod.gcuMultiplier();
            researchSpeedBonusBps += (int) Math.round(mod.researchGcuBonusMultiplier() * 10_000.0);
            idlePowerMultiplier *= mod.idlePowerMultiplier();
            idleHeatMultiplier *= mod.idleHeatMultiplier();
        }

        // SAS Expander validation: requires onboard drive ports or a non-expander HBA, plus chassis drive bays.
        if (!expanderCards.isEmpty()) {
            boolean hasStorageController = board.slots().onboardDrivePorts() > 0
                    || board.slots().onboardSataSasPorts() > 0
                    || hasHbaController;
            boolean chassisHasBays = chassis.slots().maxDriveBays() > 0;
            if (!hasStorageController || !chassisHasBays) {
                for (HardwareDefinition expander : expanderCards) {
                    issues.add(ValidationIssue.of(
                            "beyondstorage.validation.expander_requires_controller",
                            expander.item().toString()
                    ));
                }
            }
        }

        int totalPcieLanes = Math.max(0, board.slots().pcieLanes());
        if (totalPcieLanes > 0 && usedPcieLanes > totalPcieLanes) {
            issues.add(ValidationIssue.of("beyondstorage.validation.lanes_exceeded", usedPcieLanes, totalPcieLanes));
        }

        int effectiveExpansionSlots;
        if (activeRiser != null) {
            effectiveExpansionSlots = activeRiser.slots().size();
            usedExpansionSlots = riserCandidates.size();
            matchCardsToRiser(activeRiser, riserCandidates, issues);
        } else if (isBladeBoard) {
            effectiveExpansionSlots = 2;
            if (usedExpansionSlots > effectiveExpansionSlots) {
                issues.add(ValidationIssue.of("beyondstorage.validation.expansion_slots_exceeded", usedExpansionSlots, effectiveExpansionSlots));
            }
        } else {
            effectiveExpansionSlots = Math.min(chassis.slots().maxExpansionSlots(), board.slots().expansionSlots());
            if (usedExpansionSlots > effectiveExpansionSlots) {
                issues.add(ValidationIssue.of("beyondstorage.validation.expansion_slots_exceeded", usedExpansionSlots, effectiveExpansionSlots));
            }
        }

        // 5b. Front Modules
        int maxFrontSlots = Math.max(0, chassis.slots().frontSlots());
        List<String> allowedFrontModules = chassis.compatibility().allowedFrontModules();
        List<HardwareDefinition> resolvedFrontModules = new ArrayList<>();
        int frontFeSum = 0;
        int frontIdleHeatSum = 0;
        int frontLoadDeltaSum = 0;
        int fanCoolingHu = 0;
        int frontLffBays = 0;
        int frontSffBays = 0;
        int frontNvmeBays = 0;

        if (server.frontModules().size() > maxFrontSlots) {
            issues.add(ValidationIssue.of(
                    "beyondstorage.validation.too_many_front_modules",
                    server.frontModules().size(),
                    maxFrontSlots
            ));
        }
        for (Identifier frontId : server.frontModules()) {
            if (isBlankFrontModule(frontId)) {
                continue;
            }
            HardwareDefinition frontDef = lookup.findByItem(frontId).orElse(null);
            if (frontDef == null) {
                issues.add(ValidationIssue.of("beyondstorage.validation.unknown_component", frontId.toString()));
                continue;
            }
            if (frontDef.parsedCategory().orElse(null) != HardwareCategory.FRONT_MODULE) {
                issues.add(ValidationIssue.of("beyondstorage.validation.invalid_front_module_category", frontId.toString()));
                continue;
            }
            if (!allowedFrontModules.isEmpty() && !isAllowedFrontModule(allowedFrontModules, frontId)) {
                issues.add(ValidationIssue.of(
                        "beyondstorage.validation.disallowed_front_module",
                        frontId.toString(),
                        chassis.item().toString()
                ));
                continue;
            }
            incrementCount(itemCounts, frontDef.item());
            resolvedFrontModules.add(frontDef);
            frontFeSum += Math.max(0, frontDef.stats().fePerTick());
            frontIdleHeatSum += Math.max(0, frontDef.stats().idleHeatHu());
            frontLoadDeltaSum += Math.max(0, frontDef.stats().loadHeatHu() - frontDef.stats().idleHeatHu());
            fanCoolingHu += Math.max(0, frontDef.stats().fanCoolingHu());
            frontLffBays += Math.max(0, frontDef.slots().frontLffBays());
            frontSffBays += Math.max(0, frontDef.slots().frontSffBays());
            frontNvmeBays += Math.max(0, frontDef.slots().frontNvmeBays());
        }

        // 6. Drives (exact order-independent bay & port accounting for typed drives + legacy fallback)
        int maxChassisDriveBays = Math.max(0, chassis.slots().maxDriveBays());
        int legacyEffectiveDriveBays = Math.min(maxChassisDriveBays, board.slots().onboardDrivePorts() + addDriveBays);

        int lffBays = frontLffBays + Math.max(0, chassis.slots().internalSataSasBays());
        int sffOnlyBays = frontSffBays;
        int u2NvmeBays = frontNvmeBays;
        int carrierNvmeBays = addInternalNvmeBays;

        int sataPorts = Math.max(0, board.slots().onboardDrivePorts()) + addSataPorts + addDriveBays;
        int sasPorts = Math.max(0, board.slots().onboardSataSasPorts()) + addSasPorts;
        int u2NvmeLanes = addNvmeLanes;

        List<HardwareDefinition> resolvedDrives = new ArrayList<>();
        long[] partitionIds = new long[server.drives().size()];
        int lffCount = 0;
        int sffCount = 0;
        int nvmeCount = 0;
        int sasDriveCount = 0;
        int sataDriveCount = 0;
        int typedDriveCount = 0;

        for (int i = 0; i < server.drives().size(); i++) {
            ServerHardwareComponent.DriveRef driveRef = server.drives().get(i);
            partitionIds[i] = driveRef.partitionId();
            HardwareDefinition driveDef = lookup.findByItem(driveRef.driveItemId()).orElse(null);
            if (driveDef == null) {
                issues.add(ValidationIssue.of("beyondstorage.validation.unknown_component", driveRef.driveItemId().toString()));
                continue;
            }
            if (driveDef.parsedCategory().orElse(null) != HardwareCategory.DRIVE) {
                issues.add(ValidationIssue.of("beyondstorage.validation.invalid_drive_category", driveRef.driveItemId().toString()));
                continue;
            }
            incrementCount(itemCounts, driveDef.item());
            resolvedDrives.add(driveDef);

            String ff = driveDef.compatibility().formFactor().map(HardwareProfileValidator::norm).orElse("");
            String iface = driveDef.compatibility().storageInterface().map(HardwareProfileValidator::norm).orElse("");
            if (!ff.isEmpty() || !iface.isEmpty()) {
                typedDriveCount++;
                if ("nvme".equals(ff) || "nvme".equals(iface)) {
                    nvmeCount++;
                } else {
                    if ("lff".equals(ff)) {
                        lffCount++;
                    } else if ("sff".equals(ff)) {
                        sffCount++;
                    } else if ("sas".equals(iface)) {
                        sffCount++;
                    } else {
                        lffCount++;
                    }
                    if ("sas".equals(iface)) {
                        sasDriveCount++;
                    } else {
                        sataDriveCount++;
                    }
                }
            }
        }

        int u2NvmeUsed = Math.max(0, nvmeCount - carrierNvmeBays);
        int m2CarrierUsed = Math.min(nvmeCount, carrierNvmeBays);
        int sataSasBaysTotal = lffBays + sffOnlyBays;
        int sataSasPortsTotal = sataPorts + sasPorts;
        int sataSasUsed = lffCount + sffCount;

        if (typedDriveCount > 0) {
            if (lffCount > lffBays) {
                issues.add(ValidationIssue.of("beyondstorage.validation.missing_lff_bay", lffCount, lffBays));
            }
            int remainingLffBays = Math.max(0, lffBays - lffCount);
            int sffAvailBays = sffOnlyBays + remainingLffBays;
            if (sffCount > sffAvailBays) {
                issues.add(ValidationIssue.of("beyondstorage.validation.missing_sff_bay", sffCount, sffAvailBays));
            }
            int totalNvmeBays = carrierNvmeBays + u2NvmeBays;
            if (nvmeCount > totalNvmeBays) {
                issues.add(ValidationIssue.of("beyondstorage.validation.missing_nvme_bay", nvmeCount, totalNvmeBays));
            }
            if (u2NvmeUsed > u2NvmeLanes) {
                issues.add(ValidationIssue.of("beyondstorage.validation.missing_nvme_lanes", u2NvmeUsed, u2NvmeLanes));
            }
            if (sasDriveCount > sasPorts) {
                issues.add(ValidationIssue.of("beyondstorage.validation.missing_sas_port", sasDriveCount, sasPorts));
            }
            int remainingSasPorts = Math.max(0, sasPorts - sasDriveCount);
            int availForSata = sataPorts + remainingSasPorts;
            if (sataDriveCount > availForSata) {
                issues.add(ValidationIssue.of("beyondstorage.validation.missing_sata_sas_port", sataDriveCount, availForSata));
            }
        } else if (server.drives().size() > legacyEffectiveDriveBays) {
            issues.add(ValidationIssue.of("beyondstorage.validation.drive_bays_exceeded", server.drives().size(), legacyEffectiveDriveBays));
        }

        // 7. max_per_server checks across all installed items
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
            return HardwareValidationResult.failed(issues);
        }

        // 8. Compute aggregated stats
        double effClockMult = Math.max(0.1, clockMultiplier);
        double effCpuFeMult = Math.max(0.0, cpuFeMultiplier);
        double effCpuHeatMult = Math.max(0.0, cpuHeatMultiplier);
        double effIdlePowerMult = Math.max(0.0, idlePowerMultiplier);
        double effIdleHeatMult = Math.max(0.0, idleHeatMultiplier);

        int highClockCores = 0;
        int bestHighClockStepTicks = 0;
        int manyCoreCores = 0;
        int bestManyCoreStepTicks = 0;
        double cpuFeSum = 0.0;
        double cpuIdleHeatSum = 0.0;
        double cpuLoadHeatSum = 0.0;
        double cpuTotalLoadTdpSum = 0.0;

        for (HardwareDefinition cpu : resolvedCpus) {
            int effClockMhz = Math.max(1, (int) Math.round((double) cpu.stats().clockMhz() * effClockMult));
            int stepTicks = CoreConstants.stepTicksForClockMhz(effClockMhz);
            if (cpu.stats().highClock()) {
                highClockCores += Math.max(0, cpu.stats().cores());
                bestHighClockStepTicks = (bestHighClockStepTicks == 0)
                        ? stepTicks
                        : Math.min(bestHighClockStepTicks, stepTicks);
            } else {
                manyCoreCores += Math.max(0, cpu.stats().cores());
                bestManyCoreStepTicks = (bestManyCoreStepTicks == 0)
                        ? stepTicks
                        : Math.min(bestManyCoreStepTicks, stepTicks);
            }
            cpuFeSum += (double) cpu.stats().fePerTick() * effCpuFeMult;
            cpuIdleHeatSum += (double) cpu.stats().idleHeatHu() * effCpuHeatMult;
            cpuLoadHeatSum += (double) Math.max(0, cpu.stats().loadHeatHu() - cpu.stats().idleHeatHu()) * effCpuHeatMult;
            cpuTotalLoadTdpSum += (double) Math.max(0, cpu.stats().loadHeatHu()) * effCpuHeatMult;
        }

        // 1U Dual-Socket thermal density surcharge matching ServerBuildValidator
        int rawThermalSurchargeHu = 0;
        if (chassisHeightU == 1 && !isBladeBoard && resolvedCpus.size() >= 2) {
            int totalCpuTdpHu = (int) Math.round(cpuTotalLoadTdpSum);
            rawThermalSurchargeHu = Math.clamp(
                    (totalCpuTdpHu - ServerBuildValidator.ONE_U_DUAL_CPU_TDP_THRESHOLD_HU)
                            / ServerBuildValidator.ONE_U_DUAL_CPU_SURCHARGE_DIVISOR,
                    0,
                    ServerBuildValidator.MAX_ONE_U_THERMAL_SURCHARGE_HU
            );
        }
        int scaledThermalSurchargeHu = Math.max(0, (int) Math.round(
                (double) rawThermalSurchargeHu * effectiveScaling.heatGenerationMultiplier()
        ));

        // SXM Synergy check
        HardwareDefinition.Synergy syn = board.synergy();
        boolean sxmSynergyActive = false;
        if (syn.minIdenticalGpus() > 0) {
            for (int count : gpuItemCounts.values()) {
                if (count >= syn.minIdenticalGpus()) {
                    sxmSynergyActive = true;
                    break;
                }
            }
        }

        int gpuBatchSum = 0;
        long gpuGcuSum = 0L;
        long gpuMaxNodesSum = 0L;
        int gpuFeSum = 0;
        int gpuIdleHeatSum = 0;
        int gpuLoadHeatSum = 0;
        for (HardwareDefinition gpu : resolvedGpus) {
            gpuBatchSum += Math.max(0, gpu.stats().gpuBatchFactor());
            gpuGcuSum += Math.max(0L, gpu.stats().gpuGcuPerSec());
            gpuMaxNodesSum += Math.max(0L, gpu.stats().gpuMaxNodes());
            gpuFeSum += Math.max(0, gpu.stats().fePerTick());
            gpuIdleHeatSum += Math.max(0, gpu.stats().idleHeatHu());
            gpuLoadHeatSum += Math.max(0, gpu.stats().loadHeatHu());
        }

        double totalGcuDouble = (double) gpuGcuSum * Math.max(0.0, cardGcuMultiplier);
        double totalBatchDouble = (double) gpuBatchSum;
        double totalGpuLoadHeatDouble = (double) gpuLoadHeatSum;
        if (sxmSynergyActive) {
            totalGcuDouble *= syn.gcuBonusMultiplier();
            totalBatchDouble *= syn.batchBonusMultiplier();
            totalGpuLoadHeatDouble *= syn.heatPenaltyMultiplier();
        }
        long finalGpuGcuPerSec = Math.max(0L, Math.round(totalGcuDouble));
        int finalGpuBatchFactor = Math.max(0, (int) Math.round(totalBatchDouble));
        int finalGpuLoadHeatHu = Math.max(0, (int) Math.round(totalGpuLoadHeatDouble * effectiveScaling.heatGenerationMultiplier()));

        int otherFeSum = chassis.stats().fePerTick() + board.stats().fePerTick() + bladeBaseFe + frontFeSum;
        int otherIdleHeatSum = chassis.stats().idleHeatHu() + board.stats().idleHeatHu() + bladeBaseHeat + frontIdleHeatSum;
        int otherLoadDeltaSum = Math.max(0, chassis.stats().loadHeatHu() - chassis.stats().idleHeatHu())
                + Math.max(0, board.stats().loadHeatHu() - board.stats().idleHeatHu())
                + frontLoadDeltaSum;
        int totalNicPorts = 0;
        int maxNicPortMbps = 0;
        long aggregateNicMbps = 0L;
        int boardNicPorts = Math.max(0, board.stats().nicPorts());
        int boardNicMbps = Math.max(0, board.stats().nicPortMbps());
        if (boardNicPorts > 0) {
            int effBoardMbps = boardNicMbps > 0 ? boardNicMbps : 1_000;
            totalNicPorts += boardNicPorts;
            maxNicPortMbps = Math.max(maxNicPortMbps, effBoardMbps);
            aggregateNicMbps += (long) boardNicPorts * (long) effBoardMbps;
        }
        for (HardwareDefinition card : resolvedCards) {
            otherFeSum += card.stats().fePerTick();
            otherIdleHeatSum += card.stats().idleHeatHu();
            otherLoadDeltaSum += Math.max(0, card.stats().loadHeatHu() - card.stats().idleHeatHu());
            int cardNicPorts = Math.max(0, card.stats().nicPorts());
            int cardNicMbps = Math.max(0, card.stats().nicPortMbps());
            if (cardNicPorts > 0) {
                int effCardMbps = cardNicMbps > 0 ? cardNicMbps : 1_000;
                totalNicPorts += cardNicPorts;
                maxNicPortMbps = Math.max(maxNicPortMbps, effCardMbps);
                aggregateNicMbps += (long) cardNicPorts * (long) effCardMbps;
            }
        }
        long rawDriveBwPerTick = 0L;
        for (HardwareDefinition drive : resolvedDrives) {
            otherFeSum += drive.stats().fePerTick();
            rawDriveBwPerTick += Math.max(0L, drive.stats().driveBandwidthPerTick());
        }

        int finalFePerTick = Math.max(0, (int) Math.round(
                ((double) otherFeSum + (double) gpuFeSum) * effIdlePowerMult * effectiveScaling.feConsumptionMultiplier()
                        + cpuFeSum * effectiveScaling.feConsumptionMultiplier()
        ));
        int finalIdleHeatHu = Math.max(0, (int) Math.round(
                ((double) otherIdleHeatSum + (double) gpuIdleHeatSum) * effIdleHeatMult * effectiveScaling.heatGenerationMultiplier()
                        + cpuIdleHeatSum * effectiveScaling.heatGenerationMultiplier()
        ));
        int chassisBaseHeatHu = Math.max(0, (int) Math.round(
                (double) chassis.stats().idleHeatHu() * effIdleHeatMult * effectiveScaling.heatGenerationMultiplier()
        ));
        int scaledGpuIdleHeat = (int) Math.round((double) gpuIdleHeatSum * effIdleHeatMult * effectiveScaling.heatGenerationMultiplier());
        int loadHeatAdd = Math.max(0, (int) Math.round(
                ((double) otherLoadDeltaSum + cpuLoadHeatSum) * effectiveScaling.heatGenerationMultiplier()
        )) + Math.max(0, finalGpuLoadHeatHu - scaledGpuIdleHeat) + scaledThermalSurchargeHu;
        int finalMaxHeatHu = Math.max(finalIdleHeatHu, finalIdleHeatHu + loadHeatAdd);

        int finalBonusBw = Math.max(0, (int) Math.round((double) bonusBandwidthPerTick * effectiveScaling.bandwidthMultiplier()));
        long totalDriveBwPerTick = Math.max(0L, Math.round((double) rawDriveBwPerTick * effectiveScaling.bandwidthMultiplier()));
        long subPerBw = CoreConstants.SUB_UNITS_PER_BW;
        long maxStorageBwUnitsPerTick = (totalDriveBwPerTick > 0L && totalDriveBwPerTick > Long.MAX_VALUE / subPerBw)
                ? Long.MAX_VALUE
                : totalDriveBwPerTick * subPerBw;
        int clampedResearchBps = Math.max(0, researchSpeedBonusBps);

        int displayEffectiveDriveBays = (lffBays + sffOnlyBays + u2NvmeBays + carrierNvmeBays > 0 || sasPorts > 0)
                ? (maxChassisDriveBays > 0
                        ? Math.min(maxChassisDriveBays, Math.min(sataSasBaysTotal, sataSasPortsTotal) + carrierNvmeBays + Math.min(u2NvmeBays, u2NvmeLanes))
                        : Math.min(sataSasBaysTotal, sataSasPortsTotal) + carrierNvmeBays + Math.min(u2NvmeBays, u2NvmeLanes))
                : legacyEffectiveDriveBays;

        byte frontVariant = resolveFrontVariant(isBladeBoard, installedBladeCount, isSxmBoard, chassisTag, resolvedGpus.size(), resolvedDrives.size());

        ComputeProfile computeProfile = new ComputeProfile(
                highClockCores,
                bestHighClockStepTicks,
                manyCoreCores,
                bestManyCoreStepTicks,
                totalRamMb,
                finalGpuBatchFactor,
                finalGpuGcuPerSec,
                gpuMaxNodesSum,
                clampedResearchBps
        );

        ResolvedServerProfile.ServerNicSummary nicSummary = ServerBenchEngine.computeServerNicSummary(server, lookup);

        ResolvedServerProfile profile = new ResolvedServerProfile(
                chassisHeightU,
                frontVariant,
                effectiveExpansionSlots,
                usedExpansionSlots,
                displayEffectiveDriveBays,
                server.drives().size(),
                maxChassisDriveBays,
                totalPcieLanes,
                usedPcieLanes,
                totalRamMb <= 0L,
                sxmSynergyActive,
                highClockCores,
                bestHighClockStepTicks,
                manyCoreCores,
                bestManyCoreStepTicks,
                totalRamMb,
                finalGpuBatchFactor,
                finalGpuGcuPerSec,
                gpuMaxNodesSum,
                finalGpuLoadHeatHu,
                clampedResearchBps,
                finalBonusBw,
                finalFePerTick,
                finalIdleHeatHu,
                finalMaxHeatHu,
                partitionIds,
                computeProfile,
                chassisBaseHeatHu,
                fanCoolingHu,
                server.storagePriority(),
                maxStorageBwUnitsPerTick,
                chassis.compatibility().pulloutCapable(),
                sataSasBaysTotal,
                sataSasPortsTotal,
                sataSasUsed,
                u2NvmeBays,
                u2NvmeLanes,
                u2NvmeUsed,
                carrierNvmeBays,
                m2CarrierUsed,
                totalNicPorts,
                maxNicPortMbps,
                aggregateNicMbps,
                scaledThermalSurchargeHu,
                nicSummary
        );
        return HardwareValidationResult.ok(profile);
    }

    private static HardwareDefinition requireCategory(
            Identifier id,
            HardwareCategory expected,
            HardwareLookup lookup,
            List<ValidationIssue> issues,
            String missingKey,
            String wrongCategoryKey
    ) {
        Optional<HardwareDefinition> opt = lookup.findByItem(id);
        if (opt.isEmpty()) {
            issues.add(ValidationIssue.of(missingKey, id.toString()));
            return null;
        }
        HardwareDefinition def = opt.get();
        if (def.parsedCategory().orElse(null) != expected) {
            issues.add(ValidationIssue.of(wrongCategoryKey, id.toString(), def.category()));
            return null;
        }
        return def;
    }

    private static void checkChassisRequirements(
            HardwareDefinition part,
            int chassisHeightU,
            String chassisTag,
            List<ValidationIssue> issues,
            String partRole
    ) {
        if (part.compatibility().minChassisU() > chassisHeightU) {
            issues.add(ValidationIssue.of(
                    "beyondstorage.validation.min_chassis_u_violated",
                    partRole,
                    part.item().toString(),
                    part.compatibility().minChassisU(),
                    chassisHeightU
            ));
        }
        part.compatibility().requiredChassisTag().ifPresent(reqTag -> {
            if (!reqTag.equals(chassisTag)) {
                issues.add(ValidationIssue.of(
                        "beyondstorage.validation.required_chassis_tag_mismatch",
                        part.item().toString(),
                        reqTag,
                        (chassisTag == null) ? "none" : chassisTag
                ));
            }
        });
    }

    private static HardwareDefinition resolveCpu(
            Identifier cpuId,
            Set<String> acceptedSockets,
            HardwareLookup lookup,
            Map<Identifier, Integer> itemCounts,
            List<ValidationIssue> issues
    ) {
        HardwareDefinition cpu = lookup.findByItem(cpuId).orElse(null);
        if (cpu == null) {
            issues.add(ValidationIssue.of("beyondstorage.validation.unknown_component", cpuId.toString()));
            return null;
        }
        if (cpu.parsedCategory().orElse(null) != HardwareCategory.CPU) {
            issues.add(ValidationIssue.of("beyondstorage.validation.invalid_cpu_category", cpuId.toString()));
            return null;
        }
        incrementCount(itemCounts, cpu.item());
        Set<String> cpuSockets = cpu.compatibility().effectiveSocketIds();
        boolean match = false;
        for (String socket : cpuSockets) {
            if (acceptedSockets.contains(socket)) {
                match = true;
                break;
            }
        }
        if (!match) {
            issues.add(ValidationIssue.of("beyondstorage.validation.incompatible_cpu_socket", cpuId.toString(), cpuSockets, acceptedSockets));
        }
        return cpu;
    }

    private static long resolveRam(
            Identifier ramId,
            Set<String> expectedMemTypes,
            HardwareLookup lookup,
            Map<Identifier, Integer> itemCounts,
            List<ValidationIssue> issues
    ) {
        HardwareDefinition ram = lookup.findByItem(ramId).orElse(null);
        if (ram == null) {
            issues.add(ValidationIssue.of("beyondstorage.validation.unknown_component", ramId.toString()));
            return 0L;
        }
        if (ram.parsedCategory().orElse(null) != HardwareCategory.RAM) {
            issues.add(ValidationIssue.of("beyondstorage.validation.invalid_ram_category", ramId.toString()));
            return 0L;
        }
        incrementCount(itemCounts, ram.item());
        String ramType = ram.compatibility().memoryType().map(HardwareProfileValidator::norm).orElse("");
        if (!expectedMemTypes.isEmpty() && !expectedMemTypes.contains(ramType)) {
            String expectedDisplay = (expectedMemTypes.size() == 1)
                    ? expectedMemTypes.iterator().next()
                    : String.join("/", expectedMemTypes);
            issues.add(ValidationIssue.of("beyondstorage.validation.incompatible_memory_type", ramId.toString(), ramType, expectedDisplay));
        }
        return Math.max(0L, ram.stats().ramMb());
    }

    public static boolean isBlankFrontModule(Identifier frontId) {
        if (frontId == null) {
            return true;
        }
        String ns = frontId.getNamespace();
        String path = frontId.getPath();
        return ("minecraft".equals(ns) && "air".equals(path))
                || ("beyondstorage".equals(ns) && "empty".equals(path));
    }

    public static boolean isAllowedFrontModule(List<String> allowedList, Identifier frontId) {
        if (allowedList == null || allowedList.isEmpty()) {
            return true;
        }
        String full = norm(frontId.toString());
        for (String entry : allowedList) {
            if (entry != null && norm(entry).equals(full)) {
                return true;
            }
        }
        return false;
    }

    private static int resolveEffectiveMaxGpus(HardwareDefinition chassis, HardwareDefinition board) {
        int cMax = chassis.compatibility().maxGpus();
        int bMax = board.compatibility().maxGpus();
        if (cMax > 0 && bMax > 0) {
            return Math.min(cMax, bMax);
        }
        return Math.max(cMax, bMax);
    }

    private static boolean isSlotCompatible(String hostSlot, String partSlot, boolean isGpu) {
        if (partSlot.isEmpty()) {
            return true;
        }
        if (hostSlot.isEmpty()) {
            return false;
        }
        return switch (hostSlot) {
            case "pcie_fh" -> partSlot.equals("pcie_fh") || partSlot.equals("pcie_lp");
            case "pcie_lp" -> partSlot.equals("pcie_lp");
            case "sxm2" -> isGpu && partSlot.equals("sxm2");
            case "sxm5" -> isGpu && partSlot.equals("sxm5");
            default -> hostSlot.equals(partSlot);
        };
    }

    private static byte resolveFrontVariant(
            boolean isBladeBoard,
            int installedBladeCount,
            boolean isSxmBoard,
            String chassisTag,
            int gpuCount,
            int driveCount
    ) {
        if (isBladeBoard || installedBladeCount > 0 || (chassisTag != null && chassisTag.contains("blade"))) {
            return ServerFrontVariant.BLADE;
        }
        if (isSxmBoard || (chassisTag != null && chassisTag.contains("sxm"))) {
            return ServerFrontVariant.SXM;
        }
        if (gpuCount > 0) {
            return ServerFrontVariant.GPU;
        }
        if (driveCount > 0) {
            return ServerFrontVariant.STORAGE;
        }
        return ServerFrontVariant.COMPUTE;
    }

    /**
     * Resolves the canonical {@link RiserCageSpec} for a hardware definition, checking
     * {@code compatibility.riser_profile} first and falling back to the item path.
     */
    public static @Nullable RiserCageSpec resolveRiserCage(@Nullable HardwareDefinition def) {
        if (def == null) {
            return null;
        }
        Optional<String> explicit = def.compatibility().riserProfile();
        if (explicit.isPresent() && !explicit.get().isBlank()) {
            RiserCageSpec found = RiserCageSpec.findCanonical(explicit.get().trim());
            if (found != null) {
                return found;
            }
        }
        return RiserCageSpec.findCanonical(def.item().getPath());
    }

    private record PcieCardCandidate(
            HardwareDefinition def,
            PcieCardHeight height,
            PcieSlotWidth width,
            int effectiveLanes
    ) {
    }

    private static final Comparator<PcieCardCandidate> CANDIDATE_PLACEMENT_ORDER = Comparator
            .comparingInt(HardwareProfileValidator::placementPriority)
            .thenComparing(Comparator.comparingInt(PcieCardCandidate::effectiveLanes).reversed())
            .thenComparing(c -> c.def().item().toString());

    private static PcieCardHeight toCardHeight(String normalizedSlotType) {
        if (normalizedSlotType == null || normalizedSlotType.isEmpty()) {
            return PcieCardHeight.LOW_PROFILE;
        }
        return switch (normalizedSlotType) {
            case "pcie_fh", "fh", "full_height" -> PcieCardHeight.FULL_HEIGHT;
            case "sxm2", "sxm5", "sxm", "sxm_mezzanine" -> PcieCardHeight.SXM_MEZZANINE;
            default -> PcieCardHeight.LOW_PROFILE;
        };
    }

    private static PcieSlotWidth toSlotWidth(int slotWidth) {
        return slotWidth >= 2 ? PcieSlotWidth.DOUBLE_SLOT : PcieSlotWidth.SINGLE_SLOT;
    }

    private static void matchCardsToRiser(
            RiserCageSpec riser,
            List<PcieCardCandidate> candidates,
            List<ValidationIssue> issues
    ) {
        if (candidates.isEmpty()) {
            return;
        }
        List<PcieCardCandidate> sorted = new ArrayList<>(candidates);
        sorted.sort(CANDIDATE_PLACEMENT_ORDER);

        List<PcieSlotSpec> slots = riser.slots();
        boolean[] occupied = new boolean[slots.size()];
        for (PcieCardCandidate candidate : sorted) {
            boolean anyPhysicallyFits = false;
            for (PcieSlotSpec slot : slots) {
                if (slot.physicallyFits(candidate.height(), candidate.width())) {
                    anyPhysicallyFits = true;
                    break;
                }
            }
            if (!anyPhysicallyFits) {
                issues.add(ValidationIssue.of(
                        "beyondstorage.validation.height_or_width_exceeded",
                        candidate.def().item().toString(),
                        candidate.height().id(),
                        candidate.width().id(),
                        riser.id()
                ));
                continue;
            }
            int bestIdx = findTightestFreeSlot(slots, occupied, candidate);
            if (bestIdx >= 0) {
                occupied[bestIdx] = true;
            } else {
                issues.add(ValidationIssue.of(
                        "beyondstorage.validation.riser_slot_capacity_exceeded",
                        candidate.def().item().toString(),
                        candidate.height().id(),
                        candidate.width().id(),
                        candidate.effectiveLanes()
                ));
            }
        }
    }

    private static int placementPriority(PcieCardCandidate card) {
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
            boolean[] occupied,
            PcieCardCandidate candidate
    ) {
        int bestIdx = -1;
        int bestHeightRank = Integer.MAX_VALUE;
        int bestWidthRank = Integer.MAX_VALUE;
        int bestMaxLanes = Integer.MAX_VALUE;
        for (int i = 0; i < slots.size(); i++) {
            if (occupied[i]) {
                continue;
            }
            PcieSlotSpec slot = slots.get(i);
            if (!slot.canFit(candidate.height(), candidate.width(), candidate.effectiveLanes())) {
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

    private static void incrementCount(Map<Identifier, Integer> counts, Identifier id) {
        counts.merge(id, 1, Integer::sum);
    }

    private static String norm(String raw) {
        return raw.trim().toLowerCase(Locale.ROOT);
    }
}
