package com.arsenalgraft.synergy;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.body.organ.BodyTickPhase;
import com.arsenalgraft.body.organ.OrganBehavior;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.capability.PlayerModificationData;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import javax.annotation.Nonnull;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * CONSEQUENCE：把已装模板命中的协同规则以瞬态属性修饰符落地。
 * 每 tick 移除旧修饰符再应用新命中规则,卸载/停用后下 tick 自动消失。
 */
public final class SynergyBehavior implements OrganBehavior {

    private static final String MODIFIER_PREFIX = "synergy_";

    /** 每玩家最近应用的协同修饰符(属性 + ID),供下 tick 清理。 */
    private static final Map<UUID, Set<AppliedModifier>> APPLIED = new ConcurrentHashMap<>();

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

        // 应用当前命中规则。
        Set<AppliedModifier> current = new HashSet<>();
        for (SynergyRule rule : activeRules) {
            AppliedModifier modifier = applyRule(context, rule);
            if (modifier != null) {
                current.add(modifier);
            }
        }
        if (!current.isEmpty()) {
            APPLIED.put(playerId, current);
        }
    }

    /** 玩家登出/重生时清掉其协同修饰符记录。 */
    static {
        com.arsenalgraft.body.PlayerCleanupRegistry.register("SynergyBehavior", SynergyBehavior::cleanupPlayer);
    }

    public static void cleanupPlayer(UUID playerId) {
        APPLIED.remove(playerId);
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
