package de.mts.beyondstorage.neoforge.menu;

import de.mts.beyondstorage.neoforge.block.AbstractCreativeBenchmarkBlock;
import de.mts.beyondstorage.neoforge.blockentity.AbstractCreativeBenchmarkBlockEntity;
import de.mts.beyondstorage.neoforge.network.CreativeBenchmarkTelemetryPayload;
import de.mts.beyondstorage.neoforge.registry.ModMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jspecify.annotations.Nullable;

/**
 * Shared container menu for {@code creative_item_pool} and {@code creative_item_drain}.
 * Pull-delta telemetry is pushed every {@value #POLL_INTERVAL_TICKS} ticks strictly while open.
 */
public final class CreativeBenchmarkMenu extends AbstractContainerMenu {
    public static final int IMAGE_WIDTH = 300;
    public static final int IMAGE_HEIGHT = 214;
    public static final int INV_LEFT_X = 70;
    public static final int INV_TOP_Y = 132;
    public static final int POLL_INTERVAL_TICKS = 4;

    private final BlockPos blockPos;
    private final @Nullable AbstractCreativeBenchmarkBlockEntity blockEntity;
    private final Player player;
    private int ticksSinceSync;
    private @Nullable CreativeBenchmarkTelemetryPayload lastSent;

    public CreativeBenchmarkMenu(int containerId, Inventory playerInventory, FriendlyByteBuf extraData) {
        this(containerId, playerInventory, extraData.readBlockPos(), null);
    }

    public CreativeBenchmarkMenu(int containerId, Inventory playerInventory, AbstractCreativeBenchmarkBlockEntity blockEntity) {
        this(containerId, playerInventory, blockEntity.getBlockPos(), blockEntity);
    }

    private CreativeBenchmarkMenu(
            int containerId,
            Inventory playerInventory,
            BlockPos blockPos,
            @Nullable AbstractCreativeBenchmarkBlockEntity blockEntity
    ) {
        super(ModMenus.CREATIVE_BENCHMARK.get(), containerId);
        this.blockPos = blockPos;
        this.blockEntity = blockEntity;
        this.player = playerInventory.player;

        // Player inventory (slots 0..26)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInventory, col + row * 9 + 9, INV_LEFT_X + col * 18, INV_TOP_Y + row * 18));
            }
        }
        // Hotbar (slots 27..35)
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInventory, col, INV_LEFT_X + col * 18, INV_TOP_Y + 58));
        }

        if (this.player instanceof ServerPlayer serverPlayer && this.blockEntity != null) {
            sendTelemetryNow(serverPlayer);
        }
    }

    public BlockPos getBlockPos() {
        return this.blockPos;
    }

    public @Nullable AbstractCreativeBenchmarkBlockEntity getBlockEntity() {
        return this.blockEntity;
    }

    @Override
    public boolean stillValid(Player player) {
        if (this.blockEntity == null) {
            return true;
        }
        if (this.blockEntity.isRemoved()) {
            return false;
        }
        var level = this.blockEntity.getLevel();
        if (level == null || !(level.getBlockState(this.blockPos).getBlock() instanceof AbstractCreativeBenchmarkBlock)) {
            return false;
        }
        return player.distanceToSqr(this.blockPos.getX() + 0.5, this.blockPos.getY() + 0.5, this.blockPos.getZ() + 0.5) <= 64.0;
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
        // Shift-click copies a phantom count=1 filter without consuming or moving the player's item.
        if (this.blockEntity != null && player instanceof ServerPlayer serverPlayer) {
            this.blockEntity.setFilterFromStack(slot.getItem());
            sendTelemetryNow(serverPlayer);
        }
        return ItemStack.EMPTY;
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (this.blockEntity == null || !(this.player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        this.ticksSinceSync++;
        if (this.ticksSinceSync < POLL_INTERVAL_TICKS) {
            return;
        }
        this.ticksSinceSync = 0;
        CreativeBenchmarkTelemetryPayload payload = CreativeBenchmarkTelemetryPayload.fromBlockEntity(this.blockEntity);
        if (!payload.equals(this.lastSent)) {
            this.lastSent = payload;
            PacketDistributor.sendToPlayer(serverPlayer, payload);
        }
    }

    public void sendTelemetryNow(ServerPlayer serverPlayer) {
        if (this.blockEntity == null) {
            return;
        }
        this.ticksSinceSync = 0;
        CreativeBenchmarkTelemetryPayload payload = CreativeBenchmarkTelemetryPayload.fromBlockEntity(this.blockEntity);
        this.lastSent = payload;
        PacketDistributor.sendToPlayer(serverPlayer, payload);
    }
}
