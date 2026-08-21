package com.arsenalgraft.combat;

import com.arsenalgraft.ArsenalGraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.lang.reflect.Field;

/**
 * 战斗生存数值面(大数值 + 长容错)。
 *
 * <p>原版 20 点生命下,任何多攻击流构筑都是 3 秒互秒——身体改造的"蓄能/防御/施法"全部来不及
 * 展开。这里把整个生存面放大:玩家基础生命拉到 {@link CombatTuning#BASE_MAX_HEALTH}(140),
 * 入站伤害按 {@link CombatTuning#DAMAGE_TAKEN_SCALE}(0.5)折算,目标是把单挑 TTK 拉到
 * 30 秒以上,让机械臂蓄能、法术冷却、技能窗口全部进入战斗过程。</p>
 *
 * <p>真实玩家与虚拟玩家走同一入口({@link #apply(ServerPlayer)}),测试与实机一致。</p>
 */
public final class CombatSurvivalScaling {

    public static final CombatSurvivalScaling INSTANCE = new CombatSurvivalScaling();

    private static final ResourceLocation HEALTH_MODIFIER =
            ResourceLocation.fromNamespaceAndPath("arsenalgraft", "combat_base_health");

    static {
        // 原版 MAX_HEALTH 属性把值钳在 1024——指数律完全体在属性层就撞墙。
        // 本 mod 已经全局接管战斗生存面,这里在类加载早期一次性打开硬顶。
        raiseMaxHealthCeiling();
    }

    private CombatSurvivalScaling() {
    }

    private static void raiseMaxHealthCeiling() {
        try {
            if (Attributes.MAX_HEALTH.value() instanceof RangedAttribute ranged) {
                Field maxValue = RangedAttribute.class.getDeclaredField("maxValue");
                maxValue.setAccessible(true);
                maxValue.setDouble(ranged, CombatTuning.MAX_HEALTH_CEILING);
                ArsenalGraft.LOGGER.info("[combat] MAX_HEALTH 硬顶已从 1024 打开到 {}",
                        CombatTuning.MAX_HEALTH_CEILING);
            }
        } catch (ReflectiveOperationException e) {
            ArsenalGraft.LOGGER.error("[combat] 打开 MAX_HEALTH 硬顶失败,万级生命不可用", e);
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            apply(player);
        }
    }

    @SubscribeEvent
    public void onPlayerClone(PlayerEvent.Clone event) {
        // 末地返回/死亡重生都会 clone:生存面必须跟着走,不能只挂登录事件。
        if (event.getEntity() instanceof ServerPlayer player) {
            apply(player);
        }
    }

    /** 全局玩家承伤系数:所有真实玩家/虚拟玩家同一条路径。 */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof Player && event.getAmount() > 0) {
            event.setAmount(event.getAmount() * (float) CombatTuning.DAMAGE_TAKEN_SCALE);
        }
    }

    /** 把玩家最大生命提升到战斗面基准(500),并回满。模板属性在基准之上继续叠加。 */
    public static void apply(ServerPlayer player) {
        double baseBoost = CombatTuning.BASE_MAX_HEALTH - 20.0D;
        AttributeInstance maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth == null) {
            return;
        }
        AttributeModifier modifier = new AttributeModifier(HEALTH_MODIFIER,
                baseBoost, AttributeModifier.Operation.ADD_VALUE);
        maxHealth.removeModifier(HEALTH_MODIFIER);
        maxHealth.addPermanentModifier(modifier);
        if (player.getHealth() < player.getMaxHealth()) {
            player.setHealth(player.getMaxHealth());
        }
    }
}
