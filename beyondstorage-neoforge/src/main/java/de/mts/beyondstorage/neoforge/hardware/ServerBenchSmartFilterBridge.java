package de.mts.beyondstorage.neoforge.hardware;

import de.mts.beyondstorage.core.hardware.PcieCardHeight;
import de.mts.beyondstorage.core.hardware.PcieSlotSpec;
import de.mts.beyondstorage.core.hardware.PcieSlotWidth;
import de.mts.beyondstorage.core.hardware.RiserCageSpec;
import de.mts.beyondstorage.core.hardware.ServerBenchComponentFilter.BenchFilterContext;
import de.mts.beyondstorage.core.hardware.ServerBenchComponentFilter.ComponentCandidate;
import de.mts.beyondstorage.core.hardware.ServerBenchComponentFilter.DrawerCategory;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareCategory;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchLayout;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchMode;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchSnapshot;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BladeSlotInput;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Pure FML-free bridge translating {@link HardwareDefinition}, {@link BenchSnapshot}, and
 * {@link BenchLayout} into {@code ServerBenchComponentFilter} candidates and progressive contexts.
 */
public final class ServerBenchSmartFilterBridge {
    private ServerBenchSmartFilterBridge() {
    }

    /**
     * Strict predicate matching only components that belong in the Server Bench hardware drawer
     * (chassis, boards, blades, CPUs, RAM, GPUs, expansion/riser cards, drives, front modules, and
     * bezels). Excludes all non-hardware items as well as rack-level switches/routers/cooling/UPS.
     */
    public static Predicate<Identifier> hardwareItemPredicate(HardwareLookup lookup) {
        return itemId -> {
            if (itemId == null) {
                return false;
            }
            if (BezelCatalog.isBezelItemId(itemId)) {
                return true;
            }
            HardwareDefinition def = lookup.findByItem(itemId).orElse(null);
            if (def == null) {
                return false;
            }
            HardwareCategory cat = def.parsedCategory().orElse(null);
            return cat != null && isBenchComponentCategory(cat);
        };
    }

    public static boolean isBenchComponentCategory(HardwareCategory category) {
        return switch (category) {
            case CHASSIS, BOARD, BLADE, CPU, RAM, GPU, EXPANSION_CARD, DRIVE, FRONT_MODULE -> true;
            default -> false;
        };
    }

