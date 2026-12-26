package de.mts.beyondstorage.neoforge.crafting;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.fabric.LinkStandard;
import de.mts.beyondstorage.core.network.BandwidthPool;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.network.RouterCycleGuard;
import de.mts.beyondstorage.core.network.RouterLink;
import de.mts.beyondstorage.core.network.RouterPermission;
import de.mts.beyondstorage.core.network.RouterRuleSet;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.routing.CompiledAclSnapshot;
import de.mts.beyondstorage.core.routing.RoutePermissions;
import de.mts.beyondstorage.core.storage.StoragePool;
import de.mts.beyondstorage.neoforge.routing.RouterAclService;
import de.mts.beyondstorage.neoforge.routing.RouterSlotConfig;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.LongFunction;
import java.util.function.LongToIntFunction;

/**
 * Enforces directional subnet router permissions, L3 ACL rules, cycle prevention, hop limits,
 * and symmetric bandwidth accounting for cross-subnet visibility, resource transfers, and
 * autocrafting requests.
 *
 * <p>Directionality conventions match {@code BeyondStorageRuntimeManager} and {@code RouterConfigScreen}:
 * <ul>
 *   <li>{@code MAIN -> SUB} is governed by {@link RouterLink#getInboundRules()}.</li>
 *   <li>{@code SUB -> MAIN} is governed by {@link RouterLink#getOutboundRules()}.</li>
 * </ul>
 * When a router has an active L3 {@link RouterSlotConfig} attached via {@link #withRouterAclService},
 * its compiled {@link CompiledAclSnapshot} takes precedence (enforcing {@code VIEW_STOCK},
 * {@code ITEM_PULL}, {@code ITEM_PUSH}, {@code CRAFT_REQUEST}, {@code CRAFT_PROVIDE}, and
 * per-route bandwidth caps).</p>
 */
public final class SubnetAccessService {
    private final LongFunction<@Nullable NetworkState> networkLookup;
    private final Collection<RouterLink> links;
    private final RouterCycleGuard cycleGuard;
    private final @Nullable RouterAclService routerAclService;
    private final @Nullable LongToIntFunction networkVlanResolver;

    public SubnetAccessService(Map<Long, NetworkState> networks, Collection<RouterLink> links) {
        this(Objects.requireNonNull(networks, "networks")::get, links, new RouterCycleGuard(), null, null);
    }

    public SubnetAccessService(
            Map<Long, NetworkState> networks,
            Collection<RouterLink> links,
            RouterCycleGuard cycleGuard
    ) {
        this(Objects.requireNonNull(networks, "networks")::get, links, cycleGuard, null, null);
    }

    public SubnetAccessService(
            LongFunction<@Nullable NetworkState> networkLookup,
            Collection<RouterLink> links,
            RouterCycleGuard cycleGuard
    ) {
        this(networkLookup, links, cycleGuard, null, null);
    }

    public SubnetAccessService(
            LongFunction<@Nullable NetworkState> networkLookup,
            Collection<RouterLink> links,
            RouterCycleGuard cycleGuard,
            @Nullable RouterAclService routerAclService,
            @Nullable LongToIntFunction networkVlanResolver
    ) {
        this.networkLookup = Objects.requireNonNull(networkLookup, "networkLookup");
        this.links = Objects.requireNonNull(links, "links");
        this.cycleGuard = Objects.requireNonNull(cycleGuard, "cycleGuard");
        this.routerAclService = routerAclService;
        this.networkVlanResolver = networkVlanResolver;
    }

    public SubnetAccessService withRouterAclService(
            @Nullable RouterAclService aclService,
            @Nullable LongToIntFunction vlanResolver
    ) {
        return new SubnetAccessService(this.networkLookup, this.links, this.cycleGuard, aclService, vlanResolver);
    }

    private boolean hasActiveL3Acl(RouterLink link) {
        if (this.routerAclService == null || link == null) {
            return false;
        }
        RouterSlotConfig cfg = this.routerAclService.getConfig(link.getRouterId());
        return !cfg.rules().isEmpty();
    }

