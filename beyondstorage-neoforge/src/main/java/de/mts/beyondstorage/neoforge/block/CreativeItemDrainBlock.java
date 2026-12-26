package de.mts.beyondstorage.neoforge.block;

import com.mojang.serialization.MapCodec;
import de.mts.beyondstorage.neoforge.blockentity.CreativeItemDrainBlockEntity;
import de.mts.beyondstorage.neoforge.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Creative-only infinite item void drain / egress benchmark block ({@code beyondstorage:creative_item_drain}).
 */
public class CreativeItemDrainBlock extends AbstractCreativeBenchmarkBlock {
    public static final MapCodec<CreativeItemDrainBlock> CODEC = simpleCodec(CreativeItemDrainBlock::new);

    public CreativeItemDrainBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CreativeItemDrainBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            Level level,
            BlockState state,
            BlockEntityType<T> type
    ) {
        return createBenchmarkTicker(level, type, ModBlockEntities.CREATIVE_ITEM_DRAIN.get());
    }
}
