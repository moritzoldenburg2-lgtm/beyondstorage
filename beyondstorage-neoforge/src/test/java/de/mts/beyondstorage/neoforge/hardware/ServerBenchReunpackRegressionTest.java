package de.mts.beyondstorage.neoforge.hardware;

import de.mts.beyondstorage.neoforge.component.BladeHardwareComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchEngine.BenchLayout;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchStateController.SlotRange;
import de.mts.beyondstorage.neoforge.hardware.ServerBenchStateController.UnpackBlockState;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression test suite for Hotfix 2.4D.1 verifying every invariant of
 * {@link ServerBenchStateController} (shared directly by {@code ServerBenchBlockEntity} and
 * {@code ServerBenchMenu}):
 * <ol>
 *     <li>Built server stays packed while untouched in Slot 0 ({@code suppressNextUnpack == true}).</li>
 *     <li>Removing Slot 0 (direct or Shift-click) and save/load resets {@code suppressNextUnpack == false}.</li>
 *     <li>Re-inserting the exact same {@code server_2u} (direct or Shift-click) unpacks all components,
 *         preserving {@code drive_partition == 55L}, {@code maxStackSize == 1}, and {@code bezel_proline}.</li>
 *     <li>Swapping components (adding RAM + changing bezel) and saving preserves {@code partitionId == 55L}
 *         and the updated bezel with zero new partition allocations.</li>
 *     <li>Populated matrix slots ({@code 1..98}) block unpacking with {@link UnpackBlockState#SERVER}
 *         and auto-unpack immediately once the blocking slot is cleared.</li>
 *     <li>Populated {@code blade_node_e5} obeys the exact same re-unpack &amp; strip (0-dupe) invariants.</li>
 * </ol>
 */
class ServerBenchReunpackRegressionTest {
    private static final Identifier CHASSIS_2U = id("chassis_2u");
    private static final Identifier BOARD_E4 = id("board_e4_ent");
    private static final Identifier CPU_E4 = id("cpu_exon_plat_8280");
    private static final Identifier CPU_E5 = id("cpu_exon_g5_8592");
    private static final Identifier RAM_DDR4 = id("ram_ddr4");
    private static final Identifier RAM_DDR5 = id("ram_ddr5");
    private static final Identifier DRIVE_T3 = id("hdd_item_t3");
    private static final Identifier FRONT_BAY_LFF = id("front_bay_lff");
    private static final Identifier BEZEL_PROLINE = id("bezel_proline");
    private static final Identifier BEZEL_SUPERMICRO = id("bezel_supermicro");
    private static final Identifier BLADE_E5 = id("blade_node_e5");

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("beyondstorage", path);
    }

    private record TestStack(
            @Nullable Identifier itemId,
            int count,
            int maxStackSize,
            @Nullable ServerHardwareComponent serverHw,
            @Nullable BladeHardwareComponent bladeHw,
            long drivePartitionId
    ) {
        static final TestStack EMPTY = new TestStack(null, 0, 64, null, null, 0L);

        boolean isEmpty() {
            return this.itemId == null || this.count <= 0;
        }

        static TestStack of(Identifier id) {
            int max = DriveStackingLogic.isDrivePath(id.getPath()) ? 64
                    : (ServerBenchEngine.isAssembledServerItemId(id) ? 1 : 64);
            return new TestStack(id, 1, max, null, null, 0L);
        }

        static TestStack drive(Identifier id, long partitionId) {
            int max = DriveStackingLogic.maxStackSizeForPartitionId(partitionId);
            return new TestStack(id, 1, max, null, null, partitionId);
        }
    }

    private static final ServerBenchStateController.StackAdapter<TestStack> ADAPTER =
            new ServerBenchStateController.StackAdapter<>() {
                @Override
                public TestStack empty() {
                    return TestStack.EMPTY;
                }

                @Override
                public boolean isEmpty(TestStack stack) {
                    return stack.isEmpty();
                }

                @Override
                public TestStack copy(TestStack stack) {
                    return stack;
                }

                @Override
                public TestStack copyWithCount(TestStack stack, int count) {
                    return stack.isEmpty() ? TestStack.EMPTY : new TestStack(
                            stack.itemId, count, stack.maxStackSize, stack.serverHw, stack.bladeHw, stack.drivePartitionId
                    );
                }

                @Override
                public boolean isSameItemSameComponents(TestStack a, TestStack b) {
                    if (a.isEmpty() && b.isEmpty()) {
                        return true;
                    }
                    return Objects.equals(a.itemId, b.itemId)
                            && Objects.equals(a.serverHw, b.serverHw)
                            && Objects.equals(a.bladeHw, b.bladeHw)
                            && a.drivePartitionId == b.drivePartitionId;
                }

                @Override
                public @Nullable Identifier itemIdOf(TestStack stack) {
                    return stack.isEmpty() ? null : stack.itemId;
                }

                @Override
                public TestStack createStack(Identifier itemId) {
                    return TestStack.of(itemId);
                }

                @Override
                public @Nullable ServerHardwareComponent getServerHardware(TestStack stack) {
                    return stack.serverHw;
                }

                @Override
                public TestStack withServerHardware(TestStack stack, ServerHardwareComponent component) {
                    return new TestStack(stack.itemId, 1, 1, component, null, 0L);
                }

                @Override
                public @Nullable BladeHardwareComponent getBladeHardware(TestStack stack) {
                    return stack.bladeHw;
                }

                @Override
                public TestStack withBladeHardware(TestStack stack, BladeHardwareComponent component) {
                    return new TestStack(stack.itemId, stack.count, stack.maxStackSize, null, component, 0L);
                }

                @Override
                public TestStack withoutBladeHardware(TestStack stack) {
                    return new TestStack(stack.itemId, stack.count, stack.maxStackSize, null, null, 0L);
                }

                @Override
                public long getDrivePartitionId(TestStack stack) {
                    return stack.drivePartitionId;
                }

                @Override
                public TestStack withDrivePartition(TestStack stack, long partitionId) {
                    return new TestStack(
                            stack.itemId,
                            1,
                            DriveStackingLogic.maxStackSizeForPartitionId(partitionId),
                            null,
                            null,
                            partitionId
                    );
                }

                @Override
                public boolean isBezel(TestStack stack) {
                    return !stack.isEmpty() && BezelCatalog.isBezelItemId(stack.itemId);
                }
            };

    private record SavedState(
            List<TestStack> items,
            boolean editingExistingServer,
            boolean suppressNextUnpack,
            int storagePriority
    ) {
        SavedState(List<TestStack> items, boolean editingExistingServer, boolean suppressNextUnpack) {
            this(items, editingExistingServer, suppressNextUnpack, 0);
        }
    }

    private static final class BenchHarness {
        final HardwareLookup lookup;
        final List<TestStack> items = new ArrayList<>(ServerBenchEngine.TOTAL_PERSISTED_SLOTS);
        final ServerBenchStateController<TestStack> controller;
        final AtomicInteger changeNotifications = new AtomicInteger();
        boolean notifying;

        BenchHarness(HardwareLookup lookup) {
            this.lookup = lookup;
            for (int i = 0; i < ServerBenchEngine.TOTAL_PERSISTED_SLOTS; i++) {
                this.items.add(TestStack.EMPTY);
            }
            this.controller = new ServerBenchStateController<>(
                    new ServerBenchStateController.SlotStore<>() {
                        @Override
                        public TestStack getItem(int slot) {
                            return BenchHarness.this.items.get(slot);
                        }

                        @Override
                        public void setItemRaw(int slot, TestStack stack) {
                            BenchHarness.this.items.set(slot, stack);
                        }
                    },
                    ADAPTER
            );
        }

        TestStack getItem(int slot) {
            return this.items.get(slot);
        }

        void setItem(int slot, TestStack stack) {
            this.controller.onSlotSet(slot, stack);
            this.items.set(slot, stack);
            onChanged();
        }

        TestStack removeItem(int slot) {
            TestStack prev = this.items.get(slot);
            this.items.set(slot, TestStack.EMPTY);
            if (!prev.isEmpty()) {
                this.controller.onSlotRemoved(slot);
                onChanged();
            }
            return prev;
        }

        /**
         * Simulates Shift-clicking {@code stack} from the player inventory into the bench.
         */
        boolean shiftClickIntoBench(TestStack stack) {
            BenchLayout layout = ServerBenchEngine.computeLayout(this.controller.buildSnapshot(), this.lookup);
            SlotRange range = this.controller.quickMoveTargetRange(stack, layout, this.lookup);
            if (range == null) {
                return false;
            }
            for (int i = range.startInclusive(); i < range.endExclusive(); i++) {
                if (this.items.get(i).isEmpty()) {
                    setItem(i, ADAPTER.copyWithCount(stack, 1));
                    return true;
                }
            }
            return false;
        }

        /**
         * Simulates Shift-clicking an item out of {@code benchSlot} into the player inventory.
         */
        TestStack shiftClickOutOfBench(int benchSlot) {
            return removeItem(benchSlot);
        }

        boolean buildOrSave(AtomicLong nextPid) {
            boolean ok = this.controller.buildOrSave(
                    this.lookup,
                    ScalingSnapshot.DEFAULT,
                    nextPid::getAndIncrement,
                    newDrives -> {
                    }
            );
            if (ok) {
                onChanged();
            }
            return ok;
        }

        SavedState save() {
            return new SavedState(
                    List.copyOf(this.items),
                    this.controller.isEditingExistingServer(),
                    this.controller.isSuppressNextUnpack(),
                    this.controller.getStoragePriority()
            );
        }

        void load(SavedState saved) {
            this.controller.setLoading(true);
            try {
                for (int i = 0; i < ServerBenchEngine.TOTAL_PERSISTED_SLOTS; i++) {
                    this.items.set(i, saved.items().get(i));
                }
                this.controller.setStoragePriority(saved.storagePriority());
            } finally {
                this.controller.setLoading(false);
            }
            this.controller.onLoadSanitize(saved.editingExistingServer(), saved.suppressNextUnpack(), this.lookup);
        }

        private void onChanged() {
            if (this.controller.isLoading() || this.controller.isUnpackingGuardActive() || this.notifying) {
                return;
            }
            this.notifying = true;
            try {
                this.controller.sanitizeSuppressAgainstBaseSlot();
                this.controller.tryAutoUnpackIfEligible(this.lookup);
                this.changeNotifications.incrementAndGet();
            } finally {
                this.notifying = false;
            }
        }
    }

    private static HardwareLookup buildCatalog() {
        return HardwareLookup.ofDefinitions(List.of(
                chassis("chassis_2u", 2, "standard", 6, 2, 2),
                board("board_e4_ent", 2, Optional.empty(), List.of("lga3647"), "ddr4", "pcie_fh", 2, 8, 4, 4, 4, 80, 50),
                frontModule("front_blank", 0, 0, 0, 0, 0, 0),
                frontModule("front_fan", 0, 0, 0, 15, 0, 45),
                frontModule("front_bay_lff", 4, 0, 0, 5, 2, 0),
                blade("blade_node_e5", "exon_g5", "ddr5", 2, 8, 20, 15),
                cpu("cpu_exon_plat_8280", "lga3647", 28, 2_700, false, 120, 60, 110, 0),
                cpu("cpu_exon_g5_8592", "exon_g5", 64, 3_900, false, 220, 110, 190, 0),
                ram("ram_ddr4", "ddr4", 32_768L, 4, 2),
                ram("ram_ddr5", "ddr5", 65_536L, 6, 3),
                drive("hdd_item_t3", "item", "lff", "sata", 64_000L, 16, 12, 2, 4)
        ));
    }

    @Test
    void fullServer2uBuildRemoveSaveLoadReunpackModifyAndBlockedFlow() {
        HardwareLookup lookup = buildCatalog();
        BenchHarness bench = new BenchHarness(lookup);
        AtomicLong nextPid = new AtomicLong(900L);

        // 1. Build complete server_2u (Chassis + Board + CPU + RAM + hdd_item_t3 #55 + bezel_proline + front_bay_lff, leave front slot 1 empty!)
        bench.setItem(ServerBenchEngine.SLOT_BASE, TestStack.of(CHASSIS_2U));
        bench.setItem(ServerBenchEngine.SLOT_BOARD, TestStack.of(BOARD_E4));
        bench.setItem(ServerBenchEngine.SLOT_CPU_START, TestStack.of(CPU_E4));
        bench.setItem(ServerBenchEngine.SLOT_RAM_START, TestStack.of(RAM_DDR4));
        bench.setItem(ServerBenchEngine.SLOT_DRIVE_START, TestStack.drive(DRIVE_T3, 55L));
        bench.setItem(ServerBenchEngine.SLOT_BEZEL, TestStack.of(BEZEL_PROLINE));
        bench.setItem(ServerBenchEngine.SLOT_FRONT_START, TestStack.of(FRONT_BAY_LFF));
        bench.controller.setStoragePriority(999);
        assertEquals(100, bench.controller.getStoragePriority());
        bench.controller.setStoragePriority(35);

        assertTrue(bench.buildOrSave(nextPid));
        assertEquals(900L, nextPid.get(), "Existing partitionId 55L must not allocate a new ID");

        TestStack builtServer = bench.getItem(ServerBenchEngine.SLOT_BASE);
        assertEquals(id("server_2u"), builtServer.itemId());
        assertNotNull(builtServer.serverHw());
        assertEquals(Optional.of(BEZEL_PROLINE), builtServer.serverHw().bezelId());
        assertEquals(35, builtServer.serverHw().storagePriority());
        assertTrue(bench.controller.isSuppressNextUnpack(), "Freshly built output must suppress auto-unpack");
        assertTrue(bench.controller.areMatrixSlotsEmpty(), "All matrix slots 1..102 must be cleared after build");
        assertFalse(bench.controller.tryAutoUnpackIfEligible(lookup), "Built server must remain packed while untouched");

        // Save/load while server sits in Slot 0 -> stays suppressed and packed
        SavedState packedSave = bench.save();
        BenchHarness reloadedPacked = new BenchHarness(lookup);
        reloadedPacked.load(packedSave);
        assertTrue(reloadedPacked.controller.isSuppressNextUnpack());
        assertFalse(reloadedPacked.controller.tryAutoUnpackIfEligible(lookup));
        assertEquals(id("server_2u"), reloadedPacked.getItem(ServerBenchEngine.SLOT_BASE).itemId());

        // 2. Remove finished server_2u from Slot 0 + save/load -> suppressNextUnpack MUST be false
        TestStack taken = reloadedPacked.shiftClickOutOfBench(ServerBenchEngine.SLOT_BASE);
        assertEquals(id("server_2u"), taken.itemId());
        assertTrue(reloadedPacked.getItem(ServerBenchEngine.SLOT_BASE).isEmpty());
        assertFalse(reloadedPacked.controller.isSuppressNextUnpack());
        assertFalse(reloadedPacked.controller.isEditingExistingServer());

        SavedState emptySave = reloadedPacked.save();
        BenchHarness reopened = new BenchHarness(lookup);
        reopened.load(emptySave);
        assertFalse(reopened.controller.isSuppressNextUnpack());

        // Even corrupt NBT with suppress_next_unpack=true and empty/chassis Slot 0 must sanitize to false
        reopened.load(new SavedState(emptySave.items(), false, true));
        assertFalse(reopened.controller.isSuppressNextUnpack(), "Empty Slot 0 on load must clear suppressNextUnpack");

        List<TestStack> chassisItems = new ArrayList<>(emptySave.items());
        chassisItems.set(ServerBenchEngine.SLOT_BASE, TestStack.of(CHASSIS_2U));
        reopened.load(new SavedState(chassisItems, false, true));
        assertFalse(reopened.controller.isSuppressNextUnpack(), "Non-server Slot 0 on load must clear suppressNextUnpack");
        reopened.removeItem(ServerBenchEngine.SLOT_BASE);

        // 3a. Re-insert exact same finished server_2u directly into Slot 0 -> unpacks immediately
        reopened.setItem(ServerBenchEngine.SLOT_BASE, taken);
        assertServer2uUnpacked(reopened, 55L, BEZEL_PROLINE);
        assertEquals(35, reopened.controller.getStoragePriority());

        // Clear all slots and test 3b: re-insert via Shift-click (quickMove)
        for (int i = 0; i < ServerBenchEngine.TOTAL_PERSISTED_SLOTS; i++) {
            reopened.removeItem(i);
        }
        assertTrue(reopened.shiftClickIntoBench(taken));
        assertServer2uUnpacked(reopened, 55L, BEZEL_PROLINE);
        assertEquals(35, reopened.controller.getStoragePriority());

        // 4. Modify components (add 2nd RAM stick, swap bezel, adjust priority) and [SAVE SERVER]
        reopened.setItem(ServerBenchEngine.SLOT_RAM_START + 1, TestStack.of(RAM_DDR4));
        reopened.setItem(ServerBenchEngine.SLOT_BEZEL, TestStack.of(BEZEL_SUPERMICRO));
        reopened.controller.adjustStoragePriority(-55);
        assertEquals(-20, reopened.controller.getStoragePriority());
        assertTrue(reopened.buildOrSave(nextPid));
        assertEquals(900L, nextPid.get(), "Saving modified server must not allocate new partition ID");

        TestStack updatedServer = reopened.getItem(ServerBenchEngine.SLOT_BASE);
        assertEquals(id("server_2u"), updatedServer.itemId());
        assertNotNull(updatedServer.serverHw());
        assertEquals(2, updatedServer.serverHw().ramIds().size());
        assertEquals(Optional.of(BEZEL_SUPERMICRO), updatedServer.serverHw().bezelId());
        assertEquals(-20, updatedServer.serverHw().storagePriority());
        assertEquals(55L, updatedServer.serverHw().drives().getFirst().partitionId());
        assertTrue(reopened.controller.isSuppressNextUnpack());

        // Swapping Slot 0 directly with another identical server copy (no empty intermediate) must clear guard & unpack!
        reopened.setItem(ServerBenchEngine.SLOT_BASE, updatedServer);
        assertServer2uUnpacked(reopened, 55L, BEZEL_SUPERMICRO);
        assertEquals(-20, reopened.controller.getStoragePriority());
        assertEquals(RAM_DDR4, reopened.getItem(ServerBenchEngine.SLOT_RAM_START + 1).itemId());

        // 5. Blocked-unpack scenario: leftover RAM in Slot 6 prevents unpack until Slot 6 is cleared
        BenchHarness blocked = new BenchHarness(lookup);
        blocked.setItem(ServerBenchEngine.SLOT_RAM_START, TestStack.of(RAM_DDR4));
        blocked.setItem(ServerBenchEngine.SLOT_BASE, updatedServer);

        assertEquals(id("server_2u"), blocked.getItem(ServerBenchEngine.SLOT_BASE).itemId(),
                "Server must NOT unpack while Slot 6 is occupied");
        assertEquals(RAM_DDR4, blocked.getItem(ServerBenchEngine.SLOT_RAM_START).itemId());
        assertEquals(UnpackBlockState.SERVER, blocked.controller.getUnpackBlockState(lookup));
        assertFalse(blocked.buildOrSave(nextPid), "Build/Save must be blocked while unpack is blocked");

        // Clear Slot 6 -> MUST auto-unpack immediately!
        blocked.removeItem(ServerBenchEngine.SLOT_RAM_START);
        assertEquals(UnpackBlockState.NONE, blocked.controller.getUnpackBlockState(lookup));
        assertServer2uUnpacked(blocked, 55L, BEZEL_SUPERMICRO);
        assertEquals(RAM_DDR4, blocked.getItem(ServerBenchEngine.SLOT_RAM_START + 1).itemId());
    }

    @Test
    void populatedBladeNodeReunpacksStripsHardwareAndResavesWithoutDuping() {
        HardwareLookup lookup = buildCatalog();
        BenchHarness bench = new BenchHarness(lookup);
        AtomicLong nextPid = new AtomicLong(100L);

        bench.setItem(ServerBenchEngine.SLOT_BASE, TestStack.of(BLADE_E5));
        bench.setItem(ServerBenchEngine.SLOT_CPU_START, TestStack.of(CPU_E5));
        bench.setItem(ServerBenchEngine.SLOT_RAM_START, TestStack.of(RAM_DDR5));
        assertTrue(bench.buildOrSave(nextPid));

        TestStack builtBlade = bench.getItem(ServerBenchEngine.SLOT_BASE);
        assertEquals(BLADE_E5, builtBlade.itemId());
        assertNotNull(builtBlade.bladeHw());
        assertTrue(bench.controller.isSuppressNextUnpack());
        assertTrue(bench.controller.areMatrixSlotsEmpty());

        // Remove via Shift-click, save/load, re-insert -> unpacks & strips blade_hardware (0 dupe)
        TestStack taken = bench.shiftClickOutOfBench(ServerBenchEngine.SLOT_BASE);
        assertFalse(bench.controller.isSuppressNextUnpack());
        BenchHarness reopened = new BenchHarness(lookup);
        reopened.load(bench.save());
        assertTrue(reopened.shiftClickIntoBench(taken));

        assertEquals(BLADE_E5, reopened.getItem(ServerBenchEngine.SLOT_BASE).itemId());
        assertNull(reopened.getItem(ServerBenchEngine.SLOT_BASE).bladeHw(),
                "Unpacked base blade must strip BLADE_HARDWARE to prevent duping");
        assertEquals(CPU_E5, reopened.getItem(ServerBenchEngine.SLOT_CPU_START).itemId());
        assertEquals(RAM_DDR5, reopened.getItem(ServerBenchEngine.SLOT_RAM_START).itemId());
        assertTrue(reopened.controller.isEditingExistingServer());

        // Add second DDR5 RAM stick and re-save
        reopened.setItem(ServerBenchEngine.SLOT_RAM_START + 1, TestStack.of(RAM_DDR5));
        assertTrue(reopened.buildOrSave(nextPid));
        BladeHardwareComponent savedHw = reopened.getItem(ServerBenchEngine.SLOT_BASE).bladeHw();
        assertNotNull(savedHw);
        assertEquals(List.of(CPU_E5), savedHw.cpuIds());
        assertEquals(List.of(RAM_DDR5, RAM_DDR5), savedHw.ramIds());
        assertTrue(reopened.controller.isSuppressNextUnpack());

        // Blocked-unpack check for blade when leftover RAM sits in Slot 6
        BenchHarness blocked = new BenchHarness(lookup);
        blocked.setItem(ServerBenchEngine.SLOT_RAM_START, TestStack.of(RAM_DDR5));
        blocked.setItem(ServerBenchEngine.SLOT_BASE, reopened.getItem(ServerBenchEngine.SLOT_BASE));
        assertEquals(UnpackBlockState.BLADE, blocked.controller.getUnpackBlockState(lookup));
        assertNotNull(blocked.getItem(ServerBenchEngine.SLOT_BASE).bladeHw());
        assertFalse(blocked.buildOrSave(nextPid));

        blocked.removeItem(ServerBenchEngine.SLOT_RAM_START);
        assertEquals(UnpackBlockState.NONE, blocked.controller.getUnpackBlockState(lookup));
        assertNull(blocked.getItem(ServerBenchEngine.SLOT_BASE).bladeHw());
        assertEquals(CPU_E5, blocked.getItem(ServerBenchEngine.SLOT_CPU_START).itemId());
        assertEquals(RAM_DDR5, blocked.getItem(ServerBenchEngine.SLOT_RAM_START).itemId());
        assertEquals(RAM_DDR5, blocked.getItem(ServerBenchEngine.SLOT_RAM_START + 1).itemId());
    }

    private static void assertServer2uUnpacked(BenchHarness bench, long expectedPartitionId, Identifier expectedBezel) {
        assertEquals(CHASSIS_2U, bench.getItem(ServerBenchEngine.SLOT_BASE).itemId());
        assertEquals(BOARD_E4, bench.getItem(ServerBenchEngine.SLOT_BOARD).itemId());
        assertEquals(CPU_E4, bench.getItem(ServerBenchEngine.SLOT_CPU_START).itemId());
        assertEquals(RAM_DDR4, bench.getItem(ServerBenchEngine.SLOT_RAM_START).itemId());

        TestStack drive = bench.getItem(ServerBenchEngine.SLOT_DRIVE_START);
        assertEquals(DRIVE_T3, drive.itemId());
        assertEquals(expectedPartitionId, drive.drivePartitionId());
        assertEquals(DriveStackingLogic.BOUND_DRIVE_MAX_STACK, drive.maxStackSize());

        assertEquals(expectedBezel, bench.getItem(ServerBenchEngine.SLOT_BEZEL).itemId());
        assertEquals(FRONT_BAY_LFF, bench.getItem(ServerBenchEngine.SLOT_FRONT_START).itemId());
        assertTrue(bench.getItem(ServerBenchEngine.SLOT_FRONT_START + 1).isEmpty(),
                "Empty front slot must stay empty on unpack (no free front_blank dupe)");
        assertTrue(bench.controller.isEditingExistingServer());
        assertFalse(bench.controller.isSuppressNextUnpack());
    }

    private static HardwareDefinition chassis(String path, int heightU, String tag, int maxBays, int maxExp, int frontSlots) {
        return new HardwareDefinition(
                id(path), "chassis",
                new HardwareDefinition.Compatibility(1, Optional.empty(), Optional.of(tag), Optional.empty(), List.of(),
                        Optional.empty(), Optional.empty(), 1, 0, 0),
                new HardwareDefinition.Slots(0, 0, 0, 0, maxBays, maxExp, 0, frontSlots, 0, 0, 0, 0, 0),
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(heightU, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, 10, 5, 5)
        );
    }

    private static HardwareDefinition frontModule(
            String path, int lffBays, int sffBays, int nvmeBays, int fe, int heat, int fanCoolingHu
    ) {
        return new HardwareDefinition(
                id(path), "front_module",
                HardwareDefinition.Compatibility.EMPTY,
                new HardwareDefinition.Slots(0, 0, 0, 0, 0, 0, 0, 0, 0, lffBays, sffBays, nvmeBays, 0),
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, heat, heat, 0, fanCoolingHu)
        );
    }

    private static HardwareDefinition board(
            String path, int minU, Optional<String> reqTag, List<String> sockets, String memType, String slotType,
            int cpuSockets, int ramSlots, int expSlots, int onboardBays, int maxGpus, int fe, int heat
    ) {
        return new HardwareDefinition(
                id(path), "board",
                new HardwareDefinition.Compatibility(minU, reqTag, Optional.empty(), Optional.empty(), sockets,
                        Optional.of(memType), Optional.of(slotType), 1, 0, maxGpus),
                new HardwareDefinition.Slots(cpuSockets, ramSlots, expSlots, onboardBays, 0, 0),
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, heat, heat)
        );
    }

    private static HardwareDefinition blade(
            String path, String socket, String memType, int cpuSockets, int ramSlots, int fe, int heat
    ) {
        return new HardwareDefinition(
                id(path), "blade",
                new HardwareDefinition.Compatibility(4, Optional.of("blade"), Optional.empty(), Optional.of(socket), List.of(),
                        Optional.of(memType), Optional.of("blade_bay"), 1, 0, 0),
                new HardwareDefinition.Slots(cpuSockets, ramSlots, 0, 0, 0, 0),
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, heat, heat)
        );
    }

    private static HardwareDefinition cpu(
            String path, String socket, int cores, int clockMhz, boolean highClock, int fe, int idle, int load, int maxPerServer
    ) {
        return new HardwareDefinition(
                id(path), "cpu",
                new HardwareDefinition.Compatibility(1, Optional.empty(), Optional.empty(), Optional.of(socket), List.of(),
                        Optional.empty(), Optional.empty(), 1, maxPerServer, 0),
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, cores, clockMhz, highClock, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, idle, load)
        );
    }

    private static HardwareDefinition ram(String path, String memType, long ramMb, int fe, int heat) {
        return new HardwareDefinition(
                id(path), "ram",
                new HardwareDefinition.Compatibility(1, Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                        Optional.of(memType), Optional.empty(), 1, 0, 0),
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, ramMb, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, heat, heat)
        );
    }

    private static HardwareDefinition drive(
            String path, String kind, String formFactor, String storageInterface,
            long capacity, int bwPerTick, int fe, int idle, int load
    ) {
        return new HardwareDefinition(
                id(path), "drive",
                new HardwareDefinition.Compatibility(1, Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                        Optional.empty(), Optional.empty(), 1, 0, 0, 0, false,
                        List.of(), List.of(), Optional.of(formFactor), Optional.of(storageInterface), false),
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.of(kind), capacity,
                        0, 0, 0, 0L, 0L, 0, 0, fe, idle, load, bwPerTick, 0)
        );
    }
}
