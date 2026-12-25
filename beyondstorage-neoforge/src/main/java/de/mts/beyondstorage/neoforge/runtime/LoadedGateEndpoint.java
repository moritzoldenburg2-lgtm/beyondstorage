package de.mts.beyondstorage.neoforge.runtime;

import de.mts.beyondstorage.neoforge.block.MachineGateStatus;
import de.mts.beyondstorage.neoforge.component.ManualProcessingPattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * Common runtime/UI contract implemented by both cable-bus {@code MachineGateAttachment} instances
 * and legacy standalone {@code MachineGateBlockEntity} blocks.
 */
public interface LoadedGateEndpoint {
    long getGateId();

    BlockPos getHostPos();

    /**
     * Outward direction pointing from the gate toward its clamped target block/face.
     */
    Direction getFacing();

    /**
     * Cable-bus side index ({@code 0..5}, matching {@link Direction#get3DDataValue()}) or {@code -1}
     * for a legacy standalone {@code machine_gate} block.
     */
    byte getSideIndex();

    @Nullable
    ServerLevel getServerLevel();

    boolean isEndpointValid();

    byte getMode();

    byte getFilterMode();

    int getPriority();

    boolean isFeBridgeEnabled();

    long getMaxFeBridgePerTick();

    @Nullable
    Identifier getFilterSlot(int index);

    List<Optional<Identifier>> exportOptionalFilters();

    List<Identifier> getActiveFilterIds();

    List<String> getActiveFilterStrings();

    void setMode(byte mode, ServerLevel level);

    void toggleFilterMode(ServerLevel level);

    void adjustPriority(int delta, ServerLevel level);

    void setFilterSlot(int index, @Nullable Identifier id, ServerLevel level);

    void toggleFeBridge(ServerLevel level);

    MachineGateStatus getRuntimeStatus();

    void setRuntimeStatus(ServerLevel level, MachineGateStatus status);

    default List<ManualProcessingPattern> getProcessingPatterns() {
        return List.of();
    }
}
