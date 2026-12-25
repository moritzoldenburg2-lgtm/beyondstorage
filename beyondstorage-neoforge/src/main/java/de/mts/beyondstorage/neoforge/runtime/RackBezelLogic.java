package de.mts.beyondstorage.neoforge.runtime;

import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * Pure, registry- and {@code ItemStack}-free decision logic for mounting or swapping cosmetic
 * front bezels on installed rack servers.
 */
public final class RackBezelLogic {
    public enum Outcome {
        NOT_A_SERVER,
        NO_OP_IDENTICAL,
        MOUNTED,
        SWAPPED
    }

    public record Result(
            Outcome outcome,
            @Nullable Identifier newBezel,
            @Nullable Identifier returnedBezel,
            boolean consumeHeld
    ) {
    }

    private RackBezelLogic() {
    }

    public static Result evaluate(
            boolean targetIsServer,
            @Nullable Identifier currentBezel,
            Identifier heldBezel,
            boolean creative
    ) {
        Objects.requireNonNull(heldBezel, "heldBezel");
        if (!targetIsServer) {
            return new Result(Outcome.NOT_A_SERVER, null, null, false);
        }
        if (currentBezel != null && currentBezel.equals(heldBezel)) {
            return new Result(Outcome.NO_OP_IDENTICAL, currentBezel, null, false);
        }
        if (currentBezel == null) {
            return new Result(Outcome.MOUNTED, heldBezel, null, !creative);
        }
        return new Result(Outcome.SWAPPED, heldBezel, currentBezel, !creative);
    }
}
