package de.mts.beyondstorage.neoforge.hotfix;

import de.mts.beyondstorage.core.compute.ComputePoolState;
import de.mts.beyondstorage.core.crafting.JobStatus;
import de.mts.beyondstorage.core.crafting.PlanValidity;
import de.mts.beyondstorage.core.crafting.RecipeEntry;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.rack.CoolingMode;
import de.mts.beyondstorage.core.rack.RackModuleSpec;
import de.mts.beyondstorage.core.rack.RackState;
import de.mts.beyondstorage.core.rack.ServerFrontVariant;
import de.mts.beyondstorage.core.research.EnergyClass;
import de.mts.beyondstorage.core.research.KernelStatus;
import de.mts.beyondstorage.core.research.ResearchManager;
import de.mts.beyondstorage.core.research.ResearchStartResult;
import de.mts.beyondstorage.core.research.ResearchTier;
import de.mts.beyondstorage.core.resource.ResourceKeyInterner;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.neoforge.block.GateMode;
import de.mts.beyondstorage.neoforge.client.locator.ServerLocatorBeaconManager;
import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.component.GateConfigComponent;
import de.mts.beyondstorage.neoforge.crafting.IngredientCanonicalResolver;
import de.mts.beyondstorage.neoforge.data.research.ResearchProfileDefinition;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.network.ResearchBayTelemetryPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalComputeDeltaPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalHeaderSnapshot;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalStorageDeltaPayload;
import de.mts.beyondstorage.neoforge.network.terminal.TerminalTopologyDeltaPayload;
import de.mts.beyondstorage.neoforge.research.ResearchStationBridge;
import de.mts.beyondstorage.neoforge.research.exotic.ExoticCostAdapterRegistry;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.ManagedNetwork;
import de.mts.beyondstorage.neoforge.runtime.NetworkTopologyService;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import de.mts.beyondstorage.neoforge.runtime.ResourceVariantRegistry;
import de.mts.beyondstorage.neoforge.runtime.TopologyGraphAccess;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Headless, strictly FML-free JUnit 5 verification suite for Hotfix 3.0B2-C.
 */
class Hotfix30B2CTest {
    private static final Identifier OVERWORLD = Identifier.withDefaultNamespace("overworld");
    private static final Identifier NETHER = Identifier.withDefaultNamespace("the_nether");

    private static Identifier mc(String path) {
        return Identifier.withDefaultNamespace(path);
    }

    private static Identifier bs(String path) {
        return Identifier.fromNamespaceAndPath("beyondstorage", path);
    }

    private static NodePos np(int x, int y, int z) {
        return NodePos.of("minecraft:overworld", x, y, z);
    }

    private static RegistryFriendlyByteBuf newRegBuf() {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
    }

    private static final class InMemoryMultiNetGraph implements TopologyGraphAccess {
        final Set<NodePos> nodes = new HashSet<>();
        final Map<NodePos, Direction> racks = new HashMap<>();
        final Map<NodePos, EnumSet<Direction>> busSides = new HashMap<>();

        void addRack(NodePos pos, Direction facing) {
            this.nodes.add(pos);
            this.racks.put(pos, facing);
        }

        void addNode(NodePos pos) {
            this.nodes.add(pos);
        }

        void setBus(NodePos pos, Direction side, boolean attached) {
            if (attached) {
                this.busSides.computeIfAbsent(pos, k -> EnumSet.noneOf(Direction.class)).add(side);
            } else {
                EnumSet<Direction> set = this.busSides.get(pos);
                if (set != null) {
                    set.remove(side);
                    if (set.isEmpty()) {
                        this.busSides.remove(pos);
                    }
                }
            }
        }

        @Override
        public boolean isNetworkNode(NodePos pos) {
            return this.nodes.contains(pos);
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
        public boolean rackHasCoolingTower(NodePos pos) {
            return false;
        }

        @Override
        public boolean hasGateOnSide(NodePos pos, Direction side) {
            EnumSet<Direction> set = this.busSides.get(pos);
            return set != null && set.contains(side);
        }
    }

