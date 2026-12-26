package de.mts.beyondstorage.neoforge.network.terminal;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.menu.TerminalMenu;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S action payload for {@link TerminalMenu} covering all 4 tabs and the crafting request modal.
 */
public record TerminalActionPayload(
        byte action,
        long primaryId,
        long secondaryAmount,
        int intArg,
        boolean boolArg
) implements CustomPacketPayload {
    public static final byte SWITCH_TAB = 1;
    public static final byte STORAGE_EXTRACT = 2;
    public static final byte STORAGE_INSERT_CARRIED = 3;
    public static final byte REQUEST_CRAFT_PLAN = 4;
    public static final byte CONFIRM_CRAFT_PLAN = 5;
    public static final byte CANCEL_CRAFT_PLAN_REQUEST = 6;
    public static final byte START_PINNED_PLAN = 7;
    public static final byte UNPIN_PLAN = 8;
    public static final byte CANCEL_JOB = 9;
    public static final byte ACTION_PIN_CRAFT_PLAN = 10;
    public static final byte ACTION_CLEAR_CRAFTING_GRID = 11;
    public static final byte ACTION_TOGGLE_CRAFT_REFILL = 12;
    public static final byte ACTION_OPEN_ROUTER_OVERLAY = 13;

    public static final int EXTRACT_FULL_STACK = 0;
    public static final int EXTRACT_HALF_STACK = 1;
    public static final int EXTRACT_SINGLE = 2;
    public static final int EXTRACT_TO_INVENTORY = 3;

    public static final CustomPacketPayload.Type<TerminalActionPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "terminal_action_v2"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TerminalActionPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.BYTE, TerminalActionPayload::action,
                    ByteBufCodecs.VAR_LONG, TerminalActionPayload::primaryId,
                    ByteBufCodecs.VAR_LONG, TerminalActionPayload::secondaryAmount,
                    ByteBufCodecs.VAR_INT, TerminalActionPayload::intArg,
                    ByteBufCodecs.BOOL, TerminalActionPayload::boolArg,
                    TerminalActionPayload::new
            );

    public static TerminalActionPayload switchTab(int tabIndex) {
        return new TerminalActionPayload(SWITCH_TAB, 0L, 0L, tabIndex, false);
    }

    public static TerminalActionPayload storageExtract(long resourceKey, int mode) {
        return new TerminalActionPayload(STORAGE_EXTRACT, resourceKey, 0L, mode, false);
    }

    public static TerminalActionPayload storageInsertCarried(boolean singleItem) {
        return new TerminalActionPayload(STORAGE_INSERT_CARRIED, 0L, 0L, 0, singleItem);
    }

    public static TerminalActionPayload requestCraftPlan(long targetKey, long targetAmount) {
        return new TerminalActionPayload(REQUEST_CRAFT_PLAN, targetKey, targetAmount, 0, false);
    }

    public static TerminalActionPayload confirmCraftPlan(long requestId, boolean pinInRam) {
        return new TerminalActionPayload(CONFIRM_CRAFT_PLAN, requestId, 0L, 0, pinInRam);
    }

    public static TerminalActionPayload pinCraftPlan(long requestId) {
        return new TerminalActionPayload(ACTION_PIN_CRAFT_PLAN, requestId, 0L, 0, false);
    }

    public static TerminalActionPayload cancelCraftPlanRequest(long requestId) {
        return new TerminalActionPayload(CANCEL_CRAFT_PLAN_REQUEST, requestId, 0L, 0, false);
    }

    public static TerminalActionPayload startPinnedPlan(long planId) {
        return new TerminalActionPayload(START_PINNED_PLAN, planId, 0L, 0, false);
    }

    public static TerminalActionPayload unpinPlan(long planId) {
        return new TerminalActionPayload(UNPIN_PLAN, planId, 0L, 0, false);
    }

    public static TerminalActionPayload cancelJob(long jobId) {
        return new TerminalActionPayload(CANCEL_JOB, jobId, 0L, 0, false);
    }

    public static TerminalActionPayload clearCraftingGrid() {
        return new TerminalActionPayload(ACTION_CLEAR_CRAFTING_GRID, 0L, 0L, 0, false);
    }

    public static TerminalActionPayload toggleCraftRefill(boolean enabled) {
        return new TerminalActionPayload(ACTION_TOGGLE_CRAFT_REFILL, 0L, 0L, 0, enabled);
    }

    public static TerminalActionPayload openRouterOverlay(long routerModuleId) {
        return new TerminalActionPayload(ACTION_OPEN_ROUTER_OVERLAY, routerModuleId, 0L, 0, false);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleOnServer(TerminalActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (!(player.containerMenu instanceof TerminalMenu menu)) {
                return;
            }
            if (!menu.stillValid(player)) {
                return;
            }
            menu.handleAction(player, payload);
        });
    }
}
