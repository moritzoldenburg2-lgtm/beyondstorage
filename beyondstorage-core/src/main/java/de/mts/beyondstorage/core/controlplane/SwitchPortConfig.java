package de.mts.beyondstorage.core.controlplane;

import java.util.Arrays;
import java.util.Objects;

/**
 * Per-port Layer 2 switching, VLAN membership, LAG, and PoE configuration.
 */
public record SwitchPortConfig(
        int portIndex,
        boolean adminEnabled,
        SwitchPortMode mode,
        int nativeOrAccessVlan,
        long[] allowedVlanBitset,
        int lagGroupId,
        boolean poeEnabled
) {
    public SwitchPortConfig {
        if (portIndex < 0) {
            throw new IllegalArgumentException("portIndex must be >= 0: " + portIndex);
        }
        Objects.requireNonNull(mode, "mode");
        if (!VlanBitset.isValidVlan(nativeOrAccessVlan)) {
            throw new IllegalArgumentException(
                    "nativeOrAccessVlan must be in 1..4094: " + nativeOrAccessVlan);
        }
        if (lagGroupId < 0) {
            throw new IllegalArgumentException("lagGroupId must be >= 0: " + lagGroupId);
        }
        if (allowedVlanBitset == null && mode == SwitchPortMode.ACCESS) {
            allowedVlanBitset = VlanBitset.singleVlan(nativeOrAccessVlan);
        } else {
            allowedVlanBitset = VlanBitset.cloneOrAll(allowedVlanBitset);
        }
    }

    /**
     * Creates an administratively enabled access port assigned to {@code vlanId}.
     */
    public static SwitchPortConfig defaultAccess(int portIndex, int vlanId, boolean poeEnabled) {
        return new SwitchPortConfig(
                portIndex,
                true,
                SwitchPortMode.ACCESS,
                vlanId,
                VlanBitset.singleVlan(vlanId),
                0,
                poeEnabled
        );
    }

    /**
     * Creates an administratively enabled trunk port with the given {@code nativeVlan}.
     * When {@code allowAllVlans} is {@code true}, all valid VLANs {@code 1..4094} are allowed.
     * Otherwise {@code allowedBitset} is defensively cloned (or treated as empty if {@code null}).
     */
    public static SwitchPortConfig defaultTrunk(
            int portIndex,
            int nativeVlan,
            boolean allowAllVlans,
            long[] allowedBitset
    ) {
        long[] effectiveBits = allowAllVlans
                ? VlanBitset.allVlans()
                : (allowedBitset == null ? new long[VlanBitset.ARRAY_LENGTH] : VlanBitset.cloneOrAll(allowedBitset));
        return new SwitchPortConfig(
                portIndex,
                true,
                SwitchPortMode.TRUNK,
                nativeVlan,
                effectiveBits,
                0,
                false
        );
    }

    /**
     * Zero-allocation check whether this port currently forwards traffic for {@code vlanId}.
     */
    public boolean allowsVlan(int vlanId) {
        if (!adminEnabled || !VlanBitset.isValidVlan(vlanId)) {
            return false;
        }
        if (mode == SwitchPortMode.ACCESS) {
            return vlanId == nativeOrAccessVlan;
        }
        return VlanBitset.contains(allowedVlanBitset, vlanId);
    }

    /**
     * Zero-allocation compatibility check for aggregating this port with {@code other} into the same LAG/LACP bundle.
     */
    public boolean isCompatibleLagMember(SwitchPortConfig other, long thisMbps, long otherMbps) {
        if (other == null) {
            return false;
        }
        if (!this.adminEnabled || !other.adminEnabled) {
            return false;
        }
        if (this.lagGroupId <= 0 || this.lagGroupId != other.lagGroupId) {
            return false;
        }
        if (thisMbps <= 0L || thisMbps != otherMbps) {
            return false;
        }
        if (this.mode != other.mode || this.nativeOrAccessVlan != other.nativeOrAccessVlan) {
            return false;
        }
        if (this.mode == SwitchPortMode.TRUNK) {
            return Arrays.equals(this.allowedVlanBitset, other.allowedVlanBitset);
        }
        return true;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof SwitchPortConfig that)) {
            return false;
        }
        return portIndex == that.portIndex
                && adminEnabled == that.adminEnabled
                && nativeOrAccessVlan == that.nativeOrAccessVlan
                && lagGroupId == that.lagGroupId
                && poeEnabled == that.poeEnabled
                && mode == that.mode
                && Arrays.equals(allowedVlanBitset, that.allowedVlanBitset);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(portIndex, adminEnabled, mode, nativeOrAccessVlan, lagGroupId, poeEnabled);
        result = 31 * result + Arrays.hashCode(allowedVlanBitset);
        return result;
    }

    @Override
    public String toString() {
        return "SwitchPortConfig[portIndex=" + portIndex
                + ", adminEnabled=" + adminEnabled
                + ", mode=" + mode
                + ", nativeOrAccessVlan=" + nativeOrAccessVlan
                + ", lagGroupId=" + lagGroupId
                + ", poeEnabled=" + poeEnabled
                + ']';
    }
}
