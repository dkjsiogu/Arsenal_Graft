package com.arsenalgraft.combat;

import com.arsenalgraft.ArsenalGraft;
import com.arsenalgraft.rule.RuleDamageChain;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 怪物侧后期压力:区域威胁度成长 + 精英词缀。
 *
 * <p>玩家侧生存面放大(140 基础生命、承伤折半)之后,原版怪物在第 3 天就变成纸;
 * 这里给原版敌对怪物一条平行的成长曲线:</p>
 * <ol>
 *   <li><b>威胁度</b>——世界天数(软上限 {@code monster_soft_cap_days} 天)与距出生点距离
 *       各占一部分,合成 0..1 的压力值;生命/攻击乘区按指数曲线从 ×1 涨到各自软上限。</li>
 *   <li><b>精英词缀</b>——按压力与天数掷精英,1-3 阶,阶数越高词缀越多;
 *       词缀池:反伤刺 / 再生 / 迅捷 / 重甲 / 狂暴 / 结界,名字、金名与发光标记可见。</li>
 * </ol>
 *
 * <p>全部作用于原版 {@link Monster}——BodyHost 决斗实体与玩家不受影响,决斗平台数据
 * 不会被这条曲线污染。数据包字段与数值见 {@link MonsterPressureTuning}。</p>
 */
@EventBusSubscriber(modid = ArsenalGraft.MODID)
public final class MonsterPressureScaling {

