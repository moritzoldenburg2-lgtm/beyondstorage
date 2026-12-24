package de.mts.beyondstorage.neoforge.datagen;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModFluids;
import de.mts.beyondstorage.neoforge.registry.ModItems;
import net.minecraft.data.PackOutput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.data.LanguageProvider;
import net.neoforged.neoforge.registries.DeferredHolder;

import java.util.Locale;

/**
 * Generates English ({@code en_us.json}) translations for tabs, blocks, fluids, items, validation
 * messages, and Class-C exotic adapter descriptions.
 */
public final class ModEnUsLanguageProvider extends LanguageProvider {
    public ModEnUsLanguageProvider(PackOutput output) {
        super(output, BeyondStorageMod.MOD_ID, "en_us");
    }

    @Override
    protected void addTranslations() {
        add("itemGroup.beyondstorage.hardware", "Beyond Storage: Hardware");
        add("itemGroup.beyondstorage.materials", "Beyond Storage: Materials");

        // Fluids
        add("fluid.beyondstorage.liquid_monosilicon", "Liquid Monosilicon");
        add("fluid.beyondstorage.doped_photonic_fluid", "Doped Photonic Fluid");
        add("fluid.beyondstorage.dielectric_coolant", "Dielectric Coolant");

        // Gameplay blocks
        for (DeferredHolder<Block, ? extends Block> entry : ModBlocks.BLOCKS.getEntries()) {
            add(entry.get(), humanize(entry.getId().getPath()));
        }
        // Fluid blocks
        for (DeferredHolder<Block, ? extends Block> entry : ModFluids.FLUID_BLOCKS.getEntries()) {
            add(entry.get(), humanize(entry.getId().getPath()));
        }

        // Non-BlockItem items
        for (DeferredHolder<Item, ? extends Item> entry : ModItems.ITEMS.getEntries()) {
            Item item = entry.get();
            if (item instanceof BlockItem) {
                continue;
            }
            add(item, humanize(entry.getId().getPath()));
        }

        // Hardware validation keys
        add("beyondstorage.validation.missing_chassis", "Missing chassis definition: %s");
        add("beyondstorage.validation.invalid_chassis_category", "Item %s is not a chassis (got: %s)");
        add("beyondstorage.validation.missing_board", "Missing motherboard definition: %s");
        add("beyondstorage.validation.invalid_board_category", "Item %s is not a motherboard (got: %s)");
        add("beyondstorage.validation.unknown_component", "Unknown hardware component: %s");
        add("beyondstorage.validation.blade_board_rejects_direct_ram", "Blade backplane %s does not accept direct RAM modules");
        add("beyondstorage.validation.blade_enclosure_empty", "Blade enclosure must contain at least one blade node");
        add("beyondstorage.validation.too_many_blades", "Too many blade nodes installed (%s / %s)");
        add("beyondstorage.validation.invalid_blade_category", "Item %s is not a blade node");
        add("beyondstorage.validation.missing_cpu", "Missing CPU in %s");
        add("beyondstorage.validation.too_many_cpus", "Too many CPUs installed (%s / %s)");
        add("beyondstorage.validation.too_many_ram_sticks", "Too many RAM modules installed (%s / %s)");
        add("beyondstorage.validation.blade_not_allowed_on_board", "Blade node %s cannot be installed on a standard motherboard");
        add("beyondstorage.validation.too_many_gpus", "Too many GPUs installed (%s / %s)");
        add("beyondstorage.validation.invalid_gpu_category", "Item %s is not a GPU");
        add("beyondstorage.validation.incompatible_gpu_slot", "GPU %s (%s) is incompatible with slot %s");
        add("beyondstorage.validation.invalid_card_category", "Item %s is not an expansion card");
        add("beyondstorage.validation.incompatible_card_slot", "Expansion card %s (%s) is incompatible with slot %s");
        add("beyondstorage.validation.expansion_slots_exceeded", "Expansion slots exceeded (%s / %s)");
        add("beyondstorage.validation.invalid_drive_category", "Item %s is not a storage drive");
        add("beyondstorage.validation.drive_bays_exceeded", "Drive bays exceeded (%s / %s)");
        add("beyondstorage.validation.max_per_server_exceeded", "Limit exceeded for %s (%s / %s per server)");
        add("beyondstorage.validation.min_chassis_u_violated", "%s %s requires at least %sU chassis (installed: %sU)");
        add("beyondstorage.validation.required_chassis_tag_mismatch", "%s requires chassis tag '%s' (installed: '%s')");
        add("beyondstorage.validation.invalid_cpu_category", "Item %s is not a CPU");
        add("beyondstorage.validation.incompatible_cpu_socket", "CPU %s socket %s is incompatible with %s");
        add("beyondstorage.validation.invalid_ram_category", "Item %s is not a RAM module");
        add("beyondstorage.validation.incompatible_memory_type", "RAM %s (%s) is incompatible with %s");

        // Class-C Exotic adapter descriptions
        add("beyondstorage.exotic.fe_conversion", "%s FE (exotic conversion)");
        add("beyondstorage.exotic.substitute_item", "%sx %s + %s FE");
        add("beyondstorage.exotic.substitute_fluid", "%s mB %s + %s FE");
    }

    static String humanize(String path) {
        String[] parts = path.split("_");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                sb.append(' ');
            }
            String p = parts[i];
            if (p.matches("t[1-6]|[1-8]u|ddr[1-5]|sxm2|sxm5|e[1-5]|m[1-5]")) {
                sb.append(p.toUpperCase(Locale.ROOT));
            } else if ("cpu".equals(p) || "gpu".equals(p) || "ram".equals(p) || "hba".equals(p) || "nic".equals(p) || "ap".equals(p) || "mbc".equals(p)) {
                sb.append(p.toUpperCase(Locale.ROOT));
            } else {
                sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
            }
        }
        return sb.toString();
    }
}
