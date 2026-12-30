package de.mts.beyondstorage.neoforge.menu;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import de.mts.beyondstorage.neoforge.component.TabletBindingComponent;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.registry.ModItems;
import de.mts.beyondstorage.neoforge.runtime.AccessPointRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Unified immutable access contract describing how a {@link TerminalMenu} was opened:
 * {@code BLOCK_TERMINAL}, 1U {@code RACK_KVM}, or wireless {@code WIRELESS_TABLET}.
 */
public record TerminalAccessSource(
        byte kind,
        BlockPos blockPos,
        int rackBaseU,
        long boundNetworkId,
        Identifier boundDimensionId,
        int inventorySlot,
        InteractionHand hand
) {
    public static final byte KIND_BLOCK_TERMINAL = 0;
    public static final byte KIND_RACK_KVM = 1;
    public static final byte KIND_WIRELESS_TABLET = 2;
    public static final byte KIND_WIRELESS_TERMINAL = 3;

    public static final double MAX_BLOCK_DISTANCE_SQR = 64.0;
    private static final Identifier DEFAULT_DIM = Identifier.withDefaultNamespace("overworld");

    public static final StreamCodec<FriendlyByteBuf, TerminalAccessSource> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public TerminalAccessSource decode(FriendlyByteBuf buf) {
            byte kind = buf.readByte();
            BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
            int baseU = buf.readVarInt();
            long netId = buf.readVarLong();
            Identifier dimId = Identifier.STREAM_CODEC.decode(buf);
            int slot = buf.readVarInt();
            InteractionHand hand = (buf.readByte() == 1) ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            return new TerminalAccessSource(kind, pos, baseU, netId, dimId, slot, hand);
        }

        @Override
        public void encode(FriendlyByteBuf buf, TerminalAccessSource src) {
            buf.writeByte(src.kind);
            BlockPos.STREAM_CODEC.encode(buf, src.blockPos);
            buf.writeVarInt(src.rackBaseU);
            buf.writeVarLong(src.boundNetworkId);
            Identifier.STREAM_CODEC.encode(buf, src.boundDimensionId);
            buf.writeVarInt(src.inventorySlot);
            buf.writeByte(src.hand == InteractionHand.OFF_HAND ? 1 : 0);
        }
    };

    public TerminalAccessSource {
        blockPos = (blockPos == null) ? BlockPos.ZERO : blockPos.immutable();
        boundDimensionId = (boundDimensionId == null) ? DEFAULT_DIM : boundDimensionId;
        hand = (hand == null) ? InteractionHand.MAIN_HAND : hand;
    }

    public static TerminalAccessSource blockTerminal(BlockPos terminalPos) {
        return new TerminalAccessSource(KIND_BLOCK_TERMINAL, terminalPos, -1, 0L, DEFAULT_DIM, -1, InteractionHand.MAIN_HAND);
    }

    public static TerminalAccessSource rackKvm(BlockPos rackPos, int baseU) {
        return new TerminalAccessSource(KIND_RACK_KVM, rackPos, baseU, 0L, DEFAULT_DIM, -1, InteractionHand.MAIN_HAND);
    }

    public static TerminalAccessSource wirelessTablet(
            long networkId,
            Identifier dimensionId,
            int inventorySlot,
            InteractionHand hand
    ) {
        return new TerminalAccessSource(
                KIND_WIRELESS_TABLET,
                BlockPos.ZERO,
                -1,
                networkId,
                dimensionId != null ? dimensionId : Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "unknown"),
                inventorySlot,
                hand != null ? hand : InteractionHand.MAIN_HAND
        );
    }

    public static TerminalAccessSource wirelessTerminal(
            long apDeviceNodeId,
            Identifier dimensionId,
            int inventorySlot,
            InteractionHand hand
    ) {
        return new TerminalAccessSource(
                KIND_WIRELESS_TERMINAL,
                BlockPos.ZERO,
                -1,
                apDeviceNodeId,
                dimensionId != null ? dimensionId : Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "unknown"),
                inventorySlot,
                hand != null ? hand : InteractionHand.MAIN_HAND
        );
    }

    public boolean isWireless() {
        return this.kind == KIND_WIRELESS_TABLET || this.kind == KIND_WIRELESS_TERMINAL;
    }

    public boolean isWirelessTerminal() {
        return this.kind == KIND_WIRELESS_TERMINAL;
    }

    public boolean isRackKvm() {
        return this.kind == KIND_RACK_KVM;
    }

    public boolean isBlockTerminal() {
        return this.kind == KIND_BLOCK_TERMINAL;
    }

    /**
     * Checks whether the player still holds a {@code network_tablet} bound to this access source's
     * {@code (boundNetworkId, boundDimensionId)}, checking the original slot/hand first before
     * scanning the inventory so hotbar swaps do not spuriously disconnect.
     * For {@link #KIND_WIRELESS_TERMINAL}, verifies the player still carries a {@code wireless_network_terminal}.
     */
    public boolean playerStillHasBoundTablet(Player player) {
        if (this.kind == KIND_WIRELESS_TERMINAL) {
            return playerStillHasWirelessTerminal(player);
        }
        if (!isWireless() || this.boundNetworkId <= 0L) {
            return false;
        }
        Inventory inv = player.getInventory();
        if (this.inventorySlot >= 0 && this.inventorySlot < inv.getContainerSize()) {
            if (matchesBoundTablet(inv.getItem(this.inventorySlot))) {
                return true;
            }
        }
        if (matchesBoundTablet(player.getItemInHand(this.hand))) {
            return true;
        }
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (matchesBoundTablet(inv.getItem(i))) {
                return true;
            }
        }
        return false;
    }

    public boolean playerStillHasWirelessTerminal(Player player) {
        if (this.kind != KIND_WIRELESS_TERMINAL) {
            return false;
        }
        Inventory inv = player.getInventory();
        if (this.inventorySlot >= 0 && this.inventorySlot < inv.getContainerSize()) {
            if (inv.getItem(this.inventorySlot).is(ModItems.WIRELESS_NETWORK_TERMINAL.get())) {
                return true;
            }
        }
        if (player.getItemInHand(this.hand).is(ModItems.WIRELESS_NETWORK_TERMINAL.get())) {
            return true;
        }
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i).is(ModItems.WIRELESS_NETWORK_TERMINAL.get())) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesBoundTablet(ItemStack stack) {
        if (stack.isEmpty() || !stack.is(ModItems.NETWORK_TABLET.get())) {
            return false;
        }
        TabletBindingComponent binding = stack.get(ModDataComponents.TABLET_BINDING.get());
        return binding != null
                && binding.networkId() == this.boundNetworkId
                && binding.dimensionId().equals(this.boundDimensionId);
    }

    /**
     * Validates non-wireless block reachability locally (for both client and server {@code stillValid}).
     */
    public boolean isPhysicalBlockValid(Player player) {
        if (this.kind == KIND_BLOCK_TERMINAL) {
            if (!player.level().getBlockState(this.blockPos).is(ModBlocks.TERMINAL.get())) {
                return false;
            }
            return player.distanceToSqr(this.blockPos.getCenter()) <= MAX_BLOCK_DISTANCE_SQR;
        }
        if (this.kind == KIND_RACK_KVM) {
            if (!(player.level().getBlockEntity(this.blockPos) instanceof ServerRackBlockEntity rackBe)) {
                return false;
            }
            if (!rackBe.isKvmModuleAt(this.rackBaseU)) {
                return false;
            }
            return player.distanceToSqr(this.blockPos.getCenter()) <= MAX_BLOCK_DISTANCE_SQR;
        }
        return true;
    }

    /**
     * Pure, headless-testable roaming and connectivity evaluator for wireless {@code network_tablet}
     * sessions. Supports seamless roaming across multiple APs on the same network.
     */
    public static AccessPointRegistry.WirelessQueryResult evaluateWirelessRoaming(
            @Nullable AccessPointRegistry registry,
            long boundNetworkId,
            @Nullable Identifier boundDimensionId,
            boolean hasMatchingTablet,
            boolean networkExists,
            boolean powered,
            boolean portDeficit,
            @Nullable String currentDimensionId,
            int playerChunkX,
            int playerChunkZ
    ) {
        if (!hasMatchingTablet || boundNetworkId <= 0L || boundDimensionId == null) {
            return new AccessPointRegistry.WirelessQueryResult(AccessPointRegistry.WirelessStatus.UNBOUND, null, -1, 0);
        }
        if (!networkExists || registry == null) {
            return new AccessPointRegistry.WirelessQueryResult(AccessPointRegistry.WirelessStatus.NETWORK_OFFLINE, null, -1, 0);
        }
        if (!powered) {
            return new AccessPointRegistry.WirelessQueryResult(AccessPointRegistry.WirelessStatus.UNPOWERED, null, -1, 0);
        }
        if (portDeficit) {
            return new AccessPointRegistry.WirelessQueryResult(AccessPointRegistry.WirelessStatus.PORT_DEFICIT, null, -1, 0);
        }
        if (currentDimensionId == null || !boundDimensionId.toString().equals(currentDimensionId)) {
            return new AccessPointRegistry.WirelessQueryResult(AccessPointRegistry.WirelessStatus.WRONG_DIMENSION, null, -1, 0);
        }
        return registry.querySignal(boundNetworkId, currentDimensionId, playerChunkX, playerChunkZ);
    }
}
