package de.mts.beyondstorage.neoforge.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.mts.beyondstorage.neoforge.config.BeyondStorageConfig;
import de.mts.beyondstorage.neoforge.registry.ModPlacementModifiers;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;
import net.minecraft.world.level.levelgen.placement.PlacementModifierType;

import java.util.Objects;
import java.util.stream.Stream;

/**
 * Worldgen {@link PlacementModifier} gating placed features behind a boolean key in
 * {@link BeyondStorageConfig}. Defaults safely to {@code true} if the server config is not yet loaded.
 */
public final class ConfigGatePlacementModifier extends PlacementModifier {
    public static final MapCodec<ConfigGatePlacementModifier> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.STRING.fieldOf("flag").forGetter(ConfigGatePlacementModifier::flag)
    ).apply(instance, ConfigGatePlacementModifier::new));

    private final String flag;

    public ConfigGatePlacementModifier(String flag) {
        this.flag = Objects.requireNonNull(flag, "flag");
    }

    public String flag() {
        return this.flag;
    }

    public static boolean isFlagEnabled(String flag) {
        if (!BeyondStorageConfig.SPEC.isLoaded()) {
            return true;
        }
        return switch (flag) {
            case "enable_silicate_ore" -> BeyondStorageConfig.ENABLE_SILICATE_ORE.get();
            default -> true;
        };
    }

    @Override
    public Stream<BlockPos> getPositions(PlacementContext context, RandomSource random, BlockPos pos) {
        return isFlagEnabled(this.flag) ? Stream.of(pos) : Stream.empty();
    }

    @Override
    public PlacementModifierType<?> type() {
        return ModPlacementModifiers.CONFIG_GATE.get();
    }
}
