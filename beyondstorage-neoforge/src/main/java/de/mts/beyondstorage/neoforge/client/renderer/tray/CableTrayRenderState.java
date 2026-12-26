package de.mts.beyondstorage.neoforge.client.renderer.tray;

import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Reusable render state for {@link CableTrayBlockEntityRenderer}.
 * Holds only a visibility flag and a reference to the cached pre-baked model parts
 * (zero per-frame allocations or copies).
 */
public final class CableTrayRenderState extends BlockEntityRenderState {
    public boolean visible;
    public @Nullable List<BlockStateModelPart> bakedParts;
}