    @Test
    void researchBayStage2CollectorReturnsFurnaceAndWaferPressLoadedOrUnloadedAndZeroCraftingTableRecipes() {
        ResearchProfileDefinition craftingProfile = new ResearchProfileDefinition(
                Optional.of(mc("crafting_table")), Optional.of(mc("crafting")), Optional.empty(),
                true, 1, "A", 1, 20L, 0L, 0L, 256L, 1.5, 1.0, List.of(), Optional.empty()
        );
        ResearchProfileDefinition furnaceProfile = new ResearchProfileDefinition(
                Optional.of(mc("furnace")), Optional.of(mc("smelting")), Optional.empty(),
                true, 2, "B", 2, 30L, 40L, 0L, 512L, 2.0, 1.25, List.of(), Optional.empty()
        );
        ResearchProfileDefinition pressProfile = new ResearchProfileDefinition(
                Optional.of(bs("wafer_press")), Optional.of(bs("wafer_pressing")), Optional.empty(),
                true, 2, "B", 2, 35L, 55L, 0L, 768L, 2.5, 1.5, List.of(), Optional.empty()
        );
        List<ResearchProfileDefinition> profiles = List.of(craftingProfile, furnaceProfile, pressProfile);

        NetworkTopologyService topo = new NetworkTopologyService();
        ResourceVariantRegistry variants = new ResourceVariantRegistry(new ResourceKeyInterner());

        ResearchStationBridge.PreviewEvaluation evalCraft = ResearchStationBridge.evaluateStation(
                mc("crafting_table"), profiles, ScalingSnapshot.DEFAULT, ExoticCostAdapterRegistry.SHARED, topo
        );
        ResearchStationBridge.PreviewEvaluation evalFurnace = ResearchStationBridge.evaluateStation(
                mc("furnace"), profiles, ScalingSnapshot.DEFAULT, ExoticCostAdapterRegistry.SHARED, topo
        );
        ResearchStationBridge.PreviewEvaluation evalPress = ResearchStationBridge.evaluateStation(
                bs("wafer_press"), profiles, ScalingSnapshot.DEFAULT, ExoticCostAdapterRegistry.SHARED, topo
        );

        assertEquals(ResearchTier.TIER_1_DIRECT, evalCraft.researchTier());
        assertEquals(ResearchTier.TIER_2_RECIPE_ANALYSIS, evalFurnace.researchTier());
        assertEquals(ResearchTier.TIER_2_RECIPE_ANALYSIS, evalPress.researchTier());

        short kCraft = evalCraft.kernelSpec().getKernelId();
        short kFurnace = evalFurnace.kernelSpec().getKernelId();
        short kPress = evalPress.kernelSpec().getKernelId();

        long rawIron = variants.internPlainItem(mc("raw_iron"));
        long ironIngot = variants.internPlainItem(mc("iron_ingot"));
        long rawChicken = variants.internPlainItem(mc("chicken"));
        long cookedChicken = variants.internPlainItem(mc("cooked_chicken"));
        long oakPlanks = variants.internPlainItem(mc("oak_planks"));
        long stick = variants.internPlainItem(mc("stick"));
        long boule = variants.internPlainItem(bs("monosilicon_boule"));
        long wafer = variants.internPlainItem(bs("silicon_wafer"));

        int rStick = topo.getOrAllocateRecipeId(kCraft, "minecraft:stick");
        int rIron = topo.getOrAllocateRecipeId(kFurnace, "minecraft:iron_ingot_from_smelting_raw_iron");
        int rChicken = topo.getOrAllocateRecipeId(kFurnace, "minecraft:cooked_chicken");
        int rWafer = topo.getOrAllocateRecipeId(kPress, "beyondstorage:wafer_pressing/silicon_wafer");

        NetworkState netState = new NetworkState(1L);
        ComputePoolState pool = netState.getComputePool();
        pool.reconfigureTotals(16, 1, 0, 0, 8_192L, 2, 10_000L, 10_000L, 0);

        ResearchManager rm = netState.getResearchManager();
        rm.applyConfigUpdate(evalCraft.kernelSpec(), pool);
        rm.applyConfigUpdate(evalFurnace.kernelSpec(), pool);
        rm.applyConfigUpdate(evalPress.kernelSpec(), pool);

        netState.getRecipeTable().register(new RecipeEntry(
                rStick, kCraft, 0L, new long[]{oakPlanks}, new long[]{2L}, stick, 4L, 1, 10, 50L, 10, 16L
        ));
        netState.getRecipeTable().register(new RecipeEntry(
                rIron, kFurnace, 0L, new long[]{rawIron}, new long[]{1L}, ironIngot, 1L, 1, 200, 1_000L, 25, 32L
        ));
        netState.getRecipeTable().register(new RecipeEntry(
                rChicken, kFurnace, 0L, new long[]{rawChicken}, new long[]{1L}, cookedChicken, 1L, 1, 200, 1_000L, 25, 32L
        ));
        netState.getRecipeTable().register(new RecipeEntry(
                rWafer, kPress, 0L, new long[]{boule}, new long[]{1L}, wafer, 4L, 1, 40, 800L, 30, 32L
        ));

        // Complete hardware research on all three stations (Crafting Table = Stage 1, Furnace + Wafer Press = Stage 2)
        for (short kId : List.of(kCraft, kFurnace, kPress)) {
            assertEquals(ResearchStartResult.OK, rm.startHardwareAnalysis(kId, pool));
            assertTrue(rm.tick(pool, true));
            assertTrue(rm.isKernelResearched(kId));
            assertEquals(KernelStatus.LOADED, rm.getKernelStatus(kId));
        }

        // Unload Wafer Press so we verify BOTH LOADED (Furnace) and UNLOADED (Wafer Press) Stage-2 kernels are collected
        assertTrue(rm.unloadKernel(kPress, pool));
        assertEquals(KernelStatus.UNLOADED, rm.getKernelStatus(kPress));

        // Unlock Cooked Chicken via Stage-2 recipe analysis
        assertEquals(ResearchStartResult.OK, rm.startRecipeAnalysis(kFurnace, rChicken, 40L, 100, pool));
        assertTrue(rm.tick(pool, true));
        assertTrue(rm.isRecipeUnlocked(kFurnace, rChicken));

        List<ResearchBayTelemetryPayload.RecipeUiEntry> collected = ResearchStationBridge.collectResearchedStage2Recipes(
                netState, topo, variants, profiles, ScalingSnapshot.DEFAULT
        );

        assertEquals(3, collected.size(), "Must collect 2 Furnace + 1 Wafer Press recipes and 0 Crafting Table recipes");
        assertTrue(collected.stream().noneMatch(e -> e.kernelId() == kCraft),
                "Stage-1 Crafting Table kernel must NEVER appear in Stage-2 collector");

        List<ResearchBayTelemetryPayload.RecipeUiEntry> furnaceEntries =
                collected.stream().filter(e -> e.kernelId() == kFurnace).toList();
        List<ResearchBayTelemetryPayload.RecipeUiEntry> pressEntries =
                collected.stream().filter(e -> e.kernelId() == kPress).toList();
        assertEquals(2, furnaceEntries.size());
        assertEquals(1, pressEntries.size());

        for (ResearchBayTelemetryPayload.RecipeUiEntry fe : furnaceEntries) {
            assertEquals("Furnace", fe.machineName());
            assertEquals(40L, fe.requiredGcu());
        }
        assertTrue(furnaceEntries.stream().anyMatch(e -> e.recipeId() == rChicken && e.unlocked()));
        assertTrue(furnaceEntries.stream().anyMatch(e -> e.recipeId() == rIron && !e.unlocked()));

        ResearchBayTelemetryPayload.RecipeUiEntry pe = pressEntries.getFirst();
        assertEquals("Wafer Press", pe.machineName());
        assertEquals(rWafer, pe.recipeId());
        assertEquals(55L, pe.requiredGcu());
        assertFalse(pe.unlocked());

        // Also verify unbound EXTERNAL_GATE source formatting helper and FML-free tag alternative resolution
        assertEquals("Furnace (No Gate)", BeyondStorageRuntimeManager.formatUnboundMachineSourceLabel(mc("furnace"), kFurnace));
        assertEquals("Wafer Press (No Gate)", BeyondStorageRuntimeManager.formatUnboundMachineSourceLabel(bs("wafer_press"), kPress));

        List<Identifier> alts = IngredientCanonicalResolver.resolveAlternativeIds(List.of(
                Identifier.fromNamespaceAndPath("othermod", "tin_ingot"),
                bs("silicon_wafer"),
                mc("oak_planks"),
                mc("acacia_planks"),
                mc("oak_planks")
        ));
        assertEquals(List.of(
                mc("acacia_planks"),
                mc("oak_planks"),
                bs("silicon_wafer"),
                Identifier.fromNamespaceAndPath("othermod", "tin_ingot")
        ), alts);

        Map<Long, Long> mergedAmounts = new LinkedHashMap<>();
        Map<Long, List<Long>> mergedAlts = new LinkedHashMap<>();
        long kAcacia = variants.internPlainItem(mc("acacia_planks"));
        long kOak = variants.internPlainItem(mc("oak_planks"));
        IngredientCanonicalResolver.addMergedInputWithAlternatives(mergedAmounts, mergedAlts, new long[]{kAcacia, kOak}, 3L);
        IngredientCanonicalResolver.MergedInputsWithAlternatives merged =
                IngredientCanonicalResolver.toMergedInputsWithAlternatives(mergedAmounts, mergedAlts);
        assertTrue(merged.hasAlternatives());
        assertArrayEquals(new int[]{0, 2}, merged.altOffsets());
        assertArrayEquals(new long[]{kAcacia, kOak}, merged.altKeys());
    }

