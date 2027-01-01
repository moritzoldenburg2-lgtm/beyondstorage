package de.mts.beyondstorage.neoforge.runtime;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.rack.RackModuleKind;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import de.mts.beyondstorage.neoforge.block.RackFaceRaycast;
import de.mts.beyondstorage.neoforge.blockentity.RackRenderState;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareCategory;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.datagen.texture.Switch3dTextureDrawer;
import de.mts.beyondstorage.neoforge.fabric.SwitchLinkCatalog;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.hardware.HardwareProfileValidator;
import de.mts.beyondstorage.neoforge.hardware.HardwareValidationResult;
import de.mts.beyondstorage.neoforge.hardware.ResolvedServerProfile;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.hardware.ServerProfileBuilder;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Pure, headless-testable domain service driving direct 16U rack module insertion, multi-U
 * extraction, Creative duplicate-{@code partitionId} cloning safety, and deterministic
 * {@link RackRenderState} generation.
 */
public final class RackDirectInteractionService {
    private static final int[] TIER_ACCENT_ARGB = {
            0xFF94A3B8, // T1
            0xFF22C55E, // T2
            0xFF3B82F6, // T3
            0xFFA855F7, // T4
            0xFFF59E0B, // T5
            0xFF06B6D4  // T6
    };

    public record ModuleData(
            Identifier itemId,
            @Nullable ServerHardwareComponent serverHardware,
            long energyStoredFe
    ) {
    }

    public record InsertOutcome(
            boolean success,
            int placedBaseU,
            int heightU,
            @Nullable ModuleData storedModuleData,
            RackRenderState.@Nullable SlotVisual visual,
            @Nullable String errorKey,
            int errorHeightArg
    ) {
        public static InsertOutcome fail(String errorKey, int heightArg) {
            return new InsertOutcome(false, -1, heightArg, null, null, errorKey, heightArg);
        }
    }

    public record ExtractOutcome(
            boolean success,
            int removedBaseU,
            int heightU,
            @Nullable ModuleData extractedModuleData,
            RackRenderState.@Nullable SlotVisual removedVisual
    ) {
        public static final ExtractOutcome EMPTY = new ExtractOutcome(false, -1, 0, null, null);
    }

    private RackDirectInteractionService() {
    }

    /**
     * Resolves a module item's rack height in U ({@code 1..16}), or {@code -1} if invalid.
     */
    public static int resolveModuleHeightU(
            ModuleData moduleData,
            HardwareLookup lookup,
            ScalingSnapshot scaling,
            String @Nullable [] errorKeyOut
    ) {
        Optional<HardwareDefinition> defOpt = lookup.findByItem(moduleData.itemId());
        if (defOpt.isPresent()) {
            return Math.max(1, Math.min(CoreConstants.RACK_UNITS, defOpt.get().stats().heightU()));
        }
        ServerHardwareComponent hw = moduleData.serverHardware();
        if (hw == null) {
            if (errorKeyOut != null) {
                errorKeyOut[0] = "beyondstorage.validation.missing_chassis";
            }
            return -1;
        }
        HardwareValidationResult preview = HardwareProfileValidator.validate(hw, lookup, scaling);
        if (!preview.valid()) {
            if (errorKeyOut != null) {
                errorKeyOut[0] = preview.issues().getFirst().translationKey();
            }
            return -1;
        }
        return preview.profile().orElseThrow().heightU();
    }

