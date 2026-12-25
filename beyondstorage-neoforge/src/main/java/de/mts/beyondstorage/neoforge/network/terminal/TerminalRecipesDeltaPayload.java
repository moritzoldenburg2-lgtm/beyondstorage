package de.mts.beyondstorage.neoforge.network.terminal;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * S2C pull-delta payload for Tab 3 ({@code RECIPES & KERNELS}). Sent strictly while {@code activeTab == 3}.
 */
public record TerminalRecipesDeltaPayload(
        TerminalHeaderSnapshot header,
        List<RecipeView> recipes
) implements CustomPacketPayload {
    public static final int MAX_RECIPES = 1_024;

    public static final CustomPacketPayload.Type<TerminalRecipesDeltaPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "terminal_recipes_delta"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TerminalRecipesDeltaPayload> STREAM_CODEC =
            StreamCodec.of(TerminalRecipesDeltaPayload::encode, TerminalRecipesDeltaPayload::decode);

    public record RecipeView(
            int recipeId,
            long outputKey,
            Identifier outputId,
            byte outputKind,
            long outputAmount,
            byte executionKind,
            int researchStage,
            int coresRequired,
            int baseCores,
            long effectiveFeCost,
            String sourceLabel
    ) {
        public static void encode(RegistryFriendlyByteBuf buf, RecipeView r) {
            ByteBufCodecs.VAR_INT.encode(buf, r.recipeId);
            ByteBufCodecs.VAR_LONG.encode(buf, r.outputKey);
            Identifier.STREAM_CODEC.encode(buf, r.outputId);
            buf.writeByte(r.outputKind);
            ByteBufCodecs.VAR_LONG.encode(buf, r.outputAmount);
            buf.writeByte(r.executionKind);
            ByteBufCodecs.VAR_INT.encode(buf, r.researchStage);
            ByteBufCodecs.VAR_INT.encode(buf, r.coresRequired);
            ByteBufCodecs.VAR_INT.encode(buf, r.baseCores);
            ByteBufCodecs.VAR_LONG.encode(buf, r.effectiveFeCost);
            ByteBufCodecs.STRING_UTF8.encode(buf, r.sourceLabel);
        }

        public static RecipeView decode(RegistryFriendlyByteBuf buf) {
            return new RecipeView(
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    Identifier.STREAM_CODEC.decode(buf),
                    buf.readByte(),
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    buf.readByte(),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_LONG.decode(buf),
                    ByteBufCodecs.STRING_UTF8.decode(buf)
            );
        }
    }

    public TerminalRecipesDeltaPayload {
        recipes = (recipes.size() > MAX_RECIPES) ? List.copyOf(recipes.subList(0, MAX_RECIPES)) : List.copyOf(recipes);
    }

    private static void encode(RegistryFriendlyByteBuf buf, TerminalRecipesDeltaPayload p) {
        TerminalHeaderSnapshot.encode(buf, p.header);
        ByteBufCodecs.VAR_INT.encode(buf, p.recipes.size());
        for (RecipeView r : p.recipes) {
            RecipeView.encode(buf, r);
        }
    }

    private static TerminalRecipesDeltaPayload decode(RegistryFriendlyByteBuf buf) {
        TerminalHeaderSnapshot header = TerminalHeaderSnapshot.decode(buf);
        int count = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, MAX_RECIPES);
        List<RecipeView> recipes = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            recipes.add(RecipeView.decode(buf));
        }
        return new TerminalRecipesDeltaPayload(header, recipes);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
