package de.mts.beyondstorage.core.routing;

import com.sun.management.ThreadMXBean;
import de.mts.beyondstorage.core.fabric.AggregatedLinkEdge;
import de.mts.beyondstorage.core.fabric.EcmpFabricSolver;
import de.mts.beyondstorage.core.fabric.FabricFlowDemand;
import de.mts.beyondstorage.core.fabric.FabricNode;
import de.mts.beyondstorage.core.fabric.FabricSnapshot;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 7th hard Zero-Allocation gate: verifies 0 bytes allocated in steady-state L3 ACL permission
 * queries, per-route bandwidth cap lookups, and {@link FabricSnapshot#isAclDenied} checks.
 */
class ZeroAllocationRouterAclTest {
    private static final int WARMUP_ROUNDS = 20;
    private static final int WARMUP_ITERATIONS = 5_000;
    private static final int MEASURED_ITERATIONS = 100_000;

    @Test
    void steadyStateAclAndFabricAclLookupsAllocateZeroBytes() {
        java.lang.management.ThreadMXBean baseBean = ManagementFactory.getThreadMXBean();
        assertTrue(baseBean instanceof ThreadMXBean, "Expected com.sun.management.ThreadMXBean");
        ThreadMXBean threadBean = (ThreadMXBean) baseBean;
        assertTrue(threadBean.isThreadAllocatedMemorySupported(), "Thread allocated memory tracking must be supported");
        threadBean.setThreadAllocatedMemoryEnabled(true);

        List<RouterAclCompiler.IndexedKeyEntry> keys = List.of(
                new RouterAclCompiler.IndexedKeyEntry(1, "minecraft:nether_star", Set.of("c:rare")),
                new RouterAclCompiler.IndexedKeyEntry(2, "minecraft:diamond", Set.of("c:rare", "c:gems")),
                new RouterAclCompiler.IndexedKeyEntry(3, "minecraft:iron_ingot", Set.of("c:ingots")),
                new RouterAclCompiler.IndexedKeyEntry(4, "beyondstorage:silicon_wafer", Set.of("beyondstorage:wafers"))
        );
        List<RouterAclRule> rules = List.of(
                new RouterAclRule(1, 10, true, 10, 20, RoutePermissions.NONE,
                        AclFilterMode.BLACKLIST, List.of("minecraft:nether_star"), 0L),
                new RouterAclRule(2, 20, true, 10, 20,
                        RoutePermissions.VIEW_STOCK | RoutePermissions.ITEM_PUSH,
                        AclFilterMode.WHITELIST, List.of("#c:rare", "beyondstorage:*"), 50_000L),
                new RouterAclRule(3, 30, true, 30, 40,
                        RoutePermissions.ITEM_PULL,
                        AclFilterMode.ALLOW_ALL, List.of(), 0L)
        );
        CompiledAclSnapshot acl = RouterAclCompiler.compile(rules, 800_000L, List.of(10, 20, 30, 40), keys);

        FabricNode c0 = new FabricNode(1, 0, false, 400_000L, 0L);
        FabricNode c1 = new FabricNode(2, 1, false, 400_000L, 0L);
        FabricNode r = new FabricNode(100, -1, true, 800_000L, 800_000L).withCompiledAcl(acl);
        FabricSnapshot fabric = EcmpFabricSolver.solve(
                List.of(c0, c1, r),
                List.of(
                        AggregatedLinkEdge.ofSingle(1, 100, 400_000L),
                        AggregatedLinkEdge.ofSingle(2, 100, 400_000L)
                ),
                List.of(
                        new FabricFlowDemand(0, 1, 1, 2, 10, 20, 100_000L),
                        new FabricFlowDemand(0, 1, 1, 2, 10, 30, 100_000L)
                )
        );

        long sink = 0L;
        for (int round = 0; round < WARMUP_ROUNDS; round++) {
            sink ^= runWorkload(acl, fabric, WARMUP_ITERATIONS);
        }
        sink ^= threadBean.getCurrentThreadAllocatedBytes();
        sink ^= runWorkload(acl, fabric, MEASURED_ITERATIONS);

        long before = threadBean.getCurrentThreadAllocatedBytes();
        sink ^= runWorkload(acl, fabric, MEASURED_ITERATIONS);
        long after = threadBean.getCurrentThreadAllocatedBytes();
        long allocated = after - before;

        assertTrue(sink != Long.MIN_VALUE + 123456L);
        assertEquals(0L, allocated,
                "Expected 0 bytes allocated during steady-state L3 ACL lookups, got " + allocated + " bytes");
    }

    private static long runWorkload(CompiledAclSnapshot acl, FabricSnapshot fabric, int iterations) {
        long acc = 0L;
        for (int i = 0; i < iterations; i++) {
            int keyIdx = (i & 3) + 1;
            // Same-VLAN fast-path
            acc += acl.hasPermission(10, 10, keyIdx, RoutePermissions.ITEM_PUSH) ? 1L : 0L;
            // Allowed inter-VLAN with dense key override
            acc += acl.getPermissions(10, 20, keyIdx);
            acc += acl.hasPermission(10, 20, 2, RoutePermissions.VIEW_STOCK) ? 1L : 0L;
            acc += acl.hasPermission(10, 20, 1, RoutePermissions.ITEM_PUSH) ? 1L : 0L;
            // Allowed inter-VLAN default mask (no key overrides)
            acc += acl.hasPermission(30, 40, keyIdx, RoutePermissions.ITEM_PULL) ? 1L : 0L;
            // Denied inter-VLAN
            acc += acl.hasPermission(20, 10, keyIdx, RoutePermissions.VIEW_STOCK) ? 1L : 0L;
            // Route bandwidth caps
            acc += acl.getRouteBandwidthCapMbps(10, 20);
            acc += acl.getRouteBandwidthCapMbps(20, 10);
            // FabricSnapshot ACL_DENIED + L3 utilization
            acc += fabric.isAclDenied(0, 1, 10, 30) ? 1L : 0L;
            acc += fabric.getRouterAllocatedL3Mbps(100);
        }
        return acc;
    }
}
