package de.mts.beyondstorage.neoforge.block;

import de.mts.beyondstorage.neoforge.blockentity.CondensateBasinBlockEntity;
import de.mts.beyondstorage.neoforge.process.DripArrayLogic;
import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import de.mts.beyondstorage.neoforge.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * Early-game ceiling drip array catalyst block ({@code beyondstorage:silica_matrix}).
 *
 * <p>Intentionally has <strong>no {@code BlockEntity}</strong> and zero tick-loop overhead:
 * growth and {@code 250 mB} dripping are driven solely by {@link #randomTick}.
 */
public class SilicaMatrixBlock extends Block {
    public static final EnumProperty<SilicaCatalyst> CATALYST =
            EnumProperty.create("catalyst", SilicaCatalyst.class);

    public SilicaMatrixBlock(Properties properties) {
        super(properties);
        registerDefaultState(this.stateDefinition.any().setValue(CATALYST, SilicaCatalyst.NONE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CATALYST);
    }

    public static SilicaCatalyst determineCatalyst(LevelReader level, BlockPos matrixPos) {
        BlockState above = level.getBlockState(matrixPos.above());
        Identifier id = BuiltInRegistries.BLOCK.getKey(above.getBlock());
        boolean isSilicateOre = above.is(ModTags.Blocks.SILICATE_ORES)
                || above.is(ModTags.Blocks.COMMON_SILICATE_ORES);
        return DripArrayLogic.classifyCatalystBlock(id, isSilicateOre);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(CATALYST, determineCatalyst(context.getLevel(), context.getClickedPos()));
    }

    @Override
    protected BlockState updateShape(
            BlockState state,
            LevelReader level,
            ScheduledTickAccess scheduledTickAccess,
            BlockPos pos,
            Direction direction,
            BlockPos neighborPos,
            BlockState neighborState,
            RandomSource random
    ) {
        if (direction == Direction.UP) {
            return state.setValue(CATALYST, determineCatalyst(level, pos));
        }
        return super.updateShape(state, level, scheduledTickAccess, pos, direction, neighborPos, neighborState, random);
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        SilicaCatalyst catalyst = state.getValue(CATALYST);
        StalactiteVariant variant = DripArrayLogic.variantForCatalyst(catalyst);
        if (variant == null) {
            return;
        }

        BlockPos belowPos = pos.below();
        BlockState belowState = level.getBlockState(belowPos);
        if (belowState.isAir()) {
            BlockState stalactite = ModBlocks.SILICON_STALACTITE.get().defaultBlockState()
                    .setValue(SiliconStalactiteBlock.AGE, 0)
                    .setValue(SiliconStalactiteBlock.VARIANT, variant);
            level.setBlock(belowPos, stalactite, Block.UPDATE_ALL);
            return;
        }

        if (!belowState.is(ModBlocks.SILICON_STALACTITE.get())) {
            return;
        }

        int age = belowState.getValue(SiliconStalactiteBlock.AGE);
        if (age < DripArrayLogic.MAX_STALACTITE_AGE) {
            level.setBlock(
                    belowPos,
                    belowState.setValue(SiliconStalactiteBlock.AGE, age + 1)
                            .setValue(SiliconStalactiteBlock.VARIANT, variant),
                    Block.UPDATE_ALL
            );
            return;
        }

        if (belowState.getValue(SiliconStalactiteBlock.VARIANT) != variant) {
            level.setBlock(belowPos, belowState.setValue(SiliconStalactiteBlock.VARIANT, variant), Block.UPDATE_CLIENTS);
        }

        for (int dist = 1; dist <= DripArrayLogic.MAX_DRIP_SCAN_AIR_BLOCKS; dist++) {
            BlockPos checkPos = belowPos.below(dist);
            BlockState checkState = level.getBlockState(checkPos);
            if (checkState.isAir()) {
                continue;
            }
            if (checkState.is(ModBlocks.CONDENSATE_BASIN.get())
                    && level.getBlockEntity(checkPos) instanceof CondensateBasinBlockEntity basin) {
                basin.acceptDrip(variant, DripArrayLogic.DRIP_AMOUNT_MB);
            }
            break;
        }
    }
}