    @Test
    void topologyPortBreakdownMaintainsExactSumInvariantAcrossMultiNetworkAndCableBusSplits() {
        InMemoryMultiNetGraph graph = new InMemoryMultiNetGraph();
        NetworkTopologyService topo = new NetworkTopologyService();

        // Network A: 2 racks (rackLinkPorts = 1), 3 server/module ports (2 servers + 1 rack KVM),
        // 2 cable-bus gates, 1 terminal, 1 AP, 1 extractor, 1 research bay, 1 server bench
        NodePos rackA1Pos = np(0, 64, 0);
        NodePos rackA2Pos = np(1, 64, 0);
        NodePos cableAPos = np(2, 64, 0);
        NodePos termAPos = np(2, 65, 0);
        NodePos apAPos = np(2, 64, 1);
        NodePos extAPos = np(1, 65, 0);
        NodePos bayAPos = np(0, 65, 0);
        NodePos benchAPos = np(0, 64, -1);

        RackState rackA1 = new RackState(topo.allocateRackId());
        rackA1.place(0, RackModuleSpec.networkSwitch(topo.allocateModuleId(), 1, 32, 256, 10, 20, 50));
        rackA1.place(1, RackModuleSpec.server(topo.allocateModuleId(), ServerFrontVariant.STORAGE, 2, 1, 10, 20, 40, 1L));
        rackA1.place(3, RackModuleSpec.terminal(topo.allocateModuleId(), 1, 15, 5, 10));

        RackState rackA2 = new RackState(topo.allocateRackId());
        rackA2.place(0, RackModuleSpec.server(topo.allocateModuleId(), ServerFrontVariant.COMPUTE, 2, 1, 10, 20, 40, 2L));

        graph.addRack(rackA1Pos, Direction.NORTH);
        graph.addRack(rackA2Pos, Direction.NORTH);
        for (NodePos p : List.of(cableAPos, termAPos, apAPos, extAPos, bayAPos, benchAPos)) {
            graph.addNode(p);
        }

        topo.onNodePlaced(rackA1Pos, true, rackA1, graph);
        topo.onNodePlaced(rackA2Pos, true, rackA2, graph);
        topo.onNodePlaced(cableAPos, false, null, graph);

        topo.upsertTerminal(termAPos);
        topo.onNodePlaced(termAPos, false, null, graph);

        topo.upsertAccessPoint(apAPos, 8, 60);
        topo.onNodePlaced(apAPos, false, null, graph);

        topo.getOrCreateExtractor(extAPos, 0L);
        topo.onNodePlaced(extAPos, false, null, graph);

        topo.upsertResearchBay(bayAPos);
        topo.onNodePlaced(bayAPos, false, null, graph);

        topo.upsertServerBench(benchAPos);
        topo.onNodePlaced(benchAPos, false, null, graph);

        // Attach 2 gates onto cableAPos (DOWN and NORTH)
        for (Direction side : List.of(Direction.DOWN, Direction.NORTH)) {
            graph.setBus(cableAPos, side, true);
            topo.onGateAttached(new NetworkTopologyService.GateNodeMeta(
                    topo.allocateGateId(), cableAPos, GateMode.IMPORTER, 0,
                    List.of(), false, 0L, side, GateConfigComponent.FILTER_MODE_WHITELIST
            ), graph);
        }

        // Network B ( initially bridged to Network A at bridgePos (3,64,0), then split via clamp-face gate! )
        NodePos bridgePos = np(3, 64, 0);
        NodePos rackBPos = np(4, 64, 0);
        NodePos cableBPos = np(5, 64, 0);
        NodePos termBPos = np(5, 65, 0);

        RackState rackB = new RackState(topo.allocateRackId());
        rackB.place(0, RackModuleSpec.networkSwitch(topo.allocateModuleId(), 1, 32, 256, 10, 20, 50));
        rackB.place(1, RackModuleSpec.server(topo.allocateModuleId(), ServerFrontVariant.GPU, 2, 1, 10, 20, 40, 3L));

        graph.addNode(bridgePos);
        graph.addRack(rackBPos, Direction.NORTH);
        graph.addNode(cableBPos);
        graph.addNode(termBPos);

        topo.onNodePlaced(bridgePos, false, null, graph);
        topo.onNodePlaced(rackBPos, true, rackB, graph);
        topo.onNodePlaced(cableBPos, false, null, graph);
        topo.upsertTerminal(termBPos);
        topo.onNodePlaced(termBPos, false, null, graph);

        // Attach 4 gates on cableBPos (NORTH, SOUTH, EAST, DOWN)
        for (Direction side : List.of(Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.DOWN)) {
            graph.setBus(cableBPos, side, true);
            topo.onGateAttached(new NetworkTopologyService.GateNodeMeta(
                    topo.allocateGateId(), cableBPos, GateMode.EXPORTER, 0,
                    List.of(), false, 0L, side, GateConfigComponent.FILTER_MODE_BLACKLIST
            ), graph);
        }

        // While merged into 1 network, verify exact port breakdown sum invariant
        ManagedNetwork merged = topo.getNetworkAt(rackA1Pos);
        assertNotNull(merged);
        assertEquals(merged.getNetworkId(), topo.getNetworkAt(rackBPos).getNetworkId());
        NetworkTopologyService.PortBreakdown mergedPb = topo.computePortBreakdown(merged);
        assertEquals(mergedPb.portsUsed(), mergedPb.sumComponents(),
                "Merged network PortBreakdown components must sum to exact portsUsed");
        assertEquals(6, mergedPb.gateCount());

        // Now split Network A and Network B by attaching a clamp-face gate on bridgePos facing EAST (towards rackBPos)
        // plus register an orphan rackless gate far away at (100,64,100) to guarantee orphan gates never leak either!
        NodePos orphanCable = np(100, 64, 100);
        graph.addNode(orphanCable);
        topo.onNodePlaced(orphanCable, false, null, graph);
        topo.upsertGate(new NetworkTopologyService.GateNodeMeta(
                topo.allocateGateId(), orphanCable, GateMode.IMPORTER, 0,
                List.of(), false, 0L, Direction.UP, GateConfigComponent.FILTER_MODE_WHITELIST
        ));

        graph.setBus(bridgePos, Direction.EAST, true);
        topo.onGateAttached(new NetworkTopologyService.GateNodeMeta(
                topo.allocateGateId(), bridgePos, GateMode.SUBNET_UPLINK, 0,
                List.of(), false, 0L, Direction.EAST, GateConfigComponent.FILTER_MODE_WHITELIST
        ), graph);

        ManagedNetwork netA = topo.getNetworkAt(rackA1Pos);
        ManagedNetwork netB = topo.getNetworkAt(rackBPos);
        assertNotNull(netA);
        assertNotNull(netB);
        assertNotEquals(netA.getNetworkId(), netB.getNetworkId());

        NetworkTopologyService.PortBreakdown pbA = topo.computePortBreakdown(netA);
        NetworkTopologyService.PortBreakdown pbB = topo.computePortBreakdown(netB);

        // Network A has 2 gates on cableAPos + 1 clamp-face gate on bridgePos = 3 gates (0 leakage from Net B's 4 gates or orphan!)
        assertEquals(1, pbA.rackLinkPorts());
        assertEquals(3, pbA.serverPorts()); // 2 servers + 1 rack KVM
        assertEquals(3, pbA.gateCount());
        assertEquals(1, pbA.terminalCount());
        assertEquals(1, pbA.accessPointCount());
        assertEquals(1, pbA.extractorCount());
        assertEquals(1, pbA.researchBayCount());
        assertEquals(1, pbA.serverBenchCount());
        assertEquals(pbA.portsUsed(), pbA.sumComponents(), "Network A PortBreakdown must match portsUsed exactly");

        // Network B has 1 rack (0 link ports), 1 server (1 server port), 4 gates on cableBPos, 1 terminal
        assertEquals(0, pbB.rackLinkPorts());
        assertEquals(1, pbB.serverPorts());
        assertEquals(4, pbB.gateCount(), "Network B must only see its own 4 gates");
        assertEquals(1, pbB.terminalCount());
        assertEquals(0, pbB.accessPointCount());
        assertEquals(0, pbB.extractorCount());
        assertEquals(0, pbB.researchBayCount());
        assertEquals(0, pbB.serverBenchCount());
        assertEquals(pbB.portsUsed(), pbB.sumComponents(), "Network B PortBreakdown must match portsUsed exactly");
    }