    private int resolveVlanForNetwork(long networkId, RouterLink link) {
        if (this.networkVlanResolver != null) {
            int resolved = this.networkVlanResolver.applyAsInt(networkId);
            if (resolved >= 1 && resolved <= 4094) {
                return resolved;
            }
        }
        return (networkId == link.getMainNetworkId()) ? 1 : (int) ((Math.abs(networkId) % 4093L) + 2L);
    }

    private boolean isL3Permitted(RouterLink link, long fromNetId, long toNetId, long resourceKey, int permBit) {
        if (this.routerAclService == null) {
            return false;
        }
        int srcVlan = resolveVlanForNetwork(fromNetId, link);
        int dstVlan = resolveVlanForNetwork(toNetId, link);
        int keyIdx = CompiledAclSnapshot.keyIndexOf(resourceKey);
        CompiledAclSnapshot acl = this.routerAclService.getCompiledSnapshot(link.getRouterId());
        boolean ok = acl.hasPermission(srcVlan, dstVlan, keyIdx, permBit);
        RouterAclService.RouterTelemetry tel = this.routerAclService.getTelemetry(link.getRouterId());
        if (ok) {
            tel.recordRoutedOk();
        } else {
            tel.recordAclDenied();
        }
        return ok;
    }

    private long resolveL3RouteCapSubUnits(RouterLink link, long fromNetId, long toNetId, long defaultRemainingSubUnits) {
        if (this.routerAclService == null || !hasActiveL3Acl(link)) {
            return defaultRemainingSubUnits;
        }
        int srcVlan = resolveVlanForNetwork(fromNetId, link);
        int dstVlan = resolveVlanForNetwork(toNetId, link);
        long capMbps = this.routerAclService.getCompiledSnapshot(link.getRouterId())
                .getRouteBandwidthCapMbps(srcVlan, dstVlan);
        if (capMbps <= 0L) {
            return 0L;
        }
        long itemsPerTick = LinkStandard.toItemsPerTick(capMbps);
        long capSubUnits = (itemsPerTick > Long.MAX_VALUE / CoreConstants.ITEM_BANDWIDTH_UNITS)
                ? Long.MAX_VALUE
                : itemsPerTick * CoreConstants.ITEM_BANDWIDTH_UNITS;
        return Math.min(defaultRemainingSubUnits, capSubUnits);
    }

    /**
     * Resolves the rule set governing traversal from {@code fromNetId} to {@code toNetId} across
     * {@code link}, or {@code null} if {@code link} does not connect those networks (or is a self-loop).
     */
    @Nullable
    public static RouterRuleSet resolveRulesForDirection(@Nullable RouterLink link, long fromNetId, long toNetId) {
        if (link == null || fromNetId == toNetId) {
            return null;
        }
        if (fromNetId == link.getMainNetworkId() && toNetId == link.getSubNetworkId()) {
            return link.getInboundRules();
        }
        if (fromNetId == link.getSubNetworkId() && toNetId == link.getMainNetworkId()) {
            return link.getOutboundRules();
        }
        return null;
    }

    /**
     * Returns bandwidth sub-units required per single unit of the given resource kind.
     */
    public static long subUnitsPerUnit(byte kind) {
        return (kind == ResourceKind.ITEM)
                ? CoreConstants.ITEM_BANDWIDTH_UNITS
                : CoreConstants.FLUID_MB_BANDWIDTH_UNITS;
    }

    public RouterCycleGuard getCycleGuard() {
        return this.cycleGuard;
    }

    public boolean lastTraversalDetectedCycle() {
        return this.cycleGuard.isCycleDetected();
    }

    /**
     * Aggregates the amount of {@code resourceKey} visible to {@code requesterNetId} across its
     * local storage plus transitively reachable networks allowed by directional
     * {@link RouterPermission#VISIBLE} rules, {@link RouterCycleGuard}, and {@code maxHops}.
     *
     * <p>Each reachable network is counted at most once (even in diamond DAG topologies).
     */
    public long getVisibleAmount(long requesterNetId, long resourceKey, int maxHops) {
        this.cycleGuard.reset();
        if (!ResourceKey.isValid(resourceKey)) {
            return 0L;
        }
        if (this.networkLookup.apply(requesterNetId) == null) {
            return 0L;
        }
        int hopLimit = Math.max(0, maxHops);
        Set<Long> counted = new HashSet<>();
        Map<Long, Integer> bestHops = new HashMap<>();
        long[] total = new long[1];
        dfsVisible(requesterNetId, resourceKey, 0, hopLimit, counted, bestHops, total);
        return total[0];
    }

