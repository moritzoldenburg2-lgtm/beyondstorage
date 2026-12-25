package de.mts.beyondstorage.neoforge.client.model;

import com.mojang.serialization.MapCodec;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.block.CablePartRaycast;
import de.mts.beyondstorage.neoforge.block.NetworkCableBlock;
import de.mts.beyondstorage.neoforge.blockentity.CableRenderState;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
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
 * Dynamic chunk-mesh {@link BlockStateModel} for {@code network_cable}: renders the 6-way
 * conduit core/arms, brushed steel coupling cuffs against non-cable nodes, continuous emissive
 * optical load strips, and up to 6 attached {@code machine_gate} cable buses from
 * {@link CableRenderState}.
 */
public final class NetworkCableDynamicModel implements DynamicBlockStateModel {
    public static final Identifier MODEL_ID =
            Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "network_cable");

    public static final Material CABLE_MATERIAL =
            new Material(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "block/network_cable"));
    public static final Material COLLAR_MATERIAL =
            new Material(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "block/network_cable_collar"));
    public static final Material WHITE_MATERIAL =
            new Material(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "block/cable_white"));
    public static final Material GATE_MATERIAL =
            new Material(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "block/machine_gate"));
    public static final Material GATE_PLATE_MATERIAL =
            new Material(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "block/machine_gate_plate"));

    private static final int MAX_CACHE_ENTRIES = 512;
    private static final Direction[] DIRS = Direction.values();
    private static volatile Material.@org.jspecify.annotations.Nullable Baked lastBakedWhiteMaterial;

    private final Material.Baked cableMat;
    private final Material.Baked collarMat;
    private final Material.Baked whiteMat;
    private final Material.Baked gateMat;
    private final Material.Baked gatePlateMat;
    private final BlockStateModelPart defaultCorePart;
    private final Map<GeometryKey, BlockStateModelPart> partCache = new ConcurrentHashMap<>();

    public NetworkCableDynamicModel(
            Material.Baked cableMat,
            Material.Baked collarMat,
            Material.Baked whiteMat,
            Material.Baked gateMat,
            Material.Baked gatePlateMat
    ) {
        this.cableMat = cableMat;
        this.collarMat = collarMat;
        this.whiteMat = whiteMat;
        this.gateMat = gateMat;
        this.gatePlateMat = gatePlateMat;
        lastBakedWhiteMaterial = whiteMat;

        QuadCollection.Builder builder = new QuadCollection.Builder();
        NetworkCableQuadBuilder.buildCableQuads(
                builder, cableMat, collarMat, whiteMat, gateMat, gatePlateMat,
                0, 0, CableRenderState.DEFAULT
        );
        this.defaultCorePart = new SimpleModelWrapper(builder.build(), true, cableMat);
    }

    public static Material.@org.jspecify.annotations.Nullable Baked getBakedWhiteMaterial() {
        return lastBakedWhiteMaterial;
    }

    @Override
    public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        CableRenderState rs = resolveRenderState(level, pos);
        int armMask = readArmMask(state);
        int effectiveArmMask = armMask & ~rs.attachedMask();
        int collarMask = computeCollarMask(level, pos, effectiveArmMask);
        return new GeometryKey(effectiveArmMask, collarMask, rs);
    }

    @Override
    public void collectParts(
            BlockAndTintGetter level,
            BlockPos pos,
            BlockState state,
            RandomSource random,
            List<BlockStateModelPart> parts
    ) {
        CableRenderState rs = resolveRenderState(level, pos);
        int armMask = readArmMask(state);
        int effectiveArmMask = armMask & ~rs.attachedMask();
        int collarMask = computeCollarMask(level, pos, effectiveArmMask);
        GeometryKey key = new GeometryKey(effectiveArmMask, collarMask, rs);
        parts.add(getOrBakePart(key));
    }

    @Override
    public Material.Baked particleMaterial() {
        return this.cableMat;
    }

    @Override
    public int materialFlags() {
        return this.defaultCorePart.materialFlags();
    }

    private BlockStateModelPart getOrBakePart(GeometryKey key) {
        BlockStateModelPart cached = this.partCache.get(key);
        if (cached != null) {
            return cached;
        }
        QuadCollection.Builder builder = new QuadCollection.Builder();
        NetworkCableQuadBuilder.buildCableQuads(
                builder,
                this.cableMat,
                this.collarMat,
                this.whiteMat,
                this.gateMat,
                this.gatePlateMat,
                key.effectiveArmMask(),
                key.collarMask(),
                key.renderState()
        );
        BlockStateModelPart built = new SimpleModelWrapper(builder.build(), true, this.cableMat);
        if (this.partCache.size() > MAX_CACHE_ENTRIES) {
            this.partCache.clear();
        }
        this.partCache.put(key, built);
        return built;
    }

    private static CableRenderState resolveRenderState(BlockAndTintGetter level, BlockPos pos) {
        CableRenderState rs = level.getModelData(pos).get(CableRenderState.PROPERTY);
        return (rs == null) ? CableRenderState.DEFAULT : rs;
    }

    private static int readArmMask(BlockState state) {
        int mask = 0;
        for (Direction dir : DIRS) {
            if (state.getValue(NetworkCableBlock.propertyFor(dir))) {
                mask |= CablePartRaycast.bit(dir);
            }
        }
        return mask;
    }

    private static int computeCollarMask(BlockAndTintGetter level, BlockPos pos, int effectiveArmMask) {
        int collarMask = 0;
        for (Direction dir : DIRS) {
            int bit = CablePartRaycast.bit(dir);
            if ((effectiveArmMask & bit) == 0) {
                continue;
            }
            BlockState neighbor = level.getBlockState(pos.relative(dir));
            if (!(neighbor.getBlock() instanceof NetworkCableBlock)) {
                collarMask |= bit;
            }
        }
        return collarMask;
    }

    private record GeometryKey(int effectiveArmMask, int collarMask, CableRenderState renderState) {
    }

    public static final class Unbaked implements CustomUnbakedBlockStateModel {
        public static final MapCodec<Unbaked> MAP_CODEC = MapCodec.unit(Unbaked::new);

        @Override
        public BlockStateModel bake(ModelBaker baker) {
            ModelDebugName debugName = () -> "beyondstorage:network_cable";
            Material.Baked cableMat = baker.materials().get(CABLE_MATERIAL, debugName);
            Material.Baked collarMat = baker.materials().get(COLLAR_MATERIAL, debugName);
            Material.Baked whiteMat = baker.materials().get(WHITE_MATERIAL, debugName);
            Material.Baked gateMat = baker.materials().get(GATE_MATERIAL, debugName);
            Material.Baked gatePlateMat = baker.materials().get(GATE_PLATE_MATERIAL, debugName);
            return new NetworkCableDynamicModel(cableMat, collarMat, whiteMat, gateMat, gatePlateMat);
        }

        @Override
        public void resolveDependencies(Resolver resolver) {
        }

        @Override
        public MapCodec<? extends CustomUnbakedBlockStateModel> codec() {
            return MAP_CODEC;
        }
    }
}
