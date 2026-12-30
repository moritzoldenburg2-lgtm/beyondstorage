package de.mts.beyondstorage.core.controlplane;

/**
 * Unique address of a single physical or virtual port on a device.
 */
public record PortEndpoint(long deviceNodeId, int portIndex) {
    public PortEndpoint {
        if (portIndex < 0) {
            throw new IllegalArgumentException("portIndex must be >= 0: " + portIndex);
        }
    }
}