    /**
     * Transfers up to {@code requestedAmount} of {@code resourceKey} directly from {@code sourceNet}
     * to {@code targetNet} across {@code link}.
     *
     * <p>Enforces:
     * <ul>
     *   <li>Directionality ({@code MAIN -> SUB} uses {@code inboundRules}; {@code SUB -> MAIN} uses {@code outboundRules}).</li>
     *   <li>{@link RouterPermission#TRANSFER} permission on the matching rule set.</li>
     *   <li>Symmetric bandwidth cap {@code min(sourceBwRemaining, targetBwRemaining)} converted using
     *       {@link ResourceKind#bandwidthUnitsFor(byte, long)}.</li>
     *   <li>Atomic extract/insert with refund on partial insert so resources are never lost or duplicated.</li>
     *   <li>Symmetric bandwidth consumption on both networks and {@link RouterLink#setLastTransferredSubUnits(long)}.</li>
     * </ul>
     *
     * @return the actual resource amount transferred (items or mB), or {@code 0L} if denied or nothing moved
     */
    public long transferAcrossRouter(
            long sourceNetId,
            long targetNetId,
            long resourceKey,
            long requestedAmount,
            @Nullable RouterLink link,
            @Nullable NetworkState sourceNet,
            @Nullable NetworkState targetNet
    ) {
        if (link == null || sourceNet == null || targetNet == null
                || requestedAmount <= 0L
                || sourceNetId == targetNetId
                || !ResourceKey.isValid(resourceKey)) {
            return 0L;
        }
        if (sourceNet.getNetworkId() != sourceNetId || targetNet.getNetworkId() != targetNetId) {
            return 0L;
        }
        if (hasActiveL3Acl(link)) {
            boolean allowed = isL3Permitted(link, sourceNetId, targetNetId, resourceKey, RoutePermissions.ITEM_PUSH)
                    || isL3Permitted(link, targetNetId, sourceNetId, resourceKey, RoutePermissions.ITEM_PULL);
            if (!allowed) {
                return 0L;
            }
        } else {
            RouterRuleSet rules = resolveRulesForDirection(link, sourceNetId, targetNetId);
            if (rules == null || !rules.isTransferAllowed(resourceKey)) {
                return 0L;
            }
        }

        byte kind = ResourceKey.kindOf(resourceKey);
        long unitCost = subUnitsPerUnit(kind);
        BandwidthPool srcBw = sourceNet.getBandwidthPool();
        BandwidthPool dstBw = targetNet.getBandwidthPool();
        long effBwSubUnits = link.computeEffectiveBandwidthSubUnits(
                srcBw.getRemainingSubUnits(),
                dstBw.getRemainingSubUnits()
        );
        effBwSubUnits = resolveL3RouteCapSubUnits(link, sourceNetId, targetNetId, effBwSubUnits);
        long maxByBw = effBwSubUnits / unitCost;
        if (maxByBw <= 0L) {
            return 0L;
        }

        long capped = Math.min(requestedAmount, maxByBw);
        StoragePool srcPool = sourceNet.getStoragePool();
        StoragePool dstPool = targetNet.getStoragePool();
        long availableInSource = srcPool.extractThrottled(resourceKey, capped, true);
        if (availableInSource <= 0L) {
            return 0L;
        }
        long freeSpaceInTarget = dstPool.insertThrottled(resourceKey, availableInSource, true);
        if (freeSpaceInTarget <= 0L) {
            return 0L;
        }

        long costSubUnits = ResourceKind.bandwidthUnitsFor(kind, freeSpaceInTarget);
        if (costSubUnits <= 0L
                || costSubUnits == Long.MAX_VALUE
                || srcBw.getRemainingSubUnits() < costSubUnits
                || dstBw.getRemainingSubUnits() < costSubUnits) {
            return 0L;
        }

        long extracted = srcPool.extractThrottled(resourceKey, freeSpaceInTarget, false);
        if (extracted <= 0L) {
            return 0L;
        }
        long inserted = dstPool.insertThrottled(resourceKey, extracted, false);
        if (inserted < extracted) {
            srcPool.insert(resourceKey, extracted - inserted, false);
        }
        if (inserted <= 0L) {
            return 0L;
        }

        long actualCost = ResourceKind.bandwidthUnitsFor(kind, inserted);
        if (actualCost <= 0L
                || actualCost == Long.MAX_VALUE
                || srcBw.getRemainingSubUnits() < actualCost
                || dstBw.getRemainingSubUnits() < actualCost) {
            dstPool.extract(resourceKey, inserted, false);
            srcPool.insert(resourceKey, inserted, false);
            return 0L;
        }

        srcBw.tryConsumeExact(actualCost, BandwidthPool.DIR_EGRESS);
        dstBw.tryConsumeExact(actualCost, BandwidthPool.DIR_INGRESS);
        link.setLastTransferredSubUnits(actualCost);
        return inserted;
    }

