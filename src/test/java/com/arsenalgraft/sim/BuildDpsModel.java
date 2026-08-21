package com.arsenalgraft.sim;

import com.arsenalgraft.api.GripType;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotFilter;
import com.arsenalgraft.body.AmplifierClass;
import com.arsenalgraft.body.AmplifierClassRegistry;
import com.arsenalgraft.body.AmplifierEntry;
import com.arsenalgraft.body.AmplifierSolver;
import com.arsenalgraft.body.event.BodyEventRole;
import com.arsenalgraft.component.impl.AttributeComponent;
import com.arsenalgraft.component.impl.AutoAttackComponent;
import com.arsenalgraft.component.impl.HeterograftComponent;
import com.arsenalgraft.component.impl.HexCoreComponent;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.component.impl.RegenComponent;
import com.arsenalgraft.component.impl.VoidAspectComponent;
import com.arsenalgraft.rule.BodyRule;
import com.arsenalgraft.rule.MultiplyEventEffect;
import com.arsenalgraft.rule.RuleEffect;
import com.arsenalgraft.rule.RuleRegistries;
import com.arsenalgraft.rule.RuleTrigger;
import com.arsenalgraft.synergy.SynergyResolver;
import com.arsenalgraft.synergy.SynergyRule;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import javax.annotation.Nonnull;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 打桩 DPS 模型：把"模板多重集"映射为可比较的战力数字。
 *
 * <p>真实数字：攻速公式 ceil(20/attackSpeed)、多武器并发规则、stored_impact
 * 上限 min(12,×1.5)、施法并发上限（取组件实值）。假设（武器伤害/施法 DPS/
 * 持续惩罚）全部在 {@link SimConstants}，报告会标注。</p>
 */
public final class BuildDpsModel {

    private BuildDpsModel() {
    }

    public record BuildStats(
            double meleeDps, double spellDps, double burstDps, double dps,
            double aoeDps, double targets,
            double ehp, double armor, double healHps, double shieldHps, boolean hasShield,
            double flows, Set<String> tags, String signature,
            AmplifierStats amplifier,
            /**
             * DEFEND 总线上规则贡献的乘区(吸收量 ×)。1.0 = 无防御放大器。
             * 单列出来是因为防御放大器**不进 DPS**——它进的是生存侧,
             * 早先模拟器只结算 attack/cast 两条总线,整个防御维度的放大器在报告里价值恒为 0。
             */
            double defenseMult,
            /** MOVE 总线上规则贡献的乘区(位移蓄能 ×),经 stored_impact 路径抬爆发。 */
            double moveMult) {
    }

    /**
     * 放大器乘区结算结果(深度构筑框架 §4):attack/cast 总线乘区、条目数、环检出。
     * 无放大器构筑 = {@link #NONE}(全部 ×1.0,模拟器行为与现状一致)。
     */
    public record AmplifierStats(double attackMult, double castMult, int entryCount, boolean cycle) {

        public static final AmplifierStats NONE = new AmplifierStats(1.0, 1.0, 0, false);

        /** 总乘区 = 命中的所有总线乘区之积,clamp 到事件封顶(无放大器 = 1.0)。 */
        public double totalMult() {
            return Math.min(SimConstants.AMP_EVENT_CAP, attackMult * castMult);
        }
    }

