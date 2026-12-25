package de.mts.beyondstorage.neoforge.client;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.component.BladeHardwareComponent;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.hardware.HardwareTooltipFormatter;
import de.mts.beyondstorage.neoforge.hardware.HardwareTooltipFormatter.SocketBoardIndex;
import de.mts.beyondstorage.neoforge.hardware.HardwareTooltipFormatter.StackTooltipData;
import de.mts.beyondstorage.neoforge.hardware.HardwareTooltipFormatter.StyledSpan;
import de.mts.beyondstorage.neoforge.hardware.HardwareTooltipFormatter.TooltipLine;
import de.mts.beyondstorage.neoforge.hardware.ScalingSnapshot;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.registry.ModDatapackRegistries;
import de.mts.beyondstorage.neoforge.registry.ModTags;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Client-side {@link ItemTooltipEvent} handler rendering structured datacenter-style tooltips for
 * every Beyond Storage hardware item directly from the client-synchronized
 * {@code beyondstorage:hardware} datapack registry.
 */
public final class HardwareTooltipHandler {
    private static @Nullable Object cachedRegistryRef;
    private static Map<Identifier, HardwareDefinition> cachedDefs = Map.of();
    private static HardwareLookup cachedLookup = id -> Optional.empty();
    private static SocketBoardIndex cachedSocketIndex = SocketBoardIndex.EMPTY;

    private HardwareTooltipHandler() {
    }

    public static void onItemTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (stack.isEmpty()) {
            return;
        }
        Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (itemId == null || !BeyondStorageMod.MOD_ID.equals(itemId.getNamespace())) {
            return;
        }

        HolderLookup.Provider registries = event.getContext().registries();
        if (registries == null) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null) {
                registries = mc.level.registryAccess();
            }
        }
        refreshCacheIfNeeded(registries);

        HardwareDefinition def = cachedDefs.get(itemId);
        ServerHardwareComponent serverHw = stack.get(ModDataComponents.SERVER_HARDWARE.get());
        BladeHardwareComponent bladeHw = stack.get(ModDataComponents.BLADE_HARDWARE.get());
        Long partitionId = stack.get(ModDataComponents.DRIVE_PARTITION.get());
        Long storedFe = stack.get(ModDataComponents.ENERGY_STORED.get());
        boolean isBezel = stack.is(ModTags.Items.SERVER_BEZELS);

        StackTooltipData data = new StackTooltipData(
                serverHw,
                bladeHw,
                (partitionId != null) ? partitionId : 0L,
                (storedFe != null) ? storedFe : -1L,
                isBezel
        );

        ScalingSnapshot scaling = ScalingSnapshot.fromServerConfig();
        List<TooltipLine> lines = HardwareTooltipFormatter.formatTooltip(
                itemId,
                def,
                data,
                cachedSocketIndex,
                cachedLookup,
                scaling,
                I18n::get,
                HardwareTooltipHandler::resolveLocalizedItemName
        );
        if (lines.isEmpty()) {
            return;
        }

        List<Component> tooltip = event.getToolTip();
        for (TooltipLine line : lines) {
            MutableComponent comp = Component.empty();
            for (StyledSpan span : line.spans()) {
                comp.append(Component.literal(span.text()).withColor(span.colorArgb()));
            }
            tooltip.add(comp);
        }
    }

    public static String resolveLocalizedItemName(Identifier itemId) {
        if (itemId == null) {
            return "";
        }
        if (BuiltInRegistries.ITEM.containsKey(itemId)) {
            Item item = BuiltInRegistries.ITEM.getValue(itemId);
            return I18n.get(item.getDescriptionId());
        }
        return itemId.getPath();
    }

    private static synchronized void refreshCacheIfNeeded(HolderLookup.@Nullable Provider registries) {
        if (registries == null) {
            return;
        }
        Optional<? extends HolderLookup.RegistryLookup<HardwareDefinition>> lookupOpt =
                registries.lookup(ModDatapackRegistries.HARDWARE_REGISTRY_KEY);
        if (lookupOpt.isEmpty()) {
            return;
        }
        HolderLookup.RegistryLookup<HardwareDefinition> regLookup = lookupOpt.get();
        if (cachedRegistryRef == regLookup) {
            return;
        }
        List<HardwareDefinition> defs = new ArrayList<>();
        Map<Identifier, HardwareDefinition> byItem = new HashMap<>();
        regLookup.listElements().map(Holder.Reference::value).forEach(def -> {
            defs.add(def);
            byItem.put(def.item(), def);
        });
        cachedRegistryRef = regLookup;
        cachedDefs = Map.copyOf(byItem);
        cachedLookup = HardwareLookup.ofMap(cachedDefs);
        cachedSocketIndex = SocketBoardIndex.build(defs);
    }
}
