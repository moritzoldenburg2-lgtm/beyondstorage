package de.mts.beyondstorage.neoforge.crafting;

import de.mts.beyondstorage.core.crafting.RecipeEntry;
import de.mts.beyondstorage.core.resource.ResourceKeyInterner;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.core.storage.StoragePartition;
import de.mts.beyondstorage.core.storage.StoragePool;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExternalCraftingDispatchTest {

    private static final class FakeMachineTarget implements ExternalCraftingDispatchManager.MachineIoTarget {
        boolean loaded = true;
        long maxAcceptPerKey = Long.MAX_VALUE;
        final Map<Long, Long> inserted = new LinkedHashMap<>();
        final Map<Long, Long> outputBuffer = new LinkedHashMap<>();
        int simulateCalls;
        int commitCalls;

        @Override
        public boolean isLoaded() {
            return this.loaded;
        }

        @Override
        public boolean simulateInsertAll(long[] inputKeys, long[] inputAmounts) {
            this.simulateCalls++;
            for (int i = 0; i < inputKeys.length; i++) {
                long current = this.inserted.getOrDefault(inputKeys[i], 0L);
                if (current + inputAmounts[i] > this.maxAcceptPerKey) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public boolean commitInsertAll(long[] inputKeys, long[] inputAmounts) {
            this.commitCalls++;
            if (!simulateInsertAll(inputKeys, inputAmounts)) {
                return false;
            }
            for (int i = 0; i < inputKeys.length; i++) {
                this.inserted.merge(inputKeys[i], inputAmounts[i], Long::sum);
            }
            return true;
        }

        @Override
        public long extractMatchingOutput(long outputKey, long maxAmount) {
            long avail = this.outputBuffer.getOrDefault(outputKey, 0L);
            long take = Math.min(avail, maxAmount);
            if (take > 0L) {
                this.outputBuffer.put(outputKey, avail - take);
            }
            return take;
        }
    }

    private record ResultEvent(long networkId, long jobId, long batches, boolean outputAlreadyDeposited, int flags) {
    }

    @Test
    void twoPhaseAtomicInputInjectionRefusesPartialFitAndRetriesOn4TickCadence() {
        ResourceKeyInterner interner = new ResourceKeyInterner();
        long inA = interner.intern(ResourceKind.ITEM, "minecraft:iron_ingot");
        long inB = interner.intern(ResourceKind.ITEM, "minecraft:redstone");
        long outKey = interner.intern(ResourceKind.ITEM, "beyondstorage:circuit");

        RecipeEntry entry = new RecipeEntry(
                10, (short) 0, 55L,
                new long[]{inA, inB},
                new long[]{2L, 3L},
                new long[0],
                outKey, 1L,
                1, 20, 100L, 4, 16L
        );

        ExternalCraftingDispatchManager mgr = new ExternalCraftingDispatchManager();
        assertTrue(mgr.enqueueDispatch(1L, 99L, 55L, 10, 2, 0, true, entry));

        FakeMachineTarget machine = new FakeMachineTarget();
        machine.maxAcceptPerKey = 5L; // inA needs 4 (fits), inB needs 6 (does NOT fit)

        StoragePool pool = new StoragePool();
        pool.mount(new StoragePartition(1L, ResourceKind.ITEM, 100L, 1, 2));

        List<ResultEvent> events = new ArrayList<>();
        ExternalCraftingDispatchManager.ResultCallback cb = (n, j, b, deposited) -> {
            events.add(new ResultEvent(n, j, b, deposited, ExternalCraftingDispatchManager.encodeResultFlags(deposited)));
            return true;
        };

        // Off-cadence ticks (1, 2, 3) do not poll
        assertEquals(0, mgr.tick(1L, g -> machine, n -> pool, cb));
        assertEquals(0, mgr.tick(2L, g -> machine, n -> pool, cb));
        assertEquals(0, mgr.tick(3L, g -> machine, n -> pool, cb));
        assertEquals(0, machine.simulateCalls);

        // Tick 4 polls -> simulate fails -> zero commits, zero partial inserts!
        assertEquals(0, mgr.tick(4L, g -> machine, n -> pool, cb));
        assertEquals(1, machine.simulateCalls);
        assertEquals(0, machine.commitCalls);
        assertTrue(machine.inserted.isEmpty());
        assertEquals(1, mgr.getPendingCount());

        // Free space on machine and produce outputs -> tick 8 commits atomically and completes!
        machine.maxAcceptPerKey = 20L;
        machine.outputBuffer.put(outKey, 2L);
        assertEquals(1, mgr.tick(8L, g -> machine, n -> pool, cb));
        assertEquals(4L, machine.inserted.get(inA));
        assertEquals(6L, machine.inserted.get(inB));
        assertEquals(2L, pool.getAmount(outKey));
        assertEquals(0, mgr.getPendingCount());
        assertEquals(1, events.size());
        assertTrue(events.getFirst().outputAlreadyDeposited());
        assertEquals(1, events.getFirst().flags());
        assertTrue(ExternalCraftingDispatchManager.decodeOutputAlreadyDeposited(events.getFirst().flags()));
    }

    @Test
    void intermediateNodeExtractsWithoutDepositingIntoStorageAndEmitsFlagZero() {
        ResourceKeyInterner interner = new ResourceKeyInterner();
        long inA = interner.intern(ResourceKind.ITEM, "minecraft:iron_ore");
        long outKey = interner.intern(ResourceKind.ITEM, "minecraft:iron_ingot");

        RecipeEntry entry = new RecipeEntry(
                11, (short) 2, 66L,
                new long[]{inA},
                new long[]{1L},
                new long[0],
                outKey, 2L,
                1, 40, 200L, 4, 16L
        );

        ExternalCraftingDispatchManager mgr = new ExternalCraftingDispatchManager();
        assertTrue(mgr.enqueueDispatch(1L, 101L, 66L, 11, 3, 0, false, entry));

        FakeMachineTarget machine = new FakeMachineTarget();
        machine.outputBuffer.put(outKey, 6L);

        StoragePool pool = new StoragePool();
        pool.mount(new StoragePartition(1L, ResourceKind.ITEM, 100L, 1, 2));

        List<ResultEvent> events = new ArrayList<>();
        int done = mgr.pollNow(
                g -> machine,
                n -> pool,
                (n, j, b, deposited) -> {
                    events.add(new ResultEvent(n, j, b, deposited, ExternalCraftingDispatchManager.encodeResultFlags(deposited)));
                    return true;
                }
        );

        assertEquals(1, done);
        assertEquals(0L, pool.getAmount(outKey)); // strict single-deposit: intermediate must NOT deposit
        assertEquals(0L, machine.outputBuffer.get(outKey));
        assertEquals(1, events.size());
        assertFalse(events.getFirst().outputAlreadyDeposited());
        assertEquals(0, events.getFirst().flags());
        assertFalse(ExternalCraftingDispatchManager.decodeOutputAlreadyDeposited(events.getFirst().flags()));
    }

    @Test
    void cleanupHandlesJobCancellationGateRemovalAndClearAll() {
        ResourceKeyInterner interner = new ResourceKeyInterner();
        long inA = interner.intern(ResourceKind.ITEM, "minecraft:cobblestone");
        long outKey = interner.intern(ResourceKind.ITEM, "minecraft:stone");

        RecipeEntry entry = new RecipeEntry(
                12, (short) 1, 77L,
                new long[]{inA}, new long[]{1L}, new long[0],
                outKey, 1L, 1, 20, 50L, 2, 8L
        );

        ExternalCraftingDispatchManager mgr = new ExternalCraftingDispatchManager();
        mgr.enqueueDispatch(1L, 10L, 77L, 12, 1, 0, true, entry);
        mgr.enqueueDispatch(1L, 20L, 77L, 12, 1, 0, true, entry);
        mgr.enqueueDispatch(1L, 30L, 88L, 12, 1, 0, true, entry);
        assertEquals(3, mgr.getPendingCount());

        assertEquals(1, mgr.onJobCancelled(1L, 10L));
        assertFalse(mgr.hasPendingDispatch(1L, 10L));
        assertEquals(2, mgr.getPendingCount());

        List<Long> failedJobs = new ArrayList<>();
        int removedByGate = mgr.onGateRemoved(1L, 77L, (netId, jobId) -> failedJobs.add(jobId));
        assertEquals(1, removedByGate);
        assertEquals(List.of(20L), failedJobs);
        assertEquals(1, mgr.getPendingCount());

        mgr.clearAll();
        assertEquals(0, mgr.getPendingCount());
    }
}
