package de.mts.beyondstorage.neoforge.routing;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import de.mts.beyondstorage.core.routing.AclFilterMode;
import de.mts.beyondstorage.core.routing.RoutePermissions;
import de.mts.beyondstorage.core.routing.RouterAclRule;
import de.mts.beyondstorage.core.routing.SubnetPowerBridgeConfig;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * FML-free, immutable per-router L3 ACL and power-bridge configuration stored on
 * {@code CORE_L3} rack slots ({@code router_module} and {@code router_core_*}) and persisted via
 * {@link #CODEC} and {@link #STREAM_CODEC}.
 */
public record RouterSlotConfig(
        List<RouterAclRule> rules,
        SubnetPowerBridgeConfig powerBridge
) {
    public static final int MAX_ACL_RULES = 64;
    public static final int MAX_FILTERS_PER_RULE = 32;
    public static final int MAX_FILTER_LEN = 128;

    public static final RouterSlotConfig EMPTY =
            new RouterSlotConfig(List.of(), SubnetPowerBridgeConfig.DISABLED);

    private static final Comparator<RouterAclRule> PRIORITY_SORT =
            Comparator.comparingInt(RouterAclRule::priority).thenComparingInt(RouterAclRule::ruleId);

    public static final Codec<RouterAclRule> RULE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.INT.fieldOf("rule_id").forGetter(RouterAclRule::ruleId),
            Codec.INT.fieldOf("priority").forGetter(RouterAclRule::priority),
            Codec.BOOL.optionalFieldOf("enabled", true).forGetter(RouterAclRule::enabled),
            Codec.intRange(RouterAclRule.VLAN_ANY, RouterAclRule.MAX_VLAN_ID)
                    .fieldOf("source_vlan").forGetter(RouterAclRule::sourceVlanId),
            Codec.intRange(RouterAclRule.VLAN_ANY, RouterAclRule.MAX_VLAN_ID)
                    .fieldOf("target_vlan").forGetter(RouterAclRule::targetVlanId),
            Codec.INT.fieldOf("permission_mask").forGetter(RouterAclRule::permissionMask),
            Codec.BYTE.xmap(AclFilterMode::fromCode, AclFilterMode::code)
                    .optionalFieldOf("filter_mode", AclFilterMode.ALLOW_ALL)
                    .forGetter(RouterAclRule::filterMode),
            Codec.STRING.listOf().optionalFieldOf("item_filters", List.of())
                    .forGetter(RouterAclRule::itemFilterIds),
            Codec.LONG.optionalFieldOf("bandwidth_cap_mbps", 0L)
                    .forGetter(RouterAclRule::bandwidthCapMbps)
    ).apply(instance, RouterAclRule::new));

    public static final Codec<SubnetPowerBridgeConfig> POWER_BRIDGE_CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("enabled", false).forGetter(SubnetPowerBridgeConfig::enabled),
            Codec.intRange(RouterAclRule.VLAN_ANY, RouterAclRule.MAX_VLAN_ID)
                    .optionalFieldOf("source_vlan", 1).forGetter(SubnetPowerBridgeConfig::sourceVlanId),
            Codec.intRange(RouterAclRule.VLAN_ANY, RouterAclRule.MAX_VLAN_ID)
                    .optionalFieldOf("target_vlan", 2).forGetter(SubnetPowerBridgeConfig::targetVlanId),
            Codec.LONG.optionalFieldOf("max_transfer_fe_per_tick", 0L)
                    .forGetter(SubnetPowerBridgeConfig::maxTransferFePerTick)
    ).apply(instance, (en, src, dst, cap) -> new SubnetPowerBridgeConfig(en, src, dst, Math.max(0L, cap))));

    public static final Codec<RouterSlotConfig> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            RULE_CODEC.listOf().optionalFieldOf("rules", List.of()).forGetter(RouterSlotConfig::rules),
            POWER_BRIDGE_CODEC.optionalFieldOf("power_bridge", SubnetPowerBridgeConfig.DISABLED)
                    .forGetter(RouterSlotConfig::powerBridge)
    ).apply(instance, RouterSlotConfig::new));

    public static final StreamCodec<ByteBuf, RouterAclRule> RULE_STREAM_CODEC =
            StreamCodec.of(RouterSlotConfig::encodeRule, RouterSlotConfig::decodeRule);

    public static final StreamCodec<ByteBuf, SubnetPowerBridgeConfig> POWER_BRIDGE_STREAM_CODEC =
            StreamCodec.of(RouterSlotConfig::encodePowerBridge, RouterSlotConfig::decodePowerBridge);

    public static final StreamCodec<ByteBuf, RouterSlotConfig> STREAM_CODEC =
            StreamCodec.of(RouterSlotConfig::encode, RouterSlotConfig::decode);

    public RouterSlotConfig {
        powerBridge = (powerBridge == null) ? SubnetPowerBridgeConfig.DISABLED : powerBridge;
        if (rules == null || rules.isEmpty()) {
            rules = List.of();
        } else {
            List<RouterAclRule> copy = new ArrayList<>(Math.min(rules.size(), MAX_ACL_RULES));
            for (int i = 0; i < rules.size() && copy.size() < MAX_ACL_RULES; i++) {
                RouterAclRule r = rules.get(i);
                if (r != null) {
                    copy.add(sanitizeRule(r));
                }
            }
            copy.sort(PRIORITY_SORT);
            rules = List.copyOf(copy);
        }
    }

    public static RouterAclRule sanitizeRule(RouterAclRule r) {
        int src = clampVlan(r.sourceVlanId());
        int dst = clampVlan(r.targetVlanId());
        int perm = r.permissionMask() & RoutePermissions.ALL;
        long cap = Math.max(0L, r.bandwidthCapMbps());
        AclFilterMode mode = (r.filterMode() == null) ? AclFilterMode.ALLOW_ALL : r.filterMode();
        List<String> srcFilters = r.itemFilterIds();
        List<String> cleanedFilters;
        if (srcFilters == null || srcFilters.isEmpty()) {
            cleanedFilters = List.of();
        } else {
            List<String> list = new ArrayList<>(Math.min(srcFilters.size(), MAX_FILTERS_PER_RULE));
            for (int i = 0; i < srcFilters.size() && list.size() < MAX_FILTERS_PER_RULE; i++) {
                String token = srcFilters.get(i);
                if (token == null) {
                    continue;
                }
                String trimmed = token.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                if (trimmed.length() > MAX_FILTER_LEN) {
                    trimmed = trimmed.substring(0, MAX_FILTER_LEN);
                }
                if (!list.contains(trimmed)) {
                    list.add(trimmed);
                }
            }
            cleanedFilters = List.copyOf(list);
        }
        return new RouterAclRule(r.ruleId(), r.priority(), r.enabled(), src, dst, perm, mode, cleanedFilters, cap);
    }

    public static int clampVlan(int vlanId) {
        return Math.clamp(vlanId, RouterAclRule.VLAN_ANY, RouterAclRule.MAX_VLAN_ID);
    }

    public boolean isEmpty() {
        return this.rules.isEmpty() && !this.powerBridge.isActive();
    }

    public int nextRuleId() {
        int maxId = 0;
        for (int i = 0; i < this.rules.size(); i++) {
            int id = this.rules.get(i).ruleId();
            if (id > maxId) {
                maxId = id;
            }
        }
        return maxId + 1;
    }

    /**
     * Inserts a new rule (assigning a monotonic ID if {@code ruleId <= 0}) or replaces an existing
     * rule matching {@code ruleId}. Rejects additions beyond {@link #MAX_ACL_RULES}.
     */
    public RouterSlotConfig withAddedOrUpdatedRule(RouterAclRule incoming) {
        if (incoming == null) {
            return this;
        }
        RouterAclRule sanitized = sanitizeRule(incoming);
        int id = sanitized.ruleId();
        List<RouterAclRule> next = new ArrayList<>(this.rules.size() + 1);
        boolean replaced = false;
        for (int i = 0; i < this.rules.size(); i++) {
            RouterAclRule existing = this.rules.get(i);
            if (id > 0 && existing.ruleId() == id) {
                next.add(sanitized);
                replaced = true;
            } else {
                next.add(existing);
            }
        }
        if (!replaced) {
            if (next.size() >= MAX_ACL_RULES) {
                return this;
            }
            int assignedId = (id > 0) ? id : nextRuleId();
            int assignedPriority = (sanitized.priority() > 0) ? sanitized.priority() : (next.size() + 1) * 10;
            next.add(sanitized.withRuleId(assignedId).withPriority(assignedPriority));
        }
        return new RouterSlotConfig(next, this.powerBridge);
    }

    public RouterSlotConfig withRemovedRule(int ruleId) {
        if (ruleId <= 0 || this.rules.isEmpty()) {
            return this;
        }
        List<RouterAclRule> next = new ArrayList<>(this.rules.size());
        boolean removed = false;
        for (int i = 0; i < this.rules.size(); i++) {
            RouterAclRule existing = this.rules.get(i);
            if (existing.ruleId() == ruleId) {
                removed = true;
            } else {
                next.add(existing);
            }
        }
        return removed ? new RouterSlotConfig(next, this.powerBridge) : this;
    }

    public RouterSlotConfig withToggledRule(int ruleId) {
        if (ruleId <= 0 || this.rules.isEmpty()) {
            return this;
        }
        List<RouterAclRule> next = new ArrayList<>(this.rules.size());
        boolean changed = false;
        for (int i = 0; i < this.rules.size(); i++) {
            RouterAclRule existing = this.rules.get(i);
            if (existing.ruleId() == ruleId) {
                next.add(existing.withEnabled(!existing.enabled()));
                changed = true;
            } else {
                next.add(existing);
            }
        }
        return changed ? new RouterSlotConfig(next, this.powerBridge) : this;
    }

    /**
     * Moves the specified rule one position up (higher priority) or down (lower priority) and
     * normalizes priorities to {@code 10, 20, 30, ...}.
     */
    public RouterSlotConfig withMovedRuleOrder(int ruleId, boolean moveUp) {
        if (ruleId <= 0 || this.rules.size() < 2) {
            return this;
        }
        int idx = -1;
        for (int i = 0; i < this.rules.size(); i++) {
            if (this.rules.get(i).ruleId() == ruleId) {
                idx = i;
                break;
            }
        }
        if (idx < 0) {
            return this;
        }
        int targetIdx = moveUp ? (idx - 1) : (idx + 1);
        if (targetIdx < 0 || targetIdx >= this.rules.size()) {
            return this;
        }
        List<RouterAclRule> next = new ArrayList<>(this.rules);
        RouterAclRule moving = next.get(idx);
        RouterAclRule swapped = next.get(targetIdx);
        next.set(targetIdx, moving);
        next.set(idx, swapped);
        for (int i = 0; i < next.size(); i++) {
            next.set(i, next.get(i).withPriority((i + 1) * 10));
        }
        return new RouterSlotConfig(next, this.powerBridge);
    }

    public RouterSlotConfig withPowerBridge(SubnetPowerBridgeConfig nextBridge) {
        if (nextBridge == null) {
            return new RouterSlotConfig(this.rules, SubnetPowerBridgeConfig.DISABLED);
        }
        SubnetPowerBridgeConfig sanitized = new SubnetPowerBridgeConfig(
                nextBridge.enabled(),
                clampVlan(nextBridge.sourceVlanId()),
                clampVlan(nextBridge.targetVlanId()),
                Math.max(0L, nextBridge.maxTransferFePerTick())
        );
        return new RouterSlotConfig(this.rules, sanitized);
    }

    public static void encode(ByteBuf buf, RouterSlotConfig cfg) {
        int count = Math.min(cfg.rules.size(), MAX_ACL_RULES);
        ByteBufCodecs.VAR_INT.encode(buf, count);
        for (int i = 0; i < count; i++) {
            encodeRule(buf, cfg.rules.get(i));
        }
        encodePowerBridge(buf, cfg.powerBridge);
    }

    public static RouterSlotConfig decode(ByteBuf buf) {
        int count = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, MAX_ACL_RULES);
        List<RouterAclRule> rules = (count == 0) ? List.of() : new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            rules.add(decodeRule(buf));
        }
        SubnetPowerBridgeConfig bridge = decodePowerBridge(buf);
        return new RouterSlotConfig(rules, bridge);
    }

    public static void encodeRule(ByteBuf buf, RouterAclRule r) {
        ByteBufCodecs.VAR_INT.encode(buf, r.ruleId());
        ByteBufCodecs.VAR_INT.encode(buf, r.priority());
        buf.writeBoolean(r.enabled());
        ByteBufCodecs.VAR_INT.encode(buf, r.sourceVlanId());
        ByteBufCodecs.VAR_INT.encode(buf, r.targetVlanId());
        ByteBufCodecs.VAR_INT.encode(buf, r.permissionMask());
        buf.writeByte(r.filterMode().code());
        int filterCount = Math.min(r.itemFilterIds().size(), MAX_FILTERS_PER_RULE);
        ByteBufCodecs.VAR_INT.encode(buf, filterCount);
        for (int i = 0; i < filterCount; i++) {
            ByteBufCodecs.STRING_UTF8.encode(buf, r.itemFilterIds().get(i));
        }
        ByteBufCodecs.VAR_LONG.encode(buf, r.bandwidthCapMbps());
    }

    public static RouterAclRule decodeRule(ByteBuf buf) {
        int ruleId = ByteBufCodecs.VAR_INT.decode(buf);
        int priority = ByteBufCodecs.VAR_INT.decode(buf);
        boolean enabled = buf.readBoolean();
        int srcVlan = clampVlan(ByteBufCodecs.VAR_INT.decode(buf));
        int dstVlan = clampVlan(ByteBufCodecs.VAR_INT.decode(buf));
        int permMask = ByteBufCodecs.VAR_INT.decode(buf) & RoutePermissions.ALL;
        AclFilterMode mode = AclFilterMode.fromCode(buf.readByte());
        int filterCount = Math.clamp(ByteBufCodecs.VAR_INT.decode(buf), 0, MAX_FILTERS_PER_RULE);
        List<String> filters = (filterCount == 0) ? List.of() : new ArrayList<>(filterCount);
        for (int i = 0; i < filterCount; i++) {
            String token = ByteBufCodecs.STRING_UTF8.decode(buf);
            if (token.length() > MAX_FILTER_LEN) {
                token = token.substring(0, MAX_FILTER_LEN);
            }
            filters.add(token);
        }
        long capMbps = Math.max(0L, ByteBufCodecs.VAR_LONG.decode(buf));
        return new RouterAclRule(ruleId, priority, enabled, srcVlan, dstVlan, permMask, mode, filters, capMbps);
    }

    public static void encodePowerBridge(ByteBuf buf, SubnetPowerBridgeConfig b) {
        buf.writeBoolean(b.enabled());
        ByteBufCodecs.VAR_INT.encode(buf, b.sourceVlanId());
        ByteBufCodecs.VAR_INT.encode(buf, b.targetVlanId());
        ByteBufCodecs.VAR_LONG.encode(buf, b.maxTransferFePerTick());
    }

    public static SubnetPowerBridgeConfig decodePowerBridge(ByteBuf buf) {
        boolean enabled = buf.readBoolean();
        int srcVlan = clampVlan(ByteBufCodecs.VAR_INT.decode(buf));
        int dstVlan = clampVlan(ByteBufCodecs.VAR_INT.decode(buf));
        long capFe = Math.max(0L, ByteBufCodecs.VAR_LONG.decode(buf));
        return new SubnetPowerBridgeConfig(enabled, srcVlan, dstVlan, capFe);
    }
}
