package de.mts.beyondstorage.core.rack.column;

/**
 * Operational role assigned to a switch mounted inside a rack column.
 */
public enum SwitchMountRole {
    TOR_PRIMARY,
    TOR_MLAG_PEER,
    STANDALONE,
    CONFLICT_STANDBY;

    public boolean isActiveTor() {
        return this == TOR_PRIMARY || this == TOR_MLAG_PEER;
    }
}
