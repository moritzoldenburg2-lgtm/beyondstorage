package de.mts.beyondstorage.neoforge.menu;

import de.mts.beyondstorage.core.network.ExtractorNode;
import de.mts.beyondstorage.core.network.ExtractorSlotStatus;
import de.mts.beyondstorage.core.resource.ResourceKind;
import de.mts.beyondstorage.neoforge.blockentity.CondensateExtractorBlockEntity;
import de.mts.beyondstorage.neoforge.network.ExtractorTelemetryPayload;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModMenus;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
import de.mts.beyondstorage.neoforge.runtime.ExtractorRecipeCatalog;
import de.mts.beyondstorage.neoforge.runtime.ManagedNetwork;
import de.mts.beyondstorage.neoforge.runtime.NodePos;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Container menu for {@code condensate_extractor} (4 vertical core slots + 36 player slots +
 * 5-tick pull-delta telemetry sync).
 */
public final class CondensateExtractorMenu extends AbstractContainerMenu {
    public static final int IMAGE_WIDTH = 276;
    public static final int IMAGE_HEIGHT = 212;
    public static final int CORE_SLOT_X = 12;
    public static final int CORE_SLOT_TOP_Y = 30;
    public static final int CORE_ROW_SPACING = 22;
    public static final int INV_LEFT_X = 57;
    public static final int INV_TOP_Y = 130;
    public static final int CORE_SLOT_COUNT = ExtractorNode.SLOT_COUNT;
    public static final int PLAYER_SLOT_END = CORE_SLOT_COUNT + 36;
    public static final int POLL_INTERVAL_TICKS = 5;

    private final BlockPos extractorPos;
    private final @Nullable CondensateExtractorBlockEntity extractorBe;
    private final Container coreContainer;
    private final ContainerLevelAccess access;
    private final Player player;

    private int ticksSinceLastPoll;
    private boolean initialSent;
    private @Nullable ExtractorTelemetryPayload lastSentPayload;

    public CondensateExtractorMenu(int containerId, Inventory playerInventory, CondensateExtractorBlockEntity be) {
        super(ModMenus.CONDENSATE_EXTRACTOR.get(), containerId);
        this.extractorBe = be;
        this.extractorPos = be.getBlockPos();
        this.coreContainer = be.getCoreInventory();
        this.player = playerInventory.player;
        this.access = (be.getLevel() != null)
                ? ContainerLevelAccess.create(be.getLevel(), this.extractorPos)
                : ContainerLevelAccess.NULL;
        addCoreSlots();
        addStandardInventorySlots(playerInventory, INV_LEFT_X, INV_TOP_Y);
    }

    public CondensateExtractorMenu(int containerId, Inventory playerInventory, RegistryFriendlyByteBuf extraData) {
        super(ModMenus.CONDENSATE_EXTRACTOR.get(), containerId);
        this.extractorPos = extraData.readBlockPos();
        this.player = playerInventory.player;
        this.extractorBe = (playerInventory.player.level().getBlockEntity(this.extractorPos) instanceof CondensateExtractorBlockEntity be)
                ? be
                : null;
        this.coreContainer = (this.extractorBe != null) ? this.extractorBe.getCoreInventory() : new SimpleContainer(CORE_SLOT_COUNT);
        this.access = ContainerLevelAccess.NULL;
        addCoreSlots();
        addStandardInventorySlots(playerInventory, INV_LEFT_X, INV_TOP_Y);
    }