    /**
     * Transfers up to {@code requestedAmount} of {@code resourceKey} from {@code sourceNetId} to
     * {@code targetNetId} over a cycle-free {@link RouterPermission#TRANSFER}-permitted path within
     * {@code maxHops}, capping throughput and consuming bandwidth on every network along the path.
     *
     * @return the actual resource amount transferred, or {@code 0L} if unreachable, denied, or blocked
     */
    public long transferAcrossSubnets(
            long sourceNetId,
            long targetNetId,
            long resourceKey,
            long requestedAmount,
            int maxHops
    ) {
        this.cycleGuard.reset();
        if (sourceNetId == targetNetId
                || requestedAmount <= 0L
                || maxHops <= 0
                || !ResourceKey.isValid(resourceKey)) {
            return 0L;
        }
        NetworkState sourceNet = this.networkLookup.apply(sourceNetId);
        NetworkState targetNet = this.networkLookup.apply(targetNetId);
        if (sourceNet == null || targetNet == null) {
            return 0L;
        }

        List<RouterLink> pathLinks = new ArrayList<>();
        List<Long> pathNetIds = new ArrayList<>();
        pathNetIds.add(sourceNetId);
        Map<Long, Integer> bestHops = new HashMap<>();
        if (!findTransferPath(sourceNetId, targetNetId, resourceKey, 0, maxHops, bestHops, pathLinks, pathNetIds)) {
            return 0L;
        }

        if (pathLinks.size() == 1) {
            return transferAcrossRouter(
                    sourceNetId, targetNetId, resourceKey, requestedAmount, pathLinks.getFirst(), sourceNet, targetNet
            );
        }

        byte kind = ResourceKey.kindOf(resourceKey);
        long unitCost = subUnitsPerUnit(kind);
        long minBwSubUnits = Long.MAX_VALUE;
        for (long netId : pathNetIds) {
            NetworkState hopNet = this.networkLookup.apply(netId);
            if (hopNet == null) {
                return 0L;
            }
            minBwSubUnits = Math.min(minBwSubUnits, hopNet.getBandwidthPool().getRemainingSubUnits());
        }
        long maxByBw = minBwSubUnits / unitCost;
        if (maxByBw <= 0L) {
            return 0L;
        }

        long capped = Math.min(requestedAmount, maxByBw);
        StoragePool srcPool = sourceNet.getStoragePool();
        StoragePool dstPool = targetNet.getStoragePool();
        long availableInSource = srcPool.extractThrottled(resourceKey, capped, true);
        if (availableInSource <= 0L) {
            return 0L;
        }
        long freeSpaceInTarget = dstPool.insertThrottled(resourceKey, availableInSource, true);
        if (freeSpaceInTarget <= 0L) {
            return 0L;
        }

        long costSubUnits = ResourceKind.bandwidthUnitsFor(kind, freeSpaceInTarget);
        if (costSubUnits <= 0L || costSubUnits == Long.MAX_VALUE || minBwSubUnits < costSubUnits) {
            return 0L;
        }

        long extracted = srcPool.extractThrottled(resourceKey, freeSpaceInTarget, false);
        if (extracted <= 0L) {
            return 0L;
        }
        long inserted = dstPool.insertThrottled(resourceKey, extracted, false);
        if (inserted < extracted) {
            srcPool.insert(resourceKey, extracted - inserted, false);
        }
        if (inserted <= 0L) {
            return 0L;
        }

        long actualCost = ResourceKind.bandwidthUnitsFor(kind, inserted);
        for (long netId : pathNetIds) {
            NetworkState hopNet = this.networkLookup.apply(netId);
            if (hopNet == null || hopNet.getBandwidthPool().getRemainingSubUnits() < actualCost) {
                dstPool.extract(resourceKey, inserted, false);
                srcPool.insert(resourceKey, inserted, false);
                return 0L;
            }
        }
        for (int hopIdx = 0; hopIdx < pathNetIds.size(); hopIdx++) {
            long netId = pathNetIds.get(hopIdx);
            NetworkState hopNet = this.networkLookup.apply(netId);
            if (hopNet != null) {
                byte dir = (hopIdx == 0)
                        ? BandwidthPool.DIR_EGRESS
                        : (hopIdx == pathNetIds.size() - 1 ? BandwidthPool.DIR_INGRESS : BandwidthPool.DIR_INTERNAL);
                hopNet.getBandwidthPool().tryConsumeExact(actualCost, dir);
            }
        }
        for (RouterLink hopLink : pathLinks) {
            hopLink.setLastTransferredSubUnits(actualCost);
        }
        return inserted;
    }

