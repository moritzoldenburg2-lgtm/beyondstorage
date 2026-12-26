package de.mts.beyondstorage.neoforge.client.renderer;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.benchmark.BenchmarkBottleneck;
import de.mts.beyondstorage.neoforge.benchmark.BenchmarkMode;
import de.mts.beyondstorage.neoforge.block.AbstractCreativeBenchmarkBlock;
import de.mts.beyondstorage.neoforge.client.ui.SharpPanel;
import de.mts.beyondstorage.neoforge.client.ui.StatusBadge;
import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.network.CreativeBenchmarkInspectRequestPayload;
import de.mts.beyondstorage.neoforge.network.CreativeBenchmarkTelemetryPayload;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

/**
 * Zero-frame-formatting crosshair look-at HUD overlay for {@code creative_item_pool} and
 * {@code creative_item_drain}.
 *
 * <p>Polls {@link CreativeBenchmarkInspectRequestPayload} at most once every
 * {@value #POLL_INTERVAL_TICKS} ticks strictly while looking directly at either block — emitting
 * <strong>0 network traffic</strong> otherwise.
 */
public final class CreativeBenchmarkHudOverlay {
    private static final Identifier HUD_LAYER_ID =
            Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "creative_benchmark_hud");
    private static final int POLL_INTERVAL_TICKS = 10;

    private static @Nullable BlockPos hoveredPos;
    private static int ticksSincePoll;
    private static @Nullable CreativeBenchmarkTelemetryPayload latestTelemetry;

    // Zero-frame-formatting cached strings
    private static @Nullable CreativeBenchmarkTelemetryPayload cachedFrom;
    private static String cachedTitle = "";
    private static String cachedRateLine = "";
    private static String cachedStatusText = "";
    private static int cachedStatusColor = UiTokens.TEXT_SECONDARY;
    private static String cachedPeakLine = "";
    private static int cachedBoxWidth = 148;

    private CreativeBenchmarkHudOverlay() {
    }

    public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, HUD_LAYER_ID, CreativeBenchmarkHudOverlay::renderHud);
    }

    public static void applyTelemetry(CreativeBenchmarkTelemetryPayload payload) {
        latestTelemetry = payload;
        rebuildCache(payload);
    }

    public static void clearCache() {
        hoveredPos = null;
        ticksSincePoll = 0;
        latestTelemetry = null;
        cachedFrom = null;
    }

    public static void onClientTickPost(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null || mc.level == null) {
            hoveredPos = null;
            ticksSincePoll = 0;
            return;
        }
        BlockPos target = resolveHoveredPos(mc);
        if (target == null) {
            hoveredPos = null;
            ticksSincePoll = 0;
            return;
        }
        if (!target.equals(hoveredPos)) {
            hoveredPos = target;
            ticksSincePoll = 0;
            ClientPacketDistributor.sendToServer(new CreativeBenchmarkInspectRequestPayload(target));
            return;
        }
        ticksSincePoll++;
        if (ticksSincePoll >= POLL_INTERVAL_TICKS) {
            ticksSincePoll = 0;
            ClientPacketDistributor.sendToServer(new CreativeBenchmarkInspectRequestPayload(target));
        }
    }

    private static @Nullable BlockPos resolveHoveredPos(Minecraft mc) {
        if (mc.level == null || !(mc.hitResult instanceof BlockHitResult bhr) || bhr.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        BlockPos pos = bhr.getBlockPos();
        if (mc.level.getBlockState(pos).getBlock() instanceof AbstractCreativeBenchmarkBlock) {
            return pos;
        }
        return null;
    }

    private static void rebuildCache(CreativeBenchmarkTelemetryPayload p) {
        if (p.equals(cachedFrom)) {
            return;
        }
        cachedFrom = p;
        byte mode = p.mode();
        cachedTitle = I18n.get(mode == BenchmarkMode.DRAIN_SINK
                ? "block.beyondstorage.creative_item_drain"
                : "block.beyondstorage.creative_item_pool");
        cachedRateLine = UiNumberFormatter.formatCompact(p.itemsPerSecond()) + "/s  ("
                + UiNumberFormatter.formatCompact(p.averageBwPerTick()) + " BW/t)";
        cachedPeakLine = I18n.get("beyondstorage.ui.benchmark.kpi_peak") + ": "
                + UiNumberFormatter.formatCompact(p.peakItemsPerSecond()) + "/s";
        cachedStatusText = I18n.get(BenchmarkBottleneck.translationKey(p.bottleneckStatus()));
        cachedStatusColor = BenchmarkBottleneck.semanticColor(p.bottleneckStatus());

        Font font = Minecraft.getInstance().font;
        int w1 = font.width(cachedTitle) + StatusBadge.measureWidth(font, cachedStatusText) + 18;
        int w2 = font.width(cachedRateLine) + 12;
        int w3 = font.width(cachedPeakLine) + 12;
        cachedBoxWidth = Math.max(148, Math.max(w1, Math.max(w2, w3)));
    }

    private static void renderHud(GuiGraphicsExtractor g, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || hoveredPos == null) {
            return;
        }
        CreativeBenchmarkTelemetryPayload payload = latestTelemetry;
        if (payload == null || !hoveredPos.equals(payload.pos())) {
            return;
        }
        Font font = mc.font;
        int boxW = cachedBoxWidth;
        int boxH = 38;
        int x = (mc.getWindow().getGuiScaledWidth() - boxW) / 2;
        int y = mc.getWindow().getGuiScaledHeight() / 2 + 16;

        SharpPanel.drawDeepWindow(g, x, y, boxW, boxH);
        g.text(font, cachedTitle, x + 5, y + 4, UiTokens.TEXT_PRIMARY, false);
        StatusBadge.drawRight(g, font, x + boxW - 4, y + 3, cachedStatusText, cachedStatusColor);
        g.text(font, cachedRateLine, x + 5, y + 16, UiTokens.ACCENT_CYAN, false);
        g.text(font, cachedPeakLine, x + 5, y + 26, UiTokens.TEXT_SECONDARY, false);
    }
}
