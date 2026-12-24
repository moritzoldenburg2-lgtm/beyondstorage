package de.mts.beyondstorage.neoforge.recipe;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeInput;
import net.neoforged.neoforge.fluids.FluidStack;

/**
 * Input container for {@link WaferPressingRecipe} matching.
 *
 * <p>Slot mapping: {@code 0} = catalyst mask (not consumed), {@code 1} = primary input,
 * {@code 2} = optional secondary input.
 */
public record WaferPressingInput(
        ItemStack maskStack,
        ItemStack primaryInput,
        ItemStack secondaryInput,
        FluidStack fluidInput
) implements RecipeInput {
    public WaferPressingInput {
        maskStack = (maskStack == null) ? ItemStack.EMPTY : maskStack;
        primaryInput = (primaryInput == null) ? ItemStack.EMPTY : primaryInput;
        secondaryInput = (secondaryInput == null) ? ItemStack.EMPTY : secondaryInput;
        fluidInput = (fluidInput == null) ? FluidStack.EMPTY : fluidInput;
    }

    @Override
    public ItemStack getItem(int index) {
        return switch (index) {
            case 0 -> this.maskStack;
            case 1 -> this.primaryInput;
            case 2 -> this.secondaryInput;
            default -> throw new IndexOutOfBoundsException("Invalid wafer_pressing input slot: " + index);
        };
    }

    @Override
    public int size() {
        return 3;
    }
}
