package de.mts.beyondstorage.neoforge.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.mts.beyondstorage.neoforge.registry.ModRecipeSerializers;
import de.mts.beyondstorage.neoforge.registry.ModRecipeTypes;
import net.minecraft.core.Holder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.fluids.FluidInstance;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidStackTemplate;

import java.util.Objects;
import java.util.Optional;

/**
 * Custom {@code beyondstorage:wafer_pressing} recipe for Minecraft {@code 26.1.2}.
 *
 * <p>The {@code mask} ingredient acts as a reusable catalyst and is never consumed during pressing.
 * JSON codecs accept both NeoForge's standard {@link SizedIngredient#NESTED_CODEC} /
 * {@link ItemStackTemplate#CODEC} forms and the concise Design-Freeze {@code { "item": "...", "count": N }}
 * form.
 */
public record WaferPressingRecipe(
        Ingredient mask,
        SizedIngredient input,
        Optional<SizedIngredient> secondary,
        Optional<FluidStackTemplate> fluid,
        ItemStackTemplate result,
        int fe,
        int ticks
) implements Recipe<WaferPressingInput> {

    private static final Codec<Ingredient> MASK_ITEM_OBJ_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Item.CODEC.fieldOf("item").forGetter(ing -> {
                throw new UnsupportedOperationException("Encoding uses Ingredient.CODEC");
            })
    ).apply(instance, holder -> Ingredient.of(holder.value())));

    private static final Codec<Ingredient> MASK_CODEC = Codec.withAlternative(Ingredient.CODEC, MASK_ITEM_OBJ_CODEC);

    private static final Codec<SizedIngredient> SIZED_ITEM_OBJ_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Item.CODEC.fieldOf("item").forGetter(si -> {
                throw new UnsupportedOperationException("Encoding uses SizedIngredient.NESTED_CODEC");
            }),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(SizedIngredient::count)
    ).apply(instance, (holder, count) -> new SizedIngredient(Ingredient.of(holder.value()), count)));

    private static final Codec<SizedIngredient> SIZED_INGREDIENT_CODEC =
            Codec.withAlternative(SizedIngredient.NESTED_CODEC, SIZED_ITEM_OBJ_CODEC);

    private static final Codec<FluidStackTemplate> FLUID_ALT_OBJ_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            FluidInstance.FLUID_HOLDER_CODEC.fieldOf("fluid").forGetter(FluidStackTemplate::fluid),
            ExtraCodecs.POSITIVE_INT.fieldOf("amount").forGetter(FluidStackTemplate::amount)
    ).apply(instance, FluidStackTemplate::new));

    private static final Codec<FluidStackTemplate> FLUID_CODEC =
            Codec.withAlternative(FluidStackTemplate.CODEC, FLUID_ALT_OBJ_CODEC);

    private static final Codec<ItemStackTemplate> RESULT_ITEM_OBJ_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Item.CODEC.fieldOf("item").forGetter(ItemStackTemplate::item),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(ItemStackTemplate::count)
    ).apply(instance, (Holder<Item> holder, Integer count) -> new ItemStackTemplate(holder, count)));

    private static final Codec<ItemStackTemplate> RESULT_CODEC =
            Codec.withAlternative(ItemStackTemplate.CODEC, RESULT_ITEM_OBJ_CODEC);

    public static final MapCodec<WaferPressingRecipe> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            MASK_CODEC.fieldOf("mask").forGetter(WaferPressingRecipe::mask),
            SIZED_INGREDIENT_CODEC.fieldOf("input").forGetter(WaferPressingRecipe::input),
            SIZED_INGREDIENT_CODEC.optionalFieldOf("secondary").forGetter(WaferPressingRecipe::secondary),
            FLUID_CODEC.optionalFieldOf("fluid").forGetter(WaferPressingRecipe::fluid),
            RESULT_CODEC.fieldOf("result").forGetter(WaferPressingRecipe::result),
            Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("fe", 0).forGetter(WaferPressingRecipe::fe),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("ticks", 20).forGetter(WaferPressingRecipe::ticks)
    ).apply(instance, WaferPressingRecipe::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, WaferPressingRecipe> STREAM_CODEC = StreamCodec.composite(
            Ingredient.CONTENTS_STREAM_CODEC, WaferPressingRecipe::mask,
            SizedIngredient.STREAM_CODEC, WaferPressingRecipe::input,
            ByteBufCodecs.optional(SizedIngredient.STREAM_CODEC), WaferPressingRecipe::secondary,
            ByteBufCodecs.optional(FluidStackTemplate.STREAM_CODEC), WaferPressingRecipe::fluid,
            ItemStackTemplate.STREAM_CODEC, WaferPressingRecipe::result,
            ByteBufCodecs.VAR_INT, WaferPressingRecipe::fe,
            ByteBufCodecs.VAR_INT, WaferPressingRecipe::ticks,
            WaferPressingRecipe::new
    );

    public WaferPressingRecipe {
        Objects.requireNonNull(mask, "mask");
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(secondary, "secondary");
        Objects.requireNonNull(fluid, "fluid");
        Objects.requireNonNull(result, "result");
        if (fe < 0) {
            throw new IllegalArgumentException("fe must be >= 0: " + fe);
        }
        if (ticks < 1) {
            throw new IllegalArgumentException("ticks must be >= 1: " + ticks);
        }
    }

    @Override
    public boolean matches(WaferPressingInput recipeInput, Level level) {
        if (!this.mask.test(recipeInput.maskStack())) {
            return false;
        }
        if (!this.input.test(recipeInput.primaryInput())) {
            return false;
        }
        if (this.secondary.isPresent()) {
            if (!this.secondary.get().test(recipeInput.secondaryInput())) {
                return false;
            }
        } else if (!recipeInput.secondaryInput().isEmpty()) {
            return false;
        }
        if (this.fluid.isPresent()) {
            FluidStack required = this.fluid.get().create();
            FluidStack supplied = recipeInput.fluidInput();
            if (supplied.isEmpty()
                    || !FluidStack.isSameFluidSameComponents(required, supplied)
                    || supplied.getAmount() < required.getAmount()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public ItemStack assemble(WaferPressingInput recipeInput) {
        return this.result.create();
    }

    @Override
    public boolean showNotification() {
        return false;
    }

    @Override
    public String group() {
        return "";
    }

    @Override
    public RecipeSerializer<? extends Recipe<WaferPressingInput>> getSerializer() {
        return ModRecipeSerializers.WAFER_PRESSING.get();
    }

    @Override
    public RecipeType<? extends Recipe<WaferPressingInput>> getType() {
        return ModRecipeTypes.WAFER_PRESSING.get();
    }

    @Override
    public PlacementInfo placementInfo() {
        return PlacementInfo.NOT_PLACEABLE;
    }

    @Override
    public RecipeBookCategory recipeBookCategory() {
        return ModRecipeTypes.WAFER_PRESSING_CATEGORY.get();
    }
}
