package de.mts.beyondstorage.neoforge.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * Early-game crystalline silicon stalactite with growth stages {@code age = 0..2}.
 * Only stage {@code 2} drops {@code 1x raw_silicate}.
 */
public class SiliconStalactiteBlock extends Block {
    public static final IntegerProperty AGE = BlockStateProperties.AGE_2;

    public SiliconStalactiteBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(this.stateDefinition.any().setValue(AGE, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AGE);
    }
}