    public static ComponentCandidate toCandidate(
            Identifier itemId,
            String displayName,
            HardwareLookup lookup
    ) {
        String idStr = itemId.toString();
        String name = (displayName == null || displayName.isBlank()) ? idStr : displayName;
        if (BezelCatalog.isBezelItemId(itemId)) {
            return new ComponentCandidate(
                    idStr, name, true, DrawerCategory.FRONT,
                    0, 1, 4, "", false, false, false, 0,
                    Set.of(), Set.of(), null, null, 0, false, "", "", true
            );
        }
        HardwareDefinition def = lookup.findByItem(itemId).orElse(null);
        if (def == null) {
            return ComponentCandidate.nonHardware(idStr);
        }
        HardwareCategory cat = def.parsedCategory().orElse(null);
        if (cat == null || !isBenchComponentCategory(cat)) {
            return ComponentCandidate.nonHardware(idStr);
        }

        HardwareDefinition.Compatibility compat = def.compatibility();
        int minU = Math.max(1, compat.minChassisU());
        int maxU = 4;
        String reqTag = compat.requiredChassisTag().orElse("");
        String slotType = compat.slotType().map(s -> s.toLowerCase(Locale.ROOT)).orElse("");

        return switch (cat) {
            case CHASSIS -> new ComponentCandidate(
                    idStr, name, true, DrawerCategory.BASE,
                    Math.max(1, def.stats().heightU()), 1, 4, "", false, false, false, 0,
                    Set.of(), Set.of(), null, null, 0, false, "", "", false
            );
            case BLADE -> new ComponentCandidate(
                    idStr, name, true, DrawerCategory.BASE,
                    1, minU, maxU, reqTag, false, true, false, 0,
                    compat.effectiveSocketIds(), compat.effectiveMemoryTypes(),
                    null, null, compat.lanesRequired(), false, "", "", false
            );
            case BOARD -> {
                boolean isSxm = slotType.equals("sxm2") || slotType.equals("sxm5");
                yield new ComponentCandidate(
                        idStr, name, true, DrawerCategory.BOARD,
                        0, minU, maxU, reqTag, isSxm, false, false, 0,
                        compat.effectiveSocketIds(), compat.effectiveMemoryTypes(),
                        null, null, 0, false, "", "", false
                );
            }
            case CPU -> new ComponentCandidate(
                    idStr, name, true, DrawerCategory.CPU,
                    0, minU, maxU, reqTag, false, false, false, 0,
                    compat.effectiveSocketIds(), Set.of(),
                    null, null, 0, false, "", "", false
            );
            case RAM -> new ComponentCandidate(
                    idStr, name, true, DrawerCategory.RAM,
                    0, minU, maxU, reqTag, false, false, false, 0,
                    Set.of(), compat.effectiveMemoryTypes(),
                    null, null, 0, false, "", "", false
            );
            case GPU -> new ComponentCandidate(
                    idStr, name, true, DrawerCategory.PCIE,
                    0, minU, maxU, reqTag,
                    slotType.equals("sxm2") || slotType.equals("sxm5"),
                    false, false, 0,
                    Set.of(), Set.of(),
                    toCardHeight(slotType),
                    toSlotWidth(compat.slotWidth()),
                    compat.lanesRequired(),
                    false, "", "", false
            );
            case EXPANSION_CARD -> {
                RiserCageSpec riser = HardwareProfileValidator.resolveRiserCage(def);
                if (riser != null) {
                    int reqU = Math.max(1, riser.requiredChassisU());
                    yield new ComponentCandidate(
                            idStr, name, true, DrawerCategory.PCIE,
                            0, reqU, reqU, reqTag, false, false, true, reqU,
                            Set.of(), Set.of(), PcieCardHeight.LOW_PROFILE, PcieSlotWidth.SINGLE_SLOT,
                            0, false, "", "", false
                    );
                }
                yield new ComponentCandidate(
                        idStr, name, true, DrawerCategory.PCIE,
                        0, minU, maxU, reqTag, false, false, false, 0,
                        Set.of(), Set.of(),
                        toCardHeight(slotType),
                        toSlotWidth(compat.slotWidth()),
                        compat.lanesRequired(),
                        compat.requiresStorageController(),
                        "", "", false
                );
            }
            case DRIVE -> new ComponentCandidate(
                    idStr, name, true, DrawerCategory.DRIVE,
                    0, minU, maxU, reqTag, false, false, false, 0,
                    Set.of(), Set.of(), null, null, 0, false,
                    compat.formFactor().orElse(""),
                    compat.storageInterface().orElse(""),
                    false
            );
            case FRONT_MODULE -> new ComponentCandidate(
                    idStr, name, true, DrawerCategory.FRONT,
                    0, minU, maxU, reqTag, false, false, false, 0,
                    Set.of(), Set.of(), null, null, 0, false, "", "", false
            );
            default -> ComponentCandidate.nonHardware(idStr);
        };
    }