    @Test
    void serverUtilizationViewSortsDeterministicallyByDriveBwThenStorageFillThenHeatThenRackAndBaseU() {
        BlockPos p1 = new BlockPos(0, 64, 0);
        BlockPos p2 = new BlockPos(2, 64, 0);

        // 1. Highest Drive-BW utilization: 80% (800 / 1000)
        TerminalTopologyDeltaPayload.ServerUtilizationView highBw =
                new TerminalTopologyDeltaPayload.ServerUtilizationView(
                        101L, 5L, p1, Direction.NORTH, (byte) 4, (byte) 4, "4U Storage Server",
                        ServerFrontVariant.STORAGE, 800L, 1_000L, 100L, 1_000L, 50, 200
                );
        // 2. Tied 50% Drive-BW, higher Storage fill: 90% (900 / 1000)
        TerminalTopologyDeltaPayload.ServerUtilizationView midBwHighFill =
                new TerminalTopologyDeltaPayload.ServerUtilizationView(
                        102L, 4L, p2, Direction.EAST, (byte) 0, (byte) 4, "4U Storage Cluster",
                        ServerFrontVariant.STORAGE, 500L, 1_000L, 900L, 1_000L, 40, 200
                );
        // 3. Tied 50% Drive-BW, 30% Storage fill, higher Heat: 180 HU
        TerminalTopologyDeltaPayload.ServerUtilizationView midBwLowFillHot =
                new TerminalTopologyDeltaPayload.ServerUtilizationView(
                        103L, 3L, p1, Direction.SOUTH, (byte) 8, (byte) 2, "2U GPU Server",
                        ServerFrontVariant.GPU, 500L, 1_000L, 300L, 1_000L, 180, 250
                );
        // 4. Tied 50% Drive-BW, 30% Storage fill, lower Heat: 90 HU, rackId=2, baseU=0
        TerminalTopologyDeltaPayload.ServerUtilizationView midBwLowFillCoolRack2U0 =
                new TerminalTopologyDeltaPayload.ServerUtilizationView(
                        104L, 2L, p1, Direction.WEST, (byte) 0, (byte) 2, "2U Compute Server",
                        ServerFrontVariant.COMPUTE, 500L, 1_000L, 300L, 1_000L, 90, 200
                );
        // 5. Exact tie on BW/fill/heat, rackId=2, baseU=4 -> comes after baseU=0
        TerminalTopologyDeltaPayload.ServerUtilizationView midBwLowFillCoolRack2U4 =
                new TerminalTopologyDeltaPayload.ServerUtilizationView(
                        105L, 2L, p1, Direction.WEST, (byte) 4, (byte) 2, "2U Compute Server",
                        ServerFrontVariant.COMPUTE, 500L, 1_000L, 300L, 1_000L, 90, 200
                );
        // 6. 0% Drive-BW (0 cap), 0% Storage fill (0 cap), 120 HU compute-only blade
        TerminalTopologyDeltaPayload.ServerUtilizationView computeZeroStorage =
                new TerminalTopologyDeltaPayload.ServerUtilizationView(
                        106L, 1L, p2, Direction.NORTH, (byte) 0, (byte) 4, "4U Blade Chassis",
                        ServerFrontVariant.BLADE, 0L, 0L, 0L, 0L, 120, 400
                );

        List<TerminalTopologyDeltaPayload.ServerUtilizationView> sorted =
                TerminalTopologyDeltaPayload.sortServersByUtilization(List.of(
                        computeZeroStorage,
                        midBwLowFillCoolRack2U4,
                        midBwLowFillHot,
                        highBw,
                        midBwLowFillCoolRack2U0,
                        midBwHighFill
                ));

        assertEquals(
                List.of(101L, 102L, 103L, 104L, 105L, 106L),
                sorted.stream().map(TerminalTopologyDeltaPayload.ServerUtilizationView::moduleId).toList()
        );
    }

