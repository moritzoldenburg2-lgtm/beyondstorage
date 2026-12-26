package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Pull-delta server-to-client telemetry payload sent every 5 ticks only while
 * {@code ResearchBayMenu} is open.
 */
public record ResearchBayTelemetryPayload(
        BlockPos pos,
        long networkId,
        boolean online,
        boolean powered,
        boolean hasPortDeficit,
        long effectiveGcuPerSec,
        int researchSpeedBonusBps,
        long kernelRamUsedMb,
        long totalRamMb,
        boolean jobActive,
        boolean jobIsRecipe,
        short jobKernelId,
        int jobRecipeId,
        String jobTargetName,
        long completedGcu,
        long requiredGcu,
        int jobFePerTick,
        boolean hasPreview,
        String previewStationId,
        byte previewEnergyClass,
        byte previewTier,
        boolean previewVirtualizable,
        boolean previewAlreadyResearched,
        byte previewStartStatus,
        long previewRequiredGcu,
        long previewResidentRamMb,
        int previewFeMultiplierBps,
        int previewCpuExponentBps,
        List<RecipeUiEntry> recipes,
        List<KernelUiEntry> kernels
) implements CustomPacketPayload {
    public static final int MAX_RECIPE_ENTRIES = 512;
    public static final int MAX_KERNEL_ENTRIES = 256;

    public static final Type<ResearchBayTelemetryPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "research_bay_telemetry"));

    public record RecipeUiEntry(
            short kernelId,
            String machineName,
            int recipeId,
            String label,
            String outputId,
            long outputAmount,
            long requiredGcu,
            boolean unlocked
    ) {
        public RecipeUiEntry(
                short kernelId,
                int recipeId,
                String label,
                String outputId,
                long outputAmount,
                long requiredGcu,
                boolean unlocked
        ) {
            this(kernelId, "", recipeId, label, outputId, outputAmount, requiredGcu, unlocked);
        }

        public RecipeUiEntry {
            machineName = (machineName == null) ? "" : machineName;
            label = (label == null) ? "" : label;
            outputId = (outputId == null) ? "" : outputId;
        }
    }

    public record KernelUiEntry(
            short kernelId,
            String stationId,
            byte energyClass,
            byte researchTier,
            byte status,
            boolean researched,
            long residentRamMb,
            int feMultiplierBps,
            int unlockedRecipeCount
    ) {
        public KernelUiEntry {
            stationId = (stationId == null) ? "" : stationId;
        }
    }

    public ResearchBayTelemetryPayload {
        jobTargetName = (jobTargetName == null) ? "" : jobTargetName;
        previewStationId = (previewStationId == null) ? "" : previewStationId;
        recipes = (recipes == null) ? List.of() : List.copyOf(recipes);
        kernels = (kernels == null) ? List.of() : List.copyOf(kernels);
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, ResearchBayTelemetryPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public ResearchBayTelemetryPayload decode(RegistryFriendlyByteBuf buf) {
                    BlockPos pos = BlockPos.STREAM_CODEC.decode(buf);
                    long networkId = ByteBufCodecs.VAR_LONG.decode(buf);
                    boolean online = buf.readBoolean();
                    boolean powered = buf.readBoolean();
                    boolean hasPortDeficit = buf.readBoolean();
                    long effectiveGcuPerSec = ByteBufCodecs.VAR_LONG.decode(buf);
                    int researchSpeedBonusBps = ByteBufCodecs.VAR_INT.decode(buf);
                    long kernelRamUsedMb = ByteBufCodecs.VAR_LONG.decode(buf);
                    long totalRamMb = ByteBufCodecs.VAR_LONG.decode(buf);

                    boolean jobActive = buf.readBoolean();
                    boolean jobIsRecipe = buf.readBoolean();
                    short jobKernelId = buf.readShort();
                    int jobRecipeId = ByteBufCodecs.VAR_INT.decode(buf);
                    String jobTargetName = ByteBufCodecs.STRING_UTF8.decode(buf);
                    long completedGcu = ByteBufCodecs.VAR_LONG.decode(buf);
                    long requiredGcu = ByteBufCodecs.VAR_LONG.decode(buf);
                    int jobFePerTick = ByteBufCodecs.VAR_INT.decode(buf);

                    boolean hasPreview = buf.readBoolean();
                    String previewStationId = ByteBufCodecs.STRING_UTF8.decode(buf);
                    byte previewEnergyClass = buf.readByte();
                    byte previewTier = buf.readByte();
                    boolean previewVirtualizable = buf.readBoolean();
                    boolean previewAlreadyResearched = buf.readBoolean();
                    byte previewStartStatus = buf.readByte();
                    long previewRequiredGcu = ByteBufCodecs.VAR_LONG.decode(buf);
                    long previewResidentRamMb = ByteBufCodecs.VAR_LONG.decode(buf);
                    int previewFeMultiplierBps = ByteBufCodecs.VAR_INT.decode(buf);
                    int previewCpuExponentBps = ByteBufCodecs.VAR_INT.decode(buf);

                    int recipeCount = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, MAX_RECIPE_ENTRIES);
                    List<RecipeUiEntry> recipes = new ArrayList<>(recipeCount);
                    for (int i = 0; i < recipeCount; i++) {
                        recipes.add(new RecipeUiEntry(
                                buf.readShort(),
                                ByteBufCodecs.STRING_UTF8.decode(buf),
                                ByteBufCodecs.VAR_INT.decode(buf),
                                ByteBufCodecs.STRING_UTF8.decode(buf),
                                ByteBufCodecs.STRING_UTF8.decode(buf),
                                ByteBufCodecs.VAR_LONG.decode(buf),
                                ByteBufCodecs.VAR_LONG.decode(buf),
                                buf.readBoolean()
                        ));
                    }

                    int kernelCount = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, MAX_KERNEL_ENTRIES);
                    List<KernelUiEntry> kernels = new ArrayList<>(kernelCount);
                    for (int i = 0; i < kernelCount; i++) {
                        kernels.add(new KernelUiEntry(
                                buf.readShort(),
                                ByteBufCodecs.STRING_UTF8.decode(buf),
                                buf.readByte(),
                                buf.readByte(),
                                buf.readByte(),
                                buf.readBoolean(),
                                ByteBufCodecs.VAR_LONG.decode(buf),
                                ByteBufCodecs.VAR_INT.decode(buf),
                                ByteBufCodecs.VAR_INT.decode(buf)
                        ));
                    }

                    return new ResearchBayTelemetryPayload(
                            pos, networkId, online, powered, hasPortDeficit,
                            effectiveGcuPerSec, researchSpeedBonusBps,
                            kernelRamUsedMb, totalRamMb,
                            jobActive, jobIsRecipe, jobKernelId, jobRecipeId,
                            jobTargetName, completedGcu, requiredGcu, jobFePerTick,
                            hasPreview, previewStationId, previewEnergyClass, previewTier,
                            previewVirtualizable, previewAlreadyResearched, previewStartStatus,
                            previewRequiredGcu, previewResidentRamMb,
                            previewFeMultiplierBps, previewCpuExponentBps,
                            recipes, kernels
                    );
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, ResearchBayTelemetryPayload value) {
                    BlockPos.STREAM_CODEC.encode(buf, value.pos());
                    ByteBufCodecs.VAR_LONG.encode(buf, value.networkId());
                    buf.writeBoolean(value.online());
                    buf.writeBoolean(value.powered());
                    buf.writeBoolean(value.hasPortDeficit());
                    ByteBufCodecs.VAR_LONG.encode(buf, value.effectiveGcuPerSec());
                    ByteBufCodecs.VAR_INT.encode(buf, value.researchSpeedBonusBps());
                    ByteBufCodecs.VAR_LONG.encode(buf, value.kernelRamUsedMb());
                    ByteBufCodecs.VAR_LONG.encode(buf, value.totalRamMb());

                    buf.writeBoolean(value.jobActive());
                    buf.writeBoolean(value.jobIsRecipe());
                    buf.writeShort(value.jobKernelId());
                    ByteBufCodecs.VAR_INT.encode(buf, value.jobRecipeId());
                    ByteBufCodecs.STRING_UTF8.encode(buf, value.jobTargetName());
                    ByteBufCodecs.VAR_LONG.encode(buf, value.completedGcu());
                    ByteBufCodecs.VAR_LONG.encode(buf, value.requiredGcu());
                    ByteBufCodecs.VAR_INT.encode(buf, value.jobFePerTick());

                    buf.writeBoolean(value.hasPreview());
                    ByteBufCodecs.STRING_UTF8.encode(buf, value.previewStationId());
                    buf.writeByte(value.previewEnergyClass());
                    buf.writeByte(value.previewTier());
                    buf.writeBoolean(value.previewVirtualizable());
                    buf.writeBoolean(value.previewAlreadyResearched());
                    buf.writeByte(value.previewStartStatus());
                    ByteBufCodecs.VAR_LONG.encode(buf, value.previewRequiredGcu());
                    ByteBufCodecs.VAR_LONG.encode(buf, value.previewResidentRamMb());
                    ByteBufCodecs.VAR_INT.encode(buf, value.previewFeMultiplierBps());
                    ByteBufCodecs.VAR_INT.encode(buf, value.previewCpuExponentBps());

                    int recipeCount = Math.min(value.recipes().size(), MAX_RECIPE_ENTRIES);
                    ByteBufCodecs.VAR_INT.encode(buf, recipeCount);
                    for (int i = 0; i < recipeCount; i++) {
                        RecipeUiEntry r = value.recipes().get(i);
                        buf.writeShort(r.kernelId());
                        ByteBufCodecs.STRING_UTF8.encode(buf, r.machineName());
                        ByteBufCodecs.VAR_INT.encode(buf, r.recipeId());
                        ByteBufCodecs.STRING_UTF8.encode(buf, r.label());
                        ByteBufCodecs.STRING_UTF8.encode(buf, r.outputId());
                        ByteBufCodecs.VAR_LONG.encode(buf, r.outputAmount());
                        ByteBufCodecs.VAR_LONG.encode(buf, r.requiredGcu());
                        buf.writeBoolean(r.unlocked());
                    }

                    int kernelCount = Math.min(value.kernels().size(), MAX_KERNEL_ENTRIES);
                    ByteBufCodecs.VAR_INT.encode(buf, kernelCount);
                    for (int i = 0; i < kernelCount; i++) {
                        KernelUiEntry k = value.kernels().get(i);
                        buf.writeShort(k.kernelId());
                        ByteBufCodecs.STRING_UTF8.encode(buf, k.stationId());
                        buf.writeByte(k.energyClass());
                        buf.writeByte(k.researchTier());
                        buf.writeByte(k.status());
                        buf.writeBoolean(k.researched());
                        ByteBufCodecs.VAR_LONG.encode(buf, k.residentRamMb());
                        ByteBufCodecs.VAR_INT.encode(buf, k.feMultiplierBps());
                        ByteBufCodecs.VAR_INT.encode(buf, k.unlockedRecipeCount());
                    }
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
