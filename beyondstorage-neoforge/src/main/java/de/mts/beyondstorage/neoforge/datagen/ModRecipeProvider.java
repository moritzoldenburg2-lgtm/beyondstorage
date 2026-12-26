package de.mts.beyondstorage.neoforge.datagen;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.recipe.WaferPressingRecipe;
import de.mts.beyondstorage.neoforge.registry.ModFluids;
import de.mts.beyondstorage.neoforge.registry.ModItems;
import de.mts.beyondstorage.neoforge.registry.ModTags;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.RecipeProvider;
import net.minecraft.data.recipes.SimpleCookingRecipeBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CookingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.fluids.FluidStackTemplate;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * Generates all smelting, blasting, {@code wafer_pressing}, shaped, and shapeless recipes for
 * Beyond Storage. Every crafting recipe uses a strictly unique ingredient multiset (verified by
 * {@code DataGenAuditTest}).
 */
public final class ModRecipeProvider extends RecipeProvider {
    private static final String M_WAFER = "has_silicon_wafer";
    private static final String M_PROC2 = "has_processor_t2";
    private static final String M_COMPUTE = "has_compute_die";
    private static final String M_OPTIC = "has_optic_die";
    private static final String M_INTERPOSER = "has_interposer_3d";

    public ModRecipeProvider(HolderLookup.Provider registries, RecipeOutput output) {
        super(registries, output);
    }

    public static final class Runner extends RecipeProvider.Runner {
        public Runner(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
            super(output, registries);
        }

        @Override
        protected RecipeProvider createRecipeProvider(HolderLookup.Provider registries, RecipeOutput output) {
            return new ModRecipeProvider(registries, output);
        }

        @Override
        public String getName() {
            return "Beyond Storage Recipes";
        }
    }