    @Test
    void serverLocatorBeaconManagerTogglesSwitchesComputesBoundsAndAutoClearsOnDimensionChange() {
        ServerLocatorBeaconManager mgr = new ServerLocatorBeaconManager();
        BlockPos rackPosA = new BlockPos(10, 64, -20);
        BlockPos rackPosB = new BlockPos(14, 64, -20);

        assertFalse(mgr.isActive());
        assertNull(mgr.getActiveTarget());

        // 1. Toggle rack ON, then same rack OFF
        assertTrue(mgr.toggleRack(rackPosA, OVERWORLD, "Rack #1"));
        assertTrue(mgr.isActive());
        assertTrue(mgr.isActiveForRack(rackPosA));
        assertFalse(mgr.isActiveForRack(rackPosB));
        assertFalse(mgr.isActiveForServer(rackPosA, 0));

        AABB rackBounds = ServerLocatorBeaconManager.computeWorldBounds(mgr.getActiveTarget());
        assertEquals(10.0 - 0.015, rackBounds.minX, 1e-6);
        assertEquals(64.0 - 0.015, rackBounds.minY, 1e-6);
        assertEquals(-20.0 - 0.015, rackBounds.minZ, 1e-6);
        assertEquals(11.0 + 0.015, rackBounds.maxX, 1e-6);
        assertEquals(65.0 + 0.015, rackBounds.maxY, 1e-6);
        assertEquals(-19.0 + 0.015, rackBounds.maxZ, 1e-6);

        assertFalse(mgr.toggleRack(rackPosA, OVERWORLD, "Rack #1"), "Second click on same rack must toggle OFF");
        assertFalse(mgr.isActive());

        // 2. Switch from RACK -> SERVER (baseU=4, heightU=4, facing EAST) -> another SERVER (baseU=8) -> toggle OFF
        assertTrue(mgr.toggleRack(rackPosA, OVERWORLD, "Rack #1"));
        assertTrue(mgr.toggleServer(rackPosA, Direction.EAST, 4, 4, OVERWORLD, "4U Storage Cluster"));
        assertTrue(mgr.isActive());
        assertFalse(mgr.isActiveForRack(rackPosA));
        assertTrue(mgr.isActiveForServer(rackPosA, 4));
        assertFalse(mgr.isActiveForServer(rackPosA, 8));

        ServerLocatorBeaconManager.BeaconTarget srvTarget = mgr.getActiveTarget();
        assertNotNull(srvTarget);
        assertEquals(ServerLocatorBeaconManager.TargetKind.SERVER, srvTarget.kind());
        AABB srvBounds = ServerLocatorBeaconManager.computeWorldBounds(srvTarget);
        assertEquals(64.0 + (4.0 / 16.0) - 0.008, srvBounds.minY, 1e-6);
        assertEquals(64.0 + (8.0 / 16.0) + 0.008, srvBounds.maxY, 1e-6);
        // Facing EAST -> front pad (+0.018) on maxX, side pad (+0.012) on minX/minZ/maxZ
        assertEquals(10.0 - 0.012, srvBounds.minX, 1e-6);
        assertEquals(11.0 + 0.018, srvBounds.maxX, 1e-6);
        assertEquals(-20.0 - 0.012, srvBounds.minZ, 1e-6);
        assertEquals(-19.0 + 0.012, srvBounds.maxZ, 1e-6);

        // Switch to baseU=8 on same rack
        assertTrue(mgr.toggleServer(rackPosA, Direction.EAST, 8, 2, OVERWORLD, "2U Compute Server"));
        assertFalse(mgr.isActiveForServer(rackPosA, 4));
        assertTrue(mgr.isActiveForServer(rackPosA, 8));

        // Same (pos, baseU) toggles OFF
        assertFalse(mgr.toggleServer(rackPosA, Direction.EAST, 8, 2, OVERWORLD, "2U Compute Server"));
        assertFalse(mgr.isActive());

        // 3. Auto-clear on dimension change or null world observation
        assertTrue(mgr.toggleServer(rackPosB, Direction.SOUTH, 0, 4, OVERWORLD, "4U SXM Server"));
        mgr.onClientDimensionObserved(OVERWORLD);
        assertTrue(mgr.isActive(), "Observing matching dimension must preserve beacon");

        mgr.onClientDimensionObserved(NETHER);
        assertFalse(mgr.isActive(), "Changing dimension must auto-clear beacon");

        assertTrue(mgr.toggleRack(rackPosB, OVERWORLD, "Rack #2"));
        mgr.onClientDimensionObserved(null);
        assertFalse(mgr.isActive(), "Leaving world (null dimension) must auto-clear beacon");
    }

