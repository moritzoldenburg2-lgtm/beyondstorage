package de.mts.beyondstorage.neoforge.registry;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.recipe.WaferPressingRecipe;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers custom {@link RecipeSerializer} entries for Beyond Storage.
 */
public final class ModRecipeSerializers {
    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, BeyondStorageMod.MOD_ID);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<WaferPressingRecipe>> WAFER_PRESSING =
            RECIPE_SERIALIZERS.register("wafer_pressing",
                    () -> new RecipeSerializer<>(WaferPressingRecipe.MAP_CODEC, WaferPressingRecipe.STREAM_CODEC));

    private ModRecipeSerializers() {
    }

    public static void register(IEventBus modEventBus) {
        RECIPE_SERIALIZERS.register(modEventBus);
    }
}
