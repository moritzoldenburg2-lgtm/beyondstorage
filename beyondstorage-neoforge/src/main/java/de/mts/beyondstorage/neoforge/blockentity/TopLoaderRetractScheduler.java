package de.mts.beyondstorage.neoforge.blockentity;

import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Zero-{@code BlockEntityTicker} server-side scheduler that finishes intentional 8-tick
 * {@code toploader_drawer} retractions after the client slide animation completes.
 *
 * <p>Flushes all pending retractions immediately on {@link ServerStoppingEvent} so no
 * mid-retract proxy block is ever persisted to disk.
 */
@EventBusSubscriber(modid = BeyondStorageMod.MOD_ID)
public final class TopLoaderRetractScheduler {
    private static final CountdownQueue QUEUE = new CountdownQueue();

    private TopLoaderRetractScheduler() {
    }

    public static void schedule(ServerLevel level, BlockPos rackPos, int delayTicks) {
        if (delayTicks <= 0) {
            if (level.isLoaded(rackPos) && level.getBlockEntity(rackPos) instanceof ServerRackBlockEntity rackBe) {
                rackBe.retractDrawerImmediate(level);
            }
            return;
        }
        QUEUE.enqueue(level.dimension(), rackPos.immutable(), delayTicks);
    }

    public static void cancel(ServerLevel level, BlockPos rackPos) {
        QUEUE.cancel(level.dimension(), rackPos);
    }

    @SubscribeEvent
    public static void onServerTickPost(ServerTickEvent.Post event) {
        if (QUEUE.isEmpty()) {
            return;
        }
        List<PendingEntry> ready = QUEUE.tickAndDrainReady();
        if (ready.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        for (PendingEntry entry : ready) {
            ServerLevel level = server.getLevel(entry.dimension());
            if (level != null
                    && level.isLoaded(entry.rackPos())
                    && level.getBlockEntity(entry.rackPos()) instanceof ServerRackBlockEntity rackBe) {
                rackBe.retractDrawerImmediate(level);
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        List<PendingEntry> remaining = QUEUE.drainAll();
        if (remaining.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        for (PendingEntry entry : remaining) {
            ServerLevel level = server.getLevel(entry.dimension());
            if (level != null
                    && level.isLoaded(entry.rackPos())
                    && level.getBlockEntity(entry.rackPos()) instanceof ServerRackBlockEntity rackBe) {
                rackBe.retractDrawerImmediate(level);
            }
        }
    }

    public record PendingEntry(ResourceKey<Level> dimension, BlockPos rackPos) {
    }

    /**
     * Pure, FML-free countdown queue for headless JUnit 5 verification of 8-tick retract scheduling.
     */
    public static final class CountdownQueue {
        private static final class MutableEntry {
            final ResourceKey<Level> dimension;
            final BlockPos rackPos;
            int ticksRemaining;

            MutableEntry(ResourceKey<Level> dimension, BlockPos rackPos, int ticksRemaining) {
                this.dimension = dimension;
                this.rackPos = rackPos;
                this.ticksRemaining = ticksRemaining;
            }
        }

        private final List<MutableEntry> entries = new ArrayList<>();

        public void enqueue(ResourceKey<Level> dimension, BlockPos rackPos, int delayTicks) {
            BlockPos immutablePos = rackPos.immutable();
            for (MutableEntry existing : this.entries) {
                if (existing.dimension.equals(dimension) && existing.rackPos.equals(immutablePos)) {
                    existing.ticksRemaining = Math.max(0, delayTicks);
                    return;
                }
            }
            this.entries.add(new MutableEntry(dimension, immutablePos, Math.max(0, delayTicks)));
        }

        public void cancel(ResourceKey<Level> dimension, BlockPos rackPos) {
            this.entries.removeIf(e -> e.dimension.equals(dimension) && e.rackPos.equals(rackPos));
        }

        public boolean isEmpty() {
            return this.entries.isEmpty();
        }

        public int size() {
            return this.entries.size();
        }

        public List<PendingEntry> tickAndDrainReady() {
            if (this.entries.isEmpty()) {
                return List.of();
            }
            List<PendingEntry> ready = null;
            Iterator<MutableEntry> it = this.entries.iterator();
            while (it.hasNext()) {
                MutableEntry entry = it.next();
                entry.ticksRemaining--;
                if (entry.ticksRemaining <= 0) {
                    if (ready == null) {
                        ready = new ArrayList<>(2);
                    }
                    ready.add(new PendingEntry(entry.dimension, entry.rackPos));
                    it.remove();
                }
            }
            return (ready == null) ? List.of() : ready;
        }

        public List<PendingEntry> drainAll() {
            if (this.entries.isEmpty()) {
                return List.of();
            }
            List<PendingEntry> out = new ArrayList<>(this.entries.size());
            for (MutableEntry entry : this.entries) {
                out.add(new PendingEntry(entry.dimension, entry.rackPos));
            }
            this.entries.clear();
            return out;
        }
    }
}
