package de.mts.beyondstorage.neoforge.registry;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;

/**
 * Shared block, item, and fluid {@link TagKey} constants for Beyond Storage and common {@code c:} tags.
 */
public final class ModTags {
    public static final class Blocks {
        public static final TagKey<Block> SILICATE_ORES = tag("beyondstorage", "silicate_ores");
        public static final TagKey<Block> COMMON_SILICATE_ORES = tag("c", "ores/silicate");
        public static final TagKey<Block> NETWORK_NODES = tag("beyondstorage", "network_nodes");

        private Blocks() {
        }

        private static TagKey<Block> tag(String ns, String path) {
            return TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(ns, path));
        }
    }

    public static final class Items {
        public static final TagKey<Item> THERMAL_BINDERS = tag(BeyondStorageMod.MOD_ID, "thermal_binders");
        public static final TagKey<Item> SILICATE_ORES = tag(BeyondStorageMod.MOD_ID, "silicate_ores");
        public static final TagKey<Item> COMMON_SILICATE_ORES = tag("c", "ores/silicate");
        public static final TagKey<Item> COMMON_SILICON = tag("c", "silicon");
        public static final TagKey<Item> COMMON_RAW_SILICATE = tag("c", "raw_materials/silicate");
        public static final TagKey<Item> COMMON_QUARTZ_GEMS = tag("c", "gems/quartz");
        public static final TagKey<Item> RACK_MODULES = tag(BeyondStorageMod.MOD_ID, "rack_modules");
        public static final TagKey<Item> SERVER_BEZELS = tag(BeyondStorageMod.MOD_ID, "server_bezels");
        public static final TagKey<Item> CPU_TIER_1 = tag(BeyondStorageMod.MOD_ID, "cpus/tier_1");
        public static final TagKey<Item> CPU_TIER_2 = tag(BeyondStorageMod.MOD_ID, "cpus/tier_2");
        public static final TagKey<Item> CPU_TIER_3 = tag(BeyondStorageMod.MOD_ID, "cpus/tier_3");
        public static final TagKey<Item> CPU_TIER_4 = tag(BeyondStorageMod.MOD_ID, "cpus/tier_4");
        public static final TagKey<Item> CPU_TIER_5 = tag(BeyondStorageMod.MOD_ID, "cpus/tier_5");
        public static final TagKey<Item> CPU_TIER_6 = tag(BeyondStorageMod.MOD_ID, "cpus/tier_6");
        public static final TagKey<Item> RAM_DDR1 = tag(BeyondStorageMod.MOD_ID, "ram/ddr1");
        public static final TagKey<Item> RAM_DDR2 = tag(BeyondStorageMod.MOD_ID, "ram/ddr2");
        public static final TagKey<Item> RAM_DDR3 = tag(BeyondStorageMod.MOD_ID, "ram/ddr3");
        public static final TagKey<Item> RAM_DDR4 = tag(BeyondStorageMod.MOD_ID, "ram/ddr4");
        public static final TagKey<Item> RAM_DDR5 = tag(BeyondStorageMod.MOD_ID, "ram/ddr5");

        public static TagKey<Item> cpuTier(int tier) {
            return switch (tier) {
                case 1 -> CPU_TIER_1;
                case 2 -> CPU_TIER_2;
                case 3 -> CPU_TIER_3;
                case 4 -> CPU_TIER_4;
                case 5 -> CPU_TIER_5;
                case 6 -> CPU_TIER_6;
                default -> throw new IllegalArgumentException("Invalid CPU tier: " + tier);
            };
        }

        public static TagKey<Item> ramDdr(String ddr) {
            return switch (ddr) {
                case "ddr1" -> RAM_DDR1;
                case "ddr2" -> RAM_DDR2;
                case "ddr3" -> RAM_DDR3;
                case "ddr4" -> RAM_DDR4;
                case "ddr5" -> RAM_DDR5;
                default -> throw new IllegalArgumentException("Invalid RAM DDR generation: " + ddr);
            };
        }

        private Items() {
        }

        private static TagKey<Item> tag(String ns, String path) {
            return TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(ns, path));
        }
    }

    public static final class Fluids {
        public static final TagKey<Fluid> COOLANTS =
                TagKey.create(Registries.FLUID, Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "coolants"));

        private Fluids() {
        }
    }

    private ModTags() {
    }
}
