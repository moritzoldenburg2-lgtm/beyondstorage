package de.mts.beyondstorage.neoforge.fabric;

import de.mts.beyondstorage.core.fabric.LinkStandard;
import de.mts.beyondstorage.core.rack.column.RackColumnTopology;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure-Java (FML-free) catalog mapping Beyond Storage switch and router module IDs to
 * link-class Mbps, downlink/uplink port splits, backplane throughput, and L3 routing specs.
 *
 * <p>Total port counts match {@code ModDatapackEntries}:
 * Class A ({@code switch_a_t1..t6}): {@code 12, 24, 36, 48, 64, 96};
 * Class B ({@code switch_b_t1..t6}): {@code 4, 6, 8, 12, 16, 24}.</p>
 */
public final class SwitchLinkCatalog {
    public static final int DEFAULT_ROUTER_THROUGHPUT_MBPS = (int) LinkStandard.LINK_100G.mbps();

    private static final int[] TIER_LINK_CLASS_MBPS = {
            (int) LinkStandard.LINK_1G.mbps(),
            (int) LinkStandard.LINK_10G.mbps(),
            (int) LinkStandard.LINK_25G.mbps(),
            (int) LinkStandard.LINK_100G.mbps(),
            (int) LinkStandard.LINK_400G.mbps(),
            (int) LinkStandard.LINK_800G.mbps()
    };

    // Total ports match ModDatapackEntries verbatim.
    private static final int[] SWITCH_A_TOTAL_PORTS = {12, 24, 36, 48, 64, 96};
    private static final int[] SWITCH_A_UPLINK_PORTS = {2, 2, 4, 4, 4, 8};

    private static final int[] SWITCH_B_TOTAL_PORTS = {4, 6, 8, 12, 16, 24};
    private static final int[] SWITCH_B_UPLINK_PORTS = {3, 4, 6, 8, 12, 16};

    private static final long SWITCH_B_BACKPLANE_FACTOR = 5L;

    /**
     * Static link-layer capability specification for a switch or router rack module.
     */
    public record SwitchLinkSpec(
            String itemPath,
            int tier,
            boolean classB,
            boolean isL3Router,
            int linkClassMbps,
            int downlinkPorts,
            int uplinkPorts,
            long backplaneMbps,
            long l3ThroughputMbps
    ) {
        public int totalPorts() {
            return this.downlinkPorts + this.uplinkPorts;
        }

        public long uplinkCapacityMbps() {
            return (long) this.uplinkPorts * (long) this.linkClassMbps;
        }

        public RackColumnTopology.SwitchCandidate toCandidate(int unitIndex) {
            return new RackColumnTopology.SwitchCandidate(
                    unitIndex,
                    this.linkClassMbps,
                    this.downlinkPorts,
                    this.uplinkPorts,
                    this.isL3Router
            );
        }
    }

    private static final Map<String, SwitchLinkSpec> SPECS_BY_PATH;
    private static final Collection<SwitchLinkSpec> ALL_SPECS;

    static {
        Map<String, SwitchLinkSpec> map = new LinkedHashMap<>();
        for (int i = 0; i < 6; i++) {
            int tier = i + 1;
            int mbps = TIER_LINK_CLASS_MBPS[i];

            int aTotal = SWITCH_A_TOTAL_PORTS[i];
            int aUp = SWITCH_A_UPLINK_PORTS[i];
            int aDown = aTotal - aUp;
            String aPath = "switch_a_t" + tier;
            map.put(aPath, new SwitchLinkSpec(
                    aPath,
                    tier,
                    false,
                    false,
                    mbps,
                    aDown,
                    aUp,
                    (long) aTotal * (long) mbps,
                    0L
            ));

            int bTotal = SWITCH_B_TOTAL_PORTS[i];
            int bUp = SWITCH_B_UPLINK_PORTS[i];
            int bDown = bTotal - bUp;
            String bPath = "switch_b_t" + tier;
            map.put(bPath, new SwitchLinkSpec(
                    bPath,
                    tier,
                    true,
                    false,
                    mbps,
                    bDown,
                    bUp,
                    (long) bTotal * (long) mbps * SWITCH_B_BACKPLANE_FACTOR,
                    0L
            ));
        }

        map.put("router_module", new SwitchLinkSpec(
                "router_module",
                0,
                false,
                true,
                DEFAULT_ROUTER_THROUGHPUT_MBPS,
                0,
                0,
                DEFAULT_ROUTER_THROUGHPUT_MBPS,
                DEFAULT_ROUTER_THROUGHPUT_MBPS
        ));

        SPECS_BY_PATH = Collections.unmodifiableMap(map);
        ALL_SPECS = Collections.unmodifiableCollection(map.values());
    }

    private SwitchLinkCatalog() {
    }

    /**
     * Looks up a spec by either item path ({@code "switch_a_t4"}) or namespaced ID
     * ({@code "beyondstorage:switch_a_t4"}). Returns {@code null} if not a switch/router module.
     */
    public static @Nullable SwitchLinkSpec lookup(@Nullable String itemIdOrPath) {
        if (itemIdOrPath == null || itemIdOrPath.isEmpty()) {
            return null;
        }
        int colon = itemIdOrPath.indexOf(':');
        if (colon >= 0) {
            String namespace = itemIdOrPath.substring(0, colon);
            if (!"beyondstorage".equals(namespace)) {
                return null;
            }
            return SPECS_BY_PATH.get(itemIdOrPath.substring(colon + 1));
        }
        return SPECS_BY_PATH.get(itemIdOrPath);
    }

    public static boolean isSwitch(@Nullable String itemIdOrPath) {
        SwitchLinkSpec spec = lookup(itemIdOrPath);
        return spec != null && !spec.isL3Router();
    }

    public static boolean isRouter(@Nullable String itemIdOrPath) {
        SwitchLinkSpec spec = lookup(itemIdOrPath);
        return spec != null && spec.isL3Router();
    }

    public static boolean isSwitchOrRouter(@Nullable String itemIdOrPath) {
        return lookup(itemIdOrPath) != null;
    }

    public static int linkClassMbpsForTier(int tier) {
        if (tier < 1 || tier > TIER_LINK_CLASS_MBPS.length) {
            throw new IllegalArgumentException("Switch tier must be in 1..6: " + tier);
        }
        return TIER_LINK_CLASS_MBPS[tier - 1];
    }

    /**
     * Returns an L3 router spec scaled to at least {@code DEFAULT_ROUTER_THROUGHPUT_MBPS} or the
     * supplied tier Mbps when higher.
     */
    public static SwitchLinkSpec routerSpecForThroughput(int throughputMbps) {
        int effective = Math.max(DEFAULT_ROUTER_THROUGHPUT_MBPS, throughputMbps);
        return new SwitchLinkSpec(
                "router_module",
                0,
                false,
                true,
                effective,
                0,
                0,
                effective,
                effective
        );
    }

    public static Collection<SwitchLinkSpec> allSpecs() {
        return ALL_SPECS;
    }
}
