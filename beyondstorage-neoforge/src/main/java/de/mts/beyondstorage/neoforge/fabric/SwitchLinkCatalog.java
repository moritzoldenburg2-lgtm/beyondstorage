package de.mts.beyondstorage.neoforge.fabric;

import de.mts.beyondstorage.core.controlplane.PortMediaKind;
import de.mts.beyondstorage.core.fabric.LinkStandard;
import de.mts.beyondstorage.core.rack.column.RackColumnTopology;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Pure-Java (FML-free) catalog mapping Beyond Storage switch and router module IDs to
 * link-class Mbps, downlink/uplink port splits, media types, PoE budgets, backplane throughput,
 * and L3 routing specs.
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
     * Fantasy enterprise networking vendor brands used across the hardware catalog.
     */
    public enum SwitchBrand {
        LEGACY("Legacy"),
        GENERIC("Generic"),
        NETVEAR("NetVear"),
        UNIFLUX("UniFlux"),
        ARUBIX("Arubix"),
        HPEON("HPEon"),
        CISCORE("Ciscore"),
        ARISTIX("Aristix"),
        JUNIPEX("Junipex");

        private final String displayName;

        SwitchBrand(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return this.displayName;
        }
    }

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
            long l3ThroughputMbps,
            SwitchBrand brand,
            int rackUnits,
            PortMediaKind downlinkMedia,
            int downlinkMbps,
            PortMediaKind uplinkMedia,
            int uplinkMbps,
            long poeBudgetFePerTick
    ) {
        public SwitchLinkSpec {
            Objects.requireNonNull(itemPath, "itemPath");
            Objects.requireNonNull(brand, "brand");
            Objects.requireNonNull(downlinkMedia, "downlinkMedia");
            Objects.requireNonNull(uplinkMedia, "uplinkMedia");
        }

        /**
         * Backwards-compatible 9-argument constructor deriving brand, media, speeds, and PoE budget
         * matching legacy {@code DevicePortIntrospector} rules.
         */
        public SwitchLinkSpec(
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
            this(
                    itemPath,
                    tier,
                    classB,
                    isL3Router,
                    linkClassMbps,
                    downlinkPorts,
                    uplinkPorts,
                    backplaneMbps,
                    l3ThroughputMbps,
                    inferDefaultBrand(itemPath),
                    1,
                    inferDefaultDownlinkMedia(itemPath, tier, classB, isL3Router, linkClassMbps),
                    linkClassMbps,
                    inferDefaultUplinkMedia(itemPath, tier, classB, isL3Router, linkClassMbps),
                    linkClassMbps,
                    isDefaultCopperPoeSwitch(itemPath, tier, classB, isL3Router)
                            ? defaultPoeBudgetForTier(tier)
                            : 0L
            );
        }

        public int totalPorts() {
            return this.downlinkPorts + this.uplinkPorts;
        }

        public long uplinkCapacityMbps() {
            return (long) this.uplinkPorts * (long) Math.max(this.uplinkMbps, 0);
        }

        public int maxPortMbps() {
            return Math.max(this.downlinkMbps, Math.max(this.uplinkMbps, this.linkClassMbps));
        }

        public int primaryPortMbps() {
            if (!this.isL3Router && this.downlinkPorts > 0 && this.downlinkMbps > 0) {
                return this.downlinkMbps;
            }
            if (this.uplinkPorts > 0 && this.uplinkMbps > 0) {
                return this.uplinkMbps;
            }
            return this.linkClassMbps;
        }

        public String formatPortSplitSummary() {
            if (this.isL3Router) {
                int routedPorts = Math.max(2, totalPorts());
                int pMbps = this.uplinkMbps > 0
                        ? this.uplinkMbps
                        : (this.downlinkMbps > 0 ? this.downlinkMbps : this.linkClassMbps);
                PortMediaKind media = this.uplinkPorts > 0 ? this.uplinkMedia : this.downlinkMedia;
                return routedPorts + "x " + formatPortSpeed(pMbps) + " " + formatPortConnector(media, pMbps) + " Routed";
            }
            if (this.downlinkPorts > 0 && this.uplinkPorts > 0) {
                if (this.downlinkMbps != this.uplinkMbps || this.downlinkMedia != this.uplinkMedia) {
                    return this.downlinkPorts + "x " + formatPortSpeed(this.downlinkMbps) + " "
                            + formatPortConnector(this.downlinkMedia, this.downlinkMbps)
                            + " + " + this.uplinkPorts + "x " + formatPortSpeed(this.uplinkMbps) + " "
                            + formatPortConnector(this.uplinkMedia, this.uplinkMbps) + " Uplink";
                }
                return totalPorts() + "x " + formatPortSpeed(this.downlinkMbps) + " "
                        + formatPortConnector(this.downlinkMedia, this.downlinkMbps)
                        + " (" + this.downlinkPorts + " Access / " + this.uplinkPorts + " Uplink)";
            }
            if (this.downlinkPorts > 0) {
                return this.downlinkPorts + "x " + formatPortSpeed(this.downlinkMbps) + " "
                        + formatPortConnector(this.downlinkMedia, this.downlinkMbps);
            }
            if (this.uplinkPorts > 0) {
                return this.uplinkPorts + "x " + formatPortSpeed(this.uplinkMbps) + " "
                        + formatPortConnector(this.uplinkMedia, this.uplinkMbps) + " Uplink";
            }
            return totalPorts() + "x " + formatPortSpeed(this.linkClassMbps);
        }

        public boolean isPoeSwitch() {
            return this.poeBudgetFePerTick > 0L;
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

    public static String formatPortSpeed(long mbps) {
        if (mbps >= 1_000L && mbps % 1_000L == 0L) {
            return (mbps / 1_000L) + "G";
        }
        if (mbps >= 1_000L && mbps % 100L == 0L) {
            return (mbps / 1_000L) + "." + ((mbps % 1_000L) / 100L) + "G";
        }
        return mbps + "M";
    }

    public static String formatPortConnector(PortMediaKind media, long mbps) {
        if (media == null) {
            return "RJ45";
        }
        return switch (media) {
            case RJ45_COPPER -> "RJ45";
            case SFP_OPTICAL_OR_DAC -> {
                if (mbps <= 1_000L) {
                    yield "SFP";
                }
                if (mbps <= 10_000L) {
                    yield "SFP+";
                }
                yield "SFP28";
            }
            case QSFP_HIGH_SPEED -> {
                if (mbps <= 40_000L) {
                    yield "QSFP+";
                }
                if (mbps <= 100_000L) {
                    yield "QSFP28";
                }
                if (mbps <= 200_000L) {
                    yield "QSFP56";
                }
                if (mbps <= 400_000L) {
                    yield "QSFP-DD";
                }
                yield "OSFP";
            }
            case VIRTUAL_BACKPLANE -> "Backplane";
        };
    }

    private static SwitchBrand inferDefaultBrand(String itemPath) {
        String lower = itemPath == null ? "" : itemPath.toLowerCase(Locale.ROOT);
        if (lower.startsWith("switch_a_t") || lower.startsWith("switch_b_t") || "router_module".equals(lower)) {
            return SwitchBrand.LEGACY;
        }
        return SwitchBrand.GENERIC;
    }

    private static boolean isDefaultCopperPoeSwitch(String itemPath, int tier, boolean classB, boolean isL3Router) {
        if (isL3Router || classB) {
            return false;
        }
        String lower = itemPath == null ? "" : itemPath.toLowerCase(Locale.ROOT);
        if (lower.contains("rj45") || lower.startsWith("switch_acc_")) {
            return true;
        }
        return tier <= 2;
    }

    private static long defaultPoeBudgetForTier(int tier) {
        if (tier <= 1) {
            return 120L;
        }
        if (tier == 2) {
            return 240L;
        }
        if (tier == 3) {
            return 360L;
        }
        return 480L;
    }

    private static PortMediaKind inferMediaFromPathAndMbps(String lowerPath, long mbps) {
        if (lowerPath.contains("rj45") || mbps <= 2_500L) {
            return PortMediaKind.RJ45_COPPER;
        }
        if (lowerPath.contains("qsfp") || lowerPath.contains("osfp") || mbps >= 100_000L) {
            return PortMediaKind.QSFP_HIGH_SPEED;
        }
        return PortMediaKind.SFP_OPTICAL_OR_DAC;
    }

    private static PortMediaKind inferDefaultDownlinkMedia(
            String itemPath,
            int tier,
            boolean classB,
            boolean isL3Router,
            int linkClassMbps
    ) {
        String lower = itemPath == null ? "" : itemPath.toLowerCase(Locale.ROOT);
        if (isL3Router) {
            return inferMediaFromPathAndMbps(lower, linkClassMbps);
        }
        if (isDefaultCopperPoeSwitch(itemPath, tier, classB, false)) {
            return PortMediaKind.RJ45_COPPER;
        }
        return inferMediaFromPathAndMbps(lower, linkClassMbps);
    }

    private static PortMediaKind inferDefaultUplinkMedia(
            String itemPath,
            int tier,
            boolean classB,
            boolean isL3Router,
            int linkClassMbps
    ) {
        String lower = itemPath == null ? "" : itemPath.toLowerCase(Locale.ROOT);
        if (isL3Router) {
            return inferMediaFromPathAndMbps(lower, linkClassMbps);
        }
        if (linkClassMbps >= 100_000 || tier >= 4 || lower.contains("qsfp") || lower.contains("osfp")) {
            return PortMediaKind.QSFP_HIGH_SPEED;
        }
        if (tier <= 1 && isDefaultCopperPoeSwitch(itemPath, tier, classB, false)) {
            return PortMediaKind.RJ45_COPPER;
        }
        return PortMediaKind.SFP_OPTICAL_OR_DAC;
    }

    private static final Map<String, SwitchLinkSpec> BUILTIN_SPECS;
    private static volatile Map<String, SwitchLinkSpec> SPECS_BY_PATH;
    private static volatile Collection<SwitchLinkSpec> ALL_SPECS;
    private static volatile boolean catalogBootstrapped;

    static {
        Map<String, SwitchLinkSpec> map = new LinkedHashMap<>();
        for (int i = 0; i < 6; i++) {
            int tier = i + 1;
            int mbps = TIER_LINK_CLASS_MBPS[i];
            int upMbps = TIER_LINK_CLASS_MBPS[Math.min(i + 1, 5)];

            PortMediaKind aDownMedia = (tier <= 2)
                    ? PortMediaKind.RJ45_COPPER
                    : (tier == 3 ? PortMediaKind.SFP_OPTICAL_OR_DAC : PortMediaKind.QSFP_HIGH_SPEED);
            PortMediaKind bDownMedia = (tier == 1)
                    ? PortMediaKind.RJ45_COPPER
                    : (tier <= 3 ? PortMediaKind.SFP_OPTICAL_OR_DAC : PortMediaKind.QSFP_HIGH_SPEED);
            PortMediaKind upMedia = (upMbps >= 100_000)
                    ? PortMediaKind.QSFP_HIGH_SPEED
                    : PortMediaKind.SFP_OPTICAL_OR_DAC;

            int aTotal = SWITCH_A_TOTAL_PORTS[i];
            int aUp = SWITCH_A_UPLINK_PORTS[i];
            int aDown = aTotal - aUp;
            long aBackplane = (long) aDown * (long) mbps + (long) aUp * (long) upMbps;
            long aPoe = (tier <= 2) ? defaultPoeBudgetForTier(tier) : 0L;
            String aPath = "switch_a_t" + tier;
            map.put(aPath, new SwitchLinkSpec(
                    aPath,
                    tier,
                    false,
                    false,
                    mbps,
                    aDown,
                    aUp,
                    aBackplane,
                    0L,
                    SwitchBrand.LEGACY,
                    1,
                    aDownMedia,
                    mbps,
                    upMedia,
                    upMbps,
                    aPoe
            ));

            int bTotal = SWITCH_B_TOTAL_PORTS[i];
            int bUp = SWITCH_B_UPLINK_PORTS[i];
            int bDown = bTotal - bUp;
            long bBackplane = (long) bDown * (long) mbps + (long) bUp * (long) upMbps;
            bBackplane *= (tier < 6) ? 3L : SWITCH_B_BACKPLANE_FACTOR;
            String bPath = "switch_b_t" + tier;
            map.put(bPath, new SwitchLinkSpec(
                    bPath,
                    tier,
                    true,
                    false,
                    mbps,
                    bDown,
                    bUp,
                    bBackplane,
                    0L,
                    SwitchBrand.LEGACY,
                    1,
                    bDownMedia,
                    mbps,
                    upMedia,
                    upMbps,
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

        BUILTIN_SPECS = Collections.unmodifiableMap(new LinkedHashMap<>(map));
        SPECS_BY_PATH = BUILTIN_SPECS;
        ALL_SPECS = Collections.unmodifiableCollection(BUILTIN_SPECS.values());
    }

    private SwitchLinkCatalog() {
    }

    /**
     * Registers an additional switch or router specification idempotently.
     * Existing built-in specifications (the 13 core modules) are always preserved unchanged.
     */
    public static synchronized void registerSpec(SwitchLinkSpec spec) {
        Objects.requireNonNull(spec, "spec");
        String path = stripNamespace(spec.itemPath());
        if (path == null || path.isEmpty()) {
            throw new IllegalArgumentException("SwitchLinkSpec itemPath must not be blank");
        }
        if (BUILTIN_SPECS.containsKey(path)) {
            return;
        }
        SwitchLinkSpec normalized = path.equals(spec.itemPath())
                ? spec
                : new SwitchLinkSpec(
                        path,
                        spec.tier(),
                        spec.classB(),
                        spec.isL3Router(),
                        spec.linkClassMbps(),
                        spec.downlinkPorts(),
                        spec.uplinkPorts(),
                        spec.backplaneMbps(),
                        spec.l3ThroughputMbps(),
                        spec.brand(),
                        spec.rackUnits(),
                        spec.downlinkMedia(),
                        spec.downlinkMbps(),
                        spec.uplinkMedia(),
                        spec.uplinkMbps(),
                        spec.poeBudgetFePerTick()
                );
        Map<String, SwitchLinkSpec> current = SPECS_BY_PATH;
        if (normalized.equals(current.get(path))) {
            return;
        }
        Map<String, SwitchLinkSpec> next = new LinkedHashMap<>(current);
        next.put(path, normalized);
        Map<String, SwitchLinkSpec> unmod = Collections.unmodifiableMap(next);
        SPECS_BY_PATH = unmod;
        ALL_SPECS = Collections.unmodifiableCollection(unmod.values());
    }

    /**
     * Registers a batch of additional switch or router specifications idempotently.
     * Existing built-in specifications (the 13 core modules) are always preserved unchanged.
     */
    public static synchronized void registerSpecs(Collection<SwitchLinkSpec> specs) {
        Objects.requireNonNull(specs, "specs");
        if (specs.isEmpty()) {
            return;
        }
        Map<String, SwitchLinkSpec> current = SPECS_BY_PATH;
        Map<String, SwitchLinkSpec> next = null;
        for (SwitchLinkSpec spec : specs) {
            if (spec == null) {
                continue;
            }
            String path = stripNamespace(spec.itemPath());
            if (path == null || path.isEmpty() || BUILTIN_SPECS.containsKey(path)) {
                continue;
            }
            SwitchLinkSpec normalized = path.equals(spec.itemPath())
                    ? spec
                    : new SwitchLinkSpec(
                            path,
                            spec.tier(),
                            spec.classB(),
                            spec.isL3Router(),
                            spec.linkClassMbps(),
                            spec.downlinkPorts(),
                            spec.uplinkPorts(),
                            spec.backplaneMbps(),
                            spec.l3ThroughputMbps(),
                            spec.brand(),
                            spec.rackUnits(),
                            spec.downlinkMedia(),
                            spec.downlinkMbps(),
                            spec.uplinkMedia(),
                            spec.uplinkMbps(),
                            spec.poeBudgetFePerTick()
                    );
            Map<String, SwitchLinkSpec> checkMap = (next != null) ? next : current;
            if (normalized.equals(checkMap.get(path))) {
                continue;
            }
            if (next == null) {
                next = new LinkedHashMap<>(current);
            }
            next.put(path, normalized);
        }
        if (next != null) {
            Map<String, SwitchLinkSpec> unmod = Collections.unmodifiableMap(next);
            SPECS_BY_PATH = unmod;
            ALL_SPECS = Collections.unmodifiableCollection(unmod.values());
        }
    }

    /**
     * Looks up a spec by either item path ({@code "switch_a_t4"}) or namespaced ID
     * ({@code "beyondstorage:switch_a_t4"}). Returns {@code null} if not a switch/router module.
     * Also recognizes unregistered {@code router_core_*}, {@code switch_acc_*}, {@code switch_leaf_*},
     * and {@code switch_spine_*} prefixes as valid catalog families.
     */
    public static @Nullable SwitchLinkSpec lookup(@Nullable String itemIdOrPath) {
        String path = stripNamespace(itemIdOrPath);
        if (path == null || path.isEmpty()) {
            return null;
        }
        SwitchLinkSpec registered = SPECS_BY_PATH.get(path);
        if (registered != null) {
            return registered;
        }
        if (!catalogBootstrapped) {
            catalogBootstrapped = true;
            de.mts.beyondstorage.neoforge.catalog.MasterHardwareCatalog.allSwitchLinkSpecs();
            registered = SPECS_BY_PATH.get(path);
            if (registered != null) {
                return registered;
            }
        }
        return inferSpecFromPath(path);
    }

    private static @Nullable String stripNamespace(@Nullable String itemIdOrPath) {
        if (itemIdOrPath == null || itemIdOrPath.isEmpty()) {
            return null;
        }
        int colon = itemIdOrPath.indexOf(':');
        if (colon >= 0) {
            String namespace = itemIdOrPath.substring(0, colon);
            if (!"beyondstorage".equals(namespace)) {
                return null;
            }
            return itemIdOrPath.substring(colon + 1);
        }
        return itemIdOrPath;
    }

    private static @Nullable SwitchLinkSpec inferSpecFromPath(String path) {
        if (path.startsWith("router_core_")) {
            int tier = inferTier(path, 4);
            int mbps = linkClassMbpsForTier(tier);
            int ports = inferRouterPortCount(path, 8);
            long totalMbps = (long) ports * (long) mbps;
            return new SwitchLinkSpec(path, tier, false, true, mbps, 0, ports, totalMbps, totalMbps);
        }
        if (path.startsWith("switch_acc_")) {
            int tier = inferTier(path, 1);
            int mbps = linkClassMbpsForTier(tier);
            int total = SWITCH_A_TOTAL_PORTS[tier - 1];
            int up = SWITCH_A_UPLINK_PORTS[tier - 1];
            return new SwitchLinkSpec(path, tier, false, false, mbps, total - up, up, (long) total * mbps, 0L);
        }
        if (path.startsWith("switch_leaf_")) {
            int tier = inferTier(path, 4);
            int mbps = linkClassMbpsForTier(tier);
            int total = SWITCH_A_TOTAL_PORTS[tier - 1];
            int up = SWITCH_A_UPLINK_PORTS[tier - 1];
            return new SwitchLinkSpec(path, tier, false, false, mbps, total - up, up, (long) total * mbps, 0L);
        }
        if (path.startsWith("switch_spine_")) {
            int tier = inferTier(path, 5);
            int mbps = linkClassMbpsForTier(tier);
            int total = SWITCH_B_TOTAL_PORTS[tier - 1];
            int up = SWITCH_B_UPLINK_PORTS[tier - 1];
            return new SwitchLinkSpec(path, tier, true, false, mbps, total - up, up,
                    (long) total * mbps * SWITCH_B_BACKPLANE_FACTOR, 0L);
        }
        return null;
    }

    private static int inferTier(String path, int defaultTier) {
        for (int t = 1; t <= 6; t++) {
            String marker = "_t" + t;
            int idx = path.indexOf(marker);
            if (idx >= 0) {
                int end = idx + marker.length();
                if (end == path.length() || path.charAt(end) == '_') {
                    return t;
                }
            }
        }
        if (path.contains("800g")) {
            return 6;
        }
        if (path.contains("400g")) {
            return 5;
        }
        if (path.contains("100g")) {
            return 4;
        }
        if (path.contains("25g")) {
            return 3;
        }
        if (path.contains("10g")) {
            return 2;
        }
        if (path.contains("1g")) {
            return 1;
        }
        return defaultTier;
    }

    private static int inferRouterPortCount(String path, int defaultPorts) {
        if (path.contains("_16p_")) {
            return 16;
        }
        if (path.contains("_8p_")) {
            return 8;
        }
        if (path.contains("_4p_")) {
            return 4;
        }
        if (path.contains("_32p_")) {
            return 32;
        }
        if (path.contains("_2p_")) {
            return 2;
        }
        return defaultPorts;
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
