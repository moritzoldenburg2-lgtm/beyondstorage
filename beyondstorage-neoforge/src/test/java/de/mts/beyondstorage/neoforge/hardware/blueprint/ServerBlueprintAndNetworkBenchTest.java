package de.mts.beyondstorage.neoforge.hardware.blueprint;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.neoforge.component.BladeHardwareComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageSavedData;
import de.mts.beyondstorage.neoforge.runtime.ManagedNetwork;
import de.mts.beyondstorage.neoforge.runtime.NetworkTopologyService;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import de.mts.beyondstorage.neoforge.runtime.TopologyGraphAccess;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * FML-free unit tests for {@link ServerBlueprint}, {@link ServerBenchBlueprintService} pure
 * helpers, and {@link NetworkTopologyService} {@code server_bench} Switch-Port accounting and
 * persistence.
 */
class ServerBlueprintAndNetworkBenchTest {

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("beyondstorage", path);
    }

    private static NodePos np(int x, int y, int z) {
        return NodePos.of("minecraft:overworld", x, y, z);
    }

    private static final class InMemoryGraph implements TopologyGraphAccess {
        final Set<NodePos> cables = new HashSet<>();
        final Map<NodePos, Direction> racks = new HashMap<>();
        final Set<NodePos> benches = new HashSet<>();

        @Override
        public boolean isNetworkNode(NodePos pos) {
            return this.cables.contains(pos) || this.racks.containsKey(pos) || this.benches.contains(pos);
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

    @Test
    void codecJsonRoundTripStripsPartitionIdsAndPreservesLayoutMetadata() {
        UUID bpId = UUID.fromString("11111111-2222-3333-4444-555555555555");
        BladeHardwareComponent bladeHw = new BladeHardwareComponent(
                List.of(id("cpu_high_clock_1"), id("cpu_high_clock_1")),
                List.of(id("ram_ddr5_32"), id("ram_ddr5_32"))
        );
        ServerHardwareComponent hw = new ServerHardwareComponent(
                id("chassis_4u_storage_cluster"),
                id("board_storage_backplane"),
                List.of(
                        ServerHardwareComponent.InstalledBlade.blade(id("blade_node_compute"), bladeHw),
                        ServerHardwareComponent.InstalledBlade.cpu(id("cpu_many_core_1"))
                ),
                List.of(id("ram_ddr5_64")),
                List.of(id("gpu_vidia_1")),
                List.of(id("card_hba_sas_32"), id("card_hba_sas_32")),
                List.of(
                        new ServerHardwareComponent.DriveRef(id("hdd_iron_1"), 987654321L, 0),
                        new ServerHardwareComponent.DriveRef(id("sas_ssd_gold_1"), 876543210L, 17)
                ),
                Optional.of(id("bezel_proline")),
                List.of(id("front_fan"), id("front_bay_lff"), id("front_bay_lff"), id("front_blank")),
                42
        );

        ServerBlueprint original = ServerBlueprint.fromHardwareComponent(bpId, "Cluster Prime", hw);
        JsonElement json = ServerBlueprint.CODEC.encodeStart(JsonOps.INSTANCE, original).getOrThrow();
        String serialized = json.toString();

        // Zero partition IDs may ever appear in serialized blueprint JSON.
        assertFalse(serialized.contains("partition"), "Blueprint JSON must not contain partitionId fields");
        assertFalse(serialized.contains("987654321"), "Blueprint JSON must strip drive partitionId values");
        assertFalse(serialized.contains("876543210"), "Blueprint JSON must strip drive partitionId values");

        ServerBlueprint decoded = ServerBlueprint.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(original, decoded);
        assertEquals(bpId, decoded.blueprintId());
        assertEquals("Cluster Prime", decoded.name());
        assertEquals(Optional.of(id("bezel_proline")), decoded.bezelId());
        assertEquals(42, decoded.storagePriority());
        assertEquals(4, decoded.frontModules().size());
        assertEquals(1, decoded.blades().size());
        assertEquals(2, decoded.drives().size());
        assertEquals(0, decoded.drives().get(0).bayIndex());
        assertEquals(17, decoded.drives().get(1).bayIndex());
        assertEquals(id("sas_ssd_gold_1"), decoded.drives().get(1).driveItemId());
    }

    @Test
    void computeRequiredComponentsMatchesExactBomForStandardBladeAnd4UTopLoader() {
        // 1. Standard 1U server
        ServerBlueprint standard = new ServerBlueprint(
                UUID.randomUUID(),
                "Std 1U",
                id("chassis_1u"),
                id("board_std_1"),
                List.of(id("cpu_1")),
                List.of(),
                List.of(id("ram_1"), id("ram_1")),
                List.of(id("gpu_1")),
                List.of(id("card_nic_1")),
                List.of(),
                List.of(
                        new ServerBlueprint.BlueprintDriveEntry(0, id("nvme_1")),
                        new ServerBlueprint.BlueprintDriveEntry(1, id("nvme_1"))
                ),
                Optional.of(id("bezel_poweredge")),
                5
        );
        Map<Identifier, Integer> stdBom = standard.computeRequiredComponents();
        assertEquals(1, stdBom.get(id("chassis_1u")));
        assertEquals(1, stdBom.get(id("board_std_1")));
        assertEquals(1, stdBom.get(id("cpu_1")));
        assertEquals(2, stdBom.get(id("ram_1")));
        assertEquals(1, stdBom.get(id("gpu_1")));
        assertEquals(1, stdBom.get(id("card_nic_1")));
        assertEquals(2, stdBom.get(id("nvme_1")));
        assertEquals(1, stdBom.get(id("bezel_poweredge")));
        assertEquals(8, stdBom.size());

        // 2. Blade server (aggregates blade shells + nested CPUs + nested RAM)
        ServerBlueprint blade = new ServerBlueprint(
                UUID.randomUUID(),
                "Blade 4U",
                id("chassis_4u_blade"),
                id("board_blade_backplane"),
                List.of(),
                List.of(
                        new ServerBlueprint.BlueprintBlade(
                                id("blade_compute"),
                                List.of(id("cpu_1"), id("cpu_1")),
                                List.of(id("ram_1"), id("ram_1"))
                        ),
                        new ServerBlueprint.BlueprintBlade(
                                id("blade_compute"),
                                List.of(id("cpu_1")),
                                List.of(id("ram_1"), id("ram_2"))
                        )
                ),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                Optional.empty(),
                0
        );
        Map<Identifier, Integer> bladeBom = blade.computeRequiredComponents();
        assertEquals(1, bladeBom.get(id("chassis_4u_blade")));
        assertEquals(1, bladeBom.get(id("board_blade_backplane")));
        assertEquals(2, bladeBom.get(id("blade_compute")));
        assertEquals(3, bladeBom.get(id("cpu_1")));
        assertEquals(3, bladeBom.get(id("ram_1")));
        assertEquals(1, bladeBom.get(id("ram_2")));
        assertEquals(6, bladeBom.size());

        // 3. 4U top-loader storage cluster
        List<ServerBlueprint.BlueprintDriveEntry> drives = new java.util.ArrayList<>();
        for (int bay = 0; bay < 60; bay++) {
            drives.add(new ServerBlueprint.BlueprintDriveEntry(bay, id("hdd_lff_1")));
        }
        ServerBlueprint topLoader = new ServerBlueprint(
                UUID.randomUUID(),
                "TopLoader 60",
                id("chassis_4u_storage_cluster"),
                id("board_storage_backplane"),
                List.of(id("cpu_storage")),
                List.of(),
                List.of(id("ram_ecc"), id("ram_ecc")),
                List.of(),
                List.of(id("card_hba_sas_32"), id("card_hba_sas_32")),
                List.of(id("front_fan"), id("front_bay_lff"), id("front_bay_lff"), id("front_blank")),
                drives,
                Optional.of(id("bezel_supermicro")),
                -10
        );
        Map<Identifier, Integer> tlBom = topLoader.computeRequiredComponents();
        assertEquals(1, tlBom.get(id("chassis_4u_storage_cluster")));
        assertEquals(1, tlBom.get(id("board_storage_backplane")));
        assertEquals(1, tlBom.get(id("cpu_storage")));
        assertEquals(2, tlBom.get(id("ram_ecc")));
        assertEquals(2, tlBom.get(id("card_hba_sas_32")));
        assertEquals(1, tlBom.get(id("front_fan")));
        assertEquals(2, tlBom.get(id("front_bay_lff")));
        assertEquals(1, tlBom.get(id("front_blank")));
        assertEquals(60, tlBom.get(id("hdd_lff_1")));
        assertEquals(1, tlBom.get(id("bezel_supermicro")));
    }

    @Test
    void isEligibleBlankComponentRejectsBoundDrivesBuiltServersPopulatedBladesAndCustomComponents() {
        assertTrue(ServerBenchBlueprintService.isEligibleBlankComponent(false, false, false, false));
        assertFalse(ServerBenchBlueprintService.isEligibleBlankComponent(true, false, false, false));
        assertFalse(ServerBenchBlueprintService.isEligibleBlankComponent(false, true, false, false));
        assertFalse(ServerBenchBlueprintService.isEligibleBlankComponent(false, false, true, false));
        assertFalse(ServerBenchBlueprintService.isEligibleBlankComponent(false, false, false, true));
    }

    @Test
    void computeMissingDeficitScalesCorrectlyAcrossBatchMultipliers() {
        // Need 3 per unit, have 5 in network + 2 in inventory = 7 total.
        assertEquals(0L, ServerBenchBlueprintService.computeMissingDeficit(3, 1, 5L, 2)); // 3 - 7 -> 0
        assertEquals(0L, ServerBenchBlueprintService.computeMissingDeficit(3, 2, 5L, 2)); // 6 - 7 -> 0
        assertEquals(5L, ServerBenchBlueprintService.computeMissingDeficit(3, 4, 5L, 2)); // 12 - 7 -> 5
        assertEquals(17L, ServerBenchBlueprintService.computeMissingDeficit(3, 8, 5L, 2)); // 24 - 7 -> 17

        assertEquals(1, ServerBenchBlueprintService.normalizeBatchMultiplier(1));
        assertEquals(2, ServerBenchBlueprintService.normalizeBatchMultiplier(2));
        assertEquals(4, ServerBenchBlueprintService.normalizeBatchMultiplier(4));
        assertEquals(8, ServerBenchBlueprintService.normalizeBatchMultiplier(8));
        assertEquals(1, ServerBenchBlueprintService.normalizeBatchMultiplier(3));

        ServerBlueprint bp = new ServerBlueprint(
                UUID.randomUUID(),
                "Deficit",
                id("chassis_1u"),
                id("board_1"),
                List.of(),
                List.of(),
                List.of(id("ram_1"), id("ram_1"), id("ram_1")),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                Optional.empty(),
                0
        );
        ServerBenchBlueprintService.BlueprintAvailabilitySnapshot snapX4 =
                ServerBenchBlueprintService.computeAvailability(
                        bp,
                        Map.of(id("chassis_1u"), 4L, id("board_1"), 4L, id("ram_1"), 5L),
                        Map.of(id("ram_1"), 2),
                        Set.of(id("ram_1")),
                        4
                );
        assertFalse(snapX4.ready());
        assertEquals(1, snapX4.totalMissingTypes());
        assertEquals(5L, snapX4.totalMissingUnits());
    }

    @Test
    void topologyRegistersServerBenchSwitchPortPersistsRoundTripAndCleansUpOnRemoval() {
        InMemoryGraph graph = new InMemoryGraph();
        NetworkTopologyService topo = new NetworkTopologyService();

        NodePos rackPos = np(0, 64, 0);
        NodePos cablePos = np(1, 64, 0);
        NodePos benchPos = np(2, 64, 0);

        graph.racks.put(rackPos, Direction.NORTH);
        RackState rack = new RackState(1L);
        rack.place(0, RackModuleSpec.networkSwitch(10L, 1, 8, 200, 10, 10, 50));
        rack.place(1, RackModuleSpec.server(11L, ServerFrontVariant.STORAGE, 1, 1, 20, 20, 40, null, 0L, 0L));
        ManagedNetwork net = topo.onNodePlaced(rackPos, true, rack, graph);
        assertNotNull(net);

        graph.cables.add(cablePos);
        topo.onNodePlaced(cablePos, false, null, graph);

        // Baseline: 1 server (1 port), 0 benches.
        int basePorts = net.getState().getTotalPortsUsed();
        assertEquals(0, net.getState().getTerminalCount());

        // Attach server_bench on network -> consumes +1 Switch-Port.
        graph.benches.add(benchPos);
        topo.onNodePlaced(benchPos, false, null, graph);
        topo.upsertServerBench(benchPos);
        assertEquals(1, topo.getServerBenches().size());
        assertTrue(topo.getServerBenches().contains(benchPos));
        assertEquals(1, net.getState().getTerminalCount());
        assertEquals(basePorts + 1, net.getState().getTotalPortsUsed());

        // Persist & JSON round-trip ResearchAndRouterSavedRecord.
        de.mts.beyondstorage.core.resource.ResourceKeyInterner interner =
                new de.mts.beyondstorage.core.resource.ResourceKeyInterner();
        BeyondStorageSavedData.ResearchAndRouterSavedRecord exported =
                topo.exportResearchAndRoutingMetadata(interner);
        assertEquals(List.of(benchPos), exported.serverBenches());

        JsonElement json = BeyondStorageSavedData.ResearchAndRouterSavedRecord.CODEC
                .encodeStart(JsonOps.INSTANCE, exported)
                .getOrThrow();
        BeyondStorageSavedData.ResearchAndRouterSavedRecord decoded =
                BeyondStorageSavedData.ResearchAndRouterSavedRecord.CODEC
                        .parse(JsonOps.INSTANCE, json)
                        .getOrThrow();
        assertEquals(List.of(benchPos), decoded.serverBenches());

        // Restore into fresh topology service.
        NetworkTopologyService restored = new NetworkTopologyService();
        restored.restoreResearchAndRoutingMetadata(decoded, interner);
        assertEquals(Set.of(benchPos), restored.getServerBenches());

        // Remove server_bench -> port released and set cleaned up.
        topo.removeServerBench(benchPos);
        graph.benches.remove(benchPos);
        topo.onNodeRemoved(benchPos, graph);
        assertTrue(topo.getServerBenches().isEmpty());
        assertEquals(0, net.getState().getTerminalCount());
        assertEquals(basePorts, net.getState().getTotalPortsUsed());
    }
}
