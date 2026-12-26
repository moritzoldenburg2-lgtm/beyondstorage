package de.mts.beyondstorage.neoforge.cabling;

import de.mts.beyondstorage.core.cabling.CableBundleNode;
import de.mts.beyondstorage.core.cabling.StrandDomain;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Implemented by blocks (such as {@code ServerRackBlock}) that accept multiple distinct cable tray
 * strand exits on a single block face (up to {@value CableBundleNode#MAX_SLOTS} lanes).
 */
public interface IHighDensityCableEndpoint {

    /**
     * Returns the maximum number of distinct cable exits permitted on {@code face} for {@code domain}.
     * Standard endpoints allow {@code 1}; high-density racks may return up to {@value CableBundleNode#MAX_SLOTS}.
     */
    default int getMaxExitsOnFace(Direction face, StrandDomain domain) {
        return 1;
    }

    /**
     * State-aware variant allowing blocks to restrict exits based on facing or block state.
     */
    default int getMaxExitsOnFace(BlockState state, Direction face, StrandDomain domain) {
        return getMaxExitsOnFace(face, domain);
    }
}
