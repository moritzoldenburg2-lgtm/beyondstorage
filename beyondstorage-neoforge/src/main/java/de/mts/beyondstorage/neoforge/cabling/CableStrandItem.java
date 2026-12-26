package de.mts.beyondstorage.neoforge.cabling;

import de.mts.beyondstorage.core.cabling.CablePalette;
import de.mts.beyondstorage.core.cabling.CableSpec;
import de.mts.beyondstorage.core.cabling.StrandDomain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Structured cable strand item bound to a single canonical {@link CablePalette} specification.
 *
 * <ul>
 *     <li>Right-click on a {@link CableTrayBlock}: places a single strand.</li>
 *     <li>Shift + Right-click on start tray, then end tray: pulls 1 strand along the shortest BFS tray path.</li>
 *     <li>Shift + Sprint + Right-click on end tray: performs a Parallel Bulk-Pull of up to
 *         {@value TrayPullPathfinder#DEFAULT_BULK_PULL_COUNT} lanes simultaneously.</li>
 * </ul>
 */
public class CableStrandItem extends Item {
    private static final int COLOR_DOMAIN_POWER = 0xE11D48;
    private static final int COLOR_DOMAIN_DC = 0xF59E0B;
    private static final int COLOR_DOMAIN_COPPER = 0x38BDF8;
    private static final int COLOR_DOMAIN_DAC = 0x94A3B8;
    private static final int COLOR_DOMAIN_FIBER = 0x22D3EE;
    private static final int COLOR_HINT = 0x9CA3AF;

    private record PendingPull(ResourceKey<Level> dimension, BlockPos startPos, Direction startFace, short paletteId) {
    }

    private static final Map<UUID, PendingPull> PENDING_PULLS = new ConcurrentHashMap<>();

    private final String cableId;
    private final short paletteId;

    public CableStrandItem(Item.Properties properties, String cableId) {
        super(properties);
        this.cableId = Objects.requireNonNull(cableId, "cableId");
        this.paletteId = CableTypeRegistry.getPaletteId(cableId);
        if (this.paletteId == CablePalette.EMPTY_PALETTE_ID) {
            throw new IllegalArgumentException("Unknown cable palette id: " + cableId);
        }
    }

    public String getCableId() {
        return this.cableId;
    }

    public short getPaletteId() {
        return this.paletteId;
    }

    public @Nullable CableSpec getSpec() {
        return CablePalette.byPaletteId(this.paletteId);
    }

    public static void clearPendingPull(UUID playerId) {
        PENDING_PULLS.remove(playerId);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            TooltipDisplay display,
            Consumer<Component> adder,
            TooltipFlag flag
    ) {
        CableSpec spec = getSpec();
        if (spec == null) {
            return;
        }
        adder.accept(Component.literal(formatSpeedLabel(spec) + " | " + formatDomainLabel(spec.domain()))
                .withColor(colorForDomain(spec.domain())));
        adder.accept(Component.literal(formatEmiNote(spec.domain())).withColor(COLOR_HINT));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        if (level.getBlockEntity(pos) instanceof CableTrayBlockEntity trayBe) {
            if (level.isClientSide()) {
                return InteractionResult.SUCCESS;
            }
            InteractionHand hand = context.getHand();
            ItemStack stack = context.getItemInHand();
            Direction clickedFace = context.getClickedFace();

            if (player.isShiftKeyDown()) {
                return handlePullInteraction(level, pos, trayBe, player, hand, stack.getItem(), clickedFace);
            }

            // Single-block placement clears any stale pull anchor.
            PENDING_PULLS.remove(player.getUUID());
            int slot = trayBe.placeSingleStrand(this.paletteId, clickedFace);
            if (slot < 0) {
                player.sendOverlayMessage(Component.literal("Cable Tray full (8/8 lanes occupied)"));
                return InteractionResult.SUCCESS;
            }
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            level.playSound(null, pos, SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 0.7f, 1.25f);
            player.sendOverlayMessage(Component.literal(
                    "Installed " + this.cableId + " in lane " + (slot + 1)
                            + " (" + trayBe.countOccupiedStrands() + "/8)"
            ));
            return InteractionResult.SUCCESS;
        }

        // FIX 1: Standalone placement outside Cable Trays.
        if (!player.isShiftKeyDown()) {
            PENDING_PULLS.remove(player.getUUID());
        }
        net.minecraft.world.item.context.BlockPlaceContext placeCtx =
                new net.minecraft.world.item.context.BlockPlaceContext(context);
        if (!placeCtx.canPlace()) {
            return InteractionResult.PASS;
        }
        BlockPos placePos = placeCtx.getClickedPos();
        net.minecraft.world.level.block.Block standaloneBlock =
                de.mts.beyondstorage.neoforge.registry.ModBlocks.STANDALONE_CABLE.get();
        net.minecraft.world.level.block.state.BlockState initialState = standaloneBlock.defaultBlockState();
        if (!level.isUnobstructed(initialState, placePos, net.minecraft.world.phys.shapes.CollisionContext.of(player))) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!level.setBlock(placePos, initialState, net.minecraft.world.level.block.Block.UPDATE_ALL)) {
            return InteractionResult.FAIL;
        }
        if (level.getBlockEntity(placePos) instanceof StandaloneCableBlockEntity cableBe) {
            cableBe.setPaletteId(this.paletteId);
        }
        if (standaloneBlock instanceof StandaloneCableBlock scb) {
            scb.refreshConnectionsAndDockTrays(level, placePos);
        }
        level.updateNeighborsAt(placePos, standaloneBlock);
        StandaloneCableBlockEntity.notifyTopologyChanged(level, placePos);
        if (!player.getAbilities().instabuild) {
            context.getItemInHand().shrink(1);
        }
        level.playSound(null, placePos, SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 0.7f, 1.15f);
        return InteractionResult.SUCCESS;
    }

    private InteractionResult handlePullInteraction(
            Level level,
            BlockPos pos,
            CableTrayBlockEntity trayBe,
            Player player,
            InteractionHand hand,
            Item cableItem,
            Direction clickedFace
    ) {
        UUID uuid = player.getUUID();
        PendingPull anchor = PENDING_PULLS.get(uuid);
        if (anchor == null || !anchor.dimension().equals(level.dimension()) || anchor.paletteId() != this.paletteId) {
            if (trayBe.getBundleNode().findFirstFreeSlot() < 0) {
                player.sendOverlayMessage(Component.literal("Cable Tray full (8/8 lanes occupied)"));
                return InteractionResult.SUCCESS;
            }
            PENDING_PULLS.put(uuid, new PendingPull(level.dimension(), pos.immutable(), clickedFace, this.paletteId));
            level.playSound(null, pos, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.7f, 1.3f);
            player.sendOverlayMessage(Component.literal(
                    "Pull anchor set at " + pos.getX() + ", " + pos.getY() + ", " + pos.getZ()
                            + " (Shift+RMB target, hold Sprint for 4x bulk pull)"
            ));
            return InteractionResult.SUCCESS;
        }

        PENDING_PULLS.remove(uuid);
        if (anchor.startPos().equals(pos)) {
            player.sendOverlayMessage(Component.literal("Cable pull cancelled"));
            return InteractionResult.SUCCESS;
        }

        long[] path = CableTrayBlockEntity.findShortestTrayPullPath(level, anchor.startPos(), pos);
        if (path.length == 0) {
            player.sendOverlayMessage(Component.literal("No connected tray path with free lanes"));
            return InteractionResult.SUCCESS;
        }

        int requestedCount = player.isSprinting() ? TrayPullPathfinder.DEFAULT_BULK_PULL_COUNT : 1;
        if (!player.getAbilities().instabuild) {
            int available = countItemInInventory(player.getInventory(), cableItem);
            int maxAffordable = available / path.length;
            if (maxAffordable <= 0) {
                player.sendOverlayMessage(Component.literal(
                        "Need at least " + path.length + "x " + this.cableId + " (have " + available + ")"
                ));
                return InteractionResult.SUCCESS;
            }
            requestedCount = Math.min(requestedCount, maxAffordable);
        }

        TrayPullPathfinder.PullResult result = CableTrayBlockEntity.commitPulledStrandPath(
                level,
                path,
                this.paletteId,
                requestedCount,
                anchor.startFace(),
                clickedFace
        );
        if (!result.isSuccess()) {
            player.sendOverlayMessage(Component.literal("Cannot pull cable (path full or LAG limit reached)"));
            return InteractionResult.SUCCESS;
        }

        if (!player.getAbilities().instabuild) {
            consumeItemsFromHandAndInventory(player, hand, cableItem, result.consumedItems());
        }
        level.playSound(null, pos, SoundEvents.METAL_PLACE, SoundSource.BLOCKS, 0.8f, 1.3f);
        player.sendOverlayMessage(Component.literal(
                "Pulled " + result.pulledCount() + "x " + this.cableId
                        + " over " + path.length + " trays (used " + result.consumedItems() + ")"
        ));
        return InteractionResult.SUCCESS;
    }

    private static int countItemInInventory(Inventory inv, Item item) {
        int total = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(item)) {
                total += s.getCount();
            }
        }
        return total;
    }

    private static void consumeItemsFromHandAndInventory(Player player, InteractionHand hand, Item item, int count) {
        int remaining = count;
        ItemStack handStack = player.getItemInHand(hand);
        if (handStack.is(item)) {
            int take = Math.min(remaining, handStack.getCount());
            handStack.shrink(take);
            remaining -= take;
        }
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize() && remaining > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(item)) {
                int take = Math.min(remaining, s.getCount());
                s.shrink(take);
                remaining -= take;
            }
        }
    }

    public static String formatSpeedLabel(CableSpec spec) {
        if (spec.domain() == StrandDomain.POWER_230V) {
            return "230V AC";
        }
        if (spec.domain() == StrandDomain.POWER_48V_DC) {
            return "48V DC";
        }
        long mbps = spec.capacityMbps();
        if (mbps >= 1_000L && mbps % 1_000L == 0L) {
            return (mbps / 1_000L) + " Gbps";
        }
        return mbps + " Mbps";
    }

    public static String formatDomainLabel(StrandDomain domain) {
        return switch (domain) {
            case POWER_230V -> "AC Mains Power";
            case POWER_48V_DC -> "48V DC Rack Power";
            case DATA_COPPER -> "Shielded Copper (TIA-598)";
            case DATA_DAC -> "Direct-Attach Copper";
            case DATA_FIBER_MM -> "Multimode Fiber (OM4)";
            case DATA_FIBER_SM -> "Singlemode Fiber (OS2)";
            case DATA_FIBER_MPO -> "Parallel Optical (MPO/OSFP)";
        };
    }

    private static String formatEmiNote(StrandDomain domain) {
        if (domain.isEmiSource()) {
            return "EMI source: keep vertically separated from copper data";
        }
        if (domain.isEmiSensitive()) {
            return "EMI sensitive: do not stack with 230V AC power";
        }
        return "EMI immune";
    }

    private static int colorForDomain(StrandDomain domain) {
        return switch (domain) {
            case POWER_230V -> COLOR_DOMAIN_POWER;
            case POWER_48V_DC -> COLOR_DOMAIN_DC;
            case DATA_COPPER -> COLOR_DOMAIN_COPPER;
            case DATA_DAC -> COLOR_DOMAIN_DAC;
            case DATA_FIBER_MM, DATA_FIBER_SM, DATA_FIBER_MPO -> COLOR_DOMAIN_FIBER;
        };
    }
}
