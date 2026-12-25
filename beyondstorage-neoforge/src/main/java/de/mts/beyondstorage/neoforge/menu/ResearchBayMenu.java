package de.mts.beyondstorage.neoforge.menu;

import de.mts.beyondstorage.neoforge.blockentity.ResearchBayBlockEntity;
import de.mts.beyondstorage.neoforge.network.ResearchBayActionPayload;
import de.mts.beyondstorage.neoforge.network.ResearchBayTelemetryPayload;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModMenus;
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

import java.util.Objects;

/**
 * Container menu for {@code beyondstorage:research_bay}: 1 preview station slot ({@code 0}),
 * 36 player inventory slots ({@code 1..36}), and 5-tick pull-delta telemetry sync.
 */
public final class ResearchBayMenu extends AbstractContainerMenu {
    public static final int IMAGE_WIDTH = 340;
    public static final int IMAGE_HEIGHT = 236;

    public static final int PREVIEW_SLOT_X = 14;
    public static final int PREVIEW_SLOT_Y = 48;
    public static final int INV_LEFT_X = 89;
    public static final int INV_TOP_Y = 156;

    public static final int POLL_INTERVAL_TICKS = 5;
    public static final int MACHINE_SLOT_COUNT = 1;
    public static final int PLAYER_SLOT_END = MACHINE_SLOT_COUNT + 36;

    private final BlockPos bayPos;
    private final @Nullable ResearchBayBlockEntity bayBe;
    private final Container container;
    private final ContainerLevelAccess access;
    private final Player player;

    private int ticksSinceLastPoll;
    private boolean initialSent;
    private @Nullable ResearchBayTelemetryPayload lastSentPayload;

    public ResearchBayMenu(int containerId, Inventory playerInventory, ResearchBayBlockEntity be) {
        super(ModMenus.RESEARCH_BAY.get(), containerId);
        this.bayBe = be;
        this.bayPos = be.getBlockPos();
        this.container = be.getInventory();
        this.player = playerInventory.player;
        this.access = (be.getLevel() != null)
                ? ContainerLevelAccess.create(be.getLevel(), this.bayPos)
                : ContainerLevelAccess.NULL;
        addSlot(new Slot(this.container, ResearchBayBlockEntity.PREVIEW_SLOT_INDEX, PREVIEW_SLOT_X, PREVIEW_SLOT_Y));
        addStandardInventorySlots(playerInventory, INV_LEFT_X, INV_TOP_Y);
    }

    public ResearchBayMenu(int containerId, Inventory playerInventory, RegistryFriendlyByteBuf extraData) {
        super(ModMenus.RESEARCH_BAY.get(), containerId);
        this.bayPos = extraData.readBlockPos();
        this.player = playerInventory.player;
        this.bayBe = (playerInventory.player.level().getBlockEntity(this.bayPos) instanceof ResearchBayBlockEntity be)
                ? be
                : null;
        this.container = (this.bayBe != null) ? this.bayBe.getInventory() : new SimpleContainer(MACHINE_SLOT_COUNT);
        this.access = ContainerLevelAccess.NULL;
        addSlot(new Slot(this.container, ResearchBayBlockEntity.PREVIEW_SLOT_INDEX, PREVIEW_SLOT_X, PREVIEW_SLOT_Y));
        addStandardInventorySlots(playerInventory, INV_LEFT_X, INV_TOP_Y);
    }

    public BlockPos getResearchBayPos() {
        return this.bayPos;
    }

    public ItemStack getPreviewItem() {
        return this.container.getItem(ResearchBayBlockEntity.PREVIEW_SLOT_INDEX);
    }

    @Override
    public boolean stillValid(Player player) {
        return AbstractContainerMenu.stillValid(this.access, player, ModBlocks.RESEARCH_BAY.get());
    }

    @Override
    public void sendAllDataToRemote() {
        super.sendAllDataToRemote();
        forcePushTelemetry();
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (!(this.player instanceof ServerPlayer serverPlayer) || this.bayBe == null) {
            return;
        }
        this.ticksSinceLastPoll++;
        if (!this.initialSent || this.ticksSinceLastPoll >= POLL_INTERVAL_TICKS) {
            this.ticksSinceLastPoll = 0;
            pushTelemetryIfChanged(serverPlayer);
        }
    }

    public void forcePushTelemetry() {
        if (this.player instanceof ServerPlayer serverPlayer && this.bayBe != null) {
            this.ticksSinceLastPoll = 0;
            pushTelemetryIfChanged(serverPlayer);
        }
    }

    public void handleAction(ServerPlayer serverPlayer, byte action, short kernelId, int recipeId) {
        if (this.bayBe == null || !(serverPlayer.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        switch (action) {
            case ResearchBayActionPayload.ACTION_START_HARDWARE_ANALYSIS ->
                    this.bayBe.tryStartHardwareAnalysis(serverLevel);
            case ResearchBayActionPayload.ACTION_START_RECIPE_ANALYSIS ->
                    this.bayBe.tryStartRecipeAnalysis(serverLevel, kernelId, recipeId);
            case ResearchBayActionPayload.ACTION_TOGGLE_KERNEL_LOAD ->
                    this.bayBe.tryToggleKernelLoad(serverLevel, kernelId);
            default -> {
                return;
            }
        }
        forcePushTelemetry();
    }

    private void pushTelemetryIfChanged(ServerPlayer serverPlayer) {
        if (this.bayBe == null || !(serverPlayer.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        this.bayBe.refreshScanningStateFromRuntime(serverLevel);
        ResearchBayTelemetryPayload payload = this.bayBe.buildTelemetry(serverLevel);
        if (!this.initialSent || !Objects.equals(payload, this.lastSentPayload)) {
            this.initialSent = true;
            this.lastSentPayload = payload;
            PacketDistributor.sendToPlayer(serverPlayer, payload);
        }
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

        if (index == 0) {
            if (!moveItemStackTo(stack, MACHINE_SLOT_COUNT, PLAYER_SLOT_END, true)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (!moveItemStackTo(stack, 0, MACHINE_SLOT_COUNT, false)) {
                if (index < MACHINE_SLOT_COUNT + 27) {
                    if (!moveItemStackTo(stack, MACHINE_SLOT_COUNT + 27, PLAYER_SLOT_END, false)) {
                        return ItemStack.EMPTY;
                    }
                } else {
                    if (!moveItemStackTo(stack, MACHINE_SLOT_COUNT, MACHINE_SLOT_COUNT + 27, false)) {
                        return ItemStack.EMPTY;
                    }
                }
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
