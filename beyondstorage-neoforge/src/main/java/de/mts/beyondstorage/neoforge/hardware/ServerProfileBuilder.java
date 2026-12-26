package de.mts.beyondstorage.neoforge.hardware;

import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareCategory;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import net.minecraft.resources.Identifier;

import java.util.Objects;
import java.util.Optional;

/**
 * Bridge builder translating datapack {@link HardwareDefinition}s and {@link ServerHardwareComponent}s
 * into immutable core {@link RackModuleSpec} instances.
 */
public final class ServerProfileBuilder {
    private ServerProfileBuilder() {
    }

    public static Optional<RackModuleSpec> buildServerRackModuleSpec(
            long moduleId,
            ServerHardwareComponent server,
            HardwareLookup lookup,
            ScalingSnapshot scaling
    ) {
        HardwareValidationResult result = HardwareProfileValidator.validate(server, lookup, scaling);
        return result.profile().map(p -> p.toRackModuleSpec(moduleId).withCustomName(server.customName()));
    }

    /**
     * Builds a core {@link RackModuleSpec} for non-server rack modules:
     * {@code switch}, {@code router}, {@code cooling}, and {@code power}.
     */
    public static Optional<RackModuleSpec> buildSimpleRackModuleSpec(
            long moduleId,
            Identifier itemId,
            HardwareLookup lookup,
            ScalingSnapshot scaling
    ) {
        Objects.requireNonNull(itemId, "itemId");
        Objects.requireNonNull(lookup, "lookup");
        ScalingSnapshot effectiveScaling = (scaling == null) ? ScalingSnapshot.DEFAULT : scaling;

        Optional<HardwareDefinition> opt = lookup.findByItem(itemId);
        if (opt.isEmpty()) {
            return Optional.empty();
        }
        HardwareDefinition def = opt.get();
        HardwareCategory category = def.parsedCategory().orElse(null);
        if (category == null) {
            return Optional.empty();
        }
        HardwareDefinition.Stats stats = def.stats();
        int heightU = Math.max(1, stats.heightU());
        int fe = Math.max(0, (int) Math.round((double) stats.fePerTick() * effectiveScaling.feConsumptionMultiplier()));
        int idleHeat = Math.max(0, (int) Math.round((double) stats.idleHeatHu() * effectiveScaling.heatGenerationMultiplier()));
        int loadHeat = Math.max(0, (int) Math.round((double) stats.loadHeatHu() * effectiveScaling.heatGenerationMultiplier()));
        int maxHeat = Math.max(idleHeat, loadHeat);

        return switch (category) {
            case SWITCH -> Optional.of(RackModuleSpec.networkSwitch(
                    moduleId,
                    heightU,
                    Math.max(0, stats.portsProvided()),
                    Math.max(0, (int) Math.round((double) stats.bandwidthPerTick() * effectiveScaling.bandwidthMultiplier())),
                    idleHeat,
                    maxHeat,
                    fe
            ));
            case ROUTER -> Optional.of(RackModuleSpec.router(
                    moduleId,
                    heightU,
                    1,
                    idleHeat,
                    maxHeat,
                    fe
            ));
            case RACK_TERMINAL -> Optional.of(RackModuleSpec.terminal(
                    moduleId,
                    heightU,
                    fe,
                    idleHeat,
                    maxHeat
            ));
            case COOLING -> Optional.of(RackModuleSpec.cooling(
                    moduleId,
                    heightU,
                    Math.max(0, stats.coolingCapacityHu()),
                    fe
            ));
            case POWER -> Optional.of(stats.creativePower()
                    ? RackModuleSpec.creativePower(moduleId, heightU)
                    : RackModuleSpec.power(
                            moduleId,
                            heightU,
                            Math.max(0L, stats.energyCapacityFe()),
                            Math.max(0L, stats.energyIoPerTick()),
                            idleHeat,
                            maxHeat
                    ));
            default -> Optional.empty();
        };
    }
}
