package com.arsenalgraft.combat;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import javax.annotation.Nullable;

/**
 * 怪物侧后期压力:区域威胁度指数成长 + 精英规则构筑。
 *
 * <p>目标数值面(默认,可数据包覆盖):满威胁度时怪物生命 / 护甲 / 攻击分别收敛到
 * {@link MonsterPressureTuning} 的三个目标值——5×10⁶ 血 / 800 护甲 / 8×10⁴ 攻击。
 * 不是"原版基础 × 倍率",而是"基础值向目标值按威胁度插值":僵尸与凋灵骷髅在同一
 * 威胁度下拥有同一批大数,不会因原版体型差出数量级。</p>
 *
 * <p>构筑面:精英 1-3 阶确定性地获得三套简单规则构筑(电弧武士 / 雷霆屠坦 / 收割霸主),
 * 高威胁度区域的普通怪至少是电弧武士;构筑规则走玩家同款伤害规则管线
 * (见 {@link MonsterRuleBuilds})。BodyHost 决斗实体与玩家不受任何影响。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class MonsterPressureScaling {

    /** 压力修饰符 id;同时是"已经施加过压力"的判据(重进世界不重复叠)。 */
    static final ResourceLocation PRESSURE_HEALTH_ID =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "monster_pressure_health");
    static final ResourceLocation PRESSURE_ARMOR_ID =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "monster_pressure_armor");
    static final ResourceLocation PRESSURE_DAMAGE_ID =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "monster_pressure_damage");
    static final ResourceLocation ELITE_SPEED_ID =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "elite_speed");

    private static final int DAY_TICKS = 24000;

    private MonsterPressureScaling() {
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }
        if (!(event.getEntity() instanceof Monster monster) || !(monster.level() instanceof ServerLevel level)) {
            return;
        }
        if (!MonsterPressureTuning.enabled()) {
            return;
        }
        if (com.arsenalgraft.config.ArsenalConfig.localAdaptivePressureScaling()) {
            applyLocalAdaptivePressure(monster, level);
            return;
        }
        applyPressureAndElite(monster, level);
    }

    /** 局部自适应压力缩放：仅在活跃巨构交战区块及周边生效，绑定当前巨构阶数与参战玩家改造评分均值。 */
    public static double localAdaptivePressure(int megastructureStage, double avgCombatantGraftScore) {
        if (megastructureStage <= 0) return 0.0D;
        double stageFactor = clamp01(megastructureStage / 6.0D);
        double scoreFactor = clamp01(Math.max(0.0D, avgCombatantGraftScore) / 600.0D);
        return clamp01(0.55D * stageFactor + 0.45D * scoreFactor);
    }

    static void applyLocalAdaptivePressure(@Nullable Monster monster, @Nullable ServerLevel level) {
        if (monster == null || level == null
                || monster.getTags().contains(com.arsenalgraft.rift.conquest.ConquestBattle.ENTITY_TAG)) {
            return;
        }
        var local = com.arsenalgraft.rift.conquest.ConquestRuntime.activeCombatContext(level, monster.blockPosition());
        if (local == null) {
            return;
        }
        AttributeInstance health = monster.getAttribute(Attributes.MAX_HEALTH);
        if (health == null || health.hasModifier(PRESSURE_HEALTH_ID)) {
            return;
        }
        double p = localAdaptivePressure(local.stage(), local.avgGraftScore());
        double g = growth(p);
        applyTargetDelta(monster, Attributes.MAX_HEALTH, PRESSURE_HEALTH_ID,
                MonsterPressureTuning.healthTarget(), g);
        if (monster.getHealth() < monster.getMaxHealth()) {
            monster.setHealth(monster.getMaxHealth());
        }
        applyTargetDelta(monster, Attributes.ARMOR, PRESSURE_ARMOR_ID,
                MonsterPressureTuning.armorTarget(), g);
        applyTargetDelta(monster, Attributes.ATTACK_DAMAGE, PRESSURE_DAMAGE_ID,
                MonsterPressureTuning.damageTarget(), g);
        MonsterRuleBuilds.attach(monster, MonsterRuleBuilds.buildForPressure(p));
    }

    /** 施加区域压力成长与精英/构筑掷签;已施加过的实体(重进世界/跨区块)直接跳过。 */
    static void applyPressureAndElite(@Nullable Monster monster, @Nullable ServerLevel level) {
        if (monster == null || level == null || !MonsterPressureTuning.enabled()
                || monster.getTags().contains(com.arsenalgraft.rift.conquest.ConquestBattle.ENTITY_TAG)) {
            return;
        }
        AttributeInstance health = monster.getAttribute(Attributes.MAX_HEALTH);
        if (health == null || health.hasModifier(PRESSURE_HEALTH_ID)) {
            return;
        }
        double growth = growth(pressure(monster, level));

        // 目标值插值:基础 + (目标 − 基础) × growth。满威胁度 = 目标值,零威胁度 = 原版。
        applyTargetDelta(monster, Attributes.MAX_HEALTH, PRESSURE_HEALTH_ID,
                MonsterPressureTuning.healthTarget(), growth);
        if (monster.getHealth() < monster.getMaxHealth()) {
            monster.setHealth(monster.getMaxHealth());
        }
        applyTargetDelta(monster, Attributes.ARMOR, PRESSURE_ARMOR_ID,
                MonsterPressureTuning.armorTarget(), growth);
        applyTargetDelta(monster, Attributes.ATTACK_DAMAGE, PRESSURE_DAMAGE_ID,
                MonsterPressureTuning.damageTarget(), growth);

        MonsterRuleBuilds.Build build;
        int eliteTier = rollEliteTier(monster, level);
        if (eliteTier > 0) {
            build = MonsterRuleBuilds.buildForEliteTier(eliteTier);
            markElite(monster, eliteTier);
        } else {
            build = MonsterRuleBuilds.buildForPressure(pressure(monster, level));
        }
        MonsterRuleBuilds.attach(monster, build);
    }

    /** 把某属性按威胁度 growth 从基础值插到目标值;修饰符是 ADD_VALUE,不叠乘。 */
    private static void applyTargetDelta(LivingEntity entity, Holder<Attribute> attribute,
                                        ResourceLocation id, double target, double growth) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        double delta = targetDelta(instance.getBaseValue(), target, growth);
        if (instance.hasModifier(id)) {
            instance.removeModifier(id);
        }
        instance.addPermanentModifier(new AttributeModifier(id, delta, AttributeModifier.Operation.ADD_VALUE));
    }

    /** 纯函数:基础值 → 目标值的威胁度插值增量;growth=1 时刚好补到目标值。 */
    static double targetDelta(double base, double target, double growth) {
        return Math.max(0.0D, (target - base) * clamp01(growth));
    }

    /** 0..1 威胁度:时间因子 60% + 距离因子 40%,双方各软上限封顶。 */
    static double pressure(@Nullable Monster monster, @Nullable ServerLevel level) {
        if (monster == null || level == null) {
            return 0.0D;
        }
        double days = Math.max(0.0D, level.getDayTime() / (double) DAY_TICKS);
        BlockPos spawn = level.getSharedSpawnPos();
        double dx = monster.getX() - spawn.getX() - 0.5D;
        double dz = monster.getZ() - spawn.getZ() - 0.5D;
        double distance = Math.sqrt(dx * dx + dz * dz);
        return pressureFromFactors(days, distance);
    }

    /** 纯函数版本:时间因子 60% + 距离因子 40%,各按软上限封顶后合成。 */
    static double pressureFromFactors(double days, double distance) {
        double timeFactor = clamp01(Math.max(0.0D, days) / MonsterPressureTuning.softCapDays());
        double distanceFactor = clamp01(Math.max(0.0D, distance)
                / MonsterPressureTuning.softCapDistance());
        return clamp01(0.6D * timeFactor + 0.4D * distanceFactor);
    }

    /** 指数曲线:0 → 0,1 → 1,中点之后越涨越快(与构筑的指数面同一气质)。 */
    static double growth(double pressure) {
        double p = clamp01(pressure);
        double top = Math.pow(2.0D, 1.5D) - 1.0D;
        return (Math.pow(2.0D, 1.5D * p) - 1.0D) / top;
    }

    /** 掷精英阶数;0 = 不是精英。 */
    private static int rollEliteTier(Monster monster, ServerLevel level) {
        double days = Math.max(0.0D, level.getDayTime() / (double) DAY_TICKS);
        double chance = eliteChance(days, pressure(monster, level));
        if (monster.getRandom().nextDouble() >= chance) {
            return 0;
        }
        float roll = monster.getRandom().nextFloat();
        return roll < 0.6F ? 1 : roll < 0.85F ? 2 : 3;
    }

    /** 精英出现率:0.02 保底 + 威胁度/天数双推进,封顶见 {@link MonsterPressureTuning}。 */
    static double eliteChance(double days, double pressure) {
        return Math.min(MonsterPressureTuning.eliteChanceMax(),
                0.02D + 0.18D * clamp01(pressure) + 0.004D * Math.max(0.0D, days));
    }

    private static void markElite(Monster monster, int tier) {
        applyPermanent(monster, Attributes.MOVEMENT_SPEED, ResourceLocation.fromNamespaceAndPath(
                        ArsenalGraft.MODID, "elite_speed_" + tier),
                0.05D * tier, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

        Component tierLabel = Component.literal(roman(tier)).withStyle(ChatFormatting.GOLD);
        Component name = Component.translatable("elite.arsenalgraft.name",
                monster.getDisplayName(), tierLabel).withStyle(ChatFormatting.GOLD);
        monster.setCustomName(name);
        monster.setCustomNameVisible(true);
        monster.addEffect(glowing());
    }

    private static void applyPermanent(LivingEntity entity, Holder<Attribute> attribute,
                                       ResourceLocation id, double amount,
                                       AttributeModifier.Operation operation) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        if (instance.hasModifier(id)) {
            instance.removeModifier(id);
        }
        instance.addPermanentModifier(new AttributeModifier(id, amount, operation));
    }

    private static MobEffectInstance glowing() {
        Holder<MobEffect> holder = BuiltInRegistries.MOB_EFFECT.wrapAsHolder(MobEffects.GLOWING.value());
        return new MobEffectInstance(holder, -1, 0, false, false);
    }

    private static String roman(int tier) {
        return switch (tier) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            default -> "?";
        };
    }

    private static double clamp01(double value) {
        return Math.max(0.0D, Math.min(1.0D, value));
    }
}
