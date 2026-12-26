package de.mts.beyondstorage.neoforge.benchmark;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.core.compute.ComputeProfile;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.component.CreativeBenchmarkComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.hardware.HardwareTooltipFormatter;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.network.CreativeBenchmarkActionPayload;
import de.mts.beyondstorage.neoforge.network.CreativeBenchmarkInspectRequestPayload;
import de.mts.beyondstorage.neoforge.network.CreativeBenchmarkTelemetryPayload;
import de.mts.beyondstorage.neoforge.runtime.ManagedNetwork;
import de.mts.beyondstorage.neoforge.runtime.NetworkTopologyService;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import de.mts.beyondstorage.neoforge.runtime.TopologyGraphAccess;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.lang.reflect.RecordComponent;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless JUnit 5 verification suite for {@code creative_item_pool} and
 * {@code creative_item_drain}. Runs without FML or Minecraft registry bootstrap.
 */
class CreativeBenchmarkBlocksTest {
    private static final long KEY_IRON = ResourceKey.pack(ResourceKind.ITEM, 101L);
    private static final long KEY_GOLD = ResourceKey.pack(ResourceKind.ITEM, 102L);
    private static final long KEY_DIAMOND = ResourceKey.pack(ResourceKind.ITEM, 103L);

    private static NetworkState buildPoweredNetwork(
            long partitionCapacity,
            int switchBwPerTick,
            long serverBwPerTick,
            boolean powered,
            boolean portDeficit
    ) {
        NetworkState state = new NetworkState(1L);
        StoragePartition partition = new StoragePartition(1L, ResourceKind.ITEM, partitionCapacity, 0, 0);
        partition.setRoutingMetadata(10L, 0);
        state.getStoragePool().mount(partition);

        RackState rack = new RackState(1L);
        if (powered) {
            rack.place(0, RackModuleSpec.creativePower(100L, 8));
        }
        int portsProvided = portDeficit ? 1 : 8;
        int portsConsumed = portDeficit ? 2 : 1;
        rack.place(8, RackModuleSpec.networkSwitch(200L, 1, portsProvided, switchBwPerTick, 0, 0, 10));
        rack.place(9, RackModuleSpec.server(
                10L,
                ServerFrontVariant.STORAGE,
                1,
                portsConsumed,
                0,
                1000,
                0,
                ComputeProfile.NONE,
                0,
                0,
                0,
                serverBwPerTick * CoreConstants.SUB_UNITS_PER_BW,
                false,
                1L
        ));
        state.addRack(rack);
        state.forceRefreshTopology();
        state.tick(0L, 0L, null);
        return state;
    }

    private static RegistryFriendlyByteBuf newRegBuf() {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
    }

    @Test
    void throughputRingBufferTracksRollingPeakTotalEvictionAndReset() {
        ThroughputRingBuffer buf = new ThroughputRingBuffer();
        assertFalse(buf.isNonZero());

        buf.recordTransfer(100L);
        buf.advanceTick();
        assertEquals(100L, buf.getItemsPerSecond());
        assertEquals(5L, buf.getAverageBwPerTick());
        assertEquals(100L, buf.getPeakItemsPerSecond());
        assertEquals(100L, buf.getTotalTransferred());
        assertEquals(100L, buf.getLastTickTransferred());
        assertTrue(buf.isNonZero());

        for (int i = 0; i < 19; i++) {
            buf.recordTransfer(10L);
            buf.advanceTick();
        }
        assertEquals(290L, buf.getItemsPerSecond());
        assertEquals(14L, buf.getAverageBwPerTick());
        assertEquals(290L, buf.getPeakItemsPerSecond());
        assertEquals(290L, buf.getTotalTransferred());

        // Tick 21 evicts the initial 100L tick
        buf.advanceTick();
        assertEquals(190L, buf.getItemsPerSecond());
        assertEquals(290L, buf.getPeakItemsPerSecond());
        assertEquals(290L, buf.getTotalTransferred());

        buf.resetStats();
        assertFalse(buf.isNonZero());
        assertEquals(0L, buf.getItemsPerSecond());
        assertEquals(0L, buf.getAverageBwPerTick());
        assertEquals(0L, buf.getPeakItemsPerSecond());
        assertEquals(0L, buf.getTotalTransferred());
    }

