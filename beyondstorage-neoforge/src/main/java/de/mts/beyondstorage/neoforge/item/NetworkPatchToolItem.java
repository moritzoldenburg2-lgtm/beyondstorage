package de.mts.beyondstorage.neoforge.item;

import de.mts.beyondstorage.neoforge.block.AccessPointBlock;
import de.mts.beyondstorage.neoforge.block.EnterpriseAccessPointBlock;
import de.mts.beyondstorage.neoforge.block.ServerRackBlock;
import de.mts.beyondstorage.neoforge.block.TerminalBlock;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.component.PatchToolSelectionComponent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Handheld {@code network_patch_tool} for selecting source and target physical ports across
 * racks, access points, and terminals. Delegates block-click popup/patching logic to a pluggable
 * handler hook wired during Wave 2B/4A.
 */
public class NetworkPatchToolItem extends Item {
    private static volatile @Nullable Supplier<DataComponentType<PatchToolSelectionComponent>> selectionComponentSupplier;
    private static volatile @Nullable PatchToolBlockHandler blockHandler;

    public NetworkPatchToolItem(Item.Properties properties) {
        super(properties.stacksTo(1));
    }

    public static void setSelectionComponentSupplier(
            @Nullable Supplier<DataComponentType<PatchToolSelectionComponent>> supplier
    ) {
        selectionComponentSupplier = supplier;
    }

    public static @Nullable DataComponentType<PatchToolSelectionComponent> getSelectionComponentType() {
        Supplier<DataComponentType<PatchToolSelectionComponent>> supplier = selectionComponentSupplier;
        return (supplier == null) ? null : supplier.get();
    }

    public static void setBlockHandler(@Nullable PatchToolBlockHandler handler) {
        blockHandler = handler;
    }

    public static @Nullable PatchToolBlockHandler getBlockHandler() {
        return blockHandler;
    }

    public static PatchToolSelectionComponent getSelection(ItemStack stack) {
        DataComponentType<PatchToolSelectionComponent> type = getSelectionComponentType();
        if (type == null || stack.isEmpty()) {
            return PatchToolSelectionComponent.EMPTY;
        }
        PatchToolSelectionComponent selection = stack.get(type);
        return (selection == null) ? PatchToolSelectionComponent.EMPTY : selection;
    }

    public static void setSelection(ItemStack stack, @Nullable PatchToolSelectionComponent selection) {
        DataComponentType<PatchToolSelectionComponent> type = getSelectionComponentType();
        if (type == null || stack.isEmpty()) {
            return;
        }
        if (selection == null || selection.isEmpty()) {
            stack.remove(type);
        } else {
            stack.set(type, selection);
        }
    }

    public static boolean isSupportedDeviceBlock(BlockState state) {
        Block block = state.getBlock();
        return block instanceof ServerRackBlock
                || block instanceof EnterpriseAccessPointBlock
                || block instanceof AccessPointBlock
                || block instanceof TerminalBlock;
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            TooltipDisplay display,
            Consumer<Component> adder,
            TooltipFlag flag
    ) {
        PatchToolSelectionComponent sel = getSelection(stack);
        if (sel.hasSelection()) {
            String device = sel.pendingDeviceLabel().isEmpty()
                    ? ("Node " + sel.pendingDeviceNodeId())
                    : sel.pendingDeviceLabel();
            String port = sel.pendingPortLabel().isEmpty()
                    ? ("Port " + sel.pendingPortIndex())
                    : sel.pendingPortLabel();
            BlockPos bp = sel.blockPos();
            adder.accept(Component.literal("Pending: " + device + " / " + port).withColor(UiTokens.ACCENT_CYAN));
            adder.accept(Component.literal(
                    "Origin: " + bp.getX() + ", " + bp.getY() + ", " + bp.getZ()
                            + (sel.pendingDimensionId().isEmpty() ? "" : " [" + sel.pendingDimensionId() + "]")
            ).withColor(UiTokens.TEXT_SECONDARY));
            adder.accept(Component.literal("Shift+Right-Click air to clear").withColor(UiTokens.STATUS_AMBER));
        } else {
            adder.accept(Component.literal("Ready: click a rack, AP, or terminal port").withColor(UiTokens.TEXT_SECONDARY));
        }
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        BlockState state = level.getBlockState(pos);
        if (!isSupportedDeviceBlock(state)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!(context.getPlayer() instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.PASS;
        }
        PatchToolBlockHandler handler = blockHandler;
        if (handler != null) {
            return handler.handle(context, serverPlayer, pos, state, context.getItemInHand());
        }
        de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager runtime =
                de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            serverPlayer.sendOverlayMessage(
                    Component.literal("Patch tool offline: runtime unavailable").withColor(UiTokens.STATUS_AMBER)
            );
            return InteractionResult.CONSUME;
        }
        de.mts.beyondstorage.neoforge.controlplane.NetworkControlPlaneManager cp = runtime.getControlPlaneManager();
        de.mts.beyondstorage.neoforge.runtime.NodePos targetPos =
                de.mts.beyondstorage.neoforge.runtime.NodePos.of(level.dimension(), pos);
        long deviceNodeId = 0L;
        for (de.mts.beyondstorage.core.controlplane.ControlPlaneDevice dev : cp.getDevices()) {
            de.mts.beyondstorage.neoforge.runtime.NodePos devPos = cp.getDevicePosition(dev.deviceNodeId());
            if (targetPos.equals(devPos)) {
                deviceNodeId = dev.deviceNodeId();
                break;
            }
        }
        if (deviceNodeId <= 0L && level.getBlockEntity(pos)
                instanceof de.mts.beyondstorage.neoforge.blockentity.EnterpriseAccessPointBlockEntity apBe) {
            if (level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
                apBe.syncToRuntime(serverLevel);
                deviceNodeId = apBe.getDeviceNodeId();
            }
        }
        if (deviceNodeId <= 0L) {
            serverPlayer.sendOverlayMessage(
                    Component.literal("No control-plane ports registered at target").withColor(UiTokens.STATUS_AMBER)
            );
            return InteractionResult.CONSUME;
        }
        PatchToolSelectionComponent selection = getSelection(context.getItemInHand());
        de.mts.beyondstorage.neoforge.network.controlplane.PatchToolPopupOpenPayload popup =
                de.mts.beyondstorage.neoforge.network.controlplane.PatchToolPopupOpenPayload.fromDevice(
                        cp, deviceNodeId, selection);
        if (popup != null) {
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(serverPlayer, popup);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!player.isSecondaryUseActive()) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        ItemStack stack = player.getItemInHand(hand);
        PatchToolSelectionComponent prev = getSelection(stack);
        setSelection(stack, PatchToolSelectionComponent.EMPTY);
        if (player instanceof ServerPlayer serverPlayer) {
            if (prev.hasSelection()) {
                serverPlayer.sendOverlayMessage(
                        Component.literal("Patch selection cleared").withColor(UiTokens.ACCENT_CYAN)
                );
            } else {
                serverPlayer.sendOverlayMessage(
                        Component.literal("Patch selection already empty").withColor(UiTokens.TEXT_SECONDARY)
                );
            }
        }
        return InteractionResult.SUCCESS;
    }

    @FunctionalInterface
    public interface PatchToolBlockHandler {
        InteractionResult handle(
                UseOnContext context,
                ServerPlayer player,
                BlockPos pos,
                BlockState state,
                ItemStack stack
        );
    }
}