    /** 求一个构筑的战力统计。 */
    public static BuildStats evaluate(List<ModificationTemplate> build) {
        double addDmg = 0, multDmg = 0, multDmgTotal = 0;
        double addSpeed = 0, multSpeed = 0, multSpeedTotal = 0;
        double addHealth = 0, addArmor = 0;
        double flows = 1; // 主手
        double spellWeight = 0, spellLevelWeight = 0, spellChannels = 0;
        double regenHps = 0, healSkillHps = 0;
        boolean hasCombatIntelligence = false;
        boolean hasMyelin = false;
        int internalCount = 0;
        boolean hasCooling = false, hasArcaneStabilizer = false, hasStoredImpact = false;
        boolean hasShield = false, hasRejection = false;
        boolean hasSensor = false;
        Set<String> tags = new HashSet<>();

        for (ModificationTemplate template : build) {
            tags.addAll(template.getTags());
            String id = template.getId().getPath();
            if ("cooling_module".equals(id)) hasCooling = true;
            if ("rejection_suppressor".equals(id)) hasRejection = true;
            if ("arcane_stabilizer".equals(id)) hasArcaneStabilizer = true;
            if ("shield_arm".equals(id)) hasShield = true;
            if ("kinetic_reservoir".equals(id) || "inertial_flywheel_spine".equals(id)) hasStoredImpact = true;
            if ("assimilated_myelin".equals(id)) hasMyelin = true;
            if (template.getSlotType() == com.arsenalgraft.api.SlotType.INTERNAL) {
                internalCount++;
            }
            if ("regeneration_module".equals(id)) healSkillHps += 10.0 / 200.0 * 20; // heal 技能 +10HP/10s
            // 传感件(有 target_lock/threat/vibration 输出的身体契约)= 多目标索敌使能
            var profile = template.getBodyProfile();
            if (profile.outputs().contains(com.arsenalgraft.body.BodySignal.TARGET_LOCK)
                    || profile.outputs().contains(com.arsenalgraft.body.BodySignal.THREAT_SCORE)
                    || profile.outputs().contains(com.arsenalgraft.body.BodySignal.VIBRATION_MAP)) {
                hasSensor = true;
            }
            for (var component : template.getComponents().values()) {
                if (component instanceof AttributeComponent attr) {
                    for (AttributeComponent.ModifierEntry entry : attr.getModifiers()) {
                        String path = entry.attributeId().getPath();
                        double amt = entry.amount();
                        switch (entry.operation()) {
                            case ADD_VALUE -> {
                                if ("attack_damage".equals(path)) addDmg += amt;
                                else if ("attack_speed".equals(path)) addSpeed += amt;
                                else if ("max_health".equals(path)) addHealth += amt;
                                else if ("armor".equals(path)) addArmor += amt;
                            }
                            case ADD_MULTIPLIED_BASE -> {
                                if ("attack_damage".equals(path)) multDmg += amt;
                                else if ("attack_speed".equals(path)) multSpeed += amt;
                            }
                            case ADD_MULTIPLIED_TOTAL -> {
                                if ("attack_damage".equals(path)) multDmgTotal += amt;
                                else if ("attack_speed".equals(path)) multSpeedTotal += amt;
                            }
                        }
                    }
                } else if (component instanceof HeterograftComponent hg) {
                    flows += hg.getArmConfigs().stream().filter(c -> c.gripType().canAttack()).count();
                } else if (component instanceof InventoryComponent inv) {
                    SlotFilter filter = inv.getSlotFilter();
                    // 只有武器槽才算攻击流;ANY 是通用储物(如 extra_storage)不算武器
                    if (filter == SlotFilter.WEAPON) {
                        flows += inv.getSlotCount();
                    }
                } else if (component instanceof RegenComponent regen) {
                    regenHps += regen.healPerPulse() / regen.intervalTicks() * 20;
                } else if (component instanceof AutoAttackComponent) {
                    hasCombatIntelligence = true;
                } else if (component instanceof HexCoreComponent hex) {
                    spellChannels += hex.getMaxConcurrentCasts();
                    spellWeight += hex.getMaxConcurrentCasts() / hex.getCooldownModifier();
                    spellLevelWeight += hex.getMaxConcurrentCasts() * hex.getSpellLevelBonus();
                } else if (component instanceof VoidAspectComponent va) {
                    spellChannels += va.getMaxConcurrentCasts();
                    spellWeight += va.getMaxConcurrentCasts() / va.getCooldownModifier();
                }
            }
        }

        // 协同：激活规则按 attribute/operation 加进公式。
        // 集中度封顶（评审团数值流杠杆②）：同一乘区里第 k 个协同按 0.85^(k−1) 衰减（amount 降序）——
        // 协同是可读性地板（哲学§7），不该让"铺满标签"撑起整个构筑。攻击乘区 1+Σamount 改成
        // 1+Σ amount×0.85^(k−1)，主宰 7tag5 协同 ≈ +60% → +45%，铺标签收益骤降。
        List<SynergyRule> rules = new java.util.ArrayList<>(SynergyResolver.resolve(tags));
        rules.sort((a, b) -> Double.compare(b.amount(), a.amount()));
        java.util.Map<String, Integer> synergyRank = new java.util.HashMap<>();
        for (SynergyRule rule : rules) {
            String path = rule.attributeId().contains(":")
                    ? rule.attributeId().substring(rule.attributeId().indexOf(':') + 1)
                    : rule.attributeId();
            String key = rule.operation().name() + ":" + path;
            int rank = synergyRank.getOrDefault(key, 0);
            synergyRank.put(key, rank + 1);
            double scaled = rule.amount() * Math.pow(SimConstants.SYNERGY_DIMINISHING_RATE, rank);
            switch (rule.operation()) {
                case ADD_VALUE -> {
                    if ("attack_damage".equals(path)) addDmg += scaled;
                    else if ("max_health".equals(path)) addHealth += scaled;
                }
                case ADD_MULTIPLIED_BASE -> {
                    if ("attack_damage".equals(path)) multDmg += scaled;
                    else if ("attack_speed".equals(path)) multSpeed += scaled;
                }
                case ADD_MULTIPLIED_TOTAL -> {
                    if ("attack_damage".equals(path)) multDmgTotal += scaled;
                    else if ("attack_speed".equals(path)) multSpeedTotal += scaled;
                }
            }
        }

        // 攻速:代码确切公式(MultiWeaponAttackHandler.getWeaponCooldownTicks:246)
        //   attackSpeed = (base + ADD + base*MULT_BASE) * Π(1+MULT_TOTAL); 冷却 = ceil(20/speed)
        // 髓鞘凝缩(评审团数值流提案):内腔每空一格 +10% 攻速——只奖励省略,反堆叠的正面杠杆。
        double myelinSpeed = hasMyelin
                ? SimConstants.MYELIN_SPEED_PER_EMPTY * Math.max(0, SimConstants.INTERNAL_CAPACITY - internalCount)
                : 0.0;
        double attackSpeed = (SimConstants.BASE_ATTACK_SPEED + addSpeed
                + SimConstants.BASE_ATTACK_SPEED * multSpeed) * (1 + multSpeedTotal + myelinSpeed);
        double cooldown = Math.max(1, Math.ceil(20 / Math.max(0.1, attackSpeed)));
        double perHit = (1.0 + SimConstants.FLOW_WEAPON_DAMAGE + addDmg)
                * (1 + multDmg) * (1 + multDmgTotal);

        double utilization = hasCombatIntelligence
                ? SimConstants.AUTO_MULTIWEAPON_UTILIZATION
                : SimConstants.MANUAL_MULTIWEAPON_UTILIZATION;
        // 流利用率物理衰减(评审团数值流杠杆①):同时挥 N 把武器现实上必然递减——
        // util_eff = util0/(1+0.25×(flows−1))。1流=满效,6流=0.41,13流=0.24。
        // 这是物理不是惩罚:人类/自动索敌同时调度 13 条攻击流不现实,堆越多边际收益越低。
        double utilEff = utilization / (1.0 + SimConstants.FLOW_DIMINISHING_RATE * (flows - 1));
        double meleeDps = perHit * flows * utilEff * 20 / cooldown;

        double burstDps = 0;
        if (hasStoredImpact) {
            // 校准自 inertial_flywheel_spine(移动蓄能 clamp(0.2..1.5)/40t)。
            // 已知简化:kinetic_reservoir 的受击蓄能(storeAbsorbedImpact 直接存吸收量、上限 4/击)
            // 与移动蓄能语义不同却共享同一平均值,防御向蓄能构筑的爆发被系统性低估。
            double burstDamage = Math.min(12.0, SimConstants.STORED_IMPACT_AVG * 1.5);
            burstDps = burstDamage * 20 / SimConstants.STORED_IMPACT_INTERVAL_TICKS;
        }

        double spellDps = spellChannels > 0
                ? spellWeight * SimConstants.SPELL_DPS_PER_CHANNEL
                    * (1 + SimConstants.SPELL_LEVEL_DPS_SCALE * spellLevelWeight / spellChannels)
                : 0;

        // heat 惩罚:设计意图模型(当前代码 heat 无运行时惩罚,见 SimConstants.HEAT_ENABLED)
        // 治理件按侧别分工:cooling/rejection 只减机械热,arcane_stabilizer 只减施法热。
        // 此前 cooling 同时减两侧使 arcane_stabilizer 对必装冷却的顶层零边际价值而死亡。
        if (SimConstants.HEAT_ENABLED) {
            double meleeHeat = Math.max(0, (flows - 1) * SimConstants.HEAT_PER_EXTRA_FLOW);
            if (hasCooling || hasRejection) {
                meleeHeat *= (1 - SimConstants.HEAT_GOVERNOR_RELIEF);
            }
            meleeDps *= heatMultiplier(meleeHeat);

            double spellHeat = Math.max(0, spellChannels * SimConstants.HEAT_PER_EXTRA_CHANNEL);
            if (hasArcaneStabilizer) {
                spellHeat *= (1 - SimConstants.HEAT_GOVERNOR_RELIEF);
            }
            spellDps *= heatMultiplier(spellHeat);
        }

        // 放大器乘区(深度构筑,框架 §4):按"在哪个总线结算就乘哪个 M"注入——
        // 近战在 ATTACK 结算、施法在 CAST 结算、stored_impact 是 ATTACK 的 bonus 路径。
        // 两条来源:amplifies 声明经求解器结算,规则驱动的放大器经 SimRuleContext 真的求值
        // (后者让"蓄能满了才翻倍"这类条件放大器不再被当成不存在)。
        AmplifierStats amp = amplifierStats(build);
        double attackRuleMult = ruleMultiplier(build, "attack", "mechanical");
        double castRuleMult = ruleMultiplier(build, "cast", "magic");
        // 防御与机动两条总线:它们不进 DPS,但真实构筑里承担生存与爆发蓄能。
        // 求解器乘区 + 模板规则乘区都要(运行时 amplifier_pass 挂在全部六总线,
        // DEFEND 的招架吸收量与 MOVE 的蓄能同样被放大器放大)。
        Map<String, Double> solvedAll = solveEntries(build);
        double defenseMult = Math.min(SimConstants.AMP_EVENT_CAP,
                solverBusMult(solvedAll, "defend") * ruleMultiplier(build, "defend", "general"));
        double moveMult = Math.min(SimConstants.AMP_EVENT_CAP,
                solverBusMult(solvedAll, "move") * ruleMultiplier(build, "move", "mechanical"));
        double attackMult = Math.min(SimConstants.AMP_EVENT_CAP, amp.attackMult() * attackRuleMult);
        double castMult = Math.min(SimConstants.AMP_EVENT_CAP, amp.castMult() * castRuleMult);
        meleeDps *= attackMult;
        spellDps *= castMult;
        // MOVE 乘区抬的是位移蓄能,经 stored_impact 路径落到爆发上(与运行时同一条路径)。
        burstDps *= attackMult * moveMult;

        double dps = meleeDps + spellDps + burstDps;
        double ehp = SimConstants.BASE_HEALTH + addHealth;
        // 报告里的乘区应当反映**实际乘进去的**值(声明式 + 规则式),否则报告和 DPS 对不上。
        AmplifierStats effectiveAmp = new AmplifierStats(attackMult, castMult, amp.entryCount(), amp.cycle());
        double shieldHps = hasShield
                ? SimConstants.SHIELD_ABSORB / SimConstants.SHIELD_COOLDOWN_SECONDS
                : 0;

        // AoE 维度:传感件(索敌)让机械流可打多目标,施法件天生 AoE。
        // 群战里 total DPS = 单体 × 可达目标数。传感=使能,施法=规模。
        double meleeTargets = hasSensor ? SimConstants.AOE_MELEE_TARGETS : 1.0;
        double spellTargets = spellChannels > 0 ? SimConstants.AOE_SPELL_TARGETS : 1.0;
        // 模型取舍:burst(蓄能爆发)是单目标判定,不按目标数放大——爆发件在群战中的
        // 加成被低估,属保守简化。
        double aoeDps = meleeDps * meleeTargets + spellDps * spellTargets + burstDps;
        double targets = meleeTargets + (spellTargets - 1);

        return new BuildStats(meleeDps, spellDps, burstDps, dps,
                aoeDps, targets,
                ehp, addArmor, regenHps + healSkillHps, shieldHps, hasShield,
                flows, Set.copyOf(tags), signature(tags), effectiveAmp, defenseMult, moveMult);
    }

