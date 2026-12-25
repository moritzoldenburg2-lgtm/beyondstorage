package de.mts.beyondstorage.neoforge.client.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.component.ServerHardwareComponent;
import de.mts.beyondstorage.neoforge.hardware.BezelCatalog;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.properties.select.SelectItemModelProperty;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Client item model {@code select} property resolving the cosmetic bezel path installed on an
 * assembled server ({@code server_1u..4u}) from {@link ModDataComponents#SERVER_HARDWARE}.
 */
public record ServerBezelSelectProperty() implements SelectItemModelProperty<String> {
    public static final Identifier ID = Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "server_bezel");
    public static final MapCodec<ServerBezelSelectProperty> MAP_CODEC = MapCodec.unit(new ServerBezelSelectProperty());
    public static final SelectItemModelProperty.Type<ServerBezelSelectProperty, String> TYPE =
            SelectItemModelProperty.Type.create(MAP_CODEC, Codec.STRING);

    @Override
    public String get(
            ItemStack stack,
            @Nullable ClientLevel level,
            @Nullable LivingEntity entity,
            int seed,
            ItemDisplayContext context
    ) {
        ServerHardwareComponent hw = stack.get(ModDataComponents.SERVER_HARDWARE.get());
        if (hw != null && hw.bezelId().isPresent()) {
            Identifier bezelId = hw.bezelId().get();
            if (BezelCatalog.isBezelItemId(bezelId)) {
                return bezelId.getPath();
            }
        }
        return "none";
    }

    @Override
    public Codec<String> valueCodec() {
        return Codec.STRING;
    }

    @Override
    public SelectItemModelProperty.Type<ServerBezelSelectProperty, String> type() {
        return TYPE;
    }
}
