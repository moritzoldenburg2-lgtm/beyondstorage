package de.mts.beyondstorage.neoforge.client.renderer;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.block.TopLoaderDrawerBlock;
import de.mts.beyondstorage.neoforge.block.TopLoaderGeometry;
import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import de.mts.beyondstorage.neoforge.blockentity.TopLoaderDrawerBlockEntity;
import de.mts.beyondstorage.neoforge.blockentity.TopLoaderRenderState;
import de.mts.beyondstorage.neoforge.client.network.ClientPayloadHandlers;
import de.mts.beyondstorage.neoforge.client.ui.SharpPanel;
import de.mts.beyondstorage.neoforge.client.ui.TelemetryBar;
import de.mts.beyondstorage.neoforge.client.ui.UiNumberFormatter;
import de.mts.beyondstorage.neoforge.client.ui.UiTokens;
import de.mts.beyondstorage.neoforge.hardware.HardwareLookup;
import de.mts.beyondstorage.neoforge.network.TopLoaderGridTelemetryPayload;
import de.mts.beyondstorage.neoforge.network.TopLoaderInspectPayload;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ShapeRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ExtractBlockOutlineRenderStateEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

/**
 * Diegetic 3D bay outline highlight + zero-frame-formatting crosshair HUD tooltip for the extended
 * 4U 60-bay {@code toploader_drawer}.
 *
 * <p>Polls {@link TopLoaderInspectPayload.Request} strictly while looking directly at a drawer bay,
 * at most once every {@value #POLL_INTERVAL_TICKS} ticks (or immediately when the targeted
 * {@code (pos, slotIndex)} changes) — emitting <strong>0 network traffic</strong> otherwise.
 */
