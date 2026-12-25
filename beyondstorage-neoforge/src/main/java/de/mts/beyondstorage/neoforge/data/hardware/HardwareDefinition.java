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
            boolean requiresStorageController
    ) {
        public static final Compatibility EMPTY = new Compatibility(
                1, Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                Optional.empty(), Optional.empty(), 1, 0, 0, 0, false
        );

        public static final Codec<Compatibility> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.optionalFieldOf("min_chassis_u", 1).forGetter(Compatibility::minChassisU),
                Codec.STRING.optionalFieldOf("required_chassis_tag").forGetter(Compatibility::requiredChassisTag),
                Codec.STRING.optionalFieldOf("chassis_tag").forGetter(Compatibility::chassisTag),
                Codec.STRING.optionalFieldOf("socket_id").forGetter(Compatibility::socketId),
                Codec.STRING.listOf().optionalFieldOf("socket_ids", List.of()).forGetter(Compatibility::socketIds),
                Codec.STRING.optionalFieldOf("memory_type").forGetter(Compatibility::memoryType),
                Codec.STRING.optionalFieldOf("slot_type").forGetter(Compatibility::slotType),
                Codec.INT.optionalFieldOf("slot_width", 1).forGetter(Compatibility::slotWidth),
                Codec.INT.optionalFieldOf("max_per_server", 0).forGetter(Compatibility::maxPerServer),
                Codec.INT.optionalFieldOf("max_gpus", 0).forGetter(Compatibility::maxGpus),
                Codec.INT.optionalFieldOf("lanes_required", 0).forGetter(Compatibility::lanesRequired),
                Codec.BOOL.optionalFieldOf("requires_storage_controller", false).forGetter(Compatibility::requiresStorageController)
        ).apply(instance, Compatibility::new));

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
                    slotWidth, maxPerServer, maxGpus, 0, false);
        }

        public Compatibility {
            requiredChassisTag = (requiredChassisTag == null) ? Optional.empty() : requiredChassisTag;
            chassisTag = (chassisTag == null) ? Optional.empty() : chassisTag;
            socketId = (socketId == null) ? Optional.empty() : socketId;
            socketIds = (socketIds == null) ? List.of() : List.copyOf(socketIds);
            memoryType = (memoryType == null) ? Optional.empty() : memoryType;
            slotType = (slotType == null) ? Optional.empty() : slotType;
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
    }

    public record Slots(
            int cpuSockets,
            int ramSlots,
            int expansionSlots,
            int onboardDrivePorts,
            int maxDriveBays,
            int maxExpansionSlots,
            int pcieLanes
    ) {
        public static final Slots EMPTY = new Slots(0, 0, 0, 0, 0, 0, 0);

        public static final Codec<Slots> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.optionalFieldOf("cpu_sockets", 0).forGetter(Slots::cpuSockets),
                Codec.INT.optionalFieldOf("ram_slots", 0).forGetter(Slots::ramSlots),
                Codec.INT.optionalFieldOf("expansion_slots", 0).forGetter(Slots::expansionSlots),
                Codec.INT.optionalFieldOf("onboard_drive_ports", 0).forGetter(Slots::onboardDrivePorts),
                Codec.INT.optionalFieldOf("max_drive_bays", 0).forGetter(Slots::maxDriveBays),
                Codec.INT.optionalFieldOf("max_expansion_slots", 0).forGetter(Slots::maxExpansionSlots),
                Codec.INT.optionalFieldOf("pcie_lanes", 0).forGetter(Slots::pcieLanes)
        ).apply(instance, Slots::new));

        public Slots(
                int cpuSockets,
                int ramSlots,
                int expansionSlots,
                int onboardDrivePorts,
                int maxDriveBays,
                int maxExpansionSlots
        ) {
            this(cpuSockets, ramSlots, expansionSlots, onboardDrivePorts, maxDriveBays, maxExpansionSlots, 0);
        }

        public Slots {
            if (pcieLanes < 0) {
                pcieLanes = 0;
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
            double idleHeatMultiplier
    ) {
        public static final Modifiers DEFAULT = new Modifiers(0, 0, 1.0, 1.0, 1.0, 1.0, 0.0, 1.0, 1.0);

        public static final Codec<Modifiers> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.INT.optionalFieldOf("add_drive_bays", 0).forGetter(Modifiers::addDriveBays),
                Codec.INT.optionalFieldOf("add_bandwidth_per_tick", 0).forGetter(Modifiers::addBandwidthPerTick),
                Codec.DOUBLE.optionalFieldOf("clock_multiplier", 1.0).forGetter(Modifiers::clockMultiplier),
                Codec.DOUBLE.optionalFieldOf("cpu_fe_multiplier", 1.0).forGetter(Modifiers::cpuFeMultiplier),
                Codec.DOUBLE.optionalFieldOf("cpu_heat_multiplier", 1.0).forGetter(Modifiers::cpuHeatMultiplier),
                Codec.DOUBLE.optionalFieldOf("gcu_multiplier", 1.0).forGetter(Modifiers::gcuMultiplier),
                Codec.DOUBLE.optionalFieldOf("research_gcu_bonus_multiplier", 0.0).forGetter(Modifiers::researchGcuBonusMultiplier),
                Codec.DOUBLE.optionalFieldOf("idle_power_multiplier", 1.0).forGetter(Modifiers::idlePowerMultiplier),
                Codec.DOUBLE.optionalFieldOf("idle_heat_multiplier", 1.0).forGetter(Modifiers::idleHeatMultiplier)
        ).apply(instance, Modifiers::new));
    }

    /**
     * 20 flat primitive fields inside {@code "stats"}, split into two internal {@link MapCodec}s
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
            int loadHeatHu
    ) {
        public static final Stats EMPTY = new Stats(
                0, 0, 0, false, 0L,
                0, 0L, 0L, Optional.empty(), 0L,
                0, 0, 0, 0L, 0L,
                0, 0, 0, 0, 0
        );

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
                int loadHeatHu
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
                    Codec.INT.optionalFieldOf("load_heat_hu", 0).forGetter(PartB::loadHeatHu)
            ).apply(instance, PartB::new));
        }

        public static final Codec<Stats> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                PartA.MAP_CODEC.forGetter(s -> new PartA(
                        s.heightU, s.cores, s.clockMhz, s.highClock, s.ramMb,
                        s.gpuBatchFactor, s.gpuGcuPerSec, s.gpuMaxNodes, s.driveKind, s.driveCapacity
                )),
                PartB.MAP_CODEC.forGetter(s -> new PartB(
                        s.portsProvided, s.bandwidthPerTick, s.coolingCapacityHu, s.energyCapacityFe,
                        s.energyIoPerTick, s.chunkRadius, s.extractorMbPerSec, s.fePerTick, s.idleHeatHu, s.loadHeatHu
                ))
        ).apply(instance, (a, b) -> new Stats(
                a.heightU, a.cores, a.clockMhz, a.highClock, a.ramMb,
                a.gpuBatchFactor, a.gpuGcuPerSec, a.gpuMaxNodes, a.driveKind, a.driveCapacity,
                b.portsProvided, b.bandwidthPerTick, b.coolingCapacityHu, b.energyCapacityFe,
                b.energyIoPerTick, b.chunkRadius, b.extractorMbPerSec, b.fePerTick, b.idleHeatHu, b.loadHeatHu
        )));

        public Stats {
            driveKind = (driveKind == null) ? Optional.empty() : driveKind;
        }
    }
}