    /**
     * 收集构筑中的放大器声明并求解乘区(深度构筑框架 §4)。
     *
     * <p>与运行时同一个求解器 {@link AmplifierSolver}:收集 amplifies 非空的模板 →
     * {@code AmplifierEntry(category, rate, selfClass, level=1)} → solve 得每类目乘区 M_K。</p>
     *
     * <p>命中规则与运行时 amp_multiplier 表达式一致:
     * <ul>
     *   <li>内置总线类目(attack/cast/…)按类目名直接结算;</li>
     *   <li>主题类目(kinetic/arcane/flesh)查 {@link AmplifierClassRegistry}(类目表与
     *       amplifier_classes.json 同构,reload 整体替换),命中类目声明了该总线的 M_K。</li>
     * </ul>
     * 打桩模型无事件 route 上下文,主题类目命中只看 buses(route 区分留给运行时)。
     * 已知偏差方向:flesh 类目 buses=defend/move、routes=survival/flesh,模拟器里任何
     * defend/move 事件都命中(运行时还要求路线身份),flesh/kinetic 放大器的模拟值略高于真实。
     * 总线乘区 = Π 命中该总线的 M_K,clamp ≤ {@link SimConstants#AMP_EVENT_CAP}
     * (镜像运行时 {@code BodyEvent.multiply} 的事件乘区封顶)。</p>
     */
    static AmplifierStats amplifierStats(List<ModificationTemplate> build) {
        Map<String, Double> solved = solveEntries(build);
        if (solved.isEmpty()) {
            return AmplifierStats.NONE;
        }
        double attack = solverBusMult(solved, "attack");
        double cast = solverBusMult(solved, "cast");
        return new AmplifierStats(attack, cast, countAmplifierEntries(build), hasAmplifierCycle(entriesOf(build)));
    }

