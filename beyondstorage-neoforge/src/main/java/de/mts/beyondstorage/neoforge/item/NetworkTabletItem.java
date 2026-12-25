package de.mts.beyondstorage.neoforge.item;

import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.component.TabletBindingComponent;
import de.mts.beyondstorage.neoforge.menu.TerminalAccessSource;
import de.mts.beyondstorage.neoforge.menu.TerminalMenu;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.runtime.AccessPointRegistry;
import de.mts.beyondstorage.neoforge.runtime.BeyondStorageRuntimeManager;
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

import java.util.function.Consumer;

/**
 * Wireless handheld {@code network_tablet} linked to a network via {@code access_point}.
 * Performs chunk-independent Chebyshev roaming checks even when racks and APs are unloaded.
 */
public class NetworkTabletItem extends Item {
    public NetworkTabletItem(Item.Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            TooltipDisplay display,
            Consumer<Component> adder,
            TooltipFlag flag
    ) {
        TabletBindingComponent binding = stack.get(ModDataComponents.TABLET_BINDING.get());
        if (binding == null || binding.networkId() <= 0L) {
            adder.accept(Component.translatable("beyondstorage.tooltip.tablet.unlinked").withColor(UiTokens.STATUS_AMBER));
        } else {
            adder.accept(Component.translatable("beyondstorage.tooltip.tablet.linked",
                    binding.networkId(), binding.dimensionId().toString()).withColor(UiTokens.ACCENT_CYAN));
        }
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.PASS;
        }
        ItemStack stack = player.getItemInHand(hand);
        TabletBindingComponent binding = stack.get(ModDataComponents.TABLET_BINDING.get());
        if (binding == null || binding.networkId() <= 0L) {
            serverPlayer.sendOverlayMessage(
                    Component.translatable("beyondstorage.tooltip.tablet.unlinked").withColor(UiTokens.STATUS_AMBER)
            );
            return InteractionResult.FAIL;
        }

        BeyondStorageRuntimeManager runtime = BeyondStorageRuntimeManager.getActive();
        if (runtime == null) {
            serverPlayer.sendOverlayMessage(
                    Component.translatable("beyondstorage.ui.terminal.tablet.runtime_offline").withColor(UiTokens.STATUS_CRIMSON)
            );
            return InteractionResult.FAIL;
        }

        int pChunkX = serverPlayer.blockPosition().getX() >> 4;
        int pChunkZ = serverPlayer.blockPosition().getZ() >> 4;
        String pDim = serverPlayer.level().dimension().identifier().toString();
        BeyondStorageRuntimeManager.WirelessCheckResult check =
                runtime.checkWirelessAccess(binding.networkId(), binding.dimensionId(), true, pDim, pChunkX, pChunkZ);

        AccessPointRegistry.WirelessQueryResult q = check.query();
        switch (q.status()) {
            case CONNECTED -> {
                int slot = (hand == InteractionHand.MAIN_HAND)
                        ? serverPlayer.getInventory().getSelectedSlot()
                        : Inventory.SLOT_OFFHAND;
                TerminalMenu.open(
                        serverPlayer,
                        TerminalAccessSource.wirelessTablet(binding.networkId(), binding.dimensionId(), slot, hand),
                        Component.translatable("beyondstorage.ui.terminal.title_tablet")
                );
                return InteractionResult.SUCCESS;
            }
            case OUT_OF_RANGE -> serverPlayer.sendOverlayMessage(
                    Component.translatable("beyondstorage.ui.terminal.tablet.out_of_range",
                            q.chebyshevDistance(), q.nearestRangeChunks()).withColor(UiTokens.STATUS_AMBER)
            );
            case WRONG_DIMENSION -> serverPlayer.sendOverlayMessage(
                    Component.translatable("beyondstorage.ui.terminal.tablet.wrong_dimension",
                            binding.networkId(), pDim).withColor(UiTokens.STATUS_CRIMSON)
            );
            case NO_ACCESS_POINT -> serverPlayer.sendOverlayMessage(
                    Component.translatable("beyondstorage.ui.terminal.tablet.no_ap",
                            binding.networkId()).withColor(UiTokens.STATUS_CRIMSON)
            );
            case PORT_DEFICIT -> serverPlayer.sendOverlayMessage(
                    Component.translatable("beyondstorage.ui.terminal.tablet.port_deficit",
                            binding.networkId()).withColor(UiTokens.STATUS_CRIMSON)
            );
            case UNPOWERED -> serverPlayer.sendOverlayMessage(
                    Component.translatable("beyondstorage.ui.terminal.tablet.unpowered",
                            binding.networkId()).withColor(UiTokens.STATUS_CRIMSON)
            );
            default -> serverPlayer.sendOverlayMessage(
                    Component.translatable("beyondstorage.ui.terminal.tablet.offline",
                            binding.networkId()).withColor(UiTokens.STATUS_CRIMSON)
            );
        }
        return InteractionResult.FAIL;
    }
}
