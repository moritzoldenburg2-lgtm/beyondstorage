package de.mts.beyondstorage.neoforge.crafting;

import de.mts.beyondstorage.core.resource.ResourceKey;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Pure, FML-free crafting grid helper for the Terminal 3×3 crafting matrix supporting:
 * <ul>
 *     <li>Single craft with optional exact-match Auto-Refill from network storage.</li>
 *     <li>Bounded Shift-click batch crafting (up to {@value #MAX_BATCH_CRAFT_OPERATIONS} operations).</li>
 *     <li>Lossless grid evacuation on clear/close (network first when online, remainder to player).</li>
 * </ul>
 *
 * <p>Outer class methods and records carry zero Minecraft or FML static initialization dependencies
 * so headless JUnit 5 tests can execute directly. Live Minecraft/NeoForge integration lives in
 * {@link LiveAdapter}.
 */
public final class TerminalCraftingHelper {
    public static final int MAX_BATCH_CRAFT_OPERATIONS = 64;
    public static final long SUB_UNITS_PER_ITEM = 250L;
    public static final int GRID_SIZE = 9;

    private TerminalCraftingHelper() {
    }

    /**
     * Pure storage backend contract for headless tests and live runtime adapters.
     */
    public interface StorageBackend<S> {
        /**
         * Returns {@code true} only when the network is powered and has no port deficit.
         */
        boolean isNetworkOnline();

        /**
         * Attempts to insert {@code stack} into network storage (respecting online state and
         * bandwidth limits). Returns the exact item count inserted ({@code 0..count(stack)}).
         */
        int insert(S stack);

        /**
         * Attempts to extract up to {@code maxAmount} items matching {@code template} exactly
         * (item + components) from storage (respecting online state, {@value #SUB_UNITS_PER_ITEM}
         * sub-units/item bandwidth, and cross-subnet {@code TRANSFER}). Returns empty if unavailable.
         */
        S extractMatching(S template, int maxAmount);
    }

    /**
     * Pure stack, recipe, and player inventory operations decoupled from Minecraft classes.
     */
    public interface CraftOps<S> {
        boolean isEmpty(S stack);

        S empty();

        int count(S stack);

        S copyWithCount(S stack, int count);

        boolean isSameExact(S a, S b);

        int maxStackSize(S stack);

        /**
         * Computes the assembled crafting output for the given 9-slot grid, or empty if no match.
         */
        S currentRecipeOutput(List<S> grid);

        /**
         * Returns the remaining items (up to 9 entries) for the current recipe and grid.
         */
        List<S> remainingItems(List<S> grid);

        /**
         * Returns {@code true} if {@code output} fits completely into the player's inventory
         * without mutating any inventory slot.
         */
        boolean canPlayerFitOutput(S output);

        /**
         * Attempts to add {@code stack} to the player inventory. Returns any leftover that could
         * not fit (empty when fully inserted).
         */
        S giveToPlayer(S stack);

        /**
         * Handles any leftover remainder stack that could not fit into the grid or player inventory
         * (never silently deleted).
         */
        void overflowRemainder(S stack);
    }

    public record SingleCraftResult(
            boolean crafted,
            int consumedSlots,
            int refilledSlots,
            int remaindersHandled
    ) {
    }

    public enum BatchStopReason {
        MAX_OPERATIONS_REACHED,
        RECIPE_CHANGED_OR_EMPTY,
        INVENTORY_FULL,
        INGREDIENTS_DEPLETED
    }

    public record BatchCraftResult(
            int operationsCrafted,
            int totalOutputCount,
            int refilledSlots,
            BatchStopReason stopReason
    ) {
    }

    public record EvacuateResult(
            int insertedToNetwork,
            int returnedToPlayer
    ) {
    }

    /**
     * Executes a single ingredient consumption + remaining-item placement + optional Auto-Refill
     * pass for an already-matched craft step.
     *
     * <p>Auto-Refill runs strictly when {@code autoRefillEnabled && storage.isNetworkOnline()},
     * and only pulls 1 exact-matching item for each occupied slot that became empty and has no
     * remaining item occupying it.
     */
    public static <S> SingleCraftResult executeSingleCraft(
            List<S> grid,
            CraftOps<S> ops,
            StorageBackend<S> storage,
            boolean autoRefillEnabled
    ) {
        if (grid.isEmpty()) {
            return new SingleCraftResult(false, 0, 0, 0);
        }
        int size = grid.size();
        List<S> snapshots = new ArrayList<>(size);
        boolean anyOccupied = false;
        for (int i = 0; i < size; i++) {
            S cur = grid.get(i);
            if (!ops.isEmpty(cur)) {
                snapshots.add(ops.copyWithCount(cur, 1));
                anyOccupied = true;
            } else {
                snapshots.add(ops.empty());
            }
        }
        if (!anyOccupied) {
            return new SingleCraftResult(false, 0, 0, 0);
        }

        List<S> remaining = ops.remainingItems(grid);
        int consumedSlots = 0;
        int refilledSlots = 0;
        int remaindersHandled = 0;
        boolean canRefill = autoRefillEnabled && storage.isNetworkOnline();

        for (int i = 0; i < size; i++) {
            S cur = grid.get(i);
            S rem = (i < remaining.size()) ? remaining.get(i) : ops.empty();
            boolean becameEmpty = false;

            if (!ops.isEmpty(cur)) {
                consumedSlots++;
                int nextCount = ops.count(cur) - 1;
                if (nextCount <= 0) {
                    grid.set(i, ops.empty());
                    becameEmpty = true;
                } else {
                    grid.set(i, ops.copyWithCount(cur, nextCount));
                }
            }

            if (!ops.isEmpty(rem)) {
                remaindersHandled++;
                S afterConsume = grid.get(i);
                if (ops.isEmpty(afterConsume)) {
                    grid.set(i, rem);
                    becameEmpty = false;
                } else if (ops.isSameExact(afterConsume, rem)
                        && ops.count(afterConsume) + ops.count(rem) <= ops.maxStackSize(afterConsume)) {
                    grid.set(i, ops.copyWithCount(afterConsume, ops.count(afterConsume) + ops.count(rem)));
                } else {
                    S leftover = ops.giveToPlayer(rem);
                    if (!ops.isEmpty(leftover)) {
                        ops.overflowRemainder(leftover);
                    }
                }
            }

            if (becameEmpty && canRefill) {
                S template = snapshots.get(i);
                if (!ops.isEmpty(template)) {
                    S pulled = storage.extractMatching(template, 1);
                    if (!ops.isEmpty(pulled) && ops.isSameExact(pulled, template)) {
                        grid.set(i, ops.copyWithCount(pulled, 1));
                        refilledSlots++;
                        // Safety: if storage returned more than 1 (should never happen), return excess.
                        if (ops.count(pulled) > 1) {
                            S excess = ops.copyWithCount(pulled, ops.count(pulled) - 1);
                            int returned = storage.insert(excess);
                            int left = ops.count(excess) - returned;
                            if (left > 0) {
                                S remExcess = ops.copyWithCount(excess, left);
                                S leftover = ops.giveToPlayer(remExcess);
                                if (!ops.isEmpty(leftover)) {
                                    ops.overflowRemainder(leftover);
                                }
                            }
                        }
                    } else if (!ops.isEmpty(pulled)) {
                        // Safety rollback if backend violated exact-match contract.
                        int returned = storage.insert(pulled);
                        int left = ops.count(pulled) - returned;
                        if (left > 0) {
                            S remBad = ops.copyWithCount(pulled, left);
                            S leftover = ops.giveToPlayer(remBad);
                            if (!ops.isEmpty(leftover)) {
                                ops.overflowRemainder(leftover);
                            }
                        }
                    }
                }
            }
        }

        return new SingleCraftResult(true, consumedSlots, refilledSlots, remaindersHandled);
    }

    /**
     * Executes a bounded Shift-click batch craft loop (at most {@value #MAX_BATCH_CRAFT_OPERATIONS}
     * craft operations). Before each step, verifies the active recipe still matches the initial
     * output and that the player inventory can fit the entire output stack before consuming inputs.
     */
    public static <S> BatchCraftResult executeBatchCraft(
            List<S> grid,
            CraftOps<S> ops,
            StorageBackend<S> storage,
            boolean autoRefillEnabled
    ) {
        S initialOutput = ops.currentRecipeOutput(grid);
        if (ops.isEmpty(initialOutput)) {
            return new BatchCraftResult(0, 0, 0, BatchStopReason.RECIPE_CHANGED_OR_EMPTY);
        }

        int operations = 0;
        int totalProduced = 0;
        int totalRefilled = 0;
        BatchStopReason stopReason = BatchStopReason.MAX_OPERATIONS_REACHED;

        for (int step = 0; step < MAX_BATCH_CRAFT_OPERATIONS; step++) {
            S currentOutput = ops.currentRecipeOutput(grid);
            if (ops.isEmpty(currentOutput) || !ops.isSameExact(currentOutput, initialOutput)
                    || ops.count(currentOutput) != ops.count(initialOutput)) {
                stopReason = (operations == 0) ? BatchStopReason.RECIPE_CHANGED_OR_EMPTY : BatchStopReason.INGREDIENTS_DEPLETED;
                break;
            }
            if (!ops.canPlayerFitOutput(currentOutput)) {
                stopReason = BatchStopReason.INVENTORY_FULL;
                break;
            }

            SingleCraftResult single = executeSingleCraft(grid, ops, storage, autoRefillEnabled);
            if (!single.crafted()) {
                stopReason = BatchStopReason.INGREDIENTS_DEPLETED;
                break;
            }
            totalRefilled += single.refilledSlots();

            S leftover = ops.giveToPlayer(currentOutput);
            int given = ops.count(currentOutput) - (ops.isEmpty(leftover) ? 0 : ops.count(leftover));
            totalProduced += Math.max(0, given);
            if (!ops.isEmpty(leftover)) {
                // Should not occur because canPlayerFitOutput returned true; keep lossless regardless.
                int inserted = storage.isNetworkOnline() ? storage.insert(leftover) : 0;
                int leftAfterNet = ops.count(leftover) - inserted;
                if (leftAfterNet > 0) {
                    ops.overflowRemainder(ops.copyWithCount(leftover, leftAfterNet));
                }
            }
            operations++;
        }

        return new BatchCraftResult(operations, totalProduced, totalRefilled, stopReason);
    }

    /**
     * Losslessly evacuates all non-empty stacks from {@code grid}. Attempts network storage
     * insertion first when {@code storage.isNetworkOnline()}; any remainder is returned to the
     * player (never silently deleted).
     */
    public static <S> EvacuateResult evacuateGrid(
            List<S> grid,
            CraftOps<S> ops,
            StorageBackend<S> storage
    ) {
        boolean online = storage.isNetworkOnline();
        int toNet = 0;
        int toPlayer = 0;

        for (int i = 0; i < grid.size(); i++) {
            S stack = grid.get(i);
            if (ops.isEmpty(stack)) {
                continue;
            }
            S remaining = stack;
            if (online) {
                int inserted = storage.insert(remaining);
                if (inserted > 0) {
                    toNet += inserted;
                    int left = ops.count(remaining) - inserted;
                    remaining = (left <= 0) ? ops.empty() : ops.copyWithCount(remaining, left);
                }
            }
            if (!ops.isEmpty(remaining)) {
                int remCount = ops.count(remaining);
                S leftover = ops.giveToPlayer(remaining);
                int given = remCount - (ops.isEmpty(leftover) ? 0 : ops.count(leftover));
                toPlayer += Math.max(0, given);
                if (!ops.isEmpty(leftover)) {
                    ops.overflowRemainder(leftover);
                    toPlayer += ops.count(leftover);
                }
            }
            grid.set(i, ops.empty());
        }

        return new EvacuateResult(toNet, toPlayer);
    }

    /**
     * Thin live Minecraft/NeoForge adapter bridging {@link TerminalCraftingHelper} pure logic
     * onto {@link TransientCraftingContainer}, {@link ServerPlayer}, and {@link BeyondStorageRuntimeManager}.
     */
    public static final class LiveAdapter {
        private LiveAdapter() {
        }

        public static Optional<RecipeHolder<CraftingRecipe>> findRecipe(
                TransientCraftingContainer craftSlots,
                ServerLevel serverLevel
        ) {
            CraftingInput input = craftSlots.asCraftInput();
            if (input.isEmpty()) {
                return Optional.empty();
            }
            return serverLevel.recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, serverLevel);
        }

        public static SingleCraftResult executeSingleCraft(
                TransientCraftingContainer craftSlots,
                ServerPlayer player,
                ServerLevel serverLevel,
                @Nullable BeyondStorageRuntimeManager runtime,
                long networkId,
                boolean autoRefillEnabled
        ) {
            List<ItemStack> grid = readGrid(craftSlots);
            McCraftOps ops = new McCraftOps(craftSlots, player, serverLevel);
            McStorageBackend storage = new McStorageBackend(runtime, networkId, serverLevel);
            SingleCraftResult res = TerminalCraftingHelper.executeSingleCraft(grid, ops, storage, autoRefillEnabled);
            writeGrid(craftSlots, grid);
            return res;
        }

        public static BatchCraftResult executeBatchCraft(
                TransientCraftingContainer craftSlots,
                ServerPlayer player,
                ServerLevel serverLevel,
                @Nullable BeyondStorageRuntimeManager runtime,
                long networkId,
                boolean autoRefillEnabled
        ) {
            List<ItemStack> grid = readGrid(craftSlots);
            McCraftOps ops = new McCraftOps(craftSlots, player, serverLevel);
            McStorageBackend storage = new McStorageBackend(runtime, networkId, serverLevel);
            BatchCraftResult res = TerminalCraftingHelper.executeBatchCraft(grid, ops, storage, autoRefillEnabled);
            writeGrid(craftSlots, grid);
            return res;
        }

        public static EvacuateResult evacuateGrid(
                TransientCraftingContainer craftSlots,
                ServerPlayer player,
                ServerLevel serverLevel,
                @Nullable BeyondStorageRuntimeManager runtime,
                long networkId
        ) {
            List<ItemStack> grid = readGrid(craftSlots);
            McCraftOps ops = new McCraftOps(craftSlots, player, serverLevel);
            McStorageBackend storage = new McStorageBackend(runtime, networkId, serverLevel);
            EvacuateResult res = TerminalCraftingHelper.evacuateGrid(grid, ops, storage);
            writeGrid(craftSlots, grid);
            return res;
        }

        private static List<ItemStack> readGrid(TransientCraftingContainer craftSlots) {
            int size = craftSlots.getContainerSize();
            List<ItemStack> list = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                ItemStack s = craftSlots.getItem(i);
                list.add(s.isEmpty() ? ItemStack.EMPTY : s.copy());
            }
            return list;
        }

        private static void writeGrid(TransientCraftingContainer craftSlots, List<ItemStack> grid) {
            int size = Math.min(craftSlots.getContainerSize(), grid.size());
            for (int i = 0; i < size; i++) {
                craftSlots.setItem(i, grid.get(i));
            }
        }

        private static final class McStorageBackend implements StorageBackend<ItemStack> {
            private final @Nullable BeyondStorageRuntimeManager runtime;
            private final long networkId;
            private final ServerLevel serverLevel;

            McStorageBackend(
                    @Nullable BeyondStorageRuntimeManager runtime,
                    long networkId,
                    ServerLevel serverLevel
            ) {
                this.runtime = runtime;
                this.networkId = networkId;
                this.serverLevel = serverLevel;
            }

            @Override
            public boolean isNetworkOnline() {
                return this.runtime != null && this.networkId > 0L;
            }

            @Override
            public int insert(ItemStack stack) {
                if (this.runtime == null || this.networkId <= 0L || stack.isEmpty()) {
                    return 0;
                }
                // terminalInsertItem atomically enforces powered && !portDeficit and BandwidthPool.
                long inserted = this.runtime.terminalInsertItem(
                        this.networkId, stack.copy(), this.serverLevel.registryAccess()
                );
                return (int) Math.clamp(inserted, 0L, stack.getCount());
            }

            @Override
            public ItemStack extractMatching(ItemStack template, int maxAmount) {
                if (this.runtime == null || this.networkId <= 0L || template.isEmpty() || maxAmount <= 0) {
                    return ItemStack.EMPTY;
                }
                long key = this.runtime.getVariantRegistry()
                        .internItemStack(template, this.serverLevel.registryAccess());
                if (key == ResourceKey.EMPTY) {
                    return ItemStack.EMPTY;
                }
                // terminalExtractItem atomically enforces powered && !portDeficit, BandwidthPool
                // (250 sub-units/item), and SubnetAccessService cross-subnet TRANSFER.
                ItemStack extracted = this.runtime.terminalExtractItem(this.networkId, key, maxAmount);
                if (extracted.isEmpty()) {
                    return ItemStack.EMPTY;
                }
                if (!ItemStack.isSameItemSameComponents(extracted, template)) {
                    this.runtime.insertItemIntoNetwork(
                            this.networkId, extracted, this.serverLevel.registryAccess()
                    );
                    return ItemStack.EMPTY;
                }
                return extracted;
            }
        }

        private static final class McCraftOps implements CraftOps<ItemStack> {
            private final TransientCraftingContainer craftSlots;
            private final ServerPlayer player;
            private final ServerLevel serverLevel;
            private @Nullable RecipeHolder<CraftingRecipe> lastMatched;

            McCraftOps(
                    TransientCraftingContainer craftSlots,
                    ServerPlayer player,
                    ServerLevel serverLevel
            ) {
                this.craftSlots = craftSlots;
                this.player = player;
                this.serverLevel = serverLevel;
            }

            @Override
            public boolean isEmpty(ItemStack stack) {
                return stack.isEmpty();
            }

            @Override
            public ItemStack empty() {
                return ItemStack.EMPTY;
            }

            @Override
            public int count(ItemStack stack) {
                return stack.getCount();
            }

            @Override
            public ItemStack copyWithCount(ItemStack stack, int count) {
                return count <= 0 ? ItemStack.EMPTY : stack.copyWithCount(count);
            }

            @Override
            public boolean isSameExact(ItemStack a, ItemStack b) {
                return ItemStack.isSameItemSameComponents(a, b);
            }

            @Override
            public int maxStackSize(ItemStack stack) {
                return stack.getMaxStackSize();
            }

            @Override
            public ItemStack currentRecipeOutput(List<ItemStack> grid) {
                CraftingInput input = toCraftingInput(grid);
                if (input.isEmpty()) {
                    this.lastMatched = null;
                    return ItemStack.EMPTY;
                }
                Optional<RecipeHolder<CraftingRecipe>> match =
                        this.serverLevel.recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, this.serverLevel);
                if (match.isEmpty()) {
                    this.lastMatched = null;
                    return ItemStack.EMPTY;
                }
                this.lastMatched = match.get();
                return match.get().value().assemble(input);
            }

            @Override
            public List<ItemStack> remainingItems(List<ItemStack> grid) {
                int gridW = this.craftSlots.getWidth();
                int gridH = this.craftSlots.getHeight();
                CraftingInput.Positioned positioned = CraftingInput.ofPositioned(gridW, gridH, grid);
                CraftingInput posInput = positioned.input();
                RecipeHolder<CraftingRecipe> holder = this.lastMatched;
                if (holder == null) {
                    Optional<RecipeHolder<CraftingRecipe>> match =
                            this.serverLevel.recipeAccess().getRecipeFor(RecipeType.CRAFTING, posInput, this.serverLevel);
                    if (match.isEmpty()) {
                        return List.of();
                    }
                    holder = match.get();
                }
                NonNullList<ItemStack> rem = holder.value().getRemainingItems(posInput);
                // Map positioned CraftingInput items back onto the full 3×3 grid coordinates.
                List<ItemStack> full = new ArrayList<>(grid.size());
                for (int i = 0; i < grid.size(); i++) {
                    full.add(ItemStack.EMPTY);
                }
                int left = positioned.left();
                int top = positioned.top();
                int w = posInput.width();
                int h = posInput.height();
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        int inputIdx = x + y * w;
                        int gridIdx = (left + x) + (top + y) * gridW;
                        if (inputIdx < rem.size() && gridIdx >= 0 && gridIdx < full.size()) {
                            full.set(gridIdx, rem.get(inputIdx));
                        }
                    }
                }
                return full;
            }

            @Override
            public boolean canPlayerFitOutput(ItemStack output) {
                if (output.isEmpty()) {
                    return false;
                }
                Inventory inv = this.player.getInventory();
                int remaining = output.getCount();
                int maxStack = output.getMaxStackSize();
                for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
                    ItemStack slot = inv.getItem(i);
                    if (slot.isEmpty()) {
                        remaining -= maxStack;
                    } else if (ItemStack.isSameItemSameComponents(slot, output)) {
                        remaining -= Math.max(0, Math.min(maxStack, slot.getMaxStackSize()) - slot.getCount());
                    }
                    if (remaining <= 0) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public ItemStack giveToPlayer(ItemStack stack) {
                if (stack.isEmpty()) {
                    return ItemStack.EMPTY;
                }
                ItemStack copy = stack.copy();
                this.player.getInventory().add(copy);
                return copy.isEmpty() ? ItemStack.EMPTY : copy;
            }

            @Override
            public void overflowRemainder(ItemStack stack) {
                if (!stack.isEmpty()) {
                    this.player.getInventory().placeItemBackInInventory(stack.copy());
                }
            }

            private CraftingInput toCraftingInput(List<ItemStack> grid) {
                int w = this.craftSlots.getWidth();
                int h = this.craftSlots.getHeight();
                return CraftingInput.ofPositioned(w, h, grid).input();
            }
        }
    }
}