    /** 收集构筑的放大器条目并求解(空构筑返回空表)。 */
    static Map<String, Double> solveEntries(List<ModificationTemplate> build) {
        List<AmplifierEntry> entries = entriesOf(build);
        if (entries.isEmpty()) {
            return java.util.Map.of();
        }
        return AmplifierSolver.solve(entries);
    }

    private static List<AmplifierEntry> entriesOf(List<ModificationTemplate> build) {
        List<AmplifierEntry> entries = new java.util.ArrayList<>();
        for (ModificationTemplate template : build) {
            Map<String, Double> amplifies = template.getBodyProfile().amplifies();
            if (amplifies == null || amplifies.isEmpty()) {
                continue;
            }
            String selfClass = template.getBodyProfile().selfClass();
            for (Map.Entry<String, Double> e : amplifies.entrySet()) {
                entries.add(new AmplifierEntry(e.getKey(), e.getValue(), selfClass, 1));
            }
        }
        return entries;
    }

    private static int countAmplifierEntries(List<ModificationTemplate> build) {
        return entriesOf(build).size();
    }

    /**
     * 求解器乘区在某条总线上的值(与运行时 amplifier_pass 规则 + amp_multiplier 表达式
     * 的 categoryHits 同语义):内置总线类目按类目名直接命中;主题类目查类目表
     * (buses 包含该总线即命中;打桩模型无事件 route,route 区分留给运行时——
     * 已知偏差方向:flesh 类目在模拟器里命中任意 defend/move 事件,值略高于真实)。
     * clamp ≤ {@link SimConstants#AMP_EVENT_CAP}(镜像运行时 BodyEvent.multiply 封顶)。
     *
     * <p>为什么必须推广到 defend/move 等所有总线:运行时 amplifier_pass 挂在全部六总线,
     * 放大器乘区同样放大 DEFEND 的吸收量(招架)与 MOVE 的蓄能。模拟器早先只在
     * attack/cast 结算求解器乘区,defenseMult 只含模板规则——放大器堆的防御被系统性低估,
     * 决斗主宰数字不诚实(偏低)。</p>
     */
    static double solverBusMult(Map<String, Double> solved, String bus) {
        double factor = 1.0;
        for (Map.Entry<String, Double> m : solved.entrySet()) {
            String category = m.getKey();
            if (!SimConstants.AMP_BUILTIN_BUSES.contains(category)) {
                // 主题类目:查类目表(未注册类目与运行时一致——总线永不命中)
                AmplifierClass clazz = AmplifierClassRegistry.byId(category);
                if (clazz == null || !clazz.buses().contains(bus)) {
                    continue;
                }
                factor *= m.getValue();
                continue;
            }
            if (category.equals(bus)) {
                factor *= m.getValue();
            }
        }
        return Math.min(SimConstants.AMP_EVENT_CAP, factor);
    }

