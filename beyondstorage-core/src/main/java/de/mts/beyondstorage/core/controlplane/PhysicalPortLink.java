package de.mts.beyondstorage.core.controlplane;

import java.util.Objects;

/**
 * Explicit point-to-point Layer 1 patch link between two {@link PortEndpoint}s.
 */
public record PhysicalPortLink(
        long linkId,
        PortEndpoint endpointA,
        PortEndpoint endpointB,
        String cableSpecId,
        long negotiatedMbps,
        boolean carriesPoe,
        long physicalPathHash,
        boolean physicalMediaIntact
) {
    public PhysicalPortLink {
        Objects.requireNonNull(endpointA, "endpointA");
        Objects.requireNonNull(endpointB, "endpointB");
        if (endpointA.equals(endpointB)) {
            throw new IllegalArgumentException("Self-loop physical port link not allowed: " + endpointA);
        }
        Objects.requireNonNull(cableSpecId, "cableSpecId");
        if (cableSpecId.isBlank()) {
            throw new IllegalArgumentException("cableSpecId must not be blank");
        }
        if (negotiatedMbps < 0L) {
            throw new IllegalArgumentException("negotiatedMbps must be >= 0: " + negotiatedMbps);
        }
    }

    /**
     * Convenience constructor defaulting {@code physicalMediaIntact} to {@code true}.
     */
    public PhysicalPortLink(
            long linkId,
            PortEndpoint endpointA,
            PortEndpoint endpointB,
            String cableSpecId,
            long negotiatedMbps,
            boolean carriesPoe,
            long physicalPathHash
    ) {
        this(linkId, endpointA, endpointB, cableSpecId, negotiatedMbps, carriesPoe, physicalPathHash, true);
    }

    /**
     * Returns the opposite endpoint of this link for the given {@code endpoint}.
     */
    public PortEndpoint other(PortEndpoint endpoint) {
        Objects.requireNonNull(endpoint, "endpoint");
        if (endpointA.equals(endpoint)) {
            return endpointB;
        }
        if (endpointB.equals(endpoint)) {
            return endpointA;
        }
        throw new IllegalArgumentException("Endpoint " + endpoint + " is not part of link " + linkId);
    }

    /**
     * Returns {@code true} if either endpoint belongs to {@code deviceNodeId}.
     */
    public boolean touches(long deviceNodeId) {
        return endpointA.deviceNodeId() == deviceNodeId || endpointB.deviceNodeId() == deviceNodeId;
    }
}