    /**
     * Inserts a module into {@code rack} inside {@code net}, handling nearest-fit placement,
     * Creative duplicate-{@code partitionId} cloning, partition mounting, and UPS charge transfer.
     */
    public static InsertOutcome insertModule(
            NetworkTopologyService topo,
            ManagedNetwork net,
            RackState rack,
            ModuleData moduleData,
            int targetU,
            boolean useNearestFit,
            HardwareLookup lookup,
            ScalingSnapshot scaling,
            @Nullable ModuleData[] localSlots,
            int[] localHeights,
            long[] localModuleIds
    ) {
        String[] err = new String[1];
        int heightU = resolveModuleHeightU(moduleData, lookup, scaling, err);
        if (heightU < 0) {
            return InsertOutcome.fail(err[0] != null ? err[0] : "beyondstorage.validation.missing_chassis", 0);
        }

        int baseU;
        if (useNearestFit) {
            baseU = RackFaceRaycast.resolvePlacementBaseU(rack.getOccupiedMask(), targetU, heightU);
        } else {
            baseU = rack.canPlace(targetU, heightU) ? targetU : -1;
        }
        if (baseU < 0) {
            return InsertOutcome.fail("beyondstorage.ui.rack.msg_no_space", heightU);
        }

        long moduleId = topo.allocateModuleId();
        ModuleData[] storedOut = new ModuleData[1];
        RackModuleSpec spec = buildSpecAndEnsurePartitions(
                moduleData, moduleId, lookup, scaling, topo, new HashSet<>(), storedOut, err
        );
        if (spec == null) {
            return InsertOutcome.fail(err[0] != null ? err[0] : "beyondstorage.validation.missing_chassis", heightU);
        }
        if (!rack.place(baseU, spec)) {
            return InsertOutcome.fail("beyondstorage.ui.rack.msg_no_space", heightU);
        }

        topo.mountRackPartitions(rack, net.getState().getStoragePool());
        if (spec.getKind() == RackModuleKind.POWER && !spec.isCreativePower() && moduleData.energyStoredFe() > 0L) {
            long prev = net.getState().getPowerGrid().getStoredFe();
            net.getState().forceRefreshTopology();
            net.getState().getPowerGrid().setStoredFe(prev + Math.min(moduleData.energyStoredFe(), spec.getEnergyCapacityFe()));
        }
        topo.recomputeLinkPortsAndNotify(net);

        ModuleData finalData = storedOut[0] != null ? storedOut[0] : moduleData;
        if (spec.isCreativePower() && finalData.energyStoredFe() != 0L) {
            finalData = new ModuleData(finalData.itemId(), finalData.serverHardware(), 0L);
        }
        localSlots[baseU] = finalData;
        localHeights[baseU] = spec.getHeightU();
        localModuleIds[baseU] = moduleId;

        RackRenderState.SlotVisual visual = buildSlotVisual(baseU, spec, finalData, net);
        return new InsertOutcome(true, baseU, spec.getHeightU(), finalData, visual, null, 0);
    }