    /**
     * Checks whether {@code requesterNetId} can request cross-subnet crafting of
     * {@code resourceKey} from {@code targetNetId} across a cycle-free path within {@code maxHops}
     * where every traversed link allows {@link RouterPermission#CRAFTING} in the traversed direction.
     */
    public boolean canRequestCrossSubnetCrafting(long requesterNetId, long targetNetId, long resourceKey, int maxHops) {
        this.cycleGuard.reset();
        if (!ResourceKey.isValid(resourceKey)) {
            return false;
        }
        if (this.networkLookup.apply(requesterNetId) == null || this.networkLookup.apply(targetNetId) == null) {
            return false;
        }
        if (requesterNetId == targetNetId) {
            return true;
        }
        if (maxHops <= 0) {
            return false;
        }
        Map<Long, Integer> bestHops = new HashMap<>();
        return dfsCanCraft(requesterNetId, targetNetId, resourceKey, 0, maxHops, bestHops);
    }

    private void dfsVisible(
            long currentNetId,
            long resourceKey,
            int currentHops,
            int maxHops,
            Set<Long> counted,
            Map<Long, Integer> bestHops,
            long[] totalOut
    ) {
        if (!this.cycleGuard.tryEnter(currentNetId)) {
            return;
        }
        try {
            if (counted.add(currentNetId)) {
                NetworkState net = this.networkLookup.apply(currentNetId);
                if (net != null) {
                    totalOut[0] = saturatingAdd(totalOut[0], net.getStoragePool().getAmount(resourceKey));
                }
            }
            Integer prevBest = bestHops.get(currentNetId);
            if (prevBest != null && currentHops >= prevBest) {
                return;
            }
            bestHops.put(currentNetId, currentHops);
            if (currentHops >= maxHops) {
                return;
            }
            for (RouterLink link : this.links) {
                if (link == null) {
                    continue;
                }
                long nextNetId;
                RouterRuleSet rules;
                if (link.getMainNetworkId() == currentNetId && link.getSubNetworkId() != currentNetId) {
                    nextNetId = link.getSubNetworkId();
                    rules = link.getInboundRules();
                } else if (link.getSubNetworkId() == currentNetId && link.getMainNetworkId() != currentNetId) {
                    nextNetId = link.getMainNetworkId();
                    rules = link.getOutboundRules();
                } else {
                    continue;
                }
                if (this.networkLookup.apply(nextNetId) == null) {
                    continue;
                }
                boolean visible = hasActiveL3Acl(link)
                        ? isL3Permitted(link, currentNetId, nextNetId, resourceKey, RoutePermissions.VIEW_STOCK)
                        : rules.isVisible(resourceKey);
                if (visible) {
                    dfsVisible(nextNetId, resourceKey, currentHops + 1, maxHops, counted, bestHops, totalOut);
                }
            }
        } finally {
            this.cycleGuard.leave();
        }
    }

