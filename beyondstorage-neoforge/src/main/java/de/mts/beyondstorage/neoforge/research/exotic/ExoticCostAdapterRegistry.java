package de.mts.beyondstorage.neoforge.research.exotic;

import de.mts.beyondstorage.neoforge.api.ExoticCostAdapter;
import de.mts.beyondstorage.neoforge.data.research.ExoticCostDefinition;
import net.minecraft.resources.Identifier;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe registry for Class-C {@link ExoticCostAdapter}s, pre-populated with the 3 built-in
 * adapters ({@code fe_conversion}, {@code substitute_item}, {@code substitute_fluid}).
 */
public final class ExoticCostAdapterRegistry {
    public static final ExoticCostAdapterRegistry SHARED = createDefault();

    private final ConcurrentHashMap<Identifier, ExoticCostAdapter> adapters = new ConcurrentHashMap<>();

    public ExoticCostAdapterRegistry() {
        registerBuiltIns();
    }

    private ExoticCostAdapterRegistry(boolean registerBuiltIns) {
        if (registerBuiltIns) {
            registerBuiltIns();
        }
    }

    public static ExoticCostAdapterRegistry createDefault() {
        return new ExoticCostAdapterRegistry(true);
    }

    public static ExoticCostAdapterRegistry createEmpty() {
        return new ExoticCostAdapterRegistry(false);
    }

    private void registerBuiltIns() {
        register(new FeConversionExoticAdapter());
        register(new SubstituteItemExoticAdapter());
        register(new SubstituteFluidExoticAdapter());
    }

    public void register(ExoticCostAdapter adapter) {
        Objects.requireNonNull(adapter, "adapter");
        this.adapters.put(Objects.requireNonNull(adapter.id(), "adapter.id()"), adapter);
    }

    public Optional<ExoticCostAdapter> get(Identifier adapterId) {
        if (adapterId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(this.adapters.get(adapterId));
    }

    public Optional<ExoticCostAdapter> findSupportedAdapter(ExoticCostDefinition definition) {
        if (definition == null) {
            return Optional.empty();
        }
        ExoticCostAdapter adapter = this.adapters.get(definition.adapter());
        if (adapter == null || !adapter.supportsDefinition(definition)) {
            return Optional.empty();
        }
        return Optional.of(adapter);
    }

    public boolean hasAdapter(Identifier adapterId) {
        return adapterId != null && this.adapters.containsKey(adapterId);
    }

    public int size() {
        return this.adapters.size();
    }
}
