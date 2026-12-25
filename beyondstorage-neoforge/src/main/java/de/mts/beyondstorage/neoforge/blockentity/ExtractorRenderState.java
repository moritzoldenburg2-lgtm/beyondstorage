package de.mts.beyondstorage.neoforge.blockentity;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.mts.beyondstorage.neoforge.runtime.ExtractorRecipeCatalog;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.model.data.ModelProperty;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Immutable client-side render snapshot for {@code condensate_extractor}, passed via
 * {@link #PROPERTY} to {@code CondensateExtractorDynamicModel} with zero BER overhead.
 */
public record ExtractorRenderState(List<PillarVisual> pillars) {
    public static final ModelProperty<ExtractorRenderState> PROPERTY = new ModelProperty<>();

    public static final int TIER_COLOR_T3 = 0xFFD4A745;
    public static final int TIER_COLOR_T4 = 0xFF22D3EE;
    public static final int TIER_COLOR_T5 = 0xFFA855F7;
    public static final int TIER_COLOR_T6 = 0xFFF43F5E;

    public static final int FLUID_COLOR_MONOSILICON = 0xFFCBD5E1;
    public static final int FLUID_COLOR_PHOTONIC = 0xFFA855F7;
    public static final int FLUID_COLOR_COOLANT = 0xFF06B6D4;

    public static final PillarVisual EMPTY_PILLAR = new PillarVisual(false, 0xFF1A1E26, 0xFF1A1E26, false);

    public static final ExtractorRenderState DEFAULT = new ExtractorRenderState(List.of(
            EMPTY_PILLAR, EMPTY_PILLAR, EMPTY_PILLAR, EMPTY_PILLAR
    ));

    public static final Codec<PillarVisual> PILLAR_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.fieldOf("installed").forGetter(PillarVisual::installed),
            Codec.INT.fieldOf("tier_argb").forGetter(PillarVisual::tierAccentArgb),
            Codec.INT.fieldOf("fluid_argb").forGetter(PillarVisual::fluidArgb),
            Codec.BOOL.fieldOf("active").forGetter(PillarVisual::active)
    ).apply(instance, PillarVisual::new));

    public static final Codec<ExtractorRenderState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            PILLAR_CODEC.listOf(0, 4).fieldOf("pillars").forGetter(ExtractorRenderState::pillars)
    ).apply(instance, ExtractorRenderState::new));

    public ExtractorRenderState {
        if (pillars.size() != 4) {
            PillarVisual[] padded = new PillarVisual[]{EMPTY_PILLAR, EMPTY_PILLAR, EMPTY_PILLAR, EMPTY_PILLAR};
            for (int i = 0; i < Math.min(4, pillars.size()); i++) {
                padded[i] = pillars.get(i);
            }
            pillars = List.of(padded);
        } else {
            pillars = List.copyOf(pillars);
        }
    }

    public PillarVisual pillar(int index) {
        return (index >= 0 && index < 4) ? this.pillars.get(index) : EMPTY_PILLAR;
    }

    public static int tierColorForCoreId(@Nullable Identifier coreId) {
        if (coreId == null || !"beyondstorage".equals(coreId.getNamespace())) {
            return 0xFF1A1E26;
        }
        return switch (coreId.getPath()) {
            case "extractor_core_t3" -> TIER_COLOR_T3;
            case "extractor_core_t4" -> TIER_COLOR_T4;
            case "extractor_core_t5" -> TIER_COLOR_T5;
            case "extractor_core_t6" -> TIER_COLOR_T6;
            default -> 0xFF1A1E26;
        };
    }

    public static int fluidColorForId(@Nullable Identifier fluidId) {
        if (ExtractorRecipeCatalog.DOPED_PHOTONIC_FLUID.equals(fluidId)) {
            return FLUID_COLOR_PHOTONIC;
        }
        if (ExtractorRecipeCatalog.DIELECTRIC_COOLANT.equals(fluidId)) {
            return FLUID_COLOR_COOLANT;
        }
        return FLUID_COLOR_MONOSILICON;
    }

    public record PillarVisual(boolean installed, int tierAccentArgb, int fluidArgb, boolean active) {
    }
}
