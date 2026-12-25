package de.mts.beyondstorage.neoforge.block;

import de.mts.beyondstorage.neoforge.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Early-game drip crystal grown underneath {@code beyondstorage:silica_matrix} (no {@code BlockItem},
 * no {@code BlockEntity}). Drops {@code 1x raw_silicate} strictly at {@code age == 2} (no Fortune).
 */
public class SiliconStalactiteBlock extends Block {
    public static final IntegerProperty AGE = BlockStateProperties.AGE_2;
    public static final EnumProperty<StalactiteVariant> VARIANT =
            EnumProperty.create("variant", StalactiteVariant.class);

    private static final VoxelShape SHAPE_AGE_0 = Block.box(6.0, 12.0, 6.0, 10.0, 16.0, 10.0);
    private static final VoxelShape SHAPE_AGE_1 = Shapes.or(
            Block.box(5.0, 10.0, 5.0, 11.0, 16.0, 11.0),
            Block.box(7.0, 6.0, 7.0, 9.0, 10.0, 9.0)
    );
    private static final VoxelShape SHAPE_AGE_2 = Shapes.or(
            Block.box(5.0, 11.0, 5.0, 11.0, 16.0, 11.0),
            Block.box(6.0, 5.0, 6.0, 10.0, 11.0, 10.0),
            Block.box(7.0, 0.0, 7.0, 9.0, 5.0, 9.0)
    );

    public SiliconStalactiteBlock(Properties properties) {
        super(properties);
        registerDefaultState(this.stateDefinition.any()
                .setValue(AGE, 0)
                .setValue(VARIANT, StalactiteVariant.SILICON));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AGE, VARIANT);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(AGE)) {
            case 1 -> SHAPE_AGE_1;
            case 2 -> SHAPE_AGE_2;
            default -> SHAPE_AGE_0;
        };
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return level.getBlockState(pos.above()).is(ModBlocks.SILICA_MATRIX.get());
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
        if (direction == Direction.UP && !state.canSurvive(level, pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, level, scheduledTickAccess, pos, direction, neighborPos, neighborState, random);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(AGE) == 2 && random.nextInt(12) == 0) {
            int rgb = state.getValue(VARIANT).rgbColor();
            level.addParticle(
                    new DustParticleOptions(rgb, 0.75f),
                    pos.getX() + 0.5,
                    pos.getY() - 0.02,
                    pos.getZ() + 0.5,
                    0.0,
                    -0.04,
                    0.0
            );
        }
    }
}
