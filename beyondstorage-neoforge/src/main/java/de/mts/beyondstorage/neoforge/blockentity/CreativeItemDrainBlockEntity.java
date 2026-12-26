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
 * Creative infinite item void-drain BlockEntity ({@code creative_item_drain}).
 */
public class CreativeItemDrainBlockEntity extends AbstractCreativeBenchmarkBlockEntity {
    private final ResourceHandler<ItemResource> sinkHandler = new ResourceHandler<>() {
        @Override
        public int size() {
            return 1;
        }

        @Override
        public ItemResource getResource(int index) {
            return ItemResource.EMPTY;
        }

        @Override
        public long getAmountAsLong(int index) {
            return 0L;
        }

        @Override
        public long getCapacityAsLong(int index, ItemResource resource) {
            if (index != 0) {
                return 0L;
            }
            ItemResource filter = getCachedFilterResource();
            if (!filter.isEmpty() && !filter.equals(resource)) {
                return 0L;
            }
            return CreativeBenchmarkEngine.INFINITE_VIRTUAL_STOCK;
        }

        @Override
        public boolean isValid(int index, ItemResource resource) {
            if (index != 0 || resource.isEmpty()) {
                return false;
            }
            ItemResource filter = getCachedFilterResource();
            return filter.isEmpty() || filter.equals(resource);
        }

        @Override
        public int insert(int index, ItemResource resource, int amount, TransactionContext transaction) {
            TransferPreconditions.checkNonNegative(amount);
            if (index != 0 || amount == 0 || resource.isEmpty()) {
                return 0;
            }
            ItemResource filter = getCachedFilterResource();
            boolean hasFilter = !filter.isEmpty();
            return CreativeItemDrainBlockEntity.this.capabilityTracker.tryTransfer(
                    hasFilter,
                    hasFilter && filter.equals(resource),
                    false,
                    amount,
                    getBenchmarkConfig().maxItemsPerTick(),
                    transaction
            );
        }

        @Override
        public int extract(int index, ItemResource resource, int amount, TransactionContext transaction) {
            return 0;
        }
    };

    public CreativeItemDrainBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CREATIVE_ITEM_DRAIN.get(), pos, state);
    }

    @Override
    public byte getBenchmarkMode() {
        return BenchmarkMode.DRAIN_SINK;
    }

    @Override
    public ResourceHandler<ItemResource> getCapabilityItemHandler() {
        return this.sinkHandler;
    }
}
