package com.arsenalgraft.rule;

import com.arsenalgraft.api.InstalledModification;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.body.BodySignal;
import com.arsenalgraft.body.BodySignalLifecycle;
import com.arsenalgraft.body.BodySignalNetwork;
import com.arsenalgraft.body.BodySignalValue;
import com.arsenalgraft.body.event.BodyEvent;
import com.arsenalgraft.body.event.BodyEventFlag;
import com.arsenalgraft.body.organ.BodyContext;
import com.arsenalgraft.capability.ArsenalCapabilities;
import com.arsenalgraft.integration.curios.CuriosCompat;
import com.arsenalgraft.integration.spell.ManaAccess;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 运行时规则上下文:{@link RuleContext} 的真实实现,外加效果层需要的 Minecraft 对象。
 */
public final class BodyRuleContext implements RuleContext {

    private static final ThreadLocal<BodyRuleContext> ACTIVE_DAMAGE = new ThreadLocal<>();
    private BodyRuleContext previousDamageContext;
    private final BodyContext body;
    @Nullable
    private final BodyEvent event;
    @Nullable
    private final RuleDamage damage;
    @Nullable
    private final RuleDamageChain damageChain;

    private BuildIndex buildIndex;
    @Nullable
    private BodyRule currentRule;

    public BodyRuleContext(@Nonnull BodyContext body, @Nullable BodyEvent event) {
        this(body, event, null);
    }

    public BodyRuleContext(@Nonnull BodyContext body, @Nullable BodyEvent event,
                           @Nullable RuleDamage damage) {
        this(body, event, damage, damage != null ? RuleDamageChain.active() : null);
    }

    /** 测试/特殊派发用:显式携带伤害链,不依赖 ThreadLocal 上的活跃链。 */
    BodyRuleContext(@Nonnull BodyContext body, @Nullable BodyEvent event,
                    @Nullable RuleDamage damage, @Nullable RuleDamageChain damageChain) {
        this.body = body;
        this.event = event;
        this.damage = damage;
        this.damageChain = damageChain;
    }

    @Nullable
    public RuleDamage damage() {
        return damage;
    }

    @Nullable
    public RuleDamageChain damageChain() {
        return damageChain;
    }

    @Nonnull
    public List<BodyRule> rules() {
        return body.rules();
    }

    @Nonnull
    public BodyContext body() {
        return body;
    }

    @Nonnull
    public BodySignalNetwork network() {
        return body.network();
    }

    @Nullable
    public BodyEvent rawEvent() {
        return event;
    }

    @Nullable
    public ServerPlayer player() {
        return body.player();
    }

    @Nullable
    public LivingEntity entity() {
        return body.body();
    }

    @Override
    public long gameTime() {
        return body.gameTime();
    }

    static String cooldownKey(@Nullable BodyRule rule) {
        return "ArsenalRuleCd:" + (rule != null
                ? rule.source() + "#" + rule.index()
                : "global");
    }

    static boolean tryAcquireCooldown(@Nonnull CompoundTag data, @Nullable BodyRule rule,
                                      long now, int cooldownTicks) {
        if (cooldownTicks <= 0) {
            return true;
        }
        String key = cooldownKey(rule);
        long readyAt = data.getLong(key);
        if (now < readyAt) {
            return false;
        }
        data.putLong(key, now + cooldownTicks);
        return true;
    }

    @Override
    public boolean tryAcquireCooldown(int cooldownTicks) {
        if (cooldownTicks <= 0) {
            return true;
        }
        LivingEntity host = entity();
        if (host == null) {
            return true;
        }
        long now = host.level() != null ? host.level().getGameTime() : body.gameTime();
        return tryAcquireCooldown(host.getPersistentData(), currentRule, now, cooldownTicks);
    }

    // ==================== 规则伤害链 ====================

