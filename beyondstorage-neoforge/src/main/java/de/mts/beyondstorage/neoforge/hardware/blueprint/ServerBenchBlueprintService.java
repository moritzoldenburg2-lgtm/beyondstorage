package de.mts.beyondstorage.neoforge.hardware.blueprint;

import de.mts.beyondstorage.core.CoreConstants;
import de.mts.beyondstorage.neoforge.component.BladeHardwareComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchStateController;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Service backing {@code server_bench} blueprint availability, atomic lossless evacuation,
 * blank-component auto-fill, and missing-component autocrafting.
 *
 * <p>Core helpers ({@link #isEligibleBlankComponent}, {@link #computeMissingDeficit},
 * {@link #computeAvailability}, {@link #normalizeBatchMultiplier}) are strictly FML-free and
 * contain no static references to {@code BuiltInRegistries} or {@code BlockEntity} subclasses.
 */
public final class ServerBenchBlueprintService {
    public static final long SUB_UNITS_PER_ITEM = CoreConstants.ITEM_BANDWIDTH_UNITS;
    public static final int PLAYER_MAIN_AND_HOTBAR_SLOTS = 36;

    public static final String STATUS_OK = "ok";
    public static final String STATUS_SAVED = "saved";
    public static final String STATUS_SAVE_LIMIT = "save_limit";
    public static final String STATUS_SAVE_INVALID = "save_invalid";
    public static final String STATUS_DELETED = "deleted";
    public static final String STATUS_FILLED = "filled";
    public static final String STATUS_FILLED_PARTIAL = "filled_partial";
    public static final String STATUS_EVAC_NO_ROOM = "evac_no_room";
    public static final String STATUS_OFFLINE = "offline";
    public static final String STATUS_CRAFT_STARTED = "craft_started";
    public static final String STATUS_CRAFT_NONE_MISSING = "craft_none_missing";
    public static final String STATUS_CRAFT_FAILED = "craft_failed";
    public static final String STATUS_NO_BLUEPRINT = "no_blueprint";

    private ServerBenchBlueprintService() {
    }

    public record ComponentAvailabilityEntry(
            Identifier itemId,
            int requiredPerUnit,
            long inNetwork,
            int inInventory,
            long missing,
            boolean craftable
    ) {
    }

    public record BlueprintAvailabilitySnapshot(
            UUID blueprintId,
            List<ComponentAvailabilityEntry> entries,
            int totalMissingTypes,
            long totalMissingUnits,
            boolean ready
    ) {
        public BlueprintAvailabilitySnapshot {
            entries = (entries == null) ? List.of() : List.copyOf(entries);
        }
    }

    public record AutoFillResult(
            boolean success,
            String statusCode,
            int evacuatedToNetwork,
            int evacuatedToInventory,
            int pulledFromNetwork,
            int pulledFromInventory,
            int missingCount
    ) {
    }

    public record CraftMissingResult(
            boolean success,
            String statusCode,
            int jobsStarted,
            int failedTargets
    ) {
    }

    // -------------------------------------------------------------------------
    // Pure FML-free helpers
    // -------------------------------------------------------------------------

    /**
     * Strict blank-component guard preventing bound drives, assembled servers, populated blades,
     * or items with custom components from ever being overwritten or pulled automatically.
     */
    public static boolean isEligibleBlankComponent(
            boolean hasDrivePartition,
            boolean hasServerHw,
            boolean hasBladeHw,
            boolean hasOtherCustomComponents
    ) {
        return !hasDrivePartition && !hasServerHw && !hasBladeHw && !hasOtherCustomComponents;
    }

    public static long computeMissingDeficit(
            int requiredPerUnit,
            int batchMultiplier,
            long inNetwork,
            int inInventory
    ) {
        long needed = (long) Math.max(0, requiredPerUnit) * (long) Math.max(1, batchMultiplier);
        long have = Math.max(0L, inNetwork) + (long) Math.max(0, inInventory);
        return Math.max(0L, needed - have);
    }

    public static int normalizeBatchMultiplier(int multiplier) {
        return switch (multiplier) {
            case 2 -> 2;
            case 4 -> 4;
            case 8 -> 8;
            default -> 1;
        };
    }

    public static BlueprintAvailabilitySnapshot computeAvailability(
            ServerBlueprint blueprint,
            Map<Identifier, Long> networkCounts,
            Map<Identifier, Integer> inventoryCounts,
            Set<Identifier> craftableIds,
            int batchMultiplier
    ) {
        int mult = normalizeBatchMultiplier(batchMultiplier);
        Map<Identifier, Integer> required = blueprint.computeRequiredComponents();
        List<ComponentAvailabilityEntry> entries = new ArrayList<>(required.size());
        int missingTypes = 0;
        long missingUnits = 0L;
        for (Map.Entry<Identifier, Integer> e : required.entrySet()) {
            Identifier id = e.getKey();
            int reqPerUnit = e.getValue();
            long inNet = Math.max(0L, networkCounts.getOrDefault(id, 0L));
            int inInv = Math.max(0, inventoryCounts.getOrDefault(id, 0));
            long missing = computeMissingDeficit(reqPerUnit, mult, inNet, inInv);
            boolean craftable = craftableIds.contains(id);
            if (missing > 0L) {
                missingTypes++;
                missingUnits += missing;
            }
            entries.add(new ComponentAvailabilityEntry(id, reqPerUnit, inNet, inInv, missing, craftable));
        }
        return new BlueprintAvailabilitySnapshot(
                blueprint.blueprintId(),
                entries,
                missingTypes,
                missingUnits,
                missingTypes == 0
        );
    }

    // -------------------------------------------------------------------------
    // Live Minecraft adapters
    // -------------------------------------------------------------------------

    public static boolean isStackEligibleBlank(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        Long partitionId = stack.get(ModDataComponents.DRIVE_PARTITION.get());
        boolean hasDrivePartition = partitionId != null && partitionId > 0L;
        boolean hasServerHw = stack.has(ModDataComponents.SERVER_HARDWARE.get());
        boolean hasBladeHw = stack.has(ModDataComponents.BLADE_HARDWARE.get());
        boolean hasOtherCustom = hasNonTrivialCustomComponents(stack);
        return isEligibleBlankComponent(hasDrivePartition, hasServerHw, hasBladeHw, hasOtherCustom);
    }

    private static boolean hasNonTrivialCustomComponents(ItemStack stack) {
        var patch = stack.getComponentsPatch();
        if (patch.isEmpty()) {
            return false;
        }
        DataComponentType<?> drivePartType = ModDataComponents.DRIVE_PARTITION.get();
        DataComponentType<?> serverHwType = ModDataComponents.SERVER_HARDWARE.get();
        DataComponentType<?> bladeHwType = ModDataComponents.BLADE_HARDWARE.get();
        for (Map.Entry<DataComponentType<?>, Optional<?>> entry : patch.entrySet()) {
            DataComponentType<?> type = entry.getKey();
            if (type == DataComponents.MAX_STACK_SIZE
                    || type == drivePartType
                    || type == serverHwType
                    || type == bladeHwType) {
                continue;
            }
            return true;
        }
        return false;
    }

    public static Map<Identifier, Integer> countBlankItemsInInventory(Inventory playerInv) {
        Map<Identifier, Integer> counts = new LinkedHashMap<>();
        for (int i = 0; i < PLAYER_MAIN_AND_HOTBAR_SLOTS; i++) {
            ItemStack stack = playerInv.getItem(i);
            if (!isStackEligibleBlank(stack)) {
                continue;
            }
            Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            if (id != null) {
                counts.merge(id, stack.getCount(), Integer::sum);
            }
        }
        return counts;
    }

    public static BlueprintAvailabilitySnapshot computeLiveAvailability(
            ServerPlayer player,
            NodePos benchPos,
            ServerBlueprint blueprint,
            int batchMultiplier,
            @Nullable BeyondStorageRuntimeManager runtime
    ) {
        Map<Identifier, Integer> invCounts = countBlankItemsInInventory(player.getInventory());
        Set<Identifier> reqIds = blueprint.computeRequiredComponents().keySet();
        BeyondStorageRuntimeManager.BenchNetworkQueryResult netQuery =
                (runtime != null)
                        ? runtime.queryBenchNetwork(benchPos, reqIds)
                        : BeyondStorageRuntimeManager.BenchNetworkQueryResult.OFFLINE;
        return computeAvailability(blueprint, netQuery.visibleCounts(), invCounts, netQuery.craftableIds(), batchMultiplier);
    }

    /**
     * Atomically evacuates bench slots {@code 0..102} (aborting before moving anything if there
     * is insufficient space) and then fills blank blueprint components from network storage first,
     * falling back to the player's inventory.
     */
    public static AutoFillResult autoFillBlueprint(
            ServerPlayer player,
            NodePos benchPos,
            Container benchInventory,
            ServerBenchStateController<ItemStack> controller,
            ServerBlueprint blueprint,
            HardwareLookup lookup,
            @Nullable BeyondStorageRuntimeManager runtime
    ) {
        Inventory playerInv = player.getInventory();
        BeyondStorageRuntimeManager.BenchNetworkQueryResult netQuery =
                (runtime != null)
                        ? runtime.queryBenchNetwork(benchPos, Set.of())
                        : BeyondStorageRuntimeManager.BenchNetworkQueryResult.OFFLINE;
        boolean online = runtime != null && netQuery.online() && netQuery.networkId() > 0L;
        long networkId = online ? netQuery.networkId() : 0L;

        // Step 1a: Collect non-empty bench stacks and simulate lossless evacuation BEFORE moving anything.
        List<ItemStack> benchStacks = new ArrayList<>();
        List<Boolean> benchPlainFlags = new ArrayList<>();
        for (int i = 0; i < ServerBenchEngine.TOTAL_PERSISTED_SLOTS; i++) {
            ItemStack s = benchInventory.getItem(i);
            if (!s.isEmpty()) {
                benchStacks.add(s.copy());
                benchPlainFlags.add(isStackEligibleBlank(s));
            }
        }

        // Simulate destination counts (plain items -> storage first if online, overflow & protected -> player inv).
        long simRemainingBw = online ? netQuery.remainingBwSubUnits() : 0L;
        Map<Identifier, Integer> simNetFitRemaining = new LinkedHashMap<>();
        int[] simToNetwork = new int[benchStacks.size()];
        ItemStack[] simInv = new ItemStack[PLAYER_MAIN_AND_HOTBAR_SLOTS];
        for (int i = 0; i < PLAYER_MAIN_AND_HOTBAR_SLOTS; i++) {
            simInv[i] = playerInv.getItem(i).copy();
        }

        for (int idx = 0; idx < benchStacks.size(); idx++) {
            ItemStack stack = benchStacks.get(idx);
            boolean plain = benchPlainFlags.get(idx);
            int remaining = stack.getCount();
            if (plain && online && runtime != null) {
                Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
                if (id != null) {
                    int cachedFit = simNetFitRemaining.computeIfAbsent(id,
                            k -> runtime.simulateInsertPlainItemForBench(networkId, k, 64 * 103));
                    int maxByBw = (int) Math.min(Integer.MAX_VALUE, simRemainingBw / SUB_UNITS_PER_ITEM);
                    int toNet = Math.min(remaining, Math.min(cachedFit, maxByBw));
                    if (toNet > 0) {
                        simToNetwork[idx] = toNet;
                        simNetFitRemaining.put(id, cachedFit - toNet);
                        simRemainingBw -= (long) toNet * SUB_UNITS_PER_ITEM;
                        remaining -= toNet;
                    }
                }
            }
            if (remaining > 0) {
                ItemStack overflow = stack.copyWithCount(remaining);
                int leftover = simulateInsertIntoInventory(simInv, overflow);
                if (leftover > 0) {
                    return new AutoFillResult(false, STATUS_EVAC_NO_ROOM, 0, 0, 0, 0, 0);
                }
            }
        }

        // Step 1b: Commit lossless evacuation (all slots verified to fit).
        int evacuatedToNet = 0;
        int evacuatedToInv = 0;
        int pulledFromNet = 0;
        int pulledFromInv = 0;
        int missingCount = 0;

        controller.setLoading(true);
        try {
            for (int i = 0; i < ServerBenchEngine.TOTAL_PERSISTED_SLOTS; i++) {
                if (!benchInventory.getItem(i).isEmpty()) {
                    benchInventory.setItem(i, ItemStack.EMPTY);
                }
            }
            for (int idx = 0; idx < benchStacks.size(); idx++) {
                ItemStack stack = benchStacks.get(idx);
                int remaining = stack.getCount();
                int plannedNet = simToNetwork[idx];
                if (plannedNet > 0 && online && runtime != null) {
                    Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
                    if (id != null) {
                        int moved = runtime.insertPlainItemForBench(networkId, id, plannedNet);
                        evacuatedToNet += moved;
                        remaining -= moved;
                    }
                }
                if (remaining > 0) {
                    ItemStack leftover = insertIntoInventory(playerInv, stack.copyWithCount(remaining));
                    int movedToInv = remaining - leftover.getCount();
                    evacuatedToInv += movedToInv;
                    if (!leftover.isEmpty()) {
                        // Safety fallback: never delete an item even under concurrent mutation.
                        if (!playerInv.add(leftover)) {
                            player.drop(leftover, false);
                        }
                    }
                }
            }

            // Step 2: Pull fresh blank components and populate exact bench slots.
            int[] pullCounts = new int[2]; // [0] = network, [1] = inventory

            // Slot 0: Chassis
            ItemStack chassis = pullSingleBlank(blueprint.chassisId(), online, networkId, runtime, playerInv, pullCounts);
            if (!chassis.isEmpty()) {
                benchInventory.setItem(ServerBenchEngine.SLOT_BASE, chassis);
            } else {
                missingCount++;
            }

            // Slot 1: Motherboard
            ItemStack board = pullSingleBlank(blueprint.boardId(), online, networkId, runtime, playerInv, pullCounts);
            if (!board.isEmpty()) {
                benchInventory.setItem(ServerBenchEngine.SLOT_BOARD, board);
            } else {
                missingCount++;
            }

            // Slots 2..5: CPUs then assembled BlueprintBlades (atomic per blade).
            int cpuSlotOffset = 0;
            for (Identifier cpuId : blueprint.cpuIds()) {
                if (cpuSlotOffset >= ServerBenchEngine.CPU_SLOT_COUNT) {
                    break;
                }
                ItemStack cpu = pullSingleBlank(cpuId, online, networkId, runtime, playerInv, pullCounts);
                if (!cpu.isEmpty()) {
                    benchInventory.setItem(ServerBenchEngine.SLOT_CPU_START + cpuSlotOffset, cpu);
                } else {
                    missingCount++;
                }
                cpuSlotOffset++;
            }
            for (ServerBlueprint.BlueprintBlade bladeSpec : blueprint.blades()) {
                if (cpuSlotOffset >= ServerBenchEngine.CPU_SLOT_COUNT) {
                    break;
                }
                ItemStack assembledBlade = pullAndAssembleBlade(bladeSpec, online, networkId, runtime, playerInv, pullCounts);
                if (!assembledBlade.isEmpty()) {
                    benchInventory.setItem(ServerBenchEngine.SLOT_CPU_START + cpuSlotOffset, assembledBlade);
                } else {
                    missingCount++;
                }
                cpuSlotOffset++;
            }

            // Slots 6..29: RAM
            int ramIdx = 0;
            for (Identifier ramId : blueprint.ramIds()) {
                if (ramIdx >= ServerBenchEngine.RAM_SLOT_COUNT) {
                    break;
                }
                ItemStack ram = pullSingleBlank(ramId, online, networkId, runtime, playerInv, pullCounts);
                if (!ram.isEmpty()) {
                    benchInventory.setItem(ServerBenchEngine.SLOT_RAM_START + ramIdx, ram);
                } else {
                    missingCount++;
                }
                ramIdx++;
            }

            // Slots 30..37: GPUs & Expansion Cards (respecting slotWidth == 2).
            int expIdx = 0;
            List<Identifier> allExpansion = new ArrayList<>(blueprint.gpuIds().size() + blueprint.cardIds().size());
            allExpansion.addAll(blueprint.gpuIds());
            allExpansion.addAll(blueprint.cardIds());
            for (Identifier expId : allExpansion) {
                if (expIdx >= ServerBenchEngine.EXP_SLOT_COUNT) {
                    break;
                }
                int slotWidth = resolveSlotWidth(lookup, expId);
                if (expIdx + slotWidth > ServerBenchEngine.EXP_SLOT_COUNT) {
                    missingCount++;
                    continue;
                }
                ItemStack expStack = pullSingleBlank(expId, online, networkId, runtime, playerInv, pullCounts);
                if (!expStack.isEmpty()) {
                    benchInventory.setItem(ServerBenchEngine.SLOT_EXP_START + expIdx, expStack);
                } else {
                    missingCount++;
                }
                expIdx += slotWidth;
            }

            // Slots 38..97: Drives at exact bayIndex (fresh blank drives, 0 partitionIds!).
            for (ServerBlueprint.BlueprintDriveEntry driveEntry : blueprint.drives()) {
                int bay = driveEntry.bayIndex();
                if (bay < 0 || bay >= ServerBenchEngine.DRIVE_SLOT_COUNT) {
                    continue;
                }
                ItemStack drive = pullSingleBlank(driveEntry.driveItemId(), online, networkId, runtime, playerInv, pullCounts);
                if (!drive.isEmpty()) {
                    benchInventory.setItem(ServerBenchEngine.SLOT_DRIVE_START + bay, drive);
                } else {
                    missingCount++;
                }
            }

            // Slot 98: Cosmetic bezel
            if (blueprint.bezelId().isPresent()) {
                ItemStack bezel = pullSingleBlank(blueprint.bezelId().get(), online, networkId, runtime, playerInv, pullCounts);
                if (!bezel.isEmpty()) {
                    benchInventory.setItem(ServerBenchEngine.SLOT_BEZEL, bezel);
                } else {
                    missingCount++;
                }
            }

            // Slots 99..102: Front modules
            int frontIdx = 0;
            for (Identifier frontId : blueprint.frontModules()) {
                if (frontIdx >= ServerBenchEngine.FRONT_SLOT_COUNT) {
                    break;
                }
                ItemStack front = pullSingleBlank(frontId, online, networkId, runtime, playerInv, pullCounts);
                if (!front.isEmpty()) {
                    benchInventory.setItem(ServerBenchEngine.SLOT_FRONT_START + frontIdx, front);
                } else {
                    missingCount++;
                }
                frontIdx++;
            }

            pulledFromNet = pullCounts[0];
            pulledFromInv = pullCounts[1];
            controller.setStoragePriority(blueprint.storagePriority());
            controller.setCustomServerName(blueprint.customServerName());
            controller.setEditingExistingServer(false);
            controller.setSuppressNextUnpack(false);
        } finally {
            controller.setLoading(false);
        }

        playerInv.setChanged();
        String status = (missingCount == 0) ? STATUS_FILLED : STATUS_FILLED_PARTIAL;
        return new AutoFillResult(true, status, evacuatedToNet, evacuatedToInv, pulledFromNet, pulledFromInv, missingCount);
    }

    public static CraftMissingResult craftMissingComponents(
            ServerPlayer player,
            NodePos benchPos,
            ServerBlueprint blueprint,
            int batchMultiplier,
            @Nullable BeyondStorageRuntimeManager runtime
    ) {
        if (runtime == null) {
            return new CraftMissingResult(false, STATUS_OFFLINE, 0, 0);
        }
        Set<Identifier> reqIds = blueprint.computeRequiredComponents().keySet();
        BeyondStorageRuntimeManager.BenchNetworkQueryResult netQuery = runtime.queryBenchNetwork(benchPos, reqIds);
        if (!netQuery.online() || netQuery.networkId() <= 0L) {
            return new CraftMissingResult(false, STATUS_OFFLINE, 0, 0);
        }
        Map<Identifier, Integer> invCounts = countBlankItemsInInventory(player.getInventory());
        BlueprintAvailabilitySnapshot avail = computeAvailability(
                blueprint, netQuery.visibleCounts(), invCounts, netQuery.craftableIds(), batchMultiplier
        );
        if (avail.ready()) {
            return new CraftMissingResult(true, STATUS_CRAFT_NONE_MISSING, 0, 0);
        }
        int started = 0;
        int failed = 0;
        for (ComponentAvailabilityEntry entry : avail.entries()) {
            if (entry.missing() <= 0L) {
                continue;
            }
            if (!entry.craftable()) {
                failed++;
                continue;
            }
            long jobId = runtime.startCraftJob(netQuery.networkId(), entry.itemId(), entry.missing(), false);
            if (jobId > 0L) {
                started++;
            } else {
                failed++;
            }
        }
        String status = (started > 0) ? STATUS_CRAFT_STARTED : STATUS_CRAFT_FAILED;
        return new CraftMissingResult(started > 0, status, started, failed);
    }

    private static ItemStack pullAndAssembleBlade(
            ServerBlueprint.BlueprintBlade spec,
            boolean online,
            long networkId,
            @Nullable BeyondStorageRuntimeManager runtime,
            Inventory playerInv,
            int[] pullCounts
    ) {
        Map<Identifier, Integer> needed = new LinkedHashMap<>();
        needed.merge(spec.bladeItemId(), 1, Integer::sum);
        for (Identifier cpu : spec.cpuIds()) {
            needed.merge(cpu, 1, Integer::sum);
        }
        for (Identifier ram : spec.ramIds()) {
            needed.merge(ram, 1, Integer::sum);
        }

        // Pre-flight check so we never consume partial blade components.
        Map<Identifier, Integer> invCounts = countBlankItemsInInventory(playerInv);
        for (Map.Entry<Identifier, Integer> e : needed.entrySet()) {
            int haveInv = invCounts.getOrDefault(e.getKey(), 0);
            int haveNet = (online && runtime != null)
                    ? runtime.countAvailablePlainItemForBench(networkId, e.getKey())
                    : 0;
            if (haveInv + haveNet < e.getValue()) {
                return ItemStack.EMPTY;
            }
        }

        ItemStack bladeStack = pullSingleBlank(spec.bladeItemId(), online, networkId, runtime, playerInv, pullCounts);
        if (bladeStack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        for (Identifier cpu : spec.cpuIds()) {
            pullSingleBlank(cpu, online, networkId, runtime, playerInv, pullCounts);
        }
        for (Identifier ram : spec.ramIds()) {
            pullSingleBlank(ram, online, networkId, runtime, playerInv, pullCounts);
        }
        if (!spec.cpuIds().isEmpty() || !spec.ramIds().isEmpty()) {
            bladeStack.set(ModDataComponents.BLADE_HARDWARE.get(), new BladeHardwareComponent(spec.cpuIds(), spec.ramIds()));
        }
        return bladeStack;
    }

    private static ItemStack pullSingleBlank(
            Identifier itemId,
            boolean online,
            long networkId,
            @Nullable BeyondStorageRuntimeManager runtime,
            Inventory playerInv,
            int[] pullCounts
    ) {
        if (online && runtime != null) {
            int pulled = runtime.extractPlainItemForBench(networkId, itemId, 1);
            if (pulled > 0) {
                Item item = BuiltInRegistries.ITEM.getValue(itemId);
                if (item != Items.AIR) {
                    pullCounts[0] += 1;
                    return new ItemStack(item, 1);
                }
            }
        }
        for (int i = 0; i < PLAYER_MAIN_AND_HOTBAR_SLOTS; i++) {
            ItemStack slotStack = playerInv.getItem(i);
            if (!isStackEligibleBlank(slotStack)) {
                continue;
            }
            Identifier slotId = BuiltInRegistries.ITEM.getKey(slotStack.getItem());
            if (itemId.equals(slotId)) {
                ItemStack single = slotStack.split(1);
                if (slotStack.isEmpty()) {
                    playerInv.setItem(i, ItemStack.EMPTY);
                }
                pullCounts[1] += 1;
                return single;
            }
        }
        return ItemStack.EMPTY;
    }

    private static int resolveSlotWidth(HardwareLookup lookup, Identifier itemId) {
        return lookup.findByItem(itemId)
                .map(def -> Math.max(1, def.compatibility().slotWidth()))
                .orElse(1);
    }

    private static int simulateInsertIntoInventory(ItemStack[] simInv, ItemStack toInsert) {
        int remaining = toInsert.getCount();
        int maxStack = toInsert.getMaxStackSize();
        for (int i = 0; i < simInv.length && remaining > 0; i++) {
            ItemStack existing = simInv[i];
            if (!existing.isEmpty() && ItemStack.isSameItemSameComponents(existing, toInsert)) {
                int space = Math.min(maxStack, existing.getMaxStackSize()) - existing.getCount();
                if (space > 0) {
                    int add = Math.min(space, remaining);
                    existing.grow(add);
                    remaining -= add;
                }
            }
        }
        for (int i = 0; i < simInv.length && remaining > 0; i++) {
            if (simInv[i].isEmpty()) {
                int add = Math.min(maxStack, remaining);
                simInv[i] = toInsert.copyWithCount(add);
                remaining -= add;
            }
        }
        return remaining;
    }

    private static ItemStack insertIntoInventory(Inventory playerInv, ItemStack toInsert) {
        int remaining = toInsert.getCount();
        int maxStack = toInsert.getMaxStackSize();
        for (int i = 0; i < PLAYER_MAIN_AND_HOTBAR_SLOTS && remaining > 0; i++) {
            ItemStack existing = playerInv.getItem(i);
            if (!existing.isEmpty() && ItemStack.isSameItemSameComponents(existing, toInsert)) {
                int space = Math.min(maxStack, existing.getMaxStackSize()) - existing.getCount();
                if (space > 0) {
                    int add = Math.min(space, remaining);
                    existing.grow(add);
                    remaining -= add;
                }
            }
        }
        for (int i = 0; i < PLAYER_MAIN_AND_HOTBAR_SLOTS && remaining > 0; i++) {
            if (playerInv.getItem(i).isEmpty()) {
                int add = Math.min(maxStack, remaining);
                playerInv.setItem(i, toInsert.copyWithCount(add));
                remaining -= add;
            }
        }
        return (remaining <= 0) ? ItemStack.EMPTY : toInsert.copyWithCount(remaining);
    }

    public static boolean isBenchEmpty(Container benchInventory) {
        for (int i = 0; i < ServerBenchEngine.TOTAL_PERSISTED_SLOTS; i++) {
            if (!benchInventory.getItem(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    public static Set<Identifier> collectItemIds(List<ServerBlueprint> blueprints) {
        Set<Identifier> ids = new LinkedHashSet<>();
        for (ServerBlueprint bp : blueprints) {
            ids.addAll(bp.computeRequiredComponents().keySet());
        }
        return ids;
    }
}
