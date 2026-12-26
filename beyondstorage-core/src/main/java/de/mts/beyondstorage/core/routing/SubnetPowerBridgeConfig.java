package de.mts.beyondstorage.core.routing;

/**
 * Configuration for energy passthrough across a VLAN / subnet boundary without opening storage,
 * visibility, or crafting ACL permissions.
 */
public record SubnetPowerBridgeConfig(
        boolean enabled,
        int sourceVlanId,
        int targetVlanId,
        long maxTransferFePerTick
) {
    public static final SubnetPowerBridgeConfig DISABLED = new SubnetPowerBridgeConfig(false, 1, 2, 0L);

    public SubnetPowerBridgeConfig {
        RouterAclRule.validateVlanId("sourceVlanId", sourceVlanId);
        RouterAclRule.validateVlanId("targetVlanId", targetVlanId);
        if (maxTransferFePerTick < 0L) {
            throw new IllegalArgumentException("maxTransferFePerTick must be >= 0, got " + maxTransferFePerTick);
        }
    }

    public boolean isActive() {
        return this.enabled
                && this.maxTransferFePerTick > 0L
                && this.sourceVlanId > 0
                && this.targetVlanId > 0
                && this.sourceVlanId != this.targetVlanId;
    }
}