    public static BenchFilterContext buildContext(
            BenchSnapshot snapshot,
            BenchLayout layout,
            HardwareLookup lookup,
            boolean smartFilterEnabled,
            DrawerCategory activeTab,
            String searchQuery
    ) {
        if (snapshot == null || snapshot.baseId() == null) {
            return BenchFilterContext.stage0Empty(smartFilterEnabled, activeTab, searchQuery);
        }
        HardwareDefinition baseDef = lookup.findByItem(snapshot.baseId()).orElse(null);
        if (baseDef == null) {
            return BenchFilterContext.stage0Empty(smartFilterEnabled, activeTab, searchQuery);
        }
        HardwareCategory baseCat = baseDef.parsedCategory().orElse(null);
        if (baseCat == HardwareCategory.BLADE || layout.mode() == BenchMode.BLADE_MODE) {
            String lockedCpu = firstInstalledCpuId(snapshot.cpuOrBladeSlots());
            return new BenchFilterContext(
                    smartFilterEnabled, activeTab, searchQuery,
                    de.mts.beyondstorage.core.hardware.ServerBenchComponentFilter.FilterStage.STAGE_1_BLADE_STANDALONE,
                    1, "", false, Set.of(), false,
                    baseDef.compatibility().effectiveSocketIds(),
                    lockedCpu,
                    baseDef.compatibility().effectiveMemoryTypes(),
                    List.of(), false,
                    0, false, 0,
                    false, false, false, false, false, false
            );
        }

        int chassisHeightU = Math.max(1, baseDef.stats().heightU());
        String chassisTag = baseDef.compatibility().chassisTag().orElse("");
        boolean supportsSxm = chassisTag.toLowerCase(Locale.ROOT).contains("sxm");
        Set<String> allowedFront = new LinkedHashSet<>(baseDef.compatibility().allowedFrontModules());
        HardwareDefinition.Slots cSlots = baseDef.slots();
        int chassisMaxDriveBays = Math.max(cSlots.maxDriveBays(),
                cSlots.frontLffBays() + cSlots.frontSffBays() + cSlots.frontNvmeBays() + cSlots.internalSataSasBays());
        boolean hasLff = cSlots.frontLffBays() > 0 || cSlots.internalSataSasBays() > 0;
        boolean hasSff = cSlots.frontSffBays() > 0 || cSlots.internalSataSasBays() > 0;
        boolean hasNvme = cSlots.frontNvmeBays() > 0;
        if (!hasLff && !hasSff && !hasNvme && chassisMaxDriveBays > 0) {
            hasLff = true;
            hasSff = true;
            hasNvme = true;
        }

        HardwareDefinition boardDef = (snapshot.boardId() != null)
                ? lookup.findByItem(snapshot.boardId()).orElse(null)
                : null;
        if (boardDef == null) {
            List<PcieSlotSpec> defaultSlots = defaultSlotsForChassis(chassisHeightU);
            return BenchFilterContext.stage1Chassis(
                    smartFilterEnabled, activeTab, searchQuery,
                    chassisHeightU, chassisTag, supportsSxm, allowedFront,
                    defaultSlots, chassisMaxDriveBays, hasLff, hasSff, hasNvme
            );
        }

        HardwareDefinition.Slots bSlots = boardDef.slots();
        HardwareDefinition.Compatibility bCompat = boardDef.compatibility();
        String bSlotType = bCompat.slotType().map(s -> s.toLowerCase(Locale.ROOT)).orElse("");
        boolean bladeBackplane = bSlotType.equals("blade_bay")
                || bCompat.effectiveSocketIds().contains("blade_bay");
        if (bSlotType.equals("sxm2") || bSlotType.equals("sxm5")) {
            supportsSxm = true;
        }

        RiserCageSpec installedRiser = null;
        int usedLanes = 0;
        boolean hasStorageController = bSlots.onboardDrivePorts() > 0 || bSlots.onboardSataSasPorts() > 0;
        List<HardwareDefinition> installedCards = new ArrayList<>();
        for (Identifier expId : snapshot.expansionSlots()) {
            if (expId == null) {
                continue;
            }
            HardwareDefinition expDef = lookup.findByItem(expId).orElse(null);
            if (expDef == null) {
                continue;
            }
            RiserCageSpec riser = HardwareProfileValidator.resolveRiserCage(expDef);
            if (riser != null) {
                installedRiser = riser;
                continue;
            }
            installedCards.add(expDef);
            usedLanes += Math.max(0, expDef.compatibility().lanesRequired());
            if (expDef.modifiers().addDriveBays() > 0 && !expDef.compatibility().requiresStorageController()) {
                hasStorageController = true;
            }
        }

        int totalPcieLanes = Math.max(0, bSlots.pcieLanes());
        int remainingLanes = Math.max(0, totalPcieLanes - usedLanes);

        List<PcieSlotSpec> baseSlots;
        if (bladeBackplane) {
            baseSlots = List.of(
                    new PcieSlotSpec(0, PcieCardHeight.FULL_HEIGHT, PcieSlotWidth.SINGLE_SLOT, 16),
                    new PcieSlotSpec(1, PcieCardHeight.LOW_PROFILE, PcieSlotWidth.SINGLE_SLOT, 16)
            );
        } else if (installedRiser != null) {
            baseSlots = installedRiser.slots();
        } else if (supportsSxm) {
            baseSlots = List.of(
                    new PcieSlotSpec(0, PcieCardHeight.FULL_HEIGHT, PcieSlotWidth.DOUBLE_SLOT, 16),
                    new PcieSlotSpec(1, PcieCardHeight.FULL_HEIGHT, PcieSlotWidth.SINGLE_SLOT, 16),
                    new PcieSlotSpec(2, PcieCardHeight.LOW_PROFILE, PcieSlotWidth.SINGLE_SLOT, 16),
                    new PcieSlotSpec(3, PcieCardHeight.LOW_PROFILE, PcieSlotWidth.SINGLE_SLOT, 8)
            );
        } else {
            baseSlots = defaultSlotsForChassis(chassisHeightU);
        }
        List<PcieSlotSpec> freeSlots = computeFreeSlots(baseSlots, installedCards);
        int effectiveRemainingLanes = bladeBackplane ? Math.max(remainingLanes, 16) : remainingLanes;

        String lockedCpu = bSlots.cpuSockets() > 1 ? firstInstalledCpuId(snapshot.cpuOrBladeSlots()) : "";
        boolean allowLegacyUntyped = chassisMaxDriveBays > 0 && (hasStorageController || bSlots.onboardDrivePorts() > 0);
        boolean allowLffSata = hasLff && (hasStorageController || cSlots.frontLffBays() > 0);
        boolean allowSffSata = hasSff && (hasStorageController || cSlots.frontSffBays() > 0);
        boolean allowLffSas = hasLff && hasStorageController;
        boolean allowSffSas = hasSff && hasStorageController;
        boolean allowNvme = hasNvme || cSlots.frontNvmeBays() > 0 || bSlots.onboardDrivePorts() > 0;

        return BenchFilterContext.stage2ChassisAndBoard(
                smartFilterEnabled, activeTab, searchQuery,
                chassisHeightU, chassisTag, supportsSxm, allowedFront,
                bladeBackplane,
                bCompat.effectiveSocketIds(),
                lockedCpu,
                bCompat.effectiveMemoryTypes(),
                freeSlots,
                installedRiser != null,
                effectiveRemainingLanes,
                hasStorageController,
                chassisMaxDriveBays,
                allowLffSata, allowSffSata, allowLffSas, allowSffSas, allowNvme, allowLegacyUntyped
        );
    }

