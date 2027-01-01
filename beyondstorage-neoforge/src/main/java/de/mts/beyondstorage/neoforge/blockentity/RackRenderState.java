package de.mts.beyondstorage.neoforge.blockentity;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.mts.beyondstorage.core.CoreConstants;
import net.neoforged.neoforge.model.data.ModelProperty;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Compact immutable visual snapshot passed via {@link ModelProperty} to the dynamic
 * {@code server_rack} chunk model and synchronized to both {@code HOST} and {@code FOLLOWER}
 * clients on module changes and visible power/thermal/LED transitions.
 */
public record RackRenderState(
        List<SlotVisual> slots,
        boolean powered,
        boolean throttled,
        int animatingBaseU,
        int kvmDeployedMask
) {
    public static final ModelProperty<RackRenderState> PROPERTY = new ModelProperty<>();

    public static final RackRenderState EMPTY = new RackRenderState(List.of(), false, false, -1, 0);

    public static final byte SWITCH_NONE = 0;
    public static final byte SWITCH_A = 1;
    public static final byte SWITCH_B = 2;

    public static final byte LED_OFF = 0;
    public static final byte LED_CYAN = 1;
    public static final byte LED_EMERALD = 2;
    public static final byte LED_AMBER = 3;
    public static final byte LED_CRIMSON = 4;
    public static final byte LED_VIOLET = 5;

    public static final Codec<RackRenderState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            SlotVisual.CODEC.listOf(0, CoreConstants.RACK_UNITS).optionalFieldOf("slots", List.of()).forGetter(RackRenderState::slots),
            Codec.BOOL.optionalFieldOf("powered", false).forGetter(RackRenderState::powered),
            Codec.BOOL.optionalFieldOf("throttled", false).forGetter(RackRenderState::throttled),
            Codec.INT.optionalFieldOf("anim_base_u", -1).forGetter(RackRenderState::animatingBaseU),
            Codec.INT.optionalFieldOf("kvm_mask", 0).forGetter(RackRenderState::kvmDeployedMask)
    ).apply(instance, RackRenderState::new));

    public RackRenderState(List<SlotVisual> slots, boolean powered, boolean throttled, int animatingBaseU) {
        this(slots, powered, throttled, animatingBaseU, 0);
    }

    public RackRenderState {
        slots = (slots == null || slots.isEmpty()) ? List.of() : List.copyOf(slots);
    }

    public boolean isKvmDeployed(int baseU) {
        return baseU >= 0 && baseU < CoreConstants.RACK_UNITS && (this.kvmDeployedMask & (1 << baseU)) != 0;
    }

    public @Nullable SlotVisual findSlotAtU(int targetU) {
        if (targetU < 0 || targetU >= CoreConstants.RACK_UNITS) {
            return null;
        }
        for (SlotVisual slot : this.slots) {
            if (targetU >= slot.baseU && targetU < slot.baseU + slot.heightU) {
                return slot;
            }
        }
        return null;
    }

    public RackRenderState withAnimatingBaseU(int baseU) {
        if (this.animatingBaseU == baseU) {
            return this;
        }
        return new RackRenderState(this.slots, this.powered, this.throttled, baseU, this.kvmDeployedMask);
    }

    public RackRenderState withKvmDeployedMask(int mask) {
        if (this.kvmDeployedMask == mask) {
            return this;
        }
        return new RackRenderState(this.slots, this.powered, this.throttled, this.animatingBaseU, mask);
    }

    public RackRenderState withBezelKinds(byte[] bezelKindByBaseU) {
        if (bezelKindByBaseU == null || this.slots.isEmpty()) {
            return this;
        }
        boolean changed = false;
        java.util.ArrayList<SlotVisual> updated = null;
        for (int i = 0; i < this.slots.size(); i++) {
            SlotVisual slot = this.slots.get(i);
            byte desired = (slot.baseU >= 0 && slot.baseU < bezelKindByBaseU.length)
                    ? bezelKindByBaseU[slot.baseU]
                    : 0;
            if (desired != slot.bezelKind) {
                if (!changed) {
                    updated = new java.util.ArrayList<>(this.slots);
                    changed = true;
                }
                updated.set(i, slot.withBezelKind(desired));
            }
        }
        if (!changed) {
            return this;
        }
        return new RackRenderState(updated, this.powered, this.throttled, this.animatingBaseU, this.kvmDeployedMask);
    }

    public RackRenderState withoutAnimating() {
        return withAnimatingBaseU(-1);
    }

    public int occupiedMask() {
        int mask = 0;
        for (SlotVisual slot : this.slots) {
            if (slot.baseU >= 0 && slot.heightU >= 1 && slot.baseU + slot.heightU <= CoreConstants.RACK_UNITS) {
                mask |= ((1 << slot.heightU) - 1) << slot.baseU;
            }
        }
        return mask;
    }

    /**
     * Quantizes a fill ratio to 1/16th steps ({@code 0.0..1.0}) so tiny UPS fluctuations never
     * trigger unnecessary chunk mesh rebuilds.
     */
    public static float quantizeFillRatio(float ratio) {
        float clamped = Math.clamp(ratio, 0.0f, 1.0f);
        return Math.round(clamped * 16.0f) / 16.0f;
    }

    public record SlotVisual(
            int baseU,
            int heightU,
            byte moduleKind,
            byte frontVariant,
            byte switchVariant,
            int tierAccentArgb,
            byte ledState,
            float fillRatio,
            byte bezelKind,
            byte switchTier,
            List<Byte> frontModuleKinds,
            boolean pulloutCapable,
            boolean drawerOpen,
            boolean creativePower,
            byte brandStyle
    ) {
        public static final Codec<SlotVisual> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.intRange(0, CoreConstants.RACK_UNITS - 1).fieldOf("base_u").forGetter(SlotVisual::baseU),
                Codec.intRange(1, CoreConstants.RACK_UNITS).fieldOf("height_u").forGetter(SlotVisual::heightU),
                Codec.BYTE.fieldOf("kind").forGetter(SlotVisual::moduleKind),
                Codec.BYTE.optionalFieldOf("variant", (byte) 0).forGetter(SlotVisual::frontVariant),
                Codec.BYTE.optionalFieldOf("switch_variant", SWITCH_NONE).forGetter(SlotVisual::switchVariant),
                Codec.INT.optionalFieldOf("tier_argb", 0xFF94A3B8).forGetter(SlotVisual::tierAccentArgb),
                Codec.BYTE.optionalFieldOf("led", LED_OFF).forGetter(SlotVisual::ledState),
                Codec.FLOAT.optionalFieldOf("fill", 0.0f).forGetter(SlotVisual::fillRatio),
                Codec.BYTE.optionalFieldOf("bezel", (byte) 0).forGetter(SlotVisual::bezelKind),
                Codec.BYTE.optionalFieldOf("switch_tier", (byte) 0).forGetter(SlotVisual::switchTier),
                Codec.BYTE.listOf(0, 4).optionalFieldOf("front_kinds", List.of()).forGetter(SlotVisual::frontModuleKinds),
                Codec.BOOL.optionalFieldOf("pullout", false).forGetter(SlotVisual::pulloutCapable),
                Codec.BOOL.optionalFieldOf("drawer_open", false).forGetter(SlotVisual::drawerOpen),
                Codec.BOOL.optionalFieldOf("creative_power", false).forGetter(SlotVisual::creativePower),
                Codec.BYTE.optionalFieldOf("brand_style", (byte) 0).forGetter(SlotVisual::brandStyle)
        ).apply(instance, SlotVisual::new));

        public SlotVisual(
                int baseU,
                int heightU,
                byte moduleKind,
                byte frontVariant,
                byte switchVariant,
                int tierAccentArgb,
                byte ledState,
                float fillRatio
        ) {
            this(baseU, heightU, moduleKind, frontVariant, switchVariant, tierAccentArgb, ledState, fillRatio,
                    (byte) 0, (byte) 0, List.of(), false, false, false, (byte) 0);
        }

        public SlotVisual(
                int baseU,
                int heightU,
                byte moduleKind,
                byte frontVariant,
                byte switchVariant,
                int tierAccentArgb,
                byte ledState,
                float fillRatio,
                byte bezelKind,
                byte switchTier
        ) {
            this(baseU, heightU, moduleKind, frontVariant, switchVariant, tierAccentArgb, ledState, fillRatio,
                    bezelKind, switchTier, List.of(), false, false, false, (byte) 0);
        }

        public SlotVisual(
                int baseU,
                int heightU,
                byte moduleKind,
                byte frontVariant,
                byte switchVariant,
                int tierAccentArgb,
                byte ledState,
                float fillRatio,
                byte bezelKind,
                byte switchTier,
                List<Byte> frontModuleKinds,
                boolean pulloutCapable,
                boolean drawerOpen
        ) {
            this(baseU, heightU, moduleKind, frontVariant, switchVariant, tierAccentArgb, ledState, fillRatio,
                    bezelKind, switchTier, frontModuleKinds, pulloutCapable, drawerOpen, false, (byte) 0);
        }

        public SlotVisual(
                int baseU,
                int heightU,
                byte moduleKind,
                byte frontVariant,
                byte switchVariant,
                int tierAccentArgb,
                byte ledState,
                float fillRatio,
                byte bezelKind,
                byte switchTier,
                List<Byte> frontModuleKinds,
                boolean pulloutCapable,
                boolean drawerOpen,
                boolean creativePower
        ) {
            this(baseU, heightU, moduleKind, frontVariant, switchVariant, tierAccentArgb, ledState, fillRatio,
                    bezelKind, switchTier, frontModuleKinds, pulloutCapable, drawerOpen, creativePower, (byte) 0);
        }

        public SlotVisual {
            fillRatio = quantizeFillRatio(fillRatio);
            frontModuleKinds = (frontModuleKinds == null || frontModuleKinds.isEmpty())
                    ? List.of()
                    : List.copyOf(frontModuleKinds);
        }

        public SlotVisual withBezelKind(byte bezelKind) {
            if (this.bezelKind == bezelKind) {
                return this;
            }
            return new SlotVisual(
                    this.baseU,
                    this.heightU,
                    this.moduleKind,
                    this.frontVariant,
                    this.switchVariant,
                    this.tierAccentArgb,
                    this.ledState,
                    this.fillRatio,
                    bezelKind,
                    this.switchTier,
                    this.frontModuleKinds,
                    this.pulloutCapable,
                    this.drawerOpen,
                    this.creativePower,
                    this.brandStyle
            );
        }

        public SlotVisual withVisualMetadata(
                byte bezelKind,
                List<Byte> frontModuleKinds,
                boolean pulloutCapable,
                boolean drawerOpen
        ) {
            List<Byte> normalized = (frontModuleKinds == null || frontModuleKinds.isEmpty())
                    ? List.of()
                    : List.copyOf(frontModuleKinds);
            if (this.bezelKind == bezelKind
                    && this.frontModuleKinds.equals(normalized)
                    && this.pulloutCapable == pulloutCapable
                    && this.drawerOpen == drawerOpen) {
                return this;
            }
            return new SlotVisual(
                    this.baseU,
                    this.heightU,
                    this.moduleKind,
                    this.frontVariant,
                    this.switchVariant,
                    this.tierAccentArgb,
                    this.ledState,
                    this.fillRatio,
                    bezelKind,
                    this.switchTier,
                    normalized,
                    pulloutCapable,
                    drawerOpen,
                    this.creativePower,
                    this.brandStyle
            );
        }
    }
}
