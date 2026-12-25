package de.mts.beyondstorage.neoforge.client.renderer;

import de.mts.beyondstorage.neoforge.blockentity.ServerRackBlockEntity;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.Collections;
import java.util.Iterator;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Tracks strictly the currently animating {@link ServerRackBlockEntity} instances (6-tick slide)
 * so idle racks incur zero main-thread/client-thread tick cost.
 */
public final class ClientRackAnimationTracker {
    private static final Set<ServerRackBlockEntity> ACTIVE =
            Collections.newSetFromMap(new WeakHashMap<>());

    private ClientRackAnimationTracker() {
    }

    public static void track(ServerRackBlockEntity rackBe) {
        ACTIVE.add(rackBe);
    }

    public static void onClientTickPost(ClientTickEvent.Post event) {
        if (ACTIVE.isEmpty()) {
            return;
        }
        Iterator<ServerRackBlockEntity> it = ACTIVE.iterator();
        while (it.hasNext()) {
            ServerRackBlockEntity rackBe = it.next();
            if (rackBe.isRemoved() || !rackBe.tickClientAnimation()) {
                it.remove();
            }
        }
    }
}
