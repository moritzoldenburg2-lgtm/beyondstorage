package de.mts.beyondstorage.neoforge.registry;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.recipe.WaferPressingRecipe;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers custom {@link RecipeType}s and their {@link RecipeBookCategory} entries.
 */
public final class ModRecipeTypes {
    public static final DeferredRegister<RecipeType<?>> RECIPE_TYPES =
            DeferredRegister.create(Registries.RECIPE_TYPE, BeyondStorageMod.MOD_ID);
    public static final DeferredRegister<RecipeBookCategory> RECIPE_BOOK_CATEGORIES =
            DeferredRegister.create(Registries.RECIPE_BOOK_CATEGORY, BeyondStorageMod.MOD_ID);

    public static final DeferredHolder<RecipeType<?>, RecipeType<WaferPressingRecipe>> WAFER_PRESSING =
            RECIPE_TYPES.register("wafer_pressing",
                    () -> RecipeType.simple(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "wafer_pressing")));

    public static final DeferredHolder<RecipeBookCategory, RecipeBookCategory> WAFER_PRESSING_CATEGORY =
            RECIPE_BOOK_CATEGORIES.register("wafer_pressing", RecipeBookCategory::new);

    private ModRecipeTypes() {
    }

    public static void register(IEventBus modEventBus) {
        RECIPE_TYPES.register(modEventBus);
        RECIPE_BOOK_CATEGORIES.register(modEventBus);
    }
}