    @Test
    void ingressBottlenecksRespectPowerPortsStorageSwitchDriveAndRateCap() {
        CreativeBenchmarkEngine engine = new CreativeBenchmarkEngine();

        // NO_POWER
        NetworkState unpowered = buildPoweredNetwork(10_000L, 512, 512, false, false);
        assertEquals(0L, engine.executeDirectPoolPush(unpowered, KEY_IRON, 0));
        assertEquals(BenchmarkBottleneck.NO_POWER, engine.getLastBottleneck());

        // PORT_DEFICIT
        NetworkState deficit = buildPoweredNetwork(10_000L, 512, 512, true, true);
        assertEquals(0L, engine.executeDirectPoolPush(deficit, KEY_IRON, 0));
        assertEquals(BenchmarkBottleneck.PORT_DEFICIT, engine.getLastBottleneck());

        // IDLE (empty key)
        NetworkState nominal = buildPoweredNetwork(10_000L, 512, 512, true, false);
        assertEquals(0L, engine.executeDirectPoolPush(nominal, ResourceKey.EMPTY, 0));
        assertEquals(BenchmarkBottleneck.IDLE, engine.getLastBottleneck());

        // STORAGE_FULL
        NetworkState full = buildPoweredNetwork(10L, 512, 512, true, false);
        full.getStoragePool().insert(KEY_IRON, 10L, false);
        assertEquals(0L, engine.executeDirectPoolPush(full, KEY_IRON, 0));
        assertEquals(BenchmarkBottleneck.STORAGE_FULL, engine.getLastBottleneck());

        // SWITCH_BW_LIMITED (32 BW/t = 8000 sub-units)
        NetworkState switchLimited = buildPoweredNetwork(100_000L, 32, 512, true, false);
        assertEquals(32L, engine.executeDirectPoolPush(switchLimited, KEY_IRON, 0));
        assertEquals(BenchmarkBottleneck.SWITCH_BW_LIMITED, engine.getLastBottleneck());
        assertEquals(0L, switchLimited.getBandwidthPool().getRemainingSubUnits());

        // DRIVE_BW_LIMITED (8 BW/t -> 160 items/s over 20 ticks, consumes only 2000 sub-units)
        NetworkState driveLimited = buildPoweredNetwork(100_000L, 512, 8, true, false);
        ThroughputRingBuffer ring = new ThroughputRingBuffer();
        for (int t = 0; t < 20; t++) {
            driveLimited.tick(0L, 0L, null);
            long moved = engine.executeDirectPoolPush(driveLimited, KEY_IRON, 0);
            assertEquals(8L, moved);
            assertEquals(BenchmarkBottleneck.DRIVE_BW_LIMITED, engine.getLastBottleneck());
            assertEquals(8L * CoreConstants.ITEM_BANDWIDTH_UNITS, driveLimited.getBandwidthPool().getUsedSubUnits());
            ring.recordTransfer(moved);
            ring.advanceTick();
        }
        assertEquals(160L, ring.getItemsPerSecond());

        // RATE_CAPPED (16/t)
        NetworkState capped = buildPoweredNetwork(100_000L, 512, 512, true, false);
        assertEquals(16L, engine.executeDirectPoolPush(capped, KEY_IRON, 16));
        assertEquals(BenchmarkBottleneck.RATE_CAPPED, engine.getLastBottleneck());
        assertEquals(16L * CoreConstants.ITEM_BANDWIDTH_UNITS, capped.getBandwidthPool().getUsedSubUnits());
    }

    @Test
    void benchmarkNodesConsumeZeroPortsAndZeroFeInNetworkTopology() {
        NetworkTopologyService topology = new NetworkTopologyService();
        SimpleGraph graph = new SimpleGraph();

        NodePos rackPos = NodePos.of("minecraft:overworld", 0, 64, 0);
        NodePos poolPos = NodePos.of("minecraft:overworld", 1, 64, 0);
        NodePos drainPos = NodePos.of("minecraft:overworld", -1, 64, 0);

        graph.racks.put(rackPos, Direction.NORTH);
        topology.onNodePlaced(rackPos, true, new RackState(1L), graph);

        ManagedNetwork net = topology.getNetworkAt(rackPos);
        assertNotNull(net);
        net.getState().forceRefreshTopology();
        int portsBefore = net.getState().getTotalPortsUsed();
        long feBefore = net.getState().getTotalFeDemand();

        graph.nodes.add(poolPos);
        graph.nodes.add(drainPos);
        topology.onNodePlaced(poolPos, false, null, graph);
        topology.onNodePlaced(drainPos, false, null, graph);

        assertNotNull(topology.getNetworkAt(poolPos));
        assertNotNull(topology.getNetworkAt(drainPos));
        assertEquals(net.getNetworkId(), topology.getNetworkAt(poolPos).getNetworkId());
        assertEquals(net.getNetworkId(), topology.getNetworkAt(drainPos).getNetworkId());

        net.getState().forceRefreshTopology();
        assertEquals(portsBefore, net.getState().getTotalPortsUsed());
        assertEquals(feBefore, net.getState().getTotalFeDemand());
    }