    private void addCoreSlots() {
        for (int i = 0; i < CORE_SLOT_COUNT; i++) {
            addSlot(new Slot(this.coreContainer, i, CORE_SLOT_X, CORE_SLOT_TOP_Y + i * CORE_ROW_SPACING) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return CondensateExtractorBlockEntity.isValidCoreItem(stack);
                }

                @Override
                public int getMaxStackSize() {
                    return 1;
                }
            });
        }
    }

    public BlockPos getExtractorPos() {
        return this.extractorPos;
    }

    @Override
    public boolean stillValid(Player player) {
        return AbstractContainerMenu.stillValid(this.access, player, ModBlocks.CONDENSATE_EXTRACTOR.get());
    }

    @Override
    public void sendAllDataToRemote() {
        super.sendAllDataToRemote();
        forcePushTelemetry();
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (!(this.player instanceof ServerPlayer serverPlayer)
                || this.extractorBe == null
                || !(this.extractorBe.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        this.ticksSinceLastPoll++;
        if (!this.initialSent || this.ticksSinceLastPoll >= POLL_INTERVAL_TICKS) {
            this.ticksSinceLastPoll = 0;
            pushTelemetryIfChanged(serverPlayer, serverLevel);
        }
    }

    public void forcePushTelemetry() {
        if (this.player instanceof ServerPlayer serverPlayer
                && this.extractorBe != null
                && this.extractorBe.getLevel() instanceof ServerLevel serverLevel) {
            this.ticksSinceLastPoll = 0;
            pushTelemetryIfChanged(serverPlayer, serverLevel);
        }
    }

    public void cycleSlotFluid(ServerPlayer player, int slotIndex) {
        if (this.extractorBe == null || !(this.extractorBe.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        this.extractorBe.cycleTargetFluid(slotIndex, serverLevel);
        forcePushTelemetry();
    }

    private void pushTelemetryIfChanged(ServerPlayer serverPlayer, ServerLevel serverLevel) {
        if (this.extractorBe == null) {
            return;
        }
        ExtractorTelemetryPayload payload = buildTelemetry(serverLevel, this.extractorBe);
        if (!this.initialSent || !Objects.equals(payload, this.lastSentPayload)) {
            this.initialSent = true;
            this.lastSentPayload = payload;
            PacketDistributor.sendToPlayer(serverPlayer, payload);
        }
    }

    private static ExtractorTelemetryPayload buildTelemetry(ServerLevel level, CondensateExtractorBlockEntity be) {
        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        NodePos gPos = NodePos.of(level.dimension(), be.getBlockPos());

        long[] netStats = {0L, 0L, 0L}; // [networkId, powered, portDeficit]
        List<ExtractorTelemetryPayload.SlotTelemetry> slots = new ArrayList<>(CORE_SLOT_COUNT);
        for (int i = 0; i < CORE_SLOT_COUNT; i++) {
            slots.add(new ExtractorTelemetryPayload.SlotTelemetry(
                    ExtractorRecipeCatalog.byFluidId(be.getTargetFluid(i)).index(),
                    0, 0, 0L, ExtractorSlotStatus.EMPTY, 0
            ));
        }

        if (runtime != null) {
            runtime.withExclusiveBarrier(topo -> {
                ManagedNetwork net = topo.getNetworkAt(gPos);
                if (net != null) {
                    netStats[0] = net.getNetworkId();
                    netStats[1] = net.getState().getPowerGrid().isPowered() ? 1L : 0L;
                    netStats[2] = net.getState().hasPortDeficit() ? 1L : 0L;
                }
                ExtractorNode node = topo.getExtractorAt(gPos);
                if (node != null) {
                    for (int i = 0; i < CORE_SLOT_COUNT; i++) {
                        ExtractorRecipeCatalog.ExtractorRecipe rec = ExtractorRecipeCatalog.byFluidId(be.getTargetFluid(i));
                        if (!node.isSlotInstalled(i)) {
                            slots.set(i, new ExtractorTelemetryPayload.SlotTelemetry(
                                    rec.index(), 0, 0, 0L, ExtractorSlotStatus.EMPTY, 0
                            ));
                            continue;
                        }
                        long mbPerSec = node.getOutputMbPerBatch(i);
                        long unitOut = Math.max(1L, node.getUnitOutputMb(i));
                        long bwPerUnit = ResourceKind.bandwidthUnitsFor(ResourceKind.FLUID, unitOut);
                        for (ExtractorRecipeCatalog.InputIngredient ing : rec.inputs()) {
                            bwPerUnit += ResourceKind.bandwidthUnitsFor(ing.resourceKind(), ing.amountPerUnit());
                        }
                        long bwSubPerSec = Math.round((double) bwPerUnit * ((double) mbPerSec / (double) unitOut));
                        slots.set(i, new ExtractorTelemetryPayload.SlotTelemetry(
                                rec.index(),
                                (int) Math.min(Integer.MAX_VALUE, mbPerSec),
                                node.getSlotFePerTick(i),
                                bwSubPerSec,
                                node.getSlotStatus(i),
                                (int) Math.min(Integer.MAX_VALUE, node.getPendingOutputMb(i))
                        ));
                    }
                }
                return Boolean.TRUE;
            });
        }

        return new ExtractorTelemetryPayload(
                be.getBlockPos(),
                netStats[0],
                netStats[1] != 0L,
                netStats[2] != 0L,
                slots
        );
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= this.slots.size()) {
            return ItemStack.EMPTY;
        }
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();

        if (index < CORE_SLOT_COUNT) {
            if (!moveItemStackTo(stack, CORE_SLOT_COUNT, PLAYER_SLOT_END, true)) {
                return ItemStack.EMPTY;
            }
        } else if (CondensateExtractorBlockEntity.isValidCoreItem(stack)) {
            if (!moveItemStackTo(stack, 0, CORE_SLOT_COUNT, false)) {
                return ItemStack.EMPTY;
            }
        } else if (index < CORE_SLOT_COUNT + 27) {
            if (!moveItemStackTo(stack, CORE_SLOT_COUNT + 27, PLAYER_SLOT_END, false)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (!moveItemStackTo(stack, CORE_SLOT_COUNT, CORE_SLOT_COUNT + 27, false)) {
                return ItemStack.EMPTY;
            }
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return copy;
    }
}
