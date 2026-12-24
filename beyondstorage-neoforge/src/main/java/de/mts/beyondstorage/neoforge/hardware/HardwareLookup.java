package de.mts.beyondstorage.neoforge.hardware;

import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.Identifier;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Abstraction for looking up {@link HardwareDefinition}s by item ID, enabling headless JUnit tests
 * without a running Minecraft server or registry sync.
 */
@FunctionalInterface
public interface HardwareLookup {
    Optional<HardwareDefinition> findByItem(Identifier itemId);

    static HardwareLookup ofMap(Map<Identifier, HardwareDefinition> definitions) {
        Map<Identifier, HardwareDefinition> copy = Map.copyOf(Objects.requireNonNull(definitions, "definitions"));
        return itemId -> (itemId == null) ? Optional.empty() : Optional.ofNullable(copy.get(itemId));
    }

    static HardwareLookup ofDefinitions(Collection<HardwareDefinition> definitions) {
        Objects.requireNonNull(definitions, "definitions");
        Map<Identifier, HardwareDefinition> map = new HashMap<>(definitions.size() * 2);
        for (HardwareDefinition def : definitions) {
            if (def != null) {
                map.put(def.item(), def);
            }
        }
        return ofMap(map);
    }

    static HardwareLookup fromRegistry(RegistryAccess registryAccess) {
        Objects.requireNonNull(registryAccess, "registryAccess");
        Optional<Registry<HardwareDefinition>> registryOpt =
                registryAccess.lookup(HardwareDefinition.HARDWARE_REGISTRY_KEY);
        if (registryOpt.isEmpty()) {
            return itemId -> Optional.empty();
        }
        Registry<HardwareDefinition> registry = registryOpt.get();
        Map<Identifier, HardwareDefinition> map = new HashMap<>();
        for (HardwareDefinition def : registry) {
            map.put(def.item(), def);
        }
        return ofMap(map);
    }
}