    @Test
    void uiNumberFormatterFormatsLargeTerabyteRamPoolsCompactCountsBatchMultipliersAndJobTicks() {
        // 32 GB = 32 * 1024 = 32,768 MB; 116.4 TB = round(116.4 * 1,048,576) = 122,054,246 MB
        long used32Gb = 32L * 1_024L;
        long total116_4Tb = Math.round(116.4 * 1_048_576.0);

        assertEquals("32 GB", UiNumberFormatter.formatRamCompact(used32Gb));
        assertEquals("116.4 TB", UiNumberFormatter.formatRamCompact(total116_4Tb));
        assertEquals("32 GB / 116.4 TB", UiNumberFormatter.formatRamPairCompact(used32Gb, total116_4Tb));

        assertEquals("28.4K", UiNumberFormatter.formatCompact(28_356L));
        assertEquals("×10.0K", UiNumberFormatter.formatBatchMultiplier(10_000L));
        assertEquals("×1", UiNumberFormatter.formatBatchMultiplier(1L));

        assertEquals("50 ms (1t)", UiNumberFormatter.formatJobElapsedTicks(1L));
        assertEquals("2.4 s", UiNumberFormatter.formatJobElapsedTicks(48L));
    }

    @Test
    void hotfix30B2CPayloadStreamCodecsRoundTripAllNewFields() {
        TerminalHeaderSnapshot header = new TerminalHeaderSnapshot(9L, true, false, false, true, false, -1, 0, 120L);

        // 1. TerminalStorageDeltaPayload with latched IN/OUT/TOTAL/MAX Switch BW & Drive BW
        TerminalStorageDeltaPayload storage = new TerminalStorageDeltaPayload(
                header,
                List.of(new TerminalStorageDeltaPayload.StorageEntryView(
                        11L, ResourceKind.ITEM, mc("oak_log"), Optional.empty(), 512L, true, false
                )),
                512L, 65_536L, 4_000L, 128_000L,
                18_000L, 64_000L,
                List.of(new TerminalStorageDeltaPayload.RecentJobSummary(3L, mc("wooden_pickaxe"), ResourceKind.ITEM, JobStatus.RUNNING, 50)),
                List.of(new TerminalStorageDeltaPayload.MiniJobEntry(3L, "Wooden Pickaxe", 1L, 50)),
                12_000L, 6_000L, 18_000L, 64_000L, 15_500L, 32_000L
        );
        RegistryFriendlyByteBuf sBuf = newRegBuf();
        TerminalStorageDeltaPayload.STREAM_CODEC.encode(sBuf, storage);
        TerminalStorageDeltaPayload sDecoded = TerminalStorageDeltaPayload.STREAM_CODEC.decode(sBuf);
        assertEquals(storage, sDecoded);
        assertEquals(12_000L, sDecoded.ingressBwSubUnitsPerTick());
        assertEquals(6_000L, sDecoded.egressBwSubUnitsPerTick());
        assertEquals(15_500L, sDecoded.driveBwUsedSubUnitsPerTick());
        assertEquals(32_000L, sDecoded.driveBwCapacitySubUnitsPerTick());
        assertEquals(0, sBuf.readableBytes());

        // 2. TerminalComputeDeltaPayload with RecentJobView list
        TerminalComputeDeltaPayload compute = new TerminalComputeDeltaPayload(
                header,
                64, 28_356, 1, 128, 12_000, 2,
                122_054_246L, 8_192L, 16_384L, 8_192L, false,
                0, 10_000, 250_000L, 300_000L, 4_096L,
                List.of(),
                List.of(new TerminalComputeDeltaPayload.PinnedPlanView(
                        4L, mc("wooden_pickaxe"), ResourceKind.ITEM, 1L, 256L, PlanValidity.VALID
                )),
                List.of(
                        new TerminalComputeDeltaPayload.RecentJobView(
                                21L, mc("wooden_pickaxe"), ResourceKind.ITEM, 64L, JobStatus.COMPLETED, 1L
                        ),
                        new TerminalComputeDeltaPayload.RecentJobView(
                                20L, bs("silicon_wafer"), ResourceKind.ITEM, 128L, JobStatus.CANCELLED, 35L
                        )
                )
        );
        RegistryFriendlyByteBuf cBuf = newRegBuf();
        TerminalComputeDeltaPayload.STREAM_CODEC.encode(cBuf, compute);
        TerminalComputeDeltaPayload cDecoded = TerminalComputeDeltaPayload.STREAM_CODEC.decode(cBuf);
        assertEquals(compute, cDecoded);
        assertEquals(2, cDecoded.recentJobs().size());
        assertEquals(JobStatus.COMPLETED, cDecoded.recentJobs().getFirst().finalStatus());
        assertEquals(1L, cDecoded.recentJobs().getFirst().elapsedTicks());
        assertEquals(0, cBuf.readableBytes());

        // 3. TerminalTopologyDeltaPayload with serverBenchCount, latched BW, and ServerUtilizationView list
        TerminalTopologyDeltaPayload topology = new TerminalTopologyDeltaPayload(
                header,
                12, 64, 1, 3, 3, 1, 1, 1, 1, 1,
                20_000L, 128_000L, 4_200L, 0L, 0L, false, Long.MAX_VALUE,
                List.of(new TerminalTopologyDeltaPayload.RackHealthView(
                        1L, new BlockPos(0, 64, 0), true, 16, 420, 120, 800, 2_000, 1.0, CoolingMode.FLUID, true, true
                )),
                List.of(),
                true,
                14_000L, 6_000L, 20_000L, 128_000L, 19_000L, 40_000L,
                List.of(new TerminalTopologyDeltaPayload.ServerUtilizationView(
                        77L, 1L, new BlockPos(0, 64, 0), Direction.SOUTH, (byte) 4, (byte) 4,
                        "4U Storage Cluster", ServerFrontVariant.STORAGE,
                        19_000L, 40_000L, 120_000L, 240_000L, 180, 320
                ))
        );
        assertEquals(topology.portsUsed(), topology.sumPortBreakdown());
        RegistryFriendlyByteBuf tBuf = newRegBuf();
        TerminalTopologyDeltaPayload.STREAM_CODEC.encode(tBuf, topology);
        TerminalTopologyDeltaPayload tDecoded = TerminalTopologyDeltaPayload.STREAM_CODEC.decode(tBuf);
        assertEquals(topology, tDecoded);
        assertEquals(1, tDecoded.serverBenchCount());
        assertEquals(1, tDecoded.servers().size());
        assertEquals(Direction.SOUTH, tDecoded.servers().getFirst().rackFacing());
        assertEquals(0, tBuf.readableBytes());

        // 4. ResearchBayTelemetryPayload with kernelId + machineName in RecipeUiEntry
        ResearchBayTelemetryPayload research = new ResearchBayTelemetryPayload(
                new BlockPos(4, 65, -2),
                9L, true, true, false,
                51_200L, 2_500, 1_280L, 65_536L,
                false, false, (short) 0, 0, "", 0L, 0L, 0,
                true, "minecraft:furnace", EnergyClass.CLASS_B_CATALYST_FLUID, ResearchTier.TIER_2_RECIPE_ANALYSIS,
                true, true, ResearchStartResult.ALREADY_RESEARCHED, 30L, 512L, 20_000, 12_500,
                List.of(
                        new ResearchBayTelemetryPayload.RecipeUiEntry(
                                (short) 2, "Furnace", 101, "Cooked Chicken", "minecraft:cooked_chicken", 1L, 40L, true
                        ),
                        new ResearchBayTelemetryPayload.RecipeUiEntry(
                                (short) 3, "Wafer Press", 202, "Silicon Wafer", "beyondstorage:silicon_wafer", 4L, 55L, false
                        )
                ),
                List.of(new ResearchBayTelemetryPayload.KernelUiEntry(
                        (short) 2, "minecraft:furnace", EnergyClass.CLASS_B_CATALYST_FLUID,
                        ResearchTier.TIER_2_RECIPE_ANALYSIS, KernelStatus.LOADED, true, 512L, 20_000, 1
                ))
        );
        RegistryFriendlyByteBuf rBuf = newRegBuf();
        ResearchBayTelemetryPayload.STREAM_CODEC.encode(rBuf, research);
        ResearchBayTelemetryPayload rDecoded = ResearchBayTelemetryPayload.STREAM_CODEC.decode(rBuf);
        assertEquals(research, rDecoded);
        assertEquals("Furnace", rDecoded.recipes().get(0).machineName());
        assertEquals((short) 2, rDecoded.recipes().get(0).kernelId());
        assertEquals("Wafer Press", rDecoded.recipes().get(1).machineName());
        assertEquals((short) 3, rDecoded.recipes().get(1).kernelId());
        assertEquals(0, rBuf.readableBytes());
    }
}
