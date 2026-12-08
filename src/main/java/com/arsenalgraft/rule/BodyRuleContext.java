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
import com.arsenalgraft.capability.PlayerModificationData;
import com.arsenalgraft.integration.curios.CuriosCompat;
import com.arsenalgraft.integration.spell.ManaAccess;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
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
 *
 * <p>条件与表达式只看到 {@link RuleContext} 那一面(无 MC),效果看到完整这一面。
 * {@link BuildIndex} 惰性构造并缓存——一次派发里可能有多条规则、多个 {@code count} 表达式,
 * 不该重复扫描已装契约。</p>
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

    /** 在飞伤害(仅伤害挂载点有值);效果侧改它的 amount,处理器写回原版事件。 */
    @Nullable
    public RuleDamage damage() {
        return damage;
    }

    /** 当前线程的规则伤害链(仅伤害挂载点可能非 null;见 {@link RuleDamageChain})。 */
    @Nullable
    public RuleDamageChain damageChain() {
        return damageChain;
    }

    /**
     * 这具身体上已装且激活的全部规则,惰性收集并缓存——一次派发里
     * {@code matches} 与 {@code onEvent} 都要用,不该扫两遍已装改造。
     */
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

    /** 承载这具身体的实体(玩家或非玩家宿主);脱离上下文时为 null。 */
    @Nullable
    public LivingEntity entity() {
        return body.body();
    }

    // ==================== 规则伤害链 ====================

    /**
     * 这条规则在伤害链里的发射键 = 身体所有者 | 规则来源#下标。
     * 所有者维度很重要:攻击方与承伤方各装一件同款词条时,两件是不同实例,应当各自能发射一次。
     */
    @Nullable
    public String damageRuleKey(@Nonnull BodyRule rule) {
        if (damageChain == null) {
            return null;
        }
        return ownerKey() + "|" + rule.source() + "#" + rule.index();
    }

    /** 这条规则是否已经在本伤害链里发射过伤害(发射过就跳过,防自激/互激环)。 */
    public boolean isDamageRuleExhausted(@Nonnull BodyRule rule) {
        String key = damageRuleKey(rule);
        return key != null && damageChain != null && damageChain.hasEmitted(key);
    }

    /**
     * 正在执行的这条规则的发射键,给 {@code damage} / {@code armor_pierce} /
     * {@code convert_damage} 效果在投递伤害时打标记用。
     */
    @Nullable
    public String currentDamageRuleKey() {
        BodyRule rule = currentRule;
        return rule == null ? null : damageRuleKey(rule);
    }

    /** 正在施加效果的规则(由 {@link RuleEngine} 在效果执行期间设置)。 */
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

    /** 当前线程是否正处于针对同一受害者的受击规则评估中（用于避免嵌套二次伤害抢占外层免伤窗口）。 */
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

    // ==================== RuleContext(无 MC 的那一面) ====================

    @Override
    public double signal(@Nonnull BodySignal signal) {
        if (signal.lifecycle() == BodySignalLifecycle.PULSE) {
            // 脉冲一 tick 内可能被写多次(多个源);读作"这 tick 一共发生了多少",
            // 与既有器官(如血怒腺读 incoming_attack)的口径一致。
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
        // 状态类信号同一时刻只有一个持有者,所以源多样性天然是 0 或 1。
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

    /** 按源过滤后求和;脉冲取本 tick 全部写入,状态类只有一个值。 */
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

    /** {@code victim} 值表达式:伤害挂载点读承伤者(百分比伤害/斩杀/吸血都靠它)。 */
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

    /** {@code effect} 值表达式:自身身上的药水效果等级(含 Iron's 的 HASTENED/FORTIFY/ECHOING_STRIKES)。 */
    @Override
    public double effect(@Nonnull String effectId) {
        return effectLevel(entity(), effectId);
    }

    /** {@code effect} 值表达式的 victim 目标形态。 */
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
        // 与 AttributeComponent 同口径:数据包简写 minecraft:max_health 补全为注册表真实键。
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
        // 伤害挂载点没有 BodyEvent,但 damage 字段仍该可读——伤害量是它最有用的读数。
        if (field == EventField.DAMAGE && damage != null) {
            return damage.amount();
        }
        // 伤害链读数只在链活跃时(即正处在某次伤害处理栈里)有意义:规则投递的伤害
        // 可据此知道自己位于第几层/第几跳;不要求 damage 非空,便于纯状态机测试。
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
            // DEFEND 总线的 magnitude 就是入站伤害;带 DamageSource 时以 damage 为准(上面已处理)。
            case DAMAGE -> event.magnitude();
            // 伤害链字段只在伤害挂载点可读;BodyEvent 上读作 0。
            case CHAIN_DEPTH, CHAIN_EVENTS -> 0.0D;
        };
    }

    @Nonnull
    @Override
    public String eventRoute() {
        if (event != null) {
            return event.route().id();
        }
        // 伤害挂载点没有 BodyEvent,但伤害类型自带路线身份:让 amp_multiplier 与
        // event_route 条件在规则追加伤害上也能命中对应的路线类目(指数律进入伤害链)。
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
        // 奥术打击桥:攻击方视角把奥术伤害也认作 attack 总线,让伤害规则里的
        // amp_multiplier / 未来 event_bus 条件能吃到攻击侧乘区;承伤方仍按 cast 处理。
        boolean arcaneAsAttack = "arcane".equals(type.getPath())
                && damage != null && isAttackerContext() && hasActiveTag("attack_bridge");
        return switch (type.getPath()) {
            case "kinetic", "pierce", "flesh" -> "attack";
            case "arcane" -> arcaneAsAttack ? "attack" : "cast";
            default -> "";
        };
    }

    /** 当前上下文是否就是造成这次伤害的那具身体(而不是承伤方)。 */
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

    // ==================== Curios 值表达式 ====================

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
