package de.mts.beyondstorage.neoforge.cabling;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Implemented by {@code Block}s adjacent to a cable tray to declare how exiting strands dock visually.
 * Blocks that do not implement this interface default to {@link CableTrayDockingProfile#FULL_BLOCK}.
 */
public interface ICableTrayDockable {

    CableTrayDockingProfile dockingProfile(BlockState state);

    /** World direction pointing from the block's front face toward its back wall. */
    Direction backDirection(BlockState state);

    /**
     * Returns the visual stub extension (in block pixels) for a strand entering this block along
     * {@code trayToBlockDir}.
     */
    default float dockStubPx(BlockState state, Direction trayToBlockDir) {
        return dockingProfile(state).dockStubForFace(trayToBlockDir, backDirection(state));
    }
}
