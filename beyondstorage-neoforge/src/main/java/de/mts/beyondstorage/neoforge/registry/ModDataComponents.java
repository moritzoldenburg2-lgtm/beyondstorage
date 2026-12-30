package de.mts.beyondstorage.neoforge.registry;

import com.mojang.serialization.Codec;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.component.ApTransceiverComponent;
import de.mts.beyondstorage.neoforge.component.BladeHardwareComponent;
import de.mts.beyondstorage.neoforge.component.ExtractorCoresComponent;
import de.mts.beyondstorage.neoforge.component.FluidTankComponent;
import de.mts.beyondstorage.neoforge.component.GateConfigComponent;
import de.mts.beyondstorage.neoforge.component.PressMaskComponent;
import de.mts.beyondstorage.neoforge.component.RackContentsComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.component.TabletBindingComponent;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Typed immutable Data Components for Beyond Storage (10 entries).
 */
public final class ModDataComponents {
    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, BeyondStorageMod.MOD_ID);

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ServerHardwareComponent>> SERVER_HARDWARE =
            DATA_COMPONENTS.registerComponentType("server_hardware", builder -> builder
                    .persistent(ServerHardwareComponent.CODEC)
                    .networkSynchronized(ServerHardwareComponent.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BladeHardwareComponent>> BLADE_HARDWARE =
            DATA_COMPONENTS.registerComponentType("blade_hardware", builder -> builder
                    .persistent(BladeHardwareComponent.CODEC)
                    .networkSynchronized(BladeHardwareComponent.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<RackContentsComponent>> RACK_CONTENTS =
            DATA_COMPONENTS.registerComponentType("rack_contents", builder -> builder
                    .persistent(RackContentsComponent.CODEC)
                    .networkSynchronized(RackContentsComponent.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<GateConfigComponent>> GATE_CONFIG =
            DATA_COMPONENTS.registerComponentType("gate_config", builder -> builder
                    .persistent(GateConfigComponent.CODEC)
                    .networkSynchronized(GateConfigComponent.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ApTransceiverComponent>> AP_TRANSCEIVER =
            DATA_COMPONENTS.registerComponentType("ap_transceiver", builder -> builder
                    .persistent(ApTransceiverComponent.CODEC)
                    .networkSynchronized(ApTransceiverComponent.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<PressMaskComponent>> PRESS_MASK =
            DATA_COMPONENTS.registerComponentType("press_mask", builder -> builder
                    .persistent(PressMaskComponent.CODEC)
                    .networkSynchronized(PressMaskComponent.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<FluidTankComponent>> FLUID_TANK =
            DATA_COMPONENTS.registerComponentType("fluid_tank", builder -> builder
                    .persistent(FluidTankComponent.CODEC)
                    .networkSynchronized(FluidTankComponent.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<ExtractorCoresComponent>> EXTRACTOR_CORES =
            DATA_COMPONENTS.registerComponentType("extractor_cores", builder -> builder
                    .persistent(ExtractorCoresComponent.CODEC)
                    .networkSynchronized(ExtractorCoresComponent.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Long>> ENERGY_STORED =
            DATA_COMPONENTS.registerComponentType("energy_stored", builder -> builder
                    .persistent(Codec.LONG)
                    .networkSynchronized(ByteBufCodecs.VAR_LONG));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<TabletBindingComponent>> TABLET_BINDING =
            DATA_COMPONENTS.registerComponentType("tablet_binding", builder -> builder
                    .persistent(TabletBindingComponent.CODEC)
                    .networkSynchronized(TabletBindingComponent.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Long>> DRIVE_PARTITION =
            DATA_COMPONENTS.registerComponentType("drive_partition", builder -> builder
                    .persistent(Codec.LONG)
                    .networkSynchronized(ByteBufCodecs.VAR_LONG));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<de.mts.beyondstorage.neoforge.component.CreativeBenchmarkComponent>> CREATIVE_BENCHMARK_CONFIG =
            DATA_COMPONENTS.registerComponentType("creative_benchmark_config", builder -> builder
                    .persistent(de.mts.beyondstorage.neoforge.component.CreativeBenchmarkComponent.CODEC)
                    .networkSynchronized(de.mts.beyondstorage.neoforge.component.CreativeBenchmarkComponent.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<de.mts.beyondstorage.neoforge.routing.RouterSlotConfig>> ROUTER_SLOT_CONFIG =
            DATA_COMPONENTS.registerComponentType("router_slot_config", builder -> builder
                    .persistent(de.mts.beyondstorage.neoforge.routing.RouterSlotConfig.CODEC)
                    .networkSynchronized(de.mts.beyondstorage.neoforge.routing.RouterSlotConfig.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<de.mts.beyondstorage.neoforge.component.PatchToolSelectionComponent>> PATCH_TOOL_SELECTION =
            DATA_COMPONENTS.registerComponentType("patch_tool_selection", builder -> builder
                    .persistent(de.mts.beyondstorage.neoforge.component.PatchToolSelectionComponent.CODEC)
                    .networkSynchronized(de.mts.beyondstorage.neoforge.component.PatchToolSelectionComponent.STREAM_CODEC));

    public static final DeferredHolder<DataComponentType<?>, DataComponentType<de.mts.beyondstorage.neoforge.component.WirelessTerminalSessionComponent>> WIRELESS_TERMINAL_SESSION =
            DATA_COMPONENTS.registerComponentType("wireless_terminal_session", builder -> builder
                    .persistent(de.mts.beyondstorage.neoforge.component.WirelessTerminalSessionComponent.CODEC)
                    .networkSynchronized(de.mts.beyondstorage.neoforge.component.WirelessTerminalSessionComponent.STREAM_CODEC));

    private ModDataComponents() {
    }

    public static void register(IEventBus modEventBus) {
        DATA_COMPONENTS.register(modEventBus);
    }
}
