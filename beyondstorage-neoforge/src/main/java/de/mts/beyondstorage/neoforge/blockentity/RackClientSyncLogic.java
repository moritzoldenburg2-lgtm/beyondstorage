package de.mts.beyondstorage.neoforge.blockentity;

import de.mts.beyondstorage.neoforge.block.TopLoaderGeometry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import org.jspecify.annotations.Nullable;

import java.util.function.BooleanSupplier;

/**
 * FML-free client synchronization & TopLoader validation helper used by
 * {@link ServerRackBlockEntity}. Safe to invoke from headless JUnit 5 tests without booting
 * {@code BlockEntity.<clinit>}.
 */
public final class RackClientSyncLogic {
    public static final byte ANIM_NONE = 0;

    private RackClientSyncLogic() {
    }

    /**
     * Populates a slim client-sync {@link CompoundTag} containing only visual rack state and
     * transient animation events — strictly omitting heavy server-side {@code rack_contents}
     * (all 16 servers' drives & components) and {@code module_ids}.
     */
    public static void writeSlimClientUpdateTag(
            CompoundTag tag,
            long networkId,
            long rackId,
            boolean anchorHost,
            int kvmDeployedMask,
            RackRenderState renderState,
            int animNonce,
            byte animMode,
            RackRenderState.@Nullable SlotVisual animSlot
    ) {
        tag.putLong("network_id", networkId);
        tag.putLong("rack_id", rackId);
        tag.putBoolean("anchor_host", anchorHost);
        tag.putInt("kvm_deployed_mask", kvmDeployedMask);
        RackRenderState.CODEC.encodeStart(NbtOps.INSTANCE, renderState.withoutAnimating())
                .result()
                .ifPresent(nbt -> tag.put("render_state", nbt));
        if (animMode != ANIM_NONE && animSlot != null) {
            tag.putInt("anim_nonce", animNonce);
            tag.putByte("anim_mode", animMode);
            RackRenderState.SlotVisual.CODEC.encodeStart(NbtOps.INSTANCE, animSlot)
                    .result()
                    .ifPresent(nbt -> tag.put("anim_slot", nbt));
        }
    }

    /**
     * Validates whether a Top-Loader drawer is open at {@code baseU}, evaluating purely from
     * {@link RackRenderState} on the client side (where {@code modulesByBaseU} is empty because
     * slim client update tags omit {@code rack_contents}).
     */
    public static boolean isValidOpenTopLoader(
            boolean clientSide,
            int baseU,
            int openDrawerBaseU,
            RackRenderState renderState,
            BooleanSupplier serverPulloutCheck
    ) {
        if (baseU < TopLoaderGeometry.MIN_BASE_U || baseU > TopLoaderGeometry.MAX_BASE_U) {
            return false;
        }
        if (openDrawerBaseU != baseU) {
            return false;
        }
        if (clientSide) {
            RackRenderState.SlotVisual slot = renderState.findSlotAtU(baseU);
            return slot != null && slot.pulloutCapable() && slot.drawerOpen();
        }
        return serverPulloutCheck.getAsBoolean();
    }
}