    private boolean dfsCanCraft(
            long currentNetId,
            long targetNetId,
            long resourceKey,
            int currentHops,
            int maxHops,
            Map<Long, Integer> bestHops
    ) {
        if (!this.cycleGuard.tryEnter(currentNetId)) {
            return false;
        }
        try {
            if (currentNetId == targetNetId) {
                return true;
            }
            Integer prevBest = bestHops.get(currentNetId);
            if (prevBest != null && currentHops >= prevBest) {
                return false;
            }
            bestHops.put(currentNetId, currentHops);
            if (currentHops >= maxHops) {
                return false;
            }
            for (RouterLink link : this.links) {
                if (link == null) {
                    continue;
                }
                long nextNetId;
                RouterRuleSet rules;
                if (link.getMainNetworkId() == currentNetId && link.getSubNetworkId() != currentNetId) {
                    nextNetId = link.getSubNetworkId();
                    rules = link.getInboundRules();
                } else if (link.getSubNetworkId() == currentNetId && link.getMainNetworkId() != currentNetId) {
                    nextNetId = link.getMainNetworkId();
                    rules = link.getOutboundRules();
                } else {
                    continue;
                }
                if (this.networkLookup.apply(nextNetId) == null) {
                    continue;
                }
                boolean craftAllowed = hasActiveL3Acl(link)
                        ? (isL3Permitted(link, currentNetId, nextNetId, resourceKey, RoutePermissions.CRAFT_REQUEST)
                        && isL3Permitted(link, nextNetId, currentNetId, resourceKey, RoutePermissions.CRAFT_PROVIDE))
                        : rules.isCraftingAllowed(resourceKey);
                if (craftAllowed
                        && dfsCanCraft(nextNetId, targetNetId, resourceKey, currentHops + 1, maxHops, bestHops)) {
                    return true;
                }
            }
            return false;
        } finally {
            this.cycleGuard.leave();
        }
    }

    private boolean findTransferPath(
            long currentNetId,
            long targetNetId,
            long resourceKey,
            int currentHops,
            int maxHops,
            Map<Long, Integer> bestHops,
            List<RouterLink> pathLinks,
            List<Long> pathNetIds
    ) {
        if (!this.cycleGuard.tryEnter(currentNetId)) {
            return false;
        }
        try {
            if (currentNetId == targetNetId) {
                return true;
            }
            Integer prevBest = bestHops.get(currentNetId);
            if (prevBest != null && currentHops >= prevBest) {
                return false;
            }
            bestHops.put(currentNetId, currentHops);
            if (currentHops >= maxHops) {
                return false;
            }
            for (RouterLink link : this.links) {
                if (link == null) {
                    continue;
                }
                long nextNetId;
                RouterRuleSet rules;
                if (link.getMainNetworkId() == currentNetId && link.getSubNetworkId() != currentNetId) {
                    nextNetId = link.getSubNetworkId();
                    rules = link.getInboundRules();
                } else if (link.getSubNetworkId() == currentNetId && link.getMainNetworkId() != currentNetId) {
                    nextNetId = link.getMainNetworkId();
                    rules = link.getOutboundRules();
                } else {
                    continue;
                }
                if (this.networkLookup.apply(nextNetId) == null) {
                    continue;
                }
                boolean transferAllowed = hasActiveL3Acl(link)
                        ? (isL3Permitted(link, currentNetId, nextNetId, resourceKey, RoutePermissions.ITEM_PUSH)
                        || isL3Permitted(link, nextNetId, currentNetId, resourceKey, RoutePermissions.ITEM_PULL))
                        : rules.isTransferAllowed(resourceKey);
                if (transferAllowed) {
                    pathLinks.add(link);
                    pathNetIds.add(nextNetId);
                    if (findTransferPath(nextNetId, targetNetId, resourceKey, currentHops + 1, maxHops, bestHops, pathLinks, pathNetIds)) {
                        return true;
                    }
                    pathLinks.removeLast();
                    pathNetIds.removeLast();
                }
            }
            return false;
        } finally {
            this.cycleGuard.leave();
        }
    }

    private static long saturatingAdd(long a, long b) {
        long sum = a + b;
        return (sum < 0L) ? Long.MAX_VALUE : sum;
    }
}