    /**
     * 规则驱动的放大器乘区。
     *
     * <p>存在的理由:{@code amplifies} 声明经 {@link AmplifierSolver} 结算,但**带条件的**放大器
     * (如 {@code kinetic_overdrive} 的"蓄能 ≥12 才翻倍")是写成规则的,只调求解器会把它们
     * 当作不存在,于是装了它们的构筑被系统性低估。</p>
     *
     * <p>这里对发布的规则**真的求值**:取挂在 (总线 × AMPLIFIER) 上的规则,用
     * {@link SimRuleContext} 判定条件,命中就把 {@link MultiplyEventEffect} 的倍率乘进去。
     * 这是 {@code RuleValue}/{@code RuleCondition} 不依赖 Minecraft 的兑现点。</p>
     *
     * @param build 参与结算的构筑。
     * @param bus   总线 id(attack / cast)。
     * @param route 事件路线,主题类目命中要用。
     * @return 该总线上规则贡献的乘区(无命中 = 1.0),已按事件封顶 clamp。
     */
    static double ruleMultiplier(@Nonnull List<ModificationTemplate> build,
                                 @Nonnull String bus,
                                 @Nonnull String route) {
        RuleRegistries.bootstrap();
        SimRuleContext context = SimRuleContext.of(build, bus, route);
        double factor = 1.0;
        for (BodyRule rule : collectRules(build)) {
            if (rule.trigger().kind() != RuleTrigger.Kind.BUS
                    || rule.trigger().role() != BodyEventRole.AMPLIFIER
                    || !bus.equals(rule.trigger().bus().name().toLowerCase(java.util.Locale.ROOT))) {
                continue;
            }
            if (!rule.condition().test(context)) {
                continue;
            }
            for (RuleEffect effect : rule.effects()) {
                if (effect instanceof MultiplyEventEffect multiply) {
                    double value = multiply.factor().eval(context);
                    // 与运行时 BodyEvent.multiply 同口径:只有增长算数,miss 不缩小输出。
                    if (value > 1.0) {
                        factor *= value;
                    }
                }
            }
        }
        return Math.min(SimConstants.AMP_EVENT_CAP, factor);
    }