    @Test
    void egressFilteredAndWildcardDrainRespectStorageAndLimits() {
        CreativeBenchmarkEngine engine = new CreativeBenchmarkEngine();
        NetworkState state = buildPoweredNetwork(100_000L, 512, 512, true, false);
        state.getStoragePool().insert(KEY_GOLD, 50L, false);
        state.getStoragePool().insert(KEY_DIAMOND, 40L, false);

        // Filtered key absent -> STORAGE_EMPTY even though gold/diamond exist
        assertEquals(0L, engine.executeDirectDrainPull(state, KEY_IRON, 0));
        assertEquals(BenchmarkBottleneck.STORAGE_EMPTY, engine.getLastBottleneck());

        // Filtered gold drain with rate cap 20
        assertEquals(20L, engine.executeDirectDrainPull(state, KEY_GOLD, 20));
        assertEquals(BenchmarkBottleneck.RATE_CAPPED, engine.getLastBottleneck());
        assertEquals(30L, state.getStoragePool().getAmount(KEY_GOLD));

        // Wildcard drain clears remaining gold (30) + diamond (40) = 70
        state.tick(0L, 0L, null);
        assertEquals(70L, engine.executeDirectDrainPull(state, ResourceKey.EMPTY, 0));
        assertEquals(0L, state.getStoragePool().getAmount(KEY_GOLD));
        assertEquals(0L, state.getStoragePool().getAmount(KEY_DIAMOND));

        // Now empty -> STORAGE_EMPTY
        state.tick(0L, 0L, null);
        assertEquals(0L, engine.executeDirectDrainPull(state, ResourceKey.EMPTY, 0));
        assertEquals(BenchmarkBottleneck.STORAGE_EMPTY, engine.getLastBottleneck());
    }

    @Test
    void fullDuplexPoolAndDrainShareGlobalBandwidthPoolSameTick() {
        CreativeBenchmarkEngine poolEngine = new CreativeBenchmarkEngine();
        CreativeBenchmarkEngine drainEngine = new CreativeBenchmarkEngine();
        NetworkState state = buildPoweredNetwork(100_000L, 100, 512, true, false);
        state.getStoragePool().insert(KEY_GOLD, 500L, false);

        state.tick(0L, 0L, null);
        long pushed = poolEngine.executeDirectPoolPush(state, KEY_IRON, 60);
        assertEquals(60L, pushed);
        assertEquals(BenchmarkBottleneck.RATE_CAPPED, poolEngine.getLastBottleneck());

        long pulled = drainEngine.executeDirectDrainPull(state, KEY_GOLD, 0);
        assertEquals(40L, pulled);
        assertEquals(BenchmarkBottleneck.SWITCH_BW_LIMITED, drainEngine.getLastBottleneck());
        assertEquals(100L * CoreConstants.ITEM_BANDWIDTH_UNITS, state.getBandwidthPool().getUsedSubUnits());
        assertEquals(0L, state.getBandwidthPool().getRemainingSubUnits());
    }

