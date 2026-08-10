package com.arsenalgraft.sim;

import com.arsenalgraft.api.GripType;
import com.arsenalgraft.api.ModificationTemplate;
import com.arsenalgraft.api.SlotFilter;
import com.arsenalgraft.component.impl.AttributeComponent;
import com.arsenalgraft.component.impl.AutoAttackComponent;
import com.arsenalgraft.component.impl.HeterograftComponent;
import com.arsenalgraft.component.impl.HexCoreComponent;
import com.arsenalgraft.component.impl.InventoryComponent;
import com.arsenalgraft.component.impl.RegenComponent;
import com.arsenalgraft.component.impl.VoidAspectComponent;
import com.arsenalgraft.synergy.SynergyResolver;
import com.arsenalgraft.synergy.SynergyRule;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

import java.util.HashSet;
import java.util.List;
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
            double flows, Set<String> tags, String signature) {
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

        // 协同：激活规则按 attribute/operation 加进公式
        for (SynergyRule rule : SynergyResolver.resolve(tags)) {
            String path = rule.attributeId().contains(":")
                    ? rule.attributeId().substring(rule.attributeId().indexOf(':') + 1)
                    : rule.attributeId();
            switch (rule.operation()) {
                case ADD_VALUE -> {
                    if ("attack_damage".equals(path)) addDmg += rule.amount();
                    else if ("max_health".equals(path)) addHealth += rule.amount();
                }
                case ADD_MULTIPLIED_BASE -> {
                    if ("attack_damage".equals(path)) multDmg += rule.amount();
                    else if ("attack_speed".equals(path)) multSpeed += rule.amount();
                }
                case ADD_MULTIPLIED_TOTAL -> {
                    if ("attack_damage".equals(path)) multDmgTotal += rule.amount();
                    else if ("attack_speed".equals(path)) multSpeedTotal += rule.amount();
                }
            }
        }

        // 攻速:代码确切公式(MultiWeaponAttackHandler.getWeaponCooldownTicks:246)
        //   attackSpeed = (base + ADD + base*MULT_BASE) * Π(1+MULT_TOTAL); 冷却 = ceil(20/speed)
        double attackSpeed = (SimConstants.BASE_ATTACK_SPEED + addSpeed
                + SimConstants.BASE_ATTACK_SPEED * multSpeed) * (1 + multSpeedTotal);
        double cooldown = Math.max(1, Math.ceil(20 / Math.max(0.1, attackSpeed)));
        double perHit = (1.0 + SimConstants.FLOW_WEAPON_DAMAGE + addDmg)
                * (1 + multDmg) * (1 + multDmgTotal);

        double utilization = hasCombatIntelligence
                ? SimConstants.AUTO_MULTIWEAPON_UTILIZATION
                : SimConstants.MANUAL_MULTIWEAPON_UTILIZATION;
        double meleeDps = perHit * flows * utilization * 20 / cooldown;

        double burstDps = 0;
        if (hasStoredImpact) {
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

        double dps = meleeDps + spellDps + burstDps;
        double ehp = SimConstants.BASE_HEALTH + addHealth;
        double shieldHps = hasShield
                ? SimConstants.SHIELD_ABSORB / SimConstants.SHIELD_COOLDOWN_SECONDS
                : 0;

        // AoE 维度:传感件(索敌)让机械流可打多目标,施法件天生 AoE。
        // 群战里 total DPS = 单体 × 可达目标数。传感=使能,施法=规模。
        double meleeTargets = hasSensor ? SimConstants.AOE_MELEE_TARGETS : 1.0;
        double spellTargets = spellChannels > 0 ? SimConstants.AOE_SPELL_TARGETS : 1.0;
        double aoeDps = meleeDps * meleeTargets + spellDps * spellTargets + burstDps;
        double targets = meleeTargets + (spellTargets - 1);

        return new BuildStats(meleeDps, spellDps, burstDps, dps,
                aoeDps, targets,
                ehp, addArmor, regenHps + healSkillHps, shieldHps, hasShield,
                flows, Set.copyOf(tags), signature(tags));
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
