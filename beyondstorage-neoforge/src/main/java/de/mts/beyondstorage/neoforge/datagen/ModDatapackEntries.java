package de.mts.beyondstorage.neoforge.datagen;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.data.hardware.HardwareDefinition;
import de.mts.beyondstorage.neoforge.data.research.ResearchProfileDefinition;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.worldgen.ConfigGatePlacementModifier;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistrySetBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.placement.BiomeFilter;
import net.minecraft.world.level.levelgen.placement.CountPlacement;
import net.minecraft.world.level.levelgen.placement.HeightRangePlacement;
import net.minecraft.world.level.levelgen.placement.InSquarePlacement;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.templatesystem.TagMatchTest;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.BiomeModifiers;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.List;
import java.util.Optional;

/**
 * Builds all datapack registry entries for Beyond Storage:
 * <ul>
 *     <li>{@code beyondstorage:hardware} (138 definitions)</li>
 *     <li>{@code beyondstorage:research_profiles} (7 default profiles)</li>
 *     <li>Worldgen {@link ConfiguredFeature}, {@link PlacedFeature}, and {@link BiomeModifier}</li>
 * </ul>
 */
public final class ModDatapackEntries {
    public static final ResourceKey<ConfiguredFeature<?, ?>> ORE_SILICATE_UPPER_CF =
            ResourceKey.create(Registries.CONFIGURED_FEATURE, id("ore_silicate_upper"));
    public static final ResourceKey<ConfiguredFeature<?, ?>> ORE_SILICATE_LOWER_CF =
            ResourceKey.create(Registries.CONFIGURED_FEATURE, id("ore_silicate_lower"));

    public static final ResourceKey<PlacedFeature> ORE_SILICATE_UPPER_PF =
            ResourceKey.create(Registries.PLACED_FEATURE, id("ore_silicate_upper"));
    public static final ResourceKey<PlacedFeature> ORE_SILICATE_LOWER_PF =
            ResourceKey.create(Registries.PLACED_FEATURE, id("ore_silicate_lower"));

    public static final ResourceKey<BiomeModifier> ADD_SILICATE_ORES_BM =
            ResourceKey.create(NeoForgeRegistries.Keys.BIOME_MODIFIERS, id("add_silicate_ores"));

    public static final RegistrySetBuilder BUILDER = new RegistrySetBuilder()
            .add(HardwareDefinition.HARDWARE_REGISTRY_KEY, ModDatapackEntries::bootstrapHardware)
            .add(ResearchProfileDefinition.RESEARCH_PROFILE_REGISTRY_KEY, ModDatapackEntries::bootstrapResearchProfiles)
            .add(Registries.CONFIGURED_FEATURE, ModDatapackEntries::bootstrapConfiguredFeatures)
            .add(Registries.PLACED_FEATURE, ModDatapackEntries::bootstrapPlacedFeatures)
            .add(NeoForgeRegistries.Keys.BIOME_MODIFIERS, ModDatapackEntries::bootstrapBiomeModifiers);

