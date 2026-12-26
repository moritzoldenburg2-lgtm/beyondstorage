package de.mts.beyondstorage.neoforge.data.hardware;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Datapack definition loaded from {@code data/<namespace>/beyondstorage/hardware/*.json}.
 * Every sub-section defaults cleanly so category-specific JSON files only specify relevant fields.
 */
public record HardwareDefinition(
        Identifier item,
        String category,
        Compatibility compatibility,
        Slots slots,
        Synergy synergy,
        Modifiers modifiers,
        Stats stats
) {
    public static final ResourceKey<Registry<HardwareDefinition>> HARDWARE_REGISTRY_KEY =
            ResourceKey.createRegistryKey(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "hardware"));

    public static final Codec<HardwareDefinition> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Identifier.CODEC.fieldOf("item").forGetter(HardwareDefinition::item),
            Codec.STRING.fieldOf("category").forGetter(HardwareDefinition::category),
            Compatibility.CODEC.optionalFieldOf("compatibility", Compatibility.EMPTY).forGetter(HardwareDefinition::compatibility),
            Slots.CODEC.optionalFieldOf("slots", Slots.EMPTY).forGetter(HardwareDefinition::slots),
            Synergy.CODEC.optionalFieldOf("synergy", Synergy.DEFAULT).forGetter(HardwareDefinition::synergy),
            Modifiers.CODEC.optionalFieldOf("modifiers", Modifiers.DEFAULT).forGetter(HardwareDefinition::modifiers),
            Stats.CODEC.optionalFieldOf("stats", Stats.EMPTY).forGetter(HardwareDefinition::stats)
    ).apply(instance, HardwareDefinition::new));

    public HardwareDefinition {
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(category, "category");
        compatibility = (compatibility == null) ? Compatibility.EMPTY : compatibility;
        slots = (slots == null) ? Slots.EMPTY : slots;
        synergy = (synergy == null) ? Synergy.DEFAULT : synergy;
        modifiers = (modifiers == null) ? Modifiers.DEFAULT : modifiers;
        stats = (stats == null) ? Stats.EMPTY : stats;
    }

    public Optional<HardwareCategory> parsedCategory() {
        return HardwareCategory.fromId(this.category);
    }

    /**
     * 18 flat fields inside {@code "compatibility"}, split into two internal {@link MapCodec}s
     * to stay within DataFixerUpper's 16-field {@link RecordCodecBuilder#group} limit.
     */
    public record Compatibility(
            int minChassisU,
            Optional<String> requiredChassisTag,
            Optional<String> chassisTag,
            Optional<String> socketId,
            List<String> socketIds,
            Optional<String> memoryType,
            Optional<String> slotType,
            int slotWidth,
            int maxPerServer,
            int maxGpus,
            int lanesRequired,
            boolean requiresStorageController,
            List<String> memoryTypes,
            List<String> allowedFrontModules,
            Optional<String> formFactor,
            Optional<String> storageInterface,
            boolean pulloutCapable,
            Optional<String> riserProfile
    ) {
        public static final Compatibility EMPTY = new Compatibility(
                1, Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                Optional.empty(), Optional.empty(), 1, 0, 0, 0, false,
                List.of(), List.of(), Optional.empty(), Optional.empty(), false,
                Optional.empty()
        );

        private record PartA(
                int minChassisU,
                Optional<String> requiredChassisTag,
                Optional<String> chassisTag,
                Optional<String> socketId,
                List<String> socketIds,
                Optional<String> memoryType,
                Optional<String> slotType,
                int slotWidth,
                int maxPerServer,
                int maxGpus,
                int lanesRequired,
                boolean requiresStorageController
        ) {
            static final MapCodec<PartA> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                    Codec.INT.optionalFieldOf("min_chassis_u", 1).forGetter(PartA::minChassisU),
                    Codec.STRING.optionalFieldOf("required_chassis_tag").forGetter(PartA::requiredChassisTag),
                    Codec.STRING.optionalFieldOf("chassis_tag").forGetter(PartA::chassisTag),
                    Codec.STRING.optionalFieldOf("socket_id").forGetter(PartA::socketId),
                    Codec.STRING.listOf().optionalFieldOf("socket_ids", List.of()).forGetter(PartA::socketIds),
                    Codec.STRING.optionalFieldOf("memory_type").forGetter(PartA::memoryType),
                    Codec.STRING.optionalFieldOf("slot_type").forGetter(PartA::slotType),
                    Codec.INT.optionalFieldOf("slot_width", 1).forGetter(PartA::slotWidth),
                    Codec.INT.optionalFieldOf("max_per_server", 0).forGetter(PartA::maxPerServer),
                    Codec.INT.optionalFieldOf("max_gpus", 0).forGetter(PartA::maxGpus),
                    Codec.INT.optionalFieldOf("lanes_required", 0).forGetter(PartA::lanesRequired),
                    Codec.BOOL.optionalFieldOf("requires_storage_controller", false).forGetter(PartA::requiresStorageController)
            ).apply(instance, PartA::new));
        }

        private record PartB(
                List<String> memoryTypes,
                List<String> allowedFrontModules,
                Optional<String> formFactor,
                Optional<String> storageInterface,
                boolean pulloutCapable,
                Optional<String> riserProfile
        ) {
            static final MapCodec<PartB> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                    Codec.STRING.listOf().optionalFieldOf("memory_types", List.of()).forGetter(PartB::memoryTypes),
                    Codec.STRING.listOf().optionalFieldOf("allowed_front_modules", List.of()).forGetter(PartB::allowedFrontModules),
                    Codec.STRING.optionalFieldOf("form_factor").forGetter(PartB::formFactor),
                    Codec.STRING.optionalFieldOf("storage_interface").forGetter(PartB::storageInterface),
                    Codec.BOOL.optionalFieldOf("pullout_capable", false).forGetter(PartB::pulloutCapable),
                    Codec.STRING.optionalFieldOf("riser_profile").forGetter(PartB::riserProfile)
            ).apply(instance, PartB::new));
        }

        public static final Codec<Compatibility> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                PartA.MAP_CODEC.forGetter(c -> new PartA(
                        c.minChassisU, c.requiredChassisTag, c.chassisTag, c.socketId, c.socketIds,
                        c.memoryType, c.slotType, c.slotWidth, c.maxPerServer, c.maxGpus,
                        c.lanesRequired, c.requiresStorageController
                )),
                PartB.MAP_CODEC.forGetter(c -> new PartB(
                        c.memoryTypes, c.allowedFrontModules, c.formFactor, c.storageInterface, c.pulloutCapable,
                        c.riserProfile
                ))
        ).apply(instance, (a, b) -> new Compatibility(
                a.minChassisU, a.requiredChassisTag, a.chassisTag, a.socketId, a.socketIds,
                a.memoryType, a.slotType, a.slotWidth, a.maxPerServer, a.maxGpus,
                a.lanesRequired, a.requiresStorageController,
                b.memoryTypes, b.allowedFrontModules, b.formFactor, b.storageInterface, b.pulloutCapable,
                b.riserProfile
        )));

        public Compatibility(
                int minChassisU,
                Optional<String> requiredChassisTag,
                Optional<String> chassisTag,
                Optional<String> socketId,
                List<String> socketIds,
                Optional<String> memoryType,
                Optional<String> slotType,
                int slotWidth,
                int maxPerServer,
                int maxGpus
        ) {
            this(minChassisU, requiredChassisTag, chassisTag, socketId, socketIds, memoryType, slotType,
                    slotWidth, maxPerServer, maxGpus, 0, false,
                    List.of(), List.of(), Optional.empty(), Optional.empty(), false,
                    Optional.empty());
        }

        public Compatibility(
                int minChassisU,
                Optional<String> requiredChassisTag,
                Optional<String> chassisTag,
                Optional<String> socketId,
                List<String> socketIds,
                Optional<String> memoryType,
                Optional<String> slotType,
                int slotWidth,
                int maxPerServer,
                int maxGpus,
                int lanesRequired,
                boolean requiresStorageController
        ) {
            this(minChassisU, requiredChassisTag, chassisTag, socketId, socketIds, memoryType, slotType,
                    slotWidth, maxPerServer, maxGpus, lanesRequired, requiresStorageController,
                    List.of(), List.of(), Optional.empty(), Optional.empty(), false,
                    Optional.empty());
        }

        public Compatibility(
                int minChassisU,
                Optional<String> requiredChassisTag,
                Optional<String> chassisTag,
                Optional<String> socketId,
                List<String> socketIds,
                Optional<String> memoryType,
                Optional<String> slotType,
                int slotWidth,
                int maxPerServer,
                int maxGpus,
                int lanesRequired,
                boolean requiresStorageController,
                List<String> memoryTypes,
                List<String> allowedFrontModules,
                Optional<String> formFactor,
                Optional<String> storageInterface,
                boolean pulloutCapable
        ) {
            this(minChassisU, requiredChassisTag, chassisTag, socketId, socketIds, memoryType, slotType,
                    slotWidth, maxPerServer, maxGpus, lanesRequired, requiresStorageController,
                    memoryTypes, allowedFrontModules, formFactor, storageInterface, pulloutCapable,
                    Optional.empty());
        }

        public Compatibility {
            requiredChassisTag = (requiredChassisTag == null) ? Optional.empty() : requiredChassisTag;
            chassisTag = (chassisTag == null) ? Optional.empty() : chassisTag;
            socketId = (socketId == null) ? Optional.empty() : socketId;
            socketIds = (socketIds == null) ? List.of() : List.copyOf(socketIds);
            memoryType = (memoryType == null) ? Optional.empty() : memoryType;
            slotType = (slotType == null) ? Optional.empty() : slotType;
            memoryTypes = (memoryTypes == null) ? List.of() : List.copyOf(memoryTypes);
            allowedFrontModules = (allowedFrontModules == null) ? List.of() : List.copyOf(allowedFrontModules);
            formFactor = (formFactor == null) ? Optional.empty() : formFactor;
            storageInterface = (storageInterface == null) ? Optional.empty() : storageInterface;
            riserProfile = (riserProfile == null) ? Optional.empty() : riserProfile;
            if (minChassisU < 1) {
                minChassisU = 1;
            }
            if (slotWidth < 1) {
                slotWidth = 1;
            }
            if (lanesRequired < 0) {
                lanesRequired = 0;
            }
        }

        /**
         * Returns the union of {@code socket_id} and {@code socket_ids} preserving insertion order.
         */
        public Set<String> effectiveSocketIds() {
            if (this.socketId.isEmpty() && this.socketIds.isEmpty()) {
                return Set.of();
            }
            Set<String> result = new LinkedHashSet<>();
            this.socketId.ifPresent(result::add);
            result.addAll(this.socketIds);
            return Collections.unmodifiableSet(result);
        }

        /**
         * Returns the lowercased union of {@code memory_type} and {@code memory_types} preserving insertion order.
         */
        public Set<String> effectiveMemoryTypes() {
            if (this.memoryType.isEmpty() && this.memoryTypes.isEmpty()) {
                return Set.of();
            }
            Set<String> result = new LinkedHashSet<>();
            this.memoryType.ifPresent(s -> {
                if (!s.isEmpty()) {
                    result.add(s.toLowerCase(Locale.ROOT));
                }
            });
            for (String s : this.memoryTypes) {
                if (s != null && !s.isEmpty()) {
                    result.add(s.toLowerCase(Locale.ROOT));
                }
            }
            return Collections.unmodifiableSet(result);
        }
    }

    public record Slots(
            int cpuSockets,
            int ramSlots,
            int expansionSlots,
            int onboardDrivePorts,
            int maxDriveBays,
            int maxExpansionSlots,
            int pcieLanes,
            int frontSlots,
            int internalSataSasBays,
            int frontLffBays,
            int frontSffBays,
            int frontNvmeBays,
            int onboardSataSasPorts
    ) {
        public static final Slots EMPTY = new Slots(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);

        public static final Codec<Slots> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.optionalFieldOf("cpu_sockets", 0).forGetter(Slots::cpuSockets),
                Codec.INT.optionalFieldOf("ram_slots", 0).forGetter(Slots::ramSlots),
                Codec.INT.optionalFieldOf("expansion_slots", 0).forGetter(Slots::expansionSlots),
                Codec.INT.optionalFieldOf("onboard_drive_ports", 0).forGetter(Slots::onboardDrivePorts),
                Codec.INT.optionalFieldOf("max_drive_bays", 0).forGetter(Slots::maxDriveBays),
                Codec.INT.optionalFieldOf("max_expansion_slots", 0).forGetter(Slots::maxExpansionSlots),
                Codec.INT.optionalFieldOf("pcie_lanes", 0).forGetter(Slots::pcieLanes),
                Codec.INT.optionalFieldOf("front_slots", 0).forGetter(Slots::frontSlots),
                Codec.INT.optionalFieldOf("internal_sata_sas_bays", 0).forGetter(Slots::internalSataSasBays),
                Codec.INT.optionalFieldOf("front_lff_bays", 0).forGetter(Slots::frontLffBays),
                Codec.INT.optionalFieldOf("front_sff_bays", 0).forGetter(Slots::frontSffBays),
                Codec.INT.optionalFieldOf("front_nvme_bays", 0).forGetter(Slots::frontNvmeBays),
                Codec.INT.optionalFieldOf("onboard_sata_sas_ports", 0).forGetter(Slots::onboardSataSasPorts)
        ).apply(instance, Slots::new));

        public Slots(
                int cpuSockets,
                int ramSlots,
                int expansionSlots,
                int onboardDrivePorts,
                int maxDriveBays,
                int maxExpansionSlots
        ) {
            this(cpuSockets, ramSlots, expansionSlots, onboardDrivePorts, maxDriveBays, maxExpansionSlots,
                    0, 0, 0, 0, 0, 0, 0);
        }

        public Slots(
                int cpuSockets,
                int ramSlots,
                int expansionSlots,
                int onboardDrivePorts,
                int maxDriveBays,
                int maxExpansionSlots,
                int pcieLanes
        ) {
            this(cpuSockets, ramSlots, expansionSlots, onboardDrivePorts, maxDriveBays, maxExpansionSlots,
                    pcieLanes, 0, 0, 0, 0, 0, 0);
        }

        public Slots {
            if (pcieLanes < 0) {
                pcieLanes = 0;
            }
            if (frontSlots < 0) {
                frontSlots = 0;
            }
            if (internalSataSasBays < 0) {
                internalSataSasBays = 0;
            }
            if (frontLffBays < 0) {
                frontLffBays = 0;
            }
            if (frontSffBays < 0) {
                frontSffBays = 0;
            }
            if (frontNvmeBays < 0) {
                frontNvmeBays = 0;
            }
            if (onboardSataSasPorts < 0) {
                onboardSataSasPorts = 0;
            }
        }
    }

    public record Synergy(
            int minIdenticalGpus,
            double gcuBonusMultiplier,
            double batchBonusMultiplier,
            double heatPenaltyMultiplier
    ) {
        public static final Synergy DEFAULT = new Synergy(0, 1.0, 1.0, 1.0);

        public static final Codec<Synergy> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.optionalFieldOf("min_identical_gpus", 0).forGetter(Synergy::minIdenticalGpus),
                Codec.DOUBLE.optionalFieldOf("gcu_bonus_multiplier", 1.0).forGetter(Synergy::gcuBonusMultiplier),
                Codec.DOUBLE.optionalFieldOf("batch_bonus_multiplier", 1.0).forGetter(Synergy::batchBonusMultiplier),
                Codec.DOUBLE.optionalFieldOf("heat_penalty_multiplier", 1.0).forGetter(Synergy::heatPenaltyMultiplier)
        ).apply(instance, Synergy::new));
    }

    public record Modifiers(
            int addDriveBays,
            int addBandwidthPerTick,
            double clockMultiplier,
            double cpuFeMultiplier,
            double cpuHeatMultiplier,
            double gcuMultiplier,
            double researchGcuBonusMultiplier,
            double idlePowerMultiplier,
            double idleHeatMultiplier,
            int addSataPorts,
            int addSasPorts,
            int addNvmeLanes,
            int addInternalNvmeBays
    ) {
        public static final Modifiers DEFAULT = new Modifiers(
                0, 0, 1.0, 1.0, 1.0, 1.0, 0.0, 1.0, 1.0,
                0, 0, 0, 0
        );

        public static final Codec<Modifiers> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.optionalFieldOf("add_drive_bays", 0).forGetter(Modifiers::addDriveBays),
                Codec.INT.optionalFieldOf("add_bandwidth_per_tick", 0).forGetter(Modifiers::addBandwidthPerTick),
                Codec.DOUBLE.optionalFieldOf("clock_multiplier", 1.0).forGetter(Modifiers::clockMultiplier),
                Codec.DOUBLE.optionalFieldOf("cpu_fe_multiplier", 1.0).forGetter(Modifiers::cpuFeMultiplier),
                Codec.DOUBLE.optionalFieldOf("cpu_heat_multiplier", 1.0).forGetter(Modifiers::cpuHeatMultiplier),
                Codec.DOUBLE.optionalFieldOf("gcu_multiplier", 1.0).forGetter(Modifiers::gcuMultiplier),
                Codec.DOUBLE.optionalFieldOf("research_gcu_bonus_multiplier", 0.0).forGetter(Modifiers::researchGcuBonusMultiplier),
                Codec.DOUBLE.optionalFieldOf("idle_power_multiplier", 1.0).forGetter(Modifiers::idlePowerMultiplier),
                Codec.DOUBLE.optionalFieldOf("idle_heat_multiplier", 1.0).forGetter(Modifiers::idleHeatMultiplier),
                Codec.INT.optionalFieldOf("add_sata_ports", 0).forGetter(Modifiers::addSataPorts),
                Codec.INT.optionalFieldOf("add_sas_ports", 0).forGetter(Modifiers::addSasPorts),
                Codec.INT.optionalFieldOf("add_nvme_lanes", 0).forGetter(Modifiers::addNvmeLanes),
                Codec.INT.optionalFieldOf("add_internal_nvme_bays", 0).forGetter(Modifiers::addInternalNvmeBays)
        ).apply(instance, Modifiers::new));

        public Modifiers(
                int addDriveBays,
                int addBandwidthPerTick,
                double clockMultiplier,
                double cpuFeMultiplier,
                double cpuHeatMultiplier,
                double gcuMultiplier,
                double researchGcuBonusMultiplier,
                double idlePowerMultiplier,
                double idleHeatMultiplier
        ) {
            this(addDriveBays, addBandwidthPerTick, clockMultiplier, cpuFeMultiplier, cpuHeatMultiplier,
                    gcuMultiplier, researchGcuBonusMultiplier, idlePowerMultiplier, idleHeatMultiplier,
                    0, 0, 0, 0);
        }
    }

    /**
     * 25 flat primitive fields inside {@code "stats"}, split into two internal {@link MapCodec}s
     * to stay within DataFixerUpper's 16-field {@link RecordCodecBuilder#group} limit.
     */
    public record Stats(
            int heightU,
            int cores,
            int clockMhz,
            boolean highClock,
            long ramMb,
            int gpuBatchFactor,
            long gpuGcuPerSec,
            long gpuMaxNodes,
            Optional<String> driveKind,
            long driveCapacity,
            int portsProvided,
            int bandwidthPerTick,
            int coolingCapacityHu,
            long energyCapacityFe,
            long energyIoPerTick,
            int chunkRadius,
            int extractorMbPerSec,
            int fePerTick,
            int idleHeatHu,
            int loadHeatHu,
            int driveBandwidthPerTick,
            int fanCoolingHu,
            boolean creativePower,
            int nicPorts,
            int nicPortMbps
    ) {
        public static final Stats EMPTY = new Stats(
                0, 0, 0, false, 0L,
                0, 0L, 0L, Optional.empty(), 0L,
                0, 0, 0, 0L, 0L,
                0, 0, 0, 0, 0,
                0, 0, false,
                0, 0
        );

        public Stats(
                int heightU,
                int cores,
                int clockMhz,
                boolean highClock,
                long ramMb,
                int gpuBatchFactor,
                long gpuGcuPerSec,
                long gpuMaxNodes,
                Optional<String> driveKind,
                long driveCapacity,
                int portsProvided,
                int bandwidthPerTick,
                int coolingCapacityHu,
                long energyCapacityFe,
                long energyIoPerTick,
                int chunkRadius,
                int extractorMbPerSec,
                int fePerTick,
                int idleHeatHu,
                int loadHeatHu
        ) {
            this(heightU, cores, clockMhz, highClock, ramMb,
                    gpuBatchFactor, gpuGcuPerSec, gpuMaxNodes, driveKind, driveCapacity,
                    portsProvided, bandwidthPerTick, coolingCapacityHu, energyCapacityFe, energyIoPerTick,
                    chunkRadius, extractorMbPerSec, fePerTick, idleHeatHu, loadHeatHu,
                    0, 0, false,
                    0, 0);
        }

        public Stats(
                int heightU,
                int cores,
                int clockMhz,
                boolean highClock,
                long ramMb,
                int gpuBatchFactor,
                long gpuGcuPerSec,
                long gpuMaxNodes,
                Optional<String> driveKind,
                long driveCapacity,
                int portsProvided,
                int bandwidthPerTick,
                int coolingCapacityHu,
                long energyCapacityFe,
                long energyIoPerTick,
                int chunkRadius,
                int extractorMbPerSec,
                int fePerTick,
                int idleHeatHu,
                int loadHeatHu,
                int driveBandwidthPerTick,
                int fanCoolingHu
        ) {
            this(heightU, cores, clockMhz, highClock, ramMb,
                    gpuBatchFactor, gpuGcuPerSec, gpuMaxNodes, driveKind, driveCapacity,
                    portsProvided, bandwidthPerTick, coolingCapacityHu, energyCapacityFe, energyIoPerTick,
                    chunkRadius, extractorMbPerSec, fePerTick, idleHeatHu, loadHeatHu,
                    driveBandwidthPerTick, fanCoolingHu, false,
                    0, 0);
        }

        public Stats(
                int heightU,
                int cores,
                int clockMhz,
                boolean highClock,
                long ramMb,
                int gpuBatchFactor,
                long gpuGcuPerSec,
                long gpuMaxNodes,
                Optional<String> driveKind,
                long driveCapacity,
                int portsProvided,
                int bandwidthPerTick,
                int coolingCapacityHu,
                long energyCapacityFe,
                long energyIoPerTick,
                int chunkRadius,
                int extractorMbPerSec,
                int fePerTick,
                int idleHeatHu,
                int loadHeatHu,
                int driveBandwidthPerTick,
                int fanCoolingHu,
                boolean creativePower
        ) {
            this(heightU, cores, clockMhz, highClock, ramMb,
                    gpuBatchFactor, gpuGcuPerSec, gpuMaxNodes, driveKind, driveCapacity,
                    portsProvided, bandwidthPerTick, coolingCapacityHu, energyCapacityFe, energyIoPerTick,
                    chunkRadius, extractorMbPerSec, fePerTick, idleHeatHu, loadHeatHu,
                    driveBandwidthPerTick, fanCoolingHu, creativePower,
                    0, 0);
        }

        private record PartA(
                int heightU,
                int cores,
                int clockMhz,
                boolean highClock,
                long ramMb,
                int gpuBatchFactor,
                long gpuGcuPerSec,
                long gpuMaxNodes,
                Optional<String> driveKind,
                long driveCapacity
        ) {
            static final MapCodec<PartA> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                    Codec.INT.optionalFieldOf("height_u", 0).forGetter(PartA::heightU),
                    Codec.INT.optionalFieldOf("cores", 0).forGetter(PartA::cores),
                    Codec.INT.optionalFieldOf("clock_mhz", 0).forGetter(PartA::clockMhz),
                    Codec.BOOL.optionalFieldOf("high_clock", false).forGetter(PartA::highClock),
                    Codec.LONG.optionalFieldOf("ram_mb", 0L).forGetter(PartA::ramMb),
                    Codec.INT.optionalFieldOf("gpu_batch_factor", 0).forGetter(PartA::gpuBatchFactor),
                    Codec.LONG.optionalFieldOf("gpu_gcu_per_sec", 0L).forGetter(PartA::gpuGcuPerSec),
                    Codec.LONG.optionalFieldOf("gpu_max_nodes", 0L).forGetter(PartA::gpuMaxNodes),
                    Codec.STRING.optionalFieldOf("drive_kind").forGetter(PartA::driveKind),
                    Codec.LONG.optionalFieldOf("drive_capacity", 0L).forGetter(PartA::driveCapacity)
            ).apply(instance, PartA::new));
        }

        private record PartB(
                int portsProvided,
                int bandwidthPerTick,
                int coolingCapacityHu,
                long energyCapacityFe,
                long energyIoPerTick,
                int chunkRadius,
                int extractorMbPerSec,
                int fePerTick,
                int idleHeatHu,
                int loadHeatHu,
                int driveBandwidthPerTick,
                int fanCoolingHu,
                boolean creativePower,
                int nicPorts,
                int nicPortMbps
        ) {
            static final MapCodec<PartB> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                    Codec.INT.optionalFieldOf("ports_provided", 0).forGetter(PartB::portsProvided),
                    Codec.INT.optionalFieldOf("bandwidth_per_tick", 0).forGetter(PartB::bandwidthPerTick),
                    Codec.INT.optionalFieldOf("cooling_capacity_hu", 0).forGetter(PartB::coolingCapacityHu),
                    Codec.LONG.optionalFieldOf("energy_capacity_fe", 0L).forGetter(PartB::energyCapacityFe),
                    Codec.LONG.optionalFieldOf("energy_io_per_tick", 0L).forGetter(PartB::energyIoPerTick),
                    Codec.INT.optionalFieldOf("chunk_radius", 0).forGetter(PartB::chunkRadius),
                    Codec.INT.optionalFieldOf("extractor_mb_per_sec", 0).forGetter(PartB::extractorMbPerSec),
                    Codec.INT.optionalFieldOf("fe_per_tick", 0).forGetter(PartB::fePerTick),
                    Codec.INT.optionalFieldOf("idle_heat_hu", 0).forGetter(PartB::idleHeatHu),
                    Codec.INT.optionalFieldOf("load_heat_hu", 0).forGetter(PartB::loadHeatHu),
                    Codec.INT.optionalFieldOf("drive_bandwidth_per_tick", 0).forGetter(PartB::driveBandwidthPerTick),
                    Codec.INT.optionalFieldOf("fan_cooling_hu", 0).forGetter(PartB::fanCoolingHu),
                    Codec.BOOL.optionalFieldOf("creative_power", false).forGetter(PartB::creativePower),
                    Codec.INT.optionalFieldOf("nic_ports", 0).forGetter(PartB::nicPorts),
                    Codec.INT.optionalFieldOf("nic_port_mbps", 0).forGetter(PartB::nicPortMbps)
            ).apply(instance, PartB::new));
        }

        public static final Codec<Stats> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                PartA.MAP_CODEC.forGetter(s -> new PartA(
                        s.heightU, s.cores, s.clockMhz, s.highClock, s.ramMb,
                        s.gpuBatchFactor, s.gpuGcuPerSec, s.gpuMaxNodes, s.driveKind, s.driveCapacity
                )),
                PartB.MAP_CODEC.forGetter(s -> new PartB(
                        s.portsProvided, s.bandwidthPerTick, s.coolingCapacityHu, s.energyCapacityFe,
                        s.energyIoPerTick, s.chunkRadius, s.extractorMbPerSec, s.fePerTick, s.idleHeatHu, s.loadHeatHu,
                        s.driveBandwidthPerTick, s.fanCoolingHu, s.creativePower,
                        s.nicPorts, s.nicPortMbps
                ))
        ).apply(instance, (a, b) -> new Stats(
                a.heightU, a.cores, a.clockMhz, a.highClock, a.ramMb,
                a.gpuBatchFactor, a.gpuGcuPerSec, a.gpuMaxNodes, a.driveKind, a.driveCapacity,
                b.portsProvided, b.bandwidthPerTick, b.coolingCapacityHu, b.energyCapacityFe,
                b.energyIoPerTick, b.chunkRadius, b.extractorMbPerSec, b.fePerTick, b.idleHeatHu, b.loadHeatHu,
                b.driveBandwidthPerTick, b.fanCoolingHu, b.creativePower,
                b.nicPorts, b.nicPortMbps
        )));

        public Stats {
            driveKind = (driveKind == null) ? Optional.empty() : driveKind;
            if (driveBandwidthPerTick < 0) {
                driveBandwidthPerTick = 0;
            }
            if (fanCoolingHu < 0) {
                fanCoolingHu = 0;
            }
            if (nicPorts < 0) {
                nicPorts = 0;
            }
            if (nicPortMbps < 0) {
                nicPortMbps = 0;
            }
        }
    }
}