    @Nullable
    public String damageRuleKey(@Nonnull BodyRule rule) {
        if (damageChain == null) {
            return null;
        }
        return ownerKey() + "|" + rule.source() + "#" + rule.index();
    }

    public boolean isDamageRuleExhausted(@Nonnull BodyRule rule) {
        String key = damageRuleKey(rule);
        return key != null && damageChain != null && damageChain.hasEmitted(key);
    }

    @Nullable
    public String currentDamageRuleKey() {
        BodyRule rule = currentRule;
        return rule == null ? null : damageRuleKey(rule);
    }

    @Nullable
    BodyRule currentRule() {
        return currentRule;
    }

    void setCurrentRule(@Nullable BodyRule rule) {
        if (damage != null && damageChain != null) {
            if (currentRule == null && rule != null) {
                previousDamageContext = ACTIVE_DAMAGE.get();
                ACTIVE_DAMAGE.set(this);
            } else if (currentRule != null && rule == null) {
                if (previousDamageContext == null) ACTIVE_DAMAGE.remove();
                else ACTIVE_DAMAGE.set(previousDamageContext);
                previousDamageContext = null;
            }
        }
        this.currentRule = rule;
    }

    public static boolean hasIncomingDamage(LivingEntity victim) {
        for (BodyRuleContext frame = ACTIVE_DAMAGE.get(); frame != null; frame = frame.previousDamageContext) {
            if (frame.damage.victim() == victim) return true;
        }
        return false;
    }

    @Nonnull
    private String ownerKey() {
        ServerPlayer player = player();
        if (player != null) {
            return "player:" + player.getUUID();
        }
        LivingEntity host = body.body();
        if (host != null) {
            return "entity:" + host.getUUID();
        }
        return "detached";
    }

    // ==================== RuleContext ====================

    @Override
    public double signal(@Nonnull BodySignal signal) {
        if (signal.lifecycle() == BodySignalLifecycle.PULSE) {
            return network().pulses(signal).stream()
                    .mapToDouble(value -> Math.max(0.0D, value.strength()))
                    .sum();
        }
        return network().read(signal).map(BodySignalValue::strength).orElse(0.0D);
    }

    @Override
    public int signalSources(@Nonnull BodySignal signal) {
        if (signal.lifecycle() == BodySignalLifecycle.PULSE) {
            Set<String> sources = new HashSet<>();
            for (BodySignalValue value : network().pulses(signal)) {
                sources.add(value.source() == null ? "" : value.source());
            }
            return sources.size();
        }
        return network().read(signal).isPresent() ? 1 : 0;
    }

    @Override
    public double signalFromSource(@Nonnull BodySignal signal, @Nonnull String source) {
        return sumMatching(signal, value -> source.equals(value.source()));
    }

    @Override
    public double signalExcludingSource(@Nonnull BodySignal signal, @Nonnull String excludedSource) {
        return sumMatching(signal, value -> !excludedSource.equals(value.source()));
    }

    private double sumMatching(@Nonnull BodySignal signal,
                               @Nonnull java.util.function.Predicate<BodySignalValue> filter) {
        if (signal.lifecycle() == BodySignalLifecycle.PULSE) {
            return network().pulses(signal).stream()
                    .filter(filter)
                    .mapToDouble(value -> Math.max(0.0D, value.strength()))
                    .sum();
        }
        return network().read(signal)
                .filter(filter)
                .map(BodySignalValue::strength)
                .orElse(0.0D);
    }

    @Override
    public double self(@Nonnull SelfStat stat) {
        LivingEntity entity = entity();
        return switch (stat) {
            case HEALTH -> entity == null ? 0.0D : entity.getHealth();
            case MAX_HEALTH -> entity == null ? 0.0D : entity.getMaxHealth();
            case HEALTH_RATIO -> healthRatio(entity);
            case ARMOR -> entity == null ? 0.0D : entity.getArmorValue();
            case ABSORPTION -> entity == null ? 0.0D : entity.getAbsorptionAmount();
            case FOOD -> player() == null ? 0.0D : player().getFoodData().getFoodLevel();
            case MANA -> ManaAccess.current(entity);
            case MAX_MANA -> ManaAccess.max(entity);
            case MANA_RATIO -> ManaAccess.ratio(entity);
            case POS_Y -> entity == null ? 0.0D : entity.getY();
            case ORGAN_COUNT -> build().organCount();
        };
    }