    @Test
    void capabilityTrackerIsTransactionSafeAndRespectsFilterWildcardAndCap() {
        ThroughputRingBuffer poolRing = new ThroughputRingBuffer();
        BenchmarkCapabilityTracker poolTracker = new BenchmarkCapabilityTracker(poolRing);

        // Pool without filter rejects extraction; with filter rejects non-matching item
        try (Transaction tx = Transaction.openRoot()) {
            assertEquals(0, poolTracker.tryTransfer(false, false, true, 16, 32, tx));
            assertEquals(0, poolTracker.tryTransfer(true, false, true, 16, 32, tx));
            tx.commit();
        }
        assertEquals(0L, poolRing.getTotalTransferred());

        // Aborted root transaction reverts transferredThisTick and records 0
        try (Transaction tx = Transaction.openRoot()) {
            assertEquals(20, poolTracker.tryTransfer(true, true, true, 20, 32, tx));
            assertEquals(20, poolTracker.getTransferredThisTick());
        }
        assertEquals(0, poolTracker.getTransferredThisTick());
        assertEquals(0, poolTracker.getCommittedThisTick());
        assertEquals(0L, poolRing.getTotalTransferred());

        // Nested aborted child rolls back child while outer root commits outer amount
        try (Transaction root = Transaction.openRoot()) {
            assertEquals(20, poolTracker.tryTransfer(true, true, true, 20, 32, root));
            try (Transaction child = Transaction.open(root)) {
                assertEquals(12, poolTracker.tryTransfer(true, true, true, 12, 32, child));
                assertEquals(32, poolTracker.getTransferredThisTick());
                // deliberately aborted
            }
            assertEquals(20, poolTracker.getTransferredThisTick());
            root.commit();
        }
        assertEquals(20, poolTracker.getCommittedThisTick());
        assertEquals(20L, poolRing.getTotalTransferred());

        // Second committed transaction clamps cleanly to remaining cap (32 - 20 = 12)
        try (Transaction tx = Transaction.openRoot()) {
            assertEquals(12, poolTracker.tryTransfer(true, true, true, 20, 32, tx));
            tx.commit();
        }
        assertEquals(32, poolTracker.consumeCommittedThisTickAndReset());
        assertEquals(0, poolTracker.getTransferredThisTick());
        assertEquals(0, poolTracker.getCommittedThisTick());
        assertEquals(32L, poolRing.getTotalTransferred());

        // Drain sink: wildcard accepts any item, aborted records 0, filtered rejects mismatch
        ThroughputRingBuffer drainRing = new ThroughputRingBuffer();
        BenchmarkCapabilityTracker drainTracker = new BenchmarkCapabilityTracker(drainRing);
        try (Transaction tx = Transaction.openRoot()) {
            assertEquals(50, drainTracker.tryTransfer(false, false, false, 50, 0, tx));
        }
        assertEquals(0L, drainRing.getTotalTransferred());

        try (Transaction tx = Transaction.openRoot()) {
            assertEquals(0, drainTracker.tryTransfer(true, false, false, 10, 0, tx));
            assertEquals(15, drainTracker.tryTransfer(true, true, false, 15, 0, tx));
            tx.commit();
        }
        assertEquals(15, drainTracker.getCommittedThisTick());
        assertEquals(15L, drainRing.getTotalTransferred());
    }

