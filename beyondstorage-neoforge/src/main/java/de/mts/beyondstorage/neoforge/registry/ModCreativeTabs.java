package de.mts.beyondstorage.neoforge.registry;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.catalog.CreativeTabCatalog;
import de.mts.beyondstorage.neoforge.catalog.CreativeTabId;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

/**
 * Registers the six Creative Tabs for Beyond Storage using {@link CreativeTabCatalog} as the single
 * source of truth covering 100% of registered items (legacy + expanded catalog SKUs).
 */
public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, BeyondStorageMod.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> INFRASTRUCTURE_TAB =
            registerTab(CreativeTabId.INFRASTRUCTURE, () -> new ItemStack(ModItems.SERVER_RACK.get()), null);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> CPUS_TAB =
            registerTab(CreativeTabId.CPUS, () -> new ItemStack(ModItems.CPU_EXON_PLAT_8592.get()), INFRASTRUCTURE_TAB);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAINBOARDS_TAB =
            registerTab(CreativeTabId.MAINBOARDS, () -> new ItemStack(ModItems.BOARD_M5_HYPER.get()), CPUS_TAB);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MEMORY_STORAGE_TAB =
            registerTab(CreativeTabId.MEMORY_STORAGE, () -> new ItemStack(ModItems.NVME_ITEM_T3.get()), MAINBOARDS_TAB);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> PCIE_EXPANSION_TAB =
            registerTab(CreativeTabId.PCIE_EXPANSION, () -> new ItemStack(ModItems.GPU_VIDIA_H100.get()), MEMORY_STORAGE_TAB);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> NETWORKING_TAB =
            registerTab(CreativeTabId.NETWORKING, () -> new ItemStack(ModItems.CABLE_TRAY.get()), PCIE_EXPANSION_TAB);

    private ModCreativeTabs() {
    }

    private static DeferredHolder<CreativeModeTab, CreativeModeTab> registerTab(
            CreativeTabId tabId,
            Supplier<ItemStack> icon,
            DeferredHolder<CreativeModeTab, CreativeModeTab> anchorTab
    ) {
        return CREATIVE_TABS.register(tabId.id(), () -> {
            CreativeModeTab.Builder builder = CreativeModeTab.builder()
                    .title(Component.translatable(tabId.translationKey()))
                    .icon(icon)
                    .displayItems((params, output) -> {
                        for (String itemId : CreativeTabCatalog.itemsForTab(tabId)) {
                            DeferredItem<? extends Item> item = ModItems.findRegisteredItem(itemId);
                            if (item != null) {
                                output.accept(item.get());
                            }
                        }
                    });
            if (anchorTab != null) {
                builder.withTabsBefore(anchorTab.getId());
            }
            return builder.build();
        });
    }

    public static void register(IEventBus modEventBus) {
        CREATIVE_TABS.register(modEventBus);
    }
}
