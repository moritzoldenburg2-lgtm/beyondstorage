package de.mts.beyondstorage.neoforge.cabling;

import de.mts.beyondstorage.core.cabling.CableSpec;

import java.util.Objects;

/**
 * Pure-Java rendering parameters mapped 1:1 from {@link CableSpec}.
 *
 * @param jacketRgb     24-bit RGB jacket color ({@code 0xRRGGBB})
 * @param radiusPx      strand outer radius in block pixels ({@code 1/16} block units)
 * @param brushedSheath whether the cable jacket uses a metallic/braided brushed finish
 */
public record CableVisualProfile(int jacketRgb, float radiusPx, boolean brushedSheath) {
    public CableVisualProfile {
        jacketRgb = jacketRgb & 0xFFFFFF;
        if (!Float.isFinite(radiusPx) || radiusPx <= 0.0f) {
            throw new IllegalArgumentException("radiusPx must be finite and > 0: " + radiusPx);
        }
    }

    public static CableVisualProfile fromSpec(CableSpec spec) {
        Objects.requireNonNull(spec, "spec");
        return new CableVisualProfile(spec.jacketRgb(), spec.radiusPx(), spec.brushedSheath());
    }
}
