package de.mts.beyondstorage.neoforge.crafting;

import de.mts.beyondstorage.core.network.BandwidthPool;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * FML-free unit tests for {@link TerminalCraftingHelper} covering single craft, exact-match
 * Auto-Refill, offline/unpowered/port-deficit bypass, bounded Shift-click batch crafting with
 * {@link BandwidthPool} enforcement, and lossless grid evacuation.
 */
class TerminalCraftingGridTest {

    private record FakeStack(String id, String components, int count) {
        static final FakeStack EMPTY = new FakeStack("", "", 0);

        boolean isEmpty() {
            return this.count <= 0 || this.id.isEmpty();
        }

        boolean sameExact(FakeStack other) {
            return this.id.equals(other.id) && this.components.equals(other.components);
        }

        String key() {
            return this.id + "|" + this.components;
        }
    }

    private static final class FakeStorage implements TerminalCraftingHelper.StorageBackend<FakeStack> {
        final Map<String, Integer> stock = new LinkedHashMap<>();
        final BandwidthPool bandwidthPool;
        boolean powered = true;
        boolean portDeficit = false;
        boolean forceMismatchOnExtract = false;
        String mismatchComponent = "enchanted";

        FakeStorage(long bandwidthCapacitySubUnits) {
            this.bandwidthPool = new BandwidthPool();
            this.bandwidthPool.configureTotalBwPerTick(bandwidthCapacitySubUnits / TerminalCraftingHelper.SUB_UNITS_PER_ITEM);
        }

        void put(String id, String components, int count) {
            String key = id + "|" + components;
            this.stock.merge(key, count, Integer::sum);
        }

        int get(String id, String components) {
            return this.stock.getOrDefault(id + "|" + components, 0);
        }

        int totalItems() {
            return this.stock.values().stream().mapToInt(Integer::intValue).sum();
        }

        @Override
        public boolean isNetworkOnline() {
            return this.powered && !this.portDeficit;
        }

        @Override
        public int insert(FakeStack stack) {
            if (!isNetworkOnline() || stack.isEmpty()) {
                return 0;
            }
            int accepted = 0;
            for (int i = 0; i < stack.count(); i++) {
                if (!this.bandwidthPool.tryConsumeExact(TerminalCraftingHelper.SUB_UNITS_PER_ITEM)) {
                    break;
                }
                accepted++;
            }
            if (accepted > 0) {
                this.stock.merge(stack.key(), accepted, Integer::sum);
            }
            return accepted;
        }

        @Override
        public FakeStack extractMatching(FakeStack template, int maxAmount) {
            if (!isNetworkOnline() || template.isEmpty() || maxAmount <= 0) {
                return FakeStack.EMPTY;
            }
            if (this.forceMismatchOnExtract) {
                String wrongKey = template.id() + "|" + this.mismatchComponent;
                int avail = this.stock.getOrDefault(wrongKey, 0);
                if (avail <= 0) {
                    return FakeStack.EMPTY;
                }
                if (!this.bandwidthPool.tryConsumeExact(TerminalCraftingHelper.SUB_UNITS_PER_ITEM)) {
                    return FakeStack.EMPTY;
                }
                this.stock.put(wrongKey, avail - 1);
                return new FakeStack(template.id(), this.mismatchComponent, 1);
            }

            int avail = this.stock.getOrDefault(template.key(), 0);
            int want = Math.min(avail, maxAmount);
            int extracted = 0;
            for (int i = 0; i < want; i++) {
                if (!this.bandwidthPool.tryConsumeExact(TerminalCraftingHelper.SUB_UNITS_PER_ITEM)) {
                    break;
                }
                extracted++;
            }
            if (extracted <= 0) {
                return FakeStack.EMPTY;
            }
            this.stock.put(template.key(), avail - extracted);
            return new FakeStack(template.id(), template.components(), extracted);
        }
    }

