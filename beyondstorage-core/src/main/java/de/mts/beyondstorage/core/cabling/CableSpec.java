package de.mts.beyondstorage.core.cabling;

import java.util.Objects;

/**
 * Immutable pure-Java specification for a cable type that can occupy a tray lane.
 *
 * @param paletteId     stable compact network sync identifier ({@code > 0}; {@code 0} is reserved for empty)
 * @param id            canonical string key (for registry lookup, serialization, and asset binding)
 * @param domain        physical transmission or power domain
 * @param capacityMbps  nominal link capacity in Mbit/s ({@code 0} for power cables)
 * @param jacketRgb     24-bit RGB jacket color ({@code 0xRRGGBB})
 * @param radiusPx      strand outer radius in block pixels ({@code 1/16} block units)
 * @param brushedSheath whether the cable jacket uses a metallic/braided brushed finish
 */
public record CableSpec(
        short paletteId,
        String id,
        StrandDomain domain,
        long capacityMbps,
        int jacketRgb,
        float radiusPx,
        boolean brushedSheath
) {
    public CableSpec {
        if (paletteId <= 0) {
            throw new IllegalArgumentException("paletteId must be > 0: " + paletteId);
        }
        Objects.requireNonNull(id, "id");
        if (id.isBlank()) {
            throw new IllegalArgumentException("id must not be blank");
        }
        Objects.requireNonNull(domain, "domain");
        if (capacityMbps < 0L) {
            throw new IllegalArgumentException("capacityMbps must be >= 0: " + capacityMbps);
        }
        if (!Float.isFinite(radiusPx) || radiusPx <= 0.0f) {
            throw new IllegalArgumentException("radiusPx must be finite and > 0: " + radiusPx);
        }
        jacketRgb = jacketRgb & 0xFFFFFF;
    }
}
