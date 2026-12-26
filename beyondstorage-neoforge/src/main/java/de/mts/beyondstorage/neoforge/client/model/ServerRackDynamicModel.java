package de.mts.beyondstorage.neoforge.client.model;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.block.RackStackPart;
import de.mts.beyondstorage.neoforge.block.ServerRackBlock;
import de.mts.beyondstorage.neoforge.blockentity.RackRenderState;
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
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dynamic chunk-mesh {@link BlockStateModel} for {@code server_rack}: renders the hollow steel
 * frame plus every installed module from {@link RackRenderState} with zero standing BER overhead.
 */
public final class ServerRackDynamicModel implements DynamicBlockStateModel {
    public static final Identifier MODEL_ID = Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "server_rack");
    public static final Material MODULES_MATERIAL =
            new Material(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "block/rack_modules"));
    public static final Material EMISSIVE_MATERIAL =
            new Material(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "block/rack_modules_emissive"));
    public static final Material FRONT_MODULES_MATERIAL =
            new Material(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "block/rack_front_modules"));

    private static final int MAX_CACHE_ENTRIES = 512;
    private static volatile Material.@Nullable Baked lastBakedModulesMaterial;
    private static volatile Material.@Nullable Baked lastBakedEmissiveMaterial;
    private static volatile Material.@Nullable Baked lastBakedFrontModulesMaterial;

    private final BlockStateModelPart framePart;
    private final Material.Baked modulesMaterial;
    private final Material.@Nullable Baked emissiveMaterial;
    private final Material.@Nullable Baked frontModulesMaterial;
    private final Direction facing;
    private final Map<CacheKey, BlockStateModelPart> modulesPartCache = new ConcurrentHashMap<>();

    public ServerRackDynamicModel(BlockStateModelPart framePart, Material.Baked modulesMaterial, Direction facing) {
        this(framePart, modulesMaterial, null, null, facing);
    }

    public ServerRackDynamicModel(
            BlockStateModelPart framePart,
            Material.Baked modulesMaterial,
            Material.@Nullable Baked emissiveMaterial,
            Direction facing
    ) {
        this(framePart, modulesMaterial, emissiveMaterial, null, facing);
    }

    public ServerRackDynamicModel(
            BlockStateModelPart framePart,
            Material.Baked modulesMaterial,
            Material.@Nullable Baked emissiveMaterial,
            Material.@Nullable Baked frontModulesMaterial,
            Direction facing
    ) {
        this.framePart = framePart;
        this.modulesMaterial = modulesMaterial;
        this.emissiveMaterial = emissiveMaterial;
        this.frontModulesMaterial = frontModulesMaterial;
        this.facing = facing;
        lastBakedModulesMaterial = modulesMaterial;
        lastBakedEmissiveMaterial = emissiveMaterial;
        lastBakedFrontModulesMaterial = frontModulesMaterial;
    }

    public static Material.@Nullable Baked getBakedModulesMaterial() {
        return lastBakedModulesMaterial;
    }

    public static Material.@Nullable Baked getBakedEmissiveMaterial() {
        return lastBakedEmissiveMaterial;
    }

    public static Material.@Nullable Baked getBakedFrontModulesMaterial() {
        return lastBakedFrontModulesMaterial;
    }

    @Override
    public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        RackRenderState rs = resolveRenderState(level, pos);
        RackStackPart stackPart = resolveStackPart(state);
        return new GeometryKey(this.framePart, this.facing, stackPart, rs);
    }

    @Override
    public void collectParts(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, List<BlockStateModelPart> parts) {
        parts.add(this.framePart);
        RackRenderState rs = resolveRenderState(level, pos);
        if (rs.slots().isEmpty()) {
            return;
        }
        RackStackPart stackPart = resolveStackPart(state);
        BlockStateModelPart modulesPart = getOrBakeModulesPart(stackPart, rs);
        if (modulesPart != null) {
            parts.add(modulesPart);
        }
    }

    @Override
    public Material.Baked particleMaterial() {
        return this.framePart.particleMaterial();
    }

    @Override
    public int materialFlags() {
        return this.framePart.materialFlags();
    }

    private static RackStackPart resolveStackPart(BlockState state) {
        return state.hasProperty(ServerRackBlock.STACK_PART)
                ? state.getValue(ServerRackBlock.STACK_PART)
                : RackStackPart.SINGLE;
    }

    private RackRenderState resolveRenderState(BlockAndTintGetter level, BlockPos pos) {
        RackRenderState rs = level.getModelData(pos).get(RackRenderState.PROPERTY);
        return (rs == null) ? RackRenderState.EMPTY : rs;
    }

    private @Nullable BlockStateModelPart getOrBakeModulesPart(RackStackPart stackPart, RackRenderState rs) {
        CacheKey key = new CacheKey(stackPart, rs);
        BlockStateModelPart cached = this.modulesPartCache.get(key);
        if (cached != null) {
            return cached;
        }
        QuadCollection.Builder builder = new QuadCollection.Builder();
        int animatingBaseU = rs.animatingBaseU();
        int builtCount = 0;
        for (RackRenderState.SlotVisual slot : rs.slots()) {
            if (slot.baseU() == animatingBaseU) {
                continue;
            }
            if (slot.moduleKind() == de.mts.beyondstorage.core.rack.RackModuleKind.TERMINAL) {
                de.mts.beyondstorage.neoforge.runtime.KvmAnimationLogic.KvmPose pose = rs.isKvmDeployed(slot.baseU())
                        ? de.mts.beyondstorage.neoforge.runtime.KvmAnimationLogic.DEPLOYED
                        : de.mts.beyondstorage.neoforge.runtime.KvmAnimationLogic.RETRACTED;
                ServerRackModuleQuadBuilder.appendKvmQuads(
                        builder, this.modulesMaterial, this.emissiveMaterial, this.facing, stackPart, slot, pose
                );
            } else {
                ServerRackModuleQuadBuilder.appendModuleQuads(
                        builder, this.modulesMaterial, this.emissiveMaterial,
                        this.frontModulesMaterial, rs.powered(), this.facing, stackPart, slot
                );
            }
            builtCount++;
        }
        if (builtCount == 0) {
            return null;
        }
        BlockStateModelPart built = new SimpleModelWrapper(builder.build(), true, this.framePart.particleMaterial());
        if (this.modulesPartCache.size() > MAX_CACHE_ENTRIES) {
            this.modulesPartCache.clear();
        }
        this.modulesPartCache.put(key, built);
        return built;
    }

    private record CacheKey(RackStackPart stackPart, RackRenderState renderState) {
    }

    private record GeometryKey(BlockStateModelPart framePart, Direction facing, RackStackPart stackPart, RackRenderState renderState) {
    }

    public record Unbaked(Variant frame, Direction facing) implements CustomUnbakedBlockStateModel {
        public static final MapCodec<Unbaked> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                Variant.MAP_CODEC.fieldOf("frame").forGetter(Unbaked::frame),
                Direction.CODEC.optionalFieldOf("facing", Direction.NORTH).forGetter(Unbaked::facing)
        ).apply(instance, Unbaked::new));

        @Override
        public BlockStateModel bake(ModelBaker baker) {
            BlockStateModelPart framePart = this.frame.bake(baker);
            ModelDebugName debugName = () -> "beyondstorage:server_rack_" + this.facing.getName();
            Material.Baked modulesMat = baker.materials().get(MODULES_MATERIAL, debugName);
            Material.Baked emissiveMat = baker.materials().get(EMISSIVE_MATERIAL, debugName);
            Material.Baked frontModulesMat = baker.materials().get(FRONT_MODULES_MATERIAL, debugName);
            return new ServerRackDynamicModel(framePart, modulesMat, emissiveMat, frontModulesMat, this.facing);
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