    /**
     * Builds a {@link RackModuleSpec} and ensures persistent {@link StoragePartition}s exist for
     * every server drive. Duplicate {@code partitionId}s already assigned to any rack (e.g., from
     * Creative-mode hotbar copying) are cleanly cloned to a new empty {@code partitionId}.
     */
    public static @Nullable RackModuleSpec buildSpecAndEnsurePartitions(
            ModuleData moduleData,
            long moduleId,
            HardwareLookup lookup,
            ScalingSnapshot scaling,
            NetworkTopologyService topo,
            Set<Long> claimedInCurrentRack,
            ModuleData[] storedOut,
            String @Nullable [] errorKeyOut
    ) {
        ServerHardwareComponent hw = moduleData.serverHardware();
        if (hw != null) {
            boolean updatedDrives = false;
            List<ServerHardwareComponent.DriveRef> nextDrives = new ArrayList<>(hw.drives().size());
            for (ServerHardwareComponent.DriveRef ref : hw.drives()) {
                long pid = ref.partitionId();
                boolean needsNew = (pid <= 0L)
                        || topo.isPartitionAssignedToAnyRack(pid)
                        || claimedInCurrentRack.contains(pid);
                if (needsNew) {
                    pid = topo.allocatePartitionId();
                    updatedDrives = true;
                }
                claimedInCurrentRack.add(pid);
                if (topo.getPartition(pid) == null) {
                    HardwareDefinition driveDef = lookup.findByItem(ref.driveItemId()).orElse(null);
                    byte kind = ResourceKind.ITEM;
                    long cap = 4_000L;
                    int idleHu = 1;
                    int maxHu = 2;
                    if (driveDef != null && driveDef.parsedCategory().orElse(null) == HardwareCategory.DRIVE) {
                        kind = "fluid".equals(driveDef.stats().driveKind().orElse("item"))
                                ? ResourceKind.FLUID
                                : ResourceKind.ITEM;
                        cap = Math.max(1L, Math.round((double) driveDef.stats().driveCapacity() * scaling.driveCapacityMultiplier()));
                        idleHu = Math.max(0, (int) Math.round((double) driveDef.stats().idleHeatHu() * scaling.heatGenerationMultiplier()));
                        maxHu = Math.max(idleHu, (int) Math.round((double) driveDef.stats().loadHeatHu() * scaling.heatGenerationMultiplier()));
                    }
                    topo.registerPartition(new StoragePartition(pid, kind, cap, idleHu, maxHu));
                }
                nextDrives.add(new ServerHardwareComponent.DriveRef(ref.driveItemId(), pid));
            }
            if (updatedDrives) {
                hw = hw.withDrives(nextDrives);
            }
            HardwareValidationResult res = HardwareProfileValidator.validate(hw, lookup, scaling);
            if (!res.valid()) {
                if (errorKeyOut != null) {
                    errorKeyOut[0] = res.issues().getFirst().translationKey();
                }
                return null;
            }
            storedOut[0] = new ModuleData(moduleData.itemId(), hw, moduleData.energyStoredFe());
            ResolvedServerProfile profile = res.profile().orElseThrow();
            return profile.toRackModuleSpec(moduleId);
        }

        Optional<RackModuleSpec> simple = ServerProfileBuilder.buildSimpleRackModuleSpec(moduleId, moduleData.itemId(), lookup, scaling);
        if (simple.isEmpty()) {
            if (errorKeyOut != null) {
                errorKeyOut[0] = "beyondstorage.validation.missing_chassis";
            }
            return null;
        }
        storedOut[0] = moduleData;
        return simple.get();
    }

    /**
     * Extracts whichever module occupies {@code targetU} (works for any U row of a multi-U module),
     * writing proportional UPS charge back onto {@code power_module_*} and unmounting server
     * partitions without deleting their offloaded data from {@code topo}.
     */
    public static ExtractOutcome extractModuleAt(
            NetworkTopologyService topo,
            ManagedNetwork net,
            RackState rack,
            int targetU,
            @Nullable ModuleData[] localSlots,
            int[] localHeights,
            long[] localModuleIds
    ) {
        if (targetU < 0 || targetU >= CoreConstants.RACK_UNITS) {
            return ExtractOutcome.EMPTY;
        }
        RackModuleSpec spec = rack.getModuleAt(targetU);
        if (spec == null) {
            return ExtractOutcome.EMPTY;
        }
        int baseU = rack.getBaseUAt(targetU);
        ModuleData existingData = localSlots[baseU];
        if (existingData == null) {
            return ExtractOutcome.EMPTY;
        }

        long shareFe = existingData.energyStoredFe();
        if (spec.getKind() == RackModuleKind.POWER && spec.getEnergyCapacityFe() > 0L) {
            net.getState().forceRefreshTopology();
            long totalCap = net.getState().getTotalUpsCapacityFe();
            long totalStored = net.getState().getPowerGrid().getStoredFe();
            shareFe = 0L;
            if (totalCap > 0L && totalStored > 0L) {
                shareFe = (long) Math.min(totalStored,
                        Math.min(spec.getEnergyCapacityFe(),
                                Math.floor((double) totalStored * ((double) spec.getEnergyCapacityFe() / (double) totalCap))));
                net.getState().getPowerGrid().setStoredFe(totalStored - shareFe);
            }
        }

        RackRenderState.SlotVisual removedVisual = buildSlotVisual(baseU, spec, existingData, net);
        RackModuleSpec removed = rack.removeAt(targetU);
        if (removed == null) {
            return ExtractOutcome.EMPTY;
        }

        // Unmount partitions without deleting their offloaded data from globalPartitions.
        for (long partId : removed.getPartitionIds()) {
            net.getState().getStoragePool().unmount(partId);
        }
        topo.recomputeLinkPortsAndNotify(net);

        ModuleData extracted = new ModuleData(existingData.itemId(), existingData.serverHardware(), shareFe);
        localSlots[baseU] = null;
        localHeights[baseU] = 0;
        localModuleIds[baseU] = 0L;

        return new ExtractOutcome(true, baseU, removed.getHeightU(), extracted, removedVisual);
    }