    private static final class FakeCraftOps implements TerminalCraftingHelper.CraftOps<FakeStack> {
        final List<FakeStack> playerInv;
        final List<FakeStack> overflow = new ArrayList<>();
        final int maxStack = 64;
        String recipeInputId = "minecraft:iron_ingot";
        String recipeOutputId = "minecraft:iron_nugget";
        int recipeOutputCount = 1;
        String remainderId = null;

        FakeCraftOps(int playerSlots) {
            this.playerInv = new ArrayList<>(playerSlots);
            for (int i = 0; i < playerSlots; i++) {
                this.playerInv.add(FakeStack.EMPTY);
            }
        }

        int countInPlayer(String id, String components) {
            int total = 0;
            for (FakeStack s : this.playerInv) {
                if (!s.isEmpty() && Objects.equals(s.id(), id) && Objects.equals(s.components(), components)) {
                    total += s.count();
                }
            }
            return total;
        }

        int totalOverflow(String id, String components) {
            int total = 0;
            for (FakeStack s : this.overflow) {
                if (!s.isEmpty() && Objects.equals(s.id(), id) && Objects.equals(s.components(), components)) {
                    total += s.count();
                }
            }
            return total;
        }

        @Override
        public boolean isEmpty(FakeStack stack) {
            return stack.isEmpty();
        }

        @Override
        public FakeStack empty() {
            return FakeStack.EMPTY;
        }

        @Override
        public int count(FakeStack stack) {
            return stack.count();
        }

        @Override
        public FakeStack copyWithCount(FakeStack stack, int count) {
            return count <= 0 ? FakeStack.EMPTY : new FakeStack(stack.id(), stack.components(), count);
        }

        @Override
        public boolean isSameExact(FakeStack a, FakeStack b) {
            return a.sameExact(b);
        }

        @Override
        public int maxStackSize(FakeStack stack) {
            return this.maxStack;
        }

        @Override
        public FakeStack currentRecipeOutput(List<FakeStack> grid) {
            for (FakeStack s : grid) {
                if (!s.isEmpty() && s.id().equals(this.recipeInputId)) {
                    return new FakeStack(this.recipeOutputId, "", this.recipeOutputCount);
                }
            }
            return FakeStack.EMPTY;
        }

        @Override
        public List<FakeStack> remainingItems(List<FakeStack> grid) {
            List<FakeStack> rem = new ArrayList<>(grid.size());
            for (FakeStack s : grid) {
                if (this.remainderId != null && !s.isEmpty() && s.id().equals(this.recipeInputId)) {
                    rem.add(new FakeStack(this.remainderId, "", 1));
                } else {
                    rem.add(FakeStack.EMPTY);
                }
            }
            return rem;
        }

