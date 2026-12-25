package de.mts.beyondstorage.neoforge.runtime;

import de.mts.beyondstorage.core.resource.ResourceKind;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * Pure recipe catalog for the 3 {@code condensate_extractor} process fluids.
 * Each recipe outputs exactly {@link #UNIT_OUTPUT_MB} ({@code 1,000 mB}) per atomic unit.
 */
public final class ExtractorRecipeCatalog {
    public static final long UNIT_OUTPUT_MB = 1_000L;

    public static final Identifier LIQUID_MONOSILICON = Identifier.fromNamespaceAndPath("beyondstorage", "liquid_monosilicon");
    public static final Identifier DOPED_PHOTONIC_FLUID = Identifier.fromNamespaceAndPath("beyondstorage", "doped_photonic_fluid");
    public static final Identifier DIELECTRIC_COOLANT = Identifier.fromNamespaceAndPath("beyondstorage", "dielectric_coolant");

    public static final Identifier WATER = Identifier.withDefaultNamespace("water");
    public static final Identifier QUARTZ = Identifier.withDefaultNamespace("quartz");
    public static final Identifier AMETHYST_SHARD = Identifier.withDefaultNamespace("amethyst_shard");
    public static final Identifier REDSTONE = Identifier.withDefaultNamespace("redstone");
    public static final Identifier LAPIS_LAZULI = Identifier.withDefaultNamespace("lapis_lazuli");
    public static final Identifier GOLD_NUGGET = Identifier.withDefaultNamespace("gold_nugget");

    public record InputIngredient(byte resourceKind, Identifier id, long amountPerUnit) {
    }

    public record ExtractorRecipe(
            byte index,
            Identifier outputFluidId,
            String shortLabel,
            int feMultiplier,
            List<InputIngredient> inputs
    ) {
        public int computeFePerTick(int coreBaseFePerTick) {
            long total = (long) Math.max(0, coreBaseFePerTick) * (long) this.feMultiplier;
            return (total > Integer.MAX_VALUE) ? Integer.MAX_VALUE : (int) total;
        }
    }

    public static final ExtractorRecipe MONOSILICON_RECIPE = new ExtractorRecipe(
            (byte) 0,
            LIQUID_MONOSILICON,
            "MONOSILICON",
            1,
            List.of(
                    new InputIngredient(ResourceKind.ITEM, QUARTZ, 2L),
                    new InputIngredient(ResourceKind.FLUID, WATER, 1_000L)
            )
    );

    public static final ExtractorRecipe PHOTONIC_RECIPE = new ExtractorRecipe(
            (byte) 1,
            DOPED_PHOTONIC_FLUID,
            "PHOTONIC",
            3,
            List.of(
                    new InputIngredient(ResourceKind.ITEM, AMETHYST_SHARD, 1L),
                    new InputIngredient(ResourceKind.ITEM, REDSTONE, 2L),
                    new InputIngredient(ResourceKind.FLUID, LIQUID_MONOSILICON, 500L)
            )
    );

    public static final ExtractorRecipe COOLANT_RECIPE = new ExtractorRecipe(
            (byte) 2,
            DIELECTRIC_COOLANT,
            "COOLANT",
            6,
            List.of(
                    new InputIngredient(ResourceKind.ITEM, LAPIS_LAZULI, 2L),
                    new InputIngredient(ResourceKind.ITEM, GOLD_NUGGET, 2L),
                    new InputIngredient(ResourceKind.FLUID, WATER, 1_000L)
            )
    );

    public static final List<ExtractorRecipe> ALL = List.of(
            MONOSILICON_RECIPE,
            PHOTONIC_RECIPE,
            COOLANT_RECIPE
    );

    private ExtractorRecipeCatalog() {
    }

    public static ExtractorRecipe byIndex(int index) {
        return switch (Math.floorMod(index, ALL.size())) {
            case 1 -> PHOTONIC_RECIPE;
            case 2 -> COOLANT_RECIPE;
            default -> MONOSILICON_RECIPE;
        };
    }

    public static ExtractorRecipe byFluidId(Identifier fluidId) {
        for (ExtractorRecipe recipe : ALL) {
            if (recipe.outputFluidId().equals(fluidId)) {
                return recipe;
            }
        }
        return MONOSILICON_RECIPE;
    }

    public static Identifier cycleNext(Identifier current) {
        ExtractorRecipe r = byFluidId(current);
        return byIndex(r.index() + 1).outputFluidId();
    }
}
