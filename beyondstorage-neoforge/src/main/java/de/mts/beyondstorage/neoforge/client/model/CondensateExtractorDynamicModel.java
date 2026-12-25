package de.mts.beyondstorage.neoforge.client.model;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.blockentity.ExtractorRenderState;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.Variant;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelDebugName;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.DynamicBlockStateModel;
import net.neoforged.neoforge.client.model.block.CustomUnbakedBlockStateModel;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dynamic chunk-mesh {@link BlockStateModel} for {@code condensate_extractor}: wraps the hollow
 * frame and appends the 4 diegetic synthesis pillars from {@link ExtractorRenderState} with zero
 * standing BER overhead.
 */
public final class CondensateExtractorDynamicModel implements DynamicBlockStateModel {
    public static final Identifier MODEL_ID =
            Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "condensate_extractor");

    private static final int MAX_CACHE_ENTRIES = 256;

    private final BlockStateModelPart framePart;
    private final Material.Baked whiteMat;
    private final Direction facing;
    private final Map<ExtractorRenderState, BlockStateModelPart> pillarsCache = new ConcurrentHashMap<>();

    public CondensateExtractorDynamicModel(BlockStateModelPart framePart, Material.Baked whiteMat, Direction facing) {
        this.framePart = framePart;
        this.whiteMat = whiteMat;
        this.facing = facing;
    }

    @Override
    public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        ExtractorRenderState rs = resolveRenderState(level, pos);
        return new GeometryKey(this.framePart, this.facing, rs);
    }

    @Override
    public void collectParts(
            BlockAndTintGetter level,
            BlockPos pos,
            BlockState state,
            RandomSource random,
            List<BlockStateModelPart> parts
    ) {
        parts.add(this.framePart);
        ExtractorRenderState rs = resolveRenderState(level, pos);
        parts.add(getOrBakePillars(rs));
    }

    @Override
    public Material.Baked particleMaterial() {
        return this.framePart.particleMaterial();
    }

    @Override
    public int materialFlags() {
        return this.framePart.materialFlags();
    }

    private ExtractorRenderState resolveRenderState(BlockAndTintGetter level, BlockPos pos) {
        ExtractorRenderState rs = level.getModelData(pos).get(ExtractorRenderState.PROPERTY);
        return (rs == null) ? ExtractorRenderState.DEFAULT : rs;
    }

    private BlockStateModelPart getOrBakePillars(ExtractorRenderState rs) {
        BlockStateModelPart cached = this.pillarsCache.get(rs);
        if (cached != null) {
            return cached;
        }
        QuadCollection.Builder builder = new QuadCollection.Builder();
        CondensateExtractorQuadBuilder.appendPillars(builder, this.whiteMat, this.facing, rs);
        BlockStateModelPart built = new SimpleModelWrapper(builder.build(), true, this.framePart.particleMaterial());
        if (this.pillarsCache.size() > MAX_CACHE_ENTRIES) {
            this.pillarsCache.clear();
        }
        this.pillarsCache.put(rs, built);
        return built;
    }

    private record GeometryKey(BlockStateModelPart framePart, Direction facing, ExtractorRenderState renderState) {
    }

    public record Unbaked(Variant frame, Direction facing) implements CustomUnbakedBlockStateModel {
        public static final MapCodec<Unbaked> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Variant.MAP_CODEC.fieldOf("frame").forGetter(Unbaked::frame),
                Direction.CODEC.optionalFieldOf("facing", Direction.NORTH).forGetter(Unbaked::facing)
        ).apply(instance, Unbaked::new));

        @Override
        public BlockStateModel bake(ModelBaker baker) {
            BlockStateModelPart framePart = this.frame.bake(baker);
            ModelDebugName debugName = () -> "beyondstorage:condensate_extractor_" + this.facing.getName();
            Material.Baked whiteMat = baker.materials().get(NetworkCableDynamicModel.WHITE_MATERIAL, debugName);
            return new CondensateExtractorDynamicModel(framePart, whiteMat, this.facing);
        }

        @Override
        public void resolveDependencies(Resolver resolver) {
            this.frame.resolveDependencies(resolver);
        }

        @Override
        public MapCodec<? extends CustomUnbakedBlockStateModel> codec() {
            return MAP_CODEC;
        }
    }
}
