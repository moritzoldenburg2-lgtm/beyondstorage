package de.mts.beyondstorage.core.routing;

import java.util.ArrayList;
import java.util.List;

/**
 * Immutable L3 inter-VLAN / subnet ACL rule evaluated in ascending {@code (priority, ruleId)} order
 * (First-Match-Wins).
 *
 * <p>{@code sourceVlanId} and {@code targetVlanId} accept {@code 0} (ANY) or {@code 1..4094}.
 * {@code bandwidthCapMbps == 0} means unlimited (clamped only by the router's {@code l3RoutingMbps}
 * and physical fabric capacity).</p>
 */
public record RouterAclRule(
        int ruleId,
        int priority,
        boolean enabled,
        int sourceVlanId,
        int targetVlanId,
        int permissionMask,
        AclFilterMode filterMode,
        List<String> itemFilterIds,
        long bandwidthCapMbps
) {
    public static final int VLAN_ANY = 0;
    public static final int MIN_VLAN_ID = 1;
    public static final int MAX_VLAN_ID = 4094;

    public RouterAclRule {
        validateVlanId("sourceVlanId", sourceVlanId);
        validateVlanId("targetVlanId", targetVlanId);
        if (bandwidthCapMbps < 0L) {
            throw new IllegalArgumentException("bandwidthCapMbps must be >= 0, got " + bandwidthCapMbps);
        }
        permissionMask = permissionMask & RoutePermissions.ALL;
        filterMode = (filterMode == null) ? AclFilterMode.ALLOW_ALL : filterMode;
        if (itemFilterIds == null || itemFilterIds.isEmpty()) {
            itemFilterIds = List.of();
        } else {
            List<String> cleaned = new ArrayList<>(itemFilterIds.size());
            for (int i = 0; i < itemFilterIds.size(); i++) {
                String raw = itemFilterIds.get(i);
                if (raw != null) {
                    String trimmed = raw.trim();
                    if (!trimmed.isEmpty()) {
                        cleaned.add(trimmed);
                    }
                }
            }
            itemFilterIds = List.copyOf(cleaned);
        }
    }

    public static void validateVlanId(String fieldName, int vlanId) {
        if (vlanId < VLAN_ANY || vlanId > MAX_VLAN_ID) {
            throw new IllegalArgumentException(fieldName + " must be in 0..4094, got " + vlanId);
        }
    }

    public boolean matchesDirection(int srcVlan, int dstVlan) {
        return (this.sourceVlanId == VLAN_ANY || this.sourceVlanId == srcVlan)
                && (this.targetVlanId == VLAN_ANY || this.targetVlanId == dstVlan);
    }

    public RouterAclRule withEnabled(boolean nextEnabled) {
        return new RouterAclRule(
                this.ruleId,
                this.priority,
                nextEnabled,
                this.sourceVlanId,
                this.targetVlanId,
                this.permissionMask,
                this.filterMode,
                this.itemFilterIds,
                this.bandwidthCapMbps
        );
    }

    public RouterAclRule withPriority(int nextPriority) {
        return new RouterAclRule(
                this.ruleId,
                nextPriority,
                this.enabled,
                this.sourceVlanId,
                this.targetVlanId,
                this.permissionMask,
                this.filterMode,
                this.itemFilterIds,
                this.bandwidthCapMbps
        );
    }

    public RouterAclRule withRuleId(int nextRuleId) {
        return new RouterAclRule(
                nextRuleId,
                this.priority,
                this.enabled,
                this.sourceVlanId,
                this.targetVlanId,
                this.permissionMask,
                this.filterMode,
                this.itemFilterIds,
                this.bandwidthCapMbps
        );
    }
}