    public enum KvmInteractionAction {
        NONE,
        DEPLOY_AND_OPEN_TERMINAL,
        OPEN_TERMINAL,
        FOLD_KVM,
        EXTRACT_MODULE
    }

    /**
     * Resolves an empty-hand front-face interaction on a rack slot ({@code !onRail}).
     */
    public static KvmInteractionAction resolveFrontEmptyHandInteraction(
            @Nullable RackState rack,
            int kvmDeployedMask,
            int targetU,
            boolean secondaryUseActive
    ) {
        if (rack == null || targetU < 0 || targetU >= CoreConstants.RACK_UNITS) {
            return KvmInteractionAction.NONE;
        }
        RackModuleSpec spec = rack.getModuleAt(targetU);
        if (spec == null) {
            return KvmInteractionAction.NONE;
        }
        int baseU = rack.getBaseUAt(targetU);
        return resolveFrontEmptyHandInteraction(spec.getKind(), baseU, kvmDeployedMask, secondaryUseActive);
    }

    public static KvmInteractionAction resolveFrontEmptyHandInteraction(
            byte moduleKind,
            int baseU,
            int kvmDeployedMask,
            boolean secondaryUseActive
    ) {
        if (baseU < 0 || baseU >= CoreConstants.RACK_UNITS) {
            return KvmInteractionAction.NONE;
        }
        if (moduleKind == RackModuleKind.TERMINAL) {
            boolean deployed = (kvmDeployedMask & (1 << baseU)) != 0;
            if (secondaryUseActive) {
                return deployed ? KvmInteractionAction.FOLD_KVM : KvmInteractionAction.EXTRACT_MODULE;
            }
            return deployed ? KvmInteractionAction.OPEN_TERMINAL : KvmInteractionAction.DEPLOY_AND_OPEN_TERMINAL;
        }
        return secondaryUseActive ? KvmInteractionAction.EXTRACT_MODULE : KvmInteractionAction.NONE;
    }

    /**
     * Builds the compact {@link RackRenderState} snapshot for a rack's chunk mesh.
     */
    public static RackRenderState buildRackRenderState(
            @Nullable ManagedNetwork net,
            @Nullable RackState rack,
            @Nullable Identifier[] itemIdsByBaseU,
            int[] heightsByBaseU
    ) {
        return buildRackRenderState(net, rack, itemIdsByBaseU, heightsByBaseU, 0);
    }

    public static RackRenderState buildRackRenderState(
            @Nullable ManagedNetwork net,
            @Nullable RackState rack,
            @Nullable Identifier[] itemIdsByBaseU,
            int[] heightsByBaseU,
            int kvmDeployedMask
    ) {
        return buildRackRenderStateInternal(net, rack, itemIdsByBaseU, null, kvmDeployedMask);
    }

    /**
     * Builds the compact {@link RackRenderState} snapshot directly from {@link ModuleData} slots,
     * preserving every installed server's cosmetic {@code bezelKind}.
     */
    public static RackRenderState buildRackRenderState(
            @Nullable ManagedNetwork net,
            @Nullable RackState rack,
            @Nullable ModuleData[] modulesByBaseU,
            int[] heightsByBaseU,
            int kvmDeployedMask
    ) {
        return buildRackRenderStateInternal(net, rack, null, modulesByBaseU, kvmDeployedMask);
    }