        @Override
        public boolean canPlayerFitOutput(FakeStack output) {
            int remaining = output.count();
            for (FakeStack slot : this.playerInv) {
                if (slot.isEmpty()) {
                    remaining -= this.maxStack;
                } else if (slot.sameExact(output)) {
                    remaining -= Math.max(0, this.maxStack - slot.count());
                }
                if (remaining <= 0) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public FakeStack giveToPlayer(FakeStack stack) {
            int rem = stack.count();
            // Merge into existing stacks first.
            for (int i = 0; i < this.playerInv.size() && rem > 0; i++) {
                FakeStack slot = this.playerInv.get(i);
                if (!slot.isEmpty() && slot.sameExact(stack) && slot.count() < this.maxStack) {
                    int add = Math.min(rem, this.maxStack - slot.count());
                    this.playerInv.set(i, new FakeStack(slot.id(), slot.components(), slot.count() + add));
                    rem -= add;
                }
            }
            // Then empty slots.
            for (int i = 0; i < this.playerInv.size() && rem > 0; i++) {
                if (this.playerInv.get(i).isEmpty()) {
                    int add = Math.min(rem, this.maxStack);
                    this.playerInv.set(i, new FakeStack(stack.id(), stack.components(), add));
                    rem -= add;
                }
            }
            return rem > 0 ? new FakeStack(stack.id(), stack.components(), rem) : FakeStack.EMPTY;
        }

        @Override
        public void overflowRemainder(FakeStack stack) {
            if (!stack.isEmpty()) {
                this.overflow.add(stack);
            }
        }
    }

    private static List<FakeStack> emptyGrid() {
        FakeStack[] arr = new FakeStack[TerminalCraftingHelper.GRID_SIZE];
        Arrays.fill(arr, FakeStack.EMPTY);
        return new ArrayList<>(Arrays.asList(arr));
    }

    @Test
    void singleCraftAutoRefillsExactComponentMatchAndRejectsNonMatchingComponent() {
        List<FakeStack> grid = emptyGrid();
        grid.set(0, new FakeStack("minecraft:iron_ingot", "pure", 1));

        FakeCraftOps ops = new FakeCraftOps(4);
        FakeStorage storage = new FakeStorage(10_000L);
        // Only a different component exists initially.
        storage.put("minecraft:iron_ingot", "corrupted", 5);

        TerminalCraftingHelper.SingleCraftResult missResult =
                TerminalCraftingHelper.executeSingleCraft(grid, ops, storage, true);
        assertTrue(missResult.crafted());
        assertEquals(1, missResult.consumedSlots());
        assertEquals(0, missResult.refilledSlots(), "Non-matching component must never refill");
        assertTrue(grid.get(0).isEmpty());
        assertEquals(5, storage.get("minecraft:iron_ingot", "corrupted"));

        // Exact match refills cleanly.
        grid.set(0, new FakeStack("minecraft:iron_ingot", "pure", 1));
        storage.put("minecraft:iron_ingot", "pure", 3);
        TerminalCraftingHelper.SingleCraftResult hitResult =
                TerminalCraftingHelper.executeSingleCraft(grid, ops, storage, true);
        assertTrue(hitResult.crafted());
        assertEquals(1, hitResult.refilledSlots());
        assertEquals(new FakeStack("minecraft:iron_ingot", "pure", 1), grid.get(0));
        assertEquals(2, storage.get("minecraft:iron_ingot", "pure"));

        // Even if a buggy backend returns a mismatched component, helper rolls it back losslessly.
        storage.bandwidthPool.resetTick();
        storage.forceMismatchOnExtract = true;
        storage.mismatchComponent = "corrupted";
        TerminalCraftingHelper.SingleCraftResult guardResult =
                TerminalCraftingHelper.executeSingleCraft(grid, ops, storage, true);
        assertTrue(guardResult.crafted());
        assertEquals(0, guardResult.refilledSlots());
        assertTrue(grid.get(0).isEmpty());
        assertEquals(5, storage.get("minecraft:iron_ingot", "corrupted"), "Mismatched extract must be rolled back");
    }

    @Test
    void remainderItemOccupiesSlotAndSkipsAutoRefill() {
        List<FakeStack> grid = emptyGrid();
        grid.set(0, new FakeStack("minecraft:iron_ingot", "", 1));

        FakeCraftOps ops = new FakeCraftOps(2);
        ops.remainderId = "minecraft:bucket";
        FakeStorage storage = new FakeStorage(10_000L);
        storage.put("minecraft:iron_ingot", "", 5);

        TerminalCraftingHelper.SingleCraftResult res =
                TerminalCraftingHelper.executeSingleCraft(grid, ops, storage, true);
        assertTrue(res.crafted());
        assertEquals(1, res.remaindersHandled());
        assertEquals(0, res.refilledSlots(), "Slot containing remainder must not be overwritten by Auto-Refill");
        assertEquals(new FakeStack("minecraft:bucket", "", 1), grid.get(0));
        assertEquals(5, storage.get("minecraft:iron_ingot", ""));
    }

    @Test
    void offlineUnpoweredOrPortDeficitNetworkAllowsLocalCraftWithoutAutoRefill() {
        FakeCraftOps ops = new FakeCraftOps(4);

        // Unpowered
        FakeStorage unpowered = new FakeStorage(10_000L);
        unpowered.powered = false;
        unpowered.put("minecraft:iron_ingot", "", 10);
        List<FakeStack> grid1 = emptyGrid();
        grid1.set(0, new FakeStack("minecraft:iron_ingot", "", 2));
        TerminalCraftingHelper.SingleCraftResult r1 =
                TerminalCraftingHelper.executeSingleCraft(grid1, ops, unpowered, true);
        assertTrue(r1.crafted());
        assertEquals(0, r1.refilledSlots());
        assertEquals(1, grid1.get(0).count());
        assertEquals(10, unpowered.get("minecraft:iron_ingot", ""));

        // Port deficit
        FakeStorage portDeficit = new FakeStorage(10_000L);
        portDeficit.portDeficit = true;
        portDeficit.put("minecraft:iron_ingot", "", 10);
        List<FakeStack> grid2 = emptyGrid();
        grid2.set(0, new FakeStack("minecraft:iron_ingot", "", 1));
        TerminalCraftingHelper.SingleCraftResult r2 =
                TerminalCraftingHelper.executeSingleCraft(grid2, ops, portDeficit, true);
        assertTrue(r2.crafted());
        assertEquals(0, r2.refilledSlots());
        assertTrue(grid2.get(0).isEmpty());
        assertEquals(10, portDeficit.get("minecraft:iron_ingot", ""));
    }

    @Test
    void batchCraftCapsAtMax64AndRespectsInventorySupplyAndBandwidthLimits() {
        assertEquals(64, TerminalCraftingHelper.MAX_BATCH_CRAFT_OPERATIONS);
        assertEquals(250L, TerminalCraftingHelper.SUB_UNITS_PER_ITEM);

        // 1. Cap at MAX_BATCH_CRAFT_OPERATIONS = 64 even with 100 items in storage.
        List<FakeStack> gridCap = emptyGrid();
        gridCap.set(0, new FakeStack("minecraft:iron_ingot", "", 1));
        FakeCraftOps opsCap = new FakeCraftOps(10);
        FakeStorage storageCap = new FakeStorage(100_000L);
        storageCap.put("minecraft:iron_ingot", "", 100);
        TerminalCraftingHelper.BatchCraftResult capRes =
                TerminalCraftingHelper.executeBatchCraft(gridCap, opsCap, storageCap, true);
        assertEquals(64, capRes.operationsCrafted());
        assertEquals(64, capRes.totalOutputCount());
        assertEquals(64, capRes.refilledSlots());
        assertEquals(TerminalCraftingHelper.BatchStopReason.MAX_OPERATIONS_REACHED, capRes.stopReason());
        assertEquals(101, capRes.totalOutputCount() + storageCap.get("minecraft:iron_ingot", "") + gridCap.get(0).count());

        // 2. Player inventory full stops cleanly before consuming extra ingredients.
        List<FakeStack> gridInv = emptyGrid();
        gridInv.set(0, new FakeStack("minecraft:iron_ingot", "", 1));
        FakeCraftOps opsInv = new FakeCraftOps(1); // max 64 nuggets total
        opsInv.recipeOutputCount = 20; // fits 3 crafts (60), 4th (80) cannot fit
        FakeStorage storageInv = new FakeStorage(100_000L);
        storageInv.put("minecraft:iron_ingot", "", 20);
        TerminalCraftingHelper.BatchCraftResult invRes =
                TerminalCraftingHelper.executeBatchCraft(gridInv, opsInv, storageInv, true);
        assertEquals(3, invRes.operationsCrafted());
        assertEquals(60, invRes.totalOutputCount());
        assertEquals(TerminalCraftingHelper.BatchStopReason.INVENTORY_FULL, invRes.stopReason());
        assertEquals(1, gridInv.get(0).count(), "Next ingredient must remain intact after INVENTORY_FULL stop");
        assertEquals(17, storageInv.get("minecraft:iron_ingot", ""));

        // 3. Ingredients depleted stops cleanly.
        List<FakeStack> gridDep = emptyGrid();
        gridDep.set(0, new FakeStack("minecraft:iron_ingot", "", 1));
        FakeCraftOps opsDep = new FakeCraftOps(5);
        FakeStorage storageDep = new FakeStorage(100_000L);
        storageDep.put("minecraft:iron_ingot", "", 4);
        TerminalCraftingHelper.BatchCraftResult depRes =
                TerminalCraftingHelper.executeBatchCraft(gridDep, opsDep, storageDep, true);
        assertEquals(5, depRes.operationsCrafted());
        assertEquals(4, depRes.refilledSlots());
        assertEquals(TerminalCraftingHelper.BatchStopReason.INGREDIENTS_DEPLETED, depRes.stopReason());
        assertTrue(gridDep.get(0).isEmpty());
        assertEquals(0, storageDep.get("minecraft:iron_ingot", ""));

        // 4. BandwidthPool (250 sub-units/item) limits Auto-Refill cleanly with 0 item loss.
        // 1,000 sub-units allows exactly 4 item refills (4 * 250 = 1,000); 1 initial + 4 refills = 5 crafts.
        List<FakeStack> gridBw = emptyGrid();
        gridBw.set(0, new FakeStack("minecraft:iron_ingot", "", 1));
        FakeCraftOps opsBw = new FakeCraftOps(10);
        FakeStorage storageBw = new FakeStorage(1_000L);
        storageBw.put("minecraft:iron_ingot", "", 50);
        TerminalCraftingHelper.BatchCraftResult bwRes =
                TerminalCraftingHelper.executeBatchCraft(gridBw, opsBw, storageBw, true);
        assertEquals(5, bwRes.operationsCrafted());
        assertEquals(4, bwRes.refilledSlots());
        assertEquals(1_000L, storageBw.bandwidthPool.getUsedSubUnits());
        assertEquals(46, storageBw.get("minecraft:iron_ingot", ""));
        assertEquals(5, opsBw.countInPlayer("minecraft:iron_nugget", ""));
        assertEquals(TerminalCraftingHelper.BatchStopReason.INGREDIENTS_DEPLETED, bwRes.stopReason());
    }

    @Test
    void losslessEvacuationPrefersNetworkThenPlayerAndNeverDropsOverflow() {
        // Case A: Online network with BW room for 2 items only (500 sub-units).
        List<FakeStack> grid = emptyGrid();
        grid.set(0, new FakeStack("minecraft:iron_ingot", "", 3));
        grid.set(4, new FakeStack("minecraft:gold_ingot", "trim", 2));
        FakeCraftOps ops = new FakeCraftOps(1);
        FakeStorage storage = new FakeStorage(500L); // fits 2 items

        TerminalCraftingHelper.EvacuateResult res = TerminalCraftingHelper.evacuateGrid(grid, ops, storage);
        assertEquals(2, res.insertedToNetwork());
        assertEquals(3, res.returnedToPlayer());
        assertEquals(2, storage.get("minecraft:iron_ingot", ""));
        assertEquals(1, ops.countInPlayer("minecraft:iron_ingot", ""));
        assertEquals(2, ops.totalOverflow("minecraft:gold_ingot", "trim"), "Overflow must be captured losslessly");
        for (FakeStack s : grid) {
            assertTrue(s.isEmpty(), "Grid must be completely empty after evacuation");
        }

        // Case B: Offline network returns 100% directly to player / overflow.
        List<FakeStack> offlineGrid = emptyGrid();
        offlineGrid.set(1, new FakeStack("minecraft:copper_ingot", "", 4));
        FakeCraftOps offlineOps = new FakeCraftOps(2);
        FakeStorage offlineStorage = new FakeStorage(10_000L);
        offlineStorage.powered = false;

        TerminalCraftingHelper.EvacuateResult offRes =
                TerminalCraftingHelper.evacuateGrid(offlineGrid, offlineOps, offlineStorage);
        assertEquals(0, offRes.insertedToNetwork());
        assertEquals(4, offRes.returnedToPlayer());
        assertEquals(0, offlineStorage.totalItems());
        assertEquals(4, offlineOps.countInPlayer("minecraft:copper_ingot", ""));
        assertFalse(offlineGrid.stream().anyMatch(s -> !s.isEmpty()));
    }
}
