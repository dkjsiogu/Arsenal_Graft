package com.arsenalgraft.synergy;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.body.organ.BodyTickPhase;
import com.arsenalgraft.body.organ.OrganBehavior;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.progression.ArsenalProgression;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nonnull;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * CONSEQUENCE：把已装模板命中的协同规则以瞬态属性修饰符落地，并在首次新激活协同共振时
 * 提供清爽的动作栏觉醒提示与进度记录，同时缓存当前激活集合供 {@link SynergyProcRuntime} 读取。
 */
public final class SynergyBehavior implements OrganBehavior {

    private static final String MODIFIER_PREFIX = "synergy_";

    /** 每玩家最近应用的协同修饰符(属性 + ID),供下 tick 清理。 */
    private static final Map<UUID, Set<AppliedModifier>> APPLIED = new ConcurrentHashMap<>();
    /** 每玩家当前激活的协同规则路径集合（供实战共振触发与提示对比）。 */
    private static final Map<UUID, Set<String>> ACTIVE_SYNERGIES = new ConcurrentHashMap<>();
    /** 是否已完成该玩家登录后的首次基线同步（避免重登时把旧协同全播一遍觉醒提示）。 */
    private static final Set<UUID> INITIALIZED = ConcurrentHashMap.newKeySet();

    private record AppliedModifier(Holder<Attribute> attribute, ResourceLocation id) {
    }

    @Nonnull
    @Override
    public BodyTickPhase phase() {
        return BodyTickPhase.CONSEQUENCE;
    }

    @Override
    public int priority() {
        return 0;
    }

    @Override
    public boolean matches(@Nonnull BodyContext context) {
        return context.player() != null;
    }

    @Override
    public void tick(@Nonnull BodyContext context) {
        UUID playerId = context.player().getUUID();
        PlayerModificationData data = context.player().getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        Set<String> tags = collectActiveTags(data);
        List<SynergyRule> activeRules = SynergyResolver.resolve(tags);

        // 移除上一 tick 应用的修饰符(可能已不再命中)。
        Set<AppliedModifier> previous = APPLIED.remove(playerId);
        if (previous != null) {
            for (AppliedModifier modifier : previous) {
                removeModifier(context, modifier);
            }
        }

        // 应用当前命中规则并收集新激活列表。
        Set<AppliedModifier> current = new HashSet<>();
        Set<String> nextActiveIds = new HashSet<>();
        SynergyRule newlyAwakened = null;
        Set<String> prevActiveIds = ACTIVE_SYNERGIES.getOrDefault(playerId, Set.of());
        boolean announce = INITIALIZED.add(playerId) ? false : true;

        for (SynergyRule rule : activeRules) {
            AppliedModifier modifier = applyRule(context, rule);
            if (modifier != null) {
                current.add(modifier);
            }
            String path = rule.id().getPath();
            nextActiveIds.add(path);
            if (announce && newlyAwakened == null && !prevActiveIds.contains(path)) {
                newlyAwakened = rule;
            }
        }
        if (!current.isEmpty()) {
            APPLIED.put(playerId, current);
        }
        if (nextActiveIds.isEmpty()) {
            ACTIVE_SYNERGIES.remove(playerId);
        } else {
            ACTIVE_SYNERGIES.put(playerId, Set.copyOf(nextActiveIds));
        }

        if (context.player() instanceof ServerPlayer serverPlayer) {
            if (newlyAwakened != null) {
                serverPlayer.displayClientMessage(Component.translatable("message.arsenalgraft.synergy.awakened",
                        Component.translatable(newlyAwakened.descriptionKey())), true);
                serverPlayer.serverLevel().playSound(null, serverPlayer.blockPosition(),
                        SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.70F, 1.38F);
            }
            if (nextActiveIds.size() >= 3) {
                ArsenalProgression.recordSynergyAwakening(serverPlayer, nextActiveIds.size());
            }
        }
    }

    /** 玩家当前激活的协同规则 ID 路径集合（服务端读缓存，客户端实时按已装标签计算）。 */
    public static Set<String> activeSynergyIds(Player player) {
        if (player == null) return Set.of();
        if (!player.level().isClientSide) {
            return ACTIVE_SYNERGIES.getOrDefault(player.getUUID(), Set.of());
        }
        PlayerModificationData data = player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA);
        List<SynergyRule> resolved = SynergyResolver.resolve(collectActiveTags(data));
        if (resolved.isEmpty()) return Set.of();
        Set<String> ids = new HashSet<>();
        for (SynergyRule rule : resolved) ids.add(rule.id().getPath());
        return ids;
    }

    /** 玩家登出/重生时清掉其协同修饰符记录。 */
    static {
        com.arsenalgraft.body.PlayerCleanupRegistry.register("SynergyBehavior", SynergyBehavior::cleanupPlayer);
    }

    public static void cleanupPlayer(UUID playerId) {
        APPLIED.remove(playerId);
        ACTIVE_SYNERGIES.remove(playerId);
        INITIALIZED.remove(playerId);
    }

    private static Set<String> collectActiveTags(PlayerModificationData data) {
        Set<String> tags = new HashSet<>();
        for (InstalledModification mod : data.getAllModifications()) {
            if (!mod.isActive()) {
                continue;
            }
            ModificationTemplate template = mod.getTemplate();
            if (template != null) {
                tags.addAll(template.getTags());
            }
        }
        return tags;
    }

    private static AppliedModifier applyRule(BodyContext context, SynergyRule rule) {
        Holder<Attribute> attribute = BuiltInRegistries.ATTRIBUTE.getHolder(
                com.arsenalgraft.component.impl.AttributeComponent.canonicalAttributeId(
                        ResourceLocation.parse(rule.attributeId()))).orElse(null);
        if (attribute == null) {
            return null;
        }
        AttributeInstance instance = context.player().getAttribute(attribute);
        if (instance == null) {
            return null;
        }
        ResourceLocation modifierId = modifierId(rule, attribute);
        instance.removeModifier(modifierId);
        instance.addTransientModifier(new AttributeModifier(
                modifierId, rule.amount(), rule.operation()));
        return new AppliedModifier(attribute, modifierId);
    }

    private static void removeModifier(BodyContext context, AppliedModifier modifier) {
        AttributeInstance instance = context.player().getAttribute(modifier.attribute());
        if (instance != null) {
            instance.removeModifier(modifier.id());
        }
    }

    private static ResourceLocation modifierId(SynergyRule rule, Holder<Attribute> attribute) {
        return ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID,
                MODIFIER_PREFIX + rule.id().getPath() + "_"
                        + attribute.getRegisteredName().replace(":", "_"));
    }
}