    private static RackRenderState buildRackRenderStateInternal(
            @Nullable ManagedNetwork net,
            @Nullable RackState rack,
            @Nullable Identifier @Nullable [] itemIdsByBaseU,
            @Nullable ModuleData @Nullable [] modulesByBaseU,
            int kvmDeployedMask
    ) {
        if (net == null || rack == null) {
            return RackRenderState.EMPTY;
        }
        NetworkState state = net.getState();
        state.forceRefreshTopology();
        StoragePool pool = state.getStoragePool();
        boolean powered = state.isRackPowered(rack);
        int currentHeat = rack.getCurrentHeatHu(pool, rack.getExtraComputeHeatHu());
        int coolingCap = rack.getTotalCoolingCapacityHu(powered || rack.isTowerExternallyPowered());
        boolean throttled = powered && currentHeat > coolingCap && currentHeat > 0;

        int sanitizedKvmMask = 0;
        List<RackRenderState.SlotVisual> visuals = new ArrayList<>(rack.getModuleCount());
        for (int baseU = 0; baseU < CoreConstants.RACK_UNITS; baseU++) {
            RackModuleSpec spec = rack.getModuleAtBaseU(baseU);
            if (spec == null) {
                continue;
            }
            if (spec.getKind() == RackModuleKind.TERMINAL && (kvmDeployedMask & (1 << baseU)) != 0) {
                sanitizedKvmMask |= (1 << baseU);
            }
            Identifier itemId = null;
            byte bezelKind = de.mts.beyondstorage.neoforge.hardware.BezelCatalog.NONE;
            if (modulesByBaseU != null && baseU < modulesByBaseU.length && modulesByBaseU[baseU] != null) {
                ModuleData md = modulesByBaseU[baseU];
                itemId = md.itemId();
                if (md.serverHardware() != null) {
                    bezelKind = de.mts.beyondstorage.neoforge.hardware.BezelCatalog.kindOf(md.serverHardware().bezelId());
                }
            } else if (itemIdsByBaseU != null && baseU < itemIdsByBaseU.length) {
                itemId = itemIdsByBaseU[baseU];
            }
            visuals.add(buildSlotVisual(baseU, spec, itemId, bezelKind, net, powered, throttled, currentHeat, coolingCap));
        }
        return new RackRenderState(visuals, powered, throttled, -1, sanitizedKvmMask);
    }

    public static RackRenderState.SlotVisual buildSlotVisual(
            int baseU,
            RackModuleSpec spec,
            @Nullable Identifier itemId,
            ManagedNetwork net
    ) {
        return buildSlotVisual(baseU, spec, itemId, de.mts.beyondstorage.neoforge.hardware.BezelCatalog.NONE, net);
    }

    public static RackRenderState.SlotVisual buildSlotVisual(
            int baseU,
            RackModuleSpec spec,
            ModuleData moduleData,
            ManagedNetwork net
    ) {
        byte bezelKind = (moduleData != null && moduleData.serverHardware() != null)
                ? de.mts.beyondstorage.neoforge.hardware.BezelCatalog.kindOf(moduleData.serverHardware().bezelId())
                : de.mts.beyondstorage.neoforge.hardware.BezelCatalog.NONE;
        return buildSlotVisual(baseU, spec, moduleData != null ? moduleData.itemId() : null, bezelKind, net);
    }