    /** 构筑里全部模板自带的规则(共享规则不含在内——它们不随构筑变化,不影响构筑间比较)。 */
    private static List<BodyRule> collectRules(@Nonnull List<ModificationTemplate> build) {
        List<BodyRule> rules = new java.util.ArrayList<>();
        for (ModificationTemplate template : build) {
            rules.addAll(template.getRules());
        }
        return BodyRule.sorted(rules);
    }

    /**
     * 简化环检测:类目图(selfClass → category 有向边)上 DFS 找环。
     * 与 AmplifierSolver 的环检测语义一致——solve 内环经 δ 深度衰减收敛,
     * 这里只报"构筑是否凑出强化环"(组合成就,框架 §1.2),供报告统计环检出数。
     */
    static boolean hasAmplifierCycle(List<AmplifierEntry> entries) {
        Map<String, List<String>> edges = new java.util.HashMap<>();
        for (AmplifierEntry entry : entries) {
            String self = entry.selfClass();
            String category = entry.category();
            // 空 selfClass = 不参与跨类强化环(与 AmplifierEntry 语义一致);空类目是无效条目,
            // 二者都不构成图节点,避免 "" → "" 自环误报。
            if (self.isEmpty() || category.isEmpty()) {
                continue;
            }
            edges.computeIfAbsent(self, k -> new java.util.ArrayList<>()).add(category);
        }
        Set<String> visiting = new HashSet<>();
        Set<String> done = new HashSet<>();
        for (String node : edges.keySet()) {
            if (!done.contains(node) && dfsCycle(node, edges, visiting, done)) {
                return true;
            }
        }
        return false;
    }

    private static boolean dfsCycle(String node, Map<String, List<String>> edges,
                                    Set<String> visiting, Set<String> done) {
        if (visiting.contains(node)) {
            return true; // 回边 = 环(含自环:放大器强化自己所属类目)
        }
        if (done.contains(node)) {
            return false;
        }
        visiting.add(node);
        for (String next : edges.getOrDefault(node, List.of())) {
            if (dfsCycle(next, edges, visiting, done)) {
                return true;
            }
        }
        visiting.remove(node);
        done.add(node);
        return false;
    }

    /** heat 超阈值后的 DPS 折扣系数：1/(1+溢出热×惩罚)。阈值内 = 1。 */
    static double heatMultiplier(double heat) {
        double overflow = Math.max(0, heat - SimConstants.HEAT_THRESHOLD);
        return 1.0 / (1 + overflow * SimConstants.HEAT_OVERFLOW_PENALTY);
    }

    /** 构筑签名 = 去重标签按字典序连接，用于原型分组。 */
    static String signature(Set<String> tags) {
        return String.join("+", new TreeSet<>(tags));
    }
}
