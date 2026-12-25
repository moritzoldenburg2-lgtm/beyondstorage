package de.mts.beyondstorage.neoforge.hardware;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.compute.ComputeProfile;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.neoforge.component.BladeHardwareComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareCategory;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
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
                String bladeMemType = bladeDef.compatibility().memoryType().map(HardwareProfileValidator::norm).orElse("ddr5");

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
                    totalRamMb += resolveRam(ramId, bladeMemType, lookup, itemCounts, issues);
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

            int maxRam = board.slots().ramSlots();
            String boardMemType = board.compatibility().memoryType().map(HardwareProfileValidator::norm).orElse("");
            if (server.ramIds().size() > maxRam) {
                issues.add(ValidationIssue.of("beyondstorage.validation.too_many_ram_sticks", server.ramIds().size(), maxRam));
            }
            for (Identifier ramId : server.ramIds()) {
                totalRamMb += resolveRam(ramId, boardMemType, lookup, itemCounts, issues);
            }
        }

        // 4. GPUs
        List<HardwareDefinition> resolvedGpus = new ArrayList<>();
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
            if (!isSlotCompatible(boardSlotType, gpuSlot, true)) {
                issues.add(ValidationIssue.of("beyondstorage.validation.incompatible_gpu_slot", gpu.item().toString(), gpuSlot, boardSlotType));
            }
            usedExpansionSlots += Math.max(1, gpu.compatibility().slotWidth());
            usedPcieLanes += Math.max(0, gpu.compatibility().lanesRequired());
            resolvedGpus.add(gpu);
        }

        // 5. Expansion Cards
        List<HardwareDefinition> resolvedCards = new ArrayList<>();
        List<HardwareDefinition> expanderCards = new ArrayList<>();
        boolean hasHbaController = false;
        int addDriveBays = 0;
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
            checkChassisRequirements(card, chassisHeightU, chassisTag, issues, "card");

            String cardSlot = card.compatibility().slotType().map(HardwareProfileValidator::norm).orElse("");
            String effectiveCardBoardSlot = isSxmBoard
                    ? (chassisHeightU >= 2 ? "pcie_fh" : "pcie_lp")
                    : boardSlotType;
            if (!isSlotCompatible(effectiveCardBoardSlot, cardSlot, false)) {
                issues.add(ValidationIssue.of("beyondstorage.validation.incompatible_card_slot", card.item().toString(), cardSlot, effectiveCardBoardSlot));
            }
            usedExpansionSlots += Math.max(1, card.compatibility().slotWidth());
            usedPcieLanes += Math.max(0, card.compatibility().lanesRequired());
            resolvedCards.add(card);

            HardwareDefinition.Modifiers mod = card.modifiers();
            if (card.compatibility().requiresStorageController()) {
                expanderCards.add(card);
            } else if (mod.addDriveBays() > 0) {
                hasHbaController = true;
            }
            addDriveBays += Math.max(0, mod.addDriveBays());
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
            boolean hasStorageController = board.slots().onboardDrivePorts() > 0 || hasHbaController;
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

        int effectiveExpansionSlots = Math.min(chassis.slots().maxExpansionSlots(), board.slots().expansionSlots());
        if (usedExpansionSlots > effectiveExpansionSlots) {
            issues.add(ValidationIssue.of("beyondstorage.validation.expansion_slots_exceeded", usedExpansionSlots, effectiveExpansionSlots));
        }

        // 6. Drives
        int maxChassisDriveBays = Math.max(0, chassis.slots().maxDriveBays());
        int effectiveDriveBays = Math.min(maxChassisDriveBays, board.slots().onboardDrivePorts() + addDriveBays);
        List<HardwareDefinition> resolvedDrives = new ArrayList<>();
        long[] partitionIds = new long[server.drives().size()];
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
        }
        if (server.drives().size() > effectiveDriveBays) {
            issues.add(ValidationIssue.of("beyondstorage.validation.drive_bays_exceeded", server.drives().size(), effectiveDriveBays));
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
        }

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

        int otherFeSum = chassis.stats().fePerTick() + board.stats().fePerTick() + bladeBaseFe;
        int otherIdleHeatSum = chassis.stats().idleHeatHu() + board.stats().idleHeatHu() + bladeBaseHeat;
        int otherLoadDeltaSum = Math.max(0, chassis.stats().loadHeatHu() - chassis.stats().idleHeatHu())
                + Math.max(0, board.stats().loadHeatHu() - board.stats().idleHeatHu());
        for (HardwareDefinition card : resolvedCards) {
            otherFeSum += card.stats().fePerTick();
            otherIdleHeatSum += card.stats().idleHeatHu();
            otherLoadDeltaSum += Math.max(0, card.stats().loadHeatHu() - card.stats().idleHeatHu());
        }
        for (HardwareDefinition drive : resolvedDrives) {
            otherFeSum += drive.stats().fePerTick();
        }

        int finalFePerTick = Math.max(0, (int) Math.round(
                ((double) otherFeSum + (double) gpuFeSum) * effIdlePowerMult * effectiveScaling.feConsumptionMultiplier()
                        + cpuFeSum * effectiveScaling.feConsumptionMultiplier()
        ));
        int finalIdleHeatHu = Math.max(0, (int) Math.round(
                ((double) otherIdleHeatSum + (double) gpuIdleHeatSum) * effIdleHeatMult * effectiveScaling.heatGenerationMultiplier()
                        + cpuIdleHeatSum * effectiveScaling.heatGenerationMultiplier()
        ));
        int scaledGpuIdleHeat = (int) Math.round((double) gpuIdleHeatSum * effIdleHeatMult * effectiveScaling.heatGenerationMultiplier());
        int loadHeatAdd = Math.max(0, (int) Math.round(
                ((double) otherLoadDeltaSum + cpuLoadHeatSum) * effectiveScaling.heatGenerationMultiplier()
        )) + Math.max(0, finalGpuLoadHeatHu - scaledGpuIdleHeat);
        int finalMaxHeatHu = Math.max(finalIdleHeatHu, finalIdleHeatHu + loadHeatAdd);

        int finalBonusBw = Math.max(0, (int) Math.round((double) bonusBandwidthPerTick * effectiveScaling.bandwidthMultiplier()));
        int clampedResearchBps = Math.max(0, researchSpeedBonusBps);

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

        ResolvedServerProfile profile = new ResolvedServerProfile(
                chassisHeightU,
                frontVariant,
                effectiveExpansionSlots,
                usedExpansionSlots,
                effectiveDriveBays,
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
                computeProfile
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
            String expectedMemType,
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
        if (!expectedMemType.isEmpty() && !expectedMemType.equals(ramType)) {
            issues.add(ValidationIssue.of("beyondstorage.validation.incompatible_memory_type", ramId.toString(), ramType, expectedMemType));
        }
        return Math.max(0L, ram.stats().ramMb());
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

    private static void incrementCount(Map<Identifier, Integer> counts, Identifier id) {
        counts.merge(id, 1, Integer::sum);
    }

    private static String norm(String raw) {
        return raw.trim().toLowerCase(Locale.ROOT);
    }
}