    private static RackRenderState.SlotVisual buildSlotVisual(
            int baseU,
            RackModuleSpec spec,
            @Nullable Identifier itemId,
            byte bezelKind,
            ManagedNetwork net
    ) {
        NetworkState state = net.getState();
        StoragePool pool = state.getStoragePool();
        boolean powered = state.getPowerGrid().isPowered();
        int currentHeat = 0;
        int coolingCap = 0;
        for (int i = 0; i < state.getRackCount(); i++) {
            RackState r = state.getRackAt(i);
            if (r.getModuleAtBaseU(baseU) == spec) {
                powered = state.isRackPowered(r);
                currentHeat = r.getCurrentHeatHu(pool, r.getExtraComputeHeatHu());
                coolingCap = r.getTotalCoolingCapacityHu(powered || r.isTowerExternallyPowered());
                break;
            }
        }
        boolean throttled = powered && currentHeat > coolingCap && currentHeat > 0;
        return buildSlotVisual(baseU, spec, itemId, bezelKind, net, powered, throttled, currentHeat, coolingCap);
    }

    private static RackRenderState.SlotVisual buildSlotVisual(
            int baseU,
            RackModuleSpec spec,
            @Nullable Identifier itemId,
            byte bezelKind,
            ManagedNetwork net,
            boolean powered,
            boolean throttled,
            int rackCurrentHeat,
            int rackCoolingCap
    ) {
        NetworkState state = net.getState();
        StoragePool pool = state.getStoragePool();
        byte kind = spec.getKind();
        byte switchVariant = RackRenderState.SWITCH_NONE;
        byte switchTier = 0;
        byte brandStyle = Switch3dTextureDrawer.STYLE_LEGACY;
        int tierAccent = TIER_ACCENT_ARGB[0];

        if ((kind == RackModuleKind.SWITCH || kind == RackModuleKind.ROUTER) && itemId != null) {
            String path = itemId.getPath();
            brandStyle = Switch3dTextureDrawer.resolveBrandStyle(path);
            SwitchLinkCatalog.SwitchLinkSpec linkSpec = SwitchLinkCatalog.lookup(path);
            if (linkSpec != null) {
                if (linkSpec.isL3Router()) {
                    switchVariant = RackRenderState.SWITCH_NONE;
                } else {
                    switchVariant = linkSpec.classB() ? RackRenderState.SWITCH_B : RackRenderState.SWITCH_A;
                }
                switchTier = (byte) Math.clamp(linkSpec.tier(), 0, 6);
                tierAccent = resolveTierAccentArgb(path);
            } else if (kind == RackModuleKind.SWITCH) {
                switchVariant = (path.startsWith("switch_b") || path.startsWith("switch_spine_"))
                        ? RackRenderState.SWITCH_B
                        : RackRenderState.SWITCH_A;
                switchTier = resolveSwitchTier(path);
                tierAccent = resolveTierAccentArgb(path);
            }
        }

        float fillRatio = 0.0f;
        boolean creativePower = (kind == RackModuleKind.POWER && spec.isCreativePower());
        if (creativePower) {
            fillRatio = 1.0f;
        } else if (kind == RackModuleKind.POWER && spec.getEnergyCapacityFe() > 0L) {
            long totalCap = state.getTotalUpsCapacityFe();
            long totalStored = state.getPowerGrid().getStoredFe();
            if (totalCap > 0L && totalStored > 0L) {
                fillRatio = (float) totalStored / (float) totalCap;
            }
        } else if (kind == RackModuleKind.SERVER) {
            if (spec.getFrontVariant() == de.mts.beyondstorage.core.rack.ServerFrontVariant.COMPUTE) {
                if (powered) {
                    int denom = Math.max(1, rackCoolingCap);
                    fillRatio = Math.clamp((float) rackCurrentHeat / (float) denom, 0.15f, 1.0f);
                }
            } else {
                long used = 0L;
                long cap = 0L;
                for (long pid : spec.getPartitionIds()) {
                    StoragePartition part = pool.getPartition(pid);
                    if (part != null) {
                        used += part.getUsedAmount();
                        cap += part.getCapacity();
                    }
                }
                if (cap > 0L) {
                    fillRatio = (float) used / (float) cap;
                }
            }
        }

        int usedPorts = state.getTotalPortsUsed();
        int providedPorts = state.getTotalPortsProvided();
        boolean hasPortDeficit = usedPorts > providedPorts;
        boolean upsDischarging = state.getPowerGrid().isDischargingUps();
        byte led = creativePower
                ? RackRenderState.LED_VIOLET
                : resolveLedState(
                        kind, powered, throttled, hasPortDeficit, upsDischarging,
                        usedPorts, providedPorts, spec.getCoolingCapacityHu(), fillRatio
                );

        return new RackRenderState.SlotVisual(
                baseU,
                spec.getHeightU(),
                kind,
                spec.getFrontVariant(),
                switchVariant,
                tierAccent,
                led,
                RackRenderState.quantizeFillRatio(fillRatio),
                (kind == RackModuleKind.SERVER) ? bezelKind : de.mts.beyondstorage.neoforge.hardware.BezelCatalog.NONE,
                switchTier,
                List.of(),
                false,
                false,
                creativePower,
                brandStyle
        );
    }

