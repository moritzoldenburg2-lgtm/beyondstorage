package de.mts.beyondstorage.core.controlplane;

import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.core.cabling.StrandDomain;

/**
 * Pure Layer 1 speed, media, and PoE negotiation helper.
 */
public final class PortNegotiator {
    /**
     * Synthetic cable specification ID used for short intra-rack copper patch leads.
     */
    public static final String CABLE_RACK_PATCH_COPPER = "rack_patch_copper";

    /**
     * Maximum nominal bandwidth for intra-rack copper patch leads (25 Gbps).
     */
    public static final long RACK_PATCH_COPPER_MAX_MBPS = 25_000L;

    private PortNegotiator() {
    }

    /**
     * Computes the negotiated link speed as the minimum of both port maximums and {@code cableMaxMbps}.
     * Returns {@code 0} if either port is {@code null} or {@code cableMaxMbps <= 0}.
     */
    public static long negotiateMbps(DevicePortDescriptor a, DevicePortDescriptor b, long cableMaxMbps) {
        if (a == null || b == null || cableMaxMbps <= 0L) {
            return 0L;
        }
        long min = Math.min(a.maxMbps(), Math.min(b.maxMbps(), cableMaxMbps));
        return Math.max(0L, min);
    }

    /**
     * Returns {@code true} for twisted-pair copper cables capable of carrying PoE
     * ({@code cat_6a_10g}, {@code cat_7_25g}, and {@code rack_patch_copper}), and {@code false}
     * for optical fiber, DAC twinax, and power cables.
     */
    public static boolean isCopperCable(String cableSpecId) {
        if (cableSpecId == null || cableSpecId.isEmpty()) {
            return false;
        }
        if (cableSpecId.equals("cat_6a_10g")
                || cableSpecId.equals("cat_7_25g")
                || cableSpecId.equals(CABLE_RACK_PATCH_COPPER)) {
            return true;
        }
        if (cableSpecId.startsWith("fiber_")
                || cableSpecId.startsWith("mpo_")
                || cableSpecId.startsWith("osfp_")
                || cableSpecId.startsWith("dac_")
                || cableSpecId.startsWith("power_cable_")) {
            return false;
        }
        CableSpec spec = CablePalette.byId(cableSpecId);
        return spec != null && spec.domain() == StrandDomain.DATA_COPPER;
    }

    /**
     * Returns {@code true} only when both endpoints are PoE-capable copper RJ45 ports with PoE enabled,
     * linked by a copper twisted-pair cable.
     */
    public static boolean canCarryPoe(
            DevicePortDescriptor a,
            DevicePortDescriptor b,
            String cableSpecId,
            boolean portAPoeEnabled,
            boolean portBPoeEnabled
    ) {
        if (a == null || b == null) {
            return false;
        }
        if (!portAPoeEnabled || !portBPoeEnabled) {
            return false;
        }
        if (!a.poeCapable() || !b.poeCapable()) {
            return false;
        }
        if (!a.mediaKind().isCopperPoeCapable() || !b.mediaKind().isCopperPoeCapable()) {
            return false;
        }
        return isCopperCable(cableSpecId);
    }
}
