package de.mts.beyondstorage.neoforge.item;

import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.component.WirelessTerminalSessionComponent;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Handheld {@code wireless_network_terminal} device storing active SSID/VLAN/IPv4 session state.
 * Right-click delegates to a pluggable opener hook to launch BeyondOS in wireless session mode.
 */
public class WirelessNetworkTerminalItem extends Item {
    private static volatile @Nullable Supplier<DataComponentType<WirelessTerminalSessionComponent>> sessionComponentSupplier;
    private static volatile @Nullable WirelessOpenHandler openHandler;
    private static volatile @Nullable Runnable clientPreOpenHook;

    public WirelessNetworkTerminalItem(Item.Properties properties) {
        super(properties.stacksTo(1));
    }

    public static void setSessionComponentSupplier(
            @Nullable Supplier<DataComponentType<WirelessTerminalSessionComponent>> supplier
    ) {
        sessionComponentSupplier = supplier;
    }

    public static @Nullable DataComponentType<WirelessTerminalSessionComponent> getSessionComponentType() {
        Supplier<DataComponentType<WirelessTerminalSessionComponent>> supplier = sessionComponentSupplier;
        return (supplier == null) ? null : supplier.get();
    }

    public static void setOpenHandler(@Nullable WirelessOpenHandler handler) {
        openHandler = handler;
    }

    public static @Nullable WirelessOpenHandler getOpenHandler() {
        return openHandler;
    }

    public static void setClientPreOpenHook(@Nullable Runnable hook) {
        clientPreOpenHook = hook;
    }

    public static WirelessTerminalSessionComponent getSession(ItemStack stack) {
        DataComponentType<WirelessTerminalSessionComponent> type = getSessionComponentType();
        if (type == null || stack.isEmpty()) {
            return WirelessTerminalSessionComponent.DISCONNECTED;
        }
        WirelessTerminalSessionComponent session = stack.get(type);
        return (session == null) ? WirelessTerminalSessionComponent.DISCONNECTED : session;
    }

    public static void setSession(ItemStack stack, @Nullable WirelessTerminalSessionComponent session) {
        DataComponentType<WirelessTerminalSessionComponent> type = getSessionComponentType();
        if (type == null || stack.isEmpty()) {
            return;
        }
        if (session == null || !session.isConnected()) {
            stack.remove(type);
        } else {
            stack.set(type, session);
        }
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            TooltipDisplay display,
            Consumer<Component> adder,
            TooltipFlag flag
    ) {
        WirelessTerminalSessionComponent session = getSession(stack);
        if (!session.isConnected()) {
            adder.accept(Component.literal("Status: Disconnected").withColor(UiTokens.STATUS_AMBER));
            adder.accept(Component.literal("Right-click to connect to a nearby AP").withColor(UiTokens.TEXT_SECONDARY));
            return;
        }
        adder.accept(Component.literal("SSID: " + session.connectedSsidName()).withColor(UiTokens.ACCENT_CYAN));
        adder.accept(Component.literal(
                "IP: " + session.formattedAddress() + " | VLAN " + session.connectedVlanId()
        ).withColor(UiTokens.TEXT_PRIMARY));
        adder.accept(Component.literal("GW: " + session.formattedGateway()).withColor(UiTokens.TEXT_SECONDARY));
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide()) {
            Runnable preOpen = clientPreOpenHook;
            if (preOpen != null) {
                preOpen.run();
            }
            return InteractionResult.SUCCESS;
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.PASS;
        }
        ItemStack stack = player.getItemInHand(hand);
        WirelessTerminalSessionComponent session = getSession(stack);
        int slot = (hand == InteractionHand.MAIN_HAND)
                ? serverPlayer.getInventory().getSelectedSlot()
                : Inventory.SLOT_OFFHAND;

        WirelessOpenHandler handler = openHandler;
        if (handler != null) {
            return handler.open(serverPlayer, hand, slot, stack, session);
        }
        de.mts.beyondstorage.neoforge.menu.TerminalMenu.open(
                serverPlayer,
                de.mts.beyondstorage.neoforge.menu.TerminalAccessSource.wirelessTerminal(
                        session.connectedApDeviceNodeId(),
                        level.dimension().identifier(),
                        slot,
                        hand
                ),
                Component.translatable("beyondstorage.ui.beyondos.app.wireless")
        );
        de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager runtime =
                de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager.getActive();
        if (runtime != null) {
            de.mts.beyondstorage.neoforge.network.controlplane.ControlPlaneDeltaPayload.sendToPlayer(
                    serverPlayer,
                    runtime.getControlPlaneManager(),
                    null
            );
        }
        return InteractionResult.SUCCESS;
    }

    @FunctionalInterface
    public interface WirelessOpenHandler {
        InteractionResult open(
                ServerPlayer player,
                InteractionHand hand,
                int inventorySlot,
                ItemStack stack,
                WirelessTerminalSessionComponent session
        );
    }
}
