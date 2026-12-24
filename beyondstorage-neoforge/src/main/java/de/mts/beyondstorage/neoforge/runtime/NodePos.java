package de.mts.beyondstorage.neoforge.runtime;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.Objects;

/**
 * Lightweight, FML-independent coordinate record replacing {@code GlobalPos} inside codecs,
 * topology graphs, and headless JUnit tests (in NeoForge {@code 26.1.2.130}, {@code GlobalPos.<clinit>}
 * references {@code Level}, which pulls in {@code AttachmentHolder} and requires an active FML loader).
 */
public record NodePos(String dimension, int x, int y, int z) implements Comparable<NodePos> {
    public static final Codec<NodePos> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("dimension").forGetter(NodePos::dimension),
            Codec.INT.fieldOf("x").forGetter(NodePos::x),
            Codec.INT.fieldOf("y").forGetter(NodePos::y),
            Codec.INT.fieldOf("z").forGetter(NodePos::z)
    ).apply(instance, NodePos::new));

    public NodePos {
        Objects.requireNonNull(dimension, "dimension");
    }

    public static NodePos of(String dimension, int x, int y, int z) {
        return new NodePos(dimension, x, y, z);
    }

    public static NodePos of(ResourceKey<Level> dimension, BlockPos pos) {
        return new NodePos(dimension.identifier().toString(), pos.getX(), pos.getY(), pos.getZ());
    }

    public BlockPos toBlockPos() {
        return new BlockPos(this.x, this.y, this.z);
    }

    public ResourceKey<Level> toDimensionKey() {
        return ResourceKey.create(Registries.DIMENSION, Identifier.parse(this.dimension));
    }

    public NodePos relative(Direction dir) {
        return new NodePos(this.dimension, this.x + dir.getStepX(), this.y + dir.getStepY(), this.z + dir.getStepZ());
    }

    public String toShortString() {
        return this.x + ", " + this.y + ", " + this.z;
    }

    @Override
    public int compareTo(NodePos other) {
        int cmp = this.dimension.compareTo(other.dimension);
        if (cmp != 0) return cmp;
        cmp = Integer.compare(this.x, other.x);
        if (cmp != 0) return cmp;
        cmp = Integer.compare(this.y, other.y);
        if (cmp != 0) return cmp;
        return Integer.compare(this.z, other.z);
    }
}