    private static double healthRatio(@Nullable LivingEntity entity) {
        if (entity == null) {
            return 0.0D;
        }
        float max = entity.getMaxHealth();
        return max <= 0.0F ? 0.0D : entity.getHealth() / max;
    }

    @Override
    public double victim(@Nonnull VictimStat stat) {
        if (damage == null) {
            return 0.0D;
        }
        LivingEntity victim = damage.victim();
        return switch (stat) {
            case HEALTH -> victim.getHealth();
            case MAX_HEALTH -> victim.getMaxHealth();
            case HEALTH_RATIO -> healthRatio(victim);
            case ARMOR -> victim.getArmorValue();
        };
    }

    @Override
    public double effect(@Nonnull String effectId) {
        return effectLevel(entity(), effectId);
    }

    @Override
    public double victimEffect(@Nonnull String effectId) {
        return damage == null ? 0.0D : effectLevel(damage.victim(), effectId);
    }

    private static double effectLevel(@Nullable LivingEntity entity, @Nonnull String effectId) {
        if (entity == null) {
            return 0.0D;
        }
        ResourceLocation id = ResourceLocation.tryParse(effectId);
        if (id == null) {
            return 0.0D;
        }
        MobEffect effect = BuiltInRegistries.MOB_EFFECT.getOptional(id).orElse(null);
        if (effect == null) {
            return 0.0D;
        }
        Holder<MobEffect> holder = BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect);
        MobEffectInstance instance = entity.getEffect(holder);
        return instance == null ? 0.0D : instance.getAmplifier() + 1.0D;
    }

    @Override
    public double attribute(@Nonnull String attributeId) {
        LivingEntity entity = entity();
        ResourceLocation id = ResourceLocation.tryParse(attributeId);
        if (entity == null || id == null) {
            return 0.0D;
        }
        Holder<Attribute> holder = BuiltInRegistries.ATTRIBUTE
                .getHolder(com.arsenalgraft.component.impl.AttributeComponent.canonicalAttributeId(id))
                .orElse(null);
        if (holder == null) {
            return 0.0D;
        }
        AttributeInstance instance = entity.getAttribute(holder);
        return instance == null ? 0.0D : instance.getValue();
    }

    @Nonnull
    @Override
    public BuildIndex build() {
        if (buildIndex == null) {
            Collection<InstalledModification> modifications = activeModifications();
            if (modifications != null) {
                List<BuildIndex.InstalledProfile> installed = new ArrayList<>();
                for (InstalledModification mod : modifications) {
                    if (!mod.isActive()) {
                        continue;
                    }
                    ModificationTemplate template = mod.getTemplate();
                    if (template != null) {
                        installed.add(new BuildIndex.InstalledProfile(template.getBodyProfile(), mod.getLevel()));
                    }
                }
                buildIndex = BuildIndex.fromInstalled(installed, tagsOf(modifications));
            } else {
                buildIndex = new BuildIndex(body.profiles(), List.of());
            }
        }
        return buildIndex;
    }

    @Nonnull
    private List<String> activeTags() {
        Collection<InstalledModification> modifications = activeModifications();
        return modifications == null ? List.of() : tagsOf(modifications);
    }

    @Nullable
    private Collection<InstalledModification> activeModifications() {
        ServerPlayer player = player();
        if (player != null) {
            return player.getData(ArsenalCapabilities.PLAYER_MODIFICATION_DATA).getAllModifications();
        }
        LivingEntity bodyEntity = body.body();
        if (bodyEntity instanceof com.arsenalgraft.entity.BodyHostEntity host) {
            return host.modificationInventory().getAllModifications();
        }
        return null;
    }

    @Nonnull
    private static List<String> tagsOf(@Nonnull Collection<InstalledModification> modifications) {
        List<String> tags = new ArrayList<>();
        for (InstalledModification mod : modifications) {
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

    @Override
    public boolean hasEvent() {
        return event != null;
    }

    @Override
    public double event(@Nonnull EventField field) {
        if (field == EventField.DAMAGE && damage != null) {
            return damage.amount();
        }
        if (damageChain != null) {
            if (field == EventField.CHAIN_DEPTH) {
                return damageChain.depth();
            }
            if (field == EventField.CHAIN_EVENTS) {
                return damageChain.ruleDamageEvents();
            }
        }
        if (event == null) {
            return 0.0D;
        }
        return switch (field) {
            case MAGNITUDE -> event.magnitude();
            case BONUS -> event.bonus();
            case MULTIPLIER -> event.multiplier();
            case TOTAL -> event.totalMagnitude();
            case DAMAGE -> event.magnitude();
            case CHAIN_DEPTH, CHAIN_EVENTS -> 0.0D;
        };
    }

    @Nonnull
    @Override
    public String eventRoute() {
        if (event != null) {
            return event.route().id();
        }
        ResourceLocation type = damage == null ? null : damage.typeId();
        if (type == null) {
            return "";
        }
        return switch (type.getPath()) {
            case "kinetic", "pierce" -> "mechanical";
            case "arcane" -> "magic";
            case "flesh" -> "flesh";
            default -> "";
        };
    }

    @Nonnull
    @Override
    public String eventBus() {
        if (event != null) {
            return event.type().name().toLowerCase(Locale.ROOT);
        }
        ResourceLocation type = damage == null ? null : damage.typeId();
        if (type == null) {
            return "";
        }
        boolean arcaneAsAttack = "arcane".equals(type.getPath())
                && damage != null && isAttackerContext() && hasActiveTag("attack_bridge");
        return switch (type.getPath()) {
            case "kinetic", "pierce", "flesh" -> "attack";
            case "arcane" -> arcaneAsAttack ? "attack" : "cast";
            default -> "";
        };
    }

    private boolean isAttackerContext() {
        if (damage == null) {
            return false;
        }
        Entity attacker = damage.attacker();
        if (attacker == null) {
            return false;
        }
        return attacker == body.player() || attacker == body.body();
    }

    private boolean hasActiveTag(@Nonnull String tag) {
        String wanted = tag.trim().toLowerCase(Locale.ROOT);
        for (String installed : activeTags()) {
            if (installed.equalsIgnoreCase(wanted)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean eventFlag(@Nonnull String flag) {
        if (event == null) {
            return false;
        }
        for (BodyEventFlag value : BodyEventFlag.values()) {
            if (value.name().toLowerCase(Locale.ROOT).equals(flag.trim().toLowerCase(Locale.ROOT))) {
                return event.hasFlag(value);
            }
        }
        return false;
    }

    @Override
    public boolean damageTypeMatches(@Nonnull String typeOrTag) {
        return damage != null && damage.typeMatches(typeOrTag);
    }

    @Override
    public boolean damageIsDirect() {
        if (damage == null) {
            return false;
        }
        var source = damage.source();
        return source.getEntity() != null && source.getDirectEntity() == source.getEntity();
    }

    @Override
    public int curiosEquippedCount() {
        LivingEntity entity = entity();
        return entity == null ? 0 : CuriosCompat.countEquipped(entity);
    }

    @Override
    public double curiosAttribute(@Nonnull String attributeId) {
        LivingEntity entity = entity();
        return entity == null ? 0.0D : CuriosCompat.sumAttribute(entity, attributeId);
    }
}
