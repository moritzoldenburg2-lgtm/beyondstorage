package de.mts.beyondstorage.neoforge.network;

import de.mts.beyondstorage.core.network.RouterPermission;
import de.mts.beyondstorage.core.routing.RouterAclRule;
import de.mts.beyondstorage.core.routing.SubnetPowerBridgeConfig;
import de.mts.beyondstorage.neoforge.BeyondStorageMod;
import de.mts.beyondstorage.neoforge.menu.RouterConfigMenu;
import de.mts.beyondstorage.neoforge.network.RouterConfigTelemetryPayload.RuleUiEntry;
import de.mts.beyondstorage.neoforge.routing.RouterSlotConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * C2S action payload for {@code RouterConfigMenu} (legacy subnet rules + L3-ACL CRUD, priority
 * reorder, active toggle, and {@link SubnetPowerBridgeConfig} updates).
 */
public record RouterConfigActionPayload(
        BlockPos rackPos,
        int routerBaseU,
        byte action,
        boolean feBridgeEnabled,
        long maxFeBridgePerTick,
        byte inboundMode,
        byte outboundMode,
        List<RuleUiEntry> inboundRules,
        List<RuleUiEntry> outboundRules,
        int targetRuleId,
        boolean moveUp,
        @Nullable RouterAclRule aclRule,
        @Nullable SubnetPowerBridgeConfig powerBridge
) implements CustomPacketPayload {
    public static final byte ACTION_APPLY_CONFIG = 1;
    public static final byte ACTION_BACK_TO_RACK = 2;
    public static final byte ACTION_UPSERT_ACL_RULE = 3;
    public static final byte ACTION_DELETE_ACL_RULE = 4;
    public static final byte ACTION_TOGGLE_ACL_RULE = 5;
    public static final byte ACTION_REORDER_ACL_RULE = 6;
    public static final byte ACTION_UPDATE_POWER_BRIDGE = 7;

    public static final CustomPacketPayload.Type<RouterConfigActionPayload> TYPE =
            new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(BeyondStorageMod.MOD_ID, "router_config_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RouterConfigActionPayload> STREAM_CODEC =
            StreamCodec.of(RouterConfigActionPayload::encode, RouterConfigActionPayload::decode);

    /**
     * Backward-compatible 9-argument constructor overload for legacy actions.
     */
    public RouterConfigActionPayload(
            BlockPos rackPos,
            int routerBaseU,
            byte action,
            boolean feBridgeEnabled,
            long maxFeBridgePerTick,
            byte inboundMode,
            byte outboundMode,
            List<RuleUiEntry> inboundRules,
            List<RuleUiEntry> outboundRules
    ) {
        this(rackPos, routerBaseU, action, feBridgeEnabled, maxFeBridgePerTick,
                inboundMode, outboundMode, inboundRules, outboundRules, 0, false, null, null);
    }

    public RouterConfigActionPayload {
        maxFeBridgePerTick = Math.max(0L, maxFeBridgePerTick);
        inboundMode = RouterConfigTelemetryPayload.clampMode(inboundMode);
        outboundMode = RouterConfigTelemetryPayload.clampMode(outboundMode);
        inboundRules = RouterConfigTelemetryPayload.clampRuleList(inboundRules);
        outboundRules = RouterConfigTelemetryPayload.clampRuleList(outboundRules);
        aclRule = (aclRule == null) ? null : RouterSlotConfig.sanitizeRule(aclRule);
        powerBridge = (powerBridge == null) ? null : new SubnetPowerBridgeConfig(
                powerBridge.enabled(),
                RouterSlotConfig.clampVlan(powerBridge.sourceVlanId()),
                RouterSlotConfig.clampVlan(powerBridge.targetVlanId()),
                Math.max(0L, powerBridge.maxTransferFePerTick())
        );
    }

    public static RouterConfigActionPayload backToRack(BlockPos rackPos, int routerBaseU) {
        return new RouterConfigActionPayload(
                rackPos, routerBaseU, ACTION_BACK_TO_RACK, false, 0L,
                RouterPermission.MODE_WHITELIST, RouterPermission.MODE_WHITELIST,
                List.of(), List.of()
        );
    }

    public static RouterConfigActionPayload upsertAclRule(BlockPos rackPos, int routerBaseU, RouterAclRule rule) {
        return new RouterConfigActionPayload(
                rackPos, routerBaseU, ACTION_UPSERT_ACL_RULE, false, 0L,
                RouterPermission.MODE_WHITELIST, RouterPermission.MODE_WHITELIST,
                List.of(), List.of(), rule.ruleId(), false, rule, null
        );
    }

    public static RouterConfigActionPayload deleteAclRule(BlockPos rackPos, int routerBaseU, int ruleId) {
        return new RouterConfigActionPayload(
                rackPos, routerBaseU, ACTION_DELETE_ACL_RULE, false, 0L,
                RouterPermission.MODE_WHITELIST, RouterPermission.MODE_WHITELIST,
                List.of(), List.of(), ruleId, false, null, null
        );
    }

    public static RouterConfigActionPayload toggleAclRule(BlockPos rackPos, int routerBaseU, int ruleId) {
        return new RouterConfigActionPayload(
                rackPos, routerBaseU, ACTION_TOGGLE_ACL_RULE, false, 0L,
                RouterPermission.MODE_WHITELIST, RouterPermission.MODE_WHITELIST,
                List.of(), List.of(), ruleId, false, null, null
        );
    }

    public static RouterConfigActionPayload reorderAclRule(BlockPos rackPos, int routerBaseU, int ruleId, boolean moveUp) {
        return new RouterConfigActionPayload(
                rackPos, routerBaseU, ACTION_REORDER_ACL_RULE, false, 0L,
                RouterPermission.MODE_WHITELIST, RouterPermission.MODE_WHITELIST,
                List.of(), List.of(), ruleId, moveUp, null, null
        );
    }

    public static RouterConfigActionPayload updatePowerBridge(BlockPos rackPos, int routerBaseU, SubnetPowerBridgeConfig bridge) {
        return new RouterConfigActionPayload(
                rackPos, routerBaseU, ACTION_UPDATE_POWER_BRIDGE, bridge.enabled(), bridge.maxTransferFePerTick(),
                RouterPermission.MODE_WHITELIST, RouterPermission.MODE_WHITELIST,
                List.of(), List.of(), 0, false, null, bridge
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(RegistryFriendlyByteBuf buf, RouterConfigActionPayload p) {
        BlockPos.STREAM_CODEC.encode(buf, p.rackPos);
        buf.writeVarInt(p.routerBaseU);
        buf.writeByte(p.action);
        buf.writeBoolean(p.feBridgeEnabled);
        buf.writeVarLong(p.maxFeBridgePerTick);
        buf.writeByte(p.inboundMode);
        buf.writeByte(p.outboundMode);
        RouterConfigTelemetryPayload.encodeRules(buf, p.inboundRules);
        RouterConfigTelemetryPayload.encodeRules(buf, p.outboundRules);
        buf.writeVarInt(p.targetRuleId);
        buf.writeBoolean(p.moveUp);
        buf.writeBoolean(p.aclRule != null);
        if (p.aclRule != null) {
            RouterSlotConfig.encodeRule(buf, p.aclRule);
        }
        buf.writeBoolean(p.powerBridge != null);
        if (p.powerBridge != null) {
            RouterSlotConfig.encodePowerBridge(buf, p.powerBridge);
        }
    }

    public static RouterConfigActionPayload decode(RegistryFriendlyByteBuf buf) {
        BlockPos rackPos = BlockPos.STREAM_CODEC.decode(buf);
        int routerBaseU = buf.readVarInt();
        byte action = buf.readByte();
        boolean feBridgeEnabled = buf.readBoolean();
        long maxFeBridgePerTick = buf.readVarLong();
        byte inboundMode = buf.readByte();
        byte outboundMode = buf.readByte();
        List<RuleUiEntry> inboundRules = RouterConfigTelemetryPayload.decodeRules(buf);
        List<RuleUiEntry> outboundRules = RouterConfigTelemetryPayload.decodeRules(buf);
        int targetRuleId = buf.readVarInt();
        boolean moveUp = buf.readBoolean();
        RouterAclRule aclRule = buf.readBoolean() ? RouterSlotConfig.decodeRule(buf) : null;
        SubnetPowerBridgeConfig powerBridge = buf.readBoolean() ? RouterSlotConfig.decodePowerBridge(buf) : null;
        return new RouterConfigActionPayload(
                rackPos, routerBaseU, action, feBridgeEnabled, maxFeBridgePerTick,
                inboundMode, outboundMode, inboundRules, outboundRules,
                targetRuleId, moveUp, aclRule, powerBridge
        );
    }

    public static void handleOnServer(RouterConfigActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (!(player.containerMenu instanceof RouterConfigMenu menu)) {
                return;
            }
            if (!menu.getRackPos().equals(payload.rackPos())
                    || menu.getRouterBaseU() != payload.routerBaseU()
                    || !menu.stillValid(player)) {
                return;
            }
            menu.handleAction(player, payload);
        });
    }
}