    @Test
    void componentInvariantsAndPayloadStreamCodecsRoundTrip() {
        // Component invariants (zero networkId or throughput fields persisted)
        CreativeBenchmarkComponent def = CreativeBenchmarkComponent.DEFAULT;
        assertTrue(def.isDefault());
        assertEquals(0, CreativeBenchmarkComponent.sanitizeRateCap(-5));
        assertEquals(0, CreativeBenchmarkComponent.sanitizeRateCap(0));
        assertEquals(CreativeBenchmarkComponent.MAX_RATE_CAP,
                CreativeBenchmarkComponent.sanitizeRateCap(CreativeBenchmarkComponent.MAX_RATE_CAP + 500));

        assertEquals(16, CreativeBenchmarkComponent.nextRateCap(0));
        assertEquals(64, CreativeBenchmarkComponent.nextRateCap(16));
        assertEquals(256, CreativeBenchmarkComponent.nextRateCap(64));
        assertEquals(1024, CreativeBenchmarkComponent.nextRateCap(256));
        assertEquals(16384, CreativeBenchmarkComponent.nextRateCap(1024));
        assertEquals(0, CreativeBenchmarkComponent.nextRateCap(16384));

        CreativeBenchmarkComponent updated = def.withDirectCableTransfer(false).withMaxItemsPerTick(256);
        assertFalse(updated.directCableTransfer());
        assertEquals(256, updated.maxItemsPerTick());
        assertFalse(updated.isDefault());

        Set<String> fieldNames = new HashSet<>();
        for (RecordComponent rc : CreativeBenchmarkComponent.class.getRecordComponents()) {
            fieldNames.add(rc.getName());
        }
        assertEquals(Set.of("filterItem", "directCableTransfer", "maxItemsPerTick"), fieldNames);

        // Component StreamCodec roundtrip (empty filter, FML-free)
        RegistryFriendlyByteBuf cfgBuf = newRegBuf();
        CreativeBenchmarkComponent.STREAM_CODEC.encode(cfgBuf, updated);
        assertEquals(updated, CreativeBenchmarkComponent.STREAM_CODEC.decode(cfgBuf));
        assertEquals(0, cfgBuf.readableBytes());

        // Telemetry payload StreamCodec roundtrip
        CreativeBenchmarkTelemetryPayload tel = new CreativeBenchmarkTelemetryPayload(
                new BlockPos(12, 64, -8),
                BenchmarkMode.DRAIN_SINK,
                42L,
                BenchmarkBottleneck.SWITCH_BW_LIMITED,
                1600L,
                80L,
                2000L,
                50000L,
                updated
        );
        RegistryFriendlyByteBuf telBuf = newRegBuf();
        CreativeBenchmarkTelemetryPayload.STREAM_CODEC.encode(telBuf, tel);
        assertEquals(tel, CreativeBenchmarkTelemetryPayload.STREAM_CODEC.decode(telBuf));
        assertEquals(0, telBuf.readableBytes());

        // Action payload StreamCodec roundtrip across all 5 action codes
        byte[] actions = {
                CreativeBenchmarkActionPayload.ACTION_SET_FILTER,
                CreativeBenchmarkActionPayload.ACTION_CLEAR_FILTER,
                CreativeBenchmarkActionPayload.ACTION_TOGGLE_DIRECT_CABLE,
                CreativeBenchmarkActionPayload.ACTION_SET_RATE_CAP,
                CreativeBenchmarkActionPayload.ACTION_RESET_STATS
        };
        for (byte action : actions) {
            CreativeBenchmarkActionPayload act = new CreativeBenchmarkActionPayload(
                    new BlockPos(12, 64, -8), action, action == CreativeBenchmarkActionPayload.ACTION_SET_RATE_CAP ? 256 : 0,
                    Optional.empty()
            );
            RegistryFriendlyByteBuf actBuf = newRegBuf();
            CreativeBenchmarkActionPayload.STREAM_CODEC.encode(actBuf, act);
            assertEquals(act, CreativeBenchmarkActionPayload.STREAM_CODEC.decode(actBuf));
            assertEquals(0, actBuf.readableBytes());
        }

        // Inspect request payload StreamCodec roundtrip
        CreativeBenchmarkInspectRequestPayload req = new CreativeBenchmarkInspectRequestPayload(new BlockPos(1, 2, 3));
        RegistryFriendlyByteBuf reqBuf = newRegBuf();
        CreativeBenchmarkInspectRequestPayload.STREAM_CODEC.encode(reqBuf, req);
        assertEquals(req, CreativeBenchmarkInspectRequestPayload.STREAM_CODEC.decode(reqBuf));
        assertEquals(0, reqBuf.readableBytes());
    }

    @Test
    void tooltipsShowCreativeVioletAndZeroOverhead() {
        HardwareLookup emptyLookup = HardwareLookup.ofDefinitions(List.<HardwareDefinition>of());
        HardwareTooltipFormatter.Translator tr = (key, args) -> key;
        HardwareTooltipFormatter.ItemNameResolver names = id -> id.toString();

        for (String path : List.of("creative_item_pool", "creative_item_drain")) {
            Identifier id = Identifier.fromNamespaceAndPath("beyondstorage", path);
            List<HardwareTooltipFormatter.TooltipLine> lines = HardwareTooltipFormatter.formatTooltip(
                    id,
                    null,
                    HardwareTooltipFormatter.StackTooltipData.EMPTY,
                    HardwareTooltipFormatter.SocketBoardIndex.EMPTY,
                    emptyLookup,
                    ScalingSnapshot.DEFAULT,
                    tr,
                    names
            );
            assertEquals(3, lines.size());
            assertEquals(UiTokens.CREATIVE_VIOLET, lines.get(0).spans().get(0).colorArgb());
            assertEquals("beyondstorage.tooltip.benchmark.zero_overhead", lines.get(2).spans().get(0).text());
        }
    }

    private static final class SimpleGraph implements TopologyGraphAccess {
        final Map<NodePos, Direction> racks = new HashMap<>();
        final Set<NodePos> nodes = new HashSet<>();

        @Override
        public boolean isNetworkNode(NodePos pos) {
            return this.racks.containsKey(pos) || this.nodes.contains(pos);
        }

        @Override
        public boolean isServerRack(NodePos pos) {
            return this.racks.containsKey(pos);
        }

        @Override
        public @Nullable Direction getRackFacing(NodePos pos) {
            return this.racks.get(pos);
        }

        @Override
        public @Nullable Direction getGateFacing(NodePos pos) {
            return null;
        }

        @Override
        public boolean rackHasCoolingTower(NodePos pos) {
            return false;
        }
    }
}
