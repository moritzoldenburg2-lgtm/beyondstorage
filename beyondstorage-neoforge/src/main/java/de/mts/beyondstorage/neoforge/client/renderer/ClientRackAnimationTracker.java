package de.mts.beyondstorage.neoforge.client.renderer;

import de.mts.beyondstorage.core.rack.RackModuleKind;
import de.mts.beyondstorage.neoforge.blockentity.RackRenderState;
import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import de.mts.beyondstorage.neoforge.network.KvmOpenTerminalPayload;
import de.mts.beyondstorage.neoforge.runtime.KvmAnimationLogic;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.util.Collections;
import java.util.Iterator;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Tracks strictly the currently animating {@link ServerRackBlockEntity} instances (6-tick slide
 * and 26-tick KVM deploy/retract) plus at most one pending delayed KVM terminal open so idle
 * racks incur zero client-thread tick cost.
 */
public final class ClientRackAnimationTracker {
    private static final Set<ServerRackBlockEntity> ACTIVE =
            Collections.newSetFromMap(new WeakHashMap<>());
    private static final KvmAnimationLogic.PendingKvmOpenTracker PENDING_OPEN =
            new KvmAnimationLogic.PendingKvmOpenTracker();

    private ClientRackAnimationTracker() {
    }

    public static void track(ServerRackBlockEntity rackBe) {
        ACTIVE.add(rackBe);
    }

    public static void scheduleKvmOpen(BlockPos rackPos, int baseU) {
        PENDING_OPEN.schedule(rackPos, baseU);
    }

    public static void cancelPendingKvmOpen() {
        PENDING_OPEN.cancel();
    }

    public static void onClientTickPost(ClientTickEvent.Post event) {
        if (!ACTIVE.isEmpty()) {
            Iterator<ServerRackBlockEntity> it = ACTIVE.iterator();
            while (it.hasNext()) {
                ServerRackBlockEntity rackBe = it.next();
                if (rackBe.isRemoved() || !rackBe.tickClientAnimation()) {
                    it.remove();
                }
            }
        }
        tickPendingKvmOpen();
    }

    private static void tickPendingKvmOpen() {
        KvmAnimationLogic.PendingTarget target = PENDING_OPEN.getTarget();
        if (target == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            PENDING_OPEN.cancel();
            return;
        }
        boolean otherScreenOpen = (mc.screen != null);
        BlockPos pos = target.rackPos();
        double distSqr = mc.player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        boolean valid = false;
        if (mc.level.isLoaded(pos) && mc.level.getBlockEntity(pos) instanceof ServerRackBlockEntity rackBe && !rackBe.isRemoved()) {
            RackRenderState.SlotVisual slot = rackBe.getEffectiveClientRenderState().findSlotAtU(target.baseU());
            valid = (slot != null && slot.moduleKind() == RackModuleKind.TERMINAL);
        }
        KvmAnimationLogic.StepResult result = PENDING_OPEN.tick(distSqr, otherScreenOpen, valid);
        if (result == KvmAnimationLogic.StepResult.TRIGGER_OPEN) {
            PENDING_OPEN.cancel();
            ClientPacketDistributor.sendToServer(new KvmOpenTerminalPayload(pos, target.baseU()));
        }
    }
}