    private static byte resolveSwitchTier(String itemPath) {
        SwitchLinkCatalog.SwitchLinkSpec spec = SwitchLinkCatalog.lookup(itemPath);
        if (spec != null && spec.tier() >= 1 && spec.tier() <= 6) {
            return (byte) spec.tier();
        }
        for (int t = 1; t <= 6; t++) {
            if (itemPath.endsWith("_t" + t)) {
                return (byte) t;
            }
        }
        return 0;
    }

    public static int resolveTierAccentArgb(String itemPath) {
        SwitchLinkCatalog.SwitchLinkSpec spec = SwitchLinkCatalog.lookup(itemPath);
        if (spec != null && spec.tier() >= 1 && spec.tier() <= 6) {
            return TIER_ACCENT_ARGB[spec.tier() - 1];
        }
        for (int t = 1; t <= 6; t++) {
            if (itemPath.endsWith("_t" + t)) {
                return TIER_ACCENT_ARGB[t - 1];
            }
        }
        return TIER_ACCENT_ARGB[0];
    }

    private static byte resolveLedState(
            byte kind,
            boolean powered,
            boolean throttled,
            boolean hasPortDeficit,
            boolean upsDischarging,
            int usedPorts,
            int providedPorts,
            int coolingCap,
            float fillRatio
    ) {
        if (!powered) {
            return RackRenderState.LED_OFF;
        }
        if (kind == RackModuleKind.POWER) {
            if (upsDischarging) {
                return RackRenderState.LED_AMBER;
            }
            if (fillRatio <= 0.0f) {
                return RackRenderState.LED_OFF;
            }
            return RackRenderState.LED_EMERALD;
        }
        if (kind == RackModuleKind.SWITCH) {
            if (hasPortDeficit || (providedPorts == 0 && usedPorts > 0)) {
                return RackRenderState.LED_CRIMSON;
            }
            if (upsDischarging) {
                return RackRenderState.LED_AMBER;
            }
            if (providedPorts > 0) {
                long loadPct = ((long) usedPorts * 100L) / (long) providedPorts;
                if (loadPct >= 80L) {
                    return RackRenderState.LED_AMBER;
                }
                if (loadPct >= 50L) {
                    return RackRenderState.LED_CYAN;
                }
            }
            return RackRenderState.LED_EMERALD;
        }
        if (kind == RackModuleKind.ROUTER) {
            return hasPortDeficit ? RackRenderState.LED_CRIMSON : RackRenderState.LED_CYAN;
        }
        if (kind == RackModuleKind.COOLING) {
            return (coolingCap > 0) ? RackRenderState.LED_CYAN : RackRenderState.LED_OFF;
        }
        if (throttled && kind == RackModuleKind.SERVER) {
            return RackRenderState.LED_CRIMSON;
        }
        if (upsDischarging && kind == RackModuleKind.SERVER) {
            return RackRenderState.LED_AMBER;
        }
        return (kind == RackModuleKind.SERVER) ? RackRenderState.LED_EMERALD : RackRenderState.LED_CYAN;
    }
}