    /** 压力生命修饰符 id;也是"已经施加过压力"的判据(重进世界不重复叠)。 */
    static final ResourceLocation PRESSURE_HEALTH_ID =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "monster_pressure_health");
    static final ResourceLocation PRESSURE_DAMAGE_ID =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "monster_pressure_damage");
    static final ResourceLocation ELITE_THORNS_ID =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "elite_thorns");
    static final ResourceLocation ELITE_SWIFT_ID =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "elite_swift");
    static final ResourceLocation ELITE_ARMORED_ID =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "elite_armored");
    static final ResourceLocation ELITE_BERSERK_ID =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "elite_berserk");
    static final ResourceLocation ELITE_WARDING_ID =
            ResourceLocation.fromNamespaceAndPath(ArsenalGraft.MODID, "elite_warding");

    /** 反伤刺反射比例(入站伤害 × 比例,用贯穿类型打回,计入伤害链预算)。 */
    static final float THORNS_REFLECT = 0.15F;

    private static final int DAY_TICKS = 24000;

    private MonsterPressureScaling() {
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (!MonsterPressureTuning.enabled() || event.getEntity().level().isClientSide()) {
            return;
        }
        if (!(event.getEntity() instanceof Monster monster) || !(monster.level() instanceof ServerLevel level)) {
            return;
        }
        applyPressureAndElite(monster, level);
    }

    /** 施加区域压力成长与精英掷签;已施加过的实体(重进世界/跨区块)直接跳过。 */
    static void applyPressureAndElite(@Nullable Monster monster, @Nullable ServerLevel level) {
        if (monster == null || level == null || !MonsterPressureTuning.enabled()) {
            return;
        }
        AttributeInstance health = monster.getAttribute(Attributes.MAX_HEALTH);
        if (health == null || health.hasModifier(PRESSURE_HEALTH_ID)) {
            return;
        }
        double pressure = pressure(monster, level);
        double growth = growth(pressure);
        double healthMult = 1.0D + (MonsterPressureTuning.healthScaleMax() - 1.0D) * growth;
        double damageMult = 1.0D + (MonsterPressureTuning.damageScaleMax() - 1.0D) * growth;

        applyPermanent(monster, Attributes.MAX_HEALTH, PRESSURE_HEALTH_ID,
                healthMult - 1.0D, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        if (monster.getHealth() < monster.getMaxHealth()) {
            monster.setHealth(monster.getMaxHealth());
        }
        applyPermanent(monster, Attributes.ATTACK_DAMAGE, PRESSURE_DAMAGE_ID,
                damageMult - 1.0D, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);

        if (rollElite(monster, level, pressure)) {
            markElite(monster, level, pressure);
        }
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

    private static boolean rollElite(Monster monster, ServerLevel level, double pressure) {
        double days = Math.max(0.0D, level.getDayTime() / (double) DAY_TICKS);
        return monster.getRandom().nextDouble() < eliteChance(days, pressure);
    }

    /** 精英出现率:0.02 保底 + 威胁度/天数双推进,封顶见 {@link MonsterPressureTuning}。 */
    static double eliteChance(double days, double pressure) {
        return Math.min(MonsterPressureTuning.eliteChanceMax(),
                0.02D + 0.18D * clamp01(pressure) + 0.004D * Math.max(0.0D, days));
    }

    private static void markElite(Monster monster, ServerLevel level, double pressure) {
        float roll = monster.getRandom().nextFloat();
        int tier = roll < 0.6F ? 1 : roll < 0.85F ? 2 : 3;

        // 精英本体:阶数越高越硬越凶;再叠加随机词缀。
        applyPermanent(monster, Attributes.MAX_HEALTH, ResourceLocation.fromNamespaceAndPath(
                        ArsenalGraft.MODID, "elite_health_" + tier),
                0.5D * tier, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        monster.setHealth(monster.getMaxHealth());
        applyPermanent(monster, Attributes.ATTACK_DAMAGE, ResourceLocation.fromNamespaceAndPath(
                        ArsenalGraft.MODID, "elite_damage_" + tier),
                0.3D * tier, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        applyPermanent(monster, Attributes.ARMOR, ResourceLocation.fromNamespaceAndPath(
                        ArsenalGraft.MODID, "elite_armor_" + tier),
                4.0D * tier, AttributeModifier.Operation.ADD_VALUE);
        applyPermanent(monster, Attributes.MOVEMENT_SPEED, ResourceLocation.fromNamespaceAndPath(
                        ArsenalGraft.MODID, "elite_speed_" + tier),
                0.05D * tier, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

        List<MonsterEliteAffix> affixes = MonsterEliteAffix.roll(monster.getRandom(), tier);
        for (MonsterEliteAffix affix : affixes) {
            affix.apply(monster);
        }

        Component tierLabel = Component.literal(roman(tier)).withStyle(ChatFormatting.GOLD);
        Component name = Component.translatable("elite.arsenalgraft.name",
                monster.getDisplayName(), tierLabel).withStyle(ChatFormatting.GOLD);
        monster.setCustomName(name);
        monster.setCustomNameVisible(true);
        monster.addEffect(glowing());
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof Monster monster) || monster.level().isClientSide()) {
            return;
        }
        AttributeInstance attack = monster.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attack == null || !attack.hasModifier(ELITE_THORNS_ID)) {
            return;
        }
        Entity attacker = event.getSource().getEntity();
        if (!(attacker instanceof LivingEntity living) || attacker == monster) {
            return;
        }
        // 伤害链预算/深度兜底:两只反伤精英互殴会被 RuleDamageChain 的同一套保险丝拦住。
        RuleDamageChain chain = RuleDamageChain.active();
        if (chain != null && !chain.ruleLayerAllowed()) {
            return;
        }
        float reflected = event.getAmount() * THORNS_REFLECT;
        if (reflected <= 0.0F) {
            return;
        }
        RuleDamageDealer.deal(monster, living, ArsenalDamageTypes.PIERCE, reflected, null);
    }

    private static void applyPermanent(LivingEntity entity, Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute,
                                       ResourceLocation id, double amount,
                                       AttributeModifier.Operation operation) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier modifier = new AttributeModifier(id, amount, operation);
        if (instance.hasModifier(id)) {
            instance.removeModifier(id);
        }
        instance.addPermanentModifier(modifier);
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

    /** 精英词缀池:每阶随机取 1-3 个不同词缀。 */
    enum MonsterEliteAffix {
        THORNS,
        REGENERATION,
        SWIFT,
        ARMORED,
        BERSERK,
        WARDING;

        static List<MonsterEliteAffix> roll(RandomSource random, int count) {
            List<MonsterEliteAffix> pool = new ArrayList<>(List.of(values()));
            for (int i = pool.size() - 1; i > 0; i--) {
                int j = random.nextInt(i + 1);
                Collections.swap(pool, i, j);
            }
            int n = Math.max(1, Math.min(values().length, count));
            return List.copyOf(pool.subList(0, n));
        }

        void apply(Monster monster) {
            switch (this) {
                case THORNS -> applyPermanent(monster, Attributes.ATTACK_DAMAGE, ELITE_THORNS_ID,
                        0.0D, AttributeModifier.Operation.ADD_VALUE);
                case REGENERATION -> monster.addEffect(new MobEffectInstance(
                        BuiltInRegistries.MOB_EFFECT.wrapAsHolder(MobEffects.REGENERATION.value()),
                        -1, 0, true, false));
                case SWIFT -> applyPermanent(monster, Attributes.MOVEMENT_SPEED, ELITE_SWIFT_ID,
                        0.25D, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
                case ARMORED -> applyPermanent(monster, Attributes.ARMOR, ELITE_ARMORED_ID,
                        10.0D, AttributeModifier.Operation.ADD_VALUE);
                case BERSERK -> applyPermanent(monster, Attributes.ATTACK_DAMAGE, ELITE_BERSERK_ID,
                        0.35D, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
                case WARDING -> {
                    applyPermanent(monster, Attributes.MAX_ABSORPTION, ELITE_WARDING_ID,
                            8.0D, AttributeModifier.Operation.ADD_VALUE);
                    monster.setAbsorptionAmount(Math.max(monster.getAbsorptionAmount(), 8.0F));
                }
            }
        }
    }
}
