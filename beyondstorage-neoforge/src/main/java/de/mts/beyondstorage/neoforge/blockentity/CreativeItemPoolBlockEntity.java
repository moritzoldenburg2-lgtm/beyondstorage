package de.mts.beyondstorage.neoforge.blockentity;

import de.mts.beyondstorage.neoforge.benchmark.BenchmarkMode;
import de.mts.beyondstorage.neoforge.benchmark.CreativeBenchmarkEngine;
import de.mts.beyondstorage.neoforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.TransferPreconditions;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/**
 * Creative infinite item source BlockEntity ({@code creative_item_pool}).
 */
public class CreativeItemPoolBlockEntity extends AbstractCreativeBenchmarkBlockEntity {
    private final ResourceHandler<ItemResource> sourceHandler = new ResourceHandler<>() {
        @Override
        public int size() {
            return 1;
        }

        @Override
        public ItemResource getResource(int index) {
            return (index == 0) ? getCachedFilterResource() : ItemResource.EMPTY;
        }

        @Override
        public long getAmountAsLong(int index) {
            if (index != 0 || getCachedFilterResource().isEmpty()) {
                return 0L;
            }
            return CreativeBenchmarkEngine.INFINITE_VIRTUAL_STOCK;
        }

        @Override
        public long getCapacityAsLong(int index, ItemResource resource) {
            return (index == 0) ? CreativeBenchmarkEngine.INFINITE_VIRTUAL_STOCK : 0L;
        }

        @Override
        public boolean isValid(int index, ItemResource resource) {
            return false;
        }

        @Override
        public int insert(int index, ItemResource resource, int amount, TransactionContext transaction) {
            return 0;
        }

        @Override
        public int extract(int index, ItemResource resource, int amount, TransactionContext transaction) {
            TransferPreconditions.checkNonNegative(amount);
            if (index != 0 || amount == 0 || resource.isEmpty()) {
                return 0;
            }
            ItemResource filter = getCachedFilterResource();
            boolean hasFilter = !filter.isEmpty();
            return CreativeItemPoolBlockEntity.this.capabilityTracker.tryTransfer(
                    hasFilter,
                    hasFilter && filter.equals(resource),
                    true,
                    amount,
                    getBenchmarkConfig().maxItemsPerTick(),
                    transaction
            );
        }
    };

    public CreativeItemPoolBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CREATIVE_ITEM_POOL.get(), pos, state);
    }

    @Override
    public byte getBenchmarkMode() {
        return BenchmarkMode.POOL_SOURCE;
    }

    @Override
    public ResourceHandler<ItemResource> getCapabilityItemHandler() {
        return this.sourceHandler;
    }
}
