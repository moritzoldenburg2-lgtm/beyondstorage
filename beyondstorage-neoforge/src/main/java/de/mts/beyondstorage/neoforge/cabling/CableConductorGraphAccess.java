package de.mts.beyondstorage.neoforge.cabling;

import de.mts.beyondstorage.core.cabling.CableBundleNode;
import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import org.jspecify.annotations.Nullable;

/**
 * FML-free read-only abstraction over loaded cable trays, standalone cables, and cooling tower
 * endpoints so both live {@code ServerLevel} execution and headless JUnit 5 tests share the
 * exact same data-bridging and FE power-distribution graph engines.
 */
public interface CableConductorGraphAccess {
    @Nullable CableBundleNode getTrayBundleAt(NodePos pos);

    default boolean isTraySideDisconnected(NodePos pos, int dir) {
        return false;
    }

    /**
     * Returns the {@link CablePalette} ID ({@code 1..9}) if {@code pos} holds a standalone cable,
     * or {@code 0} ({@link CablePalette#EMPTY_PALETTE_ID}) otherwise.
     */
    default short getStandaloneCablePaletteAt(NodePos pos) {
        return CablePalette.EMPTY_PALETTE_ID;
    }

    default boolean isStandaloneSideDisconnected(NodePos pos, int dir) {
        return false;
    }

    /**
     * Returns the coupled {@code server_rack} position if {@code towerPos} holds a
     * {@code cooling_tower} / {@code active_cooling_tower}, or {@code null} otherwise.
     */
    default @Nullable NodePos getCoolingTowerCoupledRackPos(NodePos towerPos) {
        return null;
    }

    /**
     * Returns {@code true} if {@code pos} is a live standalone cable or cable tray.
     */
    default boolean isConductor(NodePos pos) {
        return getStandaloneCablePaletteAt(pos) != CablePalette.EMPTY_PALETTE_ID || getTrayBundleAt(pos) != null;
    }
}