    private static List<PcieSlotSpec> defaultSlotsForChassis(int chassisHeightU) {
        if (chassisHeightU <= 1) {
            return List.of(
                    new PcieSlotSpec(0, PcieCardHeight.LOW_PROFILE, PcieSlotWidth.SINGLE_SLOT, 16),
                    new PcieSlotSpec(1, PcieCardHeight.LOW_PROFILE, PcieSlotWidth.SINGLE_SLOT, 8),
                    new PcieSlotSpec(2, PcieCardHeight.LOW_PROFILE, PcieSlotWidth.SINGLE_SLOT, 8)
            );
        }
        return List.of(
                new PcieSlotSpec(0, PcieCardHeight.FULL_HEIGHT, PcieSlotWidth.DOUBLE_SLOT, 16),
                new PcieSlotSpec(1, PcieCardHeight.FULL_HEIGHT, PcieSlotWidth.DOUBLE_SLOT, 16),
                new PcieSlotSpec(2, PcieCardHeight.FULL_HEIGHT, PcieSlotWidth.SINGLE_SLOT, 16),
                new PcieSlotSpec(3, PcieCardHeight.LOW_PROFILE, PcieSlotWidth.SINGLE_SLOT, 8)
        );
    }

    private static List<PcieSlotSpec> computeFreeSlots(
            List<PcieSlotSpec> slots,
            List<HardwareDefinition> installedCards
    ) {
        boolean[] used = new boolean[slots.size()];
        for (HardwareDefinition card : installedCards) {
            String slotType = card.compatibility().slotType().map(s -> s.toLowerCase(Locale.ROOT)).orElse("");
            PcieCardHeight h = toCardHeight(slotType);
            PcieSlotWidth w = toSlotWidth(card.compatibility().slotWidth());
            for (int i = 0; i < slots.size(); i++) {
                if (!used[i] && slots.get(i).physicallyFits(h, w)) {
                    used[i] = true;
                    break;
                }
            }
        }
        List<PcieSlotSpec> free = new ArrayList<>();
        for (int i = 0; i < slots.size(); i++) {
            if (!used[i]) {
                free.add(slots.get(i));
            }
        }
        return free;
    }

    private static String firstInstalledCpuId(@Nullable BladeSlotInput[] slots) {
        if (slots == null) {
            return "";
        }
        for (BladeSlotInput s : slots) {
            if (s != null && s.itemId() != null) {
                return s.itemId().toString();
            }
        }
        return "";
    }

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
}
