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
