package de.mts.beyondstorage.neoforge.datagen;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.registry.ModItems;
import de.mts.beyondstorage.neoforge.registry.ModTags;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.data.ItemTagsProvider;

import java.util.concurrent.CompletableFuture;

/**
 * Generates item tags for Beyond Storage and common {@code c:} interoperability tags.
 */
public final class ModItemTagsProvider extends ItemTagsProvider {
    public ModItemTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> lookupProvider) {
        super(output, lookupProvider, BeyondStorageMod.MOD_ID);
    }

    @Override
    protected void addTags(HolderLookup.Provider provider) {
        tag(ModTags.Items.THERMAL_BINDERS).add(
                Items.SLIME_BALL,
                Items.HONEYCOMB
        );

        tag(ModTags.Items.SILICATE_ORES).add(
                ModItems.SILICATE_ORE.get(),
                ModItems.DEEPSLATE_SILICATE_ORE.get()
        );

        tag(ModTags.Items.COMMON_SILICATE_ORES).add(
                ModItems.SILICATE_ORE.get(),
                ModItems.DEEPSLATE_SILICATE_ORE.get()
        );

        tag(ModTags.Items.COMMON_SILICON).add(
                ModItems.SILICON_WAFER.get()
        );

        tag(ModTags.Items.COMMON_RAW_SILICATE).add(
                ModItems.RAW_SILICATE.get()
        );

        tag(ModTags.Items.RACK_MODULES).add(
                ModItems.SERVER_1U.get(),
                ModItems.SERVER_2U.get(),
                ModItems.SERVER_3U.get(),
                ModItems.SERVER_4U.get(),
                ModItems.SWITCH_A_T1.get(),
                ModItems.SWITCH_A_T2.get(),
                ModItems.SWITCH_A_T3.get(),
                ModItems.SWITCH_A_T4.get(),
                ModItems.SWITCH_A_T5.get(),
                ModItems.SWITCH_A_T6.get(),
                ModItems.SWITCH_B_T1.get(),
                ModItems.SWITCH_B_T2.get(),
                ModItems.SWITCH_B_T3.get(),
                ModItems.SWITCH_B_T4.get(),
                ModItems.SWITCH_B_T5.get(),
                ModItems.SWITCH_B_T6.get(),
                ModItems.ROUTER_MODULE.get(),
                ModItems.RACK_TERMINAL.get(),
                ModItems.COOLING_MODULE_2U.get(),
                ModItems.POWER_MODULE_2U.get(),
                ModItems.POWER_MODULE_4U.get(),
                ModItems.POWER_MODULE_8U.get(),
                ModItems.POWER_MODULE_16U.get(),
                ModItems.POWER_MODULE_CREATIVE_8U.get()
        );

        tag(ModTags.Items.SERVER_BEZELS).add(
                ModItems.BEZEL_PROLINE.get(),
                ModItems.BEZEL_POWEREDGE.get(),
                ModItems.BEZEL_THINKSYS.get(),
                ModItems.BEZEL_UNIFI_ALU.get(),
                ModItems.BEZEL_OBSIDIAN_MESH.get(),
                ModItems.BEZEL_SUPERMICRO.get(),
                ModItems.BEZEL_CISCO_UCS.get(),
                ModItems.BEZEL_FUJITSU_PRIMERGY.get(),
                ModItems.BEZEL_IBM_POWER.get(),
                ModItems.BEZEL_APPLE_XSERVE.get()
        );
    }
}
