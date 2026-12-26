package de.mts.beyondstorage.neoforge.datagen;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.catalog.CatalogSkuSpec;
import de.mts.beyondstorage.neoforge.catalog.CreativeTabCatalog;
import de.mts.beyondstorage.neoforge.catalog.MasterHardwareCatalog;
import de.mts.beyondstorage.neoforge.registry.ModItems;
import de.mts.beyondstorage.neoforge.registry.ModTags;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.data.tags.TagAppender;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.data.ItemTagsProvider;
import net.neoforged.neoforge.registries.DeferredItem;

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

        TagAppender<Item, Item> rackModules = tag(ModTags.Items.RACK_MODULES).add(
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

        // Legacy CPU tier tags
        for (int tier = 1; tier <= 6; tier++) {
            TagAppender<Item, Item> cpuTag = tag(ModTags.Items.cpuTier(tier));
            for (String legacyCpuId : CreativeTabCatalog.legacyCpusForTier(tier)) {
                DeferredItem<? extends Item> item = ModItems.findRegisteredItem(legacyCpuId);
                if (item != null) {
                    cpuTag.add(item.get());
                }
            }
        }

        // Legacy RAM DDR tags
        for (String legacyRamId : CreativeTabCatalog.legacyRamIds()) {
            String ddr = legacyRamId.substring("ram_".length());
            DeferredItem<? extends Item> item = ModItems.findRegisteredItem(legacyRamId);
            if (item != null) {
                tag(ModTags.Items.ramDdr(ddr)).add(item.get());
            }
        }

        // Catalog SKU tags (cpus/tier_1..6, ram/ddr1..5, rack_modules)
        for (CatalogSkuSpec sku : MasterHardwareCatalog.allSkus()) {
            DeferredItem<Item> item = ModItems.CATALOG_ITEMS.get(sku.id());
            if (item == null) {
                continue;
            }
            for (String tagStr : sku.itemTags()) {
                if (tagStr.equals("beyondstorage:rack_modules")) {
                    rackModules.add(item.get());
                } else if (tagStr.startsWith("beyondstorage:cpus/tier_")) {
                    int tier = Integer.parseInt(tagStr.substring("beyondstorage:cpus/tier_".length()));
                    tag(ModTags.Items.cpuTier(tier)).add(item.get());
                } else if (tagStr.startsWith("beyondstorage:ram/")) {
                    String ddr = tagStr.substring("beyondstorage:ram/".length());
                    tag(ModTags.Items.ramDdr(ddr)).add(item.get());
                }
            }
        }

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