public final class TopLoaderClientOverlay {
    private static final Identifier HUD_LAYER_ID =
            Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "toploader_hud");
    private static final int POLL_INTERVAL_TICKS = 10;

    // Crosshair poll state
    private static @Nullable BlockPos hoveredPos;
    private static int hoveredSlot = -1;
    private static int ticksSincePoll;

    // Latest inspect snapshot cache
    private static @Nullable TopLoaderInspectPayload latestInspect;
    private static long inspectRevision = -1L;

    // Zero-frame-formatting HUD string cache (recomputed only when (pos, slot, revision) changes)
    private static @Nullable BlockPos cachedTextPos;
    private static int cachedTextSlot = -1;
    private static long cachedTextRevision = -1L;
    private static String cachedTitleLine = "";
    private static String cachedSubLine = "";
    private static int cachedAccentColor = UiTokens.ACCENT_CYAN;
    private static double cachedFillRatio;
    private static boolean cachedHasBar;
    private static int cachedBoxWidth;

    private TopLoaderClientOverlay() {
    }

    public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, HUD_LAYER_ID, TopLoaderClientOverlay::renderHud);
    }

    public static void applyInspectPayload(TopLoaderInspectPayload payload) {
        latestInspect = payload;
        inspectRevision = payload.revision();
    }

    public static void clearCache() {
        hoveredPos = null;
        hoveredSlot = -1;
        ticksSincePoll = 0;
        latestInspect = null;
        inspectRevision = -1L;
        cachedTextPos = null;
        cachedTextSlot = -1;
        cachedTextRevision = -1L;
    }

    public static void onClientTickPost(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null || mc.level == null) {
            hoveredPos = null;
            hoveredSlot = -1;
            ticksSincePoll = 0;
            return;
        }
        TargetBay target = resolveTargetedBay(mc.level, mc.hitResult);
        if (target == null) {
            hoveredPos = null;
            hoveredSlot = -1;
            ticksSincePoll = 0;
            return;
        }
        boolean targetChanged = !target.pos().equals(hoveredPos) || target.slotIndex() != hoveredSlot;
        if (targetChanged) {
            hoveredPos = target.pos();
            hoveredSlot = target.slotIndex();
            ticksSincePoll = 0;
            ClientPacketDistributor.sendToServer(new TopLoaderInspectPayload.Request(target.pos()));
            return;
        }
        ticksSincePoll++;
        if (ticksSincePoll >= POLL_INTERVAL_TICKS) {
            ticksSincePoll = 0;
            ClientPacketDistributor.sendToServer(new TopLoaderInspectPayload.Request(target.pos()));
        }
    }

    public static void onExtractBlockOutline(ExtractBlockOutlineRenderStateEvent event) {
        BlockState state = event.getBlockState();
        if (!(state.getBlock() instanceof TopLoaderDrawerBlock)) {
            return;
        }
        BlockHitResult hitResult = event.getHitResult();
        if (hitResult.getDirection() != Direction.UP) {
            return;
        }
        Direction facing = state.getValue(TopLoaderDrawerBlock.FACING);
        int baseU = state.getValue(TopLoaderDrawerBlock.BASE_U);
        BlockPos pos = event.getBlockPos();
        Vec3 loc = hitResult.getLocation();
        int slotIndex = TopLoaderGeometry.raycastBay(
                facing,
                baseU,
                loc.x - pos.getX(),
                loc.y - pos.getY(),
                loc.z - pos.getZ(),
                Direction.UP
        );
        if (slotIndex < 0) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        ClientLevel level = event.getLevel();
        if (!(level.getBlockEntity(pos) instanceof TopLoaderDrawerBlockEntity drawerBe)) {
            return;
        }

        TopLoaderRenderState rs = drawerBe.getEffectiveClientRenderState();
        int argbColor = resolveHighlightColor(level, pos, rs, slotIndex, player.getMainHandItem());
        AABB box = TopLoaderGeometry.bayTopHighlightBox(facing, baseU, slotIndex);
        VoxelShape targetShape = Shapes.create(box);

        event.addCustomRenderer((outlineState, buffer, poseStack, translucentPass, levelRenderState) -> {
            if (translucentPass) {
                return false;
            }
            Vec3 cam = levelRenderState.cameraRenderState.pos;
            float lineWidth = Minecraft.getInstance().gameRenderer.getGameRenderState().windowRenderState.appropriateLineWidth;
            ShapeRenderer.renderShape(
                    poseStack,
                    buffer.getBuffer(RenderTypes.lines()),
                    targetShape,
                    pos.getX() - cam.x,
                    pos.getY() - cam.y,
                    pos.getZ() - cam.z,
                    argbColor,
                    lineWidth
            );
            return false;
        });
    }

    private static int resolveHighlightColor(
            ClientLevel level,
            BlockPos drawerPos,
            TopLoaderRenderState rs,
            int slotIndex,
            ItemStack held
    ) {
        if (!rs.isBayAddressed(slotIndex)) {
            return UiTokens.STATUS_CRIMSON;
        }
        boolean occupied = rs.driveKindAt(slotIndex) != TopLoaderRenderState.DRIVE_EMPTY;
        if (occupied || held.isEmpty()) {
            return UiTokens.ACCENT_CYAN;
        }
        Identifier driveId = BuiltInRegistries.ITEM.getKey(held.getItem());
        HardwareLookup lookup = HardwareLookup.fromRegistry(level.registryAccess());
        if (ServerRackBlockEntity.isNvmeDrive(driveId, lookup)
                || !ServerRackBlockEntity.isAllowedTopLoaderDrive(driveId, lookup)) {
            return UiTokens.STATUS_CRIMSON;
        }
        if (ServerRackBlockEntity.isSasDrive(driveId, lookup)) {
            TopLoaderGridTelemetryPayload grid = ClientPayloadHandlers.consumeCachedTopLoaderTelemetry(drawerPos);
            if (grid != null && grid.usedSasPorts() >= grid.totalSasPorts()) {
                return UiTokens.STATUS_CRIMSON;
            }
        }
        return UiTokens.STATUS_EMERALD;
    }

    private static void renderHud(GuiGraphicsExtractor g, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null || mc.level == null) {
            return;
        }
        BlockPos pos = hoveredPos;
        int slotIndex = hoveredSlot;
        if (pos == null || slotIndex < 0) {
            return;
        }
        if (!(mc.level.getBlockEntity(pos) instanceof TopLoaderDrawerBlockEntity drawerBe)) {
            return;
        }

        Font font = mc.font;
        if (!pos.equals(cachedTextPos) || slotIndex != cachedTextSlot || inspectRevision != cachedTextRevision) {
            rebuildHudCache(font, pos, slotIndex, drawerBe.getEffectiveClientRenderState());
        }

        int panelX = g.guiWidth() / 2 + 12;
        int panelY = g.guiHeight() / 2 - 12;
        int panelH = cachedHasBar ? 27 : (cachedSubLine.isEmpty() ? 16 : 24);
        int panelW = cachedBoxWidth;

        SharpPanel.draw(g, panelX, panelY, panelW, panelH, UiTokens.BG_DEEP, cachedAccentColor, false);
        g.text(font, cachedTitleLine, panelX + 5, panelY + 4, cachedAccentColor, false);
        if (!cachedSubLine.isEmpty()) {
            g.text(font, cachedSubLine, panelX + 5, panelY + 13, UiTokens.TEXT_PRIMARY, false);
        }
        if (cachedHasBar) {
            TelemetryBar.drawSimple(g, panelX + 5, panelY + 22, panelW - 10, 3, cachedFillRatio, cachedAccentColor);
        }
    }

    private static void rebuildHudCache(
            Font font,
            BlockPos pos,
            int slotIndex,
            TopLoaderRenderState rs
    ) {
        cachedTextPos = pos;
        cachedTextSlot = slotIndex;
        cachedTextRevision = inspectRevision;
        int bayNum = slotIndex + 1;

        TopLoaderInspectPayload inspect = (latestInspect != null && latestInspect.drawerPos().equals(pos))
                ? latestInspect
                : null;
        int activePorts = (inspect != null) ? inspect.activePortCount() : rs.activePortCount();

        if (slotIndex >= activePorts) {
            cachedTitleLine = I18n.get("beyondstorage.ui.toploader.hud_no_port", bayNum);
            cachedSubLine = "";
            cachedAccentColor = UiTokens.STATUS_CRIMSON;
            cachedFillRatio = 0.0;
            cachedHasBar = false;
            cachedBoxWidth = Math.max(88, font.width(cachedTitleLine) + 10);
            return;
        }

        TopLoaderInspectPayload.BayInspectEntry found = null;
        if (inspect != null) {
            for (TopLoaderInspectPayload.BayInspectEntry entry : inspect.entries()) {
                if (Byte.toUnsignedInt(entry.bayIndex()) == slotIndex) {
                    found = entry;
                    break;
                }
            }
        }

        if (found != null) {
            Item item = BuiltInRegistries.ITEM.getValue(found.driveItemId());
            String driveName = (item != null && item != net.minecraft.world.item.Items.AIR)
                    ? I18n.get(item.getDescriptionId())
                    : found.driveItemId().getPath();
            boolean isFluid = found.driveItemId().getPath().contains("_fluid_");
            String usedStr = isFluid
                    ? UiNumberFormatter.formatBucketsFromMb(found.usedAmount())
                    : UiNumberFormatter.formatCompact(found.usedAmount());
            String capStr = isFluid
                    ? UiNumberFormatter.formatBucketsFromMb(found.capacity())
                    : UiNumberFormatter.formatCompact(found.capacity());
            cachedTitleLine = "Bay #" + bayNum + ": " + driveName;
            cachedSubLine = "[" + usedStr + " / " + capStr + "]";
            cachedFillRatio = (found.capacity() > 0L)
                    ? Math.clamp((double) found.usedAmount() / (double) found.capacity(), 0.0, 1.0)
                    : 0.0;
            cachedAccentColor = cachedFillRatio >= 0.95
                    ? UiTokens.STATUS_CRIMSON
                    : (cachedFillRatio >= 0.80 ? UiTokens.STATUS_AMBER : UiTokens.STATUS_EMERALD);
            cachedHasBar = true;
            cachedBoxWidth = Math.max(104, Math.max(font.width(cachedTitleLine), font.width(cachedSubLine)) + 10);
            return;
        }

        byte kind = rs.driveKindAt(slotIndex);
        if (kind == TopLoaderRenderState.DRIVE_EMPTY) {
            cachedTitleLine = I18n.get("beyondstorage.ui.toploader.hud_empty", bayNum);
            cachedSubLine = "";
            cachedAccentColor = UiTokens.ACCENT_CYAN;
            cachedFillRatio = 0.0;
            cachedHasBar = false;
            cachedBoxWidth = Math.max(82, font.width(cachedTitleLine) + 10);
        } else {
            cachedTitleLine = "Bay #" + bayNum;
            cachedSubLine = "...";
            cachedAccentColor = UiTokens.STATUS_EMERALD;
            cachedFillRatio = 0.0;
            cachedHasBar = false;
            cachedBoxWidth = Math.max(72, font.width(cachedTitleLine) + 10);
        }
    }

    private static @Nullable TargetBay resolveTargetedBay(ClientLevel level, @Nullable HitResult hitResult) {
        if (!(hitResult instanceof BlockHitResult bhr) || bhr.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        if (bhr.getDirection() != Direction.UP) {
            return null;
        }
        BlockPos pos = bhr.getBlockPos();
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof TopLoaderDrawerBlock)) {
            return null;
        }
        Direction facing = state.getValue(TopLoaderDrawerBlock.FACING);
        int baseU = state.getValue(TopLoaderDrawerBlock.BASE_U);
        Vec3 loc = bhr.getLocation();
        int slotIndex = TopLoaderGeometry.raycastBay(
                facing,
                baseU,
                loc.x - pos.getX(),
                loc.y - pos.getY(),
                loc.z - pos.getZ(),
                Direction.UP
        );
        return (slotIndex >= 0) ? new TargetBay(pos.immutable(), slotIndex) : null;
    }

    private record TargetBay(BlockPos pos, int slotIndex) {
    }
}
