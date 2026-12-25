package de.mts.beyondstorage.neoforge.crafting;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import de.mts.beyondstorage.core.compute.ComputePoolState;
import de.mts.beyondstorage.core.crafting.CompileStatus;
import de.mts.beyondstorage.core.crafting.CompiledCraftingPlan;
import de.mts.beyondstorage.core.crafting.CraftingGraphCompiler;
import de.mts.beyondstorage.core.crafting.CraftingJobManager;
import de.mts.beyondstorage.core.crafting.JobStatus;
import de.mts.beyondstorage.core.crafting.RecipeEntry;
import de.mts.beyondstorage.core.crafting.RecipeTable;
import de.mts.beyondstorage.core.network.NetworkState;
import de.mts.beyondstorage.core.research.ResearchManager;
import de.mts.beyondstorage.core.resource.ResourceKeyInterner;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import de.mts.beyondstorage.neoforge.block.GateMode;
import de.mts.beyondstorage.neoforge.component.GateConfigComponent;
import de.mts.beyondstorage.neoforge.component.ManualProcessingPattern;
import de.mts.beyondstorage.neoforge.component.ManualProcessingPattern.PatternResourceEntry;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageSavedData;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CraftingPersistenceAndShutdownTest {

    @Test
    void gateConfigComponentAndManualPatternCodecAreBackwardCompatible() {
        Identifier iron = Identifier.withDefaultNamespace("iron_ingot");
        Identifier ingotOut = Identifier.fromNamespaceAndPath("beyondstorage", "silicon_ingot");
        ManualProcessingPattern pattern = new ManualProcessingPattern(
                Identifier.fromNamespaceAndPath("beyondstorage", "bake_silicon"),
                List.of(new PatternResourceEntry(iron, ResourceKind.ITEM, 2L)),
                new PatternResourceEntry(ingotOut, ResourceKind.ITEM, 1L),
                60,
                800L
        );

        GateConfigComponent full = new GateConfigComponent(
                GateMode.CRAFTING_PROVIDER, 5, List.of(iron),
                GateConfigComponent.FILTER_MODE_WHITELIST, List.of(pattern)
        );
        JsonElement encoded = GateConfigComponent.CODEC.encodeStart(JsonOps.INSTANCE, full).getOrThrow();
        GateConfigComponent decoded = GateConfigComponent.CODEC.parse(JsonOps.INSTANCE, encoded).getOrThrow();
        assertEquals(1, decoded.processingPatterns().size());
        assertEquals(pattern, decoded.processingPatterns().getFirst());

        // Legacy JSON missing processing_patterns must default cleanly to List.of()
        JsonObject legacy = encoded.getAsJsonObject().deepCopy();
        legacy.remove("processing_patterns");
        GateConfigComponent fromLegacy = GateConfigComponent.CODEC.parse(JsonOps.INSTANCE, legacy).getOrThrow();
        assertTrue(fromLegacy.processingPatterns().isEmpty());
    }

    @Test
    void savedDataRoundTripsOptionalPinnedPlansAndGatePatterns() {
        ResourceKeyInterner interner = new ResourceKeyInterner();
        long inKey = interner.intern(ResourceKind.ITEM, "minecraft:iron_ingot");
        long outKey = interner.intern(ResourceKind.ITEM, "minecraft:iron_block");

        StoragePool pool = new StoragePool();
        pool.mount(new StoragePartition(1L, ResourceKind.ITEM, 1_000L, 1, 2));
        pool.insert(inKey, 64L, false);

        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(2, 10, 0, 0, 1_024L, 1, 500L, 256L, 0);

        RecipeTable recipes = new RecipeTable();
        recipes.register(new RecipeEntry(
                7, (short) 0, 0L,
                new long[]{inKey}, new long[]{9L}, new long[0],
                outKey, 1L, 1, 4, 20L, 2, 16L
        ));

        ResearchManager research = new ResearchManager();
        CraftingGraphCompiler compiler = new CraftingGraphCompiler();
        CompiledCraftingPlan plan = compiler.compile(101L, outKey, 1L, recipes, pool, compute, research, false);
        assertEquals(CompileStatus.OK, plan.getCompileStatus());

        NetworkState netState = new NetworkState(1L, pool);
        netState.getComputePool().reconfigureTotals(2, 10, 0, 0, 1_024L, 1, 500L, 256L, 0);
        assertTrue(netState.getPinnedPlanCache().pin(plan, netState.getComputePool()));

        List<BeyondStorageSavedData.PinnedPlanRecord> exportedPinned = BeyondStorageSavedData.exportPinnedPlans(netState);
        assertEquals(1, exportedPinned.size());

        ManualProcessingPattern pattern = new ManualProcessingPattern(
                Identifier.fromNamespaceAndPath("beyondstorage", "test_pat"),
                List.of(new PatternResourceEntry(Identifier.withDefaultNamespace("iron_ingot"), ResourceKind.ITEM, 1L)),
                new PatternResourceEntry(Identifier.withDefaultNamespace("iron_nugget"), ResourceKind.ITEM, 9L),
                20,
                50L
        );

        NodePos pos = NodePos.of("minecraft:overworld", 0, 64, 0);
        BeyondStorageSavedData.PersistedGateRecord gateRec = new BeyondStorageSavedData.PersistedGateRecord(
                12L, pos, GateMode.CRAFTING_PROVIDER, 3, List.of(), false, 0L, "north",
                GateConfigComponent.FILTER_MODE_WHITELIST, List.of(pattern)
        );
        BeyondStorageSavedData.NetworkRecord netRec = new BeyondStorageSavedData.NetworkRecord(
                1L, 0L, 100L, Set.of(pos), Set.of(pos), List.of(), List.of(), exportedPinned
        );

        BeyondStorageSavedData saved = new BeyondStorageSavedData(
                2L, 2L, 2L, 2L, 13L, 1L,
                BeyondStorageSavedData.exportInterner(interner),
                List.of(),
                List.of(netRec),
                List.of(gateRec),
                List.of(),
                List.of(),
                List.of(),
                new BeyondStorageSavedData.ResearchAndRouterSavedRecord(
                        1, 8, List.of(), List.of(),
                        List.of(new BeyondStorageSavedData.RecipeBindingRecord(7, (short) 0, "minecraft:crafting|minecraft:iron_block")),
                        List.of()
                )
        );

        JsonElement json = BeyondStorageSavedData.CODEC.encodeStart(JsonOps.INSTANCE, saved).getOrThrow();
        BeyondStorageSavedData restored = BeyondStorageSavedData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();

        assertEquals(1, restored.getNetworks().getFirst().pinnedPlans().size());
        BeyondStorageSavedData.PinnedPlanRecord p = restored.getNetworks().getFirst().pinnedPlans().getFirst();
        assertEquals(101L, p.planId());
        assertEquals(outKey, p.targetKey());
        assertEquals(1L, p.targetAmount());
        assertEquals(List.of(7), p.recipeIds());

        assertEquals(1, restored.getGates().getFirst().processingPatterns().size());
        assertEquals(pattern, restored.getGates().getFirst().processingPatterns().getFirst());

        // Legacy PersistedGateRecord JSON without processing_patterns defaults to empty list
        JsonObject legacyGate = BeyondStorageSavedData.PersistedGateRecord.CODEC
                .encodeStart(JsonOps.INSTANCE, gateRec).getOrThrow().getAsJsonObject();
        legacyGate.remove("processing_patterns");
        BeyondStorageSavedData.PersistedGateRecord decodedLegacyGate =
                BeyondStorageSavedData.PersistedGateRecord.CODEC.parse(JsonOps.INSTANCE, legacyGate).getOrThrow();
        assertTrue(decodedLegacyGate.processingPatterns().isEmpty());
    }

    @Test
    void safeShutdownCancelsAllJobsAndRefundsEscrowBeforeSave() {
        ResourceKeyInterner interner = new ResourceKeyInterner();
        long inKey = interner.intern(ResourceKind.ITEM, "minecraft:iron_ingot");
        long outKey = interner.intern(ResourceKind.ITEM, "minecraft:iron_block");

        StoragePool pool = new StoragePool();
        pool.mount(new StoragePartition(1L, ResourceKind.ITEM, 1_000L, 1, 2));
        pool.insert(inKey, 20L, false);

        ComputePoolState compute = new ComputePoolState();
        compute.reconfigureTotals(2, 10, 0, 0, 1_024L, 1, 500L, 256L, 0);

        RecipeTable recipes = new RecipeTable();
        recipes.register(new RecipeEntry(
                1, (short) 0, 0L,
                new long[]{inKey}, new long[]{9L}, new long[0],
                outKey, 1L, 1, 10, 50L, 2, 16L
        ));

        ResearchManager research = new ResearchManager();
        CraftingGraphCompiler compiler = new CraftingGraphCompiler();
        CompiledCraftingPlan plan = compiler.compile(1L, outKey, 2L, recipes, pool, compute, research, false);
        assertEquals(CompileStatus.OK, plan.getCompileStatus());

        CraftingJobManager jobs = new CraftingJobManager(1L, 8);
        long jobId = jobs.startJob(plan, pool, compute, recipes, research);
        assertTrue(jobId > 0L);
        assertEquals(2L, pool.getAmount(inKey)); // 18 escrowed
        assertEquals(JobStatus.RUNNING, jobs.getJobStatus(jobId));

        ExternalCraftingDispatchManager dispatches = new ExternalCraftingDispatchManager();
        dispatches.enqueueDispatch(1L, jobId, 99L, 1, 2, 0, true, recipes.getRecipeById(1));

        List<String> order = new ArrayList<>();
        ReentrantLock lock = new ReentrantLock();
        long[] savedIronAmount = {-1L};

        BeyondStorageRuntimeManager.executeSafeShutdownSequence(
                () -> order.add("stop_accepting"),
                () -> order.add("shutdown_coordinator"),
                () -> order.add("join_worker"),
                lock,
                () -> order.add("drain_bridge"),
                () -> {
                    order.add("clear_dispatches");
                    dispatches.clearAll();
                },
                () -> {
                    order.add("cancel_all_jobs");
                    assertEquals(1, jobs.cancelAllJobs(pool, compute));
                },
                () -> {
                    order.add("flush_saved_data");
                    savedIronAmount[0] = pool.getAmount(inKey);
                }
        );

        assertEquals(List.of(
                "stop_accepting",
                "shutdown_coordinator",
                "join_worker",
                "drain_bridge",
                "clear_dispatches",
                "cancel_all_jobs",
                "flush_saved_data"
        ), order);
        assertEquals(0, dispatches.getPendingCount());
        assertEquals(0, jobs.getActiveJobCount());
        assertEquals(20L, savedIronAmount[0]); // Full escrow refunded BEFORE flush!
    }
}