    private static ResourceKey<Recipe<?>> key(String path) {
        return ResourceKey.create(Registries.RECIPE, Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, path));
    }

    private void smeltAndBlast(String name, Ingredient input, ItemLike result, int count, float xp, String unlockKey, ItemLike unlockItem) {
        ItemStackTemplate stack = new ItemStackTemplate(result.asItem(), count);
        SimpleCookingRecipeBuilder.smelting(input, RecipeCategory.MISC, CookingBookCategory.MISC, stack, xp, 200)
                .unlockedBy(unlockKey, has(unlockItem))
                .save(this.output, key("smelting/" + name));
        SimpleCookingRecipeBuilder.blasting(input, RecipeCategory.MISC, CookingBookCategory.MISC, stack, xp, 100)
                .unlockedBy(unlockKey, has(unlockItem))
                .save(this.output, key("blasting/" + name));
    }

    private void waferPress(
            String name,
            ItemLike mask,
            ItemLike primary, int primaryCount,
            ItemLike secondary, int secondaryCount,
            Fluid fluid, int fluidMb,
            ItemLike result, int resultCount,
            int fe, int ticks
    ) {
        Optional<SizedIngredient> secOpt = (secondary == null)
                ? Optional.empty()
                : Optional.of(SizedIngredient.of(secondary, secondaryCount));
        Optional<FluidStackTemplate> fluidOpt = (fluid == null)
                ? Optional.empty()
                : Optional.of(new FluidStackTemplate(fluid, fluidMb));
        WaferPressingRecipe recipe = new WaferPressingRecipe(
                Ingredient.of(mask),
                SizedIngredient.of(primary, primaryCount),
                secOpt,
                fluidOpt,
                new ItemStackTemplate(result.asItem(), resultCount),
                fe,
                ticks
        );
        this.output.accept(key("wafer_pressing/" + name), recipe, null);
    }

    @Override
    protected void buildRecipes() {
        // ---------------------------------------------------------------------
        // 1. Smelting & Blasting (4 pairs = 8 recipes)
        // ---------------------------------------------------------------------
        smeltAndBlast("silicon_wafer_from_raw", Ingredient.of(ModItems.RAW_SILICATE.get()),
                ModItems.SILICON_WAFER.get(), 2, 0.5f, "has_raw_silicate", ModItems.RAW_SILICATE.get());
        smeltAndBlast("silicon_wafer_from_ore", tag(ModTags.Items.SILICATE_ORES),
                ModItems.SILICON_WAFER.get(), 2, 0.7f, "has_silicate_ore", ModItems.SILICATE_ORE.get());
        smeltAndBlast("silicon_wafer_from_quartz", tag(ModTags.Items.COMMON_QUARTZ_GEMS),
                ModItems.SILICON_WAFER.get(), 1, 0.3f, "has_quartz", Items.QUARTZ);
        smeltAndBlast("ceramic_substrate_from_terracotta", tag(ItemTags.TERRACOTTA),
                ModItems.CERAMIC_SUBSTRATE.get(), 2, 0.3f, "has_terracotta", Items.TERRACOTTA);

        // ---------------------------------------------------------------------
        // 2. Wafer Pressing (6 recipes)
        // ---------------------------------------------------------------------
        waferPress("logic_die", ModItems.DIE_MASK_LOGIC.get(),
                ModItems.SILICON_WAFER.get(), 1, ModItems.COPPER_TRACE.get(), 1,
                ModFluids.LIQUID_MONOSILICON_SOURCE.get(), 250,
                ModItems.LOGIC_DIE.get(), 2, 800, 100);
        waferPress("memory_die", ModItems.DIE_MASK_MEMORY.get(),
                ModItems.SILICON_WAFER.get(), 1, ModItems.GOLD_TRACE.get(), 1,
                ModFluids.LIQUID_MONOSILICON_SOURCE.get(), 250,
                ModItems.MEMORY_DIE.get(), 2, 800, 100);
        waferPress("compute_die", ModItems.DIE_MASK_COMPUTE.get(),
                ModItems.SILICON_WAFER.get(), 1, Items.AMETHYST_SHARD, 1,
                ModFluids.DOPED_PHOTONIC_FLUID_SOURCE.get(), 250,
                ModItems.COMPUTE_DIE.get(), 2, 1_600, 140);
        waferPress("optic_die", ModItems.DIE_MASK_OPTIC.get(),
                ModItems.SILICON_WAFER.get(), 1, Items.GLOWSTONE_DUST, 2,
                ModFluids.DOPED_PHOTONIC_FLUID_SOURCE.get(), 500,
                ModItems.OPTIC_DIE.get(), 2, 2_400, 160);
        waferPress("optic_bus", ModItems.DIE_MASK_OPTIC.get(),
                ModItems.OPTIC_DIE.get(), 1, ModItems.GOLD_TRACE.get(), 2,
                ModFluids.DIELECTRIC_COOLANT_SOURCE.get(), 250,
                ModItems.OPTIC_BUS.get(), 2, 2_000, 120);
        waferPress("interposer_3d", ModItems.DIE_MASK_COMPUTE.get(),
                ModItems.LOGIC_DIE.get(), 1, ModItems.CERAMIC_SUBSTRATE.get(), 2,
                ModFluids.LIQUID_MONOSILICON_SOURCE.get(), 500,
                ModItems.INTERPOSER_3D.get(), 1, 3_200, 180);

        // ---------------------------------------------------------------------
        // 3. Base Intermediates & Die Masks (11 recipes)
        // ---------------------------------------------------------------------
        shapeless(RecipeCategory.MISC, ModItems.SILICON_WAFER.get(), 4)
                .requires(ModItems.MONOSILICON_BOULE.get())
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("silicon_wafer_from_boule"));

        shaped(RecipeCategory.MISC, ModItems.MONOSILICON_BOULE.get())
                .pattern(" R ")
                .pattern("RBR")
                .pattern(" R ")
                .define('R', ModItems.RAW_SILICATE.get())
                .define('B', ModItems.LIQUID_MONOSILICON_BUCKET.get())
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("monosilicon_boule"));

        shaped(RecipeCategory.MISC, ModItems.COPPER_TRACE.get(), 4)
                .pattern("CCC")
                .pattern(" W ")
                .define('C', Items.COPPER_INGOT)
                .define('W', ModItems.SILICON_WAFER.get())
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("copper_trace"));

        shaped(RecipeCategory.MISC, ModItems.GOLD_TRACE.get(), 4)
                .pattern("GGG")
                .pattern(" W ")
                .define('G', Items.GOLD_INGOT)
                .define('W', ModItems.SILICON_WAFER.get())
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("gold_trace"));

        shaped(RecipeCategory.MISC, ModItems.GRAPHITE_HEATSPREADER.get(), 2)
                .pattern("CCC")
                .pattern("IRI")
                .define('C', Items.COAL)
                .define('I', Items.IRON_INGOT)
                .define('R', ModItems.RAW_SILICATE.get())
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("graphite_heatspreader"));

        shapeless(RecipeCategory.MISC, ModItems.THERMAL_COMPOUND.get(), 2)
                .requires(ModTags.Items.THERMAL_BINDERS)
                .requires(ModItems.RAW_SILICATE.get())
                .requires(Items.QUARTZ)
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("thermal_compound"));

        shaped(RecipeCategory.MISC, ModItems.PIEZO_OSCILLATOR.get(), 2)
                .pattern(" Q ")
                .pattern("CRC")
                .pattern(" G ")
                .define('Q', Items.QUARTZ)
                .define('C', ModItems.COPPER_TRACE.get())
                .define('R', Items.REDSTONE)
                .define('G', ModItems.GOLD_TRACE.get())
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("piezo_oscillator"));

        // 4 Die Masks (distinct centerpieces)
        dieMask("die_mask_logic", Items.REDSTONE);
        dieMask("die_mask_memory", Items.LAPIS_LAZULI);
        dieMask("die_mask_compute", Items.AMETHYST_SHARD);
        dieMask("die_mask_optic", Items.GLOWSTONE_DUST);

        // ---------------------------------------------------------------------
        // 4. Recursive 6-Tier Cores (18 recipes)
        // ---------------------------------------------------------------------
        // Processor T1..T6
        shaped(RecipeCategory.MISC, ModItems.PROCESSOR_T1.get())
                .pattern("CTC")
                .pattern("RWR")
                .pattern("CPC")
                .define('C', ModItems.COPPER_TRACE.get())
                .define('T', ModItems.THERMAL_COMPOUND.get())
                .define('R', Items.REDSTONE)
                .define('W', ModItems.SILICON_WAFER.get())
                .define('P', ModItems.CERAMIC_SUBSTRATE.get())
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("processor_t1"));
        tier4to1("processor_t2", ModItems.PROCESSOR_T1.get(), ModItems.LOGIC_DIE.get(), ModItems.GOLD_TRACE.get(), ModItems.PROCESSOR_T2.get(), M_WAFER, ModItems.SILICON_WAFER.get());
        tier4to1("processor_t3", ModItems.PROCESSOR_T2.get(), ModItems.LOGIC_DIE.get(), ModItems.PIEZO_OSCILLATOR.get(), ModItems.PROCESSOR_T3.get(), M_PROC2, ModItems.PROCESSOR_T2.get());
        tier4to1("processor_t4", ModItems.PROCESSOR_T3.get(), ModItems.COMPUTE_DIE.get(), ModItems.THERMAL_COMPOUND.get(), ModItems.PROCESSOR_T4.get(), M_COMPUTE, ModItems.COMPUTE_DIE.get());
        tier4to1("processor_t5", ModItems.PROCESSOR_T4.get(), ModItems.INTERPOSER_3D.get(), ModItems.OPTIC_BUS.get(), ModItems.PROCESSOR_T5.get(), M_INTERPOSER, ModItems.INTERPOSER_3D.get());
        tier4to1("processor_t6", ModItems.PROCESSOR_T5.get(), ModItems.OPTIC_DIE.get(), ModItems.DIELECTRIC_COOLANT_BUCKET.get(), ModItems.PROCESSOR_T6.get(), M_OPTIC, ModItems.OPTIC_DIE.get());

        // Storage Cell T1..T6
        shaped(RecipeCategory.MISC, ModItems.STORAGE_CELL_T1.get())
                .pattern(" Q ")
                .pattern("CWC")
                .pattern(" S ")
                .define('Q', Items.QUARTZ)
                .define('C', ModItems.COPPER_TRACE.get())
                .define('W', ModItems.SILICON_WAFER.get())
                .define('S', ModItems.CERAMIC_SUBSTRATE.get())
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("storage_cell_t1"));
        tier4to1("storage_cell_t2", ModItems.STORAGE_CELL_T1.get(), ModItems.MEMORY_DIE.get(), ModItems.COPPER_TRACE.get(), ModItems.STORAGE_CELL_T2.get(), M_WAFER, ModItems.SILICON_WAFER.get());
        tier4to1("storage_cell_t3", ModItems.STORAGE_CELL_T2.get(), ModItems.MEMORY_DIE.get(), ModItems.GOLD_TRACE.get(), ModItems.STORAGE_CELL_T3.get(), M_PROC2, ModItems.PROCESSOR_T2.get());
        tier4to1("storage_cell_t4", ModItems.STORAGE_CELL_T3.get(), ModItems.COMPUTE_DIE.get(), ModItems.PIEZO_OSCILLATOR.get(), ModItems.STORAGE_CELL_T4.get(), M_COMPUTE, ModItems.COMPUTE_DIE.get());
        tier4to1("storage_cell_t5", ModItems.STORAGE_CELL_T4.get(), ModItems.INTERPOSER_3D.get(), ModItems.GRAPHITE_HEATSPREADER.get(), ModItems.STORAGE_CELL_T5.get(), M_INTERPOSER, ModItems.INTERPOSER_3D.get());
        tier4to1("storage_cell_t6", ModItems.STORAGE_CELL_T5.get(), ModItems.OPTIC_DIE.get(), ModItems.OPTIC_BUS.get(), ModItems.STORAGE_CELL_T6.get(), M_OPTIC, ModItems.OPTIC_DIE.get());

        // Switch Fabric T1..T6
        shaped(RecipeCategory.MISC, ModItems.SWITCH_FABRIC_T1.get())
                .pattern("CGC")
                .pattern("RWR")
                .pattern("CGC")
                .define('C', ModItems.COPPER_TRACE.get())
                .define('G', Items.GLASS_PANE)
                .define('R', Items.REPEATER)
                .define('W', ModItems.SILICON_WAFER.get())
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("switch_fabric_t1"));
        tier4to1("switch_fabric_t2", ModItems.SWITCH_FABRIC_T1.get(), ModItems.LOGIC_DIE.get(), ModItems.COPPER_TRACE.get(), ModItems.SWITCH_FABRIC_T2.get(), M_WAFER, ModItems.SILICON_WAFER.get());
        tier4to1("switch_fabric_t3", ModItems.SWITCH_FABRIC_T2.get(), ModItems.LOGIC_DIE.get(), ModItems.PIEZO_OSCILLATOR.get(), ModItems.SWITCH_FABRIC_T3.get(), M_PROC2, ModItems.PROCESSOR_T2.get());
        tier4to1("switch_fabric_t4", ModItems.SWITCH_FABRIC_T3.get(), ModItems.OPTIC_DIE.get(), ModItems.GOLD_TRACE.get(), ModItems.SWITCH_FABRIC_T4.get(), M_OPTIC, ModItems.OPTIC_DIE.get());
        tier4to1("switch_fabric_t5", ModItems.SWITCH_FABRIC_T4.get(), ModItems.OPTIC_BUS.get(), ModItems.INTERPOSER_3D.get(), ModItems.SWITCH_FABRIC_T5.get(), M_INTERPOSER, ModItems.INTERPOSER_3D.get());
        tier4to1("switch_fabric_t6", ModItems.SWITCH_FABRIC_T5.get(), ModItems.OPTIC_DIE.get(), ModItems.COMPUTE_DIE.get(), ModItems.SWITCH_FABRIC_T6.get(), M_OPTIC, ModItems.OPTIC_DIE.get());

        // ---------------------------------------------------------------------
        // 5. All 12 Craftable Blocks (NOT silicon_stalactite, silicate_ore, deepslate_silicate_ore)
        // ---------------------------------------------------------------------
        shaped(RecipeCategory.BUILDING_BLOCKS, ModItems.SERVER_RACK.get())
                .pattern("IFI")
                .pattern("I I")
                .pattern("ISI")
                .define('I', Items.IRON_INGOT)
                .define('F', ModItems.SWITCH_FABRIC_T1.get())
                .define('S', ModItems.CERAMIC_SUBSTRATE.get())
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("server_rack"));

        shaped(RecipeCategory.BUILDING_BLOCKS, ModItems.COOLING_TOWER.get())
                .pattern("IGI")
                .pattern("GBG")
                .pattern("ICI")
                .define('I', Items.IRON_INGOT)
                .define('G', Items.IRON_BARS)
                .define('B', ModItems.COOLING_MODULE_2U.get())
                .define('C', ModItems.DIELECTRIC_COOLANT_BUCKET.get())
                .unlockedBy(M_PROC2, has(ModItems.PROCESSOR_T2.get()))
                .save(this.output, key("cooling_tower"));

        shaped(RecipeCategory.REDSTONE, ModItems.NETWORK_CABLE.get(), 8)
                .pattern("CCC")
                .pattern("GRG")
                .pattern("CCC")
                .define('C', ModItems.COPPER_TRACE.get())
                .define('G', Items.GLASS_PANE)
                .define('R', Items.REDSTONE)
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("network_cable"));

        // Structured Cabling: Cable Tray + 9 TIA-598 Strand Items
        shaped(RecipeCategory.BUILDING_BLOCKS, ModItems.CABLE_TRAY.get(), 8)
                .pattern("I I")
                .pattern("III")
                .pattern("B B")
                .define('I', Items.IRON_INGOT)
                .define('B', Items.IRON_BARS)
                .unlockedBy("has_iron", has(Items.IRON_INGOT))
                .save(this.output, key("cable_tray"));

        shaped(RecipeCategory.REDSTONE, ModItems.CAT_6A_10G.get(), 4)
                .pattern(" C ")
                .pattern("RBR")
                .pattern(" C ")
                .define('C', ModItems.COPPER_TRACE.get())
                .define('R', Items.REDSTONE)
                .define('B', Items.BLUE_DYE)
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("cat_6a_10g"));

        shaped(RecipeCategory.REDSTONE, ModItems.CAT_7_25G.get(), 4)
                .pattern(" C ")
                .pattern("ROR")
                .pattern(" C ")
                .define('C', ModItems.COPPER_TRACE.get())
                .define('R', Items.REDSTONE)
                .define('O', Items.ORANGE_DYE)
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("cat_7_25g"));

        shaped(RecipeCategory.REDSTONE, ModItems.DAC_100G.get(), 2)
                .pattern("N N")
                .pattern("CKC")
                .pattern("N N")
                .define('N', Items.IRON_NUGGET)
                .define('C', ModItems.COPPER_TRACE.get())
                .define('K', Items.BLACK_DYE)
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("dac_100g"));

        shaped(RecipeCategory.REDSTONE, ModItems.FIBER_OM4_100G.get(), 4)
                .pattern(" O ")
                .pattern("GPG")
                .pattern(" O ")
                .define('O', ModItems.OPTIC_BUS.get())
                .define('G', Items.GLASS_PANE)
                .define('P', Items.CYAN_DYE)
                .unlockedBy(M_OPTIC, has(ModItems.OPTIC_DIE.get()))
                .save(this.output, key("fiber_om4_100g"));

        shaped(RecipeCategory.REDSTONE, ModItems.FIBER_OS2_100G.get(), 4)
                .pattern(" O ")
                .pattern("GYG")
                .pattern(" O ")
                .define('O', ModItems.OPTIC_BUS.get())
                .define('G', Items.GLASS_PANE)
                .define('Y', Items.YELLOW_DYE)
                .unlockedBy(M_OPTIC, has(ModItems.OPTIC_DIE.get()))
                .save(this.output, key("fiber_os2_100g"));

        shaped(RecipeCategory.REDSTONE, ModItems.MPO_400G.get(), 2)
                .pattern("M M")
                .pattern("OPO")
                .pattern("M M")
                .define('M', ModItems.FIBER_OM4_100G.get())
                .define('O', ModItems.OPTIC_BUS.get())
                .define('P', Items.MAGENTA_DYE)
                .unlockedBy(M_OPTIC, has(ModItems.OPTIC_DIE.get()))
                .save(this.output, key("mpo_400g"));

        shaped(RecipeCategory.REDSTONE, ModItems.OSFP_800G.get(), 2)
                .pattern("M M")
                .pattern("OPO")
                .pattern("M M")
                .define('M', ModItems.FIBER_OS2_100G.get())
                .define('O', ModItems.OPTIC_DIE.get())
                .define('P', Items.PINK_DYE)
                .unlockedBy(M_OPTIC, has(ModItems.OPTIC_DIE.get()))
                .save(this.output, key("osfp_800g"));

        shaped(RecipeCategory.REDSTONE, ModItems.POWER_CABLE_230V.get(), 4)
                .pattern(" R ")
                .pattern("CDC")
                .pattern(" R ")
                .define('R', Items.REDSTONE)
                .define('C', Items.COPPER_INGOT)
                .define('D', Items.RED_DYE)
                .unlockedBy("has_copper", has(Items.COPPER_INGOT))
                .save(this.output, key("power_cable_230v"));

        shaped(RecipeCategory.REDSTONE, ModItems.POWER_CABLE_48V_DC.get(), 4)
                .pattern(" G ")
                .pattern("CDC")
                .pattern(" G ")
                .define('G', Items.GOLD_NUGGET)
                .define('C', Items.COPPER_INGOT)
                .define('D', Items.ORANGE_DYE)
                .unlockedBy("has_copper", has(Items.COPPER_INGOT))
                .save(this.output, key("power_cable_48v_dc"));

        shaped(RecipeCategory.REDSTONE, ModItems.MACHINE_GATE.get())
                .pattern("IHI")
                .pattern("CPF")
                .pattern("IRI")
                .define('I', Items.IRON_INGOT)
                .define('H', Items.HOPPER)
                .define('C', ModItems.NETWORK_CABLE.get())
                .define('P', ModItems.PROCESSOR_T1.get())
                .define('F', ModItems.SWITCH_FABRIC_T1.get())
                .define('R', Items.COMPARATOR)
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("machine_gate"));

        shaped(RecipeCategory.REDSTONE, ModItems.TERMINAL.get())
                .pattern("GGG")
                .pattern("PWF")
                .pattern("III")
                .define('G', Items.GLASS_PANE)
                .define('P', ModItems.PROCESSOR_T1.get())
                .define('W', ModItems.SILICON_WAFER.get())
                .define('F', ModItems.SWITCH_FABRIC_T1.get())
                .define('I', Items.IRON_INGOT)
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("terminal"));

        shaped(RecipeCategory.REDSTONE, ModItems.ACCESS_POINT.get())
                .pattern(" E ")
                .pattern("FPF")
                .pattern("IGI")
                .define('E', Items.ENDER_PEARL)
                .define('F', ModItems.SWITCH_FABRIC_T2.get())
                .define('P', ModItems.PROCESSOR_T2.get())
                .define('I', Items.IRON_INGOT)
                .define('G', ModItems.GOLD_TRACE.get())
                .unlockedBy(M_PROC2, has(ModItems.PROCESSOR_T2.get()))
                .save(this.output, key("access_point"));

        shaped(RecipeCategory.BUILDING_BLOCKS, ModItems.SERVER_BENCH.get())
                .pattern("IPI")
                .pattern("SWS")
                .pattern("ICI")
                .define('I', Items.IRON_INGOT)
                .define('P', ModItems.PROCESSOR_T1.get())
                .define('S', ModItems.CERAMIC_SUBSTRATE.get())
                .define('W', Items.CRAFTING_TABLE)
                .define('C', ModItems.COPPER_TRACE.get())
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("server_bench"));

        shaped(RecipeCategory.BUILDING_BLOCKS, ModItems.RESEARCH_BAY.get())
                .pattern("GAG")
                .pattern("DPD")
                .pattern("ISI")
                .define('G', Items.GLASS)
                .define('A', Items.AMETHYST_SHARD)
                .define('D', ModItems.COMPUTE_DIE.get())
                .define('P', ModItems.PROCESSOR_T3.get())
                .define('I', Items.IRON_INGOT)
                .define('S', ModItems.INTERPOSER_3D.get())
                .unlockedBy(M_COMPUTE, has(ModItems.COMPUTE_DIE.get()))
                .save(this.output, key("research_bay"));

        shaped(RecipeCategory.BUILDING_BLOCKS, ModItems.WAFER_PRESS.get())
                .pattern("IPI")
                .pattern("SWS")
                .pattern("IBI")
                .define('I', Items.IRON_INGOT)
                .define('P', Items.PISTON)
                .define('S', ModItems.CERAMIC_SUBSTRATE.get())
                .define('W', ModItems.PROCESSOR_T1.get())
                .define('B', Items.BUCKET)
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("wafer_press"));

        shaped(RecipeCategory.BUILDING_BLOCKS, ModItems.CONDENSATE_EXTRACTOR.get())
                .pattern("IGI")
                .pattern("BPD")
                .pattern("IOI")
                .define('I', Items.IRON_INGOT)
                .define('G', ModItems.GRAPHITE_HEATSPREADER.get())
                .define('B', ModItems.CONDENSATE_BASIN.get())
                .define('P', ModItems.PROCESSOR_T3.get())
                .define('D', ModItems.DIELECTRIC_COOLANT_BUCKET.get())
                .define('O', ModItems.OPTIC_BUS.get())
                .unlockedBy(M_OPTIC, has(ModItems.OPTIC_DIE.get()))
                .save(this.output, key("condensate_extractor"));

        shaped(RecipeCategory.BUILDING_BLOCKS, ModItems.SILICA_MATRIX.get())
                .pattern("SRS")
                .pattern("RBR")
                .pattern("SRS")
                .define('S', Items.SANDSTONE)
                .define('R', ModItems.RAW_SILICATE.get())
                .define('B', Items.DEEPSLATE)
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("silica_matrix"));

        shaped(RecipeCategory.BUILDING_BLOCKS, ModItems.CONDENSATE_BASIN.get())
                .pattern("I I")
                .pattern("ICI")
                .pattern("SSS")
                .define('I', Items.IRON_INGOT)
                .define('C', Items.CAULDRON)
                .define('S', ModItems.CERAMIC_SUBSTRATE.get())
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("condensate_basin"));

        // ---------------------------------------------------------------------
        // 6. All 8 Raw Chassis (NOT server_1u..4u!)
        // ---------------------------------------------------------------------
        shaped(RecipeCategory.MISC, ModItems.CHASSIS_1U.get())
                .pattern("III")
                .pattern("S S")
                .pattern("IPI")
                .define('I', Items.IRON_INGOT)
                .define('S', ModItems.CERAMIC_SUBSTRATE.get())
                .define('P', ModItems.COPPER_TRACE.get())
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("chassis_1u"));

        shaped(RecipeCategory.MISC, ModItems.CHASSIS_2U.get())
                .pattern(" C ")
                .pattern("IGI")
                .pattern(" C ")
                .define('C', ModItems.CHASSIS_1U.get())
                .define('I', Items.IRON_INGOT)
                .define('G', ModItems.GRAPHITE_HEATSPREADER.get())
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("chassis_2u"));

        shaped(RecipeCategory.MISC, ModItems.CHASSIS_3U.get())
                .pattern(" C ")
                .pattern("IBI")
                .pattern(" T ")
                .define('C', ModItems.CHASSIS_2U.get())
                .define('I', Items.IRON_INGOT)
                .define('B', ModItems.CHASSIS_1U.get())
                .define('T', ModItems.THERMAL_COMPOUND.get())
                .unlockedBy(M_PROC2, has(ModItems.PROCESSOR_T2.get()))
                .save(this.output, key("chassis_3u"));

        shaped(RecipeCategory.MISC, ModItems.CHASSIS_4U.get())
                .pattern(" C ")
                .pattern("IGI")
                .pattern(" C ")
                .define('C', ModItems.CHASSIS_2U.get())
                .define('I', Items.IRON_BLOCK)
                .define('G', ModItems.GRAPHITE_HEATSPREADER.get())
                .unlockedBy(M_PROC2, has(ModItems.PROCESSOR_T2.get()))
                .save(this.output, key("chassis_4u"));

        shaped(RecipeCategory.MISC, ModItems.CHASSIS_2U_SXM.get())
                .pattern("GCG")
                .pattern("BDB")
                .pattern("GCG")
                .define('G', ModItems.GOLD_TRACE.get())
                .define('C', ModItems.CHASSIS_2U.get())
                .define('B', ModItems.GRAPHITE_HEATSPREADER.get())
                .define('D', ModItems.DIELECTRIC_COOLANT_BUCKET.get())
                .unlockedBy(M_COMPUTE, has(ModItems.COMPUTE_DIE.get()))
                .save(this.output, key("chassis_2u_sxm"));

        shaped(RecipeCategory.MISC, ModItems.CHASSIS_3U_SXM.get())
                .pattern("OCO")
                .pattern("BDB")
                .pattern("OCO")
                .define('O', ModItems.OPTIC_BUS.get())
                .define('C', ModItems.CHASSIS_3U.get())
                .define('B', ModItems.GRAPHITE_HEATSPREADER.get())
                .define('D', ModItems.DIELECTRIC_COOLANT_BUCKET.get())
                .unlockedBy(M_OPTIC, has(ModItems.OPTIC_DIE.get()))
                .save(this.output, key("chassis_3u_sxm"));

        shaped(RecipeCategory.MISC, ModItems.CHASSIS_4U_SXM.get())
                .pattern("OAO")
                .pattern("CDC")
                .pattern("OAO")
                .define('O', ModItems.OPTIC_BUS.get())
                .define('A', ModItems.INTERPOSER_3D.get())
                .define('C', ModItems.CHASSIS_4U.get())
                .define('D', ModItems.DIELECTRIC_COOLANT_BUCKET.get())
                .unlockedBy(M_INTERPOSER, has(ModItems.INTERPOSER_3D.get()))
                .save(this.output, key("chassis_4u_sxm"));

        shaped(RecipeCategory.MISC, ModItems.CHASSIS_4U_BLADE.get())
                .pattern("NCN")
                .pattern("GIG")
                .pattern("NCN")
                .define('N', Items.NETHERITE_SCRAP)
                .define('C', ModItems.CHASSIS_4U.get())
                .define('G', ModItems.GRAPHITE_HEATSPREADER.get())
                .define('I', ModItems.INTERPOSER_3D.get())
                .unlockedBy(M_INTERPOSER, has(ModItems.INTERPOSER_3D.get()))
                .save(this.output, key("chassis_4u_blade"));

        shaped(RecipeCategory.MISC, ModItems.CHASSIS_4U_STORAGE_CLUSTER.get())
                .pattern("IBI")
                .pattern("GCG")
                .pattern("ISI")
                .define('I', Items.IRON_BLOCK)
                .define('B', Items.IRON_BARS)
                .define('G', ModItems.GRAPHITE_HEATSPREADER.get())
                .define('C', ModItems.CHASSIS_4U.get())
                .define('S', ModItems.COPPER_TRACE.get())
                .unlockedBy(M_PROC2, has(ModItems.PROCESSOR_T2.get()))
                .save(this.output, key("chassis_4u_storage_cluster"));

        // ---------------------------------------------------------------------
        // 7. All 14 Boards + 2 Blade Nodes
        // ---------------------------------------------------------------------
        boardRecipe("board_e1_entry", ModItems.PROCESSOR_T1.get(), ModItems.COPPER_TRACE.get(), Items.IRON_INGOT, ModItems.CERAMIC_SUBSTRATE.get(), M_WAFER, ModItems.SILICON_WAFER.get());
        boardRecipe("board_m1_entry", ModItems.PROCESSOR_T1.get(), ModItems.COPPER_TRACE.get(), Items.COPPER_INGOT, ModItems.CERAMIC_SUBSTRATE.get(), M_WAFER, ModItems.SILICON_WAFER.get());
        boardRecipe("board_e2_std", ModItems.PROCESSOR_T2.get(), ModItems.COPPER_TRACE.get(), Items.IRON_INGOT, ModItems.SILICON_WAFER.get(), M_PROC2, ModItems.PROCESSOR_T2.get());
        boardRecipe("board_m2_std", ModItems.PROCESSOR_T2.get(), ModItems.GOLD_TRACE.get(), Items.COPPER_INGOT, ModItems.SILICON_WAFER.get(), M_PROC2, ModItems.PROCESSOR_T2.get());
        boardRecipe("board_e3_dual", ModItems.PROCESSOR_T3.get(), ModItems.GOLD_TRACE.get(), ModItems.PIEZO_OSCILLATOR.get(), ModItems.CERAMIC_SUBSTRATE.get(), M_PROC2, ModItems.PROCESSOR_T2.get());
        boardRecipe("board_m3_dual", ModItems.PROCESSOR_T3.get(), ModItems.GOLD_TRACE.get(), ModItems.SWITCH_FABRIC_T2.get(), ModItems.CERAMIC_SUBSTRATE.get(), M_PROC2, ModItems.PROCESSOR_T2.get());
        boardRecipe("board_e4_ent", ModItems.PROCESSOR_T4.get(), ModItems.GOLD_TRACE.get(), ModItems.LOGIC_DIE.get(), ModItems.INTERPOSER_3D.get(), M_INTERPOSER, ModItems.INTERPOSER_3D.get());
        boardRecipe("board_m4_ent", ModItems.PROCESSOR_T4.get(), ModItems.OPTIC_BUS.get(), ModItems.COMPUTE_DIE.get(), ModItems.INTERPOSER_3D.get(), M_INTERPOSER, ModItems.INTERPOSER_3D.get());
        boardRecipe("board_e5_hyper", ModItems.PROCESSOR_T5.get(), ModItems.OPTIC_BUS.get(), ModItems.PIEZO_OSCILLATOR.get(), ModItems.INTERPOSER_3D.get(), M_INTERPOSER, ModItems.INTERPOSER_3D.get());
        boardRecipe("board_m5_hyper", ModItems.PROCESSOR_T5.get(), ModItems.OPTIC_BUS.get(), ModItems.OPTIC_DIE.get(), ModItems.INTERPOSER_3D.get(), M_OPTIC, ModItems.OPTIC_DIE.get());
        boardRecipe("board_sxm2_quad", ModItems.PROCESSOR_T4.get(), ModItems.OPTIC_BUS.get(), ModItems.GRAPHITE_HEATSPREADER.get(), ModItems.DIELECTRIC_COOLANT_BUCKET.get(), M_OPTIC, ModItems.OPTIC_DIE.get());
        boardRecipe("board_sxm5_octa", ModItems.PROCESSOR_T6.get(), ModItems.OPTIC_BUS.get(), ModItems.INTERPOSER_3D.get(), ModItems.DIELECTRIC_COOLANT_BUCKET.get(), M_OPTIC, ModItems.OPTIC_DIE.get());
        boardRecipe("board_blade_backplane", ModItems.PROCESSOR_T6.get(), ModItems.OPTIC_BUS.get(), ModItems.SWITCH_FABRIC_T5.get(), ModItems.INTERPOSER_3D.get(), M_OPTIC, ModItems.OPTIC_DIE.get());

        shaped(RecipeCategory.MISC, ModItems.BOARD_STORAGE_BACKPLANE.get())
                .pattern("GFG")
                .pattern("SPS")
                .pattern("TOT")
                .define('G', ModItems.GOLD_TRACE.get())
                .define('F', ModItems.SWITCH_FABRIC_T3.get())
                .define('S', ModItems.CERAMIC_SUBSTRATE.get())
                .define('P', ModItems.PROCESSOR_T3.get())
                .define('T', ModItems.COPPER_TRACE.get())
                .define('O', ModItems.STORAGE_CELL_T2.get())
                .unlockedBy(M_PROC2, has(ModItems.PROCESSOR_T2.get()))
                .save(this.output, key("board_storage_backplane"));

        shaped(RecipeCategory.MISC, ModItems.BLADE_NODE_E5.get())
                .pattern("GBG")
                .pattern("POP")
                .pattern("ICI")
                .define('G', ModItems.GRAPHITE_HEATSPREADER.get())
                .define('B', ModItems.BOARD_E5_HYPER.get())
                .define('P', ModItems.PROCESSOR_T5.get())
                .define('O', ModItems.OPTIC_BUS.get())
                .define('I', Items.IRON_INGOT)
                .define('C', ModItems.INTERPOSER_3D.get())
                .unlockedBy(M_INTERPOSER, has(ModItems.INTERPOSER_3D.get()))
                .save(this.output, key("blade_node_e5"));

        shaped(RecipeCategory.MISC, ModItems.BLADE_NODE_M5.get())
                .pattern("GBG")
                .pattern("POP")
                .pattern("ICI")
                .define('G', ModItems.GRAPHITE_HEATSPREADER.get())
                .define('B', ModItems.BOARD_M5_HYPER.get())
                .define('P', ModItems.PROCESSOR_T5.get())
                .define('O', ModItems.OPTIC_BUS.get())
                .define('I', Items.IRON_INGOT)
                .define('C', ModItems.INTERPOSER_3D.get())
                .unlockedBy(M_INTERPOSER, has(ModItems.INTERPOSER_3D.get()))
                .save(this.output, key("blade_node_m5"));

        // ---------------------------------------------------------------------
        // 8. All 20 CPUs (unique ingredient multisets!)
        // ---------------------------------------------------------------------
        // Gen 1
        cpuRecipe("cpu_exon_5160", ModItems.PROCESSOR_T1.get(), ModItems.COPPER_TRACE.get(), Items.IRON_INGOT, Items.REDSTONE, M_WAFER, ModItems.SILICON_WAFER.get());
        cpuRecipe("cpu_mbc_optra_2356", ModItems.PROCESSOR_T1.get(), ModItems.COPPER_TRACE.get(), Items.COPPER_INGOT, Items.REDSTONE, M_WAFER, ModItems.SILICON_WAFER.get());
        // Gen 2
        cpuRecipe("cpu_exon_x5460", ModItems.PROCESSOR_T2.get(), ModItems.COPPER_TRACE.get(), Items.IRON_INGOT, Items.LAPIS_LAZULI, M_PROC2, ModItems.PROCESSOR_T2.get());
        cpuRecipe("cpu_exon_e3_1290", ModItems.PROCESSOR_T2.get(), ModItems.PIEZO_OSCILLATOR.get(), Items.IRON_INGOT, ModItems.GOLD_TRACE.get(), M_PROC2, ModItems.PROCESSOR_T2.get());
        cpuRecipe("cpu_mbc_optra_2435", ModItems.PROCESSOR_T2.get(), ModItems.COPPER_TRACE.get(), Items.COPPER_INGOT, Items.LAPIS_LAZULI, M_PROC2, ModItems.PROCESSOR_T2.get());
        // Gen 3
        cpuRecipe("cpu_exon_e5_2643_v3", ModItems.PROCESSOR_T3.get(), ModItems.PIEZO_OSCILLATOR.get(), ModItems.LOGIC_DIE.get(), ModItems.GOLD_TRACE.get(), M_PROC2, ModItems.PROCESSOR_T2.get());
        cpuRecipe("cpu_exon_e5_2680", ModItems.PROCESSOR_T3.get(), ModItems.COPPER_TRACE.get(), ModItems.LOGIC_DIE.get(), Items.QUARTZ, M_PROC2, ModItems.PROCESSOR_T2.get());
        cpuRecipe("cpu_exon_e5_2697_v2", ModItems.PROCESSOR_T3.get(), ModItems.GOLD_TRACE.get(), ModItems.LOGIC_DIE.get(), Items.AMETHYST_SHARD, M_PROC2, ModItems.PROCESSOR_T2.get());
        cpuRecipe("cpu_mbc_optra_6276", ModItems.PROCESSOR_T3.get(), ModItems.COPPER_TRACE.get(), ModItems.COMPUTE_DIE.get(), Items.LAPIS_LAZULI, M_COMPUTE, ModItems.COMPUTE_DIE.get());
        // Gen 4
        cpuRecipe("cpu_mbc_epyk_72f3", ModItems.PROCESSOR_T4.get(), ModItems.PIEZO_OSCILLATOR.get(), ModItems.COMPUTE_DIE.get(), ModItems.GOLD_TRACE.get(), M_COMPUTE, ModItems.COMPUTE_DIE.get());
        cpuRecipe("cpu_exon_gold_6244", ModItems.PROCESSOR_T4.get(), ModItems.PIEZO_OSCILLATOR.get(), ModItems.LOGIC_DIE.get(), Items.GOLD_BLOCK, M_COMPUTE, ModItems.COMPUTE_DIE.get());
        cpuRecipe("cpu_exon_gold_6248r", ModItems.PROCESSOR_T4.get(), ModItems.GOLD_TRACE.get(), ModItems.LOGIC_DIE.get(), ModItems.GRAPHITE_HEATSPREADER.get(), M_COMPUTE, ModItems.COMPUTE_DIE.get());
        cpuRecipe("cpu_exon_plat_8280", ModItems.PROCESSOR_T4.get(), ModItems.GOLD_TRACE.get(), ModItems.COMPUTE_DIE.get(), Items.DIAMOND, M_COMPUTE, ModItems.COMPUTE_DIE.get());
        cpuRecipe("cpu_mbc_epyk_7543", ModItems.PROCESSOR_T4.get(), ModItems.COPPER_TRACE.get(), ModItems.COMPUTE_DIE.get(), ModItems.INTERPOSER_3D.get(), M_INTERPOSER, ModItems.INTERPOSER_3D.get());
        cpuRecipe("cpu_mbc_epyk_7763", ModItems.PROCESSOR_T4.get(), ModItems.GOLD_TRACE.get(), ModItems.COMPUTE_DIE.get(), ModItems.INTERPOSER_3D.get(), M_INTERPOSER, ModItems.INTERPOSER_3D.get());
        // Gen 5
        cpuRecipe("cpu_mbc_epyk_4364p", ModItems.PROCESSOR_T5.get(), ModItems.PIEZO_OSCILLATOR.get(), ModItems.OPTIC_BUS.get(), Items.EMERALD, M_INTERPOSER, ModItems.INTERPOSER_3D.get());
        cpuRecipe("cpu_mbc_epyk_9174f", ModItems.PROCESSOR_T5.get(), ModItems.PIEZO_OSCILLATOR.get(), ModItems.OPTIC_DIE.get(), ModItems.GOLD_TRACE.get(), M_OPTIC, ModItems.OPTIC_DIE.get());
        cpuRecipe("cpu_exon_plat_8592", ModItems.PROCESSOR_T5.get(), ModItems.INTERPOSER_3D.get(), ModItems.LOGIC_DIE.get(), ModItems.OPTIC_BUS.get(), M_OPTIC, ModItems.OPTIC_DIE.get());
        cpuRecipe("cpu_mbc_epyk_9654", ModItems.PROCESSOR_T5.get(), ModItems.INTERPOSER_3D.get(), ModItems.COMPUTE_DIE.get(), ModItems.OPTIC_BUS.get(), M_OPTIC, ModItems.OPTIC_DIE.get());
        cpuRecipe("cpu_mbc_epyk_9754", ModItems.PROCESSOR_T6.get(), ModItems.INTERPOSER_3D.get(), ModItems.COMPUTE_DIE.get(), ModItems.OPTIC_BUS.get(), M_OPTIC, ModItems.OPTIC_DIE.get());

        // ---------------------------------------------------------------------
        // 9. All 5 RAM Modules
        // ---------------------------------------------------------------------
        ramRecipe("ram_ddr1", ModItems.STORAGE_CELL_T1.get(), ModItems.COPPER_TRACE.get(), M_WAFER, ModItems.SILICON_WAFER.get());
        ramRecipe("ram_ddr2", ModItems.STORAGE_CELL_T2.get(), ModItems.COPPER_TRACE.get(), M_WAFER, ModItems.SILICON_WAFER.get());
        ramRecipe("ram_ddr3", ModItems.STORAGE_CELL_T3.get(), ModItems.GOLD_TRACE.get(), M_PROC2, ModItems.PROCESSOR_T2.get());
        ramRecipe("ram_ddr4", ModItems.STORAGE_CELL_T4.get(), ModItems.MEMORY_DIE.get(), M_COMPUTE, ModItems.COMPUTE_DIE.get());
        ramRecipe("ram_ddr5", ModItems.STORAGE_CELL_T5.get(), ModItems.OPTIC_BUS.get(), M_INTERPOSER, ModItems.INTERPOSER_3D.get());

        // ---------------------------------------------------------------------
        // 10. All 15 GPUs (11 PCIe + 4 SXM Upgrades)
        // ---------------------------------------------------------------------
        gpuRecipe("gpu_vidia_t4", ModItems.PROCESSOR_T1.get(), ModItems.COPPER_TRACE.get(), Items.QUARTZ, ModItems.GRAPHITE_HEATSPREADER.get(), M_WAFER, ModItems.SILICON_WAFER.get());
        gpuRecipe("gpu_vidia_k80", ModItems.PROCESSOR_T2.get(), ModItems.COPPER_TRACE.get(), Items.AMETHYST_SHARD, ModItems.GRAPHITE_HEATSPREADER.get(), M_PROC2, ModItems.PROCESSOR_T2.get());
        gpuRecipe("gpu_mbc_mi50", ModItems.PROCESSOR_T2.get(), ModItems.GOLD_TRACE.get(), ModItems.COMPUTE_DIE.get(), ModItems.GRAPHITE_HEATSPREADER.get(), M_COMPUTE, ModItems.COMPUTE_DIE.get());
        gpuRecipe("gpu_vidia_p40", ModItems.PROCESSOR_T3.get(), ModItems.COPPER_TRACE.get(), ModItems.MEMORY_DIE.get(), ModItems.GRAPHITE_HEATSPREADER.get(), M_PROC2, ModItems.PROCESSOR_T2.get());
        gpuRecipe("gpu_mbc_mi100", ModItems.PROCESSOR_T3.get(), ModItems.GOLD_TRACE.get(), ModItems.COMPUTE_DIE.get(), ModItems.GRAPHITE_HEATSPREADER.get(), M_COMPUTE, ModItems.COMPUTE_DIE.get());
        gpuRecipe("gpu_vidia_v100", ModItems.PROCESSOR_T4.get(), ModItems.GOLD_TRACE.get(), ModItems.MEMORY_DIE.get(), ModItems.THERMAL_COMPOUND.get(), M_COMPUTE, ModItems.COMPUTE_DIE.get());
        gpuRecipe("gpu_mbc_mi210", ModItems.PROCESSOR_T4.get(), ModItems.OPTIC_BUS.get(), ModItems.COMPUTE_DIE.get(), ModItems.THERMAL_COMPOUND.get(), M_OPTIC, ModItems.OPTIC_DIE.get());
        gpuRecipe("gpu_vidia_a100", ModItems.PROCESSOR_T4.get(), ModItems.INTERPOSER_3D.get(), ModItems.MEMORY_DIE.get(), ModItems.GRAPHITE_HEATSPREADER.get(), M_INTERPOSER, ModItems.INTERPOSER_3D.get());
        gpuRecipe("gpu_vidia_h100", ModItems.PROCESSOR_T5.get(), ModItems.INTERPOSER_3D.get(), ModItems.OPTIC_BUS.get(), ModItems.THERMAL_COMPOUND.get(), M_INTERPOSER, ModItems.INTERPOSER_3D.get());
        gpuRecipe("gpu_mbc_mi300x", ModItems.PROCESSOR_T5.get(), ModItems.INTERPOSER_3D.get(), ModItems.COMPUTE_DIE.get(), ModItems.OPTIC_DIE.get(), M_OPTIC, ModItems.OPTIC_DIE.get());
        gpuRecipe("gpu_vidia_b200", ModItems.PROCESSOR_T6.get(), ModItems.INTERPOSER_3D.get(), ModItems.OPTIC_DIE.get(), ModItems.DIELECTRIC_COOLANT_BUCKET.get(), M_OPTIC, ModItems.OPTIC_DIE.get());

        // 4 SXM upgrades
        sxmUpgrade("gpu_vidia_v100_sxm2", ModItems.GPU_VIDIA_V100.get(), ModItems.GOLD_TRACE.get(), ModItems.DIELECTRIC_COOLANT_BUCKET.get(), M_COMPUTE, ModItems.COMPUTE_DIE.get());
        sxmUpgrade("gpu_vidia_a100_sxm", ModItems.GPU_VIDIA_A100.get(), ModItems.OPTIC_BUS.get(), ModItems.DIELECTRIC_COOLANT_BUCKET.get(), M_INTERPOSER, ModItems.INTERPOSER_3D.get());
        sxmUpgrade("gpu_vidia_h100_sxm", ModItems.GPU_VIDIA_H100.get(), ModItems.INTERPOSER_3D.get(), ModItems.OPTIC_BUS.get(), M_OPTIC, ModItems.OPTIC_DIE.get());
        sxmUpgrade("gpu_vidia_b200_sxm", ModItems.GPU_VIDIA_B200.get(), ModItems.INTERPOSER_3D.get(), ModItems.OPTIC_DIE.get(), M_OPTIC, ModItems.OPTIC_DIE.get());

        // ---------------------------------------------------------------------
        // 11. All 11 PCIe Expansion Cards (7 storage/NVMe + 4 utility)
        // ---------------------------------------------------------------------
        cardRecipe("card_hba_sata_8", ModItems.SWITCH_FABRIC_T1.get(), Items.CHEST, M_WAFER, ModItems.SILICON_WAFER.get());
        cardRecipe("card_hba_sas_16", ModItems.SWITCH_FABRIC_T2.get(), Items.BARREL, M_PROC2, ModItems.PROCESSOR_T2.get());
        cardRecipe("card_hba_sas_32", ModItems.SWITCH_FABRIC_T3.get(), Items.ENDER_CHEST, M_PROC2, ModItems.PROCESSOR_T2.get());
        shaped(RecipeCategory.MISC, ModItems.CARD_NVME_EXPANDER_8.get())
                .pattern("ISI")
                .pattern("FOF")
                .pattern("GCG")
                .define('I', Items.IRON_INGOT)
                .define('S', ModItems.CERAMIC_SUBSTRATE.get())
                .define('F', ModItems.SWITCH_FABRIC_T3.get())
                .define('O', ModItems.OPTIC_BUS.get())
                .define('G', ModItems.GOLD_TRACE.get())
                .define('C', ModItems.CARD_HBA_SAS_16.get())
                .unlockedBy(M_OPTIC, has(ModItems.OPTIC_DIE.get()))
                .save(this.output, key("card_nvme_expander_8"));
        shaped(RecipeCategory.MISC, ModItems.CARD_NVME_EXPANDER_16.get())
                .pattern("IGI")
                .pattern("FOF")
                .pattern("ACA")
                .define('I', Items.IRON_INGOT)
                .define('G', ModItems.GRAPHITE_HEATSPREADER.get())
                .define('F', ModItems.SWITCH_FABRIC_T4.get())
                .define('O', ModItems.INTERPOSER_3D.get())
                .define('A', ModItems.OPTIC_BUS.get())
                .define('C', ModItems.CARD_NVME_EXPANDER_8.get())
                .unlockedBy(M_INTERPOSER, has(ModItems.INTERPOSER_3D.get()))
                .save(this.output, key("card_nvme_expander_16"));
        shaped(RecipeCategory.MISC, ModItems.CARD_NVME_CARRIER_4.get())
                .pattern("GOG")
                .pattern("SMS")
                .pattern("ITI")
                .define('G', ModItems.GOLD_TRACE.get())
                .define('O', ModItems.OPTIC_BUS.get())
                .define('S', ModItems.CERAMIC_SUBSTRATE.get())
                .define('M', ModItems.MEMORY_DIE.get())
                .define('I', Items.IRON_INGOT)
                .define('T', ModItems.SWITCH_FABRIC_T2.get())
                .unlockedBy(M_OPTIC, has(ModItems.OPTIC_DIE.get()))
                .save(this.output, key("card_nvme_carrier_4"));
        shaped(RecipeCategory.MISC, ModItems.CARD_NVME_CARRIER_8.get())
                .pattern("OAO")
                .pattern("CMC")
                .pattern("ITI")
                .define('O', ModItems.OPTIC_BUS.get())
                .define('A', ModItems.INTERPOSER_3D.get())
                .define('C', ModItems.GRAPHITE_HEATSPREADER.get())
                .define('M', ModItems.CARD_NVME_CARRIER_4.get())
                .define('I', Items.IRON_INGOT)
                .define('T', ModItems.SWITCH_FABRIC_T4.get())
                .unlockedBy(M_INTERPOSER, has(ModItems.INTERPOSER_3D.get()))
                .save(this.output, key("card_nvme_carrier_8"));
        cardRecipe("card_clock_overdrive", ModItems.PIEZO_OSCILLATOR.get(), ModItems.THERMAL_COMPOUND.get(), M_PROC2, ModItems.PROCESSOR_T2.get());
        cardRecipe("card_nic_offload", ModItems.OPTIC_BUS.get(), ModItems.SWITCH_FABRIC_T3.get(), M_OPTIC, ModItems.OPTIC_DIE.get());
        cardRecipe("card_eco_controller", ModItems.LOGIC_DIE.get(), Items.COMPARATOR, M_WAFER, ModItems.SILICON_WAFER.get());
        cardRecipe("card_research_coproc", ModItems.COMPUTE_DIE.get(), ModItems.OPTIC_DIE.get(), M_OPTIC, ModItems.OPTIC_DIE.get());

        // ---------------------------------------------------------------------
        // 12. All 30 Storage Drives (12 HDD + 6 SATA SSD + 6 SAS SSD + 6 NVMe)
        // ---------------------------------------------------------------------
        Item[] cells = {
                ModItems.STORAGE_CELL_T1.get(), ModItems.STORAGE_CELL_T2.get(), ModItems.STORAGE_CELL_T3.get(),
                ModItems.STORAGE_CELL_T4.get(), ModItems.STORAGE_CELL_T5.get(), ModItems.STORAGE_CELL_T6.get()
        };
        Item[] processors = {
                ModItems.PROCESSOR_T1.get(), ModItems.PROCESSOR_T2.get(), ModItems.PROCESSOR_T3.get(),
                ModItems.PROCESSOR_T4.get(), ModItems.PROCESSOR_T5.get(), ModItems.PROCESSOR_T6.get()
        };
        for (int i = 0; i < 6; i++) {
            int tier = i + 1;
            ItemLike unlock = (tier <= 2) ? ModItems.SILICON_WAFER.get() : (tier <= 4 ? ModItems.PROCESSOR_T2.get() : ModItems.INTERPOSER_3D.get());
            String unlockKey = (tier <= 2) ? M_WAFER : (tier <= 4 ? M_PROC2 : M_INTERPOSER);
            hddRecipe("hdd_item_t" + tier, cells[i], false, hddItemDrive(tier), unlockKey, unlock);
            hddRecipe("hdd_fluid_t" + tier, cells[i], true, hddFluidDrive(tier), unlockKey, unlock);
        }
        for (int i = 0; i < 3; i++) {
            int tier = i + 1;
            String sataUnlockKey = (tier == 1) ? M_WAFER : M_PROC2;
            ItemLike sataUnlock = (tier == 1) ? ModItems.SILICON_WAFER.get() : ModItems.PROCESSOR_T2.get();
            sataSsdRecipe("sata_ssd_item_t" + tier, cells[i], false, sataSsdItemDrive(tier), sataUnlockKey, sataUnlock);
            sataSsdRecipe("sata_ssd_fluid_t" + tier, cells[i], true, sataSsdFluidDrive(tier), sataUnlockKey, sataUnlock);

            String sasUnlockKey = (tier == 1) ? M_PROC2 : (tier == 2 ? M_COMPUTE : M_INTERPOSER);
            ItemLike sasUnlock = (tier == 1) ? ModItems.PROCESSOR_T2.get() : (tier == 2 ? ModItems.COMPUTE_DIE.get() : ModItems.INTERPOSER_3D.get());
            sasSsdRecipe("sas_ssd_item_t" + tier, cells[i + 1], processors[i + 1], false, sasSsdItemDrive(tier), sasUnlockKey, sasUnlock);
            sasSsdRecipe("sas_ssd_fluid_t" + tier, cells[i + 1], processors[i + 1], true, sasSsdFluidDrive(tier), sasUnlockKey, sasUnlock);

            String nvmeUnlockKey = (tier <= 2) ? M_INTERPOSER : M_OPTIC;
            ItemLike nvmeUnlock = (tier <= 2) ? ModItems.INTERPOSER_3D.get() : ModItems.OPTIC_DIE.get();
            nvmeRecipe("nvme_item_t" + tier, cells[i + 2], false, nvmeItemDrive(tier), nvmeUnlockKey, nvmeUnlock);
            nvmeRecipe("nvme_fluid_t" + tier, cells[i + 2], true, nvmeFluidDrive(tier), nvmeUnlockKey, nvmeUnlock);
        }

        // ---------------------------------------------------------------------
        // 12b. All 5 Storage Cluster Front Modules
        // ---------------------------------------------------------------------
        shaped(RecipeCategory.MISC, ModItems.FRONT_BLANK.get())
                .pattern(" I ")
                .pattern("IBI")
                .pattern(" S ")
                .define('I', Items.IRON_INGOT)
                .define('B', Items.IRON_BARS)
                .define('S', ModItems.CERAMIC_SUBSTRATE.get())
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("front_blank"));

        shaped(RecipeCategory.MISC, ModItems.FRONT_FAN.get())
                .pattern("IBI")
                .pattern("GFG")
                .pattern("IPI")
                .define('I', Items.IRON_INGOT)
                .define('B', Items.IRON_BARS)
                .define('G', ModItems.GRAPHITE_HEATSPREADER.get())
                .define('F', ModItems.COPPER_TRACE.get())
                .define('P', ModItems.PIEZO_OSCILLATOR.get())
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("front_fan"));

        shaped(RecipeCategory.MISC, ModItems.FRONT_BAY_LFF.get())
                .pattern("IRI")
                .pattern("CBC")
                .pattern("IHI")
                .define('I', Items.IRON_INGOT)
                .define('R', Items.IRON_BARS)
                .define('C', ModItems.COPPER_TRACE.get())
                .define('B', Items.CHEST)
                .define('H', ModItems.CERAMIC_SUBSTRATE.get())
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("front_bay_lff"));

        shaped(RecipeCategory.MISC, ModItems.FRONT_BAY_SFF.get())
                .pattern("GRG")
                .pattern("CBC")
                .pattern("IHI")
                .define('G', ModItems.GOLD_TRACE.get())
                .define('R', Items.IRON_BARS)
                .define('C', ModItems.COPPER_TRACE.get())
                .define('B', Items.BARREL)
                .define('I', Items.IRON_INGOT)
                .define('H', ModItems.CERAMIC_SUBSTRATE.get())
                .unlockedBy(M_PROC2, has(ModItems.PROCESSOR_T2.get()))
                .save(this.output, key("front_bay_sff"));

        shaped(RecipeCategory.MISC, ModItems.FRONT_BAY_NVME.get())
                .pattern("ORO")
                .pattern("EBE")
                .pattern("IHI")
                .define('O', ModItems.OPTIC_BUS.get())
                .define('R', Items.IRON_BARS)
                .define('E', ModItems.GOLD_TRACE.get())
                .define('B', Items.ENDER_CHEST)
                .define('I', Items.IRON_INGOT)
                .define('H', ModItems.GRAPHITE_HEATSPREADER.get())
                .unlockedBy(M_OPTIC, has(ModItems.OPTIC_DIE.get()))
                .save(this.output, key("front_bay_nvme"));

        // ---------------------------------------------------------------------
        // 13. All 17 Rack Infrastructure Modules
        // ---------------------------------------------------------------------
        Item[] fabrics = {
                ModItems.SWITCH_FABRIC_T1.get(), ModItems.SWITCH_FABRIC_T2.get(), ModItems.SWITCH_FABRIC_T3.get(),
                ModItems.SWITCH_FABRIC_T4.get(), ModItems.SWITCH_FABRIC_T5.get(), ModItems.SWITCH_FABRIC_T6.get()
        };
        Item[] switchesA = {
                ModItems.SWITCH_A_T1.get(), ModItems.SWITCH_A_T2.get(), ModItems.SWITCH_A_T3.get(),
                ModItems.SWITCH_A_T4.get(), ModItems.SWITCH_A_T5.get(), ModItems.SWITCH_A_T6.get()
        };
        Item[] switchesB = {
                ModItems.SWITCH_B_T1.get(), ModItems.SWITCH_B_T2.get(), ModItems.SWITCH_B_T3.get(),
                ModItems.SWITCH_B_T4.get(), ModItems.SWITCH_B_T5.get(), ModItems.SWITCH_B_T6.get()
        };
        for (int i = 0; i < 6; i++) {
            int tier = i + 1;
            String unlockKey = (tier <= 2) ? M_WAFER : (tier <= 4 ? M_PROC2 : M_OPTIC);
            ItemLike unlock = (tier <= 2) ? ModItems.SILICON_WAFER.get() : (tier <= 4 ? ModItems.PROCESSOR_T2.get() : ModItems.OPTIC_DIE.get());
            shaped(RecipeCategory.MISC, switchesA[i])
                    .pattern("IGI")
                    .pattern("CFC")
                    .pattern("ISI")
                    .define('I', Items.IRON_INGOT)
                    .define('G', ModItems.COPPER_TRACE.get())
                    .define('C', ModItems.NETWORK_CABLE.get())
                    .define('F', fabrics[i])
                    .define('S', ModItems.CERAMIC_SUBSTRATE.get())
                    .unlockedBy(unlockKey, has(unlock))
                    .save(this.output, key("switch_a_t" + tier));

            shaped(RecipeCategory.MISC, switchesB[i])
                    .pattern("OGO")
                    .pattern("CFC")
                    .pattern("ISI")
                    .define('O', Items.GOLD_INGOT)
                    .define('G', ModItems.GOLD_TRACE.get())
                    .define('C', ModItems.NETWORK_CABLE.get())
                    .define('F', fabrics[i])
                    .define('I', Items.IRON_INGOT)
                    .define('S', ModItems.GRAPHITE_HEATSPREADER.get())
                    .unlockedBy(unlockKey, has(unlock))
                    .save(this.output, key("switch_b_t" + tier));
        }

        shaped(RecipeCategory.MISC, ModItems.ROUTER_MODULE.get())
                .pattern("IFI")
                .pattern("RPR")
                .pattern("ICI")
                .define('I', Items.IRON_INGOT)
                .define('F', ModItems.SWITCH_FABRIC_T2.get())
                .define('R', Items.COMPARATOR)
                .define('P', ModItems.PROCESSOR_T2.get())
                .define('C', ModItems.GOLD_TRACE.get())
                .unlockedBy(M_PROC2, has(ModItems.PROCESSOR_T2.get()))
                .save(this.output, key("router_module"));

        shaped(RecipeCategory.MISC, ModItems.RACK_TERMINAL.get())
                .pattern(" T ")
                .pattern("CUC")
                .pattern("I I")
                .define('T', ModItems.TERMINAL.get())
                .define('U', ModItems.CHASSIS_1U.get())
                .define('C', ModItems.COPPER_TRACE.get())
                .define('I', net.neoforged.neoforge.common.Tags.Items.INGOTS_IRON)
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("rack_terminal"));

        shaped(RecipeCategory.MISC, ModItems.COOLING_MODULE_2U.get())
                .pattern("IBI")
                .pattern("GTH")
                .pattern("IBI")
                .define('I', Items.IRON_INGOT)
                .define('B', Items.IRON_BARS)
                .define('G', ModItems.GRAPHITE_HEATSPREADER.get())
                .define('T', ModItems.THERMAL_COMPOUND.get())
                .define('H', ModItems.COPPER_TRACE.get())
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("cooling_module_2u"));

        shaped(RecipeCategory.MISC, ModItems.POWER_MODULE_2U.get())
                .pattern("IRI")
                .pattern("CPC")
                .pattern("IRI")
                .define('I', Items.IRON_INGOT)
                .define('R', Items.REDSTONE_BLOCK)
                .define('C', ModItems.COPPER_TRACE.get())
                .define('P', ModItems.PROCESSOR_T1.get())
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key("power_module_2u"));

        shaped(RecipeCategory.MISC, ModItems.POWER_MODULE_4U.get())
                .pattern("IGI")
                .pattern("MPM")
                .pattern("IGI")
                .define('I', Items.IRON_INGOT)
                .define('G', ModItems.GOLD_TRACE.get())
                .define('M', ModItems.POWER_MODULE_2U.get())
                .define('P', ModItems.PROCESSOR_T3.get())
                .unlockedBy(M_PROC2, has(ModItems.PROCESSOR_T2.get()))
                .save(this.output, key("power_module_4u"));

        shaped(RecipeCategory.MISC, ModItems.POWER_MODULE_8U.get())
                .pattern("ONO")
                .pattern("MPM")
                .pattern("ONO")
                .define('O', ModItems.OPTIC_BUS.get())
                .define('N', Items.NETHERITE_SCRAP)
                .define('M', ModItems.POWER_MODULE_4U.get())
                .define('P', ModItems.PROCESSOR_T5.get())
                .unlockedBy(M_INTERPOSER, has(ModItems.INTERPOSER_3D.get()))
                .save(this.output, key("power_module_8u"));

        shaped(RecipeCategory.MISC, ModItems.POWER_MODULE_16U.get())
                .pattern("OPI")
                .pattern("MGM")
                .pattern("IPO")
                .define('O', ModItems.OPTIC_BUS.get())
                .define('P', ModItems.PROCESSOR_T6.get())
                .define('I', ModItems.INTERPOSER_3D.get())
                .define('M', ModItems.POWER_MODULE_8U.get())
                .define('G', ModItems.GRAPHITE_HEATSPREADER.get())
                .unlockedBy(M_INTERPOSER, has(ModItems.INTERPOSER_3D.get()))
                .save(this.output, key("power_module_16u"));

        // ---------------------------------------------------------------------
        // 14. Peripherals & Upgrades (8 recipes)
        // ---------------------------------------------------------------------
        shaped(RecipeCategory.TOOLS, ModItems.NETWORK_TABLET.get())
                .pattern("GCG")
                .pattern("PWF")
                .pattern("IEI")
                .define('G', Items.GLASS_PANE)
                .define('C', ModItems.GOLD_TRACE.get())
                .define('P', ModItems.PROCESSOR_T2.get())
                .define('W', ModItems.SILICON_WAFER.get())
                .define('F', ModItems.SWITCH_FABRIC_T2.get())
                .define('I', Items.IRON_INGOT)
                .define('E', Items.ENDER_PEARL)
                .unlockedBy(M_PROC2, has(ModItems.PROCESSOR_T2.get()))
                .save(this.output, key("network_tablet"));

        shaped(RecipeCategory.MISC, ModItems.AP_TRANSCEIVER_T2.get())
                .pattern(" E ")
                .pattern("GFS")
                .pattern(" C ")
                .define('E', Items.ENDER_PEARL)
                .define('G', ModItems.GOLD_TRACE.get())
                .define('F', ModItems.SWITCH_FABRIC_T2.get())
                .define('S', ModItems.CERAMIC_SUBSTRATE.get())
                .define('C', ModItems.COPPER_TRACE.get())
                .unlockedBy(M_PROC2, has(ModItems.PROCESSOR_T2.get()))
                .save(this.output, key("ap_transceiver_t2"));

        shaped(RecipeCategory.MISC, ModItems.AP_TRANSCEIVER_T3.get())
                .pattern(" Y ")
                .pattern("TFT")
                .pattern(" O ")
                .define('Y', Items.ENDER_EYE)
                .define('T', ModItems.AP_TRANSCEIVER_T2.get())
                .define('F', ModItems.SWITCH_FABRIC_T3.get())
                .define('O', ModItems.PIEZO_OSCILLATOR.get())
                .unlockedBy(M_COMPUTE, has(ModItems.COMPUTE_DIE.get()))
                .save(this.output, key("ap_transceiver_t3"));

        shaped(RecipeCategory.MISC, ModItems.AP_TRANSCEIVER_T4.get())
                .pattern(" S ")
                .pattern("TFT")
                .pattern(" B ")
                .define('S', Items.NETHER_STAR)
                .define('T', ModItems.AP_TRANSCEIVER_T3.get())
                .define('F', ModItems.SWITCH_FABRIC_T4.get())
                .define('B', ModItems.OPTIC_BUS.get())
                .unlockedBy(M_OPTIC, has(ModItems.OPTIC_DIE.get()))
                .save(this.output, key("ap_transceiver_t4"));

        extractorCoreRecipe("extractor_core_t3", ModItems.PROCESSOR_T3.get(), ModItems.LIQUID_MONOSILICON_BUCKET.get(), M_PROC2, ModItems.PROCESSOR_T2.get());
        extractorCoreRecipe("extractor_core_t4", ModItems.PROCESSOR_T4.get(), ModItems.DOPED_PHOTONIC_FLUID_BUCKET.get(), M_COMPUTE, ModItems.COMPUTE_DIE.get());
        extractorCoreRecipe("extractor_core_t5", ModItems.PROCESSOR_T5.get(), ModItems.DIELECTRIC_COOLANT_BUCKET.get(), M_OPTIC, ModItems.OPTIC_DIE.get());
        extractorCoreRecipe("extractor_core_t6", ModItems.PROCESSOR_T6.get(), ModItems.INTERPOSER_3D.get(), M_INTERPOSER, ModItems.INTERPOSER_3D.get());

        // ---------------------------------------------------------------------
        // Cosmetic Server Front Bezels (5 recipes)
        // ---------------------------------------------------------------------
        bezelRecipe("bezel_proline", Items.GREEN_DYE, Items.IRON_BARS);
        bezelRecipe("bezel_poweredge", Items.LIGHT_GRAY_DYE, Items.IRON_BARS);
        bezelRecipe("bezel_thinksys", Items.RED_DYE, Items.IRON_BARS);
        bezelRecipe("bezel_obsidian_mesh", Items.BLACK_DYE, Items.IRON_BARS);

        shaped(RecipeCategory.MISC, ModItems.BEZEL_UNIFI_ALU.get())
                .pattern("IDI")
                .pattern("III")
                .define('I', net.neoforged.neoforge.common.Tags.Items.INGOTS_IRON)
                .define('D', Items.WHITE_DYE)
                .unlockedBy("has_iron_ingot", has(net.neoforged.neoforge.common.Tags.Items.INGOTS_IRON))
                .save(this.output, key("bezel_unifi_alu"));

        bezelRecipe("bezel_supermicro", Items.BLUE_DYE, Items.IRON_BARS);
        bezelRecipe("bezel_cisco_ucs", Items.CYAN_DYE, Items.IRON_BARS);
        bezelRecipe("bezel_fujitsu_primergy", Items.RED_DYE, Items.COPPER_INGOT);
        bezelRecipe("bezel_ibm_power", Items.LIGHT_BLUE_DYE, Items.IRON_BARS);
        bezelRecipe("bezel_apple_xserve", Items.WHITE_DYE, Items.GLASS_PANE);

        // Active Cooling Tower (9 exact slots: 2x graphite_heatspreader, 2x cooling_module_2u,
        // 2x piezo_oscillator, 1x cooling_tower, 1x processor_t3, 1x optic_bus)
        shaped(RecipeCategory.MISC, ModItems.ACTIVE_COOLING_TOWER.get())
                .pattern("GCG")
                .pattern("PTP")
                .pattern("3OC")
                .define('G', ModItems.GRAPHITE_HEATSPREADER.get())
                .define('C', ModItems.COOLING_MODULE_2U.get())
                .define('P', ModItems.PIEZO_OSCILLATOR.get())
                .define('T', ModItems.COOLING_TOWER.get())
                .define('3', ModItems.PROCESSOR_T3.get())
                .define('O', ModItems.OPTIC_BUS.get())
                .unlockedBy("has_cooling_tower", has(ModItems.COOLING_TOWER.get()))
                .save(this.output, key("active_cooling_tower"));
    }

    private void bezelRecipe(String name, ItemLike dye, ItemLike bars) {
        shaped(RecipeCategory.MISC, itemByName(name))
                .pattern("IDI")
                .pattern("IBI")
                .define('I', net.neoforged.neoforge.common.Tags.Items.INGOTS_IRON)
                .define('D', dye)
                .define('B', bars)
                .unlockedBy("has_iron_ingot", has(net.neoforged.neoforge.common.Tags.Items.INGOTS_IRON))
                .save(this.output, key(name));
    }

    private void dieMask(String name, ItemLike center) {
        shaped(RecipeCategory.MISC, itemByName(name))
                .pattern("IRI")
                .pattern("SCS")
                .pattern("IRI")
                .define('I', Items.IRON_INGOT)
                .define('R', ModItems.CERAMIC_SUBSTRATE.get())
                .define('S', ModItems.SILICON_WAFER.get())
                .define('C', center)
                .unlockedBy(M_WAFER, has(ModItems.SILICON_WAFER.get()))
                .save(this.output, key(name));
    }

    private void tier4to1(String name, ItemLike prev, ItemLike catalyst, ItemLike accent, ItemLike result, String unlockKey, ItemLike unlock) {
        shaped(RecipeCategory.MISC, result)
                .pattern("PCP")
                .pattern("CAC")
                .pattern("PCP")
                .define('P', prev)
                .define('C', catalyst)
                .define('A', accent)
                .unlockedBy(unlockKey, has(unlock))
                .save(this.output, key(name));
    }

    private void boardRecipe(String name, ItemLike proc, ItemLike trace, ItemLike accent, ItemLike base, String unlockKey, ItemLike unlock) {
        shaped(RecipeCategory.MISC, itemByName(name))
                .pattern("TAT")
                .pattern("BPB")
                .pattern("TTT")
                .define('T', trace)
                .define('A', accent)
                .define('B', base)
                .define('P', proc)
                .unlockedBy(unlockKey, has(unlock))
                .save(this.output, key(name));
    }

    private void cpuRecipe(String name, ItemLike proc, ItemLike trace, ItemLike accentA, ItemLike accentB, String unlockKey, ItemLike unlock) {
        shaped(RecipeCategory.MISC, itemByName(name))
                .pattern(" A ")
                .pattern("TPT")
                .pattern(" B ")
                .define('A', accentA)
                .define('T', trace)
                .define('P', proc)
                .define('B', accentB)
                .unlockedBy(unlockKey, has(unlock))
                .save(this.output, key(name));
    }

    private void ramRecipe(String name, ItemLike cell, ItemLike trace, String unlockKey, ItemLike unlock) {
        shaped(RecipeCategory.MISC, itemByName(name))
                .pattern("C C")
                .pattern("TTT")
                .define('C', cell)
                .define('T', trace)
                .unlockedBy(unlockKey, has(unlock))
                .save(this.output, key(name));
    }

    private void gpuRecipe(String name, ItemLike proc, ItemLike trace, ItemLike dieOrGem, ItemLike cooler, String unlockKey, ItemLike unlock) {
        shaped(RecipeCategory.MISC, itemByName(name))
                .pattern("CKC")
                .pattern("DPD")
                .pattern("ITI")
                .define('C', ModItems.CERAMIC_SUBSTRATE.get())
                .define('K', cooler)
                .define('D', dieOrGem)
                .define('P', proc)
                .define('I', Items.IRON_INGOT)
                .define('T', trace)
                .unlockedBy(unlockKey, has(unlock))
                .save(this.output, key(name));
    }

    private void sxmUpgrade(String name, ItemLike baseGpu, ItemLike interconnect, ItemLike coolantOrDie, String unlockKey, ItemLike unlock) {
        shaped(RecipeCategory.MISC, itemByName(name))
                .pattern("ICI")
                .pattern(" G ")
                .pattern("BDB")
                .define('I', interconnect)
                .define('C', coolantOrDie)
                .define('G', baseGpu)
                .define('B', ModItems.GRAPHITE_HEATSPREADER.get())
                .define('D', ModItems.GOLD_TRACE.get())
                .unlockedBy(unlockKey, has(unlock))
                .save(this.output, key(name));
    }

    private void cardRecipe(String name, ItemLike coreA, ItemLike coreB, String unlockKey, ItemLike unlock) {
        shaped(RecipeCategory.MISC, itemByName(name))
                .pattern(" S ")
                .pattern("APB")
                .pattern(" G ")
                .define('S', ModItems.CERAMIC_SUBSTRATE.get())
                .define('A', coreA)
                .define('P', ModItems.COPPER_TRACE.get())
                .define('B', coreB)
                .define('G', ModItems.GOLD_TRACE.get())
                .unlockedBy(unlockKey, has(unlock))
                .save(this.output, key(name));
    }

    private void hddRecipe(String name, ItemLike cell, boolean fluid, ItemLike result, String unlockKey, ItemLike unlock) {
        if (fluid) {
            shaped(RecipeCategory.MISC, result)
                    .pattern("IGI")
                    .pattern("SCS")
                    .pattern("ITI")
                    .define('I', Items.IRON_INGOT)
                    .define('G', Items.GLASS)
                    .define('S', ModItems.CERAMIC_SUBSTRATE.get())
                    .define('C', cell)
                    .define('T', ModItems.COPPER_TRACE.get())
                    .unlockedBy(unlockKey, has(unlock))
                    .save(this.output, key(name));
        } else {
            shaped(RecipeCategory.MISC, result)
                    .pattern("III")
                    .pattern("SCS")
                    .pattern("ITI")
                    .define('I', Items.IRON_INGOT)
                    .define('S', ModItems.CERAMIC_SUBSTRATE.get())
                    .define('C', cell)
                    .define('T', ModItems.COPPER_TRACE.get())
                    .unlockedBy(unlockKey, has(unlock))
                    .save(this.output, key(name));
        }
    }

    private void sataSsdRecipe(String name, ItemLike cell, boolean fluid, ItemLike result, String unlockKey, ItemLike unlock) {
        if (fluid) {
            shaped(RecipeCategory.MISC, result)
                    .pattern("GMG")
                    .pattern("SCS")
                    .pattern("STS")
                    .define('G', Items.GLASS)
                    .define('M', ModItems.MEMORY_DIE.get())
                    .define('S', ModItems.CERAMIC_SUBSTRATE.get())
                    .define('C', cell)
                    .define('T', ModItems.COPPER_TRACE.get())
                    .unlockedBy(unlockKey, has(unlock))
                    .save(this.output, key(name));
        } else {
            shaped(RecipeCategory.MISC, result)
                    .pattern("SMS")
                    .pattern("ICI")
                    .pattern("STS")
                    .define('S', ModItems.CERAMIC_SUBSTRATE.get())
                    .define('M', ModItems.MEMORY_DIE.get())
                    .define('I', Items.IRON_INGOT)
                    .define('C', cell)
                    .define('T', ModItems.COPPER_TRACE.get())
                    .unlockedBy(unlockKey, has(unlock))
                    .save(this.output, key(name));
        }
    }

    private void sasSsdRecipe(String name, ItemLike cell, ItemLike processor, boolean fluid, ItemLike result, String unlockKey, ItemLike unlock) {
        if (fluid) {
            shaped(RecipeCategory.MISC, result)
                    .pattern("GPG")
                    .pattern("BCB")
                    .pattern("SGS")
                    .define('G', ModItems.GOLD_TRACE.get())
                    .define('P', processor)
                    .define('B', Items.GLASS)
                    .define('C', cell)
                    .define('S', ModItems.CERAMIC_SUBSTRATE.get())
                    .unlockedBy(unlockKey, has(unlock))
                    .save(this.output, key(name));
        } else {
            shaped(RecipeCategory.MISC, result)
                    .pattern("GPG")
                    .pattern("ICI")
                    .pattern("SGS")
                    .define('G', ModItems.GOLD_TRACE.get())
                    .define('P', processor)
                    .define('I', Items.IRON_INGOT)
                    .define('C', cell)
                    .define('S', ModItems.CERAMIC_SUBSTRATE.get())
                    .unlockedBy(unlockKey, has(unlock))
                    .save(this.output, key(name));
        }
    }

    private void nvmeRecipe(String name, ItemLike cell, boolean fluid, ItemLike result, String unlockKey, ItemLike unlock) {
        if (fluid) {
            shaped(RecipeCategory.MISC, result)
                    .pattern("OAO")
                    .pattern("BCB")
                    .pattern("GOG")
                    .define('O', ModItems.OPTIC_BUS.get())
                    .define('A', ModItems.INTERPOSER_3D.get())
                    .define('B', Items.GLASS)
                    .define('C', cell)
                    .define('G', ModItems.GOLD_TRACE.get())
                    .unlockedBy(unlockKey, has(unlock))
                    .save(this.output, key(name));
        } else {
            shaped(RecipeCategory.MISC, result)
                    .pattern("OAO")
                    .pattern("HCH")
                    .pattern("GOG")
                    .define('O', ModItems.OPTIC_BUS.get())
                    .define('A', ModItems.INTERPOSER_3D.get())
                    .define('H', ModItems.GRAPHITE_HEATSPREADER.get())
                    .define('C', cell)
                    .define('G', ModItems.GOLD_TRACE.get())
                    .unlockedBy(unlockKey, has(unlock))
                    .save(this.output, key(name));
        }
    }

    private void extractorCoreRecipe(String name, ItemLike proc, ItemLike catalyst, String unlockKey, ItemLike unlock) {
        shaped(RecipeCategory.MISC, itemByName(name))
                .pattern("IGI")
                .pattern("CPC")
                .pattern("IBI")
                .define('I', Items.IRON_INGOT)
                .define('G', ModItems.GRAPHITE_HEATSPREADER.get())
                .define('C', catalyst)
                .define('P', proc)
                .define('B', ModItems.OPTIC_BUS.get())
                .unlockedBy(unlockKey, has(unlock))
                .save(this.output, key(name));
    }

    private static Item hddItemDrive(int tier) {
        return switch (tier) {
            case 1 -> ModItems.HDD_ITEM_T1.get();
            case 2 -> ModItems.HDD_ITEM_T2.get();
            case 3 -> ModItems.HDD_ITEM_T3.get();
            case 4 -> ModItems.HDD_ITEM_T4.get();
            case 5 -> ModItems.HDD_ITEM_T5.get();
            case 6 -> ModItems.HDD_ITEM_T6.get();
            default -> throw new IllegalArgumentException("tier: " + tier);
        };
    }

    private static Item hddFluidDrive(int tier) {
        return switch (tier) {
            case 1 -> ModItems.HDD_FLUID_T1.get();
            case 2 -> ModItems.HDD_FLUID_T2.get();
            case 3 -> ModItems.HDD_FLUID_T3.get();
            case 4 -> ModItems.HDD_FLUID_T4.get();
            case 5 -> ModItems.HDD_FLUID_T5.get();
            case 6 -> ModItems.HDD_FLUID_T6.get();
            default -> throw new IllegalArgumentException("tier: " + tier);
        };
    }

    private static Item sataSsdItemDrive(int tier) {
        return switch (tier) {
            case 1 -> ModItems.SATA_SSD_ITEM_T1.get();
            case 2 -> ModItems.SATA_SSD_ITEM_T2.get();
            case 3 -> ModItems.SATA_SSD_ITEM_T3.get();
            default -> throw new IllegalArgumentException("tier: " + tier);
        };
    }

    private static Item sataSsdFluidDrive(int tier) {
        return switch (tier) {
            case 1 -> ModItems.SATA_SSD_FLUID_T1.get();
            case 2 -> ModItems.SATA_SSD_FLUID_T2.get();
            case 3 -> ModItems.SATA_SSD_FLUID_T3.get();
            default -> throw new IllegalArgumentException("tier: " + tier);
        };
    }

    private static Item sasSsdItemDrive(int tier) {
        return switch (tier) {
            case 1 -> ModItems.SAS_SSD_ITEM_T1.get();
            case 2 -> ModItems.SAS_SSD_ITEM_T2.get();
            case 3 -> ModItems.SAS_SSD_ITEM_T3.get();
            default -> throw new IllegalArgumentException("tier: " + tier);
        };
    }

    private static Item sasSsdFluidDrive(int tier) {
        return switch (tier) {
            case 1 -> ModItems.SAS_SSD_FLUID_T1.get();
            case 2 -> ModItems.SAS_SSD_FLUID_T2.get();
            case 3 -> ModItems.SAS_SSD_FLUID_T3.get();
            default -> throw new IllegalArgumentException("tier: " + tier);
        };
    }

    private static Item nvmeItemDrive(int tier) {
        return switch (tier) {
            case 1 -> ModItems.NVME_ITEM_T1.get();
            case 2 -> ModItems.NVME_ITEM_T2.get();
            case 3 -> ModItems.NVME_ITEM_T3.get();
            default -> throw new IllegalArgumentException("tier: " + tier);
        };
    }

    private static Item nvmeFluidDrive(int tier) {
        return switch (tier) {
            case 1 -> ModItems.NVME_FLUID_T1.get();
            case 2 -> ModItems.NVME_FLUID_T2.get();
            case 3 -> ModItems.NVME_FLUID_T3.get();
            default -> throw new IllegalArgumentException("tier: " + tier);
        };
    }

    private static Item itemByName(String path) {
        return ModItems.ITEMS.getEntries().stream()
                .filter(e -> e.getId().getPath().equals(path))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Unknown item: " + path))
                .get();
    }
}
