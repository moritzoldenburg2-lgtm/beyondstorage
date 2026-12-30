package de.mts.beyondstorage.neoforge.datagen;

import de.mts.beyondstorage.neoforge.block.SiliconStalactiteBlock;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModDataComponents;
import de.mts.beyondstorage.neoforge.registry.ModItems;
import net.minecraft.advancements.criterion.StatePropertiesPredicate;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.loot.BlockLootSubProvider;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.ApplyBonusCount;
import net.minecraft.world.level.storage.loot.functions.CopyComponentsFunction;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemBlockStatePropertyCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraft.world.level.storage.loot.providers.number.UniformGenerator;

import java.util.Set;

/**
 * Generates block loot tables for all 15 gameplay blocks, strictly copying only allowed
 * Data Components and never leaking runtime {@code networkId}.
 */
public final class ModBlockLootSubProvider extends BlockLootSubProvider {
    public ModBlockLootSubProvider(HolderLookup.Provider registries) {
        super(Set.of(), FeatureFlags.REGISTRY.allFlags(), registries);
    }

    @Override
    protected void generate() {
        // Blocks copying strictly their persisted flat Data Components
        add(ModBlocks.SERVER_RACK.get(), block -> copyComponentsDrop(block, ModDataComponents.RACK_CONTENTS.get()));
        add(ModBlocks.MACHINE_GATE.get(), block -> copyComponentsDrop(block, ModDataComponents.GATE_CONFIG.get()));
        add(ModBlocks.ACCESS_POINT.get(), block -> copyComponentsDrop(block, ModDataComponents.AP_TRANSCEIVER.get()));
        add(ModBlocks.WAFER_PRESS.get(), block -> copyComponentsDrop(block,
                ModDataComponents.PRESS_MASK.get(), ModDataComponents.FLUID_TANK.get()));
        add(ModBlocks.CONDENSATE_EXTRACTOR.get(), block -> copyComponentsDrop(block, ModDataComponents.EXTRACTOR_CORES.get()));
        add(ModBlocks.CONDENSATE_BASIN.get(), block -> copyComponentsDrop(block, ModDataComponents.FLUID_TANK.get()));
        add(ModBlocks.CREATIVE_ITEM_POOL.get(), block -> copyComponentsDrop(block, ModDataComponents.CREATIVE_BENCHMARK_CONFIG.get()));
        add(ModBlocks.CREATIVE_ITEM_DRAIN.get(), block -> copyComponentsDrop(block, ModDataComponents.CREATIVE_BENCHMARK_CONFIG.get()));

        // Early-game silicon stalactite: drops 1x raw_silicate strictly at age == 2 (no Fortune)
        add(ModBlocks.SILICON_STALACTITE.get(), block -> LootTable.lootTable()
                .withPool(applyExplosionCondition(block, LootPool.lootPool()
                        .setRolls(ConstantValue.exactly(1.0f))
                        .when(LootItemBlockStatePropertyCondition.hasBlockStateProperties(block)
                                .setProperties(StatePropertiesPredicate.Builder.properties()
                                        .hasProperty(SiliconStalactiteBlock.AGE, 2)))
                        .add(LootItem.lootTableItem(ModItems.RAW_SILICATE.get())))));

        // Silicate ores: Silk Touch -> self, else 1..3x raw_silicate with Fortune + explosion decay
        HolderLookup.RegistryLookup<Enchantment> enchantments = this.registries.lookupOrThrow(Registries.ENCHANTMENT);
        add(ModBlocks.SILICATE_ORE.get(), block -> silicateOreDrop(block, enchantments));
        add(ModBlocks.DEEPSLATE_SILICATE_ORE.get(), block -> silicateOreDrop(block, enchantments));

        // Plain self-drops
        dropSelf(ModBlocks.COOLING_TOWER.get());
        dropSelf(ModBlocks.ACTIVE_COOLING_TOWER.get());
        dropSelf(ModBlocks.NETWORK_CABLE.get());
        dropSelf(ModBlocks.CABLE_TRAY.get());
        dropSelf(ModBlocks.TERMINAL.get());
        dropSelf(ModBlocks.SERVER_BENCH.get());
        dropSelf(ModBlocks.RESEARCH_BAY.get());
        dropSelf(ModBlocks.SILICA_MATRIX.get());
        dropSelf(ModBlocks.AP_WIFI6_1G.get());
        dropSelf(ModBlocks.AP_WIFI7_10G.get());
        dropSelf(ModBlocks.AP_ENTERPRISE_25G.get());
    }

    private LootTable.Builder copyComponentsDrop(Block block, DataComponentType<?>... components) {
        CopyComponentsFunction.Builder copy = CopyComponentsFunction.copyComponentsFromBlockEntity(LootContextParams.BLOCK_ENTITY);
        for (DataComponentType<?> component : components) {
            copy.include(component);
        }
        return LootTable.lootTable()
                .withPool(applyExplosionCondition(block, LootPool.lootPool()
                        .setRolls(ConstantValue.exactly(1.0f))
                        .add(LootItem.lootTableItem(block).apply(copy))));
    }

    private LootTable.Builder silicateOreDrop(Block block, HolderLookup.RegistryLookup<Enchantment> enchantments) {
        return createSilkTouchDispatchTable(
                block,
                applyExplosionDecay(
                        block,
                        LootItem.lootTableItem(ModItems.RAW_SILICATE.get())
                                .apply(SetItemCountFunction.setCount(UniformGenerator.between(1.0f, 3.0f)))
                                .apply(ApplyBonusCount.addOreBonusCount(enchantments.getOrThrow(Enchantments.FORTUNE)))
                )
        );
    }

    @Override
    protected Iterable<Block> getKnownBlocks() {
        return ModBlocks.BLOCKS.getEntries().stream().map(e -> (Block) e.get()).toList();
    }
}
