package de.mts.beyondstorage.neoforge.registry;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.menu.AccessPointMenu;
import de.mts.beyondstorage.neoforge.menu.CondensateExtractorMenu;
import de.mts.beyondstorage.neoforge.menu.MachineGateMenu;
import de.mts.beyondstorage.neoforge.menu.ServerRackMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Menu type registrations for Beyond Storage containers.
 */
public final class ModMenus {
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, BeyondStorageMod.MOD_ID);

    public static final DeferredHolder<MenuType<?>, MenuType<ServerRackMenu>> SERVER_RACK =
            MENUS.register("server_rack", () -> IMenuTypeExtension.create(ServerRackMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<MachineGateMenu>> MACHINE_GATE =
            MENUS.register("machine_gate", () -> IMenuTypeExtension.create(MachineGateMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<CondensateExtractorMenu>> CONDENSATE_EXTRACTOR =
            MENUS.register("condensate_extractor", () -> IMenuTypeExtension.create(CondensateExtractorMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<AccessPointMenu>> ACCESS_POINT =
            MENUS.register("access_point", () -> IMenuTypeExtension.create(AccessPointMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<de.mts.beyondstorage.neoforge.menu.TerminalMenu>> TERMINAL =
            MENUS.register("terminal", () -> IMenuTypeExtension.create(de.mts.beyondstorage.neoforge.menu.TerminalMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<de.mts.beyondstorage.neoforge.menu.WaferPressMenu>> WAFER_PRESS =
            MENUS.register("wafer_press", () -> IMenuTypeExtension.create(de.mts.beyondstorage.neoforge.menu.WaferPressMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<de.mts.beyondstorage.neoforge.menu.ServerBenchMenu>> SERVER_BENCH =
            MENUS.register("server_bench", () -> IMenuTypeExtension.create(de.mts.beyondstorage.neoforge.menu.ServerBenchMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<de.mts.beyondstorage.neoforge.menu.ResearchBayMenu>> RESEARCH_BAY =
            MENUS.register("research_bay", () -> IMenuTypeExtension.create(de.mts.beyondstorage.neoforge.menu.ResearchBayMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<de.mts.beyondstorage.neoforge.menu.RouterConfigMenu>> ROUTER_CONFIG =
            MENUS.register("router_config", () -> IMenuTypeExtension.create(de.mts.beyondstorage.neoforge.menu.RouterConfigMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<de.mts.beyondstorage.neoforge.menu.TopLoaderGridMenu>> TOPLOADER_GRID =
            MENUS.register("toploader_grid", () -> IMenuTypeExtension.create(de.mts.beyondstorage.neoforge.menu.TopLoaderGridMenu::new));

    public static final DeferredHolder<MenuType<?>, MenuType<de.mts.beyondstorage.neoforge.menu.CreativeBenchmarkMenu>> CREATIVE_BENCHMARK =
            MENUS.register("creative_benchmark", () -> IMenuTypeExtension.create(de.mts.beyondstorage.neoforge.menu.CreativeBenchmarkMenu::new));

    private ModMenus() {
    }

    public static void register(IEventBus modEventBus) {
        MENUS.register(modEventBus);
    }
}