    private ModDatapackEntries() {
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, path);
    }

    private static Identifier mc(String path) {
        return Identifier.withDefaultNamespace(path);
    }

    private static void regHw(BootstrapContext<HardwareDefinition> ctx, HardwareDefinition def) {
        ctx.register(ResourceKey.create(HardwareDefinition.HARDWARE_REGISTRY_KEY, def.item()), def);
    }

    private static void regRp(BootstrapContext<ResearchProfileDefinition> ctx, String name, ResearchProfileDefinition def) {
        ctx.register(ResourceKey.create(ResearchProfileDefinition.RESEARCH_PROFILE_REGISTRY_KEY, id(name)), def);
    }

    private static void bootstrapHardware(BootstrapContext<HardwareDefinition> ctx) {
        // ---------------------------------------------------------------------
        // 9 Chassis
        // ---------------------------------------------------------------------
        regHw(ctx, chassis("chassis_1u", 1, 60, 1, 0, 1, "pcie_lp", Optional.empty(), List.of(), false, 1, 10, 15));
        regHw(ctx, chassis("chassis_2u", 2, 60, 2, 0, 3, "pcie_fh", Optional.empty(), List.of(), false, 1, 20, 20));
        regHw(ctx, chassis("chassis_3u", 3, 60, 3, 0, 5, "pcie_fh", Optional.empty(), List.of(), false, 2, 35, 30));
        regHw(ctx, chassis("chassis_4u", 4, 60, 4, 0, 8, "pcie_fh", Optional.empty(), List.of(), false, 4, 50, 40));
        regHw(ctx, chassis("chassis_2u_sxm", 2, 60, 0, 0, 4, "sxm2", Optional.of("sxm"), List.of(), false, 4, 30, 25));
        regHw(ctx, chassis("chassis_3u_sxm", 3, 60, 0, 0, 4, "sxm2", Optional.of("sxm"), List.of(), false, 4, 40, 35));
        regHw(ctx, chassis("chassis_4u_sxm", 4, 60, 0, 0, 8, "sxm5", Optional.of("sxm"), List.of(), false, 8, 80, 55));
        regHw(ctx, chassis("chassis_4u_blade", 4, 0, 0, 0, 4, "blade_bay", Optional.of("blade"), List.of(), false, 0, 80, 60));
        regHw(ctx, chassis("chassis_4u_storage_cluster", 4, 60, 4, 60, 3, "pcie_fh", Optional.of("storage_cluster"),
                List.of("beyondstorage:front_blank", "beyondstorage:front_fan"), true, 0, 65, 50));

        // ---------------------------------------------------------------------
        // 14 Boards (with pcie_lanes)
        // ---------------------------------------------------------------------
        HardwareDefinition.Synergy sxmSynergy = new HardwareDefinition.Synergy(2, 1.35, 1.25, 1.25);

        regHw(ctx, board("board_e1_entry", List.of("exon_g1"), 1, "ddr1", 2, 4, "pcie_lp", 1, 16, 1, Optional.empty(), HardwareDefinition.Synergy.DEFAULT, 20, 15));
        regHw(ctx, board("board_m1_entry", List.of("mbc_g1"), 1, "ddr1", 2, 4, "pcie_lp", 2, 20, 1, Optional.empty(), HardwareDefinition.Synergy.DEFAULT, 20, 15));
        regHw(ctx, board("board_e2_std", List.of("exon_g2"), 1, "ddr2", 4, 6, "pcie_lp", 2, 24, 1, Optional.empty(), HardwareDefinition.Synergy.DEFAULT, 30, 20));
        regHw(ctx, board("board_m2_std", List.of("mbc_g2"), 1, "ddr2", 4, 8, "pcie_fh", 3, 32, 2, Optional.empty(), HardwareDefinition.Synergy.DEFAULT, 35, 22));
        regHw(ctx, board("board_e3_dual", List.of("exon_g3"), 2, "ddr3", 8, 8, "pcie_fh", 3, 40, 2, Optional.empty(), HardwareDefinition.Synergy.DEFAULT, 50, 30));
        regHw(ctx, board("board_m3_dual", List.of("mbc_g3"), 2, "ddr3", 8, 8, "pcie_fh", 4, 48, 2, Optional.empty(), HardwareDefinition.Synergy.DEFAULT, 55, 32));
        regHw(ctx, board("board_e4_ent", List.of("exon_g4"), 2, "ddr4", 12, 8, "pcie_fh", 4, 64, 2, Optional.empty(), HardwareDefinition.Synergy.DEFAULT, 80, 45));
        regHw(ctx, board("board_m4_ent", List.of("mbc_g4"), 2, "ddr4", 16, 12, "pcie_fh", 6, 96, 3, Optional.empty(), HardwareDefinition.Synergy.DEFAULT, 95, 50));
        regHw(ctx, board("board_e5_hyper", List.of("exon_g5"), 2, "ddr5", 16, 12, "pcie_fh", 5, 80, 3, Optional.empty(), HardwareDefinition.Synergy.DEFAULT, 120, 60));
        regHw(ctx, board("board_m5_hyper", List.of("mbc_g5"), 2, "ddr5", 24, 12, "pcie_fh", 8, 128, 3, Optional.empty(), HardwareDefinition.Synergy.DEFAULT, 140, 70));
        regHw(ctx, board("board_sxm2_quad", List.of("exon_g4", "mbc_g4"), 1, "ddr4", 4, 0, "sxm2", 4, 64, 2, Optional.of("sxm"), sxmSynergy, 110, 60));
        regHw(ctx, board("board_sxm5_octa", List.of("exon_g5", "mbc_g5"), 2, "ddr5", 8, 0, "sxm5", 8, 128, 4, Optional.of("sxm"), sxmSynergy, 180, 90));
        regHw(ctx, board("board_blade_backplane", List.of(), 0, "none", 0, 0, "blade_bay", 4, 128, 4, Optional.of("blade"), HardwareDefinition.Synergy.DEFAULT, 120, 60));
        regHw(ctx, new HardwareDefinition(
                id("board_storage_backplane"), "board",
                new HardwareDefinition.Compatibility(
                        4, Optional.of("storage_cluster"), Optional.empty(), Optional.empty(),
                        List.of("exon_g3", "mbc_g3", "exon_g4", "mbc_g4", "exon_g5", "mbc_g5"),
                        Optional.empty(), Optional.of("pcie_fh"), 1, 0, 0, 0, false,
                        List.of("ddr4", "ddr5"), List.of(), Optional.empty(), Optional.empty(), false
                ),
                new HardwareDefinition.Slots(1, 4, 3, 0, 0, 0, 48, 0, 0, 0, 0, 0, 12),
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, 75, 40, 40, 0, 0)
        ));

        // ---------------------------------------------------------------------
        // 5 Front Modules
        // ---------------------------------------------------------------------
        regHw(ctx, frontModule("front_blank", 0, 0, 0, 0, 0, 0));
        regHw(ctx, frontModule("front_fan", 0, 0, 0, 15, 0, 45));
        regHw(ctx, frontModule("front_bay_lff", 4, 0, 0, 5, 2, 0));
        regHw(ctx, frontModule("front_bay_sff", 0, 8, 0, 8, 4, 0));
        regHw(ctx, frontModule("front_bay_nvme", 0, 0, 8, 15, 8, 0));

        // ---------------------------------------------------------------------
        // 2 Blade Nodes (32 lanes each -> 4 blades = 128 lanes)
        // ---------------------------------------------------------------------
        regHw(ctx, blade("blade_node_e5", "exon_g5", 2, "ddr5", 8, 20, 15, 15));
        regHw(ctx, blade("blade_node_m5", "mbc_g5", 2, "ddr5", 8, 20, 15, 15));

        // ---------------------------------------------------------------------
        // 20 CPUs
        // ---------------------------------------------------------------------
        regHw(ctx, cpu("cpu_exon_5160", "exon_g1", 2, 3000, false, 60, 15, 35));
        regHw(ctx, cpu("cpu_mbc_optra_2356", "mbc_g1", 4, 2300, false, 75, 20, 45));
        regHw(ctx, cpu("cpu_exon_x5460", "exon_g2", 4, 3200, false, 120, 25, 60));
        regHw(ctx, cpu("cpu_exon_e3_1290", "exon_g2", 4, 4000, true, 110, 20, 55));
        regHw(ctx, cpu("cpu_mbc_optra_2435", "mbc_g2", 6, 2600, false, 140, 30, 70));
        regHw(ctx, cpu("cpu_exon_e5_2643_v3", "exon_g3", 6, 3700, true, 210, 30, 80));
        regHw(ctx, cpu("cpu_exon_e5_2680", "exon_g3", 8, 2700, false, 240, 35, 85));
        regHw(ctx, cpu("cpu_exon_e5_2697_v2", "exon_g3", 12, 2700, false, 320, 40, 100));
        regHw(ctx, cpu("cpu_mbc_optra_6276", "mbc_g3", 16, 2300, false, 360, 45, 110));
        regHw(ctx, cpu("cpu_mbc_epyk_72f3", "mbc_g4", 8, 4100, true, 420, 45, 115));
        regHw(ctx, cpu("cpu_exon_gold_6244", "exon_g4", 8, 4400, true, 460, 50, 125));
        regHw(ctx, cpu("cpu_exon_gold_6248r", "exon_g4", 24, 3000, false, 640, 55, 135));
        regHw(ctx, cpu("cpu_exon_plat_8280", "exon_g4", 28, 2700, false, 720, 60, 145));
        regHw(ctx, cpu("cpu_mbc_epyk_7543", "mbc_g4", 32, 2800, false, 800, 65, 155));
        regHw(ctx, cpu("cpu_mbc_epyk_7763", "mbc_g4", 64, 2500, false, 1200, 80, 190));
        regHw(ctx, cpu("cpu_mbc_epyk_4364p", "mbc_g5", 8, 5400, true, 520, 55, 140));
        regHw(ctx, cpu("cpu_mbc_epyk_9174f", "mbc_g5", 16, 4400, true, 950, 70, 170));
        regHw(ctx, cpu("cpu_exon_plat_8592", "exon_g5", 64, 2900, false, 1600, 90, 210));
        regHw(ctx, cpu("cpu_mbc_epyk_9654", "mbc_g5", 96, 3500, false, 2400, 110, 250));
        regHw(ctx, cpu("cpu_mbc_epyk_9754", "mbc_g5", 128, 2300, false, 2200, 105, 240));

        // ---------------------------------------------------------------------
        // 5 RAM Modules
        // ---------------------------------------------------------------------
        regHw(ctx, ram("ram_ddr1", "ddr1", 1_024L, 4, 2));
        regHw(ctx, ram("ram_ddr2", "ddr2", 4_096L, 8, 3));
        regHw(ctx, ram("ram_ddr3", "ddr3", 16_384L, 16, 4));
        regHw(ctx, ram("ram_ddr4", "ddr4", 65_536L, 32, 6));
        regHw(ctx, ram("ram_ddr5", "ddr5", 131_072L, 64, 8));

        // ---------------------------------------------------------------------
        // 15 GPUs (11 PCIe + 4 SXM)
        // ---------------------------------------------------------------------
        regHw(ctx, gpu("gpu_vidia_t4", "pcie_lp", 1, 8, 1, Optional.empty(), 2, 80L, 512L, 120, 10, 40));
        regHw(ctx, gpu("gpu_vidia_k80", "pcie_fh", 2, 16, 2, Optional.empty(), 4, 150L, 1_024L, 280, 20, 65));
        regHw(ctx, gpu("gpu_mbc_mi50", "pcie_fh", 2, 16, 2, Optional.empty(), 2, 420L, 2_048L, 340, 22, 75));
        regHw(ctx, gpu("gpu_vidia_p40", "pcie_fh", 2, 16, 2, Optional.empty(), 6, 280L, 2_048L, 420, 24, 85));
        regHw(ctx, gpu("gpu_mbc_mi100", "pcie_fh", 2, 16, 2, Optional.empty(), 4, 1_200L, 4_096L, 650, 28, 100));
        regHw(ctx, gpu("gpu_vidia_v100", "pcie_fh", 2, 16, 2, Optional.empty(), 8, 720L, 4_096L, 720, 30, 110));
        regHw(ctx, gpu("gpu_mbc_mi210", "pcie_fh", 2, 16, 2, Optional.empty(), 6, 3_600L, 16_384L, 1_100, 36, 135));
        regHw(ctx, gpu("gpu_vidia_a100", "pcie_fh", 2, 16, 2, Optional.empty(), 16, 1_900L, 16_384L, 1_600, 42, 160));
        regHw(ctx, gpu("gpu_vidia_h100", "pcie_fh", 2, 16, 3, Optional.empty(), 32, 4_800L, 32_768L, 2_800, 52, 210));
        regHw(ctx, gpu("gpu_mbc_mi300x", "pcie_fh", 2, 16, 3, Optional.empty(), 16, 14_400L, 65_536L, 3_200, 58, 235));
        regHw(ctx, gpu("gpu_vidia_b200", "pcie_fh", 2, 16, 3, Optional.empty(), 48, 12_800L, 131_072L, 5_200, 68, 290));
        regHw(ctx, gpu("gpu_vidia_v100_sxm2", "sxm2", 1, 16, 2, Optional.of("sxm"), 12, 1_600L, 8_192L, 900, 35, 130));
        regHw(ctx, gpu("gpu_vidia_a100_sxm", "sxm2", 1, 16, 2, Optional.of("sxm"), 24, 4_800L, 32_768L, 1_900, 48, 185));
        regHw(ctx, gpu("gpu_vidia_h100_sxm", "sxm5", 1, 16, 4, Optional.of("sxm"), 48, 16_000L, 131_072L, 3_600, 60, 250));
        regHw(ctx, gpu("gpu_vidia_b200_sxm", "sxm5", 1, 16, 4, Optional.of("sxm"), 64, 51_200L, 262_144L, 7_600, 75, 340));

        // ---------------------------------------------------------------------
        // 11 PCIe Expansion Cards (7 storage HBAs/expanders/carriers + 4 utility)
        // ---------------------------------------------------------------------
        regHw(ctx, card("card_hba_sata_8", "pcie_lp", 4, false, 0,
                new HardwareDefinition.Modifiers(0, 0, 1.0, 1.0, 1.0, 1.0, 0.0, 1.0, 1.0, 8, 0, 0, 0), 20, 10, 10));
        regHw(ctx, card("card_hba_sas_16", "pcie_lp", 8, false, 0,
                new HardwareDefinition.Modifiers(0, 0, 1.0, 1.0, 1.0, 1.0, 0.0, 1.0, 1.0, 0, 16, 0, 0), 60, 22, 22));
        regHw(ctx, card("card_hba_sas_32", "pcie_fh", 8, false, 0,
                new HardwareDefinition.Modifiers(0, 0, 1.0, 1.0, 1.0, 1.0, 0.0, 1.0, 1.0, 0, 32, 0, 0), 140, 40, 40));
        regHw(ctx, card("card_nvme_expander_8", "pcie_lp", 8, false, 0,
                new HardwareDefinition.Modifiers(0, 0, 1.0, 1.0, 1.0, 1.0, 0.0, 1.0, 1.0, 0, 0, 8, 0), 90, 28, 28));
        regHw(ctx, card("card_nvme_expander_16", "pcie_fh", 16, false, 0,
                new HardwareDefinition.Modifiers(0, 0, 1.0, 1.0, 1.0, 1.0, 0.0, 1.0, 1.0, 0, 0, 16, 0), 200, 50, 50));
        regHw(ctx, card("card_nvme_carrier_4", "pcie_fh", 8, false, 0,
                new HardwareDefinition.Modifiers(0, 0, 1.0, 1.0, 1.0, 1.0, 0.0, 1.0, 1.0, 0, 0, 0, 4), 75, 24, 24));
        regHw(ctx, card("card_nvme_carrier_8", "pcie_fh", 16, false, 0,
                new HardwareDefinition.Modifiers(0, 0, 1.0, 1.0, 1.0, 1.0, 0.0, 1.0, 1.0, 0, 0, 0, 8), 160, 48, 48));
        regHw(ctx, card("card_clock_overdrive", "pcie_lp", 4, false, 2, new HardwareDefinition.Modifiers(0, 0, 1.20, 1.30, 1.30, 1.0, 0.0, 1.0, 1.0), 80, 25, 25));
        regHw(ctx, card("card_nic_offload", "pcie_lp", 8, false, 2, new HardwareDefinition.Modifiers(0, 2048, 1.0, 1.0, 1.0, 1.0, 0.0, 1.0, 1.0), 150, 25, 25));
        regHw(ctx, card("card_eco_controller", "pcie_lp", 4, false, 1, new HardwareDefinition.Modifiers(0, 0, 1.0, 1.0, 1.0, 1.0, 0.0, 0.65, 0.65), 10, 5, 5));
        regHw(ctx, card("card_research_coproc", "pcie_lp", 8, false, 1, new HardwareDefinition.Modifiers(0, 0, 1.0, 1.0, 1.0, 1.0, 0.50, 1.0, 1.0), 250, 40, 40));

        // ---------------------------------------------------------------------
        // 30 Storage Drives (HDD T1-T6, SATA SSD T1-T3, SAS SSD T1-T3, NVMe T1-T3)
        // ---------------------------------------------------------------------
        long[] hddItemCap = {65_536L, 262_144L, 1_048_576L, 4_194_304L, 8_388_608L, 16_777_216L};
        long[] hddFluidCap = {64_000L, 256_000L, 1_024_000L, 4_096_000L, 8_192_000L, 16_384_000L};
        int[] hddBw = {8, 12, 16, 24, 32, 48};
        int[] hddIdleHu = {1, 1, 1, 2, 2, 3};
        int[] hddLoadHu = {2, 2, 3, 4, 5, 6};
        int[] hddFe = {5, 8, 12, 18, 26, 36};
        for (int i = 0; i < 6; i++) {
            int tier = i + 1;
            regHw(ctx, drive("hdd_item_t" + tier, "item", "lff", "sata", hddItemCap[i], hddBw[i], hddFe[i], hddIdleHu[i], hddLoadHu[i]));
            regHw(ctx, drive("hdd_fluid_t" + tier, "fluid", "lff", "sata", hddFluidCap[i], hddBw[i], hddFe[i], hddIdleHu[i], hddLoadHu[i]));
        }

        long[] sataSsdItemCap = {16_384L, 131_072L, 1_048_576L};
        long[] sataSsdFluidCap = {16_000L, 128_000L, 1_024_000L};
        int[] sataSsdBw = {64, 128, 256};
        int[] sataSsdIdleHu = {1, 2, 2};
        int[] sataSsdLoadHu = {2, 4, 5};
        int[] sataSsdFe = {8, 16, 30};
        for (int i = 0; i < 3; i++) {
            int tier = i + 1;
            regHw(ctx, drive("sata_ssd_item_t" + tier, "item", "sff", "sata", sataSsdItemCap[i], sataSsdBw[i], sataSsdFe[i], sataSsdIdleHu[i], sataSsdLoadHu[i]));
            regHw(ctx, drive("sata_ssd_fluid_t" + tier, "fluid", "sff", "sata", sataSsdFluidCap[i], sataSsdBw[i], sataSsdFe[i], sataSsdIdleHu[i], sataSsdLoadHu[i]));
        }

        long[] sasSsdItemCap = {65_536L, 524_288L, 2_097_152L};
        long[] sasSsdFluidCap = {64_000L, 512_000L, 2_048_000L};
        int[] sasSsdBw = {512, 1_024, 2_048};
        int[] sasSsdIdleHu = {2, 3, 4};
        int[] sasSsdLoadHu = {4, 6, 8};
        int[] sasSsdFe = {18, 36, 70};
        for (int i = 0; i < 3; i++) {
            int tier = i + 1;
            regHw(ctx, drive("sas_ssd_item_t" + tier, "item", "sff", "sas", sasSsdItemCap[i], sasSsdBw[i], sasSsdFe[i], sasSsdIdleHu[i], sasSsdLoadHu[i]));
            regHw(ctx, drive("sas_ssd_fluid_t" + tier, "fluid", "sff", "sas", sasSsdFluidCap[i], sasSsdBw[i], sasSsdFe[i], sasSsdIdleHu[i], sasSsdLoadHu[i]));
        }

        long[] nvmeItemCap = {32_768L, 262_144L, 1_048_576L};
        long[] nvmeFluidCap = {32_000L, 256_000L, 1_024_000L};
        int[] nvmeBw = {4_096, 8_192, 16_384};
        int[] nvmeIdleHu = {4, 5, 6};
        int[] nvmeLoadHu = {8, 11, 14};
        int[] nvmeFe = {32, 64, 128};
        for (int i = 0; i < 3; i++) {
            int tier = i + 1;
            regHw(ctx, drive("nvme_item_t" + tier, "item", "nvme", "nvme", nvmeItemCap[i], nvmeBw[i], nvmeFe[i], nvmeIdleHu[i], nvmeLoadHu[i]));
            regHw(ctx, drive("nvme_fluid_t" + tier, "fluid", "nvme", "nvme", nvmeFluidCap[i], nvmeBw[i], nvmeFe[i], nvmeIdleHu[i], nvmeLoadHu[i]));
        }

        // ---------------------------------------------------------------------
        // 18 Rack Infrastructure Modules
        // ---------------------------------------------------------------------
        int[] swAPorts = {12, 24, 36, 48, 64, 96};
        int[] swABw = {32, 128, 512, 2048, 8192, 32768};
        int[] swAFe = {20, 60, 180, 540, 1620, 4860};
        int[] swAHu = {15, 30, 55, 95, 155, 240};

        int[] swBPorts = {4, 6, 8, 12, 16, 24};
        int[] swBBw = {128, 512, 2048, 8192, 32768, 131072};
        int[] swBFe = {30, 90, 270, 810, 2430, 7290};
        int[] swBHu = {20, 40, 75, 130, 215, 340};

        for (int i = 0; i < 6; i++) {
            int tier = i + 1;
            regHw(ctx, networkSwitch("switch_a_t" + tier, swAPorts[i], swABw[i], swAFe[i], swAHu[i]));
            regHw(ctx, networkSwitch("switch_b_t" + tier, swBPorts[i], swBBw[i], swBFe[i], swBHu[i]));
        }
        regHw(ctx, new HardwareDefinition(
                id("router_module"), "router",
                HardwareDefinition.Compatibility.EMPTY, HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT, HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(1, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, 60, 25, 25)
        ));
        regHw(ctx, new HardwareDefinition(
                id("rack_terminal"), "rack_terminal",
                HardwareDefinition.Compatibility.EMPTY, HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT, HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(1, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, 15, 5, 5)
        ));
        regHw(ctx, new HardwareDefinition(
                id("cooling_module_2u"), "cooling",
                HardwareDefinition.Compatibility.EMPTY, HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT, HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(2, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 250, 0L, 0L, 0, 0, 40, 0, 0)
        ));
        regHw(ctx, power("power_module_2u", 2, 2_000_000L, 4_000L, 10, 20));
        regHw(ctx, power("power_module_4u", 4, 16_000_000L, 32_000L, 25, 50));
        regHw(ctx, power("power_module_8u", 8, 128_000_000L, 256_000L, 55, 110));
        regHw(ctx, power("power_module_16u", 16, 1_024_000_000L, 2_048_000L, 115, 230));
        regHw(ctx, creativePower("power_module_creative_8u", 8));

        // ---------------------------------------------------------------------
        // 7 Peripheral Upgrades (3 AP Transceivers + 4 Extractor Cores)
        // ---------------------------------------------------------------------
        regHw(ctx, transceiver("ap_transceiver_t2", 8, 120));
        regHw(ctx, transceiver("ap_transceiver_t3", 16, 360));
        regHw(ctx, transceiver("ap_transceiver_t4", 32, 1_080));

        regHw(ctx, extractorCore("extractor_core_t3", 200, 40));
        regHw(ctx, extractorCore("extractor_core_t4", 800, 160));
        regHw(ctx, extractorCore("extractor_core_t5", 3_200, 640));
        regHw(ctx, extractorCore("extractor_core_t6", 12_800, 2_560));

        // ---------------------------------------------------------------------
        // Expanded Hardware Catalog Definitions (all SKUs with hardwareDef)
        // ---------------------------------------------------------------------
        for (de.mts.beyondstorage.neoforge.catalog.CatalogSkuSpec sku
                : de.mts.beyondstorage.neoforge.catalog.MasterHardwareCatalog.allSkus()) {
            HardwareDefinition effective =
                    de.mts.beyondstorage.neoforge.catalog.MasterHardwareCatalog.buildEffectiveHardwareDef(sku);
            if (effective != null) {
                regHw(ctx, effective);
            }
        }
    }

    private static void bootstrapResearchProfiles(BootstrapContext<ResearchProfileDefinition> ctx) {
        regRp(ctx, "crafting_table", new ResearchProfileDefinition(
                Optional.of(mc("crafting_table")), Optional.of(mc("crafting")), Optional.empty(),
                true, 1, "A", 1, 5_000L, 0L, 0L, 2_048L, 1.5, 1.00, List.of(), Optional.empty()
        ));
        regRp(ctx, "stonecutter", new ResearchProfileDefinition(
                Optional.of(mc("stonecutter")), Optional.of(mc("stonecutting")), Optional.empty(),
                true, 1, "A", 1, 5_000L, 0L, 0L, 2_048L, 1.5, 1.00, List.of(), Optional.empty()
        ));
        regRp(ctx, "furnace", new ResearchProfileDefinition(
                Optional.of(mc("furnace")), Optional.of(mc("smelting")), Optional.empty(),
                true, 2, "A", 2, 25_000L, 4_500L, 80L, 4_096L, 2.0, 1.35, List.of(), Optional.empty()
        ));
        regRp(ctx, "blast_furnace", new ResearchProfileDefinition(
                Optional.of(mc("blast_furnace")), Optional.of(mc("blasting")), Optional.empty(),
                true, 2, "A", 2, 25_000L, 4_500L, 80L, 4_096L, 2.0, 1.35, List.of(), Optional.empty()
        ));
        regRp(ctx, "smoker", new ResearchProfileDefinition(
                Optional.of(mc("smoker")), Optional.of(mc("smoking")), Optional.empty(),
                true, 2, "A", 2, 25_000L, 4_500L, 80L, 4_096L, 2.0, 1.35, List.of(), Optional.empty()
        ));
        regRp(ctx, "wafer_press", new ResearchProfileDefinition(
                Optional.of(id("wafer_press")), Optional.of(id("wafer_pressing")), Optional.empty(),
                true, 2, "B", 3, 120_000L, 18_000L, 250L, 16_384L, 2.5, 1.65,
                List.of(id("die_mask_logic"), id("die_mask_memory"), id("die_mask_compute"), id("die_mask_optic")),
                Optional.empty()
        ));
        regRp(ctx, "condensate_extractor", new ResearchProfileDefinition(
                Optional.of(id("condensate_extractor")), Optional.empty(), Optional.empty(),
                true, 2, "B", 4, 240_000L, 24_000L, 500L, 32_768L, 3.0, 1.85,
                List.of(), Optional.empty()
        ));
    }

    private static void bootstrapConfiguredFeatures(BootstrapContext<ConfiguredFeature<?, ?>> ctx) {
        TagMatchTest stoneReplaceable = new TagMatchTest(BlockTags.STONE_ORE_REPLACEABLES);
        TagMatchTest deepslateReplaceable = new TagMatchTest(BlockTags.DEEPSLATE_ORE_REPLACEABLES);

        ctx.register(ORE_SILICATE_UPPER_CF, new ConfiguredFeature<>(
                Feature.ORE,
                new OreConfiguration(
                        List.of(OreConfiguration.target(stoneReplaceable, ModBlocks.SILICATE_ORE.get().defaultBlockState())),
                        7,
                        0.0f
                )
        ));
        ctx.register(ORE_SILICATE_LOWER_CF, new ConfiguredFeature<>(
                Feature.ORE,
                new OreConfiguration(
                        List.of(
                                OreConfiguration.target(stoneReplaceable, ModBlocks.SILICATE_ORE.get().defaultBlockState()),
                                OreConfiguration.target(deepslateReplaceable, ModBlocks.DEEPSLATE_SILICATE_ORE.get().defaultBlockState())
                        ),
                        9,
                        0.0f
                )
        ));
    }

    private static void bootstrapPlacedFeatures(BootstrapContext<PlacedFeature> ctx) {
        HolderGetter<ConfiguredFeature<?, ?>> cfLookup = ctx.lookup(Registries.CONFIGURED_FEATURE);

        ctx.register(ORE_SILICATE_UPPER_PF, new PlacedFeature(
                cfLookup.getOrThrow(ORE_SILICATE_UPPER_CF),
                List.of(
                        new ConfigGatePlacementModifier("enable_silicate_ore"),
                        CountPlacement.of(6),
                        InSquarePlacement.spread(),
                        HeightRangePlacement.triangle(VerticalAnchor.absolute(16), VerticalAnchor.absolute(80)),
                        BiomeFilter.biome()
                )
        ));
        ctx.register(ORE_SILICATE_LOWER_PF, new PlacedFeature(
                cfLookup.getOrThrow(ORE_SILICATE_LOWER_CF),
                List.of(
                        new ConfigGatePlacementModifier("enable_silicate_ore"),
                        CountPlacement.of(8),
                        InSquarePlacement.spread(),
                        HeightRangePlacement.triangle(VerticalAnchor.absolute(-32), VerticalAnchor.absolute(32)),
                        BiomeFilter.biome()
                )
        ));
    }

    private static void bootstrapBiomeModifiers(BootstrapContext<BiomeModifier> ctx) {
        HolderGetter<Biome> biomes = ctx.lookup(Registries.BIOME);
        HolderGetter<PlacedFeature> placed = ctx.lookup(Registries.PLACED_FEATURE);

        ctx.register(ADD_SILICATE_ORES_BM, new BiomeModifiers.AddFeaturesBiomeModifier(
                biomes.getOrThrow(BiomeTags.IS_OVERWORLD),
                HolderSet.direct(
                        placed.getOrThrow(ORE_SILICATE_UPPER_PF),
                        placed.getOrThrow(ORE_SILICATE_LOWER_PF)
                ),
                GenerationStep.Decoration.UNDERGROUND_ORES
        ));
    }

    // -------------------------------------------------------------------------
    // Compact builder helpers
    // -------------------------------------------------------------------------
    private static HardwareDefinition chassis(
            String name, int heightU, int maxBays, int frontSlots, int internalSataSasBays,
            int maxExp, String slotType, Optional<String> chassisTag, List<String> allowedFrontModules,
            boolean pulloutCapable, int maxGpus, int fe, int idleHu
    ) {
        return new HardwareDefinition(
                id(name), "chassis",
                new HardwareDefinition.Compatibility(1, Optional.empty(), chassisTag, Optional.empty(), List.of(),
                        Optional.empty(), Optional.of(slotType), 1, 0, maxGpus, 0, false,
                        List.of(), allowedFrontModules, Optional.empty(), Optional.empty(), pulloutCapable),
                new HardwareDefinition.Slots(0, 0, 0, 0, maxBays, maxExp, 0, frontSlots, internalSataSasBays, 0, 0, 0, 0),
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(heightU, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, idleHu, idleHu)
        );
    }

    private static HardwareDefinition frontModule(
            String name, int lffBays, int sffBays, int nvmeBays, int fe, int idleHu, int fanCoolingHu
    ) {
        return new HardwareDefinition(
                id(name), "front_module",
                HardwareDefinition.Compatibility.EMPTY,
                new HardwareDefinition.Slots(0, 0, 0, 0, 0, 0, 0, 0, 0, lffBays, sffBays, nvmeBays, 0),
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, idleHu, idleHu, 0, fanCoolingHu)
        );
    }

    private static HardwareDefinition board(
            String name, List<String> sockets, int cpuSockets, String memType, int ramSlots,
            int onboardDrives, String slotType, int expSlots, int pcieLanes, int minChassisU,
            Optional<String> reqTag, HardwareDefinition.Synergy synergy, int fe, int idleHu
    ) {
        return new HardwareDefinition(
                id(name), "board",
                new HardwareDefinition.Compatibility(minChassisU, reqTag, Optional.empty(), Optional.empty(), sockets,
                        Optional.of(memType), Optional.of(slotType), 1, 0, 0),
                new HardwareDefinition.Slots(cpuSockets, ramSlots, expSlots, onboardDrives, 0, 0, pcieLanes),
                synergy,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, idleHu, idleHu)
        );
    }

    private static HardwareDefinition blade(
            String name, String socket, int cpuSockets, String memType, int ramSlots, int fe, int idleHu, int loadHu
    ) {
        return new HardwareDefinition(
                id(name), "blade",
                new HardwareDefinition.Compatibility(4, Optional.of("blade"), Optional.empty(), Optional.of(socket), List.of(),
                        Optional.of(memType), Optional.of("blade_bay"), 1, 0, 0, 32, false),
                new HardwareDefinition.Slots(cpuSockets, ramSlots, 0, 0, 0, 0),
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, idleHu, loadHu)
        );
    }

    private static HardwareDefinition cpu(
            String name, String socket, int cores, int clockMhz, boolean highClock, int fe, int idleHu, int loadHu
    ) {
        return new HardwareDefinition(
                id(name), "cpu",
                new HardwareDefinition.Compatibility(1, Optional.empty(), Optional.empty(), Optional.of(socket), List.of(),
                        Optional.empty(), Optional.empty(), 1, 0, 0),
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, cores, clockMhz, highClock, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, idleHu, loadHu)
        );
    }

    private static HardwareDefinition ram(String name, String memType, long ramMb, int fe, int idleHu) {
        return new HardwareDefinition(
                id(name), "ram",
                new HardwareDefinition.Compatibility(1, Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                        Optional.of(memType), Optional.empty(), 1, 0, 0),
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, ramMb, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, idleHu, idleHu)
        );
    }

    private static HardwareDefinition gpu(
            String name, String slotType, int width, int lanesRequired, int minChassisU, Optional<String> reqTag,
            int batchFactor, long gcuPerSec, long maxNodes, int fe, int idleHu, int loadHu
    ) {
        return new HardwareDefinition(
                id(name), "gpu",
                new HardwareDefinition.Compatibility(minChassisU, reqTag, Optional.empty(), Optional.empty(), List.of(),
                        Optional.empty(), Optional.of(slotType), width, 0, 0, lanesRequired, false),
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, batchFactor, gcuPerSec, maxNodes, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, idleHu, loadHu)
        );
    }

    private static HardwareDefinition card(
            String name, String slotType, int lanesRequired, boolean requiresStorageController,
            int maxPerServer, HardwareDefinition.Modifiers modifiers, int fe, int idleHu, int loadHu
    ) {
        return new HardwareDefinition(
                id(name), "expansion_card",
                new HardwareDefinition.Compatibility(1, Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                        Optional.empty(), Optional.of(slotType), 1, maxPerServer, 0, lanesRequired, requiresStorageController),
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                modifiers,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, fe, idleHu, loadHu)
        );
    }

    private static HardwareDefinition drive(
            String name, String kind, String formFactor, String storageInterface,
            long capacity, int driveBandwidthPerTick, int fe, int idleHu, int loadHu
    ) {
        return new HardwareDefinition(
                id(name), "drive",
                new HardwareDefinition.Compatibility(1, Optional.empty(), Optional.empty(), Optional.empty(), List.of(),
                        Optional.empty(), Optional.empty(), 1, 0, 0, 0, false,
                        List.of(), List.of(), Optional.of(formFactor), Optional.of(storageInterface), false),
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.of(kind), capacity,
                        0, 0, 0, 0L, 0L, 0, 0, fe, idleHu, loadHu, driveBandwidthPerTick, 0)
        );
    }

    private static HardwareDefinition networkSwitch(String name, int ports, int bw, int fe, int hu) {
        return new HardwareDefinition(
                id(name), "switch",
                HardwareDefinition.Compatibility.EMPTY,
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(1, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        ports, bw, 0, 0L, 0L, 0, 0, fe, hu, hu)
        );
    }

    private static HardwareDefinition power(String name, int heightU, long capFe, long ioFe, int idleHu, int loadHu) {
        return new HardwareDefinition(
                id(name), "power",
                HardwareDefinition.Compatibility.EMPTY,
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(heightU, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, capFe, ioFe, 0, 0, 0, idleHu, loadHu)
        );
    }

    private static HardwareDefinition creativePower(String name, int heightU) {
        return new HardwareDefinition(
                id(name), "power",
                HardwareDefinition.Compatibility.EMPTY,
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(heightU, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, 0, 0, 0, 0, 0, 0, true)
        );
    }

    private static HardwareDefinition transceiver(String name, int chunkRadius, int fe) {
        return new HardwareDefinition(
                id(name), "transceiver",
                HardwareDefinition.Compatibility.EMPTY,
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, chunkRadius, 0, fe, 0, 0)
        );
    }

    private static HardwareDefinition extractorCore(String name, int mbPerSec, int fe) {
        return new HardwareDefinition(
                id(name), "extractor_core",
                HardwareDefinition.Compatibility.EMPTY,
                HardwareDefinition.Slots.EMPTY,
                HardwareDefinition.Synergy.DEFAULT,
                HardwareDefinition.Modifiers.DEFAULT,
                new HardwareDefinition.Stats(0, 0, 0, false, 0L, 0, 0L, 0L, Optional.empty(), 0L,
                        0, 0, 0, 0L, 0L, 0, mbPerSec, fe, 0, 0)
        );
    }
}
