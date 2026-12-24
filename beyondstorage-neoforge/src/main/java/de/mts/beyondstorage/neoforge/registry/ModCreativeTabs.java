package de.mts.beyondstorage.neoforge.registry;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers the 2 Creative Tabs for Beyond Storage:
 * <ul>
 *     <li>{@code beyondstorage:hardware} (icon: {@code server_rack})</li>
 *     <li>{@code beyondstorage:materials} (icon: {@code silicon_wafer})</li>
 * </ul>
 * Excludes {@code silicon_stalactite} (no BlockItem) and empty {@code server_1u..server_4u}.
 */
public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, BeyondStorageMod.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> HARDWARE_TAB =
            CREATIVE_TABS.register("hardware", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.beyondstorage.hardware"))
                    .icon(() -> new ItemStack(ModItems.SERVER_RACK.get()))
                    .displayItems((params, output) -> {
                        for (DeferredItem<? extends Item> item : ModItems.HARDWARE_TAB_ITEMS) {
                            output.accept(item.get());
                        }
                    })
                    .build());

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MATERIALS_TAB =
            CREATIVE_TABS.register("materials", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.beyondstorage.materials"))
                    .withTabsBefore(HARDWARE_TAB.getId())
                    .icon(() -> new ItemStack(ModItems.SILICON_WAFER.get()))
                    .displayItems((params, output) -> {
                        for (DeferredItem<? extends Item> item : ModItems.MATERIALS_TAB_ITEMS) {
                            output.accept(item.get());
                        }
                    })
                    .build());

    private ModCreativeTabs() {
    }

    public static void register(IEventBus modEventBus) {
        CREATIVE_TABS.register(modEventBus);
    }
}
